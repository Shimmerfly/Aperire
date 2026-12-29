package com.dollchestra.aperire.domain.book

import java.time.ZoneOffset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookNotesMarkdownFormatterTest {

    @Test
    fun format_outputsPinnedFirstThenChapterPositionOrder_andFiltersPlainAndDeleted() {
        val bookmarks = listOf(
            Bookmark(
                bookmarkUuid = "b-plain",
                bookId = 1L,
                chapterIndex = 0,
                charOffset = 5,
                chapterTitle = "第一章 启程",
                title = "第一章 启程",
                snippet = "不应导出的纯书签摘录",
                createdAt = 1_700_000_000_000L,
            ),
            Bookmark(
                bookmarkUuid = "b-pinned",
                bookId = 1L,
                chapterIndex = 2,
                charOffset = 80,
                chapterTitle = "第三章 归途",
                title = "全书核心脉络",
                content = "结构工整，余韵悠长。",
                pinnedAt = 1_700_000_500_000L,
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_500_000L,
            ),
            Bookmark(
                bookmarkUuid = "b-note-ch0",
                bookId = 1L,
                chapterIndex = 0,
                charOffset = 100,
                chapterTitle = "第一章 启程",
                content = "章尾总评。",
                createdAt = 1_700_000_100_000L,
                updatedAt = 1_700_000_100_000L,
            ),
            Bookmark(
                bookmarkUuid = "b-fn-ch0",
                bookId = 1L,
                chapterIndex = 0,
                charOffset = 42,
                endCharOffset = 46,
                chapterTitle = "第一章 启程",
                quote = "白昼之星",
                content = "此处暗指北极星。",
                createdAt = 1_700_000_150_000L,
                updatedAt = 1_700_000_150_000L,
            ),
            Bookmark(
                bookmarkUuid = "b-deleted",
                bookId = 1L,
                chapterIndex = 0,
                charOffset = 10,
                content = "不应出现的已删除笔记",
                deletedAt = 1_700_000_200_000L,
            ),
        )

        val md = BookNotesMarkdownFormatter.format(
            bookTitle = "星海旅人",
            author = "林澈",
            bookmarks = bookmarks,
            chapterTitleLookup = mapOf(2 to "第三章 归途"),
            zoneId = ZoneOffset.UTC,
        )

        assertTrue(md.startsWith("# 星海旅人\n"))
        assertTrue(md.contains("Author: 林澈"))
        assertTrue(md.contains("## Pinned"))
        assertTrue(md.contains("### 第三章 归途 · 全书核心脉络"))
        assertTrue(md.contains("结构工整，余韵悠长。"))
        assertTrue(md.contains("## 第一章 启程"))
        assertTrue(md.contains("> 白昼之星"))
        assertTrue(md.contains("此处暗指北极星。"))
        assertTrue(md.contains("章尾总评。"))
        assertTrue(md.indexOf("## Pinned") < md.indexOf("## 第一章 启程"))
        assertTrue(md.indexOf("此处暗指北极星。") < md.indexOf("章尾总评。"))
        assertFalse(md.contains("不应导出的纯书签摘录"))
        assertFalse(md.contains("不应出现的已删除笔记"))
    }
}
