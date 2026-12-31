package com.dollchestra.aperire.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.util.Base64
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.caverock.androidsvg.SVG
import com.dollchestra.aperire.domain.book.BookFileNotFoundException
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.FileDescriptorOpenFailedException
import com.dollchestra.aperire.domain.book.StoragePermissionRevokedException
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest

internal val lossyWebpCompressFormat: Bitmap.CompressFormat
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

data class CommittedCover(
    val coverHash: String,
    val relativePath: String,
    val createdNewFile: Boolean
)

class BookReadChannel(
    val channel: FileChannel,
    private val pfd: ParcelFileDescriptor? = null
) : AutoCloseable {
    override fun close() {
        var firstError: IOException? = null
        try {
            channel.close()
        } catch (e: IOException) {
            firstError = e
        }
        try {
            pfd?.close()
        } catch (e: IOException) {
            if (firstError == null) firstError = e else firstError.addSuppressed(e)
        }
        if (firstError != null) throw firstError
    }
}

/**
 * 本地沙盒与外部 SAF 书籍文件的底层存储访问与物理状态探针工具。
 */
object BookStorageHelper {

    const val SANDBOX_BOOKS_DIR = "books"
    const val SHARED_BOOKS_CACHE_DIR = "shared_books"
    const val COVERS_DIR = "covers"
    const val COVER_IMAGE_EXTENSION = "webp"
    const val TEMP_FILE_SUFFIX = ".tmp"

