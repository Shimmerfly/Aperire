@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.dollchestra.aperire.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireFab
import com.dollchestra.aperire.ui.designsystem.kit.AperireFabDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedShape
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneSegmentShape
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch

private val SECTION_SPACING = 14.dp
private val FIELD_HORIZONTAL_PADDING = 16.dp
private val FIELD_VERTICAL_PADDING = 12.dp
private val FOCUSED_BORDER_WIDTH = 1.5.dp
private val SERIES_POSITION_WIDTH = 92.dp
private val CLEAR_ICON_BUTTON_SIZE = 24.dp
private val CLEAR_ICON_SIZE = 16.dp
private val TOP_ACTION_BUTTON_HEIGHT = 36.dp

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
}

@Composable
fun BookMetadataEditorScreen(
    viewModel: BookMetadataEditorViewModel,
    onBack: () -> Unit,
) {
    val book by viewModel.book.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    val activeBook = book
    if (activeBook == null) {
        BookMetadataEditorLoadingScaffold(onBack = onBack)
        return
    }
    BookMetadataEditorContent(
        book = activeBook,
        suggestions = suggestions,
        onSave = viewModel::saveMetadata,
        onRestoreOriginal = if (activeBook.hasLocalSource) viewModel::restoreOriginalMetadata else null,
        onSearchRemoteMetadata = if (viewModel.canSearchRemoteMetadata) viewModel::searchRemoteMetadata else null,
        onEnrichRemoteCandidate = if (viewModel.canSearchRemoteMetadata) viewModel::enrichRemoteMetadataCandidate else null,
        onLoadRemotePreviewBytes = viewModel::fetchRemotePreviewBytes,
        onApplyRemoteCoverUrl = viewModel::applyCoverFromRemoteUrl,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookMetadataEditorLoadingScaffold(onBack: () -> Unit) {
    AperireScaffold(
        title = stringResource(R.string.book_metadata_editor_title),
        onBack = onBack,
    ) { contentPadding ->
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            ContainedLoadingIndicator()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookMetadataEditorContent(
    book: Book,
    suggestions: MetadataLibrarySuggestions,
    onSave: suspend (BookMetadataDraft) -> Result<Book>,
    onRestoreOriginal: (suspend () -> Result<Book>)?,
    onSearchRemoteMetadata: (suspend (query: String, source: MetadataSearchSource) -> Result<List<RemoteMetadataCandidate>>)?,
    onEnrichRemoteCandidate: (suspend (RemoteMetadataCandidate) -> RemoteMetadataCandidate)?,
    onLoadRemotePreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
    onApplyRemoteCoverUrl: (suspend (url: String, referer: String?) -> Result<Book>)?,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val form = remember(book.id, book.metadataUpdatedAt) {
        MetadataEditorFormState(BookMetadataDraft.fromBook(book))
    }

    var isSaving by remember { mutableStateOf(false) }
    var showLookupSheet by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    val canLookup = onSearchRemoteMetadata != null && onEnrichRemoteCandidate != null
    val hasUnsavedChanges = form.hasUnsavedChanges()
    val canSave = form.isTitleValid && !isSaving && hasUnsavedChanges
    val saveFailedMsg = stringResource(R.string.book_metadata_save_failed)
    val restoreFailedMsg = stringResource(R.string.book_metadata_restore_failed)

    fun requestBack() {
        if (isSaving) return
        keyboardController?.hide()
        if (form.hasUnsavedChanges()) {
            showDiscardConfirm = true
        } else {
            onBack()
        }
    }

    fun handleSave() {
        if (!form.isTitleValid || isSaving) return
        keyboardController?.hide()
        isSaving = true
        scope.launch {
            val saved = performMetadataSave(form.buildDraft(), form.pendingRemoteCover, onSave, onApplyRemoteCoverUrl)
            isSaving = false
            if (saved) {
                onBack()
            } else {
                snackbarHostState.showSnackbar(
                    message = saveFailedMsg,
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    fun handleRestore() {
        val restoreAction = onRestoreOriginal ?: return
        showRestoreConfirm = false
        keyboardController?.hide()
        isSaving = true
        scope.launch {
            val result = restoreAction()
            isSaving = false
            result.onSuccess { restored ->
                form.applyDraft(BookMetadataDraft.fromBook(restored))
                form.pendingRemoteCover = null
                onBack()
            }.onFailure {
                snackbarHostState.showSnackbar(
                    message = restoreFailedMsg,
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }

    val backState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = backState,
        isBackEnabled = hasUnsavedChanges || isSaving,
        onBackComplete = ::requestBack,
    )

    MetadataEditorOverlays(
        book = book,
        form = form,
        showDiscardConfirm = showDiscardConfirm,
        showRestoreConfirm = showRestoreConfirm && onRestoreOriginal != null,
        showLookupSheet = showLookupSheet,
        onDismissDiscard = { showDiscardConfirm = false },
        onConfirmDiscard = {
            showDiscardConfirm = false
            onBack()
        },
        onDismissRestore = { showRestoreConfirm = false },
        onConfirmRestore = ::handleRestore,
        onSearchRemoteMetadata = onSearchRemoteMetadata,
        onEnrichRemoteCandidate = onEnrichRemoteCandidate,
        onLoadRemotePreviewBytes = onLoadRemotePreviewBytes,
        onDismissLookup = { showLookupSheet = false },
    )

    AperireScaffold(
        title = stringResource(R.string.book_metadata_editor_title),
        onBack = ::requestBack,
        contentBottomSpacing = AperireFabDefaults.BottomClearance,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            MetadataEditorTopBarActions(
                canLookup = canLookup,
                canRestore = onRestoreOriginal != null,
                isSaving = isSaving,
                onOpenLookup = {
                    keyboardController?.hide()
                    showLookupSheet = true
                },
                onRequestRestore = {
                    keyboardController?.hide()
                    showRestoreConfirm = true
                },
            )
        },
        floatingActionButton = {
            AperireFab(
                icon = AperireIcons.Check,
                text = stringResource(R.string.book_metadata_save),
                enabled = canSave,
                onClick = ::handleSave,
                modifier = Modifier.imePadding(),
            )
        },
    ) { contentPadding ->
        MetadataEditorFlatForm(
            form = form,
            suggestions = suggestions,
            contentPadding = contentPadding,
        )
    }
}

@Composable
private fun RowScope.MetadataEditorTopBarActions(
    canLookup: Boolean,
    canRestore: Boolean,
    isSaving: Boolean,
    onOpenLookup: () -> Unit,
    onRequestRestore: () -> Unit,
) {
    if (canLookup) {
        FilledTonalButton(
            onClick = onOpenLookup,
            enabled = !isSaving,
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier
                .height(TOP_ACTION_BUTTON_HEIGHT)
                .padding(end = if (canRestore) 4.dp else 8.dp),
        ) {
            Icon(
                imageVector = AperireIcons.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.book_metadata_lookup_action),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
    if (canRestore) {
        IconButton(
            onClick = onRequestRestore,
            enabled = !isSaving,
        ) {
            Icon(
                imageVector = AperireIcons.Restore,
                contentDescription = stringResource(R.string.book_metadata_restore_original),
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

// region 2. 全小节平铺表单区块

@Composable
private fun MetadataEditorFlatForm(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
    contentPadding: PaddingValues,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SECTION_SPACING),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(contentPadding),
    ) {
        if (form.pendingRemoteCover != null) {
            PendingRemoteCoverBanner(onUndo = { form.pendingRemoteCover = null })
        }

        if (form.hasStaleSortKeys) {
            MetadataStaleSortBanner(onClearSortKeys = form::clearStaleSortKeys)
        }

        MetadataCoreSection(form = form, suggestions = suggestions)
        MetadataCreditsSection(form = form)
        MetadataReleaseSection(form = form, suggestions = suggestions)
        MetadataProvenanceSection(form = form)
        MetadataSortingSection(form = form)
        MetadataPhysicalSection(form = form)
    }
}

@Composable
private fun MetadataCoreSection(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = stringResource(R.string.book_metadata_section_core))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "title") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_title),
                    value = form.title,
                    onValueChange = { form.title = it },
                    isError = !form.isTitleValid,
                    supportingText = if (!form.isTitleValid) {
                        stringResource(R.string.book_metadata_field_title_required)
                    } else {
                        null
                    },
                )
            }
            item(key = "author") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_author),
                    value = form.author,
                    onValueChange = { form.author = it },
                    placeholder = stringResource(R.string.book_metadata_creators_hint),
                    suggestions = suggestions.authors,
                )
            }
            item(key = "series_pair") {
                SegmentedSeriesPairRow(
                    series = form.series,
                    onSeriesChange = {
                        form.series = it
                        if (it.isBlank()) form.seriesPositionText = ""
                    },
                    positionText = form.seriesPositionText,
                    onPositionChange = { raw ->
                        if (raw.isEmpty() || raw.matches(SERIES_POS_INPUT_REGEX)) {
                            form.seriesPositionText = raw
                        }
                    },
                    seriesSuggestions = suggestions.series,
                )
            }
            item(key = "description") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_description),
                    value = form.description,
                    onValueChange = { form.description = it },
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                )
            }
            item(key = "subjects") {
                SegmentedTagFieldRow(
                    tags = form.subjectTags,
                    pendingInput = form.pendingTagInput,
                    suggestedTags = suggestions.subjects,
                    onPendingInputChange = { form.pendingTagInput = it },
                    onAddTag = form::addTags,
                    onRemoveTag = { tag -> form.subjectTags = form.subjectTags - tag },
                )
            }
        }
    }
}

