package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterEdgeRailMode
import com.dollchestra.aperire.domain.reader.EdgeDragDecision
import com.dollchestra.aperire.domain.reader.ReaderEdgeRailMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.SideEdgeComponent
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// region 1. 共享边缘视觉 Token 与通用原语

internal object SideEdgeTokens {
    val EdgeTouchStripWidth = 28.dp
    val EdgeVerticalGuardTop = 64.dp
    val EdgeVerticalGuardBottom = 64.dp

    val TrackCanvasWidth = 14.dp
    val TrackMinHeight = 136.dp
    val TrackMaxHeight = 224.dp
    const val TRACK_HEIGHT_FRACTION = 0.34f
    const val TRACK_VERTICAL_BIAS = 0.16f
    const val SHARED_JUMP_TRAIL_VERTICAL_BIAS = -0.34f

    val TrackIdleWidth = 2.dp
    val TrackActiveWidth = 4.dp
    val TrackIdleThumbRadius = 2.dp
    val TrackActiveThumbRadius = 3.25.dp
    val TrackIdleCutoutWidth = 1.dp
    val TrackActiveCutoutWidth = 1.5.dp
    val TrackMarkerDotRadius = 1.5.dp
    val TrackOriginRingOuterRadius = 3.75.dp
    val TrackOriginRingInnerRadius = 2.15.dp

    val OverlayInwardGap = 20.dp
    val FloatingCapsuleEstimatedHalfHeight = 15.dp
    const val SURFACE_BORDER_ALPHA = 0.32f
    const val OVERLAY_ENTER_SCALE = 0.90f
    const val OVERLAY_EXIT_SCALE = 0.94f

    val BrightnessDragSpan = 220.dp
    val BrightnessAutoSnapOvershoot = 20.dp
    val BrightnessAutoReleaseOvershoot = 8.dp
    const val BRIGHTNESS_AUTO_SCALE = 1.04f
    const val BRIGHTNESS_OVERLAY_LINGER_MS = 320L

    val ChapterRailMaxPerPageDrag = 38.dp
    val PeekCommitLockThreshold = 44.dp
    val PeekCommitUnlockThreshold = 26.dp
    val PeekPullFollowMaxShift = 8.dp
    val PeekArrowPullShift = 2.dp
    const val PEEK_LOCKED_SCALE = 1.04f
    const val SCROLL_HAPTIC_BUCKETS = 20
    const val SCROLL_PREVIEW_DELTA_THRESHOLD = 0.004f
    const val TABULAR_NUMBERS_FEATURE = "tnum"
}

internal enum class SideEdgeTrackFillDirection {
    TopToBottom,
    BottomToTop
}

@Composable
internal fun SideEdgeTrack(
    fractionProvider: () -> Float,
    trackHeight: Dp,
    active: Boolean,
    fillDirection: SideEdgeTrackFillDirection,
    indicatorColor: Color,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
    originFractionProvider: () -> Float? = { null },
    isEmphasizedProvider: () -> Boolean = { false },
    markerFractions: List<Float> = emptyList(),
    cutoutColor: Color = LocalReadingColors.current.background
) {
    val activeProgressState = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "side_edge_track_active_progress"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val idleTrackColor = indicatorColor.copy(alpha = 0.14f)
    val activeTrackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val idleFillColor = indicatorColor.copy(alpha = 0.44f)
    val idleThumbColor = indicatorColor.copy(alpha = 0.78f)
    val idleMarkerColor = indicatorColor.copy(alpha = 0.56f)
    val activeMarkerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = contentDescriptionText }
            .width(SideEdgeTokens.TrackCanvasWidth)
            .height(trackHeight)
    ) {
        val activeProgress = activeProgressState.value
        val centerX = size.width / 2f
        val barWidthPx = lerpFloat(
            SideEdgeTokens.TrackIdleWidth.toPx(),
            SideEdgeTokens.TrackActiveWidth.toPx(),
            activeProgress
        )
        val barLeft = centerX - barWidthPx / 2f
        val barRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f)

        val thumbRadiusPx = lerpFloat(
            SideEdgeTokens.TrackIdleThumbRadius.toPx(),
            SideEdgeTokens.TrackActiveThumbRadius.toPx(),
            activeProgress
        )
        val cutoutWidthPx = lerpFloat(
            SideEdgeTokens.TrackIdleCutoutWidth.toPx(),
            SideEdgeTokens.TrackActiveCutoutWidth.toPx(),
            activeProgress
        )
        // Fixed travel padding keeps the thumb and origin ring anchored without edge clipping.
        val maxNodeRadius = maxOf(SideEdgeTokens.TrackActiveThumbRadius, SideEdgeTokens.TrackOriginRingOuterRadius)
        val travelPadPx = (maxNodeRadius + SideEdgeTokens.TrackActiveCutoutWidth).toPx()
        val usableSpanPx = (size.height - travelPadPx * 2f).coerceAtLeast(0f)

        fun fractionToY(fraction: Float): Float {
            val clamped = fraction.coerceIn(0f, 1f)
            return when (fillDirection) {
                SideEdgeTrackFillDirection.TopToBottom -> travelPadPx + usableSpanPx * clamped
                SideEdgeTrackFillDirection.BottomToTop -> size.height - travelPadPx - usableSpanPx * clamped
            }
        }

        val clampedFraction = fractionProvider().coerceIn(0f, 1f)
        val thumbY = fractionToY(clampedFraction)
        val baseTrackColor = lerp(idleTrackColor, activeTrackColor, activeProgress)
        val fillColor = lerp(idleFillColor, primaryColor, activeProgress)
        val thumbColor = lerp(idleThumbColor, primaryColor, activeProgress)
        val markerColor = lerp(idleMarkerColor, activeMarkerColor, activeProgress)

        drawRoundRect(
            color = baseTrackColor,
            topLeft = Offset(barLeft, 0f),
            size = Size(barWidthPx, size.height),
            cornerRadius = barRadius
        )

        when (fillDirection) {
            SideEdgeTrackFillDirection.TopToBottom -> {
                val fillHeight = thumbY.coerceIn(barWidthPx, size.height)
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(barLeft, 0f),
                    size = Size(barWidthPx, fillHeight),
                    cornerRadius = barRadius
                )
            }
            SideEdgeTrackFillDirection.BottomToTop -> {
                val fillHeight = (size.height - thumbY).coerceIn(barWidthPx, size.height)
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(barLeft, size.height - fillHeight),
                    size = Size(barWidthPx, fillHeight),
                    cornerRadius = barRadius
                )
            }
        }

        val markerRadiusPx = SideEdgeTokens.TrackMarkerDotRadius.toPx()
        val thumbClearancePx = thumbRadiusPx + cutoutWidthPx + markerRadiusPx
        markerFractions.forEach { markerFraction ->
            val markerY = fractionToY(markerFraction)
            if (abs(markerY - thumbY) > thumbClearancePx) {
                drawCircle(
                    color = markerColor,
                    radius = markerRadiusPx,
                    center = Offset(centerX, markerY)
                )
            }
        }

        val originFraction = originFractionProvider()
        if (originFraction != null) {
            val outerRadiusPx = SideEdgeTokens.TrackOriginRingOuterRadius.toPx()
            val innerRadiusPx = SideEdgeTokens.TrackOriginRingInnerRadius.toPx()
            val originCenter = Offset(centerX, fractionToY(originFraction))
            drawCircle(
                color = cutoutColor,
                radius = outerRadiusPx + cutoutWidthPx,
                center = originCenter
            )
            drawCircle(
                color = thumbColor,
                radius = outerRadiusPx,
                center = originCenter
            )
            drawCircle(
                color = cutoutColor,
                radius = innerRadiusPx,
                center = originCenter
            )
        }

        if (isEmphasizedProvider()) {
            drawCircle(
                color = thumbColor.copy(alpha = 0.22f),
                radius = thumbRadiusPx * 1.85f,
                center = Offset(centerX, thumbY)
            )
        }
        drawCircle(
            color = cutoutColor,
            radius = thumbRadiusPx + cutoutWidthPx,
            center = Offset(centerX, thumbY)
        )
        drawCircle(
            color = thumbColor,
            radius = thumbRadiusPx,
            center = Offset(centerX, thumbY)
        )
    }
}

