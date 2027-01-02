package com.dollchestra.aperire.ui.reader.engine

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.ValueCallback
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ReaderWebViewTest {

    private class RecordingReaderWebView(context: Context) : ReaderWebView(context) {
        val forwardedActions = mutableListOf<Int>()
        val forwardedGenericMotionActions = mutableListOf<Int>()
        val evaluatedScripts = mutableListOf<String>()
        var onForwardToSuper: ((MotionEvent) -> Unit)? = null

        override fun forwardTouchToWebView(event: MotionEvent): Boolean {
            forwardedActions.add(event.actionMasked)
            onForwardToSuper?.invoke(event)
            return super.forwardTouchToWebView(event)
        }

        override fun forwardGenericMotionToWebView(event: MotionEvent): Boolean {
            forwardedGenericMotionActions.add(event.actionMasked)
            return super.forwardGenericMotionToWebView(event)
        }

        override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String>?) {
            evaluatedScripts.add(script)
            super.evaluateJavascript(script, resultCallback)
        }

        fun triggerOverScrollBy(
            deltaX: Int = 0,
            deltaY: Int = 0,
            scrollX: Int = 0,
            scrollY: Int = 0,
            scrollRangeX: Int = 0,
            scrollRangeY: Int = 1000,
            isTouchEvent: Boolean = true
        ): Boolean = overScrollBy(deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY, 0, 0, isTouchEvent)
    }

    private lateinit var context: Context
    private lateinit var webView: RecordingReaderWebView
    private lateinit var dampedPullController: DampedPullController
    private var touchSlop: Float = 0f
    private var pullDeltaCalls = 0
    private var releaseCalls = 0
    private var resetCalls = 0
    private var prevChapterCalls = 0
    private var nextChapterCalls = 0

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        dampedPullController = DampedPullController()
        pullDeltaCalls = 0
        releaseCalls = 0
        resetCalls = 0
        prevChapterCalls = 0
        nextChapterCalls = 0

        webView = RecordingReaderWebView(context).apply {
            layout(0, 0, 1080, 1920)
            onOverscrollPullDelta = { rawDeltaPx, dir, thresholdPx ->
                pullDeltaCalls++
                val step = dampedPullController.onPullDelta(
                    rawDeltaPx = rawDeltaPx,
                    pullDirection = dir,
                    thresholdPx = thresholdPx,
                    onBoundaryHaptic = {}
                )
                if (!step.isActive) {
                    notifyOverscrollExited()
                }
                step.deltaDampedOffsetPx
            }
            onOverscrollRelease = {
                releaseCalls++
                dampedPullController.onRelease(
                    isRtl = isRtlProgression,
                    onTurnHaptic = {},
                    onPrevChapter = { prevChapterCalls++ },
                    onNextChapter = { nextChapterCalls++ }
                )
            }
            onOverscrollReset = {
                resetCalls++
                dampedPullController.reset()
            }
        }
    }

    private fun dispatchSingleTouch(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float
    ): Boolean {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        return try {
            webView.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun dispatchTwoFingerTouch(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float
    ): Boolean {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = x0
                y = y0
                pressure = 1f
                size = 1f
            },
            MotionEvent.PointerCoords().apply {
                x = x1
                y = y1
                pressure = 1f
                size = 1f
            }
        )
        val event = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            2,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        return try {
            webView.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun horizontalPull_cancelOnce_pullBackToZero_neverLeaksToWebView_andReEngagesSeamlessly() {
        webView.isScrollMode = false
        webView.isAtFirstPageInChapter = true
        webView.isAtLastPageInChapter = false
        webView.canPullPrev = true
        webView.canPullNext = true

        val downTime = SystemClock.uptimeMillis()
        val startX = 200f
        val y = 400f
        val subSlopDx = touchSlop * 0.4f
        val crossSlopX = startX + touchSlop + 12f

        // 1. DOWN + sub-slop MOVE reach WebView normally
        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, startX + subSlopDx, y)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE), webView.forwardedActions)
        assertTrue(webView.touchPhase is TouchPipelinePhase.Tracking)

        // 2. Cross slop rightward -> enters DampedNative(Right), sends synthetic ACTION_CANCEL once
        dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_MOVE, crossSlopX, y)
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL),
            webView.forwardedActions
        )
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
        assertTrue(dampedPullController.isVisible)
        val countAfterEnter = webView.forwardedActions.size

        // 3. Pull further right -> stays isolated in DampedNative
        val peakX = crossSlopX + 80f
        dispatchSingleTouch(downTime, downTime + 30, MotionEvent.ACTION_MOVE, peakX, y)
        assertEquals(countAfterEnter, webView.forwardedActions.size)
        assertTrue(dampedPullController.progress > 0f)

        // 4. Reverse left back past zero without lifting finger -> transitions to NativePostCancelIdle
        val pulledBackX = startX - 40f
        assertTrue(dispatchSingleTouch(downTime, downTime + 40, MotionEvent.ACTION_MOVE, pulledBackX, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertFalse(dampedPullController.isVisible)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 5. Further inward MOVE still stays isolated from Chromium (hard invariant: webCancelled == true)
        assertTrue(dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_MOVE, pulledBackX - 60f, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 6. Pull right again without lifting -> re-engages DampedNative WITHOUT duplicate ACTION_CANCEL
        val rePullCallsBefore = pullDeltaCalls
        assertTrue(dispatchSingleTouch(downTime, downTime + 60, MotionEvent.ACTION_MOVE, pulledBackX - 10f, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
        assertTrue(dampedPullController.isVisible)
        assertTrue(pullDeltaCalls > rePullCallsBefore)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 7. Release finger -> resets to Idle, invokes release, NEVER forwards ACTION_UP to Chromium
        assertTrue(dispatchSingleTouch(downTime, downTime + 70, MotionEvent.ACTION_UP, pulledBackX - 10f, y))
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(1, releaseCalls)
        assertEquals(0, prevChapterCalls)
        assertEquals(countAfterEnter, webView.forwardedActions.size)

        // 8. Next gesture cleanly restores WebView ownership
        val nextDownTime = downTime + 200
        webView.forwardedActions.clear()
        dispatchSingleTouch(nextDownTime, nextDownTime, MotionEvent.ACTION_DOWN, 500f, y)
        dispatchSingleTouch(nextDownTime, nextDownTime + 10, MotionEvent.ACTION_MOVE, 502f, y)
        dispatchSingleTouch(nextDownTime, nextDownTime + 20, MotionEvent.ACTION_UP, 502f, y)
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP),
            webView.forwardedActions
        )
    }

    @Test
    fun verticalOverScrollBy_cancelOnce_pullBack_neverLeaksBeforeUp() {
        webView.isScrollMode = true
        webView.canPullPrev = true
        webView.canPullNext = true

        val downTime = SystemClock.uptimeMillis()
        val x = 300f

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, x, 500f)

        // Simulate Chromium scrolling to top boundary and invoking overScrollBy inside super.onTouchEvent(MOVE)
        webView.onForwardToSuper = { event ->
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                webView.onForwardToSuper = null
                webView.triggerOverScrollBy(deltaY = -20, scrollY = 0, scrollRangeY = 1000, isTouchEvent = true)
            }
        }
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, x, 520f)

        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL),
            webView.forwardedActions
        )
        val phaseAfterCancel = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Down, phaseAfterCancel.direction)
        val countAfterCancel = webView.forwardedActions.size

        // Pull down further -> handled natively, not forwarded
        assertTrue(dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_MOVE, x, 580f))
        assertTrue(dampedPullController.isVisible)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Push back past zero -> exits to NativePostCancelIdle without forwarding MOVE
        assertTrue(dispatchSingleTouch(downTime, downTime + 30, MotionEvent.ACTION_MOVE, x, 500f))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertFalse(dampedPullController.isVisible)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Continue moving up + release -> neither MOVE nor UP leaks to WebView
        assertTrue(dispatchSingleTouch(downTime, downTime + 40, MotionEvent.ACTION_MOVE, x, 460f))
        assertTrue(dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_UP, x, 460f))
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(1, releaseCalls)
        assertEquals(countAfterCancel, webView.forwardedActions.size)
    }

    @Test
    fun verticalOverScrollBy_duringFlingWhenIdle_neverActivatesDampedPull() {
        webView.isScrollMode = true
        webView.canPullPrev = true
        webView.canPullNext = true

        webView.triggerOverScrollBy(deltaY = -30, scrollY = 0, scrollRangeY = 1000, isTouchEvent = false)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertTrue(webView.forwardedActions.isEmpty())
    }

    @Test
    fun multiTouchDuringDampedPull_abortsSafelyAndStaysIsolatedUntilNextDown() {
        webView.isScrollMode = false
        webView.isAtLastPageInChapter = true
        webView.isAtFirstPageInChapter = false
        webView.canPullNext = true

        val downTime = SystemClock.uptimeMillis()
        val startX = 600f
        val y = 400f
        val pullLeftX = startX - touchSlop - 40f

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, pullLeftX, y)
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), webView.forwardedActions)
        val countAfterCancel = webView.forwardedActions.size

        // Second finger touches down mid-pull -> abort damped pull & stay isolated from Chromium
        val pointerDownAction = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        assertTrue(dispatchTwoFingerTouch(downTime, downTime + 20, pointerDownAction, pullLeftX, y, 700f, y))
        assertEquals(1, resetCalls)
        assertFalse(dampedPullController.isVisible)
        val postMultiPhase = webView.touchPhase as TouchPipelinePhase.NativePostCancelIdle
        assertTrue(postMultiPhase.multiTouchLocked)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Multi-touch MOVE, POINTER_UP, and single-finger MOVE after lifting second finger never re-enter or leak
        assertTrue(dispatchTwoFingerTouch(downTime, downTime + 30, MotionEvent.ACTION_MOVE, pullLeftX - 40f, y, 710f, y))
        val pointerUpAction = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        assertTrue(dispatchTwoFingerTouch(downTime, downTime + 40, pointerUpAction, pullLeftX - 40f, y, 710f, y))
        assertTrue(dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_MOVE, pullLeftX - 90f, y))
        assertTrue(webView.touchPhase is TouchPipelinePhase.NativePostCancelIdle)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Final ACTION_UP resets cleanly without chapter turn or WebView leak
        assertTrue(dispatchSingleTouch(downTime, downTime + 60, MotionEvent.ACTION_UP, pullLeftX - 90f, y))
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(0, releaseCalls)
        assertEquals(0, nextChapterCalls)
        assertEquals(countAfterCancel, webView.forwardedActions.size)

        // Next gesture forwards cleanly
        val nextDown = downTime + 200
        webView.forwardedActions.clear()
        dispatchSingleTouch(nextDown, nextDown, MotionEvent.ACTION_DOWN, 500f, y)
        assertEquals(listOf(MotionEvent.ACTION_DOWN), webView.forwardedActions)
    }

    @Test
    fun multiTouchBeforeCancel_forwardsCleanlyAndBlocksDampedActivation() {
        webView.isScrollMode = false
        webView.isAtFirstPageInChapter = true
        webView.canPullPrev = true

        val downTime = SystemClock.uptimeMillis()
        val pointerDownAction = MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val pointerUpAction = MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 200f, 400f)
        dispatchTwoFingerTouch(downTime, downTime + 10, pointerDownAction, 200f, 400f, 300f, 400f)
        dispatchTwoFingerTouch(downTime, downTime + 20, MotionEvent.ACTION_MOVE, 240f, 400f, 340f, 400f)
        dispatchTwoFingerTouch(downTime, downTime + 30, pointerUpAction, 240f, 400f, 340f, 400f)
        dispatchSingleTouch(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 350f, 400f)
        dispatchSingleTouch(downTime, downTime + 50, MotionEvent.ACTION_UP, 350f, 400f)

        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(0, pullDeltaCalls)
        assertEquals(
            listOf(
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_POINTER_DOWN,
                MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_POINTER_UP,
                MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_UP
            ),
            webView.forwardedActions
        )
    }

    @Test
    fun syncTouchSlopToWeb_evaluatesNormalizedCssPxThreshold() {
        val expectedSlop = maxOf(8f, touchSlop / context.resources.displayMetrics.density)
        assertEquals(expectedSlop, webView.computeDragSlopCssPx(), 0.001f)

        webView.syncTouchSlopToWeb()
        assertEquals(
            listOf("window.__MR_DRAG_SLOP_CSS_PX__ = $expectedSlop;"),
            webView.evaluatedScripts
        )
    }

    @Test
    fun singlePageChapter_allowsHorizontalDampedPullInBothDirections() {
        webView.isScrollMode = false
        webView.canPullPrev = true
        webView.canPullNext = true
        webView.isAtFirstPageInChapter = true
        webView.isAtLastPageInChapter = true

        val downTime = SystemClock.uptimeMillis()
        val startX = 500f
        val y = 400f

        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, startX + touchSlop + 20f, y)
        val rightPhase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Right, rightPhase.direction)
        dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_UP, startX + touchSlop + 20f, y)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)

        val secondDownTime = downTime + 200
        dispatchSingleTouch(secondDownTime, secondDownTime, MotionEvent.ACTION_DOWN, startX, y)
        dispatchSingleTouch(secondDownTime, secondDownTime + 10, MotionEvent.ACTION_MOVE, startX - touchSlop - 20f, y)
        val leftPhase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Left, leftPhase.direction)
        dispatchSingleTouch(secondDownTime, secondDownTime + 20, MotionEvent.ACTION_UP, startX - touchSlop - 20f, y)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
    }

    @Test
    fun verticalRtlPaged_mirrorsPullDirectionsForPrevAndNextChapter() {
        webView.isScrollMode = false
        webView.isVerticalWriting = true
        webView.isRtlProgression = true
        webView.canPullPrev = true
        webView.canPullNext = true

        // 首页向左拉 -> DampedPullDirection.Left（RTL 下对应上一章）
        webView.isAtFirstPageInChapter = true
        webView.isAtLastPageInChapter = false
        val down1 = SystemClock.uptimeMillis()
        dispatchSingleTouch(down1, down1, MotionEvent.ACTION_DOWN, 500f, 400f)
        dispatchSingleTouch(down1, down1 + 10, MotionEvent.ACTION_MOVE, 500f - touchSlop - 30f, 400f)
        val prevPhase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Left, prevPhase.direction)
        assertFalse(prevPhase.direction.isNextChapter(isRtl = true))
        dispatchSingleTouch(down1, down1 + 20, MotionEvent.ACTION_UP, 500f - touchSlop - 30f, 400f)

        // 末页向右拉 -> DampedPullDirection.Right（RTL 下对应下一章）
        webView.isAtFirstPageInChapter = false
        webView.isAtLastPageInChapter = true
        val down2 = down1 + 200
        dispatchSingleTouch(down2, down2, MotionEvent.ACTION_DOWN, 300f, 400f)
        dispatchSingleTouch(down2, down2 + 10, MotionEvent.ACTION_MOVE, 300f + touchSlop + 30f, 400f)
        val nextPhase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Right, nextPhase.direction)
        assertTrue(nextPhase.direction.isNextChapter(isRtl = true))
        dispatchSingleTouch(down2, down2 + 20, MotionEvent.ACTION_UP, 300f + touchSlop + 30f, 400f)
    }

    @Test
    fun verticalRtlScroll_overScrollByTriggersHorizontalDampedPull() {
        webView.isScrollMode = true
        webView.isVerticalWriting = true
        webView.isRtlProgression = true
        webView.canPullPrev = true
        webView.canPullNext = true
        webView.isAtFirstPageInChapter = false
        webView.isAtLastPageInChapter = true

        val downTime = SystemClock.uptimeMillis()
        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 400f, 500f)

        // 触达左边缘（RTL 章节末）且继续向右拖（deltaX < 0）-> 激活 Right 阻尼拉动进下一章
        webView.onForwardToSuper = { event ->
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                webView.onForwardToSuper = null
                webView.triggerOverScrollBy(deltaX = -20, scrollX = 0, scrollRangeX = 1200, isTouchEvent = true)
            }
        }
        dispatchSingleTouch(downTime, downTime + 10, MotionEvent.ACTION_MOVE, 430f, 500f)
        val phase = webView.touchPhase as TouchPipelinePhase.DampedNative
        assertEquals(DampedPullDirection.Right, phase.direction)
        assertTrue(phase.direction.isNextChapter(isRtl = true))
        dispatchSingleTouch(downTime, downTime + 20, MotionEvent.ACTION_UP, 430f, 500f)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
    }

    @Test
    fun nativePageTurn_capturesMidChapterDragAndNeverLeaksBackToWeb() {
        webView.isScrollMode = false
        webView.useNativePageTurn = true
        webView.isRtlProgression = false
        webView.isAtFirstPageInChapter = false
        webView.isAtLastPageInChapter = false
        webView.canPullPrev = true
        webView.canPullNext = true

        var startedForward: Boolean? = null
        var moveCount = 0
        var endCancelled: Boolean? = null

        webView.onNativePageTurnDragStart = { forward, _, _, _, _ ->
            startedForward = forward
            true
        }
        webView.onNativePageTurnDragMove = { _, _ -> moveCount++ }
        webView.onNativePageTurnDragEnd = { _, _, _, cancelled -> endCancelled = cancelled }

        val downTime = SystemClock.uptimeMillis()
        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 700f, 600f)
        dispatchSingleTouch(downTime, downTime + 12, MotionEvent.ACTION_MOVE, 700f - touchSlop - 25f, 600f)

        val phase = webView.touchPhase as TouchPipelinePhase.PageTurnNative
        assertTrue(phase.forward)
        assertEquals(true, startedForward)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), webView.forwardedActions)

        dispatchSingleTouch(downTime, downTime + 24, MotionEvent.ACTION_MOVE, 500f, 610f)
        dispatchSingleTouch(downTime, downTime + 36, MotionEvent.ACTION_UP, 420f, 610f)

        assertEquals(1, moveCount)
        assertEquals(false, endCancelled)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), webView.forwardedActions)
    }

    @Test
    fun nativePageTurn_yieldsToDampedPullAtChapterBoundary() {
        webView.isScrollMode = false
        webView.useNativePageTurn = true
        webView.isRtlProgression = false
        webView.isAtFirstPageInChapter = false
        webView.isAtLastPageInChapter = true
        webView.canPullNext = true

        var nativeTurnStarted = false
        webView.onNativePageTurnDragStart = { _, _, _, _, _ ->
            nativeTurnStarted = true
            true
        }

        val downTime = SystemClock.uptimeMillis()
        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 700f, 600f)
        dispatchSingleTouch(downTime, downTime + 12, MotionEvent.ACTION_MOVE, 700f - touchSlop - 30f, 600f)

        assertFalse(nativeTurnStarted)
        assertTrue(webView.touchPhase is TouchPipelinePhase.DampedNative)
    }

    @Test
    fun nativePageTurn_capturesSeamlessBoundaryDragForSlideAndNativeModes() {
        // Slide mode: useNativePageTurn = false, but seamless cross-chapter boundary drag is native-owned
        webView.isScrollMode = false
        webView.useNativePageTurn = false
        webView.canNativeCrossChapterNext = true
        webView.canNativeCrossChapterPrev = true
        webView.canPullNext = false
        webView.canPullPrev = false
        webView.isRtlProgression = false
        webView.isAtFirstPageInChapter = false
        webView.isAtLastPageInChapter = true

        var startedForward: Boolean? = null
        var downCalled = false
        webView.onNativePageTurnDown = { downCalled = true }
        webView.onNativePageTurnDragStart = { forward, _, _, _, _ ->
            startedForward = forward
            true
        }

        val downTime = SystemClock.uptimeMillis()
        dispatchSingleTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 700f, 600f)
        assertTrue(downCalled)
        dispatchSingleTouch(downTime, downTime + 12, MotionEvent.ACTION_MOVE, 700f - touchSlop - 30f, 600f)

        val phase = webView.touchPhase as TouchPipelinePhase.PageTurnNative
        assertTrue(phase.forward)
        assertEquals(true, startedForward)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), webView.forwardedActions)
        dispatchSingleTouch(downTime, downTime + 24, MotionEvent.ACTION_UP, 400f, 600f)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)

        // Mid-chapter in Slide mode stays forwarded to WebView (zero native capture)
        webView.forwardedActions.clear()
        startedForward = null
        webView.isAtLastPageInChapter = false
        val down2 = downTime + 200
        dispatchSingleTouch(down2, down2, MotionEvent.ACTION_DOWN, 700f, 600f)
        dispatchSingleTouch(down2, down2 + 12, MotionEvent.ACTION_MOVE, 700f - touchSlop - 30f, 600f)
        assertEquals(null, startedForward)
        assertEquals(TouchPipelinePhase.Tracking, webView.touchPhase)
        dispatchSingleTouch(down2, down2 + 24, MotionEvent.ACTION_UP, 500f, 600f)
    }

    private fun dispatchMouseTouch(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float
    ): Boolean {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = 1f
                size = 1f
            }
        )
        val event = MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            MotionEvent.BUTTON_PRIMARY,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        return try {
            webView.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun dispatchMouseWheel(
        eventTime: Long,
        vScroll: Float = 0f,
        hScroll: Float = 0f
    ): Boolean {
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = 540f
                y = 960f
                setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
                setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
            }
        )
        val event = MotionEvent.obtain(
            eventTime,
            eventTime,
            MotionEvent.ACTION_SCROLL,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        return try {
            webView.onGenericMotionEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Test
    fun mousePointerEvents_bypassTouchDragPipelinesAndForwardDirectlyToWebView() {
        webView.isScrollMode = false
        webView.useNativePageTurn = true
        webView.isAtFirstPageInChapter = true
        webView.isAtLastPageInChapter = false
        webView.canPullPrev = true
        webView.canPullNext = true

        var nativeTurnStarted = false
        webView.onNativePageTurnDragStart = { _, _, _, _, _ ->
            nativeTurnStarted = true
            true
        }

        val downTime = SystemClock.uptimeMillis()
        dispatchMouseTouch(downTime, downTime, MotionEvent.ACTION_DOWN, 200f, 400f)
        dispatchMouseTouch(downTime, downTime + 15, MotionEvent.ACTION_MOVE, 200f + touchSlop + 60f, 400f)
        dispatchMouseTouch(downTime, downTime + 30, MotionEvent.ACTION_UP, 200f + touchSlop + 60f, 400f)

        assertFalse(nativeTurnStarted)
        assertEquals(0, pullDeltaCalls)
        assertEquals(TouchPipelinePhase.Idle, webView.touchPhase)
        assertEquals(
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP),
            webView.forwardedActions
        )
    }

    @Test
    fun mouseWheelInPagedMode_turnsPagesWithCooldownAndImmediateReverse() {
        webView.isScrollMode = false
        webView.isRtlProgression = false
        val turns = mutableListOf<Boolean>()
        webView.onMouseWheelTurnPage = { forward -> turns.add(forward) }

        val t0 = 10_000L
        assertTrue(dispatchMouseWheel(t0, vScroll = -1f))
        assertEquals(listOf(true), turns)
        assertTrue(webView.forwardedGenericMotionActions.isEmpty())

        // Throttled within cooldown window
        assertTrue(dispatchMouseWheel(t0 + 60L, vScroll = -1f))
        assertEquals(listOf(true), turns)

        // Direction reversal triggers immediately
        assertTrue(dispatchMouseWheel(t0 + 70L, vScroll = 1f))
        assertEquals(listOf(true, false), turns)

        // Horizontal scroll respects RTL
        webView.isRtlProgression = true
        assertTrue(dispatchMouseWheel(t0 + 400L, hScroll = -1f))
        assertEquals(listOf(true, false, true), turns)
    }

    @Test
    fun mouseWheelInScrollModeOrActiveSelection_forwardsToWebViewWithoutTurning() {
        val turns = mutableListOf<Boolean>()
        webView.onMouseWheelTurnPage = { forward -> turns.add(forward) }

        webView.isScrollMode = true
        dispatchMouseWheel(20_000L, vScroll = -1f)
        assertTrue(turns.isEmpty())
        assertEquals(listOf(MotionEvent.ACTION_SCROLL), webView.forwardedGenericMotionActions)

        webView.isScrollMode = false
        webView.isSelectionActive = true
        dispatchMouseWheel(20_500L, vScroll = -1f)
        assertTrue(turns.isEmpty())
        assertEquals(listOf(MotionEvent.ACTION_SCROLL, MotionEvent.ACTION_SCROLL), webView.forwardedGenericMotionActions)

        webView.isSelectionActive = false
        webView.mouseWheelTurnEnabled = false
        dispatchMouseWheel(21_000L, vScroll = -1f)
        assertTrue(turns.isEmpty())
        assertEquals(
            listOf(MotionEvent.ACTION_SCROLL, MotionEvent.ACTION_SCROLL, MotionEvent.ACTION_SCROLL),
            webView.forwardedGenericMotionActions
        )
    }

    @Test
    fun mouseButtonPressAndReleaseWhileChromeBlocking_suppressesFullClickPairEvenAfterDismiss() {
        fun dispatchMouseGeneric(action: Int, timeMs: Long): Boolean {
            val props = arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_MOUSE
                }
            )
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = 540f
                    y = 960f
                }
            )
            val event = MotionEvent.obtain(
                timeMs,
                timeMs,
                action,
                1,
                props,
                coords,
                0,
                MotionEvent.BUTTON_PRIMARY,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_MOUSE,
                0
            )
            return try {
                webView.onGenericMotionEvent(event)
            } finally {
                event.recycle()
            }
        }

        // Controls open: press is suppressed; even if scrim dismisses controls before release arrives,
        // the paired release must also be suppressed so WebView cannot toggle controls back open.
        webView.isChromeBlockingInput = true
        assertTrue(dispatchMouseGeneric(MotionEvent.ACTION_BUTTON_PRESS, 30_000L))
        webView.isChromeBlockingInput = false
        assertTrue(dispatchMouseGeneric(MotionEvent.ACTION_BUTTON_RELEASE, 30_040L))
        assertTrue(webView.forwardedGenericMotionActions.isEmpty())

        // Subsequent click while controls are closed forwards normally.
        dispatchMouseGeneric(MotionEvent.ACTION_BUTTON_PRESS, 31_000L)
        dispatchMouseGeneric(MotionEvent.ACTION_BUTTON_RELEASE, 31_040L)
        assertEquals(
            listOf(MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE),
            webView.forwardedGenericMotionActions
        )
    }
}
