package com.dollchestra.aperire.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookshelfSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bookshelfSettings_switchingViewModeTogglesGridAndListOptions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(BookshelfSettings())

        composeRule.setContent {
            AperireTheme {
                BookshelfSettingsContent(
                    settings = settings,
                    onAction = { action ->
                        settings = when (action) {
                            is BookshelfSettingsAction.SelectViewMode -> settings.copy(viewMode = action.mode)
                            is BookshelfSettingsAction.SelectRoamCanvasMode ->
                                settings.copy(roamCanvasMode = action.mode)
                            is BookshelfSettingsAction.SelectListDensity -> settings.copy(listDensity = action.density)
                            is BookshelfSettingsAction.SelectListStyle -> settings.copy(listStyle = action.style)
                            else -> settings
                        }
                    },
                )
            }
        }

        val gridColumnsTitle = context.getString(R.string.bookshelf_settings_grid_columns)
        val listStyleTitle = context.getString(R.string.bookshelf_settings_list_style)
        val listStyleFlatLabel = context.getString(BookshelfListStyle.Flat.labelRes)
        val listDensityTitle = context.getString(R.string.bookshelf_settings_list_density)
        val listModeLabel = context.getString(BookshelfViewMode.List.labelRes)
        val gridModeLabel = context.getString(BookshelfViewMode.Grid.labelRes)
        val roamModeLabel = context.getString(BookshelfViewMode.Roam.labelRes)
        val roamCanvasTitle = context.getString(R.string.bookshelf_roam_canvas)
        val roamFiniteLabel = context.getString(BookshelfRoamCanvasMode.Finite.labelRes)

        composeRule.onNodeWithText(gridColumnsTitle).assertExists()
        composeRule.onNodeWithText(listStyleTitle).assertDoesNotExist()
        composeRule.onNodeWithText(listDensityTitle).assertDoesNotExist()
        composeRule.onNodeWithText(roamCanvasTitle).assertDoesNotExist()

        composeRule.onNodeWithText(listModeLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfViewMode.List, settings.viewMode)
        composeRule.onNodeWithText(listStyleTitle).assertExists()
        composeRule.onNodeWithText(listDensityTitle).assertExists()
        composeRule.onNodeWithText(gridColumnsTitle).assertDoesNotExist()

        composeRule.onNodeWithText(listStyleTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(listStyleFlatLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfListStyle.Flat, settings.listStyle)

        composeRule.onNodeWithText(roamModeLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfViewMode.Roam, settings.viewMode)
        composeRule.onNodeWithText(roamCanvasTitle).assertExists()
        composeRule.onNodeWithText(roamCanvasTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(roamFiniteLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfRoamCanvasMode.Finite, settings.roamCanvasMode)

        composeRule.onNodeWithText(gridModeLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfViewMode.Grid, settings.viewMode)
        composeRule.onNodeWithText(gridColumnsTitle).assertExists()
        composeRule.onNodeWithText(listStyleTitle).assertDoesNotExist()
        composeRule.onNodeWithText(roamCanvasTitle).assertDoesNotExist()
    }

    @Test
    fun bookshelfSettings_resetAndClearCategoryViewsDialogsDispatchActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(BookshelfSettings())
        val categories = listOf(Category(id = 9L, name = "轻小说"))

        composeRule.setContent {
            AperireTheme {
                BookshelfSettingsContent(
                    settings = settings,
                    customCategories = categories,
                    onAction = { action ->
                        settings = when (action) {
                            is BookshelfSettingsAction.ToggleShowCategoryBar ->
                                settings.copy(showCategoryBar = action.enabled)
                            is BookshelfSettingsAction.SelectStartupCategory ->
                                settings.copy(startupCategoryKey = action.categoryKey)
                            BookshelfSettingsAction.ClearCategoryViewConfigs ->
                                settings.copy(categoryViewConfigs = emptyMap())
                            BookshelfSettingsAction.ResetToDefaults ->
                                settings.withDefaultPreferences()
                            else -> settings
                        }
                    },
                )
            }
        }

        val resetCd = context.getString(R.string.bookshelf_settings_reset)
        val resetConfirm = context.getString(R.string.bookshelf_settings_reset_confirm)
        val showCategoryBarTitle = context.getString(R.string.bookshelf_settings_show_category_bar)
        val clearViewsTitle = context.getString(R.string.bookshelf_settings_clear_category_views)
        val clearViewsConfirm = context.getString(R.string.bookshelf_settings_clear_category_views_confirm)

        composeRule.onNodeWithContentDescription(resetCd).assertIsNotEnabled()
        composeRule.onNodeWithText(clearViewsTitle).assertDoesNotExist()

        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasText(showCategoryBarTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(showCategoryBarTitle).performClick()
        composeRule.waitForIdle()

        assertFalse(settings.showCategoryBar)
        composeRule.onNodeWithContentDescription(resetCd).assertIsEnabled()

        composeRule.runOnIdle {
            settings = settings.copy(
                listDensity = BookshelfListDensity.Compact,
                listStyle = BookshelfListStyle.Flat,
                startupCategoryKey = BookshelfCategory.Custom(9L, "轻小说").key,
                categoryViewConfigs = mapOf(
                    BookshelfCategory.All.key to BookshelfCategoryViewConfig(viewMode = BookshelfViewMode.List)
                ),
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(resetCd).assertIsEnabled()

        listNode.performScrollToNode(hasText(clearViewsTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(clearViewsTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(clearViewsConfirm).performClick()
        composeRule.waitForIdle()

        assertTrue(settings.categoryViewConfigs.isEmpty())
        composeRule.onNodeWithText(clearViewsTitle).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(resetCd).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(resetConfirm).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfSettings.DEFAULT.listDensity, settings.listDensity)
        assertEquals(BookshelfSettings.DEFAULT.listStyle, settings.listStyle)
        assertTrue(settings.showCategoryBar)
        assertEquals(null, settings.startupCategoryKey)
        composeRule.onNodeWithContentDescription(resetCd).assertIsNotEnabled()
    }
}
