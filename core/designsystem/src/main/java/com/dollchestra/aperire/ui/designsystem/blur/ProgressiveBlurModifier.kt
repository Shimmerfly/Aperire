// Ported from compose-miuix-ui/miuix (miuix-blur), Apache-2.0 License.
package com.dollchestra.aperire.ui.designsystem.blur

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.floor

private const val DEFAULT_PROGRESSIVE_BLUR_RADIUS_DP = 10f
private const val DEFAULT_PROGRESSIVE_CURVE = 2.2f
private const val DEFAULT_FALLBACK_BLUR_RADIUS_DP = 25f
private const val DEFAULT_FALLBACK_BLEND_ALPHA = 0.8f
private const val DEFAULT_PROGRESSIVE_TINT_ALPHA = 0.3f

fun Modifier.aperireTopBarBlur(
    backdrop: LayerBackdrop?,
    surfaceColor: Color,
    enabled: Boolean = true,
    progressive: Boolean = true,
    blurRadiusDp: Float = DEFAULT_PROGRESSIVE_BLUR_RADIUS_DP,
    gradient: ProgressiveBlur = ProgressiveBlur.Top.copy(curve = DEFAULT_PROGRESSIVE_CURVE),
    tintAlpha: Float = DEFAULT_PROGRESSIVE_TINT_ALPHA,
    fallbackBlurRadiusDp: Float = DEFAULT_FALLBACK_BLUR_RADIUS_DP,
    fallbackBlendAlpha: Float = DEFAULT_FALLBACK_BLEND_ALPHA,
    shape: Shape = RectangleShape,
): Modifier {
    if (!enabled || backdrop == null) return this
    return this then ProgressiveTopBarBlurElement(
        backdrop = backdrop,
        surfaceColor = surfaceColor,
        progressive = progressive,
        blurRadiusDp = blurRadiusDp,
        gradient = gradient,
        tintAlpha = tintAlpha,
        fallbackBlurRadiusDp = fallbackBlurRadiusDp,
        fallbackBlendAlpha = fallbackBlendAlpha,
        shape = shape,
    )
}

