package com.dollchestra.aperire.ui.reader.engine

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.Choreographer
import android.view.PixelCopy
import android.view.View
import android.webkit.WebView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PageTurnLayerMode
import com.dollchestra.aperire.domain.reader.PageTurnMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

// region 1. Public State & Contracts

@Immutable
internal data class PageSnapshotKey(
    val chapterIndex: Int,
    val currentPage: Int,
    val totalPages: Int,
    val styleSignature: Int,
    val width: Int,
    val height: Int,
)

internal fun PageSnapshotKey.fullPageRect(left: Int, top: Int, windowWidth: Int, windowHeight: Int): Rect? {
    // The overlay maps the entire bitmap to the page. A clipped capture would stretch the visible strip.
    if (width <= 1 || height <= 1) return null
    if (left < 0 || top < 0) return null
    if (width > windowWidth - left || height > windowHeight - top) return null
    return Rect(left, top, left + width, top + height)
}

internal class ActivePageTurnState(
    val animation: PageTurnAnimation,
    val layerMode: PageTurnLayerMode,
    val forward: Boolean,
    val isRtl: Boolean,
    val bitmap: Bitmap,
    initialProgress: Float,
    initialAnchorYFraction: Float,
    initialWebUnderlayReady: Boolean = layerMode == PageTurnLayerMode.OverlayIn,
    val isChapterTurn: Boolean = false,
    val originChapterIndex: Int = -1,
    val targetChapterIndex: Int = -1,
) {
    var progress: Float by mutableFloatStateOf(initialProgress)
    var anchorYFraction: Float by mutableFloatStateOf(initialAnchorYFraction)
    var isWebUnderlayReady: Boolean by mutableStateOf(initialWebUnderlayReady)
    var isHoldingForWebPaint: Boolean = false
    val imageBitmap: ImageBitmap by lazy(LazyThreadSafetyMode.NONE) { bitmap.asImageBitmap() }
}

internal interface NativePageTurnHost {
    val currentAnimation: PageTurnAnimation
    val isPagedMode: Boolean
    val isRtlProgression: Boolean
    val isCaptureAllowed: Boolean
    val isAtFirstPageInChapter: Boolean
    val isAtLastPageInChapter: Boolean
    val density: Float
    val overlayWidthPx: Float
        get() = captureView?.width?.toFloat() ?: webView?.width?.toFloat() ?: 0f
    val webView: ReaderWebView?
    val captureView: View?
        get() = webView
    fun canNativeChapterTurn(forward: Boolean): Boolean = false
    fun turnWebPage(forward: Boolean, instant: Boolean, silent: Boolean)
    fun onChapterBoundaryTurn(forward: Boolean): Boolean = false
    fun onRevertChapterTurn(chapterIndex: Int, toEnd: Boolean): Boolean = false
    fun performTurnHaptic()
}

// endregion

// region 2. Controller Implementation

/**
 * Native GPU 快照翻页控制器（章内 + 跨章统一状态机）：
 * - 通过 GPU `PixelCopy` 获取与硬件合成器像素一致的书页快照，受净空门禁与 VSync 稳定帧保护；
 * - 统一承接 `Cover`/`Curl`/`Fade` 全量翻页及 `Slide` 边界跨章（`Slide` 章内不抓屏、零内存常驻）；
 * - 跨章翻页绑定 `NAV_ACK` + `WebView.postVisualStateCallback` 门禁，支持拖拽取消无感回退原章。
 */
