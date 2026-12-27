package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

// region 1. 公开契约与主组件

object AperireArcGaugeDefaults {
    val Diameter: Dp = 152.dp
    val StrokeWidth: Dp = 18.dp
    val GapWidth: Dp = 5.dp
    internal val CenterContentInset: Dp = 4.dp
    internal const val TotalSweepDeg: Float = 316f
    internal const val DimmedSliceAlpha: Float = 0.24f
    internal const val MinVisibleSweepDeg: Float = 0.5f
    internal const val MinFractionSum: Float = 0.0001f
    internal const val InnerHitRadiusFactor: Float = 1.3f
    internal const val DotSweepDeg: Float = 0.1f

    internal const val MinVisibleAlpha: Float = 0.001f
    internal const val FocusedStrokeBoostRatio: Float = 0.16f
    internal const val DimmedStrokeShrinkRatio: Float = 0.10f
    internal const val PressedStrokeShrinkRatio: Float = 0.09f
    internal const val FocusedRadialLiftRatio: Float = 0.08f
    internal const val PressedRadialDropRatio: Float = 0.05f
    internal const val RevealInitialStrokeScale: Float = 0.76f
    internal const val TransitionEdgeStrokeScale: Float = 0.68f
    internal const val CenterPressedScale: Float = 0.93f

    internal const val CenterExitFadeMs: Int = 105
    internal const val CenterExitMotionMs: Int = 130
    internal const val CenterEnterFadeMs: Int = 190
    internal const val CenterEnterSlideRatio: Float = 0.12f
    internal const val CenterExitSlideRatio: Float = 0.10f
    internal const val CenterEnterInitialScale: Float = 0.90f
    internal const val CenterExitTargetScale: Float = 0.92f

    private const val RevealDurationMs: Int = 680
    private const val RetractDurationMs: Int = 340
    private val RevealEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    internal val RevealAnimationSpec = tween<Float>(
        durationMillis = RevealDurationMs,
        easing = RevealEasing,
    )
    internal val RetractAnimationSpec = tween<Float>(
        durationMillis = RetractDurationMs,
        easing = MotionTokens.M3AccelerateEasing,
    )
    internal val MorphAnimationSpec = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 380f,
        visibilityThreshold = 0.001f,
    )
    internal val FocusAnimationSpec = spring(
        dampingRatio = 0.64f,
        stiffness = 460f,
        visibilityThreshold = 0.001f,
    )
    internal val PressDownAnimationSpec = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 950f,
        visibilityThreshold = 0.002f,
    )
    internal val PressReleaseAnimationSpec = spring(
        dampingRatio = 0.56f,
        stiffness = 520f,
        visibilityThreshold = 0.002f,
    )
    internal val CenterEnterSlideSpec = spring(
        dampingRatio = 0.84f,
        stiffness = 480f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
    internal val CenterEnterScaleSpec = spring(
        dampingRatio = 0.78f,
        stiffness = 480f,
        visibilityThreshold = 0.001f,
    )

    fun startAngleDeg(totalSweepDeg: Float = TotalSweepDeg): Float =
        -90f + (360f - totalSweepDeg) / 2f
}

@Immutable
data class AperireArcGaugeSlice(
    val key: String,
    val fraction: Float,
    val color: Color,
)

