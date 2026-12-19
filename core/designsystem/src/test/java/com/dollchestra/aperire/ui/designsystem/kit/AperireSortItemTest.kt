package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.DefaultSeedColorPresets
import com.dollchestra.aperire.ui.designsystem.theme.buildAppColorScheme
import com.materialkolor.ktx.contrastRatio
import com.materialkolor.ktx.toHct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AperireSortItemTest {

    @Test
    fun sortOrderOptionNextCyclesThroughAllThreeStates() {
        assertEquals(
            listOf(SortOrderOption.Ascending, SortOrderOption.Descending, SortOrderOption.Random),
            SortOrderOption.entries,
        )
        assertEquals(SortOrderOption.Descending, SortOrderOption.Ascending.next())
        assertEquals(SortOrderOption.Random, SortOrderOption.Descending.next())
        assertEquals(SortOrderOption.Ascending, SortOrderOption.Random.next())
    }

    @Test
    fun triadicSortHuesFormEquilateral120DegreeTriad() {
        val anchors = listOf(0.0, 16.0, 65.0, 148.0, 215.0, 260.0, 285.0, 359.5)
        for (anchor in anchors) {
            val (descendingHue, randomHue) = resolveTriadicSortHues(anchor)
            assertTrue(descendingHue in 0.0..<360.0)
            assertTrue(randomHue in 0.0..<360.0)
            assertEquals(120.0, angularDistance(anchor, descendingHue), 0.01)
            assertEquals(120.0, angularDistance(anchor, randomHue), 0.01)
            assertEquals(120.0, angularDistance(descendingHue, randomHue), 0.01)
        }
    }

    @Test
    fun sortOrderPalettesSeparateAllThreeStatesAndMaintainContrastAcrossAllThemes() {
        val modes = listOf(
            false to false,
            true to false,
            true to true,
        )
        for (preset in DefaultSeedColorPresets) {
            for (style in PaletteStylePreference.entries) {
                for ((isDark, isAmoled) in modes) {
                    val scheme = buildAppColorScheme(
                        seedColor = preset.color,
                        isDark = isDark,
                        isAmoled = isAmoled,
                        style = style,
                        specVersion = ColorSpecVersion.Spec2025,
                    )
                    val palettes = resolveSortOrderPalettes(scheme)
                    val context = "${preset.hex}/$style/dark=$isDark/amoled=$isAmoled"

                    assertEquals(scheme.primaryContainer, palettes.ascending.container)
                    assertNotEquals(
                        "Ascending & Descending must differ ($context)",
                        palettes.ascending.container,
                        palettes.descending.container,
                    )
                    assertNotEquals(
                        "Descending & Random must differ ($context)",
                        palettes.descending.container,
                        palettes.random.container,
                    )
                    assertNotEquals(
                        "Ascending & Random must differ ($context)",
                        palettes.ascending.container,
                        palettes.random.container,
                    )

                    val descendingContrast = palettes.descending.onContainer.contrastRatio(palettes.descending.container)
                    val randomContrast = palettes.random.onContainer.contrastRatio(palettes.random.container)

                    assertTrue("Low descending contrast ($descendingContrast) for $context", descendingContrast >= 6.0f)
                    assertTrue("Low random contrast ($randomContrast) for $context", randomContrast >= 6.0f)

                    if (style == PaletteStylePreference.Monochrome) {
                        assertTrue(
                            "Monochrome descending should stay achromatic ($context)",
                            isAchromaticRgb(palettes.descending.container),
                        )
                        assertTrue(
                            "Monochrome random should stay achromatic ($context)",
                            isAchromaticRgb(palettes.random.container),
                        )
                    } else {
                        val descHue = palettes.descending.container.toHct().hue
                        val randHue = palettes.random.container.toHct().hue
                        assertTrue(
                            "Descending & Random hues too close (${angularDistance(descHue, randHue)} deg) for $context",
                            angularDistance(descHue, randHue) >= 95.0,
                        )
                    }
                }
            }
        }
    }

    private fun isAchromaticRgb(color: Color): Boolean {
        val maxChannel = maxOf(color.red, color.green, color.blue)
        val minChannel = minOf(color.red, color.green, color.blue)
        return maxChannel - minChannel <= 0.02f
    }

    private fun angularDistance(a: Double, b: Double): Double {
        val raw = abs(a - b) % 360.0
        return if (raw > 180.0) 360.0 - raw else raw
    }
}
