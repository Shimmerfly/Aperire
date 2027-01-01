package com.dollchestra.aperire.ui.navigation

import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.ui.designsystem.kit.LocalPredictiveBackEnabled
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackGestureHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

// region 1. Contracts & Defaults

internal const val ACTIVITY_TRANSITION_MILLIS = 450
internal const val ACTIVITY_OFFSET_DP = 96f
internal const val FIRST_FRAME_STEP_NANOS = 8_333_333L

private object StageTransitionDefaults {
    const val BOUNCE_STIFFNESS = 200f
    const val BOUNCE_DAMPING = 0.75f
    const val BOUNCE_MAX_KICK = 1000f
    const val BOUNCE_MIN_KICK = 120f
    const val CLASSIC_FADE_DURATION = 83f
    const val OPEN_FADE_OFFSET = 50f
    const val CLOSE_FADE_OFFSET = 35f
    const val PREDICTIVE_SCRIM_LIGHT_ALPHA = 0.2f
    const val PREDICTIVE_SCRIM_DARK_ALPHA = 0.8f
    const val PREDICTIVE_MARGIN_DP = 8f
    const val PREDICTIVE_TARGET_SCALE = 0.9f
    const val PREDICTIVE_CLOSING_ALPHA_RATE = 5f
    const val PREDICTIVE_CANCEL_STIFFNESS = 1500f
    const val PREDICTIVE_SPRING_VISIBILITY_THRESHOLD = 0.0075f
    const val PREDICTIVE_MIN_COMMIT_PROGRESS = 0.1f
    const val DEFAULT_WINDOW_CORNER_RADIUS_DP = 28f
    const val CORNER_CLIP_EPSILON_PX = 0.5f

    fun predictiveScrimAlpha(darkTheme: Boolean): Float =
        if (darkTheme) PREDICTIVE_SCRIM_DARK_ALPHA else PREDICTIVE_SCRIM_LIGHT_ALPHA
}

@Immutable
internal data class StageTransitionContext(
    val widthPx: Float,
    val darkTheme: Boolean,
    val isRtl: Boolean,
    val density: Float = 3f,
)

@Stable
internal data class PageLayerTransform(
    val scale: Float = 1f,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val alpha: Float = 1f,
    val cornerRadius: Float = 0f,
) {
    companion object {
        val Identity = PageLayerTransform()
    }
}

/**
 * 读取当前窗口视图的物理硬件显示圆角半径（px）；未声明时回退至 28dp。
 */
internal fun View.windowCornerRadius(): Float {
    val fallbackRadius = StageTransitionDefaults.DEFAULT_WINDOW_CORNER_RADIUS_DP * resources.displayMetrics.density
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return fallbackRadius
    val insets = rootWindowInsets ?: return fallbackRadius
    return listOf(
        RoundedCorner.POSITION_TOP_LEFT,
        RoundedCorner.POSITION_TOP_RIGHT,
        RoundedCorner.POSITION_BOTTOM_LEFT,
        RoundedCorner.POSITION_BOTTOM_RIGHT,
    ).mapNotNull { insets.getRoundedCorner(it)?.radius?.takeIf { radius -> radius > 0 } }
        .minOrNull()?.toFloat() ?: fallbackRadius
}

// endregion

// region 2. Stage Transition Controller

/**
 * 统一管理 AOSP Activity 进退场与 Pixel 双阶段预测式返回（DefaultCrossActivityBackAnimation）的舞台转场控制器。
 * 所有状态均在主线程以 Compose 响应式状态驱动，路由栈所有权归属外部导航状态机。
 */
