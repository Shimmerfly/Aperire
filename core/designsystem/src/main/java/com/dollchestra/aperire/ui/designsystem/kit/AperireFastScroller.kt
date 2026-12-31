package com.dollchestra.aperire.ui.designsystem.kit

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// region 1. 入口与契约

internal const val FAST_SCROLLER_THUMB_TEST_TAG = "aperire_fast_scroller_thumb"
internal const val FAST_SCROLLER_RAIL_TEST_TAG = "aperire_fast_scroller_rail"
internal const val FAST_SCROLLER_BUBBLE_TEST_TAG = "aperire_fast_scroller_bubble"
internal const val FAST_SCROLLER_TRACK_TEST_TAG = "aperire_fast_scroller_segmented_track"

private val IdleThumbWidth = 6.dp
private val IdleThumbHeight = 32.dp
private val ActiveThumbWidth = 28.dp
private val ActiveThumbHeight = 48.dp
private val IdleThumbEndMargin = 4.dp
private val ActiveThumbEndMargin = 8.dp
private val ThumbBorderWidth = 1.dp
private val BubbleSurfaceBorderWidth = 0.5.dp
private val ThumbCornerRadius = 15.dp
private val TrackWidth = 2.dp
private val SegmentTrackGap = 5.dp
private val SegmentTrackMinHeight = 8.dp
private val ThumbHitWidth = 48.dp
private val TrackHitWidth = 36.dp
private val ThumbHitVerticalSlop = 14.dp
private val TrackHitVerticalEndSlop = 8.dp
private val TrackDragSlop = 8.dp
private val GestureExclusionMaxHeight = 192.dp
private val GestureExclusionQuantizeStep = 48.dp
private val TrackVerticalInset = 8.dp
private val HideSlideDistance = 16.dp
private val BubbleToThumbSpacing = 10.dp
private val BubbleMinWidth = 44.dp
private val DefaultBubbleMaxWidth = 180.dp
private val BubbleHorizontalPadding = 14.dp
private val BubbleVerticalPadding = 10.dp
private val BubbleSubtitleSpacing = 2.dp
private val BubbleEnterOffset = 8.dp
private val GripBarWidth = 11.dp
private val GripBarThickness = 1.8.dp
private val GripBarSpacing = 3.2.dp
private val EmptySegmentStartIndices = IntArray(0)
private val BubbleShape = RoundedCornerShape(18.dp)

private const val IDLE_THUMB_ALPHA = 0.30f
private const val IDLE_TRACK_ALPHA = 0.16f
private const val ACTIVE_TRACK_ALPHA = 0.20f
private const val DRAG_CONTINUOUS_TRACK_ALPHA = 0.13f
private const val BUBBLE_SUBTITLE_ALPHA = 0.78f
private const val BUBBLE_SURFACE_BORDER_ALPHA = 0.35f
private const val BUBBLE_LIGHT_SHADOW_ALPHA = 0.80f
private const val BUBBLE_DARK_SHADOW_ALPHA = 0.72f
private const val MAX_TRACK_SEGMENTS = 24
private const val AUTO_HIDE_DELAY_MS = 1600L
private const val TRACK_HOLD_ACTIVATE_MS = 100L
private const val HORIZONTAL_YIELD_RATIO = 1.2f
private const val SMOOTH_JUMP_MAX_VIEWPORTS = 1.6f
private const val SMOOTH_JUMP_PRE_POSITION_VIEWPORTS = 0.85f
private const val BUCKET_HAPTIC_THROTTLE_MS = 40L
private const val MIN_SCREENS_TO_ENABLE = 1.8f
private const val MIN_ROWS_TO_ENABLE = 4
private const val BOUNDARY_EPSILON = 0.001f
private const val VISIBILITY_EPSILON = 0.01f
private const val ICON_REVEAL_THRESHOLD = 0.25f
private const val BUBBLE_MIN_SCALE = 0.72f
private const val SECTION_HEADER_DEFAULT_HEIGHT_RATIO = 0.28f
private const val EXPANDED_GROUP_DEFAULT_HEIGHT_RATIO = 1.45f
private const val END_SNAP_CLAMP_OFFSET_PX = Int.MAX_VALUE / 4

enum class AperireFastScrollItemKind {
    Standard,
    SectionHeader,
    ExpandedGroup,
}

enum class AperireFastScrollHapticStyle {
    Subtle,
    Tick,
}

enum class AperireFastScrollBubbleTone {
    Accent,
    Surface,
}

@Stable
interface AperireFastScrollState {
    val isScrollInProgress: Boolean
    val canShow: Boolean
    val scrollFraction: Float

    fun beginDragSession(startFraction: Float) {}
    fun endDragSession() {}
    fun resolveAnchorDataIndex(fraction: Float): Int
    fun resolveFractionForDataIndex(dataIndex: Int): Float = 0f
    suspend fun scrollToFraction(fraction: Float)
    suspend fun smoothScrollToFraction(fraction: Float) = scrollToFraction(fraction)
}

@Composable
fun rememberLazyListFastScrollState(
    listState: LazyListState,
    itemCount: Int,
    itemKindForIndex: (dataIndex: Int) -> AperireFastScrollItemKind = { AperireFastScrollItemKind.Standard },
    headerItemCount: Int = 0,
    topAnchorHeightPx: Float = 0f,
): AperireFastScrollState {
    val rowMap = remember(itemCount, itemKindForIndex) {
        buildFastScrollRowMap(
            itemCount = itemCount,
            columns = 1,
            itemKindForIndex = itemKindForIndex,
        )
    }
    return remember(listState, rowMap, headerItemCount, topAnchorHeightPx) {
        LazyListFastScrollState(
            listState = listState,
            rowMap = rowMap,
            headerItemCount = headerItemCount,
            explicitTopAnchorHeightPx = topAnchorHeightPx.coerceAtLeast(0f),
        )
    }
}

@Composable
fun rememberLazyGridFastScrollState(
    gridState: LazyGridState,
    itemCount: Int,
    columns: Int,
    isFullSpanItem: (dataIndex: Int) -> Boolean = { false },
    headerItemCount: Int = 0,
    topAnchorHeightPx: Float = 0f,
): AperireFastScrollState {
    val safeColumns = columns.coerceAtLeast(1)
    val rowMap = remember(itemCount, safeColumns, isFullSpanItem) {
        buildFastScrollRowMap(
            itemCount = itemCount,
            columns = safeColumns,
            itemKindForIndex = { index ->
                if (isFullSpanItem(index)) AperireFastScrollItemKind.SectionHeader else AperireFastScrollItemKind.Standard
            },
        )
    }
    return remember(gridState, rowMap, headerItemCount, topAnchorHeightPx) {
        LazyGridFastScrollState(
            gridState = gridState,
            rowMap = rowMap,
            headerItemCount = headerItemCount,
            explicitTopAnchorHeightPx = topAnchorHeightPx.coerceAtLeast(0f),
        )
    }
}

@Stable
private class FastScrollerController {
    var isVisible by mutableStateOf(false)
    var isDragging by mutableStateOf(false)
    var isTapAnimating by mutableStateOf(false)
    var isTrackScrubSettling by mutableStateOf(false)
    var dragFraction by mutableFloatStateOf(0f)
    val visualFraction = Animatable(0f)
    var frozenHitAnchorY by mutableIntStateOf(0)
    var frozenExclusionY by mutableIntStateOf(0)
    var touchActivitySeq by mutableIntStateOf(0)
    var tapJumpSeq by mutableIntStateOf(0)
    var tapJumpFromFraction by mutableFloatStateOf(0f)
    var tapJumpFraction by mutableFloatStateOf(0f)
    var catchUpSeq by mutableIntStateOf(0)
    var catchUpAppliedSeq by mutableIntStateOf(0)
    var catchUpFromFraction by mutableFloatStateOf(0f)
    var catchUpTargetFraction by mutableFloatStateOf(0f)
    var containerSize by mutableStateOf(IntSize.Zero)
    var cachedBubbleLabel: String = ""
    var cachedBubbleSubtitle: String = ""
    private var lastBucketKey: Any? = null
    private var lastHapticTimeMs: Long = 0L

    fun markTouchActivity() {
        isVisible = true
        touchActivitySeq++
    }

    fun requestTapJump(fromFraction: Float, targetFraction: Float) {
        isVisible = true
        touchActivitySeq++
        tapJumpFromFraction = fromFraction.coerceIn(0f, 1f)
        tapJumpFraction = targetFraction.coerceIn(0f, 1f)
        tapJumpSeq++
    }

    fun beginDragAt(
        state: AperireFastScrollState,
        anchorFraction: Float,
        targetFraction: Float,
        smoothCatchUp: Boolean,
        trackTopPx: Float,
        trackBottomInsetPx: Float,
        activeThumbHeightPx: Float,
        halfHitPx: Float,
        maxExclusionHeightPx: Float,
    ) {
        val containerH = containerSize.height.toFloat()
        val trackBottom = (containerH - trackBottomInsetPx).coerceAtLeast(trackTopPx)
        val scrollableSpan = (trackBottom - trackTopPx - activeThumbHeightPx).coerceAtLeast(0f)
        val clampedTarget = targetFraction.coerceIn(0f, 1f)
        val clampedAnchor = anchorFraction.coerceIn(0f, 1f)
        val targetCenterY = trackTopPx + scrollableSpan * clampedTarget + activeThumbHeightPx * 0.5f
        val anchorY = (targetCenterY - halfHitPx).roundToInt().coerceAtLeast(0)
        val railH = (trackBottom - trackTopPx).coerceAtLeast(0f)
        val exclusionH = minOf(railH, maxExclusionHeightPx)
        val minExclusionY = trackTopPx.roundToInt().coerceAtLeast(0)
        val maxExclusionY = (trackBottom - exclusionH).roundToInt().coerceAtLeast(minExclusionY)
        val exclusionY = (targetCenterY - exclusionH * 0.5f).roundToInt().coerceIn(minExclusionY, maxExclusionY)
        state.beginDragSession(clampedAnchor)
        startDrag(
            startFraction = clampedTarget,
            fromFraction = clampedAnchor,
            smoothCatchUp = smoothCatchUp && abs(clampedTarget - clampedAnchor) > BOUNDARY_EPSILON,
            hitAnchorY = anchorY,
            exclusionY = exclusionY,
        )
    }

    fun startDrag(
        startFraction: Float,
        fromFraction: Float,
        smoothCatchUp: Boolean,
        hitAnchorY: Int,
        exclusionY: Int,
    ) {
        frozenHitAnchorY = hitAnchorY
        frozenExclusionY = exclusionY
        isDragging = true
        isTapAnimating = false
        isVisible = true
        touchActivitySeq++
        dragFraction = startFraction.coerceIn(0f, 1f)
        if (smoothCatchUp) {
            catchUpFromFraction = fromFraction.coerceIn(0f, 1f)
            catchUpTargetFraction = dragFraction
            catchUpSeq++
            isTrackScrubSettling = true
        } else {
            isTrackScrubSettling = false
        }
        lastBucketKey = null
        lastHapticTimeMs = SystemClock.uptimeMillis()
    }

    fun updateTrackDragFraction(fraction: Float) {
        isTrackScrubSettling = false
        dragFraction = fraction.coerceIn(0f, 1f)
    }

    fun endDrag(resumePendingScrubWithTap: Boolean = true): Boolean {
        if (!isDragging) return false
        val wasSettling = isTrackScrubSettling
        val resumeFrom = if (wasSettling && catchUpAppliedSeq == catchUpSeq) {
            visualFraction.value
        } else {
            catchUpFromFraction
        }
        val target = dragFraction
        isDragging = false
        isTrackScrubSettling = false
        lastBucketKey = null
        if (resumePendingScrubWithTap && wasSettling && abs(target - resumeFrom) > BOUNDARY_EPSILON) {
            requestTapJump(fromFraction = resumeFrom, targetFraction = target)
        }
        return true
    }

    fun activeAnchorFraction(stateFractionProvider: () -> Float): Float =
        if (isTrackScrubSettling) dragFraction else effectiveFraction(stateFractionProvider)

