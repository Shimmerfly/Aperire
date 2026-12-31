package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ReadingSession(
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null
)

enum class BloomStage {
    Sprout,
    Bud,
    FullBloom,
    GoldenMilestone
}

enum class ReadingMilestoneKind {
    FirstOpen,
    Completed,
    DeepImmersion
}

enum class ReadingTimeOfDay {
    Dawn,
    Day,
    Dusk,
    Night
}

data class ReadingTimelineNode(
    val book: Book,
    val dateEpochDay: Long,
    val totalDurationMs: Long,
    val sessionCount: Int,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String?,
    val endChapterTitle: String?,
    val firstStartedAt: Long,
    val lastReadAt: Long,
    val progressPercent: Float,
    val bloomStage: BloomStage,
    val milestoneKind: ReadingMilestoneKind?,
    val timeOfDay: ReadingTimeOfDay
)

data class ReadingDayCluster(
    val dateEpochDay: Long,
    val dayStartMillis: Long,
    val totalDurationMs: Long,
    val nodes: List<ReadingTimelineNode>
)

data class BookReadingSessionSummary(
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val timeOfDay: ReadingTimeOfDay
)

data class BookReadingHistorySummary(
    val totalDurationMs: Long = 0L,
    val sessionCount: Int = 0,
    val readingDayCount: Int = 0,
    val firstReadAt: Long? = null,
    val lastReadAt: Long? = null,
    val dominantTimeOfDay: ReadingTimeOfDay? = null,
    val halfHourBucketsMs: List<Long> = emptyList(),
    val maxHalfHourBucketMs: Long = 0L,
    val recentSessions: List<BookReadingSessionSummary> = emptyList()
) {
    val hasTimeSlots: Boolean
        get() = maxHalfHourBucketMs > 0L
}

const val HALF_HOUR_SLOTS_PER_DAY = 48

const val MINUTE_MS = 60_000L
private const val HALF_HOUR_MS = 30L * MINUTE_MS
const val SPROUT_UPPER_MS = 15L * MINUTE_MS
const val BUD_UPPER_MS = 45L * MINUTE_MS
const val DEEP_IMMERSION_MS = 90L * MINUTE_MS
const val COMPLETED_PROGRESS_THRESHOLD = 0.985f
private const val TRAILING_CHAPTER_MAX_RATIO = 0.025f
private const val TRAILING_TAIL_MAX_RATIO = 0.04f
private const val DENSE_BOOK_CHAPTER_THRESHOLD = 30
private const val CHAPTER_END_PROGRESS_THRESHOLD = 0.98f
private const val MAX_SINGLE_SESSION_SPAN_MS = 12L * 60L * MINUTE_MS

/**
 * 剥离卷末零权重或体量极小的非正文附章（如版权页、封底图、极短尾章），返回正文有效终点章索引。
 */
fun resolveEffectiveEndChapterIndex(
    chapters: List<Chapter>,
    chapterByteOffsets: LongArray,
    totalBytes: Long
): Int {
    if (chapters.isEmpty()) return 0
    val lastIdx = chapters.lastIndex
    if (lastIdx == 0 || totalBytes <= 0L || chapterByteOffsets.size <= lastIdx + 1) {
        return lastIdx
    }
    var nonEmptyCount = 0
    for (i in chapters.indices) {
        if (chapterByteOffsets[i + 1] > chapterByteOffsets[i]) nonEmptyCount++
    }
    val avgWeight = totalBytes / nonEmptyCount.coerceAtLeast(1)
    val denseBook = chapters.size > DENSE_BOOK_CHAPTER_THRESHOLD
    var effectiveEnd = lastIdx
    var tailWeight = 0L
    while (effectiveEnd > 0) {
        val weight = (chapterByteOffsets[effectiveEnd + 1] - chapterByteOffsets[effectiveEnd]).coerceAtLeast(0L)
        if (weight == 0L) {
            effectiveEnd--
        } else {
            val chapterRatio = weight.toFloat() / totalBytes.toFloat()
            val nextTailWeight = tailWeight + weight
            val nextTailRatio = nextTailWeight.toFloat() / totalBytes.toFloat()
            val isSignificantlySmaller = !denseBook || weight * 2L <= avgWeight
            if (chapterRatio <= TRAILING_CHAPTER_MAX_RATIO &&
                nextTailRatio <= TRAILING_TAIL_MAX_RATIO &&
                isSignificantlySmaller
            ) {
                tailWeight = nextTailWeight
                effectiveEnd--
            } else {
                break
            }
        }
    }
    return effectiveEnd
}

