package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-xxhdpi")
class BookDetailTwoPaneUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun sampleBook(longMetadata: Boolean = false): Book = Book(
        id = 11L,
        bookUuid = "uuid-11",
        title = if (longMetadata) {
            "银河铁道之夜与春与修罗全集典藏版（附手稿校勘与导读长卷详注本）"
        } else {
            "浮生六记"
        },
        subtitle = if (longMetadata) "宫泽贤治幻想文学与心象素描全编修订版" else null,
        originalTitle = if (longMetadata) "銀河鉄道の夜・春と修羅 完全版" else null,
        author = if (longMetadata) "宫泽贤治" else "沈复",
        translator = if (longMetadata) "周作人" else null,
        series = if (longMetadata) "日本近代文学文库" else null,
        seriesPosition = if (longMetadata) 1f else null,
        description = "清代沈复自传体散文名作，记闺房之乐、闲情记趣、坎坷记愁与浪游记快。",
        totalChapters = 6,
        source = BookSource(
            bookId = 11L,
            localFileUri = "/sandbox/11.epub",
            fileSize = 4096L,
            format = "epub",
            charset = "UTF-8"
        )
    )

    @Test
    fun descriptionToggleOnlyAppearsWhenCollapsedTextIsTruncated() {
        val fourLines = "One\nTwo\nThree\nFour"
        val description = mutableStateOf(fourLines)
        val expanded = mutableStateOf(false)
        val expand = context.getString(R.string.book_detail_expand_description)
        val collapse = context.getString(R.string.book_detail_collapse_description)
        composeRule.setContent {
            AperireTheme {
                BookDescriptionRow(description.value, expanded.value, onToggle = { expanded.value = !expanded.value })
            }
        }

        composeRule.onNodeWithText(fourLines).assertHasNoClickAction()
        composeRule.onNodeWithText(expand).assertDoesNotExist()
        composeRule.runOnIdle { description.value = "$fourLines\nFive" }
        composeRule.onNodeWithText(expand).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(collapse).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText(expand).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.runOnIdle { description.value = "Brief" }
        composeRule.onNodeWithText("Brief").assertHasNoClickAction()
        composeRule.onNodeWithText(collapse).assertDoesNotExist()
    }

    @Test
    fun tabletLandscape_topBarScopedToLeftPaneAndRightPanelAlignsToTop() {
        val book = sampleBook()
        val progress = ReadingProgress(
            bookId = book.id,
            resumeChapterIndex = 1,
            resumeCharOffset = 40,
            resumeProgressPercent = 0.5f,
            readProgressPercent = 0.5f
        )
        val backDesc = context.getString(R.string.reader_back)
        val moreDesc = context.getString(R.string.book_detail_more_actions)
        val continueLabel = context.getString(R.string.book_detail_action_continue_reading)
        val categoriesLabel = context.getString(R.string.book_detail_categories)

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(
                        loadState = BookDetailLoadState.Ready(
                            book = book,
                            progress = progress
                        )
                    ),
                    onAction = {}
                )
            }
        }

        composeRule.waitForIdle()
        val density = composeRule.density
        val leadWidthPx = with(density) { 400.dp.toPx() }
        val paneMarginPx = with(density) { 24.dp.toPx() }

        val backBounds = composeRule.onNodeWithContentDescription(backDesc)
            .fetchSemanticsNode()
            .boundsInRoot
        val moreBounds = composeRule.onNodeWithContentDescription(moreDesc)
            .fetchSemanticsNode()
            .boundsInRoot
        val ctaBounds = composeRule.onNodeWithContentDescription(continueLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        val categoriesBounds = composeRule.onNodeWithText(categoriesLabel)
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "More action should stay inside the left pane (right=${moreBounds.right}, leadWidth=$leadWidthPx)",
            moreBounds.right <= leadWidthPx
        )
        assertTrue(
            "Back button left edge should align with CTA left edge " +
                "(backLeft=${backBounds.left}, ctaLeft=${ctaBounds.left})",
            abs(backBounds.left - ctaBounds.left) <= 2f
        )
        assertTrue(
            "More button right edge should align with CTA right edge " +
                "(moreRight=${moreBounds.right}, ctaRight=${ctaBounds.right})",
            abs(moreBounds.right - ctaBounds.right) <= 2f
        )
        assertTrue(
            "Back button should respect wide pane margin (left=${backBounds.left}, expected=$paneMarginPx)",
            abs(backBounds.left - paneMarginPx) <= 2f
        )
        assertTrue(
            "Categories row should sit inside the right pane (left=${categoriesBounds.left}, leadWidth=$leadWidthPx)",
            categoriesBounds.left > leadWidthPx
        )
        assertTrue(
            "Right panel should align near top bar without top gutter or drag handle " +
                "(categoriesTop=${categoriesBounds.top}, backBottom=${backBounds.bottom})",
            categoriesBounds.top <= backBounds.bottom + with(density) { 12.dp.toPx() }
        )
        assertTrue(
            "Left CTA should be optically centered below top bar " +
                "(ctaTop=${ctaBounds.top}, backBottom=${backBounds.bottom})",
            ctaBounds.top > backBounds.bottom + with(density) { 180.dp.toPx() }
        )
    }

    @Test
    @Config(qualifiers = "w960dp-h420dp-xxhdpi")
    fun compactHeightOverflow_leftPaneTopAlignsAndScrollsWholeColumn() {
        val book = sampleBook(longMetadata = true)
        val backDesc = context.getString(R.string.reader_back)
        val startLabel = context.getString(R.string.book_detail_action_start_reading)
        val openedChapters = mutableListOf<Pair<Long?, Int>>()

        composeRule.setContent {
            MaterialTheme {
                BookDetailContent(
                    uiState = BookDetailUiState(
                        loadState = BookDetailLoadState.Ready(book = book)
                    ),
                    onAction = { action ->
                        if (action is BookDetailAction.OpenChapter) {
                            openedChapters.add(action.bookId to action.chapterIndex)
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()
        val density = composeRule.density
        val backBounds = composeRule.onNodeWithContentDescription(backDesc)
            .fetchSemanticsNode()
            .boundsInRoot
        val titleBoundsBefore = composeRule.onNodeWithText(book.title)
            .fetchSemanticsNode()
            .boundsInRoot
        val ctaBoundsBefore = composeRule.onNodeWithContentDescription(startLabel)
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue(
            "Overflowing left hero should stay clear below left top bar " +
                "(titleTop=${titleBoundsBefore.top}, backBottom=${backBounds.bottom})",
            titleBoundsBefore.top > backBounds.bottom
        )

        // 在左栏内向上滚动，整个左栏（封面、标题与主按钮）一体上移
        composeRule.onRoot().performTouchInput {
            val leftPaneCenterX = with(density) { 170.dp.toPx() }
            swipe(
                start = Offset(x = leftPaneCenterX, y = height * 0.85f),
                end = Offset(x = leftPaneCenterX, y = height * 0.25f),
                durationMillis = 200L
            )
        }
        composeRule.waitForIdle()

        val ctaBoundsAfter = composeRule.onNodeWithContentDescription(startLabel)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Swiping left pane should scroll CTA upward (before=${ctaBoundsBefore.top}, after=${ctaBoundsAfter.top})",
            ctaBoundsAfter.top < ctaBoundsBefore.top - with(density) { 20.dp.toPx() }
        )

        composeRule.onNodeWithContentDescription(startLabel).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(book.id to 0), openedChapters)
    }
}
