package com.dollchestra.aperire.ui.library

import android.content.Context
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.RoamCoverColor
import com.dollchestra.aperire.ui.components.book.procedural.resolveProceduralCoverSpec
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.designsystem.theme.CoverColorCache
import com.dollchestra.aperire.ui.designsystem.theme.composeColorToRoamCoverColor
import com.dollchestra.aperire.ui.designsystem.theme.extractDominantCoverColor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 漫游色相书墙封面主色适配层：将书籍封面文件或程序化封面委托给 designsystem 的 [CoverColorCache]。
 */
internal object RoamCoverColorExtractor {

    fun readCachedColors(
        books: List<Book>,
        isDarkSurface: Boolean,
    ): Map<Long, RoamCoverColor> {
        if (books.isEmpty()) return emptyMap()
        val result = HashMap<Long, RoamCoverColor>(books.size)
        for (book in books) {
            CoverColorCache.peekRoamColor(cacheKey(book, isDarkSurface))?.let { result[book.id] = it }
        }
        return result
    }

    suspend fun extractAll(
        context: Context,
        books: List<Book>,
        isDarkSurface: Boolean,
    ): Map<Long, RoamCoverColor> {
        if (books.isEmpty()) return emptyMap()
        val appContext = context.applicationContext
        val result = HashMap<Long, RoamCoverColor>(books.size)
        val missing = ArrayList<Book>()

        for (book in books) {
            val key = cacheKey(book, isDarkSurface)
            val cached = CoverColorCache.peekRoamColor(key)
            if (cached != null) {
                result[book.id] = cached
            } else {
                missing.add(book)
            }
        }
        if (missing.isEmpty()) return result

        val extracted = coroutineScope {
            missing.map { book ->
                async {
                    book.id to extractSingleBookColor(appContext, book, isDarkSurface)
                }
            }.awaitAll()
        }

        for ((bookId, color) in extracted) {
            result[bookId] = color
        }
        return result
    }

    private fun cacheKey(book: Book, isDarkSurface: Boolean): String {
        val coverPath = book.coverPath
        return if (!coverPath.isNullOrBlank()) {
            "img|$coverPath|${book.coverHash.orEmpty()}"
        } else {
            "proc|${book.title}|${if (isDarkSurface) 1 else 0}"
        }
    }

    private suspend fun extractSingleBookColor(
        context: Context,
        book: Book,
        isDarkSurface: Boolean,
    ): RoamCoverColor {
        val key = cacheKey(book, isDarkSurface)
        val coverFile = resolveCoverFileHandle(context, book.coverPath)
        if (coverFile != null) {
            CoverColorCache.resolveRoamColorFromFile(coverFile, key)?.let { return it }
        }
        val spec = resolveProceduralCoverSpec(book.title, isDarkSurface)
        val fallback = composeColorToRoamCoverColor(spec.palette.background)
        CoverColorCache.putRoamColor(key, fallback)
        return fallback
    }
}

internal fun extractDominantRoamCoverColor(
    pixels: IntArray,
    width: Int,
    height: Int,
): RoamCoverColor = extractDominantCoverColor(pixels = pixels, width = width, height = height)
