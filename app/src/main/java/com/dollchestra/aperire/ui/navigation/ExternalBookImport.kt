package com.dollchestra.aperire.ui.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.IntentCompat
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.ImportBookRequest
import com.dollchestra.aperire.domain.book.BookFormat
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "ExternalBookImport"
private val HTTP_URL_REGEX = Regex("""https?://[^\s<>"'\]）)】」』]+""", RegexOption.IGNORE_CASE)

private val MIME_TO_FORMAT: Map<String, BookFormat> = mapOf(
    "application/epub+zip" to BookFormat.EPUB,
    "application/epub" to BookFormat.EPUB,
    "text/plain" to BookFormat.TXT,
    "application/x-mobipocket-ebook" to BookFormat.MOBI,
    "application/x-mobi8-ebook" to BookFormat.AZW3,
    "application/vnd.amazon.mobi8-ebook" to BookFormat.AZW3,
    "application/vnd.amazon.ebook" to BookFormat.AZW3,
    "application/x-fictionbook+xml" to BookFormat.FB2,
    "application/x-fictionbook" to BookFormat.FB2,
    "text/fb2+xml" to BookFormat.FB2,
    "application/fb2+zip" to BookFormat.FB2,
)

data class ExternalBookRequest(
    val id: Long,
    val uris: List<Uri>,
    val mimeType: String?,
    val openImmediately: Boolean,
)

data class ExternalUrlRequest(
    val id: Long,
    val url: String,
)

sealed interface ExternalBookImportOutcome {
    data class OpenReader(val bookId: Long) : ExternalBookImportOutcome
    data class ImportedBatch(val importedCount: Int, val skippedCount: Int) : ExternalBookImportOutcome
    data object UnsupportedFormat : ExternalBookImportOutcome
    data object Failed : ExternalBookImportOutcome
}

internal fun extractExternalBookRequest(
    intent: Intent?,
    context: Context,
    requestId: Long,
): ExternalBookRequest? {
    if (intent == null) return null
    val action = intent.action ?: return null

    val rawUris: List<Uri>
    val openImmediately: Boolean
    when (action) {
        Intent.ACTION_VIEW -> {
            val uri = intent.data ?: return null
            rawUris = listOf(uri)
            openImmediately = true
        }
        Intent.ACTION_SEND -> {
            val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                ?: return null
            rawUris = listOf(streamUri)
            openImmediately = false
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            val streamUris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?.filterNotNull()
                .orEmpty()
                .ifEmpty {
                    val clip = intent.clipData ?: return null
                    buildList {
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let(::add)
                        }
                    }
                }
            if (streamUris.isEmpty()) return null
            rawUris = streamUris
            openImmediately = false
        }
        else -> return null
    }

    val safeUris = rawUris
        .distinct()
        .filter { isSafeExternalBookUri(it, context) }
    val mimeType = intent.type
    consumeExternalBookIntent(intent)
    if (safeUris.isEmpty()) {
        Log.w(TAG, "Blocked unsafe or empty external book intent: action=$action")
        return null
    }
    return ExternalBookRequest(
        id = requestId,
        uris = safeUris,
        mimeType = mimeType,
        openImmediately = openImmediately,
    )
}

internal fun extractExternalUrlRequest(
    intent: Intent?,
    requestId: Long,
): ExternalUrlRequest? {
    if (intent == null || intent.action != Intent.ACTION_SEND) return null
    val hasStream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) != null
    if (hasStream) return null
    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        ?: return null
    val matchedUrl = extractFirstHttpUrl(sharedText) ?: return null
    intent.action = null
    intent.removeExtra(Intent.EXTRA_TEXT)
    intent.clipData = null
    return ExternalUrlRequest(id = requestId, url = matchedUrl)
}

internal fun extractFirstHttpUrl(rawText: String): String? =
    HTTP_URL_REGEX.find(rawText)?.value?.trimEnd('.', ',', ';', '!', '?', '。', '、')

