package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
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
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.resolveTimeOfDay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

private const val HOURS_PER_DAY = 24f
private const val SOLAR_RISE_HOUR = 5.5f
private const val SOLAR_SET_HOUR = 19.5f
private const val SOLAR_SPAN_HOURS = SOLAR_SET_HOUR - SOLAR_RISE_HOUR
private const val LUNAR_SPAN_HOURS = HOURS_PER_DAY - SOLAR_SPAN_HOURS

private const val MAX_SOLAR_BEAM_ANGLE_DEG = 44f
private const val MAX_LUNAR_BEAM_ANGLE_DEG = 34f
private const val SAME_FRAME_DEDUP_NANOS = 2_000_000L
private const val DISCONTINUITY_DT_SEC = 0.30f
private const val MAX_STEP_DT_SEC = 0.08f
private const val AIR_ACCEL_RATE = 7.2f
private const val AIR_DECAY_RATE = 3.0f
private const val AIR_MAX_VELOCITY_DP_PER_SEC = 760f
private const val AIR_NORM_VELOCITY_DP_PER_SEC = 420f
private const val AIR_TELEPORT_THRESHOLD_DP = 180f
private const val INERTIA_CARRY_GAIN = 0.095f
private const val WAKE_ATTACK_RATE = 12.0f
private const val WAKE_DECAY_RATE = 4.2f
private const val WAKE_RADIUS_DP = 112f
private const val WAKE_PUSH_MOTE_DP = 24f
private const val WAKE_PUSH_LEAF_DP = 14f
private const val PETAL_EPSILON_TUMBLE_Y = 0.015f
private const val PETAL_WRAP_MARGIN_DP = 78f
private const val PETAL_EDGE_FADE_DP = 30f
private const val MOTE_WRAP_MARGIN_DP = 44f
private const val MOTE_EDGE_FADE_DP = 22f
private const val PETAL_CENTER_SAFE_ALPHA = 0.44f
private const val PETAL_SAFE_INNER_RADIUS = 0.14f
private const val PETAL_SAFE_OUTER_RADIUS = 0.78f
private const val CANOPY_MAX_CLUSTER_RADIUS_DP = 132f
private const val CANOPY_WRAP_STRETCH_MARGIN = 1.62f

// region 1. 公共入口、天光状态契约与共享物理状态

/**
 * 24 小时太阳/月亮天光状态：由连续小时数推导，统一驱动天光晕锚点、光束倾角、
 * 树冠投影拉长方向与前景落叶投影偏移，保持全图层 3D 光学一致。
 */
@Immutable
data class CelestialLightState(
    val timeOfDay: ReadingTimeOfDay,
    val isLunar: Boolean,
    val elevation: Float,
    val beamAngleDeg: Float,
    val lightDirX: Float,
    val lightDirY: Float,
    val shadowStretch: Float,
    val shadowCastDistance: Float,
    val sourceAnchorX: Float,
    val sourceAnchorY: Float,
    val glowIntensity: Float,
    val shaftWidthScale: Float,
)

fun defaultHourForTimeOfDay(timeOfDay: ReadingTimeOfDay): Float = when (timeOfDay) {
    ReadingTimeOfDay.Dawn -> 7.25f
    ReadingTimeOfDay.Day -> 12.75f
    ReadingTimeOfDay.Dusk -> 18.00f
    ReadingTimeOfDay.Night -> 23.00f
}

fun resolveCelestialLight(hourOfDay: Float): CelestialLightState {
    val normalized = ((hourOfDay % HOURS_PER_DAY) + HOURS_PER_DAY) % HOURS_PER_DAY
    val timeOfDay = resolveTimeOfDay(floor(normalized).toInt() % 24)
    val isSolar = normalized in SOLAR_RISE_HOUR..SOLAR_SET_HOUR

    val arcProgress: Float
    val elevation: Float
    val beamAngleDeg: Float
    val shadowStretch: Float
    val shadowCastDistance: Float
    val sourceAnchorX: Float
    val sourceAnchorY: Float
    val glowIntensity: Float
    val shaftWidthScale: Float

    if (isSolar) {
        arcProgress = ((normalized - SOLAR_RISE_HOUR) / SOLAR_SPAN_HOURS).coerceIn(0f, 1f)
        val arcSin = sin(arcProgress * PI).toFloat()
        elevation = 0.16f + 0.84f * arcSin
        beamAngleDeg = lerp(MAX_SOLAR_BEAM_ANGLE_DEG, -MAX_SOLAR_BEAM_ANGLE_DEG, arcProgress)
        shadowStretch = 1.00f + (1f - elevation) * 0.48f
        shadowCastDistance = 0.36f + (1f - elevation) * 0.64f
        sourceAnchorX = lerp(0.88f, 0.12f, arcProgress)
        sourceAnchorY = lerp(0.16f, -0.04f, arcSin)
        glowIntensity = 0.68f + 0.32f * arcSin
        shaftWidthScale = 1.00f
    } else {
        val nightElapsed = if (normalized >= SOLAR_SET_HOUR) {
            normalized - SOLAR_SET_HOUR
        } else {
            normalized + (HOURS_PER_DAY - SOLAR_SET_HOUR)
        }
        arcProgress = (nightElapsed / LUNAR_SPAN_HOURS).coerceIn(0f, 1f)
        val arcSin = sin(arcProgress * PI).toFloat()
        elevation = 0.20f + 0.72f * arcSin
        beamAngleDeg = lerp(MAX_LUNAR_BEAM_ANGLE_DEG, -MAX_LUNAR_BEAM_ANGLE_DEG, arcProgress)
        shadowStretch = 1.04f + (1f - elevation) * 0.36f
        shadowCastDistance = 0.40f + (1f - elevation) * 0.48f
        sourceAnchorX = lerp(0.84f, 0.16f, arcProgress)
        sourceAnchorY = lerp(0.14f, 0.01f, arcSin)
        glowIntensity = 0.46f + 0.44f * arcSin
        shaftWidthScale = 0.76f
    }

    val beamRad = beamAngleDeg * DEG_TO_RAD
    return CelestialLightState(
        timeOfDay = timeOfDay,
        isLunar = !isSolar,
        elevation = elevation,
        beamAngleDeg = beamAngleDeg,
        lightDirX = -sin(beamRad),
        lightDirY = cos(beamRad),
        shadowStretch = shadowStretch,
        shadowCastDistance = shadowCastDistance,
        sourceAnchorX = sourceAnchorX,
        sourceAnchorY = sourceAnchorY,
        glowIntensity = glowIntensity,
        shaftWidthScale = shaftWidthScale,
    )
}

/**
 * 2D 树冠与前景漂浮物共享的连续物理状态：
 * - 微分屏幕视差 `dWorld * worldUnitPx * zoom`，确保任意缩放倍率下手感一致且双指缩放零跳变；
 * - 单调高精时钟驱动，静止 24fps 节流省电，手势期间 60–120Hz 原刷率无缝积分；
 * - 气流速度只驱动顺向惯性尾迹与柔和姿态倾角，叠加高斯衰减局部触控尾流（Touch Wake），零重组零分配。
 */
@Stable
class AperireCanopyAtmosphereState {
    private var initialized = false
    private var lastNanos = 0L
    private var lastAmbientSec = 0f
    private var lastCamWorld = Offset.Zero
    private var wakeActive = false

    internal var simTimeSec: Float = 0f
        private set
    internal var scrolledPxX: Float = 0f
        private set
    internal var scrolledPxY: Float = 0f
        private set
    internal var inertiaCarryX: Float = 0f
        private set
    internal var inertiaCarryY: Float = 0f
        private set
    internal var airVxPxPerSec: Float = 0f
        private set
    internal var airVyPxPerSec: Float = 0f
        private set
    internal var airTiltX: Float = 0f
        private set
    internal var airTiltY: Float = 0f
        private set
    internal var airSpeedNorm: Float = 0f
        private set
    internal var integratedAirSpinSec: Float = 0f
        private set
    internal var wakeX: Float = 0f
        private set
    internal var wakeY: Float = 0f
        private set
    internal var wakeDirX: Float = 0f
        private set
    internal var wakeDirY: Float = 0f
        private set
    internal var wakeStrength: Float = 0f
        private set

    fun onTouchWake(screenPos: Offset, screenDelta: Offset) {
        wakeActive = true
        wakeX = screenPos.x
        wakeY = screenPos.y
        val mag = hypot(screenDelta.x, screenDelta.y)
        if (mag > 0.5f) {
            val inv = 1f / mag
            val nx = screenDelta.x * inv
            val ny = screenDelta.y * inv
            wakeDirX += (nx - wakeDirX) * 0.35f
            wakeDirY += (ny - wakeDirY) * 0.35f
        }
    }

    fun endTouchWake() {
        wakeActive = false
    }

