package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.designsystem.theme.rememberThrottledAmbientClock
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

private const val WINDOW_LIGHT_ANGLE_DEG = 28f
private const val BACKDROP_WRAP_PADDING_DP = 320f
private const val PETAL_WRAP_PADDING_DP = 96f
private const val PETAL_TOP_MARGIN_DP = 48f
private const val PETAL_HORIZONTAL_MARGIN_DP = 40f
private const val EPSILON_TUMBLE_SCALE_Y = 0.015f
private const val SAFE_ZONE_CENTER_ALPHA = 0.38f
private const val SAFE_ZONE_INNER_RADIUS = 0.16f
private const val SAFE_ZONE_OUTER_RADIUS = 0.80f
private const val SAME_FRAME_DEDUP_NANOS = 2_000_000L
private const val MAX_STEP_DT_SEC = 0.08f
private const val VERTICAL_WIND_DECAY_RATE = 4.2f
private const val VERTICAL_WIND_VELOCITY_GAIN = 0.00055f
private const val MAX_VERTICAL_WIND = 2.0f
private const val WIND_DISCONTINUITY_DT_SEC = 0.35f
private const val ACTIVE_WIND_EPSILON = 0.008f
private const val BREEZE_PRIMARY_OMEGA = 0.56f
private const val BREEZE_HARMONIC_OMEGA = 0.91f
private const val CROSS_BREEZE_OMEGA = 0.43f
private const val GUST_ENVELOPE_OMEGA = 0.31f
private const val GUST_SECOND_OMEGA = 0.51f
private const val FLUTTER_OMEGA = 2.15f

// region 1. 历史长卷 1D 共享风场状态与氛围入口

/**
 * 1D 历史长卷共享的连续氛围时钟与自然风场状态：
 * - 统一绑定节流氛围时钟（静止 24fps 省电，切后台/非栈顶零 VSync 原地定格）；
 * - 滚动期间按单调时钟以 60–120Hz 原刷率平滑积分，同帧多图层读取幂等去重；
 * - 合成多谐波自然微风、慢速阵风包络、轻颤波与纵向滚动风，驱动背景、状态卡花朵与前景协同舞动。
 */
