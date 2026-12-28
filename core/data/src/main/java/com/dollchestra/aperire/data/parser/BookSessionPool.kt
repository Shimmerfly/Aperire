package com.dollchestra.aperire.data.parser

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.storage.BookReadChannel
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.File
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicBoolean
import uniffi.aperire_core.TxtBookHandle

private const val SESSION_TAG = "BookSessionPool"
private const val DEFAULT_TXT_CACHE_BYTES = 4 * 1024 * 1024
private const val DEFAULT_SEARCH_TEXT_CACHE_BYTES = 8 * 1024 * 1024
private const val LOW_MEMORY_SEARCH_TEXT_CACHE_BYTES = 1 * 1024 * 1024

private data class SearchBlocksCacheKey(
    val chapterIndex: Int,
    val conversionMode: ChineseConversionMode
)

class BookSession(
    private val context: Context,
    val book: Book,
    val pipeline: EpubChapterPipeline,
    private val archiveFactory: (() -> BookArchive)? = null,
    private val txtChannelFactory: (() -> FileChannel)? = null
) : AutoCloseable {
    private val isClosed = AtomicBoolean(false)
    private var internalArchive: BookArchive? = null
    private val archiveLock = Any()

    private var txtReadChannel: BookReadChannel? = null
    private var txtNativeHandle: RustNativeTxtHandle? = null
    private val txtLock = Any()
    private val txtCharset: Charset by lazy(LazyThreadSafetyMode.PUBLICATION) {
        TxtParser.resolveCharset(book.charset)
    }
    private val txtCharsetName: String
        get() = book.charset.ifBlank { "UTF-8" }
    private val txtChapterCache = object : LruCache<Int, CachedChapterBundle>(DEFAULT_TXT_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: CachedChapterBundle): Int = value.estimatedByteSize
    }
    private val searchBlocksLock = Any()
    private val searchBlocksCache = object : LruCache<SearchBlocksCacheKey, List<String>>(DEFAULT_SEARCH_TEXT_CACHE_BYTES) {
        override fun sizeOf(key: SearchBlocksCacheKey, value: List<String>): Int {
            var bytes = 64
            for (i in value.indices) {
                bytes += value[i].length * 2 + 32
            }
            return bytes
        }
    }

    @Volatile
    var lastUsedElapsedMs: Long = SystemClock.elapsedRealtime()
    var refCount: Int = 0
    var evictOnRelease: Boolean = false

    val closed: Boolean
        get() = isClosed.get()

    fun matchesSignature(other: Book): Boolean {
        return book.id == other.id &&
            book.bookUuid == other.bookUuid &&
            book.fileUri == other.fileUri &&
            book.fileSize == other.fileSize &&
            book.fileLastModified == other.fileLastModified &&
            book.fileHash == other.fileHash
    }

    fun hasOpenArchive(): Boolean = synchronized(archiveLock) { internalArchive != null }

    fun hasOpenTxtChannel(): Boolean = synchronized(txtLock) { txtNativeHandle != null || txtReadChannel != null }

    fun resolveArchive(): BookArchive? {
        if (isClosed.get()) return null
        return synchronized(archiveLock) {
            if (isClosed.get()) {
                null
            } else {
                internalArchive ?: run {
                    val opened = runCatching {
                        archiveFactory?.invoke() ?: BookArchiveOpener.open(context, book.fileUri, book.format)
                    }.getOrNull()
                    if (opened == null) {
                        null
                    } else if (isClosed.get()) {
                        runCatching { opened.close() }
                        null
                    } else {
                        internalArchive = opened
                        opened
                    }
                }
            }
        }
    }

    fun resolveTxtHandle(): RustNativeTxtHandle? {
        if (isClosed.get() || txtChannelFactory != null) return null
        return synchronized(txtLock) {
            if (isClosed.get()) {
                null
            } else {
                txtNativeHandle ?: run {
                    val opened = runCatching {
                        RustNativeTxtHandle.open(context, book.fileUri, txtCharsetName)
                    }.onFailure { error ->
                        Log.w(SESSION_TAG, "Failed to open native TXT handle for bookId=${book.id}: ${error.message}")
                    }.getOrNull()
                    if (opened == null) {
                        null
                    } else if (isClosed.get()) {
                        runCatching { opened.close() }
                        null
                    } else {
                        txtNativeHandle = opened
                        opened
                    }
                }
            }
        }
    }

    fun resolveTxtChannel(): FileChannel? {
        if (isClosed.get()) return null
        return synchronized(txtLock) {
            if (isClosed.get()) {
                null
            } else {
                txtReadChannel?.channel ?: run {
                    var opened: BookReadChannel? = null
                    val result = runCatching {
                        opened = txtChannelFactory?.let { BookReadChannel(it.invoke()) }
                            ?: BookStorageHelper.openReadChannel(context, book.fileUri)
                        opened
                    }.onFailure { error ->
                        Log.w(SESSION_TAG, "Failed to open TXT channel for bookId=${book.id}: ${error.message}")
                    }.getOrNull()

                    if (result == null || isClosed.get()) {
                        runCatching { opened?.close() }
                        null
                    } else {
                        txtReadChannel = result
                        result.channel
                    }
                }
            }
        }
    }

    fun getOrLoadTxtBundle(chapter: Chapter): CachedChapterBundle? {
        val cached = synchronized(txtLock) {
            if (isClosed.get()) null else txtChapterCache.get(chapter.index)
        }
        if (cached != null) return cached
        if (isClosed.get()) return null
        val bundle = resolveTxtHandle()?.let { nativeHandle ->
            runCatching { nativeHandle.loadChapterBundle(chapter) }.getOrNull()
        } ?: run {
            val channel = resolveTxtChannel() ?: return null
            runCatching { TxtParser.loadChapterBundle(channel, txtCharset, chapter) }.getOrNull()
        } ?: return null
        synchronized(txtLock) {
            if (!isClosed.get()) {
                txtChapterCache.put(chapter.index, bundle)
            }
        }
        return bundle
    }

    fun getOrLoadTxtBundle(channel: FileChannel, chapter: Chapter): CachedChapterBundle? {
        val cached = synchronized(txtLock) {
            if (isClosed.get()) null else txtChapterCache.get(chapter.index)
        }
        if (cached != null) return cached
        if (isClosed.get()) return null
        val bundle = runCatching {
            TxtParser.loadChapterBundle(channel, txtCharset, chapter)
        }.getOrNull() ?: return null
        synchronized(txtLock) {
            if (!isClosed.get()) {
                txtChapterCache.put(chapter.index, bundle)
            }
        }
        return bundle
    }

    fun loadTxtChapterSnippet(chapter: Chapter, maxLength: Int = 50): String {
        if (isClosed.get() || maxLength <= 0) return ""
        resolveTxtHandle()?.let { nativeHandle ->
            return runCatching { nativeHandle.loadChapterSnippet(chapter, maxLength) }.getOrDefault("")
        }
        val channel = resolveTxtChannel() ?: return ""
        return TxtParser.loadChapterSnippet(channel, txtCharsetName, chapter, maxLength)
    }

    fun extractTxtChapterBlocks(
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String> {
        if (isClosed.get() || chapter.byteLength <= 0L) return emptyList()
        resolveTxtHandle()?.let { nativeHandle ->
            return runCatching { nativeHandle.extractChapterBlocks(chapter, conversionMode) }.getOrDefault(emptyList())
        }
        val channel = resolveTxtChannel() ?: return emptyList()
        return if (conversionMode == ChineseConversionMode.None) {
            TxtParser.extractChapterBlocks(channel, txtCharsetName, chapter)
        } else {
            TxtParser.extractSearchBlocks(channel, txtCharsetName, chapter, conversionMode)
        }
    }

    fun searchTxtChapters(
        chapters: List<Chapter>,
        query: String,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
        materializeAll: Boolean = false,
        eagerMaterializeThreshold: Int = 200,
        priorityChapterIndex: Int = 0,
    ): List<ChapterSearchGroup>? {
        if (isClosed.get() || chapters.isEmpty()) return null
        val nativeHandle = resolveTxtHandle() ?: return null
        return runCatching {
            nativeHandle.searchChapters(
                chapters = chapters,
                query = query,
                options = options,
                conversionMode = conversionMode,
                materializeAll = materializeAll,
                eagerMaterializeThreshold = eagerMaterializeThreshold,
                priorityChapterIndex = priorityChapterIndex,
            )
        }.getOrNull()
    }

    fun getCachedSearchBlocks(
        chapterIndex: Int,
        conversionMode: ChineseConversionMode
    ): List<String>? = synchronized(searchBlocksLock) {
        if (isClosed.get()) null else searchBlocksCache.get(SearchBlocksCacheKey(chapterIndex, conversionMode))
    }

    fun putCachedSearchBlocks(
        chapterIndex: Int,
        conversionMode: ChineseConversionMode,
        blocks: List<String>
    ) {
        if (isClosed.get()) return
        synchronized(searchBlocksLock) {
            if (!isClosed.get()) {
                searchBlocksCache.put(SearchBlocksCacheKey(chapterIndex, conversionMode), blocks)
            }
        }
    }

    fun trimCaches(targetEpubBytes: Int, targetTxtBytes: Int, targetArchiveBytes: Int) {
        if (targetEpubBytes <= 0) {
            pipeline.clearCache()
        } else {
            pipeline.trimToSize(targetEpubBytes)
        }
        synchronized(archiveLock) {
            internalArchive?.trimCache(targetArchiveBytes)
        }
        synchronized(txtLock) {
            if (targetTxtBytes <= 0) {
                txtChapterCache.evictAll()
            } else {
                txtChapterCache.trimToSize(targetTxtBytes)
            }
        }
        synchronized(searchBlocksLock) {
            if (targetArchiveBytes <= 0) {
                searchBlocksCache.evictAll()
            } else {
                searchBlocksCache.trimToSize(LOW_MEMORY_SEARCH_TEXT_CACHE_BYTES)
            }
        }
    }

    override fun close() {
        isClosed.set(true)
        synchronized(archiveLock) {
            runCatching { internalArchive?.close() }
            internalArchive = null
        }
        synchronized(txtLock) {
            runCatching { txtNativeHandle?.close() }
            txtNativeHandle = null
            runCatching { txtReadChannel?.close() }
            txtReadChannel = null
            txtChapterCache.evictAll()
        }
        synchronized(searchBlocksLock) {
            searchBlocksCache.evictAll()
        }
        pipeline.clearCache()
    }
}

