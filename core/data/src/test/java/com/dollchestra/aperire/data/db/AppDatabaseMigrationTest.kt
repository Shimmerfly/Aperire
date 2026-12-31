package com.dollchestra.aperire.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.TocNode
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
    fun migrate4To5_consolidatesSplitSpineChapters_andRemapsManifestProgressBookmarksAndHistory() {
        val dbName = "migration-v4-v5.db"
        val oldToc = listOf(
            TocNode(id = "t0", title = "第四章", targetChapterIndex = 0),
            TocNode(
                id = "t1",
                title = "第五章 发病",
                targetChapterIndex = 1,
                children = listOf(
                    TocNode(id = "t1_1", title = "第五章 发病 1", level = 1, targetChapterIndex = 2, targetAnchor = "sigil_toc_id_28"),
                    TocNode(id = "t1_2", title = "第五章 发病 2", level = 1, targetChapterIndex = 3, targetAnchor = "sigil_toc_id_29")
                )
            ),
            TocNode(id = "t2", title = "第六章", targetChapterIndex = 4)
        )
        val oldIllustrations = listOf(
            BookIllustration(path = "OEBPS/Images/pic.jpg", chapterIndex = 1, chapterTitle = "第五章 发病"),
            BookIllustration(path = "OEBPS/Images/pic.jpg", chapterIndex = 2, chapterTitle = "第五章 发病 1"),
            BookIllustration(path = "OEBPS/Images/end.jpg", chapterIndex = 4, chapterTitle = "第六章")
        )
        helper.createDatabase(dbName, 4).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    1, 'uuid-split', 'ON_SHELF', 1000, '象之首',
                    0, 'UNPROBED', 20000, 5,
                    1000, 1000, 5000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO chapters (bookId, `index`, title, startByteOffset, byteLength, resourcePath, charCount, anchorId, remoteChapterId)
                VALUES
                    (1, 0, '第四章', 0, 1000, 'OEBPS/Text/Section0009.xhtml', 500, NULL, NULL),
                    (1, 1, '第五章 发病', 0, 8000, 'OEBPS/Text/Section0010.xhtml', 2000, NULL, NULL),
                    (1, 2, '第五章 发病 1', 0, 8000, 'OEBPS/Text/Section0010.xhtml#sigil_toc_id_28', 2000, 'sigil_toc_id_28', NULL),
                    (1, 3, '第五章 发病 2', 0, 8000, 'OEBPS/Text/Section0010.xhtml#sigil_toc_id_29', 2000, 'sigil_toc_id_29', NULL),
                    (1, 4, '第六章', 0, 1200, 'OEBPS/Text/Section0011.xhtml', 600, NULL, NULL)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO book_manifests (bookId, tocJson, illustrationsJson) VALUES (?, ?, ?)",
                arrayOf<Any?>(1L, Json.encodeToString(oldToc), Json.encodeToString(oldIllustrations))
            )
            execSQL(
                """
                INSERT INTO reading_progress (
                    bookId, resumeChapterIndex, resumeCharOffset, resumeChapterProgress, resumeProgressPercent,
                    readChapterIndex, readCharOffset, readChapterProgress, readProgressPercent, updatedAt
                ) VALUES (1, 3, 145, 0.72, 0.60, 4, 12, 0.1, 0.85, 5000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO bookmarks (id, bookmarkUuid, bookId, chapterIndex, charOffset, chapterTitle, title, snippet, createdAt)
                VALUES
                    (10, 'bm-1', 1, 2, 50, '第五章 发病 1', '书签1', '片段1', 1000),
                    (11, 'bm-2', 1, 3, 50, '第五章 发病 2', '重复偏移书签', '片段2', 2000),
                    (12, 'bm-3', 1, 4, 8, '第六章', '书签3', '片段3', 3000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_history (
                    bookId, startedAt, endedAt, startChapterIndex, endChapterIndex, startChapterTitle, endChapterTitle
                ) VALUES (1, 2000, 5000, 2, 4, '第五章 发病 1', '第六章')
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 5, true, AppDatabase.MIGRATION_4_5)
        migrated.close()

        val roomDb = openMigratedRoomDb(dbName)
        try {
            runBlocking {
                val book = roomDb.bookDao().getBookByUuid("uuid-split")!!
                assertEquals(3, book.book.totalChapters)

                val chapters = roomDb.bookDao().getChapters(1L)
                assertEquals(3, chapters.size)
                assertEquals("第四章", chapters[0].title)
                assertEquals("第五章 发病", chapters[1].title)
                assertEquals("OEBPS/Text/Section0010.xhtml", chapters[1].resourcePath)
                assertNull(chapters[1].anchorId)
                assertEquals(24000L, chapters[1].byteLength)
                assertEquals(6000L, chapters[1].charCount)
                assertEquals("第六章", chapters[2].title)

                val manifest = roomDb.bookDao().getManifest(1L)!!
                val toc = Json.decodeFromString<List<TocNode>>(manifest.tocJson!!)
                assertEquals(0, toc[0].targetChapterIndex)
                assertEquals(1, toc[1].targetChapterIndex)
                assertNull(toc[1].targetAnchor)
                assertEquals(1, toc[1].children[0].targetChapterIndex)
                assertEquals("sigil_toc_id_28", toc[1].children[0].targetAnchor)
                assertEquals(1, toc[1].children[1].targetChapterIndex)
                assertEquals("sigil_toc_id_29", toc[1].children[1].targetAnchor)
                assertEquals(2, toc[2].targetChapterIndex)

                val illustrations = Json.decodeFromString<List<BookIllustration>>(manifest.illustrationsJson!!)
                assertEquals(2, illustrations.size)
                assertEquals(1, illustrations[0].chapterIndex)
                assertEquals(2, illustrations[1].chapterIndex)

                val progress = roomDb.bookDao().getProgress(1L)!!
                assertEquals(1, progress.resumeChapterIndex)
                assertEquals(145, progress.resumeCharOffset)
                assertEquals(0.72f, progress.resumeChapterProgress, 0.0001f)
                assertEquals(2, progress.readChapterIndex)

                val bookmarks = roomDb.bookmarkDao().getActiveBookmarksForBookSnapshot(1L)
                assertEquals(2, bookmarks.size)
                assertEquals(1, bookmarks[0].chapterIndex)
                assertEquals(50, bookmarks[0].charOffset)
                assertEquals(2, bookmarks[1].chapterIndex)
                assertEquals(8, bookmarks[1].charOffset)

                val history = roomDb.readingHistoryDao().getAllHistories().single()
                assertEquals(1, history.startChapterIndex)
                assertEquals(2, history.endChapterIndex)
            }
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate5To6_packsMetadataJson_preservesAllChildTables_enforcesCascade_andUpgradesIndexes() {
        val dbName = "migration-v5-v6.db"
        helper.createDatabase(dbName, 5).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title, author, description,
                    series, seriesPosition, coverPath, coverHash, coverUpdatedAt, coverProbeState,
                    wordCount, totalChapters, originalTitle, titleSort, authorSort, subtitle,
                    illustrator, translator, publisher, publishDate, extent, publicationType,
                    sourceUrl, isbn, language, subjects, rights, pageProgressionDirection,
                    primaryWritingMode, metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    1, 'uuid-rich', 'ON_SHELF', 2000, '狼与香辛料', '支仓冻砂', '旅行商人与贤狼',
                    '狼与香辛料', 1.0, 'covers/aabb.webp', 'aabb', 2500, 'READY',
                    120000, 5, '狼と香辛料', 'langyuxiangxinliao', 'zhicangdongsha', '副标题',
                    '文仓十', '译者A', '电击文库', '2006-02-10', '320页', '轻小说',
                    'https://example.com/spice', '978-4-8402-3302-6', 'ja', '奇幻,经济',
                    'All rights reserved', 'rtl', 'vertical-rl', 3000, 1000, 9000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    2, 'uuid-minimal', 'ON_SHELF', 1000, '极简纯文本',
                    0, 'MISSING', 8000, 1,
                    1000, 1000, 2000
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO book_sources (
                    bookId, originType, originUri, originalFileName, fileHash, fileSize, format, charset, fileLastModified, attachedAt
                ) VALUES (1, 'LOCAL_SANDBOX', '/books/1.epub', '1.epub', 'hash-1', 4096, 'epub', 'UTF-8', 1000, 1000)
                """.trimIndent()
            )
            execSQL(
                "INSERT INTO book_fingerprints (bookId, fileHash, fileSize, format, recordedAt) VALUES (1, 'hash-1', 4096, 'epub', 1000)"
            )
            execSQL(
                "INSERT INTO book_manifests (bookId, tocJson, illustrationsJson) VALUES (1, '[]', '[]')"
            )
            execSQL(
                "INSERT INTO chapters (bookId, `index`, title, startByteOffset, byteLength, charCount) VALUES (1, 0, '第一章', 0, 500, 250)"
            )
            execSQL(
                """
                INSERT INTO reading_progress (
                    bookId, resumeChapterIndex, resumeCharOffset, resumeChapterProgress, resumeProgressPercent,
                    readChapterIndex, readCharOffset, readChapterProgress, readProgressPercent, updatedAt
                ) VALUES (1, 0, 42, 0.5, 0.5, 0, 42, 0.5, 0.5, 9000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_history (
                    bookId, startedAt, endedAt, startChapterIndex, endChapterIndex, startChapterTitle, endChapterTitle
                ) VALUES (1, 7000, 9000, 0, 0, '第一章', '第一章')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO bookmarks (id, bookmarkUuid, bookId, chapterIndex, charOffset, chapterTitle, title, snippet, createdAt)
                VALUES (1, 'bm-rich', 1, 0, 10, '第一章', '书签', '片段', 8000)
                """.trimIndent()
            )
            execSQL("INSERT INTO categories (id, name, displayOrder, createdAt, updatedAt) VALUES (1, '轻小说', 0, 1000, 1000)")
            execSQL("INSERT INTO book_category_cross_ref (bookId, categoryId) VALUES (1, 1)")
            execSQL(
                """
                INSERT INTO remote_book_bindings (
                    bookUuid, extensionId, remoteWorkId, remoteUrl, workStatus,
                    lastSyncedAt, latestKnownChapterCount, hasUnreadRemoteUpdate
                ) VALUES ('uuid-rich', 'ext.demo', 'w-1', 'https://example.com/w1', 'Ongoing', 3000, 5, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO remote_chapter_cache (
                    bookUuid, chapterId, orderIndex, title, localFileName, contentHash, fetchedAt
                ) VALUES ('uuid-rich', 'c-1', 0, '第一章', 'c1.json', 'h1', 3000)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 6, true, AppDatabase.MIGRATION_5_6)
        migrated.query("PRAGMA foreign_key_check").use { cursor ->
            assertFalse("Foreign key violation detected after v5->v6 migration", cursor.moveToFirst())
        }
        migrated.close()

        val roomDb = openMigratedRoomDb(dbName)
        try {
            runBlocking {
                val richRow = roomDb.bookDao().getBookByUuid("uuid-rich")!!
                val rich = richRow.toDomain(roomDb.bookDao().getManifest(richRow.book.id))
                assertEquals("狼と香辛料", rich.originalTitle)
                assertEquals("langyuxiangxinliao", rich.titleSort)
                assertEquals("zhicangdongsha", rich.authorSort)
                assertEquals("副标题", rich.subtitle)
                assertEquals("文仓十", rich.illustrator)
                assertEquals("译者A", rich.translator)
                assertEquals("电击文库", rich.publisher)
                assertEquals("2006-02-10", rich.publishDate)
                assertEquals("320页", rich.extent)
                assertEquals("轻小说", rich.publicationType)
                assertEquals("https://example.com/spice", rich.sourceUrl)
                assertEquals("978-4-8402-3302-6", rich.isbn)
                assertEquals("ja", rich.language)
                assertEquals("奇幻, 经济", rich.subjects)
                assertEquals(listOf("奇幻", "经济"), rich.subjectList)
                assertEquals("All rights reserved", rich.rights)
                assertEquals("rtl", rich.pageProgressionDirection)
                assertEquals("vertical-rl", rich.primaryWritingMode)

                val minimalRow = roomDb.bookDao().getBookByUuid("uuid-minimal")!!
                assertNull("Books without extended metadata should store NULL metadataJson", minimalRow.book.metadataJson)

                assertNotNull(richRow.source)
                assertEquals(1, roomDb.bookDao().getAllFingerprints().size)
                assertNotNull(roomDb.bookDao().getManifest(1L))
                assertEquals(1, roomDb.bookDao().getChapters(1L).size)
                assertNotNull(roomDb.bookDao().getProgress(1L))
                assertEquals(1, roomDb.readingHistoryDao().getAllHistories().size)
                assertEquals(1, roomDb.bookmarkDao().getActiveBookmarksForBookSnapshot(1L).size)
                assertEquals(1, roomDb.categoryDao().getAllBookCategoryCrossRefsSnapshot().size)
                assertNotNull(roomDb.remoteBookDao().getBindingByBookUuid("uuid-rich"))
                assertEquals(1, roomDb.remoteBookDao().getChaptersForBook("uuid-rich").size)

                // 验证重建后的 books 表仍完整触发全部外键 CASCADE 删除
                roomDb.bookDao().deleteBooks(listOf(1L))
                assertTrue(roomDb.bookDao().getChapters(1L).isEmpty())
                assertNull(roomDb.bookDao().getProgress(1L))
                assertTrue(roomDb.readingHistoryDao().getAllHistories().isEmpty())
                assertTrue(roomDb.bookmarkDao().getActiveBookmarksForBookSnapshot(1L).isEmpty())
                assertTrue(roomDb.categoryDao().getAllBookCategoryCrossRefsSnapshot().isEmpty())
                assertNull(roomDb.remoteBookDao().getBindingByBookUuid("uuid-rich"))
                assertTrue(roomDb.remoteBookDao().getChaptersForBook("uuid-rich").isEmpty())
            }
        } finally {
            roomDb.close()
        }
    }

    @Test
    fun migrate1To6_runsFullAutoAndManualMigrationChain() {
        val dbName = "migration-v1-v6.db"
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
    fun v6Queries_useCompositeIndexes_resolveChapterTitlesViaJoin_andConfigureSqlitePragmas() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val roomDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val sqlDb = roomDb.openHelper.writableDatabase
            AppDatabase.configureSqliteConnection(sqlDb)

            sqlDb.query("PRAGMA synchronous").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            sqlDb.query("PRAGMA temp_store").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(2, c.getInt(0))
            }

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

            val bookHistoryPlan = explainQueryPlan(
                sqlDb,
                "SELECT * FROM reading_history WHERE bookId = 1 ORDER BY endedAt DESC, startedAt DESC"
            )
            assertTrue(
                "Expected per-book covering history index, got: $bookHistoryPlan",
                bookHistoryPlan.contains("index_reading_history_bookId_endedAt_startedAt")
            )
            assertFalse(
                "Unexpected temp B-tree sort for per-book history: $bookHistoryPlan",
                bookHistoryPlan.contains("USE TEMP B-TREE FOR ORDER BY")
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

    @Test
    fun migrate6To7_addsParserAndSanitizerVersionsWithZeroDefaultAndSupportsPruningQueries() {
        val dbName = "migration_v6_v7_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 6).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES
                    (1, 'uuid-ongoing', 'ON_SHELF', 1000, '连载作品', 0, 'UNPROBED', 1000, 1, 1000, 1000, 5000),
                    (2, 'uuid-completed', 'ON_SHELF', 1000, '完结作品', 0, 'UNPROBED', 1000, 1, 1000, 1000, 4000),
                    (3, 'uuid-archived', 'ARCHIVED', 1000, '归档作品', 0, 'UNPROBED', 1000, 1, 1000, 1000, 3000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO book_sources (
                    bookId, originType, originUri, originalFileName, fileHash, fileSize, format, charset, fileLastModified, attachedAt
                ) VALUES (1, 'LOCAL_SANDBOX', '/books/1.epub', '1.epub', 'h1', 1024, 'epub', 'UTF-8', 1000, 1000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO remote_book_bindings (
                    bookUuid, extensionId, remoteWorkId, remoteUrl, workStatus,
                    lastSyncedAt, latestKnownChapterCount, hasUnreadRemoteUpdate
                ) VALUES
                    ('uuid-ongoing', 'ext.a', 'w-1', 'https://a.test/1', 'Ongoing', 1000, 10, 0),
                    ('uuid-completed', 'ext.b', 'w-2', 'https://b.test/2', 'Completed', 1000, 20, 0),
                    ('uuid-archived', 'ext.c', 'w-3', 'https://c.test/3', 'Ongoing', 1000, 5, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO remote_chapter_cache (
                    bookUuid, chapterId, orderIndex, title, localFileName, contentHash, fetchedAt
                ) VALUES ('uuid-ongoing', 'ch-1', 0, '第一章', 'ch-1.json', 'hash1', 1000)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 7, true)
        migrated.query("PRAGMA foreign_key_check").use { cursor ->
            assertFalse("Foreign key violation detected after v6->v7 migration", cursor.moveToFirst())
        }
        migrated.close()

        val roomDb = openMigratedRoomDb(dbName)
        try {
            runBlocking {
                val source = roomDb.bookDao().getBookByUuid("uuid-ongoing")!!.source!!
                assertEquals(0, source.parserVersion)

                val cached = roomDb.remoteBookDao().getChapterCache("uuid-ongoing", "ch-1")!!
                assertEquals(0, cached.sanitizerVersion)

                val checkableExtIds = roomDb.remoteBookDao().observeCheckableOnlineExtensionIds().first()
                assertEquals(listOf("ext.a"), checkableExtIds)

                val due = roomDb.remoteBookDao().getCheckableOnShelfBindings(cooldownCutoffMs = 2000L)
                assertEquals(listOf("uuid-ongoing"), due.map { it.bookUuid })

                val cooledDown = roomDb.remoteBookDao().getCheckableOnShelfBindings(cooldownCutoffMs = 500L)
                assertTrue(cooledDown.isEmpty())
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
