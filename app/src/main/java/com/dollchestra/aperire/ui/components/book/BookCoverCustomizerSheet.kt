@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.components.book

import androidx.annotation.StringRes
import androidx.collection.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.storage.BitmapScaleMode
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.CoverSearchQueryBuilder
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireDirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.defaultListContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// region 1. 入口与会话状态

private const val COVER_THUMB_CACHE_SIZE = 64
private const val COVER_FULL_CACHE_SIZE = 12
private const val COVER_THUMB_REQ_W = 280
private const val COVER_THUMB_REQ_H = 400
private const val COVER_FULL_REQ_W = 1080
private const val COVER_FULL_REQ_H = 1540
private const val SKELETON_ITEM_COUNT = 6

private val COVER_GRID_MIN_CELL_SIZE = 104.dp
private val COVER_CARD_SHAPE = RoundedCornerShape(12.dp)
private val COVER_PREVIEW_SHAPE = RoundedCornerShape(14.dp)
private val COVER_HEADER_MIN_HEIGHT = 40.dp
private val COVER_ACTION_BUTTON_HEIGHT = 48.dp

private sealed interface CoverCustomizerRoute {
    data object Gallery : CoverCustomizerRoute
    data class Preview(val candidateId: String) : CoverCustomizerRoute
}

private enum class CoverPreviewMode {
    Full,
    Compare,
}

private sealed interface CoverSearchUiState {
    data object Idle : CoverSearchUiState
    data object Loading : CoverSearchUiState
    data class Success(val items: List<RemoteCoverCandidate>) : CoverSearchUiState
    data class Error(val message: String?) : CoverSearchUiState
}

