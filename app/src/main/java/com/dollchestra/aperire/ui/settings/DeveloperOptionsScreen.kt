package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.domain.system.ReaderMemoryConfig
import com.dollchestra.aperire.domain.system.ReaderMemoryPolicy
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.listGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.launch

private object DeveloperOptionsDefaults {
    const val TAG = "DeveloperOptionsScreen"
    val SectionSpacing = AperireListSpacing.SettingsGroupGap
    val BottomSpacing = 24.dp
}

sealed interface DeveloperOptionsAction {
    data object NavigateBack : DeveloperOptionsAction
    data class SetVerboseLogging(val enabled: Boolean) : DeveloperOptionsAction
    data object OpenDiagnosticLogs : DeveloperOptionsAction
    data class SetReaderDebugHud(val enabled: Boolean) : DeveloperOptionsAction
    data class SetShowBookParseDiagnostics(val enabled: Boolean) : DeveloperOptionsAction
    data class SetWebViewDebugging(val enabled: Boolean) : DeveloperOptionsAction
    data class SetReaderMemoryPolicy(val policy: ReaderMemoryPolicy) : DeveloperOptionsAction
    data class UpdateCustomMemoryConfig(val config: ReaderMemoryConfig) : DeveloperOptionsAction
    data object ResetReaderEngine : DeveloperOptionsAction
    data object ResetAppPreferences : DeveloperOptionsAction
    data object OpenOnboarding : DeveloperOptionsAction
    data object CopyEngineSummary : DeveloperOptionsAction
    data object TriggerTestCrash : DeveloperOptionsAction
}

