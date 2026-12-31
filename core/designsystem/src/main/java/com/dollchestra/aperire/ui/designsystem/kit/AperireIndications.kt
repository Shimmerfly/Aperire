package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val FADE_IN_DURATION_MS = 75
private const val HOLD_EXPAND_DURATION_MS = 380
private const val RELEASE_FINISH_SCALE_MS = 260
private const val RELEASE_FINISH_MIN_MS = 100
private const val RELEASE_FINISH_MAX_MS = 230
private const val RELEASE_FADE_OUT_MS = 220
private const val RIPPLE_CANCEL_FADE_OUT_MS = 120
private const val STATE_LAYER_DURATION_MS = 140

private const val AMBIENT_PRESSED_ALPHA = 0.04f
private const val WAVE_BODY_ALPHA = 0.09f
private const val WAVE_CREST_BOOST_ALPHA = 0.10f
private const val HOVER_FOCUS_ALPHA = 0.06f
private const val CREST_ATTENUATION_START = 0.78f

private const val PRESS_FADE_IN_MS = 55
private const val PRESS_FADE_OUT_MS = 75
private const val PRESS_CANCEL_FADE_OUT_MS = 60
private const val PRESS_STATE_TRANSITION_MS = 100
private const val ALPHA_EPSILON = 0.001f
private const val PRESSED_ALPHA = 0.08f

private val InitialBloomMaxRadius = 14.dp
private val RingMinWidth = 28.dp
private val RingMaxWidth = 64.dp
private val CornerOvershoot = 24.dp

private val HoldExpandEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1.0f)
private val ReleaseFinishEasing = CubicBezierEasing(0.18f, 0.55f, 0.30f, 1.0f)
private val FadeOutEasing = CubicBezierEasing(0.30f, 0.0f, 0.80f, 1.0f)

// region 1. 发光水波纹（LuminousRipple）与共享圆角轮廓缓存

@Composable
fun rememberLuminousRipple(
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.primary,
): IndicationNodeFactory {
    val latestColor by rememberUpdatedState(color)
    val latestShape by rememberUpdatedState(shape)
    return remember {
        LuminousRippleIndication(
            colorProducer = ColorProducer { latestColor },
            shapeProvider = { latestShape },
        )
    }
}

@Composable
internal fun rememberMorphingCornerShape(
    restShape: Shape,
    pressedShape: Shape,
    progressProvider: () -> Float,
): Shape = remember(restShape, pressedShape, progressProvider) {
    if (restShape == pressedShape || restShape !is RoundedCornerShape || pressedShape !is RoundedCornerShape) {
        restShape
    } else {
        MorphingCornerShape(
            start = restShape,
            end = pressedShape,
            progressProvider = progressProvider,
        )
    }
}

@Stable
internal class MorphingCornerShape(
    val start: RoundedCornerShape,
    val end: RoundedCornerShape,
    private val progressProvider: () -> Float,
) : Shape {
    fun currentProgress(): Float = progressProvider().coerceIn(0f, 1f)

    inline fun resolveCornersPx(
        size: Size,
        density: Density,
        block: (topStart: Float, topEnd: Float, bottomEnd: Float, bottomStart: Float) -> Unit,
    ) {
        val p = currentProgress()
        when {
            p <= 0.001f -> block(
                start.topStart.toPx(size, density),
                start.topEnd.toPx(size, density),
                start.bottomEnd.toPx(size, density),
                start.bottomStart.toPx(size, density),
            )
            p >= 0.999f -> block(
                end.topStart.toPx(size, density),
                end.topEnd.toPx(size, density),
                end.bottomEnd.toPx(size, density),
                end.bottomStart.toPx(size, density),
            )
            else -> block(
                lerp(start.topStart.toPx(size, density), end.topStart.toPx(size, density), p),
                lerp(start.topEnd.toPx(size, density), end.topEnd.toPx(size, density), p),
                lerp(start.bottomEnd.toPx(size, density), end.bottomEnd.toPx(size, density), p),
                lerp(start.bottomStart.toPx(size, density), end.bottomStart.toPx(size, density), p),
            )
        }
    }

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        var outline: Outline? = null
        resolveCornersPx(size, density) { ts, te, be, bs ->
            outline = createRoundedOutline(size, layoutDirection, ts, te, be, bs)
        }
        return requireNotNull(outline)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MorphingCornerShape) return false
        return start == other.start && end == other.end && progressProvider === other.progressProvider
    }

    override fun hashCode(): Int {
        var result = start.hashCode()
        result = 31 * result + end.hashCode()
        result = 31 * result + System.identityHashCode(progressProvider)
        return result
    }
}

