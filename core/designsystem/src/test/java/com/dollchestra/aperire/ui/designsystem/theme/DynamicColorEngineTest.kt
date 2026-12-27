package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.ktx.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicColorEngineTest {

    @Test
    fun testParseHexColorValid() {
        val parsed = parseHexColor("#00677F")
        assertEquals(Color(0xFF00677F), parsed)

        val withoutHash = parseHexColor("6750A4")
        assertEquals(Color(0xFF6750A4), parsedColorWithoutHash = withoutHash)
    }

    private fun assertEquals(expected: Color, parsedColorWithoutHash: Color) {
        assertEquals(expected.value, parsedColorWithoutHash.value)
    }

    @Test
    fun testParseHexColorInvalidFallback() {
        val fallback = Color(0xFFFF0000)
        val parsed = parseHexColor("invalid", fallback = fallback)
        assertEquals(fallback, parsed)
    }

    @Test
    fun testPaletteStyleMapping() {
        assertEquals(PaletteStyle.TonalSpot, PaletteStylePreference.TonalSpot.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Vibrant, PaletteStylePreference.Vibrant.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Expressive, PaletteStylePreference.Expressive.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Rainbow, PaletteStylePreference.Rainbow.toMaterialKolorStyle())
        assertEquals(PaletteStyle.FruitSalad, PaletteStylePreference.FruitSalad.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Monochrome, PaletteStylePreference.Monochrome.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Neutral, PaletteStylePreference.Neutral.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Fidelity, PaletteStylePreference.Fidelity.toMaterialKolorStyle())
        assertEquals(PaletteStyle.Content, PaletteStylePreference.Content.toMaterialKolorStyle())
        assertTrue(PaletteStylePreference.Cmf.toMaterialKolorStyle() is PaletteStyle.Cmf)
    }

    @Test
    fun testSpecVersionProducesDifference() {
        assertEquals(ColorSpec.SpecVersion.SPEC_2021, ColorSpecVersion.Spec2021.toMaterialKolorSpecVersion())
        assertEquals(ColorSpec.SpecVersion.SPEC_2025, ColorSpecVersion.Spec2025.toMaterialKolorSpecVersion())
        assertEquals(ColorSpec.SpecVersion.SPEC_2026, ColorSpecVersion.Spec2026.toMaterialKolorSpecVersion())

        val seed = Color(0xFF00677F)
        val scheme2021 = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2021,
        )
        val scheme2025 = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val scheme2026 = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2026,
        )
        val schemeCmf = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
        )
        assertNotEquals(scheme2021.surfaceContainer, scheme2025.surfaceContainer)
        assertNotEquals(Color.Unspecified, scheme2026.primary)
        assertNotEquals(Color.Unspecified, schemeCmf.primary)
        // Non-CMF styles resolve Spec2026 to Spec2025; CMF resolves any spec to Spec2026
        assertEquals(scheme2025.primary, scheme2026.primary)
        assertEquals(scheme2025.surfaceContainer, scheme2026.surfaceContainer)
        assertEquals(
            ColorSpec.SpecVersion.SPEC_2025,
            resolveDynamicScheme(seed, false, PaletteStylePreference.TonalSpot, ColorSpecVersion.Spec2026).specVersion,
        )
        assertEquals(
            ColorSpec.SpecVersion.SPEC_2026,
            resolveDynamicScheme(seed, false, PaletteStylePreference.Cmf, ColorSpecVersion.Spec2025).specVersion,
        )
    }

    @Test
    fun testPureDarkBuildsTrueBlackCanvasAndCompressedOledSurfaceLadder() {
        val seed = Color(0xFF2E6B47)
        val standardDark = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val pureDark = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = true,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val pureDarkCmf = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = true,
            style = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
        )

        assertTrue(pureDarkCmf.isPureDark)
        assertTrue(pureDarkCmf.surface.luminance() < pureDarkCmf.surfaceContainerLow.luminance())
        assertTrue(pureDarkCmf.surfaceContainerLow.luminance() < pureDarkCmf.surfaceContainer.luminance())
        assertTrue(pureDarkCmf.surfaceContainer.luminance() < pureDarkCmf.surfaceContainerHigh.luminance())
        assertTrue(pureDarkCmf.surfaceContainerHigh.luminance() < pureDarkCmf.surfaceBright.luminance())
        assertTrue(pureDarkCmf.surfaceBright.luminance() < pureDarkCmf.surfaceContainerHighest.luminance())

        assertFalse(standardDark.isPureDark)
        assertTrue(pureDark.isPureDark)

        assertEquals(Color.Black, pureDark.background)
        assertEquals(Color.Black, pureDark.surface)
        assertEquals(Color.Black, pureDark.surfaceDim)
        assertEquals(Color.Black, pureDark.surfaceContainerLowest)
        assertEquals(Color.Black, pureDark.canvasContainer)

        assertTrue(pureDark.surfaceContainerLow.luminance() < standardDark.surfaceContainerLow.luminance())
        assertTrue(pureDark.surfaceContainer.luminance() < standardDark.surfaceContainer.luminance())
        assertTrue(pureDark.surfaceContainerHigh.luminance() < standardDark.surfaceContainerHigh.luminance())
        assertTrue(pureDark.surfaceBright.luminance() < standardDark.surfaceBright.luminance())
        assertTrue(pureDark.surfaceContainerHighest.luminance() < standardDark.surfaceContainerHighest.luminance())

        assertTrue(pureDark.surface.luminance() < pureDark.surfaceContainerLow.luminance())
        assertTrue(pureDark.surfaceContainerLow.luminance() < pureDark.surfaceContainer.luminance())
        assertTrue(pureDark.surfaceContainer.luminance() < pureDark.surfaceContainerHigh.luminance())
        assertTrue(pureDark.surfaceContainerHigh.luminance() < pureDark.surfaceBright.luminance())
        assertTrue(pureDark.surfaceBright.luminance() < pureDark.surfaceContainerHighest.luminance())
    }

    @Test
    fun testCanvasContainerRoleAcrossLightStandardDarkAndPureDark() {
        val seed = Color(0xFF2E6B47)
        val light = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = true,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )
        val standardDark = buildAppColorScheme(
            seedColor = seed,
            isDark = true,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
        )

        assertFalse(light.isDark)
        assertFalse(light.isPureDark)
        assertEquals(light.surfaceContainer, light.canvasContainer)

        assertTrue(standardDark.isDark)
        assertEquals(standardDark.surface, standardDark.canvasContainer)
    }

    @Test
    fun testCmfDualSeedAndContrast() {
        val seed = Color(0xFF2E6B47)
        val cmfSingle = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
        )
        val cmfDual = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
            tertiarySeedColor = Color(0xFF9C4146),
        )
        assertNotEquals(cmfSingle.tertiary, cmfDual.tertiary)

        val defaultContrast = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
            contrastLevel = ContrastLevelPreference.Default,
        )
        val highContrast = buildAppColorScheme(
            seedColor = seed,
            isDark = false,
            isAmoled = false,
            style = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
            contrastLevel = ContrastLevelPreference.High,
        )
        assertTrue(
            highContrast.primary.contrastRatio(highContrast.surface) >=
                defaultContrast.primary.contrastRatio(defaultContrast.surface)
        )
    }

    @Test
    fun testHexFormattingAndOptionalParsing() {
        assertEquals("#2E6B47", 0xFF2E6B47.toInt().toRgbHex())
        assertEquals("#00677F", Color(0xFF00677F).toHex())
        assertEquals(Color(0xFF6750A4), parseOptionalHexColor(" #6750a4 "))
        assertEquals(null, parseOptionalHexColor("ZZZZZZ"))
        assertEquals(null, parseOptionalHexColor(null))
    }

    @Test
    fun testPreviewColorsForStyleMatchesLightColorSchemeAcrossStyles() {
        val seed = Color(0xFF2E6B47)
        val tertiary = Color(0xFF9C4146)
        val cases = listOf(
            Triple(PaletteStylePreference.TonalSpot, ColorSpecVersion.Spec2025, ContrastLevelPreference.Default),
            Triple(PaletteStylePreference.Expressive, ColorSpecVersion.Spec2021, ContrastLevelPreference.High),
            Triple(PaletteStylePreference.Cmf, ColorSpecVersion.Spec2026, ContrastLevelPreference.Medium),
        )
        cases.forEach { (style, spec, contrast) ->
            val swatch = previewColorsForStyle(
                seed = seed,
                style = style,
                specVersion = spec,
                contrastLevel = contrast,
                tertiarySeedColor = tertiary,
            )
            val scheme = buildAppColorScheme(
                seedColor = seed,
                isDark = false,
                isAmoled = false,
                style = style,
                specVersion = spec,
                contrastLevel = contrast,
                tertiarySeedColor = tertiary,
            )
            assertEquals(scheme.primary, swatch.primary)
            assertEquals(scheme.secondary, swatch.secondary)
            assertEquals(scheme.tertiary, swatch.tertiary)
            assertEquals(scheme.surfaceContainer, swatch.container)
        }
    }
}
