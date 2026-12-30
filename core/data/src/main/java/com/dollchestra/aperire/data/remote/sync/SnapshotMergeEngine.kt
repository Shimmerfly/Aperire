package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookMetadataPayload
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookTombstoneEntity
import com.dollchestra.aperire.data.db.BookWithSource
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ShelfState
import java.io.File

internal data class BookMergeStats(
    val restoredBookCount: Int = 0,
    val onShelfBookCount: Int = 0,
    val archivedBookCount: Int = 0,
    val restoredCoverCount: Int = 0,
    val purgedBookCount: Int = 0,
    val resolvedBooksByRemoteUuid: Map<String, Book> = emptyMap()
)

internal data class ResolvedCoverMerge(
    val coverHash: String?,
    val coverPath: String?,
    val coverUpdatedAt: Long,
    val coverProbeState: CoverProbeState,
    val appliedNewCover: Boolean
)

/**
 * 书目身份双键对齐（`bookUuid` -> `book_fingerprints`）、墓碑清理、元数据/封面 LWW 与便携远端源收敛引擎。
 */
internal class SnapshotMergeEngine(
    private val context: Context,
    private val bookDao: BookDao
) {
    private class LocalBookIndex(
        val booksById: MutableMap<Long, BookWithSource>,
        val booksByUuid: MutableMap<String, BookWithSource>,
        val bookIdByHash: MutableMap<String, Long>,
        val existingFingerprintKeys: MutableSet<Pair<Long, String>>,
        val pendingUpdatedBooks: LinkedHashMap<Long, BookEntity> = LinkedHashMap(),
        val pendingUpsertedSources: LinkedHashMap<Long, BookSourceEntity> = LinkedHashMap(),
        val pendingFingerprints: MutableList<BookFingerprintEntity> = mutableListOf()
    )

    suspend fun mergeTombstonesAndBooks(
        payload: SnapshotPayload,
        includeCovers: Boolean,
        extractedCoverHashes: Set<String>,
        now: Long,
        tombstoneRetentionMs: Long
    ): BookMergeStats {
        bookDao.pruneOldTombstones(now - tombstoneRetentionMs)
        val tombstoneMap = mergeTombstones(payload.tombstones)

        val allLocalRows = bookDao.getAllBooksIncludingArchivedSnapshot()
        val deletedIds = collectStaleLocalBookIds(allLocalRows, tombstoneMap)
        val remainingRows = if (deletedIds.isNotEmpty()) {
            bookDao.deleteBooks(deletedIds)
            val deletedSet = deletedIds.toHashSet()
            allLocalRows.filter { it.book.id !in deletedSet }
        } else {
            allLocalRows
        }
        val index = buildLocalBookIndex(remainingRows)

        val resolvedByRemoteUuid = LinkedHashMap<String, Book>(payload.books.size)
        val appliedCoverHashes = HashSet<String>()
        var restoredBooks = 0
        var onShelfBooks = 0
        var archivedBooks = 0
        var restoredCovers = 0

        for (remote in payload.books) {
            if (remote.bookUuid.isBlank() || isSuppressedByTombstone(remote, tombstoneMap)) continue
            val existingRow = findMatchingLocalRow(remote, index)
            if (existingRow != null) {
                val appliedCover = mergeIntoExistingBook(
                    existingRow = existingRow,
                    remote = remote,
                    includeCovers = includeCovers,
                    extractedCoverHashes = extractedCoverHashes,
                    now = now,
                    index = index,
                    resolvedByRemoteUuid = resolvedByRemoteUuid
                )
                if (appliedCover != null && appliedCoverHashes.add(appliedCover)) {
                    restoredCovers++
                }
            } else {
                val (insertedBook, appliedCover) = insertNewBookFromRemote(
                    remote = remote,
                    includeCovers = includeCovers,
                    extractedCoverHashes = extractedCoverHashes,
                    now = now,
                    index = index,
                    resolvedByRemoteUuid = resolvedByRemoteUuid
                )
                restoredBooks++
                if (insertedBook.shelfState == ShelfState.ON_SHELF) onShelfBooks++ else archivedBooks++
                if (appliedCover != null && appliedCoverHashes.add(appliedCover)) {
                    restoredCovers++
                }
            }
        }

        if (index.pendingUpdatedBooks.isNotEmpty()) {
            bookDao.updateBooks(index.pendingUpdatedBooks.values.toList())
        }
        if (index.pendingUpsertedSources.isNotEmpty()) {
            bookDao.upsertSources(index.pendingUpsertedSources.values.toList())
        }
        if (index.pendingFingerprints.isNotEmpty()) {
            bookDao.upsertFingerprints(index.pendingFingerprints)
        }

        for ((uuid, row) in index.booksByUuid) {
            resolvedByRemoteUuid.putIfAbsent(uuid, row.toDomain())
        }

        return BookMergeStats(
            restoredBookCount = restoredBooks,
            onShelfBookCount = onShelfBooks,
            archivedBookCount = archivedBooks,
            restoredCoverCount = restoredCovers,
            purgedBookCount = deletedIds.size,
            resolvedBooksByRemoteUuid = resolvedByRemoteUuid
        )
    }

    private suspend fun mergeTombstones(remoteTombstones: List<SnapshotTombstone>): Map<String, Long> {
        val map = bookDao.getAllTombstones().associate { it.bookUuid to it.purgedAt }.toMutableMap()
        if (remoteTombstones.isEmpty()) return map
        val toUpsert = remoteTombstones.mapNotNull { remote ->
            if (remote.bookUuid.isBlank()) return@mapNotNull null
            val existing = map[remote.bookUuid]
            if (existing != null && existing >= remote.purgedAt) return@mapNotNull null
            map[remote.bookUuid] = remote.purgedAt
            BookTombstoneEntity(bookUuid = remote.bookUuid, purgedAt = remote.purgedAt)
        }
        if (toUpsert.isNotEmpty()) {
            bookDao.upsertTombstones(toUpsert)
        }
        return map
    }

    private fun collectStaleLocalBookIds(
        localRows: List<BookWithSource>,
        tombstoneMap: Map<String, Long>
    ): List<Long> {
        if (tombstoneMap.isEmpty() || localRows.isEmpty()) return emptyList()
        return localRows.mapNotNull { row ->
            val purgedAt = tombstoneMap[row.book.bookUuid] ?: return@mapNotNull null
            val localActivity = maxOf(
                row.book.lastReadAt,
                row.book.metadataUpdatedAt,
                row.book.shelfStateUpdatedAt,
                row.book.createdAt
            )
            if (purgedAt > localActivity) row.book.id else null
        }
    }

    private suspend fun buildLocalBookIndex(localRows: List<BookWithSource>): LocalBookIndex {
        val localFingerprints = bookDao.getAllFingerprints()
        val booksById = localRows.associateByTo(HashMap(localRows.size)) { it.book.id }
        val booksByUuid = HashMap<String, BookWithSource>(localRows.size)
        val bookIdByHash = HashMap<String, Long>(localFingerprints.size + localRows.size)
        val existingFingerprintKeys = HashSet<Pair<Long, String>>(localFingerprints.size)

        for (row in localRows) {
            if (row.book.bookUuid.isNotBlank()) {
                booksByUuid[row.book.bookUuid] = row
            }
            row.source?.fileHash?.takeIf(String::isNotBlank)?.let {
                bookIdByHash.putIfAbsent(it, row.book.id)
            }
        }
        for (fp in localFingerprints) {
            if (fp.fileHash.isNotBlank() && fp.bookId in booksById) {
                bookIdByHash.putIfAbsent(fp.fileHash, fp.bookId)
                existingFingerprintKeys.add(fp.bookId to fp.fileHash)
            }
        }
        return LocalBookIndex(booksById, booksByUuid, bookIdByHash, existingFingerprintKeys)
    }

    private fun isSuppressedByTombstone(remote: SnapshotBookRecord, tombstones: Map<String, Long>): Boolean {
        val purgedAt = tombstones[remote.bookUuid] ?: return false
        val remoteActivity = maxOf(
            remote.lastReadAt,
            remote.metadataUpdatedAt,
            remote.shelfStateUpdatedAt,
            remote.createdAt
        )
        return purgedAt > remoteActivity
    }

    private fun findMatchingLocalRow(remote: SnapshotBookRecord, index: LocalBookIndex): BookWithSource? {
        index.booksByUuid[remote.bookUuid]?.let { return it }
        return remote.fingerprints.firstNotNullOfOrNull { fp ->
            index.bookIdByHash[fp.fileHash]?.let { id -> index.booksById[id] }
        }
    }

    private fun mergeIntoExistingBook(
        existingRow: BookWithSource,
        remote: SnapshotBookRecord,
        includeCovers: Boolean,
        extractedCoverHashes: Set<String>,
        now: Long,
        index: LocalBookIndex,
        resolvedByRemoteUuid: MutableMap<String, Book>
    ): String? {
        val localBook = existingRow.book
        val canonicalUuid = if (localBook.bookUuid != remote.bookUuid) {
            chooseCanonicalUuid(localBook.bookUuid, localBook.createdAt, remote.bookUuid, remote.createdAt)
        } else {
            localBook.bookUuid
        }
        val (mergedShelfState, mergedShelfUpdatedAt) = resolveShelfState(localBook, remote)
        val cover = resolveMergedCover(localBook, remote, includeCovers, extractedCoverHashes)

        val mergedEntity = mergeBookMetadata(localBook, remote).copy(
            bookUuid = canonicalUuid,
            shelfState = mergedShelfState,
            shelfStateUpdatedAt = mergedShelfUpdatedAt,
            coverHash = cover.coverHash,
            coverPath = cover.coverPath,
            coverUpdatedAt = cover.coverUpdatedAt,
            coverProbeState = cover.coverProbeState,
            coverColorJson = if (cover.coverHash == localBook.coverHash) localBook.coverColorJson else null,
            lastReadAt = maxOf(localBook.lastReadAt, remote.lastReadAt)
        )
        if (mergedEntity != localBook) {
            if (canonicalUuid != localBook.bookUuid) {
                index.booksByUuid.remove(localBook.bookUuid)
            }
            index.pendingUpdatedBooks[localBook.id] = mergedEntity
        }

        val effectiveSource = queuePortableSourceIfEligible(existingRow.source, localBook.id, remote, now, index)
        queueRemoteFingerprints(localBook.id, remote.fingerprints, now, index)

        val updatedRow = existingRow.copy(book = mergedEntity, source = effectiveSource)
        index.booksById[localBook.id] = updatedRow
        index.booksByUuid[canonicalUuid] = updatedRow
        resolvedByRemoteUuid[remote.bookUuid] = updatedRow.toDomain()
        return if (cover.appliedNewCover) cover.coverHash else null
    }

    private suspend fun insertNewBookFromRemote(
        remote: SnapshotBookRecord,
        includeCovers: Boolean,
        extractedCoverHashes: Set<String>,
        now: Long,
        index: LocalBookIndex,
        resolvedByRemoteUuid: MutableMap<String, Book>
    ): Pair<BookEntity, String?> {
        val coverHash = if (includeCovers) remote.coverHash?.takeIf(BookStorageHelper::isValidCoverHash) else null
        val localCoverPath = coverHash?.let { resolveAvailableLocalCoverPath(it, extractedCoverHashes) }
        val coverProbeState = when {
            localCoverPath != null -> CoverProbeState.READY
            coverHash != null -> CoverProbeState.UNPROBED
            else -> CoverProbeState.MISSING
        }
        val fallbackTitle = remote.portableSource?.originalFileName
            ?.let(BookFormat::stripBookExtension)
            ?.takeIf(String::isNotBlank) ?: remote.bookUuid.take(8)
        val createdAt = remote.createdAt.takeIf { it > 0L } ?: now
        val shelfUpdatedAt = remote.shelfStateUpdatedAt.takeIf { it > 0L } ?: createdAt

        val entity = BookEntity(
            bookUuid = remote.bookUuid,
            shelfState = remote.shelfState,
            shelfStateUpdatedAt = shelfUpdatedAt,
            title = remote.title.ifBlank { fallbackTitle },
            author = remote.author,
            description = remote.description,
            series = remote.series,
            seriesPosition = remote.seriesPosition,
            coverPath = localCoverPath,
            coverHash = coverHash,
            coverUpdatedAt = remote.coverUpdatedAt,
            coverProbeState = coverProbeState,
            wordCount = remote.wordCount.coerceAtLeast(0L),
            totalChapters = remote.totalChapters.coerceAtLeast(0),
            metadataJson = remote.toMetadataPayload().encodeOrNull(),
            metadataUpdatedAt = remote.metadataUpdatedAt.takeIf { it > 0L } ?: now,
            createdAt = createdAt,
            lastReadAt = remote.lastReadAt
        )
        val newId = bookDao.insertBook(entity)
        val persistedBook = entity.copy(id = newId)
        val insertedSource = queuePortableSourceIfEligible(null, newId, remote, now, index)
        queueRemoteFingerprints(newId, remote.fingerprints, now, index)

        val newRow = BookWithSource(persistedBook, insertedSource)
        index.booksById[newId] = newRow
        index.booksByUuid[remote.bookUuid] = newRow
        resolvedByRemoteUuid[remote.bookUuid] = newRow.toDomain()
        return persistedBook to if (localCoverPath != null) coverHash else null
    }

    private fun queuePortableSourceIfEligible(
        existingSource: BookSourceEntity?,
        bookId: Long,
        remote: SnapshotBookRecord,
        now: Long,
        index: LocalBookIndex
    ): BookSourceEntity? {
        val remotePortable = remote.portableSource ?: return existingSource
        if (!remotePortable.originType.isRemote) return existingSource
        if (existingSource?.localFileUri?.isNotBlank() == true) return existingSource
        val nextSource = BookSourceEntity(
            bookId = bookId,
            originType = remotePortable.originType,
            originUri = remotePortable.originUri,
            originDisplayPath = remotePortable.originDisplayPath,
            originMetaJson = remotePortable.originMetaJson,
            localFileUri = null,
            originalFileName = remotePortable.originalFileName,
            fileHash = remote.fingerprints.firstOrNull()?.fileHash,
            fileSize = remotePortable.fileSize,
            format = remotePortable.format,
            attachedAt = now
        )
        if (existingSource != null && existingSource == nextSource.copy(attachedAt = existingSource.attachedAt)) {
            return existingSource
        }
        index.pendingUpsertedSources[bookId] = nextSource
        return nextSource
    }

    private fun queueRemoteFingerprints(
        bookId: Long,
        fingerprints: List<SnapshotFingerprint>,
        now: Long,
        index: LocalBookIndex
    ) {
        if (fingerprints.isEmpty()) return
        for (fp in fingerprints) {
            if (fp.fileHash.isBlank()) continue
            index.bookIdByHash[fp.fileHash] = bookId
            if (index.existingFingerprintKeys.add(bookId to fp.fileHash)) {
                index.pendingFingerprints.add(
                    BookFingerprintEntity(
                        bookId = bookId,
                        fileHash = fp.fileHash,
                        fileSize = fp.fileSize,
                        format = fp.format,
                        recordedAt = fp.recordedAt.takeIf { it > 0L } ?: now
                    )
                )
            }
        }
    }

    private fun resolveAvailableLocalCoverPath(coverHash: String, extractedCoverHashes: Set<String>): String? {
        if (!BookStorageHelper.isValidCoverHash(coverHash)) return null
        val rel = BookStorageHelper.resolveCoverRelativePathByHash(coverHash)
        val file = File(context.filesDir, rel)
        return if (coverHash in extractedCoverHashes || (file.isFile && file.length() > 0L)) rel else null
    }

    private fun chooseCanonicalUuid(
        localUuid: String,
        localCreatedAt: Long,
        remoteUuid: String,
        remoteCreatedAt: Long
    ): String {
        if (localUuid.isBlank()) return remoteUuid
        if (remoteUuid.isBlank()) return localUuid
        return when {
            remoteCreatedAt in 1L until localCreatedAt -> remoteUuid
            localCreatedAt in 1L until remoteCreatedAt -> localUuid
            remoteUuid < localUuid -> remoteUuid
            else -> localUuid
        }
    }

    private fun resolveShelfState(local: BookEntity, remote: SnapshotBookRecord): Pair<ShelfState, Long> {
        val localUpdated = maxOf(local.shelfStateUpdatedAt, local.createdAt)
        val remoteUpdated = maxOf(remote.shelfStateUpdatedAt, remote.createdAt)
        return if (remoteUpdated > localUpdated) {
            remote.shelfState to remoteUpdated
        } else {
            local.shelfState to localUpdated
        }
    }

    private fun resolveMergedCover(
        local: BookEntity,
        remote: SnapshotBookRecord,
        includeCovers: Boolean,
        extractedCoverHashes: Set<String>
    ): ResolvedCoverMerge {
        if (!includeCovers) {
            return ResolvedCoverMerge(
                coverHash = local.coverHash,
                coverPath = local.coverPath,
                coverUpdatedAt = local.coverUpdatedAt,
                coverProbeState = local.coverProbeState,
                appliedNewCover = false
            )
        }
        val remoteHash = remote.coverHash?.takeIf(BookStorageHelper::isValidCoverHash)
        val localHash = local.coverHash?.takeIf(BookStorageHelper::isValidCoverHash)
        val useRemote = remoteHash != null && (localHash == null || remote.coverUpdatedAt > local.coverUpdatedAt)
        val winningHash = if (useRemote) remoteHash else (localHash ?: remoteHash)
        val winningUpdatedAt = maxOf(local.coverUpdatedAt, remote.coverUpdatedAt)
        if (winningHash == null) {
            return ResolvedCoverMerge(null, local.coverPath, winningUpdatedAt, local.coverProbeState, false)
        }
        val availablePath = resolveAvailableLocalCoverPath(winningHash, extractedCoverHashes)
        return if (availablePath != null) {
            val appliedNew = local.coverPath != availablePath || local.coverProbeState != CoverProbeState.READY
            ResolvedCoverMerge(winningHash, availablePath, winningUpdatedAt, CoverProbeState.READY, appliedNew)
        } else {
            ResolvedCoverMerge(winningHash, null, winningUpdatedAt, CoverProbeState.UNPROBED, false)
        }
    }

    private fun mergeBookMetadata(local: BookEntity, remote: SnapshotBookRecord): BookEntity {
        val preferRemote = remote.metadataUpdatedAt > local.metadataUpdatedAt
        val localMeta = local.metadata()
        val remoteMeta = remote.toMetadataPayload()
        val winnerEdited = if (preferRemote) {
            remoteMeta.editedFields.orEmpty()
        } else {
            localMeta.editedFields.orEmpty()
        }
        fun pickText(field: BookMetadataField, localVal: String?, remoteVal: String?): String? {
            val l = localVal?.takeIf(String::isNotBlank)
            val r = remoteVal?.takeIf(String::isNotBlank)
            if (field.storageKey in winnerEdited) {
                return if (preferRemote) r else l
            }
            return if (preferRemote) r ?: l else l ?: r
        }

        val nextTitle = if (preferRemote) remote.title.ifBlank { local.title } else local.title.ifBlank { remote.title }
        val nextSeries = pickText(BookMetadataField.Series, local.series, remote.series)
        val nextSeriesPos = when {
            nextSeries.isNullOrBlank() -> null
            BookMetadataField.SeriesPosition.storageKey in winnerEdited ->
                if (preferRemote) remote.seriesPosition else local.seriesPosition
            preferRemote -> remote.seriesPosition ?: local.seriesPosition
            else -> local.seriesPosition ?: remote.seriesPosition
        }
        val mergedMeta = localMeta.mergeWith(
            other = remoteMeta,
            preferOther = preferRemote,
            selfLegacyAuthor = local.author,
            otherLegacyAuthor = remote.author,
        )
        val mergedMetadataJson = mergedMeta.encodeOrNull()
        val nextAuthor = mergedMeta.authors?.let(BookMetadataSanitizer::joinCreators)
            ?: pickText(BookMetadataField.Author, local.author, remote.author)
        return local.copy(
            title = nextTitle,
            author = nextAuthor,
            description = pickText(BookMetadataField.Description, local.description, remote.description),
            series = nextSeries,
            seriesPosition = nextSeriesPos,
            wordCount = maxOf(local.wordCount, remote.wordCount),
            totalChapters = maxOf(local.totalChapters, remote.totalChapters),
            metadataJson = mergedMetadataJson,
            metadataUpdatedAt = maxOf(local.metadataUpdatedAt, remote.metadataUpdatedAt)
        )
    }

    private fun SnapshotBookRecord.toMetadataPayload(): BookMetadataPayload = BookMetadataPayload(
        originalTitle = originalTitle,
        titleSort = titleSort,
        authorSort = authorSort,
        subtitle = subtitle,
        authors = authors?.takeIf { it.isNotEmpty() },
        illustrator = illustrator,
        illustrators = illustrators?.takeIf { it.isNotEmpty() },
        translator = translator,
        translators = translators?.takeIf { it.isNotEmpty() },
        extraCreators = extraCreators?.takeIf { it.isNotEmpty() },
        publisher = publisher,
        publishDate = publishDate,
        extent = extent,
        publicationType = publicationType,
        sourceUrl = sourceUrl,
        isbn = isbn,
        language = language,
        subjects = subjects,
        subjectList = subjectList?.takeIf { it.isNotEmpty() },
        rights = rights,
        pageProgressionDirection = pageProgressionDirection,
        primaryWritingMode = primaryWritingMode,
        editedFields = editedMetadataFields?.takeIf { it.isNotEmpty() },
    )
}