    fun effectiveFraction(stateFractionProvider: () -> Float): Float = when {
        isDragging && isTrackScrubSettling ->
            if (catchUpAppliedSeq == catchUpSeq) visualFraction.value else catchUpFromFraction
        isDragging -> dragFraction
        isTapAnimating -> visualFraction.value
        else -> stateFractionProvider()
    }.coerceIn(0f, 1f)

    fun computeThumbCenterYPx(
        trackTopPx: Float,
        trackBottomInsetPx: Float,
        referenceThumbHeightPx: Float,
        stateFractionProvider: () -> Float,
    ): Float {
        val trackBottom = (containerSize.height - trackBottomInsetPx).coerceAtLeast(trackTopPx)
        return computeFastScrollerThumbCenterYPx(
            trackTopPx = trackTopPx,
            trackBottomPx = trackBottom,
            thumbHeightPx = referenceThumbHeightPx,
            fraction = effectiveFraction(stateFractionProvider),
        )
    }

    fun isInteractive(canShow: Boolean, visibilityProgress: Float): Boolean =
        canShow && (isVisible || isDragging || visibilityProgress > VISIBILITY_EPSILON)

    fun shouldTriggerBucketHaptic(newKey: Any?): Boolean {
        if (!isDragging) {
            lastBucketKey = null
            return false
        }
        val changed = newKey != null && lastBucketKey != null && newKey != lastBucketKey
        if (newKey != null) {
            lastBucketKey = newKey
        }
        if (!changed) return false
        val now = SystemClock.uptimeMillis()
        if (now - lastHapticTimeMs < BUCKET_HAPTIC_THROTTLE_MS) return false
        lastHapticTimeMs = now
        return true
    }
}

@Stable
private class FastScrollerMotionStates(
    val visibility: State<Float>,
    val drag: State<Float>,
    val bubble: State<Float>,
)

@Composable
private fun rememberFastScrollerMotionStates(
    canShow: Boolean,
    isVisible: Boolean,
    isDragging: Boolean,
    hasActiveLabel: Boolean,
): FastScrollerMotionStates {
    val visibility = animateFloatAsState(
        targetValue = if (isVisible && canShow) 1f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "fast_scroller_visibility",
    )
    val drag = animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = if (isDragging) MotionTokens.BouncyInteractiveFloat else MotionTokens.SnappyNoBounceFloat,
        label = "fast_scroller_drag_morph",
    )
    val showBubble = isDragging && hasActiveLabel
    val bubble = animateFloatAsState(
        targetValue = if (showBubble) 1f else 0f,
        animationSpec = if (showBubble) MotionTokens.BouncyInteractiveFloat else MotionTokens.SnappyNoBounceFloat,
        label = "fast_scroller_bubble",
    )
    return remember(visibility, drag, bubble) {
        FastScrollerMotionStates(visibility = visibility, drag = drag, bubble = bubble)
    }
}

@Composable
fun AperireFastScrollerOverlay(
    state: AperireFastScrollState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackPadding: PaddingValues = PaddingValues(0.dp),
    labelForIndex: ((dataIndex: Int) -> String?)? = null,
    subtitleForIndex: ((dataIndex: Int) -> String?)? = null,
    segmentStartIndices: IntArray = EmptySegmentStartIndices,
    hapticBucketForIndex: ((dataIndex: Int) -> Any?)? = null,
    hapticStyle: AperireFastScrollHapticStyle = AperireFastScrollHapticStyle.Subtle,
    bubbleTone: AperireFastScrollBubbleTone = AperireFastScrollBubbleTone.Accent,
    bubbleMaxWidth: Dp = DefaultBubbleMaxWidth,
    onAnchorDataIndexChange: ((Int?) -> Unit)? = null,
    onTrackTap: (() -> Unit)? = null,
    onDraggingChange: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val controller = remember { FastScrollerController() }
    val currentState by rememberUpdatedState(state)
    val currentSubtitleForIndex by rememberUpdatedState(subtitleForIndex)
    val currentOnDraggingChange by rememberUpdatedState(onDraggingChange)
    val currentOnAnchorDataIndexChange by rememberUpdatedState(onAnchorDataIndexChange)
    val currentOnTrackTap by rememberUpdatedState(onTrackTap)
    val currentHaptics by rememberUpdatedState(haptics)
    val canShow = enabled && state.canShow

    FastScrollerLifecycleEffects(
        state = state,
        controller = controller,
        canShow = canShow,
        onDraggingChange = { currentOnDraggingChange(it) },
    )

    val activeDragDataIndexState = remember(state, controller, canShow) {
        derivedStateOf {
            if (!canShow || !controller.isDragging) return@derivedStateOf null
            val fraction = controller.activeAnchorFraction { state.scrollFraction }
            state.resolveAnchorDataIndex(fraction).takeIf { it >= 0 }
        }
    }

    LaunchedEffect(activeDragDataIndexState) {
        snapshotFlow { activeDragDataIndexState.value }
            .distinctUntilChanged()
            .collect { anchorIndex ->
                currentOnAnchorDataIndexChange?.invoke(anchorIndex)
            }
    }

    val rawLabelState = rememberActiveBubbleLabelState(
        activeDragDataIndexProvider = { activeDragDataIndexState.value },
        controller = controller,
        labelForIndex = labelForIndex,
        hapticBucketForIndex = hapticBucketForIndex,
        hapticStyle = hapticStyle,
    )
    // 仅以布尔态驱动动效，避免章节标题逐帧变动触发整棵覆盖层重组。
    val hasActiveLabel by remember(rawLabelState) {
        derivedStateOf { !rawLabelState.value.isNullOrBlank() }
    }
    val displayBubbleLabelState = remember(rawLabelState, controller) {
        derivedStateOf {
            val live = rawLabelState.value
            if (!live.isNullOrBlank()) {
                controller.cachedBubbleLabel = live
                live
            } else {
                controller.cachedBubbleLabel
            }
        }
    }
    val displayBubbleSubtitleState = remember(activeDragDataIndexState, rawLabelState, controller) {
        derivedStateOf {
            val liveLabel = rawLabelState.value
            val activeIndex = activeDragDataIndexState.value
            if (activeIndex != null && !liveLabel.isNullOrBlank()) {
                val sub = currentSubtitleForIndex?.invoke(activeIndex)?.takeIf { it.isNotBlank() }
                controller.cachedBubbleSubtitle = sub.orEmpty()
                sub
            } else {
                controller.cachedBubbleSubtitle.ifBlank { null }
            }
        }
    }
    val motion = rememberFastScrollerMotionStates(
        canShow = canShow,
        isVisible = controller.isVisible,
        isDragging = controller.isDragging,
        hasActiveLabel = hasActiveLabel,
    )
    val isOverlayMounted by remember(controller, canShow, motion) {
        derivedStateOf { controller.isInteractive(canShow, motion.visibility.value) }
    }
    val isBubbleMounted by remember(motion, displayBubbleLabelState) {
        derivedStateOf { motion.bubble.value > VISIBILITY_EPSILON && displayBubbleLabelState.value.isNotEmpty() }
    }

    val trackTopPx = with(density) { (trackPadding.calculateTopPadding() + TrackVerticalInset).toPx() }
    val trackBottomInsetPx = with(density) { (trackPadding.calculateBottomPadding() + TrackVerticalInset).toPx() }
    val idleThumbHeightPx = with(density) { IdleThumbHeight.toPx() }
    val activeThumbHeightPx = with(density) { ActiveThumbHeight.toPx() }
    val halfHitPx = with(density) { (ActiveThumbHeight * 0.5f + ThumbHitVerticalSlop).toPx() }
    val maxExclusionHeightPx = with(density) { GestureExclusionMaxHeight.toPx() }

    val currentTrackTopPx by rememberUpdatedState(trackTopPx)
    val currentTrackBottomInsetPx by rememberUpdatedState(trackBottomInsetPx)

    val thumbCenterYPxProvider: () -> Float = remember(controller, idleThumbHeightPx, activeThumbHeightPx) {
        {
            val visualThumbHeightPx = lerp(
                idleThumbHeightPx,
                activeThumbHeightPx,
                motion.drag.value.coerceIn(0f, 1f),
            )
            controller.computeThumbCenterYPx(
                trackTopPx = currentTrackTopPx,
                trackBottomInsetPx = currentTrackBottomInsetPx,
                referenceThumbHeightPx = visualThumbHeightPx,
                stateFractionProvider = { currentState.scrollFraction },
            )
        }
    }

    val beginDragAt: (anchorFraction: Float, targetFraction: Float, smoothCatchUp: Boolean) -> Unit =
        { anchorFraction, targetFraction, smoothCatchUp ->
            controller.beginDragAt(
                state = currentState,
                anchorFraction = anchorFraction,
                targetFraction = targetFraction,
                smoothCatchUp = smoothCatchUp,
                trackTopPx = currentTrackTopPx,
                trackBottomInsetPx = currentTrackBottomInsetPx,
                activeThumbHeightPx = activeThumbHeightPx,
                halfHitPx = halfHitPx,
                maxExclusionHeightPx = maxExclusionHeightPx,
            )
            currentOnDraggingChange(true)
            currentHaptics.click()
        }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (controller.containerSize != size) {
                    controller.containerSize = size
                }
            }
    ) {
        if (!isOverlayMounted) return@Box

        FastScrollerTrack(
            segmentStartIndices = segmentStartIndices,
            stateProvider = { currentState },
            visibilityProvider = { motion.visibility.value },
            dragProvider = { motion.drag.value },
            trackTopPxProvider = { currentTrackTopPx },
            trackBottomInsetPxProvider = { currentTrackBottomInsetPx },
            idleThumbHeightPx = idleThumbHeightPx,
            activeThumbHeightPx = activeThumbHeightPx,
        )

        FastScrollerGestureExclusionZone(
            isDragging = controller.isDragging,
            frozenExclusionY = controller.frozenExclusionY,
            containerHeightPx = controller.containerSize.height.toFloat(),
            trackTopPx = currentTrackTopPx,
            trackBottomInsetPx = currentTrackBottomInsetPx,
            thumbCenterYPxProvider = thumbCenterYPxProvider,
        )

        FastScrollerTrackHitRail(
            containerHeightPx = controller.containerSize.height.toFloat(),
            trackTopPx = currentTrackTopPx,
            trackBottomInsetPx = currentTrackBottomInsetPx,
            thumbHeightPx = activeThumbHeightPx,
            isSettlingProvider = { controller.isTrackScrubSettling },
            onTouchActivity = { controller.markTouchActivity() },
            onTrackTapJump = { targetFraction ->
                currentOnTrackTap?.invoke()
                val fromFraction = controller.effectiveFraction { currentState.scrollFraction }
                controller.requestTapJump(fromFraction = fromFraction, targetFraction = targetFraction)
                currentHaptics.tick()
            },
            onTrackPressActivate = { targetFraction, fromHoldTimeout ->
                val anchorFraction = controller.effectiveFraction { currentState.scrollFraction }
                beginDragAt(anchorFraction, targetFraction, fromHoldTimeout)
            },
            onDragFractionChange = { controller.updateTrackDragFraction(it) },
            onDragEnd = {
                currentState.endDragSession()
                if (controller.endDrag()) {
                    currentOnDraggingChange(false)
                }
            },
        )

        FastScrollerHitAnchor(
            isDragging = controller.isDragging,
            frozenHitAnchorY = controller.frozenHitAnchorY,
            containerHeightPxProvider = { controller.containerSize.height.toFloat() },
            trackTopPxProvider = { currentTrackTopPx },
            trackBottomInsetPxProvider = { currentTrackBottomInsetPx },
            currentFractionProvider = { controller.effectiveFraction { currentState.scrollFraction } },
            thumbHeightPx = activeThumbHeightPx,
            thumbCenterYPxProvider = thumbCenterYPxProvider,
            onDragStart = { startFraction ->
                beginDragAt(startFraction, startFraction, false)
            },
            onDragFractionChange = { controller.dragFraction = it },
            onDragEnd = {
                currentState.endDragSession()
                if (controller.endDrag(resumePendingScrubWithTap = false)) {
                    currentOnDraggingChange(false)
                }
            },
        )

        FastScrollerThumb(
            visibilityProvider = { motion.visibility.value },
            dragProvider = { motion.drag.value },
            isDark = isDark,
            thumbCenterYPxProvider = thumbCenterYPxProvider,
        )

        if (isBubbleMounted) {
            FastScrollerBubble(
                labelProvider = { displayBubbleLabelState.value },
                subtitleProvider = { displayBubbleSubtitleState.value },
                bubbleTone = bubbleTone,
                bubbleMaxWidth = bubbleMaxWidth,
                bubbleProgressProvider = { motion.bubble.value },
                isDark = isDark,
                trackTopPx = trackTopPx,
                trackBottomPxProvider = {
                    (controller.containerSize.height - currentTrackBottomInsetPx).coerceAtLeast(currentTrackTopPx)
                },
                thumbCenterYPxProvider = thumbCenterYPxProvider,
            )
        }
    }
}

