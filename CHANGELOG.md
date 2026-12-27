# Changelog

All notable changes to **Aperire** are documented in this file.

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.9](https://github.com/sayakaho/Aperire/compare/v0.1.8...v0.1.9) (2026-12-28)

<!-- lang:en -->
### What's New
- **Seamless Cross-Chapter Page Turns**: Extended native snapshot page-turn effects (`Cover`, `Fade`, `Curl`) across chapter boundaries in seamless mode, with smooth fallback when hardware curl is unavailable.
- **Volume-Aware TOC & Fast Scroller**: Added a segmented fast scroller with smooth tap/hold scrubbing, live chapter preview cards, and top-level volume navigation for long tables of contents.
- **Expressive Menus & Botanical Visuals**: Upgraded popover menus and switches across the app to Material 3 Expressive, and added an animated wind-flower emblem with refined botanical atmosphere to Reading History ([#31](https://github.com/sayakaho/Aperire/pull/31)).
- **Smart Auto-Update & Parallel Refresh**: Made background app update checks lifecycle-aware with ETag caching, rate-limit backoff, and immediate checks on opt-in; added parallel online chapter update checks during bookshelf refresh and lazy parser upgrades on book open.
- **Unified Directory Import**: Merged scanned folder sections in the import screen into a single expandable segmented list.

### Improvements & Fixes
- **Reader Speed & Power Efficiency**: Accelerated paged/scroll turning, animations, and chapter switching; removed power-saver animation throttling and paused unseen ambient ticks on inactive tabs.
- **Transitions & Library Grouping**: Eliminated cover shared-element transition jitter and flicker, improved co-authored book grouping on the bookshelf, and fixed a state race when refreshing book details ([#37](https://github.com/sayakaho/Aperire/pull/37)).
- **Back Gesture & Launcher Icon**: Fixed non-predictive back completion inside sheets, popovers, and image viewers, restored the active launcher icon on Android 9–11 splash screens, and refined the monochrome launcher icon stroke weight ([#35](https://github.com/sayakaho/Aperire/issues/35)).
<!-- /lang:en -->

<details>
<summary>简体中文更新日志</summary>

<!-- lang:zh-CN -->
### 新功能
- **跨章无缝原生翻页**：在无缝跨章模式下打通原生翻页动效（覆盖、淡入淡出、仿真卷页），并在硬件卷页不可用时自动平滑回退。
- **分卷感知目录与分段快速滚动条**：目录新增分段快速滚动条，支持点击与长按平滑定位、实时章节预览浮卡及长目录顶层分卷跳转。
- **Expressive 菜单、开关与植物徽章**：全应用弹出菜单与开关升级至 Material 3 Expressive 规范，并为阅读历史页新增动态风车花徽章与植物氛围效果 ([#31](https://github.com/sayakaho/Aperire/pull/31))。
- **生命周期感知自动更新与并发刷新**：优化应用自动更新调度，支持 ETag 缓存、限流退避与开启即检；书架刷新支持并发检查网文新章节，并为存量书籍引入按需懒加载解析升级。
- **导入目录合并分组**：将书籍导入页的扫描目录区整合为统一的可展开分段列表。

### 改进与修复
- **阅读流畅度与功耗优化**：大幅提升分页/滚动翻页、动效与切章响应速度；移除省电模式对动效与预热的限制，并自动暂停非当前标签页的不可见环境动画。
- **封面过渡与书架分组修复**：消除开书封面过渡动画的抖动与闪烁，改进多作者合著书籍的书架分组逻辑，并修复书籍详情刷新时的状态竞争问题 ([#37](https://github.com/sayakaho/Aperire/pull/37))。
- **返回手势与启动图标修复**：修复弹窗、菜单与图库内非预测性返回手势被外层截获的问题，修复 Android 9–11 启动页图标显示异常，并微调单色桌面图标线条粗细 ([#35](https://github.com/sayakaho/Aperire/issues/35))。
<!-- /lang:zh-CN -->

</details>

**Full Changelog**: [`v0.1.8...v0.1.9`](https://github.com/sayakaho/Aperire/compare/v0.1.8...v0.1.9)

## [0.1.8](https://github.com/sayakaho/Aperire/compare/v0.1.7...v0.1.8) (2026-12-25)

<!-- lang:en -->
### What's New
- **Book Metadata Editor & Multi-Author Support**: Added a full-screen metadata editor with online API auto-fill, multi-role creators, multiple source URLs, and metadata injection on export; structured multi-author storage also enables per-author detail chips and smart bookshelf grouping.
- **Android 9 Compatibility**: Lowered the minimum supported Android version to Android 9 (API 28) and hardened compatibility for older WebView engines ([#34](https://github.com/sayakaho/Aperire/issues/34)).
- **App Icon Picker & Holiday Scheduling**: Customize the launcher icon in Appearance settings, with optional automatic icon switching for Christmas and Lunar New Year.
- **Interaction & Theme Controls**: Added global haptic feedback and predictive back gesture toggles in Appearance settings ([#33](https://github.com/sayakaho/Aperire/issues/33)), redesigned the theme preview header with a reveal-synced mode dock, and allowed preconfiguring AMOLED pure black while in light mode.
- **TTS Media Controls**: Enhanced system media playback controls and added an option to stop TTS automatically when exiting the reader.

### Improvements & Fixes
- **Reader Chrome & Page Turns**: Unified the floating dock capsule with smoother transitions to search and TTS panels, extended horizontal page-turn effects edge-to-edge while preserving native page turns in power-save mode, and reorganized secondary gallery actions into a dark HUD menu with adaptive artboards for transparent/SVG images.
- **Typography, RTL & Search**: Refined native reader typography with `Auto` alignment by default, improved book language propagation and RTL/vertical layout handling across formats, and fixed EPUB/legacy-charset search extraction so self-closing tags or encoding differences no longer miss matches ([#32](https://github.com/sayakaho/Aperire/issues/32)).
- **Startup & Parsing Performance**: Deferred non-critical initialization and removed eager main-thread I/O for faster app startup, alongside lazy archive initialization for MOBI and FB2 books.
- **UI Polish & Reporting**: Refined monochrome launcher icons and added a dedicated transparent notification icon, fixed switch-row ripple/tapping and splash/task behavior during app icon switching, and routed in-app bug reports directly to GitHub issue forms.
<!-- /lang:en -->

<details>
<summary>简体中文更新日志</summary>

<!-- lang:zh-CN -->
### 新功能
- **书本元数据编辑与多作者支持**：新增全屏元数据编辑器，支持在线检索自动填充、多角色创作者、多来源链接及导出时回写元数据；同步支持结构化多作者存储、详情页分作者标签跳转与智能分组。
- **兼容至 Android 9**：最低系统要求降至 Android 9（API 28），并增强对旧版 WebView 的兼容保障 ([#34](https://github.com/sayakaho/Aperire/issues/34))。
- **应用图标切换与节日换标**：支持在外观设置中切换多种应用图标样式，并可开启圣诞节与春节期间的自动节日图标切换。
- **交互与主题控制**：外观设置新增全局触感反馈与预测性返回开关 ([#33](https://github.com/sayakaho/Aperire/issues/33))，重设计主题预览头部与联动切换栏，并支持在浅色模式下预先切换 AMOLED 纯黑开关。
- **朗读媒体控制**：增强系统媒体通知栏控制体验，并新增退出阅读器时自动停止朗读的开关。

### 改进与修复
- **阅读器底栏与翻页体验**：统一底部悬浮胶囊栏并实现搜索与朗读面板的无缝过渡；横向翻页动效延伸至屏幕边缘（省电模式下保留原生翻页）；图库次要操作收纳进深色 HUD 更多菜单，并为透明/SVG 插画补全自适应画板。
- **排版、RTL 与全书搜索**：优化原生阅读排版细节并将对齐默认设为自动，修正多格式书籍语言与 RTL/竖排布局传递，修复 EPUB 自闭合标签及传统编码探测导致的全文搜索漏检问题 ([#32](https://github.com/sayakaho/Aperire/issues/32))。
- **启动与解析性能**：移除启动阶段的主线程阻塞 I/O 并延后非首屏初始化以加快冷启动，同时对 MOBI 与 FB2 改用按需懒加载解析。
- **界面细节与反馈**：优化单色桌面图标与状态栏专用透明通知图标，修复开关项水波纹与切换图标时的闪屏/任务栈丢失问题，并将应用内问题反馈直接引导至 GitHub Issue 表单。
<!-- /lang:zh-CN -->

</details>

**Full Changelog**: [`v0.1.7...v0.1.8`](https://github.com/sayakaho/Aperire/compare/v0.1.7...v0.1.8)

## [0.1.7](https://github.com/sayakaho/Aperire/compare/v0.1.6...v0.1.7) (2026-12-21)

<!-- lang:en -->
### What's New
- **Bookshelf Roam View**: Full-screen 2D bookshelf canvas with infinite/finite modes, pinch-to-zoom, clustering, and a top category switcher.
- **FB2 & AZW Formats**: Native import, reading, metadata, and export support for `.fb2`, `.fb2.zip`, and `.azw`.
- **Keyboard & Mouse Controls**: Mouse tap zones, scroll-wheel page turning and vertical scrolling, `Esc` sheet dismissal, and a customizable keyboard shortcuts editor ([#29](https://github.com/sayakaho/Aperire/issues/29)).
- **Popup Footnotes**: Tap footnote links in EPUB 3 and vendor books to view anchored popover cards in place.
- **In-Reader Search Overhaul**: Dual-mode search sheet with lazy indexing, smoother scrolling, and instant match jumping.
- **Multi-Anchor TOC Sub-Chapters**: Merged multi-anchor EPUB spine files with sub-chapter jumping and active-anchor tracking.
- **Reading Statistics Drill-Down**: Inspect matching book lists from statistics cards, trend charts, and distribution views.
- **Random Sort**: Tri-state sorting (Ascending → Descending → Random) with a reshuffle button.

### Improvements & Fixes
- **EPUB Display & Dark Mode**: Contrast-aware dark mode book colors; fixed decorative/multi-image headers splitting onto separate pages ([#28](https://github.com/sayakaho/Aperire/issues/28)).
- **Bookshelf & Navigation**: Auto-hide main dock on scroll, category bar toggle, streamlined top bar menu, preserved volume suffixes on long titles, and cleaner default shelf/edge-rail settings.
- **Reader UI & Sheets**: Immersive status bar toggle, unified sheet drill-down and predictive back without stacking, streamlined import settings, and dock reorder hints.
- **Stability & Bug Fixes**: Fixed fast-import foreground service crash, idle reading session auto-settle, WebView resume recovery, page-turn snapshot glitches, category reorder flicker, and language-switch crash.
<!-- /lang:en -->

<details>
<summary>简体中文更新日志</summary>

<!-- lang:zh-CN -->
### 新功能
- **书架漫游视图**：新增全屏 2D 交互式书架画布，支持无限/有限画布模式、双指缩放、聚类排布与顶部分类切换。
- **支持 FB2 与 AZW 格式**：新增 `.fb2`、`.fb2.zip` 与 `.azw` 电子书的导入、阅读、元数据解析与导出支持。
- **键盘与鼠标操作**：支持鼠标点击翻页热区、滚轮翻页与竖排滚动、`Esc` 关闭弹窗，并在控制设置中新增可自定义快捷键编辑器 ([#29](https://github.com/sayakaho/Aperire/issues/29))。
- **弹窗脚注**：点击 EPUB 3 及常见出版商格式的脚注引用即可在当前位置弹出锚定卡片查看，不打断阅读。
- **阅读器内搜索重构**：全新双模式搜索面板，支持惰性索引、流畅滚动与即点即达定位高亮。
- **单文件多锚点目录**：合并同一物理章节文件中的多条目录项，同时保留子章节精准跳转与当前目录追踪。
- **阅读统计下钻**：支持从统计卡片、趋势图与分布明细中直接展开并查看对应书单。
- **随机排序**：书架排序升级为升序 → 降序 → 随机三态切换，并提供独立重洗按钮。

### 改进与修复
- **EPUB 显示与深色模式适配**：新增对比度感知的书籍色彩自适应，修复深色模式下文字不反色及章节装饰图被强行单独分页的问题 ([#28](https://github.com/sayakaho/Aperire/issues/28))。
- **书架与导航体验**：主底部导航栏支持滚动自动隐藏；新增分类栏显隐开关，精简顶栏菜单，长书名溢出时保留卷册后缀，并优化默认封面/边栏配置。
- **阅读器界面与弹窗交互**：新增沉浸式系统状态栏显隐开关，统一底部弹窗下钻与预测性返回以消除多层堆叠，精简书籍导入设置并新增阅读器底栏排序引导。
- **稳定性与问题修复**：修复导入快速失败时前台服务异常崩溃、挂机阅读时长自动定格在最后活跃时间、后台恢复时 WebView 桥接重连、翻页快照残留、分类拖动重排闪现及原地切换语言崩溃等问题。
<!-- /lang:zh-CN -->

</details>

**Full Changelog**: [`v0.1.6...v0.1.7`](https://github.com/sayakaho/Aperire/compare/v0.1.6...v0.1.7)

## [0.1.6](https://github.com/sayakaho/Aperire/compare/v0.1.5...v0.1.6) (2026-12-15)


### Features

* **i18n:** add Traditional Chinese (zh-rTW) localization ([3e0c0d8](https://github.com/sayakaho/Aperire/commit/3e0c0d8df2fec48375ad15339e1a50d82d978655))
* **onboarding:** add interactive bookmark flower charm and 3D monograph physics ([99c4143](https://github.com/sayakaho/Aperire/commit/99c4143fdafc68bad069587e71276c7e447ce86b))
* **reader:** add auto-turn dock panel, settings sheet, and continuous scroll ([b88c9b0](https://github.com/sayakaho/Aperire/commit/b88c9b050a5d95d7b21366d01f6dab29b40ddd6b))
* **reader:** add configurable WebView memory policy in developer options ([65099b4](https://github.com/sayakaho/Aperire/commit/65099b45a2f7eec009218a9f0548e8e8a54a6387))
* **reader:** add dock quick actions, integrate eye-care warmth, and refactor dock icons ([3a2b0db](https://github.com/sayakaho/Aperire/commit/3a2b0db3ed2fd239bb3ed102cd0e2e55937e77ab))


### Bug Fixes

* **library:** prevent stale loadData snapshot from overwriting observed book updates ([e44b27b](https://github.com/sayakaho/Aperire/commit/e44b27b4c59a64479cc6ebebfe58cc13afa5e044))
* **reader:** latch predictive back progress across chrome, dock sub-panels, and modal sheets ([11e03c1](https://github.com/sayakaho/Aperire/commit/11e03c16396438d9655fbaf6f028734b7dc7f209))
* **reader:** remove scroll content-visibility drift and sync live pagination extent ([11b4f0c](https://github.com/sayakaho/Aperire/commit/11b4f0ccbeff1ed36e459d79b6e97a036b43c693))
* **reader:** synchronize WebView and Compose theme transitions ([65d72ca](https://github.com/sayakaho/Aperire/commit/65d72cabf988756206a0a238db20eab3846133d2))


### Performance Improvements

* **reader:** optimize power usage across WebView lifecycle, ARR refresh rate, and ambient VSync ([102ff17](https://github.com/sayakaho/Aperire/commit/102ff170032ee5715a1014a661e0bd28109b1998))
* **ui:** add PressStateIndication and eliminate main dock search tail stutter ([74c2359](https://github.com/sayakaho/Aperire/commit/74c2359fbe1c34fcaf42dfb7e595a677468558a9))


### Refactoring

* **about:** remove format and license badge row from hero card ([750df2f](https://github.com/sayakaho/Aperire/commit/750df2fc98f9fcb37b03de9a95fb6fbd6689939c))
* **reader:** move TTS options to bottom sheet and simplify auto-turn toggle ([4cc4fdf](https://github.com/sayakaho/Aperire/commit/4cc4fdfeb35b39d4e3594ffbc5ef7ed96154ba2d))
* **reader:** reorganize controls gestures and hardware settings layout ([48c9d4b](https://github.com/sayakaho/Aperire/commit/48c9d4be5aacd996abeb23a514ccbbe35a55b217))
* **tts:** introduce dual-track backend pipeline and optimize playback loop ([4a1dffd](https://github.com/sayakaho/Aperire/commit/4a1dffd64ca38a15978c3a0e836399a18741a619))
* **ui:** unify AperireIcons semantics across modules ([adf0182](https://github.com/sayakaho/Aperire/commit/adf0182cdb4205eead84b046c401217e40dfc595))
* **ui:** unify modal bottom sheets on M3 base and trigger slider peek only on drag ([26bde4e](https://github.com/sayakaho/Aperire/commit/26bde4eabec2a74adaba9ff33e844132366f51c7))

## [0.1.5](https://github.com/sayakaho/Aperire/compare/v0.1.4...v0.1.5) (2026-12-13)


### Features

* **category:** refine auto-rule editor UI, multi-select chips, and compiled matching ([6ff0f85](https://github.com/sayakaho/Aperire/commit/6ff0f85b1969ca8fefbe17ece2e95c77ee629d8b))
* **designsystem:** upgrade number ticker for units, decimals, and sliders ([e2769be](https://github.com/sayakaho/Aperire/commit/e2769be00647f5d8a639cdcb119d5bba8c6908c6))
* **transfer:** redesign summary card with speed ETA, lifecycle states, and Wi-Fi control ([2b06671](https://github.com/sayakaho/Aperire/commit/2b066719ca53d5ad558fc2f167f20acdefaf1f82))


### Bug Fixes

* **import:** derive bookshelf membership from Room fingerprints instead of completed transfer history ([2eefb38](https://github.com/sayakaho/Aperire/commit/2eefb38a2931536d24a4b38c1f8f51315c7e16fc))
* **nightly:** auto-heal audit failures (6f21b1e) ([#24](https://github.com/sayakaho/Aperire/issues/24)) ([7ad89c4](https://github.com/sayakaho/Aperire/commit/7ad89c496710c31d14197f1a0f33e81df2017748))
* **reader:** fix cover page turn clipping, reveal sync, and snapshot lifecycle ([a80675e](https://github.com/sayakaho/Aperire/commit/a80675e6ec7639ea7f2654edad81108aa567314c))
* **reader:** harden TXT chapter splitting, restore first-paragraph indent, and guard WebView pool reuse ([2c76e30](https://github.com/sayakaho/Aperire/commit/2c76e30543b0091b3bbfd08fa63668031c8a8224))
* **reader:** prevent percentage-sized SVG images from collapsing in paged mode ([eaa4358](https://github.com/sayakaho/Aperire/commit/eaa4358a0bb2fe094b7d3e60ee42ea32393241e5))


### Performance Improvements

* **import:** optimize end-to-end book scan, transfer queue, and ingestion pipeline ([7404b64](https://github.com/sayakaho/Aperire/commit/7404b643a3fe797ae3b85e1d739a64f244dab6bf))
* **library:** eliminate idle book card animations and unify cover stage ([6f21b1e](https://github.com/sayakaho/Aperire/commit/6f21b1e161fb89d766c8f024c74c0f4c31a224af))
* **parser:** optimize EPUB/TXT/MOBI/AZW3 parsing pipeline and unify BookSessionPool ([14827a0](https://github.com/sayakaho/Aperire/commit/14827a0f97b60ef3e0c8ede77f434e509346eb45))
* **reader:** tighten chapter chunking limits and scope WebView compositing & cache budgets ([f9ee9e3](https://github.com/sayakaho/Aperire/commit/f9ee9e330f3813088c54d5e92d883ff416a9152f))


### Refactoring

* **build:** extract :core:data Android library module and isolate Room KSP ([d941d1c](https://github.com/sayakaho/Aperire/commit/d941d1c4db1bf4190c8c53efd4357dd9ae9032a0))
* **build:** extract :core:designsystem module and share Compose stability config ([34c25c4](https://github.com/sayakaho/Aperire/commit/34c25c469aa5eef31ce116b0abf7b0977f5e7a0a))
* **build:** extract :core:domain JVM module and multi-module CI foundation ([31af242](https://github.com/sayakaho/Aperire/commit/31af242ea10f7e468caccacac820fb6d3d5aa349))
* **ci:** consolidate release helpers and Bun setup composite action ([688f2ff](https://github.com/sayakaho/Aperire/commit/688f2ffa5f1ae3761168d195f52b6a69c4b1902d))
* **designsystem:** replace discrete ticker slots with continuous mechanical drum ([d3cd930](https://github.com/sayakaho/Aperire/commit/d3cd930d876445ebb6a291bbbedf32c4b8ea2e32))
* **reader:** unify side-edge rail and floating capsule appearance ([77e9adf](https://github.com/sayakaho/Aperire/commit/77e9adfc7d1c4d540af624ad45d71bf7486e7d50))
* **transfer:** generalize CloudTransfer* to Transfer* and optimize queue rendering ([673eee4](https://github.com/sayakaho/Aperire/commit/673eee44a309b9acb15d6845f8e22c00cab9b54e))

## [0.1.4](https://github.com/sayakaho/Aperire/compare/v0.1.3...v0.1.4) (2026-12-12)


### Features

* **bookshelf:** add flat list appearance mode ([b3da7d8](https://github.com/sayakaho/Aperire/commit/b3da7d85804d9a5179d4ad879645400792916ce2))
* **bookshelf:** enhance category assignment, auto-rules and management ([b7a6571](https://github.com/sayakaho/Aperire/commit/b7a657167d85dc19e07315b38bf6dc6f16daad10))
* **designsystem:** add per-digit AperireNumberTicker and adopt in book import ([2151655](https://github.com/sayakaho/Aperire/commit/215165526dde0792088ab215e2065a5692bcae18))
* **ui:** add AperireTickerText and adopt number ticker across stats and counters ([010a5c1](https://github.com/sayakaho/Aperire/commit/010a5c16131549a1840068776ad4793c0118e7f6))
* **update:** add automatic background update checks with root update sheet host ([c980be9](https://github.com/sayakaho/Aperire/commit/c980be9662f96c51e7e2979375acac3d7a57fe37))


### Bug Fixes

* **designsystem:** eliminate arc gauge center jitter with directional transition ([91223ba](https://github.com/sayakaho/Aperire/commit/91223bab03226a29ba789850fbf8d224db7cb1b4))
* **reader:** support SAF content URIs for TXT chapter loading via unified BookReadChannel ([1cff9a7](https://github.com/sayakaho/Aperire/commit/1cff9a7cc79d2357f5c138cb2cae43ff055f5868))


### Performance Improvements

* **parser:** optimize EPUB, TXT, MOBI and AZW3 parsing pipelines ([4a02870](https://github.com/sayakaho/Aperire/commit/4a02870f73409a2e3145e93a3d023d4f65e71113))
* **reader:** optimize engine hot paths, eliminate per-frame allocations, and collapse redundant state ([9cd2f87](https://github.com/sayakaho/Aperire/commit/9cd2f875e0b3bc9c6256fc740ac97ef96569dd2d))
* **reader:** optimize reader chrome hot paths and collapse redundant state ([e5e4476](https://github.com/sayakaho/Aperire/commit/e5e44763eb162272138302b007fc921a2c0ffb4b))


### Refactoring

* **appearance:** streamline color engine, theme reveal, picker and settings UI ([6d18882](https://github.com/sayakaho/Aperire/commit/6d18882ba1784cb5b4efad64dbbd60547eeca4d8))
* **reader:** isolate recomposition hosts, decouple adjacent book sorting, and remove duplicate overlays ([51771c6](https://github.com/sayakaho/Aperire/commit/51771c669284a132ef5a6bd53234c9dea148f015))
* **settings:** optimize book management settings UI, SAF permissions and state ([244ef2c](https://github.com/sayakaho/Aperire/commit/244ef2c41e572a818191c8c2ae935a7c8e748077))
* **web-reader:** purge dead layers and optimize layout/highlight hot paths ([3910b52](https://github.com/sayakaho/Aperire/commit/3910b52bdb326ae7ce21924deed5f0f78678ca99))

## [0.1.3](https://github.com/sayakaho/Aperire/compare/v0.1.2...v0.1.3) (2026-12-11)


### Features

* **appearance:** add top bar reset action and merge palette preview into color style group ([34c6240](https://github.com/sayakaho/Aperire/commit/34c62400a9fdf014f981f7f12f850850bf1ea7d7))
* **bookshelf:** add list density, progress styles, solo-group unwrapping, startup category, and new sort modes ([eaa6406](https://github.com/sayakaho/Aperire/commit/eaa640658196dde96415aa437dd0ed59427c3a4e))
* **bookshelf:** split grid and list progress styles and refine list footer layout ([c3d1015](https://github.com/sayakaho/Aperire/commit/c3d101516f739b0b661cb83834ff43fa80be7748))
* **reader:** add side edge brightness rail and chapter flip-peek ([b36e1bf](https://github.com/sayakaho/Aperire/commit/b36e1bf7781fa32deb9cbbe30ef705e4e6e97e21))
* **reader:** unify side-edge slots in page settings mockup with left/right swap ([3205b54](https://github.com/sayakaho/Aperire/commit/3205b542aef79823e429f2528c92b24cdef458f6))
* **settings:** redesign bookshelf settings with live GPU preview and grouped layout ([8b26ae7](https://github.com/sayakaho/Aperire/commit/8b26ae789ef40f9796fe4a66d63c61beca939e84))


### Bug Fixes

* **i18n:** polish localized copy and fix pluralization across locales ([6ac3c49](https://github.com/sayakaho/Aperire/commit/6ac3c49b55912a3d0567906c28f4a1f9624501d7))


### Performance Improvements

* **library:** optimize bookshelf sorting, state pipeline, and rendering hot paths ([98276d9](https://github.com/sayakaho/Aperire/commit/98276d90cccdab04da9e6faf560637d35390b80e))
* **ui:** smooth AperireArcGauge entry reveal and eliminate storage screen entry jank ([1d64425](https://github.com/sayakaho/Aperire/commit/1d64425fb4e9bc12a324d5e6a40126daba94f3dd))


### Refactoring

* **about:** switch update channel selector to dropdown menu ([a7b5f79](https://github.com/sayakaho/Aperire/commit/a7b5f79d16f7b1762f8b2c20aecfbb52f23aa7e3))
* **bookshelf-settings:** unify store mutations, collapse VM state and optimize preview rendering ([b89c988](https://github.com/sayakaho/Aperire/commit/b89c98895a4ea347482d7300e5ce10db7cd5cd7a))
* **library:** split BookDetailScreen and BookshelfScreen into cohesive files ([ce1e575](https://github.com/sayakaho/Aperire/commit/ce1e575ed14e0f14667170b93b5dd01e1b7d77d6))
* resolve detekt complexity and loop jump violations ([c5857b4](https://github.com/sayakaho/Aperire/commit/c5857b4f5b3f52ede330cd5ed177454c716275c1))
* **settings:** replace AboutLibraries with native MD3E licenses screen ([e2e1045](https://github.com/sayakaho/Aperire/commit/e2e10456570afea8fdd4026e5930d88274a0cb90))
* **storage:** overhaul five-category storage breakdown and cleanup workflow ([79e8fa6](https://github.com/sayakaho/Aperire/commit/79e8fa66574ae6f1da123df1e574e79a8b4b2d0a))
* **ui:** unify arc gauge in designsystem kit with non-overlapping tiny slices ([ac46842](https://github.com/sayakaho/Aperire/commit/ac46842892bb359f8fc252a202125ddd1f0e1282))

## [0.1.2](https://github.com/sayakaho/Aperire/compare/v0.1.1...v0.1.2) (2026-12-09)


### Features

* **diagnostics:** add startup crash recovery prompt and GitHub/email reporting ([8d2458c](https://github.com/sayakaho/Aperire/commit/8d2458c1ce836de506dc449c1d1a0443e6460110))
* **discover,sdk:** support cascading filter dependencies and remote option search ([6fa5362](https://github.com/sayakaho/Aperire/commit/6fa5362b3e313179e6d083e22972b1e7e279fdbe))
* **discover:** add Discover UI, extension management, remote book details, and shelf badges ([89a85b4](https://github.com/sayakaho/Aperire/commit/89a85b4cbe67358111c8eedd52fb3528af04abbb))
* **discover:** add pull-to-refresh and reset stale list state on context switch ([03b8a06](https://github.com/sayakaho/Aperire/commit/03b8a066577dc243b300c5ea89ea726fe5b4eba9))
* **discover:** support shelf categories, shelf removal, and cached chapter counts in work detail ([8626b66](https://github.com/sayakaho/Aperire/commit/8626b661891cc496d7f7b714fc3220e42d82b448))
* **extension-engine:** add QuickJS runtime, remote book DB schema, EPUB3 builder, and download pipeline ([6670e9b](https://github.com/sayakaho/Aperire/commit/6670e9b5983bebd0c935964a7d65fd7906b2bc8d))
* **extension:** replace remote icon URLs with inline base64 data URIs ([d0a63a5](https://github.com/sayakaho/Aperire/commit/d0a63a57782f8f04a8c9f3f5de394ee410c9b4ce))
* **extensions:** add cursor pagination and unify paginated getToc contract ([20b17c0](https://github.com/sayakaho/Aperire/commit/20b17c097c29537961a59fc623aeac03ce6fcbe3))
* **extensions:** add official extension SDK, Kakuyomu source, and Gradle bundling ([ecd0c53](https://github.com/sayakaho/Aperire/commit/ecd0c53336c49bdb0cf76853fda700e9a5679fdb))
* **extensions:** cache extension auth status as SSOT and polish detail UI ([79bd77a](https://github.com/sayakaho/Aperire/commit/79bd77ac23061c929d48835e7285accf6d27f57e))
* **extensions:** redesign extension management and native detail settings ([edd7f19](https://github.com/sayakaho/Aperire/commit/edd7f19bf03b95e6035a17a2fd331f79610bea05))
* **history:** add reading history timeline locator and filters ([59c3587](https://github.com/sayakaho/Aperire/commit/59c3587973fbac1ef492b51154ce0096e04d4e1f))
* **library:** add independent book and group pinning on bookshelf ([0a17144](https://github.com/sayakaho/Aperire/commit/0a171447e7b99b84460c0ea98f2ac9de6297aa17))
* **reader:** add online streaming chapters and conservative web-reader preloading ([9eb9fe7](https://github.com/sayakaho/Aperire/commit/9eb9fe7e782d0b0aca7dcd46bb2945ec3c511b47))
* **release:** add nightly build channel and rolling CI/CD pre-release pipeline ([77beca4](https://github.com/sayakaho/Aperire/commit/77beca43a95bcb364f0a66c327088f7d86bc039b))
* **search:** add unified Dock search bar, settings search index, and navigation wiring ([29a7da9](https://github.com/sayakaho/Aperire/commit/29a7da90bb2d91f92307b07eba5bbeb53a80b171))


### Bug Fixes

* **cover:** remove legacy resolveCoverFile and unify coverHash validation ([c0cc08b](https://github.com/sayakaho/Aperire/commit/c0cc08bf874e6001abfe6014daf2fa848f7ea709))
* **discover:** use fixed 16dp corner and subtle tint for selected work rows ([43f16c4](https://github.com/sayakaho/Aperire/commit/43f16c4b561801ab788b3e2df2d7e9d79bd61a34))
* **extension:** make HTTP bridge calls cancellable with transient IO retry and per-dispatch fetch tracking ([1d9a3b2](https://github.com/sayakaho/Aperire/commit/1d9a3b284068474e38a74c489a811e275f845ce8))
* **extensions:** parse Kakuyomu antenna list DOM for following works and reading history ([03320fa](https://github.com/sayakaho/Aperire/commit/03320fa0fa450b8fc8d52404ff5b883e26c0f983))
* **nightly:** auto-heal audit failures (5a4f7c9) ([#16](https://github.com/sayakaho/Aperire/issues/16)) ([ba145f6](https://github.com/sayakaho/Aperire/commit/ba145f68f388de8edd34a0f3a23502714b08e56f))
* **nightly:** auto-heal audit failures (cccd2e3) ([#19](https://github.com/sayakaho/Aperire/issues/19)) ([f2fdba7](https://github.com/sayakaho/Aperire/commit/f2fdba74c4df21e97dba703305f83d76df80156e))
* **ui:** clamp top app bar content offset and lift top edge fade inside pull-to-refresh ([0e7bac6](https://github.com/sayakaho/Aperire/commit/0e7bac6a8539acb62395e9d633053d175eb31da9))
* **ui:** prevent Dock drop-shadow clipping during alpha transitions ([063f28a](https://github.com/sayakaho/Aperire/commit/063f28abead39d2571e4bf48ca3d86b6144127b5))
* **ui:** restore MD3E corner morphing with official chip shapes across AperireChips ([be1e1a9](https://github.com/sayakaho/Aperire/commit/be1e1a9d08414a34db91e50caee6c025de84bd51))


### Performance Improvements

* **import:** batch resilient local book imports and streamline import UI state ([a3fab09](https://github.com/sayakaho/Aperire/commit/a3fab098fc71381fdb08e576c1b7be74f7bf87cc))
* **sync:** unify cloud sync pipeline, parallelize cover delta & collapse accounts state ([880b6dc](https://github.com/sayakaho/Aperire/commit/880b6dc7963838a0197ddec561ebfeea4a24ca3b))


### Refactoring

* **about:** optimize AboutScreen rendering, sheets caching, and update state flow ([117b5e2](https://github.com/sayakaho/Aperire/commit/117b5e2007545c7746e068225b888c632c091d6f))
* **auth:** replace Play Services Auth with open-source OAuth 2.0 PKCE ([862c0ff](https://github.com/sayakaho/Aperire/commit/862c0ff89ad2fe9ce1851ee61073345f9ea5aa46))
* **bookshelf:** optimize bookshelf state flow, drill-down rendering, and item canvas ([b802c51](https://github.com/sayakaho/Aperire/commit/b802c51d0b3921b6b49ce185f731cd140e96cce7))
* **designsystem:** rename and redesign AperireEmptyState with calm canvases and section cards ([af0ece5](https://github.com/sayakaho/Aperire/commit/af0ece5c7a6274755aec5b7c07606db143e1b734))
* **discover:** dock extension login bottom bar and simplify top bar ([c8e0ff8](https://github.com/sayakaho/Aperire/commit/c8e0ff80e2be57f5c11d58148e009f083779c2c3))
* **extensions:** decouple online extensions into external user-managed repositories ([cccd2e3](https://github.com/sayakaho/Aperire/commit/cccd2e38050a8f2ff77245799ae233830b5ca897))
* **search:** derive bookshelf search facets dynamically and unify BookImportOrigin ([b018f0f](https://github.com/sayakaho/Aperire/commit/b018f0f53dd3c35d7166d7ada00de4c67558e426))
* **ui:** unify page and sheet loading states with MD3E LoadingIndicator ([442cf7a](https://github.com/sayakaho/Aperire/commit/442cf7aeae22975f59796831f04e34a642521464))

## [0.1.1](https://github.com/sayakaho/Aperire/compare/v0.1.0...v0.1.1) (2026-12-07)


### Features

* **cloud:** support dual-mode Google Drive scopes and configurable personal releases ([2f748e8](https://github.com/sayakaho/Aperire/commit/2f748e8793a2617ac62ee38d83dc629dfb40d8f3))
* **library:** add long-press drag-to-select for bookshelf ([9f85aa9](https://github.com/sayakaho/Aperire/commit/9f85aa9a40174595d7ed689eea3422ee53503e83))
* **library:** route batch local book imports through transfer queue ([8e9e7ca](https://github.com/sayakaho/Aperire/commit/8e9e7ca0f1cdfa1cb64d966dd8e37ca0f6657dcf))


### Bug Fixes

* **cloud:** use GetSignInWithGoogleOption for explicit Google sign-in ([d84fa1d](https://github.com/sayakaho/Aperire/commit/d84fa1d0629ccb654865c7ee3228e34ec8e94bdf))
* **cloud:** validate and use GoogleIdTokenCredential email for account profile ([299fb50](https://github.com/sayakaho/Aperire/commit/299fb505fc327318e4591ec03b8f3392b2c02d16))
* **epub:** support XML namespace prefixes in OPF, container, NCX, and nav parsing ([d2b6909](https://github.com/sayakaho/Aperire/commit/d2b6909261f2cb7e28e59a02b29c957a5e159162))

## [0.1.0] - 2026-12-07

Initial public release of **Aperire** — a local-first `EPUB`, `MOBI`, `AZW3` & `TXT` reader for Android built with Jetpack Compose, Material 3 Expressive, and a unified TypeScript reading stage.

### Features

- **Unified Web Reading Engine**: Render `EPUB`, `MOBI`, `AZW3`, and `TXT` books inside a persistent TypeScript reading stage (`web-reader`) with paged, continuous vertical scroll, and vertical-RTL layouts.
- **Reading & Study Tools**: Hierarchical TOC tree, illustration gallery, full-text search, bookmarks, text selection actions (copy, search, share, read aloud, and system text actions), right-margin jump trail rail, system Text-to-Speech (TTS), auto page-turn, and Simplified/Traditional Chinese script conversion.
- **Material 3 Expressive UI & Adaptive Layouts**: Dynamic color theming (`material-kolor`), curated light/dark/OLED palettes, custom theme creation, custom font import (`TTF`/`OTF`), Sora-powered custom CSS editor, predictive back, and adaptive medium/expanded screen layouts.
- **Library, Import & Statistics**: Local folder scanning, external **Open with** / **Share** import (`ACTION_VIEW` / `ACTION_SEND`), custom categories and auto-rules, natural & filename sorting, reading history timeline, and reading statistics.
- **Backup & Cloud Sync**: Per-book storage inspector, scheduled local backups (`.aperire`), and optional **Google Drive**, **OneDrive**, **WebDAV**, and **S3-compatible storage** progress sync and cloud directory transfers.
- **Multilingual Support**: English, Simplified Chinese (`zh-rCN`), and Japanese (`ja`).