@Composable
private fun MetadataCreditsSection(form: MetadataEditorFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = stringResource(R.string.book_metadata_subsection_credits))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "subtitle") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_subtitle),
                    value = form.subtitle,
                    onValueChange = { form.subtitle = it },
                )
            }
            item(key = "original_title") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_original_title),
                    value = form.originalTitle,
                    onValueChange = { form.originalTitle = it },
                )
            }
            item(key = "illustrator") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_illustrator),
                    value = form.illustrator,
                    onValueChange = { form.illustrator = it },
                    placeholder = stringResource(R.string.book_metadata_creators_hint),
                )
            }
            item(key = "translator") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_translator),
                    value = form.translator,
                    onValueChange = { form.translator = it },
                    placeholder = stringResource(R.string.book_metadata_creators_hint),
                )
            }
        }
    }
}

@Composable
private fun MetadataReleaseSection(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = stringResource(R.string.book_metadata_subsection_release))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "publisher") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_publisher),
                    value = form.publisher,
                    onValueChange = { form.publisher = it },
                    suggestions = suggestions.publishers,
                )
            }
            item(key = "publish_date") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_publish_date),
                    value = form.publishDate,
                    onValueChange = { form.publishDate = it },
                    placeholder = "YYYY-MM-DD",
                )
            }
            item(key = "language") {
                SegmentedLanguageFieldRow(
                    value = form.language,
                    onValueChange = { form.language = it },
                )
            }
            item(key = "isbn") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_isbn),
                    value = form.isbn,
                    onValueChange = { form.isbn = it },
                    supportingText = if (form.showIsbnWarning) {
                        stringResource(R.string.book_metadata_field_isbn_invalid)
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun MetadataProvenanceSection(form: MetadataEditorFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = stringResource(R.string.book_metadata_subsection_provenance))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "source_url") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_source_url),
                    value = form.sourceUrl,
                    onValueChange = { form.sourceUrl = it },
                )
            }
            item(key = "rights") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_rights),
                    value = form.rights,
                    onValueChange = { form.rights = it },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                )
            }
        }
    }
}

