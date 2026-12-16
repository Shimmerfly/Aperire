package com.dollchestra.aperire.ui.library.roam

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.rememberThrottledAmbientClock
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private const val TWO_PI = (PI * 2.0).toFloat()
private const val DOT_GRID_SPACING_DP = 36f
private const val DOT_RADIUS_DP = 1.05f
private const val DOT_PARALLAX_FACTOR = 0.28f
private const val WATERMARK_PARALLAX_FACTOR = 0.14f
private const val WATERMARK_WRAP_DP = 320f
private const val BREATHE_PERIOD_SECONDS = 18f

@Immutable
private data class RoamBackdropPalette(
    val canvasColor: Color,
    val warmWash: Color,
    val coolWash: Color,
    val deskDot: Color,
    val flowerWatermark: Color,
)

/**
 * 漫游书墙的底层书斋氛围舞台（与历史页植物志同源但更克制，避免与彩色封面抢戏）：
 * - 缓慢呼吸的书窗暖/冷柔光晕；
 * - 随二维相机以 0.28x 视差移动的极淡纸面定位微点阵；
 * - 极低对比度的品牌花影水印（0.14x 慢速视差）。
 */
@Composable
internal fun BookshelfRoamBackdrop(
    cameraWorldOffsetProvider: () -> Offset,
    worldUnitPx: Float,
    isAmbientActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = rememberRoamBackdropPalette()
    val ambientSecondsState = rememberThrottledAmbientClock(enabled = isAmbientActive)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvasColor),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    if (size.width <= 1f || size.height <= 1f) {
                        return@drawWithCache onDrawBehind {}
                    }
                    val dotSpacingPx = DOT_GRID_SPACING_DP * density
                    val dotRadiusPx = DOT_RADIUS_DP * density
                    val warmCenterBase = Offset(size.width * 0.84f, size.height * 0.14f)
                    val coolCenterBase = Offset(size.width * 0.16f, size.height * 0.86f)
                    val washRadius = size.maxDimension * 0.72f

                    onDrawBehind {
                        val sec = ambientSecondsState.value
                        val phase = (sec / BREATHE_PERIOD_SECONDS) * TWO_PI
                        val breatheWarm = 0.86f + 0.14f * sin(phase)
                        val breatheCool = 0.86f + 0.14f * cos(phase * 0.85f)

                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.warmWash.copy(alpha = palette.warmWash.alpha * breatheWarm),
                                    Color.Transparent,
                                ),
                                center = warmCenterBase,
                                radius = washRadius,
                            ),
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.coolWash.copy(alpha = palette.coolWash.alpha * breatheCool),
                                    Color.Transparent,
                                ),
                                center = coolCenterBase,
                                radius = washRadius,
                            ),
                        )

                        val cam = cameraWorldOffsetProvider()
                        drawDeskDotMatrix(
                            offsetXPx = -cam.x * worldUnitPx * DOT_PARALLAX_FACTOR,
                            offsetYPx = -cam.y * worldUnitPx * DOT_PARALLAX_FACTOR,
                            spacingPx = dotSpacingPx,
                            radiusPx = dotRadiusPx,
                            color = palette.deskDot,
                        )
                    }
                },
        )

        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
            contentDescription = null,
            colorFilter = ColorFilter.tint(palette.flowerWatermark),
            modifier = Modifier
                .align(Alignment.Center)
                .size(260.dp)
                .graphicsLayer {
                    val cam = cameraWorldOffsetProvider()
                    val sec = ambientSecondsState.value
                    val wrapPx = WATERMARK_WRAP_DP.dp.toPx()
                    val rawX = -cam.x * worldUnitPx * WATERMARK_PARALLAX_FACTOR
                    val rawY = -cam.y * worldUnitPx * WATERMARK_PARALLAX_FACTOR
                    translationX = wrapCentered(rawX, wrapPx)
                    translationY = wrapCentered(rawY, wrapPx)
                    rotationZ = sin(sec * 0.12f) * 6f - 12f
                },
        )
    }
}

private fun DrawScope.drawDeskDotMatrix(
    offsetXPx: Float,
    offsetYPx: Float,
    spacingPx: Float,
    radiusPx: Float,
    color: Color,
) {
    if (spacingPx <= 1f || color.alpha <= 0.001f) return
    val startX = positiveModFloat(offsetXPx, spacingPx)
    val startY = positiveModFloat(offsetYPx, spacingPx)
    var y = startY
    while (y <= size.height) {
        var x = startX
        while (x <= size.width) {
            drawCircle(
                color = color,
                radius = radiusPx,
                center = Offset(x, y),
            )
            x += spacingPx
        }
        y += spacingPx
    }
}

private fun positiveModFloat(value: Float, modulus: Float): Float {
    val rem = value % modulus
    return if (rem < 0f) rem + modulus else rem
}

private fun wrapCentered(value: Float, span: Float): Float {
    if (span <= 1f) return 0f
    val shifted = value + span * 0.5f
    val wrapped = shifted - floor(shifted / span) * span
    return wrapped - span * 0.5f
}

@Composable
@ReadOnlyComposable
private fun rememberRoamBackdropPalette(): RoamBackdropPalette {
    val scheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val dark = scheme.isDark
    return RoamBackdropPalette(
        canvasColor = scheme.canvasContainer,
        warmWash = accents.amber.container.copy(alpha = if (dark) 0.09f else 0.24f),
        coolWash = accents.teal.container.copy(alpha = if (dark) 0.08f else 0.20f),
        deskDot = scheme.onSurfaceVariant.copy(alpha = if (dark) 0.08f else 0.11f),
        flowerWatermark = scheme.primaryContainer.copy(alpha = if (dark) 0.08f else 0.22f),
    )
}
