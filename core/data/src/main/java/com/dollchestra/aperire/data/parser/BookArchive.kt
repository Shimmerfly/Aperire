package com.dollchestra.aperire.data.parser

import android.content.Context
import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipException
import uniffi.aperire_core.AperireFfiException
import uniffi.aperire_core.RustBookArchive
import uniffi.aperire_core.encodeChapterBundleWire

/**
 * 富文本电子书只读虚拟文件系统与统一解析契约（EPUB / MOBI / AZW3 / AZW / FB2）。
 *
 * 所有实现均可能被 Chromium 并发网络线程与预加载协程同时访问，底层由 Rust 无锁随机读引擎支撑。
 */
interface BookArchive : AutoCloseable {
    fun parseBook(fallbackTitle: String, formatHint: String? = null): ParsedBook
    fun readCoverBytes(coverPathOverride: String? = null): ByteArray?
    fun hasEntry(path: String): Boolean
    fun readBytes(path: String): ByteArray
    fun readBytesOrNull(path: String): ByteArray?
    fun readText(path: String, charset: Charset = Charsets.UTF_8): String
    fun readTextOrNull(path: String, charset: Charset = Charsets.UTF_8): String?
    fun readTextLenient(path: String, charset: Charset = Charsets.UTF_8): String = readText(path, charset)
    fun readTextPrefix(path: String, maxBytes: Int = DEFAULT_PREFIX_READ_BYTES): String
    fun <T> useEntryStream(path: String, block: (InputStream) -> T): T?
    fun openAssetInputStream(path: String, sanitizeCssPrefix: String? = null): InputStream? =
        readBytesOrNull(path)?.let(::ByteArrayInputStream)

    fun extractEntryPath(rawPath: String): String
    fun splitHref(href: String): Pair<String, String?>
    fun probeImageDimensions(path: String): Pair<Int, Int>? = null
    fun processChapterBundle(
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/",
    ): ChapterBundlePayload

    fun processChapterBundleWire(
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/",
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
    ): ByteArray

    fun harvestChapterIllustrations(chapter: Chapter): List<BookIllustration>
    fun harvestBookIllustrations(
        chapters: List<Chapter>,
        coverPath: String? = null,
    ): List<BookIllustration>? = null

    fun searchChapters(
        chapters: List<Chapter>,
        query: String,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
        materializeAll: Boolean = false,
        eagerMaterializeThreshold: Int = 200,
        priorityChapterIndex: Int = 0,
    ): List<ChapterSearchGroup>? = null

    fun extractChapterBlocks(
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
    ): List<String>

    fun extractChapterSnippet(resourcePaths: List<String>, maxLength: Int = 50): String
    fun <T> withForegroundPriority(block: () -> T): T
    fun hasPendingForegroundRead(): Boolean
    fun trimCache(maxBytes: Int) {}
    fun clearPipelineCache() {}

    companion object {
        const val DEFAULT_PREFIX_READ_BYTES = 64 * 1024
    }
}

abstract class AbstractBookArchive : BookArchive {
    private val activeForegroundReads = AtomicInteger(0)

    override fun <T> withForegroundPriority(block: () -> T): T {
        activeForegroundReads.incrementAndGet()
        return try {
            block()
        } finally {
            activeForegroundReads.decrementAndGet()
        }
    }

    override fun hasPendingForegroundRead(): Boolean = activeForegroundReads.get() > 0

    override fun extractEntryPath(rawPath: String): String = splitHref(rawPath).first

    override fun readBytesOrNull(path: String): ByteArray? {
        if (!hasEntry(path)) return null
        return runCatching { readBytes(path) }.getOrNull()
    }

    override fun readText(path: String, charset: Charset): String =
        readBytes(path).toString(charset)

    override fun readTextOrNull(path: String, charset: Charset): String? {
        if (!hasEntry(path)) return null
        return runCatching { readText(path, charset) }.getOrNull()
    }

    override fun <T> useEntryStream(path: String, block: (InputStream) -> T): T? {
        val stream = openAssetInputStream(path) ?: return null
        return stream.use(block)
    }

    override fun parseBook(fallbackTitle: String, formatHint: String?): ParsedBook =
        throw UnsupportedOperationException("parseBook is not supported on this archive")

    override fun readCoverBytes(coverPathOverride: String?): ByteArray? = null

    override fun processChapterBundle(
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter?,
        resourcePrefix: String,
    ): ChapterBundlePayload =
        throw UnsupportedOperationException("processChapterBundle is not supported on this archive")

    override fun processChapterBundleWire(
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter?,
        resourcePrefix: String,
        conversionMode: ChineseConversionMode,
    ): ByteArray {
        val payload = processChapterBundle(targetPath, chapters, resolvedChapter, resourcePrefix)
        return encodeChapterBundleWire(
            bundle = payload.toFfi(),
            preAnnotated = payload.preAnnotated,
            hasInlineColors = payload.hasInlineColors,
            hasFootnoteCandidates = payload.hasFootnoteCandidates,
            conversionMode = conversionMode.toFfi(),
        )
    }

