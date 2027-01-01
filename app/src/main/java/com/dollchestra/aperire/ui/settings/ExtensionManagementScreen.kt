package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.repo.InstalledExtensionRecord
import com.dollchestra.aperire.data.extension.repo.computeAddedDomains
import com.dollchestra.aperire.data.extension.repo.isRemoteUpdateAvailable
import com.dollchestra.aperire.data.extension.repo.normalizeExtensionIconDataUri
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.ExtensionRepositoryConfig
import com.dollchestra.aperire.domain.extension.ExtensionRepositoryManifest
import com.dollchestra.aperire.domain.extension.ExtensionRepositorySnapshot
import com.dollchestra.aperire.domain.extension.SUPPORTED_EXTENSION_API_VERSION
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import androidx.compose.ui.graphics.vector.ImageVector
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.listSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.discover.CompactMetaPill
import com.dollchestra.aperire.ui.discover.ExtensionAvatar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

// region 1. Contracts & ViewModel

@Immutable
data class ExtensionManagementItem(
    val record: InstalledExtensionRecord,
    val supportsAuth: Boolean = false,
    val authStatus: ExtensionAuthStatus? = null,
    val pendingUpdate: ExtensionManifest? = null,
    val pendingUpdateAddedDomains: List<String> = emptyList(),
)

@Immutable
data class AvailableCatalogExtensionItem(
    val repoUrl: String,
    val repoLabel: String,
    val manifest: ExtensionManifest,
)

@Immutable
data class PendingInstallApproval(
    val repoUrl: String,
    val repoLabel: String,
    val manifest: ExtensionManifest,
    val isUpdate: Boolean,
    val newlyAddedDomains: List<String> = emptyList(),
)

@Immutable
data class ExtensionManagementUiState(
    val installedItems: List<ExtensionManagementItem> = emptyList(),
    val repositories: List<ExtensionRepositoryConfig> = emptyList(),
    val repoSnapshots: Map<String, ExtensionRepositorySnapshot> = emptyMap(),
    val availableItems: List<AvailableCatalogExtensionItem> = emptyList(),
    val selectedExtensionIds: Set<String> = emptySet(),
    val isRefreshingCatalogs: Boolean = false,
    val isAddingRepo: Boolean = false,
    val busyExtensionIds: Set<String> = emptySet(),
) {
    val isSelectionMode: Boolean
        get() = selectedExtensionIds.isNotEmpty()

    val selectedInstalledItems: List<ExtensionManagementItem>
        get() = installedItems.filter { it.record.manifest.id in selectedExtensionIds }

    val shouldDisableSelected: Boolean
        get() = selectedInstalledItems.any { it.record.enabled }
}

