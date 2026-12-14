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
- **协调强调色对 (`ExpressiveAccent`)**：提供 9 组跨色相环分布的容器/前景双色对（`Blue` / `Green` / `Amber` / `Coral` / `Purple` / `Teal` / `Cyan` / `Slate` / `Neutral`），按当前种子色执行 `Color.harmonize`，浅色锚定 Tone `90/20`、深色锚定 Tone `30/90`。
- **表面层级契约 (`canvasContainer`)**：
  - 浅色模式主画布使用 `surfaceContainer`，以反衬高阶白色卡片容器（`surfaceContainerLowest`）；
  - 深色与 OLED Pure Dark 模式主画布回归纯暗/纯黑 `surface`，避免灰蒙蒙的底色抬升。
- **局部明暗覆写 (`AperireColorSchemeOverride`)**：在保持组合树节点结构稳定的前提下为阅读器局部子树覆写浅/深色板，防止切换明暗时触发子树状态与 WebView 重建。

### 2.2 零全树重组的帷幕切换 ([`ThemeReveal.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/ThemeReveal.kt))
- `AperireTheme` 直接传递终态 `ColorScheme`（不逐帧插值 `ColorScheme` 避免触发全树每帧重组）；
- 主题切换动画由 `ThemeReveal` 承担：先通过 `GraphicsLayer` 捕获切换前画面快照（超时保护 `120ms`），再从触控原点发起 `420ms` 扩散揭幕——API 33+ 使用 AGSL `RuntimeShader` 绘制 `18dp` 羽化软边与微弱边缘阴影，低版本平滑回退至 `clipPath` 圆形裁切。

---

## 3. 物理动效体系 (`Motion.kt` & `Haptics.kt`)

[`MotionTokens`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) 统一收口应用内所有弹簧与缓动规范，杜绝页面各自手写魔法数字：

| 令牌 | 物理参数 / 特征 | 适用场景 |
| :--- | :--- | :--- |
| `BouncyInteractiveFloat` / `bouncyInteractive()` | `DampingRatioMediumBouncy` + `StiffnessMediumLow` | 卡片按压缩放、浮动 Dock 显隐等主动交互 |
| `SmoothPlacementFloat` / `IntOffset` / `IntSize` | `DampingRatioNoBouncy` + `StiffnessMediumLow` | 容器展开、布局贴合与平稳位移 |
| `SnappyToggleFloat` / `snappyToggle()` | `DampingRatioMediumBouncy` + `StiffnessMedium` | 开关切换、图标翻转、选中胶囊滑动 |
| `SnappyNoBounceFloat` / `IntSize` | `DampingRatioNoBouncy` (`stiffness = 900f` / `Medium`) | 快速无回弹收敛与尺寸变化 |
| `ItemReorderPlacement` / `ItemReorderFadeOut` | 无回弹、`stiffness = 320f` 位移 + 快速淡出 | 书架网格/列表重排与筛选进出场 |
| `IconPlayfulFloat` / `IconWiggleFloat` | 低阻尼（`0.48f` / `0.42f`）弹性过冲 | 底部导航图标点亮与轻摇回正 |
| `horizontalSlideTransition` / `crossfadeTransition` | 快退慢进（退出 `90ms`、进入延迟 `60ms` + `210ms`） | Tab/步骤切换（Shared Axis X）与异构表单面板切换 |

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

| 组件 | 源码文件 | 设计契约与约束 |
| :--- | :--- | :--- |
| **顶部溶解脚手架** | [`AperireScaffold.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireScaffold.kt) | 顶栏滚动过渡由内容顶缘 Alpha 溶解（`aperireTopEdgeFade`）驱动，而非硬切纯色叠层；统一处理 Edge-to-Edge Insets 与宽屏自适应布局 |
| **扁平分段列表** | [`AperireSegmentedList.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSegmentedList.kt) | 统一设置项、单选、开关、下拉与就地展开容器，提供按压圆角微变与导航箭头微推反馈；**严禁卡片套卡片嵌套** |
| **浮动胶囊导航坞** | [`FloatingDock.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/FloatingDock.kt) | 主界面底部悬浮导航栏，协同 `mandatorySystemGestures` / `navigationBars` 安全避让与动效图标 |
| **窗内模态抽屉 & 弹窗** | [`AperireModalBottomSheet.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireModalBottomSheet.kt) · [`AperireDialog.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireDialog.kt) · [`AperirePopoverMenu.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperirePopoverMenu.kt) | 统一手势、蒙层、预测性返回（`NavigationBackScope`）与退场生命周期 |
| **表达性交互控件** | [`ButtonGroup.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/ButtonGroup.kt) · [`AperireSegmentedSlider.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireSegmentedSlider.kt) · [`AperireChips.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireChips.kt) · [`ExpressiveToggleIconButton.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/ExpressiveToggleIconButton.kt) | 分组挤压弹性按钮、分段滑块、筛选胶囊与带发光水波纹（`LuminousRipple`）的切换控件 |
| **数据可视化与微反馈** | [`AperireArcGauge.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireArcGauge.kt) · [`AperireNumberTicker.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireNumberTicker.kt) · [`AperireFastScroller.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireFastScroller.kt) · [`AperireEmptyState.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/AperireEmptyState.kt) | 方向感知仪表盘、逐位数字滚动器、快速滚动条与统一空状态卡片 |
| **自适应与手势基元** | [`AperireAdaptiveLayout.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/AperireAdaptiveLayout.kt) · [`GestureModifiers.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/GestureModifiers.kt) · [`IsolatedNestedScroll.kt`](../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/kit/IsolatedNestedScroll.kt) | 窗口断点、统一触摸交互修饰符与嵌套滚动隔离 |

共享设计系统多语言字符串与品牌花朵矢量图收敛在 `core/designsystem/src/main/res/`（`com.dollchestra.aperire.core.designsystem.R`），并保持 `values/`、`values-zh-rCN/`、`values-zh-rTW/`、`values-ja/` 四语同步。
