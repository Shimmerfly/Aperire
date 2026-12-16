package com.dollchestra.aperire.ui.designsystem.kit

import android.animation.ValueAnimator
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.LocalPowerSaveMode
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.rememberThrottledAmbientClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// region 1. 入口与分区空卡片

enum class AperireEmptyStateDecoration {
    Sparkles,
    Reading,
    Catalog,
    Stacked,
    Interrupted,
}

enum class AperireEmptyStateTone {
    Neutral,
    Error,
}

private val FullCanvasSize = 124.dp
private val FullBadgeSize = 80.dp
private val FullIconSize = 38.dp
private val CompactCanvasSize = 88.dp
private val CompactBadgeSize = 56.dp
private val CompactIconSize = 26.dp
private val FullMaxTextWidth = 280.dp
private val CompactMaxTextWidth = 260.dp
private val SectionCardMinHeight = 64.dp
private val SectionCardIconContainerSize = 38.dp
private val SectionCardIconSize = 20.dp
private const val CanvasReferenceDimension = 124f
private const val EMPTY_STATE_SINE_HALF_PERIOD_SEC = 7.6
private const val EMPTY_STATE_SPIN_PERIOD_SEC = 28f

@Composable
fun AperireEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
    decoration: AperireEmptyStateDecoration = AperireEmptyStateDecoration.Sparkles,
    tone: AperireEmptyStateTone = AperireEmptyStateTone.Neutral,
    compact: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    val horizontalPadding = if (compact) 24.dp else 32.dp
    val verticalPadding = if (compact) 20.dp else 32.dp
    val heroGap = if (compact) 12.dp else 18.dp
    val descGap = if (compact) 6.dp else 8.dp
    val actionGap = if (compact) 14.dp else 18.dp
    val maxTextWidth = if (compact) CompactMaxTextWidth else FullMaxTextWidth

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
    ) {
        if (icon != null) {
            EmptyStateHero(
                icon = icon,
                decoration = decoration,
                tone = tone,
                compact = compact,
            )
            Spacer(modifier = Modifier.height(heroGap))
        }

        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = maxTextWidth),
        )

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(descGap))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = maxTextWidth),
            )
        }

        if (action != null) {
            Spacer(modifier = Modifier.height(actionGap))
            action()
        }
    }
}

@Composable
fun AperireEmptySectionCard(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
) {
    Surface(
        shape = StandaloneSegmentShape,
        color = defaultSegmentedContainerColor(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SectionCardMinHeight)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (icon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(SectionCardIconContainerSize)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SectionCardIconSize),
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// endregion

// region 2. Hero 动效与绘制宿主

private class BounceJobHolder {
    var job: Job? = null
}

private val HeroSquashDownSpec = tween<Float>(durationMillis = 70, easing = EaseOutQuad)
private val HeroKickSpec = tween<Float>(durationMillis = 50, easing = EaseOutQuad)
private val HeroImpulseDecaySpec = tween<Float>(durationMillis = 700, easing = EaseOutQuad)
private const val MIN_STAGGER_SCALE = 0.02f

@Composable
private fun EmptyStateHero(
    icon: ImageVector,
    decoration: AperireEmptyStateDecoration,
    tone: AperireEmptyStateTone,
    compact: Boolean,
) {
    val isInspection = LocalInspectionMode.current
    val powerSaveMode = LocalPowerSaveMode.current
    val animatorsEnabled = remember(isInspection, powerSaveMode) {
        !isInspection && !powerSaveMode && ValueAnimator.areAnimatorsEnabled()
    }
    val coroutineScope = rememberCoroutineScope()

    val enterProgress = remember { Animatable(if (animatorsEnabled) 0f else 1f) }
    val pressSquash = remember { Animatable(0f) }
    val iconKickAngle = remember { Animatable(0f) }
    val clickImpulse = remember { Animatable(0f) }
    val jobHolder = remember { BounceJobHolder() }

    LaunchedEffect(animatorsEnabled) {
        if (animatorsEnabled) {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = MotionTokens.BouncyInteractiveFloat,
            )
        } else {
            enterProgress.snapTo(1f)
        }
    }

    val triggerBounce = remember(coroutineScope, animatorsEnabled) {
        {
            if (animatorsEnabled) {
                jobHolder.job?.cancel()
                jobHolder.job = coroutineScope.launch {
                    launch {
                        pressSquash.animateTo(1f, HeroSquashDownSpec)
                        pressSquash.animateTo(0f, MotionTokens.BouncyInteractiveFloat)
                    }
                    launch {
                        iconKickAngle.animateTo(12f, HeroKickSpec)
                        iconKickAngle.animateTo(0f, MotionTokens.SnappyToggleFloat)
                    }
                    launch {
                        clickImpulse.snapTo(1f)
                        clickImpulse.animateTo(targetValue = 0f, animationSpec = HeroImpulseDecaySpec)
                    }
                }
            }
        }
    }

    val ambientSecondsState = rememberThrottledAmbientClock()
    val requiresSpin = decoration.requiresSpin()

    val colors = MaterialTheme.colorScheme
    val palette = remember(colors, tone) { resolveDecorPalette(colors, tone) }
    val heroShape = heroShapeFor(decoration)
    val reusableFrame = remember { DecorFrame() }
    val canvasSize = if (compact) CompactCanvasSize else FullCanvasSize
    val badgeSize = if (compact) CompactBadgeSize else FullBadgeSize
    val iconSize = if (compact) CompactIconSize else FullIconSize

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(canvasSize),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    if (size.minDimension <= 0f) {
                        return@drawWithCache onDrawBehind {}
                    }
                    // 按 124dp 基准画布归一化，使 compact 尺寸下所有装饰几何自动等比缩放
                    val u = size.minDimension / CanvasReferenceDimension
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val cache = DecorDrawCache(
                        center = center,
                        u = u,
                        palette = palette,
                        decoration = decoration,
                    )
                    onDrawBehind {
                        val enter = enterProgress.value
                        val ambientSec = ambientSecondsState.value
                        val sinePhase = sin(ambientSec * (PI / EMPTY_STATE_SINE_HALF_PERIOD_SEC)).toFloat()
                        val slowSpinAngle = if (requiresSpin) {
                            (ambientSec * 360f / EMPTY_STATE_SPIN_PERIOD_SEC) % 360f
                        } else {
                            0f
                        }
                        val frame = reusableFrame.update(
                            scale = enter.coerceAtLeast(0f),
                            alpha = ((enter - 0.2f) / 0.8f).coerceIn(0f, 1f),
                            burst = enter,
                            push = 6f * pressSquash.value * u,
                            sine = sinePhase,
                            spin = slowSpinAngle,
                            impulse = clickImpulse.value,
                        )
                        drawEmptyStateDecoration(decoration, palette, frame, cache)
                    }
                },
        )

        Surface(
            shape = heroShape,
            color = palette.heroContainer,
            modifier = Modifier
                .size(badgeSize)
                .graphicsLayer {
                    val enter = enterProgress.value
                    val base = 0.65f + 0.35f * enter
                    val currentScale = base * (1f - 0.08f * pressSquash.value)
                    scaleX = currentScale
                    scaleY = currentScale
                    alpha = enter.coerceIn(0f, 1f)
                }
                .then(
                    if (animatorsEnabled) {
                        Modifier.pointerInput(triggerBounce) {
                            detectTapGestures { triggerBounce() }
                        }
                    } else {
                        Modifier
                    }
                ),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            rotationZ = iconKickAngle.value
                        },
                    tint = palette.heroIconTint,
                )
            }
        }
    }
}

