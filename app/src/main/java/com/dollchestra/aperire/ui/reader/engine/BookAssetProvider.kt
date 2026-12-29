package com.dollchestra.aperire.ui.reader.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import android.webkit.WebResourceResponse
import androidx.collection.LruCache
import com.dollchestra.aperire.data.extension.builder.OnlineChapterBundleFormatter
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.extension.repo.OnlineChapterBundleResult
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookSession
import com.dollchestra.aperire.data.parser.BookSessionPool
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.READER_BUNDLE_WIRE_MIME
import com.dollchestra.aperire.domain.reader.READER_CHAPTER_QUERY_PARAM
import com.dollchestra.aperire.domain.reader.READER_FONTS_PREFIX
import com.dollchestra.aperire.domain.reader.READER_INTERNAL_PREFIX
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.domain.system.ReaderMemoryConfig
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val TAG = "BookAssetProvider"

class BookAssetProvider(
    private val context: Context,
    private val book: Book,
    private val chaptersProvider: () -> List<Chapter>,
    pipeline: EpubChapterPipeline? = null,
    archiveFactory: (() -> BookArchive)? = null,
    txtChannelFactory: (() -> FileChannel)? = null,
    private val chineseConversionProvider: () -> ChineseConversionMode = { ChineseConversionMode.None },
    private val onlineChapterLoader: OnlineChapterAssetLoader? = null,
    isEphemeralOnline: Boolean = false
) : AutoCloseable {
    private val isOnlineStreamingBook: Boolean = !book.hasLocalSource && book.isOnlineStreamable
    private val onlineExtensionKey: Pair<String, String>? = book.parseOnlineExtensionKey()
    @Volatile
    private var activeBookId: Long = book.id
    @Volatile
    private var ephemeralOnlineFlag: Boolean = isEphemeralOnline

    private val isPooledSession = !isOnlineStreamingBook && archiveFactory == null && txtChannelFactory == null
    private val session: BookSession = if (isPooledSession) {
        BookSessionPool.acquire(context.applicationContext, book) { pipeline ?: EpubChapterPipeline() }
    } else {
        BookSession(
            context = context.applicationContext,
            book = book,
            pipeline = pipeline ?: EpubChapterPipeline(),
            archiveFactory = archiveFactory,
            txtChannelFactory = txtChannelFactory
        ).apply { refCount = 1 }
    }

    private val isClosed = AtomicBoolean(false)
    private val imageDownsampler = ArchiveImageDownsampler(context, isClosed)

    val closed: Boolean
        get() = isClosed.get()

    fun trimMemory() {
        imageDownsampler.clear()
    }

    val virtualDomain: String = getVirtualDomain(book.bookUuid)
    val resourcePrefix: String = getResourcePrefix(book.bookUuid)

    fun promoteToPersistedBook(realBookId: Long) {
        activeBookId = realBookId
        ephemeralOnlineFlag = false
    }

    internal fun hasOpenArchive(): Boolean = session.hasOpenArchive()

    internal fun hasOpenTxtChannel(): Boolean = session.hasOpenTxtChannel()

    fun preloadWindowAsync(
        scope: CoroutineScope,
        centerChapterIndex: Int = 0
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!isActive || isClosed.get()) return@launch
            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch

            if (isOnlineStreamingBook) {
                preloadNextOnlineChapter(chapters, centerChapterIndex)
                return@launch
            }

            val windowIndices = buildWindowIndices(centerChapterIndex, chapters.indices)
            if (BookFormat.isArchiveFormat(book.format)) {
                preloadArchiveWindow(chapters, windowIndices)
            } else if (book.format.equals("txt", ignoreCase = true)) {
                preloadTxtWindow(chapters, windowIndices)
            }
        }
    }

    private suspend fun preloadNextOnlineChapter(
        chapters: List<Chapter>,
        centerChapterIndex: Int,
    ) {
        val loader = onlineChapterLoader ?: return
        val (extensionId, workId) = onlineExtensionKey ?: return
        val nextChapter = chapters.getOrNull(centerChapterIndex + 1) ?: return
        if (!currentCoroutineContext().isActive || isClosed.get()) return
        runCatching {
            loader.loadChapterBundle(
                extensionId = extensionId,
                workId = workId,
                bookId = activeBookId,
                bookUuid = book.bookUuid,
                chapter = nextChapter,
                resourcePrefix = resourcePrefix,
                isEphemeral = ephemeralOnlineFlag,
                conversionMode = chineseConversionProvider(),
            )
        }
    }

    private suspend fun preloadArchiveWindow(
        chapters: List<Chapter>,
        windowIndices: List<Int>,
    ) {
        val archive = session.resolveArchive() ?: return
        val conversionMode = chineseConversionProvider()
        for (idx in windowIndices) {
            if (!currentCoroutineContext().isActive || isClosed.get()) return
            if (archive.hasPendingForegroundRead()) {
                delay(FOREGROUND_YIELD_WINDOW_MS)
            }
            val ch = chapters[idx]
            try {
                session.pipeline.processChapterBundleWire(
                    archive = archive,
                    bookId = book.id,
                    targetPath = ch.primaryResourcePath,
                    chapters = chapters,
                    resourcePrefix = resourcePrefix,
                    resolvedChapter = ch,
                    conversionMode = conversionMode,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Preload chapter window bundle failed for idx=$idx: ${e.message}")
            }
        }
    }

    private suspend fun preloadTxtWindow(
        chapters: List<Chapter>,
        windowIndices: List<Int>,
    ) {
        val conversionMode = chineseConversionProvider()
        for (idx in windowIndices) {
            if (!currentCoroutineContext().isActive || isClosed.get()) return
            session.getOrLoadTxtBundleWire(chapters[idx], conversionMode)
        }
    }

    fun harvestBookIllustrationsAsync(
        scope: CoroutineScope,
        initialCenterChapterIndex: Int = 0,
        initialDelayMs: Long = DEFAULT_HARVEST_START_DELAY_MS,
        onHarvestComplete: ((illustrations: List<BookIllustration>) -> Unit)? = null
    ): Job {
        return scope.launch(Dispatchers.IO) {
            if (!shouldStartIllustrationHarvest(onHarvestComplete)) return@launch
            if (initialDelayMs > 0L) delay(initialDelayMs)
            if (!isActive || isClosed.get()) return@launch

            val chapters = chaptersProvider()
            if (chapters.isEmpty()) return@launch
            val archive = session.resolveArchive() ?: return@launch

            val orderedIndices = chapters.indices.sortedBy { abs(it - initialCenterChapterIndex) }
            val chapterIllustrations = Array<List<BookIllustration>>(chapters.size) { emptyList() }
            for (idx in orderedIndices) {
                if (!awaitHarvestSlot(archive)) return@launch
                chapterIllustrations[idx] = harvestChapterSafe(archive, chapters[idx], idx)
            }

            if (isActive && !isClosed.get()) {
                val allIllustrations = EpubChapterPipeline.aggregateBookIllustrations(
                    chapterIllustrations = chapterIllustrations.asList(),
                    coverPath = book.coverPath
                )
                onHarvestComplete?.invoke(allIllustrations)
            }
        }
    }

    private fun shouldStartIllustrationHarvest(
        onHarvestComplete: ((illustrations: List<BookIllustration>) -> Unit)?
    ): Boolean = !isClosed.get() &&
        onHarvestComplete != null &&
        book.hasLocalSource &&
        BookFormat.isArchiveFormat(book.format) &&
        book.illustrationsJson == null

    private suspend fun awaitHarvestSlot(archive: BookArchive): Boolean {
        while (archive.hasPendingForegroundRead() && !isClosed.get()) {
            delay(FOREGROUND_YIELD_HARVEST_MS)
        }
        return !isClosed.get()
    }

    private fun harvestChapterSafe(
        archive: BookArchive,
        chapter: Chapter,
        idx: Int
    ): List<BookIllustration> = try {
        session.pipeline.harvestChapterIllustrations(archive = archive, bookId = book.id, chapter = chapter)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Harvest chapter illustrations failed for idx=$idx: ${e.message}")
        emptyList()
    }

    private fun buildWindowIndices(centerChapterIndex: Int, validRange: IntRange): List<Int> = buildList {
        if (centerChapterIndex in validRange) add(centerChapterIndex)
        for (offset in memoryConfig.preloadScope.chapterOffsets()) {
            val idx = centerChapterIndex + offset
            if (idx in validRange && !contains(idx)) add(idx)
        }
    }

    override fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        imageDownsampler.clear()
        if (isPooledSession) {
            BookSessionPool.release(session)
        } else {
            session.close()
        }
    }

    fun provideAsset(
        url: String?,
        requestHeaders: Map<String, String>? = null
    ): WebResourceResponse? {
        val reqUrl = url ?: return null
        if (!ReaderAssetCache.isReaderVirtualOrigin(reqUrl)) return ReaderAssetCache.createForbiddenResponse()
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()

        val originRel = reqUrl.substring(READER_VIRTUAL_ORIGIN.length).substringBefore('?').substringBefore('#')
        if (originRel.startsWith(READER_INTERNAL_PREFIX) || originRel.startsWith(READER_FONTS_PREFIX)) {
            return ReaderAssetCache.provideGlobalAsset(context, reqUrl)
        }

        if (!reqUrl.startsWith(virtualDomain, ignoreCase = true)) {
            return ReaderAssetCache.createNotFoundResponse()
        }

        val rawRelPath = reqUrl.substring(virtualDomain.length).substringBefore('?').substringBefore('#')
        val relPath = Uri.decode(rawRelPath) ?: rawRelPath
        val chapterParam = extractChapterQueryParam(reqUrl)
        val bypassDownsample = hasRawQueryParam(reqUrl)
        val targetPath = ReaderPathMath.normalizePath(relPath)

        if (isOnlineStreamingBook) {
            return provideOnlineAsset(targetPath, chapterParam)
        }
        if (BookFormat.isArchiveFormat(book.format)) {
            return provideArchiveAsset(targetPath, chapterParam, requestHeaders, bypassDownsample)
        }
        if (book.format.equals("txt", ignoreCase = true)) {
            return provideTxtAsset(targetPath, chapterParam)
        }
        return ReaderAssetCache.createNotFoundResponse()
    }

    private fun provideArchiveAsset(
        targetPath: String,
        chapterParam: Int?,
        requestHeaders: Map<String, String>?,
        bypassDownsample: Boolean = false,
    ): WebResourceResponse {
        val archive = session.resolveArchive() ?: return ReaderAssetCache.createNotFoundResponse()
        if (isChapterRequestPath(targetPath, chapterParam, allowXhtml = true)) {
            return provideArchiveChapterAsset(archive, targetPath, chapterParam)
        }
        if (!archive.hasEntry(targetPath)) return ReaderAssetCache.createNotFoundResponse()
        val ext = targetPath.substringAfterLast('.', "").lowercase()
        if (ext == "js" || ext == "mjs") return ReaderAssetCache.createNotFoundResponse()

        val mimeType = getMimeType(targetPath)
        val hasRangeRequest = requestHeaders?.entries?.any {
            it.key.equals("Range", ignoreCase = true) && it.value.startsWith("bytes=")
        } == true
        val encoding = if (mimeType.startsWith("text/")) "UTF-8" else null
        val extraHeaders = if (ext == "svg") ACCEPT_RANGES_HEADER + SVG_SANDBOX_CSP_HEADER else ACCEPT_RANGES_HEADER

        return if (!hasRangeRequest) {
            if (!bypassDownsample && ext in DOWNSAMPLE_CANDIDATE_EXTS) {
                imageDownsampler.provideImageAsset(archive, targetPath, mimeType, extraHeaders)
                    ?: provideArchiveStreamAsset(archive, targetPath, "", mimeType, null, extraHeaders)
            } else {
                provideArchiveStreamAsset(archive, targetPath, ext, mimeType, encoding, extraHeaders)
            }
        } else {
            provideArchiveRangeAsset(archive, targetPath, ext, mimeType, encoding, extraHeaders, requestHeaders)
        }
    }

    private fun provideArchiveChapterAsset(
        archive: BookArchive,
        targetPath: String,
        chapterParam: Int?,
    ): WebResourceResponse {
        val chapters = chaptersProvider()
        val resolvedChapter = chapterParam?.let { findMatchedChapter(chapters, it, targetPath) }
        val effectiveTargetPath = if (resolvedChapter != null && !archive.hasEntry(targetPath)) {
            archive.extractEntryPath(resolvedChapter.primaryResourcePath)
        } else {
            targetPath
        }
        if (!archive.hasEntry(effectiveTargetPath)) return ReaderAssetCache.createNotFoundResponse()
        val conversionMode = chineseConversionProvider()
        val wireBytes = try {
            archive.withForegroundPriority {
                session.pipeline.processChapterBundleWire(
                    archive = archive,
                    bookId = book.id,
                    targetPath = effectiveTargetPath,
                    chapters = chapters,
                    resourcePrefix = resourcePrefix,
                    resolvedChapter = resolvedChapter,
                    conversionMode = conversionMode,
                )
            }
        } catch (e: Exception) {
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            Log.w(TAG, "Failed to process archive chapter '$effectiveTargetPath': ${e.message}", e)
            return createChapterErrorResponse(500, "Internal Server Error", e.message ?: "Chapter parse failed")
        }
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
        return buildWireBundleResponse(wireBytes)
    }

    private fun provideArchiveStreamAsset(
        archive: BookArchive,
        targetPath: String,
        ext: String,
        mimeType: String,
        encoding: String?,
        extraHeaders: Map<String, String>,
    ): WebResourceResponse {
        val stream = try {
            archive.withForegroundPriority {
                archive.openAssetInputStream(
                    path = targetPath,
                    sanitizeCssPrefix = if (ext == "css") resourcePrefix else null,
                )
            }
        } catch (e: Exception) {
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            Log.w(TAG, "Failed to open archive asset stream '$targetPath': ${e.message}", e)
            return ReaderAssetCache.createNotFoundResponse()
        } ?: return ReaderAssetCache.createNotFoundResponse()
        if (isClosed.get()) {
            runCatching { stream.close() }
            return ReaderAssetCache.createNotFoundResponse()
        }
        return WebResourceResponse(mimeType, encoding, stream).apply {
            setStatusCodeAndReasonPhrase(200, "OK")
            responseHeaders = buildMap {
                put("Cache-Control", MEDIA_CACHE_CONTROL)
                putAll(extraHeaders)
            }
        }
    }

    private fun provideArchiveRangeAsset(
        archive: BookArchive,
        targetPath: String,
        ext: String,
        mimeType: String,
        encoding: String?,
        extraHeaders: Map<String, String>,
        requestHeaders: Map<String, String>?,
    ): WebResourceResponse {
        val bytes = try {
            archive.withForegroundPriority {
                if (ext == "css") {
                    val cssText = archive.readTextLenient(targetPath)
                    val sanitized = EpubChapterPipeline.sanitizeCss(cssText)
                    val rebased = EpubChapterPipeline.rebaseRootAbsoluteCssUrls(sanitized, resourcePrefix)
                    rebased.toByteArray(Charsets.UTF_8)
                } else {
                    archive.readBytes(targetPath)
                }
            }
        } catch (e: Exception) {
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            Log.w(TAG, "Failed to read archive asset '$targetPath': ${e.message}", e)
            return ReaderAssetCache.createNotFoundResponse()
        }
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
        buildRangeResponse(mimeType, bytes, requestHeaders)?.let { return it }

        return ReaderAssetCache.createBytesResponse(
            mimeType = mimeType,
            encoding = encoding,
            bytes = bytes,
            cacheControl = MEDIA_CACHE_CONTROL,
            extraHeaders = extraHeaders
        )
    }

    private fun provideTxtAsset(
        targetPath: String,
        chapterParam: Int?,
    ): WebResourceResponse {
        if (!isChapterRequestPath(targetPath, chapterParam, allowXhtml = false)) {
            return ReaderAssetCache.createNotFoundResponse()
        }
        val matchedChapter = findMatchedChapter(chaptersProvider(), chapterParam, targetPath)
            ?: return ReaderAssetCache.createNotFoundResponse()
        val wireBytes = session.getOrLoadTxtBundleWire(matchedChapter, chineseConversionProvider())
            ?: return ReaderAssetCache.createNotFoundResponse()
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
        return buildWireBundleResponse(wireBytes)
    }

    private fun provideOnlineAsset(
        targetPath: String,
        chapterParam: Int?
    ): WebResourceResponse {
        val loader = onlineChapterLoader ?: return ReaderAssetCache.createNotFoundResponse()
        val (extensionId, workId) = onlineExtensionKey ?: return ReaderAssetCache.createNotFoundResponse()

        if (targetPath.startsWith(OnlineChapterBundleFormatter.PROXY_IMAGE_PREFIX)) {
            val image = runCatching {
                runBlocking(Dispatchers.IO) {
                    loader.loadProxiedImage(
                        extensionId = extensionId,
                        bookUuid = book.bookUuid,
                        relativePath = targetPath,
                        isEphemeral = ephemeralOnlineFlag,
                    )
                }
            }.getOrNull() ?: return ReaderAssetCache.createNotFoundResponse()
            if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
            return ReaderAssetCache.createBytesResponse(
                mimeType = image.mimeType,
                encoding = null,
                bytes = image.bytes,
                cacheControl = MEDIA_CACHE_CONTROL,
                extraHeaders = ACCEPT_RANGES_HEADER,
            )
        }

        if (!isChapterRequestPath(targetPath, chapterParam, allowXhtml = true)) {
            return ReaderAssetCache.createNotFoundResponse()
        }

        val matchedChapter = findMatchedChapter(chaptersProvider(), chapterParam, targetPath)
            ?: return ReaderAssetCache.createNotFoundResponse()

        val result = runBlocking(Dispatchers.IO) {
            loader.loadChapterBundle(
                extensionId = extensionId,
                workId = workId,
                bookId = activeBookId,
                bookUuid = book.bookUuid,
                chapter = matchedChapter,
                resourcePrefix = resourcePrefix,
                isEphemeral = ephemeralOnlineFlag,
                conversionMode = chineseConversionProvider(),
            )
        }
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()

        return when (result) {
            is OnlineChapterBundleResult.Success -> buildWireBundleResponse(result.wireBytes)
            is OnlineChapterBundleResult.Failure -> {
                val payload = """{"error":"${result.kind.name}","message":${org.json.JSONObject.quote(result.message)}}"""
                val bytes = payload.toByteArray(Charsets.UTF_8)
                WebResourceResponse(
                    "application/json",
                    "UTF-8",
                    ByteArrayInputStream(bytes)
                ).apply {
                    setStatusCodeAndReasonPhrase(result.kind.httpStatus, result.kind.reasonPhrase)
                    responseHeaders = buildMap {
                        put("Cache-Control", "no-store")
                        put("Content-Length", bytes.size.toString())
                        result.retryAfterMs?.let { put("X-Retry-After-Ms", it.toString()) }
                    }
                }
            }
        }
    }

    private fun buildWireBundleResponse(bytes: ByteArray): WebResourceResponse =
        ReaderAssetCache.createBytesResponse(
            mimeType = READER_BUNDLE_WIRE_MIME,
            encoding = null,
            bytes = bytes,
            cacheControl = "no-cache"
        )

    companion object {
        @Volatile
        var memoryConfig: ReaderMemoryConfig = ReaderMemoryConfig.STANDARD

        internal const val MEDIA_CACHE_CONTROL = "public, max-age=86400, immutable"
        private const val DEFAULT_HARVEST_START_DELAY_MS = 1_500L
        private const val FOREGROUND_YIELD_WINDOW_MS = 16L
        private const val FOREGROUND_YIELD_HARVEST_MS = 25L
        private val DOWNSAMPLE_CANDIDATE_EXTS = setOf("jpg", "jpeg", "png", "webp", "bmp")
        private val ACCEPT_RANGES_HEADER = mapOf("Accept-Ranges" to "bytes")
        private val SVG_SANDBOX_CSP_HEADER = mapOf("Content-Security-Policy" to "default-src 'none'; style-src 'unsafe-inline'")

        fun getResourcePrefix(bookUuid: String): String = "/books/${bookUuid.lowercase()}/"

        fun getVirtualDomain(bookUuid: String): String = "${READER_VIRTUAL_ORIGIN}books/${bookUuid.lowercase()}/"

        fun buildChapterUrlPrefix(bookUuid: String): String = "${getVirtualDomain(bookUuid)}__chapter/"

        fun buildCanonicalChapterUrl(bookUuid: String, chapterIndex: Int): String =
            "${buildChapterUrlPrefix(bookUuid)}$chapterIndex?$READER_CHAPTER_QUERY_PARAM=$chapterIndex"

        fun buildChapterUrl(bookUuid: String, chapter: Chapter): String {
            val base = getVirtualDomain(bookUuid)
            val rawEntryPath = chapter.primaryResourcePath
                .let { raw ->
                    val anchor = chapter.anchorId
                    when {
                        anchor.isNullOrEmpty() -> raw
                        raw.endsWith("#$anchor") -> raw.removeSuffix("#$anchor")
                        else -> raw.substringBeforeLast('#')
                    }
                }
                .removePrefix("/")
            val encodedPath = ReaderPathMath.encodePathSegments(rawEntryPath)
            return "$base$encodedPath?$READER_CHAPTER_QUERY_PARAM=${chapter.index}"
        }

        fun getMimeType(path: String): String {
            return when (path.substringAfterLast('.', "").lowercase()) {
                "css" -> "text/css"
                "js" -> "application/javascript"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "gif" -> "image/gif"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                "avif" -> "image/avif"
                "bmp" -> "image/bmp"
                "ico" -> "image/x-icon"
                "xhtml", "html", "htm" -> "text/html"
                "xml" -> "application/xml"
                "otf" -> "font/otf"
                "ttf", "ttc" -> "font/ttf"
                "woff" -> "font/woff"
                "woff2" -> "font/woff2"
                "eot" -> "application/vnd.ms-fontobject"
                "sfnt" -> "font/sfnt"
                "mp3" -> "audio/mpeg"
                "m4a", "aac" -> "audio/mp4"
                "ogg" -> "audio/ogg"
                "wav" -> "audio/wav"
                "mp4", "m4v" -> "video/mp4"
                "webm" -> "video/webm"
                else -> "application/octet-stream"
            }
        }
    }
}

