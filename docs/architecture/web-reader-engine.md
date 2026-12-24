# 统一 Web 阅读引擎与跨端渲染架构 (Web Reader Engine)

[← 返回架构总览](overview.md) · [格式解析与导入管线 →](book-ingestion-and-parsers.md)

本文档遵循信息金字塔编排规范，详细阐述 Aperire 的 **Web 富文本与纯文本统一阅读引擎与跨端渲染架构**。该系统将 **Android 原生宿主中枢**（`ReaderCanvas`, `ReaderWebCanvas`, `ReaderCoverCanvas`, `NativePageTurnController`, `BookAssetProvider`, `WebEngineController`, `WebEngineBridge`）与 **Web 渲染微内核**（`web-reader/src/` 编译产物 `reader-bridge.js`，运行于常驻 App Shell `shell.html`）熔铸为一个闭环系统，实现全格式本地图书（EPUB / MOBI / AZW3 / AZW / FB2 / TXT）与用户自安装外部扩展在线连载的高性能光栅化渲染、分页/滚动/竖排 RTL 无刷新热重排、Native GPU 仿真翻页及无缝手势交互。

---

## 1. 终端结构直出与章节舞台契约 (Terminal Structured Output & Stage Contract)

为杜绝二次 DOM 重排与中间对象树转换带来的内存开销与跨端漂移，Aperire 全面推行 **数据层终端结构直出原则 (Terminal Structured Output)**。

### 1.1 核心设计准则

1. **数据层终结清洗**：所有格式（EPUB、MOBI、AZW3、AZW、FB2、TXT 与外部扩展在线章节）在 Data 层完成编码嗅探、分章、正文清洗、绝对路径变基、简繁转换（可选）与排版结构包装，向下游直接供给开箱即用的 `ChapterBundlePayload`（标准 `<section class="mr-chapter">` HTML + 作用域内联 CSS）。
2. **排版样式绝对收敛**：正文节点不携带破坏排版的硬编码样式（如全角空格缩进 `　　`），所有字号、行距、段距、首行缩进、空行规则与竖排书写模式由 Web Reader CSS 全局变量与主题系统统一调度。

### 1.2 标准章节节点规范 (`<section class="mr-chapter">`)

所有章节的顶层容器严格包装为统一格式：

```html
<section class="mr-chapter" id="chapter-$chapterIndex" data-chapter-index="$chapterIndex">
    <!-- 章节标题 (可选) -->
    <h2>第一章 标题文本</h2>

    <!-- 正文段落 -->
    <p>段落内容一...</p>
    <p>段落内容二...</p>

    <!-- 插图容器 (EPUB / MOBI / 富文本) -->
    <div class="mr-image-container mr-block-img">
        <img class="viewport-img" src="/images/illus_1.jpg" width="1200" height="1600" alt="" />
    </div>
</section>
```

#### 属性契约：
- **`class="mr-chapter"`**：Web Reader 舞台管理器据此执行精准章节提取与单章舞台原子替换。
- **`id="chapter-$chapterIndex"` 与 `data-chapter-index`**：为 Web 微内核提供 $O(1)$ 的章节 DOM 索引，支持跨章寻址、锚点跳转（`#anchor`）、搜索高亮与 TTS 段落定位。
- **固有尺寸注入**：图片节点在 Data 层通过 `EpubImageHeaderParser` 嗅探真实宽高并注入 `width` / `height` 属性，根除渲染期累积布局偏移（CLS）。

### 1.3 各数据源直出落地
- **EPUB / MOBI / AZW3 / AZW / FB2 管道 (`EpubChapterPipeline` / `Fb2HtmlConverter` + `BookArchive`)**：
  - *多切片合并与锚点隔离*：逻辑章节由多个物理 XHTML/切片（`|` 拼接）组成时，在内存单遍清洗并合并，同时隔离重复锚点 ID；支持展开自闭合非空 XHTML 标签、提升 `<body>` 样式、变基相对链接与根相对 CSS URL，以及处理单图 SVG 包装与固定版式视口缩放。
  - *语言与书写方向归一*：规范化 `dc:language` 为 BCP-47 并随 `ChapterBundlePayload` 下发；OPF/MOBI EXTH 的 `primaryWritingMode` / `pageProgressionDirection` 由 `ResolvedWritingLayout` 结合用户偏好与书籍语言（如阿拉伯语 RTL）统一解析。
  - *脚本剥离与安全隔离*：彻底剥离第三方 `<script>` 与内联事件，杜绝 XSS 与未知脚本阻塞。
- **TXT 管道 (`TxtParser` + `TxtChapterSplitter`)**：
  - *统一会话池无锁切片*：通过 `BookSessionPool` 持有的 `BookReadChannel` 按字节偏移局部读取并包装 `<section class="mr-chapter">`，详见 [txt-pipeline.md](txt-pipeline.md)。