@Stable
internal class AospStageTransitionController(
    private val scope: CoroutineScope,
    private val emphasizedEasing: Easing,
) {
    private enum class Mode {
        Idle,
        ForwardOpen,
        BackwardClose,
        PredictiveGesture,
        PredictiveCommit,
        PredictiveCancel,
    }

    private var mode by mutableStateOf(Mode.Idle)
    var bottomKey: String? by mutableStateOf(null)
        private set
    var topKey: String? by mutableStateOf(null)
        private set

    var bottomTransform by mutableStateOf(PageLayerTransform.Identity)
        private set
    var topTransform by mutableStateOf(PageLayerTransform.Identity)
        private set
    var scrimAlpha by mutableFloatStateOf(0f)
        private set

    private var animationJob: Job? = null
    private var pendingCloseFinish: (() -> Unit)? = null

    private var bounds = Rect.Zero
    private var offsetPx = 0f
    private var marginPx = 0f
    private var cornerRadiusPx = 0f
    private var maxScrimAlpha = 0f
    private var startY = 0f
    private var touchY = 0f
    private var swipeEdge = NavigationEvent.EDGE_LEFT
    private var rawProgress = 0f
    private var velocity = 0f
    private var lastEventTime = 0L

    private val backGestureEasing = AospBackGestureEasing

    val isActive: Boolean
        get() = mode != Mode.Idle

    val isClosing: Boolean
        get() = mode == Mode.BackwardClose || mode == Mode.PredictiveCommit

    val isPredictiveActive: Boolean
        get() = mode == Mode.PredictiveGesture || mode == Mode.PredictiveCommit || mode == Mode.PredictiveCancel

    fun isEntering(key: String): Boolean =
        mode == Mode.ForwardOpen && topKey == key

    fun isExiting(key: String): Boolean =
        (mode == Mode.BackwardClose ||
            mode == Mode.PredictiveGesture ||
            mode == Mode.PredictiveCommit ||
            mode == Mode.PredictiveCancel) && topKey == key

    /**
     * 若当前存在尚未结束的退场动画，立即同步执行收尾回调并重置状态机，防止连续快速操作丢失出栈清理。
     */
    fun completePendingCloseNow(): Boolean {
        val finish = pendingCloseFinish ?: return false
        pendingCloseFinish = null
        animationJob?.cancel()
        animationJob = null
        finish.invoke()
        reset()
        return true
    }

    fun transformFor(key: String): PageLayerTransform = when (key) {
        topKey -> topTransform
        bottomKey -> bottomTransform
        else -> PageLayerTransform.Identity
    }

    fun startForwardOpen(
        exitingBottomKey: String,
        enteringTopKey: String,
        context: StageTransitionContext,
        needsComposeSettle: Boolean = true,
    ) {
        completePendingCloseNow()
        animationJob?.cancel()
        val dir = if (context.isRtl) -1f else 1f
        val driftPx = ACTIVITY_OFFSET_DP * context.density * dir

        bottomKey = exitingBottomKey
        topKey = enteringTopKey
        scrimAlpha = 0f
        mode = Mode.ForwardOpen

        bottomTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        topTransform = PageLayerTransform(translationX = driftPx, alpha = 0f)

        animationJob = scope.launch {
            if (needsComposeSettle) {
                withFrameNanos { }
            }
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { slideFraction, elapsedMillis ->
                val openAlpha = (
                    (elapsedMillis - StageTransitionDefaults.OPEN_FADE_OFFSET) /
                        StageTransitionDefaults.CLASSIC_FADE_DURATION
                    ).coerceIn(0f, 1f)
                bottomTransform = PageLayerTransform(
                    translationX = -slideFraction * driftPx,
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = (1f - slideFraction) * driftPx,
                    alpha = openAlpha,
                )
                scrimAlpha = 0f
            }
            reset()
        }
    }

    fun startBackwardClose(
        enteringBottomKey: String,
        exitingTopKey: String,
        context: StageTransitionContext,
        onFinished: () -> Unit,
    ) {
        completePendingCloseNow()
        animationJob?.cancel()
        pendingCloseFinish = onFinished
        val dir = if (context.isRtl) -1f else 1f
        val driftPx = ACTIVITY_OFFSET_DP * context.density * dir

        bottomKey = enteringBottomKey
        topKey = exitingTopKey
        scrimAlpha = 0f
        mode = Mode.BackwardClose

        bottomTransform = PageLayerTransform(translationX = -driftPx, alpha = 1f)
        topTransform = PageLayerTransform(translationX = 0f, alpha = 1f)

        animationJob = scope.launch {
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { slideFraction, elapsedMillis ->
                val closeAlpha = (
                    1f - (elapsedMillis - StageTransitionDefaults.CLOSE_FADE_OFFSET) /
                        StageTransitionDefaults.CLASSIC_FADE_DURATION
                    ).coerceIn(0f, 1f)
                bottomTransform = PageLayerTransform(
                    translationX = -(1f - slideFraction) * driftPx,
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = slideFraction * driftPx,
                    alpha = closeAlpha,
                )
                scrimAlpha = 0f
            }
            topTransform = PageLayerTransform(
                translationX = driftPx,
                alpha = 0f,
            )
            bottomTransform = PageLayerTransform.Identity
            scrimAlpha = 0f
            val finish = pendingCloseFinish
            pendingCloseFinish = null
            finish?.invoke()
            reset()
        }
    }

    fun startPredictiveGesture(
        enteringBottomKey: String,
        closingTopKey: String,
        touchY: Float,
        swipeEdge: Int,
        size: IntSize,
        density: Float,
        cornerRadius: Float,
        darkTheme: Boolean,
    ) {
        if (size.width <= 0 || size.height <= 0) return
        completePendingCloseNow()
        animationJob?.cancel()
        bounds = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
        offsetPx = ACTIVITY_OFFSET_DP * density
        marginPx = StageTransitionDefaults.PREDICTIVE_MARGIN_DP * density
        cornerRadiusPx = cornerRadius
        maxScrimAlpha = StageTransitionDefaults.predictiveScrimAlpha(darkTheme)
        startY = touchY
        this.touchY = touchY
        this.swipeEdge = swipeEdge
        rawProgress = 0f
        velocity = 0f
        lastEventTime = SystemClock.uptimeMillis()
        bottomKey = enteringBottomKey
        topKey = closingTopKey
        mode = Mode.PredictiveGesture
        updatePredictiveGestureFrame(0f)
    }

    fun updatePredictiveGesture(
        progress: Float,
        touchY: Float,
        frameTimeMillis: Long = SystemClock.uptimeMillis(),
    ) {
        if (mode != Mode.PredictiveGesture) return
        val now = if (frameTimeMillis > 0L) frameTimeMillis else SystemClock.uptimeMillis()
        val dt = now - lastEventTime
        val clamped = progress.coerceIn(0f, 1f)
        if (dt > 0L) {
            velocity = (clamped - rawProgress) * 1000f / dt
        }
        lastEventTime = now
        this.touchY = touchY
        updatePredictiveGestureFrame(clamped)
    }

    fun commitPredictiveBack(onCommitted: () -> Unit) {
        if (mode != Mode.PredictiveGesture) {
            reset()
            onCommitted()
            return
        }
        mode = Mode.PredictiveCommit
        pendingCloseFinish = onCommitted
        val widthPx = bounds.width
        val heightPx = bounds.height
        val driftPx = offsetPx
        val releaseRawProgress = rawProgress.coerceIn(0f, 1f)
        val releaseVelocity = velocity
        val hasEdge = swipeEdge != NavigationEvent.EDGE_NONE
        val hugs = swipeEdge != NavigationEvent.EDGE_RIGHT
        val hugMax = (widthPx * (1f - StageTransitionDefaults.PREDICTIVE_TARGET_SCALE) / 2f - marginPx)
            .coerceAtLeast(0f)
        val releaseEasedProgress = 1f - backGestureEasing.transform(releaseRawProgress)
        val committedScale = StageTransitionDefaults.PREDICTIVE_TARGET_SCALE +
            (1f - StageTransitionDefaults.PREDICTIVE_TARGET_SCALE) * releaseEasedProgress
        val finalTx = (if (hugs) (1f - releaseEasedProgress) * hugMax else 0f) + driftPx

        animationJob = scope.launch {
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { post, elapsedMillis ->
                val bounce = computeAospBounceScale(
                    elapsedMillis = elapsedMillis,
                    releaseVelocity = releaseVelocity,
                    releaseProgress = releaseRawProgress,
                    hasEdge = hasEdge,
                )
                val grown = committedScale + (1f - committedScale) * post
                val snappedScale = snapScaleToPixelExtent(grown * bounce, widthPx)

                val topRawTx = (if (hugs) (1f - releaseEasedProgress) * hugMax else 0f) + post * driftPx
                val topYShift = computeAospVerticalShift(
                    touchY = touchY,
                    startY = startY,
                    containerHeight = heightPx,
                    maxShiftPx = ((heightPx - heightPx * snappedScale) / 2f - marginPx).coerceAtLeast(0f),
                )
                val closingAlpha = (
                    1f - StageTransitionDefaults.PREDICTIVE_CLOSING_ALPHA_RATE *
                        (elapsedMillis / ACTIVITY_TRANSITION_MILLIS.toFloat())
                    ).coerceAtLeast(0f)

                val bottomRawTx = -(1f - post) * driftPx
                val activeRadius = cornerRadiusPx * (1f - post)

                scrimAlpha = maxScrimAlpha *
                    (1f - elapsedMillis / ACTIVITY_TRANSITION_MILLIS.toFloat()).coerceIn(0f, 1f)
                bottomTransform = PageLayerTransform(
                    scale = snappedScale,
                    translationX = snapTranslationToPixelEdge(bottomRawTx, snappedScale, widthPx),
                    translationY = snapTranslationToPixelEdge(topYShift, snappedScale, heightPx),
                    alpha = 1f,
                    cornerRadius = activeRadius,
                )
                topTransform = PageLayerTransform(
                    scale = snappedScale,
                    translationX = snapTranslationToPixelEdge(topRawTx, snappedScale, widthPx),
                    translationY = snapTranslationToPixelEdge(topYShift, snappedScale, heightPx),
                    alpha = closingAlpha,
                    cornerRadius = cornerRadiusPx,
                )
            }
            topTransform = PageLayerTransform(
                scale = 1f,
                translationX = finalTx,
                translationY = 0f,
                alpha = 0f,
                cornerRadius = cornerRadiusPx,
            )
            bottomTransform = PageLayerTransform.Identity
            scrimAlpha = 0f
            val finish = pendingCloseFinish
            pendingCloseFinish = null
            finish?.invoke()
            reset()
        }
    }

    fun cancelPredictiveBack() {
        if (mode != Mode.PredictiveGesture) return
        mode = Mode.PredictiveCancel
        animationJob = scope.launch {
            if (rawProgress > 0f) {
                animate(
                    initialValue = rawProgress,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = StageTransitionDefaults.PREDICTIVE_CANCEL_STIFFNESS,
                        visibilityThreshold = StageTransitionDefaults.PREDICTIVE_SPRING_VISIBILITY_THRESHOLD,
                    ),
                ) { value, _ ->
                    updatePredictiveGestureFrame(value.coerceIn(0f, 1f))
                }
            }
            reset()
        }
    }

    internal interface PredictiveBackGestureSession {
        fun onStart(event: NavigationEvent) = onProgress(event)
        fun onProgress(event: NavigationEvent)
        fun onCommit()
        fun onCancel()
    }

    internal fun createPredictiveBackSession(
        enteringBottomKey: String,
        closingTopKey: String,
        size: IntSize,
        density: Float,
        cornerRadius: Float,
        darkTheme: Boolean,
        onCommitted: () -> Unit,
        onClickFallback: () -> Unit,
    ): PredictiveBackGestureSession {
        var gestureStarted = false
        return object : PredictiveBackGestureSession {
            override fun onProgress(event: NavigationEvent) {
                if (!gestureStarted) {
                    gestureStarted = true
                    startPredictiveGesture(
                        enteringBottomKey = enteringBottomKey,
                        closingTopKey = closingTopKey,
                        touchY = event.touchY,
                        swipeEdge = event.swipeEdge,
                        size = size,
                        density = density,
                        cornerRadius = cornerRadius,
                        darkTheme = darkTheme,
                    )
                }
                updatePredictiveGesture(
                    progress = event.progress,
                    touchY = event.touchY,
                )
            }

            override fun onCommit() {
                if (gestureStarted) {
                    commitPredictiveBack(onCommitted)
                } else {
                    onClickFallback()
                }
            }

            override fun onCancel() {
                if (gestureStarted) {
                    cancelPredictiveBack()
                }
            }
        }
    }

    fun reset() {
        animationJob?.cancel()
        animationJob = null
        pendingCloseFinish = null
        mode = Mode.Idle
        bottomKey = null
        topKey = null
        bottomTransform = PageLayerTransform.Identity
        topTransform = PageLayerTransform.Identity
        scrimAlpha = 0f
        rawProgress = 0f
    }

    private fun updatePredictiveGestureFrame(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        rawProgress = clamped
        val widthPx = bounds.width
        val heightPx = bounds.height
        val eased = backGestureEasing.transform(clamped)
        val easedProgress = 1f - eased
        val rawScale = StageTransitionDefaults.PREDICTIVE_TARGET_SCALE +
            (1f - StageTransitionDefaults.PREDICTIVE_TARGET_SCALE) * easedProgress
        val snappedScale = snapScaleToPixelExtent(rawScale, widthPx)
        val hugMax = (widthPx * (1f - StageTransitionDefaults.PREDICTIVE_TARGET_SCALE) / 2f - marginPx)
            .coerceAtLeast(0f)
        val hugs = swipeEdge != NavigationEvent.EDGE_RIGHT
        val topTx = if (hugs) eased * hugMax else 0f
        val yShift = computeAospVerticalShift(
            touchY = touchY,
            startY = startY,
            containerHeight = heightPx,
            maxShiftPx = ((heightPx - heightPx * snappedScale) / 2f - marginPx).coerceAtLeast(0f),
        )
        val snappedTy = snapTranslationToPixelEdge(yShift, snappedScale, heightPx)

        scrimAlpha = maxScrimAlpha
        bottomTransform = PageLayerTransform(
            scale = snappedScale,
            translationX = snapTranslationToPixelEdge(-offsetPx, snappedScale, widthPx),
            translationY = snappedTy,
            alpha = 1f,
            cornerRadius = cornerRadiusPx,
        )
        topTransform = PageLayerTransform(
            scale = snappedScale,
            translationX = snapTranslationToPixelEdge(topTx, snappedScale, widthPx),
            translationY = snappedTy,
            alpha = 1f,
            cornerRadius = cornerRadiusPx,
        )
    }
}