internal class LuminousRippleOutlineCache {
    private var cachedSize = Size.Unspecified
    private var cachedLayoutDirection: LayoutDirection? = null
    private var cachedShape: Shape? = null
    private var cachedDensity = Float.NaN
    private var cachedFontScale = Float.NaN
    private var cachedTopStartPx = Float.NaN
    private var cachedTopEndPx = Float.NaN
    private var cachedBottomEndPx = Float.NaN
    private var cachedBottomStartPx = Float.NaN
    private var cachedOutline: Outline? = null

    fun reset() {
        cachedOutline = null
        cachedShape = null
        cachedSize = Size.Unspecified
        cachedLayoutDirection = null
        cachedDensity = Float.NaN
        cachedFontScale = Float.NaN
        cachedTopStartPx = Float.NaN
        cachedTopEndPx = Float.NaN
        cachedBottomEndPx = Float.NaN
        cachedBottomStartPx = Float.NaN
    }

    fun resolve(
        shape: Shape,
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
        onRoundedOutlineRebuilt: (Outline.Rounded) -> Unit = {},
    ): Outline {
        var topStartPx = Float.NaN
        var topEndPx = Float.NaN
        var bottomEndPx = Float.NaN
        var bottomStartPx = Float.NaN
        val hasResolvedCorners: Boolean

        when (shape) {
            is MorphingCornerShape -> {
                shape.resolveCornersPx(size, density) { ts, te, be, bs ->
                    topStartPx = ts
                    topEndPx = te
                    bottomEndPx = be
                    bottomStartPx = bs
                }
                hasResolvedCorners = true
            }
            is CornerBasedShape -> {
                topStartPx = shape.topStart.toPx(size, density)
                topEndPx = shape.topEnd.toPx(size, density)
                bottomEndPx = shape.bottomEnd.toPx(size, density)
                bottomStartPx = shape.bottomStart.toPx(size, density)
                hasResolvedCorners = true
            }
            else -> {
                hasResolvedCorners = false
            }
        }

        val existing = cachedOutline
        if (
            existing != null &&
            matchesBaseCache(size, layoutDirection, shape, density) &&
            matchesCachedCorners(hasResolvedCorners, topStartPx, topEndPx, bottomEndPx, bottomStartPx)
        ) {
            return existing
        }

        val outline = if (shape is MorphingCornerShape) {
            createRoundedOutline(size, layoutDirection, topStartPx, topEndPx, bottomEndPx, bottomStartPx)
        } else {
            shape.createOutline(size, layoutDirection, density)
        }
        if (outline is Outline.Rounded) {
            onRoundedOutlineRebuilt(outline)
        }
        cachedSize = size
        cachedLayoutDirection = layoutDirection
        cachedShape = shape
        cachedDensity = density.density
        cachedFontScale = density.fontScale
        cachedTopStartPx = topStartPx
        cachedTopEndPx = topEndPx
        cachedBottomEndPx = bottomEndPx
        cachedBottomStartPx = bottomStartPx
        cachedOutline = outline
        return outline
    }

    private fun matchesBaseCache(
        size: Size,
        layoutDirection: LayoutDirection,
        shape: Shape,
        density: Density,
    ): Boolean = cachedSize == size &&
        cachedLayoutDirection == layoutDirection &&
        cachedShape == shape &&
        cachedDensity == density.density &&
        cachedFontScale == density.fontScale

    private fun matchesCachedCorners(
        hasResolvedCorners: Boolean,
        topStartPx: Float,
        topEndPx: Float,
        bottomEndPx: Float,
        bottomStartPx: Float,
    ): Boolean = if (hasResolvedCorners) {
        val topMatches = topStartPx == cachedTopStartPx && topEndPx == cachedTopEndPx
        val bottomMatches = bottomEndPx == cachedBottomEndPx && bottomStartPx == cachedBottomStartPx
        topMatches && bottomMatches
    } else {
        cachedTopStartPx.isNaN()
    }
}

