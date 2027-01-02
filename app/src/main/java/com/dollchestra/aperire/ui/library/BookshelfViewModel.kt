package com.dollchestra.aperire.ui.library

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.repo.ExtensionDownloadExecutor
import com.dollchestra.aperire.data.preferences.GroupAliasMergeSnapshot
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfAvailableSearchFacets
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfRefreshSummary
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchScope
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestion
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.RemoteUpdateBatchOutcome
import com.dollchestra.aperire.domain.library.RoamBookBand
import com.dollchestra.aperire.domain.library.bookshelfSearchScore
import com.dollchestra.aperire.domain.library.buildBookshelfDisplayItems
import com.dollchestra.aperire.domain.library.buildBookshelfSearchSuggestions
import com.dollchestra.aperire.domain.library.buildGroupBookDisplayItems
import com.dollchestra.aperire.domain.library.buildSubGroupDisplayItems
import com.dollchestra.aperire.domain.library.matchesDiscreteSearchFacets
import com.dollchestra.aperire.domain.library.matchesSearchEntityFilters
import com.dollchestra.aperire.domain.library.resolveAvailableSearchFacets
import com.dollchestra.aperire.domain.library.resolveCategorizedBookIds
import com.dollchestra.aperire.domain.library.resolveEffectiveCategoryBookMap
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy
import com.dollchestra.aperire.domain.library.sortBookshelfBooks
import com.dollchestra.aperire.domain.library.tokenizeSearchQuery
import com.dollchestra.aperire.domain.library.withEntityFilter
import com.dollchestra.aperire.domain.library.withoutEntityFilter
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class ActiveGroupKey(
    val type: BookshelfGroupBy,
    val key: String
)

data class BookshelfSearchLaunchRequest(
    val focusKeyboard: Boolean = false
)

@Immutable
data class BookshelfSearchBarState(
    val query: String = "",
    val filter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    val recentQueries: List<String> = emptyList(),
    val suggestions: List<BookshelfSearchSuggestion> = emptyList(),
    val availableFacets: BookshelfAvailableSearchFacets = BookshelfAvailableSearchFacets.EMPTY,
    val matchedCount: Int = 0
) {
    val isFiltering: Boolean
        get() = query.trim().isNotEmpty() || filter.hasFacetFilter
}

/**
 * 单个书架分类页面的渲染数据切片。
 */
@Immutable
data class BookshelfCategoryPageData(
    val books: List<Book> = emptyList(),
    val displayItems: List<BookshelfDisplayItem> = emptyList(),
    val roamBands: List<RoamBookBand> = emptyList(),
    val settings: BookshelfSettings = BookshelfSettings.DEFAULT,
)

@Immutable
data class BookshelfDrillDownState(
    val primaryGroup: BookGroup? = null,
    val primarySubItems: List<BookshelfDisplayItem> = emptyList(),
    val secondaryGroup: BookGroup? = null,
    val secondaryItems: List<BookshelfDisplayItem> = emptyList(),
) {
    val activeGroup: BookGroup? get() = secondaryGroup ?: primaryGroup
    val parentGroup: BookGroup? get() = if (secondaryGroup != null) primaryGroup else null

    companion object {
        val Empty = BookshelfDrillDownState()
    }
}

/**
 * 书架视图状态。
 */
@Immutable
data class BookshelfUiState(
    val books: List<Book> = emptyList(),
    val displayItems: List<BookshelfDisplayItem> = emptyList(),
    val categoryPages: Map<String, BookshelfCategoryPageData> = emptyMap(),
    val readingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    val uploadingBookProgressMap: Map<Long, Float?> = emptyMap(),
    val unreadUpdateBookUuids: Set<String> = emptySet(),
    val selectedCategory: BookshelfCategory = BookshelfCategory.All,
    val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
    val categoryBookCounts: Map<String, Int> = emptyMap(),
    val roomCategories: List<Category> = emptyList(),
    val manualCategoryBookMap: Map<Long, Set<Long>> = emptyMap(),
    val categorizedBookIds: Set<Long> = emptySet(),
    val aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    val settings: BookshelfSettings = BookshelfSettings(),
    val isInitialDataLoaded: Boolean = false,
    val isRefreshing: Boolean = false,
    val canPullToRefresh: Boolean = false,
    val activeGroupPath: List<ActiveGroupKey> = emptyList(),
    val drillDown: BookshelfDrillDownState? = null,
    val searchQuery: String = "",
    val searchFilter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
    val totalBookCount: Int = 0,
    val randomSortSeed: Long = BookshelfViewModel.DEFAULT_RANDOM_SORT_SEED,
) {
    fun pageDataFor(category: BookshelfCategory): BookshelfCategoryPageData {
        categoryPages[category.key]?.let { return it }
        if (category.key == selectedCategory.key) {
            return BookshelfCategoryPageData(
                books = books,
                displayItems = displayItems,
                settings = settings,
            )
        }
        return BookshelfCategoryPageData(
            settings = settings.resolveForCategory(category),
        )
    }
}

/**
 * 书架 ViewModel，负责聚合图书、分类、阅读进度及云同步/在线连载追更刷新。
 */
