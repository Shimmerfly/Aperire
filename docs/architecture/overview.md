# Aperire 软件架构与核心系统设计

本文档详细阐述 **Aperire** 的软件架构、领域模型设计、单轨阅读器渲染引擎、数据持久化机制与 Material 3 Expressive (MD3E) 设计系统的工程落地规范。

---

## 模块文档索引 (Subsystems & Modules)

本项目架构文档遵循信息金字塔编排准则，将各子模块的架构设计、数据流、时序图与实现规范独立拆分为专项文档。请根据需要查阅对应子域：

| 模块序号 | 模块名称 | 专项架构文档 | 核心职责与关键抽象 | 涉及核心路径 |
| :---: | :--- | :--- | :--- | :--- |
| **00** | **物理代码架构** | [directory-structure.md](directory-structure.md) | 多模块物理目录拓扑、包级设计不变式、选址决策树与测试镜像规范 | `app/`, `core/{domain,data,native,designsystem,ai}/`<br/>`core-rust/`, `web-reader/`, `extensions/` |
| **01** | **格式解析与导入管线** | [book-ingestion-and-parsers.md](book-ingestion-and-parsers.md) | Rust 多格式解码（EPUB / MOBI / AZW3 / AZW / FB2 / TXT）、流式 `BookSessionPool`、本地/云端扫描与并发入库管线 | `core-rust/crates/parser/`, `core/data/.../parser/`<br/>`core/data/.../repository/BookLibraryService.kt` |
| **02** | **TXT 数据流与 HTML 管道** | [txt-pipeline.md](txt-pipeline.md) | Rust TXT 编码统计嗅探、双层评分分章、64KB 切块、`TxtBookHandle` 无锁 `pread` 与终端 HTML 包装 | `core-rust/crates/parser/src/txt.rs`<br/>`core/data/.../parser/TxtParser.kt` |
| **03** | **统一 Web 阅读引擎** | [web-reader-engine.md](web-reader-engine.md) | 常驻 App Shell、Native GPU 翻页、单章舞台、有界缓存、终端结构契约与全双工手势阻尼 | `web-reader/src/`<br/>`app/.../ui/reader/` |
| **04** | **数据持久化与存储** | [data-persistence.md](data-persistence.md) | SAF 原位引用与沙盒双轨存储、Room v7 14 表响应式数据库（`metadataJson` 紧凑载荷）、内容寻址封面库、DataStore 与硬件加密 | `core/data/.../repository/`<br/>`core/data/.../db/`, `storage/` |
| **05** | **多设备云同步与传输** | [cloud-sync.md](cloud-sync.md) | `.aperire` 冷备、多端最终一致性、时钟漂移保护 LWW、Google Drive / OneDrive / WebDAV / S3 同步与传输队列 | `core/data/.../remote/`<br/>`core/domain/.../system/` |
| **06** | **外部扩展与发现引擎** | [extensions.md](extensions.md) | 中立 TypeScript SDK、用户自添外部 HTTPS 仓库、QuickJS 沙箱、域名白名单、加密 Cookie 与 EPUB3 离线缓存（[开发者指南 →](../guides/extension-development.md)） | `extensions/sdk/`<br/>`core/data/.../extension/`, `app/.../ui/discover/` |
| **07** | **MD3E 设计系统与动效** | [design-system.md](design-system.md) | 动态取色与 Pure Dark OLED 色阶、`ThemeReveal`、`MotionTokens`、`AperireIcons` 生成流与原子 Kit 契约 | `core/designsystem/`<br/>`scripts/icons.ts` |

---

## 0. 架构文档图表编排准则

为避免技术文档陷入“全知视角综合征”（Kitchen-Sink Diagram）导致图表节点爆炸与连线蜘蛛网化，本项目技术文档严格遵循**信息金字塔三层编排规范**：

```text
┌────────────────────────────────────────────────────────┐
│  L1. 系统边界总览图                                    │
│      • 目标：8~12 个节点，回答“全局由谁组成、跨端怎么交界”│
│      • 约束：只画系统/端边界与粗粒度组件，绝对禁止写实现细节│
├────────────────────────────────────────────────────────┤
│  L2. 内部模块分层架构图                                 │
│      • 目标：12~18 个节点，回答“内部代码子域如何划分与分层”│
│      • 约束：用 Subgraphs 分层收敛连线，禁止跨层蜘蛛网连线 │
├────────────────────────────────────────────────────────┤
│  L3. 运行时时序流图                                     │
│      • 目标：用 Sequence Diagram 专门表达动态生命周期与锁 │
│      • 约束：动静彻底分离，绝对禁止在静态拓扑图里画时序流   │
├────────────────────────────────────────────────────────┤
│  L4. 模块实现细节矩阵                                   │
│      • 目标：节点回归“纯符号化”，实现细节交还给正文表格/列表 │
│      • 约束：节点里最多放名字与一行职责，禁止塞具体实现逻辑 │
└────────────────────────────────────────────────────────┘
```