internal class NativePageTurnController(
    private val scope: CoroutineScope,
    private val host: NativePageTurnHost,
) {
    var activeTransition: ActivePageTurnState? by mutableStateOf(null)
        private set

    private val snapshots = PageSnapshotStore(
        activeBitmapProvider = { activeTransition?.bitmap },
        isCaptureAllowedProvider = { host.isCaptureAllowed },
    )
    private val animator = PageTurnAnimator(scope)
    private val paintGate = WebPaintSyncGate(scope)

    private var knownChapterIndex: Int = -1
    private var knownCurrentPage: Int = 1
    private var knownTotalPages: Int = 1
    private var styleSignature: Int = 0

    private var dragDownX: Float = 0f
    private var dragDownY: Float = 0f
    private var isDragging: Boolean = false
    private data class TurnRequest(val forward: Boolean, val anchorY: Float)
    private data class PendingDrag(val forward: Boolean, val downX: Float, val downY: Float)

    private var pendingTurn: TurnRequest? = null
    private var pendingDrag: PendingDrag? = null
    private var captureRequestGeneration: Long? = null
    private var pendingSelfChapterSeeks: Int = 0

    private var transitionGeneration: Long = 0L
    private var idleTrimJob: Job? = null
    private var isDisposed: Boolean = false

    fun updateStyleSignature(signature: Int) {
        if (styleSignature == signature) return
        pendingTurn = null
        pendingDrag = null
        styleSignature = signature
        snapshots.invalidate(clearPrev = true)
        scheduleIdleCapture()
    }

    fun onChromeOrCoverChanged(captureAllowed: Boolean) {
        if (!captureAllowed) {
            pendingTurn = null
            pendingDrag = null
            snapshots.cancelPendingCaptures()
            return
        }
        if (activeTransition == null) {
            scheduleIdleCapture()
        }
    }

    fun consumeSelfInitiatedChapterSeek(): Boolean {
        if (pendingSelfChapterSeeks > 0) {
            pendingSelfChapterSeeks -= 1
            return true
        }
        return false
    }

    fun onChapterNavigationAck(chapterIndex: Int, success: Boolean) {
        if (isDisposed) return
        val state = activeTransition ?: return
        if (!state.isChapterTurn) return
        val expectedChapter = if (state.isHoldingForWebPaint) {
            state.originChapterIndex
        } else {
            state.targetChapterIndex
        }
        if (expectedChapter >= 0 && chapterIndex != expectedChapter) return
        val gen = transitionGeneration
        if (!success) {
            if (state.isHoldingForWebPaint) {
                clearActiveOverlay(gen)
            } else {
                cancelAndClear()
            }
            return
        }
        paintGate.onChapterNavAck(
            webView = host.webView,
            isValid = { isTransitionActive(state, gen) },
        )
        knownChapterIndex = chapterIndex
    }

    fun onPageVisualSettled(chapterIndex: Int, currentPage: Int, totalPages: Int) {
        val chapterChanged = knownChapterIndex >= 0 && knownChapterIndex != chapterIndex
        knownChapterIndex = chapterIndex
        knownCurrentPage = currentPage
        knownTotalPages = totalPages
        if (activeTransition != null || isDragging) return
        if (chapterChanged || !shouldMaintainIdleSnapshot()) {
            snapshots.invalidate(clearPrev = true)
        }
        if (shouldMaintainIdleSnapshot()) {
            scheduleIdleCapture()
        }
    }

    fun onTouchDown() {
        if (isDisposed) return
        pendingDrag = null
        if (activeTransition != null || isCapturingTurn()) return
        val wv = host.webView ?: return
        if (!shouldMaintainIdleSnapshot() || !host.isCaptureAllowed || !paintGate.isOverlaySurfaceClear) return
        val captureTarget = resolveCaptureView(wv)
        val expected = currentExpectedKey(captureTarget) ?: return
        if (snapshots.currentBitmapFor(expected) == null) {
            snapshots.captureNow(captureTarget, expected, snapshots.nextGeneration())
        }
    }

    fun beginDrag(
        forward: Boolean,
        downX: Float,
        downY: Float,
        currentX: Float,
        currentY: Float,
    ): Boolean {
        if (isDisposed || !host.isPagedMode || !host.isCaptureAllowed) return false
        val anim = host.currentAnimation
        if (anim == PageTurnAnimation.None) return false
        val wv = host.webView ?: return false
        val width = resolveViewportWidth(wv)
        val height = wv.height.toFloat()
        if (width <= 1f || height <= 1f) return false

        val isChapterTurn = isAtChapterBoundaryFor(forward)
        if (isChapterTurn) {
            if (!host.canNativeChapterTurn(forward)) return false
        } else if (!anim.usesNativeSnapshot) {
            return false
        }

        val expectedKey = currentExpectedKey(resolveCaptureView(wv)) ?: return false
        val resolved = if (activeTransition == null && !isCapturingTurn()) {
            resolveTransitionSource(anim, forward, expectedKey, isChapterTurn)
        } else {
            null
        }
        if (resolved == null) {
            // Keep ownership of the gesture while PixelCopy or the previous page handoff is pending.
            pendingDrag = PendingDrag(forward, downX, downY)
            return true
        }
        pendingDrag = null

        val isRtl = host.isRtlProgression
        val initialProgress = PageTurnMath.computeDragProgress(
            dx = currentX - downX,
            viewportWidth = width,
            forward = forward,
            isRtl = isRtl,
        )
        val anchorY = (currentY / height).coerceIn(0.08f, 0.92f)
        val needsWebReveal = resolved.first == PageTurnLayerMode.Reveal

        transitionGeneration += 1L
        val gen = transitionGeneration
        isDragging = true
        dragDownX = downX
        dragDownY = downY

        val originChapter = knownChapterIndex
        val state = ActivePageTurnState(
            animation = anim,
            layerMode = resolved.first,
            forward = forward,
            isRtl = isRtl,
            bitmap = resolved.second,
            initialProgress = initialProgress,
            initialAnchorYFraction = anchorY,
            initialWebUnderlayReady = !needsWebReveal,
            isChapterTurn = isChapterTurn,
            originChapterIndex = originChapter,
            targetChapterIndex = if (isChapterTurn) (if (forward) originChapter + 1 else originChapter - 1) else -1,
        )
        snapshots.cancelPendingCaptures()
        activateTransition(state)

        if (needsWebReveal) {
            if (isChapterTurn) {
                if (!dispatchSelfChapterBoundaryTurn(forward)) {
                    clearTransitionRuntimeState()
                    return false
                }
                awaitChapterUnderlayReady(state, gen)
            } else {
                host.turnWebPage(forward = forward, instant = true, silent = true)
                awaitWebUnderlayReady(state, gen)
            }
        }
        return true
    }

    fun updateDrag(x: Float, y: Float) {
        pendingDrag?.let { drag ->
            if (activeTransition == null && !isCapturingTurn()) {
                beginDrag(drag.forward, drag.downX, drag.downY, x, y)
            }
            return
        }
        val state = activeTransition ?: return
        if (!isDragging) return
        val wv = host.webView ?: return
        val width = resolveViewportWidth(wv)
        val height = wv.height.toFloat().coerceAtLeast(1f)
        state.progress = PageTurnMath.computeDragProgress(
            dx = x - dragDownX,
            viewportWidth = width,
            forward = state.forward,
            isRtl = state.isRtl,
        )
        state.anchorYFraction = (y / height).coerceIn(0.08f, 0.92f)
    }

    fun endDrag(x: Float, y: Float, velocityXPxPerSec: Float, cancelled: Boolean) {
        pendingDrag?.let { drag ->
            pendingDrag = null
            if (cancelled || !host.isCaptureAllowed) return
            val webView = host.webView ?: return
            val width = resolveViewportWidth(webView)
            if (shouldCommitDrag(drag.forward, x - drag.downX, velocityXPxPerSec, width, host.isRtlProgression)) {
                requestProgrammaticTurn(drag.forward, y / webView.height.coerceAtLeast(1))
            }
            return
        }
        val state = activeTransition ?: run {
            isDragging = false
            return
        }
        if (!isDragging) return
        isDragging = false

        val wv = host.webView
        val width = resolveViewportWidth(wv)
        val height = wv?.height?.toFloat()?.coerceAtLeast(1f) ?: 1920f
        val finalProgress = PageTurnMath.computeDragProgress(
            dx = x - dragDownX,
            viewportWidth = width,
            forward = state.forward,
            isRtl = state.isRtl,
        )
        state.progress = finalProgress
        state.anchorYFraction = (y / height).coerceIn(0.08f, 0.92f)

        val shouldCommit = !cancelled && shouldCommitDrag(state.forward, x - dragDownX, velocityXPxPerSec, width, state.isRtl)
        val absVelocity = abs(velocityXPxPerSec)
        if (state.layerMode == PageTurnLayerMode.Reveal && !state.isWebUnderlayReady) {
            if (shouldCommit) {
                paintGate.setPendingUnderlayAction {
                    animateActiveTo(
                        state = state,
                        commit = true,
                        absVelocityPxPerSec = absVelocity,
                        viewportWidth = width,
                        isProgrammaticTap = false,
                    )
                }
            } else {
                paintGate.cancelRevealWait()
                state.progress = 0f
                completeTransition(state, commit = false, gen = transitionGeneration)
            }
            return
        }
        animateActiveTo(
            state = state,
            commit = shouldCommit,
            absVelocityPxPerSec = absVelocity,
            viewportWidth = width,
            isProgrammaticTap = false,
        )
    }

    private fun shouldCommitDrag(forward: Boolean, dx: Float, velocity: Float, width: Float, rtl: Boolean): Boolean =
        PageTurnMath.shouldCommitTurn(
            progress = PageTurnMath.computeDragProgress(dx, width, forward, rtl),
            directedVelocityPxPerSec = PageTurnMath.computeDirectedVelocity(velocity, forward, rtl),
            density = host.density,
        )

    fun requestProgrammaticTurn(
        forward: Boolean,
        tapFractionY: Float = 0.68f,
    ) {
        if (isDisposed) return
        if (activeTransition != null || isCapturingTurn()) {
            pendingTurn = TurnRequest(forward, tapFractionY)
            return
        }
        val anim = host.currentAnimation
        val isChapterTurn = isAtChapterBoundaryFor(forward)

        if (isChapterTurn) {
            val canAnimateChapter = anim != PageTurnAnimation.None &&
                host.canNativeChapterTurn(forward) &&
                host.isCaptureAllowed
            if (!canAnimateChapter) {
                host.onChapterBoundaryTurn(forward)
                return
            }
        } else {
            if (!isNativeInChapterActive()) {
                host.turnWebPage(forward = forward, instant = false, silent = false)
                return
            }
            if (!host.isCaptureAllowed) {
                host.turnWebPage(forward = forward, instant = true, silent = false)
                return
            }
        }

        val wv = host.webView
        if (wv == null || wv.width <= 1 || wv.height <= 1) {
            fallbackDirectTurn(forward, isChapterTurn, instant = false)
            return
        }

        val expectedKey = currentExpectedKey(resolveCaptureView(wv))
        if (expectedKey == null) {
            fallbackDirectTurn(forward, isChapterTurn, instant = false)
            return
        }

        val resolved = resolveTransitionSource(anim, forward, expectedKey, isChapterTurn)
        if (resolved != null) {
            startProgrammaticAnimation(
                anim = anim,
                layerMode = resolved.first,
                forward = forward,
                bitmap = resolved.second,
                anchorYFraction = tapFractionY,
                viewportWidth = resolveViewportWidth(wv),
                isChapterTurn = isChapterTurn,
            )
            return
        }

        captureAndStartProgrammaticTurn(
            webView = wv,
            anim = anim,
            forward = forward,
            tapFractionY = tapFractionY,
            isChapterTurn = isChapterTurn,
            waitForSurfaceClear = !paintGate.isOverlaySurfaceClear,
        )
    }

    fun cancelAndClear() {
        pendingTurn = null
        pendingDrag = null
        if (isCapturingTurn()) snapshots.cancelPendingCaptures()
        transitionGeneration += 1L
        pendingSelfChapterSeeks = 0
        clearTransitionRuntimeState()
    }

    fun clearSnapshots() {
        cancelIdleTrim()
        snapshots.invalidate(clearPrev = true)
    }

    fun trimIdleSnapshots(clearCurrent: Boolean = false) {
        cancelIdleTrim()
        snapshots.trimIdle(clearCurrent = clearCurrent)
    }

    fun dispose() {
        isDisposed = true
        cancelIdleTrim()
        cancelAndClear()
        snapshots.dispose()
    }

    private fun cancelIdleTrim() {
        idleTrimJob?.cancel()
        idleTrimJob = null
    }

    private fun scheduleIdleSnapshotTrim() {
        cancelIdleTrim()
        if (isDisposed || !snapshots.hasAuxiliaryBitmaps()) return
        idleTrimJob = scope.launch {
            delay(IDLE_SNAPSHOT_TRIM_DELAY_MS)
            if (!isDisposed && activeTransition == null && !isDragging) {
                snapshots.trimIdle(clearCurrent = false)
            }
        }
    }

    private fun activateTransition(state: ActivePageTurnState) {
        paintGate.onOverlayMounted()
        activeTransition = state
    }

    private fun deactivateTransition() {
        val wasActive = activeTransition != null
        activeTransition = null
        if (wasActive) {
            paintGate.onOverlayCleared { !isDisposed && activeTransition == null }
        }
    }

    private fun clearTransitionRuntimeState() {
        pendingTurn = null
        pendingDrag = null
        animator.cancel()
        paintGate.cancelAllWaits()
        isDragging = false
        deactivateTransition()
    }

    // endregion

    // region 3. Animation & Zero-Flicker Handoff

    private fun isNativeInChapterActive(): Boolean =
        host.isPagedMode && host.currentAnimation.usesNativeSnapshot

    private fun isAtChapterBoundaryFor(forward: Boolean): Boolean =
        host.isPagedMode &&
            knownChapterIndex >= 0 &&
            (if (forward) host.isAtLastPageInChapter else host.isAtFirstPageInChapter)

    private fun shouldMaintainIdleSnapshot(): Boolean {
        if (!host.isPagedMode) return false
        return host.currentAnimation.usesNativeSnapshot
    }

    private fun fallbackDirectTurn(forward: Boolean, isChapterTurn: Boolean, instant: Boolean) {
        captureRequestGeneration = null
        pendingTurn = null
        if (isChapterTurn) {
            host.onChapterBoundaryTurn(forward)
        } else {
            host.turnWebPage(forward = forward, instant = instant, silent = false)
        }
    }

    private fun dispatchSelfChapterBoundaryTurn(forward: Boolean): Boolean {
        pendingSelfChapterSeeks += 1
        val dispatched = host.onChapterBoundaryTurn(forward)
        if (!dispatched && pendingSelfChapterSeeks > 0) {
            pendingSelfChapterSeeks -= 1
        }
        return dispatched
    }

    private fun dispatchSelfChapterRevert(originChapterIndex: Int, toEnd: Boolean): Boolean {
        if (originChapterIndex < 0) return false
        pendingSelfChapterSeeks += 1
        val dispatched = host.onRevertChapterTurn(originChapterIndex, toEnd)
        if (!dispatched && pendingSelfChapterSeeks > 0) {
            pendingSelfChapterSeeks -= 1
        }
        return dispatched
    }

    private fun resolveTransitionSource(
        anim: PageTurnAnimation,
        forward: Boolean,
        expectedKey: PageSnapshotKey,
        isChapterTurn: Boolean,
    ): Pair<PageTurnLayerMode, Bitmap>? {
        val supportsOverlayIn = !isChapterTurn &&
            !forward &&
            (anim == PageTurnAnimation.Slide || anim == PageTurnAnimation.Cover || anim == PageTurnAnimation.Curl)
        if (supportsOverlayIn) {
            snapshots.prevBitmapFor(expectedKey)?.let { return PageTurnLayerMode.OverlayIn to it }
        }
        return snapshots.currentBitmapFor(expectedKey)?.let { PageTurnLayerMode.Reveal to it }
    }

    private fun isProgrammaticCaptureValid(reqGen: Long): Boolean =
        !isDisposed && snapshots.currentGeneration == reqGen && isIdleForCapture()

    private fun isCapturingTurn(): Boolean = captureRequestGeneration == snapshots.currentGeneration

    private fun isIdleForCapture(): Boolean = activeTransition == null && !isDragging

    private fun isAnimationEligible(anim: PageTurnAnimation): Boolean =
        host.currentAnimation == anim && host.isPagedMode && host.isCaptureAllowed

    private fun isTransitionActive(state: ActivePageTurnState, gen: Long): Boolean =
        !isDisposed && transitionGeneration == gen && activeTransition === state

    private fun captureAndStartProgrammaticTurn(
        webView: ReaderWebView,
        anim: PageTurnAnimation,
        forward: Boolean,
        tapFractionY: Float,
        isChapterTurn: Boolean,
        waitForSurfaceClear: Boolean,
    ) {
        if (!host.isCaptureAllowed) {
            fallbackDirectTurn(forward, isChapterTurn, instant = true)
            return
        }
        val reqGen = snapshots.nextGeneration()
        captureRequestGeneration = reqGen
        if (!waitForSurfaceClear) {
            executeProgrammaticCapture(anim, forward, tapFractionY, isChapterTurn, reqGen)
            return
        }
        paintGate.postVisualFrames(
            webView = webView,
            extraVsyncFrames = 0,
            isValid = { !isDisposed && snapshots.currentGeneration == reqGen },
            onReady = { executeProgrammaticCapture(anim, forward, tapFractionY, isChapterTurn, reqGen) },
            onFailure = {
                if (isProgrammaticCaptureValid(reqGen)) {
                    fallbackDirectTurn(forward, isChapterTurn, instant = true)
                }
            },
        )
    }

    private fun executeProgrammaticCapture(
        anim: PageTurnAnimation,
        forward: Boolean,
        tapFractionY: Float,
        isChapterTurn: Boolean,
        reqGen: Long,
    ) {
        if (!isProgrammaticCaptureValid(reqGen)) return
        val latestWv = host.webView
        val captureTarget = latestWv?.let(::resolveCaptureView)
        if (latestWv == null || captureTarget == null) {
            fallbackDirectTurn(forward, isChapterTurn, instant = true)
            return
        }
        val latestKey = currentExpectedKey(captureTarget)
        if (latestKey == null || !isAnimationEligible(anim)) {
            fallbackDirectTurn(forward, isChapterTurn, instant = true)
            return
        }
        resolveTransitionSource(anim, forward, latestKey, isChapterTurn)?.let { cached ->
            startProgrammaticAnimation(
                anim = anim,
                layerMode = cached.first,
                forward = forward,
                bitmap = cached.second,
                anchorYFraction = tapFractionY,
                viewportWidth = resolveViewportWidth(latestWv),
                isChapterTurn = isChapterTurn,
            )
            return
        }
        snapshots.captureNow(captureTarget, latestKey, reqGen) { captured ->
            onProgrammaticCaptureFinished(latestWv, anim, forward, tapFractionY, isChapterTurn, reqGen, captured)
        }
    }

    private fun onProgrammaticCaptureFinished(
        webView: ReaderWebView,
        anim: PageTurnAnimation,
        forward: Boolean,
        tapFractionY: Float,
        isChapterTurn: Boolean,
        reqGen: Long,
        captured: Bitmap?,
    ) {
        if (!isProgrammaticCaptureValid(reqGen)) return
        captureRequestGeneration = null
        if (captured != null && isAnimationEligible(anim)) {
            startProgrammaticAnimation(
                anim = anim,
                layerMode = PageTurnLayerMode.Reveal,
                forward = forward,
                bitmap = captured,
                anchorYFraction = tapFractionY,
                viewportWidth = resolveViewportWidth(webView),
                isChapterTurn = isChapterTurn,
            )
        } else {
            fallbackDirectTurn(forward, isChapterTurn, instant = true)
        }
    }

    private fun startProgrammaticAnimation(
        anim: PageTurnAnimation,
        layerMode: PageTurnLayerMode,
        forward: Boolean,
        bitmap: Bitmap,
        anchorYFraction: Float,
        viewportWidth: Float,
        isChapterTurn: Boolean,
    ) {
        transitionGeneration += 1L
        val gen = transitionGeneration
        isDragging = false
        val needsWebReveal = layerMode == PageTurnLayerMode.Reveal
        val state = ActivePageTurnState(
            animation = anim,
            layerMode = layerMode,
            forward = forward,
            isRtl = host.isRtlProgression,
            bitmap = bitmap,
            initialProgress = 0f,
            initialAnchorYFraction = anchorYFraction.coerceIn(0.18f, 0.85f),
            initialWebUnderlayReady = !needsWebReveal,
            isChapterTurn = isChapterTurn,
            originChapterIndex = knownChapterIndex,
            targetChapterIndex = if (isChapterTurn) (if (forward) knownChapterIndex + 1 else knownChapterIndex - 1) else -1,
        )
        snapshots.cancelPendingCaptures()
        activateTransition(state)
        if (needsWebReveal) {
            val startAnimation = {
                animateActiveTo(
                    state = state,
                    commit = true,
                    absVelocityPxPerSec = 0f,
                    viewportWidth = viewportWidth,
                    isProgrammaticTap = true,
                )
            }
            if (isChapterTurn) {
                if (!dispatchSelfChapterBoundaryTurn(forward)) {
                    clearTransitionRuntimeState()
                    return
                }
                awaitChapterUnderlayReady(state, gen, startAnimation)
            } else {
                host.turnWebPage(forward = forward, instant = true, silent = true)
                awaitWebUnderlayReady(state, gen, startAnimation)
            }
        } else {
            animateActiveTo(
                state = state,
                commit = true,
                absVelocityPxPerSec = 0f,
                viewportWidth = viewportWidth,
                isProgrammaticTap = true,
            )
        }
    }

    private fun animateActiveTo(
        state: ActivePageTurnState,
        commit: Boolean,
        absVelocityPxPerSec: Float,
        viewportWidth: Float,
        isProgrammaticTap: Boolean,
    ) {
        val gen = transitionGeneration
        if (commit) host.performTurnHaptic()
        animator.animate(
            state = state,
            commit = commit,
            absVelocityPxPerSec = absVelocityPxPerSec,
            viewportWidth = viewportWidth,
            isProgrammaticTap = isProgrammaticTap,
            isCurrent = { transitionGeneration == gen },
            onFinished = { completeTransition(state, commit, gen) },
        )
    }

    private fun completeTransition(
        state: ActivePageTurnState,
        commit: Boolean,
        gen: Long,
    ) {
        when (state.layerMode) {
            PageTurnLayerMode.Reveal -> {
                if (commit) {
                    if (state.isChapterTurn) {
                        snapshots.invalidate(clearPrev = true)
                    } else if (state.forward) {
                        snapshots.promoteCurrentToPrev()
                    }
                    clearActiveOverlay(gen)
                } else {
                    state.isHoldingForWebPaint = true
                    if (state.isChapterTurn) {
                        val reverted = dispatchSelfChapterRevert(
                            originChapterIndex = state.originChapterIndex,
                            toEnd = state.forward,
                        )
                        if (!reverted) {
                            clearActiveOverlay(gen)
                        } else {
                            awaitChapterPaintThenRelease(gen) { clearActiveOverlay(gen) }
                        }
                    } else {
                        host.turnWebPage(forward = !state.forward, instant = true, silent = true)
                        awaitWebPaintThenRelease(gen) { clearActiveOverlay(gen) }
                    }
                }
            }

            PageTurnLayerMode.OverlayIn -> {
                if (!commit) {
                    clearActiveOverlay(gen)
                } else {
                    state.isHoldingForWebPaint = true
                    host.turnWebPage(forward = false, instant = true, silent = true)
                    awaitWebPaintThenRelease(gen) {
                        snapshots.promotePrevToCurrent(state.bitmap)
                        clearActiveOverlay(gen)
                    }
                }
            }
        }
    }

    private fun clearActiveOverlay(gen: Long) {
        if (transitionGeneration != gen) return
        paintGate.cancelAllWaits()
        deactivateTransition()
        val next = pendingTurn
        pendingTurn = null
        if (next != null && host.isCaptureAllowed) {
            requestProgrammaticTurn(next.forward, next.anchorY)
        } else {
            scheduleIdleCapture()
        }
    }

    private fun awaitWebUnderlayReady(
        state: ActivePageTurnState,
        gen: Long,
        onReady: (() -> Unit)? = null,
    ) {
        paintGate.awaitUnderlayReady(
            webView = host.webView,
            isValid = { isTransitionActive(state, gen) },
            onMarkedReady = { state.isWebUnderlayReady = true },
            onReady = onReady,
        )
    }

    private fun awaitChapterUnderlayReady(
        state: ActivePageTurnState,
        gen: Long,
        onReady: (() -> Unit)? = null,
    ) {
        paintGate.awaitChapterUnderlayReady(
            isValid = { isTransitionActive(state, gen) },
            onMarkedReady = { state.isWebUnderlayReady = true },
            onReady = onReady,
        )
    }

    private fun awaitWebPaintThenRelease(gen: Long, onPainted: () -> Unit) {
        paintGate.awaitPaintThenRelease(
            webView = host.webView,
            isValid = { !isDisposed && transitionGeneration == gen },
            onPainted = onPainted,
        )
    }

    private fun awaitChapterPaintThenRelease(gen: Long, onPainted: () -> Unit) {
        paintGate.awaitChapterPaintThenRelease(
            isValid = { !isDisposed && transitionGeneration == gen },
            onPainted = onPainted,
        )
    }

    private fun scheduleIdleCapture() {
        val canCaptureIdle = !isDisposed && shouldMaintainIdleSnapshot() && host.isCaptureAllowed
        if (!canCaptureIdle || !isIdleForCapture() || isCapturingTurn()) return
        val wv = host.webView ?: return
        val expected = currentExpectedKey(resolveCaptureView(wv)) ?: return
        if (snapshots.currentBitmapFor(expected) != null || snapshots.isCapturingKey(expected)) return

        val gen = snapshots.beginScheduledCapture(expected)
        paintGate.postVisualFrames(
            webView = wv,
            extraVsyncFrames = 1,
            isValid = { !isDisposed && snapshots.currentGeneration == gen },
            onReady = { captureAfterVisualFrames(gen) },
        )
    }

    private fun captureAfterVisualFrames(gen: Long) {
        if (!isProgrammaticCaptureValid(gen) || !host.isCaptureAllowed || !shouldMaintainIdleSnapshot()) return
        val latestWv = host.webView ?: return
        val captureTarget = resolveCaptureView(latestWv)
        val latestKey = currentExpectedKey(captureTarget) ?: return
        if (snapshots.currentBitmapFor(latestKey) != null) return
        snapshots.captureNow(captureTarget, latestKey, gen) { captured ->
            if (captured != null) scheduleIdleSnapshotTrim()
        }
    }

    private fun resolveCaptureView(webView: ReaderWebView): View = host.captureView ?: webView

    private fun resolveViewportWidth(webView: ReaderWebView?): Float =
        host.overlayWidthPx.takeIf { it > 1f }
            ?: host.captureView?.width?.toFloat()?.takeIf { it > 1f }
            ?: webView?.width?.toFloat()?.coerceAtLeast(1f)
            ?: 1080f

    private fun currentExpectedKey(targetView: View): PageSnapshotKey? {
        if (knownChapterIndex < 0 || targetView.width <= 1 || targetView.height <= 1) return null
        return PageSnapshotKey(
            chapterIndex = knownChapterIndex,
            currentPage = knownCurrentPage,
            totalPages = knownTotalPages,
            styleSignature = styleSignature,
            width = targetView.width,
            height = targetView.height,
        )
    }
}