@Composable
private fun MetadataSortingSection(form: MetadataEditorFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = stringResource(R.string.book_metadata_subsection_sorting))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "title_sort") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_title_sort),
                    value = form.titleSort,
                    onValueChange = { form.titleSort = it },
                )
            }
            item(key = "author_sort") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_metadata_field_author_sort),
                    value = form.authorSort,
                    onValueChange = { form.authorSort = it },
                )
            }
        }
    }
}

@Composable
private fun MetadataPhysicalSection(form: MetadataEditorFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(title = stringResource(R.string.book_metadata_subsection_physical))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "publication_type") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_publication_type),
                    value = form.publicationType,
                    onValueChange = { form.publicationType = it },
                )
            }
            item(key = "extent") {
                SegmentedFieldRow(
                    label = stringResource(R.string.book_detail_extent),
                    value = form.extent,
                    onValueChange = { form.extent = it },
                )
            }
        }
    }
}

// endregion

// region 3. 横幅、弹窗与保存执行

@Composable
private fun PendingRemoteCoverBanner(onUndo: () -> Unit) {
    Surface(
        shape = ExpressiveShapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.book_metadata_pending_cover_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onUndo) {
                Text(text = stringResource(R.string.book_metadata_pending_cover_cancel))
            }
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
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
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

// endregion

// region 4. 分段内联表单控件

@Composable
private fun SegmentedFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    suggestions: List<String> = emptyList(),
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val focusRequester = remember { FocusRequester() }
    val clickInteraction = remember { MutableInteractionSource() }
    var isFocused by remember { mutableStateOf(false) }

    val labelColor by animateColorAsState(
        targetValue = when {
            isError -> MaterialTheme.colorScheme.error
            isFocused -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "segmented_field_label_color",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> MaterialTheme.colorScheme.error
            isFocused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
            else -> Color.Transparent
        },
        label = "segmented_field_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = clickInteraction,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FIELD_HORIZONTAL_PADDING, vertical = FIELD_VERTICAL_PADDING),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = labelColor,
                    modifier = Modifier.weight(1f),
                )
                if (isFocused && value.isNotEmpty() && singleLine) {
                    IconButton(
                        onClick = { onValueChange("") },
                        modifier = Modifier.size(CLEAR_ICON_BUTTON_SIZE),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.book_metadata_clear_field),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CLEAR_ICON_SIZE),
                        )
                    }
                }
            }

            InlineBorderlessInput(
                value = value,
                onValueChange = onValueChange,
                placeholder = placeholder,
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                keyboardOptions = keyboardOptions,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
            )

            if (!supportingText.isNullOrBlank()) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FocusFilteredSuggestionRow(
                visible = isFocused,
                query = value,
                candidates = suggestions,
                onPick = onValueChange,
            )
        }
    }
}

