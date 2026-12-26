package com.dollchestra.aperire.data.storage

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import com.dollchestra.aperire.domain.book.decodePercentUtf8
import com.dollchestra.aperire.domain.library.BookManagementSettings
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private data class NormalizedExclusion(
    val exact: String,
    val prefix: String
)

data class ScannedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val directoryName: String = "",
    val lastModified: Long = 0L
)

class BookScanner(private val context: Context) {

    companion object {
        private const val TAG = "BookScanner"
        private const val PROGRESS_EMIT_INTERVAL_MS = 100L
        private const val MAX_CONCURRENT_DIRECTORY_QUERIES = 4
        private val SCAN_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        fun extractDocumentId(uriString: String): String {
            val trimmed = uriString.trim()
            if (!trimmed.startsWith("content://", ignoreCase = true)) {
                return decodePercent(trimmed).trimEnd('/')
            }

            val afterScheme = trimmed.substringAfter("://")
            val pathString = afterScheme.substringAfter('/', "")
            if (pathString.isEmpty()) return trimmed

            val segments = pathString.split('/').filter { it.isNotEmpty() }
            val rawDocId = when {
                segments.size >= 4 && segments[0].equals("tree", ignoreCase = true) && segments[2].equals("document", ignoreCase = true) -> segments[3]
                segments.size >= 2 && segments[0].equals("tree", ignoreCase = true) -> segments[1]
                segments.size >= 2 && segments[0].equals("document", ignoreCase = true) -> segments[1]
                else -> segments.last()
            }

            return decodePercent(rawDocId).trimEnd('/')
        }

        private fun compileExclusions(excludedDocIds: Set<String>): List<NormalizedExclusion> =
            excludedDocIds.mapNotNull { excluded ->
                val clean = decodePercent(excluded).trimEnd('/')
                if (clean.isEmpty()) null else NormalizedExclusion(exact = clean, prefix = "$clean/")
            }

        private fun isExcludedCompiled(docId: String, compiled: List<NormalizedExclusion>): Boolean {
            if (compiled.isEmpty()) return false
            val decoded = if ('%' in docId) decodePercent(docId) else docId
            val cleanDocId = decoded.trimEnd('/')
            return compiled.any { rule ->
                cleanDocId.equals(rule.exact, ignoreCase = true) ||
                    cleanDocId.startsWith(rule.prefix, ignoreCase = true)
            }
        }

        fun isExcluded(docId: String, excludedDocIds: Set<String>): Boolean {
            if (excludedDocIds.isEmpty()) return false
            return isExcludedCompiled(docId, compileExclusions(excludedDocIds))
        }

        /**
         * 解码百分号编码并保留 '+' 原字符（RFC 3986 语义）。
         */
        fun decodePercent(input: String): String {
            return decodePercentUtf8(input)
        }

        fun extractDirectoryDisplayName(dirUriString: String): String {
            val docId = extractDocumentId(dirUriString)
            val decoded = decodePercent(docId)
            val lastSegment = when {
                decoded.contains('/') -> decoded.substringAfterLast('/')
                decoded.contains(':') -> decoded.substringAfterLast(':')
                else -> decoded
            }
            return lastSegment.ifBlank { docId.ifBlank { dirUriString } }
        }
    }

    private data class DirQueryTask(
        val dirUriString: String,
        val treeUri: Uri,
        val docId: String,
        val dirName: String,
    )

    private data class DirQueryBatch(
        val files: List<ScannedFile>,
        val subDirs: List<DirQueryTask>,
    )

