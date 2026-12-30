package com.dollchestra.aperire.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.dollchestra.aperire.domain.book.CoverColorProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppDatabaseCoverColorMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrate8To9_preservesBooksAndPersistsCoverColorJson() {
        val dbName = "migration-v8-v9.db"
        val coverHash = "0011223344556677"
        helper.createDatabase(dbName, 8).apply {
            execSQL(
                """
                INSERT INTO books (
                    id, bookUuid, shelfState, shelfStateUpdatedAt, title,
                    coverPath, coverHash, coverUpdatedAt, coverProbeState,
                    wordCount, totalChapters, metadataUpdatedAt, createdAt, lastReadAt
                ) VALUES (
                    1, 'uuid-v8', 'ON_SHELF', 1000, 'V8 测试书',
                    'covers/$coverHash.webp', '$coverHash', 2000, 'READY',
                    12000, 10, 1000, 1000, 3000
                )
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(dbName, 9, true)
        migrated.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val roomDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val bookRow = roomDb.bookDao().getBookByUuid("uuid-v8")
                assertNotNull(bookRow)
                assertNull(bookRow!!.book.coverColorJson)
                assertNull(bookRow.toDomain().coverColorProfile)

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
                val updated = roomDb.bookDao().updateCoverColorIfHashMatches(
                    id = bookRow.book.id,
                    coverHash = coverHash,
                    coverColorJson = profile.encode(),
                )
                assertEquals(1, updated)
                assertEquals(profile, roomDb.bookDao().getBookByUuid("uuid-v8")!!.toDomain().validCoverColorProfile())
            }
        } finally {
            roomDb.close()
        }
    }
}