@Composable
fun <T> AperireArcGauge(
    slices: List<AperireArcGaugeSlice>,
    centerState: T,
    modifier: Modifier = Modifier,
    focusedSliceKey: String? = null,
    diameter: Dp = AperireArcGaugeDefaults.Diameter,
    strokeWidth: Dp = AperireArcGaugeDefaults.StrokeWidth,
    gapWidth: Dp = AperireArcGaugeDefaults.GapWidth,
    onSliceClick: ((String) -> Unit)? = null,
    onCenterClick: (() -> Unit)? = null,
    centerClickEnabled: Boolean = onCenterClick != null,
    centerTransitionDirection: (initial: T, target: T) -> Int = { _, _ -> 1 },
    centerContent: @Composable BoxScope.(T) -> Unit,
) {
    val totalSweepDeg = AperireArcGaugeDefaults.TotalSweepDeg
    val emptyTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val isInspection = LocalInspectionMode.current
    val scope = rememberCoroutineScope()

    val targetSweeps = remember(slices, diameter, strokeWidth, gapWidth, density) {
        val diameterPx = with(density) { diameter.toPx() }
        val strokePx = with(density) { strokeWidth.toPx() }
        val gapPx = with(density) { gapWidth.toPx() }
        val (capAngleDeg, gapAngleDeg) = computeArcAngularMetrics(
            sizePx = effectiveArcDiameter(diameterPx, strokePx),
            strokePx = strokePx,
            gapPx = gapPx,
        )
        allocateArcGaugeSweeps(
            fractions = slices.map { it.fraction },
            totalSweepDeg = totalSweepDeg,
            capAngleDeg = capAngleDeg,
            gapAngleDeg = gapAngleDeg,
        )
    }
    val hasData = remember(targetSweeps) {
        targetSweeps.any { it > AperireArcGaugeDefaults.MinVisibleSweepDeg }
    }

    val animator = remember {
        ArcGaugeAnimator(
            initialSlices = slices,
            initialSweeps = targetSweeps,
            initialFocusedKey = focusedSliceKey,
            initialReveal = if (isInspection && hasData) 1f else 0f,
            initialHasData = hasData,
        )
    }

    LaunchedEffect(slices, targetSweeps, hasData) {
        animator.animateGeometry(
            slices = slices,
            targetSweeps = targetSweeps,
            hasData = hasData,
        )
    }
    LaunchedEffect(focusedSliceKey) {
        animator.animateFocus(focusedSliceKey)
    }

    val centerInteractionSource = remember { MutableInteractionSource() }
    val centerPressScale = rememberCenterPressScale(centerInteractionSource)

    val currentEmptyTrackColor by rememberUpdatedState(emptyTrackColor)
    val currentOnSliceClick by rememberUpdatedState(onSliceClick)
    val currentHaptics by rememberUpdatedState(haptics)

    val startAngleDeg = AperireArcGaugeDefaults.startAngleDeg(totalSweepDeg)
    val focusHeadroomDp = strokeWidth * (
        AperireArcGaugeDefaults.FocusedStrokeBoostRatio / 2f +
            AperireArcGaugeDefaults.FocusedRadialLiftRatio
        )
    val innerDiameter = (diameter - (strokeWidth + focusHeadroomDp) * 2 - AperireArcGaugeDefaults.CenterContentInset)
        .coerceAtLeast(0.dp)
    val canClickCenter = centerClickEnabled && onCenterClick != null

    val sliceA11yModifier = if (onSliceClick != null && slices.isNotEmpty()) {
        Modifier.semantics {
            customActions = slices.map { slice ->
                CustomAccessibilityAction(label = slice.key) {
                    currentHaptics.click()
                    currentOnSliceClick?.invoke(slice.key)
                    true
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(diameter)
            .then(sliceA11yModifier),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(density, strokeWidth) {
                    val strokePx = with(density) { strokeWidth.toPx() }
                    detectTapGestures(
                        onPress = { offset ->
                            val hit = animator.resolveLiveHit(
                                offset = offset,
                                canvasSize = size,
                                strokePx = strokePx,
                                startAngleDeg = startAngleDeg,
                                totalSweepDeg = totalSweepDeg,
                            )
                            val pressedKey = (hit as? ArcGaugeHit.Slice)
                                ?.takeIf { currentOnSliceClick != null }
                                ?.let { animator.activeKeyAt(it.index) }
                            if (pressedKey != null) {
                                scope.launch { animator.pressSlice(pressedKey) }
                            }
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (pressedKey != null) {
                                    scope.launch { animator.releaseSlice(pressedKey) }
                                }
                            }
                        },
                        onTap = { offset ->
                            val hit = animator.resolveLiveHit(
                                offset = offset,
                                canvasSize = size,
                                strokePx = strokePx,
                                startAngleDeg = startAngleDeg,
                                totalSweepDeg = totalSweepDeg,
                            )
                            if (hit is ArcGaugeHit.Slice) {
                                val key = animator.activeKeyAt(hit.index)
                                val sliceCallback = currentOnSliceClick
                                if (key != null && sliceCallback != null) {
                                    currentHaptics.click()
                                    sliceCallback(key)
                                }
                            }
                        },
                    )
                }
                .drawWithCache {
                    val geometry = ArcGaugeGeometry.from(
                        sizePx = size.minDimension,
                        strokePx = strokeWidth.toPx(),
                        gapPx = gapWidth.toPx(),
                        startAngleDeg = startAngleDeg,
                        totalSweepDeg = totalSweepDeg,
                    )
                    onDrawBehind {
                        drawArcGauge(
                            animator = animator,
                            geometry = geometry,
                            emptyTrackColor = currentEmptyTrackColor,
                        )
                    }
                },
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(innerDiameter)
                .graphicsLayer {
                    val scale = centerPressScale.value
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .clickable(
                    enabled = canClickCenter,
                    interactionSource = centerInteractionSource,
                    indication = null,
                    onClick = {
                        haptics.click()
                        onCenterClick?.invoke()
                    },
                ),
        ) {
            AnimatedContent(
                targetState = centerState,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val direction = if (centerTransitionDirection(initialState, targetState) >= 0) {
                        1
                    } else {
                        -1
                    }
                    arcGaugeCenterTransition(direction = direction)
                },
                contentAlignment = Alignment.Center,
                label = "arc_gauge_center_content",
            ) { state ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    centerContent(state)
                }
            }
        }
    }
}

@Composable
private fun rememberCenterPressScale(interactionSource: MutableInteractionSource): Animatable<Float, *> {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    scale.animateTo(
                        targetValue = AperireArcGaugeDefaults.CenterPressedScale,
                        animationSpec = AperireArcGaugeDefaults.PressDownAnimationSpec,
                    )
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    scale.animateTo(
                        targetValue = 1f,
                        animationSpec = AperireArcGaugeDefaults.PressReleaseAnimationSpec,
                    )
                }
            }
        }
    }
    return scale
}

private fun arcGaugeCenterTransition(direction: Int): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(
        animationSpec = tween(
            durationMillis = AperireArcGaugeDefaults.CenterEnterFadeMs,
            easing = MotionTokens.M3DecelerateEasing,
        ),
    ) + slideInVertically(
        animationSpec = AperireArcGaugeDefaults.CenterEnterSlideSpec,
        initialOffsetY = { (it * AperireArcGaugeDefaults.CenterEnterSlideRatio * direction).roundToInt() },
    ) + scaleIn(
        animationSpec = AperireArcGaugeDefaults.CenterEnterScaleSpec,
        initialScale = AperireArcGaugeDefaults.CenterEnterInitialScale,
    ),
    initialContentExit = fadeOut(
        animationSpec = tween(
            durationMillis = AperireArcGaugeDefaults.CenterExitFadeMs,
            easing = MotionTokens.M3AccelerateEasing,
        ),
    ) + slideOutVertically(
        animationSpec = tween(
            durationMillis = AperireArcGaugeDefaults.CenterExitMotionMs,
            easing = MotionTokens.M3AccelerateEasing,
        ),
        targetOffsetY = { (-it * AperireArcGaugeDefaults.CenterExitSlideRatio * direction).roundToInt() },
    ) + scaleOut(
        animationSpec = tween(
            durationMillis = AperireArcGaugeDefaults.CenterExitMotionMs,
            easing = MotionTokens.M3AccelerateEasing,
        ),
        targetScale = AperireArcGaugeDefaults.CenterExitTargetScale,
    ),
    targetContentZIndex = 1f,
    sizeTransform = null,
)

