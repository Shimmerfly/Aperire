package com.dollchestra.aperire.domain.stats

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD
import com.dollchestra.aperire.domain.library.BUD_UPPER_MS
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.DEEP_IMMERSION_MS
import com.dollchestra.aperire.domain.library.DaySessionSlice
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.SPROUT_UPPER_MS
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.domain.library.resolveTimeOfDay
import com.dollchestra.aperire.domain.library.sliceSessionByLocalDay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class StatsPeriod {
    Day,
    Week,
    Month,
    Year,
    All
}

enum class StatsRankDimension {
    Books,
    Creators,
    Series
}

enum class StatsDistributionDimension {
    Category,
    Subject
}

data class ReadingDistributionSlice(
    val key: String,
    val name: String,
    val durationMs: Long,
    val shareRatio: Float,
    val bookCount: Int,
    val books: List<BookReadingRankItem> = emptyList(),
    val isFallbackBucket: Boolean = false,
    val isOtherBucket: Boolean = false
)

data class PeriodReadingDistribution(
    val categorySlices: List<ReadingDistributionSlice> = emptyList(),
    val subjectSlices: List<ReadingDistributionSlice> = emptyList(),
    val totalDurationMs: Long = 0L,
    val totalBooksCount: Int = 0,
    val categorizedCategoryCount: Int = 0,
    val taggedSubjectCount: Int = 0
) {
    fun slicesFor(dimension: StatsDistributionDimension): List<ReadingDistributionSlice> = when (dimension) {
        StatsDistributionDimension.Category -> categorySlices
        StatsDistributionDimension.Subject -> subjectSlices
    }

    fun activeCountFor(dimension: StatsDistributionDimension): Int = when (dimension) {
        StatsDistributionDimension.Category -> categorizedCategoryCount
        StatsDistributionDimension.Subject -> taggedSubjectCount
    }
}

data class WeeklyActivityBar(
    val dateEpochDay: Long,
    val dayOfWeekIndex: Int,
    val durationMs: Long,
    val normalizedRatio: Float,
    val isToday: Boolean
)

data class HeatmapDayCell(
    val dateEpochDay: Long,
    val durationMs: Long,
    val level: Int,
    val isToday: Boolean
)

data class TrendBarPoint(
    val labelKey: Long,
    val durationMs: Long,
    val normalizedRatio: Float,
    val isCurrent: Boolean
)

data class DayReadingSessionSpan(
    val startMinute: Int,
    val endMinute: Int,
    val durationMinutes: Int,
    val startTimeFormatted: String,
    val endTimeFormatted: String
)

data class BookReadingRankItem(
    val book: Book,
    val totalDurationMs: Long,
    val sessionCount: Int,
    val lastReadAt: Long,
    val progressPercent: Float
)

data class GroupReadingRankItem(
    val key: String,
    val name: String,
    val totalDurationMs: Long,
    val sessionCount: Int,
    val lastReadAt: Long,
    val libraryBookCount: Int,
    val completedBookCount: Int,
    val books: List<BookReadingRankItem>
)

data class PeriodReadingRankings(
    val booksInProgressCount: Int = 0,
    val booksCompletedCount: Int = 0,
    val inProgressBooks: List<BookReadingRankItem> = emptyList(),
    val completedBooks: List<BookReadingRankItem> = emptyList(),
    val allBooks: List<BookReadingRankItem> = emptyList(),
    val topBooks: List<BookReadingRankItem> = emptyList(),
    val topCreators: List<GroupReadingRankItem> = emptyList(),
    val topSeries: List<GroupReadingRankItem> = emptyList()
)

data class ReadingStatisticsSummary(
    val anchorEpochDay: Long = 0L,
    val todayEpochDay: Long = 0L,
    val todayDurationMs: Long = 0L,
    val weekDurationMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val totalSessions: Int = 0,
    val activeDaysCount: Int = 0,
    val dailyAverageMs: Long = 0L,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val booksInProgressCount: Int = 0,
    val booksCompletedCount: Int = 0,
    val weeklyActivityBars: List<WeeklyActivityBar> = emptyList(),
    val annualHeatmapDays: List<HeatmapDayCell> = emptyList(),
    val hourlyDistributionMs: List<Long> = List(HOURS_PER_DAY) { 0L },
    val dominantTimeOfDay: ReadingTimeOfDay = ReadingTimeOfDay.Night,
    val dayTrend: List<TrendBarPoint> = emptyList(),
    val weekTrend: List<TrendBarPoint> = emptyList(),
    val monthTrend: List<TrendBarPoint> = emptyList(),
    val yearTrend: List<TrendBarPoint> = emptyList(),
    val allTrend: List<TrendBarPoint> = emptyList(),
    val periodRankings: Map<StatsPeriod, PeriodReadingRankings> = emptyMap(),
    val periodDistributions: Map<StatsPeriod, PeriodReadingDistribution> = emptyMap(),
    val previousPeriodDurationsMs: Map<StatsPeriod, Long> = emptyMap(),
    val heroSparklines: Map<StatsPeriod, List<Long>> = emptyMap(),
    val todaySessions: List<DayReadingSessionSpan> = emptyList(),
    val activeEpochDays: Set<Long> = emptySet(),
    val activeYearMonths: Set<Int> = emptySet(),
    val dailyDurationsMs: Map<Long, Long> = emptyMap(),
    val yearlyDurationsMs: Map<Int, Long> = emptyMap()
) {
    fun rankingsFor(period: StatsPeriod): PeriodReadingRankings =
        periodRankings[period] ?: PeriodReadingRankings()

    fun distributionFor(period: StatsPeriod): PeriodReadingDistribution =
        periodDistributions[period] ?: PeriodReadingDistribution()
}

private const val DAYS_PER_WEEK = 7
private const val HOURS_PER_DAY = 24
private const val MONTHS_PER_YEAR = 12
private const val TOP_RANKINGS_LIMIT = 10
private const val MAX_DISTRIBUTION_SLICES = 5
private const val FALLBACK_CATEGORY_KEY = "__uncategorized__"
private const val FALLBACK_SUBJECT_KEY = "__no_subject__"
private const val OTHER_SLICE_KEY = "__other__"

fun stepStatsAnchorDate(
    anchorDate: LocalDate,
    period: StatsPeriod,
    delta: Int,
    today: LocalDate
): LocalDate {
    if (delta == 0) return anchorDate.coerceAtMost(today)
    val stepped = when (period) {
        StatsPeriod.Day -> anchorDate.plusDays(delta.toLong())
        StatsPeriod.Week -> anchorDate.plusWeeks(delta.toLong())
        StatsPeriod.Month -> anchorDate.plusMonths(delta.toLong())
        StatsPeriod.Year -> anchorDate.plusYears(delta.toLong())
        StatsPeriod.All -> anchorDate
    }
    return stepped.coerceAtMost(today)
}

