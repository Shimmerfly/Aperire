package com.dollchestra.aperire.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.library.FileSizeOption
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.components.cloud.BookFormatFilterGrid
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.CloudDirectoryPickerSheet
import com.dollchestra.aperire.ui.components.cloud.DirectoryListSection
import com.dollchestra.aperire.ui.components.cloud.formatFileSizeLabel
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.listSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch

private object BookManagementDefaults {
    val ImportButtonHeight = 48.dp
    val ImportButtonIconSize = 20.dp
}

sealed interface BookManagementAction {
    data object RequestAddScanDirectory : BookManagementAction
    data class RemoveScanDirectory(val path: String) : BookManagementAction
    data class RequestAddCloudScanDirectory(val serviceType: CloudServiceType) : BookManagementAction
    data class RemoveCloudScanDirectory(val directoryId: String) : BookManagementAction
    data object RequestAddExcludedDirectory : BookManagementAction
    data class RemoveExcludedDirectory(val path: String) : BookManagementAction
    data class ToggleExtension(val extension: String) : BookManagementAction
    data class SetMinFileSizeKb(val sizeKb: Int) : BookManagementAction
    data class ToggleAutoSyncOnLaunch(val enabled: Boolean) : BookManagementAction
    data class SetDiscoverTabVisibility(val visibility: DiscoverTabVisibility) : BookManagementAction
    data object NavigateToImport : BookManagementAction
    data object NavigateToAccounts : BookManagementAction
    data object NavigateToExtensions : BookManagementAction
    data object NavigateBack : BookManagementAction
}

@Composable
fun BookManagementSettingsScreen(
    viewModel: BookManagementSettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToImport: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToExtensions: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val persistedUris by viewModel.persistedUris.collectAsStateWithLifecycle()
    val configuredCloudServices by viewModel.configuredCloudServices.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var pickingCloudService by remember { mutableStateOf<CloudServiceType?>(null) }

    val permissionRevokedMsg by rememberUpdatedState(stringResource(R.string.bookshelf_import_permission_revoked))

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPersistedUris()
        onPauseOrDispose {}
    }

    val scanDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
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
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        uri?.let { viewModel.addExcludedDirectory(it.toString()) }
    }

    BookManagementSettingsContent(
        settings = settings,
        persistedUris = persistedUris,
        configuredCloudServices = configuredCloudServices,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                BookManagementAction.NavigateBack -> onBack()
                BookManagementAction.RequestAddScanDirectory -> scanDirLauncher.launch(null)
                is BookManagementAction.RemoveScanDirectory -> viewModel.removeScanDirectory(action.path)
                is BookManagementAction.RequestAddCloudScanDirectory -> pickingCloudService = action.serviceType
                is BookManagementAction.RemoveCloudScanDirectory -> viewModel.removeCloudScanDirectory(action.directoryId)
                BookManagementAction.RequestAddExcludedDirectory -> excludedDirLauncher.launch(null)
                is BookManagementAction.RemoveExcludedDirectory -> viewModel.removeExcludedDirectory(action.path)
                is BookManagementAction.ToggleExtension -> viewModel.toggleExtension(action.extension)
                is BookManagementAction.SetMinFileSizeKb -> viewModel.setMinFileSizeKb(action.sizeKb)
                is BookManagementAction.ToggleAutoSyncOnLaunch -> viewModel.setAutoSyncOnLaunch(action.enabled)
                is BookManagementAction.SetDiscoverTabVisibility -> viewModel.setDiscoverTabVisibility(action.visibility)
                BookManagementAction.NavigateToImport -> onNavigateToImport()
                BookManagementAction.NavigateToAccounts -> onNavigateToAccounts()
                BookManagementAction.NavigateToExtensions -> onNavigateToExtensions()
            }
        },
    )

    pickingCloudService?.let { serviceType ->
        CloudDirectoryPickerSheet(
            serviceType = serviceType,
            onDirectorySelected = { dir ->
                viewModel.addCloudScanDirectory(dir)
                pickingCloudService = null
            },
            onDismissRequest = { pickingCloudService = null },
        )
    }
}

