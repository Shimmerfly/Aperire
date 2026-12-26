---
name: compose-motion-designer
description: >-
  Comprehensive motion design system extracted from PixelPlayer and tailored for Jetpack Compose & Material 3 Expressive applications.
  Covers 8 core motion dimensions: Navigation Shared Axis, Sheet Layer Orchestration, Three-Stage Gesture Tension, Row Weight Squash & Stretch,
  Dynamic Depth & Gaussian Blur, Optimistic Drag Reordering, Parallax Carousels, and Edge-Faded Dynamic Marquee.
---

# Jetpack Compose Motion Design System (PixelMotion)

This skill provides a battle-tested, high-performance motion design specification and component implementation guide extracted from **PixelPlayer** and calibrated for **Aperire** and modern Jetpack Compose applications.

---

## Core Motion Philosophies

1. **Spring Physics Over Linear Timing**: Real-world objects have mass, momentum, and elasticity. Except for screen-level shared axis transitions that follow Material 3 Expressive easing, all interactive UI elements MUST use physics-based `spring()` instead of `tween()` with linear curves.
2. **Draw-Phase Execution (Zero-Recomposition)**: Never animate state changes that trigger layout relayout or massive recomposition loops when visual transformation suffices. Utilize `Modifier.graphicsLayer { ... }` to mutate `alpha`, `translationX/Y`, `scaleX/Y`, and `renderEffect` inside the Draw phase.
3. **Optimistic State Pre-emption**: When mutating lists or server/DataStore data via gestures (e.g., reordering, swiping), the UI must instantly display an optimistic internal state. Never wait for asynchronous IO to resolve before animating, and maintain local state locks during gestures to prevent asynchronous snapback flashes.
4. **Three-Stage Gesture Dynamics**: Gestures must never be completely free or rigid. Implement tension stages: **Tension Resistance** (preventing unintentional scroll triggers) $\to$ **Haptic Snapping Point** (affirming threshold crossing) $\to$ **Free Drag & Momentum Release**.

---

## Standard Motion Token System

Always reference `MotionTokens` in [`core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt`](../../../core/designsystem/src/main/java/com/dollchestra/aperire/ui/designsystem/theme/Motion.kt) instead of guessing spring stiffness or damping ratios (or copying unadapted PixelPlayer presets):

| `MotionTokens` Member | Parameters / Value | Purpose / Recommended Usage |
| :--- | :--- | :--- |
| `bouncyInteractive<T>()` / `BouncyInteractiveFloat` | `dampingRatio = DampingRatioMediumBouncy`, `stiffness = StiffnessMediumLow` | Primary interactive cards, sheet drops, toggles requiring lively organic feedback |
| `smoothPlacement<T>()` / `SmoothPlacementFloat` (`SmoothPlacementIntOffset` / `IntSize` / `SmoothPlacementOffset`) | `dampingRatio = DampingRatioNoBouncy`, `stiffness = StiffnessMediumLow` | Container expansion, layout settlements, smooth position offsets |
| `ItemReorderPlacement` | `DampingRatioNoBouncy`, `stiffness = 320f`, `IntOffset.VisibilityThreshold` | Drag-to-reorder list/grid item placement (`Modifier.animateItem`) |
| `snappyToggle<T>()` / `SnappyToggleFloat` | `dampingRatio = DampingRatioMediumBouncy`, `stiffness = StiffnessMedium` | Switch toggles, icon flips, selected pill slide |
| `SnappyNoBounceFloat` | `DampingRatioNoBouncy`, `stiffness = 900f` | Crisp non-bouncy opacity/value snaps |
| `iconPlayful<T>()` / `IconPlayfulFloat`, `IconWiggleFloat` | `iconPlayful`: `0.48f / 520f`; `IconWiggleFloat`: `0.42f / 480f` | Icon scale overshoot, selection wiggle, press bounce |
| `ExpressiveExpandIntSize` / `ExpressiveCollapseIntSize` (`IntOffset` equivalents) & `expressiveCorner<T>()` | Expand: `0.78 / 500`; Collapse: `1.0 / 560`; Corner: `1.0 / 520` | Segmented list & container vertical expand/collapse (`expressiveSizeTransform()`) |
| `M3EmphasizedEasing` / `M3DecelerateEasing` / `M3AccelerateEasing` | `(0.2,0,0,1)` / `(0.05,0.7,0.1,1)` / `(0.3,0,0.8,0.15)` | MD3E cubic-bezier curves used by transition specs |

