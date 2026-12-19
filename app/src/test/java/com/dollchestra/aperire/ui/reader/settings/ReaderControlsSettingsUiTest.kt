package com.dollchestra.aperire.ui.reader.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.DampedPullSensitivity
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PagedColumnMode
import com.dollchestra.aperire.domain.reader.PagedColumnTurnStep
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TapZoneLayout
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
class ReaderControlsSettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pagedMode_animationGallerySelectsCurlCoverFadeAndNone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            ReadingSettings(
                pageMode = PageMode.Paged,
                pageTurnAnimation = PageTurnAnimation.Slide,
            )
        )
        val dispatched = mutableListOf<PageTurnAnimation>()

        composeRule.setContent {
            AperireTheme {
                ControlsSettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        if (action is ControlsAction.SelectPageTurnAnimation) {
                            dispatched.add(action.animation)
                            settings = settings.copy(pageTurnAnimation = action.animation)
                        }
                    },
                )
            }
        }

        val curlLabel = context.getString(R.string.reader_settings_anim_curl)
        val coverLabel = context.getString(R.string.reader_settings_anim_cover)
        val fadeLabel = context.getString(R.string.reader_settings_anim_fade)
        val noneLabel = context.getString(R.string.reader_settings_anim_none)

        val curlNode = composeRule.onNode(hasText(curlLabel) and isSelectable())
        val coverNode = composeRule.onNode(hasText(coverLabel) and isSelectable())
        val fadeNode = composeRule.onNode(hasText(fadeLabel) and isSelectable())
        val noneNode = composeRule.onNode(hasText(noneLabel) and isSelectable())

        curlNode.performSemanticsAction(SemanticsActions.OnClick)
        curlNode.assertIsSelected()

        coverNode.performSemanticsAction(SemanticsActions.OnClick)
        coverNode.assertIsSelected()

        fadeNode.performSemanticsAction(SemanticsActions.OnClick)
        fadeNode.assertIsSelected()

        noneNode.performSemanticsAction(SemanticsActions.OnClick)
        noneNode.assertIsSelected()

        assertEquals(
            listOf(
                PageTurnAnimation.Curl,
                PageTurnAnimation.Cover,
                PageTurnAnimation.Fade,
                PageTurnAnimation.None,
            ),
            dispatched,
        )
    }

    @Test
    fun pagedMode_showsInstantTurnChapterModeAndColumnStepWithExpectedEnabledStates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            ReadingSettings(
                pageMode = PageMode.Paged,
                pageTurnAnimation = PageTurnAnimation.Slide,
                tapSidesToTurn = true,
                tapInstantTurn = false,
                chapterTurnMode = ChapterTurnMode.DampedPull,
                pagedColumnMode = PagedColumnMode.Double,
                pagedColumnTurnStep = PagedColumnTurnStep.Spread,
            )
        )
        val actions = mutableListOf<ControlsAction>()

        composeRule.setContent {
            AperireTheme {
                ControlsSettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        actions.add(action)
                        when (action) {
                            is ControlsAction.ToggleTapInstantTurn ->
                                settings = settings.copy(tapInstantTurn = action.enabled)
                            is ControlsAction.SelectChapterTurnMode ->
                                settings = settings.copy(chapterTurnMode = action.mode)
                            is ControlsAction.SelectPagedColumnTurnStep ->
                                settings = settings.copy(pagedColumnTurnStep = action.step)
                            else -> Unit
                        }
                    },
                )
            }
        }

        val instantTurnTitle = context.getString(R.string.reader_settings_tap_instant_turn)
        val chapterTurnTitle = context.getString(R.string.reader_settings_chapter_turn_mode)
        val columnStepTitle = context.getString(R.string.reader_settings_column_turn_step)

        composeRule.onNodeWithText(instantTurnTitle).assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText(chapterTurnTitle).assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText(columnStepTitle).assertIsDisplayed().assertIsEnabled()

        composeRule.onNodeWithText(instantTurnTitle).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(true, settings.tapInstantTurn)

        // Switching to single-column layout disables two-page turn step
        composeRule.runOnIdle {
            settings = settings.copy(pagedColumnMode = PagedColumnMode.Single)
        }
        composeRule.onNodeWithText(columnStepTitle).assertIsNotEnabled()
    }

    @Test
    fun tapZoneGallery_selectsPresetAndShowsCustomGridNavigationEntry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            ReadingSettings(
                pageMode = PageMode.Scroll,
                tapSidesToTurn = true,
                tapZoneLayout = TapZoneLayout.LeftRight,
            )
        )
        val selectedLayouts = mutableListOf<TapZoneLayout>()

        composeRule.setContent {
            AperireTheme {
                ControlsSettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        if (action is ControlsAction.SelectTapZoneLayout) {
                            selectedLayouts.add(action.layout)
                            settings = settings.copy(tapZoneLayout = action.layout)
                        }
                    },
                )
            }
        }

        val leftRightLabel = context.getString(R.string.reader_settings_tap_zone_left_right)
        val upDownLabel = context.getString(R.string.reader_settings_tap_zone_up_down)
        val editGridTitle = context.getString(R.string.reader_settings_tap_zone_edit_grid)

        composeRule.onNode(hasText(leftRightLabel) and isSelectable()).assertIsSelected()
        composeRule.onNodeWithText(editGridTitle).assertDoesNotExist()

        val upDownNode = composeRule.onNode(hasText(upDownLabel) and isSelectable())
        upDownNode.performSemanticsAction(SemanticsActions.OnClick)
        upDownNode.assertIsSelected()
        assertEquals(listOf(TapZoneLayout.UpDown), selectedLayouts)

        composeRule.runOnIdle {
            settings = settings.copy(tapZoneLayout = TapZoneLayout.Custom)
        }
        composeRule.onNodeWithText(editGridTitle).assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun customTapGridEditor_updatesSelectedCellActionAndEnablesReset() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var savedActions: List<ReaderTapAction>? = null

        composeRule.setContent {
            AperireTheme {
                CustomTapGridEditorContent(
                    initialSettings = ReadingSettings(tapZoneLayout = TapZoneLayout.Custom),
                    onSave = { _, _, _, _, actions -> savedActions = actions },
                )
            }
        }

        val resetLabel = context.getString(R.string.reader_settings_tap_zone_reset_grid)
        val saveLabel = context.getString(R.string.reader_settings_tap_zone_save)
        val bookmarkLabel = context.getString(R.string.reader_settings_tap_zone_bookmark)
        val centerLabel = context.getString(R.string.reader_settings_tap_zone_cell_center)

        composeRule.onNodeWithText(centerLabel).assertIsDisplayed()
        composeRule.onNodeWithText(resetLabel).assertIsNotEnabled()

        val bookmarkTile = composeRule.onNode(hasText(bookmarkLabel) and isSelectable())
        bookmarkTile.performSemanticsAction(SemanticsActions.OnClick)
        bookmarkTile.assertIsSelected()
        composeRule.onNodeWithText(resetLabel).assertIsEnabled()

        composeRule.onNodeWithText(saveLabel).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(ReaderTapAction.ToggleBookmark, savedActions?.get(4))
    }

    @Test
    fun customTapGridEditor_multiSelectAppliesActionToAllSelectedCellsAndExitsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var savedActions: List<ReaderTapAction>? = null

        composeRule.setContent {
            AperireTheme {
                CustomTapGridEditorContent(
                    initialSettings = ReadingSettings(tapZoneLayout = TapZoneLayout.Custom),
                    onSave = { _, _, _, _, actions -> savedActions = actions },
                )
            }
        }

        val multiSelectLabel = context.getString(R.string.reader_settings_tap_zone_multi_select)
        val selectAllLabel = context.getString(R.string.reader_settings_tap_zone_select_all)
        val doneLabel = context.getString(R.string.reader_settings_tap_zone_multi_select_done)
        val mixedLabel = context.getString(R.string.reader_settings_tap_zone_mixed_actions)
        val nineSelectedLabel = context.resources.getQuantityString(
            R.plurals.reader_settings_tap_zone_selected_count,
            9,
            9,
        )
        val nextLabel = context.getString(R.string.reader_settings_tap_zone_next)
        val saveLabel = context.getString(R.string.reader_settings_tap_zone_save)

        composeRule.onNodeWithText(multiSelectLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(selectAllLabel).performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithText(nineSelectedLabel).assertIsDisplayed()
        composeRule.onNodeWithText(mixedLabel).assertIsDisplayed()

        val nextTile = composeRule.onNode(hasText(nextLabel) and isSelectable())
        nextTile.performSemanticsAction(SemanticsActions.OnClick)
        nextTile.assertIsSelected()

        composeRule.onNodeWithText(doneLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(multiSelectLabel).assertIsDisplayed()

        composeRule.onNodeWithText(saveLabel).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(List(9) { ReaderTapAction.NextPage }, savedActions)
    }

    @Test
    fun gesturesAndHardwareSections_displayDropdownSensitivityAndExpandVolumeKeys() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var settings by mutableStateOf(
            ReadingSettings(
                pageMode = PageMode.Scroll,
                tapSidesToTurn = false,
                dampedPullSensitivity = DampedPullSensitivity.Medium,
                volumeKeyTurn = false,
            )
        )
        val actions = mutableListOf<ControlsAction>()

        composeRule.setContent {
            AperireTheme {
                ControlsSettingsContent(
                    settingsProvider = { settings },
                    onAction = { action ->
                        actions.add(action)
                        when (action) {
                            is ControlsAction.SelectDampedPullSensitivity ->
                                settings = settings.copy(dampedPullSensitivity = action.sensitivity)
                            is ControlsAction.ToggleVolumeKeyTurn ->
                                settings = settings.copy(volumeKeyTurn = action.enabled)
                            is ControlsAction.ToggleShowSystemStatusBar ->
                                settings = settings.copy(showSystemStatusBar = action.enabled)
                            else -> Unit
                        }
                    },
                )
            }
        }

        val list = composeRule.onNode(hasScrollToNodeAction())
        val pullSensitivityTitle = context.getString(R.string.reader_settings_damped_pull_sensitivity)
        val highLabel = context.getString(R.string.reader_settings_damped_pull_high)
        val pullToSwitchBookTitle = context.getString(R.string.reader_settings_pull_to_switch_book)
        val volumeTurnTitle = context.getString(R.string.reader_settings_volume_turn)
        val reverseVolumeTitle = context.getString(R.string.reader_settings_reverse_volume_keys)
        val displaySectionTitle = context.getString(R.string.reader_settings_section_display)
        val keepScreenOnTitle = context.getString(R.string.reader_settings_keep_screen_on)
        val showSystemStatusBarTitle = context.getString(R.string.reader_settings_show_system_status_bar)

        list.performScrollToNode(hasText(pullSensitivityTitle))
        composeRule.onNodeWithText(pullSensitivityTitle).assertIsDisplayed()
        composeRule.onNodeWithText(pullSensitivityTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(highLabel).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(DampedPullSensitivity.High, settings.dampedPullSensitivity)

        list.performScrollToNode(hasText(pullToSwitchBookTitle))
        composeRule.onNodeWithText(pullToSwitchBookTitle).assertIsDisplayed()

        list.performScrollToNode(hasText(volumeTurnTitle))
        composeRule.onNodeWithText(volumeTurnTitle).assertIsDisplayed()
        composeRule.onNodeWithText(reverseVolumeTitle).assertDoesNotExist()
        composeRule.onNodeWithText(volumeTurnTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(reverseVolumeTitle).assertIsDisplayed()

        list.performScrollToNode(hasText(displaySectionTitle))
        composeRule.onNodeWithText(displaySectionTitle).assertIsDisplayed()

        list.performScrollToNode(hasText(keepScreenOnTitle))
        composeRule.onNodeWithText(keepScreenOnTitle).assertIsDisplayed()

        list.performScrollToNode(hasText(showSystemStatusBarTitle))
        composeRule.onNodeWithText(showSystemStatusBarTitle).assertIsDisplayed()
        composeRule.onNodeWithText(showSystemStatusBarTitle).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(settings.showSystemStatusBar)
        assertTrue(actions.contains(ControlsAction.ToggleShowSystemStatusBar(true)))
    }
}