/**
 * 进程级图书会话缓存池：跨阅读器、全文搜索、TTS 与书目详情共享最近至多 [MAX_WARM_SESSIONS] 本书的打开句柄与解析缓存。
 */
object BookSessionPool {
    private const val MAX_WARM_SESSIONS = 2
    private const val LOW_MEMORY_EPUB_CACHE_BYTES = 2 * 1024 * 1024
    private const val LOW_MEMORY_TXT_CACHE_BYTES = 1 * 1024 * 1024
    private const val LOW_MEMORY_ARCHIVE_CACHE_BYTES = 2 * 1024 * 1024

    private val lock = Any()
    private val sessions = LinkedHashMap<Long, BookSession>()

    fun acquire(
        context: Context,
        book: Book,
        pipelineFactory: () -> EpubChapterPipeline = ::EpubChapterPipeline
    ): BookSession {
        val appContext = context.applicationContext
        val staleToClose = mutableListOf<BookSession>()
        val acquired = synchronized(lock) {
            val existing = sessions[book.id]
            if (existing != null && !existing.closed && existing.matchesSignature(book)) {
                existing.refCount += 1
                existing.evictOnRelease = false
                existing.lastUsedElapsedMs = SystemClock.elapsedRealtime()
                return@synchronized existing
            }
            if (existing != null) {
                if (existing.refCount <= 0) {
                    sessions.remove(book.id)
                    staleToClose.add(existing)
                } else {
                    existing.evictOnRelease = true
                }
            }
            val created = BookSession(
                context = appContext,
                book = book,
                pipeline = pipelineFactory()
            ).apply {
                refCount = 1
                lastUsedElapsedMs = SystemClock.elapsedRealtime()
            }
            sessions[book.id] = created
            collectEvictableSessionsLocked(staleToClose, preserveBookId = book.id)
            created
        }
        staleToClose.forEach { runCatching { it.close() } }
        return acquired
    }

