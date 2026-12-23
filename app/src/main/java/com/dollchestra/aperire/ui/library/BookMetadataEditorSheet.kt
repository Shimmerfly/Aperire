@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.dollchestra.aperire.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch

private val COMMON_LANGUAGE_PRESETS = listOf(
    "zh-CN" to "中文(简)",
    "zh-TW" to "中文(繁)",
    "ja" to "日本語",
    "en" to "English",
    "ko" to "한국어",
)

private val SERIES_POS_INPUT_REGEX = Regex("""^\d*(?:\.\d*)?$""")

@Stable
private class MetadataEditorFormState(val initialDraft: BookMetadataDraft) {
    var title by mutableStateOf(initialDraft.title)
    var author by mutableStateOf(initialDraft.author.orEmpty())
    var series by mutableStateOf(initialDraft.series.orEmpty())
    var seriesPositionText by mutableStateOf(
        initialDraft.seriesPosition?.let(BookMetadataDraft::formatSeriesPosition).orEmpty()
    )
    var description by mutableStateOf(initialDraft.description.orEmpty())
    var subjectTags by mutableStateOf(BookMetadataSanitizer.splitSubjects(initialDraft.subjects))
    var pendingTagInput by mutableStateOf("")

    var subtitle by mutableStateOf(initialDraft.subtitle.orEmpty())
    var originalTitle by mutableStateOf(initialDraft.originalTitle.orEmpty())
    var illustrator by mutableStateOf(initialDraft.illustrator.orEmpty())
    var translator by mutableStateOf(initialDraft.translator.orEmpty())
    var publisher by mutableStateOf(initialDraft.publisher.orEmpty())
    var publishDate by mutableStateOf(initialDraft.publishDate.orEmpty())
    var isbn by mutableStateOf(initialDraft.isbn.orEmpty())
    var language by mutableStateOf(initialDraft.language.orEmpty())
    var sourceUrl by mutableStateOf(initialDraft.sourceUrl.orEmpty())
    var rights by mutableStateOf(initialDraft.rights.orEmpty())

    var titleSort by mutableStateOf(initialDraft.titleSort.orEmpty())
    var authorSort by mutableStateOf(initialDraft.authorSort.orEmpty())
    var publicationType by mutableStateOf(initialDraft.publicationType.orEmpty())
    var extent by mutableStateOf(initialDraft.extent.orEmpty())

    var publicationExpanded by mutableStateOf(hasAnyPublicationField(initialDraft))
    var advancedExpanded by mutableStateOf(false)
    var pendingRemoteCover by mutableStateOf<Pair<String, String?>?>(null)

    val isTitleValid: Boolean
        get() = title.isNotBlank()

    val showIsbnWarning: Boolean
        get() = isbn.isNotBlank() && !BookMetadataSanitizer.isValidIsbn(isbn)

    val hasStaleSortKeys: Boolean
        get() {
            val titleChanged = title.trim() != initialDraft.title.trim()
            val titleSortLegacy = titleSort.isNotBlank() && titleSort == initialDraft.titleSort.orEmpty()
            val authorChanged = author.trim() != initialDraft.author.orEmpty().trim()
            val authorSortLegacy = authorSort.isNotBlank() && authorSort == initialDraft.authorSort.orEmpty()
            return (titleChanged && titleSortLegacy) || (authorChanged && authorSortLegacy)
        }

    fun buildDraft(): BookMetadataDraft {
        val mergedTags = (subjectTags + BookMetadataSanitizer.splitSubjects(pendingTagInput)).distinct()
        return BookMetadataDraft(
            title = title,
            author = author.ifBlank { null },
            description = description.ifBlank { null },
            series = series.ifBlank { null },
            seriesPosition = seriesPositionText.trim().toFloatOrNull()?.takeIf { it >= 0f },
            subtitle = subtitle.ifBlank { null },
            originalTitle = originalTitle.ifBlank { null },
            illustrator = illustrator.ifBlank { null },
            translator = translator.ifBlank { null },
            publisher = publisher.ifBlank { null },
            publishDate = publishDate.ifBlank { null },
            isbn = isbn.ifBlank { null },
            language = language.ifBlank { null },
            subjects = BookMetadataSanitizer.joinSubjects(mergedTags),
            sourceUrl = sourceUrl.ifBlank { null },
            rights = rights.ifBlank { null },
            titleSort = titleSort.ifBlank { null },
            authorSort = authorSort.ifBlank { null },
            publicationType = publicationType.ifBlank { null },
            extent = extent.ifBlank { null },
        )
    }

