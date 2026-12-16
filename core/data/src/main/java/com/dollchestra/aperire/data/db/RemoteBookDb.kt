package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Upsert
import com.dollchestra.aperire.domain.extension.RemoteBookBinding
import com.dollchestra.aperire.domain.extension.RemoteChapterCacheEntry
import com.dollchestra.aperire.domain.extension.WorkSerialStatus
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "remote_book_bindings",
    primaryKeys = ["bookUuid"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["bookUuid"],
            childColumns = ["bookUuid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["extensionId", "remoteWorkId"], unique = true),
    ],
)
data class RemoteBookBindingEntity(
    val bookUuid: String,
    val extensionId: String,
    val remoteWorkId: String,
    val remoteUrl: String,
    val authorId: String? = null,
    val workStatus: WorkSerialStatus = WorkSerialStatus.Unknown,
    val remoteUpdatedAt: String? = null,
    val lastSyncedAt: Long = 0L,
    val latestKnownChapterCount: Int = 0,
    val hasUnreadRemoteUpdate: Boolean = false,
) {
    fun toDomain(): RemoteBookBinding = RemoteBookBinding(
        bookUuid = bookUuid,
        extensionId = extensionId,
        remoteWorkId = remoteWorkId,
        remoteUrl = remoteUrl,
        authorId = authorId,
        workStatus = workStatus,
        remoteUpdatedAt = remoteUpdatedAt,
        lastSyncedAt = lastSyncedAt,
        latestKnownChapterCount = latestKnownChapterCount,
        hasUnreadRemoteUpdate = hasUnreadRemoteUpdate,
    )

    companion object {
        fun fromDomain(binding: RemoteBookBinding): RemoteBookBindingEntity =
            RemoteBookBindingEntity(
                bookUuid = binding.bookUuid,
                extensionId = binding.extensionId,
                remoteWorkId = binding.remoteWorkId,
                remoteUrl = binding.remoteUrl,
                authorId = binding.authorId,
                workStatus = binding.workStatus,
                remoteUpdatedAt = binding.remoteUpdatedAt,
                lastSyncedAt = binding.lastSyncedAt,
                latestKnownChapterCount = binding.latestKnownChapterCount,
                hasUnreadRemoteUpdate = binding.hasUnreadRemoteUpdate,
            )
    }
}

@Entity(
    tableName = "remote_chapter_cache",
    primaryKeys = ["bookUuid", "chapterId"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["bookUuid"],
            childColumns = ["bookUuid"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookUuid", "orderIndex"]),
    ],
)
data class RemoteChapterCacheEntity(
    val bookUuid: String,
    val chapterId: String,
    val orderIndex: Int,
    val groupId: String? = null,
    val groupTitle: String? = null,
    val title: String,
    val remoteUpdatedAt: String? = null,
    val localFileName: String,
    val contentHash: String,
    val fetchedAt: Long = 0L,
) {
    fun toDomain(): RemoteChapterCacheEntry = RemoteChapterCacheEntry(
        bookUuid = bookUuid,
        chapterId = chapterId,
        orderIndex = orderIndex,
        groupId = groupId,
        groupTitle = groupTitle,
        title = title,
        remoteUpdatedAt = remoteUpdatedAt,
        localFileName = localFileName,
        contentHash = contentHash,
        fetchedAt = fetchedAt,
    )

    companion object {
        fun fromDomain(entry: RemoteChapterCacheEntry): RemoteChapterCacheEntity =
            RemoteChapterCacheEntity(
                bookUuid = entry.bookUuid,
                chapterId = entry.chapterId,
                orderIndex = entry.orderIndex,
                groupId = entry.groupId,
                groupTitle = entry.groupTitle,
                title = entry.title,
                remoteUpdatedAt = entry.remoteUpdatedAt,
                localFileName = entry.localFileName,
                contentHash = entry.contentHash,
                fetchedAt = entry.fetchedAt,
            )
    }
}

@Dao
interface RemoteBookDao {

    @Upsert
    suspend fun upsertBinding(entity: RemoteBookBindingEntity)

    @Query("SELECT * FROM remote_book_bindings WHERE bookUuid = :bookUuid")
    suspend fun getBindingByBookUuid(bookUuid: String): RemoteBookBindingEntity?

    @Query("SELECT * FROM remote_book_bindings WHERE bookUuid = :bookUuid")
    fun observeBindingByBookUuid(bookUuid: String): Flow<RemoteBookBindingEntity?>

    @Query("SELECT * FROM remote_book_bindings WHERE extensionId = :extensionId AND remoteWorkId = :remoteWorkId LIMIT 1")
    suspend fun getBindingByRemoteKey(extensionId: String, remoteWorkId: String): RemoteBookBindingEntity?

    @Query("SELECT * FROM remote_book_bindings")
    fun observeAllBindings(): Flow<List<RemoteBookBindingEntity>>

    @Query("SELECT * FROM remote_book_bindings")
    suspend fun getAllBindings(): List<RemoteBookBindingEntity>

    @Query(
        "UPDATE remote_book_bindings " +
            "SET hasUnreadRemoteUpdate = :hasUpdate, latestKnownChapterCount = :chapterCount " +
            "WHERE bookUuid = :bookUuid"
    )
    suspend fun updateRemoteUpdateFlag(bookUuid: String, hasUpdate: Boolean, chapterCount: Int)

    @Query("DELETE FROM remote_book_bindings WHERE bookUuid = :bookUuid")
    suspend fun deleteBinding(bookUuid: String)

    @Query("DELETE FROM remote_book_bindings WHERE bookUuid IN (:bookUuids)")
    suspend fun deleteBindings(bookUuids: Collection<String>)

    @Upsert
    suspend fun upsertChapterCache(entity: RemoteChapterCacheEntity)

    @Upsert
    suspend fun upsertChapterCaches(entities: List<RemoteChapterCacheEntity>)

    @Query("SELECT * FROM remote_chapter_cache WHERE bookUuid = :bookUuid ORDER BY orderIndex ASC")
    suspend fun getChaptersForBook(bookUuid: String): List<RemoteChapterCacheEntity>

    @Query("SELECT * FROM remote_chapter_cache WHERE bookUuid = :bookUuid AND chapterId = :chapterId LIMIT 1")
    suspend fun getChapterCache(bookUuid: String, chapterId: String): RemoteChapterCacheEntity?

    @Query("SELECT chapterId FROM remote_chapter_cache WHERE bookUuid = :bookUuid")
    fun observeCachedChapterIds(bookUuid: String): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM remote_chapter_cache WHERE bookUuid = :bookUuid")
    fun observeCachedChapterCount(bookUuid: String): Flow<Int>

    @Query("DELETE FROM remote_chapter_cache WHERE bookUuid = :bookUuid")
    suspend fun deleteChaptersForBook(bookUuid: String)

    @Query("DELETE FROM remote_chapter_cache WHERE bookUuid IN (:bookUuids)")
    suspend fun deleteChaptersForBooks(bookUuids: Collection<String>)

    @Query("DELETE FROM remote_chapter_cache")
    suspend fun deleteAllChapterCaches()
}