1. **L1. 系统边界总览图**：单图控制在 8～12 个节点，回答“全局由哪些子系统/端边界组成，粗粒度跨端如何协作”。只展示系统/分层边界与主要门面，绝对禁止堆叠底层类名与实现细节。
2. **L2. 领域模块分层架构图**：单图控制在 12～18 个节点，回答“内部代码子域如何划分、职责分工与依赖单向流”。**用分层容器 (Subgraphs) 代替全网状连线**。子模块间的交叉依赖由所在逻辑层（如 Rendering Pipeline / Support Layer）统一对外交互，杜绝跨层直接全互联。
3. **L3. 运行时时序流图**：使用 `sequenceDiagram` 专门表达一次完整业务操作（如跳章、加载、状态锁）的异步生命周期与回执闭环。**动静彻底分离**，绝对禁止在静态拓扑图里画时序步骤或混淆调用流。
4. **L4. 符号化节点与正文细节下沉**：节点仅保留名称（如 `StageManager`、`Container`），具体的方法名、CSS 属性、算法逻辑一律下沉至 Markdown 正文的表格或列表中维护，兼顾图表呼吸感与文字高可读性。

---

## 1. 宏观系统架构与分层设计

### 1.1 系统边界与总览图

```mermaid
flowchart LR
    Host["Host Env<br/>(MainActivity)"]
    WebReader["Web Reader Engine<br/>(TS / WebView)"]
    Extensions["Extension Engine<br/>(SDK / QuickJS)"]

    subgraph App ["Aperire Multi-Module App"]
        direction TB
        UI["App & Presentation (:app)<br/>(Compose / ViewModel / Nav3)"]
        DS["Design System (:core:designsystem)<br/>(MD3E Theme / Kit / Icons)"]
        Data["Data Layer (:core:data)<br/>(Room KSP / DataStore / OkHttp / FFI Bridge)"]
        Native["Native Core (:core:native + core-rust/)<br/>(Rust Parser / Sync / rquickjs via UniFFI)"]
        Domain["Domain Layer (:core:domain)<br/>(Pure JVM Kotlin)"]

        UI -->|"UI Primitives"| DS
        UI -->|"Repositories & Stores"| Data
        UI -->|"Models & Math"| Domain
        DS -->|"Appearance Models"| Domain
        Data -->|"Implements Contracts"| Domain
        Data -->|"UniFFI / AssetStream"| Native
    end

    Host --> UI
    Host -.->|"Pre-warm & Bridge"| WebReader
    UI -.->|"Virtual Domain Bridge"| WebReader
    Data <-->|"Sandboxed Host Bridge"| Extensions
```

### 1.2 内部模块分层架构图

```mermaid
flowchart TD
    subgraph Presentation ["Presentation Layer (ui)"]
        direction TB
        MainUI["MainScreen / Tabs"]
        NavGraph["Type-Safe NavGraph<br/>(kotlinx.serialization)"]
        ReaderUI["ReaderScreen / ReaderCanvas"]
        ViewModels["ViewModels<br/>(Bookshelf / Reader)"]

        MainUI --> NavGraph
        ReaderUI --> NavGraph
        NavGraph --> ViewModels
    end

    subgraph DesignSystem ["Design System (:core:designsystem)"]
        direction TB
        Theme["AperireTheme / Color / MotionTokens"]
        Kit["MD3E Kit & AperireIcons"]
    end

    subgraph Domain ["Domain Layer (:core:domain)"]
        direction TB
        Models["Core Models<br/>(Book / Library / Stats / System)"]
        Math["Math Operators<br/>(Seek / Gesture / PageTurn)"]
        Protocol["Bridge & Extension Contracts"]
    end

    subgraph Data ["Data Layer (:core:data)"]
        direction TB
        Repo["Repositories & BookLibraryService"]
        DB["Room v7 Database & DataStore"]
        Parser["Parser Pipeline & BookSessionPool<br/>(EPUB / MOBI / AZW3 / AZW / FB2 / TXT)"]
        RemoteExt["Cloud Sync/Transfer · QuickJS Extensions · TTS"]

        Repo --> DB
        Repo --> Parser
        Repo --> RemoteExt
    end

    subgraph WebReader ["Web Reader (TypeScript)"]
        TSBridge["TS Bridge (bridge.ts / index.ts)"]
        Stage["StageManager & Bounded ChapterCache"]
        TSBridge --> Stage
    end

    Presentation -->|"UI Primitives & Theme"| DesignSystem
    Presentation -->|"Models & Math"| Domain
    Presentation -->|"Observes StateFlow"| Data
    DesignSystem -->|"Appearance Models"| Domain
    Data -->|"Implements Contracts"| Domain

    ReaderUI -.->|"App Shell Bridge & Virtual Domain"| TSBridge
```

