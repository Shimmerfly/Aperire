@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.dollchestra.aperire.ui.library

import androidx.annotation.StringRes
import androidx.collection.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val METADATA_THUMB_CACHE_SIZE = 48
private const val METADATA_THUMB_REQ_W = 140
private const val METADATA_THUMB_REQ_H = 200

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
    val scope = rememberCoroutineScope()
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
    var searchQuery by remember(book.id) {
        mutableStateOf(
            MetadataLookupHelper.buildInitialQuery(
                book.copy(
                    title = currentDraft.title,
                    isbn = currentDraft.isbn,
                )
            )
        )
    }
    var selectedSource by remember(book.id) {
        mutableStateOf(MetadataSearchSource.Ndl)
    }
    var lookupState by remember(book.id) {
        mutableStateOf<MetadataLookupUiState>(MetadataLookupUiState.Idle)
    }
    var activeSearchJob by remember { mutableStateOf<Job?>(null) }
    var activeEnrichJob by remember { mutableStateOf<Job?>(null) }

    var inspectingCandidate by remember { mutableStateOf<RemoteMetadataCandidate?>(null) }
    var isEnriching by remember { mutableStateOf(false) }
    var selectedFields by remember { mutableStateOf<Set<BookMetadataField>>(emptySet()) }
    var applyRemoteCover by remember { mutableStateOf(false) }

    val resultCache = remember(book.id) {
        mutableStateMapOf<Pair<MetadataSearchSource, String>, List<RemoteMetadataCandidate>>()
    }
    val thumbCache = remember(book.id) {
        LruCache<String, ImageBitmap>(METADATA_THUMB_CACHE_SIZE)
    }

    DisposableEffect(book.id, thumbCache) {
        onDispose {
            activeSearchJob?.cancel()
            activeEnrichJob?.cancel()
            thumbCache.evictAll()
        }
    }

    fun triggerSearch(
        query: String = searchQuery,
        source: MetadataSearchSource = selectedSource,
        forceRefresh: Boolean = false,
    ) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            lookupState = MetadataLookupUiState.Success(emptyList())
            return
        }
        val key = source to trimmed
        if (!forceRefresh) {
            resultCache[key]?.let { cached ->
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

    fun openCandidateDiff(candidate: RemoteMetadataCandidate) {
        activeEnrichJob?.cancel()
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

    LaunchedEffect(book.id) {
        if (searchQuery.isNotBlank() && lookupState is MetadataLookupUiState.Idle) {
            triggerSearch(searchQuery, selectedSource)
        }
    }

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.88f,
    ) {
        val activeCandidate = inspectingCandidate
        if (activeCandidate == null) {
            MetadataLookupSearchPane(
                searchQuery = searchQuery,
                onQueryChange = { searchQuery = it },
                onSubmitSearch = {
                    keyboardController?.hide()
                    triggerSearch(searchQuery, selectedSource, forceRefresh = true)
                },
                suggestedQueries = suggestedQueries,
                onSelectSuggestion = { suggestion ->
                    searchQuery = suggestion
                    keyboardController?.hide()
                    triggerSearch(suggestion, selectedSource)
                },
                selectedSource = selectedSource,
                onSelectSource = { source ->
                    if (source != selectedSource) {
                        selectedSource = source
                        triggerSearch(searchQuery, source)
                    }
                },
                lookupState = lookupState,
                thumbCache = thumbCache,
                onLoadPreviewBytes = onLoadPreviewBytes,
                onSelectCandidate = ::openCandidateDiff,
                onClose = onDismiss,
            )
        } else {
            val diffs = remember(currentDraft, activeCandidate) {
                MetadataLookupHelper.buildFieldDiffs(currentDraft, activeCandidate)
            }
            MetadataLookupDiffPane(
                candidate = activeCandidate,
                diffs = diffs,
                isEnriching = isEnriching,
                selectedFields = selectedFields,
                hasCoverOption = !activeCandidate.fullCoverUrl.isNullOrBlank(),
                applyRemoteCover = applyRemoteCover,
                onToggleField = { field ->
                    selectedFields = if (field in selectedFields) {
                        selectedFields - field
                    } else {
                        selectedFields + field
                    }
                },
                onSelectEmptyOnly = {
                    selectedFields = diffs.filter { it.isCurrentEmpty }.map { it.field }.toSet()
                },
                onSelectAll = {
                    selectedFields = diffs.map { it.field }.toSet()
                },
                onToggleApplyCover = { applyRemoteCover = it },
                onBackToResults = {
                    activeEnrichJob?.cancel()
                    isEnriching = false
                    inspectingCandidate = null
                },
                onConfirmApply = {
                    val updated = MetadataLookupHelper.applySelectedFields(
                        current = currentDraft,
                        candidate = activeCandidate,
                        selectedFields = selectedFields,
                    )
                    onApplyResult(
                        AppliedMetadataLookupResult(
                            updatedDraft = updated,
                            selectedCoverUrl = if (applyRemoteCover) activeCandidate.fullCoverUrl else null,
                            selectedCoverReferer = if (applyRemoteCover) activeCandidate.coverReferer else null,
                        )
                    )
                },
            )
        }
    }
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
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.book_metadata_lookup_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onClose) {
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
                            Icon(imageVector = AperireIcons.Close, contentDescription = null)
                        }
                    }
                    IconButton(onClick = onSubmitSearch) {
                        Icon(imageVector = AperireIcons.Search, contentDescription = null)
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
            shape = ExpressiveShapes.medium,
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
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ContainedLoadingIndicator()
                }
            }
            is MetadataLookupUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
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
            is MetadataLookupUiState.Success -> {
                if (lookupState.items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.book_metadata_lookup_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 460.dp),
                    ) {
                        items(lookupState.items, key = { it.id }) { candidate ->
                            MetadataCandidateRow(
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

@Composable
private fun MetadataCandidateRow(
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

    Surface(
        shape = ExpressiveShapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ExpressiveShapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(46.dp)
                    .aspectRatio(BUNKOBON_ASPECT_RATIO)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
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

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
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

            Icon(
                imageVector = AperireIcons.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBackToResults) {
                Icon(
                    imageVector = AperireIcons.ArrowBack,
                    contentDescription = null,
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.book_metadata_lookup_no_changes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 420.dp),
            ) {
                if (diffs.isNotEmpty()) {
                    item(key = "diff_group") {
                        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            items(diffs, key = { it.field.storageKey }) { diff ->
                                val checked = diff.field in selectedFields
                                ExpressiveSegmentedListItem(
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
                        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                            item(key = "apply_cover") {
                                ExpressiveSegmentedListItem(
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