@Stable
class AperireBotanicalAtmosphereState internal constructor(
    private val ambientClockState: State<Float>? = null,
) {
    private var initialized = false
    private var lastNanos = 0L
    private var lastAmbientSec = 0f
    private var lastScrollY = 0f

    var simTimeSec: Float = 0f
        private set
    var scrollWindY: Float = 0f
        private set
    var scrollWindSpeed: Float = 0f
        private set
    var gustEnvelope: Float = 0.88f
        private set
    var breezeX: Float = 0f
        private set
    var breezeY: Float = 0f
        private set
    var flutter: Float = 0f
        private set

    fun syncFrame(
        scrollY: Float,
        isInspectionMode: Boolean = false,
    ) {
        val ambientSec = ambientClockState?.value ?: simTimeSec
        step(
            nowNanos = System.nanoTime(),
            ambientSec = ambientSec,
            scrollY = scrollY,
            isInspectionMode = isInspectionMode,
        )
    }

    /** 按空间或图层相位滞后采样水平主微风波（零分配，用于波浪式风场传递）。 */
    fun sampleBreezeWave(phaseLagRad: Float = 0f): Float {
        val p1 = simTimeSec * BREEZE_PRIMARY_OMEGA - phaseLagRad
        val p2 = simTimeSec * BREEZE_HARMONIC_OMEGA - phaseLagRad * 1.35f + 0.85f
        return (sin(p1) * 0.72f + sin(p2) * 0.28f) * gustEnvelope
    }

    /** 与主风波正交耦合的纵深起伏波，使摆动轨迹呈现自然 3D 空间弧线。 */
    fun sampleCrossBreezeWave(phaseLagRad: Float = 0f): Float {
        val p1 = simTimeSec * CROSS_BREEZE_OMEGA - phaseLagRad * 0.85f + 1.1f
        val p2 = simTimeSec * (BREEZE_PRIMARY_OMEGA * 1.48f) - phaseLagRad * 1.2f + 2.4f
        return (cos(p1) * 0.68f + sin(p2) * 0.32f) * (0.65f + 0.35f * gustEnvelope)
    }

    /** 高频轻颤波，随阵风包络与滚动风速动态放大。 */
    fun sampleFlutterWave(phaseLagRad: Float = 0f): Float {
        val energy = (0.35f + 0.45f * gustEnvelope + 0.45f * scrollWindSpeed).coerceAtMost(1.8f)
        val p = simTimeSec * FLUTTER_OMEGA - phaseLagRad * 1.6f
        return sin(p) * cos(p * 0.47f + 0.6f) * energy
    }

    internal fun step(
        nowNanos: Long,
        ambientSec: Float,
        scrollY: Float,
        isInspectionMode: Boolean = false,
    ) {
        if (isInspectionMode) return
        if (!initialized) {
            initialized = true
            lastNanos = nowNanos
            lastAmbientSec = ambientSec
            lastScrollY = scrollY
            updateWindFields()
            return
        }

        val elapsedNanos = nowNanos - lastNanos
        val scrollChanged = scrollY != lastScrollY
        val ambientChanged = ambientSec != lastAmbientSec
        if (elapsedNanos < SAME_FRAME_DEDUP_NANOS && !scrollChanged && !ambientChanged) return

        val rawDt = elapsedNanos / NANOS_PER_SECOND_F
        if (rawDt <= 0.0005f) return

        if (rawDt > WIND_DISCONTINUITY_DT_SEC) {
            lastNanos = nowNanos
            lastAmbientSec = ambientSec
            lastScrollY = scrollY
            scrollWindY = 0f
            scrollWindSpeed = 0f
            updateWindFields()
            return
        }

        val dt = rawDt.coerceIn(0.004f, MAX_STEP_DT_SEC)
        val velocityY = (scrollY - lastScrollY) / dt
        val targetWindY = (-velocityY * VERTICAL_WIND_VELOCITY_GAIN)
            .coerceIn(-MAX_VERTICAL_WIND, MAX_VERTICAL_WIND)
        val alpha = 1f - exp(-dt * VERTICAL_WIND_DECAY_RATE)
        scrollWindY = (scrollWindY + (targetWindY - scrollWindY) * alpha)
            .coerceIn(-MAX_VERTICAL_WIND, MAX_VERTICAL_WIND)
        if (!scrollChanged && abs(scrollWindY) < 0.001f) {
            scrollWindY = 0f
        }
        scrollWindSpeed = abs(scrollWindY)

        val hasActiveMotion = scrollChanged || scrollWindSpeed > ACTIVE_WIND_EPSILON
        if (ambientChanged || hasActiveMotion) {
            simTimeSec += dt
        }
        updateWindFields()

        lastNanos = nowNanos
        lastAmbientSec = ambientSec
        lastScrollY = scrollY
    }

    private fun updateWindFields() {
        val rawGust = 0.5f +
            0.34f * sin(simTimeSec * GUST_ENVELOPE_OMEGA + 0.4f) +
            0.16f * sin(simTimeSec * GUST_SECOND_OMEGA + 2.1f)
        gustEnvelope = 0.46f + rawGust.coerceIn(0f, 1f) * 0.92f
        breezeX = sampleBreezeWave(0f)
        breezeY = sampleCrossBreezeWave(0f)
        flutter = sampleFlutterWave(0f)
    }
}

@Composable
fun rememberAperireBotanicalAtmosphereState(
    enabled: Boolean = true,
): AperireBotanicalAtmosphereState {
    val ambientClock = rememberThrottledAmbientClock(enabled = enabled)
    return remember(ambientClock) { AperireBotanicalAtmosphereState(ambientClock) }
}

