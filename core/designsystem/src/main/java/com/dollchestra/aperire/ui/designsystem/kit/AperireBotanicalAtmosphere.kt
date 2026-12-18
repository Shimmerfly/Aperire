package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.floor
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentColors
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

private const val TWO_PI = (PI * 2.0).toFloat()
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

private const val WINDOW_LIGHT_ANGLE_DEG = 28f
private val WINDOW_LIGHT_NORMAL_X = cos(WINDOW_LIGHT_ANGLE_DEG / RAD_TO_DEG)
private val WINDOW_LIGHT_NORMAL_Y = sin(WINDOW_LIGHT_ANGLE_DEG / RAD_TO_DEG)
private const val BACKDROP_WRAP_PADDING_DP = 320f
private const val PETAL_WRAP_PADDING_DP = 96f
private const val PETAL_TOP_MARGIN_DP = 48f
private const val PETAL_HORIZONTAL_MARGIN_DP = 40f
private const val MACRO_WRAP_WIDTH_MULTIPLIER = 1.85f
private const val MACRO_WRAP_HEIGHT_MULTIPLIER = 1.45f
private const val MACRO_HORIZONTAL_MARGIN_DP = 64f
private const val MACRO_TOP_MARGIN_DP = 64f
private const val EPSILON_TUMBLE_SCALE_Y = 0.015f
private const val SAFE_ZONE_CENTER_ALPHA = 0.38f
private const val SAFE_ZONE_2D_CENTER_ALPHA = 0.34f
private const val ETCHING_2D_CENTER_ALPHA = 0.54f
private const val SAFE_ZONE_INNER_RADIUS = 0.16f
private const val SAFE_ZONE_OUTER_RADIUS = 0.80f
private const val WIND_DECAY_RATE = 4.2f
private const val WIND_IMPULSE_GAIN = 0.015f
private const val MAX_WIND_COMPONENT = 2.0f
private const val MAX_WIND_SPEED = 2.0f
private const val WIND_DISCONTINUITY_DT_SEC = 0.35f
private const val BACKDROP_ZOOM_DEPTH_RATIO = 0.16f
private const val FOREGROUND_ZOOM_DEPTH_RATIO = 0.28f
private const val FOREGROUND_VEIL_2D_PARALLAX_SCALE = 1.45f
private const val PETAL_2D_PARALLAX_SCALE = 0.56f
private const val MACRO_2D_PARALLAX_SCALE = 0.90f
private val ROAM_ETCHING_X_RATIOS = floatArrayOf(0.16f, 0.52f, 0.86f)

// region 1. 公共入口与时段主题映射

@Composable
fun BotanicalAtmosphereBackdrop(
    ambientSeconds: () -> Float,
    parallaxOffsetPx: () -> Offset,
    modifier: Modifier = Modifier,
    timeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Day,
    enableHorizontalParallax: Boolean = true,
    intensityScale: Float = 1f,
    zoomScale: () -> Float = { 1f },
) {
    val palette = rememberHerbariumPalette(timeOfDay)
    val windTracker = remember { AtmosphereWindTracker() }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                if (size.width <= 1f || size.height <= 1f) {
                    return@drawWithCache onDrawBehind {}
                }
                val scene = buildCachedBackdropScene(
                    width = size.width,
                    height = size.height,
                    density = density,
                    palette = palette,
                    intensityScale = intensityScale,
                )

                onDrawBehind {
                    val ambientSec = ambientSeconds()
                    val parallaxOffset = parallaxOffsetPx()
                    val zoom = zoomScale().coerceIn(0.5f, 2.5f)
                    windTracker.sample(ambientSec = ambientSec, parallaxOffset = parallaxOffset)

                    drawWindowLightShafts(
                        shafts = scene.lightShafts,
                        ambientSec = ambientSec,
                        parallaxOffset = parallaxOffset,
                        windX = windTracker.windX,
                        enableHorizontalParallax = enableHorizontalParallax,
                        parallaxScale = 1f,
                    )

                    val depthZoom = 1f + (zoom - 1f) * BACKDROP_ZOOM_DEPTH_RATIO
                    if (abs(depthZoom - 1f) > 0.001f) {
                        scale(scaleX = depthZoom, scaleY = depthZoom, pivot = center) {
                            drawDappledSpots(
                                spots = scene.dappledSpots,
                                ambientSec = ambientSec,
                                parallaxOffset = parallaxOffset,
                                windX = windTracker.windX,
                                windY = windTracker.windY,
                                wrapWidth = scene.wrapWidth,
                                wrapHeight = scene.wrapHeight,
                                spotWindShiftPx = scene.spotWindShiftPx,
                                enableHorizontalParallax = enableHorizontalParallax,
                            )
                            drawBotanicalEtchingLayer(
                                sprigs = scene.etchingSprigs,
                                scene = scene,
                                ambientSec = ambientSec,
                                parallaxOffset = parallaxOffset,
                                windX = windTracker.windX,
                                windY = windTracker.windY,
                                windSpeed = windTracker.speed,
                                enableHorizontalParallax = enableHorizontalParallax,
                            )
                        }
                    } else {
                        drawDappledSpots(
                            spots = scene.dappledSpots,
                            ambientSec = ambientSec,
                            parallaxOffset = parallaxOffset,
                            windX = windTracker.windX,
                            windY = windTracker.windY,
                            wrapWidth = scene.wrapWidth,
                            wrapHeight = scene.wrapHeight,
                            spotWindShiftPx = scene.spotWindShiftPx,
                            enableHorizontalParallax = enableHorizontalParallax,
                        )
                        drawBotanicalEtchingLayer(
                            sprigs = scene.etchingSprigs,
                            scene = scene,
                            ambientSec = ambientSec,
                            parallaxOffset = parallaxOffset,
                            windX = windTracker.windX,
                            windY = windTracker.windY,
                            windSpeed = windTracker.speed,
                            enableHorizontalParallax = enableHorizontalParallax,
                        )
                    }
                }
            },
    )
}

@Composable
fun BotanicalAtmosphereForeground(
    ambientSeconds: () -> Float,
    parallaxOffsetPx: () -> Offset,
    modifier: Modifier = Modifier,
    timeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Day,
    enableHorizontalParallax: Boolean = true,
    veilAlphaScale: Float = 1f,
    petalAlphaScale: Float = 1f,
    zoomScale: () -> Float = { 1f },
) {
    val palette = rememberHerbariumPalette(timeOfDay)
    val windTracker = remember { AtmosphereWindTracker() }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                if (size.width <= 1f || size.height <= 1f) {
                    return@drawWithCache onDrawBehind {}
                }
                val scene = buildCachedForegroundScene(
                    width = size.width,
                    height = size.height,
                    density = density,
                    palette = palette,
                    veilAlphaScale = veilAlphaScale,
                    petalAlphaScale = petalAlphaScale,
                )

                onDrawBehind {
                    val ambientSec = ambientSeconds()
                    val parallaxOffset = parallaxOffsetPx()
                    val zoom = zoomScale().coerceIn(0.5f, 2.5f)
                    windTracker.sample(ambientSec = ambientSec, parallaxOffset = parallaxOffset)

                    drawWindowLightShafts(
                        shafts = scene.atmosphericVeilShafts,
                        ambientSec = ambientSec,
                        parallaxOffset = parallaxOffset,
                        windX = windTracker.windX,
                        enableHorizontalParallax = enableHorizontalParallax,
                        parallaxScale = if (enableHorizontalParallax) FOREGROUND_VEIL_2D_PARALLAX_SCALE else 1f,
                    )

                    val depthZoom = 1f + (zoom - 1f) * FOREGROUND_ZOOM_DEPTH_RATIO
                    if (abs(depthZoom - 1f) > 0.001f) {
                        scale(scaleX = depthZoom, scaleY = depthZoom, pivot = center) {
                            drawDriftingPetalLayer(
                                petals = scene.petals,
                                scene = scene,
                                ambientSec = ambientSec,
                                parallaxOffset = parallaxOffset,
                                windX = windTracker.windX,
                                windY = windTracker.windY,
                                windSpeed = windTracker.speed,
                                enableHorizontalParallax = enableHorizontalParallax,
                            )
                        }
                    } else {
                        drawDriftingPetalLayer(
                            petals = scene.petals,
                            scene = scene,
                            ambientSec = ambientSec,
                            parallaxOffset = parallaxOffset,
                            windX = windTracker.windX,
                            windY = windTracker.windY,
                            windSpeed = windTracker.speed,
                            enableHorizontalParallax = enableHorizontalParallax,
                        )
                    }
                }
            },
    )
}

fun ExpressiveAccentColors.timeOfDayPair(timeOfDay: ReadingTimeOfDay): ExpressiveAccentPair =
    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> amber
        ReadingTimeOfDay.Day -> teal
        ReadingTimeOfDay.Dusk -> coral
        ReadingTimeOfDay.Night -> purple
    }

@Composable
@ReadOnlyComposable
fun rememberTimeOfDayPair(timeOfDay: ReadingTimeOfDay): ExpressiveAccentPair =
    MaterialTheme.accentColors.timeOfDayPair(timeOfDay)

fun buildBlossomPath(
    path: Path,
    center: Offset,
    outerRadius: Float,
    petalCount: Int = 5,
    innerRadiusRatio: Float = 0.20f,
    rotationRad: Float = (-PI / 2.0).toFloat(),
) {
    path.reset()
    val innerRadius = outerRadius * innerRadiusRatio
    val step = TWO_PI / petalCount
    val halfSpread = step * 0.56f
    for (i in 0 until petalCount) {
        appendPetalContour(
            path = path,
            center = center,
            innerRadius = innerRadius,
            outerRadius = outerRadius,
            angleRad = rotationRad + i * step,
            halfSpreadRad = halfSpread,
        )
    }
}

// endregion

// region 2. 时段氛围色板与图层规格定义

@Immutable
private data class HerbariumPalette(
    val timeOfDay: ReadingTimeOfDay,
    val sunbeamPrimary: Color,
    val sunbeamSecondary: Color,
    val veilTint: Color,
    val goboWarm: Color,
    val goboCool: Color,
    val etchingInk: Color,
    val etchingVein: Color,
    val etchingWash: Color,
    val etchingAccentWash: Color,
    val petalPrimaryLit: Color,
    val petalPrimaryShadow: Color,
    val petalSecondaryLit: Color,
    val petalSecondaryShadow: Color,
    val petalAccentLit: Color,
    val petalAccentShadow: Color,
    val petalRimHighlight: Color,
    val petalDropShadow: Color,
    val isDarkSurface: Boolean,
)