class ExtensionManagementViewModel(application: Application) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)

    private val _uiState = MutableStateFlow(ExtensionManagementUiState())
    val uiState: StateFlow<ExtensionManagementUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.repositories.collect { repos ->
                _uiState.update { current ->
                    val keptSnapshots = current.repoSnapshots.filterKeys { url ->
                        repos.any { it.url.equals(url, ignoreCase = true) }
                    }
                    recomputeCatalogState(
                        current.copy(
                            repositories = repos,
                            repoSnapshots = keptSnapshots,
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            var lastRecords: List<InstalledExtensionRecord>? = null
            combine(
                extensionRepository.installedExtensions,
                extensionRepository.authStatuses,
            ) { records, authMap -> records to authMap }.collect { (records, authMap) ->
                val prevById = _uiState.value.installedItems.associateBy { it.record.manifest.id }
                val validIds = records.mapTo(HashSet()) { it.manifest.id }
                _uiState.update { current ->
                    val items = records.map { rec ->
                        val extId = rec.manifest.id
                        val existing = prevById[extId]
                        val cachedSupportsAuth = extensionRepository.cachedCapabilities(extId)?.auth != null
                        ExtensionManagementItem(
                            record = rec,
                            supportsAuth = existing?.supportsAuth ?: cachedSupportsAuth,
                            authStatus = authMap[extId],
                        )
                    }
                    recomputeCatalogState(
                        current.copy(
                            installedItems = items,
                            selectedExtensionIds = current.selectedExtensionIds.filterTo(HashSet()) { it in validIds },
                        )
                    )
                }
                if (records != lastRecords) {
                    lastRecords = records
                    refreshAuthStatuses(records)
                }
            }
        }
        if (extensionRepository.listRepositories().isNotEmpty()) {
            viewModelScope.launch { refreshCatalogs() }
        }
    }

    fun refreshStatuses() {
        refreshAuthStatuses(extensionRepository.listInstalledExtensions())
    }

    fun toggleSelection(extensionId: String) {
        _uiState.update { current ->
            val next = if (extensionId in current.selectedExtensionIds) {
                current.selectedExtensionIds - extensionId
            } else {
                current.selectedExtensionIds + extensionId
            }
            current.copy(selectedExtensionIds = next)
        }
    }

    fun toggleSelectAll() {
        _uiState.update { current ->
            val allIds = current.installedItems.mapTo(LinkedHashSet()) { it.record.manifest.id }
            val next = if (current.selectedExtensionIds.size >= allIds.size) emptySet() else allIds
            current.copy(selectedExtensionIds = next)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedExtensionIds = emptySet()) }
    }

    suspend fun setSelectedEnabled(enabled: Boolean): Result<Int> {
        val ids = _uiState.value.selectedExtensionIds
        if (ids.isEmpty()) return Result.success(0)
        _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds + ids) }
        return try {
            runCatchingCancellable {
                extensionRepository.setExtensionsEnabled(ids, enabled)
                _uiState.update { it.copy(selectedExtensionIds = emptySet()) }
                ids.size
            }
        } finally {
            _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds - ids) }
        }
    }

    suspend fun uninstallSelected(): Result<Int> {
        val ids = _uiState.value.selectedExtensionIds.toList()
        if (ids.isEmpty()) return Result.success(0)
        _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds + ids) }
        return try {
            runCatchingCancellable {
                ids.forEach { extensionRepository.uninstallExtension(it) }
                _uiState.update { it.copy(selectedExtensionIds = emptySet()) }
                ids.size
            }
        } finally {
            _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds - ids.toSet()) }
        }
    }

    suspend fun refreshCatalogs(): Result<Int> {
        if (_uiState.value.isRefreshingCatalogs) return Result.success(0)
        _uiState.update { it.copy(isRefreshingCatalogs = true) }
        return try {
            runCatchingCancellable {
                val snapshots = extensionRepository.fetchAllRepositoryCatalogs()
                val byUrl = snapshots.associateBy { it.repo.url }
                _uiState.update { current ->
                    recomputeCatalogState(current.copy(repoSnapshots = byUrl))
                }
                _uiState.value.installedItems.count { it.pendingUpdate != null }
            }
        } finally {
            _uiState.update { it.copy(isRefreshingCatalogs = false) }
        }
    }

    suspend fun addRepository(rawUrl: String): Result<ExtensionRepositorySnapshot> {
        if (_uiState.value.isAddingRepo) {
            return Result.failure(IllegalStateException("Already adding repository"))
        }
        _uiState.update { it.copy(isAddingRepo = true) }
        return try {
            runCatchingCancellable {
                val snapshot = extensionRepository.addRepository(rawUrl)
                _uiState.update { current ->
                    val updatedSnapshots = current.repoSnapshots + (snapshot.repo.url to snapshot)
                    recomputeCatalogState(current.copy(repoSnapshots = updatedSnapshots))
                }
                snapshot
            }
        } finally {
            _uiState.update { it.copy(isAddingRepo = false) }
        }
    }

    suspend fun removeRepository(repoUrl: String): Result<Unit> =
        runCatchingCancellable { extensionRepository.removeRepository(repoUrl) }

    suspend fun installOrUpdate(repoUrl: String, manifest: ExtensionManifest): Result<Unit> {
        _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds + manifest.id) }
        return try {
            runCatchingCancellable {
                extensionRepository.installOrUpdateExtension(repoUrl, manifest)
                Unit
            }
        } finally {
            _uiState.update { it.copy(busyExtensionIds = it.busyExtensionIds - manifest.id) }
        }
    }

    private fun refreshAuthStatuses(records: List<InstalledExtensionRecord>) {
        records.filter { it.enabled }.forEach { rec ->
            val extId = rec.manifest.id
            viewModelScope.launch {
                val caps = runCatching { extensionRepository.getCapabilities(extId) }.getOrNull()
                val supportsAuth = caps?.auth != null
                _uiState.update { current ->
                    current.copy(
                        installedItems = current.installedItems.map { item ->
                            if (item.record.manifest.id == extId && item.supportsAuth != supportsAuth) {
                                item.copy(supportsAuth = supportsAuth)
                            } else {
                                item
                            }
                        }
                    )
                }
                if (supportsAuth) {
                    extensionRepository.revalidateAuthStatus(extId)
                }
            }
        }
    }

    private fun recomputeCatalogState(state: ExtensionManagementUiState): ExtensionManagementUiState {
        val installedById = state.installedItems.associateBy { it.record.manifest.id }
        val pendingById = mutableMapOf<String, Pair<ExtensionManifest, List<String>>>()
        val available = mutableListOf<AvailableCatalogExtensionItem>()
        val seenAvailableIds = mutableSetOf<String>()

        state.repositories.forEach { repo ->
            val catalog = state.repoSnapshots[repo.url]?.manifest ?: return@forEach
            val repoLabel = repo.name.ifBlank { repoDisplayHost(repo.url) }
            catalog.extensions
                .filter { it.apiVersion == SUPPORTED_EXTENSION_API_VERSION }
                .forEach { remote ->
                    val installed = installedById[remote.id]
                    if (installed != null) {
                        val isOwnedUpdate = installed.record.sourceRepoUrl.equals(repo.url, ignoreCase = true) &&
                            isRemoteUpdateAvailable(remote, installed.record.manifest)
                        if (isOwnedUpdate) {
                            val added = computeAddedDomains(installed.record.manifest.domains, remote.domains)
                            pendingById[remote.id] = remote to added
                        }
                    } else if (seenAvailableIds.add(remote.id)) {
                        available.add(
                            AvailableCatalogExtensionItem(
                                repoUrl = repo.url,
                                repoLabel = repoLabel,
                                manifest = remote,
                            )
                        )
                    }
                }
        }

        val updatedInstalled = state.installedItems.map { item ->
            val update = pendingById[item.record.manifest.id]
            item.copy(
                pendingUpdate = update?.first,
                pendingUpdateAddedDomains = update?.second.orEmpty(),
            )
        }
        return state.copy(
            installedItems = updatedInstalled,
            availableItems = available,
        )
    }
}