    internal fun step(
        nowNanos: Long,
        ambientSec: Float,
        cameraWorldOffset: Offset,
        cameraZoom: Float,
        worldUnitPx: Float,
        density: Float,
        isInspectionMode: Boolean,
    ) {
        if (isInspectionMode) return
        if (!initialized) {
            initialized = true
            lastNanos = nowNanos
            lastAmbientSec = ambientSec
            lastCamWorld = cameraWorldOffset
            return
        }

        val elapsedNanos = nowNanos - lastNanos
        val camChanged = cameraWorldOffset != lastCamWorld
        val ambientChanged = ambientSec != lastAmbientSec
        if (elapsedNanos < SAME_FRAME_DEDUP_NANOS && !camChanged && !ambientChanged) return

        val rawDt = elapsedNanos / NANOS_PER_SECOND_F
        if (rawDt <= 0.0002f) return

        val safeZoom = cameraZoom.coerceIn(0.40f, 2.25f)
        val dWorldX = cameraWorldOffset.x - lastCamWorld.x
        val dWorldY = cameraWorldOffset.y - lastCamWorld.y
        val dScreenX = dWorldX * worldUnitPx * safeZoom
        val dScreenY = dWorldY * worldUnitPx * safeZoom

        if (rawDt > DISCONTINUITY_DT_SEC) {
            lastNanos = nowNanos
            lastAmbientSec = ambientSec
            lastCamWorld = cameraWorldOffset
            airVxPxPerSec = 0f
            airVyPxPerSec = 0f
            airTiltX = 0f
            airTiltY = 0f
            airSpeedNorm = 0f
            wakeStrength = 0f
            wakeActive = false
            return
        }

        val dt = rawDt.coerceAtMost(MAX_STEP_DT_SEC)
        val safeDensity = density.coerceAtLeast(1f)
        val jumpDistPx = hypot(dScreenX, dScreenY)
        val isTeleport = jumpDistPx > AIR_TELEPORT_THRESHOLD_DP * safeDensity

        scrolledPxX += dScreenX
        scrolledPxY += dScreenY

        val maxVelPx = AIR_MAX_VELOCITY_DP_PER_SEC * safeDensity
        val normVelPx = AIR_NORM_VELOCITY_DP_PER_SEC * safeDensity

        val targetVx = if (isTeleport) 0f else (-dScreenX / dt).coerceIn(-maxVelPx, maxVelPx)
        val targetVy = if (isTeleport) 0f else (-dScreenY / dt).coerceIn(-maxVelPx, maxVelPx)

        val targetMag = hypot(targetVx, targetVy)
        val currentMag = hypot(airVxPxPerSec, airVyPxPerSec)
        val responseRate = if (targetMag > currentMag) AIR_ACCEL_RATE else AIR_DECAY_RATE
        val blend = 1f - exp(-dt * responseRate)

        airVxPxPerSec += (targetVx - airVxPxPerSec) * blend
        airVyPxPerSec += (targetVy - airVyPxPerSec) * blend

        inertiaCarryX += airVxPxPerSec * INERTIA_CARRY_GAIN * dt
        inertiaCarryY += airVyPxPerSec * INERTIA_CARRY_GAIN * dt

        airTiltX = (airVxPxPerSec / normVelPx).coerceIn(-1.2f, 1.2f)
        airTiltY = (airVyPxPerSec / normVelPx).coerceIn(-1.2f, 1.2f)
        airSpeedNorm = (hypot(airVxPxPerSec, airVyPxPerSec) / normVelPx).coerceIn(0f, 1.25f)

        if (wakeActive) {
            wakeStrength += (1f - wakeStrength) * (1f - exp(-dt * WAKE_ATTACK_RATE))
        } else if (wakeStrength > 0f) {
            wakeStrength *= exp(-dt * WAKE_DECAY_RATE)
            if (wakeStrength < 0.004f) wakeStrength = 0f
        }

        val hasActiveMotion = airSpeedNorm > 0.01f || wakeStrength > 0.004f
        if (ambientChanged || camChanged || hasActiveMotion) {
            simTimeSec += dt
            integratedAirSpinSec += airSpeedNorm * dt
        }

        lastNanos = nowNanos
        lastAmbientSec = ambientSec
        lastCamWorld = cameraWorldOffset
    }
}

@Composable
fun rememberAperireCanopyAtmosphereState(): AperireCanopyAtmosphereState = remember { AperireCanopyAtmosphereState() }

@Composable
fun AperireCanopyAtmosphereBackdrop(
    state: AperireCanopyAtmosphereState,
    celestial: CelestialLightState,
    ambientSeconds: () -> Float,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    worldUnitPx: Float,
    modifier: Modifier = Modifier,
    intensityScale: Float = 1f,
) {
    val palette = rememberHerbariumPalette(celestial.timeOfDay)
    val isInspectionMode = LocalInspectionMode.current

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                if (size.width <= 1f || size.height <= 1f) {
                    return@drawWithCache onDrawBehind {}
                }
                val scene = buildCachedCanopyBackdropScene(
                    width = size.width,
                    height = size.height,
                    density = density,
                    palette = palette,
                    celestial = celestial,
                    intensityScale = intensityScale,
                )

                onDrawBehind {
                    val ambientSec = ambientSeconds()
                    val camWorld = cameraWorldOffsetProvider()
                    val zoom = cameraZoomProvider()
                    state.step(
                        nowNanos = System.nanoTime(),
                        ambientSec = ambientSec,
                        cameraWorldOffset = camWorld,
                        cameraZoom = zoom,
                        worldUnitPx = worldUnitPx,
                        density = density,
                        isInspectionMode = isInspectionMode,
                    )

                    drawCelestialSkyGlow(
                        glow = scene.skyGlow,
                        simTimeSec = state.simTimeSec,
                        scrolledPxX = state.scrolledPxX,
                        scrolledPxY = state.scrolledPxY,
                    )
                    drawCanopyShadowClusters(
                        clusters = scene.shadowClusters,
                        scene = scene,
                        celestial = celestial,
                        simTimeSec = state.simTimeSec,
                        scrolledPxX = state.scrolledPxX,
                        scrolledPxY = state.scrolledPxY,
                        airTiltX = state.airTiltX,
                        airTiltY = state.airTiltY,
                        zoom = zoom,
                    )
                    drawKomorebiDappledLight(
                        spots = scene.dappledSpots,
                        scene = scene,
                        celestial = celestial,
                        simTimeSec = state.simTimeSec,
                        scrolledPxX = state.scrolledPxX,
                        scrolledPxY = state.scrolledPxY,
                        airTiltX = state.airTiltX,
                        airTiltY = state.airTiltY,
                    )
                    drawCelestialBeams(
                        shafts = scene.lightShafts,
                        celestial = celestial,
                        simTimeSec = state.simTimeSec,
                        scrolledPxX = state.scrolledPxX,
                        scrolledPxY = state.scrolledPxY,
                        airTiltX = state.airTiltX,
                    )
                    // 书墙之下的中景穿插微粒层（白昼丁达尔光尘 / 夜间源氏流萤）
                    if (celestial.timeOfDay == ReadingTimeOfDay.Night) {
                        drawLunarFireflies(
                            fireflies = scene.midFireflies,
                            layer = scene.moteLayer,
                            state = state,
                            wakeRadiusPx = scene.wakeRadiusPx,
                            wakePushPx = scene.wakePushMotePx,
                        )
                    } else {
                        drawTyndallDustMotes(
                            motes = scene.midDustMotes,
                            layer = scene.moteLayer,
                            beams = scene.lightShafts,
                            celestial = celestial,
                            state = state,
                            wakeRadiusPx = scene.wakeRadiusPx,
                            wakePushPx = scene.wakePushMotePx,
                        )
                    }
                }
            },
    )
}

@Composable
fun AperireCanopyAtmosphereForeground(
    state: AperireCanopyAtmosphereState,
    celestial: CelestialLightState,
    ambientSeconds: () -> Float,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    worldUnitPx: Float,
    modifier: Modifier = Modifier,
    veilAlphaScale: Float = 0.78f,
    petalAlphaScale: Float = 0.72f,
) {
    val palette = rememberHerbariumPalette(celestial.timeOfDay)
    val isInspectionMode = LocalInspectionMode.current

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                if (size.width <= 1f || size.height <= 1f) {
                    return@drawWithCache onDrawBehind {}
                }
                val scene = buildCachedCanopyForegroundScene(
                    width = size.width,
                    height = size.height,
                    density = density,
                    palette = palette,
                    celestial = celestial,
                    veilAlphaScale = veilAlphaScale,
                    petalAlphaScale = petalAlphaScale,
                )

                onDrawBehind {
                    val ambientSec = ambientSeconds()
                    val camWorld = cameraWorldOffsetProvider()
                    val zoom = cameraZoomProvider()
                    state.step(
                        nowNanos = System.nanoTime(),
                        ambientSec = ambientSec,
                        cameraWorldOffset = camWorld,
                        cameraZoom = zoom,
                        worldUnitPx = worldUnitPx,
                        density = density,
                        isInspectionMode = isInspectionMode,
                    )

                    drawCelestialBeams(
                        shafts = scene.veilShafts,
                        celestial = celestial,
                        simTimeSec = state.simTimeSec,
                        scrolledPxX = state.scrolledPxX,
                        scrolledPxY = state.scrolledPxY,
                        airTiltX = state.airTiltX,
                    )
                    if (celestial.timeOfDay == ReadingTimeOfDay.Night) {
                        drawLunarFireflies(
                            fireflies = scene.nearFireflies,
                            layer = scene.moteLayer,
                            state = state,
                            wakeRadiusPx = scene.wakeRadiusPx,
                            wakePushPx = scene.wakePushMotePx,
                        )
                    } else {
                        drawTyndallDustMotes(
                            motes = scene.nearDustMotes,
                            layer = scene.moteLayer,
                            beams = scene.referenceBeams,
                            celestial = celestial,
                            state = state,
                            wakeRadiusPx = scene.wakeRadiusPx,
                            wakePushPx = scene.wakePushMotePx,
                        )
                    }
                    drawCanopyDriftingObjects(
                        drifters = scene.drifters,
                        scene = scene,
                        celestial = celestial,
                        state = state,
                        zoom = zoom,
                    )
                }
            },
    )
}

// endregion

// region 2. 2D 树冠图层与四时微粒生态规格定义

@Immutable
private data class CanopyClusterSpec(
    val variantIndex: Int,
    val tileXRatio: Float,
    val tileYRatio: Float,
    val radiusDp: Float,
    val baseRotationDeg: Float,
    val swayAmplitudeDeg: Float,
    val swayPeriodSec: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val alphaWeight: Float,
)

@Immutable
private data class KomorebiSpotSpec(
    val tileXRatio: Float,
    val tileYRatio: Float,
    val radiusRatio: Float,
    val scaleX: Float,
    val scaleY: Float,
    val driftDp: Float,
    val breathPeriodSec: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val isWarm: Boolean,
)