fun canStepStatsForward(
    anchorDate: LocalDate,
    period: StatsPeriod,
    today: LocalDate
): Boolean = when (period) {
    StatsPeriod.Day -> anchorDate.isBefore(today)
    StatsPeriod.Week -> {
        val anchorWeekStart = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val todayWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        anchorWeekStart.isBefore(todayWeekStart)
    }
    StatsPeriod.Month -> YearMonth.from(anchorDate).isBefore(YearMonth.from(today))
    StatsPeriod.Year -> anchorDate.year < today.year
    StatsPeriod.All -> false
}

/**
 * 与锚点日期无关的全量统计预处理语料：仅在底层书库、会话或分类变更时构建一次，
 * 翻阅历史周期或跨周期钻取时直接复用，避免重复执行全量会话切片与全局聚合。
 */
class ReadingStatisticsCorpus internal constructor(
    internal val nowMillis: Long,
    internal val zone: ZoneId,
    internal val today: LocalDate,
    internal val todayEpochDay: Long,
    internal val booksById: Map<Long, Book>,
    internal val progressMap: Map<Long, ReadingProgress>,
    internal val validSessions: List<ValidSessionWithSlices>,
    internal val validSessionCount: Int,
    internal val slicesByEpochDay: Map<Long, List<DaySessionSlice>>,
    internal val durationByEpochDay: Map<Long, Long>,
    internal val totalDurationMs: Long,
    internal val activeDaysCount: Int,
    internal val dailyAverageMs: Long,
    internal val currentStreakDays: Int,
    internal val longestStreakDays: Int,
    internal val booksInProgressCount: Int,
    internal val booksCompletedCount: Int,
    internal val completedEpochDayByBook: Map<Long, Long>,
    internal val hourlyDistributionMs: List<Long>,
    internal val dominantTimeOfDay: ReadingTimeOfDay,
    internal val allTrend: List<TrendBarPoint>,
    internal val allRankings: PeriodReadingRankings,
    internal val allDistribution: PeriodReadingDistribution,
    internal val allSparkline: List<Long>,
    internal val activeEpochDays: Set<Long>,
    internal val activeYearMonths: Set<Int>,
    internal val dailyDurationsMs: Map<Long, Long>,
    internal val yearlyDurationsMs: Map<Int, Long>,
    internal val creatorMeta: Map<String, LibraryGroupMeta>,
    internal val seriesMeta: Map<String, LibraryGroupMeta>,
    internal val bookCategoriesMap: Map<Long, List<Pair<String, String>>>
)

private class SessionCorpusBuckets(
    val durationByEpochDay: HashMap<Long, Long>,
    val slicesByEpochDay: HashMap<Long, MutableList<DaySessionSlice>>,
    val hourlyBuckets: LongArray,
    val durationByBook: HashMap<Long, Long>,
    val validSessions: ArrayList<ValidSessionWithSlices>,
    val validSessionCount: Int
)

private fun collectSessionCorpusBuckets(
    sessions: List<ReadingSession>,
    booksById: Map<Long, Book>,
    zone: ZoneId
): SessionCorpusBuckets {
    val durationByEpochDay = HashMap<Long, Long>()
    val slicesByEpochDay = HashMap<Long, MutableList<DaySessionSlice>>()
    val hourlyBuckets = LongArray(HOURS_PER_DAY)
    val durationByBook = HashMap<Long, Long>()
    val validSessions = ArrayList<ValidSessionWithSlices>(sessions.size)
    var validSessionCount = 0

    for (session in sessions) {
        if (session.bookId !in booksById || session.endedAt <= session.startedAt) continue
        validSessionCount++
        val slices = sliceSessionByLocalDay(session, zone)
        if (slices.isEmpty()) continue
        validSessions.add(ValidSessionWithSlices(bookId = session.bookId, slices = slices))
        var sessionAccumulated = 0L
        for (slice in slices) {
            durationByEpochDay[slice.epochDay] = (durationByEpochDay[slice.epochDay] ?: 0L) + slice.durationMs
            slicesByEpochDay.getOrPut(slice.epochDay) { ArrayList() }.add(slice)
            sessionAccumulated += slice.durationMs
            accumulateHourlyBuckets(slice.sliceStartMs, slice.sliceEndMs, zone, hourlyBuckets)
        }
        if (sessionAccumulated > 0L) {
            durationByBook[session.bookId] = (durationByBook[session.bookId] ?: 0L) + sessionAccumulated
        }
    }
    return SessionCorpusBuckets(
        durationByEpochDay = durationByEpochDay,
        slicesByEpochDay = slicesByEpochDay,
        hourlyBuckets = hourlyBuckets,
        durationByBook = durationByBook,
        validSessions = validSessions,
        validSessionCount = validSessionCount
    )
}

private fun buildAllYearTrendAndSparkline(
    durationByEpochDay: Map<Long, Long>,
    yearlyDurationsMs: Map<Int, Long>,
    today: LocalDate
): Pair<List<TrendBarPoint>, List<Long>> {
    val years = if (durationByEpochDay.isEmpty()) {
        listOf(today.year)
    } else {
        val minYear = durationByEpochDay.keys.minOf { LocalDate.ofEpochDay(it).year }
        (minYear..today.year).toList()
    }
    val allYearRaw = years.map { yr -> yr to (yearlyDurationsMs[yr] ?: 0L) }
    val maxAllMs = allYearRaw.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    val allTrend = allYearRaw.map { (yr, ms) ->
        TrendBarPoint(
            labelKey = yr.toLong(),
            durationMs = ms,
            normalizedRatio = if (ms > 0L) (ms.toFloat() / maxAllMs).coerceIn(0.08f, 1f) else 0f,
            isCurrent = yr == today.year
        )
    }
    val currentYearMonth = YearMonth.from(today)
    val allSparkline = if (allTrend.size >= 2) {
        allTrend.map { it.durationMs }
    } else {
        (MONTHS_PER_YEAR - 1 downTo 0).map { offset ->
            val ym = currentYearMonth.minusMonths(offset.toLong())
            sumEpochDayRange(durationByEpochDay, ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay())
        }
    }
    return allTrend to allSparkline
}

