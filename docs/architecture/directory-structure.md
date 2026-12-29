# 物理代码架构与包结构规范

[← 返回架构总览](overview.md)

本文档明确阐述 **Aperire** Android 原生端与 Web Reader 微内核的物理代码目录组织拓扑、各级子包的边界约束（Invariants）与新代码选址决策准则。

---

## 1. 全局物理目录拓扑全景

项目源码包含 6 个 Gradle 模块（`:app`、`:core:domain`、`:core:data`、`:core:native`、`:core:designsystem`、`:core:ai`），在编译期隔离纯领域内核 (`:core:domain`)、数据与持久化 (`:core:data`)、内嵌 Rust 原生加速核心 (`:core:native`, `core/native/rust/`)、设计系统 (`:core:designsystem`)、隔离神经 TTS 运行时 (`:core:ai`) 与应用表现层 (`:app`)，搭配虚拟域排版微内核 (`web-reader/`) 与中立扩展协议 SDK (`extensions/sdk/`)。

> **构建变体与 `:core:ai` 隔离**：`:app` 有三个 `buildTypes`——`debug`（`applicationIdSuffix = ".debug"`）、`release`（开启 R8 minify/shrink）、`nightly`（`initWith(release)`，`applicationIdSuffix = ".nightly"`，`IS_NIGHTLY = true`）。**只有 `debug` 通过 `debugImplementation(project(":core:ai"))` 打包 `:core:ai`**；`release` 与 `nightly` 通过各自 source set 下的 `app/src/{release,nightly}/java/com/dollchestra/aperire/ai/AiRuntimeBridge.kt`（`isAiRuntimeAvailable = false`）链接到同名 no-op 桥接对象，只有 `debug` 的 `AiRuntimeBridge` 连接到真实的 `:core:ai` 运行时（`app/src/main` 统一面向 `AiRuntimeBridge` 编程）。