private fun AperireEmptyStateDecoration.requiresSpin(): Boolean =
    this == AperireEmptyStateDecoration.Sparkles ||
        this == AperireEmptyStateDecoration.Reading ||
        this == AperireEmptyStateDecoration.Catalog

private fun resolveDecorPalette(
    colors: ColorScheme,
    tone: AperireEmptyStateTone,
): DecorPalette = when (tone) {
    AperireEmptyStateTone.Neutral -> DecorPalette(
        primary = colors.primary,
        secondary = colors.secondary,
        tertiary = colors.tertiary,
        primaryContainer = colors.primaryContainer,
        tertiaryContainer = colors.tertiaryContainer,
        onPrimaryContainer = colors.onPrimaryContainer,
        surface = colors.surface,
        heroContainer = colors.secondaryContainer,
        heroIconTint = colors.onSecondaryContainer,
    )
    AperireEmptyStateTone.Error -> DecorPalette(
        primary = colors.error,
        secondary = colors.onErrorContainer,
        tertiary = colors.error.copy(alpha = 0.72f),
        primaryContainer = colors.errorContainer,
        tertiaryContainer = colors.errorContainer,
        onPrimaryContainer = colors.onErrorContainer,
        surface = colors.surface,
        heroContainer = colors.errorContainer,
        heroIconTint = colors.onErrorContainer,
    )
}

private fun DrawScope.drawEmptyStateDecoration(
    decoration: AperireEmptyStateDecoration,
    palette: DecorPalette,
    frame: DecorFrame,
    cache: DecorDrawCache,
) {
    when (decoration) {
        AperireEmptyStateDecoration.Sparkles -> drawSparklesDecoration(palette, frame, cache)
        AperireEmptyStateDecoration.Reading -> drawReadingDecoration(palette, frame, cache)
        AperireEmptyStateDecoration.Catalog -> drawCatalogDecoration(palette, frame, cache)
        AperireEmptyStateDecoration.Stacked -> drawStackedDecoration(palette, frame, cache)
        AperireEmptyStateDecoration.Interrupted -> drawInterruptedDecoration(palette, frame, cache)
    }
}

@Immutable
private class DecorPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val primaryContainer: Color,
    val tertiaryContainer: Color,
    val onPrimaryContainer: Color,
    val surface: Color,
    val heroContainer: Color,
    val heroIconTint: Color,
)

private val UnitSparklePath: Path by lazy(LazyThreadSafetyMode.NONE) {
    val k = 0.16f
    Path().apply {
        moveTo(0f, -1f)
        quadraticTo(k, -k, 1f, 0f)
        quadraticTo(k, k, 0f, 1f)
        quadraticTo(-k, k, -1f, 0f)
        quadraticTo(-k, -k, 0f, -1f)
        close()
    }
}
private val UnitSparkleStroke = Stroke(width = 0.18f, join = StrokeJoin.Round)

private class DecorDrawCache(
    val center: Offset,
    val u: Float,
    palette: DecorPalette,
    decoration: AperireEmptyStateDecoration,
) {
    val scratchPath: Path by lazy(LazyThreadSafetyMode.NONE) { Path() }
    val haloRadiusPx: Float = when (decoration) {
        AperireEmptyStateDecoration.Stacked -> 46f * u
        AperireEmptyStateDecoration.Interrupted -> 54f * u
        else -> 60f * u
    }
    val haloBrush: Brush? = if (
        decoration == AperireEmptyStateDecoration.Sparkles ||
        decoration == AperireEmptyStateDecoration.Catalog
    ) {
        null
    } else {
        Brush.radialGradient(
            colors = listOf(
                palette.primaryContainer.copy(alpha = 0.65f),
                palette.primaryContainer.copy(alpha = 0f),
            ),
            center = center,
            radius = haloRadiusPx,
        )
    }
    val lampGlowBrush: Brush? = if (decoration == AperireEmptyStateDecoration.Catalog) {
        Brush.radialGradient(
            colors = listOf(
                palette.tertiaryContainer.copy(alpha = 0.50f),
                palette.primaryContainer.copy(alpha = 0.22f),
                palette.primaryContainer.copy(alpha = 0f),
            ),
            center = center,
            radius = 58f * u,
        )
    } else {
        null
    }
    val stroke09: Stroke by lazy(LazyThreadSafetyMode.NONE) { Stroke(width = 0.9f * u) }
    val stroke10: Stroke by lazy(LazyThreadSafetyMode.NONE) { Stroke(width = 1f * u) }
    val stroke11Round: Stroke by lazy(LazyThreadSafetyMode.NONE) {
        Stroke(width = 1.1f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    }
    val stroke12Round: Stroke by lazy(LazyThreadSafetyMode.NONE) {
        Stroke(width = 1.2f * u, cap = StrokeCap.Round)
    }
    val stroke105: Stroke by lazy(LazyThreadSafetyMode.NONE) { Stroke(width = 1.05f * u) }
    val clockFullScaleDashStroke: Stroke? = if (decoration == AperireEmptyStateDecoration.Reading) {
        Stroke(
            width = 0.9f * u,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * u, 3f * u)),
        )
    } else {
        null
    }
    val interruptedDashStroke: Stroke? = if (decoration == AperireEmptyStateDecoration.Interrupted) {
        Stroke(
            width = 1.05f * u,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5f * u, 4.5f * u)),
        )
    } else {
        null
    }
}