    fun hasUnsavedChanges(): Boolean = buildDraft() != initialDraft || pendingRemoteCover != null

    fun applyDraft(draft: BookMetadataDraft) {
        title = draft.title
        author = draft.author.orEmpty()
        series = draft.series.orEmpty()
        seriesPositionText = draft.seriesPosition?.let(BookMetadataDraft::formatSeriesPosition).orEmpty()
        description = draft.description.orEmpty()
        subjectTags = BookMetadataSanitizer.splitSubjects(draft.subjects)
        pendingTagInput = ""
        subtitle = draft.subtitle.orEmpty()
        originalTitle = draft.originalTitle.orEmpty()
        illustrator = draft.illustrator.orEmpty()
        translator = draft.translator.orEmpty()
        publisher = draft.publisher.orEmpty()
        publishDate = draft.publishDate.orEmpty()
        isbn = draft.isbn.orEmpty()
        language = draft.language.orEmpty()
        sourceUrl = draft.sourceUrl.orEmpty()
        rights = draft.rights.orEmpty()
        titleSort = draft.titleSort.orEmpty()
        authorSort = draft.authorSort.orEmpty()
        publicationType = draft.publicationType.orEmpty()
        extent = draft.extent.orEmpty()
        if (hasAnyPublicationField(draft)) {
            publicationExpanded = true
        }
    }

    fun clearStaleSortKeys() {
        if (title.trim() != initialDraft.title.trim()) titleSort = ""
        if (author.trim() != initialDraft.author.orEmpty().trim()) authorSort = ""
    }

    fun addTags(raw: String) {
        val additions = BookMetadataSanitizer.splitSubjects(raw)
        if (additions.isNotEmpty()) {
            subjectTags = (subjectTags + additions).distinct()
            pendingTagInput = ""
        }
    }

    companion object {
        private fun hasAnyPublicationField(draft: BookMetadataDraft): Boolean = listOf(
            draft.subtitle,
            draft.originalTitle,
            draft.illustrator,
            draft.translator,
            draft.publisher,
            draft.publishDate,
            draft.isbn,
            draft.language,
            draft.sourceUrl,
            draft.rights,
        ).any { !it.isNullOrBlank() }
    }
}

