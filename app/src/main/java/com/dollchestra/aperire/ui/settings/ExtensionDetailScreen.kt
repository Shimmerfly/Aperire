package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.copyTextToClipboard
import com.dollchestra.aperire.ui.components.hasSystemClipboardOverlay
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.repo.InstalledExtensionRecord
import com.dollchestra.aperire.data.extension.repo.computeAddedDomains
import com.dollchestra.aperire.data.extension.repo.isRemoteUpdateAvailable
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.FilterOption
import com.dollchestra.aperire.domain.extension.SemanticIcon
import com.dollchestra.aperire.domain.extension.SettingFieldSpec
import com.dollchestra.aperire.domain.extension.SettingGroupSpec
import com.dollchestra.aperire.domain.extension.SettingSelectStyle
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.listSections
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.discover.CompactMetaPill
import com.dollchestra.aperire.ui.discover.ExtensionAvatar
import com.dollchestra.aperire.ui.discover.clearWebViewCookiesForDomains
import com.dollchestra.aperire.ui.discover.openExternalBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// region 1. State & ViewModel

sealed interface ActiveSettingDialog {
    data class TextEdit(val spec: SettingFieldSpec.Text, val current: String) : ActiveSettingDialog
    data class SecretEdit(val spec: SettingFieldSpec.Secret, val current: String) : ActiveSettingDialog
    data class NumberEdit(val spec: SettingFieldSpec.Number, val current: String) : ActiveSettingDialog
    data class ColorEdit(val spec: SettingFieldSpec.Color, val currentHex: String) : ActiveSettingDialog
    data class FormEdit(val spec: SettingFieldSpec.Form, val currentValues: Map<String, String>) : ActiveSettingDialog
}

@Immutable
data class ExtensionDetailUiState(
    val record: InstalledExtensionRecord? = null,
    val supportsAuth: Boolean = false,
    val authStatus: ExtensionAuthStatus? = null,
    val settingSpecs: List<SettingFieldSpec> = emptyList(),
    val settingGroups: List<SettingGroupSpec> = emptyList(),
    val storedSettings: Map<String, String> = emptyMap(),
    val pendingUpdate: ExtensionManifest? = null,
    val pendingUpdateAddedDomains: List<String> = emptyList(),
    val isUpdating: Boolean = false,
    val isBusy: Boolean = false,
) {
    val hasCustomSettings: Boolean
        get() = hasCustomExtensionSettings(settingSpecs, storedSettings)
}

