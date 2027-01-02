@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.readTextFromClipboard
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookCreator
import com.dollchestra.aperire.domain.book.BookCreatorRole
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AnimatedAperireFab
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireFabDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireSingleChoiceMenuGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireTextFieldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.aperireMenuToggleAnchor
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireMenuToggleGuard
import com.dollchestra.aperire.ui.designsystem.kit.rememberSyncedTextFieldState
import com.dollchestra.aperire.ui.designsystem.kit.LocalListItemShape
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.AperireExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneListShape
import com.dollchestra.aperire.ui.designsystem.kit.defaultListContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.HoverStateLayerShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.launch
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi


// region 1. 入口、契约与表单状态

private val SECTION_SPACING = AperireListSpacing.SettingsGroupGap
private val FIELD_HORIZONTAL_PADDING = 16.dp
private val FIELD_VERTICAL_PADDING = 12.dp
private val FOCUSED_BORDER_WIDTH = 1.5.dp
private val SERIES_POSITION_WIDTH = 92.dp
private val SERIES_DIVIDER_END_PADDING = 12.dp
private val CLEAR_ICON_BUTTON_SIZE = 24.dp
private val CLEAR_ICON_SIZE = 16.dp
private val CLEAR_LABEL_END_RESERVE = 28.dp
private val ROW_ACTION_BUTTON_SIZE = 28.dp
private val ROW_ACTION_ICON_SIZE = 18.dp
private val INPUT_MIN_HEIGHT = 24.dp
private val TAG_INPUT_ROW_MIN_HEIGHT = 32.dp
private val LIST_ENTRY_MIN_HEIGHT = 52.dp
private val ROLE_POPOVER_WIDTH = 176.dp
private val SUGGESTION_POPOVER_WIDTH = 220.dp
private const val SUGGESTION_MENU_MAX_ITEMS = 12
private val COMMON_LANGUAGE_PRESETS = listOf(
    "zh-CN" to "中文(简)",
    "zh-TW" to "中文(繁)",
    "ja" to "日本語",
    "en" to "English",
    "ko" to "한국어",
)

private val SERIES_POS_INPUT_REGEX = Regex("""^\d*(?:\.\d*)?$""")
private val CREATOR_PASTE_SPLIT_REGEX = Regex("""[/／;；\r\n]""")
private val TAG_INSTANT_COMMIT_REGEX = Regex("""[,，、;；|｜\r\n]""")

private data class EditableCreatorEntry(
    val id: Long,
    val role: BookCreatorRole,
    val name: String,
)

private data class EditableUrlEntry(
    val id: Long,
    val url: String,
)

@Stable
private class MetadataEditorFormState(val initialDraft: BookMetadataDraft) {
    private var nextEntryId = 1L

    var title by mutableStateOf(initialDraft.title)
    var series by mutableStateOf(initialDraft.series.orEmpty())
    var seriesPositionText by mutableStateOf(
        initialDraft.seriesPosition?.let(BookMetadataDraft::formatSeriesPosition).orEmpty()
    )
    var description by mutableStateOf(initialDraft.description.orEmpty())

    var creatorEntries by mutableStateOf(buildInitialCreatorEntries(initialDraft))
    var pendingFocusCreatorId by mutableStateOf<Long?>(null)

    var subjectTags by mutableStateOf(BookMetadataSanitizer.normalizeNameList(initialDraft.subjectList))
    var pendingTagInput by mutableStateOf("")

    var sourceUrlEntries by mutableStateOf(buildInitialUrlEntries(initialDraft.sourceUrl))
    var pendingFocusUrlId by mutableStateOf<Long?>(null)

    var publisher by mutableStateOf(initialDraft.publisher.orEmpty())
    var publishDate by mutableStateOf(initialDraft.publishDate.orEmpty())
    var isbn by mutableStateOf(initialDraft.isbn.orEmpty())
    var language by mutableStateOf(initialDraft.language.orEmpty())

    var subtitle by mutableStateOf(initialDraft.subtitle.orEmpty())
    var originalTitle by mutableStateOf(initialDraft.originalTitle.orEmpty())
    var rights by mutableStateOf(initialDraft.rights.orEmpty())
    var titleSort by mutableStateOf(initialDraft.titleSort.orEmpty())
    var authorSort by mutableStateOf(initialDraft.authorSort.orEmpty())
    var publicationType by mutableStateOf(initialDraft.publicationType.orEmpty())
    var extent by mutableStateOf(initialDraft.extent.orEmpty())

    var pendingRemoteCover by mutableStateOf<Pair<String, String?>?>(null)

    private val baselineDraft: BookMetadataDraft = canonicalizeForCompare(initialDraft)

    val isTitleValid: Boolean
        get() = title.isNotBlank()

    val showIsbnWarning: Boolean
        get() = isbn.isNotBlank() && !BookMetadataSanitizer.isValidIsbn(isbn)

    val filledMoreFieldsCount: Int
        get() = listOf(
            subtitle,
            originalTitle,
            rights,
            titleSort,
            authorSort,
            publicationType,
            extent,
        ).count { it.isNotBlank() }

    val hasStaleSortKeys: Boolean
        get() {
            val currentAuthors = BookMetadataSanitizer.partitionCreators(
                creatorEntries.map { BookCreator(it.name, it.role) }
            ).authors
            val titleChanged = title.trim() != initialDraft.title.trim()
            val titleSortLegacy = titleSort.isNotBlank() && titleSort == initialDraft.titleSort.orEmpty()
            val authorChanged = currentAuthors != baselineDraft.authors
            val authorSortLegacy = authorSort.isNotBlank() && authorSort == initialDraft.authorSort.orEmpty()
            return (titleChanged && titleSortLegacy) || (authorChanged && authorSortLegacy)
        }

