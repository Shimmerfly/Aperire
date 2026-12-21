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
}

object BookArchiveOpener {
    fun open(file: File, format: String): BookArchive {
        return when {
            BookFormat.isMobiFormat(format) -> MobiArchive.open(file)
            format.equals(BookFormat.EPUB.extension, ignoreCase = true) -> EpubArchive.open(file)
            format.equals(BookFormat.FB2.extension, ignoreCase = true) -> Fb2Archive.open(file)
            else -> error("Unsupported archive format: $format")
        }
    }

    fun open(pfd: ParcelFileDescriptor, format: String): BookArchive {
        return when {
            BookFormat.isMobiFormat(format) -> MobiArchive.open(pfd)
            format.equals(BookFormat.EPUB.extension, ignoreCase = true) -> EpubArchive.open(pfd)
            format.equals(BookFormat.FB2.extension, ignoreCase = true) -> Fb2Archive.open(pfd)
            else -> error("Unsupported archive format: $format")
        }
    }

    fun open(context: Context, fileUri: String, format: String): BookArchive {
        return when {
            BookFormat.isMobiFormat(format) -> MobiArchive.open(context, fileUri)
            format.equals(BookFormat.EPUB.extension, ignoreCase = true) -> EpubArchive.open(context, fileUri)
            format.equals(BookFormat.FB2.extension, ignoreCase = true) -> Fb2Archive.open(context, fileUri)
            else -> error("Unsupported archive format: $format")
        }
    }
}
