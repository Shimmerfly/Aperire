package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.os.SystemClock
import android.view.ActionMode
import android.view.InputDevice
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.webkit.WebMessagePort
import android.webkit.WebView
import android.widget.EdgeEffect
import androidx.core.graphics.withTranslation
import androidx.core.widget.EdgeEffectCompat
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.PageTurnMath
import kotlin.math.abs

private const val MIN_DRAG_SLOP_CSS_PX = 8f
private const val EDGE_EFFECT_PULL_GAIN = 1.8f
private const val OVER_SCROLL_EDGE_TOLERANCE_PX = 4
private const val MOUSE_WHEEL_TURN_COOLDOWN_MS = 160L
private const val MOUSE_WHEEL_AXIS_THRESHOLD = 0.5f

// region 1. ReaderWebView Host Component

@SuppressLint("ViewConstructor")
open class ReaderWebView(context: Context) : WebView(context) {
    var isScrollMode: Boolean = false
    var isVerticalWriting: Boolean = false
    var isRtlProgression: Boolean = false
    var canPullPrev: Boolean = false
    var canPullNext: Boolean = false
    var isAtFirstPageInChapter: Boolean = true
    var isAtLastPageInChapter: Boolean = true
    var isSelectionActive: Boolean = false
    var useNativePageTurn: Boolean = false
    var canNativeCrossChapterPrev: Boolean = false
    var canNativeCrossChapterNext: Boolean = false
    var mouseWheelTurnEnabled: Boolean = true
    var isChromeBlockingInput: Boolean = false
    var pullThresholdDp: Float = DampedOverscrollMath.THRESHOLD_DP
    var onOverscrollPullDelta: ((rawDeltaPx: Float, direction: DampedPullDirection, thresholdPx: Float) -> Float)? = null
    var onOverscrollRelease: (() -> Unit)? = null
    var onOverscrollReset: (() -> Unit)? = null
    var onNativePageTurnDown: (() -> Unit)? = null
    var onNativePageTurnDragStart: ((forward: Boolean, downX: Float, downY: Float, currentX: Float, currentY: Float) -> Boolean)? = null
    var onNativePageTurnDragMove: ((x: Float, y: Float) -> Unit)? = null
    var onNativePageTurnDragEnd: ((x: Float, y: Float, velocityXPxPerSec: Float, cancelled: Boolean) -> Unit)? = null
    var onTouchActiveChanged: ((active: Boolean, didDrag: Boolean) -> Unit)? = null
    var onMouseWheelTurnPage: ((forward: Boolean) -> Unit)? = null

    var touchPhase: TouchPipelinePhase = TouchPipelinePhase.Idle
        private set

    internal var inboundMessagePort: WebMessagePort? = null
        private set

    internal fun attachInboundMessagePort(port: WebMessagePort) {
        closeInboundMessagePort()
        inboundMessagePort = port
    }

    internal fun closeInboundMessagePort() {
        val port = inboundMessagePort ?: return
        inboundMessagePort = null
        runCatching { port.close() }
    }

    var onSelectionAction: ((ReaderSelectionAction) -> Unit)? = null

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? {
        if (type != ActionMode.TYPE_FLOATING || callback == null || onSelectionAction == null) {
            return super.startActionMode(callback, type)
        }
        return super.startActionMode(ReaderSelectionCallback(callback) { onSelectionAction?.invoke(it) }, type)
    }

    private var touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var lastDownTimeMs: Long = 0L
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var currentTouchX: Float = 0f
    private var currentTouchY: Float = 0f
    private var horizontalDecided: Boolean = false
    private var multiTouchSeen: Boolean = false
    private var touchMovedBeyondSlop: Boolean = false
    private var lastPullDirection: DampedPullDirection? = null
    private var pageTurnVelocityTracker: VelocityTracker? = null
    private var lastWheelTurnUptimeMs: Long = 0L
    private var lastWheelDirection: Int = 0
    private var accumulatedWheelAxis: Float = 0f
    private var suppressMouseButtonRelease: Boolean = false

    private val topEdgeEffect = EdgeEffect(context)
    private val bottomEdgeEffect = EdgeEffect(context)
    private val leftEdgeEffect = EdgeEffect(context)
    private val rightEdgeEffect = EdgeEffect(context)