private class WebPaintSyncGate(
    private val scope: CoroutineScope,
) {
    private var holdFallbackJob: Job? = null
    private var revealWaitJob: Job? = null
    private var pendingUnderlayAction: (() -> Unit)? = null
    private var pendingChapterNavCallback: ((ReaderWebView?, () -> Boolean) -> Unit)? = null
    private var visualStateRequestId: Long = 100L
    private var overlaySurfaceEpoch: Long = 0L

    var isOverlaySurfaceClear: Boolean = true
        private set

    fun onOverlayMounted() {
        overlaySurfaceEpoch += 1L
        isOverlaySurfaceClear = false
    }

    fun onOverlayCleared(isStillCleared: () -> Boolean) {
        val clearEpoch = ++overlaySurfaceEpoch
        isOverlaySurfaceClear = false
        postVsyncFrames(
            remaining = 1,
            isValid = { overlaySurfaceEpoch == clearEpoch && isStillCleared() },
            onReady = { isOverlaySurfaceClear = true },
        )
    }

    fun setPendingUnderlayAction(action: () -> Unit) {
        pendingUnderlayAction = action
    }

    fun onChapterNavAck(webView: ReaderWebView?, isValid: () -> Boolean) {
        val callback = pendingChapterNavCallback ?: return
        pendingChapterNavCallback = null
        callback(webView, isValid)
    }

    fun cancelRevealWait() {
        revealWaitJob?.cancel()
        revealWaitJob = null
        pendingUnderlayAction = null
        pendingChapterNavCallback = null
    }

    fun cancelAllWaits() {
        holdFallbackJob?.cancel()
        holdFallbackJob = null
        cancelRevealWait()
    }

    fun awaitUnderlayReady(
        webView: ReaderWebView?,
        isValid: () -> Boolean,
        onMarkedReady: () -> Unit,
        onReady: (() -> Unit)?,
    ) {
        pendingUnderlayAction = onReady
        pendingChapterNavCallback = null
        var completed = false
        val markReadyOnce = {
            if (!completed && isValid()) {
                completed = true
                revealWaitJob?.cancel()
                revealWaitJob = null
                onMarkedReady()
                val action = pendingUnderlayAction
                pendingUnderlayAction = null
                action?.invoke()
            }
        }
        if (webView == null) {
            markReadyOnce()
            return
        }
        revealWaitJob?.cancel()
        revealWaitJob = scope.launch {
            delay(REVEAL_WEB_PAINT_TIMEOUT_MS)
            markReadyOnce()
        }
        postVisualFrames(
            webView = webView,
            extraVsyncFrames = 0,
            isValid = isValid,
            onReady = markReadyOnce,
            onFailure = markReadyOnce,
        )
    }

    fun awaitChapterUnderlayReady(
        isValid: () -> Boolean,
        onMarkedReady: () -> Unit,
        onReady: (() -> Unit)?,
    ) {
        pendingUnderlayAction = onReady
        var completed = false
        val markReadyOnce = {
            if (!completed && isValid()) {
                completed = true
                revealWaitJob?.cancel()
                revealWaitJob = null
                pendingChapterNavCallback = null
                onMarkedReady()
                val action = pendingUnderlayAction
                pendingUnderlayAction = null
                action?.invoke()
            }
        }
        revealWaitJob?.cancel()
        revealWaitJob = scope.launch {
            delay(CHAPTER_TURN_READY_TIMEOUT_MS)
            markReadyOnce()
        }
        pendingChapterNavCallback = { webView, validCheck ->
            if (webView == null) {
                markReadyOnce()
            } else {
                postVisualFrames(
                    webView = webView,
                    extraVsyncFrames = 0,
                    isValid = validCheck,
                    onReady = markReadyOnce,
                    onFailure = markReadyOnce,
                )
            }
        }
    }

    fun awaitPaintThenRelease(
        webView: ReaderWebView?,
        isValid: () -> Boolean,
        onPainted: () -> Unit,
    ) {
        if (webView == null) {
            onPainted()
            return
        }
        var released = false
        val releaseOnce = {
            if (!released && isValid()) {
                released = true
                holdFallbackJob?.cancel()
                holdFallbackJob = null
                onPainted()
            }
        }
        holdFallbackJob?.cancel()
        holdFallbackJob = scope.launch {
            delay(WEB_PAINT_HANDOFF_TIMEOUT_MS)
            releaseOnce()
        }
        postVisualFrames(
            webView = webView,
            extraVsyncFrames = 1,
            isValid = isValid,
            onReady = releaseOnce,
            onFailure = releaseOnce,
        )
    }

    fun awaitChapterPaintThenRelease(
        isValid: () -> Boolean,
        onPainted: () -> Unit,
    ) {
        var released = false
        val releaseOnce = {
            if (!released && isValid()) {
                released = true
                holdFallbackJob?.cancel()
                holdFallbackJob = null
                pendingChapterNavCallback = null
                onPainted()
            }
        }
        holdFallbackJob?.cancel()
        holdFallbackJob = scope.launch {
            delay(CHAPTER_TURN_READY_TIMEOUT_MS)
            releaseOnce()
        }
        pendingChapterNavCallback = { webView, validCheck ->
            if (webView == null) {
                releaseOnce()
            } else {
                postVisualFrames(
                    webView = webView,
                    extraVsyncFrames = 1,
                    isValid = validCheck,
                    onReady = releaseOnce,
                    onFailure = releaseOnce,
                )
            }
        }
    }

    fun postVisualFrames(
        webView: ReaderWebView,
        extraVsyncFrames: Int,
        isValid: () -> Boolean,
        onReady: () -> Unit,
        onFailure: (() -> Unit)? = null,
    ) {
        postVisualStateFrames(
            webView = webView,
            requestId = ++visualStateRequestId,
            extraVsyncFrames = extraVsyncFrames,
            isValid = isValid,
            onReady = onReady,
            onFailure = onFailure,
        )
    }
}

