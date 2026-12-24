package com.dollchestra.aperire.ui.discover

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.repo.InstalledExtensionRecord
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.extension.ClickableTag
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionCapabilities
import com.dollchestra.aperire.domain.extension.ExtensionDownloadRequest
import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.extension.FeedRequest
import com.dollchestra.aperire.domain.extension.FeedSpec
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.FilterGroupSpec
import com.dollchestra.aperire.domain.extension.FilterValueMap
import com.dollchestra.aperire.domain.extension.PagedResult
import com.dollchestra.aperire.domain.extension.RemoteBookBinding
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.domain.extension.ResolvedUrlMatch
import com.dollchestra.aperire.domain.extension.SearchRequest
import com.dollchestra.aperire.domain.extension.UserCollectionSpec
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class RemoteWorkLibraryStatus(
    val bookId: Long,
    val hasUnreadUpdate: Boolean,
)

@Immutable
data class DiscoverTabActivationRequest(
    val openSearch: Boolean = false,
    val focusKeyboard: Boolean = false,
)

@Immutable
data class DiscoverUiState(
    val extensions: List<InstalledExtensionRecord> = emptyList(),
    val selectedExtensionId: String? = null,
    val capabilities: ExtensionCapabilities? = null,
    val authStatus: ExtensionAuthStatus? = null,
    val activeFeedId: String? = null,
    val activeCollectionId: String? = null,
    val isSearchMode: Boolean = false,
    val searchQuery: String = "",
    val feedFilters: Map<String, FilterValueMap> = emptyMap(),
    val searchFilters: FilterValueMap = FilterValueMap(),
    val dynamicFilterOptions: Map<String, DynamicFilterOptionsState> = emptyMap(),
    val isFilterSheetVisible: Boolean = false,
    val filterSheetInitialFieldKey: String? = null,
    val works: List<RemoteWorkSummary> = emptyList(),
    val page: Int = 1,
    val nextCursor: String? = null,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: Throwable? = null,
    val loadMoreError: Throwable? = null,
    val libraryStatusByWorkKey: Map<String, RemoteWorkLibraryStatus> = emptyMap(),
    val isSelectionMode: Boolean = false,
    val selectedWorkIds: Set<String> = emptySet(),
) {
    val selectedExtension: InstalledExtensionRecord?
        get() = extensions.firstOrNull { it.manifest.id == selectedExtensionId }

    val activeFeed: FeedSpec?
        get() = if (activeCollectionId == null) {
            capabilities?.feeds?.firstOrNull { it.id == activeFeedId }
        } else {
            null
        }

    val activeCollection: UserCollectionSpec?
        get() = activeCollectionId?.let { id ->
            capabilities?.auth?.collections?.firstOrNull { it.id == id }
        }

    val isCollectionSignInRequired: Boolean
        get() = !isSearchMode && activeCollectionId != null && authStatus?.isLoggedIn != true

    val canPullToRefresh: Boolean
        get() = selectedExtensionId != null &&
            extensions.isNotEmpty() &&
            !isSelectionMode &&
            !isCollectionSignInRequired &&
            !isLoading

    val isBusy: Boolean
        get() = isLoading || isRefreshing || isLoadingMore

    val canLoadNextPage: Boolean
        get() = hasNextPage && !isBusy

    val hasActiveOrLoadingContent: Boolean
        get() = error == null && (works.isNotEmpty() || isLoading)

    val listScopeKey: String
        get() = "${selectedExtensionId.orEmpty()}|${if (isSearchMode) "search" else activeCollectionId ?: activeFeedId.orEmpty()}"

    val activeFilterSpecs: List<FilterFieldSpec>
        get() = when {
            isSearchMode -> capabilities?.searchFilters.orEmpty()
            activeCollectionId != null -> emptyList()
            else -> activeFeed?.filters.orEmpty()
        }

    val activeFilterGroups: List<FilterGroupSpec>
        get() = when {
            isSearchMode -> capabilities?.searchFilterGroups.orEmpty()
            activeCollectionId != null -> emptyList()
            else -> activeFeed?.filterGroups.orEmpty()
        }

    val activeFilterValues: FilterValueMap
        get() = if (isSearchMode) {
            searchFilters
        } else {
            activeFeedId?.let { feedFilters[it] } ?: buildDefaultFilters(activeFilterSpecs)
        }

    val activeFilterCount: Int
        get() = countActiveFilters(activeFilterSpecs, activeFilterValues, includeSort = false)

    val hasSheetFilters: Boolean
        get() = activeFilterSpecs.any { it.showsInSheet() }

    val activeFilterSummaries: List<ActiveFilterChipSummary>
        get() = buildActiveFilterSummaries(activeFilterSpecs, activeFilterValues, dynamicFilterOptions)

    fun libraryStatusFor(workId: String): RemoteWorkLibraryStatus? {
        val extId = selectedExtensionId ?: return null
        return libraryStatusByWorkKey[remoteWorkKey(extId, workId)]
    }
}