// endregion

// region 2. 视觉握把、气泡与交互手势

private data class FastScrollerVisibilitySnapshot(
    val scrolling: Boolean,
    val dragging: Boolean,
    val fraction: Float,
    val activitySeq: Int,
)

private sealed interface FastScrollerScrollCommand {
    data class TrackHoldSettle(
        val seq: Int,
        val fromFraction: Float,
        val targetFraction: Float,
    ) : FastScrollerScrollCommand
    data class Drag(val fraction: Float) : FastScrollerScrollCommand
    data class Tap(val seq: Int, val fromFraction: Float, val targetFraction: Float) : FastScrollerScrollCommand
}

@Composable
private fun FastScrollerLifecycleEffects(
    state: AperireFastScrollState,
    controller: FastScrollerController,
    canShow: Boolean,
    onDraggingChange: (Boolean) -> Unit,
) {
    val currentOnDraggingChange by rememberUpdatedState(onDraggingChange)

    LaunchedEffect(canShow, state, controller) {
        if (!canShow) {
            controller.isVisible = false
            controller.isTapAnimating = false
            state.endDragSession()
            if (controller.endDrag(resumePendingScrubWithTap = false)) {
                currentOnDraggingChange(false)
            }
            return@LaunchedEffect
        }
        var lastFraction = state.scrollFraction
        snapshotFlow {
            val activitySeq = controller.touchActivitySeq
            if (controller.isDragging) {
                FastScrollerVisibilitySnapshot(
                    scrolling = true,
                    dragging = true,
                    fraction = lastFraction,
                    activitySeq = activitySeq,
                )
            } else {
                FastScrollerVisibilitySnapshot(
                    scrolling = state.isScrollInProgress || controller.isTapAnimating,
                    dragging = false,
                    fraction = state.scrollFraction,
                    activitySeq = activitySeq,
                )
            }
        }
            .distinctUntilChanged()
            .collectLatest { (scrolling, dragging, fraction, _) ->
                val moved = !dragging && abs(fraction - lastFraction) > BOUNDARY_EPSILON
                if (!dragging) {
                    lastFraction = fraction
                }
                if (scrolling || dragging) {
                    controller.isVisible = true
                } else {
                    if (moved) {
                        controller.isVisible = true
                    }
                    if (controller.isVisible) {
                        delay(AUTO_HIDE_DELAY_MS)
                        controller.isVisible = false
                    }
                }
            }
    }

    // 单协程 collectLatest 驱动拖拽跟手、按住轨道平滑追赶与点击平滑滑行，新拖拽或新点击即时中断前序动画。
    LaunchedEffect(state, controller) {
        var lastHandledTapSeq = controller.tapJumpSeq
        snapshotFlow {
            when {
                controller.isDragging && controller.isTrackScrubSettling -> FastScrollerScrollCommand.TrackHoldSettle(
                    seq = controller.catchUpSeq,
                    fromFraction = controller.catchUpFromFraction,
                    targetFraction = controller.catchUpTargetFraction,
                )
                controller.isDragging -> FastScrollerScrollCommand.Drag(controller.dragFraction)
                controller.tapJumpSeq != lastHandledTapSeq -> FastScrollerScrollCommand.Tap(
                    seq = controller.tapJumpSeq,
                    fromFraction = controller.tapJumpFromFraction,
                    targetFraction = controller.tapJumpFraction,
                )
                else -> null
            }
        }
            .filterNotNull()
            .collectLatest { command ->
                when (command) {
                    is FastScrollerScrollCommand.TrackHoldSettle -> {
                        lastHandledTapSeq = controller.tapJumpSeq
                        runTrackHoldSettle(state = state, controller = controller, command = command)
                    }
                    is FastScrollerScrollCommand.Drag -> {
                        lastHandledTapSeq = controller.tapJumpSeq
                        state.scrollToFraction(command.fraction)
                    }
                    is FastScrollerScrollCommand.Tap -> {
                        if (command.seq != lastHandledTapSeq) {
                            lastHandledTapSeq = command.seq
                            runTapScrollJump(state = state, controller = controller, command = command)
                        }
                    }
                }
            }
    }
}

private suspend fun runTrackHoldSettle(
    state: AperireFastScrollState,
    controller: FastScrollerController,
    command: FastScrollerScrollCommand.TrackHoldSettle,
) {
    controller.visualFraction.snapTo(command.fromFraction)
    controller.catchUpAppliedSeq = command.seq
    try {
        coroutineScope {
            launch {
                controller.visualFraction.animateTo(
                    targetValue = command.targetFraction,
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                )
            }
            launch {
                state.smoothScrollToFraction(command.targetFraction)
            }
        }
    } finally {
        controller.isTrackScrubSettling = false
    }
}

private suspend fun runTapScrollJump(
    state: AperireFastScrollState,
    controller: FastScrollerController,
    command: FastScrollerScrollCommand.Tap,
) {
    controller.visualFraction.snapTo(command.fromFraction)
    controller.isTapAnimating = true
    try {
        coroutineScope {
            launch {
                controller.visualFraction.animateTo(
                    targetValue = command.targetFraction,
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                )
            }
            launch {
                state.smoothScrollToFraction(command.targetFraction)
            }
        }
    } finally {
        controller.isTapAnimating = false
    }
}

@Composable
private fun rememberActiveBubbleLabelState(
    activeDragDataIndexProvider: () -> Int?,
    controller: FastScrollerController,
    labelForIndex: ((dataIndex: Int) -> String?)?,
    hapticBucketForIndex: ((dataIndex: Int) -> Any?)?,
    hapticStyle: AperireFastScrollHapticStyle,
): State<String?> {
    val haptics = AperireHaptics.current
    val currentHaptics by rememberUpdatedState(haptics)
    val currentActiveDragDataIndexProvider by rememberUpdatedState(activeDragDataIndexProvider)
    val currentLabelForIndex by rememberUpdatedState(labelForIndex)
    val currentHapticBucketForIndex by rememberUpdatedState(hapticBucketForIndex)
    val currentHapticStyle by rememberUpdatedState(hapticStyle)
    val rawLabelState = remember {
        derivedStateOf {
            val activeDataIndex = currentActiveDragDataIndexProvider() ?: return@derivedStateOf null
            currentLabelForIndex?.invoke(activeDataIndex)?.takeIf { it.isNotBlank() }
        }
    }
    val hapticBucketState = remember(rawLabelState) {
        derivedStateOf {
            val activeDataIndex = currentActiveDragDataIndexProvider() ?: return@derivedStateOf null
            val customResolver = currentHapticBucketForIndex
            if (customResolver != null) {
                customResolver(activeDataIndex)
            } else {
                rawLabelState.value
            }
        }
    }
    LaunchedEffect(controller, hapticBucketState) {
        snapshotFlow { controller.isDragging to hapticBucketState.value }
            .distinctUntilChanged()
            .collect { (_, bucketKey) ->
                if (controller.shouldTriggerBucketHaptic(bucketKey)) {
                    when (currentHapticStyle) {
                        AperireFastScrollHapticStyle.Subtle -> currentHaptics.subtleTick()
                        AperireFastScrollHapticStyle.Tick -> currentHaptics.tick()
                    }
                }
            }
    }
    return rawLabelState
}

@Composable
private fun BoxScope.FastScrollerTrack(
    segmentStartIndices: IntArray,
    stateProvider: () -> AperireFastScrollState,
    visibilityProvider: () -> Float,
    dragProvider: () -> Float,
    trackTopPxProvider: () -> Float,
    trackBottomInsetPxProvider: () -> Float,
    idleThumbHeightPx: Float,
    activeThumbHeightPx: Float,
) {
    val colors = MaterialTheme.colorScheme
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val rtlSign = if (isRtl) -1f else 1f
    val trackColor = colors.onSurfaceVariant
    val hasSegments = segmentStartIndices.size in 2..MAX_TRACK_SEGMENTS

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val clampedVis = visibilityProvider().coerceIn(0f, 1f)
                val slideOutPx = HideSlideDistance.toPx() * (1f - clampedVis)
                translationX = slideOutPx * rtlSign
                alpha = clampedVis
            }
            .drawBehind {
                val clampedDrag = dragProvider().coerceIn(0f, 1f)
                val trackTopPx = trackTopPxProvider()
                val trackBottomPx = (size.height - trackBottomInsetPxProvider()).coerceAtLeast(trackTopPx)
                val railHeightPx = trackBottomPx - trackTopPx
                val visualThumbHeightPx = lerp(idleThumbHeightPx, activeThumbHeightPx, clampedDrag)
                if (railHeightPx <= visualThumbHeightPx) return@drawBehind

                val trackWidthPx = TrackWidth.toPx()
                val centerFromEndPx = computeFastScrollerCenterFromEndPx(clampedDrag)
                val left = if (isRtl) {
                    centerFromEndPx - trackWidthPx * 0.5f
                } else {
                    size.width - centerFromEndPx - trackWidthPx * 0.5f
                }
                val cornerRadius = CornerRadius(trackWidthPx * 0.5f, trackWidthPx * 0.5f)

                if (!hasSegments) {
                    val alpha = DRAG_CONTINUOUS_TRACK_ALPHA * clampedDrag
                    if (alpha <= 0f) return@drawBehind
                    drawRoundRect(
                        color = trackColor.copy(alpha = alpha),
                        topLeft = Offset(left, trackTopPx),
                        size = Size(trackWidthPx, railHeightPx),
                        cornerRadius = cornerRadius,
                    )
                    return@drawBehind
                }

                val state = stateProvider()
                val startFractions = FloatArray(segmentStartIndices.size) { i ->
                    state.resolveFractionForDataIndex(segmentStartIndices[i])
                }
                val segments = computeFastScrollTrackSegments(
                    segmentStartFractions = startFractions,
                    railTopPx = trackTopPx,
                    railBottomPx = trackBottomPx,
                    thumbHeightPx = visualThumbHeightPx,
                    gapPx = SegmentTrackGap.toPx(),
                    minSegmentHeightPx = SegmentTrackMinHeight.toPx(),
                )
                if (segments.size < 2) return@drawBehind

                val color = trackColor.copy(alpha = lerp(IDLE_TRACK_ALPHA, ACTIVE_TRACK_ALPHA, clampedDrag))
                for (i in segments.indices) {
                    val seg = segments[i]
                    val segHeight = (seg.bottomPx - seg.topPx).coerceAtLeast(1f)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, seg.topPx),
                        size = Size(trackWidthPx, segHeight),
                        cornerRadius = cornerRadius,
                    )
                }
            }
            .then(if (hasSegments) Modifier.testTag(FAST_SCROLLER_TRACK_TEST_TAG) else Modifier),
    )
}

@Composable
private fun BoxScope.FastScrollerGestureExclusionZone(
    isDragging: Boolean,
    frozenExclusionY: Int,
    containerHeightPx: Float,
    trackTopPx: Float,
    trackBottomInsetPx: Float,
    thumbCenterYPxProvider: () -> Float,
) {
    val density = LocalDensity.current
    val trackBottomPx = (containerHeightPx - trackBottomInsetPx).coerceAtLeast(trackTopPx)
    val railHeightPx = (trackBottomPx - trackTopPx).coerceAtLeast(0f)
    if (railHeightPx <= 0f) return
    val maxExclusionHeightPx = with(density) { GestureExclusionMaxHeight.toPx() }
    val exclusionHeightPx = minOf(railHeightPx, maxExclusionHeightPx)
    val exclusionHeightDp = with(density) { exclusionHeightPx.toDp() }
    val minOffsetY = trackTopPx.roundToInt().coerceAtLeast(0)
    val maxOffsetY = (trackBottomPx - exclusionHeightPx).roundToInt().coerceAtLeast(minOffsetY)

    // 单边系统手势排除严格控制在 Android 200dp 上限以内，按步长量化避免每帧滚动高频触发 WindowManager IPC。
    val quantizeStepPx = with(density) { GestureExclusionQuantizeStep.toPx().coerceAtLeast(1f) }
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .offset {
                val y = if (isDragging) {
                    frozenExclusionY
                } else {
                    val raw = thumbCenterYPxProvider() - exclusionHeightPx * 0.5f
                    ((raw / quantizeStepPx).roundToInt() * quantizeStepPx)
                        .roundToInt()
                        .coerceIn(minOffsetY, maxOffsetY)
                }
                IntOffset(0, y)
            }
            .size(width = ThumbHitWidth, height = exclusionHeightDp)
            .systemGestureExclusion(),
    )
}

