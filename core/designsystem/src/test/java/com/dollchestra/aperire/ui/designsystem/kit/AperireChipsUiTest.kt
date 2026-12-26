package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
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

    @Test
    fun compactFilterChip_togglesSelectionState() {
        var selected by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                AperireCompactFilterChip(
                    label = "Compact",
                    selected = selected,
                    onClick = { selected = !selected },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Compact")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(selected)
        composeRule.onNodeWithText("Compact").assertIsSelected()
    }
}