@Composable
fun AperireBotanicalAtmosphereBackdrop(
    state: AperireBotanicalAtmosphereState,
    scrollOffsetPx: () -> Float,
    modifier: Modifier = Modifier,
    timeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Day,
    intensityScale: Float = 1f,
) {
    val palette = rememberHerbariumPalette(timeOfDay)
    val isInspectionMode = LocalInspectionMode.current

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
                    val scrollY = scrollOffsetPx()
                    state.syncFrame(scrollY = scrollY, isInspectionMode = isInspectionMode)

                    drawWindowLightShafts(
                        shafts = scene.lightShafts,
                        ambientSec = state.simTimeSec,
                        breezeX = state.breezeX,
                        scrollY = scrollY,
                    )
                    drawDappledSpots(
                        spots = scene.dappledSpots,
                        ambientSec = state.simTimeSec,
                        scrollY = scrollY,
                        breezeX = state.breezeX,
                        windY = state.scrollWindY,
                        wrapHeight = scene.wrapHeight,
                        spotWindShiftPx = scene.spotWindShiftPx,
                    )
                    drawBotanicalEtchingLayer(
                        sprigs = scene.etchingSprigs,
                        scene = scene,
                        state = state,
                        scrollY = scrollY,
                    )
                }
            },
    )
}

@Composable
fun AperireBotanicalAtmosphereForeground(
    state: AperireBotanicalAtmosphereState,
    scrollOffsetPx: () -> Float,
    modifier: Modifier = Modifier,
    timeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Day,
    veilAlphaScale: Float = 1f,
    petalAlphaScale: Float = 1f,
) {
    val palette = rememberHerbariumPalette(timeOfDay)
    val isInspectionMode = LocalInspectionMode.current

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
                    val scrollY = scrollOffsetPx()
                    state.syncFrame(scrollY = scrollY, isInspectionMode = isInspectionMode)

                    drawWindowLightShafts(
                        shafts = scene.atmosphericVeilShafts,
                        ambientSec = state.simTimeSec,
                        breezeX = state.breezeX,
                        scrollY = scrollY,
                    )
                    drawDriftingPetalLayer(
                        petals = scene.petals,
                        scene = scene,
                        state = state,
                        scrollY = scrollY,
                    )
                }
            },
    )
}

// endregion

// region 2. 1D 长卷图层规格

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
    WindowLightShaftSpec(0.24f, 0.36f, 0.25f, 0f, 12f, 20f, 0.08f, 0.2f, 1.0f, useSecondaryTint = false),
    WindowLightShaftSpec(0.56f, 0.48f, 0.16f, 1.2f, 10f, 24f, 0.10f, 1.9f, 0.86f, useSecondaryTint = true),
    WindowLightShaftSpec(0.86f, 0.62f, 0.23f, -1.0f, 14f, 22f, 0.09f, 3.7f, 0.94f, useSecondaryTint = false),
)

private val FOREGROUND_VEIL_SHAFTS = listOf(
    WindowLightShaftSpec(0.28f, 0.34f, 0.24f, 0f, 12f, 20f, 0.08f, 0.2f, 1.0f, useSecondaryTint = false),
    WindowLightShaftSpec(0.80f, 0.56f, 0.20f, -0.8f, 13f, 22f, 0.09f, 3.7f, 0.82f, useSecondaryTint = false),
)

private val DAPPLED_SPOT_SPECS = listOf(
    DappledSpotSpec(0.88f, 0.22f, 0.34f, 1.32f, 0.72f, 24f, 8f, 18f, 0.18f, 0.9f, isWarm = true),
    DappledSpotSpec(0.12f, 0.56f, 0.30f, 1.24f, 0.78f, 32f, 7f, 21f, 0.16f, 3.2f, isWarm = false),
    DappledSpotSpec(0.76f, 0.86f, 0.34f, 1.28f, 0.74f, 26f, 9f, 24f, 0.14f, 4.8f, isWarm = true),
)