@Composable
internal fun rememberAospStageTransitionController(): AospStageTransitionController {
    val scope = rememberCoroutineScope()
    val emphasizedEasing = rememberAospEmphasizedEasing()
    return remember(scope, emphasizedEasing) {
        AospStageTransitionController(
            scope = scope,
            emphasizedEasing = emphasizedEasing,
        )
    }
}

// endregion

// region 3. Compose Modifiers & Back Scope

internal fun Modifier.stagePageLayer(
    controller: AospStageTransitionController,
    pageKey: String,
    isInteractiveProvider: () -> Boolean = { true },
    isVisibleProvider: () -> Boolean = { true },
): Modifier = stagePageLayer(
    transformProvider = { controller.transformFor(pageKey) },
    pointerKey = pageKey,
    isInteractiveProvider = isInteractiveProvider,
    isVisibleProvider = isVisibleProvider,
)

internal fun Modifier.stagePageLayer(
    transformProvider: () -> PageLayerTransform,
    pointerKey: Any,
    isInteractiveProvider: () -> Boolean = { true },
    isVisibleProvider: () -> Boolean = { true },
): Modifier {
    var cachedCornerRadius = -1f
    var cachedCornerShape: Shape = RectangleShape
    return this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                if (isVisibleProvider()) {
                    placeable.place(0, 0)
                }
            }
        }
        .graphicsLayer {
            val transform = transformProvider()
            transformOrigin = TransformOrigin.Center
            scaleX = transform.scale
            scaleY = transform.scale
            translationX = transform.translationX
            translationY = transform.translationY
            alpha = transform.alpha
            val radius = transform.cornerRadius
            if (radius > StageTransitionDefaults.CORNER_CLIP_EPSILON_PX) {
                if (radius != cachedCornerRadius) {
                    cachedCornerRadius = radius
                    cachedCornerShape = RoundedCornerShape(radius)
                }
                shape = cachedCornerShape
                clip = true
            } else {
                clip = false
            }
        }
        .semantics {
            if (!isVisibleProvider() || !isInteractiveProvider()) {
                hideFromAccessibility()
            }
        }
        .pointerInput(pointerKey) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!isInteractiveProvider()) {
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        }
}

