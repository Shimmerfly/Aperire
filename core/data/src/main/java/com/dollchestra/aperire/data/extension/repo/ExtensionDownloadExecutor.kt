package com.dollchestra.aperire.data.extension.repo

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookCategoryCrossRef
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookMetadataPayload
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookmarkEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.db.RemoteBookBindingEntity
import com.dollchestra.aperire.data.db.RemoteBookDao
import com.dollchestra.aperire.data.db.RemoteChapterCacheEntity
import com.dollchestra.aperire.data.extension.builder.Epub3Asset
import com.dollchestra.aperire.data.extension.builder.Epub3BuildSpec
import com.dollchestra.aperire.data.extension.builder.Epub3Builder
import com.dollchestra.aperire.data.extension.builder.Epub3ChapterInput
import com.dollchestra.aperire.data.extension.builder.OnlineChapterBundleFormatter
import com.dollchestra.aperire.data.parser.RustExportAnnotationsDto
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.PreparedShareBook
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.extension.ClickableTag
import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.extension.OnlineTocMapper
import com.dollchestra.aperire.domain.extension.OnlineTocMapper.BuiltOnlineToc
import com.dollchestra.aperire.domain.extension.OnlineTocMapper.RemappedOnlineToc
import com.dollchestra.aperire.domain.extension.RemoteBookBinding
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteUpdateBatchResult
import com.dollchestra.aperire.domain.extension.RemoteUpdateCheckResult
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.WorkSerialStatus
import com.dollchestra.aperire.domain.extension.WritingModeHint
import com.dollchestra.aperire.domain.extension.computeChapterSyncDiff
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class ExtensionDownloadProgress(
    val completedChapters: Int,
    val totalChapters: Int,
    val isBuildingEpub: Boolean = false,
)

