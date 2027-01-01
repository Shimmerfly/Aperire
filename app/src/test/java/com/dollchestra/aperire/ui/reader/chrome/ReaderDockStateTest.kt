package com.dollchestra.aperire.ui.reader.chrome

import android.os.Looper
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.ui.reader.ChromeEvent
import com.dollchestra.aperire.ui.reader.ReaderChromeMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class ReaderDockStateTest {

    @After
    fun tearDown() {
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
}
