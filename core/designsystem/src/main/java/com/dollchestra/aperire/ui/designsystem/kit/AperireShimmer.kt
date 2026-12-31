package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.util.lerp

private const val SHIMMER_DURATION_MS = 1200
private const val SHIMMER_COS = 0.88f
private const val SHIMMER_SIN = 0.47f
private const val SHIMMER_BAND_RATIO = 0.48f
private const val SHIMMER_DARK_SHEEN_ALPHA = 0.12f
private const val SHIMMER_LIGHT_SHEEN_ALPHA = 0.36f
private const val DARK_BASE_LUMINANCE_THRESHOLD = 0.18f

@Composable
fun rememberAperireShimmerPhase(): () -> Float {
    val transition = rememberInfiniteTransition(label = "aperire_shimmer")
    val phaseState = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "aperire_shimmer_phase",
    )
    return remember(phaseState) { { phaseState.value } }
}

@Composable
fun Modifier.aperireSkeletonShimmer(
    phaseProvider: () -> Float,
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    sheenColor: Color? = null,
): Modifier {
    val resolvedSheenColor = sheenColor
        ?: if (baseColor.luminance() < DARK_BASE_LUMINANCE_THRESHOLD) Color.White else Color.Black
    val sheenAlpha = if (baseColor.luminance() < DARK_BASE_LUMINANCE_THRESHOLD) {
        SHIMMER_DARK_SHEEN_ALPHA
    } else {
        SHIMMER_LIGHT_SHEEN_ALPHA
    }
    return drawWithCache {
        val totalSpan = size.width * SHIMMER_COS + size.height * SHIMMER_SIN
        val band = (totalSpan * SHIMMER_BAND_RATIO).coerceAtLeast(1f)
        val brush = Brush.linearGradient(
            colors = listOf(Color.Transparent, resolvedSheenColor.copy(alpha = sheenAlpha), Color.Transparent),
            start = Offset.Zero,
            end = Offset(SHIMMER_COS * band, SHIMMER_SIN * band),
        )
        onDrawBehind {
            drawRect(color = baseColor)
            val bandStart = lerp(-band, totalSpan, phaseProvider())
            withTransform(
                transformBlock = { translate(left = SHIMMER_COS * bandStart, top = SHIMMER_SIN * bandStart) },
                drawBlock = { drawRect(brush = brush) },
            )
        }
    }
}

@Composable
fun AperireSkeletonBox(
    shape: Shape,
    modifier: Modifier = Modifier,
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    sheenColor: Color? = null,
    phaseProvider: () -> Float = rememberAperireShimmerPhase(),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .aperireSkeletonShimmer(
                phaseProvider = phaseProvider,
                baseColor = baseColor,
                sheenColor = sheenColor,
            ),
    )
}
