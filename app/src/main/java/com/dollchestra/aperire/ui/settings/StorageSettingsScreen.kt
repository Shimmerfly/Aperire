package com.dollchestra.aperire.ui.settings

import android.content.res.Resources
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.system.AutoBackupInterval
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.LocalBackupSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// region 1. Constants & Contracts

private object StorageSettingsDefaults {
    const val BACKUP_MIME_TYPE = "application/zip"
    const val BACKUP_FILE_PREFIX = "Aperire_Backup_"
    const val BACKUP_FILE_EXTENSION = ".aperire"
    val RESTORE_MIME_TYPES = arrayOf("application/zip", "application/octet-stream", "*/*")
    val BACKUP_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)

    val SectionSpacing = 16.dp
    val SectionHeaderBottomPadding = 6.dp
    val AutoBackupGroupSpacing = 8.dp
    val ButtonSpinnerSize = 16.dp
}

sealed interface StorageSettingsAction {
    data object NavigateBack : StorageSettingsAction
    data class UpdateExportScope(val scope: DataScopeOptions) : StorageSettingsAction
    data class ExportBackup(val uri: Uri) : StorageSettingsAction
    data class PrepareRestore(val uri: Uri) : StorageSettingsAction
    data class UpdateRestoreScope(val scope: DataScopeOptions) : StorageSettingsAction
    data object ConfirmRestore : StorageSettingsAction
    data object CancelRestore : StorageSettingsAction
    data object ClearCache : StorageSettingsAction
    data object ClearOnlineCache : StorageSettingsAction
    data object CleanOrphanCovers : StorageSettingsAction
    data class SetAutoBackupEnabled(val enabled: Boolean) : StorageSettingsAction
    data class SetAutoBackupDirectory(val uri: Uri) : StorageSettingsAction
    data class SetAutoBackupInterval(val interval: AutoBackupInterval) : StorageSettingsAction
    data class SetAutoBackupRetention(val count: Int) : StorageSettingsAction
    data class SetAutoBackupScope(val scope: DataScopeOptions) : StorageSettingsAction
    data object RunAutoBackupNow : StorageSettingsAction
}

// endregion

// region 2. Entry Screen & Stateless Content

@Composable
fun StorageSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StorageSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val localBackupSettings by viewModel.localBackupSettings.collectAsStateWithLifecycle()
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            snackbarHostState.showSnackbar(event.formatMessage(currentResources))
        }
    }

    StorageSettingsContent(
        uiState = uiState,
        localBackupSettings = localBackupSettings,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                StorageSettingsAction.NavigateBack -> onBack()
                is StorageSettingsAction.UpdateExportScope -> viewModel.updateExportScope(action.scope)
                is StorageSettingsAction.ExportBackup -> viewModel.exportBackup(action.uri)
                is StorageSettingsAction.PrepareRestore -> viewModel.prepareRestore(action.uri)
                is StorageSettingsAction.UpdateRestoreScope -> viewModel.updateRestoreScope(action.scope)
                StorageSettingsAction.ConfirmRestore -> viewModel.confirmRestore()
                StorageSettingsAction.CancelRestore -> viewModel.cancelRestore()
                StorageSettingsAction.ClearCache -> viewModel.clearCache()
                StorageSettingsAction.ClearOnlineCache -> viewModel.clearOnlineCache()
                StorageSettingsAction.CleanOrphanCovers -> viewModel.cleanOrphanCovers()
                is StorageSettingsAction.SetAutoBackupEnabled -> viewModel.setAutoBackupEnabled(action.enabled)
                is StorageSettingsAction.SetAutoBackupDirectory -> viewModel.setAutoBackupDirectory(action.uri)
                is StorageSettingsAction.SetAutoBackupInterval -> viewModel.setAutoBackupInterval(action.interval)
                is StorageSettingsAction.SetAutoBackupRetention -> viewModel.setAutoBackupRetention(action.count)
                is StorageSettingsAction.SetAutoBackupScope -> viewModel.setAutoBackupScope(action.scope)
                StorageSettingsAction.RunAutoBackupNow -> viewModel.runAutoBackupNow()
            }
        }
    )
}