fun prepareReadingStatisticsCorpus(
    sessions: List<ReadingSession>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    nowMillis: Long,
    zone: ZoneId,
    categories: List<Category> = emptyList(),
    categoryBookIds: Map<Long, Set<Long>> = emptyMap()
): ReadingStatisticsCorpus {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val todayEpochDay = today.toEpochDay()
    val buckets = collectSessionCorpusBuckets(sessions, booksById, zone)
    val durationByEpochDay = buckets.durationByEpochDay
    val totalDurationMs = durationByEpochDay.values.sum()
    val activeDaysSorted = durationByEpochDay.entries
        .filter { it.value > 0L }
        .map { it.key }
        .sorted()
    val activeEpochDays = activeDaysSorted.toHashSet()
    val activeYearMonths = HashSet<Int>()
    val yearlyDurationsMs = HashMap<Int, Long>()
    for ((epochDay, ms) in durationByEpochDay) {
        if (ms <= 0L) continue
        val date = LocalDate.ofEpochDay(epochDay)
        activeYearMonths.add(date.year * 100 + date.monthValue)
        yearlyDurationsMs[date.year] = (yearlyDurationsMs[date.year] ?: 0L) + ms
    }

    val (currentStreak, longestStreak) = computeStreaks(activeDaysSorted, todayEpochDay)
    val activeDaysCount = activeDaysSorted.size
    val dailyAverageMs = if (activeDaysCount > 0) totalDurationMs / activeDaysCount else 0L
    val (allTrend, allSparkline) = buildAllYearTrendAndSparkline(durationByEpochDay, yearlyDurationsMs, today)
    val completedEpochDayByBook = buildCompletedEpochDayMap(booksById, progressMap, zone)
    val bookCategoriesMap = buildBookCategoriesMap(categories, categoryBookIds)
    val hasLibraryData = booksById.isNotEmpty()
    val creatorMeta = if (hasLibraryData) {
        buildLibraryGroupMeta(booksById, progressMap, ::extractBookCreators)
    } else {
        emptyMap()
    }
    val seriesMeta = if (hasLibraryData) {
        buildLibraryGroupMeta(booksById, progressMap, ::extractBookSeries)
    } else {
        emptyMap()
    }
    val allAggregation = if (hasLibraryData) {
        buildSinglePeriodAggregation(
            validSessions = buckets.validSessions,
            booksById = booksById,
            progressMap = progressMap,
            completedEpochDayByBook = completedEpochDayByBook,
            epochDayRange = Long.MIN_VALUE..Long.MAX_VALUE,
            isAllTime = true,
            creatorMeta = creatorMeta,
            seriesMeta = seriesMeta,
            bookCategoriesMap = bookCategoriesMap
        )
    } else {
        PeriodAggregationResult(PeriodReadingRankings(), PeriodReadingDistribution())
    }

    return ReadingStatisticsCorpus(
        nowMillis = nowMillis,
        zone = zone,
        today = today,
        todayEpochDay = todayEpochDay,
        booksById = booksById,
        progressMap = progressMap,
        validSessions = buckets.validSessions,
        validSessionCount = buckets.validSessionCount,
        slicesByEpochDay = buckets.slicesByEpochDay,
        durationByEpochDay = durationByEpochDay,
        totalDurationMs = totalDurationMs,
        activeDaysCount = activeDaysCount,
        dailyAverageMs = dailyAverageMs,
        currentStreakDays = currentStreak,
        longestStreakDays = longestStreak,
        booksInProgressCount = allAggregation.rankings.booksInProgressCount,
        booksCompletedCount = allAggregation.rankings.booksCompletedCount,
        completedEpochDayByBook = completedEpochDayByBook,
        hourlyDistributionMs = buckets.hourlyBuckets.toList(),
        dominantTimeOfDay = resolveDominantTimeOfDay(buckets.hourlyBuckets),
        allTrend = allTrend,
        allRankings = allAggregation.rankings,
        allDistribution = allAggregation.distribution,
        allSparkline = allSparkline,
        activeEpochDays = activeEpochDays,
        activeYearMonths = activeYearMonths,
        dailyDurationsMs = durationByEpochDay.filterValues { it > 0L },
        yearlyDurationsMs = yearlyDurationsMs,
        creatorMeta = creatorMeta,
        seriesMeta = seriesMeta,
        bookCategoriesMap = bookCategoriesMap
    )
}