@Composable
internal fun SideEdgeFloatingCapsule(
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    horizontalSpacing: Dp = 5.dp,
    content: @Composable RowScope.() -> Unit
) {
    val emphasisProgressState = animateFloatAsState(
        targetValue = if (emphasized) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "side_edge_capsule_emphasis"
    )
    val idleContainer = MaterialTheme.colorScheme.surfaceContainerHigh
    val emphasizedContainer = MaterialTheme.colorScheme.primaryContainer
    val idleBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SideEdgeTokens.SURFACE_BORDER_ALPHA)
    val emphasizedBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            .clip(PillShape)
            .drawBehind {
                val p = emphasisProgressState.value
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = lerp(idleContainer, emphasizedContainer, p), cornerRadius = radius)
                drawRoundRect(
                    color = lerp(idleBorder, emphasizedBorder, p),
                    cornerRadius = radius,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            content = content
        )
    }
}

// endregion

// region 2. 入口与状态控制器

private data class ChapterPeekUiState(
    val active: Boolean = false,
    val side: SideEdgeSlot = SideEdgeSlot.Right,
    val originPage: Int = 1,
    val originProgress: Float = 0f,
    val originFraction: Float = 0f,
    val targetPage: Int = 1,
    val targetProgress: Float = 0f,
    val totalPages: Int = 1,
    val isScrollMode: Boolean = false,
    val isCommitLocked: Boolean = false,
    val hasMovedFromOrigin: Boolean = false,
    val inwardPullFraction: Float = 0f
)

private data class EdgeGestureMetrics(
    val edgeTouchWidthPx: Float,
    val topGuardPx: Float,
    val bottomGuardPx: Float,
    val brightnessDragSpanPx: Float,
    val brightnessAutoSnapOvershootPx: Float,
    val brightnessAutoReleaseOvershootPx: Float,
    val trackHeightPx: Float,
    val maxPerPagePx: Float,
    val commitLockThresholdPx: Float,
    val commitUnlockThresholdPx: Float,
    val touchSlopPx: Float
)

@Stable
private class SideEdgeRailController(
    initialBrightness: Float,
    initialBrightnessSide: SideEdgeSlot,
    initialChapterRailSide: SideEdgeSlot
) {
    var isBrightnessDragging by mutableStateOf(false)
    var isBrightnessAuto by mutableStateOf(false)
    var brightnessSide by mutableStateOf(initialBrightnessSide)
    var hudBrightness by mutableFloatStateOf(initialBrightness)
    var lastChapterRailSide by mutableStateOf(initialChapterRailSide)
    var peekState by mutableStateOf(ChapterPeekUiState(side = initialChapterRailSide))

    var activeBrightnessSide: SideEdgeSlot? = null
    var activeChapterRailSide: SideEdgeSlot? = null
    var currentPage: Int = 1
    var totalPages: Int = 1
    var currentChapterProgress: Float = 0f
    var isScrollMode: Boolean = false
    var resolveStartBrightness: () -> Float = { ReadingSettings.DEFAULT_CUSTOM_BRIGHTNESS }
    var onPreviewBrightness: (Boolean, Float) -> Unit = { _, _ -> }
    var onCommitBrightness: (Boolean, Float) -> Unit = { _, _ -> }
    var onPreviewChapterPeek: (Float, Int) -> Unit = { _, _ -> }
    var onCommitChapterPeek: (Float, Int) -> Unit = { _, _ -> }
    var onCancelChapterPeek: (Float, Int) -> Unit = { _, _ -> }
    var onActiveDragSideChange: (SideEdgeSlot?) -> Unit = {}

    fun cancelActiveGestures() {
        val activePeek = peekState
        var clearedAny = false
        if (activePeek.active) {
            onCancelChapterPeek(activePeek.originProgress, activePeek.originPage)
            peekState = activePeek.copy(active = false)
            clearedAny = true
        }
        if (isBrightnessDragging) {
            isBrightnessDragging = false
            clearedAny = true
        }
        if (clearedAny) {
            onActiveDragSideChange(null)
        }
    }
}

