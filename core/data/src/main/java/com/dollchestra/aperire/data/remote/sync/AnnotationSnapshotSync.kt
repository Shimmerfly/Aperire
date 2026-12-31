package com.dollchestra.aperire.data.remote.sync

import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.NativeFootnotePatch
import java.util.UUID

internal data class AnnotationMergeCounts(
    val bookmarks: Int = 0,
    val nativePatches: Int = 0,
)

private data class PlainBookmarkPosKey(
    val bookId: Long,
    val chapterIndex: Int,
    val charOffset: Int,
)

private data class NativePatchKey(
    val bookId: Long,
    val chapterIndex: Int,
    val nativeKey: String,
)

internal class AnnotationSnapshotSync(
    private val annotationRepository: AnnotationRepository,
) {
    suspend fun buildBookmarkRecords(bookIdToUuid: Map<Long, String>): List<SnapshotBookmarkRecord> {
        return annotationRepository.getAllBookmarksIncludingDeleted().mapNotNull { bookmark ->
            val bookUuid = bookIdToUuid[bookmark.bookId] ?: return@mapNotNull null
            SnapshotBookmarkRecord(
                bookmarkUuid = bookmark.bookmarkUuid.ifBlank { UUID.randomUUID().toString() },
                bookUuid = bookUuid,
                chapterIndex = bookmark.chapterIndex,
                charOffset = bookmark.charOffset,
                endCharOffset = bookmark.endCharOffset,
                chapterTitle = bookmark.chapterTitle,
                title = bookmark.title,
                snippet = bookmark.snippet,
                quote = bookmark.quote,
                textPrefix = bookmark.textPrefix,
                textSuffix = bookmark.textSuffix,
                isCrossBlock = bookmark.isCrossBlock,
                content = bookmark.content,
                pinnedAt = bookmark.pinnedAt,
                createdAt = bookmark.createdAt,
                updatedAt = bookmark.updatedAt,
                deletedAt = bookmark.deletedAt,
            )
        }
    }

    suspend fun buildNativePatchRecords(bookIdToUuid: Map<Long, String>): List<SnapshotNativeFootnotePatchRecord> {
        return annotationRepository.getAllNativeFootnotePatchesIncludingDeleted().mapNotNull { patch ->
            val bookUuid = bookIdToUuid[patch.bookId] ?: return@mapNotNull null
            SnapshotNativeFootnotePatchRecord(
                patchUuid = patch.patchUuid.ifBlank { UUID.randomUUID().toString() },
                bookUuid = bookUuid,
                chapterIndex = patch.chapterIndex,
                nativeKey = patch.nativeKey,
                nativeAnchorId = patch.nativeAnchorId,
                op = patch.op,
                content = patch.content,
                createdAt = patch.createdAt,
                updatedAt = patch.updatedAt,
                deletedAt = patch.deletedAt,
            )
        }
    }

    suspend fun mergeAll(
        payload: SnapshotPayload,
        booksByUuid: Map<String, Book>,
    ): AnnotationMergeCounts {
        val bookmarks = payload.bookmarks?.let { mergeBookmarks(it, booksByUuid) } ?: 0
        val nativePatches = payload.nativeFootnotePatches?.let { mergeNativePatches(it, booksByUuid) } ?: 0
        return AnnotationMergeCounts(bookmarks = bookmarks, nativePatches = nativePatches)
    }

    private suspend fun mergeBookmarks(
        records: List<SnapshotBookmarkRecord>,
        booksByUuid: Map<String, Book>,
    ): Int {
        if (records.isEmpty()) return 0
        val existingList = annotationRepository.getAllBookmarksIncludingDeleted()
        val existingByUuid = existingList.associateBy { it.bookmarkUuid }.toMutableMap()
        val existingPlainPositions = existingList
            .filter { it.isPlainBookmark && !it.isDeleted }
            .map { PlainBookmarkPosKey(it.bookId, it.chapterIndex, it.charOffset) }
            .toMutableSet()

        val toUpsert = mutableListOf<Bookmark>()
        var restoredActive = 0

        for (item in records) {
            val book = booksByUuid[item.bookUuid]
            val merged = book?.let {
                resolveMergedBookmark(item, it.id, existingByUuid, existingPlainPositions)
            }
            if (merged != null) {
                existingByUuid[merged.bookmarkUuid] = merged
                if (merged.isPlainBookmark && !merged.isDeleted) {
                    existingPlainPositions.add(PlainBookmarkPosKey(merged.bookId, merged.chapterIndex, merged.charOffset))
                }
                toUpsert.add(merged)
                if (!merged.isDeleted) restoredActive++
            }
        }
        annotationRepository.upsertBookmarks(toUpsert)
        return restoredActive
    }

    private fun resolveMergedBookmark(
        item: SnapshotBookmarkRecord,
        bookId: Long,
        existingByUuid: Map<String, Bookmark>,
        existingPlainPositions: Set<PlainBookmarkPosKey>,
    ): Bookmark? {
        val uuid = item.bookmarkUuid.ifBlank { UUID.randomUUID().toString() }
        val existing = existingByUuid[uuid]
        val isActivePlain = item.quote.isBlank() && item.content.isBlank() && item.deletedAt == null
        val posKey = PlainBookmarkPosKey(bookId, item.chapterIndex, item.charOffset)
        if (existing == null && isActivePlain && posKey in existingPlainPositions) return null

        val remoteTs = maxOf(item.updatedAt, item.deletedAt ?: 0L, item.createdAt)
        val localTs = existing?.let { maxOf(it.updatedAt, it.deletedAt ?: 0L, it.createdAt) } ?: -1L
        if (existing != null && localTs >= remoteTs) return null

        return Bookmark(
            id = existing?.id ?: 0L,
            bookmarkUuid = existing?.bookmarkUuid ?: uuid,
            bookId = bookId,
            chapterIndex = item.chapterIndex,
            charOffset = item.charOffset,
            endCharOffset = item.endCharOffset,
            chapterTitle = item.chapterTitle,
            title = item.title,
            snippet = item.snippet,
            quote = item.quote,
            textPrefix = item.textPrefix,
            textSuffix = item.textSuffix,
            isCrossBlock = item.isCrossBlock,
            content = item.content,
            pinnedAt = item.pinnedAt,
            createdAt = existing?.createdAt?.coerceAtMost(item.createdAt) ?: item.createdAt,
            updatedAt = remoteTs,
            deletedAt = item.deletedAt,
        )
    }

    private suspend fun mergeNativePatches(
        records: List<SnapshotNativeFootnotePatchRecord>,
        booksByUuid: Map<String, Book>,
    ): Int {
        if (records.isEmpty()) return 0
        val existingList = annotationRepository.getAllNativeFootnotePatchesIncludingDeleted()
        val existingByUuid = existingList.associateBy { it.patchUuid }.toMutableMap()
        val existingByNativeKey = existingList.associateBy {
            NativePatchKey(it.bookId, it.chapterIndex, it.nativeKey)
        }.toMutableMap()

        val toUpsert = mutableListOf<NativeFootnotePatch>()
        var restoredActive = 0

        for (item in records) {
            val book = booksByUuid[item.bookUuid]
            val merged = book?.let {
                resolveMergedNativePatch(item, it.id, existingByUuid, existingByNativeKey)
            }
            if (merged != null) {
                existingByUuid[merged.patchUuid] = merged
                existingByNativeKey[NativePatchKey(merged.bookId, merged.chapterIndex, merged.nativeKey)] = merged
                toUpsert.add(merged)
                if (!merged.isDeleted) restoredActive++
            }
        }
        annotationRepository.upsertNativeFootnotePatches(toUpsert)
        return restoredActive
    }

    private fun resolveMergedNativePatch(
        item: SnapshotNativeFootnotePatchRecord,
        bookId: Long,
        existingByUuid: Map<String, NativeFootnotePatch>,
        existingByNativeKey: Map<NativePatchKey, NativeFootnotePatch>,
    ): NativeFootnotePatch? {
        val nativeKey = NativePatchKey(bookId, item.chapterIndex, item.nativeKey)
        val uuid = item.patchUuid.ifBlank { UUID.randomUUID().toString() }
        val existing = existingByUuid[uuid] ?: existingByNativeKey[nativeKey]
        val remoteTs = maxOf(item.updatedAt, item.deletedAt ?: 0L, item.createdAt)
        val localTs = existing?.let { maxOf(it.updatedAt, it.deletedAt ?: 0L, it.createdAt) } ?: -1L
        if (existing != null && localTs >= remoteTs) return null

        return NativeFootnotePatch(
            id = existing?.id ?: 0L,
            patchUuid = existing?.patchUuid ?: uuid,
            bookId = bookId,
            chapterIndex = item.chapterIndex,
            nativeKey = item.nativeKey,
            nativeAnchorId = item.nativeAnchorId,
            op = item.op,
            content = item.content,
            createdAt = existing?.createdAt?.coerceAtMost(item.createdAt) ?: item.createdAt,
            updatedAt = remoteTs,
            deletedAt = item.deletedAt,
        )
    }
}