```text
core/domain/src/main/java/com/dollchestra/aperire/domain/
├── book/                    # 图书客观内容模型、ParserVersions 与存储异常（纯 JVM 模块，零 Android SDK 依赖）
├── extension/               # 扩展能力契约、远程作品/章节模型与域异常
├── library/                 # 藏书馆、书架分类与阅读历史
├── reader/                  # 阅读器排版配置、无状态物理/寻址算子与跨端协议
├── ai/                      # AI 运行时状态模型（AiRuntimeStatus）
├── stats/                   # 阅读统计领域模型与汇聚计算
└── system/                  # 全局系统偏好与云同步配置

core/data/
├── schemas/                 # Room 数据库 Schema 导出目录（KSP 仅在此模块运行，无 Compose 编译器）
├── src/main/java/com/dollchestra/aperire/data/
│   ├── db/                  # Room 数据库配置（v7，含 AutoMigration 6→7）、DatabaseMigrations、BookMetadataPayload 与 DAO/Entity
│   ├── diagnostics/         # 诊断日志采集与导出（含最低推荐 WebView 版本检测）
│   ├── extension/           # 扩展运行时门面（Rust rquickjs）、域名白名单 HTTP 桥（OkHttp）、加密 Cookie、仓库管理与离线下载
│   ├── parser/              # Rust 解析/清洗/导出 UniFFI 薄门面（BookArchive / TxtParser 等）、BookSessionPool、字体与简繁桥接
│   ├── preferences/         # DataStore Preferences 与 SharedPreferences 偏好存储（外观/阅读/交互/桌面图标）及硬件加密
│   ├── remote/              # Google Drive / OneDrive / WebDAV / S3 云端同步、云端子树扫描（data/remote/transfer/ 下扫描器）、封面与元数据检索（BookMetadataSearchService / CoverSearchService / SafePublicDns）
│   ├── transfer/            # TransferManager 与持久化传输队列存储（TransferQueueStore）
│   ├── repository/          # 面向 UI 供给的业务仓储（聚合 Room/DataStore 暴露只读 Flow）
│   ├── storage/             # SAF 目录扫描（BookScanner）、沙盒文件与 BookStorageHelper、内容寻址封面库、定时备份与空间统计
│   └── tts/                 # TTS 播放调度控制器与系统/合成后端（TtsPlaybackController、SystemTtsEngine、TtsBackendRegistry）
│   # 顶层另有 SSOT 装配入口 AppDataRegistry.kt 与 AppDataConfig.kt
└── src/testFixtures/        # 跨模块复用的 Robolectric KeyStore Shadow 测试基座

core/native/                 # Android 原生加速模块（namespace com.dollchestra.aperire.core.nativecore，无手写 src/main Kotlin 源码）
├── build.gradle.kts         # buildRustHostLib → generateUniffiBindings（至 build/generated/uniffi）与 buildRustAndroid{Debug,Release}Libs（cargo-ndk → build/generated/rustJniLibs/<variant>，debug 默认 debug profile、release 默认 release）
├── consumer-rules.pro       # JNA / UniFFI R8 保留规则
├── src/test/                # JVM 冒烟测试（AperireNativeSmokeTest）
└── rust/                    # 内嵌 Cargo Workspace（2 成员：aperire-core + uniffi-bindgen；MSRV 1.85 / edition 2024）
    ├── crates/
    │   ├── aperire-core/    # 唯一业务 crate：model / ffi（UniFFI + catch_unwind）/ parser（EPUB·MOBI·FB2·TXT·清洗·rayon 搜索·简繁·字体·导出）/ backup_archive（.aperire）/ extension（html5ever·scraper·rquickjs）
    │   └── uniffi-bindgen/  # 锁版本 UniFFI 0.29 绑定生成器
    └── tests/               # Golden 解析语料（tests/golden/*.json）与二进制 fixtures（tests/fixtures/）

core/ai/                     # 仅 debugImplementation 打包进 Debug 包（独立进程 :ai）
├── src/main/aidl/com/dollchestra/aperire/ai/ipc/  # AIDL 接口 IAiRuntimeService 与 AiAudioTransferResult（包 com.dollchestra.aperire.ai.ipc）
└── src/main/java/com/dollchestra/aperire/ai/
    ├── AiRuntimeCoordinator.kt  # 神经 TTS 模型与任务协调入口
    ├── ipc/                     # IPC 辅助类
    ├── service/                 # AiRuntimeService（:ai 进程服务）与 NeuralTts 引擎封装
    ├── client/                  # AiRuntimeClient（跨进程绑定）
    ├── storage/                 # AiModelStorage（模型下载/存储）
    └── tts/                     # RemoteNeuralTtsSynthesizer

core/designsystem/
├── src/main/java/com/dollchestra/aperire/ui/designsystem/
│   ├── icons/               # Material Symbols Rounded 矢量图标索引（AperireIcons）与动效图标
│   ├── kit/                 # 通用 MD3E 原子组件（AperireScaffold、AperireListGroup / AperireListItems、AperireSheetDrillDownHost、AperireButtonGroup、AperireDockSurface、AperireModalBottomSheet 等）
│   └── theme/               # Material 3 Expressive 动态颜色引擎、触感与物理动效（MotionTokens）
└── src/main/res/            # 共享设计系统多语言文案与花朵矢量图（com.dollchestra.aperire.core.designsystem.R）

app/src/{debug,release,nightly}/java/com/dollchestra/aperire/ai/
└── AiRuntimeBridge.kt       # 按构建变体替换的桥接对象（debug 链接 :core:ai；release/nightly 为 no-op）

app/src/main/java/com/dollchestra/aperire/
├── AppWarmupCoordinator.kt  # 冷启动空闲预热与后台图标同步协调
├── data/
│   ├── transfer/            # TransferForegroundService（前台服务）
│   └── tts/                 # TtsPlaybackService（带 MediaSession 的 TTS 前台服务）
└── ui/                      # 100% 原生 Jetpack Compose 界面、ViewModel 与交互外壳
    ├── components/          # 业务耦合表现层组件（书籍卡片、云盘目录选择、分类编辑等）
    ├── discover/            # 发现页、作品详情、作者页、筛选抽屉与书源 WebView 登录
    ├── history/             # 阅读历史时间轴与统计页面
    ├── library/             # 书架（含按独立作者分组）、详情、全屏元数据编辑器与在线检索、导出选项、导入扫描界面及 ViewModel
    ├── onboarding/          # 首次启动引导流程
    ├── reader/              # 单轨阅读器顶层容器、沉浸外壳（chrome）与排版画板（engine）
    ├── settings/            # 外观主题与启动图标、存储备份、云同步账户、外部扩展仓库管理与关于页面
    └── navigation/          # 强类型安全路由拓扑（基于 kotlinx.serialization）与转场

config/
├── compose/                 # 共享 Compose 稳定性配置（compose_compiler_config.conf）
└── detekt/                  # 全仓共享 Detekt 规则（detekt.yml）与基线（detekt-baseline.xml）；根 build.gradle.kts 统一为各模块挂载 compose-rules（io.nlopez.compose.rules:detekt）并提供 detektDiff 任务

web-reader/                  # EPUB / MOBI / AZW3 / AZW / FB2 / TXT / 外部扩展在线连载 WebView 渲染微内核（TypeScript 实现，自动打包）
├── src/
│   ├── types.ts             # [L0] 强类型指令/事件契约与常量（PageMode、ChapterTurnMode 等）
│   ├── utils.ts / motion.ts  # [L1] 无状态 DOM/视口工具与动效辅助
│   ├── adaptive-color.ts    # 自适应正文/强调色推导
│   ├── bridge.ts            # Chromium JavaBridge 跨端事件收发调度
│   ├── footnote.ts          # 脚注锚点解析与浮层弹窗（EPUB 3 / 出版商注释格式）
│   ├── gestures.ts          # 水平多指触摸拦截与阻尼手势平滑处理
│   ├── selection.ts         # 文本选区几何定位与原生工具栏锚点上报
│   ├── search-highlight.ts  # 书内全文检索命中高亮（与 BookSearchMatcher Unicode 折叠投影对齐）
│   ├── tts-highlight.ts     # 系统 TTS 朗读段落实时追踪高亮
│   ├── stage/               # 单章原子化排版舞台、有界 ChapterCache、分页/滚动/竖排 RTL、空行/多图/阅读区压暗
│   ├── store.ts             # 响应式全局状态机
│   └── theme.ts             # CSS 变量动态注入与图片暗色自适应压暗
└── package.json

# 打包产物：Gradle buildWebReader（bun build src/index.ts --target=browser --format=iife --minify）
# 输出至 app/build/generated/webReaderAssets/reader/reader-bridge.js 并注册为额外 main assets 目录，
# app/src/main/assets/reader/ 下只签入静态 reader-theme.css，不签入 reader-bridge.js。

extensions/                  # 中立扩展协议 SDK（零内置站点解析代码）
├── sdk/                     # 强类型扩展 SDK、宿主桥接类型与能力定义
└── package.json
```