private fun StorageUiEvent.formatMessage(resources: Resources): String = when (this) {
    is StorageUiEvent.ShowSnackbar -> if (arg != null) {
        resources.getString(messageRes, arg)
    } else {
        resources.getString(messageRes)
    }
    is StorageUiEvent.ShowPluralSnackbar -> if (arg != null) {
        resources.getQuantityString(messageRes, quantity, quantity, arg)
    } else {
        resources.getQuantityString(messageRes, quantity, quantity)
    }
}

@Composable
fun StorageSettingsContent(
    uiState: StorageSettingsUiState,
    localBackupSettings: LocalBackupSettings,
    onAction: (StorageSettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val isOperationIdle = uiState.isIdle
    val isActionEnabled = isOperationIdle || uiState.operation is StorageOperationState.CalculatingStorage
    val isAutoBackupRunning = uiState.isAutoBackupRunning
    var activeModal by remember { mutableStateOf<StorageSettingsModal>(StorageSettingsModal.None) }
    val effectiveModal = resolveStorageSettingsModal(activeModal, uiState.operation)

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(StorageSettingsDefaults.BACKUP_MIME_TYPE)
    ) { uri ->
        uri?.let { onAction(StorageSettingsAction.ExportBackup(it)) }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onAction(StorageSettingsAction.PrepareRestore(it)) }
    }

    val autoBackupDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { onAction(StorageSettingsAction.SetAutoBackupDirectory(it)) }
    }

    val accentColors = MaterialTheme.accentColors
    val themedCategories = remember(uiState.storageBreakdown, accentColors) {
        uiState.storageBreakdown.toThemedStorageCategories(accentColors)
    }

    AperireScaffold(
        title = stringResource(R.string.data_backup_title),
        collapsingTitle = true,
        onBack = { onAction(StorageSettingsAction.NavigateBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "storage_hero") {
                StorageDonutHero(
                    items = themedCategories,
                    modifier = Modifier.padding(bottom = StorageSettingsDefaults.SectionSpacing)
                )
            }

            item(key = "backup_header") {
                AperireSectionHeader(
                    title = stringResource(R.string.data_backup_section_backup),
                    modifier = Modifier.padding(bottom = StorageSettingsDefaults.SectionHeaderBottomPadding)
                )
            }
            segmentedGroup(
                keyPrefix = "storage_backup",
                bottomSpacing = StorageSettingsDefaults.SectionSpacing,
            ) {
                item(key = "export") {
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_export_title),
                        subtitle = stringResource(R.string.data_backup_export_desc),
                        icon = AperireIcons.SaveAlt,
                        enabled = isActionEnabled,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = effectiveModal,
                                target = StorageSettingsModal.ExportScope,
                                operation = uiState.operation
                            )
                        }
                    )
                }

                item(key = "restore") {
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_restore_title),
                        subtitle = stringResource(R.string.data_backup_restore_desc),
                        icon = AperireIcons.SettingsBackupRestore,
                        enabled = isActionEnabled,
                        onClick = {
                            if (isOperationIdle && effectiveModal == StorageSettingsModal.None) {
                                openDocumentLauncher.launch(StorageSettingsDefaults.RESTORE_MIME_TYPES)
                            }
                        }
                    )
                }
            }

            item(key = "auto_backup_header") {
                AperireSectionHeader(
                    title = stringResource(R.string.data_backup_auto_title),
                    modifier = Modifier.padding(bottom = StorageSettingsDefaults.SectionHeaderBottomPadding)
                )
            }
            segmentedGroup(
                keyPrefix = "storage_auto_backup",
                bottomSpacing = StorageSettingsDefaults.AutoBackupGroupSpacing,
            ) {
                item(key = "auto_backup_enabled") {
                    AperireSegmentedSwitchItem(
                        title = stringResource(R.string.data_backup_auto_switch),
                        subtitle = stringResource(R.string.data_backup_auto_switch_desc),
                        icon = AperireIcons.Save,
                        checked = localBackupSettings.autoBackupEnabled,
                        enabled = isActionEnabled,
                        onCheckedChange = { onAction(StorageSettingsAction.SetAutoBackupEnabled(it)) }
                    )
                }
                item(key = "auto_backup_folder") {
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_auto_folder),
                        subtitle = localBackupSettings.directoryDisplayName.ifBlank {
                            stringResource(R.string.data_backup_auto_folder_unset)
                        },
                        icon = AperireIcons.Folder,
                        enabled = isActionEnabled,
                        onClick = {
                            if (isOperationIdle && effectiveModal == StorageSettingsModal.None) {
                                autoBackupDirLauncher.launch(null)
                            }
                        }
                    )
                }
                item(key = "auto_backup_scope") {
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_auto_scope),
                        subtitle = formatDataScopeSummary(localBackupSettings.scope),
                        icon = AperireIcons.Tune,
                        enabled = isActionEnabled,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = effectiveModal,
                                target = StorageSettingsModal.AutoBackupScope,
                                operation = uiState.operation
                            )
                        }
                    )
                }
                item(key = "auto_backup_interval") {
                    AperireSegmentedDropdownItem(
                        title = stringResource(R.string.data_backup_auto_interval),
                        selectedValue = localBackupSettings.interval,
                        options = AutoBackupInterval.entries,
                        onOptionSelected = { onAction(StorageSettingsAction.SetAutoBackupInterval(it)) },
                        icon = AperireIcons.Schedule,
                        enabled = isActionEnabled,
                        labelProvider = { it.label() }
                    )
                }
                item(key = "auto_backup_retention") {
                    AperireSegmentedDropdownItem(
                        title = stringResource(R.string.data_backup_auto_retention),
                        selectedValue = localBackupSettings.maxRetainedBackups,
                        options = LocalBackupSettings.RETAINED_COUNT_OPTIONS,
                        onOptionSelected = { onAction(StorageSettingsAction.SetAutoBackupRetention(it)) },
                        icon = AperireIcons.History,
                        enabled = isActionEnabled,
                        labelProvider = { count ->
                            pluralStringResource(R.plurals.data_backup_auto_retention_value, count, count)
                        }
                    )
                }
            }

            if (localBackupSettings.lastAutoBackupTime > 0L) {
                item(key = "auto_backup_last_time") {
                    val lastBackupTime = localBackupSettings.lastAutoBackupTime
                    val backupAgo = remember(lastBackupTime) {
                        DateUtils.getRelativeTimeSpanString(lastBackupTime).toString()
                    }
                    Text(
                        text = stringResource(R.string.data_backup_auto_last, backupAgo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            item(key = "auto_backup_run_button") {
                Button(
                    onClick = {
                        activeModal = StorageSettingsModal.None
                        onAction(StorageSettingsAction.RunAutoBackupNow)
                    },
                    enabled = isActionEnabled &&
                        localBackupSettings.hasDirectory &&
                        localBackupSettings.scope.hasAnySelected,
                    shape = PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = StorageSettingsDefaults.SectionSpacing)
                ) {
                    if (isAutoBackupRunning) {
                        BusyButtonIndicator(size = StorageSettingsDefaults.ButtonSpinnerSize)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(text = stringResource(R.string.data_backup_auto_run_now))
                }
            }

            item(key = "cleanup_header") {
                AperireSectionHeader(
                    title = stringResource(R.string.data_backup_section_cleanup),
                    modifier = Modifier.padding(bottom = StorageSettingsDefaults.SectionHeaderBottomPadding)
                )
            }
            segmentedGroup(keyPrefix = "storage_cleanup") {
                item(key = "clear_cache") {
                    val cacheBytes = uiState.storageBreakdown.temporaryCacheBytes
                    val cacheLabel = remember(cacheBytes) { cacheBytes.formatFileSize() }
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_clear_cache_title),
                        subtitle = stringResource(R.string.data_backup_clear_cache_desc, cacheLabel),
                        icon = AperireIcons.DeleteSweep,
                        enabled = isActionEnabled,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = effectiveModal,
                                target = StorageSettingsModal.ClearCacheConfirm,
                                operation = uiState.operation
                            )
                        }
                    )
                }

                item(key = "clear_online_cache") {
                    val onlineCacheBytes = uiState.storageBreakdown.onlineCacheBytes
                    val onlineCacheLabel = remember(onlineCacheBytes) { onlineCacheBytes.formatFileSize() }
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_clear_online_cache_title),
                        subtitle = stringResource(R.string.data_backup_clear_online_cache_desc, onlineCacheLabel),
                        icon = AperireIcons.CleaningServices,
                        enabled = isActionEnabled,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = effectiveModal,
                                target = StorageSettingsModal.ClearOnlineCacheConfirm,
                                operation = uiState.operation
                            )
                        }
                    )
                }

                item(key = "clean_covers") {
                    AperireSegmentedNavigationItem(
                        title = stringResource(R.string.data_backup_clean_orphan_covers_title),
                        subtitle = stringResource(R.string.data_backup_clean_orphan_covers_desc),
                        icon = AperireIcons.ImageNotSupported,
                        enabled = isActionEnabled,
                        onClick = {
                            activeModal = openStorageSettingsModal(
                                current = effectiveModal,
                                target = StorageSettingsModal.CleanCoversConfirm,
                                operation = uiState.operation
                            )
                        }
                    )
                }
            }
        }
    }

    StorageSettingsModalHost(
        effectiveModal = effectiveModal,
        exportScope = uiState.exportScope,
        autoBackupScope = localBackupSettings.scope,
        onAction = onAction,
        onLaunchExportDocument = { fileName -> createDocumentLauncher.launch(fileName) },
        onDismiss = { activeModal = StorageSettingsModal.None }
    )

    RestoreConfirmationSheet(
        operation = uiState.operation,
        onAction = onAction,
    )
}

