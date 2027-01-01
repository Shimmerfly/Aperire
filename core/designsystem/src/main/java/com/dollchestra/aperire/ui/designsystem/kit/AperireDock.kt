package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedBookshelfIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedHistoryIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedSettingsIcon
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest

// region 1. 入口与契约

object AperireDockMetrics {
    val Height: Dp = 58.dp
    val BottomMargin: Dp = 12.dp
    val ContentGap: Dp = 12.dp
    val HorizontalMargin: Dp = 12.dp
    val AutoHideScrollThreshold: Dp = 24.dp
    val AutoShowScrollThreshold: Dp = 12.dp

    fun resolveBottomOffset(
        navigationBarBottom: Dp,
        mandatoryGesturesBottom: Dp,
        imeBottom: Dp = 0.dp,
        bottomMargin: Dp = BottomMargin,
    ): Dp = maxOf(
        maxOf(navigationBarBottom, imeBottom) + bottomMargin,
        mandatoryGesturesBottom,
    )

    fun resolveBottomOffsetPx(
        navigationBarBottomPx: Int,
        mandatoryGesturesBottomPx: Int,
        imeBottomPx: Int = 0,
        bottomMarginPx: Int,
    ): Int = maxOf(
        maxOf(navigationBarBottomPx, imeBottomPx) + bottomMarginPx,
        mandatoryGesturesBottomPx,
    )
}

private val DockTabHeight = 40.dp
private val DockTabHorizontalPadding = 12.dp
private val DockTabLabelStartPadding = 7.dp

private const val SCROLL_TO_TOP_SPRING_OMEGA = 13.5f
private const val SCROLL_TO_TOP_INITIAL_FRAME_DT_SEC = 1f / 60f
private const val SCROLL_TO_TOP_MAX_FRAME_DT_SEC = 0.033f
private const val SCROLL_TO_TOP_MIN_LANDING_STEP_PX = 1.5f
private const val SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT = 4.5f
private const val SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS = 2.2f
private const val SCROLL_TO_TOP_LAUNCH_DURATION_SEC = 0.075f
private const val SCROLL_TO_TOP_LAUNCH_VIEWPORT_FRACTION = 0.35f
private const val SCROLL_TO_TOP_CONSUMED_EPSILON_PX = 0.01f
private const val SCROLL_TO_TOP_DEFAULT_LIST_STRIDE_PX = 200f
private const val SCROLL_TO_TOP_DEFAULT_GRID_ROW_HEIGHT_PX = 300f
private const val SCROLL_TO_TOP_MIN_KEEP_LIST_ITEMS = 4
private const val SCROLL_TO_TOP_MIN_KEEP_GRID_ROWS = 3
private const val NANOS_PER_SECOND = 1_000_000_000f

@Stable
class AperireDockScrollToTopController {
    private val _events = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<Unit> = _events.asSharedFlow()

    fun scrollToTop() {
        _events.tryEmit(Unit)
    }
}

@Composable
fun rememberAperireDockScrollToTopController(): AperireDockScrollToTopController =
    remember { AperireDockScrollToTopController() }

