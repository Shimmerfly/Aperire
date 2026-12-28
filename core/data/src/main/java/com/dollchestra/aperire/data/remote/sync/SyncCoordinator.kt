package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.CategoryEntity
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.library.BookCategoryBinding
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.RestoreSnapshotResult
import com.dollchestra.aperire.domain.system.toDataScopeOptions
import java.io.File
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

class SyncCoordinator(
    private val context: Context,
    private val bookRepository: BookRepository,
    private val categoryRepository: CategoryRepository,
    private val annotationRepository: AnnotationRepository,
    private val syncSettingsStore: SyncSettingsStore,
    private val appearanceSettingsStore: AppearanceSettingsStore,
    private val readingSettingsStore: ReadingSettingsStore,
    private val bookshelfSettingsStore: BookshelfSettingsStore,
    private val bookManagementSettingsStore: BookManagementSettingsStore
) {
    suspend fun resolveSyncScope(useAutoSyncScope: Boolean = false): DataScopeOptions {
        val raw = syncSettingsStore.settingsFlow.first()
        return if (useAutoSyncScope) raw.autoSyncScope else raw.toDataScopeOptions()
    }

    suspend fun buildSnapshot(scope: DataScopeOptions): SnapshotPayload {
        val now = System.currentTimeMillis()
        val allBooks = if (scope.hasBookDataSelected) {
            AppDatabase.getInstance(context).bookDao().pruneOldTombstones(now - TOMBSTONE_RETENTION_MS)
            bookRepository.getAllBooksIncludingArchivedSnapshot().filter { it.bookUuid.isNotBlank() }
        } else {
            emptyList()
        }
        val bookIdToUuid = allBooks.associate { it.id to it.bookUuid }
        val fingerprintsByBookId = if (allBooks.isNotEmpty()) {
            bookRepository.getAllFingerprints().groupBy { it.bookId }
        } else {
            emptyMap()
        }

        val bookRecords = allBooks.map { book ->
            val fingerprints = collectBookFingerprints(book, fingerprintsByBookId[book.id].orEmpty())
            book.toSnapshotBookRecord(fingerprints)
        }

        val progressRecords = if (scope.readingProgress) buildProgressRecords(allBooks) else null
        val bookmarkRecords = if (scope.annotations) buildBookmarkRecords(bookIdToUuid) else null
        val categoriesPayload = if (scope.categories) buildCategoriesPayload(bookIdToUuid) else null
        val historyRecords = if (scope.readingHistory) buildHistoryRecords(bookIdToUuid) else null
        val settingsRecord = if (scope.settings) buildAppSettingsRecord() else null
        val tombstones = if (scope.hasBookDataSelected) {
            bookRepository.getAllTombstones().map { SnapshotTombstone(it.bookUuid, it.purgedAt) }
        } else {
            emptyList()
        }

        return SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            deviceId = android.os.Build.MODEL.orEmpty(),
            deviceName = android.os.Build.PRODUCT.orEmpty(),
            updatedAt = now,
            books = bookRecords,
            progress = progressRecords,
            history = historyRecords,
            bookmarks = bookmarkRecords,
            categories = categoriesPayload,
            settings = settingsRecord,
            tombstones = tombstones
        )
    }

    fun encodeSnapshot(payload: SnapshotPayload): String =
        SyncJson.encodeToString(SnapshotPayload.serializer(), payload)

    suspend fun buildSnapshotPayloadJson(scope: DataScopeOptions): String =
        encodeSnapshot(buildSnapshot(scope))

    fun buildBackupManifest(
        payload: SnapshotPayload,
        scope: DataScopeOptions,
        coverCount: Int
    ): AperireBackupManifest {
        val appVersionName = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
        val onShelf = payload.books.count { it.shelfState == ShelfState.ON_SHELF }
        val archived = payload.books.count { it.shelfState == ShelfState.ARCHIVED }
        return AperireBackupManifest(
            formatVersion = SNAPSHOT_SCHEMA_VERSION,
            appVersionName = appVersionName,
            deviceName = payload.deviceName.ifBlank { payload.deviceId },
            createdAt = payload.updatedAt,
            scope = scope,
            stats = BackupManifestStats(
                bookCount = payload.books.size,
                onShelfBookCount = onShelf,
                archivedBookCount = archived,
                progressCount = payload.progress?.size ?: 0,
                historyCount = payload.history?.size ?: 0,
                bookmarkCount = payload.bookmarks?.size ?: 0,
                categoryCount = payload.categories?.categories?.size ?: 0,
                coverCount = coverCount,
                hasSettings = payload.settings != null
            )
        )
    }

    data class ExportableCoverSources(
        val coverFiles: Map<String, File>,
        val inlineCovers: Map<String, ByteArray>,
    ) {
        val totalCount: Int
            get() = coverFiles.size + inlineCovers.size
    }

    fun collectExportableCoverSources(payload: SnapshotPayload): ExportableCoverSources {
        val coverFiles = LinkedHashMap<String, File>()
        val inlineCovers = LinkedHashMap<String, ByteArray>()
        val seen = HashSet<String>()
        for (book in payload.books) {
            val hash = book.coverHash?.takeIf(BookStorageHelper::isValidCoverHash) ?: continue
            if (!seen.add(hash)) continue
            val coverFile = BookStorageHelper.resolveCoverFileByHash(context, hash)
            if (!coverFile.isFile || coverFile.length() <= 0L) continue
            if (BookStorageHelper.isReusableBackupCoverWebpFile(coverFile)) {
                coverFiles[hash] = coverFile
            } else {
                BookStorageHelper.encodeBackupCoverWebp(coverFile)?.let { inlineCovers[hash] = it }
            }
        }
        return ExportableCoverSources(coverFiles = coverFiles, inlineCovers = inlineCovers)
    }

    fun collectExportableCovers(payload: SnapshotPayload): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        for (book in payload.books) {
            val hash = book.coverHash?.takeIf(BookStorageHelper::isValidCoverHash)
            if (hash != null && hash !in result) {
                val coverFile = BookStorageHelper.resolveCoverFileByHash(context, hash)
                val bytes = if (coverFile.isFile && coverFile.length() > 0L) {
                    BookStorageHelper.encodeBackupCoverWebp(coverFile)
                } else {
                    null
                }
                if (bytes != null) result[hash] = bytes
            }
        }
        return result
    }

    fun parseSnapshotSummary(content: String): BackupSnapshotSummary {
        val payload = SyncJson.decodeFromString(SnapshotPayload.serializer(), content)
        val onShelf = payload.books.count { it.shelfState == ShelfState.ON_SHELF }
        val archived = payload.books.count { it.shelfState == ShelfState.ARCHIVED }
        val coverCount = payload.books.mapNotNull { it.coverHash?.takeIf(BookStorageHelper::isValidCoverHash) }.distinct().size
        return BackupSnapshotSummary(
            version = payload.schemaVersion,
            deviceName = payload.deviceName.ifBlank { payload.deviceId },
            exportTime = payload.updatedAt,
            progressCount = payload.progress?.size ?: 0,
            bookmarkCount = payload.bookmarks?.size ?: 0,
            categoryCount = payload.categories?.categories?.size ?: 0,
            historyCount = payload.history?.size ?: 0,
            hasSettings = payload.settings != null,
            bookCount = payload.books.size,
            onShelfBookCount = onShelf,
            archivedBookCount = archived,
            coverCount = coverCount
        )
    }

    suspend fun restoreLocalSnapshotJson(
        content: String,
        scope: DataScopeOptions,
        extractedCoverHashes: Set<String> = emptySet()
    ): RestoreSnapshotResult {
        val payload = try {
            SyncJson.decodeFromString(SnapshotPayload.serializer(), content)
        } catch (e: Exception) {
            Log.e(TAG, "Local snapshot deserialization failed", e)
            throw IllegalArgumentException("Invalid backup format", e)
        }
        return mergeSnapshot(payload, scope, extractedCoverHashes)
    }

    suspend fun mergeRemoteSnapshotJson(
        content: String,
        useAutoSyncScope: Boolean = false
    ): RestoreSnapshotResult = mergeRemoteSnapshotJson(content, resolveSyncScope(useAutoSyncScope))

    suspend fun mergeRemoteSnapshotJson(
        content: String,
        scope: DataScopeOptions
    ): RestoreSnapshotResult {
        val payload = try {
            SyncJson.decodeFromString(SnapshotPayload.serializer(), content)
        } catch (e: Exception) {
            Log.e(TAG, "Remote snapshot deserialization failed", e)
            throw RemoteBodyException("Remote snapshot deserialization failed", e)
        }
        return mergeSnapshot(payload, scope, emptySet())
    }

    suspend fun getMissingLocalCoverHashes(): Set<String> {
        val referenced = bookRepository.getAllReferencedCoverHashes()
        return referenced.filterTo(LinkedHashSet()) { hash ->
            if (!BookStorageHelper.isValidCoverHash(hash)) return@filterTo false
            val file = BookStorageHelper.resolveCoverFileByHash(context, hash)
            !file.isFile || file.length() <= 0L
        }
    }

    suspend fun getLocalAvailableCovers(): Map<String, File> {
        val referenced = bookRepository.getAllReferencedCoverHashes()
        val result = LinkedHashMap<String, File>()
        for (hash in referenced) {
            if (!BookStorageHelper.isValidCoverHash(hash)) continue
            val file = BookStorageHelper.resolveCoverFileByHash(context, hash)
            if (file.isFile && file.length() > 0L) {
                result[hash] = file
            }
        }
        return result
    }

    suspend fun applyDownloadedCovers(coverHashes: Set<String>) {
        if (coverHashes.isEmpty()) return
        val readyPathsByHash = buildMap {
            for (hash in coverHashes) {
                if (!BookStorageHelper.isValidCoverHash(hash)) continue
                val relativePath = BookStorageHelper.resolveCoverRelativePathByHash(hash)
                val file = File(context.filesDir, relativePath)
                if (file.isFile && file.length() > 0L) {
                    put(hash, relativePath)
                }
            }
        }
        if (readyPathsByHash.isEmpty()) return

        val db = AppDatabase.getInstance(context)
        val bookDao = db.bookDao()
        val now = System.currentTimeMillis()
        val updatedBooks = bookDao.getBooksByCoverHashes(readyPathsByHash.keys).mapNotNull { entity ->
            val hash = entity.coverHash ?: return@mapNotNull null
            val relativePath = readyPathsByHash[hash] ?: return@mapNotNull null
            if (entity.coverPath == relativePath && entity.coverProbeState == CoverProbeState.READY) {
                return@mapNotNull null
            }
            entity.copy(
                coverPath = relativePath,
                coverUpdatedAt = entity.coverUpdatedAt.takeIf { it > 0L } ?: now,
                coverProbeState = CoverProbeState.READY
            )
        }
        if (updatedBooks.isEmpty()) return

        db.withTransaction {
            bookDao.updateBooks(updatedBooks)
        }
        for (book in updatedBooks) {
            bookRepository.evictCoverBitmap(book.id)
            bookRepository.cache.updateBookIfPresent(book.id) { cached ->
                cached.copy(
                    coverPath = book.coverPath,
                    coverHash = book.coverHash,
                    coverProbeState = CoverProbeState.READY
                )
            }
        }
    }

    private suspend fun mergeSnapshot(
        payload: SnapshotPayload,
        scope: DataScopeOptions,
        extractedCoverHashes: Set<String>
    ): RestoreSnapshotResult {
        val db = AppDatabase.getInstance(context)
        var bookStats = BookMergeStats()
        var restoredHistoryCount = 0
        var restoredBookmarkCount = 0

        if (scope.hasBookDataSelected) {
            val mergeEngine = SnapshotMergeEngine(context, db.bookDao())
            db.withTransaction {
                bookStats = mergeEngine.mergeTombstonesAndBooks(
                    payload = payload,
                    includeCovers = scope.includeCovers,
                    extractedCoverHashes = extractedCoverHashes,
                    now = System.currentTimeMillis(),
                    tombstoneRetentionMs = TOMBSTONE_RETENTION_MS
                )
                val booksByUuid = bookStats.resolvedBooksByRemoteUuid
                if (scope.readingProgress && !payload.progress.isNullOrEmpty()) {
                    mergeProgress(payload.progress, booksByUuid)
                }
                if (scope.annotations && !payload.bookmarks.isNullOrEmpty()) {
                    restoredBookmarkCount = mergeBookmarks(payload.bookmarks, booksByUuid)
                }
                if (scope.categories && payload.categories != null) {
                    mergeCategories(payload.categories, booksByUuid)
                }
                if (scope.readingHistory && !payload.history.isNullOrEmpty()) {
                    restoredHistoryCount = mergeHistory(payload.history, booksByUuid)
                }
            }
            bookRepository.evictAllCache()
        }

        if (scope.settings && payload.settings != null) {
            mergeSettings(payload.settings)
        }

        return RestoreSnapshotResult(
            restoredBookCount = bookStats.restoredBookCount,
            onShelfBookCount = bookStats.onShelfBookCount,
            archivedBookCount = bookStats.archivedBookCount,
            restoredHistoryCount = restoredHistoryCount,
            restoredBookmarkCount = restoredBookmarkCount,
            restoredCoverCount = bookStats.restoredCoverCount,
            purgedBookCount = bookStats.purgedBookCount
        )
    }

    private fun collectBookFingerprints(
        book: Book,
        storedFingerprints: List<com.dollchestra.aperire.domain.book.BookFingerprint>
    ): List<SnapshotFingerprint> = buildList {
        val seen = HashSet<String>()
        for (fp in storedFingerprints) {
            if (fp.fileHash.isNotBlank() && seen.add(fp.fileHash)) {
                add(SnapshotFingerprint(fp.fileHash, fp.fileSize, fp.format, fp.recordedAt))
            }
        }
        val bookSource = book.source
        val currentHash = bookSource?.fileHash?.takeIf(String::isNotBlank)
        if (bookSource != null && currentHash != null && seen.add(currentHash)) {
            add(
                SnapshotFingerprint(
                    fileHash = currentHash,
                    fileSize = book.fileSize,
                    format = book.format.takeIf(String::isNotBlank),
                    recordedAt = bookSource.attachedAt
                )
            )
        }
    }

    private suspend fun buildProgressRecords(books: List<Book>): List<SnapshotProgressRecord> {
        val progressMap = bookRepository.getAllProgressSnapshot()
        return books.mapNotNull { book ->
            val progress = progressMap[book.id] ?: return@mapNotNull null
            SnapshotProgressRecord(
                bookUuid = book.bookUuid,
                resumeChapterIndex = progress.resumeChapterIndex,
                resumeCharOffset = progress.resumeCharOffset,
                resumeChapterProgress = progress.resumeChapterProgress,
                resumeProgressPercent = progress.resumeProgressPercent,
                readChapterIndex = progress.readChapterIndex,
                readCharOffset = progress.readCharOffset,
                readChapterProgress = progress.readChapterProgress,
                readProgressPercent = progress.readProgressPercent,
                updatedAt = maxOf(book.lastReadAt, progress.updatedAt)
            )
        }
    }

    private suspend fun buildBookmarkRecords(bookIdToUuid: Map<Long, String>): List<SnapshotBookmarkRecord> {
        return annotationRepository.getAllBookmarks().mapNotNull { bookmark ->
            val uuid = bookIdToUuid[bookmark.bookId] ?: return@mapNotNull null
            SnapshotBookmarkRecord(
                bookmarkUuid = bookmark.bookmarkUuid.ifBlank { UUID.randomUUID().toString() },
                bookUuid = uuid,
                chapterIndex = bookmark.chapterIndex,
                charOffset = bookmark.charOffset,
                chapterTitle = bookmark.chapterTitle,
                title = bookmark.title,
                snippet = bookmark.snippet,
                createdAt = bookmark.createdAt
            )
        }
    }

    private suspend fun buildCategoriesPayload(bookIdToUuid: Map<Long, String>): SnapshotCategoriesPayload {
        val categories = categoryRepository.getAllCategoriesSnapshot()
        val categoryNamesById = categories.associate { it.id to it.name }
        val bindings = categoryRepository.getAllCategoryBindings().mapNotNull { binding ->
            val categoryName = categoryNamesById[binding.categoryId] ?: return@mapNotNull null
            val bookUuid = bookIdToUuid[binding.bookId] ?: return@mapNotNull null
            SnapshotCategoryBinding(categoryName = categoryName, bookUuid = bookUuid)
        }
        return SnapshotCategoriesPayload(
            categories = categories.map { cat ->
                SnapshotCategoryItem(
                    name = cat.name,
                    displayOrder = cat.displayOrder,
                    createdAt = cat.createdAt,
                    autoRuleJson = CategoryEntity.encodeAutoRule(cat.autoRule),
                    updatedAt = cat.updatedAt
                )
            },
            bookBindings = bindings
        )
    }

    private suspend fun buildHistoryRecords(bookIdToUuid: Map<Long, String>): List<SnapshotHistoryRecord> {
        return bookRepository.getAllReadingSessions().mapNotNull { session ->
            val bookUuid = bookIdToUuid[session.bookId] ?: return@mapNotNull null
            SnapshotHistoryRecord(
                bookUuid = bookUuid,
                startedAt = session.startedAt,
                endedAt = session.endedAt,
                startChapterIndex = session.startChapterIndex,
                endChapterIndex = session.endChapterIndex,
                startChapterTitle = session.startChapterTitle,
                endChapterTitle = session.endChapterTitle
            )
        }
    }

    private suspend fun buildAppSettingsRecord(): SnapshotAppSettingsRecord = coroutineScope {
        val appearance = async { appearanceSettingsStore.settingsFlow.first() }
        val reading = async { readingSettingsStore.settingsFlow.first() }
        val bookshelf = async { bookshelfSettingsStore.settingsFlow.first() }
        val management = async { bookManagementSettingsStore.settingsFlow.first() }
        SnapshotAppSettingsRecord(
            updatedAt = System.currentTimeMillis(),
            appearanceSettings = appearance.await(),
            readingSettings = reading.await().copy(
                fontPreset = ReadingSettings.DEFAULT.fontPreset,
                fallbackFontPresets = emptyList(),
                customFonts = emptyList(),
                customFontSpecimenText = ""
            ),
            bookshelfSettings = bookshelf.await(),
            bookManagementSettings = management.await().withoutDeviceLocalPaths()
        )
    }

    private suspend fun mergeProgress(
        records: List<SnapshotProgressRecord>,
        booksByUuid: Map<String, Book>
    ) {
        val progressMap = bookRepository.getAllProgressSnapshot()
        val progressesToSave = mutableListOf<ReadingProgress>()
        val lastReadsToUpdate = mutableMapOf<Long, Long>()

        for (record in records) {
            val localBook = booksByUuid[record.bookUuid] ?: continue
            val localProgress = progressMap[localBook.id]
            val localLastRead = maxOf(localBook.lastReadAt, localProgress?.updatedAt ?: 0L)

            val timeDelta = record.updatedAt - localLastRead
            val localAnchorPercent = localProgress?.resumeProgressPercent ?: 0f
            val isWithinClockDriftWindow = localProgress != null && timeDelta in 1L..CLOCK_DRIFT_WINDOW_MS
            val isRemoteSignificantlyBehind = localProgress != null &&
                (localAnchorPercent - record.resumeProgressPercent) >= SIGNIFICANT_PROGRESS_LAG_THRESHOLD
            val shouldOverwriteResume = localProgress == null ||
                (record.updatedAt > localLastRead && !(isWithinClockDriftWindow && isRemoteSignificantlyBehind))

            val useRemoteReadPosition = localProgress == null ||
                isRemoteReadPositionAhead(localProgress, record)
            val localReadPercent = localProgress?.readProgressPercent ?: 0f
            val mergedReadPercent = if (shouldOverwriteResume) {
                maxOf(localReadPercent, record.readProgressPercent, record.resumeProgressPercent)
            } else {
                maxOf(localReadPercent, record.readProgressPercent)
            }
            val shouldAdvanceReadOnly = localProgress != null &&
                (useRemoteReadPosition || mergedReadPercent > localReadPercent)

            if (!shouldOverwriteResume && !shouldAdvanceReadOnly) continue

            progressesToSave.add(
                ReadingProgress(
                    bookId = localBook.id,
                    resumeChapterIndex = if (shouldOverwriteResume) record.resumeChapterIndex else localProgress.resumeChapterIndex,
                    resumeCharOffset = if (shouldOverwriteResume) record.resumeCharOffset else localProgress.resumeCharOffset,
                    resumeChapterProgress = if (shouldOverwriteResume) record.resumeChapterProgress else localProgress.resumeChapterProgress,
                    resumeProgressPercent = if (shouldOverwriteResume) record.resumeProgressPercent else localProgress.resumeProgressPercent,
                    readChapterIndex = if (useRemoteReadPosition) record.readChapterIndex else localProgress.readChapterIndex,
                    readCharOffset = if (useRemoteReadPosition) record.readCharOffset else localProgress.readCharOffset,
                    readChapterProgress = if (useRemoteReadPosition) record.readChapterProgress else localProgress.readChapterProgress,
                    readProgressPercent = mergedReadPercent,
                    updatedAt = if (shouldOverwriteResume) record.updatedAt else localProgress.updatedAt
                )
            )
            if (shouldOverwriteResume && record.updatedAt > localBook.lastReadAt) {
                lastReadsToUpdate[localBook.id] = record.updatedAt
            }
        }
        bookRepository.saveProgressBatch(progressesToSave, lastReadsToUpdate)
    }

    private suspend fun mergeBookmarks(
        records: List<SnapshotBookmarkRecord>,
        booksByUuid: Map<String, Book>
    ): Int {
        if (records.isEmpty()) return 0
        val existing = annotationRepository.getAllBookmarks()
        val existingUuids = existing.mapNotNull { it.bookmarkUuid.takeIf(String::isNotBlank) }.toMutableSet()
        val existingPositions = existing.map { BookmarkPosKey(it.bookId, it.chapterIndex, it.charOffset) }.toMutableSet()

        val newBookmarks = records.mapNotNull { item ->
            val book = booksByUuid[item.bookUuid] ?: return@mapNotNull null
            val posKey = BookmarkPosKey(book.id, item.chapterIndex, item.charOffset)
            if ((item.bookmarkUuid.isNotBlank() && item.bookmarkUuid in existingUuids) || posKey in existingPositions) {
                return@mapNotNull null
            }
            val uuid = item.bookmarkUuid.ifBlank { UUID.randomUUID().toString() }
            existingUuids.add(uuid)
            existingPositions.add(posKey)
            Bookmark(
                bookmarkUuid = uuid,
                bookId = book.id,
                chapterIndex = item.chapterIndex,
                charOffset = item.charOffset,
                chapterTitle = item.chapterTitle,
                title = item.title,
                snippet = item.snippet,
                createdAt = item.createdAt
            )
        }
        annotationRepository.insertBookmarks(newBookmarks)
        return newBookmarks.size
    }

    private suspend fun mergeCategories(
        payload: SnapshotCategoriesPayload,
        booksByUuid: Map<String, Book>
    ) {
        categoryRepository.mergeCategoriesFromSnapshot(
            payload.categories.map { item ->
                CategoryRepository.SyncedCategoryRecord(
                    name = item.name,
                    displayOrder = item.displayOrder,
                    createdAt = item.createdAt,
                    autoRuleJson = item.autoRuleJson,
                    updatedAt = item.updatedAt
                )
            }
        )

        val categoriesByName = categoryRepository.getAllCategoriesSnapshot().associateBy { it.name }
        val bindings = mutableListOf<BookCategoryBinding>()
        for (binding in payload.bookBindings) {
            val book = booksByUuid[binding.bookUuid] ?: continue
            val sanitizedName = binding.categoryName.replace("\n", "").replace("\r", "").trim()
            val category = categoriesByName[sanitizedName] ?: continue
            bindings.add(BookCategoryBinding(book.id, category.id))
        }
        categoryRepository.addBookCategoryBindings(bindings)
    }

    private suspend fun mergeHistory(
        history: List<SnapshotHistoryRecord>,
        booksByUuid: Map<String, Book>
    ): Int {
        val existingByKey = bookRepository.getAllReadingSessions().associateBy { it.bookId to it.startedAt }
        var insertedCount = 0
        val toMerge = history.mapNotNull { record ->
            val book = booksByUuid[record.bookUuid] ?: return@mapNotNull null
            val existing = existingByKey[book.id to record.startedAt]
            if (existing == null) {
                insertedCount++
            } else {
                val advancesEnd = record.endedAt > existing.endedAt
                val fillsStartTitle = existing.startChapterTitle.isNullOrBlank() && !record.startChapterTitle.isNullOrBlank()
                val fillsEndTitle = existing.endChapterTitle.isNullOrBlank() && !record.endChapterTitle.isNullOrBlank()
                if (!advancesEnd && !fillsStartTitle && !fillsEndTitle) return@mapNotNull null
            }
            ReadingSession(
                bookId = book.id,
                startedAt = record.startedAt,
                endedAt = record.endedAt,
                startChapterIndex = record.startChapterIndex,
                endChapterIndex = record.endChapterIndex,
                startChapterTitle = record.startChapterTitle,
                endChapterTitle = record.endChapterTitle
            )
        }
        if (toMerge.isNotEmpty()) {
            bookRepository.insertReadingSessions(toMerge)
        }
        return insertedCount
    }

    private suspend fun mergeSettings(settings: SnapshotAppSettingsRecord?) {
        settings ?: return
        settings.appearanceSettings?.let { appearanceSettingsStore.updateSettings(it) }
        settings.readingSettings?.let { readingSettingsStore.updatePortableSettings(it) }
        settings.bookshelfSettings?.let { bookshelfSettingsStore.updateSettings(it) }
        settings.bookManagementSettings?.let { bookManagementSettingsStore.updatePortableSettings(it) }
    }

    private companion object {
        const val TAG = "SyncCoordinator"
        const val CLOCK_DRIFT_WINDOW_MS = 60_000L
        const val SIGNIFICANT_PROGRESS_LAG_THRESHOLD = 0.05f
        const val TOMBSTONE_RETENTION_MS = 90L * 24L * 60L * 60L * 1000L
    }
}

