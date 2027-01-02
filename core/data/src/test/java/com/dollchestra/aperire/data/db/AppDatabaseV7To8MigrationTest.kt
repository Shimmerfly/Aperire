package com.dollchestra.aperire.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.dollchestra.aperire.domain.book.CoverColorProfile
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppDatabaseV7To8MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrate7To8_migratesUnifiedAnnotationsBackfillsCompletedAtAndPersistsCoverColor() {
        val dbName = "migration_v7_v8_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 7).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title, coverPath, coverHash,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES
                    (1, 'uuid-notes', 'ON_SHELF', 1000, '笔记测试书', 'covers/0011223344556677.webp', '0011223344556677', 0, 'UNPROBED', 1000, 3, 1000, 1000, 5000),
                    (2, 'uuid-history-finished', 'ON_SHELF', 1000, '历史完读书', NULL, NULL, 0, 'UNPROBED', 1000, 5, 1000, 1000, 9000),
                    (3, 'uuid-reading', 'ON_SHELF', 1000, '在读书', NULL, NULL, 0, 'UNPROBED', 1000, 5, 1000, 1000, 5000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO bookmarks (
                    id, bookmarkUuid, bookId, chapterIndex, charOffset,
                    chapterTitle, title, snippet, createdAt
                ) VALUES (
                    10, 'legacy-bm-1', 1, 1, 200,
                    '第二章', '第二章', '旧书签摘录', 1500
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_progress (
                    bookId, resumeChapterIndex, resumeCharOffset, resumeChapterProgress, resumeProgressPercent,
                    readChapterIndex, readCharOffset, readChapterProgress, readProgressPercent, updatedAt
                ) VALUES
                    (1, 2, 50, 0.5, 0.4, 2, 50, 0.5, 0.4, 5000),
                    (2, 4, 100, 1.0, 1.0, 4, 100, 1.0, 1.0, 9500),
                    (3, 2, 50, 0.5, 0.4, 2, 50, 0.5, 0.4, 5000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_history (
                    bookId, startedAt, endedAt, startChapterIndex, endChapterIndex
                ) VALUES
                    (2, 3000, 6000, 0, 2),
                    (2, 7000, 8888, 2, 4)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 8, true, AppDatabase.MIGRATION_7_8)
        migrated.query("PRAGMA foreign_key_check").use { cursor ->
            assertFalse("Foreign key violation detected after v7->v8 migration", cursor.moveToFirst())
        }
        migrated.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val migratedList = roomDb.bookmarkDao().getActiveBookmarksForBookSnapshot(1L)
                assertEquals(1, migratedList.size)
                assertEquals("legacy-bm-1", migratedList.single().bookmarkUuid)
                assertEquals(1500L, migratedList.single().updatedAt)
                assertEquals("旧书签摘录", migratedList.single().snippet)

                assertEquals(8888L, roomDb.bookDao().getProgress(2L)?.completedAt)
                assertNull(roomDb.bookDao().getProgress(3L)?.completedAt)

                roomDb.bookmarkDao().upsertBookmark(
                    BookmarkEntity(
                        bookmarkUuid = "note-pinned",
                        bookId = 1L,
                        chapterIndex = 1,
                        charOffset = 200,
                        chapterTitle = "第二章",
                        title = "重要批注",
                        content = "章评内容",
                        pinnedAt = 3000L,
                        createdAt = 2000L,
                        updatedAt = 3000L
                    )
                )
                roomDb.bookmarkDao().upsertBookmark(
                    BookmarkEntity(
                        bookmarkUuid = "fn-1",
                        bookId = 1L,
                        chapterIndex = 0,
                        charOffset = 10,
                        endCharOffset = 14,
                        quote = "词句",
                        content = "自定义弹注",
                        createdAt = 2100L,
                        updatedAt = 2100L
                    )
                )
                roomDb.nativeFootnotePatchDao().upsertPatch(
                    NativeFootnotePatchEntity(
                        patchUuid = "patch-1",
                        bookId = 1L,
                        chapterIndex = 0,
                        nativeKey = "href:#fn1",
                        nativeAnchorId = "fn1",
                        op = NativeFootnotePatchOp.OVERRIDE,
                        content = "修订原注",
                        createdAt = 2200L,
                        updatedAt = 2200L
                    )
                )

                val ordered = roomDb.bookmarkDao().getActiveBookmarksForBookSnapshot(1L)
                assertEquals(listOf("note-pinned", "fn-1", "legacy-bm-1"), ordered.map { it.bookmarkUuid })
                assertEquals(1, roomDb.nativeFootnotePatchDao().getActivePatchCountForBook(1L))

                val bookRow = roomDb.bookDao().getBookByUuid("uuid-notes")!!
                assertNull(bookRow.book.coverColorJson)
                val coverHash = "0011223344556677"
                val profile = CoverColorProfile(
                    version = CoverColorProfile.CURRENT_VERSION,
                    coverHash = coverHash,
                    isThemeChromatic = true,
                    themePrimaryArgb = 0xFF2E6B47.toInt(),
                    themeTertiaryArgb = null,
                    roamHueDegrees = 144f,
                    roamSaturation = 0.40f,
                    roamLightness = 0.30f,
                )
                assertEquals(
                    1,
                    roomDb.bookDao().updateCoverColorIfHashMatches(
                        id = bookRow.book.id,
                        coverHash = coverHash,
                        coverColorJson = profile.encode(),
                    )
                )
                assertEquals(
                    profile,
                    roomDb.bookDao().getBookByUuid("uuid-notes")!!.toDomain().validCoverColorProfile()
                )

                roomDb.bookDao().deleteBooks(listOf(1L))
                assertEquals(0, roomDb.bookmarkDao().getActiveBookmarkCountForBook(1L))
                assertEquals(0, roomDb.nativeFootnotePatchDao().getActivePatchCountForBook(1L))
            }
        } finally {
            roomDb.close()
        }
    }
}