    override fun harvestChapterIllustrations(chapter: Chapter): List<BookIllustration> = emptyList()

    override fun extractChapterBlocks(
        chapter: Chapter,
        conversionMode: ChineseConversionMode,
    ): List<String> = emptyList()

    override fun extractChapterSnippet(resourcePaths: List<String>, maxLength: Int): String = ""
}

internal class RustNativeBookArchive(
    private val handle: RustBookArchive,
    private val format: String,
    private val ownedPfd: ParcelFileDescriptor? = null,
    private val spooledTempFile: File? = null,
) : AbstractBookArchive() {
    private val closed = AtomicBoolean(false)

    override fun parseBook(fallbackTitle: String, formatHint: String?): ParsedBook =
        translateFfiError {
            handle.parseBook(fallbackTitle, formatHint ?: format).toDomainParsedBook(format)
        }

    override fun readCoverBytes(coverPathOverride: String?): ByteArray? =
        translateFfiError { handle.readCoverBytes(coverPathOverride) }

    override fun hasEntry(path: String): Boolean = handle.hasEntry(path)

    override fun readBytes(path: String): ByteArray {
        if (closed.get()) throw IOException("BookArchive is closed")
        return translateFfiError { handle.readBytes(path) }
    }

    override fun readBytesOrNull(path: String): ByteArray? = handle.readBytesOrNull(path)

    override fun readText(path: String, charset: Charset): String =
        if (charset == Charsets.UTF_8) {
            translateFfiError { handle.readText(path) }
        } else {
            readBytes(path).toString(charset)
        }

    override fun readTextLenient(path: String, charset: Charset): String =
        translateFfiError { handle.readTextLenient(path) }

    override fun readTextPrefix(path: String, maxBytes: Int): String =
        translateFfiError { handle.readTextPrefix(path, maxBytes.coerceAtLeast(0).toUInt()) }

    override fun openAssetInputStream(path: String, sanitizeCssPrefix: String?): InputStream? {
        val streamHandle = translateFfiError { handle.openEntryStream(path, sanitizeCssPrefix) }
            ?: return null
        return RustAssetInputStream(streamHandle)
    }

    override fun splitHref(href: String): Pair<String, String?> {
        val split = handle.splitHref(href)
        return split.path to split.fragment
    }

    override fun probeImageDimensions(path: String): Pair<Int, Int>? =
        handle.probeImageDimensions(path)?.let { it.width.toInt() to it.height.toInt() }

    override fun processChapterBundle(
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter?,
        resourcePrefix: String,
    ): ChapterBundlePayload = translateFfiError {
        handle.processChapterBundle(
            targetPath = targetPath,
            chapters = if (resolvedChapter != null) emptyList() else chapters.map { it.toFfi() },
            resolvedChapter = resolvedChapter?.toFfi(),
            resourcePrefix = resourcePrefix,
        ).toDomain()
    }

    override fun processChapterBundleWire(
        targetPath: String,
        chapters: List<Chapter>,
        resolvedChapter: Chapter?,
        resourcePrefix: String,
        conversionMode: ChineseConversionMode,
    ): ByteArray = translateFfiError {
        handle.processChapterBundleWire(
            targetPath = targetPath,
            chapters = if (resolvedChapter != null) emptyList() else chapters.map { it.toFfi() },
            resolvedChapter = resolvedChapter?.toFfi(),
            resourcePrefix = resourcePrefix,
            conversionMode = conversionMode.toFfi(),
        )
    }

    override fun harvestChapterIllustrations(chapter: Chapter): List<BookIllustration> =
        translateFfiError {
            handle.harvestChapterIllustrations(chapter.toFfi()).map { it.toDomain() }
        }

    override fun harvestBookIllustrations(
        chapters: List<Chapter>,
        coverPath: String?,
    ): List<BookIllustration> = translateFfiError {
        handle.harvestBookIllustrations(chapters.map { it.toFfi() }, coverPath).map { it.toDomain() }
    }

    override fun searchChapters(
        chapters: List<Chapter>,
        query: String,
        options: BookSearchOptions,
        conversionMode: ChineseConversionMode,
        materializeAll: Boolean,
        eagerMaterializeThreshold: Int,
        priorityChapterIndex: Int,
    ): List<ChapterSearchGroup> = translateFfiError {
        handle.searchChapters(
            chapters = chapters.map { it.toFfi() },
            query = query,
            matchCase = options.matchCase,
            wholeWord = options.wholeWord,
            conversionMode = conversionMode.toFfi(),
            materializeAll = materializeAll,
            eagerMaterializeThreshold = eagerMaterializeThreshold,
            priorityChapterIndex = priorityChapterIndex,
        ).map { it.toDomain() }
    }

    override fun extractChapterBlocks(
        chapter: Chapter,
        conversionMode: ChineseConversionMode,
    ): List<String> = translateFfiError {
        handle.extractChapterBlocks(chapter.toFfi(), conversionMode.toFfi())
    }

    override fun extractChapterSnippet(resourcePaths: List<String>, maxLength: Int): String =
        translateFfiError {
            handle.extractChapterSnippet(resourcePaths, maxLength.coerceAtLeast(0).toUInt())
        }

    override fun trimCache(maxBytes: Int) {
        handle.trimCache(maxBytes.coerceAtLeast(0).toUInt())
    }

    override fun clearPipelineCache() {
        handle.clearPipelineCache()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { handle.close() }
        runCatching { ownedPfd?.close() }
        runCatching { spooledTempFile?.delete() }
    }
}

