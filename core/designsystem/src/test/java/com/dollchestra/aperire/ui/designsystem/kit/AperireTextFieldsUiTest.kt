package com.dollchestra.aperire.ui.designsystem.kit

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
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
    fun textField_showsTopLabelSupportingTextAndClearAction() {
        val context = ApplicationProvider.getApplicationContext<Context>() as Application
        var text by mutableStateOf("Initial")

        composeRule.setContent {
            AperireTheme {
                AperireTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = "Theme name",
                    placeholder = "Enter name",
                    supportingText = "Must be unique",
                    isError = true,
                )
            }
        }

        val clearDesc = context.getString(DesignSystemR.string.action_clear)
        composeRule.onNodeWithText("Theme name").assertIsDisplayed()
        composeRule.onNodeWithText("Must be unique").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(clearDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("", text)
        composeRule.onNodeWithContentDescription(clearDesc).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextInput("Warm Paper")
        composeRule.waitForIdle()

        assertEquals("Warm Paper", text)
    }

    @Test
    fun secureTextField_togglesSecretVisibilityAndClearsValue() {
        val context = ApplicationProvider.getApplicationContext<Context>() as Application
        var secret by mutableStateOf("s3cr3t")

        composeRule.setContent {
            AperireTheme {
                AperireSecureTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = "Password",
                    showClearButton = true,
                )
            }
        }

        val showDesc = context.getString(DesignSystemR.string.text_field_show_secret)
        val hideDesc = context.getString(DesignSystemR.string.text_field_hide_secret)
        val clearDesc = context.getString(DesignSystemR.string.action_clear)

        composeRule.onNodeWithText("Password").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(showDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(hideDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(clearDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("", secret)
    }
}
