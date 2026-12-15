package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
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

object DockMetrics {
    val Height: Dp = 58.dp
    val BottomMargin: Dp = 12.dp
    val ContentGap: Dp = 12.dp
    val HorizontalMargin: Dp = 12.dp
}

private val DockTabHeight = 40.dp
private val DockTabHorizontalPadding = 12.dp
private val DockTabIconSize = 22.dp
private val DockTabLabelStartPadding = 7.dp

private const val SCROLL_TO_TOP_SPRING_OMEGA = 13.5f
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
class DockScrollToTopController {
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
fun rememberDockScrollToTopController(): DockScrollToTopController =
    remember { DockScrollToTopController() }

@Composable
fun FloatingDockSurface(
    modifier: Modifier = Modifier,
    shape: Shape = DockShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    shadowLevel: AperireShadowLevel? = AperireShadowLevel.Floating,
    content: @Composable () -> Unit
) {
    val shadowModifier = if (shadowLevel != null) {
        Modifier.aperireDropShadow(shape = shape, level = shadowLevel)
    } else {
        Modifier
    }
    Surface(
        shape = shape,
        color = color,
        modifier = modifier
            .height(DockMetrics.Height)
            .then(shadowModifier)
    ) {
        content()
    }
}

@Composable
fun ExpressiveDockTabItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPressDown: (() -> Unit)? = null,
) {
    val painter = rememberVectorPainter(icon)
    ExpressiveDockTabItem(
        title = title,
        isSelected = isSelected,
        onClick = onClick,
        modifier = modifier,
        onPressDown = onPressDown,
    ) { tintProvider, _ ->
        Icon(
            painter = painter,
            contentDescription = title,
            tint = { tintProvider() },
            modifier = Modifier.size(DockTabIconSize),
        )
    }
}

