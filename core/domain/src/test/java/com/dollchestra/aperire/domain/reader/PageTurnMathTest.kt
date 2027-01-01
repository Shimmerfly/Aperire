package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PageTurnMathTest {

    @Test
    fun dragDirectionAndEdgeSymmetry_respectLtrAndRtl() {
        assertTrue(PageTurnMath.isForwardDrag(dx = -40f, isRtl = false))
        assertFalse(PageTurnMath.isForwardDrag(dx = 40f, isRtl = false))
        assertTrue(PageTurnMath.isForwardDrag(dx = 40f, isRtl = true))
        assertFalse(PageTurnMath.isForwardDrag(dx = -40f, isRtl = true))

        // LTR: Next (Reveal) 从右边滑出/卷走，Prev (OverlayIn) 同样从左向右展平（同一条右起卷轴反向还原）
        assertTrue(PageTurnMath.isRightEdgeMotion(forward = true, isRtl = false, layerMode = PageTurnLayerMode.Reveal))
        assertTrue(PageTurnMath.isRightEdgeMotion(forward = false, isRtl = false, layerMode = PageTurnLayerMode.OverlayIn))
        assertFalse(PageTurnMath.isRightEdgeMotion(forward = false, isRtl = false, layerMode = PageTurnLayerMode.Reveal))

        // RTL: Next (Reveal) 从左边滑出/卷走，Prev (OverlayIn) 从右向左展平
        assertFalse(PageTurnMath.isRightEdgeMotion(forward = true, isRtl = true, layerMode = PageTurnLayerMode.Reveal))
        assertFalse(PageTurnMath.isRightEdgeMotion(forward = false, isRtl = true, layerMode = PageTurnLayerMode.OverlayIn))
        assertTrue(PageTurnMath.isRightEdgeMotion(forward = false, isRtl = true, layerMode = PageTurnLayerMode.Reveal))
    }

    @Test
    fun visualRevealAndCoverOffset_mapRevealAndOverlayInConsistently() {
        assertEquals(0.3f, PageTurnMath.toVisualRevealFraction(0.3f, PageTurnLayerMode.Reveal), 0.0001f)
        assertEquals(0.7f, PageTurnMath.toVisualRevealFraction(0.3f, PageTurnLayerMode.OverlayIn), 0.0001f)

        assertEquals(-540f, PageTurnMath.computeCoverOffsetPx(0.5f, 1080f, fromRightEdge = true), 0.001f)
        assertEquals(540f, PageTurnMath.computeCoverOffsetPx(0.5f, 1080f, fromRightEdge = false), 0.001f)
    }

    @Test
    fun shouldCommitTurn_balancesDistanceAndFlingVelocity() {
        val density = 3f
        assertTrue(PageTurnMath.shouldCommitTurn(progress = 0.25f, directedVelocityPxPerSec = 0f, density = density))
        assertFalse(PageTurnMath.shouldCommitTurn(progress = 0.15f, directedVelocityPxPerSec = 0f, density = density))
        assertTrue(PageTurnMath.shouldCommitTurn(progress = 0.06f, directedVelocityPxPerSec = 1600f, density = density))
        assertFalse(PageTurnMath.shouldCommitTurn(progress = 0.55f, directedVelocityPxPerSec = -1600f, density = density))
    }

    @Test
    fun curlEdge_tracksTheFoldInBothDirectionsWithoutReversingAtTheCorners() {
        for ((width, height) in listOf(1080f to 2400f, 2400f to 1080f, 720f to 3200f)) {
            for (anchor in listOf(0.08f, 0.5f, 0.92f)) {
                var previousTop = width
                var previousBottom = width
                for (step in 0..100) {
                    val progress = step / 100f
                    val right = PageTurnMath.computeCurlGeometry(width, height, progress, true, anchor)
                    val left = PageTurnMath.computeCurlGeometry(width, height, progress, false, anchor)
                    val top = right.edgeXAt(0f)
                    val bottom = right.edgeXAt(height)
                    assertTrue(top <= previousTop + 0.001f)
                    assertTrue(bottom <= previousBottom + 0.001f)
                    assertEquals(width, top + left.edgeXAt(0f), 0.001f)
                    assertEquals(width, bottom + left.edgeXAt(height), 0.001f)
                    if (step == 0 || step == 100) assertEquals(0f, right.radius, 0f)
                    previousTop = top
                    previousBottom = bottom
                }
                assertTrue(previousTop <= 0f && previousBottom <= 0f)
            }
        }
    }

    @Test
    fun curlGeometry_convergesCleanlyAtBoundariesAndRespectsCenterDeadzone() {
        val start = PageTurnMath.computeCurlGeometry(
            viewportWidth = 1080f,
            viewportHeight = 2400f,
            visualRevealFraction = 0f,
            fromRightEdge = true,
            anchorYFraction = 0.78f,
        )
        assertEquals(0f, start.shadowStrength, 0.0001f)
        assertEquals(1080f, start.foldOriginX, 0.01f)

        val midCenter = PageTurnMath.computeCurlGeometry(
            viewportWidth = 1080f,
            viewportHeight = 2400f,
            visualRevealFraction = 0.5f,
            fromRightEdge = true,
            anchorYFraction = 0.5f,
        )
        assertEquals(1f, midCenter.shadowStrength, 0.001f)
        assertEquals(0f, midCenter.foldNormalY, 0.0001f)
        assertEquals(1f, midCenter.foldNormalX, 0.0001f)

        val midCorner = PageTurnMath.computeCurlGeometry(
            viewportWidth = 1080f,
            viewportHeight = 2400f,
            visualRevealFraction = 0.45f,
            fromRightEdge = true,
            anchorYFraction = 0.85f,
        )
        assertTrue("Dragging near bottom corner should tilt fold normal", abs(midCorner.foldNormalY) > 0.12f)
        assertEquals(
            1f,
            midCorner.foldNormalX * midCorner.foldNormalX + midCorner.foldNormalY * midCorner.foldNormalY,
            0.001f,
        )

        val end = PageTurnMath.computeCurlGeometry(
            viewportWidth = 1080f,
            viewportHeight = 2400f,
            visualRevealFraction = 1f,
            fromRightEdge = true,
            anchorYFraction = 0.85f,
        )
        assertEquals(0f, end.shadowStrength, 0.0001f)
        assertTrue("Fold origin must clear opposite edge at progress=1", end.foldOriginX < -end.radius)
    }
}