### 1.3 运行时时序流图

```mermaid
sequenceDiagram
    participant UI as Compose UI
    participant VM as BookshelfViewModel
    participant Repo as BookRepository
    participant DB as Room DB (DAO)

    %% 加载阶段
    UI->>VM: 初始化 / init
    VM->>Repo: getAllBooks()
    Repo->>DB: SELECT * FROM books
    DB-->>Repo: Flow<List<BookEntity>>
    Repo-->>VM: Flow<List<Book>>（domain Book 模型，非 BookEntity）
    VM-->>UI: StateFlow 更新驱动重组 (Recomposition)

    %% 交互阶段
    UI->>VM: onOpenBook(bookId)
    VM->>UI: Navigate to ReaderRoute

    %% 阅读器阅读进度（由 ReaderViewModel 双轨写入内存态与 Room）
    UI->>VM: ReaderViewModel.updateProgress(chapterIndex, progress, ...)
    VM->>VM: 立即更新 _uiState（内存进度源）并调度持久化
    VM->>Repo: saveProgress / saveProgressBatch（reading_progress 表）
    Repo->>DB: UPSERT reading_progress
    DB-->>Repo: Room Invalidation Tracker 通知订阅者（书架/历史/统计等跨页界面经各自仓储 Flow 同步）
```

### 1.4 模块职责矩阵与实现规范

| 层级 (Layer) | Gradle 模块与目录 | 核心职责 | 输入 / 输出形态 | 核心架构红线 (Architectural Invariants) |
| :--- | :--- | :--- | :--- | :--- |
| **App & UI** | `:app` (`app/src/main/.../ui/`) | 声明式屏幕、ViewModel、Navigation 3 路由与转场、阅读器宿主及前台服务 | 输入: ViewModel StateFlow<br/>输出: User Intent Events | 严禁直接访问 DAO 或底层文件 I/O。动画与物理交互 100% 由原生 Compose 统管。 |
| **Design System** | `:core:designsystem` (`core/designsystem/src/main/.../ui/designsystem/`) | MD3E 动态色彩引擎、MotionTokens、通用 Kit 组件、`AperireIcons` 与共享 UI 资源 | 输入: Theme / State 参数<br/>输出: 无状态 Compose 原语 | 零 `:core:data` 或业务页面依赖，仅依赖 `:core:domain` 与 Compose/UI 库。 |
| **Domain** | `:core:domain` (`core/domain/src/main/.../domain/`) | 纯业务领域模型 (`book/`, `extension/`, `library/`, `stats/`, `system/`, `ai/`)、无状态数学算子与跨端协议 (`reader/`) | 输入: 领域值对象<br/>输出: Pure Kotlin Models / Math Results | **100% 纯 JVM Kotlin**（编译期强制），零 Android SDK 或 `:core:data` 依赖。 |
| **Data** | `:core:data` (`core/data/src/main/.../data/`) | SSOT 真相源，Room (KSP) / DataStore 持久化，OkHttp 传输，Keystore 加密及对 Rust 核心的流式 FFI 调度 | 输入: Domain Intent<br/>输出: StateFlow / Terminal Structures | 独立隔离 Room KSP（零 Compose 编译器）；解析管道必须产出开箱即用的终端结构 (`<section class="mr-chapter">`)；本地 SAF 文件支持原位引用（`LOCAL_SAF`，默认）与沙盒拷贝（`LOCAL_SANDBOX`，`isReference=false`）双轨模式，读写统一经 `BookStorageHelper`；扩展请求严格受清单域名白名单限制。 |
| **Native Rust Core** | `:core:native` + `core-rust/` (`crates/{domain,parser,sync,extension,ffi}`) | 跨平台共享计算与 Sans-IO 协议核：全格式解析/导出/注入、全书并行搜索、简繁转换、OpenType、`rquickjs` 扩展沙箱、云同步合并引擎与 `.aperire` 流式归档 | 输入: File / `OwnedFd` / 规范化 JSON<br/>输出: `AssetStreamHandle` / 确定性计划 / 终端 HTML | 全入口 `catch_unwind` + `logcat` panic 桥接；16KB ELF `PT_LOAD` 页对齐；零生成物入库，由 Gradle 自动经 `cargo-ndk` 与 `uniffi-bindgen` 构建。 |
| **Web Reader** | `web-reader/src/` | 全格式 (EPUB / MOBI / AZW3 / AZW / FB2 / TXT / 在线连载) 排版栅格化与虚拟画布 | 输入: TS Protocol Message<br/>输出: DOM Rendering / Scroll Events | 不维护持久化状态源。纯受控组件，完全听从 Native 调度，零运行期 DOM 节点洗牌。 |
| **Neural TTS (Debug only)** | `:core:ai` (`core/ai/`) + `app/src/{debug,release,nightly}/.../ai/AiRuntimeBridge.kt` | 独立 `:ai` 进程内的 Sherpa-ONNX 神经 TTS 引擎与 AIDL IPC（`IAiRuntimeService`） | 输入: TTS 合成请求<br/>输出: PCM 音频流与运行时状态 | 仅通过 `debugImplementation(project(":core:ai"))` 打包进 `debug`；`release` 与 `nightly`（包名后缀分别为无后缀/`.nightly`）链接各自 source set 的 no-op `AiRuntimeBridge`，绝不把神经模型运行时带入发布包。 |
| **Extensions** | `extensions/` | 中立 TypeScript 扩展 SDK（零内置书源，供用户自添外部 HTTPS 仓库按需安装） | 输入: Manifest & Source Site HTML/JSON<br/>输出: Typed RemoteWork / Chapter DTO | 零直接网络或存储权限，所有 HTTP / HTML / KV 操作必须经 Native 宿主桥接与域名白名单审查。 |

