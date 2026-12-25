package com.dollchestra.aperire.ui.navigation

import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.ui.designsystem.kit.LocalPredictiveBackEnabled
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackGestureHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

// region 1. Contracts & Defaults

internal const val ACTIVITY_TRANSITION_MILLIS = 450
internal const val ACTIVITY_OFFSET_DP = 96f
internal const val FIRST_FRAME_STEP_NANOS = 8_333_333L

private object StageTransitionDefaults {
    const val PARALLAX_RATIO = 0.25f
    const val PUSH_SCRIM_LIGHT_ALPHA = 0.12f
    const val PUSH_SCRIM_DARK_ALPHA = 0.28f
    const val PREDICTIVE_SCRIM_LIGHT_ALPHA = 0.2f
    const val PREDICTIVE_SCRIM_DARK_ALPHA = 0.8f
    const val PREDICTIVE_MARGIN_DP = 8f
    const val PREDICTIVE_TARGET_SCALE = 0.9f
    const val PREDICTIVE_CLOSING_ALPHA_RATE = 5f
    const val PREDICTIVE_SPRING_VISIBILITY_THRESHOLD = 0.0075f
    const val PREDICTIVE_MIN_COMMIT_PROGRESS = 0.1f
    const val PREDICTIVE_DEFAULT_FLING_VELOCITY = -1.2f
    const val PREDICTIVE_MAX_FLING_VELOCITY = -10f
    const val DEFAULT_WINDOW_CORNER_RADIUS_DP = 28f
    const val CORNER_CLIP_EPSILON_PX = 0.5f

    fun pushScrimAlpha(darkTheme: Boolean): Float =
        if (darkTheme) PUSH_SCRIM_DARK_ALPHA else PUSH_SCRIM_LIGHT_ALPHA

    fun predictiveScrimAlpha(darkTheme: Boolean): Float =
        if (darkTheme) PREDICTIVE_SCRIM_DARK_ALPHA else PREDICTIVE_SCRIM_LIGHT_ALPHA
}