@Composable
private fun rememberHerbariumPalette(
    timeOfDay: ReadingTimeOfDay,
): HerbariumPalette {
    val accents = MaterialTheme.accentColors
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f

    return remember(timeOfDay, accents, colorScheme, isDark) {
        val coral = accents[ExpressiveAccent.Coral]
        val amber = accents[ExpressiveAccent.Amber]
        val teal = accents[ExpressiveAccent.Teal]
        val purple = accents[ExpressiveAccent.Purple]

        fun lightTone(pair: ExpressiveAccentPair): Color =
            if (isDark) lerp(pair.container, pair.onContainer, 0.42f)
            else lerp(pair.container, pair.onContainer, 0.24f)

        fun washTone(pair: ExpressiveAccentPair): Color =
            if (isDark) lerp(pair.container, pair.onContainer, 0.28f) else pair.container

        fun petalLitTone(pair: ExpressiveAccentPair): Color =
            if (isDark) lerp(pair.container, pair.onContainer, 0.48f)
            else lerp(pair.container, pair.onContainer, 0.38f)

        fun petalShadowTone(pair: ExpressiveAccentPair): Color =
            if (isDark) lerp(pair.container, colorScheme.surface, 0.18f)
            else lerp(pair.container, pair.onContainer, 0.58f)

        val coralLight = lightTone(coral)
        val amberLight = lightTone(amber)
        val tealLight = lightTone(teal)
        val purpleLight = lightTone(purple)

        val coralWash = washTone(coral)
        val amberWash = washTone(amber)
        val tealWash = washTone(teal)
        val purpleWash = washTone(purple)

        val sunPrimary: Color
        val sunSecondary: Color
        val veilTint: Color
        val goboWarm: Color
        val goboCool: Color
        val etchingInkBase: Color
        val etchingWashBase: Color
        val etchingAccentBase: Color
        val p1Lit: Color
        val p1Shadow: Color
        val p2Lit: Color
        val p2Shadow: Color
        val p3Lit: Color
        val p3Shadow: Color

        when (timeOfDay) {
            ReadingTimeOfDay.Dawn -> {
                // 朝・银杏：暖杏金黄为主调，辅以柔珊瑚晨光
                sunPrimary = amberLight
                sunSecondary = lerp(coralLight, amberLight, 0.45f)
                veilTint = lerp(amberLight, colorScheme.surfaceBright, 0.32f)
                goboWarm = amberLight
                goboCool = coralLight
                etchingInkBase = lerp(colorScheme.outline, amber.onContainer, 0.34f)
                etchingWashBase = amberWash
                etchingAccentBase = lerp(amberWash, coralWash, 0.35f)
                p1Lit = petalLitTone(amber)
                p1Shadow = petalShadowTone(amber)
                p2Lit = lerp(petalLitTone(amber), petalLitTone(coral), 0.32f)
                p2Shadow = lerp(petalShadowTone(amber), petalShadowTone(coral), 0.28f)
                p3Lit = lerp(petalLitTone(amber), colorScheme.surfaceBright, 0.18f)
                p3Shadow = petalShadowTone(amber)
            }
            ReadingTimeOfDay.Day -> {
                // 昼・笹竹：青翠林荫与温润日光交融
                sunPrimary = lerp(amberLight, colorScheme.primaryContainer, 0.34f)
                sunSecondary = lerp(tealLight, amberLight, 0.46f)
                veilTint = lerp(amberLight, colorScheme.surfaceBright, 0.40f)
                goboWarm = amberLight
                goboCool = tealLight
                etchingInkBase = lerp(colorScheme.outline, teal.onContainer, 0.30f)
                etchingWashBase = tealWash
                etchingAccentBase = lerp(tealWash, amberWash, 0.25f)
                p1Lit = petalLitTone(teal)
                p1Shadow = petalShadowTone(teal)
                p2Lit = lerp(petalLitTone(teal), petalLitTone(amber), 0.26f)
                p2Shadow = petalShadowTone(teal)
                p3Lit = lerp(petalLitTone(teal), colorScheme.primaryContainer, 0.32f)
                p3Shadow = petalShadowTone(teal)
            }
            ReadingTimeOfDay.Dusk -> {
                // 夕・红叶：放学后晚霞绯红与琥珀斜阳
                sunPrimary = lerp(coralLight, amberLight, 0.42f)
                sunSecondary = lerp(purpleLight, coralLight, 0.55f)
                veilTint = lerp(coralLight, amberLight, 0.50f)
                goboWarm = coralLight
                goboCool = purpleLight
                etchingInkBase = lerp(colorScheme.outline, coral.onContainer, 0.36f)
                etchingWashBase = coralWash
                etchingAccentBase = amberWash
                p1Lit = petalLitTone(coral)
                p1Shadow = petalShadowTone(coral)
                p2Lit = lerp(petalLitTone(coral), petalLitTone(amber), 0.34f)
                p2Shadow = petalShadowTone(amber)
                p3Lit = lerp(petalLitTone(coral), petalLitTone(purple), 0.24f)
                p3Shadow = petalShadowTone(coral)
            }
            ReadingTimeOfDay.Night -> {
                // 夜・桔梗：幽静星紫与微暖月影
                sunPrimary = lerp(purpleLight, colorScheme.primaryContainer, 0.32f)
                sunSecondary = lerp(amberLight, purpleLight, 0.58f)
                veilTint = lerp(purpleLight, colorScheme.surfaceBright, 0.22f)
                goboWarm = amberLight
                goboCool = purpleLight
                etchingInkBase = lerp(colorScheme.outline, purple.onContainer, 0.34f)
                etchingWashBase = purpleWash
                etchingAccentBase = lerp(purpleWash, colorScheme.primaryContainer, 0.35f)
                p1Lit = petalLitTone(purple)
                p1Shadow = petalShadowTone(purple)
                p2Lit = lerp(petalLitTone(purple), colorScheme.primary, 0.24f)
                p2Shadow = petalShadowTone(purple)
                p3Lit = lerp(petalLitTone(purple), petalLitTone(coral), 0.28f)
                p3Shadow = petalShadowTone(purple)
            }
        }

        HerbariumPalette(
            timeOfDay = timeOfDay,
            sunbeamPrimary = sunPrimary,
            sunbeamSecondary = sunSecondary,
            veilTint = veilTint,
            goboWarm = goboWarm,
            goboCool = goboCool,
            etchingInk = etchingInkBase.copy(alpha = if (isDark) 0.22f else 0.17f),
            etchingVein = etchingInkBase.copy(alpha = if (isDark) 0.14f else 0.11f),
            etchingWash = etchingWashBase.copy(alpha = if (isDark) 0.085f else 0.115f),
            etchingAccentWash = etchingAccentBase.copy(alpha = if (isDark) 0.11f else 0.145f),
            petalPrimaryLit = p1Lit,
            petalPrimaryShadow = p1Shadow,
            petalSecondaryLit = p2Lit,
            petalSecondaryShadow = p2Shadow,
            petalAccentLit = p3Lit,
            petalAccentShadow = p3Shadow,
            petalRimHighlight = colorScheme.surfaceBright,
            petalDropShadow = lerp(colorScheme.scrim, colorScheme.onSurface, 0.25f)
                .copy(alpha = if (isDark) 0.22f else 0.12f),
            isDarkSurface = isDark,
        )
    }
}

@Immutable
private data class WindowLightShaftSpec(
    val centerXRatio: Float,
    val centerYRatio: Float,
    val widthRatio: Float,
    val angleOffsetDeg: Float,
    val driftDp: Float,
    val breathPeriodSec: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val alphaWeight: Float,
    val useSecondaryTint: Boolean,
)

@Immutable
private data class DappledSpotSpec(
    val xRatio: Float,
    val yRatio: Float,
    val radiusRatio: Float,
    val scaleX: Float,
    val scaleY: Float,
    val angleDeg: Float,
    val driftDp: Float,
    val breathPeriodSec: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val isWarm: Boolean,
)

@Immutable
private data class EtchingSprigSpec(
    val slotIndex: Int,
    val anchorXRatio: Float,
    val anchorYRatio: Float,
    val scaleDp: Float,
    val mirrorHorizontal: Boolean,
    val baseRotationDeg: Float,
    val swayAmplitudeDeg: Float,
    val swayPeriodSec: Float,
    val parallaxFactor: Float,
    val phase: Float,
)

@Immutable
private data class DriftingPetalSpec(
    val variantIndex: Int,
    val xRatio: Float,
    val yRatio: Float,
    val radiusDp: Float,
    val fallSpeedDpPerSec: Float,
    val glideDriftDpPerSec: Float,
    val parallaxFactor: Float,
    val pendulumAmpDp: Float,
    val pendulumFreq: Float,
    val tumbleFreq: Float,
    val baseTiltRad: Float,
    val phase: Float,
    val tintSlot: Int,
    val isNearMacro: Boolean = false,
)

private val BACKDROP_LIGHT_SHAFTS = listOf(
    WindowLightShaftSpec(
        centerXRatio = 0.24f,
        centerYRatio = 0.36f,
        widthRatio = 0.25f,
        angleOffsetDeg = 0f,
        driftDp = 12f,
        breathPeriodSec = 20f,
        parallaxFactor = 0.08f,
        phase = 0.2f,
        alphaWeight = 1.0f,
        useSecondaryTint = false,
    ),
    WindowLightShaftSpec(
        centerXRatio = 0.56f,
        centerYRatio = 0.48f,
        widthRatio = 0.16f,
        angleOffsetDeg = 1.2f,
        driftDp = 10f,
        breathPeriodSec = 24f,
        parallaxFactor = 0.10f,
        phase = 1.9f,
        alphaWeight = 0.86f,
        useSecondaryTint = true,
    ),
    WindowLightShaftSpec(
        centerXRatio = 0.86f,
        centerYRatio = 0.62f,
        widthRatio = 0.23f,
        angleOffsetDeg = -1.0f,
        driftDp = 14f,
        breathPeriodSec = 22f,
        parallaxFactor = 0.09f,
        phase = 3.7f,
        alphaWeight = 0.94f,
        useSecondaryTint = false,
    ),
)

private val FOREGROUND_VEIL_SHAFTS = listOf(
    WindowLightShaftSpec(
        centerXRatio = 0.28f,
        centerYRatio = 0.34f,
        widthRatio = 0.24f,
        angleOffsetDeg = 0f,
        driftDp = 12f,
        breathPeriodSec = 20f,
        parallaxFactor = 0.08f,
        phase = 0.2f,
        alphaWeight = 1.0f,
        useSecondaryTint = false,
    ),
    WindowLightShaftSpec(
        centerXRatio = 0.80f,
        centerYRatio = 0.56f,
        widthRatio = 0.20f,
        angleOffsetDeg = -0.8f,
        driftDp = 13f,
        breathPeriodSec = 22f,
        parallaxFactor = 0.09f,
        phase = 3.7f,
        alphaWeight = 0.82f,
        useSecondaryTint = false,
    ),
)