private const val SLIDE_TAP_DURATION_MS = 220
private const val COVER_TAP_DURATION_MS = 270
private const val FADE_TAP_DURATION_MS = 210
private const val CURL_TAP_DURATION_MS = 350
private const val MIN_SETTLE_DURATION_MS = 130
private const val MAX_SLIDE_SETTLE_MS = 250
private const val MAX_COVER_SETTLE_MS = 290
private const val MAX_CURL_SETTLE_MS = 340
private const val REVEAL_WEB_PAINT_TIMEOUT_MS = 160L
private const val WEB_PAINT_HANDOFF_TIMEOUT_MS = 220L
private const val CHAPTER_TURN_READY_TIMEOUT_MS = 700L
private const val IDLE_SNAPSHOT_TRIM_DELAY_MS = 12_000L

private val SlideEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val CoverEasing = CubicBezierEasing(0.18f, 0.85f, 0.25f, 1.0f)
private val CurlEasing = CubicBezierEasing(0.22f, 0.78f, 0.22f, 1.0f)

private class PageTurnAnimator(
    private val scope: CoroutineScope,
) {
    private val progressAnim = Animatable(0f)
    private var animJob: Job? = null

    fun cancel() {
        animJob?.cancel()
        animJob = null
    }

    fun animate(
        state: ActivePageTurnState,
        commit: Boolean,
        absVelocityPxPerSec: Float,
        viewportWidth: Float,
        isProgrammaticTap: Boolean,
        isCurrent: () -> Boolean,
        onFinished: () -> Unit,
    ) {
        cancel()
        val target = if (commit) 1f else 0f
        val start = state.progress
        val remaining = abs(target - start)

        animJob = scope.launch {
            progressAnim.snapTo(start)
            if (remaining <= 0.002f) {
                state.progress = target
            } else if (!commit) {
                runSpringCancel(state, isCurrent)
            } else {
                runCommit(state, remaining, absVelocityPxPerSec, viewportWidth, isProgrammaticTap, isCurrent)
            }
            if (isCurrent()) onFinished()
        }
    }

    private suspend fun runSpringCancel(state: ActivePageTurnState, isCurrent: () -> Boolean) {
        progressAnim.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        ) {
            if (isCurrent()) state.progress = value
        }
    }

    private suspend fun runCommit(
        state: ActivePageTurnState,
        remaining: Float,
        absVelocityPxPerSec: Float,
        viewportWidth: Float,
        isProgrammaticTap: Boolean,
        isCurrent: () -> Boolean,
    ) {
        val durationMs = resolveCommitDurationMs(state.animation, remaining, absVelocityPxPerSec, viewportWidth, isProgrammaticTap)
        val easing = resolveCommitEasing(state.animation)
        val startAnchorY = state.anchorYFraction
        val targetAnchorY = if (isProgrammaticTap && state.animation == PageTurnAnimation.Curl) {
            (startAnchorY + if (startAnchorY >= 0.5f) 0.06f else -0.06f).coerceIn(0.15f, 0.88f)
        } else {
            startAnchorY
        }
        progressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = durationMs, easing = easing),
        ) {
            if (isCurrent()) {
                state.progress = value
                if (targetAnchorY != startAnchorY) {
                    state.anchorYFraction = startAnchorY + (targetAnchorY - startAnchorY) * value
                }
            }
        }
    }
}