private fun buildRangeResponse(
    mimeType: String,
    bytes: ByteArray,
    requestHeaders: Map<String, String>?,
): WebResourceResponse? {
    val rangeHeader = requestHeaders?.entries?.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value
    if (rangeHeader == null || !rangeHeader.startsWith("bytes=") || bytes.isEmpty()) return null
    val parts = rangeHeader.removePrefix("bytes=").trim().split('-')
    val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
    val end = parts.getOrNull(1)?.toLongOrNull() ?: (bytes.size - 1L)
    val safeStart = start.coerceIn(0L, bytes.size - 1L).toInt()
    val safeEnd = end.coerceIn(safeStart.toLong(), bytes.size - 1L).toInt()
    val chunkLen = safeEnd - safeStart + 1
    return WebResourceResponse(mimeType, null, ByteArrayInputStream(bytes, safeStart, chunkLen)).apply {
        setStatusCodeAndReasonPhrase(206, "Partial Content")
        responseHeaders = mapOf(
            "Content-Range" to "bytes $safeStart-$safeEnd/${bytes.size}",
            "Content-Length" to chunkLen.toString(),
            "Accept-Ranges" to "bytes",
            "Cache-Control" to BookAssetProvider.MEDIA_CACHE_CONTROL
        )
    }
}

