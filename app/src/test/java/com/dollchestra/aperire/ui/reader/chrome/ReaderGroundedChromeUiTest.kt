package com.dollchestra.aperire.ui.reader.chrome

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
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
    private var touchSlop = 0f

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
        var selectedTheme by mutableStateOf(ReadingSettings.DEFAULT_THEME_ID)
        val custom = ReaderThemeItem(
            id = "custom_warm",
            name = "Custom 1",
            lightBgHex = "#F5EEDB",
            lightTextHex = "#3B2F1E",
            darkBgHex = "#1E1B16",
            darkTextHex = "#D8CEBC",
            isBuiltIn = false,
        )
        val presets = listOf(custom)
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
                                    settings = ReadingSettings.DEFAULT.copy(customThemes = presets),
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

        composeRule.onNodeWithText(context.getString(R.string.reader_settings_theme_add_preset)).assertDoesNotExist()
        composeRule.onNodeWithText(custom.name).assertIsDisplayed().performClick()
        assertEquals(custom.id, selectedTheme)
        composeRule.onNodeWithText(context.getString(R.string.theme_wheat)).performClick()
        assertEquals("wheat", selectedTheme)
        composeRule.onNodeWithText(context.getString(R.string.theme_monet)).performClick()
        assertEquals(ReadingSettings.DEFAULT_THEME_ID, selectedTheme)

        // Switch to 3x3 Tools Grid
        composeRule.onNodeWithText(context.getString(R.string.reader_nav_tools)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tool 9").assertIsDisplayed().performClick()
        assertEquals(1, toolClicked)
        val tool = composeRule.onNodeWithText("Tool 2")
        tool.performTouchInput {
            swipe(center, center.copy(y = center.y + 32.dp.toPx()), durationMillis = 350L)
        }
        composeRule.waitForIdle()
        assertEquals(ReaderDockPanel.MoreActions, activePanel)
        tool.performTouchInput {
            swipe(center, center.copy(y = center.y + 110.dp.toPx()), durationMillis = 300L)
        }
        composeRule.waitForIdle()
        assertEquals(ReaderDockPanel.Progress, activePanel)
        assertEquals(1, toolClicked)
        composeRule.onNodeWithText(context.getString(R.string.reader_jump_back_short)).assertIsDisplayed()
    }

    @Test
    fun progressSwipeOpensToolsWithoutSeekingAndHorizontalDragStillSeeks() {
        var panel by mutableStateOf<ReaderDockPanel>(ReaderDockPanel.Progress)
        var seeks = 0
        composeRule.setContent {
            touchSlop = LocalViewConfiguration.current.touchSlop
            AperireTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ReaderDock(
                        visible = true,
                        currentChapterTitle = "Chapter 5",
                        modifier = Modifier.testTag("progress-deck"),
                        onProgressChange = { seeks++ },
                        progressData = ReaderDeckProgressData(
                            currentChapterTitle = "Chapter 5",
                            currentProgressPercent = 0.25f,
                            onProgressChange = { seeks++ },
                        ),
                        activePanel = panel,
                        onSelectPanel = { panel = it },
                        toolsItems = List(9) { ReaderToolGridItem("$it", "Notes $it", "State", AperireIcons.Style, onClick = {}) },
                    )
                }
            }
        }
        val slider = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        val deck = composeRule.onNodeWithTag("progress-deck")
        val startTop = deck.fetchSemanticsNode().boundsInRoot.top
        slider.performTouchInput {
            down(center)
            moveBy(Offset(0f, -35.dp.toPx()))
        }
        composeRule.waitForIdle()
        val partial = deck.fetchSemanticsNode().boundsInRoot.top
        assertEquals(with(composeRule.density) { 35.dp.toPx() } - touchSlop, startTop - partial, 1f)
        slider.performTouchInput { moveBy(Offset(0f, 12.dp.toPx())) }
        composeRule.waitForIdle()
        assertEquals(with(composeRule.density) { 12.dp.toPx() }, deck.fetchSemanticsNode().boundsInRoot.top - partial, 1f)
        slider.performTouchInput { cancel() }
        composeRule.waitForIdle()
        assertEquals(startTop, deck.fetchSemanticsNode().boundsInRoot.top, 1f)
        slider.performTouchInput {
            down(center)
            moveBy(Offset(0f, -40.dp.toPx()))
        }
        slider.performTouchInput { moveBy(Offset(0f, -45.dp.toPx())) }
        composeRule.waitForIdle()
        assertTrue(deck.fetchSemanticsNode().boundsInRoot.top < partial)
        assertEquals(ReaderDockPanel.Progress, panel)
        composeRule.onNodeWithText("Notes 0").assertIsDisplayed()
        slider.performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(ReaderDockPanel.MoreActions, panel)
        assertEquals(0, seeks)
        composeRule.onNodeWithText("Notes 0").assertIsDisplayed()
        composeRule.runOnIdle { panel = ReaderDockPanel.Progress }
        composeRule.waitForIdle()
        slider.performTouchInput { swipe(center, center + Offset(70.dp.toPx(), 2.dp.toPx()), 250L) }
        composeRule.waitForIdle()
        assertEquals(ReaderDockPanel.Progress, panel)
        assertTrue(seeks > 0)
        composeRule.onNodeWithText("Chapter 5").performTouchInput { swipe(center, center - Offset(0f, 100.dp.toPx()), 220L) }
        composeRule.waitForIdle()
        assertEquals(ReaderDockPanel.MoreActions, panel)
    }

    @Test
    fun fastOpenThenImmediateDownDragTracksEachFrame() {
        var panel by mutableStateOf<ReaderDockPanel>(ReaderDockPanel.Progress)
        composeRule.setContent {
            touchSlop = LocalViewConfiguration.current.touchSlop
            AperireTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ReaderDock(
                        visible = true,
                        currentChapterTitle = "Chapter",
                        onProgressChange = {},
                        activePanel = panel,
                        onSelectPanel = { panel = it },
                        toolsItems = List(9) { ReaderToolGridItem("$it", "Tool $it", "State", AperireIcons.Style, onClick = {}) },
                        modifier = Modifier.testTag("deck"),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val deck = composeRule.onNodeWithTag("deck")
        fun top() = deck.fetchSemanticsNode().boundsInRoot.top
        fun frame() {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        val closed = top()
        val step = with(composeRule.density) { 12.dp.toPx() }
        for ((gap, distance) in listOf(1 to 90, 2 to 90, 4 to 90, 8 to 90, 1 to 260, 4 to 260)) {
            composeRule.mainClock.autoAdvance = false
            deck.performTouchInput {
                val start = Offset(center.x, 24.dp.toPx())
                swipe(start, start - Offset(0f, distance.dp.toPx()), 48L)
            }
            repeat(gap) { frame() }
            assertEquals(ReaderDockPanel.MoreActions, panel)
            val caught = top()
            deck.performTouchInput { down(Offset(center.x, 30.dp.toPx())) }
            frame()
            assertEquals("press after $gap frames", caught, top(), 1f)
            val slop = if (distance == 260) touchSlop else 0f
            repeat(7) { index ->
                deck.performTouchInput { moveBy(Offset(0f, step)) }
                frame()
                assertEquals("gap $gap, drag $index", minOf(closed, caught + ((index + 1) * step - slop).coerceAtLeast(0f)), top(), 1f)
            }
            deck.performTouchInput { up() }
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            assertEquals(ReaderDockPanel.Progress, panel)
            assertEquals(closed, top(), 1f)
        }
    }

    @Test
    fun grabbingToolsDuringReboundStopsMotionAndTracksTheNextFingerDelta() {
        composeRule.setContent {
            AperireTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ReaderDock(
                        visible = true,
                        currentChapterTitle = "Chapter",
                        onProgressChange = {},
                        activePanel = ReaderDockPanel.MoreActions,
                        toolsItems = List(9) { ReaderToolGridItem("$it", "Tool $it", "State", AperireIcons.Style, onClick = {}) },
                        modifier = Modifier.testTag("deck"),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val deck = composeRule.onNodeWithTag("deck")
        val tool = composeRule.onNodeWithText("Tool 1")
        fun top() = deck.fetchSemanticsNode().boundsInRoot.top
        fun frames(count: Int) = repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }
        val initial = top()
        composeRule.mainClock.autoAdvance = false
        tool.performTouchInput {
            down(center)
            moveBy(Offset(0f, 48.dp.toPx()))
        }
        frames(2)
        tool.performTouchInput { cancel() }
        frames(3)
        val caught = top()
        assertTrue(caught > initial)
        tool.performTouchInput { down(center) }
        frames(4)
        assertEquals("press should stop the previous rebound", caught, top(), 1f)
        tool.performTouchInput { moveBy(Offset(0f, -6.dp.toPx())) }
        frames(1)
        assertEquals(caught - with(composeRule.density) { 6.dp.toPx() }, top(), 1f)
        tool.performTouchInput { cancel() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(initial, top(), 1f)
    }

    @Test
    fun draggingToolsMovesDeckAndGridTogetherWithoutMovingNavigation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var panel by mutableStateOf<ReaderDockPanel>(ReaderDockPanel.MoreActions)
        composeRule.setContent {
            touchSlop = LocalViewConfiguration.current.touchSlop
            AperireTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    ReaderDock(
                        visible = true,
                        currentChapterTitle = "Chapter",
                        onProgressChange = {},
                        activePanel = panel,
                        onSelectPanel = { panel = it },
                        toolsItems = List(9) { ReaderToolGridItem("$it", "Tool $it", "", AperireIcons.Style, onClick = {}) },
                        modifier = Modifier.testTag("deck"),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val deck = composeRule.onNodeWithTag("deck")
        val card = composeRule.onNodeWithText("Tool 1")
        val nav = composeRule.onNodeWithText(context.getString(R.string.reader_nav_tools))
        val top = deck.fetchSemanticsNode().boundsInRoot.top
        val cardTop = card.fetchSemanticsNode().boundsInRoot.top
        val lastRow = composeRule.onNodeWithText("Tool 7")
        val lastTop = lastRow.fetchSemanticsNode().boundsInRoot.top
        lastRow.performTouchInput {
            swipe(center, center.copy(y = center.y - 90.dp.toPx()), durationMillis = 300L)
        }
        composeRule.waitForIdle()
        assertEquals(lastTop, lastRow.fetchSemanticsNode().boundsInRoot.top, 1f)
        assertEquals(cardTop, card.fetchSemanticsNode().boundsInRoot.top, 1f)
        val navTop = nav.fetchSemanticsNode().boundsInRoot.top
        card.performTouchInput {
            down(center)
            moveBy(Offset(0f, 20.dp.toPx()))
        }
        composeRule.waitForIdle()
        val dragStart = deck.fetchSemanticsNode().boundsInRoot.top
        assertEquals(with(composeRule.density) { 20.dp.toPx() } - touchSlop, dragStart - top, 1f)
        card.performTouchInput {
            moveBy(Offset(0f, 25.dp.toPx()))
        }
        composeRule.waitForIdle()
        val delta = deck.fetchSemanticsNode().boundsInRoot.top - top
        assertEquals(with(composeRule.density) { 25.dp.toPx() }, top + delta - dragStart, 1f)
        assertEquals(delta, card.fetchSemanticsNode().boundsInRoot.top - cardTop, 1f)
        assertEquals(delta, lastRow.fetchSemanticsNode().boundsInRoot.top - lastTop, 1f)
        assertEquals(navTop, nav.fetchSemanticsNode().boundsInRoot.top, 1f)
        card.performTouchInput { cancel() }
        composeRule.waitForIdle()
        assertEquals(top, deck.fetchSemanticsNode().boundsInRoot.top, 1f)

        composeRule.mainClock.autoAdvance = false
        val middle = composeRule.onNodeWithText("Tool 4")
        val middleBounds = middle.fetchSemanticsNode().boundsInRoot
        val lastBounds = lastRow.fetchSemanticsNode().boundsInRoot
        val gridBottom = lastBounds.bottom
        card.performTouchInput {
            swipe(center, center.copy(y = center.y + 72.dp.toPx()), durationMillis = 48L)
        }
        val chapter = composeRule.onNodeWithText("Chapter")
        var observedCollapse = false
        repeat(14) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            val deckTop = deck.fetchSemanticsNode().boundsInRoot.top
            val gridVisible = card.isDisplayed()
            assertTrue("overlapping panels at frame $it", !gridVisible || !chapter.isDisplayed())
            assertEquals(navTop, nav.fetchSemanticsNode().boundsInRoot.top, 1f)
            if (gridVisible && panel == ReaderDockPanel.Progress) {
                for ((row, bounds) in listOf(middle to middleBounds, lastRow to lastBounds)) {
                    val expectedBottom = minOf(bounds.bottom + deckTop - top, gridBottom)
                    if (bounds.top + deckTop - top < expectedBottom) {
                        val actual = row.fetchSemanticsNode().boundsInRoot
                        assertTrue(
                            "frame $it: $bounds -> $actual, expected bottom $expectedBottom, deck $top -> $deckTop, nav $navTop",
                            actual.bottom >= expectedBottom - 1f,
                        )
                    }
                }
            }
            if (gridVisible && deckTop > top && panel == ReaderDockPanel.Progress) {
                observedCollapse = true
                assertEquals("grid drift at frame $it", cardTop - top, card.fetchSemanticsNode().boundsInRoot.top - deckTop, 1f)
                assertEquals(navTop, nav.fetchSemanticsNode().boundsInRoot.top, 1f)
            }
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertTrue(observedCollapse)
        assertFalse(card.isDisplayed())
        nav.performClick()
        composeRule.waitForIdle()
        card.performTouchInput {
            swipe(center, center.copy(y = center.y + 240.dp.toPx()), durationMillis = 48L)
        }
        composeRule.waitForIdle()
        assertEquals(ReaderDockPanel.Progress, panel)
        assertEquals(navTop, nav.fetchSemanticsNode().boundsInRoot.top, 1f)
        assertFalse(card.isDisplayed())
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