---

## The 8 Core Motion Patterns

### 1. Navigation & Horizontal Transitions (`horizontalSlideTransition`)
For Navigation 3 in Aperire: prefer existing navigation transitions and `BookCoverTransition.kt` cover transition choreography rather than custom `NavBackStackEntry` (Navigation 2) `AnimatedContentTransitionScope` code. For tab/pane horizontal switches and shared-axis X content swaps, use **`MotionTokens.horizontalSlideTransition(direction, slideRatio = DefaultSlideRatio)`**:
- **Entering content**: `fadeIn` (`180ms`, delay `35ms`, `M3DecelerateEasing`) + `slideInHorizontally` (`220ms`, delay `35ms`, `M3DecelerateEasing`, offset `8%` of width × direction).
- **Exiting content**: `fadeOut` (`100ms`, `M3AccelerateEasing`) + `slideOutHorizontally` (`100ms`, offset `-8%` of width × direction).
- Direction is derived with `MotionTokens.resolveSlideDirection(orderedItems, initial, target)`. For heterogeneous form/panel swaps, use `MotionTokens.crossfadeTransition()`.
- *Generic parallax reference*: `.agents/skills/compose-motion-designer/references/navigation_shared_axis.kt.txt` (generic self-contained template; in Aperire use `MotionTokens.horizontalSlideTransition` / `ContentTransform` with `NavKey`, not Nav2 `NavBackStackEntry`).

### 2. Gesture Physics: Three-Stage Tension & Dynamic Resistance
Prevent conflicts between vertical item dismissals and parent scroll lists:
- **Stage 1: Tension Damping (0 ~ 60dp)**: Visual offset is damped to `1/3` of touch delta (`offset = delta * 0.33f`). This eliminates accidental triggers during casual horizontal flings.
- **Stage 2: Snapping Point (60dp threshold)**: Once the finger crosses 60dp, trigger a haptic tick (`HapticFeedbackType.LongPress` or `TextHandleMove`), and transition resistance to 1:1 follow-through.
- **Stage 3: Momentum Release**: Capture velocity with `VelocityTracker`. If velocity exceeds 1000dp/s or distance > 40% container, animate offscreen; otherwise, spring back with `BouncyInteractive`.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/gesture_three_stage_tension.kt.txt`

### 3. Container Controls Squash & Stretch Morphing
When an active button expands or toggles, adjacent buttons compress naturally without layout jumping:
- **RowScope Weight Animation**: Use `animateFloatAsState(targetValue = if (isActive) 1.1f else 0.65f, animationSpec = spring(...))` applied to `Modifier.weight(weight)`.
- **Corner Radius Morphing**: Morph corner shapes simultaneously (e.g. 60.dp Circle $\leftrightarrow$ 26.dp RoundedCorner) via `animateDpAsState`.
- **State Mutual Exclusion**: Lock touch handling (`isLocked = true`) during active morphing to prevent race conditions.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/row_weight_squash_morph.kt.txt`

### 4. Single-Fraction Sheet Orchestration & Draw-Phase Layering
Bottom player/detail sheets transitioning from mini-dock (collapsed) to full-screen:
- **Single Expansion Fraction**: Drive the entire transition using one continuous `expansionFraction: Float` (`0f = collapsed`, `1f = fully expanded`).
- **Midpoint Layer Hand-off (0.5f)**: 
  - Mini-dock layer: `alpha = (1f - fraction * 2f).coerceIn(0f, 1f)`
  - Full-screen layer: `alpha = ((fraction - 0.5f) * 2f).coerceIn(0f, 1f)`
