package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookCreator
import com.dollchestra.aperire.domain.book.BookCreatorRole
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookMetadataEditorScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun sampleBook(): Book = Book(
        id = 11L,
        bookUuid = "uuid-11",
        title = "银河铁道之夜",
        author = "宫泽贤治",
        series = "日本经典名作",
        seriesPosition = 2f,
        description = "简介文本",
        subtitle = "经典童话集",
        language = "zh-CN",
        sourceUrl = "https://bgm.tv/subject/100",
        totalChapters = 10,
        source = BookSource(
            bookId = 11L,
            localFileUri = "/sandbox/11.epub",
            fileSize = 2048L,
            format = "epub",
            charset = "UTF-8",
        ),
    )

    @Test
    fun topBarLookupUsesIconButtonAndSaveFabShowsOnlyWhenModified() {
        val book = sampleBook()
        val lookupDesc = context.getString(R.string.book_metadata_lookup_action)
        val saveLabel = context.getString(R.string.book_metadata_save)

        composeRule.setContent {
            AperireTheme {
                BookMetadataEditorContent(
                    book = book,
                    suggestions = MetadataLibrarySuggestions(),
                    onSave = { Result.success(book) },
                    onRestoreOriginal = { Result.success(book) },
                    onSearchRemoteMetadata = { _, _ -> Result.success(emptyList()) },
                    onEnrichRemoteCandidate = { it },
                    onApplyRemoteCoverUrl = null,
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(lookupDesc).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText(lookupDesc).fetchSemanticsNodes().size)
        composeRule.onNodeWithText(saveLabel).assertDoesNotExist()

        composeRule.onNodeWithText(book.title).performTextInput(" 修订")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(saveLabel).assertIsDisplayed()

        composeRule.onNodeWithText("${book.title} 修订").performTextReplacement(book.title)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(saveLabel).assertDoesNotExist()
    }

    @Test
    fun focusingFilledFieldsKeepsItemHeightAndTextPositionsStable() {
        val book = sampleBook()
        val titleLabel = context.getString(R.string.book_metadata_field_title)
        val seriesLabel = context.getString(R.string.book_metadata_field_series)
        val positionLabel = context.getString(R.string.book_metadata_field_series_position)
        val descriptionLabel = context.getString(R.string.book_metadata_field_description)
        val clearDesc = context.getString(R.string.book_metadata_clear_field)

        composeRule.setContent {
            AperireTheme {
                BookMetadataEditorContent(
                    book = book,
                    suggestions = MetadataLibrarySuggestions(),
                    onSave = { Result.success(book) },
                    onRestoreOriginal = null,
                    onSearchRemoteMetadata = null,
                    onEnrichRemoteCandidate = null,
                    onApplyRemoteCoverUrl = null,
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        val titleLabelBefore = composeRule.onNodeWithText(titleLabel).fetchSemanticsNode().boundsInRoot
        val titleInputBefore = composeRule.onNodeWithText(book.title).fetchSemanticsNode().boundsInRoot
        val seriesLabelBefore = composeRule.onNodeWithText(seriesLabel).fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithText(book.title).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(clearDesc).assertIsDisplayed()
        val titleLabelAfter = composeRule.onNodeWithText(titleLabel).fetchSemanticsNode().boundsInRoot
        val titleInputAfter = composeRule.onNodeWithText(book.title).fetchSemanticsNode().boundsInRoot
        val seriesLabelAfterTitleFocus = composeRule.onNodeWithText(seriesLabel).fetchSemanticsNode().boundsInRoot

        assertEquals(titleLabelBefore.top, titleLabelAfter.top, 0.5f)
        assertEquals(titleLabelBefore.bottom, titleLabelAfter.bottom, 0.5f)
        assertEquals(titleInputBefore.top, titleInputAfter.top, 0.5f)
        assertEquals(titleInputBefore.bottom, titleInputAfter.bottom, 0.5f)
        assertEquals(seriesLabelBefore.top, seriesLabelAfterTitleFocus.top, 0.5f)

        val positionLabelBefore = composeRule.onNodeWithText(positionLabel).fetchSemanticsNode().boundsInRoot
        val seriesInputBefore = composeRule.onNodeWithText(book.series!!).fetchSemanticsNode().boundsInRoot
        val descriptionLabelBefore = composeRule.onNodeWithText(descriptionLabel).fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithText(book.series!!).performClick()
        composeRule.waitForIdle()

        val seriesLabelAfter = composeRule.onNodeWithText(seriesLabel).fetchSemanticsNode().boundsInRoot
        val positionLabelAfter = composeRule.onNodeWithText(positionLabel).fetchSemanticsNode().boundsInRoot
        val seriesInputAfter = composeRule.onNodeWithText(book.series!!).fetchSemanticsNode().boundsInRoot
        val descriptionLabelAfter = composeRule.onNodeWithText(descriptionLabel).fetchSemanticsNode().boundsInRoot

        assertEquals(seriesLabelBefore.top, seriesLabelAfter.top, 0.5f)
        assertEquals(seriesLabelAfter.top, positionLabelAfter.top, 0.5f)
        assertEquals(positionLabelBefore.top, positionLabelAfter.top, 0.5f)
        assertEquals(seriesInputBefore.top, seriesInputAfter.top, 0.5f)
        assertEquals(descriptionLabelBefore.top, descriptionLabelAfter.top, 0.5f)
    }

    @Test
    fun creatorRoleListMultiSourceUrlsAndCollapsibleMoreSectionRoundTripToDraft() {
        val book = sampleBook()
        var savedDraft: BookMetadataDraft? = null
        val addCreatorLabel = context.getString(R.string.book_metadata_creator_add)
        val changeRoleDesc = context.getString(R.string.book_metadata_creator_change_role)
        val removeCreatorDesc = context.getString(R.string.book_metadata_creator_remove)
        val editorRoleLabel = context.getString(R.string.book_metadata_role_editor)
        val creatorHint = context.getString(R.string.book_metadata_creator_name_hint)
        val addUrlLabel = context.getString(R.string.book_metadata_source_url_add)
        val urlHint = context.getString(R.string.book_metadata_source_url_hint)
        val moreLabel = context.getString(R.string.book_metadata_section_more)
        val subtitleLabel = context.getString(R.string.book_metadata_field_subtitle)
        val saveLabel = context.getString(R.string.book_metadata_save)

        composeRule.setContent {
            AperireTheme {
                BookMetadataEditorContent(
                    book = book,
                    suggestions = MetadataLibrarySuggestions(),
                    onSave = { draft ->
                        savedDraft = draft
                        Result.success(book)
                    },
                    onRestoreOriginal = null,
                    onSearchRemoteMetadata = null,
                    onEnrichRemoteCandidate = null,
                    onApplyRemoteCoverUrl = null,
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        // “更多信息”默认折叠，副标题不直接占用主视图，展开后可见
        composeRule.onNodeWithText(subtitleLabel).assertDoesNotExist()
        composeRule.onNodeWithText(moreLabel).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(subtitleLabel).performScrollTo().assertIsDisplayed()

        // 点击“添加创作者”新建行，切换角色为“编者”并输入姓名，同时验证删除按钮可见
        composeRule.onNodeWithText(addCreatorLabel).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithContentDescription(removeCreatorDesc)[1].assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription(changeRoleDesc)[1].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(editorRoleLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(creatorHint).performTextInput("校勘编者")
        composeRule.waitForIdle()

        // 添加第二条来源链接
        composeRule.onNodeWithText(addUrlLabel).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(urlHint).performTextInput("https://book.douban.com/subject/200")
        composeRule.waitForIdle()

        composeRule.onNodeWithText(saveLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        val draft = savedDraft
        assertNotNull(draft)
        assertEquals("宫泽贤治", draft!!.author)
        assertEquals(listOf(BookCreator("校勘编者", BookCreatorRole.Editor)), draft.extraCreators)
        assertEquals("https://bgm.tv/subject/100\nhttps://book.douban.com/subject/200", draft.sourceUrl)
    }

    @Test
    fun suggestionDropdownButtonPicksLibraryValueWithoutFocusingInput() {
        val book = sampleBook().copy(author = "")
        var savedDraft: BookMetadataDraft? = null
        val pickSuggestionDesc = context.getString(R.string.book_metadata_pick_suggestion)
        val saveLabel = context.getString(R.string.book_metadata_save)

        composeRule.setContent {
            AperireTheme {
                BookMetadataEditorContent(
                    book = book,
                    suggestions = MetadataLibrarySuggestions(authors = listOf("沧海诸星", "阿晴呀")),
                    onSave = { draft ->
                        savedDraft = draft
                        Result.success(book)
                    },
                    onRestoreOriginal = null,
                    onSearchRemoteMetadata = null,
                    onEnrichRemoteCandidate = null,
                    onApplyRemoteCoverUrl = null,
                    onBack = {},
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(pickSuggestionDesc)
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("沧海诸星").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(saveLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals("沧海诸星", savedDraft?.author)
    }
}
