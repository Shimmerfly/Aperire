package com.dollchestra.aperire.data.transfer

import android.content.Context
import android.util.Log
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

@Serializable
internal data class PersistedTransferQueueState(
    val tasks: List<TransferTask> = emptyList(),
    val activeBatchTaskIds: List<String> = emptyList(),
    val hasUnacknowledgedErrors: Boolean = false,
    val wifiOnly: Boolean = false,
)

/**
 * 传输队列快照与断点分片目录的原子持久化存储（`filesDir/transfers/`）。
 */
class TransferQueueStore internal constructor(
    private val baseDir: File,
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, BASE_DIR_NAME))

    companion object {
        private const val TAG = "TransferQueueStore"
        private const val BASE_DIR_NAME = "transfers"
        private const val PARTS_DIR_NAME = "parts"
        private const val STATE_FILE_NAME = "queue_state.json"
        private const val TEMP_STATE_FILE_NAME = "queue_state.json.tmp"
        internal const val MAX_PERSISTED_TERMINAL_TASKS = 100
    }

    private val ioLock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val partsDir: File
        get() = File(baseDir, PARTS_DIR_NAME)

    private val stateFile: File
        get() = File(baseDir, STATE_FILE_NAME)

    private val tempStateFile: File
        get() = File(baseDir, TEMP_STATE_FILE_NAME)

    fun partFileFor(taskId: String): File = File(partsDir, "$taskId.part")

    internal fun load(): PersistedTransferQueueState = synchronized(ioLock) {
        if (tempStateFile.isFile) {
            tempStateFile.delete()
        }
        val file = stateFile
        if (!file.isFile || file.length() <= 0L) {
            return PersistedTransferQueueState()
        }
        return runCatching {
            json.decodeFromString<PersistedTransferQueueState>(file.readText(Charsets.UTF_8))
        }.onFailure { t ->
            Log.w(TAG, "Failed to parse persisted transfer queue, starting fresh", t)
        }.getOrDefault(PersistedTransferQueueState())
    }

    internal fun save(state: PersistedTransferQueueState) = synchronized(ioLock) {
        val prunedTasks = pruneTerminalTasks(state.tasks)
        val validIds = prunedTasks.mapTo(HashSet(prunedTasks.size)) { it.taskId }
        val normalized = state.copy(
            tasks = prunedTasks,
            activeBatchTaskIds = state.activeBatchTaskIds.filter { it in validIds }
        )

        runCatching {
            baseDir.mkdirs()
            val payload = json.encodeToString(normalized)
            val tmp = tempStateFile
            FileOutputStream(tmp).use { fos ->
                fos.write(payload.toByteArray(Charsets.UTF_8))
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: Exception) {
                    // Best-effort fsync on filesystems that reject sync.
                }
            }
            val target = stateFile
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed to persist transfer queue state", t)
        }
    }

    internal fun cleanupOrphanPartFiles(keepTaskIds: Set<String>) {
        synchronized(ioLock) {
            val dir = partsDir
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".part")) {
                    val id = file.name.removeSuffix(".part")
                    if (id !in keepTaskIds) {
                        file.delete()
                    }
                }
            }
        }
    }

    /**
     * 将持久化快照校准为冷启动可恢复状态：运行态收敛为 [TransferStatus.Paused]，
     * 下载任务以磁盘真实 `.part` 大小校准已传输字节，上传与本地导入重置已传输字节。
     */
    internal fun reconcileForColdStart(raw: PersistedTransferQueueState): PersistedTransferQueueState {
        if (raw.tasks.isEmpty()) {
            cleanupOrphanPartFiles(emptySet())
            return PersistedTransferQueueState(wifiOnly = raw.wifiOnly)
        }

        val reconciledTasks = raw.tasks.map { task ->
            when (task.direction) {
                TransferDirection.Upload,
                TransferDirection.LocalImport -> when {
                    task.status.isRunning || task.status == TransferStatus.Paused -> task.copy(
                        status = TransferStatus.Paused,
                        transferredBytes = 0L
                    )
                    task.status == TransferStatus.Failed -> task.copy(transferredBytes = 0L)
                    else -> task
                }
                TransferDirection.Download -> {
                    val partFile = partFileFor(task.taskId)
                    val diskBytes = if (partFile.isFile) partFile.length().coerceAtLeast(0L) else 0L
                    when {
                        task.status.isRunning || task.status == TransferStatus.Paused -> {
                            val calibratedBytes = if (task.totalBytes > 0L) {
                                diskBytes.coerceAtMost(task.totalBytes)
                            } else {
                                diskBytes
                            }
                            task.copy(
                                status = TransferStatus.Paused,
                                transferredBytes = calibratedBytes
                            )
                        }
                        task.status == TransferStatus.Failed -> task.copy(transferredBytes = diskBytes)
                        else -> task
                    }
                }
            }
        }

        val keepPartIds = reconciledTasks
            .asSequence()
            .filter {
                it.direction == TransferDirection.Download &&
                    (it.status == TransferStatus.Paused || it.status == TransferStatus.Failed)
            }
            .map { it.taskId }
            .toSet()
        cleanupOrphanPartFiles(keepPartIds)

        val hasFailed = reconciledTasks.any { it.status == TransferStatus.Failed }
        val validBatchIds = reconciledTasks.mapTo(HashSet(reconciledTasks.size)) { it.taskId }
        val restoredBatchIds = raw.activeBatchTaskIds.filter { it in validBatchIds }.ifEmpty {
            reconciledTasks.filter { it.status == TransferStatus.Paused }.map { it.taskId }
        }

        return PersistedTransferQueueState(
            tasks = reconciledTasks,
            activeBatchTaskIds = restoredBatchIds,
            hasUnacknowledgedErrors = raw.hasUnacknowledgedErrors && hasFailed,
            wifiOnly = raw.wifiOnly,
        )
    }

    private fun pruneTerminalTasks(tasks: List<TransferTask>): List<TransferTask> {
        val terminalCount = tasks.count {
            it.status == TransferStatus.Completed || it.status == TransferStatus.Cancelled
        }
        if (terminalCount <= MAX_PERSISTED_TERMINAL_TASKS) return tasks
        var toDrop = terminalCount - MAX_PERSISTED_TERMINAL_TASKS
        return tasks.filter { task ->
            val isDroppable = task.status == TransferStatus.Completed ||
                task.status == TransferStatus.Cancelled
            if (isDroppable && toDrop > 0) {
                toDrop -= 1
                false
            } else {
                true
            }
        }
    }
}