private fun resolveCommitDurationMs(
    animation: PageTurnAnimation,
    remaining: Float,
    absVelocityPxPerSec: Float,
    viewportWidth: Float,
    isProgrammaticTap: Boolean,
): Int {
    if (isProgrammaticTap) {
        return when (animation) {
            PageTurnAnimation.Curl -> CURL_TAP_DURATION_MS
            PageTurnAnimation.Fade -> FADE_TAP_DURATION_MS
            PageTurnAnimation.Slide -> SLIDE_TAP_DURATION_MS
            else -> COVER_TAP_DURATION_MS
        }
    }
    return when (animation) {
        PageTurnAnimation.Curl -> PageTurnMath.computeSettleDurationMs(
            remainingFraction = remaining,
            absVelocityPxPerSec = absVelocityPxPerSec,
            viewportWidth = viewportWidth,
            minMs = MIN_SETTLE_DURATION_MS,
            maxMs = MAX_CURL_SETTLE_MS,
            defaultMs = 290,
        )
        PageTurnAnimation.Slide -> PageTurnMath.computeSettleDurationMs(
            remainingFraction = remaining,
            absVelocityPxPerSec = absVelocityPxPerSec,
            viewportWidth = viewportWidth,
            minMs = MIN_SETTLE_DURATION_MS,
            maxMs = MAX_SLIDE_SETTLE_MS,
            defaultMs = 200,
        )
        else -> PageTurnMath.computeSettleDurationMs(
            remainingFraction = remaining,
            absVelocityPxPerSec = absVelocityPxPerSec,
            viewportWidth = viewportWidth,
            minMs = MIN_SETTLE_DURATION_MS,
            maxMs = MAX_COVER_SETTLE_MS,
            defaultMs = 230,
        )
    }
}

