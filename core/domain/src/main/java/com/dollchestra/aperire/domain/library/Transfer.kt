package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.serialization.Serializable

@Serializable
enum class TransferDirection {
    Download,
    Upload,
    LocalImport;
}

@Serializable
data class CloudImportSource(
    val serviceType: CloudServiceType,
    val remoteIdOrPath: String,
    val displayPath: String,
) {
    val canonicalUri: String
        get() = when (serviceType) {
            CloudServiceType.WebDAV -> "webdav://${remoteIdOrPath.trimStart('/')}"
            CloudServiceType.S3 -> "s3://${remoteIdOrPath.trimStart('/')}"
            CloudServiceType.GoogleDrive -> "gdrive://$remoteIdOrPath"
            CloudServiceType.OneDrive -> "onedrive://$remoteIdOrPath"
        }
}

@Serializable
data class CloudUploadDestination(
    val serviceType: CloudServiceType,
    val parentRemoteIdOrPath: String,
    val directoryDisplayPath: String,
    val relativeSubdirectories: List<String> = emptyList(),
) {
    fun resolveDisplayDirectory(): String {
        val cleanSubs = relativeSubdirectories.map { it.trim() }.filter { it.isNotEmpty() }
        return when (serviceType) {
            CloudServiceType.WebDAV,
            CloudServiceType.S3 -> {
                val base = directoryDisplayPath.trim().trimEnd('/')
                val prefix = if (base.isEmpty() || base == "/") "" else base
                if (cleanSubs.isEmpty()) {
                    if (prefix.isEmpty()) "/" else prefix
                } else {
                    "$prefix/${cleanSubs.joinToString("/")}"
                }
            }
            CloudServiceType.GoogleDrive,
            CloudServiceType.OneDrive -> {
                val base = directoryDisplayPath.trim().trimEnd('/')
                when {
                    cleanSubs.isEmpty() -> base
                    base.isEmpty() -> cleanSubs.joinToString(" / ")
                    else -> "$base / ${cleanSubs.joinToString(" / ")}"
                }
            }
        }
    }

    fun resolveDisplayPath(fileName: String): String {
        val cleanName = fileName.trim().trimStart('/')
        val dirPath = resolveDisplayDirectory()
        return when (serviceType) {
            CloudServiceType.WebDAV,
            CloudServiceType.S3 -> {
                if (dirPath.isEmpty() || dirPath == "/") "/$cleanName" else "${dirPath.trimEnd('/')}/$cleanName"
            }
            CloudServiceType.GoogleDrive,
            CloudServiceType.OneDrive -> {
                if (dirPath.isEmpty()) cleanName else "$dirPath / $cleanName"
            }
        }
    }
}

data class CloudDownloadRequest(
    val fileName: String,
    val displayTitle: String,
    val source: CloudImportSource,
    val fileSize: Long = -1L,
    val targetCategoryIds: List<Long> = emptyList(),
)

data class CloudUploadRequest(
    val bookId: Long,
    val fileName: String,
    val displayTitle: String,
    val localFileUri: String,
    val fileSize: Long = -1L,
    val destination: CloudUploadDestination,
)

data class LocalImportRequest(
    val uriString: String,
    val fileName: String,
    val displayTitle: String,
    val fileSize: Long = -1L,
    val knownLastModified: Long = 0L,
    val targetCategoryIds: List<Long> = emptyList(),
    val isReference: Boolean = true,
)

@Serializable
enum class TransferStatus {
    Queued,
    Downloading,
    Uploading,
    Importing,
    Paused,
    Completed,
    Failed,
    Cancelled;

    val isRunning: Boolean
        get() = this == Queued || this == Downloading || this == Uploading || this == Importing

    val isUnfinished: Boolean
        get() = isRunning || this == Paused

    val isTerminal: Boolean
        get() = this == Completed || this == Failed || this == Cancelled
}

