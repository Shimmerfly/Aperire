package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.BookReadingHistorySummary
import com.dollchestra.aperire.domain.library.BookReadingSessionSummary
import com.dollchestra.aperire.domain.library.HALF_HOUR_SLOTS_PER_DAY
import com.dollchestra.aperire.domain.library.resolveTimeOfDay
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedShape
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.timeOfDayPair
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

private val SESSION_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val SESSION_MONTH_DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.ROOT)
private val SESSION_FULL_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

private val HOUR_AXIS_TICKS = listOf("00:00", "06:00", "12:00", "18:00", "24:00")
private const val PROGRESS_DIVERGENCE_THRESHOLD = 0.01f

@Composable
internal fun BookDetailReadingHistoryCard(
    progress: ReadingProgress?,
    lastReadAt: Long,
    chapters: List<Chapter>,
    historySummary: BookReadingHistorySummary,
    onSelectChapter: (Int) -> Unit,
    formatRelativeTime: @Composable (Long) -> String,
    modifier: Modifier = Modifier
) {
    val readProgress = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
    val resumeProgress = (progress?.resumeProgressPercent ?: readProgress).coerceIn(0f, 1f)
    val resumeChapterIndex = progress?.resumeChapterIndex ?: 0
    val readChapterIndex = progress?.readChapterIndex ?: 0
    val hasStartedReading = progress != null &&
        (progress.resumeChapterIndex > 0 || progress.resumeCharOffset > 0 || readProgress > 0f)
    val effectiveLastReadAt = maxOf(lastReadAt, historySummary.lastReadAt ?: 0L)
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }

    AperireSegmentedGroup(modifier = modifier.fillMaxWidth()) {
        item(key = "history_overview") {
            Surface(
                shape = LocalSegmentedShape.current ?: CardShape,
                color = defaultSegmentedContainerColor(),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!hasStartedReading && historySummary.sessionCount == 0) {
                    UnreadHistoryBody()
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        ReadingProgressOverview(
                            readProgress = readProgress,
                            resumeProgress = resumeProgress,
                            resumeChapterIndex = resumeChapterIndex,
                            readChapterIndex = readChapterIndex,
                            historySummary = historySummary,
                            lastReadAt = effectiveLastReadAt,
                            formatRelativeTime = formatRelativeTime
                        )

                        if (historySummary.hasTimeSlots) {
                            BookTimeOfDaySection(
                                halfHourBucketsMs = historySummary.halfHourBucketsMs,
                                maxHalfHourBucketMs = historySummary.maxHalfHourBucketMs
                            )
                        }
                    }
                }
            }
        }

        items(
            items = historySummary.recentSessions,
            key = { session -> "${session.startedAt}_${session.endedAt}" }
        ) { session ->
            RecentSessionSegmentedItem(
                session = session,
                chapters = chapters,
                today = today,
                zone = zone,
                onClick = { onSelectChapter(session.endChapterIndex) }
            )
        }
    }
}

