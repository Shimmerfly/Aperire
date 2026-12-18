package com.dollchestra.aperire.ui.designsystem.theme

import android.animation.ValueAnimator
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

object MotionTokens {
    /** 主动交互微回弹：通用卡片点击缩放、浮动 Dock 显隐 */
    fun <T> bouncyInteractive(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** 平稳贴合无回弹：列表重排、容器展开与平滑位移 */
    fun <T> smoothPlacement(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** 敏捷微交互微弹：开关切换、图标翻转、选中胶囊滑动 */
    fun <T> snappyToggle(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium
    )

    val BouncyInteractiveFloat = bouncyInteractive<Float>()
    val SmoothPlacementFloat = smoothPlacement<Float>()
    val SnappyNoBounceFloat = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 900f,
    )
    val SmoothPlacementIntOffset = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    val SmoothPlacementIntSize = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )
    val SnappyPlacementFloat = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )
    val SnappyNoBounceIntSize = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )
    /** MD3E 垂直展开空间弹簧：轻快微弹（~2% 柔和过冲），兼顾弹性生命力与稳重落位。 */
    val ExpressiveExpandIntSize = spring(
        dampingRatio = 0.78f,
        stiffness = 500f,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )
    /** 垂直收起空间弹簧：无回弹利落归零，避免负高度截断撞墙感。 */
    val ExpressiveCollapseIntSize = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 560f,
        visibilityThreshold = IntSize.VisibilityThreshold,
    )
    val ExpressiveExpandIntOffset = spring(
        dampingRatio = 0.78f,
        stiffness = 500f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    val ExpressiveCollapseIntOffset = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 560f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    /** 与垂直展开/收起同步的无回弹圆角弹簧，避免圆角过冲至负值。 */
    fun <T> expressiveCorner(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 520f,
    )
    /** 列表/网格卡片重排位移：无回弹且刚度略低于 SmoothPlacement，使跨行跨列换位轨迹清晰可感知。 */
    val ItemReorderPlacement = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 320f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    /** 列表/网格条目退场淡出：快于淡入以便退场卡片利落让位，避免与移入卡片长时间重叠。 */
    val ItemReorderFadeOut = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )
    val SmoothPlacementOffset = spring<Offset>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
        visibilityThreshold = Offset.VisibilityThreshold
    )
    val SnappyToggleFloat = snappyToggle<Float>()

    /** 图标切换与点亮弹性：刚度低于 SnappyToggle，让缩放过冲与旋转落位清晰可感知。 */
    fun <T> iconPlayful(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.48f,
        stiffness = 520f,
    )

    val IconPlayfulFloat = iconPlayful<Float>()

    /** 图标轻摇回正：略低阻尼产生单次轻巧回弹，适合选态倾摆与回顶轻跳。 */
    val IconWiggleFloat = spring<Float>(
        dampingRatio = 0.42f,
        stiffness = 480f,
    )

    val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val M3DecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val M3AccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    const val DefaultSlideRatio = 0.08f
    private const val TransitionExitMs = 100
    private const val TransitionEnterDelayMs = 35
    private const val TransitionEnterFadeMs = 180
    private const val SharedAxisEnterSlideMs = 220
    private const val ExpandSlideFraction = 0.08f
    private const val ExpandMaxSlidePx = 32
    private const val CollapseSlideFraction = 0.05f
    private const val CollapseMaxSlidePx = 20

    /** 按有序项位置解析横向切换方向：目标在右侧返回 +1，左侧返回 -1。 */
    fun <T> resolveSlideDirection(
        orderedItems: List<T>,
        initial: T,
        target: T,
    ): Int {
        val initialIndex = orderedItems.indexOf(initial)
        val targetIndex = orderedItems.indexOf(target)
        return when {
            initialIndex >= 0 && targetIndex >= 0 -> if (targetIndex >= initialIndex) 1 else -1
            initial is Enum<*> && target is Enum<*> -> if (target.ordinal >= initial.ordinal) 1 else -1
            else -> 1
        }
    }

    /** 统一 MD3E 高度尺寸变换：增高用微弹展开弹簧，变矮用无回弹收起弹簧，与 `verticalExpand*` 及圆角形变同频。 */
    fun expressiveSizeTransform(clip: Boolean = true): SizeTransform = SizeTransform(
        clip = clip,
        sizeAnimationSpec = { initialSize, targetSize ->
            if (targetSize.height >= initialSize.height) {
                ExpressiveExpandIntSize
            } else {
                ExpressiveCollapseIntSize
            }
        },
    )

    /** Material 3 Shared Axis X 两段式横向切换：退场与进场位移严格对齐透明度锚点。 */
    fun horizontalSlideTransition(
        direction: Int,
        slideRatio: Float = DefaultSlideRatio,
        clip: Boolean = true,
        sizeTransform: SizeTransform? = expressiveSizeTransform(clip = clip),
    ): ContentTransform = ContentTransform(
        targetContentEnter = fadeIn(
            animationSpec = tween(
                durationMillis = TransitionEnterFadeMs,
                delayMillis = TransitionEnterDelayMs,
                easing = M3DecelerateEasing,
            ),
        ) + slideInHorizontally(
            animationSpec = tween(
                durationMillis = SharedAxisEnterSlideMs,
                delayMillis = TransitionEnterDelayMs,
                easing = M3DecelerateEasing,
            ),
            initialOffsetX = { (it * slideRatio * direction).toInt() },
        ),
        initialContentExit = fadeOut(
            animationSpec = tween(
                durationMillis = TransitionExitMs,
                easing = M3AccelerateEasing,
            ),
        ) + slideOutHorizontally(
            animationSpec = tween(
                durationMillis = TransitionExitMs,
                easing = M3AccelerateEasing,
            ),
            targetOffsetX = { (-it * slideRatio * direction).toInt() },
        ),
        sizeTransform = sizeTransform,
    )

    /** 轻量两段式淡入淡出：适合结构异构的表单/面板，规避大幅横向滑切的视觉割裂。 */
    fun crossfadeTransition(
        clip: Boolean = true,
        sizeTransform: SizeTransform? = expressiveSizeTransform(clip = clip),
    ): ContentTransform = ContentTransform(
        targetContentEnter = fadeIn(
            animationSpec = tween(
                durationMillis = TransitionEnterFadeMs,
                delayMillis = TransitionEnterDelayMs,
                easing = M3DecelerateEasing,
            ),
        ),
        initialContentExit = fadeOut(
            animationSpec = tween(
                durationMillis = TransitionExitMs,
                easing = M3AccelerateEasing,
            ),
        ),
        sizeTransform = sizeTransform,
    )

    fun verticalExpandEnter(
        expandFrom: Alignment.Vertical = Alignment.Top,
    ): EnterTransition {
        val slideSign = if (expandFrom == Alignment.Bottom) 1 else -1
        return expandVertically(
            animationSpec = ExpressiveExpandIntSize,
            expandFrom = expandFrom,
        ) + slideInVertically(
            animationSpec = ExpressiveExpandIntOffset,
            initialOffsetY = { fullHeight ->
                slideSign * (fullHeight * ExpandSlideFraction).toInt().coerceIn(0, ExpandMaxSlidePx)
            },
        ) + fadeIn(
            animationSpec = tween(
                durationMillis = TransitionEnterFadeMs,
                delayMillis = TransitionEnterDelayMs,
                easing = M3DecelerateEasing,
            ),
        )
    }

    fun verticalExpandExit(
        shrinkTowards: Alignment.Vertical = Alignment.Top,
    ): ExitTransition {
        val slideSign = if (shrinkTowards == Alignment.Bottom) 1 else -1
        return shrinkVertically(
            animationSpec = ExpressiveCollapseIntSize,
            shrinkTowards = shrinkTowards,
        ) + slideOutVertically(
            animationSpec = ExpressiveCollapseIntOffset,
            targetOffsetY = { fullHeight ->
                slideSign * (fullHeight * CollapseSlideFraction).toInt().coerceIn(0, CollapseMaxSlidePx)
            },
        ) + fadeOut(
            animationSpec = tween(
                durationMillis = TransitionExitMs,
                easing = M3AccelerateEasing,
            ),
        )
    }
}