@Composable
internal fun BookCoverCustomizerSheet(
    visible: Boolean,
    book: Book,
    isApplyingCover: Boolean,
    applyingCandidateId: String?,
    onPickLocalImage: () -> Unit,
    onRestoreOriginalCover: () -> Unit,
    onSearchRemoteCovers: suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>,
    onLoadRemotePreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onSelectRemoteCandidate: (RemoteCoverCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return

    val keyboardController = LocalSoftwareKeyboardController.current
    val session = rememberCoverCustomizerSessionState(
        book = book,
        onSearchRemoteCovers = onSearchRemoteCovers,
    )
    var routeStack by remember(book.id) {
        mutableStateOf<List<CoverCustomizerRoute>>(listOf(CoverCustomizerRoute.Gallery))
    }

    LaunchedEffect(visible, book.id) {
        session.ensureInitialSearch()
    }

    fun popToGallery() {
        if (routeStack.size <= 1 || isApplyingCover) return
        keyboardController?.hide()
        routeStack = routeStack.dropLast(1)
    }

    val canRestore = BookFormat.isArchiveFormat(book.format) || book.coverPath != null

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        dismissible = !isApplyingCover,
        fixedHeightFraction = REMOTE_LOOKUP_SHEET_HEIGHT_FRACTION,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
    ) {
        AperireSheetDrillDownHost(
            backStack = routeStack,
            onPop = ::popToGallery,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .imePadding(),
        ) { route ->
            when (route) {
                CoverCustomizerRoute.Gallery -> CoverGalleryPage(
                    book = book,
                    session = session,
                    canRestore = canRestore,
                    isApplyingCover = isApplyingCover,
                    onPickLocalImage = onPickLocalImage,
                    onRestoreOriginalCover = onRestoreOriginalCover,
                    onLoadRemotePreviewBytes = onLoadRemotePreviewBytes,
                    onInspectCandidate = { candidate ->
                        keyboardController?.hide()
                        session.openCandidatePreview(candidate)
                        val target = CoverCustomizerRoute.Preview(candidate.id)
                        if (routeStack.last() != target) {
                            routeStack = routeStack + target
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                is CoverCustomizerRoute.Preview -> CoverPreviewPage(
                    book = book,
                    session = session,
                    isApplyingCover = isApplyingCover,
                    applyingCandidateId = applyingCandidateId,
                    onLoadRemotePreviewBytes = onLoadRemotePreviewBytes,
                    onBack = ::popToGallery,
                    onConfirmApply = onSelectRemoteCandidate,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Stable
private class CoverCustomizerSessionState(
    book: Book,
    private val scope: CoroutineScope,
    private val onSearchRemoteCovers: suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>,
) {
    private var activeSearchJob: Job? = null

    var searchQuery by mutableStateOf(CoverSearchQueryBuilder.buildInitialQuery(book))
    var selectedSource by mutableStateOf(CoverSearchSource.Bangumi)
        private set
    var searchState by mutableStateOf<CoverSearchUiState>(CoverSearchUiState.Idle)
        private set
    var inspectingCandidate by mutableStateOf<RemoteCoverCandidate?>(null)
        private set
    var previewMode by mutableStateOf(CoverPreviewMode.Full)
        private set

    private val resultCache = mutableStateMapOf<Pair<CoverSearchSource, String>, List<RemoteCoverCandidate>>()
    val thumbCache = LruCache<String, DecodedRemoteImage>(COVER_THUMB_CACHE_SIZE)
    val fullImageCache = LruCache<String, DecodedRemoteImage>(COVER_FULL_CACHE_SIZE)

    fun ensureInitialSearch() {
        if (searchQuery.isNotBlank() && searchState is CoverSearchUiState.Idle) {
            triggerSearch(searchQuery, selectedSource)
        }
    }

    fun triggerSearch(
        query: String = searchQuery,
        source: CoverSearchSource = selectedSource,
        forceRefresh: Boolean = false,
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            activeSearchJob?.cancel()
            searchState = CoverSearchUiState.Success(emptyList())
            return
        }
        val cacheKey = source to trimmed
        if (!forceRefresh) {
            resultCache[cacheKey]?.let { cached ->
                activeSearchJob?.cancel()
                searchState = CoverSearchUiState.Success(cached)
                return
            }
        }
        activeSearchJob?.cancel()
        searchState = CoverSearchUiState.Loading
        activeSearchJob = scope.launch {
            val result = onSearchRemoteCovers(trimmed, source)
            result.fold(
                onSuccess = { items ->
                    resultCache[cacheKey] = items
                    searchState = CoverSearchUiState.Success(items)
                },
                onFailure = { error ->
                    searchState = CoverSearchUiState.Error(error.localizedMessage)
                },
            )
        }
    }

    fun selectSource(source: CoverSearchSource) {
        if (source != selectedSource) {
            selectedSource = source
            triggerSearch(searchQuery, source)
        }
    }

    fun nextSource(): CoverSearchSource {
        val all = CoverSearchSource.entries
        return all[(all.indexOf(selectedSource) + 1) % all.size]
    }

    fun openCandidatePreview(candidate: RemoteCoverCandidate) {
        inspectingCandidate = candidate
        previewMode = CoverPreviewMode.Full
    }

    fun selectPreviewMode(mode: CoverPreviewMode) {
        previewMode = mode
    }

    fun dispose() {
        activeSearchJob?.cancel()
        thumbCache.evictAll()
        fullImageCache.evictAll()
    }
}

@Composable
private fun rememberCoverCustomizerSessionState(
    book: Book,
    onSearchRemoteCovers: suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>,
): CoverCustomizerSessionState {
    val scope = rememberCoroutineScope()
    val state = remember(book.id, scope, onSearchRemoteCovers) {
        CoverCustomizerSessionState(
            book = book,
            scope = scope,
            onSearchRemoteCovers = onSearchRemoteCovers,
        )
    }
    DisposableEffect(state) {
        onDispose { state.dispose() }
    }
    return state
}

// endregion

// region 2. Page 1：画廊检索页

@Composable
private fun CoverGalleryPage(
    book: Book,
    session: CoverCustomizerSessionState,
    canRestore: Boolean,
    isApplyingCover: Boolean,
    onPickLocalImage: () -> Unit,
    onRestoreOriginalCover: () -> Unit,
    onLoadRemotePreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onInspectCandidate: (RemoteCoverCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val suggestedQueries = remember(book.id, book.title, book.series, book.originalTitle, book.author, book.isbn) {
        CoverSearchQueryBuilder.buildSuggestedQueries(book)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = 12.dp),
    ) {
        CoverGalleryHeader(
            canRestore = canRestore,
            enabled = !isApplyingCover,
            onPickLocalImage = onPickLocalImage,
            onRestoreOriginalCover = onRestoreOriginalCover,
        )

        RemoteLookupSearchBar(
            query = session.searchQuery,
            placeholder = stringResource(R.string.reader_cover_search_placeholder),
            clearContentDescription = stringResource(R.string.reader_search_clear),
            enabled = !isApplyingCover,
            onQueryChange = { session.searchQuery = it },
            onSubmit = {
                keyboardController?.hide()
                session.triggerSearch(session.searchQuery, session.selectedSource, forceRefresh = true)
            },
        )

        RemoteLookupSuggestedQueriesRow(
            suggestedQueries = suggestedQueries,
            currentQuery = session.searchQuery,
            enabled = !isApplyingCover,
            onSelectSuggestion = { query ->
                session.searchQuery = query
                keyboardController?.hide()
                session.triggerSearch(query, session.selectedSource)
            },
        )

        RemoteLookupSourceSwitcher(
            sources = CoverSearchSource.entries,
            selectedSource = session.selectedSource,
            enabled = !isApplyingCover,
            onSelectSource = { source ->
                keyboardController?.hide()
                session.selectSource(source)
            },
        ) { source ->
            stringResource(source.labelRes())
        }

        AperireDirectionalSwitchContent(
            targetState = session.selectedSource,
            orderedItems = CoverSearchSource.entries,
            animateSize = false,
            label = "cover_source_content",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            CoverGalleryResultsBody(
                searchState = session.searchState,
                nextSource = session.nextSource(),
                enabled = !isApplyingCover,
                thumbCache = session.thumbCache,
                onLoadPreviewBytes = onLoadRemotePreviewBytes,
                onRetry = {
                    session.triggerSearch(session.searchQuery, session.selectedSource, forceRefresh = true)
                },
                onSwitchToNextSource = { next ->
                    session.selectSource(next)
                },
                onInspectCandidate = onInspectCandidate,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun CoverGalleryHeader(
    canRestore: Boolean,
    enabled: Boolean,
    onPickLocalImage: () -> Unit,
    onRestoreOriginalCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = COVER_HEADER_MIN_HEIGHT),
    ) {
        Text(
            text = stringResource(R.string.reader_cover_customizer_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        IconButton(
            onClick = {
                haptics.click()
                onPickLocalImage()
            },
            enabled = enabled,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = AperireIcons.ImageArrowUp,
                contentDescription = stringResource(R.string.reader_cover_action_local),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp),
            )
        }

        if (canRestore) {
            IconButton(
                onClick = {
                    haptics.click()
                    onRestoreOriginalCover()
                },
                enabled = enabled,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.Restore,
                    contentDescription = stringResource(R.string.reader_cover_action_restore),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun CoverGalleryResultsBody(
    searchState: CoverSearchUiState,
    nextSource: CoverSearchSource,
    enabled: Boolean,
    thumbCache: LruCache<String, DecodedRemoteImage>,
    onLoadPreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onRetry: () -> Unit,
    onSwitchToNextSource: (CoverSearchSource) -> Unit,
    onInspectCandidate: (RemoteCoverCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (searchState) {
        CoverSearchUiState.Idle,
        CoverSearchUiState.Loading -> {
            CoverGallerySkeletonGrid(modifier = modifier)
        }
        is CoverSearchUiState.Error -> {
            RemoteLookupErrorState(
                title = stringResource(R.string.reader_cover_search_error),
                description = searchState.message?.takeIf { it.isNotBlank() },
                retryLabel = stringResource(R.string.reader_cover_search_retry),
                retryEnabled = enabled,
                onRetry = onRetry,
                modifier = modifier,
            )
        }
        is CoverSearchUiState.Success -> {
            if (searchState.items.isEmpty()) {
                val nextLabel = stringResource(nextSource.labelRes())
                RemoteLookupEmptyState(
                    title = stringResource(R.string.reader_cover_search_empty_title),
                    description = stringResource(R.string.reader_cover_search_empty_desc),
                    actionLabel = stringResource(R.string.reader_cover_switch_source_action, nextLabel),
                    actionEnabled = enabled,
                    onAction = { onSwitchToNextSource(nextSource) },
                    modifier = modifier,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = COVER_GRID_MIN_CELL_SIZE),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                    modifier = modifier,
                ) {
                    items(searchState.items, key = { it.id }) { candidate ->
                        CoverGalleryCandidateTile(
                            candidate = candidate,
                            enabled = enabled,
                            thumbCache = thumbCache,
                            onLoadPreviewBytes = onLoadPreviewBytes,
                            onClick = { onInspectCandidate(candidate) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverGallerySkeletonGrid(modifier: Modifier = Modifier) {
    val shimmerPhaseProvider = rememberRemoteShimmerPhaseProvider()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = COVER_GRID_MIN_CELL_SIZE),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false,
        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        modifier = modifier,
    ) {
        items(SKELETON_ITEM_COUNT) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(BUNKOBON_ASPECT_RATIO)
                        .clip(COVER_CARD_SHAPE)
                        .remoteSkeletonShimmer(phaseProvider = shimmerPhaseProvider),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(10.dp)
                        .clip(PillShape)
                        .remoteSkeletonShimmer(phaseProvider = shimmerPhaseProvider),
                )
            }
        }
    }
}

@Composable
private fun CoverGalleryCandidateTile(
    candidate: RemoteCoverCandidate,
    enabled: Boolean,
    thumbCache: LruCache<String, DecodedRemoteImage>,
    onLoadPreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val loadState = rememberDecodedRemoteImageState(
        url = candidate.thumbnailUrl,
        referer = candidate.referer,
        cache = thumbCache,
        reqWidth = COVER_THUMB_REQ_W,
        reqHeight = COVER_THUMB_REQ_H,
        scaleMode = BitmapScaleMode.FILL,
        onLoadPreviewBytes = onLoadPreviewBytes,
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(COVER_CARD_SHAPE)
            .clickable(enabled = enabled) {
                haptics.click()
                onClick()
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(BUNKOBON_ASPECT_RATIO),
        ) {
            RemoteLookupImageBox(
                loadState = loadState,
                contentDescription = candidate.title,
                shape = COVER_CARD_SHAPE,
                fallbackIcon = AperireIcons.BrokenImage,
                modifier = Modifier.fillMaxSize(),
            )

            if (candidate.width > 0 && candidate.height > 0) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.reader_cover_resolution_format,
                            candidate.width,
                            candidate.height,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Text(
            text = candidate.title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

// endregion

// region 3. Page 2：高清预览与当前封面对比页

@Composable
private fun CoverPreviewPage(
    book: Book,
    session: CoverCustomizerSessionState,
    isApplyingCover: Boolean,
    applyingCandidateId: String?,
    onLoadRemotePreviewBytes: suspend (url: String, referer: String?) -> ByteArray?,
    onBack: () -> Unit,
    onConfirmApply: (RemoteCoverCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val candidate = session.inspectingCandidate ?: return
    val haptics = AperireHaptics.current
    val thumbFallback = remember(candidate.thumbnailUrl) {
        session.thumbCache[candidate.thumbnailUrl]
    }
    val fullImageState = rememberDecodedRemoteImageState(
        url = candidate.fullImageUrl,
        referer = candidate.referer,
        cache = session.fullImageCache,
        reqWidth = COVER_FULL_REQ_W,
        reqHeight = COVER_FULL_REQ_H,
        scaleMode = BitmapScaleMode.FIT,
        onLoadPreviewBytes = onLoadRemotePreviewBytes,
    )
    val resolvedImage = when (fullImageState) {
        is RemoteImageLoadState.Loaded -> fullImageState.image
        RemoteImageLoadState.Loading -> thumbFallback
        RemoteImageLoadState.Failed -> thumbFallback
    }
    val isLoadingFull = fullImageState is RemoteImageLoadState.Loading
    val resolutionPair = resolveCoverDimensions(candidate, fullImageState)
    val isApplyingThis = isApplyingCover && (applyingCandidateId == null || applyingCandidateId == candidate.id)

    Column(
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp),
        ) {
            CoverPreviewHeader(
                candidate = candidate,
                backEnabled = !isApplyingCover,
                onBack = onBack,
            )

            AperireButtonGroup(
                items = CoverPreviewMode.entries,
                selectedItem = session.previewMode,
                onSelectItem = session::selectPreviewMode,
                variant = AperireButtonGroupVariant.Connected,
                enabled = !isApplyingCover,
                containerColor = defaultListContainerColor(),
                itemLabel = { mode -> stringResource(mode.labelRes()) },
                modifier = Modifier.fillMaxWidth(),
            )

            AperireDirectionalSwitchContent(
                targetState = session.previewMode,
                orderedItems = CoverPreviewMode.entries,
                transition = AperireSwitchTransition.Crossfade(),
                animateSize = false,
                label = "cover_preview_mode",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) { mode ->
                when (mode) {
                    CoverPreviewMode.Full -> CoverFullPreviewStage(
                        image = resolvedImage,
                        contentDescription = candidate.title,
                        isLoadingFull = isLoadingFull,
                        failed = fullImageState is RemoteImageLoadState.Failed && thumbFallback == null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    CoverPreviewMode.Compare -> CoverComparePreviewStage(
                        book = book,
                        newImage = resolvedImage,
                        newTitle = candidate.title,
                        isLoadingFull = isLoadingFull,
                        failed = fullImageState is RemoteImageLoadState.Failed && thumbFallback == null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            CoverPreviewMetadataStrip(
                sourceLabel = stringResource(candidate.source.labelRes()),
                resolution = resolutionPair,
                subtitle = candidate.subtitle,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }

        CoverPreviewStickyActionBar(
            isApplying = isApplyingThis,
            enabled = !isApplyingCover,
            onApply = {
                haptics.click()
                onConfirmApply(candidate)
            },
        )
    }
}

@Composable
private fun CoverPreviewHeader(
    candidate: RemoteCoverCandidate,
    backEnabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = COVER_HEADER_MIN_HEIGHT),
    ) {
        IconButton(
            onClick = onBack,
            enabled = backEnabled,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = AperireIcons.ArrowBack,
                contentDescription = stringResource(DesignSystemR.string.action_back),
            )
        }

        Text(
            text = candidate.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CoverFullPreviewStage(
    image: DecodedRemoteImage?,
    contentDescription: String,
    isLoadingFull: Boolean,
    failed: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(BUNKOBON_ASPECT_RATIO, matchHeightConstraintsFirst = true)
                .clip(COVER_PREVIEW_SHAPE)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            CoverDecodedImageCanvas(
                image = image,
                contentDescription = contentDescription,
                failed = failed,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            Surface(
                shape = COVER_PREVIEW_SHAPE,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxSize(),
            ) {}

            if (isLoadingFull && image != null) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = stringResource(R.string.reader_cover_preview_loading_hd),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverComparePreviewStage(
    book: Book,
    newImage: DecodedRemoteImage?,
    newTitle: String,
    isLoadingFull: Boolean,
    failed: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.padding(vertical = 8.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            BookCover(
                book = book,
                skeuomorphic = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(BUNKOBON_ASPECT_RATIO),
            )
            Text(
                text = stringResource(R.string.reader_cover_compare_current),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Icon(
            imageVector = AperireIcons.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(bottom = 22.dp)
                .size(20.dp),
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(BUNKOBON_ASPECT_RATIO)
                    .clip(COVER_CARD_SHAPE)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                CoverDecodedImageCanvas(
                    image = newImage,
                    contentDescription = newTitle,
                    failed = failed,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Surface(
                    shape = COVER_CARD_SHAPE,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxSize(),
                ) {}
                if (isLoadingFull && newImage != null) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(16.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.reader_cover_compare_new),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun CoverDecodedImageCanvas(
    image: DecodedRemoteImage?,
    contentDescription: String,
    failed: Boolean,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    val shimmerPhaseProvider = if (image == null && !failed) rememberRemoteShimmerPhaseProvider() else null
    AnimatedContent(
        targetState = image,
        transitionSpec = { MotionTokens.crossfadeTransition() },
        contentKey = { it?.bitmap },
        label = "cover_preview_image_canvas",
        modifier = modifier,
    ) { current ->
        when {
            current != null -> {
                Image(
                    bitmap = current.bitmap,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            failed -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Icon(
                        imageVector = AperireIcons.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            else -> {
                val phaseProvider = shimmerPhaseProvider ?: rememberRemoteShimmerPhaseProvider()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .remoteSkeletonShimmer(phaseProvider = phaseProvider),
                )
            }
        }
    }
}

@Composable
private fun CoverPreviewMetadataStrip(
    sourceLabel: String,
    resolution: Pair<Int, Int>?,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    val parts = buildList {
        add(sourceLabel)
        if (resolution != null) {
            add(
                stringResource(
                    R.string.reader_cover_resolution_format,
                    resolution.first,
                    resolution.second,
                )
            )
        }
        subtitle?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
    }

    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun CoverPreviewStickyActionBar(
    isApplying: Boolean,
    enabled: Boolean,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Button(
                onClick = onApply,
                enabled = enabled,
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(COVER_ACTION_BUTTON_HEIGHT),
            ) {
                if (isApplying) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.reader_cover_applying))
                } else {
                    Icon(
                        imageVector = AperireIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.reader_cover_set_as_cover))
                }
            }
        }
    }
}

// endregion

// region 4. 辅助映射

private fun resolveCoverDimensions(
    candidate: RemoteCoverCandidate,
    fullImageState: RemoteImageLoadState,
): Pair<Int, Int>? {
    if (fullImageState is RemoteImageLoadState.Loaded &&
        fullImageState.image.sourceWidth > 0 &&
        fullImageState.image.sourceHeight > 0
    ) {
        return fullImageState.image.sourceWidth to fullImageState.image.sourceHeight
    }
    if (candidate.width > 0 && candidate.height > 0) {
        return candidate.width to candidate.height
    }
    return null
}

@StringRes
private fun CoverSearchSource.labelRes(): Int = when (this) {
    CoverSearchSource.Bangumi -> R.string.reader_cover_source_bangumi
    CoverSearchSource.GoogleBooks -> R.string.reader_cover_source_google_books
    CoverSearchSource.BingImages -> R.string.reader_cover_source_bing
}

@StringRes
private fun CoverPreviewMode.labelRes(): Int = when (this) {
    CoverPreviewMode.Full -> R.string.reader_cover_preview_mode_hd
    CoverPreviewMode.Compare -> R.string.reader_cover_preview_mode_compare
}

// endregion