---

## 2. 各层级核心包设计准则与红线 (Package Invariants)

### 2.1 领域内核层 (`domain/`)

- **严格不变式 (Strict Invariant)**：
  - 必须保持 **100% 纯 Kotlin 逻辑**；
  - 严禁引入任何 Android 平台框架类（无 `Context`、无 `View`、无 `Bitmap`、无任何 Compose UI 类型）。
- **`domain/book/*`（图书客观内容领域）**：
  - 图书实体（含 `authors` 等结构化创作者列表）、章节、目录树、阅读进度、批注、文件存储具象异常，以及元数据编辑契约（`BookMetadataEdit.kt`：多角色 `BookCreator`、多来源 URL、ISBN 与语言归一化、`BookExportOptions`）与在线元数据检索模型（`MetadataSearch.kt`）。
- **`domain/extension/*`（书源扩展契约领域）**：
  - 扩展清单、能力声明、筛选器/作品/章节 DTO、远程书目绑定模型与域名白名单/限流异常。
- **`domain/library/*`（藏书馆与书架领域）**：
  - 书架分类、自然排序与展示设置（`Bookshelf.kt`、`BookshelfNaturalSort.kt`、`CategoryAutoRule.kt`、`GroupAliasRule.kt`、`CjkVariantFold.kt`）、书籍扫描与统一传输模型（`BookManagementSettings.kt`、`Transfer.kt`）、阅读会话与历史时间轴定位（`ReadingHistory.kt`、`HistoryTimelineLocator.kt`）。