- **Touch-Down Overshoot Squash**: When dragging past the top/bottom boundary, map overscroll delta to `visualOvershootScaleY` (e.g. `0.96f`) using `MotionTokens.bouncyInteractive()` spring.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/sheet_layer_orchestration.kt.txt`

### 5. Optimistic Drag Reordering & Placement Physics
Eliminate jitter when reordering lists backed by asynchronous stores (Room / DataStore):
- **Local Optimistic Mirror**: Maintain `localList` or `dragPreviewOrder` state within Compose. Drag events update this local state instantly.
- **Placement Spec**: Configure `Modifier.animateItem(placementSpec = MotionTokens.ItemReorderPlacement)` (`stiffness = 320f, dampingRatio = NoBouncy`).
- **Async Persistence Decoupling**: Do NOT write every intermediate drag swap to the database/DataStore. Only commit final reordered indices on gesture release.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/optimistic_list_reorder.kt.txt`

### 6. Dynamic Depth & Gaussian Blur Focus
Used in lyrics sheets, carousel backgrounds, or depth-of-field focus lists:
- **Distance Metric**: Calculate `val distance = abs(currentIndex - itemIndex)`.
- **Progressive Blur**: Apply `Modifier.graphicsLayer { renderEffect = if (distance > 0) BlurEffect(radiusX = distance * 4.dp, radiusY = distance * 4.dp) else null }`.
- **Scale & Alpha Attenuation**: Scale non-focused items down to `0.92f` and alpha down to `0.4f` linearly or with quadratic decay.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/depth_dynamic_blur.kt.txt`

### 7. Parallax & 3D Depth Carousels
Enhanced horizontal pagers with multi-layer depth:
- **Offset Tracking**: Calculate `pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction`.
- **Parallax Background**: Shift background art at `translationX = pageOffset * containerWidth * 0.4f`.
- **Scale Morphing**: Foreground cards scale down `1f - (abs(pageOffset) * 0.12f).coerceIn(0f, 0.2f)`.

### 8. Edge-Faded Demand-Driven Marquee
Overflowing titles with modern gradient edge feathering:
- **Overflow Detection**: Measure text width vs available width before launching marquee.
- **Sheet Expansion Gating**: Only start marquee animation once the parent sheet is 100% expanded (`fraction == 1f`) to prevent frame drops during gestures.
- **Edge Gradient Shaders**: Apply `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { ... }` with a horizontal `Brush.horizontalGradient` mask on leading/trailing 16dp edges.

---

## Motion Decision Tree

When implementing an animation in Aperire:

1. **Is it a screen/route transition?**
   $\to$ Use **Shared Axis Transitions** (`M3EmphasizedEasing`, asymmetric fade).
2. **Is it a gesture-driven bottom sheet or dialog?**
   $\to$ Use **Single-Fraction Draw-Phase Layering** (`graphicsLayer`, Midpoint Hand-off, Overshoot Squash).
3. **Is it a swipe-to-dismiss or drag-to-action gesture?**
   $\to$ Use **Three-Stage Tension Dynamics** (0~60dp damping, haptic snapping, velocity release).
4. **Is it an in-place button or control state toggle?**
   $\to$ Does it share a Row with other controls?
     - Yes $\to$ Use **Row Weight Squash & Stretch Morphing**.
     - No $\to$ Use **`MotionTokens.snappyToggle` / `SnappyToggleFloat`** (or `iconPlayful` for icon pop).
5. **Is it an interactive list (reordering, sorting)?**
   $\to$ Use **Optimistic Drag Reordering** with `MotionTokens.ItemReorderPlacement`.
6. **Is it focused browsing (e.g. lyrics, reading modes, book covers)?**
   $\to$ Use **Dynamic Depth Blur** and **Parallax Carousel**.

---

## Performance & QA Checklist

- [ ] **No Recomposition in Motion**: All rapid animated values (`fraction`, `dragOffset`, `rotation`) are read inside lambda blocks (`Modifier.graphicsLayer { ... }` or `Modifier.offset { ... }`).
- [ ] **No Raw Tween for Micro-Interactions**: Bounces and toggles must use `MotionTokens` springs (`bouncyInteractive`, `snappyToggle`, etc.). Never use linear timing for physical touch reactions.
- [ ] **DataStore Decoupling**: Gestures never await DataStore writes. Optimistic local state buffers all visual updates.
- [ ] **Accessibility (Reduced Motion)**: Respect system animations scale. When developer settings disable animations, spring animations must resolve immediately without hanging.
