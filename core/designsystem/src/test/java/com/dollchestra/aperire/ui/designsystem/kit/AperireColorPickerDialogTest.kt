package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.ui.designsystem.theme.toHex
import org.junit.Assert.assertEquals
import org.junit.Test

class AperireColorPickerDialogTest {

    @Test
    fun testColorToHex() {
        val red = Color(0xFFFF0000)
        assertEquals("#FF0000", red.toHex())

        val green = Color(0xFF00FF00)
        assertEquals("#00FF00", green.toHex())

        val custom = Color(0xFFD67B49)
        assertEquals("#D67B49", custom.toHex())
    }

    @Test
    fun testHsvToColorAndRoundTrip() {
        // Red: Hue = 0, Sat = 1, Val = 1
        val redColor = hsvToColor(0f, 1f, 1f)
        assertEquals("#FF0000", redColor.toHex())

        // Custom hex #D67B49
        val original = Color(0xFFD67B49)
        val hsv = colorToHsv(original)
        val reconstructed = hsvToColor(hsv[0], hsv[1], hsv[2])
        
        // Max difference per channel <= 1 unit due to rounding
        assertEquals(original.toHex(), reconstructed.toHex())
    }

    @Test
    fun testBlackAndWhiteExtremes() {
        val white = Color.White
        val whiteHsv = colorToHsv(white)
        assertEquals(0f, whiteHsv[1], 0.01f) // Saturation is 0
        assertEquals(1f, whiteHsv[2], 0.01f) // Value is 1

        val black = Color.Black
        val blackHsv = colorToHsv(black)
        assertEquals(0f, blackHsv[2], 0.01f) // Value is 0
    }
}