@Serializable
data class TransferTask(
    val taskId: String,
    val direction: TransferDirection = TransferDirection.Download,
    val fileName: String,
    val displayTitle: String,
    val serviceType: CloudServiceType? = null,
    val source: CloudImportSource? = null,
    val extensionDownload: ExtensionDownloadSpec? = null,
    val uploadDestination: CloudUploadDestination? = null,
    val bookId: Long? = null,
    val localFileUri: String? = null,
    val knownLastModified: Long = 0L,
    val isReference: Boolean = true,
    val targetCategoryIds: List<Long> = emptyList(),
    val totalBytes: Long = -1L,
    val transferredBytes: Long = 0L,
    val totalUnits: Int = -1,
    val completedUnits: Int = 0,
    val status: TransferStatus = TransferStatus.Queued,
    val errorMessage: String? = null,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    val isUnitProgress: Boolean
        get() = totalUnits > 0

    val progress: Float?
        get() = when (status) {
            TransferStatus.Completed -> 1f
            TransferStatus.Importing -> if (direction == TransferDirection.LocalImport) null else 1f
            TransferStatus.Downloading,
            TransferStatus.Uploading -> ratioProgress()
            TransferStatus.Paused -> {
                if (direction == TransferDirection.LocalImport) 0f else ratioProgress()
            }
            TransferStatus.Queued,
            TransferStatus.Failed,
            TransferStatus.Cancelled -> null
        }

    val remoteDisplayPath: String?
        get() = source?.displayPath
            ?: extensionDownload?.remoteUrl
            ?: uploadDestination?.resolveDisplayPath(fileName)

    internal fun ratioProgress(): Float? = when {
        totalUnits > 0 -> (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f)
        totalBytes > 0L -> (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        else -> null
    }
}

enum class TransferTopBarIndicatorState {
    Hidden,
    Downloading,
    Uploading,
    Importing,
    Bidirectional,
    Paused,
    Completed,
    CompletedWithErrors,
}

private class TransferSnapshotMetrics(
    val runningCount: Int,
    val pausedCount: Int,
    val failedCount: Int,
    val completedCount: Int,
    val finishedCount: Int,
    val hasRunningDownloads: Boolean,
    val hasRunningUploads: Boolean,
    val hasRunningLocalImports: Boolean,
    val hasDownloads: Boolean,
    val hasUploads: Boolean,
    val hasLocalImports: Boolean,
    val activeBatchDoneCount: Int,
    val activeBatchTotalCount: Int,
    val batchTotalBytes: Long,
    val batchTransferredBytes: Long,
    val determinateBatchTotalBytes: Long,
    val determinateBatchTransferredBytes: Long,
    val batchTotalUnits: Int,
    val batchCompletedUnits: Int,
    val completedTotalBytes: Long,
    val overallProgress: Float?,
) {
    companion object {
        val Empty = TransferSnapshotMetrics(
            runningCount = 0,
            pausedCount = 0,
            failedCount = 0,
            completedCount = 0,
            finishedCount = 0,
            hasRunningDownloads = false,
            hasRunningUploads = false,
            hasRunningLocalImports = false,
            hasDownloads = false,
            hasUploads = false,
            hasLocalImports = false,
            activeBatchDoneCount = 0,
            activeBatchTotalCount = 0,
            batchTotalBytes = -1L,
            batchTransferredBytes = 0L,
            determinateBatchTotalBytes = 0L,
            determinateBatchTransferredBytes = 0L,
            batchTotalUnits = 0,
            batchCompletedUnits = 0,
            completedTotalBytes = 0L,
            overallProgress = null,
        )
    }
}

data class TransferSnapshot(
    val tasks: List<TransferTask> = emptyList(),
    val activeBatchTaskIds: Set<String> = emptySet(),
    val batchCompletionToken: Long = 0L,
    val acknowledgedCompletionToken: Long = 0L,
    val hasUnacknowledgedErrors: Boolean = false,
    val bytesPerSecond: Long = 0L,
    val estimatedRemainingSeconds: Long? = null,
    val wifiOnly: Boolean = false,
    val isWaitingForWifi: Boolean = false,
) {
    private val metrics: TransferSnapshotMetrics = computeMetrics()

    val runningTasks: List<TransferTask> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        tasks.filter { it.status.isRunning }
    }

    val pausedTasks: List<TransferTask> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        tasks.filter { it.status == TransferStatus.Paused }
    }

    val failedTasks: List<TransferTask> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        tasks.filter { it.status == TransferStatus.Failed }
    }

    val completedTasks: List<TransferTask> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        tasks.filter { it.status == TransferStatus.Completed }
    }

    val cancelledTasks: List<TransferTask> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        tasks.filter { it.status == TransferStatus.Cancelled }
    }

    val activeBatchTasks: List<TransferTask> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (activeBatchTaskIds.isEmpty()) {
            tasks.filter { it.status.isUnfinished }
        } else {
            tasks.filter { it.taskId in activeBatchTaskIds }
        }
    }

    val isAnyRunning: Boolean get() = metrics.runningCount > 0
    val isAnyPaused: Boolean get() = metrics.pausedCount > 0
    val hasAnyFinished: Boolean get() = metrics.finishedCount > 0
    val runningCount: Int get() = metrics.runningCount
    val pausedCount: Int get() = metrics.pausedCount
    val failedCount: Int get() = metrics.failedCount
    val completedCount: Int get() = metrics.completedCount
    val unfinishedCount: Int get() = metrics.runningCount + metrics.pausedCount
    val isForegroundServiceActive: Boolean get() = metrics.runningCount > 0

    val hasRunningDownloads: Boolean get() = metrics.hasRunningDownloads
    val hasRunningUploads: Boolean get() = metrics.hasRunningUploads
    val hasRunningLocalImports: Boolean get() = metrics.hasRunningLocalImports
    val hasDownloads: Boolean get() = metrics.hasDownloads
    val hasUploads: Boolean get() = metrics.hasUploads
    val hasLocalImports: Boolean get() = metrics.hasLocalImports
    val hasNetworkTasks: Boolean get() = metrics.hasDownloads || metrics.hasUploads

    val activeDirectionCount: Int
        get() = (if (metrics.hasRunningDownloads) 1 else 0) +
            (if (metrics.hasRunningUploads) 1 else 0) +
            (if (metrics.hasRunningLocalImports) 1 else 0)

    val activeBatchDoneCount: Int get() = metrics.activeBatchDoneCount
    val activeBatchTotalCount: Int get() = metrics.activeBatchTotalCount
    val batchTotalBytes: Long get() = metrics.batchTotalBytes
    val batchTransferredBytes: Long get() = metrics.batchTransferredBytes
    val determinateBatchTotalBytes: Long get() = metrics.determinateBatchTotalBytes
    val determinateBatchTransferredBytes: Long get() = metrics.determinateBatchTransferredBytes
    val batchTotalUnits: Int get() = metrics.batchTotalUnits
    val batchCompletedUnits: Int get() = metrics.batchCompletedUnits
    val completedTotalBytes: Long get() = metrics.completedTotalBytes

    /**
     * 当前批次整体进度（`0f..1f`），与 [batchTransferredBytes] / [batchTotalBytes] 对齐；
     * 无确定字节且全为连接/未知长度态（或纯本地导入尚未完成首本）时返回 `null`。
     */
    val overallProgress: Float? get() = metrics.overallProgress

    val indicatorState: TransferTopBarIndicatorState
        get() = when {
            isAnyRunning -> when {
                hasRunningUploads && (hasRunningDownloads || hasRunningLocalImports) ->
                    TransferTopBarIndicatorState.Bidirectional
                hasRunningUploads -> TransferTopBarIndicatorState.Uploading
                hasRunningDownloads -> TransferTopBarIndicatorState.Downloading
                else -> TransferTopBarIndicatorState.Importing
            }
            isAnyPaused -> TransferTopBarIndicatorState.Paused
            hasUnacknowledgedErrors && metrics.failedCount > 0 -> TransferTopBarIndicatorState.CompletedWithErrors
            batchCompletionToken > acknowledgedCompletionToken -> TransferTopBarIndicatorState.Completed
            else -> TransferTopBarIndicatorState.Hidden
        }

    fun activeUploadProgressByBookId(): Map<Long, Float?> {
        if (tasks.isEmpty() || !metrics.hasRunningUploads) return emptyMap()
        val result = HashMap<Long, Float?>()
        for (task in tasks) {
            val isActiveUpload = task.direction == TransferDirection.Upload &&
                (task.status == TransferStatus.Queued || task.status == TransferStatus.Uploading)
            val bookId = if (isActiveUpload) task.bookId else null
            if (bookId != null) {
                val existing = result[bookId]
                val candidate = if (task.status == TransferStatus.Uploading) task.progress else null
                if (!result.containsKey(bookId) || (existing == null && candidate != null)) {
                    result[bookId] = candidate
                }
            }
        }
        return result
    }

    private fun computeMetrics(): TransferSnapshotMetrics {
        if (tasks.isEmpty()) return TransferSnapshotMetrics.Empty
        val acc = TransferMetricsAccumulator(activeBatchTaskIds)
        for (task in tasks) {
            acc.record(task)
        }
        return acc.build()
    }
}

