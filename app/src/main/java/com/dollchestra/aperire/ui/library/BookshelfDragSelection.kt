package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private const val DRAG_SELECT_HEADER_ITEM_COUNT = 1
private val DRAG_SELECT_EDGE_EXTENSION = 48.dp
private const val DRAG_SELECT_MAX_EDGE_ZONE_FRACTION = 0.28f
private val DRAG_SELECT_MIN_AUTO_SCROLL_SPEED = 140.dp
private val DRAG_SELECT_MAX_AUTO_SCROLL_SPEED = 1200.dp
private const val DRAG_SELECT_MAX_FRAME_DT_SEC = 0.05f
private const val DRAG_SELECT_MIN_SCROLL_CONSUMED_PX = 0.5f
private const val DRAG_SELECT_AUTO_SCROLL_SLOP_RATIO = 0.6f
private const val DRAG_SELECT_ROW_TOLERANCE_PX = 1f

internal enum class BookshelfDragSelectionMode {
    Add,
    Remove,
}

internal data class DragSelectItemBounds(
    val dataIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

internal class DragSelectionSession(
    val anchorIndex: Int,
    var currentIndex: Int,
    val baseSelection: Set<Long>,
    val mode: BookshelfDragSelectionMode,
    val anchorPointerId: PointerId,
    val startPointerPosition: Offset,
    var hasMovedPastSlop: Boolean = false,
)

@Stable
internal class BookshelfDragSelectionController {
    // 仅将低频布尔开关暴露为 Compose State，高频坐标、当前命中项与边缘滚速保持普通字段以阻断 120Hz 重组。
    var isActive by mutableStateOf(false)
        private set

    var isAutoScrolling by mutableStateOf(false)
        private set

    var activePointerId: PointerId? = null
        internal set

    var latestPointerPosition: Offset = Offset.Zero
        internal set

    var containerSize: IntSize = IntSize.Zero
        internal set

    private var session: DragSelectionSession? = null
    private var autoScrollVelocityPxPerSec: Float = 0f

    private var hostItems: List<BookshelfDisplayItem> = emptyList()
    private var hostSelectionProvider: () -> Set<Long> = { emptySet() }
    private var hostUsesGrid: Boolean = true
    private var hostGridState: LazyGridState? = null
    private var hostListState: LazyListState? = null
    private var hostLeftPaddingPx: Float = 0f
    private var hostViewportTopInsetPx: Float = 0f
    private var hostViewportBottomInsetPx: Float = 0f
    private var hostEdgeExtensionPx: Float = 0f
    private var hostMinSpeedPxPerSec: Float = 0f
    private var hostMaxSpeedPxPerSec: Float = 0f
    private var hostOnSelectionChange: ((Set<Long>) -> Unit)? = null
    private var hostOnDragActiveChange: (Boolean) -> Unit = {}
    private var hostOnItemCross: () -> Unit = {}

    val isAutoScrollEligible: Boolean
        get() = session?.hasMovedPastSlop == true

    internal val activeScrollable: ScrollableState?
        get() = if (hostUsesGrid) hostGridState else hostListState

    internal val currentAutoScrollVelocityPxPerSec: Float
        get() = autoScrollVelocityPxPerSec

    fun bindHost(
        items: List<BookshelfDisplayItem>,
        selectionProvider: () -> Set<Long>,
        usesGridContainer: Boolean,
        gridState: LazyGridState,
        listState: LazyListState,
        leftPaddingPx: Float,
        viewportTopInsetPx: Float,
        viewportBottomInsetPx: Float,
        edgeExtensionPx: Float,
        minSpeedPxPerSec: Float,
        maxSpeedPxPerSec: Float,
        onSelectionChange: (Set<Long>) -> Unit,
        onDragActiveChange: (Boolean) -> Unit,
        onItemCross: () -> Unit,
    ) {
        hostItems = items
        hostSelectionProvider = selectionProvider
        hostUsesGrid = usesGridContainer
        hostGridState = gridState
        hostListState = listState
        hostLeftPaddingPx = leftPaddingPx
        hostViewportTopInsetPx = viewportTopInsetPx
        hostViewportBottomInsetPx = viewportBottomInsetPx
        hostEdgeExtensionPx = edgeExtensionPx
        hostMinSpeedPxPerSec = minSpeedPxPerSec
        hostMaxSpeedPxPerSec = maxSpeedPxPerSec
        hostOnSelectionChange = onSelectionChange
        hostOnDragActiveChange = onDragActiveChange
        hostOnItemCross = onItemCross
    }

    fun startFromHostLongPress(itemId: String): Boolean {
        val onSelectionChange = hostOnSelectionChange ?: return false
        val anchorIndex = hostItems.indexOfFirst { it.id == itemId }
        if (anchorIndex < 0) return false
        return startFromLongPress(
            anchorIndex = anchorIndex,
            items = hostItems,
            currentSelection = hostSelectionProvider(),
            onSelectionChange = onSelectionChange,
            onDragActiveChange = hostOnDragActiveChange,
        )
    }

    fun startFromLongPress(
        anchorIndex: Int,
        items: List<BookshelfDisplayItem>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onDragActiveChange: (Boolean) -> Unit,
    ): Boolean {
        val anchorItem = items.getOrNull(anchorIndex) ?: return false
        val anchorBookIds = extractDisplayItemBookIds(anchorItem)
        if (anchorBookIds.isEmpty()) return false

        val mode = resolveDragSelectionMode(anchorItem, currentSelection)
        val initialSelection = computeDragRangeSelection(
            items = items,
            anchorIndex = anchorIndex,
            targetIndex = anchorIndex,
            baseSelection = currentSelection,
            mode = mode,
        )
        onSelectionChange(initialSelection)

        val pointerId = activePointerId ?: return false
        session = DragSelectionSession(
            anchorIndex = anchorIndex,
            currentIndex = anchorIndex,
            baseSelection = currentSelection,
            mode = mode,
            anchorPointerId = pointerId,
            startPointerPosition = latestPointerPosition,
            hasMovedPastSlop = false,
        )
        autoScrollVelocityPxPerSec = 0f
        isAutoScrolling = false
        isActive = true
        onDragActiveChange(true)
        return true
    }

    fun updatePointer(
        position: Offset,
        dragActivationSlopPx: Float,
        items: List<BookshelfDisplayItem>,
        visibleBounds: List<DragSelectItemBounds>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onItemCross: () -> Unit,
        computeAutoScrollVelocity: (Float) -> Float = { 0f },
    ) {
        val hitIndex = resolveHitDataIndex(
            pointerX = position.x,
            pointerY = position.y,
            visibleItems = visibleBounds,
        )
        applyPointerUpdate(
            position = position,
            dragActivationSlopPx = dragActivationSlopPx,
            hitIndex = hitIndex,
            items = items,
            currentSelection = currentSelection,
            onSelectionChange = onSelectionChange,
            onItemCross = onItemCross,
            velocity = computeAutoScrollVelocity(position.y),
            scrollable = null,
        )
    }

    internal fun handlePointerEvent(
        event: PointerEvent,
        dragActivationSlopPx: Float,
    ) {
        val activeSession = session
        if (activeSession == null) {
            trackIdlePointer(event)
            return
        }

        // 激活态下在 Initial 阶段消费全部指针，避免列表滚动、分类横滑与下拉刷新抢占连选手势。
        val anchorChange = event.changes.firstOrNull { it.id == activeSession.anchorPointerId }
        for (change in event.changes) {
            change.consume()
        }
        if (anchorChange == null || !anchorChange.pressed) {
            activePointerId = null
            finish()
            return
        }

        val onSelectionChange = hostOnSelectionChange ?: return
        val position = anchorChange.position
        val hitIndex = resolveHostHitDataIndex(position.x, position.y)
        val velocity = computeEdgeAutoScrollVelocity(
            pointerY = position.y,
            containerHeightPx = containerSize.height.toFloat(),
            topInsetPx = hostViewportTopInsetPx,
            bottomInsetPx = hostViewportBottomInsetPx,
            edgeExtensionPx = hostEdgeExtensionPx,
            minSpeedPxPerSec = hostMinSpeedPxPerSec,
            maxSpeedPxPerSec = hostMaxSpeedPxPerSec,
        )
        applyPointerUpdate(
            position = position,
            dragActivationSlopPx = dragActivationSlopPx,
            hitIndex = hitIndex,
            items = hostItems,
            currentSelection = hostSelectionProvider(),
            onSelectionChange = onSelectionChange,
            onItemCross = hostOnItemCross,
            velocity = velocity,
            scrollable = activeScrollable,
        )
    }

    internal fun refreshHostSelectionAfterScroll() {
        val active = session ?: return
        val items = hostItems
        val onSelectionChange = hostOnSelectionChange ?: return
        if (items.isEmpty()) return
        val hitIndex = resolveHostHitDataIndex(latestPointerPosition.x, latestPointerPosition.y) ?: return
        val targetIndex = hitIndex.coerceIn(0, items.lastIndex)
        if (targetIndex == active.currentIndex) return

        active.currentIndex = targetIndex
        applyRangeSelection(
            active = active,
            targetIndex = targetIndex,
            items = items,
            currentSelection = hostSelectionProvider(),
            onSelectionChange = onSelectionChange,
            onItemCross = hostOnItemCross,
        )
    }

    internal fun stopAutoScroll() {
        autoScrollVelocityPxPerSec = 0f
        isAutoScrolling = false
    }

    fun finish(onDragActiveChange: (Boolean) -> Unit = hostOnDragActiveChange) {
        autoScrollVelocityPxPerSec = 0f
        isAutoScrolling = false
        if (session != null) {
            session = null
            isActive = false
            onDragActiveChange(false)
        }
    }

    private fun applyPointerUpdate(
        position: Offset,
        dragActivationSlopPx: Float,
        hitIndex: Int?,
        items: List<BookshelfDisplayItem>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onItemCross: () -> Unit,
        velocity: Float,
        scrollable: ScrollableState?,
    ) {
        val active = session ?: return
        latestPointerPosition = position

        if (!active.hasMovedPastSlop) {
            val delta = position - active.startPointerPosition
            if (delta.getDistanceSquared() < dragActivationSlopPx * dragActivationSlopPx) {
                // Entering selection mode collapses the top bar and shifts grid content upward under a stationary finger;
                // require real pointer travel past touch slop before extending the drag-selection range.
                autoScrollVelocityPxPerSec = 0f
                isAutoScrolling = false
                return
            }
            active.hasMovedPastSlop = true
        }

        val targetIndex = hitIndex?.coerceIn(0, items.lastIndex.coerceAtLeast(0)) ?: active.currentIndex
        autoScrollVelocityPxPerSec = velocity
        isAutoScrolling = velocity != 0f &&
            (scrollable == null || scrollable.canScrollInVelocityDirection(velocity))

        if (targetIndex != active.currentIndex && items.isNotEmpty()) {
            active.currentIndex = targetIndex
            applyRangeSelection(
                active = active,
                targetIndex = targetIndex,
                items = items,
                currentSelection = currentSelection,
                onSelectionChange = onSelectionChange,
                onItemCross = onItemCross,
            )
        }
    }

    private fun applyRangeSelection(
        active: DragSelectionSession,
        targetIndex: Int,
        items: List<BookshelfDisplayItem>,
        currentSelection: Set<Long>,
        onSelectionChange: (Set<Long>) -> Unit,
        onItemCross: () -> Unit,
    ) {
        val nextSelection = computeDragRangeSelection(
            items = items,
            anchorIndex = active.anchorIndex.coerceIn(0, items.lastIndex),
            targetIndex = targetIndex,
            baseSelection = active.baseSelection,
            mode = active.mode,
        )
        if (nextSelection != currentSelection) {
            onSelectionChange(nextSelection)
            onItemCross()
        }
    }

    private fun trackIdlePointer(event: PointerEvent) {
        val tracked = activePointerId?.let { id ->
            event.changes.firstOrNull { it.id == id }
        }
        if (tracked != null) {
            latestPointerPosition = tracked.position
            if (!tracked.pressed) {
                activePointerId = null
            }
        } else {
            val firstPressed = event.changes.firstOrNull { it.pressed }
            activePointerId = firstPressed?.id
            if (firstPressed != null) {
                latestPointerPosition = firstPressed.position
            }
        }
    }

    private fun resolveHostHitDataIndex(pointerX: Float, pointerY: Float): Int? =
        if (hostUsesGrid) {
            hostGridState?.let {
                resolveHitGridDataIndex(
                    gridState = it,
                    leftContentPaddingPx = hostLeftPaddingPx,
                    pointerX = pointerX,
                    pointerY = pointerY,
                )
            }
        } else {
            hostListState?.let {
                resolveHitListDataIndex(
                    listState = it,
                    pointerY = pointerY,
                )
            }
        }
}

@Composable
internal fun rememberBookshelfDragSelectionController(
    enabled: Boolean,
    items: List<BookshelfDisplayItem>,
    selectionProvider: () -> Set<Long>,
    usesGridContainer: Boolean,
    gridState: LazyGridState,
    listState: LazyListState,
    containerContentPadding: PaddingValues,
    viewportTopInsetPx: Float,
    viewportBottomInsetPx: Float,
    onSelectionChange: (Set<Long>) -> Unit,
    onDragActiveChange: (Boolean) -> Unit,
    onItemCross: () -> Unit,
): BookshelfDragSelectionController {
    val controller = remember { BookshelfDragSelectionController() }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val leftPaddingPx = with(density) {
        containerContentPadding.calculateLeftPadding(layoutDirection).toPx()
    }
    val edgeExtensionPx = with(density) { DRAG_SELECT_EDGE_EXTENSION.toPx() }
    val minSpeedPxPerSec = with(density) { DRAG_SELECT_MIN_AUTO_SCROLL_SPEED.toPx() }
    val maxSpeedPxPerSec = with(density) { DRAG_SELECT_MAX_AUTO_SCROLL_SPEED.toPx() }

    controller.bindHost(
        items = items,
        selectionProvider = selectionProvider,
        usesGridContainer = usesGridContainer,
        gridState = gridState,
        listState = listState,
        leftPaddingPx = leftPaddingPx,
        viewportTopInsetPx = viewportTopInsetPx,
        viewportBottomInsetPx = viewportBottomInsetPx,
        edgeExtensionPx = edgeExtensionPx,
        minSpeedPxPerSec = minSpeedPxPerSec,
        maxSpeedPxPerSec = maxSpeedPxPerSec,
        onSelectionChange = onSelectionChange,
        onDragActiveChange = onDragActiveChange,
        onItemCross = onItemCross,
    )

    DisposableEffect(controller) {
        onDispose { controller.finish() }
    }

    LaunchedEffect(controller, enabled, items.isEmpty()) {
        if (!enabled || items.isEmpty()) {
            controller.finish()
        }
    }

    LaunchedEffect(controller, controller.isAutoScrolling, usesGridContainer, gridState, listState) {
        if (!controller.isAutoScrolling) return@LaunchedEffect
        val scrollable = controller.activeScrollable ?: return@LaunchedEffect
        runDragSelectAutoScrollLoop(controller, scrollable)
    }

    return controller
}

internal fun Modifier.bookshelfDragSelect(
    controller: BookshelfDragSelectionController,
    enabled: Boolean,
): Modifier = if (!enabled) {
    this
} else {
    this
        .onSizeChanged { controller.containerSize = it }
        .pointerInput(controller) {
            val dragActivationSlopPx = viewConfiguration.touchSlop * DRAG_SELECT_AUTO_SCROLL_SLOP_RATIO
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    controller.handlePointerEvent(event, dragActivationSlopPx)
                }
            }
        }
}