class BookshelfViewModel(application: Application) : AndroidViewModel(application) {

    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val bookManagementStore = AppDataRegistry.bookManagementSettingsStore(application)
    private val cloudSyncRepository by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.cloudSyncRepository(application)
    }
    private val extensionDownloadExecutor by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.extensionDownloadExecutor(application)
    }
    private val transferManager = AppDataRegistry.transferManager(application)

    private val _snapshot = MutableStateFlow(BookshelfSnapshot())

    private val _searchQuery = MutableStateFlow("")
    private val _searchFilter = MutableStateFlow(BookshelfSearchFilter.EMPTY)

    private val _indexLocale = MutableStateFlow(resolveBookshelfIndexLocale())
    private val _randomSortSeed = MutableStateFlow(DEFAULT_RANDOM_SORT_SEED)
    private val _pendingSelectedCategory = MutableStateFlow<PendingCategorySelection?>(null)
    private val categoryPersistMutex = Mutex()
    private val categorySelectionGeneration = AtomicLong(0L)
    private var startupCategoryApplied = false

    fun updateIndexLocale(indexLocale: BookshelfIndexLocale) {
        if (_indexLocale.value != indexLocale) {
            _indexLocale.value = indexLocale
        }
    }

    private val _searchLaunchRequests = MutableSharedFlow<BookshelfSearchLaunchRequest>(extraBufferCapacity = 2)
    val searchLaunchRequests: SharedFlow<BookshelfSearchLaunchRequest> = _searchLaunchRequests.asSharedFlow()

    private val readingProgressMap: StateFlow<Map<Long, ReadingProgress>> = bookRepository.getAllProgress()
        .map { progressMap ->
            progressMap.values
                .maxByOrNull { it.updatedAt }
                ?.let { recent ->
                    AppWarmupCoordinator.prewarmRecentBookMetadataOnce(getApplication(), recent.bookId)
                }
            progressMap
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyMap()
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchScope(scope: BookshelfSearchScope?) {
        _searchFilter.update { it.copy(scope = scope) }
    }

    fun addSearchEntityFilter(entity: BookshelfSearchEntityFilter) {
        val aliasIndex = GroupAliasIndex.build(rules = settingsStore.settingsState.value.groupAliasRules)
        _searchFilter.update { current ->
            current.withEntityFilter(
                entity = entity,
                aliasIndex = aliasIndex
            )
        }
        _searchQuery.value = ""
    }

    fun removeSearchEntityFilter(entity: BookshelfSearchEntityFilter) {
        val aliasIndex = GroupAliasIndex.build(rules = settingsStore.settingsState.value.groupAliasRules)
        _searchFilter.update { current ->
            current.withoutEntityFilter(
                entity = entity,
                aliasIndex = aliasIndex
            )
        }
    }

    /**
     * 从书籍详情等外部页面按具名元数据直跳书架搜索：复位钻取分组并切回全部分类，避免残留条件遮蔽关联书目。
     */
    fun openSearchWithEntity(entity: BookshelfSearchEntityFilter) {
        val cleaned = entity.value.trim()
        if (cleaned.isEmpty()) return
        val aliasIndex = GroupAliasIndex.build(rules = settingsStore.settingsState.value.groupAliasRules)
        _activeGroupPath.value = emptyList()
        _searchQuery.value = ""
        _searchFilter.value = BookshelfSearchFilter.EMPTY.withEntityFilter(
            entity = entity.copy(value = cleaned),
            aliasIndex = aliasIndex
        )
        if (_snapshot.value.selectedCategory != BookshelfCategory.All) {
            selectCategory(BookshelfCategory.All)
        }
        _searchLaunchRequests.tryEmit(BookshelfSearchLaunchRequest(focusKeyboard = false))
    }

    fun setReadingStatusFilter(status: BookshelfReadingStatusFilter?) {
        _searchFilter.update { it.copy(readingStatus = status) }
    }

    fun setFormatFilter(format: BookFormat?) {
        _searchFilter.update { it.copy(format = format) }
    }

    fun setOriginFilter(origin: BookImportOrigin?) {
        _searchFilter.update { it.copy(origin = origin) }
    }

    fun clearSearchFilters() {
        _searchFilter.value = BookshelfSearchFilter.EMPTY
    }

    fun clearSearch() {
        _searchQuery.value = ""
        _searchFilter.value = BookshelfSearchFilter.EMPTY
    }

    fun recordSearchHistory(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            settingsStore.addRecentSearchQuery(query)
        }
    }

    fun removeRecentSearchQuery(query: String) {
        viewModelScope.launch {
            settingsStore.removeRecentSearchQuery(query)
        }
    }

    init {
        val mirroredStartupKey = settingsStore.settingsState.value.startupCategoryKey
        val initialStartupGeneration = if (mirroredStartupKey != null) {
            val targetId = BookshelfCategory.Custom.parseIdOrNull(mirroredStartupKey)
            val generation = categorySelectionGeneration.incrementAndGet()
            _pendingSelectedCategory.value = PendingCategorySelection(
                targetId = targetId,
                generation = generation,
                persisted = false,
            )
            generation
        } else {
            0L
        }

        viewModelScope.launch {
            val needsProgressSortFlow = settingsStore.loadedSettingsFlow
                .map { currentSettings ->
                    currentSettings.effectiveSortBy == BookshelfSortBy.ReadingProgress ||
                        (currentSettings.rememberCategoryView &&
                            currentSettings.categoryViewConfigs.values.any {
                                it.effectiveSortBy == BookshelfSortBy.ReadingProgress
                            })
                }
                .distinctUntilChanged()

            // 将高频翻页进度折叠为离散阅读状态；仅在激活按阅读进度排序时才暴露千分比进度，避免其余排序下翻页触发书架重算。
            val booksWithStatusFlow = combine(
                bookRepository.getAllBooks(),
                readingProgressMap,
                needsProgressSortFlow,
            ) { allBooks, progressMap, needsProgressSort ->
                val statusMap = HashMap<Long, BookshelfReadingStatusFilter>(allBooks.size)
                val sortProgressMap = if (needsProgressSort) HashMap<Long, Float>(allBooks.size) else emptyMap()
                for (book in allBooks) {
                    val progress = progressMap[book.id]
                    statusMap[book.id] = book.resolveReadingStatus(progress)
                    if (needsProgressSort && progress != null) {
                        val quantized = (progress.readProgressPercent.coerceIn(0f, 1f) * 1000f).roundToInt() / 1000f
                        (sortProgressMap as MutableMap<Long, Float>)[book.id] = quantized
                    }
                }
                Triple(allBooks, statusMap, sortProgressMap)
            }.distinctUntilChanged()

            val searchCriteriaFlow = combine(
                _searchQuery,
                _searchFilter,
                _indexLocale,
            ) { query, filter, indexLocale ->
                SearchCriteria(
                    query = query.trim(),
                    filter = filter,
                    indexLocale = indexLocale,
                )
            }.distinctUntilChanged()

            // 仅将影响排序/分组/置顶/别名的组织配置接入重型计算管线；
            // viewMode、列数等纯呈现配置走下游 O(1) 轻量合流，非随机态隔离随机种子变更避免无关重算。
            val organizationConfigFlow = combine(
                settingsStore.loadedSettingsFlow,
                _randomSortSeed,
            ) { currentSettings, seed ->
                val orgSettings = currentSettings.forOrganizationComputation()
                val usesRandom = orgSettings.effectiveSortOrder == BookshelfSortOrder.Random ||
                    (orgSettings.rememberCategoryView &&
                        orgSettings.categoryViewConfigs.values.any { it.effectiveSortOrder == BookshelfSortOrder.Random })
                orgSettings to if (usesRandom) seed else 0L
            }.distinctUntilChanged()

            // 等待 Room 书库/分类与磁盘持久化配置全部就绪后按分类预构整份页面快照；
            // 选中分类切换与内容计算解耦，保证横向翻页期间相邻页立即可见且零重算。
            val contentSnapshotFlow = combine(
                booksWithStatusFlow,
                categoryRepository.getAllCategories(),
                categoryRepository.observeCategoryBookIdMap(),
                searchCriteriaFlow,
                organizationConfigFlow
            ) {
                (allBooks, readingStatusMap, sortProgressMap),
                categories,
                manualCategoryBookMap,
                criteria,
                (currentSettings, activeRandomSeed),
                ->
                val aliasIndex = GroupAliasIndex.build(rules = currentSettings.groupAliasRules)
                val normalizedTerms = tokenizeSearchQuery(criteria.query)
                val hasQueryOrEntity = normalizedTerms.isNotEmpty() || criteria.filter.entities.isNotEmpty()
                val hasDiscreteFacetFilter = criteria.filter.readingStatus != null ||
                    criteria.filter.format != null ||
                    criteria.filter.origin != null

                val scoreMap = if (normalizedTerms.isNotEmpty()) HashMap<Long, Int>() else emptyMap()
                val queryAndEntityMatchedBooks = if (!hasQueryOrEntity) {
                    allBooks
                } else {
                    allBooks.filter { book ->
                        if (!book.matchesSearchEntityFilters(criteria.filter.entities, aliasIndex = aliasIndex)) {
                            return@filter false
                        }
                        if (normalizedTerms.isEmpty()) return@filter true
                        val score = book.bookshelfSearchScore(
                            normalizedTerms = normalizedTerms,
                            aliasIndex = aliasIndex,
                            scope = criteria.filter.scope
                        )
                        if (score > 0) {
                            (scoreMap as MutableMap<Long, Int>)[book.id] = score
                            true
                        } else {
                            false
                        }
                    }
                }
                val searchMatchedBooks = if (!hasDiscreteFacetFilter) {
                    queryAndEntityMatchedBooks
                } else {
                    queryAndEntityMatchedBooks.filter { book ->
                        book.matchesDiscreteSearchFacets(
                            filter = criteria.filter,
                            resolvedReadingStatus = readingStatusMap[book.id]
                        )
                    }
                }

                val effectiveCategoryBookMap = resolveEffectiveCategoryBookMap(
                    books = allBooks,
                    categories = categories,
                    manualCategoryBookMap = manualCategoryBookMap,
                    readingStatusByBookId = readingStatusMap,
                    aliasIndex = aliasIndex
                )
                val categorizedBookIds = resolveCategorizedBookIds(
                    books = allBooks,
                    categories = categories,
                    manualCategoryBookMap = manualCategoryBookMap,
                    readingStatusByBookId = readingStatusMap,
                    aliasIndex = aliasIndex
                )

                val allCategories = BookshelfCategory.BUILT_IN + categories.map { BookshelfCategory.Custom(it.id, it.name) }
                val bucketResolver = androidBookshelfTextBucketResolver(criteria.indexLocale)
                val categoryPages = LinkedHashMap<String, BookshelfCategoryPageData>(allCategories.size)
                val counts = LinkedHashMap<String, Int>(allCategories.size)
                // 同 (sortBy, sortOrder) 仅排一次，自定义分类线性过滤保持有序。
                val sortedAllByOrderCache = HashMap<Pair<BookshelfSortBy, BookshelfSortOrder>, List<Book>>(4)
                for (category in allCategories) {
                    val effectiveSettings = currentSettings.resolveForCategory(category)
                    val categoryProgressForSort = if (effectiveSettings.effectiveSortBy == BookshelfSortBy.ReadingProgress) {
                        sortProgressMap
                    } else {
                        emptyMap()
                    }
                    val sortKey = effectiveSettings.effectiveSortBy to effectiveSettings.effectiveSortOrder
                    val sortedAllForOrder = sortedAllByOrderCache.getOrPut(sortKey) {
                        sortBookshelfBooks(
                            books = searchMatchedBooks,
                            sortBy = effectiveSettings.effectiveSortBy,
                            sortOrder = effectiveSettings.effectiveSortOrder,
                            indexLocale = criteria.indexLocale,
                            textBucketResolver = bucketResolver,
                            readingProgressByBookId = categoryProgressForSort,
                            relevanceScores = scoreMap,
                            randomSeed = activeRandomSeed,
                        )
                    }
                    val categoryBooks = when (category) {
                        is BookshelfCategory.All -> sortedAllForOrder
                        is BookshelfCategory.Custom -> {
                            val bookIds = effectiveCategoryBookMap[category.id].orEmpty()
                            if (bookIds.isEmpty()) emptyList()
                            else sortedAllForOrder.filter { it.id in bookIds }
                        }
                    }
                    val categoryDisplayItems = buildBookshelfDisplayItems(
                        books = categoryBooks,
                        settings = effectiveSettings,
                        aliasIndex = aliasIndex,
                        relevanceScores = scoreMap,
                        readingProgressByBookId = categoryProgressForSort,
                        indexLocale = criteria.indexLocale,
                        textBucketResolver = bucketResolver,
                        randomSeed = activeRandomSeed,
                    )
                    val categoryRoamBands = buildRoamBandsForPage(
                        displayItems = categoryDisplayItems,
                        settings = effectiveSettings,
                        aliasIndex = aliasIndex,
                        readingProgressByBookId = categoryProgressForSort,
                        indexLocale = criteria.indexLocale,
                        textBucketResolver = bucketResolver,
                        randomSeed = activeRandomSeed,
                    )
                    categoryPages[category.key] = BookshelfCategoryPageData(
                        books = categoryBooks,
                        displayItems = categoryDisplayItems,
                        roamBands = categoryRoamBands,
                        settings = effectiveSettings,
                    )
                    counts[category.key] = categoryBooks.size
                }

                BookshelfContentSnapshot(
                    allBooks = allBooks,
                    queryAndEntityMatchedBooks = queryAndEntityMatchedBooks,
                    readingStatusMap = readingStatusMap,
                    sortProgressMap = sortProgressMap,
                    effectiveCategoryBookMap = effectiveCategoryBookMap,
                    manualCategoryBookMap = manualCategoryBookMap,
                    categorizedBookIds = categorizedBookIds,
                    categoryPages = categoryPages,
                    categoryBookCounts = counts,
                    totalBookCount = allBooks.size,
                    roomCategories = categories,
                    allCategories = allCategories,
                    baseSettings = currentSettings,
                    aliasIndex = aliasIndex,
                    indexLocale = criteria.indexLocale,
                    searchFilter = criteria.filter,
                    trimmedQuery = criteria.query,
                    hasNormalizedTerms = normalizedTerms.isNotEmpty(),
                    randomSortSeed = activeRandomSeed,
                )
            }.flowOn(Dispatchers.Default)

            val effectiveSelectedCategoryIdFlow = combine(
                categoryRepository.observeSelectedCategoryId(),
                _pendingSelectedCategory,
            ) { dbSelectedId, pending ->
                if (pending != null && pending.persisted && dbSelectedId == pending.targetId) {
                    _pendingSelectedCategory.compareAndSet(pending, null)
                }
                pending?.targetId ?: dbSelectedId
            }.distinctUntilChanged()

            val selectedSnapshotFlow = combine(
                contentSnapshotFlow,
                effectiveSelectedCategoryIdFlow,
            ) { content, selectedCategoryId ->
                val selectedCat = if (selectedCategoryId == null) {
                    BookshelfCategory.All
                } else {
                    content.roomCategories.firstOrNull { it.id == selectedCategoryId }
                        ?.let { BookshelfCategory.Custom(it.id, it.name) }
                        ?: BookshelfCategory.All
                }
                val selectedPage = content.categoryPages[selectedCat.key]
                    ?: BookshelfCategoryPageData(
                        settings = content.baseSettings.resolveForCategory(selectedCat),
                    )
                val selectedCategoryBookIds = (selectedCat as? BookshelfCategory.Custom)
                    ?.let { content.effectiveCategoryBookMap[it.id].orEmpty() }
                val categoryAllBooks = if (selectedCategoryBookIds == null) {
                    content.allBooks
                } else {
                    content.allBooks.filter { it.id in selectedCategoryBookIds }
                }
                val categoryFacetCandidates = if (content.queryAndEntityMatchedBooks === content.allBooks) {
                    categoryAllBooks
                } else if (selectedCategoryBookIds == null) {
                    content.queryAndEntityMatchedBooks
                } else {
                    content.queryAndEntityMatchedBooks.filter { it.id in selectedCategoryBookIds }
                }
                val availableFacets = resolveAvailableSearchFacets(
                    scopeBooks = categoryAllBooks,
                    candidateBooks = categoryFacetCandidates,
                    filter = content.searchFilter,
                    readingStatusByBookId = content.readingStatusMap,
                )
                val suggestions = when {
                    content.hasNormalizedTerms -> buildBookshelfSearchSuggestions(
                        matchedBooks = selectedPage.books,
                        query = content.trimmedQuery,
                        aliasIndex = content.aliasIndex,
                        scope = content.searchFilter.scope,
                        excludedEntities = content.searchFilter.entities,
                    )
                    content.searchFilter.scope != null && content.searchFilter.scope != BookshelfSearchScope.Title ->
                        buildBookshelfSearchSuggestions(
                            matchedBooks = selectedPage.books,
                            query = "",
                            aliasIndex = content.aliasIndex,
                            scope = content.searchFilter.scope,
                            excludedEntities = content.searchFilter.entities,
                        )
                    else -> emptyList()
                }
                BookshelfSnapshot(
                    books = selectedPage.books,
                    displayItems = selectedPage.displayItems,
                    categoryPages = content.categoryPages,
                    categoryBookCounts = content.categoryBookCounts,
                    totalBookCount = content.totalBookCount,
                    roomCategories = content.roomCategories,
                    manualCategoryBookMap = content.manualCategoryBookMap,
                    categorizedBookIds = content.categorizedBookIds,
                    allCategories = content.allCategories,
                    selectedCategory = selectedCat,
                    settings = selectedPage.settings,
                    baseSettings = content.baseSettings,
                    aliasIndex = content.aliasIndex,
                    indexLocale = content.indexLocale,
                    sortProgressMap = content.sortProgressMap,
                    searchQuery = content.trimmedQuery,
                    searchFilter = content.searchFilter,
                    isInitialDataLoaded = true,
                    availableFacets = availableFacets,
                    searchSuggestions = suggestions,
                    randomSortSeed = content.randomSortSeed,
                )
            }.flowOn(Dispatchers.Default)

            // 视觉呈现配置在主线程 O(分类数) 直接合流，切 viewMode / 样式等操作 0ms 直达 UI 且无线程切换延迟
            combine(
                selectedSnapshotFlow,
                settingsStore.loadedSettingsFlow,
            ) { baseSnapshot, currentSettings ->
                val resolvedPages = LinkedHashMap<String, BookshelfCategoryPageData>(baseSnapshot.allCategories.size)
                for (category in baseSnapshot.allCategories) {
                    val existing = baseSnapshot.categoryPages[category.key] ?: BookshelfCategoryPageData()
                    resolvedPages[category.key] = existing.copy(
                        settings = currentSettings.resolveForCategory(category),
                    )
                }
                baseSnapshot.copy(
                    categoryPages = resolvedPages,
                    settings = currentSettings.resolveForCategory(baseSnapshot.selectedCategory),
                    baseSettings = currentSettings,
                )
            }.collect { snapshot ->
                if (!startupCategoryApplied) {
                    startupCategoryApplied = true
                    applyStartupCategoryIfNeeded(
                        startupCategoryKey = snapshot.baseSettings.startupCategoryKey,
                        roomCategories = snapshot.roomCategories,
                        initialStartupGeneration = initialStartupGeneration,
                    )
                }
                _snapshot.value = snapshot
                _activeGroupPath.update { path ->
                    reconcileActiveGroupPath(path, snapshot)
                }
                if (!launchSyncTriggered) {
                    launchSyncTriggered = true
                    prewarmInitialCovers(snapshot.displayItems)
                    triggerLaunchSyncIfEnabled()
                }
            }
        }
    }

    private fun applyStartupCategoryIfNeeded(
        startupCategoryKey: String?,
        roomCategories: List<Category>,
        initialStartupGeneration: Long,
    ) {
        if (categorySelectionGeneration.get() != initialStartupGeneration) return
        if (startupCategoryKey == null) {
            if (initialStartupGeneration > 0L) {
                _pendingSelectedCategory.value = null
            }
            return
        }
        val parsedId = BookshelfCategory.Custom.parseIdOrNull(startupCategoryKey)
        val resolvedTargetId = if (parsedId != null && roomCategories.any { it.id == parsedId }) {
            parsedId
        } else {
            null
        }
        val generation = categorySelectionGeneration.incrementAndGet()
        val pending = PendingCategorySelection(
            targetId = resolvedTargetId,
            generation = generation,
            persisted = false,
        )
        _pendingSelectedCategory.value = pending
        viewModelScope.launch {
            categoryPersistMutex.withLock {
                if (categorySelectionGeneration.get() != generation) return@withLock
                try {
                    categoryRepository.setSelectedCategoryId(resolvedTargetId)
                    _pendingSelectedCategory.compareAndSet(pending, pending.copy(persisted = true))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _pendingSelectedCategory.compareAndSet(pending, null)
                }
            }
        }
    }

    val searchBarState: StateFlow<BookshelfSearchBarState> = combine(
        _searchQuery,
        _searchFilter,
        settingsStore.recentSearchQueriesFlow,
        _snapshot.map { snap ->
            SearchBarSnapshotSlice(
                suggestions = snap.searchSuggestions,
                availableFacets = snap.availableFacets,
                matchedCount = snap.books.size
            )
        }.distinctUntilChanged()
    ) { query, filter, recent, slice ->
        BookshelfSearchBarState(
            query = query,
            filter = filter,
            recentQueries = recent,
            suggestions = slice.suggestions,
            availableFacets = slice.availableFacets,
            matchedCount = slice.matchedCount
        )
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfSearchBarState()
    )

    private val _isRefreshing = MutableStateFlow(false)
    private val _activeGroupPath = MutableStateFlow<List<ActiveGroupKey>>(emptyList())

    fun openPrimaryGroup(group: BookGroup) {
        if (group.bookCount <= 1) return
        _activeGroupPath.value = listOf(ActiveGroupKey(group.type, group.key))
    }

    fun openSecondaryGroup(group: BookGroup) {
        if (group.bookCount <= 1) return
        _activeGroupPath.update { current ->
            val primary = current.firstOrNull() ?: return@update current
            listOf(primary, ActiveGroupKey(group.type, group.key))
        }
    }

    fun popActiveGroup() {
        _activeGroupPath.update { current ->
            if (current.isEmpty()) current else current.dropLast(1)
        }
    }

    fun clearActiveGroup() {
        _activeGroupPath.value = emptyList()
    }

    private fun resolveDrillDown(
        path: List<ActiveGroupKey>,
        snapshot: BookshelfSnapshot,
    ): Pair<List<ActiveGroupKey>, BookshelfDrillDownState> {
        val primaryKey = path.firstOrNull() ?: return emptyList<ActiveGroupKey>() to BookshelfDrillDownState.Empty
        val primaryGroup = snapshot.displayItems
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .firstOrNull { it.group.type == primaryKey.type && it.group.key == primaryKey.key }
            ?.group
            ?: return emptyList<ActiveGroupKey>() to BookshelfDrillDownState.Empty

        val progressForSort = if (snapshot.settings.effectiveSortBy == BookshelfSortBy.ReadingProgress) {
            snapshot.sortProgressMap
        } else {
            emptyMap()
        }
        val primarySubItems = buildSubGroupDisplayItems(
            parentGroup = primaryGroup,
            settings = snapshot.settings,
            aliasIndex = snapshot.aliasIndex,
            readingProgressByBookId = progressForSort,
            indexLocale = snapshot.indexLocale,
            textBucketResolver = androidBookshelfTextBucketResolver(snapshot.indexLocale),
            randomSeed = snapshot.randomSortSeed,
        )

        val secondaryKey = path.getOrNull(1)
        val secondaryGroup = if (
            secondaryKey == null ||
            snapshot.settings.effectiveSubGroupBy == BookshelfGroupBy.None ||
            snapshot.settings.subGroupStyle != BookshelfSubGroupStyle.Folder
        ) {
            null
        } else {
            primarySubItems
                .filterIsInstance<BookshelfDisplayItem.Group>()
                .firstOrNull { it.group.type == secondaryKey.type && it.group.key == secondaryKey.key }
                ?.group
        }

        val reconciledPath = if (secondaryGroup != null) listOf(primaryKey, secondaryKey!!) else listOf(primaryKey)
        val secondaryItems = if (secondaryGroup != null) {
            buildGroupBookDisplayItems(secondaryGroup, snapshot.settings)
        } else {
            emptyList()
        }
        return reconciledPath to BookshelfDrillDownState(
            primaryGroup = primaryGroup,
            primarySubItems = primarySubItems,
            secondaryGroup = secondaryGroup,
            secondaryItems = secondaryItems,
        )
    }

    private fun reconcileActiveGroupPath(
        path: List<ActiveGroupKey>,
        snapshot: BookshelfSnapshot,
    ): List<ActiveGroupKey> = resolveDrillDown(path, snapshot).first

    private val uploadingBookProgressMap: StateFlow<Map<Long, Float?>> = transferManager.snapshot
        .map { it.activeUploadProgressByBookId() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyMap()
        )

    private val unreadUpdateBookUuids: StateFlow<Set<String>> = bookRepository.observeUnreadRemoteUpdateBookUuids()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptySet()
        )

    private val canPullToRefresh: StateFlow<Boolean> = combine(
        cloudSyncRepository.observeHasActiveService(),
        extensionDownloadExecutor.observeHasCheckableOnlineBooks(),
    ) { hasCloudSync, hasCheckableOnlineBooks ->
        hasCloudSync || hasCheckableOnlineBooks
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false,
    )

    private val resolvedDrillDownFlow: Flow<Pair<List<ActiveGroupKey>, BookshelfDrillDownState>> = combine(
        _snapshot,
        _activeGroupPath,
    ) { snap, path ->
        resolveDrillDown(path, snap)
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    val uiState: StateFlow<BookshelfUiState> = combine(
        _snapshot,
        combine(readingProgressMap, uploadingBookProgressMap, unreadUpdateBookUuids) { progress, uploads, unreadUpdates ->
            Triple(progress, uploads, unreadUpdates)
        },
        combine(_isRefreshing, canPullToRefresh) { refreshing, canRefresh -> refreshing to canRefresh },
        resolvedDrillDownFlow,
    ) { snap, (progressMap, uploadProgressMap, unreadUpdates), (refreshing, canRefresh), (reconciledPath, drillDown) ->
        BookshelfUiState(
            books = snap.books,
            displayItems = snap.displayItems,
            categoryPages = snap.categoryPages,
            readingProgressMap = progressMap,
            uploadingBookProgressMap = uploadProgressMap,
            unreadUpdateBookUuids = unreadUpdates,
            selectedCategory = snap.selectedCategory,
            allCategories = snap.allCategories,
            categoryBookCounts = snap.categoryBookCounts,
            roomCategories = snap.roomCategories,
            manualCategoryBookMap = snap.manualCategoryBookMap,
            categorizedBookIds = snap.categorizedBookIds,
            aliasIndex = snap.aliasIndex,
            settings = snap.settings,
            isInitialDataLoaded = snap.isInitialDataLoaded,
            isRefreshing = refreshing,
            canPullToRefresh = canRefresh,
            activeGroupPath = reconciledPath,
            drillDown = drillDown,
            searchQuery = snap.searchQuery,
            searchFilter = snap.searchFilter,
            totalBookCount = snap.totalBookCount,
            randomSortSeed = snap.randomSortSeed,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BookshelfUiState()
    )

    private val _refreshSummary = MutableSharedFlow<BookshelfRefreshSummary>(extraBufferCapacity = 4)
    val refreshSummary: SharedFlow<BookshelfRefreshSummary> = _refreshSummary.asSharedFlow()

    private var launchSyncTriggered = false
    private var syncJob: Job? = null
    private var activeSyncElevatedByUser = false

    fun refreshBookshelf() {
        if (!canPullToRefresh.value) return
        if (syncJob?.isActive == true) {
            if (!activeSyncElevatedByUser) {
                activeSyncElevatedByUser = true
                _isRefreshing.value = true
            }
            return
        }
        startBookshelfSync(silent = false)
    }

    private fun prewarmInitialCovers(items: List<BookshelfDisplayItem>) {
        if (items.isEmpty()) return
        val appContext = getApplication<Application>()
        val singleFiles = mutableListOf<File>()
        val collageFiles = mutableListOf<File>()
        collectDisplayItemCoverFiles(
            context = appContext,
            items = items,
            startIndex = 0,
            endExclusive = minOf(items.size, INITIAL_COVER_PREWARM_ITEM_COUNT),
            singleCoverFiles = singleFiles,
            collageTileFiles = collageFiles,
        )
        if (singleFiles.isNotEmpty()) {
            preloadBookCovers(appContext, singleFiles, targetSizePx = null)
        }
        if (collageFiles.isNotEmpty()) {
            preloadBookCovers(appContext, collageFiles, targetSizePx = INITIAL_COLLAGE_TILE_HINT_PX)
        }
    }

    private fun triggerLaunchSyncIfEnabled() {
        viewModelScope.launch {
            val mgmtSettings = bookManagementStore.settingsFlow.first()
            if (mgmtSettings.autoSyncOnLaunch && syncJob?.isActive != true) {
                startBookshelfSync(silent = true)
            }
        }
    }

    /**
     * 书架外部状态并行刷新（手动下拉与启动后台同步共用）：
     * 并发执行云同步快照拉取与扩展在线连载批量追更；本地文件自愈与解析器缓存失效交由开书按需处理。
     */
    private fun startBookshelfSync(silent: Boolean) {
        activeSyncElevatedByUser = !silent
        if (!silent) {
            _isRefreshing.value = true
        }

        syncJob = viewModelScope.launch {
            try {
                val (cloudSyncOutcome, remoteUpdateOutcome) = coroutineScope {
                    val cloudDeferred = async {
                        try {
                            cloudSyncRepository.pullActive(useAutoSyncScope = silent).fold(
                                onSuccess = { content ->
                                    if (content.isNullOrBlank()) CloudSyncOutcome.Skipped else CloudSyncOutcome.Success
                                },
                                onFailure = { error -> CloudSyncOutcome.Failed(error.message) },
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            CloudSyncOutcome.Failed(e.message)
                        }
                    }

                    val remoteDeferred = async {
                        try {
                            val cooldownMs = if (silent) {
                                ExtensionDownloadExecutor.SILENT_BATCH_UPDATE_COOLDOWN_MS
                            } else {
                                ExtensionDownloadExecutor.MANUAL_BATCH_UPDATE_COOLDOWN_MS
                            }
                            val result = extensionDownloadExecutor.checkAllOnShelfForUpdates(cooldownMs = cooldownMs)
                            if (result.checkedCount == 0 && result.failedCount == 0 && result.rateLimitedCount == 0) {
                                RemoteUpdateBatchOutcome.Skipped
                            } else {
                                RemoteUpdateBatchOutcome.Completed(
                                    checkedCount = result.checkedCount,
                                    updatedBookCount = result.updatedBookCount,
                                    failedCount = result.failedCount,
                                    rateLimitedCount = result.rateLimitedCount,
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            RemoteUpdateBatchOutcome.Failed(e.message)
                        }
                    }

                    cloudDeferred.await() to remoteDeferred.await()
                }

                val isSilent = !activeSyncElevatedByUser
                val summary = BookshelfRefreshSummary(
                    cloudSyncOutcome = cloudSyncOutcome,
                    remoteUpdateOutcome = remoteUpdateOutcome,
                    silent = isSilent,
                )

                if (!isSilent || summary.cloudSyncOutcome is CloudSyncOutcome.Failed) {
                    _refreshSummary.emit(summary)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val isSilent = !activeSyncElevatedByUser
                _refreshSummary.emit(
                    BookshelfRefreshSummary(
                        cloudSyncOutcome = CloudSyncOutcome.Failed(e.message),
                        silent = isSilent,
                    )
                )
            } finally {
                activeSyncElevatedByUser = false
                _isRefreshing.value = false
            }
        }
    }

    fun selectCategory(category: BookshelfCategory) {
        _activeGroupPath.value = emptyList()
        val targetId = (category as? BookshelfCategory.Custom)?.id
        val generation = categorySelectionGeneration.incrementAndGet()
        val pending = PendingCategorySelection(targetId = targetId, generation = generation, persisted = false)
        _pendingSelectedCategory.value = pending
        viewModelScope.launch {
            categoryPersistMutex.withLock {
                // 等待锁期间已有更新的分类选择时跳过过期写入，避免旧值回写 Room 触发回弹。
                if (categorySelectionGeneration.get() != generation) return@withLock
                try {
                    categoryRepository.setSelectedCategoryId(targetId)
                    _pendingSelectedCategory.compareAndSet(pending, pending.copy(persisted = true))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _pendingSelectedCategory.compareAndSet(pending, null)
                }
            }
        }
    }

    fun setViewMode(mode: BookshelfViewMode) {
        if (mode == BookshelfViewMode.Roam) {
            _activeGroupPath.value = emptyList()
        }
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateViewMode(mode) },
            updateCategory = { it.copy(viewMode = mode) }
        )
    }

    fun setGroupBy(groupBy: BookshelfGroupBy) {
        _activeGroupPath.value = emptyList()
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateGroupBy(groupBy) },
            updateCategory = { it.withGroupByForActiveView(groupBy) }
        )
    }

    fun setSubGroupBy(subGroupBy: BookshelfGroupBy) {
        _activeGroupPath.update { it.take(1) }
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSubGroupBy(subGroupBy) },
            updateCategory = { it.withSubGroupByForActiveView(subGroupBy) }
        )
    }

    fun setSubGroupStyle(style: BookshelfSubGroupStyle) {
        if (style != BookshelfSubGroupStyle.Folder) {
            _activeGroupPath.update { it.take(1) }
        }
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSubGroupStyle(style) },
            updateCategory = { it.copy(subGroupStyle = style) }
        )
    }

    fun setSortBy(sortBy: BookshelfSortBy) {
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSortBy(sortBy) },
            updateCategory = { it.withSortByForActiveView(sortBy) }
        )
    }

    fun setSortOrder(order: BookshelfSortOrder) {
        if (order == BookshelfSortOrder.Random && _snapshot.value.settings.effectiveSortOrder == BookshelfSortOrder.Random) {
            reshuffleRandomOrder()
            return
        }
        updateActiveViewOption(
            updateGlobal = { settingsStore.updateSortOrder(order) },
            updateCategory = { it.withSortOrderForActiveView(order) }
        )
    }

    fun reshuffleRandomOrder() {
        _randomSortSeed.update { it + 1L }
    }

    fun setRememberCategoryView(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateRememberCategoryView(enabled)
        }
    }

    private fun updateActiveViewOption(
        updateGlobal: suspend () -> Unit,
        updateCategory: (BookshelfCategoryViewConfig) -> BookshelfCategoryViewConfig
    ) {
        val selectedCategoryKey = _snapshot.value.selectedCategory.key
        val rememberPerCategory = settingsStore.settingsState.value.rememberCategoryView
        viewModelScope.launch {
            if (rememberPerCategory) {
                settingsStore.updateCategoryViewConfig(selectedCategoryKey, updateCategory)
            } else {
                updateGlobal()
            }
        }
    }

    fun addCategory(
        categoryName: String,
        autoRule: CategoryAutoRule? = null,
        selectAfterCreate: Boolean = true
    ) {
        val sanitized = Category.sanitizeName(categoryName)
        if (sanitized.isEmpty()) return
        if (selectAfterCreate) {
            _activeGroupPath.value = emptyList()
            categorySelectionGeneration.incrementAndGet()
            _pendingSelectedCategory.value = null
        }
        viewModelScope.launch {
            categoryPersistMutex.withLock {
                categoryRepository.createCategory(
                    name = sanitized,
                    autoRule = autoRule,
                    selectAfterCreate = selectAfterCreate
                )
            }
        }
    }

    fun updateCategory(
        categoryId: Long,
        name: String,
        autoRule: CategoryAutoRule? = null,
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        viewModelScope.launch {
            categoryPersistMutex.withLock {
                categoryRepository.updateCategory(
                    categoryId = categoryId,
                    newName = sanitized,
                    autoRule = autoRule,
                )
            }
        }
    }

    fun getCategoriesForBook(bookId: Long): Flow<List<Category>> =
        categoryRepository.getCategoriesForBook(bookId)

    fun deleteBooks(bookIds: Set<Long>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            bookRepository.archiveBooks(bookIds)
        }
    }

    fun markBooksAsFinished(bookIds: Set<Long>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            bookIds.forEach { bookId ->
                bookRepository.markAsFinished(bookId)
            }
        }
    }

    fun resetBooksProgress(bookIds: Set<Long>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            bookIds.forEach { bookId ->
                bookRepository.resetProgress(bookId)
            }
        }
    }

    fun updateBooksCategories(
        bookIds: Set<Long>,
        addCategoryIds: Set<Long>,
        removeCategoryIds: Set<Long>,
    ) {
        if (bookIds.isEmpty()) return
        if (addCategoryIds.isEmpty() && removeCategoryIds.isEmpty()) return
        viewModelScope.launch {
            categoryRepository.updateBooksCategoriesDelta(
                bookIds = bookIds,
                addCategoryIds = addCategoryIds,
                removeCategoryIds = removeCategoryIds,
            )
        }
    }

    suspend fun mergeGroups(
        scope: GroupAliasScope,
        canonicalName: String,
        sourceNames: List<String>
    ): GroupAliasMergeSnapshot {
        return settingsStore.mergeGroupAliasRules(
            scope = scope,
            canonicalName = canonicalName,
            sourceNames = sourceNames
        )
    }

    fun restoreGroupAliasMergeSnapshot(snapshot: GroupAliasMergeSnapshot) {
        viewModelScope.launch {
            settingsStore.restoreGroupAliasMergeSnapshot(snapshot)
        }
    }

    fun setPinnedItems(
        bookUuids: Set<String> = emptySet(),
        groups: Set<BookshelfPinnedGroup> = emptySet(),
        pinned: Boolean
    ) {
        if (bookUuids.isEmpty() && groups.isEmpty()) return
        viewModelScope.launch {
            settingsStore.setPinnedItems(
                bookUuids = bookUuids,
                groups = groups,
                pinned = pinned
            )
        }
    }

    private data class PendingCategorySelection(
        val targetId: Long?,
        val generation: Long,
        val persisted: Boolean = false,
    )

    private data class SearchCriteria(
        val query: String,
        val filter: BookshelfSearchFilter,
        val indexLocale: BookshelfIndexLocale,
    )

    private data class BookshelfContentSnapshot(
        val allBooks: List<Book>,
        val queryAndEntityMatchedBooks: List<Book>,
        val readingStatusMap: Map<Long, BookshelfReadingStatusFilter>,
        val sortProgressMap: Map<Long, Float>,
        val effectiveCategoryBookMap: Map<Long, Set<Long>>,
        val manualCategoryBookMap: Map<Long, Set<Long>>,
        val categorizedBookIds: Set<Long>,
        val categoryPages: Map<String, BookshelfCategoryPageData>,
        val categoryBookCounts: Map<String, Int>,
        val totalBookCount: Int,
        val roomCategories: List<Category>,
        val allCategories: List<BookshelfCategory>,
        val baseSettings: BookshelfSettings,
        val aliasIndex: GroupAliasIndex,
        val indexLocale: BookshelfIndexLocale,
        val searchFilter: BookshelfSearchFilter,
        val trimmedQuery: String,
        val hasNormalizedTerms: Boolean,
        val randomSortSeed: Long,
    )

    private data class SearchBarSnapshotSlice(
        val suggestions: List<BookshelfSearchSuggestion>,
        val availableFacets: BookshelfAvailableSearchFacets,
        val matchedCount: Int
    )

    private data class BookshelfSnapshot(
        val books: List<Book> = emptyList(),
        val displayItems: List<BookshelfDisplayItem> = emptyList(),
        val categoryPages: Map<String, BookshelfCategoryPageData> = emptyMap(),
        val categoryBookCounts: Map<String, Int> = emptyMap(),
        val totalBookCount: Int = 0,
        val roomCategories: List<Category> = emptyList(),
        val manualCategoryBookMap: Map<Long, Set<Long>> = emptyMap(),
        val categorizedBookIds: Set<Long> = emptySet(),
        val allCategories: List<BookshelfCategory> = BookshelfCategory.BUILT_IN,
        val selectedCategory: BookshelfCategory = BookshelfCategory.All,
        val settings: BookshelfSettings = BookshelfSettings.DEFAULT,
        val baseSettings: BookshelfSettings = BookshelfSettings.DEFAULT,
        val aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
        val indexLocale: BookshelfIndexLocale = BookshelfIndexLocale.Pinyin,
        val sortProgressMap: Map<Long, Float> = emptyMap(),
        val searchQuery: String = "",
        val searchFilter: BookshelfSearchFilter = BookshelfSearchFilter.EMPTY,
        val isInitialDataLoaded: Boolean = false,
        val availableFacets: BookshelfAvailableSearchFacets = BookshelfAvailableSearchFacets.EMPTY,
        val searchSuggestions: List<BookshelfSearchSuggestion> = emptyList(),
        val randomSortSeed: Long = DEFAULT_RANDOM_SORT_SEED,
    )

    companion object {
        const val DEFAULT_RANDOM_SORT_SEED = 17L
        private const val INITIAL_COVER_PREWARM_ITEM_COUNT = 12
        val INITIAL_COLLAGE_TILE_HINT_PX = IntSize(120, 170)
    }
}