    fun buildDraft(): BookMetadataDraft {
        val partitioned = BookMetadataSanitizer.partitionCreators(
            creatorEntries.map { BookCreator(name = it.name, role = it.role) }
        )
        val mergedTags = BookMetadataSanitizer.normalizeNameList(
            subjectTags + BookMetadataSanitizer.splitSubjects(pendingTagInput)
        )
        return BookMetadataDraft(
            title = title,
            author = partitioned.author,
            authors = partitioned.authors,
            description = description.ifBlank { null },
            series = series.ifBlank { null },
            seriesPosition = seriesPositionText.trim().toFloatOrNull()?.takeIf { it >= 0f },
            subtitle = subtitle.ifBlank { null },
            originalTitle = originalTitle.ifBlank { null },
            illustrator = partitioned.illustrator,
            illustrators = partitioned.illustrators,
            translator = partitioned.translator,
            translators = partitioned.translators,
            extraCreators = partitioned.extraCreators,
            publisher = publisher.ifBlank { null },
            publishDate = publishDate.ifBlank { null },
            isbn = isbn.ifBlank { null },
            language = language.ifBlank { null },
            subjects = BookMetadataSanitizer.joinSubjects(mergedTags),
            subjectList = mergedTags,
            sourceUrl = BookMetadataSanitizer.joinSourceUrls(sourceUrlEntries.map { it.url }),
            rights = rights.ifBlank { null },
            titleSort = titleSort.ifBlank { null },
            authorSort = authorSort.ifBlank { null },
            publicationType = publicationType.ifBlank { null },
            extent = extent.ifBlank { null },
        )
    }

    fun hasUnsavedChanges(): Boolean = canonicalizeForCompare(buildDraft()) != baselineDraft || pendingRemoteCover != null

    fun applyDraft(draft: BookMetadataDraft): Boolean {
        val hadMoreChanged = subtitle != draft.subtitle.orEmpty() ||
            originalTitle != draft.originalTitle.orEmpty() ||
            rights != draft.rights.orEmpty() ||
            titleSort != draft.titleSort.orEmpty() ||
            authorSort != draft.authorSort.orEmpty() ||
            publicationType != draft.publicationType.orEmpty() ||
            extent != draft.extent.orEmpty()

        title = draft.title
        series = draft.series.orEmpty()
        seriesPositionText = draft.seriesPosition?.let(BookMetadataDraft::formatSeriesPosition).orEmpty()
        description = draft.description.orEmpty()
        creatorEntries = buildInitialCreatorEntries(draft)
        pendingFocusCreatorId = null
        subjectTags = BookMetadataSanitizer.normalizeNameList(draft.subjectList)
        pendingTagInput = ""
        sourceUrlEntries = buildInitialUrlEntries(draft.sourceUrl)
        pendingFocusUrlId = null
        subtitle = draft.subtitle.orEmpty()
        originalTitle = draft.originalTitle.orEmpty()
        publisher = draft.publisher.orEmpty()
        publishDate = draft.publishDate.orEmpty()
        isbn = draft.isbn.orEmpty()
        language = draft.language.orEmpty()
        rights = draft.rights.orEmpty()
        titleSort = draft.titleSort.orEmpty()
        authorSort = draft.authorSort.orEmpty()
        publicationType = draft.publicationType.orEmpty()
        extent = draft.extent.orEmpty()
        return hadMoreChanged
    }

    fun addCreator(role: BookCreatorRole) {
        val newEntry = EditableCreatorEntry(id = allocateEntryId(), role = role, name = "")
        creatorEntries = creatorEntries + newEntry
        pendingFocusCreatorId = newEntry.id
    }

    fun updateCreatorRole(id: Long, role: BookCreatorRole) {
        creatorEntries = creatorEntries.map { entry ->
            if (entry.id == id) entry.copy(role = role) else entry
        }
    }

    fun updateCreatorName(id: Long, rawName: String) {
        val previousLen = creatorEntries.firstOrNull { it.id == id }?.name?.length ?: 0
        // 仅在多字符粘贴时按分隔符拆行；手动单字输入允许在创作者名中保留 `/`（如 `Type/Moon`）
        val isMultiCharPaste = rawName.length - previousLen > 1
        if (isMultiCharPaste && CREATOR_PASTE_SPLIT_REGEX.containsMatchIn(rawName)) {
            val parts = BookMetadataSanitizer.splitCreators(rawName)
            if (parts.size > 1) {
                creatorEntries = buildList(creatorEntries.size + parts.size - 1) {
                    for (entry in creatorEntries) {
                        if (entry.id == id) {
                            add(entry.copy(name = parts.first()))
                            for (extra in parts.drop(1)) {
                                add(EditableCreatorEntry(id = allocateEntryId(), role = entry.role, name = extra))
                            }
                        } else {
                            add(entry)
                        }
                    }
                }
                return
            }
        }
        creatorEntries = creatorEntries.map { entry ->
            if (entry.id == id) entry.copy(name = rawName) else entry
        }
    }

    fun removeCreator(id: Long) {
        creatorEntries = creatorEntries.filterNot { it.id == id }
    }