@Composable
private fun UnreadHistoryBody() {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            PercentDisplayText(
                percent = 0,
                numberColor = MaterialTheme.colorScheme.outline,
                symbolColor = MaterialTheme.colorScheme.outline
            )
            Text(
                text = stringResource(R.string.book_status_unread),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline
            )
        }

        DualTrackProgressBar(
            readProgress = 0f,
            resumeProgress = 0f,
            showDivergedMarker = false
        )

        Text(
            text = stringResource(R.string.book_detail_reading_sessions_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun ReadingProgressOverview(
    readProgress: Float,
    resumeProgress: Float,
    resumeChapterIndex: Int,
    readChapterIndex: Int,
    historySummary: BookReadingHistorySummary,
    lastReadAt: Long,
    formatRelativeTime: @Composable (Long) -> String
) {
    val showDivergedMarker = readChapterIndex != resumeChapterIndex ||
        abs(resumeProgress - readProgress) >= PROGRESS_DIVERGENCE_THRESHOLD

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            PercentDisplayText(
                percent = (readProgress * 100f).toInt().coerceIn(0, 100),
                numberColor = MaterialTheme.colorScheme.onSurface,
                symbolColor = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (historySummary.sessionCount > 0) {
                    val durationText = formatReadingDuration(historySummary.totalDurationMs)
                    val sessionsText = pluralStringResource(
                        R.plurals.book_detail_history_sessions,
                        historySummary.sessionCount,
                        historySummary.sessionCount
                    )
                    val summaryLine = if (historySummary.readingDayCount > 1) {
                        val daysText = pluralStringResource(
                            R.plurals.book_detail_history_days,
                            historySummary.readingDayCount,
                            historySummary.readingDayCount
                        )
                        "$durationText · $daysText · $sessionsText"
                    } else {
                        "$durationText · $sessionsText"
                    }
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (lastReadAt > 0L) {
                    Text(
                        text = stringResource(R.string.book_detail_last_read, formatRelativeTime(lastReadAt)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }

        DualTrackProgressBar(
            readProgress = readProgress,
            resumeProgress = resumeProgress,
            showDivergedMarker = showDivergedMarker
        )
    }
}

@Composable
private fun PercentDisplayText(
    percent: Int,
    numberColor: Color,
    symbolColor: Color
) {
    val baseHeadline = MaterialTheme.typography.headlineMedium
    val numberStyle = remember(baseHeadline) {
        baseHeadline.copy(fontFamily = FontFamily.Serif)
    }
    AperireTickerText(
        text = "$percent%",
        numericAnchor = percent.toDouble(),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = symbolColor,
        numberStyle = numberStyle,
        numberColor = numberColor,
        numberFontWeight = FontWeight.Bold,
        alignByBaseline = true,
        label = "book_detail_progress_percent_ticker",
    )
}

@Composable
private fun BookTimeOfDaySection(
    halfHourBucketsMs: List<Long>,
    maxHalfHourBucketMs: Long
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = stringResource(R.string.book_detail_history_time_slots),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        BookTimeOfDayWaveform(
            halfHourBucketsMs = halfHourBucketsMs,
            maxHalfHourBucketMs = maxHalfHourBucketMs
        )

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            HOUR_AXIS_TICKS.forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
private fun RecentSessionSegmentedItem(
    session: BookReadingSessionSummary,
    chapters: List<Chapter>,
    today: LocalDate,
    zone: ZoneId,
    onClick: () -> Unit
) {
    val dotColor = MaterialTheme.accentColors.timeOfDayPair(session.timeOfDay).onContainer
    val dayLabel = formatSessionDayLabel(
        timestampMs = session.startedAt,
        today = today,
        zone = zone
    )
    val timeRange = remember(session.startedAt, session.endedAt, zone) {
        val startStr = SESSION_TIME_FORMATTER.format(Instant.ofEpochMilli(session.startedAt).atZone(zone))
        val endStr = SESSION_TIME_FORMATTER.format(Instant.ofEpochMilli(session.endedAt).atZone(zone))
        "$startStr–$endStr"
    }
    val chapterSpan = formatSessionChapterSpan(
        startChapterIndex = session.startChapterIndex,
        endChapterIndex = session.endChapterIndex,
        chapters = chapters
    )

    AperireSegmentedListItem(
        selected = false,
        onClick = onClick,
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        },
        content = {
            Text(
                text = "$dayLabel  $timeRange",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = chapterSpan,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            Text(
                text = formatReadingDuration(session.durationMs),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    )
}

@Composable
private fun DualTrackProgressBar(
    readProgress: Float,
    resumeProgress: Float,
    showDivergedMarker: Boolean,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondarySpanColor = primaryColor.copy(alpha = 0.24f)
    val markerRingColor = MaterialTheme.colorScheme.surfaceBright

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
            .drawWithCache {
                val trackHeight = 7.dp.toPx()
                val trackTop = (size.height - trackHeight) / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                val maxExtent = maxOf(readProgress, resumeProgress).coerceIn(0f, 1f)
                val solidExtent = if (showDivergedMarker) {
                    minOf(readProgress, resumeProgress).coerceIn(0f, 1f)
                } else {
                    readProgress.coerceIn(0f, 1f)
                }
                val outerRadius = 5.dp.toPx()
                val innerRadius = 3.25.dp.toPx()

                onDrawBehind {
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackHeight),
                        cornerRadius = corner
                    )

                    if (showDivergedMarker && maxExtent > 0f) {
                        val spanWidth = (size.width * maxExtent).coerceAtLeast(trackHeight)
                        drawRoundRect(
                            color = secondarySpanColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size(spanWidth.coerceAtMost(size.width), trackHeight),
                            cornerRadius = corner
                        )
                    }

                    if (solidExtent > 0f) {
                        val fillWidth = (size.width * solidExtent).coerceAtLeast(trackHeight)
                        drawRoundRect(
                            color = primaryColor,
                            topLeft = Offset(0f, trackTop),
                            size = Size(fillWidth.coerceAtMost(size.width), trackHeight),
                            cornerRadius = corner
                        )
                    }

                    if (showDivergedMarker) {
                        val markerX = (size.width * resumeProgress.coerceIn(0f, 1f))
                            .coerceIn(outerRadius, (size.width - outerRadius).coerceAtLeast(outerRadius))
                        val center = Offset(markerX, size.height / 2f)
                        drawCircle(color = markerRingColor, radius = outerRadius, center = center)
                        drawCircle(color = primaryColor, radius = innerRadius, center = center)
                    }
                }
            }
    )
}

@Composable
private fun BookTimeOfDayWaveform(
    halfHourBucketsMs: List<Long>,
    maxHalfHourBucketMs: Long,
    modifier: Modifier = Modifier
) {
    val accents = MaterialTheme.accentColors
    val inactiveColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)
    val slotColors = remember(accents) {
        List(HALF_HOUR_SLOTS_PER_DAY) { slot ->
            accents.timeOfDayPair(resolveTimeOfDay(slot / 2)).onContainer
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .drawWithCache {
                val slotCount = HALF_HOUR_SLOTS_PER_DAY
                val gapPx = 2.dp.toPx()
                val barW = ((size.width - gapPx * (slotCount - 1)) / slotCount).coerceAtLeast(1.5.dp.toPx())
                val pitch = (size.width - barW) / (slotCount - 1).coerceAtLeast(1)
                val idleHeight = 3.dp.toPx()
                val minActiveHeight = 9.dp.toPx()
                val maxActiveHeight = (size.height - 2.dp.toPx()).coerceAtLeast(minActiveHeight)
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val safeMax = maxHalfHourBucketMs.coerceAtLeast(1L).toFloat()

                onDrawBehind {
                    for (slot in 0 until slotCount) {
                        val value = halfHourBucketsMs.getOrElse(slot) { 0L }
                        val x = slot * pitch
                        if (value <= 0L) {
                            drawRoundRect(
                                color = inactiveColor,
                                topLeft = Offset(x, size.height - idleHeight),
                                size = Size(barW, idleHeight),
                                cornerRadius = corner
                            )
                        } else {
                            // 平方根缓动让短时阅读也能在 24h 轴上清晰可见，同时保留高频时段的峰值层次
                            val eased = sqrt((value / safeMax).coerceIn(0f, 1f))
                            val barH = lerp(minActiveHeight, maxActiveHeight, eased)
                            val alpha = lerp(0.50f, 0.92f, eased)
                            drawRoundRect(
                                color = slotColors[slot].copy(alpha = alpha),
                                topLeft = Offset(x, size.height - barH),
                                size = Size(barW, barH),
                                cornerRadius = corner
                            )
                        }
                    }
                }
            }
    )
}

@Composable
private fun formatSessionDayLabel(
    timestampMs: Long,
    today: LocalDate,
    zone: ZoneId
): String {
    val date = remember(timestampMs, zone) {
        Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
    }
    return when (date) {
        today -> stringResource(R.string.history_day_today)
        today.minusDays(1) -> stringResource(R.string.history_day_yesterday)
        else -> remember(date, today.year) {
            val formatter = if (date.year == today.year) SESSION_MONTH_DAY_FORMATTER else SESSION_FULL_DATE_FORMATTER
            formatter.format(date)
        }
    }
}

@Composable
private fun formatSessionChapterSpan(
    startChapterIndex: Int,
    endChapterIndex: Int,
    chapters: List<Chapter>
): String {
    val startTitle = chapters.getOrNull(startChapterIndex)?.title?.takeIf { it.isNotBlank() }
    val endTitle = chapters.getOrNull(endChapterIndex)?.title?.takeIf { it.isNotBlank() }
    val startNum = startChapterIndex + 1
    val endNum = endChapterIndex + 1

    return when {
        startChapterIndex == endChapterIndex -> {
            endTitle ?: stringResource(R.string.history_chapter_single, endNum)
        }
        startTitle != null && endTitle != null -> {
            stringResource(R.string.history_chapter_named_span, startTitle, endTitle)
        }
        else -> {
            stringResource(R.string.history_chapter_span, startNum, endNum)
        }
    }
}
