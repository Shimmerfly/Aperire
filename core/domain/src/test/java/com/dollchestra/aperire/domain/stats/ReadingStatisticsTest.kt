package com.dollchestra.aperire.domain.stats

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ReadingStatisticsTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun timestamp(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun book(
        id: Long,
        title: String = "Book $id",
        author: String? = null,
        illustrator: String? = null,
        series: String? = null,
        seriesPosition: Float? = null,
        createdAt: Long = 1000L
    ) = Book(
        id = id,
        title = title,
        totalChapters = 24,
        author = author,
        illustrator = illustrator,
        series = series,
        seriesPosition = seriesPosition,
        createdAt = createdAt,
        source = BookSource(
            bookId = id,
            localFileUri = "/books/$id.epub",
            fileSize = 1024L,
            format = "epub",
            charset = "UTF-8"
        )
    )

    @Test
    fun `statistics calculate streak, hourly buckets, and weekly bars`() {
        val books = mapOf(1L to book(1), 2L to book(2))
        val now = timestamp(2026, 11, 11, 18, 0)
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 9, 22, 0), timestamp(2026, 11, 9, 22, 40), 0, 2),
            ReadingSession(1L, timestamp(2026, 11, 10, 22, 0), timestamp(2026, 11, 10, 23, 0), 2, 5),
            ReadingSession(2L, timestamp(2026, 11, 11, 7, 0), timestamp(2026, 11, 11, 7, 30), 0, 1)
        )

        val stats = calculateReadingStatistics(
            sessions = sessions,
            booksById = books,
            progressMap = emptyMap(),
            nowMillis = now,
            zone = zone
        )

        assertEquals(30L * 60_000L, stats.todayDurationMs)
        assertEquals(130L * 60_000L, stats.weekDurationMs)
        assertEquals(130L * 60_000L, stats.totalDurationMs)
        assertEquals(3, stats.currentStreakDays)
        assertEquals(3, stats.longestStreakDays)
        assertEquals(2, stats.booksInProgressCount)
        assertEquals(7, stats.weeklyActivityBars.size)
        assertTrue(stats.weeklyActivityBars[2].isToday)
        assertEquals(ReadingTimeOfDay.Night, stats.dominantTimeOfDay)
        assertEquals(1L, stats.rankingsFor(StatsPeriod.All).topBooks.first().book.id)
        assertEquals(2L, stats.rankingsFor(StatsPeriod.Day).topBooks.single().book.id)
        assertEquals(1, stats.todaySessions.size)
        assertEquals(7 * 60, stats.todaySessions.first().startMinute)
        assertEquals(7 * 60 + 30, stats.todaySessions.first().endMinute)
        assertEquals(30, stats.todaySessions.first().durationMinutes)
        assertEquals("07:00", stats.todaySessions.first().startTimeFormatted)
        assertEquals("07:30", stats.todaySessions.first().endTimeFormatted)
    }

    @Test
    fun `manual finished books without sessions count toward completed books in period and all time`() {
        val books = mapOf(1L to book(1), 2L to book(2), 3L to book(3))
        val todayMs = timestamp(2026, 11, 11, 11, 0)
        val lastMonthMs = timestamp(2026, 10, 5, 11, 0)
        val progress = mapOf(
            1L to ReadingProgress(
                bookId = 1L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readProgressPercent = 1f,
                completedAt = todayMs
            ),
            2L to ReadingProgress(
                bookId = 2L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readProgressPercent = 1f,
                completedAt = todayMs
            ),
            3L to ReadingProgress(
                bookId = 3L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readProgressPercent = 1f,
                completedAt = lastMonthMs
            )
        )
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 11, 10, 0), timestamp(2026, 11, 11, 10, 20), 0, 3)
        )

        val stats = calculateReadingStatistics(
            sessions = sessions,
            booksById = books,
            progressMap = progress,
            nowMillis = timestamp(2026, 11, 11, 12, 0),
            zone = zone
        )

        val dayRankings = stats.rankingsFor(StatsPeriod.Day)
        assertEquals(0, dayRankings.booksInProgressCount)
        assertEquals(2, dayRankings.booksCompletedCount)
        assertEquals(listOf(1L, 2L), dayRankings.completedBooks.map { it.book.id })
        assertEquals(0, stats.booksInProgressCount)
        assertEquals(3, stats.booksCompletedCount)
        assertEquals(listOf(1L, 2L, 3L), stats.rankingsFor(StatsPeriod.All).completedBooks.map { it.book.id })
    }

    @Test
    fun `completedAt scopes completion to completion period and prevents historical double counting`() {
        val books = mapOf(1L to book(1, title = "Multi-Day Book"), 2L to book(2, title = "Ongoing Book"))
        val wednesdayMs = timestamp(2026, 11, 11, 21, 0)
        val progress = mapOf(
            1L to ReadingProgress(
                bookId = 1L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readProgressPercent = 1f,
                completedAt = wednesdayMs
            ),
            2L to ReadingProgress(
                bookId = 2L,
                resumeChapterIndex = 5,
                resumeCharOffset = 0,
                resumeProgressPercent = 0.2f,
                readProgressPercent = 0.2f
            )
        )
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 9, 20, 0), timestamp(2026, 11, 9, 20, 30), 0, 5),
            ReadingSession(1L, timestamp(2026, 11, 11, 20, 30), wednesdayMs, 5, 23),
            ReadingSession(1L, timestamp(2026, 11, 13, 9, 0), timestamp(2026, 11, 13, 9, 15), 10, 11),
            ReadingSession(2L, timestamp(2026, 11, 11, 18, 0), timestamp(2026, 11, 11, 18, 25), 0, 5)
        )
        val now = timestamp(2026, 11, 13, 12, 0)
        val corpus = prepareReadingStatisticsCorpus(sessions, books, progress, now, zone)

        val mondayStats = calculateReadingStatistics(corpus, LocalDate.of(2026, 11, 9))
        assertEquals(1, mondayStats.rankingsFor(StatsPeriod.Day).booksInProgressCount)
        assertEquals(0, mondayStats.rankingsFor(StatsPeriod.Day).booksCompletedCount)

        val wednesdayStats = calculateReadingStatistics(corpus, LocalDate.of(2026, 11, 11))
        assertEquals(1, wednesdayStats.rankingsFor(StatsPeriod.Day).booksInProgressCount)
        assertEquals(1, wednesdayStats.rankingsFor(StatsPeriod.Day).booksCompletedCount)
        assertEquals(listOf(1L), wednesdayStats.rankingsFor(StatsPeriod.Day).completedBooks.map { it.book.id })

        val fridayStats = calculateReadingStatistics(corpus, LocalDate.of(2026, 11, 13))
        assertEquals(0, fridayStats.rankingsFor(StatsPeriod.Day).booksInProgressCount)
        assertEquals(0, fridayStats.rankingsFor(StatsPeriod.Day).booksCompletedCount)

        val weekRankings = fridayStats.rankingsFor(StatsPeriod.Week)
        assertEquals(1, weekRankings.booksInProgressCount)
        assertEquals(1, weekRankings.booksCompletedCount)
        assertEquals(listOf(2L), weekRankings.inProgressBooks.map { it.book.id })
        assertEquals(listOf(1L), weekRankings.completedBooks.map { it.book.id })
    }

    @Test
    fun `empty sessions produce zeroed summary`() {
        val now = timestamp(2026, 11, 11, 12, 0)
        val stats = calculateReadingStatistics(emptyList(), emptyMap(), emptyMap(), now, zone)
        assertEquals(0L, stats.totalDurationMs)
        assertEquals(0, stats.currentStreakDays)
        assertEquals(7, stats.weeklyActivityBars.size)
    }

    @Test
    fun `annual heatmap spans calendar year from Jan 1 to today and preserves reading levels`() {
        val books = mapOf(1L to book(1))
        val now = timestamp(2026, 11, 11, 20, 0) // Wednesday
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 10, 20, 0), timestamp(2026, 11, 10, 21, 35), 0, 5),
            ReadingSession(1L, timestamp(2026, 11, 11, 18, 0), timestamp(2026, 11, 11, 18, 20), 5, 6),
        )

        val stats = calculateReadingStatistics(sessions, books, emptyMap(), now, zone)
        val cells = stats.annualHeatmapDays
        val firstDate = LocalDate.ofEpochDay(cells.first().dateEpochDay)
        val lastDate = LocalDate.ofEpochDay(cells.last().dateEpochDay)

        assertEquals(LocalDate.of(2026, 1, 1), firstDate)
        assertEquals(LocalDate.of(2026, 11, 11), lastDate)
        assertEquals(LocalDate.of(2026, 11, 11).dayOfYear, cells.size)
        assertTrue(cells.last().isToday)
        assertEquals(2, cells.last().level)
        assertEquals(4, cells[cells.lastIndex - 1].level)
    }

    @Test
    fun `period rankings filter by period and deduplicate cross-midnight sessions`() {
        val books = mapOf(
            1L to book(1, title = "Today Book"),
            2L to book(2, title = "Week Book"),
            3L to book(3, title = "Month Book"),
            4L to book(4, title = "Calendar Year Book"),
            5L to book(5, title = "Previous Year Book")
        )
        val now = timestamp(2026, 11, 11, 18, 0) // Wednesday
        val sessions = listOf(
            // Cross-midnight session: 2026-11-10 23:40 -> 2026-11-11 00:20 (20m each day, 1 session total in Week)
            ReadingSession(1L, timestamp(2026, 11, 10, 23, 40), timestamp(2026, 11, 11, 0, 20), 0, 1),
            ReadingSession(2L, timestamp(2026, 11, 9, 20, 0), timestamp(2026, 11, 9, 21, 0), 0, 2),
            ReadingSession(3L, timestamp(2026, 11, 2, 10, 0), timestamp(2026, 11, 2, 11, 30), 0, 3),
            ReadingSession(4L, timestamp(2026, 3, 15, 19, 0), timestamp(2026, 3, 15, 21, 0), 0, 4),
            ReadingSession(5L, timestamp(2025, 12, 20, 19, 0), timestamp(2025, 12, 20, 22, 0), 0, 5)
        )

        val stats = calculateReadingStatistics(sessions, books, emptyMap(), now, zone)

        val dayRankings = stats.rankingsFor(StatsPeriod.Day)
        assertEquals(1, dayRankings.booksInProgressCount)
        assertEquals(1L, dayRankings.topBooks.single().book.id)
        assertEquals(20L * 60_000L, dayRankings.topBooks.single().totalDurationMs)
        assertEquals(1, dayRankings.topBooks.single().sessionCount)

        val weekRankings = stats.rankingsFor(StatsPeriod.Week)
        assertEquals(2, weekRankings.booksInProgressCount)
        assertEquals(listOf(2L, 1L), weekRankings.topBooks.map { it.book.id })
        val book1InWeek = weekRankings.topBooks.last()
        assertEquals(40L * 60_000L, book1InWeek.totalDurationMs)
        assertEquals(1, book1InWeek.sessionCount)

        val monthRankings = stats.rankingsFor(StatsPeriod.Month)
        assertEquals(listOf(3L, 2L, 1L), monthRankings.topBooks.map { it.book.id })

        val yearRankings = stats.rankingsFor(StatsPeriod.Year)
        assertEquals(listOf(4L, 3L, 2L, 1L), yearRankings.topBooks.map { it.book.id })

        val allRankings = stats.rankingsFor(StatsPeriod.All)
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), allRankings.topBooks.map { it.book.id })
    }

    @Test
    fun `anchorDate scopes day, week, month, and full calendar year while preserving global metadata`() {
        val books = mapOf(
            1L to book(1, title = "Book 2025"),
            2L to book(2, title = "Book 2026")
        )
        val now = timestamp(2026, 11, 18, 18, 0)
        val sessions = listOf(
            ReadingSession(1L, timestamp(2025, 6, 10, 20, 0), timestamp(2025, 6, 10, 21, 0), 0, 4), // 60m
            ReadingSession(2L, timestamp(2026, 11, 18, 9, 0), timestamp(2026, 11, 18, 9, 30), 0, 2)  // 30m
        )

        val anchor = LocalDate.of(2025, 6, 10)
        val stats = calculateReadingStatistics(sessions, books, emptyMap(), now, zone, anchorDate = anchor)

        assertEquals(anchor.toEpochDay(), stats.anchorEpochDay)
        assertEquals(LocalDate.of(2026, 11, 18).toEpochDay(), stats.todayEpochDay)
        assertEquals(60L * 60_000L, stats.todayDurationMs)
        assertEquals(1, stats.todaySessions.size)
        assertEquals(90L * 60_000L, stats.totalDurationMs)
        assertEquals(365, stats.annualHeatmapDays.size)
        assertEquals(LocalDate.of(2025, 1, 1).toEpochDay(), stats.annualHeatmapDays.first().dateEpochDay)
        assertEquals(LocalDate.of(2025, 12, 31).toEpochDay(), stats.annualHeatmapDays.last().dateEpochDay)
        assertEquals(12, stats.yearTrend.size)
        assertEquals(listOf(1L), stats.rankingsFor(StatsPeriod.Year).topBooks.map { it.book.id })
        assertTrue(anchor.toEpochDay() in stats.activeEpochDays)
        assertTrue(LocalDate.of(2026, 11, 18).toEpochDay() in stats.activeEpochDays)
        assertTrue(202506 in stats.activeYearMonths)
        assertEquals(60L * 60_000L, stats.yearlyDurationsMs[2025])
        assertEquals(30L * 60_000L, stats.yearlyDurationsMs[2026])
    }

    @Test
    fun `period anchor stepping clamps to today and gates forward navigation accurately`() {
        val today = LocalDate.of(2026, 11, 18) // Wednesday
        val mondaySameWeek = LocalDate.of(2026, 11, 16)
        val lastSunday = LocalDate.of(2026, 11, 15)

        assertFalse(canStepStatsForward(today, StatsPeriod.Day, today))
        assertFalse(canStepStatsForward(mondaySameWeek, StatsPeriod.Week, today))
        assertTrue(canStepStatsForward(lastSunday, StatsPeriod.Week, today))
        assertFalse(canStepStatsForward(LocalDate.of(2026, 11, 1), StatsPeriod.Month, today))
        assertTrue(canStepStatsForward(LocalDate.of(2026, 10, 31), StatsPeriod.Month, today))
        assertFalse(canStepStatsForward(LocalDate.of(2026, 1, 1), StatsPeriod.Year, today))
        assertTrue(canStepStatsForward(LocalDate.of(2025, 12, 31), StatsPeriod.Year, today))
        assertFalse(canStepStatsForward(lastSunday, StatsPeriod.All, today))

        assertEquals(LocalDate.of(2026, 11, 17), stepStatsAnchorDate(today, StatsPeriod.Day, -1, today))
        assertEquals(today, stepStatsAnchorDate(today, StatsPeriod.Day, 1, today))
        assertEquals(LocalDate.of(2026, 11, 11), stepStatsAnchorDate(today, StatsPeriod.Week, -1, today))
        assertEquals(LocalDate.of(2026, 10, 18), stepStatsAnchorDate(today, StatsPeriod.Month, -1, today))
        assertEquals(LocalDate.of(2025, 11, 18), stepStatsAnchorDate(today, StatsPeriod.Year, -1, today))
        assertEquals(today, stepStatsAnchorDate(LocalDate.of(2026, 10, 31), StatsPeriod.Month, 1, today))
    }

    @Test
    fun `creator and series rankings aggregate, normalize, deduplicate, and sort accurately`() {
        val books = mapOf(
            1L to book(1, title = "Vol 2", author = " Author A ", illustrator = "Illust X", series = "Series One", seriesPosition = 2f),
            2L to book(2, title = "Vol 1", author = "Author A", illustrator = "Illust Y", series = " Series One ", seriesPosition = 1f),
            3L to book(3, title = "Vol 3 Unread", author = "Author A", illustrator = "Illust X", series = "Series One", seriesPosition = 3f),
            4L to book(4, title = "Standalone", author = "Author B", illustrator = "   ", series = null),
            5L to book(5, title = "Same Creator", author = "Illust X", illustrator = "Illust X", series = "Series Two", seriesPosition = null)
        )
        val progress = mapOf(
            1L to ReadingProgress(bookId = 1L, resumeChapterIndex = 23, resumeCharOffset = 0, resumeProgressPercent = 1f, readProgressPercent = 1f),
            3L to ReadingProgress(bookId = 3L, resumeChapterIndex = 23, resumeCharOffset = 0, resumeProgressPercent = 1f, readProgressPercent = 1f)
        )
        val now = timestamp(2026, 11, 11, 22, 0)
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 11, 10, 0), timestamp(2026, 11, 11, 11, 0), 0, 5), // 60m
            ReadingSession(2L, timestamp(2026, 11, 11, 12, 0), timestamp(2026, 11, 11, 12, 20), 0, 2), // 20m
            ReadingSession(4L, timestamp(2026, 11, 11, 14, 0), timestamp(2026, 11, 11, 14, 50), 0, 4), // 50m
            ReadingSession(5L, timestamp(2026, 11, 11, 16, 0), timestamp(2026, 11, 11, 16, 15), 0, 1) // 15m
        )

        val stats = calculateReadingStatistics(sessions, books, progress, now, zone)
        val rankings = stats.rankingsFor(StatsPeriod.Day)

        // Creators unify authors + illustrators; same person credited in both roles on one book counts once (Illust X: 60m + 15m = 75m)
        assertEquals(listOf("Author A", "Illust X", "Author B", "Illust Y"), rankings.topCreators.map { it.name })
        val authorA = rankings.topCreators[0]
        assertEquals(80L * 60_000L, authorA.totalDurationMs)
        assertEquals(2, authorA.sessionCount)
        assertEquals(3, authorA.libraryBookCount)
        assertEquals(2, authorA.completedBookCount)
        assertEquals(listOf(1L, 2L), authorA.books.map { it.book.id })

        val illustX = rankings.topCreators[1]
        assertEquals(75L * 60_000L, illustX.totalDurationMs)
        assertEquals(2, illustX.sessionCount)
        assertEquals(3, illustX.libraryBookCount)
        assertEquals(2, illustX.completedBookCount)
        assertEquals(listOf(1L, 5L), illustX.books.map { it.book.id })

        // Series: Series One (80m, sorted by seriesPosition ASC: Vol 1 then Vol 2), Series Two (15m)
        assertEquals(listOf("Series One", "Series Two"), rankings.topSeries.map { it.name })
        val seriesOne = rankings.topSeries.first()
        assertEquals(listOf(2L, 1L), seriesOne.books.map { it.book.id })
        assertEquals(3, seriesOne.libraryBookCount)
        assertEquals(2, seriesOne.completedBookCount)
    }

    @Test
    fun `creators split co-authors safely without breaking western commas or katakana dots`() {
        val books = mapOf(
            1L to book(1, title = "Co-work", author = "CoAuthor A / CoAuthor B", illustrator = "CoIllust C、CoIllust D"),
            2L to book(2, title = "Western & Katakana", author = "Tolkien, J.R.R.", illustrator = "アーサー・コナン・ドイル"),
            3L to book(3, title = "Legacy Suffix", author = "久慈マサムネ（著）", illustrator = "Hisasi (イラスト)"),
            4L to book(4, title = "Extra Delimiters", author = "CoAuthor B & CoAuthor E；CoAuthor F", illustrator = "久慈マサムネ")
        )
        val progress = mapOf(
            1L to ReadingProgress(bookId = 1L, resumeChapterIndex = 23, resumeCharOffset = 0, resumeProgressPercent = 1f, readProgressPercent = 1f)
        )
        val now = timestamp(2026, 11, 11, 22, 0)
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 11, 10, 0), timestamp(2026, 11, 11, 10, 40), 0, 2), // 40m
            ReadingSession(2L, timestamp(2026, 11, 11, 11, 0), timestamp(2026, 11, 11, 11, 30), 0, 2), // 30m
            ReadingSession(3L, timestamp(2026, 11, 11, 12, 0), timestamp(2026, 11, 11, 12, 20), 0, 2), // 20m
            ReadingSession(4L, timestamp(2026, 11, 11, 13, 0), timestamp(2026, 11, 11, 13, 10), 0, 1)  // 10m
        )

        val stats = calculateReadingStatistics(sessions, books, progress, now, zone)
        val creatorsByName = stats.rankingsFor(StatsPeriod.Day).topCreators.associateBy { it.name }

        assertEquals(50L * 60_000L, creatorsByName.getValue("CoAuthor B").totalDurationMs)
        assertEquals(2, creatorsByName.getValue("CoAuthor B").libraryBookCount)
        assertEquals(1, creatorsByName.getValue("CoAuthor B").completedBookCount)
        assertEquals(40L * 60_000L, creatorsByName.getValue("CoAuthor A").totalDurationMs)
        assertEquals(40L * 60_000L, creatorsByName.getValue("CoIllust C").totalDurationMs)
        assertEquals(40L * 60_000L, creatorsByName.getValue("CoIllust D").totalDurationMs)
        assertEquals(30L * 60_000L, creatorsByName.getValue("Tolkien, J.R.R.").totalDurationMs)
        assertEquals(30L * 60_000L, creatorsByName.getValue("アーサー・コナン・ドイル").totalDurationMs)
        assertEquals(30L * 60_000L, creatorsByName.getValue("久慈マサムネ").totalDurationMs)
        assertEquals(20L * 60_000L, creatorsByName.getValue("Hisasi").totalDurationMs)
        assertEquals(10L * 60_000L, creatorsByName.getValue("CoAuthor E").totalDurationMs)
        assertEquals(10L * 60_000L, creatorsByName.getValue("CoAuthor F").totalDurationMs)
    }

    @Test
    fun `period rankings preserve full books beyond top ten and distribution slices retain books`() {
        val books = (1L..12L).associateWith { id -> book(id, title = "Book $id") }
        val progress = mapOf(
            1L to ReadingProgress(
                bookId = 1L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readProgressPercent = 1f,
                completedAt = timestamp(2026, 11, 11, 21, 0)
            ),
            12L to ReadingProgress(
                bookId = 12L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readProgressPercent = 1f,
                completedAt = timestamp(2026, 11, 11, 21, 30)
            )
        )
        val categories = (1L..6L).map { id -> Category(id = id, name = "Cat $id", displayOrder = id.toInt()) }
        val categoryBookIds = mapOf(
            1L to setOf(1L, 2L),
            2L to setOf(3L),
            3L to setOf(4L),
            4L to setOf(5L),
            5L to setOf(6L),
            6L to setOf(7L)
        )
        val now = timestamp(2026, 11, 11, 22, 0)
        val sessions = (1L..12L).map { id ->
            val startHour = (id.toInt() - 1) + 8
            val minutes = (13L - id) * 5L
            ReadingSession(
                bookId = id,
                startedAt = timestamp(2026, 11, 11, startHour, 0),
                endedAt = timestamp(2026, 11, 11, startHour, 0) + minutes * 60_000L,
                startChapterIndex = 0,
                endChapterIndex = 1
            )
        }

        val stats = calculateReadingStatistics(
            sessions = sessions,
            booksById = books,
            progressMap = progress,
            nowMillis = now,
            zone = zone,
            categories = categories,
            categoryBookIds = categoryBookIds
        )

        val rankings = stats.rankingsFor(StatsPeriod.Day)
        assertEquals(10, rankings.booksInProgressCount)
        assertEquals(2, rankings.booksCompletedCount)
        assertEquals(12, rankings.allBooks.size)
        assertEquals(10, rankings.topBooks.size)
        assertEquals(listOf(1L, 12L), rankings.completedBooks.map { it.book.id })

        val slices = stats.distributionFor(StatsPeriod.Day).categorySlices
        val cat1 = slices.first { it.key == "cat:1" }
        assertEquals(listOf(1L, 2L), cat1.books.map { it.book.id })
        val otherSlice = slices.first { it.isOtherBucket }
        assertEquals(listOf(5L, 6L, 7L), otherSlice.books.map { it.book.id })
        val fallbackSlice = slices.first { it.isFallbackBucket }
        assertEquals(listOf(8L, 9L, 10L, 11L, 12L), fallbackSlice.books.map { it.book.id })
    }

    @Test
    fun `prepared corpus projects historical anchors identically and resolves latest active day for past year drill-down`() {
        val books = mapOf(
            1L to book(1, title = "Past Year Book"),
            2L to book(2, title = "Current Year Book")
        )
        val now = timestamp(2026, 11, 18, 18, 0)
        val sessions = listOf(
            ReadingSession(1L, timestamp(2025, 3, 5, 20, 0), timestamp(2025, 3, 5, 20, 45), 0, 2),
            ReadingSession(1L, timestamp(2025, 8, 19, 21, 0), timestamp(2025, 8, 19, 22, 0), 2, 5),
            ReadingSession(2L, timestamp(2026, 11, 18, 9, 0), timestamp(2026, 11, 18, 9, 30), 0, 1)
        )

        val corpus = prepareReadingStatisticsCorpus(
            sessions = sessions,
            booksById = books,
            progressMap = emptyMap(),
            nowMillis = now,
            zone = zone
        )
        val pastAnchor = resolveYearDrillDownAnchorDate(
            targetYear = 2025,
            activeEpochDays = corpus.activeEpochDays,
            today = LocalDate.of(2026, 11, 18)
        )
        assertEquals(LocalDate.of(2025, 8, 19), pastAnchor)
        assertEquals(
            LocalDate.of(2026, 11, 18),
            resolveYearDrillDownAnchorDate(2026, corpus.activeEpochDays, LocalDate.of(2026, 11, 18))
        )
        assertEquals(
            LocalDate.of(2024, 12, 31),
            resolveYearDrillDownAnchorDate(2024, corpus.activeEpochDays, LocalDate.of(2026, 11, 18))
        )

        val projected = calculateReadingStatistics(corpus = corpus, anchorDate = pastAnchor)
        val direct = calculateReadingStatistics(sessions, books, emptyMap(), now, zone, anchorDate = pastAnchor)
        assertEquals(direct, projected)
    }
}
