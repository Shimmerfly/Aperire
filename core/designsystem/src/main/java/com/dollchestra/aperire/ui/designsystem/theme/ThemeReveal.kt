package com.dollchestra.aperire.ui.designsystem.theme

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val REVEAL_DURATION_MS = 420
private const val CAPTURE_TIMEOUT_MS = 120L
private const val EDGE_SHADOW_MAX_ALPHA = 0.14f
private const val EDGE_FADE_IN_END = 0.08f
private const val EDGE_FADE_OUT_START = 0.82f
private val CURTAIN_FEATHER_WIDTH = 18.dp
private val LEGACY_EDGE_STROKE_WIDTH = 6.dp

private const val CURTAIN_REVEAL_AGSL = """
uniform shader uSnapshot;
uniform float2 uOrigin;
uniform float uRadius;
uniform float uFeather;
uniform float uEdgeShadowAlpha;

half4 main(float2 coord) {
    float dist = distance(coord, uOrigin);
    float innerRadius = uRadius - uFeather;
    if (dist <= innerRadius) {
        return half4(0.0);
    }
    if (dist >= uRadius) {
        return uSnapshot.eval(coord);
    }
    float t = smoothstep(innerRadius, uRadius, dist);
    half4 oldColor = uSnapshot.eval(coord);
    float shadow = (1.0 - t) * t * 4.0 * uEdgeShadowAlpha;
    return oldColor * t + half4(0.0, 0.0, 0.0, shadow);
}
"""

val LocalThemeRevealController = staticCompositionLocalOf<ThemeRevealController?> { null }

fun ThemeRevealController?.runWithReveal(
    shouldReveal: Boolean,
    origin: Offset = Offset.Unspecified,
    onApplyTheme: () -> Unit,
) {
    if (shouldReveal && this != null) {
        triggerReveal(origin = origin, onApplyTheme = onApplyTheme)
    } else {
        onApplyTheme()
    }
}

@Composable
fun rememberThemeRevealController(): ThemeRevealController {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    return remember(scope, context) {
        ThemeRevealController(scope = scope, appContext = context)
    }
}

/**
 * 根级主题圆形揭幕（Curtain Reveal）控制器。
 *
 * 在主题真正变更前捕获一帧静态 GPU 像素快照作为顶层旧主题帷幕，
 * 底层完成单帧新主题切换与纹理预热后，仅在 Draw 阶段从触发点向外揭开帷幕，全程零 Compose 重组。
 */
@Stable
class ThemeRevealController(
    private val scope: CoroutineScope,
    private val appContext: Context,
) {
    private val generationCounter = AtomicLong(0L)
    private var activeJob: Job? = null
    private var lastTouchOrigin: Offset = Offset.Unspecified

    internal var captureLayer: GraphicsLayer? = null
    internal var containerSize: IntSize = IntSize.Zero
    internal var pendingCaptureSignal by mutableStateOf<CompletableDeferred<Unit>?>(null)
        private set
    internal var overlaySnapshot by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var revealOrigin by mutableStateOf(Offset.Unspecified)
        private set

    private val progressAnimatable = Animatable(0f)

    val revealProgress: Float
        get() = progressAnimatable.value

    val isRevealing: Boolean
        get() = overlaySnapshot != null

    internal fun recordTouchOrigin(position: Offset) {
        lastTouchOrigin = position
    }

    /**
     * 从 [origin]（未指定时回落到最近一次指尖落点或顶部居中）执行圆形揭幕并提交 [onApplyTheme]。
     */
    fun triggerReveal(
        origin: Offset = Offset.Unspecified,
        onApplyTheme: () -> Unit,
    ) {
        val layer = captureLayer
        val size = containerSize
        val hasValidViewport = size.width > 0 && size.height > 0
        if (layer == null || !hasValidViewport || isSystemAnimationDisabled(appContext)) {
            cancelAndClear()
            onApplyTheme()
            return
        }

        val resolvedOrigin = resolveRevealOrigin(
            explicitOrigin = origin,
            lastTouchOrigin = lastTouchOrigin,
            containerSize = size,
        )
        val gen = generationCounter.incrementAndGet()
        activeJob?.cancel()
        pendingCaptureSignal = null

        activeJob = scope.launch {
            val snapshot = captureCurrentFrame(layer)
            if (generationCounter.get() != gen) return@launch

            if (snapshot == null) {
                overlaySnapshot = null
                onApplyTheme()
                return@launch
            }

            snapshot.prepareToDraw()
            overlaySnapshot = snapshot
            revealOrigin = resolvedOrigin
            progressAnimatable.snapTo(0f)
            onApplyTheme()

            // 等待新主题重组帧首绘制完成且快照纹理提交 GPU 后再起跑，消除首帧跳变。
            withFrameNanos { }
            if (generationCounter.get() != gen) return@launch

            try {
                progressAnimatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = REVEAL_DURATION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                )
            } finally {
                if (generationCounter.get() == gen) {
                    overlaySnapshot = null
                    revealOrigin = Offset.Unspecified
                }
            }
        }
    }

    private suspend fun captureCurrentFrame(layer: GraphicsLayer): ImageBitmap? {
        val signal = CompletableDeferred<Unit>()
        pendingCaptureSignal = signal
        val recorded = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
            signal.await()
            true
        } ?: false
        if (pendingCaptureSignal === signal) {
            pendingCaptureSignal = null
        }
        if (!recorded) return null
        return runCatching { layer.toImageBitmap() }.getOrNull()
    }

    private fun cancelAndClear() {
        generationCounter.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        pendingCaptureSignal = null
        overlaySnapshot = null
        revealOrigin = Offset.Unspecified
    }
}

