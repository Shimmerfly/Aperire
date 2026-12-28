package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookTombstoneEntity
import com.dollchestra.aperire.data.db.BookWithSource
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.library.BookCategoryBinding
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.RestoreSnapshotResult
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import uniffi.aperire_core.computeSyncMergePlanFfi

@Serializable
private data class RustSyncMergeRequestDto(
    val now: Long,
    val tombstoneRetentionMs: Long,
    val includeCovers: Boolean,
    val mergeProgress: Boolean,
    val mergeBookmarks: Boolean,
    val mergeCategories: Boolean,
    val mergeHistory: Boolean,
    val availableLocalCoverHashes: List<String>,
    val localBooks: List<RustLocalBookInputDto>,
    val localFingerprints: List<RustLocalFingerprintInputDto>,
    val localTombstones: List<SnapshotTombstone>,
    val localProgress: List<RustLocalProgressInputDto>,
    val localBookmarks: List<RustLocalBookmarkInputDto>,
    val localHistory: List<RustLocalHistoryInputDto>,
    val remoteSnapshotJson: String,
)

@Serializable
private data class RustLocalBookSourceDto(
    val originType: String,
    val originUri: String? = null,
    val originDisplayPath: String? = null,
    val originMetaJson: String? = null,
    val localFileUri: String? = null,
    val originalFileName: String = "",
    val fileHash: String? = null,
    val fileSize: Long = 0L,
    val format: String? = null,
    val attachedAt: Long = 0L,
)

@Serializable
private data class RustLocalBookInputDto(
    val id: Long,
    val bookUuid: String,
    val shelfState: String,
    val shelfStateUpdatedAt: Long,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverHash: String? = null,
    val coverUpdatedAt: Long,
    val coverProbeState: String,
    val wordCount: Long,
    val totalChapters: Int,
    val metadataJson: String? = null,
    val metadataUpdatedAt: Long,
    val createdAt: Long,
    val lastReadAt: Long,
    val source: RustLocalBookSourceDto? = null,
)

@Serializable
private data class RustLocalFingerprintInputDto(
    val bookId: Long,
    val fileHash: String,
)

@Serializable
private data class RustLocalProgressInputDto(
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int,
    val readCharOffset: Int,
    val readChapterProgress: Float,
    val readProgressPercent: Float,
    val updatedAt: Long,
)

@Serializable
private data class RustLocalBookmarkInputDto(
    val bookmarkUuid: String,
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
)

@Serializable
private data class RustLocalHistoryInputDto(
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null,
)

@Serializable
private data class RustBookTargetRefDto(
    val localBookId: Long? = null,
    val insertedBookUuid: String? = null,
)

@Serializable
private data class RustMergedBookUpdateDto(
    val localId: Long,
    val bookUuid: String,
    val shelfState: String,
    val shelfStateUpdatedAt: Long,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverHash: String? = null,
    val coverUpdatedAt: Long,
    val coverProbeState: String,
    val wordCount: Long,
    val totalChapters: Int,
    val metadataJson: String? = null,
    val metadataUpdatedAt: Long,
    val lastReadAt: Long,
)

@Serializable
private data class RustMergedBookInsertDto(
    val bookUuid: String,
    val shelfState: String,
    val shelfStateUpdatedAt: Long,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverHash: String? = null,
    val coverUpdatedAt: Long,
    val coverProbeState: String,
    val wordCount: Long,
    val totalChapters: Int,
    val metadataJson: String? = null,
    val metadataUpdatedAt: Long,
    val createdAt: Long,
    val lastReadAt: Long,
)

@Serializable
private data class RustMergedSourceUpsertDto(
    val target: RustBookTargetRefDto,
    val originType: String,
    val originUri: String,
    val originDisplayPath: String? = null,
    val originMetaJson: String? = null,
    val originalFileName: String = "",
    val fileHash: String? = null,
    val fileSize: Long = 0L,
    val format: String? = null,
    val attachedAt: Long = 0L,
)

@Serializable
private data class RustMergedFingerprintInsertDto(
    val target: RustBookTargetRefDto,
    val fileHash: String,
    val fileSize: Long = 0L,
    val format: String? = null,
    val recordedAt: Long = 0L,
)

@Serializable
private data class RustMergedProgressSaveDto(
    val target: RustBookTargetRefDto,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int,
    val readCharOffset: Int,
    val readChapterProgress: Float,
    val readProgressPercent: Float,
    val updatedAt: Long,
)

