package com.dollchestra.aperire.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BloomStage
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.kit.rememberTimeOfDayPair
import com.dollchestra.aperire.ui.designsystem.kit.timeOfDayPair
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentColors
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private const val HISTORY_MIN_MONTH_SPAN = 12L

@Immutable
private data class HistoryCalendarModel(
    val clustersByEpochDay: Map<Long, ReadingDayCluster>,
    val dayDataMap: Map<Long, BotanicalCalendarDayData>,
    val monthDigests: Map<YearMonth, BotanicalCalendarMonthDigest>,
    val availableMonths: List<YearMonth>,
    val latestCluster: ReadingDayCluster?,
    val maxYearMonth: YearMonth,
)

@Composable
fun HistoryCalendarSheet(
    timeline: List<ReadingDayCluster>,
    focusedEpochDay: Long?,
    atmosphereTimeOfDay: ReadingTimeOfDay,
    onJumpToDay: (Long) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val accents = MaterialTheme.accentColors
    val haptics = AperireHaptics.current
    val today = remember { LocalDate.now() }
    val todayMonth = remember(today) { YearMonth.from(today) }
    val daySummaryFormatter = rememberDateFormatter("MMMd")

    val model = remember(timeline, todayMonth, accents) {
        buildHistoryCalendarModel(
            timeline = timeline,
            todayMonth = todayMonth,
            accents = accents,
        )
    }
    val initialMonth = remember(focusedEpochDay, model.latestCluster, todayMonth) {
        val anchorDay = focusedEpochDay ?: model.latestCluster?.dateEpochDay
        if (anchorDay != null) YearMonth.from(LocalDate.ofEpochDay(anchorDay)) else todayMonth
    }
    var displayedMonth by remember(initialMonth) { mutableStateOf(initialMonth) }

    val fallbackAccent = accents.timeOfDayPair(atmosphereTimeOfDay)
    val atmosphereAccent = model.monthDigests[displayedMonth]?.accentPair ?: fallbackAccent
    val selectedDate = remember(focusedEpochDay) { focusedEpochDay?.let(LocalDate::ofEpochDay) }

    BotanicalCalendarSheetShell(
        atmosphereAccent = atmosphereAccent,
        onDismissRequest = onDismissRequest,
    ) {
        BotanicalCalendarView(
            displayedMonth = displayedMonth,
            onDisplayedMonthChange = { displayedMonth = it },
            today = today,
            maxYearMonth = model.maxYearMonth,
            availableMonths = model.availableMonths,
            dayDataMap = model.dayDataMap,
            monthDigests = model.monthDigests,
            defaultAccentPair = fallbackAccent,
            selectionMode = BotanicalCalendarSelectionMode.Day,
            selectedDate = selectedDate,
            allowSelectEmptyDays = false,
            onSelectDate = { picked ->
                haptics.click()
                onJumpToDay(picked.toEpochDay())
            },
        )

        val latestCluster = model.latestCluster
        val focusedCluster = focusedEpochDay?.let { model.clustersByEpochDay[it] }
        val latestMonth = latestCluster?.let { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) }
        val showJumpLatest = latestCluster != null &&
            (displayedMonth != latestMonth || focusedEpochDay != latestCluster.dateEpochDay)

        if (focusedCluster != null || showJumpLatest) {
            Spacer(modifier = Modifier.height(12.dp))
            HistoryCalendarFooterBar(
                focusedCluster = focusedCluster,
                latestCluster = latestCluster,
                showJumpLatest = showJumpLatest,
                daySummaryFormatter = daySummaryFormatter,
                onJumpLatest = { targetEpochDay ->
                    haptics.click()
                    onJumpToDay(targetEpochDay)
                },
            )
        }
    }
}

