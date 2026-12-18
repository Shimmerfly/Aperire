package com.dollchestra.aperire.ui.history

import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.library.BloomStage
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.ReadingTimelineNode
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.kit.rememberTimeOfDayPair
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.components.currentJavaLocale
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
data class ZineDateFormatters(
    val monthUpperFormatter: DateTimeFormatter,
    val timeFormatter: DateTimeFormatter,
    val zone: ZoneId,
)

@Immutable
data class HistoryZineCallbacks(
    val resumeChapterProvider: (Long) -> Int,
    val onOpenBook: (Long, Int?, Boolean) -> Unit,
    val onOpenBookDetail: (Long) -> Unit,
    val onRequestPurgeBook: (Book) -> Unit = {},
)

@Composable
fun rememberZineDateFormatters(): ZineDateFormatters {
    val locale = currentJavaLocale
    return remember(locale) {
        val zone = ZoneId.systemDefault()
        ZineDateFormatters(
            monthUpperFormatter = DateTimeFormatter.ofPattern(
                AndroidDateFormat.getBestDateTimePattern(locale, "MMM"),
                locale,
            ).withZone(zone),
            timeFormatter = DateTimeFormatter.ofPattern(
                AndroidDateFormat.getBestDateTimePattern(locale, "Hm"),
                locale,
            ).withZone(zone),
            zone = zone,
        )
    }
}

fun LazyListScope.historyZineItems(
    clusters: List<ReadingDayCluster>,
    listState: LazyListState,
    horizontalContentPadding: Dp,
    skeuomorphicCover: Boolean,
    showProgressIndicator: Boolean,
    formatters: ZineDateFormatters,
    callbacks: HistoryZineCallbacks,
    highlightedEpochDay: Long? = null,
    highlightPulseEpoch: Long = 0L,
) {
    val displayConfig = ZineDisplayConfig(
        skeuomorphicCover = skeuomorphicCover,
        showProgressIndicator = showProgressIndicator,
        timeFormatter = formatters.timeFormatter,
    )
    clusters.forEachIndexed { clusterIndex, cluster ->
        val leadNode = cluster.nodes.firstOrNull() ?: return@forEachIndexed
        val companionNodes = cluster.nodes.drop(1)
        val spreadKey = "zine_spread_${cluster.dateEpochDay}"
        val isMirroredEven = clusterIndex % 2 == 1
        val isHighlighted = highlightedEpochDay == cluster.dateEpochDay

        item(
            key = spreadKey,
            contentType = if (leadNode.bloomStage == BloomStage.GoldenMilestone) {
                "zine_milestone_spread"
            } else {
                "zine_editorial_spread"
            },
        ) {
            HistoryDayZineSpread(
                cluster = cluster,
                leadNode = leadNode,
                companionNodes = companionNodes,
                itemKey = spreadKey,
                isMirroredEven = isMirroredEven,
                isHighlighted = isHighlighted,
                highlightPulseEpoch = highlightPulseEpoch,
                listState = listState,
                horizontalContentPadding = horizontalContentPadding,
                formatters = formatters,
                displayConfig = displayConfig,
                callbacks = callbacks,
            )
        }
    }
}

