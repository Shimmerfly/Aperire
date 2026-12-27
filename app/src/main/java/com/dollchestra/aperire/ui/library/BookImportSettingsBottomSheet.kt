package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.FileSizeOption
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.components.cloud.BookFormatFilterGrid
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryPickerContent
import com.dollchestra.aperire.ui.components.cloud.DirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.formatFileSizeLabel
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSheetDrillDownHost
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSortOptionsSection

private val SheetHorizontalPadding = 20.dp
private val SheetVerticalPadding = 8.dp
private val HeaderMinHeight = 40.dp
private val HeaderBottomPadding = 12.dp
private val BackButtonSize = 40.dp
private val SectionSpacing = 14.dp
private val SectionItemSpacing = 8.dp
private val ContentBottomPadding = 16.dp
private const val SHEET_MAX_HEIGHT_FRACTION = 0.88f
private const val SUMMARY_SEPARATOR = " · "

enum class BookImportSettingsPage {
    Overview,
    Directories
}

private sealed interface BookImportSettingsSheetRoute {
    data object Overview : BookImportSettingsSheetRoute
    data object Directories : BookImportSettingsSheetRoute
    data class CloudDirectoryPicker(val serviceType: CloudServiceType) : BookImportSettingsSheetRoute
}

val ImportSortBy.labelRes: Int
    get() = when (this) {
        ImportSortBy.Name -> R.string.book_import_sort_by_name
        ImportSortBy.Date -> R.string.book_import_sort_by_date
        ImportSortBy.Size -> R.string.book_import_sort_by_size
    }

