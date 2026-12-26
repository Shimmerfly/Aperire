package com.dollchestra.aperire.ui.designsystem.kit

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val PROGRAMMATIC_PUSH_DURATION_MS = 260
private const val PROGRAMMATIC_POP_DURATION_MS = 220
private const val PREDICTIVE_COMMIT_DURATION_MS = 200
private const val PROGRAMMATIC_FOREGROUND_SLIDE_FRACTION = 0.26f
private const val PROGRAMMATIC_UNDERLAY_PARALLAX_FRACTION = 0.14f
private const val PREDICTIVE_MAX_SHIFT_FRACTION = 0.22f
private const val PREDICTIVE_COMMIT_EXTRA_SHIFT_FRACTION = 0.22f
private const val PREDICTIVE_UNDERLAY_PARALLAX_FRACTION = 0.12f
private const val PREDICTIVE_FOREGROUND_MIN_SCALE = 0.94f
private const val PREDICTIVE_COMMIT_END_SCALE = 0.91f
private const val PREDICTIVE_UNDERLAY_START_SCALE = 0.96f
private const val PREDICTIVE_UNDERLAY_MIN_ALPHA = 0.60f
private const val SCRIM_ALPHA_LIGHT = 0.08f
private const val SCRIM_ALPHA_DARK = 0.18f
private val PREDICTIVE_MAX_CORNER_RADIUS = 20.dp
private val PREDICTIVE_MAX_ELEVATION = 6.dp
private val PREDICTIVE_GESTURE_EASING = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

private enum class SheetDrillDownPhase {
    Idle,
    Pushing,
    Popping,
    PredictiveGesture,
    PredictiveCancel,
    PredictiveCommit,
}

private enum class SheetDrillDownLayerRole {
    Single,
    Underlay,
    Foreground,
}

private data class SheetDrillDownLayer<T : Any>(
    val entry: T,
    val role: SheetDrillDownLayerRole,
)

private data class DrillDownFrameSnapshot(
    val underlayTranslationX: Float,
    val underlayScale: Float,
    val underlayAlpha: Float,
    val foregroundTranslationX: Float,
    val foregroundScale: Float,
    val foregroundAlpha: Float,
    val foregroundCornerRadiusPx: Float,
    val foregroundElevationPx: Float,
    val scrimAlpha: Float,
)

@Stable
private class SheetDrillDownFrame {
    var underlayTranslationX by mutableFloatStateOf(0f)
    var underlayScale by mutableFloatStateOf(1f)
    var underlayAlpha by mutableFloatStateOf(1f)
    var foregroundTranslationX by mutableFloatStateOf(0f)
    var foregroundScale by mutableFloatStateOf(1f)
    var foregroundAlpha by mutableFloatStateOf(1f)
    var foregroundCornerRadiusPx by mutableFloatStateOf(0f)
    var foregroundElevationPx by mutableFloatStateOf(0f)
    var scrimAlpha by mutableFloatStateOf(0f)

    fun snapshot(): DrillDownFrameSnapshot = DrillDownFrameSnapshot(
        underlayTranslationX = underlayTranslationX,
        underlayScale = underlayScale,
        underlayAlpha = underlayAlpha,
        foregroundTranslationX = foregroundTranslationX,
        foregroundScale = foregroundScale,
        foregroundAlpha = foregroundAlpha,
        foregroundCornerRadiusPx = foregroundCornerRadiusPx,
        foregroundElevationPx = foregroundElevationPx,
        scrimAlpha = scrimAlpha,
    )

    fun update(
        underlayTranslationX: Float = 0f,
        underlayScale: Float = 1f,
        underlayAlpha: Float = 1f,
        foregroundTranslationX: Float = 0f,
        foregroundScale: Float = 1f,
        foregroundAlpha: Float = 1f,
        foregroundCornerRadiusPx: Float = 0f,
        foregroundElevationPx: Float = 0f,
        scrimAlpha: Float = 0f,
    ) {
        this.underlayTranslationX = underlayTranslationX
        this.underlayScale = underlayScale
        this.underlayAlpha = underlayAlpha
        this.foregroundTranslationX = foregroundTranslationX
        this.foregroundScale = foregroundScale
        this.foregroundAlpha = foregroundAlpha
        this.foregroundCornerRadiusPx = foregroundCornerRadiusPx
        this.foregroundElevationPx = foregroundElevationPx
        this.scrimAlpha = scrimAlpha
    }

