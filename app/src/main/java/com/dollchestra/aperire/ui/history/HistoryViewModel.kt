package com.dollchestra.aperire.ui.history

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.HistoryDurationFilter
import com.dollchestra.aperire.domain.library.HistoryLocatorCriteria
import com.dollchestra.aperire.domain.library.HistoryMilestoneFilter
import com.dollchestra.aperire.domain.library.HistoryTimelineMatch
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.buildReadingTimeline
import com.dollchestra.aperire.domain.library.locateHistoryTimelineMatches
import com.dollchestra.aperire.domain.stats.ReadingStatisticsCorpus
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.calculateReadingStatistics
import com.dollchestra.aperire.domain.stats.prepareReadingStatisticsCorpus
import com.dollchestra.aperire.domain.stats.stepStatsAnchorDate
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Immutable
data class HistoryLocatorState(
    val criteria: HistoryLocatorCriteria = HistoryLocatorCriteria(),
    val matches: List<HistoryTimelineMatch> = emptyList(),
    val currentMatchIndex: Int = 0,
    val jumpEpoch: Long = 0L,
    val calendarOpenEpoch: Long = 0L,
) {
    val isActive: Boolean
        get() = criteria.isActive

    val currentMatch: HistoryTimelineMatch?
        get() = matches.getOrNull(currentMatchIndex)
}

@Immutable
data class HistoryTimelineDateJump(
    val epochDay: Long,
    val epoch: Long,
)

@Immutable
data class HistoryUiState(
    val timeline: List<ReadingDayCluster> = emptyList(),
    val statistics: ReadingStatisticsSummary = ReadingStatisticsSummary(),
    val progressMap: Map<Long, ReadingProgress> = emptyMap(),
    val skeuomorphicCover: Boolean = false,
    val showProgressIndicator: Boolean = true,
)

class HistoryViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val bookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application)

    private val _statsAnchorDate = MutableStateFlow(LocalDate.now())
    val statsAnchorDate: StateFlow<LocalDate> = _statsAnchorDate.asStateFlow()

    private val _locatorCriteria = MutableStateFlow(HistoryLocatorCriteria())
    private val _locatorMatchIndex = MutableStateFlow(0)
    private val _locatorJumpEpoch = MutableStateFlow(0L)
    private val _calendarOpenEpoch = MutableStateFlow(0L)
    private val _timelineDateJump = MutableStateFlow<HistoryTimelineDateJump?>(null)
    val timelineDateJump: StateFlow<HistoryTimelineDateJump?> = _timelineDateJump.asStateFlow()

    val uiState: StateFlow<HistoryUiState> = combine(
        bookRepository.observeAllBooksIncludingArchived(),
        bookRepository.observeReadingSessions(),
        bookRepository.getAllProgress(),
        bookshelfSettingsStore.settingsFlow,
    ) { allBooks, sessions, progressMap, settings ->
        val booksById = allBooks.associateBy { it.id }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        HistoryUiState(
            timeline = buildReadingTimeline(
                sessions = sessions,
                booksById = booksById,
                progressMap = progressMap,
                zone = zone,
            ),
            statistics = calculateReadingStatistics(
                sessions = sessions,
                booksById = booksById,
                progressMap = progressMap,
                nowMillis = now,
                zone = zone,
            ),
            progressMap = progressMap,
            skeuomorphicCover = settings.skeuomorphicCover,
            showProgressIndicator = settings.listProgressStyle.isVisible,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MS),
            initialValue = HistoryUiState(),
        )

    val locatorState: StateFlow<HistoryLocatorState> = combine(
        uiState,
        _locatorCriteria,
        _locatorMatchIndex,
        _locatorJumpEpoch,
        _calendarOpenEpoch,
    ) { state, criteria, matchIndex, jumpEpoch, calendarOpenEpoch ->
        val matches = locateHistoryTimelineMatches(state.timeline, criteria)
        val clampedIndex = if (matches.isEmpty()) 0 else matchIndex.coerceIn(0, matches.lastIndex)
        HistoryLocatorState(
            criteria = criteria,
            matches = matches,
            currentMatchIndex = clampedIndex,
            jumpEpoch = jumpEpoch,
            calendarOpenEpoch = calendarOpenEpoch,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MS),
        initialValue = HistoryLocatorState(),
    )

    // 两阶段统计管线：全量语料仅在底层数据变化时重建，翻阅历史周期/钻取日期仅做轻量锚点投影。
    private val statsCorpus: StateFlow<ReadingStatisticsCorpus?> = combine(
        combine(
            bookRepository.observeAllBooksIncludingArchived(),
            bookRepository.observeReadingSessions(),
            bookRepository.getAllProgress(),
        ) { allBooks, sessions, progressMap ->
            Triple(allBooks, sessions, progressMap)
        },
        combine(
            categoryRepository.getAllCategories(),
            categoryRepository.observeCategoryBookIdMap(),
        ) { categories, categoryBookIds ->
            categories to categoryBookIds
        },
    ) { (allBooks, sessions, progressMap), (categories, categoryBookIds) ->
        prepareReadingStatisticsCorpus(
            sessions = sessions,
            booksById = allBooks.associateBy { it.id },
            progressMap = progressMap,
            nowMillis = System.currentTimeMillis(),
            zone = ZoneId.systemDefault(),
            categories = categories,
            categoryBookIds = categoryBookIds,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MS),
            initialValue = null,
        )

    val statsSummary: StateFlow<ReadingStatisticsSummary> = combineTransform(
        statsCorpus,
        _statsAnchorDate,
    ) { corpus, anchorDate ->
        // 取消已过期锚点的投影，快速连点或回到当前周期时直接产出最新锚点结果。
        val projected = if (corpus == null) {
            ReadingStatisticsSummary()
        } else {
            calculateReadingStatistics(
                corpus = corpus,
                anchorDate = anchorDate,
            )
        }
        emit(projected)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_STOP_TIMEOUT_MS),
            initialValue = ReadingStatisticsSummary(),
        )

    private var timelineWarmupJob: Job? = null
    private var statsWarmupJob: Job? = null

    fun warmupTimeline() {
        if (timelineWarmupJob?.isActive == true) return
        timelineWarmupJob = viewModelScope.launch {
            withTimeoutOrNull(WARMUP_TIMEOUT_MS) {
                uiState.drop(1).first()
            }
        }
    }

    fun warmupStatsSummary() {
        if (statsWarmupJob?.isActive == true) return
        statsWarmupJob = viewModelScope.launch {
            withTimeoutOrNull(WARMUP_TIMEOUT_MS) {
                statsSummary.drop(1).first()
            }
        }
    }

    fun setStatsAnchorDate(date: LocalDate) {
        val today = LocalDate.now()
        _statsAnchorDate.value = date.coerceAtMost(today)
    }

    fun stepStatsPeriod(period: StatsPeriod, delta: Int) {
        val today = LocalDate.now()
        _statsAnchorDate.update { current ->
            stepStatsAnchorDate(
                anchorDate = current,
                period = period,
                delta = delta,
                today = today,
            )
        }
    }

    fun resetStatsAnchorToToday() {
        _statsAnchorDate.value = LocalDate.now()
    }

    fun updateLocatorQuery(query: String) {
        _locatorCriteria.update { it.copy(query = query) }
        _locatorMatchIndex.value = 0
        if (query.isNotBlank() || _locatorCriteria.value.isActive) {
            _locatorJumpEpoch.update { it + 1L }
        }
    }

    fun setLocatorTimeOfDay(timeOfDay: ReadingTimeOfDay?) {
        _locatorCriteria.update { it.copy(timeOfDay = timeOfDay) }
        _locatorMatchIndex.value = 0
        if (_locatorCriteria.value.isActive) {
            _locatorJumpEpoch.update { it + 1L }
        }
    }

    fun setLocatorMilestone(milestone: HistoryMilestoneFilter?) {
        _locatorCriteria.update { it.copy(milestone = milestone) }
        _locatorMatchIndex.value = 0
        if (_locatorCriteria.value.isActive) {
            _locatorJumpEpoch.update { it + 1L }
        }
    }

    fun setLocatorMinDuration(duration: HistoryDurationFilter?) {
        _locatorCriteria.update { it.copy(minDuration = duration) }
        _locatorMatchIndex.value = 0
        if (_locatorCriteria.value.isActive) {
            _locatorJumpEpoch.update { it + 1L }
        }
    }

    fun stepLocatorMatch(delta: Int) {
        val total = locatorState.value.matches.size
        if (total == 0) return
        _locatorMatchIndex.update { current -> (current + delta).mod(total) }
        _locatorJumpEpoch.update { it + 1L }
    }

    fun jumpToCurrentLocatorMatch() {
        if (locatorState.value.matches.isEmpty()) return
        _locatorJumpEpoch.update { it + 1L }
    }

    fun requestOpenCalendar() {
        _calendarOpenEpoch.update { it + 1L }
    }

    fun requestJumpToTimelineDate(epochDay: Long) {
        _timelineDateJump.update { prev ->
            HistoryTimelineDateJump(
                epochDay = epochDay,
                epoch = (prev?.epoch ?: 0L) + 1L,
            )
        }
    }

    fun consumeTimelineDateJump(epoch: Long) {
        _timelineDateJump.update { current ->
            if (current?.epoch == epoch) null else current
        }
    }

    fun clearLocator() {
        _locatorCriteria.value = HistoryLocatorCriteria()
        _locatorMatchIndex.value = 0
    }

    fun purgeBook(bookId: Long) {
        viewModelScope.launch {
            bookRepository.purgeBook(bookId)
        }
    }

    private companion object {
        const val SUBSCRIPTION_STOP_TIMEOUT_MS = 5_000L
        const val WARMUP_TIMEOUT_MS = 4_000L
    }
}