@Stable
class AperireDockAutoHideState(
    hideThresholdPx: Float,
    showThresholdPx: Float,
) {
    internal var hideThresholdPx: Float = hideThresholdPx.coerceAtLeast(1f)
    internal var showThresholdPx: Float = showThresholdPx.coerceAtLeast(1f)

    var isHidden: Boolean by mutableStateOf(false)
        private set

    private var lockedVisible: Boolean = false
    private var accumulatedDeltaY: Float = 0f

    fun setLockedVisible(locked: Boolean) {
        lockedVisible = locked
        if (locked) {
            show()
        }
    }

    fun show() {
        isHidden = false
        accumulatedDeltaY = 0f
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (lockedVisible) {
                if (isHidden) show()
                return Offset.Zero
            }

            // 仅响应纵向有效滚动；列表已到顶或不足一屏无法滚动时，向上拉动的 available.y 仍可唤醒 Dock。
            val rawY = consumed.y
            val effectiveDy = if (rawY == 0f && available.y > 0f) available.y else rawY
            if (effectiveDy == 0f || abs(consumed.x) > abs(effectiveDy)) {
                return Offset.Zero
            }

            if (effectiveDy * accumulatedDeltaY < 0f) {
                accumulatedDeltaY = 0f
            }
            accumulatedDeltaY += effectiveDy

            if (!isHidden && accumulatedDeltaY <= -hideThresholdPx) {
                isHidden = true
                accumulatedDeltaY = 0f
            } else if (isHidden && accumulatedDeltaY >= showThresholdPx) {
                isHidden = false
                accumulatedDeltaY = 0f
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            accumulatedDeltaY = 0f
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberAperireDockAutoHideState(
    hideThreshold: Dp = AperireDockMetrics.AutoHideScrollThreshold,
    showThreshold: Dp = AperireDockMetrics.AutoShowScrollThreshold,
): AperireDockAutoHideState {
    val density = LocalDensity.current
    val hideThresholdPx = with(density) { hideThreshold.toPx() }
    val showThresholdPx = with(density) { showThreshold.toPx() }
    return remember {
        AperireDockAutoHideState(
            hideThresholdPx = hideThresholdPx,
            showThresholdPx = showThresholdPx,
        )
    }.also { state ->
        state.hideThresholdPx = hideThresholdPx.coerceAtLeast(1f)
        state.showThresholdPx = showThresholdPx.coerceAtLeast(1f)
    }
}

@Composable
fun AperireDockSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DockShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    content: @Composable () -> Unit
) {
    Surface(
        shape = shape,
        color = color,
        modifier = modifier
            .height(AperireDockMetrics.Height)
            .aperireDropShadow(shape = shape, level = AperireShadowLevel.Floating)
    ) {
        content()
    }
}

@Composable
fun AperireDockTabItem(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
    iconContent: @Composable (tintProvider: () -> Color, reselectTick: Int) -> Unit,
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    var reselectTick by remember { mutableIntStateOf(0) }

    val selectionProgressState = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "dock_tab_selection"
    )

    val colors = MaterialTheme.colorScheme
    val activeBg = colors.secondaryContainer
    val activeContent = colors.onSecondaryContainer
    val inactiveContent = colors.onSurfaceVariant
    val tintProvider: () -> Color = remember(selectionProgressState, inactiveContent, activeContent) {
        { lerp(inactiveContent, activeContent, selectionProgressState.value.coerceIn(0f, 1f)) }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(DockTabHeight)
            .clip(PillShape)
            .drawBehind {
                val progress = selectionProgressState.value.coerceIn(0f, 1f)
                if (progress > 0f) {
                    drawRect(color = activeBg, alpha = progress)
                }
            }
            .onPressDownPrewarm(onPressDown)
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = ripple(color = activeContent),
                role = Role.Tab,
                onClick = {
                    haptics.click()
                    if (isSelected) {
                        reselectTick++
                    }
                    onClick()
                }
            )
            .padding(horizontal = DockTabHorizontalPadding)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            iconContent(tintProvider, reselectTick)

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(MotionTokens.SmoothPlacementFloat) +
                    expandHorizontally(
                        animationSpec = MotionTokens.SmoothPlacementIntSize,
                        expandFrom = Alignment.Start,
                    ),
                exit = fadeOut(MotionTokens.SmoothPlacementFloat) +
                    shrinkHorizontally(
                        animationSpec = MotionTokens.SmoothPlacementIntSize,
                        shrinkTowards = Alignment.Start,
                    )
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = activeContent,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = DockTabLabelStartPadding)
                )
            }
        }
    }
}

// endregion

// region 2. 平滑回顶监听与物理引擎

@Composable
fun AperireDockScrollToTopEffect(
    controller: AperireDockScrollToTopController?,
    listState: LazyListState,
    enabled: Boolean = true,
    topAnchorHeightPx: Float? = null,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    val currentTopAnchorHeightPx by rememberUpdatedState(topAnchorHeightPx)
    val currentOnRemainingDistancePx by rememberUpdatedState(onRemainingDistancePx)
    ObserveScrollToTopEffect(
        controller = controller,
        stateKey = listState,
        enabled = enabled,
    ) {
        listState.scrollToTopSmoothly(
            topAnchorHeightPx = currentTopAnchorHeightPx,
            onRemainingDistancePx = currentOnRemainingDistancePx,
        )
    }
}