    fun computeDragSlopCssPx(): Float {
        val density = resources.displayMetrics.density.takeIf { it.isFinite() && it > 0f } ?: 1f
        return maxOf(MIN_DRAG_SLOP_CSS_PX, touchSlop.toFloat() / density)
    }

    fun syncTouchSlopToWeb() {
        evaluateJavascript("window.__MR_DRAG_SLOP_CSS_PX__ = ${computeDragSlopCssPx()};", null)
    }

    protected open fun forwardTouchToWebView(event: MotionEvent): Boolean = super.onTouchEvent(event)

    protected open fun forwardGenericMotionToWebView(event: MotionEvent): Boolean = super.onGenericMotionEvent(event)

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        syncTouchSlopToWeb()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        topEdgeEffect.setSize(w, h)
        bottomEdgeEffect.setSize(w, h)
        leftEdgeEffect.setSize(h, w)
        rightEdgeEffect.setSize(h, w)
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        var needsInvalidate = false
        val w = width.toFloat()
        val h = height.toFloat()
        val sx = scrollX.toFloat()
        val sy = scrollY.toFloat()

        if (!topEdgeEffect.isFinished) {
            canvas.withTranslation(sx, sy) {
                if (topEdgeEffect.draw(this)) needsInvalidate = true
            }
        }
        if (!bottomEdgeEffect.isFinished) {
            canvas.withTranslation(-w + sx, h + sy) {
                rotate(180f, w, 0f)
                if (bottomEdgeEffect.draw(this)) needsInvalidate = true
            }
        }
        if (!leftEdgeEffect.isFinished) {
            canvas.withTranslation(sx, h + sy) {
                rotate(270f, 0f, 0f)
                if (leftEdgeEffect.draw(this)) needsInvalidate = true
            }
        }
        if (!rightEdgeEffect.isFinished) {
            canvas.withTranslation(w + sx, sy) {
                rotate(90f, 0f, 0f)
                if (rightEdgeEffect.draw(this)) needsInvalidate = true
            }
        }
        if (needsInvalidate) {
            postInvalidateOnAnimation()
        }
    }

    override fun overScrollBy(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
        maxOverScrollX: Int,
        maxOverScrollY: Int,
        isTouchEvent: Boolean
    ): Boolean {
        val result = super.overScrollBy(
            deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY,
            maxOverScrollX, maxOverScrollY, isTouchEvent
        )
        val canAcceptOverScroll = touchPhase === TouchPipelinePhase.Tracking && isScrollMode
        if (!canAcceptOverScroll || isSelectionActive || multiTouchSeen) {
            return result
        }

        val dir = resolveOverScrollDirection(deltaX, deltaY, scrollX, scrollY, scrollRangeX, scrollRangeY)
        if (dir != null) {
            if (currentTouchX != 0f) lastTouchX = currentTouchX
            lastTouchY = currentTouchY
            touchPhase = TouchPipelinePhase.DampedNative(dir)
            dispatchSyntheticWebCancel(currentTouchX, currentTouchY)
        }
        return result
    }

    // Non-overscroll touches delegate directly to WebView via forwardTouchToWebView (super.onTouchEvent).
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.isMousePointer() && touchPhase === TouchPipelinePhase.Idle) {
            if (isChromeBlockingInput) {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    suppressMouseButtonRelease = true
                }
                return true
            }
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                suppressMouseButtonRelease = false
            }
            return forwardTouchToWebView(event)
        }
        currentTouchX = event.x
        currentTouchY = event.y

        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleActionDown(event)
            MotionEvent.ACTION_POINTER_DOWN -> handleMultiTouch(event)
            MotionEvent.ACTION_POINTER_UP -> if (!touchPhase.webCancelled) forwardTouchToWebView(event) else true
            MotionEvent.ACTION_MOVE -> handleTouchMove(event)
            MotionEvent.ACTION_UP -> handleTouchEnd(event, isCancel = false)
            MotionEvent.ACTION_CANCEL -> handleTouchEnd(event, isCancel = true)
            else -> if (touchPhase.webCancelled) true else forwardTouchToWebView(event)
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        // Android dispatches mouse ACTION_BUTTON_PRESS/RELEASE to child AndroidViews via generic
        // motion events even when a Compose scrim covers the WebView; drop the full press/release pair.
        if (shouldSuppressBlockedGenericMotion(event)) {
            return true
        }
        if (shouldHandlePagedMouseWheel(event)) {
            val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            val hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
            val wheelStep = resolvePagedWheelStep(vScroll, hScroll, isRtlProgression)
            if (wheelStep != null) {
                dispatchPagedWheelStep(wheelStep.first, wheelStep.second, event.eventTime)
                return true
            }
        }
        return forwardGenericMotionToWebView(event)
    }

    private fun shouldSuppressBlockedGenericMotion(event: MotionEvent): Boolean = when (event.actionMasked) {
        MotionEvent.ACTION_BUTTON_PRESS -> if (isChromeBlockingInput) {
            suppressMouseButtonRelease = true
            true
        } else {
            suppressMouseButtonRelease = false
            false
        }
        MotionEvent.ACTION_BUTTON_RELEASE -> if (isChromeBlockingInput || suppressMouseButtonRelease) {
            suppressMouseButtonRelease = false
            true
        } else {
            false
        }
        else -> isChromeBlockingInput
    }

    private fun shouldHandlePagedMouseWheel(event: MotionEvent): Boolean {
        if (!mouseWheelTurnEnabled || isScrollMode || isSelectionActive) return false
        if (onMouseWheelTurnPage == null) return false
        return event.actionMasked == MotionEvent.ACTION_SCROLL &&
            event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)
    }

    private fun dispatchPagedWheelStep(forward: Boolean, magnitude: Float, eventTimeMs: Long) {
        val dirSign = if (forward) 1 else -1
        val nowMs = eventTimeMs.takeIf { it > 0L } ?: SystemClock.uptimeMillis()
        if (lastWheelDirection != 0 && lastWheelDirection != dirSign) {
            accumulatedWheelAxis = 0f
            lastWheelTurnUptimeMs = 0L
        }
        if (lastWheelTurnUptimeMs > 0L && nowMs - lastWheelTurnUptimeMs < MOUSE_WHEEL_TURN_COOLDOWN_MS) {
            return
        }
        accumulatedWheelAxis += magnitude
        if (accumulatedWheelAxis >= MOUSE_WHEEL_AXIS_THRESHOLD) {
            accumulatedWheelAxis = 0f
            lastWheelDirection = dirSign
            lastWheelTurnUptimeMs = nowMs
            onMouseWheelTurnPage?.invoke(forward)
        } else {
            lastWheelDirection = dirSign
        }
    }

    fun notifyOverscrollExited() {
        val phase = touchPhase
        if (phase is TouchPipelinePhase.DampedNative) {
            lastPullDirection = phase.direction
            touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = false)
        }
        finishAllEdgeEffects()
    }

    fun cancelActiveEdgeCompetingGesture() {
        when (touchPhase) {
            is TouchPipelinePhase.DampedNative -> {
                touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = true)
                onOverscrollReset?.invoke()
                finishAllEdgeEffects()
            }
            is TouchPipelinePhase.PageTurnNative -> {
                touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = true)
                finishPageTurnDrag(currentTouchX, currentTouchY, cancelled = true)
            }
            TouchPipelinePhase.Tracking -> {
                touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = true)
                dispatchSyntheticWebCancel(currentTouchX, currentTouchY)
                recyclePageTurnVelocityTracker()
            }
            TouchPipelinePhase.Idle,
            is TouchPipelinePhase.NativePostCancelIdle -> Unit
        }
    }

    fun resetOverscrollState() {
        touchPhase = TouchPipelinePhase.Idle
        horizontalDecided = false
        multiTouchSeen = false
        touchMovedBeyondSlop = false
        lastPullDirection = null
        recyclePageTurnVelocityTracker()
        lastDownTimeMs = 0L
        downX = 0f
        downY = 0f
        lastTouchX = 0f
        lastTouchY = 0f
        currentTouchX = 0f
        currentTouchY = 0f
        finishAllEdgeEffects()
        onOverscrollPullDelta = null
        onOverscrollRelease = null
        onOverscrollReset = null
        onNativePageTurnDown = null
        onNativePageTurnDragStart = null
        onNativePageTurnDragMove = null
        onNativePageTurnDragEnd = null
        onSelectionAction = null
        onTouchActiveChanged = null
        onMouseWheelTurnPage = null
        lastWheelTurnUptimeMs = 0L
        lastWheelDirection = 0
        accumulatedWheelAxis = 0f
        canPullPrev = false
        canPullNext = false
        isAtFirstPageInChapter = true
        isAtLastPageInChapter = true
        isScrollMode = false
        isVerticalWriting = false
        isRtlProgression = false
        isSelectionActive = false
        useNativePageTurn = false
        canNativeCrossChapterPrev = false
        canNativeCrossChapterNext = false
        mouseWheelTurnEnabled = true
        isChromeBlockingInput = false
        suppressMouseButtonRelease = false
    }

    // endregion

    // region 2. Zero-Allocation Touch Pipeline

    private fun handleActionDown(event: MotionEvent): Boolean {
        lastDownTimeMs = event.downTime
        recyclePageTurnVelocityTracker()
        val mayUseNativeTurn = !isScrollMode &&
            (useNativePageTurn || canNativeCrossChapterPrev || canNativeCrossChapterNext)
        if (mayUseNativeTurn) {
            pageTurnVelocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
            onNativePageTurnDown?.invoke()
        }
        when (touchPhase) {
            is TouchPipelinePhase.DampedNative -> {
                onOverscrollReset?.invoke()
                finishAllEdgeEffects()
            }
            is TouchPipelinePhase.PageTurnNative -> {
                onNativePageTurnDragEnd?.invoke(event.x, event.y, 0f, true)
            }
            is TouchPipelinePhase.NativePostCancelIdle -> finishAllEdgeEffects()
            TouchPipelinePhase.Idle,
            TouchPipelinePhase.Tracking -> Unit
        }
        downX = event.x
        downY = event.y
        lastTouchX = event.x
        lastTouchY = event.y
        horizontalDecided = false
        multiTouchSeen = false
        touchMovedBeyondSlop = false
        lastPullDirection = null
        touchPhase = TouchPipelinePhase.Tracking
        onTouchActiveChanged?.invoke(true, false)
        return forwardTouchToWebView(event)
    }

    private fun handleMultiTouch(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        if (!touchMovedBeyondSlop &&
            (abs(x - downX) >= touchSlop || abs(y - downY) >= touchSlop)
        ) {
            touchMovedBeyondSlop = true
        }
        return when (touchPhase) {
            TouchPipelinePhase.Idle -> forwardTouchToWebView(event)
            TouchPipelinePhase.Tracking -> {
                lastTouchX = x
                lastTouchY = y
                horizontalDecided = true
                multiTouchSeen = true
                forwardTouchToWebView(event)
            }
            is TouchPipelinePhase.DampedNative -> {
                lastTouchX = x
                lastTouchY = y
                lastPullDirection = null
                touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = true)
                onOverscrollReset?.invoke()
                releaseAllEdgeEffects()
                true
            }
            is TouchPipelinePhase.PageTurnNative -> {
                lastTouchX = x
                lastTouchY = y
                lastPullDirection = null
                touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = true)
                finishPageTurnDrag(x, y, cancelled = true)
                true
            }
            is TouchPipelinePhase.NativePostCancelIdle -> {
                lastTouchX = x
                lastTouchY = y
                lastPullDirection = null
                touchPhase = TouchPipelinePhase.NativePostCancelIdle(multiTouchLocked = true)
                true
            }
        }
    }

    private fun handleTouchMove(event: MotionEvent): Boolean {
        pageTurnVelocityTracker?.addMovement(event)
        if (event.pointerCount > 1) {
            return handleMultiTouch(event)
        }
        val x = event.x
        val y = event.y
        if (!touchMovedBeyondSlop &&
            (abs(x - downX) >= touchSlop || abs(y - downY) >= touchSlop)
        ) {
            touchMovedBeyondSlop = true
        }

        return when (val phase = touchPhase) {
            TouchPipelinePhase.Idle -> forwardTouchToWebView(event)

            TouchPipelinePhase.Tracking -> handleTrackingMove(event, x, y)

            is TouchPipelinePhase.PageTurnNative -> {
                lastTouchX = x
                lastTouchY = y
                onNativePageTurnDragMove?.invoke(x, y)
                true
            }

            is TouchPipelinePhase.DampedNative -> {
                val framePull = framePullForDirection(phase.direction, x - lastTouchX, y - lastTouchY)
                lastTouchX = x
                lastTouchY = y
                applyDampedPullStep(event, phase.direction, framePull, sendWebCancel = false)
                true
            }

            is TouchPipelinePhase.NativePostCancelIdle -> {
                val dir = lastPullDirection
                val deltaX = x - lastTouchX
                val deltaY = y - lastTouchY
                lastTouchX = x
                lastTouchY = y
                val canResumeDamped = dir != null && !phase.multiTouchLocked && !isSelectionActive
                if (canResumeDamped && canPullInDirection(dir)) {
                    val framePull = framePullForDirection(dir, deltaX, deltaY)
                    if (framePull > 0f) {
                        touchPhase = TouchPipelinePhase.DampedNative(dir)
                        applyDampedPullStep(event, dir, framePull, sendWebCancel = false)
                        return true
                    }
                }
                true
            }
        }
    }

    private fun handleTrackingMove(event: MotionEvent, x: Float, y: Float): Boolean {
        val deltaX = x - lastTouchX
        val deltaY = y - lastTouchY
        lastTouchX = x
        lastTouchY = y

        val allowDirectHorizontalPull = !isScrollMode ||
            (isVerticalWriting && isAtFirstPageInChapter && isAtLastPageInChapter)
        val blockedForDirectPull = !allowDirectHorizontalPull || horizontalDecided
        if (blockedForDirectPull || multiTouchSeen || isSelectionActive) {
            return forwardTouchToWebView(event)
        }

        val totalDx = x - downX
        val absDx = abs(totalDx)
        val absDy = abs(y - downY)
        val slop = touchSlop.toFloat()
        if (absDx < slop && absDy < slop) {
            return forwardTouchToWebView(event)
        }

        horizontalDecided = true
        if (absDx <= absDy) {
            return forwardTouchToWebView(event)
        }

        val activatedDir = resolveHorizontalPullDirection(totalDx)
        if (activatedDir != null) {
            touchPhase = TouchPipelinePhase.DampedNative(activatedDir)
            applyDampedPullStep(event, activatedDir, framePullForDirection(activatedDir, deltaX, deltaY), sendWebCancel = true)
            return true
        }

        if (!isScrollMode) {
            val forward = PageTurnMath.isForwardDrag(totalDx, isRtlProgression)
            val atBoundary = if (forward) isAtLastPageInChapter else isAtFirstPageInChapter
            val allowNativeTurn = if (atBoundary) {
                if (forward) canNativeCrossChapterNext else canNativeCrossChapterPrev
            } else {
                useNativePageTurn
            }
            if (allowNativeTurn && onNativePageTurnDragStart?.invoke(forward, downX, downY, x, y) == true) {
                touchPhase = TouchPipelinePhase.PageTurnNative(forward)
                cancelWebTouchPipeline(event)
                return true
            }
        }

        return forwardTouchToWebView(event)
    }

    private fun handleTouchEnd(event: MotionEvent, isCancel: Boolean): Boolean {
        val phase = touchPhase
        touchPhase = TouchPipelinePhase.Idle
        val didDrag = touchMovedBeyondSlop
        touchMovedBeyondSlop = false
        onTouchActiveChanged?.invoke(false, didDrag)
        return when (phase) {
            TouchPipelinePhase.Idle,
            TouchPipelinePhase.Tracking -> {
                recyclePageTurnVelocityTracker()
                forwardTouchToWebView(event)
            }
            is TouchPipelinePhase.DampedNative -> {
                recyclePageTurnVelocityTracker()
                if (isCancel) onOverscrollReset?.invoke() else onOverscrollRelease?.invoke()
                releaseAllEdgeEffects()
                true
            }
            is TouchPipelinePhase.PageTurnNative -> {
                finishPageTurnDrag(event.x, event.y, cancelled = isCancel)
                true
            }
            is TouchPipelinePhase.NativePostCancelIdle -> {
                recyclePageTurnVelocityTracker()
                if (isCancel || phase.multiTouchLocked) onOverscrollReset?.invoke() else onOverscrollRelease?.invoke()
                releaseAllEdgeEffects()
                true
            }
        }
    }

    private fun applyDampedPullStep(
        event: MotionEvent,
        direction: DampedPullDirection,
        framePullPx: Float,
        sendWebCancel: Boolean,
    ) {
        if (sendWebCancel) {
            cancelWebTouchPipeline(event)
        }
        if (framePullPx > 0f || !sendWebCancel) {
            val threshold = DampedOverscrollMath.thresholdPx(resources.displayMetrics.density, pullThresholdDp)
            val deltaPull = onOverscrollPullDelta?.invoke(framePullPx, direction, threshold) ?: 0f
            if (touchPhase is TouchPipelinePhase.DampedNative) {
                applyEdgeEffectPull(direction, deltaPull, event.x, event.y)
            }
        }
    }

    private fun resolveOverScrollDirection(
        deltaX: Int,
        deltaY: Int,
        scrollX: Int,
        scrollY: Int,
        scrollRangeX: Int,
        scrollRangeY: Int,
    ): DampedPullDirection? = if (isVerticalWriting) {
        resolveHorizontalOverScrollDirection(deltaX, scrollX, scrollRangeX)
    } else {
        resolveVerticalOverScrollDirection(deltaY, scrollY, scrollRangeY)
    }

    private fun resolveHorizontalOverScrollDirection(
        deltaX: Int,
        scrollX: Int,
        scrollRangeX: Int,
    ): DampedPullDirection? {
        val isAtLeft = scrollX <= OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollX + deltaX <= 0)
        val isAtRight = scrollX >= scrollRangeX - OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollX + deltaX >= scrollRangeX)
        val canPullRight = if (isRtlProgression) canPullNext else canPullPrev
        val canPullLeft = if (isRtlProgression) canPullPrev else canPullNext
        return when {
            isAtLeft && deltaX < 0 && canPullRight -> DampedPullDirection.Right
            isAtRight && deltaX > 0 && canPullLeft -> DampedPullDirection.Left
            else -> null
        }
    }

    private fun resolveVerticalOverScrollDirection(
        deltaY: Int,
        scrollY: Int,
        scrollRangeY: Int,
    ): DampedPullDirection? {
        val isAtTop = scrollY <= OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollY + deltaY <= 0)
        val isAtBottom = scrollY >= scrollRangeY - OVER_SCROLL_EDGE_TOLERANCE_PX || (scrollY + deltaY >= scrollRangeY)
        return when {
            isAtTop && deltaY < 0 && canPullPrev -> DampedPullDirection.Down
            isAtBottom && deltaY > 0 && canPullNext -> DampedPullDirection.Up
            else -> null
        }
    }

    private fun resolveHorizontalPullDirection(totalDx: Float): DampedPullDirection? {
        val pullingRight = totalDx > 0f
        val pullingTowardNext = if (isRtlProgression) pullingRight else !pullingRight
        return when {
            pullingTowardNext && isAtLastPageInChapter && canPullNext ->
                if (pullingRight) DampedPullDirection.Right else DampedPullDirection.Left
            !pullingTowardNext && isAtFirstPageInChapter && canPullPrev ->
                if (pullingRight) DampedPullDirection.Right else DampedPullDirection.Left
            else -> null
        }
    }

    private fun canPullInDirection(dir: DampedPullDirection): Boolean = when (dir) {
        DampedPullDirection.Up -> isScrollMode && !isVerticalWriting && canPullNext
        DampedPullDirection.Down -> isScrollMode && !isVerticalWriting && canPullPrev
        DampedPullDirection.Left,
        DampedPullDirection.Right -> {
            if (isScrollMode && !isVerticalWriting) {
                false
            } else {
                val isNextDir = dir.isNextChapter(isRtlProgression)
                if (isNextDir) {
                    (isScrollMode || isAtLastPageInChapter) && canPullNext
                } else {
                    (isScrollMode || isAtFirstPageInChapter) && canPullPrev
                }
            }
        }
    }

    private fun finishPageTurnDrag(x: Float, y: Float, cancelled: Boolean) {
        val velocityX = pageTurnVelocityTracker?.let { tracker ->
            tracker.computeCurrentVelocity(1000)
            tracker.xVelocity
        } ?: 0f
        recyclePageTurnVelocityTracker()
        onNativePageTurnDragEnd?.invoke(x, y, velocityX, cancelled)
    }

    private fun recyclePageTurnVelocityTracker() {
        pageTurnVelocityTracker?.recycle()
        pageTurnVelocityTracker = null
    }

    private fun dispatchSyntheticWebCancel(x: Float, y: Float) {
        val cancelEvent = MotionEvent.obtain(lastDownTimeMs, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x, y, 0)
        forwardTouchToWebView(cancelEvent)
        cancelEvent.recycle()
    }

    private fun cancelWebTouchPipeline(sourceEvent: MotionEvent) {
        val cancelEvent = MotionEvent.obtain(sourceEvent)
        cancelEvent.action = MotionEvent.ACTION_CANCEL
        forwardTouchToWebView(cancelEvent)
        cancelEvent.recycle()
    }

    private fun applyEdgeEffectPull(
        dir: DampedPullDirection,
        deltaPullPx: Float,
        touchX: Float,
        touchY: Float,
    ) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val xRatio = (touchX / w).coerceIn(0f, 1f)
        val yRatio = (touchY / h).coerceIn(0f, 1f)
        val pullY = (deltaPullPx / h) * EDGE_EFFECT_PULL_GAIN
        val pullX = (deltaPullPx / w) * EDGE_EFFECT_PULL_GAIN
        when (dir) {
            DampedPullDirection.Up -> EdgeEffectCompat.onPullDistance(bottomEdgeEffect, pullY, 1f - xRatio)
            DampedPullDirection.Down -> EdgeEffectCompat.onPullDistance(topEdgeEffect, pullY, xRatio)
            DampedPullDirection.Left -> EdgeEffectCompat.onPullDistance(rightEdgeEffect, pullX, yRatio)
            DampedPullDirection.Right -> EdgeEffectCompat.onPullDistance(leftEdgeEffect, pullX, 1f - yRatio)
        }
        postInvalidateOnAnimation()
    }

    private fun hasActiveEdgeEffect(): Boolean =
        !topEdgeEffect.isFinished ||
            !bottomEdgeEffect.isFinished ||
            !leftEdgeEffect.isFinished ||
            !rightEdgeEffect.isFinished

    private fun finishAllEdgeEffects() {
        if (!hasActiveEdgeEffect()) return
        topEdgeEffect.finish()
        bottomEdgeEffect.finish()
        leftEdgeEffect.finish()
        rightEdgeEffect.finish()
        postInvalidateOnAnimation()
    }

    private fun releaseAllEdgeEffects() {
        if (!hasActiveEdgeEffect()) return
        topEdgeEffect.onRelease()
        bottomEdgeEffect.onRelease()
        leftEdgeEffect.onRelease()
        rightEdgeEffect.onRelease()
        postInvalidateOnAnimation()
    }

    // endregion
}

