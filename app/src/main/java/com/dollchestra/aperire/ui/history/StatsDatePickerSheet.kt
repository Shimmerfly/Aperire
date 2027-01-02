package com.dollchestra.aperire.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BUD_UPPER_MS
import com.dollchestra.aperire.domain.library.DEEP_IMMERSION_MS
import com.dollchestra.aperire.domain.library.SPROUT_UPPER_MS
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.canStepStatsForward
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import com.dollchestra.aperire.ui.designsystem.theme.hapticClick
import java.time.LocalDate
import java.time.YearMonth

private const val YEAR_GRID_COLUMNS = 2
private const val MIN_VISIBLE_YEAR_SPAN = 4
private const val MIN_MONTH_POPOVER_SPAN = 24L

private object StatsYearPickerDefaults {
    val YearTileHeight = 64.dp
    val TileCorner = 16.dp
}

@Immutable
private data class StatsCalendarModel(
    val dayDataMap: Map<Long, BotanicalCalendarDayData>,
    val monthDigests: Map<YearMonth, BotanicalCalendarMonthDigest>,
    val availableMonths: List<YearMonth>,
)

@Composable
internal fun StatsDatePickerSheet(
    selectedPeriod: StatsPeriod,
    anchorDate: LocalDate,
    today: LocalDate,
    summary: ReadingStatisticsSummary,
    periodAccent: ExpressiveAccentPair,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToCurrent: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val haptics = AperireHaptics.current
    val isHistorical = remember(anchorDate, selectedPeriod, today) {
        canStepStatsForward(anchorDate, selectedPeriod, today)
    }

    val titleRes = when (selectedPeriod) {
        StatsPeriod.Day -> R.string.stats_date_picker_title_day
        StatsPeriod.Week -> R.string.stats_date_picker_title_week
        StatsPeriod.Month -> R.string.stats_date_picker_title_month
        StatsPeriod.Year -> R.string.stats_date_picker_title_year
        StatsPeriod.All -> R.string.stats_date_picker_title_day
    }
    val jumpLabelRes = when (selectedPeriod) {
        StatsPeriod.Day -> R.string.stats_date_picker_jump_today
        StatsPeriod.Week -> R.string.stats_date_picker_jump_this_week
        StatsPeriod.Month -> R.string.stats_date_picker_jump_this_month
        StatsPeriod.Year -> R.string.stats_date_picker_jump_this_year
        StatsPeriod.All -> R.string.stats_date_picker_jump_today
    }

    BotanicalCalendarSheetShell(
        atmosphereAccent = periodAccent,
        onDismissRequest = onDismissRequest,
    ) {
        PickerHeaderRow(
            title = stringResource(titleRes),
            jumpLabel = if (isHistorical) stringResource(jumpLabelRes) else null,
            periodAccent = periodAccent,
            onJumpToCurrent = {
                onJumpToCurrent()
                onDismissRequest()
            },
        )

        Spacer(modifier = Modifier.height(12.dp))

        val handlePick: (LocalDate) -> Unit = { picked ->
            haptics.click()
            onSelectDate(picked.coerceAtMost(today))
            onDismissRequest()
        }

        when (selectedPeriod) {
            StatsPeriod.Day, StatsPeriod.Week, StatsPeriod.Month -> {
                val mode = when (selectedPeriod) {
                    StatsPeriod.Day -> BotanicalCalendarSelectionMode.Day
                    StatsPeriod.Week -> BotanicalCalendarSelectionMode.Week
                    StatsPeriod.Month -> BotanicalCalendarSelectionMode.Month
                }
                val currentMonth = remember(today) { YearMonth.from(today) }
                val anchorMonth = remember(anchorDate) { YearMonth.from(anchorDate) }
                var displayedMonth by remember(anchorMonth) { mutableStateOf(anchorMonth) }
                val calendarModel = remember(
                    summary.dailyDurationsMs,
                    summary.activeEpochDays,
                    summary.activeYearMonths,
                    anchorMonth,
                    currentMonth,
                ) {
                    buildStatsCalendarModel(
                        dailyDurationsMs = summary.dailyDurationsMs,
                        activeEpochDays = summary.activeEpochDays,
                        activeYearMonths = summary.activeYearMonths,
                        anchorMonth = anchorMonth,
                        currentMonth = currentMonth,
                    )
                }

                BotanicalCalendarView(
                    displayedMonth = displayedMonth,
                    onDisplayedMonthChange = { displayedMonth = it },
                    today = today,
                    maxYearMonth = currentMonth,
                    availableMonths = calendarModel.availableMonths,
                    dayDataMap = calendarModel.dayDataMap,
                    monthDigests = calendarModel.monthDigests,
                    defaultAccentPair = periodAccent,
                    selectionMode = mode,
                    selectedDate = anchorDate,
                    allowSelectEmptyDays = true,
                    onSelectDate = handlePick,
                )
            }

            StatsPeriod.Year -> {
                YearGridPickerBody(
                    anchorDate = anchorDate,
                    today = today,
                    yearlyDurationsMs = summary.yearlyDurationsMs,
                    periodAccent = periodAccent,
                    onPickDate = handlePick,
                )
            }

            StatsPeriod.All -> Unit
        }
    }
}

@Composable
private fun PickerHeaderRow(
    title: String,
    jumpLabel: String?,
    periodAccent: ExpressiveAccentPair,
    onJumpToCurrent: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (jumpLabel != null) {
            BotanicalCalendarJumpPill(
                label = jumpLabel,
                accentPair = periodAccent,
                onClick = hapticClick(onJumpToCurrent),
            )
        }
    }
}