private suspend fun runDragSelectAutoScrollLoop(
    controller: BookshelfDragSelectionController,
    scrollable: ScrollableState,
) {
    var lastFrameNanos = 0L
    while (controller.isAutoScrolling) {
        val frameNanos = withFrameNanos { it }
        val dtSec = if (lastFrameNanos == 0L) {
            0f
        } else {
            ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                .coerceIn(0f, DRAG_SELECT_MAX_FRAME_DT_SEC)
        }
        lastFrameNanos = frameNanos
        val velocity = controller.currentAutoScrollVelocityPxPerSec
        if (velocity == 0f || !scrollable.canScrollInVelocityDirection(velocity)) {
            controller.stopAutoScroll()
            break
        }
        if (dtSec > 0f) {
            val consumed = scrollable.scrollBy(velocity * dtSec)
            if (abs(consumed) >= DRAG_SELECT_MIN_SCROLL_CONSUMED_PX) {
                controller.refreshHostSelectionAfterScroll()
            }
        }
    }
}

private fun ScrollableState.canScrollInVelocityDirection(velocityPxPerSec: Float): Boolean =
    (velocityPxPerSec < 0f && canScrollBackward) || (velocityPxPerSec > 0f && canScrollForward)

internal fun extractDisplayItemBookIds(item: BookshelfDisplayItem): Set<Long> = when (item) {
    is BookshelfDisplayItem.SingleBook -> setOf(item.book.id)
    is BookshelfDisplayItem.Group -> item.group.books.mapTo(HashSet(item.group.books.size)) { it.id }
    is BookshelfDisplayItem.SectionHeader -> emptySet()
}