@Composable
internal fun BookMetadataEditorSheet(
    book: Book,
    suggestions: MetadataLibrarySuggestions,
    onSave: suspend (BookMetadataDraft) -> Result<Book>,
    onRestoreOriginal: (suspend () -> Result<Book>)?,
    onSearchRemoteMetadata: (suspend (query: String, source: MetadataSearchSource) -> Result<List<RemoteMetadataCandidate>>)?,
    onEnrichRemoteCandidate: (suspend (RemoteMetadataCandidate) -> RemoteMetadataCandidate)?,
    onLoadRemotePreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onApplyRemoteCoverUrl: (suspend (url: String, referer: String?) -> Result<Book>)?,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val form = remember(book.id, book.metadataUpdatedAt) {
        MetadataEditorFormState(BookMetadataDraft.fromBook(book))
    }

    var isSaving by remember { mutableStateOf(false) }
    var showLookupSheet by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val canLookup = onSearchRemoteMetadata != null && onEnrichRemoteCandidate != null
    val savedMsg = stringResource(R.string.book_metadata_saved)
    val saveFailedMsg = stringResource(R.string.book_metadata_save_failed)
    val restoredMsg = stringResource(R.string.book_metadata_restored)
    val restoreFailedMsg = stringResource(R.string.book_metadata_restore_failed)

    fun requestClose() {
        if (!isSaving) {
            if (form.hasUnsavedChanges()) showDiscardConfirm = true else onDismiss()
        }
    }

    fun handleSave() {
        if (!form.isTitleValid || isSaving) return
        isSaving = true
        scope.launch {
            val saved = performMetadataSave(form.buildDraft(), form.pendingRemoteCover, onSave, onApplyRemoteCoverUrl)
            isSaving = false
            onShowMessage(if (saved) savedMsg else saveFailedMsg)
            if (saved) onDismiss()
        }
    }

    fun handleRestore() {
        val restoreAction = onRestoreOriginal ?: return
        showRestoreConfirm = false
        isSaving = true
        scope.launch {
            val result = restoreAction()
            isSaving = false
            result.onSuccess { restored ->
                form.applyDraft(BookMetadataDraft.fromBook(restored))
                form.pendingRemoteCover = null
                onShowMessage(restoredMsg)
                onDismiss()
            }.onFailure {
                onShowMessage(restoreFailedMsg)
            }
        }
    }

    MetadataEditorOverlays(
        book = book,
        form = form,
        showDiscardConfirm = showDiscardConfirm,
        showRestoreConfirm = showRestoreConfirm && onRestoreOriginal != null,
        showLookupSheet = showLookupSheet && canLookup,
        onDismissDiscard = { showDiscardConfirm = false },
        onConfirmDiscard = {
            showDiscardConfirm = false
            onDismiss()
        },
        onDismissRestore = { showRestoreConfirm = false },
        onConfirmRestore = ::handleRestore,
        onSearchRemoteMetadata = onSearchRemoteMetadata,
        onEnrichRemoteCandidate = onEnrichRemoteCandidate,
        onLoadRemotePreviewBytes = onLoadRemotePreviewBytes,
        onDismissLookup = { showLookupSheet = false },
    )

    AperireModalBottomSheet(
        onDismissRequest = ::requestClose,
        dismissible = !isSaving,
        maxHeightFraction = 0.92f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetadataEditorHeader(
                canLookup = canLookup,
                canSave = form.isTitleValid && !isSaving && form.hasUnsavedChanges(),
                isSaving = isSaving,
                onOpenLookup = { showLookupSheet = true },
                onSave = ::handleSave,
            )

            if (form.hasStaleSortKeys) {
                MetadataStaleSortBanner(onClearSortKeys = form::clearStaleSortKeys)
            }

            MetadataEditorFormBody(
                form = form,
                suggestions = suggestions,
                showRestoreAction = book.hasLocalSource && onRestoreOriginal != null,
                onRequestRestore = { if (!isSaving) showRestoreConfirm = true },
            )
        }
    }
}

@Composable
private fun MetadataEditorOverlays(
    book: Book,
    form: MetadataEditorFormState,
    showDiscardConfirm: Boolean,
    showRestoreConfirm: Boolean,
    showLookupSheet: Boolean,
    onDismissDiscard: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onDismissRestore: () -> Unit,
    onConfirmRestore: () -> Unit,
    onSearchRemoteMetadata: (suspend (query: String, source: MetadataSearchSource) -> Result<List<RemoteMetadataCandidate>>)?,
    onEnrichRemoteCandidate: (suspend (RemoteMetadataCandidate) -> RemoteMetadataCandidate)?,
    onLoadRemotePreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onDismissLookup: () -> Unit,
) {
    MetadataEditorDialogs(
        showDiscardConfirm = showDiscardConfirm,
        showRestoreConfirm = showRestoreConfirm,
        onDismissDiscard = onDismissDiscard,
        onConfirmDiscard = onConfirmDiscard,
        onDismissRestore = onDismissRestore,
        onConfirmRestore = onConfirmRestore,
    )
    if (showLookupSheet && onSearchRemoteMetadata != null && onEnrichRemoteCandidate != null) {
        BookMetadataLookupSheet(
            book = book,
            currentDraft = form.buildDraft(),
            onSearchMetadata = onSearchRemoteMetadata,
            onEnrichCandidate = onEnrichRemoteCandidate,
            onLoadPreviewBytes = onLoadRemotePreviewBytes,
            onApplyResult = { applied ->
                form.applyDraft(applied.updatedDraft)
                if (!applied.selectedCoverUrl.isNullOrBlank()) {
                    form.pendingRemoteCover = applied.selectedCoverUrl to applied.selectedCoverReferer
                }
                onDismissLookup()
            },
            onDismiss = onDismissLookup,
        )
    }
}