private fun createRoundedOutline(
    size: Size,
    layoutDirection: LayoutDirection,
    topStart: Float,
    topEnd: Float,
    bottomEnd: Float,
    bottomStart: Float,
): Outline.Rounded {
    val isLtr = layoutDirection == LayoutDirection.Ltr
    return Outline.Rounded(
        RoundRect(
            rect = size.toRect(),
            topLeft = CornerRadius(if (isLtr) topStart else topEnd),
            topRight = CornerRadius(if (isLtr) topEnd else topStart),
            bottomRight = CornerRadius(if (isLtr) bottomEnd else bottomStart),
            bottomLeft = CornerRadius(if (isLtr) bottomStart else bottomEnd),
        ),
    )
}

@Stable
private class LuminousRippleIndication(
    private val colorProducer: ColorProducer,
    private val shapeProvider: () -> Shape,
) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        LuminousRippleNode(
            interactionSource = interactionSource,
            colorProducer = colorProducer,
            shapeProvider = shapeProvider,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LuminousRippleIndication) return false
        return colorProducer == other.colorProducer && shapeProvider == other.shapeProvider
    }

    override fun hashCode(): Int {
        var result = colorProducer.hashCode()
        result = 31 * result + shapeProvider.hashCode()
        return result
    }
}

private class LuminousRippleNode(
    private val interactionSource: InteractionSource,
    private val colorProducer: ColorProducer,
    private val shapeProvider: () -> Shape,
) : Modifier.Node(), DrawModifierNode {

    private val activeRipples = ArrayList<RippleWave>(2)
    private val stateLayerAlpha = Animatable(0f)
    private val clipPath = Path()
    private val outlineCache = LuminousRippleOutlineCache()
    private val onRoundedOutlineRebuilt: (Outline.Rounded) -> Unit = { rounded ->
        clipPath.rewind()
        clipPath.addRoundRect(rounded.roundRect)
    }
    private var stateLayerJob: Job? = null
    private var hoverCount = 0
    private var focusCount = 0
    private var resetStateLayerOnAttach = false

    override fun onAttach() {
        coroutineScope.launch {
            if (resetStateLayerOnAttach) {
                stateLayerAlpha.snapTo(0f)
                resetStateLayerOnAttach = false
                invalidateDraw()
            }
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> startWave(interaction)
                    is PressInteraction.Release -> finishWave(interaction.press, cancelled = false)
                    is PressInteraction.Cancel -> finishWave(interaction.press, cancelled = true)
                    is HoverInteraction.Enter -> {
                        hoverCount++
                        updateStateLayer()
                    }
                    is HoverInteraction.Exit -> {
                        hoverCount = (hoverCount - 1).coerceAtLeast(0)
                        updateStateLayer()
                    }
                    is FocusInteraction.Focus -> {
                        focusCount++
                        updateStateLayer()
                    }
                    is FocusInteraction.Unfocus -> {
                        focusCount = (focusCount - 1).coerceAtLeast(0)
                        updateStateLayer()
                    }
                }
            }
        }
    }

    override fun onDetach() {
        stateLayerJob?.cancel()
        stateLayerJob = null
        activeRipples.clear()
        hoverCount = 0
        focusCount = 0
        resetStateLayerOnAttach = true
        clipPath.rewind()
        outlineCache.reset()
    }

    private fun startWave(press: PressInteraction.Press) {
        val wave = RippleWave(
            press = press,
            color = colorProducer(),
        )
        activeRipples.add(wave)
        invalidateDraw()

        coroutineScope.launch {
            try {
                val expandJob = launch {
                    wave.radiusProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = HOLD_EXPAND_DURATION_MS,
                            easing = HoldExpandEasing,
                        ),
                    )
                }

                val fadeInJob = launch {
                    wave.alpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = FADE_IN_DURATION_MS,
                            easing = LinearEasing,
                        ),
                    )
                }

                val cancelled = wave.releaseSignal.await()
                if (cancelled) {
                    fadeInJob.cancel()
                    wave.alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = RIPPLE_CANCEL_FADE_OUT_MS,
                            easing = LinearEasing,
                        ),
                    )
                    expandJob.cancel()
                } else {
                    val remaining = (1f - wave.radiusProgress.value).coerceIn(0f, 1f)
                    if (remaining > 0.01f) {
                        expandJob.cancel()
                        val finishMs = (remaining * RELEASE_FINISH_SCALE_MS)
                            .toInt()
                            .coerceIn(RELEASE_FINISH_MIN_MS, RELEASE_FINISH_MAX_MS)
                        wave.radiusProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = finishMs,
                                easing = ReleaseFinishEasing,
                            ),
                        )
                    } else {
                        expandJob.join()
                    }

                    fadeInJob.join()
                    wave.alpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = RELEASE_FADE_OUT_MS,
                            easing = FadeOutEasing,
                        ),
                    )
                }
            } finally {
                activeRipples.remove(wave)
                if (isAttached) {
                    invalidateDraw()
                }
            }
        }
    }

    private fun finishWave(press: PressInteraction.Press, cancelled: Boolean) {
        for (i in activeRipples.lastIndex downTo 0) {
            val wave = activeRipples[i]
            if (wave.press === press) {
                wave.releaseSignal.complete(cancelled)
                break
            }
        }
    }

    private fun updateStateLayer() {
        val target = if (hoverCount > 0 || focusCount > 0) HOVER_FOCUS_ALPHA else 0f
        stateLayerJob?.cancel()
        stateLayerJob = coroutineScope.launch {
            stateLayerAlpha.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = STATE_LAYER_DURATION_MS, easing = LinearEasing),
            )
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()

        val rawHoverAlpha = stateLayerAlpha.value
        if (size.isEmpty()) return
        val hoverAlpha = if (resetStateLayerOnAttach) 0f else rawHoverAlpha
        if (activeRipples.isEmpty() && hoverAlpha <= 0f) return

        val outline = outlineCache.resolve(
            shape = shapeProvider(),
            size = size,
            layoutDirection = layoutDirection,
            density = this,
            onRoundedOutlineRebuilt = onRoundedOutlineRebuilt,
        )
        drawWithinOutline(outline) {
            if (hoverAlpha > 0f) {
                drawRect(color = colorProducer().copy(alpha = hoverAlpha))
            }
            if (activeRipples.isNotEmpty()) {
                var maxWaveAlpha = 0f
                var ambientColor = colorProducer()
                for (i in activeRipples.indices) {
                    val wave = activeRipples[i]
                    val a = wave.alpha.value
                    if (a > maxWaveAlpha) {
                        maxWaveAlpha = a
                        ambientColor = wave.color
                    }
                }
                if (maxWaveAlpha > 0.001f) {
                    drawRect(color = ambientColor.copy(alpha = AMBIENT_PRESSED_ALPHA * maxWaveAlpha))
                }
                for (i in activeRipples.indices) {
                    drawWave(activeRipples[i])
                }
            }
        }
    }

    private inline fun DrawScope.drawWithinOutline(
        outline: Outline,
        block: DrawScope.() -> Unit,
    ) {
        when (outline) {
            is Outline.Rectangle -> clipRect(
                left = outline.rect.left,
                top = outline.rect.top,
                right = outline.rect.right,
                bottom = outline.rect.bottom,
                block = block,
            )

            is Outline.Rounded -> clipPath(clipPath, block = block)

            is Outline.Generic -> clipPath(outline.path, block = block)
        }
    }

    private fun DrawScope.drawWave(wave: RippleWave) {
        val alphaFactor = wave.alpha.value
        if (alphaFactor <= 0.001f) return

        val progress = wave.radiusProgress.value
        val origin = resolveOrigin(wave.press.pressPosition, size)
        val maxCornerDistance = maxCornerDistance(origin, size)
        val ringMinPx = RingMinWidth.toPx()
        val ringMaxPx = RingMaxWidth.toPx()

        val startRadius = min(size.height * 0.20f, InitialBloomMaxRadius.toPx()).coerceAtLeast(1f)
        val targetRadius = maxCornerDistance + CornerOvershoot.toPx()
        val currentRadius = startRadius + (targetRadius - startRadius) * progress
        if (currentRadius <= 0.5f) return

        val tailRatio = ((progress - CREST_ATTENUATION_START) / (1f - CREST_ATTENUATION_START)).coerceIn(0f, 1f)
        val brush = wave.resolveBrush(
            origin = origin,
            currentRadius = currentRadius,
            ringMinPx = ringMinPx,
            ringMaxPx = ringMaxPx,
            tailRatio = tailRatio,
        )
        drawCircle(
            brush = brush,
            radius = currentRadius,
            center = origin,
            alpha = alphaFactor,
        )
    }
}

