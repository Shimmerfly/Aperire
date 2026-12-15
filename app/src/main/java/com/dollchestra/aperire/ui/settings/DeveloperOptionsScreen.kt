package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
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
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.launch

private object DeveloperOptionsDefaults {
    const val TAG = "DeveloperOptionsScreen"
    val SectionSpacing = 16.dp
    val BottomSpacing = 24.dp
}

sealed interface DeveloperOptionsAction {
    data object NavigateBack : DeveloperOptionsAction
    data class SetVerboseLogging(val enabled: Boolean) : DeveloperOptionsAction
    data object OpenDiagnosticLogs : DeveloperOptionsAction
    data class SetReaderDebugHud(val enabled: Boolean) : DeveloperOptionsAction
    data class SetShowBookParseDiagnostics(val enabled: Boolean) : DeveloperOptionsAction
    data class SetWebViewDebugging(val enabled: Boolean) : DeveloperOptionsAction
    data class SetDisableWebViewPrewarm(val disabled: Boolean) : DeveloperOptionsAction
    data object ResetReaderEngine : DeveloperOptionsAction
    data object ResetAppPreferences : DeveloperOptionsAction
    data object OpenOnboarding : DeveloperOptionsAction
    data class SetExpandedChapterPreload(val enabled: Boolean) : DeveloperOptionsAction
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
                is DeveloperOptionsAction.SetDisableWebViewPrewarm -> {
                    viewModel.setDisableWebViewPrewarm(action.disabled)
                }

                DeveloperOptionsAction.ResetReaderEngine -> viewModel.resetReaderEngine()
                DeveloperOptionsAction.ResetAppPreferences -> viewModel.resetAppPreferences()
                DeveloperOptionsAction.OpenOnboarding -> onNavigateToOnboarding()
                is DeveloperOptionsAction.SetExpandedChapterPreload -> {
                    viewModel.setExpandedChapterPreload(action.enabled)
                }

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
) {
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
        uiState.isWebViewPoolDisabled || uiState.settings.disableWebViewPrewarm -> {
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
                SectionHeader(title = stringResource(R.string.developer_section_diagnostics))
            }
            segmentedGroup(
                keyPrefix = "dev_diagnostics",
                bottomSpacing = DeveloperOptionsDefaults.SectionSpacing,
            ) {
                item(key = "verbose_logging") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.developer_verbose_logging),
                        subtitle = stringResource(R.string.developer_verbose_logging_desc),
                        icon = AperireIcons.Terminal,
                        checked = uiState.settings.verboseLoggingEnabled,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetVerboseLogging(it)) },
                    )
                }
                item(key = "diagnostic_logs") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.developer_logs_title),
                        subtitle = logStorageSubtitle,
                        icon = AperireIcons.Article,
                        onClick = { onAction(DeveloperOptionsAction.OpenDiagnosticLogs) },
                    )
                }
                item(key = "reader_debug_hud") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.developer_reader_debug_hud),
                        subtitle = stringResource(R.string.developer_reader_debug_hud_desc),
                        icon = AperireIcons.Layers,
                        checked = uiState.settings.readerDebugHudEnabled,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetReaderDebugHud(it)) },
                    )
                }
                item(key = "book_parse_diagnostics") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.developer_book_parse_diagnostics),
                        subtitle = stringResource(R.string.developer_book_parse_diagnostics_desc),
                        icon = AperireIcons.Troubleshoot,
                        checked = uiState.settings.showBookParseDiagnostics,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetShowBookParseDiagnostics(it)) },
                    )
                }
            }

            item(key = "header_engine") {
                SectionHeader(title = stringResource(R.string.developer_section_engine))
            }
            segmentedGroup(
                keyPrefix = "dev_engine",
                bottomSpacing = DeveloperOptionsDefaults.SectionSpacing,
            ) {
                item(key = "webview_info") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.developer_webview_info),
                        subtitle = webViewInfoSubtitle,
                        icon = AperireIcons.Web,
                        trailingIcon = AperireIcons.ContentCopy,
                        onClick = { onAction(DeveloperOptionsAction.CopyEngineSummary) },
                    )
                }
                item(key = "webview_debugging") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.developer_webview_debugging),
                        subtitle = stringResource(R.string.developer_webview_debugging_desc),
                        icon = AperireIcons.DeveloperMode,
                        checked = uiState.settings.webViewDebuggingEnabled,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetWebViewDebugging(it)) },
                    )
                }
                item(key = "disable_webview_prewarm") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.developer_disable_webview_prewarm),
                        subtitle = stringResource(R.string.developer_disable_webview_prewarm_desc),
                        icon = AperireIcons.Memory,
                        checked = uiState.settings.disableWebViewPrewarm,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetDisableWebViewPrewarm(it)) },
                    )
                }
                item(key = "reset_engine") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.developer_reset_engine),
                        subtitle = stringResource(R.string.developer_reset_engine_desc),
                        icon = AperireIcons.Refresh,
                        onClick = { showResetEngineDialog = true },
                    )
                }
                item(key = "reset_preferences") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.developer_reset_preferences),
                        subtitle = stringResource(R.string.developer_reset_preferences_desc),
                        icon = AperireIcons.RestartAlt,
                        enabled = !uiState.isBusy,
                        onClick = { showResetPrefsDialog = true },
                    )
                }
                item(key = "open_onboarding") {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.developer_open_onboarding),
                        subtitle = stringResource(R.string.developer_open_onboarding_desc),
                        icon = AperireIcons.RocketLaunch,
                        onClick = { onAction(DeveloperOptionsAction.OpenOnboarding) },
                    )
                }
            }

            item(key = "header_experimental") {
                SectionHeader(title = stringResource(R.string.developer_section_experimental))
            }
            segmentedGroup(
                keyPrefix = "dev_experimental",
                bottomSpacing = if (uiState.isDebugBuild) {
                    DeveloperOptionsDefaults.SectionSpacing
                } else {
                    DeveloperOptionsDefaults.BottomSpacing
                },
            ) {
                item(key = "expanded_chapter_preload") {
                    SegmentedSwitchItem(
                        title = stringResource(R.string.developer_expanded_chapter_preload),
                        subtitle = stringResource(R.string.developer_expanded_chapter_preload_desc),
                        icon = AperireIcons.Bolt,
                        checked = uiState.settings.expandedChapterPreload,
                        onCheckedChange = { onAction(DeveloperOptionsAction.SetExpandedChapterPreload(it)) },
                    )
                }
            }

            if (uiState.isDebugBuild) {
                item(key = "header_debug_tools") {
                    SectionHeader(title = stringResource(R.string.developer_section_debug_tools))
                }
                segmentedGroup(
                    keyPrefix = "dev_debug_tools",
                    bottomSpacing = DeveloperOptionsDefaults.BottomSpacing,
                ) {
                    item(key = "test_crash") {
                        SegmentedNavigationItem(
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