private class TransferMetricsAccumulator(
    private val activeBatchTaskIds: Set<String>,
) {
    private val useExplicitBatch = activeBatchTaskIds.isNotEmpty()
    private var runningCount = 0
    private var pausedCount = 0
    private var failedCount = 0
    private var completedCount = 0
    private var finishedCount = 0
    private var hasRunningDownloads = false
    private var hasRunningUploads = false
    private var hasRunningLocalImports = false
    private var hasDownloads = false
    private var hasUploads = false
    private var hasLocalImports = false
    private var activeBatchDoneCount = 0
    private var nonCancelledBatchCount = 0
    private var allPositiveBytes = true
    private var allDeterminateBytes = true
    private var allLocalImport = true
    private var rawTotalBytes = 0L
    private var rawTransferredBytes = 0L
    private var clampedDoneBytes = 0L
    private var determinateTotalBytes = 0L
    private var determinateTransferredBytes = 0L
    private var batchTotalUnits = 0
    private var batchCompletedUnits = 0
    private var completedTotalBytes = 0L
    private var hasDeterminateSignal = false
    private var unitProgressSum = 0.0

    fun record(task: TransferTask) {
        recordDirection(task.direction)
        recordStatus(task)
        if (isCountedInBatch(task)) {
            recordBatchTask(task)
        }
    }

    fun build(): TransferSnapshotMetrics {
        val batchTotalBytes = if (nonCancelledBatchCount == 0 || !allPositiveBytes) -1L else rawTotalBytes
        val batchTransferredBytes = if (nonCancelledBatchCount == 0) 0L else rawTransferredBytes
        return TransferSnapshotMetrics(
            runningCount = runningCount,
            pausedCount = pausedCount,
            failedCount = failedCount,
            completedCount = completedCount,
            finishedCount = finishedCount,
            hasRunningDownloads = hasRunningDownloads,
            hasRunningUploads = hasRunningUploads,
            hasRunningLocalImports = hasRunningLocalImports,
            hasDownloads = hasDownloads,
            hasUploads = hasUploads,
            hasLocalImports = hasLocalImports,
            activeBatchDoneCount = activeBatchDoneCount,
            activeBatchTotalCount = nonCancelledBatchCount.coerceAtLeast(runningCount + pausedCount),
            batchTotalBytes = batchTotalBytes,
            batchTransferredBytes = batchTransferredBytes,
            determinateBatchTotalBytes = determinateTotalBytes,
            determinateBatchTransferredBytes = determinateTransferredBytes,
            batchTotalUnits = batchTotalUnits,
            batchCompletedUnits = batchCompletedUnits,
            completedTotalBytes = completedTotalBytes,
            overallProgress = resolveOverallProgress(),
        )
    }

    private fun recordDirection(direction: TransferDirection) {
        when (direction) {
            TransferDirection.Download -> hasDownloads = true
            TransferDirection.Upload -> hasUploads = true
            TransferDirection.LocalImport -> hasLocalImports = true
        }
    }

    private fun recordStatus(task: TransferTask) {
        if (task.status.isRunning) {
            runningCount += 1
            when (task.direction) {
                TransferDirection.Download -> hasRunningDownloads = true
                TransferDirection.Upload -> hasRunningUploads = true
                TransferDirection.LocalImport -> hasRunningLocalImports = true
            }
            return
        }
        when (task.status) {
            TransferStatus.Paused -> pausedCount += 1
            TransferStatus.Failed -> failedCount += 1
            TransferStatus.Completed -> {
                completedCount += 1
                finishedCount += 1
                if (task.totalBytes > 0L) {
                    completedTotalBytes += task.totalBytes
                }
            }
            TransferStatus.Cancelled -> finishedCount += 1
            else -> Unit
        }
    }

    private fun isCountedInBatch(task: TransferTask): Boolean {
        if (task.status == TransferStatus.Cancelled) return false
        return if (useExplicitBatch) task.taskId in activeBatchTaskIds else task.status.isUnfinished
    }

    private fun recordBatchTask(task: TransferTask) {
        nonCancelledBatchCount += 1
        if (task.status == TransferStatus.Completed) {
            activeBatchDoneCount += 1
        }
        val positiveBytes = task.totalBytes > 0L
        if (!positiveBytes) allPositiveBytes = false
        if (!positiveBytes || task.isUnitProgress) allDeterminateBytes = false
        if (task.direction != TransferDirection.LocalImport) allLocalImport = false

        rawTotalBytes += task.totalBytes
        rawTransferredBytes += task.countedTransferredBytes()
        if (positiveBytes) {
            val doneBytes = task.clampedDoneBytes()
            clampedDoneBytes += doneBytes
            determinateTotalBytes += task.totalBytes
            determinateTransferredBytes += doneBytes
        }
        if (task.isUnitProgress) {
            batchTotalUnits += task.totalUnits
            val doneUnits = if (task.status == TransferStatus.Completed) {
                task.totalUnits
            } else {
                task.completedUnits.coerceIn(0, task.totalUnits)
            }
            batchCompletedUnits += doneUnits
        }
        val taskProgress = task.progress
        if (!hasDeterminateSignal && task.hasDeterminateBatchSignal(taskProgress)) {
            hasDeterminateSignal = true
        }
        unitProgressSum += task.unitBatchProgress(taskProgress)
    }

    private fun resolveOverallProgress(): Float? = when {
        nonCancelledBatchCount == 0 -> null
        allDeterminateBytes -> {
            if (clampedDoneBytes == 0L && runningCount > 0 && allLocalImport) {
                null
            } else {
                (clampedDoneBytes.toFloat() / rawTotalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            }
        }
        !hasDeterminateSignal -> null
        else -> (unitProgressSum / nonCancelledBatchCount.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}

private fun TransferTask.countedTransferredBytes(): Long {
    val isLocal = direction == TransferDirection.LocalImport
    return when (status) {
        TransferStatus.Completed -> totalBytes.coerceAtLeast(transferredBytes)
        TransferStatus.Importing -> if (isLocal) 0L else totalBytes.coerceAtLeast(transferredBytes)
        else -> transferredBytes.coerceAtLeast(0L)
    }
}

private fun TransferTask.clampedDoneBytes(): Long {
    val isLocal = direction == TransferDirection.LocalImport
    return when (status) {
        TransferStatus.Completed -> totalBytes
        TransferStatus.Importing -> if (isLocal) 0L else totalBytes
        else -> transferredBytes.coerceIn(0L, totalBytes)
    }
}

private fun TransferTask.hasDeterminateBatchSignal(taskProgress: Float?): Boolean {
    if (status == TransferStatus.Completed) return true
    if (direction == TransferDirection.LocalImport) return false
    return status == TransferStatus.Importing || taskProgress != null
}

private fun TransferTask.unitBatchProgress(taskProgress: Float?): Double = when (status) {
    TransferStatus.Completed -> 1.0
    TransferStatus.Importing -> if (direction == TransferDirection.LocalImport) 0.0 else 1.0
    TransferStatus.Downloading,
    TransferStatus.Uploading,
    TransferStatus.Paused -> (taskProgress ?: 0f).toDouble()
    TransferStatus.Failed -> (ratioProgress() ?: 0f).toDouble()
    TransferStatus.Queued,
    TransferStatus.Cancelled -> 0.0
}
