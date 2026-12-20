package com.dollchestra.aperire.ui.library

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptySectionCard
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlin.math.roundToInt

private val LINEAR_DETERMINATE_WAVELENGTH = 36.dp
private val LINEAR_DETERMINATE_WAVE_SPEED = 16.dp
private val LINEAR_INDETERMINATE_WAVELENGTH = 24.dp
private val LINEAR_INDETERMINATE_WAVE_SPEED = 12.dp
private const val LINEAR_WAVE_AMPLITUDE = 0.8f
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L

private enum class TransferFilter {
    All,
    LocalImports,
    Downloads,
    Uploads;
}

private enum class TransferSummaryMode {
    Running,
    WaitingForWifi,
    Paused,
    Failed,
    Completed;

    val hasProgressBar: Boolean
        get() = this == Running || this == WaitingForWifi || this == Paused
}

@Composable
fun TransfersScreen(
    onBack: () -> Unit,
    onOpenBook: (Long) -> Unit = {},
    onOpenBookDetail: (Long) -> Unit = {},
) {
    val context = LocalContext.current
    val transferManager = remember(context) {
        AppDataRegistry.transferManager(context.applicationContext)
    }
    val googleAuthManager = remember(context) {
        AppDataRegistry.googleAuthManager(context.applicationContext)
    }
    val snapshot by transferManager.snapshot.collectAsStateWithLifecycle()
    val pendingAuthScopes by transferManager.pendingGoogleAuthScopes.collectAsStateWithLifecycle()

    LifecycleResumeEffect(googleAuthManager) {
        googleAuthManager.cancelAwaitingBrowserOnResume()
        onPauseOrDispose {}
    }

    LaunchedEffect(pendingAuthScopes) {
        val scopes = pendingAuthScopes ?: return@LaunchedEffect
        transferManager.consumePendingGoogleAuthScopes()
        val activity = context.findActivity() ?: return@LaunchedEffect
        if (googleAuthManager.authorizeScopes(activity, scopes).isSuccess) {
            transferManager.retryAllFailed()
        }
    }

    TransfersContent(
        snapshot = snapshot,
        onBack = onBack,
        onPauseTask = transferManager::pauseTask,
        onResumeTask = transferManager::resumeTask,
        onCancelTask = transferManager::cancelTask,
        onRetryTask = transferManager::retryTask,
        onRemoveTask = transferManager::removeTask,
        onPauseAll = transferManager::pauseAll,
        onResumeAll = transferManager::resumeAll,
        onCancelAll = transferManager::cancelAllActive,
        onRetryAllFailed = transferManager::retryAllFailed,
        onClearCompleted = transferManager::clearCompleted,
        onClearFailed = transferManager::clearFailed,
        onWifiOnlyChange = transferManager::setWifiOnly,
        onOpenBook = onOpenBook,
        onOpenBookDetail = onOpenBookDetail,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TransfersContent(
    snapshot: TransferSnapshot,
    onBack: () -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    onClearFailed: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedFilter by remember { mutableStateOf(TransferFilter.All) }
    var showCancelAllDialog by remember { mutableStateOf(false) }
    var showNetworkMenu by remember { mutableStateOf(false) }

    val summaryMode = remember(
        snapshot.isAnyRunning,
        snapshot.isAnyPaused,
        snapshot.isWaitingForWifi,
        snapshot.failedCount,
        snapshot.tasks.size,
    ) {
        resolveSummaryMode(snapshot)
    }

    val availableFilters = remember(snapshot.hasLocalImports, snapshot.hasDownloads, snapshot.hasUploads) {
        buildList {
            add(TransferFilter.All)
            if (snapshot.hasLocalImports) add(TransferFilter.LocalImports)
            if (snapshot.hasDownloads) add(TransferFilter.Downloads)
            if (snapshot.hasUploads) add(TransferFilter.Uploads)
        }
    }
    val effectiveFilter = if (selectedFilter in availableFilters) selectedFilter else TransferFilter.All

    val grouped = remember(snapshot.tasks, effectiveFilter) {
        partitionTransferTasks(snapshot.tasks, effectiveFilter)
    }

    if (showCancelAllDialog) {
        val cancelCount = snapshot.unfinishedCount
        if (cancelCount > 0) {
            AperireConfirmDialog(
                title = stringResource(R.string.transfers_cancel_all_dialog_title),
                message = stringResource(R.string.transfers_cancel_all_dialog_message, cancelCount),
                icon = AperireIcons.Warning,
                isDestructive = true,
                confirmText = stringResource(R.string.transfers_action_cancel_all),
                onConfirm = {
                    showCancelAllDialog = false
                    onCancelAll()
                },
                onDismiss = { showCancelAllDialog = false },
            )
        } else {
            showCancelAllDialog = false
        }
    }

    AperireScaffold(
        title = stringResource(R.string.transfers_title),
        collapsingTitle = true,
        onBack = onBack,
        actions = {
            if (snapshot.hasAnyFinished && summaryMode != TransferSummaryMode.Completed) {
                IconButton(onClick = onClearCompleted) {
                    Icon(
                        imageVector = AperireIcons.DeleteSweep,
                        contentDescription = stringResource(R.string.transfers_action_clear_finished),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box {
                IconButton(onClick = { showNetworkMenu = true }) {
                    Icon(
                        imageVector = AperireIcons.MoreVert,
                        contentDescription = stringResource(R.string.transfers_menu_more),
                        tint = if (snapshot.wifiOnly) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                TransferNetworkPolicyMenu(
                    expanded = showNetworkMenu,
                    wifiOnly = snapshot.wifiOnly,
                    onSelectWifiOnly = { enabled ->
                        showNetworkMenu = false
                        onWifiOnlyChange(enabled)
                    },
                    onDismissRequest = { showNetworkMenu = false },
                )
            }
        },
        modifier = modifier,
    ) { contentPadding ->
        if (snapshot.tasks.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
            ) {
                AperireEmptyState(
                    title = stringResource(R.string.transfers_empty_title),
                    description = stringResource(R.string.transfers_empty_subtitle),
                    icon = AperireIcons.SwapVert,
                    decoration = AperireEmptyStateDecoration.Sparkles,
                )
            }
            return@AperireScaffold
        }

        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier.fillMaxSize()
        ) {
            if (summaryMode != null) {
                item(key = "_summary_card") {
                    TransferSummaryCard(
                        snapshot = snapshot,
                        mode = summaryMode,
                        onPauseAll = onPauseAll,
                        onResumeAll = onResumeAll,
                        onRequestCancelAll = { showCancelAllDialog = true },
                        onRetryAllFailed = onRetryAllFailed,
                        onClearFailed = onClearFailed,
                        onClearCompleted = onClearCompleted,
                        onWifiOnlyChange = onWifiOnlyChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    )
                }
            }

            if (availableFilters.size > 2) {
                item(key = "_direction_filter") {
                    ButtonGroup(
                        items = availableFilters,
                        selectedItem = effectiveFilter,
                        onItemSelected = { selectedFilter = it },
                        variant = ButtonGroupVariant.Scrollable,
                        customIcon = { filter ->
                            Icon(
                                imageVector = when (filter) {
                                    TransferFilter.All -> AperireIcons.SwapVert
                                    TransferFilter.LocalImports -> AperireIcons.LibraryAdd
                                    TransferFilter.Downloads -> AperireIcons.CloudDownload
                                    TransferFilter.Uploads -> AperireIcons.CloudUpload
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        itemLabel = { filter ->
                            when (filter) {
                                TransferFilter.All -> stringResource(R.string.transfers_filter_all)
                                TransferFilter.LocalImports -> stringResource(R.string.transfers_filter_imports)
                                TransferFilter.Downloads -> stringResource(R.string.transfers_filter_downloads)
                                TransferFilter.Uploads -> stringResource(R.string.transfers_filter_uploads)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    )
                }
            }

            if (grouped.isEmpty) {
                item(key = "_filtered_empty") {
                    AperireEmptySectionCard(
                        title = when (effectiveFilter) {
                            TransferFilter.LocalImports -> stringResource(R.string.transfers_empty_imports)
                            TransferFilter.Downloads -> stringResource(R.string.transfers_empty_downloads)
                            TransferFilter.Uploads -> stringResource(R.string.transfers_empty_uploads)
                            TransferFilter.All -> stringResource(R.string.transfers_empty_title)
                        },
                        description = stringResource(R.string.transfers_empty_subtitle),
                        icon = when (effectiveFilter) {
                            TransferFilter.LocalImports -> AperireIcons.LibraryAdd
                            TransferFilter.Downloads -> AperireIcons.CloudDownload
                            TransferFilter.Uploads -> AperireIcons.CloudUpload
                            TransferFilter.All -> AperireIcons.SwapVert
                        },
                        modifier = Modifier.aperireAnimateItem(this),
                    )
                }
            }

            if (grouped.running.isNotEmpty()) {
                item(key = "_header_running") {
                    SectionHeader(
                        title = stringResource(R.string.transfers_section_active, grouped.running.size),
                        animateNumbers = true,
                        modifier = Modifier.aperireAnimateItem(this),
                    )
                }
                transferTaskGroup(
                    keyPrefix = "active_tasks",
                    tasks = grouped.running,
                    bottomSpacing = 14.dp,
                    onPauseTask = onPauseTask,
                    onResumeTask = onResumeTask,
                    onCancelTask = onCancelTask,
                    onRetryTask = onRetryTask,
                    onRemoveTask = onRemoveTask,
                    onOpenBook = onOpenBook,
                    onOpenBookDetail = onOpenBookDetail,
                )
            }

            if (grouped.paused.isNotEmpty()) {
                item(key = "_header_paused") {
                    if (summaryMode == TransferSummaryMode.Running) {
                        SectionHeaderRow(
                            title = stringResource(R.string.transfers_section_paused, grouped.paused.size),
                            actionLabel = stringResource(R.string.transfers_action_resume_all),
                            onActionClick = onResumeAll,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    } else {
                        SectionHeader(
                            title = stringResource(R.string.transfers_section_paused, grouped.paused.size),
                            animateNumbers = true,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    }
                }
                transferTaskGroup(
                    keyPrefix = "paused_tasks",
                    tasks = grouped.paused,
                    bottomSpacing = 14.dp,
                    onPauseTask = onPauseTask,
                    onResumeTask = onResumeTask,
                    onCancelTask = onCancelTask,
                    onRetryTask = onRetryTask,
                    onRemoveTask = onRemoveTask,
                    onOpenBook = onOpenBook,
                    onOpenBookDetail = onOpenBookDetail,
                )
            }

            if (grouped.failed.isNotEmpty()) {
                item(key = "_header_failed") {
                    if (summaryMode == TransferSummaryMode.Failed) {
                        SectionHeader(
                            title = stringResource(R.string.transfers_section_failed, grouped.failed.size),
                            animateNumbers = true,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aperireAnimateItem(this),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader(
                                title = stringResource(R.string.transfers_section_failed, grouped.failed.size),
                                animateNumbers = true,
                                modifier = Modifier.weight(1f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = onRetryAllFailed) {
                                    Text(stringResource(R.string.transfers_action_retry_all))
                                }
                                TextButton(onClick = onClearFailed) {
                                    Text(stringResource(R.string.transfers_action_clear))
                                }
                            }
                        }
                    }
                }
                transferTaskGroup(
                    keyPrefix = "failed_tasks",
                    tasks = grouped.failed,
                    bottomSpacing = 14.dp,
                    onPauseTask = onPauseTask,
                    onResumeTask = onResumeTask,
                    onCancelTask = onCancelTask,
                    onRetryTask = onRetryTask,
                    onRemoveTask = onRemoveTask,
                    onOpenBook = onOpenBook,
                    onOpenBookDetail = onOpenBookDetail,
                )
            }

            if (grouped.finished.isNotEmpty()) {
                item(key = "_header_finished") {
                    if (summaryMode == TransferSummaryMode.Completed) {
                        SectionHeader(
                            title = stringResource(R.string.transfers_section_completed, grouped.finished.size),
                            animateNumbers = true,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    } else {
                        SectionHeaderRow(
                            title = stringResource(R.string.transfers_section_completed, grouped.finished.size),
                            actionLabel = stringResource(R.string.transfers_action_clear),
                            onActionClick = onClearCompleted,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    }
                }
                transferTaskGroup(
                    keyPrefix = "finished_tasks",
                    tasks = grouped.finished,
                    bottomSpacing = 24.dp,
                    onPauseTask = onPauseTask,
                    onResumeTask = onResumeTask,
                    onCancelTask = onCancelTask,
                    onRetryTask = onRetryTask,
                    onRemoveTask = onRemoveTask,
                    onOpenBook = onOpenBook,
                    onOpenBookDetail = onOpenBookDetail,
                )
            }
        }
    }
}

private fun LazyListScope.transferTaskGroup(
    keyPrefix: String,
    tasks: List<TransferTask>,
    bottomSpacing: Dp,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onCancelTask: (String) -> Unit,
    onRetryTask: (String) -> Unit,
    onRemoveTask: (String) -> Unit,
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
) {
    segmentedGroup(
        keyPrefix = keyPrefix,
        bottomSpacing = bottomSpacing,
        animateItems = true,
    ) {
        items(
            items = tasks,
            key = { it.taskId }
        ) { task ->
            TransferTaskRow(
                task = task,
                onPause = { onPauseTask(task.taskId) },
                onResume = { onResumeTask(task.taskId) },
                onCancel = { onCancelTask(task.taskId) },
                onRetry = { onRetryTask(task.taskId) },
                onRemove = { onRemoveTask(task.taskId) },
                onOpenBook = onOpenBook,
                onOpenBookDetail = onOpenBookDetail,
            )
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeader(
            title = title,
            animateNumbers = true,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onActionClick) {
            Text(text = actionLabel)
        }
    }
}

private data class SummaryCardPalette(
    val container: Color,
    val content: Color,
    val accent: Color,
    val onAccent: Color,
    val badgeContainer: Color,
    val badgeContent: Color,
    val track: Color,
)

@Composable
private fun rememberSummaryCardPalette(mode: TransferSummaryMode): SummaryCardPalette {
    val scheme = MaterialTheme.colorScheme
    val targetContainer = when (mode) {
        TransferSummaryMode.Running -> scheme.primaryContainer
        TransferSummaryMode.WaitingForWifi -> scheme.tertiaryContainer
        TransferSummaryMode.Paused -> scheme.secondaryContainer
        TransferSummaryMode.Failed -> scheme.errorContainer
        TransferSummaryMode.Completed -> scheme.surfaceBright
    }
    val targetContent = when (mode) {
        TransferSummaryMode.Running -> scheme.onPrimaryContainer
        TransferSummaryMode.WaitingForWifi -> scheme.onTertiaryContainer
        TransferSummaryMode.Paused -> scheme.onSecondaryContainer
        TransferSummaryMode.Failed -> scheme.onErrorContainer
        TransferSummaryMode.Completed -> scheme.onSurface
    }
    val targetAccent = when (mode) {
        TransferSummaryMode.Completed -> scheme.primary
        else -> targetContent
    }
    val targetOnAccent = when (mode) {
        TransferSummaryMode.Completed -> scheme.onPrimary
        else -> targetContainer
    }
    val targetBadgeContainer = if (mode == TransferSummaryMode.Completed) scheme.primaryContainer else targetAccent
    val targetBadgeContent = if (mode == TransferSummaryMode.Completed) scheme.onPrimaryContainer else targetOnAccent

    val container by animateColorAsState(targetContainer, label = "summary_container")
    val content by animateColorAsState(targetContent, label = "summary_content")
    val accent by animateColorAsState(targetAccent, label = "summary_accent")
    val onAccent by animateColorAsState(targetOnAccent, label = "summary_on_accent")
    val badgeContainer by animateColorAsState(targetBadgeContainer, label = "summary_badge_container")
    val badgeContent by animateColorAsState(targetBadgeContent, label = "summary_badge_content")

    return SummaryCardPalette(
        container = container,
        content = content,
        accent = accent,
        onAccent = onAccent,
        badgeContainer = badgeContainer,
        badgeContent = badgeContent,
        track = content.copy(alpha = 0.16f),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferSummaryCard(
    snapshot: TransferSnapshot,
    mode: TransferSummaryMode,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onRequestCancelAll: () -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearFailed: () -> Unit,
    onClearCompleted: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = rememberSummaryCardPalette(mode)

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = palette.container,
        contentColor = palette.content,
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = mode,
            transitionSpec = { MotionTokens.crossfadeTransition() },
            label = "transfer_summary_mode",
        ) { targetMode ->
            if (targetMode == TransferSummaryMode.Completed) {
                CompletedSummaryBanner(
                    snapshot = snapshot,
                    palette = palette,
                    onClearCompleted = onClearCompleted,
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    TransferSummaryHeader(
                        snapshot = snapshot,
                        mode = targetMode,
                        palette = palette,
                    )

                    if (targetMode.hasProgressBar) {
                        TransferSummaryProgress(
                            snapshot = snapshot,
                            isRunning = targetMode == TransferSummaryMode.Running,
                            palette = palette,
                        )
                    }

                    TransferSummaryActions(
                        mode = targetMode,
                        palette = palette,
                        onPauseAll = onPauseAll,
                        onResumeAll = onResumeAll,
                        onRequestCancelAll = onRequestCancelAll,
                        onRetryAllFailed = onRetryAllFailed,
                        onClearFailed = onClearFailed,
                        onUseMobileData = { onWifiOnlyChange(false) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletedSummaryBanner(
    snapshot: TransferSnapshot,
    palette: SummaryCardPalette,
    onClearCompleted: () -> Unit,
) {
    val count = snapshot.completedCount.coerceAtLeast(snapshot.tasks.size)
    val subtitle = buildString {
        if (snapshot.completedTotalBytes > 0L) {
            append(snapshot.completedTotalBytes.formatFileSize())
            append(" · ")
        }
        append(stringResource(R.string.transfers_summary_completed_subtitle))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SummaryStatusBadge(
            icon = AperireIcons.CheckCircle,
            containerColor = palette.badgeContainer,
            iconTint = palette.badgeContent,
        )
        Column(modifier = Modifier.weight(1f)) {
            AperireTickerText(
                text = stringResource(R.string.transfers_summary_completed, count),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.content,
                label = "transfers_summary_completed_title",
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FilledTonalButton(
            onClick = onClearCompleted,
            shape = PillShape,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp),
        ) {
            Text(text = stringResource(R.string.transfers_action_clear))
        }
    }
}

@Composable
private fun TransferSummaryHeader(
    snapshot: TransferSnapshot,
    mode: TransferSummaryMode,
    palette: SummaryCardPalette,
) {
    val summaryTitle = resolveSummaryTitle(snapshot, mode)
    val highlightLine = resolveSummaryHighlightLine(snapshot, mode)
    val metricsLine = resolveSummaryMetricsLine(snapshot, mode)
    val rawProgress = snapshot.overallProgress

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SummaryStatusBadge(
            icon = resolveSummaryIcon(snapshot, mode),
            containerColor = palette.badgeContainer,
            iconTint = palette.badgeContent,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AperireTickerText(
                text = summaryTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.content,
                label = "transfers_summary_title_ticker",
            )
            if (highlightLine != null) {
                Text(
                    text = highlightLine,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = palette.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (metricsLine != null) {
                Text(
                    text = metricsLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.content.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (mode.hasProgressBar && rawProgress != null) {
            AperireTickerText(
                text = "${(rawProgress.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = palette.accent,
                label = "transfers_summary_percent_ticker",
            )
        }
    }
}

@Composable
private fun SummaryStatusBadge(
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = Modifier.size(42.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferSummaryProgress(
    snapshot: TransferSnapshot,
    isRunning: Boolean,
    palette: SummaryCardPalette,
) {
    val rawProgress = snapshot.overallProgress
    val animatedProgressState = animateFloatAsState(
        targetValue = (rawProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "summary_progress",
    )
    val summaryWaveAmplitudeState = animateFloatAsState(
        targetValue = if (isRunning) LINEAR_WAVE_AMPLITUDE else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "summary_wave_amplitude",
    )

    if (isRunning && rawProgress == null) {
        LinearWavyProgressIndicator(
            color = palette.accent,
            trackColor = palette.track,
            wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
            waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
            amplitude = LINEAR_WAVE_AMPLITUDE,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        LinearWavyProgressIndicator(
            progress = { animatedProgressState.value },
            color = palette.accent,
            trackColor = palette.track,
            wavelength = LINEAR_DETERMINATE_WAVELENGTH,
            waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
            amplitude = { summaryWaveAmplitudeState.value },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TransferNetworkPolicyMenu(
    expanded: Boolean,
    wifiOnly: Boolean,
    onSelectWifiOnly: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    MaterialTheme(shapes = Shapes(), typography = Typography()) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShapes(),
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                MenuDefaults.DropdownMenuGroupLabel(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.transfers_menu_network_title))
                }
                val items = listOf(
                    R.string.transfers_wifi_only to true,
                    R.string.transfers_network_allow_mobile to false,
                )
                items.forEachIndexed { index, (titleRes, wifiOnlyOption) ->
                    SelectableDropdownMenuItem(
                        text = { Text(stringResource(titleRes)) },
                        selected = wifiOnly == wifiOnlyOption,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onSelectWifiOnly(wifiOnlyOption)
                        },
                        shapes = MenuDefaults.itemShape(index = index, count = items.size),
                        leadingIcon = {
                            Icon(
                                imageVector = if (wifiOnlyOption) AperireIcons.Wifi else AperireIcons.CellWifi,
                                contentDescription = null,
                                modifier = Modifier.size(MenuDefaults.LeadingIconSize),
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

@Composable
private fun TransferSummaryActions(
    mode: TransferSummaryMode,
    palette: SummaryCardPalette,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onRequestCancelAll: () -> Unit,
    onRetryAllFailed: () -> Unit,
    onClearFailed: () -> Unit,
    onUseMobileData: () -> Unit,
) {
    if (mode == TransferSummaryMode.Failed) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onRetryAllFailed,
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.transfers_action_retry_all))
            }

            Surface(
                onClick = onClearFailed,
                shape = PillShape,
                color = palette.content.copy(alpha = 0.10f),
                contentColor = palette.content,
                modifier = Modifier.height(40.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.transfers_action_clear),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        return
    }

    val isRunning = mode == TransferSummaryMode.Running
    val isWaitingForWifi = mode == TransferSummaryMode.WaitingForWifi
    val primaryOnClick = when {
        isRunning -> onPauseAll
        isWaitingForWifi -> onUseMobileData
        else -> onResumeAll
    }
    val primaryIcon = when {
        isRunning -> AperireIcons.Pause
        else -> AperireIcons.PlayArrow
    }
    val primaryLabel = when {
        isRunning -> stringResource(R.string.transfers_action_pause_all)
        isWaitingForWifi -> stringResource(R.string.transfers_action_use_mobile_data)
        else -> stringResource(R.string.transfers_action_resume_all)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = primaryOnClick,
            shape = PillShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier
                .weight(1f)
                .height(40.dp),
        ) {
            Icon(
                imageVector = primaryIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = primaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val cancelLabel = stringResource(R.string.transfers_action_cancel_all)
        Surface(
            onClick = onRequestCancelAll,
            shape = CircleShape,
            color = palette.content.copy(alpha = 0.08f),
            modifier = Modifier
                .size(40.dp)
                .semantics {
                    contentDescription = cancelLabel
                    role = Role.Button
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AperireIcons.Close,
                    contentDescription = null,
                    tint = palette.content.copy(alpha = 0.84f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun resolveSummaryMode(snapshot: TransferSnapshot): TransferSummaryMode? = when {
    snapshot.tasks.isEmpty() -> null
    snapshot.isAnyRunning -> TransferSummaryMode.Running
    snapshot.isWaitingForWifi -> TransferSummaryMode.WaitingForWifi
    snapshot.isAnyPaused -> TransferSummaryMode.Paused
    snapshot.failedCount > 0 -> TransferSummaryMode.Failed
    else -> TransferSummaryMode.Completed
}

private fun resolveSummaryIcon(snapshot: TransferSnapshot, mode: TransferSummaryMode): ImageVector = when (mode) {
    TransferSummaryMode.Running -> when {
        snapshot.activeDirectionCount > 1 -> AperireIcons.SwapVert
        snapshot.hasRunningUploads -> AperireIcons.CloudUpload
        snapshot.hasRunningLocalImports -> AperireIcons.LibraryAdd
        else -> AperireIcons.CloudDownload
    }
    TransferSummaryMode.WaitingForWifi -> AperireIcons.Wifi
    TransferSummaryMode.Paused -> AperireIcons.Pause
    TransferSummaryMode.Failed -> AperireIcons.ErrorOutline
    TransferSummaryMode.Completed -> AperireIcons.CheckCircle
}

@Composable
private fun resolveSummaryTitle(snapshot: TransferSnapshot, mode: TransferSummaryMode): String {
    val doneCount = snapshot.activeBatchDoneCount
    val totalCount = snapshot.activeBatchTotalCount
    return when (mode) {
        TransferSummaryMode.Running -> when {
            snapshot.activeDirectionCount > 1 ->
                stringResource(R.string.transfers_summary_transferring, doneCount, totalCount)
            snapshot.hasRunningUploads ->
                stringResource(R.string.transfers_summary_uploading, doneCount, totalCount)
            snapshot.hasRunningLocalImports ->
                stringResource(R.string.transfers_summary_importing, doneCount, totalCount)
            else ->
                stringResource(R.string.transfers_summary_downloading, doneCount, totalCount)
        }
        TransferSummaryMode.WaitingForWifi ->
            stringResource(R.string.transfers_summary_waiting_wifi, snapshot.pausedCount)
        TransferSummaryMode.Paused ->
            stringResource(R.string.transfers_summary_paused, snapshot.pausedCount)
        TransferSummaryMode.Failed ->
            stringResource(R.string.transfers_summary_failed, snapshot.failedCount)
        TransferSummaryMode.Completed ->
            stringResource(R.string.transfers_summary_completed, snapshot.completedCount)
    }
}

@Composable
private fun resolveSummaryHighlightLine(snapshot: TransferSnapshot, mode: TransferSummaryMode): String? = when (mode) {
    TransferSummaryMode.Running -> {
        val parts = mutableListOf<String>()
        if (snapshot.bytesPerSecond > 0L) {
            parts.add("${snapshot.bytesPerSecond.formatFileSize()}/s")
            snapshot.estimatedRemainingSeconds?.let { eta ->
                parts.add(formatEtaDuration(eta))
            }
        }
        if (snapshot.wifiOnly && snapshot.hasNetworkTasks) {
            parts.add(stringResource(R.string.transfers_wifi_only))
        }
        parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
    TransferSummaryMode.WaitingForWifi -> stringResource(R.string.transfers_wifi_only_waiting_hint)
    TransferSummaryMode.Paused -> if (snapshot.wifiOnly && snapshot.hasNetworkTasks) {
        stringResource(R.string.transfers_wifi_only)
    } else {
        null
    }
    TransferSummaryMode.Failed -> stringResource(R.string.transfers_summary_failed_hint)
    TransferSummaryMode.Completed -> null
}

@Composable
private fun resolveSummaryMetricsLine(snapshot: TransferSnapshot, mode: TransferSummaryMode): String? {
    if (mode == TransferSummaryMode.Completed) return null
    val parts = mutableListOf<String>()
    if (snapshot.determinateBatchTotalBytes > 0L) {
        parts.add(
            "${snapshot.determinateBatchTransferredBytes.formatFileSize()} / " +
                snapshot.determinateBatchTotalBytes.formatFileSize()
        )
    }
    if (snapshot.batchTotalUnits > 0) {
        parts.add(
            stringResource(
                R.string.discover_transfer_units_progress,
                snapshot.batchCompletedUnits,
                snapshot.batchTotalUnits,
            )
        )
    }
    if (mode == TransferSummaryMode.Running && snapshot.bytesPerSecond <= 0L) {
        val queuedCount = snapshot.tasks.count { it.status == TransferStatus.Queued }
        if (queuedCount > 0) {
            parts.add(stringResource(R.string.transfers_summary_meta_queued, queuedCount))
        }
    }
    if (mode != TransferSummaryMode.Failed && snapshot.failedCount > 0) {
        parts.add(stringResource(R.string.transfers_summary_meta_failed, snapshot.failedCount))
    }
    if (mode == TransferSummaryMode.Failed && snapshot.completedCount > 0) {
        parts.add(stringResource(R.string.transfers_summary_completed, snapshot.completedCount))
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun formatEtaDuration(seconds: Long): String {
    val clamped = seconds.coerceAtLeast(1L)
    return when {
        clamped < SECONDS_PER_MINUTE ->
            stringResource(R.string.transfers_summary_eta_seconds, clamped.toInt())
        clamped < SECONDS_PER_HOUR -> {
            val minutes = ((clamped + SECONDS_PER_MINUTE - 1L) / SECONDS_PER_MINUTE).toInt()
            stringResource(R.string.transfers_summary_eta_minutes, minutes)
        }
        else -> {
            val hours = (clamped / SECONDS_PER_HOUR).toInt()
            val minutes = ((clamped % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE).toInt()
            stringResource(R.string.transfers_summary_eta_hours, hours, minutes)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferTaskRow(
    task: TransferTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
) {
    val isUpload = task.direction == TransferDirection.Upload
    val isLocalImport = task.direction == TransferDirection.LocalImport
    val serviceLabel = task.extensionDownload?.extensionName ?: when (task.serviceType) {
        CloudServiceType.WebDAV -> stringResource(R.string.cloud_import_source_webdav)
        CloudServiceType.S3 -> stringResource(R.string.cloud_import_source_s3)
        CloudServiceType.GoogleDrive -> stringResource(R.string.cloud_import_source_google_drive)
        CloudServiceType.OneDrive -> stringResource(R.string.cloud_import_source_onedrive)
        null -> stringResource(R.string.transfers_source_local)
    }

    val statusSubtitle = when (task.status) {
        TransferStatus.Queued -> {
            val queuedText = when (task.direction) {
                TransferDirection.Upload -> stringResource(R.string.transfers_status_queued_upload)
                TransferDirection.LocalImport -> stringResource(R.string.transfers_status_queued_import)
                TransferDirection.Download -> stringResource(R.string.transfers_status_queued_download)
            }
            "$serviceLabel · $queuedText"
        }
        TransferStatus.Downloading -> {
            val progressText = if (task.isUnitProgress) {
                stringResource(
                    R.string.discover_transfer_units_progress,
                    task.completedUnits,
                    task.totalUnits,
                )
            } else {
                formatTransferBytesText(
                    transferred = task.transferredBytes,
                    total = task.totalBytes,
                    fallback = stringResource(R.string.transfers_status_downloading)
                )
            }
            "$serviceLabel · $progressText"
        }
        TransferStatus.Uploading -> {
            val bytesText = formatTransferBytesText(
                transferred = task.transferredBytes,
                total = task.totalBytes,
                fallback = stringResource(R.string.transfers_status_uploading)
            )
            "$serviceLabel · $bytesText"
        }
        TransferStatus.Importing -> {
            val importingLabel = if (task.extensionDownload != null) {
                stringResource(R.string.discover_transfer_building_epub)
            } else {
                stringResource(R.string.transfers_status_importing)
            }
            "$serviceLabel · $importingLabel"
        }
        TransferStatus.Paused -> {
            val pausedLabel = stringResource(R.string.transfers_status_paused)
            when {
                task.isUnitProgress && task.completedUnits > 0 -> {
                    val unitsText = stringResource(
                        R.string.discover_transfer_units_progress,
                        task.completedUnits,
                        task.totalUnits,
                    )
                    "$serviceLabel · $pausedLabel · $unitsText"
                }
                task.totalBytes > 0L && task.transferredBytes > 0L ->
                    "$serviceLabel · $pausedLabel · ${task.transferredBytes.formatFileSize()} / ${task.totalBytes.formatFileSize()}"
                else -> "$serviceLabel · $pausedLabel"
            }
        }
        TransferStatus.Completed -> {
            val completedLabel = if (isUpload) {
                stringResource(R.string.transfers_status_uploaded)
            } else {
                stringResource(R.string.transfers_status_imported)
            }
            val sizePart = if (task.totalBytes > 0L) " · ${task.totalBytes.formatFileSize()}" else ""
            "$serviceLabel · $completedLabel$sizePart"
        }
        TransferStatus.Failed -> {
            val reason = task.errorMessage?.takeIf { it.isNotBlank() }
                ?: when (task.direction) {
                    TransferDirection.Upload -> stringResource(R.string.transfers_status_upload_failed)
                    TransferDirection.LocalImport -> stringResource(R.string.transfers_status_import_failed)
                    TransferDirection.Download -> stringResource(R.string.transfers_status_download_failed)
                }
            "$serviceLabel · $reason"
        }
        TransferStatus.Cancelled -> "$serviceLabel · ${stringResource(R.string.transfers_status_cancelled)}"
    }

    val leadingContainerColor = when (task.status) {
        TransferStatus.Completed -> MaterialTheme.colorScheme.primaryContainer
        TransferStatus.Failed -> MaterialTheme.colorScheme.errorContainer
        TransferStatus.Paused -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val leadingIconTint = when (task.status) {
        TransferStatus.Completed -> MaterialTheme.colorScheme.onPrimaryContainer
        TransferStatus.Failed -> MaterialTheme.colorScheme.onErrorContainer
        TransferStatus.Paused -> MaterialTheme.colorScheme.onSecondaryContainer
        TransferStatus.Downloading,
        TransferStatus.Uploading,
        TransferStatus.Importing -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val leadingIcon = when (task.status) {
        TransferStatus.Completed -> AperireIcons.Check
        TransferStatus.Failed -> AperireIcons.ErrorOutline
        TransferStatus.Paused -> AperireIcons.Pause
        TransferStatus.Queued -> AperireIcons.Schedule
        TransferStatus.Importing -> AperireIcons.LibraryAdd
        TransferStatus.Downloading -> AperireIcons.CloudDownload
        TransferStatus.Uploading -> AperireIcons.CloudUpload
        TransferStatus.Cancelled -> when (task.direction) {
            TransferDirection.Upload -> AperireIcons.CloudUpload
            TransferDirection.LocalImport -> AperireIcons.LibraryAdd
            TransferDirection.Download -> AperireIcons.CloudDownload
        }
    }

    ExpressiveSegmentedListItem(
        onClick = {
            val bookId = task.bookId
            if (task.status == TransferStatus.Completed && bookId != null) {
                onOpenBookDetail(bookId)
            }
        },
        leadingContent = {
            Surface(
                shape = CircleShape,
                color = leadingContainerColor,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = leadingIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        },
        content = {
            Text(
                text = task.displayTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = statusSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == TransferStatus.Failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                when (task.status) {
                    TransferStatus.Downloading,
                    TransferStatus.Uploading -> {
                        val p = task.progress
                        if (p != null) {
                            val animProgressState = animateFloatAsState(
                                targetValue = p,
                                animationSpec = MotionTokens.SmoothPlacementFloat,
                                label = "task_progress_${task.taskId}"
                            )
                            LinearWavyProgressIndicator(
                                progress = { animProgressState.value },
                                wavelength = LINEAR_DETERMINATE_WAVELENGTH,
                                waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
                                amplitude = { LINEAR_WAVE_AMPLITUDE },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearWavyProgressIndicator(
                                wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                                waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                                amplitude = LINEAR_WAVE_AMPLITUDE,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    TransferStatus.Importing -> {
                        LinearWavyProgressIndicator(
                            wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                            waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                            amplitude = LINEAR_WAVE_AMPLITUDE,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    TransferStatus.Paused -> if (!isLocalImport) {
                        val p = task.progress ?: 0f
                        LinearWavyProgressIndicator(
                            progress = { p },
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            wavelength = LINEAR_DETERMINATE_WAVELENGTH,
                            waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
                            amplitude = { 0f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> Unit
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (task.status) {
                    TransferStatus.Queued,
                    TransferStatus.Downloading,
                    TransferStatus.Uploading -> {
                        IconButton(onClick = onPause) {
                            Icon(
                                imageVector = AperireIcons.Pause,
                                contentDescription = stringResource(R.string.transfers_action_pause),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.transfers_action_cancel),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    TransferStatus.Importing -> Unit
                    TransferStatus.Paused -> {
                        IconButton(onClick = onResume) {
                            Icon(
                                imageVector = AperireIcons.PlayArrow,
                                contentDescription = stringResource(R.string.transfers_action_resume),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.transfers_action_cancel),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    TransferStatus.Failed,
                    TransferStatus.Cancelled -> {
                        IconButton(onClick = onRetry) {
                            Icon(
                                imageVector = AperireIcons.Refresh,
                                contentDescription = stringResource(R.string.transfers_action_retry),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.transfers_action_remove),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                    TransferStatus.Completed -> {
                        task.bookId?.let { bookId ->
                            IconButton(onClick = { onOpenBook(bookId) }) {
                                Icon(
                                    imageVector = AperireIcons.MenuBook,
                                    contentDescription = stringResource(R.string.transfers_action_open_book),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(onClick = onRemove) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.transfers_action_remove),
                                tint = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

private class PartitionedTransferTasks(
    val running: List<TransferTask>,
    val paused: List<TransferTask>,
    val failed: List<TransferTask>,
    val finished: List<TransferTask>,
) {
    val isEmpty: Boolean
        get() = running.isEmpty() && paused.isEmpty() && failed.isEmpty() && finished.isEmpty()
}

private fun partitionTransferTasks(
    tasks: List<TransferTask>,
    filter: TransferFilter,
): PartitionedTransferTasks {
    val running = ArrayList<TransferTask>()
    val paused = ArrayList<TransferTask>()
    val failed = ArrayList<TransferTask>()
    val finished = ArrayList<TransferTask>()
    for (task in tasks) {
        val matches = when (filter) {
            TransferFilter.All -> true
            TransferFilter.LocalImports -> task.direction == TransferDirection.LocalImport
            TransferFilter.Downloads -> task.direction == TransferDirection.Download
            TransferFilter.Uploads -> task.direction == TransferDirection.Upload
        }
        if (!matches) continue
        when {
            task.status.isRunning -> running.add(task)
            task.status == TransferStatus.Paused -> paused.add(task)
            task.status == TransferStatus.Failed -> failed.add(task)
            task.status == TransferStatus.Completed || task.status == TransferStatus.Cancelled -> finished.add(task)
        }
    }
    return PartitionedTransferTasks(running, paused, failed, finished)
}

private fun formatTransferBytesText(
    transferred: Long,
    total: Long,
    fallback: String,
): String = when {
    total > 0L -> "${transferred.formatFileSize()} / ${total.formatFileSize()}"
    transferred > 0L -> transferred.formatFileSize()
    else -> fallback
}

@Composable
private fun TransfersPreviewShell(snapshot: TransferSnapshot) {
    AperireTheme {
        TransfersContent(
            snapshot = snapshot,
            onBack = {},
            onPauseTask = {},
            onResumeTask = {},
            onCancelTask = {},
            onRetryTask = {},
            onRemoveTask = {},
            onPauseAll = {},
            onResumeAll = {},
            onCancelAll = {},
            onRetryAllFailed = {},
            onClearCompleted = {},
            onClearFailed = {},
            onWifiOnlyChange = {},
            onOpenBook = {},
            onOpenBookDetail = {},
        )
    }
}

private fun sampleActiveMixedSnapshot(): TransferSnapshot = TransferSnapshot(
    tasks = listOf(
        TransferTask(
            taskId = "dl-webdav",
            direction = TransferDirection.Download,
            fileName = "The Three-Body Problem.epub",
            displayTitle = "三体：地球往事",
            serviceType = CloudServiceType.WebDAV,
            totalBytes = 12_800_000L,
            transferredBytes = 7_936_000L,
            status = TransferStatus.Downloading,
        ),
        TransferTask(
            taskId = "dl-ext",
            direction = TransferDirection.Download,
            fileName = "Ascendance of a Bookworm.epub",
            displayTitle = "爱书的下克上",
            extensionDownload = ExtensionDownloadSpec(
                extensionId = "org.example.novels",
                extensionName = "Syosetsu",
                remoteWorkId = "n4830bu",
                remoteUrl = "https://example.org/n4830bu",
            ),
            totalUnits = 42,
            completedUnits = 18,
            status = TransferStatus.Downloading,
        ),
        TransferTask(
            taskId = "ul-s3",
            direction = TransferDirection.Upload,
            fileName = "Dune.epub",
            displayTitle = "沙丘",
            serviceType = CloudServiceType.S3,
            bookId = 101L,
            totalBytes = 8_400_000L,
            transferredBytes = 3_192_000L,
            status = TransferStatus.Uploading,
        ),
        TransferTask(
            taskId = "local-importing",
            direction = TransferDirection.LocalImport,
            fileName = "No Longer Human.epub",
            displayTitle = "人间失格",
            totalBytes = 2_100_000L,
            status = TransferStatus.Importing,
        ),
        TransferTask(
            taskId = "local-queued",
            direction = TransferDirection.LocalImport,
            fileName = "Snow Country.txt",
            displayTitle = "雪国",
            totalBytes = 940_000L,
            status = TransferStatus.Queued,
        ),
        TransferTask(
            taskId = "done-1",
            direction = TransferDirection.Download,
            fileName = "Project Hail Mary.epub",
            displayTitle = "挽救计划",
            serviceType = CloudServiceType.GoogleDrive,
            bookId = 102L,
            totalBytes = 5_600_000L,
            transferredBytes = 5_600_000L,
            status = TransferStatus.Completed,
        ),
    ),
    activeBatchTaskIds = setOf("dl-webdav", "dl-ext", "ul-s3", "local-importing", "local-queued", "done-1"),
    bytesPerSecond = 3_560_000L,
    estimatedRemainingSeconds = 14L,
    wifiOnly = true,
)

private fun samplePausedAndFailedSnapshot(): TransferSnapshot = TransferSnapshot(
    tasks = listOf(
        TransferTask(
            taskId = "paused-gdrive",
            direction = TransferDirection.Download,
            fileName = "Hyperion.epub",
            displayTitle = "海伯利安",
            serviceType = CloudServiceType.GoogleDrive,
            totalBytes = 32_000_000L,
            transferredBytes = 14_200_000L,
            status = TransferStatus.Paused,
        ),
        TransferTask(
            taskId = "paused-ext",
            direction = TransferDirection.Download,
            fileName = "Spice and Wolf.epub",
            displayTitle = "狼与香辛料",
            extensionDownload = ExtensionDownloadSpec(
                extensionId = "org.example.novels",
                extensionName = "Kakuyomu",
                remoteWorkId = "w1024",
                remoteUrl = "https://example.org/w1024",
            ),
            totalUnits = 30,
            completedUnits = 11,
            status = TransferStatus.Paused,
        ),
        TransferTask(
            taskId = "failed-onedrive",
            direction = TransferDirection.Upload,
            fileName = "Foundation.epub",
            displayTitle = "基地",
            serviceType = CloudServiceType.OneDrive,
            bookId = 201L,
            status = TransferStatus.Failed,
            errorMessage = "HTTP 401: Access token expired",
        ),
        TransferTask(
            taskId = "failed-local",
            direction = TransferDirection.LocalImport,
            fileName = "Solaris.epub",
            displayTitle = "索拉里斯星",
            status = TransferStatus.Failed,
            errorMessage = "File access permission expired. Select the file again.",
        ),
        TransferTask(
            taskId = "done-local",
            direction = TransferDirection.LocalImport,
            fileName = "1984.epub",
            displayTitle = "一九八四",
            bookId = 202L,
            totalBytes = 1_850_000L,
            transferredBytes = 1_850_000L,
            status = TransferStatus.Completed,
        ),
        TransferTask(
            taskId = "cancelled-dav",
            direction = TransferDirection.Download,
            fileName = "Neuromancer.epub",
            displayTitle = "神经漫游者",
            serviceType = CloudServiceType.WebDAV,
            status = TransferStatus.Cancelled,
        ),
    ),
    activeBatchTaskIds = setOf("paused-gdrive", "paused-ext", "failed-onedrive", "failed-local"),
    hasUnacknowledgedErrors = true,
)

private fun sampleWaitingForWifiSnapshot(): TransferSnapshot = TransferSnapshot(
    tasks = listOf(
        TransferTask(
            taskId = "wifi-dl-1",
            direction = TransferDirection.Download,
            fileName = "The Lord of the Rings.epub",
            displayTitle = "指环王：魔戒再现",
            serviceType = CloudServiceType.WebDAV,
            totalBytes = 48_000_000L,
            transferredBytes = 19_200_000L,
            status = TransferStatus.Paused,
        ),
        TransferTask(
            taskId = "wifi-ul-1",
            direction = TransferDirection.Upload,
            fileName = "Crime and Punishment.epub",
            displayTitle = "罪与罚",
            serviceType = CloudServiceType.S3,
            bookId = 401L,
            totalBytes = 12_500_000L,
            transferredBytes = 0L,
            status = TransferStatus.Paused,
        ),
    ),
    activeBatchTaskIds = setOf("wifi-dl-1", "wifi-ul-1"),
    wifiOnly = true,
    isWaitingForWifi = true,
)

private fun sampleFailedOnlySnapshot(): TransferSnapshot = TransferSnapshot(
    tasks = listOf(
        TransferTask(
            taskId = "fail-1",
            direction = TransferDirection.Upload,
            fileName = "Foundation.epub",
            displayTitle = "基地",
            serviceType = CloudServiceType.OneDrive,
            bookId = 501L,
            status = TransferStatus.Failed,
            errorMessage = "HTTP 401: Access token expired",
        ),
        TransferTask(
            taskId = "fail-2",
            direction = TransferDirection.Download,
            fileName = "Snow Crash.epub",
            displayTitle = "雪崩",
            serviceType = CloudServiceType.WebDAV,
            status = TransferStatus.Failed,
            errorMessage = "Connection timed out",
        ),
        TransferTask(
            taskId = "fail-done-1",
            direction = TransferDirection.LocalImport,
            fileName = "1984.epub",
            displayTitle = "一九八四",
            bookId = 502L,
            totalBytes = 1_850_000L,
            transferredBytes = 1_850_000L,
            status = TransferStatus.Completed,
        ),
    ),
    hasUnacknowledgedErrors = true,
)

private fun sampleAllCompletedSnapshot(): TransferSnapshot = TransferSnapshot(
    tasks = listOf(
        TransferTask(
            taskId = "ok-1",
            direction = TransferDirection.Download,
            fileName = "Project Hail Mary.epub",
            displayTitle = "挽救计划",
            serviceType = CloudServiceType.GoogleDrive,
            bookId = 601L,
            totalBytes = 5_600_000L,
            transferredBytes = 5_600_000L,
            status = TransferStatus.Completed,
        ),
        TransferTask(
            taskId = "ok-2",
            direction = TransferDirection.LocalImport,
            fileName = "1Q84.epub",
            displayTitle = "1Q84",
            bookId = 602L,
            totalBytes = 6_800_000L,
            transferredBytes = 6_800_000L,
            status = TransferStatus.Completed,
        ),
        TransferTask(
            taskId = "ok-3",
            direction = TransferDirection.Upload,
            fileName = "Dune.epub",
            displayTitle = "沙丘",
            serviceType = CloudServiceType.S3,
            bookId = 603L,
            totalBytes = 8_400_000L,
            transferredBytes = 8_400_000L,
            status = TransferStatus.Completed,
        ),
    ),
)

private fun sampleLocalImportOnlySnapshot(): TransferSnapshot = TransferSnapshot(
    tasks = listOf(
        TransferTask(
            taskId = "loc-1",
            direction = TransferDirection.LocalImport,
            fileName = "Norwegian Wood.epub",
            displayTitle = "挪威的森林",
            totalBytes = 3_400_000L,
            status = TransferStatus.Importing,
        ),
        TransferTask(
            taskId = "loc-2",
            direction = TransferDirection.LocalImport,
            fileName = "Kafka on the Shore.epub",
            displayTitle = "海边的卡夫卡",
            totalBytes = 4_200_000L,
            status = TransferStatus.Queued,
        ),
        TransferTask(
            taskId = "loc-3",
            direction = TransferDirection.LocalImport,
            fileName = "1Q84.epub",
            displayTitle = "1Q84",
            bookId = 301L,
            totalBytes = 6_800_000L,
            transferredBytes = 6_800_000L,
            status = TransferStatus.Completed,
        ),
    ),
    activeBatchTaskIds = setOf("loc-1", "loc-2", "loc-3"),
)

@Preview(name = "Empty - Light", showBackground = true, widthDp = 411, heightDp = 820)
@Preview(
    name = "Empty - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 820,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TransfersEmptyPreview() {
    TransfersPreviewShell(TransferSnapshot())
}

@Preview(name = "Active Mixed - Light", showBackground = true, widthDp = 411, heightDp = 1080)
@Preview(
    name = "Active Mixed - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 1080,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TransfersActiveMixedPreview() {
    TransfersPreviewShell(sampleActiveMixedSnapshot())
}

@Preview(name = "Paused & Failed - Light", showBackground = true, widthDp = 411, heightDp = 1080)
@Preview(
    name = "Paused & Failed - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 1080,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TransfersPausedAndFailedPreview() {
    TransfersPreviewShell(samplePausedAndFailedSnapshot())
}

@Preview(name = "Waiting for Wi-Fi - Light", showBackground = true, widthDp = 411, heightDp = 820)
@Preview(
    name = "Waiting for Wi-Fi - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 820,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TransfersWaitingForWifiPreview() {
    TransfersPreviewShell(sampleWaitingForWifiSnapshot())
}

@Preview(name = "Failed Only - Light", showBackground = true, widthDp = 411, heightDp = 820)
@Preview(
    name = "Failed Only - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 820,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TransfersFailedOnlyPreview() {
    TransfersPreviewShell(sampleFailedOnlySnapshot())
}

@Preview(name = "All Completed - Light", showBackground = true, widthDp = 411, heightDp = 820)
@Preview(
    name = "All Completed - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 820,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TransfersAllCompletedPreview() {
    TransfersPreviewShell(sampleAllCompletedSnapshot())
}

@Preview(name = "Local Imports Only - Light", showBackground = true, widthDp = 411, heightDp = 820)
@Composable
private fun TransfersLocalImportOnlyPreview() {
    TransfersPreviewShell(sampleLocalImportOnlySnapshot())
}