- **`domain/reader/*`（阅读器引擎全闭环领域）**：
  - 整合阅读器排版/交互配置（`ReadingSettings.kt`）、无状态物理几何与寻址算子（`ReaderSeekMath.kt`、`ReaderGestureMath.kt`、`PageTurnMath.kt`、`ReaderPathMath.kt`、`ReaderDockMath.kt`、`ReaderEdgeRailMath.kt`、`ReaderStatusBarMath.kt`、`SelectionAnchorMath.kt`）、搜索/TTS/跳转轨迹模型（`BookSearchModels.kt`、`TtsModels.kt`、`ReadingJumpHistory.kt`）与跨端通信契约（`EpubBridgeProtocol.kt`）。
- **`domain/stats/*`（阅读统计领域）**：
  - 阅读时长、趋势与目标汇聚模型及纯计算逻辑（`ReadingStatistics.kt`）。
- **`domain/system/*`（全局系统偏好与基础设施契约）**：
  - 外观动态取色与明暗主题（`AppearanceSettings.kt`）、桌面启动图标与节日窗口策略（`AppIcon.kt`：`AppIcon` / `AppIconPreference` / `HolidayWindow`）、云同步服务与数据范围（`CloudSync.kt`、`DataScope.kt`）、开发者选项与日志脱敏（`DeveloperSettings.kt`、`DiagnosticLogSanitizer.kt`）、应用更新通道与版本比对（`UpdateChannel.kt`、`UpdateSettings.kt`、`VersionMath.kt`）。

### 2.2 数据持久化层 (`data/`)

- **严格不变式 (Strict Invariant)**：
  - 作为全应用唯一的物理生命周期与存储真理源（SSOT）；
  - 本地 SAF 书籍默认采用原位引用（`BookSourceOrigin.LOCAL_SAF`），导入时通过 `takePersistableUriPermission` 持久化读权限并基于只读 PFD / `BookStorageHelper` 直接解析和流式读取；仅在外部 Intent 导入或显式沙盒拷贝（`isReference=false`）时复制到应用私有目录 `context.filesDir/books/{uuid}.{ext}`（`LOCAL_SANDBOX`）。严禁假定 `book.fileUri` 必为本地文件路径。
- **终端结构直出原则 (Terminal Structured Output)**：
  - 解析管道（Rust `parser/pipeline.rs` 的 `ChapterPipeline` 与 `txt.rs` 的 `parse_content_to_html`，经 Kotlin `BookArchive` / `EpubChapterPipeline` / `TxtParser` 门面暴露）必须直接产出开箱即用的终端结构（变基绝对路径、DOM 碎片合并、语言与书写方向标注、包装规范 `<section class="mr-chapter">` 节点），严禁向 UI 输出半成品结构迫使视图层做二次 DOM 处理。
- **Rust / Kotlin 职责切分（ROI 边界）**：
  - **放 Rust（`core/native/rust/crates/aperire-core`）**：多格式二进制解码、HTML5 解析清洗、字节级/全书并行搜索、TXT 编码嗅探与流式分章、字体二进制解析、简繁大表映射、非破坏性导出/重打包、`.aperire` ZIP 流式编解码、QuickJS 执行与 `html5ever`/`scraper` 扩展 HTML 处理——共性是 CPU 密集、大内存拷贝敏感或需要零拷贝流式 `pread`。
  - **留 Kotlin（`:core:data` / `:core:domain`）**：Room/DAO 事务、DataStore、Android Keystore 与 SAF `Context`/`ContentResolver` 交互、OkHttp 网络传输与重定向/白名单校验、云同步 LWW 合并（`SnapshotMergeEngine`/`SyncCoordinator`）、S3 SigV4 / WebDAV XML（`S3Signer`/`WebDavClient`）、元数据站点响应 JSON/HTML 解析（`BookMetadataResponseParsers`）、`SafePublicDns` 防重绑定、目录扫描与 WorkManager 调度。不要为解析器或同步算法另建 Kotlin/Rust 平行实现或绕开 `:core:native` 边界。
- **DAO 返回约定**：
  - Room DAO 的 `suspend` 写操作可按需返回 `Int`（受影响行数）/`Long`（新 Row ID）或 `Unit`（当前仓库大量 `upsert*`/`delete*` DAO 正常返回 `Unit`，批量插入可返回 `List<Long>`，如 `insertBookmarks`）；调用方在只需确认成功语义时不要对返回值做强假设。