private fun buildRoamBandsForPage(
    displayItems: List<BookshelfDisplayItem>,
    settings: BookshelfSettings,
    aliasIndex: GroupAliasIndex,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
    randomSeed: Long,
): List<RoamBookBand> {
    val activeGroupBy = settings.effectiveGroupBy
    if (activeGroupBy == BookshelfGroupBy.None || activeGroupBy.isRoamOnly || displayItems.isEmpty()) {
        return emptyList()
    }
    val bands = ArrayList<RoamBookBand>()
    val looseBooks = ArrayList<Book>()
    val seenBookIds = HashSet<Long>()
    for (item in displayItems) {
        when (item) {
            is BookshelfDisplayItem.Group -> {
                val orderedBooks = flattenGroupBooksForRoam(
                    group = item.group,
                    settings = settings,
                    aliasIndex = aliasIndex,
                    readingProgressByBookId = readingProgressByBookId,
                    indexLocale = indexLocale,
                    textBucketResolver = textBucketResolver,
                    randomSeed = randomSeed,
                ).filter { seenBookIds.add(it.id) }
                if (orderedBooks.isNotEmpty()) {
                    bands.add(
                        RoamBookBand(
                            key = "${item.group.type.name}:${item.group.key}",
                            books = orderedBooks,
                            isUngrouped = false,
                        )
                    )
                }
            }
            is BookshelfDisplayItem.SingleBook -> {
                if (seenBookIds.add(item.book.id)) {
                    looseBooks.add(item.book)
                }
            }
            is BookshelfDisplayItem.SectionHeader -> Unit
        }
    }
    if (looseBooks.isNotEmpty()) {
        bands.add(
            RoamBookBand(
                key = "${activeGroupBy.name}:ungrouped",
                books = looseBooks,
                isUngrouped = true,
            )
        )
    }
    return bands
}

