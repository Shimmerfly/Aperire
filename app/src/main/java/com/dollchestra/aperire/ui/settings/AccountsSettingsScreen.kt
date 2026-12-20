package com.dollchestra.aperire.ui.settings

import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.system.AutoSyncInterval
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.UserProfile
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.domain.system.WebDavProtocol
import com.dollchestra.aperire.domain.system.toDataScopeOptions
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSwitch
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveUserAvatar
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity

// region 1. 入口与交互契约

private object AccountsDefaults {
    val SectionSpacing = 16.dp
    val SectionHeaderBottomPadding = 6.dp
    val AvatarHeroSize = 92.dp
    val ServiceIconSize = 18.dp
    val BadgeIndicatorSize = 14.dp
    val ButtonSpinnerSize = 16.dp
    val ProtocolDividerHeight = 20.dp
}

private enum class AccountsModal {
    None,
    AvatarActions,
    UploadScope,
    RestoreScope,
    AutoSyncScope,
}

sealed interface AccountsAction {
    data class UpdateCustomAvatar(val uri: Uri) : AccountsAction
    data object ClearCustomAvatar : AccountsAction
    data class SelectCloudService(val service: CloudServiceType) : AccountsAction
    data class SelectWebDavProtocol(val protocol: WebDavProtocol) : AccountsAction
    data class UpdateServerUrl(val url: String) : AccountsAction
    data class UpdateUsername(val username: String) : AccountsAction
    data class UpdatePassword(val password: String) : AccountsAction
    data class UpdateRootDir(val dir: String) : AccountsAction
    data object TestConnection : AccountsAction
    data object SaveConfig : AccountsAction
    data object ClearConfig : AccountsAction
    data class SelectS3Protocol(val protocol: WebDavProtocol) : AccountsAction
    data class UpdateS3Endpoint(val endpoint: String) : AccountsAction
    data class UpdateS3Region(val region: String) : AccountsAction
    data class UpdateS3Bucket(val bucket: String) : AccountsAction
    data class UpdateS3AccessKey(val accessKeyId: String) : AccountsAction
    data class UpdateS3SecretKey(val secretAccessKey: String) : AccountsAction
    data class UpdateS3RootDir(val dir: String) : AccountsAction
    data class ToggleS3PathStyle(val pathStyle: Boolean) : AccountsAction
    data object TestS3Connection : AccountsAction
    data object SaveS3Config : AccountsAction
    data object ClearS3Config : AccountsAction
    data object SignInGoogle : AccountsAction
    data object SignOutGoogle : AccountsAction
    data object SignInOneDrive : AccountsAction
    data object SignOutOneDrive : AccountsAction
    data class UpdateSyncScope(val scope: DataScopeOptions) : AccountsAction
    data class ToggleAutoSyncEnabled(val enabled: Boolean) : AccountsAction
    data class UpdateAutoSyncScope(val scope: DataScopeOptions) : AccountsAction
    data class ToggleAutoSyncOnAppStart(val enabled: Boolean) : AccountsAction
    data class ToggleAutoSyncOnExitReader(val enabled: Boolean) : AccountsAction
    data class ToggleAutoSyncWifiOnly(val enabled: Boolean) : AccountsAction
    data class UpdateAutoSyncInterval(val interval: AutoSyncInterval) : AccountsAction
    data object UploadSnapshot : AccountsAction
    data object SyncSnapshot : AccountsAction
    data object NavigateBack : AccountsAction
}