private val DAPPLED_SPOT_SPECS = listOf(
    DappledSpotSpec(0.88f, 0.22f, 0.34f, 1.32f, 0.72f, 24f, 8f, 18f, 0.18f, 0.9f, isWarm = true),
    DappledSpotSpec(0.12f, 0.56f, 0.30f, 1.24f, 0.78f, 32f, 7f, 21f, 0.16f, 3.2f, isWarm = false),
    DappledSpotSpec(0.76f, 0.86f, 0.34f, 1.28f, 0.74f, 26f, 9f, 24f, 0.14f, 4.8f, isWarm = true),
)

private val ETCHING_SPRIG_SPECS = listOf(
    EtchingSprigSpec(
        slotIndex = 0,
        anchorXRatio = 1.03f,
        anchorYRatio = 0.24f,
        scaleDp = 158f,
        mirrorHorizontal = true,
        baseRotationDeg = 14f,
        swayAmplitudeDeg = 2.1f,
        swayPeriodSec = 13f,
        parallaxFactor = 0.38f,
        phase = 0.3f,
    ),
    EtchingSprigSpec(
        slotIndex = 1,
        anchorXRatio = -0.03f,
        anchorYRatio = 0.58f,
        scaleDp = 152f,
        mirrorHorizontal = false,
        baseRotationDeg = -10f,
        swayAmplitudeDeg = 2.4f,
        swayPeriodSec = 15f,
        parallaxFactor = 0.44f,
        phase = 2.1f,
    ),
    EtchingSprigSpec(
        slotIndex = 2,
        anchorXRatio = 1.02f,
        anchorYRatio = 0.88f,
        scaleDp = 136f,
        mirrorHorizontal = true,
        baseRotationDeg = -18f,
        swayAmplitudeDeg = 1.9f,
        swayPeriodSec = 12f,
        parallaxFactor = 0.41f,
        phase = 4.0f,
    ),
)

/**
 * 5 片清晰中近景飘叶/花瓣 + 2 片贴边近景大叶，Y 轴均匀错落覆盖全屏。
 */
private val DRIFTING_PETAL_SPECS = listOf(
    DriftingPetalSpec(
        variantIndex = 0,
        xRatio = 0.88f,
        yRatio = 0.10f,
        radiusDp = 21f,
        fallSpeedDpPerSec = 9.2f,
        glideDriftDpPerSec = -2.2f,
        parallaxFactor = 1.18f,
        pendulumAmpDp = 22f,
        pendulumFreq = 0.62f,
        tumbleFreq = 0.86f,
        baseTiltRad = -0.45f,
        phase = 0.4f,
        tintSlot = 0,
    ),
    DriftingPetalSpec(
        variantIndex = 1,
        xRatio = 0.10f,
        yRatio = 0.27f,
        radiusDp = 23.5f,
        fallSpeedDpPerSec = 7.8f,
        glideDriftDpPerSec = 1.9f,
        parallaxFactor = 1.28f,
        pendulumAmpDp = 24f,
        pendulumFreq = 0.52f,
        tumbleFreq = 0.72f,
        baseTiltRad = 0.58f,
        phase = 1.9f,
        tintSlot = 1,
    ),
    DriftingPetalSpec(
        variantIndex = 2,
        xRatio = 0.78f,
        yRatio = 0.44f,
        radiusDp = 19f,
        fallSpeedDpPerSec = 10.4f,
        glideDriftDpPerSec = -1.7f,
        parallaxFactor = 1.12f,
        pendulumAmpDp = 18f,
        pendulumFreq = 0.70f,
        tumbleFreq = 0.94f,
        baseTiltRad = -0.28f,
        phase = 3.1f,
        tintSlot = 2,
    ),
    DriftingPetalSpec(
        variantIndex = 0,
        xRatio = 0.22f,
        yRatio = 0.64f,
        radiusDp = 20f,
        fallSpeedDpPerSec = 8.6f,
        glideDriftDpPerSec = 2.0f,
        parallaxFactor = 1.24f,
        pendulumAmpDp = 21f,
        pendulumFreq = 0.58f,
        tumbleFreq = 0.80f,
        baseTiltRad = 0.34f,
        phase = 4.6f,
        tintSlot = 0,
    ),
    DriftingPetalSpec(
        variantIndex = 1,
        xRatio = 0.86f,
        yRatio = 0.84f,
        radiusDp = 22f,
        fallSpeedDpPerSec = 8.2f,
        glideDriftDpPerSec = -2.1f,
        parallaxFactor = 1.34f,
        pendulumAmpDp = 20f,
        pendulumFreq = 0.55f,
        tumbleFreq = 0.76f,
        baseTiltRad = -0.52f,
        phase = 5.7f,
        tintSlot = 1,
    ),
    DriftingPetalSpec(
        variantIndex = 1,
        xRatio = 0.96f,
        yRatio = 0.34f,
        radiusDp = 36f,
        fallSpeedDpPerSec = 11.2f,
        glideDriftDpPerSec = -1.2f,
        parallaxFactor = 1.66f,
        pendulumAmpDp = 16f,
        pendulumFreq = 0.42f,
        tumbleFreq = 0.54f,
        baseTiltRad = -0.62f,
        phase = 2.4f,
        tintSlot = 0,
        isNearMacro = true,
    ),
    DriftingPetalSpec(
        variantIndex = 0,
        xRatio = 0.03f,
        yRatio = 0.76f,
        radiusDp = 34f,
        fallSpeedDpPerSec = 10.0f,
        glideDriftDpPerSec = 1.1f,
        parallaxFactor = 1.58f,
        pendulumAmpDp = 15f,
        pendulumFreq = 0.46f,
        tumbleFreq = 0.58f,
        baseTiltRad = 0.48f,
        phase = 5.1f,
        tintSlot = 2,
        isNearMacro = true,
    ),
)

// endregion

// region 3. 缓存场景构建与 Draw 阶段零分配渲染

private class CachedWindowLightShaft(
    val centerX: Float,
    val centerY: Float,
    val halfWidthPx: Float,
    val halfLengthPx: Float,
    val angleDeg: Float,
    val driftPx: Float,
    val breathFreq: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val brush: Brush,
)

private class CachedLightPatch(
    val baseX: Float,
    val baseY: Float,
    val radiusPx: Float,
    val scaleX: Float,
    val scaleY: Float,
    val angleDeg: Float,
    val driftPx: Float,
    val breathFreq: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val brush: Brush,
)

private class CachedEtchingSprig(
    val spec: EtchingSprigSpec,
    val anchorX: Float,
    val roamAnchorX: Float,
    val anchorY: Float,
    val bitmap: ImageBitmap,
    val drawOffset: Offset,
)

private class CachedBackdropScene(
    val width: Float,
    val height: Float,
    val wrapWidth: Float,
    val wrapHeight: Float,
    val horizontalMarginPx: Float,
    val topMarginPx: Float,
    val spotWindShiftPx: Float,
    val lightShafts: List<CachedWindowLightShaft>,
    val dappledSpots: List<CachedLightPatch>,
    val etchingSprigs: List<CachedEtchingSprig>,
)

private class CachedDriftingPetal(
    val spec: DriftingPetalSpec,
    val baseX: Float,
    val initialY: Float,
    val macroInitialX: Float,
    val macroInitialY: Float,
    val fallSpeedPx: Float,
    val glideDriftPx: Float,
    val pendulumAmpPx: Float,
    val windLagPx: Float,
    val shadowOffsetX: Float,
    val shadowOffsetY: Float,
    val drawOffset: Offset,
    val litBitmap: ImageBitmap,
    val shadowBitmap: ImageBitmap,
    val dropShadowBitmap: ImageBitmap,
)

private class CachedForegroundScene(
    val width: Float,
    val height: Float,
    val wrapWidth: Float,
    val wrapHeight: Float,
    val horizontalMarginPx: Float,
    val topMarginPx: Float,
    val macroWrapWidth: Float,
    val macroWrapHeight: Float,
    val macroHorizontalMarginPx: Float,
    val macroTopMarginPx: Float,
    val shadowWindShiftPx: Float,
    val atmosphericVeilShafts: List<CachedWindowLightShaft>,
    val petals: List<CachedDriftingPetal>,
)

/**
 * 有向 2D 惯性风场追踪器：将画布平移增量转化为带方向与指数衰减的气流矢量，
 * 在 Draw 阶段零对象分配，并在跨时段切回时自动抑制瞬态风速爆冲。
 */
internal class AtmosphereWindTracker {
    private var hasLastSample = false
    private var lastOffset = Offset.Zero
    private var lastAmbientSec = 0f

    var windX: Float = 0f
        private set
    var windY: Float = 0f
        private set
    var speed: Float = 0f
        private set

    fun sample(ambientSec: Float, parallaxOffset: Offset) {
        if (!hasLastSample) {
            hasLastSample = true
            lastOffset = parallaxOffset
            lastAmbientSec = ambientSec
            return
        }
        val rawDt = ambientSec - lastAmbientSec
        if (rawDt <= 0f) return
        if (rawDt > WIND_DISCONTINUITY_DT_SEC) {
            lastOffset = parallaxOffset
            lastAmbientSec = ambientSec
            windX = 0f
            windY = 0f
            speed = 0f
            return
        }
        val dt = rawDt.coerceAtLeast(0.008f)
        val dx = parallaxOffset.x - lastOffset.x
        val dy = parallaxOffset.y - lastOffset.y
        val decay = exp(-dt * WIND_DECAY_RATE)

        val nextX = (windX * decay - dx * WIND_IMPULSE_GAIN)
            .coerceIn(-MAX_WIND_COMPONENT, MAX_WIND_COMPONENT)
        val nextY = (windY * decay - dy * WIND_IMPULSE_GAIN)
            .coerceIn(-MAX_WIND_COMPONENT, MAX_WIND_COMPONENT)

        windX = nextX
        windY = nextY
        speed = hypot(nextX, nextY).coerceAtMost(MAX_WIND_SPEED)
        lastOffset = parallaxOffset
        lastAmbientSec = ambientSec
    }
}

internal fun projectWindowLightShift(
    parallaxOffset: Offset,
    enableHorizontalParallax: Boolean,
): Float = if (enableHorizontalParallax) {
    parallaxOffset.x * WINDOW_LIGHT_NORMAL_X + parallaxOffset.y * WINDOW_LIGHT_NORMAL_Y
} else {
    parallaxOffset.y
}