@Composable
private fun YearGridPickerBody(
    anchorDate: LocalDate,
    today: LocalDate,
    yearlyDurationsMs: Map<Int, Long>,
    periodAccent: ExpressiveAccentPair,
    onPickDate: (LocalDate) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val yearFormatter = rememberDateFormatter("y")
    val years = remember(yearlyDurationsMs, anchorDate.year, today.year) {
        val earliestRecorded = yearlyDurationsMs.keys.minOrNull() ?: today.year
        val minYear = minOf(earliestRecorded, anchorDate.year, today.year - (MIN_VISIBLE_YEAR_SPAN - 1))
        (today.year downTo minYear).toList()
    }
    val rows = remember(years) { years.chunked(YEAR_GRID_COLUMNS) }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        rows.forEach { rowYears ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowYears.forEach { year ->
                    val isSelected = year == anchorDate.year
                    val isCurrent = year == today.year
                    val durationMs = yearlyDurationsMs[year] ?: 0L
                    val hasReading = durationMs > 0L

                    val containerColor = if (isSelected) periodAccent.container else colorScheme.surfaceContainer
                    val primaryColor = if (isSelected) periodAccent.onContainer else colorScheme.onSurface
                    val secondaryColor = if (isSelected) {
                        periodAccent.onContainer.copy(alpha = 0.80f)
                    } else {
                        colorScheme.onSurfaceVariant.copy(alpha = if (hasReading) 0.90f else 0.55f)
                    }
                    val border = when {
                        isSelected -> BorderStroke(1.25.dp, periodAccent.onContainer.copy(alpha = 0.45f))
                        isCurrent -> BorderStroke(1.25.dp, periodAccent.onContainer.copy(alpha = 0.50f))
                        else -> BorderStroke(
                            width = 0.75.dp,
                            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(StatsYearPickerDefaults.TileCorner),
                        color = containerColor,
                        border = border,
                        modifier = Modifier
                            .weight(1f)
                            .height(StatsYearPickerDefaults.YearTileHeight)
                            .clip(RoundedCornerShape(StatsYearPickerDefaults.TileCorner))
                            .clickable {
                                onPickDate(resolveDateInYear(year, anchorDate, today))
                            },
                    ) {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = yearFormatter.format(LocalDate.of(year, 1, 1)),
                                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    color = primaryColor,
                                    maxLines = 1,
                                )
                                if (hasReading) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) {
                                                    periodAccent.onContainer
                                                } else {
                                                    periodAccent.onContainer.copy(alpha = 0.78f)
                                                },
                                            ),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (hasReading) {
                                    formatReadingDuration(durationMs)
                                } else {
                                    stringResource(R.string.stats_date_picker_no_reading)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (rowYears.size < YEAR_GRID_COLUMNS) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun buildStatsCalendarModel(
    dailyDurationsMs: Map<Long, Long>,
    activeEpochDays: Set<Long>,
    activeYearMonths: Set<Int>,
    anchorMonth: YearMonth,
    currentMonth: YearMonth,
): StatsCalendarModel {
    val allActiveDays = HashSet<Long>(dailyDurationsMs.size + activeEpochDays.size).apply {
        addAll(dailyDurationsMs.keys)
        addAll(activeEpochDays)
    }

    val dayDataMap = HashMap<Long, BotanicalCalendarDayData>(allActiveDays.size)
    val monthCounts = HashMap<YearMonth, Int>()
    val monthDurations = HashMap<YearMonth, Long>()

    for (epochDay in allActiveDays) {
        val durationMs = dailyDurationsMs[epochDay] ?: 0L
        dayDataMap[epochDay] = BotanicalCalendarDayData(
            durationMs = durationMs,
            intensityAlpha = resolveDurationIntensityAlpha(durationMs),
            indicatorCount = 1,
            isMilestone = durationMs >= DEEP_IMMERSION_MS,
        )
        val ym = YearMonth.from(LocalDate.ofEpochDay(epochDay))
        monthCounts[ym] = (monthCounts[ym] ?: 0) + 1
        monthDurations[ym] = (monthDurations[ym] ?: 0L) + durationMs
    }

    val monthDigests = monthCounts.mapValues { (ym, count) ->
        BotanicalCalendarMonthDigest(
            activeDayCount = count,
            totalDurationMs = monthDurations[ym] ?: 0L,
        )
    }

    val earliestFromMonths = activeYearMonths.minOrNull()?.let { key ->
        YearMonth.of(key / 100, key % 100)
    }
    val earliestFromDays = monthCounts.keys.minOrNull()
    val earliestActive = listOfNotNull(earliestFromMonths, earliestFromDays).minOrNull()

    val availableMonths = buildAvailableCalendarMonths(
        earliestActiveMonth = earliestActive,
        anchorMonth = anchorMonth,
        maxMonth = currentMonth,
        minSpanMonths = MIN_MONTH_POPOVER_SPAN,
    )

    return StatsCalendarModel(
        dayDataMap = dayDataMap,
        monthDigests = monthDigests,
        availableMonths = availableMonths,
    )
}

private fun resolveDurationIntensityAlpha(durationMs: Long): Float = when {
    durationMs >= DEEP_IMMERSION_MS -> 0.92f
    durationMs >= BUD_UPPER_MS -> 0.80f
    durationMs >= SPROUT_UPPER_MS -> 0.62f
    else -> 0.44f
}

private fun resolveDateInYear(
    targetYear: Int,
    anchorDate: LocalDate,
    today: LocalDate,
): LocalDate {
    val targetYm = YearMonth.of(targetYear, anchorDate.monthValue)
    val day = anchorDate.dayOfMonth.coerceIn(1, targetYm.lengthOfMonth())
    return targetYm.atDay(day).coerceAtMost(today)
}