@Composable
private fun BoxScope.FastScrollerTrackHitRail(
    containerHeightPx: Float,
    trackTopPx: Float,
    trackBottomInsetPx: Float,
    thumbHeightPx: Float,
    isSettlingProvider: () -> Boolean,
    onTouchActivity: () -> Unit,
    onTrackTapJump: (targetFraction: Float) -> Unit,
    onTrackPressActivate: (targetFraction: Float, fromHoldTimeout: Boolean) -> Unit,
    onDragFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val trackBottomPx = (containerHeightPx - trackBottomInsetPx).coerceAtLeast(trackTopPx)
    if (trackBottomPx - trackTopPx <= thumbHeightPx || containerHeightPx <= 0f) return

    val endSlopPx = with(density) { TrackHitVerticalEndSlop.toPx() }
    val hitTopPx = (trackTopPx - endSlopPx).coerceAtLeast(0f)
    val hitBottomPx = (trackBottomPx + endSlopPx).coerceAtMost(containerHeightPx)
    val hitHeightPx = (hitBottomPx - hitTopPx).coerceAtLeast(1f)
    val hitHeightDp = with(density) { hitHeightPx.toDp() }

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .offset { IntOffset(0, hitTopPx.roundToInt()) }
            .size(width = TrackHitWidth, height = hitHeightDp)
            .fastScrollerTrackGesture(
                hitTopPx = hitTopPx,
                trackTopPx = trackTopPx,
                trackBottomPx = trackBottomPx,
                thumbHeightPx = thumbHeightPx,
                isSettlingProvider = isSettlingProvider,
                onTouchActivity = onTouchActivity,
                onTrackTapJump = onTrackTapJump,
                onTrackPressActivate = onTrackPressActivate,
                onDragFractionChange = onDragFractionChange,
                onDragEnd = onDragEnd,
            )
            .testTag(FAST_SCROLLER_RAIL_TEST_TAG),
    )
}

@Composable
private fun BoxScope.FastScrollerHitAnchor(
    isDragging: Boolean,
    frozenHitAnchorY: Int,
    containerHeightPxProvider: () -> Float,
    trackTopPxProvider: () -> Float,
    trackBottomInsetPxProvider: () -> Float,
    currentFractionProvider: () -> Float,
    thumbHeightPx: Float,
    thumbCenterYPxProvider: () -> Float,
    onDragStart: (startFraction: Float) -> Unit,
    onDragFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    // 拖拽期间冻结本节点偏移使局部坐标系保持绝对静止，彻底切断 offset <-> pointerInput 滞后抽搐反馈环。
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .offset {
                val y = if (isDragging) {
                    frozenHitAnchorY
                } else {
                    val halfHitPx = (ActiveThumbHeight * 0.5f + ThumbHitVerticalSlop).toPx()
                    (thumbCenterYPxProvider() - halfHitPx).roundToInt().coerceAtLeast(0)
                }
                IntOffset(0, y)
            }
            .size(width = ThumbHitWidth, height = ActiveThumbHeight + ThumbHitVerticalSlop * 2)
            .fastScrollerThumbDragGesture(
                containerHeightPxProvider = containerHeightPxProvider,
                trackTopPxProvider = trackTopPxProvider,
                trackBottomInsetPxProvider = trackBottomInsetPxProvider,
                currentFractionProvider = currentFractionProvider,
                thumbHeightPx = thumbHeightPx,
                onDragStart = onDragStart,
                onDragFractionChange = onDragFractionChange,
                onDragEnd = onDragEnd,
            )
            .testTag(FAST_SCROLLER_THUMB_TEST_TAG),
    )
}

@Composable
private fun BoxScope.FastScrollerThumb(
    visibilityProvider: () -> Float,
    dragProvider: () -> Float,
    isDark: Boolean,
    thumbCenterYPxProvider: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val thumbShadow = AperireShadowLevel.Card
    val thumbShape = RoundedCornerShape(ThumbCornerRadius)
    val idleColor = colors.onSurfaceVariant.copy(alpha = IDLE_THUMB_ALPHA)
    val activeColor = colors.surfaceContainerHighest
    val borderColor = colors.outlineVariant
    val gripColor = colors.onSurfaceVariant

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .graphicsLayer {
                val bleedTopPx = thumbShadow.bleedTop.toPx()
                val bleedEndPx = thumbShadow.bleedHorizontal.toPx()
                val clampedVis = visibilityProvider().coerceIn(0f, 1f)
                val clampedDrag = dragProvider().coerceIn(0f, 1f)
                val slideOutPx = HideSlideDistance.toPx() * (1f - clampedVis)
                val centerFromEndPx = computeFastScrollerCenterFromEndPx(clampedDrag)
                val thumbTopPx = thumbCenterYPxProvider() - ActiveThumbHeight.toPx() * 0.5f
                translationX = computeFastScrollerThumbTranslationXPx(
                    bleedEndPx = bleedEndPx,
                    activeThumbWidthPx = ActiveThumbWidth.toPx(),
                    centerFromEndPx = centerFromEndPx,
                    slideOutPx = slideOutPx,
                    isRtl = isRtl,
                )
                translationY = thumbTopPx - bleedTopPx
                alpha = clampedVis
            }
            .padding(thumbShadow.bleedInsets),
    ) {
        // 固定按终态尺寸（ActiveThumbWidth × ActiveThumbHeight）一次性测量，拖拽展宽/收起全在 Draw/GPU 阶段零重排完成。
        Box(
            modifier = Modifier
                .width(ActiveThumbWidth)
                .height(ActiveThumbHeight),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = dragProvider().coerceIn(0f, 1f) }
                    .aperireDropShadow(
                        shape = thumbShape,
                        level = thumbShadow,
                        isDark = isDark,
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val clampedDrag = dragProvider().coerceIn(0f, 1f)
                        val pillW = lerp(IdleThumbWidth.toPx(), size.width, clampedDrag)
                        val pillH = lerp(IdleThumbHeight.toPx(), size.height, clampedDrag)
                        val left = (size.width - pillW) * 0.5f
                        val top = (size.height - pillH) * 0.5f
                        val radius = lerp(minOf(pillW, pillH) * 0.5f, ThumbCornerRadius.toPx(), clampedDrag)
                        val corner = CornerRadius(radius, radius)
                        drawRoundRect(
                            color = lerp(idleColor, activeColor, clampedDrag),
                            topLeft = Offset(left, top),
                            size = Size(pillW, pillH),
                            cornerRadius = corner,
                        )
                        if (clampedDrag > 0f) {
                            val stroke = ThumbBorderWidth.toPx()
                            val strokeRadius = (radius - stroke * 0.5f).coerceAtLeast(0f)
                            drawRoundRect(
                                color = borderColor.copy(alpha = clampedDrag),
                                topLeft = Offset(left + stroke * 0.5f, top + stroke * 0.5f),
                                size = Size(pillW - stroke, pillH - stroke),
                                cornerRadius = CornerRadius(strokeRadius, strokeRadius),
                                style = Stroke(width = stroke),
                            )
                        }

                        val gripAlpha = ((clampedDrag - ICON_REVEAL_THRESHOLD) / (1f - ICON_REVEAL_THRESHOLD))
                            .coerceIn(0f, 1f)
                        if (gripAlpha > 0f) {
                            val barW = GripBarWidth.toPx() * lerp(0.6f, 1f, gripAlpha)
                            val barH = GripBarThickness.toPx()
                            val step = (GripBarThickness + GripBarSpacing).toPx()
                            val centerX = size.width * 0.5f
                            val centerY = size.height * 0.5f
                            val barCorner = CornerRadius(barH * 0.5f, barH * 0.5f)
                            val color = gripColor.copy(alpha = gripAlpha)
                            for (i in -1..1) {
                                drawRoundRect(
                                    color = color,
                                    topLeft = Offset(centerX - barW * 0.5f, centerY + i * step - barH * 0.5f),
                                    size = Size(barW, barH),
                                    cornerRadius = barCorner,
                                )
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun BoxScope.FastScrollerBubble(
    labelProvider: () -> String,
    subtitleProvider: () -> String?,
    bubbleTone: AperireFastScrollBubbleTone,
    bubbleMaxWidth: Dp,
    bubbleProgressProvider: () -> Float,
    isDark: Boolean,
    trackTopPx: Float,
    trackBottomPxProvider: () -> Float,
    thumbCenterYPxProvider: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val rtlSign = if (isRtl) -1f else 1f
    val bubbleShadow = AperireShadowLevel.Panel
    val isSurfaceTone = bubbleTone == AperireFastScrollBubbleTone.Surface
    val containerColor = if (isSurfaceTone) colors.surfaceBright else colors.primaryContainer
    val labelColor = if (isSurfaceTone) colors.onSurface else colors.onPrimaryContainer
    val subtitleColor = if (isSurfaceTone) colors.primary else colors.onPrimaryContainer.copy(alpha = BUBBLE_SUBTITLE_ALPHA)
    val bubbleShadowAlpha = if (isDark) BUBBLE_DARK_SHADOW_ALPHA else BUBBLE_LIGHT_SHADOW_ALPHA

    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .graphicsLayer {
                val bubbleProgress = bubbleProgressProvider()
                val thumbCenterY = thumbCenterYPxProvider()
                val trackBottomPx = trackBottomPxProvider()
                val bubbleH = size.height
                val bleedTopPx = bubbleShadow.bleedTop.toPx()
                val bleedBottomPx = bubbleShadow.bleedBottom.toPx()
                val innerBubbleH = (bubbleH - bleedTopPx - bleedBottomPx).coerceAtLeast(0f)
                val minY = trackTopPx - bleedTopPx
                val maxY = (trackBottomPx - innerBubbleH - bleedTopPx).coerceAtLeast(minY)
                val desiredY = (thumbCenterY - bleedTopPx - innerBubbleH * 0.5f).coerceIn(minY, maxY)

                val clampedProgress = bubbleProgress.coerceIn(0f, 1f)
                val endAnchorPx = (ActiveThumbEndMargin + ActiveThumbWidth + BubbleToThumbSpacing).toPx() -
                    bubbleShadow.bleedHorizontal.toPx()
                val enterShiftPx = BubbleEnterOffset.toPx() * (1f - clampedProgress)

                translationX = (-endAnchorPx + enterShiftPx) * rtlSign
                translationY = desiredY
                val scale = lerp(BUBBLE_MIN_SCALE, 1f, bubbleProgress)
                scaleX = scale
                scaleY = scale
                alpha = clampedProgress
                transformOrigin = if (isRtl) TransformOrigin(0f, 0.5f) else TransformOrigin(1f, 0.5f)
            }
            .padding(bubbleShadow.bleedInsets)
            .semantics(mergeDescendants = true) {}
            .testTag(FAST_SCROLLER_BUBBLE_TEST_TAG),
    ) {
        FastScrollerBubbleBody(
            labelProvider = labelProvider,
            subtitleProvider = subtitleProvider,
            bubbleMaxWidth = bubbleMaxWidth,
            bubbleShadow = bubbleShadow,
            bubbleShadowAlpha = bubbleShadowAlpha,
            isDark = isDark,
            isSurfaceTone = isSurfaceTone,
            containerColor = containerColor,
            labelColor = labelColor,
            subtitleColor = subtitleColor,
            borderColor = colors.outlineVariant.copy(alpha = BUBBLE_SURFACE_BORDER_ALPHA),
        )
    }
}

@Composable
private fun FastScrollerBubbleBody(
    labelProvider: () -> String,
    subtitleProvider: () -> String?,
    bubbleMaxWidth: Dp,
    bubbleShadow: AperireShadowLevel,
    bubbleShadowAlpha: Float,
    isDark: Boolean,
    isSurfaceTone: Boolean,
    containerColor: Color,
    labelColor: Color,
    subtitleColor: Color,
    borderColor: Color,
) {
    val label = labelProvider()
    val subtitle = subtitleProvider()
    val isSingleGlyph = subtitle.isNullOrBlank() && label.length <= 2

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = BubbleMinWidth)
            .widthIn(max = bubbleMaxWidth)
            .aperireDropShadow(
                shape = BubbleShape,
                level = bubbleShadow,
                isDark = isDark,
                alpha = bubbleShadowAlpha,
            )
            .clip(BubbleShape)
            .background(containerColor)
            .then(
                if (isSurfaceTone) {
                    Modifier.border(BubbleSurfaceBorderWidth, borderColor, BubbleShape)
                } else {
                    Modifier
                }
            )
            .animateContentSize(animationSpec = MotionTokens.SnappyNoBounceIntSize)
            .padding(
                horizontal = if (isSingleGlyph) 12.dp else BubbleHorizontalPadding,
                vertical = BubbleVerticalPadding,
            ),
    ) {
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(BubbleSubtitleSpacing))
        }
        Text(
            text = label,
            style = if (isSingleGlyph) {
                MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            },
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private sealed interface TrackGestureIntent {
    data object Tap : TrackGestureIntent
    data class Activate(val localY: Float, val fromHoldTimeout: Boolean) : TrackGestureIntent
    data object Abort : TrackGestureIntent
}

private suspend fun AwaitPointerEventScope.awaitTrackGestureIntent(
    pointerId: PointerId,
    downPos: Offset,
    touchSlop: Float,
    dragSlop: Float,
): TrackGestureIntent {
    var lastPos = downPos
    val settled = withTimeoutOrNull(TRACK_HOLD_ACTIVATE_MS) {
        var result: TrackGestureIntent? = null
        while (result == null) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
            if (change == null || change.isConsumed) {
                result = TrackGestureIntent.Abort
            } else {
                val dx = abs(change.position.x - downPos.x)
                val dy = abs(change.position.y - downPos.y)
                if (!change.pressed) {
                    val isQuickTap = event.type == PointerEventType.Release && dx <= touchSlop && dy <= touchSlop
                    if (isQuickTap) change.consume()
                    result = if (isQuickTap) TrackGestureIntent.Tap else TrackGestureIntent.Abort
                } else {
                    lastPos = change.position
                    result = when {
                        dx > touchSlop && dx > dy * HORIZONTAL_YIELD_RATIO -> TrackGestureIntent.Abort
                        dy >= dragSlop && dy >= dx -> {
                            change.consume()
                            TrackGestureIntent.Activate(lastPos.y, fromHoldTimeout = false)
                        }
                        else -> null
                    }
                }
            }
        }
        result
    }
    return settled ?: TrackGestureIntent.Activate(lastPos.y, fromHoldTimeout = true)
}

private suspend fun AwaitPointerEventScope.trackContinuousRailDrag(
    pointerId: PointerId,
    activateY: Float,
    breakawaySlop: Float,
    isSettlingProvider: () -> Boolean,
    onPositionY: (Float) -> Unit,
) {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull()
        if (change == null || !change.pressed) {
            change?.consume()
            return
        }
        change.consume()
        val y = change.position.y
        if (!isSettlingProvider() || abs(y - activateY) >= breakawaySlop) {
            onPositionY(y)
        }
    }
}

