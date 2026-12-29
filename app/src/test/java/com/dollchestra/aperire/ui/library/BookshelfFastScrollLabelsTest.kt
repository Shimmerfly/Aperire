package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.bookshelfTextComparator
import com.dollchestra.aperire.domain.library.compareBookshelfSortText
import com.dollchestra.aperire.domain.library.comparePublishDateKeys
import com.dollchestra.aperire.domain.library.parsePublishDateSortKey
import com.dollchestra.aperire.domain.library.resolveJapaneseIndexBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class BookshelfFastScrollLabelsTest {

    private fun sampleBook(
        id: Long,
        title: String,
        author: String? = null,
        titleSort: String? = null,
        authorSort: String? = null,
        series: String? = null,
        seriesPosition: Float? = null,
        createdAt: Long = 0L,
        publishDate: String? = null,
        originalFileName: String = "",
    ): Book = Book(
        id = id,
        title = title,
        titleSort = titleSort,
        authorSort = authorSort,
        totalChapters = 10,
        author = author,
        series = series,
        seriesPosition = seriesPosition,
        createdAt = createdAt,
        publishDate = publishDate,
        source = BookSource(
            bookId = id,
            localFileUri = "file:///book_$id.epub",
            originalFileName = originalFileName,
            fileSize = 1024L,
            format = "epub",
            charset = "UTF-8"
        ),
    )

    @Test
    fun pinyinComparator_keepsLatinChineseSpecificKanaRowsAndSymbolStrictlyMonotonic() {
        val resolver = androidBookshelfTextBucketResolver(BookshelfIndexLocale.Pinyin)
        val comparator = bookshelfTextComparator(BookshelfIndexLocale.Pinyin, resolver)
        val mixedTitles = listOf(
            "1984",
            "追风筝的人",
            "オーバーロード",
            "《三体》",
            "Dune",
            "百年孤独",
            "この素晴らしい世界に祝福を",
            "スズミヤハルヒ",
            "Alpha",
            "阿Q正传",
        )

        val sorted = mixedTitles.sortedWith(comparator)
        val buckets = sorted.map { resolver.resolveBucket(it) }

        for (i in 1 until buckets.size) {
            assertTrue(
                "Expected monotonic bucket order at index $i: ${buckets.map { it.label }}",
                buckets[i].order >= buckets[i - 1].order,
            )
        }
        assertEquals(
            listOf("A", "A", "B", "D", "S", "Z", "あ", "か", "さ", "#"),
            buckets.map { it.label },
        )
    }

    @Test
    fun pinyinBucket_handlesDecorationsLatinSpecificKanaRowsAndSymbols() {
        assertEquals("S", extractTextIndexBucket("《三体》", BookshelfIndexLocale.Pinyin))
        assertEquals("B", extractTextIndexBucket("  「百年孤独」", BookshelfIndexLocale.Pinyin))
        assertEquals("Z", extractTextIndexBucket("追风筝的人", BookshelfIndexLocale.Pinyin))
        assertEquals("D", extractTextIndexBucket("dune", BookshelfIndexLocale.Pinyin))
        assertEquals("さ", extractTextIndexBucket("スズミヤハルヒ", BookshelfIndexLocale.Pinyin))
        assertEquals("は", extractTextIndexBucket("ﾊﾟﾝﾄﾞﾗ", BookshelfIndexLocale.Pinyin))
        assertEquals("あ", extractTextIndexBucket("オーバーロード", BookshelfIndexLocale.Pinyin))
        assertEquals("#", extractTextIndexBucket("1984", BookshelfIndexLocale.Pinyin))
        assertEquals("#", extractTextIndexBucket("   ", BookshelfIndexLocale.Pinyin))
    }

    @Test
    fun publishDateSortKey_ordersNumericallyAndKeepsMissingDatesLast() {
        val rawDates = listOf("2024-12-01", null, "2024-5-3", "", "2008", "2024/05/01")

        val asc = rawDates.sortedWith { a, b ->
            comparePublishDateKeys(parsePublishDateSortKey(a), parsePublishDateSortKey(b), descending = false)
        }
        assertEquals(
            listOf("2008", "2024/05/01", "2024-5-3", "2024-12-01", null, ""),
            asc,
        )
        assertEquals(
            listOf("2008", "2024-05", "2024-05", "2024-12", "—", "—"),
            asc.map(::formatPublishDateBucket),
        )

        val desc = rawDates.sortedWith { a, b ->
            comparePublishDateKeys(parsePublishDateSortKey(a), parsePublishDateSortKey(b), descending = true)
        }
        assertEquals(
            listOf("2024-12-01", "2024-5-3", "2024/05/01", "2008", null, ""),
            desc,
        )
    }

    @Test
    fun compareBookshelfSortText_keepsBlankLastInBothDirections() {
        val resolver = androidBookshelfTextBucketResolver(BookshelfIndexLocale.Pinyin)
        val comparator = bookshelfTextComparator(BookshelfIndexLocale.Pinyin, resolver)
        val authors = listOf("", "刘慈欣", "东野圭吾")

        val asc = authors.sortedWith { a, b ->
            compareBookshelfSortText(a, b, comparator, descending = false, blankLast = true)
        }
        val desc = authors.sortedWith { a, b ->
            compareBookshelfSortText(a, b, comparator, descending = true, blankLast = true)
        }

        assertEquals(listOf("东野圭吾", "刘慈欣", ""), asc)
        assertEquals(listOf("刘慈欣", "东野圭吾", ""), desc)
    }

    @Test
    fun buildLabels_prefersSectionNamesWhenSectionHeadersPresent() {
        val b1 = sampleBook(1L, "三体", series = "地球往事")
        val b2 = sampleBook(2L, "黑暗森林", series = "地球往事")
        val b3 = sampleBook(3L, "球状闪电")
        val items = listOf(
            BookshelfDisplayItem.SectionHeader(
                key = "series_1",
                subGroupType = BookshelfGroupBy.Series,
                title = "地球往事",
                bookCount = 2,
            ),
            BookshelfDisplayItem.SingleBook(b1),
            BookshelfDisplayItem.SingleBook(b2),
            BookshelfDisplayItem.SectionHeader(
                key = "series_ungrouped",
                subGroupType = BookshelfGroupBy.Series,
                title = null,
                bookCount = 1,
            ),
            BookshelfDisplayItem.SingleBook(b3),
        )

        val labels = buildBookshelfFastScrollLabels(
            items = items,
            mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Title),
            yearMonthFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US),
            ungroupedLabelResolver = { "独立作品" },
        )

        assertEquals(listOf("地球往事", "地球往事", "地球往事", "独立作品", "独立作品"), labels)
    }

    @Test
    fun buildLabels_fallsBackMissingMetadataToTitleAcrossAllSortModes() {
        val nov2026 = Instant.parse("2026-11-15T00:00:00Z").toEpochMilli()
        val oct2026 = Instant.parse("2026-10-08T00:00:00Z").toEpochMilli()
        val bookA = sampleBook(
            id = 1L,
            title = "百年孤独",
            author = "马尔克斯",
            series = "魔幻现实",
            seriesPosition = 1f,
            createdAt = nov2026,
            publishDate = "2024/5/1",
        )
        val bookB = sampleBook(
            id = 2L,
            title = "《三体》",
            author = null,
            series = null,
            seriesPosition = 2.5f,
            createdAt = oct2026,
            publishDate = "2008",
        )
        val bookC = sampleBook(
            id = 3L,
            title = "球状闪电",
            author = "刘慈欣",
            series = null,
            seriesPosition = null,
            createdAt = 0L,
            publishDate = null,
        )
        val group = BookGroup(type = BookshelfGroupBy.Author, name = "东野圭吾", books = listOf(bookA))
        val mixedItems = listOf(
            BookshelfDisplayItem.Group(group),
            BookshelfDisplayItem.SingleBook(bookA),
            BookshelfDisplayItem.SingleBook(bookB),
        )
        val flatItems = listOf(
            BookshelfDisplayItem.SingleBook(bookA),
            BookshelfDisplayItem.SingleBook(bookB),
            BookshelfDisplayItem.SingleBook(bookC),
        )
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val mdFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.US)

        // 分组 + 未分组混排：无作者单书 fallback 到书名首字母 "S"
        assertEquals(
            listOf("D", "未知作者 · M", "未知作者 · S"),
            buildBookshelfFastScrollLabels(
                items = mixedItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Author, BookshelfGroupBy.Author),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未知作者" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        // 平铺按 Author 排序：无作者的《三体》直接 fallback 到书名首字母 "S"
        assertEquals(
            listOf("M", "S", "L"),
            buildBookshelfFastScrollLabels(
                items = flatItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Author),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        // 平铺按 Series 排序：无系列的书 fallback 到书名首字母
        assertEquals(
            listOf("M", "S", "Q"),
            buildBookshelfFastScrollLabels(
                items = flatItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Series),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        // DateAdded：缺失时间戳 (0L) fallback 到书名首字母 "Q"
        assertEquals(
            listOf("2026-11", "2026-10", "Q"),
            buildBookshelfFastScrollLabels(
                items = flatItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.DateAdded),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        // PublishDate：无出版日期 fallback 到书名首字母 "Q"
        assertEquals(
            listOf("2024-05", "2008", "Q"),
            buildBookshelfFastScrollLabels(
                items = flatItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.PublishDate),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        // SeriesVolume：无卷号 fallback 到书名首字母 "Q"
        assertEquals(
            listOf("#1", "#2.5", "Q"),
            buildBookshelfFastScrollLabels(
                items = flatItems,
                mode = BookshelfFastScrollMode.SeriesVolume,
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            listOf("1 / 3", "2 / 3", "3 / 3"),
            buildBookshelfFastScrollLabels(
                items = mixedItems,
                mode = BookshelfFastScrollMode.SearchRelevance,
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun buildLabels_degradesGranularityForSameMonthSameDayAndUniformBuckets() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val mdFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.US)

        val day1 = Instant.parse("2026-11-10T08:00:00Z").toEpochMilli()
        val day2 = Instant.parse("2026-11-18T09:00:00Z").toEpochMilli()
        val sameDayLater = Instant.parse("2026-11-10T20:00:00Z").toEpochMilli()

        // 同月跨天 -> 自动降级为月日
        val sameMonthDiffDays = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, "A", createdAt = day2)),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, "B", createdAt = day1)),
        )
        assertEquals(
            listOf("11-18", "11-10"),
            buildBookshelfFastScrollLabels(
                items = sameMonthDiffDays,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.DateAdded),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                zoneId = ZoneOffset.UTC,
            ),
        )

        // 全在同一天导入 -> 自动降级为位置序号
        val sameDayItems = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, "A", createdAt = day1)),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, "B", createdAt = sameDayLater)),
            BookshelfDisplayItem.SingleBook(sampleBook(3L, "C", createdAt = day1)),
        )
        assertEquals(
            listOf("1 / 3", "2 / 3", "3 / 3"),
            buildBookshelfFastScrollLabels(
                items = sameDayItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.DateAdded),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                zoneId = ZoneOffset.UTC,
            ),
        )

        // 全无出版日期 -> 全部 fallback 到 Title 索引
        val missingPublishDateItems = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, "百年孤独", publishDate = null)),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, "三体", publishDate = "")),
        )
        assertEquals(
            listOf("B", "S"),
            buildBookshelfFastScrollLabels(
                items = missingPublishDateItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.PublishDate),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                zoneId = ZoneOffset.UTC,
            ),
        )

        // 单作者钻取内仍按作者排导致全页同字母 -> 优先降级为 Title 索引
        val uniformAuthorItems = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, "白夜行", author = "东野圭吾")),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, "嫌疑人X的献身", author = "东野圭吾")),
        )
        assertEquals(
            listOf("B", "X"),
            buildBookshelfFastScrollLabels(
                items = uniformAuthorItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Author),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                zoneId = ZoneOffset.UTC,
            ),
        )

        // 极端情况：同作者且书名也在同一字母桶 -> 最终兜底位置序号
        val uniformTitleAndAuthorItems = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, "白夜行", author = "东野圭吾")),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, "白金数据", author = "东野圭吾")),
        )
        assertEquals(
            listOf("1 / 2", "2 / 2"),
            buildBookshelfFastScrollLabels(
                items = uniformTitleAndAuthorItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Author),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun japaneseLocale_usesFileAsForGojuonBucketsAndFallsBackToKanji() {
        assertEquals("あ", resolveJapaneseIndexBucket("ヴぁんぱいあ").label)
        assertEquals("か", resolveJapaneseIndexBucket("ぎんがてつどうのよる").label)
        assertEquals("さ", resolveJapaneseIndexBucket("スズミヤハルヒ").label)
        assertEquals("は", resolveJapaneseIndexBucket("ﾊﾟﾝﾄﾞﾗ").label)
        assertEquals("漢", resolveJapaneseIndexBucket("《雪国》").label)
        assertEquals("D", resolveJapaneseIndexBucket("Dune").label)
        assertEquals("#", resolveJapaneseIndexBucket("1984").label)

        val jpComparator = bookshelfTextComparator(BookshelfIndexLocale.Japanese)
        val sorted = listOf("1984", "Dune", "Alpha", "雪国", "パン", "スズミヤ", "あい")
            .sortedWith(jpComparator)
        assertEquals(listOf("あい", "スズミヤ", "パン", "雪国", "Alpha", "Dune", "1984"), sorted)

        val haruhi = sampleBook(
            id = 1L,
            title = "涼宮ハルヒの憂鬱",
            titleSort = "スズミヤハルヒノユウウツ",
            author = "谷川流",
            authorSort = "タニガワ ナガル",
        )
        val snowCountry = sampleBook(2L, title = "雪国", author = "川端康成")
        val items = listOf(
            BookshelfDisplayItem.SingleBook(haruhi),
            BookshelfDisplayItem.SingleBook(snowCountry),
        )
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.JAPAN)

        assertEquals(
            listOf("さ", "漢"),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Title),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分類" },
                indexLocale = BookshelfIndexLocale.Japanese,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            listOf("た", "漢"),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Author),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分類" },
                indexLocale = BookshelfIndexLocale.Japanese,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            listOf("L", "X"),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Title),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun fileNameSort_usesFileNameBucketsAndFallsBackToPositionOnSingleBucket() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)

        val alphaItems = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, title = "魔法石", originalFileName = "alpha_01.epub")),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, title = "密室", originalFileName = "beta_02.epub")),
        )
        assertEquals(
            listOf("A", "B"),
            buildBookshelfFastScrollLabels(
                items = alphaItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.FileName),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )

        // 全数字前缀文件名同落 `#` 桶时应直接退化为位置序号，避免回落到无序的书名首字母桶
        val numberedItems = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, title = "魔法石", originalFileName = "01_Stone.epub")),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, title = "阿兹卡班", originalFileName = "02_Azkaban.epub")),
        )
        assertEquals(
            listOf("1 / 2", "2 / 2"),
            buildBookshelfFastScrollLabels(
                items = numberedItems,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.FileName),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun pinnedItems_receiveDedicatedPinnedLabelBeforeSortedBuckets() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val items = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, title = "Zeta"), isPinned = true),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, title = "Alpha"), isPinned = false),
            BookshelfDisplayItem.SingleBook(sampleBook(3L, title = "Beta"), isPinned = false),
        )

        assertEquals(
            listOf("置顶", "A", "B"),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Title),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
                pinnedLabel = "置顶",
            ),
        )
    }

    @Test
    fun lastReadSort_usesAdaptiveDateBucketsAndMarksUnreadBooks() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val mdFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.US)
        val march = java.time.ZonedDateTime.of(2026, 3, 15, 10, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val january = java.time.ZonedDateTime.of(2026, 1, 20, 10, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

        val items = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, title = "Book 1").copy(lastReadAt = march)),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, title = "Book 2").copy(lastReadAt = january)),
            BookshelfDisplayItem.SingleBook(sampleBook(3L, title = "Book 3").copy(lastReadAt = 0L)),
        )

        assertEquals(
            listOf("2026-03", "2026-01", MISSING_DATE_BUCKET),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.LastRead),
                yearMonthFormatter = ymFormatter,
                monthDayFormatter = mdFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun readingProgressSort_usesTenPercentBuckets() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val items = listOf(
            BookshelfDisplayItem.SingleBook(sampleBook(1L, title = "Done")),
            BookshelfDisplayItem.SingleBook(sampleBook(2L, title = "Mid")),
            BookshelfDisplayItem.SingleBook(sampleBook(3L, title = "Unread")),
        )

        assertEquals(
            listOf("100%", "40%", "0%"),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.ReadingProgress),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                readingProgressByBookId = mapOf(1L to 1.0f, 2L to 0.47f, 3L to 0.0f),
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun soloBookGroups_retainGroupSortBucketsWhileOnlyTrulyUngroupedGetPrefix() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val murakami = sampleBook(1L, title = "挪威的森林", author = "村上春树")
        val higashino1 = sampleBook(2L, title = "白夜行", author = "东野圭吾")
        val higashino2 = sampleBook(3L, title = "嫌疑人X的献身", author = "东野圭吾")
        val anonymous = sampleBook(4L, title = "无名笔记", author = null)

        val items = listOf(
            BookshelfDisplayItem.Group(
                BookGroup(type = BookshelfGroupBy.Author, name = "村上春树", books = listOf(murakami)),
            ),
            BookshelfDisplayItem.Group(
                BookGroup(type = BookshelfGroupBy.Author, name = "东野圭吾", books = listOf(higashino1, higashino2)),
            ),
            BookshelfDisplayItem.SingleBook(anonymous),
        )

        assertEquals(
            listOf("C", "D", "未知作者 · W"),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.Title, BookshelfGroupBy.Author),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未知作者" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun wordCountAndFileSizeSort_emitMonotonicMetricBucketsAndMissingSentinel() {
        val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
        val items = listOf(
            BookshelfDisplayItem.SingleBook(
                sampleBook(1L, title = "Huge").copy(
                    wordCount = 2_450_000L,
                    source = com.dollchestra.aperire.domain.book.BookSource(bookId = 1L, fileSize = 150L * 1024L * 1024L),
                )
            ),
            BookshelfDisplayItem.SingleBook(
                sampleBook(2L, title = "Medium").copy(
                    wordCount = 85_000L,
                    source = com.dollchestra.aperire.domain.book.BookSource(bookId = 2L, fileSize = 4L * 1024L * 1024L),
                )
            ),
            BookshelfDisplayItem.SingleBook(
                sampleBook(3L, title = "Tiny").copy(
                    wordCount = 500L,
                    source = com.dollchestra.aperire.domain.book.BookSource(bookId = 3L, fileSize = 48L * 1024L),
                )
            ),
            BookshelfDisplayItem.SingleBook(
                sampleBook(4L, title = "Missing").copy(
                    wordCount = 0L,
                    source = com.dollchestra.aperire.domain.book.BookSource(bookId = 4L, fileSize = 0L),
                )
            ),
        )

        assertEquals(
            listOf("2M", "80k", "<1k", MISSING_DATE_BUCKET),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.WordCount),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
        assertEquals(
            listOf("100 MB", "4 MB", "<100 KB", MISSING_DATE_BUCKET),
            buildBookshelfFastScrollLabels(
                items = items,
                mode = BookshelfFastScrollMode.Sorted(BookshelfSortBy.FileSize),
                yearMonthFormatter = ymFormatter,
                ungroupedLabelResolver = { "未分组" },
                indexLocale = BookshelfIndexLocale.Pinyin,
                zoneId = ZoneOffset.UTC,
            ),
        )
    }
}
