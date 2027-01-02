# Material 3 Expressive 设计系统与动效规范 (Design System)

[← 返回架构总览](overview.md) · [物理目录结构 →](directory-structure.md)

本文档阐述独立模块 `:core:designsystem`（[`core/designsystem/`](../../core/designsystem/)）的主题色彩引擎、无重组切换机制、物理动效令牌、图标代码生成流与核心 Kit 组件架构不变量。

---

## 1. 模块边界与架构不变量 (L1)

```mermaid
flowchart LR
    Domain[":core:domain<br/>(AppearanceSettings / Avatar)"]
    DS[":core:designsystem<br/>(Theme / Motion / Kit / AperireIcons / Shared Res)"]
    App[":app<br/>(Screens / Reader Chrome / Feature Components)"]

    DS -->|"仅依赖纯值模型"| Domain
    App -->|"消费主题、动效与无状态原语"| DS
```

核心红线：
1. **单向零污染依赖**：`:core:designsystem` **严禁**依赖 `:core:data` 或任何 `:app` 业务页面/ViewModel，仅依赖 `:core:domain` 与 Compose / MD3E / `MaterialKolor`。
2. **禁止硬编码 UI Token**：业务页面严禁写死裸十六进制颜色（`Color(0xFF...)`）或随意拼装卡片间距，必须消费 `MaterialTheme.colorScheme`、`LocalExpressiveAccentColors` 与 `MotionTokens`。
3. **共享 Compose 稳定性配置**：`:core:designsystem` 与 `:app` 共享 [`config/compose/compose_compiler_config.conf`](../../config/compose/compose_compiler_config.conf)，确保跨模块领域模型稳定可跳过重组。

---

## 2. 色彩引擎、表面层级与主题帷幕 (`theme/`)

### 2.1 动态取色与 Pure Dark OLED 色阶 ([`Color.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Color.kt) & [`Theme.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Theme.kt))
- **根容器 (`AperireTheme`)**：封装 `MaterialExpressiveTheme`、`MotionScheme.expressive()`、`ExpressiveTypography` 与 `ExpressiveShapes`，同时下发 `LocalAppearanceSettings`、`LocalExpressiveAccentColors` 与 `LocalAperireAdaptiveLayout`。
- **种子色与调色风格**：支持系统动态取色（`SYSTEM_DYNAMIC_COLOR_HEX`）及 8 组预设种子色（`DefaultSeedColorPresets`），结合 `MaterialKolor` 支持多套 `PaletteStyle`、对比度级别与色阶规范版本，并内置 `ConcurrentHashMap` 缓存避免重复派生。
- **协调强调色对 (`ExpressiveAccent`)**：提供 9 组跨色相环分布的容器/前景双色对（`Blue` / `Green` / `Amber` / `Coral` / `Purple` / `Teal` / `Cyan` / `Slate` / `Neutral`），按当前种子色执行 `Color.harmonize`，浅色锚定 Tone `90/20`、深色锚定 Tone `30/90`；无种子色（`seedColor == null`）时回退预设固定色对 `lightPair` / `darkPair`。
- **表面层级契约 (`canvasContainer`)**：
  - 浅色模式主画布使用 `surfaceContainer`，以反衬高阶白色卡片容器（`surfaceContainerLowest`）；
  - 深色与 OLED Pure Dark 模式主画布回归纯暗/纯黑 `surface`，避免灰蒙蒙的底色抬升。
- **局部明暗覆写 (`AperireColorSchemeOverride`)**：在保持组合树节点结构稳定的前提下为阅读器局部子树覆写浅/深色板，防止切换明暗时触发子树状态与 WebView 重建。

### 2.2 零全树重组的帷幕切换 ([`ThemeReveal.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/ThemeReveal.kt))
- `AperireTheme` 直接传递终态 `ColorScheme`（不逐帧插值 `ColorScheme` 避免触发全树每帧重组）；
- 主题切换动画由 `ThemeReveal` 承担：先通过 `GraphicsLayer` 捕获切换前画面快照（超时保护 `120ms`），再从触控原点发起 `420ms` 扩散揭幕——API 33+ 使用 AGSL `RuntimeShader` 绘制 `18dp` 羽化软边与微弱边缘阴影，API 28–32 回退至 `clipPath` 圆形裁切；
- 主题预览页通过 `AppearanceHeroStage` 展示氛围背景与帷幕同步的模式切换坞。