/**
 * 左右边缘快捷交互轨：隐形纵向亮度滑轨 + 常驻极细本章进度与书口速翻窥视轨，支持在左右边缘间互换。
 *
 * 通过包裹阅读区并在 [PointerEventPass.Initial] 做方向锁定，保证单击翻页、水平滑页与系统边缘返回完全透传。
 */
@Composable
fun ReaderSideEdgeRails(
    enabled: Boolean,
    idleVisible: Boolean,
    settings: ReadingSettings,
    isVerticalWriting: Boolean,
    currentPage: Int,
    totalPages: Int,
    currentChapterProgress: Float,
    isScrollMode: Boolean,
    chapterBookmarkFractions: List<Float>,
    indicatorColor: Color,
    suppressIdleChapterRail: Boolean,
    resolveStartBrightness: () -> Float,
    onPreviewBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onCommitBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onPreviewChapterPeek: (progress: Float, page: Int) -> Unit,
    onCommitChapterPeek: (progress: Float, page: Int) -> Unit,
    onCancelChapterPeek: (originProgress: Float, originPage: Int) -> Unit,
    onActiveDragSideChange: (SideEdgeSlot?) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current

    val configuredBrightnessSide = settings.sideOf(SideEdgeComponent.EdgeBrightness)
    val configuredChapterRailSide = settings.sideOf(SideEdgeComponent.ChapterEdgeRail)
    val canInteractiveChapterRail = isScrollMode || totalPages > 1

    val controller = remember {
        SideEdgeRailController(
            initialBrightness = settings.customBrightness,
            initialBrightnessSide = configuredBrightnessSide ?: SideEdgeSlot.Left,
            initialChapterRailSide = configuredChapterRailSide ?: SideEdgeSlot.Right
        )
    }
    SideEffect {
        controller.activeBrightnessSide = if (enabled) configuredBrightnessSide else null
        controller.activeChapterRailSide = if (enabled && canInteractiveChapterRail) configuredChapterRailSide else null
        controller.currentPage = currentPage
        controller.totalPages = totalPages
        controller.currentChapterProgress = currentChapterProgress
        controller.isScrollMode = isScrollMode
        controller.resolveStartBrightness = resolveStartBrightness
        controller.onPreviewBrightness = onPreviewBrightness
        controller.onCommitBrightness = onCommitBrightness
        controller.onPreviewChapterPeek = onPreviewChapterPeek
        controller.onCommitChapterPeek = onCommitChapterPeek
        controller.onCancelChapterPeek = onCancelChapterPeek
        controller.onActiveDragSideChange = onActiveDragSideChange
    }

    LaunchedEffect(enabled) {
        if (!enabled) controller.cancelActiveGestures()
    }

    val currentChapterFraction = remember(currentPage, totalPages, currentChapterProgress, isScrollMode) {
        ReaderEdgeRailMath.computeChapterFraction(
            currentPage = currentPage,
            totalPages = totalPages,
            chapterProgress = currentChapterProgress,
            isScrollMode = isScrollMode
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val margins = settings.resolveEffectivePageMargins(
            isVertical = isVerticalWriting,
            viewportWidthDp = maxWidth.value,
            viewportHeightDp = maxHeight.value
        )
        val leftInset = ReaderEdgeRailMath.computeEdgeMarginInsetDp(margins.leftDp).dp
        val rightInset = ReaderEdgeRailMath.computeEdgeMarginInsetDp(margins.rightDp).dp
        val sharedTrackHeight = (maxHeight * SideEdgeTokens.TRACK_HEIGHT_FRACTION)
            .coerceIn(SideEdgeTokens.TrackMinHeight, SideEdgeTokens.TrackMaxHeight)

        val gestureMetrics = remember(density, viewConfiguration, sharedTrackHeight) {
            with(density) {
                EdgeGestureMetrics(
                    edgeTouchWidthPx = SideEdgeTokens.EdgeTouchStripWidth.toPx(),
                    topGuardPx = SideEdgeTokens.EdgeVerticalGuardTop.toPx(),
                    bottomGuardPx = SideEdgeTokens.EdgeVerticalGuardBottom.toPx(),
                    brightnessDragSpanPx = SideEdgeTokens.BrightnessDragSpan.toPx(),
                    brightnessAutoSnapOvershootPx = SideEdgeTokens.BrightnessAutoSnapOvershoot.toPx(),
                    brightnessAutoReleaseOvershootPx = SideEdgeTokens.BrightnessAutoReleaseOvershoot.toPx(),
                    trackHeightPx = sharedTrackHeight.toPx(),
                    maxPerPagePx = SideEdgeTokens.ChapterRailMaxPerPageDrag.toPx(),
                    commitLockThresholdPx = SideEdgeTokens.PeekCommitLockThreshold.toPx(),
                    commitUnlockThresholdPx = SideEdgeTokens.PeekCommitUnlockThreshold.toPx(),
                    touchSlopPx = viewConfiguration.touchSlop
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(gestureMetrics, haptics, controller) {
                    awaitEachGesture {
                        trackSideEdgeGesture(
                            metrics = gestureMetrics,
                            controller = controller,
                            haptics = haptics
                        )
                    }
                }
        ) {
            content()
        }

        SideEdgeVisualOverlays(
            controller = controller,
            configuredBrightnessSide = configuredBrightnessSide,
            configuredChapterRailSide = configuredChapterRailSide,
            canInteractiveChapterRail = canInteractiveChapterRail,
            chapterEdgeRailMode = settings.chapterEdgeRailMode,
            idleVisible = idleVisible,
            suppressIdleChapterRail = suppressIdleChapterRail,
            leftInset = leftInset,
            rightInset = rightInset,
            trackHeight = sharedTrackHeight,
            trackHeightPx = gestureMetrics.trackHeightPx,
            currentChapterFraction = currentChapterFraction,
            bookmarkFractions = chapterBookmarkFractions,
            indicatorColor = indicatorColor
        )
    }
}

// endregion

// region 3. 侧边纵向手势会话状态机

private interface EdgeDragSession {
    fun start()
    fun update(totalDx: Float, stepDx: Float, stepDy: Float)
    fun finish(cancelled: Boolean)
}

private suspend fun AwaitPointerEventScope.trackSideEdgeGesture(
    metrics: EdgeGestureMetrics,
    controller: SideEdgeRailController,
    haptics: AperireHaptics
) {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val downPos = down.position
    val session = createCandidateSession(downPos, size.width, size.height, metrics, controller, haptics) ?: return
    val lockedPos = awaitVerticalEdgeLock(down.id, downPos, metrics.touchSlopPx) ?: return

    session.start()
    driveEdgeDragSession(down.id, downPos, lockedPos, session)
}

private suspend fun AwaitPointerEventScope.awaitVerticalEdgeLock(
    pointerId: PointerId,
    downPos: Offset,
    touchSlopPx: Float
): Offset? {
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == pointerId } ?: return null
        if (event.changes.count { it.pressed } > 1 || !change.pressed || change.isConsumed) {
            return null
        }
        val dx = change.position.x - downPos.x
        val dy = change.position.y - downPos.y
        when (ReaderEdgeRailMath.classifyEdgeDrag(dx, dy, touchSlopPx)) {
            EdgeDragDecision.Pending -> Unit
            EdgeDragDecision.PassThrough -> return null
            EdgeDragDecision.VerticalDrag -> {
                change.consume()
                return change.position
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.driveEdgeDragSession(
    pointerId: PointerId,
    downPos: Offset,
    initialPos: Offset,
    session: EdgeDragSession
) {
    var prevPos = initialPos
    var completed = false
    try {
        while (true) {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == pointerId }
            val multiTouchOrLost = event.changes.count { it.pressed } > 1 || change == null
            if (multiTouchOrLost) {
                event.changes.forEach { it.consume() }
                session.finish(cancelled = true)
                completed = true
                return
            }
            if (!change.pressed) {
                change.consume()
                session.finish(cancelled = false)
                completed = true
                return
            }
            change.consume()
            val pos = change.position
            session.update(
                totalDx = pos.x - downPos.x,
                stepDx = pos.x - prevPos.x,
                stepDy = pos.y - prevPos.y
            )
            prevPos = pos
        }
    } finally {
        if (!completed) {
            session.finish(cancelled = true)
        }
    }
}

private fun createCandidateSession(
    downPos: Offset,
    width: Int,
    height: Int,
    metrics: EdgeGestureMetrics,
    controller: SideEdgeRailController,
    haptics: AperireHaptics
): EdgeDragSession? {
    if (downPos.y < metrics.topGuardPx || downPos.y > height - metrics.bottomGuardPx) return null
    val touchSide = when {
        downPos.x <= metrics.edgeTouchWidthPx -> SideEdgeSlot.Left
        downPos.x >= width - metrics.edgeTouchWidthPx -> SideEdgeSlot.Right
        else -> return null
    }
    return when (touchSide) {
        controller.activeBrightnessSide -> BrightnessDragSession(touchSide, metrics, controller, haptics)
        controller.activeChapterRailSide -> ChapterPeekDragSession(touchSide, metrics, controller, haptics)
        else -> null
    }
}

private class BrightnessDragSession(
    private val side: SideEdgeSlot,
    private val metrics: EdgeGestureMetrics,
    private val controller: SideEdgeRailController,
    private val haptics: AperireHaptics
) : EdgeDragSession {
    private var latestBrightness = ReadingSettings.DEFAULT_CUSTOM_BRIGHTNESS
    private var isAutoBrightness = false
    private var bottomOvershootPx = 0f
    private var hitMin = false
    private var hitMax = false

    override fun start() {
        latestBrightness = controller.resolveStartBrightness().coerceIn(
            ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
            ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        )
        isAutoBrightness = false
        bottomOvershootPx = 0f
        hitMin = latestBrightness <= ReadingSettings.MIN_CUSTOM_BRIGHTNESS
        hitMax = latestBrightness >= ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        controller.hudBrightness = latestBrightness
        controller.isBrightnessAuto = false
        controller.brightnessSide = side
        controller.isBrightnessDragging = true
        controller.onActiveDragSideChange(side)
        haptics.subtleTick()
    }

    override fun update(totalDx: Float, stepDx: Float, stepDy: Float) {
        if (isAutoBrightness) {
            if (stepDy > 0f) {
                bottomOvershootPx = (bottomOvershootPx + stepDy)
                    .coerceAtMost(metrics.brightnessAutoSnapOvershootPx * 2f)
            } else if (stepDy < 0f) {
                bottomOvershootPx = (bottomOvershootPx + stepDy).coerceAtLeast(0f)
                if (bottomOvershootPx <= metrics.brightnessAutoReleaseOvershootPx) {
                    isAutoBrightness = false
                    bottomOvershootPx = 0f
                    hitMin = true
                    controller.isBrightnessAuto = false
                    haptics.subtleTick()
                    controller.onPreviewBrightness(false, latestBrightness)
                }
            }
            return
        }

        val next = ReaderEdgeRailMath.computeDraggedBrightness(
            startBrightness = latestBrightness,
            deltaY = stepDy,
            trackHeightPx = metrics.brightnessDragSpanPx
        )
        val span = (ReadingSettings.MAX_CUSTOM_BRIGHTNESS - ReadingSettings.MIN_CUSTOM_BRIGHTNESS)
            .coerceAtLeast(0.001f)
        val distanceToMinPx = ((latestBrightness - ReadingSettings.MIN_CUSTOM_BRIGHTNESS) / span) *
            metrics.brightnessDragSpanPx
        val isAtMin = next <= ReadingSettings.MIN_CUSTOM_BRIGHTNESS
        val isAtMax = next >= ReadingSettings.MAX_CUSTOM_BRIGHTNESS
        val excessDownPx = if (stepDy > 0f && isAtMin) {
            (stepDy - distanceToMinPx).coerceAtLeast(0f)
        } else {
            0f
        }

        val crossedMin = isAtMin && !hitMin
        val crossedMax = isAtMax && !hitMax
        if (crossedMin || crossedMax) {
            haptics.subtleTick()
        }
        hitMin = isAtMin
        hitMax = isAtMax
        latestBrightness = next
        controller.hudBrightness = next

        if (isAtMin && stepDy > 0f) {
            bottomOvershootPx += excessDownPx
            if (bottomOvershootPx >= metrics.brightnessAutoSnapOvershootPx) {
                isAutoBrightness = true
                controller.isBrightnessAuto = true
                haptics.threshold()
                controller.onPreviewBrightness(true, latestBrightness)
                return
            }
        } else if (!isAtMin) {
            bottomOvershootPx = 0f
        }

        controller.onPreviewBrightness(false, next)
    }

    override fun finish(cancelled: Boolean) {
        controller.isBrightnessDragging = false
        controller.onActiveDragSideChange(null)
        controller.onCommitBrightness(isAutoBrightness, latestBrightness)
    }
}

private class ChapterPeekDragSession(
    private val side: SideEdgeSlot,
    private val metrics: EdgeGestureMetrics,
    private val controller: SideEdgeRailController,
    private val haptics: AperireHaptics
) : EdgeDragSession {
    private var originPage = 1
    private var originProgress = 0f
    private var originFraction = 0f
    private var peekTotalPages = 1
    private var peekScrollMode = false
    private var lastPeekPage = 1
    private var currentPeekProgress = 0f
    private var lastScrollBucket = 0
    private var isCommitLocked = false
    private var hasMoved = false
    private var effectiveScrubDy = 0f

    override fun start() {
        peekTotalPages = controller.totalPages.coerceAtLeast(1)
        peekScrollMode = controller.isScrollMode
        originPage = controller.currentPage.coerceIn(1, peekTotalPages)
        originProgress = controller.currentChapterProgress.coerceIn(0f, 1f)
        originFraction = ReaderEdgeRailMath.computeChapterFraction(
            currentPage = originPage,
            totalPages = peekTotalPages,
            chapterProgress = originProgress,
            isScrollMode = peekScrollMode
        )
        lastPeekPage = originPage
        currentPeekProgress = originFraction
        lastScrollBucket = (originFraction * SideEdgeTokens.SCROLL_HAPTIC_BUCKETS).roundToInt()
        controller.peekState = ChapterPeekUiState(
            active = true,
            side = side,
            originPage = originPage,
            originProgress = originProgress,
            originFraction = originFraction,
            targetPage = originPage,
            targetProgress = originFraction,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode
        )
        controller.onActiveDragSideChange(side)
        haptics.subtleTick()
    }

    override fun update(totalDx: Float, stepDx: Float, stepDy: Float) {
        effectiveScrubDy = ReaderEdgeRailMath.accumulateEffectiveScrubDeltaY(
            currentEffectiveDeltaY = effectiveScrubDy,
            stepDx = stepDx,
            stepDy = stepDy,
            startFraction = originFraction,
            trackHeightPx = metrics.trackHeightPx,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode,
            maxPerPagePx = metrics.maxPerPagePx
        )

        val target = ReaderEdgeRailMath.computeChapterPeekTarget(
            startFraction = originFraction,
            deltaY = effectiveScrubDy,
            trackHeightPx = metrics.trackHeightPx,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode,
            maxPerPagePx = metrics.maxPerPagePx,
            currentPage = lastPeekPage
        )
        val nextMoved = ReaderEdgeRailMath.hasMovedFromOrigin(
            originPage = originPage,
            targetPage = target.page,
            originProgress = originFraction,
            targetProgress = target.progress,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode
        )
        val inwardPullPx = when (side) {
            SideEdgeSlot.Right -> (-totalDx).coerceAtLeast(0f)
            SideEdgeSlot.Left -> totalDx.coerceAtLeast(0f)
        }
        val nextLocked = ReaderEdgeRailMath.resolveInwardCommitLock(
            inwardPullPx = inwardPullPx,
            wasLocked = isCommitLocked,
            lockThresholdPx = metrics.commitLockThresholdPx,
            unlockThresholdPx = metrics.commitUnlockThresholdPx,
            hasMovedFromOrigin = nextMoved
        )

        val pagedMode = !peekScrollMode && peekTotalPages > 1
        val targetChanged = if (pagedMode) {
            target.page != lastPeekPage
        } else {
            abs(target.progress - currentPeekProgress) >= SideEdgeTokens.SCROLL_PREVIEW_DELTA_THRESHOLD
        }
        if (targetChanged) {
            emitPeekStepHaptic(pagedMode, target.progress)
            lastPeekPage = target.page
            currentPeekProgress = target.progress
            controller.onPreviewChapterPeek(target.progress, target.page)
        }

        if (nextLocked != isCommitLocked) {
            if (nextLocked) haptics.click() else haptics.subtleTick()
            isCommitLocked = nextLocked
        }
        hasMoved = nextMoved

        val pullFraction = if (nextMoved) {
            (inwardPullPx / metrics.commitLockThresholdPx).coerceIn(0f, 1f)
        } else {
            0f
        }
        controller.peekState = ChapterPeekUiState(
            active = true,
            side = side,
            originPage = originPage,
            originProgress = originProgress,
            originFraction = originFraction,
            targetPage = target.page,
            targetProgress = target.progress,
            totalPages = peekTotalPages,
            isScrollMode = peekScrollMode,
            isCommitLocked = isCommitLocked,
            hasMovedFromOrigin = hasMoved,
            inwardPullFraction = pullFraction
        )
    }

    override fun finish(cancelled: Boolean) {
        if (!cancelled && isCommitLocked && hasMoved) {
            controller.onCommitChapterPeek(currentPeekProgress, lastPeekPage)
        } else {
            controller.onCancelChapterPeek(originProgress, originPage)
        }
        controller.peekState = controller.peekState.copy(active = false)
        controller.onActiveDragSideChange(null)
    }

    private fun emitPeekStepHaptic(pagedMode: Boolean, progress: Float) {
        if (pagedMode) {
            haptics.subtleTick()
            return
        }
        val bucket = (progress * SideEdgeTokens.SCROLL_HAPTIC_BUCKETS).roundToInt()
        if (bucket != lastScrollBucket) {
            lastScrollBucket = bucket
            haptics.subtleTick()
        }
    }
}

// endregion

// region 4. 侧边视觉渲染组件

@Composable
private fun BoxScope.SideEdgeVisualOverlays(
    controller: SideEdgeRailController,
    configuredBrightnessSide: SideEdgeSlot?,
    configuredChapterRailSide: SideEdgeSlot?,
    canInteractiveChapterRail: Boolean,
    chapterEdgeRailMode: ChapterEdgeRailMode,
    idleVisible: Boolean,
    suppressIdleChapterRail: Boolean,
    leftInset: Dp,
    rightInset: Dp,
    trackHeight: Dp,
    trackHeightPx: Float,
    currentChapterFraction: Float,
    bookmarkFractions: List<Float>,
    indicatorColor: Color
) {
    BrightnessEdgeOverlay(
        controller = controller,
        configuredBrightnessSide = configuredBrightnessSide,
        leftInset = leftInset,
        rightInset = rightInset,
        trackHeight = trackHeight,
        trackHeightPx = trackHeightPx,
        indicatorColor = indicatorColor
    )
    ChapterEdgeOverlay(
        controller = controller,
        configuredChapterRailSide = configuredChapterRailSide,
        canInteractiveChapterRail = canInteractiveChapterRail,
        chapterEdgeRailMode = chapterEdgeRailMode,
        idleVisible = idleVisible,
        suppressIdleChapterRail = suppressIdleChapterRail,
        leftInset = leftInset,
        rightInset = rightInset,
        trackHeight = trackHeight,
        trackHeightPx = trackHeightPx,
        currentChapterFraction = currentChapterFraction,
        bookmarkFractions = bookmarkFractions,
        indicatorColor = indicatorColor
    )
}

@Composable
private fun BoxScope.BrightnessEdgeOverlay(
    controller: SideEdgeRailController,
    configuredBrightnessSide: SideEdgeSlot?,
    leftInset: Dp,
    rightInset: Dp,
    trackHeight: Dp,
    trackHeightPx: Float,
    indicatorColor: Color
) {
    var isBrightnessOverlayVisible by remember { mutableStateOf(false) }
    val isBrightnessDragging = controller.isBrightnessDragging
    ReportSnapshotObstruction(active = isBrightnessDragging || isBrightnessOverlayVisible)
    LaunchedEffect(isBrightnessDragging) {
        if (isBrightnessDragging) {
            isBrightnessOverlayVisible = true
        } else if (isBrightnessOverlayVisible) {
            delay(SideEdgeTokens.BRIGHTNESS_OVERLAY_LINGER_MS)
            isBrightnessOverlayVisible = false
        }
    }

    SideEffect {
        if (configuredBrightnessSide != null && !isBrightnessOverlayVisible) {
            controller.brightnessSide = configuredBrightnessSide
        }
    }

    val trackAlphaState = animateFloatAsState(
        targetValue = if (isBrightnessOverlayVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "brightness_edge_track_alpha"
    )
    val shouldComposeTrack by remember { derivedStateOf { trackAlphaState.value > 0.005f } }

    val isOnRight = controller.brightnessSide == SideEdgeSlot.Right
    val edgeAlignment = BiasAlignment(
        horizontalBias = if (isOnRight) 1f else -1f,
        verticalBias = SideEdgeTokens.TRACK_VERTICAL_BIAS
    )
    val brightnessDesc = stringResource(R.string.reader_edge_brightness_desc)

    if (shouldComposeTrack) {
        ReportSnapshotObstruction()
        SideEdgeTrack(
            fractionProvider = { normalizeBrightnessFraction(controller.hudBrightness) },
            trackHeight = trackHeight,
            active = true,
            fillDirection = SideEdgeTrackFillDirection.BottomToTop,
            indicatorColor = indicatorColor,
            contentDescriptionText = brightnessDesc,
            isEmphasizedProvider = { controller.isBrightnessAuto },
            modifier = Modifier
                .align(edgeAlignment)
                .displayCutoutPadding()
                .padding(
                    start = if (isOnRight) 0.dp else leftInset,
                    end = if (isOnRight) rightInset else 0.dp
                )
                .graphicsLayer { alpha = trackAlphaState.value }
        )
    }

    SideEdgeAnchoredCapsule(
        visible = isBrightnessOverlayVisible,
        isOnRight = isOnRight,
        edgeAlignment = edgeAlignment,
        leftInset = leftInset,
        rightInset = rightInset,
        trackHeightPx = trackHeightPx,
        fillDirection = SideEdgeTrackFillDirection.BottomToTop,
        fractionProvider = { normalizeBrightnessFraction(controller.hudBrightness) }
    ) {
        BrightnessEdgeCapsule(
            brightnessProvider = { controller.hudBrightness },
            isAutoProvider = { controller.isBrightnessAuto },
        )
    }
}

@Composable
private fun BoxScope.ChapterEdgeOverlay(
    controller: SideEdgeRailController,
    configuredChapterRailSide: SideEdgeSlot?,
    canInteractiveChapterRail: Boolean,
    chapterEdgeRailMode: ChapterEdgeRailMode,
    idleVisible: Boolean,
    suppressIdleChapterRail: Boolean,
    leftInset: Dp,
    rightInset: Dp,
    trackHeight: Dp,
    trackHeightPx: Float,
    currentChapterFraction: Float,
    bookmarkFractions: List<Float>,
    indicatorColor: Color
) {
    val isPeeking by remember(controller) { derivedStateOf { controller.peekState.active } }
    ReportSnapshotObstruction(active = isPeeking)
    SideEffect {
        if (configuredChapterRailSide != null && !isPeeking) {
            controller.lastChapterRailSide = configuredChapterRailSide
        }
    }

    val idleRailEnabled = chapterEdgeRailMode == ChapterEdgeRailMode.Always && idleVisible && !suppressIdleChapterRail
    val showChapterRailVisual = configuredChapterRailSide != null &&
        canInteractiveChapterRail &&
        (isPeeking || idleRailEnabled)
    val chapterRailAlphaState = animateFloatAsState(
        targetValue = if (showChapterRailVisual) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "chapter_edge_rail_alpha"
    )
    val shouldComposeRail by remember { derivedStateOf { chapterRailAlphaState.value > 0.005f } }

    val chapterRailSide = if (isPeeking) controller.peekState.side else controller.lastChapterRailSide
    val isChapterOnRight = chapterRailSide == SideEdgeSlot.Right
    val edgeAlignment = BiasAlignment(
        horizontalBias = if (isChapterOnRight) 1f else -1f,
        verticalBias = SideEdgeTokens.TRACK_VERTICAL_BIAS
    )
    val chapterRailDesc = stringResource(R.string.reader_edge_chapter_rail_desc)

    if (shouldComposeRail) {
        SideEdgeTrack(
            fractionProvider = {
                val peek = controller.peekState
                if (peek.active) peek.targetProgress else currentChapterFraction
            },
            trackHeight = trackHeight,
            active = isPeeking,
            fillDirection = SideEdgeTrackFillDirection.TopToBottom,
            indicatorColor = indicatorColor,
            contentDescriptionText = chapterRailDesc,
            originFractionProvider = {
                val peek = controller.peekState
                if (peek.active) peek.originFraction else null
            },
            isEmphasizedProvider = { controller.peekState.isCommitLocked },
            markerFractions = bookmarkFractions,
            modifier = Modifier
                .align(edgeAlignment)
                .displayCutoutPadding()
                .padding(
                    start = if (isChapterOnRight) 0.dp else leftInset,
                    end = if (isChapterOnRight) rightInset else 0.dp
                )
                .graphicsLayer { alpha = chapterRailAlphaState.value }
        )
    }

    SideEdgeAnchoredCapsule(
        visible = isPeeking,
        isOnRight = isChapterOnRight,
        edgeAlignment = edgeAlignment,
        leftInset = leftInset,
        rightInset = rightInset,
        trackHeightPx = trackHeightPx,
        fillDirection = SideEdgeTrackFillDirection.TopToBottom,
        fractionProvider = { controller.peekState.targetProgress }
    ) {
        ChapterPeekCapsule(state = controller.peekState)
    }
}

@Composable
private fun BoxScope.SideEdgeAnchoredCapsule(
    visible: Boolean,
    isOnRight: Boolean,
    edgeAlignment: Alignment,
    leftInset: Dp,
    rightInset: Dp,
    trackHeightPx: Float,
    fillDirection: SideEdgeTrackFillDirection,
    fractionProvider: () -> Float,
    content: @Composable () -> Unit
) {
    val capsuleTransformOrigin = TransformOrigin(if (isOnRight) 1f else 0f, 0.5f)
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            initialScale = SideEdgeTokens.OVERLAY_ENTER_SCALE,
            transformOrigin = capsuleTransformOrigin
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            targetScale = SideEdgeTokens.OVERLAY_EXIT_SCALE,
            transformOrigin = capsuleTransformOrigin
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = Modifier
            .align(edgeAlignment)
            .displayCutoutPadding()
            .padding(
                start = if (isOnRight) 0.dp else leftInset + SideEdgeTokens.OverlayInwardGap,
                end = if (isOnRight) rightInset + SideEdgeTokens.OverlayInwardGap else 0.dp
            )
            .graphicsLayer {
                val visualFraction = when (fillDirection) {
                    SideEdgeTrackFillDirection.TopToBottom -> fractionProvider().coerceIn(0f, 1f)
                    SideEdgeTrackFillDirection.BottomToTop -> 1f - fractionProvider().coerceIn(0f, 1f)
                }
                val halfTrackPx = trackHeightPx / 2f
                val halfCapsulePx = SideEdgeTokens.FloatingCapsuleEstimatedHalfHeight.toPx()
                val clampedLimit = (halfTrackPx - halfCapsulePx).coerceAtLeast(0f)
                translationY = ((visualFraction - 0.5f) * trackHeightPx)
                    .coerceIn(-clampedLimit, clampedLimit)
            }
    ) {
        ReportSnapshotObstruction()
        content()
    }
}

@Composable
private fun BrightnessEdgeCapsule(
    brightnessProvider: () -> Float,
    isAutoProvider: () -> Boolean,
) {
    val isAuto by remember(isAutoProvider) { derivedStateOf { isAutoProvider() } }
    val autoScaleState = animateFloatAsState(
        targetValue = if (isAuto) SideEdgeTokens.BRIGHTNESS_AUTO_SCALE else 1f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "brightness_auto_pill_scale"
    )
    val percent by remember(brightnessProvider) {
        derivedStateOf {
            (brightnessProvider().coerceIn(
                ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            ) * 100f).roundToInt().coerceIn(1, 100)
        }
    }
    val iconTier by remember(brightnessProvider) {
        derivedStateOf {
            val clamped = brightnessProvider().coerceIn(
                ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                ReadingSettings.MAX_CUSTOM_BRIGHTNESS
            )
            when {
                clamped < 0.34f -> 0
                clamped < 0.68f -> 1
                else -> 2
            }
        }
    }
    val brightnessIcon = if (isAuto) {
        AperireIcons.BrightnessAuto
    } else {
        when (iconTier) {
            0 -> AperireIcons.BrightnessLow
            1 -> AperireIcons.Brightness6
            else -> AperireIcons.BrightnessHigh
        }
    }
    val labelText = if (isAuto) {
        stringResource(R.string.reader_brightness_auto)
    } else {
        stringResource(R.string.reader_brightness_percent, percent)
    }
    val contentColor = if (isAuto) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    SideEdgeFloatingCapsule(
        emphasized = isAuto,
        modifier = Modifier.graphicsLayer {
            val scale = autoScaleState.value
            scaleX = scale
            scaleY = scale
        }
    ) {
        Icon(
            imageVector = brightnessIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = labelText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = SideEdgeTokens.TABULAR_NUMBERS_FEATURE
            ),
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}

@Composable
private fun ChapterPeekCapsule(
    state: ChapterPeekUiState
) {
    val lockedScaleState = animateFloatAsState(
        targetValue = if (state.isCommitLocked) SideEdgeTokens.PEEK_LOCKED_SCALE else 1f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "peek_pill_scale"
    )
    val isAtCurrentOrigin = !state.hasMovedFromOrigin
    val directionRelativeToOrigin = when {
        isAtCurrentOrigin -> 0
        !state.isScrollMode && state.totalPages > 1 -> state.targetPage.compareTo(state.originPage)
        else -> state.targetProgress.compareTo(state.originFraction)
    }
    val contentColor = if (isAtCurrentOrigin) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val primaryText = if (!state.isScrollMode && state.totalPages > 1) {
        stringResource(R.string.reader_edge_peek_page_counter, state.targetPage, state.totalPages)
    } else {
        stringResource(R.string.reader_edge_peek_percent, (state.targetProgress * 100f).roundToInt().coerceIn(0, 100))
    }
    val isOnRight = state.side == SideEdgeSlot.Right

    SideEdgeFloatingCapsule(
        emphasized = isAtCurrentOrigin,
        horizontalSpacing = 0.dp,
        modifier = Modifier.graphicsLayer {
            val shiftPx = SideEdgeTokens.PeekPullFollowMaxShift.toPx() * state.inwardPullFraction
            translationX = if (isOnRight) -shiftPx else shiftPx
            val scale = lockedScaleState.value
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(if (isOnRight) 1f else 0f, 0.5f)
        }
    ) {
        PeekDirectionArrow(
            visible = directionRelativeToOrigin < 0,
            isLeft = true,
            isCommitLocked = state.isCommitLocked,
            inwardPullFraction = state.inwardPullFraction,
        )

        Text(
            text = primaryText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = SideEdgeTokens.TABULAR_NUMBERS_FEATURE
            ),
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )

        PeekDirectionArrow(
            visible = directionRelativeToOrigin > 0,
            isLeft = false,
            isCommitLocked = state.isCommitLocked,
            inwardPullFraction = state.inwardPullFraction,
        )
    }
}

@Composable
private fun PeekDirectionArrow(
    visible: Boolean,
    isLeft: Boolean,
    isCommitLocked: Boolean,
    inwardPullFraction: Float,
) {
    val edgeAlign = if (isLeft) Alignment.End else Alignment.Start
    AnimatedVisibility(
        visible = visible,
        enter = expandHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            expandFrom = edgeAlign,
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = shrinkHorizontally(
            animationSpec = MotionTokens.smoothPlacement(),
            shrinkTowards = edgeAlign,
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement())
    ) {
        val arrowTint = if (isCommitLocked) {
            MaterialTheme.colorScheme.primary
        } else {
            lerp(
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                MaterialTheme.colorScheme.primary,
                inwardPullFraction.coerceIn(0f, 1f),
            )
        }
        Icon(
            imageVector = if (isLeft) {
                AperireIcons.KeyboardArrowLeft
            } else {
                AperireIcons.KeyboardArrowRight
            },
            contentDescription = null,
            tint = arrowTint,
            modifier = Modifier
                .padding(
                    start = if (isLeft) 0.dp else 5.dp,
                    end = if (isLeft) 5.dp else 0.dp,
                )
                .size(14.dp)
                .graphicsLayer {
                    val shift = SideEdgeTokens.PeekArrowPullShift.toPx() * inwardPullFraction
                    translationX = if (isLeft) -shift else shift
                }
        )
    }
}

private fun normalizeBrightnessFraction(brightness: Float): Float {
    val span = (ReadingSettings.MAX_CUSTOM_BRIGHTNESS - ReadingSettings.MIN_CUSTOM_BRIGHTNESS)
        .coerceAtLeast(0.001f)
    return ((brightness - ReadingSettings.MIN_CUSTOM_BRIGHTNESS) / span).coerceIn(0f, 1f)
}
// endregion