// endregion

// region 2. Screen & Dialog Wiring

@Composable
fun ExtensionManagementScreen(
    viewModel: ExtensionManagementViewModel,
    onBack: () -> Unit,
    onOpenExtensionDetail: (extensionId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var showAddRepoDialog by remember { mutableStateOf(false) }
    var addRepoUrlInput by remember { mutableStateOf("") }
    var addRepoError by remember { mutableStateOf<String?>(null) }
    var pendingRepoRemoval by remember { mutableStateOf<ExtensionRepositoryConfig?>(null) }
    var pendingInstallApproval by remember { mutableStateOf<PendingInstallApproval?>(null) }
    var showBatchUninstallDialog by remember { mutableStateOf(false) }

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshStatuses()
        onPauseOrDispose {}
    }

    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = state.isSelectionMode,
        onBackComplete = viewModel::clearSelection,
    )

    fun showErrorSnackbar(error: Throwable, formatRes: Int) {
        val reason = error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: currentResources.getString(R.string.discover_error_network)
        coroutineScope.launch {
            snackbarHostState.showSnackbar(
                currentResources.getString(formatRes, reason),
                duration = SnackbarDuration.Short,
            )
        }
    }

    fun executeInstallOrUpdate(approval: PendingInstallApproval) {
        coroutineScope.launch {
            viewModel.installOrUpdate(approval.repoUrl, approval.manifest)
                .onSuccess {
                    val toastRes = if (approval.isUpdate) {
                        R.string.extensions_management_updated_toast
                    } else {
                        R.string.extensions_management_installed_toast
                    }
                    snackbarHostState.showSnackbar(
                        currentResources.getString(toastRes, approval.manifest.name),
                        duration = SnackbarDuration.Short,
                    )
                }
                .onFailure { showErrorSnackbar(it, R.string.extensions_management_action_failed) }
        }
    }

    ExtensionManagementContent(
        state = state,
        onBack = onBack,
        onOpenExtensionDetail = onOpenExtensionDetail,
        onToggleSelection = viewModel::toggleSelection,
        onToggleSelectAll = viewModel::toggleSelectAll,
        onClearSelection = viewModel::clearSelection,
        onToggleSelectionActive = {
            val targetEnabled = !state.shouldDisableSelected
            coroutineScope.launch {
                viewModel.setSelectedEnabled(targetEnabled)
                    .onSuccess { count ->
                        if (count > 0) {
                            val pluralRes = if (targetEnabled) {
                                R.plurals.extensions_management_enabled_toast
                            } else {
                                R.plurals.extensions_management_disabled_toast
                            }
                            snackbarHostState.showSnackbar(
                                currentResources.getQuantityString(pluralRes, count, count),
                                duration = SnackbarDuration.Short,
                            )
                        }
                    }
                    .onFailure { showErrorSnackbar(it, R.string.extensions_management_action_failed) }
            }
        },
        onRequestBatchUninstall = { showBatchUninstallDialog = true },
        onRequestAddRepo = {
            addRepoError = null
            showAddRepoDialog = true
        },
        onRequestRemoveRepo = { pendingRepoRemoval = it },
        onRefreshCatalogs = {
            coroutineScope.launch {
                viewModel.refreshCatalogs()
                    .onSuccess { updatesCount ->
                        val msg = if (updatesCount > 0) {
                            currentResources.getQuantityString(
                                R.plurals.extensions_management_updates_found,
                                updatesCount,
                                updatesCount,
                            )
                        } else {
                            currentResources.getString(R.string.extensions_management_up_to_date)
                        }
                        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                    }
                    .onFailure { showErrorSnackbar(it, R.string.extensions_management_check_failed) }
            }
        },
        onRequestInstall = { item ->
            pendingInstallApproval = PendingInstallApproval(
                repoUrl = item.repoUrl,
                repoLabel = item.repoLabel,
                manifest = item.manifest,
                isUpdate = false,
            )
        },
        onRequestUpdate = { item ->
            val remote = item.pendingUpdate ?: return@ExtensionManagementContent
            val approval = PendingInstallApproval(
                repoUrl = item.record.sourceRepoUrl,
                repoLabel = repoDisplayHost(item.record.sourceRepoUrl),
                manifest = remote,
                isUpdate = true,
                newlyAddedDomains = item.pendingUpdateAddedDomains,
            )
            if (approval.newlyAddedDomains.isNotEmpty()) {
                pendingInstallApproval = approval
            } else {
                executeInstallOrUpdate(approval)
            }
        },
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )

    if (showAddRepoDialog) {
        AddRepositoryDialog(
            urlInput = addRepoUrlInput,
            error = addRepoError,
            isAdding = state.isAddingRepo,
            onUrlChange = {
                addRepoUrlInput = it
                addRepoError = null
            },
            onDismiss = { if (!state.isAddingRepo) showAddRepoDialog = false },
            onConfirm = {
                coroutineScope.launch {
                    viewModel.addRepository(addRepoUrlInput)
                        .onSuccess {
                            addRepoUrlInput = ""
                            addRepoError = null
                            showAddRepoDialog = false
                            snackbarHostState.showSnackbar(
                                currentResources.getString(R.string.extensions_management_repo_added),
                                duration = SnackbarDuration.Short,
                            )
                        }
                        .onFailure { err ->
                            addRepoError = err.localizedMessage?.takeIf { it.isNotBlank() }
                                ?: currentResources.getString(R.string.discover_error_network)
                        }
                }
            },
        )
    }

    pendingRepoRemoval?.let { repo ->
        RemoveRepositoryDialog(
            repo = repo,
            onDismiss = { pendingRepoRemoval = null },
            onConfirm = {
                val targetUrl = repo.url
                pendingRepoRemoval = null
                coroutineScope.launch {
                    viewModel.removeRepository(targetUrl).onSuccess {
                        snackbarHostState.showSnackbar(
                            currentResources.getString(R.string.extensions_management_repo_removed),
                            duration = SnackbarDuration.Short,
                        )
                    }
                }
            },
        )
    }

    pendingInstallApproval?.let { approval ->
        InstallApprovalDialog(
            approval = approval,
            onDismiss = { pendingInstallApproval = null },
            onConfirm = {
                pendingInstallApproval = null
                executeInstallOrUpdate(approval)
            },
        )
    }

    if (showBatchUninstallDialog && state.selectedExtensionIds.isNotEmpty()) {
        val count = state.selectedExtensionIds.size
        AperireConfirmDialog(
            title = pluralStringResource(R.plurals.extensions_management_batch_uninstall_title, count, count),
            message = stringResource(R.string.extensions_management_batch_uninstall_desc),
            icon = AperireIcons.Delete,
            isDestructive = true,
            confirmText = stringResource(R.string.extensions_management_uninstall_dialog_confirm),
            onDismiss = { showBatchUninstallDialog = false },
            onConfirm = {
                showBatchUninstallDialog = false
                coroutineScope.launch {
                    viewModel.uninstallSelected()
                        .onFailure { showErrorSnackbar(it, R.string.extensions_management_action_failed) }
                }
            },
        )
    }
}

