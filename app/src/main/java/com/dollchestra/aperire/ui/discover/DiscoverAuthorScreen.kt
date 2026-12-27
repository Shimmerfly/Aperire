package com.dollchestra.aperire.ui.discover

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.extension.RemoteAuthorProfile
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptySectionCard
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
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

@Immutable
data class DiscoverAuthorUiState(
    val extensionId: String,
    val authorId: String,
    val initialAuthorName: String,
    val profile: RemoteAuthorProfile? = null,
    val works: List<RemoteWorkSummary> = emptyList(),
    val page: Int = 1,
    val nextCursor: String? = null,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: Throwable? = null,
    val libraryStatusByWorkKey: Map<String, RemoteWorkLibraryStatus> = emptyMap(),
) {
    val displayName: String
        get() = profile?.name?.takeIf { it.isNotBlank() } ?: initialAuthorName

    val isBusy: Boolean
        get() = isLoading || isRefreshing || isLoadingMore

    val canLoadNextPage: Boolean
        get() = hasNextPage && !isBusy
}

class DiscoverAuthorViewModel(
    application: Application,
    private val extensionId: String,
    private val authorId: String,
    initialAuthorName: String,
) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)
    private val downloadExecutor = AppDataRegistry.extensionDownloadExecutor(application)
    private val bookRepository = AppDataRegistry.bookRepository(application)

    private val _uiState = MutableStateFlow(
        DiscoverAuthorUiState(
            extensionId = extensionId,
            authorId = authorId,
            initialAuthorName = initialAuthorName,
        )
    )
    val uiState: StateFlow<DiscoverAuthorUiState> = _uiState.asStateFlow()

    private val _refreshErrors = MutableSharedFlow<Throwable>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val refreshErrors: SharedFlow<Throwable> = _refreshErrors.asSharedFlow()

    private val requestEpoch = AtomicLong(0L)
    private var loadJob: Job? = null

    init {
        observeLibraryBindings()
        loadPage(page = 1, append = false, isPullRefresh = false)
    }

    fun refresh() = loadPage(page = 1, append = false, isPullRefresh = false)

    fun pullToRefresh() {
        val state = _uiState.value
        if (state.isLoading || state.isRefreshing) return
        loadPage(page = 1, append = false, isPullRefresh = true)
    }

    fun loadNextPage() {
        if (!_uiState.value.canLoadNextPage) return
        loadPage(
            page = _uiState.value.page + 1,
            cursor = _uiState.value.nextCursor,
            append = true,
            isPullRefresh = false,
        )
    }

    private fun loadPage(
        page: Int,
        cursor: String? = null,
        append: Boolean,
        isPullRefresh: Boolean,
    ) {
        val epoch = if (append) {
            requestEpoch.get()
        } else {
            loadJob?.cancel()
            requestEpoch.incrementAndGet()
        }
        loadJob = viewModelScope.launch {
            _uiState.update {
                when {
                    append -> it.copy(isLoadingMore = true)
                    isPullRefresh -> it.copy(isRefreshing = true, isLoading = false, error = null)
                    else -> it.copy(isLoading = true, isRefreshing = false, error = null)
                }
            }
            val result = runCatching {
                extensionRepository.getAuthor(
                    extensionId = extensionId,
                    authorId = authorId,
                    page = page,
                    cursor = cursor,
                )
            }
            if (epoch != requestEpoch.get()) return@launch
            result.onSuccess { profile ->
                _uiState.update { current ->
                    val merged = if (append) {
                        val seen = current.works.mapTo(HashSet(current.works.size)) { it.workId }
                        current.works + profile.works.filter { seen.add(it.workId) }
                    } else {
                        profile.works
                    }
                    current.copy(
                        profile = profile,
                        works = merged,
                        page = page,
                        nextCursor = profile.nextCursor,
                        hasNextPage = profile.hasNextPage,
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        error = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val keepCurrentContent = isPullRefresh && _uiState.value.profile != null
                _uiState.update {
                    if (keepCurrentContent) {
                        it.copy(isRefreshing = false, isLoadingMore = false)
                    } else {
                        it.copy(isLoading = false, isRefreshing = false, isLoadingMore = false, error = err)
                    }
                }
                if (keepCurrentContent) {
                    _refreshErrors.tryEmit(err)
                }
            }
        }
    }

    private fun observeLibraryBindings() {
        viewModelScope.launch {
            combine(
                downloadExecutor.observeAllBindings(),
                bookRepository.observeAllBooksIncludingArchived(),
            ) { bindings, books ->
                val bookIdByUuid = books
                    .filter { it.shelfState == ShelfState.ON_SHELF }
                    .associate { it.bookUuid to it.id }
                bindings.mapNotNull { binding ->
                    val bookId = bookIdByUuid[binding.bookUuid] ?: return@mapNotNull null
                    remoteWorkKey(binding.extensionId, binding.remoteWorkId) to RemoteWorkLibraryStatus(
                        bookId = bookId,
                        hasUnreadUpdate = binding.hasUnreadRemoteUpdate,
                    )
                }.toMap()
            }.collect { map ->
                _uiState.update { it.copy(libraryStatusByWorkKey = map) }
            }
        }
    }

    companion object {
        fun provideFactory(
            application: Application,
            extensionId: String,
            authorId: String,
            initialAuthorName: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return DiscoverAuthorViewModel(
                    application = application,
                    extensionId = extensionId,
                    authorId = authorId,
                    initialAuthorName = initialAuthorName,
                ) as T
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DiscoverAuthorScreen(
    viewModel: DiscoverAuthorViewModel,
    onBack: () -> Unit,
    onOpenWorkDetail: (extensionId: String, workId: String, title: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }
    val pullRefreshState = rememberPullToRefreshState()
    val listState = rememberLazyListState()

    LaunchedEffect(viewModel) {
        viewModel.refreshErrors.collect { err ->
            val result = snackbarHostState.showSnackbar(
                message = resolveDiscoverErrorMessage(context, err),
                actionLabel = currentResources.getString(R.string.discover_retry),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.pullToRefresh()
            }
        }
    }

    AperireScaffold(
        title = state.displayName.ifBlank { stringResource(R.string.discover_author_title) },
        modifier = modifier,
        onBack = onBack,
        featherEnabled = false,
        contentWidth = AperireContentWidth.Readable,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            val webUrl = state.profile?.webUrl
            if (!webUrl.isNullOrBlank()) {
                AperireToggleIconButton(
                    icon = AperireIcons.OpenInNew,
                    contentDescription = stringResource(R.string.discover_work_open_in_browser),
                    tooltip = stringResource(R.string.discover_work_open_in_browser),
                    onClick = { openExternalBrowser(context, webUrl) },
                )
            }
        },
    ) { contentPadding ->
        val profile = state.profile
        val error = state.error

        when {
            state.isLoading && profile == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    ContainedLoadingIndicator()
                }
            }

            error != null && profile == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    AperireEmptyState(
                        title = stringResource(R.string.discover_error_title),
                        description = resolveDiscoverErrorMessage(context, error),
                        icon = AperireIcons.ErrorOutline,
                        decoration = AperireEmptyStateDecoration.Interrupted,
                        tone = AperireEmptyStateTone.Error,
                        action = {
                            Button(onClick = viewModel::refresh, shape = PillShape) {
                                Text(stringResource(R.string.discover_retry))
                            }
                        },
                    )
                }
            }

            else -> {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = viewModel::pullToRefresh,
                    state = pullRefreshState,
                    enabled = !state.isLoading,
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullRefreshState,
                            isRefreshing = state.isRefreshing,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = contentPadding.calculateTopPadding()),
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    LazyColumn(
                        state = listState,
                        contentPadding = contentPadding,
                        modifier = Modifier
                            .fillMaxSize()
                            .aperireTopEdgeFade(
                                scrollOffsetPxProvider = { listState.headerFeatherScrollOffsetPx() },
                            ),
                    ) {
                        if (profile != null) {
                            item(key = "author_header") {
                                AperireSegmentedGroup(
                                    modifier = Modifier.padding(bottom = AperireListSpacing.SectionGap),
                                ) {
                                    item(key = "author_profile") {
                                        AperireSegmentedListItem(
                                            leadingContent = {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.size(48.dp),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = AperireIcons.Person,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(26.dp),
                                                        )
                                                    }
                                                }
                                            },
                                            content = {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(
                                                        text = profile.name,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                    val bio = profile.bio
                                                    if (!bio.isNullOrBlank()) {
                                                        Text(
                                                            text = bio,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "author_works_header") {
                            AperireSectionHeader(title = stringResource(R.string.discover_author_works))
                        }

                        if (state.works.isEmpty()) {
                            item(key = "author_works_empty") {
                                AperireEmptySectionCard(
                                    title = stringResource(R.string.discover_author_empty_works),
                                    icon = AperireIcons.MenuBook,
                                )
                            }
                        } else {
                            segmentedGroup(
                                keyPrefix = "author_works",
                                bottomSpacing = AperireListSpacing.BlockGap,
                            ) {
                                state.works.forEachIndexed { index, work ->
                                    item(key = work.workId) {
                                        if (state.canLoadNextPage && index >= state.works.lastIndex - 2) {
                                            LaunchedEffect(state.page, state.works.size) {
                                                viewModel.loadNextPage()
                                            }
                                        }
                                        RemoteWorkSegmentedRow(
                                            work = work,
                                            libraryStatus = state.libraryStatusByWorkKey[remoteWorkKey(state.extensionId, work.workId)],
                                            onClick = { onOpenWorkDetail(state.extensionId, work.workId, work.title) },
                                        )
                                    }
                                }
                            }

                            if (state.isLoadingMore || state.hasNextPage) {
                                item(key = "author_footer") {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                    ) {
                                        if (state.isLoadingMore) {
                                            CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                                        } else {
                                            TextButton(onClick = viewModel::loadNextPage, shape = PillShape) {
                                                Text(stringResource(R.string.discover_load_more))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
