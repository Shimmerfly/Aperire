package com.dollchestra.aperire.ui.library

import android.content.Context
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.CoverColorProfile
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
 * 漫游色相书墙封面主色适配层：优先同步读取已持久化的 [CoverColorProfile]，缺失的真实封面并发提取后批量写穿入库。
 */
internal object RoamCoverColorExtractor {

    fun readCachedColors(
        books: List<Book>,
        isDarkSurface: Boolean,
    ): Map<Long, RoamCoverColor> {
        if (books.isEmpty()) return emptyMap()
        val result = HashMap<Long, RoamCoverColor>(books.size)
        for (book in books) {
            resolveSyncColor(book, isDarkSurface)?.let { result[book.id] = it }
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
            val cached = resolveSyncColor(book, isDarkSurface)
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
                    extractSingleBookProfile(appContext, book, isDarkSurface)
                }
            }.awaitAll()
        }

        val profilesToPersist = HashMap<Long, CoverColorProfile>()
        for ((book, profile) in extracted) {
            if (profile != null) {
                result[book.id] = profile.toRoamCoverColor()
                if (book.id > 0L && book.coverHash == profile.coverHash) {
                    profilesToPersist[book.id] = profile
                }
            } else {
                result[book.id] = resolveProceduralRoamColor(book.title, isDarkSurface)
            }
        }
        if (profilesToPersist.isNotEmpty()) {
            AppDataRegistry.bookRepository(appContext).persistCoverColorProfiles(profilesToPersist)
        }
        return result
    }

    private fun resolveSyncColor(book: Book, isDarkSurface: Boolean): RoamCoverColor? {
        if (book.coverPath.isNullOrBlank()) {
            return resolveProceduralRoamColor(book.title, isDarkSurface)
        }
        book.validCoverColorProfile()?.let { return it.toRoamCoverColor() }
        val hash = book.coverHash?.takeIf { it.isNotBlank() } ?: return null
        return CoverColorCache.peekProfile(hash)?.toRoamCoverColor()
    }

    private fun resolveProceduralRoamColor(title: String, isDarkSurface: Boolean): RoamCoverColor {
        val key = "$title|${if (isDarkSurface) 1 else 0}"
        CoverColorCache.peekProceduralRoamColor(key)?.let { return it }
        val spec = resolveProceduralCoverSpec(title, isDarkSurface)
        val color = composeColorToRoamCoverColor(spec.palette.background)
        CoverColorCache.putProceduralRoamColor(key, color)
        return color
    }

    private suspend fun extractSingleBookProfile(
        context: Context,
        book: Book,
        isDarkSurface: Boolean,
    ): Pair<Book, CoverColorProfile?> {
        val coverFile = resolveCoverFileHandle(context, book.coverPath) ?: return book to null
        val hash = book.coverHash?.takeIf { it.isNotBlank() } ?: BookStorageHelper.computeCoverHash(coverFile)
        val profile = CoverColorCache.resolveProfileFromFile(coverFile, hash)
        return book to profile
    }
}

internal fun extractDominantRoamCoverColor(
    pixels: IntArray,
    width: Int,
    height: Int,
): RoamCoverColor = extractDominantCoverColor(pixels = pixels, width = width, height = height)