@Composable
private fun Modifier.fastScrollerTrackGesture(
    hitTopPx: Float,
    trackTopPx: Float,
    trackBottomPx: Float,
    thumbHeightPx: Float,
    isSettlingProvider: () -> Boolean,
    onTouchActivity: () -> Unit,
    onTrackTapJump: (targetFraction: Float) -> Unit,
    onTrackPressActivate: (targetFraction: Float, fromHoldTimeout: Boolean) -> Unit,
    onDragFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
): Modifier {
    val latestHitTopPx by rememberUpdatedState(hitTopPx)
    val latestTrackTopPx by rememberUpdatedState(trackTopPx)
    val latestTrackBottomPx by rememberUpdatedState(trackBottomPx)
    val latestIsSettlingProvider by rememberUpdatedState(isSettlingProvider)
    val latestOnTouchActivity by rememberUpdatedState(onTouchActivity)
    val latestOnTrackTapJump by rememberUpdatedState(onTrackTapJump)
    val latestOnTrackPressActivate by rememberUpdatedState(onTrackPressActivate)
    val latestOnDragFractionChange by rememberUpdatedState(onDragFractionChange)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    return pointerInput(thumbHeightPx) {
        val touchSlop = viewConfiguration.touchSlop
        val dragSlop = TrackDragSlop.toPx().coerceAtMost(touchSlop)

        fun fractionForLocalY(localY: Float): Float = computeFastScrollerTrackFractionForY(
            yInContainerPx = latestHitTopPx + localY,
            trackTopPx = latestTrackTopPx,
            trackBottomPx = latestTrackBottomPx,
            thumbHeightPx = thumbHeightPx,
        )

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            latestOnTouchActivity()
            when (val intent = awaitTrackGestureIntent(down.id, down.position, touchSlop, dragSlop)) {
                TrackGestureIntent.Abort -> return@awaitEachGesture
                TrackGestureIntent.Tap -> latestOnTrackTapJump(fractionForLocalY(down.position.y))
                is TrackGestureIntent.Activate -> {
                    latestOnTrackPressActivate(fractionForLocalY(intent.localY), intent.fromHoldTimeout)
                    try {
                        trackContinuousRailDrag(
                            pointerId = down.id,
                            activateY = intent.localY,
                            breakawaySlop = dragSlop,
                            isSettlingProvider = { latestIsSettlingProvider() },
                            onPositionY = { localY -> latestOnDragFractionChange(fractionForLocalY(localY)) },
                        )
                    } finally {
                        latestOnDragEnd()
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.fastScrollerThumbDragGesture(
    containerHeightPxProvider: () -> Float,
    trackTopPxProvider: () -> Float,
    trackBottomInsetPxProvider: () -> Float,
    currentFractionProvider: () -> Float,
    thumbHeightPx: Float,
    onDragStart: (startFraction: Float) -> Unit,
    onDragFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
): Modifier {
    val latestContainerHeightPx by rememberUpdatedState(containerHeightPxProvider)
    val latestTrackTopPx by rememberUpdatedState(trackTopPxProvider)
    val latestTrackBottomInsetPx by rememberUpdatedState(trackBottomInsetPxProvider)
    val latestCurrentFraction by rememberUpdatedState(currentFractionProvider)
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragFractionChange by rememberUpdatedState(onDragFractionChange)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    return pointerInput(thumbHeightPx) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()

            val startFraction = latestCurrentFraction().coerceIn(0f, 1f)
            val downLocalY = down.position.y
            latestOnDragStart(startFraction)

            try {
                val pointerId = down.id
                var tracking = true
                while (tracking) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId }
                        ?: event.changes.firstOrNull()
                    if (change == null || !change.pressed) {
                        change?.consume()
                        tracking = false
                    } else {
                        change.consume()
                        val containerH = latestContainerHeightPx()
                        val topBound = latestTrackTopPx()
                        val bottomBound = (containerH - latestTrackBottomInsetPx()).coerceAtLeast(topBound)
                        val spanPx = (bottomBound - topBound - thumbHeightPx).coerceAtLeast(1f)
                        val dragDeltaY = change.position.y - downLocalY
                        latestOnDragFractionChange((startFraction + dragDeltaY / spanPx).coerceIn(0f, 1f))
                    }
                }
            } finally {
                latestOnDragEnd()
            }
        }
    }
}

// endregion

// region 3. 行级映射与分段锚定绝对滚动状态

internal data class FastScrollRowMap(
    val itemCount: Int,
    val rowCount: Int,
    val rowFirstDataIndex: IntArray,
    val dataIndexToRow: IntArray,
    val rowKind: Array<AperireFastScrollItemKind>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FastScrollRowMap) return false
        return itemCount == other.itemCount &&
            rowCount == other.rowCount &&
            rowFirstDataIndex.contentEquals(other.rowFirstDataIndex) &&
            dataIndexToRow.contentEquals(other.dataIndexToRow) &&
            rowKind.contentEquals(other.rowKind)
    }

    override fun hashCode(): Int {
        var result = itemCount
        result = 31 * result + rowCount
        result = 31 * result + rowFirstDataIndex.contentHashCode()
        result = 31 * result + dataIndexToRow.contentHashCode()
        result = 31 * result + rowKind.contentHashCode()
        return result
    }
}

internal fun buildFastScrollRowMap(
    itemCount: Int,
    columns: Int,
    itemKindForIndex: (Int) -> AperireFastScrollItemKind,
): FastScrollRowMap {
    if (itemCount <= 0) {
        return FastScrollRowMap(
            itemCount = 0,
            rowCount = 0,
            rowFirstDataIndex = IntArray(0),
            dataIndexToRow = IntArray(0),
            rowKind = emptyArray(),
        )
    }
    val safeColumns = columns.coerceAtLeast(1)
    if (safeColumns == 1) {
        val indices = IntArray(itemCount) { it }
        val kinds = Array(itemCount) { itemKindForIndex(it) }
        return FastScrollRowMap(
            itemCount = itemCount,
            rowCount = itemCount,
            rowFirstDataIndex = indices,
            dataIndexToRow = indices,
            rowKind = kinds,
        )
    }

    val rowStarts = ArrayList<Int>(itemCount / safeColumns + 4)
    val rowKinds = ArrayList<AperireFastScrollItemKind>(itemCount / safeColumns + 4)
    val dataToRow = IntArray(itemCount)
    var currentRow = -1
    var colCursor = 0

    for (index in 0 until itemCount) {
        val kind = itemKindForIndex(index)
        if (kind == AperireFastScrollItemKind.SectionHeader) {
            currentRow++
            rowStarts.add(index)
            rowKinds.add(AperireFastScrollItemKind.SectionHeader)
            dataToRow[index] = currentRow
            colCursor = 0
        } else {
            if (colCursor == 0) {
                currentRow++
                rowStarts.add(index)
                rowKinds.add(AperireFastScrollItemKind.Standard)
            }
            dataToRow[index] = currentRow
            colCursor++
            if (colCursor >= safeColumns) {
                colCursor = 0
            }
        }
    }

    return FastScrollRowMap(
        itemCount = itemCount,
        rowCount = rowStarts.size,
        rowFirstDataIndex = IntArray(rowStarts.size) { rowStarts[it] },
        dataIndexToRow = dataToRow,
        rowKind = rowKinds.toTypedArray(),
    )
}

