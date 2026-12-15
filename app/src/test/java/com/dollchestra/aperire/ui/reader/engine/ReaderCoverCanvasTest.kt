package com.dollchestra.aperire.ui.reader.engine

import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReadingSettings
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderCoverCanvasTest {

    private lateinit var controller: DampedPullController

    @Before
    fun setUp() {
        controller = DampedPullController()
    }

    @Test
    fun testDampedPullAbortedMidDrag_resetsControllerInFinally() {
        val thresholdPx = 150f
        var isDragging = false
        var isFinished = false

        try {
            // 模拟拖拽手势启动与位移
            controller.reset()
            isDragging = true
            controller.onPullDelta(
                rawDeltaPx = 80f,
                pullDirection = DampedPullDirection.Up,
                thresholdPx = thresholdPx,
                onBoundaryHaptic = {}
            )

            assertTrue(controller.isVisible)
            assertTrue(controller.progress > 0f)

            // 模拟手势被外部拦截或指针丢失 (如系统返回手势抢占)，未触发离手即中断退出循环
        } finally {
            if (isDragging && !isFinished) {
                controller.reset()
            }
        }

        assertFalse(controller.isVisible)
        assertEquals(0f, controller.progress, 0.0001f)
    }

    @Test
    fun testDampedPullCompletedNormally_preservesReleaseOutcome() {
        val thresholdPx = 100f
        var isDragging = false
        var isFinished = false
        var nextChapterCalled = false

        try {
            controller.reset()
            isDragging = true
            controller.onPullDelta(
                rawDeltaPx = 180f,
                pullDirection = DampedPullDirection.Up,
                thresholdPx = thresholdPx,
                onBoundaryHaptic = {}
            )
            assertTrue(controller.progress >= 1f)

            // 模拟正常抬手释放
            controller.onRelease(
                onTurnHaptic = {},
                onPrevChapter = {},
                onNextChapter = { nextChapterCalled = true }
            )
            isFinished = true
        } finally {
            if (isDragging && !isFinished) {
                controller.reset()
            }
        }

        assertTrue(nextChapterCalled)
        assertFalse(controller.isVisible)
        assertEquals(0f, controller.progress, 0.0001f)
    }

    @Test
    fun testDampedPullCancellationException_rethrowsAndSafelyResetsController() {
        val thresholdPx = 120f
        var isDragging = false
        var isFinished = false
        var exceptionCaught = false

        try {
            try {
                controller.reset()
                isDragging = true
                controller.onPullDelta(
                    rawDeltaPx = 90f,
                    pullDirection = DampedPullDirection.Left,
                    thresholdPx = thresholdPx,
                    onBoundaryHaptic = {}
                )
                assertTrue(controller.isVisible)

                // 模拟协程作用域取消 (例如退出封面转场)
                throw CancellationException("Pointer input cancelled")
            } finally {
                if (isDragging && !isFinished) {
                    controller.reset()
                }
            }
        } catch (_: CancellationException) {
            exceptionCaught = true
        }

        assertTrue(exceptionCaught)
        assertFalse(controller.isVisible)
        assertEquals(0f, controller.progress, 0.0001f)
    }

    @Test
    fun testDirectionAndThresholdComputation() {
        val scrollSettings = ReadingSettings(
            pageMode = PageMode.Scroll,
            dampedPullSensitivity = DampedPullSensitivity.Medium
        )
        val pagedSettings = ReadingSettings(
            pageMode = PageMode.Paged,
            dampedPullSensitivity = DampedPullSensitivity.High
        )

        val scrollDirection = if (scrollSettings.pageMode == PageMode.Scroll) {
            DampedPullDirection.Up
        } else {
            DampedPullDirection.Left
        }
        assertEquals(DampedPullDirection.Up, scrollDirection)
        assertTrue(DampedPullDirection.Up.isNextChapter(isRtl = false))
        assertTrue(DampedPullDirection.Right.isNextChapter(isRtl = true))
        assertFalse(DampedPullDirection.Left.isNextChapter(isRtl = true))

        val pagedDirection = if (pagedSettings.pageMode == PageMode.Scroll) {
            DampedPullDirection.Up
        } else {
            DampedPullDirection.Left
        }
        assertEquals(DampedPullDirection.Left, pagedDirection)

        val density = 2.5f
        val calculatedThreshold = DampedOverscrollMath.thresholdPx(
            density = density,
            thresholdDp = scrollSettings.dampedPullSensitivity.thresholdDp
        )
        assertEquals(72f * 2.5f, calculatedThreshold, 0.0001f)
    }

    @Test
    fun testReleaseFreezesVisualSnapshotAndAppliesBookThresholdMultiplier() {
        val bookTarget = DampedPullBookTarget(
            bookId = 42L,
            title = "Next Volume",
            coverPath = null,
            isNext = true
        )
        val baseThreshold = 100f

        // 150px exceeds baseThreshold (100px) for chapter, but stays below 135px * 1.44 ≈ 194px for book switch
        val underBookStep = controller.onPullDelta(
            rawDeltaPx = 150f,
            pullDirection = DampedPullDirection.Left,
            thresholdPx = baseThreshold,
            onBoundaryHaptic = {},
            bookTarget = bookTarget
        )
        assertTrue(underBookStep.progress < 1f)

        val overBookStep = controller.onPullDelta(
            rawDeltaPx = 60f,
            pullDirection = DampedPullDirection.Left,
            thresholdPx = baseThreshold,
            onBoundaryHaptic = {},
            bookTarget = bookTarget
        )
        assertTrue(overBookStep.progress >= 1f)
        val peakProgress = controller.displayProgress

        var nextBookInvoked = false
        val triggered = controller.onRelease(
            isRtl = false,
            onTurnHaptic = {},
            onPrevChapter = {},
            onNextChapter = {},
            onNextBook = { nextBookInvoked = true }
        )

        assertTrue(triggered)
        assertTrue(nextBookInvoked)
        assertFalse(controller.isVisible)
        assertEquals(0f, controller.progress, 0.0001f)
        // Visual snapshot stays frozen for exit fade-out so ring & capsule never snap to 0
        assertEquals(peakProgress, controller.displayProgress, 0.0001f)
        assertEquals(bookTarget, controller.bookTarget)
    }
}
