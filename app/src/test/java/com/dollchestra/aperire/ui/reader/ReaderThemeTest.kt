package com.dollchestra.aperire.ui.reader

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.buildAppColorScheme
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.materialkolor.ktx.ContrastThreshold
import com.materialkolor.ktx.hasEnoughContrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

        val blueScheme = buildAppColorScheme(
            seedColor = Color(0xFF2B5B9E),
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val unknownFallback = settings.copy(selectedThemeId = "non_existent_theme")
        assertTrue(unknownFallback.usesMonetTheme())
        assertEquals(
            computeMonetReadingColors(blueScheme).background,
            unknownFallback.resolveColors(isSystemInDark = false, monetColorScheme = blueScheme).background,
        )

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
        assertFalse(customSettings.usesMonetTheme())
        assertEquals(parseHexColor("#112233"), customSettings.resolveColors(isSystemInDark = false).background)
    }

    @Test
    fun computeMonetReadingColors_adaptsToSeedDarkAndPureOledWithHighContrast() {
        val greenLight = buildAppColorScheme(
            seedColor = Color(0xFF2E6B47),
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val blueLight = buildAppColorScheme(
            seedColor = Color(0xFF2B5B9E),
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val greenDark = buildAppColorScheme(
            seedColor = Color(0xFF2E6B47),
            isDark = true,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val greenPureDark = buildAppColorScheme(
            seedColor = Color(0xFF2E6B47),
            isDark = true,
            isAmoled = true,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )

        val lightColors = computeMonetReadingColors(greenLight)
        val blueLightColors = computeMonetReadingColors(blueLight)
        val darkColors = computeMonetReadingColors(greenDark)
        val pureDarkColors = computeMonetReadingColors(greenPureDark)

        assertFalse(lightColors.isDark)
        assertTrue(darkColors.isDark)
        assertTrue(pureDarkColors.isDark)
        assertNotEquals(lightColors.background, blueLightColors.background)
        assertEquals(Color.Black, pureDarkColors.background)
        assertNotEquals(Color.Black, darkColors.background)
        assertTrue(lightColors.onBackground.hasEnoughContrast(lightColors.background, ContrastThreshold.WcagAaaNormalText))
        assertTrue(darkColors.onBackground.hasEnoughContrast(darkColors.background, ContrastThreshold.WcagAaaNormalText))
        assertTrue(pureDarkColors.onBackground.hasEnoughContrast(pureDarkColors.background, ContrastThreshold.WcagAaaNormalText))
    }
}
