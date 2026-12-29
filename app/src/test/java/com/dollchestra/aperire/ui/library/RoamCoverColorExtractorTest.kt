package com.dollchestra.aperire.ui.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamCoverColorExtractorTest {

    @Test
    fun extractDominantRoamCoverColor_detectsPrimaryHuesAndAchromaticCovers() {
        val redPixels = IntArray(20 * 20) { 0xFFD93829.toInt() }
        val red = extractDominantRoamCoverColor(redPixels, width = 20, height = 20)
        assertTrue(red.isChromatic)
        assertTrue("Expected red hue near 0/360, got ${red.hueDegrees}", red.hueDegrees < 20f || red.hueDegrees > 340f)

        val bluePixels = IntArray(20 * 20) { 0xFF2B6CB0.toInt() }
        val blue = extractDominantRoamCoverColor(bluePixels, width = 20, height = 20)
        assertTrue(blue.isChromatic)
        assertTrue("Expected blue hue near 210, got ${blue.hueDegrees}", blue.hueDegrees in 190f..230f)

        val grayPixels = IntArray(20 * 20) { 0xFF888888.toInt() }
        val gray = extractDominantRoamCoverColor(grayPixels, width = 20, height = 20)
        assertFalse(gray.isChromatic)
        assertTrue(gray.lightness in 0.45f..0.60f)
    }

    @Test
    fun extractDominantRoamCoverColor_capturesAccentOnLightPaperBackground() {
        val pixels = IntArray(20 * 20) { idx ->
            val x = idx % 20
            val y = idx / 20
            if (x in 6..13 && y in 6..13) 0xFF2E8B57.toInt() else 0xFFF7F4EE.toInt()
        }
        val color = extractDominantRoamCoverColor(pixels, width = 20, height = 20)
        assertTrue(color.isChromatic)
        assertTrue("Expected green hue near 146, got ${color.hueDegrees}", color.hueDegrees in 125f..170f)
    }
}