fun remoteWorkKey(extensionId: String, workId: String): String = "$extensionId::$workId"

class DiscoverViewModel(application: Application) : AndroidViewModel(application) {

    private val extensionRepository by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.extensionRepositoryManager(application)
    }
    private val downloadExecutor by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.extensionDownloadExecutor(application)
    }
    private val bookRepository by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.bookRepository(application)
    }
    private val transferManager by lazy(LazyThreadSafetyMode.NONE) {
        AppDataRegistry.transferManager(application)
    }

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private val _tabActivationRequests = MutableSharedFlow<DiscoverTabActivationRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val tabActivationRequests: SharedFlow<DiscoverTabActivationRequest> = _tabActivationRequests.asSharedFlow()

    private val _refreshErrors = MutableSharedFlow<Throwable>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val refreshErrors: SharedFlow<Throwable> = _refreshErrors.asSharedFlow()

    private val requestEpoch = AtomicLong(0L)
    private val authEpoch = AtomicLong(0L)
    private var loadJob: Job? = null
    private var authJob: Job? = null
    private val dynamicOptionJobs = HashMap<String, Job>()
    private var observersStarted = false
    private var initializedExtension = false

    private fun ensureObserversStarted() {
        if (observersStarted) return
        observersStarted = true
        observeExtensions()
        observeAuthStatuses()
        observeLibraryBindings()
    }

    fun ensureLoaded() {
        ensureObserversStarted()
        val state = _uiState.value
        if (state.selectedExtensionId != null && state.capabilities == null && !state.isLoading) {
            loadExtensionCapabilities(state.selectedExtensionId)
        }
    }

    fun selectExtension(extensionId: String) {
        ensureObserversStarted()
        if (_uiState.value.selectedExtensionId == extensionId && _uiState.value.capabilities != null) {
            return
        }
        loadJob?.cancel()
        requestEpoch.incrementAndGet()
        authJob?.cancel()
        dynamicOptionJobs.values.forEach { it.cancel() }
        dynamicOptionJobs.clear()
        _uiState.update {
            it.resetForExtensionSwitch(
                extensionId = extensionId,
                cachedAuthStatus = extensionRepository.cachedAuthStatus(extensionId),
            )
        }
        loadExtensionCapabilities(extensionId)
    }

    fun selectFeed(feedId: String) {
        val state = _uiState.value
        val isSameFeedActive = !state.isSearchMode && state.activeCollectionId == null && state.activeFeedId == feedId
        if (isSameFeedActive && state.hasActiveOrLoadingContent) {
            return
        }
        val feedSpec = state.capabilities?.feeds?.firstOrNull { it.id == feedId } ?: return
        val existingFilters = state.feedFilters[feedId] ?: buildDefaultFilters(feedSpec.filters)
        _uiState.update {
            it.resetForContextChange(loading = true).copy(
                isSearchMode = false,
                activeCollectionId = null,
                activeFeedId = feedId,
                feedFilters = it.feedFilters + (feedId to existingFilters),
            )
        }
        loadFirstPage()
    }

    fun selectCollection(collectionId: String) {
        val state = _uiState.value
        val isSameCollectionActive = !state.isSearchMode && state.activeCollectionId == collectionId
        if (isSameCollectionActive && state.hasActiveOrLoadingContent) {
            return
        }
        val collectionSpec = state.capabilities?.auth?.collections?.firstOrNull { it.id == collectionId } ?: return
        loadJob?.cancel()
        requestEpoch.incrementAndGet()
        val isLoggedIn = state.authStatus?.isLoggedIn == true
        val needsInitialAuthProbe = state.authStatus == null
        _uiState.update {
            it.resetForContextChange(loading = isLoggedIn || needsInitialAuthProbe).copy(
                isSearchMode = false,
                activeCollectionId = collectionSpec.id,
            )
        }
        if (isLoggedIn) {
            loadFirstPage()
        } else {
            refreshAuthStatus(loadCollectionIfAuthenticated = true)
        }
    }

    fun refreshAuthStatus(
        targetExtensionId: String? = _uiState.value.selectedExtensionId,
        loadCollectionIfAuthenticated: Boolean = true,
        force: Boolean = false,
    ) {
        val extId = targetExtensionId ?: return
        if (_uiState.value.selectedExtensionId != extId) return
        if (_uiState.value.capabilities?.auth == null) return
        authJob?.cancel()
        val epoch = authEpoch.incrementAndGet()
        authJob = viewModelScope.launch {
            val status = runCatching { extensionRepository.checkAuthStatus(extId, force = force) }
                .getOrElse { _uiState.value.authStatus ?: ExtensionAuthStatus(isLoggedIn = false) }
            if (epoch != authEpoch.get() || _uiState.value.selectedExtensionId != extId) return@launch
            applyObservedAuthStatus(status, loadCollectionIfAuthenticated)
        }
    }

    private fun applyObservedAuthStatus(
        status: ExtensionAuthStatus?,
        loadCollectionIfAuthenticated: Boolean,
    ) {
        val prev = _uiState.value
        val wasLoggedIn = prev.authStatus?.isLoggedIn == true
        val nowLoggedIn = status?.isLoggedIn == true
        if (prev.authStatus != status) {
            if (!nowLoggedIn && wasLoggedIn && prev.activeCollectionId != null) {
                _uiState.update { it.withSignedOutState() }
            } else {
                _uiState.update { it.copy(authStatus = status) }
            }
        }
        val current = _uiState.value
        val hasActiveCollection = current.activeCollectionId != null
        val shouldLoadCollection = nowLoggedIn && loadCollectionIfAuthenticated && hasActiveCollection
        val isConfirmedSignedOut = status != null && !nowLoggedIn
        if (shouldLoadCollection && (!wasLoggedIn || current.works.isEmpty())) {
            loadFirstPage()
        } else if (isConfirmedSignedOut && hasActiveCollection && current.isLoading) {
            _uiState.update { it.resetForContextChange(loading = false) }
        }
    }

    fun signOutCurrentExtension() {
        val state = _uiState.value
        val extId = state.selectedExtensionId ?: return
        val domains = state.capabilities?.auth?.cookieDomains.orEmpty()
        authJob?.cancel()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                extensionRepository.clearCookies(extId)
            }
            if (domains.isNotEmpty()) {
                clearWebViewCookiesForDomains(domains)
            }
            if (_uiState.value.selectedExtensionId != extId) return@launch
            _uiState.update { it.withSignedOutState() }
        }
    }

    fun enterSearchMode() {
        val state = _uiState.value
        if (state.capabilities?.supportsSearch != true) return
        val defaultSearchFilters = if (state.searchFilters == FilterValueMap()) {
            buildDefaultFilters(state.capabilities.searchFilters)
        } else {
            state.searchFilters
        }
        _uiState.update {
            it.resetForContextChange(loading = true).copy(
                isSearchMode = true,
                searchFilters = defaultSearchFilters,
            )
        }
        loadFirstPage()
    }

    fun exitSearchMode() {
        val state = _uiState.value
        if (!state.isSearchMode) return
        val needsCollectionSignIn = state.activeCollectionId != null && state.authStatus?.isLoggedIn != true
        if (needsCollectionSignIn) {
            loadJob?.cancel()
            requestEpoch.incrementAndGet()
        }
        _uiState.update {
            it.resetForContextChange(loading = !needsCollectionSignIn).copy(
                isSearchMode = false,
                isFilterSheetVisible = false,
                filterSheetInitialFieldKey = null,
            )
        }
        if (!needsCollectionSignIn) {
            loadFirstPage()
        }
    }

    fun openFilterSheet(initialFieldKey: String? = null) {
        if (!_uiState.value.hasSheetFilters) return
        _uiState.update {
            it.copy(
                isFilterSheetVisible = true,
                filterSheetInitialFieldKey = initialFieldKey,
            )
        }
    }

    fun dismissFilterSheet() {
        _uiState.update {
            it.copy(
                isFilterSheetVisible = false,
                filterSheetInitialFieldKey = null,
            )
        }
    }

    fun loadDynamicFilterOptions(
        fieldKey: String,
        filters: FilterValueMap = _uiState.value.activeFilterValues,
        query: String? = null,
        forceRefresh: Boolean = false,
    ) {
        val state = _uiState.value
        val extensionId = state.selectedExtensionId ?: return
        val spec = state.activeFilterSpecs.firstOrNull { it.key == fieldKey }
        val normalizedQuery = query?.trim()?.takeIf { it.isNotEmpty() }
        val contextKey = spec?.let { buildFilterContextKey(it, filters, normalizedQuery) }.orEmpty()
        val existing = state.dynamicFilterOptions[fieldKey]
        val matchesContext = existing != null && existing.contextKey == contextKey
        val hasCachedOrLoading = matchesContext && (existing.isLoading || existing.groups.isNotEmpty())
        if (!forceRefresh && hasCachedOrLoading) {
            return
        }
        val scope = if (state.isSearchMode) "search" else (state.activeFeedId ?: "search")
        dynamicOptionJobs[fieldKey]?.cancel()
        _uiState.update { current ->
            current.withDynamicFilterState(
                fieldKey,
                DynamicFilterOptionsState(
                    groups = if (matchesContext) existing.groups else emptyList(),
                    isLoading = true,
                    error = null,
                    contextKey = contextKey,
                ),
            )
        }
        dynamicOptionJobs[fieldKey] = viewModelScope.launch {
            val result = runCatching {
                extensionRepository.getFilterOptions(
                    extensionId = extensionId,
                    scope = scope,
                    fieldKey = fieldKey,
                    filters = filters,
                    query = normalizedQuery,
                )
            }
            if (_uiState.value.selectedExtensionId != extensionId) return@launch
            if (_uiState.value.dynamicFilterOptions[fieldKey]?.contextKey != contextKey) return@launch
            result.onSuccess { groups ->
                _uiState.update { it.withDynamicFilterSuccess(fieldKey, contextKey, groups) }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.withDynamicFilterFailure(fieldKey, contextKey, err) }
            }
        }
    }

    fun removeActiveFilterChip(summary: ActiveFilterChipSummary) {
        val state = _uiState.value
        val next = removeActiveFilterChip(
            specs = state.activeFilterSpecs,
            values = state.activeFilterValues,
            summary = summary,
        )
        applyFilters(next)
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun submitSearch() {
        _uiState.update { it.resetForContextChange(loading = true).copy(isSearchMode = true) }
        loadFirstPage()
    }

    fun updateSelectFilter(key: String, value: String) {
        val previous = _uiState.value.activeFilterValues
        applyFiltersInternal(
            nextRaw = previous.copy(select = previous.select + (key to value)),
            explicitChangedKeys = setOf(key),
        )
    }

    fun applyFilters(values: FilterValueMap) {
        val state = _uiState.value
        val changed = diffChangedFilterKeys(state.activeFilterSpecs, state.activeFilterValues, values)
        applyFiltersInternal(nextRaw = values, explicitChangedKeys = changed)
    }

    private fun applyFiltersInternal(
        nextRaw: FilterValueMap,
        explicitChangedKeys: Set<String>,
    ) {
        val state = _uiState.value
        val (sanitized, invalidatedDependents) = clearDependentFilterValues(
            specs = state.activeFilterSpecs,
            values = nextRaw,
            changedKeys = explicitChangedKeys,
        )
        invalidatedDependents.forEach { dynamicOptionJobs.remove(it)?.cancel() }
        if (state.isSearchMode) {
            _uiState.update {
                it.resetForContextChange(loading = true).copy(
                    searchFilters = sanitized,
                    dynamicFilterOptions = it.dynamicFilterOptions - invalidatedDependents,
                )
            }
        } else {
            val feedId = state.activeFeedId ?: return
            _uiState.update {
                it.resetForContextChange(loading = true).copy(
                    feedFilters = it.feedFilters + (feedId to sanitized),
                    dynamicFilterOptions = it.dynamicFilterOptions - invalidatedDependents,
                )
            }
        }
        loadFirstPage()
    }

    fun resetActiveFilters() {
        val state = _uiState.value
        applyFilters(resetFilterValuesPreservingSort(state.activeFilterSpecs, state.activeFilterValues))
    }

    fun enterSelectionMode(initialWorkId: String? = null) {
        if (_uiState.value.works.isEmpty()) return
        _uiState.update { it.withSelectionEntered(initialWorkId) }
    }

    fun toggleWorkSelection(workId: String) {
        _uiState.update { it.withWorkSelectionToggled(workId) }
    }

    fun selectAllLoadedWorks() {
        _uiState.update { it.withAllLoadedWorksSelected() }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedWorkIds = emptySet()) }
    }

    fun exitSelectionMode() {
        _uiState.update { it.copy(isSelectionMode = false, selectedWorkIds = emptySet()) }
    }

    fun enqueueSelectedWorks(): Int {
        val state = _uiState.value
        val extId = state.selectedExtensionId ?: return 0
        if (state.selectedWorkIds.isEmpty()) return 0
        val selectedWorks = state.works.filter { it.workId in state.selectedWorkIds }
        if (selectedWorks.isEmpty()) return 0
        val extName = state.selectedExtension?.manifest?.name ?: extId
        for (work in selectedWorks) {
            transferManager.enqueueExtensionDownload(
                buildWorkDownloadRequest(
                    work = work,
                    extensionId = extId,
                    extensionName = extName,
                    existingBookId = state.libraryStatusFor(work.workId)?.bookId,
                )
            )
        }
        exitSelectionMode()
        return selectedWorks.size
    }

    fun openSearchWithTag(extensionId: String, tag: ClickableTag) {
        initializedExtension = true
        _uiState.update {
            it.resetForContextChange(loading = true).copy(selectedExtensionId = extensionId)
        }
        ensureObserversStarted()
        _tabActivationRequests.tryEmit(
            DiscoverTabActivationRequest(openSearch = true, focusKeyboard = false),
        )
        loadJob?.cancel()
        val epoch = requestEpoch.incrementAndGet()
        loadJob = viewModelScope.launch {
            val caps = runCatching { extensionRepository.getCapabilities(extensionId) }.getOrNull()
            if (epoch != requestEpoch.get()) return@launch
            if (caps == null) {
                _uiState.update { it.copy(isLoading = false) }
                return@launch
            }
            val (query, resolvedFilters) = resolveTagSearchQueryAndFilters(tag, caps.searchFilters)
            _uiState.update {
                it.copy(
                    selectedExtensionId = extensionId,
                    capabilities = caps,
                    activeFeedId = it.activeFeedId ?: caps.feeds.firstOrNull()?.id,
                    activeCollectionId = null,
                    isSearchMode = true,
                    searchQuery = query,
                    searchFilters = resolvedFilters,
                    works = emptyList(),
                    page = 1,
                    nextCursor = null,
                    hasNextPage = false,
                )
            }
            if (caps.auth != null) {
                refreshAuthStatus(extensionId, loadCollectionIfAuthenticated = false)
            }
            fetchPageInternal(page = 1, append = false, epoch = epoch)
        }
    }

    fun refresh() {
        val state = _uiState.value
        val extId = state.selectedExtensionId ?: return
        if (state.capabilities == null) {
            loadExtensionCapabilities(extId)
        } else if (state.activeCollectionId != null && state.authStatus?.isLoggedIn != true) {
            refreshAuthStatus(extId, loadCollectionIfAuthenticated = true)
        } else {
            loadFirstPage(isPullRefresh = false)
        }
    }

    fun pullToRefresh() {
        val state = _uiState.value
        val extId = state.selectedExtensionId ?: return
        if (!state.canPullToRefresh || state.isRefreshing) return
        if (state.capabilities == null) {
            loadExtensionCapabilities(extId)
        } else {
            loadFirstPage(isPullRefresh = true)
        }
    }

    fun loadNextPage() {
        val state = _uiState.value
        if (!state.canLoadNextPage) return
        val epoch = requestEpoch.get()
        val nextPage = state.page + 1
        val cursor = state.nextCursor
        loadJob = viewModelScope.launch {
            fetchPageInternal(
                page = nextPage,
                cursor = cursor,
                append = true,
                isPullRefresh = false,
                epoch = epoch,
            )
        }
    }

    suspend fun resolveUrl(url: String): ResolvedUrlMatch? =
        runCatching { extensionRepository.matchUrl(url) }.getOrNull()

    private fun observeExtensions() {
        viewModelScope.launch {
            extensionRepository.installedExtensions.collect { rawList ->
                val list = rawList.filter { it.enabled }
                val currentSelected = _uiState.value.selectedExtensionId
                val nextSelected = when {
                    currentSelected != null && list.any { it.manifest.id == currentSelected } -> currentSelected
                    else -> list.firstOrNull()?.manifest?.id
                }
                val selectionChanged = nextSelected != currentSelected
                _uiState.update {
                    if (nextSelected == null) {
                        it.resetForContextChange(loading = false).copy(
                            extensions = emptyList(),
                            selectedExtensionId = null,
                            capabilities = null,
                            authStatus = null,
                            activeFeedId = null,
                            activeCollectionId = null,
                        )
                    } else {
                        it.copy(
                            extensions = list,
                            selectedExtensionId = nextSelected,
                        )
                    }
                }
                if (nextSelected == null) {
                    initializedExtension = false
                } else if (!initializedExtension || selectionChanged) {
                    initializedExtension = true
                    loadExtensionCapabilities(nextSelected)
                }
            }
        }
    }

    private fun observeAuthStatuses() {
        viewModelScope.launch {
            extensionRepository.authStatuses.collect { statuses ->
                val extId = _uiState.value.selectedExtensionId ?: return@collect
                if (_uiState.value.capabilities?.auth == null) return@collect
                applyObservedAuthStatus(
                    status = statuses[extId],
                    loadCollectionIfAuthenticated = true,
                )
            }
        }
    }

    private fun observeLibraryBindings() {
        viewModelScope.launch {
            combine(
                downloadExecutor.observeAllBindings(),
                bookRepository.observeAllBooksIncludingArchived(),
                ::buildLibraryStatusByWorkKey,
            ).collect { map ->
                _uiState.update { it.copy(libraryStatusByWorkKey = map) }
            }
        }
    }

    private fun loadExtensionCapabilities(extensionId: String) {
        loadJob?.cancel()
        val epoch = requestEpoch.incrementAndGet()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, loadMoreError = null) }
            val result = runCatching { extensionRepository.getCapabilities(extensionId) }
            if (epoch != requestEpoch.get()) return@launch
            result.onSuccess { caps ->
                val initialFeed = caps.feeds.firstOrNull()
                val initialFeedFilters = initialFeed?.let { mapOf(it.id to buildDefaultFilters(it.filters)) }.orEmpty()
                val initialSearchFilters = buildDefaultFilters(caps.searchFilters)
                _uiState.update {
                    it.copy(
                        capabilities = caps,
                        authStatus = if (caps.auth != null) extensionRepository.cachedAuthStatus(extensionId) else null,
                        activeFeedId = initialFeed?.id,
                        activeCollectionId = null,
                        feedFilters = initialFeedFilters,
                        searchFilters = initialSearchFilters,
                        isSearchMode = initialFeed == null && caps.supportsSearch,
                    )
                }
                if (caps.auth != null) {
                    refreshAuthStatus(extensionId, loadCollectionIfAuthenticated = false)
                }
                fetchPageInternal(page = 1, append = false, epoch = epoch)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(isLoading = false, error = err) }
            }
        }
    }

    private fun loadFirstPage(isPullRefresh: Boolean = false) {
        loadJob?.cancel()
        val epoch = requestEpoch.incrementAndGet()
        loadJob = viewModelScope.launch {
            fetchPageInternal(page = 1, append = false, isPullRefresh = isPullRefresh, epoch = epoch)
        }
    }

    private suspend fun fetchPageInternal(
        page: Int,
        cursor: String? = null,
        append: Boolean,
        isPullRefresh: Boolean = false,
        epoch: Long,
    ) {
        val state = _uiState.value
        val extensionId = state.selectedExtensionId ?: return
        _uiState.update { it.withPageLoading(append = append, isPullRefresh = isPullRefresh) }
        val result = runCatching {
            executeDiscoverPageFetch(
                engine = extensionRepository,
                extensionId = extensionId,
                state = state,
                page = page,
                cursor = cursor,
            )
        }
        if (epoch != requestEpoch.get()) return
        result.onSuccess { paged ->
            if (paged != null) {
                _uiState.update { current -> current.withPageSuccess(paged, append) }
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            if (err is ExtensionAuthRequiredException) {
                extensionRepository.markAuthExpired(extensionId)
            }
            val notifyRefreshError = isPullRefresh &&
                _uiState.value.works.isNotEmpty() &&
                err !is ExtensionAuthRequiredException
            _uiState.update { current -> current.withPageFailure(err, append, isPullRefresh) }
            if (notifyRefreshError) {
                _refreshErrors.tryEmit(err)
            }
        }
    }
}