@Immutable
private data class CelestialBeamSpec(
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
private data class DustMoteSpec(
    val xRatio: Float,
    val yRatio: Float,
    val radiusDp: Float,
    val driftSpeedX: Float,
    val driftSpeedY: Float,
    val parallaxFactor: Float,
    val twinkleFreq: Float,
    val wobbleAmpDp: Float,
    val phase: Float,
)

@Immutable
private data class FireflySpec(
    val xRatio: Float,
    val yRatio: Float,
    val haloRadiusDp: Float,
    val parallaxFactor: Float,
    val orbitAmpXDp: Float,
    val orbitAmpYDp: Float,
    val orbitFreqX: Float,
    val orbitFreqY: Float,
    val pulseFreq: Float,
    val driftXDpPerSec: Float,
    val driftYDpPerSec: Float,
    val phase: Float,
)

@Immutable
private data class CanopyDrifterSpec(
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
)

private val CANOPY_CLUSTER_SPECS = listOf(
    CanopyClusterSpec(0, 0.14f, 0.16f, 128f, 12f, 2.8f, 15f, 0.21f, 0.4f, 0.94f),
    CanopyClusterSpec(1, 0.72f, 0.28f, 118f, -24f, 3.2f, 17f, 0.19f, 2.0f, 0.86f),
    CanopyClusterSpec(2, 0.36f, 0.66f, 132f, 38f, 2.4f, 14f, 0.23f, 3.7f, 0.90f),
    CanopyClusterSpec(3, 0.86f, 0.80f, 114f, -48f, 3.0f, 16f, 0.20f, 5.1f, 0.82f),
)

private val KOMOREBI_SPOT_SPECS = listOf(
    KomorebiSpotSpec(0.24f, 0.22f, 0.30f, 1.32f, 0.74f, 9f, 18f, 0.20f, 0.8f, isWarm = true),
    KomorebiSpotSpec(0.80f, 0.36f, 0.28f, 1.24f, 0.78f, 8f, 22f, 0.18f, 2.6f, isWarm = false),
    KomorebiSpotSpec(0.18f, 0.72f, 0.32f, 1.28f, 0.76f, 10f, 20f, 0.22f, 4.1f, isWarm = true),
    KomorebiSpotSpec(0.70f, 0.86f, 0.26f, 1.20f, 0.80f, 8f, 24f, 0.19f, 5.5f, isWarm = false),
)

private val CANOPY_BACKDROP_BEAMS = listOf(
    CelestialBeamSpec(0.24f, 0.38f, 0.24f, 0f, 12f, 20f, 0.08f, 0.3f, 1.00f, useSecondaryTint = false),
    CelestialBeamSpec(0.58f, 0.48f, 0.16f, 1.4f, 10f, 24f, 0.10f, 2.1f, 0.84f, useSecondaryTint = true),
    CelestialBeamSpec(0.86f, 0.60f, 0.22f, -1.2f, 13f, 22f, 0.09f, 3.9f, 0.92f, useSecondaryTint = false),
)

private val CANOPY_VEIL_BEAMS = listOf(
    CelestialBeamSpec(0.30f, 0.36f, 0.22f, 0f, 11f, 20f, 0.11f, 0.3f, 1.00f, useSecondaryTint = false),
    CelestialBeamSpec(0.78f, 0.56f, 0.18f, -0.9f, 12f, 22f, 0.12f, 3.9f, 0.80f, useSecondaryTint = false),
)

private val MID_DUST_MOTE_SPECS = listOf(
    DustMoteSpec(0.14f, 0.18f, 2.6f, 1.4f, -1.8f, 0.64f, 0.85f, 8f, 0.2f),
    DustMoteSpec(0.34f, 0.32f, 2.1f, -1.1f, -1.4f, 0.68f, 1.12f, 7f, 1.5f),
    DustMoteSpec(0.56f, 0.22f, 3.0f, 1.2f, -2.1f, 0.72f, 0.76f, 9f, 2.7f),
    DustMoteSpec(0.78f, 0.40f, 2.3f, -1.4f, -1.5f, 0.66f, 0.98f, 8f, 3.9f),
    DustMoteSpec(0.22f, 0.58f, 2.8f, 1.0f, -1.9f, 0.74f, 0.82f, 10f, 4.6f),
    DustMoteSpec(0.64f, 0.68f, 2.2f, -1.2f, -1.6f, 0.70f, 1.05f, 7f, 5.4f),
    DustMoteSpec(0.42f, 0.84f, 2.9f, 1.3f, -1.7f, 0.65f, 0.90f, 9f, 1.1f),
    DustMoteSpec(0.86f, 0.78f, 2.4f, -0.9f, -2.0f, 0.75f, 0.88f, 8f, 3.2f),
)

private val NEAR_DUST_MOTE_SPECS = listOf(
    DustMoteSpec(0.24f, 0.28f, 3.3f, 1.8f, -2.2f, 1.14f, 0.94f, 11f, 0.9f),
    DustMoteSpec(0.72f, 0.46f, 2.9f, -1.5f, -1.9f, 1.18f, 1.08f, 10f, 2.4f),
    DustMoteSpec(0.38f, 0.72f, 3.5f, 1.6f, -2.4f, 1.16f, 0.82f, 12f, 4.1f),
    DustMoteSpec(0.84f, 0.84f, 3.0f, -1.3f, -2.0f, 1.20f, 1.02f, 9f, 5.7f),
)

private val MID_FIREFLY_SPECS = listOf(
    FireflySpec(0.20f, 0.26f, 11.5f, 0.66f, 26f, 18f, 0.34f, 0.47f, 0.58f, 2.4f, -1.2f, 0.3f),
    FireflySpec(0.74f, 0.34f, 10.0f, 0.72f, 22f, 24f, 0.41f, 0.29f, 0.52f, -2.0f, -1.6f, 2.1f),
    FireflySpec(0.36f, 0.70f, 12.0f, 0.68f, 28f, 20f, 0.31f, 0.43f, 0.64f, 1.8f, -1.4f, 3.9f),
    FireflySpec(0.82f, 0.78f, 10.5f, 0.76f, 24f, 22f, 0.38f, 0.33f, 0.48f, -2.2f, -1.0f, 5.2f),
)

private val NEAR_FIREFLY_SPECS = listOf(
    FireflySpec(0.28f, 0.46f, 14.5f, 1.15f, 30f, 22f, 0.36f, 0.45f, 0.55f, 2.6f, -1.5f, 1.2f),
    FireflySpec(0.70f, 0.64f, 13.5f, 1.20f, 28f, 25f, 0.33f, 0.39f, 0.61f, -2.4f, -1.8f, 4.5f),
)

private fun seasonalDrifterSpecsFor(timeOfDay: ReadingTimeOfDay): List<CanopyDrifterSpec> = when (timeOfDay) {
    ReadingTimeOfDay.Dawn -> listOf(
        CanopyDrifterSpec(0, 0.14f, 0.16f, 19.5f, 8.6f, -1.8f, 1.12f, 16f, 0.56f, 0.76f, -0.38f, 0.4f, 0),
        CanopyDrifterSpec(1, 0.84f, 0.26f, 21.0f, 7.6f, -1.4f, 1.18f, 18f, 0.48f, 0.66f, 0.44f, 1.8f, 1),
        CanopyDrifterSpec(2, 0.46f, 0.44f, 17.5f, 9.2f, -1.6f, 1.09f, 15f, 0.60f, 0.82f, -0.24f, 3.1f, 2),
        CanopyDrifterSpec(0, 0.22f, 0.68f, 20.0f, 8.2f, -1.2f, 1.21f, 17f, 0.52f, 0.72f, 0.32f, 4.5f, 0),
        CanopyDrifterSpec(1, 0.76f, 0.82f, 21.5f, 7.9f, -1.9f, 1.24f, 18f, 0.50f, 0.68f, -0.42f, 5.4f, 1),
    )

    ReadingTimeOfDay.Day -> listOf(
        CanopyDrifterSpec(0, 0.12f, 0.14f, 19.5f, 8.8f, -1.6f, 1.12f, 16f, 0.56f, 0.78f, -0.36f, 0.4f, 0),
        CanopyDrifterSpec(1, 0.84f, 0.28f, 21.0f, 7.6f, 1.4f, 1.18f, 18f, 0.48f, 0.68f, 0.46f, 1.8f, 1),
        CanopyDrifterSpec(2, 0.46f, 0.44f, 18.0f, 9.2f, -1.4f, 1.10f, 15f, 0.60f, 0.82f, -0.24f, 2.9f, 2),
        CanopyDrifterSpec(0, 0.20f, 0.66f, 19.5f, 8.4f, 1.5f, 1.21f, 17f, 0.52f, 0.74f, 0.30f, 4.3f, 0),
        CanopyDrifterSpec(1, 0.76f, 0.82f, 20.5f, 8.0f, -1.6f, 1.22f, 17f, 0.50f, 0.70f, -0.38f, 5.2f, 1),
    )

    ReadingTimeOfDay.Dusk -> listOf(
        CanopyDrifterSpec(0, 0.14f, 0.14f, 19.5f, 8.6f, 1.8f, 1.12f, 16f, 0.54f, 0.74f, -0.34f, 0.5f, 0),
        CanopyDrifterSpec(1, 0.80f, 0.26f, 21.0f, 7.8f, 1.5f, 1.18f, 17f, 0.50f, 0.68f, 0.42f, 1.7f, 1),
        CanopyDrifterSpec(2, 0.44f, 0.46f, 18.5f, 8.9f, 1.5f, 1.10f, 15f, 0.58f, 0.80f, -0.26f, 3.0f, 2),
        CanopyDrifterSpec(0, 0.20f, 0.68f, 20.5f, 8.0f, 1.9f, 1.22f, 18f, 0.48f, 0.68f, 0.38f, 4.4f, 0),
        CanopyDrifterSpec(1, 0.74f, 0.82f, 20.0f, 8.3f, 1.6f, 1.16f, 16f, 0.52f, 0.74f, -0.36f, 5.5f, 2),
    )

    ReadingTimeOfDay.Night -> listOf(
        CanopyDrifterSpec(0, 0.16f, 0.18f, 18.5f, 6.4f, -1.0f, 1.11f, 14f, 0.46f, 0.62f, -0.30f, 0.6f, 0),
        CanopyDrifterSpec(1, 0.82f, 0.34f, 20.0f, 5.8f, 0.9f, 1.16f, 16f, 0.42f, 0.56f, 0.38f, 2.1f, 1),
        CanopyDrifterSpec(2, 0.34f, 0.66f, 17.5f, 6.8f, -1.1f, 1.14f, 15f, 0.48f, 0.64f, -0.22f, 3.8f, 2),
        CanopyDrifterSpec(1, 0.74f, 0.84f, 19.0f, 6.1f, 1.0f, 1.20f, 15f, 0.44f, 0.58f, 0.32f, 5.1f, 0),
    )
}

// endregion

// region 3. 缓存场景构建与 120Hz 零分配绘制

private class CachedSkyGlow(
    val anchorX: Float,
    val anchorY: Float,
    val radiusPx: Float,
    val driftPx: Float,
    val brush: Brush,
)

private class CachedCanopyCluster(
    val spec: CanopyClusterSpec,
    val baseX: Float,
    val baseY: Float,
    val swayFreq: Float,
    val bitmap: ImageBitmap,
    val drawOffset: Offset,
)

private class CachedKomorebiSpot(
    val baseX: Float,
    val baseY: Float,
    val radiusPx: Float,
    val scaleX: Float,
    val scaleY: Float,
    val driftPx: Float,
    val breathFreq: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val brush: Brush,
)

private class CachedCelestialBeam(
    val centerX: Float,
    val centerY: Float,
    val halfWidthPx: Float,
    val halfLengthPx: Float,
    val angleOffsetDeg: Float,
    val driftPx: Float,
    val breathFreq: Float,
    val parallaxFactor: Float,
    val phase: Float,
    val brush: Brush,
)

private class CachedDustMote(
    val spec: DustMoteSpec,
    val initialX: Float,
    val initialY: Float,
    val radiusPx: Float,
    val driftPxX: Float,
    val driftPxY: Float,
    val wobblePx: Float,
    val brush: Brush,
)

private class CachedFirefly(
    val spec: FireflySpec,
    val initialX: Float,
    val initialY: Float,
    val haloRadiusPx: Float,
    val coreRadiusPx: Float,
    val orbitAmpXPx: Float,
    val orbitAmpYPx: Float,
    val driftPxX: Float,
    val driftPxY: Float,
    val haloBrush: Brush,
    val coreColor: Color,
)

private class CachedMoteLayerMetrics(
    val width: Float,
    val height: Float,
    val wrapWidth: Float,
    val wrapHeight: Float,
    val wrapMarginPx: Float,
    val edgeFadePx: Float,
)

private class CachedCanopyBackdropScene(
    val tileWidth: Float,
    val tileHeight: Float,
    val canopyMarginPx: Float,
    val spotMarginPx: Float,
    val spotTileWidth: Float,
    val spotTileHeight: Float,
    val breezeShiftPx: Float,
    val wakeRadiusPx: Float,
    val wakePushMotePx: Float,
    val skyGlow: CachedSkyGlow,
    val shadowClusters: List<CachedCanopyCluster>,
    val dappledSpots: List<CachedKomorebiSpot>,
    val lightShafts: List<CachedCelestialBeam>,
    val moteLayer: CachedMoteLayerMetrics,
    val midDustMotes: List<CachedDustMote>,
    val midFireflies: List<CachedFirefly>,
)

private class CachedCanopyDrifter(
    val spec: CanopyDrifterSpec,
    val initialX: Float,
    val initialY: Float,
    val fallSpeedPx: Float,
    val glideDriftPx: Float,
    val pendulumAmpPx: Float,
    val shadowDistancePx: Float,
    val drawOffset: Offset,
    val litBitmap: ImageBitmap,
    val shadowBitmap: ImageBitmap,
    val litGlowBitmap: ImageBitmap,
    val dropShadowBitmap: ImageBitmap?,
)

private class CachedCanopyForegroundScene(
    val width: Float,
    val height: Float,
    val wrapWidth: Float,
    val wrapHeight: Float,
    val wrapMarginPx: Float,
    val edgeFadePx: Float,
    val wakeRadiusPx: Float,
    val wakePushMotePx: Float,
    val wakePushLeafPx: Float,
    val veilShafts: List<CachedCelestialBeam>,
    val referenceBeams: List<CachedCelestialBeam>,
    val moteLayer: CachedMoteLayerMetrics,
    val nearDustMotes: List<CachedDustMote>,
    val nearFireflies: List<CachedFirefly>,
    val drifters: List<CachedCanopyDrifter>,
)

private fun buildCelestialBeams(
    specs: List<CelestialBeamSpec>,
    width: Float,
    height: Float,
    density: Float,
    primaryTint: Color,
    secondaryTint: Color,
    basePeakAlpha: Float,
    widthScale: Float,
): List<CachedCelestialBeam> {
    val diagonal = hypot(width, height)
    val halfLengthPx = diagonal * 0.78f
    return specs.map { spec ->
        val tint = if (spec.useSecondaryTint) secondaryTint else primaryTint
        val halfWidthPx = width * spec.widthRatio * widthScale * 0.5f
        val peakAlpha = basePeakAlpha * spec.alphaWeight
        CachedCelestialBeam(
            centerX = width * spec.centerXRatio,
            centerY = height * spec.centerYRatio,
            halfWidthPx = halfWidthPx,
            halfLengthPx = halfLengthPx,
            angleOffsetDeg = spec.angleOffsetDeg,
            driftPx = spec.driftDp * density,
            breathFreq = TWO_PI / spec.breathPeriodSec,
            parallaxFactor = spec.parallaxFactor,
            phase = spec.phase,
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.22f to tint.copy(alpha = peakAlpha * 0.65f),
                    0.50f to tint.copy(alpha = peakAlpha),
                    0.78f to tint.copy(alpha = peakAlpha * 0.65f),
                    1.00f to Color.Transparent,
                ),
                start = Offset(-halfWidthPx, 0f),
                end = Offset(halfWidthPx, 0f),
            ),
        )
    }
}