private fun buildWindowLightShafts(
    specs: List<WindowLightShaftSpec>,
    width: Float,
    height: Float,
    density: Float,
    primaryTint: Color,
    secondaryTint: Color,
    basePeakAlpha: Float,
): List<CachedWindowLightShaft> {
    val diagonal = hypot(width, height)
    val halfLengthPx = diagonal * 0.72f
    return specs.map { spec ->
        val tint = if (spec.useSecondaryTint) secondaryTint else primaryTint
        val halfWidthPx = width * spec.widthRatio * 0.5f
        val peakAlpha = basePeakAlpha * spec.alphaWeight
        CachedWindowLightShaft(
            centerX = width * spec.centerXRatio,
            centerY = height * spec.centerYRatio,
            halfWidthPx = halfWidthPx,
            halfLengthPx = halfLengthPx,
            angleDeg = WINDOW_LIGHT_ANGLE_DEG + spec.angleOffsetDeg,
            driftPx = spec.driftDp * density,
            breathFreq = TWO_PI / spec.breathPeriodSec,
            parallaxFactor = spec.parallaxFactor,
            phase = spec.phase,
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.20f to tint.copy(alpha = peakAlpha * 0.68f),
                    0.50f to tint.copy(alpha = peakAlpha),
                    0.80f to tint.copy(alpha = peakAlpha * 0.68f),
                    1.00f to Color.Transparent,
                ),
                start = Offset(-halfWidthPx, 0f),
                end = Offset(halfWidthPx, 0f),
            ),
        )
    }
}