class ExtensionDetailViewModel(
    application: Application,
    private val extensionId: String,
) : AndroidViewModel(application) {

    private val extensionRepository = AppDataRegistry.extensionRepositoryManager(application)

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<ExtensionDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.installedExtensions.collect { records ->
                val record = records.firstOrNull { it.manifest.id == extensionId }
                val stored = if (record != null) extensionRepository.getExtensionSettings(extensionId) else emptyMap()
                _uiState.update { it.copy(record = record, storedSettings = stored) }
                if (record != null) {
                    refreshCapabilities(revalidateAuth = true)
                }
            }
        }
        viewModelScope.launch {
            extensionRepository.authStatuses.collect { statuses ->
                _uiState.update { current ->
                    current.copy(authStatus = statuses[extensionId])
                }
            }
        }
        viewModelScope.launch { checkPendingUpdate() }
    }

    private fun buildInitialState(): ExtensionDetailUiState {
        val record = extensionRepository.listInstalledExtensions()
            .firstOrNull { it.manifest.id == extensionId }
        val cachedCaps = extensionRepository.cachedCapabilities(extensionId)
        val stored = if (record != null) extensionRepository.getExtensionSettings(extensionId) else emptyMap()
        return ExtensionDetailUiState(
            record = record,
            supportsAuth = cachedCaps?.auth != null,
            authStatus = extensionRepository.cachedAuthStatus(extensionId),
            settingSpecs = cachedCaps?.settings.orEmpty(),
            settingGroups = cachedCaps?.settingGroups.orEmpty(),
            storedSettings = stored,
        )
    }

    fun revalidateAuthIfNeeded() {
        val record = _uiState.value.record ?: return
        if (!record.enabled) return
        viewModelScope.launch {
            val caps = extensionRepository.cachedCapabilities(extensionId)
                ?: runCatching { extensionRepository.getCapabilities(extensionId) }.getOrNull()
            if (caps?.auth == null) return@launch
            extensionRepository.revalidateAuthStatus(extensionId)
        }
    }

    private fun refreshCapabilities(revalidateAuth: Boolean = false) {
        viewModelScope.launch {
            val caps = runCatching { extensionRepository.getCapabilities(extensionId) }.getOrNull()
            val supportsAuth = caps?.auth != null
            val stored = extensionRepository.getExtensionSettings(extensionId)
            _uiState.update {
                it.copy(
                    supportsAuth = supportsAuth,
                    authStatus = if (supportsAuth) extensionRepository.cachedAuthStatus(extensionId) else null,
                    settingSpecs = caps?.settings.orEmpty(),
                    settingGroups = caps?.settingGroups.orEmpty(),
                    storedSettings = stored,
                )
            }
            if (revalidateAuth && supportsAuth && _uiState.value.record?.enabled == true) {
                extensionRepository.revalidateAuthStatus(extensionId)
            }
        }
    }

    suspend fun setEnabled(enabled: Boolean): Result<Unit> = runCatchingCancellable {
        extensionRepository.setExtensionEnabled(extensionId, enabled)
    }

    suspend fun commitSetting(spec: SettingFieldSpec, rawValue: String?): Result<Unit> {
        val targetStored = normalizeSettingUpdate(spec, rawValue)
        val prevStored = _uiState.value.storedSettings[spec.key]
        if (prevStored == targetStored) return Result.success(Unit)
        return commitSettingsBatch(mapOf(spec.key to targetStored))
    }

    suspend fun commitSettingsBatch(updates: Map<String, String?>): Result<Unit> {
        val current = _uiState.value.storedSettings
        val changed = updates.filter { (key, value) -> current[key] != value }
        if (changed.isEmpty()) return Result.success(Unit)
        return runCatchingCancellable {
            extensionRepository.updateExtensionSettings(extensionId, changed)
            val latest = extensionRepository.getExtensionSettings(extensionId)
            _uiState.update { it.copy(storedSettings = latest) }
            refreshCapabilities()
        }
    }

    suspend fun resetAllSettings(): Result<Unit> {
        val keys = collectPersistableSettingKeys(_uiState.value.settingSpecs)
        val clearMap = keys.associateWith { null as String? }
        if (clearMap.isEmpty()) return Result.success(Unit)
        return runCatchingCancellable {
            extensionRepository.updateExtensionSettings(extensionId, clearMap)
            _uiState.update { it.copy(storedSettings = emptyMap()) }
            refreshCapabilities()
        }
    }

    fun signOut() {
        viewModelScope.launch {
            val domains = extensionRepository.cachedCapabilities(extensionId)?.auth?.cookieDomains.orEmpty()
            withContext(Dispatchers.IO) {
                extensionRepository.clearCookies(extensionId)
            }
            if (domains.isNotEmpty()) {
                clearWebViewCookiesForDomains(domains)
            }
        }
    }

    suspend fun installUpdate(): Result<Unit> {
        val record = _uiState.value.record ?: return Result.success(Unit)
        val remote = _uiState.value.pendingUpdate ?: return Result.success(Unit)
        _uiState.update { it.copy(isUpdating = true) }
        return try {
            runCatchingCancellable {
                extensionRepository.installOrUpdateExtension(record.sourceRepoUrl, remote)
                _uiState.update { it.copy(pendingUpdate = null, pendingUpdateAddedDomains = emptyList()) }
            }
        } finally {
            _uiState.update { it.copy(isUpdating = false) }
        }
    }

    suspend fun uninstall(): Result<Unit> {
        _uiState.update { it.copy(isBusy = true) }
        return try {
            runCatchingCancellable { extensionRepository.uninstallExtension(extensionId) }
        } finally {
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    private suspend fun checkPendingUpdate() {
        val record = extensionRepository.listInstalledExtensions()
            .firstOrNull { it.manifest.id == extensionId } ?: return
        if (record.sourceRepoUrl.isBlank()) return
        val catalog = runCatching { extensionRepository.fetchRepositoryCatalog(record.sourceRepoUrl) }.getOrNull()
            ?: return
        val remote = catalog.extensions.firstOrNull { it.id == extensionId } ?: return
        if (isRemoteUpdateAvailable(remote, record.manifest)) {
            val added = computeAddedDomains(record.manifest.domains, remote.domains)
            _uiState.update {
                it.copy(pendingUpdate = remote, pendingUpdateAddedDomains = added)
            }
        }
    }

    companion object {
        fun provideFactory(
            application: Application,
            extensionId: String,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ExtensionDetailViewModel(application, extensionId) as T
        }
    }
}

// endregion

// region 2. Screen Wiring

@Composable
fun ExtensionDetailScreen(
    viewModel: ExtensionDetailViewModel,
    onBack: () -> Unit,
    onOpenExtensionLogin: (extensionId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var activeDialog by remember { mutableStateOf<ActiveSettingDialog?>(null) }
    var showAllowedDomainsSheet by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showUninstallConfirm by remember { mutableStateOf(false) }
    var pendingUpdateApproval by remember { mutableStateOf<PendingInstallApproval?>(null) }

    LifecycleResumeEffect(viewModel) {
        viewModel.revalidateAuthIfNeeded()
        onPauseOrDispose {}
    }

    fun showSnackbar(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    fun copyToClipboard(text: String, showFeedbackToast: Boolean = false) {
        if (showFeedbackToast) {
            context.copyTextToClipboard(
                label = "extension_info",
                text = text,
                toastRes = R.string.extensions_detail_copied,
            )
        } else {
            context.copyTextToClipboard(
                label = "extension_info",
                text = text,
                toastMessage = null,
            )
        }
    }

    fun executeUpdate() {
        val name = state.record?.manifest?.name.orEmpty()
        coroutineScope.launch {
            viewModel.installUpdate()
                .onSuccess { showSnackbar(currentResources.getString(R.string.extensions_management_updated_toast, name)) }
                .onFailure { err ->
                    val reason = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: currentResources.getString(R.string.discover_error_network)
                    showSnackbar(currentResources.getString(R.string.extensions_management_action_failed, reason))
                }
        }
    }

    ExtensionDetailContent(
        state = state,
        onBack = onBack,
        onEnabledChange = { next ->
            coroutineScope.launch { viewModel.setEnabled(next) }
        },
        onOpenLogin = {
            state.record?.manifest?.id?.let(onOpenExtensionLogin)
        },
        onSignOut = {
            viewModel.signOut()
            showSnackbar(currentResources.getString(R.string.discover_account_signed_out))
        },
        onRequestUpdate = {
            val record = state.record ?: return@ExtensionDetailContent
            val remote = state.pendingUpdate ?: return@ExtensionDetailContent
            if (state.pendingUpdateAddedDomains.isNotEmpty()) {
                pendingUpdateApproval = PendingInstallApproval(
                    repoUrl = record.sourceRepoUrl,
                    repoLabel = repoDisplayHost(record.sourceRepoUrl),
                    manifest = remote,
                    isUpdate = true,
                    newlyAddedDomains = state.pendingUpdateAddedDomains,
                )
            } else {
                executeUpdate()
            }
        },
        onOpenHomepage = { url -> openExternalBrowser(context, url) },
        onShowAllowedDomains = { showAllowedDomainsSheet = true },
        onCommitSetting = { spec, value ->
            coroutineScope.launch {
                viewModel.commitSetting(spec, value)
                    .onFailure { err ->
                        val reason = err.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: currentResources.getString(R.string.discover_error_network)
                        showSnackbar(currentResources.getString(R.string.extensions_management_action_failed, reason))
                    }
            }
        },
        onOpenSettingDialog = { activeDialog = it },
        onCopyInfo = { text ->
            copyToClipboard(text)
            if (!hasSystemClipboardOverlay()) {
                showSnackbar(currentResources.getString(R.string.extensions_detail_copied))
            }
        },
        onRequestResetSettings = { showResetConfirm = true },
        onRequestUninstall = { showUninstallConfirm = true },
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )

    if (showAllowedDomainsSheet) {
        val domains = state.record?.manifest?.domains.orEmpty()
        if (domains.size > 1) {
            ExtensionAllowedDomainsSheet(
                domains = domains,
                onCopyDomain = { domain -> copyToClipboard(domain, showFeedbackToast = true) },
                onDismiss = { showAllowedDomainsSheet = false },
            )
        } else {
            showAllowedDomainsSheet = false
        }
    }

    activeDialog?.let { dialog ->
        ExtensionSettingEditDialog(
            dialog = dialog,
            onDismiss = { activeDialog = null },
            onConfirm = { spec, value ->
                activeDialog = null
                coroutineScope.launch { viewModel.commitSetting(spec, value) }
            },
            onConfirmBatch = { updates ->
                activeDialog = null
                coroutineScope.launch { viewModel.commitSettingsBatch(updates) }
            },
        )
    }

    if (showResetConfirm) {
        AperireConfirmDialog(
            title = stringResource(R.string.extensions_detail_reset_title),
            message = stringResource(R.string.extensions_detail_reset_desc),
            icon = AperireIcons.RestartAlt,
            confirmText = stringResource(R.string.discover_extension_preferences_reset),
            onDismiss = { showResetConfirm = false },
            onConfirm = {
                showResetConfirm = false
                coroutineScope.launch {
                    viewModel.resetAllSettings().onSuccess {
                        showSnackbar(currentResources.getString(R.string.extensions_detail_reset_done))
                    }
                }
            },
        )
    }

    if (showUninstallConfirm) {
        val manifest = state.record?.manifest
        if (manifest != null) {
            AperireConfirmDialog(
                title = stringResource(R.string.extensions_management_uninstall_dialog_title, manifest.name),
                message = stringResource(R.string.extensions_management_uninstall_dialog_desc),
                icon = AperireIcons.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.extensions_management_uninstall_dialog_confirm),
                onDismiss = { showUninstallConfirm = false },
                onConfirm = {
                    showUninstallConfirm = false
                    coroutineScope.launch {
                        viewModel.uninstall().onSuccess { onBack() }
                    }
                },
            )
        }
    }

    pendingUpdateApproval?.let { approval ->
        InstallApprovalDialog(
            approval = approval,
            onDismiss = { pendingUpdateApproval = null },
            onConfirm = {
                pendingUpdateApproval = null
                executeUpdate()
            },
        )
    }
}

// endregion

// region 3. Presentation Layout & Hero

@Composable
fun ExtensionDetailContent(
    state: ExtensionDetailUiState,
    onBack: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onOpenLogin: () -> Unit,
    onSignOut: () -> Unit,
    onRequestUpdate: () -> Unit,
    onOpenHomepage: (String) -> Unit,
    onShowAllowedDomains: () -> Unit,
    onCommitSetting: (SettingFieldSpec, String?) -> Unit,
    onOpenSettingDialog: (ActiveSettingDialog) -> Unit,
    onCopyInfo: (String) -> Unit,
    onRequestResetSettings: () -> Unit,
    onRequestUninstall: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val record = state.record
    val knownGroupIds = remember(state.settingGroups) {
        state.settingGroups.mapTo(HashSet()) { it.id }
    }
    val ungroupedSpecs = remember(state.settingSpecs, knownGroupIds) {
        state.settingSpecs.filter { it.group == null || it.group !in knownGroupIds }
    }

    AperireScaffold(
        title = "",
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            if (state.hasCustomSettings) {
                IconButton(onClick = onRequestResetSettings) {
                    Icon(
                        imageVector = AperireIcons.RestartAlt,
                        contentDescription = stringResource(R.string.discover_extension_preferences_reset),
                    )
                }
            }
            if (record != null) {
                IconButton(
                    onClick = onRequestUninstall,
                    enabled = !state.isBusy,
                ) {
                    Icon(
                        imageVector = AperireIcons.Delete,
                        contentDescription = stringResource(R.string.extensions_management_uninstall),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        if (record == null) return@AperireScaffold
        val manifest = record.manifest
        val isSignedIn = state.supportsAuth && state.authStatus?.isLoggedIn == true
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "extension_hero") {
                ExtensionDetailHero(
                    record = record,
                    showSignInAction = state.supportsAuth && state.authStatus?.isLoggedIn == false && record.enabled,
                    pendingUpdate = state.pendingUpdate,
                    isUpdating = state.isUpdating,
                    onOpenLogin = onOpenLogin,
                    onRequestUpdate = onRequestUpdate,
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            listSections(settings = true) {
                section(
                    keyPrefix = "ext_general",
                    titleRes = R.string.extensions_detail_section_general,
                ) {
                    listGroup {
                        conditionalItem(
                            key = "signed_in_account",
                            visible = isSignedIn && record.enabled,
                        ) {
                            ExtensionAccountRow(
                                displayName = state.authStatus?.displayName,
                                onManageAccount = onOpenLogin,
                                onSignOut = onSignOut,
                            )
                        }
                        item(key = "enable_extension") {
                            AperireSwitchItem(
                                title = stringResource(R.string.extensions_detail_enable_title),
                                subtitle = stringResource(R.string.extensions_detail_enable_desc),
                                icon = AperireIcons.PowerSettingsNew,
                                checked = record.enabled,
                                onCheckedChange = onEnabledChange,
                            )
                        }
                        if (manifest.domains.isNotEmpty()) {
                            item(key = "domains_info") {
                                if (manifest.domains.size == 1) {
                                    ExtensionMetadataRow(
                                        title = stringResource(R.string.extensions_detail_domains_title),
                                        subtitle = manifest.domains.first(),
                                        icon = AperireIcons.Policy,
                                    )
                                } else {
                                    AperireNavigationItem(
                                        title = stringResource(R.string.extensions_detail_domains_title),
                                        subtitle = pluralStringResource(
                                            R.plurals.extensions_detail_domains_summary,
                                            manifest.domains.size,
                                            manifest.domains.first(),
                                            manifest.domains.size,
                                        ),
                                        icon = AperireIcons.Policy,
                                        onClick = onShowAllowedDomains,
                                    )
                                }
                            }
                        }
                        if (record.sourceRepoUrl.isNotBlank()) {
                            item(key = "repo_info") {
                                ExtensionMetadataRow(
                                    title = stringResource(R.string.extensions_detail_source_title),
                                    subtitle = repoDisplayHost(record.sourceRepoUrl),
                                    icon = AperireIcons.Inventory2,
                                )
                            }
                        }
                        manifest.homepageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                            item(key = "homepage_link") {
                                AperireNavigationItem(
                                    title = stringResource(R.string.extensions_detail_homepage_title),
                                    subtitle = url,
                                    icon = AperireIcons.Home,
                                    trailingIcon = AperireIcons.OpenInNew,
                                    onClick = { onOpenHomepage(url) },
                                )
                            }
                        }
                    }
                }

                if (ungroupedSpecs.isNotEmpty()) {
                    section(
                        keyPrefix = "ext_prefs_ungrouped",
                        titleRes = R.string.extensions_detail_section_preferences,
                    ) {
                        listGroup {
                            extensionSettingItems(
                                specs = ungroupedSpecs,
                                values = state.storedSettings,
                                enabled = record.enabled,
                                onCommitValue = onCommitSetting,
                                onOpenDialog = onOpenSettingDialog,
                                onCopyInfo = onCopyInfo,
                            )
                        }
                    }
                }

                state.settingGroups.forEach { group ->
                    val groupSpecs = state.settingSpecs.filter { it.group == group.id }
                    if (groupSpecs.isEmpty()) return@forEach
                    section(
                        keyPrefix = "ext_group_${group.id}",
                        title = group.label,
                    ) {
                        val groupDescription = group.description
                        if (!groupDescription.isNullOrBlank()) {
                            block(key = "desc_${group.id}") {
                                Text(
                                    text = groupDescription,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                            }
                        }
                        listGroup {
                            extensionSettingItems(
                                specs = groupSpecs,
                                values = state.storedSettings,
                                enabled = record.enabled,
                                onCommitValue = onCommitSetting,
                                onOpenDialog = onOpenSettingDialog,
                                onCopyInfo = onCopyInfo,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionDetailHero(
    record: InstalledExtensionRecord,
    showSignInAction: Boolean,
    pendingUpdate: ExtensionManifest?,
    isUpdating: Boolean,
    onOpenLogin: () -> Unit,
    onRequestUpdate: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val manifest = record.manifest

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        ExtensionAvatar(
            name = manifest.name,
            iconDataUri = record.iconDataUri,
            size = 76.dp,
            cornerRadius = 22.dp,
            dimmed = !record.enabled,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = manifest.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
            if (!record.enabled) {
                CompactMetaPill(
                    text = stringResource(R.string.extensions_management_disabled_badge),
                    containerColor = colors.surfaceContainerHighest,
                    contentColor = colors.onSurfaceVariant,
                )
            }
        }
        if (manifest.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = manifest.description,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (showSignInAction || pendingUpdate != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showSignInAction) {
                    Button(onClick = onOpenLogin, shape = PillShape) {
                        Icon(
                            imageVector = AperireIcons.Login,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.discover_account_sign_in),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (pendingUpdate != null) {
                    FilledTonalButton(
                        onClick = onRequestUpdate,
                        enabled = !isUpdating,
                        shape = PillShape,
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(
                                imageVector = AperireIcons.Upgrade,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.extensions_detail_update_to, pendingUpdate.version),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionAccountRow(
    displayName: String?,
    onManageAccount: () -> Unit,
    onSignOut: () -> Unit,
) {
    val title = displayName?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.discover_account_signed_in)
    AperireListItem(
        selected = false,
        onClick = onManageAccount,
        leadingContent = {
            ExtensionSettingLeadingIcon(icon = AperireIcons.Person)
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            TextButton(
                onClick = onSignOut,
                shape = PillShape,
            ) {
                Text(
                    text = stringResource(R.string.discover_account_sign_out),
                    fontWeight = FontWeight.Medium,
                )
            }
        },
    )
}

@Composable
private fun ExtensionMetadataRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    val colors = MaterialTheme.colorScheme
    AperireListItem(
        selected = false,
        onClick = null,
        leadingContent = {
            ExtensionSettingLeadingIcon(
                icon = icon,
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}

@Composable
private fun ExtensionAllowedDomainsSheet(
    domains: List<String>,
    onCopyDomain: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val uniqueDomains = remember(domains) { domains.distinct() }
    var copiedDomain by remember { mutableStateOf<String?>(null) }

    AperireModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
            ) {
                Text(
                    text = stringResource(R.string.extensions_detail_domains_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(R.string.extensions_detail_domains_sheet_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    uniqueDomains.forEach { domain ->
                        item(key = domain) {
                            val isCopied = copiedDomain == domain
                            AperireListItem(
                                selected = false,
                                onClick = {
                                    onCopyDomain(domain)
                                    copiedDomain = domain
                                },
                                leadingContent = {
                                    ExtensionSettingLeadingIcon(
                                        icon = AperireIcons.Policy,
                                    )
                                },
                                content = {
                                    Text(
                                        text = domain,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = if (isCopied) AperireIcons.Check else AperireIcons.ContentCopy,
                                        contentDescription = if (isCopied) {
                                            stringResource(R.string.extensions_detail_copied)
                                        } else {
                                            null
                                        },
                                        tint = if (isCopied) colors.primary else colors.outline,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

// endregion

// region 4. Previews

private fun sampleExtensionDetailState(): ExtensionDetailUiState {
    val manifest = ExtensionManifest(
        id = "jp.kakuyomu",
        name = "カクヨム",
        version = "1.0.2",
        lang = "ja",
        domains = listOf("kakuyomu.jp"),
        description = "KADOKAWA Web小説サイト「カクヨム」のランキング・検索・作者ページ・フォロー中作品に対応。",
        homepageUrl = "https://kakuyomu.jp",
    )
    return ExtensionDetailUiState(
        record = InstalledExtensionRecord(
            manifest = manifest,
            sourceRepoUrl = "https://extensions.aperire.dev/manifest.json",
            enabled = true,
        ),
        supportsAuth = true,
        authStatus = ExtensionAuthStatus(isLoggedIn = true, displayName = "oren"),
        pendingUpdate = manifest.copy(version = "1.1.0"),
        settingGroups = listOf(
            SettingGroupSpec(id = "content", label = "Content & Display"),
            SettingGroupSpec(
                id = "network",
                label = "Network & Auth",
                description = "Optional parameters sent with source API requests",
            ),
        ),
        settingSpecs = listOf(
            SettingFieldSpec.Toggle(
                key = "include_mature",
                label = "Include mature works",
                description = "Show age-restricted titles in rankings and search",
                defaultValue = false,
                group = "content",
                icon = SemanticIcon.Visibility,
            ),
            SettingFieldSpec.Select(
                key = "edition",
                label = "Edition",
                style = SettingSelectStyle.Segmented,
                options = listOf(
                    FilterOption("main", "Standard"),
                    FilterOption("nocturne", "Nocturne"),
                    FilterOption("moonlight", "Moonlight"),
                ),
                defaultValue = "main",
                group = "content",
            ),
            SettingFieldSpec.Select(
                key = "sort_default",
                label = "Default ranking period",
                style = SettingSelectStyle.Dropdown,
                options = listOf(
                    FilterOption("daily", "Daily"),
                    FilterOption("weekly", "Weekly"),
                    FilterOption("monthly", "Monthly"),
                ),
                defaultValue = "daily",
                group = "content",
                icon = SemanticIcon.Schedule,
            ),
            SettingFieldSpec.MultiSelect(
                key = "muted_tags",
                label = "Muted genres",
                description = "Hide works tagged with these genres in feeds",
                options = listOf(
                    FilterOption("isekai", "Isekai"),
                    FilterOption("romance", "Romance"),
                    FilterOption("horror", "Horror"),
                    FilterOption("essay", "Essay"),
                ),
                defaultValues = listOf("horror"),
                group = "content",
            ),
            SettingFieldSpec.Slider(
                key = "page_size",
                label = "Items per page",
                defaultValue = 20.0,
                min = 10.0,
                max = 100.0,
                step = 10.0,
                unit = "items",
                group = "network",
            ),
            SettingFieldSpec.Secret(
                key = "api_token",
                label = "API Token",
                description = "Encrypted with Android Keystore",
                group = "network",
                icon = SemanticIcon.Lock,
            ),
            SettingFieldSpec.Text(
                key = "accept_lang",
                label = "Accept-Language",
                placeholder = "ja,zh-CN;q=0.8",
                defaultValue = "ja",
                group = "network",
                icon = SemanticIcon.Translate,
            ),
            SettingFieldSpec.Color(
                key = "accent_badge",
                label = "Highlight tint",
                defaultValue = "#6750A4",
                group = "network",
                icon = SemanticIcon.Palette,
            ),
            SettingFieldSpec.Info(
                key = "rate_limit",
                label = "Request throttle",
                value = "2 req/s",
                copyable = true,
                group = "network",
                icon = SemanticIcon.Policy,
            ),
        ),
        storedSettings = mapOf(
            "include_mature" to "true",
            "edition" to "nocturne",
            "page_size" to "40",
            "api_token" to "tok_live_9876543210",
            "accent_badge" to "#3B82F6",
        ),
    )
}

@Preview(name = "Extension Detail - Light", showBackground = true, widthDp = 411, heightDp = 1700)
@Preview(
    name = "Extension Detail - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 1700,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ExtensionDetailPreview() {
    AperireTheme {
        ExtensionDetailContent(
            state = sampleExtensionDetailState(),
            onBack = {},
            onEnabledChange = {},
            onOpenLogin = {},
            onSignOut = {},
            onRequestUpdate = {},
            onOpenHomepage = {},
            onShowAllowedDomains = {},
            onCommitSetting = { _, _ -> },
            onOpenSettingDialog = {},
            onCopyInfo = {},
            onRequestResetSettings = {},
            onRequestUninstall = {},
        )
    }
}

// endregion
