package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReadingHistoryTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun timestamp(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun book(id: Long, title: String = "Book $id") = Book(
        id = id,
        title = title,
        totalChapters = 24,
        createdAt = 1000L,
        source = BookSource(
            bookId = id,
            localFileUri = "/books/$id.epub",
            fileSize = 1024L,
            format = "epub",
            charset = "UTF-8"
        )
    )

    @Test
    fun `same-day sessions of same book merge into single node with chapter span`() {
        val books = mapOf(1L to book(1, "Frieren"), 2L to book(2, "Hyouka"))
        val sessions = listOf(
            ReadingSession(
                bookId = 1L,
                startedAt = timestamp(2026, 11, 10, 9, 0),
                endedAt = timestamp(2026, 11, 10, 9, 25),
                startChapterIndex = 2,
                endChapterIndex = 4,
                startChapterTitle = "Prologue",
                endChapterTitle = "Chapter 4"
            ),
            ReadingSession(
                bookId = 1L,
                startedAt = timestamp(2026, 11, 10, 21, 0),
                endedAt = timestamp(2026, 11, 10, 21, 35),
                startChapterIndex = 4,
                endChapterIndex = 8,
                startChapterTitle = "Chapter 4",
                endChapterTitle = "Journey"
            ),
            ReadingSession(
                bookId = 2L,
                startedAt = timestamp(2026, 11, 10, 14, 0),
                endedAt = timestamp(2026, 11, 10, 14, 10),
                startChapterIndex = 1,
                endChapterIndex = 1
            )
        )

        val clusters = buildReadingTimeline(
            sessions = sessions,
            booksById = books,
            progressMap = emptyMap(),
            zone = zone
        )

        assertEquals(1, clusters.size)
        val day = clusters.single()
        assertEquals(70L * 60_000L, day.totalDurationMs)
        assertEquals(2, day.nodes.size)

        val frierenNode = day.nodes.first()
        assertEquals(1L, frierenNode.book.id)
        assertEquals(60L * 60_000L, frierenNode.totalDurationMs)
        assertEquals(2, frierenNode.sessionCount)
        assertEquals(2, frierenNode.startChapterIndex)
        assertEquals(8, frierenNode.endChapterIndex)
        assertEquals("Prologue", frierenNode.startChapterTitle)
        assertEquals("Journey", frierenNode.endChapterTitle)
        assertEquals(BloomStage.FullBloom, frierenNode.bloomStage)
        assertEquals(ReadingTimeOfDay.Night, frierenNode.timeOfDay)

        val hyoukaNode = day.nodes.last()
        assertEquals(BloomStage.Sprout, hyoukaNode.bloomStage)
        assertEquals(ReadingTimeOfDay.Day, hyoukaNode.timeOfDay)
    }

    @Test
    fun `cross-midnight session splits cleanly across adjacent calendar days`() {
        val books = mapOf(1L to book(1))
        val session = ReadingSession(
            bookId = 1L,
            startedAt = timestamp(2026, 11, 10, 23, 30),
            endedAt = timestamp(2026, 11, 11, 0, 20),
            startChapterIndex = 3,
            endChapterIndex = 5
        )

        val clusters = buildReadingTimeline(
            sessions = listOf(session),
            booksById = books,
            progressMap = emptyMap(),
            zone = zone
        )

        assertEquals(2, clusters.size)
        assertEquals(20L * 60_000L, clusters[0].totalDurationMs)
        assertEquals(30L * 60_000L, clusters[1].totalDurationMs)
    }

    @Test
    fun `completed book upgrades latest day node to golden milestone`() {
        val books = mapOf(1L to book(1))
        val progress = mapOf(
            1L to ReadingProgress(
                bookId = 1L,
                resumeChapterIndex = 23,
                resumeCharOffset = 0,
                resumeProgressPercent = 1f,
                readChapterIndex = 23,
                readProgressPercent = 1f
            )
        )
        val sessions = listOf(
            ReadingSession(
                bookId = 1L,
                startedAt = timestamp(2026, 11, 9, 20, 0),
                endedAt = timestamp(2026, 11, 9, 20, 10),
                startChapterIndex = 20,
                endChapterIndex = 22
            ),
            ReadingSession(
                bookId = 1L,
                startedAt = timestamp(2026, 11, 10, 20, 0),
                endedAt = timestamp(2026, 11, 10, 20, 10),
                startChapterIndex = 22,
                endChapterIndex = 23
            )
        )

        val clusters = buildReadingTimeline(sessions, books, progress, zone = zone)
        assertEquals(BloomStage.GoldenMilestone, clusters[0].nodes.single().bloomStage)
        assertEquals(ReadingMilestoneKind.Completed, clusters[0].nodes.single().milestoneKind)
        assertEquals(BloomStage.Sprout, clusters[1].nodes.single().bloomStage)
    }

    @Test
    fun `completedAt anchors completed milestone to completion day even after later reread`() {
        val books = mapOf(1L to book(1))
        val completionMs = timestamp(2026, 11, 9, 20, 30)
        val progress = mapOf(
            1L to ReadingProgress(
                bookId = 1L,
                resumeChapterIndex = 10,
                resumeCharOffset = 0,
                resumeProgressPercent = 0.4f,
                readChapterIndex = 23,
                readProgressPercent = 1f,
                completedAt = completionMs
            )
        )
        val sessions = listOf(
            ReadingSession(1L, timestamp(2026, 11, 9, 20, 0), completionMs, 20, 23),
            ReadingSession(1L, timestamp(2026, 11, 12, 10, 0), timestamp(2026, 11, 12, 10, 10), 10, 10)
        )

        val clusters = buildReadingTimeline(sessions, books, progress, zone = zone)
        assertEquals(null, clusters[0].nodes.single().milestoneKind)
        assertEquals(ReadingMilestoneKind.Completed, clusters[1].nodes.single().milestoneKind)
    }

    @Test
    fun `empty sessions produce empty timeline`() {
        assertTrue(buildReadingTimeline(emptyList(), emptyMap(), emptyMap(), zone = zone).isEmpty())
    }

    @Test
    fun `resolveEffectiveEndChapterIndex peels tiny trailing chapters without cutting dense finale`() {
        val normalBookChapters = (0..10).map { idx ->
            val chars = when (idx) {
                0 -> 0L
                9 -> 180L
                10 -> 80L
                else -> 1200L
            }
            Chapter(bookId = 1L, index = idx, title = "Ch $idx", byteLength = chars.coerceAtLeast(100L), charCount = chars)
        }
        val (normalOffsets, normalTotal) = ReaderSeekMath.calculateOffsets(normalBookChapters)
        assertEquals(8, resolveEffectiveEndChapterIndex(normalBookChapters, normalOffsets, normalTotal))

        val denseNovelChapters = (0..99).map { idx ->
            val chars = if (idx == 99) 200L else 1000L
            Chapter(bookId = 2L, index = idx, title = "Ch $idx", byteLength = chars, charCount = chars)
        }
        val (denseOffsets, denseTotal) = ReaderSeekMath.calculateOffsets(denseNovelChapters)
        assertEquals(98, resolveEffectiveEndChapterIndex(denseNovelChapters, denseOffsets, denseTotal))
    }
}
