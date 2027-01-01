package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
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
class AperireTextFieldsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun syncedTextFieldStateIgnoresStaleEchoAfterRapidEdits() {
        var externalValue by mutableStateOf("")
        val emittedValues = mutableListOf<String>()
        lateinit var state: TextFieldState

        composeRule.setContent {
            AperireTheme {
                state = rememberSyncedTextFieldState(
                    value = externalValue,
                    onValueChange = { emittedValues += it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            state.setTextAndPlaceCursorAtEnd("a")
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            state.setTextAndPlaceCursorAtEnd("ab")
        }
        composeRule.waitForIdle()

        assertEquals(listOf("a", "ab"), emittedValues)

        // Simulate delayed ViewModel echo for "a" arriving after user already typed "ab".
        composeRule.runOnIdle {
            externalValue = "a"
        }
        composeRule.waitForIdle()
        assertEquals("ab", state.text.toString())

        // Genuine external replacement (not a pending echo) still updates the field.
        composeRule.runOnIdle {
            externalValue = "reset"
        }
        composeRule.waitForIdle()
        assertEquals("reset", state.text.toString())
    }

    @Test
    fun searchFieldClearsAndSubmitsQuery() {
        var query by mutableStateOf("")
        var submitted = false
        var cleared = false

        composeRule.setContent {
            AperireTheme {
                AperireSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Search books",
                    clearContentDescription = "Clear search",
                    onSubmit = { submitted = true },
                    onClear = { cleared = true },
                )
            }
        }

        composeRule.onNodeWithText("Search books").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Clear search").assertDoesNotExist()

        composeRule.onNodeWithText("Search books").performTextInput("dune")
        composeRule.waitForIdle()
        assertEquals("dune", query)
        composeRule.onNodeWithContentDescription("Clear search").assertIsDisplayed()

        composeRule.onNodeWithText("dune").performImeAction()
        assertTrue(submitted)

        composeRule.onNodeWithContentDescription("Clear search").performClick()
        composeRule.waitForIdle()
        assertTrue(cleared)
        assertEquals("", query)
    }

    @Test
    fun secureTextFieldTogglesVisibilityAndClearsWhenEnabled() {
        var secret by mutableStateOf("")

        composeRule.setContent {
            AperireTheme {
                AperireSecureTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    showClearButton = true,
                )
            }
        }

        // Empty field with showClearButton hides trailing actions until input exists.
        composeRule.onNodeWithContentDescription("Show").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Clear").assertDoesNotExist()

        composeRule.runOnIdle {
            secret = "s3cr3t"
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Show").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Hide").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Clear").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("", secret)
        composeRule.onNodeWithContentDescription("Hide").assertDoesNotExist()
    }
}
