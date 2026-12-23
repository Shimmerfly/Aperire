package com.dollchestra.aperire.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction
import com.dollchestra.aperire.domain.library.ReadingSession
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "reading_history",
    primaryKeys = ["bookId", "startedAt"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["bookId", "endedAt", "startedAt"]),
        Index(value = ["endedAt", "startedAt"])
    ]
)
data class ReadingHistoryEntity(
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startChapterIndex: Int,
    val endChapterIndex: Int,
    val startChapterTitle: String? = null,
    val endChapterTitle: String? = null
) {
    fun toDomain(): ReadingSession = ReadingSession(
        bookId = bookId,
        startedAt = startedAt,
        endedAt = endedAt,
        startChapterIndex = startChapterIndex,
        endChapterIndex = endChapterIndex,
        startChapterTitle = startChapterTitle,
        endChapterTitle = endChapterTitle
    )

    companion object {
        fun fromDomain(session: ReadingSession): ReadingHistoryEntity = ReadingHistoryEntity(
            bookId = session.bookId,
            startedAt = session.startedAt,
            endedAt = session.endedAt,
            startChapterIndex = session.startChapterIndex,
            endChapterIndex = session.endChapterIndex,
            startChapterTitle = session.startChapterTitle,
            endChapterTitle = session.endChapterTitle
        )
    }
}

@Dao
interface ReadingHistoryDao {

    @Query(
        """
        INSERT INTO reading_history (
            bookId, startedAt, endedAt,
            startChapterIndex, endChapterIndex,
            startChapterTitle, endChapterTitle
        )
        VALUES (
            :bookId, :startedAt, :endedAt,
            :startChapterIndex, :endChapterIndex,
            :startChapterTitle, :endChapterTitle
        )
        ON CONFLICT(bookId, startedAt) DO UPDATE SET
            endedAt = MAX(reading_history.endedAt, excluded.endedAt),
            endChapterIndex = CASE
                WHEN excluded.endedAt > reading_history.endedAt THEN excluded.endChapterIndex
                ELSE reading_history.endChapterIndex
            END,
            startChapterTitle = COALESCE(NULLIF(reading_history.startChapterTitle, ''), excluded.startChapterTitle),
            endChapterTitle = CASE
                WHEN excluded.endedAt > reading_history.endedAt THEN COALESCE(NULLIF(excluded.endChapterTitle, ''), reading_history.endChapterTitle)
                ELSE COALESCE(NULLIF(reading_history.endChapterTitle, ''), excluded.endChapterTitle)
            END
        """
    )
    suspend fun upsertHistory(
        bookId: Long,
        startedAt: Long,
        endedAt: Long,
        startChapterIndex: Int,
        endChapterIndex: Int,
        startChapterTitle: String?,
        endChapterTitle: String?
    )

    @Transaction
    suspend fun upsertHistories(histories: List<ReadingHistoryEntity>) {
        for (h in histories) {
            upsertHistory(
                bookId = h.bookId,
                startedAt = h.startedAt,
                endedAt = h.endedAt,
                startChapterIndex = h.startChapterIndex,
                endChapterIndex = h.endChapterIndex,
                startChapterTitle = h.startChapterTitle,
                endChapterTitle = h.endChapterTitle
            )
        }
    }

    @Query("SELECT * FROM reading_history ORDER BY startedAt ASC")
    suspend fun getAllHistories(): List<ReadingHistoryEntity>

    @Query(
        """
        SELECT h.bookId,
               h.startedAt,
               h.endedAt,
               h.startChapterIndex,
               h.endChapterIndex,
               COALESCE(NULLIF(cs.title, ''), NULLIF(h.startChapterTitle, '')) AS startChapterTitle,
               COALESCE(NULLIF(ce.title, ''), NULLIF(h.endChapterTitle, '')) AS endChapterTitle
        FROM reading_history h
        LEFT JOIN chapters cs ON cs.bookId = h.bookId AND cs.`index` = h.startChapterIndex
        LEFT JOIN chapters ce ON ce.bookId = h.bookId AND ce.`index` = h.endChapterIndex
        ORDER BY h.endedAt DESC, h.startedAt DESC
        """
    )
    fun observeAllSessions(): Flow<List<ReadingHistoryEntity>>

    @Query(
        """
        SELECT h.bookId,
               h.startedAt,
               h.endedAt,
               h.startChapterIndex,
               h.endChapterIndex,
               COALESCE(NULLIF(cs.title, ''), NULLIF(h.startChapterTitle, '')) AS startChapterTitle,
               COALESCE(NULLIF(ce.title, ''), NULLIF(h.endChapterTitle, '')) AS endChapterTitle
        FROM reading_history h
        LEFT JOIN chapters cs ON cs.bookId = h.bookId AND cs.`index` = h.startChapterIndex
        LEFT JOIN chapters ce ON ce.bookId = h.bookId AND ce.`index` = h.endChapterIndex
        WHERE h.bookId = :bookId
        ORDER BY h.endedAt DESC, h.startedAt DESC
        """
    )
    fun observeSessionsForBook(bookId: Long): Flow<List<ReadingHistoryEntity>>

    @Query(
        """
        UPDATE reading_history
        SET startChapterTitle = COALESCE(
                NULLIF(startChapterTitle, ''),
                (SELECT c.title FROM chapters c WHERE c.bookId = reading_history.bookId AND c.`index` = reading_history.startChapterIndex LIMIT 1)
            ),
            endChapterTitle = COALESCE(
                NULLIF(endChapterTitle, ''),
                (SELECT c.title FROM chapters c WHERE c.bookId = reading_history.bookId AND c.`index` = reading_history.endChapterIndex LIMIT 1)
            )
        WHERE bookId IN (:bookIds)
        """
    )
    suspend fun backfillChapterTitlesForBooks(bookIds: Collection<Long>): Int
}
