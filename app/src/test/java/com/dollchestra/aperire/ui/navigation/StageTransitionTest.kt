package com.dollchestra.aperire.ui.navigation

import android.os.Looper
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.unit.IntSize
import androidx.navigationevent.NavigationEvent
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class StageTransitionTest {

    private lateinit var frameClock: TestFrameClock
    private lateinit var scopeJob: kotlinx.coroutines.CompletableJob
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        frameClock = TestFrameClock()
        scopeJob = SupervisorJob()
        scope = CoroutineScope(scopeJob + Dispatchers.Main + frameClock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        idleMainLooper()
    }

    private fun createController(): AospStageTransitionController =
        AospStageTransitionController(
            scope = scope,
            emphasizedEasing = Easing { it },
        )

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainFramesOnly(maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && frameClock.hasWaiters) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            steps++
        }
    }

    private fun drainAllAnimations(controller: AospStageTransitionController, maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && (frameClock.hasWaiters || controller.isActive)) {
            frameClock.advanceFrame(16_000_000L)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            steps++
        }
        idleMainLooper()
    }

    @Test
    fun `startForwardOpen completes and resets immediately when slide animation ends`() {
        val controller = createController()
        val widthPx = 1080f
        val density = 3f
        val expectedDriftPx = ACTIVITY_OFFSET_DP * density

        controller.startForwardOpen(
            exitingBottomKey = "bottom",
            enteringTopKey = "top",
            context = StageTransitionContext(widthPx = widthPx, darkTheme = true, isRtl = false, density = density),
        )

        assertTrue(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isPredictiveActive)
        assertTrue(controller.isEntering("top"))
        assertFalse(controller.isEntering("bottom"))
        assertFalse(controller.isExiting("top"))
        assertFalse(controller.isExiting("bottom"))
        assertEquals("bottom", controller.bottomKey)
        assertEquals("top", controller.topKey)
        assertEquals(expectedDriftPx, controller.topTransform.translationX, 0.01f)
        assertEquals(0f, controller.topTransform.alpha, 0.0001f)
        assertEquals(0f, controller.bottomTransform.translationX, 0.01f)
        assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)

        drainFramesOnly()

        assertFalse(controller.isActive)
        assertFalse(controller.isEntering("top"))
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)
        assertEquals(PageLayerTransform.Identity, controller.topTransform)
        assertEquals(PageLayerTransform.Identity, controller.bottomTransform)
        assertEquals(0f, controller.scrimAlpha, 0.0001f)
    }

    @Test
    fun `forward and backward transitions use 96dp drift and delayed fade`() {
        val controller = createController()
        val widthPx = 1080f
        val density = 3f
        val driftPx = ACTIVITY_OFFSET_DP * density

        controller.startForwardOpen(
            exitingBottomKey = "bottom",
            enteringTopKey = "top",
            context = StageTransitionContext(widthPx = widthPx, darkTheme = true, isRtl = false, density = density),
        )

        idleMainLooper()
        frameClock.advanceFrame(16_000_000L)
        idleMainLooper()
        assertEquals(driftPx, controller.topTransform.translationX, 0.01f)
        assertEquals(0f, controller.scrimAlpha, 0.0001f)

        var sawPartialOpenFade = false
        var sawFullOpenFade = false
        repeat(20) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)
            assertEquals(0f, controller.scrimAlpha, 0.0001f)
            assertTrue(controller.topTransform.translationX in 0f..driftPx + 0.01f)
            if (controller.topTransform.alpha in 0.01f..0.99f) sawPartialOpenFade = true
            if (controller.topTransform.alpha >= 0.999f) sawFullOpenFade = true
        }
        assertTrue(sawPartialOpenFade)
        assertTrue(sawFullOpenFade)
        drainAllAnimations(controller)

        var finishedCount = 0
        controller.startBackwardClose(
            enteringBottomKey = "bottom",
            exitingTopKey = "top",
            context = StageTransitionContext(widthPx = widthPx, darkTheme = true, isRtl = false, density = density),
            onFinished = { finishedCount++ },
        )

        idleMainLooper()
        var sawPartialCloseFade = false
        var sawZeroCloseFade = false
        repeat(20) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            assertEquals(1f, controller.bottomTransform.alpha, 0.0001f)
            assertEquals(0f, controller.scrimAlpha, 0.0001f)
            assertTrue(controller.topTransform.translationX in 0f..driftPx + 0.01f)
            if (controller.topTransform.alpha in 0.01f..0.99f) sawPartialCloseFade = true
            if (controller.topTransform.alpha <= 0.001f) sawZeroCloseFade = true
        }
        assertTrue(sawPartialCloseFade)
        assertTrue(sawZeroCloseFade)
        drainAllAnimations(controller)
        assertEquals(1, finishedCount)
        assertEquals(0f, controller.scrimAlpha, 0.0001f)
    }

    @Test
    fun `startBackwardClose sets exiting semantics, invokes onFinished, and resets`() {
        val controller = createController()
        var finishedCount = 0

        controller.startBackwardClose(
            enteringBottomKey = "bottom",
            exitingTopKey = "top",
            context = StageTransitionContext(widthPx = 1080f, darkTheme = false, isRtl = false),
            onFinished = { finishedCount++ },
        )

        assertTrue(controller.isActive)
        assertTrue(controller.isClosing)
        assertFalse(controller.isEntering("top"))
        assertTrue(controller.isExiting("top"))
        assertFalse(controller.isExiting("bottom"))
        assertEquals(0, finishedCount)

        drainAllAnimations(controller)

        assertEquals(1, finishedCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)
    }

    @Test
    fun `createPredictiveBackSession snapshots initial bounds and tracks exiting across commit, cancel, and fallback`() {
        val controller = createController()
        val portraitReference = createController()
        val landscapeReference = createController()

        val portraitSize = IntSize(1080, 2400)
        val landscapeSize = IntSize(2400, 1080)

        portraitReference.startPredictiveGesture("bottom", "top", 500f, NavigationEvent.EDGE_LEFT, portraitSize, 3f, 48f, false)
        portraitReference.updatePredictiveGesture(0.25f, 500f, frameTimeMillis = 100L)
        portraitReference.updatePredictiveGesture(0.5f, 500f, frameTimeMillis = 116L)

        landscapeReference.startPredictiveGesture("bottom", "top", 500f, NavigationEvent.EDGE_LEFT, landscapeSize, 3f, 48f, false)
        landscapeReference.updatePredictiveGesture(0.25f, 500f, frameTimeMillis = 100L)
        landscapeReference.updatePredictiveGesture(0.5f, 500f, frameTimeMillis = 116L)

        var callerContainerSize = portraitSize
        var commitCount = 0
        var fallbackCount = 0

        // 1. 手势开始时快照初始 bounds，拖拽途中外部容器尺寸突变不应撕裂当前手势，并正确完成 commit -> reset
        val commitSession = controller.createPredictiveBackSession(
            enteringBottomKey = "bottom",
            closingTopKey = "top",
            size = callerContainerSize,
            density = 3f,
            cornerRadius = 48f,
            darkTheme = false,
            onCommitted = { commitCount++ },
            onClickFallback = { fallbackCount++ },
        )
        commitSession.onStart(NavigationEvent(swipeEdge = NavigationEvent.EDGE_LEFT, progress = 0.25f, touchX = 10f, touchY = 500f))
        idleMainLooper()

        assertTrue(controller.isActive)
        assertTrue(controller.isPredictiveActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isEntering("top"))
        assertTrue(controller.isExiting("top"))
        assertFalse(controller.isExiting("bottom"))

        callerContainerSize = landscapeSize
        commitSession.onProgress(NavigationEvent(swipeEdge = NavigationEvent.EDGE_LEFT, progress = 0.5f, touchX = 10f, touchY = 500f))
        idleMainLooper()

        val midDragPortraitTransform = controller.topTransform
        assertEquals(portraitReference.topTransform, midDragPortraitTransform)
        assertNotEquals(landscapeReference.topTransform, midDragPortraitTransform)
        assertTrue(abs(landscapeReference.topTransform.translationX - midDragPortraitTransform.translationX) > 1f)

        commitSession.onCommit()
        idleMainLooper()

        assertTrue(controller.isActive)
        assertTrue(controller.isClosing)
        assertTrue(controller.isPredictiveActive)
        assertTrue(controller.isExiting("top"))
        assertEquals(0, commitCount)

        drainAllAnimations(controller)
        assertEquals(1, commitCount)
        assertEquals(0, fallbackCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isPredictiveActive)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        // 2. 下一轮手势直接使用变更后的新容器尺寸，并在 cancel -> PredictiveCancel -> reset 全程保持正确退场语义
        val cancelSession = controller.createPredictiveBackSession(
            enteringBottomKey = "bottom",
            closingTopKey = "top",
            size = callerContainerSize,
            density = 3f,
            cornerRadius = 48f,
            darkTheme = false,
            onCommitted = { commitCount++ },
            onClickFallback = { fallbackCount++ },
        )
        cancelSession.onStart(NavigationEvent(swipeEdge = NavigationEvent.EDGE_LEFT, progress = 0.25f, touchX = 10f, touchY = 500f))
        cancelSession.onProgress(NavigationEvent(swipeEdge = NavigationEvent.EDGE_LEFT, progress = 0.5f, touchX = 10f, touchY = 500f))
        idleMainLooper()

        assertEquals(landscapeReference.topTransform, controller.topTransform)
        assertTrue(abs(midDragPortraitTransform.translationX - controller.topTransform.translationX) > 1f)

        cancelSession.onCancel()
        idleMainLooper()

        assertTrue(controller.isActive)
        assertTrue(controller.isPredictiveActive)
        assertFalse(controller.isClosing)
        assertTrue(controller.isExiting("top"))

        drainAllAnimations(controller)
        assertEquals(1, commitCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isPredictiveActive)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        // 3. 点击物理返回（无手势启动事件直接提交）触发 fallback
        val fallbackSession = controller.createPredictiveBackSession(
            enteringBottomKey = "bottom",
            closingTopKey = "top",
            size = callerContainerSize,
            density = 3f,
            cornerRadius = 48f,
            darkTheme = false,
            onCommitted = { commitCount++ },
            onClickFallback = { fallbackCount++ },
        )
        fallbackSession.onCommit()
        idleMainLooper()
        assertEquals(1, fallbackCount)
        assertEquals(1, commitCount)
    }

    @Test
    fun `completePendingCloseNow completes BackwardClose immediately`() {
        val controller = createController()

        controller.startForwardOpen(
            exitingBottomKey = "bottom",
            enteringTopKey = "top",
            context = StageTransitionContext(widthPx = 1080f, darkTheme = false, isRtl = false),
        )
        drainFramesOnly()
        assertFalse(controller.isActive)
        assertFalse(controller.completePendingCloseNow())

        var finishedCount = 0
        controller.startBackwardClose(
            enteringBottomKey = "bottom",
            exitingTopKey = "top",
            context = StageTransitionContext(widthPx = 1080f, darkTheme = false, isRtl = false),
            onFinished = { finishedCount++ },
        )
        assertTrue(controller.isExiting("top"))
        assertTrue(controller.completePendingCloseNow())

        assertEquals(1, finishedCount)
        assertFalse(controller.isActive)
        assertFalse(controller.isClosing)
        assertFalse(controller.isExiting("top"))
        assertNull(controller.bottomKey)
        assertNull(controller.topKey)

        drainAllAnimations(controller)
        assertEquals(1, finishedCount)
    }

    private class TestFrameClock : MonotonicFrameClock {
        private data class FrameWaiter<R>(
            val onFrame: (Long) -> R,
            val continuation: CancellableContinuation<R>,
        )

        private val waiters = ArrayDeque<FrameWaiter<*>>()
        var frameTimeNanos: Long = 0L
            private set

        val hasWaiters: Boolean
            get() = waiters.isNotEmpty()

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { cont ->
                val waiter = FrameWaiter(onFrame, cont)
                waiters.addLast(waiter)
                cont.invokeOnCancellation { waiters.remove(waiter) }
            }

        fun advanceFrame(stepNanos: Long) {
            frameTimeNanos += stepNanos
            val batch = ArrayList<FrameWaiter<*>>(waiters.size)
            while (waiters.isNotEmpty()) {
                batch.add(waiters.removeFirst())
            }
            batch.forEach { deliver(it, frameTimeNanos) }
        }

        private fun <R> deliver(waiter: FrameWaiter<R>, timeNanos: Long) {
            if (waiter.continuation.isActive) {
                val result = runCatching { waiter.onFrame(timeNanos) }
                waiter.continuation.resumeWith(result)
            }
        }
    }
}