private fun buildCachedDustMotes(
    specs: List<DustMoteSpec>,
    layer: CachedMoteLayerMetrics,
    density: Float,
    palette: HerbariumPalette,
    alphaScale: Float,
): List<CachedDustMote> = specs.map { spec ->
    val radiusPx = spec.radiusDp * density
    val coreAlpha = (if (palette.isDarkSurface) 0.90f else 0.78f) * alphaScale
    val haloAlpha = (if (palette.isDarkSurface) 0.36f else 0.28f) * alphaScale
    CachedDustMote(
        spec = spec,
        initialX = layer.wrapWidth * spec.xRatio,
        initialY = layer.wrapHeight * spec.yRatio,
        radiusPx = radiusPx,
        driftPxX = spec.driftSpeedX * density,
        driftPxY = spec.driftSpeedY * density,
        wobblePx = spec.wobbleAmpDp * density,
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to palette.moteGlowCore.copy(alpha = coreAlpha),
                0.35f to palette.moteGlowHalo.copy(alpha = haloAlpha),
                1.00f to Color.Transparent,
            ),
            center = Offset.Zero,
            radius = radiusPx,
        ),
    )
}

private fun buildCachedFireflies(
    specs: List<FireflySpec>,
    layer: CachedMoteLayerMetrics,
    density: Float,
    palette: HerbariumPalette,
    alphaScale: Float,
): List<CachedFirefly> = specs.map { spec ->
    val haloRadiusPx = spec.haloRadiusDp * density
    val coreRadiusPx = (spec.haloRadiusDp * 0.16f).coerceAtLeast(1.4f) * density
    val haloPeak = (if (palette.isDarkSurface) 0.54f else 0.42f) * alphaScale
    val midPeak = (if (palette.isDarkSurface) 0.22f else 0.16f) * alphaScale
    CachedFirefly(
        spec = spec,
        initialX = layer.wrapWidth * spec.xRatio,
        initialY = layer.wrapHeight * spec.yRatio,
        haloRadiusPx = haloRadiusPx,
        coreRadiusPx = coreRadiusPx,
        orbitAmpXPx = spec.orbitAmpXDp * density,
        orbitAmpYPx = spec.orbitAmpYDp * density,
        driftPxX = spec.driftXDpPerSec * density,
        driftPxY = spec.driftYDpPerSec * density,
        haloBrush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to palette.fireflyCore.copy(alpha = haloPeak),
                0.32f to palette.fireflyHalo.copy(alpha = midPeak),
                1.00f to Color.Transparent,
            ),
            center = Offset.Zero,
            radius = haloRadiusPx,
        ),
        coreColor = palette.fireflyCore.copy(alpha = (if (palette.isDarkSurface) 0.92f else 0.80f) * alphaScale),
    )
}

private fun buildCachedCanopyBackdropScene(
    width: Float,
    height: Float,
    density: Float,
    palette: HerbariumPalette,
    celestial: CelestialLightState,
    intensityScale: Float,
): CachedCanopyBackdropScene {
    val minDim = minOf(width, height)
    val maxDim = maxOf(width, height)
    val clampedScale = intensityScale.coerceIn(0.4f, 1.2f)

    val canopyMarginPx = CANOPY_MAX_CLUSTER_RADIUS_DP * density * CANOPY_WRAP_STRETCH_MARGIN
    val tileWidth = width + canopyMarginPx * 2f
    val tileHeight = height + canopyMarginPx * 2f

    val spotMarginPx = minDim * 0.42f
    val spotTileWidth = width + spotMarginPx * 2f
    val spotTileHeight = height + spotMarginPx * 2f

    val glowRadiusPx = maxDim * (if (celestial.isLunar) 0.62f else 0.76f)
    val glowPeakAlpha = (if (palette.isDarkSurface) 0.16f else 0.24f) * celestial.glowIntensity * clampedScale
    val skyGlow = CachedSkyGlow(
        anchorX = width * celestial.sourceAnchorX,
        anchorY = height * celestial.sourceAnchorY,
        radiusPx = glowRadiusPx,
        driftPx = 10f * density,
        brush = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to palette.celestialGlow.copy(alpha = glowPeakAlpha),
                0.42f to palette.celestialGlow.copy(alpha = glowPeakAlpha * 0.42f),
                1.00f to Color.Transparent,
            ),
            center = Offset.Zero,
            radius = glowRadiusPx,
        ),
    )

    val rasterDensity = Density(density)
    val coreShadow = palette.canopyShadowCore.copy(alpha = palette.canopyShadowCore.alpha * clampedScale)
    val penumbraShadow = palette.canopyShadowPenumbra.copy(alpha = palette.canopyShadowPenumbra.alpha * clampedScale)
    val shadowClusters = CANOPY_CLUSTER_SPECS.map { spec ->
        val radiusPx = spec.radiusDp * density
        val (bitmap, drawOffset) = rasterizeCanopyShadowCluster(
            timeOfDay = palette.timeOfDay,
            variantIndex = spec.variantIndex,
            radiusPx = radiusPx,
            density = rasterDensity,
            coreColor = coreShadow,
            penumbraColor = penumbraShadow,
        )
        CachedCanopyCluster(
            spec = spec,
            baseX = tileWidth * spec.tileXRatio,
            baseY = tileHeight * spec.tileYRatio,
            swayFreq = TWO_PI / spec.swayPeriodSec,
            bitmap = bitmap,
            drawOffset = drawOffset,
        )
    }

    val spotPeakAlpha = (if (palette.isDarkSurface) 0.14f else 0.20f) * celestial.glowIntensity * clampedScale
    val dappledSpots = KOMOREBI_SPOT_SPECS.map { spec ->
        val tint = if (spec.isWarm) palette.goboWarm else palette.goboCool
        val radiusPx = minDim * spec.radiusRatio
        CachedKomorebiSpot(
            baseX = spotTileWidth * spec.tileXRatio,
            baseY = spotTileHeight * spec.tileYRatio,
            radiusPx = radiusPx,
            scaleX = spec.scaleX,
            scaleY = spec.scaleY,
            driftPx = spec.driftDp * density,
            breathFreq = TWO_PI / spec.breathPeriodSec,
            parallaxFactor = spec.parallaxFactor,
            phase = spec.phase,
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to tint.copy(alpha = spotPeakAlpha),
                    0.46f to tint.copy(alpha = spotPeakAlpha * 0.46f),
                    1.00f to Color.Transparent,
                ),
                center = Offset.Zero,
                radius = radiusPx,
            ),
        )
    }

    val shaftPeakAlpha = (if (palette.isDarkSurface) 0.19f else 0.28f) * celestial.glowIntensity * clampedScale
    val lightShafts = buildCelestialBeams(
        specs = CANOPY_BACKDROP_BEAMS,
        width = width,
        height = height,
        density = density,
        primaryTint = palette.sunbeamPrimary,
        secondaryTint = palette.sunbeamSecondary,
        basePeakAlpha = shaftPeakAlpha,
        widthScale = celestial.shaftWidthScale,
    )

    val moteMarginPx = MOTE_WRAP_MARGIN_DP * density
    val moteLayer = CachedMoteLayerMetrics(
        width = width,
        height = height,
        wrapWidth = width + moteMarginPx * 2f,
        wrapHeight = height + moteMarginPx * 2f,
        wrapMarginPx = moteMarginPx,
        edgeFadePx = MOTE_EDGE_FADE_DP * density,
    )
    val isNight = palette.timeOfDay == ReadingTimeOfDay.Night
    val midDustMotes = if (isNight) {
        emptyList()
    } else {
        buildCachedDustMotes(MID_DUST_MOTE_SPECS, moteLayer, density, palette, alphaScale = clampedScale * 0.90f)
    }
    val midFireflies = if (isNight) {
        buildCachedFireflies(MID_FIREFLY_SPECS, moteLayer, density, palette, alphaScale = clampedScale * 0.86f)
    } else {
        emptyList()
    }

    return CachedCanopyBackdropScene(
        tileWidth = tileWidth,
        tileHeight = tileHeight,
        canopyMarginPx = canopyMarginPx,
        spotMarginPx = spotMarginPx,
        spotTileWidth = spotTileWidth,
        spotTileHeight = spotTileHeight,
        breezeShiftPx = 6f * density,
        wakeRadiusPx = WAKE_RADIUS_DP * density,
        wakePushMotePx = WAKE_PUSH_MOTE_DP * density * 0.65f,
        skyGlow = skyGlow,
        shadowClusters = shadowClusters,
        dappledSpots = dappledSpots,
        lightShafts = lightShafts,
        moteLayer = moteLayer,
        midDustMotes = midDustMotes,
        midFireflies = midFireflies,
    )
}