val ImportSortOrder.labelRes: Int
    get() = when (this) {
        ImportSortOrder.Ascending -> DesignSystemR.string.bookshelf_settings_sort_ascending
        ImportSortOrder.Descending -> DesignSystemR.string.bookshelf_settings_sort_descending
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportSettingsBottomSheet(
    settings: BookManagementSettings,
    initialPage: BookImportSettingsPage = BookImportSettingsPage.Overview,
    persistedUris: Set<String> = emptySet(),
    configuredCloudServices: Set<CloudServiceType> = emptySet(),
    onImportGroupByDirectoryChange: (Boolean) -> Unit,
    onImportSortByChange: (ImportSortBy) -> Unit,
    onImportSortOrderChange: (ImportSortOrder) -> Unit,
    onHideImportedBooksChange: (Boolean) -> Unit,
    onToggleExtension: (String) -> Unit,
    onMinFileSizeKbChange: (Int) -> Unit,
    onRequestAddScanDirectory: () -> Unit,
    onRemoveScanDirectory: (String) -> Unit,
    onAddCloudScanDirectory: (CloudScanDirectory) -> Unit = {},
    onRemoveCloudScanDirectory: (String) -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onRequestAddExcludedDirectory: () -> Unit,
    onRemoveExcludedDirectory: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    var routeStack by remember(initialPage) {
        mutableStateOf<List<BookImportSettingsSheetRoute>>(
            listOf(
                when (initialPage) {
                    BookImportSettingsPage.Overview -> BookImportSettingsSheetRoute.Overview
                    BookImportSettingsPage.Directories -> BookImportSettingsSheetRoute.Directories
                }
            )
        )
    }

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        maxHeightFraction = SHEET_MAX_HEIGHT_FRACTION,
    ) {
        AperireSheetDrillDownHost(
            backStack = routeStack,
            onPop = {
                if (routeStack.size > 1) {
                    routeStack = routeStack.dropLast(1)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { route ->
            when (route) {
                BookImportSettingsSheetRoute.Overview -> {
                    ImportSettingsOverviewPage(
                        settings = settings,
                        onOpenDirectories = {
                            if (routeStack.last() != BookImportSettingsSheetRoute.Directories) {
                                routeStack = routeStack + BookImportSettingsSheetRoute.Directories
                            }
                        },
                        onImportGroupByDirectoryChange = onImportGroupByDirectoryChange,
                        onImportSortByChange = onImportSortByChange,
                        onImportSortOrderChange = onImportSortOrderChange,
                        onHideImportedBooksChange = onHideImportedBooksChange,
                        onToggleExtension = onToggleExtension,
                        onMinFileSizeKbChange = onMinFileSizeKbChange,
                    )
                }
                BookImportSettingsSheetRoute.Directories -> {
                    ImportSettingsDirectoriesPage(
                        scanDirectories = settings.scanDirectories,
                        cloudScanDirectories = settings.cloudScanDirectories,
                        excludedDirectories = settings.excludedDirectories,
                        persistedUris = persistedUris,
                        configuredCloudServices = configuredCloudServices,
                        showBackButton = initialPage == BookImportSettingsPage.Overview,
                        onBack = {
                            if (routeStack.size > 1) {
                                routeStack = routeStack.dropLast(1)
                            }
                        },
                        onRequestAddScanDirectory = onRequestAddScanDirectory,
                        onRemoveScanDirectory = onRemoveScanDirectory,
                        onRequestAddCloudScanDirectory = { serviceType ->
                            if (routeStack.last() !is BookImportSettingsSheetRoute.CloudDirectoryPicker) {
                                routeStack = routeStack + BookImportSettingsSheetRoute.CloudDirectoryPicker(serviceType)
                            }
                        },
                        onRemoveCloudScanDirectory = onRemoveCloudScanDirectory,
                        onNavigateToAccounts = onNavigateToAccounts,
                        onRequestAddExcludedDirectory = onRequestAddExcludedDirectory,
                        onRemoveExcludedDirectory = onRemoveExcludedDirectory,
                    )
                }
                is BookImportSettingsSheetRoute.CloudDirectoryPicker -> {
                    CloudDirectoryPickerContent(
                        serviceType = route.serviceType,
                        showRootBackButton = true,
                        onNavigateBack = {
                            if (routeStack.size > 1) {
                                routeStack = routeStack.dropLast(1)
                            }
                        },
                        onDirectorySelected = { dir ->
                            onAddCloudScanDirectory(dir)
                            if (routeStack.size > 1) {
                                routeStack = routeStack.dropLast(1)
                            }
                        },
                        onCancel = {
                            if (routeStack.size > 1) {
                                routeStack = routeStack.dropLast(1)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportSettingsOverviewPage(
    settings: BookManagementSettings,
    onOpenDirectories: () -> Unit,
    onImportGroupByDirectoryChange: (Boolean) -> Unit,
    onImportSortByChange: (ImportSortBy) -> Unit,
    onImportSortOrderChange: (ImportSortOrder) -> Unit,
    onHideImportedBooksChange: (Boolean) -> Unit,
    onToggleExtension: (String) -> Unit,
    onMinFileSizeKbChange: (Int) -> Unit,
) {
    val directoriesSummary = formatDirectoriesSummary(
        localCount = settings.scanDirectories.size,
        cloudCount = settings.cloudScanDirectories.size,
        excludedCount = settings.excludedDirectories.size,
    )
    val isAscending = settings.importSortOrder == ImportSortOrder.Ascending
    val nextOrder = if (isAscending) ImportSortOrder.Descending else ImportSortOrder.Ascending

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SheetHorizontalPadding, vertical = SheetVerticalPadding),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HeaderMinHeight)
                .padding(bottom = HeaderBottomPadding),
        ) {
            Text(
                text = stringResource(R.string.bookshelf_import_settings_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = ContentBottomPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SectionItemSpacing),
            ) {
                AperireSectionHeader(title = stringResource(R.string.book_import_section_display))

                AperireSegmentedGroup(
                    containerColor = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "group_by_dir") {
                        AperireSegmentedSwitchItem(
                            title = stringResource(R.string.book_import_group_by_dir_title),
                            subtitle = stringResource(R.string.book_import_group_by_dir_desc),
                            checked = settings.importGroupByDirectory,
                            onCheckedChange = onImportGroupByDirectoryChange,
                        )
                    }
                    item(key = "hide_imported") {
                        AperireSegmentedSwitchItem(
                            title = stringResource(R.string.book_import_hide_imported_title),
                            subtitle = stringResource(R.string.book_import_hide_imported_desc),
                            checked = settings.hideImportedBooks,
                            onCheckedChange = onHideImportedBooksChange,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SectionItemSpacing),
            ) {
                AperireSectionHeader(title = stringResource(R.string.book_import_section_sort))

                AperireSortOptionsSection(
                    isAscending = isAscending,
                    onToggleOrder = { onImportSortOrderChange(nextOrder) },
                    selectedSortBy = settings.importSortBy,
                    sortByOptions = ImportSortBy.entries,
                    onSortByChange = onImportSortByChange,
                    sortByLabel = { stringResource(it.labelRes) },
                    orderLabel = stringResource(settings.importSortOrder.labelRes),
                    groupContainerColor = MaterialTheme.colorScheme.surfaceBright,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SectionItemSpacing),
            ) {
                AperireSectionHeader(title = stringResource(R.string.book_import_section_scan_and_filter))

                AperireSegmentedGroup(
                    containerColor = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "directories") {
                        AperireSegmentedNavigationItem(
                            title = stringResource(R.string.book_import_directories_title),
                            subtitle = directoriesSummary,
                            icon = AperireIcons.Folder,
                            onClick = onOpenDirectories,
                        )
                    }
                    item(key = "min_file_size") {
                        AperireSegmentedDropdownItem(
                            title = stringResource(R.string.book_management_min_size_title),
                            subtitle = stringResource(R.string.book_management_min_size_desc),
                            icon = AperireIcons.Straighten,
                            selectedValue = settings.minFileSizeKb,
                            options = FileSizeOption.PRESET_SIZES_KB,
                            onOptionSelected = onMinFileSizeKbChange,
                            labelProvider = { formatFileSizeLabel(it) },
                        )
                    }
                }

                BookFormatFilterGrid(
                    supportedExtensions = settings.supportedExtensions,
                    onToggleExtension = onToggleExtension,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ImportSettingsDirectoriesPage(
    scanDirectories: List<String>,
    cloudScanDirectories: List<CloudScanDirectory>,
    excludedDirectories: List<String>,
    persistedUris: Set<String>,
    configuredCloudServices: Set<CloudServiceType>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRequestAddScanDirectory: () -> Unit,
    onRemoveScanDirectory: (String) -> Unit,
    onRequestAddCloudScanDirectory: (CloudServiceType) -> Unit,
    onRemoveCloudScanDirectory: (String) -> Unit,
    onNavigateToAccounts: () -> Unit,
    onRequestAddExcludedDirectory: () -> Unit,
    onRemoveExcludedDirectory: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SheetHorizontalPadding, vertical = SheetVerticalPadding),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HeaderMinHeight)
                .padding(bottom = HeaderBottomPadding),
        ) {
            if (showBackButton) {
                IconButton(onClick = onBack, modifier = Modifier.size(BackButtonSize)) {
                    Icon(
                        imageVector = AperireIcons.ArrowBack,
                        contentDescription = stringResource(DesignSystemR.string.action_back),
                    )
                }
            }
            Text(
                text = stringResource(R.string.book_import_directories_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = ContentBottomPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SectionItemSpacing),
            ) {
                AperireSectionHeader(title = stringResource(R.string.book_management_section_scan_dirs))

                DirectoryListSection(
                    directories = scanDirectories,
                    isExcluded = false,
                    emptyHint = stringResource(R.string.book_management_scan_dirs_empty),
                    addBtnLabel = stringResource(R.string.book_management_add_scan_dir),
                    persistedUris = persistedUris,
                    onAddClick = onRequestAddScanDirectory,
                    onRemoveClick = onRemoveScanDirectory,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SectionItemSpacing),
            ) {
                AperireSectionHeader(title = stringResource(R.string.cloud_import_section_cloud_dirs))

                CloudDirectoryListSection(
                    directories = cloudScanDirectories,
                    configuredServices = configuredCloudServices,
                    onAddServiceClick = onRequestAddCloudScanDirectory,
                    onRemoveClick = onRemoveCloudScanDirectory,
                    onConfigureCloudAccounts = onNavigateToAccounts,
                )
            }

            if (scanDirectories.isNotEmpty() || excludedDirectories.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(SectionItemSpacing),
                ) {
                    AperireSectionHeader(title = stringResource(R.string.book_management_section_excluded_dirs))

                    DirectoryListSection(
                        directories = excludedDirectories,
                        isExcluded = true,
                        emptyHint = stringResource(R.string.book_management_excluded_dirs_empty),
                        addBtnLabel = stringResource(R.string.book_management_add_excluded_dir),
                        onAddClick = onRequestAddExcludedDirectory,
                        onRemoveClick = onRemoveExcludedDirectory,
                    )
                }
            }
        }
    }
}

@Composable
private fun formatDirectoriesSummary(
    localCount: Int,
    cloudCount: Int,
    excludedCount: Int,
): String {
    if (localCount == 0 && cloudCount == 0 && excludedCount == 0) {
        return stringResource(R.string.book_management_scan_dirs_empty)
    }
    val parts = buildList(capacity = 3) {
        if (localCount > 0) {
            add(stringResource(R.string.book_import_directories_summary_local, localCount))
        }
        if (cloudCount > 0) {
            add(stringResource(R.string.book_import_directories_summary_cloud, cloudCount))
        }
        if (excludedCount > 0) {
            add(stringResource(R.string.book_import_directories_summary_excluded, excludedCount))
        }
    }
    return parts.joinToString(SUMMARY_SEPARATOR)
}