@Serializable
private data class RustLastReadUpdateDto(
    val target: RustBookTargetRefDto,
    val lastReadAt: Long,
)

@Serializable
private data class RustMergedBookmarkInsertDto(
    val target: RustBookTargetRefDto,
    val bookmarkUuid: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val chapterTitle: String? = null,
    val title: String,
    val snippet: String = "",
    val createdAt: Long = 0L,
)

@Serializable
private data class RustMergedCategoryBindingDto(
    val target: RustBookTargetRefDto,
    val categoryName: String,
)

@Serializable
private data class RustMergedHistoryUpsertDto(
    val target: RustBookTargetRefDto,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null,
)

@Serializable
private data class RustSyncMergeStatsDto(
    val restoredBookCount: Int = 0,
    val onShelfBookCount: Int = 0,
    val archivedBookCount: Int = 0,
    val restoredCoverCount: Int = 0,
    val purgedBookCount: Int = 0,
    val restoredBookmarkCount: Int = 0,
    val restoredHistoryCount: Int = 0,
)

@Serializable
private data class RustSyncMergePlanDto(
    val upsertedTombstones: List<SnapshotTombstone> = emptyList(),
    val deletedLocalBookIds: List<Long> = emptyList(),
    val updatedBooks: List<RustMergedBookUpdateDto> = emptyList(),
    val insertedBooks: List<RustMergedBookInsertDto> = emptyList(),
    val upsertedSources: List<RustMergedSourceUpsertDto> = emptyList(),
    val insertedFingerprints: List<RustMergedFingerprintInsertDto> = emptyList(),
    val savedProgress: List<RustMergedProgressSaveDto> = emptyList(),
    val lastReadUpdates: List<RustLastReadUpdateDto> = emptyList(),
    val insertedBookmarks: List<RustMergedBookmarkInsertDto> = emptyList(),
    val mergedCategories: List<SnapshotCategoryItem> = emptyList(),
    val categoryBindings: List<RustMergedCategoryBindingDto> = emptyList(),
    val upsertedHistory: List<RustMergedHistoryUpsertDto> = emptyList(),
    val stats: RustSyncMergeStatsDto = RustSyncMergeStatsDto(),
)

/**
 * Sans-IO 同步合并执行器：查询本地 Room 状态 -> 交由 Rust `aperire-sync` 计算确定性 [RustSyncMergePlanDto] -> 批量落库。
 */