    fun addSourceUrl(initialUrl: String = "") {
        val urls = BookMetadataSanitizer.splitSourceUrls(initialUrl)
        if (urls.size > 1) {
            sourceUrlEntries = sourceUrlEntries + urls.map { EditableUrlEntry(id = allocateEntryId(), url = it) }
            return
        }
        val newEntry = EditableUrlEntry(id = allocateEntryId(), url = urls.firstOrNull().orEmpty())
        sourceUrlEntries = sourceUrlEntries + newEntry
        if (newEntry.url.isEmpty()) {
            pendingFocusUrlId = newEntry.id
        }
    }

    fun updateSourceUrl(id: Long, rawUrl: String) {
        if (rawUrl.contains('\n') || rawUrl.contains('\r')) {
            val urls = BookMetadataSanitizer.splitSourceUrls(rawUrl)
            if (urls.size > 1) {
                sourceUrlEntries = buildList(sourceUrlEntries.size + urls.size - 1) {
                    for (entry in sourceUrlEntries) {
                        if (entry.id == id) {
                            add(entry.copy(url = urls.first()))
                            for (extra in urls.drop(1)) {
                                add(EditableUrlEntry(id = allocateEntryId(), url = extra))
                            }
                        } else {
                            add(entry)
                        }
                    }
                }
                return
            }
        }
        sourceUrlEntries = sourceUrlEntries.map { entry ->
            if (entry.id == id) entry.copy(url = rawUrl) else entry
        }
    }

    fun removeSourceUrl(id: Long) {
        sourceUrlEntries = sourceUrlEntries.filterNot { it.id == id }
    }

    fun clearStaleSortKeys() {
        val currentAuthors = BookMetadataSanitizer.partitionCreators(
            creatorEntries.map { BookCreator(it.name, it.role) }
        ).authors
        if (title.trim() != initialDraft.title.trim()) titleSort = ""
        if (currentAuthors != baselineDraft.authors) authorSort = ""
    }

    fun onPendingTagInputChanged(raw: String) {
        if (TAG_INSTANT_COMMIT_REGEX.containsMatchIn(raw)) {
            addTags(raw)
        } else {
            pendingTagInput = raw
        }
    }

    fun addTags(raw: String) {
        val additions = BookMetadataSanitizer.splitSubjects(raw)
        if (additions.isNotEmpty()) {
            subjectTags = (subjectTags + additions).distinct()
            pendingTagInput = ""
        }
    }

    private fun allocateEntryId(): Long = nextEntryId++

    private fun buildInitialCreatorEntries(draft: BookMetadataDraft): List<EditableCreatorEntry> {
        val collected = BookMetadataSanitizer.collectAllCreators(
            authors = draft.authors,
            illustrators = draft.illustrators,
            translators = draft.translators,
            extraCreators = draft.extraCreators,
        )
        return if (collected.isEmpty()) {
            listOf(EditableCreatorEntry(id = allocateEntryId(), role = BookCreatorRole.Author, name = ""))
        } else {
            collected.map { EditableCreatorEntry(id = allocateEntryId(), role = it.role, name = it.name) }
        }
    }

    private fun buildInitialUrlEntries(rawSourceUrl: String?): List<EditableUrlEntry> =
        BookMetadataSanitizer.splitSourceUrls(rawSourceUrl).map { url ->
            EditableUrlEntry(id = allocateEntryId(), url = url)
        }

