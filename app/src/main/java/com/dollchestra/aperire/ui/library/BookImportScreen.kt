package com.dollchestra.aperire.ui.library

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem
import kotlin.math.roundToInt
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryPickerSheet
import com.dollchestra.aperire.ui.components.cloud.CloudServiceBrandIcon
import com.dollchestra.aperire.ui.components.cloud.addDirLabelRes
import com.dollchestra.aperire.ui.components.cloud.displayLabelRes
import com.dollchestra.aperire.ui.components.currentJavaLocale
import kotlinx.coroutines.launch
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollerOverlay
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireNumberTicker
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.rememberAnimatedVerticalCornersShape
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyListFastScrollState
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity

private val SECTION_GROUP_GAP = 8.dp
private val IMPORT_SEGMENT_OUTER_CORNER = 16.dp
private val IMPORT_SEGMENT_INNER_CORNER = 4.dp
private val IMPORT_ROW_MIN_HEIGHT = 56.dp
private val IMPORT_LEADING_SLOT_SIZE = 24.dp
private val IMPORT_CHECKBOX_SIZE = 18.dp
private val IMPORT_CHECKBOX_CORNER = 2.dp
private val IMPORT_CHECKBOX_STROKE = 2.dp
private val CANDIDATE_PROGRESS_RING_SIZE = 22.dp
private val CANDIDATE_PROGRESS_STROKE = 2.2.dp
private const val STAGE_FADE_OUT_MS = 110
private const val DISABLED_CHECKBOX_ALPHA = 0.38f
private val BUILTIN_DRIVE_ROOT_LABELS = setOf(
    "我的云端硬盘",
    "My Drive",
    "マイドライブ",
    "Aperire",
    "我的文件",
    "My files",
    "マイ ファイル"
)

internal sealed interface BookImportModal {
    data object None : BookImportModal
    data class Settings(
        val initialPage: BookImportSettingsPage = BookImportSettingsPage.Overview
    ) : BookImportModal
    data object CreateCategory : BookImportModal
    data class PickCloudDirectory(
        val serviceType: CloudServiceType
    ) : BookImportModal
}

internal fun openBookImportModal(
    current: BookImportModal,
    target: BookImportModal
): BookImportModal {
    if (target == BookImportModal.None) return BookImportModal.None
    return if (current == BookImportModal.None) target else current
}

@Immutable
internal data class ImportFolderHeaderDisplay(
    val title: String,
    val showTrailingSlash: Boolean,
    val parentPath: String?
)

internal fun resolveImportFolderHeaderDisplay(
    rawPath: String,
    isFilePath: Boolean,
    serviceType: CloudServiceType?,
    currentDriveRootLabel: String = ""
): ImportFolderHeaderDisplay {
    if (!isFilePath) {
        return ImportFolderHeaderDisplay(
            title = rawPath,
            showTrailingSlash = false,
            parentPath = null
        )
    }
    val rawSegments = rawPath
        .split('/')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    if (rawSegments.isEmpty()) {
        return ImportFolderHeaderDisplay(
            title = "/",
            showTrailingSlash = false,
            parentPath = null
        )
    }

    val isDriveRootFirst = (serviceType == CloudServiceType.GoogleDrive || serviceType == CloudServiceType.OneDrive) && (
        (currentDriveRootLabel.isNotEmpty() && rawSegments.first() == currentDriveRootLabel) ||
            rawSegments.first() in BUILTIN_DRIVE_ROOT_LABELS
    )

    if (isDriveRootFirst && rawSegments.size == 1) {
        return ImportFolderHeaderDisplay(
            title = rawSegments.first(),
            showTrailingSlash = false,
            parentPath = null
        )
    }

    val effectiveSegments = if (isDriveRootFirst) rawSegments.drop(1) else rawSegments
    val parentPath = if (effectiveSegments.size > 1) {
        effectiveSegments.dropLast(1).joinToString(" / ")
    } else {
        null
    }
    return ImportFolderHeaderDisplay(
        title = effectiveSegments.last(),
        showTrailingSlash = true,
        parentPath = parentPath
    )
}

