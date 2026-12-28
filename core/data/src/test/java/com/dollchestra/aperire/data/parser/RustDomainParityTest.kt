package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ParserVersions
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.foldCjkVariants
import com.dollchestra.aperire.domain.library.normalizeBookshelfGroupKey
import com.dollchestra.aperire.domain.library.sortBookshelfBooks
import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.aperire_core.foldCjkVariantsFfi
import uniffi.aperire_core.initNativeRuntime
import uniffi.aperire_core.normalizeBookshelfGroupKeyFfi
import uniffi.aperire_core.sortBookshelfIndicesFfi

class RustDomainParityTest {

    @Test
    fun parserVersions_matchRustCoreVersions() {
        val versions = initNativeRuntime(debug = false)
        assertEquals(1u, versions.protocolVersion)
        assertEquals(ParserVersions.EPUB.toUInt(), versions.epubParserVersion)
        assertEquals(ParserVersions.MOBI.toUInt(), versions.mobiParserVersion)
        assertEquals(ParserVersions.FB2.toUInt(), versions.fb2ParserVersion)
        assertEquals(ParserVersions.TXT.toUInt(), versions.txtParserVersion)
    }

    @Test
    fun cjkVariantFold_and_groupKeyNormalization_matchRustDomain() {
        val samples = listOf(
            "轉生史萊姆",
            "転生したらスライムだった件",
            "無職轉生",
            "無職転生",
            "關於我轉生變成史萊姆這檔事　第 1 卷",
            "  The   Lord of the Rings  ",
            "「桜」と「櫻」",
            "作者：川原礫",
            "伏瀬（著）",
        )
        for (sample in samples) {
            assertEquals("fold mismatch for $sample", foldCjkVariants(sample), foldCjkVariantsFfi(sample))
            for (mergeCjk in listOf(true, false)) {
                for (stripRoles in listOf(false, true)) {
                    assertEquals(
                        "group key (merge=$mergeCjk, strip=$stripRoles) mismatch for $sample",
                        normalizeBookshelfGroupKey(
                            raw = sample,
                            mergeCjkVariants = mergeCjk,
                            stripCreatorRoles = stripRoles,
                        ),
                        normalizeBookshelfGroupKeyFfi(
                            raw = sample,
                            mergeCjkVariants = mergeCjk,
                            stripCreatorRoles = stripRoles,
                        ),
                    )
                }
            }
        }
    }

    @Test
    fun naturalBookshelfSort_matchesRustSortIndices() {
        val groups = listOf(
            listOf("Book 10", "Book 2", "Book 1", "Book 1.5"),
            listOf("Vol. IV", "Vol. II", "Vol. IX", "Vol. I"),
            listOf("第十二卷", "第二卷", "第一卷", "第10卷"),
            listOf("下卷", "上卷", "中卷"),
        )
        for (titles in groups) {
            val books = titles.mapIndexed { idx, title -> Book(id = (idx + 1).toLong(), title = title) }
            val kotlinOrderedTitles = sortBookshelfBooks(
                books = books,
                sortBy = BookshelfSortBy.Title,
                sortOrder = BookshelfSortOrder.Ascending,
                indexLocale = BookshelfIndexLocale.Pinyin,
            ).map { it.title }
            val rustOrderedTitles = sortBookshelfIndicesFfi(titles).map { titles[it.toInt()] }
            assertEquals("natural sort mismatch for $titles", kotlinOrderedTitles, rustOrderedTitles)
        }
    }
}