@Composable
fun AccountsSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountsSettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val snackbarHostState = remember { SnackbarHostState() }

    LifecycleResumeEffect(viewModel) {
        viewModel.onHostResumed()
        onPauseOrDispose {}
    }

    LaunchedEffect(uiState.pendingGoogleAuthScopes) {
        val scopes = uiState.pendingGoogleAuthScopes ?: return@LaunchedEffect
        val activity = context.findActivity()
        if (activity == null) {
            viewModel.consumePendingGoogleAuthScopes()
            viewModel.reportGoogleSignInUnavailable()
        } else {
            viewModel.authorizeGoogleScopes(activity, scopes)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AccountsUiEvent.ShowSnackbar -> {
                    val text = if (event.arg != null) {
                        currentResources.getString(event.messageRes, event.arg)
                    } else {
                        currentResources.getString(event.messageRes)
                    }
                    snackbarHostState.showSnackbar(text)
                }
            }
        }
    }

    AccountsSettingsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onAction = { action ->
            when (action) {
                AccountsAction.NavigateBack -> onBack()
                is AccountsAction.UpdateCustomAvatar -> viewModel.updateCustomAvatar(action.uri)
                AccountsAction.ClearCustomAvatar -> viewModel.clearCustomAvatar()
                is AccountsAction.SelectCloudService -> viewModel.onSelectCloudService(action.service)
                is AccountsAction.SelectWebDavProtocol -> viewModel.onWebDavProtocolChange(action.protocol)
                is AccountsAction.UpdateServerUrl -> viewModel.onServerUrlChange(action.url)
                is AccountsAction.UpdateUsername -> viewModel.onUsernameChange(action.username)
                is AccountsAction.UpdatePassword -> viewModel.onPasswordChange(action.password)
                is AccountsAction.UpdateRootDir -> viewModel.onRootDirChange(action.dir)
                AccountsAction.TestConnection -> viewModel.testConnection()
                AccountsAction.SaveConfig -> viewModel.saveConfig()
                AccountsAction.ClearConfig -> viewModel.clearConfig()
                is AccountsAction.SelectS3Protocol -> viewModel.onS3ProtocolChange(action.protocol)
                is AccountsAction.UpdateS3Endpoint -> viewModel.onS3EndpointChange(action.endpoint)
                is AccountsAction.UpdateS3Region -> viewModel.onS3RegionChange(action.region)
                is AccountsAction.UpdateS3Bucket -> viewModel.onS3BucketChange(action.bucket)
                is AccountsAction.UpdateS3AccessKey -> viewModel.onS3AccessKeyChange(action.accessKeyId)
                is AccountsAction.UpdateS3SecretKey -> viewModel.onS3SecretKeyChange(action.secretAccessKey)
                is AccountsAction.UpdateS3RootDir -> viewModel.onS3RootDirChange(action.dir)
                is AccountsAction.ToggleS3PathStyle -> viewModel.onS3PathStyleChange(action.pathStyle)
                AccountsAction.TestS3Connection -> viewModel.testS3Connection()
                AccountsAction.SaveS3Config -> viewModel.saveS3Config()
                AccountsAction.ClearS3Config -> viewModel.clearS3Config()
                AccountsAction.SignInGoogle -> {
                    val activity = context.findActivity()
                    if (activity == null) {
                        viewModel.reportGoogleSignInUnavailable()
                    } else {
                        viewModel.signInGoogle(activity)
                    }
                }
                AccountsAction.SignOutGoogle -> viewModel.signOutGoogle()
                AccountsAction.SignInOneDrive -> {
                    val activity = context.findActivity()
                    if (activity == null) {
                        viewModel.reportOneDriveSignInUnavailable()
                    } else {
                        viewModel.signInOneDrive(activity)
                    }
                }
                AccountsAction.SignOutOneDrive -> viewModel.signOutOneDrive()
                is AccountsAction.UpdateSyncScope -> viewModel.updateSyncScope(action.scope)
                is AccountsAction.ToggleAutoSyncEnabled -> viewModel.setAutoSyncEnabled(action.enabled)
                is AccountsAction.UpdateAutoSyncScope -> viewModel.updateAutoSyncScope(action.scope)
                is AccountsAction.ToggleAutoSyncOnAppStart -> viewModel.setAutoSyncOnAppStart(action.enabled)
                is AccountsAction.ToggleAutoSyncOnExitReader -> viewModel.setAutoSyncOnExitReader(action.enabled)
                is AccountsAction.ToggleAutoSyncWifiOnly -> viewModel.setAutoSyncWifiOnly(action.enabled)
                is AccountsAction.UpdateAutoSyncInterval -> viewModel.setAutoSyncInterval(action.interval)
                AccountsAction.UploadSnapshot -> viewModel.uploadSnapshot()
                AccountsAction.SyncSnapshot -> viewModel.syncSnapshot()
            }
        }
    )
}