internal data class LockedDragGeometry(
    val rowTopOffsetsPx: FloatArray,
    val beforePaddingPx: Float,
    val afterPaddingPx: Float,
    val viewportHeightPx: Float,
    val totalContentPx: Float,
    val maxScrollPx: Float,
    val anchorFraction: Float = 0f,
    val anchorScrollPx: Float = 0f,
) {
    val topAnchorHeightPx: Float
        get() = rowTopOffsetsPx.firstOrNull() ?: 0f

    fun withDragAnchor(
        startFraction: Float,
        rawCurrentScrollPx: Float,
        canScrollBackward: Boolean,
        canScrollForward: Boolean,
    ): LockedDragGeometry {
        val safeScroll = rawCurrentScrollPx.coerceAtLeast(0f)
        return when {
            !canScrollBackward -> copy(
                anchorFraction = 0f,
                anchorScrollPx = 0f,
            )
            !canScrollForward -> {
                val calibratedMax = safeScroll.coerceAtLeast(1f)
                copy(
                    maxScrollPx = calibratedMax,
                    anchorFraction = 1f,
                    anchorScrollPx = calibratedMax,
                )
            }
            else -> {
                val clampedFraction = startFraction.coerceIn(0f, 1f)
                val calibratedMax = maxOf(maxScrollPx, safeScroll + 1f)
                copy(
                    maxScrollPx = calibratedMax,
                    anchorFraction = clampedFraction,
                    anchorScrollPx = safeScroll.coerceIn(0f, calibratedMax),
                )
            }
        }
    }

    /**
     * 起拖锚定分段线性映射，保证 [targetScrollPxForFraction] 关于 fraction 严格单调且起拖点零跳变。
     */
    fun targetScrollPxForFraction(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        if (f <= BOUNDARY_EPSILON) return 0f
        if (f >= 1f - BOUNDARY_EPSILON) return maxScrollPx
        return when {
            anchorFraction <= BOUNDARY_EPSILON -> f * maxScrollPx
            anchorFraction >= 1f - BOUNDARY_EPSILON -> f * anchorScrollPx
            f <= anchorFraction -> (f / anchorFraction) * anchorScrollPx
            else -> anchorScrollPx + ((f - anchorFraction) / (1f - anchorFraction)) * (maxScrollPx - anchorScrollPx)
        }
    }

    /**
     * [targetScrollPxForFraction] 的严格反函数：将行像素位置映射回轨道进度比例。
     */
    fun fractionForScrollPx(scrollPx: Float): Float {
        if (scrollPx <= 0f) return 0f
        val effectiveMax = if (anchorFraction >= 1f - BOUNDARY_EPSILON) anchorScrollPx else maxScrollPx
        if (effectiveMax <= 0f || scrollPx >= effectiveMax) return 1f
        return when {
            anchorFraction <= BOUNDARY_EPSILON -> (scrollPx / maxScrollPx).coerceIn(0f, 1f)
            anchorFraction >= 1f - BOUNDARY_EPSILON -> (scrollPx / anchorScrollPx).coerceIn(0f, 1f)
            scrollPx <= anchorScrollPx ->
                if (anchorScrollPx <= 0f) 0f else ((scrollPx / anchorScrollPx) * anchorFraction).coerceIn(0f, 1f)
            else -> {
                val tailSpan = (maxScrollPx - anchorScrollPx).coerceAtLeast(1f)
                (anchorFraction + ((scrollPx - anchorScrollPx) / tailSpan) * (1f - anchorFraction)).coerceIn(0f, 1f)
            }
        }
    }

    fun locateRowForScrollPx(scrollPx: Float): Pair<Int, Int> {
        val rowCount = (rowTopOffsetsPx.size - 1).coerceAtLeast(0)
        if (rowCount == 0) return 0 to 0
        val clamped = scrollPx.coerceIn(0f, rowTopOffsetsPx[rowCount])
        var low = 0
        var high = rowCount - 1
        while (low < high) {
            val mid = (low + high + 1) ushr 1
            if (rowTopOffsetsPx[mid] <= clamped) {
                low = mid
            } else {
                high = mid - 1
            }
        }
        val inRowOffset = (clamped - rowTopOffsetsPx[low]).roundToInt().coerceAtLeast(0)
        return low to inRowOffset
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LockedDragGeometry) return false
        return rowTopOffsetsPx.contentEquals(other.rowTopOffsetsPx) &&
            beforePaddingPx == other.beforePaddingPx &&
            afterPaddingPx == other.afterPaddingPx &&
            viewportHeightPx == other.viewportHeightPx &&
            totalContentPx == other.totalContentPx &&
            maxScrollPx == other.maxScrollPx &&
            anchorFraction == other.anchorFraction &&
            anchorScrollPx == other.anchorScrollPx
    }

    override fun hashCode(): Int {
        var result = rowTopOffsetsPx.contentHashCode()
        result = 31 * result + beforePaddingPx.hashCode()
        result = 31 * result + afterPaddingPx.hashCode()
        result = 31 * result + viewportHeightPx.hashCode()
        result = 31 * result + totalContentPx.hashCode()
        result = 31 * result + maxScrollPx.hashCode()
        result = 31 * result + anchorFraction.hashCode()
        result = 31 * result + anchorScrollPx.hashCode()
        return result
    }
}

internal fun buildLockedDragGeometry(
    rowMap: FastScrollRowMap,
    topAnchorStepPx: Float,
    standardRowStepPx: Float,
    sectionRowStepPx: Float,
    expandedGroupRowStepPx: Float = standardRowStepPx,
    mainAxisSpacingPx: Float = 0f,
    beforePaddingPx: Float,
    afterPaddingPx: Float,
    viewportHeightPx: Float,
): LockedDragGeometry {
    val safeStandardStep = standardRowStepPx.coerceAtLeast(1f)
    val safeSectionStep = sectionRowStepPx.coerceAtLeast(1f)
    val safeGroupStep = expandedGroupRowStepPx.coerceAtLeast(1f)
    val prefix = FloatArray(rowMap.rowCount + 1)
    prefix[0] = topAnchorStepPx.coerceAtLeast(0f)
    for (r in 0 until rowMap.rowCount) {
        val step = when (rowMap.rowKind.getOrElse(r) { AperireFastScrollItemKind.Standard }) {
            AperireFastScrollItemKind.Standard -> safeStandardStep
            AperireFastScrollItemKind.SectionHeader -> safeSectionStep
            AperireFastScrollItemKind.ExpandedGroup -> safeGroupStep
        }
        prefix[r + 1] = prefix[r] + step
    }
    val trailingSpacing = if (rowMap.rowCount > 0) mainAxisSpacingPx.coerceAtLeast(0f) else 0f
    val contentBodyPx = (prefix[rowMap.rowCount] - trailingSpacing).coerceAtLeast(0f)
    val totalContent = beforePaddingPx.coerceAtLeast(0f) + contentBodyPx + afterPaddingPx.coerceAtLeast(0f)
    val safeViewport = viewportHeightPx.coerceAtLeast(1f)
    val maxScroll = (totalContent - safeViewport).coerceAtLeast(1f)
    return LockedDragGeometry(
        rowTopOffsetsPx = prefix,
        beforePaddingPx = beforePaddingPx.coerceAtLeast(0f),
        afterPaddingPx = afterPaddingPx.coerceAtLeast(0f),
        viewportHeightPx = safeViewport,
        totalContentPx = totalContent,
        maxScrollPx = maxScroll,
    )
}

private data class ScrollSnapshotMetrics(
    val canShow: Boolean,
    val fraction: Float,
    val geometry: LockedDragGeometry?,
    val firstDataRow: Int,
    val firstRowOffsetY: Int,
)

private class VisibleLayoutSample {
    var viewportHeightPx: Float = 1f
    var spacingPx: Float = 0f
    var beforePaddingPx: Float = 0f
    var afterPaddingPx: Float = 0f
    var hasHeader: Boolean = false
    var measuredTopAnchorStepPx: Float = -1f
    var firstDataRow: Int = -1
    var firstRowOffsetY: Int = 0
    var standardSum: Float = 0f
    var standardCount: Int = 0
    var sectionSum: Float = 0f
    var sectionCount: Int = 0
    var groupSum: Float = 0f
    var groupCount: Int = 0

    fun reset(
        viewportHeightPx: Float,
        spacingPx: Float,
        beforePaddingPx: Float,
        afterPaddingPx: Float,
    ) {
        this.viewportHeightPx = viewportHeightPx
        this.spacingPx = spacingPx
        this.beforePaddingPx = beforePaddingPx
        this.afterPaddingPx = afterPaddingPx
        hasHeader = false
        measuredTopAnchorStepPx = -1f
        firstDataRow = -1
        firstRowOffsetY = 0
        standardSum = 0f
        standardCount = 0
        sectionSum = 0f
        sectionCount = 0
        groupSum = 0f
        groupCount = 0
    }
}

private class CachedGeometryHolder {
    private var lastTopAnchorStepPx = Float.NaN
    private var lastStandardStepPx = Float.NaN
    private var lastSectionStepPx = Float.NaN
    private var lastGroupStepPx = Float.NaN
    private var lastSpacingPx = Float.NaN
    private var lastBeforePaddingPx = Float.NaN
    private var lastAfterPaddingPx = Float.NaN
    private var lastViewportHeightPx = Float.NaN
    private var cached: LockedDragGeometry? = null

    private fun matchesCache(
        topAnchorStepPx: Float,
        standardStepPx: Float,
        sectionStepPx: Float,
        groupStepPx: Float,
        spacingPx: Float,
        beforePaddingPx: Float,
        afterPaddingPx: Float,
        viewportHeightPx: Float,
    ): Boolean {
        if (lastTopAnchorStepPx != topAnchorStepPx) return false
        if (lastStandardStepPx != standardStepPx) return false
        if (lastSectionStepPx != sectionStepPx) return false
        if (lastGroupStepPx != groupStepPx) return false
        if (lastSpacingPx != spacingPx) return false
        if (lastBeforePaddingPx != beforePaddingPx) return false
        if (lastAfterPaddingPx != afterPaddingPx) return false
        return lastViewportHeightPx == viewportHeightPx
    }

    fun resolve(
        rowMap: FastScrollRowMap,
        topAnchorStepPx: Float,
        standardStepPx: Float,
        sectionStepPx: Float,
        groupStepPx: Float,
        spacingPx: Float,
        beforePaddingPx: Float,
        afterPaddingPx: Float,
        viewportHeightPx: Float,
    ): LockedDragGeometry {
        val existing = cached
        if (existing != null && matchesCache(
                topAnchorStepPx = topAnchorStepPx,
                standardStepPx = standardStepPx,
                sectionStepPx = sectionStepPx,
                groupStepPx = groupStepPx,
                spacingPx = spacingPx,
                beforePaddingPx = beforePaddingPx,
                afterPaddingPx = afterPaddingPx,
                viewportHeightPx = viewportHeightPx,
            )
        ) {
            return existing
        }
        val built = buildLockedDragGeometry(
            rowMap = rowMap,
            topAnchorStepPx = topAnchorStepPx,
            standardRowStepPx = standardStepPx,
            sectionRowStepPx = sectionStepPx,
            expandedGroupRowStepPx = groupStepPx,
            mainAxisSpacingPx = spacingPx,
            beforePaddingPx = beforePaddingPx,
            afterPaddingPx = afterPaddingPx,
            viewportHeightPx = viewportHeightPx,
        )
        lastTopAnchorStepPx = topAnchorStepPx
        lastStandardStepPx = standardStepPx
        lastSectionStepPx = sectionStepPx
        lastGroupStepPx = groupStepPx
        lastSpacingPx = spacingPx
        lastBeforePaddingPx = beforePaddingPx
        lastAfterPaddingPx = afterPaddingPx
        lastViewportHeightPx = viewportHeightPx
        cached = built
        return built
    }
}

private class StepHeightEstimateCache {
    var topAnchorStepPx: Float = -1f
    var standardStepPx: Float = 0f
    var sectionStepPx: Float = 0f
    var expandedGroupStepPx: Float = 0f

    fun resolveTopAnchorStep(
        headerItemCount: Int,
        measuredTopAnchorStep: Float,
        explicitTopAnchorHeightPx: Float,
        spacing: Float,
    ): Float = when {
        headerItemCount <= 0 -> 0f
        measuredTopAnchorStep >= 0f -> measuredTopAnchorStep.also { topAnchorStepPx = it }
        topAnchorStepPx >= 0f -> topAnchorStepPx
        else -> explicitTopAnchorHeightPx + spacing
    }

    fun resolveStandardStep(standardSum: Float, standardCount: Int, groupSum: Float, groupCount: Int): Float =
        when {
            standardCount > 0 -> (standardSum / standardCount).also { standardStepPx = it }
            standardStepPx > 0f -> standardStepPx
            groupCount > 0 -> (groupSum / groupCount / EXPANDED_GROUP_DEFAULT_HEIGHT_RATIO).coerceAtLeast(1f)
            else -> 1f
        }.coerceAtLeast(1f)

    fun resolveSectionStep(sectionSum: Float, sectionCount: Int, standardStep: Float): Float =
        when {
            sectionCount > 0 -> (sectionSum / sectionCount).also { sectionStepPx = it }
            sectionStepPx > 0f -> sectionStepPx
            else -> standardStep * SECTION_HEADER_DEFAULT_HEIGHT_RATIO
        }.coerceAtLeast(1f)

