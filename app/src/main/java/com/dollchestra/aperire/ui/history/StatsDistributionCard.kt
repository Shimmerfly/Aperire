package com.dollchestra.aperire.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.stats.BookReadingRankItem
import com.dollchestra.aperire.domain.stats.PeriodReadingDistribution
import com.dollchestra.aperire.domain.stats.ReadingDistributionSlice
import com.dollchestra.aperire.domain.stats.StatsDistributionDimension
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireArcGauge
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.ArcGaugeSlice
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupSwitcher
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import kotlin.math.roundToInt

// region 1. 入口与卡片容器

private object StatsDistributionDefaults {
    val HorizontalPadding = 16.dp
    val SectionTopGap = 10.dp
    val HeaderGap = 4.dp
    val CardTopGap = 10.dp
    val OuterCorner = 16.dp
    val InnerCorner = 4.dp
    val MetricPillCorner = 14.dp
    val LegendDotSize = 10.dp
    val LegendMinHeight = 48.dp
    val SubBookCoverWidth = 36.dp
    val SubBookRowPadding = PaddingValues(start = 12.dp, top = 7.dp, bottom = 7.dp, end = 14.dp)
    const val MaxInlineBooks = 5
    const val PercentScale = 100f
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatsDistributionCard(
    distribution: PeriodReadingDistribution,
    periodAccent: ExpressiveAccentPair,
    modifier: Modifier = Modifier,
    skeuomorphicCover: Boolean = true,
    onOpenBookDetail: (Long) -> Unit = {},
    onRequestPurgeBook: (Book) -> Unit = {},
    onOpenAllSliceBooks: (String, String?, List<BookReadingRankItem>) -> Unit = { _, _, _ -> },
) {
    if (distribution.totalDurationMs <= 0L) return

    var selectedDimension by rememberSaveable { mutableStateOf(StatsDistributionDimension.Category) }
    val hasAnySlices = remember(distribution) {
        StatsDistributionDimension.entries.any { distribution.slicesFor(it).isNotEmpty() }
    }
    if (!hasAnySlices) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = StatsDistributionDefaults.SectionTopGap),
    ) {
        SectionHeader(
            title = stringResource(R.string.stats_section_distribution),
            modifier = Modifier.padding(horizontal = StatsDistributionDefaults.HorizontalPadding),
        )
        Spacer(modifier = Modifier.height(StatsDistributionDefaults.HeaderGap))
        ButtonGroupSwitcher(
            items = StatsDistributionDimension.entries,
            selectedItem = selectedDimension,
            onItemSelected = { selectedDimension = it },
            variant = ButtonGroupVariant.Connected,
            contentSpacing = StatsDistributionDefaults.CardTopGap,
            buttonGroupModifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsDistributionDefaults.HorizontalPadding),
            itemLabel = { stringResource(it.labelRes) },
            modifier = Modifier.fillMaxWidth(),
        ) { dimension ->
            StatsDistributionDimensionContent(
                distribution = distribution,
                dimension = dimension,
                periodAccent = periodAccent,
                skeuomorphicCover = skeuomorphicCover,
                onOpenBookDetail = onOpenBookDetail,
                onRequestPurgeBook = onRequestPurgeBook,
                onOpenAllSliceBooks = onOpenAllSliceBooks,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatsDistributionDimensionContent(
    distribution: PeriodReadingDistribution,
    dimension: StatsDistributionDimension,
    periodAccent: ExpressiveAccentPair,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
    onOpenAllSliceBooks: (String, String?, List<BookReadingRankItem>) -> Unit,
) {
    val slices = remember(distribution, dimension) {
        distribution.slicesFor(dimension)
    }
    if (slices.isEmpty()) return

    var focusedKey by remember(dimension, slices) { mutableStateOf<String?>(null) }
    val sliceColors = resolveSliceColors(slices)
    val resolvedNames = slices.map { resolveSliceLabel(it, dimension) }

    val expandedIndex = remember(focusedKey, slices) {
        focusedKey?.let { key -> slices.indexOfFirst { it.key == key && it.books.isNotEmpty() } } ?: -1
    }
    val focusedIndex = remember(focusedKey, slices) {
        val idx = focusedKey?.let { key -> slices.indexOfFirst { it.key == key } } ?: -1
        if (idx >= 0) idx else 0
    }
    val focusedSlice = slices[focusedIndex]
    val focusedName = resolvedNames[focusedIndex]
    val focusedPct = (focusedSlice.shareRatio * StatsDistributionDefaults.PercentScale).roundToInt()

    val toggleFocus: (String) -> Unit = { key ->
        focusedKey = if (focusedKey == key) null else key
    }

    val topCardBottomCorner by animateDpAsState(
        targetValue = if (expandedIndex == 0) {
            StatsDistributionDefaults.OuterCorner
        } else {
            StatsDistributionDefaults.InnerCorner
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dist_top_card_bottom_corner",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StatsDistributionDefaults.HorizontalPadding),
    ) {
        DistributionGaugeSummaryCard(
            distribution = distribution,
            dimension = dimension,
            cardState = DistributionGaugeCardState(
                slices = slices,
                sliceColors = sliceColors,
                focusedKey = focusedKey,
                focusedIndex = focusedIndex,
                focusedName = focusedName,
                focusedPct = focusedPct,
                focusedDurationMs = focusedSlice.durationMs,
                periodAccent = periodAccent,
                bottomCorner = topCardBottomCorner,
            ),
            onSliceClick = toggleFocus,
            onClearFocus = { focusedKey = null },
        )

        Spacer(modifier = Modifier.height(ListItemDefaults.SegmentedGap))

        val lastSliceIndex = slices.lastIndex
        Column(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            slices.forEachIndexed { index, slice ->
                val isSelected = focusedKey == slice.key
                val isExpanded = index == expandedIndex
                val isDimmed = focusedKey != null && !isSelected
                val isSegmentTop = isExpanded || (expandedIndex != -1 && index - 1 == expandedIndex)
                val isSegmentBottom = !isExpanded &&
                    (index == lastSliceIndex || (expandedIndex != -1 && index + 1 == expandedIndex))
                val sliceLabel = resolvedNames[index]
                val slicePct = (slice.shareRatio * StatsDistributionDefaults.PercentScale).roundToInt()

                Column(modifier = Modifier.fillMaxWidth()) {
                    DistributionLegendRow(
                        label = sliceLabel,
                        dotColor = sliceColors[index],
                        percent = slicePct,
                        durationMs = slice.durationMs,
                        hasExpandableBooks = slice.books.isNotEmpty(),
                        isExpanded = isExpanded,
                        isDimmed = isDimmed,
                        isSegmentTop = isSegmentTop,
                        isSegmentBottom = isSegmentBottom,
                        onClick = { toggleFocus(slice.key) },
                    )

                    if (slice.books.isNotEmpty()) {
                        AnimatedVisibility(
                            visible = isExpanded,
                            enter = expandVertically(
                                animationSpec = MotionTokens.smoothPlacement(),
                                expandFrom = Alignment.Top,
                            ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat),
                            exit = shrinkVertically(
                                animationSpec = MotionTokens.smoothPlacement(),
                                shrinkTowards = Alignment.Top,
                            ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat),
                        ) {
                            val sliceSubtitle = stringResource(
                                R.string.stats_dist_summary_top,
                                sliceLabel,
                                slicePct,
                            )
                            DistributionSliceExpandedBooks(
                                books = slice.books,
                                skeuomorphicCover = skeuomorphicCover,
                                onOpenBookDetail = onOpenBookDetail,
                                onRequestPurgeBook = onRequestPurgeBook,
                                onOpenAllBooks = {
                                    onOpenAllSliceBooks(sliceLabel, sliceSubtitle, slice.books)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Immutable
private data class DistributionGaugeCardState(
    val slices: List<ReadingDistributionSlice>,
    val sliceColors: List<Color>,
    val focusedKey: String?,
    val focusedIndex: Int,
    val focusedName: String,
    val focusedPct: Int,
    val focusedDurationMs: Long,
    val periodAccent: ExpressiveAccentPair,
    val bottomCorner: Dp,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DistributionGaugeSummaryCard(
    distribution: PeriodReadingDistribution,
    dimension: StatsDistributionDimension,
    cardState: DistributionGaugeCardState,
    onSliceClick: (String) -> Unit,
    onClearFocus: () -> Unit,
) {
    val density = LocalDensity.current
    Surface(
        shape = RectangleShape,
        color = defaultSegmentedContainerColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val topPx = with(density) { StatsDistributionDefaults.OuterCorner.toPx() }
                val bottomPx = with(density) { cardState.bottomCorner.toPx().coerceAtLeast(0f) }
                shape = RoundedCornerShape(
                    topStart = topPx,
                    topEnd = topPx,
                    bottomStart = bottomPx,
                    bottomEnd = bottomPx,
                )
                clip = true
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
        ) {
            Text(
                text = stringResource(
                    when (dimension) {
                        StatsDistributionDimension.Category -> R.string.stats_dist_subtitle_category
                        StatsDistributionDimension.Subject -> R.string.stats_dist_subtitle_subject
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(14.dp))

            val gaugeSlices = remember(cardState.slices, cardState.sliceColors) {
                cardState.slices.mapIndexed { index, slice ->
                    ArcGaugeSlice(
                        key = slice.key,
                        fraction = slice.shareRatio,
                        color = cardState.sliceColors[index],
                    )
                }
            }

            val centerState = DistributionGaugeCenterState(
                sliceIndex = cardState.focusedIndex,
                percent = cardState.focusedPct,
                label = cardState.focusedName,
            )

            AperireArcGauge(
                slices = gaugeSlices,
                centerState = centerState,
                focusedSliceKey = cardState.focusedKey,
                onSliceClick = onSliceClick,
                onCenterClick = onClearFocus,
                centerClickEnabled = cardState.focusedKey != null,
                centerTransitionDirection = { initial, target ->
                    if (target.sliceIndex >= initial.sliceIndex) 1 else -1
                },
            ) { state ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.stats_dist_share_percent, state.percent),
                        style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Serif),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = state.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.stats_dist_summary_top, cardState.focusedName, cardState.focusedPct),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(12.dp))

            DistributionSummaryMetricsRow(
                distribution = distribution,
                dimension = dimension,
                focusedDurationMs = cardState.focusedDurationMs,
                periodAccent = cardState.periodAccent,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DistributionSummaryMetricsRow(
    distribution: PeriodReadingDistribution,
    dimension: StatsDistributionDimension,
    focusedDurationMs: Long,
    periodAccent: ExpressiveAccentPair,
) {
    val activeDimensionCount = distribution.activeCountFor(dimension)
    val showBookCountMetric = activeDimensionCount <= 0
    val secondaryCount = if (showBookCountMetric) {
        distribution.totalBooksCount
    } else {
        activeDimensionCount
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        DistributionMetricChip(
            value = formatReadingDuration(focusedDurationMs),
            numericAnchor = focusedDurationMs.toDouble(),
            label = stringResource(R.string.stats_dist_metric_top_duration),
            accentPair = periodAccent,
            modifier = Modifier.weight(1f),
        )
        DistributionMetricChip(
            value = secondaryCount.toString(),
            numericAnchor = secondaryCount.toDouble(),
            label = stringResource(
                when {
                    showBookCountMetric -> R.string.stats_dist_metric_books_count
                    dimension == StatsDistributionDimension.Category ->
                        R.string.stats_dist_metric_categories_count
                    else -> R.string.stats_dist_metric_subjects_count
                }
            ),
            accentPair = null,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DistributionSliceExpandedBooks(
    books: List<BookReadingRankItem>,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
    onOpenAllBooks: () -> Unit,
) {
    val inlineBooks = remember(books) {
        books.take(StatsDistributionDefaults.MaxInlineBooks)
    }
    val hasOverflow = books.size > inlineBooks.size
    val segmentCount = 1 + inlineBooks.size + if (hasOverflow) 1 else 0

    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ListItemDefaults.SegmentedGap),
    ) {
        inlineBooks.forEachIndexed { subIndex, item ->
            StatsCompactBookRow(
                book = item.book,
                title = item.book.title,
                meta = formatStatsBookMeta(item.totalDurationMs, item.sessionCount),
                shape = segmentedShape(
                    index = subIndex + 1,
                    count = segmentCount,
                    outerCorner = StatsDistributionDefaults.OuterCorner,
                    innerCorner = StatsDistributionDefaults.InnerCorner,
                ),
                coverWidth = StatsDistributionDefaults.SubBookCoverWidth,
                contentPadding = StatsDistributionDefaults.SubBookRowPadding,
                skeuomorphicCover = skeuomorphicCover,
                onClick = { onOpenBookDetail(item.book.id) },
                onRequestPurge = if (item.book.isArchived) {
                    { onRequestPurgeBook(item.book) }
                } else {
                    null
                },
            )
        }

        if (hasOverflow) {
            StatsViewAllBooksRow(
                totalCount = books.size,
                shape = segmentedShape(
                    index = segmentCount - 1,
                    count = segmentCount,
                    outerCorner = StatsDistributionDefaults.OuterCorner,
                    innerCorner = StatsDistributionDefaults.InnerCorner,
                ),
                onClick = onOpenAllBooks,
            )
        }
    }
}

// endregion

// region 2. 指标胶囊与图例行

@Composable
private fun DistributionMetricChip(
    value: String,
    numericAnchor: Double,
    label: String,
    accentPair: ExpressiveAccentPair?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = accentPair?.container ?: colorScheme.surfaceContainerHigh
    val valueColor = accentPair?.onContainer ?: colorScheme.onSurface
    val labelColor = if (accentPair != null) {
        accentPair.onContainer.copy(alpha = 0.8f)
    } else {
        colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(StatsDistributionDefaults.MetricPillCorner),
        color = containerColor,
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            AperireTickerText(
                text = value,
                numericAnchor = numericAnchor,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                label = "stats_dist_metric_ticker",
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DistributionLegendRow(
    label: String,
    dotColor: Color,
    percent: Int,
    durationMs: Long,
    hasExpandableBooks: Boolean,
    isExpanded: Boolean,
    isDimmed: Boolean,
    isSegmentTop: Boolean,
    isSegmentBottom: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val contentAlpha = animateFloatAsState(
        targetValue = if (isDimmed) 0.45f else 1f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "dist_legend_alpha",
    )
    val topCornerDp by animateDpAsState(
        targetValue = if (isSegmentTop) StatsDistributionDefaults.OuterCorner else StatsDistributionDefaults.InnerCorner,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dist_legend_top_corner",
    )
    val bottomCornerDp by animateDpAsState(
        targetValue = if (isSegmentBottom) StatsDistributionDefaults.OuterCorner else StatsDistributionDefaults.InnerCorner,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "dist_legend_bottom_corner",
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "dist_legend_arrow_rotation",
    )

    Surface(
        onClick = onClick,
        shape = RectangleShape,
        color = defaultSegmentedContainerColor(),
        contentColor = colorScheme.onSurface,
        // 显式满足 48dp 最小触控高度，避免 Surface(onClick) 在容器外追加透明外边距拉宽分段缝隙
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = StatsDistributionDefaults.LegendMinHeight)
            .graphicsLayer {
                val topPx = with(density) { topCornerDp.toPx().coerceAtLeast(0f) }
                val bottomPx = with(density) { bottomCornerDp.toPx().coerceAtLeast(0f) }
                shape = RoundedCornerShape(
                    topStart = topPx,
                    topEnd = topPx,
                    bottomStart = bottomPx,
                    bottomEnd = bottomPx,
                )
                clip = true
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = contentAlpha.value }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(StatsDistributionDefaults.LegendDotSize)
                    .clip(CircleShape)
                    .background(dotColor),
            )

            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.stats_dist_share_percent, percent),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                )
                Text(
                    text = formatReadingDuration(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                )
                if (hasExpandableBooks) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colorScheme.outline,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = arrowRotation },
                    )
                }
            }
        }
    }
}

@Composable
private fun resolveSliceLabel(
    slice: ReadingDistributionSlice,
    dimension: StatsDistributionDimension,
): String = when {
    slice.isOtherBucket -> stringResource(R.string.stats_dist_other)
    slice.isFallbackBucket -> stringResource(
        when (dimension) {
            StatsDistributionDimension.Category -> R.string.stats_dist_uncategorized
            StatsDistributionDimension.Subject -> R.string.stats_dist_untagged
        }
    )
    else -> slice.name
}

@Composable
private fun resolveSliceColors(slices: List<ReadingDistributionSlice>): List<Color> {
    val accents = MaterialTheme.accentColors
    val colorScheme = MaterialTheme.colorScheme
    val namedPalette = listOf(
        accents[ExpressiveAccent.Teal].onContainer,
        accents[ExpressiveAccent.Blue].onContainer,
        accents[ExpressiveAccent.Amber].onContainer,
        accents[ExpressiveAccent.Coral].onContainer,
        accents[ExpressiveAccent.Purple].onContainer,
    )
    var namedCursor = 0
    return slices.map { slice ->
        when {
            slice.isFallbackBucket -> colorScheme.outline
            slice.isOtherBucket -> colorScheme.secondary
            else -> {
                val color = namedPalette[namedCursor % namedPalette.size]
                namedCursor++
                color
            }
        }
    }
}

@Immutable
private data class DistributionGaugeCenterState(
    val sliceIndex: Int,
    val percent: Int,
    val label: String,
)

// endregion