@Composable
fun BookImportScreen(
    viewModel: BookImportViewModel,
    onBack: () -> Unit,
    onNavigateToAccounts: () -> Unit = {},
    onOpenTransfers: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val permissionRevokedMsg by rememberUpdatedState(stringResource(R.string.bookshelf_import_permission_revoked))
    val indexLocale = resolveBookshelfIndexLocale(currentJavaLocale)
    LaunchedEffect(indexLocale) {
        viewModel.updateIndexLocale(indexLocale)
    }

    val scanDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            viewModel.addScanDirectory(
                uri = it,
                onPermissionRevoked = {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(permissionRevokedMsg)
                    }
                },
            )
        }
    }

    val excludedDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let { viewModel.addExcludedDirectory(it.toString()) }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.onFilesPicked(uris)
        }
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.onHostResumed()
        onPauseOrDispose {}
    }

    BookImportContent(
        state = state,
        // Subscribe to the full library only while the category rule preview sheet is actually open.
        bookshelfBooksProvider = { viewModel.bookshelfBooks.collectAsStateWithLifecycle().value },
        persistedUrisProvider = { viewModel.persistedUris.collectAsStateWithLifecycle().value },
        transferProgressByUriProvider = { viewModel.transferProgressByUri.collectAsStateWithLifecycle().value },
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onRefreshScan = viewModel::refreshScan,
        onOpenFilePicker = {
            filePicker.launch(
                arrayOf(
                    "text/plain",
                    "application/epub+zip",
                    "application/x-mobipocket-ebook",
                    "application/vnd.amazon.ebook",
                    "application/octet-stream",
                    "*/*"
                )
            )
        },
        onToggleSelectAll = viewModel::toggleSelectAllVisible,
        onSelectSourceFilter = viewModel::setSourceFilter,
        onToggleBook = viewModel::toggleBook,
        onToggleGroup = viewModel::toggleGroup,
        onToggleCategory = viewModel::toggleCategory,
        onConfirmImport = { viewModel.executeConfirmedImport(onBack) },
        onCreateCategory = { name, autoRule, onCreated ->
            viewModel.createCategoryForImport(
                name = name,
                autoRule = autoRule,
                onCreated = onCreated
            )
        },
        onUpdateImportGroupByDirectory = viewModel::updateImportGroupByDirectory,
        onUpdateImportSortBy = viewModel::updateImportSortBy,
        onUpdateImportSortOrder = viewModel::updateImportSortOrder,
        onUpdateHideImportedBooks = viewModel::updateHideImportedBooks,
        onToggleExtension = viewModel::toggleExtension,
        onMinFileSizeKbChange = viewModel::setMinFileSizeKb,
        onRequestAddScanDirectory = { scanDirLauncher.launch(null) },
        onRemoveScanDirectory = viewModel::removeScanDirectory,
        onAddCloudScanDirectory = viewModel::addCloudScanDirectory,
        onRemoveCloudScanDirectory = viewModel::removeCloudScanDirectory,
        onRequestAddExcludedDirectory = { excludedDirLauncher.launch(null) },
        onRemoveExcludedDirectory = viewModel::removeExcludedDirectory,
        onNavigateToAccounts = onNavigateToAccounts,
        onOpenTransfers = onOpenTransfers,
        onLaunchDriveAuth = {
            context.findActivity()?.let(viewModel::authorizeGoogleDrive)
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportContent(
    state: BookImportUiState,
    modifier: Modifier = Modifier,
    bookshelfBooks: List<Book> = emptyList(),
    bookshelfBooksProvider: @Composable () -> List<Book> = { bookshelfBooks },
    persistedUris: Set<String> = emptySet(),
    persistedUrisProvider: @Composable () -> Set<String> = { persistedUris },
    transferProgressByUriProvider: @Composable () -> Map<String, Float> = { emptyMap() },
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onBack: () -> Unit = {},
    onRefreshScan: () -> Unit = {},
    onOpenFilePicker: () -> Unit = {},
    onToggleSelectAll: () -> Unit = {},
    onSelectSourceFilter: (ImportSourceFilter) -> Unit = {},
    onToggleBook: (String, Boolean) -> Unit = { _, _ -> },
    onToggleGroup: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onToggleCategory: (Long) -> Unit = {},
    onConfirmImport: () -> Unit = {},
    onCreateCategory: (String, CategoryAutoRule?, (Long) -> Unit) -> Unit = { _, _, _ -> },
    onUpdateImportGroupByDirectory: (Boolean) -> Unit = {},
    onUpdateImportSortBy: (ImportSortBy) -> Unit = {},
    onUpdateImportSortOrder: (ImportSortOrder) -> Unit = {},
    onUpdateHideImportedBooks: (Boolean) -> Unit = {},
    onToggleExtension: (String) -> Unit = {},
    onMinFileSizeKbChange: (Int) -> Unit = {},
    onRequestAddScanDirectory: () -> Unit = {},
    onRemoveScanDirectory: (String) -> Unit = {},
    onAddCloudScanDirectory: (CloudScanDirectory) -> Unit = {},
    onRemoveCloudScanDirectory: (String) -> Unit = {},
    onRequestAddExcludedDirectory: () -> Unit = {},
    onRemoveExcludedDirectory: (String) -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    onLaunchDriveAuth: () -> Unit = {}
) {
    val allCategories = state.allCategories
    val mgmtSettings = state.mgmtSettings
    val haptics = AperireHaptics.current
    var groupExpandOverrides by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    var activeModal by remember { mutableStateOf<BookImportModal>(BookImportModal.None) }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_import_cd),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            ImportTopBarActions(
                canSelect = !state.isBusy && state.visibleSelectableUris.isNotEmpty(),
                isAllSelected = !state.isBusy && state.isAllVisibleSelected,
                isBusy = state.isBusy,
                onToggleSelectAll = onToggleSelectAll,
                onRefreshScan = onRefreshScan,
                onOpenSettings = {
                    activeModal = openBookImportModal(
                        current = activeModal,
                        target = BookImportModal.Settings(BookImportSettingsPage.Overview)
                    )
                }
            )
        },
        bottomBar = {
            ImportBottomBar(
                selectedSourceFilter = state.selectedSourceFilter,
                selectedBookCount = state.selectedUris.size,
                selectedCategoryIds = state.selectedCategoryIds,
                categories = allCategories,
                importEnabled = state.selectedUris.isNotEmpty() && !state.isBusy,
                onSelectSourceFilter = onSelectSourceFilter,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = {
                    activeModal = openBookImportModal(
                        current = activeModal,
                        target = BookImportModal.CreateCategory
                    )
                },
                onConfirmImport = {
                    haptics.confirm()
                    onConfirmImport()
                }
            )
        },
        modifier = modifier,
    ) { contentPadding ->
        AnimatedContent(
            targetState = state.stage,
            contentKey = { it::class },
            transitionSpec = {
                val enter = if (targetState is ImportWorkspaceStage.Ready) {
                    fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                        slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it / 20 }
                } else {
                    fadeIn(animationSpec = MotionTokens.smoothPlacement())
                }
                enter.togetherWith(
                    fadeOut(animationSpec = tween(durationMillis = STAGE_FADE_OUT_MS))
                )
            },
            label = "import_stage_transition",
            modifier = Modifier.fillMaxSize()
        ) { targetStage ->
            when (targetStage) {
                is ImportWorkspaceStage.Scanning -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding)
                    ) {
                        WorkspaceLoadingIndicator(stage = targetStage)
                    }
                }
                ImportWorkspaceStage.NoDirectories -> {
                    ImportEmptyStageContainer(
                        contentPadding = contentPadding,
                        title = stringResource(R.string.book_management_scan_dirs_empty),
                        icon = AperireIcons.FolderOff,
                        decoration = AperireEmptyStateDecoration.Stacked,
                        primaryLabel = stringResource(R.string.book_management_add_scan_dir),
                        primaryIcon = AperireIcons.Add,
                        onPrimaryClick = {
                            activeModal = openBookImportModal(
                                current = activeModal,
                                target = BookImportModal.Settings(BookImportSettingsPage.Directories)
                            )
                        },
                        onOpenFilePicker = onOpenFilePicker
                    )
                }
                ImportWorkspaceStage.Empty -> {
                    val emptySpec = resolveEmptyStageSpec(state)
                    ImportEmptyStageContainer(
                        contentPadding = contentPadding,
                        title = stringResource(emptySpec.titleRes),
                        icon = emptySpec.icon,
                        decoration = AperireEmptyStateDecoration.Catalog,
                        primaryLabel = stringResource(emptySpec.primaryLabelRes),
                        primaryIcon = emptySpec.primaryIcon,
                        onPrimaryClick = {
                            when (val action = emptySpec.action) {
                                EmptyStageAction.LaunchDriveAuth -> onLaunchDriveAuth()
                                EmptyStageAction.NavigateToAccounts -> onNavigateToAccounts()
                                is EmptyStageAction.OpenModal -> {
                                    activeModal = openBookImportModal(
                                        current = activeModal,
                                        target = action.modal
                                    )
                                }
                            }
                        },
                        onOpenFilePicker = onOpenFilePicker
                    )
                }
                is ImportWorkspaceStage.Ready -> {
                    ImportCandidateList(
                        layout = targetStage.layout,
                        sortBy = mgmtSettings.importSortBy,
                        scrollResetKey = ImportListScrollResetKey(
                            sourceFilter = state.selectedSourceFilter,
                            groupByDirectory = mgmtSettings.importGroupByDirectory,
                            sortBy = mgmtSettings.importSortBy,
                            sortOrder = mgmtSettings.importSortOrder,
                        ),
                        selectedUris = state.selectedUris,
                        transferProgressByUriProvider = transferProgressByUriProvider,
                        groupExpandOverrides = groupExpandOverrides,
                        filePickerEnabled = !state.isBusy,
                        isCloudScanning = state.isCloudScanning,
                        hasPendingDriveAuth = state.pendingDriveAuthScopes != null,
                        cloudScanErrors = state.cloudScanErrors,
                        contentPadding = contentPadding,
                        onOpenFilePicker = onOpenFilePicker,
                        onLaunchDriveAuth = onLaunchDriveAuth,
                        onToggleExpandGroup = { key, currentlyExpanded ->
                            groupExpandOverrides = groupExpandOverrides + (key to !currentlyExpanded)
                        },
                        onToggleBook = onToggleBook,
                        onToggleGroup = onToggleGroup,
                        onOpenTransfers = onOpenTransfers
                    )
                }
            }
        }
    }

    when (val modal = activeModal) {
        BookImportModal.None -> Unit
        BookImportModal.CreateCategory -> {
            val modalBooks = bookshelfBooksProvider()
            val existingNames = remember(allCategories) { allCategories.map { it.name }.toSet() }
            CategoryEditorSheet(
                books = modalBooks,
                existingCategoryNames = existingNames,
                onDismissRequest = { activeModal = BookImportModal.None },
                onConfirm = { result ->
                    onCreateCategory(result.name, result.autoRule) { _ -> }
                    activeModal = BookImportModal.None
                }
            )
        }
        is BookImportModal.Settings -> {
            BookImportSettingsBottomSheet(
                settings = mgmtSettings,
                initialPage = modal.initialPage,
                persistedUris = persistedUrisProvider(),
                configuredCloudServices = state.configuredCloudServices,
                onImportGroupByDirectoryChange = onUpdateImportGroupByDirectory,
                onImportSortByChange = onUpdateImportSortBy,
                onImportSortOrderChange = onUpdateImportSortOrder,
                onHideImportedBooksChange = onUpdateHideImportedBooks,
                onToggleExtension = onToggleExtension,
                onMinFileSizeKbChange = onMinFileSizeKbChange,
                onRequestAddScanDirectory = onRequestAddScanDirectory,
                onRemoveScanDirectory = onRemoveScanDirectory,
                onRequestAddCloudScanDirectory = { serviceType ->
                    activeModal = BookImportModal.PickCloudDirectory(serviceType)
                },
                onRemoveCloudScanDirectory = onRemoveCloudScanDirectory,
                onNavigateToAccounts = {
                    activeModal = BookImportModal.None
                    onNavigateToAccounts()
                },
                onRequestAddExcludedDirectory = onRequestAddExcludedDirectory,
                onRemoveExcludedDirectory = onRemoveExcludedDirectory,
                onDismissRequest = { activeModal = BookImportModal.None }
            )
        }
        is BookImportModal.PickCloudDirectory -> {
            CloudDirectoryPickerSheet(
                serviceType = modal.serviceType,
                onDirectorySelected = { dir ->
                    onAddCloudScanDirectory(dir)
                    activeModal = BookImportModal.None
                },
                onDismissRequest = { activeModal = BookImportModal.None }
            )
        }
    }
}