private fun buildCachedCanopyForegroundScene(
    width: Float,
    height: Float,
    density: Float,
    palette: HerbariumPalette,
    celestial: CelestialLightState,
    veilAlphaScale: Float,
    petalAlphaScale: Float,
): CachedCanopyForegroundScene {
    val wrapMarginPx = PETAL_WRAP_MARGIN_DP * density
    val wrapWidth = width + wrapMarginPx * 2f
    val wrapHeight = height + wrapMarginPx * 2f
    val edgeFadePx = PETAL_EDGE_FADE_DP * density

    val veilPeakAlpha = (if (palette.isDarkSurface) 0.045f else 0.065f) *
        celestial.glowIntensity * veilAlphaScale.coerceIn(0f, 1.2f)
    val veilShafts = buildCelestialBeams(
        specs = CANOPY_VEIL_BEAMS,
        width = width,
        height = height,
        density = density,
        primaryTint = palette.veilTint,
        secondaryTint = palette.sunbeamSecondary,
        basePeakAlpha = veilPeakAlpha,
        widthScale = celestial.shaftWidthScale,
    )
    // 与 Backdrop 对齐的光束走廊几何，用于精准计算前景微粒/叶片的光束穿透闪耀
    val referenceBeams = buildCelestialBeams(
        specs = CANOPY_BACKDROP_BEAMS,
        width = width,
        height = height,
        density = density,
        primaryTint = Color.Transparent,
        secondaryTint = Color.Transparent,
        basePeakAlpha = 0f,
        widthScale = celestial.shaftWidthScale,
    )

    val moteMarginPx = MOTE_WRAP_MARGIN_DP * density
    val moteLayer = CachedMoteLayerMetrics(
        width = width,
        height = height,
        wrapWidth = width + moteMarginPx * 2f,
        wrapHeight = height + moteMarginPx * 2f,
        wrapMarginPx = moteMarginPx,
        edgeFadePx = MOTE_EDGE_FADE_DP * density,
    )
    val clampedPetalScale = petalAlphaScale.coerceIn(0f, 1.2f)
    val isNight = palette.timeOfDay == ReadingTimeOfDay.Night
    val nearDustMotes = if (isNight) {
        emptyList()
    } else {
        buildCachedDustMotes(NEAR_DUST_MOTE_SPECS, moteLayer, density, palette, alphaScale = clampedPetalScale)
    }
    val nearFireflies = if (isNight) {
        buildCachedFireflies(NEAR_FIREFLY_SPECS, moteLayer, density, palette, alphaScale = clampedPetalScale)
    } else {
        emptyList()
    }

    val rasterDensity = Density(density)
    val drifters = seasonalDrifterSpecsFor(palette.timeOfDay).map { spec ->
        val (litBase, shadowBase) = when (spec.tintSlot) {
            0 -> palette.petalPrimaryLit to palette.petalPrimaryShadow
            1 -> palette.petalSecondaryLit to palette.petalSecondaryShadow
            else -> palette.petalAccentLit to palette.petalAccentShadow
        }
        val radiusPx = spec.radiusDp * density
        val rasterized = rasterizeSeasonalLeafSprites(
            density = rasterDensity,
            timeOfDay = palette.timeOfDay,
            variantIndex = spec.variantIndex,
            radiusPx = radiusPx,
            litBase = litBase,
            shadowBase = shadowBase,
            palette = palette,
            alphaScale = clampedPetalScale,
        )

        CachedCanopyDrifter(
            spec = spec,
            initialX = wrapWidth * spec.xRatio,
            initialY = wrapHeight * spec.yRatio,
            fallSpeedPx = spec.fallSpeedDpPerSec * density,
            glideDriftPx = spec.glideDriftDpPerSec * density,
            pendulumAmpPx = spec.pendulumAmpDp * density,
            shadowDistancePx = 7.4f * density,
            drawOffset = rasterized.drawOffset,
            litBitmap = rasterized.litBitmap,
            shadowBitmap = rasterized.shadowBitmap,
            litGlowBitmap = rasterized.litGlowBitmap,
            dropShadowBitmap = rasterized.dropShadowBitmap,
        )
    }

    return CachedCanopyForegroundScene(
        width = width,
        height = height,
        wrapWidth = wrapWidth,
        wrapHeight = wrapHeight,
        wrapMarginPx = wrapMarginPx,
        edgeFadePx = edgeFadePx,
        wakeRadiusPx = WAKE_RADIUS_DP * density,
        wakePushMotePx = WAKE_PUSH_MOTE_DP * density,
        wakePushLeafPx = WAKE_PUSH_LEAF_DP * density,
        veilShafts = veilShafts,
        referenceBeams = referenceBeams,
        moteLayer = moteLayer,
        nearDustMotes = nearDustMotes,
        nearFireflies = nearFireflies,
        drifters = drifters,
    )
}

private fun DrawScope.drawCelestialSkyGlow(
    glow: CachedSkyGlow,
    simTimeSec: Float,
    scrolledPxX: Float,
    scrolledPxY: Float,
) {
    val breath = 0.90f + 0.10f * sin(simTimeSec * 0.24f)
    val x = glow.anchorX + cos(simTimeSec * 0.16f) * glow.driftPx - (scrolledPxX * 0.015f).coerceIn(-24f, 24f)
    val y = glow.anchorY + sin(simTimeSec * 0.19f) * glow.driftPx * 0.5f - (scrolledPxY * 0.012f).coerceIn(-18f, 18f)
    withTransform({
        translate(left = x, top = y)
    }) {
        drawCircle(
            brush = glow.brush,
            radius = glow.radiusPx,
            center = Offset.Zero,
            alpha = breath,
        )
    }
}

private fun DrawScope.drawCanopyShadowClusters(
    clusters: List<CachedCanopyCluster>,
    scene: CachedCanopyBackdropScene,
    celestial: CelestialLightState,
    simTimeSec: Float,
    scrolledPxX: Float,
    scrolledPxY: Float,
    airTiltX: Float,
    airTiltY: Float,
    zoom: Float,
) {
    val depthScale = (1f + (zoom.coerceIn(0.45f, 2.15f) - 1f) * 0.12f).coerceIn(0.88f, 1.18f)
    val stretchY = celestial.shadowStretch
    val beamDeg = celestial.beamAngleDeg

    for (cluster in clusters) {
        val spec = cluster.spec
        val breezeWave = sin(simTimeSec * cluster.swayFreq + spec.phase)
        val rippleWave = cos(simTimeSec * cluster.swayFreq * 1.45f + spec.phase)

        val x = wrapCoordinate(
            value = cluster.baseX - scrolledPxX * spec.parallaxFactor + breezeWave * scene.breezeShiftPx,
            span = scene.tileWidth,
        ) - scene.canopyMarginPx
        val y = wrapCoordinate(
            value = cluster.baseY - scrolledPxY * spec.parallaxFactor + rippleWave * scene.breezeShiftPx * 0.65f,
            span = scene.tileHeight,
        ) - scene.canopyMarginPx

        val swayDeg = breezeWave * spec.swayAmplitudeDeg + (-airTiltX * 2.2f + airTiltY * 1.0f)
        val alphaMod = spec.alphaWeight * (0.90f + 0.10f * rippleWave)

        withTransform({
            translate(left = x, top = y)
            rotate(degrees = beamDeg, pivot = Offset.Zero)
            scale(scaleX = depthScale, scaleY = depthScale * stretchY, pivot = Offset.Zero)
            rotate(degrees = spec.baseRotationDeg - beamDeg + swayDeg, pivot = Offset.Zero)
        }) {
            drawImage(
                image = cluster.bitmap,
                topLeft = cluster.drawOffset,
                alpha = alphaMod,
            )
        }
    }
}

