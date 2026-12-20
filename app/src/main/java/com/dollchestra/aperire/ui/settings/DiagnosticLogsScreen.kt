package com.dollchestra.aperire.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.data.diagnostics.DiagnosticPreviewContent
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import java.io.File
import kotlinx.coroutines.launch

private object DiagnosticLogsDefaults {
    const val TAG = "DiagnosticLogsScreen"
    const val REPORT_MIME_TYPE = "text/plain"
    val TabSpacing = 8.dp
    val HeaderHorizontalPadding = 16.dp
    val HeaderVerticalPadding = 4.dp
    val LogContainerPadding = 14.dp
    val BottomBarHorizontalPadding = 16.dp
    val BottomBarVerticalPadding = 12.dp
    val BottomBarActionSpacing = 12.dp
    val ButtonIconSize = 18.dp
    val ButtonIconSpacing = 8.dp
}

enum class DiagnosticLogTab {
    Crash,
    Runtime,
    ExitHistory,
}

sealed interface DiagnosticLogsAction {
    data object NavigateBack : DiagnosticLogsAction
    data object ReportOnGitHub : DiagnosticLogsAction
    data object ShareReport : DiagnosticLogsAction
    data object SendEmailReport : DiagnosticLogsAction
    data class ExportReport(val uri: Uri) : DiagnosticLogsAction
    data class CopyText(val text: String) : DiagnosticLogsAction
    data object Refresh : DiagnosticLogsAction
    data object ClearLogs : DiagnosticLogsAction
}

@Composable
fun DiagnosticLogsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DiagnosticLogsViewModel = viewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val currentResources by rememberUpdatedState(resources)

    fun copyTextToClipboard(text: String) {
        runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Aperire Diagnostics", text))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        currentResources.getString(R.string.developer_msg_log_copied),
                    )
                }
            }
        }.onFailure { error ->
            AppLog.w(DiagnosticLogsDefaults.TAG, "Failed to copy diagnostic log", error)
        }
    }

    val exportReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DiagnosticLogsDefaults.REPORT_MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            viewModel.exportReport(uri)
        }
    }

    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.uiEvents.collect { event ->
                val errorRes = handleDiagnosticLogsEvent(
                    context = context,
                    resources = currentResources,
                    event = event,
                )
                if (errorRes != null) {
                    snackbarHostState.showSnackbar(currentResources.getString(errorRes))
                }
            }
        }
    }

    DiagnosticLogsContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onLaunchExportReport = {
            exportReportLauncher.launch(viewModel.createSuggestedReportFileName())
        },
        onAction = { action ->
            when (action) {
                DiagnosticLogsAction.NavigateBack -> onBack()
                DiagnosticLogsAction.ReportOnGitHub -> viewModel.reportOnGitHub()
                DiagnosticLogsAction.ShareReport -> viewModel.shareReport()
                DiagnosticLogsAction.SendEmailReport -> viewModel.sendReportByEmail()
                is DiagnosticLogsAction.ExportReport -> viewModel.exportReport(action.uri)
                is DiagnosticLogsAction.CopyText -> copyTextToClipboard(action.text)
                DiagnosticLogsAction.Refresh -> viewModel.refresh()
                DiagnosticLogsAction.ClearLogs -> viewModel.clearLogs()
            }
        },
        modifier = modifier,
    )
}

