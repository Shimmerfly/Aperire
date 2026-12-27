package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.geometry.Offset
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireBotanicalAtmosphereTest {

    @Test
    fun botanicalState_respondsToScrollWindDeduplicatesSameFrameAndSuppressesPauseSpike() {
        val state = AperireBotanicalAtmosphereState()
        val frameNanos = 8_333_333L // 120Hz
        state.step(nowNanos = 0L, ambientSec = 0f, scrollY = 0f)

        // 24fps 时钟停留在 0f 期间，120Hz 滚动仍需平滑推进 simTimeSec 与纵向风速
        state.step(nowNanos = frameNanos, ambientSec = 0f, scrollY = 42f)
        state.step(nowNanos = frameNanos * 2L, ambientSec = 0f, scrollY = 84f)
        val afterScrollTime = state.simTimeSec
        val afterScrollWind = state.scrollWindY
        assertTrue("Expected simTimeSec to advance during 120Hz scroll", afterScrollTime > 0.01f)
        assertTrue("Expected negative scrollWindY when scrolling down, got $afterScrollWind", afterScrollWind < -0.1f)
        assertTrue(state.scrollWindSpeed > 0.1f)

        // 同帧内多消费者（Backdrop / HeroCard / Foreground）重复调用必须幂等去重
        state.step(nowNanos = frameNanos * 2L + 400_000L, ambientSec = 0f, scrollY = 84f)
        assertEquals(afterScrollTime, state.simTimeSec, 1e-6f)
        assertEquals(afterScrollWind, state.scrollWindY, 1e-6f)

        // 停手静止后指数衰减归零
        var now = frameNanos * 2L
        repeat(120) { idx ->
            now += frameNanos
            state.step(nowNanos = now, ambientSec = idx * 0.008f, scrollY = 84f)
        }
        assertTrue("Expected scrollWindY to decay near zero, got ${state.scrollWindY}", abs(state.scrollWindY) < 0.05f)

        // 切回页面跨越长间隔不应制造瞬态风爆，且 simTimeSec 保持原位连续不跳变
        val frozenSimTime = state.simTimeSec
        state.step(nowNanos = now + 1_500_000_000L, ambientSec = 10f, scrollY = 900f)
        assertEquals(0f, state.scrollWindY, 1e-4f)
        assertEquals(0f, state.scrollWindSpeed, 1e-4f)
        assertEquals(frozenSimTime, state.simTimeSec, 1e-6f)
    }

    @Test
    fun botanicalState_phaseLaggedBreezePropagatesContinuouslyAcrossLayers() {
        val state = AperireBotanicalAtmosphereState()
        val frameNanos = 41_666_667L // 24fps
        state.step(nowNanos = 0L, ambientSec = 0f, scrollY = 0f)
        repeat(30) { idx ->
            state.step(
                nowNanos = (idx + 1) * frameNanos,
                ambientSec = (idx + 1) * 0.0416f,
                scrollY = 0f,
            )
        }

        val backWave = state.sampleBreezeWave(WIND_FLOWER_LAYER_SPECS[0].phaseLagRad)
        val midWave = state.sampleBreezeWave(WIND_FLOWER_LAYER_SPECS[1].phaseLagRad)
        val innerWave = state.sampleBreezeWave(WIND_FLOWER_LAYER_SPECS[2].phaseLagRad)
        assertTrue("gustEnvelope should stay in soft organic bounds: ${state.gustEnvelope}", state.gustEnvelope in 0.45f..1.40f)
        assertTrue("Adjacent flower layers must carry distinct phase-lagged breeze values", abs(backWave - innerWave) > 0.02f)
        assertTrue("Mid layer should differ from back layer under active breeze", abs(midWave - backWave) > 0.01f)
    }

    @Test
    fun windFlowerPose_enforcesDepthParallaxHierarchyAndSafeTiltBounds() {
        val density = 3f
        val backPose = computeWindFlowerLayerPose(
            spec = WIND_FLOWER_LAYER_SPECS[0],
            waveX = 1.1f,
            waveY = 0.7f,
            flutter = 0.6f,
            scrollWindY = 0.8f,
            gustLift = 0.3f,
            pressFraction = 0f,
            density = density,
        )
        val midPose = computeWindFlowerLayerPose(
            spec = WIND_FLOWER_LAYER_SPECS[1],
            waveX = 1.1f,
            waveY = 0.7f,
            flutter = 0.6f,
            scrollWindY = 0.8f,
            gustLift = 0.3f,
            pressFraction = 0f,
            density = density,
        )
        val innerPose = computeWindFlowerLayerPose(
            spec = WIND_FLOWER_LAYER_SPECS[2],
            waveX = 1.1f,
            waveY = 0.7f,
            flutter = 0.6f,
            scrollWindY = 0.8f,
            gustLift = 0.3f,
            pressFraction = 0f,
            density = density,
        )
        val stamenPose = computeWindFlowerLayerPose(
            spec = WIND_FLOWER_LAYER_SPECS[3],
            waveX = 1.1f,
            waveY = 0.7f,
            flutter = 0.6f,
            scrollWindY = 0.8f,
            gustLift = 0.3f,
            pressFraction = 0f,
            density = density,
        )

        // 立体深度递进：外层后瓣零视差锚定，前景内冠与花蕊具备同向递增的 3D 视差和俯仰倾角
        assertEquals(0f, backPose.parallaxX, 1e-4f)
        assertEquals(0f, backPose.parallaxY, 1e-4f)
        assertTrue("Positive waveX should push elevated layers right (+X)", midPose.parallaxX > 0f && innerPose.parallaxX > 0f)
        assertTrue("Positive waveY should push elevated layers down (+Y)", midPose.parallaxY > 0f && innerPose.parallaxY > 0f)
        assertTrue(innerPose.parallaxX > midPose.parallaxX)
        assertTrue(stamenPose.parallaxX > midPose.parallaxX)
        assertTrue(abs(innerPose.rotYDeg) > abs(midPose.rotYDeg) && abs(midPose.rotYDeg) > abs(backPose.rotYDeg))

        // 极端风速下摆角与 3D 倾角必须收口在防撕裂安全边界内
        val extremePose = computeWindFlowerLayerPose(
            spec = WIND_FLOWER_LAYER_SPECS[2],
            waveX = 8f,
            waveY = 8f,
            flutter = 8f,
            scrollWindY = 5f,
            gustLift = 2f,
            pressFraction = 0f,
            density = density,
        )
        assertTrue("rotX must stay clamped, got ${extremePose.rotXDeg}", abs(extremePose.rotXDeg) <= 14.01f)
        assertTrue("rotY must stay clamped, got ${extremePose.rotYDeg}", abs(extremePose.rotYDeg) <= 16.01f)
        assertTrue("relative sway around rest angle must stay clamped", abs(extremePose.rotZDeg - (-10f)) <= 9.51f)
    }

    @Test
    fun celestialLight_sweepsSunEastToWestAndMoonAtNight() {
        val dawn = resolveCelestialLight(7.0f)
        val noon = resolveCelestialLight(12.5f)
        val dusk = resolveCelestialLight(18.0f)
        val night = resolveCelestialLight(23.5f)

        assertEquals(ReadingTimeOfDay.Dawn, dawn.timeOfDay)
        assertFalse(dawn.isLunar)
        assertTrue("Dawn sun should shine from upper-right (+angle)", dawn.beamAngleDeg > 20f)
        assertTrue("Dawn shadow should cast toward lower-left (-lightDirX)", dawn.lightDirX < -0.25f)
        assertTrue("Dawn source anchor should sit on right half", dawn.sourceAnchorX > 0.65f)

        assertEquals(ReadingTimeOfDay.Day, noon.timeOfDay)
        assertFalse(noon.isLunar)
        assertTrue("Noon sun should be nearly vertical", abs(noon.beamAngleDeg) < 3f)
        assertTrue("Noon elevation should exceed dawn/dusk", noon.elevation > dawn.elevation && noon.elevation > dusk.elevation)
        assertTrue(
            "Noon shadow stretch should be more compact than dawn/dusk",
            noon.shadowStretch < dawn.shadowStretch && noon.shadowStretch < dusk.shadowStretch,
        )

        assertEquals(ReadingTimeOfDay.Dusk, dusk.timeOfDay)
        assertFalse(dusk.isLunar)
        assertTrue("Dusk sun should shine from upper-left (-angle)", dusk.beamAngleDeg < -20f)
        assertTrue("Dusk shadow should cast toward lower-right (+lightDirX)", dusk.lightDirX > 0.25f)
        assertTrue("Dusk source anchor should sit on left half", dusk.sourceAnchorX < 0.35f)

        assertEquals(ReadingTimeOfDay.Night, night.timeOfDay)
        assertTrue(night.isLunar)
        assertTrue("Moonbeams should be narrower than sunbeams", night.shaftWidthScale < noon.shaftWidthScale)
    }

    @Test
    fun canopyState_advancesSmoothlyAt120HzEvenWhileAmbientClockIsFrozen() {
        val state = AperireCanopyAtmosphereState()
        val frameNanos = 8_333_333L // 120Hz
        val worldUnitPx = 300f
        val density = 3f

        state.step(
            nowNanos = 0L,
            ambientSec = 10f,
            cameraWorldOffset = Offset.Zero,
            cameraZoom = 1f,
            worldUnitPx = worldUnitPx,
            density = density,
            isInspectionMode = false,
        )

        var prevSimTime = state.simTimeSec
        var prevScrolledX = state.scrolledPxX
        var prevCarryX = state.inertiaCarryX
        var prevSpin = state.integratedAirSpinSec

        // 模拟 120Hz 连续右移 5 帧，期间 24fps ambientSec 保持不变
        for (frame in 1..5) {
            state.step(
                nowNanos = frame * frameNanos,
                ambientSec = 10f,
                cameraWorldOffset = Offset(frame * 0.05f, 0f),
                cameraZoom = 1f,
                worldUnitPx = worldUnitPx,
                density = density,
                isInspectionMode = false,
            )
            assertTrue("simTime must advance smoothly at 120Hz", state.simTimeSec > prevSimTime)
            assertTrue("scrolledPxX must advance smoothly every frame", state.scrolledPxX > prevScrolledX)
            assertTrue("inertiaCarryX must drift monotonically with -X airflow", state.inertiaCarryX < prevCarryX)
            assertTrue("integratedAirSpinSec must be strictly monotonic", state.integratedAirSpinSec > prevSpin)
            prevSimTime = state.simTimeSec
            prevScrolledX = state.scrolledPxX
            prevCarryX = state.inertiaCarryX
            prevSpin = state.integratedAirSpinSec
        }

        // 松手停止后，惯性尾迹继续顺着同一方向平滑减速，绝不反向弹回
        val stopCarryX = state.inertiaCarryX
        for (frame in 6..25) {
            state.step(
                nowNanos = frame * frameNanos,
                ambientSec = 10f + frame * 0.008f,
                cameraWorldOffset = Offset(0.25f, 0f),
                cameraZoom = 1f,
                worldUnitPx = worldUnitPx,
                density = density,
                isInspectionMode = false,
            )
            assertTrue(
                "inertiaCarryX must never rebound backward after stopping: prev=$prevCarryX curr=${state.inertiaCarryX}",
                state.inertiaCarryX <= prevCarryX + 1e-4f,
            )
            prevCarryX = state.inertiaCarryX
        }
        assertTrue("Residual wake should coast slightly further in swipe direction", state.inertiaCarryX < stopCarryX)
    }

    @Test
    fun canopyState_pinchZoomFarFromOriginDoesNotCauseParallaxJump() {
        val state = AperireCanopyAtmosphereState()
        val frameNanos = 16_000_000L
        val farOrigin = Offset(120f, -85f)

        state.step(
            nowNanos = 0L,
            ambientSec = 0f,
            cameraWorldOffset = farOrigin,
            cameraZoom = 1.0f,
            worldUnitPx = 300f,
            density = 3f,
            isInspectionMode = false,
        )
        state.step(
            nowNanos = frameNanos,
            ambientSec = 0.016f,
            cameraWorldOffset = farOrigin,
            cameraZoom = 0.6f,
            worldUnitPx = 300f,
            density = 3f,
            isInspectionMode = false,
        )

        assertEquals(0f, state.scrolledPxX, 1e-4f)
        assertEquals(0f, state.scrolledPxY, 1e-4f)
        assertEquals(0f, state.airSpeedNorm, 1e-4f)
    }

    @Test
    fun beamNormalProjection_isZeroAlongBeamAxis() {
        val beamAngleDeg = 32f
        val rad = (beamAngleDeg * PI / 180.0).toFloat()
        val alongX = -sin(rad) * 200f
        val alongY = cos(rad) * 200f
        assertEquals(0f, projectCelestialBeamNormalShift(alongX, alongY, beamAngleDeg), 1e-3f)
    }

    @Test
    fun canopyRadialSafeAlpha_softensCenterAndRestoresEdges() {
        val center = computeCanopyRadialSafeAlpha(500f, 1000f, 1000f, 2000f)
        val mid = computeCanopyRadialSafeAlpha(750f, 1000f, 1000f, 2000f)
        val corner = computeCanopyRadialSafeAlpha(980f, 1960f, 1000f, 2000f)

        assertTrue(center < mid && mid < corner)
        assertEquals(1f, corner, 1e-4f)
    }

    @Test
    fun beamExposure_peaksAlongSlantedBeamAndVanishesOutside() {
        val beamCenterX = 400f
        val beamCenterY = 500f
        val halfWidth = 100f
        val angleDeg = 30f
        val rad = (angleDeg * PI / 180.0).toFloat()

        // 沿光束轴向 (-sin30°, cos30°) 偏移仍在光束中心线上，曝光应为 1
        val alongX = beamCenterX - sin(rad) * 240f
        val alongY = beamCenterY + cos(rad) * 240f
        val onAxis = computePointBeamExposure(alongX, alongY, beamCenterX, beamCenterY, halfWidth, angleDeg)
        assertEquals(1f, onAxis, 1e-4f)

        // 沿光束法线偏移超出带宽后应归零
        val farX = beamCenterX + cos(rad) * 260f
        val farY = beamCenterY + sin(rad) * 260f
        val outside = computePointBeamExposure(farX, farY, beamCenterX, beamCenterY, halfWidth, angleDeg)
        assertEquals(0f, outside, 1e-4f)
    }

    @Test
    fun fireflyPulse_hasCalmDarkPhaseAndSmoothPeak() {
        assertEquals(0f, smoothFireflyPulse(-0.5f), 1e-4f)
        assertEquals(0f, smoothFireflyPulse(PI.toFloat() + 0.4f), 1e-4f)
        val peak = smoothFireflyPulse((PI / 2.0).toFloat())
        assertEquals(1f, peak, 1e-4f)
        val midRise = smoothFireflyPulse((PI / 6.0).toFloat())
        assertTrue("Expected soft slow rise near start, got $midRise", midRise in 0.05f..0.35f)
    }

    @Test
    fun touchWake_pushesNearbyParticlesLocallyAndDecaysAfterRelease() {
        val state = AperireCanopyAtmosphereState()
        val frameNanos = 8_333_333L
        state.step(0L, 0f, Offset.Zero, 1f, 300f, 3f, isInspectionMode = false)

        state.onTouchWake(screenPos = Offset(200f, 300f), screenDelta = Offset(18f, 0f))
        repeat(6) { idx ->
            state.step((idx + 1) * frameNanos, 0f, Offset.Zero, 1f, 300f, 3f, isInspectionMode = false)
        }
        assertTrue("Wake strength should ramp up while touching", state.wakeStrength > 0.3f)

        val nearOffset = computeTouchWakeOffset(
            x = 240f,
            y = 300f,
            wakeX = state.wakeX,
            wakeY = state.wakeY,
            wakeDirX = state.wakeDirX,
            wakeDirY = state.wakeDirY,
            wakeStrength = state.wakeStrength,
            radiusPx = 120f,
            pushScalePx = 30f,
        )
        val farOffset = computeTouchWakeOffset(
            x = 900f,
            y = 900f,
            wakeX = state.wakeX,
            wakeY = state.wakeY,
            wakeDirX = state.wakeDirX,
            wakeDirY = state.wakeDirY,
            wakeStrength = state.wakeStrength,
            radiusPx = 120f,
            pushScalePx = 30f,
        )
        assertTrue("Nearby particle should be parted in +X direction", nearOffset.x > 5f)
        assertEquals(Offset.Zero, farOffset)

        // 松手后尾流场平滑衰减归零
        state.endTouchWake()
        val peakStrength = state.wakeStrength
        repeat(80) { idx ->
            state.step((idx + 7) * frameNanos, idx * 0.01f, Offset.Zero, 1f, 300f, 3f, isInspectionMode = false)
        }
        assertTrue("Wake strength should decay after lift", state.wakeStrength < peakStrength * 0.15f)
    }
}