private fun DrawScope.drawKomorebiDappledLight(
    spots: List<CachedKomorebiSpot>,
    scene: CachedCanopyBackdropScene,
    celestial: CelestialLightState,
    simTimeSec: Float,
    scrolledPxX: Float,
    scrolledPxY: Float,
    airTiltX: Float,
    airTiltY: Float,
) {
    val lightAngle = celestial.beamAngleDeg
    val stretchY = 0.85f + (celestial.shadowStretch - 1f) * 0.65f
    val airShiftX = airTiltX * scene.breezeShiftPx * 0.7f
    val airShiftY = airTiltY * scene.breezeShiftPx * 0.5f

    for (patch in spots) {
        val breathWave = sin(simTimeSec * patch.breathFreq + patch.phase)
        val driftWave = cos(simTimeSec * patch.breathFreq * 0.72f + patch.phase)
        val x = wrapCoordinate(
            value = patch.baseX - scrolledPxX * patch.parallaxFactor + driftWave * patch.driftPx + airShiftX,
            span = scene.spotTileWidth,
        ) - scene.spotMarginPx
        val y = wrapCoordinate(
            value = patch.baseY - scrolledPxY * patch.parallaxFactor + breathWave * patch.driftPx * 0.65f + airShiftY,
            span = scene.spotTileHeight,
        ) - scene.spotMarginPx
        val alphaMod = 0.84f + 0.16f * breathWave

        withTransform({
            translate(left = x, top = y)
            rotate(degrees = lightAngle + driftWave * 1.4f, pivot = Offset.Zero)
            scale(scaleX = patch.scaleX, scaleY = patch.scaleY * stretchY, pivot = Offset.Zero)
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

private fun DrawScope.drawCelestialBeams(
    shafts: List<CachedCelestialBeam>,
    celestial: CelestialLightState,
    simTimeSec: Float,
    scrolledPxX: Float,
    scrolledPxY: Float,
    airTiltX: Float,
) {
    val lateralMargin = size.width * 0.32f + size.height * 0.34f
    val lateralSpan = size.width + lateralMargin * 2f
    val normalShift = projectCelestialBeamNormalShift(
        scrolledPxX = scrolledPxX,
        scrolledPxY = scrolledPxY,
        beamAngleDeg = celestial.beamAngleDeg,
    )
    val windTiltDeg = airTiltX * 0.85f

    for (shaft in shafts) {
        val breathWave = sin(simTimeSec * shaft.breathFreq + shaft.phase)
        val driftWave = cos(simTimeSec * shaft.breathFreq * 0.68f + shaft.phase)
        val x = wrapCoordinate(
            value = shaft.centerX + driftWave * shaft.driftPx - normalShift * shaft.parallaxFactor + lateralMargin,
            span = lateralSpan,
        ) - lateralMargin
        val alphaMod = 0.88f + 0.12f * breathWave

        withTransform({
            translate(left = x, top = shaft.centerY)
            rotate(degrees = celestial.beamAngleDeg + shaft.angleOffsetDeg + driftWave * 0.6f + windTiltDeg, pivot = Offset.Zero)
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

private fun DrawScope.drawTyndallDustMotes(
    motes: List<CachedDustMote>,
    layer: CachedMoteLayerMetrics,
    beams: List<CachedCelestialBeam>,
    celestial: CelestialLightState,
    state: AperireCanopyAtmosphereState,
    wakeRadiusPx: Float,
    wakePushPx: Float,
) {
    if (motes.isEmpty()) return
    val simSec = state.simTimeSec
    val normalShift = projectCelestialBeamNormalShift(
        scrolledPxX = state.scrolledPxX,
        scrolledPxY = state.scrolledPxY,
        beamAngleDeg = celestial.beamAngleDeg,
    )
    val lateralMargin = size.width * 0.32f + size.height * 0.34f
    val lateralSpan = size.width + lateralMargin * 2f

    for (mote in motes) {
        val spec = mote.spec
        val wobbleX = sin(simSec * spec.twinkleFreq * 0.55f + spec.phase) * mote.wobblePx
        val wobbleY = cos(simSec * spec.twinkleFreq * 0.42f + spec.phase) * mote.wobblePx * 0.72f
        val baseX = wrapCoordinate(
            value = mote.initialX +
                simSec * mote.driftPxX +
                wobbleX -
                state.scrolledPxX * spec.parallaxFactor +
                state.inertiaCarryX * spec.parallaxFactor * 0.85f,
            span = layer.wrapWidth,
        ) - layer.wrapMarginPx
        val baseY = wrapCoordinate(
            value = mote.initialY +
                simSec * mote.driftPxY +
                wobbleY -
                state.scrolledPxY * spec.parallaxFactor +
                state.inertiaCarryY * spec.parallaxFactor * 0.85f,
            span = layer.wrapHeight,
        ) - layer.wrapMarginPx

        val wake = computeTouchWakeOffset(
            x = baseX,
            y = baseY,
            wakeX = state.wakeX,
            wakeY = state.wakeY,
            wakeDirX = state.wakeDirX,
            wakeDirY = state.wakeDirY,
            wakeStrength = state.wakeStrength,
            radiusPx = wakeRadiusPx,
            pushScalePx = wakePushPx,
        )
        val x = baseX + wake.x
        val y = baseY + wake.y

        val seamFade = computeWrapSeamFade(x, y, layer.width, layer.height, layer.wrapMarginPx, layer.edgeFadePx)
        if (seamFade <= 0.01f) continue

        val beamExposure = computeBeamExposure(
            x = x,
            y = y,
            beams = beams,
            beamAngleDeg = celestial.beamAngleDeg,
            simTimeSec = simSec,
            normalShift = normalShift,
            lateralMargin = lateralMargin,
            lateralSpan = lateralSpan,
        )
        val twinkle = 0.68f + 0.32f * sin(simSec * spec.twinkleFreq + spec.phase * 2.1f)
        val alpha = (0.07f + 0.74f * beamExposure) * twinkle * seamFade * celestial.glowIntensity
        if (alpha > 0.015f) {
            val radiusScale = 0.84f + 0.28f * beamExposure
            withTransform({
                translate(left = x, top = y)
                scale(scaleX = radiusScale, scaleY = radiusScale, pivot = Offset.Zero)
            }) {
                drawCircle(
                    brush = mote.brush,
                    radius = mote.radiusPx,
                    center = Offset.Zero,
                    alpha = alpha,
                )
            }
        }
    }
}

private fun DrawScope.drawLunarFireflies(
    fireflies: List<CachedFirefly>,
    layer: CachedMoteLayerMetrics,
    state: AperireCanopyAtmosphereState,
    wakeRadiusPx: Float,
    wakePushPx: Float,
) {
    if (fireflies.isEmpty()) return
    val simSec = state.simTimeSec

    for (fly in fireflies) {
        val spec = fly.spec
        val orbitX = sin(simSec * spec.orbitFreqX + spec.phase) * fly.orbitAmpXPx +
            cos(simSec * spec.orbitFreqX * 0.53f + spec.phase * 1.7f) * fly.orbitAmpXPx * 0.45f
        val orbitY = cos(simSec * spec.orbitFreqY + spec.phase * 1.3f) * fly.orbitAmpYPx +
            sin(simSec * spec.orbitFreqY * 0.61f + spec.phase) * fly.orbitAmpYPx * 0.40f

        val baseX = wrapCoordinate(
            value = fly.initialX +
                simSec * fly.driftPxX +
                orbitX -
                state.scrolledPxX * spec.parallaxFactor +
                state.inertiaCarryX * spec.parallaxFactor * 0.70f,
            span = layer.wrapWidth,
        ) - layer.wrapMarginPx
        val baseY = wrapCoordinate(
            value = fly.initialY +
                simSec * fly.driftPxY +
                orbitY -
                state.scrolledPxY * spec.parallaxFactor +
                state.inertiaCarryY * spec.parallaxFactor * 0.70f,
            span = layer.wrapHeight,
        ) - layer.wrapMarginPx

        val wake = computeTouchWakeOffset(
            x = baseX,
            y = baseY,
            wakeX = state.wakeX,
            wakeY = state.wakeY,
            wakeDirX = state.wakeDirX,
            wakeDirY = state.wakeDirY,
            wakeStrength = state.wakeStrength,
            radiusPx = wakeRadiusPx,
            pushScalePx = wakePushPx * 1.15f,
        )
        val x = baseX + wake.x
        val y = baseY + wake.y

        val seamFade = computeWrapSeamFade(x, y, layer.width, layer.height, layer.wrapMarginPx, layer.edgeFadePx)
        if (seamFade <= 0.01f) continue

        val pulse = smoothFireflyPulse(simSec * spec.pulseFreq + spec.phase)
        val haloAlpha = (0.06f + 0.94f * pulse) * seamFade
        val haloScale = 0.76f + 0.34f * pulse
        val coreAlpha = (0.14f + 0.86f * pulse) * seamFade

        withTransform({
            translate(left = x, top = y)
            scale(scaleX = haloScale, scaleY = haloScale, pivot = Offset.Zero)
        }) {
            drawCircle(
                brush = fly.haloBrush,
                radius = fly.haloRadiusPx,
                center = Offset.Zero,
                alpha = haloAlpha,
            )
            drawCircle(
                color = fly.coreColor,
                radius = fly.coreRadiusPx,
                center = Offset.Zero,
                alpha = coreAlpha,
            )
        }
    }
}

private fun DrawScope.drawCanopyDriftingObjects(
    drifters: List<CachedCanopyDrifter>,
    scene: CachedCanopyForegroundScene,
    celestial: CelestialLightState,
    state: AperireCanopyAtmosphereState,
    zoom: Float,
) {
    val simSec = state.simTimeSec
    val airSpin = state.integratedAirSpinSec
    val leafDepthScale = (1f + (zoom.coerceIn(0.45f, 2.15f) - 1f) * 0.16f).coerceIn(0.88f, 1.18f)
    val shadowCastX = celestial.lightDirX * celestial.shadowCastDistance
    val shadowCastY = celestial.lightDirY * celestial.shadowCastDistance
    val normalShift = projectCelestialBeamNormalShift(
        scrolledPxX = state.scrolledPxX,
        scrolledPxY = state.scrolledPxY,
        beamAngleDeg = celestial.beamAngleDeg,
    )
    val lateralMargin = size.width * 0.32f + size.height * 0.34f
    val lateralSpan = size.width + lateralMargin * 2f

    for (drifter in drifters) {
        val spec = drifter.spec
        val pendulumPhase = (simSec + airSpin * 0.22f) * spec.pendulumFreq + spec.phase
        val pendulumSin = sin(pendulumPhase)
        val pendulumCos = cos(pendulumPhase)

        val swayOffsetX = pendulumSin * drifter.pendulumAmpPx
        val liftOffsetY = -abs(pendulumSin) * drifter.pendulumAmpPx * 0.14f

        val baseX = wrapCoordinate(
            value = drifter.initialX +
                simSec * drifter.glideDriftPx +
                swayOffsetX -
                state.scrolledPxX * spec.parallaxFactor +
                state.inertiaCarryX * spec.parallaxFactor,
            span = scene.wrapWidth,
        ) - scene.wrapMarginPx
        val baseY = wrapCoordinate(
            value = drifter.initialY +
                simSec * drifter.fallSpeedPx +
                liftOffsetY -
                state.scrolledPxY * spec.parallaxFactor +
                state.inertiaCarryY * spec.parallaxFactor,
            span = scene.wrapHeight,
        ) - scene.wrapMarginPx

        val wake = computeTouchWakeOffset(
            x = baseX,
            y = baseY,
            wakeX = state.wakeX,
            wakeY = state.wakeY,
            wakeDirX = state.wakeDirX,
            wakeDirY = state.wakeDirY,
            wakeStrength = state.wakeStrength,
            radiusPx = scene.wakeRadiusPx,
            pushScalePx = scene.wakePushLeafPx,
        )
        val x = baseX + wake.x
        val y = baseY + wake.y

        val seamFade = computeWrapSeamFade(x, y, scene.width, scene.height, scene.wrapMarginPx, scene.edgeFadePx)
        if (seamFade <= 0.005f) continue

        val zoneAlpha = computeCanopyRadialSafeAlpha(x, y, scene.width, scene.height) * seamFade
        val beamExposure = computeBeamExposure(
            x = x,
            y = y,
            beams = scene.referenceBeams,
            beamAngleDeg = celestial.beamAngleDeg,
            simTimeSec = simSec,
            normalShift = normalShift,
            lateralMargin = lateralMargin,
            lateralSpan = lateralSpan,
        )

        val windTiltRad = -state.airTiltX * 0.24f + state.airTiltY * 0.08f
        val tumblePhase = (simSec + airSpin * 0.55f) * spec.tumbleFreq + spec.phase
        val rawFacing = cos(tumblePhase)
        val isLitFace = rawFacing >= 0f
        val absFacing = abs(rawFacing)
        val scaleYFactor = when {
            absFacing >= PETAL_EPSILON_TUMBLE_Y -> rawFacing
            isLitFace -> PETAL_EPSILON_TUMBLE_Y
            else -> -PETAL_EPSILON_TUMBLE_Y
        }
        val rotationDeg = (spec.baseTiltRad +
            pendulumCos * 0.36f +
            sin(pendulumPhase * 0.5f) * 0.14f +
            windTiltRad) * RAD_TO_DEG

        // 仅在具备柔影贴图且光线充足时绘制极克制的散焦光学影（绝无硬边廉价投影）
        val dropShadow = drifter.dropShadowBitmap
        if (dropShadow != null) {
            val lunarAttenuation = if (celestial.isLunar) 0.45f else 1f
            val shadowAlpha = zoneAlpha * (0.14f + 0.62f * absFacing) * celestial.glowIntensity * lunarAttenuation
            if (shadowAlpha > 0.01f) {
                val shadowOffsetX = shadowCastX * drifter.shadowDistancePx * leafDepthScale
                val shadowOffsetY = shadowCastY * drifter.shadowDistancePx * leafDepthScale
                withTransform({
                    translate(left = x + shadowOffsetX, top = y + shadowOffsetY)
                    rotate(degrees = rotationDeg, pivot = Offset.Zero)
                    scale(
                        scaleX = 1.06f * leafDepthScale,
                        scaleY = scaleYFactor * 1.06f * leafDepthScale,
                        pivot = Offset.Zero,
                    )
                }) {
                    drawImage(
                        image = dropShadow,
                        topLeft = drifter.drawOffset,
                        alpha = shadowAlpha,
                    )
                }
            }
        }

        val faceBitmap = if (isLitFace) drifter.litBitmap else drifter.shadowBitmap
        withTransform({
            translate(left = x, top = y)
            rotate(degrees = rotationDeg, pivot = Offset.Zero)
            scale(scaleX = leafDepthScale, scaleY = scaleYFactor * leafDepthScale, pivot = Offset.Zero)
        }) {
            drawImage(
                image = faceBitmap,
                topLeft = drifter.drawOffset,
                alpha = zoneAlpha,
            )
            // 光束透光背光闪耀：叶片/冠毛/翅果穿过天光走廊时泛起通透光晕
            if (isLitFace && beamExposure > 0.04f && absFacing > 0.25f) {
                val glintAlpha = beamExposure * absFacing * 0.42f * zoneAlpha * celestial.glowIntensity
                if (glintAlpha > 0.01f) {
                    drawImage(
                        image = drifter.litGlowBitmap,
                        topLeft = drifter.drawOffset,
                        alpha = glintAlpha,
                    )
                }
            }
        }
    }
}

// endregion

// region 4. 光学半影树冠、特种植物精灵烘焙与物理数学工具

private fun rasterizeSeasonalLeafSprites(
    density: Density,
    timeOfDay: ReadingTimeOfDay,
    variantIndex: Int,
    radiusPx: Float,
    litBase: Color,
    shadowBase: Color,
    palette: HerbariumPalette,
    alphaScale: Float,
): RasterizedPetalSprites {
    val petalPath = Path()
    val veinPath = Path()
    buildSeasonalDriftGeometry(
        timeOfDay = timeOfDay,
        variantIndex = variantIndex,
        petalPath = petalPath,
        veinPath = veinPath,
        radiusPx = radiusPx,
    )
    val tipTranslucent = lerp(litBase, palette.petalRimHighlight, 0.36f)
    val shadowTip = lerp(shadowBase, litBase, 0.24f)

    val litBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to litBase.copy(alpha = 0.72f * alphaScale),
            0.56f to lerp(litBase, tipTranslucent, 0.42f).copy(alpha = 0.54f * alphaScale),
            1.00f to tipTranslucent.copy(alpha = 0.34f * alphaScale),
        ),
        start = Offset(-radiusPx * 0.4f, -radiusPx * 0.4f),
        end = Offset(radiusPx, radiusPx * 0.5f),
    )
    val shadowBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to shadowBase.copy(alpha = 0.58f * alphaScale),
            1.00f to shadowTip.copy(alpha = 0.30f * alphaScale),
        ),
        start = Offset(-radiusPx * 0.4f, -radiusPx * 0.4f),
        end = Offset(radiusPx, radiusPx * 0.5f),
    )
    val rimColor = palette.petalRimHighlight.copy(alpha = (if (palette.isDarkSurface) 0.32f else 0.46f) * alphaScale)
    val veinColor = palette.petalRimHighlight.copy(alpha = (if (palette.isDarkSurface) 0.28f else 0.40f) * alphaScale)
    return rasterizePetalSprites(
        density = density,
        padPx = 3f * density.density,
        petalPath = petalPath,
        veinPath = veinPath,
        litBrush = litBrush,
        shadowBrush = shadowBrush,
        backlitGlowColor = palette.backlitGlow,
        dropShadowColor = palette.petalDropShadow.copy(alpha = palette.petalDropShadow.alpha * alphaScale),
        rimColor = rimColor,
        rimStroke = Stroke(width = 0.75f * density.density, cap = StrokeCap.Round, join = StrokeJoin.Round),
        veinColor = veinColor,
        veinStroke = Stroke(width = 0.65f * density.density, cap = StrokeCap.Round),
        includeDropShadow = true,
    )
}

private fun rasterizeCanopyShadowCluster(
    timeOfDay: ReadingTimeOfDay,
    variantIndex: Int,
    radiusPx: Float,
    density: Density,
    coreColor: Color,
    penumbraColor: Color,
): Pair<ImageBitmap, Offset> {
    val halfCanvas = ceil(radiusPx * 1.28f)
    val sizePx = (halfCanvas * 2f).toInt().coerceAtLeast(2)
    val canvasSize = Size(sizePx.toFloat(), sizePx.toFloat())
    val bitmap = ImageBitmap(sizePx, sizePx)

    val primaryLeaves = Path()
    val secondaryLeaves = Path()
    val accentDots = mutableListOf<Pair<Offset, Float>>()
    buildSeasonalCanopyClusterPaths(
        timeOfDay = timeOfDay,
        variantIndex = variantIndex,
        radiusPx = radiusPx,
        primaryLeaves = primaryLeaves,
        secondaryLeaves = secondaryLeaves,
        accentDots = accentDots,
    )

    val outerShift = 5.2f * density.density
    val innerShift = 2.3f * density.density
    val featherMask = Brush.radialGradient(
        colorStops = arrayOf(
            0.00f to Color.White,
            0.48f to Color.White.copy(alpha = 0.90f),
            0.76f to Color.White.copy(alpha = 0.34f),
            1.00f to Color.Transparent,
        ),
        center = Offset.Zero,
        radius = halfCanvas * 0.98f,
    )

    val drawScope = CanvasDrawScope()
    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(bitmap),
        size = canvasSize,
    ) {
        translate(left = halfCanvas, top = halfCanvas) {
            // Pass 1: 宽幅散焦外半影（模拟高空树冠在阳光面光源下的柔和衍射边缘）
            val outerPenumbra = penumbraColor.copy(alpha = penumbraColor.alpha * 0.44f)
            for (pass in 0 until 6) {
                val angle = pass * (TWO_PI / 6f)
                translate(left = cos(angle) * outerShift, top = sin(angle) * outerShift) {
                    drawPath(path = primaryLeaves, color = outerPenumbra)
                    drawPath(path = secondaryLeaves, color = outerPenumbra)
                }
            }
            // Pass 2: 贴边内半影过渡
            val innerPenumbra = penumbraColor.copy(alpha = penumbraColor.alpha * 0.82f)
            for (pass in 0 until 4) {
                val angle = pass * (TWO_PI / 4f) + 0.38f
                translate(left = cos(angle) * innerShift, top = sin(angle) * innerShift) {
                    drawPath(path = primaryLeaves, color = innerPenumbra)
                    drawPath(path = secondaryLeaves, color = innerPenumbra)
                }
            }
            // Pass 3: 轻透核心叶片剪影
            drawPath(path = secondaryLeaves, color = coreColor.copy(alpha = coreColor.alpha * 0.66f))
            drawPath(path = primaryLeaves, color = coreColor)
            for ((dotCenter, dotRadius) in accentDots) {
                drawCircle(color = coreColor.copy(alpha = coreColor.alpha * 0.78f), radius = dotRadius, center = dotCenter)
            }
            // Pass 4: 径向羽化遮罩消除任何外缘硬切口
            drawCircle(
                brush = featherMask,
                radius = halfCanvas,
                center = Offset.Zero,
                blendMode = BlendMode.DstIn,
            )
        }
    }
    return bitmap to Offset(-halfCanvas, -halfCanvas)
}

private fun buildSeasonalCanopyClusterPaths(
    timeOfDay: ReadingTimeOfDay,
    variantIndex: Int,
    radiusPx: Float,
    primaryLeaves: Path,
    secondaryLeaves: Path,
    accentDots: MutableList<Pair<Offset, Float>>,
) {
    primaryLeaves.reset()
    secondaryLeaves.reset()
    accentDots.clear()
    val angleTwist = variantIndex * 37f

    fun polar(rFrac: Float, deg: Float): Offset {
        val rad = (deg + angleTwist) * DEG_TO_RAD
        return Offset(radiusPx * rFrac * cos(rad), radiusPx * rFrac * sin(rad))
    }

    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> {
            val primaryAngles = floatArrayOf(-155f, -72f, 18f, 108f)
            val primarySizes = floatArrayOf(0.54f, 0.48f, 0.56f, 0.46f)
            for (i in primaryAngles.indices) {
                appendGinkgoLeaf(
                    origin = polar(0.16f + (i % 2) * 0.08f, primaryAngles[i] + 180f),
                    sizePx = radiusPx * primarySizes[i],
                    angleDeg = primaryAngles[i] + angleTwist,
                    washPath = primaryLeaves,
                )
            }
            val secondaryAngles = floatArrayOf(-116f, -24f, 64f, 152f)
            for (i in secondaryAngles.indices) {
                appendGinkgoLeaf(
                    origin = polar(0.26f, secondaryAngles[i] + 160f),
                    sizePx = radiusPx * (0.38f + (i % 2) * 0.07f),
                    angleDeg = secondaryAngles[i] + angleTwist,
                    washPath = secondaryLeaves,
                )
            }
        }

        ReadingTimeOfDay.Day -> {
            val primaryAngles = floatArrayOf(-142f, -118f, -34f, -8f, 44f, 156f)
            val primaryLengths = floatArrayOf(0.74f, 0.62f, 0.78f, 0.66f, 0.70f, 0.64f)
            for (i in primaryAngles.indices) {
                val origin = polar(0.22f + (i % 3) * 0.06f, primaryAngles[i] + 175f)
                appendBambooLeaf(
                    origin = origin,
                    lengthPx = radiusPx * primaryLengths[i],
                    widthPx = radiusPx * 0.11f,
                    angleDeg = primaryAngles[i] + angleTwist,
                    curveSign = if (i % 2 == 0) 1f else -1f,
                    washPath = primaryLeaves,
                )
            }
            val secondaryAngles = floatArrayOf(-76f, 22f, 92f, 128f, -168f)
            for (i in secondaryAngles.indices) {
                val origin = polar(0.28f, secondaryAngles[i] + 165f)
                appendBambooLeaf(
                    origin = origin,
                    lengthPx = radiusPx * 0.56f,
                    widthPx = radiusPx * 0.095f,
                    angleDeg = secondaryAngles[i] + angleTwist,
                    curveSign = if (i % 2 == 0) -1f else 1f,
                    washPath = secondaryLeaves,
                )
            }
        }

        ReadingTimeOfDay.Dusk -> {
            val primaryOffsets = arrayOf(
                polar(0.24f, -140f) to (0.44f to -30f),
                polar(0.28f, -18f) to (0.48f to 24f),
                polar(0.26f, 108f) to (0.42f to 116f),
            )
            for ((origin, pair) in primaryOffsets) {
                appendMapleLeaf(
                    origin = origin,
                    radiusPx = radiusPx * pair.first,
                    angleDeg = pair.second + angleTwist,
                    washPath = primaryLeaves,
                )
            }
            val secondaryOffsets = arrayOf(
                polar(0.34f, -74f) to (0.34f to -82f),
                polar(0.32f, 48f) to (0.36f to 58f),
                polar(0.30f, 168f) to (0.32f to 164f),
            )
            for ((origin, pair) in secondaryOffsets) {
                appendMapleLeaf(
                    origin = origin,
                    radiusPx = radiusPx * pair.first,
                    angleDeg = pair.second + angleTwist,
                    washPath = secondaryLeaves,
                )
            }
        }

        ReadingTimeOfDay.Night -> {
            appendKikyoBlossom(
                center = polar(0.24f, -45f),
                radiusPx = radiusPx * 0.33f,
                rotationDeg = 12f + angleTwist,
                washPath = primaryLeaves,
                accentDots = accentDots,
            )
            appendKikyoBlossom(
                center = polar(0.30f, 132f),
                radiusPx = radiusPx * 0.26f,
                rotationDeg = -26f + angleTwist,
                washPath = secondaryLeaves,
                accentDots = accentDots,
            )
            appendKikyoBud(
                base = polar(0.20f, 44f),
                lengthPx = radiusPx * 0.26f,
                angleDeg = 42f + angleTwist,
                washPath = primaryLeaves,
            )
            val leafAngles = floatArrayOf(-128f, -10f, 82f, 172f)
            for (i in leafAngles.indices) {
                appendBambooLeaf(
                    origin = polar(0.18f, leafAngles[i] + 170f),
                    lengthPx = radiusPx * 0.48f,
                    widthPx = radiusPx * 0.105f,
                    angleDeg = leafAngles[i] + angleTwist,
                    curveSign = if (i % 2 == 0) 1f else -1f,
                    washPath = if (i % 2 == 0) primaryLeaves else secondaryLeaves,
                )
            }
        }
    }
}

internal fun projectCelestialBeamNormalShift(
    scrolledPxX: Float,
    scrolledPxY: Float,
    beamAngleDeg: Float,
): Float {
    val rad = beamAngleDeg * DEG_TO_RAD
    return scrolledPxX * cos(rad) + scrolledPxY * sin(rad)
}

internal fun smoothFireflyPulse(phaseRad: Float): Float {
    val s = sin(phaseRad)
    if (s <= 0f) return 0f
    return s * s * sqrt(s)
}

internal fun computeTouchWakeOffset(
    x: Float,
    y: Float,
    wakeX: Float,
    wakeY: Float,
    wakeDirX: Float,
    wakeDirY: Float,
    wakeStrength: Float,
    radiusPx: Float,
    pushScalePx: Float,
): Offset {
    if (wakeStrength <= 0.004f || radiusPx <= 1f) return Offset.Zero
    val rx = x - wakeX
    val ry = y - wakeY
    val distSq = rx * rx + ry * ry
    val maxRangeSq = radiusPx * radiusPx * 4f
    if (distSq >= maxRangeSq) return Offset.Zero

    val falloff = exp(-distSq / (radiusPx * radiusPx)) * wakeStrength
    val invDist = if (distSq > 1f) 1f / sqrt(distSq) else 0f
    val nx = rx * invDist
    val ny = ry * invDist
    return Offset(
        x = (nx * 0.58f + wakeDirX * 0.42f) * pushScalePx * falloff,
        y = (ny * 0.58f + wakeDirY * 0.42f) * pushScalePx * falloff,
    )
}

internal fun computePointBeamExposure(
    x: Float,
    y: Float,
    beamCenterX: Float,
    beamCenterY: Float,
    beamHalfWidthPx: Float,
    beamAngleDeg: Float,
): Float {
    if (beamHalfWidthPx <= 1f) return 0f
    val rad = beamAngleDeg * DEG_TO_RAD
    val perpDist = abs((x - beamCenterX) * cos(rad) + (y - beamCenterY) * sin(rad))
    return 1f - smoothStep(0f, beamHalfWidthPx * 1.15f, perpDist)
}

private fun computeBeamExposure(
    x: Float,
    y: Float,
    beams: List<CachedCelestialBeam>,
    beamAngleDeg: Float,
    simTimeSec: Float,
    normalShift: Float,
    lateralMargin: Float,
    lateralSpan: Float,
): Float {
    var best = 0f
    for (shaft in beams) {
        val driftWave = cos(simTimeSec * shaft.breathFreq * 0.68f + shaft.phase)
        val cx = wrapCoordinate(
            value = shaft.centerX + driftWave * shaft.driftPx - normalShift * shaft.parallaxFactor + lateralMargin,
            span = lateralSpan,
        ) - lateralMargin
        val exposure = computePointBeamExposure(
            x = x,
            y = y,
            beamCenterX = cx,
            beamCenterY = shaft.centerY,
            beamHalfWidthPx = shaft.halfWidthPx,
            beamAngleDeg = beamAngleDeg + shaft.angleOffsetDeg,
        )
        if (exposure > best) best = exposure
    }
    return best
}

internal fun computeCanopyRadialSafeAlpha(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
): Float {
    if (width <= 1f || height <= 1f) return 1f
    val nx = ((x / width) - 0.5f) * 2f
    val ny = ((y / height) - 0.5f) * 2f
    val radialDist = hypot(nx, ny).coerceAtMost(1f)
    val smooth = smoothStep(PETAL_SAFE_INNER_RADIUS, PETAL_SAFE_OUTER_RADIUS, radialDist)
    return PETAL_CENTER_SAFE_ALPHA + (1f - PETAL_CENTER_SAFE_ALPHA) * smooth
}

private fun computeWrapSeamFade(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    marginPx: Float,
    fadePx: Float,
): Float {
    val distLeft = x + marginPx
    val distRight = (width + marginPx) - x
    val distTop = y + marginPx
    val distBottom = (height + marginPx) - y
    val minDist = minOf(minOf(distLeft, distRight), minOf(distTop, distBottom))
    return smoothStep(0f, fadePx, minDist)
}

// endregion