private fun DiscoverUiState.withPageLoading(
    append: Boolean,
    isPullRefresh: Boolean,
): DiscoverUiState = when {
    append -> copy(isLoadingMore = true, loadMoreError = null)
    isPullRefresh -> copy(
        isRefreshing = true,
        isLoading = false,
        isLoadingMore = false,
        error = null,
        loadMoreError = null,
    )
    else -> copy(
        isLoading = true,
        isRefreshing = false,
        isLoadingMore = false,
        error = null,
        loadMoreError = null,
    )
}

private fun DiscoverUiState.resetForExtensionSwitch(
    extensionId: String,
    cachedAuthStatus: ExtensionAuthStatus? = null,
): DiscoverUiState =
    resetForContextChange(loading = true).copy(
        selectedExtensionId = extensionId,
        capabilities = null,
        authStatus = cachedAuthStatus,
        activeFeedId = null,
        activeCollectionId = null,
        isSearchMode = false,
        searchQuery = "",
        feedFilters = emptyMap(),
        searchFilters = FilterValueMap(),
        dynamicFilterOptions = emptyMap(),
        isFilterSheetVisible = false,
        filterSheetInitialFieldKey = null,
    )

private fun DiscoverUiState.withSignedOutState(): DiscoverUiState {
    val clearList = activeCollectionId != null
    return copy(
        authStatus = ExtensionAuthStatus(isLoggedIn = false),
        works = if (clearList) emptyList() else works,
        page = if (clearList) 1 else page,
        nextCursor = if (clearList) null else nextCursor,
        hasNextPage = if (clearList) false else hasNextPage,
        error = if (clearList) null else error,
        isSelectionMode = if (clearList) false else isSelectionMode,
        selectedWorkIds = if (clearList) emptySet() else selectedWorkIds,
    )
}