- **外部扩展在线连载管道 (`OnlineChapterAssetLoader` + `ExtensionHtmlBridge`)**：
  - *按需拉取与缓存命中*：优先命中 `remote_chapter_cache` 本地文件；未命中时经 `ExtensionRepositoryManager` 拉取远程章节、清洗危险标签并保留 `<ruby>` 与着重号语义，外部图片通过 `ext-img/` 代理路径由无 Cookie 客户端拉取。
  - *保守预加载策略*：对在线流式书籍开启 `conservativePreload`，限制相邻章节激进预取，避免触发源站限流。

---

## 2. 系统边界、物理拓扑与端到端九大核心模块

### 2.1 跨端物理实体拓扑图 (L1)

```mermaid
flowchart LR
    subgraph UserInput ["用户交互入口"]
        Touch["用户屏幕触控<br/>(滑动 / 翻页 / 长按选区)"]
        HardwareKey["物理音量键<br/>(硬件按键)"]
    end

    subgraph NativeContainer ["Android 原生宿主容器 (Compose / Native)"]
        MainActivity["按键拦截入口<br/>(VolumeKeyDispatcher)"]
        Controls["原生阅读外壳<br/>(TopBar / Dock / Search / TTS / Settings)"]
        CanvasCoord["画布协调器<br/>(ReaderCanvas 封面/翻页/正文编排)"]
        CoverLayer["原生封面层<br/>(ReaderCoverCanvas)"]
        PageTurnLayer["Native GPU 翻页层<br/>(NativePageTurnController & Overlay)"]
        HostCanvas["渲染宿主容器<br/>(ReaderWebCanvas / ReaderWebView)"]
        Indicator["悬浮阻尼指示器<br/>(DampedPullOverlay)"]

        subgraph L2Engine ["状态与引擎中枢"]
            ReaderVM["ReaderViewModel<br/>(业务 SSOT / 进度防抖 / TTS & 搜索)"]
            EngineController["WebEngineController<br/>(常驻 Shell 状态机 · 差量切片调度)"]
            BridgeHandler["WebEngineBridge<br/>(JNI 跨端事件网关)"]
        end

        AssetGate["本地资产网关<br/>(BookAssetProvider 虚拟域拦截)"]
        SessionPool["统一会话池<br/>(BookSessionPool · Archive / TXT Channel)"]
    end

    subgraph WebSandbox ["Chromium 沙箱 (常驻 shell.html)"]
        WebKernel["Web Reader 渲染微内核<br/>(reader-bridge.js / L0~L6 架构)"]
    end

    Touch -->|"水平/垂直手势与选区"| WebKernel
    Touch -->|"仿真/覆盖翻页拖拽"| PageTurnLayer
    Touch -->|"垂直边界越界截断"| HostCanvas
    HardwareKey --> MainActivity --> CanvasCoord --> EngineController --> BridgeHandler --> WebKernel
    WebKernel -->|"TAP_CENTER 唤醒"| BridgeHandler --> EngineController --> ReaderVM --> Controls
    CoverLayer -.->|"淡出消融"| HostCanvas
    HostCanvas -.->|"PixelCopy GPU 快照"| PageTurnLayer

    EngineController --> BridgeHandler -->|"Inbound 指令 (ConfigureBook / Navigate / Settings)"| WebKernel
    WebKernel -->|"Outbound 事件 (ReaderBridge)"| BridgeHandler --> EngineController
    EngineController -->|"NAV_ACK / 进度 / 选区"| ReaderVM
    WebKernel -->|"水平 DampedPull"| BridgeHandler --> EngineController --> Indicator
    HostCanvas -->|"垂直 EdgeEffect & 阻尼"| Indicator

    AssetGate <-->|"引用计数复用"| SessionPool
    WebKernel <-->|"虚拟域 https://reader.aperire.local/"| AssetGate
```

---

### 2.2 端到端核心功能模块协作拓扑图 (L2)

```mermaid
flowchart TB
    subgraph UIChromeSpace ["外壳与视觉转场域 (Shell & Visual Effects)"]
        M2["<b>M2 外壳控制与沉浸视口</b><br/>(Chrome / Panels / StatusBar)"]
        M8["<b>M8 零白屏启动与共享转场</b><br/>(Cover & Transition Engine)"]
        M9["<b>M9 Native GPU 翻页动效引擎</b><br/>(PixelCopy / AGSL Curl / Cover)"]
    end

    subgraph CoreEngineSpace ["核心排版与状态控制中枢 (Core Engine & State)"]
        M1["<b>M1 手势与交互控制</b><br/>(Gestures, Selection & EdgeRails)"]
        M3["<b>M3 统一画布与排版渲染</b><br/>(Unified Stage, Cache & Highlights)"]
        M4["<b>M4 寻址导航与常驻 Shell 状态机</b><br/>(WebEnginePhase & Epoch Watchdog)"]
        M6["<b>M6 样式主题与动态排版</b><br/>(Theme, Fonts & Read-Zone Dimmer)"]
    end

    subgraph HostGatewaySpace ["跨端通信与资产管道 (Host Gateways & Pipeline)"]
        M5["<b>M5 跨端通信与切片调度</b><br/>(IPC Bridge & Slice Dispatcher)"]
        M7["<b>M7 资产供给与统一会话池</b><br/>(BookAssetProvider & BookSessionPool)"]
    end

    M1 -.->|"手势意图 / 阻尼进度 / 选区"| M2
    M1 -->|"翻页动作"| M3
    M1 -->|"仿真/覆盖拖拽"| M9
    M1 -->|"阻尼越界切章"| M4
    M8 -->|"渐隐消融交接"| M3
    M9 <-->|"GPU 快照 / VSync & VisualState 交接"| M3
    M4 <-->|"ConfigureBook / Navigate / NAV_ACK"| M5
    M6 -->|"CSS 变量与字体切片"| M5
    M5 <-->|"强类型 Inbound / Outbound"| M3
    M7 -->|"虚拟域 https://reader.aperire.local/ 拦截"| M3
```