private class DecorFrame(
    var scale: Float = 0f,
    var alpha: Float = 0f,
    var burst: Float = 0f,
    var push: Float = 0f,
    var sine: Float = 0f,
    var spin: Float = 0f,
    var impulse: Float = 0f,
) {
    fun update(
        scale: Float,
        alpha: Float,
        burst: Float,
        push: Float,
        sine: Float,
        spin: Float,
        impulse: Float,
    ): DecorFrame {
        this.scale = scale
        this.alpha = alpha
        this.burst = burst
        this.push = push
        this.sine = sine
        this.spin = spin
        this.impulse = impulse
        return this
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun heroShapeFor(decoration: AperireEmptyStateDecoration): Shape = when (decoration) {
    AperireEmptyStateDecoration.Sparkles -> MaterialShapes.Sunny.toShape()
    AperireEmptyStateDecoration.Reading -> MaterialShapes.Arch.toShape()
    AperireEmptyStateDecoration.Catalog -> CircleShape
    AperireEmptyStateDecoration.Stacked -> CardShape
    AperireEmptyStateDecoration.Interrupted -> MaterialShapes.Cookie9Sided.toShape()
}

// endregion

// region 3. 装饰几何与粒子绘制

private const val DegToRad = (PI / 180.0).toFloat()
private val SupernovaSparkAngles = floatArrayOf(20f, 80f, 140f, 200f, 260f, 320f)

private class FloatingPage(
    val fx: Float,
    val fy: Float,
    val widthU: Float,
    val heightU: Float,
    val baseTilt: Float,
    val phaseSign: Float,
    val useTertiary: Boolean,
)

private val ReadingPages = listOf(
    FloatingPage(0.90f, 0.54f, 11.5f, 15f, 12f, 1f, true),
    FloatingPage(0.11f, 0.72f, 9.5f, 12.5f, -14f, -1f, false),
)

private fun stagger(burst: Float, index: Int): Float {
    val delay = index.coerceAtMost(6) * 0.07f
    return ((burst - delay) / (1f - delay)).coerceAtLeast(0f)
}

private fun twinkle(spinDeg: Float, cycles: Int, offsetDeg: Float): Float =
    0.5f + 0.5f * sin((spinDeg * cycles + offsetDeg) * DegToRad)

private fun easeOutCubic(t: Float): Float {
    val inv = 1f - t
    return 1f - inv * inv * inv
}

private fun particlePos(
    boxCenter: Offset,
    targetPos: Offset,
    burst: Float,
    shockwavePush: Float,
): Offset {
    val dir = targetPos - boxCenter
    val dist = dir.getDistance()
    val norm = if (dist > 0.001f) dir / dist else Offset.Zero
    return boxCenter + dir * (0.25f + 0.75f * burst) + norm * shockwavePush
}

private fun DrawScope.drawCachedHalo(cache: DecorDrawCache, scaleFactor: Float, alpha: Float) {
    val brush = cache.haloBrush ?: return
    if (scaleFactor <= 0f || alpha <= 0f) return
    scale(scaleFactor, pivot = cache.center) {
        drawCircle(
            brush = brush,
            radius = cache.haloRadiusPx,
            center = cache.center,
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
}

private fun DrawScope.drawFilledStrokedRoundRect(
    fillColor: Color,
    strokeColor: Color,
    topLeft: Offset,
    size: Size,
    cornerRadius: CornerRadius,
    stroke: Stroke,
) {
    drawRoundRect(color = fillColor, topLeft = topLeft, size = size, cornerRadius = cornerRadius)
    drawRoundRect(color = strokeColor, topLeft = topLeft, size = size, cornerRadius = cornerRadius, style = stroke)
}

private fun DrawScope.drawSparkle(
    center: Offset,
    radius: Float,
    rotationDeg: Float,
    color: Color,
) {
    if (radius <= 0.5f) return
    translate(left = center.x, top = center.y) {
        rotate(rotationDeg, pivot = Offset.Zero) {
            scale(radius, pivot = Offset.Zero) {
                drawPath(UnitSparklePath, color = color)
                drawPath(UnitSparklePath, color = color, style = UnitSparkleStroke)
            }
        }
    }
}

private fun DrawScope.drawSparklesDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val u = cache.u
    val w = size.width
    val h = size.height
    val center = cache.center

    fun star(
        index: Int,
        fx: Float,
        fy: Float,
        radiusU: Float,
        color: Color,
        rotation: Float,
        cycles: Int,
        phase: Float,
        drift: Float,
    ) {
        val b = stagger(f.burst, index)
        val pos = particlePos(center, Offset(w * fx, h * fy + f.sine * 1.1f * u * drift), b, f.push)
        val pulse = twinkle(f.spin, cycles, phase)
        val r = radiusU * u * (0.88f + 0.12f * pulse) * f.scale * b.coerceAtMost(1.2f)
        drawSparkle(
            center = pos,
            radius = r,
            rotationDeg = rotation + f.impulse * 120f,
            color = color.copy(alpha = (0.72f + 0.20f * pulse) * f.alpha),
        )
    }

    star(0, 0.86f, 0.15f, 12.5f, p.tertiary, f.spin * 0.35f, 2, 0f, 1f)
    star(1, 0.14f, 0.80f, 8.2f, p.primary, -f.spin * 0.5f, 2, 120f, -1f)
    star(2, 0.17f, 0.21f, 4.8f, p.secondary, f.spin * 0.6f, 3, 240f, 0.6f)

    if (f.impulse > 0.01f) {
        val st = 1f - f.impulse
        val burstDist = (36f + 18f * easeOutCubic(st)) * u * f.scale
        val sparkR = (2.2f * (1f - st * 0.5f)) * u * f.scale
        val sparkAlpha = (1f - st * st) * f.alpha * 0.90f
        for (i in SupernovaSparkAngles.indices) {
            val angRad = (SupernovaSparkAngles[i] + st * 15f) * DegToRad
            val sparkPos = center + Offset(cos(angRad) * burstDist, sin(angRad) * burstDist)
            val sparkColor = if (i % 2 == 0) p.tertiary else p.primary
            if (i % 2 == 0) {
                drawSparkle(sparkPos, sparkR, st * 90f + i * 30f, sparkColor.copy(alpha = sparkAlpha))
            } else {
                drawCircle(color = sparkColor.copy(alpha = sparkAlpha), radius = sparkR * 0.65f, center = sparkPos)
            }
        }
    }

    val crossB = stagger(f.burst, 3)
    val crossS = f.scale * crossB.coerceAtMost(1.2f)
    if (crossS > MIN_STAGGER_SCALE) {
        val crossPos = particlePos(center, Offset(w * 0.90f, h * 0.74f), crossB, f.push)
        val crossPulse = twinkle(f.spin, 2, 60f)
        val crossArm = (3.0f + 0.5f * crossPulse) * u * crossS
        val crossAlpha = (0.58f + 0.24f * crossPulse) * f.alpha

        rotate(f.spin * 0.5f + 15f, pivot = crossPos) {
            drawLine(
                color = p.tertiary.copy(alpha = crossAlpha),
                start = Offset(crossPos.x - crossArm, crossPos.y),
                end = Offset(crossPos.x + crossArm, crossPos.y),
                strokeWidth = 1.05f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = p.tertiary.copy(alpha = crossAlpha),
                start = Offset(crossPos.x, crossPos.y - crossArm),
                end = Offset(crossPos.x, crossPos.y + crossArm),
                strokeWidth = 1.05f * u,
                cap = StrokeCap.Round,
            )
        }
    }

    val twinB = stagger(f.burst, 4)
    val twinS = f.scale * twinB.coerceAtMost(1.2f)
    if (twinS > MIN_STAGGER_SCALE) {
        val twinPos = particlePos(center, Offset(w * 0.08f, h * 0.50f), twinB, f.push)
        val twinPulse = twinkle(f.spin, 3, 200f)

        val star1Pos = twinPos + Offset(1.5f * u * twinS, -1.8f * u * twinS)
        val star1R = (2.1f + 0.4f * twinPulse) * u * twinS
        drawSparkle(
            center = star1Pos,
            radius = star1R,
            rotationDeg = -f.spin * 0.45f,
            color = p.primary.copy(alpha = (0.65f + 0.20f * twinPulse) * f.alpha),
        )

        val star2Pos = twinPos + Offset(-2.2f * u * twinS, 2.5f * u * twinS)
        val star2R = 1.15f * u * twinS * (0.88f + 0.20f * twinPulse)
        drawCircle(
            color = p.tertiary.copy(alpha = (0.55f + 0.25f * twinPulse) * f.alpha),
            radius = star2R,
            center = star2Pos,
        )
    }
}

private fun DrawScope.drawReadingDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val u = cache.u
    val w = size.width
    val h = size.height
    val center = cache.center

    drawCachedHalo(cache, f.scale, f.alpha * 0.85f)

    ReadingPages.forEachIndexed { i, page ->
        val flutter = sin((1f - f.impulse) * PI.toFloat() * 2.5f) * f.impulse
        val driftX = f.sine * 1.4f * u * page.phaseSign + flutter * 6f * u
        val driftY = f.sine * 2.0f * u * page.phaseSign
        val tilt = page.baseTilt + f.sine * 4.5f * page.phaseSign + flutter * 14f
        val flip = 1f - 0.25f * abs(flutter)

        val b = stagger(f.burst, i)
        val target = Offset(w * page.fx + driftX, h * page.fy + driftY)
        val pos = particlePos(center, target, b, f.push)
        val s = f.scale * b.coerceAtMost(1.2f)
        val pw = page.widthU * u * s * flip
        val ph = page.heightU * u * s
        val color = if (page.useTertiary) p.tertiary else p.primary

        if (pw > 0.5f) {
            rotate(tilt, pivot = pos) {
                drawRoundRect(
                    color = color.copy(alpha = 0.82f * f.alpha),
                    topLeft = Offset(pos.x - pw / 2, pos.y - ph / 2),
                    size = Size(pw, ph),
                    cornerRadius = CornerRadius(2.4f * u),
                )
                val lineW = pw * 0.55f
                for (k in 0..1) {
                    drawRoundRect(
                        color = p.surface.copy(alpha = 0.82f * f.alpha),
                        topLeft = Offset(pos.x - lineW / 2, pos.y - ph * 0.18f + k * ph * 0.24f),
                        size = Size(lineW, 1.25f * u * s),
                        cornerRadius = CornerRadius(0.6f * u),
                    )
                }
            }
        }
    }

    val ribbonB = stagger(f.burst, 2)
    val rs = f.scale * ribbonB.coerceAtMost(1.2f)
    if (rs > MIN_STAGGER_SCALE) {
        val ribbonPos = particlePos(center, Offset(w * 0.16f, h * 0.17f), ribbonB, f.push)
        val ribbonW = 9f * u * rs
        val ribbonH = 15f * u * rs
        val ribbonFlutter = sin((1f - f.impulse) * PI.toFloat() * 3f) * 14f * f.impulse
        rotate(10f - f.sine * 3f + ribbonFlutter, pivot = ribbonPos) {
            val left = ribbonPos.x - ribbonW / 2
            val right = ribbonPos.x + ribbonW / 2
            val top = ribbonPos.y - ribbonH / 2
            val bottom = ribbonPos.y + ribbonH / 2
            val ribbonPath = cache.scratchPath.apply {
                rewind()
                moveTo(left, top)
                lineTo(right, top)
                lineTo(right, bottom)
                lineTo(ribbonPos.x, bottom - 3.5f * u * rs)
                lineTo(left, bottom)
                close()
            }
            drawPath(ribbonPath, color = p.primary.copy(alpha = 0.84f * f.alpha))
        }
    }

    val clockB = stagger(f.burst, 3)
    val cs = f.scale * clockB.coerceAtMost(1.2f)
    if (cs > MIN_STAGGER_SCALE) {
        val clockPos = particlePos(center, Offset(w * 0.64f, h * 0.09f), clockB, f.push)
        val pulse = twinkle(f.spin, 2, 90f)
        val clockAlpha = (0.72f + 0.18f * pulse) * f.alpha

        cache.clockFullScaleDashStroke?.let { dashStroke ->
            scale(cs, pivot = clockPos) {
                drawCircle(
                    color = p.secondary.copy(alpha = 0.26f * clockAlpha),
                    radius = 7.5f * u,
                    center = clockPos,
                    style = dashStroke,
                )
            }
        }

        val timeSpin = (1f - f.impulse) * 360f
        val minLen = 5.6f * u * cs
        val minAngle = (-52f + f.sine * 2.5f + timeSpin) * DegToRad
        val minEnd = clockPos + Offset(cos(minAngle) * minLen, sin(minAngle) * minLen)
        drawLine(
            color = p.secondary.copy(alpha = clockAlpha),
            start = clockPos,
            end = minEnd,
            strokeWidth = 1.15f * u,
            cap = StrokeCap.Round,
        )

        val hourLen = 3.9f * u * cs
        val hourAngle = (-142f + f.sine * 1.2f + timeSpin / 6f) * DegToRad
        val hourEnd = clockPos + Offset(cos(hourAngle) * hourLen, sin(hourAngle) * hourLen)
        drawLine(
            color = p.secondary.copy(alpha = clockAlpha),
            start = clockPos,
            end = hourEnd,
            strokeWidth = 1.35f * u,
            cap = StrokeCap.Round,
        )

        drawCircle(
            color = p.secondary.copy(alpha = clockAlpha),
            radius = 1.25f * u * cs,
            center = clockPos,
        )
        drawCircle(
            color = p.surface.copy(alpha = 0.85f * clockAlpha),
            radius = 0.6f * u * cs,
            center = clockPos,
        )
    }
}

private fun DrawScope.drawCatalogDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val u = cache.u
    val w = size.width
    val h = size.height
    val center = cache.center

    val lampBreath = 0.96f + 0.04f * f.sine
    cache.lampGlowBrush?.let { glowBrush ->
        scale(f.scale * lampBreath, pivot = center) {
            drawCircle(
                brush = glowBrush,
                radius = 58f * u,
                center = center,
                alpha = (0.85f + 0.15f * f.impulse) * f.alpha,
            )
        }
    }

    val flutter = sin((1f - f.impulse) * PI.toFloat() * 2.5f) * f.impulse

    // 右上：带顶部索引耳标的主馆藏卡
    val c1B = stagger(f.burst, 0)
    val c1S = f.scale * c1B.coerceAtMost(1.2f)
    if (c1S > MIN_STAGGER_SCALE) {
        val c1Target = Offset(w * 0.84f, h * 0.20f + f.sine * 1.4f * u)
        val c1Pos = particlePos(center, c1Target, c1B, f.push)
        val c1W = 19f * u * c1S
        val c1H = 13.5f * u * c1S
        val tabW = 7.2f * u * c1S
        val tabH = 2.8f * u * c1S
        val cardR = 2.2f * u * c1S

        rotate(11f + f.sine * 2.2f + flutter * 11f, pivot = c1Pos) {
            val left = c1Pos.x - c1W / 2
            val top = c1Pos.y - c1H / 2
            drawFilledStrokedRoundRect(
                fillColor = p.tertiaryContainer.copy(alpha = 0.94f * f.alpha),
                strokeColor = p.tertiary.copy(alpha = 0.52f * f.alpha),
                topLeft = Offset(left + 1.2f * u * c1S, top - tabH + 0.8f * u * c1S),
                size = Size(tabW, tabH + 1.2f * u * c1S),
                cornerRadius = CornerRadius(1.4f * u * c1S),
                stroke = cache.stroke09,
            )
            drawFilledStrokedRoundRect(
                fillColor = p.tertiaryContainer.copy(alpha = 0.96f * f.alpha),
                strokeColor = p.tertiary.copy(alpha = 0.55f * f.alpha),
                topLeft = Offset(left, top),
                size = Size(c1W, c1H),
                cornerRadius = CornerRadius(cardR),
                stroke = cache.stroke09,
            )
            drawCircle(
                color = p.tertiary.copy(alpha = 0.72f * f.alpha),
                radius = 1.25f * u * c1S,
                center = Offset(left + 3.6f * u * c1S, top + 4.4f * u * c1S),
            )
            drawLine(
                color = p.tertiary.copy(alpha = 0.62f * f.alpha),
                start = Offset(left + 6.4f * u * c1S, top + 4.4f * u * c1S),
                end = Offset(left + c1W - 3.0f * u * c1S, top + 4.4f * u * c1S),
                strokeWidth = 1.15f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = p.tertiary.copy(alpha = 0.38f * f.alpha),
                start = Offset(left + 3.0f * u * c1S, top + 8.6f * u * c1S),
                end = Offset(left + c1W - 5.2f * u * c1S, top + 8.6f * u * c1S),
                strokeWidth = 1.0f * u,
                cap = StrokeCap.Round,
            )
        }
    }

    // 左下：带底部圆孔的经典图书馆目录卡
    val c2B = stagger(f.burst, 1)
    val c2S = f.scale * c2B.coerceAtMost(1.2f)
    if (c2S > MIN_STAGGER_SCALE) {
        val c2Target = Offset(w * 0.16f, h * 0.78f - f.sine * 1.3f * u)
        val c2Pos = particlePos(center, c2Target, c2B, f.push)
        val c2W = 17.5f * u * c2S
        val c2H = 12.2f * u * c2S
        val c2R = 2.0f * u * c2S

        rotate(-10f - f.sine * 2.0f - flutter * 10f, pivot = c2Pos) {
            val left = c2Pos.x - c2W / 2
            val top = c2Pos.y - c2H / 2
            drawFilledStrokedRoundRect(
                fillColor = p.primaryContainer.copy(alpha = 0.92f * f.alpha),
                strokeColor = p.primary.copy(alpha = 0.50f * f.alpha),
                topLeft = Offset(left, top),
                size = Size(c2W, c2H),
                cornerRadius = CornerRadius(c2R),
                stroke = cache.stroke09,
            )
            drawLine(
                color = p.tertiary.copy(alpha = 0.55f * f.alpha),
                start = Offset(left + 2.6f * u * c2S, top + 3.4f * u * c2S),
                end = Offset(left + c2W - 2.6f * u * c2S, top + 3.4f * u * c2S),
                strokeWidth = 1.0f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = p.onPrimaryContainer.copy(alpha = 0.45f * f.alpha),
                start = Offset(left + 2.6f * u * c2S, top + 6.4f * u * c2S),
                end = Offset(left + c2W - 5.6f * u * c2S, top + 6.4f * u * c2S),
                strokeWidth = 0.95f * u,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = p.surface.copy(alpha = 0.95f * f.alpha),
                radius = 1.25f * u * c2S,
                center = Offset(c2Pos.x, top + c2H - 2.5f * u * c2S),
            )
            drawCircle(
                color = p.primary.copy(alpha = 0.45f * f.alpha),
                radius = 1.25f * u * c2S,
                center = Offset(c2Pos.x, top + c2H - 2.5f * u * c2S),
                style = cache.stroke09,
            )
        }
    }

    // 左上：轻量索书号小签
    val c3B = stagger(f.burst, 2)
    val c3S = f.scale * c3B.coerceAtMost(1.2f)
    if (c3S > MIN_STAGGER_SCALE) {
        val c3Target = Offset(w * 0.15f, h * 0.21f + f.sine * 1.1f * u)
        val c3Pos = particlePos(center, c3Target, c3B, f.push)
        val c3W = 12.2f * u * c3S
        val c3H = 8.6f * u * c3S
        val c3R = 1.8f * u * c3S

        rotate(-14f + f.sine * 1.8f + flutter * 8f, pivot = c3Pos) {
            val left = c3Pos.x - c3W / 2
            val top = c3Pos.y - c3H / 2
            drawFilledStrokedRoundRect(
                fillColor = p.secondary.copy(alpha = 0.16f * f.alpha),
                strokeColor = p.secondary.copy(alpha = 0.52f * f.alpha),
                topLeft = Offset(left, top),
                size = Size(c3W, c3H),
                cornerRadius = CornerRadius(c3R),
                stroke = cache.stroke09,
            )
            drawLine(
                color = p.secondary.copy(alpha = 0.65f * f.alpha),
                start = Offset(left + 2.4f * u * c3S, top + 3.2f * u * c3S),
                end = Offset(left + c3W - 2.4f * u * c3S, top + 3.2f * u * c3S),
                strokeWidth = 1.0f * u,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = p.secondary.copy(alpha = 0.42f * f.alpha),
                start = Offset(left + 2.4f * u * c3S, top + 5.8f * u * c3S),
                end = Offset(left + c3W - 4.8f * u * c3S, top + 5.8f * u * c3S),
                strokeWidth = 0.9f * u,
                cap = StrokeCap.Round,
            )
        }
    }

    // 右下与顶部：书灯浮尘微光
    val moteB = stagger(f.burst, 3)
    val moteS = f.scale * moteB.coerceAtMost(1.2f)
    if (moteS > MIN_STAGGER_SCALE) {
        val motePos = particlePos(center, Offset(w * 0.85f, h * 0.78f - f.sine * 1.2f * u), moteB, f.push)
        val motePulse = twinkle(f.spin, 2, 40f)
        drawSparkle(
            center = motePos,
            radius = (3.8f + 0.6f * motePulse) * u * moteS,
            rotationDeg = f.spin * 0.35f + f.impulse * 90f,
            color = p.tertiary.copy(alpha = (0.64f + 0.24f * motePulse) * f.alpha),
        )
        drawCircle(
            color = p.primary.copy(alpha = (0.48f + 0.24f * (1f - motePulse)) * f.alpha),
            radius = 1.55f * u * moteS,
            center = motePos + Offset(-5.5f * u * moteS, 4.4f * u * moteS),
        )
        drawCircle(
            color = p.secondary.copy(alpha = (0.42f + 0.20f * motePulse) * f.alpha),
            radius = 1.15f * u * moteS,
            center = motePos + Offset(5.2f * u * moteS, -4.6f * u * moteS),
        )
    }

    val topDustB = stagger(f.burst, 4)
    val topDustS = f.scale * topDustB.coerceAtMost(1.2f)
    if (topDustS > MIN_STAGGER_SCALE) {
        val topDustPos = particlePos(center, Offset(w * 0.50f + f.sine * 1.6f * u, h * 0.08f), topDustB, f.push)
        val topDustPulse = twinkle(f.spin, 2, 180f)
        drawCircle(
            color = p.primary.copy(alpha = (0.40f + 0.22f * topDustPulse) * f.alpha),
            radius = 1.4f * u * topDustS,
            center = topDustPos,
        )
    }

    if (f.impulse > 0.01f) {
        val t = 1f - f.impulse
        val haloR = (38f + 22f * easeOutCubic(t)) * u * f.scale
        val haloAlpha = (1f - t) * 0.38f * f.alpha
        drawCircle(
            color = p.tertiary.copy(alpha = haloAlpha),
            radius = haloR,
            center = center,
            style = cache.stroke105,
        )
    }
}

private fun DrawScope.drawStackedDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val u = cache.u
    val w = size.width
    val h = size.height
    val center = cache.center

    drawCachedHalo(cache, f.scale, f.alpha * 0.65f)

    val booksB = stagger(f.burst, 0)
    val s = f.scale * booksB.coerceAtMost(1.2f)
    if (s > MIN_STAGGER_SCALE) {
        val clusterTarget = Offset(w * 0.78f, h * 0.22f)
        val clusterCenter = particlePos(center, clusterTarget, booksB, f.push)
        val shelfY = clusterCenter.y + 11f * u * s

        drawLine(
            color = p.primary.copy(alpha = 0.35f * f.alpha),
            start = Offset(clusterCenter.x - 14f * u * s, shelfY),
            end = Offset(clusterCenter.x + 14f * u * s, shelfY),
            strokeWidth = 1.2f * u,
            cap = StrokeCap.Round,
        )

        val cornerR = 1.6f * u * s

        val b1X = clusterCenter.x - 11f * u * s
        val b1W = 5.5f * u * s
        val b1H = 18f * u * s
        val b1Jiggle = sin((1f - f.impulse) * PI.toFloat() * 2f) * 1.8f * u * f.impulse
        val b1Y = shelfY - b1H + b1Jiggle

        drawFilledStrokedRoundRect(
            fillColor = p.primaryContainer.copy(alpha = 0.88f * f.alpha),
            strokeColor = p.primary.copy(alpha = 0.50f * f.alpha),
            topLeft = Offset(b1X, b1Y),
            size = Size(b1W, b1H),
            cornerRadius = CornerRadius(cornerR),
            stroke = cache.stroke10,
        )
        for (i in 0..1) {
            val ribY = b1Y + (5f + i * 4f) * u * s
            drawLine(
                color = p.primary.copy(alpha = 0.65f * f.alpha),
                start = Offset(b1X + 1.2f * u * s, ribY),
                end = Offset(b1X + b1W - 1.2f * u * s, ribY),
                strokeWidth = 0.9f * u,
                cap = StrokeCap.Round,
            )
        }

        val b2X = clusterCenter.x - 4f * u * s
        val b2W = 6.5f * u * s
        val b2H = 23f * u * s
        val b2Jiggle = -sin((1f - f.impulse) * PI.toFloat() * 2f) * 2.2f * u * f.impulse
        val b2Y = shelfY - b2H + b2Jiggle

        drawFilledStrokedRoundRect(
            fillColor = p.tertiaryContainer.copy(alpha = 0.95f * f.alpha),
            strokeColor = p.tertiary.copy(alpha = 0.65f * f.alpha),
            topLeft = Offset(b2X, b2Y),
            size = Size(b2W, b2H),
            cornerRadius = CornerRadius(cornerR),
            stroke = cache.stroke10,
        )
        val ribbonX = b2X + b2W * 0.45f
        drawLine(
            color = p.tertiary.copy(alpha = 0.85f * f.alpha),
            start = Offset(ribbonX, b2Y),
            end = Offset(ribbonX + f.sine * 0.7f * u * s, b2Y + 6.5f * u * s),
            strokeWidth = 1.4f * u,
            cap = StrokeCap.Round,
        )

        val b3W = 5.5f * u * s
        val b3H = 19f * u * s
        val b2Right = b2X + b2W
        val b3PivotX = b2Right + 4.6f * u * s
        val b3Jiggle = sin((1f - f.impulse) * PI.toFloat() * 3f) * 6.5f * f.impulse
        val tiltAngle = -13.5f + f.sine * 1.0f + b3Jiggle

        rotate(tiltAngle, pivot = Offset(b3PivotX, shelfY)) {
            drawFilledStrokedRoundRect(
                fillColor = p.secondary.copy(alpha = 0.32f * f.alpha),
                strokeColor = p.secondary.copy(alpha = 0.65f * f.alpha),
                topLeft = Offset(b3PivotX, shelfY - b3H),
                size = Size(b3W, b3H),
                cornerRadius = CornerRadius(cornerR),
                stroke = cache.stroke10,
            )
        }
    }

    val tabB = stagger(f.burst, 1)
    val ts = f.scale * tabB.coerceAtMost(1.2f)
    if (ts > MIN_STAGGER_SCALE) {
        val tabPos = particlePos(center, Offset(w * 0.17f, h * 0.78f), tabB, f.push)
        val tabW = 12f * u * ts
        val tabH = 8.5f * u * ts
        rotate(-10f + f.sine * 1.6f, pivot = tabPos) {
            drawFilledStrokedRoundRect(
                fillColor = p.primaryContainer.copy(alpha = 0.85f * f.alpha),
                strokeColor = p.primary.copy(alpha = 0.45f * f.alpha),
                topLeft = Offset(tabPos.x - tabW / 2, tabPos.y - tabH / 2),
                size = Size(tabW, tabH),
                cornerRadius = CornerRadius(2f * u),
                stroke = cache.stroke10,
            )
            val lineW = tabW * 0.55f
            for (k in 0..1) {
                drawRoundRect(
                    color = p.onPrimaryContainer.copy(alpha = 0.65f * f.alpha),
                    topLeft = Offset(tabPos.x - lineW / 2, tabPos.y - tabH * 0.18f + k * tabH * 0.32f),
                    size = Size(lineW, 1.1f * u * ts),
                    cornerRadius = CornerRadius(0.5f * u),
                )
            }
        }
    }

    val noteB = stagger(f.burst, 2)
    val ns = f.scale * noteB.coerceAtMost(1.2f)
    if (ns > MIN_STAGGER_SCALE) {
        val notePos = particlePos(center, Offset(w * 0.17f, h * 0.20f), noteB, f.push)
        val nSize = 10f * u * ns
        val fold = 3f * u * ns
        val noteFlutter = sin((1f - f.impulse) * PI.toFloat() * 3f) * 8f * f.impulse

        rotate(12f + f.sine * 2.2f + noteFlutter, pivot = notePos) {
            val nL = notePos.x - nSize / 2
            val nT = notePos.y - nSize / 2
            val nR = notePos.x + nSize / 2
            val nB = notePos.y + nSize / 2

            val notePath = cache.scratchPath.apply {
                rewind()
                moveTo(nL, nT)
                lineTo(nR, nT)
                lineTo(nR, nB - fold)
                lineTo(nR - fold, nB)
                lineTo(nL, nB)
                close()
            }
            drawPath(notePath, color = p.tertiaryContainer.copy(alpha = 0.90f * f.alpha))
            drawPath(
                notePath,
                color = p.tertiary.copy(alpha = 0.55f * f.alpha),
                style = cache.stroke09,
            )

            val flapPath = cache.scratchPath.apply {
                rewind()
                moveTo(nR - fold, nB)
                lineTo(nR - fold, nB - fold)
                lineTo(nR, nB - fold)
                close()
            }
            drawPath(flapPath, color = p.tertiary.copy(alpha = 0.35f * f.alpha))
            drawPath(
                flapPath,
                color = p.tertiary.copy(alpha = 0.70f * f.alpha),
                style = cache.stroke09,
            )

            drawLine(
                color = p.tertiary.copy(alpha = 0.50f * f.alpha),
                start = Offset(nL + 2.2f * u * ns, nT + 3.5f * u * ns),
                end = Offset(nR - 2.2f * u * ns, nT + 3.5f * u * ns),
                strokeWidth = 0.8f * u,
                cap = StrokeCap.Round,
            )
        }
    }

    val clipB = stagger(f.burst, 3)
    val cs = f.scale * clipB.coerceAtMost(1.2f)
    if (cs > MIN_STAGGER_SCALE) {
        val clipPos = particlePos(center, Offset(w * 0.86f, h * 0.82f), clipB, f.push)
        val cw = 6.5f * u * cs
        val ch = 13f * u * cs
        val cr1 = cw * 0.5f
        val cr2 = cw * 0.30f
        val clipRattle = sin((1f - f.impulse) * PI.toFloat() * 4f) * 12f * f.impulse

        rotate(-26f + f.sine * 2.2f + clipRattle, pivot = clipPos) {
            val yT = clipPos.y - ch / 2 + cr1
            val yB = clipPos.y + ch / 2 - cr1
            val xRightOut = clipPos.x + cw / 2
            val xLeftOut = clipPos.x - cw / 2
            val xRightIn = clipPos.x + 0.6f * u * cs
            val xLeftIn = clipPos.x - cr2

            val clipPath = cache.scratchPath.apply {
                rewind()
                moveTo(xRightIn, clipPos.y + 1f * u * cs)
                lineTo(xRightIn, yB - 1f * u * cs)
                quadraticTo(xRightIn, yB, (xRightIn + xLeftIn) / 2, yB)
                quadraticTo(xLeftIn, yB, xLeftIn, yB - 1f * u * cs)
                lineTo(xLeftIn, yT)
                quadraticTo(xLeftIn, yT - cr1, (xLeftIn + xRightOut) / 2, yT - cr1)
                quadraticTo(xRightOut, yT - cr1, xRightOut, yT)
                lineTo(xRightOut, yB)
                quadraticTo(xRightOut, yB + cr1, (xRightOut + xLeftOut) / 2, yB + cr1)
                quadraticTo(xLeftOut, yB + cr1, xLeftOut, yB)
                lineTo(xLeftOut, clipPos.y - 1.5f * u * cs)
            }

            drawPath(
                path = clipPath,
                color = p.secondary.copy(alpha = 0.85f * f.alpha),
                style = cache.stroke11Round,
            )
        }
    }
}