@Composable
internal fun StageScrim(
    controller: AospStageTransitionController,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val alpha = controller.scrimAlpha
                if (alpha > 0f) {
                    drawRect(Color.Black, alpha = alpha)
                }
            }
    )
}

private class PredictiveBackSessionRef(
    var current: AospStageTransitionController.PredictiveBackGestureSession? = null,
)

/**
 * 托管单次预测式返回会话生命周期的桥接器；使用非响应式引用持有活跃会话，避免手势起止触发宿主重组。
 */
@Composable
internal fun PredictiveBackSessionHandler(
    enabled: Boolean,
    onFallbackBack: () -> Unit,
    createSession: () -> AospStageTransitionController.PredictiveBackGestureSession?,
) {
    val sessionRef = remember { PredictiveBackSessionRef() }
    val predictiveBackEnabled by rememberUpdatedState(LocalPredictiveBackEnabled.current)
    val currentOnFallbackBack by rememberUpdatedState(onFallbackBack)
    NavigationBackGestureHandler(
        enabled = enabled,
        onBackStart = { event ->
            if (!predictiveBackEnabled) {
                sessionRef.current = null
                return@NavigationBackGestureHandler
            }
            sessionRef.current = createSession()?.also { it.onStart(event) }
        },
        onBackProgress = { event ->
            if (!predictiveBackEnabled) return@NavigationBackGestureHandler
            val session = sessionRef.current ?: createSession().also { sessionRef.current = it }
            session?.onProgress(event)
        },
        onBackCancel = {
            sessionRef.current?.onCancel()
            sessionRef.current = null
        },
        onBackComplete = {
            val session = sessionRef.current
            sessionRef.current = null
            if (!predictiveBackEnabled || session == null) {
                session?.onCancel()
                currentOnFallbackBack()
            } else {
                session.onCommit()
            }
        },
    )
}

