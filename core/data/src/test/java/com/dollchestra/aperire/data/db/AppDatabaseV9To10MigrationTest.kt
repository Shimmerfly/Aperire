package com.dollchestra.aperire.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppDatabaseV9To10MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrate9To10_addsCompletedAt_andBackfillsFromHistoryOrUpdatedAt() {
        val dbName = "migration_v9_v10_${UUID.randomUUID()}.db"
        helper.createDatabase(dbName, 9).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverUpdatedAt, coverProbeState, wordCount, totalChapters,
                    metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES
                    (1, 'uuid-history-finished', 'ON_SHELF', 1000, '历史完读书', 0, 'UNPROBED', 1000, 5, 1000, 1000, 9000),
                    (2, 'uuid-manual-finished', 'ON_SHELF', 1000, '手动完读书', 0, 'UNPROBED', 1000, 5, 1000, 1000, 0),
                    (3, 'uuid-reading', 'ON_SHELF', 1000, '在读书', 0, 'UNPROBED', 1000, 5, 1000, 1000, 5000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_progress (
                    bookId, resumeChapterIndex, resumeCharOffset, resumeChapterProgress, resumeProgressPercent,
                    readChapterIndex, readCharOffset, readChapterProgress, readProgressPercent, updatedAt
                ) VALUES
                    (1, 4, 100, 1.0, 1.0, 4, 100, 1.0, 1.0, 9500),
                    (2, 4, 100, 1.0, 1.0, 4, 100, 1.0, 1.0, 7777),
                    (3, 2, 50, 0.5, 0.4, 2, 50, 0.5, 0.4, 5000)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO reading_history (
                    bookId, startedAt, endedAt, startChapterIndex, endChapterIndex
                ) VALUES
                    (1, 3000, 6000, 0, 2),
                    (1, 7000, 8888, 2, 4)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 10, true, AppDatabase.MIGRATION_9_10)
        migrated.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals(8888L, roomDb.bookDao().getProgress(1L)?.completedAt)
                assertEquals(7777L, roomDb.bookDao().getProgress(2L)?.completedAt)
                assertNull(roomDb.bookDao().getProgress(3L)?.completedAt)
            }
        } finally {
            roomDb.close()
        }
    }
}
