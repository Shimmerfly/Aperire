package com.dollchestra.aperire.ui.reader.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.PunctuationTrimMode
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TextAlignMode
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
class ReaderTypographySettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun typographySettings_sliderAndNewOptionsDispatchExpectedActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(ReadingSettings())
        val dispatched = mutableListOf<TypographyAction>()

        composeRule.setContent {
            AperireTheme {
                TypographySettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        dispatched.add(action)
                        settings = when (action) {
                            is TypographyAction.SetFontSizeSp -> settings.copy(fontSizeSp = action.sizeSp)
                            is TypographyAction.SetTextAlign -> settings.copy(textAlign = action.align)
                            is TypographyAction.SetPunctuationTrim -> settings.copy(punctuationTrim = action.mode)
                            is TypographyAction.ToggleAutoSpaceCjkLatin -> settings.copy(autoSpaceCjkLatin = action.enabled)
                            is TypographyAction.SetChineseConversion -> settings.copy(chineseConversion = action.mode)
                            is TypographyAction.ToggleStripLeadingParagraphSpaces -> settings.copy(stripLeadingParagraphSpaces = action.enabled)
                            else -> settings
                        }
                    },
                    onNavigateToCustomCss = {},
                    onNavigateToFontSettings = {}
                )
            }
        }

        // 1. 调节字号滑块（语义 SetProgress），验证数值派发
        composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        ).onFirst().performSemanticsAction(SemanticsActions.SetProgress) { it(24f) }
        composeRule.waitForIdle()
        assertEquals(24f, settings.fontSizeSp, 0.01f)
        assertTrue(dispatched.any { it is TypographyAction.SetFontSizeSp })

        val listNode = composeRule.onNode(hasScrollToNodeAction())

        // 2. 对齐方式选择「左对齐」
        val alignTitle = context.getString(R.string.reader_settings_text_align)
        val alignLeft = context.getString(R.string.reader_settings_align_left)
        listNode.performScrollToNode(hasText(alignTitle))
        composeRule.onNodeWithText(alignTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(alignLeft).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(TextAlignMode.Left, settings.textAlign)

        // 3. 标点挤压选择「仅行首挤压」
        val trimTitle = context.getString(R.string.reader_settings_punctuation_trim)
        val trimStart = context.getString(R.string.reader_settings_punctuation_trim_start)
        listNode.performScrollToNode(hasText(trimTitle))
        composeRule.onNodeWithText(trimTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(trimStart).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(PunctuationTrimMode.StartOnly, settings.punctuationTrim)

        // 4. 切换「中西文自动留白」
        val autoSpaceTitle = context.getString(R.string.reader_settings_cjk_latin_spacing)
        listNode.performScrollToNode(hasText(autoSpaceTitle))
        composeRule.onNodeWithText(autoSpaceTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(settings.autoSpaceCjkLatin)

        // 5. 简繁转换选择「转为简体」
        val stripLeadingTitle = context.getString(R.string.reader_settings_strip_leading_spaces)
        val chineseTitle = context.getString(R.string.reader_settings_chinese_conversion)
        val simplifiedLabel = context.getString(R.string.reader_settings_chinese_conversion_simplified)
        listNode.performScrollToNode(hasText(stripLeadingTitle))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(chineseTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText(simplifiedLabel).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(ChineseConversionMode.ToSimplified, settings.chineseConversion)

        // 6. 切换「清理段首空白」
        composeRule.onNodeWithText(stripLeadingTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(settings.stripLeadingParagraphSpaces)
    }
}
