package com.dollchestra.aperire.ui.components.book

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookCardStateTest {

    private fun sampleBook(id: Long, uuid: String) = Book(
        id = id,
        bookUuid = uuid,
        title = "Book $id",
    )

    @Test
    fun `BookGroupOverlayState returns Empty singleton when group has no uploads or updates`() {
        val group = BookGroup(
            key = "author:a",
            name = "Author A",
            type = BookshelfGroupBy.Author,
            books = listOf(sampleBook(1L, "u1"), sampleBook(2L, "u2")),
        )

        val resolvedEmpty = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = emptyMap(),
            unreadUpdateBookUuids = emptySet(),
            includePerBookDetails = true,
        )
        assertSame(BookGroupOverlayState.Empty, resolvedEmpty)

        val resolvedUnrelated = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = mapOf(99L to 0.5f),
            unreadUpdateBookUuids = setOf("u99"),
            includePerBookDetails = true,
        )
        assertSame(BookGroupOverlayState.Empty, resolvedUnrelated)
    }

    @Test
    fun `BookGroupOverlayState scopes maps in list mode and skips per-book maps in grid mode`() {
        val group = BookGroup(
            key = "series:s",
            name = "Series S",
            type = BookshelfGroupBy.Series,
            books = listOf(sampleBook(1L, "u1"), sampleBook(2L, "u2")),
        )
        val uploads = mapOf(1L to 0.4f, 99L to 0.8f)
        val updates = setOf("u2", "u99")

        val gridState = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = uploads,
            unreadUpdateBookUuids = updates,
            includePerBookDetails = false,
        )
        assertTrue(gridState.hasRemoteUpdate)
        assertTrue(gridState.uploadingBookProgressMap.isEmpty())
        assertTrue(gridState.unreadUpdateBookUuids.isEmpty())

        val listState = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = uploads,
            unreadUpdateBookUuids = updates,
            includePerBookDetails = true,
        )
        assertTrue(listState.hasRemoteUpdate)
        assertEquals(mapOf(1L to 0.4f), listState.uploadingBookProgressMap)
        assertEquals(setOf("u2"), listState.unreadUpdateBookUuids)

        val gridNoUpdate = BookGroupOverlayState.resolve(
            group = group,
            uploadingBookProgressMap = uploads,
            unreadUpdateBookUuids = setOf("u99"),
            includePerBookDetails = false,
        )
        assertSame(BookGroupOverlayState.Empty, gridNoUpdate)
        assertFalse(gridNoUpdate.hasRemoteUpdate)
    }

    @Test
    fun `BookGroupOverlayState preserves solo book progress and ignores it for multi-book groups`() {
        val soloGroup = BookGroup(
            key = "author:a",
            name = "Author A",
            type = BookshelfGroupBy.Author,
            books = listOf(sampleBook(1L, "u1")),
        )
        val multiGroup = BookGroup(
            key = "author:b",
            name = "Author B",
            type = BookshelfGroupBy.Author,
            books = listOf(sampleBook(1L, "u1"), sampleBook(2L, "u2")),
        )

        val soloState = BookGroupOverlayState.resolve(
            group = soloGroup,
            uploadingBookProgressMap = emptyMap(),
            unreadUpdateBookUuids = emptySet(),
            includePerBookDetails = true,
            soloBookProgressPercent = 0.65f,
        )
        assertEquals(0.65f, soloState.soloBookProgressPercent, 0.0001f)

        val multiState = BookGroupOverlayState.resolve(
            group = multiGroup,
            uploadingBookProgressMap = emptyMap(),
            unreadUpdateBookUuids = emptySet(),
            includePerBookDetails = false,
            soloBookProgressPercent = 0.65f,
        )
        assertSame(BookGroupOverlayState.Empty, multiState)
    }

    @Test
    fun `resolveSoloGroupSubtitleText prefers book title and falls back to author then volume when identical`() {
        assertEquals(
            "挪威的森林",
            resolveSoloGroupSubtitleText(
                groupDisplayName = "村上春树",
                bookTitle = "挪威的森林",
                formattedAuthors = "村上春树",
                formattedSeriesPosition = null,
                fallbackFormat = "epub",
            ),
        )
        assertEquals(
            "刘慈欣",
            resolveSoloGroupSubtitleText(
                groupDisplayName = "三体",
                bookTitle = "三体",
                formattedAuthors = "刘慈欣",
                formattedSeriesPosition = "第1卷",
                fallbackFormat = "epub",
            ),
        )
        assertEquals(
            "第1卷",
            resolveSoloGroupSubtitleText(
                groupDisplayName = "三体",
                bookTitle = "三体",
                formattedAuthors = null,
                formattedSeriesPosition = "第1卷",
                fallbackFormat = "epub",
            ),
        )
        assertEquals(
            "第1卷",
            resolveSoloGroupSubtitleText(
                groupDisplayName = "无名氏",
                bookTitle = "无名氏",
                formattedAuthors = "无名氏",
                formattedSeriesPosition = "第1卷",
                fallbackFormat = "epub",
            ),
        )
    }
}