private fun DiscoverUiState.withSelectionEntered(initialWorkId: String?): DiscoverUiState = copy(
    isSelectionMode = true,
    selectedWorkIds = if (initialWorkId != null) selectedWorkIds + initialWorkId else selectedWorkIds,
)

private fun DiscoverUiState.withWorkSelectionToggled(workId: String): DiscoverUiState {
    val next = if (workId in selectedWorkIds) selectedWorkIds - workId else selectedWorkIds + workId
    return copy(
        isSelectionMode = next.isNotEmpty() || isSelectionMode,
        selectedWorkIds = next,
    )
}

private fun DiscoverUiState.withAllLoadedWorksSelected(): DiscoverUiState {
    val allIds = works.mapTo(LinkedHashSet(works.size)) { it.workId }
    return copy(isSelectionMode = allIds.isNotEmpty(), selectedWorkIds = allIds)
}

private fun DiscoverUiState.withDynamicFilterSuccess(
    fieldKey: String,
    contextKey: String,
    groups: List<com.dollchestra.aperire.domain.extension.FilterOptionGroup>,
): DiscoverUiState = withDynamicFilterState(
    fieldKey,
    DynamicFilterOptionsState(
        groups = groups,
        isLoading = false,
        error = null,
        contextKey = contextKey,
    ),
)