private class RippleWave(
    val press: PressInteraction.Press,
    val color: Color,
) {
    val radiusProgress = Animatable(0f)
    val alpha = Animatable(0f)
    val releaseSignal = CompletableDeferred<Boolean>()
    private var cachedOrigin = Offset.Unspecified
    private var cachedRadius = Float.NaN
    private var cachedRingMinPx = Float.NaN
    private var cachedTailRatio = Float.NaN
    private var cachedBrush: Brush? = null

    private fun matchesCache(
        origin: Offset,
        currentRadius: Float,
        ringMinPx: Float,
        tailRatio: Float,
    ): Boolean {
        if (cachedOrigin != origin) return false
        if (cachedRadius != currentRadius) return false
        if (cachedRingMinPx != ringMinPx) return false
        return cachedTailRatio == tailRatio
    }

    fun resolveBrush(
        origin: Offset,
        currentRadius: Float,
        ringMinPx: Float,
        ringMaxPx: Float,
        tailRatio: Float,
    ): Brush {
        val existing = cachedBrush
        if (existing != null && matchesCache(origin, currentRadius, ringMinPx, tailRatio)) {
            return existing
        }
        val ringWidth = (currentRadius * 0.34f).coerceIn(ringMinPx, ringMaxPx)
        val ringInnerStop = ((currentRadius - ringWidth) / currentRadius).coerceIn(0f, 0.92f)
        val ringPeakStop = ((currentRadius - ringWidth * 0.26f) / currentRadius).coerceIn(ringInnerStop, 0.96f)
        val ringShoulderStop = ((currentRadius - ringWidth * 0.08f) / currentRadius).coerceIn(ringPeakStop, 0.99f)
        val crestBoost = WAVE_CREST_BOOST_ALPHA * (1f - tailRatio * 0.65f)
        val crestAlpha = WAVE_BODY_ALPHA + crestBoost
        val shoulderAlpha = crestAlpha * 0.48f

        val brush = Brush.radialGradient(
            0f to color.copy(alpha = WAVE_BODY_ALPHA),
            ringInnerStop to color.copy(alpha = WAVE_BODY_ALPHA),
            ringPeakStop to color.copy(alpha = crestAlpha),
            ringShoulderStop to color.copy(alpha = shoulderAlpha),
            1f to Color.Transparent,
            center = origin,
            radius = currentRadius,
        )
        cachedOrigin = origin
        cachedRadius = currentRadius
        cachedRingMinPx = ringMinPx
        cachedTailRatio = tailRatio
        cachedBrush = brush
        return brush
    }
}

