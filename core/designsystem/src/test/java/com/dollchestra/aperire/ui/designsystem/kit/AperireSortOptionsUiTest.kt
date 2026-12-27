package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
class AperireSortOptionsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sortOptionsSectionCyclesTriStateAndTogglesReshuffleAction() {
        var selectedOrder by mutableStateOf(AperireSortOrderOption.Ascending)
        var selectedSortBy by mutableStateOf("Title")
        var reshuffleCount by mutableIntStateOf(0)
        val reshuffleButtonMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
            .and(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))

        composeRule.setContent {
            AperireTheme {
                AperireSortOptionsSection(
                    selectedOrder = selectedOrder,
                    onSelectOrder = { selectedOrder = it },
                    onReshuffle = { reshuffleCount++ },
                    selectedSortBy = selectedSortBy,
                    sortByOptions = listOf("Title", "Author"),
                    onSortByChange = { selectedSortBy = it },
                )
            }
        }

        composeRule.waitForIdle()
        val ascHeight = composeRule.onNodeWithText("Sort order").getUnclippedBoundsInRoot().height
        composeRule.onNodeWithText("Title").assertIsEnabled()
        composeRule.onNode(reshuffleButtonMatcher).assertDoesNotExist()

        composeRule.onNodeWithText("Sort order").performClick()
        composeRule.waitForIdle()
        val descHeight = composeRule.onNodeWithText("Sort order").getUnclippedBoundsInRoot().height
        assertEquals(AperireSortOrderOption.Descending, selectedOrder)
        assertEquals(0, reshuffleCount)
        composeRule.onNode(reshuffleButtonMatcher).assertDoesNotExist()

        composeRule.onNodeWithText("Sort order").performClick()
        composeRule.waitForIdle()
        val randomHeight = composeRule.onNodeWithText("Sort order").getUnclippedBoundsInRoot().height
        assertTrue("Expected sort item height >= 72.dp, got $ascHeight", ascHeight >= 72.dp)
        assertEquals(ascHeight, descHeight)
        assertEquals(ascHeight, randomHeight)
        assertEquals(AperireSortOrderOption.Random, selectedOrder)
        assertEquals(0, reshuffleCount)
        composeRule.onNodeWithText("Title").assertIsNotEnabled()
        composeRule.onNode(reshuffleButtonMatcher).assertIsDisplayed()

        composeRule.onNode(reshuffleButtonMatcher).performClick()
        composeRule.waitForIdle()
        assertEquals(AperireSortOrderOption.Random, selectedOrder)
        assertEquals(1, reshuffleCount)

        composeRule.onNodeWithText("Sort order").performClick()
        composeRule.waitForIdle()
        assertEquals(AperireSortOrderOption.Ascending, selectedOrder)
        composeRule.onNodeWithText("Title").assertIsEnabled()
        composeRule.onNode(reshuffleButtonMatcher).assertDoesNotExist()
    }
}
