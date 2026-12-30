package com.dollchestra.aperire.ui.components.book

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.designsystem.theme.BookThemeSeed
import com.dollchestra.aperire.ui.designsystem.theme.CoverColorCache

fun bookThemeSeedCacheKey(book: Book?): String? {
    val coverPath = book?.coverPath?.takeIf { it.isNotBlank() } ?: return null
    return "theme|$coverPath|${book.coverHash.orEmpty()}"
}

fun peekBookThemeSeed(book: Book?): BookThemeSeed? {
    val key = bookThemeSeedCacheKey(book) ?: return null
    return CoverColorCache.peekThemeSeed(key)
}

suspend fun resolveBookThemeSeed(
    context: Context,
    book: Book?,
): BookThemeSeed? {
    val key = bookThemeSeedCacheKey(book) ?: return null
    CoverColorCache.peekThemeSeed(key)?.let { return it }
    val coverFile = resolveCoverFileHandle(context.applicationContext, book?.coverPath) ?: return null
    return CoverColorCache.resolveThemeSeedFromFile(coverFile, key)
}

/**
 * 为具有真实封面的书籍解析 [BookThemeSeed]；无封面（如 TXT）或未开启开关时返回 `null` 以回退全局主题色。
 */
@Composable
fun rememberBookThemeSeed(
    book: Book?,
    enabled: Boolean,
): BookThemeSeed? {
    val context = LocalContext.current
    val cacheKey = if (enabled) bookThemeSeedCacheKey(book) else null
    var resolvedSeed by remember(cacheKey) {
        mutableStateOf(cacheKey?.let(CoverColorCache::peekThemeSeed))
    }

    LaunchedEffect(cacheKey, book?.coverPath) {
        if (cacheKey == null) {
            resolvedSeed = null
            return@LaunchedEffect
        }
        val cached = CoverColorCache.peekThemeSeed(cacheKey)
        if (cached != null) {
            resolvedSeed = cached
            return@LaunchedEffect
        }
        resolvedSeed = resolveBookThemeSeed(context, book)
    }

    return if (enabled && cacheKey != null) resolvedSeed else null
}
