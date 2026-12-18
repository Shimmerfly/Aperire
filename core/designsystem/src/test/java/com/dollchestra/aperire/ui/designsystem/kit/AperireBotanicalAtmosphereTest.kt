package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireBotanicalAtmosphereTest {

    @Test
    fun windTracker_producesOppositeHorizontalWindForLeftAndRightPan_andDecaysSmoothly() {
        val tracker = AtmosphereWindTracker()
        tracker.sample(ambientSec = 0f, parallaxOffset = Offset.Zero)

        // 手指左划推进视角，parallaxOffset.x 增大，相对气流指向 -X
        tracker.sample(ambientSec = 0.016f, parallaxOffset = Offset(40f, 0f))
        val leftSwipeWindX = tracker.windX
        assertTrue("Expected negative windX when panning right, got $leftSwipeWindX", leftSwipeWindX < -0.2f)
        assertTrue(tracker.speed > 0.2f)

        // 松手静止后逐步衰减
        var t = 0.016f
        repeat(40) {
            t += 0.025f
            tracker.sample(ambientSec = t, parallaxOffset = Offset(40f, 0f))
        }
        assertTrue("Expected windX to decay near zero, got ${tracker.windX}", abs(tracker.windX) < 0.05f)

        // 反向拖拽产生正向气流
        tracker.sample(ambientSec = t + 0.016f, parallaxOffset = Offset(0f, 0f))
        assertTrue("Expected positive windX when panning left, got ${tracker.windX}", tracker.windX > 0.2f)
    }

    @Test
    fun windTracker_suppressesSpikeAfterLongPause() {
        val tracker = AtmosphereWindTracker()
        tracker.sample(ambientSec = 1.0f, parallaxOffset = Offset.Zero)
        tracker.sample(ambientSec = 1.016f, parallaxOffset = Offset(30f, 0f))
        assertTrue(tracker.speed > 0f)

        // 切回页面跨越大时间间隔，位移突变不应制造瞬态狂风
        tracker.sample(ambientSec = 2.5f, parallaxOffset = Offset(500f, -300f))
        assertEquals(0f, tracker.windX, 1e-4f)
        assertEquals(0f, tracker.windY, 1e-4f)
        assertEquals(0f, tracker.speed, 1e-4f)
    }

    @Test
    fun projectWindowLightShift_matches1DVerticalAnd2DNormalProjection() {
        val sample = Offset(100f, 50f)
        assertEquals(50f, projectWindowLightShift(sample, enableHorizontalParallax = false), 1e-4f)

        val horizontalOnly = projectWindowLightShift(Offset(100f, 0f), enableHorizontalParallax = true)
        val verticalOnly = projectWindowLightShift(Offset(0f, 100f), enableHorizontalParallax = true)
        assertTrue("Horizontal pan should dominate 28-deg light shift", horizontalOnly > verticalOnly)

        // 沿 28° 斜光束自身轴向 (-sin28°, cos28°) 平移时，法线投影为 0
        val angleRad = (28.0 * PI / 180.0).toFloat()
        val alongShaft = Offset(-sin(angleRad) * 200f, cos(angleRad) * 200f)
        assertEquals(0f, projectWindowLightShift(alongShaft, enableHorizontalParallax = true), 1e-3f)
    }

    @Test
    fun radialSafeZoneAlpha_softensCenterAndRestoresEdges() {
        val centerAlpha = computeRadialSafeZoneAlpha(x = 500f, y = 1000f, width = 1000f, height = 2000f, centerAlpha = 0.34f)
        val midAlpha = computeRadialSafeZoneAlpha(x = 750f, y = 1000f, width = 1000f, height = 2000f, centerAlpha = 0.34f)
        val cornerAlpha = computeRadialSafeZoneAlpha(x = 980f, y = 1960f, width = 1000f, height = 2000f, centerAlpha = 0.34f)

        assertEquals(0.34f, centerAlpha, 1e-4f)
        assertTrue(midAlpha > centerAlpha && midAlpha < cornerAlpha)
        assertEquals(1f, cornerAlpha, 1e-4f)
    }
}
