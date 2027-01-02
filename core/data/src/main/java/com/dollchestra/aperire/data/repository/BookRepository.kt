package com.dollchestra.aperire.data.repository

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.SystemClock
import androidx.collection.LruCache
import androidx.room.withTransaction
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCoverRef
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.BookMetadataPayload
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookTombstoneEntity
import com.dollchestra.aperire.data.db.BookWithSource
import com.dollchestra.aperire.data.db.ReadingHistoryDao
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.extension.builder.OnlineChapterBundleFormatter
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.BookSession
import com.dollchestra.aperire.data.parser.BookSessionPool
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.TxtParser
import com.dollchestra.aperire.data.parser.RustExportAnnotationsDto
import com.dollchestra.aperire.data.parser.TxtToEpubExporter
import com.dollchestra.aperire.data.parser.epub.EpubMetadataInjector
import com.dollchestra.aperire.data.parser.fb2.Fb2MetadataInjector
import com.dollchestra.aperire.data.parser.toDomain
import com.dollchestra.aperire.data.parser.toFfi
import uniffi.aperire_core.searchTxtFd
import uniffi.aperire_core.searchTxtFile
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookExportOptions
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.BookFingerprint
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.BookTombstone
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverColorProfile
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.extension.OnlineTocMapper
import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchMatcher
import com.dollchestra.aperire.domain.reader.BookSearchNavigator
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchScope
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.nio.channels.FileChannel
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class PreparedShareBook(
    val file: File,
    val fileName: String,
    val mimeType: String
)

/**
 * 核心图书实体、伴生清单、章节索引、双游标阅读进度、历史会话与正文/封面资源的统一持久化与一级热缓存仓储。
 */