    fun resetIdle() {
        update()
    }
}

private class CachedCornerShapeHolder {
    private var cachedRadiusPx: Int = -1
    private var cachedShape: RoundedCornerShape? = null

    fun resolve(radiusPx: Float): RoundedCornerShape {
        val rounded = radiusPx.roundToInt().coerceAtLeast(1)
        val existing = cachedShape
        if (existing != null && cachedRadiusPx == rounded) {
            return existing
        }
        return RoundedCornerShape(rounded.toFloat()).also {
            cachedRadiusPx = rounded
            cachedShape = it
        }
    }
}

@Stable
private class SheetDrillDownController<T : Any>(
    initialStack: List<T>,
    initialKeys: List<Any>,
    private val scope: CoroutineScope,
) {
    var phase by mutableStateOf(SheetDrillDownPhase.Idle)
        private set

    var underlayEntry by mutableStateOf<T?>(null)
        private set

    var foregroundEntry by mutableStateOf(initialStack.last())
        private set

    val frame = SheetDrillDownFrame()

    var containerSize: IntSize = IntSize.Zero

    private var animationJob: Job? = null
    private var lastSyncedKeys: List<Any> = initialKeys
    private var lastSyncedTop: T = initialStack.last()
    private var layoutDirSign: Float = 1f
    private var maxCornerPx: Float = 0f
    private var maxElevationPx: Float = 0f
    private var maxScrimAlpha: Float = SCRIM_ALPHA_LIGHT

    private var swipeEdge: Int = NavigationEvent.EDGE_LEFT
    private var rawProgress: Float = 0f
    private var velocity: Float = 0f
    private var lastEventTimeMs: Long = 0L

    fun updateMetrics(
        isRtl: Boolean,
        density: Float,
        darkTheme: Boolean,
    ) {
        layoutDirSign = if (isRtl) -1f else 1f
        maxCornerPx = PREDICTIVE_MAX_CORNER_RADIUS.value * density
        maxElevationPx = PREDICTIVE_MAX_ELEVATION.value * density
        maxScrimAlpha = if (darkTheme) SCRIM_ALPHA_DARK else SCRIM_ALPHA_LIGHT
    }

    fun syncBackStack(
        backStack: List<T>,
        contentKey: (T) -> Any,
    ) {
        val newKeys = backStack.map(contentKey)
        val newTop = backStack.last()
        val newPrevious = backStack.getOrNull(backStack.lastIndex - 1)

        if (newKeys == lastSyncedKeys) {
            lastSyncedTop = newTop
            syncInPlaceEntries(newTop = newTop, newPrevious = newPrevious)
            return
        }

        val oldKeys = lastSyncedKeys
        val oldTop = lastSyncedTop
        lastSyncedKeys = newKeys
        lastSyncedTop = newTop

        val currentUnderlayKey = underlayEntry?.let(contentKey)
        if (phase == SheetDrillDownPhase.PredictiveCommit && currentUnderlayKey == newKeys.last()) {
            underlayEntry = newTop
            return
        }

        if (containerSize.width <= 0) {
            settleIdle(newTop)
            return
        }

        if (newKeys.size < oldKeys.size) {
            startProgrammaticPop(underlay = newTop, exitingForeground = oldTop)
        } else {
            startProgrammaticPush(exitingUnderlay = oldTop, enteringForeground = newTop)
        }
    }

    private fun syncInPlaceEntries(newTop: T, newPrevious: T?) {
        when (phase) {
            SheetDrillDownPhase.Idle,
            SheetDrillDownPhase.Pushing,
            -> foregroundEntry = newTop
            SheetDrillDownPhase.PredictiveGesture,
            SheetDrillDownPhase.PredictiveCancel,
            -> {
                foregroundEntry = newTop
                underlayEntry = newPrevious
            }
            SheetDrillDownPhase.Popping,
            SheetDrillDownPhase.PredictiveCommit,
            -> underlayEntry = newTop
        }
    }

    fun startPredictiveGesture(
        previousEntry: T,
        currentEntry: T,
        swipeEdge: Int,
        initialProgress: Float,
    ) {
        if (containerSize.width <= 0) return
        animationJob?.cancel()
        animationJob = null
        this.swipeEdge = swipeEdge
        rawProgress = 0f
        velocity = 0f
        lastEventTimeMs = SystemClock.uptimeMillis()
        underlayEntry = previousEntry
        foregroundEntry = currentEntry
        phase = SheetDrillDownPhase.PredictiveGesture
        updatePredictiveFrame(initialProgress.coerceIn(0f, 1f))
    }

    fun updatePredictiveGesture(progress: Float) {
        if (phase != SheetDrillDownPhase.PredictiveGesture) return
        val now = SystemClock.uptimeMillis()
        val dt = now - lastEventTimeMs
        val clamped = progress.coerceIn(0f, 1f)
        if (dt > 0L) {
            velocity = (clamped - rawProgress) * 1000f / dt
        }
        lastEventTimeMs = now
        updatePredictiveFrame(clamped)
    }

    fun cancelPredictiveBack() {
        if (phase != SheetDrillDownPhase.PredictiveGesture) return
        animationJob?.cancel()
        phase = SheetDrillDownPhase.PredictiveCancel
        val startRaw = rawProgress
        val startVelocity = velocity
        animationJob = scope.launch {
            if (startRaw > 0f) {
                animate(
                    initialValue = startRaw,
                    targetValue = 0f,
                    initialVelocity = startVelocity,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                        visibilityThreshold = 0.005f,
                    ),
                ) { value, _ ->
                    updatePredictiveFrame(value.coerceIn(0f, 1f))
                }
            }
            settleIdle(foregroundEntry)
        }
    }

    fun commitPredictiveBack(onPop: () -> Unit) {
        if (phase != SheetDrillDownPhase.PredictiveGesture) {
            onPop()
            return
        }
        val targetUnderlay = underlayEntry ?: run {
            onPop()
            return
        }
        animationJob?.cancel()
        val startFrame = frame.snapshot()
        val width = containerSize.width.toFloat().coerceAtLeast(1f)
        val dir = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        val targetForegroundX = startFrame.foregroundTranslationX +
            width * PREDICTIVE_COMMIT_EXTRA_SHIFT_FRACTION * dir

        // 先切入 PredictiveCommit 再同步派发退栈，确保 syncBackStack 接管目标页而不打断收尾动画。
        phase = SheetDrillDownPhase.PredictiveCommit
        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PREDICTIVE_COMMIT_DURATION_MS,
                    easing = LinearEasing,
                ),
            ) { fraction, _ ->
                val spatial = MotionTokens.M3EmphasizedEasing.transform(fraction)
                val fgAlpha = (startFrame.foregroundAlpha * (1f - fraction / 0.65f)).coerceIn(0f, 1f)
                frame.update(
                    underlayTranslationX = lerp(startFrame.underlayTranslationX, 0f, spatial),
                    underlayScale = lerp(startFrame.underlayScale, 1f, spatial),
                    underlayAlpha = lerp(startFrame.underlayAlpha, 1f, (fraction * 1.6f).coerceIn(0f, 1f)),
                    foregroundTranslationX = lerp(startFrame.foregroundTranslationX, targetForegroundX, spatial),
                    foregroundScale = lerp(startFrame.foregroundScale, PREDICTIVE_COMMIT_END_SCALE, spatial),
                    foregroundAlpha = fgAlpha,
                    foregroundCornerRadiusPx = startFrame.foregroundCornerRadiusPx,
                    foregroundElevationPx = startFrame.foregroundElevationPx * (1f - fraction),
                    scrimAlpha = startFrame.scrimAlpha * (1f - fraction),
                )
            }
            settleIdle(underlayEntry ?: targetUnderlay)
        }
        onPop()
    }

    private fun startProgrammaticPush(
        exitingUnderlay: T,
        enteringForeground: T,
    ) {
        animationJob?.cancel()
        val width = containerSize.width.toFloat().coerceAtLeast(1f)
        val dir = layoutDirSign
        underlayEntry = exitingUnderlay
        foregroundEntry = enteringForeground
        phase = SheetDrillDownPhase.Pushing
        frame.update(
            underlayTranslationX = 0f,
            underlayScale = 1f,
            underlayAlpha = 1f,
            foregroundTranslationX = width * PROGRAMMATIC_FOREGROUND_SLIDE_FRACTION * dir,
            foregroundScale = 1f,
            foregroundAlpha = 0f,
            scrimAlpha = 0f,
        )
        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PROGRAMMATIC_PUSH_DURATION_MS,
                    easing = LinearEasing,
                ),
            ) { fraction, _ ->
                val spatial = MotionTokens.M3DecelerateEasing.transform(fraction)
                val fgAlpha = (fraction / 0.45f).coerceIn(0f, 1f)
                val bgAlpha = lerp(1f, PREDICTIVE_UNDERLAY_MIN_ALPHA, spatial)
                frame.update(
                    underlayTranslationX = -width * PROGRAMMATIC_UNDERLAY_PARALLAX_FRACTION * spatial * dir,
                    underlayScale = lerp(1f, PREDICTIVE_UNDERLAY_START_SCALE, spatial),
                    underlayAlpha = bgAlpha,
                    foregroundTranslationX = width * PROGRAMMATIC_FOREGROUND_SLIDE_FRACTION * (1f - spatial) * dir,
                    foregroundScale = 1f,
                    foregroundAlpha = fgAlpha,
                    scrimAlpha = maxScrimAlpha * spatial,
                )
            }
            settleIdle(enteringForeground)
        }
    }

    private fun startProgrammaticPop(
        underlay: T,
        exitingForeground: T,
    ) {
        animationJob?.cancel()
        val width = containerSize.width.toFloat().coerceAtLeast(1f)
        val dir = layoutDirSign
        underlayEntry = underlay
        foregroundEntry = exitingForeground
        phase = SheetDrillDownPhase.Popping
        frame.update(
            underlayTranslationX = -width * PROGRAMMATIC_UNDERLAY_PARALLAX_FRACTION * dir,
            underlayScale = PREDICTIVE_UNDERLAY_START_SCALE,
            underlayAlpha = PREDICTIVE_UNDERLAY_MIN_ALPHA,
            foregroundTranslationX = 0f,
            foregroundScale = 1f,
            foregroundAlpha = 1f,
            scrimAlpha = maxScrimAlpha,
        )
        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PROGRAMMATIC_POP_DURATION_MS,
                    easing = LinearEasing,
                ),
            ) { fraction, _ ->
                val spatial = MotionTokens.M3EmphasizedEasing.transform(fraction)
                val fgAlpha = (1f - fraction / 0.6f).coerceIn(0f, 1f)
                frame.update(
                    underlayTranslationX = -width * PROGRAMMATIC_UNDERLAY_PARALLAX_FRACTION * (1f - spatial) * dir,
                    underlayScale = lerp(PREDICTIVE_UNDERLAY_START_SCALE, 1f, spatial),
                    underlayAlpha = lerp(PREDICTIVE_UNDERLAY_MIN_ALPHA, 1f, (fraction * 1.4f).coerceIn(0f, 1f)),
                    foregroundTranslationX = width * PROGRAMMATIC_FOREGROUND_SLIDE_FRACTION * spatial * dir,
                    foregroundScale = 1f,
                    foregroundAlpha = fgAlpha,
                    scrimAlpha = maxScrimAlpha * (1f - fraction),
                )
            }
            settleIdle(underlayEntry ?: underlay)
        }
    }

    private fun updatePredictiveFrame(progress: Float) {
        rawProgress = progress
        val interpolated = PREDICTIVE_GESTURE_EASING.transform(progress)
        val width = containerSize.width.toFloat().coerceAtLeast(1f)
        val dir = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        frame.update(
            underlayTranslationX = -width * PREDICTIVE_UNDERLAY_PARALLAX_FRACTION * (1f - interpolated) * dir,
            underlayScale = lerp(PREDICTIVE_UNDERLAY_START_SCALE, 1f, interpolated),
            underlayAlpha = lerp(PREDICTIVE_UNDERLAY_MIN_ALPHA, 1f, interpolated),
            foregroundTranslationX = width * PREDICTIVE_MAX_SHIFT_FRACTION * interpolated * dir,
            foregroundScale = lerp(1f, PREDICTIVE_FOREGROUND_MIN_SCALE, interpolated),
            foregroundAlpha = 1f,
            foregroundCornerRadiusPx = maxCornerPx * interpolated,
            foregroundElevationPx = maxElevationPx * interpolated,
            scrimAlpha = maxScrimAlpha * (1f - interpolated),
        )
    }

    private fun settleIdle(target: T) {
        animationJob = null
        phase = SheetDrillDownPhase.Idle
        foregroundEntry = target
        underlayEntry = null
        rawProgress = 0f
        velocity = 0f
        frame.resetIdle()
    }
}