internal fun resolveDragSelectionMode(
    anchorItem: BookshelfDisplayItem,
    currentSelection: Set<Long>,
): BookshelfDragSelectionMode {
    val anchorBookIds = extractDisplayItemBookIds(anchorItem)
    if (anchorBookIds.isEmpty()) return BookshelfDragSelectionMode.Add
    return if (anchorBookIds.all { it in currentSelection }) {
        BookshelfDragSelectionMode.Remove
    } else {
        BookshelfDragSelectionMode.Add
    }
}

internal fun computeDragRangeSelection(
    items: List<BookshelfDisplayItem>,
    anchorIndex: Int,
    targetIndex: Int,
    baseSelection: Set<Long>,
    mode: BookshelfDragSelectionMode,
): Set<Long> {
    if (items.isEmpty()) return baseSelection
    val start = min(anchorIndex, targetIndex).coerceIn(0, items.lastIndex)
    val end = max(anchorIndex, targetIndex).coerceIn(0, items.lastIndex)
    val result = LinkedHashSet(baseSelection)
    var changed = false
    for (index in start..end) {
        when (val item = items[index]) {
            is BookshelfDisplayItem.SingleBook -> {
                changed = if (mode == BookshelfDragSelectionMode.Add) {
                    result.add(item.book.id) || changed
                } else {
                    result.remove(item.book.id) || changed
                }
            }
            is BookshelfDisplayItem.Group -> {
                for (book in item.group.books) {
                    changed = if (mode == BookshelfDragSelectionMode.Add) {
                        result.add(book.id) || changed
                    } else {
                        result.remove(book.id) || changed
                    }
                }
            }
            is BookshelfDisplayItem.SectionHeader -> Unit
        }
    }
    return if (changed) result else baseSelection
}

