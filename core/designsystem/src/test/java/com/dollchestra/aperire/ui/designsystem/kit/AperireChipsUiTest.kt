package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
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
class AperireChipsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun aperireChipShapes_matchMaterialExpressiveDefaultsUnderAperireTheme() {
        lateinit var officialFilterShapes: ChipShapes
        lateinit var officialInputShapes: ChipShapes
        lateinit var aperireFilterShapes: ChipShapes
        lateinit var aperireInputShapes: ChipShapes

        composeRule.setContent {
            MaterialExpressiveTheme {
                officialFilterShapes = FilterChipDefaults.shapes()
                officialInputShapes = InputChipDefaults.shapes()
            }
            AperireTheme {
                aperireFilterShapes = aperireFilterChipShapes()
                aperireInputShapes = aperireInputChipShapes()
            }
        }
        composeRule.waitForIdle()

        assertEquals(RoundedCornerShape(12.dp), aperireFilterShapes.shape)
        assertEquals(RoundedCornerShape(8.dp), aperireFilterShapes.pressedShape)
        assertEquals(CircleShape, aperireFilterShapes.selectedShape)
        assertEquals(officialFilterShapes, aperireFilterShapes)

        assertEquals(RoundedCornerShape(12.dp), aperireInputShapes.shape)
        assertEquals(RoundedCornerShape(8.dp), aperireInputShapes.pressedShape)
        assertEquals(CircleShape, aperireInputShapes.selectedShape)
        assertEquals(officialInputShapes, aperireInputShapes)
    }

    @Test
    fun aperireChips_renderAndToggleSelectionUnderAperireTheme() {
        var filterSelected by mutableStateOf(false)
        var inputSelected by mutableStateOf(false)
        var compactSelected by mutableStateOf(false)
        var suggestionClicked = false

        composeRule.setContent {
            AperireTheme {
                Column {
                    AperireFilterChip(
                        label = "Filter",
                        selected = filterSelected,
                        onClick = { filterSelected = !filterSelected },
                    )
                    AperireInputChip(
                        label = "Input",
                        selected = inputSelected,
                        onClick = { inputSelected = !inputSelected },
                    )
                    AperireSuggestionChip(
                        label = "Suggest",
                        onClick = { suggestionClicked = true },
                    )
                    AperireCompactFilterChip(
                        label = "Compact",
                        selected = compactSelected,
                        onClick = { compactSelected = !compactSelected },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filter")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Input")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Suggest")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("Compact")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filter").assertIsSelected()
        composeRule.onNodeWithText("Input").assertIsSelected()
        assertTrue(suggestionClicked)
        assertTrue(compactSelected)
    }

    @Test
    fun aperireMenuFilterChipOpensMenuAndSelectsOption() {
        var selected by mutableStateOf<String?>(null)

        composeRule.setContent {
            AperireTheme {
                AperireMenuFilterChip(
                    placeholderLabel = "Filter",
                    selectedValue = selected,
                    options = listOf("Spec 2021", "Spec 2025"),
                    optionLabel = { it },
                    onSelect = { selected = it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Filter")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Spec 2025")
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("Spec 2025", selected)
        composeRule.onNodeWithText("Spec 2025").assertIsDisplayed()
    }
}