/**
 * 抽屉内钻通用路由容器：
 * - 自动向宿主 [AperireModalBottomSheet] 注册二级返回拦截（含系统手势与键盘 ESC），根页时自动交还外层关闭手势；
 * - 支持任意深度栈的预测式返回跟手动画（Draw 阶段零重组、左右边缘方向自适应、松手无缝续接、取消弹簧回弹）与统一轴向转场；
 * - 嵌套使用时遵循 LIFO 优先级，子栈先逐级退回，归根后再由父栈或抽屉接管。
 */
@Composable
fun <T : Any> AperireSheetDrillDownHost(
    backStack: List<T>,
    onPop: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentKey: (T) -> Any = { it },
    content: @Composable (entry: T) -> Unit,
) {
    require(backStack.isNotEmpty()) { "AperireSheetDrillDownHost requires a non-empty backStack" }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val sheetContainerColor = LocalSheetContainerColor.current
    val resolvedSurfaceColor = if (sheetContainerColor.isSpecified) {
        sheetContainerColor
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val isDarkTheme = remember(resolvedSurfaceColor) { resolvedSurfaceColor.luminance() < 0.5f }
    val cornerShapeCache = remember { CachedCornerShapeHolder() }

    val controller = remember(scope) {
        SheetDrillDownController(
            initialStack = backStack,
            initialKeys = backStack.map(contentKey),
            scope = scope,
        )
    }
    controller.updateMetrics(isRtl = isRtl, density = density, darkTheme = isDarkTheme)

    LaunchedEffect(backStack, contentKey) {
        controller.syncBackStack(backStack, contentKey)
    }

    SheetDrillDownBackBridge(
        backStack = backStack,
        enabled = enabled,
        controller = controller,
        onPop = onPop,
    )

    val phase = controller.phase
    val layers = resolveActiveLayers(
        phase = phase,
        underlay = controller.underlayEntry,
        foreground = controller.foregroundEntry,
        contentKey = contentKey,
    )
    val shouldAnimateSize = phase != SheetDrillDownPhase.PredictiveGesture &&
        phase != SheetDrillDownPhase.PredictiveCancel

    Box(
        contentAlignment = Alignment.TopStart,
        modifier = modifier
            .then(if (phase != SheetDrillDownPhase.Idle) Modifier.clipToBounds() else Modifier)
            .then(
                if (shouldAnimateSize) {
                    Modifier.animateContentSize(animationSpec = MotionTokens.SmoothPlacementIntSize)
                } else {
                    Modifier
                }
            )
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    controller.containerSize = size
                }
            },
    ) {
        layers.forEach { layer ->
            key(contentKey(layer.entry)) {
                SheetDrillDownLayerContainer(
                    role = layer.role,
                    phase = phase,
                    frame = controller.frame,
                    surfaceColor = resolvedSurfaceColor,
                    cornerShapeCache = cornerShapeCache,
                ) {
                    content(layer.entry)
                }
            }
        }
    }
}