internal fun resolveHitDataIndex(
    pointerX: Float,
    pointerY: Float,
    visibleItems: List<DragSelectItemBounds>,
): Int? = resolveNearest2DHit(
    count = visibleItems.size,
    pointerX = pointerX,
    pointerY = pointerY,
    dataIndexAt = { visibleItems[it].dataIndex },
    leftAt = { visibleItems[it].left },
    topAt = { visibleItems[it].top },
    rightAt = { visibleItems[it].right },
    bottomAt = { visibleItems[it].bottom },
)

private fun resolveHitGridDataIndex(
    gridState: LazyGridState,
    leftContentPaddingPx: Float,
    pointerX: Float,
    pointerY: Float,
): Int? {
    val layoutInfo = gridState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    val beforePadding = layoutInfo.beforeContentPadding.toFloat()
    return resolveNearest2DHit(
        count = visible.size,
        pointerX = pointerX,
        pointerY = pointerY,
        dataIndexAt = { visible[it].index - DRAG_SELECT_HEADER_ITEM_COUNT },
        leftAt = { leftContentPaddingPx + visible[it].offset.x },
        topAt = { beforePadding + visible[it].offset.y },
        rightAt = { leftContentPaddingPx + visible[it].offset.x + visible[it].size.width },
        bottomAt = { beforePadding + visible[it].offset.y + visible[it].size.height },
    )
}