private fun isChapterRequestPath(targetPath: String, chapterParam: Int?, allowXhtml: Boolean): Boolean =
    chapterParam != null ||
        (allowXhtml && (targetPath.endsWith(".xhtml", ignoreCase = true) || targetPath.endsWith(".xml", ignoreCase = true))) ||
        targetPath.endsWith(".html", ignoreCase = true) ||
        targetPath.endsWith(".htm", ignoreCase = true)

private fun createChapterErrorResponse(statusCode: Int, reason: String, message: String): WebResourceResponse {
    val payload = """{"error":"CHAPTER_PARSE_ERROR","message":${org.json.JSONObject.quote(message)}}"""
    val bytes = payload.toByteArray(Charsets.UTF_8)
    return WebResourceResponse("application/json", "UTF-8", ByteArrayInputStream(bytes)).apply {
        setStatusCodeAndReasonPhrase(statusCode, reason)
        responseHeaders = mapOf(
            "Cache-Control" to "no-store",
            "Content-Length" to bytes.size.toString()
        )
    }
}

private fun findMatchedChapter(chapters: List<Chapter>, chapterParam: Int?, targetPath: String): Chapter? =
    chapterParam?.let { idx ->
        chapters.getOrNull(idx)?.takeIf { it.index == idx } ?: chapters.find { it.index == idx }
    } ?: chapters.find { it.primaryResourcePath.equals(targetPath, ignoreCase = true) }

