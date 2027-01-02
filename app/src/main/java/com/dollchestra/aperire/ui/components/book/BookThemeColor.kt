package com.dollchestra.aperire.ui.components.book

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.designsystem.theme.BookThemeSeed
import com.dollchestra.aperire.ui.designsystem.theme.CoverColorCache
import com.dollchestra.aperire.ui.designsystem.theme.toBookThemeSeed

fun resolveBookThemeSeedSync(book: Book?): BookThemeSeed? {
    if (book == null || book.coverPath.isNullOrBlank()) return null
    book.validCoverColorProfile()?.let { return it.toBookThemeSeed() }
    val hash = book.coverHash?.takeIf { it.isNotBlank() } ?: return null
    return CoverColorCache.peekProfile(hash)?.toBookThemeSeed()
}

suspend fun resolveBookThemeSeed(
    context: Context,
    book: Book?,
): BookThemeSeed? {
    if (book == null || book.coverPath.isNullOrBlank()) return null
    resolveBookThemeSeedSync(book)?.let { return it }
    val appContext = context.applicationContext
    val coverFile = resolveCoverFileHandle(appContext, book.coverPath) ?: return null
    val coverHash = book.coverHash?.takeIf { it.isNotBlank() } ?: BookStorageHelper.computeCoverHash(coverFile)
    val profile = CoverColorCache.resolveProfileFromFile(coverFile, coverHash) ?: return null
    if (book.id > 0L && book.coverHash == profile.coverHash) {
        AppDataRegistry.bookRepository(appContext).persistCoverColorProfile(book.id, profile)
    }
    return profile.toBookThemeSeed()
}

/**
 * 为具有真实封面的书籍同步直出 [BookThemeSeed]；仅当持久化与内存均未命中时异步解码并写穿落库。
 */
@Composable
fun rememberBookThemeSeed(
    book: Book?,
    enabled: Boolean,
): BookThemeSeed? {
    val context = LocalContext.current
    val coverPath = book?.coverPath?.takeIf { it.isNotBlank() }
    val syncSeed = remember(enabled, coverPath, book?.coverHash, book?.coverColorProfile) {
        if (enabled && coverPath != null) resolveBookThemeSeedSync(book) else null
    }
    var asyncSeed by remember(enabled, book?.id, coverPath, book?.coverHash) {
        mutableStateOf<BookThemeSeed?>(null)
    }

    LaunchedEffect(enabled, book?.id, coverPath, book?.coverHash, syncSeed) {
        if (!enabled || coverPath == null || syncSeed != null) {
            asyncSeed = null
            return@LaunchedEffect
        }
        asyncSeed = resolveBookThemeSeed(context, book)
    }

    return if (!enabled || coverPath == null) null else syncSeed ?: asyncSeed
}