class BookRepository internal constructor(
    private val context: Context,
    private val db: AppDatabase,
    private val bookDao: BookDao = db.bookDao(),
    private val readingHistoryDao: ReadingHistoryDao = db.readingHistoryDao(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val coverColorAnalyzer: ((File, String) -> CoverColorProfile?)? = null,
) {

    fun observeUnreadRemoteUpdateBookUuids(): Flow<Set<String>> =
        db.remoteBookDao().observeUnreadRemoteUpdateBookUuids()
            .map { it.toSet() }
            .distinctUntilChanged()

    constructor(context: Context) : this(
        context = context,
        db = AppDatabase.getInstance(context),
    )

    companion object {
        const val DEFAULT_INITIAL_BOOKS_LIMIT = 20
        const val DEFAULT_SNIPPET_MAX_LENGTH = 50
        private const val SEARCH_PROGRESS_EMIT_INTERVAL_MS = 180L

        private const val PROGRESS_THROTTLE_WINDOW_MS = 5000L
        private const val PROGRESS_MIN_CHAR_OFFSET_DELTA = 64
        private const val PROGRESS_MIN_CHAPTER_PROGRESS_DELTA = 0.05f
        private const val PROGRESS_LOCK_STRIPES = 64
        private const val PROGRESS_LOCK_MASK = PROGRESS_LOCK_STRIPES - 1
        private const val SQLITE_IN_CHUNK_SIZE = 500
        private const val COVER_MEMORY_CACHE_MAX_BYTES = 24 * 1024 * 1024
        private const val BACKDROP_MEMORY_CACHE_MAX_BYTES = 3 * 1024 * 1024
        private const val BACKDROP_MAX_DIMENSION_PX = 96
        private const val BACKDROP_STACK_BLUR_RADIUS = 10
    }

    data class CoverBitmapBundle(
        val cover: Bitmap,
        val backdrop: Bitmap,
        val requestedWidth: Int = cover.width,
        val requestedHeight: Int = cover.height,
    ) {
        fun satisfies(reqWidth: Int, reqHeight: Int): Boolean {
            val isReusable = !cover.isRecycled && !backdrop.isRecycled
            return isReusable && requestedWidth >= reqWidth && requestedHeight >= reqHeight
        }
    }

    internal val cache = BookMemoryCache()
    private val coverBitmapCache = object : LruCache<Long, CoverBitmapBundle>(COVER_MEMORY_CACHE_MAX_BYTES) {
        override fun sizeOf(key: Long, value: CoverBitmapBundle): Int {
            return (value.cover.allocationByteCount + value.backdrop.allocationByteCount).coerceAtLeast(1)
        }
    }
    private val backdropBitmapCache = object : LruCache<Long, Bitmap>(BACKDROP_MEMORY_CACHE_MAX_BYTES) {
        override fun sizeOf(key: Long, value: Bitmap): Int {
            return value.allocationByteCount.coerceAtLeast(1)
        }
    }
    private val progressMutexStripes = Array(PROGRESS_LOCK_STRIPES) { Mutex() }
    private val progressSequenceCounter = AtomicLong(0L)
    private val latestAppliedProgressSeqs = ConcurrentHashMap<Long, Long>()
    private val progressResetEpochs = ConcurrentHashMap<Long, Long>()
    private val _progressResetEvents = MutableSharedFlow<Long>(extraBufferCapacity = 16)
    val progressResetEvents: SharedFlow<Long> = _progressResetEvents.asSharedFlow()
    private val sharedFlowScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val sharedAllBooksFlow: Flow<List<Book>> by lazy {
        bookDao.getAllBooks()
            .map { list ->
                val domainBooks = list.map { it.toDomain() }
                cache.putBooks(domainBooks)
                domainBooks
            }
            .distinctUntilChanged()
            .shareIn(
                scope = sharedFlowScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L),
                replay = 1,
            )
    }

    private val sharedAllBooksIncludingArchivedFlow: Flow<List<Book>> by lazy {
        bookDao.observeAllBooksIncludingArchived()
            .map { list ->
                val domainBooks = list.map { it.toDomain() }
                cache.putBooks(domainBooks)
                domainBooks
            }
            .distinctUntilChanged()
            .shareIn(
                scope = sharedFlowScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L),
                replay = 1,
            )
    }

    private val sharedAllProgressFlow: Flow<Map<Long, ReadingProgress>> by lazy {
        bookDao.getAllProgress()
            .map { list ->
                list.associate {
                    val domain = it.toDomain()
                    cache.putProgressIfAbsent(domain)
                    it.bookId to domain
                }
            }
            .distinctUntilChanged()
            .shareIn(
                scope = sharedFlowScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L),
                replay = 1,
            )
    }

    private val sharedAllSessionsFlow: Flow<List<ReadingSession>> by lazy {
        readingHistoryDao.observeAllSessions()
            .map { list -> list.map { it.toDomain() } }
            .distinctUntilChanged()
            .shareIn(
                scope = sharedFlowScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L, replayExpirationMillis = 0L),
                replay = 1,
            )
    }

    internal fun close() {
        sharedFlowScope.cancel()
    }

    private fun progressMutexFor(bookId: Long): Mutex =
        progressMutexStripes[bookId.hashCode() and PROGRESS_LOCK_MASK]

    fun peekBook(bookId: Long): Book? = cache.getBook(bookId)

    fun peekAllBooks(): List<Book> = cache.getAllBooks()

    fun peekChapters(bookId: Long): List<Chapter>? = cache.getChapters(bookId)

    fun peekProgress(bookId: Long): ReadingProgress? = cache.getProgress(bookId)

    fun getProgressResetEpoch(bookId: Long): Long = progressResetEpochs[bookId] ?: 0L

    @androidx.annotation.VisibleForTesting
    fun evictBookCacheForTest(bookId: Long) = cache.evictBook(bookId)

    fun trimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            coverBitmapCache.evictAll()
            backdropBitmapCache.evictAll()
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            coverBitmapCache.trimToSize(COVER_MEMORY_CACHE_MAX_BYTES / 2)
            backdropBitmapCache.trimToSize(BACKDROP_MEMORY_CACHE_MAX_BYTES / 2)
        }
    }

    suspend fun readEpubEntryBytes(bookId: Long, entryPath: String): ByteArray? = withContext(ioDispatcher) {
        if (entryPath.isBlank()) return@withContext null
        val book = getBook(bookId) ?: return@withContext null
        BookSessionPool.readArchiveEntryBytes(context, book, entryPath)
    }

    fun getAllBooks(): Flow<List<Book>> = sharedAllBooksFlow

    fun observeAllBooksIncludingArchived(): Flow<List<Book>> = sharedAllBooksIncludingArchivedFlow

    suspend fun hasAnyBook(): Boolean = withContext(ioDispatcher) {
        bookDao.hasAnyBook()
    }

    suspend fun countOnShelfBooks(): Int = withContext(ioDispatcher) {
        bookDao.countOnShelfBooks()
    }

    suspend fun getAllBooksIncludingArchivedSnapshot(): List<Book> = withContext(ioDispatcher) {
        bookDao.getAllBooksIncludingArchivedSnapshot().map { it.toDomain() }
    }

    suspend fun getAllFingerprints(): List<BookFingerprint> = withContext(ioDispatcher) {
        bookDao.getAllFingerprints().map { it.toDomain() }
    }

    suspend fun getAllTombstones(): List<BookTombstone> = withContext(ioDispatcher) {
        bookDao.getAllTombstones().map { it.toDomain() }
    }

    suspend fun getAllReferencedCoverHashes(): List<String> = withContext(ioDispatcher) {
        bookDao.getAllReferencedCoverHashes()
    }

    suspend fun getAllCoverRefs(): List<BookCoverRef> = withContext(ioDispatcher) {
        bookDao.getAllCoverRefs()
    }

    internal fun evictAllCache() {
        cache.clear()
        coverBitmapCache.evictAll()
        backdropBitmapCache.evictAll()
    }

    suspend fun getInitialBooks(limit: Int = DEFAULT_INITIAL_BOOKS_LIMIT): List<Book> = withContext(ioDispatcher) {
        val domainBooks = bookDao.getInitialBooks(limit).map { it.toDomain() }
        cache.putBooks(domainBooks)
        domainBooks
    }

    suspend fun getBook(bookId: Long): Book? = withContext(ioDispatcher) {
        cache.getBookIfFullyLoaded(bookId)?.let { return@withContext it }
        val row = bookDao.getBookById(bookId) ?: return@withContext null
        val manifest = bookDao.getManifest(bookId)
        val domain = row.toDomain(manifest)
        cache.putBook(domain, includesManifest = true)
        domain
    }

    suspend fun getBookByUuid(uuid: String): Book? = withContext(ioDispatcher) {
        val row = bookDao.getBookByUuid(uuid) ?: return@withContext null
        val manifest = bookDao.getManifest(row.book.id)
        val domain = row.toDomain(manifest)
        cache.putBook(domain, includesManifest = true)
        domain
    }

    fun observeBook(bookId: Long): Flow<Book?> {
        return bookDao.observeBookWithManifest(bookId)
            .map { relation ->
                val domain = relation?.toDomain()
                if (domain != null) {
                    // 仅在清单已落盘或书籍无本地源时标记 includesManifest，避免阻断 ensureBookMetadata 的按需回填
                    cache.putBook(
                        domain,
                        includesManifest = relation.manifest != null || !domain.hasLocalSource
                    )
                }
                domain
            }
            .distinctUntilChanged()
    }

    private suspend fun loadBooksByIdsChunked(ids: List<Long>): List<BookWithSource> {
        if (ids.isEmpty()) return emptyList()
        if (ids.size <= SQLITE_IN_CHUNK_SIZE) return bookDao.getBooksByIds(ids)
        return ids.chunked(SQLITE_IN_CHUNK_SIZE).flatMap { chunk -> bookDao.getBooksByIds(chunk) }
    }

    suspend fun releaseLocalFile(bookId: Long) = releaseLocalFiles(listOf(bookId))

    /**
     * 释放本地物理正文文件与解析缓存，保持书目在架状态（云端源保留远端定位；纯本地源转为待关联）。
     */
    suspend fun releaseLocalFiles(bookIds: Collection<Long>) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext

        val released = db.withTransaction {
            val existing = loadBooksByIdsChunked(distinctIds)
            if (existing.isEmpty()) return@withTransaction emptyList()
            val existingIds = existing.map { it.book.id }
            existingIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
                readingHistoryDao.backfillChapterTitlesForBooks(chunk)
                bookDao.deleteChaptersByBookIds(chunk)
                bookDao.deleteManifestsByBookIds(chunk)
            }
            val remoteIds = existing.filter { it.source?.toDomain()?.isRemoteOrigin == true }.map { it.book.id }
            val localOnlyIds = existing.filter { it.source?.toDomain()?.isRemoteOrigin != true }.map { it.book.id }
            remoteIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { bookDao.clearLocalFileForBooks(it) }
            localOnlyIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { bookDao.deleteSourcesByBookIds(it) }
            existing
        }
        if (released.isEmpty()) return@withContext

        withContext(NonCancellable) {
            for (row in released) {
                progressMutexFor(row.book.id).withLock {
                    cache.evictBook(row.book.id)
                    BookSessionPool.evict(row.book.id)
                }
                deleteSandboxBookFile(row.source)
                OnlineChapterAssetLoader.deletePersistentBookCacheFiles(context, row.book.bookUuid)
            }
        }
    }

    suspend fun archiveBook(bookId: Long, releaseLocalFile: Boolean = true) =
        archiveBooks(listOf(bookId), releaseLocalFile = releaseLocalFile)

    /**
     * 将书籍移出书架（归档）并默认释放本地正文与解析缓存；完整保留书目详情、封面、历史、进度、书签、分类与历史指纹。
     */
    suspend fun archiveBooks(
        bookIds: Collection<Long>,
        releaseLocalFile: Boolean = true
    ) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext

        val now = clock()
        val archived = db.withTransaction {
            val existing = loadBooksByIdsChunked(distinctIds)
            if (existing.isEmpty()) return@withTransaction emptyList()
            val existingIds = existing.map { it.book.id }
            existingIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
                readingHistoryDao.backfillChapterTitlesForBooks(chunk)
                bookDao.updateShelfState(chunk, ShelfState.ARCHIVED, now)
            }
            if (releaseLocalFile) {
                val nonOnlineIds = existing
                    .filter { it.source?.originType != BookSourceOrigin.ONLINE_PLUGIN }
                    .map { it.book.id }
                nonOnlineIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
                    bookDao.deleteChaptersByBookIds(chunk)
                    bookDao.deleteManifestsByBookIds(chunk)
                }
                val remoteIds = existing.filter { it.source?.toDomain()?.isRemoteOrigin == true }.map { it.book.id }
                val localOnlyIds = existing.filter { it.source?.toDomain()?.isRemoteOrigin != true }.map { it.book.id }
                remoteIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { bookDao.clearLocalFileForBooks(it) }
                localOnlyIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { bookDao.deleteSourcesByBookIds(it) }
            }
            existing
        }
        if (archived.isEmpty()) return@withContext

        withContext(NonCancellable) {
            for (row in archived) {
                progressMutexFor(row.book.id).withLock {
                    latestAppliedProgressSeqs[row.book.id] = progressSequenceCounter.incrementAndGet()
                    cache.evictBook(row.book.id)
                    BookSessionPool.evict(row.book.id)
                }
                if (releaseLocalFile) {
                    deleteSandboxBookFile(row.source)
                }
            }
        }
    }

    suspend fun restoreBookToShelf(bookId: Long) = restoreBooksToShelf(listOf(bookId))

    suspend fun restoreBooksToShelf(bookIds: Collection<Long>) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext
        val now = clock()
        db.withTransaction {
            distinctIds.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
                bookDao.updateShelfState(chunk, ShelfState.ON_SHELF, now)
            }
        }
        for (id in distinctIds) {
            cache.updateBookIfPresent(id) { cached ->
                cached.copy(shelfState = ShelfState.ON_SHELF, shelfStateUpdatedAt = now)
            }
        }
    }

    suspend fun purgeBook(bookId: Long) = purgeBooks(listOf(bookId))

    /**
     * 物理销毁书籍档案并写入删除墓碑，经由外键级联彻底清除其阅读历史、进度、书签、分类归属及远程绑定/缓存，并回收无引用的本地文件与封面。
     */
    suspend fun purgeBooks(bookIds: Collection<Long>) = withContext(ioDispatcher) {
        val distinctIds = bookIds.distinct()
        if (distinctIds.isEmpty()) return@withContext

        val now = clock()
        val (purgedRows, unusedCoverPaths) = db.withTransaction {
            val existing = loadBooksByIdsChunked(distinctIds)
            if (existing.isEmpty()) return@withTransaction emptyList<BookWithSource>() to emptyList<String>()
            val purgedUuids = existing
                .mapNotNull { it.book.bookUuid.takeIf(String::isNotBlank) }
                .distinct()
            val tombstones = purgedUuids.map { uuid -> BookTombstoneEntity(bookUuid = uuid, purgedAt = now) }
            if (tombstones.isNotEmpty()) {
                bookDao.upsertTombstones(tombstones)
            }
            existing.map { it.book.id }.chunked(SQLITE_IN_CHUNK_SIZE).forEach { chunk ->
                bookDao.deleteBooks(chunk)
            }
            val candidateCovers = existing
                .mapNotNull { row ->
                    val path = row.book.coverPath?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val hash = row.book.coverHash?.takeIf(String::isNotBlank)
                    hash to path
                }
                .distinctBy { it.second }
            val candidateHashes = candidateCovers.mapNotNull { it.first }.distinct()
            val stillReferencedHashes = if (candidateHashes.isNotEmpty()) {
                candidateHashes
                    .chunked(SQLITE_IN_CHUNK_SIZE)
                    .flatMap { chunk -> bookDao.getExistingCoverHashes(chunk) }
                    .toHashSet()
            } else {
                emptySet()
            }
            val toDeleteCovers = candidateCovers.mapNotNull { (hash, path) ->
                if (hash == null || hash !in stillReferencedHashes) path else null
            }
            existing to toDeleteCovers
        }
        if (purgedRows.isEmpty()) return@withContext

        withContext(NonCancellable) {
            for (row in purgedRows) {
                progressMutexFor(row.book.id).withLock {
                    latestAppliedProgressSeqs[row.book.id] = progressSequenceCounter.incrementAndGet()
                    cache.evictBook(row.book.id)
                    coverBitmapCache.remove(row.book.id)
                    backdropBitmapCache.remove(row.book.id)
                    BookSessionPool.evict(row.book.id)
                }
                deleteSandboxBookFile(row.source)
                OnlineChapterAssetLoader.deletePersistentBookCacheFiles(context, row.book.bookUuid)
            }
            for (coverPath in unusedCoverPaths) {
                BookStorageHelper.deleteCoverFileIfUnused(context, coverPath, remainingRefCount = 0)
            }
        }
    }

    suspend fun getChapters(bookId: Long): List<Chapter> = withContext(ioDispatcher) {
        cache.getChapters(bookId) ?: bookDao.getChapters(bookId).map { it.toDomain() }.also {
            cache.putChapters(bookId, it)
        }
    }

    fun getAllProgress(): Flow<Map<Long, ReadingProgress>> = sharedAllProgressFlow

    suspend fun getAllProgressSnapshot(): Map<Long, ReadingProgress> = withContext(ioDispatcher) {
        bookDao.getAllProgressSnapshot().associate { entity ->
            val domain = entity.toDomain()
            cache.putProgressIfAbsent(domain)
            entity.bookId to domain
        }
    }

    fun observeProgress(bookId: Long): Flow<ReadingProgress?> {
        return bookDao.observeProgress(bookId).map {
            it?.toDomain()?.also { domain -> cache.putProgressIfAbsent(domain) }
        }
    }

    suspend fun getProgress(bookId: Long): ReadingProgress? = withContext(ioDispatcher) {
        cache.getProgress(bookId)?.let { return@withContext it }
        progressMutexFor(bookId).withLock {
            cache.getProgress(bookId)
                ?: bookDao.getProgress(bookId)?.toDomain()?.also { cache.putProgress(it) }
        }
    }

    /**
     * 状态驱动的阅读进度持久化策略：
     * 内存一级缓存即时更新；章内微小位移在 [PROGRESS_THROTTLE_WINDOW_MS] 窗口内跳过 SQLite 写事务；
     * 常规翻页仅写 reading_progress 表，不触碰 books.lastReadAt 以免触发全局书架列表重绘。
     */
    suspend fun saveProgress(
        progress: ReadingProgress,
        force: Boolean = false
    ) {
        // 调度切换前分配单调序号，确保后台线程池乱序调度时旧写入不会覆写新进度或重置状态。
        val seq = progressSequenceCounter.incrementAndGet()
        withContext(ioDispatcher) {
            val bookId = progress.bookId
            progressMutexFor(bookId).withLock {
                val latestSeq = latestAppliedProgressSeqs[bookId] ?: 0L
                if (seq < latestSeq) {
                    return@withLock
                }
                latestAppliedProgressSeqs[bookId] = seq

                val now = clock()
                val existingCompletedAt = cache.getProgress(bookId)?.completedAt
                    ?: if (progress.readProgressPercent >= COMPLETED_PROGRESS_THRESHOLD) {
                        bookDao.getProgress(bookId)?.completedAt
                    } else {
                        null
                    }
                val resolvedCompletedAt = ReadingProgress.resolveCompletedAt(
                    existingCompletedAt = existingCompletedAt ?: progress.completedAt,
                    readProgressPercent = progress.readProgressPercent,
                    nowMillis = now
                )
                val normalized = if (progress.completedAt == resolvedCompletedAt) {
                    progress
                } else {
                    progress.copy(completedAt = resolvedCompletedAt)
                }

                cache.putProgress(normalized)

                if (!force && shouldThrottleProgressPersist(bookId, normalized, now)) {
                    return@withLock
                }

                bookDao.upsertProgress(ReadingProgressEntity.fromDomain(normalized))
                cache.setLastPersistedProgress(bookId, normalized, now)
            }
        }
    }

    suspend fun saveProgressBatch(
        progresses: List<ReadingProgress>,
        updateLastReads: Map<Long, Long> = emptyMap()
    ) {
        if (progresses.isEmpty() && updateLastReads.isEmpty()) return
        withContext(ioDispatcher) {
            db.withTransaction {
                if (progresses.isNotEmpty()) {
                    val now = clock()
                    val normalizedProgresses = progresses.map { p ->
                        val resolvedCompletedAt = ReadingProgress.resolveCompletedAt(
                            existingCompletedAt = cache.getProgress(p.bookId)?.completedAt ?: p.completedAt,
                            readProgressPercent = p.readProgressPercent,
                            nowMillis = now
                        )
                        if (p.completedAt == resolvedCompletedAt) p else p.copy(completedAt = resolvedCompletedAt)
                    }
                    val entities = normalizedProgresses.map { ReadingProgressEntity.fromDomain(it) }
                    bookDao.upsertProgresses(entities)
                    for (p in normalizedProgresses) {
                        cache.putProgress(p)
                        cache.setLastPersistedProgress(p.bookId, p, now)
                    }
                }
                for ((bookId, lastReadAt) in updateLastReads) {
                    bookDao.updateLastRead(bookId, lastReadAt)
                    cache.updateBookIfPresent(bookId) { it.copy(lastReadAt = lastReadAt) }
                }
            }
        }
    }

    suspend fun flushProgress(bookId: Long) {
        withContext(ioDispatcher) {
            progressMutexFor(bookId).withLock {
                val cached = cache.getProgress(bookId) ?: return@withLock
                val now = clock()
                bookDao.upsertProgress(ReadingProgressEntity.fromDomain(cached))
                cache.setLastPersistedProgress(bookId, cached, now)
            }
        }
    }

    suspend fun saveIllustrations(
        bookId: Long,
        illustrations: List<BookIllustration>
    ) = withContext(ioDispatcher) {
        val illustrationsJson = Json.encodeToString(illustrations)
        db.withTransaction {
            val updatedRows = bookDao.updateIllustrations(bookId, illustrationsJson)
            if (updatedRows == 0) {
                val existingTocJson = bookDao.getManifest(bookId)?.tocJson
                    ?: cache.getBook(bookId)?.tocJson
                bookDao.upsertManifest(
                    BookManifestEntity(
                        bookId = bookId,
                        tocJson = existingTocJson,
                        illustrationsJson = illustrationsJson
                    )
                )
            }
        }
        cache.updateBookIfPresent(bookId) { cached ->
            cached.copy(illustrationsJson = illustrationsJson)
        }
    }

    /**
     * 将已上传至云盘的本地书籍关联为云端来源，与云盘书库去重互通；保留本地文件供离线阅读。
     */
    suspend fun bindCloudSource(
        bookId: Long,
        sourceUri: String,
        sourceDisplayPath: String
    ): Boolean = withContext(ioDispatcher) {
        val normalizedUri = sourceUri.trim()
        val normalizedDisplayPath = sourceDisplayPath.trim()
        if (normalizedUri.isEmpty()) return@withContext false

        val updatedDomain = db.withTransaction {
            val existing = bookDao.getBookById(bookId) ?: return@withTransaction null
            val conflict = bookDao.getBookByOriginUri(normalizedUri)
            if (conflict != null && conflict.book.id != bookId) {
                return@withTransaction null
            }
            val currentSource = existing.source
            val updatedSource = (currentSource ?: BookSourceEntity(bookId = bookId)).copy(
                originType = BookSourceOrigin.inferFromUri(normalizedUri, isSandbox = false),
                originUri = normalizedUri,
                originDisplayPath = normalizedDisplayPath.ifBlank { currentSource?.originDisplayPath },
                attachedAt = clock()
            )
            bookDao.upsertSource(updatedSource)
            val currentManifest = bookDao.getManifest(bookId)
            existing.book.toDomain(source = updatedSource, manifest = currentManifest)
        } ?: return@withContext false

        cache.updateBookIfPresent(bookId) { cached ->
            cached.copy(source = updatedDomain.source)
        }
        true
    }

    suspend fun updateLastRead(
        bookId: Long,
        timestamp: Long = clock()
    ) = withContext(ioDispatcher) {
        val updatedRows = bookDao.updateLastRead(bookId, timestamp)
        if (updatedRows > 0) {
            cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(lastReadAt = timestamp)
            }
        }
    }

    suspend fun resetProgress(bookId: Long) {
        val seq = progressSequenceCounter.incrementAndGet()
        withContext(ioDispatcher) {
            progressMutexFor(bookId).withLock {
                val latestSeq = latestAppliedProgressSeqs[bookId] ?: 0L
                if (seq < latestSeq) {
                    return@withLock
                }
                val now = clock()
                val resetEntity = ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = 0,
                    resumeCharOffset = 0,
                    resumeChapterProgress = 0f,
                    resumeProgressPercent = 0f,
                    readChapterIndex = 0,
                    readCharOffset = 0,
                    readChapterProgress = 0f,
                    readProgressPercent = 0f,
                    updatedAt = now,
                    completedAt = null
                )
                db.withTransaction {
                    bookDao.upsertProgress(resetEntity)
                    bookDao.updateLastRead(bookId, 0L)
                }
                latestAppliedProgressSeqs[bookId] = seq
                progressResetEpochs.merge(bookId, 1L, Long::plus)
                cache.putAndMarkPersistedProgress(resetEntity.toDomain(), now)
                cache.updateBookIfPresent(bookId) { cached -> cached.copy(lastReadAt = 0L) }
                _progressResetEvents.tryEmit(bookId)
            }
        }
    }

    suspend fun markAsFinished(bookId: Long) {
        val seq = progressSequenceCounter.incrementAndGet()
        withContext(ioDispatcher) {
            progressMutexFor(bookId).withLock {
                val latestSeq = latestAppliedProgressSeqs[bookId] ?: 0L
                if (seq < latestSeq) {
                    return@withLock
                }
                val book = bookDao.getBookById(bookId)?.book
                val chapters = cache.getChapters(bookId)
                    ?: bookDao.getChapters(bookId).map { it.toDomain() }
                val totalChapters = chapters.size.takeIf { it > 0 } ?: (book?.totalChapters ?: 1)
                val lastChapterIndex = (totalChapters - 1).coerceAtLeast(0)
                val lastChapterOffset = chapters.getOrNull(lastChapterIndex)
                    ?.charCount
                    ?.toInt()
                    ?.coerceAtLeast(0)
                    ?: 0
                val now = clock()
                val existingCompletedAt = cache.getProgress(bookId)?.completedAt
                    ?: bookDao.getProgress(bookId)?.completedAt
                val completedAt = ReadingProgress.resolveCompletedAt(
                    existingCompletedAt = existingCompletedAt,
                    readProgressPercent = 1f,
                    nowMillis = now
                )
                val finishedEntity = ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = lastChapterIndex,
                    resumeCharOffset = lastChapterOffset,
                    resumeChapterProgress = 1f,
                    resumeProgressPercent = 1f,
                    readChapterIndex = lastChapterIndex,
                    readCharOffset = lastChapterOffset,
                    readChapterProgress = 1f,
                    readProgressPercent = 1f,
                    updatedAt = now,
                    completedAt = completedAt
                )
                bookDao.upsertProgress(finishedEntity)
                latestAppliedProgressSeqs[bookId] = seq
                cache.putAndMarkPersistedProgress(finishedEntity.toDomain(), now)
            }
        }
    }

    /**
     * 更新用户编辑的书目元数据：规范化字段、累积 `editedFields` 防重解析/云同步复活，并刷新内存热缓存。
     */
    suspend fun updateBookMetadata(
        bookId: Long,
        draft: BookMetadataDraft
    ): Result<Book> = withContext(ioDispatcher) {
        runCatching {
            val sanitized = BookMetadataSanitizer.sanitize(draft)
            val now = clock()
            val updatedDomain = db.withTransaction {
                val row = bookDao.getBookById(bookId)
                    ?: throw BookFileNotFoundException("book:$bookId")
                val manifest = bookDao.getManifest(bookId)
                val existingDomain = row.toDomain(manifest)
                val changedFields = BookMetadataSanitizer.computeChangedFields(existingDomain, sanitized)
                if (changedFields.isEmpty()) {
                    return@withTransaction existingDomain
                }
                val existingMeta = row.book.metadata()
                val nextEditedFields = (existingMeta.editedFields.orEmpty() + changedFields.map { it.storageKey })
                val nextMeta = BookMetadataPayload(
                    originalTitle = sanitized.originalTitle,
                    titleSort = sanitized.titleSort,
                    authorSort = sanitized.authorSort,
                    subtitle = sanitized.subtitle,
                    authors = sanitized.authors.takeIf { it.isNotEmpty() },
                    illustrator = sanitized.illustrator,
                    illustrators = sanitized.illustrators.takeIf { it.isNotEmpty() },
                    translator = sanitized.translator,
                    translators = sanitized.translators.takeIf { it.isNotEmpty() },
                    extraCreators = sanitized.extraCreators.takeIf { it.isNotEmpty() },
                    publisher = sanitized.publisher,
                    publishDate = sanitized.publishDate,
                    extent = sanitized.extent,
                    publicationType = sanitized.publicationType,
                    sourceUrl = sanitized.sourceUrl,
                    isbn = sanitized.isbn,
                    language = sanitized.language,
                    subjects = sanitized.subjects,
                    subjectList = sanitized.subjectList.takeIf { it.isNotEmpty() },
                    rights = sanitized.rights,
                    pageProgressionDirection = existingMeta.pageProgressionDirection,
                    primaryWritingMode = existingMeta.primaryWritingMode,
                    editedFields = nextEditedFields,
                )
                val updatedEntity = row.book.copy(
                    title = sanitized.title,
                    author = sanitized.author,
                    description = sanitized.description,
                    series = sanitized.series,
                    seriesPosition = sanitized.seriesPosition,
                    metadataJson = nextMeta.encodeOrNull(),
                    metadataUpdatedAt = now,
                )
                bookDao.updateBook(updatedEntity)
                updatedEntity.toDomain(source = row.source, manifest = manifest)
            }
            cache.putBook(
                updatedDomain,
                includesManifest = updatedDomain.tocJson != null || !updatedDomain.hasLocalSource
            )
            updatedDomain
        }
    }

    suspend fun exportBookToUri(
        bookId: Long,
        destinationUri: Uri,
        options: BookExportOptions = BookExportOptions.ORIGINAL,
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val book = getBook(bookId) ?: throw BookFileNotFoundException("book:$bookId")
            when {
                book.hasLocalSource -> {
                    val repackaged = buildRepackagedStagingIfNeeded(book, options)
                    if (repackaged != null) {
                        try {
                            BookStorageHelper.exportBookToUri(context, repackaged.absolutePath, destinationUri)
                        } finally {
                            repackaged.delete()
                        }
                    } else {
                        BookStorageHelper.exportBookToUri(context, book.fileUri, destinationUri)
                    }
                }
                book.isOnlineStreamable -> AppDataRegistry.extensionDownloadExecutor(context)
                    .exportBookAsEpub(bookId, destinationUri, options.includeNotesAndFootnotes)
                else -> throw BookFileNotFoundException(book.fileUri.ifBlank { "book:$bookId" })
            }
        }
    }

    suspend fun prepareShareableBookFile(
        bookId: Long,
        options: BookExportOptions = BookExportOptions.ORIGINAL,
    ): Result<PreparedShareBook> = withContext(ioDispatcher) {
        runCatching {
            val book = getBook(bookId) ?: throw BookFileNotFoundException("book:$bookId")
            when {
                book.hasLocalSource -> {
                    val isConvertingTxt = options.convertTxtToEpub &&
                        book.format.equals(BookFormat.TXT.extension, ignoreCase = true)
                    val effectiveFormat = if (isConvertingTxt) BookFormat.EPUB.extension else book.format
                    val preferTitle = (options.injectMetadata || isConvertingTxt) &&
                        BookMetadataField.Title.storageKey in book.editedMetadataFields
                    val fileName = BookStorageHelper.resolveExportFileName(
                        title = book.title,
                        originalFileName = book.originalFileName,
                        format = effectiveFormat,
                        preferTitle = preferTitle,
                    )
                    val mimeType = BookStorageHelper.resolveBookMimeType(effectiveFormat)
                    val repackaged = buildRepackagedStagingIfNeeded(book, options)
                    val stagedFile = if (repackaged != null) {
                        try {
                            BookStorageHelper.stageShareableBookFile(context, repackaged.absolutePath, fileName)
                        } finally {
                            repackaged.delete()
                        }
                    } else {
                        BookStorageHelper.stageShareableBookFile(context, book.fileUri, fileName)
                    }
                    PreparedShareBook(
                        file = stagedFile,
                        fileName = fileName,
                        mimeType = mimeType
                    )
                }
                book.isOnlineStreamable -> AppDataRegistry.extensionDownloadExecutor(context)
                    .prepareShareableOnlineEpub(bookId, options.includeNotesAndFootnotes)
                else -> throw BookFileNotFoundException(book.fileUri.ifBlank { "book:$bookId" })
            }
        }
    }

    private suspend fun buildRepackagedStagingIfNeeded(
        book: Book,
        options: BookExportOptions,
    ): File? {
        if (!options.requiresRepackage) return null
        val format = book.format.trim().lowercase()
        return when {
            format == BookFormat.EPUB.extension -> buildInjectedEpubStaging(book, options)
            format == BookFormat.FB2.extension && options.injectMetadata -> buildInjectedFb2Staging(book)
            format == BookFormat.TXT.extension && options.convertTxtToEpub -> buildTxtToEpubStaging(book, options)
            else -> null
        }
    }

    private suspend fun buildInjectedEpubStaging(
        book: Book,
        options: BookExportOptions,
    ): File? {
        val dirtyFields = if (options.injectMetadata) {
            val edited = book.editedMetadataFields.mapNotNull(BookMetadataField::fromStorageKey).toSet()
            edited.ifEmpty { BookMetadataField.entries.toSet() }
        } else {
            emptySet()
        }
        val coverJpegBytes = if (options.injectCover) encodeCurrentCoverAsJpeg(book.id) else null
        val annotations = if (options.includeNotesAndFootnotes) {
            resolveExportAnnotations(book.id, getChapters(book.id))
        } else {
            null
        }
        if (dirtyFields.isEmpty() && coverJpegBytes == null && annotations == null) return null

        val stagingDir = File(context.cacheDir, "export_staging").apply { mkdirs() }
        val outputFile = File(stagingDir, "injected_${book.id}_${System.currentTimeMillis()}.epub")
        return withLocalSourceFile(stagingDir, book, "epub") { sourceFile ->
            var succeeded = false
            try {
                EpubMetadataInjector.injectToFile(
                    sourceEpubFile = sourceFile,
                    outputFile = outputFile,
                    book = book,
                    dirtyFields = dirtyFields,
                    coverJpegBytes = coverJpegBytes,
                    annotations = annotations,
                )
                succeeded = true
                outputFile
            } finally {
                if (!succeeded) outputFile.delete()
            }
        }
    }

    private suspend fun buildInjectedFb2Staging(book: Book): File {
        val dirtyFields = book.editedMetadataFields
            .mapNotNull(BookMetadataField::fromStorageKey)
            .toSet()
            .ifEmpty { BookMetadataField.entries.toSet() }
        val stagingDir = File(context.cacheDir, "export_staging").apply { mkdirs() }
        val ext = if (book.originalFileName.endsWith(".fb2.zip", ignoreCase = true)) "fb2.zip" else "fb2"
        val outputFile = File(stagingDir, "injected_${book.id}_${System.currentTimeMillis()}.$ext")
        return withLocalSourceFile(stagingDir, book, ext) { sourceFile ->
            var succeeded = false
            try {
                Fb2MetadataInjector.injectToFile(
                    sourceFile = sourceFile,
                    outputFile = outputFile,
                    book = book,
                    dirtyFields = dirtyFields,
                )
                succeeded = true
                outputFile
            } finally {
                if (!succeeded) outputFile.delete()
            }
        }
    }

    private suspend fun buildTxtToEpubStaging(
        book: Book,
        options: BookExportOptions,
    ): File {
        val chapters = getChapters(book.id)
        val coverJpegBytes = if (options.injectCover) encodeCurrentCoverAsJpeg(book.id) else null
        val annotations = if (options.includeNotesAndFootnotes) {
            resolveExportAnnotations(book.id, chapters)
        } else {
            null
        }
        val stagingDir = File(context.cacheDir, "export_staging").apply { mkdirs() }
        val outputFile = File(stagingDir, "txt2epub_${book.id}_${System.currentTimeMillis()}.epub")
        return withLocalSourceFile(stagingDir, book, "txt") { sourceFile ->
            var succeeded = false
            try {
                TxtToEpubExporter.exportToEpub(
                    sourceTxtFile = sourceFile,
                    outputFile = outputFile,
                    book = book,
                    chapters = chapters,
                    coverJpegBytes = coverJpegBytes,
                    annotations = annotations,
                )
                succeeded = true
                outputFile
            } finally {
                if (!succeeded) outputFile.delete()
            }
        }
    }

    private suspend fun resolveExportAnnotations(
        bookId: Long,
        chapters: List<Chapter>,
    ): RustExportAnnotationsDto? {
        val repo = AppDataRegistry.annotationRepository(context)
        val bookmarks = repo.getActiveBookmarks(bookId)
        val nativePatches = repo.getActiveNativeFootnotePatches(bookId)
        return RustExportAnnotationsDto.fromDomain(
            bookmarks = bookmarks,
            nativePatches = nativePatches,
            chapters = chapters,
        )
    }

    private inline fun <T> withLocalSourceFile(
        stagingDir: File,
        book: Book,
        ext: String,
        block: (File) -> T,
    ): T {
        val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, book.fileUri)
        if (sandboxFile != null && sandboxFile.isFile) {
            return block(sandboxFile)
        }
        val tempSourceCopy = File(stagingDir, "src_${book.id}_${System.currentTimeMillis()}.$ext")
        return try {
            BookStorageHelper.openInputStream(context, book.fileUri).use { input ->
                tempSourceCopy.outputStream().use { out -> input.copyTo(out) }
            }
            block(tempSourceCopy)
        } finally {
            tempSourceCopy.delete()
        }
    }

    private suspend fun encodeCurrentCoverAsJpeg(bookId: Long): ByteArray? {
        val rawCoverBytes = readCoverBytes(bookId) ?: return null
        val bitmap = BitmapFactory.decodeByteArray(rawCoverBytes, 0, rawCoverBytes.size) ?: return null
        return try {
            java.io.ByteArrayOutputStream().use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) return null
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
        } finally {
            bitmap.recycle()
        }
    }

    internal fun evictCoverBitmap(bookId: Long) {
        coverBitmapCache.remove(bookId)
        backdropBitmapCache.remove(bookId)
    }

    fun observeReadingSessions(): Flow<List<ReadingSession>> = sharedAllSessionsFlow

    fun observeReadingSessionsForBook(bookId: Long): Flow<List<ReadingSession>> {
        return readingHistoryDao.observeSessionsForBook(bookId).map { list -> list.map { it.toDomain() } }
    }

    suspend fun getAllReadingSessions(): List<ReadingSession> = withContext(ioDispatcher) {
        readingHistoryDao.getAllHistories().map { it.toDomain() }
    }

    suspend fun insertReadingSessions(sessions: List<ReadingSession>) = withContext(ioDispatcher) {
        if (sessions.isEmpty()) return@withContext
        val updatedLastReadByBook = db.withTransaction {
            val entities = sessions.map { ReadingHistoryEntity.fromDomain(it) }
            readingHistoryDao.upsertHistories(entities)
            buildMap {
                sessions.groupBy { it.bookId }.forEach { (bookId, list) ->
                    val maxEnd = list.maxOf { it.endedAt }
                    if (bookDao.updateLastReadIfNewer(bookId, maxEnd) > 0) {
                        put(bookId, maxEnd)
                    }
                }
            }
        }
        updatedLastReadByBook.forEach { (bookId, maxEnd) ->
            cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(lastReadAt = maxOf(cached.lastReadAt, maxEnd))
            }
        }
    }

    suspend fun recordReadingSession(session: ReadingSession) = withContext(ioDispatcher) {
        val enriched = if (session.startChapterTitle.isNullOrBlank() || session.endChapterTitle.isNullOrBlank()) {
            val cachedChapters = cache.getChapters(session.bookId)
            val resolvedStart = session.startChapterTitle?.takeIf { it.isNotBlank() }
                ?: cachedChapters?.getOrNull(session.startChapterIndex)?.title
                ?: bookDao.getChapter(session.bookId, session.startChapterIndex)?.title
            val resolvedEnd = session.endChapterTitle?.takeIf { it.isNotBlank() }
                ?: cachedChapters?.getOrNull(session.endChapterIndex)?.title
                ?: bookDao.getChapter(session.bookId, session.endChapterIndex)?.title
            session.copy(
                startChapterTitle = resolvedStart,
                endChapterTitle = resolvedEnd
            )
        } else {
            session
        }
        val updatedLastRead = db.withTransaction {
            readingHistoryDao.upsertHistory(
                bookId = enriched.bookId,
                startedAt = enriched.startedAt,
                endedAt = enriched.endedAt,
                startChapterIndex = enriched.startChapterIndex,
                endChapterIndex = enriched.endChapterIndex,
                startChapterTitle = enriched.startChapterTitle,
                endChapterTitle = enriched.endChapterTitle
            )
            bookDao.updateLastReadIfNewer(enriched.bookId, enriched.endedAt) > 0
        }
        if (updatedLastRead) {
            cache.updateBookIfPresent(enriched.bookId) { cached ->
                cached.copy(lastReadAt = maxOf(cached.lastReadAt, enriched.endedAt))
            }
        }
    }

    /**
     * 获取或按需从本地归档提取内容寻址封面（`covers/{coverHash}.webp`），并回写 [CoverProbeState] 与一级缓存。
     * 处于 [CoverProbeState.MISSING] 的书籍直接短路，避免重复解压探测。
     */
    suspend fun getOrExtractCoverFile(bookId: Long): File? = withContext(ioDispatcher) {
        val cachedBook = cache.getBook(bookId)
        if (cachedBook?.coverProbeState == CoverProbeState.MISSING) return@withContext null
        val cachedPath = cachedBook?.coverPath
        if (cachedPath != null) {
            val cachedFile = File(context.filesDir, cachedPath)
            if (cachedFile.isFile && cachedFile.length() > 0L) {
                if (cachedBook.coverProbeState == CoverProbeState.READY) {
                    return@withContext cachedFile
                }
            }
        }

        val row = bookDao.getBookById(bookId) ?: return@withContext null
        val book = row.book
        val source = row.source
        if (book.coverProbeState == CoverProbeState.MISSING) return@withContext null

        val recordedPath = book.coverPath
        if (recordedPath != null) {
            val recordedFile = File(context.filesDir, recordedPath)
            if (recordedFile.isFile && recordedFile.length() > 0L) {
                val resolvedHash = book.coverHash?.takeIf(BookStorageHelper::isValidCoverHash)
                    ?: BookStorageHelper.computeCoverHash(recordedFile)
                val existingProfile = validCoverProfileForEntity(book.coverColorJson, resolvedHash)
                if (book.coverProbeState != CoverProbeState.READY || book.coverHash != resolvedHash || existingProfile == null) {
                    val profile = existingProfile ?: analyzeCoverProfileIfPossible(recordedFile, resolvedHash)
                    updateCoverState(
                        bookId = book.id,
                        coverPath = recordedPath,
                        coverHash = resolvedHash,
                        coverUpdatedAt = book.coverUpdatedAt.takeIf { it > 0L } ?: clock(),
                        coverProbeState = CoverProbeState.READY,
                        coverColorProfile = profile,
                    )
                }
                return@withContext recordedFile
            }
        }

        val recordedHash = book.coverHash?.takeIf(BookStorageHelper::isValidCoverHash)
        if (recordedHash != null) {
            val hashPath = BookStorageHelper.resolveCoverRelativePathByHash(recordedHash)
            val hashFile = File(context.filesDir, hashPath)
            if (hashFile.isFile && hashFile.length() > 0L) {
                val profile = validCoverProfileForEntity(book.coverColorJson, recordedHash)
                    ?: analyzeCoverProfileIfPossible(hashFile, recordedHash)
                updateCoverState(
                    bookId = book.id,
                    coverPath = hashPath,
                    coverHash = recordedHash,
                    coverUpdatedAt = book.coverUpdatedAt.takeIf { it > 0L } ?: clock(),
                    coverProbeState = CoverProbeState.READY,
                    coverColorProfile = profile,
                )
                return@withContext hashFile
            }
        }

        val localFileUri = source?.localFileUri?.takeIf(String::isNotBlank)
        val format = source?.format.orEmpty()
        if (localFileUri == null) {
            return@withContext null
        }
        val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, localFileUri)
        if (sandboxFile != null && !sandboxFile.isFile) {
            return@withContext null
        }

        if (!BookFormat.isArchiveFormat(format)) {
            updateCoverState(book.id, null, null, book.coverUpdatedAt, CoverProbeState.MISSING)
            return@withContext null
        }

        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val stagingFile = File.createTempFile(
            "extract_${book.id}_",
            BookStorageHelper.TEMP_FILE_SUFFIX,
            coversDir
        )
        try {
            val rawCoverBytes = try {
                BookArchiveOpener.open(context, localFileUri, format).use { archive ->
                    archive.readCoverBytes()
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                return@withContext null
            }
            if (rawCoverBytes != null && rawCoverBytes.isNotEmpty()) {
                val encoded = runCatching {
                    BookStorageHelper.writeNormalizedCover(rawCoverBytes, stagingFile)
                    true
                }.getOrDefault(false)
                if (encoded && stagingFile.isFile && stagingFile.length() > 0L) {
                    val committed = BookStorageHelper.commitContentAddressedCover(context, stagingFile)
                    if (committed != null) {
                        val (coverHash, relativePath) = committed
                        val coverFile = File(context.filesDir, relativePath)
                        val profile = analyzeCoverProfileIfPossible(coverFile, coverHash)
                        updateCoverState(
                            bookId = book.id,
                            coverPath = relativePath,
                            coverHash = coverHash,
                            coverUpdatedAt = clock(),
                            coverProbeState = CoverProbeState.READY,
                            coverColorProfile = profile,
                        )
                        return@withContext coverFile
                    }
                    return@withContext null
                }
            }
        } finally {
            if (stagingFile.exists()) {
                stagingFile.delete()
            }
        }

        updateCoverState(book.id, null, null, book.coverUpdatedAt, CoverProbeState.MISSING)
        null
    }

    suspend fun updateCoverState(
        bookId: Long,
        coverPath: String?,
        coverHash: String?,
        coverUpdatedAt: Long = clock(),
        coverProbeState: CoverProbeState,
        coverColorProfile: CoverColorProfile? = null,
    ) = withContext(ioDispatcher) {
        val encodedProfile = coverColorProfile?.takeIf {
            !coverPath.isNullOrBlank() && !coverHash.isNullOrBlank() && it.coverHash == coverHash
        }
        val updatedRows = bookDao.updateCoverState(
            id = bookId,
            coverPath = coverPath,
            coverHash = coverHash,
            coverUpdatedAt = coverUpdatedAt,
            coverProbeState = coverProbeState,
            coverColorJson = encodedProfile?.encode(),
        )
        if (updatedRows > 0) {
            cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(
                    coverPath = coverPath,
                    coverHash = coverHash,
                    coverUpdatedAt = coverUpdatedAt,
                    coverProbeState = coverProbeState,
                    coverColorProfile = encodedProfile,
                )
            }
            coverBitmapCache.remove(bookId)
            backdropBitmapCache.remove(bookId)
        }
    }

    suspend fun persistCoverColorProfile(bookId: Long, profile: CoverColorProfile) {
        persistCoverColorProfiles(mapOf(bookId to profile))
    }

    suspend fun persistCoverColorProfiles(profilesByBookId: Map<Long, CoverColorProfile>) = withContext(ioDispatcher) {
        if (profilesByBookId.isEmpty()) return@withContext
        val updatedEntries = ArrayList<Pair<Long, CoverColorProfile>>(profilesByBookId.size)
        db.withTransaction {
            for ((bookId, profile) in profilesByBookId) {
                if (bookId <= 0L || profile.coverHash.isBlank()) continue
                val rows = bookDao.updateCoverColorIfHashMatches(
                    id = bookId,
                    coverHash = profile.coverHash,
                    coverColorJson = profile.encode(),
                )
                if (rows > 0) {
                    updatedEntries.add(bookId to profile)
                }
            }
        }
        for ((bookId, profile) in updatedEntries) {
            cache.updateBookIfPresent(bookId) { cached ->
                if (cached.coverHash == profile.coverHash) {
                    cached.copy(coverColorProfile = profile)
                } else {
                    cached
                }
            }
        }
    }

    private fun validCoverProfileForEntity(rawJson: String?, coverHash: String): CoverColorProfile? =
        CoverColorProfile.decode(rawJson)?.takeIf {
            it.version == CoverColorProfile.CURRENT_VERSION && it.coverHash == coverHash
        }

    private fun analyzeCoverProfileIfPossible(coverFile: File?, coverHash: String?): CoverColorProfile? {
        if (coverFile == null || coverHash.isNullOrBlank()) return null
        if (!coverFile.isFile || coverFile.length() <= 0L) return null
        val analyzer = coverColorAnalyzer ?: AppDataRegistry.config.analyzeCoverColor ?: return null
        return runCatching { analyzer(coverFile, coverHash) }.getOrNull()
    }

    suspend fun readCoverBytes(bookId: Long): ByteArray? = withContext(ioDispatcher) {
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * 使用本地图片 URI 替换书籍封面，按内容哈希原子落盘并清理无引用的旧封面文件。
     */
    suspend fun replaceBookCoverFromUri(bookId: Long, sourceUri: Uri): Result<Book> = withContext(ioDispatcher) {
        replaceBookCoverInternal(bookId) { stagingFile ->
            val source = ImageDecoder.createSource(context.contentResolver, sourceUri)
            BookStorageHelper.writeNormalizedCover(source, stagingFile)
        }
    }

    /**
     * 使用原始图片字节流（书内插画、网络抓取或剪贴板图像）替换书籍封面。
     */
    suspend fun replaceBookCoverFromBytes(bookId: Long, rawBytes: ByteArray): Result<Book> = withContext(ioDispatcher) {
        if (rawBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty image bytes"))
        }
        replaceBookCoverInternal(bookId) { stagingFile ->
            BookStorageHelper.writeNormalizedCover(rawBytes, stagingFile)
        }
    }

    /**
     * 恢复书籍原始封面：本地归档格式重新提取内嵌封面；非归档或无本地源文件则清空自定义封面。
     */
    suspend fun restoreOriginalBookCover(bookId: Long): Result<Book> = withContext(ioDispatcher) {
        runCatching {
            val book = getBook(bookId)
                ?: throw IllegalStateException("Book $bookId not found")
            val previousHash = book.coverHash
            val previousPath = book.coverPath
            val now = clock()

            if (!book.hasLocalSource || !BookFormat.isArchiveFormat(book.format)) {
                updateCoverState(bookId, null, null, now, CoverProbeState.MISSING)
                cleanupCoverIfUnused(previousHash, previousPath)
                return@runCatching book.copy(
                    coverPath = null,
                    coverHash = null,
                    coverUpdatedAt = now,
                    coverProbeState = CoverProbeState.MISSING,
                    coverColorProfile = null,
                )
            }

            val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
            val stagingFile = File.createTempFile("restore_${bookId}_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
            try {
                val rawCoverBytes = BookArchiveOpener.open(context, book.fileUri, book.format).use { archive ->
                    archive.readCoverBytes()
                }
                if (rawCoverBytes != null && rawCoverBytes.isNotEmpty()) {
                    BookStorageHelper.writeNormalizedCover(rawCoverBytes, stagingFile)
                    val (nextHash, nextRelativePath) = BookStorageHelper.commitContentAddressedCover(context, stagingFile)
                        ?: throw IOException("Failed to commit restored cover file")
                    val nextCoverFile = File(context.filesDir, nextRelativePath)
                    val nextProfile = analyzeCoverProfileIfPossible(nextCoverFile, nextHash)
                    updateCoverState(bookId, nextRelativePath, nextHash, now, CoverProbeState.READY, nextProfile)
                    if (previousHash != nextHash) {
                        cleanupCoverIfUnused(previousHash, previousPath)
                    }
                    book.copy(
                        coverPath = nextRelativePath,
                        coverHash = nextHash,
                        coverUpdatedAt = now,
                        coverProbeState = CoverProbeState.READY,
                        coverColorProfile = nextProfile,
                    )
                } else {
                    updateCoverState(bookId, null, null, now, CoverProbeState.MISSING)
                    cleanupCoverIfUnused(previousHash, previousPath)
                    book.copy(
                        coverPath = null,
                        coverHash = null,
                        coverUpdatedAt = now,
                        coverProbeState = CoverProbeState.MISSING,
                        coverColorProfile = null,
                    )
                }
            } finally {
                if (stagingFile.exists()) {
                    stagingFile.delete()
                }
            }
        }
    }

    private suspend fun replaceBookCoverInternal(
        bookId: Long,
        writeStaging: (File) -> Unit
    ): Result<Book> = runCatching {
        val book = getBook(bookId)
            ?: throw IllegalStateException("Book $bookId not found")
        val previousHash = book.coverHash
        val previousPath = book.coverPath
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val stagingFile = File.createTempFile("replace_${bookId}_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
        val committed = try {
            writeStaging(stagingFile)
            BookStorageHelper.commitContentAddressedCover(context, stagingFile)
                ?: throw IOException("Failed to commit custom cover file")
        } finally {
            if (stagingFile.exists()) {
                stagingFile.delete()
            }
        }
        val (nextHash, nextRelativePath) = committed
        val nextCoverFile = File(context.filesDir, nextRelativePath)
        val nextProfile = analyzeCoverProfileIfPossible(nextCoverFile, nextHash)
        val now = clock()
        updateCoverState(bookId, nextRelativePath, nextHash, now, CoverProbeState.READY, nextProfile)
        if (previousHash != nextHash) {
            cleanupCoverIfUnused(previousHash, previousPath)
        }
        book.copy(
            coverPath = nextRelativePath,
            coverHash = nextHash,
            coverUpdatedAt = now,
            coverProbeState = CoverProbeState.READY,
            coverColorProfile = nextProfile,
        )
    }

    private suspend fun cleanupCoverIfUnused(coverHash: String?, coverPath: String?) {
        if (coverPath.isNullOrBlank()) return
        val remaining = if (!coverHash.isNullOrBlank()) bookDao.countBooksByCoverHash(coverHash) else 0
        BookStorageHelper.deleteCoverFileIfUnused(context, coverPath, remaining)
    }

    fun peekCoverBitmaps(bookId: Long): CoverBitmapBundle? = coverBitmapCache.get(bookId)

    fun peekBackdropBitmap(bookId: Long): Bitmap? {
        backdropBitmapCache.get(bookId)?.takeIf { !it.isRecycled }?.let { return it }
        return coverBitmapCache.get(bookId)?.backdrop?.takeIf { !it.isRecycled }
    }

    /**
     * 仅解码 96px 预模糊背景位图并写入独立轻量缓存，避免详情页背景加载附带全屏封面大图解码。
     */
    suspend fun loadBackdropBitmap(bookId: Long): Bitmap? = withContext(ioDispatcher) {
        peekBackdropBitmap(bookId)?.let { return@withContext it }
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        val coverBytes = runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        createPreblurredBackdropBitmap(coverBytes)?.also { backdrop ->
            backdropBitmapCache.put(bookId, backdrop)
        }
    }

    suspend fun loadCoverBitmaps(bookId: Long, reqWidth: Int, reqHeight: Int): CoverBitmapBundle? = withContext(ioDispatcher) {
        coverBitmapCache.get(bookId)?.let { cached ->
            if (cached.satisfies(reqWidth, reqHeight)) {
                return@withContext cached
            }
        }
        val file = getOrExtractCoverFile(bookId) ?: return@withContext null
        val coverBytes = runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        val decoded = BookStorageHelper.decodeSampledBitmap(coverBytes, reqWidth, reqHeight) ?: return@withContext null
        val backdrop = backdropBitmapCache.get(bookId)?.takeIf { !it.isRecycled }
            ?: createPreblurredBackdropBitmap(coverBytes)?.also { backdropBitmapCache.put(bookId, it) }
            ?: return@withContext null
        CoverBitmapBundle(
            cover = decoded,
            backdrop = backdrop,
            requestedWidth = reqWidth,
            requestedHeight = reqHeight
        ).also { bundle ->
            coverBitmapCache.put(bookId, bundle)
        }
    }

    suspend fun loadCoverBitmap(bookId: Long, reqWidth: Int, reqHeight: Int): Bitmap? {
        return loadCoverBitmaps(bookId, reqWidth, reqHeight)?.cover
    }

    private fun createPreblurredBackdropBitmap(coverBytes: ByteArray): Bitmap? {
        val decoded = BookStorageHelper.decodeSampledBitmap(
            bytes = coverBytes,
            reqWidth = BACKDROP_MAX_DIMENSION_PX,
            reqHeight = BACKDROP_MAX_DIMENSION_PX,
            allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
            mutable = true
        ) ?: return null
        val working = if (decoded.config == Bitmap.Config.ARGB_8888 && decoded.isMutable) {
            decoded
        } else {
            val copy = decoded.copy(Bitmap.Config.ARGB_8888, true)
            decoded.recycle()
            copy
        }
        stackBlurInPlace(working, BACKDROP_STACK_BLUR_RADIUS)
        return working
    }

    suspend fun getChapterSnippet(
        bookId: Long,
        chapterIndex: Int,
        maxLength: Int = DEFAULT_SNIPPET_MAX_LENGTH
    ): String = withContext(ioDispatcher) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext ""

        if (!book.hasLocalSource && book.isOnlineStreamable) {
            val remoteChapterId = OnlineTocMapper.extractRemoteChapterId(chapter) ?: return@withContext ""
            val content = AppDataRegistry.onlineChapterAssetLoader(context)
                .readCachedChapterContent(book.bookUuid, remoteChapterId, isEphemeral = false)
                ?: return@withContext ""
            return@withContext OnlineChapterBundleFormatter.extractSnippet(content, maxLength)
        }

        if (BookFormat.isArchiveFormat(book.format)) {
            val paths = chapter.resourcePaths.ifEmpty {
                listOf(chapter.primaryResourcePath)
            }
            if (paths.isEmpty()) return@withContext ""
            BookSessionPool.withSession(context, book) { session ->
                val archive = session.resolveArchive() ?: return@withSession ""
                archive.extractChapterSnippet(paths, maxLength)
            }
        } else {
            BookSessionPool.withSession(context, book) { session ->
                session.loadTxtChapterSnippet(chapter, maxLength)
            }
        }
    }

    suspend fun getChapterBlocks(
        bookId: Long,
        chapterIndex: Int
    ): List<String> = withContext(ioDispatcher) {
        val (book, chapter) = resolveBookAndChapter(bookId, chapterIndex) ?: return@withContext emptyList()
        if (chapter.isCover) return@withContext emptyList()

        if (!book.hasLocalSource && book.isOnlineStreamable) {
            val remoteChapterId = OnlineTocMapper.extractRemoteChapterId(chapter) ?: return@withContext emptyList()
            val (extensionId, workId) = book.parseOnlineExtensionKey() ?: return@withContext emptyList()
            val loader = AppDataRegistry.onlineChapterAssetLoader(context)
            val content = runCatching {
                loader.loadChapterContent(
                    extensionId = extensionId,
                    workId = workId,
                    bookId = bookId,
                    bookUuid = book.bookUuid,
                    chapterId = remoteChapterId,
                    chapterIndex = chapter.index,
                    fallbackTitle = chapter.title,
                    isEphemeral = false,
                )
            }.getOrNull() ?: return@withContext emptyList()
            return@withContext OnlineChapterBundleFormatter.extractBlocks(content)
        }

        if (BookFormat.isArchiveFormat(book.format)) {
            BookSessionPool.withSession(context, book) { session ->
                val archive = session.resolveArchive() ?: return@withSession emptyList()
                archive.extractChapterBlocks(chapter)
            }
        } else {
            BookSessionPool.withSession(context, book) { session ->
                session.extractTxtChapterBlocks(chapter)
            }
        }
    }

    data class BookSearchIndexBatch(
        val groups: List<ChapterSearchGroup>,
        val totalMatchCount: Int,
        val skippedUncachedChapters: Int = 0,
        val cachedChapterCount: Int = 0
    )

    private class SearchScanAccumulator(
        val effectiveQuery: String,
        val options: BookSearchOptions,
        val conversionMode: ChineseConversionMode,
        val priorityChapterIndex: Int,
        private val onProgress: ((BookSearchIndexBatch) -> Unit)?
    ) {
        val groups = ArrayList<ChapterSearchGroup>()
        var runningTotalMatches = 0
        var skippedUncached = 0
        var cachedCount = 0
        private var lastEmitMs = 0L
        private var lastEmittedMatches = -1
        private var lastEmittedGroups = -1
        private var lastEmittedSkipped = -1
        private var lastEmittedCached = -1

        fun shouldMaterialize(scanIdx: Int, chapterIndex: Int): Boolean =
            (scanIdx == 0 && chapterIndex == priorityChapterIndex) ||
                runningTotalMatches <= BookSearchNavigator.EAGER_MATERIALIZE_THRESHOLD

        fun record(chapter: Chapter, blocks: List<String>?, materializeMatches: Boolean) {
            if (blocks.isNullOrEmpty()) return
            val displayTitle = ChineseScriptConverter.convertText(chapter.title, conversionMode)
            if (materializeMatches) {
                val matches = BookSearchSnippetExtractor.findMatchesInBlocks(
                    chapterIndex = chapter.index,
                    chapterTitle = displayTitle,
                    blocks = blocks,
                    query = effectiveQuery,
                    options = options
                )
                if (matches.isNotEmpty()) {
                    runningTotalMatches += matches.size
                    groups.add(
                        ChapterSearchGroup(
                            chapterIndex = chapter.index,
                            chapterTitle = displayTitle,
                            matchCount = matches.size,
                            matches = matches
                        )
                    )
                }
            } else {
                val count = BookSearchMatcher.countMatchesInBlocks(blocks, effectiveQuery, options)
                if (count > 0) {
                    runningTotalMatches += count
                    groups.add(
                        ChapterSearchGroup(
                            chapterIndex = chapter.index,
                            chapterTitle = displayTitle,
                            matchCount = count,
                            matches = null
                        )
                    )
                }
            }
        }

        fun emitIfDue(force: Boolean = false) {
            if (onProgress == null) return
            val hasVisibleDelta = runningTotalMatches != lastEmittedMatches ||
                groups.size != lastEmittedGroups ||
                skippedUncached != lastEmittedSkipped ||
                cachedCount != lastEmittedCached
            if (!hasVisibleDelta) return
            val now = SystemClock.elapsedRealtime()
            if (!force && now - lastEmitMs < SEARCH_PROGRESS_EMIT_INTERVAL_MS) return
            lastEmitMs = now
            lastEmittedMatches = runningTotalMatches
            lastEmittedGroups = groups.size
            lastEmittedSkipped = skippedUncached
            lastEmittedCached = cachedCount
            val (indexed, totalHits) = BookSearchNavigator.withPrefixSums(groups)
            onProgress.invoke(
                BookSearchIndexBatch(
                    groups = indexed,
                    totalMatchCount = totalHits,
                    skippedUncachedChapters = skippedUncached,
                    cachedChapterCount = cachedCount
                )
            )
        }

        fun buildFinal(): BookSearchIndexBatch {
            val (finalGroups, finalTotalMatches) = BookSearchNavigator.withPrefixSums(groups)
            return BookSearchIndexBatch(
                groups = finalGroups,
                totalMatchCount = finalTotalMatches,
                skippedUncachedChapters = skippedUncached,
                cachedChapterCount = cachedCount
            )
        }
    }

    suspend fun searchBookIndex(
        book: Book,
        chapters: List<Chapter>,
        query: String,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
        priorityChapterIndex: Int = 0,
        isEphemeralOnline: Boolean = false,
        onProgress: ((BookSearchIndexBatch) -> Unit)? = null
    ): BookSearchIndexBatch = withContext(ioDispatcher) {
        val trimmed = query.trim()
        val scanIndices = if (trimmed.isEmpty() || chapters.isEmpty()) {
            IntArray(0)
        } else {
            BookSearchNavigator.buildScanOrder(chapters.size, options.scope, priorityChapterIndex)
        }
        if (scanIndices.isEmpty()) {
            return@withContext BookSearchIndexBatch(emptyList(), 0)
        }

        val acc = SearchScanAccumulator(
            effectiveQuery = ChineseScriptConverter.convertText(trimmed, conversionMode),
            options = options,
            conversionMode = conversionMode,
            priorityChapterIndex = priorityChapterIndex,
            onProgress = onProgress
        )

        when {
            !book.hasLocalSource && book.isOnlineStreamable ->
                scanOnlineSearchChapters(book, chapters, scanIndices, isEphemeralOnline, acc)
            BookFormat.isArchiveFormat(book.format) ->
                scanArchiveSearchChapters(book, chapters, scanIndices, acc)
            else ->
                scanTxtSearchChapters(book, chapters, scanIndices, acc)
        }
        acc.buildFinal()
    }

    private suspend fun scanOnlineSearchChapters(
        book: Book,
        chapters: List<Chapter>,
        scanIndices: IntArray,
        isEphemeralOnline: Boolean,
        acc: SearchScanAccumulator
    ) {
        val loader = AppDataRegistry.onlineChapterAssetLoader(context)
        for (scanIdx in scanIndices.indices) {
            currentCoroutineContext().ensureActive()
            val chapter = chapters[scanIndices[scanIdx]]
            val remoteChapterId = OnlineTocMapper.extractRemoteChapterId(chapter)
            val cachedContent = remoteChapterId?.let {
                loader.readCachedChapterContent(book.bookUuid, it, isEphemeral = isEphemeralOnline)
            }
            if (cachedContent == null) {
                acc.skippedUncached++
            } else {
                acc.cachedCount++
                val blocks = OnlineChapterBundleFormatter.extractSearchBlocks(
                    content = cachedContent,
                    conversionMode = acc.conversionMode
                )
                acc.record(chapter, blocks, acc.shouldMaterialize(scanIdx, chapter.index))
            }
            acc.emitIfDue(force = scanIdx == 0 && acc.runningTotalMatches > 0)
        }
    }

    private suspend fun scanArchiveSearchChapters(
        book: Book,
        chapters: List<Chapter>,
        scanIndices: IntArray,
        acc: SearchScanAccumulator
    ) {
        BookSessionPool.withSession(context, book) { session ->
            val archive = session.resolveArchive() ?: return@withSession
            val targetChapters = scanIndices.map { chapters[it] }
            val nativeGroups = archive.searchChapters(
                chapters = targetChapters,
                query = acc.effectiveQuery,
                options = acc.options,
                conversionMode = acc.conversionMode,
                materializeAll = false,
                eagerMaterializeThreshold = BookSearchNavigator.EAGER_MATERIALIZE_THRESHOLD,
                priorityChapterIndex = acc.priorityChapterIndex,
            )
            if (nativeGroups != null) {
                for (group in nativeGroups) {
                    acc.groups.add(group)
                    acc.runningTotalMatches += group.matchCount
                }
                acc.emitIfDue(force = acc.runningTotalMatches > 0)
                return@withSession
            }
            for (scanIdx in scanIndices.indices) {
                currentCoroutineContext().ensureActive()
                val chapter = chapters[scanIndices[scanIdx]]
                val blocks = resolveArchiveSearchBlocks(
                    session = session,
                    archive = archive,
                    chapter = chapter,
                    conversionMode = acc.conversionMode
                )
                acc.record(chapter, blocks, acc.shouldMaterialize(scanIdx, chapter.index))
                acc.emitIfDue(force = scanIdx == 0 && acc.runningTotalMatches > 0)
            }
        }
    }

    private suspend fun scanTxtSearchChapters(
        book: Book,
        chapters: List<Chapter>,
        scanIndices: IntArray,
        acc: SearchScanAccumulator
    ) {
        val targetChapters = scanIndices.map { chapters[it] }
        BookSessionPool.withSession(context, book) { session ->
            val nativeGroups = session.searchTxtChapters(
                chapters = targetChapters,
                query = acc.effectiveQuery,
                options = acc.options,
                conversionMode = acc.conversionMode,
                materializeAll = false,
                eagerMaterializeThreshold = BookSearchNavigator.EAGER_MATERIALIZE_THRESHOLD,
                priorityChapterIndex = acc.priorityChapterIndex,
            ) ?: searchTxtNativeOrNull(
                book = book,
                chapters = targetChapters,
                query = acc.effectiveQuery,
                options = acc.options,
                conversionMode = acc.conversionMode,
                materializeAll = false,
                priorityChapterIndex = acc.priorityChapterIndex,
            )
            if (nativeGroups != null) {
                for (group in nativeGroups) {
                    acc.groups.add(group)
                    acc.runningTotalMatches += group.matchCount
                }
                acc.emitIfDue(force = acc.runningTotalMatches > 0)
                return@withSession
            }
            val channel = session.resolveTxtChannel() ?: return@withSession
            for (scanIdx in scanIndices.indices) {
                currentCoroutineContext().ensureActive()
                val chapter = chapters[scanIndices[scanIdx]]
                val blocks = resolveTxtSearchBlocks(
                    session = session,
                    channel = channel,
                    charsetName = book.charset,
                    chapter = chapter,
                    conversionMode = acc.conversionMode
                )
                acc.record(chapter, blocks, acc.shouldMaterialize(scanIdx, chapter.index))
                acc.emitIfDue(force = scanIdx == 0 && acc.runningTotalMatches > 0)
            }
        }
    }

    suspend fun loadChapterSearchMatches(
        book: Book,
        chapter: Chapter,
        query: String,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
        isEphemeralOnline: Boolean = false
    ): List<BookSearchMatch> = loadChaptersSearchMatches(
        book = book,
        chapters = listOf(chapter),
        query = query,
        options = options,
        conversionMode = conversionMode,
        isEphemeralOnline = isEphemeralOnline
    )[chapter.index].orEmpty()

    private data class ChapterMatchLoadRequest(
        val effectiveQuery: String,
        val options: BookSearchOptions,
        val conversionMode: ChineseConversionMode,
        val isEphemeralOnline: Boolean
    )

    suspend fun loadChaptersSearchMatches(
        book: Book,
        chapters: List<Chapter>,
        query: String,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
        isEphemeralOnline: Boolean = false
    ): Map<Int, List<BookSearchMatch>> = withContext(ioDispatcher) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || chapters.isEmpty()) return@withContext emptyMap()
        val request = ChapterMatchLoadRequest(
            effectiveQuery = ChineseScriptConverter.convertText(trimmed, conversionMode),
            options = options,
            conversionMode = conversionMode,
            isEphemeralOnline = isEphemeralOnline
        )
        val results = LinkedHashMap<Int, List<BookSearchMatch>>(chapters.size)
        when {
            !book.hasLocalSource && book.isOnlineStreamable ->
                loadOnlineChaptersSearchMatches(book, chapters, request, results)
            BookFormat.isArchiveFormat(book.format) ->
                loadArchiveChaptersSearchMatches(book, chapters, request, results)
            else ->
                loadTxtChaptersSearchMatches(book, chapters, request, results)
        }
        results
    }

    private suspend fun loadOnlineChaptersSearchMatches(
        book: Book,
        chapters: List<Chapter>,
        request: ChapterMatchLoadRequest,
        out: MutableMap<Int, List<BookSearchMatch>>
    ) {
        val loader = AppDataRegistry.onlineChapterAssetLoader(context)
        for (chapter in chapters) {
            currentCoroutineContext().ensureActive()
            if (chapter.isCover) continue
            val remoteChapterId = OnlineTocMapper.extractRemoteChapterId(chapter)
            val cachedContent = remoteChapterId?.let {
                loader.readCachedChapterContent(book.bookUuid, it, isEphemeral = request.isEphemeralOnline)
            }
            val blocks = cachedContent?.let {
                OnlineChapterBundleFormatter.extractSearchBlocks(it, conversionMode = request.conversionMode)
            }
            out[chapter.index] = findChapterMatchesFromBlocks(chapter, blocks, request)
        }
    }

    private suspend fun loadArchiveChaptersSearchMatches(
        book: Book,
        chapters: List<Chapter>,
        request: ChapterMatchLoadRequest,
        out: MutableMap<Int, List<BookSearchMatch>>
    ) {
        BookSessionPool.withSession(context, book) { session ->
            val targetChapters = chapters.filterNot { it.isCover }
            if (targetChapters.isEmpty()) return@withSession
            val archive = session.resolveArchive() ?: return@withSession
            val nativeGroups = archive.searchChapters(
                chapters = targetChapters,
                query = request.effectiveQuery,
                options = request.options,
                conversionMode = request.conversionMode,
                materializeAll = true,
                eagerMaterializeThreshold = Int.MAX_VALUE,
                priorityChapterIndex = targetChapters.first().index,
            )
            if (nativeGroups != null) {
                for (ch in targetChapters) out[ch.index] = emptyList()
                for (group in nativeGroups) {
                    out[group.chapterIndex] = group.matches.orEmpty()
                }
                return@withSession
            }
            for (chapter in targetChapters) {
                currentCoroutineContext().ensureActive()
                val blocks = session.getCachedSearchBlocks(chapter.index, request.conversionMode) ?: run {
                    archive.extractChapterBlocks(chapter, request.conversionMode).also {
                        session.putCachedSearchBlocks(chapter.index, request.conversionMode, it)
                    }
                }
                out[chapter.index] = findChapterMatchesFromBlocks(chapter, blocks, request)
            }
        }
    }

    private suspend fun loadTxtChaptersSearchMatches(
        book: Book,
        chapters: List<Chapter>,
        request: ChapterMatchLoadRequest,
        out: MutableMap<Int, List<BookSearchMatch>>
    ) {
        val targetChapters = chapters.filterNot { it.isCover }
        if (targetChapters.isEmpty()) return
        BookSessionPool.withSession(context, book) { session ->
            val nativeGroups = session.searchTxtChapters(
                chapters = targetChapters,
                query = request.effectiveQuery,
                options = request.options,
                conversionMode = request.conversionMode,
                materializeAll = true,
                eagerMaterializeThreshold = Int.MAX_VALUE,
                priorityChapterIndex = targetChapters.first().index,
            ) ?: searchTxtNativeOrNull(
                book = book,
                chapters = targetChapters,
                query = request.effectiveQuery,
                options = request.options,
                conversionMode = request.conversionMode,
                materializeAll = true,
                priorityChapterIndex = targetChapters.first().index,
            )
            if (nativeGroups != null) {
                for (ch in targetChapters) out[ch.index] = emptyList()
                for (group in nativeGroups) {
                    out[group.chapterIndex] = group.matches.orEmpty()
                }
                return@withSession
            }
            val channel = session.resolveTxtChannel() ?: return@withSession
            for (chapter in targetChapters) {
                currentCoroutineContext().ensureActive()
                val blocks = resolveTxtSearchBlocks(session, channel, book.charset, chapter, request.conversionMode)
                out[chapter.index] = findChapterMatchesFromBlocks(chapter, blocks, request)
            }
        }
    }

    private fun searchTxtNativeOrNull(
        book: Book,
        chapters: List<Chapter>,
        query: String,
        options: BookSearchOptions,
        conversionMode: ChineseConversionMode,
        materializeAll: Boolean,
        priorityChapterIndex: Int,
    ): List<ChapterSearchGroup>? {
        val uri = book.fileUri
        if (uri.isBlank() || chapters.isEmpty()) return null
        val ffiChapters = chapters.map { it.toFfi() }
        val ffiMode = conversionMode.toFfi()
        val threshold = if (materializeAll) Int.MAX_VALUE else BookSearchNavigator.EAGER_MATERIALIZE_THRESHOLD
        val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, uri)
        if (sandboxFile != null && sandboxFile.isFile) {
            return runCatching {
                searchTxtFile(
                    path = sandboxFile.absolutePath,
                    charsetName = book.charset,
                    chapters = ffiChapters,
                    query = query,
                    matchCase = options.matchCase,
                    wholeWord = options.wholeWord,
                    conversionMode = ffiMode,
                    materializeAll = materializeAll,
                    eagerMaterializeThreshold = threshold,
                    priorityChapterIndex = priorityChapterIndex,
                ).map { it.toDomain() }
            }.getOrNull()
        }
        return runCatching {
            BookStorageHelper.openFileDescriptor(context, uri).use { pfd ->
                val dupFd = pfd.dup().detachFd()
                if (dupFd < 0) return@use null
                searchTxtFd(
                    fd = dupFd,
                    charsetName = book.charset,
                    chapters = ffiChapters,
                    query = query,
                    matchCase = options.matchCase,
                    wholeWord = options.wholeWord,
                    conversionMode = ffiMode,
                    materializeAll = materializeAll,
                    eagerMaterializeThreshold = threshold,
                    priorityChapterIndex = priorityChapterIndex,
                ).map { it.toDomain() }
            }
        }.getOrNull()
    }

    private fun findChapterMatchesFromBlocks(
        chapter: Chapter,
        blocks: List<String>?,
        request: ChapterMatchLoadRequest
    ): List<BookSearchMatch> {
        if (blocks.isNullOrEmpty()) return emptyList()
        val displayTitle = ChineseScriptConverter.convertText(chapter.title, request.conversionMode)
        return BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = chapter.index,
            chapterTitle = displayTitle,
            blocks = blocks,
            query = request.effectiveQuery,
            options = request.options
        )
    }

    private fun resolveArchiveSearchBlocks(
        session: BookSession,
        archive: BookArchive,
        chapter: Chapter,
        conversionMode: ChineseConversionMode
    ): List<String> {
        session.getCachedSearchBlocks(chapter.index, conversionMode)?.let { return it }
        val extracted = archive.extractChapterBlocks(
            chapter = chapter,
            conversionMode = conversionMode
        )
        session.putCachedSearchBlocks(chapter.index, conversionMode, extracted)
        return extracted
    }

    private fun resolveTxtSearchBlocks(
        session: BookSession,
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter,
        conversionMode: ChineseConversionMode
    ): List<String> {
        session.getCachedSearchBlocks(chapter.index, conversionMode)?.let { return it }
        val extracted = TxtParser.extractSearchBlocks(channel, charsetName, chapter, conversionMode)
        session.putCachedSearchBlocks(chapter.index, conversionMode, extracted)
        return extracted
    }

    private fun shouldThrottleProgressPersist(
        bookId: Long,
        progress: ReadingProgress,
        now: Long
    ): Boolean {
        val lastSaved = cache.getLastPersistedProgress(bookId) ?: return false
        val lastTime = cache.getLastPersistedTime(bookId)
        if (now < lastTime || now - lastTime >= PROGRESS_THROTTLE_WINDOW_MS) {
            return false
        }

        val sameChapter = lastSaved.resumeChapterIndex == progress.resumeChapterIndex &&
            lastSaved.readChapterIndex == progress.readChapterIndex &&
            lastSaved.completedAt == progress.completedAt
        val offsetDiff = abs(lastSaved.resumeCharOffset - progress.resumeCharOffset)
        val progressDiff = abs(lastSaved.resumeChapterProgress - progress.resumeChapterProgress)

        return sameChapter &&
            offsetDiff < PROGRESS_MIN_CHAR_OFFSET_DELTA &&
            progressDiff < PROGRESS_MIN_CHAPTER_PROGRESS_DELTA
    }

    private fun deleteSandboxBookFile(source: BookSourceEntity?) {
        val fileUri = source?.localFileUri?.takeIf(String::isNotBlank) ?: return
        runCatching {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            if (sandboxFile != null && sandboxFile.exists()) {
                sandboxFile.delete()
            }
        }
    }

    private suspend fun resolveBookAndChapter(bookId: Long, chapterIndex: Int): Pair<Book, Chapter>? {
        val book = cache.getBook(bookId)
            ?: bookDao.getBookById(bookId)?.toDomain()?.also { cache.putBook(it, includesManifest = false) }
            ?: return null
        if (!book.isReadable) return null
        val chapter = cache.getChapters(bookId)?.getOrNull(chapterIndex)
            ?: bookDao.getChapter(bookId, chapterIndex)?.toDomain()
            ?: return null
        return book to chapter
    }
}