private inline fun resolveNearest2DHit(
    count: Int,
    pointerX: Float,
    pointerY: Float,
    dataIndexAt: (Int) -> Int,
    leftAt: (Int) -> Float,
    topAt: (Int) -> Float,
    rightAt: (Int) -> Float,
    bottomAt: (Int) -> Float,
): Int? {
    if (count == 0) return null

    var minDistY = Float.POSITIVE_INFINITY
    for (i in 0 until count) {
        val dataIndex = dataIndexAt(i)
        if (dataIndex >= 0) {
            val distY = axisDistance(pointerY, topAt(i), bottomAt(i))
            if (distY == 0f && pointerX in leftAt(i)..rightAt(i)) {
                return dataIndex
            }
            if (distY < minDistY) {
                minDistY = distY
            }
        }
    }
    if (!minDistY.isFinite()) return null

    var bestIndex = -1
    var bestDistX = Float.POSITIVE_INFINITY
    var bestCenterDistX = Float.POSITIVE_INFINITY
    val maxRowDistY = minDistY + DRAG_SELECT_ROW_TOLERANCE_PX
    for (i in 0 until count) {
        val dataIndex = dataIndexAt(i)
        if (dataIndex >= 0 && axisDistance(pointerY, topAt(i), bottomAt(i)) <= maxRowDistY) {
            val left = leftAt(i)
            val right = rightAt(i)
            val distX = axisDistance(pointerX, left, right)
            val centerDistX = abs(pointerX - (left + right) * 0.5f)
            if (distX < bestDistX || (distX == bestDistX && centerDistX < bestCenterDistX)) {
                bestIndex = dataIndex
                bestDistX = distX
                bestCenterDistX = centerDistX
            }
        }
    }
    return bestIndex.takeIf { it >= 0 }
}