// endregion

// region 2. 单源动画状态机与几何缓存

internal data class ArcSliceTrack(
    val key: String,
    val fromSweep: Float,
    val toSweep: Float,
    val fromColor: Color,
    val toColor: Color,
    val fromEmphasis: Float,
    val toEmphasis: Float,
    val isActive: Boolean,
) {
    fun sweepAt(morphT: Float): Float = lerp(fromSweep, toSweep, morphT).coerceAtLeast(0f)

    fun colorAt(morphT: Float): Color = if (fromColor == toColor) {
        toColor
    } else {
        lerpColor(fromColor, toColor, morphT.coerceIn(0f, 1f))
    }

    fun emphasisAt(focusT: Float): Float = lerp(fromEmphasis, toEmphasis, focusT)
}

private data class FocusEmphasisSpan(
    val from: Float,
    val to: Float,
)

@Stable
private class ArcGaugeAnimator(
    initialSlices: List<AperireArcGaugeSlice>,
    initialSweeps: List<Float>,
    initialFocusedKey: String?,
    initialReveal: Float,
    initialHasData: Boolean,
) {
    val revealAnim = Animatable(initialReveal)
    val morphAnim = Animatable(1f)
    val focusAnim = Animatable(1f)
    val slicePressAnim = Animatable(0f)

    var pressedSliceKey by mutableStateOf<String?>(null)
        private set

    var tracks by mutableStateOf(buildStaticTracks(initialSlices, initialSweeps, initialFocusedKey))
        private set

    // 独立快照映射隔离焦点强调态与几何轨道变更，彻底消除 animateGeometry / animateFocus 并发覆写竞态。
    private var currentFocusedKey by mutableStateOf(initialFocusedKey)
    private var focusSpans by mutableStateOf(
        initialSlices.associate { slice ->
            val e = resolveEmphasis(slice.key, initialFocusedKey)
            slice.key to FocusEmphasisSpan(e, e)
        }
    )

    private var hasCommittedFirstGeometry: Boolean = false
    private var lastHasData: Boolean = initialHasData

    fun emphasisAt(key: String, focusT: Float): Float {
        val span = focusSpans[key]
        return if (span != null) {
            lerp(span.from, span.to, focusT)
        } else {
            resolveEmphasis(key, currentFocusedKey)
        }
    }

    suspend fun animateGeometry(
        slices: List<AperireArcGaugeSlice>,
        targetSweeps: List<Float>,
        hasData: Boolean,
    ) {
        if (!hasCommittedFirstGeometry) {
            hasCommittedFirstGeometry = true
            lastHasData = hasData
            tracks = buildStaticTracks(slices, targetSweeps, currentFocusedKey)
            if (hasData) {
                revealAnim.animateTo(1f, AperireArcGaugeDefaults.RevealAnimationSpec)
            } else {
                revealAnim.snapTo(0f)
            }
            return
        }

        val wasHasData = lastHasData
        lastHasData = hasData

        when {
            !wasHasData && hasData -> {
                tracks = buildStaticTracks(slices, targetSweeps, currentFocusedKey)
                morphAnim.snapTo(1f)
                revealAnim.animateTo(1f, AperireArcGaugeDefaults.RevealAnimationSpec)
            }
            wasHasData && !hasData -> {
                revealAnim.animateTo(0f, AperireArcGaugeDefaults.RetractAnimationSpec)
                tracks = emptyList()
                morphAnim.snapTo(1f)
            }
            hasData -> {
                val morphT = morphAnim.value
                val focusT = focusAnim.value
                val merged = mergeArcSliceTracks(
                    currentTracks = tracks,
                    newSlices = slices,
                    targetSweeps = targetSweeps,
                    focusedKey = currentFocusedKey,
                    morphT = morphT,
                    focusT = focusT,
                )
                val needsMorph = merged.any {
                    !it.isActive ||
                        abs(it.fromSweep - it.toSweep) > AperireArcGaugeDefaults.MinVisibleSweepDeg / 10f ||
                        it.fromColor != it.toColor
                }
                if (needsMorph) {
                    tracks = merged
                    morphAnim.snapTo(0f)
                    morphAnim.animateTo(1f, AperireArcGaugeDefaults.MorphAnimationSpec)
                    tracks = tracks.filter { it.isActive }
                } else {
                    tracks = merged
                }
            }
        }
    }

    suspend fun animateFocus(focusedKey: String?) {
        currentFocusedKey = focusedKey
        val activeTracks = tracks
        if (activeTracks.isEmpty()) {
            focusSpans = emptyMap()
            return
        }
        val focusT = focusAnim.value
        var changed = false
        val updated = HashMap<String, FocusEmphasisSpan>(activeTracks.size)
        for (i in activeTracks.indices) {
            val key = activeTracks[i].key
            val currentEmphasis = emphasisAt(key, focusT)
            val targetEmphasis = resolveEmphasis(key, focusedKey)
            if (abs(currentEmphasis - targetEmphasis) > AperireArcGaugeDefaults.MinVisibleAlpha) {
                changed = true
            }
            updated[key] = FocusEmphasisSpan(currentEmphasis, targetEmphasis)
        }
        focusSpans = updated
        if (!changed) return
        focusAnim.snapTo(0f)
        focusAnim.animateTo(1f, AperireArcGaugeDefaults.FocusAnimationSpec)
    }

    suspend fun pressSlice(key: String) {
        pressedSliceKey = key
        slicePressAnim.animateTo(1f, AperireArcGaugeDefaults.PressDownAnimationSpec)
    }

    suspend fun releaseSlice(key: String) {
        if (pressedSliceKey != key) return
        slicePressAnim.animateTo(0f, AperireArcGaugeDefaults.PressReleaseAnimationSpec)
        if (pressedSliceKey == key && slicePressAnim.value <= AperireArcGaugeDefaults.MinVisibleAlpha) {
            pressedSliceKey = null
        }
    }

    fun resolveLiveHit(
        offset: Offset,
        canvasSize: IntSize,
        strokePx: Float,
        startAngleDeg: Float,
        totalSweepDeg: Float,
    ): ArcGaugeHit? {
        val current = tracks
        val morphT = morphAnim.value
        return resolveArcGaugeHit(
            offset = offset,
            canvasSize = canvasSize,
            strokePx = strokePx,
            startAngleDeg = startAngleDeg,
            totalSweepDeg = totalSweepDeg,
            count = current.size,
            sweepAt = { current[it].sweepAt(morphT) },
        )
    }

    fun activeKeyAt(index: Int): String? = tracks.getOrNull(index)?.takeIf { it.isActive }?.key

    private fun buildStaticTracks(
        slices: List<AperireArcGaugeSlice>,
        sweeps: List<Float>,
        focusedKey: String?,
    ): List<ArcSliceTrack> = slices.mapIndexed { index, slice ->
        val sweep = sweeps.getOrElse(index) { 0f }
        val emphasis = resolveEmphasis(slice.key, focusedKey)
        ArcSliceTrack(
            key = slice.key,
            fromSweep = sweep,
            toSweep = sweep,
            fromColor = slice.color,
            toColor = slice.color,
            fromEmphasis = emphasis,
            toEmphasis = emphasis,
            isActive = true,
        )
    }
}