internal data class PersistedProgressSnapshot(
    val progress: ReadingProgress,
    val timestamp: Long
)

internal data class BookCacheEntry(
    val book: Book? = null,
    val includesManifest: Boolean = false,
    val chapters: List<Chapter>? = null,
    val progress: ReadingProgress? = null,
    val lastPersisted: PersistedProgressSnapshot? = null
)

/**
 * 图书主表、伴生清单、章节列表与阅读进度的一级内存热缓存。
 */
internal class BookMemoryCache {

    private val entries = ConcurrentHashMap<Long, BookCacheEntry>()

    fun getEntry(bookId: Long): BookCacheEntry? = entries[bookId]

    fun getBook(bookId: Long): Book? = entries[bookId]?.book

    fun getAllBooks(): List<Book> = entries.values.mapNotNull { it.book }

    fun isFullyLoaded(bookId: Long): Boolean =
        entries[bookId]?.let { it.book != null && it.includesManifest } == true

    fun getBookIfFullyLoaded(bookId: Long): Book? =
        entries[bookId]?.takeIf { it.book != null && it.includesManifest }?.book

    fun putBook(book: Book, includesManifest: Boolean = true) {
        entries.compute(book.id) { _, existing ->
            if (includesManifest) {
                (existing ?: BookCacheEntry()).copy(
                    book = book,
                    includesManifest = true
                )
            } else if (existing?.book != null && existing.includesManifest) {
                existing.copy(
                    book = book.copy(
                        tocJson = existing.book.tocJson,
                        illustrationsJson = existing.book.illustrationsJson
                    ),
                    includesManifest = true
                )
            } else {
                (existing ?: BookCacheEntry()).copy(
                    book = book,
                    includesManifest = false
                )
            }
        }
    }

