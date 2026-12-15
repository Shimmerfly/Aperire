package com.dollchestra.aperire.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.FileSizeOption
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupSwitcher
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SortOptionsSection
import com.dollchestra.aperire.ui.components.cloud.BookFormatFilterGrid
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.DirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.formatFileSizeLabel

enum class BookImportSettingsTab(
    @get:StringRes val titleRes: Int
) {
    Sort(R.string.book_import_tab_sort),
    Filter(R.string.book_import_tab_filter),
    Directories(R.string.book_import_tab_directories)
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
    initialTab: BookImportSettingsTab = BookImportSettingsTab.Sort,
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
    onRequestAddCloudScanDirectory: (CloudServiceType) -> Unit = {},
    onRemoveCloudScanDirectory: (String) -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onRequestAddExcludedDirectory: () -> Unit,
    onRemoveExcludedDirectory: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    var currentTab by remember { mutableStateOf(initialTab) }

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.bookshelf_import_settings_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            ButtonGroupSwitcher(
                items = BookImportSettingsTab.entries,
                selectedItem = currentTab,
                onItemSelected = { currentTab = it },
                variant = ButtonGroupVariant.Connected,
                contentSpacing = 14.dp,
                itemLabel = { stringResource(it.titleRes) },
                modifier = Modifier.fillMaxWidth()
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (tab) {
                        BookImportSettingsTab.Sort -> {
                            ImportSortSettingsTabContent(
                                importGroupByDirectory = settings.importGroupByDirectory,
                                onImportGroupByDirectoryChange = onImportGroupByDirectoryChange,
                                sortBy = settings.importSortBy,
                                onSortByChange = onImportSortByChange,
                                sortOrder = settings.importSortOrder,
                                onSortOrderChange = onImportSortOrderChange
                            )
                        }
                        BookImportSettingsTab.Filter -> {
                            ImportFilterSettingsTabContent(
                                hideImportedBooks = settings.hideImportedBooks,
                                onHideImportedBooksChange = onHideImportedBooksChange,
                                supportedExtensions = settings.supportedExtensions,
                                onToggleExtension = onToggleExtension,
                                minFileSizeKb = settings.minFileSizeKb,
                                onMinFileSizeKbChange = onMinFileSizeKbChange
                            )
                        }
                        BookImportSettingsTab.Directories -> {
                            ImportDirectoriesSettingsTabContent(
                                scanDirectories = settings.scanDirectories,
                                cloudScanDirectories = settings.cloudScanDirectories,
                                excludedDirectories = settings.excludedDirectories,
                                persistedUris = persistedUris,
                                configuredCloudServices = configuredCloudServices,
                                onRequestAddScanDirectory = onRequestAddScanDirectory,
                                onRemoveScanDirectory = onRemoveScanDirectory,
                                onRequestAddCloudScanDirectory = onRequestAddCloudScanDirectory,
                                onRemoveCloudScanDirectory = onRemoveCloudScanDirectory,
                                onNavigateToAccounts = onNavigateToAccounts,
                                onRequestAddExcludedDirectory = onRequestAddExcludedDirectory,
                                onRemoveExcludedDirectory = onRemoveExcludedDirectory
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportSortSettingsTabContent(
    importGroupByDirectory: Boolean,
    onImportGroupByDirectoryChange: (Boolean) -> Unit,
    sortBy: ImportSortBy,
    onSortByChange: (ImportSortBy) -> Unit,
    sortOrder: ImportSortOrder,
    onSortOrderChange: (ImportSortOrder) -> Unit
) {
    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            SegmentedSwitchItem(
                title = stringResource(R.string.book_import_group_by_dir_title),
                subtitle = stringResource(R.string.book_import_group_by_dir_desc),
                checked = importGroupByDirectory,
                onCheckedChange = onImportGroupByDirectoryChange
            )
        }
    }

    val isAscending = sortOrder == ImportSortOrder.Ascending
    val nextOrder = if (isAscending) ImportSortOrder.Descending else ImportSortOrder.Ascending

    SortOptionsSection(
        isAscending = isAscending,
        onToggleOrder = { onSortOrderChange(nextOrder) },
        selectedSortBy = sortBy,
        sortByOptions = ImportSortBy.entries,
        onSortByChange = onSortByChange,
        sortByLabel = { stringResource(it.labelRes) },
        orderLabel = stringResource(sortOrder.labelRes),
        groupContainerColor = MaterialTheme.colorScheme.surfaceBright
    )
}

@Composable
private fun ImportFilterSettingsTabContent(
    hideImportedBooks: Boolean,
    onHideImportedBooksChange: (Boolean) -> Unit,
    supportedExtensions: Set<String>,
    onToggleExtension: (String) -> Unit,
    minFileSizeKb: Int,
    onMinFileSizeKbChange: (Int) -> Unit
) {
    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            SegmentedSwitchItem(
                title = stringResource(R.string.book_import_hide_imported_title),
                subtitle = stringResource(R.string.book_import_hide_imported_desc),
                checked = hideImportedBooks,
                onCheckedChange = onHideImportedBooksChange
            )
        }
    }

    Text(
        text = stringResource(R.string.book_management_extensions_title),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )

    BookFormatFilterGrid(
        supportedExtensions = supportedExtensions,
        onToggleExtension = onToggleExtension
    )

    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item {
            SegmentedDropdownItem(
                title = stringResource(R.string.book_management_min_size_title),
                subtitle = stringResource(R.string.book_management_min_size_desc),
                icon = AperireIcons.Straighten,
                selectedValue = minFileSizeKb,
                options = FileSizeOption.PRESET_SIZES_KB,
                onOptionSelected = onMinFileSizeKbChange,
                labelProvider = { formatFileSizeLabel(it) }
            )
        }
    }
}

@Composable
private fun ImportDirectoriesSettingsTabContent(
    scanDirectories: List<String>,
    cloudScanDirectories: List<CloudScanDirectory>,
    excludedDirectories: List<String>,
    persistedUris: Set<String>,
    configuredCloudServices: Set<CloudServiceType>,
    onRequestAddScanDirectory: () -> Unit,
    onRemoveScanDirectory: (String) -> Unit,
    onRequestAddCloudScanDirectory: (CloudServiceType) -> Unit,
    onRemoveCloudScanDirectory: (String) -> Unit,
    onNavigateToAccounts: () -> Unit,
    onRequestAddExcludedDirectory: () -> Unit,
    onRemoveExcludedDirectory: (String) -> Unit
) {
    SectionHeader(title = stringResource(R.string.book_management_section_scan_dirs))

    DirectoryListSection(
        directories = scanDirectories,
        isExcluded = false,
        emptyHint = stringResource(R.string.book_management_scan_dirs_empty),
        addBtnLabel = stringResource(R.string.book_management_add_scan_dir),
        persistedUris = persistedUris,
        onAddClick = onRequestAddScanDirectory,
        onRemoveClick = onRemoveScanDirectory
    )

    SectionHeader(title = stringResource(R.string.cloud_import_section_cloud_dirs))

    CloudDirectoryListSection(
        directories = cloudScanDirectories,
        configuredServices = configuredCloudServices,
        onAddServiceClick = onRequestAddCloudScanDirectory,
        onRemoveClick = onRemoveCloudScanDirectory,
        onConfigureCloudAccounts = onNavigateToAccounts,
    )

    if (scanDirectories.isNotEmpty() || excludedDirectories.isNotEmpty()) {
        SectionHeader(title = stringResource(R.string.book_management_section_excluded_dirs))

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