    fun resolveGroupStep(groupSum: Float, groupCount: Int, standardStep: Float): Float =
        when {
            groupCount > 0 -> (groupSum / groupCount).also { expandedGroupStepPx = it }
            expandedGroupStepPx > 0f -> expandedGroupStepPx
            else -> standardStep * EXPANDED_GROUP_DEFAULT_HEIGHT_RATIO
        }.coerceAtLeast(1f)
}

@Stable
private abstract class BaseLazyFastScrollState(
    protected val rowMap: FastScrollRowMap,
    protected val headerItemCount: Int,
    private val explicitTopAnchorHeightPx: Float,
) : AperireFastScrollState {

    private val stepCache = StepHeightEstimateCache()
    private val geometryCache = CachedGeometryHolder()
    private val sampleScratch = VisibleLayoutSample()
    private var lockedGeometry by mutableStateOf<LockedDragGeometry?>(null)

    protected abstract val canScrollForward: Boolean
    protected abstract val canScrollBackward: Boolean
    protected abstract fun sampleVisibleLayout(out: VisibleLayoutSample)
    protected abstract suspend fun scrollContainerToItem(index: Int, scrollOffset: Int)
    protected abstract suspend fun animateScrollContainerBy(deltaPx: Float)

    private val metrics by derivedStateOf {
        val canScroll = canScrollForward || canScrollBackward
        if (rowMap.rowCount == 0 || !canScroll) {
            return@derivedStateOf ScrollSnapshotMetrics(
                canShow = false,
                fraction = 0f,
                geometry = null,
                firstDataRow = 0,
                firstRowOffsetY = 0,
            )
        }

        sampleVisibleLayout(sampleScratch)
        val hasVisibleData = sampleScratch.firstDataRow != -1
        if (!hasVisibleData && !sampleScratch.hasHeader) {
            return@derivedStateOf ScrollSnapshotMetrics(
                canShow = false,
                fraction = 0f,
                geometry = null,
                firstDataRow = 0,
                firstRowOffsetY = 0,
            )
        }

        val topAnchorStep = stepCache.resolveTopAnchorStep(
            headerItemCount = headerItemCount,
            measuredTopAnchorStep = sampleScratch.measuredTopAnchorStepPx,
            explicitTopAnchorHeightPx = explicitTopAnchorHeightPx,
            spacing = sampleScratch.spacingPx,
        )
        val standardStep = stepCache.resolveStandardStep(
            standardSum = sampleScratch.standardSum,
            standardCount = sampleScratch.standardCount,
            groupSum = sampleScratch.groupSum,
            groupCount = sampleScratch.groupCount,
        )
        val sectionStep = stepCache.resolveSectionStep(
            sectionSum = sampleScratch.sectionSum,
            sectionCount = sampleScratch.sectionCount,
            standardStep = standardStep,
        )
        val groupStep = stepCache.resolveGroupStep(
            groupSum = sampleScratch.groupSum,
            groupCount = sampleScratch.groupCount,
            standardStep = standardStep,
        )

        val geometry = lockedGeometry ?: geometryCache.resolve(
            rowMap = rowMap,
            topAnchorStepPx = topAnchorStep,
            standardStepPx = standardStep,
            sectionStepPx = sectionStep,
            groupStepPx = groupStep,
            spacingPx = sampleScratch.spacingPx,
            beforePaddingPx = sampleScratch.beforePaddingPx,
            afterPaddingPx = sampleScratch.afterPaddingPx,
            viewportHeightPx = sampleScratch.viewportHeightPx,
        )

        val effectiveFirstRow = if (hasVisibleData) sampleScratch.firstDataRow else 0
        val effectiveOffsetY = if (hasVisibleData) sampleScratch.firstRowOffsetY else 0
        val currentScrollPx = if (hasVisibleData) {
            (geometry.rowTopOffsetsPx[effectiveFirstRow] - effectiveOffsetY).coerceIn(0f, geometry.maxScrollPx)
        } else {
            0f
        }
        val fraction = computePixelScrollFraction(
            canScrollBackward = canScrollBackward,
            canScrollForward = canScrollForward,
            currentScrollPx = currentScrollPx,
            maxScrollPx = geometry.maxScrollPx,
        )
        val canShow = rowMap.rowCount >= MIN_ROWS_TO_ENABLE &&
            geometry.totalContentPx >= geometry.viewportHeightPx * MIN_SCREENS_TO_ENABLE

        ScrollSnapshotMetrics(
            canShow = canShow,
            fraction = fraction,
            geometry = geometry,
            firstDataRow = effectiveFirstRow,
            firstRowOffsetY = effectiveOffsetY,
        )
    }

    // 独立 derivedStateOf<Boolean> 阻断像素滚动时的上游组合失效：仅在可显性布尔值翻转时触发 Overlay 重组。
    private val canShowState by derivedStateOf { metrics.canShow }

    override val canShow: Boolean
        get() = canShowState

    override val scrollFraction: Float
        get() = metrics.fraction

    override fun beginDragSession(startFraction: Float) {
        val snap = metrics
        val geom = snap.geometry ?: return
        val rawCurrentScrollPx = (geom.rowTopOffsetsPx[snap.firstDataRow] - snap.firstRowOffsetY).coerceAtLeast(0f)
        lockedGeometry = geom.withDragAnchor(
            startFraction = startFraction,
            rawCurrentScrollPx = rawCurrentScrollPx,
            canScrollBackward = canScrollBackward,
            canScrollForward = canScrollForward,
        )
    }

    override fun endDragSession() {
        if (lockedGeometry != null) {
            lockedGeometry = null
        }
    }

    override fun resolveAnchorDataIndex(fraction: Float): Int {
        if (rowMap.itemCount <= 0) return 0
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped <= BOUNDARY_EPSILON) return 0
        if (clamped >= 1f - BOUNDARY_EPSILON) return rowMap.itemCount - 1

        val geom = lockedGeometry ?: metrics.geometry ?: return 0
        return resolveDataIndexForPixelFraction(rowMap, geom, clamped)
    }

    override fun resolveFractionForDataIndex(dataIndex: Int): Float {
        if (rowMap.itemCount <= 1 || rowMap.rowCount <= 0) return 0f
        val clamped = dataIndex.coerceIn(0, rowMap.itemCount - 1)
        if (clamped == 0) return 0f
        val geom = lockedGeometry ?: metrics.geometry
            ?: return (clamped.toFloat() / (rowMap.itemCount - 1).toFloat()).coerceIn(0f, 1f)
        return resolvePixelFractionForDataIndex(rowMap, geom, clamped)
    }

    private suspend fun scrollToScrollPx(geom: LockedDragGeometry, targetScrollPx: Float) {
        val clampedPx = targetScrollPx.coerceIn(0f, geom.maxScrollPx)
        if (headerItemCount > 0 && clampedPx < geom.topAnchorHeightPx) {
            scrollContainerToItem(0, clampedPx.roundToInt().coerceAtLeast(0))
        } else {
            val (targetRow, inRowOffset) = geom.locateRowForScrollPx(clampedPx)
            scrollContainerToItem(headerItemCount + rowMap.rowFirstDataIndex[targetRow], inRowOffset)
        }
    }

    override suspend fun scrollToFraction(fraction: Float) {
        if (rowMap.itemCount == 0) return
        val geom = lockedGeometry ?: metrics.geometry ?: return
        val clamped = fraction.coerceIn(0f, 1f)

        when {
            clamped <= BOUNDARY_EPSILON -> {
                if (canScrollBackward) {
                    scrollContainerToItem(0, 0)
                }
            }
            clamped >= 1f - BOUNDARY_EPSILON -> {
                if (canScrollForward) {
                    scrollContainerToItem(headerItemCount + rowMap.itemCount - 1, END_SNAP_CLAMP_OFFSET_PX)
                }
            }
            else -> scrollToScrollPx(geom, geom.targetScrollPxForFraction(clamped))
        }
    }

    override suspend fun smoothScrollToFraction(fraction: Float) {
        if (rowMap.itemCount == 0) return
        val snap = metrics
        val geom = lockedGeometry ?: snap.geometry ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        val currentScrollPx = (geom.rowTopOffsetsPx[snap.firstDataRow] - snap.firstRowOffsetY)
            .coerceIn(0f, geom.maxScrollPx)
        val targetScrollPx = when {
            clamped <= BOUNDARY_EPSILON -> 0f
            clamped >= 1f - BOUNDARY_EPSILON -> geom.maxScrollPx
            else -> geom.targetScrollPxForFraction(clamped)
        }
        val totalDeltaPx = targetScrollPx - currentScrollPx
        if (abs(totalDeltaPx) < 1f) return

        val maxSmoothSpanPx = (geom.viewportHeightPx * SMOOTH_JUMP_MAX_VIEWPORTS).coerceAtLeast(1f)
        if (abs(totalDeltaPx) <= maxSmoothSpanPx) {
            animateScrollContainerBy(totalDeltaPx)
        } else {
            val preJumpDistancePx = geom.viewportHeightPx * SMOOTH_JUMP_PRE_POSITION_VIEWPORTS
            val preJumpScrollPx = if (totalDeltaPx > 0f) {
                (targetScrollPx - preJumpDistancePx).coerceIn(currentScrollPx, targetScrollPx)
            } else {
                (targetScrollPx + preJumpDistancePx).coerceIn(targetScrollPx, currentScrollPx)
            }
            scrollToScrollPx(geom, preJumpScrollPx)
            val remainingDeltaPx = targetScrollPx - preJumpScrollPx
            if (abs(remainingDeltaPx) >= 1f) {
                animateScrollContainerBy(remainingDeltaPx)
            }
        }

        if (clamped <= BOUNDARY_EPSILON && canScrollBackward) {
            scrollContainerToItem(0, 0)
        } else if (clamped >= 1f - BOUNDARY_EPSILON && canScrollForward) {
            scrollContainerToItem(headerItemCount + rowMap.itemCount - 1, END_SNAP_CLAMP_OFFSET_PX)
        }
    }
}

@Stable
private class LazyListFastScrollState(
    private val listState: LazyListState,
    rowMap: FastScrollRowMap,
    headerItemCount: Int,
    explicitTopAnchorHeightPx: Float,
) : BaseLazyFastScrollState(rowMap, headerItemCount, explicitTopAnchorHeightPx) {

    override val isScrollInProgress: Boolean get() = listState.isScrollInProgress
    override val canScrollForward: Boolean get() = listState.canScrollForward
    override val canScrollBackward: Boolean get() = listState.canScrollBackward

    override fun sampleVisibleLayout(out: VisibleLayoutSample) {
        val layoutInfo = listState.layoutInfo
        val spacing = layoutInfo.mainAxisItemSpacing.coerceAtLeast(0).toFloat()
        out.reset(
            viewportHeightPx = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat(),
            spacingPx = spacing,
            beforePaddingPx = layoutInfo.beforeContentPadding.toFloat(),
            afterPaddingPx = layoutInfo.afterContentPadding.toFloat(),
        )
        var headerSum = 0f
        var headerVisible = false
        val visible = layoutInfo.visibleItemsInfo
        for (i in visible.indices) {
            val info = visible[i]
            if (info.index < headerItemCount) {
                headerVisible = true
                headerSum += (info.size + spacing).coerceAtLeast(0f)
            } else {
                val dataIdx = info.index - headerItemCount
                if (dataIdx in 0 until rowMap.itemCount) {
                    val itemStep = info.size.coerceAtLeast(1) + spacing
                    if (out.firstDataRow == -1) {
                        out.firstDataRow = dataIdx
                        out.firstRowOffsetY = info.offset
                    }
                    when (rowMap.rowKind[dataIdx]) {
                        AperireFastScrollItemKind.Standard -> {
                            out.standardSum += itemStep
                            out.standardCount++
                        }
                        AperireFastScrollItemKind.SectionHeader -> {
                            out.sectionSum += itemStep
                            out.sectionCount++
                        }
                        AperireFastScrollItemKind.ExpandedGroup -> {
                            out.groupSum += itemStep
                            out.groupCount++
                        }
                    }
                }
            }
        }
        out.hasHeader = headerVisible
        if (headerVisible) {
            out.measuredTopAnchorStepPx = headerSum
        }
    }

    override suspend fun scrollContainerToItem(index: Int, scrollOffset: Int) {
        listState.scrollToItem(index, scrollOffset)
    }

    override suspend fun animateScrollContainerBy(deltaPx: Float) {
        listState.animateScrollBy(deltaPx, MotionTokens.SmoothPlacementFloat)
    }
}