// endregion

// region 4. Geometry & Animation Helpers

internal val AospFastOutExtraSlowIn: Easing = run {
    val knotX = 0.166666f
    val knotY = 0.4f
    val first = CubicBezierEasing(0.05f / knotX, 0f, 0.133333f / knotX, 0.06f / knotY)
    val second = CubicBezierEasing(
        (0.208333f - knotX) / (1f - knotX),
        (0.82f - knotY) / (1f - knotY),
        (0.25f - knotX) / (1f - knotX),
        (1f - knotY) / (1f - knotY),
    )
    Easing { fraction ->
        if (fraction < knotX) {
            knotY * first.transform(fraction / knotX)
        } else {
            knotY + (1f - knotY) * second.transform((fraction - knotX) / (1f - knotX))
        }
    }
}

internal val AospBackGestureEasing: Easing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

internal fun snapScaleToPixelExtent(scale: Float, extent: Float): Float =
    if (extent > 0f) (scale * extent).roundToInt() / extent else scale

internal fun snapTranslationToPixelEdge(
    translation: Float,
    scale: Float,
    extent: Float,
    pivotFraction: Float = 0.5f,
): Float {
    if (extent <= 0f) return translation
    val scaledEdgeOffset = extent * pivotFraction * (1f - scale)
    return (translation + scaledEdgeOffset).roundToInt() - scaledEdgeOffset
}

