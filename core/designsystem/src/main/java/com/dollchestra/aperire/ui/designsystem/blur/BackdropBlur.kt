// Ported from compose-miuix-ui/miuix (miuix-blur), Apache-2.0 License.
package com.dollchestra.aperire.ui.designsystem.blur

import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalInspectionMode
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer

@SuppressLint("ObsoleteSdkInt")
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
fun isRenderEffectSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@SuppressLint("ObsoleteSdkInt")
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
fun isRuntimeShaderSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * Two-point gradient for progressive blur: full strength at [startFraction], zero at [endFraction]
 * along [angle] degrees clockwise from +X (`90` = top to bottom).
 */
@Immutable
data class ProgressiveBlur(
    val angle: Float = 90f,
    val startFraction: Float = 0f,
    val endFraction: Float = 1f,
    val curve: Float = 1f,
) {
    companion object {
        val Top: ProgressiveBlur = ProgressiveBlur(angle = 90f, startFraction = 0f, endFraction = 1f)
        val Bottom: ProgressiveBlur = ProgressiveBlur(angle = 270f, startFraction = 0f, endFraction = 1f)
    }
}

private val ACTIVE_RECORDINGS = ThreadLocal.withInitial { ArrayList<GraphicsLayer>() }

internal fun activeBackdropRecordings(): ArrayList<GraphicsLayer> = checkNotNull(ACTIVE_RECORDINGS.get())

@Stable
class LayerBackdrop internal constructor(
    val graphicsLayer: GraphicsLayer,
    internal val backgroundColor: () -> Color = { Color.Unspecified },
) {
    internal var layerCoordinates: LayoutCoordinates? by mutableStateOf(null)

    internal val attachedCoordinates: LayoutCoordinates?
        get() = layerCoordinates?.takeIf { it.isAttached }

    internal fun isRecording(): Boolean {
        val recordings = activeBackdropRecordings()
        for (index in recordings.lastIndex downTo 0) {
            if (recordings[index] === graphicsLayer) return true
        }
        return false
    }
}

@Composable
fun rememberLayerBackdrop(
    graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
    backgroundColor: Color = Color.Unspecified,
): LayerBackdrop {
    val currentBackgroundColor by rememberUpdatedState(backgroundColor)
    return remember(graphicsLayer) {
        LayerBackdrop(
            graphicsLayer = graphicsLayer,
            backgroundColor = { currentBackgroundColor },
        )
    }
}

@Composable
fun rememberAperireBlurBackdrop(
    enabled: Boolean = true,
    backgroundColor: Color = MaterialTheme.colorScheme.canvasContainer,
): LayerBackdrop? {
    if (!enabled || LocalInspectionMode.current || !isRenderEffectSupported()) return null
    return rememberLayerBackdrop(backgroundColor = backgroundColor)
}

fun Modifier.layerBackdrop(backdrop: LayerBackdrop): Modifier = this then LayerBackdropElement(backdrop)

fun Modifier.aperireBackdropLayer(backdrop: LayerBackdrop?): Modifier =
    if (backdrop != null) layerBackdrop(backdrop) else this

private data class LayerBackdropElement(
    val backdrop: LayerBackdrop,
) : ModifierNodeElement<LayerBackdropNode>() {
    override fun create(): LayerBackdropNode = LayerBackdropNode(backdrop)

    override fun update(node: LayerBackdropNode) {
        node.updateBackdrop(backdrop)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }
}

private class LayerBackdropNode(
    private var backdrop: LayerBackdrop,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null

    fun updateBackdrop(next: LayerBackdrop) {
        if (backdrop === next) return
        backdrop.layerCoordinates = null
        backdrop = next
        backdrop.layerCoordinates = coordinates
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        val layer = backdrop.graphicsLayer
        val recordings = activeBackdropRecordings()
        recordings.add(layer)
        try {
            val density = drawContext.density
            layer.record {
                drawContext.density = density
                val bg = backdrop.backgroundColor()
                if (bg.isSpecified) {
                    drawRect(bg)
                }
                this@draw.drawContent()
            }
        } finally {
            recordings.removeAt(recordings.lastIndex)
        }
        drawLayer(layer)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            this.coordinates = coordinates
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
        coordinates = null
    }
}