---

### 2.3 核心功能模块 ✕ 全链路文件映射矩阵 (L4)

| 模块代号与名称 | Native 端核心文件 | Web 微内核核心文件 | 核心契约与职责边界 |
| :--- | :--- | :--- | :--- |
| **M1 手势与交互控制** | [`ReaderCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCanvas.kt)<br/>[`ReaderGestureMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderGestureMath.kt)<br/>[`ReaderEdgeRailMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderEdgeRailMath.kt)<br/>[`SelectionAnchorMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/SelectionAnchorMath.kt)<br/>[`DampedPullOverlay.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/DampedPullOverlay.kt)<br/>[`ReaderWebView.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderWebView.kt)<br/>[`ReaderHardwareEffects.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderHardwareEffects.kt) | [`gestures.ts`](../../web-reader/src/gestures.ts) `[L5]`<br/>[`selection.ts`](../../web-reader/src/selection.ts) `[L5]` | **SSOT 纯数学模型 + 跨端对齐**<br/>Native 掌管物理常量、边缘滑轨（`ReaderSideEdgeRails`）与垂直 120Hz 越界截断；Web 掌管水平拖拽、选区锚点上报与 0ms 本地热区判定。 |
| **M2 外壳控制与沉浸视口** | [`ReaderScreen.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderScreen.kt)<br/>[`ReaderTopBar.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderTopBar.kt) · [`ReaderDock.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderDock.kt)<br/>[`ReaderSearchCapsuleFlight.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderSearchCapsuleFlight.kt) · [`ReaderSearchSheet.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderSearchSheet.kt)<br/>[`ReaderStatusBar.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderStatusBar.kt) · [`ReaderNavigationSheet.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderNavigationSheet.kt)<br/>[`ReaderSearchSheet.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderSearchSheet.kt) · [`ReaderTtsPanel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderTtsPanel.kt) · [`ReaderTtsSheet.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderTtsSheet.kt)<br/>[`ReaderFootnotePopover.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderFootnotePopover.kt) · [`ReaderAutoTurnPanel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderAutoTurnPanel.kt) · [`ReaderBrightnessPanel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderBrightnessPanel.kt)<br/>[`ReaderProgressPanel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderProgressPanel.kt) · [`ReaderSelectionToolbar.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderSelectionToolbar.kt)<br/>[`ReaderJumpTrailOverlay.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderJumpTrailOverlay.kt) · [`ReaderSideEdgeRails.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderSideEdgeRails.kt)<br/>[`ReaderSettingsPanel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/settings/ReaderSettingsPanel.kt) | *(无)* | **100% 原生 Compose 纯外壳**<br/>统一底部胶囊坞状态机（`ReaderBottomBarMode`：`Hidden` / `Controls` / `Search` / `ReadAloud`）与搜索胶囊飞行动画（`ReaderSearchCapsuleFlight`）实现搜索、朗读面板与主 Dock 无缝衔接；其余涵盖全屏 Insets 避让、目录/书签、亮度、进度、选区、跳转轨迹与排版设置面板。 |
| **M3 统一画布与排版渲染** | [`ReaderCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCanvas.kt)<br/>[`ReaderWebCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderWebCanvas.kt) | [`stage/layout-base.ts`](../../web-reader/src/stage/layout-base.ts) `[L4]`<br/>[`stage/paged-layout.ts`](../../web-reader/src/stage/paged-layout.ts) `[L4]`<br/>[`stage/scroll-layout.ts`](../../web-reader/src/stage/scroll-layout.ts) `[L4]`<br/>[`stage/cache.ts`](../../web-reader/src/stage/cache.ts) `[L4]`<br/>[`stage/blank-lines.ts`](../../web-reader/src/stage/blank-lines.ts) `[L4]`<br/>[`stage/read-zone-dimmer.ts`](../../web-reader/src/stage/read-zone-dimmer.ts) `[L4]`<br/>[`search-highlight.ts`](../../web-reader/src/search-highlight.ts) · [`tts-highlight.ts`](../../web-reader/src/tts-highlight.ts) `[L4]`<br/>[`utils.ts`](../../web-reader/src/utils.ts) / [`motion.ts`](../../web-reader/src/motion.ts) `[L1]` | **正文排版光栅化与高亮叠加**<br/>统一多栏分页、垂直滚动与竖排 RTL 排版；有界内存 `ChapterCache`；支持空行规则、阅读区压暗、搜索命中与 TTS 朗读实时高亮。 |
| **M4 寻址导航与常驻 Shell 状态机** | [`ReaderViewModel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderViewModel.kt)<br/>[`ReaderSeekMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderSeekMath.kt)<br/>[`ReaderPathMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderPathMath.kt)<br/>[`ReadingJumpHistory.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReadingJumpHistory.kt)<br/>[`WebEngineController.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/WebEngineController.kt) | [`stage/index.ts`](../../web-reader/src/stage/index.ts) `[L4]` (`StageManager`)<br/>[`index.ts`](../../web-reader/src/index.ts) `[L6]` (`Mediator` 路由) | **常驻 App Shell + 代际锁防倒流**<br/>`WebEnginePhase` 四态机驱动 `ConfigureBook`（含 `bookUuid` 与规范化 BCP-47 `language`）+ `Navigate`（零文档重载），支持 `#anchor` 寻址、语言热切换锚点保持（`scheduleReanchor`）、跳转回溯栈、`seekRequestId` 进度锁、5.0s 看门狗与 `webViewRecreateEpoch` 崩溃重建。 |
| **M5 跨端通信与切片调度** | [`EpubBridgeProtocol.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/EpubBridgeProtocol.kt)<br/>[`WebEngineBridge.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/WebEngineBridge.kt) | [`bridge.ts`](../../web-reader/src/bridge.ts) `[L3]`<br/>[`types.ts`](../../web-reader/src/types.ts) `[L0]` | **强类型 IPC 与差量分发**<br/>Palette / Typography / Mode / Gestures / CustomCss 切片 Hash 差量过滤，未就绪指令队列缓冲，JavaBridge 线程切主线程与异常熔断。 |
| **M6 样式主题与动态排版** | [`ReaderTheme.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderTheme.kt)<br/>[`ReaderSettingsViewModel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/settings/ReaderSettingsViewModel.kt)<br/>[`reader-theme.css`](../../app/src/main/assets/reader/reader-theme.css) | [`theme.ts`](../../web-reader/src/theme.ts) `[L3]`<br/>[`store.ts`](../../web-reader/src/store.ts) `[L2]` | **0 刷新即时 CSS 变量重排**<br/>响应式更新 `:root` 变量与 `html[lang]`（触发字体回退与 CJK/西文标点排版规则）、默认 `TextAlignMode.Auto` 对齐、用户自定义字体（`__aperire/fonts/`）与自定义 CSS、暗色图片压暗及章节内联样式回收。 |
| **M7 资产供给与统一会话池** | [`BookSessionPool.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookSessionPool.kt)<br/>[`BookArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/BookArchive.kt)<br/>[`EpubChapterPipeline.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubChapterPipeline.kt)<br/>[`ChineseScriptConverter.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/ChineseScriptConverter.kt)<br/>[`BookAssetProvider.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/BookAssetProvider.kt)<br/>[`BookWebViewClient.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/BookWebViewClient.kt)<br/>[`ReaderEngineWarmup.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderEngineWarmup.kt) | *(无)* | **零落盘流式供给与会话复用**<br/>`https://reader.aperire.local/` 虚拟域拦截常驻 `shell.html`、章节 Bundle、图片、`__aperire/fonts/` 字体与外部扩展代理图；通过 `BookSessionPool` 复用 EPUB/MOBI 归档句柄与 TXT `BookReadChannel`，支持可选简繁转换与内存压力回收。 |
| **M8 零白屏启动与共享转场** | [`ReaderCoverCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCoverCanvas.kt)<br/>[`EpubCoverSniffer.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubCoverSniffer.kt)<br/>[`ReaderCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCanvas.kt) | *(无)* | **首屏视觉连续性**<br/>书架卡片共享元素展开，Chapter 0 原生位图 120fps 瞬时呈现，后台静默预热正文，渐隐消融无缝交接。 |
| **M9 Native GPU 翻页动效引擎** | [`NativePageTurnController.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/NativePageTurnController.kt)<br/>[`NativePageTurnOverlay.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/NativePageTurnOverlay.kt)<br/>[`PageTurnMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/PageTurnMath.kt) | *(通过 `onPageVisualSettled` 协同)* | **零闪烁硬件翻页覆盖层**<br/>通过 GPU `PixelCopy` 捕获与硬件合成器像素一致的书页快照（规避软件 `WebView.draw` 触发布局抖动），翻页特效延伸至全屏边到边覆盖；受净空门禁 + 2 帧 VSync 保护，结合 `WebView.postVisualStateCallback` 与单调 generation 实现仿真卷曲（API 33+ AGSL Curl，API 28–32 回退 Canvas 几何卷曲 `drawFallbackCanvasCurl`）、覆盖与平移翻页；省电模式（`LocalPowerSaveMode`）下仍保留原生翻页能力。 |

---

### 2.4 Android 原生单向分层依赖规范与四大红线

```mermaid
flowchart TD
    UI["<b>视图与展现层 (UI Layer)</b><br/>ReaderScreen · chrome/ · engine/"]
    Controller["<b>业务状态与调度层 (Controller Layer)</b><br/>ReaderViewModel · WebEngineController"]
    Domain["<b>领域契约与纯算法 (Domain Layer)</b><br/>:core:domain · domain/reader/"]
    Data["<b>数据与资产管道 (Data Layer)</b><br/>:core:data · data/parser/ · Repository"]

    UI -->|"观察只读状态流 / 派发用户意图"| Controller
    Controller -->|"依赖协议契约 / 执行无状态数学计算"| Domain
    Controller -->|"驱动章节寻址 / 复用会话池资产"| Data
    Data -.->|"交付终态结构化内容并映射为实体"| Domain
    UI -.->|"消费无状态纯数学与度量实体"| Domain
```

系统严格恪守以下四条架构红线（Architectural Invariants）：

1. **领域纯计算层（`:core:domain`）零框架依赖红线**：100% 纯 JVM Kotlin 逻辑，编译期禁止引入任何 `android.*` 或 Compose UI 依赖。
2. **展现层（UI Layer）零越权 I/O 红线**：Composable 视图树与 ViewModel 严禁直接访问 Room DAO 或执行原始外部 SAF 文件 I/O，所有资产读取统一收敛至 `BookAssetProvider` / `BookSessionPool` 与仓储层。
3. **数据访问层（Data Layer）终态输出红线**：解析管道必须直接输出已完成多切片合并、路径变基与 `<section class="mr-chapter">` 包装的终态载荷，严禁将 DOM 重组负担推给 Web 端。
4. **状态与调度层（State Layer）代际锁与看门狗红线**：跨端寻址、翻页快照与设置同步均绑定单调递增代际号（`seekRequestId` / `transitionGeneration` / `AtomicLong`），并配看门狗超时兜底释放，彻底消除状态倒流与死锁。

---

### 2.5 Web 渲染微内核单向无环编译 DAG 与三大导入禁令

```mermaid
flowchart TD
    L6["<b>L6 入口装配层 (index.ts)</b><br/>Mediator 路由 · ConfigureBook / Navigate 分发 · 崩溃后重连"]
    L5["<b>L5 交互与选区层 (gestures.ts / selection.ts)</b><br/>触控状态机 · 阻尼量测 · 本地热区 · 文本选区几何定位"]
    L4["<b>L4 舞台排版与高亮层 (stage/ · search-highlight.ts · tts-highlight.ts)</b><br/>StageManager · 分页/滚动/竖排 RTL · 有界 ChapterCache · 检索/朗读高亮"]
    L3["<b>L3 呈现与通信网关 (bridge.ts / theme.ts)</b><br/>IPC 队列与节流 · 纯 DOM 呈现 (:root 变量 / Class / 样式回收)"]
    L2["<b>L2 响应式状态中枢 (store.ts)</b><br/>SSOT 全局状态机 · 不可变切片 · subscribeKey 订阅"]
    L1["<b>L1 无状态工具与动效 (utils.ts / motion.ts)</b><br/>DOM 探查 · 位图 GPU 解码 · 合成器动画控制"]
    L0["<b>L0 底层契约与常量 (types.ts)</b><br/>强类型指令/事件契约 · 物理常量哨兵 · 纯枚举"]

    L6 --> L5 & L4 & L3 & L2
    L5 --> L4 & L3 & L2 & L1
    L4 --> L3 & L2 & L1
    L3 --> L2 & L0
    L2 --> L0
    L1 --> L0
```

三大导入禁令：
1. **L4 排版层剥离 Bridge**：排版引擎自身不直接 import `bridge.ts`，所有切章与跨端进度汇报统一经回调由 `StageManager` / `index.ts` 调度。
2. **L3 单向呈现层不反向写状态**：`theme.ts` 纯响应式订阅 Store 更新 DOM，严禁反向修改 Store。
3. **L0 契约绝对纯净**：仅保留类型声明与无副作用常量，禁止引入任何业务逻辑或运行时 DOM 操作。

---

## 3. L4 排版引擎内部协作与有界缓存 (`ChapterCache`)

```mermaid
flowchart TB
    StageManager["<b>StageManager (stage/index.ts)</b><br/>全局章节索引 · 视口/滚动监听 · 跨章原子置换 · 高亮协调"]

    subgraph Engines ["排版执行引擎 (Layout Engines)"]
        Base["<b>layout-base.ts</b><br/>公共视口度量与锚点/段落定位基类"]
        Paged["<b>paged-layout.ts</b><br/>水平多栏分页 · 竖排 RTL · fromX 拖拽与弹性回弹"]
        Scroll["<b>scroll-layout.ts</b><br/>垂直单章滚动 · 按屏平滑滚动 · 视口段落二分探查"]
    end

    subgraph Enhancers ["渲染增强与有界缓存"]
        Cache["<b>cache.ts (ChapterCache)</b><br/>有界 Bundle 缓存 (默认 10章/2MB · 扩展 20章/4MB)<br/>预构建 DOM 切片 (最多 2 章) · 错峰闲时预热"]
        Helpers["<b>blank-lines.ts · read-zone-dimmer.ts</b><br/>空行规则标注 · 阅读区聚焦压暗"]
    end

    StageManager --> Paged & Scroll
    Paged & Scroll --> Base
    StageManager --> Cache & Helpers
```

### 有界两级内存缓存预算 ([`web-reader/src/stage/cache.ts`](../../web-reader/src/stage/cache.ts))：
- **L1 有界章节载荷缓存 (`bundleCache`)**：按章节数与估算字节数双重封顶（默认 `DEFAULT_MAX_CACHED_CHAPTERS = 10` / `DEFAULT_MAX_CACHE_BYTES = 2MB`，扩展模式 `20` 章 / `4MB`），超限时按距当前锚点章最远距离淘汰，杜绝数千章长篇小说内存持续增长。
- **L2 预构建 DOM 切片 (`preparedSections`)**：严格限制最多缓存 `MAX_PREPARED_SECTIONS = 2` 个相邻章节的离屏 `<section>`（且受单章 `96KB` / `600` 子节点上限保护），经 `requestIdleCallback` 错峰构建并限额预热图片（每章 `3~8` 张），防止长篇或插图密集书籍触发 WebView OOM 或主线程掉帧。

---

## 4. 运行时核心时序流图 (L3)

### 场景 A：常驻 App Shell 冷热启动与双层画布转场

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant Screen as ReaderScreen
    participant Cover as ReaderCoverCanvas
    participant WebCanvas as ReaderWebCanvas
    participant Warmup as ReaderEngineWarmup
    participant Ctrl as WebEngineController
    participant Web as 常驻 App Shell (shell.html)
    participant VM as ReaderViewModel

    User->>Screen: 点击书架卡片进入
    Screen->>Screen: 立即锁定沉浸视口 Insets

    par 前台：原生封面共享元素展开 (若含封面章)
        Screen->>Cover: 挂载并渲染封面位图
        Cover-->>User: 承接 SharedTransition 展开动画
    and 后台：复用预热常驻 App Shell 并切换书籍
        Screen->>WebCanvas: 挂载目标正文起始章
        WebCanvas->>Warmup: acquire(context) 复用已载入 shell.html 的 WebView
        Warmup-->>WebCanvas: 返回就绪的 ReaderWebView (MutableContextWrapper 换绑 Activity)
        WebCanvas->>Ctrl: attach / dispatch(PendingChapterDispatch)
        Ctrl->>Web: sendCommand(ConfigureBook + Palette/Typography + Navigate)
        Web->>Web: 通过虚拟域异步拉取 ChapterBundlePayload 并原子置换舞台
        Web->>Ctrl: ReaderBridge.onNativeEvent("NAV_ACK", {requestId, chapterIndex})
        Ctrl->>VM: onNavigationAck() 解锁就绪状态
    end

    User->>Cover: 点击/滑动翻入正文
    Cover->>VM: switchChapter(targetIndex)
    VM->>Cover: 封面淡出消融，后台已就绪的 WebCanvas 瞬时承接
```

### 场景 B：排版设置实时热更新与 CSS 变量重排

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant Panel as ReaderSettingsPanel
    participant VM as ReaderSettingsViewModel
    participant Controller as WebEngineController
    participant Index as L6 index.ts
    participant Store as L2 readerStore
    participant Theme as L3 theme.ts

    User->>Panel: 调整字号 / 行距 / 主题色 / 自定义字体 / 翻页模式
    Panel->>VM: updateSettings(newSettings)
    VM->>VM: 单调代际防抖持久化至 ReadingSettingsStore
    VM-->>Controller: 响应 settingsFlow 广播
    Controller->>Controller: 对 Palette / Typography / Mode / Gestures / CustomCss 切片做 Hash 差量过滤
    Controller->>Index: sendCommand(变更的设置切片)
    Index->>Store: readerStore.update(...)
    Store-->>Theme: subscribeKey 响应式通知
    Theme->>Theme: 更新 :root CSS 变量与 HTML/Body Class (零 reload、保持阅读位)
```

### 场景 C1：Native GPU 快照翻页（仿真卷曲 / 覆盖 / 平滑翻页）

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant Overlay as NativePageTurnOverlay
    participant TurnCtrl as NativePageTurnController
    participant WebView as ReaderWebView
    participant Web as Web Reader Kernel

    Note over TurnCtrl,WebView: 静止就绪期：净空门禁通过 + 等待 2 帧 VSync 后经 PixelCopy 预捕当前页快照
    User->>Overlay: 按下拖拽或轻触翻页热区
    Overlay->>TurnCtrl: onDragStart / triggerAnimatedTurn (递增 transitionGeneration)
    TurnCtrl->>WebView: 通知 Web 端翻页 (turnWebPage) 并挂起底图就绪门禁
    Web->>Web: 同步切换至目标页码并汇报 onPageVisualSettled
    WebView-->>TurnCtrl: WebView.postVisualStateCallback 确认新帧已提交至 GPU 合成器
    TurnCtrl->>Overlay: 驱动 progress 动画 (AGSL Curl / Cover / Slide)
    Overlay-->>User: 60~120fps 硬件加速翻页，动画结束无缝撤除覆盖层并释放/轮换快照
```

### 场景 C2：垂直滚动模式——原生 Stretch EdgeEffect 与手势截断闭环

> API 28–30 通过 `EdgeEffectCompat` 驱动传统 Glow EdgeEffect 兼容回弹，API 31+ 呈现 Stretch 拉伸效果。

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant WebView as ReaderWebView (Native)
    participant Chromium as Chromium 合成器
    participant EdgeEffect as EdgeEffectCompat (API 31+ Stretch)
    participant Indicator as DampedPullOverlay (Compose)
    participant Haptic as Android HapticFeedback
    participant VM as ReaderViewModel

    User->>Chromium: 垂直上滑滚动正文 (120Hz 硬件加速，零 JS 拦截)
    Chromium-->>WebView: overScrollBy(deltaY > 0, scrollY >= scrollRangeY) 触底越界
    WebView->>WebView: 捕获 boundY，激活 isDampedActive = true

    loop 后续手指上滑拖拽 (isDampedActive 锁定)
        User->>WebView: MotionEvent.ACTION_MOVE
        Note over WebView,Chromium: 截断并 return true，正文完全冻结原位不漂移
        WebView->>EdgeEffect: onPullDistance(deltaDistance, displacement)
        EdgeEffect-->>WebView: Stretch (API 31+) / Glow 回弹渲染
        WebView->>Indicator: onOverscrollProgress(progress, "up")
        opt 达到阈值 (progress >= 1.0)
            WebView->>Haptic: 触发边界触感微震动
        end
    end

    alt 用户反向下滑取消
        User->>WebView: 反向下滑回退至原点 (rawPull <= 0)
        WebView->>EdgeEffect: finish() 归零并交还控制权给 Chromium
    else 用户松手释放 (ACTION_UP)
        User->>WebView: ACTION_UP
        WebView->>EdgeEffect: onRelease() 弹簧弹平
        WebView->>Indicator: onOverscrollRelease(triggered)
        opt 触发跨章 (triggered = true)
            WebView->>VM: 执行单章平滑切章
        end
    end
```

### 场景 D：常驻 App Shell 生命周期、全双工通信与崩溃自愈

```mermaid
sequenceDiagram
    autonumber
    participant Native as ReaderViewModel
    participant Controller as WebEngineController
    participant Bridge as WebEngineBridge
    participant Provider as BookAssetProvider
    participant Chromium as Chromium (shell.html)
    participant TS as Web 微内核 (index.ts / stage)

    Note over Native,TS: 阶段 1：常驻 App Shell 一次性装载 (WebEnginePhase: Detached -> AwaitingLoad -> LoadingDocument -> Ready)
    Controller->>Chromium: 仅首次加载 https://reader.aperire.local/__aperire/shell.html
    Chromium->>Provider: 请求 shell.html 与 reader-bridge.js / reader-theme.css
    Provider-->>Chromium: 从内置资产直出外壳与脚本
    TS->>Bridge: 发出 INIT_READY 事件并刷新 pendingCommands
    Bridge->>Controller: 状态跃迁至 Ready (记录 generation)

    Note over Native,TS: 阶段 2：切书 / 切章零重载调度
    Native->>Controller: 新书或跨章 Seek (携带单调 seekRequestId)
    opt 书籍 UUID 变化
        Controller->>Bridge: 发送 ConfigureBook(bookUuid, totalChapters, ...)
    end
    Controller->>Bridge: 发送 Navigate(requestId, chapterIndex, url, targetAnchor, ...)
    Bridge->>Chromium: evaluateJavascript(window.onReaderCommand(json))
    TS->>Provider: fetch 虚拟域章节 Bundle (JSON)
    Provider-->>TS: 返回清洗后 ChapterBundlePayload
    TS->>TS: 原子置换 #mr-active-stage、应用锚点/进度、调度邻章预热

    Note over Native,TS: 阶段 3：出站回执与崩溃自愈
    par 进度节流合并上报
        TS->>Bridge: PROGRESS_UPDATE (percent, charOffset, curPage, totPage)
    and 寻址确认
        TS->>Bridge: NAV_ACK (requestId, chapterIndex)
    end
    Bridge->>Controller: 切主线程派发事件
    Controller->>Native: 释放 activePendingEpoch 进度锁并更新 UiState
    Note over Chromium,Native: 若 WebView 渲染进程意外终止 (onRenderProcessGone)，递增 webViewRecreateEpoch 重建宿主并自动恢复当前章位
```

---

## 5. 核心跨端运行机制深潜

1. **[M7 资产供给] 上下文动态置换与预热池安全复用 (`MutableContextWrapper` & `ReaderEngineWarmup`)**：
   - 应用空闲阶段（`AppWarmupCoordinator`）使用 `ApplicationContext` 预初始化 `ReaderWebView` 并预载常驻 `shell.html`；挂载时通过 `MutableContextWrapper` 换绑当前 Activity 以支持系统文本选择菜单，退出时重置为 `ApplicationContext` 防止 Activity 泄漏，同时校验 WebView 状态并响应 `onTrimMemory` 回收空闲实例。
2. **[M4 常驻 App Shell] 零文档重载与渲染进程崩溃恢复**：
   - 切书与切章不再重新触发 `WebView.loadUrl` 装载整页文档，而是由 `WebEngineController` 在 `WebEnginePhase` 四态机约束下向常驻 `shell.html` 下发 `ConfigureBook` 与 `Navigate`，显著降低切章延迟并避免字体/脚本反复解析；当 Chromium 渲染进程异常崩溃时，递增 `webViewRecreateEpoch` 重建 WebView 并按最后确认位置无感恢复。
3. **[M9 原生 GPU 翻页] `PixelCopy` 快照生命周期与净空门禁**：
   - 为避免传统 `WebView.draw(Canvas)` 在软件路径引发排版挤压或字体闪烁，`NativePageTurnController` 仅在净空门禁（封面、设置抽屉、阻尼指示器均完全退场）放行且等待 2 帧 VSync 稳定后，通过 `PixelCopy` 捕获与屏幕合成器 100% 一致的硬件快照；翻页交接结合 `WebView.postVisualStateCallback` 确保底层目标页完成光栅化后再撤除覆盖层。
4. **[M3 排版与缓存] 单章独占舞台与有界预算淘汰**：
   - `#mr-active-stage` 保持单章独占自然文档流；`ChapterCache` 同时受章节数、字节数与预构建 DOM 上限约束，搭配单章切块上限（TXT `64KB`、EPUB/MOBI 合并上限 `96KB` / `8` 切片），从上下游双向收紧显存与堆内存峰值。
5. **[M7 资产与会话池] 虚拟域隔离与统一 `BookSessionPool`**：
   - `BookAssetProvider` 拦截 `https://reader.aperire.local/` 下的常驻 Shell、书籍章节、内嵌资源、`__aperire/fonts/` 自定义字体与外部扩展图片代理请求；底层通过 `BookSessionPool` 共享 `BookArchive`（EPUB/MOBI）与 TXT `BookReadChannel` 会话，消除阅读页、详情页、搜索与 TTS 间的重复打开/解压开销。
6. **[M1 手势交互] 水平分页、垂直滚动解耦与侧边滑轨**：
   - 水平分页支持 Web 本地 0ms 热区翻页、阻尼边界切章与 Native GPU 翻页协同；垂直滚动模式对 Web 端 `touchmove` 零拦截以保留 Chromium 原生滚动，仅在越界首帧由 `ReaderWebView` 接管并经 `EdgeEffectCompat` 驱动边缘回弹（API 31+ Stretch、API 28–30 Glow）；支持左右侧边滑轨快速调节亮度/翻页与三档阻尼灵敏度。
7. **[M6 样式主题] 内联 CSS 作用域垃圾回收与暗色适配**：
   - 章节内联 `<style>` 均绑定 `data-chapter-index`，在舞台原子置换、非连续跳章与切书重置时自动执行 `removeChapterStyles`，杜绝跨章样式污染；暗色主题下同步应用图片压暗系数与可选阅读区压暗（`read-zone-dimmer.ts`）。
8. **[WebView 105+ 兼容] 跨 API 28 与旧版 Chromium 渲染降级**：
   - `minSdk` 降至 API 28（Android 9）后，原生层 `ReaderWebView` 统一通过 `EdgeEffectCompat` 调用边缘拉伸、`Theme.kt` 对 API < 33 主题揭幕回退至 `clipPath` 裁切、`NativePageTurnOverlay` 对 API < 33 卷曲翻页回退至 Canvas 几何绘制、自定义字体回退在 API < 29 使用 `Typeface.createFromFile`；TTS/传输前台服务通过 `ServiceCompat.startForeground` 在 API < 29 传入类型 `0`。
   - Web 微内核在 `utils.ts` 对不支持 `:has()` 的 WebView 自动回退到等价的 DOM 嵌套检查（`queryBlocks` / `closestBlock`），对不支持 `behavior: 'instant'` 的环境回退至双参数 `window.scrollTo(left, top)` / `scrollBy`；`theme.ts` 同步注入 `--reader-fg-rgb` / `--reader-accent-rgb` 数值三元组以替代高版本 `color-mix()`。
   - 运行期检测到系统 WebView 主版本低于 `MIN_RECOMMENDED_WEBVIEW_MAJOR`（`105`）时，`ReaderWebCanvas` 在会话内一次性弹出 Toast 提示升级 WebView 并记录 `AppLog` 警告。
