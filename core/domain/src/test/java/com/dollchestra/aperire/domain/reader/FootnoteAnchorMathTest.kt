package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FootnoteAnchorMathTest {

    @Test
    fun placesBelowAnchorWhenUpperHalfHasEnoughSpace() {
        val layout = FootnoteAnchorMath.calculateLayout(
            anchor = FootnoteAnchorMath.AnchorBox(left = 500f, top = 300f, right = 540f, bottom = 340f),
            measuredBodyWidthPx = 800f,
            measuredBodyHeightPx = 220f,
            minWidthPx = 440f,
            maxWidthPx = 900f,
            caretHeightPx = 20f,
            caretEdgePaddingPx = 64f,
            anchorGapPx = 12f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 100f,
            bottomSafeInsetPx = 80f,
            horizontalMarginPx = 40f,
            verticalMarginPx = 30f
        )

        assertEquals(FootnoteAnchorMath.Placement.BELOW, layout.placement)
        assertTrue(layout.hasCaret)
        assertEquals(352f, layout.y, 0.01f)
        assertEquals(520f - layout.x, layout.caretCenterXInCard, 0.01f)
    }

    @Test
    fun flipsAboveAnchorWhenBottomSpaceIsInsufficient() {
        val layout = FootnoteAnchorMath.calculateLayout(
            anchor = FootnoteAnchorMath.AnchorBox(left = 500f, top = 2120f, right = 540f, bottom = 2160f),
            measuredBodyWidthPx = 800f,
            measuredBodyHeightPx = 240f,
            minWidthPx = 440f,
            maxWidthPx = 900f,
            caretHeightPx = 20f,
            caretEdgePaddingPx = 64f,
            anchorGapPx = 12f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 100f,
            bottomSafeInsetPx = 80f,
            horizontalMarginPx = 40f,
            verticalMarginPx = 30f
        )

        assertEquals(FootnoteAnchorMath.Placement.ABOVE, layout.placement)
        assertTrue(layout.hasCaret)
        assertEquals(2120f - 12f - 260f, layout.y, 0.01f)
    }

    @Test
    fun clampsCardWithinHorizontalMarginsAndKeepsCaretAwayFromCorners() {
        val leftEdgeLayout = FootnoteAnchorMath.calculateLayout(
            anchor = FootnoteAnchorMath.AnchorBox(left = 20f, top = 400f, right = 48f, bottom = 430f),
            measuredBodyWidthPx = 600f,
            measuredBodyHeightPx = 180f,
            minWidthPx = 440f,
            maxWidthPx = 900f,
            caretHeightPx = 20f,
            caretEdgePaddingPx = 64f,
            anchorGapPx = 12f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 100f,
            bottomSafeInsetPx = 80f,
            horizontalMarginPx = 40f,
            verticalMarginPx = 30f
        )

        assertEquals(40f, leftEdgeLayout.x, 0.01f)
        assertEquals(64f, leftEdgeLayout.caretCenterXInCard, 0.01f)

        val rightEdgeLayout = FootnoteAnchorMath.calculateLayout(
            anchor = FootnoteAnchorMath.AnchorBox(left = 1030f, top = 400f, right = 1060f, bottom = 430f),
            measuredBodyWidthPx = 600f,
            measuredBodyHeightPx = 180f,
            minWidthPx = 440f,
            maxWidthPx = 900f,
            caretHeightPx = 20f,
            caretEdgePaddingPx = 64f,
            anchorGapPx = 12f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2400,
            topSafeInsetPx = 100f,
            bottomSafeInsetPx = 80f,
            horizontalMarginPx = 40f,
            verticalMarginPx = 30f
        )

        assertEquals(1080f - 40f - 600f, rightEdgeLayout.x, 0.01f)
        assertEquals(600f - 64f, rightEdgeLayout.caretCenterXInCard, 0.01f)
    }

    @Test
    fun capsLongFootnoteBodyHeightToMaxFractionOfViewport() {
        val layout = FootnoteAnchorMath.calculateLayout(
            anchor = FootnoteAnchorMath.AnchorBox(left = 480f, top = 300f, right = 520f, bottom = 330f),
            measuredBodyWidthPx = 900f,
            measuredBodyHeightPx = 1600f,
            minWidthPx = 440f,
            maxWidthPx = 900f,
            caretHeightPx = 20f,
            caretEdgePaddingPx = 64f,
            anchorGapPx = 12f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2000,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 60f,
            horizontalMarginPx = 40f,
            verticalMarginPx = 24f,
            maxHeightFraction = 0.42f
        )

        assertEquals(840f, layout.bodyMaxHeight, 0.01f)
        assertEquals(860f, layout.totalHeight, 0.01f)
    }

    @Test
    fun fallsBackToCenteredCardWithoutCaretWhenAnchorMissing() {
        val layout = FootnoteAnchorMath.calculateLayout(
            anchor = null,
            measuredBodyWidthPx = 600f,
            measuredBodyHeightPx = 200f,
            minWidthPx = 440f,
            maxWidthPx = 900f,
            caretHeightPx = 20f,
            caretEdgePaddingPx = 64f,
            anchorGapPx = 12f,
            viewportWidthPx = 1080,
            viewportHeightPx = 2000,
            topSafeInsetPx = 80f,
            bottomSafeInsetPx = 60f,
            horizontalMarginPx = 40f,
            verticalMarginPx = 24f
        )

        assertEquals(FootnoteAnchorMath.Placement.CENTER, layout.placement)
        assertFalse(layout.hasCaret)
        assertEquals(240f, layout.x, 0.01f)
        assertEquals(200f, layout.totalHeight, 0.01f)
    }
}