private fun buildCachedBackdropScene(
    width: Float,
    height: Float,
    density: Float,
    palette: HerbariumPalette,
    intensityScale: Float = 1f,
): CachedBackdropScene {
    val minDim = minOf(width, height)
    val wrapPaddingPx = maxOf(BACKDROP_WRAP_PADDING_DP * density, minDim * 0.92f)
    val wrapWidth = width + wrapPaddingPx
    val wrapHeight = height + wrapPaddingPx
    val horizontalMarginPx = wrapPaddingPx * 0.5f
    val topMarginPx = wrapPaddingPx * 0.5f

    val clampedScale = intensityScale.coerceIn(0.4f, 1.2f)
    val shaftPeakAlpha = (if (palette.isDarkSurface) 0.24f else 0.38f) * clampedScale
    val spotPeakAlpha = (if (palette.isDarkSurface) 0.16f else 0.24f) * clampedScale

    val lightShafts = buildWindowLightShafts(
        specs = BACKDROP_LIGHT_SHAFTS,
        width = width,
        height = height,
        density = density,
        primaryTint = palette.sunbeamPrimary,
        secondaryTint = palette.sunbeamSecondary,
        basePeakAlpha = shaftPeakAlpha,
    )

    val dappledSpots = DAPPLED_SPOT_SPECS.map { spec ->
        val tint = if (spec.isWarm) palette.goboWarm else palette.goboCool
        val radiusPx = minDim * spec.radiusRatio
        CachedLightPatch(
            baseX = width * spec.xRatio,
            baseY = wrapHeight * spec.yRatio,
            radiusPx = radiusPx,
            scaleX = spec.scaleX,
            scaleY = spec.scaleY,
            angleDeg = spec.angleDeg,
            driftPx = spec.driftDp * density,
            breathFreq = TWO_PI / spec.breathPeriodSec,
            parallaxFactor = spec.parallaxFactor,
            phase = spec.phase,
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to tint.copy(alpha = spotPeakAlpha),
                    0.48f to tint.copy(alpha = spotPeakAlpha * 0.48f),
                    1.00f to Color.Transparent,
                ),
                center = Offset.Zero,
                radius = radiusPx,
            ),
        )
    }

    val inkColor = palette.etchingInk.copy(alpha = palette.etchingInk.alpha * clampedScale)
    val veinColor = palette.etchingVein.copy(alpha = palette.etchingVein.alpha * clampedScale)
    val primaryWashColor = palette.etchingWash.copy(alpha = palette.etchingWash.alpha * clampedScale)
    val accentWashColor = palette.etchingAccentWash.copy(alpha = palette.etchingAccentWash.alpha * clampedScale)
    val stemStroke = Stroke(width = 1.1f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val outlineStroke = Stroke(width = 0.85f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val veinStroke = Stroke(width = 0.55f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val rasterDensity = Density(density)

    val etchingSprigs = ETCHING_SPRIG_SPECS.map { spec ->
        val scalePx = spec.scaleDp * density
        val stemPath = Path()
        val primaryWashPath = Path()
        val accentWashPath = Path()
        val outlinePath = Path()
        val veinPath = Path()
        val accentDots = mutableListOf<Pair<Offset, Float>>()

        buildSeasonalSprigGeometry(
            timeOfDay = palette.timeOfDay,
            slotIndex = spec.slotIndex,
            scalePx = scalePx,
            stemPath = stemPath,
            primaryWashPath = primaryWashPath,
            accentWashPath = accentWashPath,
            outlinePath = outlinePath,
            veinPath = veinPath,
            accentDots = accentDots,
        )

        val (sprigBitmap, drawOffset) = rasterizeEtchingSprig(
            density = rasterDensity,
            padPx = 4f * density,
            stemPath = stemPath,
            primaryWashPath = primaryWashPath,
            accentWashPath = accentWashPath,
            outlinePath = outlinePath,
            veinPath = veinPath,
            accentDots = accentDots,
            inkColor = inkColor,
            veinColor = veinColor,
            primaryWashColor = primaryWashColor,
            accentWashColor = accentWashColor,
            stemStroke = stemStroke,
            outlineStroke = outlineStroke,
            veinStroke = veinStroke,
        )

        val roamXRatio = ROAM_ETCHING_X_RATIOS[spec.slotIndex % ROAM_ETCHING_X_RATIOS.size]
        CachedEtchingSprig(
            spec = spec,
            anchorX = width * spec.anchorXRatio,
            roamAnchorX = wrapWidth * roamXRatio,
            anchorY = wrapHeight * spec.anchorYRatio,
            bitmap = sprigBitmap,
            drawOffset = drawOffset,
        )
    }

    return CachedBackdropScene(
        width = width,
        height = height,
        wrapWidth = wrapWidth,
        wrapHeight = wrapHeight,
        horizontalMarginPx = horizontalMarginPx,
        topMarginPx = topMarginPx,
        spotWindShiftPx = 7f * density,
        lightShafts = lightShafts,
        dappledSpots = dappledSpots,
        etchingSprigs = etchingSprigs,
    )
}

private fun buildCachedForegroundScene(
    width: Float,
    height: Float,
    density: Float,
    palette: HerbariumPalette,
    veilAlphaScale: Float = 1f,
    petalAlphaScale: Float = 1f,
): CachedForegroundScene {
    val wrapHeight = height + PETAL_WRAP_PADDING_DP * density
    val horizontalMarginPx = PETAL_HORIZONTAL_MARGIN_DP * density
    val wrapWidth = width + horizontalMarginPx * 2f
    val topMarginPx = PETAL_TOP_MARGIN_DP * density
    val macroHorizontalMarginPx = MACRO_HORIZONTAL_MARGIN_DP * density
    val macroTopMarginPx = MACRO_TOP_MARGIN_DP * density
    val macroWrapWidth = width * MACRO_WRAP_WIDTH_MULTIPLIER + macroHorizontalMarginPx * 2f
    val macroWrapHeight = height * MACRO_WRAP_HEIGHT_MULTIPLIER + macroTopMarginPx * 2f

    val veilPeakAlpha = (if (palette.isDarkSurface) 0.055f else 0.075f) * veilAlphaScale.coerceIn(0f, 1.2f)
    val clampedPetalScale = petalAlphaScale.coerceIn(0f, 1.2f)
    val atmosphericVeilShafts = buildWindowLightShafts(
        specs = FOREGROUND_VEIL_SHAFTS,
        width = width,
        height = height,
        density = density,
        primaryTint = palette.veilTint,
        secondaryTint = palette.sunbeamSecondary,
        basePeakAlpha = veilPeakAlpha,
    )

    val rasterDensity = Density(density)
    val petals = DRIFTING_PETAL_SPECS.map { spec ->
        val (litBase, shadowBase) = when (spec.tintSlot) {
            0 -> palette.petalPrimaryLit to palette.petalPrimaryShadow
            1 -> palette.petalSecondaryLit to palette.petalSecondaryShadow
            else -> palette.petalAccentLit to palette.petalAccentShadow
        }
        val radiusPx = spec.radiusDp * density
        val petalPath = Path()
        val veinPath = Path()
        buildSeasonalDriftGeometry(
            timeOfDay = palette.timeOfDay,
            variantIndex = spec.variantIndex,
            petalPath = petalPath,
            veinPath = veinPath,
            radiusPx = radiusPx,
        )

        val tipTranslucent = lerp(litBase, palette.petalRimHighlight, 0.36f)
        val shadowTip = lerp(shadowBase, litBase, 0.24f)

        val litStartAlpha = (if (spec.isNearMacro) 0.48f else 0.76f) * clampedPetalScale
        val litMidAlpha = (if (spec.isNearMacro) 0.32f else 0.58f) * clampedPetalScale
        val litEndAlpha = (if (spec.isNearMacro) 0.16f else 0.38f) * clampedPetalScale
        val shadowStartAlpha = (if (spec.isNearMacro) 0.38f else 0.62f) * clampedPetalScale
        val shadowEndAlpha = (if (spec.isNearMacro) 0.16f else 0.34f) * clampedPetalScale

        val shadowOffsetX = (if (spec.isNearMacro) -4.2f else -2.4f) * density
        val shadowOffsetY = (if (spec.isNearMacro) 7.4f else 4.4f) * density

        val litBrush = Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to litBase.copy(alpha = litStartAlpha),
                0.56f to lerp(litBase, tipTranslucent, 0.42f).copy(alpha = litMidAlpha),
                1.00f to tipTranslucent.copy(alpha = litEndAlpha),
            ),
            start = Offset(-radiusPx * 0.4f, -radiusPx * 0.4f),
            end = Offset(radiusPx, radiusPx * 0.5f),
        )
        val shadowBrush = Brush.linearGradient(
            colorStops = arrayOf(
                0.00f to shadowBase.copy(alpha = shadowStartAlpha),
                1.00f to shadowTip.copy(alpha = shadowEndAlpha),
            ),
            start = Offset(-radiusPx * 0.4f, -radiusPx * 0.4f),
            end = Offset(radiusPx, radiusPx * 0.5f),
        )
        val dropShadowColor = palette.petalDropShadow.copy(
            alpha = palette.petalDropShadow.alpha * (if (spec.isNearMacro) 0.75f else 1.0f) * clampedPetalScale,
        )
        val rimColor = palette.petalRimHighlight.copy(
            alpha = (if (palette.isDarkSurface) 0.34f else 0.48f) * (if (spec.isNearMacro) 0.72f else 1.0f) * clampedPetalScale,
        )
        val rimStroke = Stroke(width = 0.75f * density, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val veinColor = palette.petalRimHighlight.copy(
            alpha = (if (palette.isDarkSurface) 0.30f else 0.42f) * (if (spec.isNearMacro) 0.65f else 1.0f) * clampedPetalScale,
        )
        val veinStroke = Stroke(width = 0.65f * density, cap = StrokeCap.Round)

        val rasterized = rasterizePetalSprites(
            density = rasterDensity,
            padPx = 3f * density,
            petalPath = petalPath,
            veinPath = veinPath,
            litBrush = litBrush,
            shadowBrush = shadowBrush,
            dropShadowColor = dropShadowColor,
            rimColor = rimColor,
            rimStroke = rimStroke,
            veinColor = veinColor,
            veinStroke = veinStroke,
        )

        CachedDriftingPetal(
            spec = spec,
            baseX = width * spec.xRatio,
            initialY = wrapHeight * spec.yRatio,
            macroInitialX = macroWrapWidth * spec.xRatio,
            macroInitialY = macroWrapHeight * spec.yRatio,
            fallSpeedPx = spec.fallSpeedDpPerSec * density,
            glideDriftPx = spec.glideDriftDpPerSec * density,
            pendulumAmpPx = spec.pendulumAmpDp * density,
            windLagPx = (if (spec.isNearMacro) 22f else 15f) * density,
            shadowOffsetX = shadowOffsetX,
            shadowOffsetY = shadowOffsetY,
            drawOffset = rasterized.drawOffset,
            litBitmap = rasterized.litBitmap,
            shadowBitmap = rasterized.shadowBitmap,
            dropShadowBitmap = rasterized.dropShadowBitmap,
        )
    }

    return CachedForegroundScene(
        width = width,
        height = height,
        wrapWidth = wrapWidth,
        wrapHeight = wrapHeight,
        horizontalMarginPx = horizontalMarginPx,
        topMarginPx = topMarginPx,
        macroWrapWidth = macroWrapWidth,
        macroWrapHeight = macroWrapHeight,
        macroHorizontalMarginPx = macroHorizontalMarginPx,
        macroTopMarginPx = macroTopMarginPx,
        shadowWindShiftPx = 2.6f * density,
        atmosphericVeilShafts = atmosphericVeilShafts,
        petals = petals,
    )
}

private fun DrawScope.drawWindowLightShafts(
    shafts: List<CachedWindowLightShaft>,
    ambientSec: Float,
    parallaxOffset: Offset,
    windX: Float,
    enableHorizontalParallax: Boolean,
    parallaxScale: Float,
) {
    val lateralMargin = size.width * 0.28f + size.height * 0.28f
    val lateralSpan = size.width + lateralMargin * 2f
    val effectiveShift = projectWindowLightShift(
        parallaxOffset = parallaxOffset,
        enableHorizontalParallax = enableHorizontalParallax,
    ) * parallaxScale
    val windTiltDeg = if (enableHorizontalParallax) windX * 1.15f else 0f

    for (shaft in shafts) {
        val breathWave = sin(ambientSec * shaft.breathFreq + shaft.phase)
        val driftWave = cos(ambientSec * shaft.breathFreq * 0.68f + shaft.phase)
        val x = wrapCoordinate(
            value = shaft.centerX + driftWave * shaft.driftPx - effectiveShift * shaft.parallaxFactor + lateralMargin,
            span = lateralSpan,
        ) - lateralMargin
        val alphaMod = 0.88f + 0.12f * breathWave

        withTransform({
            translate(left = x, top = shaft.centerY)
            rotate(degrees = shaft.angleDeg + driftWave * 0.8f + windTiltDeg, pivot = Offset.Zero)
        }) {
            drawRect(
                brush = shaft.brush,
                topLeft = Offset(-shaft.halfWidthPx, -shaft.halfLengthPx),
                size = Size(shaft.halfWidthPx * 2f, shaft.halfLengthPx * 2f),
                alpha = alphaMod,
            )
        }
    }
}

private fun DrawScope.drawDappledSpots(
    spots: List<CachedLightPatch>,
    ambientSec: Float,
    parallaxOffset: Offset,
    windX: Float,
    windY: Float,
    wrapWidth: Float,
    wrapHeight: Float,
    spotWindShiftPx: Float,
    enableHorizontalParallax: Boolean,
) {
    val halfExtraX = (wrapWidth - size.width) * 0.5f
    val halfExtraY = (wrapHeight - size.height) * 0.5f
    val windShiftX = if (enableHorizontalParallax) windX * spotWindShiftPx else 0f
    val windShiftY = windY * spotWindShiftPx * 0.5f
    for (patch in spots) {
        val breathWave = sin(ambientSec * patch.breathFreq + patch.phase)
        val driftWave = cos(ambientSec * patch.breathFreq * 0.72f + patch.phase)
        val x = if (enableHorizontalParallax) {
            wrapCoordinate(
                value = patch.baseX + halfExtraX - parallaxOffset.x * patch.parallaxFactor +
                    driftWave * patch.driftPx + windShiftX,
                span = wrapWidth,
            ) - halfExtraX
        } else {
            patch.baseX + driftWave * patch.driftPx
        }
        val y = wrapCoordinate(
            value = patch.baseY - parallaxOffset.y * patch.parallaxFactor +
                breathWave * patch.driftPx * 0.65f + windShiftY,
            span = wrapHeight,
        ) - halfExtraY
        val alphaMod = 0.84f + 0.16f * breathWave

        withTransform({
            translate(left = x, top = y)
            rotate(degrees = patch.angleDeg + driftWave * 1.6f + windX * 0.9f, pivot = Offset.Zero)
            scale(scaleX = patch.scaleX, scaleY = patch.scaleY, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = patch.brush,
                radius = patch.radiusPx,
                center = Offset.Zero,
                alpha = alphaMod,
            )
        }
    }
}

private fun DrawScope.drawBotanicalEtchingLayer(
    sprigs: List<CachedEtchingSprig>,
    scene: CachedBackdropScene,
    ambientSec: Float,
    parallaxOffset: Offset,
    windX: Float,
    windY: Float,
    windSpeed: Float,
    enableHorizontalParallax: Boolean,
) {
    for (sprig in sprigs) {
        val spec = sprig.spec
        val y = wrapCoordinate(
            value = sprig.anchorY - parallaxOffset.y * spec.parallaxFactor,
            span = scene.wrapHeight,
        ) - scene.topMarginPx
        val x = if (enableHorizontalParallax) {
            wrapCoordinate(
                value = sprig.roamAnchorX - parallaxOffset.x * spec.parallaxFactor,
                span = scene.wrapWidth,
            ) - scene.horizontalMarginPx
        } else {
            sprig.anchorX
        }
        val swayFreq = TWO_PI / spec.swayPeriodSec
        val mirrorScaleX = if (spec.mirrorHorizontal) -1f else 1f
        val directionalWindBend = if (enableHorizontalParallax) {
            (-windX * 3.8f + windY * 1.5f) * mirrorScaleX
        } else {
            windY * 1.8f * mirrorScaleX
        }
        val breezeAngle = sin(ambientSec * swayFreq + spec.phase) * spec.swayAmplitudeDeg +
            cos(ambientSec * swayFreq * 1.7f + spec.phase) * (0.45f + windSpeed * 1.0f) +
            directionalWindBend
        val zoneAlpha = if (enableHorizontalParallax) {
            computeRadialSafeZoneAlpha(
                x = x,
                y = y,
                width = scene.width,
                height = scene.height,
                centerAlpha = ETCHING_2D_CENTER_ALPHA,
            )
        } else {
            1f
        }

        withTransform({
            translate(left = x, top = y)
            scale(scaleX = mirrorScaleX, scaleY = 1f, pivot = Offset.Zero)
            rotate(degrees = spec.baseRotationDeg + breezeAngle, pivot = Offset.Zero)
        }) {
            drawImage(
                image = sprig.bitmap,
                topLeft = sprig.drawOffset,
                alpha = zoneAlpha,
            )
        }
    }
}

private fun DrawScope.drawDriftingPetalLayer(
    petals: List<CachedDriftingPetal>,
    scene: CachedForegroundScene,
    ambientSec: Float,
    parallaxOffset: Offset,
    windX: Float,
    windY: Float,
    windSpeed: Float,
    enableHorizontalParallax: Boolean,
) {
    val combinedDrive = if (enableHorizontalParallax) {
        parallaxOffset.x * 0.72f + parallaxOffset.y * 0.72f
    } else {
        parallaxOffset.y
    }
    for (petal in petals) {
        val spec = petal.spec
        val pendulumPhase = ambientSec * spec.pendulumFreq + combinedDrive * 0.0018f + spec.phase
        val pendulumSin = sin(pendulumPhase)
        val pendulumCos = cos(pendulumPhase)

        val liftOffsetY = -abs(pendulumSin) * petal.pendulumAmpPx * 0.16f
        val swayOffsetX = pendulumSin * petal.pendulumAmpPx * (1f + windSpeed * 0.28f)
        val windDriftX = if (enableHorizontalParallax) windX * petal.windLagPx else 0f
        val windDriftY = windY * petal.windLagPx * 0.45f

        val x: Float
        val y: Float
        if (spec.isNearMacro) {
            if (enableHorizontalParallax) {
                val macroFactor = spec.parallaxFactor * MACRO_2D_PARALLAX_SCALE
                x = wrapCoordinate(
                    value = petal.macroInitialX + ambientSec * petal.glideDriftPx * 0.75f +
                        swayOffsetX * 0.55f - parallaxOffset.x * macroFactor + windDriftX * 1.25f,
                    span = scene.macroWrapWidth,
                ) - scene.macroHorizontalMarginPx
                y = wrapCoordinate(
                    value = petal.macroInitialY + ambientSec * petal.fallSpeedPx * 0.85f +
                        liftOffsetY - parallaxOffset.y * macroFactor + windDriftY * 1.15f,
                    span = scene.macroWrapHeight,
                ) - scene.macroTopMarginPx
            } else {
                x = petal.baseX + swayOffsetX * 0.55f
                y = wrapCoordinate(
                    value = petal.initialY + ambientSec * petal.fallSpeedPx -
                        parallaxOffset.y * spec.parallaxFactor + liftOffsetY,
                    span = scene.wrapHeight,
                ) - scene.topMarginPx
            }
        } else {
            val parallaxFactor = if (enableHorizontalParallax) {
                spec.parallaxFactor * PETAL_2D_PARALLAX_SCALE
            } else {
                spec.parallaxFactor
            }
            val xParallaxShift = if (enableHorizontalParallax) -parallaxOffset.x * parallaxFactor else 0f
            x = wrapCoordinate(
                value = petal.baseX + ambientSec * petal.glideDriftPx + swayOffsetX + xParallaxShift + windDriftX,
                span = scene.wrapWidth,
            ) - scene.horizontalMarginPx
            y = wrapCoordinate(
                value = petal.initialY + ambientSec * petal.fallSpeedPx -
                    parallaxOffset.y * parallaxFactor + liftOffsetY + windDriftY,
                span = scene.wrapHeight,
            ) - scene.topMarginPx
        }

        val tumblePhase = ambientSec * spec.tumbleFreq + combinedDrive * 0.0028f + windX * 0.42f + spec.phase
        val rawFacing = cos(tumblePhase)
        val isLitFace = rawFacing >= 0f
        val absFacing = abs(rawFacing)
        // 连续逼近零厚侧边再翻面，避免硬钳位引发的跨零镜像瞬跳；仅留极小下限防止奇异矩阵。
        val tumbleScaleY = when {
            absFacing >= EPSILON_TUMBLE_SCALE_Y -> rawFacing
            isLitFace -> EPSILON_TUMBLE_SCALE_Y
            else -> -EPSILON_TUMBLE_SCALE_Y
        }

        val windTiltRad = if (enableHorizontalParallax) {
            -windX * 0.34f + windY * 0.10f
        } else {
            windSpeed * 0.24f
        }
        val glideTiltDeg = (spec.baseTiltRad +
            pendulumCos * 0.44f +
            sin(pendulumPhase * 0.5f) * 0.18f +
            windTiltRad) * RAD_TO_DEG

        val zoneAlpha = when {
            spec.isNearMacro && !enableHorizontalParallax -> 1f
            enableHorizontalParallax -> computeRadialSafeZoneAlpha(
                x = x,
                y = y,
                width = scene.width,
                height = scene.height,
                centerAlpha = SAFE_ZONE_2D_CENTER_ALPHA,
            )
            else -> computeReadingSafeZoneAlpha(x = x, width = scene.width)
        }
        val faceBitmap = if (isLitFace) petal.litBitmap else petal.shadowBitmap
        val shadowAlpha = zoneAlpha * (0.18f + 0.82f * absFacing)
        val shadowWindX = if (enableHorizontalParallax) windX * scene.shadowWindShiftPx else 0f

        withTransform({
            translate(left = x + petal.shadowOffsetX + shadowWindX, top = y + petal.shadowOffsetY)
            rotate(degrees = glideTiltDeg, pivot = Offset.Zero)
            scale(scaleX = 0.96f, scaleY = tumbleScaleY * 0.96f, pivot = Offset.Zero)
        }) {
            drawImage(
                image = petal.dropShadowBitmap,
                topLeft = petal.drawOffset,
                alpha = shadowAlpha,
            )
        }

        withTransform({
            translate(left = x, top = y)
            rotate(degrees = glideTiltDeg, pivot = Offset.Zero)
            scale(scaleX = 1f, scaleY = tumbleScaleY, pivot = Offset.Zero)
        }) {
            drawImage(
                image = faceBitmap,
                topLeft = petal.drawOffset,
                alpha = zoneAlpha,
            )
        }
    }
}

private class RasterizedPetalSprites(
    val drawOffset: Offset,
    val litBitmap: ImageBitmap,
    val shadowBitmap: ImageBitmap,
    val dropShadowBitmap: ImageBitmap,
)

@Suppress("LongParameterList")
private fun rasterizeEtchingSprig(
    density: Density,
    padPx: Float,
    stemPath: Path,
    primaryWashPath: Path,
    accentWashPath: Path,
    outlinePath: Path,
    veinPath: Path,
    accentDots: List<Pair<Offset, Float>>,
    inkColor: Color,
    veinColor: Color,
    primaryWashColor: Color,
    accentWashColor: Color,
    stemStroke: Stroke,
    outlineStroke: Stroke,
    veinStroke: Stroke,
): Pair<ImageBitmap, Offset> {
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY

    fun includePath(path: Path) {
        if (path.isEmpty) return
        val b = path.getBounds()
        if (b.left < minX) minX = b.left
        if (b.top < minY) minY = b.top
        if (b.right > maxX) maxX = b.right
        if (b.bottom > maxY) maxY = b.bottom
    }

    includePath(stemPath)
    includePath(primaryWashPath)
    includePath(accentWashPath)
    includePath(outlinePath)
    includePath(veinPath)
    for ((dotCenter, dotRadius) in accentDots) {
        minX = minOf(minX, dotCenter.x - dotRadius)
        minY = minOf(minY, dotCenter.y - dotRadius)
        maxX = maxOf(maxX, dotCenter.x + dotRadius)
        maxY = maxOf(maxY, dotCenter.y + dotRadius)
    }

    val validMin = minX.isFinite() && minY.isFinite()
    val validMax = maxX.isFinite() && maxY.isFinite()
    if (!validMin || !validMax) {
        return ImageBitmap(1, 1) to Offset.Zero
    }

    val left = floor(minX - padPx)
    val top = floor(minY - padPx)
    val widthPx = ceil(maxX + padPx - left).toInt().coerceAtLeast(1)
    val heightPx = ceil(maxY + padPx - top).toInt().coerceAtLeast(1)
    val bitmap = ImageBitmap(widthPx, heightPx)
    val drawScope = CanvasDrawScope()
    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(bitmap),
        size = Size(widthPx.toFloat(), heightPx.toFloat()),
    ) {
        translate(left = -left, top = -top) {
            drawPath(path = primaryWashPath, color = primaryWashColor)
            drawPath(path = accentWashPath, color = accentWashColor)
            drawPath(path = stemPath, color = inkColor, style = stemStroke)
            drawPath(path = outlinePath, color = inkColor, style = outlineStroke)
            drawPath(path = veinPath, color = veinColor, style = veinStroke)
            for ((dotCenter, dotRadius) in accentDots) {
                drawCircle(color = inkColor, radius = dotRadius, center = dotCenter)
            }
        }
    }
    return bitmap to Offset(left, top)
}

@Suppress("LongParameterList")
private fun rasterizePetalSprites(
    density: Density,
    padPx: Float,
    petalPath: Path,
    veinPath: Path,
    litBrush: Brush,
    shadowBrush: Brush,
    dropShadowColor: Color,
    rimColor: Color,
    rimStroke: Stroke,
    veinColor: Color,
    veinStroke: Stroke,
): RasterizedPetalSprites {
    val pb = petalPath.getBounds()
    val vb = if (veinPath.isEmpty) pb else veinPath.getBounds()
    val minX = minOf(pb.left, vb.left)
    val minY = minOf(pb.top, vb.top)
    val maxX = maxOf(pb.right, vb.right)
    val maxY = maxOf(pb.bottom, vb.bottom)

    val left = floor(minX - padPx)
    val top = floor(minY - padPx)
    val widthPx = ceil(maxX + padPx - left).toInt().coerceAtLeast(1)
    val heightPx = ceil(maxY + padPx - top).toInt().coerceAtLeast(1)
    val canvasSize = Size(widthPx.toFloat(), heightPx.toFloat())
    val drawScope = CanvasDrawScope()

    fun bake(block: DrawScope.() -> Unit): ImageBitmap {
        val bitmap = ImageBitmap(widthPx, heightPx)
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(bitmap),
            size = canvasSize,
        ) {
            translate(left = -left, top = -top, block = block)
        }
        return bitmap
    }

    val litBitmap = bake {
        drawPath(path = petalPath, brush = litBrush)
        drawPath(path = petalPath, color = rimColor, style = rimStroke)
        drawPath(path = veinPath, color = veinColor, style = veinStroke)
    }
    val shadowBitmap = bake {
        drawPath(path = petalPath, brush = shadowBrush)
        drawPath(path = veinPath, color = veinColor, alpha = 0.55f, style = veinStroke)
    }
    val dropShadowBitmap = bake {
        drawPath(path = petalPath, color = dropShadowColor)
    }

    return RasterizedPetalSprites(
        drawOffset = Offset(left, top),
        litBitmap = litBitmap,
        shadowBitmap = shadowBitmap,
        dropShadowBitmap = dropShadowBitmap,
    )
}