@Composable
private fun StorageSettingsModalHost(
    effectiveModal: StorageSettingsModal,
    exportScope: DataScopeOptions,
    autoBackupScope: DataScopeOptions,
    onAction: (StorageSettingsAction) -> Unit,
    onLaunchExportDocument: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    when (effectiveModal) {
        StorageSettingsModal.None -> Unit
        StorageSettingsModal.ExportScope -> {
            DataScopeBottomSheet(
                scope = exportScope,
                onScopeChange = { onAction(StorageSettingsAction.UpdateExportScope(it)) },
                onDismissRequest = onDismiss,
                title = stringResource(R.string.data_backup_export_scope_title),
                confirmText = stringResource(R.string.data_backup_action_export),
                onConfirm = {
                    onDismiss()
                    val timestamp = LocalDateTime.now().format(StorageSettingsDefaults.BACKUP_TIMESTAMP_FORMATTER)
                    onLaunchExportDocument(
                        "${StorageSettingsDefaults.BACKUP_FILE_PREFIX}$timestamp${StorageSettingsDefaults.BACKUP_FILE_EXTENSION}"
                    )
                }
            )
        }
        StorageSettingsModal.AutoBackupScope -> {
            DataScopeBottomSheet(
                scope = autoBackupScope,
                onScopeChange = { onAction(StorageSettingsAction.SetAutoBackupScope(it)) },
                onDismissRequest = onDismiss,
                title = stringResource(R.string.data_backup_auto_scope)
            )
        }
        StorageSettingsModal.ClearCacheConfirm -> {
            AperireConfirmDialog(
                title = stringResource(R.string.data_backup_clear_cache_title),
                message = stringResource(R.string.data_backup_clear_cache_confirm),
                isDestructive = false,
                confirmText = stringResource(DesignSystemR.string.action_confirm),
                dismissText = stringResource(DesignSystemR.string.action_cancel),
                onConfirm = {
                    onDismiss()
                    onAction(StorageSettingsAction.ClearCache)
                },
                onDismiss = onDismiss
            )
        }
        StorageSettingsModal.ClearOnlineCacheConfirm -> {
            AperireConfirmDialog(
                title = stringResource(R.string.data_backup_clear_online_cache_title),
                message = stringResource(R.string.data_backup_clear_online_cache_confirm),
                isDestructive = false,
                confirmText = stringResource(DesignSystemR.string.action_confirm),
                dismissText = stringResource(DesignSystemR.string.action_cancel),
                onConfirm = {
                    onDismiss()
                    onAction(StorageSettingsAction.ClearOnlineCache)
                },
                onDismiss = onDismiss
            )
        }
        StorageSettingsModal.CleanCoversConfirm -> {
            AperireConfirmDialog(
                title = stringResource(R.string.data_backup_clean_orphan_covers_title),
                message = stringResource(R.string.data_backup_clean_covers_confirm),
                isDestructive = false,
                confirmText = stringResource(DesignSystemR.string.action_confirm),
                dismissText = stringResource(DesignSystemR.string.action_cancel),
                onConfirm = {
                    onDismiss()
                    onAction(StorageSettingsAction.CleanOrphanCovers)
                },
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun RestoreConfirmationSheet(
    operation: StorageOperationState,
    onAction: (StorageSettingsAction) -> Unit,
) {
    val sheet = when (operation) {
        is StorageOperationState.AwaitingRestoreConfirmation ->
            RestoreSheetState(operation.summary, operation.scope, isRestoring = false)
        is StorageOperationState.Restoring ->
            RestoreSheetState(operation.summary, operation.scope, isRestoring = true)
        else -> return
    }

    val booksSummary = pluralStringResource(
        R.plurals.data_backup_restore_summary_books,
        sheet.summary.bookCount,
        sheet.summary.bookCount
    )
    val historySummary = pluralStringResource(
        R.plurals.data_backup_restore_summary_history,
        sheet.summary.historyCount,
        sheet.summary.historyCount
    )
    val notesSummary = pluralStringResource(
        R.plurals.data_backup_restore_summary_notes,
        sheet.summary.bookmarkCount,
        sheet.summary.bookmarkCount
    )
    val categoriesSummary = pluralStringResource(
        R.plurals.data_backup_restore_summary_categories,
        sheet.summary.categoryCount,
        sheet.summary.categoryCount
    )
    val summaryDesc = stringResource(
        R.string.data_backup_restore_summary_desc,
        booksSummary,
        historySummary,
        notesSummary,
        categoriesSummary
    )

    DataScopeBottomSheet(
        scope = sheet.scope,
        onScopeChange = { onAction(StorageSettingsAction.UpdateRestoreScope(it)) },
        onDismissRequest = {
            if (!sheet.isRestoring) {
                onAction(StorageSettingsAction.CancelRestore)
            }
        },
        title = stringResource(R.string.data_backup_restore_scope_title),
        subtitle = summaryDesc,
        footnote = stringResource(R.string.data_backup_restore_off_shelf_hint),
        confirmText = stringResource(R.string.data_backup_action_restore),
        onConfirm = { onAction(StorageSettingsAction.ConfirmRestore) },
        isBusy = sheet.isRestoring
    )
}

// endregion

// region 3. Modal State & Helpers

@Composable
private fun AutoBackupInterval.label(): String = when (this) {
    AutoBackupInterval.EVERY_12_HOURS -> stringResource(R.string.data_backup_auto_interval_12h)
    AutoBackupInterval.DAILY -> stringResource(R.string.data_backup_auto_interval_daily)
    AutoBackupInterval.EVERY_3_DAYS -> stringResource(R.string.data_backup_auto_interval_3d)
    AutoBackupInterval.WEEKLY -> stringResource(R.string.data_backup_auto_interval_weekly)
}

internal sealed interface StorageSettingsModal {
    data object None : StorageSettingsModal
    data object ExportScope : StorageSettingsModal
    data object AutoBackupScope : StorageSettingsModal
    data object ClearCacheConfirm : StorageSettingsModal
    data object ClearOnlineCacheConfirm : StorageSettingsModal
    data object CleanCoversConfirm : StorageSettingsModal
}

internal fun resolveStorageSettingsModal(
    current: StorageSettingsModal,
    operation: StorageOperationState
): StorageSettingsModal = if (operation is StorageOperationState.Idle) current else StorageSettingsModal.None

internal fun openStorageSettingsModal(
    current: StorageSettingsModal,
    target: StorageSettingsModal,
    operation: StorageOperationState
): StorageSettingsModal {
    if (operation !is StorageOperationState.Idle) return StorageSettingsModal.None
    if (target == StorageSettingsModal.None) return StorageSettingsModal.None
    return if (current == StorageSettingsModal.None) target else current
}

private data class RestoreSheetState(
    val summary: BackupSnapshotSummary,
    val scope: DataScopeOptions,
    val isRestoring: Boolean
)

@Preview(name = "Storage Settings Preview", showBackground = true)
@Composable
private fun StorageSettingsContentPreview() {
    AperireTheme {
        StorageSettingsContent(
            uiState = StorageSettingsUiState(storageBreakdown = SAMPLE_STORAGE_BREAKDOWN),
            localBackupSettings = LocalBackupSettings(),
            onAction = {}
        )
    }
}

// endregion
