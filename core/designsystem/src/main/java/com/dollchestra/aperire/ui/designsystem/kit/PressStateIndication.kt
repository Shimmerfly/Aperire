package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val PRESS_FADE_IN_MS = 55
private const val PRESS_FADE_OUT_MS = 75
private const val CANCEL_FADE_OUT_MS = 60
private const val STATE_TRANSITION_MS = 100
private const val ALPHA_EPSILON = 0.001f
private const val PRESSED_ALPHA = 0.08f
private const val HOVER_FOCUS_ALPHA = 0.06f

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
            reason == TransitionReason.Cancel -> CANCEL_FADE_OUT_MS to MotionTokens.M3AccelerateEasing
            reason == TransitionReason.Release -> PRESS_FADE_OUT_MS to MotionTokens.M3AccelerateEasing
            else -> STATE_TRANSITION_MS to LinearEasing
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