@Composable
fun AccountsSettingsContent(
    uiState: AccountsUiState,
    onAction: (AccountsAction) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    var activeModal by remember { mutableStateOf(AccountsModal.None) }

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAction(AccountsAction.UpdateCustomAvatar(uri))
        }
    }
    val launchAvatarPicker = {
        avatarPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val isTaskIdle = uiState.taskState == AccountTaskState.Idle

    AperireScaffold(
        title = stringResource(R.string.accounts_title),
        collapsingTitle = true,
        onBack = { onAction(AccountsAction.NavigateBack) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "account_hero", contentType = "hero") {
                AccountProfileHero(
                    userProfile = uiState.userProfile,
                    taskState = uiState.taskState,
                    selectedService = uiState.selectedService,
                    currentServiceState = uiState.currentServiceState,
                    isCurrentServiceConfigured = uiState.isCurrentServiceConfigured,
                    lastSyncTime = uiState.lastSyncTime,
                    lastUploadTime = uiState.lastUploadTime,
                    onAvatarClick = {
                        if (!uiState.isUpdatingAvatar) {
                            if (uiState.userProfile.avatar.isCustom) {
                                activeModal = AccountsModal.AvatarActions
                            } else {
                                launchAvatarPicker()
                            }
                        }
                    },
                    modifier = Modifier.padding(bottom = AccountsDefaults.SectionSpacing)
                )
            }

            item(key = "service_type_selector", contentType = "service_selector") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(AccountsDefaults.SectionHeaderBottomPadding),
                    modifier = Modifier.padding(bottom = AccountsDefaults.SectionSpacing)
                ) {
                    SectionHeader(title = stringResource(R.string.accounts_section_services))
                    ButtonGroup(
                        items = CloudServiceType.entries,
                        selectedItem = uiState.selectedService,
                        onItemSelected = { onAction(AccountsAction.SelectCloudService(it)) },
                        variant = ButtonGroupVariant.Scrollable,
                        customIcon = { service ->
                            when (service) {
                                CloudServiceType.WebDAV -> {
                                    Icon(
                                        imageVector = AperireIcons.Cloud,
                                        contentDescription = null,
                                        modifier = Modifier.size(AccountsDefaults.ServiceIconSize)
                                    )
                                }
                                CloudServiceType.S3 -> {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_s3),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(AccountsDefaults.ServiceIconSize)
                                    )
                                }
                                CloudServiceType.GoogleDrive -> {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_google_drive),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(AccountsDefaults.ServiceIconSize)
                                    )
                                }
                                CloudServiceType.OneDrive -> {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_onedrive),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(AccountsDefaults.ServiceIconSize)
                                    )
                                }
                            }
                        },
                        itemLabel = { service ->
                            when (service) {
                                CloudServiceType.WebDAV -> stringResource(R.string.accounts_service_webdav)
                                CloudServiceType.S3 -> stringResource(R.string.accounts_service_s3)
                                CloudServiceType.GoogleDrive -> stringResource(R.string.accounts_service_google_drive)
                                CloudServiceType.OneDrive -> stringResource(R.string.accounts_service_onedrive)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "service_config_card", contentType = "config_card") {
                CloudServiceConfigurationCard(
                    selectedService = uiState.selectedService,
                    draftConfig = uiState.draftConfig,
                    draftWebDavProtocol = uiState.draftWebDavProtocol,
                    savedConfig = uiState.savedConfig,
                    draftS3Config = uiState.draftS3Config,
                    draftS3Protocol = uiState.draftS3Protocol,
                    savedS3Config = uiState.savedS3Config,
                    googleProfile = uiState.googleProfile,
                    oneDriveProfile = uiState.oneDriveProfile,
                    webDavError = (uiState.webDavState as? SyncServiceState.Error)?.message,
                    s3Error = (uiState.s3State as? SyncServiceState.Error)?.message,
                    googleDriveError = (uiState.googleDriveState as? SyncServiceState.Error)?.message,
                    oneDriveError = (uiState.oneDriveState as? SyncServiceState.Error)?.message,
                    taskState = uiState.taskState,
                    onWebDavProtocolChange = { onAction(AccountsAction.SelectWebDavProtocol(it)) },
                    onServerUrlChange = { onAction(AccountsAction.UpdateServerUrl(it)) },
                    onUsernameChange = { onAction(AccountsAction.UpdateUsername(it)) },
                    onPasswordChange = { onAction(AccountsAction.UpdatePassword(it)) },
                    onRootDirChange = { onAction(AccountsAction.UpdateRootDir(it)) },
                    onTestConnection = { onAction(AccountsAction.TestConnection) },
                    onSaveConfig = { onAction(AccountsAction.SaveConfig) },
                    onClearConfig = { onAction(AccountsAction.ClearConfig) },
                    onS3ProtocolChange = { onAction(AccountsAction.SelectS3Protocol(it)) },
                    onS3EndpointChange = { onAction(AccountsAction.UpdateS3Endpoint(it)) },
                    onS3RegionChange = { onAction(AccountsAction.UpdateS3Region(it)) },
                    onS3BucketChange = { onAction(AccountsAction.UpdateS3Bucket(it)) },
                    onS3AccessKeyChange = { onAction(AccountsAction.UpdateS3AccessKey(it)) },
                    onS3SecretKeyChange = { onAction(AccountsAction.UpdateS3SecretKey(it)) },
                    onS3RootDirChange = { onAction(AccountsAction.UpdateS3RootDir(it)) },
                    onS3PathStyleChange = { onAction(AccountsAction.ToggleS3PathStyle(it)) },
                    onTestS3Connection = { onAction(AccountsAction.TestS3Connection) },
                    onSaveS3Config = { onAction(AccountsAction.SaveS3Config) },
                    onClearS3Config = { onAction(AccountsAction.ClearS3Config) },
                    onSignInGoogle = { onAction(AccountsAction.SignInGoogle) },
                    onSignOutGoogle = { onAction(AccountsAction.SignOutGoogle) },
                    onSignInOneDrive = { onAction(AccountsAction.SignInOneDrive) },
                    onSignOutOneDrive = { onAction(AccountsAction.SignOutOneDrive) },
                    modifier = Modifier.padding(bottom = AccountsDefaults.SectionSpacing)
                )
            }

            item(key = "cloud_actions_header") {
                SectionHeader(
                    title = stringResource(R.string.accounts_section_actions),
                    modifier = Modifier.padding(bottom = AccountsDefaults.SectionHeaderBottomPadding)
                )
            }
            segmentedGroup(
                keyPrefix = "accounts_cloud_actions",
                bottomSpacing = AccountsDefaults.SectionSpacing
            ) {
                item(key = "cloud_action_upload") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_action_upload_title),
                        subtitle = stringResource(R.string.accounts_action_upload_desc),
                        icon = AperireIcons.CloudUpload,
                        enabled = isTaskIdle,
                        onClick = { activeModal = AccountsModal.UploadScope }
                    )
                }
                item(key = "cloud_action_sync") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_action_sync_title),
                        subtitle = stringResource(R.string.accounts_action_sync_desc),
                        icon = AperireIcons.CloudDownload,
                        enabled = isTaskIdle,
                        onClick = { activeModal = AccountsModal.RestoreScope }
                    )
                }
            }

            item(key = "auto_sync_header") {
                SectionHeader(
                    title = stringResource(R.string.accounts_auto_sync_title),
                    modifier = Modifier.padding(bottom = AccountsDefaults.SectionHeaderBottomPadding)
                )
            }
            segmentedGroup(
                keyPrefix = "accounts_auto_sync",
                bottomSpacing = AccountsDefaults.SectionSpacing
            ) {
                item(key = "auto_sync_enabled") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_switch),
                        subtitle = stringResource(R.string.accounts_auto_sync_switch_desc),
                        icon = AperireIcons.Sync,
                        checked = uiState.syncSettings.autoSyncEnabled,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncEnabled(it)) }
                    )
                }
                item(key = "auto_sync_scope") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_auto_sync_scope),
                        subtitle = formatDataScopeSummary(uiState.syncSettings.autoSyncScope),
                        icon = AperireIcons.Tune,
                        onClick = { activeModal = AccountsModal.AutoSyncScope }
                    )
                }
                item(key = "auto_sync_on_start") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_on_start),
                        subtitle = stringResource(R.string.accounts_auto_sync_on_start_desc),
                        icon = AperireIcons.CloudDownload,
                        checked = uiState.syncSettings.autoSyncOnAppStart,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncOnAppStart(it)) }
                    )
                }
                item(key = "auto_sync_on_exit") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_on_exit_reader),
                        subtitle = stringResource(R.string.accounts_auto_sync_on_exit_reader_desc),
                        icon = AperireIcons.CloudUpload,
                        checked = uiState.syncSettings.autoSyncOnExitReader,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncOnExitReader(it)) }
                    )
                }
                item(key = "auto_sync_wifi_only") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.accounts_auto_sync_wifi_only),
                        subtitle = stringResource(R.string.accounts_auto_sync_wifi_only_desc),
                        icon = AperireIcons.Wifi,
                        checked = uiState.syncSettings.autoSyncWifiOnly,
                        onCheckedChange = { onAction(AccountsAction.ToggleAutoSyncWifiOnly(it)) }
                    )
                }
                item(key = "auto_sync_interval") {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.accounts_auto_sync_interval),
                        selectedValue = uiState.syncSettings.autoSyncInterval,
                        options = AutoSyncInterval.entries,
                        onOptionSelected = { onAction(AccountsAction.UpdateAutoSyncInterval(it)) },
                        icon = AperireIcons.Schedule,
                        labelProvider = { it.label() }
                    )
                }
            }
        }
    }

    when (activeModal) {
        AccountsModal.None -> Unit
        AccountsModal.AvatarActions -> {
            AvatarActionsBottomSheet(
                hasGoogleAccount = uiState.googleProfile.isConfigured,
                hasOneDriveAccount = uiState.oneDriveProfile.isConfigured,
                onChoosePhoto = {
                    activeModal = AccountsModal.None
                    launchAvatarPicker()
                },
                onResetAvatar = {
                    activeModal = AccountsModal.None
                    onAction(AccountsAction.ClearCustomAvatar)
                },
                onDismissRequest = { activeModal = AccountsModal.None }
            )
        }
        AccountsModal.UploadScope -> {
            DataScopeBottomSheet(
                scope = uiState.syncSettings.toDataScopeOptions(),
                onScopeChange = { onAction(AccountsAction.UpdateSyncScope(it)) },
                onDismissRequest = { activeModal = AccountsModal.None },
                title = stringResource(R.string.accounts_action_upload_title),
                confirmText = stringResource(R.string.accounts_action_upload_title),
                onConfirm = {
                    activeModal = AccountsModal.None
                    onAction(AccountsAction.UploadSnapshot)
                }
            )
        }
        AccountsModal.RestoreScope -> {
            DataScopeBottomSheet(
                scope = uiState.syncSettings.toDataScopeOptions(),
                onScopeChange = { onAction(AccountsAction.UpdateSyncScope(it)) },
                onDismissRequest = { activeModal = AccountsModal.None },
                title = stringResource(R.string.accounts_action_sync_title),
                confirmText = stringResource(R.string.accounts_action_sync_title),
                onConfirm = {
                    activeModal = AccountsModal.None
                    onAction(AccountsAction.SyncSnapshot)
                }
            )
        }
        AccountsModal.AutoSyncScope -> {
            DataScopeBottomSheet(
                scope = uiState.syncSettings.autoSyncScope,
                onScopeChange = { onAction(AccountsAction.UpdateAutoSyncScope(it)) },
                onDismissRequest = { activeModal = AccountsModal.None },
                title = stringResource(R.string.accounts_auto_sync_scope)
            )
        }
    }
}