fun calculateReadingStatistics(
    corpus: ReadingStatisticsCorpus,
    anchorDate: LocalDate? = null
): ReadingStatisticsSummary {
    val today = corpus.today
    val todayEpochDay = corpus.todayEpochDay
    val effectiveAnchor = (anchorDate ?: today).coerceAtMost(today)
    val anchorEpochDay = effectiveAnchor.toEpochDay()
    val durationByEpochDay = corpus.durationByEpochDay

    val anchorDayDurationMs = durationByEpochDay[anchorEpochDay] ?: 0L
    val anchorDayHourlyBuckets = LongArray(HOURS_PER_DAY)
    val anchorDayRawSlices = corpus.slicesByEpochDay[anchorEpochDay].orEmpty()
    val anchorDayIntervals = ArrayList<Pair<Long, Long>>(anchorDayRawSlices.size)
    for (slice in anchorDayRawSlices) {
        accumulateHourlyBuckets(slice.sliceStartMs, slice.sliceEndMs, corpus.zone, anchorDayHourlyBuckets)
        anchorDayIntervals.add(slice.sliceStartMs to slice.sliceEndMs)
    }

    val weekStart = effectiveAnchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekDays = (0 until DAYS_PER_WEEK).map { offset -> weekStart.plusDays(offset.toLong()) }
    val weekDurations = weekDays.map { date -> durationByEpochDay[date.toEpochDay()] ?: 0L }
    val weekDurationMs = weekDurations.sum()
    val maxWeekDayMs = weekDurations.maxOrNull()?.coerceAtLeast(1L) ?: 1L

    val weeklyActivityBars = weekDays.mapIndexed { index, date ->
        val dayMs = weekDurations[index]
        WeeklyActivityBar(
            dateEpochDay = date.toEpochDay(),
            dayOfWeekIndex = index,
            durationMs = dayMs,
            normalizedRatio = if (dayMs > 0L) (dayMs.toFloat() / maxWeekDayMs).coerceIn(0.14f, 1f) else 0f,
            isToday = date.toEpochDay() == todayEpochDay
        )
    }

    val anchorYear = effectiveAnchor.year
    val yearFirstDay = LocalDate.of(anchorYear, 1, 1)
    val yearLastDay = LocalDate.of(anchorYear, 12, 31)
    val heatmapEndDay = if (anchorYear == today.year) today else yearLastDay
    val heatmapStartEpoch = yearFirstDay.toEpochDay()
    val heatmapEndEpoch = heatmapEndDay.toEpochDay()
    val annualHeatmapDays = (heatmapStartEpoch..heatmapEndEpoch).map { epochDay ->
        val ms = durationByEpochDay[epochDay] ?: 0L
        HeatmapDayCell(
            dateEpochDay = epochDay,
            durationMs = ms,
            level = resolveHeatmapLevel(ms),
            isToday = epochDay == todayEpochDay
        )
    }

    val anchorWeekSunday = weekStart.plusDays((DAYS_PER_WEEK - 1).toLong())
    val weekTrend = weekDays.mapIndexed { index, date ->
        val ms = weekDurations[index]
        TrendBarPoint(
            labelKey = date.toEpochDay(),
            durationMs = ms,
            normalizedRatio = if (ms > 0L) (ms.toFloat() / maxWeekDayMs).coerceIn(0.08f, 1f) else 0f,
            isCurrent = date.toEpochDay() == todayEpochDay
        )
    }

    val anchorYearMonth = YearMonth.from(effectiveAnchor)
    val currentYearMonth = YearMonth.from(today)
    val daysInMonth = anchorYearMonth.lengthOfMonth()
    val monthRaw = (1..daysInMonth).map { dayOfMonth ->
        val date = anchorYearMonth.atDay(dayOfMonth)
        date.toEpochDay() to (durationByEpochDay[date.toEpochDay()] ?: 0L)
    }
    val maxMonthMs = monthRaw.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    val monthTrend = monthRaw.map { (epochDay, ms) ->
        TrendBarPoint(
            labelKey = epochDay,
            durationMs = ms,
            normalizedRatio = if (ms > 0L) (ms.toFloat() / maxMonthMs).coerceIn(0.08f, 1f) else 0f,
            isCurrent = epochDay == todayEpochDay
        )
    }

    val yearRaw = (1..MONTHS_PER_YEAR).map { monthValue ->
        val ym = YearMonth.of(anchorYear, monthValue)
        ym to sumEpochDayRange(durationByEpochDay, ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay())
    }
    val maxYearMonthMs = yearRaw.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    val yearTrend = yearRaw.map { (ym, ms) ->
        TrendBarPoint(
            labelKey = ym.year.toLong() * 100L + ym.monthValue.toLong(),
            durationMs = ms,
            normalizedRatio = if (ms > 0L) (ms.toFloat() / maxYearMonthMs).coerceIn(0.08f, 1f) else 0f,
            isCurrent = ym == currentYearMonth
        )
    }

    val currentHour = Instant.ofEpochMilli(corpus.nowMillis).atZone(corpus.zone).hour
    val maxDayHourMs = anchorDayHourlyBuckets.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val dayTrend = (0 until HOURS_PER_DAY).map { hour ->
        val ms = anchorDayHourlyBuckets[hour]
        TrendBarPoint(
            labelKey = hour.toLong(),
            durationMs = ms,
            normalizedRatio = if (ms > 0L) (ms.toFloat() / maxDayHourMs).coerceIn(0.08f, 1f) else 0f,
            isCurrent = anchorEpochDay == todayEpochDay && hour == currentHour
        )
    }

    val scopedRanges = listOf(
        StatsPeriod.Day to (anchorEpochDay..anchorEpochDay),
        StatsPeriod.Week to (weekStart.toEpochDay()..anchorWeekSunday.toEpochDay()),
        StatsPeriod.Month to (anchorYearMonth.atDay(1).toEpochDay()..anchorYearMonth.atEndOfMonth().toEpochDay()),
        StatsPeriod.Year to (yearFirstDay.toEpochDay()..yearLastDay.toEpochDay())
    )
    val periodRankings = LinkedHashMap<StatsPeriod, PeriodReadingRankings>(StatsPeriod.entries.size)
    val periodDistributions = LinkedHashMap<StatsPeriod, PeriodReadingDistribution>(StatsPeriod.entries.size)
    if (corpus.booksById.isEmpty()) {
        for ((period, _) in scopedRanges) {
            periodRankings[period] = PeriodReadingRankings()
            periodDistributions[period] = PeriodReadingDistribution()
        }
    } else {
        for ((period, range) in scopedRanges) {
            val result = buildSinglePeriodAggregation(
                validSessions = corpus.validSessions,
                booksById = corpus.booksById,
                progressMap = corpus.progressMap,
                completedEpochDayByBook = corpus.completedEpochDayByBook,
                epochDayRange = range,
                isAllTime = false,
                creatorMeta = corpus.creatorMeta,
                seriesMeta = corpus.seriesMeta,
                bookCategoriesMap = corpus.bookCategoriesMap
            )
            periodRankings[period] = result.rankings
            periodDistributions[period] = result.distribution
        }
    }
    periodRankings[StatsPeriod.All] = corpus.allRankings
    periodDistributions[StatsPeriod.All] = corpus.allDistribution

    val prevWeekStart = weekStart.minusWeeks(1)
    val prevMonth = anchorYearMonth.minusMonths(1)
    val previousPeriodDurationsMs = mapOf(
        StatsPeriod.Day to (durationByEpochDay[anchorEpochDay - 1L] ?: 0L),
        StatsPeriod.Week to sumEpochDayRange(
            durationByEpochDay,
            prevWeekStart.toEpochDay(),
            weekStart.minusDays(1).toEpochDay()
        ),
        StatsPeriod.Month to sumEpochDayRange(
            durationByEpochDay,
            prevMonth.atDay(1).toEpochDay(),
            prevMonth.atEndOfMonth().toEpochDay()
        ),
        StatsPeriod.Year to sumEpochDayRange(
            durationByEpochDay,
            LocalDate.of(anchorYear - 1, 1, 1).toEpochDay(),
            LocalDate.of(anchorYear - 1, 12, 31).toEpochDay()
        )
    )

    val currentYmKey = currentYearMonth.year.toLong() * 100L + currentYearMonth.monthValue.toLong()
    val heroSparklines = mapOf(
        StatsPeriod.Day to (DAYS_PER_WEEK - 1 downTo 0).map { offset ->
            durationByEpochDay[effectiveAnchor.minusDays(offset.toLong()).toEpochDay()] ?: 0L
        },
        StatsPeriod.Week to weekTrend.filter { it.labelKey <= todayEpochDay }.ifEmpty { weekTrend }.map { it.durationMs },
        StatsPeriod.Month to monthTrend.filter { it.labelKey <= todayEpochDay }.ifEmpty { monthTrend }.map { it.durationMs },
        StatsPeriod.Year to yearTrend.filter { it.labelKey <= currentYmKey }.ifEmpty { yearTrend }.map { it.durationMs },
        StatsPeriod.All to corpus.allSparkline
    )

    val anchorDaySessions = buildTodayReadingSessions(anchorDayIntervals, corpus.zone)

    return ReadingStatisticsSummary(
        anchorEpochDay = anchorEpochDay,
        todayEpochDay = todayEpochDay,
        todayDurationMs = anchorDayDurationMs,
        weekDurationMs = weekDurationMs,
        totalDurationMs = corpus.totalDurationMs,
        totalSessions = corpus.validSessionCount,
        activeDaysCount = corpus.activeDaysCount,
        dailyAverageMs = corpus.dailyAverageMs,
        currentStreakDays = corpus.currentStreakDays,
        longestStreakDays = corpus.longestStreakDays,
        booksInProgressCount = corpus.booksInProgressCount,
        booksCompletedCount = corpus.booksCompletedCount,
        weeklyActivityBars = weeklyActivityBars,
        annualHeatmapDays = annualHeatmapDays,
        hourlyDistributionMs = corpus.hourlyDistributionMs,
        dominantTimeOfDay = corpus.dominantTimeOfDay,
        dayTrend = dayTrend,
        weekTrend = weekTrend,
        monthTrend = monthTrend,
        yearTrend = yearTrend,
        allTrend = corpus.allTrend,
        periodRankings = periodRankings,
        periodDistributions = periodDistributions,
        previousPeriodDurationsMs = previousPeriodDurationsMs,
        heroSparklines = heroSparklines,
        todaySessions = anchorDaySessions,
        activeEpochDays = corpus.activeEpochDays,
        activeYearMonths = corpus.activeYearMonths,
        dailyDurationsMs = corpus.dailyDurationsMs,
        yearlyDurationsMs = corpus.yearlyDurationsMs
    )
}