    private fun canonicalizeForCompare(draft: BookMetadataDraft): BookMetadataDraft {
        val partitioned = BookMetadataSanitizer.partitionCreators(
            BookMetadataSanitizer.collectAllCreators(
                authors = draft.authors,
                illustrators = draft.illustrators,
                translators = draft.translators,
                extraCreators = draft.extraCreators,
            )
        )
        val cleanSubjects = BookMetadataSanitizer.normalizeNameList(draft.subjectList)
        return draft.copy(
            title = draft.title.trim(),
            author = partitioned.author,
            authors = partitioned.authors,
            illustrator = partitioned.illustrator,
            illustrators = partitioned.illustrators,
            translator = partitioned.translator,
            translators = partitioned.translators,
            extraCreators = partitioned.extraCreators,
            subjects = BookMetadataSanitizer.joinSubjects(cleanSubjects),
            subjectList = cleanSubjects,
            sourceUrl = BookMetadataSanitizer.joinSourceUrls(BookMetadataSanitizer.splitSourceUrls(draft.sourceUrl)),
        )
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
    onApplyRemoteCoverUrl: (suspend (url: String, referer: String?) -> Result<Book>)?,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    var hasImeBeenVisible by remember { mutableStateOf(false) }
    LaunchedEffect(isImeVisible) {
        if (isImeVisible) {
            hasImeBeenVisible = true
        } else if (hasImeBeenVisible) {
            hasImeBeenVisible = false
            focusManager.clearFocus()
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val form = remember(book.id, book.metadataUpdatedAt) {
        MetadataEditorFormState(BookMetadataDraft.fromBook(book))
    }

    var isSaving by remember { mutableStateOf(false) }
    var showLookupSheet by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showMoreFields by remember(book.id, book.metadataUpdatedAt) { mutableStateOf(false) }

    val canLookup = onSearchRemoteMetadata != null && onEnrichRemoteCandidate != null
    val hasUnsavedChanges = form.hasUnsavedChanges()
    val canSave = form.isTitleValid && !isSaving && hasUnsavedChanges
    val saveFailedMsg = stringResource(R.string.book_metadata_save_failed)
    val restoreFailedMsg = stringResource(R.string.book_metadata_restore_failed)

    fun requestBack() {
        if (isSaving) return
        focusManager.clearFocus()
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
        onAppliedLookupWithMoreFields = { showMoreFields = true },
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
            AnimatedAperireFab(
                visible = canSave,
                icon = AperireIcons.Check,
                text = stringResource(R.string.book_metadata_save),
                onClick = ::handleSave,
                modifier = Modifier.imePadding(),
            )
        },
    ) { contentPadding ->
        MetadataEditorFormBody(
            form = form,
            suggestions = suggestions,
            showMoreFields = showMoreFields,
            onToggleMoreFields = { showMoreFields = !showMoreFields },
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
        IconButton(
            onClick = onOpenLookup,
            enabled = !isSaving,
        ) {
            Icon(
                imageVector = AperireIcons.AutoAwesome,
                contentDescription = stringResource(R.string.book_metadata_lookup_action),
            )
        }
    }
    if (canRestore) {
        IconButton(
            onClick = onRequestRestore,
            enabled = !isSaving,
        ) {
            Icon(
                imageVector = AperireIcons.Refresh,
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
    onAppliedLookupWithMoreFields: () -> Unit,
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
            onApplyResult = { applied ->
                val moreFieldsUpdated = form.applyDraft(applied.updatedDraft)
                if (moreFieldsUpdated) {
                    onAppliedLookupWithMoreFields()
                }
                if (!applied.selectedCoverUrl.isNullOrBlank()) {
                    form.pendingRemoteCover = applied.selectedCoverUrl to applied.selectedCoverReferer
                }
                onDismissLookup()
            },
            onDismiss = onDismissLookup,
        )
    }
}

// endregion

// region 2. 分层表单区块

@Composable
private fun MetadataEditorFormBody(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
    showMoreFields: Boolean,
    onToggleMoreFields: () -> Unit,
    contentPadding: PaddingValues,
) {
    MaterialTheme(typography = remember { androidx.compose.material3.Typography() }) {
        Column(
            verticalArrangement = Arrangement.spacedBy(SECTION_SPACING),
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
        ) {
            if (form.pendingRemoteCover != null) {
                PendingRemoteCoverBanner(onUndo = { form.pendingRemoteCover = null })
            }

            if (form.hasStaleSortKeys) {
                MetadataStaleSortBanner(onClearSortKeys = form::clearStaleSortKeys)
            }

            MetadataCoreSection(form = form, suggestions = suggestions)
            MetadataCreatorsSection(form = form, creatorSuggestions = suggestions.authors)
            MetadataTagsSection(form = form, suggestedTags = suggestions.subjects)
            MetadataSourceUrlsSection(form = form)
            MetadataReleaseSection(form = form, suggestions = suggestions)
            MetadataMoreSection(
                form = form,
                expanded = showMoreFields,
                onToggle = onToggleMoreFields,
            )
        }
    }
}

@Composable
private fun MetadataCoreSection(
    form: MetadataEditorFormState,
    suggestions: MetadataLibrarySuggestions,
) {
    Column {
        AperireSectionHeader(title = stringResource(R.string.book_metadata_section_core))
        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "title") {
                SegmentedFieldRow(
                    labelRes = R.string.book_metadata_field_title,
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
                    labelRes = R.string.book_metadata_field_description,
                    value = form.description,
                    onValueChange = { form.description = it },
                    singleLine = false,
                    minLines = 3,
                    maxLines = 6,
                )
            }
        }
    }
}

@Composable
private fun MetadataCreatorsSection(
    form: MetadataEditorFormState,
    creatorSuggestions: List<String>,
) {
    Column {
        AperireSectionHeader(title = stringResource(R.string.book_metadata_section_creators))
        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
            form.creatorEntries.forEach { entry ->
                item(key = "creator_${entry.id}") {
                    SegmentedCreatorRow(
                        entry = entry,
                        suggestions = creatorSuggestions,
                        shouldAutoFocus = form.pendingFocusCreatorId == entry.id,
                        onConsumeAutoFocus = {
                            if (form.pendingFocusCreatorId == entry.id) {
                                form.pendingFocusCreatorId = null
                            }
                        },
                        onRoleChange = { role -> form.updateCreatorRole(entry.id, role) },
                        onNameChange = { name -> form.updateCreatorName(entry.id, name) },
                        onRemove = { form.removeCreator(entry.id) },
                    )
                }
            }
            item(key = "creator_add_bar") {
                SegmentedActionAddRow(
                    label = stringResource(R.string.book_metadata_creator_add),
                    onAdd = { form.addCreator(BookCreatorRole.Author) },
                )
            }
        }
    }
}

@Composable
private fun MetadataTagsSection(
    form: MetadataEditorFormState,
    suggestedTags: List<String>,
) {
    Column {
        AperireSectionHeader(title = stringResource(R.string.book_detail_subjects))
        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "subjects") {
                SegmentedTagFieldRow(
                    tags = form.subjectTags,
                    pendingInput = form.pendingTagInput,
                    suggestedTags = suggestedTags,
                    onPendingInputChange = form::onPendingTagInputChanged,
                    onAddTag = form::addTags,
                    onRemoveTag = { tag -> form.subjectTags = form.subjectTags - tag },
                )
            }
        }
    }
}