@Composable
fun AperireDockScrollToTopEffect(
    controller: AperireDockScrollToTopController?,
    gridState: LazyGridState,
    enabled: Boolean = true,
    hasZeroHeightTopAnchor: Boolean = false,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    val currentHasZeroHeightTopAnchor by rememberUpdatedState(hasZeroHeightTopAnchor)
    val currentOnRemainingDistancePx by rememberUpdatedState(onRemainingDistancePx)
    ObserveScrollToTopEffect(
        controller = controller,
        stateKey = gridState,
        enabled = enabled,
    ) {
        gridState.scrollToTopSmoothly(
            hasZeroHeightTopAnchor = currentHasZeroHeightTopAnchor,
            onRemainingDistancePx = currentOnRemainingDistancePx,
        )
    }
}

@Composable
private fun ObserveScrollToTopEffect(
    controller: AperireDockScrollToTopController?,
    stateKey: Any,
    enabled: Boolean,
    scrollToTop: suspend () -> Unit,
) {
    if (controller == null) return
    val currentEnabled by rememberUpdatedState(enabled)
    val currentScrollToTop by rememberUpdatedState(scrollToTop)
    LaunchedEffect(controller, stateKey) {
        controller.events.collectLatest {
            if (!currentEnabled) return@collectLatest
            try {
                currentScrollToTop()
            } catch (_: CancellationException) {
                coroutineContext.ensureActive()
            }
        }
    }
}

suspend fun LazyListState.scrollToTopSmoothly(
    topAnchorHeightPx: Float? = null,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    runSmoothScrollToTop(
        viewportHeightProvider = { layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat() },
        remainingDistanceProvider = { estimateDistanceToTopPx(topAnchorHeightPx) },
        isAtTopProvider = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
        jumpToTop = { scrollToItem(0, 0) },
        prePositionNearTop = { viewportHeight ->
            val avgStride = resolveAverageItemStridePx()
            val keepItems = ((viewportHeight * SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS) / avgStride)
                .roundToInt()
                .coerceAtLeast(SCROLL_TO_TOP_MIN_KEEP_LIST_ITEMS)
            val prePositionIndex = keepItems.coerceAtMost((firstVisibleItemIndex - 1).coerceAtLeast(0))
            if (prePositionIndex > 0 && prePositionIndex < firstVisibleItemIndex) {
                scrollToItem(prePositionIndex, 0)
                true
            } else {
                false
            }
        },
        onRemainingDistancePx = onRemainingDistancePx,
    )
}

suspend fun LazyGridState.scrollToTopSmoothly(
    hasZeroHeightTopAnchor: Boolean = false,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    runSmoothScrollToTop(
        viewportHeightProvider = { layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat() },
        remainingDistanceProvider = { estimateDistanceToTopPx(hasZeroHeightTopAnchor) },
        isAtTopProvider = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
        jumpToTop = { scrollToItem(0, 0) },
        prePositionNearTop = { viewportHeight ->
            val metrics = resolveGridRowMetrics()
            val leadingOffset = if (hasZeroHeightTopAnchor) 1 else 0
            val keepRows = ((viewportHeight * SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS) / metrics.rowStridePx)
                .roundToInt()
                .coerceAtLeast(SCROLL_TO_TOP_MIN_KEEP_GRID_ROWS)
            val alignedIndex = (leadingOffset + keepRows * metrics.slotsPerLine)
                .coerceAtMost((firstVisibleItemIndex - metrics.slotsPerLine).coerceAtLeast(leadingOffset))
            if (alignedIndex > leadingOffset && alignedIndex < firstVisibleItemIndex) {
                scrollToItem(alignedIndex, 0)
                true
            } else {
                false
            }
        },
        onRemainingDistancePx = onRemainingDistancePx,
    )
}

