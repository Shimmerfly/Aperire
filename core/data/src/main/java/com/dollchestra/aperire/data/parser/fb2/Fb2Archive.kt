package com.dollchestra.aperire.data.parser.fb2

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.AbstractBookArchive
import com.dollchestra.aperire.data.parser.trimIncompleteUtf8TrailingBytes
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ReaderPathMath.normalizePath
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.UUID
import java.util.zip.ZipInputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile

/**
 * FB2 / FB2.ZIP 只读虚拟文件系统容器。
 *
 * 将单个 FB2 XML 文档映射为标准虚拟路径：
 * - `chapters/chNNNN.xhtml`：独立逻辑章节 XHTML；
 * - `styles/fb2.css`：内置排版样式表；
 * - `images/<name>`：`<binary>` 按需懒解码图片。
 */
class Fb2Archive private constructor(
    containerBytes: ByteArray,
    private val pfdToClose: ParcelFileDescriptor? = null
) : AbstractBookArchive() {

    @Volatile
    private var isClosed = false

    private val cacheLock = Any()
    private val imageCache = object : LruCache<String, ByteArray>(IMAGE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    val charset: Charset
    private val documentNode: Fb2Document
    internal val binaries: Fb2BinaryIndex

    private val convertedBook: Fb2ConvertedBook
    private val chapterBytesByPath: Map<String, ByteArray>
    private val cssBytes: ByteArray
    private val imagePathToId: Map<String, String>

    val bookUuid: String
    val coverPath: String?

    init {
        charset = Fb2XmlReader.resolveCharset(containerBytes)
        documentNode = Fb2XmlReader.parseDocument(containerBytes, charset)
        binaries = Fb2Binaries.index(documentNode)

        val metadata = Fb2MetadataParser.parse(documentNode, DEFAULT_FALLBACK_TITLE)
        val converted = Fb2HtmlConverter.convert(
            document = documentNode,
            binaries = binaries,
            metadata = metadata,
            fallbackTitle = metadata.title.ifBlank { DEFAULT_FALLBACK_TITLE }
        )
        convertedBook = converted
        coverPath = converted.coverPath

        val chapters = LinkedHashMap<String, ByteArray>()
        for (chapter in converted.chapters) {
            val body = converted.chapterHtmlByPath[chapter.primaryResourcePath].orEmpty()
            val html = Fb2HtmlConverter.wrapChapterDocument(body, chapter.title)
            chapters[entryKey(chapter.primaryResourcePath)] = html.toByteArray(Charsets.UTF_8)
        }
        chapterBytesByPath = chapters
        cssBytes = converted.css.toByteArray(Charsets.UTF_8)
        imagePathToId = binaries.pathByOriginalId.entries.associate { (id, path) -> entryKey(path) to id }
        bookUuid = deriveBookUuid(metadata, containerBytes)
    }

    internal fun document(): Fb2Document {
        checkNotClosed()
        return documentNode
    }

    internal fun converted(): Fb2ConvertedBook {
        checkNotClosed()
        return convertedBook
    }

    fun readCoverBytes(): ByteArray? {
        checkNotClosed()
        val cover = coverPath ?: return null
        return readBytesOrNull(cover)
    }

    override fun trimCache(maxBytes: Int) {
        synchronized(cacheLock) {
            if (maxBytes <= 0) imageCache.evictAll() else imageCache.trimToSize(maxBytes)
        }
    }

    override fun hasEntry(path: String): Boolean {
        checkNotClosed()
        val key = entryKey(path)
        return chapterBytesByPath.containsKey(key) ||
            key == CSS_ENTRY_KEY ||
            resolveImageId(key) != null
    }

    override fun readBytes(path: String): ByteArray {
        checkNotClosed()
        val key = entryKey(path)
        chapterBytesByPath[key]?.let { return it }
        if (key == CSS_ENTRY_KEY) return cssBytes

        val imageId = resolveImageId(key) ?: error("Entry '$path' not found in FB2 archive")
        synchronized(cacheLock) { imageCache.get(imageId) }?.let { return it }
        val ref = binaries.refsById[imageId] ?: error("Entry '$path' not found in FB2 archive")
        val decoded = Fb2Binaries.decode(ref) ?: error("Failed to decode FB2 binary '$imageId'")
        if (decoded.size <= MAX_IMAGE_CACHE_ENTRY_BYTES) {
            synchronized(cacheLock) { imageCache.put(imageId, decoded) }
        }
        return decoded
    }

    override fun readBytesOrNull(path: String): ByteArray? {
        checkNotClosed()
        if (!hasEntry(path)) return null
        return runCatching { readBytes(path) }.getOrNull()
    }

    override fun readText(path: String, charset: Charset): String {
        val raw = readBytes(path)
        return if (raw.isEmpty()) "" else String(raw, charset)
    }

    override fun readTextOrNull(path: String, charset: Charset): String? {
        checkNotClosed()
        if (!hasEntry(path)) return null
        return runCatching { readText(path, charset) }.getOrNull()
    }

    override fun readTextLenient(path: String, charset: Charset): String =
        readText(path, Charsets.UTF_8)

    override fun readTextPrefix(path: String, maxBytes: Int): String {
        checkNotClosed()
        if (maxBytes <= 0) return ""
        val raw = readBytes(path)
        if (raw.isEmpty()) return ""
        val limit = minOf(raw.size, maxBytes)
        val trimmed = trimIncompleteUtf8TrailingBytes(raw, limit)
        return String(raw, 0, trimmed, Charsets.UTF_8)
    }

    override fun <T> useEntryStream(path: String, block: (InputStream) -> T): T? {
        checkNotClosed()
        val bytes = readBytesOrNull(path) ?: return null
        return ByteArrayInputStream(bytes).use(block)
    }

    override fun splitHref(href: String): Pair<String, String?> {
        checkNotClosed()
        if (href.isEmpty()) return Pair("", null)
        val pathWithoutPipe = href.substringBefore('|')
        val normBase = normalizePath(pathWithoutPipe)
        if (hasEntryKey(entryKey(normBase))) return Pair(normBase, null)
        val hashIdx = pathWithoutPipe.indexOf('#')
        if (hashIdx >= 0) {
            val filePart = normalizePath(pathWithoutPipe.substring(0, hashIdx))
            val anchor = pathWithoutPipe.substring(hashIdx + 1).takeIf { it.isNotEmpty() }
            return Pair(filePart, anchor)
        }
        return Pair(normBase, null)
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        synchronized(cacheLock) { imageCache.evictAll() }
        pfdToClose?.close()
    }

    private fun entryKey(path: String): String = normalizePath(path).lowercase()

    private fun hasEntryKey(key: String): Boolean =
        chapterBytesByPath.containsKey(key) ||
            key == CSS_ENTRY_KEY ||
            resolveImageId(key) != null

    private fun resolveImageId(normalizedKey: String): String? = imagePathToId[normalizedKey]

    private fun checkNotClosed() {
        check(!isClosed) { "Fb2Archive is closed" }
    }

    companion object {
        internal const val DEFAULT_FALLBACK_TITLE = "FB2"
        private const val MAX_CONTAINER_BYTES = 64 * 1024 * 1024L
        private const val MAX_IMAGE_CACHE_ENTRY_BYTES = 4 * 1024 * 1024
        private const val IMAGE_CACHE_BYTES = 16 * 1024 * 1024
        const val CSS_ENTRY_PATH = "styles/fb2.css"
        private const val CSS_ENTRY_KEY = CSS_ENTRY_PATH
        private const val BUNDLE_CHUNK = 32 * 1024
        private const val MAX_ZIP_CANDIDATE_BYTES = 64 * 1024 * 1024L

        private val MEDIA_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "avif", "ico",
            "mp3", "m4a", "ogg", "wav", "mp4", "ttf", "otf", "woff", "woff2"
        )

        fun open(file: File): Fb2Archive {
            val header = readHeader(file)
            return if (isZipMagic(header)) {
                val bytes = readFb2FromZipFile(file)
                Fb2Archive(bytes)
            } else {
                Fb2Archive(readBoundedFile(file))
            }
        }

        fun open(pfd: ParcelFileDescriptor): Fb2Archive {
            var ownsPfd = true
            return try {
                val bytes = readContainerFromPfd(pfd)
                Fb2Archive(bytes, pfdToClose = pfd).also { ownsPfd = false }
            } finally {
                if (ownsPfd) runCatching { pfd.close() }
            }
        }

        fun open(context: Context, fileUri: String): Fb2Archive {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            if (sandboxFile != null) return open(sandboxFile)
            val pfd = BookStorageHelper.openFileDescriptor(context, fileUri)
            return open(pfd)
        }

        internal fun openBytes(bytes: ByteArray): Fb2Archive {
            if (isZipMagic(bytes)) return Fb2Archive(extractFb2FromZipBytes(bytes))
            return Fb2Archive(bytes)
        }

        private fun readContainerFromPfd(pfd: ParcelFileDescriptor): ByteArray {
            val bytes = FileInputStream(pfd.fileDescriptor).use { input ->
                readBounded(input, MAX_CONTAINER_BYTES, "FB2 container")
            }
            if (isZipMagic(bytes)) return extractFb2FromZipBytes(bytes)
            return bytes
        }

        private fun readHeader(file: File): ByteArray {
            val buf = ByteArray(4)
            val read = FileInputStream(file).use { it.read(buf) }
            return if (read > 0) buf.copyOf(read) else ByteArray(0)
        }

        private fun isZipMagic(header: ByteArray): Boolean =
            header.size >= 4 &&
                header[0] == 0x50.toByte() &&
                header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()

        private fun readBoundedFile(file: File): ByteArray =
            FileInputStream(file).use { readBounded(it, MAX_CONTAINER_BYTES, file.name) }

        private fun readBounded(input: InputStream, maxBytes: Long, label: String): ByteArray {
            val out = ByteArrayOutputStream(minOf(maxBytes, 1024L * 1024L).toInt().coerceAtLeast(1))
            val buffer = ByteArray(BUNDLE_CHUNK)
            var total = 0L
            var read = input.read(buffer)
            while (read > 0) {
                total += read
                if (total > maxBytes) throw IOException("$label exceeds maximum size ($maxBytes bytes)")
                out.write(buffer, 0, read)
                read = input.read(buffer)
            }
            return out.toByteArray()
        }

        private fun readFb2FromZipFile(file: File): ByteArray {
            val zip = CommonsZipFile.builder()
                .setFile(file)
                .setIgnoreLocalFileHeader(true)
                .get()
            return zip.use { extractFb2FromZip(it) }
        }

        private data class ZipCandidate(
            val name: String,
            val bytes: ByteArray,
            val isFb2Xml: Boolean
        )

        private fun extractFb2FromZipBytes(bytes: ByteArray): ByteArray {
            val candidates = LinkedHashMap<String, ZipCandidate>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    processZipStreamEntry(zis, entry, candidates)
                    entry = zis.nextEntry
                }
            }
            return selectZipCandidate(candidates.values)
        }

        private fun processZipStreamEntry(
            zis: ZipInputStream,
            entry: java.util.zip.ZipEntry,
            candidates: MutableMap<String, ZipCandidate>
        ) {
            val name = entry.name.replace('\\', '/')
            if (entry.isDirectory || isNoiseEntry(name)) {
                zis.closeEntry()
                return
            }
            val isFb2Name = name.endsWith(".fb2", ignoreCase = true)
            val likelyText = isLikelyTextEntry(name)
            if (!isFb2Name && !likelyText) return
            val head = ByteArray(1024)
            val headLen = readUpTo(zis, head, 1024)
            val isFb2Xml = containsFb2Marker(head, headLen)
            if (isFb2Name || isFb2Xml) {
                val data = readZipStreamBounded(zis, head, headLen, MAX_CONTAINER_BYTES)
                candidates[name] = ZipCandidate(name, data, isFb2Xml || isFb2Name)
            } else if (candidates.isEmpty()) {
                val data = readZipStreamBounded(zis, head, headLen, MAX_ZIP_CANDIDATE_BYTES)
                candidates[name] = ZipCandidate(name, data, false)
            }
        }

        private fun readUpTo(input: InputStream, buffer: ByteArray, maxLen: Int): Int {
            var total = 0
            var read = input.read(buffer, total, maxLen - total)
            while (total < maxLen && read > 0) {
                total += read
                if (total < maxLen) read = input.read(buffer, total, maxLen - total)
            }
            return total
        }

        private fun readZipStreamBounded(
            zis: ZipInputStream,
            head: ByteArray,
            headLen: Int,
            maxBytes: Long
        ): ByteArray {
            val out = ByteArrayOutputStream(headLen.coerceAtLeast(1))
            out.write(head, 0, headLen)
            var total = headLen.toLong()
            val buffer = ByteArray(BUNDLE_CHUNK)
            var read = zis.read(buffer)
            while (read > 0) {
                total += read
                if (total > maxBytes) throw IOException("FB2 entry exceeds maximum size ($maxBytes bytes)")
                out.write(buffer, 0, read)
                read = zis.read(buffer)
            }
            return out.toByteArray()
        }

        private fun containsFb2Marker(bytes: ByteArray, length: Int): Boolean {
            if (length < 16) return false
            val probe = String(bytes, 0, minOf(length, 1024), Charsets.ISO_8859_1)
            return probe.contains("<FictionBook", ignoreCase = true)
        }

        private fun selectZipCandidate(candidates: Collection<ZipCandidate>): ByteArray {
            if (candidates.isEmpty()) throw IOException("FB2 zip container has no usable entries")
            return candidates.maxWithOrNull(
                compareBy<ZipCandidate> { it.isFb2Xml }.thenBy { it.name.endsWith(".fb2", true) }.thenBy { it.bytes.size }
            )!!.bytes
        }

        private fun extractFb2FromZip(zip: CommonsZipFile): ByteArray {
            val entries = collectZipEntries(zip)
            if (entries.isEmpty()) throw IOException("FB2 zip container has no usable entries")
            findFb2ByMarker(zip, entries)?.let { return it }
            findLargestZipEntry(zip, entries)?.let { return it }
            return readLargestFallbackZipEntry(zip, entries)
        }

        private fun collectZipEntries(zip: CommonsZipFile): List<Pair<String, Long>> {
            val entries = ArrayList<Pair<String, Long>>()
            val enumeration = zip.entries
            while (enumeration.hasMoreElements()) {
                val entry = enumeration.nextElement()
                if (!entry.isDirectory) {
                    val name = entry.name.replace('\\', '/')
                    if (!isNoiseEntry(name)) entries.add(name to entry.size.coerceAtLeast(0L))
                }
            }
            return entries
        }

        private fun findFb2ByMarker(zip: CommonsZipFile, entries: List<Pair<String, Long>>): ByteArray? {
            val ordered = entries.filter { (name, _) -> name.endsWith(".fb2", ignoreCase = true) } +
                entries.filter { (name, _) -> isLikelyTextEntry(name) && !name.endsWith(".fb2", true) }
                    .sortedByDescending { it.second }
            for ((name, _) in ordered) {
                val bytes = readZipEntryBytes(zip, name, MAX_ZIP_CANDIDATE_BYTES)
                if (bytes != null && probeFb2Xml(bytes)) return bytes
            }
            return null
        }

        private fun findLargestZipEntry(zip: CommonsZipFile, entries: List<Pair<String, Long>>): ByteArray? {
            val largest = entries.filter { (name, _) -> isLikelyTextEntry(name) }.maxByOrNull { it.second } ?: return null
            return readZipEntryBytes(zip, largest.first, MAX_CONTAINER_BYTES)
        }

        private fun readLargestFallbackZipEntry(zip: CommonsZipFile, entries: List<Pair<String, Long>>): ByteArray {
            val largest = entries.maxByOrNull { it.second }
                ?: throw IOException("FB2 zip container has no usable entries")
            return readZipEntryBytes(zip, largest.first, MAX_CONTAINER_BYTES)
                ?: throw IOException("FB2 zip entry missing: ${largest.first}")
        }

        private fun readZipEntryBytes(zip: CommonsZipFile, name: String, maxBytes: Long): ByteArray? {
            val entry = zip.getEntry(name) ?: return null
            return zip.getInputStream(entry).use { readBounded(it, maxBytes, name) }
        }

        private fun probeFb2Xml(data: ByteArray): Boolean {
            if (data.size < 16) return false
            val probe = String(data, 0, minOf(data.size, 1024), Charsets.ISO_8859_1)
            return probe.contains("<FictionBook", ignoreCase = true)
        }

        private fun isLikelyTextEntry(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in MEDIA_EXTENSIONS) return false
            return ext != "zip"
        }

        private fun isNoiseEntry(name: String): Boolean {
            if (name.contains("__MACOSX", ignoreCase = true)) return true
            val fileName = name.substringAfterLast('/')
            return fileName.startsWith("._") ||
                fileName.startsWith(".") ||
                fileName.equals("Thumbs.db", ignoreCase = true) ||
                fileName.equals("desktop.ini", ignoreCase = true)
        }

        private fun deriveBookUuid(metadata: Fb2Metadata, bytes: ByteArray): String {
            val seed = "fb2:${metadata.title}|${metadata.author.orEmpty()}|${bytes.size}"
            return UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString()
        }
    }
}
