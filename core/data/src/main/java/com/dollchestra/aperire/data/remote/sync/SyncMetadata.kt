package com.dollchestra.aperire.data.remote.sync

import com.dollchestra.aperire.domain.book.BookCreator
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val SNAPSHOT_SCHEMA_VERSION = 1

@OptIn(ExperimentalSerializationApi::class)
internal val SyncJson = Json {
    prettyPrint = false
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/**
 * `.aperire` 备份归档头部摘要清单（`manifest.json`），用于恢复前毫秒级预览。
 */
@Serializable
data class AperireBackupManifest(
    val formatVersion: Int = SNAPSHOT_SCHEMA_VERSION,
    val appVersionName: String = "",
    val deviceName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val scope: DataScopeOptions = DataScopeOptions.ALL,
    val stats: BackupManifestStats = BackupManifestStats()
) {
    fun toSummary(): BackupSnapshotSummary = BackupSnapshotSummary(
        version = formatVersion,
        appVersionName = appVersionName,
        deviceName = deviceName,
        exportTime = createdAt,
        progressCount = stats.progressCount,
        bookmarkCount = stats.bookmarkCount,
        categoryCount = stats.categoryCount,
        historyCount = stats.historyCount,
        hasSettings = stats.hasSettings,
        bookCount = stats.bookCount,
        onShelfBookCount = stats.onShelfBookCount,
        archivedBookCount = stats.archivedBookCount,
        coverCount = stats.coverCount,
    )
}

@Serializable
data class BackupManifestStats(
    val bookCount: Int = 0,
    val onShelfBookCount: Int = 0,
    val archivedBookCount: Int = 0,
    val progressCount: Int = 0,
    val historyCount: Int = 0,
    val bookmarkCount: Int = 0,
    val categoryCount: Int = 0,
    val coverCount: Int = 0,
    val hasSettings: Boolean = false
)

/**
 * 本地 `.aperire`（`snapshot.json`）与云端多端同步（`sync_snapshot.json`）共用的统一快照结构。
 * 以书目稳定 [SnapshotBookRecord.bookUuid] 为一级主键，配合 [SnapshotBookRecord.fingerprints] 实现跨设备与跨版本无感对齐。
 */
@Serializable
data class SnapshotPayload(
    val schemaVersion: Int = SNAPSHOT_SCHEMA_VERSION,
    val deviceId: String = "",
    val deviceName: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val books: List<SnapshotBookRecord> = emptyList(),
    val progress: List<SnapshotProgressRecord>? = null,
    val history: List<SnapshotHistoryRecord>? = null,
    val bookmarks: List<SnapshotBookmarkRecord>? = null,
    val nativeFootnotePatches: List<SnapshotNativeFootnotePatchRecord>? = null,
    val categories: SnapshotCategoriesPayload? = null,
    val settings: SnapshotAppSettingsRecord? = null,
    val tombstones: List<SnapshotTombstone> = emptyList()
)

@Serializable
data class SnapshotBookRecord(
    val bookUuid: String,
    val shelfState: ShelfState = ShelfState.ON_SHELF,
    val shelfStateUpdatedAt: Long = 0L,
    val title: String,
    val author: String? = null,
    val authors: List<String>? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val description: String? = null,
    val wordCount: Long = 0L,
    val totalChapters: Int = 0,
    val originalTitle: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val illustrators: List<String>? = null,
    val translator: String? = null,
    val translators: List<String>? = null,
    val extraCreators: List<BookCreator>? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val subjectList: List<String>? = null,
    val rights: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
    val editedMetadataFields: Set<String>? = null,
    val coverHash: String? = null,
    val coverUpdatedAt: Long = 0L,
    val metadataUpdatedAt: Long = 0L,
    val createdAt: Long = 0L,
    val lastReadAt: Long = 0L,
    val portableSource: SnapshotPortableSource? = null,
    val fingerprints: List<SnapshotFingerprint> = emptyList()
)

/**
 * 便携远端来源定位（仅包含 WEBDAV / GOOGLE_DRIVE / ONLINE_PLUGIN，严禁包含本机路径或 SAF URI）。
 */
@Serializable
data class SnapshotPortableSource(
    val originType: BookSourceOrigin,
    val originUri: String,
    val originDisplayPath: String? = null,
    val originMetaJson: String? = null,
    val originalFileName: String = "",
    val fileSize: Long = 0L,
    val format: String? = null
)

@Serializable
data class SnapshotFingerprint(
    val fileHash: String,
    val fileSize: Long = 0L,
    val format: String? = null,
    val recordedAt: Long = 0L
)

@Serializable
data class SnapshotProgressRecord(
    val bookUuid: String,
    val resumeChapterIndex: Int = 0,
    val resumeCharOffset: Int = 0,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float = 0f,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = 0L,
    val completedAt: Long? = null
)

@Serializable
data class SnapshotHistoryRecord(
    val bookUuid: String,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null
)

@Serializable
data class SnapshotBookmarkRecord(
    val bookmarkUuid: String,
    val bookUuid: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val endCharOffset: Int? = null,
    val chapterTitle: String? = null,
    val title: String = "",
    val snippet: String = "",
    val quote: String = "",
    val textPrefix: String = "",
    val textSuffix: String = "",
    val isCrossBlock: Boolean = false,
    val content: String = "",
    val pinnedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
)

@Serializable
data class SnapshotNativeFootnotePatchRecord(
    val patchUuid: String,
    val bookUuid: String,
    val chapterIndex: Int,
    val nativeKey: String,
    val nativeAnchorId: String? = null,
    val op: NativeFootnotePatchOp,
    val content: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val deletedAt: Long? = null,
)

@Serializable
data class SnapshotCategoriesPayload(
    val categories: List<SnapshotCategoryItem> = emptyList(),
    val bookBindings: List<SnapshotCategoryBinding> = emptyList()
)

@Serializable
data class SnapshotCategoryItem(
    val name: String,
    val displayOrder: Int = 0,
    val createdAt: Long = 0L,
    val autoRuleJson: String? = null,
    val updatedAt: Long = 0L
)

@Serializable
data class SnapshotCategoryBinding(
    val categoryName: String,
    val bookUuid: String
)

@Serializable
data class SnapshotTombstone(
    val bookUuid: String,
    val purgedAt: Long
)

/**
 * 便携应用偏好快照（严格剔除本机目录路径、本地字体配置与云盘认证凭据）。
 */
@Serializable
data class SnapshotAppSettingsRecord(
    val updatedAt: Long = System.currentTimeMillis(),
    val appearanceSettings: AppearanceSettings? = null,
    val readingSettings: ReadingSettings? = null,
    val bookshelfSettings: BookshelfSettings? = null,
    val bookManagementSettings: BookManagementSettings? = null
)