@Composable
private fun SegmentedSeriesPairRow(
    series: String,
    onSeriesChange: (String) -> Unit,
    positionText: String,
    onPositionChange: (String) -> Unit,
    seriesSuggestions: List<String>,
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val seriesFocusRequester = remember { FocusRequester() }
    val posFocusRequester = remember { FocusRequester() }
    val seriesInteraction = remember { MutableInteractionSource() }
    val posInteraction = remember { MutableInteractionSource() }
    var seriesFocused by remember { mutableStateOf(false) }
    var posFocused by remember { mutableStateOf(false) }
    val posEnabled = series.isNotBlank()

    val anyFocused = seriesFocused || posFocused
    val borderColor by animateColorAsState(
        targetValue = if (anyFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else Color.Transparent,
        label = "series_pair_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = seriesInteraction,
                            indication = null,
                            onClick = { seriesFocusRequester.requestFocus() },
                        )
                        .padding(
                            start = FIELD_HORIZONTAL_PADDING,
                            end = 12.dp,
                            top = FIELD_VERTICAL_PADDING,
                            bottom = FIELD_VERTICAL_PADDING,
                        ),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.book_metadata_field_series),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (seriesFocused) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (seriesFocused && series.isNotEmpty()) {
                            IconButton(
                                onClick = { onSeriesChange("") },
                                modifier = Modifier.size(CLEAR_ICON_BUTTON_SIZE),
                            ) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = stringResource(R.string.book_metadata_clear_field),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(CLEAR_ICON_SIZE),
                                )
                            }
                        }
                    }
                    InlineBorderlessInput(
                        value = series,
                        onValueChange = onSeriesChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(seriesFocusRequester)
                            .onFocusChanged { seriesFocused = it.isFocused },
                    )
                }

                Box(
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .width(SERIES_POSITION_WIDTH)
                        .clickable(
                            enabled = posEnabled,
                            interactionSource = posInteraction,
                            indication = null,
                            onClick = { posFocusRequester.requestFocus() },
                        )
                        .padding(
                            start = 12.dp,
                            end = FIELD_HORIZONTAL_PADDING,
                            top = FIELD_VERTICAL_PADDING,
                            bottom = FIELD_VERTICAL_PADDING,
                        ),
                ) {
                    Text(
                        text = stringResource(R.string.book_metadata_field_series_position),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            !posEnabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            posFocused -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    InlineBorderlessInput(
                        value = positionText,
                        onValueChange = onPositionChange,
                        enabled = posEnabled,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        inputTransformation = InputTransformation {
                            if (!asCharSequence().matches(SERIES_POS_INPUT_REGEX)) {
                                revertAllChanges()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(posFocusRequester)
                            .onFocusChanged { posFocused = it.isFocused },
                    )
                }
            }

            FocusFilteredSuggestionRow(
                visible = seriesFocused,
                query = series,
                candidates = seriesSuggestions,
                onPick = onSeriesChange,
                modifier = Modifier.padding(
                    start = FIELD_HORIZONTAL_PADDING,
                    end = FIELD_HORIZONTAL_PADDING,
                    bottom = FIELD_VERTICAL_PADDING,
                ),
            )
        }
    }
}