private data class ArcGaugeGeometry(
    val sizePx: Float,
    val baseStrokePx: Float,
    val capAngleDeg: Float,
    val gapAngleDeg: Float,
    val boundaryHalfInset: Float,
    val startAngleDeg: Float,
    val totalSweepDeg: Float,
    val baseArcInset: Float,
    val baseStroke: Stroke,
    val focusedStroke: Stroke,
    val dimmedStroke: Stroke,
) {
    fun resolveStroke(totalStrokeScale: Float): Stroke = when {
        abs(totalStrokeScale - 1f) <= AperireArcGaugeDefaults.MinVisibleAlpha -> baseStroke
        abs(totalStrokeScale - (1f + AperireArcGaugeDefaults.FocusedStrokeBoostRatio)) <=
            AperireArcGaugeDefaults.MinVisibleAlpha -> focusedStroke
        abs(totalStrokeScale - (1f - AperireArcGaugeDefaults.DimmedStrokeShrinkRatio)) <=
            AperireArcGaugeDefaults.MinVisibleAlpha -> dimmedStroke
        else -> Stroke(width = baseStrokePx * totalStrokeScale, cap = StrokeCap.Round)
    }

    companion object {
        fun from(
            sizePx: Float,
            strokePx: Float,
            gapPx: Float,
            startAngleDeg: Float,
            totalSweepDeg: Float,
        ): ArcGaugeGeometry {
            val focusHeadroom = focusRadialHeadroom(strokePx)
            val baseArcInset = strokePx / 2f + focusHeadroom
            val (capAngleDeg, gapAngleDeg) = computeArcAngularMetrics(
                sizePx = effectiveArcDiameter(sizePx, strokePx),
                strokePx = strokePx,
                gapPx = gapPx,
            )
            return ArcGaugeGeometry(
                sizePx = sizePx,
                baseStrokePx = strokePx,
                capAngleDeg = capAngleDeg,
                gapAngleDeg = gapAngleDeg,
                boundaryHalfInset = capAngleDeg + gapAngleDeg / 2f,
                startAngleDeg = startAngleDeg,
                totalSweepDeg = totalSweepDeg,
                baseArcInset = baseArcInset,
                baseStroke = Stroke(width = strokePx, cap = StrokeCap.Round),
                focusedStroke = Stroke(
                    width = strokePx * (1f + AperireArcGaugeDefaults.FocusedStrokeBoostRatio),
                    cap = StrokeCap.Round,
                ),
                dimmedStroke = Stroke(
                    width = strokePx * (1f - AperireArcGaugeDefaults.DimmedStrokeShrinkRatio),
                    cap = StrokeCap.Round,
                ),
            )
        }
    }
}

// endregion

// region 3. 绘制管线

