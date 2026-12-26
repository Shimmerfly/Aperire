package com.dollchestra.aperire.ui.reader

import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemeTest {

    @Test
    fun testReadingSettingsResolveColors() {
        val settings = ReadingSettings(
            themeMode = DarkModePreference.Light,
            selectedThemeId = "wheat"
        )
        val colors = settings.resolveColors(isSystemInDark = true)
        assertFalse(colors.isDark)
        assertEquals(parseHexColor("#F5EEDC"), colors.background)

        val darkSettings = settings.copy(themeMode = DarkModePreference.Dark)
        val darkColors = darkSettings.resolveColors(isSystemInDark = false)
        assertTrue(darkColors.isDark)
        assertEquals(parseHexColor("#181512"), darkColors.background)

        val systemSettings = settings.copy(themeMode = DarkModePreference.System)
        assertTrue(systemSettings.resolveColors(isSystemInDark = true).isDark)
        assertFalse(systemSettings.resolveColors(isSystemInDark = false).isDark)

        val unknownFallback = settings.copy(selectedThemeId = "non_existent_theme")
        assertEquals(parseHexColor("#F5EEDC"), unknownFallback.resolveColors(isSystemInDark = false).background)

        val customTheme = ReaderThemeItem(
            id = "custom_sepia",
            name = "Custom",
            isBuiltIn = false,
            lightBgHex = "#112233",
            lightTextHex = "#445566",
            darkBgHex = "#010203",
            darkTextHex = "#AABBCC"
        )
        val customSettings = settings.copy(
            selectedThemeId = "CUSTOM_SEPIA",
            customThemes = listOf(customTheme)
        )
        assertEquals(parseHexColor("#112233"), customSettings.resolveColors(isSystemInDark = false).background)
    }
}