@Composable
private fun <T : Any> SheetDrillDownBackBridge(
    backStack: List<T>,
    enabled: Boolean,
    controller: SheetDrillDownController<T>,
    onPop: () -> Unit,
) {
    val currentBackStack by rememberUpdatedState(backStack)
    val currentOnPop by rememberUpdatedState(onPop)
    val canPop = enabled && backStack.size > 1
    val backInterceptState = LocalSheetBackInterceptState.current

    DisposableEffect(backInterceptState, canPop) {
        if (backInterceptState == null || !canPop) {
            onDispose {}
        } else {
            val unregister = backInterceptState.register { currentOnPop() }
            onDispose { unregister() }
        }
    }

    var gestureActive by remember { mutableStateOf(false) }
    NavigationBackGestureHandler(
        enabled = canPop,
        onBackStart = { event ->
            val stack = currentBackStack
            if (stack.size > 1) {
                gestureActive = true
                controller.startPredictiveGesture(
                    previousEntry = stack[stack.lastIndex - 1],
                    currentEntry = stack.last(),
                    swipeEdge = event.swipeEdge,
                    initialProgress = event.progress,
                )
            }
        },
        onBackProgress = { event ->
            val stack = currentBackStack
            if (stack.size > 1) {
                if (!gestureActive) {
                    gestureActive = true
                    controller.startPredictiveGesture(
                        previousEntry = stack[stack.lastIndex - 1],
                        currentEntry = stack.last(),
                        swipeEdge = event.swipeEdge,
                        initialProgress = event.progress,
                    )
                } else {
                    controller.updatePredictiveGesture(event.progress)
                }
            }
        },
        onBackCancel = {
            if (gestureActive) {
                gestureActive = false
                controller.cancelPredictiveBack()
            }
        },
        onBackComplete = {
            if (gestureActive) {
                gestureActive = false
                controller.commitPredictiveBack { currentOnPop() }
            } else {
                currentOnPop()
            }
        },
    )
}