private fun DrawScope.drawArcGauge(
    animator: ArcGaugeAnimator,
    geometry: ArcGaugeGeometry,
    emptyTrackColor: Color,
) {
    val tracks = animator.tracks
    val revealProgress = animator.revealAnim.value.coerceIn(0f, 1f)
    val morphT = animator.morphAnim.value
    val focusT = animator.focusAnim.value
    val pressT = animator.slicePressAnim.value
    val pressedKey = animator.pressedSliceKey

    var totalSweep = 0f
    for (i in tracks.indices) {
        totalSweep += tracks[i].sweepAt(morphT)
    }

    if (totalSweep <= AperireArcGaugeDefaults.MinVisibleSweepDeg || revealProgress <= 0f) {
        drawArcTrack(
            color = emptyTrackColor,
            startAngle = geometry.startAngleDeg + geometry.capAngleDeg,
            sweepAngle = (geometry.totalSweepDeg - geometry.capAngleDeg * 2f)
                .coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg),
            inset = geometry.baseArcInset,
            sizePx = geometry.sizePx,
            stroke = geometry.baseStroke,
        )
        return
    }

    val scale = if (totalSweep > geometry.totalSweepDeg) geometry.totalSweepDeg / totalSweep else 1f
    val effectiveTotalSweep = totalSweep * scale
    val headRelDeg = effectiveTotalSweep * revealProgress

    if (revealProgress < 1f) {
        drawRetractingEmptyTrack(
            color = emptyTrackColor,
            headRelDeg = headRelDeg,
            geometry = geometry,
        )
    }

    var visibleCount = 0
    var firstVisibleIndex = -1
    var lastVisibleIndex = -1
    for (i in tracks.indices) {
        if (tracks[i].sweepAt(morphT) * scale > AperireArcGaugeDefaults.MinVisibleSweepDeg) {
            visibleCount++
            if (firstVisibleIndex < 0) firstVisibleIndex = i
            lastVisibleIndex = i
        }
    }

    var cursorRelDeg = 0f
    for (i in tracks.indices) {
        val track = tracks[i]
        val rawSweep = track.sweepAt(morphT) * scale
        if (rawSweep > AperireArcGaugeDefaults.MinVisibleSweepDeg) {
            val startInset = if (visibleCount > 1 && i != firstVisibleIndex) {
                geometry.boundaryHalfInset
            } else {
                geometry.capAngleDeg
            }
            val endInset = if (visibleCount > 1 && i != lastVisibleIndex) {
                geometry.boundaryHalfInset
            } else {
                geometry.capAngleDeg
            }
            val availableSweep = rawSweep - startInset - endInset
            val arcRelStart: Float
            val arcRelEnd: Float
            if (availableSweep >= AperireArcGaugeDefaults.DotSweepDeg) {
                arcRelStart = cursorRelDeg + startInset
                arcRelEnd = arcRelStart + availableSweep
            } else {
                val dotCenter = cursorRelDeg + startInset + availableSweep / 2f
                arcRelStart = dotCenter - AperireArcGaugeDefaults.DotSweepDeg / 2f
                arcRelEnd = dotCenter + AperireArcGaugeDefaults.DotSweepDeg / 2f
            }

            val segRelStart: Float
            val segSweep: Float
            val segRevealAlpha: Float
            if (revealProgress >= 1f) {
                segRelStart = arcRelStart
                segSweep = arcRelEnd - arcRelStart
                segRevealAlpha = 1f
            } else {
                if (headRelDeg <= arcRelStart) break
                val visibleEnd = minOf(arcRelEnd, headRelDeg)
                segRelStart = arcRelStart
                segSweep = (visibleEnd - arcRelStart).coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg)
                val fadeSpan = geometry.capAngleDeg.coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg)
                segRevealAlpha = smoothstep(((headRelDeg - arcRelStart) / fadeSpan).coerceIn(0f, 1f))
            }

            drawSliceTrack(
                track = track,
                relStartDeg = segRelStart,
                sweepDeg = segSweep,
                revealAlpha = segRevealAlpha,
                rawSweep = rawSweep,
                morphT = morphT,
                emphasis = animator.emphasisAt(track.key, focusT),
                revealProgress = revealProgress,
                pressAmount = if (pressedKey == track.key) pressT else 0f,
                geometry = geometry,
            )
        }
        cursorRelDeg += rawSweep
    }
}