// endregion

// region 4. 日式四时段植物矢量原语（银杏 / 笹竹 / 红叶 / 桔梗）与数学工具

private fun wrapCoordinate(value: Float, span: Float): Float {
    val wrapped = value % span
    return if (wrapped < 0f) wrapped + span else wrapped
}

private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun computeReadingSafeZoneAlpha(x: Float, width: Float): Float {
    if (width <= 1f) return 1f
    val nx = (x / width).coerceIn(0f, 1f)
    val distFromCenter = abs(nx - 0.5f) * 2f
    val smooth = smoothStep(SAFE_ZONE_INNER_RADIUS, SAFE_ZONE_OUTER_RADIUS, distFromCenter)
    return SAFE_ZONE_CENTER_ALPHA + (1f - SAFE_ZONE_CENTER_ALPHA) * smooth
}

internal fun computeRadialSafeZoneAlpha(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    centerAlpha: Float = SAFE_ZONE_2D_CENTER_ALPHA,
): Float {
    if (width <= 1f || height <= 1f) return 1f
    val nx = ((x / width) - 0.5f) * 2f
    val ny = ((y / height) - 0.5f) * 2f
    val radialDist = hypot(nx, ny).coerceAtMost(1f)
    val smooth = smoothStep(SAFE_ZONE_INNER_RADIUS, SAFE_ZONE_OUTER_RADIUS, radialDist)
    return centerAlpha + (1f - centerAlpha) * smooth
}

/**
 * 朝・银杏（イチョウ）：双裂扇形叶片与 3 条纤细放射叶脉，origin 为叶柄基部，angleDeg = 0° 时向 +X 舒展。
 */