/**
 * 聚合计算多维阅读统计摘要；[anchorDate] 决定日/周/月/自然年各维度的趋势与排行窗口，全局统计与连续阅读仍以 [nowMillis] 为准。
 */
fun calculateReadingStatistics(
    sessions: List<ReadingSession>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    nowMillis: Long,
    zone: ZoneId,
    anchorDate: LocalDate? = null,
    categories: List<Category> = emptyList(),
    categoryBookIds: Map<Long, Set<Long>> = emptyMap()
): ReadingStatisticsSummary {
    val corpus = prepareReadingStatisticsCorpus(
        sessions = sessions,
        booksById = booksById,
        progressMap = progressMap,
        nowMillis = nowMillis,
        zone = zone,
        categories = categories,
        categoryBookIds = categoryBookIds
    )
    return calculateReadingStatistics(corpus = corpus, anchorDate = anchorDate)
}

fun resolveYearDrillDownAnchorDate(
    targetYear: Int,
    activeEpochDays: Set<Long>,
    today: LocalDate
): LocalDate {
    if (targetYear >= today.year) return today
    val startEpoch = LocalDate.of(targetYear, 1, 1).toEpochDay()
    val endEpoch = LocalDate.of(targetYear, 12, 31).toEpochDay()
    val latestActive = activeEpochDays.asSequence()
        .filter { it in startEpoch..endEpoch }
        .maxOrNull()
    return if (latestActive != null) LocalDate.ofEpochDay(latestActive) else LocalDate.of(targetYear, 12, 31)
}

internal data class ValidSessionWithSlices(
    val bookId: Long,
    val slices: List<DaySessionSlice>
)

internal data class LibraryGroupMeta(
    val libraryBookCount: Int,
    val completedBookCount: Int
)

private val BOOK_RANK_COMPARATOR: Comparator<BookReadingRankItem> =
    compareByDescending<BookReadingRankItem> { it.totalDurationMs }
        .thenByDescending { it.sessionCount }
        .thenByDescending { it.lastReadAt }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.book.title }

private val GROUP_RANK_COMPARATOR: Comparator<GroupReadingRankItem> =
    compareByDescending<GroupReadingRankItem> { it.totalDurationMs }
        .thenByDescending { it.sessionCount }
        .thenByDescending { it.lastReadAt }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }

private val SERIES_BOOK_COMPARATOR: Comparator<BookReadingRankItem> =
    compareBy<BookReadingRankItem, Float?>(nullsLast()) { it.book.seriesPosition }
        .thenByDescending { it.totalDurationMs }
        .thenBy { it.book.createdAt }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.book.title }

private val CREATOR_SPLIT_REGEX = Regex("""\s*(?:/|／|、|，|;|；|\s+&\s+)\s*""")
private val MULTI_WHITESPACE_REGEX = Regex("""\s+""")
private val CREATOR_ROLE_SUFFIX_REGEX = Regex(
    """\s*(?:\((aut|author|著|著者|作者|文|原作|原著|story|writer|ill|art|illustrator|插画|插图|绘|イラスト|画|絵)\)|（(aut|author|著|著者|作者|文|原作|原著|story|writer|ill|art|illustrator|插画|插图|绘|イラスト|画|絵)）|\[(aut|author|著|著者|作者|文|原作|原著|story|writer|ill|art|illustrator|插画|插图|绘|イラスト|画|絵)]|【(aut|author|著|著者|作者|文|原作|原著|story|writer|ill|art|illustrator|插画|插图|绘|イラスト|画|絵)】)\s*$""",
    RegexOption.IGNORE_CASE
)

private val SUBJECT_SPLIT_REGEX = Regex("""\s*[,，、;；/|｜]\s*""")

private data class PeriodAggregationResult(
    val rankings: PeriodReadingRankings,
    val distribution: PeriodReadingDistribution
)

private data class MutableDistributionBucket(
    val key: String,
    val name: String,
    var durationMs: Long = 0L,
    val bookItems: LinkedHashMap<Long, BookReadingRankItem> = LinkedHashMap()
)

private data class DistributionBuildResult(
    val slices: List<ReadingDistributionSlice>,
    val activeNamedCount: Int
)

private fun sumEpochDayRange(
    durationByEpochDay: Map<Long, Long>,
    startEpoch: Long,
    endEpoch: Long
): Long {
    var sum = 0L
    for (day in startEpoch..endEpoch) {
        sum += durationByEpochDay[day] ?: 0L
    }
    return sum
}

private fun buildBookCategoriesMap(
    categories: List<Category>,
    categoryBookIds: Map<Long, Set<Long>>
): Map<Long, List<Pair<String, String>>> {
    if (categories.isEmpty() || categoryBookIds.isEmpty()) return emptyMap()
    val result = HashMap<Long, MutableList<Pair<String, String>>>()
    for (category in categories) {
        val bookIds = categoryBookIds[category.id] ?: continue
        val key = "cat:${category.id}"
        for (bookId in bookIds) {
            result.getOrPut(bookId) { ArrayList() }.add(key to category.name)
        }
    }
    return result
}

private fun extractBookSubjectPairs(book: Book): List<Pair<String, String>> {
    val raw = book.subjects?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    val seenLower = HashSet<String>()
    val result = ArrayList<Pair<String, String>>()
    for (part in raw.split(SUBJECT_SPLIT_REGEX)) {
        val cleaned = part.trim()
        if (cleaned.isNotEmpty() && seenLower.add(cleaned.lowercase(Locale.ROOT))) {
            result.add("sub:${cleaned.lowercase(Locale.ROOT)}" to cleaned)
        }
    }
    return result
}

