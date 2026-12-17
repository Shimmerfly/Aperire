package com.dollchestra.aperire.ui.reader.chrome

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
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchScope
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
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
class ReaderSearchSheetUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun idleStateShowsRecentQueriesAndOptionsToggleCallbacks() {
        var submitted: String? = null
        var updatedOptions: BookSearchOptions? = null
        var clearedHistory = false

        composeRule.setContent {
            AperireTheme {
                ReaderSearchSheetContent(
                    searchState = BookSearchState(
                        recentQueries = listOf("星辰大海", "林动")
                    ),
                    currentChapterIndex = 1,
                    currentChapterProgress = 0.2f,
                    onQueryChange = {},
                    onSubmitQuery = { submitted = it },
                    onClearQuery = {},
                    onUpdateOptions = { updatedOptions = it },
                    onRequestChapterMatches = {},
                    onSelectMatch = {},
                    onRemoveHistoryQuery = {},
                    onClearHistory = { clearedHistory = true }
                )
            }
        }

        composeRule.onNodeWithText("星辰大海").assertIsDisplayed()
        composeRule.onNodeWithText("星辰大海").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("星辰大海", submitted)

        composeRule.onNodeWithText(context.getString(R.string.reader_search_scope_current_chapter))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(BookSearchScope.CurrentChapter, updatedOptions?.scope)

        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_search_match_case))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(true, updatedOptions?.matchCase)

        composeRule.onNodeWithText(context.getString(R.string.reader_search_clear_history))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(clearedHistory)
    }

    @Test
    fun groupedResultsLazyExpandAndMiniBarSteppingCallbacks() {
        val sampleMatch = BookSearchMatch(
            chapterIndex = 2,
            chapterTitle = "第二章 重逢",
            blockIndex = 4,
            chapterProgress = 0.4f,
            snippet = "远处的星光再次闪烁。",
            matchStartInSnippet = 3,
            matchEndInSnippet = 5,
            occurrenceIndexInBlock = 0,
            occurrenceIndexInChapter = 0
        )
        val requestedChapters = mutableListOf<Int>()
        var selectedMatch: BookSearchMatch? = null
        var prevClicks = 0
        var nextClicks = 0
        var closed = false

        val state = BookSearchState(
            query = "星光",
            effectiveQuery = "星光",
            totalMatchCount = 3,
            chapterGroups = listOf(
                ChapterSearchGroup(
                    chapterIndex = 2,
                    chapterTitle = "第二章 重逢",
                    matchCount = 1,
                    globalStartIndex = 0,
                    matches = listOf(sampleMatch)
                ),
                ChapterSearchGroup(
                    chapterIndex = 5,
                    chapterTitle = "第五章 终局",
                    matchCount = 2,
                    globalStartIndex = 1,
                    matches = null
                )
            ),
            activeMatch = sampleMatch,
            activeGlobalIndex = 0,
            isInspecting = true
        )

        composeRule.setContent {
            AperireTheme {
                ReaderSearchSheetContent(
                    searchState = state,
                    currentChapterIndex = 2,
                    currentChapterProgress = 0.4f,
                    onQueryChange = {},
                    onSubmitQuery = {},
                    onClearQuery = {},
                    onUpdateOptions = {},
                    onRequestChapterMatches = { requestedChapters.addAll(it) },
                    onSelectMatch = { selectedMatch = it },
                    onRemoveHistoryQuery = {},
                    onClearHistory = {}
                )
                ReaderSearchMiniBar(
                    visible = true,
                    searchState = state,
                    onOpenSheet = {},
                    onPrevMatch = { prevClicks++ },
                    onNextMatch = { nextClicks++ },
                    onCloseSearch = { closed = true }
                )
            }
        }

        composeRule.waitForIdle()
        assertTrue(5 in requestedChapters)
        composeRule.onNodeWithText(context.getString(R.string.reader_search_reading_position_divider))
            .assertIsDisplayed()

        composeRule.onNodeWithText("远处的星光再次闪烁。").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(sampleMatch, selectedMatch)

        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_search_prev_match))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_search_next_match))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(context.getString(R.string.reader_search_exit))
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(1, prevClicks)
        assertEquals(1, nextClicks)
        assertTrue(closed)
    }

    @Test
    fun typingInSearchFieldPropagatesQueryWithoutSpuriousClear() {
        val observedQueries = mutableListOf<String>()
        var state by mutableStateOf(BookSearchState(recentQueries = listOf("星辰")))

        composeRule.setContent {
            AperireTheme {
                ReaderSearchSheetContent(
                    searchState = state,
                    currentChapterIndex = 0,
                    currentChapterProgress = 0f,
                    onQueryChange = { next ->
                        observedQueries.add(next)
                        state = state.copy(query = next, effectiveQuery = next)
                    },
                    onSubmitQuery = { next ->
                        state = state.copy(query = next, effectiveQuery = next)
                    },
                    onClearQuery = {
                        state = state.copy(query = "", effectiveQuery = "")
                    },
                    onUpdateOptions = {},
                    onRequestChapterMatches = {},
                    onSelectMatch = {},
                    onRemoveHistoryQuery = {},
                    onClearHistory = {}
                )
            }
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("老师")
        composeRule.waitForIdle()
        assertEquals(listOf("老师"), observedQueries)
        assertEquals("老师", state.query)
    }

    @Test
    fun rowIndexResolvesInsideSectionDividerActiveRowAndLookaheadChapters() {
        val matches = listOf(
            BookSearchMatch(2, "第二章", 1, 0.1f, "匹配一", 0, 2, 0, 0),
            BookSearchMatch(2, "第二章", 5, 0.6f, "匹配二", 0, 2, 0, 1),
            BookSearchMatch(2, "第二章", 8, 0.9f, "匹配三", 0, 2, 0, 2)
        )
        val groups = listOf(
            ChapterSearchGroup(chapterIndex = 0, chapterTitle = "序章", matchCount = 1, globalStartIndex = 0, matches = null),
            ChapterSearchGroup(chapterIndex = 2, chapterTitle = "第二章", matchCount = 3, globalStartIndex = 1, matches = matches),
            ChapterSearchGroup(chapterIndex = 5, chapterTitle = "第五章", matchCount = 2, globalStartIndex = 4, matches = null)
        )

        val index = buildSearchResultRowIndex(
            groups = groups,
            currentChapterIndex = 2,
            currentChapterProgress = 0.4f
        )

        // Row 0: Ch0 header, Row 1: Ch0 m0, Row 2: Ch2 header, Row 3: Ch2 m0 (0.1), Row 4: Divider,
        // Row 5: Ch2 m1 (0.6), Row 6: Ch2 m2 (0.9), Row 7: Ch5 header, Row 8: Ch5 m0, Row 9: Ch5 m1
        assertEquals(10, index.totalRows)
        assertEquals(4, index.dividerRowIndex)
        assertEquals(3, index.readingAnchorRowIndex)
        assertEquals(5, index.resolveActiveMatchRowIndex(matches[1]))
        assertEquals(6, index.resolveActiveMatchRowIndex(matches[2]))

        val beforeDivider = index.resolveRow(3) as SearchResultRow.MatchSlot
        assertEquals(0, beforeDivider.localIdx)
        assertEquals(0, beforeDivider.indexInSegment)
        assertEquals(1, beforeDivider.segmentSize)

        val afterDivider = index.resolveRow(5) as SearchResultRow.MatchSlot
        assertEquals(1, afterDivider.localIdx)
        assertEquals(0, afterDivider.indexInSegment)
        assertEquals(2, afterDivider.segmentSize)

        assertEquals(listOf(5, 0), index.collectUnmaterializedChapters(firstVisibleRow = 2, lastVisibleRow = 6, lookaheadGroups = 1))
    }
}