@Composable
private fun HistoryCalendarFooterBar(
    focusedCluster: ReadingDayCluster?,
    latestCluster: ReadingDayCluster?,
    showJumpLatest: Boolean,
    daySummaryFormatter: DateTimeFormatter,
    onJumpLatest: (Long) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (focusedCluster != null) {
            val focusedPair = rememberTimeOfDayPair(
                focusedCluster.nodes.firstOrNull()?.timeOfDay ?: ReadingTimeOfDay.Day,
            )
            val focusedDateText = remember(focusedCluster.dateEpochDay, daySummaryFormatter) {
                daySummaryFormatter.format(LocalDate.ofEpochDay(focusedCluster.dateEpochDay))
            }
            val focusedSummary = stringResource(
                R.string.history_calendar_day_summary,
                focusedDateText,
                formatReadingDuration(focusedCluster.totalDurationMs),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(focusedPair.onContainer.copy(alpha = 0.82f)),
                )
                Text(
                    text = focusedSummary,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }

        if (showJumpLatest && latestCluster != null) {
            val latestPair = rememberTimeOfDayPair(
                latestCluster.nodes.firstOrNull()?.timeOfDay ?: ReadingTimeOfDay.Day,
            )
            Spacer(modifier = Modifier.width(10.dp))
            BotanicalCalendarJumpPill(
                label = stringResource(R.string.history_calendar_jump_latest),
                accentPair = latestPair,
                onClick = { onJumpLatest(latestCluster.dateEpochDay) },
            )
        }
    }
}

private fun buildHistoryCalendarModel(
    timeline: List<ReadingDayCluster>,
    todayMonth: YearMonth,
    accents: ExpressiveAccentColors,
): HistoryCalendarModel {
    val clustersByEpochDay = LinkedHashMap<Long, ReadingDayCluster>(timeline.size)
    val dayDataMap = LinkedHashMap<Long, BotanicalCalendarDayData>(timeline.size)
    val byMonth = HashMap<YearMonth, MutableList<ReadingDayCluster>>()

    var earliestMonth: YearMonth? = null
    var latestMonth: YearMonth? = null

    for (cluster in timeline) {
        if (cluster.nodes.isEmpty()) continue
        clustersByEpochDay[cluster.dateEpochDay] = cluster
        val leadTime = cluster.nodes.first().timeOfDay
        val peakStage = cluster.nodes.maxByOrNull { it.bloomStage.ordinal }?.bloomStage ?: BloomStage.Sprout
        dayDataMap[cluster.dateEpochDay] = BotanicalCalendarDayData(
            durationMs = cluster.totalDurationMs,
            accentPair = accents.timeOfDayPair(leadTime),
            intensityAlpha = when (peakStage) {
                BloomStage.Sprout -> 0.44f
                BloomStage.Bud -> 0.64f
                BloomStage.FullBloom -> 0.82f
                BloomStage.GoldenMilestone -> 0.94f
            },
            indicatorCount = cluster.nodes.size,
            isMilestone = peakStage == BloomStage.GoldenMilestone,
        )

        val ym = YearMonth.from(LocalDate.ofEpochDay(cluster.dateEpochDay))
        byMonth.getOrPut(ym) { ArrayList() }.add(cluster)
        if (earliestMonth == null || ym.isBefore(earliestMonth)) earliestMonth = ym
        if (latestMonth == null || ym.isAfter(latestMonth)) latestMonth = ym
    }

    val monthDigests = byMonth.mapValues { (_, clusters) ->
        var totalDuration = 0L
        val timeWeights = LongArray(ReadingTimeOfDay.entries.size)
        for (cluster in clusters) {
            totalDuration += cluster.totalDurationMs
            val leadTime = cluster.nodes.firstOrNull()?.timeOfDay ?: ReadingTimeOfDay.Day
            timeWeights[leadTime.ordinal] += cluster.totalDurationMs.coerceAtLeast(1L)
        }
        val dominantOrdinal = timeWeights.indices.maxByOrNull { timeWeights[it] } ?: ReadingTimeOfDay.Day.ordinal
        BotanicalCalendarMonthDigest(
            activeDayCount = clusters.size,
            totalDurationMs = totalDuration,
            accentPair = accents.timeOfDayPair(ReadingTimeOfDay.entries[dominantOrdinal]),
        )
    }

    val maxMonth = if (latestMonth != null && latestMonth.isAfter(todayMonth)) latestMonth else todayMonth
    val availableMonths = buildAvailableCalendarMonths(
        earliestActiveMonth = earliestMonth,
        anchorMonth = null,
        maxMonth = maxMonth,
        minSpanMonths = HISTORY_MIN_MONTH_SPAN,
    )

    return HistoryCalendarModel(
        clustersByEpochDay = clustersByEpochDay,
        dayDataMap = dayDataMap,
        monthDigests = monthDigests,
        availableMonths = availableMonths,
        latestCluster = timeline.firstOrNull { it.nodes.isNotEmpty() },
        maxYearMonth = maxMonth,
    )
}
