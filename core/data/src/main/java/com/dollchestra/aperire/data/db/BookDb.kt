package com.dollchestra.aperire.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFingerprint
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.BookTombstone
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverColorProfile
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["bookUuid"], unique = true),
        Index(value = ["shelfState", "lastReadAt"]),
        Index(value = ["lastReadAt"]),
        Index(value = ["coverHash"])
    ]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookUuid: String,
    val shelfState: ShelfState = ShelfState.ON_SHELF,
    val shelfStateUpdatedAt: Long = 0L,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val coverPath: String? = null,
    val coverHash: String? = null,
    val coverUpdatedAt: Long = 0L,
    val coverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
    val coverColorJson: String? = null,
    val wordCount: Long = 0L,
    val totalChapters: Int = 0,
    val metadataJson: String? = null,
    val metadataUpdatedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L
) {
    fun metadata(): BookMetadataPayload = BookMetadataPayload.decode(metadataJson)

    fun toDomain(
        source: BookSourceEntity? = null,
        manifest: BookManifestEntity? = null
    ): Book {
        val meta = metadata()
        val resolvedAuthors = meta.authors
            ?.let(BookMetadataSanitizer::normalizeNameList)
            ?.takeIf { it.isNotEmpty() }
            ?: BookMetadataSanitizer.splitCreators(author)
        val resolvedIllustrators = meta.illustrators
            ?.let(BookMetadataSanitizer::normalizeNameList)
            ?.takeIf { it.isNotEmpty() }
            ?: BookMetadataSanitizer.splitCreators(meta.illustrator)
        val resolvedTranslators = meta.translators
            ?.let(BookMetadataSanitizer::normalizeNameList)
            ?.takeIf { it.isNotEmpty() }
            ?: BookMetadataSanitizer.splitCreators(meta.translator)
        val resolvedSubjects = meta.subjectList
            ?.let(BookMetadataSanitizer::normalizeNameList)
            ?.takeIf { it.isNotEmpty() }
            ?: BookMetadataSanitizer.splitSubjects(meta.subjects)
        return Book(
            id = id,
            bookUuid = bookUuid,
            shelfState = shelfState,
            shelfStateUpdatedAt = shelfStateUpdatedAt,
            title = title,
            author = BookMetadataSanitizer.joinCreators(resolvedAuthors) ?: author,
            authors = resolvedAuthors,
            description = description,
            series = series,
            seriesPosition = seriesPosition,
            coverPath = coverPath,
            coverHash = coverHash,
            coverUpdatedAt = coverUpdatedAt,
            coverProbeState = coverProbeState,
            coverColorProfile = CoverColorProfile.decode(coverColorJson),
            wordCount = wordCount,
            totalChapters = totalChapters,
            originalTitle = meta.originalTitle,
            titleSort = meta.titleSort,
            authorSort = meta.authorSort,
            subtitle = meta.subtitle,
            illustrator = BookMetadataSanitizer.joinCreators(resolvedIllustrators) ?: meta.illustrator,
            illustrators = resolvedIllustrators,
            translator = BookMetadataSanitizer.joinCreators(resolvedTranslators) ?: meta.translator,
            translators = resolvedTranslators,
            extraCreators = meta.extraCreators.orEmpty(),
            publisher = meta.publisher,
            publishDate = meta.publishDate,
            extent = meta.extent,
            publicationType = meta.publicationType,
            sourceUrl = meta.sourceUrl,
            isbn = meta.isbn,
            language = meta.language,
            subjects = BookMetadataSanitizer.joinSubjects(resolvedSubjects) ?: meta.subjects,
            subjectList = resolvedSubjects,
            rights = meta.rights,
            pageProgressionDirection = meta.pageProgressionDirection,
            primaryWritingMode = meta.primaryWritingMode,
            editedMetadataFields = meta.editedFields.orEmpty(),
            metadataUpdatedAt = metadataUpdatedAt,
            createdAt = createdAt,
            lastReadAt = lastReadAt,
            source = source?.toDomain(),
            tocJson = manifest?.tocJson,
            illustrationsJson = manifest?.illustrationsJson
        )
    }

    companion object {
        fun fromDomain(book: Book): BookEntity = BookEntity(
            id = book.id,
            bookUuid = book.bookUuid,
            shelfState = book.shelfState,
            shelfStateUpdatedAt = book.shelfStateUpdatedAt,
            title = book.title,
            author = BookMetadataSanitizer.joinCreators(book.authors) ?: book.author,
            description = book.description,
            series = book.series,
            seriesPosition = book.seriesPosition,
            coverPath = book.coverPath,
            coverHash = book.coverHash,
            coverUpdatedAt = book.coverUpdatedAt,
            coverProbeState = book.coverProbeState,
            coverColorJson = book.coverColorProfile?.encode(),
            wordCount = book.wordCount,
            totalChapters = book.totalChapters,
            metadataJson = BookMetadataPayload.fromDomain(book).encodeOrNull(),
            metadataUpdatedAt = book.metadataUpdatedAt,
            createdAt = book.createdAt,
            lastReadAt = book.lastReadAt
        )

        fun extractManifest(book: Book): BookManifestEntity = BookManifestEntity(
            bookId = book.id,
            tocJson = book.tocJson,
            illustrationsJson = book.illustrationsJson
        )
    }
}

