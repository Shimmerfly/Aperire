package com.dollchestra.aperire.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookMetadataPayload
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookWithSource
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.BookSessionPool
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.fb2.Fb2Archive
import com.dollchestra.aperire.data.parser.fb2.Fb2Parser
import com.dollchestra.aperire.data.parser.mobi.MobiArchive
import com.dollchestra.aperire.data.parser.mobi.MobiParser
import com.dollchestra.aperire.data.parser.TxtParser
import com.dollchestra.aperire.data.storage.BookScanner
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.FileProbe
import com.dollchestra.aperire.data.storage.ScannedFile
import com.dollchestra.aperire.data.storage.filterScannedFiles
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.BookStorageException
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.book.ParserVersions
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudImportSource
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.UncheckedIOException
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ImportBookRequest(
    val uri: Uri,
    val displayName: String,
    val knownLastModified: Long = 0L
)

/**
 * 图书库入库管线、多形态阅读源挂接、指纹自动复活、目录扫描与物理文件原位自愈服务。
 *
 * 维护 [importMutex] 串行化入库与挂接临界区，并通过按 `bookId` 分片的 [bookLocks] 串行化单本图书的元数据回填与原位自愈；
 * 物理副本复制失败或数据库事务回滚时自动清理未落库的残留文件。
 */