private fun resolveOrigin(raw: Offset, size: Size): Offset {
    if (raw.isUnspecified) return Offset(size.width * 0.5f, size.height * 0.5f)
    return Offset(
        x = raw.x.coerceIn(0f, size.width),
        y = raw.y.coerceIn(0f, size.height),
    )
}

private fun maxCornerDistance(origin: Offset, size: Size): Float {
    val dx = max(origin.x, size.width - origin.x)
    val dy = max(origin.y, size.height - origin.y)
    return hypot(dx, dy)
}

// endregion

// region 2. 轻量按压态层指示器（PressStateIndication）

/**
 * 无扩散尾韵的轻量按压态层指示器，专用于形态切换或高速位移载体（悬浮药丸、可展开搜索栏、动态圆角胶囊等）。
 * 按下时在 `DrawModifierNode` 内零重组亮起柔和态层，抬手或取消时即刻收光，避免传统 Ripple 残影随载体横飞或被尺寸变化硬切。
 */
@Composable
fun rememberPressStateIndication(
    color: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = RectangleShape,
    overlaySizeProvider: (DrawScope.() -> Size)? = null,
): IndicationNodeFactory {
    val latestColor by rememberUpdatedState(color)
    val latestShape by rememberUpdatedState(shape)
    val latestOverlaySizeProvider by rememberUpdatedState(overlaySizeProvider)
    return remember {
        PressStateIndication(
            colorProducer = ColorProducer { latestColor },
            shapeProvider = { latestShape },
            overlaySizeProvider = { latestOverlaySizeProvider },
        )
    }
}

@Stable
private class PressStateIndication(
    private val colorProducer: ColorProducer,
    private val shapeProvider: () -> Shape,
    private val overlaySizeProvider: () -> (DrawScope.() -> Size)?,
) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode =
        PressStateNode(
            interactionSource = interactionSource,
            colorProducer = colorProducer,
            shapeProvider = shapeProvider,
            overlaySizeProvider = overlaySizeProvider,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PressStateIndication) return false
        return colorProducer == other.colorProducer &&
            shapeProvider == other.shapeProvider &&
            overlaySizeProvider == other.overlaySizeProvider
    }

    override fun hashCode(): Int {
        var result = colorProducer.hashCode()
        result = 31 * result + shapeProvider.hashCode()
        result = 31 * result + overlaySizeProvider.hashCode()
        return result
    }
}