private fun DiscoverUiState.withDynamicFilterFailure(
    fieldKey: String,
    contextKey: String,
    err: Throwable,
): DiscoverUiState = withDynamicFilterState(
    fieldKey,
    DynamicFilterOptionsState(
        groups = if (dynamicFilterOptions[fieldKey]?.contextKey == contextKey) {
            dynamicFilterOptions[fieldKey]?.groups.orEmpty()
        } else {
            emptyList()
        },
        isLoading = false,
        error = err.message ?: err.javaClass.simpleName,
        contextKey = contextKey,
    ),
)

private suspend fun executeDiscoverPageFetch(
    engine: com.dollchestra.aperire.domain.extension.ExtensionEngine,
    extensionId: String,
    state: DiscoverUiState,
    page: Int,
    cursor: String?,
): PagedResult<RemoteWorkSummary>? = when {
    state.isSearchMode -> engine.search(
        extensionId = extensionId,
        request = SearchRequest(
            query = state.searchQuery.trim(),
            page = page,
            cursor = cursor,
            filters = state.searchFilters,
        ),
    )
    state.activeCollectionId != null -> engine.getUserCollection(
        extensionId = extensionId,
        collectionId = state.activeCollectionId,
        page = page,
        cursor = cursor,
    )
    else -> {
        val feedId = state.activeFeedId ?: state.capabilities?.feeds?.firstOrNull()?.id
        if (feedId == null) {
            null
        } else {
            engine.getFeed(
                extensionId = extensionId,
                request = FeedRequest(
                    feedId = feedId,
                    page = page,
                    cursor = cursor,
                    filters = state.feedFilters[feedId] ?: buildDefaultFilters(state.activeFilterSpecs),
                ),
            )
        }
    }
}