internal fun computeAospBounceScale(
    elapsedMillis: Float,
    releaseVelocity: Float,
    releaseProgress: Float,
    hasEdge: Boolean,
): Float {
    val factor = if (hasEdge) 2f else 1f
    val floorKick = if (releaseProgress < StageTransitionDefaults.PREDICTIVE_MIN_COMMIT_PROGRESS) {
        StageTransitionDefaults.BOUNCE_MIN_KICK
    } else {
        0f
    }
    val kick = (
        abs(releaseVelocity) * 100f * (1f - StageTransitionDefaults.PREDICTIVE_TARGET_SCALE) * factor
        ).coerceIn(floorKick, StageTransitionDefaults.BOUNCE_MAX_KICK)
    if (kick <= 0f) return 1f
    val omega = sqrt(StageTransitionDefaults.BOUNCE_STIFFNESS)
    val damping = StageTransitionDefaults.BOUNCE_DAMPING
    val omegaD = omega * sqrt(1f - damping * damping)
    val t = elapsedMillis / 1000f
    val overlay = -(kick / omegaD) * exp(-damping * omega * t) * sin(omegaD * t)
    return ((100f + overlay) / 100f).coerceAtMost(1f)
}

internal fun createAospGestureInterpolator(): PathInterpolator =
    PathInterpolator(0.1f, 0.1f, 0f, 1f)