    fun release(session: BookSession) {
        val toClose = mutableListOf<BookSession>()
        synchronized(lock) {
            if (session.refCount > 0) {
                session.refCount -= 1
            }
            session.lastUsedElapsedMs = SystemClock.elapsedRealtime()
            if (session.refCount <= 0 && (session.evictOnRelease || sessions[session.book.id] !== session)) {
                if (sessions[session.book.id] === session) {
                    sessions.remove(session.book.id)
                }
                toClose.add(session)
            } else {
                collectEvictableSessionsLocked(toClose, preserveBookId = null)
            }
        }
        toClose.forEach { runCatching { it.close() } }
    }

    inline fun <T> withSession(context: Context, book: Book, block: (BookSession) -> T): T {
        val session = acquire(context, book)
        return try {
            block(session)
        } finally {
            release(session)
        }
    }

    fun prewarmChapters(
        context: Context,
        book: Book,
        chapters: List<Chapter>,
        chapterIndices: List<Int>,
        resourcePrefix: String = "/books/${book.bookUuid.lowercase()}/"
    ) {
        if (chapterIndices.isEmpty() || chapters.isEmpty() || !book.hasLocalSource) return
        withSession(context, book) { session ->
            if (BookFormat.isArchiveFormat(book.format)) {
                val archive = session.resolveArchive() ?: return@withSession
                for (idx in chapterIndices) {
                    val ch = chapters.getOrNull(idx) ?: continue
                    runCatching {
                        session.pipeline.processChapterBundle(
                            archive = archive,
                            bookId = book.id,
                            targetPath = ch.primaryResourcePath,
                            chapters = chapters,
                            resourcePrefix = resourcePrefix,
                            resolvedChapter = ch
                        )
                    }
                }
            } else if (book.format.equals(BookFormat.TXT.extension, ignoreCase = true)) {
                for (idx in chapterIndices) {
                    val ch = chapters.getOrNull(idx) ?: continue
                    session.getOrLoadTxtBundle(ch)
                }
            }
        }
    }