@Immutable
internal data class StageTransitionContext(
    val widthPx: Float,
    val darkTheme: Boolean,
    val isRtl: Boolean,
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
    private var gestureProgress = 0f

    private var currentClosingRect = Rect.Zero
    private var currentEnteringRect = Rect.Zero

    private val gestureInterpolator = createAospGestureInterpolator()
    private val animatorInterpolator = AccelerateDecelerateInterpolator()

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
        val width = context.widthPx.coerceAtLeast(1f)
        val dir = if (context.isRtl) -1f else 1f
        val enterShift = width * dir
        val parallaxShift = width * StageTransitionDefaults.PARALLAX_RATIO * dir
        val targetScrim = StageTransitionDefaults.pushScrimAlpha(context.darkTheme)

        bottomKey = exitingBottomKey
        topKey = enteringTopKey
        scrimAlpha = 0f
        mode = Mode.ForwardOpen

        bottomTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        topTransform = PageLayerTransform(translationX = enterShift, alpha = 1f)

        animationJob = scope.launch {
            // 等待新压栈页在屏外完成首次组合与布局，避免首帧重计算吃掉前置加速曲线造成瞬移跳帧。
            if (needsComposeSettle) {
                withFrameNanos { }
            }
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { slideFraction ->
                bottomTransform = PageLayerTransform(
                    translationX = -parallaxShift * slideFraction,
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = enterShift * (1f - slideFraction),
                    alpha = 1f,
                )
                scrimAlpha = targetScrim * slideFraction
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
        val width = context.widthPx.coerceAtLeast(1f)
        val dir = if (context.isRtl) -1f else 1f
        val exitShift = width * dir
        val parallaxShift = width * StageTransitionDefaults.PARALLAX_RATIO * dir
        val startScrim = StageTransitionDefaults.pushScrimAlpha(context.darkTheme)

        bottomKey = enteringBottomKey
        topKey = exitingTopKey
        scrimAlpha = startScrim
        mode = Mode.BackwardClose

        bottomTransform = PageLayerTransform(translationX = -parallaxShift, alpha = 1f)
        topTransform = PageLayerTransform(translationX = 0f, alpha = 1f)

        animationJob = scope.launch {
            runStageSlideAnimation(
                easing = emphasizedEasing,
                durationMillis = ACTIVITY_TRANSITION_MILLIS,
            ) { slideFraction ->
                bottomTransform = PageLayerTransform(
                    translationX = -parallaxShift * (1f - slideFraction),
                    alpha = 1f,
                )
                topTransform = PageLayerTransform(
                    translationX = exitShift * slideFraction,
                    alpha = 1f,
                )
                scrimAlpha = startScrim * (1f - slideFraction)
            }
            topTransform = PageLayerTransform(
                translationX = exitShift,
                alpha = 1f,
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
        val startClosing = currentClosingRect
        val startEntering = currentEnteringRect
        val targetShiftX = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -offsetPx else offsetPx
        val targetClosing = bounds.translate(Offset(startClosing.left + targetShiftX, 0f))
        val startVelocity = if (gestureProgress < StageTransitionDefaults.PREDICTIVE_MIN_COMMIT_PROGRESS) {
            StageTransitionDefaults.PREDICTIVE_DEFAULT_FLING_VELOCITY
        } else {
            (-velocity).coerceIn(StageTransitionDefaults.PREDICTIVE_MAX_FLING_VELOCITY, 0f)
        }

        animationJob = scope.launch {
            coroutineScope {
                val fling = Animatable(1f)
                val flingJob = launch {
                    fling.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                            visibilityThreshold = StageTransitionDefaults.PREDICTIVE_SPRING_VISIBILITY_THRESHOLD,
                        ),
                        initialVelocity = startVelocity,
                    )
                }

                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = ACTIVITY_TRANSITION_MILLIS,
                        easing = { animatorInterpolator.getInterpolation(it) },
                    ),
                ) { fraction, _ ->
                    val spatialProgress = emphasizedEasing.transform(fraction)
                    val flingScale = min(fling.value, 1f)
                    val closingRect = lerp(startClosing, targetClosing, spatialProgress).scaleCentered(flingScale)
                    val enteringRect = lerp(startEntering, bounds, spatialProgress).scaleCentered(flingScale)
                    val closingAlpha = max(1f - fraction * StageTransitionDefaults.PREDICTIVE_CLOSING_ALPHA_RATE, 0f)
                    val activeRadius = cornerRadiusPx * (1f - spatialProgress)

                    scrimAlpha = maxScrimAlpha * (1f - fraction)
                    bottomTransform = enteringRect.toLayerTransform(
                        fullWidth = bounds.width,
                        alpha = 1f,
                        cornerRadius = activeRadius,
                    )
                    topTransform = closingRect.toLayerTransform(
                        fullWidth = bounds.width,
                        alpha = closingAlpha,
                        cornerRadius = cornerRadiusPx,
                    )
                }
                flingJob.cancel()
            }
            topTransform = PageLayerTransform(
                scale = 1f,
                translationX = targetClosing.left,
                translationY = targetClosing.top,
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
                        stiffness = Spring.StiffnessMedium,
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
        gestureProgress = 0f
    }

    private fun updatePredictiveGestureFrame(progress: Float) {
        rawProgress = progress
        gestureProgress = gestureInterpolator.getInterpolation(progress)

        var targetClosing = bounds.scaleCentered(StageTransitionDefaults.PREDICTIVE_TARGET_SCALE)
        val targetX = if (swipeEdge == NavigationEvent.EDGE_RIGHT) {
            marginPx - targetClosing.left
        } else {
            bounds.right - targetClosing.right - marginPx
        }
        targetClosing = targetClosing.translate(Offset(targetX, 0f))
        var closing = lerp(bounds, targetClosing, gestureProgress)

        val yShift = computeAospVerticalShift(
            touchY = touchY,
            startY = startY,
            containerHeight = bounds.height,
            maxShiftPx = max(0f, (bounds.height - closing.height) / 2f - marginPx),
        )
        closing = closing.translate(Offset(0f, yShift))

        val startEntering = bounds.translate(Offset(-offsetPx, 0f))
        val entering = lerp(
            startEntering,
            startEntering.scaleCentered(StageTransitionDefaults.PREDICTIVE_TARGET_SCALE),
            gestureProgress,
        ).translate(Offset(0f, yShift))

        currentClosingRect = closing
        currentEnteringRect = entering
        scrimAlpha = maxScrimAlpha

        bottomTransform = entering.toLayerTransform(
            fullWidth = bounds.width,
            alpha = 1f,
            cornerRadius = cornerRadiusPx,
        )
        topTransform = closing.toLayerTransform(
            fullWidth = bounds.width,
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
            transformOrigin = TransformOrigin(0f, 0f)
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
internal fun rememberAospEmphasizedEasing(): Easing {
    val context = LocalContext.current
    return remember(context) {
        val interpolator = AnimationUtils.loadInterpolator(context, android.R.interpolator.fast_out_extra_slow_in)
        Easing { interpolator.getInterpolation(it) }
    }
}

internal suspend fun runStageSlideAnimation(
    easing: Easing,
    durationMillis: Int,
    onStep: (slideFraction: Float) -> Unit,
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
    // 下一 vsync 前置半帧步长锚定起点，避免首帧输出 0f 造成视觉静止。
    var startTimeNanos = Long.MIN_VALUE
    while (true) {
        val finished = withFrameNanos { frameTimeNanos ->
            if (startTimeNanos == Long.MIN_VALUE) {
                startTimeNanos = frameTimeNanos - FIRST_FRAME_STEP_NANOS
            }
            val playTimeNanos = (frameTimeNanos - startTimeNanos).coerceAtLeast(0L)
            val fraction = animation.getValueFromNanos(playTimeNanos).coerceIn(0f, 1f)
            onStep(fraction)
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

private fun Rect.toLayerTransform(
    fullWidth: Float,
    alpha: Float,
    cornerRadius: Float,
): PageLayerTransform = PageLayerTransform(
    scale = if (fullWidth > 0f) width / fullWidth else 1f,
    translationX = left,
    translationY = top,
    alpha = alpha,
    cornerRadius = cornerRadius,
)

// endregion