fun isAtChapterEnd(
    chapterProgress: Float,
    currentPage: Int = 1,
    totalPages: Int = 0
): Boolean {
    if (totalPages > 0 && currentPage >= totalPages) return true
    return chapterProgress >= CHAPTER_END_PROGRESS_THRESHOLD
}

internal data class DaySessionSlice(
    val bookId: Long,
    val epochDay: Long,
    val sliceStartMs: Long,
    val sliceEndMs: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null
) {
    val durationMs: Long get() = (sliceEndMs - sliceStartMs).coerceAtLeast(0L)
}

/**
 * 按本地自然日边界切分并合并同日同书会话，标注阅读时长阶段与里程碑节点。
 */
fun buildReadingTimeline(
    sessions: List<ReadingSession>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    zone: ZoneId
): List<ReadingDayCluster> {
    if (sessions.isEmpty() || booksById.isEmpty()) return emptyList()

    val validSlices = ArrayList<DaySessionSlice>(sessions.size)
    val earliestEpochDayByBook = HashMap<Long, Long>()

    for (session in sessions) {
        if (session.bookId !in booksById) continue
        val slices = sliceSessionByLocalDay(session, zone)
        for (slice in slices) {
            validSlices.add(slice)
            val prevEarliest = earliestEpochDayByBook[slice.bookId]
            if (prevEarliest == null || slice.epochDay < prevEarliest) {
                earliestEpochDayByBook[slice.bookId] = slice.epochDay
            }
        }
    }

    if (validSlices.isEmpty()) return emptyList()

    val latestEpochDayByBook = HashMap<Long, Long>()
    for (slice in validSlices) {
        val prevLatest = latestEpochDayByBook[slice.bookId]
        if (prevLatest == null || slice.epochDay > prevLatest) {
            latestEpochDayByBook[slice.bookId] = slice.epochDay
        }
    }

    val byDay = validSlices.groupBy { it.epochDay }
    val sortedDays = byDay.keys.sortedDescending()

    return sortedDays.map { epochDay ->
        val daySlices = byDay.getValue(epochDay)
        val dayStartMillis = LocalDate.ofEpochDay(epochDay).atStartOfDay(zone).toInstant().toEpochMilli()

        val nodes = daySlices
            .groupBy { it.bookId }
            .mapNotNull { (bookId, bookSlices) ->
                val book = booksById[bookId] ?: return@mapNotNull null
                val ordered = bookSlices.sortedBy { it.sliceStartMs }
                val totalDuration = ordered.sumOf { it.durationMs }
                val firstSlice = ordered.first()
                val lastSlice = ordered.maxBy { it.sliceEndMs }
                val startChapter = firstSlice.startChapterIndex
                val endChapter = lastSlice.endChapterIndex
                val progress = progressMap[bookId]
                val progressPercent = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
                val completedEpochDay = progress?.completedAt
                    ?.takeIf { it > 0L }
                    ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay() }
                    ?: latestEpochDayByBook[bookId]

                val isCompletedMilestone = progressPercent >= COMPLETED_PROGRESS_THRESHOLD &&
                    completedEpochDay == epochDay
                val isFirstOpenMilestone = earliestEpochDayByBook[bookId] == epochDay &&
                    startChapter == 0
                val isDeepImmersion = totalDuration >= DEEP_IMMERSION_MS

                val milestoneKind = when {
                    isCompletedMilestone -> ReadingMilestoneKind.Completed
                    isDeepImmersion -> ReadingMilestoneKind.DeepImmersion
                    isFirstOpenMilestone -> ReadingMilestoneKind.FirstOpen
                    else -> null
                }

                val bloomStage = when {
                    milestoneKind == ReadingMilestoneKind.Completed ||
                        milestoneKind == ReadingMilestoneKind.DeepImmersion -> BloomStage.GoldenMilestone
                    totalDuration >= BUD_UPPER_MS ||
                        milestoneKind == ReadingMilestoneKind.FirstOpen -> BloomStage.FullBloom
                    totalDuration >= SPROUT_UPPER_MS -> BloomStage.Bud
                    else -> BloomStage.Sprout
                }

                val lastHour = Instant.ofEpochMilli(lastSlice.sliceEndMs).atZone(zone).hour

                ReadingTimelineNode(
                    book = book,
                    dateEpochDay = epochDay,
                    totalDurationMs = totalDuration,
                    sessionCount = ordered.size,
                    startChapterIndex = startChapter,
                    endChapterIndex = endChapter,
                    startChapterTitle = firstSlice.startChapterTitle?.takeIf { it.isNotBlank() },
                    endChapterTitle = lastSlice.endChapterTitle?.takeIf { it.isNotBlank() },
                    firstStartedAt = firstSlice.sliceStartMs,
                    lastReadAt = lastSlice.sliceEndMs,
                    progressPercent = progressPercent,
                    bloomStage = bloomStage,
                    milestoneKind = milestoneKind,
                    timeOfDay = resolveTimeOfDay(lastHour)
                )
            }
            .sortedWith(compareByDescending<ReadingTimelineNode> { it.lastReadAt }.thenByDescending { it.book.id })

        ReadingDayCluster(
            dateEpochDay = epochDay,
            dayStartMillis = dayStartMillis,
            totalDurationMs = nodes.sumOf { it.totalDurationMs },
            nodes = nodes
        )
    }.filter { it.nodes.isNotEmpty() }
}

