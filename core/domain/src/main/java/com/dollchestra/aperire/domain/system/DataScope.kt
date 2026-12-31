package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

/**
 * 数据维度选择项，用于云端同步与本地数据备份恢复。
 */
@Serializable
data class DataScopeOptions(
    val readingProgress: Boolean = true,
    val annotations: Boolean = true,
    val categories: Boolean = true,
    val readingHistory: Boolean = true,
    val includeCovers: Boolean = true,
    val settings: Boolean = true
) {
    val hasAnySelected: Boolean
        get() = readingProgress || annotations || categories || readingHistory || includeCovers || settings

    val hasBookDataSelected: Boolean
        get() = readingProgress || annotations || categories || readingHistory || includeCovers

    val selectedCount: Int
        get() = listOf(readingProgress, annotations, categories, readingHistory, includeCovers, settings).count { it }

    val isAllSelected: Boolean
        get() = readingProgress && annotations && categories && readingHistory && includeCovers && settings

    companion object {
        val ALL = DataScopeOptions(
            readingProgress = true,
            annotations = true,
            categories = true,
            readingHistory = true,
            includeCovers = true,
            settings = true
        )
        val NONE = DataScopeOptions(
            readingProgress = false,
            annotations = false,
            categories = false,
            readingHistory = false,
            includeCovers = false,
            settings = false
        )
    }
}

/**
 * 备份快照摘要，供导入恢复前展示确认信息。
 */
data class BackupSnapshotSummary(
    val version: Int,
    val appVersionName: String = "",
    val deviceName: String,
    val exportTime: Long,
    val progressCount: Int,
    val bookmarkCount: Int,
    val categoryCount: Int,
    val historyCount: Int,
    val hasSettings: Boolean,
    val bookCount: Int = progressCount,
    val onShelfBookCount: Int = bookCount,
    val archivedBookCount: Int = 0,
    val coverCount: Int = 0,
)

/**
 * 备份/同步快照恢复后的结构化合并统计，供界面反馈已恢复书目、历史与封面情况。
 */
data class RestoreSnapshotResult(
    val restoredBookCount: Int = 0,
    val onShelfBookCount: Int = 0,
    val archivedBookCount: Int = 0,
    val restoredHistoryCount: Int = 0,
    val restoredBookmarkCount: Int = 0,
    val restoredCoverCount: Int = 0,
    val purgedBookCount: Int = 0,
)

/**
 * 本地物理存储占用五分类细分统计（单位：字节）。
 */
data class StorageBreakdown(
    val bookBytes: Long = 0L,
    val onlineCacheBytes: Long = 0L,
    val resourceBytes: Long = 0L,
    val appDataBytes: Long = 0L,
    val temporaryCacheBytes: Long = 0L,
) {
    val totalBytes: Long
        get() = bookBytes + onlineCacheBytes + resourceBytes + appDataBytes + temporaryCacheBytes
}

data class OrphanCoverCleanupResult(
    val deletedCount: Int = 0,
    val freedBytes: Long = 0L,
)

@Serializable
enum class AutoBackupInterval(val hours: Long) {
    EVERY_12_HOURS(12L),
    DAILY(24L),
    EVERY_3_DAYS(72L),
    WEEKLY(168L)
}

/**
 * 本地定时自动备份策略与目录配置。
 */
@Serializable
data class LocalBackupSettings(
    val autoBackupEnabled: Boolean = false,
    val directoryUri: String = "",
    val directoryDisplayName: String = "",
    val interval: AutoBackupInterval = AutoBackupInterval.DAILY,
    val maxRetainedBackups: Int = DEFAULT_MAX_RETAINED_BACKUPS,
    val scope: DataScopeOptions = DataScopeOptions.ALL,
    val lastAutoBackupTime: Long = 0L
) {
    val hasDirectory: Boolean
        get() = directoryUri.isNotBlank()

    companion object {
        const val DEFAULT_MAX_RETAINED_BACKUPS = 5
        val RETAINED_COUNT_OPTIONS = listOf(3, 5, 10, 20)
        val DEFAULT = LocalBackupSettings()
    }
}

fun SyncSettings.toDataScopeOptions(): DataScopeOptions = DataScopeOptions(
    readingProgress = syncReadingProgress,
    annotations = syncAnnotations,
    categories = syncCategories,
    readingHistory = syncHistory,
    includeCovers = syncCovers,
    settings = syncSettings
)

fun SyncSettings.copyFromDataScope(options: DataScopeOptions): SyncSettings = copy(
    syncReadingProgress = options.readingProgress,
    syncAnnotations = options.annotations,
    syncCategories = options.categories,
    syncHistory = options.readingHistory,
    syncCovers = options.includeCovers,
    syncSettings = options.settings
)
