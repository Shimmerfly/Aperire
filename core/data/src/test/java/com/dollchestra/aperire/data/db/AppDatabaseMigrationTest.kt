package com.dollchestra.aperire.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrate3To4_preservesValidData_purgesOrphanRemoteRows_andEnforcesCascadeDelete() {
        val dbName = "migration-v3-v4.db"
        helper.createDatabase(dbName, 3).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    1, 'uuid-live', 'ON_SHELF', 1000, '在架测试书',
                    0, 'UNPROBED', 10000, 12,
                    1000, 1000, 5000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_history (
                    bookId, startedAt, endedAt, startChapterIndex, endChapterIndex, startChapterTitle, endChapterTitle
                ) VALUES (1, 2000, 5000, 0, 1, '序章', '第一章')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO remote_book_bindings (
                    bookUuid, extensionId, remoteWorkId, remoteUrl, workStatus,
                    lastSyncedAt, latestKnownChapterCount, hasUnreadRemoteUpdate
                ) VALUES
                    ('uuid-live', 'ext.demo', 'work-1', 'https://example.com/1', 'Ongoing', 3000, 12, 1),
                    ('uuid-orphan', 'ext.demo', 'work-orphan', 'https://example.com/orphan', 'Unknown', 3000, 1, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO remote_chapter_cache (
                    bookUuid, chapterId, orderIndex, title, localFileName, contentHash, fetchedAt
                ) VALUES
                    ('uuid-live', 'ch-1', 0, '第一章', 'ch-1.json', 'hash-1', 4000),
                    ('uuid-orphan', 'ch-x', 0, '孤儿章', 'ch-x.json', 'hash-x', 4000)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 4, true, AppDatabase.MIGRATION_3_4)
        migrated.close()

        val roomDb = openMigratedRoomDb(dbName)
        try {
            runBlocking {
                val liveBook = roomDb.bookDao().getBookByUuid("uuid-live")
                assertNotNull(liveBook)
                assertEquals("在架测试书", liveBook!!.book.title)

                val liveBinding = roomDb.remoteBookDao().getBindingByBookUuid("uuid-live")
                assertNotNull(liveBinding)
                assertEquals("work-1", liveBinding!!.remoteWorkId)
                assertNull(roomDb.remoteBookDao().getBindingByBookUuid("uuid-orphan"))

                val liveCaches = roomDb.remoteBookDao().getChaptersForBook("uuid-live")
                assertEquals(1, liveCaches.size)
                assertTrue(roomDb.remoteBookDao().getChaptersForBook("uuid-orphan").isEmpty())

                val sessions = roomDb.readingHistoryDao().getAllHistories()
                assertEquals(1, sessions.size)
                assertEquals("第一章", sessions.single().endChapterTitle)

                roomDb.bookDao().deleteBooks(listOf(liveBook.book.id))
                assertNull(roomDb.remoteBookDao().getBindingByBookUuid("uuid-live"))
                assertTrue(roomDb.remoteBookDao().getChaptersForBook("uuid-live").isEmpty())
            }
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate1To4_runsFullAutoAndManualMigrationChain() {
        val dbName = "migration-v1-v4.db"
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    1, 'uuid-v1', 'ON_SHELF', 1000, 'V1 老用户书',
                    0, 'UNPROBED', 5000, 3,
                    1000, 1000, 2000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO chapters (bookId, `index`, title, startByteOffset, byteLength, charCount)
                VALUES (1, 0, '楔子', 0, 128, 60)
                """.trimIndent()
            )
            close()
        }

        val roomDb = openMigratedRoomDb(dbName)
        try {
            runBlocking {
                val migratedBook = roomDb.bookDao().getBookByUuid("uuid-v1")
                assertNotNull(migratedBook)
                assertEquals("V1 老用户书", migratedBook!!.book.title)
                val chapters = roomDb.bookDao().getChapters(migratedBook.book.id)
                assertEquals(1, chapters.size)
                assertEquals("楔子", chapters.single().title)
                assertNull(chapters.single().remoteChapterId)
            }
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun v4Queries_useCompositeIndexes_resolveChapterTitlesViaJoin_andUpsertHistoryAtomically() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val roomDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val sqlDb = roomDb.openHelper.writableDatabase

            val shelfPlan = explainQueryPlan(
                sqlDb,
                "SELECT * FROM books WHERE shelfState = 'ON_SHELF' ORDER BY lastReadAt DESC"
            )
            assertTrue(
                "Expected composite shelf index, got: $shelfPlan",
                shelfPlan.contains("index_books_shelfState_lastReadAt")
            )
            assertFalse(
                "Unexpected temp B-tree sort: $shelfPlan",
                shelfPlan.contains("USE TEMP B-TREE FOR ORDER BY")
            )

            val historyPlan = explainQueryPlan(
                sqlDb,
                "SELECT * FROM reading_history ORDER BY endedAt DESC, startedAt DESC"
            )
            assertTrue(
                "Expected composite history index, got: $historyPlan",
                historyPlan.contains("index_reading_history_endedAt_startedAt")
            )
            assertFalse(
                "Unexpected temp B-tree sort: $historyPlan",
                historyPlan.contains("USE TEMP B-TREE FOR ORDER BY")
            )

            val hashPlan = explainQueryPlan(
                sqlDb,
                """
                SELECT * FROM books
                WHERE id IN (
                    SELECT bookId FROM book_sources WHERE fileHash = 'abc'
                    UNION
                    SELECT bookId FROM book_fingerprints WHERE fileHash = 'abc'
                )
                """.trimIndent()
            )
            assertTrue(
                "Expected book_sources fileHash index, got: $hashPlan",
                hashPlan.contains("index_book_sources_fileHash")
            )
            assertTrue(
                "Expected book_fingerprints fileHash index, got: $hashPlan",
                hashPlan.contains("index_book_fingerprints_fileHash")
            )

            runBlocking {
                val bookId = roomDb.bookDao().insertBook(
                    BookEntity(bookUuid = "uuid-query", title = "查询验证书")
                )
                roomDb.bookDao().insertChapters(
                    listOf(
                        ChapterEntity(bookId = bookId, index = 0, title = "实时第一章", byteLength = 100L),
                        ChapterEntity(bookId = bookId, index = 1, title = "实时第二章", byteLength = 100L)
                    )
                )
                roomDb.readingHistoryDao().upsertHistory(
                    bookId = bookId,
                    startedAt = 1_000L,
                    endedAt = 2_000L,
                    startChapterIndex = 0,
                    endChapterIndex = 0,
                    startChapterTitle = "快照第一章",
                    endChapterTitle = "快照第一章"
                )
                roomDb.readingHistoryDao().upsertHistory(
                    bookId = bookId,
                    startedAt = 1_000L,
                    endedAt = 4_000L,
                    startChapterIndex = 0,
                    endChapterIndex = 1,
                    startChapterTitle = null,
                    endChapterTitle = "快照第二章"
                )

                val withChapters = roomDb.readingHistoryDao().observeAllSessions().first()
                assertEquals(1, withChapters.size)
                assertEquals(4_000L, withChapters.single().endedAt)
                assertEquals(1, withChapters.single().endChapterIndex)
                assertEquals("实时第一章", withChapters.single().startChapterTitle)
                assertEquals("实时第二章", withChapters.single().endChapterTitle)

                roomDb.bookDao().deleteChaptersByBookId(bookId)
                val afterRelease = roomDb.readingHistoryDao().observeAllSessions().first()
                assertEquals("快照第一章", afterRelease.single().startChapterTitle)
                assertEquals("快照第二章", afterRelease.single().endChapterTitle)
            }
        } finally {
            roomDb.close()
        }
    }

    private fun openMigratedRoomDb(dbName: String): AppDatabase {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
    }

    private fun explainQueryPlan(db: SupportSQLiteDatabase, sql: String): String {
        val details = mutableListOf<String>()
        db.query("EXPLAIN QUERY PLAN $sql").use { cursor ->
            val detailCol = cursor.getColumnIndex("detail").takeIf { it >= 0 } ?: (cursor.columnCount - 1)
            while (cursor.moveToNext()) {
                details.add(cursor.getString(detailCol))
            }
        }
        return details.joinToString(" | ")
    }
}