@Composable
private fun HistoryDayZineSpread(
    cluster: ReadingDayCluster,
    leadNode: ReadingTimelineNode,
    companionNodes: List<ReadingTimelineNode>,
    itemKey: String,
    isMirroredEven: Boolean,
    isHighlighted: Boolean,
    highlightPulseEpoch: Long,
    listState: LazyListState,
    horizontalContentPadding: Dp,
    formatters: ZineDateFormatters,
    displayConfig: ZineDisplayConfig,
    callbacks: HistoryZineCallbacks,
) {
    val leadPair = rememberTimeOfDayPair(leadNode.timeOfDay)
    val highlightColor = MaterialTheme.colorScheme.primary
    val highlightContainer = MaterialTheme.colorScheme.primaryContainer
    val highlightAlphaState = animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "history_locator_highlight",
    )
    val pulseAnim = remember { Animatable(0f) }
    LaunchedEffect(isHighlighted, highlightPulseEpoch) {
        if (isHighlighted && highlightPulseEpoch > 0L) {
            pulseAnim.snapTo(1f)
            pulseAnim.animateTo(0f, animationSpec = MotionTokens.SmoothPlacementFloat)
        }
    }
    val localDate = remember(cluster.dateEpochDay) { LocalDate.ofEpochDay(cluster.dateEpochDay) }
    val today = LocalDate.now(formatters.zone)
    val todayEpochDay = today.toEpochDay()
    val dayNumberStr = remember(localDate) { String.format(Locale.US, "%02d", localDate.dayOfMonth) }
    val locale = currentJavaLocale
    val monthStr = remember(cluster.dayStartMillis, formatters, locale) {
        formatters.monthUpperFormatter.format(Instant.ofEpochMilli(cluster.dayStartMillis))
            .uppercase(locale)
    }
    val monthUpperStr = if (localDate.year == today.year) {
        monthStr
    } else {
        stringResource(R.string.history_year_month_format, localDate.year, monthStr)
    }
    val relativeBadge = when (cluster.dateEpochDay) {
        todayEpochDay -> stringResource(R.string.history_day_today)
        todayEpochDay - 1L -> stringResource(R.string.history_day_yesterday)
        else -> null
    }
    val biasProvider = remember(listState, itemKey) {
        { resolveViewportNormalizedBias(listState, itemKey) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 22.dp)
            .drawBehind {
                val baseAlpha = highlightAlphaState.value
                val pulse = pulseAnim.value
                if (baseAlpha > 0.01f) {
                    val insetX = (horizontalContentPadding - 8.dp).coerceAtLeast(4.dp).toPx()
                    val radiusPx = 22.dp.toPx()
                    val strokePx = 1.5.dp.toPx()
                    val rectTopLeft = Offset(insetX, 0f)
                    val rectSize = Size(
                        width = (size.width - insetX * 2f).coerceAtLeast(0f),
                        height = size.height,
                    )
                    drawRoundRect(
                        color = highlightContainer.copy(alpha = (0.28f + 0.24f * pulse) * baseAlpha),
                        topLeft = rectTopLeft,
                        size = rectSize,
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                    )
                    drawRoundRect(
                        color = highlightColor.copy(alpha = (0.55f + 0.35f * pulse) * baseAlpha),
                        topLeft = rectTopLeft,
                        size = rectSize,
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                        style = Stroke(width = strokePx),
                    )
                }
            },
    ) {
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
            contentDescription = null,
            colorFilter = ColorFilter.tint(leadPair.container.copy(alpha = 0.52f)),
            modifier = Modifier
                .align(if (isMirroredEven) Alignment.CenterStart else Alignment.CenterEnd)
                .offset(x = if (isMirroredEven) (-54).dp else 54.dp)
                .size(216.dp)
                .graphicsLayer {
                    val bias = biasProvider()
                    translationY = bias * 36.dp.toPx()
                    rotationZ = bias * 18f + (if (isMirroredEven) 22f else -14f)
                },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalContentPadding),
        ) {
            EditorialDateMasthead(
                dayNumber = dayNumberStr,
                monthLabel = monthUpperStr,
                relativeBadge = relativeBadge,
                totalDayDurationMs = cluster.totalDurationMs,
                alignEnd = isMirroredEven,
                accentPair = leadPair,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(10.dp))

            val (leadOpenAsCover, leadNodeCallbacks) = callbacks.resolveNodeBinding(leadNode)
            if (leadNode.bloomStage == BloomStage.GoldenMilestone) {
                MilestoneFullBleedSpread(
                    node = leadNode,
                    openAsCover = leadOpenAsCover,
                    biasProvider = biasProvider,
                    displayConfig = displayConfig,
                    accentPair = leadPair,
                    callbacks = leadNodeCallbacks,
                )
            } else {
                AsymmetricOverlapSpread(
                    node = leadNode,
                    coverOnRight = !isMirroredEven,
                    openAsCover = leadOpenAsCover,
                    biasProvider = biasProvider,
                    displayConfig = displayConfig,
                    accentPair = leadPair,
                    callbacks = leadNodeCallbacks,
                )
            }

            if (companionNodes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                CompanionFoliageCluster(
                    nodes = companionNodes,
                    leadTimeOfDay = leadNode.timeOfDay,
                    leadAccentPair = leadPair,
                    displayConfig = displayConfig,
                    nodeBindingProvider = callbacks::resolveNodeBinding,
                )
            }
        }
    }
}