internal fun isSafeExternalBookUri(uri: Uri, context: Context): Boolean {
    return when (uri.scheme?.lowercase(Locale.ROOT)) {
        "content" -> {
            val ownAuthority = "${context.packageName}.fileprovider"
            !uri.authority.equals(ownAuthority, ignoreCase = true)
        }
        "file" -> {
            val rawPath = uri.path ?: return false
            val canonicalTarget = runCatching { File(rawPath).canonicalPath }.getOrNull() ?: return false
            val privateRoots = listOfNotNull(
                context.dataDir,
                context.filesDir,
                context.cacheDir,
            ).mapNotNull { root -> runCatching { root.canonicalPath }.getOrNull() }
            privateRoots.none { root ->
                canonicalTarget == root || canonicalTarget.startsWith("$root${File.separator}")
            }
        }
        else -> false
    }
}

internal fun resolveExternalDisplayName(
    rawName: String?,
    fallbackSegment: String?,
    mimeType: String?,
): String? {
    val candidate = rawName?.trim()?.takeIf { it.isNotEmpty() }
        ?: fallbackSegment?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
        ?: "book"

    val existingExt = BookFormat.resolveExtension(candidate)
        .takeIf { candidate.contains('.') && it.isNotBlank() }
    if (existingExt != null && BookFormat.fromExtension(existingExt) != null) {
        return candidate
    }

    val formatFromMime = mimeType
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.let(MIME_TO_FORMAT::get)
        ?: return null
    val baseName = BookFormat.stripBookExtension(candidate).ifBlank { candidate }
    return "$baseName.${formatFromMime.extension}"
}

internal suspend fun importExternalBooks(
    context: Context,
    bookLibraryService: BookLibraryService,
    request: ExternalBookRequest,
): ExternalBookImportOutcome = withContext(Dispatchers.IO) {
    val resolvedRequests = ArrayList<ImportBookRequest>(request.uris.size)
    var skippedCount = 0

    for (uri in request.uris) {
        val displayName = resolveExternalDisplayName(
            rawName = queryDisplayName(context, uri),
            fallbackSegment = uri.lastPathSegment,
            mimeType = queryMimeType(context, uri) ?: request.mimeType,
        )
        if (displayName == null) {
            skippedCount += 1
            continue
        }
        resolvedRequests.add(
            ImportBookRequest(
                uri = uri,
                displayName = displayName,
            )
        )
    }

    if (resolvedRequests.isEmpty()) {
        return@withContext ExternalBookImportOutcome.UnsupportedFormat
    }

    runCatching {
        if (request.openImmediately && resolvedRequests.size == 1) {
            val item = resolvedRequests.first()
            // External content:// URIs carry transient read grants; always copy into app sandbox.
            val bookId = bookLibraryService.importBook(
                uri = item.uri,
                displayName = item.displayName,
                isReference = false,
            )
            ExternalBookImportOutcome.OpenReader(bookId)
        } else {
            val importedIds = bookLibraryService.importBooksBatch(
                requests = resolvedRequests,
                isReference = false,
            )
            if (importedIds.isEmpty()) {
                ExternalBookImportOutcome.Failed
            } else if (request.openImmediately) {
                ExternalBookImportOutcome.OpenReader(importedIds.first())
            } else {
                ExternalBookImportOutcome.ImportedBatch(
                    importedCount = importedIds.size,
                    skippedCount = skippedCount + (resolvedRequests.size - importedIds.size).coerceAtLeast(0),
                )
            }
        }
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "Failed to import external book(s)", error)
        ExternalBookImportOutcome.Failed
    }
}

private fun consumeExternalBookIntent(intent: Intent) {
    intent.action = null
    intent.data = null
    intent.clipData = null
    intent.removeExtra(Intent.EXTRA_STREAM)
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    if (uri.scheme.equals("file", ignoreCase = true)) {
        return uri.path?.let { File(it).name }
    }
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull()
}

private fun queryMimeType(context: Context, uri: Uri): String? {
    if (!uri.scheme.equals("content", ignoreCase = true)) return null
    return runCatching { context.contentResolver.getType(uri) }.getOrNull()
}