class ExtensionDownloadExecutor(
    context: Context,
    private val extensionRepository: ExtensionRepositoryManager,
    private val bookRepository: BookRepository,
    private val onlineChapterLoader: OnlineChapterAssetLoader,
) {
    companion object {
        private const val TAG = "ExtensionDownloadExec"
        const val MANUAL_BATCH_UPDATE_COOLDOWN_MS = 2L * 60L * 1000L
        const val SILENT_BATCH_UPDATE_COOLDOWN_MS = 15L * 60L * 1000L
    }

    private val appContext = context.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val bookDao = db.bookDao()
    private val categoryDao = db.categoryDao()
    private val bookmarkDao = db.bookmarkDao()
    private val remoteBookDao = db.remoteBookDao()
    private val shelfWriteMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val updateChecker by lazy {
        ExtensionUpdateChecker(
            extensionRepository = extensionRepository,
            bookRepository = bookRepository,
            bookDao = bookDao,
            remoteBookDao = remoteBookDao,
        )
    }

    fun observeAllBindings(): Flow<List<RemoteBookBinding>> =
        remoteBookDao.observeAllBindings().map { rows -> rows.map { it.toDomain() } }

    fun observeBinding(bookUuid: String): Flow<RemoteBookBinding?> =
        remoteBookDao.observeBindingByBookUuid(bookUuid).map { it?.toDomain() }

    fun observeCachedChapterIds(bookUuid: String): Flow<Set<String>> =
        remoteBookDao.observeCachedChapterIds(bookUuid).map { it.toSet() }

    fun observeCachedChapterCount(bookUuid: String): Flow<Int> =
        remoteBookDao.observeCachedChapterCount(bookUuid)

    suspend fun getBindingByRemoteKey(extensionId: String, remoteWorkId: String): RemoteBookBinding? =
        remoteBookDao.getBindingByRemoteKey(extensionId, remoteWorkId)?.toDomain()

    suspend fun getBindingByBookUuid(bookUuid: String): RemoteBookBinding? =
        remoteBookDao.getBindingByBookUuid(bookUuid)?.toDomain()

    fun observeHasCheckableOnlineBooks(): Flow<Boolean> =
        updateChecker.observeHasCheckableOnlineBooks()

    suspend fun checkForUpdates(bookUuid: String): RemoteUpdateCheckResult? =
        updateChecker.checkForUpdates(bookUuid)

    suspend fun checkAllOnShelfForUpdates(
        cooldownMs: Long = MANUAL_BATCH_UPDATE_COOLDOWN_MS,
        nowMs: Long = System.currentTimeMillis(),
    ): RemoteUpdateBatchResult =
        updateChecker.checkAllOnShelfForUpdates(cooldownMs = cooldownMs, nowMs = nowMs)

    /**
     * 零下载将在线作品加入书架：仅落盘书目元数据、封面、全量目录树与远端绑定，不预下载章节正文。
     * 若传入 [ephemeralUuidToMigrate]，同步将临时试读缓存无缝迁移为持久化章节与图片缓存。
     */
    suspend fun addWorkToShelf(
        extensionId: String,
        workId: String,
        preloadedDetail: RemoteWorkDetail? = null,
        preloadedToc: List<RemoteTocNode>? = null,
        targetCategoryIds: List<Long> = emptyList(),
        ephemeralUuidToMigrate: String? = null,
    ): Long = withContext(Dispatchers.IO) {
        val originUri = OnlineTocMapper.canonicalOriginUri(extensionId, workId)
        val existing = findExistingBook(extensionId, workId, originUri)

        if (existing != null) {
            val now = System.currentTimeMillis()
            val bookId = existing.id
            if (existing.shelfState != ShelfState.ON_SHELF) {
                bookRepository.restoreBookToShelf(bookId)
            }
            if (targetCategoryIds.isNotEmpty()) {
                categoryDao.insertBookCategoryCrossRefs(
                    targetCategoryIds.map { BookCategoryCrossRef(bookId, it) }
                )
            }
            val currentChapters = bookRepository.getChapters(bookId)
            val chapters = if (currentChapters.isEmpty() || preloadedToc != null) {
                syncOnlineBookToc(
                    bookId = bookId,
                    preloadedDetail = preloadedDetail,
                    preloadedToc = preloadedToc,
                )
            } else {
                ensureBindingPresent(existing, extensionId, workId, preloadedDetail, currentChapters.size, now)
                currentChapters
            }
            if (!ephemeralUuidToMigrate.isNullOrBlank()) {
                onlineChapterLoader.promoteEphemeralCache(
                    ephemeralUuid = ephemeralUuidToMigrate,
                    targetBookUuid = existing.bookUuid,
                    bookId = bookId,
                    chapters = chapters,
                )
            }
            return@withContext bookId
        }

        val detail = preloadedDetail ?: extensionRepository.getWorkDetail(extensionId, workId)
        val toc = preloadedToc ?: extensionRepository.getToc(extensionId, workId)
        val episodes = toc.filter { !it.isGroup }
        val committedCover = downloadAndCommitCover(extensionId, detail)

        val (savedBook, savedChapters) = shelfWriteMutex.withLock {
            // 并发双检，防止重复入库
            findExistingBook(extensionId, workId, originUri)?.let { raced ->
                val racedChapters = bookRepository.getChapters(raced.id)
                return@withLock raced to racedChapters
            }

            val now = System.currentTimeMillis()
            val candidateUuid = ephemeralUuidToMigrate?.takeIf { it.isNotBlank() }
            val bookUuid = if (candidateUuid != null && bookDao.getBookByUuid(candidateUuid) == null) {
                candidateUuid
            } else {
                UUID.randomUUID().toString()
            }
            val (writingMode, pageProgression) = OnlineTocMapper.resolveWritingLayoutHints(detail.writingMode)
            val subjects = buildSubjectsString(detail)
            val initialBuilt = OnlineTocMapper.buildChaptersAndToc(
                bookId = 0L,
                tocNodes = toc,
            )
            val initialWordCount = OnlineTocMapper.parseWordCountFromMetrics(detail.metrics)
                ?: initialBuilt.totalEstimatedChars
            val tocJson = json.encodeToString(initialBuilt.tocTree)

            db.withTransaction {
                val bookEntity = BookEntity(
                    bookUuid = bookUuid,
                    shelfState = ShelfState.ON_SHELF,
                    shelfStateUpdatedAt = now,
                    title = detail.title.ifBlank { workId },
                    author = detail.authorName.takeIf { it.isNotBlank() },
                    description = detail.description.takeIf { it.isNotBlank() },
                    coverPath = committedCover?.second,
                    coverHash = committedCover?.first,
                    coverUpdatedAt = if (committedCover != null) now else 0L,
                    coverProbeState = if (committedCover != null) CoverProbeState.READY else CoverProbeState.MISSING,
                    wordCount = initialWordCount,
                    totalChapters = episodes.size,
                    metadataJson = BookMetadataPayload(
                        subtitle = detail.subtitle?.takeIf { it.isNotBlank() },
                        sourceUrl = detail.webUrl.takeIf { it.isNotBlank() },
                        language = detail.language.takeIf { it.isNotBlank() },
                        subjects = subjects,
                        pageProgressionDirection = pageProgression,
                        primaryWritingMode = writingMode,
                    ).encodeOrNull(),
                    metadataUpdatedAt = now,
                    createdAt = now,
                )
                val newId = bookDao.insertBook(bookEntity)
                val sourceEntity = BookSourceEntity(
                    bookId = newId,
                    originType = BookSourceOrigin.ONLINE_PLUGIN,
                    originUri = originUri,
                    originDisplayPath = detail.webUrl.takeIf { it.isNotBlank() },
                    localFileUri = null,
                    originalFileName = "${detail.title.ifBlank { workId }}.epub",
                    format = BookFormat.EPUB.extension,
                    attachedAt = now,
                )
                bookDao.upsertSource(sourceEntity)

                val manifestEntity = BookManifestEntity(
                    bookId = newId,
                    tocJson = tocJson,
                    illustrationsJson = null,
                )
                bookDao.upsertManifest(manifestEntity)

                val boundChapters = initialBuilt.chapters.map { it.copy(bookId = newId) }
                if (boundChapters.isNotEmpty()) {
                    bookDao.insertChapters(boundChapters.map { ChapterEntity.fromDomain(it) })
                }

                if (targetCategoryIds.isNotEmpty()) {
                    categoryDao.insertBookCategoryCrossRefs(
                        targetCategoryIds.map { BookCategoryCrossRef(newId, it) }
                    )
                }

                remoteBookDao.upsertBinding(
                    RemoteBookBindingEntity.fromDomain(
                        RemoteBookBinding(
                            bookUuid = bookUuid,
                            extensionId = extensionId,
                            remoteWorkId = workId,
                            remoteUrl = detail.webUrl,
                            authorId = detail.authorId,
                            workStatus = detail.status,
                            remoteUpdatedAt = detail.updatedAt,
                            lastSyncedAt = now,
                            latestKnownChapterCount = episodes.size,
                            hasUnreadRemoteUpdate = false,
                        )
                    )
                )

                bookEntity.copy(id = newId).toDomain(source = sourceEntity, manifest = manifestEntity) to boundChapters
            }
        }

        bookRepository.cache.putBook(savedBook, includesManifest = true)
        bookRepository.cache.putChapters(savedBook.id, savedChapters)

        if (!ephemeralUuidToMigrate.isNullOrBlank()) {
            onlineChapterLoader.promoteEphemeralCache(
                ephemeralUuid = ephemeralUuidToMigrate,
                targetBookUuid = savedBook.bookUuid,
                bookId = savedBook.id,
                chapters = savedChapters,
            )
        }

        savedBook.id
    }

    /**
     * 刷新已入架在线书籍的目录树与元数据，按 `remoteChapterId` 自动重映射阅读进度与书签位置。
     */
    suspend fun syncOnlineBookToc(
        bookId: Long,
        preloadedDetail: RemoteWorkDetail? = null,
        preloadedToc: List<RemoteTocNode>? = null,
    ): List<Chapter> = withContext(Dispatchers.IO) {
        val book = bookRepository.getBook(bookId)
            ?: throw IllegalStateException("Book $bookId not found")
        val existingBinding = remoteBookDao.getBindingByBookUuid(book.bookUuid)?.toDomain()
        val (extensionId, workId) = existingBinding?.let { it.extensionId to it.remoteWorkId }
            ?: book.parseOnlineExtensionKey()
            ?: throw IllegalStateException("Book $bookId is not linked to an online extension")

        val detail = preloadedDetail ?: runCatching {
            extensionRepository.getWorkDetail(extensionId, workId)
        }.getOrNull()
        val toc = preloadedToc ?: extensionRepository.getToc(extensionId, workId)
        val episodes = toc.filter { !it.isGroup }
        if (episodes.isEmpty()) {
            return@withContext bookRepository.getChapters(bookId)
        }

        val oldChapters = bookRepository.getChapters(bookId)
        val oldProgress = bookRepository.getProgress(bookId)
        val oldBookmarks = bookmarkDao.getActiveBookmarksForBookSnapshot(bookId).map { it.toDomain() }

        val remapped = OnlineTocMapper.remapPositions(
            bookId = bookId,
            oldChapters = oldChapters,
            newTocNodes = toc,
            oldProgress = oldProgress,
            oldBookmarks = oldBookmarks,
        )
        val tocJson = json.encodeToString(remapped.built.tocTree)
        val now = System.currentTimeMillis()
        val resolvedWordCount = detail?.let { OnlineTocMapper.parseWordCountFromMetrics(it.metrics) }
            ?: remapped.built.totalEstimatedChars

        val committedCover = if (book.coverPath == null && detail != null) {
            downloadAndCommitCover(extensionId, detail)
        } else {
            null
        }

        val updatedBook = persistSyncedOnlineTocTransaction(
            bookId = bookId,
            extensionId = extensionId,
            workId = workId,
            detail = detail,
            existingBinding = existingBinding,
            remapped = remapped,
            tocJson = tocJson,
            resolvedWordCount = resolvedWordCount,
            committedCover = committedCover,
            now = now,
        )

        if (updatedBook != null) {
            bookRepository.cache.putBook(updatedBook, includesManifest = true)
            bookRepository.cache.putChapters(bookId, remapped.built.chapters)
            val remappedProgress = remapped.remappedProgress
            if (remapped.progressChanged && remappedProgress != null) {
                bookRepository.cache.putAndMarkPersistedProgress(remappedProgress, now)
            }
        }
        remapped.built.chapters
    }

    private suspend fun persistSyncedOnlineTocTransaction(
        bookId: Long,
        extensionId: String,
        workId: String,
        detail: RemoteWorkDetail?,
        existingBinding: RemoteBookBinding?,
        remapped: RemappedOnlineToc,
        tocJson: String,
        resolvedWordCount: Long,
        committedCover: Pair<String, String>?,
        now: Long,
    ): Book? = db.withTransaction {
        val row = bookDao.getBookById(bookId) ?: return@withTransaction null
        val currentManifest = bookDao.getManifest(bookId)
        val updatedBookEntity = buildSyncedBookEntity(
            existing = row.book,
            detail = detail,
            built = remapped.built,
            resolvedWordCount = resolvedWordCount,
            committedCover = committedCover,
            now = now,
        )
        bookDao.updateBook(updatedBookEntity)

        val updatedManifest = BookManifestEntity(
            bookId = bookId,
            tocJson = tocJson,
            illustrationsJson = currentManifest?.illustrationsJson,
        )
        bookDao.upsertManifest(updatedManifest)
        bookDao.deleteChaptersByBookId(bookId)
        bookDao.insertChapters(remapped.built.chapters.map { ChapterEntity.fromDomain(it) })

        val remappedProgress = remapped.remappedProgress
        if (remapped.progressChanged && remappedProgress != null) {
            bookDao.upsertProgress(ReadingProgressEntity.fromDomain(remappedProgress))
        }
        if (remapped.bookmarksChanged) {
            bookmarkDao.deleteBookmarksForBook(bookId)
            if (remapped.remappedBookmarks.isNotEmpty()) {
                bookmarkDao.upsertBookmarks(
                    remapped.remappedBookmarks.map { BookmarkEntity.fromDomain(it.copy(id = 0L)) }
                )
            }
        }

        val binding = buildSyncedRemoteBinding(
            bookUuid = updatedBookEntity.bookUuid,
            extensionId = extensionId,
            workId = workId,
            detail = detail,
            existingBinding = existingBinding,
            fallbackSourceUrl = updatedBookEntity.metadata().sourceUrl.orEmpty(),
            chapterCount = remapped.built.chapters.size,
            now = now,
        )
        remoteBookDao.upsertBinding(RemoteBookBindingEntity.fromDomain(binding))
        updatedBookEntity.toDomain(source = row.source, manifest = updatedManifest)
    }

    /**
     * 执行离线缓存 / 增量追更：直接按单章 JSON 增量补齐 `RemoteChapterCache`，不再自动构建全本 EPUB。
     */
    suspend fun executeDownload(
        spec: ExtensionDownloadSpec,
        targetCategoryIds: List<Long>,
        existingBookId: Long?,
        onProgress: (ExtensionDownloadProgress) -> Unit,
    ): Long = withContext(Dispatchers.IO) {
        val detail = extensionRepository.getWorkDetail(spec.extensionId, spec.remoteWorkId)
        val toc = extensionRepository.getToc(spec.extensionId, spec.remoteWorkId)
        val allEpisodes = toc.filter { !it.isGroup }
        require(allEpisodes.isNotEmpty()) {
            "No downloadable chapters found for ${spec.extensionId}/${spec.remoteWorkId}"
        }

        val selectedSet = spec.selectedChapterIds?.takeIf { it.isNotEmpty() }?.toSet()
        val targetEpisodes = selectedSet?.let { set -> allEpisodes.filter { it.id in set } } ?: allEpisodes
        require(targetEpisodes.isNotEmpty()) {
            "Selected chapter list is empty for ${spec.extensionId}/${spec.remoteWorkId}"
        }

        val bookId = if (existingBookId != null && bookRepository.getBook(existingBookId) != null) {
            syncOnlineBookToc(
                bookId = existingBookId,
                preloadedDetail = detail,
                preloadedToc = toc,
            )
            existingBookId
        } else {
            addWorkToShelf(
                extensionId = spec.extensionId,
                workId = spec.remoteWorkId,
                preloadedDetail = detail,
                preloadedToc = toc,
                targetCategoryIds = targetCategoryIds,
            )
        }

        val book = bookRepository.getBook(bookId)
            ?: throw IllegalStateException("Book $bookId disappeared during offline cache")
        val bookUuid = book.bookUuid
        val chapterDir = OnlineChapterAssetLoader.persistentChapterDir(appContext, bookUuid).apply { mkdirs() }

        val validCachedById = remoteBookDao.getChaptersForBook(bookUuid)
            .filter { File(chapterDir, it.localFileName).isFile }
            .associate { it.chapterId to it.toDomain() }

        val toFetch = computeChapterSyncDiff(
            remoteEpisodes = targetEpisodes,
            cachedById = validCachedById,
            selectedChapterIds = selectedSet,
        )

        val totalChapters = targetEpisodes.size
        var completed = (totalChapters - toFetch.size).coerceAtLeast(0)
        onProgress(ExtensionDownloadProgress(completedChapters = completed, totalChapters = totalChapters))

        val orderById = allEpisodes.mapIndexed { idx, ep -> ep.id to idx }.toMap()
        for (episode in toFetch) {
            currentCoroutineContext().ensureActive()
            val content = extensionRepository.getChapterContent(
                extensionId = spec.extensionId,
                workId = spec.remoteWorkId,
                chapterId = episode.id,
            )
            onlineChapterLoader.persistFetchedChapter(
                bookId = bookId,
                bookUuid = bookUuid,
                chapterId = episode.id,
                chapterIndex = orderById[episode.id] ?: completed,
                fallbackTitle = episode.title,
                groupId = episode.groupId,
                groupTitle = episode.groupTitle,
                remoteUpdatedAt = episode.updatedAt,
                content = content,
                isEphemeral = false,
            )
            completed++
            onProgress(ExtensionDownloadProgress(completedChapters = completed, totalChapters = totalChapters))
        }

        remoteBookDao.updateRemoteUpdateFlag(
            bookUuid = bookUuid,
            hasUpdate = false,
            chapterCount = allEpisodes.size,
            syncedAt = System.currentTimeMillis(),
        )

        bookId
    }

    suspend fun clearChapterCache(bookUuid: String) {
        onlineChapterLoader.clearBookCache(bookUuid)
    }

    private val epubExporter by lazy {
        OnlineEpubExporter(
            appContext = appContext,
            bookRepository = bookRepository,
            remoteBookDao = remoteBookDao,
            extensionRepository = extensionRepository,
            onlineChapterLoader = onlineChapterLoader,
            syncToc = { id -> syncOnlineBookToc(id) },
        )
    }

    /**
     * 按需将在线书架书籍导出为标准 EPUB 3：若存在未缓存章节，自动拉取补全后打包并清理临时文件。
     */
    suspend fun exportBookAsEpub(
        bookId: Long,
        destinationUri: Uri,
        includeNotesAndFootnotes: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val (_, epubFile) = epubExporter.buildOnDemandEpub(bookId, includeNotesAndFootnotes)
        try {
            BookStorageHelper.exportBookToUri(appContext, epubFile.absolutePath, destinationUri)
        } finally {
            epubFile.delete()
        }
    }

    /**
     * 按需生成可供系统分享面板发送的 EPUB 3 文件，导出完毕清理中间 staging 产物。
     */
    suspend fun prepareShareableOnlineEpub(
        bookId: Long,
        includeNotesAndFootnotes: Boolean = false,
    ): PreparedShareBook = withContext(Dispatchers.IO) {
        val (book, epubFile) = epubExporter.buildOnDemandEpub(bookId, includeNotesAndFootnotes)
        try {
            val fileName = BookStorageHelper.resolveExportFileName(
                title = book.title,
                originalFileName = book.originalFileName,
                format = BookFormat.EPUB.extension,
            )
            val mimeType = BookStorageHelper.resolveBookMimeType(BookFormat.EPUB.extension)
            val stagedFile = BookStorageHelper.stageShareableBookFile(appContext, epubFile.absolutePath, fileName)
            PreparedShareBook(
                file = stagedFile,
                fileName = fileName,
                mimeType = mimeType,
            )
        } finally {
            epubFile.delete()
        }
    }

    private suspend fun findExistingBook(
        extensionId: String,
        workId: String,
        originUri: String,
    ): Book? {
        val binding = remoteBookDao.getBindingByRemoteKey(extensionId, workId)
        if (binding != null) {
            bookRepository.getBookByUuid(binding.bookUuid)?.let { return it }
        }
        val byOrigin = bookDao.getBookByOriginUri(originUri) ?: return null
        val manifest = bookDao.getManifest(byOrigin.book.id)
        return byOrigin.toDomain(manifest)
    }

    private suspend fun ensureBindingPresent(
        book: Book,
        extensionId: String,
        workId: String,
        detail: RemoteWorkDetail?,
        chapterCount: Int,
        now: Long,
    ) {
        if (remoteBookDao.getBindingByBookUuid(book.bookUuid) != null) return
        remoteBookDao.upsertBinding(
            RemoteBookBindingEntity.fromDomain(
                RemoteBookBinding(
                    bookUuid = book.bookUuid,
                    extensionId = extensionId,
                    remoteWorkId = workId,
                    remoteUrl = detail?.webUrl ?: book.sourceUrl.orEmpty(),
                    authorId = detail?.authorId,
                    workStatus = detail?.status ?: com.dollchestra.aperire.domain.extension.WorkSerialStatus.Unknown,
                    remoteUpdatedAt = detail?.updatedAt,
                    lastSyncedAt = now,
                    latestKnownChapterCount = chapterCount,
                    hasUnreadRemoteUpdate = false,
                )
            )
        )
    }

    private suspend fun downloadAndCommitCover(
        extensionId: String,
        detail: RemoteWorkDetail,
    ): Pair<String, String>? {
        val coverUrl = detail.coverUrl?.takeIf { it.isNotBlank() } ?: return null
        val rawBytes = runCatching { extensionRepository.httpBridgeFor(extensionId).downloadBytes(coverUrl) }
            .onFailure { Log.w(TAG, "Cover download skipped for ${detail.workId}", it) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return runCatching {
            BookStorageHelper.writeContentAddressedCoverBytes(appContext, rawBytes)
        }.onFailure {
            Log.w(TAG, "Cover normalization skipped for ${detail.workId}", it)
        }.getOrNull()
    }
}

private data class ExportTargetBook(
    val book: Book,
    val binding: RemoteBookBinding?,
    val extensionId: String,
    val workId: String,
    val chapters: List<Chapter>,
)

private class OnlineEpubExporter(
    private val appContext: Context,
    private val bookRepository: BookRepository,
    private val remoteBookDao: RemoteBookDao,
    private val extensionRepository: ExtensionRepositoryManager,
    private val onlineChapterLoader: OnlineChapterAssetLoader,
    private val syncToc: suspend (Long) -> List<Chapter>,
) {
    suspend fun buildOnDemandEpub(
        bookId: Long,
        includeNotesAndFootnotes: Boolean = false,
    ): Pair<Book, File> {
        val target = resolveExportTarget(bookId)
        val cachedRowsById = remoteBookDao.getChaptersForBook(target.book.bookUuid).associateBy { it.chapterId }
        val assets = ArrayList<Epub3Asset>()
        val imageHrefByUrl = LinkedHashMap<String, String>()

        loadCoverAssetForExport(target.book, target.extensionId, target.workId)?.let { assets.add(it) }

        val chapterInputs = ArrayList<Epub3ChapterInput>(target.chapters.size)
        for (chapter in target.chapters) {
            currentCoroutineContext().ensureActive()
            val input = buildChapterInputForExport(
                target = target,
                chapter = chapter,
                cachedRow = OnlineTocMapper.extractRemoteChapterId(chapter)?.let(cachedRowsById::get),
                imageHrefByUrl = imageHrefByUrl,
                assets = assets,
            )
            if (input != null) {
                chapterInputs.add(input)
            }
        }

        if (chapterInputs.isEmpty()) {
            throw IOException("Failed to collect chapters for EPUB export")
        }

        val annotations = if (includeNotesAndFootnotes) {
            val repo = AppDataRegistry.annotationRepository(appContext)
            RustExportAnnotationsDto.fromDomain(
                bookmarks = repo.getActiveBookmarks(target.book.id),
                nativePatches = repo.getActiveNativeFootnotePatches(target.book.id),
                chapters = target.chapters,
            )
        } else {
            null
        }
        val detail = buildExportWorkDetail(target.book, target.binding, target.workId)
        val stagingDir = File(appContext.cacheDir, EPUB_BUILD_STAGING_ROOT).apply { mkdirs() }
        val epubFile = File(stagingDir, "${target.book.bookUuid}_${System.currentTimeMillis()}.epub")
        Epub3Builder.build(
            spec = Epub3BuildSpec(
                bookUuid = target.book.bookUuid,
                detail = detail,
                chapters = chapterInputs,
                assets = assets,
                bookMetadata = target.book,
                annotations = annotations,
            ),
            outputFile = epubFile,
        )
        return target.book to epubFile
    }

    private suspend fun resolveExportTarget(bookId: Long): ExportTargetBook {
        val initialBook = bookRepository.getBook(bookId)
        val binding = initialBook?.let { remoteBookDao.getBindingByBookUuid(it.bookUuid)?.toDomain() }
        val (extensionId, workId) = binding?.let { it.extensionId to it.remoteWorkId }
            ?: initialBook?.parseOnlineExtensionKey()
            ?: throw IOException(
                if (initialBook == null) "Book $bookId not found" else "Book $bookId is not an online book"
            )

        val chapters = bookRepository.getChapters(bookId).ifEmpty { syncToc(bookId) }
        val book = bookRepository.getBook(bookId) ?: requireNotNull(initialBook)
        if (chapters.isEmpty()) {
            throw IOException("No chapters available to export for book $bookId")
        }
        return ExportTargetBook(book, binding, extensionId, workId, chapters)
    }

    private suspend fun buildChapterInputForExport(
        target: ExportTargetBook,
        chapter: Chapter,
        cachedRow: RemoteChapterCacheEntity?,
        imageHrefByUrl: MutableMap<String, String>,
        assets: MutableList<Epub3Asset>,
    ): Epub3ChapterInput? {
        val remoteChapterId = OnlineTocMapper.extractRemoteChapterId(chapter) ?: return null
        val content = onlineChapterLoader.loadChapterContent(
            extensionId = target.extensionId,
            workId = target.workId,
            bookId = target.book.id,
            bookUuid = target.book.bookUuid,
            chapterId = remoteChapterId,
            chapterIndex = chapter.index,
            fallbackTitle = chapter.title,
            isEphemeral = false,
            groupTitle = cachedRow?.groupTitle,
            groupId = cachedRow?.groupId,
            remoteUpdatedAt = cachedRow?.remoteUpdatedAt,
        )
        collectChapterImagesForExport(target.extensionId, target.book.bookUuid, content, imageHrefByUrl, assets)
        val rewrittenBody = OnlineChapterBundleFormatter.rewriteHtmlImagesForEpub(content.bodyHtml) { url ->
            imageHrefByUrl[url]
        }
        val rewrittenBefore = content.authorNoteBefore?.takeIf { it.isNotBlank() }?.let { note ->
            OnlineChapterBundleFormatter.rewriteHtmlImagesForEpub(note) { url -> imageHrefByUrl[url] }
        }
        val rewrittenAfter = content.authorNoteAfter?.takeIf { it.isNotBlank() }?.let { note ->
            OnlineChapterBundleFormatter.rewriteHtmlImagesForEpub(note) { url -> imageHrefByUrl[url] }
        }
        return Epub3ChapterInput(
            chapterId = remoteChapterId,
            title = content.title.ifBlank { chapter.title },
            bodyHtml = rewrittenBody,
            groupId = cachedRow?.groupId,
            groupTitle = cachedRow?.groupTitle ?: content.groupTitle,
            authorNoteBefore = rewrittenBefore,
            authorNoteAfter = rewrittenAfter,
        )
    }

    private suspend fun collectChapterImagesForExport(
        extensionId: String,
        bookUuid: String,
        content: RemoteChapterContent,
        imageHrefByUrl: MutableMap<String, String>,
        assets: MutableList<Epub3Asset>,
    ) {
        val pendingUrls = OnlineChapterBundleFormatter.extractRemoteImageUrls(content)
            .filterNot { it in imageHrefByUrl }
        for (imageUrl in pendingUrls) {
            val asset = fetchImageAssetForExport(extensionId, bookUuid, imageUrl)
            if (asset != null) {
                imageHrefByUrl[imageUrl] = asset.href
                assets.add(asset)
            }
        }
    }

    private suspend fun loadCoverAssetForExport(
        book: Book,
        extensionId: String,
        workId: String,
    ): Epub3Asset? {
        val localCoverBytes = book.coverPath?.takeIf { it.isNotBlank() }?.let { relPath ->
            val file = File(appContext.filesDir, relPath)
            if (file.isFile && file.length() > 0L) runCatching { file.readBytes() }.getOrNull() else null
        }
        if (localCoverBytes != null && localCoverBytes.isNotEmpty()) {
            return Epub3Asset(
                href = "Images/cover.webp",
                mediaType = "image/webp",
                bytes = localCoverBytes,
                isCoverImage = true,
            )
        }
        val detail = runCatching { extensionRepository.getWorkDetail(extensionId, workId) }.getOrNull()
        val coverUrl = detail?.coverUrl?.takeIf { it.isNotBlank() } ?: return null
        val bytes = runCatching { extensionRepository.httpBridgeFor(extensionId).downloadBytes(coverUrl) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val (ext, mime) = guessImageFormat(coverUrl, bytes)
        return Epub3Asset(
            href = "Images/cover.$ext",
            mediaType = mime,
            bytes = bytes,
            isCoverImage = true,
        )
    }

    private suspend fun fetchImageAssetForExport(
        extensionId: String,
        bookUuid: String,
        imageUrl: String,
    ): Epub3Asset? {
        val relativeProxyPath = OnlineChapterBundleFormatter.buildProxyRelativePath(imageUrl)
        val fileName = relativeProxyPath.removePrefix(OnlineChapterBundleFormatter.PROXY_IMAGE_PREFIX)
        val cachedFile = File(OnlineChapterAssetLoader.persistentImageDir(appContext, bookUuid), fileName)
        val bytes = if (cachedFile.isFile && cachedFile.length() > 0L) {
            runCatching { cachedFile.readBytes() }.getOrNull()
        } else {
            runCatching { extensionRepository.httpBridgeFor(extensionId).downloadBytes(imageUrl) }
                .onSuccess { downloaded ->
                    if (downloaded.isNotEmpty()) {
                        runCatching {
                            cachedFile.parentFile?.mkdirs()
                            cachedFile.writeBytes(downloaded)
                        }
                    }
                }
                .onFailure { Log.w(EXPORT_TAG, "Skipping unreachable image during EPUB export: $imageUrl", it) }
                .getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: return null

        val (ext, mime) = guessImageFormat(imageUrl, bytes)
        val baseName = fileName.substringBeforeLast('.')
        return Epub3Asset(
            href = "Images/$baseName.$ext",
            mediaType = mime,
            bytes = bytes,
            isCoverImage = false,
        )
    }
}

private const val EXPORT_TAG = "OnlineEpubExporter"
private const val EPUB_BUILD_STAGING_ROOT = "extensions/builds"

private fun buildSyncedBookEntity(
    existing: BookEntity,
    detail: RemoteWorkDetail?,
    built: BuiltOnlineToc,
    resolvedWordCount: Long,
    committedCover: Pair<String, String>?,
    now: Long,
): BookEntity {
    val existingMeta = existing.metadata()
    val edited = existingMeta.editedFields.orEmpty()
    fun pickSynced(field: BookMetadataField, remoteVal: String?, localVal: String?): String? {
        if (field.storageKey in edited) return localVal
        return remoteVal?.takeIf { it.isNotBlank() } ?: localVal
    }
    val (writingMode, pageProgression) = detail?.let {
        OnlineTocMapper.resolveWritingLayoutHints(it.writingMode)
    } ?: (existingMeta.primaryWritingMode to existingMeta.pageProgressionDirection)
    val nextMeta = existingMeta.copy(
        subtitle = pickSynced(BookMetadataField.Subtitle, detail?.subtitle, existingMeta.subtitle),
        sourceUrl = pickSynced(BookMetadataField.SourceUrl, detail?.webUrl, existingMeta.sourceUrl),
        language = pickSynced(BookMetadataField.Language, detail?.language, existingMeta.language),
        subjects = pickSynced(BookMetadataField.Subjects, detail?.let(::buildSubjectsString), existingMeta.subjects),
        primaryWritingMode = writingMode,
        pageProgressionDirection = pageProgression,
    )
    val nextTitle = if (BookMetadataField.Title.storageKey in edited) {
        existing.title
    } else {
        detail?.title?.takeIf { it.isNotBlank() } ?: existing.title
    }
    return existing.copy(
        title = nextTitle,
        author = pickSynced(BookMetadataField.Author, detail?.authorName, existing.author),
        description = pickSynced(BookMetadataField.Description, detail?.description, existing.description),
        metadataJson = nextMeta.encodeOrNull(),
        totalChapters = built.chapters.size,
        wordCount = resolvedWordCount.coerceAtLeast(built.totalEstimatedChars),
        coverPath = committedCover?.second ?: existing.coverPath,
        coverHash = committedCover?.first ?: existing.coverHash,
        coverUpdatedAt = if (committedCover != null) now else existing.coverUpdatedAt,
        coverProbeState = if (committedCover != null) CoverProbeState.READY else existing.coverProbeState,
        coverColorJson = if (committedCover != null && committedCover.first != existing.coverHash) null else existing.coverColorJson,
        metadataUpdatedAt = if (edited.isNotEmpty()) existing.metadataUpdatedAt else now,
    )
}

private fun buildSyncedRemoteBinding(
    bookUuid: String,
    extensionId: String,
    workId: String,
    detail: RemoteWorkDetail?,
    existingBinding: RemoteBookBinding?,
    fallbackSourceUrl: String,
    chapterCount: Int,
    now: Long,
): RemoteBookBinding {
    val resolvedStatus = detail?.status
        ?: existingBinding?.workStatus
        ?: WorkSerialStatus.Unknown
    return RemoteBookBinding(
        bookUuid = bookUuid,
        extensionId = extensionId,
        remoteWorkId = workId,
        remoteUrl = detail?.webUrl?.takeIf { it.isNotBlank() }
            ?: existingBinding?.remoteUrl
            ?: fallbackSourceUrl,
        authorId = detail?.authorId ?: existingBinding?.authorId,
        workStatus = resolvedStatus,
        remoteUpdatedAt = detail?.updatedAt ?: existingBinding?.remoteUpdatedAt,
        lastSyncedAt = now,
        latestKnownChapterCount = chapterCount,
        hasUnreadRemoteUpdate = false,
    )
}

private fun buildExportWorkDetail(
    book: Book,
    binding: RemoteBookBinding?,
    workId: String,
): RemoteWorkDetail = RemoteWorkDetail(
    workId = workId,
    title = book.title,
    authorName = book.author.orEmpty(),
    authorId = binding?.authorId,
    subtitle = book.subtitle,
    description = book.description.orEmpty(),
    language = book.language?.ifBlank { "ja" } ?: "ja",
    writingMode = when (book.primaryWritingMode) {
        "vertical-rl" -> WritingModeHint.VerticalRl
        "horizontal-tb" -> WritingModeHint.HorizontalTb
        else -> WritingModeHint.Auto
    },
    tags = book.subjects?.split(',', '、', ';')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.map { ClickableTag(label = it) }
        .orEmpty(),
    webUrl = binding?.remoteUrl ?: book.sourceUrl.orEmpty(),
)

private fun buildSubjectsString(detail: RemoteWorkDetail): String? {
    val parts = LinkedHashSet<String>()
    detail.genre?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
    for (tag in detail.tags) {
        tag.label.trim().takeIf { it.isNotEmpty() }?.let { parts.add(it) }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

private fun guessImageFormat(url: String, bytes: ByteArray): Pair<String, String> {
    val isPng = bytes.size >= PNG_MAGIC_BYTES.size && PNG_MAGIC_BYTES.indices.all { bytes[it] == PNG_MAGIC_BYTES[it] }
    if (isPng) {
        return "png" to "image/png"
    }
    val lower = url.lowercase()
    return when {
        lower.contains(".png") -> "png" to "image/png"
        lower.contains(".webp") -> "webp" to "image/webp"
        lower.contains(".gif") -> "gif" to "image/gif"
        else -> "jpg" to "image/jpeg"
    }
}

private val PNG_MAGIC_BYTES = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
