package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/**
 * 统一 2D 双层软阴影阶梯（主方向柔影 + 紧贴接触环境影）与对应零裁切安全留白。
 * 供 [aperireDropShadow] 替代 HWUI 3D `shadowElevation`，避免 `animateItem`、`AnimatedVisibility`、`AnimatedContent`
 * 及 `Popup` 离屏合成期间发生阴影裁切、跳变或透底发灰。
 */
enum class AperireShadowLevel(
    val bleedHorizontal: Dp,
    val bleedTop: Dp,
    val bleedBottom: Dp,
    val keyRadius: Dp,
    val keyOffsetY: Dp,
    val ambientRadius: Dp,
    val ambientOffsetY: Dp,
    val lightKeyAlpha: Float,
    val lightAmbientAlpha: Float,
    val darkKeyAlpha: Float,
    val darkAmbientAlpha: Float,
) {
    Subtle(
        bleedHorizontal = 4.dp,
        bleedTop = 2.5.dp,
        bleedBottom = 4.5.dp,
        keyRadius = 2.5.dp,
        keyOffsetY = 1.dp,
        ambientRadius = 1.dp,
        ambientOffsetY = 0.5.dp,
        lightKeyAlpha = 0.10f,
        lightAmbientAlpha = 0.06f,
        darkKeyAlpha = 0.26f,
        darkAmbientAlpha = 0.18f,
    ),
    Card(
        bleedHorizontal = 8.dp,
        bleedTop = 3.5.dp,
        bleedBottom = 6.5.dp,
        keyRadius = 4.dp,
        keyOffsetY = 1.5.dp,
        ambientRadius = 1.5.dp,
        ambientOffsetY = 0.5.dp,
        lightKeyAlpha = 0.10f,
        lightAmbientAlpha = 0.05f,
        darkKeyAlpha = 0.36f,
        darkAmbientAlpha = 0.24f,
    ),
    Panel(
        bleedHorizontal = 10.dp,
        bleedTop = 6.dp,
        bleedBottom = 12.dp,
        keyRadius = 7.dp,
        keyOffsetY = 2.5.dp,
        ambientRadius = 2.5.dp,
        ambientOffsetY = 1.dp,
        lightKeyAlpha = 0.12f,
        lightAmbientAlpha = 0.06f,
        darkKeyAlpha = 0.40f,
        darkAmbientAlpha = 0.26f,
    ),
    Floating(
        bleedHorizontal = 14.dp,
        bleedTop = 8.dp,
        bleedBottom = 16.dp,
        keyRadius = 10.dp,
        keyOffsetY = 3.5.dp,
        ambientRadius = 3.dp,
        ambientOffsetY = 1.dp,
        lightKeyAlpha = 0.14f,
        lightAmbientAlpha = 0.07f,
        darkKeyAlpha = 0.46f,
        darkAmbientAlpha = 0.28f,
    );

    val bleedInsets: PaddingValues = PaddingValues(
        start = bleedHorizontal,
        top = bleedTop,
        end = bleedHorizontal,
        bottom = bleedBottom,
    )

    internal val lightKeyShadow = Shadow(
        radius = keyRadius,
        color = Color.Black.copy(alpha = lightKeyAlpha),
        offset = DpOffset(0.dp, keyOffsetY),
    )
    internal val lightAmbientShadow = Shadow(
        radius = ambientRadius,
        color = Color.Black.copy(alpha = lightAmbientAlpha),
        offset = DpOffset(0.dp, ambientOffsetY),
    )
    internal val darkKeyShadow = Shadow(
        radius = keyRadius,
        color = Color.Black.copy(alpha = darkKeyAlpha),
        offset = DpOffset(0.dp, keyOffsetY),
    )
    internal val darkAmbientShadow = Shadow(
        radius = ambientRadius,
        color = Color.Black.copy(alpha = darkAmbientAlpha),
        offset = DpOffset(0.dp, ambientOffsetY),
    )
}

