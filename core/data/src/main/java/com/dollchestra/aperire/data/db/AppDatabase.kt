package com.dollchestra.aperire.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dollchestra.aperire.domain.extension.WorkSerialStatus

internal class AppDatabaseConverters {
    @TypeConverter
    fun fromWorkSerialStatus(value: WorkSerialStatus): String = value.name

    @TypeConverter
    fun toWorkSerialStatus(raw: String): WorkSerialStatus =
        runCatching { WorkSerialStatus.valueOf(raw) }.getOrDefault(WorkSerialStatus.Unknown)
}

@Database(
    entities = [
        BookEntity::class,
        BookSourceEntity::class,
        BookFingerprintEntity::class,
        BookTombstoneEntity::class,
        BookManifestEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        ReadingHistoryEntity::class,
        CategoryEntity::class,
        BookCategoryCrossRef::class,
        BookshelfStateEntity::class,
        BookmarkEntity::class,
        RemoteBookBindingEntity::class,
        RemoteChapterCacheEntity::class
    ],
    version = 4,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3)
    ],
    exportSchema = true
)
@TypeConverters(AppDatabaseConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao
    abstract fun categoryDao(): CategoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun readingHistoryDao(): ReadingHistoryDao
    abstract fun remoteBookDao(): RemoteBookDao

    companion object {
        private const val DATABASE_NAME = "aperire.db"

        /**
         * v3 → v4 无损迁移：
         * 1. 净化无对应书目的孤儿远程记录，并重建两张远程表以挂接 `books(bookUuid)` 的 CASCADE 外键；
         * 2. 用复合索引 `books(shelfState, lastReadAt)` 替代单列 `books(shelfState)`；
         * 3. 为 `reading_history` 新增全局时间轴复合索引 `(endedAt, startedAt)`。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "DELETE FROM `remote_chapter_cache` WHERE `bookUuid` NOT IN (SELECT `bookUuid` FROM `books`)"
                )
                db.execSQL(
                    "DELETE FROM `remote_book_bindings` WHERE `bookUuid` NOT IN (SELECT `bookUuid` FROM `books`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `_new_remote_book_bindings` (
                        `bookUuid` TEXT NOT NULL,
                        `extensionId` TEXT NOT NULL,
                        `remoteWorkId` TEXT NOT NULL,
                        `remoteUrl` TEXT NOT NULL,
                        `authorId` TEXT,
                        `workStatus` TEXT NOT NULL,
                        `remoteUpdatedAt` TEXT,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `latestKnownChapterCount` INTEGER NOT NULL,
                        `hasUnreadRemoteUpdate` INTEGER NOT NULL,
                        PRIMARY KEY(`bookUuid`),
                        FOREIGN KEY(`bookUuid`) REFERENCES `books`(`bookUuid`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `_new_remote_book_bindings` (
                        `bookUuid`, `extensionId`, `remoteWorkId`, `remoteUrl`, `authorId`,
                        `workStatus`, `remoteUpdatedAt`, `lastSyncedAt`, `latestKnownChapterCount`, `hasUnreadRemoteUpdate`
                    )
                    SELECT `bookUuid`, `extensionId`, `remoteWorkId`, `remoteUrl`, `authorId`,
                           `workStatus`, `remoteUpdatedAt`, `lastSyncedAt`, `latestKnownChapterCount`, `hasUnreadRemoteUpdate`
                    FROM `remote_book_bindings`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `remote_book_bindings`")
                db.execSQL("ALTER TABLE `_new_remote_book_bindings` RENAME TO `remote_book_bindings`")
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_remote_book_bindings_extensionId_remoteWorkId`
                    ON `remote_book_bindings` (`extensionId`, `remoteWorkId`)
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `_new_remote_chapter_cache` (
                        `bookUuid` TEXT NOT NULL,
                        `chapterId` TEXT NOT NULL,
                        `orderIndex` INTEGER NOT NULL,
                        `groupId` TEXT,
                        `groupTitle` TEXT,
                        `title` TEXT NOT NULL,
                        `remoteUpdatedAt` TEXT,
                        `localFileName` TEXT NOT NULL,
                        `contentHash` TEXT NOT NULL,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`bookUuid`, `chapterId`),
                        FOREIGN KEY(`bookUuid`) REFERENCES `books`(`bookUuid`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `_new_remote_chapter_cache` (
                        `bookUuid`, `chapterId`, `orderIndex`, `groupId`, `groupTitle`,
                        `title`, `remoteUpdatedAt`, `localFileName`, `contentHash`, `fetchedAt`
                    )
                    SELECT `bookUuid`, `chapterId`, `orderIndex`, `groupId`, `groupTitle`,
                           `title`, `remoteUpdatedAt`, `localFileName`, `contentHash`, `fetchedAt`
                    FROM `remote_chapter_cache`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `remote_chapter_cache`")
                db.execSQL("ALTER TABLE `_new_remote_chapter_cache` RENAME TO `remote_chapter_cache`")
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_remote_chapter_cache_bookUuid_orderIndex`
                    ON `remote_chapter_cache` (`bookUuid`, `orderIndex`)
                    """.trimIndent()
                )

                db.execSQL("DROP INDEX IF EXISTS `index_books_shelfState`")
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_books_shelfState_lastReadAt`
                    ON `books` (`shelfState`, `lastReadAt`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_reading_history_endedAt_startedAt`
                    ON `reading_history` (`endedAt`, `startedAt`)
                    """.trimIndent()
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_3_4)

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