/**
 * 书目当前挂载的阅读源（1:0..1 可插拔附件）：承载本地文件、云盘或外部插件定位与本地缓存态。
 */
@Entity(
    tableName = "book_sources",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["originUri"]),
        Index(value = ["fileHash"]),
        Index(value = ["originalFileName", "fileSize"])
    ]
)
data class BookSourceEntity(
    @PrimaryKey
    val bookId: Long,
    val originType: BookSourceOrigin = BookSourceOrigin.LOCAL_SANDBOX,
    val originUri: String? = null,
    val originDisplayPath: String? = null,
    val originMetaJson: String? = null,
    val localFileUri: String? = null,
    val originalFileName: String = "",
    val fileHash: String? = null,
    val fileSize: Long = 0L,
    val format: String? = null,
    val charset: String = BookSource.DEFAULT_CHARSET,
    val fileLastModified: Long = 0L,
    val attachedAt: Long = 0L,
    @ColumnInfo(defaultValue = "0")
    val parserVersion: Int = 0
) {
    fun toDomain(): BookSource = BookSource(
        bookId = bookId,
        originType = originType,
        originUri = originUri,
        originDisplayPath = originDisplayPath,
        originMetaJson = originMetaJson,
        localFileUri = localFileUri,
        originalFileName = originalFileName,
        fileHash = fileHash,
        fileSize = fileSize,
        format = format,
        charset = charset,
        fileLastModified = fileLastModified,
        attachedAt = attachedAt,
        parserVersion = parserVersion
    )

    companion object {
        fun fromDomain(source: BookSource, bookId: Long = source.bookId): BookSourceEntity = BookSourceEntity(
            bookId = bookId,
            originType = source.originType,
            originUri = source.originUri,
            originDisplayPath = source.originDisplayPath,
            originMetaJson = source.originMetaJson,
            localFileUri = source.localFileUri,
            originalFileName = source.originalFileName,
            fileHash = source.fileHash,
            fileSize = source.fileSize,
            format = source.format,
            charset = source.charset,
            fileLastModified = source.fileLastModified,
            attachedAt = source.attachedAt,
            parserVersion = source.parserVersion
        )
    }
}

/**
 * 书目关联过的历史内容指纹集合，支撑释放文件/恢复备份/换版后的自动挂接与跨端去重。
 */
@Entity(
    tableName = "book_fingerprints",
    primaryKeys = ["bookId", "fileHash"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["fileHash"])
    ]
)
data class BookFingerprintEntity(
    val bookId: Long,
    val fileHash: String,
    val fileSize: Long = 0L,
    val format: String? = null,
    val recordedAt: Long = 0L
) {
    fun toDomain(): BookFingerprint = BookFingerprint(
        bookId = bookId,
        fileHash = fileHash,
        fileSize = fileSize,
        format = format,
        recordedAt = recordedAt
    )

    companion object {
        fun fromDomain(fingerprint: BookFingerprint, bookId: Long = fingerprint.bookId): BookFingerprintEntity =
            BookFingerprintEntity(
                bookId = bookId,
                fileHash = fingerprint.fileHash,
                fileSize = fingerprint.fileSize,
                format = fingerprint.format,
                recordedAt = fingerprint.recordedAt
            )
    }
}