private suspend fun ScrollableState.runSmoothScrollToTop(
    viewportHeightProvider: () -> Float,
    remainingDistanceProvider: () -> Float,
    isAtTopProvider: () -> Boolean,
    jumpToTop: suspend () -> Unit,
    prePositionNearTop: suspend (viewportHeight: Float) -> Boolean,
    onRemainingDistancePx: (Float) -> Unit,
) {
    if (isAtTopProvider()) {
        onRemainingDistancePx(0f)
        return
    }
    val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (motionScale == 0f) {
        jumpToTop()
        onRemainingDistancePx(0f)
        return
    }

    val viewportHeight = viewportHeightProvider()
    val estimatedDistance = remainingDistanceProvider()
    val frameTracker = FrameDeltaTracker()
    var initialVelocity = 0f

    if (estimatedDistance > viewportHeight * SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT) {
        initialVelocity = runUpwardLaunch(viewportHeight, frameTracker)
        if (prePositionNearTop(viewportHeight)) {
            frameTracker.resetAfterJump()
        }
    }

    animateSpringToTop(
        remainingDistanceProvider = remainingDistanceProvider,
        isAtTopProvider = isAtTopProvider,
        jumpToTop = jumpToTop,
        initialVelocityPxPerSec = initialVelocity,
        frameTracker = frameTracker,
        onRemainingDistancePx = onRemainingDistancePx,
    )
}

private class GridRowMetrics(
    val slotsPerLine: Int,
    val rowStridePx: Float,
    val mainAxisItemSpacing: Int,
)

private class FrameDeltaTracker {
    private var lastFrameNanos: Long = 0L

    suspend fun awaitDeltaSec(): Float = withFrameNanos { frameNanos ->
        val previous = lastFrameNanos
        lastFrameNanos = frameNanos
        if (previous == 0L) {
            SCROLL_TO_TOP_INITIAL_FRAME_DT_SEC
        } else {
            ((frameNanos - previous) / NANOS_PER_SECOND)
                .coerceIn(0f, SCROLL_TO_TOP_MAX_FRAME_DT_SEC)
        }
    }

    fun resetAfterJump() {
        lastFrameNanos = 0L
    }
}

private fun LazyListState.resolveAverageItemStridePx(): Float {
    val layout = layoutInfo
    val visible = layout.visibleItemsInfo
    var sizeSum = 0L
    var count = 0
    for (i in visible.indices) {
        val itemSize = visible[i].size
        if (itemSize > 0) {
            sizeSum += itemSize
            count++
        }
    }
    if (count == 0) return SCROLL_TO_TOP_DEFAULT_LIST_STRIDE_PX
    return (sizeSum.toFloat() / count + layout.mainAxisItemSpacing).coerceAtLeast(1f)
}

private fun LazyListState.estimateDistanceToTopPx(topAnchorHeightPx: Float?): Float {
    if (firstVisibleItemIndex == 0) {
        return firstVisibleItemScrollOffset.toFloat()
    }
    val layout = layoutInfo
    val visible = layout.visibleItemsInfo
    for (i in visible.indices) {
        val item = visible[i]
        if (item.index == 0) {
            return (-item.offset).coerceAtLeast(0).toFloat()
        }
    }
    val avgStride = resolveAverageItemStridePx()
    return if (topAnchorHeightPx != null) {
        ((firstVisibleItemIndex - 1) * avgStride + topAnchorHeightPx + layout.mainAxisItemSpacing + firstVisibleItemScrollOffset)
            .coerceAtLeast(1f)
    } else {
        (firstVisibleItemIndex * avgStride + firstVisibleItemScrollOffset).coerceAtLeast(1f)
    }
}