private fun DrawScope.drawInterruptedDecoration(p: DecorPalette, f: DecorFrame, cache: DecorDrawCache) {
    if (f.alpha <= 0f || f.scale <= 0f) return

    val u = cache.u
    val w = size.width
    val h = size.height
    val center = cache.center

    drawCachedHalo(cache, f.scale, f.alpha * 0.55f)

    val pullIn = sin((1f - f.impulse) * PI.toFloat()) * 3f * u * f.impulse
    val outerRadius = (52f * u - pullIn + f.push * 0.5f) * f.scale
    val outerTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
    val outerSize = Size(outerRadius * 2f, outerRadius * 2f)
    val outerDrift = f.sine * 4.5f

    drawArc(
        color = p.primary.copy(alpha = 0.34f * f.alpha),
        startAngle = -148f + outerDrift,
        sweepAngle = 104f,
        useCenter = false,
        topLeft = outerTopLeft,
        size = outerSize,
        style = cache.stroke12Round,
    )
    drawArc(
        color = p.primary.copy(alpha = 0.34f * f.alpha),
        startAngle = 32f + outerDrift,
        sweepAngle = 104f,
        useCenter = false,
        topLeft = outerTopLeft,
        size = outerSize,
        style = cache.stroke12Round,
    )

    val innerRadius = (45.5f * u - pullIn * 0.6f) * f.scale
    val innerTopLeft = Offset(center.x - innerRadius, center.y - innerRadius)
    val innerSize = Size(innerRadius * 2f, innerRadius * 2f)
    val innerDrift = -f.sine * 3f
    val dashedStroke = cache.interruptedDashStroke ?: cache.stroke105

    drawArc(
        color = p.secondary.copy(alpha = 0.24f * f.alpha),
        startAngle = -34f + innerDrift,
        sweepAngle = 54f,
        useCenter = false,
        topLeft = innerTopLeft,
        size = innerSize,
        style = dashedStroke,
    )
    drawArc(
        color = p.secondary.copy(alpha = 0.24f * f.alpha),
        startAngle = 146f + innerDrift,
        sweepAngle = 54f,
        useCenter = false,
        topLeft = innerTopLeft,
        size = innerSize,
        style = dashedStroke,
    )

    val breath = 0.5f + 0.5f * f.sine

    val node1B = stagger(f.burst, 0)
    val node1S = f.scale * node1B.coerceAtMost(1.2f)
    if (node1S > MIN_STAGGER_SCALE) {
        val node1Pos = particlePos(center, Offset(w * 0.84f, h * 0.18f), node1B, f.push)
        drawCircle(
            color = p.primary.copy(alpha = (0.46f + 0.18f * breath) * f.alpha),
            radius = 3.2f * u * node1S,
            center = node1Pos,
            style = cache.stroke11Round,
        )
        drawCircle(
            color = p.tertiary.copy(alpha = (0.36f + 0.16f * (1f - breath)) * f.alpha),
            radius = 1.4f * u * node1S,
            center = node1Pos + Offset(5.2f * u * node1S, 4.2f * u * node1S),
        )
    }

    val node2B = stagger(f.burst, 1)
    val node2S = f.scale * node2B.coerceAtMost(1.2f)
    if (node2S > MIN_STAGGER_SCALE) {
        val node2Pos = particlePos(center, Offset(w * 0.16f, h * 0.80f), node2B, f.push)
        val tickHalf = 3.2f * u * node2S
        rotate(-38f + f.sine * 3f, pivot = node2Pos) {
            drawLine(
                color = p.secondary.copy(alpha = (0.38f + 0.16f * breath) * f.alpha),
                start = Offset(node2Pos.x - tickHalf, node2Pos.y),
                end = Offset(node2Pos.x + tickHalf, node2Pos.y),
                strokeWidth = 1.2f * u,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            color = p.primary.copy(alpha = (0.34f + 0.16f * (1f - breath)) * f.alpha),
            radius = 1.5f * u * node2S,
            center = node2Pos + Offset(-4.5f * u * node2S, -4.0f * u * node2S),
        )
    }

    val node3B = stagger(f.burst, 2)
    val node3S = f.scale * node3B.coerceAtMost(1.2f)
    if (node3S > MIN_STAGGER_SCALE) {
        val node3Pos = particlePos(center, Offset(w * 0.15f, h * 0.24f), node3B, f.push)
        drawCircle(
            color = p.tertiary.copy(alpha = (0.34f + 0.16f * breath) * f.alpha),
            radius = 2.0f * u * node3S,
            center = node3Pos,
            style = cache.stroke10,
        )
    }

    if (f.impulse > 0.01f) {
        val t = 1f - f.impulse
        val pulseR = (42f + 18f * easeOutCubic(t)) * u * f.scale
        val pulseAlpha = (1f - t) * 0.55f * f.alpha
        drawCircle(
            color = p.primary.copy(alpha = pulseAlpha),
            radius = pulseR,
            center = center,
            style = dashedStroke,
        )
    }
}

// endregion

@Preview(name = "1. Sparkles", showBackground = true)
@Composable
private fun AperireEmptyStateSparklesPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            AperireEmptyState(
                title = "书架空空如也",
                description = "轻触下方按钮开始导入您的第一本书籍",
                icon = AperireIcons.AutoStories,
                decoration = AperireEmptyStateDecoration.Sparkles,
                action = {
                    Button(onClick = {}, shape = PillShape) {
                        Text("导入书籍")
                    }
                },
            )
        }
    }
}

