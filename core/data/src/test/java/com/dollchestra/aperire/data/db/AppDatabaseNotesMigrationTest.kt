package com.dollchestra.aperire.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppDatabaseNotesMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrate7To8_preservesLegacyBookmarks_enablesUnifiedAnnotationsAndNativePatches_andCascadesDelete() {
        val dbName = "migration_v7_v8_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 7).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    1, 'uuid-notes', 'ON_SHELF', 1000, '笔记测试书',
                    0, 'UNPROBED', 1000, 3, 1000, 1000, 5000
                )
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

                // 同章同偏移下可与旧书签共存页笔记与划词弹注，且置顶项排最前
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

                roomDb.bookDao().deleteBooks(listOf(1L))
                assertEquals(0, roomDb.bookmarkDao().getActiveBookmarkCountForBook(1L))
                assertEquals(0, roomDb.nativeFootnotePatchDao().getActivePatchCountForBook(1L))
            }
        } finally {
            roomDb.close()
        }
    }
}