private data class BookmarkPosKey(
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int
)

private fun isRemoteReadPositionAhead(
    localProgress: ReadingProgress,
    record: SnapshotProgressRecord
): Boolean {
    if (record.readChapterIndex != localProgress.readChapterIndex) {
        return record.readChapterIndex > localProgress.readChapterIndex
    }
    if (record.readChapterProgress != localProgress.readChapterProgress) {
        return record.readChapterProgress > localProgress.readChapterProgress
    }
    return record.readCharOffset > localProgress.readCharOffset
}

private fun Book.toSnapshotBookRecord(fingerprints: List<SnapshotFingerprint>): SnapshotBookRecord {
    val portable = source?.takeIf { it.isRemoteOrigin }?.let { src ->
        SnapshotPortableSource(
            originType = src.originType,
            originUri = src.originUri.orEmpty(),
            originDisplayPath = src.originDisplayPath,
            originMetaJson = src.originMetaJson,
            originalFileName = src.originalFileName,
            fileSize = src.fileSize,
            format = src.format
        )
    }
    return SnapshotBookRecord(
        bookUuid = bookUuid,
        shelfState = shelfState,
        shelfStateUpdatedAt = shelfStateUpdatedAt,
        title = title,
        author = author,
        authors = authors.takeIf { it.isNotEmpty() },
        series = series,
        seriesPosition = seriesPosition,
        description = description,
        wordCount = wordCount,
        totalChapters = totalChapters,
        originalTitle = originalTitle,
        titleSort = titleSort,
        authorSort = authorSort,
        subtitle = subtitle,
        illustrator = illustrator,
        illustrators = illustrators.takeIf { it.isNotEmpty() },
        translator = translator,
        translators = translators.takeIf { it.isNotEmpty() },
        extraCreators = extraCreators.takeIf { it.isNotEmpty() },
        publisher = publisher,
        publishDate = publishDate,
        extent = extent,
        publicationType = publicationType,
        sourceUrl = sourceUrl,
        isbn = isbn,
        language = language,
        subjects = subjects,
        subjectList = subjectList.takeIf { it.isNotEmpty() },
        rights = rights,
        pageProgressionDirection = pageProgressionDirection,
        primaryWritingMode = primaryWritingMode,
        editedMetadataFields = editedMetadataFields.takeIf { it.isNotEmpty() },
        coverHash = coverHash,
        coverUpdatedAt = coverUpdatedAt,
        metadataUpdatedAt = metadataUpdatedAt,
        createdAt = createdAt,
        lastReadAt = lastReadAt,
        portableSource = portable,
        fingerprints = fingerprints
    )
}
