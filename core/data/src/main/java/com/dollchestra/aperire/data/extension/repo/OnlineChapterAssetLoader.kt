package com.dollchestra.aperire.data.extension.repo

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.RemoteChapterCacheEntity
import com.dollchestra.aperire.data.extension.builder.OnlineChapterBundleFormatter
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ParserVersions
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionRateLimitException
import com.dollchestra.aperire.domain.extension.OnlineTocMapper
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ReaderJson
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class OnlineAssetErrorKind(val httpStatus: Int, val reasonPhrase: String) {
    AUTH_REQUIRED(401, "Unauthorized"),
    RATE_LIMITED(429, "Too Many Requests"),
    NETWORK_ERROR(503, "Service Unavailable"),
    UNKNOWN(502, "Bad Gateway"),
}

sealed interface OnlineChapterBundleResult {
    data class Success(val bundleJson: String) : OnlineChapterBundleResult
    data class Failure(
        val kind: OnlineAssetErrorKind,
        val message: String,
        val retryAfterMs: Long? = null,
    ) : OnlineChapterBundleResult
}

data class OnlineImageAsset(
    val bytes: ByteArray,
    val mimeType: String,
)

/**
 * 统一在线章节与代理图片的 Read-Through 磁盘缓存与并发去重加载器。
 *
 * - 入库书籍写入 `filesDir/extensions/chapters/{bookUuid}/` 并索引至 Room `remote_chapter_cache`；
 * - 临时试读写入 `cacheDir/extensions/ephemeral/{ephemeralUuid}/`（带容量上限自动淘汰）；
 * - 同一 `(bookUuid, chapterId)` 的并发前台翻页与后台预取复用同一 in-flight 请求。
 */