@Composable
private fun EditorialDateMasthead(
    dayNumber: String,
    monthLabel: String,
    relativeBadge: String?,
    totalDayDurationMs: Long,
    alignEnd: Boolean,
    accentPair: ExpressiveAccentPair,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
        modifier = modifier,
    ) {
        if (alignEnd) {
            DateMetaPillColumn(
                monthLabel = monthLabel,
                relativeBadge = relativeBadge,
                totalDayDurationMs = totalDayDurationMs,
                alignEnd = true,
                accentPair = accentPair,
                modifier = Modifier.padding(end = 12.dp),
            )
        }

        Text(
            text = dayNumber,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontFamily = FontFamily.Serif,
                fontSize = 46.sp,
                lineHeight = 46.sp,
                letterSpacing = (-1.5).sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            fontWeight = FontWeight.Bold,
            color = colorScheme.primary.copy(alpha = 0.85f),
        )

        if (!alignEnd) {
            DateMetaPillColumn(
                monthLabel = monthLabel,
                relativeBadge = relativeBadge,
                totalDayDurationMs = totalDayDurationMs,
                alignEnd = false,
                accentPair = accentPair,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun DateMetaPillColumn(
    monthLabel: String,
    relativeBadge: String?,
    totalDayDurationMs: Long,
    alignEnd: Boolean,
    accentPair: ExpressiveAccentPair,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (relativeBadge != null) {
                Box(
                    modifier = Modifier
                        .clip(PillShape)
                        .background(accentPair.container)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = relativeBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accentPair.onContainer,
                    )
                }
            }
            Text(
                text = monthLabel,
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.2.sp),
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = formatReadingDuration(totalDayDurationMs),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.primary.copy(alpha = 0.82f),
        )
    }
}

private fun HistoryZineCallbacks.resolveNodeBinding(
    node: ReadingTimelineNode,
): Pair<Boolean, SpecimenNodeCallbacks> {
    val bookId = node.book.id
    if (!node.book.isReadable) {
        val nodeCallbacks = SpecimenNodeCallbacks(
            onPressDown = null,
            onClick = { onOpenBookDetail(bookId) },
            onOpenDetail = { onOpenBookDetail(bookId) },
            onRequestPurge = if (node.book.isArchived) {
                { onRequestPurgeBook(node.book) }
            } else {
                null
            },
        )
        return false to nodeCallbacks
    }
    val resumeChapter = resumeChapterProvider(bookId)
    val openAsCover = node.book.isOpeningAsCover(resumeChapter)
    val nodeCallbacks = SpecimenNodeCallbacks(
        onPressDown = null,
        onClick = { onOpenBook(bookId, resumeChapter, openAsCover) },
        onOpenDetail = { onOpenBookDetail(bookId) },
    )
    return openAsCover to nodeCallbacks
}

/**
 * 条目中心相对于视口 45% 焦点线的归一化偏离度，仅在 Draw 阶段读取以驱动视差而零重组。
 */
private fun resolveViewportNormalizedBias(
    listState: LazyListState,
    itemKey: String,
): Float {
    val layout = listState.layoutInfo
    val viewportSpan = (layout.viewportEndOffset - layout.viewportStartOffset).toFloat()
    if (viewportSpan <= 1f) return 0f
    val item = layout.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return 0f
    val itemCenter = item.offset + item.size * 0.5f
    val focalCenter = layout.viewportStartOffset + viewportSpan * 0.45f
    return ((itemCenter - focalCenter) / (viewportSpan * 0.55f)).coerceIn(-1.2f, 1.2f)
}