private val ETCHING_SPRIG_SPECS = listOf(
    EtchingSprigSpec(0, 1.03f, 0.24f, 158f, mirrorHorizontal = true, 14f, 2.1f, 0.38f, 0.3f),
    EtchingSprigSpec(1, -0.03f, 0.58f, 152f, mirrorHorizontal = false, -10f, 2.4f, 0.44f, 2.1f),
    EtchingSprigSpec(2, 1.02f, 0.88f, 136f, mirrorHorizontal = true, -18f, 1.9f, 0.41f, 4.0f),
)

private val DRIFTING_PETAL_SPECS = listOf(
    DriftingPetalSpec(0, 0.88f, 0.10f, 21f, 9.2f, -2.2f, 1.18f, 22f, 0.62f, 0.86f, -0.45f, 0.4f, 0),
    DriftingPetalSpec(1, 0.10f, 0.27f, 23.5f, 7.8f, 1.9f, 1.28f, 24f, 0.52f, 0.72f, 0.58f, 1.9f, 1),
    DriftingPetalSpec(2, 0.78f, 0.44f, 19f, 10.4f, -1.7f, 1.12f, 18f, 0.70f, 0.94f, -0.28f, 3.1f, 2),
    DriftingPetalSpec(0, 0.22f, 0.64f, 20f, 8.6f, 2.0f, 1.24f, 21f, 0.58f, 0.80f, 0.34f, 4.6f, 0),
    DriftingPetalSpec(1, 0.86f, 0.84f, 22f, 8.2f, -2.1f, 1.34f, 20f, 0.55f, 0.76f, -0.52f, 5.7f, 1),
    DriftingPetalSpec(1, 0.96f, 0.34f, 36f, 11.2f, -1.2f, 1.66f, 16f, 0.42f, 0.54f, -0.62f, 2.4f, 0, isNearMacro = true),
    DriftingPetalSpec(0, 0.03f, 0.76f, 34f, 10.0f, 1.1f, 1.58f, 15f, 0.46f, 0.58f, 0.48f, 5.1f, 2, isNearMacro = true),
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
    val anchorY: Float,
    val bitmap: ImageBitmap,
    val drawOffset: Offset,
)

private class CachedBackdropScene(
    val wrapHeight: Float,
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
    val fallSpeedPx: Float,
    val glideDriftPx: Float,
    val pendulumAmpPx: Float,
    val windLagPx: Float,
    val shadowOffsetX: Float,
    val shadowOffsetY: Float,
    val drawOffset: Offset,
    val litBitmap: ImageBitmap,
    val shadowBitmap: ImageBitmap,
    val dropShadowBitmap: ImageBitmap?,
)

private class CachedForegroundScene(
    val width: Float,
    val wrapWidth: Float,
    val wrapHeight: Float,
    val horizontalMarginPx: Float,
    val topMarginPx: Float,
    val atmosphericVeilShafts: List<CachedWindowLightShaft>,
    val petals: List<CachedDriftingPetal>,
)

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
    intensityScale: Float,
): CachedBackdropScene {
    val minDim = minOf(width, height)
    val wrapPaddingPx = maxOf(BACKDROP_WRAP_PADDING_DP * density, minDim * 0.92f)
    val wrapHeight = height + wrapPaddingPx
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

        CachedEtchingSprig(
            spec = spec,
            anchorX = width * spec.anchorXRatio,
            anchorY = wrapHeight * spec.anchorYRatio,
            bitmap = sprigBitmap,
            drawOffset = drawOffset,
        )
    }

    return CachedBackdropScene(
        wrapHeight = wrapHeight,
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
    veilAlphaScale: Float,
    petalAlphaScale: Float,
): CachedForegroundScene {
    val wrapHeight = height + PETAL_WRAP_PADDING_DP * density
    val horizontalMarginPx = PETAL_HORIZONTAL_MARGIN_DP * density
    val wrapWidth = width + horizontalMarginPx * 2f
    val topMarginPx = PETAL_TOP_MARGIN_DP * density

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
        wrapWidth = wrapWidth,
        wrapHeight = wrapHeight,
        horizontalMarginPx = horizontalMarginPx,
        topMarginPx = topMarginPx,
        atmosphericVeilShafts = atmosphericVeilShafts,
        petals = petals,
    )
}

