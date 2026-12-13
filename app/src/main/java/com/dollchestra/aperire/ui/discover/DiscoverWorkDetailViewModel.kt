package com.dollchestra.aperire.ui.discover

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.extension.ExtensionCapabilities
import com.dollchestra.aperire.domain.extension.ExtensionDownloadRequest
import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.PagedResult
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class DiscoverWorkDetailUiState(
    val extensionId: String,
    val workId: String,
    val initialTitle: String,
    val manifest: ExtensionManifest? = null,
    val capabilities: ExtensionCapabilities? = null,
    val detail: RemoteWorkDetail? = null,
    val toc: List<RemoteTocNode> = emptyList(),
    val tocPage: Int = 1,
    val tocNextCursor: String? = null,
    val hasMoreToc: Boolean = false,
    val isLoadingMoreToc: Boolean = false,
    val tocLoadMoreError: Throwable? = null,
    val isLoading: Boolean = true,
    val error: Throwable? = null,
    val localBookId: Long? = null,
    val localBookUuid: String? = null,
    val cachedChapterIds: Set<String> = emptySet(),
    val allCategories: List<Category> = emptyList(),
    val bookCategories: List<Category> = emptyList(),
    val hasUnreadUpdate: Boolean = false,
    val isAddingToShelf: Boolean = false,
    val isRemovingFromShelf: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedChapterIds: Set<String> = emptySet(),
    val isReversedOrder: Boolean = false,
) {
    val episodes: List<RemoteTocNode>
        get() = toc.filter { !it.isGroup }

    val displayTitle: String
        get() = detail?.title?.takeIf { it.isNotBlank() } ?: initialTitle

    val supportsAuthorPage: Boolean
        get() = capabilities?.supportsAuthorPage == true && !detail?.authorId.isNullOrBlank()

    val cachedEpisodeCount: Int
        get() = episodes.count { it.id in cachedChapterIds }

    val isAllCachedOffline: Boolean
        get() = !hasMoreToc && episodes.isNotEmpty() && cachedEpisodeCount == episodes.size
}

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverWorkDetailViewModel(
    application: Application,
    private val extensionId: String,
    private val workId: String,
    initialTitle: String,
) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)
    private val downloadExecutor = AppDataRegistry.extensionDownloadExecutor(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)
    private val transferManager = AppDataRegistry.transferManager(application)

    private val _uiState = MutableStateFlow(
        DiscoverWorkDetailUiState(
            extensionId = extensionId,
            workId = workId,
            initialTitle = initialTitle,
        )
    )
    val uiState: StateFlow<DiscoverWorkDetailUiState> = _uiState.asStateFlow()

    val shelfBooksFlow: Flow<List<Book>>
        get() = bookRepository.getAllBooks()

    private val loadEpoch = AtomicLong(0L)
    private var loadJob: Job? = null
    private var tocLoadMoreJob: Job? = null

    init {
        observeCategories()
        observeLocalBookStatus()
        load()
    }

    fun load() {
        loadJob?.cancel()
        tocLoadMoreJob?.cancel()
        val epoch = loadEpoch.incrementAndGet()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isLoadingMoreToc = false,
                    tocLoadMoreError = null,
                    error = null,
                )
            }
            val result = runCatching {
                coroutineScope {
                    val manifestDeferred = async { extensionRepository.getManifest(extensionId) }
                    val capsDeferred = async { extensionRepository.getCapabilities(extensionId) }
                    val detailDeferred = async { extensionRepository.getWorkDetail(extensionId, workId) }
                    val tocPageDeferred = async {
                        extensionRepository.getTocPage(extensionId, workId, page = 1, cursor = null)
                    }
                    LoadedWorkBundle(
                        manifest = manifestDeferred.await(),
                        capabilities = capsDeferred.await(),
                        detail = detailDeferred.await(),
                        tocPage = tocPageDeferred.await(),
                    )
                }
            }
            if (epoch != loadEpoch.get()) return@launch
            result.onSuccess { bundle ->
                _uiState.update {
                    it.copy(
                        manifest = bundle.manifest,
                        capabilities = bundle.capabilities,
                        detail = bundle.detail,
                        toc = bundle.tocPage.items,
                        tocPage = bundle.tocPage.page,
                        tocNextCursor = bundle.tocPage.nextCursor,
                        hasMoreToc = bundle.tocPage.hasNextPage,
                        isLoadingMoreToc = false,
                        tocLoadMoreError = null,
                        isLoading = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(isLoading = false, error = err) }
            }
        }
    }

    fun loadMoreToc() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMoreToc || !state.hasMoreToc) return
        val epoch = loadEpoch.get()
        val nextPage = state.tocPage + 1
        val cursor = state.tocNextCursor
        tocLoadMoreJob?.cancel()
        tocLoadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMoreToc = true, tocLoadMoreError = null) }
            val result = runCatching {
                extensionRepository.getTocPage(
                    extensionId = extensionId,
                    workId = workId,
                    page = nextPage,
                    cursor = cursor,
                )
            }
            if (epoch != loadEpoch.get()) return@launch
            result.onSuccess { paged ->
                _uiState.update { current ->
                    val seen = current.toc.mapTo(HashSet(current.toc.size)) { node ->
                        if (node.isGroup) "group:${node.id}" else "ep:${node.id}"
                    }
                    val merged = current.toc + paged.items.filter { node ->
                        val key = if (node.isGroup) "group:${node.id}" else "ep:${node.id}"
                        seen.add(key)
                    }
                    current.copy(
                        toc = merged,
                        tocPage = maxOf(paged.page, nextPage),
                        tocNextCursor = paged.nextCursor,
                        hasMoreToc = paged.hasNextPage,
                        isLoadingMoreToc = false,
                        tocLoadMoreError = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(isLoadingMoreToc = false, tocLoadMoreError = err) }
            }
        }
    }

    fun toggleSelectionMode(preselectChapterId: String? = null) {
        _uiState.update { state ->
            if (state.isSelectionMode) {
                state.copy(isSelectionMode = false, selectedChapterIds = emptySet())
            } else {
                val initial = if (preselectChapterId != null) setOf(preselectChapterId) else emptySet()
                state.copy(isSelectionMode = true, selectedChapterIds = initial)
            }
        }
    }

    fun toggleChapterSelection(chapterId: String) {
        _uiState.update { state ->
            val next = if (chapterId in state.selectedChapterIds) {
                state.selectedChapterIds - chapterId
            } else {
                state.selectedChapterIds + chapterId
            }
            state.copy(selectedChapterIds = next)
        }
    }

    fun toggleVolumeSelection(groupId: String) {
        _uiState.update { state ->
            val groupEpisodeIds = state.toc
                .filter { !it.isGroup && it.groupId == groupId }
                .map { it.id }
            if (groupEpisodeIds.isEmpty()) return@update state
            val allSelected = groupEpisodeIds.all { it in state.selectedChapterIds }
            val next = if (allSelected) {
                state.selectedChapterIds - groupEpisodeIds.toSet()
            } else {
                state.selectedChapterIds + groupEpisodeIds
            }
            state.copy(isSelectionMode = true, selectedChapterIds = next)
        }
    }

    fun selectAllChapters() {
        _uiState.update { state ->
            state.copy(selectedChapterIds = state.episodes.mapTo(LinkedHashSet()) { it.id })
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedChapterIds = emptySet()) }
    }

    fun toggleReverseOrder() {
        _uiState.update { it.copy(isReversedOrder = !it.isReversedOrder) }
    }

    suspend fun addToShelf(categoryIds: List<Long> = emptyList()): Result<Long> {
        val state = _uiState.value
        if (state.localBookId != null) {
            return runCatching {
                categoryRepository.setBookCategories(state.localBookId, categoryIds)
                state.localBookId
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }
        }
        if (state.isAddingToShelf) return Result.failure(IllegalStateException("Already adding to shelf"))
        _uiState.update { it.copy(isAddingToShelf = true) }
        val result = runCatching {
            val bookId = downloadExecutor.addWorkToShelf(
                extensionId = extensionId,
                workId = workId,
                preloadedDetail = state.detail,
                preloadedToc = state.toc.takeIf { it.isNotEmpty() && !state.hasMoreToc },
                targetCategoryIds = categoryIds,
            )
            categoryRepository.setBookCategories(bookId, categoryIds)
            bookId
        }
        return result.fold(
            onSuccess = { bookId ->
                _uiState.update { it.copy(isAddingToShelf = false, localBookId = bookId) }
                Result.success(bookId)
            },
            onFailure = { err ->
                _uiState.update { it.copy(isAddingToShelf = false) }
                if (err is CancellationException) throw err
                Result.failure(err)
            },
        )
    }

    suspend fun updateBookCategories(categoryIds: List<Long>): Result<Unit> {
        val localBookId = _uiState.value.localBookId
            ?: return addToShelf(categoryIds).map {}
        return runCatching {
            categoryRepository.setBookCategories(localBookId, categoryIds)
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    fun createCategory(
        name: String,
        autoRule: CategoryAutoRule? = null,
    ) {
        val sanitized = Category.sanitizeName(name)
        if (sanitized.isEmpty()) return
        val localBookId = _uiState.value.localBookId
        viewModelScope.launch {
            val saved = categoryRepository.createCategory(
                name = sanitized,
                autoRule = autoRule,
            )
            if (localBookId != null) {
                categoryRepository.addBookToCategory(localBookId, saved.id)
            }
        }
    }

    suspend fun removeFromShelf(): Result<Unit> {
        val state = _uiState.value
        val localBookId = state.localBookId ?: return Result.success(Unit)
        if (state.isRemovingFromShelf) return Result.failure(IllegalStateException("Already removing from shelf"))
        _uiState.update { it.copy(isRemovingFromShelf = true) }
        val result = runCatching {
            bookRepository.archiveBook(localBookId)
        }
        return result.fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isRemovingFromShelf = false,
                        localBookId = null,
                        localBookUuid = null,
                        bookCategories = emptyList(),
                        hasUnreadUpdate = false,
                        cachedChapterIds = emptySet(),
                    )
                }
                Result.success(Unit)
            },
            onFailure = { err ->
                _uiState.update { it.copy(isRemovingFromShelf = false) }
                if (err is CancellationException) throw err
                Result.failure(err)
            },
        )
    }

    fun enqueueDownload(selectedOnly: Boolean): String? {
        val state = _uiState.value
        val detail = state.detail ?: return null
        val manifest = state.manifest
        val selectedIds = if (selectedOnly) {
            state.episodes.map { it.id }.filter { it in state.selectedChapterIds }.takeIf { it.isNotEmpty() }
                ?: return null
        } else {
            null
        }
        val spec = ExtensionDownloadSpec(
            extensionId = extensionId,
            extensionName = manifest?.name ?: extensionId,
            remoteWorkId = workId,
            remoteUrl = detail.webUrl,
            selectedChapterIds = selectedIds,
            isIncrementalUpdate = state.localBookId != null && !selectedOnly,
        )
        val taskId = transferManager.enqueueExtensionDownload(
            ExtensionDownloadRequest(
                spec = spec,
                displayTitle = detail.title,
                existingBookId = state.localBookId,
            )
        )
        if (selectedOnly) {
            _uiState.update { it.copy(isSelectionMode = false, selectedChapterIds = emptySet()) }
        }
        return taskId
    }

    private fun observeCategories() {
        viewModelScope.launch {
            categoryRepository.getAllCategories().collect { categories ->
                _uiState.update { it.copy(allCategories = categories) }
            }
        }
    }

    private fun observeLocalBookStatus() {
        viewModelScope.launch {
            combine(
                downloadExecutor.observeAllBindings(),
                bookRepository.observeAllBooksIncludingArchived(),
            ) { bindings, books ->
                val binding = bindings.firstOrNull {
                    it.extensionId == extensionId && it.remoteWorkId == workId
                } ?: return@combine null
                val book = books.firstOrNull {
                    it.bookUuid == binding.bookUuid && it.shelfState == ShelfState.ON_SHELF
                } ?: return@combine null
                Triple(book.id, book.bookUuid, binding.hasUnreadRemoteUpdate)
            }.flatMapLatest { triple ->
                if (triple == null) {
                    flowOf(LocalWorkSnapshot(null, null, false, emptySet(), emptyList()))
                } else {
                    val (bookId, bookUuid, hasUpdate) = triple
                    combine(
                        downloadExecutor.observeCachedChapterIds(bookUuid),
                        categoryRepository.getCategoriesForBook(bookId),
                    ) { cachedIds, categories ->
                        LocalWorkSnapshot(bookId, bookUuid, hasUpdate, cachedIds, categories)
                    }
                }
            }.collect { snapshot ->
                _uiState.update {
                    it.copy(
                        localBookId = snapshot.bookId,
                        localBookUuid = snapshot.bookUuid,
                        hasUnreadUpdate = snapshot.hasUnreadUpdate,
                        cachedChapterIds = snapshot.cachedChapterIds,
                        bookCategories = snapshot.categories,
                    )
                }
            }
        }
    }

    private data class LocalWorkSnapshot(
        val bookId: Long?,
        val bookUuid: String?,
        val hasUnreadUpdate: Boolean,
        val cachedChapterIds: Set<String>,
        val categories: List<Category>,
    )

    private class LoadedWorkBundle(
        val manifest: ExtensionManifest,
        val capabilities: ExtensionCapabilities,
        val detail: RemoteWorkDetail,
        val tocPage: PagedResult<RemoteTocNode>,
    )

    companion object {
        fun provideFactory(
            application: Application,
            extensionId: String,
            workId: String,
            initialTitle: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DiscoverWorkDetailViewModel(
                    application = application,
                    extensionId = extensionId,
                    workId = workId,
                    initialTitle = initialTitle,
                ) as T
            }
        }
    }
}