// endregion

// region 2. 状态卡片与主交互骨架

@Composable
private fun AccountProfileHero(
    userProfile: UserProfile,
    taskState: AccountTaskState,
    selectedService: CloudServiceType,
    currentServiceState: SyncServiceState,
    isCurrentServiceConfigured: Boolean,
    lastSyncTime: Long,
    lastUploadTime: Long,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val username = userProfile.displayName.ifBlank {
        stringResource(R.string.accounts_user_guest)
    }
    val isSystemBusy = taskState != AccountTaskState.Idle

    val badge = when {
        taskState == AccountTaskState.Uploading -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            text = stringResource(R.string.accounts_uploading),
            icon = AperireIcons.CloudUpload
        )
        taskState == AccountTaskState.Syncing -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            text = stringResource(R.string.accounts_syncing),
            icon = AperireIcons.CloudDownload
        )
        taskState == AccountTaskState.TestingConnection &&
            (selectedService == CloudServiceType.WebDAV || selectedService == CloudServiceType.S3) -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_status_connecting),
            icon = AperireIcons.Cloud
        )
        taskState == AccountTaskState.GoogleSigningIn && selectedService == CloudServiceType.GoogleDrive -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_google_signing_in)
        )
        taskState == AccountTaskState.OneDriveSigningIn && selectedService == CloudServiceType.OneDrive -> AccountStatusBadge(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            text = stringResource(R.string.accounts_onedrive_signing_in)
        )
        taskState == AccountTaskState.Idle -> when {
            currentServiceState is SyncServiceState.Error -> AccountStatusBadge(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                text = currentServiceState.message,
                icon = AperireIcons.ErrorOutline
            )
            !isCurrentServiceConfigured -> AccountStatusBadge(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = stringResource(R.string.accounts_no_service_connected)
            )
            else -> null
        }
        else -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ExpressiveUserAvatar(
            avatar = userProfile.avatar,
            size = AccountsDefaults.AvatarHeroSize,
            isHeartbeating = isSystemBusy,
            isConfigured = userProfile.isConfigured,
            showEditBadge = true,
            contentDescription = stringResource(R.string.accounts_avatar_edit),
            onClick = onAvatarClick
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = username,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        val syncSubtext = remember(lastSyncTime, lastUploadTime, resources) {
            when {
                lastSyncTime > 0 && lastSyncTime >= lastUploadTime -> {
                    val syncAgo = DateUtils.getRelativeTimeSpanString(lastSyncTime).toString()
                    resources.getString(R.string.accounts_last_sync, syncAgo)
                }
                lastUploadTime > 0 -> {
                    val uploadAgo = DateUtils.getRelativeTimeSpanString(lastUploadTime).toString()
                    resources.getString(R.string.accounts_last_upload, uploadAgo)
                }
                else -> null
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = MotionTokens.SnappyNoBounceIntSize),
        ) {
            if (badge != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = PillShape,
                    color = badge.containerColor
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (isSystemBusy) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = badge.contentColor,
                                trackColor = Color.Transparent,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.size(AccountsDefaults.BadgeIndicatorSize)
                            )
                        } else if (badge.icon != null) {
                            Icon(
                                imageVector = badge.icon,
                                contentDescription = null,
                                tint = badge.contentColor,
                                modifier = Modifier.size(AccountsDefaults.BadgeIndicatorSize)
                            )
                        }

                        Text(
                            text = badge.text,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = badge.contentColor
                        )
                    }
                }
            }

            if (syncSubtext != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = syncSubtext,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AvatarActionsBottomSheet(
    hasGoogleAccount: Boolean,
    hasOneDriveAccount: Boolean,
    onChoosePhoto: () -> Unit,
    onResetAvatar: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val hasCloudAccountAvatar = hasGoogleAccount || hasOneDriveAccount
    AperireModalBottomSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.accounts_avatar_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            SegmentedGroup {
                item {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.accounts_avatar_choose_photo),
                        subtitle = stringResource(R.string.accounts_avatar_choose_photo_desc),
                        icon = AperireIcons.PhotoLibrary,
                        onClick = onChoosePhoto
                    )
                }
                item {
                    SegmentedNavigationItem(
                        title = stringResource(
                            when {
                                hasGoogleAccount -> R.string.accounts_avatar_use_google
                                hasOneDriveAccount -> R.string.accounts_avatar_use_onedrive
                                else -> R.string.accounts_avatar_reset_default
                            }
                        ),
                        subtitle = stringResource(
                            when {
                                hasGoogleAccount -> R.string.accounts_avatar_use_google_desc
                                hasOneDriveAccount -> R.string.accounts_avatar_use_onedrive_desc
                                else -> R.string.accounts_avatar_reset_default_desc
                            }
                        ),
                        icon = if (hasCloudAccountAvatar) AperireIcons.RestartAlt else AperireIcons.Delete,
                        onClick = onResetAvatar
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CloudServiceConfigurationCard(
    selectedService: CloudServiceType,
    draftConfig: WebDavConfig,
    draftWebDavProtocol: WebDavProtocol,
    savedConfig: WebDavConfig,
    draftS3Config: S3Config,
    draftS3Protocol: WebDavProtocol,
    savedS3Config: S3Config,
    googleProfile: GoogleAccountProfile,
    oneDriveProfile: OneDriveAccountProfile,
    webDavError: String?,
    s3Error: String?,
    googleDriveError: String?,
    oneDriveError: String?,
    taskState: AccountTaskState,
    onWebDavProtocolChange: (WebDavProtocol) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onRootDirChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onSaveConfig: () -> Unit,
    onClearConfig: () -> Unit,
    onS3ProtocolChange: (WebDavProtocol) -> Unit,
    onS3EndpointChange: (String) -> Unit,
    onS3RegionChange: (String) -> Unit,
    onS3BucketChange: (String) -> Unit,
    onS3AccessKeyChange: (String) -> Unit,
    onS3SecretKeyChange: (String) -> Unit,
    onS3RootDirChange: (String) -> Unit,
    onS3PathStyleChange: (Boolean) -> Unit,
    onTestS3Connection: () -> Unit,
    onSaveS3Config: () -> Unit,
    onClearS3Config: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onSignInOneDrive: () -> Unit,
    onSignOutOneDrive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTaskIdle = taskState == AccountTaskState.Idle
    val isTestingConnection = taskState == AccountTaskState.TestingConnection
    val isGoogleSigningIn = taskState == AccountTaskState.GoogleSigningIn
    val isOneDriveSigningIn = taskState == AccountTaskState.OneDriveSigningIn

    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier.fillMaxWidth()
    ) {
        DirectionalSwitchContent(
            targetState = selectedService,
            transition = SwitchTransition.Crossfade(),
            label = "cloud_service_card_transition",
            modifier = Modifier.fillMaxWidth()
        ) { targetService ->
            when (targetService) {
                CloudServiceType.WebDAV -> {
                    WebDavConfigurationContent(
                        draftConfig = draftConfig,
                        selectedProtocol = draftWebDavProtocol,
                        savedConfig = savedConfig,
                        errorMessage = webDavError,
                        isTaskIdle = isTaskIdle,
                        isTestingConnection = isTestingConnection,
                        onProtocolChange = onWebDavProtocolChange,
                        onServerUrlChange = onServerUrlChange,
                        onUsernameChange = onUsernameChange,
                        onPasswordChange = onPasswordChange,
                        onRootDirChange = onRootDirChange,
                        onTestConnection = onTestConnection,
                        onSaveConfig = onSaveConfig,
                        onClearConfig = onClearConfig
                    )
                }
                CloudServiceType.S3 -> {
                    S3ConfigurationContent(
                        draftConfig = draftS3Config,
                        selectedProtocol = draftS3Protocol,
                        savedConfig = savedS3Config,
                        errorMessage = s3Error,
                        isTaskIdle = isTaskIdle,
                        isTestingConnection = isTestingConnection,
                        onProtocolChange = onS3ProtocolChange,
                        onEndpointChange = onS3EndpointChange,
                        onRegionChange = onS3RegionChange,
                        onBucketChange = onS3BucketChange,
                        onAccessKeyChange = onS3AccessKeyChange,
                        onSecretKeyChange = onS3SecretKeyChange,
                        onRootDirChange = onS3RootDirChange,
                        onPathStyleChange = onS3PathStyleChange,
                        onTestConnection = onTestS3Connection,
                        onSaveConfig = onSaveS3Config,
                        onClearConfig = onClearS3Config
                    )
                }
                CloudServiceType.GoogleDrive -> {
                    GoogleDriveConfigurationContent(
                        googleProfile = googleProfile,
                        errorMessage = googleDriveError,
                        isTaskIdle = isTaskIdle,
                        isSigningIn = isGoogleSigningIn,
                        onSignIn = onSignInGoogle,
                        onSignOut = onSignOutGoogle
                    )
                }
                CloudServiceType.OneDrive -> {
                    OneDriveConfigurationContent(
                        oneDriveProfile = oneDriveProfile,
                        errorMessage = oneDriveError,
                        isTaskIdle = isTaskIdle,
                        isSigningIn = isOneDriveSigningIn,
                        onSignIn = onSignInOneDrive,
                        onSignOut = onSignOutOneDrive
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 核心表单与服务内容

@Composable
internal fun WebDavConfigurationContent(
    draftConfig: WebDavConfig,
    selectedProtocol: WebDavProtocol,
    savedConfig: WebDavConfig,
    errorMessage: String?,
    isTaskIdle: Boolean,
    isTestingConnection: Boolean,
    onProtocolChange: (WebDavProtocol) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onRootDirChange: (String) -> Unit,
    onTestConnection: () -> Unit,
    onSaveConfig: () -> Unit,
    onClearConfig: () -> Unit
) {
    var passwordVisible by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var protocolMenuExpanded by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.accounts_clear_config),
            message = stringResource(R.string.accounts_clear_config_confirm),
            isDestructive = true,
            confirmText = stringResource(DesignSystemR.string.action_confirm),
            dismissText = stringResource(DesignSystemR.string.action_cancel),
            onConfirm = {
                showClearConfirmDialog = false
                onClearConfig()
            },
            onDismiss = { showClearConfirmDialog = false }
        )
    }

    val isCleartextPublicHost = selectedProtocol == WebDavProtocol.HTTP &&
        draftConfig.host.isNotBlank() &&
        !draftConfig.isLocalNetworkHost

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = draftConfig.endpointWithoutScheme,
            onValueChange = onServerUrlChange,
            label = { Text(stringResource(R.string.accounts_server_url)) },
            placeholder = {
                Text(
                    stringResource(
                        if (selectedProtocol == WebDavProtocol.HTTP) {
                            R.string.accounts_server_url_hint_http
                        } else {
                            R.string.accounts_server_url_hint
                        }
                    )
                )
            },
            supportingText = if (selectedProtocol == WebDavProtocol.HTTP) {
                {
                    Text(
                        text = stringResource(
                            if (isCleartextPublicHost) {
                                R.string.accounts_webdav_http_public_warning
                            } else {
                                R.string.accounts_webdav_http_lan_hint
                            }
                        ),
                        color = if (isCleartextPublicHost) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            } else {
                null
            },
            leadingIcon = {
                WebDavProtocolPrefixSelector(
                    selectedProtocol = selectedProtocol,
                    expanded = protocolMenuExpanded,
                    onExpandedChange = { protocolMenuExpanded = it },
                    onSelectProtocol = { protocol ->
                        protocolMenuExpanded = false
                        onProtocolChange(protocol)
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.username,
            onValueChange = onUsernameChange,
            label = { Text(stringResource(R.string.accounts_username)) },
            placeholder = { Text(stringResource(R.string.accounts_username_hint)) },
            leadingIcon = { Icon(AperireIcons.Person, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.password,
            onValueChange = onPasswordChange,
            label = { Text(stringResource(R.string.accounts_password)) },
            placeholder = { Text(stringResource(R.string.accounts_password_hint)) },
            leadingIcon = { Icon(AperireIcons.Key, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                        contentDescription = stringResource(
                            if (passwordVisible) R.string.accounts_password_hide else R.string.accounts_password_show
                        )
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.rootDirectory,
            onValueChange = onRootDirChange,
            label = { Text(stringResource(R.string.accounts_root_dir)) },
            leadingIcon = { Icon(AperireIcons.Folder, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onTestConnection,
                    enabled = isTaskIdle && draftConfig.isValid,
                    shape = PillShape
                ) {
                    if (isTestingConnection) {
                        BusyButtonIndicator(size = AccountsDefaults.ButtonSpinnerSize)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.accounts_test_connection))
                }

                if (savedConfig.isValid) {
                    OutlinedButton(
                        onClick = { showClearConfirmDialog = true },
                        enabled = isTaskIdle,
                        shape = PillShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(stringResource(R.string.accounts_clear_config))
                    }
                }
            }

            Button(
                onClick = onSaveConfig,
                enabled = isTaskIdle && draftConfig.isValid && draftConfig != savedConfig,
                shape = PillShape
            ) {
                Text(stringResource(R.string.accounts_save_config))
            }
        }
    }
}

@Composable
internal fun S3ConfigurationContent(
    draftConfig: S3Config,
    selectedProtocol: WebDavProtocol,
    savedConfig: S3Config,
    errorMessage: String?,
    isTaskIdle: Boolean,
    isTestingConnection: Boolean,
    onProtocolChange: (WebDavProtocol) -> Unit,
    onEndpointChange: (String) -> Unit,
    onRegionChange: (String) -> Unit,
    onBucketChange: (String) -> Unit,
    onAccessKeyChange: (String) -> Unit,
    onSecretKeyChange: (String) -> Unit,
    onRootDirChange: (String) -> Unit,
    onPathStyleChange: (Boolean) -> Unit,
    onTestConnection: () -> Unit,
    onSaveConfig: () -> Unit,
    onClearConfig: () -> Unit
) {
    var secretVisible by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var protocolMenuExpanded by remember { mutableStateOf(false) }

    if (showClearConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.accounts_clear_config),
            message = stringResource(R.string.accounts_s3_clear_config_confirm),
            isDestructive = true,
            confirmText = stringResource(DesignSystemR.string.action_confirm),
            dismissText = stringResource(DesignSystemR.string.action_cancel),
            onConfirm = {
                showClearConfirmDialog = false
                onClearConfig()
            },
            onDismiss = { showClearConfirmDialog = false }
        )
    }

    val isCleartextPublicHost = selectedProtocol == WebDavProtocol.HTTP &&
        draftConfig.host.isNotBlank() &&
        !draftConfig.isLocalNetworkHost

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = draftConfig.endpointWithoutScheme,
            onValueChange = onEndpointChange,
            label = { Text(stringResource(R.string.accounts_s3_endpoint)) },
            placeholder = {
                Text(
                    stringResource(
                        if (selectedProtocol == WebDavProtocol.HTTP) {
                            R.string.accounts_s3_endpoint_hint_http
                        } else {
                            R.string.accounts_s3_endpoint_hint
                        }
                    )
                )
            },
            supportingText = if (selectedProtocol == WebDavProtocol.HTTP) {
                {
                    Text(
                        text = stringResource(
                            if (isCleartextPublicHost) {
                                R.string.accounts_webdav_http_public_warning
                            } else {
                                R.string.accounts_webdav_http_lan_hint
                            }
                        ),
                        color = if (isCleartextPublicHost) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            } else {
                null
            },
            leadingIcon = {
                WebDavProtocolPrefixSelector(
                    selectedProtocol = selectedProtocol,
                    expanded = protocolMenuExpanded,
                    onExpandedChange = { protocolMenuExpanded = it },
                    onSelectProtocol = { protocol ->
                        protocolMenuExpanded = false
                        onProtocolChange(protocol)
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.bucket,
            onValueChange = onBucketChange,
            label = { Text(stringResource(R.string.accounts_s3_bucket)) },
            placeholder = { Text(stringResource(R.string.accounts_s3_bucket_hint)) },
            leadingIcon = { Icon(AperireIcons.Inventory2, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.region,
            onValueChange = onRegionChange,
            label = { Text(stringResource(R.string.accounts_s3_region)) },
            placeholder = { Text(stringResource(R.string.accounts_s3_region_hint)) },
            leadingIcon = { Icon(AperireIcons.Public, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.accessKeyId,
            onValueChange = onAccessKeyChange,
            label = { Text(stringResource(R.string.accounts_s3_access_key)) },
            placeholder = { Text(stringResource(R.string.accounts_s3_access_key_hint)) },
            leadingIcon = { Icon(AperireIcons.Badge, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.secretAccessKey,
            onValueChange = onSecretKeyChange,
            label = { Text(stringResource(R.string.accounts_s3_secret_key)) },
            placeholder = { Text(stringResource(R.string.accounts_s3_secret_key_hint)) },
            leadingIcon = { Icon(AperireIcons.Key, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = { secretVisible = !secretVisible }) {
                    Icon(
                        imageVector = if (secretVisible) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                        contentDescription = stringResource(
                            if (secretVisible) R.string.accounts_password_hide else R.string.accounts_password_show
                        )
                    )
                }
            },
            visualTransformation = if (secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = draftConfig.rootDirectory,
            onValueChange = onRootDirChange,
            label = { Text(stringResource(R.string.accounts_root_dir)) },
            leadingIcon = { Icon(AperireIcons.Folder, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(ExpressiveShapes.medium)
                .clickable { onPathStyleChange(!draftConfig.pathStyle) }
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.accounts_s3_path_style),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.accounts_s3_path_style_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ExpressiveSwitch(
                checked = draftConfig.pathStyle,
                onCheckedChange = onPathStyleChange
            )
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onTestConnection,
                    enabled = isTaskIdle && draftConfig.isValid,
                    shape = PillShape
                ) {
                    if (isTestingConnection) {
                        BusyButtonIndicator(size = AccountsDefaults.ButtonSpinnerSize)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.accounts_test_connection))
                }

                if (savedConfig.isValid) {
                    OutlinedButton(
                        onClick = { showClearConfirmDialog = true },
                        enabled = isTaskIdle,
                        shape = PillShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(stringResource(R.string.accounts_clear_config))
                    }
                }
            }

            Button(
                onClick = onSaveConfig,
                enabled = isTaskIdle && draftConfig.isValid && draftConfig != savedConfig,
                shape = PillShape
            ) {
                Text(stringResource(R.string.accounts_save_config))
            }
        }
    }
}

@Composable
private fun WebDavProtocolPrefixSelector(
    selectedProtocol: WebDavProtocol,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectProtocol: (WebDavProtocol) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 8.dp, end = 4.dp),
    ) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(ExpressiveShapes.small)
                    .clickable { onExpandedChange(!expanded) }
                    .padding(start = 6.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Text(
                    text = selectedProtocol.prefix,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    imageVector = AperireIcons.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            MaterialTheme(shapes = Shapes(), typography = Typography()) {
                DropdownMenuPopup(
                    expanded = expanded,
                    onDismissRequest = { onExpandedChange(false) },
                ) {
                    DropdownMenuGroup(
                        shapes = MenuDefaults.groupShapes(),
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        WebDavProtocol.entries.forEachIndexed { index, protocol ->
                            SelectableDropdownMenuItem(
                                text = { Text(protocol.prefix) },
                                selected = protocol == selectedProtocol,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onSelectProtocol(protocol)
                                },
                                shapes = MenuDefaults.itemShape(
                                    index = index,
                                    count = WebDavProtocol.entries.size
                                ),
                                leadingIcon = {
                                    Icon(
                                        imageVector = when (protocol) {
                                            WebDavProtocol.HTTPS -> AperireIcons.Lock
                                            WebDavProtocol.HTTP -> AperireIcons.LockOpen
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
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
        Spacer(modifier = Modifier.width(4.dp))
        VerticalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.height(AccountsDefaults.ProtocolDividerHeight),
        )
    }
}

@Composable
internal fun GoogleDriveConfigurationContent(
    googleProfile: GoogleAccountProfile,
    errorMessage: String?,
    isTaskIdle: Boolean,
    isSigningIn: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val isConnected = googleProfile.isConfigured

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        if (isConnected) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_google_account_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = googleProfile.email.ifBlank { googleProfile.displayName },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_google_scope_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.accounts_google_scope_value),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    enabled = isTaskIdle,
                    shape = PillShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(text = stringResource(R.string.accounts_google_sign_out))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.accounts_google_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onSignIn,
                    enabled = isTaskIdle,
                    shape = PillShape
                ) {
                    if (isSigningIn) {
                        BusyButtonIndicator(size = AccountsDefaults.ButtonSpinnerSize)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.accounts_google_signing_in))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_google),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(AccountsDefaults.ServiceIconSize)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.accounts_google_sign_in))
                    }
                }
            }
        }
    }
}

@Composable
internal fun OneDriveConfigurationContent(
    oneDriveProfile: OneDriveAccountProfile,
    errorMessage: String?,
    isTaskIdle: Boolean,
    isSigningIn: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    val isConnected = oneDriveProfile.isConfigured

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp)
    ) {
        if (isConnected) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_onedrive_account_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = oneDriveProfile.email.ifBlank { oneDriveProfile.displayName },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.accounts_onedrive_scope_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.accounts_onedrive_scope_value),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    enabled = isTaskIdle,
                    shape = PillShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(text = stringResource(R.string.accounts_onedrive_sign_out))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.accounts_onedrive_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onSignIn,
                    enabled = isTaskIdle,
                    shape = PillShape
                ) {
                    if (isSigningIn) {
                        BusyButtonIndicator(size = AccountsDefaults.ButtonSpinnerSize)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.accounts_onedrive_signing_in))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_onedrive),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(AccountsDefaults.ServiceIconSize)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.accounts_onedrive_sign_in))
                    }
                }
            }
        }
    }
}

// endregion

// region 4. 辅助模型与扩展工具

private data class AccountStatusBadge(
    val containerColor: Color,
    val contentColor: Color,
    val text: String,
    val icon: ImageVector? = null
)

@Composable
private fun AutoSyncInterval.label(): String = when (this) {
    AutoSyncInterval.EVERY_6_HOURS -> stringResource(R.string.accounts_auto_sync_interval_6h)
    AutoSyncInterval.EVERY_12_HOURS -> stringResource(R.string.accounts_auto_sync_interval_12h)
    AutoSyncInterval.DAILY -> stringResource(R.string.accounts_auto_sync_interval_daily)
    AutoSyncInterval.WEEKLY -> stringResource(R.string.accounts_auto_sync_interval_weekly)
}

@Preview(name = "Accounts Settings Preview", showBackground = true)
@Composable
private fun AccountsSettingsContentPreview() {
    AperireTheme {
        AccountsSettingsContent(
            uiState = AccountsUiState(),
            onAction = {}
        )
    }
}

// endregion