class OnlineChapterAssetLoader(
    context: Context,
    private val extensionRepository: ExtensionRepositoryManager,
    private val bookRepository: BookRepository,
    private val db: AppDatabase = AppDatabase.getInstance(context),
) {
    companion object {
        private const val TAG = "OnlineChapterAssetLoader"
        const val CHAPTER_CACHE_ROOT = "extensions/chapters"
        const val IMAGE_CACHE_ROOT = "extensions/images"
        const val EPHEMERAL_CACHE_ROOT = "extensions/ephemeral"
        private const val EPHEMERAL_MAX_BYTES = 16L * 1024L * 1024L
        private val VALID_PROXY_IMAGE_PATH = Regex("""^ext-img/[a-f0-9]{16,64}\.[a-z0-9]{2,5}$""")
        private val SAFE_TOKEN_REGEX = Regex("[^a-zA-Z0-9._-]")
        private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

        fun persistentChapterDir(context: Context, bookUuid: String): File =
            File(context.applicationContext.filesDir, "$CHAPTER_CACHE_ROOT/$bookUuid")

        fun persistentImageDir(context: Context, bookUuid: String): File =
            File(context.applicationContext.filesDir, "$IMAGE_CACHE_ROOT/$bookUuid")

        fun ephemeralBookDir(context: Context, ephemeralUuid: String): File =
            File(context.applicationContext.cacheDir, "$EPHEMERAL_CACHE_ROOT/$ephemeralUuid")

        fun chapterFileName(chapterId: String): String =
            "${chapterId.replace(SAFE_TOKEN_REGEX, "_")}.json"

        fun deletePersistentBookCacheFiles(context: Context, bookUuid: String) {
            if (bookUuid.isBlank()) return
            runCatching { persistentChapterDir(context, bookUuid).deleteRecursively() }
            runCatching { persistentImageDir(context, bookUuid).deleteRecursively() }
        }
    }

    private val appContext = context.applicationContext
    private val bookDao = db.bookDao()
    private val remoteBookDao = db.remoteBookDao()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val inFlightChapters = ConcurrentHashMap<String, CompletableDeferred<RemoteChapterContent>>()
    private val inFlightImages = ConcurrentHashMap<String, CompletableDeferred<OnlineImageAsset?>>()
    private val imageUrlRegistry = ConcurrentHashMap<String, String>()

    suspend fun loadChapterBundle(
        extensionId: String,
        workId: String,
        bookId: Long,
        bookUuid: String,
        chapter: Chapter,
        resourcePrefix: String,
        isEphemeral: Boolean,
        groupTitle: String? = null,
    ): OnlineChapterBundleResult {
        val chapterId = OnlineTocMapper.extractRemoteChapterId(chapter)
            ?: return OnlineChapterBundleResult.Failure(
                kind = OnlineAssetErrorKind.UNKNOWN,
                message = "Missing remote chapter id for index ${chapter.index}",
            )

        val content = runCatching {
            loadChapterContent(
                extensionId = extensionId,
                workId = workId,
                bookId = bookId,
                bookUuid = bookUuid,
                chapterId = chapterId,
                chapterIndex = chapter.index,
                fallbackTitle = chapter.title,
                isEphemeral = isEphemeral,
                groupTitle = groupTitle,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            return classifyFailure(error)
        }

        val formatted = OnlineChapterBundleFormatter.format(
            content = content,
            chapterIndex = chapter.index,
            resourcePrefix = resourcePrefix,
            groupTitle = groupTitle ?: content.groupTitle,
        )
        for ((relativePath, remoteUrl) in formatted.imageUrlMap) {
            imageUrlRegistry[imageRegistryKey(bookUuid, relativePath)] = remoteUrl
        }

        val bundleJson = ReaderJson.encodeToString(ChapterBundlePayload.serializer(), formatted.payload)
        return OnlineChapterBundleResult.Success(bundleJson)
    }

    suspend fun loadChapterContent(
        extensionId: String,
        workId: String,
        bookId: Long,
        bookUuid: String,
        chapterId: String,
        chapterIndex: Int,
        fallbackTitle: String,
        isEphemeral: Boolean,
        groupTitle: String? = null,
        groupId: String? = null,
        remoteUpdatedAt: String? = null,
    ): RemoteChapterContent = withContext(Dispatchers.IO) {
        readCachedChapterContent(bookUuid = bookUuid, chapterId = chapterId, isEphemeral = isEphemeral)
            ?.let { return@withContext it }

        val inFlightKey = "$bookUuid:$chapterId"
        val created = CompletableDeferred<RemoteChapterContent>()
        val existing = inFlightChapters.putIfAbsent(inFlightKey, created)
        if (existing != null) {
            return@withContext existing.await()
        }

        // 在独立 IO 作用域执行抓取与落盘，避免单个调用方取消（如翻页跳转）中断并污染并发等待者。
        loaderScope.launch {
            try {
                val result = runCatching {
                    readCachedChapterContent(bookUuid, chapterId, isEphemeral)
                        ?: extensionRepository.getChapterContent(
                            extensionId = extensionId,
                            workId = workId,
                            chapterId = chapterId,
                        ).also { fetched ->
                            persistFetchedChapter(
                                bookId = bookId,
                                bookUuid = bookUuid,
                                chapterId = chapterId,
                                chapterIndex = chapterIndex,
                                fallbackTitle = fallbackTitle,
                                groupId = groupId,
                                groupTitle = groupTitle,
                                remoteUpdatedAt = remoteUpdatedAt,
                                content = fetched,
                                isEphemeral = isEphemeral,
                            )
                        }
                }
                result.onSuccess(created::complete).onFailure(created::completeExceptionally)
            } finally {
                inFlightChapters.remove(inFlightKey, created)
            }
        }

        created.await()
    }

    suspend fun readCachedChapterContent(
        bookUuid: String,
        chapterId: String,
        isEphemeral: Boolean = false,
    ): RemoteChapterContent? = withContext(Dispatchers.IO) {
        if (bookUuid.isBlank() || chapterId.isBlank()) return@withContext null
        val file = if (isEphemeral) {
            File(ephemeralChapterDir(bookUuid), chapterFileName(chapterId))
        } else {
            val row = remoteBookDao.getChapterCache(bookUuid, chapterId) ?: return@withContext null
            if (row.sanitizerVersion < ParserVersions.REMOTE_CHAPTER_SANITIZER) return@withContext null
            File(persistentChapterDir(appContext, bookUuid), row.localFileName)
        }
        if (!file.isFile || file.length() <= 0L) return@withContext null
        runCatching { json.decodeFromString<RemoteChapterContent>(file.readText()) }
            .onFailure { Log.w(TAG, "Corrupted chapter cache $file", it) }
            .getOrNull()
    }

    suspend fun loadProxiedImage(
        extensionId: String,
        bookUuid: String,
        relativePath: String,
        isEphemeral: Boolean,
    ): OnlineImageAsset? = withContext(Dispatchers.IO) {
        val normalized = relativePath.trimStart('/')
        if (!VALID_PROXY_IMAGE_PATH.matches(normalized)) return@withContext null
        val fileName = normalized.removePrefix(OnlineChapterBundleFormatter.PROXY_IMAGE_PREFIX)
        val imageFile = File(imageDirFor(bookUuid, isEphemeral), fileName)
        if (imageFile.isFile && imageFile.length() > 0L) {
            val cachedBytes = runCatching { imageFile.readBytes() }.getOrNull()
            if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                return@withContext OnlineImageAsset(
                    bytes = cachedBytes,
                    mimeType = mimeTypeForImage(fileName, cachedBytes),
                )
            }
        }

        val remoteUrl = imageUrlRegistry[imageRegistryKey(bookUuid, normalized)] ?: return@withContext null
        val inFlightKey = "$bookUuid:$normalized"
        val created = CompletableDeferred<OnlineImageAsset?>()
        val existing = inFlightImages.putIfAbsent(inFlightKey, created)
        if (existing != null) {
            return@withContext existing.await()
        }

        loaderScope.launch {
            try {
                val result = runCatching {
                    val bytes = extensionRepository.httpBridgeFor(extensionId).downloadBytes(remoteUrl)
                    if (bytes.isEmpty()) {
                        null
                    } else {
                        writeBytesAtomically(imageFile, bytes)
                        if (isEphemeral) {
                            trimEphemeralCachesIfNeeded(protectedUuid = bookUuid)
                        }
                        OnlineImageAsset(
                            bytes = bytes,
                            mimeType = mimeTypeForImage(fileName, bytes),
                        )
                    }
                }
                result.onSuccess(created::complete).onFailure { error ->
                    Log.w(TAG, "Failed to proxy remote image $remoteUrl", error)
                    created.complete(null)
                }
            } finally {
                inFlightImages.remove(inFlightKey, created)
            }
        }

        created.await()
    }

    suspend fun promoteEphemeralCache(
        ephemeralUuid: String,
        targetBookUuid: String,
        bookId: Long,
        chapters: List<Chapter>,
    ) = withContext(Dispatchers.IO) {
        if (ephemeralUuid.isBlank() || targetBookUuid.isBlank()) return@withContext
        val sourceRoot = ephemeralBookDir(appContext, ephemeralUuid)
        if (!sourceRoot.isDirectory) return@withContext

        val (migratedRows, updatedCharCounts) = migrateEphemeralChapters(
            sourceChaptersDir = File(sourceRoot, "chapters"),
            targetBookUuid = targetBookUuid,
            chapters = chapters,
        )
        if (migratedRows.isNotEmpty()) {
            remoteBookDao.upsertChapterCaches(migratedRows)
        }
        if (bookId > 0L && updatedCharCounts.isNotEmpty()) {
            calibrateChapterCharCounts(bookId, updatedCharCounts)
        }

        copyEphemeralImages(File(sourceRoot, "images"), targetBookUuid)
        promoteImageRegistryEntries(ephemeralUuid, targetBookUuid)
        runCatching { sourceRoot.deleteRecursively() }
    }

    private fun migrateEphemeralChapters(
        sourceChaptersDir: File,
        targetBookUuid: String,
        chapters: List<Chapter>,
    ): Pair<List<RemoteChapterCacheEntity>, Map<Int, Long>> {
        val targetChaptersDir = persistentChapterDir(appContext, targetBookUuid).apply { mkdirs() }
        val chapterByFileName = chapters.mapNotNull { ch ->
            OnlineTocMapper.extractRemoteChapterId(ch)?.let { chapterFileName(it) to ch }
        }.toMap()
        val migratedRows = ArrayList<RemoteChapterCacheEntity>()
        val updatedCharCounts = HashMap<Int, Long>()

        sourceChaptersDir.listFiles()?.forEach { file ->
            if (!file.isFile || !file.name.endsWith(".json")) return@forEach
            val rawText = runCatching { file.readText() }.getOrNull() ?: return@forEach
            val content = runCatching { json.decodeFromString<RemoteChapterContent>(rawText) }.getOrNull()
                ?: return@forEach
            writeTextAtomically(File(targetChaptersDir, file.name), rawText)

            val matchedChapter = chapterByFileName[file.name]
            migratedRows.add(
                RemoteChapterCacheEntity(
                    bookUuid = targetBookUuid,
                    chapterId = matchedChapter?.remoteChapterId ?: content.chapterId,
                    orderIndex = matchedChapter?.index ?: 0,
                    groupId = null,
                    groupTitle = content.groupTitle,
                    title = content.title.ifBlank { matchedChapter?.title.orEmpty() },
                    remoteUpdatedAt = content.updatedAt,
                    localFileName = file.name,
                    contentHash = sha256Hex(rawText.toByteArray(Charsets.UTF_8)),
                    fetchedAt = System.currentTimeMillis(),
                    sanitizerVersion = ParserVersions.REMOTE_CHAPTER_SANITIZER,
                )
            )
            if (matchedChapter != null) {
                updatedCharCounts[matchedChapter.index] = OnlineChapterBundleFormatter.countReadableChars(content)
            }
        }
        return migratedRows to updatedCharCounts
    }

    private fun copyEphemeralImages(sourceImagesDir: File, targetBookUuid: String) {
        if (!sourceImagesDir.isDirectory) return
        val targetImagesDir = persistentImageDir(appContext, targetBookUuid).apply { mkdirs() }
        sourceImagesDir.listFiles()?.forEach { imgFile ->
            if (imgFile.isFile) {
                val dest = File(targetImagesDir, imgFile.name)
                if (!dest.exists()) {
                    runCatching { imgFile.copyTo(dest, overwrite = false) }
                }
            }
        }
    }

    private fun promoteImageRegistryEntries(ephemeralUuid: String, targetBookUuid: String) {
        val oldPrefix = "$ephemeralUuid:"
        for ((key, url) in imageUrlRegistry.entries.toList()) {
            if (key.startsWith(oldPrefix)) {
                val relPath = key.removePrefix(oldPrefix)
                imageUrlRegistry[imageRegistryKey(targetBookUuid, relPath)] = url
                imageUrlRegistry.remove(key)
            }
        }
    }

    suspend fun clearBookCache(bookUuid: String) = withContext(Dispatchers.IO) {
        if (bookUuid.isBlank()) return@withContext
        remoteBookDao.deleteChaptersForBook(bookUuid)
        deletePersistentBookCacheFiles(appContext, bookUuid)
        val prefix = "$bookUuid:"
        imageUrlRegistry.keys.removeIf { it.startsWith(prefix) }
    }

    /**
     * 清空全部已入库在线书的持久化章节与插图缓存，保留书架绑定关系与阅读进度。
     */
    suspend fun clearAllPersistentCaches(): Long = withContext(Dispatchers.IO) {
        val chaptersRoot = File(appContext.filesDir, CHAPTER_CACHE_ROOT)
        val imagesRoot = File(appContext.filesDir, IMAGE_CACHE_ROOT)
        val before = directorySizeBytes(chaptersRoot) + directorySizeBytes(imagesRoot)
        remoteBookDao.deleteAllChapterCaches()
        imageUrlRegistry.clear()
        chaptersRoot.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        imagesRoot.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        val after = directorySizeBytes(chaptersRoot) + directorySizeBytes(imagesRoot)
        (before - after).coerceAtLeast(0L)
    }

    internal suspend fun persistFetchedChapter(
        bookId: Long,
        bookUuid: String,
        chapterId: String,
        chapterIndex: Int,
        fallbackTitle: String,
        groupId: String?,
        groupTitle: String?,
        remoteUpdatedAt: String?,
        content: RemoteChapterContent,
        isEphemeral: Boolean,
    ) {
        val fileName = chapterFileName(chapterId)
        val encoded = json.encodeToString(content)
        val targetDir = if (isEphemeral) {
            ephemeralChapterDir(bookUuid)
        } else {
            persistentChapterDir(appContext, bookUuid)
        }
        writeTextAtomically(File(targetDir, fileName), encoded)

        if (isEphemeral) {
            trimEphemeralCachesIfNeeded(protectedUuid = bookUuid)
            return
        }

        remoteBookDao.upsertChapterCache(
            RemoteChapterCacheEntity(
                bookUuid = bookUuid,
                chapterId = chapterId,
                orderIndex = chapterIndex,
                groupId = groupId,
                groupTitle = groupTitle ?: content.groupTitle,
                title = content.title.ifBlank { fallbackTitle },
                remoteUpdatedAt = remoteUpdatedAt ?: content.updatedAt,
                localFileName = fileName,
                contentHash = sha256Hex(encoded.toByteArray(Charsets.UTF_8)),
                fetchedAt = System.currentTimeMillis(),
                sanitizerVersion = ParserVersions.REMOTE_CHAPTER_SANITIZER,
            )
        )

        if (bookId > 0L) {
            val actualChars = OnlineChapterBundleFormatter.countReadableChars(content)
            calibrateChapterCharCounts(bookId, mapOf(chapterIndex to actualChars))
        }
    }

    private suspend fun calibrateChapterCharCounts(
        bookId: Long,
        charCountsByIndex: Map<Int, Long>,
    ) {
        val summedWords = db.withTransaction {
            for ((index, chars) in charCountsByIndex) {
                bookDao.updateChapterCharCount(bookId, index, chars)
            }
            val total = bookDao.sumChapterCharCount(bookId)
            if (total > 0L) {
                bookDao.updateBookWordCount(bookId, total)
            }
            total
        }
        if (summedWords > 0L) {
            bookRepository.cache.updateBookIfPresent(bookId) { cached ->
                cached.copy(wordCount = summedWords)
            }
        }
        val cachedChapters = bookRepository.cache.getChapters(bookId)
        if (cachedChapters != null) {
            val updatedChapters = cachedChapters.map { ch ->
                val updatedChars = charCountsByIndex[ch.index]
                if (updatedChars != null) ch.copy(charCount = updatedChars) else ch
            }
            bookRepository.cache.putChapters(bookId, updatedChapters)
        }
    }

    private fun classifyFailure(t: Throwable): OnlineChapterBundleResult.Failure {
        val root = unwrapCause(t)
        return when {
            t is ExtensionAuthRequiredException || root is ExtensionAuthRequiredException ->
                OnlineChapterBundleResult.Failure(
                    kind = OnlineAssetErrorKind.AUTH_REQUIRED,
                    message = t.message.orEmpty(),
                )
            t is ExtensionRateLimitException ->
                OnlineChapterBundleResult.Failure(
                    kind = OnlineAssetErrorKind.RATE_LIMITED,
                    message = t.message.orEmpty(),
                    retryAfterMs = t.retryAfterMs,
                )
            root is ExtensionRateLimitException ->
                OnlineChapterBundleResult.Failure(
                    kind = OnlineAssetErrorKind.RATE_LIMITED,
                    message = root.message.orEmpty(),
                    retryAfterMs = root.retryAfterMs,
                )
            t is IOException || root is IOException ->
                OnlineChapterBundleResult.Failure(
                    kind = OnlineAssetErrorKind.NETWORK_ERROR,
                    message = t.message ?: root.message.orEmpty(),
                )
            (t.message.orEmpty().contains("401") || t.message.orEmpty().contains("Unauthorized", ignoreCase = true)) ->
                OnlineChapterBundleResult.Failure(
                    kind = OnlineAssetErrorKind.AUTH_REQUIRED,
                    message = t.message.orEmpty(),
                )
            else ->
                OnlineChapterBundleResult.Failure(
                    kind = OnlineAssetErrorKind.UNKNOWN,
                    message = t.message ?: t::class.simpleName.orEmpty(),
                )
        }
    }

    private fun unwrapCause(t: Throwable): Throwable {
        var current = t
        var depth = 0
        while (current.cause != null && current.cause !== current && depth < 8) {
            current = current.cause!!
            depth++
        }
        return current
    }

    private fun ephemeralChapterDir(ephemeralUuid: String): File =
        File(ephemeralBookDir(appContext, ephemeralUuid), "chapters")

    private fun imageDirFor(bookUuid: String, isEphemeral: Boolean): File =
        if (isEphemeral) {
            File(ephemeralBookDir(appContext, bookUuid), "images")
        } else {
            persistentImageDir(appContext, bookUuid)
        }

    private fun imageRegistryKey(bookUuid: String, relativePath: String): String =
        "$bookUuid:$relativePath"

    private fun trimEphemeralCachesIfNeeded(protectedUuid: String) {
        val root = File(appContext.cacheDir, EPHEMERAL_CACHE_ROOT)
        if (!root.isDirectory) return
        val dirs = root.listFiles()?.filter { it.isDirectory } ?: return
        var totalBytes = 0L
        val sized = dirs.map { dir ->
            val size = directorySizeBytes(dir)
            totalBytes += size
            Triple(dir, size, dir.lastModified())
        }
        if (totalBytes <= EPHEMERAL_MAX_BYTES) return
        val evictable = sized
            .filter { it.first.name != protectedUuid }
            .sortedBy { it.third }
        for ((dir, size, _) in evictable) {
            if (totalBytes <= EPHEMERAL_MAX_BYTES) break
            runCatching { dir.deleteRecursively() }
            totalBytes -= size
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    private fun writeTextAtomically(target: File, text: String) {
        writeBytesAtomically(target, text.toByteArray(Charsets.UTF_8))
    }

    private fun writeBytesAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    private fun mimeTypeForImage(fileName: String, bytes: ByteArray): String {
        val isPng = bytes.size >= PNG_MAGIC.size && PNG_MAGIC.indices.all { bytes[it] == PNG_MAGIC[it] }
        if (isPng) {
            return "image/png"
        }
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".avif") -> "image/avif"
            lower.endsWith(".svg") -> "image/svg+xml"
            else -> "image/jpeg"
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