### 2.3 触感反馈与预测性返回开关 (`Haptics.kt` & `NavigationBackScope.kt`)
- `InteractionSettingsStore` 持久化 `hapticFeedbackEnabled` 与 `predictiveBackEnabled`（默认开启），由 `MainActivity` 下发至 `LocalHapticFeedbackEnabled` 与 `LocalPredictiveBackEnabled`；
- Compose 界面内的触感反馈统一经 `AperireHaptics` / `AperireHaptics.current`（`Haptics.kt`，内部读取 `LocalHapticFeedbackEnabled` 门禁），非 Composable 场景由调用方持有 `AperireHaptics` 实例；`InteractionSettingsStore` 上的 `isHapticFeedbackEnabledSync()` 只是非 Compose 同步镜像读取辅助（当前生产代码未直接调用）。预测性返回由 `NavigationBackScope.kt` 中的 `LocalPredictiveBackEnabled` 与 `AperireModalBottomSheet` 内的 `ScopedNavigationBackHandler` 按开关门控。

### 2.4 桌面启动图标与节日窗口 (`domain/system/AppIcon.kt` & `AppIconManager`)
- **Launcher Activity Alias**：`AndroidManifest.xml` 通过多组 `activity-alias` 声明常规图标（Light/Dark/Monet/Sepia/Wisteria/Porcelain/Paper/Botanical 等，对应 `AppIcon` 枚举）与节日图标（Christmas、ChineseNewYear），纯矢量 `mipmap-anydpi` 资源（无密度位图冗余）；
- **先启用后禁用切换**：`AppIconManager.apply` 在全局锁下先将目标别名设为 `ENABLED` 再逐一禁用其余别名，避免切换瞬间桌面图标消失；
- **节日窗口策略**：`AppIconPreference(baseIcon, autoHolidayIcon, dismissedHolidayKey)` 按 `HolidayWindow`（固定公历区间或基于农历正月初一锚点的 `LunarNewYear(daysBefore = 7, daysAfter = 3)` 基于农历正月初一（`ICU ChineseCalendar` 在 `:app` 侧解析后传入纯函数）前后的偏移区间；跨公历年末归属同一 `occurrenceKey` 由 `FixedGregorian` 跨年区间逻辑实现（春节 `LunarNewYear` 按当年 `date.year` 锚定 `occurrenceKey`）。

---

## 3. 物理动效体系 (`Motion.kt` & `Haptics.kt`)

[`MotionTokens`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) 统一收口应用内所有弹簧与缓动规范，杜绝页面各自手写魔法数字：

| 令牌 | 物理参数 / 特征 | 适用场景 |
| :--- | :--- | :--- |
| `BouncyInteractiveFloat` / `bouncyInteractive()` | `DampingRatioMediumBouncy` + `StiffnessMediumLow` | 卡片按压缩放、浮动 Dock 显隐等主动交互 |
| `SmoothPlacementFloat` / `IntOffset` / `IntSize` | `DampingRatioNoBouncy` + `StiffnessMediumLow` | 容器展开、布局贴合与平稳位移 |
| `SnappyToggleFloat` / `snappyToggle()` | `DampingRatioMediumBouncy` + `StiffnessMedium` | 开关切换、图标翻转、选中胶囊滑动 |
| `SnappyNoBounceFloat` / `SnappyNoBounceIntSize` | `DampingRatioNoBouncy`（Float 变体 `stiffness = 900f`，IntSize 变体 `stiffness = Medium`） | 快速无回弹收敛与尺寸变化 |
| `ItemReorderPlacement` / `ItemReorderFadeOut` | 无回弹、`stiffness = 320f` 位移 + 快速淡出 | 书架网格/列表重排与筛选进出场 |
| `IconPlayfulFloat` / `IconWiggleFloat` | 低阻尼（`0.48f` / `0.42f`）弹性过冲 | 底部导航图标点亮与轻摇回正 |
| `horizontalSlideTransition` / `crossfadeTransition` | 快退慢进（退出 `100ms`，进入延迟 `35ms` + 淡入 `180ms`；`horizontalSlideTransition` 横向位移另为 `220ms`） | Tab/步骤切换（Shared Axis X）与异构表单面板切换 |

---

## 4. 图标代码生成流 (`icons/` & `scripts/icons.ts`)

Aperire **严禁引入 `material-icons-extended` 或 `material-icons-core`**，全部单色 UI 图标统一使用按需生成的 Material Symbols Rounded（Weight 400）`ImageVector`：