@Composable
fun DiagnosticLogsContent(
    uiState: DiagnosticLogsUiState,
    snackbarHostState: SnackbarHostState,
    onLaunchExportReport: () -> Unit,
    onAction: (DiagnosticLogsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var selectedTab by remember { mutableStateOf(DiagnosticLogTab.Crash) }
    var initializedDefaultTab by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.isLoading, uiState.content) {
        if (!uiState.isLoading && !initializedDefaultTab) {
            initializedDefaultTab = true
            selectedTab = when {
                uiState.content.latestCrashText.isNotBlank() -> DiagnosticLogTab.Crash
                uiState.content.runtimeLogText.isNotBlank() -> DiagnosticLogTab.Runtime
                uiState.content.exitHistoryText.isNotBlank() -> DiagnosticLogTab.ExitHistory
                else -> DiagnosticLogTab.Runtime
            }
        }
    }

    val rawTabText = when (selectedTab) {
        DiagnosticLogTab.Crash -> uiState.content.latestCrashText
        DiagnosticLogTab.Runtime -> uiState.content.runtimeLogText
        DiagnosticLogTab.ExitHistory -> uiState.content.exitHistoryText
    }
    val emptyPlaceholder = when (selectedTab) {
        DiagnosticLogTab.Crash -> stringResource(R.string.developer_preview_empty_crash)
        DiagnosticLogTab.Runtime -> stringResource(R.string.developer_preview_empty_runtime)
        DiagnosticLogTab.ExitHistory -> stringResource(R.string.developer_preview_empty_exits)
    }

    AperireScaffold(
        title = stringResource(R.string.developer_logs_title),
        onBack = { onAction(DiagnosticLogsAction.NavigateBack) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        actions = {
            IconButton(
                onClick = onLaunchExportReport,
                enabled = !uiState.isBusy,
            ) {
                Icon(
                    imageVector = AperireIcons.Save,
                    contentDescription = stringResource(R.string.developer_logs_action_export),
                )
            }
            Box {
                IconButton(onClick = { showOverflowMenu = true }) {
                    Icon(
                        imageVector = AperireIcons.MoreVert,
                        contentDescription = stringResource(R.string.developer_logs_action_more),
                    )
                }
                MaterialTheme(shapes = Shapes(), typography = Typography()) {
                    DropdownMenuPopup(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                    ) {
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShapes(),
                            modifier = Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            SelectableDropdownMenuItem(
                                text = { Text(stringResource(R.string.developer_logs_action_email)) },
                                selected = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    showOverflowMenu = false
                                    onAction(DiagnosticLogsAction.SendEmailReport)
                                },
                                shapes = MenuDefaults.itemShape(index = 0, count = 4),
                                leadingIcon = {
                                    Icon(imageVector = AperireIcons.Mail, contentDescription = null)
                                },
                                enabled = !uiState.isBusy,
                            )
                            SelectableDropdownMenuItem(
                                text = { Text(stringResource(R.string.developer_action_copy)) },
                                selected = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    showOverflowMenu = false
                                    onAction(DiagnosticLogsAction.CopyText(rawTabText))
                                },
                                shapes = MenuDefaults.itemShape(index = 1, count = 4),
                                leadingIcon = {
                                    Icon(imageVector = AperireIcons.ContentCopy, contentDescription = null)
                                },
                                enabled = rawTabText.isNotBlank(),
                            )
                            SelectableDropdownMenuItem(
                                text = { Text(stringResource(R.string.developer_logs_action_refresh)) },
                                selected = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    showOverflowMenu = false
                                    onAction(DiagnosticLogsAction.Refresh)
                                },
                                shapes = MenuDefaults.itemShape(index = 2, count = 4),
                                leadingIcon = {
                                    Icon(imageVector = AperireIcons.Refresh, contentDescription = null)
                                },
                            )
                            SelectableDropdownMenuItem(
                                text = { Text(stringResource(R.string.developer_clear_logs)) },
                                selected = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    showOverflowMenu = false
                                    showClearConfirmDialog = true
                                },
                                shapes = MenuDefaults.itemShape(index = 3, count = 4),
                                leadingIcon = {
                                    Icon(imageVector = AperireIcons.Delete, contentDescription = null)
                                },
                                enabled = uiState.hasLogsToClear,
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            DiagnosticLogsActionBar(
                enabled = !uiState.isBusy,
                onReportOnGitHub = { onAction(DiagnosticLogsAction.ReportOnGitHub) },
                onShareReport = { onAction(DiagnosticLogsAction.ShareReport) },
            )
        },
        extendedHeader = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(DiagnosticLogsDefaults.TabSpacing),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(
                        horizontal = DiagnosticLogsDefaults.HeaderHorizontalPadding,
                        vertical = DiagnosticLogsDefaults.HeaderVerticalPadding,
                    ),
            ) {
                FilterChip(
                    selected = selectedTab == DiagnosticLogTab.Crash,
                    onClick = { selectedTab = DiagnosticLogTab.Crash },
                    label = { Text(stringResource(R.string.developer_preview_tab_crash)) },
                )
                FilterChip(
                    selected = selectedTab == DiagnosticLogTab.Runtime,
                    onClick = { selectedTab = DiagnosticLogTab.Runtime },
                    label = { Text(stringResource(R.string.developer_preview_tab_runtime)) },
                )
                FilterChip(
                    selected = selectedTab == DiagnosticLogTab.ExitHistory,
                    onClick = { selectedTab = DiagnosticLogTab.ExitHistory },
                    label = { Text(stringResource(R.string.developer_preview_tab_exits)) },
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            if (rawTabText.isBlank()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(DiagnosticLogsDefaults.LogContainerPadding),
                ) {
                    Text(
                        text = emptyPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(DiagnosticLogsDefaults.LogContainerPadding),
                ) {
                    SelectionContainer {
                        Text(
                            text = rawTabText,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.developer_clear_logs_confirm_title),
            message = stringResource(R.string.developer_clear_logs_confirm_message),
            icon = AperireIcons.Delete,
            isDestructive = true,
            confirmText = stringResource(R.string.developer_action_clear),
            onConfirm = {
                showClearConfirmDialog = false
                onAction(DiagnosticLogsAction.ClearLogs)
            },
            onDismiss = { showClearConfirmDialog = false },
        )
    }
}

@Composable
private fun DiagnosticLogsActionBar(
    enabled: Boolean,
    onReportOnGitHub: () -> Unit,
    onShareReport: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.canvasContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(DiagnosticLogsDefaults.BottomBarActionSpacing),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = DiagnosticLogsDefaults.BottomBarHorizontalPadding,
                    vertical = DiagnosticLogsDefaults.BottomBarVerticalPadding,
                ),
        ) {
            Button(
                onClick = onReportOnGitHub,
                enabled = enabled,
                shape = PillShape,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = AperireIcons.BugReport,
                    contentDescription = null,
                    modifier = Modifier.size(DiagnosticLogsDefaults.ButtonIconSize),
                )
                Spacer(modifier = Modifier.width(DiagnosticLogsDefaults.ButtonIconSpacing))
                Text(
                    text = stringResource(R.string.developer_logs_action_report_github),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = onShareReport,
                enabled = enabled,
                shape = PillShape,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = AperireIcons.Share,
                    contentDescription = null,
                    modifier = Modifier.size(DiagnosticLogsDefaults.ButtonIconSize),
                )
                Spacer(modifier = Modifier.width(DiagnosticLogsDefaults.ButtonIconSpacing))
                Text(
                    text = stringResource(R.string.developer_logs_action_share),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun handleDiagnosticLogsEvent(
    context: Context,
    resources: Resources,
    event: DiagnosticLogsUiEvent,
): Int? = when (event) {
    is DiagnosticLogsUiEvent.OpenGitHubIssue -> launchExternalUrl(context, event.url)
    is DiagnosticLogsUiEvent.ShareReportFile -> launchReportShare(context, resources, event.file)
    is DiagnosticLogsUiEvent.SendEmailReport -> launchEmailReport(context, resources, event)
    is DiagnosticLogsUiEvent.ShowSnackbar -> event.messageRes
}

private fun launchExternalUrl(context: Context, url: String): Int? {
    val uri = url.toUri()
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return R.string.about_error_open_browser
    val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return if (runCatching { context.startActivity(browserIntent) }.isSuccess) {
        null
    } else {
        R.string.about_error_open_browser
    }
}

private fun launchReportShare(context: Context, resources: Resources, file: File): Int? = runCatching {
    val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = DiagnosticLogsDefaults.REPORT_MIME_TYPE
        putExtra(Intent.EXTRA_STREAM, shareUri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(shareIntent, resources.getString(R.string.developer_logs_action_share)),
    )
    null
}.getOrElse { error ->
    AppLog.e(DiagnosticLogsDefaults.TAG, "Failed to share diagnostic report", error)
    R.string.developer_msg_export_failed
}

private fun launchEmailReport(
    context: Context,
    resources: Resources,
    event: DiagnosticLogsUiEvent.SendEmailReport,
): Int? = runCatching {
    val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", event.file)
    val emailIntent = Intent(Intent.ACTION_SEND).apply {
        type = DiagnosticLogsDefaults.REPORT_MIME_TYPE
        putExtra(Intent.EXTRA_EMAIL, arrayOf(event.recipient))
        putExtra(Intent.EXTRA_SUBJECT, event.subject)
        putExtra(Intent.EXTRA_TEXT, event.body)
        putExtra(Intent.EXTRA_STREAM, shareUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(emailIntent, resources.getString(R.string.developer_logs_action_email)),
    )
    null
}.getOrElse { error ->
    AppLog.e(DiagnosticLogsDefaults.TAG, "Failed to send diagnostic email", error)
    R.string.developer_msg_export_failed
}

@Preview(name = "Diagnostic Logs Preview", showBackground = true)
@Composable
private fun DiagnosticLogsContentPreview() {
    AperireTheme {
        DiagnosticLogsContent(
            uiState = DiagnosticLogsUiState(
                isLoading = false,
                logBytes = 12_345L,
                crashCount = 1,
                content = DiagnosticPreviewContent(
                    latestCrashFileName = "crash_20261130_140000.txt",
                    latestCrashText = "=== Aperire Uncaught Exception ===\njava.lang.IllegalStateException: Sample",
                    runtimeLogText = "2026-11-30 14:00:00.000 W/ReaderConsole: Sample warning",
                    exitHistoryText = "",
                ),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onLaunchExportReport = {},
            onAction = {},
        )
    }
}
