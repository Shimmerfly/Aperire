package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.book.formatFileSize
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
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
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlin.math.roundToInt

private val LINEAR_DETERMINATE_WAVELENGTH = 36.dp
private val LINEAR_DETERMINATE_WAVE_SPEED = 16.dp
private val LINEAR_INDETERMINATE_WAVELENGTH = 24.dp
private val LINEAR_INDETERMINATE_WAVE_SPEED = 12.dp
private const val LINEAR_WAVE_AMPLITUDE = 0.8f

private enum class TransferFilter {
    All,
    LocalImports,
    Downloads,
    Uploads;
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
    onOpenBook: (Long) -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedFilter by remember { mutableStateOf(TransferFilter.All) }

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

    AperireScaffold(
        title = stringResource(R.string.transfers_title),
        collapsingTitle = true,
        onBack = onBack,
        actions = {
            if (snapshot.isAnyRunning) {
                IconButton(onClick = onPauseAll) {
                    Icon(
                        imageVector = AperireIcons.Pause,
                        contentDescription = stringResource(R.string.transfers_action_pause_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (snapshot.isAnyPaused) {
                IconButton(onClick = onResumeAll) {
                    Icon(
                        imageVector = AperireIcons.PlayArrow,
                        contentDescription = stringResource(R.string.transfers_action_resume_all),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (snapshot.hasAnyFinished) {
                IconButton(onClick = onClearCompleted) {
                    Icon(
                        imageVector = AperireIcons.DeleteSweep,
                        contentDescription = stringResource(R.string.transfers_action_clear_finished),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                    icon = AperireIcons.CloudDone,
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
            if (snapshot.isAnyRunning || snapshot.isAnyPaused) {
                item(key = "_summary_card") {
                    TransferSummaryCard(
                        snapshot = snapshot,
                        onPauseAll = onPauseAll,
                        onResumeAll = onResumeAll,
                        onCancelAll = onCancelAll,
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
                        variant = ButtonGroupVariant.Standard,
                        customIcon = { filter ->
                            Icon(
                                imageVector = when (filter) {
                                    TransferFilter.All -> AperireIcons.SwapVert
                                    TransferFilter.LocalImports -> AperireIcons.MenuBook
                                    TransferFilter.Downloads -> AperireIcons.Download
                                    TransferFilter.Uploads -> AperireIcons.Upload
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
                            TransferFilter.LocalImports -> AperireIcons.MenuBook
                            TransferFilter.Downloads -> AperireIcons.CloudDownload
                            TransferFilter.Uploads -> AperireIcons.CloudUpload
                            TransferFilter.All -> AperireIcons.CloudDone
                        },
                    )
                }
            }

            if (grouped.running.isNotEmpty()) {
                item(key = "_header_running") {
                    SectionHeader(
                        title = stringResource(R.string.transfers_section_active, grouped.running.size),
                        animateNumbers = true,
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
                    SectionHeaderRow(
                        title = stringResource(R.string.transfers_section_paused, grouped.paused.size),
                        actionLabel = stringResource(R.string.transfers_action_resume_all),
                        onActionClick = onResumeAll,
                    )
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                    SectionHeaderRow(
                        title = stringResource(R.string.transfers_section_completed, grouped.finished.size),
                        actionLabel = stringResource(R.string.transfers_action_clear),
                        onActionClick = onClearCompleted,
                    )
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
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TransferSummaryCard(
    snapshot: TransferSnapshot,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRunning = snapshot.isAnyRunning
    val doneCount = snapshot.activeBatchDoneCount
    val totalCount = snapshot.activeBatchTotalCount
    val rawProgress = snapshot.overallProgress
    val animatedProgressState = animateFloatAsState(
        targetValue = (rawProgress ?: 0f).coerceIn(0f, 1f),
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "summary_progress"
    )
    val summaryWaveAmplitudeState = animateFloatAsState(
        targetValue = if (isRunning) LINEAR_WAVE_AMPLITUDE else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "summary_wave_amplitude"
    )

    val summaryTitle = when {
        !isRunning -> stringResource(R.string.transfers_summary_paused, snapshot.pausedCount)
        snapshot.activeDirectionCount > 1 ->
            stringResource(R.string.transfers_summary_transferring, doneCount, totalCount)
        snapshot.hasRunningUploads ->
            stringResource(R.string.transfers_summary_uploading, doneCount, totalCount)
        snapshot.hasRunningLocalImports ->
            stringResource(R.string.transfers_summary_importing, doneCount, totalCount)
        else ->
            stringResource(R.string.transfers_summary_downloading, doneCount, totalCount)
    }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AperireTickerText(
                        text = summaryTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        label = "transfers_summary_title_ticker",
                    )
                    if (snapshot.batchTotalBytes > 0L) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${snapshot.batchTransferredBytes.formatFileSize()} / ${snapshot.batchTotalBytes.formatFileSize()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (rawProgress != null) {
                    AperireTickerText(
                        text = "${(rawProgress.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        label = "transfers_summary_percent_ticker",
                    )
                }
            }

            if (isRunning && rawProgress == null) {
                LinearWavyProgressIndicator(
                    wavelength = LINEAR_INDETERMINATE_WAVELENGTH,
                    waveSpeed = LINEAR_INDETERMINATE_WAVE_SPEED,
                    amplitude = LINEAR_WAVE_AMPLITUDE,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearWavyProgressIndicator(
                    progress = { animatedProgressState.value },
                    color = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    wavelength = LINEAR_DETERMINATE_WAVELENGTH,
                    waveSpeed = LINEAR_DETERMINATE_WAVE_SPEED,
                    amplitude = { summaryWaveAmplitudeState.value },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = if (isRunning) onPauseAll else onResumeAll,
                    shape = PillShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isRunning) AperireIcons.Pause else AperireIcons.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isRunning) R.string.transfers_action_pause_all
                            else R.string.transfers_action_resume_all
                        )
                    )
                }

                OutlinedButton(
                    onClick = onCancelAll,
                    shape = PillShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.transfers_action_cancel_all))
                }
            }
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
        TransferStatus.Importing -> AperireIcons.MenuBook
        TransferStatus.Downloading -> AperireIcons.CloudDownload
        TransferStatus.Uploading -> AperireIcons.CloudUpload
        TransferStatus.Cancelled -> when (task.direction) {
            TransferDirection.Upload -> AperireIcons.CloudUpload
            TransferDirection.LocalImport -> AperireIcons.Folder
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
