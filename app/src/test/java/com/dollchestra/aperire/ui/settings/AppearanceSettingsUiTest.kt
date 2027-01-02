package com.dollchestra.aperire.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.system.AppIcon
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AppearanceSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appearanceSettings_eachSpecShowsDedicatedPaletteMenuWithoutDisablingSpec() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(AppearanceSettings())

        composeRule.setContent {
            AperireTheme {
                AppearanceSettingsContent(
                    settings = settings,
                    onAction = { action ->
                        settings = when (action) {
                            is AppearanceAction.SelectSpecVersion -> settings.copy(
                                specVersion = action.spec,
                                paletteStyle = action.spec.resolvePaletteStyle(settings.paletteStyle),
                            )
                            is AppearanceAction.SelectPaletteStyle -> settings.copy(
                                paletteStyle = action.style,
                            ).normalized()
                            else -> settings
                        }
                    },
                )
            }
        }

        val specTitle = context.getString(R.string.appearance_color_spec)
        val paletteTitle = context.getString(R.string.appearance_palette_style)
        val spec2025Label = context.getString(R.string.palette_preview_spec_2025)
        val spec2026Label = context.getString(R.string.palette_preview_spec_2026)
        val cmfLabel = context.getString(R.string.appearance_palette_cmf)
        val tonalSpotLabel = context.getString(R.string.appearance_palette_tonal_spot)
        val tertiarySeedTitle = context.getString(R.string.appearance_cmf_tertiary_seed)

        val listNode = composeRule.onNode(hasScrollToNodeAction())

        // Under Spec 2025, Palette style menu excludes CMF
        listNode.performScrollToNode(hasText(paletteTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paletteTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(cmfLabel).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.appearance_palette_expressive)).performClick()
        composeRule.waitForIdle()
        assertEquals(PaletteStylePreference.Expressive, settings.paletteStyle)

        // Switching Color specification to Spec 2026 keeps selector enabled and activates CMF
        listNode.performScrollToNode(hasText(specTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(specTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(spec2026Label).performClick()
        composeRule.waitForIdle()

        assertEquals(ColorSpecVersion.Spec2026, settings.specVersion)
        assertEquals(PaletteStylePreference.Cmf, settings.paletteStyle)
        composeRule.onNodeWithText(specTitle).assertIsEnabled()
        listNode.performScrollToNode(hasText(tertiarySeedTitle))
        composeRule.onNodeWithText(cmfLabel).assertExists()
        composeRule.onNodeWithText(tertiarySeedTitle).assertExists()

        // Under Spec 2026, Palette style menu only lists CMF
        listNode.performScrollToNode(hasText(paletteTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(paletteTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(tonalSpotLabel).assertDoesNotExist()
        composeRule.onAllNodesWithText(cmfLabel).onLast().performClick()
        composeRule.waitForIdle()

        // Switching back to Spec 2025 remains enabled and restores a non-CMF palette menu
        listNode.performScrollToNode(hasText(specTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(specTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(spec2025Label).performClick()
        composeRule.waitForIdle()
        assertEquals(ColorSpecVersion.Spec2025, settings.specVersion)
        assertEquals(PaletteStylePreference.TonalSpot, settings.paletteStyle)
    }

    @Test
    fun appearanceSettings_topBarResetConfirmAndMergedPalettePreviewEntryWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(AppearanceSettings())
        var navigatedToPalettePreview = false

        composeRule.setContent {
            AperireTheme {
                AppearanceSettingsContent(
                    settings = settings,
                    onAction = { action ->
                        when (action) {
                            AppearanceAction.ResetToDefaults -> settings = AppearanceSettings.DEFAULT
                            AppearanceAction.NavigateToPalettePreview -> navigatedToPalettePreview = true
                            else -> Unit
                        }
                    },
                )
            }
        }

        val resetCd = context.getString(R.string.appearance_reset)
        val resetConfirmLabel = context.getString(R.string.appearance_reset_confirm)
        val palettePreviewEntry = context.getString(R.string.appearance_palette_preview_entry)

        composeRule.onNodeWithContentDescription(resetCd).assertIsNotEnabled()

        composeRule.runOnIdle {
            settings = settings.copy(
                darkMode = DarkModePreference.Dark,
                amoledDark = true,
                paletteStyle = PaletteStylePreference.Expressive,
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(resetCd).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(resetConfirmLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(AppearanceSettings.DEFAULT, settings)
        composeRule.onNodeWithContentDescription(resetCd).assertIsNotEnabled()

        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText(palettePreviewEntry))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(palettePreviewEntry).performClick()
        composeRule.waitForIdle()

        assertTrue(navigatedToPalettePreview)
    }

    @Test
    fun appearanceSettings_heroThemeModeSelectorSwitchesModeAndGatesAmoled() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(AppearanceSettings(darkMode = DarkModePreference.System))

        composeRule.setContent {
            AperireTheme(appearanceSettings = settings) {
                AppearanceSettingsContent(
                    settings = settings,
                    onAction = { action ->
                        if (action is AppearanceAction.SelectDarkMode) {
                            settings = settings.copy(darkMode = action.mode)
                        }
                    },
                )
            }
        }

        val systemLabel = context.getString(R.string.appearance_theme_mode_system)
        val lightLabel = context.getString(R.string.appearance_theme_mode_light)
        val darkLabel = context.getString(R.string.appearance_theme_mode_dark)
        val amoledTitle = context.getString(R.string.appearance_amoled_black)

        composeRule.onNodeWithText(systemLabel).assertIsSelected()
        composeRule.onNodeWithText(amoledTitle).assertIsEnabled()

        composeRule.onNodeWithText(lightLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(DarkModePreference.Light, settings.darkMode)
        composeRule.onNodeWithText(lightLabel).assertIsSelected()
        composeRule.onNodeWithText(amoledTitle).assertIsEnabled()

        composeRule.onNodeWithText(darkLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(DarkModePreference.Dark, settings.darkMode)
        composeRule.onNodeWithText(darkLabel).assertIsSelected()
        composeRule.onNodeWithText(amoledTitle).assertIsEnabled()
    }

    @Test
    fun appearanceSettings_bookDynamicColorSwitchDispatchesToggleAction() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(AppearanceSettings())

        composeRule.setContent {
            AperireTheme(appearanceSettings = settings) {
                AppearanceSettingsContent(
                    settings = settings,
                    onAction = { action ->
                        if (action is AppearanceAction.ToggleBookDynamicColor) {
                            settings = settings.copy(bookDynamicColor = action.enabled)
                        }
                    },
                )
            }
        }

        val bookColorTitle = context.getString(R.string.appearance_book_dynamic_color)
        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText(bookColorTitle))
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookColorTitle).performClick()
        composeRule.waitForIdle()
        assertTrue(settings.bookDynamicColor)
    }

    @Test
    fun appearanceSettings_appIconSelectorDispatchesSelectedIconAndHolidaySwitch() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var currentIcon by mutableStateOf(AppIcon.Light)
        var autoHolidayIcon by mutableStateOf(true)

        composeRule.setContent {
            AperireTheme {
                AppearanceSettingsContent(
                    settings = AppearanceSettings(),
                    currentAppIcon = currentIcon,
                    autoHolidayIcon = autoHolidayIcon,
                    onAction = { action ->
                        when (action) {
                            is AppearanceAction.SelectAppIcon -> currentIcon = action.icon
                            is AppearanceAction.ToggleAutoHolidayIcon -> autoHolidayIcon = action.enabled
                            else -> Unit
                        }
                    },
                )
            }
        }

        val iconSectionTitle = context.getString(R.string.appearance_app_icon)
        val autoHolidayTitle = context.getString(R.string.appearance_app_icon_auto_holiday)
        val christmasLabel = context.getString(R.string.appearance_app_icon_christmas)
        val chineseNewYearLabel = context.getString(R.string.appearance_app_icon_chinese_new_year)
        val botanicalLabel = context.getString(R.string.appearance_app_icon_botanical)
        val darkLabel = context.getString(R.string.appearance_app_icon_dark)

        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText(iconSectionTitle))
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(christmasLabel).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(AppIcon.Christmas, currentIcon)
        composeRule.onNodeWithContentDescription(christmasLabel).assertIsSelected()

        composeRule.onNodeWithContentDescription(chineseNewYearLabel).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(AppIcon.ChineseNewYear, currentIcon)
        composeRule.onNodeWithContentDescription(chineseNewYearLabel).assertIsSelected()

        composeRule.onNodeWithContentDescription(botanicalLabel).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(AppIcon.Botanical, currentIcon)
        composeRule.onNodeWithContentDescription(botanicalLabel).assertIsSelected()

        composeRule.onNodeWithContentDescription(darkLabel).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(AppIcon.Dark, currentIcon)
        composeRule.onNodeWithContentDescription(darkLabel).assertIsSelected()

        listNode.performScrollToNode(hasText(autoHolidayTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(autoHolidayTitle).performClick()
        composeRule.waitForIdle()
        assertEquals(false, autoHolidayIcon)
    }

    @Test
    fun palettePreview_topMenuListAndScrolledTopBarIconButtonMenuUpdateSpecAndStyle() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        composeRule.setContent {
            AperireTheme {
                PalettePreviewScreen(
                    settings = AppearanceSettings(),
                    onBack = {},
                )
            }
        }

        val specTitle = context.getString(R.string.appearance_color_spec)
        val paletteTitle = context.getString(R.string.appearance_palette_style)
        val contrastTitle = context.getString(R.string.appearance_contrast_level)
        val controlsMenuCd = context.getString(R.string.appearance_color_system_title)
        val spec2021Label = context.getString(R.string.palette_preview_spec_2021)
        val spec2026Label = context.getString(R.string.palette_preview_spec_2026)
        val cmfLabel = context.getString(R.string.appearance_palette_cmf)
        val tonalSpotLabel = context.getString(R.string.appearance_palette_tonal_spot)
        val semanticSurfacesTitle = context.getString(R.string.palette_preview_surfaces_containers)

        // At top: segmented menu list is shown, top bar icon button menu is hidden
        composeRule.onNodeWithText(specTitle).assertExists()
        composeRule.onNodeWithText(paletteTitle).assertExists()
        composeRule.onNodeWithText(contrastTitle).assertExists()
        composeRule.onNodeWithContentDescription(controlsMenuCd).assertDoesNotExist()

        composeRule.onNodeWithText(specTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(spec2026Label).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(cmfLabel).assertExists()
        composeRule.onNodeWithText(tonalSpotLabel).assertDoesNotExist()

        // Scroll past the top menu list: top bar icon button menu appears
        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText(semanticSurfacesTitle))
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(controlsMenuCd).assertExists().performClick()
        composeRule.waitForIdle()

        // Drill into Color specification inside the top bar popover menu and switch back to Spec 2021
        composeRule.onNodeWithText(specTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(spec2021Label).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasContentDescription(context.getString(DesignSystemR.string.action_back)) and hasText(specTitle)
        ).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(tonalSpotLabel).assertExists()
    }
}
