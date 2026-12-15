package com.dollchestra.aperire.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import kotlin.math.abs
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireInputChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class MainScreenContentUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mainDockSearch_expandAndCollapseTransitionsTabsSearchAndFloatingChips() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var isSearchActive by mutableStateOf(false)
        var query by mutableStateOf("")

        composeRule.setContent {
            AperireTheme {
                MainScreenContent(
                    selectedTab = MainNavTab.Bookshelf,
                    isSearchActive = isSearchActive,
                    autoFocusSearchOnOpen = false,
                    searchState = DockSearchInputState(
                        query = query,
                        placeholder = "Search",
                        onOpen = { isSearchActive = true },
                        onClose = { isSearchActive = false },
                        onQueryChange = { query = it },
                    ),
                    searchAccessoryContent = {
                        AperireFilterChip(
                            label = "Status",
                            selected = false,
                            surfaceStyle = AperireChipSurfaceStyle.Floating,
                            onClick = {},
                        )
                        AperireInputChip(
                            label = "History",
                            surfaceStyle = AperireChipSurfaceStyle.Floating,
                            onClick = {},
                        )
                        AperireSuggestionChip(
                            label = "Author",
                            surfaceStyle = AperireChipSurfaceStyle.Floating,
                            onClick = {},
                        )
                    },
                    onTabSelected = {},
                ) {}
            }
        }

        val bookshelfTabLabel = context.getString(R.string.nav_bookshelf)
        val searchLabel = context.getString(R.string.nav_search)
        val closeLabel = context.getString(R.string.search_close)

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchLabel).assertIsDisplayed()
        val collapsedBounds = composeRule.onNodeWithContentDescription(searchLabel).getUnclippedBoundsInRoot()

        composeRule.onNodeWithContentDescription(searchLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(closeLabel).assertIsDisplayed()
        composeRule.onNodeWithText("Status").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsDisplayed()
        composeRule.onNodeWithText("Author").assertIsDisplayed()
        val expandedBounds = composeRule.onNodeWithContentDescription(closeLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "Dock vertical baseline should remain stable between collapsed and expanded states",
            abs((collapsedBounds.bottom - expandedBounds.bottom).value) < 1f,
        )

        composeRule.onNodeWithContentDescription(closeLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchLabel).assertIsDisplayed()
        val restoredBounds = composeRule.onNodeWithContentDescription(searchLabel).getUnclippedBoundsInRoot()
        assertTrue(
            "Collapsed search button should settle back to its exact origin without residual drift",
            abs((collapsedBounds.left - restoredBounds.left).value) < 1f &&
                abs((collapsedBounds.bottom - restoredBounds.bottom).value) < 1f,
        )
        assertTrue(
            "Expanded close hit target should keep full dock height for reliable tap tolerance",
            expandedBounds.bottom - expandedBounds.top >= 56.dp,
        )
    }
}