    fun putBooks(books: List<Book>) {
        for (book in books) {
            putBook(book, includesManifest = false)
        }
    }

    fun updateBookIfPresent(
        bookId: Long,
        forceIncludesManifest: Boolean? = null,
        transform: (Book) -> Book
    ): Book? {
        return entries.computeIfPresent(bookId) { _, existing ->
            val currentBook = existing.book ?: return@computeIfPresent existing
            existing.copy(
                book = transform(currentBook),
                includesManifest = forceIncludesManifest ?: existing.includesManifest
            )
        }?.book
    }

    fun getChapters(bookId: Long): List<Chapter>? = entries[bookId]?.chapters

    fun putChapters(bookId: Long, chapters: List<Chapter>) {
        entries.compute(bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(chapters = chapters)
        }
    }

    fun getProgress(bookId: Long): ReadingProgress? = entries[bookId]?.progress

    fun putProgress(progress: ReadingProgress) {
        entries.compute(progress.bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(progress = progress)
        }
    }

    fun putProgressIfAbsent(progress: ReadingProgress): ReadingProgress {
        val updated = entries.compute(progress.bookId) { _, existing ->
            if (existing?.progress != null) {
                existing
            } else {
                (existing ?: BookCacheEntry()).copy(progress = progress)
            }
        }
        return updated!!.progress!!
    }

