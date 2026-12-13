package com.dollchestra.aperire.ui.designsystem.kit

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
}
