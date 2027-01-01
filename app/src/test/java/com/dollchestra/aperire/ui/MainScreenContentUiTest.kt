package com.dollchestra.aperire.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import kotlin.math.abs
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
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
    fun topSearch_opensAboveContentAndRestoresLabeledNavigation() {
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
                ) {
                    AperireScaffold(title = "Test", bottomInset = AperireBottomInset.MainFloatingBar) {}
                }
            }
        }

        val bookshelfTabLabel = context.getString(R.string.nav_bookshelf)
        val searchLabel = context.getString(R.string.nav_search)
        val closeLabel = context.getString(R.string.search_close)

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchLabel).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.nav_settings)).assertIsDisplayed()
        val collapsedBounds = composeRule.onNodeWithContentDescription(searchLabel).getUnclippedBoundsInRoot()

        composeRule.onNodeWithContentDescription(searchLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(closeLabel).assertIsDisplayed()
        composeRule.onNodeWithText("Status").assertIsDisplayed()
        composeRule.onNodeWithText("History").assertIsDisplayed()
        composeRule.onNodeWithText("Author").assertIsDisplayed()
        val expandedBounds = composeRule.onNodeWithContentDescription(closeLabel).getUnclippedBoundsInRoot()
        assertTrue(collapsedBounds.bottom < 160.dp)
        assertTrue(expandedBounds.bottom < 160.dp)
        composeRule.onNodeWithText(bookshelfTabLabel).assertDoesNotExist()

        assertTrue(
            "Close button should have a full touch target",
            composeRule.onNodeWithContentDescription(closeLabel).fetchSemanticsNode().touchBoundsInRoot.height >=
                with(composeRule.density) { 48.dp.toPx() },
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
    }

    @Test
    fun mainDock_hidesOnScrollDownAndWakesOnScrollUpOrTabChange() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var selectedTab by mutableStateOf(MainNavTab.Bookshelf)

        composeRule.setContent {
            AperireTheme {
                MainScreenContent(
                    selectedTab = selectedTab,
                    isSearchActive = false,
                    autoFocusSearchOnOpen = false,
                    searchState = DockSearchInputState(
                        query = "",
                        placeholder = "Search",
                        onOpen = {},
                        onClose = {},
                        onQueryChange = {},
                    ),
                    onTabSelected = { selectedTab = it },
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("main_scroll_list"),
                    ) {
                        items(40) { index ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp),
                            ) {
                                Text("Item $index")
                            }
                        }
                    }
                }
            }
        }

        val bookshelfTabLabel = context.getString(R.string.nav_bookshelf)
        val historyTabLabel = context.getString(R.string.nav_history)
        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()

        composeRule.onNodeWithTag("main_scroll_list").performTouchInput {
            swipeUp(startY = bottom * 0.7f, endY = bottom * 0.2f)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(bookshelfTabLabel).assertIsNotDisplayed()

        composeRule.onNodeWithTag("main_scroll_list").performTouchInput {
            swipeDown(startY = bottom * 0.3f, endY = bottom * 0.65f)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()

        composeRule.onNodeWithTag("main_scroll_list").performTouchInput {
            swipeUp(startY = bottom * 0.7f, endY = bottom * 0.2f)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(bookshelfTabLabel).assertIsNotDisplayed()

        selectedTab = MainNavTab.History
        composeRule.waitForIdle()
        composeRule.onNodeWithText(historyTabLabel).assertIsDisplayed()
    }
}