@Composable
private fun ImportTopBarActions(
    canSelect: Boolean,
    isAllSelected: Boolean,
    isBusy: Boolean,
    onToggleSelectAll: () -> Unit,
    onRefreshScan: () -> Unit,
    onOpenSettings: () -> Unit
) {
    IconButton(
        onClick = onToggleSelectAll,
        enabled = canSelect
    ) {
        Icon(
            imageVector = if (isAllSelected) AperireIcons.Deselect else AperireIcons.SelectAll,
            contentDescription = stringResource(
                if (isAllSelected) R.string.book_import_select_none else R.string.book_import_select_all
            ),
            tint = if (isAllSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }

    IconButton(
        onClick = onRefreshScan,
        enabled = !isBusy
    ) {
        Icon(
            imageVector = AperireIcons.Refresh,
            contentDescription = stringResource(R.string.book_import_rescan),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    IconButton(
        onClick = onOpenSettings
    ) {
        Icon(
            imageVector = AperireIcons.Tune,
            contentDescription = stringResource(R.string.bookshelf_import_settings_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ImportBottomBar(
    selectedSourceFilter: ImportSourceFilter,
    selectedBookCount: Int,
    selectedCategoryIds: Set<Long>,
    categories: List<Category>,
    importEnabled: Boolean,
    onSelectSourceFilter: (ImportSourceFilter) -> Unit,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    onConfirmImport: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ImportSourceMenuButton(
                selectedSourceFilter = selectedSourceFilter,
                enabled = true,
                onSelectSourceFilter = onSelectSourceFilter
            )

            ImportSplitButton(
                selectedBookCount = selectedBookCount,
                selectedCategoryCount = selectedCategoryIds.size,
                categories = categories,
                selectedCategoryIds = selectedCategoryIds,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = onAddCategoryClick,
                onConfirmImport = onConfirmImport,
                enabled = importEnabled
            )
        }
    }
}

@Composable
private fun ImportSourceMenuButton(
    selectedSourceFilter: ImportSourceFilter,
    enabled: Boolean,
    onSelectSourceFilter: (ImportSourceFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }
    val haptics = AperireHaptics.current
    val arrowRotationState = animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "source_filter_arrow_rotation"
    )

    Box(modifier = modifier) {
        TextButton(
            onClick = {
                haptics.click()
                menuExpanded = !menuExpanded
            },
            enabled = enabled,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            ImportSourceFilterIcon(
                filter = selectedSourceFilter,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(selectedSourceFilter.labelRes()),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = AperireIcons.KeyboardArrowDown,
                contentDescription = stringResource(R.string.cloud_import_source_menu_title),
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer {
                        rotationZ = arrowRotationState.value
                        transformOrigin = TransformOrigin.Center
                    }
            )
        }

        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes(),
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    MenuDefaults.DropdownMenuGroupLabel(modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.cloud_import_source_menu_title))
                    }
                    ImportSourceFilter.entries.forEachIndexed { index, option ->
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(option.labelRes())) },
                            selected = option == selectedSourceFilter,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                menuExpanded = false
                                onSelectSourceFilter(option)
                            },
                            shapes = MenuDefaults.itemShape(
                                index = index,
                                count = ImportSourceFilter.entries.size
                            ),
                            selectedLeadingIcon = {
                                Icon(
                                    AperireIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun ImportSourceFilter.labelRes(): Int = when (this) {
    ImportSourceFilter.All -> R.string.cloud_import_source_all
    ImportSourceFilter.Local -> R.string.cloud_import_source_local
    else -> requireNotNull(toCloudServiceTypeOrNull()).displayLabelRes()
}

@Composable
private fun ImportSourceFilterIcon(
    filter: ImportSourceFilter,
    modifier: Modifier = Modifier
) {
    val cloudService = filter.toCloudServiceTypeOrNull()
    if (cloudService != null) {
        CloudServiceBrandIcon(
            serviceType = cloudService,
            modifier = modifier,
        )
        return
    }
    Icon(
        imageVector = if (filter == ImportSourceFilter.All) AperireIcons.Layers else AperireIcons.Smartphone,
        contentDescription = null,
        modifier = modifier
    )
}

private sealed interface EmptyStageAction {
    data object LaunchDriveAuth : EmptyStageAction
    data object NavigateToAccounts : EmptyStageAction
    data class OpenModal(val modal: BookImportModal) : EmptyStageAction
}

private data class EmptyStageSpec(
    val titleRes: Int,
    val icon: ImageVector,
    val primaryLabelRes: Int,
    val primaryIcon: ImageVector,
    val action: EmptyStageAction
)

private fun ImportSourceFilter.toCloudServiceTypeOrNull(): CloudServiceType? = when (this) {
    ImportSourceFilter.WebDAV -> CloudServiceType.WebDAV
    ImportSourceFilter.S3 -> CloudServiceType.S3
    ImportSourceFilter.GoogleDrive -> CloudServiceType.GoogleDrive
    ImportSourceFilter.OneDrive -> CloudServiceType.OneDrive
    ImportSourceFilter.All,
    ImportSourceFilter.Local -> null
}

private fun resolveEmptyStageSpec(state: BookImportUiState): EmptyStageSpec {
    val filter = state.selectedSourceFilter
    val isDriveAuthNeeded = state.pendingDriveAuthScopes != null &&
        (filter == ImportSourceFilter.All || filter == ImportSourceFilter.GoogleDrive)
    if (isDriveAuthNeeded) {
        return EmptyStageSpec(
            titleRes = R.string.cloud_import_drive_auth_title,
            icon = AperireIcons.Lock,
            primaryLabelRes = R.string.cloud_import_drive_auth_action,
            primaryIcon = AperireIcons.Login,
            action = EmptyStageAction.LaunchDriveAuth
        )
    }
    val cloudService = filter.toCloudServiceTypeOrNull()
    return when {
        cloudService != null && cloudService !in state.configuredCloudServices -> EmptyStageSpec(
            titleRes = R.string.bookshelf_import_scan_none,
            icon = AperireIcons.CloudOff,
            primaryLabelRes = R.string.cloud_import_configure_accounts,
            primaryIcon = AperireIcons.Add,
            action = EmptyStageAction.NavigateToAccounts
        )
        cloudService != null && state.mgmtSettings.cloudScanDirectories.none { it.serviceType == cloudService } ->
            EmptyStageSpec(
                titleRes = R.string.bookshelf_import_scan_none,
                icon = AperireIcons.FolderOff,
                primaryLabelRes = cloudService.addDirLabelRes(),
                primaryIcon = AperireIcons.Add,
                action = EmptyStageAction.OpenModal(BookImportModal.PickCloudDirectory(cloudService))
            )
        else -> EmptyStageSpec(
            titleRes = R.string.bookshelf_import_scan_none,
            icon = AperireIcons.SearchOff,
            primaryLabelRes = R.string.bookshelf_import_settings_title,
            primaryIcon = AperireIcons.Tune,
            action = EmptyStageAction.OpenModal(BookImportModal.Settings(BookImportSettingsPage.Overview))
        )
    }
}

@Composable
private fun ImportEmptyStageContainer(
    contentPadding: PaddingValues,
    title: String,
    icon: ImageVector,
    decoration: AperireEmptyStateDecoration,
    primaryLabel: String,
    primaryIcon: ImageVector,
    onPrimaryClick: () -> Unit,
    onOpenFilePicker: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        AperireEmptyState(
            title = title,
            icon = icon,
            decoration = decoration,
            action = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 160.dp)
                ) {
                    Button(
                        onClick = onPrimaryClick,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = primaryIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = primaryLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenFilePicker,
                        shape = PillShape,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.FileOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.bookshelf_import_from_file_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        )
    }
}

private data class ImportListScrollResetKey(
    val sourceFilter: ImportSourceFilter,
    val groupByDirectory: Boolean,
    val sortBy: ImportSortBy,
    val sortOrder: ImportSortOrder,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportCandidateList(
    layout: ImportListLayout,
    sortBy: ImportSortBy,
    scrollResetKey: ImportListScrollResetKey,
    selectedUris: Set<String>,
    transferProgressByUriProvider: @Composable () -> Map<String, Float>,
    groupExpandOverrides: Map<String, Boolean>,
    filePickerEnabled: Boolean,
    isCloudScanning: Boolean,
    hasPendingDriveAuth: Boolean,
    cloudScanErrors: Map<CloudServiceType, String>,
    contentPadding: PaddingValues,
    onOpenFilePicker: () -> Unit,
    onLaunchDriveAuth: () -> Unit,
    onToggleExpandGroup: (String, Boolean) -> Unit,
    onToggleBook: (String, Boolean) -> Unit,
    onToggleGroup: (Set<String>, Boolean) -> Unit,
    onOpenTransfers: () -> Unit = {}
) {
    val manualGroupLabel = stringResource(R.string.book_import_files_group)
    val driveRootLabel = stringResource(R.string.cloud_import_drive_root)
    val webDavLabel = stringResource(CloudServiceType.WebDAV.displayLabelRes())
    val s3Label = stringResource(CloudServiceType.S3.displayLabelRes())
    val googleDriveLabel = stringResource(CloudServiceType.GoogleDrive.displayLabelRes())
    val oneDriveLabel = stringResource(CloudServiceType.OneDrive.displayLabelRes())
    val serviceLabels = remember(webDavLabel, s3Label, googleDriveLabel, oneDriveLabel) {
        mapOf(
            CloudServiceType.WebDAV to webDavLabel,
            CloudServiceType.S3 to s3Label,
            CloudServiceType.GoogleDrive to googleDriveLabel,
            CloudServiceType.OneDrive to oneDriveLabel,
        )
    }
    val downloadFailedLabel = stringResource(R.string.transfers_status_download_failed)
    val importFailedLabel = stringResource(R.string.transfers_status_import_failed)
    val containerColor = defaultSegmentedContainerColor()
    val listState = rememberLazyListState()

    var previousResetKey by remember { mutableStateOf(scrollResetKey) }
    LaunchedEffect(scrollResetKey) {
        if (scrollResetKey != previousResetKey) {
            previousResetKey = scrollResetKey
            listState.scrollToItem(0)
        }
    }

    val displayRows = remember(layout, groupExpandOverrides, manualGroupLabel, driveRootLabel) {
        buildImportDisplayRows(
            layout = layout,
            groupExpandOverrides = groupExpandOverrides,
            manualGroupLabel = manualGroupLabel,
            driveRootLabel = driveRootLabel,
        )
    }
    val fastScrollState = rememberLazyListFastScrollState(
        listState = listState,
        itemCount = displayRows.size,
        headerItemCount = 1,
    )
    val fastScrollLabels = rememberImportFastScrollLabels(
        rows = displayRows,
        sortBy = sortBy,
    )
    val labelForIndex = remember(fastScrollLabels) { { index: Int -> fastScrollLabels.getOrNull(index) } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
        ) {
            item(key = "_import_top_header", contentType = "import_top_header") {
                ImportCandidateTopHeader(
                    filePickerEnabled = filePickerEnabled,
                    isCloudScanning = isCloudScanning,
                    hasPendingDriveAuth = hasPendingDriveAuth,
                    cloudScanErrors = cloudScanErrors,
                    onOpenFilePicker = onOpenFilePicker,
                    onLaunchDriveAuth = onLaunchDriveAuth,
                )
            }

            items(
                items = displayRows,
                key = { row -> row.key },
                contentType = { row -> row.contentType },
            ) { row ->
                val animatedModifier = Modifier.aperireAnimateItem(this)
                when (row) {
                    is ImportDisplayRow.FolderHeader -> {
                        val selectedCount = if (selectedUris.isEmpty()) {
                            0
                        } else {
                            row.selectableUris.count { it in selectedUris }
                        }
                        ImportFolderHeaderItem(
                            headerDisplay = row.headerDisplay,
                            totalBookCount = row.totalBookCount,
                            selectableCount = row.selectableUris.size,
                            selectedCount = selectedCount,
                            serviceType = row.serviceType,
                            serviceLabel = row.serviceType?.let(serviceLabels::get),
                            isAllImported = row.isAllImported,
                            isExpanded = row.isExpanded,
                            containerColor = containerColor,
                            onToggleExpand = { onToggleExpandGroup(row.sectionKey, row.isExpanded) },
                            onToggleAll = { selectAll -> onToggleGroup(row.selectableUris, selectAll) },
                            modifier = if (row.addBottomGap) {
                                animatedModifier.padding(bottom = SECTION_GROUP_GAP)
                            } else {
                                animatedModifier
                            },
                        )
                    }
                    is ImportDisplayRow.BookItem -> {
                        val liveTransferProgress = if (row.book.isInActiveTransfer) {
                            transferProgressByUriProvider()[row.book.uriString] ?: row.book.transferProgress
                        } else {
                            row.book.transferProgress
                        }
                        BookCandidateListItem(
                            book = row.book,
                            transferProgress = liveTransferProgress,
                            isChecked = row.book.uriString in selectedUris,
                            shape = segmentedShape(
                                index = row.shapeIndex,
                                count = row.shapeCount,
                            ),
                            containerColor = containerColor,
                            cloudServiceLabel = row.book.cloudSource?.serviceType?.let(serviceLabels::get),
                            failedTransferLabel = if (row.book.cloudSource != null) {
                                downloadFailedLabel
                            } else {
                                importFailedLabel
                            },
                            onToggle = { checked -> onToggleBook(row.book.uriString, checked) },
                            onOpenTransfers = onOpenTransfers,
                            modifier = if (row.addBottomGap) {
                                animatedModifier.padding(bottom = SECTION_GROUP_GAP)
                            } else {
                                animatedModifier
                            },
                        )
                    }
                }
            }
        }

        AperireFastScrollerOverlay(
            state = fastScrollState,
            enabled = displayRows.isNotEmpty(),
            trackPadding = contentPadding,
            labelForIndex = labelForIndex,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportCandidateTopHeader(
    filePickerEnabled: Boolean,
    isCloudScanning: Boolean,
    hasPendingDriveAuth: Boolean,
    cloudScanErrors: Map<CloudServiceType, String>,
    onOpenFilePicker: () -> Unit,
    onLaunchDriveAuth: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SECTION_GROUP_GAP),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = SECTION_GROUP_GAP)
    ) {
        FilePickerButton(
            onClick = onOpenFilePicker,
            enabled = filePickerEnabled,
        )

        if (isCloudScanning) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.cloud_import_scanning_cloud),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearWavyProgressIndicator(
                        wavelength = 24.dp,
                        waveSpeed = 12.dp,
                        amplitude = 0.8f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (hasPendingDriveAuth) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_import_drive_auth_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onLaunchDriveAuth,
                        shape = PillShape
                    ) {
                        Text(text = stringResource(R.string.cloud_import_drive_auth_action))
                    }
                }
            }
        }

        if (cloudScanErrors.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cloud_import_scan_partial_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilePickerButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = PillShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        enabled = enabled
    ) {
        Icon(
            imageVector = AperireIcons.FileOpen,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.bookshelf_import_from_file_title),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkspaceLoadingIndicator(
    stage: ImportWorkspaceStage.Scanning,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp)
    ) {
        ContainedLoadingIndicator()

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.bookshelf_sync_scanning),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )

        AnimatedVisibility(
            visible = stage.scannedCount > 0,
            enter = fadeIn(animationSpec = MotionTokens.smoothPlacement()) +
                scaleIn(
                    initialScale = 0.8f,
                    animationSpec = MotionTokens.bouncyInteractive()
                ),
            exit = fadeOut(animationSpec = MotionTokens.smoothPlacement()) +
                scaleOut(
                    targetScale = 0.8f,
                    animationSpec = MotionTokens.smoothPlacement()
                )
        ) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                AperireTickerText(
                    text = pluralStringResource(
                        R.plurals.bookshelf_sync_scanned_count,
                        stage.scannedCount,
                        stage.scannedCount.toString()
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    numberFontWeight = FontWeight.Bold,
                    horizontalArrangement = Arrangement.Center,
                    label = "workspace_scanning_number_ticker",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImportFolderHeaderItem(
    headerDisplay: ImportFolderHeaderDisplay,
    totalBookCount: Int,
    selectableCount: Int,
    selectedCount: Int,
    serviceType: CloudServiceType?,
    serviceLabel: String?,
    isAllImported: Boolean,
    isExpanded: Boolean,
    containerColor: Color,
    onToggleExpand: () -> Unit,
    onToggleAll: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val toggleState = when {
        selectableCount == 0 -> ToggleableState.Off
        selectedCount == selectableCount -> ToggleableState.On
        selectedCount > 0 -> ToggleableState.Indeterminate
        else -> ToggleableState.Off
    }
    val colors = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val canToggle = selectableCount > 0
    val toggleFolder = { onToggleAll(toggleState != ToggleableState.On) }
    val subtitleText = headerDisplay.parentPath ?: serviceLabel
    val headerShape = rememberAnimatedVerticalCornersShape(
        topCorner = IMPORT_SEGMENT_OUTER_CORNER,
        bottomCorner = if (isExpanded && totalBookCount > 0) IMPORT_SEGMENT_INNER_CORNER else IMPORT_SEGMENT_OUTER_CORNER,
        labelPrefix = "import_folder_header",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(headerShape)
            .background(containerColor)
            .combinedClickable(
                onClick = onToggleExpand,
                onLongClick = if (canToggle) {
                    {
                        haptics.longPress()
                        toggleFolder()
                    }
                } else null,
            )
            .heightIn(min = IMPORT_ROW_MIN_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(IMPORT_LEADING_SLOT_SIZE)
                .clickable(
                    enabled = canToggle,
                    role = Role.Checkbox,
                    onClick = toggleFolder,
                )
        ) {
            ImportTriStateCheckboxMark(
                state = toggleState,
                enabled = canToggle,
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (headerDisplay.title == "/") {
                    Text(
                        text = "/",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.outline,
                        maxLines = 1,
                    )
                } else {
                    Text(
                        text = headerDisplay.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isAllImported) colors.onSurface.copy(alpha = 0.55f) else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (headerDisplay.showTrailingSlash) {
                        Text(
                            text = "/",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.outline,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (serviceType != null || subtitleText != null) {
                ImportFolderSubtitle(
                    serviceType = serviceType,
                    serviceLabel = serviceLabel,
                    subtitleText = subtitleText,
                    describeServiceIcon = headerDisplay.parentPath != null
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ImportFolderCountBadge(
                toggleState = toggleState,
                isAllImported = isAllImported,
                selectedCount = selectedCount,
                totalBookCount = totalBookCount
            )

            SegmentedExpandChevron(
                expanded = isExpanded,
                tint = colors.outline,
            )
        }
    }
}

@Composable
private fun ImportFolderSubtitle(
    serviceType: CloudServiceType?,
    serviceLabel: String?,
    subtitleText: String?,
    describeServiceIcon: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (serviceType != null) {
            CloudServiceBrandIcon(
                serviceType = serviceType,
                contentDescription = if (describeServiceIcon) serviceLabel else null,
                webDavTint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        }
        if (!subtitleText.isNullOrEmpty()) {
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.StartEllipsis
            )
        }
    }
}

@Composable
private fun ImportFolderCountBadge(
    toggleState: ToggleableState,
    isAllImported: Boolean,
    selectedCount: Int,
    totalBookCount: Int
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = when {
        isAllImported -> colors.surfaceContainerHighest
        toggleState == ToggleableState.On -> colors.primaryContainer
        toggleState == ToggleableState.Indeterminate -> colors.tertiaryContainer
        else -> colors.surfaceContainerHighest
    }
    val contentColor = when {
        isAllImported -> colors.onSurfaceVariant.copy(alpha = 0.7f)
        toggleState == ToggleableState.On -> colors.onPrimaryContainer
        toggleState == ToggleableState.Indeterminate -> colors.onTertiaryContainer
        else -> colors.onSurfaceVariant
    }
    val badgeText = when {
        isAllImported -> stringResource(R.string.book_import_badge_imported, totalBookCount)
        toggleState == ToggleableState.On -> stringResource(R.string.book_import_badge_all, totalBookCount)
        toggleState == ToggleableState.Indeterminate -> stringResource(
            R.string.book_import_badge_selected,
            selectedCount,
            totalBookCount
        )
        else -> pluralStringResource(R.plurals.book_import_badge_count, totalBookCount, totalBookCount)
    }
    AperireTickerText(
        text = badgeText,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = contentColor,
        label = "import_folder_count_ticker",
        modifier = Modifier
            .background(containerColor, PillShape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun BookCandidateListItem(
    book: ImportCandidateBook,
    transferProgress: Float?,
    isChecked: Boolean,
    shape: Shape,
    containerColor: Color,
    cloudServiceLabel: String?,
    failedTransferLabel: String,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenTransfers: () -> Unit = {},
) {
    val isAlreadyExists = book.isAlreadyInBookshelf
    val isInActiveTransfer = book.isInActiveTransfer
    val isFailedTransfer = !isAlreadyExists && book.transferStatus == TransferStatus.Failed
    val isLocalCandidate = book.cloudSource == null
    val colors = MaterialTheme.colorScheme

    val clickModifier = when {
        isInActiveTransfer -> Modifier.clickable(onClick = onOpenTransfers)
        book.isSelectable -> Modifier.clickable(role = Role.Checkbox) { onToggle(!isChecked) }
        else -> Modifier
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .then(clickModifier)
            .heightIn(min = IMPORT_ROW_MIN_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(IMPORT_LEADING_SLOT_SIZE)
        ) {
            if (isInActiveTransfer) {
                CandidateTransferLeadingIndicator(
                    status = book.transferStatus,
                    progress = transferProgress,
                    isLocal = isLocalCandidate
                )
            } else {
                ImportTriStateCheckboxMark(
                    state = if (book.isSelectable && isChecked) ToggleableState.On else ToggleableState.Off,
                    enabled = book.isSelectable,
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 2.dp)
        ) {
            Text(
                text = book.displayTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isAlreadyExists) colors.onSurface.copy(alpha = 0.45f) else colors.onSurface
            )
            BookCandidateMetadataRow(
                book = book,
                transferProgress = transferProgress,
                isAlreadyExists = isAlreadyExists,
                isInActiveTransfer = isInActiveTransfer,
                isFailedTransfer = isFailedTransfer,
                cloudServiceLabel = cloudServiceLabel,
                failedTransferLabel = failedTransferLabel,
            )
        }

        if (isInActiveTransfer) {
            Icon(
                imageVector = AperireIcons.KeyboardArrowRight,
                contentDescription = stringResource(R.string.transfers_title),
                tint = colors.outline,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BookCandidateMetadataRow(
    book: ImportCandidateBook,
    transferProgress: Float?,
    isAlreadyExists: Boolean,
    isInActiveTransfer: Boolean,
    isFailedTransfer: Boolean,
    cloudServiceLabel: String?,
    failedTransferLabel: String,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        CandidatePill(
            text = book.extension,
            containerColor = if (isAlreadyExists) colors.surfaceContainerHigh else colors.tertiaryContainer,
            contentColor = if (isAlreadyExists) colors.outline else colors.onTertiaryContainer,
            fontWeight = FontWeight.Bold
        )
        CandidatePill(
            text = book.formattedSize,
            containerColor = if (isAlreadyExists) colors.surfaceContainerHigh else colors.surfaceContainerHighest,
            contentColor = if (isAlreadyExists) colors.outline else colors.onSurfaceVariant
        )
        when {
            isInActiveTransfer -> CandidateTransferBadge(
                status = book.transferStatus,
                progress = transferProgress,
                isLocal = book.cloudSource == null
            )
            isFailedTransfer -> CandidatePill(
                text = failedTransferLabel,
                containerColor = colors.errorContainer,
                contentColor = colors.onErrorContainer
            )
            cloudServiceLabel != null -> CandidatePill(
                text = cloudServiceLabel,
                containerColor = if (isAlreadyExists) colors.surfaceContainerHigh else colors.secondaryContainer,
                contentColor = if (isAlreadyExists) colors.outline else colors.onSecondaryContainer
            )
        }
        if (book.formattedDate != null) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = book.formattedDate,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                color = if (isAlreadyExists) colors.outline.copy(alpha = 0.5f) else colors.outline
            )
        }
    }
}

/**
 * 零协程静态绘制勾选标记，避免高速拖拽回收复用时每行挂载 Material Checkbox Transition 动画。
 */
@Composable
private fun ImportTriStateCheckboxMark(
    state: ToggleableState,
    enabled: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val isFilled = state != ToggleableState.Off
    val boxColor = when {
        !enabled -> colors.onSurface.copy(alpha = DISABLED_CHECKBOX_ALPHA)
        isFilled -> colors.primary
        else -> colors.onSurfaceVariant
    }
    val checkColor = colors.onPrimary

    Spacer(
        modifier = Modifier
            .size(IMPORT_CHECKBOX_SIZE)
            .drawBehind {
                val strokePx = IMPORT_CHECKBOX_STROKE.toPx()
                val cornerPx = IMPORT_CHECKBOX_CORNER.toPx()
                val cornerRadius = CornerRadius(cornerPx, cornerPx)
                if (isFilled) {
                    drawRoundRect(
                        color = boxColor,
                        cornerRadius = cornerRadius,
                    )
                    if (state == ToggleableState.On) {
                        val w = size.width
                        val h = size.height
                        val p1 = Offset(w * 0.22f, h * 0.52f)
                        val p2 = Offset(w * 0.42f, h * 0.72f)
                        val p3 = Offset(w * 0.78f, h * 0.30f)
                        drawLine(
                            color = checkColor,
                            start = p1,
                            end = p2,
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = checkColor,
                            start = p2,
                            end = p3,
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    } else {
                        val y = size.height * 0.5f
                        drawLine(
                            color = checkColor,
                            start = Offset(size.width * 0.24f, y),
                            end = Offset(size.width * 0.76f, y),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                } else {
                    val halfStroke = strokePx * 0.5f
                    drawRoundRect(
                        color = boxColor,
                        topLeft = Offset(halfStroke, halfStroke),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = cornerRadius,
                        style = Stroke(width = strokePx),
                    )
                }
            }
    )
}

@Composable
private fun CandidatePill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    fontWeight: FontWeight = FontWeight.Medium
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = fontWeight,
        color = contentColor,
        maxLines = 1,
        modifier = Modifier
            .background(containerColor, PillShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CandidateTransferLeadingIndicator(
    status: TransferStatus?,
    progress: Float?,
    isLocal: Boolean
) {
    val density = LocalDensity.current
    val strokePx = with(density) { CANDIDATE_PROGRESS_STROKE.toPx() }
    val ringStroke = remember(strokePx) {
        Stroke(width = strokePx, cap = StrokeCap.Round)
    }
    when (status) {
        TransferStatus.Downloading -> {
            if (progress != null) {
                val animProgressState = animateFloatAsState(
                    targetValue = progress.coerceIn(0f, 1f),
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                    label = "candidate_transfer_progress"
                )
                CircularWavyProgressIndicator(
                    progress = { animProgressState.value },
                    stroke = ringStroke,
                    trackStroke = ringStroke,
                    wavelength = 9.dp,
                    waveSpeed = 3.5.dp,
                    amplitude = { prog -> if (prog <= 0.01f || prog >= 0.99f) 0f else 0.35f },
                    modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                )
            } else {
                CircularWavyProgressIndicator(
                    stroke = ringStroke,
                    trackStroke = ringStroke,
                    wavelength = 9.dp,
                    waveSpeed = 3.5.dp,
                    amplitude = 0.35f,
                    modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                )
            }
        }
        TransferStatus.Importing -> {
            CircularWavyProgressIndicator(
                stroke = ringStroke,
                trackStroke = ringStroke,
                wavelength = 9.dp,
                waveSpeed = 3.5.dp,
                amplitude = 0.35f,
                modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
            )
        }
        TransferStatus.Paused -> {
            val pausedProgress = (progress ?: 0f).coerceIn(0f, 1f)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
            ) {
                CircularWavyProgressIndicator(
                    progress = { pausedProgress },
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    stroke = ringStroke,
                    trackStroke = ringStroke,
                    wavelength = 9.dp,
                    waveSpeed = 3.5.dp,
                    amplitude = { 0f },
                    modifier = Modifier.size(CANDIDATE_PROGRESS_RING_SIZE)
                )
                Icon(
                    imageVector = AperireIcons.Pause,
                    contentDescription = stringResource(R.string.transfers_status_paused),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
        else -> {
            Icon(
                imageVector = AperireIcons.Schedule,
                contentDescription = stringResource(
                    if (isLocal) {
                        R.string.transfers_status_queued_import
                    } else {
                        R.string.transfers_status_queued_download
                    }
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CandidateTransferBadge(
    status: TransferStatus?,
    progress: Float?,
    isLocal: Boolean
) {
    val pct = progress?.let { (it * 100f).roundToInt().coerceIn(0, 100) }
    val label = when (status) {
        TransferStatus.Downloading -> if (pct != null) {
            stringResource(R.string.cloud_import_badge_downloading_pct, pct)
        } else {
            stringResource(R.string.transfers_status_downloading)
        }
        TransferStatus.Importing -> stringResource(R.string.transfers_status_importing)
        TransferStatus.Paused -> if (!isLocal && pct != null) {
            stringResource(R.string.cloud_import_badge_paused_pct, pct)
        } else {
            stringResource(R.string.transfers_status_paused)
        }
        else -> stringResource(
            if (isLocal) {
                R.string.transfers_status_queued_import
            } else {
                R.string.transfers_status_queued_download
            }
        )
    }
    val isActivePrimary = status == TransferStatus.Downloading || status == TransferStatus.Importing
    CandidatePill(
        text = label,
        containerColor = if (isActivePrimary) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        contentColor = if (isActivePrimary) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        fontWeight = FontWeight.SemiBold
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ImportSplitButton(
    selectedBookCount: Int,
    selectedCategoryCount: Int,
    categories: List<Category>,
    selectedCategoryIds: Set<Long>,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    onConfirmImport: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptics = AperireHaptics.current

    val arrowRotationState = animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "split_arrow_rotation"
    )

    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onConfirmImport,
                enabled = enabled
            ) {
                Text(
                    text = stringResource(R.string.book_import_action_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(4.dp))
                AperireNumberTicker(
                    value = selectedBookCount,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = menuExpanded,
                onCheckedChange = {
                    haptics.click()
                    menuExpanded = !menuExpanded
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.book_import_category_section),
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                rotationZ = arrowRotationState.value
                                transformOrigin = TransformOrigin.Center
                            }
                    )

                    AnimatedVisibility(
                        visible = selectedCategoryCount > 0,
                        enter = expandHorizontally(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            expandFrom = Alignment.Start
                        ) + fadeIn(
                            animationSpec = tween(durationMillis = 120, easing = LinearOutSlowInEasing)
                        ) + scaleIn(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioLowBouncy
                            ),
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        ),
                        exit = shrinkHorizontally(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            shrinkTowards = Alignment.Start
                        ) + fadeOut(
                            animationSpec = tween(durationMillis = 90, easing = FastOutLinearInEasing)
                        ) + scaleOut(
                            animationSpec = spring(
                                stiffness = Spring.StiffnessMediumLow,
                                dampingRatio = Spring.DampingRatioNoBouncy
                            ),
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        )
                    ) {
                        val pillContainerColor = if (menuExpanded) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                        val pillContentColor = if (menuExpanded) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                        Surface(
                            shape = PillShape,
                            color = pillContainerColor,
                            contentColor = pillContentColor,
                            modifier = Modifier.padding(start = 4.dp)
                        ) {
                            AperireNumberTicker(
                                value = selectedCategoryCount,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            CategorySelectionPopover(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                categories = categories,
                selectedCategoryIds = selectedCategoryIds,
                onToggleCategory = onToggleCategory,
                onAddCategoryClick = onAddCategoryClick
            )
        }
    )
}

@Composable
private fun CategorySelectionPopover(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    categories: List<Category>,
    selectedCategoryIds: Set<Long>,
    onToggleCategory: (Long) -> Unit,
    onAddCategoryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    MaterialTheme(shapes = Shapes(), typography = Typography()) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 2),
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                MenuDefaults.DropdownMenuGroupLabel(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.book_import_category_section))
                }
                if (categories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.bookshelf_settings_category_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                } else {
                    categories.forEachIndexed { index, category ->
                        CheckableDropdownMenuItem(
                            text = { Text(category.name) },
                            checked = category.id in selectedCategoryIds,
                            onCheckedChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onToggleCategory(category.id)
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = categories.size),
                            checkedLeadingIcon = {
                                Icon(
                                    AperireIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 1, count = 2),
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SelectableDropdownMenuItem(
                    text = { Text(stringResource(R.string.bookshelf_category_add)) },
                    selected = false,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onDismissRequest()
                        onAddCategoryClick()
                    },
                    shapes = MenuDefaults.itemShape(index = 0, count = 1),
                    leadingIcon = {
                        Icon(
                            imageVector = AperireIcons.Add,
                            contentDescription = null
                        )
                    },
                    colors = MenuDefaults.selectableItemColors(
                        textColor = MaterialTheme.colorScheme.primary,
                        leadingIconColor = MaterialTheme.colorScheme.primary,
                        trailingContentColor = MaterialTheme.colorScheme.primary,
                    ),
                )
            }
        }
    }
}

@Preview(name = "Book Import Screen - Ready (Light)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenPreview() {
    AperireTheme {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "轻小说"),
            Category(id = 3L, name = "文学")
        )
        val settings = BookManagementSettings(importGroupByDirectory = true)
        val candidates = listOf(
            ImportCandidateBook(
                uriString = "content://media/external/file/1",
                name = "百年孤独.txt",
                size = 820 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/2",
                name = "银河铁道之夜.epub",
                size = 1024 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/3",
                name = "刀剑神域 01.epub",
                size = 2048 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/4",
                name = "关于我转生变成史莱姆这档事 01.epub",
                size = 3072 * 1024L,
                isAlreadyInBookshelf = true
            )
        )

        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Ready(
                    layout = ImportListLayout.Grouped(
                        standaloneBooks = candidates.take(2),
                        groups = listOf(
                            ImportCandidateGroup(
                                directoryName = "轻小说",
                                books = candidates.drop(2)
                            )
                        )
                    )
                ),
                selectedCategoryIds = setOf(1L),
                selectedUris = setOf("content://media/external/file/1"),
                allCategories = categories,
                mgmtSettings = settings
            )
        )
    }
}

@Preview(name = "Book Import Screen - Dark", showBackground = true, widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookImportScreenDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val categories = listOf(
            Category(id = 1L, name = "科幻"),
            Category(id = 2L, name = "轻小说")
        )
        val settings = BookManagementSettings(importGroupByDirectory = true)
        val candidates = listOf(
            ImportCandidateBook(
                uriString = "content://media/external/file/1",
                name = "百年孤独.txt",
                size = 820 * 1024L
            ),
            ImportCandidateBook(
                uriString = "content://media/external/file/3",
                name = "刀剑神域 01.epub",
                size = 2048 * 1024L
            )
        )

        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Ready(
                    layout = ImportListLayout.Grouped(
                        standaloneBooks = candidates.take(1),
                        groups = listOf(
                            ImportCandidateGroup(
                                directoryName = "轻小说",
                                books = candidates.drop(1)
                            )
                        )
                    )
                ),
                selectedCategoryIds = setOf(1L),
                selectedUris = setOf("content://media/external/file/1"),
                allCategories = categories,
                mgmtSettings = settings
            )
        )
    }
}

@Preview(name = "Book Import Screen - Scanning", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenScanningPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Scanning(scannedCount = 42),
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}

@Preview(name = "Book Import Screen - No Directories", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenNoDirectoriesPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.NoDirectories,
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}

@Preview(name = "Book Import Screen - Empty", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BookImportScreenEmptyPreview() {
    AperireTheme {
        BookImportContent(
            state = BookImportUiState(
                stage = ImportWorkspaceStage.Empty,
                allCategories = emptyList(),
                mgmtSettings = BookManagementSettings()
            )
        )
    }
}