    suspend fun scan(
        settings: BookManagementSettings,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> = scanDirectories(
        scanDirectories = settings.scanDirectories,
        excludedDirectories = settings.excludedDirectories,
        extensions = settings.supportedExtensions,
        minFileSizeKb = settings.minFileSizeKb,
        onProgress = onProgress,
    )

    private class ScanContext(
        val excludedExclusions: List<NormalizedExclusion>,
        val normalizedExtensions: Set<String>,
        val minSizeBytes: Long,
        val scannedCounter: AtomicInteger = AtomicInteger(0),
        val lastProgressEmitAt: AtomicLong = AtomicLong(0L),
        val lastEmittedCount: AtomicInteger = AtomicInteger(0),
        val onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null,
    ) {
        fun recordMatchedFile(dirName: String) {
            val count = scannedCounter.incrementAndGet()
            val callback = onProgress ?: return
            val now = SystemClock.uptimeMillis()
            val prev = lastProgressEmitAt.get()
            if (now - prev >= PROGRESS_EMIT_INTERVAL_MS && lastProgressEmitAt.compareAndSet(prev, now)) {
                lastEmittedCount.set(count)
                callback.invoke(count, dirName)
            }
        }
    }

    suspend fun scanDirectories(
        scanDirectories: List<String>,
        excludedDirectories: List<String>,
        extensions: Set<String>,
        minFileSizeKb: Int = 0,
        onProgress: ((scannedCount: Int, currentDir: String) -> Unit)? = null
    ): List<ScannedFile> {
        val excludedUris = excludedDirectories.toSet()
        val excludedExclusions = compileExclusions(
            excludedDirectories
                .map { extractDocumentId(it) }
                .filter { it.isNotEmpty() }
                .toSet()
        )
        val scanContext = ScanContext(
            excludedExclusions = excludedExclusions,
            normalizedExtensions = extensions.mapTo(HashSet(extensions.size)) { it.lowercase() },
            minSizeBytes = minFileSizeKb.coerceAtLeast(0) * 1024L,
            onProgress = onProgress,
        )

        val isMultiDir = scanDirectories.size > 1
        var currentLevel = ArrayList<DirQueryTask>(scanDirectories.size)
        for (dirUriString in scanDirectories) {
            if (dirUriString in excludedUris) continue
            val treeUri = dirUriString.toUri()
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull() ?: extractDocumentId(dirUriString)
            if (rootDocId.isEmpty() || isExcludedCompiled(rootDocId, excludedExclusions)) continue
            val baseDirName = if (isMultiDir) extractDirectoryDisplayName(dirUriString) else ""
            currentLevel.add(DirQueryTask(dirUriString, treeUri, rootDocId, baseDirName))
        }
        if (currentLevel.isEmpty()) return emptyList()

        val results = ArrayList<ScannedFile>()
        val semaphore = Semaphore(MAX_CONCURRENT_DIRECTORY_QUERIES)

        while (currentLevel.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val batches = if (currentLevel.size == 1) {
                listOf(queryDirectoryChildren(currentLevel[0], scanContext))
            } else {
                coroutineScope {
                    currentLevel.map { task ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                currentCoroutineContext().ensureActive()
                                queryDirectoryChildren(task, scanContext)
                            }
                        }
                    }.awaitAll()
                }
            }

            val nextLevel = ArrayList<DirQueryTask>()
            for (batch in batches) {
                results.addAll(batch.files)
                nextLevel.addAll(batch.subDirs)
            }
            currentLevel = nextLevel
        }

        if (scanContext.lastEmittedCount.get() != results.size) {
            onProgress?.invoke(results.size, "")
        }
        return results
    }

    private fun queryDirectoryChildren(
        task: DirQueryTask,
        scanContext: ScanContext,
    ): DirQueryBatch {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(task.treeUri, task.docId)
        val files = ArrayList<ScannedFile>()
        val subDirs = ArrayList<DirQueryTask>()

        try {
            context.contentResolver.query(childrenUri, SCAN_PROJECTION, null, null, null)?.use { cursor ->
                collectCursorEntries(cursor, task, scanContext, files, subDirs)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SAF permission denied for directory: ${task.dirUriString} (currentDocId: ${task.docId})", e)
            throw StoragePermissionRevokedException(task.dirUriString, e)
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error querying children for: ${task.dirUriString}", e)
            throw e
        }

        return DirQueryBatch(files = files, subDirs = subDirs)
    }

    private fun collectCursorEntries(
        cursor: Cursor,
        task: DirQueryTask,
        scanContext: ScanContext,
        files: MutableList<ScannedFile>,
        subDirs: MutableList<DirQueryTask>,
    ) {
        val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
        val lastModifiedIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

        while (cursor.moveToNext()) {
            val docId = cursor.getString(idIndex) ?: continue
            val name = cursor.getString(nameIndex) ?: continue
            if (isExcludedCompiled(docId, scanContext.excludedExclusions)) continue

            if (cursor.getString(mimeIndex) == DocumentsContract.Document.MIME_TYPE_DIR) {
                val subDirName = if (task.dirName.isEmpty()) name else "${task.dirName}/$name"
                subDirs.add(DirQueryTask(task.dirUriString, task.treeUri, docId, subDirName))
                continue
            }

            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
            val ext = BookFormat.resolveExtension(name)
            if (ext !in scanContext.normalizedExtensions || size < scanContext.minSizeBytes) continue

            val lastModified = if (lastModifiedIndex >= 0 && !cursor.isNull(lastModifiedIndex)) {
                cursor.getLong(lastModifiedIndex)
            } else {
                0L
            }
            files.add(
                ScannedFile(
                    uri = DocumentsContract.buildDocumentUriUsingTree(task.treeUri, docId),
                    name = name,
                    size = size,
                    directoryName = task.dirName,
                    lastModified = lastModified
                )
            )
            scanContext.recordMatchedFile(task.dirName)
        }
    }
}

fun filterScannedFiles(
    files: List<ScannedFile>,
    supportedExtensions: Set<String>,
    minFileSizeKb: Int,
): List<ScannedFile> {
    if (files.isEmpty()) return emptyList()
    val minSizeBytes = minFileSizeKb.coerceAtLeast(0) * 1024L
    val normalizedExtensions = supportedExtensions.mapTo(HashSet(supportedExtensions.size)) { it.lowercase() }
    return files.filter { file ->
        val ext = BookFormat.resolveExtension(file.name)
        ext in normalizedExtensions && file.size >= minSizeBytes
    }
}