private fun DrawScope.drawSliceTrack(
    track: ArcSliceTrack,
    relStartDeg: Float,
    sweepDeg: Float,
    revealAlpha: Float,
    rawSweep: Float,
    morphT: Float,
    emphasis: Float,
    revealProgress: Float,
    pressAmount: Float,
    geometry: ArcGaugeGeometry,
) {
    val dimT = (-emphasis).coerceIn(0f, 1f)
    val focusAlpha = lerp(1f, AperireArcGaugeDefaults.DimmedSliceAlpha, dimT)

    val isEnteringOrExiting = (!track.isActive || track.fromSweep == 0f) && morphT < 1f
    val edgeT = if (isEnteringOrExiting) {
        smoothstep((rawSweep / (geometry.capAngleDeg * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f))
    } else {
        1f
    }

    val finalAlpha = (focusAlpha * revealAlpha * edgeT).coerceIn(0f, 1f)
    if (finalAlpha <= AperireArcGaugeDefaults.MinVisibleAlpha) return

    val emphasisStrokeScale = if (emphasis >= 0f) {
        1f + emphasis * AperireArcGaugeDefaults.FocusedStrokeBoostRatio
    } else {
        1f + emphasis * AperireArcGaugeDefaults.DimmedStrokeShrinkRatio
    }
    val revealStrokeScale = if (revealProgress < 1f) {
        lerp(AperireArcGaugeDefaults.RevealInitialStrokeScale, 1f, revealAlpha)
    } else {
        1f
    }
    val edgeStrokeScale = if (isEnteringOrExiting) {
        lerp(AperireArcGaugeDefaults.TransitionEdgeStrokeScale, 1f, edgeT)
    } else {
        1f
    }
    val pressStrokeScale = 1f - pressAmount * AperireArcGaugeDefaults.PressedStrokeShrinkRatio
    val totalStrokeScale = (emphasisStrokeScale * revealStrokeScale * edgeStrokeScale * pressStrokeScale)
        .coerceAtLeast(0.4f)

    val stroke = geometry.resolveStroke(totalStrokeScale)

    val radialShiftPx = geometry.baseStrokePx * (
        emphasis.coerceAtLeast(0f) * AperireArcGaugeDefaults.FocusedRadialLiftRatio -
            pressAmount * AperireArcGaugeDefaults.PressedRadialDropRatio
        )
    val effectiveInset = (geometry.baseArcInset - radialShiftPx)
        .coerceAtLeast(stroke.width / 2f)

    drawArcTrack(
        color = track.colorAt(morphT).copy(alpha = finalAlpha),
        startAngle = geometry.startAngleDeg + relStartDeg,
        sweepAngle = sweepDeg,
        inset = effectiveInset,
        sizePx = geometry.sizePx,
        stroke = stroke,
    )
}

private fun DrawScope.drawRetractingEmptyTrack(
    color: Color,
    headRelDeg: Float,
    geometry: ArcGaugeGeometry,
) {
    val gapOpenT = smoothstep((headRelDeg / (geometry.capAngleDeg * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f))
    val trackStartRel = geometry.capAngleDeg + headRelDeg + (geometry.capAngleDeg + geometry.gapAngleDeg) * gapOpenT
    val trackEndRel = geometry.totalSweepDeg - geometry.capAngleDeg
    val remainingSweep = trackEndRel - trackStartRel
    if (remainingSweep <= 0f) return

    val tailFadeSpan = (geometry.capAngleDeg * 2f).coerceAtLeast(1f)
    val tailAlpha = smoothstep((remainingSweep / tailFadeSpan).coerceIn(0f, 1f))
    if (tailAlpha <= AperireArcGaugeDefaults.MinVisibleAlpha) return

    drawArcTrack(
        color = color.copy(alpha = color.alpha * tailAlpha),
        startAngle = geometry.startAngleDeg + trackStartRel,
        sweepAngle = remainingSweep.coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg),
        inset = geometry.baseArcInset,
        sizePx = geometry.sizePx,
        stroke = geometry.baseStroke,
    )
}

private fun DrawScope.drawArcTrack(
    color: Color,
    startAngle: Float,
    sweepAngle: Float,
    inset: Float,
    sizePx: Float,
    stroke: Stroke,
) {
    val arcSpan = (sizePx - inset * 2f).coerceAtLeast(1f)
    drawArc(
        color = color,
        startAngle = startAngle,
        sweepAngle = sweepAngle,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = Size(arcSpan, arcSpan),
        style = stroke,
    )
}

// endregion

// region 4. 几何分配与命中算法

internal sealed interface ArcGaugeHit {
    data object Center : ArcGaugeHit
    data class Slice(val index: Int) : ArcGaugeHit
}

internal data class ArcSliceDrawSegment(
    val relStartDeg: Float,
    val sweepDeg: Float,
    val revealAlpha: Float,
)

internal fun resolveRevealedSliceSegment(
    cursorRelDeg: Float,
    rawSweepDeg: Float,
    startInsetDeg: Float,
    endInsetDeg: Float,
    capAngleDeg: Float,
    headRelDeg: Float,
    revealProgress: Float,
): ArcSliceDrawSegment? {
    val availableSweep = rawSweepDeg - startInsetDeg - endInsetDeg
    val arcRelStart: Float
    val arcRelEnd: Float
    if (availableSweep >= AperireArcGaugeDefaults.DotSweepDeg) {
        arcRelStart = cursorRelDeg + startInsetDeg
        arcRelEnd = arcRelStart + availableSweep
    } else {
        val dotCenter = cursorRelDeg + startInsetDeg + availableSweep / 2f
        arcRelStart = dotCenter - AperireArcGaugeDefaults.DotSweepDeg / 2f
        arcRelEnd = dotCenter + AperireArcGaugeDefaults.DotSweepDeg / 2f
    }

    if (revealProgress >= 1f) {
        return ArcSliceDrawSegment(
            relStartDeg = arcRelStart,
            sweepDeg = arcRelEnd - arcRelStart,
            revealAlpha = 1f,
        )
    }

    if (headRelDeg <= arcRelStart) return null
    val visibleEnd = minOf(arcRelEnd, headRelDeg)
    val drawSweep = (visibleEnd - arcRelStart).coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg)
    val fadeSpan = capAngleDeg.coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg)
    val revealAlpha = smoothstep(((headRelDeg - arcRelStart) / fadeSpan).coerceIn(0f, 1f))
    return ArcSliceDrawSegment(
        relStartDeg = arcRelStart,
        sweepDeg = drawSweep,
        revealAlpha = revealAlpha,
    )
}

internal fun computeArcAngularMetrics(
    sizePx: Float,
    strokePx: Float,
    gapPx: Float,
): Pair<Float, Float> {
    val rMid = (sizePx - strokePx) / 2f
    val circumference = (2.0 * PI * rMid).toFloat().coerceAtLeast(1f)
    // StrokeCap.Round 会在两端各外扩半个线宽，需从弧度中扣除防止相邻圆头重叠
    val capAngleDeg = ((strokePx / 2f) / circumference) * 360f
    val gapAngleDeg = (gapPx / circumference) * 360f
    return capAngleDeg to gapAngleDeg
}