private data class ProgressiveTopBarBlurElement(
    val backdrop: LayerBackdrop,
    val surfaceColor: Color,
    val progressive: Boolean,
    val blurRadiusDp: Float,
    val gradient: ProgressiveBlur,
    val tintAlpha: Float,
    val fallbackBlurRadiusDp: Float,
    val fallbackBlendAlpha: Float,
    val shape: Shape,
) : ModifierNodeElement<ProgressiveTopBarBlurNode>() {
    override fun create(): ProgressiveTopBarBlurNode = ProgressiveTopBarBlurNode(
        backdrop = backdrop,
        surfaceColor = surfaceColor,
        progressive = progressive,
        blurRadiusDp = blurRadiusDp,
        gradient = gradient,
        tintAlpha = tintAlpha,
        fallbackBlurRadiusDp = fallbackBlurRadiusDp,
        fallbackBlendAlpha = fallbackBlendAlpha,
        shape = shape,
    )

    override fun update(node: ProgressiveTopBarBlurNode) {
        node.updateParams(
            backdrop = backdrop,
            surfaceColor = surfaceColor,
            progressive = progressive,
            blurRadiusDp = blurRadiusDp,
            gradient = gradient,
            tintAlpha = tintAlpha,
            fallbackBlurRadiusDp = fallbackBlurRadiusDp,
            fallbackBlendAlpha = fallbackBlendAlpha,
            shape = shape,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "aperireTopBarBlur"
        properties["progressive"] = progressive
        properties["blurRadiusDp"] = blurRadiusDp
    }
}

private class ProgressiveTopBarBlurNode(
    private var backdrop: LayerBackdrop,
    private var surfaceColor: Color,
    private var progressive: Boolean,
    private var blurRadiusDp: Float,
    private var gradient: ProgressiveBlur,
    private var tintAlpha: Float,
    private var fallbackBlurRadiusDp: Float,
    private var fallbackBlendAlpha: Float,
    private var shape: Shape,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var primaryLayer: GraphicsLayer? = null
    private var midSharpLayer: GraphicsLayer? = null
    private var sharpLayer: GraphicsLayer? = null
    private val shaderCache = BlurShaderCache()
    private val edgePadding = FloatArray(4)

    fun updateParams(
        backdrop: LayerBackdrop,
        surfaceColor: Color,
        progressive: Boolean,
        blurRadiusDp: Float,
        gradient: ProgressiveBlur,
        tintAlpha: Float,
        fallbackBlurRadiusDp: Float,
        fallbackBlendAlpha: Float,
        shape: Shape,
    ) {
        this.backdrop = backdrop
        this.surfaceColor = surfaceColor
        this.progressive = progressive
        this.blurRadiusDp = blurRadiusDp
        this.gradient = gradient
        this.tintAlpha = tintAlpha
        this.fallbackBlurRadiusDp = fallbackBlurRadiusDp
        this.fallbackBlendAlpha = fallbackBlendAlpha
        this.shape = shape
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            this.coordinates = coordinates
        }
    }

    override fun onDetach() {
        releaseLayers()
        shaderCache.clear()
        coordinates = null
    }

    override fun ContentDrawScope.draw() {
        val currentCoordinates = coordinates?.takeIf { it.isAttached }
        val layerCoordinates = backdrop.attachedCoordinates
        if (currentCoordinates == null || layerCoordinates == null) {
            drawContent()
            return
        }
        if (backdrop.isRecording() || size.isEmpty()) {
            drawContent()
            return
        }
        val offset = try {
            layerCoordinates.localPositionOf(currentCoordinates)
        } catch (_: Exception) {
            currentCoordinates.positionInWindow() - layerCoordinates.positionInWindow()
        }
        try {
            when {
                progressive && isRuntimeShaderSupported() -> drawProgressiveBlur(offset)
                isRenderEffectSupported() -> drawUniformFallbackBlur(offset)
            }
        } catch (_: Throwable) {
            // Software / preview / Robolectric environments may not support native RenderEffect/RuntimeShader.
        }
        drawContent()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun ContentDrawScope.drawProgressiveBlur(offset: Offset) {
        val compW = size.width
        val compH = size.height
        val radiusPx = (blurRadiusDp * density).coerceAtLeast(0f)
        val sigma = radiusPx * BLUR_RADIUS_TO_SIGMA
        val exp = progressiveDownscaleExp(sigma)
        val downScale = (1 shl exp).toFloat()
        val adjVar = adjustedVarianceForExp(sigma * sigma, exp)
        computeProgressiveEdgePadding(
            compW = compW,
            compH = compH,
            reach = radiusPx,
            gradient = gradient,
            outPadding = edgePadding,
        )
        val padL = edgePadding[0]
        val padT = edgePadding[1]
        val padR = edgePadding[2]
        val padB = edgePadding[3]
        val paddedW = compW + padL + padR
        val paddedH = compH + padT + padB
        val texSize = backdropTextureSize(paddedW, paddedH, downScale)
        val tint = surfaceColor.copy(alpha = tintAlpha)

        val primary = obtainLayer(primaryLayer) { primaryLayer = it }
        primary.renderEffect = createProgressiveBlurEffect(
            radiusPx = radiusPx,
            downScale = downScale,
            adjustedVariance = adjVar,
            padLeft = padL,
            padTop = padT,
            padRight = padR,
            padBottom = padB,
            compW = compW,
            compH = compH,
            gradient = gradient,
            cache = shaderCache,
            tintColor = tint,
        )
        recordDownscaledBackdrop(
            layer = primary,
            texSize = texSize,
            offset = offset,
            originX = -padL,
            originY = -padT,
            downScale = downScale,
        )

        val drawClipped: DrawScope.() -> Unit = {
            withTransform({
                translate(-padL, -padT)
                if (downScale > 1f) scale(downScale, downScale, Offset.Zero)
            }) {
                drawLayer(primary)
            }
            if (exp >= 2) {
                drawSharpOverlayBand(
                    offset = offset,
                    compW = compW,
                    compH = compH,
                    maxRadius = progressiveMidSharpLoopRadius(radiusPx, exp),
                    downScale = 2f,
                    threshold = progressiveMidSharpThreshold(exp),
                    midDecay = true,
                    tint = tint,
                    layerGetter = { obtainLayer(midSharpLayer) { midSharpLayer = it } },
                )
            }
            if (exp >= 1) {
                drawSharpOverlayBand(
                    offset = offset,
                    compW = compW,
                    compH = compH,
                    maxRadius = progressiveSharpLoopRadius(radiusPx, exp),
                    downScale = 1f,
                    threshold = progressiveSharpThreshold(exp),
                    midDecay = false,
                    tint = tint,
                    layerGetter = { obtainLayer(sharpLayer) { sharpLayer = it } },
                )
            }
        }
        drawInClippedShape(drawClipped)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun DrawScope.drawSharpOverlayBand(
        offset: Offset,
        compW: Float,
        compH: Float,
        maxRadius: Float,
        downScale: Float,
        threshold: Float,
        midDecay: Boolean,
        tint: Color,
        layerGetter: () -> GraphicsLayer,
    ) {
        if (maxRadius < 0.5f) return
        val margin = (maxRadius * downScale + 2f * downScale)
        val bounds: Rect = progressiveSharpBandBounds(
            threshold = threshold,
            compW = compW,
            compH = compH,
            gradient = gradient,
            margin = margin,
        ) ?: return
        val originX = floor(bounds.left)
        val originY = floor(bounds.top)
        val bandW = ceil(bounds.right - originX).coerceAtLeast(1f)
        val bandH = ceil(bounds.bottom - originY).coerceAtLeast(1f)
        val texSize = backdropTextureSize(bandW, bandH, downScale)
        val effect = createProgressiveSharpOverlayEffect(
            maxRadius = maxRadius,
            downScale = downScale,
            threshold = threshold,
            midDecay = midDecay,
            compW = compW,
            compH = compH,
            originX = originX,
            originY = originY,
            bandW = texSize.width.toFloat(),
            bandH = texSize.height.toFloat(),
            gradient = gradient,
            density = density,
            cache = shaderCache,
            tintColor = tint,
        ) ?: return
        val layer = layerGetter()
        layer.renderEffect = effect
        recordDownscaledBackdrop(
            layer = layer,
            texSize = texSize,
            offset = offset,
            originX = originX,
            originY = originY,
            downScale = downScale,
        )
        withTransform({
            translate(originX, originY)
            if (downScale > 1f) scale(downScale, downScale, Offset.Zero)
        }) {
            drawLayer(layer)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun ContentDrawScope.drawUniformFallbackBlur(offset: Offset) {
        val radiusPx = (fallbackBlurRadiusDp * density).coerceAtLeast(1f)
        val texSize = IntSize(ceil(size.width).toInt().coerceAtLeast(1), ceil(size.height).toInt().coerceAtLeast(1))
        val layer = obtainLayer(primaryLayer) { primaryLayer = it }
        layer.renderEffect = AndroidRenderEffect.createBlurEffect(
            radiusPx,
            radiusPx,
            Shader.TileMode.CLAMP,
        ).asComposeRenderEffect()
        recordDownscaledBackdrop(
            layer = layer,
            texSize = texSize,
            offset = offset,
            originX = 0f,
            originY = 0f,
            downScale = 1f,
        )
        drawInClippedShape {
            drawLayer(layer)
            drawRect(surfaceColor.copy(alpha = fallbackBlendAlpha))
        }
    }

    private fun DrawScope.recordDownscaledBackdrop(
        layer: GraphicsLayer,
        texSize: IntSize,
        offset: Offset,
        originX: Float,
        originY: Float,
        downScale: Float,
    ) {
        val inv = 1f / downScale
        layer.record(requireDensity(), layoutDirection, texSize) {
            withTransform({
                translate(-(offset.x + originX) * inv, -(offset.y + originY) * inv)
                if (downScale > 1f) scale(inv, inv, Offset.Zero)
            }) {
                drawLayer(backdrop.graphicsLayer)
            }
        }
    }

    private fun DrawScope.drawInClippedShape(block: DrawScope.() -> Unit) {
        if (shape === RectangleShape) {
            clipRect { block() }
            return
        }
        val outline = shape.createOutline(size, layoutDirection, this)
        when (outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> clipRect { block() }
            is androidx.compose.ui.graphics.Outline.Rounded -> {
                val path = androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }
                clipPath(path) { block() }
            }
            is androidx.compose.ui.graphics.Outline.Generic -> clipPath(outline.path) { block() }
        }
    }

    private fun obtainLayer(existing: GraphicsLayer?, store: (GraphicsLayer) -> Unit): GraphicsLayer {
        if (existing != null) return existing
        return requireGraphicsContext().createGraphicsLayer().also(store)
    }

    private fun releaseLayers() {
        val ctx = runCatching { requireGraphicsContext() }.getOrNull()
        primaryLayer?.let { ctx?.releaseGraphicsLayer(it) }
        midSharpLayer?.let { ctx?.releaseGraphicsLayer(it) }
        sharpLayer?.let { ctx?.releaseGraphicsLayer(it) }
        primaryLayer = null
        midSharpLayer = null
        sharpLayer = null
    }
}