@Stable
private class LazyGridFastScrollState(
    private val gridState: LazyGridState,
    rowMap: FastScrollRowMap,
    headerItemCount: Int,
    explicitTopAnchorHeightPx: Float,
) : BaseLazyFastScrollState(rowMap, headerItemCount, explicitTopAnchorHeightPx) {

    override val isScrollInProgress: Boolean get() = gridState.isScrollInProgress
    override val canScrollForward: Boolean get() = gridState.canScrollForward
    override val canScrollBackward: Boolean get() = gridState.canScrollBackward

    override fun sampleVisibleLayout(out: VisibleLayoutSample) {
        val layoutInfo = gridState.layoutInfo
        val spacing = layoutInfo.mainAxisItemSpacing.coerceAtLeast(0).toFloat()
        out.reset(
            viewportHeightPx = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat(),
            spacingPx = spacing,
            beforePaddingPx = layoutInfo.beforeContentPadding.toFloat(),
            afterPaddingPx = layoutInfo.afterContentPadding.toFloat(),
        )
        var headerSum = 0f
        var headerVisible = false
        var currentRowAcc = -1
        var rowTopAcc = Int.MAX_VALUE
        var rowBottomAcc = Int.MIN_VALUE

        fun flushRow() {
            if (currentRowAcc == -1) return
            val rowStep = (rowBottomAcc - rowTopAcc).coerceAtLeast(1) + spacing
            if (out.firstDataRow == -1) {
                out.firstDataRow = currentRowAcc
                out.firstRowOffsetY = rowTopAcc
            }
            if (rowMap.rowKind[currentRowAcc] == AperireFastScrollItemKind.SectionHeader) {
                out.sectionSum += rowStep
                out.sectionCount++
            } else {
                out.standardSum += rowStep
                out.standardCount++
            }
        }

        val visible = layoutInfo.visibleItemsInfo
        for (i in visible.indices) {
            val info = visible[i]
            if (info.index < headerItemCount) {
                headerVisible = true
                headerSum += (info.size.height + spacing).coerceAtLeast(0f)
            } else {
                val dataIdx = info.index - headerItemCount
                if (dataIdx in 0 until rowMap.itemCount) {
                    val row = rowMap.dataIndexToRow[dataIdx]
                    val itemTop = info.offset.y
                    val itemBottom = itemTop + info.size.height.coerceAtLeast(1)
                    if (row != currentRowAcc) {
                        flushRow()
                        currentRowAcc = row
                        rowTopAcc = itemTop
                        rowBottomAcc = itemBottom
                    } else {
                        rowTopAcc = minOf(rowTopAcc, itemTop)
                        rowBottomAcc = maxOf(rowBottomAcc, itemBottom)
                    }
                }
            }
        }
        flushRow()
        out.hasHeader = headerVisible
        if (headerVisible) {
            out.measuredTopAnchorStepPx = headerSum
        }
    }

    override suspend fun scrollContainerToItem(index: Int, scrollOffset: Int) {
        gridState.scrollToItem(index, scrollOffset)
    }

    override suspend fun animateScrollContainerBy(deltaPx: Float) {
        gridState.animateScrollBy(deltaPx, MotionTokens.SmoothPlacementFloat)
    }
}

// endregion

// region 4. 底层映射计算

private fun Density.computeFastScrollerCenterFromEndPx(dragProgress: Float): Float =
    computeFastScrollerCenterFromEndPx(
        idleEndMarginPx = IdleThumbEndMargin.toPx(),
        idleThumbWidthPx = IdleThumbWidth.toPx(),
        activeEndMarginPx = ActiveThumbEndMargin.toPx(),
        activeThumbWidthPx = ActiveThumbWidth.toPx(),
        dragProgress = dragProgress,
    )

internal fun computeFastScrollerCenterFromEndPx(
    idleEndMarginPx: Float,
    idleThumbWidthPx: Float,
    activeEndMarginPx: Float,
    activeThumbWidthPx: Float,
    dragProgress: Float,
): Float = lerp(
    idleEndMarginPx + idleThumbWidthPx * 0.5f,
    activeEndMarginPx + activeThumbWidthPx * 0.5f,
    dragProgress.coerceIn(0f, 1f),
)

internal fun computeFastScrollerThumbTranslationXPx(
    bleedEndPx: Float,
    activeThumbWidthPx: Float,
    centerFromEndPx: Float,
    slideOutPx: Float,
    isRtl: Boolean,
): Float {
    val rtlSign = if (isRtl) -1f else 1f
    return (bleedEndPx + activeThumbWidthPx * 0.5f - centerFromEndPx + slideOutPx) * rtlSign
}

internal fun computeFastScrollerThumbCenterYPx(
    trackTopPx: Float,
    trackBottomPx: Float,
    thumbHeightPx: Float,
    fraction: Float,
): Float {
    val scrollableSpan = (trackBottomPx - trackTopPx - thumbHeightPx).coerceAtLeast(0f)
    return trackTopPx + scrollableSpan * fraction.coerceIn(0f, 1f) + thumbHeightPx * 0.5f
}

internal fun computeFastScrollerTrackFractionForY(
    yInContainerPx: Float,
    trackTopPx: Float,
    trackBottomPx: Float,
    thumbHeightPx: Float,
): Float {
    val scrollableSpan = (trackBottomPx - trackTopPx - thumbHeightPx).coerceAtLeast(1f)
    return ((yInContainerPx - trackTopPx - thumbHeightPx * 0.5f) / scrollableSpan).coerceIn(0f, 1f)
}

internal fun computePixelScrollFraction(
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    currentScrollPx: Float,
    maxScrollPx: Float,
): Float {
    if (!canScrollBackward) return 0f
    if (!canScrollForward) return 1f
    return (currentScrollPx / maxScrollPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
}

internal fun resolveDataIndexForPixelFraction(
    rowMap: FastScrollRowMap,
    geometry: LockedDragGeometry,
    fraction: Float,
): Int {
    if (rowMap.itemCount <= 0 || rowMap.rowCount <= 0) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped <= BOUNDARY_EPSILON) return 0
    if (clamped >= 1f - BOUNDARY_EPSILON) return rowMap.itemCount - 1
    val targetScrollPx = geometry.targetScrollPxForFraction(clamped)
    val contentEndPx = geometry.rowTopOffsetsPx.lastOrNull() ?: 0f
    val focalViewportSpanPx = (contentEndPx - geometry.maxScrollPx).coerceAtLeast(0f)
    val focalContentPx = targetScrollPx + clamped * focalViewportSpanPx
    val (targetRow, _) = geometry.locateRowForScrollPx(focalContentPx)
    return rowMap.rowFirstDataIndex[targetRow.coerceIn(0, rowMap.rowCount - 1)]
        .coerceIn(0, rowMap.itemCount - 1)
}

internal fun resolvePixelFractionForDataIndex(
    rowMap: FastScrollRowMap,
    geometry: LockedDragGeometry,
    dataIndex: Int,
): Float {
    if (rowMap.itemCount <= 1 || rowMap.rowCount <= 0) return 0f
    val clamped = dataIndex.coerceIn(0, rowMap.itemCount - 1)
    if (clamped == 0) return 0f
    val row = rowMap.dataIndexToRow[clamped].coerceIn(0, rowMap.rowCount - 1)
    val rowTopPx = geometry.rowTopOffsetsPx[row]
    val contentEndPx = geometry.rowTopOffsetsPx.lastOrNull() ?: 0f
    val spanPx = (contentEndPx - geometry.maxScrollPx).coerceAtLeast(0f)
    val anchorFrac = geometry.anchorFraction
    val anchorPx = geometry.anchorScrollPx
    return when {
        anchorFrac <= BOUNDARY_EPSILON -> {
            val totalFocal = (geometry.maxScrollPx + spanPx).coerceAtLeast(1f)
            (rowTopPx / totalFocal).coerceIn(0f, 1f)
        }
        anchorFrac >= 1f - BOUNDARY_EPSILON -> {
            val totalFocal = (anchorPx + spanPx).coerceAtLeast(1f)
            (rowTopPx / totalFocal).coerceIn(0f, 1f)
        }
        else -> {
            val focalAtAnchor = anchorPx + anchorFrac * spanPx
            if (rowTopPx <= focalAtAnchor) {
                if (focalAtAnchor <= 0f) 0f else ((rowTopPx / focalAtAnchor) * anchorFrac).coerceIn(0f, 1f)
            } else {
                val tailSpan = (geometry.maxScrollPx + spanPx - focalAtAnchor).coerceAtLeast(1f)
                (anchorFrac + ((rowTopPx - focalAtAnchor) / tailSpan) * (1f - anchorFrac)).coerceIn(0f, 1f)
            }
        }
    }
}

internal data class FastScrollTrackSegment(
    val topPx: Float,
    val bottomPx: Float,
    val firstSegmentIndex: Int,
    val lastSegmentIndex: Int,
)

/**
 * 将逻辑分卷起始比例投影到物理轨道区间，并合并过密断点，保证每段之间存在清晰断开间隙且不产生零高段。
 */
internal fun computeFastScrollTrackSegments(
    segmentStartFractions: FloatArray,
    railTopPx: Float,
    railBottomPx: Float,
    thumbHeightPx: Float,
    gapPx: Float,
    minSegmentHeightPx: Float,
): List<FastScrollTrackSegment> {
    val count = segmentStartFractions.size
    if (count < 2) return emptyList()
    val railHeight = railBottomPx - railTopPx
    if (railHeight <= thumbHeightPx) return emptyList()

    val halfThumb = thumbHeightPx * 0.5f
    val scrollableSpan = (railHeight - thumbHeightPx).coerceAtLeast(0f)
    val halfGap = gapPx.coerceAtLeast(0f) * 0.5f
    val safeMinHeight = minSegmentHeightPx.coerceAtLeast(1f)

    // 每个保留断点记录 (逻辑起始段下标, 断点 Y 坐标)
    val keptBreakIndices = IntArray(count)
    val keptBreakYs = FloatArray(count)
    var keptCount = 0
    var currentSegTop = railTopPx

    for (i in 1 until count) {
        val f = segmentStartFractions[i].coerceIn(0f, 1f)
        val breakY = railTopPx + halfThumb + scrollableSpan * f
        val prevSegBottom = breakY - halfGap
        val nextSegTop = breakY + halfGap
        val prevValid = prevSegBottom - currentSegTop >= safeMinHeight
        val tailRemainingValid = railBottomPx - nextSegTop >= safeMinHeight
        if (prevValid && tailRemainingValid) {
            keptBreakIndices[keptCount] = i
            keptBreakYs[keptCount] = breakY
            keptCount++
            currentSegTop = nextSegTop
        }
    }

    if (keptCount == 0) return emptyList()

    val result = ArrayList<FastScrollTrackSegment>(keptCount + 1)
    var segTop = railTopPx
    var firstLogicalIdx = 0
    for (k in 0 until keptCount) {
        val nextLogicalIdx = keptBreakIndices[k]
        val breakY = keptBreakYs[k]
        result.add(
            FastScrollTrackSegment(
                topPx = segTop,
                bottomPx = breakY - halfGap,
                firstSegmentIndex = firstLogicalIdx,
                lastSegmentIndex = nextLogicalIdx - 1,
            ),
        )
        segTop = breakY + halfGap
        firstLogicalIdx = nextLogicalIdx
    }
    result.add(
        FastScrollTrackSegment(
            topPx = segTop,
            bottomPx = railBottomPx,
            firstSegmentIndex = firstLogicalIdx,
            lastSegmentIndex = count - 1,
        ),
    )
    return result
}

internal fun resolveActiveTrackSegmentIndex(
    segmentStartFractions: FloatArray,
    currentFraction: Float,
): Int {
    if (segmentStartFractions.isEmpty()) return -1
    val clamped = currentFraction.coerceIn(0f, 1f)
    if (clamped >= 1f - BOUNDARY_EPSILON) return segmentStartFractions.lastIndex
    for (i in segmentStartFractions.lastIndex downTo 0) {
        if (clamped >= segmentStartFractions[i] - BOUNDARY_EPSILON) {
            return i
        }
    }
    return 0
}

// endregion
