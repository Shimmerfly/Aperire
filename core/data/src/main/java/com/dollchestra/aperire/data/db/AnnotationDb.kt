package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.NativeFootnotePatch
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookmarkUuid"], unique = true),
        Index(value = ["bookId", "deletedAt", "pinnedAt", "chapterIndex", "charOffset"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookmarkUuid: String = UUID.randomUUID().toString(),
    val bookId: Long,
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
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
) {
    fun toDomain(): Bookmark = Bookmark(
        id = id,
        bookmarkUuid = bookmarkUuid,
        bookId = bookId,
        chapterIndex = chapterIndex,
        charOffset = charOffset,
        endCharOffset = endCharOffset,
        chapterTitle = chapterTitle,
        title = title,
        snippet = snippet,
        quote = quote,
        textPrefix = textPrefix,
        textSuffix = textSuffix,
        isCrossBlock = isCrossBlock,
        content = content,
        pinnedAt = pinnedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )

    companion object {
        fun fromDomain(bookmark: Bookmark): BookmarkEntity = BookmarkEntity(
            id = bookmark.id,
            bookmarkUuid = bookmark.bookmarkUuid.ifBlank { UUID.randomUUID().toString() },
            bookId = bookmark.bookId,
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

@Entity(
    tableName = "native_footnote_patches",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["patchUuid"], unique = true),
        Index(value = ["bookId", "chapterIndex", "deletedAt"]),
        Index(value = ["bookId", "chapterIndex", "nativeKey"])
    ]
)
data class NativeFootnotePatchEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val patchUuid: String = UUID.randomUUID().toString(),
    val bookId: Long,
    val chapterIndex: Int,
    val nativeKey: String,
    val nativeAnchorId: String? = null,
    val op: NativeFootnotePatchOp,
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val deletedAt: Long? = null,
) {
    fun toDomain(): NativeFootnotePatch = NativeFootnotePatch(
        id = id,
        patchUuid = patchUuid,
        bookId = bookId,
        chapterIndex = chapterIndex,
        nativeKey = nativeKey,
        nativeAnchorId = nativeAnchorId,
        op = op,
        content = content,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )

    companion object {
        fun fromDomain(patch: NativeFootnotePatch): NativeFootnotePatchEntity = NativeFootnotePatchEntity(
            id = patch.id,
            patchUuid = patch.patchUuid.ifBlank { UUID.randomUUID().toString() },
            bookId = patch.bookId,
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

@Dao
interface BookmarkDao {

    @Upsert
    suspend fun upsertBookmark(bookmark: BookmarkEntity): Long

    @Upsert
    suspend fun upsertBookmarks(bookmarks: List<BookmarkEntity>)

    @Query("SELECT * FROM bookmarks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE bookmarkUuid = :bookmarkUuid LIMIT 1")
    suspend fun getByUuid(bookmarkUuid: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks ORDER BY createdAt ASC")
    suspend fun getAllBookmarksIncludingDeleted(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE deletedAt IS NULL ORDER BY createdAt ASC")
    suspend fun getAllActiveBookmarks(): List<BookmarkEntity>

    @Query(
        "SELECT * FROM bookmarks WHERE bookId = :bookId AND deletedAt IS NULL " +
            "ORDER BY CASE WHEN pinnedAt IS NOT NULL THEN 0 ELSE 1 END ASC, " +
            "pinnedAt DESC, chapterIndex ASC, charOffset ASC, createdAt ASC"
    )
    fun observeActiveBookmarksForBook(bookId: Long): Flow<List<BookmarkEntity>>

    @Query(
        "SELECT * FROM bookmarks WHERE bookId = :bookId AND deletedAt IS NULL " +
            "ORDER BY CASE WHEN pinnedAt IS NOT NULL THEN 0 ELSE 1 END ASC, " +
            "pinnedAt DESC, chapterIndex ASC, charOffset ASC, createdAt ASC"
    )
    suspend fun getActiveBookmarksForBookSnapshot(bookId: Long): List<BookmarkEntity>

    @Query("SELECT COUNT(*) FROM bookmarks WHERE bookId = :bookId AND deletedAt IS NULL")
    suspend fun getActiveBookmarkCountForBook(bookId: Long): Int

    @Query("SELECT COUNT(*) FROM bookmarks WHERE bookId = :bookId AND deletedAt IS NULL AND quote = '' AND content != ''")
    suspend fun getActiveNoteCountForBook(bookId: Long): Int

    @Query("SELECT COUNT(*) FROM bookmarks WHERE bookId = :bookId AND deletedAt IS NULL AND quote != ''")
    suspend fun getActiveInlineFootnoteCountForBook(bookId: Long): Int

    @Query("UPDATE bookmarks SET pinnedAt = :pinnedAt, updatedAt = :updatedAt WHERE bookmarkUuid = :bookmarkUuid AND deletedAt IS NULL")
    suspend fun updatePinnedAt(bookmarkUuid: String, pinnedAt: Long?, updatedAt: Long): Int

    @Query("UPDATE bookmarks SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id AND deletedAt IS NULL")
    suspend fun softDeleteById(id: Long, deletedAt: Long): Int

    @Query("UPDATE bookmarks SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE bookmarkUuid = :bookmarkUuid AND deletedAt IS NULL")
    suspend fun softDeleteByUuid(bookmarkUuid: String, deletedAt: Long): Int

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId")
    suspend fun deleteBookmarksForBook(bookId: Long): Int

    @Query("DELETE FROM bookmarks WHERE deletedAt IS NOT NULL AND deletedAt < :cutoffMs")
    suspend fun pruneTombstonesBefore(cutoffMs: Long): Int
}

@Dao
interface NativeFootnotePatchDao {

    @Upsert
    suspend fun upsertPatch(patch: NativeFootnotePatchEntity): Long

    @Upsert
    suspend fun upsertPatches(patches: List<NativeFootnotePatchEntity>)

    @Query("SELECT * FROM native_footnote_patches WHERE patchUuid = :patchUuid LIMIT 1")
    suspend fun getByUuid(patchUuid: String): NativeFootnotePatchEntity?

    @Query(
        "SELECT * FROM native_footnote_patches " +
            "WHERE bookId = :bookId AND chapterIndex = :chapterIndex AND nativeKey = :nativeKey LIMIT 1"
    )
    suspend fun getByNativeKey(bookId: Long, chapterIndex: Int, nativeKey: String): NativeFootnotePatchEntity?

    @Query("SELECT * FROM native_footnote_patches ORDER BY createdAt ASC")
    suspend fun getAllPatchesIncludingDeleted(): List<NativeFootnotePatchEntity>

    @Query("SELECT * FROM native_footnote_patches WHERE bookId = :bookId AND deletedAt IS NULL ORDER BY chapterIndex ASC, createdAt ASC")
    fun observeActivePatchesForBook(bookId: Long): Flow<List<NativeFootnotePatchEntity>>

    @Query("SELECT * FROM native_footnote_patches WHERE bookId = :bookId AND deletedAt IS NULL ORDER BY chapterIndex ASC, createdAt ASC")
    suspend fun getActivePatchesForBookSnapshot(bookId: Long): List<NativeFootnotePatchEntity>

    @Query("SELECT COUNT(*) FROM native_footnote_patches WHERE bookId = :bookId AND deletedAt IS NULL")
    suspend fun getActivePatchCountForBook(bookId: Long): Int

    @Query("UPDATE native_footnote_patches SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE patchUuid = :patchUuid")
    suspend fun softDeleteByUuid(patchUuid: String, deletedAt: Long): Int

    @Query("DELETE FROM native_footnote_patches WHERE deletedAt IS NOT NULL AND deletedAt < :cutoffMs")
    suspend fun pruneTombstonesBefore(cutoffMs: Long): Int
}