/**
 * 彻底清除（Purge）墓碑表，防止多端云同步将已物理销毁的书目重新拉回。
 */
@Entity(
    tableName = "book_tombstones",
    indices = [Index(value = ["purgedAt"])]
)
data class BookTombstoneEntity(
    @PrimaryKey
    val bookUuid: String,
    val purgedAt: Long
) {
    fun toDomain(): BookTombstone = BookTombstone(bookUuid = bookUuid, purgedAt = purgedAt)

    companion object {
        fun fromDomain(tombstone: BookTombstone): BookTombstoneEntity =
            BookTombstoneEntity(bookUuid = tombstone.bookUuid, purgedAt = tombstone.purgedAt)
    }
}

/**
 * 图书伴生清单实体，独立隔离全书目录树与插图大文本字段以避免 SQLite CursorWindow 溢出。
 */
@Entity(
    tableName = "book_manifests",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BookManifestEntity(
    @PrimaryKey
    val bookId: Long,
    val tocJson: String? = null,
    val illustrationsJson: String? = null
)

@Entity(
    tableName = "chapters",
    primaryKeys = ["bookId", "index"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ChapterEntity(
    val bookId: Long,
    val index: Int,
    val title: String,
    val startByteOffset: Long = 0L,
    val byteLength: Long,
    val resourcePath: String? = null,
    val charCount: Long = 0L,
    val anchorId: String? = null,
    val remoteChapterId: String? = null
) {
    fun toDomain(): Chapter = Chapter(
        bookId = bookId,
        index = index,
        title = title,
        startByteOffset = startByteOffset,
        byteLength = byteLength,
        resourcePath = resourcePath,
        charCount = charCount,
        anchorId = anchorId,
        remoteChapterId = remoteChapterId
    )

    companion object {
        fun fromDomain(chapter: Chapter): ChapterEntity = ChapterEntity(
            bookId = chapter.bookId,
            index = chapter.index,
            title = chapter.title,
            startByteOffset = chapter.startByteOffset,
            byteLength = chapter.byteLength,
            resourcePath = chapter.resourcePath,
            charCount = chapter.charCount,
            anchorId = chapter.anchorId,
            remoteChapterId = chapter.remoteChapterId
        )
    }
}

@Entity(
    tableName = "reading_progress",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ReadingProgressEntity(
    @PrimaryKey
    val bookId: Long,
    val resumeChapterIndex: Int,
    val resumeCharOffset: Int,
    val resumeChapterProgress: Float = 0f,
    val resumeProgressPercent: Float,
    val readChapterIndex: Int = 0,
    val readCharOffset: Int = 0,
    val readChapterProgress: Float = 0f,
    val readProgressPercent: Float = 0f,
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    fun toDomain(): ReadingProgress = ReadingProgress(
        bookId = bookId,
        resumeChapterIndex = resumeChapterIndex,
        resumeCharOffset = resumeCharOffset,
        resumeChapterProgress = resumeChapterProgress,
        resumeProgressPercent = resumeProgressPercent,
        readChapterIndex = readChapterIndex,
        readCharOffset = readCharOffset,
        readChapterProgress = readChapterProgress,
        readProgressPercent = readProgressPercent,
        updatedAt = updatedAt,
        completedAt = completedAt
    )

    companion object {
        fun fromDomain(progress: ReadingProgress): ReadingProgressEntity = ReadingProgressEntity(
            bookId = progress.bookId,
            resumeChapterIndex = progress.resumeChapterIndex,
            resumeCharOffset = progress.resumeCharOffset,
            resumeChapterProgress = progress.resumeChapterProgress,
            resumeProgressPercent = progress.resumeProgressPercent,
            readChapterIndex = progress.readChapterIndex,
            readCharOffset = progress.readCharOffset,
            readChapterProgress = progress.readChapterProgress,
            readProgressPercent = progress.readProgressPercent,
            updatedAt = progress.updatedAt,
            completedAt = progress.completedAt
        )
    }
}

data class BookWithSource(
    @Embedded
    val book: BookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "bookId"
    )
    val source: BookSourceEntity?
) {
    fun toDomain(manifest: BookManifestEntity? = null): Book = book.toDomain(source = source, manifest = manifest)
}

data class BookWithSourceAndManifest(
    @Embedded
    val book: BookEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "bookId"
    )
    val source: BookSourceEntity?,
    @Relation(
        parentColumn = "id",
        entityColumn = "bookId"
    )
    val manifest: BookManifestEntity?
) {
    fun toDomain(): Book = book.toDomain(source = source, manifest = manifest)
}

data class BookFingerprintProjection(
    val sourceUri: String?,
    val originalFileName: String,
    val title: String,
    val fileSize: Long,
    val fileHash: String?
)

data class BookCoverRef(
    val coverHash: String?,
    val coverPath: String?
)

data class BookRemoteChapterRef(
    val bookUuid: String,
    val remoteChapterId: String
)

@Dao
interface BookDao {

    @Insert
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity): Int

    @Update
    suspend fun updateBooks(books: List<BookEntity>): Int

    @Transaction
    @Query("SELECT * FROM books WHERE shelfState = 'ON_SHELF' ORDER BY lastReadAt DESC")
    fun getAllBooks(): Flow<List<BookWithSource>>

    @Transaction
    @Query("SELECT * FROM books WHERE shelfState = 'ON_SHELF'")
    suspend fun getAllBooksSnapshot(): List<BookWithSource>

    @Transaction
    @Query("SELECT * FROM books ORDER BY lastReadAt DESC")
    fun observeAllBooksIncludingArchived(): Flow<List<BookWithSource>>

    @Transaction
    @Query("SELECT * FROM books")
    suspend fun getAllBooksIncludingArchivedSnapshot(): List<BookWithSource>

    @Query(
        """
        SELECT s.originUri AS sourceUri,
               s.originalFileName AS originalFileName,
               b.title AS title,
               s.fileSize AS fileSize,
               s.fileHash AS fileHash
        FROM books b
        INNER JOIN book_sources s ON b.id = s.bookId
        WHERE b.shelfState = 'ON_SHELF'
          AND s.localFileUri IS NOT NULL
          AND s.localFileUri != ''
        """
    )
    fun observeActiveLocalFingerprints(): Flow<List<BookFingerprintProjection>>

    @Transaction
    @Query("SELECT * FROM books WHERE shelfState = 'ON_SHELF' ORDER BY lastReadAt DESC LIMIT :limit")
    suspend fun getInitialBooks(limit: Int = 20): List<BookWithSource>

    @Query("SELECT EXISTS(SELECT 1 FROM books LIMIT 1)")
    suspend fun hasAnyBook(): Boolean

    @Query("SELECT COUNT(*) FROM books WHERE shelfState = 'ON_SHELF'")
    suspend fun countOnShelfBooks(): Int

    @Transaction
    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getBookById(id: Long): BookWithSource?

    @Transaction
    @Query("SELECT * FROM books WHERE id IN (:ids)")
    suspend fun getBooksByIds(ids: Collection<Long>): List<BookWithSource>

    @Transaction
    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    fun observeBookWithManifest(id: Long): Flow<BookWithSourceAndManifest?>

    @Transaction
    @Query("SELECT * FROM books WHERE bookUuid = :uuid LIMIT 1")
    suspend fun getBookByUuid(uuid: String): BookWithSource?

    @Transaction
    @Query(
        """
        SELECT b.* FROM books b
        INNER JOIN book_sources s ON b.id = s.bookId
        WHERE s.originUri = :originUri
        ORDER BY CASE WHEN b.shelfState = 'ON_SHELF' THEN 0 ELSE 1 END, b.id ASC
        LIMIT 1
        """
    )
    suspend fun getBookByOriginUri(originUri: String): BookWithSource?

    @Transaction
    @Query(
        """
        SELECT b.* FROM books b
        INNER JOIN book_sources s ON b.id = s.bookId
        WHERE s.originalFileName = :fileName AND s.fileSize = :fileSize
        ORDER BY CASE WHEN b.shelfState = 'ON_SHELF' THEN 0 ELSE 1 END, b.id ASC
        LIMIT 1
        """
    )
    suspend fun getBookByOriginalFile(fileName: String, fileSize: Long): BookWithSource?

    @Transaction
    @Query(
        """
        SELECT * FROM books
        WHERE id IN (
            SELECT bookId FROM book_sources WHERE fileHash = :hash
            UNION
            SELECT bookId FROM book_fingerprints WHERE fileHash = :hash
        )
        ORDER BY CASE WHEN shelfState = 'ON_SHELF' THEN 0 ELSE 1 END, id ASC
        LIMIT 1
        """
    )
    suspend fun getBookByHash(hash: String): BookWithSource?

    @Query("UPDATE books SET shelfState = :shelfState, shelfStateUpdatedAt = :updatedAt WHERE id IN (:ids)")
    suspend fun updateShelfState(ids: Collection<Long>, shelfState: ShelfState, updatedAt: Long): Int

    @Query("DELETE FROM books WHERE id IN (:ids)")
    suspend fun deleteBooks(ids: Collection<Long>): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id")
    suspend fun updateLastRead(id: Long, timestamp: Long): Int

    @Query("UPDATE books SET lastReadAt = :timestamp WHERE id = :id AND lastReadAt < :timestamp")
    suspend fun updateLastReadIfNewer(id: Long, timestamp: Long): Int

    @Query(
        """
        UPDATE books
        SET coverPath = :coverPath,
            coverHash = :coverHash,
            coverUpdatedAt = :coverUpdatedAt,
            coverProbeState = :coverProbeState,
            coverColorJson = :coverColorJson
        WHERE id = :id
        """
    )
    suspend fun updateCoverState(
        id: Long,
        coverPath: String?,
        coverHash: String?,
        coverUpdatedAt: Long,
        coverProbeState: CoverProbeState,
        coverColorJson: String?,
    ): Int

    @Query("UPDATE books SET coverColorJson = :coverColorJson WHERE id = :id AND coverHash = :coverHash")
    suspend fun updateCoverColorIfHashMatches(
        id: Long,
        coverHash: String,
        coverColorJson: String?,
    ): Int

    @Query("SELECT DISTINCT coverHash FROM books WHERE coverHash IS NOT NULL AND coverHash != ''")
    suspend fun getAllReferencedCoverHashes(): List<String>

    @Query(
        """
        SELECT coverHash, coverPath FROM books
        WHERE (coverHash IS NOT NULL AND coverHash != '')
           OR (coverPath IS NOT NULL AND coverPath != '')
        """
    )
    suspend fun getAllCoverRefs(): List<BookCoverRef>

    @Query("SELECT * FROM books WHERE coverHash IN (:coverHashes)")
    suspend fun getBooksByCoverHashes(coverHashes: Collection<String>): List<BookEntity>

    @Query("SELECT DISTINCT coverHash FROM books WHERE coverHash IN (:coverHashes)")
    suspend fun getExistingCoverHashes(coverHashes: Collection<String>): List<String>

    @Query("SELECT COUNT(*) FROM books WHERE coverHash = :coverHash")
    suspend fun countBooksByCoverHash(coverHash: String): Int

    @Upsert
    suspend fun upsertSource(source: BookSourceEntity): Long

    @Upsert
    suspend fun upsertSources(sources: List<BookSourceEntity>): List<Long>

    @Query("UPDATE book_sources SET parserVersion = :parserVersion WHERE bookId = :bookId")
    suspend fun updateSourceParserVersion(bookId: Long, parserVersion: Int): Int

    @Query(
        """
        SELECT b.bookUuid AS bookUuid, c.remoteChapterId AS remoteChapterId
        FROM books b
        INNER JOIN chapters c ON c.bookId = b.id
        WHERE b.bookUuid IN (:bookUuids)
          AND c.remoteChapterId IS NOT NULL
          AND c.remoteChapterId != ''
        """
    )
    suspend fun getRemoteChapterIdsByBookUuids(bookUuids: List<String>): List<BookRemoteChapterRef>

    @Query("DELETE FROM book_sources WHERE bookId IN (:bookIds)")
    suspend fun deleteSourcesByBookIds(bookIds: Collection<Long>): Int

    @Query(
        """
        UPDATE book_sources
        SET localFileUri = NULL,
            fileLastModified = 0
        WHERE bookId IN (:bookIds)
        """
    )
    suspend fun clearLocalFileForBooks(bookIds: Collection<Long>): Int

    @Upsert
    suspend fun upsertFingerprint(fingerprint: BookFingerprintEntity): Long

    @Upsert
    suspend fun upsertFingerprints(fingerprints: List<BookFingerprintEntity>): List<Long>

    @Query("SELECT * FROM book_fingerprints")
    suspend fun getAllFingerprints(): List<BookFingerprintEntity>

    @Upsert
    suspend fun upsertTombstones(tombstones: List<BookTombstoneEntity>): List<Long>

    @Query("SELECT * FROM book_tombstones")
    suspend fun getAllTombstones(): List<BookTombstoneEntity>

    @Query("DELETE FROM book_tombstones WHERE bookUuid IN (:uuids)")
    suspend fun deleteTombstones(uuids: Collection<String>): Int

    @Query("DELETE FROM book_tombstones WHERE purgedAt < :cutoffTimestamp")
    suspend fun pruneOldTombstones(cutoffTimestamp: Long): Int

    @Upsert
    suspend fun insertChapters(chapters: List<ChapterEntity>): List<Long>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getChapters(bookId: Long): List<ChapterEntity>

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersByBookId(bookId: Long): Int

    @Query("DELETE FROM chapters WHERE bookId IN (:bookIds)")
    suspend fun deleteChaptersByBookIds(bookIds: Collection<Long>): Int

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND `index` = :index LIMIT 1")
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

    @Query("UPDATE chapters SET charCount = :charCount WHERE bookId = :bookId AND `index` = :index")
    suspend fun updateChapterCharCount(bookId: Long, index: Int, charCount: Long): Int

    @Query("UPDATE books SET wordCount = :wordCount WHERE id = :bookId")
    suspend fun updateBookWordCount(bookId: Long, wordCount: Long): Int

    @Query("SELECT COALESCE(SUM(charCount), 0) FROM chapters WHERE bookId = :bookId")
    suspend fun sumChapterCharCount(bookId: Long): Long

    @Upsert
    suspend fun upsertProgress(progress: ReadingProgressEntity): Long

    @Upsert
    suspend fun upsertProgresses(progresses: List<ReadingProgressEntity>): List<Long>

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    suspend fun getProgress(bookId: Long): ReadingProgressEntity?

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId LIMIT 1")
    fun observeProgress(bookId: Long): Flow<ReadingProgressEntity?>

    @Query("SELECT * FROM reading_progress")
    fun getAllProgress(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress")
    suspend fun getAllProgressSnapshot(): List<ReadingProgressEntity>

    @Upsert
    suspend fun upsertManifest(manifest: BookManifestEntity): Long

    @Query("SELECT * FROM book_manifests WHERE bookId = :bookId LIMIT 1")
    suspend fun getManifest(bookId: Long): BookManifestEntity?

    @Query("DELETE FROM book_manifests WHERE bookId IN (:bookIds)")
    suspend fun deleteManifestsByBookIds(bookIds: Collection<Long>): Int

    @Query("UPDATE book_manifests SET illustrationsJson = :illustrationsJson WHERE bookId = :bookId")
    suspend fun updateIllustrations(bookId: Long, illustrationsJson: String?): Int
}