@Composable
fun DeveloperOptionsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToDiagnosticLogs: () -> Unit = {},
    onNavigateToOnboarding: () -> Unit = {},
    viewModel: DeveloperOptionsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val currentResources by rememberUpdatedState(resources)

    LifecycleResumeEffect(viewModel) {
        viewModel.refreshDiagnostics()
        onPauseOrDispose {}
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.uiEvents.collect { event ->
                when (event) {
                    is DeveloperOptionsUiEvent.CopyToClipboard -> {
                        runCatching {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Aperire Diagnostics", event.text))
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(currentResources.getString(event.feedbackRes))
                                }
                            }
                        }.onFailure { error ->
                            AppLog.w(DeveloperOptionsDefaults.TAG, "Failed to copy diagnostic summary", error)
                        }
                    }

                    is DeveloperOptionsUiEvent.ShowSnackbar -> {
                        snackbarHostState.showSnackbar(currentResources.getString(event.messageRes))
                    }
                }
            }
        }
    }

    DeveloperOptionsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onAction = { action ->
            when (action) {
                DeveloperOptionsAction.NavigateBack -> onBack()
                is DeveloperOptionsAction.SetVerboseLogging -> viewModel.setVerboseLoggingEnabled(action.enabled)
                DeveloperOptionsAction.OpenDiagnosticLogs -> onNavigateToDiagnosticLogs()
                is DeveloperOptionsAction.SetReaderDebugHud -> viewModel.setReaderDebugHudEnabled(action.enabled)
                is DeveloperOptionsAction.SetShowBookParseDiagnostics -> {
                    viewModel.setShowBookParseDiagnostics(action.enabled)
                }

                is DeveloperOptionsAction.SetWebViewDebugging -> viewModel.setWebViewDebuggingEnabled(action.enabled)
                is DeveloperOptionsAction.SetReaderMemoryPolicy -> {
                    viewModel.setReaderMemoryPolicy(action.policy)
                }

                is DeveloperOptionsAction.UpdateCustomMemoryConfig -> {
                    viewModel.updateCustomMemoryConfig(action.config)
                }

                DeveloperOptionsAction.ResetReaderEngine -> viewModel.resetReaderEngine()
                DeveloperOptionsAction.ResetAppPreferences -> viewModel.resetAppPreferences()
                DeveloperOptionsAction.OpenOnboarding -> onNavigateToOnboarding()
                DeveloperOptionsAction.CopyEngineSummary -> viewModel.copyEngineSummary()
                DeveloperOptionsAction.TriggerTestCrash -> {
                    throw IllegalStateException("Manual diagnostic test crash triggered from Developer Options")
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
fun DeveloperOptionsContent(
    uiState: DeveloperOptionsUiState,
    snackbarHostState: SnackbarHostState,
    onAction: (DeveloperOptionsAction) -> Unit,
    modifier: Modifier = Modifier,
) = AperireSettingsStyle {
    val context = LocalContext.current
    var showResetEngineDialog by remember { mutableStateOf(false) }
    var showResetPrefsDialog by remember { mutableStateOf(false) }
    var showTestCrashDialog by remember { mutableStateOf(false) }

    val formattedLogSize = remember(uiState.logBytes) {
        Formatter.formatShortFileSize(context, uiState.logBytes)
    }
    val crashSummaryText = pluralStringResource(
        R.plurals.developer_crash_count,
        uiState.crashCount,
        uiState.crashCount,
    )
    val logStorageSubtitle = stringResource(
        R.string.developer_log_storage_summary,
        formattedLogSize,
        crashSummaryText,
    )
    val poolStateText = when {
        uiState.isWebViewPoolDisabled || !uiState.settings.effectiveMemoryConfig.enableWebViewPrewarm -> {
            stringResource(R.string.developer_engine_pool_disabled)
        }

        uiState.isWebViewPoolReady -> stringResource(R.string.developer_engine_pool_ready)
        uiState.isWebViewPoolWarmed -> stringResource(R.string.developer_engine_pool_warming)
        else -> stringResource(R.string.developer_engine_pool_idle)
    }
    val webViewDisplay = uiState.webViewLabel.ifBlank {
        stringResource(R.string.developer_value_unavailable)
    }
    val webViewInfoSubtitle = stringResource(
        R.string.developer_webview_info_summary,
        webViewDisplay,
        poolStateText,
        uiState.renderProcessCrashCount,
    )

    AperireScaffold(
        title = stringResource(R.string.developer_title),
        collapsingTitle = true,
        onBack = { onAction(DeveloperOptionsAction.NavigateBack) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = modifier,
    ) { contentPadding ->
        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header_diagnostics") {
                AperireSectionHeader(title = stringResource(R.string.developer_section_diagnostics))
            }
            listGroup(
                keyPrefix = "dev_diagnostics",
                bottomSpacing = DeveloperOptionsDefaults.SectionSpacing,
            ) {
                item(key = "verbose_logging") {
                    AperireSwitchItem(
                        title = stringResource(R.string.developer_verbose_logging),
                        subtitle = stringResource(R.string.developer_verbose_logging_desc),
                        icon = AperireIcons.Terminal,
                        checked = uiState.settings.verboseLoggingEnabled,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetVerboseLogging(it)) },
                    )
                }
                item(key = "diagnostic_logs") {
                    AperireNavigationItem(
                        title = stringResource(R.string.developer_logs_title),
                        subtitle = logStorageSubtitle,
                        icon = AperireIcons.Article,
                        onClick = { onAction(DeveloperOptionsAction.OpenDiagnosticLogs) },
                    )
                }
                item(key = "reader_debug_hud") {
                    AperireSwitchItem(
                        title = stringResource(R.string.developer_reader_debug_hud),
                        subtitle = stringResource(R.string.developer_reader_debug_hud_desc),
                        icon = AperireIcons.Layers,
                        checked = uiState.settings.readerDebugHudEnabled,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetReaderDebugHud(it)) },
                    )
                }
                item(key = "book_parse_diagnostics") {
                    AperireSwitchItem(
                        title = stringResource(R.string.developer_book_parse_diagnostics),
                        subtitle = stringResource(R.string.developer_book_parse_diagnostics_desc),
                        icon = AperireIcons.Troubleshoot,
                        checked = uiState.settings.showBookParseDiagnostics,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetShowBookParseDiagnostics(it)) },
                    )
                }
            }

            item(key = "header_engine") {
                AperireSectionHeader(title = stringResource(R.string.developer_section_engine))
            }
            listGroup(
                keyPrefix = "dev_engine",
                bottomSpacing = DeveloperOptionsDefaults.SectionSpacing,
            ) {
                item(key = "webview_info") {
                    AperireNavigationItem(
                        title = stringResource(R.string.developer_webview_info),
                        subtitle = webViewInfoSubtitle,
                        icon = AperireIcons.Web,
                        trailingIcon = AperireIcons.ContentCopy,
                        onClick = { onAction(DeveloperOptionsAction.CopyEngineSummary) },
                    )
                }
                item(key = "webview_debugging") {
                    AperireSwitchItem(
                        title = stringResource(R.string.developer_webview_debugging),
                        subtitle = stringResource(R.string.developer_webview_debugging_desc),
                        icon = AperireIcons.DeveloperMode,
                        checked = uiState.settings.webViewDebuggingEnabled,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetWebViewDebugging(it)) },
                    )
                }
                item(key = "reset_engine") {
                    AperireNavigationItem(
                        title = stringResource(R.string.developer_reset_engine),
                        subtitle = stringResource(R.string.developer_reset_engine_desc),
                        icon = AperireIcons.Refresh,
                        onClick = { showResetEngineDialog = true },
                    )
                }
                item(key = "reset_preferences") {
                    AperireNavigationItem(
                        title = stringResource(R.string.developer_reset_preferences),
                        subtitle = stringResource(R.string.developer_reset_preferences_desc),
                        icon = AperireIcons.RestartAlt,
                        enabled = !uiState.isBusy,
                        onClick = { showResetPrefsDialog = true },
                    )
                }
                item(key = "open_onboarding") {
                    AperireNavigationItem(
                        title = stringResource(R.string.developer_open_onboarding),
                        subtitle = stringResource(R.string.developer_open_onboarding_desc),
                        icon = AperireIcons.RocketLaunch,
                        onClick = { onAction(DeveloperOptionsAction.OpenOnboarding) },
                    )
                }
            }

            item(key = "header_memory_policy") {
                AperireSectionHeader(title = stringResource(R.string.developer_section_memory_policy))
            }
            item(key = "dev_memory_policy_cards") {
                DeveloperMemoryPolicySection(
                    selectedPolicy = uiState.settings.readerMemoryPolicy,
                    customConfig = uiState.settings.customMemoryConfig,
                    onSelectPolicy = { onAction(DeveloperOptionsAction.SetReaderMemoryPolicy(it)) },
                    onUpdateCustomConfig = { onAction(DeveloperOptionsAction.UpdateCustomMemoryConfig(it)) },
                    modifier = Modifier.padding(
                        bottom = if (uiState.isDebugBuild) {
                            DeveloperOptionsDefaults.SectionSpacing
                        } else {
                            DeveloperOptionsDefaults.BottomSpacing
                        },
                    ),
                )
            }

            if (uiState.isDebugBuild) {
                item(key = "header_debug_tools") {
                    AperireSectionHeader(title = stringResource(R.string.developer_section_debug_tools))
                }
                listGroup(
                    keyPrefix = "dev_debug_tools",
                    bottomSpacing = DeveloperOptionsDefaults.BottomSpacing,
                ) {
                    item(key = "test_crash") {
                        AperireNavigationItem(
                            title = stringResource(R.string.developer_test_crash),
                            subtitle = stringResource(R.string.developer_test_crash_desc),
                            icon = AperireIcons.Warning,
                            onClick = { showTestCrashDialog = true },
                        )
                    }
                }
            }
        }
    }

    if (showResetEngineDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.developer_reset_engine_confirm_title),
            message = stringResource(R.string.developer_reset_engine_confirm_message),
            icon = AperireIcons.Refresh,
            confirmText = stringResource(R.string.developer_action_reset),
            onConfirm = {
                showResetEngineDialog = false
                onAction(DeveloperOptionsAction.ResetReaderEngine)
            },
            onDismiss = { showResetEngineDialog = false },
        )
    }

    if (showResetPrefsDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.developer_reset_preferences_confirm_title),
            message = stringResource(R.string.developer_reset_preferences_confirm_message),
            icon = AperireIcons.RestartAlt,
            isDestructive = true,
            confirmText = stringResource(R.string.developer_action_reset),
            onConfirm = {
                showResetPrefsDialog = false
                onAction(DeveloperOptionsAction.ResetAppPreferences)
            },
            onDismiss = { showResetPrefsDialog = false },
        )
    }

    if (showTestCrashDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.developer_test_crash_confirm_title),
            message = stringResource(R.string.developer_test_crash_confirm_message),
            icon = AperireIcons.Warning,
            isDestructive = true,
            confirmText = stringResource(R.string.developer_action_trigger_crash),
            onConfirm = {
                showTestCrashDialog = false
                onAction(DeveloperOptionsAction.TriggerTestCrash)
            },
            onDismiss = { showTestCrashDialog = false },
        )
    }
}

@Preview(name = "Developer Options Preview", showBackground = true)
@Composable
private fun DeveloperOptionsContentPreview() {
    AperireTheme {
        DeveloperOptionsContent(
            uiState = DeveloperOptionsUiState(
                isDebugBuild = true,
                logBytes = 24_576L,
                crashCount = 1,
                webViewLabel = "com.google.android.webview 131.0.6778.200",
                isWebViewPoolWarmed = true,
                isWebViewPoolReady = true,
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onAction = {},
        )
    }
}