@Composable
fun ExpressiveDockTabItem(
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
            .clickable(
                interactionSource = interactionSource,
                indication = rememberPressStateIndication(color = activeContent),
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
fun DockScrollToTopEffect(
    controller: DockScrollToTopController?,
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
fun DockScrollToTopEffect(
    controller: DockScrollToTopController?,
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
    controller: DockScrollToTopController?,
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
    runScrollToTopWithGuard(
        isAtTop = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
        jumpToTop = { scrollToItem(0, 0) },
        onRemainingDistancePx = onRemainingDistancePx,
    ) {
        val viewportHeight = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
        val estimatedDistance = estimateDistanceToTopPx(topAnchorHeightPx)
        val frameTracker = FrameDeltaTracker()
        var initialVelocity = 0f

        if (estimatedDistance > viewportHeight * SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT) {
            initialVelocity = runUpwardLaunch(viewportHeight, frameTracker)
            val avgStride = resolveAverageItemStridePx()
            val keepItems = ((viewportHeight * SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS) / avgStride)
                .roundToInt()
                .coerceAtLeast(SCROLL_TO_TOP_MIN_KEEP_LIST_ITEMS)
            val prePositionIndex = keepItems.coerceAtMost((firstVisibleItemIndex - 1).coerceAtLeast(0))
            if (prePositionIndex > 0 && prePositionIndex < firstVisibleItemIndex) {
                scrollToItem(prePositionIndex, 0)
                frameTracker.syncAfterJump()
            }
        }

        animateSpringToTop(
            remainingDistanceProvider = { estimateDistanceToTopPx(topAnchorHeightPx) },
            isAtTopProvider = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
            initialVelocityPxPerSec = initialVelocity,
            frameTracker = frameTracker,
            onRemainingDistancePx = onRemainingDistancePx,
        )
    }
}

suspend fun LazyGridState.scrollToTopSmoothly(
    hasZeroHeightTopAnchor: Boolean = false,
    onRemainingDistancePx: (Float) -> Unit = {},
) {
    runScrollToTopWithGuard(
        isAtTop = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
        jumpToTop = { scrollToItem(0, 0) },
        onRemainingDistancePx = onRemainingDistancePx,
    ) {
        val viewportHeight = layoutInfo.viewportSize.height.coerceAtLeast(1).toFloat()
        val estimatedDistance = estimateDistanceToTopPx(hasZeroHeightTopAnchor)
        val frameTracker = FrameDeltaTracker()
        var initialVelocity = 0f

        if (estimatedDistance > viewportHeight * SCROLL_TO_TOP_CONTINUOUS_VIEWPORT_LIMIT) {
            initialVelocity = runUpwardLaunch(viewportHeight, frameTracker)
            val metrics = resolveGridRowMetrics()
            val leadingOffset = if (hasZeroHeightTopAnchor) 1 else 0
            val keepRows = ((viewportHeight * SCROLL_TO_TOP_PRE_POSITION_VIEWPORTS) / metrics.rowStridePx)
                .roundToInt()
                .coerceAtLeast(SCROLL_TO_TOP_MIN_KEEP_GRID_ROWS)
            val alignedIndex = (leadingOffset + keepRows * metrics.slotsPerLine)
                .coerceAtMost((firstVisibleItemIndex - metrics.slotsPerLine).coerceAtLeast(leadingOffset))
            if (alignedIndex > leadingOffset && alignedIndex < firstVisibleItemIndex) {
                scrollToItem(alignedIndex, 0)
                frameTracker.syncAfterJump()
            }
        }

        animateSpringToTop(
            remainingDistanceProvider = { estimateDistanceToTopPx(hasZeroHeightTopAnchor) },
            isAtTopProvider = { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 },
            initialVelocityPxPerSec = initialVelocity,
            frameTracker = frameTracker,
            onRemainingDistancePx = onRemainingDistancePx,
        )
    }
}

private suspend inline fun runScrollToTopWithGuard(
    isAtTop: () -> Boolean,
    jumpToTop: suspend () -> Unit,
    onRemainingDistancePx: (Float) -> Unit,
    runSmooth: suspend () -> Unit,
) {
    if (isAtTop()) {
        onRemainingDistancePx(0f)
        return
    }
    val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (motionScale == 0f) {
        jumpToTop()
        onRemainingDistancePx(0f)
        return
    }
    runSmooth()
}

private class GridRowMetrics(
    val slotsPerLine: Int,
    val rowStridePx: Float,
    val mainAxisItemSpacing: Int,
)

private class FrameDeltaTracker {
    private var lastFrameNanos: Long = 0L

    suspend fun awaitDeltaSec(): Float = withFrameNanos { frameNanos ->
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameNanos
            0f
        } else {
            val deltaSec = ((frameNanos - lastFrameNanos) / NANOS_PER_SECOND)
                .coerceIn(0f, SCROLL_TO_TOP_MAX_FRAME_DT_SEC)
            lastFrameNanos = frameNanos
            deltaSec
        }
    }

    suspend fun syncAfterJump() {
        withFrameNanos { frameNanos ->
            lastFrameNanos = frameNanos
        }
    }
}

private fun LazyListState.resolveAverageItemStridePx(): Float {
    val layout = layoutInfo
    val nonEmpty = layout.visibleItemsInfo.filter { it.size > 0 }
    if (nonEmpty.isEmpty()) return SCROLL_TO_TOP_DEFAULT_LIST_STRIDE_PX
    return (nonEmpty.sumOf { it.size }.toFloat() / nonEmpty.size + layout.mainAxisItemSpacing).coerceAtLeast(1f)
}

private fun LazyListState.estimateDistanceToTopPx(topAnchorHeightPx: Float?): Float {
    if (firstVisibleItemIndex == 0) {
        return firstVisibleItemScrollOffset.toFloat()
    }
    val layout = layoutInfo
    val itemZero = layout.visibleItemsInfo.firstOrNull { it.index == 0 }
    if (itemZero != null) {
        return (-itemZero.offset).coerceAtLeast(0).toFloat()
    }
    val avgStride = resolveAverageItemStridePx()
    return if (topAnchorHeightPx != null) {
        (firstVisibleItemIndex - 1) * avgStride + topAnchorHeightPx + layout.mainAxisItemSpacing + firstVisibleItemScrollOffset
    } else {
        firstVisibleItemIndex * avgStride + firstVisibleItemScrollOffset
    }
}

private fun LazyGridState.resolveGridRowMetrics(): GridRowMetrics {
    val layout = layoutInfo
    val visibleRows = layout.visibleItemsInfo
        .filter { it.row >= 0 && it.size.height > 0 }
        .groupBy { it.row }
    val slotsPerLine = visibleRows.values.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
    val avgRowHeight = if (visibleRows.isNotEmpty()) {
        visibleRows.values.map { rowItems -> rowItems.maxOf { it.size.height } }.average().toFloat()
    } else {
        SCROLL_TO_TOP_DEFAULT_GRID_ROW_HEIGHT_PX
    }
    val spacing = layout.mainAxisItemSpacing
    return GridRowMetrics(
        slotsPerLine = slotsPerLine,
        rowStridePx = (avgRowHeight + spacing).coerceAtLeast(1f),
        mainAxisItemSpacing = spacing,
    )
}

private fun LazyGridState.estimateDistanceToTopPx(hasZeroHeightTopAnchor: Boolean): Float {
    if (firstVisibleItemIndex == 0) {
        return firstVisibleItemScrollOffset.toFloat()
    }
    val visibleItems = layoutInfo.visibleItemsInfo
    val itemZero = visibleItems.firstOrNull { it.index == 0 }
    if (itemZero != null) {
        return (-itemZero.offset.y).coerceAtLeast(0).toFloat()
    }
    val metrics = resolveGridRowMetrics()
    if (visibleItems.isEmpty()) {
        return firstVisibleItemIndex * metrics.rowStridePx + firstVisibleItemScrollOffset
    }
    val firstRowItem = visibleItems.firstOrNull { it.index == firstVisibleItemIndex } ?: visibleItems.first()
    val firstRow = firstRowItem.row.coerceAtLeast(1)
    return if (hasZeroHeightTopAnchor) {
        (firstRow - 1) * metrics.rowStridePx + metrics.mainAxisItemSpacing + firstVisibleItemScrollOffset
    } else {
        firstRow * metrics.rowStridePx + firstVisibleItemScrollOffset
    }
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
        while (elapsed < SCROLL_TO_TOP_LAUNCH_DURATION_SEC) {
            val dt = frameTracker.awaitDeltaSec()
            if (dt <= 0f) continue
            elapsed = (elapsed + dt).coerceAtMost(SCROLL_TO_TOP_LAUNCH_DURATION_SEC)
            val fraction = elapsed / SCROLL_TO_TOP_LAUNCH_DURATION_SEC
            val currentPos = targetDistance * fraction * fraction
            val step = currentPos - previousPos
            previousPos = currentPos
            if (step > 0f) {
                val consumed = scrollBy(-step)
                endVelocity = consumed / dt
                if (abs(consumed) < SCROLL_TO_TOP_CONSUMED_EPSILON_PX) break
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
    initialVelocityPxPerSec: Float,
    frameTracker: FrameDeltaTracker,
    onRemainingDistancePx: (Float) -> Unit,
) {
    scroll(MutatePriority.Default) {
        val stiffness = SCROLL_TO_TOP_SPRING_OMEGA * SCROLL_TO_TOP_SPRING_OMEGA
        val damping = 2f * SCROLL_TO_TOP_SPRING_OMEGA
        var velocity = initialVelocityPxPerSec.coerceAtMost(0f)

        while (!isAtTopProvider()) {
            val remaining = remainingDistanceProvider()
            if (remaining <= 1f) {
                if (remaining > 0f) scrollBy(-remaining.coerceAtLeast(1f))
                break
            }
            val dt = frameTracker.awaitDeltaSec()
            if (dt <= 0f) continue

            val acceleration = -stiffness * remaining - damping * velocity
            velocity = (velocity + acceleration * dt).coerceAtMost(0f)
            val stepPx = (-velocity * dt)
                .coerceAtLeast(minOf(remaining, SCROLL_TO_TOP_MIN_LANDING_STEP_PX))
                .coerceAtMost(remaining)
            val consumed = scrollBy(-stepPx)
            onRemainingDistancePx(remainingDistanceProvider())
            if (abs(consumed) < SCROLL_TO_TOP_CONSUMED_EPSILON_PX) break
        }
    }
    if (isAtTopProvider()) {
        onRemainingDistancePx(0f)
    }
}

// endregion

@Preview(name = "Floating Dock - Light", showBackground = true)
@Composable
private fun FloatingDockPreview() {
    AperireTheme {
        var selectedIndex by remember { mutableIntStateOf(0) }
        Box(modifier = Modifier.padding(16.dp)) {
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    ExpressiveDockTabItem(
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
                    ExpressiveDockTabItem(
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
                    ExpressiveDockTabItem(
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

@Preview(name = "Floating Dock - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FloatingDockDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var selectedIndex by remember { mutableIntStateOf(1) }
        Box(modifier = Modifier.padding(16.dp)) {
            FloatingDockSurface {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    ExpressiveDockTabItem(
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
                    ExpressiveDockTabItem(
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
                }
            }
        }
    }
}