object BookArchiveOpener {
    private const val SAF_SPOOL_DIR = "saf_pipe_spool"
    private const val SPOOL_BUFFER_BYTES = 64 * 1024

    fun open(file: File, format: String): BookArchive {
        val normalizedFormat = requireSupportedFormat(format)
        val handle = translateFfiError { RustBookArchive.openFile(file.absolutePath, normalizedFormat) }
        return RustNativeBookArchive(handle = handle, format = normalizedFormat)
    }

    fun openBytes(bytes: ByteArray, format: String): BookArchive {
        val normalizedFormat = requireSupportedFormat(format)
        val handle = translateFfiError { RustBookArchive.openBytes(bytes, normalizedFormat) }
        return RustNativeBookArchive(handle = handle, format = normalizedFormat)
    }

    /**
     * 接管 [pfd] 的关闭生命周期：通过 `dup().detachFd()` 将独立 `OwnedFd` 交付 Rust 无锁 `pread` 引擎，
     * 若遇第三方 SAF 提供方返回不可 seek 管道描述符则自动落盘至受控临时缓存再移交。
     */
    fun open(pfd: ParcelFileDescriptor, format: String, cacheDir: File? = null): BookArchive {
        val normalizedFormat = requireSupportedFormat(format)
        var opened = false
        try {
            if (isSeekablePfd(pfd)) {
                val dupFd = runCatching { pfd.dup().detachFd() }.getOrNull()
                if (dupFd != null && dupFd >= 0) {
                    val handle = translateFfiError { RustBookArchive.openFd(dupFd, normalizedFormat) }
                    opened = true
                    return RustNativeBookArchive(
                        handle = handle,
                        format = normalizedFormat,
                        ownedPfd = pfd,
                    )
                }
            }
            val spooled = spoolPfdToTempFile(pfd, normalizedFormat, cacheDir)
            var spooledOpened = false
            return try {
                val handle = translateFfiError {
                    RustBookArchive.openFile(spooled.absolutePath, normalizedFormat)
                }
                opened = true
                spooledOpened = true
                RustNativeBookArchive(
                    handle = handle,
                    format = normalizedFormat,
                    ownedPfd = pfd,
                    spooledTempFile = spooled,
                )
            } finally {
                if (!spooledOpened) {
                    spooled.delete()
                }
            }
        } finally {
            if (!opened) {
                runCatching { pfd.close() }
            }
        }
    }

    fun open(context: Context, fileUri: String, format: String): BookArchive {
        val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            return open(sandboxFile, format)
        }
        val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
        return open(pfd, format, cacheDir = context.cacheDir)
    }

    private fun requireSupportedFormat(format: String): String {
        val normalized = format.trim().lowercase()
        require(BookFormat.isArchiveFormat(normalized)) { "Unsupported archive format: $format" }
        return normalized
    }

    internal fun isSeekablePfd(pfd: ParcelFileDescriptor): Boolean {
        if (pfd.statSize < 0L) return false
        return runCatching {
            val channel = FileInputStream(pfd.fileDescriptor).channel
            channel.size() >= 0L && channel.position() >= 0L
        }.getOrDefault(false)
    }

    internal fun spoolPfdToTempFile(
        pfd: ParcelFileDescriptor,
        format: String,
        cacheDir: File?,
    ): File {
        val baseDir = if (cacheDir != null) {
            File(cacheDir, SAF_SPOOL_DIR).apply { mkdirs() }
        } else {
            null
        }
        val temp = File.createTempFile("saf_", ".$format", baseDir)
        var succeeded = false
        try {
            ParcelFileDescriptor.AutoCloseInputStream(pfd.dup()).use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output, SPOOL_BUFFER_BYTES)
                    output.flush()
                }
            }
            succeeded = true
            return temp
        } finally {
            if (!succeeded) {
                temp.delete()
            }
        }
    }
}

internal inline fun <T> translateFfiError(block: () -> T): T = try {
    block()
} catch (e: AperireFfiException.DrmProtected) {
    throw BookDrmProtectedException(e.detail, e)
} catch (e: AperireFfiException.EntryNotFound) {
    throw IOException(e.detail, e)
} catch (e: AperireFfiException.Io) {
    throw IOException(e.detail, e)
} catch (e: AperireFfiException.CorruptedContent) {
    throw ZipException(e.detail).apply { initCause(e) }
} catch (e: AperireFfiException.UnsupportedFormat) {
    throw IllegalArgumentException(e.detail, e)
}