### 1.5 宿主环境与边到边全屏避让

宿主层 ([`MainActivity.kt`](../../app/src/main/java/com/dollchestra/aperire/MainActivity.kt)) 作为整个应用的根容器，承担了极简但关键的环境初始化与底层硬件分发职责。其核心架构设计完全遵循“轻量启动、异步预热、全浸润避让”的原则：

1. **Edge-to-Edge 全浸润避让与 SplashScreen**:
   - 启动时立即通过 `installSplashScreen()` 接管系统启动屏，随后调用 `enableEdgeToEdge()`，确保 Compose 根视图完全延伸至状态栏与导航栏下方。
   - 各子屏幕（如 `MainScreen` 的底部悬浮药丸）通过读取 `WindowInsets.navigationBars` 与 `mandatorySystemGestures` 的最大值，动态计算安全的 Bottom Padding，防止被系统手势小白条遮挡。
2. **硬件按键分发器 (VolumeKeyDispatcher)**:
   - 定义了 `VolumeKeyDispatcher` 接口并通过 `CompositionLocalProvider` (即 `LocalVolumeKeyDispatcher`) 将其提供给 Compose 树。
   - `MainActivity` 拦截 `onKeyDown` 与 `onKeyUp` 的音量键事件，分发给当前处于前台的阅读引擎（例如用于音量键翻页），避免违背 Compose 纯声明式设计范式的单例滥用。
3. **空闲期资源预热 (`AppWarmupCoordinator` / `ReaderEngineWarmup`)**:
   - 彻底摒弃在主线程直接初始化 WebView 造成的卡顿。由 [`AppWarmupCoordinator.kt`](../../app/src/main/java/com/dollchestra/aperire/AppWarmupCoordinator.kt) 统筹冷启动预热，在主线程空闲期调用 `ReaderEngineWarmup.warmupOnIdle(appContext)` 预启动 Chromium 内核并缓存持久化 App Shell (`shell.html`)，确保首次打开图书时“立等可取”。
4. **静态资源与首书异步预载**:
   - 在后台 IO 协程中异步预热静态资产与最近阅读书籍的数据分片（`ReaderEngineWarmup.warmupStaticAssets` / `prewarmBookData`），消除首开阅读器时的阻塞抖动。
5. **内存压力响应与回收**:
   - 在 `MainActivity.onTrimMemory(level)` 中调用 `ReaderEngineWarmup.trimMemory(level)`，在系统内存紧张时按级别回收预热池中的空闲 WebView 实例。
6. **全局交互开关与启动图标同步**:
   - 通过 `InteractionSettingsStore` 下发 `LocalHapticFeedbackEnabled` 与 `LocalPredictiveBackEnabled`，统一控制全局触感反馈与预测性返回手势。
   - **桌面图标同步时机**：应用退到后台时由 `AppWarmupCoordinator.onBackground` 调用 `AppIconManager.syncIfNeeded` 对齐桌面别名状态（避免前台切换别名导致 Activity 任务闪屏/重建）；前台用户手动切换走 `AppearanceSettingsViewModel` → `AppIconManager.applyInteractive(activity, target)`（先启用目标别名再禁用其余别名）。节日窗口如圣诞 `FixedGregorian(12-18, 12-28)`、春节 `HolidayWindow.LunarNewYear`（由 ICU `ChineseCalendar` 计算正月初一）依据 `AppIconSettingsStore` 策略自动生效。
