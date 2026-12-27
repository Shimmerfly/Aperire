@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.dollchestra.aperire.ui.library

import androidx.annotation.StringRes
import androidx.collection.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.dollchestra.aperire.ui.components.book.decodeBookThumbnailBitmap
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneSegmentShape
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val METADATA_THUMB_CACHE_SIZE = 48
private const val METADATA_THUMB_REQ_W = 140
private const val METADATA_THUMB_REQ_H = 200
private const val LOOKUP_SHEET_MAX_HEIGHT_FRACTION = 0.88f
private val LOOKUP_BACK_BUTTON_SIZE = 40.dp
private val LOOKUP_HEADER_MIN_HEIGHT = 40.dp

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
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        maxHeightFraction = LOOKUP_SHEET_MAX_HEIGHT_FRACTION,
    ) {
        AperireSheetDrillDownHost(
            backStack = routeStack,
            onPop = ::popToSearch,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding(),
        ) { route ->
            when (route) {
                MetadataLookupSheetRoute.Search -> MetadataLookupSearchPage(
                    book = book,
                    currentDraft = currentDraft,
                    session = session,
                    onLoadPreviewBytes = onLoadPreviewBytes,
                    onSelectCandidate = { candidate ->
                        session.openCandidateDiff(candidate, currentDraft)
                        val target = MetadataLookupSheetRoute.Diff(candidate.id)
                        if (routeStack.last() != target) {
                            routeStack = routeStack + target
                        }
                    },
                    onClose = onDismiss,
                )
                is MetadataLookupSheetRoute.Diff -> MetadataLookupDiffPage(
                    currentDraft = currentDraft,
                    session = session,
                    onBackToResults = ::popToSearch,
                    onApplyResult = onApplyResult,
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
    val thumbCache = LruCache<String, ImageBitmap>(METADATA_THUMB_CACHE_SIZE)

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
                }
            )
        }
    }

    fun selectSource(source: MetadataSearchSource) {
        if (source != selectedSource) {
            selectedSource = source
            triggerSearch(searchQuery, source)
        }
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

@Composable
private fun MetadataLookupSearchPage(
    book: Book,
    currentDraft: BookMetadataDraft,
    session: MetadataLookupSessionState,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onSelectCandidate: (RemoteMetadataCandidate) -> Unit,
    onClose: () -> Unit,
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

    MetadataLookupSearchPane(
        searchQuery = session.searchQuery,
        onQueryChange = { session.searchQuery = it },
        onSubmitSearch = {
            keyboardController?.hide()
            session.triggerSearch(session.searchQuery, session.selectedSource, forceRefresh = true)
        },
        suggestedQueries = suggestedQueries,
        onSelectSuggestion = { suggestion ->
            session.searchQuery = suggestion
            keyboardController?.hide()
            session.triggerSearch(suggestion, session.selectedSource)
        },
        selectedSource = session.selectedSource,
        onSelectSource = session::selectSource,
        lookupState = session.lookupState,
        thumbCache = session.thumbCache,
        onLoadPreviewBytes = onLoadPreviewBytes,
        onSelectCandidate = { candidate ->
            keyboardController?.hide()
            onSelectCandidate(candidate)
        },
        onClose = {
            keyboardController?.hide()
            onClose()
        },
    )
}

@Composable
private fun MetadataLookupDiffPage(
    currentDraft: BookMetadataDraft,
    session: MetadataLookupSessionState,
    onBackToResults: () -> Unit,
    onApplyResult: (AppliedMetadataLookupResult) -> Unit,
) {
    val activeCandidate = session.inspectingCandidate ?: return
    val diffs = remember(currentDraft, activeCandidate) {
        MetadataLookupHelper.buildFieldDiffs(currentDraft, activeCandidate)
    }
    MetadataLookupDiffPane(
        candidate = activeCandidate,
        diffs = diffs,
        isEnriching = session.isEnriching,
        selectedFields = session.selectedFields,
        hasCoverOption = !activeCandidate.fullCoverUrl.isNullOrBlank(),
        applyRemoteCover = session.applyRemoteCover,
        onToggleField = session::toggleField,
        onSelectEmptyOnly = {
            session.selectFields(diffs.filter { it.isCurrentEmpty }.map { it.field }.toSet())
        },
        onSelectAll = {
            session.selectFields(diffs.map { it.field }.toSet())
        },
        onToggleApplyCover = session::updateApplyRemoteCover,
        onBackToResults = onBackToResults,
        onConfirmApply = {
            val updated = MetadataLookupHelper.applySelectedFields(
                current = currentDraft,
                candidate = activeCandidate,
                selectedFields = session.selectedFields,
            )
            onApplyResult(
                AppliedMetadataLookupResult(
                    updatedDraft = updated,
                    selectedCoverUrl = if (session.applyRemoteCover) activeCandidate.fullCoverUrl else null,
                    selectedCoverReferer = if (session.applyRemoteCover) activeCandidate.coverReferer else null,
                )
            )
        },
    )
}

@Composable
private fun MetadataLookupSearchPane(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    suggestedQueries: List<String>,
    onSelectSuggestion: (String) -> Unit,
    selectedSource: MetadataSearchSource,
    onSelectSource: (MetadataSearchSource) -> Unit,
    lookupState: MetadataLookupUiState,
    thumbCache: LruCache<String, ImageBitmap>,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onSelectCandidate: (RemoteMetadataCandidate) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(LOOKUP_BACK_BUTTON_SIZE),
            ) {
                Icon(
                    imageVector = AperireIcons.Close,
                    contentDescription = null,
                )
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onQueryChange,
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = AperireIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.book_metadata_lookup_query_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.book_metadata_clear_field),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = onSubmitSearch) {
                        Icon(
                            imageVector = AperireIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
            shape = PillShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                unfocusedBorderColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (suggestedQueries.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(suggestedQueries, key = { it }) { suggestion ->
                    AperireSuggestionChip(
                        label = suggestion,
                        onClick = { onSelectSuggestion(suggestion) },
                    )
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            MetadataSearchSource.entries.forEach { source ->
                AperireFilterChip(
                    label = stringResource(source.labelRes()),
                    selected = source == selectedSource,
                    onClick = { onSelectSource(source) },
                )
            }
        }

        when (lookupState) {
            MetadataLookupUiState.Idle,
            MetadataLookupUiState.Loading -> {
                Surface(
                    shape = StandaloneSegmentShape,
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ContainedLoadingIndicator()
                    }
                }
            }
            is MetadataLookupUiState.Error -> {
                Surface(
                    shape = StandaloneSegmentShape,
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.book_metadata_lookup_failed,
                                lookupState.message.orEmpty(),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            is MetadataLookupUiState.Success -> {
                if (lookupState.items.isEmpty()) {
                    Surface(
                        shape = StandaloneSegmentShape,
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.book_metadata_lookup_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                    ) {
                        item(key = "lookup_candidates_group") {
                            AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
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
}

@Composable
private fun MetadataCandidateSegmentedRow(
    candidate: RemoteMetadataCandidate,
    thumbCache: LruCache<String, ImageBitmap>,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onClick: () -> Unit,
) {
    val thumbUrl = candidate.thumbnailUrl
    val thumbBitmap by produceState<ImageBitmap?>(
        initialValue = thumbUrl?.let { thumbCache[it] },
        key1 = thumbUrl,
        key2 = onLoadPreviewBytes,
    ) {
        if (value != null || thumbUrl.isNullOrBlank() || onLoadPreviewBytes == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = onLoadPreviewBytes(thumbUrl, candidate.coverReferer) ?: return@withContext null
            decodeBookThumbnailBitmap(
                bytes = bytes,
                reqWidth = METADATA_THUMB_REQ_W,
                reqHeight = METADATA_THUMB_REQ_H,
                scaleMode = BitmapScaleMode.FILL,
            )?.also { thumbCache.put(thumbUrl, it) }
        }
    }

    AperireSegmentedListItem(
        selected = false,
        onClick = onClick,
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(46.dp)
                    .aspectRatio(BUNKOBON_ASPECT_RATIO)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                val bmp = thumbBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Icon(
                        imageVector = AperireIcons.Book,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = candidate.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                candidate.subtitleSummary?.let { summary ->
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = pluralStringResource(
                        R.plurals.book_metadata_lookup_fields_count,
                        candidate.populatedFieldCount,
                        candidate.populatedFieldCount,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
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
private fun MetadataLookupDiffPane(
    candidate: RemoteMetadataCandidate,
    diffs: List<MetadataFieldDiff>,
    isEnriching: Boolean,
    selectedFields: Set<BookMetadataField>,
    hasCoverOption: Boolean,
    applyRemoteCover: Boolean,
    onToggleField: (BookMetadataField) -> Unit,
    onSelectEmptyOnly: () -> Unit,
    onSelectAll: () -> Unit,
    onToggleApplyCover: (Boolean) -> Unit,
    onBackToResults: () -> Unit,
    onConfirmApply: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = LOOKUP_HEADER_MIN_HEIGHT),
        ) {
            IconButton(
                onClick = onBackToResults,
                modifier = Modifier.size(LOOKUP_BACK_BUTTON_SIZE),
            ) {
                Icon(
                    imageVector = AperireIcons.ArrowBack,
                    contentDescription = stringResource(DesignSystemR.string.action_back),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.book_metadata_lookup_diff_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = candidate.displayTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isEnriching) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (isEnriching) {
            Text(
                text = stringResource(R.string.book_metadata_lookup_enriching),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (diffs.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilledTonalButton(
                    onClick = onSelectEmptyOnly,
                    shape = PillShape,
                ) {
                    Text(text = stringResource(R.string.book_metadata_lookup_select_empty_only))
                }
                TextButton(
                    onClick = onSelectAll,
                    shape = PillShape,
                ) {
                    Text(text = stringResource(R.string.book_metadata_lookup_select_all))
                }
            }
        }

        if (diffs.isEmpty() && !hasCoverOption) {
            Surface(
                shape = StandaloneSegmentShape,
                color = MaterialTheme.colorScheme.surfaceBright,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.book_metadata_lookup_no_changes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            ) {
                if (diffs.isNotEmpty()) {
                    item(key = "diff_group") {
                        AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            items(diffs, key = { it.field.storageKey }) { diff ->
                                val checked = diff.field in selectedFields
                                AperireSegmentedListItem(
                                    selected = checked,
                                    onClick = { onToggleField(diff.field) },
                                    leadingContent = {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { onToggleField(diff.field) },
                                        )
                                    },
                                    content = {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = stringResource(diff.field.labelRes()),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            if (!diff.isCurrentEmpty) {
                                                Text(
                                                    text = diff.currentValue.orEmpty(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.outline,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Text(
                                                text = diff.remoteValue,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = if (diff.field == BookMetadataField.Description) 4 else 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                if (hasCoverOption) {
                    item(key = "cover_option") {
                        AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "apply_cover") {
                                AperireSegmentedListItem(
                                    selected = applyRemoteCover,
                                    onClick = { onToggleApplyCover(!applyRemoteCover) },
                                    leadingContent = {
                                        Checkbox(
                                            checked = applyRemoteCover,
                                            onCheckedChange = onToggleApplyCover,
                                        )
                                    },
                                    content = {
                                        Text(
                                            text = stringResource(R.string.book_metadata_lookup_also_apply_cover),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onConfirmApply,
            enabled = selectedFields.isNotEmpty() || applyRemoteCover,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = AperireIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.book_metadata_lookup_apply))
        }
    }
}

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