// region 3. Touch Pipeline State & Math Helpers

/**
 * 单次手势（ACTION_DOWN 至 ACTION_UP/ACTION_CANCEL）的触摸所有权阶段。
 *
 * 硬不变量：一旦向 Chromium 派发 `ACTION_CANCEL`（[webCancelled] == true），该手势序列后续任何
 * `MOVE`、`POINTER_*`、`UP` 或 `CANCEL` 严禁回流至 `WebView.onTouchEvent`，直至下一轮 `ACTION_DOWN`。
 */
sealed interface TouchPipelinePhase {
    val webCancelled: Boolean

    data object Idle : TouchPipelinePhase {
        override val webCancelled: Boolean get() = false
    }

    data object Tracking : TouchPipelinePhase {
        override val webCancelled: Boolean get() = false
    }

    data class DampedNative(val direction: DampedPullDirection) : TouchPipelinePhase {
        override val webCancelled: Boolean get() = true
    }

    data class PageTurnNative(val forward: Boolean) : TouchPipelinePhase {
        override val webCancelled: Boolean get() = true
    }

    data class NativePostCancelIdle(val multiTouchLocked: Boolean = false) : TouchPipelinePhase {
        override val webCancelled: Boolean get() = true
    }
}

private fun MotionEvent.isMousePointer(): Boolean =
    pointerCount > 0 && getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE

internal fun resolvePagedWheelStep(
    vScroll: Float,
    hScroll: Float,
    isRtlProgression: Boolean,
): Pair<Boolean, Float>? {
    val absV = abs(vScroll)
    val absH = abs(hScroll)
    if (absV == 0f && absH == 0f) return null
    return if (absV >= absH) {
        (vScroll < 0f) to absV
    } else {
        val forward = if (isRtlProgression) hScroll < 0f else hScroll > 0f
        forward to absH
    }
}

private fun framePullForDirection(
    dir: DampedPullDirection,
    deltaX: Float,
    deltaY: Float,
): Float = when (dir) {
    DampedPullDirection.Up -> -deltaY
    DampedPullDirection.Down -> deltaY
    DampedPullDirection.Left -> -deltaX
    DampedPullDirection.Right -> deltaX
}

// endregion
