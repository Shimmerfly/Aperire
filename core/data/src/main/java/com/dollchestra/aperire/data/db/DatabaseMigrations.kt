package com.dollchestra.aperire.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD

internal object DatabaseMigrations {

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

    /**
     * v4 → v5 无损迁移：合并旧版按多锚点拆分的同文件 EPUB 章节并重映射关联表。
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            consolidateSplitSpineChapters(db)
        }
    }

    /**
     * v5 → v6 无损迁移：
     * 1. 将 `books` 表 17 个非索引出版与排版元数据列收口至紧凑 `metadataJson` 列（表宽 35 → 19）；
     * 2. 移除零查询引用的 `book_sources(originType)` 死索引；
     * 3. 将 `reading_history(bookId, endedAt)` 升级为覆盖排序索引 `(bookId, endedAt, startedAt)`。
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val packedMetadataById = HashMap<Long, String?>()
            db.query(
                """
                SELECT `id`, `originalTitle`, `titleSort`, `authorSort`, `subtitle`,
                       `illustrator`, `translator`, `publisher`, `publishDate`, `extent`,
                       `publicationType`, `sourceUrl`, `isbn`, `language`, `subjects`,
                       `rights`, `pageProgressionDirection`, `primaryWritingMode`
                FROM `books`
                """.trimIndent()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val bookId = cursor.getLong(0)
                    val payload = BookMetadataPayload(
                        originalTitle = cursor.getNullableString(1),
                        titleSort = cursor.getNullableString(2),
                        authorSort = cursor.getNullableString(3),
                        subtitle = cursor.getNullableString(4),
                        illustrator = cursor.getNullableString(5),
                        translator = cursor.getNullableString(6),
                        publisher = cursor.getNullableString(7),
                        publishDate = cursor.getNullableString(8),
                        extent = cursor.getNullableString(9),
                        publicationType = cursor.getNullableString(10),
                        sourceUrl = cursor.getNullableString(11),
                        isbn = cursor.getNullableString(12),
                        language = cursor.getNullableString(13),
                        subjects = cursor.getNullableString(14),
                        rights = cursor.getNullableString(15),
                        pageProgressionDirection = cursor.getNullableString(16),
                        primaryWritingMode = cursor.getNullableString(17),
                    )
                    packedMetadataById[bookId] = payload.encodeOrNull()
                }
            }

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `_new_books` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `bookUuid` TEXT NOT NULL,
                    `shelfState` TEXT NOT NULL,
                    `shelfStateUpdatedAt` INTEGER NOT NULL,
                    `title` TEXT NOT NULL,
                    `author` TEXT,
                    `description` TEXT,
                    `series` TEXT,
                    `seriesPosition` REAL,
                    `coverPath` TEXT,
                    `coverHash` TEXT,
                    `coverUpdatedAt` INTEGER NOT NULL,
                    `coverProbeState` TEXT NOT NULL,
                    `wordCount` INTEGER NOT NULL,
                    `totalChapters` INTEGER NOT NULL,
                    `metadataJson` TEXT,
                    `metadataUpdatedAt` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `lastReadAt` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `_new_books` (
                    `id`, `bookUuid`, `shelfState`, `shelfStateUpdatedAt`,
                    `title`, `author`, `description`, `series`, `seriesPosition`,
                    `coverPath`, `coverHash`, `coverUpdatedAt`, `coverProbeState`,
                    `wordCount`, `totalChapters`, `metadataJson`,
                    `metadataUpdatedAt`, `createdAt`, `lastReadAt`
                )
                SELECT `id`, `bookUuid`, `shelfState`, `shelfStateUpdatedAt`,
                       `title`, `author`, `description`, `series`, `seriesPosition`,
                       `coverPath`, `coverHash`, `coverUpdatedAt`, `coverProbeState`,
                       `wordCount`, `totalChapters`, NULL,
                       `metadataUpdatedAt`, `createdAt`, `lastReadAt`
                FROM `books`
                """.trimIndent()
            )
            for ((bookId, metadataJson) in packedMetadataById) {
                if (metadataJson != null) {
                    db.execSQL(
                        "UPDATE `_new_books` SET `metadataJson` = ? WHERE `id` = ?",
                        arrayOf<Any>(metadataJson, bookId)
                    )
                }
            }

            db.execSQL("DROP TABLE `books`")
            db.execSQL("ALTER TABLE `_new_books` RENAME TO `books`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_books_bookUuid` ON `books` (`bookUuid`)")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_books_shelfState_lastReadAt` ON `books` (`shelfState`, `lastReadAt`)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_lastReadAt` ON `books` (`lastReadAt`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_coverHash` ON `books` (`coverHash`)")

            db.execSQL("DROP INDEX IF EXISTS `index_book_sources_originType`")
            db.execSQL("DROP INDEX IF EXISTS `index_reading_history_bookId_endedAt`")
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_reading_history_bookId_endedAt_startedAt`
                ON `reading_history` (`bookId`, `endedAt`, `startedAt`)
                """.trimIndent()
            )
        }
    }

    /**
     * v7 → v8 无损迁移：
     * 1. 将 `bookmarks` 表扩展为统一书签模型（承载纯书签、页笔记、划词弹注、置顶与软删除墓碑），
     *    移除旧 `(bookId, chapterIndex, charOffset)` 硬唯一约束以支持同页多条笔记/弹注；
     * 2. 新增 `native_footnote_patches` 表，独立保存原书 EPUB 弹注的覆写/隐藏补丁；
     * 3. `books` 新增 `coverColorJson` 列，`reading_progress` 新增 `completedAt` 列并按历史会话或更新时间回填完读时间。
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `coverColorJson` TEXT")
            db.execSQL("ALTER TABLE `reading_progress` ADD COLUMN `completedAt` INTEGER")
            db.execSQL(
                """
                UPDATE `reading_progress`
                SET `completedAt` = COALESCE(
                    (SELECT MAX(`endedAt`) FROM `reading_history` WHERE `reading_history`.`bookId` = `reading_progress`.`bookId`),
                    NULLIF(`updatedAt`, 0)
                )
                WHERE `readProgressPercent` >= $COMPLETED_PROGRESS_THRESHOLD AND `completedAt` IS NULL
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `_new_bookmarks` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `bookmarkUuid` TEXT NOT NULL,
                    `bookId` INTEGER NOT NULL,
                    `chapterIndex` INTEGER NOT NULL,
                    `charOffset` INTEGER NOT NULL,
                    `endCharOffset` INTEGER,
                    `chapterTitle` TEXT,
                    `title` TEXT NOT NULL,
                    `snippet` TEXT NOT NULL,
                    `quote` TEXT NOT NULL,
                    `textPrefix` TEXT NOT NULL,
                    `textSuffix` TEXT NOT NULL,
                    `isCrossBlock` INTEGER NOT NULL,
                    `content` TEXT NOT NULL,
                    `pinnedAt` INTEGER,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `deletedAt` INTEGER,
                    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `_new_bookmarks` (
                    `id`, `bookmarkUuid`, `bookId`, `chapterIndex`, `charOffset`,
                    `endCharOffset`, `chapterTitle`, `title`, `snippet`,
                    `quote`, `textPrefix`, `textSuffix`, `isCrossBlock`, `content`,
                    `pinnedAt`, `createdAt`, `updatedAt`, `deletedAt`
                )
                SELECT `id`, `bookmarkUuid`, `bookId`, `chapterIndex`, `charOffset`,
                       NULL, `chapterTitle`, `title`, `snippet`,
                       '', '', '', 0, '',
                       NULL, `createdAt`, `createdAt`, NULL
                FROM `bookmarks`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `bookmarks`")
            db.execSQL("ALTER TABLE `_new_bookmarks` RENAME TO `bookmarks`")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_bookmarks_bookmarkUuid` ON `bookmarks` (`bookmarkUuid`)"
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_bookmarks_bookId_deletedAt_pinnedAt_chapterIndex_charOffset`
                ON `bookmarks` (`bookId`, `deletedAt`, `pinnedAt`, `chapterIndex`, `charOffset`)
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `native_footnote_patches` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `patchUuid` TEXT NOT NULL,
                    `bookId` INTEGER NOT NULL,
                    `chapterIndex` INTEGER NOT NULL,
                    `nativeKey` TEXT NOT NULL,
                    `nativeAnchorId` TEXT,
                    `op` TEXT NOT NULL,
                    `content` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `deletedAt` INTEGER,
                    FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_native_footnote_patches_patchUuid` ON `native_footnote_patches` (`patchUuid`)"
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_native_footnote_patches_bookId_chapterIndex_deletedAt`
                ON `native_footnote_patches` (`bookId`, `chapterIndex`, `deletedAt`)
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE INDEX IF NOT EXISTS `index_native_footnote_patches_bookId_chapterIndex_nativeKey`
                ON `native_footnote_patches` (`bookId`, `chapterIndex`, `nativeKey`)
                """.trimIndent()
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_7_8)

    private fun android.database.Cursor.getNullableString(columnIndex: Int): String? =
        if (isNull(columnIndex)) null else getString(columnIndex)
}
