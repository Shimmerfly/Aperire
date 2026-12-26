package com.dollchestra.aperire.data.parser

import android.content.Context
import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.fb2.Fb2Archive
import com.dollchestra.aperire.data.parser.mobi.MobiArchive
import com.dollchestra.aperire.domain.book.BookFormat
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicInteger

/**
 * 富文本电子书只读虚拟文件系统契约（EPUB / MOBI / AZW3）。
 *
 * 所有实现均可能被 Chromium 并发网络线程与预加载协程同时访问，必须保证线程安全。
 */
interface BookArchive : AutoCloseable {
    fun hasEntry(path: String): Boolean
    fun readBytes(path: String): ByteArray
    fun readBytesOrNull(path: String): ByteArray?
    fun readText(path: String, charset: Charset = Charsets.UTF_8): String
    fun readTextOrNull(path: String, charset: Charset = Charsets.UTF_8): String?
    fun readTextLenient(path: String, charset: Charset = Charsets.UTF_8): String = readText(path, charset)
    fun readTextPrefix(path: String, maxBytes: Int = DEFAULT_PREFIX_READ_BYTES): String
    fun <T> useEntryStream(path: String, block: (InputStream) -> T): T?
    fun extractEntryPath(rawPath: String): String
    fun splitHref(href: String): Pair<String, String?>
    fun <T> withForegroundPriority(block: () -> T): T
    fun hasPendingForegroundRead(): Boolean
    fun trimCache(maxBytes: Int) {}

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
        val bytes = readBytesOrNull(path) ?: return null
        return java.io.ByteArrayInputStream(bytes).use(block)
    }
}

object BookArchiveOpener {
    fun open(file: File, format: String): BookArchive = openByFormat(
        format = format,
        mobi = { MobiArchive.open(file) },
        epub = { EpubArchive.open(file) },
        fb2 = { Fb2Archive.open(file) },
    )

    fun open(pfd: ParcelFileDescriptor, format: String): BookArchive = openByFormat(
        format = format,
        mobi = { MobiArchive.open(pfd) },
        epub = { EpubArchive.open(pfd) },
        fb2 = { Fb2Archive.open(pfd) },
    )

    fun open(context: Context, fileUri: String, format: String): BookArchive = openByFormat(
        format = format,
        mobi = { MobiArchive.open(context, fileUri) },
        epub = { EpubArchive.open(context, fileUri) },
        fb2 = { Fb2Archive.open(context, fileUri) },
    )

    private inline fun openByFormat(
        format: String,
        mobi: () -> BookArchive,
        epub: () -> BookArchive,
        fb2: () -> BookArchive,
    ): BookArchive = when {
        BookFormat.isMobiFormat(format) -> mobi()
        format.equals(BookFormat.EPUB.extension, ignoreCase = true) -> epub()
        format.equals(BookFormat.FB2.extension, ignoreCase = true) -> fb2()
        else -> error("Unsupported archive format: $format")
    }
}
