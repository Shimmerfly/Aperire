package com.dollchestra.aperire.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.stats.PeriodReadingRankings
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.StatsRankDimension
import com.dollchestra.aperire.domain.stats.resolveYearDrillDownAnchorDate
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireNumberTicker
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.time.LocalDate
import kotlin.math.roundToInt
import com.dollchestra.aperire.ui.library.labelRes

// ============================================================================
// Layer 1: Entry & Scaffold
// ============================================================================

private val STATS_RANK_COVER_HINT_PX = IntSize(120, 170)

@Composable
fun ReadingStatsScreen(
    onBack: () -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val statsSummary by viewModel.statsSummary.collectAsState()
    val anchorDate by viewModel.statsAnchorDate.collectAsState()

    ReadingStatsContent(
        summary = statsSummary,
        anchorDate = anchorDate,
        skeuomorphicCover = uiState.skeuomorphicCover,
        onStepPeriod = viewModel::stepStatsPeriod,
        onSelectAnchorDate = viewModel::setStatsAnchorDate,
        onResetAnchorToToday = viewModel::resetStatsAnchorToToday,
        onBack = onBack,
        onOpenBookDetail = onOpenBookDetail,
        onPurgeBook = viewModel::purgeBook,
        onJumpToTimelineDate = { epochDay ->
            viewModel.requestJumpToTimelineDate(epochDay)
            onBack()
        },
        modifier = modifier,
    )
}