private class PressStateNode(
    private val interactionSource: InteractionSource,
    private val colorProducer: ColorProducer,
    private val shapeProvider: () -> Shape,
    private val overlaySizeProvider: () -> (DrawScope.() -> Size)?,
) : Modifier.Node(), DrawModifierNode {

    private val layerAlpha = Animatable(0f)
    private val outlineCache = LuminousRippleOutlineCache()
    private var alphaJob: Job? = null
    private var pressCount = 0
    private var hoverCount = 0
    private var focusCount = 0
    private var resetOnAttach = false

    override fun onAttach() {
        coroutineScope.launch {
            if (resetOnAttach) {
                layerAlpha.snapTo(0f)
                resetOnAttach = false
                invalidateDraw()
            }
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressCount++
                        animateStateLayer(TransitionReason.Press)
                    }
                    is PressInteraction.Release -> {
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                        animateStateLayer(TransitionReason.Release)
                    }
                    is PressInteraction.Cancel -> {
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                        animateStateLayer(TransitionReason.Cancel)
                    }
                    is HoverInteraction.Enter -> {
                        hoverCount++
                        animateStateLayer(TransitionReason.Ambient)
                    }
                    is HoverInteraction.Exit -> {
                        hoverCount = (hoverCount - 1).coerceAtLeast(0)
                        animateStateLayer(TransitionReason.Ambient)
                    }
                    is FocusInteraction.Focus -> {
                        focusCount++
                        animateStateLayer(TransitionReason.Ambient)
                    }
                    is FocusInteraction.Unfocus -> {
                        focusCount = (focusCount - 1).coerceAtLeast(0)
                        animateStateLayer(TransitionReason.Ambient)
                    }
                }
            }
        }
    }

    override fun onDetach() {
        alphaJob?.cancel()
        alphaJob = null
        pressCount = 0
        hoverCount = 0
        focusCount = 0
        resetOnAttach = true
        outlineCache.reset()
    }

    private fun animateStateLayer(reason: TransitionReason) {
        val target = when {
            pressCount > 0 -> PRESSED_ALPHA
            hoverCount > 0 || focusCount > 0 -> HOVER_FOCUS_ALPHA
            else -> 0f
        }

        val (durationMs, easing) = when {
            pressCount > 0 && reason == TransitionReason.Press -> PRESS_FADE_IN_MS to LinearEasing
            reason == TransitionReason.Cancel -> PRESS_CANCEL_FADE_OUT_MS to MotionTokens.M3AccelerateEasing
            reason == TransitionReason.Release -> PRESS_FADE_OUT_MS to MotionTokens.M3AccelerateEasing
            else -> PRESS_STATE_TRANSITION_MS to LinearEasing
        }

        alphaJob?.cancel()
        alphaJob = coroutineScope.launch {
            layerAlpha.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = durationMs, easing = easing),
            )
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val rawAlpha = layerAlpha.value
        val alpha = if (resetOnAttach) 0f else rawAlpha
        if (alpha <= ALPHA_EPSILON) return

        val targetSize = overlaySizeProvider()?.invoke(this) ?: size
        if (targetSize.width <= 0f || targetSize.height <= 0f) return

        val baseColor = colorProducer()
        val resolvedAlpha = (baseColor.alpha * alpha).coerceIn(0f, 1f)
        if (resolvedAlpha <= ALPHA_EPSILON) return
        val resolvedColor = baseColor.copy(alpha = resolvedAlpha)

        val topLeft = Offset(
            x = (size.width - targetSize.width) / 2f,
            y = (size.height - targetSize.height) / 2f,
        )
        when (val shape = shapeProvider()) {
            RectangleShape -> drawRect(
                color = resolvedColor,
                topLeft = topLeft,
                size = targetSize,
            )
            CircleShape -> {
                val radius = min(targetSize.width, targetSize.height) / 2f
                drawRoundRect(
                    color = resolvedColor,
                    topLeft = topLeft,
                    size = targetSize,
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            else -> translate(left = topLeft.x, top = topLeft.y) {
                drawOutline(
                    outline = outlineCache.resolve(shape, targetSize, layoutDirection, this),
                    color = resolvedColor,
                )
            }
        }
    }

    private enum class TransitionReason {
        Press,
        Release,
        Cancel,
        Ambient,
    }
}

// endregion
