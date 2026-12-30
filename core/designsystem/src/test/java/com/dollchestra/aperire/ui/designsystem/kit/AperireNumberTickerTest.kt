package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireNumberTickerTest {

    @Test
    fun decomposeTickerNumber_handlesZeroPositiveNegativeAndLongMinValue() {
        val zero = decomposeTickerNumber(0L)
        assertFalse(zero.isNegative)
        assertNull(zero.sign)
        assertEquals("0", zero.integerDigits)
        assertNull(zero.fractionDigits)
        assertEquals("0", zero.formattedText)

        val positive = decomposeTickerNumber(1208L)
        assertFalse(positive.isNegative)
        assertEquals("1208", positive.integerDigits)
        assertEquals("1208", positive.formattedText)

        val negative = decomposeTickerNumber(-42L)
        assertTrue(negative.isNegative)
        assertEquals('-', negative.sign)
        assertEquals("42", negative.integerDigits)
        assertEquals("-42", negative.formattedText)

        val minLong = decomposeTickerNumber(Long.MIN_VALUE)
        assertTrue(minLong.isNegative)
        assertEquals("9223372036854775808", minLong.integerDigits)
        assertEquals("-9223372036854775808", minLong.formattedText)
    }

    @Test
    fun resolveTickerDirection_tracksGlobalDeltaAndPreservesOnUnchangedValue() {
        assertEquals(1, resolveTickerDirection(previousValue = 9L, currentValue = 10L, lastDirection = -1))
        assertEquals(-1, resolveTickerDirection(previousValue = 10L, currentValue = 9L, lastDirection = 1))
        assertEquals(-1, resolveTickerDirection(previousValue = 10L, currentValue = 10L, lastDirection = -1))
        assertEquals(1, resolveTickerDirection(previousValue = 10L, currentValue = 10L, lastDirection = 1))

        assertEquals(1, resolveTickerDirection(previousValue = 1.9, currentValue = 2.0, lastDirection = -1))
        assertEquals(-1, resolveTickerDirection(previousValue = 2.0, currentValue = 1.9, lastDirection = 1))
        assertEquals(-1, resolveTickerDirection(previousValue = 1.5, currentValue = 1.5, lastDirection = -1))
    }

    @Test
    fun parseTickerTextSegments_handlesIntegersDecimalsSignsLeadingZerosAndOverflow() {
        assertEquals(emptyList<TickerTextSegment>(), parseTickerTextSegments(""))
        assertEquals(
            listOf(TickerTextSegment.Literal("Auto")),
            parseTickerTextSegments("Auto"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Literal("Found "),
                TickerTextSegment.Number(
                    TickerNumberParts(null, "42", null, 42.0, "42"),
                ),
                TickerTextSegment.Literal(" books"),
            ),
            parseTickerTextSegments("Found 42 books"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Literal("Downloading "),
                TickerTextSegment.Number(
                    TickerNumberParts(null, "3", null, 3.0, "3"),
                ),
                TickerTextSegment.Literal(" / "),
                TickerTextSegment.Number(
                    TickerNumberParts(null, "12", null, 12.0, "12"),
                ),
            ),
            parseTickerTextSegments("Downloading 3 / 12"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Literal("Delta "),
                TickerTextSegment.Number(
                    TickerNumberParts('-', "5", null, -5.0, "-5"),
                ),
                TickerTextSegment.Literal("%"),
            ),
            parseTickerTextSegments("Delta -5%"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(
                    TickerNumberParts('+', "25", null, 25.0, "+25"),
                ),
                TickerTextSegment.Literal("% vs prev. day"),
            ),
            parseTickerTextSegments("+25% vs prev. day"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(
                    TickerNumberParts(null, "1", "05", 1.05, "1.05"),
                ),
                TickerTextSegment.Literal("x"),
            ),
            parseTickerTextSegments("1.05x"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(
                    TickerNumberParts('-', "0", "5", -0.5, "-0.5"),
                ),
                TickerTextSegment.Literal(" sp"),
            ),
            parseTickerTextSegments("-0.5 sp"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(
                    TickerNumberParts(null, "2026", null, 2026.0, "2026"),
                ),
                TickerTextSegment.Literal("-"),
                TickerTextSegment.Number(
                    TickerNumberParts(null, "12", null, 12.0, "12"),
                ),
            ),
            parseTickerTextSegments("2026-12"),
        )
        assertEquals(
            listOf(
                TickerTextSegment.Number(
                    TickerNumberParts(null, "14", null, 14.0, "14"),
                ),
                TickerTextSegment.Literal(":"),
                TickerTextSegment.Number(
                    TickerNumberParts(null, "05", null, 5.0, "05"),
                ),
            ),
            parseTickerTextSegments("14:05"),
        )
        assertEquals(
            listOf(TickerTextSegment.Literal("99999999999999999999999999")),
            parseTickerTextSegments("99999999999999999999999999"),
        )
    }

    @Test
    fun parseTickerTextFrame_producesDistinctStructuralSignatures() {
        assertEquals("L", parseTickerTextFrame("Auto").signature)
        assertEquals("NL", parseTickerTextFrame("3 cols").signature)
        assertEquals("NL", parseTickerTextFrame("18.5 sp").signature)
        assertEquals("NLNL", parseTickerTextFrame("1h 20m").signature)
        assertEquals("LNL", parseTickerTextFrame("< 1m").signature)
    }

    @Test
    fun resolveNextDrumTarget_handlesSingleStepCarryBorrowAndUnchangedDigit() {
        assertEquals(3, resolveNextDrumTarget(visualPosition = 2f, currentTargetStep = 2, newDigit = 3, direction = 1))
        assertEquals(2, resolveNextDrumTarget(visualPosition = 2f, currentTargetStep = 2, newDigit = 2, direction = 1))
        assertEquals(10, resolveNextDrumTarget(visualPosition = 9f, currentTargetStep = 9, newDigit = 0, direction = 1))
        assertEquals(9, resolveNextDrumTarget(visualPosition = 10f, currentTargetStep = 10, newDigit = 9, direction = -1))
        assertEquals(-1, resolveNextDrumTarget(visualPosition = 0f, currentTargetStep = 0, newDigit = 9, direction = -1))
    }

    @Test
    fun resolveNextDrumTarget_continuousRapidScrubbingMaintainsForwardRunwayAndCapsBacklog() {
        var visualPos = 0f
        var targetStep = 0
        for (value in 1..60) {
            val digit = value % 10
            targetStep = resolveNextDrumTarget(
                visualPosition = visualPos,
                currentTargetStep = targetStep,
                newDigit = digit,
                direction = 1,
            )
            assertEquals(digit, Math.floorMod(targetStep, 10))
            val lead = targetStep - visualPos
            assertTrue("Expected positive forward lead on value=$value, got $lead", lead > 0f)
            assertTrue("Expected bounded backlog <= 11 on value=$value, got $lead", lead <= 11f)
            // 模拟阻尼弹簧每帧追赶约 35% 距离，验证快速拖动时绝不反向急刹。
            visualPos += (targetStep - visualPos) * 0.35f
        }
    }

    @Test
    fun resolveNextDrumTarget_reversesImmediatelyOnDirectionFlipWithoutExtraSpin() {
        // 慢速拖动 4 -> 5 中途（4.35）反手回拉至 4，直接落回 4 而非多转一圈。
        assertEquals(
            4,
            resolveNextDrumTarget(visualPosition = 4.35f, currentTargetStep = 5, newDigit = 4, direction = -1),
        )
        // 高速前拉累计提前量（visual=7.0, target=13）时反手回拉至 2，目标立刻折返至 visual 之下（2）。
        assertEquals(
            2,
            resolveNextDrumTarget(visualPosition = 7.0f, currentTargetStep = 13, newDigit = 2, direction = -1),
        )
        // 高速回拉累计提前量（visual=7.0, target=1）时反手前拉至 2，目标立刻折返至 visual 之上（12）。
        assertEquals(
            12,
            resolveNextDrumTarget(visualPosition = 7.0f, currentTargetStep = 1, newDigit = 2, direction = 1),
        )
    }

    @Test
    fun drumGlyphAlpha_staysCrispNearCenterAndFadesAtEdges() {
        assertEquals(1f, drumGlyphAlpha(0f), 1e-4f)
        assertTrue("Expected midpoint alpha > 0.7 for crisp spinning legibility", drumGlyphAlpha(0.5f) > 0.7f)
        assertEquals(0f, drumGlyphAlpha(1f), 1e-4f)
    }

    @Test
    fun computeSegmentedRowLayout_handlesCenterStartEndRtlSpacedByAndEmpty() {
        val density = Density(density = 2f)
        val advances = floatArrayOf(40f, 20f)
        val heights = intArrayOf(30, 30)
        val baselines = intArrayOf(24, 24)

        val centerTight = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = Constraints(minWidth = 0, maxWidth = 200),
            horizontalArrangement = Arrangement.Center,
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertEquals(60, centerTight.width)
        assertArrayEquals(intArrayOf(0, 40), centerTight.placeXs)

        val centerWide = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = Constraints(minWidth = 100, maxWidth = 100),
            horizontalArrangement = Arrangement.Center,
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertEquals(100, centerWide.width)
        assertArrayEquals(intArrayOf(20, 60), centerWide.placeXs)

        val startWide = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = Constraints(minWidth = 100, maxWidth = 100),
            horizontalArrangement = Arrangement.Start,
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertArrayEquals(intArrayOf(0, 40), startWide.placeXs)

        val endWideLtr = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = Constraints(minWidth = 100, maxWidth = 100),
            horizontalArrangement = Arrangement.End,
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertArrayEquals(intArrayOf(40, 80), endWideLtr.placeXs)

        val startWideRtl = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = Constraints(minWidth = 100, maxWidth = 100),
            horizontalArrangement = Arrangement.Start,
            layoutDirection = LayoutDirection.Rtl,
            density = density,
        )
        assertArrayEquals(intArrayOf(60, 40), startWideRtl.placeXs)

        val spaced = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = Constraints(minWidth = 0, maxWidth = 200),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertEquals(68, spaced.width)
        assertArrayEquals(intArrayOf(0, 48), spaced.placeXs)

        val empty = computeSegmentedRowLayout(
            advances = FloatArray(0),
            heights = IntArray(0),
            baselines = IntArray(0),
            constraints = Constraints(minWidth = 12, maxWidth = 100, minHeight = 16, maxHeight = 100),
            horizontalArrangement = Arrangement.Center,
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertEquals(12, empty.width)
        assertEquals(16, empty.height)
        assertEquals(AlignmentLine.Unspecified, empty.baseline)
    }

    @Test
    fun computeSegmentedRowLayout_alignsBaselinesAndCentersWithinMinHeight() {
        val density = Density(density = 1f)
        val layout = computeSegmentedRowLayout(
            advances = floatArrayOf(80f, 24f),
            heights = intArrayOf(60, 24),
            baselines = intArrayOf(48, 18),
            constraints = Constraints(minHeight = 80, maxHeight = 80),
            horizontalArrangement = Arrangement.Start,
            layoutDirection = LayoutDirection.Ltr,
            density = density,
        )
        assertEquals(80, layout.height)
        assertEquals(58, layout.baseline)
        assertArrayEquals(intArrayOf(10, 40), layout.placeYs)
    }
}