@Composable
fun ReadingStatsContent(
    summary: ReadingStatisticsSummary,
    anchorDate: LocalDate,
    skeuomorphicCover: Boolean,
    onStepPeriod: (StatsPeriod, Int) -> Unit,
    onSelectAnchorDate: (LocalDate) -> Unit,
    onResetAnchorToToday: () -> Unit,
    onBack: () -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onPurgeBook: (Long) -> Unit = {},
    onJumpToTimelineDate: ((Long) -> Unit)? = null,
) {
    var selectedPeriod by remember { mutableStateOf(StatsPeriod.Week) }
    var contentPeriod by remember { mutableStateOf(StatsPeriod.Week) }
    var selectedRankDimension by rememberSaveable { mutableStateOf(StatsRankDimension.Books) }
    var expandedCreatorKey by rememberSaveable(contentPeriod) { mutableStateOf<String?>(null) }
    var expandedSeriesKey by rememberSaveable(contentPeriod) { mutableStateOf<String?>(null) }
    var pendingPurgeBook by remember { mutableStateOf<Book?>(null) }
    var bookListSheetState by remember { mutableStateOf<StatsBookListSheetState?>(null) }
    val activeRankings = remember(summary, contentPeriod) { summary.rankingsFor(contentPeriod) }
    val activeDistribution = remember(summary, contentPeriod) { summary.distributionFor(contentPeriod) }
    val today = remember(summary.todayEpochDay) {
        if (summary.todayEpochDay > 0L) LocalDate.ofEpochDay(summary.todayEpochDay) else LocalDate.now()
    }
    val booksInProgressSheetTitle = stringResource(R.string.stats_kpi_books_in_progress)
    val booksCompletedSheetTitle = stringResource(R.string.stats_kpi_books_completed)
    val rankingsSheetTitle = stringResource(R.string.stats_section_rankings)
    val periodSubtitle = stringResource(contentPeriod.labelRes)

    val handleDrillDownToDay: (Long) -> Unit = { epochDay ->
        onSelectAnchorDate(LocalDate.ofEpochDay(epochDay))
        selectedPeriod = StatsPeriod.Day
        contentPeriod = StatsPeriod.Day
    }
    val handleDrillDownToYear: (Int) -> Unit = { year ->
        val targetDate = resolveYearDrillDownAnchorDate(
            targetYear = year,
            activeEpochDays = summary.activeEpochDays,
            today = today,
        )
        onSelectAnchorDate(targetDate)
        selectedPeriod = StatsPeriod.Year
        contentPeriod = StatsPeriod.Year
    }
    val handleOpenInProgressBooks: () -> Unit = {
        val inProgress = activeRankings.inProgressBooks
        if (inProgress.isNotEmpty()) {
            bookListSheetState = StatsBookListSheetState(
                title = booksInProgressSheetTitle,
                subtitle = periodSubtitle,
                books = inProgress,
                showProgressBadge = true,
            )
        }
    }
    val handleOpenBooksCompleted: () -> Unit = {
        val completed = activeRankings.completedBooks
        if (completed.isNotEmpty()) {
            bookListSheetState = StatsBookListSheetState(
                title = booksCompletedSheetTitle,
                subtitle = periodSubtitle,
                books = completed,
                showProgressBadge = false,
            )
        }
    }

    StatsRankCoverPreloadEffect(activeRankings = activeRankings)

    // 按钮选中态在当帧提交，重画布与排行延后一个 VSync 帧切换，保证顶栏触控零停顿且连点自动跳帧。
    LaunchedEffect(selectedPeriod) {
        if (contentPeriod != selectedPeriod) {
            withFrameNanos { }
            contentPeriod = selectedPeriod
        }
    }

    val adaptiveLayout = currentAperireAdaptiveLayout()

    AperireScaffold(
        title = stringResource(R.string.stats_title),
        tier = AperireTopBarTier.Secondary,
        collapsingTitle = true,
        onBack = onBack,
        bottomInset = AperireBottomInset.SystemBar,
        contentWidth = AperireContentWidth.Wide,
        contentHorizontalPadding = 0.dp,
        extendedHeader = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
            ) {
                AperireButtonGroup(
                    items = StatsPeriod.entries,
                    selectedItem = selectedPeriod,
                    onSelectItem = { selectedPeriod = it },
                    variant = AperireButtonGroupVariant.Scrollable,
                    minItemWidth = 56.dp,
                    modifier = Modifier
                        .widthIn(max = AdaptiveBreakpoints.WideContentMaxWidth)
                        .fillMaxWidth(),
                    itemLabel = { stringResource(it.labelRes) },
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            val horizontalItemPadding = Modifier.padding(horizontal = AperireScaffoldDefaults.ContentHorizontalPadding)

            if (adaptiveLayout.isMediumOrWider) {
                item(key = "stats_bento_overview") {
                    StatsBentoOverviewRow(
                        summary = summary,
                        selectedPeriod = contentPeriod,
                        onOpenInProgressBooks = handleOpenInProgressBooks,
                        onOpenCompletedBooks = handleOpenBooksCompleted,
                        modifier = horizontalItemPadding,
                    )
                }
            } else {
                item(key = "stats_hero_kpi") {
                    StatsHeroCard(
                        summary = summary,
                        selectedPeriod = contentPeriod,
                        modifier = horizontalItemPadding,
                    )
                }

                item(key = "stats_books_overview") {
                    StatsBooksOverviewRow(
                        summary = summary,
                        selectedPeriod = contentPeriod,
                        onOpenInProgressBooks = handleOpenInProgressBooks,
                        onOpenCompletedBooks = handleOpenBooksCompleted,
                        modifier = horizontalItemPadding.padding(top = 14.dp),
                    )
                }
            }

            item(key = "stats_trending_section") {
                StatsTrendingSection(
                    selectedPeriod = contentPeriod,
                    summary = summary,
                    anchorDate = anchorDate,
                    onStepPeriod = onStepPeriod,
                    onSelectAnchorDate = onSelectAnchorDate,
                    onResetAnchorToToday = onResetAnchorToToday,
                    onDrillDownToDay = handleDrillDownToDay,
                    onDrillDownToYear = handleDrillDownToYear,
                    onJumpToTimelineDate = onJumpToTimelineDate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                )
            }

            item(key = "stats_distribution_card") {
                StatsDistributionCard(
                    distribution = activeDistribution,
                    periodAccent = periodAccentFor(contentPeriod),
                    skeuomorphicCover = skeuomorphicCover,
                    onOpenBookDetail = onOpenBookDetail,
                    onRequestPurgeBook = { book -> pendingPurgeBook = book },
                    onOpenAllSliceBooks = { title, subtitle, books ->
                        bookListSheetState = StatsBookListSheetState(
                            title = title,
                            subtitle = subtitle,
                            books = books,
                            showProgressBadge = false,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            statsTopRankItems(
                rankings = activeRankings,
                selectedDimension = selectedRankDimension,
                onSelectDimension = { selectedRankDimension = it },
                expandedGroupKeyFor = { dimension ->
                    when (dimension) {
                        StatsRankDimension.Books -> null
                        StatsRankDimension.Creators -> expandedCreatorKey
                        StatsRankDimension.Series -> expandedSeriesKey
                    }
                },
                onToggleGroup = { dimension, key ->
                    when (dimension) {
                        StatsRankDimension.Books -> Unit
                        StatsRankDimension.Creators -> {
                            expandedCreatorKey = if (expandedCreatorKey == key) null else key
                        }
                        StatsRankDimension.Series -> {
                            expandedSeriesKey = if (expandedSeriesKey == key) null else key
                        }
                    }
                },
                skeuomorphicCover = skeuomorphicCover,
                onOpenBookDetail = onOpenBookDetail,
                onRequestPurgeBook = { book -> pendingPurgeBook = book },
                onOpenAllBooks = { books ->
                    bookListSheetState = StatsBookListSheetState(
                        title = rankingsSheetTitle,
                        subtitle = periodSubtitle,
                        books = books,
                        showProgressBadge = true,
                    )
                },
            )

            item(key = "stats_bottom_spacing") {
                Spacer(modifier = Modifier.height(26.dp))
            }
        }
    }

    bookListSheetState?.let { sheetState ->
        StatsBookListSheet(
            state = sheetState,
            skeuomorphicCover = skeuomorphicCover,
            onOpenBookDetail = onOpenBookDetail,
            onRequestPurgeBook = { book -> pendingPurgeBook = book },
            onDismissRequest = { bookListSheetState = null },
        )
    }

    pendingPurgeBook?.let { targetBook ->
        AperireConfirmDialog(
            title = stringResource(R.string.book_purge_confirm_title),
            message = stringResource(R.string.book_purge_confirm_msg, targetBook.title),
            isDestructive = true,
            confirmText = stringResource(R.string.book_purge_record_action),
            onConfirm = {
                onPurgeBook(targetBook.id)
                pendingPurgeBook = null
            },
            onDismiss = { pendingPurgeBook = null },
        )
    }
}

// ============================================================================
// Layer 2: Overview KPI Composables
// ============================================================================

@Composable
private fun StatsHeroCard(
    summary: ReadingStatisticsSummary,
    selectedPeriod: StatsPeriod,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val periodDurationMs = remember(selectedPeriod, summary) {
        when (selectedPeriod) {
            StatsPeriod.Day -> summary.todayDurationMs
            StatsPeriod.Week -> summary.weekTrend.sumOf { it.durationMs }
            StatsPeriod.Month -> summary.monthTrend.sumOf { it.durationMs }
            StatsPeriod.Year -> summary.yearTrend.sumOf { it.durationMs }
            StatsPeriod.All -> summary.totalDurationMs
        }
    }

    val badgeText = when (selectedPeriod) {
        StatsPeriod.Day -> stringResource(R.string.stats_kpi_streak_badge, summary.currentStreakDays)
        StatsPeriod.Week -> {
            val weekActiveDays = summary.weekTrend.count { it.durationMs > 0 }
            stringResource(R.string.stats_kpi_active_ratio_badge, weekActiveDays, 7)
        }
        StatsPeriod.Month -> {
            val daysInMonth = summary.monthTrend.size.coerceAtLeast(1)
            val monthActiveDays = summary.monthTrend.count { it.durationMs > 0 }
            stringResource(R.string.stats_kpi_active_ratio_badge, monthActiveDays, daysInMonth)
        }
        StatsPeriod.Year -> {
            val yearActiveDays = summary.annualHeatmapDays.count { it.durationMs > 0 }
            pluralStringResource(R.plurals.stats_kpi_year_active_badge, yearActiveDays, yearActiveDays)
        }
        StatsPeriod.All -> {
            stringResource(R.string.stats_kpi_total_active_badge, summary.activeDaysCount)
        }
    }

    val badgeAccent = periodAccentFor(selectedPeriod)

    val benchmarkText = when (selectedPeriod) {
        StatsPeriod.Day -> {
            if (summary.dailyAverageMs > 0L) {
                val ratio = (summary.todayDurationMs * 100f / summary.dailyAverageMs).roundToInt()
                stringResource(R.string.stats_kpi_day_benchmark, formatReadingDuration(summary.dailyAverageMs), ratio)
            } else {
                stringResource(R.string.stats_kpi_daily_avg) + ": " + formatReadingDuration(summary.dailyAverageMs)
            }
        }
        StatsPeriod.Week -> {
            val weekActiveDays = summary.weekTrend.count { it.durationMs > 0 }
            val weekAvgMs = if (weekActiveDays > 0) periodDurationMs / weekActiveDays else 0L
            stringResource(R.string.stats_kpi_week_daily_avg, formatReadingDuration(weekAvgMs))
        }
        StatsPeriod.Month -> {
            val monthActiveDays = summary.monthTrend.count { it.durationMs > 0 }
            val monthAvgMs = if (monthActiveDays > 0) periodDurationMs / monthActiveDays else 0L
            stringResource(R.string.stats_kpi_month_daily_avg, formatReadingDuration(monthAvgMs))
        }
        StatsPeriod.Year -> {
            val activeMonths = summary.yearTrend.count { it.durationMs > 0 }.coerceAtLeast(1)
            val monthlyAvgMs = periodDurationMs / activeMonths
            stringResource(R.string.stats_kpi_year_monthly_avg, formatReadingDuration(monthlyAvgMs))
        }
        StatsPeriod.All -> {
            stringResource(R.string.stats_kpi_all_daily_avg, formatReadingDuration(summary.dailyAverageMs))
        }
    }

    val prevPeriodDurationMs = summary.previousPeriodDurationsMs[selectedPeriod] ?: 0L
    val deltaBadge: Pair<String, Int>? = if (selectedPeriod != StatsPeriod.All && prevPeriodDurationMs > 0L) {
        val pct = (((periodDurationMs - prevPeriodDurationMs).toDouble() / prevPeriodDurationMs.toDouble()) * 100.0)
            .roundToInt()
        val signedPct = if (pct > 0) "+$pct%" else "$pct%"
        val deltaRes = when (selectedPeriod) {
            StatsPeriod.Day -> R.string.stats_kpi_delta_vs_prev_day
            StatsPeriod.Week -> R.string.stats_kpi_delta_vs_prev_week
            StatsPeriod.Month -> R.string.stats_kpi_delta_vs_prev_month
            StatsPeriod.Year -> R.string.stats_kpi_delta_vs_prev_year
            StatsPeriod.All -> null
        }
        deltaRes?.let { stringResource(it, signedPct) to pct }
    } else {
        null
    }
    val showLongestStreak = summary.longestStreakDays > 0 &&
        (selectedPeriod == StatsPeriod.All ||
            (selectedPeriod == StatsPeriod.Day && summary.longestStreakDays > summary.currentStreakDays))
    val sparklineValues = summary.heroSparklines[selectedPeriod].orEmpty()

    Surface(
        shape = CardShape,
        color = colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.stats_kpi_reading_time),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = PillShape,
                    color = badgeAccent.container,
                ) {
                    AperireTickerText(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeAccent.onContainer,
                        label = "stats_hero_period_badge_ticker",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    AperireTickerText(
                        text = formatReadingDuration(periodDurationMs),
                        numericAnchor = periodDurationMs.toDouble(),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        label = "stats_hero_duration_ticker",
                    )

                    Text(
                        text = benchmarkText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )

                    if (showLongestStreak) {
                        Text(
                            text = stringResource(R.string.stats_kpi_longest_streak_sub, summary.longestStreakDays),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = badgeAccent.onContainer,
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (deltaBadge != null) {
                        val (deltaText, deltaPct) = deltaBadge
                        val isNonNegative = deltaPct >= 0
                        Surface(
                            shape = PillShape,
                            color = if (isNonNegative) badgeAccent.container else colorScheme.surfaceContainerHighest,
                        ) {
                            AperireTickerText(
                                text = deltaText,
                                numericAnchor = deltaPct.toDouble(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isNonNegative) badgeAccent.onContainer else colorScheme.onSurfaceVariant,
                                label = "stats_hero_delta_ticker",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    HeroTrendSparkline(
                        values = sparklineValues,
                        accentColor = badgeAccent.onContainer,
                        modifier = Modifier.size(width = 104.dp, height = 42.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroTrendSparkline(
    values: List<Long>,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val maxVal = remember(values) { values.maxOrNull()?.coerceAtLeast(0L) ?: 0L }
    Canvas(modifier = modifier) {
        val padX = 4.dp.toPx()
        val padY = 5.dp.toPx()
        val usableW = (size.width - padX * 2).coerceAtLeast(1f)
        val usableH = (size.height - padY * 2).coerceAtLeast(1f)
        val baseLineY = size.height - padY

        if (values.size < 2 || maxVal <= 0L) {
            drawLine(
                color = accentColor.copy(alpha = 0.28f),
                start = Offset(padX, baseLineY),
                end = Offset(size.width - padX, baseLineY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            return@Canvas
        }

        val stepX = usableW / (values.size - 1).toFloat()
        val points = values.mapIndexed { index, raw ->
            val ratio = (raw.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            Offset(
                x = padX + index * stepX,
                y = baseLineY - ratio * usableH,
            )
        }

        val strokePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(points.last().x, baseLineY)
            lineTo(points.first().x, baseLineY)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.24f),
                    Color.Transparent,
                ),
                startY = padY,
                endY = baseLineY,
            ),
        )

        drawPath(
            path = strokePath,
            color = accentColor,
            style = Stroke(
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        val endPoint = points.last()
        drawCircle(
            color = accentColor.copy(alpha = 0.24f),
            radius = 5.dp.toPx(),
            center = endPoint,
        )
        drawCircle(
            color = accentColor,
            radius = 2.8.dp.toPx(),
            center = endPoint,
        )
    }
}

@Composable
private fun StatsRankCoverPreloadEffect(
    activeRankings: PeriodReadingRankings,
) {
    val context = LocalContext.current
    LaunchedEffect(activeRankings) {
        val microFiles = buildList {
            activeRankings.topBooks.take(10).forEach { item ->
                resolveCoverFileHandle(context, item.book.coverPath)?.let(::add)
            }
            activeRankings.topCreators.take(6).forEach { group ->
                group.books.take(4).forEach { item ->
                    resolveCoverFileHandle(context, item.book.coverPath)?.let(::add)
                }
            }
            activeRankings.topSeries.take(6).forEach { group ->
                group.books.take(4).forEach { item ->
                    resolveCoverFileHandle(context, item.book.coverPath)?.let(::add)
                }
            }
        }.distinct()
        if (microFiles.isNotEmpty()) {
            preloadBookCovers(context, microFiles, targetSizePx = STATS_RANK_COVER_HINT_PX)
        }
    }
}

@Composable
private fun StatsBentoOverviewRow(
    summary: ReadingStatisticsSummary,
    selectedPeriod: StatsPeriod,
    onOpenInProgressBooks: () -> Unit,
    onOpenCompletedBooks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val periodStats = remember(summary, selectedPeriod) { summary.rankingsFor(selectedPeriod) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        StatsHeroCard(
            summary = summary,
            selectedPeriod = selectedPeriod,
            modifier = Modifier
                .weight(1.45f)
                .fillMaxHeight(),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            BookOverviewCard(
                title = stringResource(R.string.stats_kpi_books_in_progress),
                count = periodStats.booksInProgressCount,
                onClick = if (periodStats.booksInProgressCount > 0) onOpenInProgressBooks else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            BookOverviewCard(
                title = stringResource(R.string.stats_kpi_books_completed),
                count = periodStats.booksCompletedCount,
                onClick = if (periodStats.booksCompletedCount > 0) onOpenCompletedBooks else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

@Composable
private fun StatsBooksOverviewRow(
    summary: ReadingStatisticsSummary,
    selectedPeriod: StatsPeriod,
    onOpenInProgressBooks: () -> Unit,
    onOpenCompletedBooks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val periodStats = remember(summary, selectedPeriod) { summary.rankingsFor(selectedPeriod) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        BookOverviewCard(
            title = stringResource(R.string.stats_kpi_books_in_progress),
            count = periodStats.booksInProgressCount,
            onClick = if (periodStats.booksInProgressCount > 0) onOpenInProgressBooks else null,
            modifier = Modifier.weight(1f),
        )
        BookOverviewCard(
            title = stringResource(R.string.stats_kpi_books_completed),
            count = periodStats.booksCompletedCount,
            onClick = if (periodStats.booksCompletedCount > 0) onOpenCompletedBooks else null,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BookOverviewCard(
    title: String,
    count: Int,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    Surface(
        onClick = {
            if (onClick != null) {
                haptics.click()
                onClick()
            }
        },
        enabled = onClick != null,
        shape = CardShape,
        color = colorScheme.surfaceContainerHigh,
        tonalElevation = 1.dp,
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onClick != null) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            AperireNumberTicker(
                value = count,
                style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Serif),
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface,
            )
        }
    }
}