    fun readArchiveEntryBytes(
        context: Context,
        book: Book,
        entryPath: String
    ): ByteArray? {
        if (entryPath.isBlank() || !book.hasLocalSource || !BookFormat.isArchiveFormat(book.format)) {
            return null
        }
        return withSession(context, book) { session ->
            val archive = session.resolveArchive() ?: return@withSession null
            runCatching {
                if (archive.hasEntry(entryPath)) archive.readBytes(entryPath) else null
            }.getOrNull()
        }
    }

    fun evict(bookId: Long) {
        val toClose = synchronized(lock) {
            val session = sessions[bookId] ?: return
            if (session.refCount <= 0) {
                sessions.remove(bookId)
                session
            } else {
                session.evictOnRelease = true
                null
            }
        }
        toClose?.let { runCatching { it.close() } }
    }

    fun trimMemory(level: Int) {
        val toClose = mutableListOf<BookSession>()
        val toTrim = mutableListOf<BookSession>()
        synchronized(lock) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
                val iterator = sessions.entries.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next().value
                    if (entry.refCount <= 0) {
                        iterator.remove()
                        toClose.add(entry)
                    } else {
                        toTrim.add(entry)
                    }
                }
            } else if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                toTrim.addAll(sessions.values)
            }
        }
        toClose.forEach { runCatching { it.close() } }
        val isBackground = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        val targetEpubBytes = if (isBackground) 0 else LOW_MEMORY_EPUB_CACHE_BYTES
        val targetTxtBytes = if (isBackground) 0 else LOW_MEMORY_TXT_CACHE_BYTES
        val targetArchiveBytes = if (isBackground) 0 else LOW_MEMORY_ARCHIVE_CACHE_BYTES
        toTrim.forEach { it.trimCaches(targetEpubBytes, targetTxtBytes, targetArchiveBytes) }
    }

    private fun collectEvictableSessionsLocked(
        out: MutableList<BookSession>,
        preserveBookId: Long?
    ) {
        while (sessions.size > MAX_WARM_SESSIONS) {
            val victim = sessions.values
                .filter { it.refCount <= 0 && it.book.id != preserveBookId }
                .minByOrNull { it.lastUsedElapsedMs }
                ?: break
            sessions.remove(victim.book.id)
            out.add(victim)
        }
    }
}

