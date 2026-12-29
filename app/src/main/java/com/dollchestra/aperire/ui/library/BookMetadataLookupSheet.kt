@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.library

import androidx.annotation.StringRes
import androidx.collection.LruCache
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.storage.BitmapScaleMode
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.MetadataFieldDiff
import com.dollchestra.aperire.domain.book.MetadataLookupHelper
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.DecodedRemoteImage
import com.dollchestra.aperire.ui.components.book.REMOTE_LOOKUP_SHEET_HEIGHT_FRACTION
import com.dollchestra.aperire.ui.components.book.RemoteLookupEmptyState
import com.dollchestra.aperire.ui.components.book.RemoteLookupErrorState
import com.dollchestra.aperire.ui.components.book.RemoteLookupImageBox
import com.dollchestra.aperire.ui.components.book.RemoteLookupSearchBar
import com.dollchestra.aperire.ui.components.book.RemoteLookupSourceBadge
import com.dollchestra.aperire.ui.components.book.RemoteLookupSourceSwitcher
import com.dollchestra.aperire.ui.components.book.RemoteLookupSuggestedQueriesRow
import com.dollchestra.aperire.ui.components.book.rememberDecodedRemoteImageState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireDirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneListShape
import com.dollchestra.aperire.ui.designsystem.kit.defaultListContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// region 1. 入口与会话状态

private const val METADATA_THUMB_CACHE_SIZE = 48
private const val METADATA_THUMB_REQ_W = 160
private const val METADATA_THUMB_REQ_H = 228
private const val EXPANDABLE_DIFF_LENGTH_THRESHOLD = 90
private const val DIFF_COLLAPSED_LINES = 2
private const val DIFF_DESCRIPTION_COLLAPSED_LINES = 3

private val LOOKUP_HEADER_MIN_HEIGHT = 40.dp
private val LOOKUP_ACTION_BUTTON_HEIGHT = 48.dp
private val CANDIDATE_THUMB_SHAPE = RoundedCornerShape(8.dp)
private val MINI_COVER_SHAPE = RoundedCornerShape(6.dp)

private sealed interface MetadataLookupSheetRoute {
    data object Search : MetadataLookupSheetRoute
    data class Diff(val candidateId: String) : MetadataLookupSheetRoute
}

internal data class AppliedMetadataLookupResult(
    val updatedDraft: BookMetadataDraft,
    val selectedCoverUrl: String? = null,
    val selectedCoverReferer: String? = null,
)

private sealed interface MetadataLookupUiState {
    data object Idle : MetadataLookupUiState
    data object Loading : MetadataLookupUiState
    data class Success(val items: List<RemoteMetadataCandidate>) : MetadataLookupUiState
    data class Error(val message: String?) : MetadataLookupUiState
}