- **真源清单**：[`scripts/icons-manifest.json`](../../scripts/icons-manifest.json)
- **生成代码**：[`AperireIcons.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/icons/AperireIcons.kt) 与 `icons/symbols/*.kt`
- **多色品牌图标**：仍保留于 `res/drawable/`（如云盘品牌 Logo）；动态绘制图标位于 `AnimatedIconCanvas.kt` / `DockAnimatedIcons.kt`。
- **CLI 命令**：
  ```bash
  bun run scripts/icons.ts add <symbol_name>     # 新增图标并重新生成 Kotlin ImageVector
  bun run scripts/icons.ts remove <symbol_name>  # 移除未使用图标
  bun run scripts/icons.ts sync                  # 按清单全量同步
  bun run scripts/icons.ts check                 # CI / 本地校验清单与源码一致性
  ```

---

## 5. 核心 Kit 组件与布局规范 (`kit/`)

设置页与配置面板在 [`AperireSettingsStyle`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSettingsStyle.kt) 作用域内复用 Material 3 `SegmentedListItem`；使用 `listSections(settings = true)` 或 `AperireListSpacing.SettingsGroupGap` 排布分组。组间 13 dp，组内 2 dp，外圆角 16 dp、内圆角 4 dp。`AperireSectionHeader` 自带起始 16 dp 和底部 8 dp，不再叠加外边距。使用 24 dp 单色图标、`bodyLarge` 标题与可换行 `bodyMedium` 说明。下拉值仅显示主题色文字，过长时移到说明下方。

数据列表保留原有高度分档和交互；混合页面对图表图例等非设置内容使用 `AperireSettingsStyle(enabled = false)`。品牌、头像、色样与字体预览保持独立语义。

| 组件 | 源码文件 | 设计契约与约束 |
| :--- | :--- | :--- |
| **顶部溶解脚手架** | [`AperireScaffold.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireScaffold.kt) | 顶栏滚动过渡由内容顶缘 Alpha 溶解（`aperireTopEdgeFade`）驱动，而非硬切纯色叠层；统一处理 Edge-to-Edge Insets 与宽屏自适应布局 |
| **扁平分组列表与展开体系** | [`AperireListTokens.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListTokens.kt) · [`AperireListItems.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListItems.kt) · [`AperireListGroup.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListGroup.kt) · [`AperireListSlider.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireListSlider.kt) | 统一行组件（`AperireListItem` / `AperireNavigationItem` / `AperireSwitchItem` / `AperireDropdownItem` / `AperireRadioItem` / `AperireCheckboxItem` / `AperireTriStateCheckboxItem` / `AperireCheckboxMark` / `AperireSliderItem`）与分组容器（`AperireListGroup`）；`LazyColumn` 内使用 `listSections { section { block / expandableBlock / listGroup } }` 统一间距，并统一收口四类展开形态（组内 `conditionalItem`/`conditionalItems`、`accordionItem` 与 `resolveAccordionListPositions`、单卡原地展开 `AperireExpandableItem` 以及 `AperireExpandableBlock` / `AperireCollapsibleSectionHeader` / `AperireExpandChevron`）；**严禁卡片套卡片嵌套** |
| **浮动胶囊导航坞** | [`AperireDock.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireDock.kt) | 主界面底部悬浮导航栏，协同 `mandatorySystemGestures` / `navigationBars` 安全避让与动效图标 |
| **窗内模态抽屉 & 弹窗** | [`AperireModalBottomSheet.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireModalBottomSheet.kt) · [`AperireDialog.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireDialog.kt) · [`AperirePopoverMenu.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperirePopoverMenu.kt) | `AperireModalBottomSheet` 统一手势、蒙层、预测性返回（`ScopedNavigationBackHandler`）与系统栏 Insets 处理（`AperireDialog` 为标准 `Dialog` 包装，不走 `NavigationBackScope`） |
| **抽屉内多层级下钻宿主** | [`AperireSheetDrillDownHost.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSheetDrillDownHost.kt) | `AperireSheetDrillDownHost(backStack, onPop)` 在单个 `AperireModalBottomSheet` 内驱动 `backStack` 推入/弹出与预测式返回跟手动画（LIFO 嵌套优先级、左/右边缘方向自适应、Draw 阶段零重组），替代叠放多个子抽屉的做法；被发现筛选、阅读器设置/TTS、元数据检索、导入设置、云盘上传/目录选择等抽屉共用 |
| **表达性交互控件与态层** | [`AperireButtonGroup.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireButtonGroup.kt) · [`AperireChips.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireChips.kt) · [`AperireToggleIconButton.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireToggleIconButton.kt) · [`AperireIndications.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireIndications.kt) | 分组挤压弹性按钮、筛选胶囊、切换控件以及自研 `LuminousRipple` / `PressStateIndication` 态层指示器 |
| **数据可视化与微反馈** | [`AperireArcGauge.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireArcGauge.kt) · [`AperireNumberTicker.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireNumberTicker.kt) · [`AperireFastScroller.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireFastScroller.kt) · [`AperireEmptyState.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireEmptyState.kt) | 方向感知仪表盘、逐位数字滚动器、快速滚动条与统一空状态卡片 |
| **自适应与手势基元** | [`AperireAdaptiveLayout.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/AperireAdaptiveLayout.kt) · [`GestureModifiers.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/GestureModifiers.kt) | 窗口断点、统一触摸交互修饰符与嵌套滚动隔离 |

共享设计系统多语言字符串与品牌花朵矢量图收敛在 `core/designsystem/src/main/res/`（`com.dollchestra.aperire.core.designsystem.R`），并保持 `values/`、`values-zh-rCN/`、`values-zh-rTW/`、`values-ja/` 四语同步。