private fun flattenGroupBooksForRoam(
    group: BookGroup,
    settings: BookshelfSettings,
    aliasIndex: GroupAliasIndex,
    readingProgressByBookId: Map<Long, Float>,
    indexLocale: BookshelfIndexLocale,
    textBucketResolver: BookshelfTextBucketResolver,
    randomSeed: Long,
): List<Book> {
    if (settings.effectiveSubGroupBy == BookshelfGroupBy.None) {
        return buildGroupBookDisplayItems(group, settings).map { it.book }
    }
    val subItems = buildSubGroupDisplayItems(
        parentGroup = group,
        settings = settings,
        aliasIndex = aliasIndex,
        readingProgressByBookId = readingProgressByBookId,
        indexLocale = indexLocale,
        textBucketResolver = textBucketResolver,
        randomSeed = randomSeed,
    )
    val flattened = ArrayList<Book>(group.books.size)
    for (subItem in subItems) {
        when (subItem) {
            is BookshelfDisplayItem.SingleBook -> flattened.add(subItem.book)
            is BookshelfDisplayItem.Group -> flattened.addAll(buildGroupBookDisplayItems(subItem.group, settings).map { it.book })
            is BookshelfDisplayItem.SectionHeader -> Unit
        }
    }
    return flattened
}

private fun BookshelfSettings.forOrganizationComputation(): BookshelfSettings {
    val activeGroupBy = effectiveGroupBy
    val activeSubGroupBy = effectiveSubGroupBy
    return BookshelfSettings(
        viewMode = if (activeGroupBy.isRoamOnly) BookshelfViewMode.Roam else BookshelfViewMode.Grid,
        groupAliasRules = groupAliasRules,
        pinnedBookUuids = pinnedBookUuids,
        pinnedGroups = pinnedGroups,
        groupBy = if (activeGroupBy.isRoamOnly) BookshelfGroupBy.None else activeGroupBy,
        subGroupBy = if (activeGroupBy.isRoamOnly) BookshelfGroupBy.None else activeSubGroupBy,
        subGroupStyle = subGroupStyle,
        sortBy = effectiveSortBy,
        sortOrder = effectiveSortOrder,
        roamGroupBy = if (activeGroupBy.isRoamOnly) activeGroupBy else null,
        rememberCategoryView = rememberCategoryView,
        categoryViewConfigs = if (rememberCategoryView) {
            categoryViewConfigs.mapValues { (_, config) ->
                val cfgGroupBy = config.effectiveGroupBy
                val cfgSubGroupBy = config.effectiveSubGroupBy
                BookshelfCategoryViewConfig(
                    viewMode = if (cfgGroupBy.isRoamOnly) BookshelfViewMode.Roam else BookshelfViewMode.Grid,
                    groupBy = if (cfgGroupBy.isRoamOnly) BookshelfGroupBy.None else cfgGroupBy,
                    subGroupBy = if (cfgGroupBy.isRoamOnly) BookshelfGroupBy.None else cfgSubGroupBy,
                    subGroupStyle = config.subGroupStyle,
                    sortBy = config.effectiveSortBy,
                    sortOrder = config.effectiveSortOrder,
                    roamGroupBy = if (cfgGroupBy.isRoamOnly) cfgGroupBy else null,
                )
            }
        } else {
            emptyMap()
        },
    )
}

internal fun collectDisplayItemCoverFiles(
    context: Context,
    items: List<BookshelfDisplayItem>,
    startIndex: Int,
    endExclusive: Int,
    singleCoverFiles: MutableList<File>,
    collageTileFiles: MutableList<File>,
    prefetchedIndices: MutableSet<Int>? = null,
) {
    for (index in startIndex until endExclusive) {
        if (prefetchedIndices != null && !prefetchedIndices.add(index)) continue
        when (val item = items[index]) {
            is BookshelfDisplayItem.SingleBook -> {
                resolveCoverFileHandle(context, item.book.coverPath)?.let(singleCoverFiles::add)
            }
            is BookshelfDisplayItem.Group -> {
                val previewBooks = item.group.books.take(4)
                if (previewBooks.size == 1) {
                    resolveCoverFileHandle(context, previewBooks[0].coverPath)?.let(singleCoverFiles::add)
                } else {
                    previewBooks.forEach { groupBook ->
                        resolveCoverFileHandle(context, groupBook.coverPath)?.let(collageTileFiles::add)
                    }
                }
            }
            is BookshelfDisplayItem.SectionHeader -> Unit
        }
    }
}