@Composable
fun BookManagementSettingsContent(
    settings: BookManagementSettings,
    onAction: (BookManagementAction) -> Unit,
    modifier: Modifier = Modifier,
    persistedUris: Set<String> = emptySet(),
    configuredCloudServices: Set<CloudServiceType> = emptySet(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) = AperireSettingsStyle {
    val showExcludedDirs = settings.scanDirectories.isNotEmpty() || settings.excludedDirectories.isNotEmpty()

    AperireScaffold(
        title = stringResource(R.string.book_management_title),
        collapsingTitle = true,
        onBack = { onAction(BookManagementAction.NavigateBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            listSections(settings = true) {
                section(
                    keyPrefix = "scan_dirs",
                    titleRes = R.string.book_management_section_scan_dirs,
                ) {
                    block(key = "scan_dirs_list") {
                        DirectoryListSection(
                            directories = settings.scanDirectories,
                            isExcluded = false,
                            emptyHint = stringResource(R.string.book_management_scan_dirs_empty),
                            addBtnLabel = stringResource(R.string.book_management_add_scan_dir),
                            onAddClick = { onAction(BookManagementAction.RequestAddScanDirectory) },
                            onRemoveClick = { onAction(BookManagementAction.RemoveScanDirectory(it)) },
                            persistedUris = persistedUris,
                        )
                    }
                }

                section(
                    keyPrefix = "cloud_scan_dirs",
                    titleRes = R.string.cloud_import_section_cloud_dirs,
                ) {
                    block(key = "cloud_scan_dirs_section") {
                        CloudDirectoryListSection(
                            directories = settings.cloudScanDirectories,
                            configuredServices = configuredCloudServices,
                            onAddServiceClick = {
                                onAction(BookManagementAction.RequestAddCloudScanDirectory(it))
                            },
                            onRemoveClick = {
                                onAction(BookManagementAction.RemoveCloudScanDirectory(it))
                            },
                            onConfigureCloudAccounts = {
                                onAction(BookManagementAction.NavigateToAccounts)
                            },
                        )
                    }
                }

                if (showExcludedDirs) {
                    section(
                        keyPrefix = "excluded_dirs",
                        titleRes = R.string.book_management_section_excluded_dirs,
                    ) {
                        block(key = "excluded_dirs_list") {
                            DirectoryListSection(
                                directories = settings.excludedDirectories,
                                isExcluded = true,
                                emptyHint = stringResource(R.string.book_management_excluded_dirs_empty),
                                addBtnLabel = stringResource(R.string.book_management_add_excluded_dir),
                                onAddClick = { onAction(BookManagementAction.RequestAddExcludedDirectory) },
                                onRemoveClick = { onAction(BookManagementAction.RemoveExcludedDirectory(it)) },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "book_management_filters",
                    titleRes = R.string.book_management_section_filters,
                ) {
                    block(key = "filters_format_grid") {
                        BookFormatFilterGrid(
                            supportedExtensions = settings.supportedExtensions,
                            onToggleExtension = { onAction(BookManagementAction.ToggleExtension(it)) },
                        )
                    }

                    listGroup {
                        item(key = "min_size") {
                            AperireDropdownItem(
                                title = stringResource(R.string.book_management_min_size_title),
                                subtitle = stringResource(R.string.book_management_min_size_desc),
                                icon = AperireIcons.Straighten,
                                selectedValue = settings.minFileSizeKb,
                                options = FileSizeOption.PRESET_SIZES_KB,
                                onSelectOption = { onAction(BookManagementAction.SetMinFileSizeKb(it)) },
                                labelProvider = { formatFileSizeLabel(it) },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "extensions",
                    titleRes = R.string.extensions_management_title,
                ) {
                    listGroup {
                        item(key = "manage_extensions") {
                            AperireNavigationItem(
                                title = stringResource(R.string.extensions_management_title),
                                subtitle = stringResource(R.string.extensions_management_desc),
                                icon = AperireIcons.Extension,
                                onClick = { onAction(BookManagementAction.NavigateToExtensions) },
                            )
                        }
                        item(key = "discover_tab_visibility") {
                            val labelAuto = stringResource(R.string.extensions_discover_tab_auto)
                            val labelAlwaysShow = stringResource(R.string.extensions_discover_tab_always_show)
                            val labelAlwaysHide = stringResource(R.string.extensions_discover_tab_always_hide)
                            AperireDropdownItem(
                                title = stringResource(R.string.extensions_discover_tab_title),
                                subtitle = stringResource(R.string.extensions_discover_tab_desc),
                                icon = AperireIcons.Visibility,
                                selectedValue = settings.discoverTabVisibility,
                                options = DiscoverTabVisibility.entries,
                                onSelectOption = { onAction(BookManagementAction.SetDiscoverTabVisibility(it)) },
                                labelProvider = { visibility ->
                                    when (visibility) {
                                        DiscoverTabVisibility.Auto -> labelAuto
                                        DiscoverTabVisibility.AlwaysShow -> labelAlwaysShow
                                        DiscoverTabVisibility.AlwaysHide -> labelAlwaysHide
                                    }
                                },
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "book_management_controls",
                    titleRes = R.string.book_management_section_sync_controls,
                ) {
                    listGroup {
                        item(key = "auto_sync_on_launch") {
                            AperireSwitchItem(
                                title = stringResource(R.string.book_management_auto_sync_title),
                                subtitle = stringResource(R.string.book_management_auto_sync_desc),
                                icon = AperireIcons.Sync,
                                checked = settings.autoSyncOnLaunch,
                                onCheckedChange = { onAction(BookManagementAction.ToggleAutoSyncOnLaunch(it)) },
                            )
                        }
                    }
                }

                section(keyPrefix = "open_import") {
                    block(key = "button") {
                        FilledTonalButton(
                            onClick = { onAction(BookManagementAction.NavigateToImport) },
                            shape = PillShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(BookManagementDefaults.ImportButtonHeight),
                        ) {
                            Icon(
                                imageVector = AperireIcons.LibraryAdd,
                                contentDescription = null,
                                modifier = Modifier.size(BookManagementDefaults.ImportButtonIconSize),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.book_management_open_import_button),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Book Management Settings Preview", showBackground = true)
@Composable
private fun BookManagementSettingsContentPreview() {
    AperireTheme {
        BookManagementSettingsContent(
            settings = BookManagementSettings(),
            onAction = {},
        )
    }
}