class BookLibraryService(
    private val context: Context,
    private val categoryRepository: CategoryRepository,
    private val bookRepository: BookRepository,
) {
    companion object {
        private const val TAG = "BookLibraryService"
        const val UUID_COLLISION_SUFFIX_LENGTH = 8
        private const val BOOK_LOCK_STRIPE_COUNT = 64
        private const val BATCH_PARSE_CONCURRENCY_MAX = 4
        private const val PROGRESS_EMIT_INTERVAL_MS = 80L
        private const val LOCAL_SCAN_CACHE_TTL_MS = 5L * 60L * 1000L
    }

    private data class LocalScanCacheEntry(
        val scanDirectories: List<String>,
        val excludedDirectories: List<String>,
        val coveredExtensions: Set<String>,
        val rawFiles: List<ScannedFile>,
        val scannedAtUptimeMs: Long,
    )

    private data class ParsedBookPayload(
        val parsed: ParsedBook,
        val bookUuid: String,
        val coverRelativePath: String?,
        val coverHash: String?,
        val coverProbeState: CoverProbeState,
        val pendingCoverFile: File? = null,
        val pendingCoverHash: String? = null
    )

    private sealed interface PreparedImportItem {
        data class Existing(
            val row: BookWithSource,
            val updatedSource: BookSourceEntity? = null
        ) : PreparedImportItem

        data class ReadyToInsert(
            val payload: ParsedBookPayload,
            val displayName: String,
            val effectiveSourceUri: String,
            val sourceDisplayPath: String? = null,
            val storedFileUri: String,
            val originType: BookSourceOrigin,
            val fileHash: String,
            val fileSize: Long,
            val fileLastModified: Long,
            val sandboxFile: File? = null,
            val reviveTarget: BookWithSource? = null
        ) : PreparedImportItem

        data class Failed(val error: Throwable) : PreparedImportItem
    }

    private interface ExistingBookLookup {
        suspend fun findByOrigin(originUri: String): BookWithSource?
        suspend fun findByFile(hash: String, displayName: String, fileSize: Long): BookWithSource?
        suspend fun reserveUuid(candidateUuid: String?): String
    }

    private val singleBookLookup = object : ExistingBookLookup {
        override suspend fun findByOrigin(originUri: String): BookWithSource? =
            bookDao.getBookByOriginUri(originUri)

        override suspend fun findByFile(hash: String, displayName: String, fileSize: Long): BookWithSource? =
            bookDao.getBookByHash(hash) ?: bookDao.getBookByOriginalFile(displayName, fileSize)

        override suspend fun reserveUuid(candidateUuid: String?): String =
            resolveUniqueBookUuid(candidateUuid)
    }

    private class BatchBookLookup(
        private val existingBySource: Map<String, BookWithSource>,
        private val existingByFile: Map<Pair<String, Long>, BookWithSource>,
        private val existingByHash: Map<String, BookWithSource>,
        private val reservedUuids: MutableSet<String>
    ) : ExistingBookLookup {
        override suspend fun findByOrigin(originUri: String): BookWithSource? =
            existingBySource[originUri]

        override suspend fun findByFile(hash: String, displayName: String, fileSize: Long): BookWithSource? =
            existingByHash[hash] ?: existingByFile[displayName to fileSize]

        override suspend fun reserveUuid(candidateUuid: String?): String {
            val rawUuid = candidateUuid?.ifBlank { null } ?: UUID.randomUUID().toString()
            var currentUuid = rawUuid
            while (!reservedUuids.add(currentUuid)) {
                currentUuid = "${rawUuid}_${UUID.randomUUID().toString().take(UUID_COLLISION_SUFFIX_LENGTH)}"
            }
            return currentUuid
        }
    }

    private val BookWithSource.hasLocalSource: Boolean
        get() = !source?.localFileUri.isNullOrBlank()

    private val BookWithSource.isActiveLocalOnShelf: Boolean
        get() = book.shelfState == ShelfState.ON_SHELF && hasLocalSource

    private data class CommittedBookRecord(
        val book: Book,
        val chapters: List<Chapter>? = null,
        val progress: ReadingProgress? = null
    )

    private val db = AppDatabase.getInstance(context)
    private val bookDao = db.bookDao()
    private val categoryDao = db.categoryDao()
    private val importMutex = Mutex()
    private val importCommitGeneration = AtomicLong(0L)
    private val bookLocks = Array(BOOK_LOCK_STRIPE_COUNT) { Mutex() }
    private val failedProbeSignatures = ConcurrentHashMap<Long, Pair<Long, Long>>()
    private val failedParserVersions = ConcurrentHashMap<Long, Int>()
    @Volatile
    private var localScanCache: LocalScanCacheEntry? = null

    private fun bookLockFor(bookId: Long): Mutex {
        val index = ((bookId xor (bookId ushr 32)).toInt()) and (BOOK_LOCK_STRIPE_COUNT - 1)
        return bookLocks[index]
    }

    suspend fun importBook(
        uri: Uri,
        displayName: String,
        categoryName: String? = null,
        categoryIds: List<Long> = emptyList(),
        sourceUri: String? = null,
        sourceDisplayPath: String? = null,
        isReference: Boolean = true,
        knownLastModified: Long = 0L,
        consumeSourceFile: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val startGen = importCommitGeneration.get()
        val normalizedDisplayPath = sourceDisplayPath?.trim()?.takeIf { it.isNotEmpty() }
        val sandboxBooksDir = if (isReference) null else ensureSandboxBooksDir()
        val prepared = prepareImportItem(
            request = ImportBookRequest(
                uri = uri,
                displayName = displayName,
                knownLastModified = knownLastModified
            ),
            isReference = isReference,
            sandboxBooksDir = sandboxBooksDir,
            lookup = singleBookLookup,
            overrideSourceUri = sourceUri,
            sourceDisplayPath = normalizedDisplayPath,
            consumeSourceFile = consumeSourceFile
        )
        try {
            importMutex.withLock {
                commitSinglePreparedItemLocked(
                    prepared = prepared,
                    categoryIds = categoryIds,
                    categoryName = categoryName,
                    needsConflictRecheck = importCommitGeneration.get() != startGen,
                )
            }
        } catch (t: Throwable) {
            if (prepared is PreparedImportItem.ReadyToInsert) {
                cleanupPendingCover(prepared.payload)
                prepared.sandboxFile?.let { if (it.exists()) it.delete() }
            }
            throw t
        }
    }

    /**
     * 为任意指定书目手动关联新的本地源文件（用于备份恢复补全、换版/转格式或外置 SAF 失效修复）。
     * 完整保留原书目 ID、UUID、阅读历史、双轨进度、书签、分类及已整理元数据，并将新指纹追加至 `book_fingerprints`。
     */
    suspend fun attachLocalSourceToBook(
        bookId: Long,
        uri: Uri,
        displayName: String,
        isReference: Boolean = false
    ): Book = withContext(Dispatchers.IO) {
        importMutex.withLock {
            bookLockFor(bookId).withLock {
                attachLocalSourceLocked(bookId, uri, displayName, isReference)
            }
        }
    }

    /**
     * 仅将云端书库中的书籍作为书目档案加入书架（不立即下载正文文件），后续点击阅读时按需下载。
     */
    suspend fun addCloudBookToShelf(
        source: CloudImportSource,
        fileName: String,
        fileSize: Long = 0L,
        title: String? = null,
        categoryIds: List<Long> = emptyList()
    ): Long = withContext(Dispatchers.IO) {
        importMutex.withLock {
            val canonicalUri = source.canonicalUri
            val existing = bookDao.getBookByOriginUri(canonicalUri)
            val now = System.currentTimeMillis()
            if (existing != null) {
                if (existing.book.shelfState != ShelfState.ON_SHELF) {
                    bookDao.updateShelfState(listOf(existing.book.id), ShelfState.ON_SHELF, now)
                }
                if (categoryIds.isNotEmpty()) {
                    categoryDao.insertBookCategoryCrossRefs(
                        categoryIds.map { BookCategoryCrossRef(existing.book.id, it) }
                    )
                }
                val refreshed = bookDao.getBookById(existing.book.id)?.toDomain()
                if (refreshed != null) {
                    bookRepository.cache.putBook(refreshed, includesManifest = false)
                }
                return@withLock existing.book.id
            }

            val cleanTitle = title?.trim()?.takeIf(String::isNotEmpty)
                ?: BookFormat.stripBookExtension(fileName).ifBlank { fileName }
            val ext = BookFormat.resolveExtension(fileName).takeIf(String::isNotBlank)
            val uuid = resolveUniqueBookUuid(null)
            val originType = BookSourceOrigin.inferFromUri(canonicalUri, isSandbox = false)

            val savedBook = db.withTransaction {
                val bookEntity = BookEntity(
                    bookUuid = uuid,
                    shelfState = ShelfState.ON_SHELF,
                    shelfStateUpdatedAt = now,
                    title = cleanTitle,
                    coverProbeState = CoverProbeState.UNPROBED,
                    metadataUpdatedAt = now,
                    createdAt = now
                )
                val newId = bookDao.insertBook(bookEntity)
                val sourceEntity = BookSourceEntity(
                    bookId = newId,
                    originType = originType,
                    originUri = canonicalUri,
                    originDisplayPath = source.displayPath.takeIf(String::isNotBlank),
                    localFileUri = null,
                    originalFileName = fileName,
                    fileSize = fileSize.coerceAtLeast(0L),
                    format = ext,
                    attachedAt = now
                )
                bookDao.upsertSource(sourceEntity)
                if (categoryIds.isNotEmpty()) {
                    categoryDao.insertBookCategoryCrossRefs(
                        categoryIds.map { BookCategoryCrossRef(newId, it) }
                    )
                }
                bookEntity.copy(id = newId).toDomain(source = sourceEntity)
            }
            bookRepository.cache.putBook(savedBook, includesManifest = true)
            savedBook.id
        }
    }

    /**
     * 批量导入管线：预去重后受控并发解析物理文件与封面，随后通过单次 Room 事务原子落库，
     * 避免逐本提交触发 N 次全书库响应式重算与界面重绘风暴。
     */
    suspend fun importBooksBatch(
        requests: List<ImportBookRequest>,
        categoryIds: List<Long> = emptyList(),
        categoryName: String? = null,
        isReference: Boolean = true,
        onProgress: ((processed: Int, total: Int) -> Unit)? = null
    ): List<Long> = withContext(Dispatchers.IO) {
        if (requests.isEmpty()) return@withContext emptyList()
        importBooksBatchInternal(
            requests = requests,
            categoryIds = categoryIds,
            categoryName = categoryName,
            isReference = isReference,
            failFast = true,
            onProgress = onProgress
        ).map { it.getOrThrow() }
    }

    /**
     * 单项容错批量导入管线：4 路并发解析阶段无锁执行并按项隔离异常，仅落库事务持锁原子提交。
     */
    suspend fun importBooksBatchResilient(
        requests: List<ImportBookRequest>,
        categoryIds: List<Long> = emptyList(),
        categoryName: String? = null,
        isReference: Boolean = true,
        onProgress: ((processed: Int, total: Int) -> Unit)? = null
    ): List<Result<Long>> = withContext(Dispatchers.IO) {
        if (requests.isEmpty()) return@withContext emptyList()
        importBooksBatchInternal(
            requests = requests,
            categoryIds = categoryIds,
            categoryName = categoryName,
            isReference = isReference,
            failFast = false,
            onProgress = onProgress
        )
    }

    fun readCachedLocalScan(
        scanDirectories: List<String>,
        excludedDirectories: List<String>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
    ): List<ScannedFile>? {
        val entry = localScanCache ?: return null
        if (entry.scanDirectories != scanDirectories || entry.excludedDirectories != excludedDirectories) {
            return null
        }
        val ageMs = SystemClock.uptimeMillis() - entry.scannedAtUptimeMs
        if (ageMs !in 0L..LOCAL_SCAN_CACHE_TTL_MS) return null
        val requestedExts = supportedExtensions.mapTo(HashSet(supportedExtensions.size)) { it.lowercase() }
        if (!entry.coveredExtensions.containsAll(requestedExts)) return null
        return filterScannedFiles(entry.rawFiles, requestedExts, minFileSizeKb)
    }

    fun invalidateLocalScanCache() {
        localScanCache = null
    }

    suspend fun scanCandidateFiles(
        settings: BookManagementSettings,
        forceRefresh: Boolean = false,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            readCachedLocalScan(
                scanDirectories = settings.scanDirectories,
                excludedDirectories = settings.excludedDirectories,
                supportedExtensions = settings.supportedExtensions,
                minFileSizeKb = settings.minFileSizeKb,
            )?.let { cached ->
                return@withContext cached
            }
        }
        val requestedExts = settings.supportedExtensions.mapTo(HashSet(settings.supportedExtensions.size)) { it.lowercase() }
        val scanExts = BookFormat.DEFAULT_EXTENSIONS + requestedExts
        val rawFiles = BookScanner(context).scanDirectories(
            scanDirectories = settings.scanDirectories,
            excludedDirectories = settings.excludedDirectories,
            extensions = scanExts,
            minFileSizeKb = 0,
            onProgress = onProgress,
        )
        localScanCache = LocalScanCacheEntry(
            scanDirectories = settings.scanDirectories,
            excludedDirectories = settings.excludedDirectories,
            coveredExtensions = scanExts,
            rawFiles = rawFiles,
            scannedAtUptimeMs = SystemClock.uptimeMillis(),
        )
        filterScannedFiles(rawFiles, requestedExts, settings.minFileSizeKb)
    }

    fun observeExistingBookFingerprints(): Flow<ExistingBookFingerprints> =
        bookDao.observeActiveLocalFingerprints()
            .map { projections ->
                ExistingBookFingerprints(
                    sourceUris = projections.mapNotNull { it.sourceUri }.toSet(),
                    fileNamesAndSizes = projections.map { it.originalFileName to it.fileSize }.toSet(),
                    titlesAndSizes = projections.map { ExistingBookFingerprints.normalizeTitle(it.title) to it.fileSize }.toSet(),
                    fileHashes = projections.mapNotNull { it.fileHash }.toSet()
                )
            }
            .distinctUntilChanged()

    suspend fun ensureBookMetadata(bookId: Long): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureBookMetadataUnlocked(bookId)
        }
    }

    suspend fun ensureBookIllustrations(bookId: Long): Book? = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        bookRepository.cache.getBookIfFullyLoaded(bookId)?.let { cached ->
            if (!cached.needsIllustrationHarvest()) {
                return@withContext cached
            }
        }

        bookLockFor(bookId).withLock {
            currentCoroutineContext().ensureActive()
            val book = ensureBookMetadataUnlocked(bookId) ?: return@withLock null
            if (!book.needsIllustrationHarvest()) {
                return@withLock book
            }

            val chapters = bookRepository.getChapters(bookId)
            if (chapters.isEmpty()) return@withLock book

            val coroutineContext = currentCoroutineContext()
            try {
                val illustrations = BookSessionPool.withSession(context, book) { session ->
                    val archive = session.resolveArchive() ?: return@withSession emptyList()
                    session.pipeline.harvestBookIllustrations(
                        archive = archive,
                        bookId = bookId,
                        chapters = chapters,
                        coverPath = book.coverPath,
                        onBeforeChapter = { coroutineContext.ensureActive() }
                    )
                }

                bookRepository.saveIllustrations(bookId = bookId, illustrations = illustrations)
                bookRepository.cache.getBook(bookId) ?: book.copy(
                    illustrationsJson = Json.encodeToString(illustrations)
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "On-demand illustration harvest failed for book $bookId (${book.fileUri})", e)
                book
            }
        }
    }

    private fun Book.needsIllustrationHarvest(): Boolean {
        if (illustrationsJson != null || !hasLocalSource) return false
        return BookFormat.isArchiveFormat(format)
    }

    private fun isParserVersionStale(source: com.dollchestra.aperire.domain.book.BookSource?): Boolean {
        if (source == null || !source.hasLocalFile) return false
        val currentVersion = ParserVersions.currentForFormat(source.format)
        return currentVersion > 0 && source.parserVersion < currentVersion
    }

    private fun needsMetadataRefresh(
        hasManifest: Boolean,
        isArchive: Boolean,
        isVersionStale: Boolean,
    ): Boolean = isVersionStale || (isArchive && !hasManifest)

    private suspend fun ensureBookMetadataUnlocked(bookId: Long): Book? {
        currentCoroutineContext().ensureActive()
        if (bookRepository.cache.isFullyLoaded(bookId)) {
            val cached = bookRepository.cache.getBook(bookId)
            if (cached != null && !isParserVersionStale(cached.source)) {
                return cached
            }
        }

        val row = bookDao.getBookById(bookId) ?: return null
        val manifest = bookDao.getManifest(bookId)
        val source = row.source
        val localFileUri = source?.localFileUri?.takeIf(String::isNotBlank)
        val format = source?.format.orEmpty()
        val currentParserVersion = ParserVersions.currentForFormat(format)
        val isVersionStale = currentParserVersion > 0 && (source?.parserVersion ?: 0) < currentParserVersion
        val isArchive = BookFormat.isArchiveFormat(format)

        if (source == null || localFileUri == null || !needsMetadataRefresh(manifest != null, isArchive, isVersionStale)) {
            val domain = row.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = manifest != null || localFileUri == null)
            return domain
        }

        if (!isArchive) {
            return advanceNonArchiveParserVersion(row, source, manifest, currentParserVersion)
        }

        if (isVersionStale && failedParserVersions[bookId] == currentParserVersion) {
            val domain = row.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = manifest != null)
            return domain
        }

        return refreshArchiveMetadataUnlocked(
            row = row,
            source = source,
            manifest = manifest,
            localFileUri = localFileUri,
            format = format,
            currentParserVersion = currentParserVersion,
            isVersionStale = isVersionStale,
        )
    }

    private suspend fun advanceNonArchiveParserVersion(
        row: BookWithSource,
        source: BookSourceEntity,
        manifest: BookManifestEntity?,
        currentParserVersion: Int,
    ): Book {
        bookDao.updateSourceParserVersion(row.book.id, currentParserVersion)
        val updatedSource = source.copy(parserVersion = currentParserVersion)
        val domain = row.book.toDomain(source = updatedSource, manifest = manifest)
        bookRepository.cache.putBook(domain, includesManifest = true)
        return domain
    }

    private suspend fun refreshArchiveMetadataUnlocked(
        row: BookWithSource,
        source: BookSourceEntity,
        manifest: BookManifestEntity?,
        localFileUri: String,
        format: String,
        currentParserVersion: Int,
        isVersionStale: Boolean,
    ): Book {
        val bookId = row.book.id
        return try {
            BookArchiveOpener.open(context, localFileUri, format).use { archive ->
                val parsedInfo = when (archive) {
                    is EpubArchive -> EpubParser.parseEpub(archive, row.book.title)
                    is MobiArchive -> MobiParser.parseMobi(archive, row.book.title, format)
                    is Fb2Archive -> Fb2Parser.parse(archive, row.book.title)
                    else -> error("Unsupported archive type for metadata backfill: $format")
                }
                val updated = row.book.mergeParsedMetadataArchiveFirst(parsedInfo)
                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    tocJson = if (parsedInfo.tocTree.isNotEmpty()) Json.encodeToString(parsedInfo.tocTree) else null,
                    illustrationsJson = if (isVersionStale) null else manifest?.illustrationsJson,
                )
                val updatedSource = source.copy(parserVersion = currentParserVersion)

                db.withTransaction {
                    bookDao.updateBook(updated)
                    bookDao.upsertManifest(updatedManifest)
                    if (isVersionStale) {
                        bookDao.updateSourceParserVersion(bookId, currentParserVersion)
                    }
                }

                failedParserVersions.remove(bookId)
                val domain = updated.toDomain(source = updatedSource, manifest = updatedManifest)
                bookRepository.cache.putBook(domain, includesManifest = true)
                domain
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (isVersionStale && shouldBlacklistProbeFailure(e)) {
                failedParserVersions[bookId] = currentParserVersion
            }
            Log.w(TAG, "Archive metadata refresh failed for book $bookId ($localFileUri); will retry on next open", e)
            val domain = row.toDomain(manifest)
            bookRepository.cache.putBook(domain, includesManifest = false)
            domain
        }
    }

    suspend fun ensureFreshBook(
        bookId: Long,
        knownProbe: FileProbe? = null
    ): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureFreshBookUnlocked(bookId, knownProbe, forceReparse = false)
        }
    }

    suspend fun reparseBook(bookId: Long): Book? = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            ensureFreshBookUnlocked(bookId, knownProbe = null, forceReparse = true)
        }
    }

    private suspend fun ensureFreshBookUnlocked(
        bookId: Long,
        knownProbe: FileProbe?,
        forceReparse: Boolean
    ): Book? {
        currentCoroutineContext().ensureActive()
        val row = bookDao.getBookById(bookId) ?: return null
        val source = row.source
        val localFileUri = source?.localFileUri?.takeIf(String::isNotBlank)
        if (localFileUri == null) {
            return if (forceReparse) throw BookFileNotFoundException("book:$bookId") else ensureBookMetadataUnlocked(bookId)
        }

        val probe = knownProbe ?: BookStorageHelper.probeFile(context, localFileUri)
        if (probe == null) {
            if (forceReparse) {
                throw BookFileNotFoundException(localFileUri)
            }
            return ensureBookMetadataUnlocked(bookId)
        }

        val isSizeChanged = probe.size != source.fileSize
        val isMtimeChanged = probe.lastModified > 0L &&
            source.fileLastModified > 0L &&
            probe.lastModified != source.fileLastModified

        if (!forceReparse && !isSizeChanged && !isMtimeChanged) {
            return ensureBookMetadataUnlocked(bookId)
        }

        val probeSignature = probe.size to probe.lastModified
        if (forceReparse) {
            failedProbeSignatures.remove(bookId)
        } else if (failedProbeSignatures[bookId] == probeSignature) {
            throw IllegalStateException(
                "Content re-parse previously failed for changed book $bookId ($localFileUri) " +
                    "with probe signature $probeSignature"
            )
        }

        val extension = source.format.orEmpty().lowercase()
        val cleanTitle = BookFormat.stripBookExtension(source.originalFileName).ifBlank { row.book.title }

        val newHash = try {
            BookStorageHelper.calculateFastFingerprint(context, localFileUri)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Fingerprint recompute failed for book $bookId ($localFileUri)", e)
            source.fileHash
        }

        val verifiedFallbackCover = row.book.coverPath?.takeIf { path ->
            val file = File(context.filesDir, path)
            file.isFile && file.length() > 0L
        }
        val preserveExistingCover = verifiedFallbackCover != null
        val fallbackCoverProbeState = when {
            preserveExistingCover -> CoverProbeState.READY
            row.book.coverProbeState == CoverProbeState.MISSING -> CoverProbeState.MISSING
            else -> CoverProbeState.UNPROBED
        }

        var payload: ParsedBookPayload? = null
        try {
            payload = parseUriContent(
                fileUri = localFileUri,
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = probe.size,
                fixedBookUuid = row.book.bookUuid.ifBlank { null },
                fallbackCoverPath = verifiedFallbackCover,
                fallbackCoverHash = row.book.coverHash,
                fallbackCoverProbeState = fallbackCoverProbeState,
                skipCoverExtraction = preserveExistingCover
            )
        } catch (ce: CancellationException) {
            cleanupPendingCover(payload)
            throw ce
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            if (shouldBlacklistProbeFailure(t)) {
                failedProbeSignatures[bookId] = probeSignature
                Log.e(TAG, "Content re-parse failed for changed book $bookId ($localFileUri)", t)
            } else {
                Log.w(TAG, "Transient failure re-parsing changed book $bookId ($localFileUri); probe not blacklisted", t)
            }
            throw t
        }

        val committedCover = finalizeCover(
            payload = payload,
            existingValidCoverPath = verifiedFallbackCover,
            existingCoverHash = row.book.coverHash
        )
        val committedPayload = committedCover.payload

        val parsed = committedPayload.parsed
        val now = System.currentTimeMillis()
        val (finalBook, finalSource, finalManifest) = try {
            db.withTransaction {
                val oldProgress = bookDao.getProgress(bookId)
                val oldChapters = bookDao.getChapters(bookId)
                val currentChapterTitle = oldProgress?.let { prog ->
                    oldChapters.getOrNull(prog.resumeChapterIndex)?.title
                }

                val maxChapterIdx = (parsed.chapters.size - 1).coerceAtLeast(0)
                val newChapterIndex = if (!currentChapterTitle.isNullOrBlank()) {
                    val matchedIndex = parsed.chapters.indexOfFirst { it.title == currentChapterTitle }
                    if (matchedIndex != -1) matchedIndex else oldProgress.resumeChapterIndex.coerceIn(0, maxChapterIdx)
                } else {
                    oldProgress?.resumeChapterIndex?.coerceIn(0, maxChapterIdx) ?: 0
                }

                bookDao.deleteChaptersByBookId(bookId)
                bookDao.insertChapters(parsed.toChapterEntities(bookId))

                if (oldProgress != null) {
                    val isChapterChanged = newChapterIndex != oldProgress.resumeChapterIndex
                    bookDao.upsertProgress(
                        oldProgress.copy(
                            resumeChapterIndex = newChapterIndex,
                            resumeCharOffset = if (isChapterChanged) 0 else oldProgress.resumeCharOffset,
                            resumeChapterProgress = if (isChapterChanged) 0f else oldProgress.resumeChapterProgress,
                            resumeProgressPercent = if (isChapterChanged) {
                                if (parsed.chapters.isNotEmpty()) newChapterIndex.toFloat() / parsed.chapters.size else 0f
                            } else {
                                oldProgress.resumeProgressPercent
                            },
                            readChapterIndex = oldProgress.readChapterIndex.coerceIn(0, maxChapterIdx)
                        )
                    )
                }

                val mergedBook = row.book.mergeParsedMetadataArchiveFirst(parsed).copy(
                    bookUuid = row.book.bookUuid.ifBlank { committedPayload.bookUuid },
                    totalChapters = parsed.chapters.size,
                    wordCount = parsed.wordCount,
                    coverPath = committedPayload.coverRelativePath,
                    coverHash = committedPayload.coverHash,
                    coverUpdatedAt = if (committedPayload.coverHash != row.book.coverHash) now else row.book.coverUpdatedAt,
                    coverProbeState = committedPayload.coverProbeState
                )
                bookDao.updateBook(mergedBook)

                val updatedSource = source.copy(
                    fileHash = newHash,
                    fileSize = probe.size,
                    fileLastModified = probe.lastModified,
                    charset = parsed.charset.ifBlank { source.charset },
                    parserVersion = ParserVersions.currentForFormat(parsed.format.ifBlank { source.format })
                )
                bookDao.upsertSource(updatedSource)
                if (!newHash.isNullOrBlank()) {
                    bookDao.upsertFingerprint(
                        BookFingerprintEntity(
                            bookId = bookId,
                            fileHash = newHash,
                            fileSize = probe.size,
                            format = updatedSource.format,
                            recordedAt = now
                        )
                    )
                }

                val existingManifest = bookDao.getManifest(bookId)
                val updatedManifest = BookManifestEntity(
                    bookId = bookId,
                    tocJson = if (parsed.tocTree.isNotEmpty()) {
                        Json.encodeToString(parsed.tocTree)
                    } else if (forceReparse) {
                        null
                    } else {
                        existingManifest?.tocJson
                    },
                    illustrationsJson = if (forceReparse) null else existingManifest?.illustrationsJson
                )
                bookDao.upsertManifest(updatedManifest)
                Triple(mergedBook, updatedSource, updatedManifest)
            }
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            committedCover.newlyCreatedCoverFile?.let { if (it.exists()) it.delete() }
            throw t
        }

        failedProbeSignatures.remove(bookId)
        failedParserVersions.remove(bookId)

        bookRepository.cache.evictChaptersAndProgress(bookId)
        if (!preserveExistingCover) {
            bookRepository.evictCoverBitmap(bookId)
        }
        BookSessionPool.evict(bookId)
        val domain = finalBook.toDomain(source = finalSource, manifest = finalManifest)
        bookRepository.cache.putBook(domain, includesManifest = true)
        return domain
    }

    private fun openReadOnlyPfd(uri: Uri, uriLabel: String): ParcelFileDescriptor {
        if (uri.scheme == "file") {
            val file = File(requireNotNull(uri.path))
            if (!file.exists()) throw BookFileNotFoundException(uriLabel)
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        return context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw FileDescriptorOpenFailedException(uriLabel)
    }

    private fun takeReadPermissionIfContent(uri: Uri) {
        // Tree child document URIs inherit persisted read grants from their parent tree URI;
        // requesting persistable permission directly on them always throws SecurityException.
        if (uri.scheme == "content" && uri.pathSegments.firstOrNull() != "tree") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    private fun copyUriToSandboxFile(
        uri: Uri,
        extension: String,
        effectiveOriginUri: String,
        sandboxBooksDir: File,
        consumeSourceFile: Boolean = false
    ): File {
        val targetFile = File(sandboxBooksDir, "${UUID.randomUUID()}.$extension")
        try {
            if (consumeSourceFile && uri.scheme == "file") {
                val sourceFile = File(requireNotNull(uri.path))
                require(sourceFile.isFile && sourceFile.length() > 0L) { "Imported file is empty" }
                if (BookStorageHelper.commitStagingFile(sourceFile, targetFile)) {
                    return targetFile
                }
            }
            val rawInput = if (uri.scheme == "file") {
                FileInputStream(File(requireNotNull(uri.path)))
            } else {
                context.contentResolver.openInputStream(uri)
                    ?: throw StoragePermissionRevokedException(effectiveOriginUri)
            }
            rawInput.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output, BookStorageHelper.SANDBOX_COPY_BUFFER_BYTES)
                }
            }
            require(targetFile.length() > 0L) { "Imported file is empty" }
            if (consumeSourceFile && uri.scheme == "file") {
                File(requireNotNull(uri.path)).delete()
            }
            return targetFile
        } catch (t: Throwable) {
            if (targetFile.exists()) targetFile.delete()
            throw t
        }
    }

    private fun ensureSandboxBooksDir(): File =
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { if (!exists()) mkdirs() }

    private suspend fun attachLocalSourceLocked(
        bookId: Long,
        uri: Uri,
        displayName: String,
        isReference: Boolean
    ): Book {
        val targetRow = bookDao.getBookById(bookId)
            ?: error("Book $bookId not found")
        val extension = BookFormat.resolveExtension(displayName)
        val cleanTitle = BookFormat.stripBookExtension(displayName)
        val effectiveOriginUri = uri.toString()

        val previousSandboxFile = targetRow.source?.localFileUri
            ?.takeIf(String::isNotBlank)
            ?.let { BookStorageHelper.getSandboxFileOrNull(context, it) }

        val existingValidCover = targetRow.book.coverPath?.takeIf { File(context.filesDir, it).isFile }
        val fallbackProbe = resolveFallbackCoverProbeState(existingValidCover, targetRow)
        val fixedUuid = targetRow.book.bookUuid.ifBlank { null }

        var copiedSandboxFile: File? = null
        var payload: ParsedBookPayload? = null
        var createdCoverFile: File? = null

        try {
            val storedFileUri: String
            val fileSize: Long
            val fileHash: String
            val fileLastModified: Long
            val originType: BookSourceOrigin

            if (isReference) {
                takeReadPermissionIfContent(uri)
                val pfd = openReadOnlyPfd(uri, effectiveOriginUri)
                var ownsPfd = true
                try {
                    fileSize = pfd.statSize
                    require(fileSize > 0L) { "Imported file is empty" }
                    fileHash = BookStorageHelper.calculateFastFingerprint(pfd)
                    ownsPfd = false
                    payload = parsePfdContent(
                        pfd = pfd,
                        extension = extension,
                        cleanTitle = cleanTitle,
                        fileSize = fileSize,
                        fixedBookUuid = fixedUuid,
                        fallbackCoverPath = existingValidCover,
                        fallbackCoverHash = targetRow.book.coverHash,
                        fallbackCoverProbeState = fallbackProbe,
                        lookup = singleBookLookup,
                        skipCoverExtraction = existingValidCover != null
                    )
                } finally {
                    if (ownsPfd) runCatching { pfd.close() }
                }
                storedFileUri = effectiveOriginUri
                fileLastModified = BookStorageHelper.probeFile(context, effectiveOriginUri)?.lastModified ?: 0L
                originType = BookSourceOrigin.LOCAL_SAF
            } else {
                val targetFile = copyUriToSandboxFile(
                    uri = uri,
                    extension = extension,
                    effectiveOriginUri = effectiveOriginUri,
                    sandboxBooksDir = ensureSandboxBooksDir()
                )
                copiedSandboxFile = targetFile
                fileSize = targetFile.length()
                fileHash = BookStorageHelper.calculateFastFingerprint(targetFile)
                fileLastModified = targetFile.lastModified()
                storedFileUri = targetFile.absolutePath
                originType = BookSourceOrigin.LOCAL_SANDBOX
                payload = parseLocalFileContent(
                    file = targetFile,
                    extension = extension,
                    cleanTitle = cleanTitle,
                    fixedBookUuid = fixedUuid,
                    fallbackCoverPath = existingValidCover,
                    fallbackCoverHash = targetRow.book.coverHash,
                    fallbackCoverProbeState = fallbackProbe,
                    lookup = singleBookLookup,
                    skipCoverExtraction = existingValidCover != null
                )
            }

            val committedCover = finalizeCover(
                payload = requireNotNull(payload),
                existingValidCoverPath = existingValidCover,
                existingCoverHash = targetRow.book.coverHash
            )
            createdCoverFile = committedCover.newlyCreatedCoverFile

            val remoteSource = targetRow.source?.takeIf { it.originType.isRemote }
            val record = db.withTransaction {
                commitBookInTransaction(
                    payload = committedCover.payload,
                    displayName = displayName,
                    effectiveSourceUri = remoteSource?.originUri ?: effectiveOriginUri,
                    sourceDisplayPath = remoteSource?.originDisplayPath,
                    storedFileUri = storedFileUri,
                    originType = remoteSource?.originType ?: originType,
                    fileHash = fileHash,
                    fileSize = fileSize,
                    fileLastModified = fileLastModified,
                    reviveTarget = targetRow
                )
            }

            if (previousSandboxFile != null &&
                previousSandboxFile.absolutePath != storedFileUri &&
                previousSandboxFile.exists()
            ) {
                runCatching { previousSandboxFile.delete() }
            }
            BookSessionPool.evict(bookId)
            publishCommittedRecord(record)
            return record.book
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            createdCoverFile?.let { if (it.exists()) it.delete() }
            copiedSandboxFile?.let { if (it.exists()) it.delete() }
            throw t
        }
    }

    private fun shouldBlacklistProbeFailure(t: Throwable): Boolean {
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = t
        var hasZipException = false
        var hasIoException = false

        while (current != null && visited.add(current)) {
            when (current) {
                is CancellationException,
                is Error,
                is BookStorageException,
                is SecurityException -> return false
                is ZipException -> hasZipException = true
                is IOException, is UncheckedIOException -> hasIoException = true
            }
            current = current.cause
        }

        return hasZipException || !hasIoException
    }

    private data class CommittedCoverPayload(
        val payload: ParsedBookPayload,
        val newlyCreatedCoverFile: File? = null
    )

    private fun finalizeCover(
        payload: ParsedBookPayload,
        existingValidCoverPath: String?,
        existingCoverHash: String?
    ): CommittedCoverPayload {
        if (existingValidCoverPath != null) {
            cleanupPendingCover(payload)
            return CommittedCoverPayload(
                payload = payload.copy(
                    coverRelativePath = existingValidCoverPath,
                    coverHash = existingCoverHash,
                    coverProbeState = CoverProbeState.READY,
                    pendingCoverFile = null
                )
            )
        }
        val tempFile = payload.pendingCoverFile ?: return CommittedCoverPayload(payload)
        val committed = try {
            BookStorageHelper.commitContentAddressedCoverWithStatus(
                context = context,
                stagingFile = tempFile,
                precomputedHash = payload.pendingCoverHash,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to commit pending cover for book ${payload.bookUuid}", e)
            if (tempFile.exists()) tempFile.delete()
            null
        }
        return if (committed != null) {
            val createdFile = if (committed.createdNewFile) File(context.filesDir, committed.relativePath) else null
            CommittedCoverPayload(
                payload = payload.copy(
                    coverRelativePath = committed.relativePath,
                    coverHash = committed.coverHash,
                    coverProbeState = CoverProbeState.READY,
                    pendingCoverFile = null,
                    pendingCoverHash = null,
                ),
                newlyCreatedCoverFile = createdFile
            )
        } else {
            CommittedCoverPayload(
                payload = payload.copy(
                    coverRelativePath = null,
                    coverHash = null,
                    coverProbeState = CoverProbeState.UNPROBED,
                    pendingCoverFile = null,
                    pendingCoverHash = null,
                )
            )
        }
    }

    private fun cleanupPendingCover(payload: ParsedBookPayload?) {
        payload?.pendingCoverFile?.let { tempFile ->
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun publishCommittedRecord(record: CommittedBookRecord) {
        bookRepository.cache.putBook(record.book, includesManifest = true)
        record.chapters?.let { bookRepository.cache.putChapters(record.book.id, it) }
        record.progress?.let { bookRepository.cache.putProgress(it) }
    }

    private suspend fun resolveEffectiveCategoryIds(
        categoryIds: List<Long>,
        categoryName: String?
    ): List<Long> = when {
        categoryIds.isNotEmpty() -> categoryIds
        !categoryName.isNullOrBlank() -> listOf(categoryRepository.getOrCreateCategory(categoryName).id)
        else -> emptyList()
    }

    private suspend fun reconcileReadyInsertLocked(
        item: PreparedImportItem.ReadyToInsert,
        reservedUuids: MutableSet<String>? = null,
    ): PreparedImportItem {
        val currentExisting = singleBookLookup.findByOrigin(item.effectiveSourceUri)
            ?: singleBookLookup.findByFile(item.fileHash, item.displayName, item.fileSize)
        if (currentExisting != null && currentExisting.isActiveLocalOnShelf) {
            cleanupPendingCover(item.payload)
            item.sandboxFile?.let { if (it.exists()) it.delete() }
            return PreparedImportItem.Existing(row = currentExisting)
        }
        val effectiveRevive = item.reviveTarget ?: currentExisting
        if (effectiveRevive != null) {
            return if (effectiveRevive === item.reviveTarget) item else item.copy(reviveTarget = effectiveRevive)
        }
        val candidateUuid = item.payload.bookUuid
        val uniqueUuid = if (reservedUuids != null) {
            var uuid = candidateUuid
            while (!reservedUuids.add(uuid) || bookDao.getBookByUuid(uuid) != null) {
                uuid = "${candidateUuid}_${UUID.randomUUID().toString().take(UUID_COLLISION_SUFFIX_LENGTH)}"
            }
            uuid
        } else {
            resolveUniqueBookUuid(candidateUuid)
        }
        return if (uniqueUuid == candidateUuid) {
            item
        } else {
            item.copy(
                payload = item.payload.copy(
                    parsed = item.payload.parsed.copy(bookUuid = uniqueUuid),
                    bookUuid = uniqueUuid,
                )
            )
        }
    }

    private suspend fun commitSinglePreparedItemLocked(
        prepared: PreparedImportItem,
        categoryIds: List<Long>,
        categoryName: String?,
        needsConflictRecheck: Boolean,
    ): Long {
        val effectiveCategoryIds = resolveEffectiveCategoryIds(categoryIds, categoryName)
        val resolved = if (needsConflictRecheck && prepared is PreparedImportItem.ReadyToInsert) {
            reconcileReadyInsertLocked(prepared)
        } else {
            prepared
        }

        when (resolved) {
            is PreparedImportItem.Failed -> throw resolved.error
            is PreparedImportItem.Existing -> {
                val bookId = resolved.row.book.id
                resolved.updatedSource?.let { updatedSource ->
                    bookDao.upsertSource(updatedSource)
                    val manifest = bookDao.getManifest(bookId)
                    bookRepository.cache.putBook(
                        resolved.row.book.toDomain(updatedSource, manifest),
                        includesManifest = true
                    )
                }
                if (effectiveCategoryIds.isNotEmpty()) {
                    categoryDao.insertBookCategoryCrossRefs(
                        effectiveCategoryIds.map { BookCategoryCrossRef(bookId, it) }
                    )
                }
                return bookId
            }
            is PreparedImportItem.ReadyToInsert -> {
                val previousCoverPath = resolved.reviveTarget?.book?.coverPath?.takeIf {
                    File(context.filesDir, it).isFile
                }
                var createdCoverFile: File? = null
                try {
                    val committedCover = finalizeCover(
                        payload = resolved.payload,
                        existingValidCoverPath = previousCoverPath,
                        existingCoverHash = resolved.reviveTarget?.book?.coverHash
                    )
                    createdCoverFile = committedCover.newlyCreatedCoverFile
                    val record = db.withTransaction {
                        insertPreparedBookInTransaction(
                            item = resolved.copy(payload = committedCover.payload),
                            explicitCategoryIds = effectiveCategoryIds
                        )
                    }
                    importCommitGeneration.incrementAndGet()
                    publishCommittedRecord(record)
                    return record.book.id
                } catch (t: Throwable) {
                    cleanupPendingCover(resolved.payload)
                    createdCoverFile?.let { if (it.exists()) it.delete() }
                    resolved.sandboxFile?.let { if (it.exists()) it.delete() }
                    throw t
                }
            }
        }
    }

    private class DeduplicatedBatchRequests(
        val uniqueRequests: List<ImportBookRequest>,
        val uniqueWeights: IntArray,
        val requestToUniqueIdx: IntArray,
    )

    private class BatchInsertPlan(
        val duplicateOfIndex: IntArray,
        val uniqueInserts: List<Pair<Int, PreparedImportItem.ReadyToInsert>>,
    )

    private suspend fun importBooksBatchInternal(
        requests: List<ImportBookRequest>,
        categoryIds: List<Long>,
        categoryName: String?,
        isReference: Boolean,
        failFast: Boolean,
        onProgress: ((processed: Int, total: Int) -> Unit)?
    ): List<Result<Long>> {
        val startGen = importCommitGeneration.get()
        val dedup = deduplicateBatchRequests(requests)
        val batchLookup = buildBatchBookLookup(dedup.uniqueRequests.size)
        File(context.filesDir, BookStorageHelper.COVERS_DIR).mkdirs()
        val sandboxBooksDir = if (isReference) null else ensureSandboxBooksDir()

        val preparedItems = prepareBatchItemsConcurrently(
            dedup = dedup,
            total = requests.size,
            isReference = isReference,
            sandboxBooksDir = sandboxBooksDir,
            lookup = batchLookup,
            failFast = failFast,
            onProgress = onProgress
        )
        val uniqueResults = try {
            importMutex.withLock {
                val reconciledItems = if (importCommitGeneration.get() != startGen) {
                    val reservedUuids = HashSet<String>(preparedItems.size)
                    preparedItems.map { item ->
                        if (item is PreparedImportItem.ReadyToInsert) {
                            reconcileReadyInsertLocked(item, reservedUuids)
                        } else {
                            item
                        }
                    }
                } else {
                    preparedItems
                }
                commitPreparedBatchItems(
                    preparedItems = reconciledItems,
                    categoryIds = categoryIds,
                    categoryName = categoryName
                )
            }
        } catch (t: Throwable) {
            cleanupPreparedBatchItems(preparedItems.filterIsInstance<PreparedImportItem.ReadyToInsert>())
            throw t
        }
        return List(requests.size) { idx -> uniqueResults[dedup.requestToUniqueIdx[idx]] }
    }

    private fun deduplicateBatchRequests(requests: List<ImportBookRequest>): DeduplicatedBatchRequests {
        val total = requests.size
        val uniqueRequests = ArrayList<ImportBookRequest>(total)
        val uniqueWeights = IntArray(total)
        val requestToUniqueIdx = IntArray(total)
        val uriToUniqueIdx = HashMap<String, Int>(total)
        requests.forEachIndexed { idx, req ->
            val key = req.uri.toString()
            val existingUniqueIdx = uriToUniqueIdx[key]
            if (existingUniqueIdx != null) {
                requestToUniqueIdx[idx] = existingUniqueIdx
                uniqueWeights[existingUniqueIdx]++
            } else {
                val newIdx = uniqueRequests.size
                uriToUniqueIdx[key] = newIdx
                uniqueRequests.add(req)
                requestToUniqueIdx[idx] = newIdx
                uniqueWeights[newIdx] = 1
            }
        }
        return DeduplicatedBatchRequests(uniqueRequests, uniqueWeights, requestToUniqueIdx)
    }

    private suspend fun buildBatchBookLookup(incomingCount: Int): BatchBookLookup {
        val existingBooks = bookDao.getAllBooksIncludingArchivedSnapshot()
        val existingFingerprints = bookDao.getAllFingerprints()
        val existingById = existingBooks.associateBy { it.book.id }
        val existingBySource = HashMap<String, BookWithSource>(existingBooks.size)
        val existingByFile = HashMap<Pair<String, Long>, BookWithSource>(existingBooks.size)
        val existingByHash = HashMap<String, BookWithSource>(existingBooks.size + existingFingerprints.size)
        val reservedUuids = ConcurrentHashMap.newKeySet<String>(existingBooks.size + incomingCount)

        fun <K> putIfBetter(map: MutableMap<K, BookWithSource>, key: K, candidate: BookWithSource) {
            val current = map[key]
            if (current == null || (candidate.isActiveLocalOnShelf && !current.isActiveLocalOnShelf)) {
                map[key] = candidate
            }
        }

        for (row in existingBooks) {
            val source = row.source
            source?.originUri?.let { putIfBetter(existingBySource, it, row) }
            if (source != null && source.originalFileName.isNotBlank() && source.fileSize > 0L) {
                putIfBetter(existingByFile, source.originalFileName to source.fileSize, row)
            }
            source?.fileHash?.takeIf(String::isNotBlank)?.let { putIfBetter(existingByHash, it, row) }
            if (row.book.bookUuid.isNotBlank()) reservedUuids.add(row.book.bookUuid)
        }
        for (fp in existingFingerprints) {
            val owner = existingById[fp.bookId] ?: continue
            putIfBetter(existingByHash, fp.fileHash, owner)
        }

        return BatchBookLookup(
            existingBySource = existingBySource,
            existingByFile = existingByFile,
            existingByHash = existingByHash,
            reservedUuids = reservedUuids
        )
    }

    private suspend fun prepareBatchItemsConcurrently(
        dedup: DeduplicatedBatchRequests,
        total: Int,
        isReference: Boolean,
        sandboxBooksDir: File?,
        lookup: ExistingBookLookup,
        failFast: Boolean,
        onProgress: ((processed: Int, total: Int) -> Unit)?
    ): List<PreparedImportItem> {
        val concurrency = minOf(
            BATCH_PARSE_CONCURRENCY_MAX,
            Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        )
        val parseSemaphore = Semaphore(concurrency)
        val completedCounter = AtomicInteger(0)
        val lastProgressEmitAt = AtomicLong(0L)
        val preparedToClean = Collections.synchronizedList(mutableListOf<PreparedImportItem.ReadyToInsert>())

        return try {
            coroutineScope {
                dedup.uniqueRequests.mapIndexed { uniqueIdx, request ->
                    async(Dispatchers.IO) {
                        parseSemaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            val item = prepareBatchSingleItem(
                                request = request,
                                isReference = isReference,
                                sandboxBooksDir = sandboxBooksDir,
                                lookup = lookup,
                                failFast = failFast
                            )
                            if (item is PreparedImportItem.ReadyToInsert) {
                                preparedToClean.add(item)
                            }
                            emitThrottledBatchProgress(
                                done = completedCounter.addAndGet(dedup.uniqueWeights[uniqueIdx]),
                                total = total,
                                lastProgressEmitAt = lastProgressEmitAt,
                                onProgress = onProgress
                            )
                            item
                        }
                    }
                }.awaitAll()
            }
        } catch (t: Throwable) {
            cleanupPreparedBatchItems(preparedToClean)
            throw t
        }
    }

    private suspend fun prepareBatchSingleItem(
        request: ImportBookRequest,
        isReference: Boolean,
        sandboxBooksDir: File?,
        lookup: ExistingBookLookup,
        failFast: Boolean
    ): PreparedImportItem = if (failFast) {
        prepareImportItem(
            request = request,
            isReference = isReference,
            sandboxBooksDir = sandboxBooksDir,
            lookup = lookup
        )
    } else {
        try {
            prepareImportItem(
                request = request,
                isReference = isReference,
                sandboxBooksDir = sandboxBooksDir,
                lookup = lookup
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            PreparedImportItem.Failed(t)
        }
    }

    private fun emitThrottledBatchProgress(
        done: Int,
        total: Int,
        lastProgressEmitAt: AtomicLong,
        onProgress: ((processed: Int, total: Int) -> Unit)?
    ) {
        if (onProgress == null) return
        val now = SystemClock.uptimeMillis()
        val prev = lastProgressEmitAt.get()
        if (done == total || (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastProgressEmitAt.compareAndSet(prev, now))) {
            onProgress(done, total)
        }
    }

    private fun planBatchInserts(preparedItems: List<PreparedImportItem>): BatchInsertPlan {
        val batchSourceOwner = HashMap<String, Int>()
        val batchFileOwner = HashMap<Pair<String, Long>, Int>()
        val batchHashOwner = HashMap<String, Int>()
        val duplicateOfIndex = IntArray(preparedItems.size) { -1 }
        val uniqueInserts = mutableListOf<Pair<Int, PreparedImportItem.ReadyToInsert>>()

        preparedItems.forEachIndexed { index, item ->
            if (item !is PreparedImportItem.ReadyToInsert) return@forEachIndexed
            val existingIdx = batchSourceOwner[item.effectiveSourceUri]
                ?: batchFileOwner[item.displayName to item.fileSize]
                ?: batchHashOwner[item.fileHash]
            if (existingIdx != null) {
                duplicateOfIndex[index] = existingIdx
                cleanupPendingCover(item.payload)
                item.sandboxFile?.let { if (it.exists()) it.delete() }
            } else {
                batchSourceOwner[item.effectiveSourceUri] = index
                batchFileOwner[item.displayName to item.fileSize] = index
                batchHashOwner[item.fileHash] = index
                uniqueInserts.add(index to item)
            }
        }
        return BatchInsertPlan(duplicateOfIndex, uniqueInserts)
    }

    private suspend fun commitPreparedBatchItems(
        preparedItems: List<PreparedImportItem>,
        categoryIds: List<Long>,
        categoryName: String?
    ): List<Result<Long>> {
        if (preparedItems.all { it is PreparedImportItem.Failed }) {
            return preparedItems.map { Result.failure((it as PreparedImportItem.Failed).error) }
        }

        val plan = planBatchInserts(preparedItems)
        val committedCoverFiles = mutableListOf<File>()
        val committedInserts = LinkedHashMap<Int, PreparedImportItem.ReadyToInsert>(plan.uniqueInserts.size)
        val committedRecords = mutableListOf<CommittedBookRecord>()
        val uniqueResults = arrayOfNulls<Result<Long>>(preparedItems.size)

        try {
            for ((index, item) in plan.uniqueInserts) {
                val previousCoverPath = item.reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
                val committedCover = finalizeCover(
                    payload = item.payload,
                    existingValidCoverPath = previousCoverPath,
                    existingCoverHash = item.reviveTarget?.book?.coverHash
                )
                committedCover.newlyCreatedCoverFile?.let { committedCoverFiles.add(it) }
                committedInserts[index] = item.copy(payload = committedCover.payload)
            }

            val effectiveCategoryIds = resolveEffectiveCategoryIds(categoryIds, categoryName)
            db.withTransaction {
                persistPreparedBatchInTransaction(
                    preparedItems = preparedItems,
                    duplicateOfIndex = plan.duplicateOfIndex,
                    committedInserts = committedInserts,
                    effectiveCategoryIds = effectiveCategoryIds,
                    committedRecords = committedRecords,
                    uniqueResults = uniqueResults
                )
            }
            if (committedRecords.isNotEmpty()) {
                importCommitGeneration.incrementAndGet()
            }
        } catch (t: Throwable) {
            cleanupPreparedBatchItems(plan.uniqueInserts.map { it.second })
            committedCoverFiles.forEach { file -> if (file.exists()) file.delete() }
            throw t
        }

        committedRecords.forEach(::publishCommittedRecord)
        return List(preparedItems.size) { index -> requireNotNull(uniqueResults[index]) }
    }

    private suspend fun persistPreparedBatchInTransaction(
        preparedItems: List<PreparedImportItem>,
        duplicateOfIndex: IntArray,
        committedInserts: Map<Int, PreparedImportItem.ReadyToInsert>,
        effectiveCategoryIds: List<Long>,
        committedRecords: MutableList<CommittedBookRecord>,
        uniqueResults: Array<Result<Long>?>
    ) {
        preparedItems.forEachIndexed { index, item ->
            when (item) {
                is PreparedImportItem.Failed -> uniqueResults[index] = Result.failure(item.error)
                is PreparedImportItem.Existing -> {
                    val bookId = item.row.book.id
                    item.updatedSource?.let { updatedSource ->
                        bookDao.upsertSource(updatedSource)
                        val manifest = bookDao.getManifest(bookId)
                        committedRecords.add(CommittedBookRecord(item.row.book.toDomain(updatedSource, manifest)))
                    }
                    if (effectiveCategoryIds.isNotEmpty()) {
                        categoryDao.insertBookCategoryCrossRefs(
                            effectiveCategoryIds.map { BookCategoryCrossRef(bookId = bookId, categoryId = it) }
                        )
                    }
                    uniqueResults[index] = Result.success(bookId)
                }
                is PreparedImportItem.ReadyToInsert -> {
                    val dupOwner = duplicateOfIndex[index]
                    if (dupOwner >= 0) {
                        uniqueResults[index] = uniqueResults[dupOwner]
                    } else {
                        val record = insertPreparedBookInTransaction(
                            item = committedInserts.getValue(index),
                            explicitCategoryIds = effectiveCategoryIds
                        )
                        committedRecords.add(record)
                        uniqueResults[index] = Result.success(record.book.id)
                    }
                }
            }
        }
    }

    private suspend fun prepareImportItem(
        request: ImportBookRequest,
        isReference: Boolean,
        sandboxBooksDir: File?,
        lookup: ExistingBookLookup,
        overrideSourceUri: String? = null,
        sourceDisplayPath: String? = null,
        consumeSourceFile: Boolean = false
    ): PreparedImportItem {
        val uri = request.uri
        val displayName = request.displayName
        val effectiveSourceUri = overrideSourceUri ?: uri.toString()

        val existingByOrigin = lookup.findByOrigin(effectiveSourceUri)
        if (existingByOrigin != null && existingByOrigin.isActiveLocalOnShelf) {
            val currentSource = existingByOrigin.source
            val updatedSource = if (sourceDisplayPath != null &&
                currentSource != null &&
                currentSource.originDisplayPath != sourceDisplayPath
            ) {
                currentSource.copy(originDisplayPath = sourceDisplayPath)
            } else {
                null
            }
            return PreparedImportItem.Existing(row = existingByOrigin, updatedSource = updatedSource)
        }

        val extension = BookFormat.resolveExtension(displayName)
        val cleanTitle = BookFormat.stripBookExtension(displayName)

        return if (isReference) {
            prepareReferenceImportItem(
                request = request,
                extension = extension,
                cleanTitle = cleanTitle,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                preMatchedOrigin = existingByOrigin,
                lookup = lookup
            )
        } else {
            prepareSandboxImportItem(
                uri = uri,
                displayName = displayName,
                extension = extension,
                cleanTitle = cleanTitle,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                sandboxBooksDir = requireNotNull(sandboxBooksDir),
                preMatchedOrigin = existingByOrigin,
                lookup = lookup,
                consumeSourceFile = consumeSourceFile
            )
        }
    }

    private suspend fun prepareReferenceImportItem(
        request: ImportBookRequest,
        extension: String,
        cleanTitle: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        preMatchedOrigin: BookWithSource?,
        lookup: ExistingBookLookup
    ): PreparedImportItem {
        val uri = request.uri
        val displayName = request.displayName
        takeReadPermissionIfContent(uri)

        val pfd = openReadOnlyPfd(uri, uri.toString())
        var ownsPfd = true
        var payload: ParsedBookPayload? = null
        try {
            val fileSize = pfd.statSize
            require(fileSize > 0L) { "Imported file is empty" }
            val hash = BookStorageHelper.calculateFastFingerprint(pfd)

            val existing = preMatchedOrigin ?: lookup.findByFile(hash, displayName, fileSize)
            if (existing != null && existing.isActiveLocalOnShelf) {
                val currentSource = existing.source!!
                val resolvedDisplayPath = sourceDisplayPath ?: currentSource.originDisplayPath
                val updatedSource = if (currentSource.originUri != effectiveSourceUri ||
                    currentSource.localFileUri != uri.toString() ||
                    currentSource.originDisplayPath != resolvedDisplayPath
                ) {
                    val lastModified = request.knownLastModified.takeIf { it > 0L }
                        ?: BookStorageHelper.probeFile(context, uri.toString())?.lastModified
                        ?: currentSource.fileLastModified
                    currentSource.copy(
                        originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = false),
                        originUri = effectiveSourceUri,
                        originDisplayPath = resolvedDisplayPath,
                        localFileUri = uri.toString(),
                        originalFileName = displayName,
                        fileSize = fileSize,
                        fileLastModified = lastModified
                    )
                } else {
                    null
                }
                return PreparedImportItem.Existing(row = existing, updatedSource = updatedSource)
            }

            val reviveTarget = existing
            val existingValidCoverPath = reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
            ownsPfd = false
            payload = parsePfdContent(
                pfd = pfd,
                extension = extension,
                cleanTitle = cleanTitle,
                fileSize = fileSize,
                fixedBookUuid = reviveTarget?.book?.bookUuid?.takeIf { it.isNotBlank() },
                fallbackCoverPath = existingValidCoverPath,
                fallbackCoverHash = reviveTarget?.book?.coverHash,
                fallbackCoverProbeState = resolveFallbackCoverProbeState(existingValidCoverPath, reviveTarget),
                lookup = lookup,
                skipCoverExtraction = existingValidCoverPath != null
            )
            val lastModified = request.knownLastModified.takeIf { it > 0L }
                ?: BookStorageHelper.probeFile(context, uri.toString())?.lastModified
                ?: 0L
            return PreparedImportItem.ReadyToInsert(
                payload = payload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = uri.toString(),
                originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = false),
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = lastModified,
                reviveTarget = reviveTarget
            )
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            throw t
        } finally {
            if (ownsPfd) runCatching { pfd.close() }
        }
    }

    private suspend fun prepareSandboxImportItem(
        uri: Uri,
        displayName: String,
        extension: String,
        cleanTitle: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        sandboxBooksDir: File,
        preMatchedOrigin: BookWithSource?,
        lookup: ExistingBookLookup,
        consumeSourceFile: Boolean = false
    ): PreparedImportItem {
        // 先原位采样算指纹判重，已存在时 0 字节拷贝直接秒返。
        var precomputedSize = -1L
        var precomputedHash: String? = null
        if (uri.scheme == "file") {
            val sourceFile = File(requireNotNull(uri.path))
            val sourceSize = sourceFile.length()
            require(sourceSize > 0L) { "Imported file is empty" }
            val sourceHash = BookStorageHelper.calculateFastFingerprint(sourceFile)
            val existing = preMatchedOrigin ?: lookup.findByFile(sourceHash, displayName, sourceSize)
            if (existing != null && existing.isActiveLocalOnShelf) {
                return PreparedImportItem.Existing(
                    row = existing,
                    updatedSource = buildSandboxDisplayPathUpdate(existing, effectiveSourceUri, sourceDisplayPath)
                )
            }
            precomputedSize = sourceSize
            precomputedHash = sourceHash
        } else if (uri.scheme == "content") {
            val probed = runCatching {
                openReadOnlyPfd(uri, effectiveSourceUri).use { pfd ->
                    val size = pfd.statSize
                    if (size > 0L) size to BookStorageHelper.calculateFastFingerprint(pfd) else null
                }
            }.getOrNull()
            if (probed != null) {
                val (sourceSize, sourceHash) = probed
                val existing = preMatchedOrigin ?: lookup.findByFile(sourceHash, displayName, sourceSize)
                if (existing != null && existing.isActiveLocalOnShelf) {
                    return PreparedImportItem.Existing(
                        row = existing,
                        updatedSource = buildSandboxDisplayPathUpdate(existing, effectiveSourceUri, sourceDisplayPath)
                    )
                }
                precomputedSize = sourceSize
                precomputedHash = sourceHash
            }
        }

        val targetFile = copyUriToSandboxFile(
            uri = uri,
            extension = extension,
            effectiveOriginUri = effectiveSourceUri,
            sandboxBooksDir = sandboxBooksDir,
            consumeSourceFile = consumeSourceFile
        )
        var payload: ParsedBookPayload? = null
        try {
            val fileSize = if (precomputedSize > 0L) precomputedSize else targetFile.length()
            val hash = precomputedHash ?: BookStorageHelper.calculateFastFingerprint(targetFile)

            val existing = preMatchedOrigin ?: lookup.findByFile(hash, displayName, fileSize)
            if (existing != null && existing.isActiveLocalOnShelf) {
                targetFile.delete()
                return PreparedImportItem.Existing(
                    row = existing,
                    updatedSource = buildSandboxDisplayPathUpdate(existing, effectiveSourceUri, sourceDisplayPath)
                )
            }

            val reviveTarget = existing
            val existingValidCoverPath = reviveTarget?.book?.coverPath?.takeIf { File(context.filesDir, it).isFile }
            payload = parseLocalFileContent(
                file = targetFile,
                extension = extension,
                cleanTitle = cleanTitle,
                fixedBookUuid = reviveTarget?.book?.bookUuid?.takeIf { it.isNotBlank() },
                fallbackCoverPath = existingValidCoverPath,
                fallbackCoverHash = reviveTarget?.book?.coverHash,
                fallbackCoverProbeState = resolveFallbackCoverProbeState(existingValidCoverPath, reviveTarget),
                lookup = lookup,
                skipCoverExtraction = existingValidCoverPath != null
            )

            return PreparedImportItem.ReadyToInsert(
                payload = payload,
                displayName = displayName,
                effectiveSourceUri = effectiveSourceUri,
                sourceDisplayPath = sourceDisplayPath,
                storedFileUri = targetFile.absolutePath,
                originType = BookSourceOrigin.inferFromUri(effectiveSourceUri, isSandbox = true),
                fileHash = hash,
                fileSize = fileSize,
                fileLastModified = targetFile.lastModified(),
                sandboxFile = targetFile,
                reviveTarget = reviveTarget
            )
        } catch (t: Throwable) {
            cleanupPendingCover(payload)
            if (targetFile.exists()) targetFile.delete()
            throw t
        }
    }

    private fun buildSandboxDisplayPathUpdate(
        existing: BookWithSource,
        effectiveSourceUri: String,
        sourceDisplayPath: String?
    ): BookSourceEntity? {
        val currentSource = existing.source ?: return null
        if (sourceDisplayPath == null || currentSource.originDisplayPath == sourceDisplayPath) return null
        val matchesOrigin = currentSource.originUri == effectiveSourceUri ||
            currentSource.originDisplayPath.isNullOrBlank()
        return if (matchesOrigin) currentSource.copy(originDisplayPath = sourceDisplayPath) else null
    }

    private suspend fun insertPreparedBookInTransaction(
        item: PreparedImportItem.ReadyToInsert,
        explicitCategoryIds: List<Long>
    ): CommittedBookRecord {
        val record = commitBookInTransaction(
            payload = item.payload,
            displayName = item.displayName,
            effectiveSourceUri = item.effectiveSourceUri,
            sourceDisplayPath = item.sourceDisplayPath,
            storedFileUri = item.storedFileUri,
            originType = item.originType,
            fileHash = item.fileHash,
            fileSize = item.fileSize,
            fileLastModified = item.fileLastModified,
            reviveTarget = item.reviveTarget
        )

        if (explicitCategoryIds.isNotEmpty()) {
            categoryDao.insertBookCategoryCrossRefs(
                explicitCategoryIds.map { BookCategoryCrossRef(bookId = record.book.id, categoryId = it) }
            )
        }

        return record
    }

    private fun cleanupPreparedBatchItems(items: List<PreparedImportItem.ReadyToInsert>) {
        synchronized(items) {
            for (item in items) {
                cleanupPendingCover(item.payload)
                item.sandboxFile?.let { file ->
                    if (file.exists()) file.delete()
                }
            }
        }
    }

    private suspend fun parseUriContent(
        fileUri: String,
        extension: String,
        cleanTitle: String,
        fileSize: Long,
        fixedBookUuid: String? = null,
        fallbackCoverPath: String? = null,
        fallbackCoverHash: String? = null,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        lookup: ExistingBookLookup = singleBookLookup,
        skipCoverExtraction: Boolean = false
    ): ParsedBookPayload {
        val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            return parseLocalFileContent(
                file = sandboxFile,
                extension = extension,
                cleanTitle = cleanTitle,
                fixedBookUuid = fixedBookUuid,
                fallbackCoverPath = fallbackCoverPath,
                fallbackCoverHash = fallbackCoverHash,
                fallbackCoverProbeState = fallbackCoverProbeState,
                lookup = lookup,
                skipCoverExtraction = skipCoverExtraction
            )
        }
        if (extension.equals(BookFormat.TXT.extension, ignoreCase = true)) {
            return buildTxtPayload(
                parsed = TxtParser.parseBook(
                    inputStreamProvider = { BookStorageHelper.openInputStream(context, fileUri) },
                    fileSize = fileSize,
                    fallbackTitle = cleanTitle
                ),
                fixedBookUuid = fixedBookUuid,
                fallbackCoverPath = fallbackCoverPath,
                fallbackCoverHash = fallbackCoverHash,
                lookup = lookup
            )
        }
        val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
        return parsePfdContent(
            pfd = pfd,
            extension = extension,
            cleanTitle = cleanTitle,
            fileSize = fileSize,
            fixedBookUuid = fixedBookUuid,
            fallbackCoverPath = fallbackCoverPath,
            fallbackCoverHash = fallbackCoverHash,
            fallbackCoverProbeState = fallbackCoverProbeState,
            lookup = lookup,
            skipCoverExtraction = skipCoverExtraction
        )
    }

    private suspend fun parseLocalFileContent(
        file: File,
        extension: String,
        cleanTitle: String,
        fixedBookUuid: String?,
        fallbackCoverPath: String?,
        fallbackCoverHash: String?,
        fallbackCoverProbeState: CoverProbeState,
        lookup: ExistingBookLookup,
        skipCoverExtraction: Boolean
    ): ParsedBookPayload {
        val resolvedExtension = resolveEffectiveFormatExtension(
            rawExtension = extension,
            readHeader = { sniffFileHeader(file) },
            readZipEntries = { sniffZipEntryNames(file) }
        )
        return when {
            BookFormat.isArchiveFormat(resolvedExtension) -> {
                BookArchiveOpener.open(file, resolvedExtension).use { archive ->
                    parseArchivePayload(
                        archive = archive,
                        extension = resolvedExtension,
                        cleanTitle = cleanTitle,
                        fixedBookUuid = fixedBookUuid,
                        fallbackCoverPath = fallbackCoverPath,
                        fallbackCoverHash = fallbackCoverHash,
                        fallbackCoverProbeState = fallbackCoverProbeState,
                        lookup = lookup,
                        skipCoverExtraction = skipCoverExtraction
                    )
                }
            }
            resolvedExtension.equals(BookFormat.TXT.extension, ignoreCase = true) -> {
                buildTxtPayload(
                    parsed = TxtParser.parseBook(file, cleanTitle),
                    fixedBookUuid = fixedBookUuid,
                    fallbackCoverPath = fallbackCoverPath,
                    fallbackCoverHash = fallbackCoverHash,
                    lookup = lookup
                )
            }
            else -> error("Unsupported file format: .$extension")
        }
    }

    // 接管传入 pfd 的关闭生命周期：归档成功打开后由 archive.close() 释放，其余路径均由本函数确保关闭。
    private suspend fun parsePfdContent(
        pfd: ParcelFileDescriptor,
        extension: String,
        cleanTitle: String,
        fileSize: Long,
        fixedBookUuid: String?,
        fallbackCoverPath: String?,
        fallbackCoverHash: String?,
        fallbackCoverProbeState: CoverProbeState,
        lookup: ExistingBookLookup,
        skipCoverExtraction: Boolean
    ): ParsedBookPayload {
        val resolvedExtension = resolveEffectiveFormatExtension(
            rawExtension = extension,
            readHeader = { sniffPfdHeader(pfd) },
            readZipEntries = { sniffZipEntryNames(pfd) }
        )
        return when {
            BookFormat.isArchiveFormat(resolvedExtension) -> {
                var archive: BookArchive? = null
                try {
                    archive = BookArchiveOpener.open(pfd, resolvedExtension)
                    parseArchivePayload(
                        archive = archive,
                        extension = resolvedExtension,
                        cleanTitle = cleanTitle,
                        fixedBookUuid = fixedBookUuid,
                        fallbackCoverPath = fallbackCoverPath,
                        fallbackCoverHash = fallbackCoverHash,
                        fallbackCoverProbeState = fallbackCoverProbeState,
                        lookup = lookup,
                        skipCoverExtraction = skipCoverExtraction
                    )
                } finally {
                    if (archive != null) {
                        archive.close()
                    } else {
                        runCatching { pfd.close() }
                    }
                }
            }
            resolvedExtension.equals(BookFormat.TXT.extension, ignoreCase = true) -> {
                val txtParsed = pfd.use { descriptor ->
                    TxtParser.parseBook(descriptor, fileSize, cleanTitle)
                }
                buildTxtPayload(
                    parsed = txtParsed,
                    fixedBookUuid = fixedBookUuid,
                    fallbackCoverPath = fallbackCoverPath,
                    fallbackCoverHash = fallbackCoverHash,
                    lookup = lookup
                )
            }
            else -> {
                runCatching { pfd.close() }
                error("Unsupported file format: .$extension")
            }
        }
    }

    private fun resolveEffectiveFormatExtension(
        rawExtension: String,
        readHeader: () -> ByteArray?,
        readZipEntries: (() -> List<String>)? = null
    ): String {
        val normalized = rawExtension.trim().lowercase()
        if (BookFormat.fromExtension(normalized) != null) return normalized
        if (normalized == "fb2.zip") return BookFormat.FB2.extension
        val header = runCatching { readHeader() }.getOrNull() ?: return normalized
        if (isZipMagicHeader(header)) {
            return sniffZipContainerFormat(header, readZipEntries)
        }
        if (header.size >= 68) {
            val ident = String(header, 60, 8, Charsets.ISO_8859_1)
            if (ident == "BOOKMOBI" || ident == "TEXtREAd") {
                return BookFormat.MOBI.extension
            }
        }
        if (looksLikeFb2XmlHeader(header)) {
            return BookFormat.FB2.extension
        }
        return normalized
    }

    private fun isZipMagicHeader(header: ByteArray): Boolean {
        if (header.size < 4) return false
        return header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    private fun looksLikeFb2XmlHeader(header: ByteArray): Boolean {
        if (header.isEmpty()) return false
        val probe = String(header, 0, minOf(header.size, 1024), Charsets.ISO_8859_1)
        val withoutBom = probe.removePrefix("\uFEFF")
        val trimmed = withoutBom.trimStart()
        if (trimmed.startsWith("<?xml", ignoreCase = true)) {
            val declEnd = trimmed.indexOf("?>")
            if (declEnd >= 0 && trimmed.indexOf("<FictionBook", 0, ignoreCase = true) >= 0) return true
        }
        return trimmed.contains("<FictionBook", ignoreCase = true)
    }

    private fun sniffZipContainerFormat(
        header: ByteArray,
        readZipEntries: (() -> List<String>)?
    ): String {
        val entries = runCatching { readZipEntries?.invoke() }.getOrNull().orEmpty()
        if (entries.any { it.equals("META-INF/container.xml", ignoreCase = true) }) {
            return BookFormat.EPUB.extension
        }
        if (entries.any { it.endsWith(".fb2", ignoreCase = true) }) {
            return BookFormat.FB2.extension
        }
        return BookFormat.EPUB.extension
    }

    private fun sniffFileHeader(file: File): ByteArray? {
        val buf = ByteArray(68)
        val read = FileInputStream(file).use { it.read(buf) }
        return if (read > 0) buf.copyOf(read) else null
    }

    private fun sniffZipEntryNames(file: File): List<String> {
        val zip = org.apache.commons.compress.archivers.zip.ZipFile.builder()
            .setFile(file)
            .setIgnoreLocalFileHeader(true)
            .get()
        return zip.use { zf ->
            val names = ArrayList<String>()
            val entries = zf.entries
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory) names.add(entry.name.replace('\\', '/'))
            }
            names
        }
    }

    private fun sniffZipEntryNames(pfd: ParcelFileDescriptor): List<String> {
        val channel = FileInputStream(pfd.fileDescriptor).channel
        val originalPos = runCatching { channel.position() }.getOrNull()
        return try {
            channel.position(0L)
            val zip = org.apache.commons.compress.archivers.zip.ZipFile.builder()
                .setSeekableByteChannel(channel)
                .setIgnoreLocalFileHeader(true)
                .get()
            zip.use { zf ->
                val names = ArrayList<String>()
                val entries = zf.entries
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory) names.add(entry.name.replace('\\', '/'))
                }
                names
            }
        } catch (_: Throwable) {
            emptyList()
        } finally {
            if (originalPos != null) runCatching { channel.position(originalPos) }
        }
    }

    private fun sniffPfdHeader(pfd: ParcelFileDescriptor): ByteArray? {
        val channel = FileInputStream(pfd.fileDescriptor).channel
        val originalPos = channel.position()
        return try {
            channel.position(0L)
            val buffer = java.nio.ByteBuffer.allocate(68)
            val read = channel.read(buffer)
            if (read > 0) buffer.array().copyOf(read) else null
        } finally {
            runCatching { channel.position(originalPos) }
        }
    }

    private suspend fun buildTxtPayload(
        parsed: ParsedBook,
        fixedBookUuid: String?,
        fallbackCoverPath: String?,
        fallbackCoverHash: String?,
        lookup: ExistingBookLookup
    ): ParsedBookPayload {
        val finalUuid = fixedBookUuid ?: lookup.reserveUuid(parsed.bookUuid)
        return ParsedBookPayload(
            parsed = parsed.copy(bookUuid = finalUuid),
            bookUuid = finalUuid,
            coverRelativePath = fallbackCoverPath,
            coverHash = fallbackCoverHash,
            coverProbeState = if (fallbackCoverPath != null) CoverProbeState.READY else CoverProbeState.MISSING
        )
    }

    private suspend fun parseArchivePayload(
        archive: BookArchive,
        extension: String,
        cleanTitle: String,
        fixedBookUuid: String?,
        fallbackCoverPath: String?,
        fallbackCoverHash: String?,
        fallbackCoverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        lookup: ExistingBookLookup = singleBookLookup,
        skipCoverExtraction: Boolean = false
    ): ParsedBookPayload {
        val info = when (archive) {
            is EpubArchive -> EpubParser.parseEpub(archive, cleanTitle)
            is MobiArchive -> MobiParser.parseMobi(archive, cleanTitle, extension)
            is Fb2Archive -> Fb2Parser.parse(archive, cleanTitle)
            else -> error("Unsupported archive type: $extension")
        }
        val finalUuid = fixedBookUuid ?: lookup.reserveUuid(info.bookUuid)
        var coverProbeState = if (fallbackCoverPath != null) CoverProbeState.READY else fallbackCoverProbeState
        var pendingCoverFile: File? = null
        var pendingCoverHash: String? = null

        if (!skipCoverExtraction && info.coverPath != null) {
            val stagedCover = extractNormalizedStagingCover(archive, info.coverPath)
            if (stagedCover != null) {
                pendingCoverFile = stagedCover.first
                pendingCoverHash = stagedCover.second
                coverProbeState = CoverProbeState.READY
            } else if (fallbackCoverPath == null) {
                coverProbeState = CoverProbeState.MISSING
            }
        } else if (fallbackCoverPath == null) {
            coverProbeState = CoverProbeState.MISSING
        }

        return ParsedBookPayload(
            parsed = info.copy(bookUuid = finalUuid),
            bookUuid = finalUuid,
            coverRelativePath = fallbackCoverPath,
            coverHash = fallbackCoverHash,
            coverProbeState = coverProbeState,
            pendingCoverFile = pendingCoverFile,
            pendingCoverHash = pendingCoverHash
        )
    }

    private fun extractNormalizedStagingCover(
        archive: BookArchive,
        coverPath: String
    ): Pair<File, String>? {
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val stagingFile = File(
            coversDir,
            "parse_${UUID.randomUUID()}${BookStorageHelper.TEMP_FILE_SUFFIX}"
        )
        return try {
            val rawCoverBytes = EpubParser.readCoverBytes(archive, coverPath)
            if (rawCoverBytes == null || rawCoverBytes.isEmpty()) {
                return null
            }
            val coverHash = BookStorageHelper.writeNormalizedCoverWithHash(rawCoverBytes, stagingFile)
            if (stagingFile.exists() && stagingFile.length() > 0L) {
                stagingFile to coverHash
            } else {
                stagingFile.delete()
                null
            }
        } catch (ce: CancellationException) {
            stagingFile.delete()
            throw ce
        } catch (e: Exception) {
            stagingFile.delete()
            Log.w(TAG, "Failed to extract cover '$coverPath' during archive parse", e)
            null
        }
    }

    private suspend fun resolveUniqueBookUuid(candidateUuid: String?): String {
        val rawUuid = candidateUuid?.ifBlank { null } ?: UUID.randomUUID().toString()
        var currentUuid = rawUuid
        while (bookDao.getBookByUuid(currentUuid) != null) {
            currentUuid = "${rawUuid}_${UUID.randomUUID().toString().take(UUID_COLLISION_SUFFIX_LENGTH)}"
        }
        return currentUuid
    }

    /**
     * 在 Room 事务内落库新导入书目，或原地复活/挂接已有书目档案（档案元数据与封面优先，仅回填缺失项）。
     */
    private suspend fun commitBookInTransaction(
        payload: ParsedBookPayload,
        displayName: String,
        effectiveSourceUri: String,
        sourceDisplayPath: String?,
        storedFileUri: String,
        originType: BookSourceOrigin,
        fileHash: String,
        fileSize: Long,
        fileLastModified: Long,
        reviveTarget: BookWithSource?
    ): CommittedBookRecord {
        val parsed = payload.parsed
        val now = System.currentTimeMillis()
        val bookId: Long
        val persistedBook: BookEntity

        if (reviveTarget != null) {
            val existingBook = reviveTarget.book
            bookId = existingBook.id
            val resolvedUuid = existingBook.bookUuid.ifBlank { payload.bookUuid }
            val nextCoverPath = existingBook.coverPath?.takeIf { File(context.filesDir, it).isFile }
                ?: payload.coverRelativePath
            val nextCoverHash = if (nextCoverPath == existingBook.coverPath) {
                existingBook.coverHash
            } else {
                payload.coverHash
            }
            val nextCoverState = if (nextCoverPath != null) {
                CoverProbeState.READY
            } else {
                payload.coverProbeState
            }
            persistedBook = existingBook.mergeParsedMetadataArchiveFirst(parsed).copy(
                bookUuid = resolvedUuid,
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = if (existingBook.shelfState != ShelfState.ON_SHELF) now else existingBook.shelfStateUpdatedAt,
                totalChapters = parsed.chapters.size,
                wordCount = parsed.wordCount,
                coverPath = nextCoverPath,
                coverHash = nextCoverHash,
                coverUpdatedAt = if (nextCoverHash != existingBook.coverHash) now else existingBook.coverUpdatedAt,
                coverProbeState = nextCoverState
            )
            bookDao.updateBook(persistedBook)
            bookDao.deleteTombstones(listOf(resolvedUuid))
            bookDao.deleteChaptersByBookId(bookId)
        } else {
            val newEntity = BookEntity(
                bookUuid = payload.bookUuid,
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = now,
                title = parsed.title,
                author = parsed.author,
                description = parsed.description,
                series = parsed.series,
                seriesPosition = parsed.seriesPosition,
                coverPath = payload.coverRelativePath,
                coverHash = payload.coverHash,
                coverUpdatedAt = if (payload.coverHash != null) now else 0L,
                coverProbeState = payload.coverProbeState,
                wordCount = parsed.wordCount,
                totalChapters = parsed.chapters.size,
                metadataJson = parsed.toMetadataPayload().encodeOrNull(),
                metadataUpdatedAt = now,
                createdAt = now
            )
            bookId = bookDao.insertBook(newEntity)
            persistedBook = newEntity.copy(id = bookId)
            bookDao.deleteTombstones(listOf(payload.bookUuid))
        }

        val existingSource = reviveTarget?.source
        val resolvedOriginType = if (existingSource?.originType?.isRemote == true && !originType.isRemote) {
            existingSource.originType
        } else {
            originType
        }
        val resolvedOriginUri = if (existingSource?.originType?.isRemote == true && !originType.isRemote) {
            existingSource.originUri
        } else {
            effectiveSourceUri
        }
        val resolvedDisplayPath = sourceDisplayPath ?: existingSource?.originDisplayPath

        val sourceEntity = BookSourceEntity(
            bookId = bookId,
            originType = resolvedOriginType,
            originUri = resolvedOriginUri,
            originDisplayPath = resolvedDisplayPath,
            originMetaJson = existingSource?.originMetaJson,
            localFileUri = storedFileUri,
            originalFileName = displayName,
            fileHash = fileHash,
            fileSize = fileSize,
            format = parsed.format,
            charset = parsed.charset.ifBlank { com.dollchestra.aperire.domain.book.BookSource.DEFAULT_CHARSET },
            fileLastModified = fileLastModified,
            attachedAt = now,
            parserVersion = ParserVersions.currentForFormat(parsed.format)
        )
        bookDao.upsertSource(sourceEntity)

        if (fileHash.isNotBlank()) {
            bookDao.upsertFingerprint(
                BookFingerprintEntity(
                    bookId = bookId,
                    fileHash = fileHash,
                    fileSize = fileSize,
                    format = parsed.format,
                    recordedAt = now
                )
            )
        }

        val manifestEntity = BookManifestEntity(
            bookId = bookId,
            tocJson = if (parsed.tocTree.isNotEmpty()) Json.encodeToString(parsed.tocTree) else null,
            illustrationsJson = null
        )
        bookDao.upsertManifest(manifestEntity)

        val chaptersToInsert = parsed.toChapterEntities(bookId)
        bookDao.insertChapters(chaptersToInsert)

        val maxChapterIndex = (chaptersToInsert.size - 1).coerceAtLeast(0)
        val existingProgress = if (reviveTarget != null) bookDao.getProgress(bookId) else null
        val progressEntity = if (existingProgress != null) {
            val clamped = existingProgress.copy(
                resumeChapterIndex = existingProgress.resumeChapterIndex.coerceIn(0, maxChapterIndex),
                readChapterIndex = existingProgress.readChapterIndex.coerceIn(0, maxChapterIndex)
            )
            if (clamped != existingProgress) {
                bookDao.upsertProgress(clamped)
            }
            clamped
        } else {
            ReadingProgressEntity(
                bookId = bookId,
                resumeChapterIndex = 0,
                resumeCharOffset = 0,
                resumeProgressPercent = 0f
            ).also { bookDao.upsertProgress(it) }
        }

        return CommittedBookRecord(
            book = persistedBook.toDomain(source = sourceEntity, manifest = manifestEntity),
            chapters = chaptersToInsert.map { it.toDomain() },
            progress = progressEntity.toDomain()
        )
    }

    private fun resolveFallbackCoverProbeState(
        existingValidCoverPath: String?,
        reviveTarget: BookWithSource?
    ): CoverProbeState = if (existingValidCoverPath != null) {
        CoverProbeState.READY
    } else {
        reviveTarget?.book?.coverProbeState ?: CoverProbeState.UNPROBED
    }

    /**
     * 从本地源文件重新提取原始书目元数据并清除用户编辑态标记（不修改正文/章节/阅读进度/封面）。
     */
    suspend fun restoreOriginalBookMetadata(bookId: Long): Result<Book> = withContext(Dispatchers.IO) {
        bookLockFor(bookId).withLock {
            runCatching {
                val row = bookDao.getBookById(bookId)
                    ?: throw BookFileNotFoundException("book:$bookId")
                val source = row.source
                val localFileUri = source?.localFileUri?.takeIf(String::isNotBlank)
                    ?: throw BookFileNotFoundException("book:$bookId")
                val format = source.format.orEmpty().lowercase()
                val fallbackTitle = BookFormat.stripBookExtension(source.originalFileName)
                    .ifBlank { row.book.title }
                val existingMeta = row.book.metadata()
                val now = System.currentTimeMillis()

                val restoredEntity = if (BookFormat.isArchiveFormat(format)) {
                    BookArchiveOpener.open(context, localFileUri, format).use { archive ->
                        val parsed = when (archive) {
                            is EpubArchive -> EpubParser.parseEpub(archive, fallbackTitle)
                            is MobiArchive -> MobiParser.parseMobi(archive, fallbackTitle, format)
                            is Fb2Archive -> Fb2Parser.parse(archive, fallbackTitle)
                            else -> error("Unsupported archive format for metadata restore: $format")
                        }
                        val restoredMeta = parsed.toMetadataPayload().copy(
                            pageProgressionDirection = parsed.pageProgressionDirection ?: existingMeta.pageProgressionDirection,
                            primaryWritingMode = parsed.primaryWritingMode ?: existingMeta.primaryWritingMode,
                            editedFields = null,
                        )
                        row.book.copy(
                            title = parsed.title.ifBlank { fallbackTitle },
                            author = parsed.author,
                            description = parsed.description,
                            series = parsed.series,
                            seriesPosition = parsed.seriesPosition,
                            metadataJson = restoredMeta.encodeOrNull(),
                            metadataUpdatedAt = now,
                        )
                    }
                } else {
                    val preservedLayoutMeta = BookMetadataPayload(
                        pageProgressionDirection = existingMeta.pageProgressionDirection,
                        primaryWritingMode = existingMeta.primaryWritingMode,
                    )
                    row.book.copy(
                        title = fallbackTitle,
                        author = null,
                        description = null,
                        series = null,
                        seriesPosition = null,
                        metadataJson = preservedLayoutMeta.encodeOrNull(),
                        metadataUpdatedAt = now,
                    )
                }

                val manifest = db.withTransaction {
                    bookDao.updateBook(restoredEntity)
                    bookDao.getManifest(bookId)
                }
                val domain = restoredEntity.toDomain(source = source, manifest = manifest)
                bookRepository.cache.putBook(domain, includesManifest = manifest != null)
                domain
            }
        }
    }

    /**
     * 档案元数据优先合并：用户显式编辑/清空过的字段绝不被覆写，其余已有非空字段保持优先、仅补全空缺项。
     */
    private fun BookEntity.mergeParsedMetadataArchiveFirst(parsed: ParsedBook): BookEntity {
        val currentMeta = metadata()
        val edited = currentMeta.editedFields.orEmpty()
        fun keepOrFill(field: BookMetadataField, currentVal: String?, parsedVal: String?): String? {
            if (field.storageKey in edited) return currentVal?.takeIf(String::isNotBlank)
            return currentVal?.takeIf(String::isNotBlank) ?: parsedVal
        }
        val nextSeries = keepOrFill(BookMetadataField.Series, series, parsed.series)
        val nextSeriesPos = when {
            nextSeries.isNullOrBlank() -> null
            BookMetadataField.SeriesPosition.storageKey in edited -> seriesPosition
            else -> seriesPosition ?: parsed.seriesPosition
        }
        val mergedMeta = currentMeta.mergeWith(
            other = parsed.toMetadataPayload(),
            preferOther = false,
            selfLegacyAuthor = author,
            otherLegacyAuthor = parsed.author,
        )
        val nextAuthor = mergedMeta.authors?.let(BookMetadataSanitizer::joinCreators)
            ?: keepOrFill(BookMetadataField.Author, author, parsed.author)
        return copy(
            title = if (BookMetadataField.Title.storageKey in edited) title.ifBlank { parsed.title } else title.ifBlank { parsed.title },
            author = nextAuthor,
            description = keepOrFill(BookMetadataField.Description, description, parsed.description),
            series = nextSeries,
            seriesPosition = nextSeriesPos,
            metadataJson = mergedMeta.encodeOrNull(),
        )
    }

    private fun ParsedBook.toMetadataPayload(): BookMetadataPayload = BookMetadataPayload(
        originalTitle = originalTitle,
        titleSort = titleSort,
        authorSort = authorSort,
        subtitle = subtitle,
        authors = authors.takeIf { it.isNotEmpty() },
        illustrator = illustrator,
        illustrators = illustrators.takeIf { it.isNotEmpty() },
        translator = translator,
        translators = translators.takeIf { it.isNotEmpty() },
        publisher = publisher,
        publishDate = publishDate,
        extent = extent,
        publicationType = publicationType,
        sourceUrl = sourceUrl,
        isbn = isbn,
        language = language,
        subjects = subjects,
        subjectList = subjectList.takeIf { it.isNotEmpty() },
        rights = rights,
        pageProgressionDirection = pageProgressionDirection,
        primaryWritingMode = primaryWritingMode,
    )

    private fun ParsedBook.toChapterEntities(bookId: Long): List<ChapterEntity> =
        chapters.mapIndexed { idx, ch ->
            ChapterEntity(
                bookId = bookId,
                index = idx,
                title = ch.title,
                startByteOffset = ch.startByteOffset,
                byteLength = ch.byteLength,
                resourcePath = ch.resourcePath,
                charCount = ch.charCount,
                anchorId = ch.anchorId
            )
        }
}

/**
 * 现有书库的多维防重特征索引集合，供扫描与导入管道进行极速去重。
 */
data class ExistingBookFingerprints(
    val sourceUris: Set<String> = emptySet(),
    val fileNamesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val titlesAndSizes: Set<Pair<String, Long>> = emptySet(),
    val fileHashes: Set<String> = emptySet()
) {
    companion object {
        fun normalizeTitle(rawTitle: String): String =
            BookFormat.stripBookExtension(rawTitle.trim()).lowercase().trim()
    }

    fun matches(uriString: String?, name: String, size: Long, fileHash: String? = null): Boolean {
        if (fileHash != null && fileHash in fileHashes) return true
        if (uriString != null && uriString in sourceUris) return true
        if (name to size in fileNamesAndSizes) return true
        val trimmedName = name.trim()
        if (trimmedName != name && trimmedName to size in fileNamesAndSizes) return true
        val cleanName = normalizeTitle(trimmedName)
        return cleanName to size in titlesAndSizes
    }
}
