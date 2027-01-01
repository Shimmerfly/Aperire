package com.dollchestra.aperire.ui.library

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerId
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfDragSelectionTest {

    private fun testBook(id: Long, title: String = "Book $id") = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        totalChapters = 3,
        source = BookSource(
            bookId = id,
            localFileUri = "/sandbox/book_$id.epub",
            fileSize = 1024L,
            format = "epub",
            charset = "UTF-8",
        ),
    )

    private fun testGroup(key: String, vararg ids: Long): BookshelfDisplayItem.Group {
        val books = ids.map { testBook(it) }
        return BookshelfDisplayItem.Group(
            BookGroup(
                type = BookshelfGroupBy.Author,
                key = key,
                name = key,
                books = books,
            )
        )
    }

    @Test
    fun computeDragRangeSelection_addMode_supportsForwardBacktrackAndReverseAcrossAnchor() {
        val items = (1L..6L).map { BookshelfDisplayItem.SingleBook(testBook(it)) }
        val base = setOf(1L, 5L)

        // 从索引 1（Book 2）向前拖到索引 4（Book 5）
        val forward = computeDragRangeSelection(
            items = items,
            anchorIndex = 1,
            targetIndex = 4,
            baseSelection = base,
            mode = BookshelfDragSelectionMode.Add,
        )
        assertEquals(setOf(1L, 2L, 3L, 4L, 5L), forward)

        // 回退到索引 2（Book 3）：Book 4 撤销选中，原本已选的 Book 5 保持选中
        val backtracked = computeDragRangeSelection(
            items = items,
            anchorIndex = 1,
            targetIndex = 2,
            baseSelection = base,
            mode = BookshelfDragSelectionMode.Add,
        )
        assertEquals(setOf(1L, 2L, 3L, 5L), backtracked)

        // 越过起点反向拖到索引 0（Book 1）
        val reversed = computeDragRangeSelection(
            items = items,
            anchorIndex = 1,
            targetIndex = 0,
            baseSelection = base,
            mode = BookshelfDragSelectionMode.Add,
        )
        assertEquals(setOf(1L, 2L, 5L), reversed)
    }

    @Test
    fun computeDragRangeSelection_removeMode_deselectsRangeAndRestoresOnBacktrack() {
        val items = (1L..5L).map { BookshelfDisplayItem.SingleBook(testBook(it)) }
        val base = setOf(1L, 2L, 3L, 4L, 5L)

        assertEquals(
            BookshelfDragSelectionMode.Remove,
            resolveDragSelectionMode(items[1], base),
        )

        val removed = computeDragRangeSelection(
            items = items,
            anchorIndex = 1,
            targetIndex = 3,
            baseSelection = base,
            mode = BookshelfDragSelectionMode.Remove,
        )
        assertEquals(setOf(1L, 5L), removed)

        val restored = computeDragRangeSelection(
            items = items,
            anchorIndex = 1,
            targetIndex = 2,
            baseSelection = base,
            mode = BookshelfDragSelectionMode.Remove,
        )
        assertEquals(setOf(1L, 4L, 5L), restored)
    }

    @Test
    fun computeDragRangeSelection_spansSectionHeadersAndGroups() {
        val section = BookshelfDisplayItem.SectionHeader(
            key = "sec",
            subGroupType = BookshelfGroupBy.Author,
            title = "Sec",
            bookCount = 1,
            group = BookGroup(
                type = BookshelfGroupBy.Author,
                key = "sec",
                name = "Sec",
                books = listOf(testBook(1L)),
            ),
        )
        val items = listOf(
            BookshelfDisplayItem.SingleBook(testBook(1L)),
            section,
            testGroup("g1", 2L, 3L),
            BookshelfDisplayItem.SingleBook(testBook(4L)),
        )

        val selected = computeDragRangeSelection(
            items = items,
            anchorIndex = 0,
            targetIndex = 3,
            baseSelection = emptySet(),
            mode = BookshelfDragSelectionMode.Add,
        )
        assertEquals(setOf(1L, 2L, 3L, 4L), selected)

        // 部分选中的分组作为起点时仍应判定为 Add（补全整组）
        assertEquals(
            BookshelfDragSelectionMode.Add,
            resolveDragSelectionMode(items[2], setOf(2L)),
        )
        // 全部选中的分组作为起点时应判定为 Remove
        assertEquals(
            BookshelfDragSelectionMode.Remove,
            resolveDragSelectionMode(items[2], setOf(2L, 3L)),
        )
    }

    @Test
    fun resolveHitDataIndex_handlesExactHitsGapsPartialRowsAndOutOfBounds() {
        // 3 列网格：第 0 行 3 项，第 1 行仅 1 项（非满行）
        val bounds = listOf(
            DragSelectItemBounds(dataIndex = 0, left = 20f, top = 100f, right = 120f, bottom = 250f),
            DragSelectItemBounds(dataIndex = 1, left = 140f, top = 100f, right = 240f, bottom = 250f),
            DragSelectItemBounds(dataIndex = 2, left = 260f, top = 100f, right = 360f, bottom = 250f),
            DragSelectItemBounds(dataIndex = 3, left = 20f, top = 270f, right = 120f, bottom = 420f),
        )

        assertEquals(1, resolveHitDataIndex(180f, 150f, bounds))
        // 落在第 0 行 0/1 项之间的水平间隙，靠近第 1 项
        assertEquals(1, resolveHitDataIndex(135f, 150f, bounds))
        // 落在非满行（第 1 行）右侧空白区域，吸附到该行末项（index 3）
        assertEquals(3, resolveHitDataIndex(310f, 350f, bounds))
        // 超出顶部边界，钳制到顶行最左项（index 0）
        assertEquals(0, resolveHitDataIndex(50f, 10f, bounds))
        // 超出底部边界，钳制到底行末项（index 3）
        assertEquals(3, resolveHitDataIndex(300f, 600f, bounds))
        assertNull(resolveHitDataIndex(50f, 50f, emptyList()))
    }

    @Test
    fun computeEdgeAutoScrollVelocity_acceleratesNearTopAndBottomEdges() {
        val minSpeed = 100f
        val maxSpeed = 1000f

        // 中间区域不滚动
        val middle = computeEdgeAutoScrollVelocity(
            pointerY = 500f,
            containerHeightPx = 1000f,
            topInsetPx = 100f,
            bottomInsetPx = 100f,
            edgeExtensionPx = 50f,
            minSpeedPxPerSec = minSpeed,
            maxSpeedPxPerSec = maxSpeed,
        )
        assertEquals(0f, middle, 0.001f)

        // 顶部热区：越靠近 y=0 向上滚动速度越快（负值）
        val topNearBoundary = computeEdgeAutoScrollVelocity(
            pointerY = 120f,
            containerHeightPx = 1000f,
            topInsetPx = 100f,
            bottomInsetPx = 100f,
            edgeExtensionPx = 50f,
            minSpeedPxPerSec = minSpeed,
            maxSpeedPxPerSec = maxSpeed,
        )
        val topAtEdge = computeEdgeAutoScrollVelocity(
            pointerY = 0f,
            containerHeightPx = 1000f,
            topInsetPx = 100f,
            bottomInsetPx = 100f,
            edgeExtensionPx = 50f,
            minSpeedPxPerSec = minSpeed,
            maxSpeedPxPerSec = maxSpeed,
        )
        assertTrue(topNearBoundary < 0f)
        assertTrue(topAtEdge < topNearBoundary)
        assertEquals(-maxSpeed, topAtEdge, 0.01f)

        // 底部热区：越靠近底部向下滚动速度越快（正值）
        val bottomNearBoundary = computeEdgeAutoScrollVelocity(
            pointerY = 880f,
            containerHeightPx = 1000f,
            topInsetPx = 100f,
            bottomInsetPx = 100f,
            edgeExtensionPx = 50f,
            minSpeedPxPerSec = minSpeed,
            maxSpeedPxPerSec = maxSpeed,
        )
        val bottomAtEdge = computeEdgeAutoScrollVelocity(
            pointerY = 1000f,
            containerHeightPx = 1000f,
            topInsetPx = 100f,
            bottomInsetPx = 100f,
            edgeExtensionPx = 50f,
            minSpeedPxPerSec = minSpeed,
            maxSpeedPxPerSec = maxSpeed,
        )
        assertTrue(bottomNearBoundary > 0f)
        assertTrue(bottomAtEdge > bottomNearBoundary)
        assertEquals(maxSpeed, bottomAtEdge, 0.01f)
    }

    @Test
    fun controller_defersAutoScrollUntilMovedPastSlopAndUpdatesOnCross() {
        val controller = BookshelfDragSelectionController()
        val items = (1L..4L).map { BookshelfDisplayItem.SingleBook(testBook(it)) }
        val bounds = listOf(
            DragSelectItemBounds(0, 0f, 0f, 100f, 100f),
            DragSelectItemBounds(1, 100f, 0f, 200f, 100f),
            DragSelectItemBounds(2, 200f, 0f, 300f, 100f),
            DragSelectItemBounds(3, 0f, 100f, 100f, 200f),
        )
        var selection = emptySet<Long>()
        var dragActive = false
        var crossedCount = 0

        // 无触控指针（例如无障碍语义长按）时，更新选区但不进入悬空拖选态
        val startedWithoutPointer = controller.startFromLongPress(
            anchorIndex = 0,
            items = items,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onDragActiveChange = { dragActive = it },
        )
        assertFalse(startedWithoutPointer)
        assertEquals(setOf(1L), selection)
        assertFalse(dragActive)
        assertFalse(controller.isActive)

        // 正常触控长按：从空选重新开始
        selection = emptySet()
        controller.activePointerId = PointerId(7L)
        controller.latestPointerPosition = Offset(50f, 50f)
        val started = controller.startFromLongPress(
            anchorIndex = 0,
            items = items,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onDragActiveChange = { dragActive = it },
        )
        assertTrue(started)
        assertTrue(dragActive)
        assertTrue(controller.isActive)
        assertFalse(controller.isAutoScrollEligible)
        assertEquals(setOf(1L), selection)

        // 轻微抖动未超过 slop，不解锁自动滚动
        controller.updatePointer(
            position = Offset(53f, 52f),
            dragActivationSlopPx = 12f,
            items = items,
            visibleBounds = bounds,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onItemCross = { crossedCount++ },
        )
        assertFalse(controller.isAutoScrollEligible)
        assertEquals(0, crossedCount)

        // 滑动到索引 2：解锁自动滚动、选中 1..3 并触发触觉回调
        controller.updatePointer(
            position = Offset(250f, 50f),
            dragActivationSlopPx = 12f,
            items = items,
            visibleBounds = bounds,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onItemCross = { crossedCount++ },
        )
        assertTrue(controller.isAutoScrollEligible)
        assertEquals(setOf(1L, 2L, 3L), selection)
        assertEquals(1, crossedCount)

        // 结束会话
        controller.finish { dragActive = it }
        assertFalse(dragActive)
        assertFalse(controller.isActive)
        assertFalse(controller.isAutoScrolling)
    }

    @Test
    fun controller_togglesAutoScrollingFlagAndStopsCleanlyAtBoundary() {
        val controller = BookshelfDragSelectionController()
        val items = (1L..4L).map { BookshelfDisplayItem.SingleBook(testBook(it)) }
        val bounds = listOf(
            DragSelectItemBounds(0, 0f, 0f, 100f, 100f),
            DragSelectItemBounds(1, 0f, 100f, 100f, 200f),
        )
        var selection = emptySet<Long>()
        controller.activePointerId = PointerId(9L)
        controller.latestPointerPosition = Offset(50f, 50f)
        controller.startFromLongPress(
            anchorIndex = 0,
            items = items,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onDragActiveChange = {},
        )
        assertFalse(controller.isAutoScrolling)

        // 超过 slop 进入底部边缘热区：开启自动滚动
        controller.updatePointer(
            position = Offset(50f, 180f),
            dragActivationSlopPx = 12f,
            items = items,
            visibleBounds = bounds,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onItemCross = {},
            computeAutoScrollVelocity = { 480f },
        )
        assertTrue(controller.isAutoScrolling)
        assertEquals(480f, controller.currentAutoScrollVelocityPxPerSec, 0.01f)

        // 模拟撞到列表尽头停滚后，手指回到热区外再进入仍能正常恢复
        controller.stopAutoScroll()
        assertFalse(controller.isAutoScrolling)
        assertEquals(0f, controller.currentAutoScrollVelocityPxPerSec, 0.01f)

        controller.updatePointer(
            position = Offset(50f, 190f),
            dragActivationSlopPx = 12f,
            items = items,
            visibleBounds = bounds,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onItemCross = {},
            computeAutoScrollVelocity = { -320f },
        )
        assertTrue(controller.isAutoScrolling)
        assertEquals(-320f, controller.currentAutoScrollVelocityPxPerSec, 0.01f)
    }

    @Test
    fun controller_ignoresLayoutShiftUnderStationaryFingerBeforeSlop() {
        val controller = BookshelfDragSelectionController()
        val items = (1L..6L).map { BookshelfDisplayItem.SingleBook(testBook(it)) }
        var selection = emptySet<Long>()
        var crossedCount = 0

        controller.activePointerId = PointerId(11L)
        controller.latestPointerPosition = Offset(50f, 150f)
        controller.startFromLongPress(
            anchorIndex = 0,
            items = items,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onDragActiveChange = {},
        )
        assertEquals(setOf(1L), selection)

        // Simulate top bar collapsing on selection entry: items shift upward so index 3 now sits under the stationary finger.
        val shiftedBounds = listOf(
            DragSelectItemBounds(0, 0f, 20f, 100f, 110f),
            DragSelectItemBounds(1, 100f, 20f, 200f, 110f),
            DragSelectItemBounds(2, 200f, 20f, 300f, 110f),
            DragSelectItemBounds(3, 0f, 115f, 100f, 205f),
        )
        controller.updatePointer(
            position = Offset(51f, 151f),
            dragActivationSlopPx = 12f,
            items = items,
            visibleBounds = shiftedBounds,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onItemCross = { crossedCount++ },
        )
        assertEquals(setOf(1L), selection)
        assertFalse(controller.isAutoScrollEligible)
        assertEquals(0, crossedCount)

        // Once the user intentionally drags past touch slop, range selection engages normally.
        controller.updatePointer(
            position = Offset(50f, 175f),
            dragActivationSlopPx = 12f,
            items = items,
            visibleBounds = shiftedBounds,
            currentSelection = selection,
            onSelectionChange = { selection = it },
            onItemCross = { crossedCount++ },
        )
        assertEquals(setOf(1L, 2L, 3L, 4L), selection)
        assertTrue(controller.isAutoScrollEligible)
        assertEquals(1, crossedCount)
    }
}