private const val SHADOW_ALPHA_EPSILON = 0.001f

/**
 * 施加设计系统 2D 双层软阴影。必须置于 `.clip(shape)` 与背景绘制之前。
 */
fun Modifier.aperireDropShadow(
    shape: Shape,
    level: AperireShadowLevel,
    isDark: Boolean,
    alpha: Float = 1f,
): Modifier {
    val clamped = alpha.coerceIn(0f, 1f)
    if (clamped <= SHADOW_ALPHA_EPSILON) return this

    val keyShadow = if (clamped >= 1f - SHADOW_ALPHA_EPSILON) {
        if (isDark) level.darkKeyShadow else level.lightKeyShadow
    } else {
        Shadow(
            radius = level.keyRadius,
            color = Color.Black.copy(alpha = (if (isDark) level.darkKeyAlpha else level.lightKeyAlpha) * clamped),
            offset = DpOffset(0.dp, level.keyOffsetY),
        )
    }
    val ambientShadow = if (clamped >= 1f - SHADOW_ALPHA_EPSILON) {
        if (isDark) level.darkAmbientShadow else level.lightAmbientShadow
    } else {
        Shadow(
            radius = level.ambientRadius,
            color = Color.Black.copy(alpha = (if (isDark) level.darkAmbientAlpha else level.lightAmbientAlpha) * clamped),
            offset = DpOffset(0.dp, level.ambientOffsetY),
        )
    }

    return this
        .dropShadow(shape = shape, shadow = keyShadow)
        .dropShadow(shape = shape, shadow = ambientShadow)
}

@Composable
fun Modifier.aperireDropShadow(
    shape: Shape,
    level: AperireShadowLevel,
    alpha: Float = 1f,
): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    val shadowModifier = remember(shape, level, isDark, alpha) {
        Modifier.aperireDropShadow(shape = shape, level = level, isDark = isDark, alpha = alpha)
    }
    return this.then(shadowModifier)
}

/**
 * 为外含 2D [aperireDropShadow] 的节点提供零布局侵入的阴影安全离屏图层。
 * 对外保持净内容尺寸不变，同时在 `graphicsLayer` 内扩展 [level] 对应的 `bleedInsets`
 * 并自动重映射 `transformOrigin` 至净内容坐标系，避免 `alpha < 1` 离屏合成硬裁切外扩软阴影。
 */
fun Modifier.aperireShadowBleedGraphicsLayer(
    level: AperireShadowLevel,
    block: GraphicsLayerScope.() -> Unit,
): Modifier = this
    .layout { measurable, constraints ->
        val bleedH = level.bleedHorizontal.roundToPx()
        val bleedTop = level.bleedTop.roundToPx()
        val bleedBottom = level.bleedBottom.roundToPx()
        val extraW = bleedH * 2
        val extraH = bleedTop + bleedBottom
        val placeable = measurable.measure(constraints.offset(horizontal = extraW, vertical = extraH))
        val netW = (placeable.width - extraW).coerceAtLeast(0)
        val netH = (placeable.height - extraH).coerceAtLeast(0)
        layout(netW, netH) {
            placeable.place(-bleedH, -bleedTop)
        }
    }
    .graphicsLayer {
        block()
        if (size.width > 0f && size.height > 0f) {
            val bleedHPx = level.bleedHorizontal.roundToPx().toFloat()
            val bleedTopPx = level.bleedTop.roundToPx().toFloat()
            val bleedBottomPx = level.bleedBottom.roundToPx().toFloat()
            val netW = (size.width - bleedHPx * 2f).coerceAtLeast(0f)
            val netH = (size.height - bleedTopPx - bleedBottomPx).coerceAtLeast(0f)
            val origin = transformOrigin
            transformOrigin = TransformOrigin(
                pivotFractionX = (bleedHPx + origin.pivotFractionX * netW) / size.width,
                pivotFractionY = (bleedTopPx + origin.pivotFractionY * netH) / size.height,
            )
        }
    }
    .padding(level.bleedInsets)