internal fun DiscoverUiState.resetForContextChange(loading: Boolean = false): DiscoverUiState = copy(
    works = emptyList(),
    page = 1,
    nextCursor = null,
    hasNextPage = false,
    isLoading = loading,
    isRefreshing = false,
    isLoadingMore = false,
    error = null,
    loadMoreError = null,
    isSelectionMode = false,
    selectedWorkIds = emptySet(),
)

private fun DiscoverUiState.withDynamicFilterState(
    fieldKey: String,
    state: DynamicFilterOptionsState,
): DiscoverUiState = copy(dynamicFilterOptions = dynamicFilterOptions + (fieldKey to state))

internal fun DiscoverUiState.withPageSuccess(
    paged: PagedResult<RemoteWorkSummary>,
    append: Boolean,
): DiscoverUiState {
    val merged = if (append) {
        val seen = works.mapTo(HashSet(works.size)) { it.workId }
        works + paged.items.filter { seen.add(it.workId) }
    } else {
        paged.items
    }
    return copy(
        works = merged,
        page = paged.page,
        nextCursor = paged.nextCursor,
        hasNextPage = paged.hasNextPage,
        isLoading = false,
        isRefreshing = false,
        isLoadingMore = false,
        error = null,
        loadMoreError = null,
    )
}