private fun LazyGridState.resolveGridRowMetrics(): GridRowMetrics {
    val layout = layoutInfo
    val visible = layout.visibleItemsInfo
    var maxSlotsPerLine = 1
    var rowCount = 0
    var rowHeightSum = 0L
    var currentRow = Int.MIN_VALUE
    var currentRowSlots = 0
    var currentRowMaxHeight = 0

    for (i in visible.indices) {
        val item = visible[i]
        val row = item.row
        val height = item.size.height
        if (row < 0 || height <= 0) continue
        if (row != currentRow) {
            if (currentRow != Int.MIN_VALUE) {
                if (currentRowSlots > maxSlotsPerLine) maxSlotsPerLine = currentRowSlots
                rowHeightSum += currentRowMaxHeight
                rowCount++
            }
            currentRow = row
            currentRowSlots = 1
            currentRowMaxHeight = height
        } else {
            currentRowSlots++
            if (height > currentRowMaxHeight) currentRowMaxHeight = height
        }
    }
    if (currentRow != Int.MIN_VALUE) {
        if (currentRowSlots > maxSlotsPerLine) maxSlotsPerLine = currentRowSlots
        rowHeightSum += currentRowMaxHeight
        rowCount++
    }

    val avgRowHeight = if (rowCount > 0) {
        rowHeightSum.toFloat() / rowCount
    } else {
        SCROLL_TO_TOP_DEFAULT_GRID_ROW_HEIGHT_PX
    }
    val spacing = layout.mainAxisItemSpacing
    return GridRowMetrics(
        slotsPerLine = maxSlotsPerLine,
        rowStridePx = (avgRowHeight + spacing).coerceAtLeast(1f),
        mainAxisItemSpacing = spacing,
    )
}

private fun LazyGridState.estimateDistanceToTopPx(hasZeroHeightTopAnchor: Boolean): Float {
    if (firstVisibleItemIndex == 0) {
        return firstVisibleItemScrollOffset.toFloat()
    }
    val visibleItems = layoutInfo.visibleItemsInfo
    var firstRowItem = if (visibleItems.isNotEmpty()) visibleItems[0] else null
    for (i in visibleItems.indices) {
        val item = visibleItems[i]
        if (item.index == 0) {
            return (-item.offset.y).coerceAtLeast(0).toFloat()
        }
        if (item.index == firstVisibleItemIndex) {
            firstRowItem = item
        }
    }
    val metrics = resolveGridRowMetrics()
    if (firstRowItem == null) {
        return (firstVisibleItemIndex * metrics.rowStridePx + firstVisibleItemScrollOffset).coerceAtLeast(1f)
    }
    val firstRow = firstRowItem.row.coerceAtLeast(1)
    val rawDistance = if (hasZeroHeightTopAnchor) {
        (firstRow - 1) * metrics.rowStridePx + metrics.mainAxisItemSpacing + firstVisibleItemScrollOffset
    } else {
        firstRow * metrics.rowStridePx + firstVisibleItemScrollOffset
    }
    return rawDistance.coerceAtLeast(1f)
}

private suspend fun ScrollableState.runUpwardLaunch(
    viewportHeight: Float,
    frameTracker: FrameDeltaTracker,
): Float {
    var endVelocity = 0f
    scroll(MutatePriority.Default) {
        val targetDistance = viewportHeight * SCROLL_TO_TOP_LAUNCH_VIEWPORT_FRACTION
        var elapsed = 0f
        var previousPos = 0f
        var isRunning = true
        while (isRunning && elapsed < SCROLL_TO_TOP_LAUNCH_DURATION_SEC) {
            val dt = frameTracker.awaitDeltaSec()
            if (dt > 0f) {
                elapsed = (elapsed + dt).coerceAtMost(SCROLL_TO_TOP_LAUNCH_DURATION_SEC)
                val fraction = elapsed / SCROLL_TO_TOP_LAUNCH_DURATION_SEC
                val currentPos = targetDistance * fraction * fraction
                val step = currentPos - previousPos
                previousPos = currentPos
                if (step > 0f) {
                    val consumed = scrollBy(-step)
                    endVelocity = consumed / dt
                    isRunning = abs(consumed) >= SCROLL_TO_TOP_CONSUMED_EPSILON_PX
                }
            }
        }
    }
    return endVelocity
}

/**
 * 以临界阻尼二阶弹簧（ζ = 1，无过冲）驱动连续 `scrollBy` 平滑回顶。
 * 全程保持真实滚动增量传递，避免瞬移重置 `LazyLayoutItemAnimator` 引发的卡片重排闪烁。
 */