private fun DrawScope.drawWindowLightShafts(
    shafts: List<CachedWindowLightShaft>,
    ambientSec: Float,
    breezeX: Float,
    scrollY: Float,
) {
    val lateralMargin = size.width * 0.28f + size.height * 0.28f
    val lateralSpan = size.width + lateralMargin * 2f

    for (shaft in shafts) {
        val breathWave = sin(ambientSec * shaft.breathFreq + shaft.phase)
        val driftWave = cos(ambientSec * shaft.breathFreq * 0.68f + shaft.phase)
        val x = wrapCoordinate(
            value = shaft.centerX + (driftWave + breezeX * 0.22f) * shaft.driftPx -
                scrollY * shaft.parallaxFactor + lateralMargin,
            span = lateralSpan,
        ) - lateralMargin
        val alphaMod = 0.88f + 0.12f * breathWave

        withTransform({
            translate(left = x, top = shaft.centerY)
            rotate(degrees = shaft.angleDeg + driftWave * 0.8f + breezeX * 0.35f, pivot = Offset.Zero)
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
    scrollY: Float,
    breezeX: Float,
    windY: Float,
    wrapHeight: Float,
    spotWindShiftPx: Float,
) {
    val halfExtraY = (wrapHeight - size.height) * 0.5f
    val windShiftY = windY * spotWindShiftPx * 0.5f
    val breezeShiftX = breezeX * spotWindShiftPx * 0.55f
    for (patch in spots) {
        val breathWave = sin(ambientSec * patch.breathFreq + patch.phase)
        val driftWave = cos(ambientSec * patch.breathFreq * 0.72f + patch.phase)
        val x = patch.baseX + driftWave * patch.driftPx + breezeShiftX
        val y = wrapCoordinate(
            value = patch.baseY - scrollY * patch.parallaxFactor + breathWave * patch.driftPx * 0.65f + windShiftY,
            span = wrapHeight,
        ) - halfExtraY
        val alphaMod = 0.84f + 0.16f * breathWave

        withTransform({
            translate(left = x, top = y)
            rotate(degrees = patch.angleDeg + driftWave * 1.6f + breezeX * 1.1f, pivot = Offset.Zero)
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
    state: AperireBotanicalAtmosphereState,
    scrollY: Float,
) {
    for (sprig in sprigs) {
        val spec = sprig.spec
        val y = wrapCoordinate(
            value = sprig.anchorY - scrollY * spec.parallaxFactor,
            span = scene.wrapHeight,
        ) - scene.topMarginPx
        val mirrorScaleX = if (spec.mirrorHorizontal) -1f else 1f
        val breezeAngle = state.sampleBreezeWave(spec.phase) * spec.swayAmplitudeDeg +
            state.sampleFlutterWave(spec.phase) * 0.65f +
            state.scrollWindY * 1.8f * mirrorScaleX

        withTransform({
            translate(left = sprig.anchorX, top = y)
            scale(scaleX = mirrorScaleX, scaleY = 1f, pivot = Offset.Zero)
            rotate(degrees = spec.baseRotationDeg + breezeAngle, pivot = Offset.Zero)
        }) {
            drawImage(
                image = sprig.bitmap,
                topLeft = sprig.drawOffset,
            )
        }
    }
}

private fun DrawScope.drawDriftingPetalLayer(
    petals: List<CachedDriftingPetal>,
    scene: CachedForegroundScene,
    state: AperireBotanicalAtmosphereState,
    scrollY: Float,
) {
    val ambientSec = state.simTimeSec
    val windY = state.scrollWindY
    val windSpeed = state.scrollWindSpeed
    val gustScale = 0.72f + 0.28f * state.gustEnvelope

    for (petal in petals) {
        val spec = petal.spec
        val pendulumPhase = ambientSec * spec.pendulumFreq + scrollY * 0.0018f + spec.phase
        val pendulumSin = sin(pendulumPhase)
        val pendulumCos = cos(pendulumPhase)
        val localBreeze = state.sampleBreezeWave(spec.phase * 0.65f)

        val liftOffsetY = -abs(pendulumSin) * petal.pendulumAmpPx * 0.16f
        val swayOffsetX = (pendulumSin * gustScale + localBreeze * 0.24f) *
            petal.pendulumAmpPx * (1f + windSpeed * 0.28f)
        val windDriftY = windY * petal.windLagPx * 0.45f

        val x: Float
        val y: Float
        if (spec.isNearMacro) {
            x = petal.baseX + swayOffsetX * 0.55f
            y = wrapCoordinate(
                value = petal.initialY + ambientSec * petal.fallSpeedPx -
                    scrollY * spec.parallaxFactor + liftOffsetY,
                span = scene.wrapHeight,
            ) - scene.topMarginPx
        } else {
            x = wrapCoordinate(
                value = petal.baseX + ambientSec * petal.glideDriftPx + swayOffsetX,
                span = scene.wrapWidth,
            ) - scene.horizontalMarginPx
            y = wrapCoordinate(
                value = petal.initialY + ambientSec * petal.fallSpeedPx -
                    scrollY * spec.parallaxFactor + liftOffsetY + windDriftY,
                span = scene.wrapHeight,
            ) - scene.topMarginPx
        }

        val tumblePhase = ambientSec * spec.tumbleFreq + scrollY * 0.0028f + spec.phase
        val rawFacing = cos(tumblePhase)
        val isLitFace = rawFacing >= 0f
        val absFacing = abs(rawFacing)
        val tumbleScaleY = when {
            absFacing >= EPSILON_TUMBLE_SCALE_Y -> rawFacing
            isLitFace -> EPSILON_TUMBLE_SCALE_Y
            else -> -EPSILON_TUMBLE_SCALE_Y
        }

        val glideTiltDeg = (spec.baseTiltRad +
            pendulumCos * 0.44f +
            localBreeze * 0.14f +
            sin(pendulumPhase * 0.5f) * 0.18f +
            windSpeed * 0.24f) * RAD_TO_DEG

        val zoneAlpha = if (spec.isNearMacro) 1f else computeReadingSafeZoneAlpha(x = x, width = scene.width)
        val faceBitmap = if (isLitFace) petal.litBitmap else petal.shadowBitmap
        val shadowAlpha = zoneAlpha * (0.18f + 0.82f * absFacing)

        val dropShadow = petal.dropShadowBitmap
        if (dropShadow != null) {
            withTransform({
                translate(left = x + petal.shadowOffsetX, top = y + petal.shadowOffsetY)
                rotate(degrees = glideTiltDeg, pivot = Offset.Zero)
                scale(scaleX = 1.04f, scaleY = tumbleScaleY * 1.04f, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = dropShadow,
                    topLeft = petal.drawOffset,
                    alpha = shadowAlpha,
                )
            }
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

// endregion

// region 4. 侧缘折枝光栅化与四时段几何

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

private fun computeReadingSafeZoneAlpha(x: Float, width: Float): Float {
    if (width <= 1f) return 1f
    val nx = (x / width).coerceIn(0f, 1f)
    val distFromCenter = abs(nx - 0.5f) * 2f
    val smooth = smoothStep(SAFE_ZONE_INNER_RADIUS, SAFE_ZONE_OUTER_RADIUS, distFromCenter)
    return SAFE_ZONE_CENTER_ALPHA + (1f - SAFE_ZONE_CENTER_ALPHA) * smooth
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
            val branchStart = pt(0.38f, 0.18f * signY)
            val branchCtrl = pt(0.54f, 0.12f * signY)
            stemPath.moveTo(branchStart.x, branchStart.y)
            stemPath.quadraticTo(branchCtrl.x, branchCtrl.y, twigTip.x, twigTip.y)

            appendGinkgoLeaf(leafA, scalePx * 0.26f, -38f * signY, primaryWashPath, outlinePath, veinPath)
            appendGinkgoLeaf(leafB, scalePx * 0.28f, 72f * signY, accentWashPath, outlinePath, veinPath)
            appendGinkgoLeaf(twigTip, scalePx * 0.22f, -12f * signY, primaryWashPath, outlinePath, veinPath)
            appendGinkgoLeaf(tip, scalePx * 0.24f, 34f * signY, accentWashPath, outlinePath, veinPath)
            accentDots.add(pt(0.86f, 0.32f * signY) to scalePx * 0.010f)
        }

        ReadingTimeOfDay.Day -> {
            val signY = if (slotIndex == 0) 1f else -1f
            val n0 = pt(0.00f, 0.04f * signY)
            val n1 = pt(0.32f, 0.16f * signY)
            val n2 = pt(0.60f, 0.38f * signY)
            val n3 = pt(0.80f, 0.62f * signY)
            stemPath.moveTo(n0.x, n0.y)
            stemPath.lineTo(n1.x, n1.y)
            stemPath.lineTo(n2.x, n2.y)
            stemPath.lineTo(n3.x, n3.y)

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
            val signY = if (slotIndex == 0) 1f else -1f
            val base = pt(0.00f, 0.06f * signY)
            val c1 = pt(0.32f, 0.06f * signY)
            val c2 = pt(0.56f, 0.32f * signY)
            val tip = pt(0.76f, 0.58f * signY)
            stemPath.moveTo(base.x, base.y)
            stemPath.cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y)

            val subTip = pt(0.66f, 0.14f * signY)
            val branchStart = pt(0.36f, 0.18f * signY)
            val branchCtrl = pt(0.52f, 0.12f * signY)
            stemPath.moveTo(branchStart.x, branchStart.y)
            stemPath.quadraticTo(branchCtrl.x, branchCtrl.y, subTip.x, subTip.y)

            appendMapleLeaf(pt(0.24f, 0.10f * signY), scalePx * 0.22f, -34f * signY, primaryWashPath, outlinePath, veinPath)
            appendMapleLeaf(pt(0.50f, 0.32f * signY), scalePx * 0.24f, 76f * signY, accentWashPath, outlinePath, veinPath)
            appendMapleLeaf(subTip, scalePx * 0.19f, -14f * signY, primaryWashPath, outlinePath, veinPath)
            appendMapleLeaf(tip, scalePx * 0.21f, 38f * signY, accentWashPath, outlinePath, veinPath)
            accentDots.add(pt(0.84f, 0.30f * signY) to scalePx * 0.010f)
        }

        ReadingTimeOfDay.Night -> {
            val signY = if (slotIndex == 0) 1f else -1f
            val base = pt(0.00f, 0.08f * signY)
            val c1 = pt(0.30f, 0.02f * signY)
            val c2 = pt(0.54f, 0.26f * signY)
            val tip = pt(0.74f, 0.54f * signY)
            stemPath.moveTo(base.x, base.y)
            stemPath.cubicTo(c1.x, c1.y, c2.x, c2.y, tip.x, tip.y)

            val budTip = pt(0.66f, 0.14f * signY)
            val branchStart = pt(0.36f, 0.16f * signY)
            val branchCtrl = pt(0.52f, 0.12f * signY)
            stemPath.moveTo(branchStart.x, branchStart.y)
            stemPath.quadraticTo(branchCtrl.x, branchCtrl.y, budTip.x, budTip.y)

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
            appendKikyoBlossom(tip, scalePx * 0.21f, 18f * signY, accentWashPath, outlinePath, veinPath, accentDots)
            appendKikyoBud(budTip, scalePx * 0.16f, -14f * signY, accentWashPath, outlinePath, veinPath)
            accentDots.add(pt(0.84f, 0.28f * signY) to scalePx * 0.009f)
        }
    }
}

// endregion