internal fun DiscoverUiState.withPageFailure(
    err: Throwable,
    append: Boolean,
    isPullRefresh: Boolean = false,
): DiscoverUiState {
    val updatedAuth = if (err is ExtensionAuthRequiredException) {
        ExtensionAuthStatus(isLoggedIn = false)
    } else {
        authStatus
    }
    return when {
        append -> copy(authStatus = updatedAuth, isLoadingMore = false, loadMoreError = err)
        err is ExtensionAuthRequiredException -> copy(
            authStatus = updatedAuth,
            works = emptyList(),
            page = 1,
            nextCursor = null,
            hasNextPage = false,
            isLoading = false,
            isRefreshing = false,
            error = err,
        )
        isPullRefresh && works.isNotEmpty() -> copy(
            authStatus = updatedAuth,
            isRefreshing = false,
        )
        else -> copy(
            authStatus = updatedAuth,
            isLoading = false,
            isRefreshing = false,
            error = err,
        )
    }
}

private fun buildWorkDownloadRequest(
    work: RemoteWorkSummary,
    extensionId: String,
    extensionName: String,
    existingBookId: Long?,
): ExtensionDownloadRequest = ExtensionDownloadRequest(
    spec = ExtensionDownloadSpec(
        extensionId = extensionId,
        extensionName = extensionName,
        remoteWorkId = work.workId,
        remoteUrl = work.webUrl,
        isIncrementalUpdate = existingBookId != null,
    ),
    displayTitle = work.title,
    existingBookId = existingBookId,
)