private fun resolveCommitEasing(animation: PageTurnAnimation): Easing = when (animation) {
    PageTurnAnimation.Slide -> SlideEasing
    PageTurnAnimation.Fade -> FastOutSlowInEasing
    PageTurnAnimation.Curl -> CurlEasing
    else -> CoverEasing
}

private fun postVisualStateFrames(
    webView: ReaderWebView,
    requestId: Long,
    extraVsyncFrames: Int,
    isValid: () -> Boolean,
    onReady: () -> Unit,
    onFailure: (() -> Unit)? = null,
) {
    runCatching {
        webView.postVisualStateCallback(
            requestId,
            object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) {
                    if (!isValid()) return
                    postVsyncFrames(extraVsyncFrames, isValid, onReady)
                }
            },
        )
    }.onFailure {
        onFailure?.invoke()
    }
}

private fun postVsyncFrames(remaining: Int, isValid: () -> Boolean, onReady: () -> Unit) {
    if (remaining <= 0) {
        if (isValid()) onReady()
        return
    }
    Choreographer.getInstance().postFrameCallback {
        if (isValid()) postVsyncFrames(remaining - 1, isValid, onReady)
    }
}

// endregion

// region 4. Hardware Snapshot Store (Bounded PixelCopy Pool)

private class PageSnapshotStore(
    private val activeBitmapProvider: () -> Bitmap?,
    private val isCaptureAllowedProvider: () -> Boolean,
) {
    private val mainHandler get() = EngineMainLooper.handler
    private val locationBuffer = IntArray(2)
    private var currentSlot: SnapshotSlot? = null
    private val prevSlots = ArrayDeque<SnapshotSlot>()
    private val spareBitmaps = ArrayDeque<Bitmap>()
    private var scheduledCaptureKey: PageSnapshotKey? = null
    private var isDisposed: Boolean = false

    var currentGeneration: Long = 0L
        private set

    fun nextGeneration(): Long {
        scheduledCaptureKey = null
        currentGeneration += 1L
        return currentGeneration
    }

    fun beginScheduledCapture(key: PageSnapshotKey): Long {
        scheduledCaptureKey = key
        currentGeneration += 1L
        return currentGeneration
    }

    fun isCapturingKey(key: PageSnapshotKey): Boolean = scheduledCaptureKey == key

    fun cancelPendingCaptures() {
        scheduledCaptureKey = null
        currentGeneration += 1L
    }

    fun currentBitmapFor(key: PageSnapshotKey): Bitmap? =
        currentSlot?.takeIf { !it.bitmap.isRecycled && it.key == key }?.bitmap

    fun prevBitmapFor(currentKey: PageSnapshotKey): Bitmap? {
        for (i in prevSlots.lastIndex downTo 0) {
            val prev = prevSlots[i]
            if (prev.bitmap.isRecycled) continue
            val sameChapterAndStyle = prev.key.chapterIndex == currentKey.chapterIndex &&
                prev.key.totalPages == currentKey.totalPages &&
                prev.key.styleSignature == currentKey.styleSignature
            val sameGeometry = prev.key.width == currentKey.width && prev.key.height == currentKey.height
            if (sameChapterAndStyle && sameGeometry && prev.key.currentPage == currentKey.currentPage - 1) {
                return prev.bitmap
            }
        }
        return null
    }

    fun promoteCurrentToPrev() {
        val current = currentSlot ?: return
        currentSlot = null
        val iterator = prevSlots.iterator()
        while (iterator.hasNext()) {
            val existing = iterator.next()
            if (existing.key == current.key) {
                iterator.remove()
                reclaimOrRecycle(existing.bitmap, exclude = current.bitmap)
            }
        }
        prevSlots.addLast(current)
        while (prevSlots.size > MAX_PREV_SLOTS) {
            val evicted = prevSlots.removeFirst()
            reclaimOrRecycle(evicted.bitmap, exclude = current.bitmap)
        }
    }

    fun promotePrevToCurrent(targetBitmap: Bitmap) {
        val idx = prevSlots.indexOfLast { it.bitmap === targetBitmap }
        if (idx < 0) return
        val promoted = prevSlots.removeAt(idx)
        val oldCurrent = currentSlot
        currentSlot = promoted
        reclaimOrRecycle(oldCurrent?.bitmap, exclude = promoted.bitmap)
    }

    fun invalidate(clearPrev: Boolean) {
        scheduledCaptureKey = null
        currentGeneration += 1L
        val oldCurrent = currentSlot
        currentSlot = null
        if (clearPrev) {
            val oldPrevs = prevSlots.toList()
            prevSlots.clear()
            oldPrevs.forEach { reclaimOrRecycle(it.bitmap) }
        }
        reclaimOrRecycle(oldCurrent?.bitmap)
    }

    fun captureNow(
        targetView: View,
        key: PageSnapshotKey,
        gen: Long,
        onFinished: ((Bitmap?) -> Unit)? = null,
    ) {
        if (isDisposed || !isCaptureAllowedProvider()) {
            if (currentGeneration == gen) scheduledCaptureKey = null
            onFinished?.invoke(null)
            return
        }
        val window = targetView.context.findActivity()?.window
        val srcRect = resolveCopyRect(targetView, window?.decorView, key)
        if (window == null || srcRect == null) {
            if (currentGeneration == gen) scheduledCaptureKey = null
            onFinished?.invoke(null)
            return
        }

        val bitmap = acquireBitmap(key.width, key.height)
        if (bitmap == null) {
            if (currentGeneration == gen) scheduledCaptureKey = null
            onFinished?.invoke(null)
            return
        }

        runCatching {
            PixelCopy.request(
                window,
                Rect(srcRect),
                bitmap,
                { result ->
                    if (currentGeneration == gen) scheduledCaptureKey = null
                    val stale = isDisposed || currentGeneration != gen || !isCaptureAllowedProvider()
                    if (stale || result != PixelCopy.SUCCESS || resolveCopyRect(targetView, window.decorView, key) != srcRect) {
                        reclaimOrRecycle(bitmap)
                        onFinished?.invoke(null)
                        return@request
                    }
                    val oldCurrent = currentSlot
                    currentSlot = SnapshotSlot(key, bitmap)
                    reclaimOrRecycle(oldCurrent?.bitmap)
                    onFinished?.invoke(bitmap)
                },
                mainHandler,
            )
        }.onFailure {
            if (currentGeneration == gen) scheduledCaptureKey = null
            reclaimOrRecycle(bitmap)
            onFinished?.invoke(null)
        }
    }

    fun hasAuxiliaryBitmaps(): Boolean = prevSlots.isNotEmpty() || spareBitmaps.isNotEmpty()

    fun trimIdle(clearCurrent: Boolean) {
        val oldPrevs = prevSlots.toList()
        prevSlots.clear()
        oldPrevs.forEach { safeRecycleIfUnreferenced(it.bitmap) }

        val oldSpares = spareBitmaps.toList()
        spareBitmaps.clear()
        oldSpares.forEach { safeRecycleIfUnreferenced(it) }

        if (clearCurrent) {
            scheduledCaptureKey = null
            currentGeneration += 1L
            val oldCurrent = currentSlot
            currentSlot = null
            oldCurrent?.bitmap?.let(::safeRecycleIfUnreferenced)
        }
    }

    private fun safeRecycleIfUnreferenced(bitmap: Bitmap) {
        if (!bitmap.isRecycled && !isReferencedBitmap(bitmap)) {
            bitmap.recycle()
        }
    }

    fun dispose() {
        isDisposed = true
        scheduledCaptureKey = null
        currentGeneration += 1L
        currentSlot?.bitmap?.let(::safeRecycle)
        prevSlots.forEach { safeRecycle(it.bitmap) }
        prevSlots.clear()
        spareBitmaps.forEach(::safeRecycle)
        spareBitmaps.clear()
        currentSlot = null
    }

    private fun resolveCopyRect(
        targetView: View,
        decorView: View?,
        key: PageSnapshotKey,
    ): Rect? {
        if (decorView == null || !targetView.isAttachedToWindow || !targetView.isShown) return null
        if (key.width != targetView.width || key.height != targetView.height) return null
        targetView.getLocationInWindow(locationBuffer)
        val rect = key.fullPageRect(locationBuffer[0], locationBuffer[1], decorView.width, decorView.height) ?: return null
        val visible = Rect()
        if (!targetView.getGlobalVisibleRect(visible) || visible.width() != key.width || visible.height() != key.height) return null
        return rect
    }

    private fun acquireBitmap(width: Int, height: Int): Bitmap? {
        while (spareBitmaps.isNotEmpty()) {
            val spare = spareBitmaps.removeLast()
            val reusable = !spare.isRecycled && !isReferencedBitmap(spare)
            if (reusable && spare.width == width && spare.height == height) {
                return spare
            }
            if (reusable) {
                safeRecycle(spare)
            }
        }
        return runCatching {
            createBitmap(width, height)
        }.getOrNull()
    }

    private fun isReferencedBitmap(bitmap: Bitmap): Boolean =
        bitmap === activeBitmapProvider() ||
            bitmap === currentSlot?.bitmap ||
            prevSlots.any { it.bitmap === bitmap }

    private fun reclaimOrRecycle(bitmap: Bitmap?, exclude: Bitmap? = null) {
        if (bitmap == null || bitmap === exclude || isReferencedBitmap(bitmap)) return
        if (bitmap.isRecycled) return
        if (isDisposed) {
            safeRecycle(bitmap)
            return
        }
        if (spareBitmaps.any { it === bitmap }) return
        if (spareBitmaps.size < MAX_SPARE_BITMAPS) {
            spareBitmaps.addLast(bitmap)
        } else {
            safeRecycle(bitmap)
        }
    }

    private fun safeRecycle(bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    private data class SnapshotSlot(
        val key: PageSnapshotKey,
        val bitmap: Bitmap,
    )

    companion object {
        private const val MAX_PREV_SLOTS = 1
        private const val MAX_SPARE_BITMAPS = 1
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

// endregion
