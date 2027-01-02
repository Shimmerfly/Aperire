package com.dollchestra.aperire.ui.reader.settings

import android.app.Application
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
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
class ReaderPageThemeSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val customTheme = ReaderThemeItem(
        id = "custom_1",
        name = "Wheat",
        lightBgHex = "#F5EEDB",
        lightTextHex = "#3B2F1E",
        darkBgHex = "#1E1B16",
        darkTextHex = "#D8CEBC",
        isBuiltIn = false,
    )

    @Test
    fun themeNameRow_clearRenameAndConfirm_commitsNewNameAndExitsEditing() {
        val context = ApplicationProvider.getApplicationContext<Context>() as Application
        val renamedValues = mutableListOf<String>()

        composeRule.setContent {
            AperireTheme {
                ThemeNameSettingsRow(
                    theme = customTheme,
                    isDetailsExpanded = false,
                    onToggleDetails = {},
                    onRename = { renamedValues += it },
                    onDelete = {},
                )
            }
        }

        val editDesc = context.getString(R.string.reader_settings_theme_edit_name)
        val labelText = context.getString(R.string.reader_settings_theme_name_label)
        val clearDesc = context.getString(DesignSystemR.string.action_clear)
        val confirmDesc = context.getString(R.string.reader_settings_theme_confirm_name)

        composeRule.onNodeWithContentDescription(editDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(labelText).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(clearDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(confirmDesc).assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextInput("Warm Paper")
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(confirmDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf("Warm Paper"), renamedValues)
        composeRule.onNodeWithContentDescription(confirmDesc).assertDoesNotExist()
    }

    @Test
    fun themeNameRow_deleteWhileEditing_invokesDeleteWithoutSpuriousRename() {
        val context = ApplicationProvider.getApplicationContext<Context>() as Application
        val renamedValues = mutableListOf<String>()
        var deleted = false

        composeRule.setContent {
            AperireTheme {
                ThemeNameSettingsRow(
                    theme = customTheme,
                    isDetailsExpanded = false,
                    onToggleDetails = {},
                    onRename = { renamedValues += it },
                    onDelete = { deleted = true },
                    initialEditing = true,
                )
            }
        }

        val clearDesc = context.getString(DesignSystemR.string.action_clear)
        val deleteDesc = context.getString(R.string.reader_settings_theme_delete_preset)

        composeRule.onNodeWithContentDescription(clearDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNode(hasSetTextAction()).performTextInput("Unsaved Name")
        composeRule.onNodeWithContentDescription(deleteDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(deleted)
        assertTrue(renamedValues.isEmpty())
    }
}
