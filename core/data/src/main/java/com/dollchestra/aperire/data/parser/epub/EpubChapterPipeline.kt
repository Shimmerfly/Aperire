package com.dollchestra.aperire.data.parser.epub

import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.CachedChapterBundle
import com.dollchestra.aperire.data.parser.toDomain
import com.dollchestra.aperire.data.parser.toFfi
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import uniffi.aperire_core.aggregateBookIllustrations as rustAggregateBookIllustrations
import uniffi.aperire_core.normalizeRawChapterHtml as rustNormalizeRawChapterHtml
import uniffi.aperire_core.rebaseRootAbsoluteCssUrls as rustRebaseRootAbsoluteCssUrls
import uniffi.aperire_core.sanitizeCss as rustSanitizeCss

/**
 * 章节包单飞去重与终态 `APRB` 字节 LRU 缓存协调器，底层 HTML/CSS/插画管线全部由 Rust `ChapterPipeline` 执行。
 */
class EpubChapterPipeline(
    maxCacheBytes: Int = DEFAULT_MAX_CACHE_BYTES,
) {
    private val wireBundleCache = object : LruCache<String, ByteArray>(maxCacheBytes) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }
    private val inFlightWireParses = ConcurrentHashMap<String, CompletableFuture<ByteArray>>()

    fun clearCache() {
        wireBundleCache.evictAll()
    }

    fun trimToSize(maxBytes: Int) {
        if (maxBytes <= 0) {
            wireBundleCache.evictAll()
        } else {
            wireBundleCache.trimToSize(maxBytes)
        }
    }

    fun processChapterBundleWire(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter>,
        resourcePrefix: String = "/",
        resolvedChapter: Chapter? = null,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
    ): ByteArray {
        val normPrefix = normalizeResourcePrefix(resourcePrefix)
        val normalizedTarget = archive.extractEntryPath(targetPath)
        val targetChapter = resolvedChapter ?: findMatchingChapter(
            archive = archive,
            targetPath = targetPath,
            normalizedTarget = normalizedTarget,
            chapters = chapters,
        )
        val chapterKeyPart = targetChapter?.index?.toString() ?: normalizedTarget
        val cacheKey = "$bookId|$normPrefix|$chapterKeyPart|${conversionMode.ordinal}"

        wireBundleCache.get(cacheKey)?.let { return it }

        val newFuture = CompletableFuture<ByteArray>()
        val existingFuture = inFlightWireParses.putIfAbsent(cacheKey, newFuture)
        if (existingFuture != null) {
            return try {
                existingFuture.get()
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            }
        }

        try {
            wireBundleCache.get(cacheKey)?.let { cached ->
                newFuture.complete(cached)
                return cached
            }
            val wireBytes = archive.processChapterBundleWire(
                targetPath = targetPath,
                chapters = if (targetChapter != null) emptyList() else chapters,
                resolvedChapter = targetChapter,
                resourcePrefix = normPrefix,
                conversionMode = conversionMode,
            )
            wireBundleCache.put(cacheKey, wireBytes)
            newFuture.complete(wireBytes)
            return wireBytes
        } catch (t: Throwable) {
            newFuture.completeExceptionally(t)
            throw t
        } finally {
            inFlightWireParses.remove(cacheKey, newFuture)
        }
    }

    fun processChapterBundle(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter>,
        resourcePrefix: String = "/",
        resolvedChapter: Chapter? = null,
    ): CachedChapterBundle {
        val normPrefix = normalizeResourcePrefix(resourcePrefix)
        val normalizedTarget = archive.extractEntryPath(targetPath)
        val targetChapter = resolvedChapter ?: findMatchingChapter(
            archive = archive,
            targetPath = targetPath,
            normalizedTarget = normalizedTarget,
            chapters = chapters,
        )
        val payload = archive.processChapterBundle(
            targetPath = targetPath,
            chapters = if (targetChapter != null) emptyList() else chapters,
            resolvedChapter = targetChapter,
            resourcePrefix = normPrefix,
        )
        return CachedChapterBundle(payload)
    }

    fun harvestChapterIllustrations(
        archive: BookArchive,
        bookId: Long,
        chapter: Chapter,
    ): List<BookIllustration> = archive.harvestChapterIllustrations(chapter)

    fun harvestBookIllustrations(
        archive: BookArchive,
        bookId: Long,
        chapters: List<Chapter>,
        coverPath: String? = null,
        onBeforeChapter: (() -> Unit)? = null,
    ): List<BookIllustration> {
        if (chapters.isEmpty()) return emptyList()
        if (onBeforeChapter == null) {
            archive.harvestBookIllustrations(chapters, coverPath)?.let { return it }
        }
        val perChapter = chapters.map { chapter ->
            onBeforeChapter?.invoke()
            harvestChapterIllustrations(archive = archive, bookId = bookId, chapter = chapter)
        }
        return aggregateBookIllustrations(perChapter, coverPath)
    }

    private fun findMatchingChapter(
        archive: BookArchive,
        targetPath: String,
        normalizedTarget: String,
        chapters: List<Chapter>,
    ): Chapter? {
        chapters.firstOrNull { ch ->
            ch.resourcePaths.any { archive.extractEntryPath(it).equals(normalizedTarget, ignoreCase = true) }
        }?.let { return it }
        return chapters.firstOrNull { ch ->
            ch.primaryResourcePath.equals(targetPath, ignoreCase = true)
        }
    }

    private fun normalizeResourcePrefix(prefix: String): String {
        val trimmed = prefix.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return if (withLeading.endsWith("/")) withLeading else "$withLeading/"
    }

    companion object {
        const val DEFAULT_MAX_CACHE_BYTES = 16 * 1024 * 1024

        fun aggregateBookIllustrations(
            chapterIllustrations: List<List<BookIllustration>>,
            coverPath: String? = null,
        ): List<BookIllustration> = rustAggregateBookIllustrations(
            chapterIllustrations.map { ch -> ch.map { it.toFfi() } },
            coverPath,
        ).map { it.toDomain() }

        fun sanitizeCss(css: String): String = rustSanitizeCss(css)

        fun rebaseRootAbsoluteCssUrls(css: String, resourcePrefix: String): String =
            rustRebaseRootAbsoluteCssUrls(css, resourcePrefix)

        fun normalizeRawChapterHtml(html: String): String = rustNormalizeRawChapterHtml(html)
    }
}