private fun buildCompletedEpochDayMap(
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    zone: ZoneId
): Map<Long, Long> {
    if (booksById.isEmpty() || progressMap.isEmpty()) return emptyMap()
    val result = HashMap<Long, Long>()
    for ((bookId, progress) in progressMap) {
        if (bookId !in booksById) continue
        if (progress.readProgressPercent < COMPLETED_PROGRESS_THRESHOLD) continue
        val completedAt = progress.completedAt?.takeIf { it > 0L } ?: continue
        result[bookId] = Instant.ofEpochMilli(completedAt).atZone(zone).toLocalDate().toEpochDay()
    }
    return result
}

private fun collectPeriodBookItems(
    validSessions: List<ValidSessionWithSlices>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    epochDayRange: LongRange
): List<BookReadingRankItem> {
    val durationByBook = HashMap<Long, Long>()
    val sessionCountByBook = HashMap<Long, Int>()
    val lastReadByBook = HashMap<Long, Long>()

    for (vs in validSessions) {
        var periodDuration = 0L
        var periodLastRead = 0L
        for (slice in vs.slices) {
            if (slice.epochDay in epochDayRange) {
                periodDuration += slice.durationMs
                if (slice.sliceEndMs > periodLastRead) {
                    periodLastRead = slice.sliceEndMs
                }
            }
        }
        if (periodDuration > 0L) {
            durationByBook[vs.bookId] = (durationByBook[vs.bookId] ?: 0L) + periodDuration
            sessionCountByBook[vs.bookId] = (sessionCountByBook[vs.bookId] ?: 0) + 1
            val prevLast = lastReadByBook[vs.bookId] ?: 0L
            if (periodLastRead > prevLast) {
                lastReadByBook[vs.bookId] = periodLastRead
            }
        }
    }

    if (durationByBook.isEmpty()) return emptyList()
    return durationByBook.entries
        .mapNotNull { (bookId, duration) ->
            val book = booksById[bookId] ?: return@mapNotNull null
            BookReadingRankItem(
                book = book,
                totalDurationMs = duration,
                sessionCount = sessionCountByBook[bookId] ?: 1,
                lastReadAt = lastReadByBook[bookId] ?: book.lastReadAt,
                progressPercent = (progressMap[bookId]?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
            )
        }
        .sortedWith(BOOK_RANK_COMPARATOR)
}

private fun buildPeriodCompletedBooks(
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    completedEpochDayByBook: Map<Long, Long>,
    itemByBookId: Map<Long, BookReadingRankItem>,
    epochDayRange: LongRange,
    isAllTime: Boolean
): List<BookReadingRankItem> {
    val completedBooks = ArrayList<BookReadingRankItem>()
    for ((bookId, book) in booksById) {
        val progress = progressMap[bookId] ?: continue
        if (progress.readProgressPercent < COMPLETED_PROGRESS_THRESHOLD) continue
        val completedDay = completedEpochDayByBook[bookId]
        val matchesPeriod = isAllTime || (completedDay != null && completedDay in epochDayRange)
        if (!matchesPeriod) continue
        completedBooks.add(
            itemByBookId[bookId] ?: BookReadingRankItem(
                book = book,
                totalDurationMs = 0L,
                sessionCount = 0,
                lastReadAt = maxOf(book.lastReadAt, progress.completedAt ?: 0L, progress.updatedAt),
                progressPercent = progress.readProgressPercent.coerceIn(0f, 1f)
            )
        )
    }
    completedBooks.sortWith(BOOK_RANK_COMPARATOR)
    return completedBooks
}

private fun buildPeriodInProgressBooks(
    allBookItems: List<BookReadingRankItem>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    completedEpochDayByBook: Map<Long, Long>,
    itemByBookId: Map<Long, BookReadingRankItem>,
    periodEndEpochDay: Long,
    isAllTime: Boolean
): List<BookReadingRankItem> {
    if (!isAllTime) {
        return allBookItems.filter { item ->
            val bookId = item.book.id
            val isCompletedNow = (progressMap[bookId]?.readProgressPercent ?: 0f) >= COMPLETED_PROGRESS_THRESHOLD
            if (!isCompletedNow) {
                true
            } else {
                val completedDay = completedEpochDayByBook[bookId]
                completedDay != null && completedDay > periodEndEpochDay
            }
        }
    }
    return booksById.values
        .mapNotNull { book ->
            val progress = progressMap[book.id]
            val hasSessionOnly = progress == null && book.id in itemByBookId
            val isReading = book.resolveReadingStatus(progress) == BookshelfReadingStatusFilter.Reading
            if (!isReading && !hasSessionOnly) {
                return@mapNotNull null
            }
            itemByBookId[book.id] ?: BookReadingRankItem(
                book = book,
                totalDurationMs = 0L,
                sessionCount = 0,
                lastReadAt = maxOf(book.lastReadAt, progress?.updatedAt ?: 0L),
                progressPercent = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
            )
        }
        .sortedWith(BOOK_RANK_COMPARATOR)
}

private fun buildSinglePeriodAggregation(
    validSessions: List<ValidSessionWithSlices>,
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    completedEpochDayByBook: Map<Long, Long>,
    epochDayRange: LongRange,
    isAllTime: Boolean,
    creatorMeta: Map<String, LibraryGroupMeta>,
    seriesMeta: Map<String, LibraryGroupMeta>,
    bookCategoriesMap: Map<Long, List<Pair<String, String>>>
): PeriodAggregationResult {
    val allBookItems = collectPeriodBookItems(validSessions, booksById, progressMap, epochDayRange)
    val itemByBookId = allBookItems.associateBy { it.book.id }
    val completedBooks = buildPeriodCompletedBooks(
        booksById = booksById,
        progressMap = progressMap,
        completedEpochDayByBook = completedEpochDayByBook,
        itemByBookId = itemByBookId,
        epochDayRange = epochDayRange,
        isAllTime = isAllTime
    )
    val inProgressBooks = buildPeriodInProgressBooks(
        allBookItems = allBookItems,
        booksById = booksById,
        progressMap = progressMap,
        completedEpochDayByBook = completedEpochDayByBook,
        itemByBookId = itemByBookId,
        periodEndEpochDay = epochDayRange.last,
        isAllTime = isAllTime
    )

    if (allBookItems.isEmpty() && completedBooks.isEmpty() && inProgressBooks.isEmpty()) {
        return PeriodAggregationResult(
            rankings = PeriodReadingRankings(),
            distribution = PeriodReadingDistribution()
        )
    }

    val totalPeriodDuration = allBookItems.sumOf { it.totalDurationMs }
    val categoryResult = buildDistributionSlices(allBookItems, FALLBACK_CATEGORY_KEY) { book ->
        bookCategoriesMap[book.id].orEmpty()
    }
    val subjectResult = buildDistributionSlices(allBookItems, FALLBACK_SUBJECT_KEY, ::extractBookSubjectPairs)

    return PeriodAggregationResult(
        rankings = PeriodReadingRankings(
            booksInProgressCount = inProgressBooks.size,
            booksCompletedCount = completedBooks.size,
            inProgressBooks = inProgressBooks,
            completedBooks = completedBooks,
            allBooks = allBookItems,
            topBooks = allBookItems.take(TOP_RANKINGS_LIMIT),
            topCreators = buildGroupRankings(
                allBookItems = allBookItems,
                keyPrefix = "creator",
                metaMap = creatorMeta,
                sortSeriesOrder = false,
                keysSelector = ::extractBookCreators
            ),
            topSeries = buildGroupRankings(
                allBookItems = allBookItems,
                keyPrefix = "series",
                metaMap = seriesMeta,
                sortSeriesOrder = true,
                keysSelector = ::extractBookSeries
            )
        ),
        distribution = PeriodReadingDistribution(
            categorySlices = categoryResult.slices,
            subjectSlices = subjectResult.slices,
            totalDurationMs = totalPeriodDuration,
            totalBooksCount = allBookItems.size,
            categorizedCategoryCount = categoryResult.activeNamedCount,
            taggedSubjectCount = subjectResult.activeNamedCount
        )
    )
}

private fun buildDistributionSlices(
    allBookItems: List<BookReadingRankItem>,
    fallbackKey: String,
    labelsSelector: (Book) -> List<Pair<String, String>>
): DistributionBuildResult {
    if (allBookItems.isEmpty()) return DistributionBuildResult(emptyList(), 0)

    val namedBuckets = LinkedHashMap<String, MutableDistributionBucket>()
    var fallbackDurationMs = 0L
    val fallbackBooks = LinkedHashMap<Long, BookReadingRankItem>()
    var totalDurationMs = 0L

    for (item in allBookItems) {
        val duration = item.totalDurationMs
        if (duration <= 0L) continue
        totalDurationMs += duration

        val labels = labelsSelector(item.book)
        if (labels.isEmpty()) {
            fallbackDurationMs += duration
            fallbackBooks.putIfAbsent(item.book.id, item)
        } else {
            val count = labels.size
            val baseShare = duration / count
            val remainder = duration % count
            labels.forEachIndexed { idx, (key, name) ->
                val share = baseShare + if (idx.toLong() < remainder) 1L else 0L
                val bucket = namedBuckets.getOrPut(key) { MutableDistributionBucket(key = key, name = name) }
                bucket.durationMs += share
                bucket.bookItems.putIfAbsent(item.book.id, item)
            }
        }
    }

    if (totalDurationMs <= 0L) return DistributionBuildResult(emptyList(), 0)

    val sortedNamed = namedBuckets.values
        .filter { it.durationMs > 0L }
        .sortedWith(
            compareByDescending<MutableDistributionBucket> { it.durationMs }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )

    val hasFallback = fallbackDurationMs > 0L
    val totalDistinctSlices = sortedNamed.size + if (hasFallback) 1 else 0
    val finalSlices = ArrayList<ReadingDistributionSlice>()

    if (totalDistinctSlices <= MAX_DISTRIBUTION_SLICES) {
        for (bucket in sortedNamed) {
            finalSlices.add(
                ReadingDistributionSlice(
                    key = bucket.key,
                    name = bucket.name,
                    durationMs = bucket.durationMs,
                    shareRatio = bucket.durationMs.toFloat() / totalDurationMs.toFloat(),
                    bookCount = bucket.bookItems.size,
                    books = bucket.bookItems.values.toList()
                )
            )
        }
    } else {
        val maxNamed = if (hasFallback) MAX_DISTRIBUTION_SLICES - 2 else MAX_DISTRIBUTION_SLICES - 1
        for (bucket in sortedNamed.take(maxNamed)) {
            finalSlices.add(
                ReadingDistributionSlice(
                    key = bucket.key,
                    name = bucket.name,
                    durationMs = bucket.durationMs,
                    shareRatio = bucket.durationMs.toFloat() / totalDurationMs.toFloat(),
                    bookCount = bucket.bookItems.size,
                    books = bucket.bookItems.values.toList()
                )
            )
        }
        val tail = sortedNamed.drop(maxNamed)
        val otherDuration = tail.sumOf { it.durationMs }
        val otherBooksMap = LinkedHashMap<Long, BookReadingRankItem>()
        for (bucket in tail) {
            for ((bookId, item) in bucket.bookItems) {
                otherBooksMap.putIfAbsent(bookId, item)
            }
        }
        if (otherDuration > 0L) {
            val sortedOtherBooks = otherBooksMap.values.sortedWith(BOOK_RANK_COMPARATOR)
            finalSlices.add(
                ReadingDistributionSlice(
                    key = OTHER_SLICE_KEY,
                    name = "",
                    durationMs = otherDuration,
                    shareRatio = otherDuration.toFloat() / totalDurationMs.toFloat(),
                    bookCount = sortedOtherBooks.size,
                    books = sortedOtherBooks,
                    isOtherBucket = true
                )
            )
        }
    }

    if (hasFallback) {
        finalSlices.add(
            ReadingDistributionSlice(
                key = fallbackKey,
                name = "",
                durationMs = fallbackDurationMs,
                shareRatio = fallbackDurationMs.toFloat() / totalDurationMs.toFloat(),
                bookCount = fallbackBooks.size,
                books = fallbackBooks.values.toList(),
                isFallbackBucket = true
            )
        )
    }

    return DistributionBuildResult(
        slices = finalSlices,
        activeNamedCount = sortedNamed.size
    )
}

internal fun extractBookCreators(book: Book): List<String> {
    val seen = LinkedHashSet<String>()
    collectSplitCreators(book.author, seen)
    collectSplitCreators(book.illustrator, seen)
    return if (seen.isEmpty()) emptyList() else seen.toList()
}

private fun collectSplitCreators(raw: String?, destination: MutableSet<String>) {
    if (raw.isNullOrBlank()) return
    for (part in raw.split(CREATOR_SPLIT_REGEX)) {
        val stripped = CREATOR_ROLE_SUFFIX_REGEX.replace(part.trim(), "").trim()
        val normalized = stripped.replace(MULTI_WHITESPACE_REGEX, " ").trim()
        if (normalized.isNotEmpty()) {
            destination.add(normalized)
        }
    }
}

private fun extractBookSeries(book: Book): List<String> {
    val series = book.series?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    return listOf(series)
}

private fun buildLibraryGroupMeta(
    booksById: Map<Long, Book>,
    progressMap: Map<Long, ReadingProgress>,
    keysSelector: (Book) -> List<String>
): Map<String, LibraryGroupMeta> {
    val counts = HashMap<String, Int>()
    val completed = HashMap<String, Int>()
    for (book in booksById.values) {
        val keys = keysSelector(book)
        if (keys.isEmpty()) continue
        val isCompleted = (progressMap[book.id]?.readProgressPercent ?: 0f) >= COMPLETED_PROGRESS_THRESHOLD
        for (name in keys) {
            counts[name] = (counts[name] ?: 0) + 1
            if (isCompleted) {
                completed[name] = (completed[name] ?: 0) + 1
            }
        }
    }
    return counts.mapValues { (name, total) ->
        LibraryGroupMeta(
            libraryBookCount = total,
            completedBookCount = completed[name] ?: 0
        )
    }
}

private fun buildGroupRankings(
    allBookItems: List<BookReadingRankItem>,
    keyPrefix: String,
    metaMap: Map<String, LibraryGroupMeta>,
    sortSeriesOrder: Boolean,
    keysSelector: (Book) -> List<String>
): List<GroupReadingRankItem> {
    val grouped = LinkedHashMap<String, MutableList<BookReadingRankItem>>()
    for (item in allBookItems) {
        for (name in keysSelector(item.book)) {
            grouped.getOrPut(name) { ArrayList() }.add(item)
        }
    }
    if (grouped.isEmpty()) return emptyList()

    return grouped.entries
        .map { (name, items) ->
            val sortedBooks = if (sortSeriesOrder) items.sortedWith(SERIES_BOOK_COMPARATOR) else items
            var totalDuration = 0L
            var totalSessions = 0
            var maxLastRead = 0L
            for (item in items) {
                totalDuration += item.totalDurationMs
                totalSessions += item.sessionCount
                if (item.lastReadAt > maxLastRead) maxLastRead = item.lastReadAt
            }
            val meta = metaMap[name]
            GroupReadingRankItem(
                key = "$keyPrefix:$name",
                name = name,
                totalDurationMs = totalDuration,
                sessionCount = totalSessions,
                lastReadAt = maxLastRead,
                libraryBookCount = meta?.libraryBookCount ?: items.size,
                completedBookCount = meta?.completedBookCount
                    ?: items.count { it.progressPercent >= COMPLETED_PROGRESS_THRESHOLD },
                books = sortedBooks
            )
        }
        .sortedWith(GROUP_RANK_COMPARATOR)
        .take(TOP_RANKINGS_LIMIT)
}

private const val SESSION_MERGE_GAP_MS = 2L * 60_000L

private fun buildTodayReadingSessions(
    slices: List<Pair<Long, Long>>,
    zone: ZoneId
): List<DayReadingSessionSpan> {
    if (slices.isEmpty()) return emptyList()
    val sorted = slices.sortedBy { it.first }
    val merged = mutableListOf<Pair<Long, Long>>()
    for (slice in sorted) {
        if (merged.isEmpty()) {
            merged.add(slice)
        } else {
            val last = merged.last()
            if (slice.first <= last.second + SESSION_MERGE_GAP_MS) {
                merged[merged.size - 1] = last.first to maxOf(last.second, slice.second)
            } else {
                merged.add(slice)
            }
        }
    }

    return merged.map { (startMs, endMs) ->
        val startLocal = Instant.ofEpochMilli(startMs).atZone(zone).toLocalTime()
        val endLocal = Instant.ofEpochMilli(endMs).atZone(zone).toLocalTime()
        val startMin = (startLocal.hour * 60 + startLocal.minute).coerceIn(0, 1439)
        var endMin = (endLocal.hour * 60 + endLocal.minute).coerceIn(0, 1440)
        if (endMin <= startMin) {
            endMin = (startMin + 1).coerceAtMost(1440)
        }
        val durationMinutes = ((endMs - startMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
        DayReadingSessionSpan(
            startMinute = startMin,
            endMinute = endMin,
            durationMinutes = durationMinutes,
            startTimeFormatted = String.format(Locale.ROOT, "%02d:%02d", startLocal.hour, startLocal.minute),
            endTimeFormatted = String.format(Locale.ROOT, "%02d:%02d", endLocal.hour, endLocal.minute)
        )
    }
}

private fun resolveDominantTimeOfDay(hourlyBuckets: LongArray): ReadingTimeOfDay {
    var dawn = 0L
    var day = 0L
    var dusk = 0L
    var night = 0L
    for (h in 0 until HOURS_PER_DAY) {
        when (resolveTimeOfDay(h)) {
            ReadingTimeOfDay.Dawn -> dawn += hourlyBuckets[h]
            ReadingTimeOfDay.Day -> day += hourlyBuckets[h]
            ReadingTimeOfDay.Dusk -> dusk += hourlyBuckets[h]
            ReadingTimeOfDay.Night -> night += hourlyBuckets[h]
        }
    }
    val maxVal = maxOf(dawn, day, dusk, night)
    if (maxVal <= 0L) return ReadingTimeOfDay.Night
    return when (maxVal) {
        dawn -> ReadingTimeOfDay.Dawn
        day -> ReadingTimeOfDay.Day
        dusk -> ReadingTimeOfDay.Dusk
        else -> ReadingTimeOfDay.Night
    }
}

private fun resolveHeatmapLevel(durationMs: Long): Int = when {
    durationMs <= 0L -> 0
    durationMs < SPROUT_UPPER_MS -> 1
    durationMs < BUD_UPPER_MS -> 2
    durationMs < DEEP_IMMERSION_MS -> 3
    else -> 4
}

private fun accumulateHourlyBuckets(
    startMs: Long,
    endMs: Long,
    zone: ZoneId,
    buckets: LongArray
) {
    var cursor = startMs
    while (cursor < endMs) {
        val zoned = Instant.ofEpochMilli(cursor).atZone(zone)
        val hour = zoned.hour
        val nextHourStart = zoned
            .withMinute(0)
            .withSecond(0)
            .withNano(0)
            .plusHours(1)
            .toInstant()
            .toEpochMilli()
        val segEnd = minOf(endMs, nextHourStart.coerceAtLeast(cursor + 1L))
        buckets[hour] += (segEnd - cursor)
        cursor = segEnd
    }
}

private fun computeStreaks(
    sortedActiveDays: List<Long>,
    todayEpochDay: Long
): Pair<Int, Int> {
    if (sortedActiveDays.isEmpty()) return 0 to 0

    var longest = 1
    var run = 1
    for (i in 1 until sortedActiveDays.size) {
        val diff = sortedActiveDays[i] - sortedActiveDays[i - 1]
        if (diff == 1L) {
            run++
            if (run > longest) longest = run
        } else if (diff > 1L) {
            run = 1
        }
    }

    val lastActive = sortedActiveDays.last()
    if (todayEpochDay - lastActive > 1L) {
        return 0 to longest
    }

    var current = 1
    for (i in sortedActiveDays.lastIndex downTo 1) {
        if (sortedActiveDays[i] - sortedActiveDays[i - 1] == 1L) {
            current++
        } else {
            break
        }
    }
    return current to longest
}
