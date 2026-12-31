package com.dollchestra.aperire.data.repository

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookmarkDao
import com.dollchestra.aperire.data.db.BookmarkEntity
import com.dollchestra.aperire.data.db.NativeFootnotePatchDao
import com.dollchestra.aperire.data.db.NativeFootnotePatchEntity
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.NativeFootnotePatch
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 统一书签（纯书签、页笔记、划词弹注）与原书弹注补丁持久化仓储。
 */
class AnnotationRepository(
    private val bookmarkDao: BookmarkDao,
    private val nativeFootnotePatchDao: NativeFootnotePatchDao? = null,
) {

    constructor(context: Context) : this(
        bookmarkDao = AppDatabase.getInstance(context).bookmarkDao(),
        nativeFootnotePatchDao = AppDatabase.getInstance(context).nativeFootnotePatchDao(),
    )

    private fun requireNativePatchDao(): NativeFootnotePatchDao =
        checkNotNull(nativeFootnotePatchDao) { "NativeFootnotePatchDao is not configured on AnnotationRepository" }

    fun getBookmarks(bookId: Long): Flow<List<Bookmark>> =
        bookmarkDao.observeActiveBookmarksForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun getActiveBookmarks(bookId: Long): List<Bookmark> =
        bookmarkDao.getActiveBookmarksForBookSnapshot(bookId).map { it.toDomain() }

    suspend fun getAllBookmarks(): List<Bookmark> =
        bookmarkDao.getAllActiveBookmarks().map { it.toDomain() }

    suspend fun getAllBookmarksIncludingDeleted(): List<Bookmark> =
        bookmarkDao.getAllBookmarksIncludingDeleted().map { it.toDomain() }

    suspend fun getBookmarkCount(bookId: Long): Int =
        bookmarkDao.getActiveBookmarkCountForBook(bookId)

    suspend fun getExportableAnnotationCounts(bookId: Long): Pair<Int, Int> {
        val noteCount = bookmarkDao.getActiveNoteCountForBook(bookId)
        val inlineFootnoteCount = bookmarkDao.getActiveInlineFootnoteCountForBook(bookId)
        val nativePatchCount = nativeFootnotePatchDao?.getActivePatchCountForBook(bookId) ?: 0
        return noteCount to (inlineFootnoteCount + nativePatchCount)
    }

    suspend fun saveBookmark(bookmark: Bookmark): Bookmark {
        val now = System.currentTimeMillis()
        val resolvedUuid = bookmark.bookmarkUuid.ifBlank { UUID.randomUUID().toString() }
        val existing = bookmarkDao.getByUuid(resolvedUuid)
            ?: bookmark.id.takeIf { it > 0L }?.let { bookmarkDao.getById(it) }
        val entity = BookmarkEntity.fromDomain(
            bookmark.copy(
                id = existing?.id ?: bookmark.id,
                bookmarkUuid = existing?.bookmarkUuid ?: resolvedUuid,
                createdAt = existing?.createdAt ?: bookmark.createdAt,
                updatedAt = now,
                deletedAt = null,
            )
        )
        val rowId = bookmarkDao.upsertBookmark(entity)
        val finalId = if (entity.id > 0L) entity.id else rowId
        return entity.copy(id = finalId).toDomain()
    }

    suspend fun addBookmark(bookmark: Bookmark): Long =
        saveBookmark(bookmark).id

    suspend fun upsertBookmarks(bookmarks: List<Bookmark>) {
        if (bookmarks.isEmpty()) return
        bookmarkDao.upsertBookmarks(bookmarks.map { BookmarkEntity.fromDomain(it) })
    }

    suspend fun setBookmarkPinned(
        bookmarkUuid: String,
        pinned: Boolean,
        now: Long = System.currentTimeMillis(),
    ): Int {
        if (bookmarkUuid.isBlank()) return 0
        return bookmarkDao.updatePinnedAt(
            bookmarkUuid = bookmarkUuid,
            pinnedAt = if (pinned) now else null,
            updatedAt = now,
        )
    }

    suspend fun deleteBookmark(id: Long, deletedAt: Long = System.currentTimeMillis()): Int =
        bookmarkDao.softDeleteById(id, deletedAt)

    suspend fun deleteBookmarkByUuid(bookmarkUuid: String, deletedAt: Long = System.currentTimeMillis()): Int {
        if (bookmarkUuid.isBlank()) return 0
        return bookmarkDao.softDeleteByUuid(bookmarkUuid, deletedAt)
    }

    suspend fun pruneDeletedBookmarksBefore(cutoffMs: Long): Int =
        bookmarkDao.pruneTombstonesBefore(cutoffMs)

    fun observeNativeFootnotePatches(bookId: Long): Flow<List<NativeFootnotePatch>> =
        requireNativePatchDao().observeActivePatchesForBook(bookId).map { list -> list.map { it.toDomain() } }

    suspend fun getActiveNativeFootnotePatches(bookId: Long): List<NativeFootnotePatch> =
        nativeFootnotePatchDao?.getActivePatchesForBookSnapshot(bookId)?.map { it.toDomain() }.orEmpty()

    suspend fun getAllNativeFootnotePatchesIncludingDeleted(): List<NativeFootnotePatch> =
        nativeFootnotePatchDao?.getAllPatchesIncludingDeleted()?.map { it.toDomain() }.orEmpty()

    suspend fun saveNativeFootnotePatch(patch: NativeFootnotePatch): NativeFootnotePatch {
        val dao = requireNativePatchDao()
        val now = System.currentTimeMillis()
        val existingByNative = dao.getByNativeKey(patch.bookId, patch.chapterIndex, patch.nativeKey)
        val existingByUuid = patch.patchUuid.takeIf { it.isNotBlank() }?.let { dao.getByUuid(it) }
        val existing = existingByNative ?: existingByUuid
        val resolvedUuid = existing?.patchUuid ?: patch.patchUuid.ifBlank { UUID.randomUUID().toString() }
        val entity = NativeFootnotePatchEntity.fromDomain(
            patch.copy(
                id = existing?.id ?: patch.id,
                patchUuid = resolvedUuid,
                createdAt = existing?.createdAt ?: patch.createdAt,
                updatedAt = now,
                deletedAt = null,
            )
        )
        val rowId = dao.upsertPatch(entity)
        val finalId = if (entity.id > 0L) entity.id else rowId
        return entity.copy(id = finalId).toDomain()
    }

    suspend fun upsertNativeFootnotePatches(patches: List<NativeFootnotePatch>) {
        if (patches.isEmpty()) return
        val dao = nativeFootnotePatchDao ?: return
        dao.upsertPatches(patches.map { NativeFootnotePatchEntity.fromDomain(it) })
    }

    suspend fun restoreNativeFootnote(
        bookId: Long,
        chapterIndex: Int,
        nativeKey: String,
        restoredAt: Long = System.currentTimeMillis(),
    ): Int {
        val dao = requireNativePatchDao()
        val existing = dao.getByNativeKey(bookId, chapterIndex, nativeKey) ?: return 0
        return dao.softDeleteByUuid(existing.patchUuid, restoredAt)
    }

    suspend fun pruneDeletedNativePatchesBefore(cutoffMs: Long): Int =
        nativeFootnotePatchDao?.pruneTombstonesBefore(cutoffMs) ?: 0
}
