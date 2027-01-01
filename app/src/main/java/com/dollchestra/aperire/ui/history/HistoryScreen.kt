package com.dollchestra.aperire.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireBotanicalAtmosphereBackdrop
import com.dollchestra.aperire.ui.designsystem.kit.AperireBotanicalAtmosphereForeground
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireBotanicalAtmosphereState
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val FALLBACK_ZINE_ITEM_HEIGHT_PX = 280f
private const val HERO_CARD_ITEM_COUNT = 1
private const val HISTORY_COVER_LOOKAHEAD_CLUSTERS = 4
private const val SMOOTH_JUMP_MAX_DISTANCE = 12
private const val PRE_SNAP_ITEM_OFFSET = 4
private const val ZINE_SPREAD_KEY_PREFIX = "zine_spread_"

@Composable
fun HistoryScreen(
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    viewModel: HistoryViewModel = viewModel(),
    onOpenBookDetail: (Long) -> Unit = {},
    onOpenStats: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    isAmbientActive: Boolean = true,
    scrollToTopController: AperireDockScrollToTopController? = null,
) {
    val uiState by viewModel.uiState.collectAsState()
    val locatorState by viewModel.locatorState.collectAsState()
    val timelineDateJump by viewModel.timelineDateJump.collectAsState()

    HistoryContent(
        timeline = uiState.timeline,
        statistics = uiState.statistics,
        progressMap = uiState.progressMap,
        skeuomorphicCover = uiState.skeuomorphicCover,
        showProgressIndicator = uiState.showProgressIndicator,
        locatorState = locatorState,
        timelineDateJump = timelineDateJump,
        onConsumeTimelineDateJump = viewModel::consumeTimelineDateJump,
        onOpenBook = onOpenBook,
        onOpenBookDetail = onOpenBookDetail,
        onOpenStats = onOpenStats,
        onPrewarmStats = viewModel::warmupStatsSummary,
        onPurgeBook = viewModel::purgeBook,
        actions = actions,
        isAmbientActive = isAmbientActive,
        scrollToTopController = scrollToTopController,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryContent(
    timeline: List<ReadingDayCluster>,
    statistics: ReadingStatisticsSummary,
    progressMap: Map<Long, ReadingProgress>,
    skeuomorphicCover: Boolean,
    showProgressIndicator: Boolean,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    locatorState: HistoryLocatorState = HistoryLocatorState(),
    timelineDateJump: HistoryTimelineDateJump? = null,
    onConsumeTimelineDateJump: (Long) -> Unit = {},
    onOpenBookDetail: (Long) -> Unit = {},
    onOpenStats: () -> Unit = {},
    onPrewarmStats: (() -> Unit)? = null,
    onPurgeBook: (Long) -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    isAmbientActive: Boolean = true,
    scrollToTopController: AperireDockScrollToTopController? = null,
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    AperireDockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
    )
    val formatters = rememberZineDateFormatters()
    var pendingPurgeBook by remember { mutableStateOf<Book?>(null) }
    val zineCallbacks = remember(progressMap, onOpenBook, onOpenBookDetail) {
        HistoryZineCallbacks(
            resumeChapterProvider = { bookId -> progressMap[bookId]?.resumeChapterIndex ?: 0 },
            onOpenBook = onOpenBook,
            onOpenBookDetail = onOpenBookDetail,
            onRequestPurgeBook = { book -> pendingPurgeBook = book },
        )
    }
    val horizontalSafePadding = AperireScaffoldDefaults.ContentHorizontalPadding
    val itemHeightsPx = remember { mutableMapOf<Int, Int>() }
    val scrollParallaxState = remember { mutableFloatStateOf(0f) }
    val atmosphereState = rememberAperireBotanicalAtmosphereState(enabled = isAmbientActive)
    val latestTimeOfDay = remember(timeline) {
        timeline.firstOrNull()?.nodes?.firstOrNull()?.timeOfDay ?: ReadingTimeOfDay.Day
    }
    val hasHistory = timeline.any { it.nodes.isNotEmpty() }
    var showCalendarDialog by rememberSaveable { mutableStateOf(false) }
    var calendarFocusedEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var handledCalendarOpenEpoch by remember { mutableLongStateOf(locatorState.calendarOpenEpoch) }
    var activeJumpJob by remember { mutableStateOf<Job?>(null) }

    fun jumpToTimelineDay(targetEpochDay: Long) {
        val visibleClusters = timeline.filter { it.nodes.isNotEmpty() }
        val targetClusterIndex = visibleClusters
            .indexOfFirst { it.dateEpochDay == targetEpochDay }
            .takeIf { it >= 0 }
            ?: visibleClusters.indexOfFirst { it.dateEpochDay <= targetEpochDay }
        if (targetClusterIndex >= 0) {
            activeJumpJob?.cancel()
            activeJumpJob = coroutineScope.launch {
                scrollToTimelineCluster(
                    listState = listState,
                    targetClusterIndex = targetClusterIndex,
                    totalClusters = visibleClusters.size,
                )
            }
        }
    }

    LaunchedEffect(locatorState.calendarOpenEpoch) {
        if (locatorState.calendarOpenEpoch > handledCalendarOpenEpoch) {
            handledCalendarOpenEpoch = locatorState.calendarOpenEpoch
            calendarFocusedEpochDay = resolveFocusedEpochDay(listState, timeline)
            showCalendarDialog = hasHistory
        }
    }

    LaunchedEffect(locatorState.jumpEpoch, locatorState.currentMatch?.dateEpochDay) {
        val targetMatch = locatorState.currentMatch ?: return@LaunchedEffect
        if (locatorState.jumpEpoch <= 0L) return@LaunchedEffect
        scrollToTimelineCluster(
            listState = listState,
            targetClusterIndex = targetMatch.clusterIndex,
            totalClusters = timeline.size,
        )
    }

    val latestOnConsumeTimelineDateJump by rememberUpdatedState(onConsumeTimelineDateJump)
    LaunchedEffect(timelineDateJump?.epoch, timeline.isNotEmpty()) {
        val jump = timelineDateJump ?: return@LaunchedEffect
        if (timeline.isEmpty()) return@LaunchedEffect
        latestOnConsumeTimelineDateJump(jump.epoch)
        jumpToTimelineDay(jump.epochDay)
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val historyCoverTargetSizePx = remember(density) {
        resolveCoverTargetSizePx(96.dp, density)
    }
    val latestActiveBookId = remember(timeline) {
        timeline.firstOrNull()?.nodes?.firstOrNull { it.book.isReadable }?.book?.id
    }
    LaunchedEffect(latestActiveBookId) {
        if (latestActiveBookId != null) {
            AppWarmupCoordinator.prewarmRecentBookMetadataOnce(context, latestActiveBookId)
        }
    }

    HistoryCoverPrefetchEffect(
        listState = listState,
        timeline = timeline,
        coverTargetSizePx = historyCoverTargetSizePx,
    )

    // 缓存已滚过条目的实测像素高度，确保变高 Zine 跨栏滚动视差连续平滑且不触发重组。
    LaunchedEffect(listState, timeline) {
        itemHeightsPx.clear()
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo.forEach { info ->
                itemHeightsPx[info.index] = info.size
            }
            val firstIdx = listState.firstVisibleItemIndex
            var offsetPx = listState.firstVisibleItemScrollOffset.toFloat()
            for (idx in 0 until firstIdx) {
                offsetPx += itemHeightsPx[idx]?.toFloat() ?: FALLBACK_ZINE_ITEM_HEIGHT_PX
            }
            offsetPx
        }.collect { offsetPx ->
            scrollParallaxState.floatValue = offsetPx
        }
    }

    AperireScaffold(
        title = stringResource(R.string.history_title),
        tier = AperireTopBarTier.Primary,
        actions = {
            IconButton(
                enabled = hasHistory,
                onClick = {
                    calendarFocusedEpochDay = resolveFocusedEpochDay(listState, timeline)
                    showCalendarDialog = true
                },
            ) {
                Icon(
                    imageVector = AperireIcons.CalendarMonth,
                    contentDescription = stringResource(R.string.history_calendar_open),
                )
            }
            actions()
        },
        featherEnabled = false,
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentWidth = AperireContentWidth.Custom(AdaptiveBreakpoints.EditorialContentMaxWidth),
        contentHorizontalPadding = 0.dp,
        modifier = modifier,
    ) { contentPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            AperireBotanicalAtmosphereBackdrop(
                state = atmosphereState,
                scrollOffsetPx = { scrollParallaxState.floatValue },
                timeOfDay = latestTimeOfDay,
            )

            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(0.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .aperireTopEdgeFade(
                        scrollOffsetPxProvider = { listState.headerFeatherScrollOffsetPx() },
                    )
            ) {
                item(key = "history_stats_hero_card", contentType = "history_stats_hero_card") {
                    HistoryStatsHeroCard(
                        summary = statistics,
                        atmosphereState = atmosphereState,
                        scrollParallaxPx = { scrollParallaxState.floatValue },
                        onOpenStats = onOpenStats,
                        onPrewarmStats = onPrewarmStats,
                        modifier = Modifier
                            .padding(horizontal = horizontalSafePadding)
                            .padding(top = 4.dp, bottom = 10.dp)
                    )
                }

                if (timeline.isEmpty()) {
                    item(key = "history_empty_garden", contentType = "empty_state") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalSafePadding)
                                .padding(top = 48.dp, bottom = 32.dp)
                        ) {
                            AperireEmptyState(
                                icon = AperireIcons.LocalFlorist,
                                title = stringResource(R.string.history_empty_title),
                                description = stringResource(R.string.history_empty_desc),
                                decoration = AperireEmptyStateDecoration.Reading,
                            )
                        }
                    }
                } else {
                    historyZineItems(
                        clusters = timeline,
                        listState = listState,
                        horizontalContentPadding = horizontalSafePadding,
                        skeuomorphicCover = skeuomorphicCover,
                        showProgressIndicator = showProgressIndicator,
                        formatters = formatters,
                        callbacks = zineCallbacks,
                        highlightedEpochDay = locatorState.currentMatch?.dateEpochDay,
                        highlightPulseEpoch = locatorState.jumpEpoch,
                    )

                    item(key = "history_zine_bottom_spacer") {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            if (timeline.isNotEmpty()) {
                AperireBotanicalAtmosphereForeground(
                    state = atmosphereState,
                    scrollOffsetPx = { scrollParallaxState.floatValue },
                    timeOfDay = latestTimeOfDay,
                )
            }
        }
    }

    if (showCalendarDialog && hasHistory) {
        val recordedDays = remember(timeline) {
            timeline.asSequence().filter { it.nodes.isNotEmpty() }.map { it.dateEpochDay }.toSet()
        }
        androidx.compose.runtime.key(recordedDays) {
            HistoryDatePicker(
                recordedDays = recordedDays,
                focusedDay = calendarFocusedEpochDay,
                onDismiss = { showCalendarDialog = false },
                onConfirm = { day ->
                    showCalendarDialog = false
                    jumpToTimelineDay(day)
                },
            )
        }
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

private suspend fun scrollToTimelineCluster(
    listState: LazyListState,
    targetClusterIndex: Int,
    totalClusters: Int,
) {
    val targetItemIndex = HERO_CARD_ITEM_COUNT + targetClusterIndex
    val currentIndex = listState.firstVisibleItemIndex
    if (abs(currentIndex - targetItemIndex) > SMOOTH_JUMP_MAX_DISTANCE) {
        val preSnapIndex = if (targetItemIndex > currentIndex) {
            (targetItemIndex - PRE_SNAP_ITEM_OFFSET).coerceAtLeast(0)
        } else {
            (targetItemIndex + PRE_SNAP_ITEM_OFFSET).coerceAtMost(totalClusters)
        }
        listState.scrollToItem(preSnapIndex)
    }
    listState.animateScrollToItem(index = targetItemIndex)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDatePicker(
    recordedDays: Set<Long>,
    focusedDay: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val dates = remember(recordedDays) { HistorySelectableDates(recordedDays) }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = dates.initialMillis(focusedDay),
        yearRange = dates.yearRange,
        selectableDates = dates,
    )
    val selectedDay = state.selectedDateMillis?.let(dates::recordedDay)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = selectedDay != null, onClick = { selectedDay?.let(onConfirm) }) {
                Text(stringResource(DesignSystemR.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignSystemR.string.action_cancel)) }
        },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
internal class HistorySelectableDates(private val days: Set<Long>) : SelectableDates {
    private val years = days.mapTo(mutableSetOf()) { LocalDate.ofEpochDay(it).year }
    val yearRange = years.min()..years.max()
    private val latest = days.max()

    // DatePicker uses midnight UTC for each local calendar date.
    fun initialMillis(focusedDay: Long?): Long = TimeUnit.DAYS.toMillis(focusedDay?.takeIf(days::contains) ?: latest)

    fun recordedDay(utcMillis: Long): Long? = Math.floorDiv(utcMillis, TimeUnit.DAYS.toMillis(1)).takeIf(days::contains)

    override fun isSelectableDate(utcTimeMillis: Long): Boolean = recordedDay(utcTimeMillis) != null

    override fun isSelectableYear(year: Int): Boolean = year in years
}

private fun resolveFocusedEpochDay(
    listState: LazyListState,
    timeline: List<ReadingDayCluster>,
): Long? {
    if (timeline.isEmpty()) return null
    val layout = listState.layoutInfo
    val spreadItems = layout.visibleItemsInfo.filter { info ->
        (info.key as? String)?.startsWith(ZINE_SPREAD_KEY_PREFIX) == true
    }
    val preferred = spreadItems.firstOrNull { info ->
        info.offset + info.size > layout.viewportStartOffset + 120
    } ?: spreadItems.firstOrNull()
    val parsedEpochDay = (preferred?.key as? String)
        ?.removePrefix(ZINE_SPREAD_KEY_PREFIX)
        ?.toLongOrNull()
    return parsedEpochDay ?: timeline.firstOrNull()?.dateEpochDay
}

@Composable
private fun HistoryCoverPrefetchEffect(
    listState: LazyListState,
    timeline: List<ReadingDayCluster>,
    coverTargetSizePx: IntSize,
) {
    val context = LocalContext.current
    LaunchedEffect(listState, timeline, coverTargetSizePx) {
        if (timeline.isEmpty()) return@LaunchedEffect
        var highestPrefetchedCluster = -1
        snapshotFlow {
            val lastVisibleItemIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 2
            (lastVisibleItemIdx - HERO_CARD_ITEM_COUNT).coerceAtLeast(0)
        }.collect { visibleClusterIdx ->
            val endExclusive = (visibleClusterIdx + HISTORY_COVER_LOOKAHEAD_CLUSTERS).coerceAtMost(timeline.size)
            if (endExclusive <= highestPrefetchedCluster + 1) return@collect
            val startCluster = (highestPrefetchedCluster + 1).coerceAtLeast(0)
            val coverFiles = buildList {
                for (clusterIdx in startCluster until endExclusive) {
                    timeline[clusterIdx].nodes.forEach { node ->
                        resolveCoverFileHandle(context, node.book.coverPath)?.let(::add)
                    }
                }
            }
            highestPrefetchedCluster = endExclusive - 1
            if (coverFiles.isNotEmpty()) {
                preloadBookCovers(context, coverFiles, targetSizePx = coverTargetSizePx)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HistoryContentPreview() {
    AperireTheme {
        HistoryContent(
            timeline = emptyList(),
            statistics = ReadingStatisticsSummary(),
            progressMap = emptyMap(),
            skeuomorphicCover = true,
            showProgressIndicator = true,
            onOpenBook = { _, _, _ -> }
        )
    }
}