// endregion

// region 3. Presentation Sections & Rows

@Composable
fun ExtensionManagementContent(
    state: ExtensionManagementUiState,
    onBack: () -> Unit,
    onOpenExtensionDetail: (extensionId: String) -> Unit,
    onToggleSelection: (extensionId: String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleSelectionActive: () -> Unit,
    onRequestBatchUninstall: () -> Unit,
    onRequestAddRepo: () -> Unit,
    onRequestRemoveRepo: (ExtensionRepositoryConfig) -> Unit,
    onRefreshCatalogs: () -> Unit,
    onRequestInstall: (AvailableCatalogExtensionItem) -> Unit,
    onRequestUpdate: (ExtensionManagementItem) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) = AperireSettingsStyle {
    val isSelectionMode = state.isSelectionMode
    val allSelected = state.installedItems.isNotEmpty() &&
        state.selectedExtensionIds.size >= state.installedItems.size

    AperireScaffold(
        title = if (isSelectionMode) {
            stringResource(R.string.extensions_management_selected_count, state.selectedExtensionIds.size)
        } else {
            stringResource(R.string.extensions_management_title)
        },
        collapsingTitle = !isSelectionMode,
        onBack = if (isSelectionMode) null else onBack,
        navigationIcon = if (isSelectionMode) {
            {
                IconButton(onClick = onClearSelection) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = stringResource(DesignSystemR.string.action_cancel),
                    )
                }
            }
        } else {
            null
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            if (isSelectionMode) {
                IconButton(onClick = onToggleSelectAll) {
                    Icon(
                        imageVector = if (allSelected) AperireIcons.Deselect else AperireIcons.SelectAll,
                        contentDescription = stringResource(
                            if (allSelected) {
                                R.string.extensions_management_deselect_all
                            } else {
                                R.string.extensions_management_select_all
                            }
                        ),
                    )
                }
                IconButton(onClick = onToggleSelectionActive) {
                    Icon(
                        imageVector = if (state.shouldDisableSelected) {
                            AperireIcons.Block
                        } else {
                            AperireIcons.CheckCircle
                        },
                        contentDescription = stringResource(
                            if (state.shouldDisableSelected) {
                                R.string.extensions_management_disable
                            } else {
                                R.string.extensions_management_enable
                            }
                        ),
                    )
                }
                IconButton(onClick = onRequestBatchUninstall) {
                    Icon(
                        imageVector = AperireIcons.Delete,
                        contentDescription = stringResource(R.string.extensions_management_uninstall),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                IconButton(onClick = onRequestAddRepo) {
                    Icon(
                        imageVector = AperireIcons.Add,
                        contentDescription = stringResource(R.string.extensions_management_add_repo),
                    )
                }
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            listSections(settings = true) {
                section(
                    keyPrefix = "extensions_repositories",
                    titleRes = R.string.extensions_management_section_repositories,
                ) {
                    if (state.repositories.isEmpty()) {
                        block(key = "repos_empty") {
                            ExtensionEmptyRow(
                                title = stringResource(R.string.extensions_management_repos_empty_title),
                                description = stringResource(R.string.extensions_management_repos_empty_desc),
                                icon = AperireIcons.Inventory2,
                            )
                        }
                    } else {
                        listGroup {
                            state.repositories.forEach { repo ->
                                item(key = repo.url) {
                                    RepositoryRow(
                                        repo = repo,
                                        snapshot = state.repoSnapshots[repo.url],
                                        onRequestRemove = { onRequestRemoveRepo(repo) },
                                    )
                                }
                            }
                        }
                    }

                    block(key = "repo_actions") {
                        RepositoryActionBar(
                            hasRepositories = state.repositories.isNotEmpty(),
                            isRefreshing = state.isRefreshingCatalogs,
                            onRequestAddRepo = onRequestAddRepo,
                            onRefreshCatalogs = onRefreshCatalogs,
                        )
                    }
                }

                section(
                    keyPrefix = "extensions_installed",
                    titleRes = R.string.extensions_management_section_installed,
                ) {
                    if (state.installedItems.isEmpty()) {
                        block(key = "extensions_empty") {
                            ExtensionEmptyRow(
                                title = stringResource(R.string.discover_empty_extensions_title),
                                description = stringResource(R.string.discover_empty_extensions_desc),
                                icon = AperireIcons.Extension,
                            )
                        }
                    } else {
                        listGroup {
                            state.installedItems.forEach { item ->
                                val extId = item.record.manifest.id
                                item(key = extId) {
                                    InstalledExtensionRow(
                                        item = item,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = extId in state.selectedExtensionIds,
                                        isBusy = extId in state.busyExtensionIds,
                                        onClick = {
                                            if (isSelectionMode) {
                                                onToggleSelection(extId)
                                            } else {
                                                onOpenExtensionDetail(extId)
                                            }
                                        },
                                        onLongClick = { onToggleSelection(extId) },
                                        onRequestUpdate = { onRequestUpdate(item) },
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.availableItems.isNotEmpty()) {
                    section(
                        keyPrefix = "extensions_available",
                        titleRes = R.string.extensions_management_section_available,
                    ) {
                        listGroup {
                            state.availableItems.forEach { item ->
                                item(key = "${item.repoUrl}::${item.manifest.id}") {
                                    AvailableExtensionRow(
                                        item = item,
                                        isBusy = item.manifest.id in state.busyExtensionIds,
                                        onRequestInstall = { onRequestInstall(item) },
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
private fun ExtensionEmptyRow(title: String, description: String, icon: ImageVector) {
    AperireListItem(
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        supportingContent = { Text(description) },
    ) { Text(title) }
}

@Composable
private fun InstalledExtensionRow(
    item: ExtensionManagementItem,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRequestUpdate: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val manifest = item.record.manifest
    val isDisabled = !item.record.enabled

    AperireListItem(
        selected = isSelected,
        onClick = onClick,
        onLongClick = onLongClick,
        leadingContent = {
            ExtensionAvatar(
                name = manifest.name,
                iconDataUri = item.record.iconDataUri,
                size = 42.dp,
                cornerRadius = 12.dp,
                dimmed = isDisabled,
            )
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .graphicsLayer { alpha = if (isDisabled) 0.58f else 1f },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = manifest.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CompactMetaPill(
                        text = "v${manifest.version}",
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurfaceVariant,
                    )
                    if (isDisabled) {
                        CompactMetaPill(
                            text = stringResource(R.string.extensions_management_disabled_badge),
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = colors.onSurfaceVariant,
                        )
                    } else {
                        item.pendingUpdate?.let { pending ->
                            CompactMetaPill(
                                text = "→ v${pending.version}",
                                containerColor = colors.tertiaryContainer,
                                contentColor = colors.onTertiaryContainer,
                            )
                        }
                    }
                }
                if (manifest.domains.isNotEmpty()) {
                    Text(
                        text = manifest.domains.joinToString(", "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.supportsAuth && !isDisabled) {
                    ExtensionAuthStatusRow(auth = item.authStatus)
                }
            }
        },
        trailingContent = {
            when {
                isSelectionMode -> {
                    Icon(
                        imageVector = if (isSelected) {
                            AperireIcons.CheckCircle
                        } else {
                            AperireIcons.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = if (isSelected) colors.primary else colors.outline,
                    )
                }
                isBusy -> {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(18.dp),
                    )
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.pendingUpdate != null) {
                            IconButton(onClick = onRequestUpdate) {
                                Icon(
                                    imageVector = AperireIcons.Upgrade,
                                    contentDescription = stringResource(R.string.extensions_management_update),
                                    tint = colors.primary,
                                )
                            }
                        }
                        Icon(
                            imageVector = AperireIcons.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.outline,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun ExtensionAuthStatusRow(auth: ExtensionAuthStatus?) {
    val colors = MaterialTheme.colorScheme
    val loggedIn = auth?.isLoggedIn == true
    val displayName = auth?.displayName?.takeIf { it.isNotBlank() }
    val accountLabel = when {
        loggedIn && displayName != null ->
            stringResource(R.string.discover_account_signed_in_as, displayName)
        loggedIn ->
            stringResource(R.string.discover_account_signed_in)
        else ->
            stringResource(R.string.discover_account_not_signed_in)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (loggedIn) AperireIcons.Person else AperireIcons.AccountCircle,
            contentDescription = null,
            tint = if (loggedIn) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = accountLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (loggedIn) colors.primary else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RepositoryRow(
    repo: ExtensionRepositoryConfig,
    snapshot: ExtensionRepositorySnapshot?,
    onRequestRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val repoLabel = repo.name.ifBlank { repoDisplayHost(repo.url) }
    val extCount = snapshot?.manifest?.extensions?.size
    AperireListItem(
        selected = false,
        onClick = null,
        leadingContent = {
            Icon(
                imageVector = AperireIcons.Inventory2,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = repoLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (extCount != null) {
                        CompactMetaPill(
                            text = pluralStringResource(
                                R.plurals.extensions_management_repo_count,
                                extCount,
                                extCount,
                            ),
                            containerColor = colors.surfaceContainerHigh,
                            contentColor = colors.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = repo.url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val errorMessage = snapshot?.errorMessage
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = stringResource(
                            R.string.extensions_management_repo_error,
                            errorMessage,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onRequestRemove) {
                Icon(
                    imageVector = AperireIcons.Delete,
                    contentDescription = stringResource(R.string.extensions_management_repo_remove_confirm),
                    tint = colors.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun RepositoryActionBar(
    hasRepositories: Boolean,
    isRefreshing: Boolean,
    onRequestAddRepo: () -> Unit,
    onRefreshCatalogs: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        FilledTonalButton(
            onClick = onRequestAddRepo,
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = 12.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.extensions_management_add_repo),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hasRepositories) {
            OutlinedButton(
                onClick = onRefreshCatalogs,
                enabled = !isRefreshing,
                shape = PillShape,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(
                        imageVector = AperireIcons.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (isRefreshing) {
                            R.string.extensions_management_checking_updates
                        } else {
                            R.string.extensions_management_check_updates
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AvailableExtensionRow(
    item: AvailableCatalogExtensionItem,
    isBusy: Boolean,
    onRequestInstall: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val manifest = item.manifest
    val iconDataUri = remember(manifest.icon) {
        normalizeExtensionIconDataUri(manifest.icon)
    }
    AperireListItem(
        selected = false,
        onClick = null,
        leadingContent = {
            ExtensionAvatar(
                name = manifest.name,
                iconDataUri = iconDataUri,
                size = 42.dp,
                cornerRadius = 12.dp,
            )
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = manifest.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CompactMetaPill(
                        text = "v${manifest.version}",
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurfaceVariant,
                    )
                    if (manifest.lang.isNotBlank()) {
                        CompactMetaPill(
                            text = manifest.lang.uppercase(),
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        )
                    }
                }
                if (manifest.domains.isNotEmpty()) {
                    Text(
                        text = manifest.domains.joinToString(", "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (manifest.description.isNotBlank()) {
                    Text(
                        text = manifest.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            if (isBusy) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(18.dp),
                )
            } else {
                IconButton(onClick = onRequestInstall) {
                    Icon(
                        imageVector = AperireIcons.Download,
                        contentDescription = stringResource(R.string.extensions_management_install),
                        tint = colors.primary,
                    )
                }
            }
        },
    )
}

// endregion

// region 4. Confirmation Dialogs, Helpers & Previews

@Composable
private fun AddRepositoryDialog(
    urlInput: String,
    error: String?,
    isAdding: Boolean,
    onUrlChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.extensions_management_add_repo_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.extensions_management_add_repo_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = onUrlChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.extensions_management_add_repo_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    enabled = !isAdding,
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(enabled = !isAdding && urlInput.isNotBlank(), onClick = onConfirm) {
                if (isAdding) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.extensions_management_adding_repo))
                } else {
                    Text(stringResource(R.string.extensions_management_add_repo_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isAdding, onClick = onDismiss) {
                Text(stringResource(DesignSystemR.string.action_cancel))
            }
        },
    )
}

@Composable
private fun RemoveRepositoryDialog(
    repo: ExtensionRepositoryConfig,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val label = repo.name.ifBlank { repoDisplayHost(repo.url) }
    AperireConfirmDialog(
        title = stringResource(R.string.extensions_management_repo_remove_title),
        message = stringResource(R.string.extensions_management_repo_remove_desc, label),
        icon = AperireIcons.Delete,
        isDestructive = true,
        confirmText = stringResource(R.string.extensions_management_repo_remove_confirm),
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    )
}

@Composable
internal fun InstallApprovalDialog(
    approval: PendingInstallApproval,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val hasNewDomains = approval.newlyAddedDomains.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (approval.isUpdate) {
                        R.string.extensions_management_update_dialog_title
                    } else {
                        R.string.extensions_management_install_dialog_title
                    },
                    approval.manifest.name,
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (hasNewDomains) {
                        stringResource(R.string.extensions_management_update_domains_warning)
                    } else {
                        stringResource(R.string.extensions_management_install_dialog_desc)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (hasNewDomains) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (hasNewDomains) {
                    Text(
                        text = approval.newlyAddedDomains.joinToString("\n") { "• $it" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = stringResource(R.string.extensions_management_install_dialog_domains),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = approval.manifest.domains.joinToString("\n") { "• $it" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.extensions_management_install_dialog_source,
                        approval.repoLabel,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(
                    stringResource(
                        if (approval.isUpdate) {
                            R.string.extensions_management_update_dialog_confirm
                        } else {
                            R.string.extensions_management_install_dialog_confirm
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(DesignSystemR.string.action_cancel))
            }
        },
    )
}

internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
    runCatching(block).onFailure { error ->
        if (error is CancellationException) throw error
    }

internal fun repoDisplayHost(url: String): String =
    url.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() } ?: url

private fun sampleExtensionManagementState(selectedIds: Set<String> = emptySet()): ExtensionManagementUiState {
    val repoUrl = "https://extensions.aperire.dev/manifest.json"
    val repo = ExtensionRepositoryConfig(url = repoUrl, name = "Community Sources")
    val kakuyomu = ExtensionManifest(
        id = "jp.kakuyomu",
        name = "カクヨム",
        version = "1.0.2",
        lang = "ja",
        domains = listOf("kakuyomu.jp"),
        description = "KADOKAWA web novel rankings, search, and bookmarks",
    )
    val syosetu = ExtensionManifest(
        id = "jp.syosetu",
        name = "小説家になろう",
        version = "1.2.0",
        lang = "ja",
        domains = listOf("ncode.syosetu.com"),
        description = "Syosetu rankings and serial chapters",
    )
    val royalRoad = ExtensionManifest(
        id = "com.royalroad",
        name = "Royal Road",
        version = "0.9.1",
        lang = "en",
        domains = listOf("www.royalroad.com"),
        description = "English web fiction rankings, search, and series tracking",
    )
    return ExtensionManagementUiState(
        repositories = listOf(repo),
        repoSnapshots = mapOf(
            repoUrl to ExtensionRepositorySnapshot(
                repo = repo,
                manifest = ExtensionRepositoryManifest(
                    repositoryName = repo.name,
                    extensions = listOf(kakuyomu, syosetu, royalRoad),
                ),
            )
        ),
        installedItems = listOf(
            ExtensionManagementItem(
                record = InstalledExtensionRecord(manifest = kakuyomu, sourceRepoUrl = repoUrl, enabled = true),
                supportsAuth = true,
                authStatus = ExtensionAuthStatus(isLoggedIn = true, displayName = "oren"),
                pendingUpdate = kakuyomu.copy(version = "1.1.0"),
            ),
            ExtensionManagementItem(
                record = InstalledExtensionRecord(manifest = syosetu, sourceRepoUrl = repoUrl, enabled = false),
                supportsAuth = false,
            ),
        ),
        availableItems = listOf(
            AvailableCatalogExtensionItem(repoUrl = repoUrl, repoLabel = repo.name, manifest = royalRoad),
        ),
        selectedExtensionIds = selectedIds,
    )
}

@Preview(name = "Extensions Management - Light", showBackground = true, widthDp = 411, heightDp = 880)
@Preview(
    name = "Extensions Management - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 880,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ExtensionManagementPreview() {
    AperireTheme {
        ExtensionManagementContent(
            state = sampleExtensionManagementState(),
            onBack = {},
            onOpenExtensionDetail = {},
            onToggleSelection = {},
            onToggleSelectAll = {},
            onClearSelection = {},
            onToggleSelectionActive = {},
            onRequestBatchUninstall = {},
            onRequestAddRepo = {},
            onRequestRemoveRepo = {},
            onRefreshCatalogs = {},
            onRequestInstall = {},
            onRequestUpdate = {},
        )
    }
}

@Preview(name = "Extensions Selection - Light", showBackground = true, widthDp = 411, heightDp = 880)
@Preview(
    name = "Extensions Selection - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 880,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ExtensionManagementSelectionPreview() {
    AperireTheme {
        ExtensionManagementContent(
            state = sampleExtensionManagementState(selectedIds = setOf("jp.kakuyomu")),
            onBack = {},
            onOpenExtensionDetail = {},
            onToggleSelection = {},
            onToggleSelectAll = {},
            onClearSelection = {},
            onToggleSelectionActive = {},
            onRequestBatchUninstall = {},
            onRequestAddRepo = {},
            onRequestRemoveRepo = {},
            onRefreshCatalogs = {},
            onRequestInstall = {},
            onRequestUpdate = {},
        )
    }
}

// endregion