private fun resolveTagSearchQueryAndFilters(
    tag: ClickableTag,
    searchFilters: List<FilterFieldSpec>,
): Pair<String, FilterValueMap> {
    val defaultFilters = buildDefaultFilters(searchFilters)
    val key = tag.filterKey
    val value = tag.filterValue
    if (key.isNullOrBlank() || value.isNullOrBlank()) {
        return tag.label to defaultFilters
    }
    return when (searchFilters.firstOrNull { it.key == key }) {
        is FilterFieldSpec.Select -> "" to defaultFilters.copy(select = defaultFilters.select + (key to value))
        is FilterFieldSpec.Text -> "" to defaultFilters.copy(text = defaultFilters.text + (key to value))
        is FilterFieldSpec.Multi -> "" to defaultFilters.copy(include = defaultFilters.include + (key to listOf(value)))
        else -> value to defaultFilters
    }
}

private fun buildLibraryStatusByWorkKey(
    bindings: List<RemoteBookBinding>,
    books: List<Book>,
): Map<String, RemoteWorkLibraryStatus> {
    val bookIdByUuid = HashMap<String, Long>(books.size)
    for (book in books) {
        if (book.shelfState == ShelfState.ON_SHELF) {
            bookIdByUuid[book.bookUuid] = book.id
        }
    }
    val map = HashMap<String, RemoteWorkLibraryStatus>(bindings.size)
    for (binding in bindings) {
        val bookId = bookIdByUuid[binding.bookUuid] ?: continue
        map[remoteWorkKey(binding.extensionId, binding.remoteWorkId)] = RemoteWorkLibraryStatus(
            bookId = bookId,
            hasUnreadUpdate = binding.hasUnreadRemoteUpdate,
        )
    }
    return map
}