fun Modifier.aperireAnimateItem(
    scope: LazyItemScope,
    fadeInSpec: FiniteAnimationSpec<Float>? = MotionTokens.SmoothPlacementFloat,
    placementSpec: FiniteAnimationSpec<IntOffset>? = MotionTokens.ItemReorderPlacement,
    fadeOutSpec: FiniteAnimationSpec<Float>? = MotionTokens.ItemReorderFadeOut,
): Modifier = with(scope) {
    animateItem(
        fadeInSpec = fadeInSpec,
        placementSpec = placementSpec,
        fadeOutSpec = fadeOutSpec,
    )
}

fun Modifier.aperireAnimateItem(
    scope: LazyGridItemScope,
    fadeInSpec: FiniteAnimationSpec<Float>? = MotionTokens.SmoothPlacementFloat,
    placementSpec: FiniteAnimationSpec<IntOffset>? = MotionTokens.ItemReorderPlacement,
    fadeOutSpec: FiniteAnimationSpec<Float>? = MotionTokens.ItemReorderFadeOut,
): Modifier = with(scope) {
    animateItem(
        fadeInSpec = fadeInSpec,
        placementSpec = placementSpec,
        fadeOutSpec = fadeOutSpec,
    )
}

private const val DEFAULT_AMBIENT_FPS = 24
private const val DEFAULT_MAX_AMBIENT_DELTA_SEC = 0.1f
private const val MIN_AMBIENT_FRAME_INTERVAL_MS = 16L
private const val NANOS_PER_SECOND = 1_000_000_000f

/**
 * 面向慢速氛围装饰的节流秒表（默认 24fps）：
 * 切后台（ON_STOP）、系统省电模式或关闭系统动画时自动零 VSync 原地定格，
 * 避免慢速背景动效把 LTPO / 高刷屏长期锁在 120Hz。
 */
@Composable
fun rememberThrottledAmbientClock(
    enabled: Boolean = true,
    targetFps: Int = DEFAULT_AMBIENT_FPS,
    maxFrameDeltaSec: Float = DEFAULT_MAX_AMBIENT_DELTA_SEC,
): State<Float> {
    val isInspection = LocalInspectionMode.current
    val isPowerSaveMode = LocalPowerSaveMode.current
    val animatorsEnabled = remember(isInspection) { !isInspection && ValueAnimator.areAnimatorsEnabled() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val secondsState = remember { mutableFloatStateOf(0f) }
    val shouldTick = enabled && isStarted && !isInspection && !isPowerSaveMode && animatorsEnabled

    LaunchedEffect(shouldTick, targetFps, maxFrameDeltaSec) {
        if (!shouldTick) return@LaunchedEffect
        val intervalMs = (1_000L / targetFps.coerceAtLeast(1)).coerceAtLeast(MIN_AMBIENT_FRAME_INTERVAL_MS)
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSec = ((frameNanos - lastFrameNanos) / NANOS_PER_SECOND)
                        .coerceIn(0f, maxFrameDeltaSec)
                    secondsState.floatValue += dtSec
                }
                lastFrameNanos = frameNanos
            }
            delay(intervalMs)
        }
    }

    return secondsState
}