fun appendGinkgoLeaf(
    origin: Offset,
    sizePx: Float,
    angleDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg / RAD_TO_DEG
    val cosA = cos(rad)
    val sinA = sin(rad)

    fun toWorld(lx: Float, ly: Float): Offset = Offset(
        x = origin.x + lx * cosA - ly * sinA,
        y = origin.y + lx * sinA + ly * cosA,
    )

    val halfFan = sizePx * 0.62f
    val u1 = toWorld(sizePx * 0.42f, -halfFan * 0.48f)
    val u2 = toWorld(sizePx * 0.88f, -halfFan * 1.15f)
    val upperTip = toWorld(sizePx * 0.96f, -halfFan * 0.42f)
    val notchCtrl1 = toWorld(sizePx * 1.02f, -halfFan * 0.16f)
    val notchCtrl2 = toWorld(sizePx * 0.82f, -halfFan * 0.04f)
    val notch = toWorld(sizePx * 0.72f, 0f)
    val notchCtrl3 = toWorld(sizePx * 0.82f, halfFan * 0.04f)
    val notchCtrl4 = toWorld(sizePx * 1.02f, halfFan * 0.16f)
    val lowerTip = toWorld(sizePx * 0.96f, halfFan * 0.42f)
    val l1 = toWorld(sizePx * 0.88f, halfFan * 1.15f)
    val l2 = toWorld(sizePx * 0.42f, halfFan * 0.48f)

    fun appendContour(target: Path) {
        target.moveTo(origin.x, origin.y)
        target.cubicTo(u1.x, u1.y, u2.x, u2.y, upperTip.x, upperTip.y)
        target.cubicTo(notchCtrl1.x, notchCtrl1.y, notchCtrl2.x, notchCtrl2.y, notch.x, notch.y)
        target.cubicTo(notchCtrl3.x, notchCtrl3.y, notchCtrl4.x, notchCtrl4.y, lowerTip.x, lowerTip.y)
        target.cubicTo(l1.x, l1.y, l2.x, l2.y, origin.x, origin.y)
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (veinPath != null) {
        val base = toWorld(sizePx * 0.14f, 0f)
        val vTop = toWorld(sizePx * 0.78f, -halfFan * 0.46f)
        val vMid = toWorld(sizePx * 0.62f, 0f)
        val vBot = toWorld(sizePx * 0.78f, halfFan * 0.46f)
        veinPath.moveTo(base.x, base.y)
        veinPath.lineTo(vTop.x, vTop.y)
        veinPath.moveTo(base.x, base.y)
        veinPath.lineTo(vMid.x, vMid.y)
        veinPath.moveTo(base.x, base.y)
        veinPath.lineTo(vBot.x, vBot.y)
    }
}

/**
 * 昼・笹竹（ササ）：锐利微弯的修长竹叶与中脉，angleDeg = 0° 时向 +X 伸展。
 */
fun appendBambooLeaf(
    origin: Offset,
    lengthPx: Float,
    widthPx: Float,
    angleDeg: Float,
    curveSign: Float = 1f,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg / RAD_TO_DEG
    val cosA = cos(rad)
    val sinA = sin(rad)

    fun toWorld(lx: Float, ly: Float): Offset = Offset(
        x = origin.x + lx * cosA - ly * sinA,
        y = origin.y + lx * sinA + ly * cosA,
    )

    val bend = widthPx * 0.45f * curveSign
    val tip = toWorld(lengthPx, bend)
    val c1u = toWorld(lengthPx * 0.26f, -widthPx * 0.88f + bend * 0.25f)
    val c2u = toWorld(lengthPx * 0.68f, -widthPx * 0.42f + bend * 0.82f)
    val c1l = toWorld(lengthPx * 0.68f, widthPx * 0.36f + bend * 0.82f)
    val c2l = toWorld(lengthPx * 0.24f, widthPx * 0.78f + bend * 0.25f)

    fun appendContour(target: Path) {
        target.moveTo(origin.x, origin.y)
        target.cubicTo(c1u.x, c1u.y, c2u.x, c2u.y, tip.x, tip.y)
        target.cubicTo(c1l.x, c1l.y, c2l.x, c2l.y, origin.x, origin.y)
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (veinPath != null) {
        val ctrl = toWorld(lengthPx * 0.48f, bend * 0.42f)
        val end = toWorld(lengthPx * 0.86f, bend * 0.88f)
        veinPath.moveTo(origin.x, origin.y)
        veinPath.quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
    }
}

/**
 * 夕・红叶（モミジ）：日式五裂掌状微缩红枫叶与掌状细脉，origin 为叶柄基部，angleDeg = 0° 时主裂片指向 +X。
 */
fun appendMapleLeaf(
    origin: Offset,
    radiusPx: Float,
    angleDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg / RAD_TO_DEG
    val cosA = cos(rad)
    val sinA = sin(rad)

    fun polar(r: Float, deg: Float): Offset {
        val a = rad + deg / RAD_TO_DEG
        return Offset(origin.x + r * cos(a), origin.y + r * sin(a))
    }

    val lobeAngles = floatArrayOf(-112f, -54f, 0f, 54f, 112f)
    val lobeLengths = floatArrayOf(0.56f, 0.84f, 1.00f, 0.84f, 0.56f)
    val valleyAngles = floatArrayOf(-82f, -26f, 26f, 82f)
    val valleyLengths = floatArrayOf(0.32f, 0.42f, 0.42f, 0.32f)

    fun appendContour(target: Path) {
        val start = Offset(
            origin.x + radiusPx * 0.08f * cosA,
            origin.y + radiusPx * 0.08f * sinA,
        )
        target.moveTo(start.x, start.y)
        for (i in lobeAngles.indices) {
            val tip = polar(radiusPx * lobeLengths[i], lobeAngles[i])
            val prevAngle = if (i == 0) -134f else valleyAngles[i - 1]
            val cIn = polar(radiusPx * lobeLengths[i] * 0.62f, (prevAngle + lobeAngles[i]) * 0.5f)
            target.quadraticTo(cIn.x, cIn.y, tip.x, tip.y)

            if (i < valleyAngles.size) {
                val valley = polar(radiusPx * valleyLengths[i], valleyAngles[i])
                val cOut = polar(radiusPx * lobeLengths[i] * 0.60f, (lobeAngles[i] + valleyAngles[i]) * 0.5f)
                target.quadraticTo(cOut.x, cOut.y, valley.x, valley.y)
            } else {
                val cEnd = polar(radiusPx * 0.36f, 134f)
                target.quadraticTo(cEnd.x, cEnd.y, start.x, start.y)
            }
        }
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (veinPath != null) {
        for (i in 1..3) {
            val tip = polar(radiusPx * lobeLengths[i] * 0.72f, lobeAngles[i])
            veinPath.moveTo(origin.x, origin.y)
            veinPath.lineTo(tip.x, tip.y)
        }
    }
}

/**
 * 夜・桔梗（キキョウ）：日式标志性五角星形花冠（尖角柔弧五瓣 + 放射细脉 + 花蕊点）。
 */
fun appendKikyoBlossom(
    center: Offset,
    radiusPx: Float,
    rotationDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
    accentDots: MutableList<Pair<Offset, Float>>? = null,
) {
    val petalCount = 5
    val step = TWO_PI / petalCount
    val baseRot = rotationDeg / RAD_TO_DEG
    val valleyRadius = radiusPx * 0.42f

    fun pt(r: Float, a: Float): Offset = Offset(center.x + r * cos(a), center.y + r * sin(a))

    fun appendStarCrown(target: Path) {
        val firstValley = pt(valleyRadius, baseRot - step * 0.5f)
        target.moveTo(firstValley.x, firstValley.y)
        for (i in 0 until petalCount) {
            val tipAngle = baseRot + i * step
            val nextValleyAngle = tipAngle + step * 0.5f
            val prevValleyAngle = tipAngle - step * 0.5f

            val tip = pt(radiusPx, tipAngle)
            val nextValley = pt(valleyRadius, nextValleyAngle)
            val bellyIn = pt(radiusPx * 0.74f, prevValleyAngle + step * 0.24f)
            val bellyOut = pt(radiusPx * 0.74f, nextValleyAngle - step * 0.24f)

            target.quadraticTo(bellyIn.x, bellyIn.y, tip.x, tip.y)
            target.quadraticTo(bellyOut.x, bellyOut.y, nextValley.x, nextValley.y)
        }
        target.close()
    }

    washPath?.let(::appendStarCrown)
    outlinePath?.let(::appendStarCrown)

    if (veinPath != null) {
        for (i in 0 until petalCount) {
            val angle = baseRot + i * step
            val s = pt(radiusPx * 0.16f, angle)
            val e = pt(radiusPx * 0.74f, angle)
            veinPath.moveTo(s.x, s.y)
            veinPath.lineTo(e.x, e.y)
        }
    }

    if (accentDots != null) {
        accentDots.add(center to radiusPx * 0.085f)
        for (i in 0 until 5) {
            val a = baseRot + i * step
            accentDots.add(pt(radiusPx * 0.22f, a) to radiusPx * 0.042f)
        }
    }
}

/**
 * 夜・桔梗气球花苞（風船蕾）：饱满圆润、尖端微收的五棱花苞配两枚细萼。
 */
fun appendKikyoBud(
    base: Offset,
    lengthPx: Float,
    angleDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg / RAD_TO_DEG
    val cosA = cos(rad)
    val sinA = sin(rad)
    val width = lengthPx * 0.52f

    fun toWorld(lx: Float, ly: Float): Offset = Offset(
        x = base.x + lx * cosA - ly * sinA,
        y = base.y + lx * sinA + ly * cosA,
    )

    val tip = toWorld(lengthPx, 0f)
    val u1 = toWorld(lengthPx * 0.20f, -width * 0.96f)
    val u2 = toWorld(lengthPx * 0.74f, -width * 0.92f)
    val l1 = toWorld(lengthPx * 0.74f, width * 0.92f)
    val l2 = toWorld(lengthPx * 0.20f, width * 0.96f)

    fun appendContour(target: Path) {
        target.moveTo(base.x, base.y)
        target.cubicTo(u1.x, u1.y, u2.x, u2.y, tip.x, tip.y)
        target.cubicTo(l1.x, l1.y, l2.x, l2.y, base.x, base.y)
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (outlinePath != null) {
        val sTop = toWorld(lengthPx * 0.34f, -width * 0.62f)
        val sBot = toWorld(lengthPx * 0.34f, width * 0.62f)
        outlinePath.moveTo(base.x, base.y)
        outlinePath.lineTo(sTop.x, sTop.y)
        outlinePath.moveTo(base.x, base.y)
        outlinePath.lineTo(sBot.x, sBot.y)
    }

    if (veinPath != null) {
        val mid = toWorld(lengthPx * 0.84f, 0f)
        veinPath.moveTo(toWorld(lengthPx * 0.16f, 0f).x, toWorld(lengthPx * 0.16f, 0f).y)
        veinPath.lineTo(mid.x, mid.y)
    }
}

private fun buildSeasonalSprigGeometry(
    timeOfDay: ReadingTimeOfDay,
    slotIndex: Int,
    scalePx: Float,
    stemPath: Path,
    primaryWashPath: Path,
    accentWashPath: Path,
    outlinePath: Path,
    veinPath: Path,
    accentDots: MutableList<Pair<Offset, Float>>,
) {
    stemPath.reset()
    primaryWashPath.reset()
    accentWashPath.reset()
    outlinePath.reset()
    veinPath.reset()
    accentDots.clear()

    fun pt(nx: Float, ny: Float): Offset = Offset(nx * scalePx, ny * scalePx)

    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> {
            // 朝・银杏枝：柔和曲枝生出大小错落的双裂扇面银杏叶
            val signY = if (slotIndex == 0) 1f else -1f
            val base = pt(0.00f, 0.08f * signY)
            val c1 = pt(0.30f, 0.04f * signY)
            val c2 = pt(0.56f, 0.28f * signY)
            val tip = pt(0.76f, 0.56f * signY)
            stemPath.moveTo(base.x, base.y)
            stemPath.cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y)

            val leafA = pt(0.28f, 0.11f * signY)
            val leafB = pt(0.52f, 0.30f * signY)
            val twigTip = pt(0.68f, 0.14f * signY)
            stemPath.moveTo(pt(0.38f, 0.18f * signY).x, pt(0.38f, 0.18f * signY).y)
            stemPath.quadraticTo(pt(0.54f, 0.12f * signY).x, pt(0.54f, 0.12f * signY).y, twigTip.x, twigTip.y)

            appendGinkgoLeaf(leafA, scalePx * 0.26f, -38f * signY, primaryWashPath, outlinePath, veinPath)
            appendGinkgoLeaf(leafB, scalePx * 0.28f, 72f * signY, accentWashPath, outlinePath, veinPath)
            appendGinkgoLeaf(twigTip, scalePx * 0.22f, -12f * signY, primaryWashPath, outlinePath, veinPath)
            appendGinkgoLeaf(tip, scalePx * 0.24f, 34f * signY, accentWashPath, outlinePath, veinPath)
            accentDots.add(pt(0.86f, 0.32f * signY) to scalePx * 0.010f)
        }

        ReadingTimeOfDay.Day -> {
            // 昼・笹竹枝：清雅微折竹干 + 节点簇生三两撇锐利竹叶
            val signY = if (slotIndex == 0) 1f else -1f
            val n0 = pt(0.00f, 0.04f * signY)
            val n1 = pt(0.32f, 0.16f * signY)
            val n2 = pt(0.60f, 0.38f * signY)
            val n3 = pt(0.80f, 0.62f * signY)
            stemPath.moveTo(n0.x, n0.y)
            stemPath.lineTo(n1.x, n1.y)
            stemPath.lineTo(n2.x, n2.y)
            stemPath.lineTo(n3.x, n3.y)

            // 节点短鞘横线
            outlinePath.moveTo(n1.x - scalePx * 0.02f, n1.y + scalePx * 0.02f * signY)
            outlinePath.lineTo(n1.x + scalePx * 0.02f, n1.y - scalePx * 0.02f * signY)
            outlinePath.moveTo(n2.x - scalePx * 0.02f, n2.y + scalePx * 0.02f * signY)
            outlinePath.lineTo(n2.x + scalePx * 0.02f, n2.y - scalePx * 0.02f * signY)

            appendBambooLeaf(n1, scalePx * 0.42f, scalePx * 0.072f, -24f * signY, -signY, primaryWashPath, outlinePath, veinPath)
            appendBambooLeaf(n1, scalePx * 0.34f, scalePx * 0.064f, 84f * signY, signY, accentWashPath, outlinePath, veinPath)
            appendBambooLeaf(n2, scalePx * 0.38f, scalePx * 0.068f, 6f * signY, -signY, primaryWashPath, outlinePath, veinPath)
            appendBambooLeaf(n2, scalePx * 0.30f, scalePx * 0.058f, 96f * signY, signY, primaryWashPath, outlinePath, veinPath)
            appendBambooLeaf(n3, scalePx * 0.28f, scalePx * 0.054f, 36f * signY, -signY, accentWashPath, outlinePath, veinPath)
        }

        ReadingTimeOfDay.Dusk -> {
            // 夕・红叶枝：纤细弧枝缀以大小错落的五裂日式红枫
            val signY = if (slotIndex == 0) 1f else -1f
            val base = pt(0.00f, 0.06f * signY)
            val c1 = pt(0.32f, 0.06f * signY)
            val c2 = pt(0.56f, 0.32f * signY)
            val tip = pt(0.76f, 0.58f * signY)
            stemPath.moveTo(base.x, base.y)
            stemPath.cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y)

            val subTip = pt(0.66f, 0.14f * signY)
            stemPath.moveTo(pt(0.36f, 0.18f * signY).x, pt(0.36f, 0.18f * signY).y)
            stemPath.quadraticTo(pt(0.52f, 0.12f * signY).x, pt(0.52f, 0.12f * signY).y, subTip.x, subTip.y)

            appendMapleLeaf(pt(0.24f, 0.10f * signY), scalePx * 0.22f, -34f * signY, primaryWashPath, outlinePath, veinPath)
            appendMapleLeaf(pt(0.50f, 0.32f * signY), scalePx * 0.24f, 76f * signY, accentWashPath, outlinePath, veinPath)
            appendMapleLeaf(subTip, scalePx * 0.19f, -14f * signY, primaryWashPath, outlinePath, veinPath)
            appendMapleLeaf(tip, scalePx * 0.21f, 38f * signY, accentWashPath, outlinePath, veinPath)
            accentDots.add(pt(0.84f, 0.30f * signY) to scalePx * 0.010f)
        }

        ReadingTimeOfDay.Night -> {
            // 夜・桔梗枝：纤细花茎托起五角星形桔梗花冠与气球小花苞
            val signY = if (slotIndex == 0) 1f else -1f
            val base = pt(0.00f, 0.08f * signY)
            val c1 = pt(0.30f, 0.02f * signY)
            val c2 = pt(0.54f, 0.26f * signY)
            val tip = pt(0.74f, 0.54f * signY)
            stemPath.moveTo(base.x, base.y)
            stemPath.cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y)

            val budTip = pt(0.66f, 0.14f * signY)
            stemPath.moveTo(pt(0.36f, 0.16f * signY).x, pt(0.36f, 0.16f * signY).y)
            stemPath.quadraticTo(pt(0.52f, 0.12f * signY).x, pt(0.52f, 0.12f * signY).y, budTip.x, budTip.y)

            // 茎下对生细叶
            appendBambooLeaf(
                origin = pt(0.22f, 0.09f * signY),
                lengthPx = scalePx * 0.26f,
                widthPx = scalePx * 0.075f,
                angleDeg = -40f * signY,
                curveSign = -signY,
                washPath = primaryWashPath,
                outlinePath = outlinePath,
                veinPath = veinPath,
            )
            appendBambooLeaf(
                origin = pt(0.46f, 0.26f * signY),
                lengthPx = scalePx * 0.24f,
                widthPx = scalePx * 0.070f,
                angleDeg = 88f * signY,
                curveSign = signY,
                washPath = primaryWashPath,
                outlinePath = outlinePath,
                veinPath = veinPath,
            )

            // 枝梢盛放桔梗星花 + 侧枝气球花苞
            appendKikyoBlossom(tip, scalePx * 0.21f, 18f * signY, accentWashPath, outlinePath, veinPath, accentDots)
            appendKikyoBud(budTip, scalePx * 0.16f, -14f * signY, accentWashPath, outlinePath, veinPath)
            accentDots.add(pt(0.84f, 0.28f * signY) to scalePx * 0.009f)
        }
    }
}