/**
 * Water-filling 槽位分配：为每个非零扇区保底分配容纳圆头与间隙所需的最小角度，
 * 将剩余角度按原始占比分给其余扇区，彻底消除极小占比下的圆点重叠。
 */
internal fun allocateArcGaugeSweeps(
    fractions: List<Float>,
    totalSweepDeg: Float,
    capAngleDeg: Float,
    gapAngleDeg: Float,
): List<Float> {
    if (fractions.isEmpty() || totalSweepDeg <= 0f) return List(fractions.size) { 0f }

    val sanitized = FloatArray(fractions.size) { index ->
        val value = fractions[index]
        if (value.isFinite() && value > 0f) value else 0f
    }
    val activeIndices = ArrayList<Int>(fractions.size)
    for (i in sanitized.indices) {
        if (sanitized[i] > AperireArcGaugeDefaults.MinFractionSum) {
            activeIndices.add(i)
        }
    }
    if (activeIndices.isEmpty()) return List(fractions.size) { 0f }
    if (activeIndices.size == 1) {
        val result = MutableList(fractions.size) { 0f }
        result[activeIndices[0]] = totalSweepDeg
        return result
    }

    val boundaryHalfInset = capAngleDeg + gapAngleDeg / 2f
    val firstActive = activeIndices.first()
    val lastActive = activeIndices.last()
    val minSlots = FloatArray(fractions.size)
    var totalMinSlot = 0f
    for (idx in activeIndices) {
        val startInset = if (idx == firstActive) capAngleDeg else boundaryHalfInset
        val endInset = if (idx == lastActive) capAngleDeg else boundaryHalfInset
        val slot = startInset + endInset
        minSlots[idx] = slot
        totalMinSlot += slot
    }

    if (totalMinSlot >= totalSweepDeg) {
        val scale = totalSweepDeg / totalMinSlot
        return List(fractions.size) { i -> minSlots[i] * scale }
    }

    return distributeWaterFillingSweeps(
        sanitizedFractions = sanitized,
        activeIndices = activeIndices,
        minSlots = minSlots,
        totalSweepDeg = totalSweepDeg,
    )
}

private fun distributeWaterFillingSweeps(
    sanitizedFractions: FloatArray,
    activeIndices: List<Int>,
    minSlots: FloatArray,
    totalSweepDeg: Float,
): List<Float> {
    val locked = BooleanArray(sanitizedFractions.size)
    val allocated = FloatArray(sanitizedFractions.size)
    var remainingSweep = totalSweepDeg

    var freeFractionSum = sumFreeFractions(activeIndices, locked, sanitizedFractions)
    var converged = false
    while (!converged && freeFractionSum > AperireArcGaugeDefaults.MinFractionSum) {
        var newlyLocked = false
        for (idx in activeIndices) {
            if (!locked[idx] && (sanitizedFractions[idx] / freeFractionSum) * remainingSweep < minSlots[idx]) {
                locked[idx] = true
                allocated[idx] = minSlots[idx]
                remainingSweep -= minSlots[idx]
                newlyLocked = true
            }
        }
        if (newlyLocked) {
            freeFractionSum = sumFreeFractions(activeIndices, locked, sanitizedFractions)
        } else {
            for (idx in activeIndices) {
                if (!locked[idx]) {
                    allocated[idx] = (sanitizedFractions[idx] / freeFractionSum) * remainingSweep
                }
            }
            converged = true
        }
    }

    return allocated.asList()
}

private fun sumFreeFractions(
    activeIndices: List<Int>,
    locked: BooleanArray,
    sanitizedFractions: FloatArray,
): Float {
    var sum = 0f
    for (idx in activeIndices) {
        if (!locked[idx]) sum += sanitizedFractions[idx]
    }
    return sum
}

internal fun resolveArcGaugeHit(
    offset: Offset,
    canvasSize: IntSize,
    strokePx: Float,
    startAngleDeg: Float,
    totalSweepDeg: Float,
    count: Int,
    sweepAt: (Int) -> Float,
): ArcGaugeHit? {
    val cx = canvasSize.width / 2f
    val cy = canvasSize.height / 2f
    val dx = offset.x - cx
    val dy = offset.y - cy
    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
    val outerR = minOf(canvasSize.width, canvasSize.height) / 2f
    val innerR = (outerR - strokePx * AperireArcGaugeDefaults.InnerHitRadiusFactor).coerceAtLeast(0f)

    if (dist < innerR) return ArcGaugeHit.Center
    if (dist > outerR) return null

    var totalSweep = 0f
    for (i in 0 until count) {
        totalSweep += sweepAt(i).coerceAtLeast(0f)
    }
    if (totalSweep <= AperireArcGaugeDefaults.MinVisibleSweepDeg) return null

    var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    if (deg < 0f) deg += 360f
    val normalizedStart = ((startAngleDeg % 360f) + 360f) % 360f
    val relDeg = (deg - normalizedStart + 360f) % 360f
    if (relDeg > totalSweepDeg) return null

    val scale = if (totalSweep > totalSweepDeg) totalSweepDeg / totalSweep else 1f
    var acc = 0f
    for (i in 0 until count) {
        val sweep = sweepAt(i).coerceAtLeast(0f) * scale
        if (sweep > AperireArcGaugeDefaults.MinVisibleSweepDeg && relDeg in acc..(acc + sweep)) {
            return ArcGaugeHit.Slice(i)
        }
        acc += sweep
    }
    return null
}