internal class SnapshotMergeEngine(
    private val context: Context,
    private val db: AppDatabase,
    private val bookRepository: BookRepository,
    private val categoryRepository: CategoryRepository,
    private val annotationRepository: AnnotationRepository,
) {
    suspend fun executeMergePlan(
        remoteSnapshotJson: String,
        scope: DataScopeOptions,
        extractedCoverHashes: Set<String>,
        now: Long,
        tombstoneRetentionMs: Long,
    ): RestoreSnapshotResult {
        val bookDao = db.bookDao()
        bookDao.pruneOldTombstones(now - tombstoneRetentionMs)

        val localRows = bookDao.getAllBooksIncludingArchivedSnapshot()
        val localRowsById = localRows.associateBy { it.book.id }
        val localFingerprints = bookDao.getAllFingerprints()
        val localTombstones = bookDao.getAllTombstones()
        val localProgress = if (scope.readingProgress) bookRepository.getAllProgressSnapshot().values else emptyList()
        val localBookmarks = if (scope.annotations) annotationRepository.getAllBookmarks() else emptyList()
        val localHistory = if (scope.readingHistory) bookRepository.getAllReadingSessions() else emptyList()

        val availableCoverHashes = collectAvailableCoverHashes(extractedCoverHashes)
        val request = RustSyncMergeRequestDto(
            now = now,
            tombstoneRetentionMs = tombstoneRetentionMs,
            includeCovers = scope.includeCovers,
            mergeProgress = scope.readingProgress,
            mergeBookmarks = scope.annotations,
            mergeCategories = scope.categories,
            mergeHistory = scope.readingHistory,
            availableLocalCoverHashes = availableCoverHashes,
            localBooks = localRows.map { it.toRustInput() },
            localFingerprints = localFingerprints.map { RustLocalFingerprintInputDto(it.bookId, it.fileHash) },
            localTombstones = localTombstones.map { SnapshotTombstone(it.bookUuid, it.purgedAt) },
            localProgress = localProgress.map {
                RustLocalProgressInputDto(
                    bookId = it.bookId,
                    resumeChapterIndex = it.resumeChapterIndex,
                    resumeCharOffset = it.resumeCharOffset,
                    resumeChapterProgress = it.resumeChapterProgress,
                    resumeProgressPercent = it.resumeProgressPercent,
                    readChapterIndex = it.readChapterIndex,
                    readCharOffset = it.readCharOffset,
                    readChapterProgress = it.readChapterProgress,
                    readProgressPercent = it.readProgressPercent,
                    updatedAt = it.updatedAt,
                )
            },
            localBookmarks = localBookmarks.map {
                RustLocalBookmarkInputDto(
                    bookmarkUuid = it.bookmarkUuid,
                    bookId = it.bookId,
                    chapterIndex = it.chapterIndex,
                    charOffset = it.charOffset,
                )
            },
            localHistory = localHistory.map {
                RustLocalHistoryInputDto(
                    bookId = it.bookId,
                    startedAt = it.startedAt,
                    endedAt = it.endedAt,
                    startChapterTitle = it.startChapterTitle,
                    endChapterTitle = it.endChapterTitle,
                )
            },
            remoteSnapshotJson = remoteSnapshotJson,
        )

        val requestJson = SyncJson.encodeToString(request)
        val planJson = computeSyncMergePlanFfi(requestJson)
        val plan = SyncJson.decodeFromString(RustSyncMergePlanDto.serializer(), planJson)

        applyPlanInCurrentTransaction(plan, localRowsById)

        return RestoreSnapshotResult(
            restoredBookCount = plan.stats.restoredBookCount,
            onShelfBookCount = plan.stats.onShelfBookCount,
            archivedBookCount = plan.stats.archivedBookCount,
            restoredHistoryCount = plan.stats.restoredHistoryCount,
            restoredBookmarkCount = plan.stats.restoredBookmarkCount,
            restoredCoverCount = plan.stats.restoredCoverCount,
            purgedBookCount = plan.stats.purgedBookCount,
        )
    }

    private suspend fun applyPlanInCurrentTransaction(
        plan: RustSyncMergePlanDto,
        localRowsById: Map<Long, BookWithSource>,
    ) {
        val insertedIdsByUuid = applyBooksInCurrentTransaction(plan, localRowsById)
        val resolveTargetBookId: (RustBookTargetRefDto) -> Long? = { ref ->
            ref.localBookId ?: ref.insertedBookUuid?.let(insertedIdsByUuid::get)
        }
        applySourcesAndFingerprintsInCurrentTransaction(plan, resolveTargetBookId)
        applyProgressAndBookmarksInCurrentTransaction(plan, resolveTargetBookId)
        applyCategoriesInCurrentTransaction(plan, resolveTargetBookId)
        applyHistoryInCurrentTransaction(plan, resolveTargetBookId)
    }

    private suspend fun applyBooksInCurrentTransaction(
        plan: RustSyncMergePlanDto,
        localRowsById: Map<Long, BookWithSource>,
    ): Map<String, Long> {
        val bookDao = db.bookDao()
        if (plan.upsertedTombstones.isNotEmpty()) {
            bookDao.upsertTombstones(
                plan.upsertedTombstones.map { BookTombstoneEntity(it.bookUuid, it.purgedAt) }
            )
        }
        if (plan.deletedLocalBookIds.isNotEmpty()) {
            bookDao.deleteBooks(plan.deletedLocalBookIds)
        }

        val insertedIdsByUuid = HashMap<String, Long>(plan.insertedBooks.size)
        for (insert in plan.insertedBooks) {
            val entity = BookEntity(
                bookUuid = insert.bookUuid,
                shelfState = parseShelfState(insert.shelfState),
                shelfStateUpdatedAt = insert.shelfStateUpdatedAt,
                title = insert.title,
                author = insert.author,
                description = insert.description,
                series = insert.series,
                seriesPosition = insert.seriesPosition,
                coverPath = insert.coverPath,
                coverHash = insert.coverHash,
                coverUpdatedAt = insert.coverUpdatedAt,
                coverProbeState = parseCoverProbeState(insert.coverProbeState),
                wordCount = insert.wordCount,
                totalChapters = insert.totalChapters,
                metadataJson = insert.metadataJson,
                metadataUpdatedAt = insert.metadataUpdatedAt,
                createdAt = insert.createdAt,
                lastReadAt = insert.lastReadAt,
            )
            val newId = bookDao.insertBook(entity)
            insertedIdsByUuid[insert.bookUuid] = newId
        }

        if (plan.updatedBooks.isNotEmpty()) {
            val entities = plan.updatedBooks.mapNotNull { u ->
                val base = localRowsById[u.localId]?.book ?: return@mapNotNull null
                base.copy(
                    bookUuid = u.bookUuid,
                    shelfState = parseShelfState(u.shelfState),
                    shelfStateUpdatedAt = u.shelfStateUpdatedAt,
                    title = u.title,
                    author = u.author,
                    description = u.description,
                    series = u.series,
                    seriesPosition = u.seriesPosition,
                    coverPath = u.coverPath,
                    coverHash = u.coverHash,
                    coverUpdatedAt = u.coverUpdatedAt,
                    coverProbeState = parseCoverProbeState(u.coverProbeState),
                    wordCount = u.wordCount,
                    totalChapters = u.totalChapters,
                    metadataJson = u.metadataJson,
                    metadataUpdatedAt = u.metadataUpdatedAt,
                    lastReadAt = u.lastReadAt,
                )
            }
            if (entities.isNotEmpty()) {
                bookDao.updateBooks(entities)
            }
        }
        return insertedIdsByUuid
    }

    private suspend fun applySourcesAndFingerprintsInCurrentTransaction(
        plan: RustSyncMergePlanDto,
        resolveTargetBookId: (RustBookTargetRefDto) -> Long?,
    ) {
        val bookDao = db.bookDao()
        val sourceEntities = plan.upsertedSources.mapNotNull { s ->
            val bookId = resolveTargetBookId(s.target) ?: return@mapNotNull null
            val origin = runCatching { BookSourceOrigin.valueOf(s.originType) }.getOrNull() ?: return@mapNotNull null
            BookSourceEntity(
                bookId = bookId,
                originType = origin,
                originUri = s.originUri,
                originDisplayPath = s.originDisplayPath,
                originMetaJson = s.originMetaJson,
                localFileUri = null,
                originalFileName = s.originalFileName,
                fileHash = s.fileHash,
                fileSize = s.fileSize,
                format = s.format,
                attachedAt = s.attachedAt,
            )
        }
        if (sourceEntities.isNotEmpty()) bookDao.upsertSources(sourceEntities)

        val fpEntities = plan.insertedFingerprints.mapNotNull { fp ->
            val bookId = resolveTargetBookId(fp.target) ?: return@mapNotNull null
            BookFingerprintEntity(
                bookId = bookId,
                fileHash = fp.fileHash,
                fileSize = fp.fileSize,
                format = fp.format,
                recordedAt = fp.recordedAt,
            )
        }
        if (fpEntities.isNotEmpty()) bookDao.upsertFingerprints(fpEntities)
    }

    private suspend fun applyProgressAndBookmarksInCurrentTransaction(
        plan: RustSyncMergePlanDto,
        resolveTargetBookId: (RustBookTargetRefDto) -> Long?,
    ) {
        if (plan.savedProgress.isNotEmpty() || plan.lastReadUpdates.isNotEmpty()) {
            val progresses = plan.savedProgress.mapNotNull { p ->
                val bookId = resolveTargetBookId(p.target) ?: return@mapNotNull null
                ReadingProgress(
                    bookId = bookId,
                    resumeChapterIndex = p.resumeChapterIndex,
                    resumeCharOffset = p.resumeCharOffset,
                    resumeChapterProgress = p.resumeChapterProgress,
                    resumeProgressPercent = p.resumeProgressPercent,
                    readChapterIndex = p.readChapterIndex,
                    readCharOffset = p.readCharOffset,
                    readChapterProgress = p.readChapterProgress,
                    readProgressPercent = p.readProgressPercent,
                    updatedAt = p.updatedAt,
                )
            }
            val lastReads = LinkedHashMap<Long, Long>(plan.lastReadUpdates.size)
            for (u in plan.lastReadUpdates) {
                val bookId = resolveTargetBookId(u.target) ?: continue
                lastReads[bookId] = u.lastReadAt
            }
            bookRepository.saveProgressBatch(progresses, lastReads)
        }

        val bookmarks = plan.insertedBookmarks.mapNotNull { bm ->
            val bookId = resolveTargetBookId(bm.target) ?: return@mapNotNull null
            Bookmark(
                bookmarkUuid = bm.bookmarkUuid,
                bookId = bookId,
                chapterIndex = bm.chapterIndex,
                charOffset = bm.charOffset,
                chapterTitle = bm.chapterTitle,
                title = bm.title,
                snippet = bm.snippet,
                createdAt = bm.createdAt,
            )
        }
        if (bookmarks.isNotEmpty()) annotationRepository.insertBookmarks(bookmarks)
    }

    private suspend fun applyCategoriesInCurrentTransaction(
        plan: RustSyncMergePlanDto,
        resolveTargetBookId: (RustBookTargetRefDto) -> Long?,
    ) {
        if (plan.mergedCategories.isNotEmpty()) {
            categoryRepository.mergeCategoriesFromSnapshot(
                plan.mergedCategories.map { item ->
                    CategoryRepository.SyncedCategoryRecord(
                        name = item.name,
                        displayOrder = item.displayOrder,
                        createdAt = item.createdAt,
                        autoRuleJson = item.autoRuleJson,
                        updatedAt = item.updatedAt,
                    )
                }
            )
        }
        if (plan.categoryBindings.isNotEmpty()) {
            val categoriesByName = categoryRepository.getAllCategoriesSnapshot().associateBy { it.name }
            val bindings = plan.categoryBindings.mapNotNull { b ->
                val bookId = resolveTargetBookId(b.target) ?: return@mapNotNull null
                val cat = categoriesByName[b.categoryName] ?: return@mapNotNull null
                BookCategoryBinding(bookId, cat.id)
            }
            if (bindings.isNotEmpty()) categoryRepository.addBookCategoryBindings(bindings)
        }
    }

    private suspend fun applyHistoryInCurrentTransaction(
        plan: RustSyncMergePlanDto,
        resolveTargetBookId: (RustBookTargetRefDto) -> Long?,
    ) {
        if (plan.upsertedHistory.isEmpty()) return
        val sessions = plan.upsertedHistory.mapNotNull { h ->
            val bookId = resolveTargetBookId(h.target) ?: return@mapNotNull null
            ReadingSession(
                bookId = bookId,
                startedAt = h.startedAt,
                endedAt = h.endedAt,
                startChapterIndex = h.startChapterIndex,
                endChapterIndex = h.endChapterIndex,
                startChapterTitle = h.startChapterTitle,
                endChapterTitle = h.endChapterTitle,
            )
        }
        if (sessions.isNotEmpty()) bookRepository.insertReadingSessions(sessions)
    }

    private fun collectAvailableCoverHashes(extractedCoverHashes: Set<String>): List<String> {
        val available = LinkedHashSet<String>(extractedCoverHashes)
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR)
        coversDir.listFiles()?.forEach { file ->
            if (file.isFile && file.length() > 0L) {
                val name = file.name
                if (name.endsWith(".webp", ignoreCase = true)) {
                    val hash = name.dropLast(5)
                    if (BookStorageHelper.isValidCoverHash(hash)) {
                        available.add(hash)
                    }
                }
            }
        }
        return available.toList()
    }

    private fun BookWithSource.toRustInput(): RustLocalBookInputDto = RustLocalBookInputDto(
        id = book.id,
        bookUuid = book.bookUuid,
        shelfState = book.shelfState.name,
        shelfStateUpdatedAt = book.shelfStateUpdatedAt,
        title = book.title,
        author = book.author,
        description = book.description,
        series = book.series,
        seriesPosition = book.seriesPosition,
        coverPath = book.coverPath,
        coverHash = book.coverHash,
        coverUpdatedAt = book.coverUpdatedAt,
        coverProbeState = book.coverProbeState.name,
        wordCount = book.wordCount,
        totalChapters = book.totalChapters,
        metadataJson = book.metadataJson,
        metadataUpdatedAt = book.metadataUpdatedAt,
        createdAt = book.createdAt,
        lastReadAt = book.lastReadAt,
        source = source?.let { src ->
            RustLocalBookSourceDto(
                originType = src.originType.name,
                originUri = src.originUri,
                originDisplayPath = src.originDisplayPath,
                originMetaJson = src.originMetaJson,
                localFileUri = src.localFileUri,
                originalFileName = src.originalFileName,
                fileHash = src.fileHash,
                fileSize = src.fileSize,
                format = src.format,
                attachedAt = src.attachedAt,
            )
        },
    )

    private fun parseShelfState(raw: String): ShelfState =
        runCatching { ShelfState.valueOf(raw) }.getOrDefault(ShelfState.ON_SHELF)

    private fun parseCoverProbeState(raw: String): CoverProbeState =
        runCatching { CoverProbeState.valueOf(raw) }.getOrDefault(CoverProbeState.MISSING)
}