/**
 * 前景 7 片飘落叶片/花瓣与时段日式植物同源：
 * Dawn 银杏扇叶 · Day 笹竹叶 · Dusk 五裂红枫 · Night 桔梗星瓣/小花冠。
 */
private fun buildSeasonalDriftGeometry(
    timeOfDay: ReadingTimeOfDay,
    variantIndex: Int,
    petalPath: Path,
    veinPath: Path,
    radiusPx: Float,
) {
    petalPath.reset()
    veinPath.reset()

    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> {
            // 银杏叶（略微调整大小与扇角，呈现自然差异）
            val scale = when (variantIndex) {
                0 -> 1.04f
                1 -> 0.94f
                else -> 0.88f
            }
            appendGinkgoLeaf(
                origin = Offset(-radiusPx * 0.45f, 0f),
                sizePx = radiusPx * 1.15f * scale,
                angleDeg = 0f,
                outlinePath = petalPath,
                veinPath = veinPath,
            )
        }

        ReadingTimeOfDay.Day -> {
            // 飘逸修长竹叶
            val widthRatio = when (variantIndex) {
                0 -> 0.28f
                1 -> 0.24f
                else -> 0.32f
            }
            val curveSign = if (variantIndex % 2 == 0) 1f else -1f
            appendBambooLeaf(
                origin = Offset(-radiusPx * 0.55f, 0f),
                lengthPx = radiusPx * 1.42f,
                widthPx = radiusPx * widthRatio,
                angleDeg = 0f,
                curveSign = curveSign,
                outlinePath = petalPath,
                veinPath = veinPath,
            )
        }

        ReadingTimeOfDay.Dusk -> {
            // 五裂红枫叶
            val scale = when (variantIndex) {
                0 -> 0.96f
                1 -> 1.06f
                else -> 0.86f
            }
            appendMapleLeaf(
                origin = Offset(-radiusPx * 0.25f, 0f),
                radiusPx = radiusPx * scale,
                angleDeg = 0f,
                outlinePath = petalPath,
                veinPath = veinPath,
            )
        }

        ReadingTimeOfDay.Night -> {
            // 桔梗：交替飘落星尖桔梗单瓣与完整微缩五角桔梗花冠
            if (variantIndex == 1) {
                appendKikyoBlossom(
                    center = Offset.Zero,
                    radiusPx = radiusPx * 0.78f,
                    rotationDeg = -18f,
                    outlinePath = petalPath,
                    veinPath = veinPath,
                )
            } else {
                // 桔梗单瓣：基部纤细、中腹丰盈、瓣尖呈清冷微锐星角
                val w = radiusPx * 0.46f
                val startX = -radiusPx * 0.42f
                val len = radiusPx * 1.12f
                petalPath.moveTo(startX, 0f)
                petalPath.cubicTo(startX + len * 0.26f, -w * 0.88f, startX + len * 0.70f, -w * 0.78f, startX + len, 0f)
                petalPath.cubicTo(startX + len * 0.70f, w * 0.78f, startX + len * 0.26f, w * 0.88f, startX, 0f)
                petalPath.close()

                veinPath.moveTo(startX + len * 0.14f, 0f)
                veinPath.lineTo(startX + len * 0.76f, 0f)
            }
        }
    }
}

private fun appendPetalContour(
    path: Path,
    center: Offset,
    innerRadius: Float,
    outerRadius: Float,
    angleRad: Float,
    halfSpreadRad: Float,
) {
    val startX = center.x + innerRadius * cos(angleRad - halfSpreadRad * 0.44f)
    val startY = center.y + innerRadius * sin(angleRad - halfSpreadRad * 0.44f)
    val endX = center.x + innerRadius * cos(angleRad + halfSpreadRad * 0.44f)
    val endY = center.y + innerRadius * sin(angleRad + halfSpreadRad * 0.44f)

    val tipX = center.x + outerRadius * cos(angleRad)
    val tipY = center.y + outerRadius * sin(angleRad)

    val bellyRadius = innerRadius + (outerRadius - innerRadius) * 0.68f
    val c1X = center.x + bellyRadius * cos(angleRad - halfSpreadRad)
    val c1Y = center.y + bellyRadius * sin(angleRad - halfSpreadRad)
    val c2X = center.x + outerRadius * 0.96f * cos(angleRad - halfSpreadRad * 0.35f)
    val c2Y = center.y + outerRadius * 0.96f * sin(angleRad - halfSpreadRad * 0.35f)

    val c3X = center.x + outerRadius * 0.96f * cos(angleRad + halfSpreadRad * 0.35f)
    val c3Y = center.y + outerRadius * 0.96f * sin(angleRad + halfSpreadRad * 0.35f)
    val c4X = center.x + bellyRadius * cos(angleRad + halfSpreadRad)
    val c4Y = center.y + bellyRadius * sin(angleRad + halfSpreadRad)

    path.moveTo(startX, startY)
    path.cubicTo(c1X, c1Y, c2X, c2Y, tipX, tipY)
    path.cubicTo(c3X, c3Y, c4X, c4Y, endX, endY)
    path.close()
}

// endregion