class RustNativeTxtHandle private constructor(
    private val handle: TxtBookHandle,
    private val ownedPfd: ParcelFileDescriptor? = null,
    private val spooledTempFile: File? = null,
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    fun loadChapterBundle(chapter: Chapter): CachedChapterBundle = translateFfiError {
        CachedChapterBundle(
            handle.loadChapterBundle(
                chapterIndex = chapter.index,
                chapterTitle = chapter.title,
                startByteOffset = chapter.startByteOffset,
                byteLength = chapter.byteLength,
            ).toDomain()
        )
    }

    fun loadChapterSnippet(chapter: Chapter, maxLength: Int): String = translateFfiError {
        handle.loadChapterSnippet(
            chapterTitle = chapter.title,
            startByteOffset = chapter.startByteOffset,
            byteLength = chapter.byteLength,
            maxLength = maxLength.coerceAtLeast(0).toUInt(),
        )
    }

    fun extractChapterBlocks(
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
    ): List<String> = translateFfiError {
        handle.extractChapterBlocks(
            startByteOffset = chapter.startByteOffset,
            byteLength = chapter.byteLength,
            conversionMode = conversionMode.toFfi(),
        )
    }

    fun searchChapters(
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

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { handle.close() }
        runCatching { ownedPfd?.close() }
        runCatching { spooledTempFile?.delete() }
    }

    companion object {
        fun open(context: Context, fileUri: String, charset: String): RustNativeTxtHandle {
            val resolvedCharset = charset.ifBlank { "UTF-8" }
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            if (sandboxFile != null) {
                val handle = translateFfiError {
                    TxtBookHandle.openFile(sandboxFile.absolutePath, resolvedCharset)
                }
                return RustNativeTxtHandle(handle = handle)
            }
            val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
            var opened = false
            try {
                if (BookArchiveOpener.isSeekablePfd(pfd)) {
                    val dupFd = runCatching { pfd.dup().detachFd() }.getOrNull()
                    if (dupFd != null && dupFd >= 0) {
                        val handle = translateFfiError {
                            TxtBookHandle.openFd(dupFd, resolvedCharset)
                        }
                        opened = true
                        return RustNativeTxtHandle(handle = handle, ownedPfd = pfd)
                    }
                }
                val spooled = BookArchiveOpener.spoolPfdToTempFile(pfd, "txt", context.cacheDir)
                var spooledOpened = false
                return try {
                    val handle = translateFfiError {
                        TxtBookHandle.openFile(spooled.absolutePath, resolvedCharset)
                    }
                    opened = true
                    spooledOpened = true
                    RustNativeTxtHandle(
                        handle = handle,
                        ownedPfd = pfd,
                        spooledTempFile = spooled,
                    )
                } finally {
                    if (!spooledOpened) spooled.delete()
                }
            } finally {
                if (!opened) runCatching { pfd.close() }
            }
        }
    }
}