fun resolveTimeOfDay(hourOfDay: Int): ReadingTimeOfDay = when (hourOfDay) {
    in 5..10 -> ReadingTimeOfDay.Dawn
    in 11..16 -> ReadingTimeOfDay.Day
    in 17..20 -> ReadingTimeOfDay.Dusk
    else -> ReadingTimeOfDay.Night
}

/**
 * 聚合单本书全量阅读会话：按本地自然日切分并投影至 48 槽半小时 24h 时段轴，
 * 同时提取阅读天数、主导时段与最近 N 条足迹。
 */
fun buildBookReadingHistorySummary(
    sessions: List<ReadingSession>,
    zone: ZoneId,
    recentLimit: Int = 3
): BookReadingHistorySummary {
    if (sessions.isEmpty()) return BookReadingHistorySummary()

    val buckets = LongArray(HALF_HOUR_SLOTS_PER_DAY)
    val activeDays = HashSet<Long>()
    val validRecent = ArrayList<BookReadingSessionSummary>(sessions.size)

    var totalDurationMs = 0L
    var sessionCount = 0
    var firstReadAt = Long.MAX_VALUE
    var lastReadAt = Long.MIN_VALUE

    for (session in sessions) {
        if (session.endedAt <= session.startedAt) continue
        val cappedStart = maxOf(session.startedAt, session.endedAt - MAX_SINGLE_SESSION_SPAN_MS)
        val durationMs = (session.endedAt - cappedStart).coerceAtLeast(0L)
        if (durationMs <= 0L) continue

        sessionCount++
        totalDurationMs += durationMs
        if (cappedStart < firstReadAt) firstReadAt = cappedStart
        if (session.endedAt > lastReadAt) lastReadAt = session.endedAt

        val midMs = cappedStart + durationMs / 2L
        val midHour = Instant.ofEpochMilli(midMs).atZone(zone).hour
        validRecent.add(
            BookReadingSessionSummary(
                startedAt = cappedStart,
                endedAt = session.endedAt,
                durationMs = durationMs,
                startChapterIndex = session.startChapterIndex,
                endChapterIndex = session.endChapterIndex,
                timeOfDay = resolveTimeOfDay(midHour)
            )
        )

        val slices = sliceSessionByLocalDay(session, zone)
        for (slice in slices) {
            activeDays.add(slice.epochDay)
            val dayStartMs = LocalDate.ofEpochDay(slice.epochDay).atStartOfDay(zone).toInstant().toEpochMilli()
            val relStart = (slice.sliceStartMs - dayStartMs).coerceAtLeast(0L)
            val relEnd = (slice.sliceEndMs - dayStartMs).coerceAtLeast(relStart)
            if (relEnd <= relStart) continue

            val firstSlot = (relStart / HALF_HOUR_MS).toInt().coerceIn(0, HALF_HOUR_SLOTS_PER_DAY - 1)
            val lastSlot = ((relEnd - 1L) / HALF_HOUR_MS).toInt().coerceIn(firstSlot, HALF_HOUR_SLOTS_PER_DAY - 1)
            for (slot in firstSlot..lastSlot) {
                val slotStart = slot * HALF_HOUR_MS
                val slotEnd = if (slot == HALF_HOUR_SLOTS_PER_DAY - 1) {
                    maxOf((slot + 1) * HALF_HOUR_MS, relEnd)
                } else {
                    (slot + 1) * HALF_HOUR_MS
                }
                val overlap = (minOf(relEnd, slotEnd) - maxOf(relStart, slotStart)).coerceAtLeast(0L)
                buckets[slot] += overlap
            }
        }
    }

    if (sessionCount == 0) return BookReadingHistorySummary()

    var maxBucket = 0L
    var dawnMs = 0L
    var dayMs = 0L
    var duskMs = 0L
    var nightMs = 0L
    for (slot in 0 until HALF_HOUR_SLOTS_PER_DAY) {
        val value = buckets[slot]
        if (value > maxBucket) maxBucket = value
        when (resolveTimeOfDay(slot / 2)) {
            ReadingTimeOfDay.Dawn -> dawnMs += value
            ReadingTimeOfDay.Day -> dayMs += value
            ReadingTimeOfDay.Dusk -> duskMs += value
            ReadingTimeOfDay.Night -> nightMs += value
        }
    }

    val dominantTimeOfDay = if (maxBucket <= 0L) {
        null
    } else {
        when (maxOf(dawnMs, dayMs, duskMs, nightMs)) {
            dawnMs -> ReadingTimeOfDay.Dawn
            dayMs -> ReadingTimeOfDay.Day
            duskMs -> ReadingTimeOfDay.Dusk
            else -> ReadingTimeOfDay.Night
        }
    }

    val recent = validRecent
        .sortedByDescending { it.endedAt }
        .take(recentLimit.coerceAtLeast(0))

    return BookReadingHistorySummary(
        totalDurationMs = totalDurationMs,
        sessionCount = sessionCount,
        readingDayCount = activeDays.size,
        firstReadAt = firstReadAt.takeIf { it != Long.MAX_VALUE },
        lastReadAt = lastReadAt.takeIf { it != Long.MIN_VALUE },
        dominantTimeOfDay = dominantTimeOfDay,
        halfHourBucketsMs = buckets.toList(),
        maxHalfHourBucketMs = maxBucket,
        recentSessions = recent
    )
}