internal fun resolveRetractingEmptyTrack(
    headRelDeg: Float,
    totalSweepDeg: Float,
    capAngleDeg: Float,
    gapAngleDeg: Float,
): ArcSliceDrawSegment? {
    val gapOpenT = smoothstep((headRelDeg / (capAngleDeg * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f))
    val trackStartRel = capAngleDeg + headRelDeg + (capAngleDeg + gapAngleDeg) * gapOpenT
    val trackEndRel = totalSweepDeg - capAngleDeg
    val remainingSweep = trackEndRel - trackStartRel
    if (remainingSweep <= 0f) return null

    val tailFadeSpan = (capAngleDeg * 2f).coerceAtLeast(1f)
    val tailAlpha = smoothstep((remainingSweep / tailFadeSpan).coerceIn(0f, 1f))
    if (tailAlpha <= AperireArcGaugeDefaults.MinVisibleAlpha) return null

    return ArcSliceDrawSegment(
        relStartDeg = trackStartRel,
        sweepDeg = remainingSweep.coerceAtLeast(AperireArcGaugeDefaults.DotSweepDeg),
        revealAlpha = tailAlpha,
    )
}

internal fun mergeArcSliceTracks(
    currentTracks: List<ArcSliceTrack>,
    newSlices: List<AperireArcGaugeSlice>,
    targetSweeps: List<Float>,
    focusedKey: String?,
    morphT: Float,
    focusT: Float,
): List<ArcSliceTrack> {
    val oldIndexByKey = HashMap<String, Int>(currentTracks.size)
    currentTracks.forEachIndexed { index, track -> oldIndexByKey[track.key] = index }
    val newKeySet = HashSet<String>(newSlices.size).apply {
        newSlices.forEach { add(it.key) }
    }

    val result = ArrayList<ArcSliceTrack>(currentTracks.size + newSlices.size)
    var oldCursor = 0

    fun emitRemovedBefore(limitExclusive: Int) {
        while (oldCursor < limitExclusive && oldCursor < currentTracks.size) {
            val old = currentTracks[oldCursor++]
            if (old.key !in newKeySet) {
                val liveSweep = old.sweepAt(morphT)
                if (liveSweep > AperireArcGaugeDefaults.MinVisibleSweepDeg) {
                    val liveColor = old.colorAt(morphT)
                    val liveEmphasis = old.emphasisAt(focusT)
                    result.add(
                        ArcSliceTrack(
                            key = old.key,
                            fromSweep = liveSweep,
                            toSweep = 0f,
                            fromColor = liveColor,
                            toColor = liveColor,
                            fromEmphasis = liveEmphasis,
                            toEmphasis = liveEmphasis,
                            isActive = false,
                        ),
                    )
                }
            }
        }
    }

    newSlices.forEachIndexed { index, slice ->
        val oldIndex = oldIndexByKey[slice.key]
        val targetSweep = targetSweeps.getOrElse(index) { 0f }
        val targetEmphasis = resolveEmphasis(slice.key, focusedKey)
        if (oldIndex != null) {
            emitRemovedBefore(oldIndex)
            val old = currentTracks[oldIndex]
            result.add(
                ArcSliceTrack(
                    key = slice.key,
                    fromSweep = old.sweepAt(morphT),
                    toSweep = targetSweep,
                    fromColor = old.colorAt(morphT),
                    toColor = slice.color,
                    fromEmphasis = old.emphasisAt(focusT),
                    toEmphasis = targetEmphasis,
                    isActive = true,
                ),
            )
            if (oldIndex >= oldCursor) oldCursor = oldIndex + 1
        } else {
            result.add(
                ArcSliceTrack(
                    key = slice.key,
                    fromSweep = 0f,
                    toSweep = targetSweep,
                    fromColor = slice.color,
                    toColor = slice.color,
                    fromEmphasis = targetEmphasis,
                    toEmphasis = targetEmphasis,
                    isActive = true,
                ),
            )
        }
    }
    emitRemovedBefore(currentTracks.size)
    return result
}

private fun focusRadialHeadroom(strokePx: Float): Float = strokePx * (
    AperireArcGaugeDefaults.FocusedStrokeBoostRatio / 2f +
        AperireArcGaugeDefaults.FocusedRadialLiftRatio
    )

private fun effectiveArcDiameter(sizePx: Float, strokePx: Float): Float =
    (sizePx - focusRadialHeadroom(strokePx) * 2f).coerceAtLeast(strokePx + 1f)

private fun resolveEmphasis(key: String, focusedKey: String?): Float = when {
    focusedKey == null -> 0f
    key == focusedKey -> 1f
    else -> -1f
}

private fun smoothstep(t: Float): Float = t * t * (3f - 2f * t)

// endregion

@Preview(name = "Aperire Arc Gauge Preview", showBackground = true)
@Composable
private fun AperireArcGaugePreview() {
    AperireTheme {
        val scheme = MaterialTheme.colorScheme
        AperireArcGauge(
            slices = listOf(
                AperireArcGaugeSlice(key = "a", fraction = 0.96f, color = scheme.primary),
                AperireArcGaugeSlice(key = "b", fraction = 0.02f, color = scheme.tertiary),
                AperireArcGaugeSlice(key = "c", fraction = 0.01f, color = scheme.secondary),
                AperireArcGaugeSlice(key = "d", fraction = 0.01f, color = scheme.outline),
            ),
            centerState = "96%" to "Fiction",
        ) { (value, label) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Serif),
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}