private suspend fun ScrollableState.animateSpringToTop(
    remainingDistanceProvider: () -> Float,
    isAtTopProvider: () -> Boolean,
    jumpToTop: suspend () -> Unit,
    initialVelocityPxPerSec: Float,
    frameTracker: FrameDeltaTracker,
    onRemainingDistancePx: (Float) -> Unit,
) {
    var stoppedNearTop = false
    scroll(MutatePriority.Default) {
        val stiffness = SCROLL_TO_TOP_SPRING_OMEGA * SCROLL_TO_TOP_SPRING_OMEGA
        val damping = 2f * SCROLL_TO_TOP_SPRING_OMEGA
        var velocity = initialVelocityPxPerSec.coerceAtMost(0f)
        var remaining = remainingDistanceProvider()

        var isRunning = true
        while (isRunning && !isAtTopProvider()) {
            if (remaining <= 1f) {
                if (remaining > 0f) scrollBy(-remaining.coerceAtLeast(1f))
                stoppedNearTop = true
                isRunning = false
            } else {
                val dt = frameTracker.awaitDeltaSec()
                if (dt > 0f) {
                    val acceleration = -stiffness * remaining - damping * velocity
                    velocity = (velocity + acceleration * dt).coerceAtMost(0f)
                    val stepPx = (-velocity * dt)
                        .coerceAtLeast(minOf(remaining, SCROLL_TO_TOP_MIN_LANDING_STEP_PX))
                        .coerceAtMost(remaining)
                    val consumed = scrollBy(-stepPx)
                    remaining = remainingDistanceProvider()
                    onRemainingDistancePx(remaining)
                    isRunning = abs(consumed) >= SCROLL_TO_TOP_CONSUMED_EPSILON_PX
                }
            }
        }
    }
    if (stoppedNearTop && !isAtTopProvider()) {
        jumpToTop()
    }
    if (isAtTopProvider()) {
        onRemainingDistancePx(0f)
    }
}

// endregion

@Preview(name = "Floating Dock - Light", showBackground = true)
@Composable
private fun FloatingDockPreview() {
    FloatingDockPreviewContent(
        darkMode = DarkModePreference.Light,
        initialSelectedIndex = 0,
    )
}

@Preview(name = "Floating Dock - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FloatingDockDarkPreview() {
    FloatingDockPreviewContent(
        darkMode = DarkModePreference.Dark,
        initialSelectedIndex = 1,
    )
}

@Composable
private fun FloatingDockPreviewContent(
    darkMode: DarkModePreference,
    initialSelectedIndex: Int,
) {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = darkMode)) {
        var selectedIndex by remember { mutableIntStateOf(initialSelectedIndex) }
        Box(modifier = Modifier.padding(16.dp)) {
            AperireDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    AperireDockTabItem(
                        title = "书架",
                        isSelected = selectedIndex == 0,
                        onClick = { selectedIndex = 0 }
                    ) { tintProvider, reselectTick ->
                        AnimatedBookshelfIcon(
                            isSelected = selectedIndex == 0,
                            tintProvider = tintProvider,
                            contentDescription = "书架",
                            pulseTick = reselectTick,
                        )
                    }
                    AperireDockTabItem(
                        title = "足迹",
                        isSelected = selectedIndex == 1,
                        onClick = { selectedIndex = 1 }
                    ) { tintProvider, reselectTick ->
                        AnimatedHistoryIcon(
                            isSelected = selectedIndex == 1,
                            tintProvider = tintProvider,
                            contentDescription = "足迹",
                            pulseTick = reselectTick,
                        )
                    }
                    AperireDockTabItem(
                        title = "设置",
                        isSelected = selectedIndex == 2,
                        onClick = { selectedIndex = 2 }
                    ) { tintProvider, reselectTick ->
                        AnimatedSettingsIcon(
                            isSelected = selectedIndex == 2,
                            tintProvider = tintProvider,
                            contentDescription = "设置",
                            pulseTick = reselectTick,
                        )
                    }
                }
            }
        }
    }
}
