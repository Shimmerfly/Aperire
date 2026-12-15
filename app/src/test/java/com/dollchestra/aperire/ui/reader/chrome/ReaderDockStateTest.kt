package com.dollchestra.aperire.ui.reader.chrome

import android.os.Looper
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.reader.ChromeEvent
import com.dollchestra.aperire.ui.reader.ReaderChromeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class ReaderDockStateTest {

    private class TestFrameClock : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { }
    }

    private lateinit var testScope: CoroutineScope
    private lateinit var frameClock: TestFrameClock

    @Before
    fun setUp() {
        frameClock = TestFrameClock()
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + frameClock)
    }

    @After
    fun tearDown() {
        testScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun testSliderSeekControllerInitialStateIsIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.25f)
        val controller = SliderSeekController(initial)

        assertEquals(SliderSeekState.Idle, controller.state)
        assertEquals(0.25f, controller.state.displayProgress(0.25f), 0.0001f)
    }

    @Test
    fun testSliderSeekControllerDragWithoutDetent() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)

        val triggeredHaptic = controller.onDragValueChange(
            rawProgress = 0.45f,
            breakpoints = floatArrayOf(0f, 0.8f, 1f),
            chapterCount = 2,
            isPanelVisible = true
        )

        assertFalse(triggeredHaptic)
        val state = controller.state
        assertTrue(state is SliderSeekState.Dragging)
        val draggingState = state as SliderSeekState.Dragging
        assertEquals(0.45f, draggingState.progress, 0.01f)
        assertEquals(0.45f, state.displayProgress(0.10f), 0.01f)
    }

    @Test
    fun testSliderSeekControllerMagneticSnapHaptic() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)
        val breakpoints = floatArrayOf(0f, 0.5f, 1.0f)

        val firstSnapHaptic = controller.onDragValueChange(
            rawProgress = 0.501f,
            breakpoints = breakpoints,
            chapterCount = 2,
            isPanelVisible = true
        )
        assertTrue(firstSnapHaptic)
        assertTrue(controller.state is SliderSeekState.Dragging)
        val draggingState = controller.state as SliderSeekState.Dragging
        assertNotNull(draggingState.activeDetent)
        assertTrue(draggingState.activeDetent?.isDetented == true)

        val secondMoveSameDetentHaptic = controller.onDragValueChange(
            rawProgress = 0.502f,
            breakpoints = breakpoints,
            chapterCount = 2,
            isPanelVisible = true
        )
        assertFalse(secondMoveSameDetentHaptic)
    }

    @Test
    fun testSliderSeekControllerDragFinishedCommitsAndEntersPendingSeek() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.65f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )

        val committed = controller.onDragFinished(isPanelVisible = true)
        assertEquals(0.65f, committed ?: 0f, 0.001f)

        val state = controller.state
        assertTrue(state is SliderSeekState.PendingSeek)
        val pending = state as SliderSeekState.PendingSeek
        assertEquals(0.65f, pending.targetProgress, 0.001f)
        assertEquals(1L, pending.generation)
        assertEquals(0.65f, state.displayProgress(0.10f), 0.001f)
    }

    @Test
    fun testSliderSeekControllerDragFinishedWhenPanelInvisibleResetsToIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.10f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.65f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )

        val committed = controller.onDragFinished(isPanelVisible = false)
        assertNull(committed)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerSyncExternalConvergenceWithinTolerance() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.70f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f))
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.71f))
        assertEquals(SliderSeekState.Idle, controller.state)
        assertEquals(0.71f, controller.state.displayProgress(0.71f), 0.001f)
    }

    @Test
    fun testSliderSeekControllerSyncExternalOnChapterChange() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.70f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 2", progressPercent = 0.05f))
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerSyncExternalOnChapterIndexChangeWithSameTitle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "插图", progressPercent = 0.0f, chapterIndex = 0)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 0.01f, 1f),
            chapterCount = 2,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "插图", progressPercent = 0.01f, chapterIndex = 1))
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerSyncExternalOnSubstantialProgressJump() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.syncExternal(ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.90f))
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerWatchdogTimeout() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.onWatchdogTimeout(expiredGeneration = 999L)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.onWatchdogTimeout(expiredGeneration = 1L)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerOnChapterStepResetsToIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        assertTrue(controller.state is SliderSeekState.Dragging)

        controller.onChapterStep()
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testSliderSeekControllerOnVisibilityChangedFalseResetsToIdle() {
        val initial = ExternalSeekSnapshot(chapterTitle = "Chapter 1", progressPercent = 0.20f)
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.50f,
            breakpoints = floatArrayOf(0f, 1f),
            chapterCount = 1,
            isPanelVisible = true
        )
        controller.onDragFinished(isPanelVisible = true)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        controller.onVisibilityChanged(isPanelVisible = false)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testDenseBookHandleGrabLocalScrubAndReturnToSameChapterCancelsCommit() {
        val chapterCount = 500
        val breakpoints = FloatArray(chapterCount + 1) { it.toFloat() / chapterCount.toFloat() }
        val initial = ExternalSeekSnapshot(
            chapterTitle = "第121话",
            progressPercent = breakpoints[120] + 0.001f,
            chapterIndex = 120
        )
        val controller = SliderSeekController(initial)

        // 按偏在手柄附近（在抓取容差内），锚定在当前第 120 话不跳章
        val grabFraction = initial.progressPercent + 0.02f
        val firstHaptic = controller.onDragValueChange(
            rawProgress = grabFraction,
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            isPanelVisible = true
        )
        assertFalse(firstHaptic)
        val firstDragging = controller.state as SliderSeekState.Dragging
        assertNotNull(firstDragging.localWindow)
        assertEquals(120, firstDragging.lastSnappedIndex)
        assertEquals(grabFraction, firstDragging.thumbFraction, 0.0001f)

        // 向右移动 2 格 = 精准前进 2 话并触发触觉反馈
        val step = 1f / com.dollchestra.aperire.domain.reader.ReaderSeekMath.LOCAL_WINDOW_CHAPTERS
        val movedHaptic = controller.onDragValueChange(
            rawProgress = grabFraction + step * 2f,
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            isPanelVisible = true
        )
        assertTrue(movedHaptic)
        val movedDragging = controller.state as SliderSeekState.Dragging
        assertEquals(122, movedDragging.lastSnappedIndex)
        assertEquals(breakpoints[122], movedDragging.progress, 0.0001f)

        // 拉回原话松手：不发跳转，回到 Idle
        controller.onDragValueChange(
            rawProgress = grabFraction,
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            isPanelVisible = true
        )
        val cancelled = controller.onDragFinished(isPanelVisible = true)
        assertNull(cancelled)
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testDenseBookFarTapJumpsDirectlyToTargetChapterStart() {
        val chapterCount = 500
        val breakpoints = FloatArray(chapterCount + 1) { it.toFloat() / chapterCount.toFloat() }
        val initial = ExternalSeekSnapshot(
            chapterTitle = "第51话",
            progressPercent = breakpoints[50],
            chapterIndex = 50
        )
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = 0.80f,
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            isPanelVisible = true
        )
        val committed = controller.onDragFinished(isPanelVisible = true)
        assertNotNull(committed)
        assertEquals(breakpoints[400], committed!!, 0.0001f)
        val pending = controller.state as SliderSeekState.PendingSeek
        assertEquals(400, pending.targetChapterIndex)
    }

    @Test
    fun testDenseBookEdgePushAndChapterTargetConvergence() {
        val chapterCount = 500
        val breakpoints = FloatArray(chapterCount + 1) { it.toFloat() / chapterCount.toFloat() }
        val initial = ExternalSeekSnapshot(
            chapterTitle = "第101话",
            progressPercent = breakpoints[100],
            chapterIndex = 100
        )
        val controller = SliderSeekController(initial)

        controller.onDragValueChange(
            rawProgress = breakpoints[100],
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            isPanelVisible = true
        )
        // 拖至右推边区
        controller.onDragValueChange(
            rawProgress = 0.96f,
            breakpoints = breakpoints,
            chapterCount = chapterCount,
            isPanelVisible = true
        )
        val beforePushChapter = (controller.state as SliderSeekState.Dragging).lastSnappedIndex!!

        // 持续高速推边步进
        var sawHaptic = false
        repeat(6) {
            if (controller.onEdgePushStep(
                    deltaSeconds = 0.08f,
                    holdDurationSeconds = 2.0f,
                    breakpoints = breakpoints,
                    chapterCount = chapterCount,
                    isPanelVisible = true
                )
            ) {
                sawHaptic = true
            }
        }
        val afterPush = controller.state as SliderSeekState.Dragging
        assertTrue(sawHaptic)
        assertTrue(afterPush.isFastScrubbing)
        val targetChapter = requireNotNull(afterPush.lastSnappedIndex)
        assertTrue(targetChapter > beforePushChapter)

        // 松手提交小跨度或中跨度章节跳转：即使全书进度差 < 0.025f，旧章节回传也不会误判收敛
        val committed = controller.onDragFinished(isPanelVisible = true)
        assertEquals(breakpoints[targetChapter], committed!!, 0.0001f)
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        // 仍停在旧章节 100 时保持 PendingSeek
        controller.syncExternal(
            ExternalSeekSnapshot(
                chapterTitle = "第101话",
                progressPercent = breakpoints[100],
                chapterIndex = 100
            )
        )
        assertTrue(controller.state is SliderSeekState.PendingSeek)

        // 目标章节真正到达后收敛回 Idle
        controller.syncExternal(
            ExternalSeekSnapshot(
                chapterTitle = "第${targetChapter + 1}话",
                progressPercent = breakpoints[targetChapter],
                chapterIndex = targetChapter
            )
        )
        assertEquals(SliderSeekState.Idle, controller.state)
    }

    @Test
    fun testDockReorderStateInitialPhaseIsIdle() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings, ReaderDockAction.ThemeMode)
        val state = DockReorderState(actions, testScope)

        assertEquals(ReorderPhase.Idle, state.phase)
        assertTrue(state.phase.isIdle)
        assertFalse(state.isDragging)
        assertFalse(state.isSettling)
        assertNull(state.draggingAction)
        assertEquals(actions, state.order)
    }

    @Test
    fun testDockReorderStateStartDragAndDragReorder() {
        val actions = listOf(
            ReaderDockAction.Toc,
            ReaderDockAction.Settings,
            ReaderDockAction.ThemeMode,
            ReaderDockAction.AutoTurn
        )
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        assertEquals(ReorderPhase.Dragging(ReaderDockAction.Toc), state.phase)
        assertTrue(state.isDragging)
        assertEquals(ReaderDockAction.Toc, state.draggingAction)

        state.drag(Offset(120f, 0f))
        assertEquals(
            listOf(
                ReaderDockAction.Settings,
                ReaderDockAction.Toc,
                ReaderDockAction.ThemeMode,
                ReaderDockAction.AutoTurn
            ),
            state.order
        )
    }

    @Test
    fun testDockReorderStateEndDragTransitionsToSettling() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        var committedOrder: List<ReaderDockAction>? = null
        state.onCommit = { committedOrder = it }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        state.endDrag()

        assertEquals(ReorderPhase.Settling(ReaderDockAction.Toc), state.phase)
        assertTrue(state.isSettling)
        assertEquals(ReaderDockAction.Toc, state.draggingAction)
        assertEquals(actions, committedOrder)
        assertTrue(state.isSettlingJobActive)
    }

    @Test
    fun testDockReorderStateCancelOrFinishDragFromSettlingCancelsJobAndResetsToIdle() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        state.endDrag()
        assertTrue(state.isSettling)
        assertTrue(state.isSettlingJobActive)

        state.cancelOrFinishDrag()
        assertEquals(ReorderPhase.Idle, state.phase)
        assertTrue(state.phase.isIdle)
        assertNull(state.draggingAction)
        assertFalse(state.isSettlingJobActive)
    }

    @Test
    fun testDockReorderStateCancelOrFinishDragFromDraggingCommitsAndResetsToIdle() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        var committedOrder: List<ReaderDockAction>? = null
        state.onCommit = { committedOrder = it }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        assertTrue(state.isDragging)

        state.cancelOrFinishDrag()
        assertEquals(ReorderPhase.Idle, state.phase)
        assertNull(state.draggingAction)
        assertEquals(actions, committedOrder)
    }

    @Test
    fun testDockReorderStateSyncExternalIgnoresIdenticalSetDuringDrag() {
        val actions = listOf(ReaderDockAction.Toc, ReaderDockAction.Settings)
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            Rect(Offset(index * 100f, 0f), Size(100f, 100f))
        }

        state.startDrag(index = 0, localOffset = Offset(50f, 50f))
        state.syncExternal(listOf(ReaderDockAction.Settings, ReaderDockAction.Toc))

        assertTrue(state.isDragging)
        assertEquals(ReaderDockAction.Toc, state.draggingAction)

        val newActions = listOf(ReaderDockAction.ThemeMode)
        state.syncExternal(newActions)
        assertEquals(ReorderPhase.Idle, state.phase)
        assertEquals(newActions, state.order)
    }

    @Test
    fun testControlsDockPanelTransitionsAndBackNavigation() {
        var mode: ReaderChromeMode = ReaderChromeMode.Controls()
        assertEquals(ReaderDockPanel.Progress, (mode as ReaderChromeMode.Controls).activePanel)

        mode = mode.reduce(ChromeEvent.SelectDockPanel(ReaderDockPanel.MoreActions))
        assertEquals(ReaderDockPanel.MoreActions, (mode as ReaderChromeMode.Controls).activePanel)

        mode = mode.reduce(ChromeEvent.SelectDockPanel(ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)))
        assertEquals(
            ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud),
            (mode as ReaderChromeMode.Controls).activePanel
        )

        mode = mode.reduce(ChromeEvent.OpenTtsSettings)
        assertEquals(ReaderChromeMode.Modal.TtsSettings, mode)

        mode = mode.reduce(ChromeEvent.DismissModal)
        assertEquals(
            ReaderChromeMode.Controls(ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)),
            mode
        )

        mode = mode.reduce(ChromeEvent.OpenTtsSettings)
        mode = mode.reduce(ChromeEvent.HandleBack)
        assertEquals(
            ReaderChromeMode.Controls(ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)),
            mode
        )

        mode = mode.reduce(ChromeEvent.HandleBack)
        assertEquals(ReaderDockPanel.Progress, (mode as ReaderChromeMode.Controls).activePanel)

        mode = mode.reduce(ChromeEvent.HandleBack)
        assertEquals(ReaderChromeMode.Immersive, mode)
    }

    @Test
    fun testComputeDragEdgeDirectionRespectsPanelBoundsAndPageAvailability() {
        val bounds = Rect(Offset(20f, 100f), Size(360f, 200f))
        assertEquals(
            1,
            computeDragEdgeDirection(
                pointer = Offset(365f, 180f),
                panelBounds = bounds,
                edgeWidthPx = 30f,
                topSlopPx = 20f,
                bottomSlopPx = 8f,
                currentPage = 0,
                pageCount = 2
            )
        )
        assertEquals(
            0,
            computeDragEdgeDirection(
                pointer = Offset(35f, 180f),
                panelBounds = bounds,
                edgeWidthPx = 30f,
                topSlopPx = 20f,
                bottomSlopPx = 8f,
                currentPage = 0,
                pageCount = 2
            )
        )
        assertEquals(
            -1,
            computeDragEdgeDirection(
                pointer = Offset(35f, 180f),
                panelBounds = bounds,
                edgeWidthPx = 30f,
                topSlopPx = 20f,
                bottomSlopPx = 8f,
                currentPage = 1,
                pageCount = 2
            )
        )
        assertEquals(
            0,
            computeDragEdgeDirection(
                pointer = Offset(365f, 340f),
                panelBounds = bounds,
                edgeWidthPx = 30f,
                topSlopPx = 20f,
                bottomSlopPx = 8f,
                currentPage = 0,
                pageCount = 2
            )
        )
    }

    @Test
    fun testDockReorderStateMoveDraggingToPageMovesItemToTargetPageEntrySlot() {
        val actions = ReaderDockAction.entries
        val state = DockReorderState(actions, testScope)
        state.overflowItemsPerPage = 6
        state.boundsProvider = { index ->
            Rect(Offset((index % 2) * 100f, (index / 2) * 60f), Size(100f, 52f))
        }

        // 抓取第 0 页第 2 个槽位 (index = 5)
        val draggedAction = actions[5]
        state.startDrag(index = 5, localOffset = Offset(50f, 26f))
        state.moveDraggingToPage(targetPage = 1, desiredRow = 1, flipDirection = 1)

        assertEquals(1, state.activeOverflowPage)
        assertEquals(draggedAction, state.draggingAction)
        // 目标页 (page 1) 从 index = 10 开始，第 1 行第 0 列 -> index = 12
        assertEquals(draggedAction, state.order[12])
        assertTrue(state.isSlotInteractable(0))
        assertTrue(state.isSlotInteractable(10))
        assertFalse(state.isSlotInteractable(5))
    }

    @Test
    fun testCycleShortcutReflectsHighlightState() {
        val neutral = DockActionItem.CycleShortcut(
            action = ReaderDockAction.ScreenOrientation,
            icon = AperireIcons.ScreenRotation,
            contentDescription = "Auto-rotate",
            onCycle = {}
        )
        val highlighted = neutral.copy(
            icon = AperireIcons.ScreenLockPortrait,
            isHighlighted = true
        )

        assertFalse(neutral.isItemActive())
        assertTrue(highlighted.isItemActive())
    }
}