@Composable
private fun SegmentedTagFieldRow(
    tags: List<String>,
    pendingInput: String,
    suggestedTags: List<String>,
    onPendingInputChange: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val focusRequester = remember { FocusRequester() }
    val clickInteraction = remember { MutableInteractionSource() }
    var isFocused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else Color.Transparent,
        label = "tag_field_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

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

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = clickInteraction,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FIELD_HORIZONTAL_PADDING, vertical = FIELD_VERTICAL_PADDING),
        ) {
            Text(
                text = stringResource(R.string.book_detail_subjects),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                InlineBorderlessInput(
                    value = pendingInput,
                    onValueChange = onPendingInputChange,
                    placeholder = stringResource(R.string.book_metadata_subjects_hint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = {
                        if (pendingInput.isNotBlank()) onAddTag(pendingInput)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .onFocusChanged { isFocused = it.isFocused },
                )
                if (pendingInput.isNotBlank()) {
                    TextButton(
                        onClick = { onAddTag(pendingInput) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.book_metadata_add_tag),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isFocused && availableSuggestions.isNotEmpty(),
                enter = MotionTokens.verticalExpandEnter(),
                exit = MotionTokens.verticalExpandExit(),
            ) {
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
}

@Composable
private fun SegmentedLanguageFieldRow(
    value: String,
    onValueChange: (String) -> Unit,
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val focusRequester = remember { FocusRequester() }
    val clickInteraction = remember { MutableInteractionSource() }
    var isFocused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else Color.Transparent,
        label = "language_field_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = clickInteraction,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FIELD_HORIZONTAL_PADDING, vertical = FIELD_VERTICAL_PADDING),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.book_detail_language),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
                if (isFocused && value.isNotEmpty()) {
                    IconButton(
                        onClick = { onValueChange("") },
                        modifier = Modifier.size(CLEAR_ICON_BUTTON_SIZE),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.book_metadata_clear_field),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(CLEAR_ICON_SIZE),
                        )
                    }
                }
            }

            InlineBorderlessInput(
                value = value,
                onValueChange = onValueChange,
                placeholder = "zh-CN / ja / en",
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(COMMON_LANGUAGE_PRESETS, key = { it.first }) { (code, presetLabel) ->
                    val selected = value.equals(code, ignoreCase = true)
                    AperireFilterChip(
                        label = presetLabel,
                        selected = selected,
                        onClick = { onValueChange(if (selected) "" else code) },
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineBorderlessInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    inputTransformation: InputTransformation? = null,
) {
    val textFieldState = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(value) {
        if (textFieldState.text.toString() != value) {
            textFieldState.setTextAndPlaceCursorAtEnd(value)
        }
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { current ->
            if (current != latestValue) {
                latestOnValueChange(current)
            }
        }
    }

    val textColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor)
    val lineLimits = if (singleLine) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(
            minHeightInLines = minLines,
            maxHeightInLines = maxLines,
        )
    }

    BasicTextField(
        state = textFieldState,
        enabled = enabled,
        lineLimits = lineLimits,
        textStyle = textStyle,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        inputTransformation = inputTransformation,
        decorator = { innerTextField ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 24.dp),
            ) {
                if (textFieldState.text.isEmpty() && !placeholder.isNullOrEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f),
                        maxLines = if (singleLine) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun FocusFilteredSuggestionRow(
    visible: Boolean,
    query: String,
    candidates: List<String>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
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

    AnimatedVisibility(
        visible = visible && filtered.isNotEmpty(),
        enter = MotionTokens.verticalExpandEnter(),
        exit = MotionTokens.verticalExpandExit(),
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        ) {
            items(filtered, key = { it }) { item ->
                AperireSuggestionChip(
                    label = item,
                    onClick = { onPick(item) },
                )
            }
        }
    }
}

// endregion