private suspend fun performMetadataSave(
    draft: BookMetadataDraft,
    pendingCover: Pair<String, String?>?,
    onSave: suspend (BookMetadataDraft) -> Result<Book>,
    onApplyRemoteCoverUrl: (suspend (url: String, referer: String?) -> Result<Book>)?,
): Boolean {
    val saveResult = onSave(draft)
    if (saveResult.isSuccess && pendingCover != null && onApplyRemoteCoverUrl != null) {
        val coverResult = onApplyRemoteCoverUrl(pendingCover.first, pendingCover.second)
        if (coverResult.isFailure) {
            // 封面替换失败不阻断元数据保存成功闭环
        }
    }
    return saveResult.isSuccess
}

@Composable
private fun MetadataEditorFormBody(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
    showRestoreAction: Boolean,
    onRequestRestore: () -> Unit,
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 580.dp),
    ) {
        item(key = "section_core") {
            EditorSectionLabel(text = stringResource(R.string.book_metadata_section_core))
        }
        item(key = "core_fields") {
            MetadataCoreFields(form = form, suggestions = suggestions)
        }
        item(key = "section_publication") {
            ExpandableSectionHeader(
                title = stringResource(R.string.book_metadata_section_publication),
                expanded = form.publicationExpanded,
                onToggle = { form.publicationExpanded = !form.publicationExpanded },
            )
        }
        item(key = "publication_fields") {
            AnimatedVisibility(visible = form.publicationExpanded) {
                MetadataPublicationFields(form = form, suggestions = suggestions)
            }
        }
        item(key = "section_advanced") {
            ExpandableSectionHeader(
                title = stringResource(R.string.book_metadata_section_advanced),
                expanded = form.advancedExpanded,
                onToggle = { form.advancedExpanded = !form.advancedExpanded },
            )
        }
        item(key = "advanced_fields") {
            AnimatedVisibility(visible = form.advancedExpanded) {
                MetadataAdvancedFields(form = form)
            }
        }
        if (showRestoreAction) {
            item(key = "restore_action") {
                MetadataRestoreRow(onClick = onRequestRestore)
            }
        }
    }
}

@Composable
private fun MetadataEditorDialogs(
    showDiscardConfirm: Boolean,
    showRestoreConfirm: Boolean,
    onDismissDiscard: () -> Unit,
    onConfirmDiscard: () -> Unit,
    onDismissRestore: () -> Unit,
    onConfirmRestore: () -> Unit,
) {
    if (showDiscardConfirm) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_metadata_discard_title),
            message = stringResource(R.string.book_metadata_discard_msg),
            isDestructive = true,
            confirmText = stringResource(R.string.book_metadata_discard_action),
            onConfirm = onConfirmDiscard,
            onDismiss = onDismissDiscard,
        )
    }
    if (showRestoreConfirm) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_metadata_restore_confirm_title),
            message = stringResource(R.string.book_metadata_restore_confirm_msg),
            isDestructive = true,
            confirmText = stringResource(DesignSystemR.string.action_confirm),
            onConfirm = onConfirmRestore,
            onDismiss = onDismissRestore,
        )
    }
}

