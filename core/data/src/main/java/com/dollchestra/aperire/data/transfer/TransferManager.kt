package com.dollchestra.aperire.data.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import com.dollchestra.aperire.data.extension.repo.ExtensionDownloadExecutor
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.GoogleAuthResolutionRequiredException
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.data.remote.transfer.CloudDirectoryScanner
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.ImportBookRequest
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.extension.ExtensionDownloadRequest
import com.dollchestra.aperire.domain.library.CloudDownloadRequest
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudUploadDestination
import com.dollchestra.aperire.domain.library.CloudUploadRequest
import com.dollchestra.aperire.domain.library.LocalImportRequest
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.system.CloudServiceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private val ILLEGAL_UPLOAD_FILENAME_CHARS = Regex("""[/\\:*?"<>|\r\n]""")

/**
 * 应用级统一传输调度中枢，统筹本地批量导入、云盘双向传输与扩展离线下载。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TransferManager(
    context: Context,
    private val bookRepositoryProvider: () -> BookRepository,
    private val bookLibraryServiceProvider: () -> BookLibraryService,
    private val webDavConfigStoreProvider: () -> WebDavConfigStore,
    private val googleAccountStoreProvider: () -> GoogleAccountStore,
    private val googleAuthManagerProvider: () -> GoogleAuthManager,
    private val cloudDirectoryScannerProvider: () -> CloudDirectoryScanner? = { null },
    private val webDavClientProvider: () -> WebDavClient = { WebDavClient() },
    private val googleDriveClientProvider: () -> GoogleDriveClient = { GoogleDriveClient() },
    private val queueStore: TransferQueueStore = TransferQueueStore(context),
    private val onForegroundNeededChanged: (Boolean) -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val oneDriveAccountStoreProvider: () -> OneDriveAccountStore? = { null },
    private val oneDriveAuthManagerProvider: () -> OneDriveAuthManager? = { null },
    private val oneDriveClientProvider: () -> OneDriveClient = { OneDriveClient() },
    private val s3ConfigStoreProvider: () -> S3ConfigStore? = { null },
    private val s3ClientProvider: () -> S3Client = { S3Client() },
    private val extensionDownloadExecutorProvider: () -> ExtensionDownloadExecutor? = { null },
    private val permissionExpiredMessageProvider: () -> String = {
        "File access permission expired. Select the file again."
    },
) {
    private val bookRepository: BookRepository get() = bookRepositoryProvider()
    private val bookLibraryService: BookLibraryService get() = bookLibraryServiceProvider()
    private val webDavConfigStore: WebDavConfigStore get() = webDavConfigStoreProvider()
    private val googleAccountStore: GoogleAccountStore get() = googleAccountStoreProvider()
    private val googleAuthManager: GoogleAuthManager get() = googleAuthManagerProvider()
    private val cloudDirectoryScanner: CloudDirectoryScanner? get() = cloudDirectoryScannerProvider()
    private val webDavClient: WebDavClient get() = webDavClientProvider()
    private val googleDriveClient: GoogleDriveClient get() = googleDriveClientProvider()
    private val oneDriveAccountStore: OneDriveAccountStore? get() = oneDriveAccountStoreProvider()
    private val oneDriveAuthManager: OneDriveAuthManager? get() = oneDriveAuthManagerProvider()
    private val oneDriveClient: OneDriveClient get() = oneDriveClientProvider()
    private val s3ConfigStore: S3ConfigStore? get() = s3ConfigStoreProvider()
    private val s3Client: S3Client get() = s3ClientProvider()
    private val extensionDownloadExecutor: ExtensionDownloadExecutor? get() = extensionDownloadExecutorProvider()
    companion object {
        private const val TAG = "TransferManager"
        private const val MAX_CONCURRENT_TRANSFERS = 2
        private const val LOCAL_IMPORT_MICRO_BATCH_SIZE = 32
        private const val PROGRESS_PERSIST_INTERVAL_MS = 800L
        private const val SPEED_SAMPLE_WINDOW_MS = 400L
        private const val SPEED_STALE_TIMEOUT_MS = 3_000L
        private const val SPEED_EMA_ALPHA = 0.35
        private const val MAX_ETA_SECONDS = 86_400L
    }

    private enum class PersistMode {
        None,
        Throttled,
        Immediate,
    }

    private val appContext = context.applicationContext
    private val persistDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val transferSemaphore = Semaphore(MAX_CONCURRENT_TRANSFERS)
    private val stateLock = Any()

    private val tasksById = LinkedHashMap<String, TransferTask>()
    private val activeJobs = HashMap<String, Job>()
    private var localImportDrainJob: Job? = null
    private val activeBatchTaskIds = LinkedHashSet<String>()
    private val wifiPausedTaskIds = LinkedHashSet<String>()
    private val speedTracker = TransferSpeedTracker()
    private var wifiOnly = false
    private var isUnmeteredNetwork = true
    private var batchCompletionToken = 0L
    private var acknowledgedCompletionToken = 0L
    private var hasUnacknowledgedErrors = false
    private var lastForegroundNeeded = false
    private var lastProgressPersistMillis = 0L

    private val pendingPersistState = AtomicReference<PersistedTransferQueueState?>(null)
    private val persistScheduled = AtomicBoolean(false)

    private val _snapshot = MutableStateFlow(TransferSnapshot())
    val snapshot: StateFlow<TransferSnapshot> = _snapshot.asStateFlow()

    private val _pendingGoogleAuthScopes = MutableStateFlow<List<String>?>(null)
    val pendingGoogleAuthScopes: StateFlow<List<String>?> = _pendingGoogleAuthScopes.asStateFlow()

    init {
        scope.launch(persistDispatcher) {
            val unmetered = queryIsUnmeteredNetwork()
            synchronized(stateLock) {
                isUnmeteredNetwork = unmetered
            }
            registerNetworkMonitor()
            restorePersistedState()
        }
    }

    fun consumePendingGoogleAuthScopes() {
        _pendingGoogleAuthScopes.value = null
    }

    fun setWifiOnly(enabled: Boolean) {
        val jobsToCancel = mutableListOf<Job>()
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (wifiOnly == enabled) return
            wifiOnly = enabled
            isUnmeteredNetwork = queryIsUnmeteredNetwork()
            if (enabled && !isUnmeteredNetwork) {
                deferRunningNetworkTasksForWifiLocked(now, jobsToCancel)
            } else if (!enabled || isUnmeteredNetwork) {
                resumeWifiDeferredTasksLocked(now, toLaunch)
            }
            publishLocked()
        }
        jobsToCancel.forEach { it.cancel() }
        toLaunch.forEach(::launchTaskWorker)
    }

    // region 1. Queue Ingestion

    fun enqueueExtensionDownload(request: ExtensionDownloadRequest): String {
        val toLaunch: String?
        val resultTaskId: String
        val now = System.currentTimeMillis()
        val canonicalKey = request.spec.canonicalKey

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()
            val existingUnfinished = tasksById.values.firstOrNull {
                it.direction == TransferDirection.Download &&
                    it.extensionDownload?.canonicalKey == canonicalKey &&
                    it.status.isUnfinished
            }
            if (existingUnfinished != null) {
                resultTaskId = existingUnfinished.taskId
                if (existingUnfinished.status == TransferStatus.Paused) {
                    val deferred = shouldDeferForWifiLocked(TransferDirection.Download)
                    tasksById[existingUnfinished.taskId] = existingUnfinished.copy(
                        status = if (deferred) TransferStatus.Paused else TransferStatus.Queued,
                        extensionDownload = request.spec,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        bookId = request.existingBookId ?: existingUnfinished.bookId,
                        errorMessage = null,
                        updatedAtMillis = now,
                    )
                    activeBatchTaskIds.add(existingUnfinished.taskId)
                    if (deferred) {
                        wifiPausedTaskIds.add(existingUnfinished.taskId)
                        toLaunch = null
                    } else {
                        wifiPausedTaskIds.remove(existingUnfinished.taskId)
                        toLaunch = existingUnfinished.taskId
                    }
                } else {
                    toLaunch = null
                }
            } else {
                val taskId = UUID.randomUUID().toString()
                val safeTitle = request.displayTitle.trim().ifBlank { request.spec.remoteWorkId }
                val deferred = shouldDeferForWifiLocked(TransferDirection.Download)
                tasksById[taskId] = TransferTask(
                    taskId = taskId,
                    direction = TransferDirection.Download,
                    fileName = "$safeTitle.epub",
                    displayTitle = safeTitle,
                    extensionDownload = request.spec,
                    bookId = request.existingBookId,
                    targetCategoryIds = request.targetCategoryIds.distinct(),
                    status = if (deferred) TransferStatus.Paused else TransferStatus.Queued,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                activeBatchTaskIds.add(taskId)
                resultTaskId = taskId
                if (deferred) {
                    wifiPausedTaskIds.add(taskId)
                    toLaunch = null
                } else {
                    toLaunch = taskId
                }
            }
            clearErrorFlagIfNoFailedLocked()
            publishLocked()
        }

        toLaunch?.let(::launchTaskWorker)
        return resultTaskId
    }

    fun enqueueDownloads(requests: List<CloudDownloadRequest>) {
        if (requests.isEmpty()) return
        val toLaunch = ArrayList<String>(requests.size)
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()
            val lookup = buildTaskKeyLookupLocked(TransferDirection.Download) { it.source?.canonicalUri }

            val deferred = shouldDeferForWifiLocked(TransferDirection.Download)
            val targetStatus = if (deferred) TransferStatus.Paused else TransferStatus.Queued

            for (request in requests) {
                val key = request.source.canonicalUri
                val existingUnfinished = lookup.unfinished[key]
                if (existingUnfinished != null) {
                    if (existingUnfinished.status == TransferStatus.Paused) {
                        val resumed = existingUnfinished.copy(
                            status = targetStatus,
                            targetCategoryIds = request.targetCategoryIds.distinct(),
                            errorMessage = null,
                            updatedAtMillis = now
                        )
                        registerQueuedTaskLocked(resumed, key, lookup)
                        if (deferred) wifiPausedTaskIds.add(resumed.taskId) else {
                            wifiPausedTaskIds.remove(resumed.taskId)
                            toLaunch.add(resumed.taskId)
                        }
                    }
                    continue
                }

                val existingRetryable = lookup.retryable.remove(key)
                if (existingRetryable != null) {
                    val partFile = partFileFor(existingRetryable.taskId)
                    val diskBytes = if (partFile.isFile) partFile.length().coerceAtLeast(0L) else 0L
                    val retried = existingRetryable.copy(
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: existingRetryable.totalBytes,
                        transferredBytes = diskBytes,
                        status = targetStatus,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    registerQueuedTaskLocked(retried, key, lookup)
                    if (deferred) wifiPausedTaskIds.add(retried.taskId) else {
                        wifiPausedTaskIds.remove(retried.taskId)
                        toLaunch.add(retried.taskId)
                    }
                    clearErrorFlagIfNoFailedLocked()
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = TransferTask(
                    taskId = taskId,
                    direction = TransferDirection.Download,
                    fileName = request.fileName,
                    displayTitle = request.displayTitle.ifBlank {
                        BookFormat.stripBookExtension(request.fileName).ifBlank { request.fileName }
                    },
                    serviceType = request.source.serviceType,
                    source = request.source,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    transferredBytes = 0L,
                    status = targetStatus,
                    targetCategoryIds = request.targetCategoryIds.distinct(),
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                registerQueuedTaskLocked(task, key, lookup)
                if (deferred) wifiPausedTaskIds.add(taskId) else toLaunch.add(taskId)
            }
            publishLocked()
        }

        toLaunch.forEach(::launchTaskWorker)
    }

    fun enqueueUploads(requests: List<CloudUploadRequest>): Int {
        if (requests.isEmpty()) return 0
        val toLaunch = ArrayList<String>(requests.size)
        val now = System.currentTimeMillis()
        var acceptedCount = 0

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()
            val lookup = buildTaskKeyLookupLocked(TransferDirection.Upload) { it.bookId }

            val deferred = shouldDeferForWifiLocked(TransferDirection.Upload)
            val targetStatus = if (deferred) TransferStatus.Paused else TransferStatus.Queued

            for (request in requests) {
                val safeFileName = sanitizeUploadFileName(request.fileName, request.displayTitle)
                val key = request.bookId
                val existingUnfinished = lookup.unfinished[key]
                if (existingUnfinished != null && existingUnfinished.status != TransferStatus.Paused) {
                    continue
                }
                val reusable = existingUnfinished ?: lookup.retryable.remove(key)
                if (reusable != null) {
                    val wasRetryable = reusable.status != TransferStatus.Paused
                    val updated = reusable.copy(
                        fileName = safeFileName,
                        displayTitle = request.displayTitle.ifBlank { reusable.displayTitle },
                        serviceType = request.destination.serviceType,
                        source = null,
                        uploadDestination = request.destination,
                        localFileUri = request.localFileUri,
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: reusable.totalBytes,
                        transferredBytes = 0L,
                        status = targetStatus,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    registerQueuedTaskLocked(updated, key, lookup)
                    if (deferred) wifiPausedTaskIds.add(updated.taskId) else {
                        wifiPausedTaskIds.remove(updated.taskId)
                        toLaunch.add(updated.taskId)
                    }
                    if (wasRetryable) clearErrorFlagIfNoFailedLocked()
                    acceptedCount += 1
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = TransferTask(
                    taskId = taskId,
                    direction = TransferDirection.Upload,
                    fileName = safeFileName,
                    displayTitle = request.displayTitle.ifBlank {
                        BookFormat.stripBookExtension(safeFileName).ifBlank { safeFileName }
                    },
                    serviceType = request.destination.serviceType,
                    uploadDestination = request.destination,
                    bookId = request.bookId,
                    localFileUri = request.localFileUri,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    transferredBytes = 0L,
                    status = targetStatus,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                registerQueuedTaskLocked(task, key, lookup)
                if (deferred) wifiPausedTaskIds.add(taskId) else toLaunch.add(taskId)
                acceptedCount += 1
            }
            publishLocked()
        }

        toLaunch.forEach(::launchTaskWorker)
        return acceptedCount
    }

    fun enqueueLocalImports(requests: List<LocalImportRequest>): Int {
        if (requests.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var acceptedCount = 0

        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()
            val lookup = buildTaskKeyLookupLocked(TransferDirection.LocalImport) { it.localFileUri }

            for (request in requests) {
                val key = request.uriString
                val existingUnfinished = lookup.unfinished[key]
                if (existingUnfinished != null && existingUnfinished.status != TransferStatus.Paused) {
                    continue
                }
                val reusable = existingUnfinished ?: lookup.retryable.remove(key)
                if (reusable != null) {
                    val wasRetryable = reusable.status != TransferStatus.Paused
                    val updated = reusable.copy(
                        fileName = request.fileName,
                        displayTitle = request.displayTitle.ifBlank { reusable.displayTitle },
                        knownLastModified = request.knownLastModified.takeIf { it > 0L }
                            ?: reusable.knownLastModified,
                        isReference = request.isReference,
                        totalBytes = request.fileSize.takeIf { it > 0L } ?: reusable.totalBytes,
                        transferredBytes = 0L,
                        status = TransferStatus.Queued,
                        targetCategoryIds = request.targetCategoryIds.distinct(),
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    registerQueuedTaskLocked(updated, key, lookup)
                    if (wasRetryable) clearErrorFlagIfNoFailedLocked()
                    acceptedCount += 1
                    continue
                }

                val taskId = UUID.randomUUID().toString()
                val task = TransferTask(
                    taskId = taskId,
                    direction = TransferDirection.LocalImport,
                    fileName = request.fileName,
                    displayTitle = request.displayTitle.ifBlank {
                        BookFormat.stripBookExtension(request.fileName).ifBlank { request.fileName }
                    },
                    serviceType = null,
                    localFileUri = request.uriString,
                    knownLastModified = request.knownLastModified,
                    isReference = request.isReference,
                    totalBytes = request.fileSize.takeIf { it > 0L } ?: -1L,
                    transferredBytes = 0L,
                    status = TransferStatus.Queued,
                    targetCategoryIds = request.targetCategoryIds.distinct(),
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
                registerQueuedTaskLocked(task, key, lookup)
                acceptedCount += 1
            }
            publishLocked()
        }

        if (acceptedCount > 0) {
            ensureLocalImportDrainRunning()
        }
        return acceptedCount
    }

    // endregion

    // region 2. Queue Controls

    fun pauseTask(taskId: String) {
        val jobToCancel = synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (!isPausable(current.status)) return
            wifiPausedTaskIds.remove(taskId)
            val job = pauseTaskLocked(current, System.currentTimeMillis())
            publishLocked()
            job
        }
        jobToCancel?.cancel()
    }

    fun pauseAll() {
        val jobsToCancel = mutableListOf<Job>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            wifiPausedTaskIds.clear()
            for (task in tasksById.values) {
                if (isPausable(task.status)) {
                    pauseTaskLocked(task, now)?.let(jobsToCancel::add)
                }
            }
            publishLocked()
        }
        jobsToCancel.forEach { it.cancel() }
    }

    fun resumeTask(taskId: String) {
        val shouldLaunch = synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != TransferStatus.Paused) return
            if (shouldDeferForWifiLocked(current.direction)) {
                wifiPausedTaskIds.add(taskId)
                publishLocked(PersistMode.None)
                return
            }
            wifiPausedTaskIds.remove(taskId)
            requeueTaskLocked(current, System.currentTimeMillis())
            publishLocked()
            true
        }
        if (shouldLaunch) launchTaskWorker(taskId)
    }

    fun resumeAll() {
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            for (task in tasksById.values) {
                if (task.status != TransferStatus.Paused) continue
                if (shouldDeferForWifiLocked(task.direction)) {
                    wifiPausedTaskIds.add(task.taskId)
                } else {
                    wifiPausedTaskIds.remove(task.taskId)
                    requeueTaskLocked(task, now)
                    toLaunch.add(task.taskId)
                }
            }
            publishLocked()
        }
        toLaunch.forEach(::launchTaskWorker)
    }

    fun cancelTask(taskId: String) {
        val jobToCancel: Job?
        val shouldDeletePart: Boolean
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (!current.status.isUnfinished) return
            wifiPausedTaskIds.remove(taskId)
            speedTracker.onTaskInactive(taskId)
            shouldDeletePart = current.direction == TransferDirection.Download
            tasksById[taskId] = current.copy(
                status = TransferStatus.Cancelled,
                errorMessage = null,
                updatedAtMillis = System.currentTimeMillis()
            )
            jobToCancel = activeJobs.remove(taskId)
            reconcileBatchCompletionLocked()
            publishLocked()
        }
        jobToCancel?.cancel()
        if (shouldDeletePart) partFileFor(taskId).delete()
    }

    fun cancelAllActive() {
        val jobsToCancel = mutableListOf<Job>()
        val cancelledDownloadIds = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            wifiPausedTaskIds.clear()
            speedTracker.reset()
            for ((taskId, task) in tasksById) {
                if (task.status.isUnfinished) {
                    tasksById[taskId] = task.copy(
                        status = TransferStatus.Cancelled,
                        errorMessage = null,
                        updatedAtMillis = now
                    )
                    activeJobs.remove(taskId)?.let(jobsToCancel::add)
                    if (task.direction == TransferDirection.Download) {
                        cancelledDownloadIds.add(taskId)
                    }
                }
            }
            reconcileBatchCompletionLocked()
            localImportDrainJob?.let {
                jobsToCancel.add(it)
                localImportDrainJob = null
            }
            publishLocked()
        }
        jobsToCancel.forEach { it.cancel() }
        cancelledDownloadIds.forEach { partFileFor(it).delete() }
    }

    fun retryTask(taskId: String) {
        val shouldLaunch = synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != TransferStatus.Failed && current.status != TransferStatus.Cancelled) {
                return
            }
            resetCompletedBatchIfIdleLocked()
            val deferred = shouldDeferForWifiLocked(current.direction)
            requeueTaskLocked(current, System.currentTimeMillis(), deferred)
            clearErrorFlagIfNoFailedLocked()
            publishLocked()
            !deferred
        }
        if (shouldLaunch) launchTaskWorker(taskId)
    }

    fun retryAllFailed() {
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            resetCompletedBatchIfIdleLocked()
            for (task in tasksById.values) {
                if (task.status != TransferStatus.Failed) continue
                val deferred = shouldDeferForWifiLocked(task.direction)
                requeueTaskLocked(task, now, deferred)
                if (!deferred) toLaunch.add(task.taskId)
            }
            hasUnacknowledgedErrors = false
            publishLocked()
        }
        toLaunch.forEach(::launchTaskWorker)
    }

    fun removeTask(taskId: String) {
        val shouldDeletePart: Boolean
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status.isUnfinished) return
            shouldDeletePart = current.direction == TransferDirection.Download
            tasksById.remove(taskId)
            activeBatchTaskIds.remove(taskId)
            wifiPausedTaskIds.remove(taskId)
            speedTracker.onTaskInactive(taskId)
            clearErrorFlagIfNoFailedLocked()
            if (activeBatchTaskIds.none { tasksById[it]?.status == TransferStatus.Completed }) {
                acknowledgedCompletionToken = batchCompletionToken
            }
            publishLocked()
        }
        if (shouldDeletePart) partFileFor(taskId).delete()
    }

    fun clearCompleted() = removeTasksWhere(
        afterRemoveLocked = { acknowledgedCompletionToken = batchCompletionToken },
        predicate = { it.status == TransferStatus.Completed || it.status == TransferStatus.Cancelled },
    )

    fun clearFailed() = removeTasksWhere(
        afterRemoveLocked = { hasUnacknowledgedErrors = false },
        predicate = { it.status == TransferStatus.Failed },
    )

    fun acknowledgeErrors() {
        synchronized(stateLock) {
            if (!hasUnacknowledgedErrors) return
            hasUnacknowledgedErrors = false
            publishLocked()
        }
    }

    fun acknowledgeCompletion(token: Long) {
        synchronized(stateLock) {
            val target = token.coerceAtMost(batchCompletionToken)
            if (target <= acknowledgedCompletionToken) return
            acknowledgedCompletionToken = target
            publishLocked(PersistMode.None)
        }
    }

    // endregion

    // region 3. Worker Execution

    private fun launchTaskWorker(taskId: String) {
        val direction = synchronized(stateLock) { tasksById[taskId]?.direction } ?: return
        if (direction == TransferDirection.LocalImport) {
            ensureLocalImportDrainRunning()
            return
        }
        val job = scope.launch {
            when (direction) {
                TransferDirection.Download -> {
                    val isExtension = synchronized(stateLock) {
                        tasksById[taskId]?.extensionDownload != null
                    }
                    if (isExtension) {
                        executeExtensionDownloadTask(taskId)
                    } else {
                        executeDownloadTask(taskId)
                    }
                }
                TransferDirection.Upload -> executeUploadTask(taskId)
                TransferDirection.LocalImport -> Unit
            }
        }
        synchronized(stateLock) {
            val task = tasksById[taskId]
            if (task != null && task.status.isRunning) {
                activeJobs[taskId] = job
            } else {
                job.cancel()
            }
        }
    }

    private fun ensureLocalImportDrainRunning() {
        synchronized(stateLock) {
            if (localImportDrainJob?.isActive == true) return
            var launchedJob: Job? = null
            launchedJob = scope.launch {
                try {
                    drainLocalImportQueue()
                } finally {
                    synchronized(stateLock) {
                        if (localImportDrainJob === launchedJob) {
                            localImportDrainJob = null
                        }
                    }
                }
            }
            localImportDrainJob = launchedJob
        }
    }

    private suspend fun drainLocalImportQueue() {
        while (true) {
            val batch = synchronized(stateLock) { claimNextLocalImportBatchLocked() } ?: return
            if (batch.isEmpty()) continue

            val categoryIds = batch.first().targetCategoryIds
            val isReference = batch.first().isReference
            val requests = batch.map { task ->
                ImportBookRequest(
                    uri = requireNotNull(task.localFileUri).toUri(),
                    displayName = task.fileName,
                    knownLastModified = task.knownLastModified
                )
            }

            try {
                val results = bookLibraryService.importBooksBatchResilient(
                    requests = requests,
                    categoryIds = categoryIds,
                    isReference = isReference
                )
                applyLocalImportBatchResults(batch, results)
            } catch (ce: CancellationException) {
                batch.forEach { task -> handleTaskCancellation(task.taskId, partFile = null, callerJob = null) }
                throw ce
            } catch (e: Exception) {
                failLocalImportBatch(batch, e)
            }
        }
    }

    private fun claimNextLocalImportBatchLocked(): List<TransferTask>? {
        val anchor = tasksById.values.firstOrNull {
            it.direction == TransferDirection.LocalImport && it.status == TransferStatus.Queued
        }
        if (anchor == null) {
            localImportDrainJob = null
            return null
        }

        val now = System.currentTimeMillis()
        val selected = ArrayList<TransferTask>(LOCAL_IMPORT_MICRO_BATCH_SIZE)
        var hasStateChanges = false
        for (candidate in tasksById.values) {
            if (selected.size >= LOCAL_IMPORT_MICRO_BATCH_SIZE) break
            if (!matchesLocalBatchAnchor(candidate, anchor)) continue

            if (candidate.localFileUri.isNullOrBlank()) {
                tasksById[candidate.taskId] = candidate.copy(
                    status = TransferStatus.Failed,
                    errorMessage = "Missing local file URI",
                    updatedAtMillis = now
                )
                hasUnacknowledgedErrors = true
                hasStateChanges = true
                continue
            }

            val updated = candidate.copy(
                status = TransferStatus.Importing,
                updatedAtMillis = now
            )
            tasksById[candidate.taskId] = updated
            selected.add(updated)
            hasStateChanges = true
        }
        if (hasStateChanges) {
            reconcileBatchCompletionLocked()
            publishLocked(PersistMode.Throttled)
        }
        return selected
    }

    private fun matchesLocalBatchAnchor(
        candidate: TransferTask,
        anchor: TransferTask,
    ): Boolean = candidate.direction == TransferDirection.LocalImport &&
        candidate.status == TransferStatus.Queued &&
        candidate.targetCategoryIds == anchor.targetCategoryIds &&
        candidate.isReference == anchor.isReference

    private fun applyLocalImportBatchResults(
        batch: List<TransferTask>,
        results: List<Result<Long>>,
    ) {
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            batch.forEachIndexed { index, task ->
                val current = tasksById[task.taskId] ?: return@forEachIndexed
                if (current.status != TransferStatus.Importing) return@forEachIndexed
                results[index].fold(
                    onSuccess = { bookId ->
                        tasksById[task.taskId] = current.copy(
                            status = TransferStatus.Completed,
                            bookId = bookId,
                            transferredBytes = current.totalBytes.coerceAtLeast(0L),
                            errorMessage = null,
                            updatedAtMillis = now
                        )
                    },
                    onFailure = { error ->
                        tasksById[task.taskId] = current.copy(
                            status = TransferStatus.Failed,
                            errorMessage = formatLocalImportError(task.taskId, error),
                            updatedAtMillis = now
                        )
                        hasUnacknowledgedErrors = true
                    }
                )
            }
            reconcileBatchCompletionLocked()
            val batchSettled = tasksById.values.none { it.status.isUnfinished }
            publishLocked(if (batchSettled) PersistMode.Immediate else PersistMode.Throttled)
        }
    }

    private fun failLocalImportBatch(batch: List<TransferTask>, error: Exception) {
        val now = System.currentTimeMillis()
        val message = formatLocalImportError("batch(${batch.size})", error)
        synchronized(stateLock) {
            batch.forEach { task ->
                val current = tasksById[task.taskId] ?: return@forEach
                if (current.status == TransferStatus.Importing) {
                    tasksById[task.taskId] = current.copy(
                        status = TransferStatus.Failed,
                        errorMessage = message,
                        updatedAtMillis = now
                    )
                }
            }
            hasUnacknowledgedErrors = true
            reconcileBatchCompletionLocked()
            publishLocked()
        }
    }

    private fun formatLocalImportError(taskId: String, error: Throwable): String = when (error) {
        is SecurityException,
        is StoragePermissionRevokedException -> {
            Log.w(TAG, "Local book import permission revoked for task $taskId", error)
            permissionExpiredMessageProvider()
        }
        else -> {
            Log.w(TAG, "Local book import failed for task $taskId", error)
            error.message ?: error.javaClass.simpleName
        }
    }

    private suspend fun executeDownloadTask(taskId: String) {
        val callerJob = currentCoroutineContext()[Job]
        val partFile = partFileFor(taskId)
        try {
            transferSemaphore.withPermit {
                val task = claimQueuedTask(taskId, TransferStatus.Downloading) ?: return@withPermit
                val source = task.source ?: run {
                    markTaskFailed(taskId, "Missing download source")
                    return@withPermit
                }

                val alreadyDownloaded = task.totalBytes > 0L &&
                    partFile.isFile &&
                    partFile.length() == task.totalBytes
                if (!alreadyDownloaded) {
                    val downloadResult = performDownload(source, partFile) { downloaded, total ->
                        updateProgress(taskId, TransferStatus.Downloading, downloaded, total)
                    }
                    if (downloadResult.isFailure) {
                        val error = downloadResult.exceptionOrNull()
                        if (error is CancellationException) throw error
                        if (error is GoogleAuthResolutionRequiredException) {
                            _pendingGoogleAuthScopes.value = error.requiredScopes
                        }
                        markTaskFailed(taskId, error?.message ?: "Download failed")
                        return@withPermit
                    }
                }
            }

            val importTask = synchronized(stateLock) {
                val current = tasksById[taskId] ?: return
                if (current.status != TransferStatus.Downloading) return
                val updated = current.copy(
                    status = TransferStatus.Importing,
                    transferredBytes = current.totalBytes.coerceAtLeast(current.transferredBytes),
                    updatedAtMillis = System.currentTimeMillis()
                )
                tasksById[taskId] = updated
                publishLocked()
                updated
            }

            val source = importTask.source ?: return
            val bookId = try {
                bookLibraryService.importBook(
                    uri = Uri.fromFile(partFile),
                    displayName = importTask.fileName,
                    categoryIds = importTask.targetCategoryIds,
                    sourceUri = source.canonicalUri,
                    sourceDisplayPath = source.displayPath,
                    isReference = false,
                    consumeSourceFile = true
                )
            } finally {
                if (partFile.exists()) partFile.delete()
            }

            completeTask(taskId) { current ->
                current.copy(
                    status = TransferStatus.Completed,
                    bookId = bookId,
                    transferredBytes = current.totalBytes.coerceAtLeast(current.transferredBytes),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
        } catch (ce: CancellationException) {
            handleTaskCancellation(taskId, partFile, callerJob)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Book download failed for task $taskId", e)
            partFile.delete()
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun executeExtensionDownloadTask(taskId: String) {
        val callerJob = currentCoroutineContext()[Job]
        try {
            val executor = extensionDownloadExecutor ?: run {
                markTaskFailed(taskId, "Extension download executor is unavailable")
                return
            }

            val bookId = transferSemaphore.withPermit {
                val task = claimQueuedTask(taskId, TransferStatus.Downloading) ?: return@withPermit null
                val spec = task.extensionDownload ?: run {
                    markTaskFailed(taskId, "Missing extension download spec")
                    return@withPermit null
                }

                executor.executeDownload(
                    spec = spec,
                    targetCategoryIds = task.targetCategoryIds,
                    existingBookId = task.bookId,
                ) { progress ->
                    val targetStatus = if (progress.isBuildingEpub) {
                        TransferStatus.Importing
                    } else {
                        TransferStatus.Downloading
                    }
                    synchronized(stateLock) {
                        val current = tasksById[taskId] ?: return@synchronized
                        if (current.status != TransferStatus.Downloading &&
                            current.status != TransferStatus.Importing
                        ) {
                            return@synchronized
                        }
                        tasksById[taskId] = current.copy(
                            status = targetStatus,
                            completedUnits = progress.completedChapters,
                            totalUnits = progress.totalChapters,
                            updatedAtMillis = System.currentTimeMillis(),
                        )
                        publishLocked(
                            if (progress.isBuildingEpub) PersistMode.Immediate else PersistMode.Throttled
                        )
                    }
                }
            } ?: return

            completeTask(taskId) { current ->
                current.copy(
                    status = TransferStatus.Completed,
                    bookId = bookId,
                    completedUnits = current.totalUnits.coerceAtLeast(current.completedUnits),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            }
        } catch (ce: CancellationException) {
            handleTaskCancellation(taskId, partFile = null, callerJob = callerJob)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Extension book download failed for task $taskId", e)
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun executeUploadTask(taskId: String) {
        val callerJob = currentCoroutineContext()[Job]
        try {
            val uploadedSource = transferSemaphore.withPermit {
                val task = claimQueuedTask(
                    taskId = taskId,
                    targetStatus = TransferStatus.Uploading,
                    resetTransferredBytes = true,
                ) ?: return@withPermit null

                val destination = task.uploadDestination ?: run {
                    markTaskFailed(taskId, "Missing upload destination")
                    return@withPermit null
                }

                val resolvedBook = task.bookId?.let { bookRepository.getBook(it) }
                val localFileUri = task.localFileUri?.takeIf { it.isNotBlank() }
                    ?: resolvedBook?.fileUri?.takeIf { it.isNotBlank() }
                    ?: run {
                        markTaskFailed(taskId, "Local book file is unavailable")
                        return@withPermit null
                    }

                val probedSize = BookStorageHelper.probeFile(appContext, localFileUri)?.size
                    ?: task.totalBytes.takeIf { it > 0L }
                    ?: resolvedBook?.fileSize?.takeIf { it > 0L }
                    ?: -1L

                if (probedSize > 0L && probedSize != task.totalBytes) {
                    updateProgress(taskId, TransferStatus.Uploading, 0L, probedSize)
                }

                val uploadResult = performUpload(
                    destination = destination,
                    fileName = task.fileName,
                    localFileUri = localFileUri,
                    contentLength = probedSize
                ) { uploaded, total ->
                    updateProgress(taskId, TransferStatus.Uploading, uploaded, total)
                }

                if (uploadResult.isFailure) {
                    val error = uploadResult.exceptionOrNull()
                    if (error is CancellationException) throw error
                    if (error is GoogleAuthResolutionRequiredException) {
                        _pendingGoogleAuthScopes.value = error.requiredScopes
                    }
                    markTaskFailed(taskId, error?.message ?: "Upload failed")
                    return@withPermit null
                }

                uploadResult.getOrNull()
            } ?: return

            val finishedTask = synchronized(stateLock) { tasksById[taskId] } ?: return
            if (finishedTask.status != TransferStatus.Uploading) return

            finishedTask.bookId?.let { localBookId ->
                bookRepository.bindCloudSource(
                    bookId = localBookId,
                    sourceUri = uploadedSource.canonicalUri,
                    sourceDisplayPath = uploadedSource.displayPath
                )
            }
            cloudDirectoryScanner?.invalidateCache()

            completeTask(taskId) { current ->
                current.copy(
                    status = TransferStatus.Completed,
                    source = uploadedSource,
                    transferredBytes = current.totalBytes.coerceAtLeast(current.transferredBytes),
                    errorMessage = null,
                    updatedAtMillis = System.currentTimeMillis()
                )
            }
        } catch (ce: CancellationException) {
            handleTaskCancellation(taskId, partFile = null, callerJob = callerJob)
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Book upload failed for task $taskId", e)
            markTaskFailed(taskId, e.message ?: e.javaClass.simpleName)
        }
    }

    // endregion

    // region 4. Cloud Transport Adapters

    private suspend fun performDownload(
        source: CloudImportSource,
        partFile: File,
        onProgress: (Long, Long) -> Unit,
    ): Result<Unit> = when (source.serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                webDavClient.downloadAbsoluteFileWithProgress(
                    config = config,
                    pathFromBase = source.remoteIdOrPath,
                    targetFile = partFile,
                    resumeFromExisting = true,
                    deletePartialOnCancel = false,
                    onProgress = onProgress
                )
            }
        }
        CloudServiceType.GoogleDrive -> {
            val profile = googleAccountStore.profileFlow.first()
            if (!profile.isConfigured) {
                Result.failure(RemoteBodyException("Google account is not connected"))
            } else {
                withAuthTokenRetry(
                    acquireToken = googleAuthManager::getDriveBrowseAccessToken,
                    preserveInitialFailureOnRefreshError = false,
                ) { accessToken ->
                    googleDriveClient.downloadDriveFileWithProgress(
                        accessToken = accessToken,
                        fileId = source.remoteIdOrPath,
                        targetFile = partFile,
                        resumeFromExisting = true,
                        deletePartialOnCancel = false,
                        onProgress = onProgress
                    )
                }
            }
        }
        CloudServiceType.OneDrive -> {
            val store = oneDriveAccountStore
            val auth = oneDriveAuthManager
            if (store == null || auth == null || !store.profileFlow.first().isConfigured) {
                Result.failure(RemoteBodyException("OneDrive account is not connected"))
            } else {
                withAuthTokenRetry(
                    acquireToken = auth::getAccessToken,
                    preserveInitialFailureOnRefreshError = true,
                ) { accessToken ->
                    oneDriveClient.downloadDriveFileWithProgress(
                        accessToken = accessToken,
                        itemId = source.remoteIdOrPath,
                        targetFile = partFile,
                        resumeFromExisting = true,
                        deletePartialOnCancel = false,
                        onProgress = onProgress
                    )
                }
            }
        }
        CloudServiceType.S3 -> {
            val config = s3ConfigStore?.configFlow?.first()
            if (config == null || !config.isValid) {
                Result.failure(RemoteBodyException("S3 is not configured"))
            } else {
                s3Client.downloadAbsoluteFileWithProgress(
                    config = config,
                    objectKey = source.remoteIdOrPath,
                    targetFile = partFile,
                    resumeFromExisting = true,
                    deletePartialOnCancel = false,
                    onProgress = onProgress
                )
            }
        }
    }

    private suspend fun performUpload(
        destination: CloudUploadDestination,
        fileName: String,
        localFileUri: String,
        contentLength: Long,
        onProgress: (Long, Long) -> Unit,
    ): Result<CloudImportSource> = when (destination.serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                val remotePath = buildRemoteUploadPath(destination, fileName)
                webDavClient.uploadAbsoluteFileWithProgress(
                    config = config,
                    pathFromBase = remotePath,
                    contentLength = contentLength,
                    inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                    onProgress = onProgress
                ).map {
                    CloudImportSource(
                        serviceType = CloudServiceType.WebDAV,
                        remoteIdOrPath = remotePath,
                        displayPath = destination.resolveDisplayPath(fileName)
                    )
                }
            }
        }
        CloudServiceType.GoogleDrive -> performGoogleDriveUpload(
            destination = destination,
            fileName = fileName,
            localFileUri = localFileUri,
            contentLength = contentLength,
            onProgress = onProgress
        )
        CloudServiceType.OneDrive -> performOneDriveUpload(
            destination = destination,
            fileName = fileName,
            localFileUri = localFileUri,
            contentLength = contentLength,
            onProgress = onProgress
        )
        CloudServiceType.S3 -> {
            val config = s3ConfigStore?.configFlow?.first()
            if (config == null || !config.isValid) {
                Result.failure(RemoteBodyException("S3 is not configured"))
            } else {
                val remotePath = buildRemoteUploadPath(destination, fileName)
                s3Client.uploadAbsoluteFileWithProgress(
                    config = config,
                    objectKey = remotePath,
                    contentLength = contentLength,
                    inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                    onProgress = onProgress
                ).map {
                    CloudImportSource(
                        serviceType = CloudServiceType.S3,
                        remoteIdOrPath = remotePath,
                        displayPath = destination.resolveDisplayPath(fileName)
                    )
                }
            }
        }
    }

    private suspend fun performGoogleDriveUpload(
        destination: CloudUploadDestination,
        fileName: String,
        localFileUri: String,
        contentLength: Long,
        onProgress: (Long, Long) -> Unit,
    ): Result<CloudImportSource> {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) {
            return Result.failure(RemoteBodyException("Google account is not connected"))
        }
        val cacheNamespace = profile.email.trim().lowercase()
        val rawParentId = destination.parentRemoteIdOrPath
        val needsAppLibraryRoot = rawParentId == GoogleDriveClient.APP_LIBRARY_ROOT_SENTINEL_ID ||
            (!googleAuthManager.isDriveReadOnlyEnabled &&
                (rawParentId.isBlank() || rawParentId == GoogleDriveClient.DRIVE_ROOT_FOLDER_ID))
        return withAuthTokenRetry(
            acquireToken = googleAuthManager::getDriveWriteAccessToken,
            preserveInitialFailureOnRefreshError = false,
        ) { accessToken ->
            val rootParentId = if (needsAppLibraryRoot) {
                googleDriveClient.ensureAppLibraryRootFolderId(
                    accessToken = accessToken,
                    cacheNamespace = cacheNamespace
                ).getOrElse { return@withAuthTokenRetry Result.failure(it) }
            } else {
                rawParentId.ifBlank { GoogleDriveClient.DRIVE_ROOT_FOLDER_ID }
            }
            val targetFolderId = googleDriveClient.ensureDriveFolderPath(
                accessToken = accessToken,
                rootParentFolderId = rootParentId,
                relativeSubdirectories = destination.relativeSubdirectories,
                cacheNamespace = cacheNamespace
            ).getOrElse { return@withAuthTokenRetry Result.failure(it) }
            googleDriveClient.uploadDriveFileWithProgress(
                accessToken = accessToken,
                parentFolderId = targetFolderId,
                fileName = fileName,
                contentLength = contentLength,
                inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                onProgress = onProgress
            ).onFailure { err ->
                if ((err as? RemoteHttpException)?.statusCode == 404 &&
                    (needsAppLibraryRoot || destination.relativeSubdirectories.isNotEmpty())
                ) {
                    googleDriveClient.invalidateFolderCache(cacheNamespace)
                }
            }.map { uploadedFileId ->
                CloudImportSource(
                    serviceType = CloudServiceType.GoogleDrive,
                    remoteIdOrPath = uploadedFileId,
                    displayPath = destination.resolveDisplayPath(fileName)
                )
            }
        }
    }

    private suspend fun performOneDriveUpload(
        destination: CloudUploadDestination,
        fileName: String,
        localFileUri: String,
        contentLength: Long,
        onProgress: (Long, Long) -> Unit,
    ): Result<CloudImportSource> {
        val auth = oneDriveAuthManager
        val profile = oneDriveAccountStore?.profileFlow?.first()?.takeIf { it.isConfigured }
        if (auth == null || profile == null) {
            return Result.failure(RemoteBodyException("OneDrive account is not connected"))
        }
        return withAuthTokenRetry(
            acquireToken = auth::getAccessToken,
            preserveInitialFailureOnRefreshError = true,
        ) { accessToken ->
            val rootParentId = destination.parentRemoteIdOrPath.ifBlank {
                OneDriveClient.DRIVE_ROOT_FOLDER_ID
            }
            val targetFolderId = oneDriveClient.ensureDriveFolderPath(
                accessToken = accessToken,
                rootParentFolderId = rootParentId,
                relativeSubdirectories = destination.relativeSubdirectories,
                cacheNamespace = profile.accountFingerprint
            ).getOrElse { return@withAuthTokenRetry Result.failure(it) }
            oneDriveClient.uploadDriveFileWithProgress(
                accessToken = accessToken,
                parentFolderId = targetFolderId,
                fileName = fileName,
                contentLength = contentLength,
                inputStreamProvider = { BookStorageHelper.openInputStream(appContext, localFileUri) },
                onProgress = onProgress
            ).onFailure { err ->
                if ((err as? RemoteHttpException)?.statusCode == 404 &&
                    destination.relativeSubdirectories.isNotEmpty()
                ) {
                    oneDriveClient.invalidateFolderCache(profile.accountFingerprint)
                }
            }.map { uploadedItemId ->
                CloudImportSource(
                    serviceType = CloudServiceType.OneDrive,
                    remoteIdOrPath = uploadedItemId,
                    displayPath = destination.resolveDisplayPath(fileName)
                )
            }
        }
    }

    private suspend fun <T> withAuthTokenRetry(
        acquireToken: suspend (forceRefresh: Boolean) -> Result<String>,
        preserveInitialFailureOnRefreshError: Boolean,
        block: suspend (accessToken: String) -> Result<T>,
    ): Result<T> {
        val token = acquireToken(false).getOrElse { return Result.failure(it) }
        val first = block(token)
        if (first.isFailure && first.exceptionOrNull() is RemoteAuthException) {
            val refreshed = acquireToken(true).getOrElse { err ->
                return if (preserveInitialFailureOnRefreshError) first else Result.failure(err)
            }
            return block(refreshed)
        }
        return first
    }

    // endregion

    // region 5. State Machine & Persistence Internals

    private class TaskKeyLookup<K>(
        val unfinished: HashMap<K, TransferTask>,
        val retryable: HashMap<K, TransferTask>,
    )

    private inline fun <K> buildTaskKeyLookupLocked(
        direction: TransferDirection,
        keyOf: (TransferTask) -> K?,
    ): TaskKeyLookup<K> {
        val unfinished = HashMap<K, TransferTask>()
        val retryable = HashMap<K, TransferTask>()
        for (task in tasksById.values) {
            if (task.direction != direction) continue
            val key = keyOf(task) ?: continue
            if (task.status.isUnfinished) {
                unfinished.putIfAbsent(key, task)
            } else if (task.status == TransferStatus.Failed || task.status == TransferStatus.Cancelled) {
                retryable[key] = task
            }
        }
        return TaskKeyLookup(unfinished = unfinished, retryable = retryable)
    }

    private fun <K> registerQueuedTaskLocked(
        task: TransferTask,
        key: K,
        lookup: TaskKeyLookup<K>,
    ) {
        tasksById[task.taskId] = task
        lookup.unfinished[key] = task
        activeBatchTaskIds.add(task.taskId)
    }

    private fun restorePersistedState() {
        val loaded = queueStore.load()
        val reconciled = queueStore.reconcileForColdStart(loaded)
        if (reconciled.tasks.isEmpty() && !reconciled.wifiOnly) return

        val shouldResave = reconciled != loaded
        synchronized(stateLock) {
            wifiOnly = reconciled.wifiOnly
            val preExisting = LinkedHashMap(tasksById)
            tasksById.clear()
            for (task in reconciled.tasks) {
                if (task.taskId !in preExisting) {
                    tasksById[task.taskId] = task
                }
            }
            for ((id, task) in preExisting) {
                tasksById[id] = task
            }
            if (activeBatchTaskIds.isEmpty()) {
                activeBatchTaskIds.addAll(reconciled.activeBatchTaskIds)
            }
            if (reconciled.hasUnacknowledgedErrors) {
                hasUnacknowledgedErrors = true
            }
            publishLocked(if (shouldResave) PersistMode.Immediate else PersistMode.None)
        }
    }

    private fun isPausable(status: TransferStatus): Boolean =
        status == TransferStatus.Queued ||
            status == TransferStatus.Downloading ||
            status == TransferStatus.Uploading

    private fun pauseTaskLocked(task: TransferTask, now: Long): Job? {
        speedTracker.onTaskInactive(task.taskId)
        tasksById[task.taskId] = task.copy(
            status = TransferStatus.Paused,
            transferredBytes = if (task.direction == TransferDirection.Download) task.transferredBytes else 0L,
            updatedAtMillis = now
        )
        return activeJobs.remove(task.taskId)
    }

    private fun requeueTaskLocked(
        task: TransferTask,
        now: Long,
        deferForWifi: Boolean = false,
    ) {
        tasksById[task.taskId] = task.copy(
            status = if (deferForWifi) TransferStatus.Paused else TransferStatus.Queued,
            transferredBytes = if (task.direction == TransferDirection.Download) task.transferredBytes else 0L,
            errorMessage = null,
            updatedAtMillis = now
        )
        activeBatchTaskIds.add(task.taskId)
        if (deferForWifi) {
            wifiPausedTaskIds.add(task.taskId)
        } else {
            wifiPausedTaskIds.remove(task.taskId)
        }
    }

    private fun shouldDeferForWifiLocked(direction: TransferDirection): Boolean =
        direction != TransferDirection.LocalImport && wifiOnly && !isUnmeteredNetwork

    private fun deferRunningNetworkTasksForWifiLocked(now: Long, jobsToCancel: MutableList<Job>) {
        for (task in tasksById.values) {
            if (task.direction != TransferDirection.LocalImport && isPausable(task.status)) {
                wifiPausedTaskIds.add(task.taskId)
                pauseTaskLocked(task, now)?.let(jobsToCancel::add)
            }
        }
    }

    private fun resumeWifiDeferredTasksLocked(now: Long, toLaunch: MutableList<String>) {
        if (wifiPausedTaskIds.isEmpty()) return
        val deferredIds = wifiPausedTaskIds.toList()
        wifiPausedTaskIds.clear()
        for (taskId in deferredIds) {
            val task = tasksById[taskId] ?: continue
            if (task.status == TransferStatus.Paused) {
                requeueTaskLocked(task, now)
                toLaunch.add(taskId)
            }
        }
    }

    private fun registerNetworkMonitor() {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        try {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    onNetworkUnmeteredChanged(capabilities.isUnmeteredInternet())
                }

                override fun onLost(network: Network) {
                    onNetworkUnmeteredChanged(queryIsUnmeteredNetwork())
                }
            })
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to observe network capabilities for Wi-Fi only transfers", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Unable to register default network callback", e)
        }
    }

    private fun onNetworkUnmeteredChanged(unmetered: Boolean) {
        val jobsToCancel = mutableListOf<Job>()
        val toLaunch = mutableListOf<String>()
        val now = System.currentTimeMillis()
        synchronized(stateLock) {
            if (isUnmeteredNetwork == unmetered) return
            isUnmeteredNetwork = unmetered
            if (wifiOnly) {
                if (!unmetered) {
                    deferRunningNetworkTasksForWifiLocked(now, jobsToCancel)
                } else {
                    resumeWifiDeferredTasksLocked(now, toLaunch)
                }
                publishLocked(if (jobsToCancel.isNotEmpty() || toLaunch.isNotEmpty()) PersistMode.Immediate else PersistMode.None)
            }
        }
        jobsToCancel.forEach { it.cancel() }
        toLaunch.forEach(::launchTaskWorker)
    }

    private fun queryIsUnmeteredNetwork(): Boolean {
        val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return try {
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            capabilities.isUnmeteredInternet()
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to query active network capabilities", e)
            true
        }
    }

    private fun claimQueuedTask(
        taskId: String,
        targetStatus: TransferStatus,
        resetTransferredBytes: Boolean = false,
    ): TransferTask? = synchronized(stateLock) {
        val current = tasksById[taskId] ?: return null
        if (current.status != TransferStatus.Queued) return null
        val updated = current.copy(
            status = targetStatus,
            transferredBytes = if (resetTransferredBytes) 0L else current.transferredBytes,
            updatedAtMillis = System.currentTimeMillis()
        )
        tasksById[taskId] = updated
        publishLocked()
        updated
    }

    private inline fun completeTask(taskId: String, transform: (TransferTask) -> TransferTask) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            speedTracker.onTaskInactive(taskId)
            wifiPausedTaskIds.remove(taskId)
            tasksById[taskId] = transform(current)
            activeJobs.remove(taskId)
            reconcileBatchCompletionLocked()
            publishLocked()
        }
    }

    private inline fun removeTasksWhere(
        afterRemoveLocked: () -> Unit,
        predicate: (TransferTask) -> Boolean,
    ) {
        val removedDownloadIds = mutableListOf<String>()
        synchronized(stateLock) {
            val iterator = tasksById.entries.iterator()
            while (iterator.hasNext()) {
                val (id, task) = iterator.next()
                if (predicate(task)) {
                    iterator.remove()
                    activeBatchTaskIds.remove(id)
                    if (task.direction == TransferDirection.Download) {
                        removedDownloadIds.add(id)
                    }
                }
            }
            afterRemoveLocked()
            publishLocked()
        }
        removedDownloadIds.forEach { partFileFor(it).delete() }
    }

    private fun handleTaskCancellation(taskId: String, partFile: File?, callerJob: Job?) {
        val shouldDeletePart = synchronized(stateLock) {
            val activeJob = activeJobs[taskId]
            if (callerJob != null && activeJob != null && activeJob !== callerJob) {
                // Superseded by a newer worker after pause -> fast resume.
                return
            }
            if (callerJob == null || activeJob === callerJob) {
                activeJobs.remove(taskId)
            }
            speedTracker.onTaskInactive(taskId)
            val current = tasksById[taskId]
            val isPaused = current?.status == TransferStatus.Paused
            if (!isPaused) {
                wifiPausedTaskIds.remove(taskId)
                if (current != null && current.status.isRunning) {
                    tasksById[taskId] = current.copy(
                        status = TransferStatus.Cancelled,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                }
                reconcileBatchCompletionLocked()
            }
            publishLocked()
            !isPaused
        }
        if (shouldDeletePart) {
            partFile?.delete()
        }
    }

    private fun updateProgress(
        taskId: String,
        expectedStatus: TransferStatus,
        transferredBytes: Long,
        totalBytes: Long,
    ) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            if (current.status != expectedStatus) return
            val resolvedTotal = if (totalBytes > 0L) totalBytes else current.totalBytes
            if (current.transferredBytes == transferredBytes && current.totalBytes == resolvedTotal) return
            speedTracker.onTaskProgress(taskId, transferredBytes, SystemClock.elapsedRealtime())
            tasksById[taskId] = current.copy(
                transferredBytes = transferredBytes,
                totalBytes = resolvedTotal,
                updatedAtMillis = System.currentTimeMillis()
            )
            publishLocked(PersistMode.Throttled)
        }
    }

    private fun markTaskFailed(taskId: String, message: String) {
        synchronized(stateLock) {
            val current = tasksById[taskId] ?: return
            speedTracker.onTaskInactive(taskId)
            wifiPausedTaskIds.remove(taskId)
            activeJobs.remove(taskId)
            tasksById[taskId] = current.copy(
                status = TransferStatus.Failed,
                errorMessage = message,
                updatedAtMillis = System.currentTimeMillis()
            )
            hasUnacknowledgedErrors = true
            reconcileBatchCompletionLocked()
            publishLocked()
        }
    }

    private fun resetCompletedBatchIfIdleLocked() {
        if (tasksById.values.none { it.status.isUnfinished }) {
            activeBatchTaskIds.clear()
            acknowledgedCompletionToken = batchCompletionToken
        }
    }

    private fun clearErrorFlagIfNoFailedLocked() {
        if (tasksById.values.none { it.status == TransferStatus.Failed }) {
            hasUnacknowledgedErrors = false
        }
    }

    private fun reconcileBatchCompletionLocked() {
        if (tasksById.values.any { it.status.isUnfinished }) return

        val batch = activeBatchTaskIds.mapNotNull { tasksById[it] }
        val hasFailed = batch.any { it.status == TransferStatus.Failed }
        val hasCompleted = batch.any { it.status == TransferStatus.Completed }

        when {
            hasFailed -> hasUnacknowledgedErrors = true
            hasCompleted -> batchCompletionToken += 1L
            else -> activeBatchTaskIds.clear()
        }
    }

    private fun publishLocked(persistMode: PersistMode = PersistMode.Immediate) {
        val orderedTasks = tasksById.values.toList().asReversed()
        val (bytesPerSecond, etaSeconds) = speedTracker.resolveSpeedAndEta(
            tasks = tasksById.values,
            nowMs = SystemClock.elapsedRealtime(),
        )
        val waitingForWifi = wifiOnly &&
            !isUnmeteredNetwork &&
            wifiPausedTaskIds.any { tasksById[it]?.status == TransferStatus.Paused }
        val nextSnapshot = TransferSnapshot(
            tasks = orderedTasks,
            activeBatchTaskIds = activeBatchTaskIds.toSet(),
            batchCompletionToken = batchCompletionToken,
            acknowledgedCompletionToken = acknowledgedCompletionToken,
            hasUnacknowledgedErrors = hasUnacknowledgedErrors,
            bytesPerSecond = bytesPerSecond,
            estimatedRemainingSeconds = etaSeconds,
            wifiOnly = wifiOnly,
            isWaitingForWifi = waitingForWifi,
        )
        _snapshot.value = nextSnapshot

        val shouldPersist = when (persistMode) {
            PersistMode.None -> false
            PersistMode.Immediate -> true
            PersistMode.Throttled -> {
                val now = System.currentTimeMillis()
                if (now - lastProgressPersistMillis >= PROGRESS_PERSIST_INTERVAL_MS) {
                    lastProgressPersistMillis = now
                    true
                } else {
                    false
                }
            }
        }
        if (shouldPersist) {
            if (persistMode == PersistMode.Immediate) {
                lastProgressPersistMillis = System.currentTimeMillis()
            }
            schedulePersist(
                PersistedTransferQueueState(
                    tasks = tasksById.values.toList(),
                    activeBatchTaskIds = activeBatchTaskIds.toList(),
                    hasUnacknowledgedErrors = hasUnacknowledgedErrors,
                    wifiOnly = wifiOnly,
                )
            )
        }

        val fgNeeded = nextSnapshot.isForegroundServiceActive
        if (fgNeeded != lastForegroundNeeded) {
            lastForegroundNeeded = fgNeeded
            runCatching { onForegroundNeededChanged(fgNeeded) }
                .onFailure { Log.w(TAG, "Foreground service notification callback failed", it) }
        }
    }

    /**
     * Coalesces bursty persistence requests so disk writes always flush the latest queue snapshot
     * without piling up redundant JSON serializations on [persistDispatcher].
     */
    private fun schedulePersist(state: PersistedTransferQueueState) {
        pendingPersistState.set(state)
        if (persistScheduled.compareAndSet(false, true)) {
            launchPersistDrain()
        }
    }

    private fun launchPersistDrain() {
        scope.launch(persistDispatcher) {
            try {
                while (true) {
                    val next = pendingPersistState.getAndSet(null) ?: break
                    queueStore.save(next)
                }
            } finally {
                persistScheduled.set(false)
                if (pendingPersistState.get() != null && persistScheduled.compareAndSet(false, true)) {
                    launchPersistDrain()
                }
            }
        }
    }

    private fun partFileFor(taskId: String): File = queueStore.partFileFor(taskId)

    private class TransferSpeedTracker {
        private val lastBytesByTask = HashMap<String, Long>()
        private var windowStartMs = 0L
        private var windowBytes = 0L
        private var lastProgressAtMs = 0L
        private var smoothedBytesPerSecond = 0.0

        fun onTaskProgress(taskId: String, transferredBytes: Long, nowMs: Long) {
            val previous = lastBytesByTask.put(taskId, transferredBytes)
            val delta = if (previous == null) 0L else (transferredBytes - previous).coerceAtLeast(0L)
            lastProgressAtMs = nowMs
            if (windowStartMs == 0L) {
                windowStartMs = nowMs
                windowBytes = delta
                return
            }
            windowBytes += delta
            val elapsedMs = nowMs - windowStartMs
            if (elapsedMs >= SPEED_SAMPLE_WINDOW_MS) {
                val instantRate = windowBytes.toDouble() * 1000.0 / elapsedMs.toDouble()
                smoothedBytesPerSecond = if (smoothedBytesPerSecond <= 0.0) {
                    instantRate
                } else {
                    SPEED_EMA_ALPHA * instantRate + (1.0 - SPEED_EMA_ALPHA) * smoothedBytesPerSecond
                }
                windowStartMs = nowMs
                windowBytes = 0L
            }
        }

        fun onTaskInactive(taskId: String) {
            lastBytesByTask.remove(taskId)
        }

        fun reset() {
            lastBytesByTask.clear()
            windowStartMs = 0L
            windowBytes = 0L
            lastProgressAtMs = 0L
            smoothedBytesPerSecond = 0.0
        }

        fun resolveSpeedAndEta(tasks: Collection<TransferTask>, nowMs: Long): Pair<Long, Long?> {
            var hasActiveByteNetworkTask = false
            var remainingBytes = 0L
            for (task in tasks) {
                if (task.direction == TransferDirection.LocalImport || task.isUnitProgress) continue
                if (task.status == TransferStatus.Downloading || task.status == TransferStatus.Uploading) {
                    hasActiveByteNetworkTask = true
                }
                if (task.status.isRunning && task.totalBytes > 0L) {
                    remainingBytes += (task.totalBytes - task.transferredBytes).coerceAtLeast(0L)
                }
            }
            if (!hasActiveByteNetworkTask) {
                reset()
                return 0L to null
            }
            if (lastProgressAtMs > 0L && nowMs - lastProgressAtMs > SPEED_STALE_TIMEOUT_MS) {
                smoothedBytesPerSecond = 0.0
                return 0L to null
            }
            val speed = smoothedBytesPerSecond.toLong().coerceAtLeast(0L)
            if (speed <= 0L || remainingBytes <= 0L) return speed to null
            val etaSeconds = ((remainingBytes + speed - 1L) / speed).coerceIn(1L, MAX_ETA_SECONDS)
            return speed to etaSeconds
        }
    }

    // endregion
}

private fun NetworkCapabilities.isUnmeteredInternet(): Boolean {
    if (!hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
    return hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
        hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}

private fun buildRemoteUploadPath(destination: CloudUploadDestination, fileName: String): String {
    val segments = buildList {
        destination.parentRemoteIdOrPath
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .let(::addAll)
        destination.relativeSubdirectories
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .let(::addAll)
        add(fileName)
    }
    return "/${segments.joinToString("/")}"
}

internal fun sanitizeUploadFileName(rawFileName: String, fallbackTitle: String): String {
    val cleaned = rawFileName.replace(ILLEGAL_UPLOAD_FILENAME_CHARS, "_").trim()
    if (cleaned.isNotEmpty()) return cleaned
    val fallback = fallbackTitle.replace(ILLEGAL_UPLOAD_FILENAME_CHARS, "_").trim()
    return if (fallback.isNotEmpty()) fallback else "book"
}