    private val ILLEGAL_FILE_NAME_CHARS = Regex("""[/\\:*?"<>|\r\n\t]+""")
    const val SANDBOX_COPY_BUFFER_BYTES = 64 * 1024
    private const val STREAM_COPY_BUFFER_BYTES = 16 * 1024
    private const val CONTENT_URI_SCHEME_PREFIX = "content://"
    const val DEFAULT_COVER_MAX_DIMENSION_PX = 2048
    const val DEFAULT_COVER_WEBP_QUALITY = 88
    const val BACKUP_COVER_MAX_DIMENSION_PX = 640
    const val BACKUP_COVER_WEBP_QUALITY = 82
    private const val COVER_HASH_BYTES = 8
    private val VALID_COVER_HASH_REGEX = Regex("^[0-9a-fA-F]{8,64}$")
    private const val SVG_SNIFF_MAX_BYTES = 512
    private val SVG_IMAGE_TAG_REGEX = Regex("""<image\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SVG_DATA_URI_HREF_REGEX = Regex(
        """(?:xlink:href|href)\s*=\s*["']data:image/[^;"']+;base64,([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val SVG_VECTOR_DRAW_TAG_REGEX = Regex(
        """<(?:path|rect|circle|ellipse|polygon|polyline|line|text|use|foreignObject)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isValidCoverHash(coverHash: String?): Boolean =
        !coverHash.isNullOrBlank() && VALID_COVER_HASH_REGEX.matches(coverHash)

    fun resolveCoverRelativePathByHash(coverHash: String): String {
        require(isValidCoverHash(coverHash)) { "Invalid cover hash" }
        return "$COVERS_DIR/$coverHash.$COVER_IMAGE_EXTENSION"
    }

    fun resolveCoverFileByHash(context: Context, coverHash: String): File {
        require(isValidCoverHash(coverHash)) { "Invalid cover hash" }
        val dir = File(context.filesDir, COVERS_DIR).apply { if (!exists()) mkdirs() }
        val canonicalDir = dir.canonicalFile
        val target = File(canonicalDir, "$coverHash.$COVER_IMAGE_EXTENSION").canonicalFile
        require(target.parentFile == canonicalDir) { "Cover path escapes covers directory" }
        return target
    }

    internal fun formatCoverHash(digest: ByteArray): String =
        digest.take(COVER_HASH_BYTES).joinToString("") { "%02x".format(it) }

    fun computeCoverHash(bytes: ByteArray): String =
        formatCoverHash(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun computeCoverHash(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_COPY_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return formatCoverHash(md.digest())
    }

    /**
     * 将暂存封面按内容哈希原子提交到 `covers/{coverHash}.webp`；传入已算好的 [precomputedHash] 时跳过磁盘重读。
     */
    fun commitContentAddressedCoverWithStatus(
        context: Context,
        stagingFile: File,
        precomputedHash: String? = null,
    ): CommittedCover? {
        if (!stagingFile.isFile || stagingFile.length() <= 0L) {
            stagingFile.delete()
            return null
        }
        val coverHash = precomputedHash?.takeIf(::isValidCoverHash) ?: computeCoverHash(stagingFile)
        val relativePath = resolveCoverRelativePathByHash(coverHash)
        val targetFile = File(context.filesDir, relativePath)
        if (targetFile.isFile && targetFile.length() > 0L) {
            stagingFile.delete()
            return CommittedCover(coverHash, relativePath, createdNewFile = false)
        }
        return if (commitStagingFile(stagingFile, targetFile)) {
            CommittedCover(coverHash, relativePath, createdNewFile = true)
        } else {
            null
        }
    }

    /**
     * 将暂存封面按内容哈希原子提交到 `covers/{coverHash}.webp`，天然去重且避免旧缓存脏读。
     */
    fun commitContentAddressedCover(
        context: Context,
        stagingFile: File,
        precomputedHash: String? = null,
    ): Pair<String, String>? =
        commitContentAddressedCoverWithStatus(context, stagingFile, precomputedHash)
            ?.let { it.coverHash to it.relativePath }

    /**
     * 将封面字节直接以内容寻址方式写入本地 `covers/{coverHash}.webp`（供备份恢复与云同步落盘）。
     */
    fun writeContentAddressedCoverBytes(context: Context, rawBytes: ByteArray): Pair<String, String>? {
        if (rawBytes.isEmpty()) return null
        val coversDir = File(context.filesDir, COVERS_DIR).apply { mkdirs() }
        val stagingFile = File.createTempFile("cover_import_", TEMP_FILE_SUFFIX, coversDir)
        return try {
            val coverHash = writeNormalizedCoverWithHash(rawBytes, stagingFile)
            commitContentAddressedCover(context, stagingFile, precomputedHash = coverHash)
        } finally {
            if (stagingFile.exists()) stagingFile.delete()
        }
    }

    /**
     * 为 `.aperire` 备份与云同步生成紧凑封面 WebP（最长边不超过 [BACKUP_COVER_MAX_DIMENSION_PX]）。
     */
    fun isReusableBackupCoverWebpFile(sourceFile: File): Boolean {
        if (!sourceFile.isFile || sourceFile.length() <= 16L) return false
        val header = ByteArray(32)
        val read = runCatching {
            FileInputStream(sourceFile).use { it.read(header) }
        }.getOrDefault(0)
        if (read < 16 || !isSimpleOpaqueLossyWebpHeader(header.copyOf(read))) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(sourceFile.absolutePath, bounds) }
        val w = bounds.outWidth
        val h = bounds.outHeight
        return w > 0 && h > 0 && maxOf(w, h) <= BACKUP_COVER_MAX_DIMENSION_PX
    }

    fun encodeBackupCoverWebp(sourceFile: File): ByteArray? {
        if (!sourceFile.isFile || sourceFile.length() <= 0L) return null
        val raw = runCatching { sourceFile.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        if (isSimpleOpaqueLossyWebpWithinBounds(raw, BACKUP_COVER_MAX_DIMENSION_PX)) {
            return raw
        }
        return runCatching {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(raw))
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val maxEdge = maxOf(srcW, srcH)
                if (maxEdge > BACKUP_COVER_MAX_DIMENSION_PX) {
                    val scale = BACKUP_COVER_MAX_DIMENSION_PX.toFloat() / maxEdge.toFloat()
                    decoder.setTargetSize(
                        (srcW * scale).roundToInt().coerceAtLeast(1),
                        (srcH * scale).roundToInt().coerceAtLeast(1)
                    )
                }
            }
            val opaque = flattenToOpaqueBitmap(decoded)
            try {
                java.io.ByteArrayOutputStream().use { out ->
                    if (opaque.compress(lossyWebpCompressFormat, BACKUP_COVER_WEBP_QUALITY, out)) {
                        out.toByteArray().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                }
            } finally {
                if (!opaque.isRecycled) opaque.recycle()
            }
        }.getOrNull() ?: raw
    }

    fun deleteCoverFileIfUnused(context: Context, coverPath: String?, remainingRefCount: Int) {
        if (remainingRefCount > 0 || coverPath.isNullOrBlank()) return
        runCatching {
            val coversDir = File(context.filesDir, COVERS_DIR).canonicalFile
            val file = File(context.filesDir, coverPath).canonicalFile
            if (file.parentFile == coversDir && file.isFile) file.delete()
        }
    }

    /**
     * 通过 ImageDecoder 解码任意格式图片（自动修正 EXIF 方向），保持原始宽高比限制最大边并编码为无透明通道的 WebP。
     */
    fun writeNormalizedCover(
        source: ImageDecoder.Source,
        outputFile: File,
        maxDimensionPx: Int = DEFAULT_COVER_MAX_DIMENSION_PX,
        quality: Int = DEFAULT_COVER_WEBP_QUALITY
    ) {
        writeNormalizedCoverWithHash(source, outputFile, maxDimensionPx, quality)
    }

    fun writeNormalizedCoverWithHash(
        source: ImageDecoder.Source,
        outputFile: File,
        maxDimensionPx: Int = DEFAULT_COVER_MAX_DIMENSION_PX,
        quality: Int = DEFAULT_COVER_WEBP_QUALITY
    ): String {
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val srcW = info.size.width.coerceAtLeast(1)
            val srcH = info.size.height.coerceAtLeast(1)
            val maxEdge = maxOf(srcW, srcH)
            if (maxEdge > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / maxEdge.toFloat()
                decoder.setTargetSize(
                    (srcW * scale).roundToInt().coerceAtLeast(1),
                    (srcH * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }

        val opaqueBitmap = flattenToOpaqueBitmap(decoded)
        return encodeOpaqueBitmapToWebpWithHash(opaqueBitmap, outputFile, quality)
    }

    /**
     * 规范化原始封面字节为 WebP；支持光栅图（含无 EXIF/透明扩展 VP8 WebP 零拷贝透传）及 SVG 封面渲染。
     */
    fun writeNormalizedCover(
        rawBytes: ByteArray,
        outputFile: File,
        maxDimensionPx: Int = DEFAULT_COVER_MAX_DIMENSION_PX,
        quality: Int = DEFAULT_COVER_WEBP_QUALITY
    ) {
        writeNormalizedCoverWithHash(rawBytes, outputFile, maxDimensionPx, quality)
    }

    /**
     * 规范化原始封面字节落盘为 WebP 并同步返回内容哈希，避免提交阶段二次读盘计算哈希。
     */
    fun writeNormalizedCoverWithHash(
        rawBytes: ByteArray,
        outputFile: File,
        maxDimensionPx: Int = DEFAULT_COVER_MAX_DIMENSION_PX,
        quality: Int = DEFAULT_COVER_WEBP_QUALITY
    ): String {
        if (rawBytes.isEmpty()) {
            throw IOException("Empty cover image bytes")
        }
        return when {
            isLikelySvgBytes(rawBytes) -> writeSvgCoverWithHash(rawBytes, outputFile, maxDimensionPx, quality)
            isSimpleOpaqueLossyWebpWithinBounds(rawBytes, maxDimensionPx) -> {
                writePassthroughWebpCover(rawBytes, outputFile)
                computeCoverHash(rawBytes)
            }
            else -> {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(rawBytes))
                writeNormalizedCoverWithHash(source, outputFile, maxDimensionPx, quality)
            }
        }
    }

    /**
     * 将同目录暂存文件原子提交到终态路径；仅当文件系统不支持 `ATOMIC_MOVE` 时降级同目录 `renameTo`，失败时清理暂存文件。
     */
    fun commitStagingFile(stagingFile: File, targetFile: File): Boolean {
        if (!stagingFile.isFile || stagingFile.length() <= 0L) {
            stagingFile.delete()
            return false
        }
        targetFile.parentFile?.mkdirs()
        return try {
            try {
                Files.move(
                    stagingFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
                true
            } catch (_: AtomicMoveNotSupportedException) {
                if (targetFile.exists() && !targetFile.delete()) {
                    stagingFile.delete()
                    return false
                }
                val renamed = stagingFile.renameTo(targetFile)
                if (!renamed) {
                    stagingFile.delete()
                }
                renamed
            }
        } catch (t: Throwable) {
            stagingFile.delete()
            throw t
        }
    }

    fun isSandboxBook(fileUri: String): Boolean = !fileUri.startsWith(CONTENT_URI_SCHEME_PREFIX)

    fun getSandboxFileOrNull(context: Context, fileUri: String): File? {
        if (!isSandboxBook(fileUri)) return null
        return if (fileUri.startsWith("/")) {
            File(fileUri)
        } else {
            File(context.filesDir, fileUri)
        }
    }

    /**
     * 打开只读输入流，根据 URI 类型分发沙盒物理文件或 SAF 原位流。
     */
    fun openInputStream(context: Context, fileUri: String): InputStream {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            FileInputStream(sandboxFile)
        } else {
            try {
                context.contentResolver.openInputStream(fileUri.toUri())
                    ?: throw StoragePermissionRevokedException(fileUri)
            } catch (e: SecurityException) {
                throw StoragePermissionRevokedException(fileUri, e)
            } catch (e: FileNotFoundException) {
                throw BookFileNotFoundException(fileUri, e)
            }
        }
    }

    /**
     * 打开原生只读 ParcelFileDescriptor，供随机 Seek、Channel 或 Zip 归档访问。
     */
    fun openFileDescriptor(context: Context, fileUri: String): ParcelFileDescriptor {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            ParcelFileDescriptor.open(sandboxFile, ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            try {
                context.contentResolver.openFileDescriptor(fileUri.toUri(), "r")
                    ?: throw FileDescriptorOpenFailedException(fileUri)
            } catch (e: SecurityException) {
                throw StoragePermissionRevokedException(fileUri, e)
            } catch (e: FileNotFoundException) {
                throw BookFileNotFoundException(fileUri, e)
            }
        }
    }

    /**
     * 打开支持随机偏移读取的只读通道，自动适配沙盒文件与 SAF 原位 URI，并在关闭时统一释放底层描述符。
     */
    fun openReadChannel(context: Context, fileUri: String): BookReadChannel {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            if (!sandboxFile.exists()) throw BookFileNotFoundException(fileUri)
            return BookReadChannel(FileInputStream(sandboxFile).channel)
        }
        val pfd = openFileDescriptor(context, fileUri)
        return try {
            BookReadChannel(FileInputStream(pfd.fileDescriptor).channel, pfd)
        } catch (t: Throwable) {
            runCatching { pfd.close() }.onFailure { t.addSuppressed(it) }
            throw t
        }
    }

    fun resolveBookMimeType(format: String): String = when (format.trim().lowercase()) {
        "epub" -> "application/epub+zip"
        "txt" -> "text/plain"
        "mobi" -> "application/x-mobipocket-ebook"
        "azw3" -> "application/vnd.amazon.ebook"
        "azw" -> "application/vnd.amazon.ebook"
        "fb2" -> "application/x-fictionbook+xml"
        else -> "application/octet-stream"
    }

    fun resolveExportFileName(
        title: String,
        originalFileName: String,
        format: String,
        preferTitle: Boolean = false,
    ): String {
        val normalizedExt = format.trim().lowercase().trimStart('.')
        val rawCandidate = if (preferTitle) {
            title.trim().ifEmpty { originalFileName.trim() }
        } else {
            originalFileName.trim().ifEmpty { title.trim() }
        }.ifEmpty { "book" }
        val sanitized = rawCandidate
            .replace(ILLEGAL_FILE_NAME_CHARS, "_")
            .trim()
            .trim('.')
            .ifEmpty { "book" }
        val strippedBase = BookFormat.stripBookExtension(sanitized).ifBlank { sanitized }
        return if (normalizedExt.isNotEmpty()) {
            "$strippedBase.$normalizedExt"
        } else {
            strippedBase
        }
    }

    fun exportBookToUri(
        context: Context,
        fileUri: String,
        destinationUri: Uri
    ) {
        openInputStream(context, fileUri).use { input ->
            val output = context.contentResolver.openOutputStream(destinationUri, "w")
                ?: throw IOException("Failed to open output stream for $destinationUri")
            output.use { out ->
                input.copyTo(out, STREAM_COPY_BUFFER_BYTES)
                out.flush()
            }
        }
    }

    fun stageShareableBookFile(
        context: Context,
        fileUri: String,
        fileName: String
    ): File {
        val shareDir = File(context.cacheDir, SHARED_BOOKS_CACHE_DIR).apply { mkdirs() }
        shareDir.listFiles()?.forEach { stale ->
            if (stale.isFile) stale.delete()
        }
        val targetFile = File(shareDir, fileName)
        val stagingFile = File(shareDir, "$fileName$TEMP_FILE_SUFFIX")
        try {
            openInputStream(context, fileUri).use { input ->
                FileOutputStream(stagingFile).use { output ->
                    input.copyTo(output, STREAM_COPY_BUFFER_BYTES)
                    output.flush()
                }
            }
            if (!commitStagingFile(stagingFile, targetFile)) {
                throw IOException("Failed to stage shareable book file: ${targetFile.name}")
            }
            return targetFile
        } catch (t: Throwable) {
            stagingFile.delete()
            throw t
        }
    }

    /**
     * 极速探测底层物理文件的大小与最后修改时间戳。
     */
    fun probeFile(context: Context, fileUri: String): FileProbe? = runCatching {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        if (sandboxFile != null) {
            if (!sandboxFile.exists()) return@runCatching null
            FileProbe(
                size = sandboxFile.length(),
                lastModified = sandboxFile.lastModified()
            )
        } else {
            val parsedUri = fileUri.toUri()
            var size = 0L
            var lastModified = 0L
            runCatching {
                context.contentResolver.query(
                    parsedUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        if (sizeIdx != -1 && !cursor.isNull(sizeIdx)) {
                            size = cursor.getLong(sizeIdx)
                        }
                        val modifiedIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        if (modifiedIdx != -1 && !cursor.isNull(modifiedIdx)) {
                            lastModified = cursor.getLong(modifiedIdx)
                        }
                    }
                }
            }
            if (size <= 0L) {
                size = context.contentResolver.openFileDescriptor(parsedUri, "r")?.use { it.statSize } ?: 0L
            }
            if (size <= 0L) return@runCatching null
            FileProbe(size = size, lastModified = lastModified)
        }
    }.getOrNull()

    /**
     * 为本地沙盒物理文件生成极速内容指纹。
     */
    fun calculateFastFingerprint(file: File): String =
        FileInputStream(file).use { computeChannelFingerprint(it.channel, file.length()) }

    /**
     * 为原生 [ParcelFileDescriptor] 生成极速内容指纹，并在读取后将通道偏移复位至 0 以便原地复用。
     */
    fun calculateFastFingerprint(pfd: ParcelFileDescriptor): String {
        val channel = FileInputStream(pfd.fileDescriptor).channel
        return try {
            computeChannelFingerprint(channel, pfd.statSize)
        } finally {
            runCatching { channel.position(0L) }
        }
    }

    /**
     * 依据文件 URI 自动选择沙盒物理路径或 SAF 描述符并计算极速内容指纹。
     */
    fun calculateFastFingerprint(context: Context, fileUri: String): String {
        val sandboxFile = getSandboxFileOrNull(context, fileUri)
        return if (sandboxFile != null) {
            calculateFastFingerprint(sandboxFile)
        } else {
            openFileDescriptor(context, fileUri).use { calculateFastFingerprint(it) }
        }
    }

    /**
     * 通过 ImageDecoder 按目标视口等比精确降采样解码（自动修正 EXIF 方向，绝不放大原图）。
     * 优先使用 [allocator]（默认 `ALLOCATOR_HARDWARE`），失败时降级 `ALLOCATOR_SOFTWARE`。
     */
    fun decodeSampledBitmap(
        file: File,
        reqWidth: Int,
        reqHeight: Int,
        allocator: Int = ImageDecoder.ALLOCATOR_HARDWARE,
        mutable: Boolean = false,
        scaleMode: BitmapScaleMode = BitmapScaleMode.FIT,
        sharpenOnDownscale: Boolean = false
    ): Bitmap? {
        if (reqWidth <= 0 || reqHeight <= 0) return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return decodeSampledBitmap(bytes, reqWidth, reqHeight, allocator, mutable, scaleMode, sharpenOnDownscale)
    }

    /**
     * 从字节数组按目标视口等比精确降采样解码位图（支持光栅图与 SVG / KF8 单图 SVG 封装，光栅图绝不放大原图）。
     */
    fun decodeSampledBitmap(
        bytes: ByteArray,
        reqWidth: Int,
        reqHeight: Int,
        allocator: Int = ImageDecoder.ALLOCATOR_HARDWARE,
        mutable: Boolean = false,
        scaleMode: BitmapScaleMode = BitmapScaleMode.FIT,
        sharpenOnDownscale: Boolean = false
    ): Bitmap? {
        if (reqWidth <= 0 || reqHeight <= 0 || bytes.isEmpty()) return null
        if (isLikelySvgBytes(bytes)) {
            return decodeSvgBitmap(bytes, reqWidth, reqHeight, allocator, mutable, scaleMode, sharpenOnDownscale)
        }
        return decodeRasterSampledBitmap(bytes, reqWidth, reqHeight, allocator, mutable, scaleMode, sharpenOnDownscale)
    }

    /**
     * 解码位图并识别透明通道与前景明暗特征：
     * JPEG / 简单无透明 VP8 WebP 直接走硬件位图零拷贝快路径，带透明潜力的格式
     * 在 IO 线程执行一次亚毫秒级网格采样，返回最适配的画布衬底类型。
     */
    fun decodeSampledImage(
        bytes: ByteArray,
        reqWidth: Int,
        reqHeight: Int,
        allocator: Int = ImageDecoder.ALLOCATOR_HARDWARE,
        mutable: Boolean = false,
        scaleMode: BitmapScaleMode = BitmapScaleMode.FIT,
        sharpenOnDownscale: Boolean = false
    ): DecodedBookImage? = decodeSampledImageInternal(
        bytes = bytes,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        allocator = allocator,
        mutable = mutable,
        scaleMode = scaleMode,
        sharpenOnDownscale = sharpenOnDownscale
    )

    internal fun isLikelySvgBytes(bytes: ByteArray): Boolean {
        var offset = if (hasUtf8Bom(bytes)) 3 else 0
        while (offset < bytes.size && bytes[offset].toInt() in intArrayOf(' '.code, '\t'.code, '\r'.code, '\n'.code)) {
            offset++
        }
        if (offset >= bytes.size || bytes[offset] != '<'.code.toByte()) return false
        val len = minOf(bytes.size - offset, SVG_SNIFF_MAX_BYTES)
        val header = String(bytes, offset, len, Charsets.UTF_8)
        return header.contains("<svg", ignoreCase = true)
    }

    internal fun extractSingleEmbeddedImageBytes(svgBytes: ByteArray): ByteArray? {
        val svgText = runCatching { String(svgBytes, Charsets.UTF_8) }.getOrNull() ?: return null
        if (SVG_VECTOR_DRAW_TAG_REGEX.containsMatchIn(svgText)) return null
        val imageMatches = SVG_IMAGE_TAG_REGEX.findAll(svgText).take(2).toList()
        if (imageMatches.size != 1) return null
        val hrefMatch = SVG_DATA_URI_HREF_REGEX.find(imageMatches.first().value) ?: return null
        val base64Payload = hrefMatch.groupValues[1].trim()
        if (base64Payload.isEmpty()) return null
        return runCatching {
            Base64.decode(base64Payload, Base64.DEFAULT)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }
}

private const val SIMPLE_LOSSY_WEBP_HEADER_BYTES = 16
private const val FILE_SIZE_BUFFER_BYTES = 8
private const val FINGERPRINT_SAMPLE_BYTES = 64 * 1024
private const val MAX_FILL_ASPECT_MULTIPLIER = 4
private const val SVG_MAX_RASTER_DIMENSION_PX = 2048
private const val BACKDROP_SAMPLE_GRID_AXIS = 48
private const val BACKDROP_OPAQUE_ALPHA_THRESHOLD = 235
private const val BACKDROP_VISIBLE_ALPHA_THRESHOLD = 32
private const val BACKDROP_TRANSPARENT_MIN_RATIO = 0.02f
private const val BACKDROP_DARK_INK_LUMA_THRESHOLD = 0.38f
private const val BACKDROP_LIGHT_INK_AVG_LUMA = 0.72f
private const val BACKDROP_LIGHT_INK_MAX_DARK_RATIO = 0.15f

private fun isSimpleOpaqueLossyWebpHeader(rawBytes: ByteArray): Boolean {
    if (rawBytes.size < SIMPLE_LOSSY_WEBP_HEADER_BYTES) return false
    return rawBytes[0] == 'R'.code.toByte() &&
        rawBytes[1] == 'I'.code.toByte() &&
        rawBytes[2] == 'F'.code.toByte() &&
        rawBytes[3] == 'F'.code.toByte() &&
        rawBytes[8] == 'W'.code.toByte() &&
        rawBytes[9] == 'E'.code.toByte() &&
        rawBytes[10] == 'B'.code.toByte() &&
        rawBytes[11] == 'P'.code.toByte() &&
        rawBytes[12] == 'V'.code.toByte() &&
        rawBytes[13] == 'P'.code.toByte() &&
        rawBytes[14] == '8'.code.toByte() &&
        rawBytes[15] == ' '.code.toByte()
}

private fun isJpegHeader(rawBytes: ByteArray): Boolean =
    rawBytes.size >= 2 && rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xD8.toByte()

private fun isAlwaysOpaqueRasterFormat(rawBytes: ByteArray): Boolean =
    isJpegHeader(rawBytes) || isSimpleOpaqueLossyWebpHeader(rawBytes)

// 仅识别简单 VP8（非 VP8X）块，确保不含 EXIF 旋转、透明通道或动画帧
private fun isSimpleOpaqueLossyWebpWithinBounds(rawBytes: ByteArray, maxDimensionPx: Int): Boolean {
    if (!isSimpleOpaqueLossyWebpHeader(rawBytes)) return false

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds) }
    val w = bounds.outWidth
    val h = bounds.outHeight
    return w > 0 && h > 0 && maxOf(w, h) <= maxDimensionPx
}

private fun writeSvgCoverWithHash(
    rawBytes: ByteArray,
    outputFile: File,
    maxDimensionPx: Int,
    quality: Int
): String {
    val svgBitmap = decodeSvgBitmap(
        bytes = rawBytes,
        reqWidth = maxDimensionPx,
        reqHeight = maxDimensionPx,
        allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
        mutable = false,
        scaleMode = BitmapScaleMode.FIT,
        sharpenOnDownscale = false
    ) ?: throw IOException("Failed to decode SVG cover image")
    return encodeOpaqueBitmapToWebpWithHash(flattenToOpaqueBitmap(svgBitmap), outputFile, quality)
}

private fun writePassthroughWebpCover(rawBytes: ByteArray, outputFile: File) {
    outputFile.parentFile?.mkdirs()
    FileOutputStream(outputFile).use { out ->
        out.write(rawBytes)
    }
    if (!outputFile.isFile || outputFile.length() <= 0L) {
        throw IOException("Failed to write passthrough WebP cover")
    }
}

private fun flattenToOpaqueBitmap(decoded: Bitmap): Bitmap {
    if (!decoded.hasAlpha()) return decoded
    val flattened = createBitmap(decoded.width, decoded.height)
    Canvas(flattened).apply {
        drawColor(Color.WHITE)
        drawBitmap(decoded, 0f, 0f, null)
    }
    flattened.setHasAlpha(false)
    decoded.recycle()
    return flattened
}

private fun encodeOpaqueBitmapToWebpWithHash(
    opaqueBitmap: Bitmap,
    outputFile: File,
    quality: Int
): String {
    val md = MessageDigest.getInstance("SHA-256")
    try {
        outputFile.parentFile?.mkdirs()
        val encoded = DigestOutputStream(FileOutputStream(outputFile), md).use { out ->
            opaqueBitmap.compress(lossyWebpCompressFormat, quality, out)
        }
        if (!encoded || !outputFile.isFile || outputFile.length() <= 0L) {
            throw IOException("Failed to encode normalized cover WebP")
        }
        return BookStorageHelper.formatCoverHash(md.digest())
    } finally {
        if (!opaqueBitmap.isRecycled) {
            opaqueBitmap.recycle()
        }
    }
}

private fun decodeSampledImageInternal(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int,
    allocator: Int,
    mutable: Boolean,
    scaleMode: BitmapScaleMode,
    sharpenOnDownscale: Boolean
): DecodedBookImage? {
    if (reqWidth <= 0 || reqHeight <= 0 || bytes.isEmpty()) return null
    if (BookStorageHelper.isLikelySvgBytes(bytes)) {
        BookStorageHelper.extractSingleEmbeddedImageBytes(bytes)?.let { embeddedBytes ->
            return decodeRasterSampledImage(
                bytes = embeddedBytes,
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                allocator = allocator,
                mutable = mutable,
                scaleMode = scaleMode,
                sharpenOnDownscale = sharpenOnDownscale
            )
        }
        val svgBitmap = renderSvgToBitmap(bytes, reqWidth, reqHeight, scaleMode) ?: return null
        return DecodedBookImage(svgBitmap, classifyBitmapBackdrop(svgBitmap))
    }
    return decodeRasterSampledImage(
        bytes = bytes,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        allocator = allocator,
        mutable = mutable,
        scaleMode = scaleMode,
        sharpenOnDownscale = sharpenOnDownscale
    )
}

private fun decodeRasterSampledImage(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int,
    allocator: Int,
    mutable: Boolean,
    scaleMode: BitmapScaleMode,
    sharpenOnDownscale: Boolean
): DecodedBookImage? {
    if (isAlwaysOpaqueRasterFormat(bytes)) {
        val bitmap = decodeRasterSampledBitmap(
            bytes = bytes,
            reqWidth = reqWidth,
            reqHeight = reqHeight,
            allocator = allocator,
            mutable = mutable,
            scaleMode = scaleMode,
            sharpenOnDownscale = sharpenOnDownscale
        ) ?: return null
        return DecodedBookImage(bitmap, ImageBackdropKind.Opaque)
    }
    val bitmap = decodeRasterSampledBitmap(
        bytes = bytes,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
        mutable = mutable,
        scaleMode = scaleMode,
        sharpenOnDownscale = sharpenOnDownscale
    ) ?: return null
    return DecodedBookImage(bitmap, classifyBitmapBackdrop(bitmap))
}

internal fun classifyBitmapBackdrop(bitmap: Bitmap): ImageBackdropKind {
    if (bitmap.config == Bitmap.Config.HARDWARE || bitmap.config == Bitmap.Config.RGB_565) {
        return ImageBackdropKind.Opaque
    }
    val width = bitmap.width
    val height = bitmap.height
    if (width <= 0 || height <= 0) return ImageBackdropKind.Opaque

    val cols = minOf(width, BACKDROP_SAMPLE_GRID_AXIS)
    val rows = minOf(height, BACKDROP_SAMPLE_GRID_AXIS)
    var totalSamples = 0
    var transparentCount = 0
    var weightedLumaSum = 0f
    var weightSum = 0f
    var darkInkWeight = 0f

    fun samplePixel(x: Int, y: Int) {
        val pixel = bitmap.getPixel(x, y)
        val alpha = Color.alpha(pixel)
        totalSamples++
        if (alpha < BACKDROP_OPAQUE_ALPHA_THRESHOLD) {
            transparentCount++
        }
        if (alpha >= BACKDROP_VISIBLE_ALPHA_THRESHOLD) {
            val weight = alpha / 255f
            val r = Color.red(pixel)
            val g = Color.green(pixel)
            val b = Color.blue(pixel)
            val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
            weightedLumaSum += luma * weight
            weightSum += weight
            if (luma < BACKDROP_DARK_INK_LUMA_THRESHOLD) {
                darkInkWeight += weight
            }
        }
    }

    for (row in 0 until rows) {
        val y = if (rows == 1) 0 else (row * (height - 1)) / (rows - 1)
        for (col in 0 until cols) {
            val x = if (cols == 1) 0 else (col * (width - 1)) / (cols - 1)
            samplePixel(x, y)
        }
    }

    if (totalSamples == 0) return ImageBackdropKind.Opaque
    val transparentRatio = transparentCount.toFloat() / totalSamples.toFloat()
    if (transparentRatio < BACKDROP_TRANSPARENT_MIN_RATIO) {
        return ImageBackdropKind.Opaque
    }
    if (weightSum <= 0f) {
        return ImageBackdropKind.LightPaper
    }
    val avgLuma = weightedLumaSum / weightSum
    val darkInkRatio = darkInkWeight / weightSum
    return if (avgLuma >= BACKDROP_LIGHT_INK_AVG_LUMA && darkInkRatio < BACKDROP_LIGHT_INK_MAX_DARK_RATIO) {
        ImageBackdropKind.DarkMatte
    } else {
        ImageBackdropKind.LightPaper
    }
}

private fun hasUtf8Bom(bytes: ByteArray): Boolean {
    if (bytes.size < 3) return false
    return bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
}

private fun decodeRasterSampledBitmap(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int,
    allocator: Int,
    mutable: Boolean,
    scaleMode: BitmapScaleMode,
    sharpenOnDownscale: Boolean
): Bitmap? {
    val source = runCatching { ImageDecoder.createSource(ByteBuffer.wrap(bytes)) }.getOrNull() ?: return null
    return decodeSampledBitmapSource(source, reqWidth, reqHeight, allocator, mutable, scaleMode, sharpenOnDownscale)
}

private fun decodeSvgBitmap(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int,
    allocator: Int,
    mutable: Boolean,
    scaleMode: BitmapScaleMode,
    sharpenOnDownscale: Boolean
): Bitmap? {
    BookStorageHelper.extractSingleEmbeddedImageBytes(bytes)?.let { embeddedBytes ->
        decodeRasterSampledBitmap(
            embeddedBytes,
            reqWidth,
            reqHeight,
            allocator,
            mutable,
            scaleMode,
            sharpenOnDownscale
        )?.let { return it }
    }
    return renderSvgToBitmap(bytes, reqWidth, reqHeight, scaleMode)
}

private fun renderSvgToBitmap(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int,
    scaleMode: BitmapScaleMode
): Bitmap? = runCatching {
    val svg = SVG.getFromInputStream(ByteArrayInputStream(bytes)) ?: return null
    val viewBox = svg.documentViewBox
    val cappedReqW = reqWidth.coerceAtMost(SVG_MAX_RASTER_DIMENSION_PX)
    val cappedReqH = reqHeight.coerceAtMost(SVG_MAX_RASTER_DIMENSION_PX)
    val rawWidth = when {
        viewBox != null && viewBox.width() > 0f -> viewBox.width()
        svg.documentWidth > 0f -> svg.documentWidth
        else -> cappedReqW.toFloat()
    }
    val rawHeight = when {
        viewBox != null && viewBox.height() > 0f -> viewBox.height()
        svg.documentHeight > 0f -> svg.documentHeight
        else -> cappedReqH.toFloat()
    }
    val (targetWidth, targetHeight) = computeTargetDecodeDimensions(
        srcWidth = rawWidth,
        srcHeight = rawHeight,
        reqWidth = cappedReqW,
        reqHeight = cappedReqH,
        scaleMode = scaleMode,
        allowUpscale = true
    )
    if (viewBox == null) {
        svg.setDocumentViewBox(0f, 0f, rawWidth, rawHeight)
    }
    svg.documentWidth = targetWidth.toFloat()
    svg.documentHeight = targetHeight.toFloat()
    val bitmap = createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    svg.renderToCanvas(canvas)
    bitmap
}.getOrNull()

private fun decodeSampledBitmapSource(
    source: ImageDecoder.Source,
    reqWidth: Int,
    reqHeight: Int,
    allocator: Int,
    mutable: Boolean,
    scaleMode: BitmapScaleMode,
    sharpenOnDownscale: Boolean
): Bitmap? {
    val effectiveAllocator = if (mutable) ImageDecoder.ALLOCATOR_SOFTWARE else allocator
    val decoded = decodeWithAllocator(
        source = source,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        allocator = effectiveAllocator,
        mutable = mutable,
        scaleMode = scaleMode,
        sharpenOnDownscale = sharpenOnDownscale
    )
    if (decoded != null || effectiveAllocator == ImageDecoder.ALLOCATOR_SOFTWARE) {
        return decoded
    }
    return decodeWithAllocator(
        source = source,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        allocator = ImageDecoder.ALLOCATOR_SOFTWARE,
        mutable = mutable,
        scaleMode = scaleMode,
        sharpenOnDownscale = sharpenOnDownscale
    )
}

private fun decodeWithAllocator(
    source: ImageDecoder.Source,
    reqWidth: Int,
    reqHeight: Int,
    allocator: Int,
    mutable: Boolean,
    scaleMode: BitmapScaleMode,
    sharpenOnDownscale: Boolean
): Bitmap? = runCatching {
    var didDownscale = false
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val srcW = info.size.width.coerceAtLeast(1)
        val srcH = info.size.height.coerceAtLeast(1)
        val (targetW, targetH) = computeTargetDecodeDimensions(
            srcWidth = srcW.toFloat(),
            srcHeight = srcH.toFloat(),
            reqWidth = reqWidth,
            reqHeight = reqHeight,
            scaleMode = scaleMode
        )
        val willDownscale = targetW < srcW || targetH < srcH
        didDownscale = willDownscale
        val needsSoftwareWritable = mutable || (sharpenOnDownscale && willDownscale)
        decoder.allocator = if (needsSoftwareWritable) ImageDecoder.ALLOCATOR_SOFTWARE else allocator
        decoder.isMutableRequired = needsSoftwareWritable
        if (willDownscale) {
            decoder.setTargetSize(targetW, targetH)
        }
    }
    if (sharpenOnDownscale && didDownscale) {
        sharpenThumbnailInPlace(bitmap)
    }
    bitmap
}.getOrNull()

@OptIn(ExperimentalStdlibApi::class)
private fun computeChannelFingerprint(channel: FileChannel, size: Long): String {
    val md = MessageDigest.getInstance("MD5")
    val sizeBytes = ByteBuffer.allocate(FILE_SIZE_BUFFER_BYTES).putLong(size).array()
    md.update(sizeBytes)
    val buffer = ByteArray(FINGERPRINT_SAMPLE_BYTES)
    val byteBuffer = ByteBuffer.wrap(buffer)
    channel.position(0)
    val readFirst = channel.read(byteBuffer)
    if (readFirst > 0) {
        md.update(buffer, 0, readFirst)
    }
    if (size > FINGERPRINT_SAMPLE_BYTES) {
        val tailStart = maxOf(FINGERPRINT_SAMPLE_BYTES.toLong(), size - FINGERPRINT_SAMPLE_BYTES)
        channel.position(tailStart)
        byteBuffer.clear()
        val readLast = channel.read(byteBuffer)
        if (readLast > 0) {
            md.update(buffer, 0, readLast)
        }
    }
    return md.digest().toHexString()
}
private const val MAX_DECODE_DIMENSION_PX = 4096
private const val THUMB_SHARPEN_LUMA_THRESHOLD = 6
private const val THUMB_SHARPEN_AMOUNT_NUM = 5
private const val THUMB_SHARPEN_AMOUNT_SHIFT = 4
private const val THUMB_SHARPEN_MAX_DELTA = 28

internal fun computeTargetDecodeDimensions(
    srcWidth: Float,
    srcHeight: Float,
    reqWidth: Int,
    reqHeight: Int,
    scaleMode: BitmapScaleMode,
    allowUpscale: Boolean = false
): Pair<Int, Int> {
    val safeSrcW = srcWidth.coerceAtLeast(1f)
    val safeSrcH = srcHeight.coerceAtLeast(1f)
    val maxScaleCap = if (allowUpscale) {
        MAX_DECODE_DIMENSION_PX.toFloat() / maxOf(safeSrcW, safeSrcH)
    } else {
        1f
    }
    val scale = when (scaleMode) {
        BitmapScaleMode.FIT -> minOf(
            reqWidth.toFloat() / safeSrcW,
            reqHeight.toFloat() / safeSrcH,
            maxScaleCap
        )
        BitmapScaleMode.FILL -> {
            val fillScale = minOf(
                maxOf(reqWidth.toFloat() / safeSrcW, reqHeight.toFloat() / safeSrcH),
                maxScaleCap
            )
            // 防止超长条漫或极宽全景图在 FILL 下单边突破 GPU 纹理上限
            val maxEdgeCap = (maxOf(reqWidth, reqHeight) * MAX_FILL_ASPECT_MULTIPLIER)
                .coerceIn(maxOf(reqWidth, reqHeight), MAX_DECODE_DIMENSION_PX)
            val capScale = minOf(maxEdgeCap.toFloat() / maxOf(safeSrcW, safeSrcH), maxScaleCap)
            minOf(fillScale, capScale)
        }
    }
    val targetW = (safeSrcW * scale).roundToInt().coerceAtLeast(1)
    val targetH = (safeSrcH * scale).roundToInt().coerceAtLeast(1)
    return targetW to targetH
}

/**
 * 对降采样后的软件位图执行三行滑动缓冲原地轻锐化（5 邻域拉普拉斯差分 + 亮度噪点阈值 + 幅值软限幅），
 * 补偿大倍率降采样损失的线条边缘反差，同时跳过平坦区 JPEG 压缩杂讯与网点白边。
 */
internal fun sharpenThumbnailInPlace(bitmap: Bitmap) {
    val width = bitmap.width
    val height = bitmap.height
    if (width < 3 || height < 3) return
    if (!bitmap.isMutable || bitmap.config != Bitmap.Config.ARGB_8888) return

    var prevRow = IntArray(width)
    var currRow = IntArray(width)
    var nextRow = IntArray(width)
    val outRow = IntArray(width)

    bitmap.getPixels(prevRow, 0, width, 0, 0, width, 1)
    bitmap.getPixels(currRow, 0, width, 0, 1, width, 1)

    for (y in 1 until height - 1) {
        bitmap.getPixels(nextRow, 0, width, 0, y + 1, width, 1)
        outRow[0] = currRow[0]
        outRow[width - 1] = currRow[width - 1]

        for (x in 1 until width - 1) {
            val center = currRow[x]
            val up = prevRow[x]
            val down = nextRow[x]
            val left = currRow[x - 1]
            val right = currRow[x + 1]

            val cR = (center ushr 16) and 0xFF
            val cG = (center ushr 8) and 0xFF
            val cB = center and 0xFF

            val avgR = (((up ushr 16) and 0xFF) + ((down ushr 16) and 0xFF) +
                ((left ushr 16) and 0xFF) + ((right ushr 16) and 0xFF)) ushr 2
            val avgG = (((up ushr 8) and 0xFF) + ((down ushr 8) and 0xFF) +
                ((left ushr 8) and 0xFF) + ((right ushr 8) and 0xFF)) ushr 2
            val avgB = ((up and 0xFF) + (down and 0xFF) +
                (left and 0xFF) + (right and 0xFF)) ushr 2

            val dR = cR - avgR
            val dG = cG - avgG
            val dB = cB - avgB

            val lumaDetail = (abs(dR) + (abs(dG) shl 1) + abs(dB)) ushr 2
            if (lumaDetail <= THUMB_SHARPEN_LUMA_THRESHOLD) {
                outRow[x] = center
                continue
            }

            val deltaR = ((dR * THUMB_SHARPEN_AMOUNT_NUM) shr THUMB_SHARPEN_AMOUNT_SHIFT)
                .coerceIn(-THUMB_SHARPEN_MAX_DELTA, THUMB_SHARPEN_MAX_DELTA)
            val deltaG = ((dG * THUMB_SHARPEN_AMOUNT_NUM) shr THUMB_SHARPEN_AMOUNT_SHIFT)
                .coerceIn(-THUMB_SHARPEN_MAX_DELTA, THUMB_SHARPEN_MAX_DELTA)
            val deltaB = ((dB * THUMB_SHARPEN_AMOUNT_NUM) shr THUMB_SHARPEN_AMOUNT_SHIFT)
                .coerceIn(-THUMB_SHARPEN_MAX_DELTA, THUMB_SHARPEN_MAX_DELTA)

            val nR = (cR + deltaR).coerceIn(0, 255)
            val nG = (cG + deltaG).coerceIn(0, 255)
            val nB = (cB + deltaB).coerceIn(0, 255)
            outRow[x] = (center and 0xFF000000.toInt()) or (nR shl 16) or (nG shl 8) or nB
        }

        bitmap.setPixels(outRow, 0, width, 0, y, width, 1)
        val recycled = prevRow
        prevRow = currRow
        currRow = nextRow
        nextRow = recycled
    }
}

enum class BitmapScaleMode {
    FIT,
    FILL
}

enum class ImageBackdropKind {
    Opaque,
    LightPaper,
    DarkMatte
}

data class DecodedBookImage(
    val bitmap: Bitmap,
    val backdropKind: ImageBackdropKind
)

data class FileProbe(
    val size: Long,
    val lastModified: Long
)