    fun getLastPersistedProgress(bookId: Long): ReadingProgress? = entries[bookId]?.lastPersisted?.progress

    fun setLastPersistedProgress(bookId: Long, progress: ReadingProgress, timestamp: Long) {
        entries.compute(bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(
                lastPersisted = PersistedProgressSnapshot(progress = progress, timestamp = timestamp)
            )
        }
    }

    fun putAndMarkPersistedProgress(progress: ReadingProgress, timestamp: Long) {
        entries.compute(progress.bookId) { _, existing ->
            (existing ?: BookCacheEntry()).copy(
                progress = progress,
                lastPersisted = PersistedProgressSnapshot(progress = progress, timestamp = timestamp)
            )
        }
    }

    fun getLastPersistedTime(bookId: Long): Long = entries[bookId]?.lastPersisted?.timestamp ?: 0L

    fun evictChaptersAndProgress(bookId: Long) {
        entries.computeIfPresent(bookId) { _, existing ->
            if (existing.book == null) {
                null
            } else {
                existing.copy(
                    chapters = null,
                    progress = null,
                    lastPersisted = null
                )
            }
        }
    }

    fun evictBook(bookId: Long) {
        entries.remove(bookId)
    }

    fun evictBooks(bookIds: Collection<Long>) {
        for (id in bookIds) {
            evictBook(id)
        }
    }

