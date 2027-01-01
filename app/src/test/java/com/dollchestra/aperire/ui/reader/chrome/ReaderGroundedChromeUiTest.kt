package com.dollchestra.aperire.ui.reader.chrome

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.book.TocNavigationState
import com.dollchestra.aperire.ui.components.book.TocPane
import com.dollchestra.aperire.ui.components.book.TocUtilityBar
import com.dollchestra.aperire.ui.components.book.flattenAllNodes
import com.dollchestra.aperire.ui.components.book.rememberTocNavigationState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class ReaderGroundedChromeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun readerTopBar_triggersSearchBookmarkAndOverflowActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var searchClicks = 0
        var bookmarkClicks = 0
        var detailClicks = 0

        composeRule.setContent {
            AperireTheme {
                ReaderTopBar(
                    visible = true,
                    title = "Echoes of Mountains",
                    subtitle = "Author · Ch. 5/16 · 35.2%",
                    onBack = {},
                    topBarActions = ReaderTopBarActions(
                        onSearch = { searchClicks++ },
                        isBookmarked = false,
                        onToggleBookmark = { bookmarkClicks++ },
                        onOpenDetail = { detailClicks++ },
                        onOpenGallery = {},
                        onOpenNote = {},
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Echoes of Mountains").assertIsDisplayed()
        composeRule.onNodeWithText("Author · Ch. 5/16 · 35.2%").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_action_search)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_action_bookmark)).performClick()
        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_top_more_options)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.book_detail_title)).performClick()

        assertEquals(1, searchClicks)
        assertEquals(1, bookmarkClicks)
        assertEquals(1, detailClicks)
    }

    @Test
    fun readerDock_switchesBetweenProgressAppearanceAndToolsGrid() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var activePanel by mutableStateOf<ReaderDockPanel>(ReaderDockPanel.Progress)
        var jumpBackClicked = 0
        var toolClicked = 0
        var selectedTheme by mutableStateOf("wheat")
        var fontSizeSp by mutableFloatStateOf(18f)

        composeRule.setContent {
            AperireTheme {
                ReaderDock(
                    visible = true,
                    currentChapterTitle = "Chapter 5",
                    onProgressChange = {},
                    progressData = ReaderDeckProgressData(
                        currentChapterTitle = "Chapter 5",
                        currentProgressPercent = 0.352f,
                        canPrevChapter = true,
                        canNextChapter = true,
                        canJumpBack = true,
                        onJumpBack = { jumpBackClicked++ },
                    ),
                    activePanel = activePanel,
                    onSelectPanel = { activePanel = it },
                    toolsItems = List(9) { idx ->
                        ReaderToolGridItem(
                            id = "tool_$idx",
                            label = "Tool ${idx + 1}",
                            sublabel = "State ${idx + 1}",
                            icon = AperireIcons.Style,
                            onClick = { toolClicked++ },
                        )
                    },
                    actionConfigContent = { action ->
                        if (action == ReaderDockAction.Brightness) {
                            ReaderAppearancePanel(
                                state = ReaderAppearancePanelState(
                                    followSystemBrightness = true,
                                    brightness = 0.8f,
                                    eyeCareWarmth = 0f,
                                    selectedThemeId = selectedTheme,
                                    themeMode = DarkModePreference.Light,
                                    fontSizeSp = fontSizeSp,
                                    fontPreset = "serif",
                                    settings = ReadingSettings.DEFAULT,
                                ),
                                actions = ReaderAppearancePanelActions(
                                    onPreviewBrightness = { _, _ -> },
                                    onCommitBrightness = { _, _ -> },
                                    onPreviewEyeCareWarmth = {},
                                    onCommitEyeCareWarmth = {},
                                    onSelectTheme = { selectedTheme = it },
                                    onCycleThemeMode = {},
                                    onUpdateFontSizeSp = { fontSizeSp = it },
                                    onCycleQuickFontPreset = {},
                                    onOpenTypographySettings = {},
                                ),
                            )
                        }
                    },
                )
            }
        }

        // Progress view shows contextual Return chip
        composeRule.onNodeWithText(context.getString(R.string.reader_jump_back_short)).performClick()
        assertEquals(1, jumpBackClicked)

        // Switch to Appearance inline panel and step font size
        composeRule.onNodeWithText(context.getString(R.string.reader_nav_appearance)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("A+").performClick()
        assertEquals(19f, fontSizeSp, 0.01f)

        // Switch to 3x3 Tools Grid
        composeRule.onNodeWithText(context.getString(R.string.reader_nav_tools)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tool 9").assertIsDisplayed().performClick()
        assertEquals(1, toolClicked)
    }

    @Test
    fun tocUtilityBar_collapsesExpandsAndReversesMultiVolumeToc() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tree = listOf(
            TocNode(
                id = "vol_1",
                title = "Volume 1",
                targetChapterIndex = null,
                children = listOf(
                    TocNode(id = "ch_1", title = "Chapter 1", targetChapterIndex = 0),
                    TocNode(id = "ch_2", title = "Chapter 2", targetChapterIndex = 1),
                ),
            ),
            TocNode(
                id = "vol_2",
                title = "Volume 2",
                targetChapterIndex = null,
                children = listOf(
                    TocNode(id = "ch_3", title = "Chapter 3", targetChapterIndex = 2),
                    TocNode(id = "ch_4", title = "Chapter 4", targetChapterIndex = 3),
                ),
            ),
        )
        val flat = flattenAllNodes(tree)
        lateinit var navState: TocNavigationState

        composeRule.setContent {
            AperireTheme {
                navState = rememberTocNavigationState(
                    flatItems = flat,
                    topNodes = tree,
                    currentChapterIndex = 2,
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    TocUtilityBar(navigationState = navState)
                    TocPane(
                        flatItems = flat,
                        currentChapterIndex = 2,
                        onSelectChapter = { _, _ -> },
                        navigationState = navState,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        showLocateFab = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Chapter 1").assertIsDisplayed()

        // Collapse all hides chapter rows while preserving volume headers
        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_toc_collapse_all))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(navState.areAllVolumesCollapsed)
        composeRule.onNodeWithText("Chapter 1").assertDoesNotExist()
        composeRule.onNodeWithText("Volume 1").assertIsDisplayed()

        // Jumping to Volume 2 via navigation state auto-expands Volume 2
        composeRule.runOnIdle { navState.scrollToTopNode(tree[1]) }
        composeRule.waitForIdle()
        assertFalse("vol_2" in navState.collapsedVolumeIds)
        composeRule.onNodeWithText("Chapter 3").assertIsDisplayed()

        // Reverse order keeps volume headers before their chapters
        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_toc_reverse_order))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(navState.isReversed)
        assertEquals("vol_2", navState.visibleFlatItems.first().node.id)
        assertEquals("ch_4", navState.visibleFlatItems[1].node.id)
    }

    @Test
    fun readerProgressPanel_preservesHeightWhenJumpBackToggles() {
        var canJumpBack by mutableStateOf(false)
        var measuredHeight = 0

        composeRule.setContent {
            AperireTheme {
                ReaderProgressPanel(
                    isVisible = true,
                    currentChapterTitle = "Chapter 5",
                    currentProgressPercent = 0.42f,
                    chapters = emptyList(),
                    chapterBreakpoints = FloatArray(0),
                    visibleDividers = emptyList(),
                    canPrevChapter = true,
                    canNextChapter = true,
                    onProgressChange = {},
                    onPrevChapter = {},
                    onNextChapter = {},
                    canJumpBack = canJumpBack,
                    onJumpBack = {},
                    modifier = Modifier.onSizeChanged { measuredHeight = it.height },
                )
            }
        }

        composeRule.waitForIdle()
        val heightWithoutJumpBack = measuredHeight
        assertTrue("Expected positive progress panel height", heightWithoutJumpBack > 0)

        canJumpBack = true
        composeRule.waitForIdle()
        assertEquals(heightWithoutJumpBack, measuredHeight)

        canJumpBack = false
        composeRule.waitForIdle()
        assertEquals(heightWithoutJumpBack, measuredHeight)
    }
}