@Composable
private fun MetadataEditorHeader(
    canLookup: Boolean,
    canSave: Boolean,
    isSaving: Boolean,
    onOpenLookup: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(R.string.book_metadata_editor_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (canLookup) {
            FilledTonalButton(
                onClick = onOpenLookup,
                enabled = !isSaving,
                shape = PillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.book_metadata_lookup_action),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Button(
            onClick = onSave,
            enabled = canSave,
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = stringResource(R.string.book_metadata_save),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun MetadataStaleSortBanner(onClearSortKeys: () -> Unit) {
    Surface(
        shape = ExpressiveShapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.book_metadata_sort_stale_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClearSortKeys) {
                Text(text = stringResource(R.string.book_metadata_sort_clear_action))
            }
        }
    }
}

@Composable
private fun MetadataCoreFields(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = form.title,
            onValueChange = { form.title = it },
            label = { Text(stringResource(R.string.book_metadata_field_title)) },
            isError = !form.isTitleValid,
            supportingText = if (!form.isTitleValid) {
                { Text(stringResource(R.string.book_metadata_field_title_required)) }
            } else {
                null
            },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.author,
            onValueChange = { form.author = it },
            label = { Text(stringResource(R.string.book_metadata_field_author)) },
            placeholder = { Text(stringResource(R.string.book_metadata_creators_hint)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        FilteredSuggestionRow(
            query = form.author,
            candidates = suggestions.authors,
            onPick = { form.author = it },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = form.series,
                onValueChange = {
                    form.series = it
                    if (it.isBlank()) form.seriesPositionText = ""
                },
                label = { Text(stringResource(R.string.book_metadata_field_series)) },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = form.seriesPositionText,
                onValueChange = { raw ->
                    if (raw.isEmpty() || raw.matches(SERIES_POS_INPUT_REGEX)) {
                        form.seriesPositionText = raw
                    }
                },
                enabled = form.series.isNotBlank(),
                label = { Text(stringResource(R.string.book_metadata_field_series_position)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = ExpressiveShapes.medium,
                modifier = Modifier.width(96.dp),
            )
        }
        FilteredSuggestionRow(
            query = form.series,
            candidates = suggestions.series,
            onPick = { form.series = it },
        )
        OutlinedTextField(
            value = form.description,
            onValueChange = { form.description = it },
            label = { Text(stringResource(R.string.book_metadata_field_description)) },
            minLines = 3,
            maxLines = 6,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        SubjectTagEditorBlock(
            tags = form.subjectTags,
            pendingInput = form.pendingTagInput,
            suggestedTags = suggestions.subjects,
            onPendingInputChange = { form.pendingTagInput = it },
            onAddTag = form::addTags,
            onRemoveTag = { tag -> form.subjectTags = form.subjectTags - tag },
        )
    }
}

@Composable
private fun MetadataPublicationFields(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = form.subtitle,
            onValueChange = { form.subtitle = it },
            label = { Text(stringResource(R.string.book_metadata_field_subtitle)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.originalTitle,
            onValueChange = { form.originalTitle = it },
            label = { Text(stringResource(R.string.book_metadata_field_original_title)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.illustrator,
            onValueChange = { form.illustrator = it },
            label = { Text(stringResource(R.string.book_detail_illustrator)) },
            placeholder = { Text(stringResource(R.string.book_metadata_creators_hint)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.translator,
            onValueChange = { form.translator = it },
            label = { Text(stringResource(R.string.book_detail_translator)) },
            placeholder = { Text(stringResource(R.string.book_metadata_creators_hint)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.publisher,
            onValueChange = { form.publisher = it },
            label = { Text(stringResource(R.string.book_detail_publisher)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        FilteredSuggestionRow(
            query = form.publisher,
            candidates = suggestions.publishers,
            onPick = { form.publisher = it },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = form.publishDate,
                onValueChange = { form.publishDate = it },
                label = { Text(stringResource(R.string.book_detail_publish_date)) },
                placeholder = { Text("YYYY-MM-DD") },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = form.language,
                onValueChange = { form.language = it },
                label = { Text(stringResource(R.string.book_detail_language)) },
                placeholder = { Text("zh-CN / ja") },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                modifier = Modifier.weight(1f),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(COMMON_LANGUAGE_PRESETS, key = { it.first }) { (code, label) ->
                AperireFilterChip(
                    label = label,
                    selected = form.language.equals(code, ignoreCase = true),
                    onClick = { form.language = if (form.language.equals(code, ignoreCase = true)) "" else code },
                )
            }
        }
        OutlinedTextField(
            value = form.isbn,
            onValueChange = { form.isbn = it },
            label = { Text(stringResource(R.string.book_detail_isbn)) },
            supportingText = if (form.showIsbnWarning) {
                { Text(stringResource(R.string.book_metadata_field_isbn_invalid)) }
            } else {
                null
            },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.sourceUrl,
            onValueChange = { form.sourceUrl = it },
            label = { Text(stringResource(R.string.book_detail_source_url)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.rights,
            onValueChange = { form.rights = it },
            label = { Text(stringResource(R.string.book_detail_rights)) },
            minLines = 2,
            maxLines = 4,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MetadataAdvancedFields(form: MetadataEditorFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = form.titleSort,
            onValueChange = { form.titleSort = it },
            label = { Text(stringResource(R.string.book_metadata_field_title_sort)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.authorSort,
            onValueChange = { form.authorSort = it },
            label = { Text(stringResource(R.string.book_metadata_field_author_sort)) },
            singleLine = true,
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = form.publicationType,
                onValueChange = { form.publicationType = it },
                label = { Text(stringResource(R.string.book_detail_publication_type)) },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = form.extent,
                onValueChange = { form.extent = it },
                label = { Text(stringResource(R.string.book_detail_extent)) },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MetadataRestoreRow(onClick: () -> Unit) {
    SegmentedGroup(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
    ) {
        item(key = "restore_original") {
            ExpressiveSegmentedListItem(
                selected = false,
                onClick = onClick,
                leadingContent = {
                    Icon(
                        imageVector = AperireIcons.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                },
                content = {
                    Text(
                        text = stringResource(R.string.book_metadata_restore_original),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
        }
    }
}

@Composable
private fun SubjectTagEditorBlock(
    tags: List<String>,
    pendingInput: String,
    suggestedTags: List<String>,
    onPendingInputChange: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = pendingInput,
            onValueChange = onPendingInputChange,
            label = { Text(stringResource(R.string.book_detail_subjects)) },
            placeholder = { Text(stringResource(R.string.book_metadata_subjects_hint)) },
            singleLine = true,
            trailingIcon = {
                if (pendingInput.isNotBlank()) {
                    TextButton(onClick = { onAddTag(pendingInput) }) {
                        Text(text = stringResource(R.string.book_metadata_add_tag))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                if (pendingInput.isNotBlank()) onAddTag(pendingInput)
            }),
            shape = ExpressiveShapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                tags.forEach { tag ->
                    AperireFilterChip(
                        label = tag,
                        selected = true,
                        showSelectedCheck = false,
                        trailingIcon = {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        },
                        onClick = { onRemoveTag(tag) },
                    )
                }
            }
        }
        val availableSuggestions = remember(suggestedTags, tags, pendingInput) {
            val tagSet = tags.toSet()
            val needle = pendingInput.trim()
            suggestedTags
                .asSequence()
                .filter { it !in tagSet }
                .filter { needle.isEmpty() || it.contains(needle, ignoreCase = true) }
                .take(8)
                .toList()
        }
        if (availableSuggestions.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(availableSuggestions, key = { it }) { suggestion ->
                    AperireSuggestionChip(
                        label = suggestion,
                        leadingIcon = AperireIcons.Add,
                        onClick = { onAddTag(suggestion) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FilteredSuggestionRow(
    query: String,
    candidates: List<String>,
    onPick: (String) -> Unit,
) {
    val trimmed = query.trim()
    val filtered = remember(trimmed, candidates) {
        if (candidates.isEmpty()) {
            emptyList()
        } else {
            candidates
                .asSequence()
                .filter { !it.equals(trimmed, ignoreCase = true) }
                .filter { trimmed.isEmpty() || it.contains(trimmed, ignoreCase = true) }
                .take(6)
                .toList()
        }
    }
    if (filtered.isEmpty()) return
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(filtered, key = { it }) { item ->
            AperireSuggestionChip(
                label = item,
                onClick = { onPick(item) },
            )
        }
    }
}

@Composable
private fun EditorSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun ExpandableSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ExpressiveShapes.small)
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SegmentedExpandChevron(
            expanded = expanded,
            tint = MaterialTheme.colorScheme.primary,
            size = 20.dp,
        )
    }
}