@Composable
private fun MetadataSourceUrlsSection(form: MetadataEditorFormState) {
    Column {
        AperireSectionHeader(title = stringResource(R.string.book_detail_source_url))
        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
            form.sourceUrlEntries.forEach { entry ->
                item(key = "source_url_${entry.id}") {
                    SegmentedSourceUrlRow(
                        entry = entry,
                        shouldAutoFocus = form.pendingFocusUrlId == entry.id,
                        onConsumeAutoFocus = {
                            if (form.pendingFocusUrlId == entry.id) {
                                form.pendingFocusUrlId = null
                            }
                        },
                        onUrlChange = { url -> form.updateSourceUrl(entry.id, url) },
                        onRemove = { form.removeSourceUrl(entry.id) },
                    )
                }
            }
            item(key = "source_url_add") {
                SegmentedActionAddRow(
                    label = stringResource(R.string.book_metadata_source_url_add),
                    onAdd = { form.addSourceUrl() },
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
    Column {
        AperireSectionHeader(title = stringResource(R.string.book_metadata_subsection_release))
        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
            item(key = "publisher") {
                SegmentedFieldRow(
                    labelRes = R.string.book_detail_publisher,
                    value = form.publisher,
                    onValueChange = { form.publisher = it },
                    suggestions = suggestions.publishers,
                )
            }
            item(key = "publish_date") {
                SegmentedFieldRow(
                    labelRes = R.string.book_detail_publish_date,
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
                    labelRes = R.string.book_detail_isbn,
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
private fun MetadataMoreSection(
    form: MetadataEditorFormState,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val filledCount = form.filledMoreFieldsCount
    val summaryText = if (filledCount > 0) {
        pluralStringResource(R.plurals.book_metadata_more_filled_count, filledCount, filledCount)
    } else {
        stringResource(R.string.book_metadata_more_empty_hint)
    }

    AperireListGroup(modifier = Modifier.fillMaxWidth()) {
        item(key = "more_toggle") {
            AperireListItem(
                onClick = onToggle,
                leadingContent = { Icon(AperireIcons.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                content = {
                    Text(
                        text = stringResource(R.string.book_metadata_section_more),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                supportingContent = {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (filledCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingContent = {
                    AperireExpandChevron(expanded = expanded)
                },
            )
        }
        conditionalItems(visible = expanded) {
            item(key = "subtitle") {
                SegmentedFieldRow(
                    labelRes = R.string.book_metadata_field_subtitle,
                    value = form.subtitle,
                    onValueChange = { form.subtitle = it },
                )
            }
            item(key = "original_title") {
                SegmentedFieldRow(
                    labelRes = R.string.book_metadata_field_original_title,
                    value = form.originalTitle,
                    onValueChange = { form.originalTitle = it },
                )
            }
            item(key = "rights") {
                SegmentedFieldRow(
                    labelRes = R.string.book_detail_rights,
                    value = form.rights,
                    onValueChange = { form.rights = it },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                )
            }
            item(key = "title_sort") {
                SegmentedFieldRow(
                    labelRes = R.string.book_metadata_field_title_sort,
                    value = form.titleSort,
                    onValueChange = { form.titleSort = it },
                )
            }
            item(key = "author_sort") {
                SegmentedFieldRow(
                    labelRes = R.string.book_metadata_field_author_sort,
                    value = form.authorSort,
                    onValueChange = { form.authorSort = it },
                )
            }
            item(key = "publication_type") {
                SegmentedFieldRow(
                    labelRes = R.string.book_detail_publication_type,
                    value = form.publicationType,
                    onValueChange = { form.publicationType = it },
                )
            }
            item(key = "extent") {
                SegmentedFieldRow(
                    labelRes = R.string.book_detail_extent,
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
            icon = AperireIcons.Warning,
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
            icon = AperireIcons.Restore,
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

// region 4. 分段表单与列表条目控件

@Composable
private fun MetadataFieldContent(
    @androidx.annotation.StringRes labelRes: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = FIELD_HORIZONTAL_PADDING),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = metadataIcon(labelRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun SegmentedFieldRow(
    @androidx.annotation.StringRes labelRes: Int,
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
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    val labelColor by animateColorAsState(
        targetValue = when {
            isError -> MaterialTheme.colorScheme.error
            isFocused -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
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
                interactionSource = null,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        MetadataFieldContent(labelRes) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = FIELD_HORIZONTAL_PADDING, top = FIELD_VERTICAL_PADDING, bottom = FIELD_VERTICAL_PADDING),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (singleLine) CLEAR_LABEL_END_RESERVE else 0.dp),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        InlineBorderlessInput(
                            value = value,
                            onValueChange = onValueChange,
                            placeholder = placeholder,
                            singleLine = singleLine,
                            minLines = minLines,
                            maxLines = maxLines,
                            keyboardOptions = keyboardOptions,
                            modifier = Modifier.weight(1f),
                            inputModifier = Modifier
                                .focusRequester(focusRequester)
                                .onFocusChanged { isFocused = it.isFocused },
                        )
                        FieldSuggestionMenuButton(
                            query = value,
                            candidates = suggestions,
                            selectedValue = value,
                            onPick = onValueChange,
                        )
                    }

                    if (!supportingText.isNullOrBlank()) {
                        Text(
                            text = supportingText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                FieldClearOverlayButton(
                    visible = isFocused && value.isNotEmpty() && singleLine,
                    endContentPadding = FIELD_HORIZONTAL_PADDING,
                    onClick = { onValueChange("") },
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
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
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()
    val seriesFocusRequester = remember { FocusRequester() }
    val posFocusRequester = remember { FocusRequester() }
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
        MetadataFieldContent(R.string.book_metadata_field_series) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                onClick = { seriesFocusRequester.requestFocus() },
                            ),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    end = SERIES_DIVIDER_END_PADDING,
                                    top = FIELD_VERTICAL_PADDING,
                                    bottom = FIELD_VERTICAL_PADDING,
                                ),
                        ) {
                            Text(
                                text = stringResource(R.string.book_metadata_field_series),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (seriesFocused) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = CLEAR_LABEL_END_RESERVE),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                InlineBorderlessInput(
                                    value = series,
                                    onValueChange = onSeriesChange,
                                    modifier = Modifier.weight(1f),
                                    inputModifier = Modifier
                                        .focusRequester(seriesFocusRequester)
                                        .onFocusChanged { seriesFocused = it.isFocused },
                                )
                                FieldSuggestionMenuButton(
                                    query = series,
                                    candidates = seriesSuggestions,
                                    selectedValue = series,
                                    onPick = onSeriesChange,
                                )
                            }
                        }

                        FieldClearOverlayButton(
                            visible = seriesFocused && series.isNotEmpty(),
                            endContentPadding = SERIES_DIVIDER_END_PADDING,
                            onClick = { onSeriesChange("") },
                            modifier = Modifier.align(Alignment.TopEnd),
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
                                interactionSource = null,
                                indication = null,
                                onClick = { posFocusRequester.requestFocus() },
                            )
                            .padding(
                                start = SERIES_DIVIDER_END_PADDING,
                                end = FIELD_HORIZONTAL_PADDING,
                                top = FIELD_VERTICAL_PADDING,
                                bottom = FIELD_VERTICAL_PADDING,
                            ),
                    ) {
                        Text(
                            text = stringResource(R.string.book_metadata_field_series_position),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = when {
                                !posEnabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                posFocused -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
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
                            modifier = Modifier.fillMaxWidth(),
                            inputModifier = Modifier
                                .focusRequester(posFocusRequester)
                                .onFocusChanged { posFocused = it.isFocused },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedCreatorRow(
    entry: EditableCreatorEntry,
    suggestions: List<String>,
    shouldAutoFocus: Boolean,
    onConsumeAutoFocus: () -> Unit,
    onRoleChange: (BookCreatorRole) -> Unit,
    onNameChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()
    val focusRequester = remember { FocusRequester() }
    val latestOnConsumeAutoFocus by rememberUpdatedState(onConsumeAutoFocus)
    var isFocused by remember { mutableStateOf(false) }
    var roleMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(shouldAutoFocus) {
        if (shouldAutoFocus) {
            focusRequester.requestFocus()
            latestOnConsumeAutoFocus()
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else Color.Transparent,
        label = "creator_row_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        MetadataFieldContent(entry.role.labelRes()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 12.dp, top = FIELD_VERTICAL_PADDING, bottom = FIELD_VERTICAL_PADDING),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 32.dp),
                ) {
                    Box {
                        CreatorRoleTrigger(
                            role = entry.role,
                            expanded = roleMenuExpanded,
                            highlighted = isFocused || roleMenuExpanded,
                            onClick = { roleMenuExpanded = true },
                        )
                        AperirePopoverMenu(
                            expanded = roleMenuExpanded,
                            onDismissRequest = { roleMenuExpanded = false },
                            alignment = PopoverAlignment.Start,
                            width = ROLE_POPOVER_WIDTH,
                        ) {
                            AperireSingleChoiceMenuGroup(
                                options = BookCreatorRole.entries,
                                selectedOption = entry.role,
                                onSelect = onRoleChange,
                                labelProvider = { stringResource(it.labelRes()) },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    )

                    InlineBorderlessInput(
                        value = entry.name,
                        onValueChange = onNameChange,
                        placeholder = stringResource(R.string.book_metadata_creator_name_hint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f),
                        inputModifier = Modifier
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused },
                    )

                    FieldSuggestionMenuButton(
                        query = entry.name,
                        candidates = suggestions,
                        selectedValue = entry.name,
                        onPick = onNameChange,
                    )

                    CompactRowIconAction(
                        icon = AperireIcons.Close,
                        contentDescription = stringResource(R.string.book_metadata_creator_remove),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

@Composable
private fun CreatorRoleTrigger(
    role: BookCreatorRole,
    expanded: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val labelColor by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        label = "creator_role_label_color",
    )
    val chevronColor by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "creator_role_chevron_color",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "creator_role_chevron_rotation",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(HoverStateLayerShape)
            .clickable(
                role = Role.DropdownList,
                onClickLabel = stringResource(R.string.book_metadata_creator_change_role),
                onClick = onClick,
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Text(
            text = stringResource(role.labelRes()),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = labelColor,
            maxLines = 1,
        )
        Icon(
            imageVector = AperireIcons.KeyboardArrowDown,
            contentDescription = stringResource(R.string.book_metadata_creator_change_role),
            tint = chevronColor,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = chevronRotation },
        )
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
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else Color.Transparent,
        label = "tag_field_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

    val remainingSuggestions = remember(suggestedTags, tags) {
        val tagSet = tags.toSet()
        suggestedTags.filter { it !in tagSet }
    }

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        MetadataFieldContent(R.string.book_detail_subjects) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = FIELD_HORIZONTAL_PADDING, top = FIELD_VERTICAL_PADDING, bottom = FIELD_VERTICAL_PADDING),
            ) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = TAG_INPUT_ROW_MIN_HEIGHT),
                ) {
                    InlineBorderlessInput(
                        value = pendingInput,
                        onValueChange = onPendingInputChange,
                        placeholder = stringResource(R.string.book_metadata_subjects_hint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = {
                            if (pendingInput.isNotBlank()) onAddTag(pendingInput)
                        },
                        modifier = Modifier.weight(1f),
                        inputModifier = Modifier
                            .focusRequester(focusRequester)
                            .onFocusChanged { isFocused = it.isFocused },
                    )
                    FieldSuggestionMenuButton(
                        query = pendingInput,
                        candidates = remainingSuggestions,
                        onPick = onAddTag,
                    )
                    if (pendingInput.isNotBlank()) {
                        CompactRowIconAction(
                            icon = AperireIcons.Add,
                            contentDescription = stringResource(R.string.book_metadata_add_tag),
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = { onAddTag(pendingInput) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedSourceUrlRow(
    entry: EditableUrlEntry,
    shouldAutoFocus: Boolean,
    onConsumeAutoFocus: () -> Unit,
    onUrlChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()
    val focusRequester = remember { FocusRequester() }
    val latestOnConsumeAutoFocus by rememberUpdatedState(onConsumeAutoFocus)
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(shouldAutoFocus) {
        if (shouldAutoFocus) {
            focusRequester.requestFocus()
            latestOnConsumeAutoFocus()
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else Color.Transparent,
        label = "source_url_row_border_color",
    )
    val border = if (borderColor.alpha > 0f) BorderStroke(FOCUSED_BORDER_WIDTH, borderColor) else null

    Surface(
        shape = shape,
        color = containerColor,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = LIST_ENTRY_MIN_HEIGHT)
                .padding(start = FIELD_HORIZONTAL_PADDING, end = 12.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Link,
                contentDescription = null,
                tint = if (isFocused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(24.dp),
            )
            InlineBorderlessInput(
                value = entry.url,
                onValueChange = onUrlChange,
                placeholder = stringResource(R.string.book_metadata_source_url_hint),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.weight(1f),
                inputModifier = Modifier
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
            )
            if (entry.url.isBlank()) {
                CompactRowIconAction(
                    icon = AperireIcons.ContentPaste,
                    contentDescription = stringResource(R.string.book_metadata_source_url_paste),
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        readClipboardText(context)?.let(onUrlChange)
                    },
                )
            }
            CompactRowIconAction(
                icon = AperireIcons.Close,
                contentDescription = stringResource(R.string.book_metadata_source_url_remove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onRemove,
            )
        }
    }
}

@Composable
private fun SegmentedActionAddRow(
    label: String,
    onAdd: () -> Unit,
) {
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()

    Surface(
        onClick = onAdd,
        shape = shape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = FIELD_HORIZONTAL_PADDING, vertical = 12.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SegmentedLanguageFieldRow(
    value: String,
    onValueChange: (String) -> Unit,
) {
    val shape = LocalListItemShape.current ?: StandaloneListShape
    val containerColor = defaultListContainerColor()
    val focusRequester = remember { FocusRequester() }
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
                interactionSource = null,
                indication = null,
                onClick = { focusRequester.requestFocus() },
            ),
    ) {
        MetadataFieldContent(R.string.book_detail_language) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = FIELD_HORIZONTAL_PADDING, top = FIELD_VERTICAL_PADDING, bottom = FIELD_VERTICAL_PADDING),
                ) {
                    Text(
                        text = stringResource(R.string.book_detail_language),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = CLEAR_LABEL_END_RESERVE),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        InlineBorderlessInput(
                            value = value,
                            onValueChange = onValueChange,
                            placeholder = "zh-CN / ja / en",
                            modifier = Modifier.weight(1f),
                            inputModifier = Modifier
                                .focusRequester(focusRequester)
                                .onFocusChanged { isFocused = it.isFocused },
                        )
                        LanguagePresetMenuButton(
                            value = value,
                            onSelect = onValueChange,
                        )
                    }
                }

                FieldClearOverlayButton(
                    visible = isFocused && value.isNotEmpty(),
                    endContentPadding = FIELD_HORIZONTAL_PADDING,
                    onClick = { onValueChange("") },
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
        }
    }
}

@Composable
private fun LanguagePresetMenuButton(
    value: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val dismissGuard = rememberAperireMenuToggleGuard()
    val selectedPreset = remember(value) {
        val trimmed = value.trim()
        COMMON_LANGUAGE_PRESETS.firstOrNull { it.first.equals(trimmed, ignoreCase = true) } ?: ("" to "")
    }

    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(ROW_ACTION_BUTTON_SIZE)
                .clip(CircleShape)
                .aperireMenuToggleAnchor(dismissGuard) { expanded }
                .clickable(
                    role = Role.DropdownList,
                    onClickLabel = stringResource(R.string.book_detail_language),
                    onClick = {
                        if (dismissGuard.consumeShouldSuppress()) {
                            expanded = false
                        } else {
                            expanded = !expanded
                        }
                    },
                ),
        ) {
            Icon(
                imageVector = AperireIcons.Language,
                contentDescription = stringResource(R.string.book_detail_language),
                tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ROW_ACTION_ICON_SIZE),
            )
        }

        AperirePopoverMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            alignment = PopoverAlignment.End,
            width = SUGGESTION_POPOVER_WIDTH,
            focusable = false,
            onOutsideDismiss = { dismissGuard.onOutsideDismiss() },
        ) {
            AperireSingleChoiceMenuGroup(
                options = COMMON_LANGUAGE_PRESETS,
                selectedOption = selectedPreset,
                onSelect = { (code, _) ->
                    dismissGuard.reset()
                    expanded = false
                    onSelect(code)
                },
                labelProvider = { (_, label) -> label },
                optionTrailingContent = { (code, _), isSelected ->
                    Text(
                        text = code,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (isSelected) {
                            LocalContentColor.current.copy(alpha = 0.88f)
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f)
                        },
                    )
                },
            )
        }
    }
}

@Composable
private fun CompactRowIconAction(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(ROW_ACTION_BUTTON_SIZE)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(ROW_ACTION_ICON_SIZE),
        )
    }
}

@Composable
private fun FieldClearOverlayButton(
    visible: Boolean,
    endContentPadding: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val labelLineHeightDp = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.lineHeight.toDp()
    }
    val iconInset = (CLEAR_ICON_BUTTON_SIZE - CLEAR_ICON_SIZE) / 2
    val topPadding = (FIELD_VERTICAL_PADDING + (labelLineHeightDp - CLEAR_ICON_BUTTON_SIZE) / 2)
        .coerceAtLeast(0.dp)
    val endPadding = (endContentPadding - iconInset).coerceAtLeast(0.dp)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.SnappyNoBounceFloat),
        exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat),
        modifier = modifier.padding(top = topPadding, end = endPadding),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(CLEAR_ICON_BUTTON_SIZE)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.book_metadata_clear_field),
                    onClick = onClick,
                ),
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

@Composable
private fun InlineBorderlessInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    inputModifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    inputTransformation: InputTransformation? = null,
) {
    val textFieldState = rememberSyncedTextFieldState(
        value = value,
        onValueChange = onValueChange,
    )

    val textColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }
    val textStyle = MaterialTheme.typography.bodyMedium.copy(color = textColor)
    val focusManager = LocalFocusManager.current
    val usesCustomAction = onKeyboardAction != null ||
        keyboardOptions.imeAction == ImeAction.Done ||
        keyboardOptions.imeAction == ImeAction.Next
    val effectiveKeyboardAction: KeyboardActionHandler? = if (!usesCustomAction) {
        null
    } else {
        KeyboardActionHandler { imeAction ->
            if (onKeyboardAction != null) {
                onKeyboardAction.onKeyboardAction(imeAction)
            }
            when (keyboardOptions.imeAction) {
                ImeAction.Next -> if (!focusManager.moveFocus(FocusDirection.Next)) focusManager.clearFocus()
                else -> focusManager.clearFocus()
            }
        }
    }
    val lineLimits = if (singleLine) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(
            minHeightInLines = minLines,
            maxHeightInLines = maxLines,
        )
    }

    Surface(
        shape = AperireTextFieldDefaults.Shape,
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = AperireTextFieldDefaults.DisabledContainerAlpha)
        },
        modifier = modifier,
    ) {
        BasicTextField(
            state = textFieldState,
            enabled = enabled,
            lineLimits = lineLimits,
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = effectiveKeyboardAction,
            inputTransformation = inputTransformation,
            decorator = { innerTextField ->
                Box(
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (singleLine) 40.dp else INPUT_MIN_HEIGHT)
                        .padding(
                            horizontal = AperireTextFieldDefaults.StartPadding,
                            vertical = if (singleLine) 8.dp else AperireTextFieldDefaults.MultiLineVerticalPadding,
                        ),
                ) {
                    if (textFieldState.text.isEmpty() && !placeholder.isNullOrEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = AperireTextFieldDefaults.PlaceholderAlpha,
                            ),
                            maxLines = if (singleLine) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(inputModifier),
        )
    }
}

@Composable
private fun FieldSuggestionMenuButton(
    query: String,
    candidates: List<String>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedValue: String? = null,
) {
    val trimmed = query.trim()
    val filtered = remember(trimmed, candidates) {
        if (candidates.isEmpty()) {
            emptyList()
        } else {
            val isBlankOrExact = trimmed.isEmpty() || candidates.any { it.equals(trimmed, ignoreCase = true) }
            val matched = if (isBlankOrExact) {
                candidates
            } else {
                candidates.filter { it.contains(trimmed, ignoreCase = true) }.ifEmpty { candidates }
            }
            matched.take(SUGGESTION_MENU_MAX_ITEMS)
        }
    }
    if (filtered.isEmpty()) return

    var expanded by remember { mutableStateOf(false) }
    val dismissGuard = rememberAperireMenuToggleGuard()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "suggestion_menu_chevron_rotation",
    )

    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(ROW_ACTION_BUTTON_SIZE)
                .clip(CircleShape)
                .aperireMenuToggleAnchor(dismissGuard) { expanded }
                .clickable(
                    role = Role.DropdownList,
                    onClickLabel = stringResource(R.string.book_metadata_pick_suggestion),
                    onClick = {
                        if (dismissGuard.consumeShouldSuppress()) {
                            expanded = false
                        } else {
                            expanded = !expanded
                        }
                    },
                ),
        ) {
            Icon(
                imageVector = AperireIcons.KeyboardArrowDown,
                contentDescription = stringResource(R.string.book_metadata_pick_suggestion),
                tint = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(ROW_ACTION_ICON_SIZE)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AperirePopoverMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            alignment = PopoverAlignment.End,
            width = SUGGESTION_POPOVER_WIDTH,
            focusable = false,
            onOutsideDismiss = { dismissGuard.onOutsideDismiss() },
        ) {
            AperireSingleChoiceMenuGroup(
                options = filtered,
                selectedOption = selectedValue?.trim().orEmpty(),
                onSelect = { chosen ->
                    dismissGuard.reset()
                    expanded = false
                    onPick(chosen)
                },
                labelProvider = { it },
            )
        }
    }
}

private fun readClipboardText(context: Context): String? = context.readTextFromClipboard()

// endregion