internal fun computeAospVerticalShift(
    touchY: Float,
    startY: Float,
    containerHeight: Float,
    maxShiftPx: Float,
): Float {
    if (containerHeight <= 0f || maxShiftPx <= 0f) return 0f
    val halfHeight = containerHeight / 2f
    val deltaY = touchY - startY
    val yRatio = min(halfHeight, abs(deltaY)) / halfHeight
    val deceleratedY = 1f - (1f - yRatio) * (1f - yRatio)
    return maxShiftPx * deceleratedY * sign(deltaY)
}

@Composable
internal fun rememberAospEmphasizedEasing(): Easing = AospFastOutExtraSlowIn

internal suspend fun runStageSlideAnimation(
    easing: Easing,
    durationMillis: Int,
    onStep: (slideFraction: Float, elapsedMillis: Float) -> Unit,
) {
    val animation = TargetBasedAnimation(
        animationSpec = tween(
            durationMillis = durationMillis,
            easing = easing,
        ),
        typeConverter = Float.VectorConverter,
        initialValue = 0f,
        targetValue = 1f,
    )
    var startTimeNanos = Long.MIN_VALUE
    while (true) {
        val finished = withFrameNanos { frameTimeNanos ->
            if (startTimeNanos == Long.MIN_VALUE) {
                startTimeNanos = frameTimeNanos - FIRST_FRAME_STEP_NANOS
            }
            val playTimeNanos = (frameTimeNanos - startTimeNanos).coerceAtLeast(0L)
            val fraction = animation.getValueFromNanos(playTimeNanos).coerceIn(0f, 1f)
            onStep(fraction, playTimeNanos / 1_000_000f)
            playTimeNanos >= animation.durationNanos
        }
        if (finished) break
    }
}

internal fun Rect.scaleCentered(scale: Float): Rect {
    val halfWidth = width * scale / 2f
    val halfHeight = height * scale / 2f
    return Rect(
        center.x - halfWidth,
        center.y - halfHeight,
        center.x + halfWidth,
        center.y + halfHeight,
    )
}

// endregion