@Composable
fun ThemeRevealHost(
    controller: ThemeRevealController,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val captureLayer = rememberGraphicsLayer()
    DisposableEffect(controller, captureLayer) {
        controller.captureLayer = captureLayer
        onDispose {
            if (controller.captureLayer === captureLayer) {
                controller.captureLayer = null
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { controller.containerSize = it }
            .pointerInput(controller) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    controller.recordTouchOrigin(down.position)
                }
            }
            .drawWithContent {
                val pendingSignal = controller.pendingCaptureSignal
                if (pendingSignal != null) {
                    captureLayer.record {
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(captureLayer)
                    pendingSignal.complete(Unit)
                } else {
                    drawContent()
                }
            },
    ) {
        content()
        ThemeRevealOverlaySlot(controller = controller)
    }
}

@Composable
private fun ThemeRevealOverlaySlot(controller: ThemeRevealController) {
    val snapshot = controller.overlaySnapshot ?: return
    ThemeRevealCurtainOverlay(
        snapshot = snapshot,
        controller = controller,
    )
}

@Composable
private fun ThemeRevealCurtainOverlay(
    snapshot: ImageBitmap,
    controller: ThemeRevealController,
) {
    val agslRenderer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        remember(snapshot) { AgslCurtainRenderer(snapshot) }
    } else {
        null
    }
    val legacyClipPath = if (agslRenderer == null) remember { Path() } else null

    Canvas(modifier = Modifier.fillMaxSize()) {
        val dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
        if (dstSize.width <= 0 || dstSize.height <= 0) return@Canvas

        val progress = controller.revealProgress.coerceIn(0f, 1f)
        val origin = resolveRevealOrigin(
            explicitOrigin = controller.revealOrigin,
            lastTouchOrigin = Offset.Unspecified,
            containerSize = dstSize,
        )

        if (agslRenderer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val featherPx = CURTAIN_FEATHER_WIDTH.toPx()
            val maxRadius = computeRevealMaxRadius(origin, size.width, size.height) + featherPx
            val currentRadius = maxRadius * progress
            if (currentRadius <= 0.5f) {
                drawImage(image = snapshot, dstSize = dstSize)
                return@Canvas
            }
            agslRenderer.draw(
                drawScope = this,
                origin = origin,
                radius = currentRadius,
                featherPx = featherPx,
                edgeShadowAlpha = computeCurtainEdgeAlpha(progress),
            )
        } else if (legacyClipPath != null) {
            drawLegacyClipCurtain(
                snapshot = snapshot,
                dstSize = dstSize,
                origin = origin,
                progress = progress,
                clipPath = legacyClipPath,
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslCurtainRenderer(
    private val snapshot: ImageBitmap,
) {
    private val bitmapShader = BitmapShader(
        snapshot.asAndroidBitmap(),
        Shader.TileMode.CLAMP,
        Shader.TileMode.CLAMP,
    )
    private val shaderMatrix = Matrix()
    private val runtimeShader = RuntimeShader(CURTAIN_REVEAL_AGSL).apply {
        setInputShader("uSnapshot", bitmapShader)
    }
    private val nativePaint = Paint().apply {
        isAntiAlias = true
        shader = runtimeShader
    }
    private var lastWidth = -1f
    private var lastHeight = -1f

    fun draw(
        drawScope: DrawScope,
        origin: Offset,
        radius: Float,
        featherPx: Float,
        edgeShadowAlpha: Float,
    ) {
        val width = drawScope.size.width
        val height = drawScope.size.height
        if (width != lastWidth || height != lastHeight) {
            lastWidth = width
            lastHeight = height
            val scaleX = width / snapshot.width.coerceAtLeast(1).toFloat()
            val scaleY = height / snapshot.height.coerceAtLeast(1).toFloat()
            shaderMatrix.setScale(scaleX, scaleY)
            bitmapShader.setLocalMatrix(shaderMatrix)
            runtimeShader.setInputShader("uSnapshot", bitmapShader)
        }
        runtimeShader.setFloatUniform("uOrigin", origin.x, origin.y)
        runtimeShader.setFloatUniform("uRadius", radius)
        runtimeShader.setFloatUniform("uFeather", featherPx)
        runtimeShader.setFloatUniform("uEdgeShadowAlpha", edgeShadowAlpha)
        drawScope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, width, height, nativePaint)
        }
    }
}

private fun DrawScope.drawLegacyClipCurtain(
    snapshot: ImageBitmap,
    dstSize: IntSize,
    origin: Offset,
    progress: Float,
    clipPath: Path,
) {
    val maxRadius = computeRevealMaxRadius(
        origin = origin,
        width = size.width,
        height = size.height,
    )
    val currentRadius = maxRadius * progress
    if (currentRadius <= 0.5f) {
        drawImage(image = snapshot, dstSize = dstSize)
        return
    }

    clipPath.rewind()
    clipPath.addOval(Rect(center = origin, radius = currentRadius))
    clipPath(path = clipPath, clipOp = ClipOp.Difference) {
        drawImage(image = snapshot, dstSize = dstSize)
    }

    val edgeAlpha = computeCurtainEdgeAlpha(progress)
    if (edgeAlpha > 0f && currentRadius > 2f) {
        val strokeWidthPx = LEGACY_EDGE_STROKE_WIDTH.toPx()
        drawCircle(
            color = Color.Black.copy(alpha = edgeAlpha * 0.65f),
            radius = (currentRadius - strokeWidthPx * 0.5f).coerceAtLeast(1f),
            center = origin,
            style = Stroke(width = strokeWidthPx),
        )
    }
}

internal fun resolveRevealOrigin(
    explicitOrigin: Offset,
    lastTouchOrigin: Offset,
    containerSize: IntSize,
): Offset {
    val candidate = when {
        explicitOrigin != Offset.Unspecified -> explicitOrigin
        lastTouchOrigin != Offset.Unspecified -> lastTouchOrigin
        else -> Offset(containerSize.width * 0.5f, 0f)
    }
    return Offset(
        x = candidate.x.coerceIn(0f, containerSize.width.toFloat().coerceAtLeast(0f)),
        y = candidate.y.coerceIn(0f, containerSize.height.toFloat().coerceAtLeast(0f)),
    )
}

internal fun computeRevealMaxRadius(
    origin: Offset,
    width: Float,
    height: Float,
): Float {
    val maxDx = maxOf(origin.x, width - origin.x)
    val maxDy = maxOf(origin.y, height - origin.y)
    return hypot(maxDx, maxDy)
}

internal fun computeCurtainEdgeAlpha(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0f || clamped >= 1f) return 0f
    val factor = when {
        clamped < EDGE_FADE_IN_END -> clamped / EDGE_FADE_IN_END
        clamped > EDGE_FADE_OUT_START -> (1f - clamped) / (1f - EDGE_FADE_OUT_START)
        else -> 1f
    }
    return (EDGE_SHADOW_MAX_ALPHA * factor).coerceIn(0f, EDGE_SHADOW_MAX_ALPHA)
}

private fun isSystemAnimationDisabled(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)
    return scale == 0f
}