@Composable
private fun BoxScope.SheetDrillDownLayerContainer(
    role: SheetDrillDownLayerRole,
    phase: SheetDrillDownPhase,
    frame: SheetDrillDownFrame,
    surfaceColor: Color,
    cornerShapeCache: CachedCornerShapeHolder,
    content: @Composable () -> Unit,
) {
    val matchBoxSize = shouldLayerMatchParentSize(role, phase)
    val blockInput = shouldLayerBlockInput(role, phase)
    val layerModifier = when (role) {
        SheetDrillDownLayerRole.Single -> Modifier
        SheetDrillDownLayerRole.Underlay -> Modifier
            .then(if (matchBoxSize) Modifier.matchParentSize() else Modifier)
            .graphicsLayer {
                translationX = frame.underlayTranslationX
                scaleX = frame.underlayScale
                scaleY = frame.underlayScale
                alpha = frame.underlayAlpha
            }
            .then(if (blockInput) Modifier.blockAllPointerInput() else Modifier)
        SheetDrillDownLayerRole.Foreground -> Modifier
            .then(if (matchBoxSize) Modifier.matchParentSize() else Modifier)
            .graphicsLayer {
                translationX = frame.foregroundTranslationX
                scaleX = frame.foregroundScale
                scaleY = frame.foregroundScale
                alpha = frame.foregroundAlpha
                val cornerPx = frame.foregroundCornerRadiusPx
                if (cornerPx > 0.5f) {
                    shape = cornerShapeCache.resolve(cornerPx)
                    clip = true
                }
                shadowElevation = frame.foregroundElevationPx
            }
            .background(surfaceColor)
            .then(if (blockInput) Modifier.blockAllPointerInput() else Modifier)
    }

    Box(modifier = layerModifier) {
        content()
        if (role == SheetDrillDownLayerRole.Underlay) {
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .drawBehind {
                        val scrim = frame.scrimAlpha
                        if (scrim > 0f) {
                            drawRect(Color.Black, alpha = scrim)
                        }
                    },
            )
        }
    }
}