private fun extractChapterQueryParam(url: String): Int? {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return null
    val prefix = "$READER_CHAPTER_QUERY_PARAM="
    for (part in query.split('&')) {
        if (part.startsWith(prefix)) {
            return part.substring(prefix.length).toIntOrNull()
        }
    }
    return null
}

private fun hasRawQueryParam(url: String): Boolean {
    val query = url.substringAfter('?', "").substringBefore('#')
    if (query.isEmpty()) return false
    for (part in query.split('&')) {
        if (part == "raw=1" || part.equals("raw=true", ignoreCase = true)) return true
    }
    return false
}

private class ArchiveImageDownsampler(
    context: Context,
    private val isClosed: AtomicBoolean,
) {
    private data class DownsampledImage(
        val mimeType: String,
        val bytes: ByteArray,
    )

    private val cache = object : LruCache<String, DownsampledImage>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: DownsampledImage): Int = value.bytes.size
    }
    private val maxEdgePx: Int = run {
        val dm = context.resources.displayMetrics
        val maxDisplay = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1080)
        (maxDisplay * 1.25f).toInt().coerceIn(MIN_EDGE_PX, MAX_EDGE_PX)
    }
    private val maxPixels: Long = maxOf(
        MIN_PIXELS,
        maxEdgePx.toLong() * (maxEdgePx.toLong() * 3L / 4L),
    )

    fun clear() {
        cache.evictAll()
    }

    private fun isOversizedDimensions(srcW: Int, srcH: Int): Boolean =
        srcW > 0 && srcH > 0 && (
            srcW > maxEdgePx ||
                srcH > maxEdgePx ||
                srcW.toLong() * srcH.toLong() > maxPixels
            )

    fun provideImageAsset(
        archive: BookArchive,
        targetPath: String,
        mimeType: String,
        extraHeaders: Map<String, String>,
    ): WebResourceResponse? {
        cache.get(targetPath)?.let { cached ->
            return ReaderAssetCache.createBytesResponse(
                mimeType = cached.mimeType,
                encoding = null,
                bytes = cached.bytes,
                cacheControl = BookAssetProvider.MEDIA_CACHE_CONTROL,
                extraHeaders = extraHeaders,
            )
        }

        // 优先复用 Rust dims_cache 或前缀头探测，未超限图零双开流直通流式供给。
        val nativeDims = runCatching {
            archive.withForegroundPriority { archive.probeImageDimensions(targetPath) }
        }.getOrNull()
        if (nativeDims != null) {
            if (!isOversizedDimensions(nativeDims.first, nativeDims.second)) {
                return null
            }
            return downsampleAndBuildResponse(archive, targetPath, nativeDims.first, nativeDims.second, extraHeaders)
        }

        val rawStream = runCatching {
            archive.withForegroundPriority { archive.openAssetInputStream(path = targetPath) }
        }.onFailure { e ->
            if (!isClosed.get()) {
                Log.w(TAG, "Failed to open archive image stream '$targetPath': ${e.message}", e)
            }
        }.getOrNull() ?: return ReaderAssetCache.createNotFoundResponse()

        if (isClosed.get()) {
            rawStream.closeQuietly()
            return ReaderAssetCache.createNotFoundResponse()
        }

        val buffered = BufferedInputStream(rawStream, HEADER_MARK_BYTES)
        buffered.mark(HEADER_MARK_BYTES)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeStream(buffered, null, bounds) }.getOrNull()

        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (!isOversizedDimensions(srcW, srcH)) {
            val resetOk = runCatching {
                buffered.reset()
                true
            }.getOrDefault(false)
            if (resetOk) {
                return WebResourceResponse(mimeType, null, buffered).apply {
                    setStatusCodeAndReasonPhrase(200, "OK")
                    responseHeaders = buildMap {
                        put("Cache-Control", BookAssetProvider.MEDIA_CACHE_CONTROL)
                        putAll(extraHeaders)
                    }
                }
            }
            buffered.closeQuietly()
            return null
        }

        buffered.closeQuietly()
        return downsampleAndBuildResponse(archive, targetPath, srcW, srcH, extraHeaders)
    }

    private fun downsampleAndBuildResponse(
        archive: BookArchive,
        targetPath: String,
        srcW: Int,
        srcH: Int,
        extraHeaders: Map<String, String>,
    ): WebResourceResponse? {
        val downsampled = runCatching { downsample(archive, targetPath, srcW, srcH) }.getOrNull()
        if (isClosed.get()) return ReaderAssetCache.createNotFoundResponse()
        if (downsampled != null) {
            cache.put(targetPath, downsampled)
            return ReaderAssetCache.createBytesResponse(
                mimeType = downsampled.mimeType,
                encoding = null,
                bytes = downsampled.bytes,
                cacheControl = BookAssetProvider.MEDIA_CACHE_CONTROL,
                extraHeaders = extraHeaders,
            )
        }
        return null
    }

    private fun computeTargetDimensions(srcW: Int, srcH: Int): Pair<Int, Int> {
        val edgeScale = minOf(
            maxEdgePx.toFloat() / srcW.coerceAtLeast(1),
            maxEdgePx.toFloat() / srcH.coerceAtLeast(1),
            1f,
        )
        val pixelScale = kotlin.math.sqrt(
            maxPixels.toDouble() / (srcW.toLong() * srcH.toLong()).coerceAtLeast(1L).toDouble()
        ).toFloat().coerceAtMost(1f)
        val scale = minOf(edgeScale, pixelScale)
        return (srcW * scale).toInt().coerceAtLeast(1) to (srcH * scale).toInt().coerceAtLeast(1)
    }

    private fun downsample(
        archive: BookArchive,
        targetPath: String,
        srcW: Int,
        srcH: Int,
    ): DownsampledImage? {
        downsampleWithImageDecoder(archive, targetPath, srcW, srcH)?.let { return it }
        return downsampleWithBitmapFactory(archive, targetPath, srcW, srcH)
    }

    private fun downsampleWithImageDecoder(
        archive: BookArchive,
        targetPath: String,
        srcW: Int,
        srcH: Int,
    ): DownsampledImage? {
        val rawBytes = archive.withForegroundPriority { archive.readBytesOrNull(targetPath) }
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val (dstW, dstH) = computeTargetDimensions(srcW, srcH)
        val decoded = runCatching {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(rawBytes))
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(dstW, dstH)
            }
        }.getOrNull() ?: return null
        return try {
            encodeBitmap(decoded)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun downsampleWithBitmapFactory(
        archive: BookArchive,
        targetPath: String,
        srcW: Int,
        srcH: Int,
    ): DownsampledImage? {
        var sampleSize = 1
        while (
            (srcW / (sampleSize * 2)) >= maxEdgePx ||
            (srcH / (sampleSize * 2)) >= maxEdgePx ||
            ((srcW / (sampleSize * 2)).toLong() * (srcH / (sampleSize * 2)).toLong()) > maxPixels
        ) {
            sampleSize *= 2
        }
        val decodeStream = archive.withForegroundPriority { archive.openAssetInputStream(path = targetPath) }
            ?: return null
        val decoded = decodeStream.use { input ->
            BitmapFactory.decodeStream(
                input,
                null,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            )
        } ?: return null

        var scaled: Bitmap? = null
        return try {
            val (dstW, dstH) = computeTargetDimensions(decoded.width, decoded.height)
            val targetBitmap = if (dstW < decoded.width || dstH < decoded.height) {
                Bitmap.createScaledBitmap(decoded, dstW, dstH, true).also { scaled = it }
            } else {
                decoded
            }
            encodeBitmap(targetBitmap)
        } finally {
            scaled?.takeIf { it !== decoded && !it.isRecycled }?.recycle()
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun encodeBitmap(bitmap: Bitmap): DownsampledImage? {
        val out = ByteArrayOutputStream(64 * 1024)
        val (format, outMime) = if (bitmap.hasAlpha()) {
            @Suppress("DEPRECATION")
            val webpFmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            webpFmt to "image/webp"
        } else {
            Bitmap.CompressFormat.JPEG to "image/jpeg"
        }
        if (!bitmap.compress(format, ENCODE_QUALITY, out)) return null
        return DownsampledImage(mimeType = outMime, bytes = out.toByteArray())
    }

    private fun java.io.Closeable.closeQuietly() {
        runCatching { close() }.getOrNull()
    }

    companion object {
        private const val CACHE_BYTES = 4 * 1024 * 1024
        private const val HEADER_MARK_BYTES = 64 * 1024
        private const val MIN_EDGE_PX = 1440
        private const val MAX_EDGE_PX = 2400
        private const val MIN_PIXELS = 3_600_000L
        private const val ENCODE_QUALITY = 86
    }
}
