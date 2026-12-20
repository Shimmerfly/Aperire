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
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.extension.WorkSerialStatus
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    version = 5,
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

        /**
         * v4 → v5 无损迁移：将旧版解析器按多小节锚点拆分为多条逻辑章的同文件 EPUB 章节合并回单条物理章，
         * 并同步重映射 `books.totalChapters`、`book_manifests`（目录树与插图去重）、`reading_progress`、
         * `bookmarks` 与 `reading_history`，保留用户精确阅读位置。
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                consolidateSplitSpineChapters(db)
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_3_4, MIGRATION_4_5)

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

private val migrationJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private data class MigrationChapterRow(
    val index: Int,
    val title: String,
    val startByteOffset: Long,
    val byteLength: Long,
    val resourcePath: String?,
    val charCount: Long,
    val anchorId: String?,
    val remoteChapterId: String?,
)

private data class MigrationBookmarkRow(
    val id: Long,
    val bookmarkUuid: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val chapterTitle: String?,
    val title: String,
    val snippet: String,
    val createdAt: Long,
)

private data class ConsolidatedBookChapters(
    val chapters: List<MigrationChapterRow>,
    val oldToNewIndex: Map<Int, Int>,
    val oldIndexToAnchor: Map<Int, String?>,
)

private fun consolidateSplitSpineChapters(db: SupportSQLiteDatabase) {
    val bookIds = ArrayList<Long>()
    db.query("SELECT DISTINCT `bookId` FROM `chapters` WHERE `resourcePath` IS NOT NULL AND `resourcePath` != ''")
        .use { cursor ->
            while (cursor.moveToNext()) {
                bookIds.add(cursor.getLong(0))
            }
        }
    for (bookId in bookIds) {
        val rows = loadChaptersForMigration(db, bookId)
        val consolidated = buildConsolidatedChapters(rows) ?: continue
        applyConsolidatedBook(db, bookId, consolidated)
    }
}

private fun loadChaptersForMigration(db: SupportSQLiteDatabase, bookId: Long): List<MigrationChapterRow> {
    val rows = ArrayList<MigrationChapterRow>()
    db.query(
        """
        SELECT `index`, `title`, `startByteOffset`, `byteLength`,
               `resourcePath`, `charCount`, `anchorId`, `remoteChapterId`
        FROM `chapters`
        WHERE `bookId` = ?
        ORDER BY `index` ASC
        """.trimIndent(),
        arrayOf(bookId)
    ).use { cursor ->
        while (cursor.moveToNext()) {
            rows.add(
                MigrationChapterRow(
                    index = cursor.getInt(0),
                    title = cursor.getString(1),
                    startByteOffset = cursor.getLong(2),
                    byteLength = cursor.getLong(3),
                    resourcePath = if (cursor.isNull(4)) null else cursor.getString(4),
                    charCount = cursor.getLong(5),
                    anchorId = if (cursor.isNull(6)) null else cursor.getString(6),
                    remoteChapterId = if (cursor.isNull(7)) null else cursor.getString(7),
                )
            )
        }
    }
    return rows
}

private fun normalizedSingleFileKey(row: MigrationChapterRow): String? {
    val raw = row.resourcePath?.trim()
    if (raw.isNullOrEmpty() || raw.contains('|') || !row.remoteChapterId.isNullOrBlank()) return null
    val base = ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(raw.substringBefore('#'))).lowercase()
    return base.ifEmpty { null }
}

private fun buildConsolidatedChapters(rows: List<MigrationChapterRow>): ConsolidatedBookChapters? {
    if (rows.size < 2) return null
    val groups = ArrayList<List<MigrationChapterRow>>(rows.size)
    var i = 0
    var hasMergedGroup = false
    while (i < rows.size) {
        val key = normalizedSingleFileKey(rows[i])
        if (key == null) {
            groups.add(listOf(rows[i]))
            i++
            continue
        }
        var end = i + 1
        while (end < rows.size && normalizedSingleFileKey(rows[end]) == key) {
            end++
        }
        if (end - i > 1) hasMergedGroup = true
        groups.add(rows.subList(i, end))
        i = end
    }
    if (!hasMergedGroup) return null

    val newChapters = ArrayList<MigrationChapterRow>(groups.size)
    val oldToNew = HashMap<Int, Int>(rows.size)
    val oldAnchors = HashMap<Int, String?>(rows.size)
    groups.forEachIndexed { newIdx, group ->
        if (group.size == 1) {
            val single = group[0]
            oldToNew[single.index] = newIdx
            oldAnchors[single.index] = extractRowAnchor(single)
            newChapters.add(single.copy(index = newIdx))
        } else {
            val primary = group.firstOrNull { extractRowAnchor(it) == null } ?: group.first()
            val basePath = primary.resourcePath?.substringBefore('#')
            newChapters.add(
                MigrationChapterRow(
                    index = newIdx,
                    title = primary.title,
                    startByteOffset = group.first().startByteOffset,
                    byteLength = group.sumOf { it.byteLength },
                    resourcePath = basePath,
                    charCount = group.sumOf { it.charCount },
                    anchorId = null,
                    remoteChapterId = null,
                )
            )
            for (member in group) {
                oldToNew[member.index] = newIdx
                oldAnchors[member.index] = extractRowAnchor(member)
            }
        }
    }
    return ConsolidatedBookChapters(newChapters, oldToNew, oldAnchors)
}

private fun extractRowAnchor(row: MigrationChapterRow): String? =
    row.anchorId?.takeIf { it.isNotBlank() }
        ?: row.resourcePath?.substringAfter('#', "")?.takeIf { it.isNotBlank() }

private fun applyConsolidatedBook(
    db: SupportSQLiteDatabase,
    bookId: Long,
    consolidated: ConsolidatedBookChapters,
) {
    val maxIdx = (consolidated.chapters.size - 1).coerceAtLeast(0)
    fun remap(oldIdx: Int): Int = consolidated.oldToNewIndex[oldIdx] ?: oldIdx.coerceIn(0, maxIdx)

    db.execSQL("DELETE FROM `chapters` WHERE `bookId` = ?", arrayOf(bookId))
    for (ch in consolidated.chapters) {
        db.execSQL(
            """
            INSERT INTO `chapters` (
                `bookId`, `index`, `title`, `startByteOffset`, `byteLength`,
                `resourcePath`, `charCount`, `anchorId`, `remoteChapterId`
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                bookId, ch.index, ch.title, ch.startByteOffset, ch.byteLength,
                ch.resourcePath, ch.charCount, ch.anchorId, ch.remoteChapterId
            )
        )
    }
    db.execSQL(
        "UPDATE `books` SET `totalChapters` = ? WHERE `id` = ?",
        arrayOf<Any?>(consolidated.chapters.size, bookId)
    )

    remapManifestForMigration(db, bookId, consolidated, ::remap)
    remapProgressForMigration(db, bookId, ::remap)
    remapBookmarksForMigration(db, bookId, ::remap)
    remapHistoryForMigration(db, bookId, ::remap)
}

private fun remapManifestForMigration(
    db: SupportSQLiteDatabase,
    bookId: Long,
    consolidated: ConsolidatedBookChapters,
    remap: (Int) -> Int,
) {
    var rawToc: String? = null
    var rawIllustrations: String? = null
    var hasRow = false
    db.query(
        "SELECT `tocJson`, `illustrationsJson` FROM `book_manifests` WHERE `bookId` = ?",
        arrayOf(bookId)
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            hasRow = true
            rawToc = if (cursor.isNull(0)) null else cursor.getString(0)
            rawIllustrations = if (cursor.isNull(1)) null else cursor.getString(1)
        }
    }
    if (!hasRow) return

    val updatedToc = rawToc?.takeIf { it.isNotBlank() }?.let { json ->
        runCatching {
            val nodes = migrationJson.decodeFromString<List<TocNode>>(json)
            migrationJson.encodeToString(remapTocNodes(nodes, consolidated.oldIndexToAnchor, remap))
        }.getOrDefault(json)
    } ?: rawToc

    val updatedIllustrations = rawIllustrations?.takeIf { it.isNotBlank() }?.let { json ->
        runCatching {
            val items = migrationJson.decodeFromString<List<BookIllustration>>(json)
            val seen = HashSet<Pair<Int, String>>(items.size)
            val titleByIndex = consolidated.chapters.associate { it.index to it.title }
            val remapped = items.mapNotNull { item ->
                val newIdx = remap(item.chapterIndex)
                val dedupKey = newIdx to ReaderPathMath.normalizePath(item.path).lowercase()
                if (!seen.add(dedupKey)) return@mapNotNull null
                item.copy(
                    chapterIndex = newIdx,
                    chapterTitle = titleByIndex[newIdx] ?: item.chapterTitle
                )
            }
            migrationJson.encodeToString(remapped)
        }.getOrDefault(json)
    } ?: rawIllustrations

    db.execSQL(
        "UPDATE `book_manifests` SET `tocJson` = ?, `illustrationsJson` = ? WHERE `bookId` = ?",
        arrayOf<Any?>(updatedToc, updatedIllustrations, bookId)
    )
}

private fun remapTocNodes(
    nodes: List<TocNode>,
    oldAnchors: Map<Int, String?>,
    remap: (Int) -> Int,
): List<TocNode> = nodes.map { node ->
    val oldIdx = node.targetChapterIndex
    val newIdx = oldIdx?.let(remap)
    val anchor = node.targetAnchor?.takeIf { it.isNotBlank() } ?: oldIdx?.let { oldAnchors[it] }
    node.copy(
        targetChapterIndex = newIdx,
        targetAnchor = anchor,
        children = if (node.children.isEmpty()) emptyList() else remapTocNodes(node.children, oldAnchors, remap)
    )
}

private fun remapProgressForMigration(
    db: SupportSQLiteDatabase,
    bookId: Long,
    remap: (Int) -> Int,
) {
    var resumeIdx: Int? = null
    var readIdx: Int? = null
    db.query(
        "SELECT `resumeChapterIndex`, `readChapterIndex` FROM `reading_progress` WHERE `bookId` = ?",
        arrayOf(bookId)
    ).use { cursor ->
        if (cursor.moveToFirst()) {
            resumeIdx = cursor.getInt(0)
            readIdx = cursor.getInt(1)
        }
    }
    if (resumeIdx != null && readIdx != null) {
        db.execSQL(
            "UPDATE `reading_progress` SET `resumeChapterIndex` = ?, `readChapterIndex` = ? WHERE `bookId` = ?",
            arrayOf<Any?>(remap(resumeIdx!!), remap(readIdx!!), bookId)
        )
    }
}

private fun remapBookmarksForMigration(
    db: SupportSQLiteDatabase,
    bookId: Long,
    remap: (Int) -> Int,
) {
    val existing = ArrayList<MigrationBookmarkRow>()
    db.query(
        """
        SELECT `id`, `bookmarkUuid`, `chapterIndex`, `charOffset`,
               `chapterTitle`, `title`, `snippet`, `createdAt`
        FROM `bookmarks`
        WHERE `bookId` = ?
        ORDER BY `id` ASC
        """.trimIndent(),
        arrayOf(bookId)
    ).use { cursor ->
        while (cursor.moveToNext()) {
            existing.add(
                MigrationBookmarkRow(
                    id = cursor.getLong(0),
                    bookmarkUuid = cursor.getString(1),
                    chapterIndex = cursor.getInt(2),
                    charOffset = cursor.getInt(3),
                    chapterTitle = if (cursor.isNull(4)) null else cursor.getString(4),
                    title = cursor.getString(5),
                    snippet = cursor.getString(6),
                    createdAt = cursor.getLong(7),
                )
            )
        }
    }
    if (existing.isEmpty()) return

    val seenKeys = HashSet<Pair<Int, Int>>(existing.size)
    val remapped = existing.mapNotNull { row ->
        val newIdx = remap(row.chapterIndex)
        if (!seenKeys.add(newIdx to row.charOffset)) return@mapNotNull null
        row.copy(chapterIndex = newIdx)
    }
    db.execSQL("DELETE FROM `bookmarks` WHERE `bookId` = ?", arrayOf(bookId))
    for (row in remapped) {
        db.execSQL(
            """
            INSERT INTO `bookmarks` (
                `id`, `bookmarkUuid`, `bookId`, `chapterIndex`, `charOffset`,
                `chapterTitle`, `title`, `snippet`, `createdAt`
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(
                row.id, row.bookmarkUuid, bookId, row.chapterIndex, row.charOffset,
                row.chapterTitle, row.title, row.snippet, row.createdAt
            )
        )
    }
}

private fun remapHistoryForMigration(
    db: SupportSQLiteDatabase,
    bookId: Long,
    remap: (Int) -> Int,
) {
    val updates = ArrayList<Triple<Long, Int, Int>>()
    db.query(
        "SELECT `startedAt`, `startChapterIndex`, `endChapterIndex` FROM `reading_history` WHERE `bookId` = ?",
        arrayOf(bookId)
    ).use { cursor ->
        while (cursor.moveToNext()) {
            val startedAt = cursor.getLong(0)
            val startIdx = cursor.getInt(1)
            val endIdx = cursor.getInt(2)
            val newStart = remap(startIdx)
            val newEnd = remap(endIdx)
            if (newStart != startIdx || newEnd != endIdx) {
                updates.add(Triple(startedAt, newStart, newEnd))
            }
        }
    }
    for ((startedAt, newStart, newEnd) in updates) {
        db.execSQL(
            "UPDATE `reading_history` SET `startChapterIndex` = ?, `endChapterIndex` = ? WHERE `bookId` = ? AND `startedAt` = ?",
            arrayOf<Any?>(newStart, newEnd, bookId, startedAt)
        )
    }
}