private fun <T : Any> resolveActiveLayers(
    phase: SheetDrillDownPhase,
    underlay: T?,
    foreground: T,
    contentKey: (T) -> Any,
): List<SheetDrillDownLayer<T>> = if (
    phase != SheetDrillDownPhase.Idle &&
    underlay != null &&
    contentKey(underlay) != contentKey(foreground)
) {
    listOf(
        SheetDrillDownLayer(underlay, SheetDrillDownLayerRole.Underlay),
        SheetDrillDownLayer(foreground, SheetDrillDownLayerRole.Foreground),
    )
} else {
    listOf(SheetDrillDownLayer(foreground, SheetDrillDownLayerRole.Single))
}

private fun shouldLayerMatchParentSize(
    role: SheetDrillDownLayerRole,
    phase: SheetDrillDownPhase,
): Boolean = when (role) {
    SheetDrillDownLayerRole.Single -> false
    SheetDrillDownLayerRole.Underlay -> phase == SheetDrillDownPhase.Pushing ||
        phase == SheetDrillDownPhase.PredictiveGesture ||
        phase == SheetDrillDownPhase.PredictiveCancel
    SheetDrillDownLayerRole.Foreground -> phase == SheetDrillDownPhase.Popping ||
        phase == SheetDrillDownPhase.PredictiveCommit
}

private fun shouldLayerBlockInput(
    role: SheetDrillDownLayerRole,
    phase: SheetDrillDownPhase,
): Boolean = when (role) {
    SheetDrillDownLayerRole.Single -> false
    SheetDrillDownLayerRole.Underlay -> phase != SheetDrillDownPhase.Popping &&
        phase != SheetDrillDownPhase.PredictiveCommit
    SheetDrillDownLayerRole.Foreground -> phase == SheetDrillDownPhase.Popping ||
        phase == SheetDrillDownPhase.PredictiveCommit ||
        phase == SheetDrillDownPhase.PredictiveGesture
}

private fun Modifier.blockAllPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        }
    }
}