### 2.3 原生表现层 (`ui/`)

- **严格不变式 (Strict Invariant)**：
  - Composable 函数与 ViewModel **绝对严禁直接访问 Room DAO 或执行原始文件 I/O**，所有数据读写必须经由 `data/repository/`。
  - 外层 Chrome（状态栏、控制坞、设置抽屉）与转场生命周期 100% 由原生 Compose 统管；内层 Canvas（WebView / Pager）仅作为受控光栅化排版画布。
- **`ui/reader/engine/` vs `ui/reader/chrome/` 职责隔离**：
  - `engine/`：只负责正文内容光栅化、WebView 宿主装配与触控捕获，不参与全屏遮罩、浮动外壳动画或全局可见性调度；
  - `chrome/`：负责全屏 Insets 避让、屏幕常亮、弹簧动画悬浮控制坞、原生状态栏绘制。

---

## 3. 新代码选址决策树 (Code Placement Decision Tree)

当需要新增类、函数或数据结构时，按以下决策流裁决放置包路径。**若新逻辑属于 CPU 密集解析/清洗/压缩/大表映射，优先评估放入 Rust `core/native/rust/crates/aperire-core` 并通过 `ffi.rs` 暴露 UniFFI 接口，再由 `data/` 门面调用**，而不是在 Kotlin 侧重写一套平行实现。

```mermaid
flowchart TD
    Start(["新增需求 / 新代码实体"]) --> IsPureKotlin{"是否需要访问 Android Context / View<br/>或 Compose UI 状态？"}

    %% 纯 Kotlin 分支 -> domain
    IsPureKotlin -- "否 (100% 纯 Kotlin)" --> DomainRouter{"业务所属领域上下文？"}

    DomainRouter -- "图书内容 / 章节 / 大纲 / 进度 / 存储异常" --> D_Book["<b>domain/book/</b><br/>Book, Chapter, Annotation, BookStorageException"]
    DomainRouter -- "书源扩展契约 / 远程作品与章节模型" --> D_Ext["<b>domain/extension/</b><br/>ExtensionContracts, ExtensionModels"]
    DomainRouter -- "藏书馆 / 书架与分类 / 扫描导入 / 历史" --> D_Library["<b>domain/library/</b><br/>Bookshelf, CategoryAutoRule, Transfer, ReadingHistory"]
    DomainRouter -- "阅读统计与趋势汇聚" --> D_Stats["<b>domain/stats/</b><br/>ReadingStatistics"]
    DomainRouter -- "阅读引擎专属 (输入配置 / 算子 / 协议)" --> ReaderRouter{"阅读器内部职责细分？"}
    ReaderRouter -- "排版配置 / 搜索 / TTS / 跳转栈" --> D_ReaderCore["<b>domain/reader/</b><br/>ReadingSettings, BookSearchModels, TtsModels, ReadingJumpHistory"]
    ReaderRouter -- "无状态物理几何 / 翻页 / 数学换算算子" --> D_Math["<b>domain/reader/</b><br/>ReaderSeekMath, ReaderGestureMath, PageTurnMath, ReaderPathMath"]
    ReaderRouter -- "Native 与 WebView 跨端 IPC 通信契约" --> D_Protocol["<b>domain/reader/</b><br/>EpubBridgeProtocol"]

    DomainRouter -- "神经 TTS 运行时状态契约" --> D_AI["<b>domain/ai/</b><br/>AiModels (AiRuntimeStatus)"]
    DomainRouter -- "应用全局外观 / 云配置 / 更新 / 诊断" --> D_System["<b>domain/system/</b><br/>AppearanceSettings, CloudSync, UpdateSettings, DiagnosticLogSanitizer"]

    %% 平台依赖分支 -> data 或 ui
    IsPureKotlin -- "是 (依赖平台能力)" --> PlatformRouter{"是否涉及磁盘 I/O、数据库、<br/>文件流或云端同步？"}

    PlatformRouter -- "是 (持久化 / 解析 / 供给)" --> DataRouter{"数据流向与职责？"}
    DataRouter -- "Room 数据库表与 DAO" --> D_Db["<b>data/db/</b><br/>Entity, Dao, AppDatabase"]
    DataRouter -- "DataStore 响应式偏好" --> D_Store["<b>data/preferences/</b><br/>*SettingsStore, CryptoEngine"]
    DataRouter -- "会话池与解析/导出 UniFFI 门面" --> D_Parser["<b>data/parser/</b><br/>BookSessionPool, BookArchiveOpener, TxtParser, EpubChapterPipeline"]
    DataRouter -- "业务聚合与 StateFlow 供给" --> D_Repo["<b>data/repository/</b><br/>BookRepository, BookLibraryService"]
    DataRouter -- "云端同步与传输" --> D_Remote["<b>data/remote/</b><br/>Google Drive / OneDrive / WebDAV / S3"]
    DataRouter -- "QuickJS 扩展运行时与热更下载" --> D_ExtData["<b>data/extension/</b><br/>ExtensionJsRuntime, ExtensionHttpBridge, ExtensionRepositoryManager"]

    PlatformRouter -- "否 (界面呈现 / 交互动效)" --> UiRouter{"视图呈现形态与层级？"}
    UiRouter -- "全屏业务界面与 ViewModel" --> U_Screen["<b>ui/library/ · ui/reader/ · ui/settings/</b><br/>Screens, ViewModels"]
    UiRouter -- "排版画板、GPU 翻页与 WebView 宿主" --> U_Canvas["<b>ui/reader/engine/</b><br/>ReaderCanvas, ReaderWebCanvas, NativePageTurnController, BookAssetProvider"]
    UiRouter -- "通用原子 / 分子级基础组件" --> U_Comp["<b>:core:designsystem · ui/designsystem/kit/</b><br/>AperireListGroup / AperireListItems, AperireButtonGroup, AperireDockSurface<br/>（业务耦合组件留于 :app · ui/components/）"]
    UiRouter -- "类型安全导航路由拓扑" --> U_Nav["<b>:app · ui/navigation/</b><br/>Navigation, Routes"]
    UiRouter -- "动态色彩引擎与物理动效" --> U_Theme["<b>:core:designsystem · ui/designsystem/theme/</b><br/>DynamicColorEngine, MotionTokens"]
```