@Preview(name = "2. Reading", showBackground = true)
@Composable
private fun AperireEmptyStateReadingPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            AperireEmptyState(
                title = "暂无阅读记录",
                description = "打开任意书籍开始阅读，历史将自动保存在这里",
                icon = AperireIcons.History,
                decoration = AperireEmptyStateDecoration.Reading,
            )
        }
    }
}

@Preview(name = "3. Catalog", showBackground = true)
@Composable
private fun AperireEmptyStateCatalogPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            AperireEmptyState(
                title = "探索更多阅读源",
                description = "前往扩展管理添加仓库以发现线上书籍",
                icon = AperireIcons.Explore,
                decoration = AperireEmptyStateDecoration.Catalog,
            )
        }
    }
}

@Preview(name = "4. Stacked", showBackground = true)
@Composable
private fun AperireEmptyStateStackedPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            AperireEmptyState(
                title = "暂无自定义分类",
                description = "创建分类标签以整理你的藏书结构",
                icon = AperireIcons.Category,
                decoration = AperireEmptyStateDecoration.Stacked,
            )
        }
    }
}

@Preview(name = "5. Interrupted (Error)", showBackground = true)
@Composable
private fun AperireEmptyStateInterruptedErrorPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            AperireEmptyState(
                title = "加载失败",
                description = "网络连接中断，请检查网络后重试",
                icon = AperireIcons.ErrorOutline,
                decoration = AperireEmptyStateDecoration.Interrupted,
                tone = AperireEmptyStateTone.Error,
                action = {
                    Button(onClick = {}, shape = PillShape) {
                        Text("重试")
                    }
                },
            )
        }
    }
}

@Preview(name = "Empty State - Catalog Compact (Dark)", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AperireEmptyStateCatalogCompactDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            AperireEmptyState(
                title = "未找到匹配书籍",
                description = "请检查搜索关键词或尝试其他书名",
                icon = AperireIcons.SearchOff,
                decoration = AperireEmptyStateDecoration.Catalog,
                compact = true,
            )
        }
    }
}

@Preview(name = "Empty Section Card", showBackground = true)
@Composable
private fun AperireEmptySectionCardPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.canvasContainer) {
            Box(modifier = Modifier.padding(16.dp)) {
                AperireEmptySectionCard(
                    title = "尚未安装扩展",
                    description = "添加扩展仓库后即可在此浏览并安装阅读源",
                    icon = AperireIcons.Extension,
                )
            }
        }
    }
}