private fun resolveHitListDataIndex(
    listState: LazyListState,
    pointerY: Float,
): Int? {
    val layoutInfo = listState.layoutInfo
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val beforePadding = layoutInfo.beforeContentPadding.toFloat()

    var bestIndex = -1
    var bestDistY = Float.POSITIVE_INFINITY
    for (i in visible.indices) {
        val info = visible[i]
        val dataIndex = info.index - DRAG_SELECT_HEADER_ITEM_COUNT
        if (dataIndex < 0) continue
        val top = beforePadding + info.offset
        val bottom = top + info.size
        val distY = axisDistance(pointerY, top, bottom)
        if (distY == 0f) return dataIndex
        if (distY < bestDistY) {
            bestDistY = distY
            bestIndex = dataIndex
        }
    }
    return bestIndex.takeIf { it >= 0 }
}

internal fun computeEdgeAutoScrollVelocity(
    pointerY: Float,
    containerHeightPx: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    edgeExtensionPx: Float,
    minSpeedPxPerSec: Float,
    maxSpeedPxPerSec: Float,
): Float {
    if (containerHeightPx <= 0f) return 0f

    val maxEdgeZonePx = containerHeightPx * DRAG_SELECT_MAX_EDGE_ZONE_FRACTION
    val topThreshold = (topInsetPx + edgeExtensionPx).coerceIn(1f, maxEdgeZonePx)
    val bottomZoneHeight = (bottomInsetPx + edgeExtensionPx).coerceIn(1f, maxEdgeZonePx)
    val bottomThreshold = containerHeightPx - bottomZoneHeight

    if (pointerY < topThreshold) {
        val fraction = ((topThreshold - pointerY) / topThreshold).coerceIn(0f, 1f)
        return -lerp(minSpeedPxPerSec, maxSpeedPxPerSec, fraction.pow(1.5f))
    }
    if (pointerY > bottomThreshold) {
        val fraction = ((pointerY - bottomThreshold) / bottomZoneHeight).coerceIn(0f, 1f)
        return lerp(minSpeedPxPerSec, maxSpeedPxPerSec, fraction.pow(1.5f))
    }
    return 0f
}

private fun axisDistance(value: Float, minBound: Float, maxBound: Float): Float = when {
    value < minBound -> minBound - value
    value > maxBound -> value - maxBound
    else -> 0f
}