---

## 4. 单元测试 1:1 镜像对齐准则 (Test Mirroring Protocol)

为确保工程测试视图导航顺畅、快捷键跳转 (`Cmd+Shift+T`) 100% 顺畅并保证模块内 `internal` 可见性自洽：

- 每个 Gradle 模块的单元测试置于各自模块的 `src/test/java/com/dollchestra/aperire/...`；
- **目录结构必须与对应模块 `src/main/java/` 下被测代码保持 1:1 严格路径对称**；
- 测试类命名严格遵循 `{TargetClass}Test.kt`（无头 Compose UI 测试为 `{FeatureOrComponent}UiTest.kt`）规范。

| 被测生产源码路径 | 对称单元测试路径 |
| :--- | :--- |
| `core/domain/.../domain/reader/ReaderSeekMath.kt` | `core/domain/src/test/.../domain/reader/ReaderSeekMathTest.kt` |
| `core/domain/.../domain/reader/ReaderGestureMath.kt` | `core/domain/src/test/.../domain/reader/ReaderGestureMathTest.kt` |
| `core/domain/.../domain/reader/EpubBridgeProtocol.kt` | `core/domain/src/test/.../domain/reader/EpubBridgeProtocolTest.kt` |
| `core/data/.../data/parser/epub/EpubChapterPipeline.kt` | `core/data/src/test/.../data/parser/`（经 `BookArchive` 等调用方与 `GoldenCorpusExportTest` / `RustDomainParityTest` 覆盖） |
| `core/data/.../data/parser/TxtParser.kt` | `core/data/src/test/.../data/parser/TxtParserTest.kt` |
| `core/native/rust/crates/aperire-core/src/parser/*.rs` | 同 crate 内 `#[cfg(test)]` 或 `crates/aperire-core/tests/{golden_corpus,edge_cases}.rs`（`cargo test`） |
| `core/designsystem/.../ui/designsystem/kit/AperireButtonGroup.kt` | `core/designsystem/src/test/.../ui/designsystem/kit/AperireButtonGroupTest.kt` |
| `app/.../ui/reader/ReaderViewModel.kt` | `app/src/test/.../ui/reader/ReaderViewModelTest.kt` |