@Composable
internal fun BookMetadataLookupSheet(
    book: Book,
    currentDraft: BookMetadataDraft,
    onSearchMetadata: suspend (query: String, source: MetadataSearchSource) -> Result<List<RemoteMetadataCandidate>>,
    onEnrichCandidate: suspend (RemoteMetadataCandidate) -> RemoteMetadataCandidate,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onApplyResult: (AppliedMetadataLookupResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val session = rememberMetadataLookupSessionState(
        book = book,
        onSearchMetadata = onSearchMetadata,
        onEnrichCandidate = onEnrichCandidate,
    )
    var routeStack by remember(book.id) {
        mutableStateOf<List<MetadataLookupSheetRoute>>(listOf(MetadataLookupSheetRoute.Search))
    }

    LaunchedEffect(book.id) {
        session.prepareForOpen(currentDraft)
    }

    fun popToSearch() {
        if (routeStack.size <= 1) return
        keyboardController?.hide()
        session.cancelEnrichment()
        routeStack = routeStack.dropLast(1)
    }

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        fixedHeightFraction = REMOTE_LOOKUP_SHEET_HEIGHT_FRACTION,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
    ) {
        AperireSheetDrillDownHost(
            backStack = routeStack,
            onPop = ::popToSearch,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .imePadding(),
        ) { route ->
            when (route) {
                MetadataLookupSheetRoute.Search -> MetadataLookupSearchPage(
                    book = book,
                    currentDraft = currentDraft,
                    session = session,
                    onLoadPreviewBytes = onLoadPreviewBytes,
                    onSelectCandidate = { candidate ->
                        keyboardController?.hide()
                        session.openCandidateDiff(candidate, currentDraft)
                        val target = MetadataLookupSheetRoute.Diff(candidate.id)
                        if (routeStack.last() != target) {
                            routeStack = routeStack + target
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                is MetadataLookupSheetRoute.Diff -> MetadataLookupDiffPage(
                    book = book,
                    currentDraft = currentDraft,
                    session = session,
                    onLoadPreviewBytes = onLoadPreviewBytes,
                    onBackToResults = ::popToSearch,
                    onApplyResult = onApplyResult,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Stable
private class MetadataLookupSessionState(
    private val book: Book,
    private val scope: CoroutineScope,
    private val onSearchMetadata: suspend (query: String, source: MetadataSearchSource) -> Result<List<RemoteMetadataCandidate>>,
    private val onEnrichCandidate: suspend (RemoteMetadataCandidate) -> RemoteMetadataCandidate,
) {
    private var lastAutoQuery: String? = null
    private var activeSearchJob: Job? = null
    private var activeEnrichJob: Job? = null

    var searchQuery by mutableStateOf("")
    var selectedSource by mutableStateOf(MetadataSearchSource.Ndl)
        private set
    var lookupState by mutableStateOf<MetadataLookupUiState>(MetadataLookupUiState.Idle)
        private set

    var inspectingCandidate by mutableStateOf<RemoteMetadataCandidate?>(null)
        private set
    var isEnriching by mutableStateOf(false)
        private set
    var selectedFields by mutableStateOf<Set<BookMetadataField>>(emptySet())
        private set
    var applyRemoteCover by mutableStateOf(false)
        private set

    private val resultCache = mutableStateMapOf<Pair<MetadataSearchSource, String>, List<RemoteMetadataCandidate>>()
    val thumbCache = LruCache<String, DecodedRemoteImage>(METADATA_THUMB_CACHE_SIZE)

    fun prepareForOpen(currentDraft: BookMetadataDraft) {
        val nextAutoQuery = MetadataLookupHelper.buildInitialQuery(
            book.copy(title = currentDraft.title, isbn = currentDraft.isbn)
        )
        val shouldSyncQuery = lastAutoQuery == null || searchQuery == lastAutoQuery
        if (shouldSyncQuery) {
            searchQuery = nextAutoQuery
            lastAutoQuery = nextAutoQuery
        }
        if (searchQuery.isNotBlank() && (lookupState is MetadataLookupUiState.Idle || shouldSyncQuery)) {
            triggerSearch(searchQuery, selectedSource)
        }
    }

    fun triggerSearch(
        query: String = searchQuery,
        source: MetadataSearchSource = selectedSource,
        forceRefresh: Boolean = false,
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            activeSearchJob?.cancel()
            lookupState = MetadataLookupUiState.Success(emptyList())
            return
        }
        val key = source to trimmed
        if (!forceRefresh) {
            resultCache[key]?.let { cached ->
                activeSearchJob?.cancel()
                lookupState = MetadataLookupUiState.Success(cached)
                return
            }
        }
        activeSearchJob?.cancel()
        lookupState = MetadataLookupUiState.Loading
        activeSearchJob = scope.launch {
            val result = onSearchMetadata(trimmed, source)
            result.fold(
                onSuccess = { items ->
                    resultCache[key] = items
                    lookupState = MetadataLookupUiState.Success(items)
                },
                onFailure = { err ->
                    lookupState = MetadataLookupUiState.Error(err.localizedMessage)
                },
            )
        }
    }

    fun selectSource(source: MetadataSearchSource) {
        if (source != selectedSource) {
            selectedSource = source
            triggerSearch(searchQuery, source)
        }
    }

    fun nextSource(): MetadataSearchSource {
        val all = MetadataSearchSource.entries
        return all[(all.indexOf(selectedSource) + 1) % all.size]
    }

    fun openCandidateDiff(
        candidate: RemoteMetadataCandidate,
        currentDraft: BookMetadataDraft,
    ) {
        activeEnrichJob?.cancel()
        isEnriching = false
        inspectingCandidate = candidate
        val initialDiffs = MetadataLookupHelper.buildFieldDiffs(currentDraft, candidate)
        selectedFields = initialDiffs.filter { it.isInitiallySelected }.map { it.field }.toSet()
        applyRemoteCover = book.coverPath.isNullOrBlank() && !candidate.fullCoverUrl.isNullOrBlank()

        if (candidate.needsDetailEnrichment) {
            isEnriching = true
            activeEnrichJob = scope.launch {
                val enriched = try {
                    onEnrichCandidate(candidate)
                } finally {
                    isEnriching = false
                }
                if (inspectingCandidate?.id == candidate.id) {
                    inspectingCandidate = enriched
                    val updatedDiffs = MetadataLookupHelper.buildFieldDiffs(currentDraft, enriched)
                    val newlyAvailableEmpty = updatedDiffs
                        .filter { it.isInitiallySelected }
                        .map { it.field }
                        .toSet()
                    selectedFields = selectedFields + newlyAvailableEmpty
                    if (book.coverPath.isNullOrBlank() && !enriched.fullCoverUrl.isNullOrBlank()) {
                        applyRemoteCover = true
                    }
                }
            }
        }
    }

    fun toggleField(field: BookMetadataField) {
        selectedFields = if (field in selectedFields) {
            selectedFields - field
        } else {
            selectedFields + field
        }
    }

    fun selectFields(fields: Set<BookMetadataField>) {
        selectedFields = fields
    }

    fun updateApplyRemoteCover(apply: Boolean) {
        applyRemoteCover = apply
    }

    fun cancelEnrichment() {
        activeEnrichJob?.cancel()
        activeEnrichJob = null
        isEnriching = false
    }

    fun dispose() {
        activeSearchJob?.cancel()
        activeEnrichJob?.cancel()
        thumbCache.evictAll()
    }
}

@Composable
private fun rememberMetadataLookupSessionState(
    book: Book,
    onSearchMetadata: suspend (query: String, source: MetadataSearchSource) -> Result<List<RemoteMetadataCandidate>>,
    onEnrichCandidate: suspend (RemoteMetadataCandidate) -> RemoteMetadataCandidate,
): MetadataLookupSessionState {
    val scope = rememberCoroutineScope()
    val state = remember(book.id, scope, onSearchMetadata, onEnrichCandidate) {
        MetadataLookupSessionState(
            book = book,
            scope = scope,
            onSearchMetadata = onSearchMetadata,
            onEnrichCandidate = onEnrichCandidate,
        )
    }
    DisposableEffect(state) {
        onDispose { state.dispose() }
    }
    return state
}

// endregion

// region 2. Page 1：书目检索与候选列表

@Composable
private fun MetadataLookupSearchPage(
    book: Book,
    currentDraft: BookMetadataDraft,
    session: MetadataLookupSessionState,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onSelectCandidate: (RemoteMetadataCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val suggestedQueries = remember(book.id, currentDraft.title, currentDraft.isbn, currentDraft.author, currentDraft.series) {
        val virtualBook = book.copy(
            title = currentDraft.title,
            author = currentDraft.author,
            series = currentDraft.series,
            originalTitle = currentDraft.originalTitle,
            isbn = currentDraft.isbn,
        )
        MetadataLookupHelper.buildSuggestedQueries(virtualBook)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = LOOKUP_HEADER_MIN_HEIGHT),
        ) {
            Text(
                text = stringResource(R.string.book_metadata_lookup_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        RemoteLookupSearchBar(
            query = session.searchQuery,
            placeholder = stringResource(R.string.book_metadata_lookup_query_placeholder),
            clearContentDescription = stringResource(R.string.book_metadata_clear_field),
            onQueryChange = { session.searchQuery = it },
            onSubmit = {
                keyboardController?.hide()
                session.triggerSearch(session.searchQuery, session.selectedSource, forceRefresh = true)
            },
        )

        RemoteLookupSuggestedQueriesRow(
            suggestedQueries = suggestedQueries,
            currentQuery = session.searchQuery,
            onSelectSuggestion = { suggestion ->
                session.searchQuery = suggestion
                keyboardController?.hide()
                session.triggerSearch(suggestion, session.selectedSource)
            },
        )

        RemoteLookupSourceSwitcher(
            sources = MetadataSearchSource.entries,
            selectedSource = session.selectedSource,
            onSelectSource = { source ->
                keyboardController?.hide()
                session.selectSource(source)
            },
        ) { source ->
            stringResource(source.labelRes())
        }

        AperireDirectionalSwitchContent(
            targetState = session.selectedSource,
            orderedItems = MetadataSearchSource.entries,
            animateSize = false,
            label = "metadata_source_content",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            MetadataLookupResultsBody(
                lookupState = session.lookupState,
                nextSource = session.nextSource(),
                thumbCache = session.thumbCache,
                onLoadPreviewBytes = onLoadPreviewBytes,
                onRetry = {
                    session.triggerSearch(session.searchQuery, session.selectedSource, forceRefresh = true)
                },
                onSwitchSource = session::selectSource,
                onSelectCandidate = onSelectCandidate,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MetadataLookupResultsBody(
    lookupState: MetadataLookupUiState,
    nextSource: MetadataSearchSource,
    thumbCache: LruCache<String, DecodedRemoteImage>,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onRetry: () -> Unit,
    onSwitchSource: (MetadataSearchSource) -> Unit,
    onSelectCandidate: (RemoteMetadataCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (lookupState) {
        MetadataLookupUiState.Idle,
        MetadataLookupUiState.Loading -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                modifier = modifier,
            ) {
                ContainedLoadingIndicator()
                Text(
                    text = stringResource(R.string.book_metadata_lookup_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        is MetadataLookupUiState.Error -> {
            RemoteLookupErrorState(
                title = stringResource(
                    R.string.book_metadata_lookup_failed,
                    lookupState.message.orEmpty(),
                ),
                description = null,
                retryLabel = stringResource(R.string.book_metadata_lookup_retry),
                onRetry = onRetry,
                modifier = modifier,
            )
        }
        is MetadataLookupUiState.Success -> {
            if (lookupState.items.isEmpty()) {
                val nextLabel = stringResource(nextSource.labelRes())
                RemoteLookupEmptyState(
                    title = stringResource(R.string.book_metadata_lookup_empty),
                    description = stringResource(R.string.book_metadata_lookup_empty_desc),
                    actionLabel = stringResource(R.string.book_metadata_lookup_switch_source, nextLabel),
                    onAction = { onSwitchSource(nextSource) },
                    modifier = modifier,
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                    modifier = modifier,
                ) {
                    item(key = "lookup_candidates_group") {
                        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                            items(lookupState.items, key = { it.id }) { candidate ->
                                MetadataCandidateSegmentedRow(
                                    candidate = candidate,
                                    thumbCache = thumbCache,
                                    onLoadPreviewBytes = onLoadPreviewBytes,
                                    onClick = { onSelectCandidate(candidate) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataCandidateSegmentedRow(
    candidate: RemoteMetadataCandidate,
    thumbCache: LruCache<String, DecodedRemoteImage>,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onClick: () -> Unit,
) {
    val thumbState = rememberDecodedRemoteImageState(
        url = candidate.thumbnailUrl,
        referer = candidate.coverReferer,
        cache = thumbCache,
        reqWidth = METADATA_THUMB_REQ_W,
        reqHeight = METADATA_THUMB_REQ_H,
        scaleMode = BitmapScaleMode.FILL,
        onLoadPreviewBytes = onLoadPreviewBytes,
    )
    val highlights = buildCandidateHighlightSummary(candidate)

    AperireListItem(
        selected = false,
        onClick = onClick,
        leadingContent = {
            RemoteLookupImageBox(
                loadState = thumbState,
                contentDescription = null,
                shape = CANDIDATE_THUMB_SHAPE,
                fallbackIcon = AperireIcons.Book,
                fallbackIconSize = 20.dp,
                modifier = Modifier
                    .width(48.dp)
                    .aspectRatio(BUNKOBON_ASPECT_RATIO),
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = candidate.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                candidate.subtitleSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = highlights,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = {
            Icon(
                imageVector = AperireIcons.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        },
    )
}

@Composable
private fun buildCandidateHighlightSummary(candidate: RemoteMetadataCandidate): String {
    val tags = buildList {
        if (!candidate.fullCoverUrl.isNullOrBlank()) {
            add(stringResource(R.string.book_metadata_lookup_tag_cover))
        }
        if (!candidate.fields[BookMetadataField.Description].isNullOrBlank()) {
            add(stringResource(R.string.book_metadata_lookup_tag_description))
        }
        if (!candidate.fields[BookMetadataField.Isbn].isNullOrBlank()) {
            add(stringResource(R.string.book_metadata_lookup_tag_isbn))
        }
        add(
            pluralStringResource(
                R.plurals.book_metadata_lookup_fields_count,
                candidate.populatedFieldCount,
                candidate.populatedFieldCount,
            )
        )
    }
    return tags.joinToString(" · ")
}

// endregion

// region 3. Page 2：Diff 审查与合并页

@Composable
private fun MetadataLookupDiffPage(
    book: Book,
    currentDraft: BookMetadataDraft,
    session: MetadataLookupSessionState,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onBackToResults: () -> Unit,
    onApplyResult: (AppliedMetadataLookupResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val candidate = session.inspectingCandidate ?: return
    val haptics = AperireHaptics.current
    val diffs = remember(currentDraft, candidate) {
        MetadataLookupHelper.buildFieldDiffs(currentDraft, candidate)
    }
    val additionDiffs = remember(diffs) { diffs.filter { it.isCurrentEmpty } }
    val overwriteDiffs = remember(diffs) { diffs.filterNot { it.isCurrentEmpty } }
    val hasCoverOption = !candidate.fullCoverUrl.isNullOrBlank()
    val allDiffFields = remember(diffs) { diffs.map { it.field }.toSet() }
    val emptyDiffFields = remember(additionDiffs) { additionDiffs.map { it.field }.toSet() }
    val isAllSelected = allDiffFields.isNotEmpty() && session.selectedFields.containsAll(allDiffFields)

    Column(modifier = modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp),
        ) {
            MetadataDiffHeader(
                hasDiffs = diffs.isNotEmpty(),
                hasEmptyDiffs = emptyDiffFields.isNotEmpty(),
                isEmptyOnlySelected = session.selectedFields == emptyDiffFields,
                isAllSelected = isAllSelected,
                onBack = onBackToResults,
                onSelectEmptyOnly = {
                    haptics.click()
                    session.selectFields(emptyDiffFields)
                },
                onToggleSelectAll = {
                    haptics.click()
                    session.selectFields(if (isAllSelected) emptySet() else allDiffFields)
                },
            )

            MetadataCandidateSummaryBanner(
                candidate = candidate,
                isEnriching = session.isEnriching,
                thumbCache = session.thumbCache,
                onLoadPreviewBytes = onLoadPreviewBytes,
            )

            if (diffs.isEmpty() && !hasCoverOption) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    AperireEmptyState(
                        title = stringResource(R.string.book_metadata_lookup_no_changes),
                        icon = AperireIcons.CheckCircleOutline,
                        decoration = AperireEmptyStateDecoration.Sparkles,
                        compact = true,
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (hasCoverOption) {
                        item(key = "cover_merge_card") {
                            MetadataCoverMergeCard(
                                book = book,
                                candidate = candidate,
                                applyRemoteCover = session.applyRemoteCover,
                                thumbCache = session.thumbCache,
                                onLoadPreviewBytes = onLoadPreviewBytes,
                                onToggleApplyCover = { checked ->
                                    haptics.toggle(checked)
                                    session.updateApplyRemoteCover(checked)
                                },
                            )
                        }
                    }

                    if (additionDiffs.isNotEmpty()) {
                        item(key = "additions_header") {
                            AperireSectionHeader(
                                title = stringResource(
                                    R.string.book_metadata_lookup_section_additions,
                                    additionDiffs.size,
                                ),
                            )
                        }
                        item(key = "additions_group") {
                            AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                                items(additionDiffs, key = { it.field.storageKey }) { diff ->
                                    MetadataDiffRow(
                                        diff = diff,
                                        checked = diff.field in session.selectedFields,
                                        isOverwrite = false,
                                        onToggle = {
                                            haptics.toggle(diff.field !in session.selectedFields)
                                            session.toggleField(diff.field)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (overwriteDiffs.isNotEmpty()) {
                        item(key = "overwrites_header") {
                            AperireSectionHeader(
                                title = stringResource(
                                    R.string.book_metadata_lookup_section_overwrites,
                                    overwriteDiffs.size,
                                ),
                            )
                        }
                        item(key = "overwrites_group") {
                            AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                                items(overwriteDiffs, key = { it.field.storageKey }) { diff ->
                                    MetadataDiffRow(
                                        diff = diff,
                                        checked = diff.field in session.selectedFields,
                                        isOverwrite = true,
                                        onToggle = {
                                            haptics.toggle(diff.field !in session.selectedFields)
                                            session.toggleField(diff.field)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        MetadataDiffStickyActionBar(
            selectedFieldCount = session.selectedFields.count { field -> diffs.any { it.field == field } },
            applyRemoteCover = hasCoverOption && session.applyRemoteCover,
            onConfirmApply = {
                haptics.click()
                val updated = MetadataLookupHelper.applySelectedFields(
                    current = currentDraft,
                    candidate = candidate,
                    selectedFields = session.selectedFields,
                )
                onApplyResult(
                    AppliedMetadataLookupResult(
                        updatedDraft = updated,
                        selectedCoverUrl = if (hasCoverOption && session.applyRemoteCover) candidate.fullCoverUrl else null,
                        selectedCoverReferer = if (hasCoverOption && session.applyRemoteCover) candidate.coverReferer else null,
                    )
                )
            },
        )
    }
}

@Composable
private fun MetadataDiffHeader(
    hasDiffs: Boolean,
    hasEmptyDiffs: Boolean,
    isEmptyOnlySelected: Boolean,
    isAllSelected: Boolean,
    onBack: () -> Unit,
    onSelectEmptyOnly: () -> Unit,
    onToggleSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = LOOKUP_HEADER_MIN_HEIGHT),
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = AperireIcons.ArrowBack,
                contentDescription = stringResource(DesignSystemR.string.action_back),
            )
        }

        Text(
            text = stringResource(R.string.book_metadata_lookup_diff_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (hasDiffs) {
            if (hasEmptyDiffs && !isEmptyOnlySelected) {
                IconButton(
                    onClick = onSelectEmptyOnly,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.AutoAwesome,
                        contentDescription = stringResource(R.string.book_metadata_lookup_select_empty_only),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            IconButton(
                onClick = onToggleSelectAll,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = if (isAllSelected) AperireIcons.Deselect else AperireIcons.SelectAll,
                    contentDescription = stringResource(
                        if (isAllSelected) {
                            R.string.book_metadata_lookup_clear_selection
                        } else {
                            R.string.book_metadata_lookup_select_all
                        }
                    ),
                    tint = if (isAllSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun MetadataCandidateSummaryBanner(
    candidate: RemoteMetadataCandidate,
    isEnriching: Boolean,
    thumbCache: LruCache<String, DecodedRemoteImage>,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    modifier: Modifier = Modifier,
) {
    val thumbState = rememberDecodedRemoteImageState(
        url = candidate.thumbnailUrl,
        referer = candidate.coverReferer,
        cache = thumbCache,
        reqWidth = METADATA_THUMB_REQ_W,
        reqHeight = METADATA_THUMB_REQ_H,
        scaleMode = BitmapScaleMode.FILL,
        onLoadPreviewBytes = onLoadPreviewBytes,
    )

    Surface(
        shape = StandaloneListShape,
        color = defaultListContainerColor(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                RemoteLookupImageBox(
                    loadState = thumbState,
                    contentDescription = null,
                    shape = MINI_COVER_SHAPE,
                    fallbackIcon = AperireIcons.Book,
                    fallbackIconSize = 16.dp,
                    modifier = Modifier
                        .width(36.dp)
                        .aspectRatio(BUNKOBON_ASPECT_RATIO),
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = candidate.displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val secondaryText = if (isEnriching) {
                        stringResource(R.string.book_metadata_lookup_enriching)
                    } else {
                        candidate.subtitleSummary
                    }
                    if (!secondaryText.isNullOrBlank()) {
                        Text(
                            text = secondaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isEnriching) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                RemoteLookupSourceBadge(label = stringResource(candidate.source.labelRes()))
            }

            if (isEnriching) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            }
        }
    }
}

@Composable
private fun MetadataCoverMergeCard(
    book: Book,
    candidate: RemoteMetadataCandidate,
    applyRemoteCover: Boolean,
    thumbCache: LruCache<String, DecodedRemoteImage>,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onToggleApplyCover: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewUrl = candidate.thumbnailUrl ?: candidate.fullCoverUrl
    val remoteCoverState = rememberDecodedRemoteImageState(
        url = previewUrl,
        referer = candidate.coverReferer,
        cache = thumbCache,
        reqWidth = METADATA_THUMB_REQ_W,
        reqHeight = METADATA_THUMB_REQ_H,
        scaleMode = BitmapScaleMode.FILL,
        onLoadPreviewBytes = onLoadPreviewBytes,
    )
    val hintRes = if (book.coverPath.isNullOrBlank()) {
        R.string.book_metadata_lookup_cover_hint_missing
    } else {
        R.string.book_metadata_lookup_cover_hint_replace
    }

    AperireListGroup(modifier = modifier.fillMaxWidth()) {
        item(key = "apply_cover_preview") {
            AperireListItem(
                selected = applyRemoteCover,
                onClick = { onToggleApplyCover(!applyRemoteCover) },
                leadingContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        BookCover(
                            book = book,
                            skeuomorphic = false,
                            modifier = Modifier
                                .width(32.dp)
                                .aspectRatio(BUNKOBON_ASPECT_RATIO),
                        )
                        Icon(
                            imageVector = AperireIcons.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        RemoteLookupImageBox(
                            loadState = remoteCoverState,
                            contentDescription = null,
                            shape = MINI_COVER_SHAPE,
                            fallbackIcon = AperireIcons.Image,
                            fallbackIconSize = 14.dp,
                            modifier = Modifier
                                .width(32.dp)
                                .aspectRatio(BUNKOBON_ASPECT_RATIO),
                        )
                    }
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.book_metadata_lookup_also_apply_cover),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(hintRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                trailingContent = {
                    Checkbox(
                        checked = applyRemoteCover,
                        onCheckedChange = onToggleApplyCover,
                    )
                },
            )
        }
    }
}

@Composable
private fun MetadataDiffRow(
    diff: MetadataFieldDiff,
    checked: Boolean,
    isOverwrite: Boolean,
    onToggle: () -> Unit,
) {
    val isLongText = diff.field == BookMetadataField.Description ||
        diff.remoteValue.length >= EXPANDABLE_DIFF_LENGTH_THRESHOLD ||
        (diff.currentValue?.length ?: 0) >= EXPANDABLE_DIFF_LENGTH_THRESHOLD
    var expanded by remember(diff.field) { mutableStateOf(false) }
    val collapsedMaxLines = if (diff.field == BookMetadataField.Description) {
        DIFF_DESCRIPTION_COLLAPSED_LINES
    } else {
        DIFF_COLLAPSED_LINES
    }

    AperireListItem(
        selected = checked,
        onClick = onToggle,
        leadingContent = {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
            )
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.animateContentSize(animationSpec = MotionTokens.SnappyNoBounceIntSize),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(diff.field.labelRes()),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isOverwrite) {
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.book_metadata_lookup_badge_overwrite),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                if (isOverwrite && !diff.currentValue.isNullOrBlank()) {
                    Text(
                        text = diff.currentValue.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                        textDecoration = TextDecoration.LineThrough,
                        maxLines = if (expanded) Int.MAX_VALUE else DIFF_COLLAPSED_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = diff.remoteValue,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else collapsedMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )

                if (isLongText) {
                    Text(
                        text = stringResource(
                            if (expanded) {
                                R.string.book_metadata_lookup_collapse
                            } else {
                                R.string.book_metadata_lookup_expand
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .clip(PillShape)
                            .clickable { expanded = !expanded }
                            .padding(vertical = 2.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun MetadataDiffStickyActionBar(
    selectedFieldCount: Int,
    applyRemoteCover: Boolean,
    onConfirmApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canApply = selectedFieldCount > 0 || applyRemoteCover
    val buttonLabel = when {
        selectedFieldCount > 0 && applyRemoteCover -> pluralStringResource(
            R.plurals.book_metadata_lookup_apply_fields_and_cover,
            selectedFieldCount,
            selectedFieldCount,
        )
        selectedFieldCount > 0 -> pluralStringResource(
            R.plurals.book_metadata_lookup_apply_fields,
            selectedFieldCount,
            selectedFieldCount,
        )
        applyRemoteCover -> stringResource(R.string.book_metadata_lookup_apply_cover_only)
        else -> stringResource(R.string.book_metadata_lookup_apply)
    }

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
                onClick = onConfirmApply,
                enabled = canApply,
                shape = PillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LOOKUP_ACTION_BUTTON_HEIGHT),
            ) {
                Icon(
                    imageVector = AperireIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = buttonLabel)
            }
        }
    }
}

// endregion

// region 4. 辅助映射

@StringRes
internal fun MetadataSearchSource.labelRes(): Int = when (this) {
    MetadataSearchSource.Ndl -> R.string.book_metadata_lookup_source_ndl
    MetadataSearchSource.Bangumi -> R.string.book_metadata_lookup_source_bangumi
    MetadataSearchSource.GoogleBooks -> R.string.book_metadata_lookup_source_google_books
}

private val METADATA_FIELD_LABEL_RES: Map<BookMetadataField, Int> = mapOf(
    BookMetadataField.Title to R.string.book_metadata_field_title,
    BookMetadataField.Author to R.string.book_metadata_field_author,
    BookMetadataField.Description to R.string.book_metadata_field_description,
    BookMetadataField.Series to R.string.book_metadata_field_series,
    BookMetadataField.SeriesPosition to R.string.book_metadata_field_series_position,
    BookMetadataField.Subtitle to R.string.book_metadata_field_subtitle,
    BookMetadataField.OriginalTitle to R.string.book_metadata_field_original_title,
    BookMetadataField.Illustrator to R.string.book_detail_illustrator,
    BookMetadataField.Translator to R.string.book_detail_translator,
    BookMetadataField.ExtraCreators to R.string.book_metadata_field_extra_creators,
    BookMetadataField.Publisher to R.string.book_detail_publisher,
    BookMetadataField.PublishDate to R.string.book_detail_publish_date,
    BookMetadataField.Isbn to R.string.book_detail_isbn,
    BookMetadataField.Language to R.string.book_detail_language,
    BookMetadataField.Subjects to R.string.book_detail_subjects,
    BookMetadataField.SourceUrl to R.string.book_detail_source_url,
    BookMetadataField.Rights to R.string.book_detail_rights,
    BookMetadataField.TitleSort to R.string.book_metadata_field_title_sort,
    BookMetadataField.AuthorSort to R.string.book_metadata_field_author_sort,
    BookMetadataField.PublicationType to R.string.book_detail_publication_type,
    BookMetadataField.Extent to R.string.book_detail_extent,
)

@StringRes
internal fun BookMetadataField.labelRes(): Int = METADATA_FIELD_LABEL_RES.getValue(this)

// endregion
