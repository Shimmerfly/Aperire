package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ViewOptionsBottomSheetUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun viewOptionsBottomSheet_coverHueIsRoamOnlyAndHidesSubGroupOptions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            BookshelfSettings(
                viewMode = BookshelfViewMode.Grid,
                groupBy = BookshelfGroupBy.Author,
                subGroupBy = BookshelfGroupBy.Series,
            )
        )

        composeRule.setContent {
            AperireTheme {
                ViewOptionsBottomSheet(
                    viewMode = settings.viewMode,
                    groupBy = settings.effectiveGroupBy,
                    subGroupBy = settings.effectiveSubGroupBy,
                    subGroupStyle = settings.subGroupStyle,
                    sortBy = settings.effectiveSortBy,
                    sortOrder = settings.effectiveSortOrder,
                    rememberCategoryView = settings.rememberCategoryView,
                    currentCategoryLabel = "All",
                    onViewModeChange = { settings = settings.copy(viewMode = it) },
                    onGroupByChange = { settings = settings.withGroupByForActiveView(it) },
                    onSubGroupByChange = { settings = settings.withSubGroupByForActiveView(it) },
                    onSubGroupStyleChange = { settings = settings.copy(subGroupStyle = it) },
                    onSortByChange = { settings = settings.withSortByForActiveView(it) },
                    onSortOrderChange = { settings = settings.withSortOrderForActiveView(it) },
                    onRememberCategoryViewChange = { settings = settings.copy(rememberCategoryView = it) },
                    onDismissRequest = {},
                )
            }
        }

        val groupByTitle = context.getString(R.string.bookshelf_group_by_title)
        val subGroupByTitle = context.getString(R.string.bookshelf_subgroup_by_title)
        val roamLabel = context.getString(BookshelfViewMode.Roam.labelRes)
        val gridLabel = context.getString(BookshelfViewMode.Grid.labelRes)
        val coverHueLabel = context.getString(BookshelfGroupBy.CoverHue.labelRes)

        composeRule.onNodeWithText(subGroupByTitle).assertExists()

        // Grid dropdown excludes CoverHue.
        composeRule.onNodeWithText(groupByTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(coverHueLabel).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(BookshelfGroupBy.None.labelRes)).performClick()
        composeRule.waitForIdle()

        // Switching to Roam reveals CoverHue in Group by and hides Subgroup by when selected.
        composeRule.onNodeWithText(roamLabel).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(groupByTitle).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(coverHueLabel).assertExists()
        composeRule.onNodeWithText(coverHueLabel).performClick()
        composeRule.waitForIdle()

        assertEquals(BookshelfGroupBy.CoverHue, settings.effectiveGroupBy)
        composeRule.onNodeWithText(subGroupByTitle).assertDoesNotExist()

        // Switching back to Grid preserves Roam's CoverHue independently of Grid's groupBy.
        composeRule.onNodeWithText(gridLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(BookshelfGroupBy.None, settings.effectiveGroupBy)
        assertEquals(BookshelfGroupBy.CoverHue, settings.roamGroupBy)
    }
}