/**
 * 将跨越本地午夜的单次会话切分为归属各自然日的片段，并对异常挂起会话施加 12 小时安全上限。
 */
internal fun sliceSessionByLocalDay(
    session: ReadingSession,
    zone: ZoneId
): List<DaySessionSlice> {
    if (session.endedAt <= session.startedAt) return emptyList()
    val cappedStart = maxOf(session.startedAt, session.endedAt - MAX_SINGLE_SESSION_SPAN_MS)
    val end = session.endedAt

    val startDate = Instant.ofEpochMilli(cappedStart).atZone(zone).toLocalDate()
    val endDate = Instant.ofEpochMilli(end - 1L).atZone(zone).toLocalDate()

    if (startDate == endDate) {
        return listOf(
            DaySessionSlice(
                bookId = session.bookId,
                epochDay = startDate.toEpochDay(),
                sliceStartMs = cappedStart,
                sliceEndMs = end,
                startChapterIndex = session.startChapterIndex,
                endChapterIndex = session.endChapterIndex,
                startChapterTitle = session.startChapterTitle,
                endChapterTitle = session.endChapterTitle
            )
        )
    }

    val slices = ArrayList<DaySessionSlice>(2)
    var cursorDate = startDate
    var cursorStartMs = cappedStart
    while (!cursorDate.isAfter(endDate)) {
        val nextDayStartMs = cursorDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val sliceEnd = minOf(end, nextDayStartMs)
        if (sliceEnd > cursorStartMs) {
            val isFirstDay = cursorDate == startDate
            val isLastDay = cursorDate == endDate
            slices.add(
                DaySessionSlice(
                    bookId = session.bookId,
                    epochDay = cursorDate.toEpochDay(),
                    sliceStartMs = cursorStartMs,
                    sliceEndMs = sliceEnd,
                    startChapterIndex = if (isFirstDay) session.startChapterIndex else session.endChapterIndex,
                    endChapterIndex = if (isLastDay) session.endChapterIndex else session.endChapterIndex,
                    startChapterTitle = if (isFirstDay) session.startChapterTitle else session.endChapterTitle,
                    endChapterTitle = session.endChapterTitle
                )
            )
        }
        cursorStartMs = nextDayStartMs
        cursorDate = cursorDate.plusDays(1)
    }
    return slices
}