    fun clear() {
        entries.clear()
    }
}

private fun stackBlurInPlace(bitmap: Bitmap, radius: Int) {
    if (radius < 1) return
    val w = bitmap.width
    val h = bitmap.height
    if (w < 2 || h < 2) return
    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = radius + radius + 1
    val r = IntArray(wh)
    val g = IntArray(wh)
    val b = IntArray(wh)
    val vmin = IntArray(maxOf(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in dv.indices) {
        dv[i] = i / divsum
    }

    var yw = 0
    var yi = 0
    val stack = Array(div) { IntArray(3) }
    val r1 = radius + 1

    for (y in 0 until h) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        for (i in -radius..radius) {
            val p = pix[yi + minOf(wm, maxOf(i, 0))]
            val sir = stack[i + radius]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = radius
        for (x in 0 until w) {
            r[yi] = dv[rsum]
            g[yi] = dv[gsum]
            b[yi] = dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            var stackstart = stackpointer - radius + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (y == 0) {
                vmin[x] = minOf(x + radius + 1, wm)
            }
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer % div]
            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]
            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var yp = -radius * w
        for (i in -radius..radius) {
            yi = maxOf(0, yp) + x
            val sir = stack[i + radius]
            sir[0] = r[yi]
            sir[1] = g[yi]
            sir[2] = b[yi]
            val rbs = r1 - abs(i)
            rsum += r[yi] * rbs
            gsum += g[yi] * rbs
            bsum += b[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) {
                yp += w
            }
        }
        yi = x
        var stackpointer = radius
        for (y in 0 until h) {
            pix[yi] = (0xff shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum
            val stackstart = stackpointer - radius + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]
            if (x == 0) {
                vmin[y] = minOf(y + r1, hm) * w
            }
            val p = x + vmin[y]
            sir[0] = r[p]
            sir[1] = g[p]
            sir[2] = b[p]
            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]
            rsum += rinsum
            gsum += ginsum
            bsum += binsum
            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer]
            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]
            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi += w
        }
    }
    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
}
