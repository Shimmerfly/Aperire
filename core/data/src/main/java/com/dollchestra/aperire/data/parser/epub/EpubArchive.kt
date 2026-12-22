package com.dollchestra.aperire.data.parser.epub

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.AbstractBookArchive
import com.dollchestra.aperire.data.parser.LegacyCharsetSniffer
import com.dollchestra.aperire.data.parser.hasUtf8Bom
import com.dollchestra.aperire.data.parser.isValidUtf8
import com.dollchestra.aperire.data.parser.trimIncompleteUtf8TrailingBytes
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.domain.reader.ReaderPathMath.normalizePath
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.text.Normalizer
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

class EpubEncodingException(
    val entryPath: String,
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

/**
 * EPUB 压缩包只读虚拟文件系统容器。
 *
 * [zipLock] 串行化底层 ZipFile 解压，[cacheLock] 保护非线程安全的 LRU 缓存；条目索引表构造后不可变，支持无锁并发查询。
 */
class EpubArchive private constructor(
    private val zipFile: CommonsZipFile,
    private val pfdToClose: ParcelFileDescriptor? = null
) : AbstractBookArchive() {

    @Volatile
    private var isClosed = false

    private val zipLock = Any()
    private val cacheLock = Any()
    private val smallResourceCache = object : LruCache<String, ByteArray>(DEFAULT_ARCHIVE_CACHE_BYTES) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    private class ArchiveEntry(val path: String, val entry: ZipArchiveEntry)

    private enum class FontObfuscationAlgorithm { IDPF, ADOBE }

    private class EncryptionManifest(
        val obfuscatedFonts: Map<String, FontObfuscationAlgorithm>,
        val drmEntries: Set<String>
    )

    private val entryIndex: Map<String, ArchiveEntry>
    private val orderedEntryPaths: List<String>
    private val hasEncryptionXml: Boolean

    @Volatile
    private var cachedEncryptionManifest: EncryptionManifest? = null
    private val encryptionLock = Any()

    @Volatile
    private var cachedUniqueIdentifierRaw: String? = null
    @Volatile
    private var uniqueIdentifierResolved = false

    init {
        val map = LinkedHashMap<String, ArchiveEntry>()
        val uniquePaths = ArrayList<String>()
        val enumeration = zipFile.entries
        while (enumeration.hasMoreElements()) {
            val ze = enumeration.nextElement()
            if (ze.isDirectory) continue
            val normalized = normalizePath(ze.name)
            if (!isSystemNoiseEntry(normalized)) {
                if (uniquePaths.size >= MAX_ARCHIVE_ENTRIES) {
                    throw IOException("EPUB archive exceeds maximum entry count ($MAX_ARCHIVE_ENTRIES)")
                }
                val primaryEntry = ArchiveEntry(normalized, ze)
                val primaryKey = toIndexKey(normalized)
                if (map.putIfAbsent(primaryKey, primaryEntry) == null) {
                    uniquePaths.add(normalized)
                }

                // 兼容 Windows / 日文工具未置 UTF-8 标志位（EFS）打包的 GBK / Shift-JIS 路径名
                val rawName = ze.rawName
                if (rawName != null && !ze.generalPurposeBit.usesUTF8ForNames() && hasNonAsciiByte(rawName)) {
                    registerLegacyZipNameAliases(map, ze, rawName)
                }
            }
        }
        entryIndex = map
        orderedEntryPaths = uniquePaths
        hasEncryptionXml = map.containsKey(ENCRYPTION_XML_KEY)
    }

    override fun trimCache(maxBytes: Int) {
        synchronized(cacheLock) {
            if (maxBytes <= 0) {
                smallResourceCache.evictAll()
            } else {
                smallResourceCache.trimToSize(maxBytes)
            }
        }
    }

    fun hasUnsupportedDrm(): Boolean {
        checkNotClosed()
        return hasEncryptionXml && resolveEncryptionManifest().drmEntries.isNotEmpty()
    }

    internal fun setPublicationUniqueIdentifier(rawIdentifier: String?) {
        if (!rawIdentifier.isNullOrBlank()) {
            cachedUniqueIdentifierRaw = rawIdentifier.trim()
            uniqueIdentifierResolved = true
        }
    }

    fun listEntries(): List<String> {
        checkNotClosed()
        return orderedEntryPaths
    }

    override fun hasEntry(path: String): Boolean {
        checkNotClosed()
        return entryIndex.containsKey(entryKey(path))
    }

    fun resolveEntryPath(path: String): String? {
        checkNotClosed()
        return entryIndex[entryKey(path)]?.path
    }

    fun findFirstEntry(predicate: (String) -> Boolean): String? {
        checkNotClosed()
        return orderedEntryPaths.firstOrNull(predicate)
    }

    fun getEntrySize(path: String): Long {
        checkNotClosed()
        return entryIndex[entryKey(path)]?.entry?.size?.coerceAtLeast(0L) ?: 0L
    }

    override fun <T> useEntryStream(path: String, block: (InputStream) -> T): T? {
        checkNotClosed()
        val key = entryKey(path)
        synchronized(cacheLock) { smallResourceCache.get(key) }?.let { cached ->
            return ByteArrayInputStream(cached).use(block)
        }
        if (resolveObfuscationAlgorithm(key) != null) {
            if (!entryIndex.containsKey(key)) return null
            return ByteArrayInputStream(readBytes(path)).use(block)
        }
        return synchronized(zipLock) {
            checkNotClosed()
            synchronized(cacheLock) { smallResourceCache.get(key) }?.let { doubleCheck ->
                return ByteArrayInputStream(doubleCheck).use(block)
            }
            val entry = entryIndex[key] ?: return null
            BoundedArchiveInputStream(zipFile.getInputStream(entry.entry), MAX_READABLE_ENTRY_SIZE).use(block)
        }
    }

    override fun readBytes(path: String): ByteArray = readBytesInternal(path, allowCache = shouldCacheStaticEntry(path))

    private fun readBytesInternal(path: String, allowCache: Boolean): ByteArray {
        checkNotClosed()
        val key = entryKey(path)
        synchronized(cacheLock) { smallResourceCache.get(key) }?.let { return it }

        val entry = entryIndex[key] ?: error("Entry '$path' not found in EPUB archive")
        val uncompressedSize = entry.entry.size
        if (uncompressedSize > MAX_READABLE_ENTRY_SIZE) {
            error("Entry '$path' is too large to read into memory ($uncompressedSize bytes, limit $MAX_READABLE_ENTRY_SIZE)")
        }

        val obfuscation = resolveObfuscationAlgorithm(key)
        if (obfuscation != null) {
            resolveUniqueIdentifierRaw()
        }

        val rawDecompressed = synchronized(zipLock) {
            checkNotClosed()
            synchronized(cacheLock) { smallResourceCache.get(key) }?.let { return it }
            decompressEntryLocked(entry.entry, path, uncompressedSize)
        }
        val decompressed = if (obfuscation != null) {
            deobfuscateFontBytes(rawDecompressed, obfuscation)
        } else {
            rawDecompressed
        }
        if (allowCache && decompressed.size <= MAX_ENTRY_CACHE_SIZE) {
            synchronized(cacheLock) { smallResourceCache.put(key, decompressed) }
        }
        return decompressed
    }

    override fun readBytesOrNull(path: String): ByteArray? {
        checkNotClosed()
        val key = entryKey(path)
        if (!entryIndex.containsKey(key)) return null
        return readBytes(path)
    }

    override fun readText(path: String, charset: Charset): String {
        val raw = readBytesInternal(path, allowCache = shouldCacheStaticEntry(path))
        return decodeBytes(path, raw, charset, trimTrailing = false, lenient = false)
    }

    override fun readTextLenient(path: String, charset: Charset): String {
        val raw = readBytesInternal(path, allowCache = shouldCacheStaticEntry(path))
        return decodeBytes(path, raw, charset, trimTrailing = false, lenient = true)
    }

    override fun readTextOrNull(path: String, charset: Charset): String? {
        checkNotClosed()
        val key = entryKey(path)
        if (!entryIndex.containsKey(key)) return null
        return runCatching { readText(path, charset) }.getOrNull()
    }

    override fun readTextPrefix(path: String, maxBytes: Int): String {
        checkNotClosed()
        val key = entryKey(path)
        val cached = synchronized(cacheLock) { smallResourceCache.get(key) }
        val raw = if (cached != null) {
            val limit = minOf(maxBytes, cached.size)
            if (limit == cached.size) cached else cached.copyOf(limit)
        } else {
            val entry = entryIndex[key] ?: error("Entry '$path' not found in EPUB archive")
            val limit = minOf(maxBytes.toLong(), entry.entry.size.takeIf { it > 0 } ?: maxBytes.toLong()).toInt()
            synchronized(zipLock) {
                checkNotClosed()
                val doubleCheck = synchronized(cacheLock) { smallResourceCache.get(key) }
                if (doubleCheck != null) {
                    val doubleLimit = minOf(maxBytes, doubleCheck.size)
                    if (doubleLimit == doubleCheck.size) doubleCheck else doubleCheck.copyOf(doubleLimit)
                } else {
                    zipFile.getInputStream(entry.entry).use { input ->
                        val buffer = ByteArray(limit)
                        var offset = 0
                        while (offset < limit) {
                            val read = input.read(buffer, offset, limit - offset)
                            if (read == -1) break
                            offset += read
                        }
                        if (offset < limit) buffer.copyOf(offset) else buffer
                    }
                }
            }
        }
        return decodeBytes(path, raw, Charsets.UTF_8, trimTrailing = true, lenient = false)
    }

    override fun splitHref(href: String): Pair<String, String?> {
        checkNotClosed()
        if (href.isEmpty()) return Pair("", null)
        val pathWithoutPipe = href.substringBefore('|')
        val normBase = normalizePath(pathWithoutPipe)
        if (entryIndex.containsKey(toIndexKey(normBase))) {
            return Pair(normBase, null)
        }
        var candidate = pathWithoutPipe
        while (candidate.contains('#')) {
            val filePart = candidate.substringBeforeLast('#')
            val anchorPart = pathWithoutPipe.substring(filePart.length + 1)
            val normFile = normalizePath(filePart)
            if (entryIndex.containsKey(toIndexKey(normFile))) {
                return Pair(normFile, anchorPart.takeIf { it.isNotEmpty() })
            }
            candidate = filePart
        }
        return if (pathWithoutPipe.contains('#')) {
            val filePart = normalizePath(pathWithoutPipe.substringBeforeLast('#'))
            val anchorPart = pathWithoutPipe.substringAfterLast('#').takeIf { it.isNotEmpty() }
            Pair(filePart, anchorPart)
        } else {
            Pair(normBase, null)
        }
    }

    override fun close() {
        synchronized(zipLock) {
            if (isClosed) return
            isClosed = true
        }
        synchronized(cacheLock) {
            smallResourceCache.evictAll()
        }
        var firstException: Throwable? = null
        try {
            synchronized(zipLock) { zipFile.close() }
        } catch (t: Throwable) {
            firstException = t
        }
        try {
            pfdToClose?.close()
        } catch (t: Throwable) {
            if (firstException == null) firstException = t else firstException.addSuppressed(t)
        }
        firstException?.let { throw it }
    }

    private fun checkNotClosed() {
        check(!isClosed) { "EpubArchive is closed" }
    }

    private fun entryKey(path: String): String = toIndexKey(normalizePath(path))

    private fun decompressEntryLocked(entry: ZipArchiveEntry, path: String, declaredSize: Long): ByteArray {
        zipFile.getInputStream(entry).use { inputStream ->
            // 已知精确尺寸且在合理上限内时直读目标数组，消除 ByteArrayOutputStream.toByteArray() 二次整块拷贝
            if (declaredSize in 1L..MAX_DIRECT_DECOMPRESS_ALLOC.toLong()) {
                val exactSize = declaredSize.toInt()
                val direct = ByteArray(exactSize)
                var offset = 0
                while (offset < exactSize) {
                    val read = inputStream.read(direct, offset, exactSize - offset)
                    if (read == -1) return direct.copyOf(offset)
                    offset += read
                }
                val extra = inputStream.read()
                if (extra == -1) return direct
                val out = ByteArrayOutputStream(minOf(exactSize * 2, MAX_INITIAL_DECOMPRESS_ALLOC))
                out.write(direct)
                out.write(extra)
                return readRemainingBounded(inputStream, out, exactSize.toLong() + 1L, path)
            }

            val initialCap = if (declaredSize in 1L..MAX_READABLE_ENTRY_SIZE) {
                minOf(declaredSize.toInt(), MAX_INITIAL_DECOMPRESS_ALLOC)
            } else {
                DECOMPRESS_BUFFER_SIZE
            }
            return readRemainingBounded(inputStream, ByteArrayOutputStream(initialCap), 0L, path)
        }
    }

    private fun readRemainingBounded(
        inputStream: InputStream,
        out: ByteArrayOutputStream,
        initialRead: Long,
        path: String
    ): ByteArray {
        val buffer = ByteArray(DECOMPRESS_BUFFER_SIZE)
        var totalRead = initialRead
        var bytesRead: Int
        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            totalRead += bytesRead
            if (totalRead > MAX_READABLE_ENTRY_SIZE) {
                error("Entry '$path' is too large to read into memory (limit $MAX_READABLE_ENTRY_SIZE)")
            }
            out.write(buffer, 0, bytesRead)
        }
        return out.toByteArray()
    }

    private fun decodeBytes(
        path: String,
        raw: ByteArray,
        charset: Charset,
        trimTrailing: Boolean,
        lenient: Boolean
    ): String {
        if (raw.isEmpty()) return ""
        if (charset != Charsets.UTF_8) {
            return decodeExplicitCharset(path, raw, charset, lenient)
        }

        val utf8Len = if (trimTrailing) trimIncompleteUtf8TrailingBytes(raw) else raw.size
        if (isValidUtf8(raw, 0, utf8Len)) {
            val start = if (hasUtf8Bom(raw, 0, utf8Len)) 3 else 0
            return String(raw, start, utf8Len - start, Charsets.UTF_8)
        }
        return decodeNonUtf8Fallback(path, raw, trimTrailing, lenient)
    }

    private fun decodeExplicitCharset(
        path: String,
        raw: ByteArray,
        charset: Charset,
        lenient: Boolean
    ): String = try {
        decodeStrict(raw, charset)
    } catch (e: CharacterCodingException) {
        if (lenient) decodeLenient(raw, charset)
        else throw EpubEncodingException(path, "Failed to decode entry '$path' with charset $charset", e)
    }

    private fun decodeNonUtf8Fallback(
        path: String,
        raw: ByteArray,
        trimTrailing: Boolean,
        lenient: Boolean
    ): String {
        val bom = detectBom(raw)
        if (bom != null && raw.size > bom.length) {
            tryDecodeStrict(raw, bom.charset, bom.length, raw.size - bom.length, trimTrailing)?.let { return it }
        }

        val declared = detectEncoding(raw)
        val sniffed = LegacyCharsetSniffer.detect(
            bytes = raw,
            trimTrailing = trimTrailing,
            requireFullStrictDecode = true
        )
        tryDecodeCandidateCharsets(raw, bom?.charset, declared, sniffed, trimTrailing)?.let { return it }

        if (lenient) {
            val fallbackCharset = bom?.charset ?: declared ?: sniffed ?: Charsets.UTF_8
            val offset = if (bom != null && fallbackCharset == bom.charset) bom.length else 0
            return decodeLenient(raw, fallbackCharset, offset)
        }

        throw EpubEncodingException(path, "Failed to decode entry '$path' using strict charset waterfall")
    }

    private fun tryDecodeCandidateCharsets(
        raw: ByteArray,
        bomCharset: Charset?,
        declared: Charset?,
        sniffed: Charset?,
        trimTrailing: Boolean
    ): String? {
        val fallbacks = if (trimTrailing) PREFIX_FALLBACK_CHARSETS else FULL_FALLBACK_CHARSETS
        val ordered = LinkedHashSet<Charset>(fallbacks.size + 2)
        if (declared != null && declared != Charsets.UTF_8 && declared != bomCharset) ordered.add(declared)
        if (sniffed != null && sniffed != Charsets.UTF_8 && sniffed != bomCharset) ordered.add(sniffed)
        for (fallback in fallbacks) {
            if (fallback != bomCharset) ordered.add(fallback)
        }
        for (candidate in ordered) {
            tryDecodeStrict(raw, candidate, 0, raw.size, trimTrailing)?.let { return it }
        }
        return null
    }

    private fun tryDecodeStrict(
        raw: ByteArray,
        charset: Charset,
        offset: Int,
        length: Int,
        trimTrailing: Boolean
    ): String? {
        if (length <= 0) return ""
        val maxTrim = if (trimTrailing) minOf(3, length - 1) else 0
        for (trim in 0..maxTrim) {
            try {
                return decodeStrict(raw, charset, offset, length - trim)
            } catch (_: CharacterCodingException) {
            }
        }
        return null
    }

    private fun resolveObfuscationAlgorithm(entryKey: String): FontObfuscationAlgorithm? {
        if (!hasEncryptionXml || entryKey == ENCRYPTION_XML_KEY) return null
        return resolveEncryptionManifest().obfuscatedFonts[entryKey]
    }

    private fun resolveEncryptionManifest(): EncryptionManifest {
        cachedEncryptionManifest?.let { return it }
        return synchronized(encryptionLock) {
            cachedEncryptionManifest?.let { return@synchronized it }
            parseEncryptionManifestLocked().also { cachedEncryptionManifest = it }
        }
    }

    private fun registerLegacyZipNameAliases(
        map: MutableMap<String, ArchiveEntry>,
        ze: ZipArchiveEntry,
        rawName: ByteArray
    ) {
        for (legacyCharset in LEGACY_ZIP_NAME_CHARSETS) {
            val decodedName = runCatching { decodeStrict(rawName, legacyCharset) }.getOrNull() ?: continue
            val altNorm = normalizePath(decodedName)
            if (altNorm.isNotEmpty() && !isSystemNoiseEntry(altNorm)) {
                map.putIfAbsent(toIndexKey(altNorm), ArchiveEntry(altNorm, ze))
            }
        }
    }

    private fun parseEncryptionManifestLocked(): EncryptionManifest {
        if (!hasEncryptionXml) return EncryptionManifest(emptyMap(), emptySet())
        val xml = runCatching { readRawTextUnobfuscated(ENCRYPTION_XML_KEY) }.getOrNull()
            ?: return EncryptionManifest(emptyMap(), emptySet())
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val obfuscatedFonts = HashMap<String, FontObfuscationAlgorithm>()
        val drmEntries = HashSet<String>()

        for (encData in doc.select("*|EncryptedData")) {
            val algorithm = encData.selectFirst("*|EncryptionMethod")?.attr("Algorithm")?.trim().orEmpty()
            val cipherUri = encData.selectFirst("*|CipherReference")?.attr("URI")?.trim().orEmpty()
            val targetKey = resolveEncryptedEntryKey(cipherUri) ?: continue
            when {
                algorithm.equals(IDPF_OBFUSCATION_URI, ignoreCase = true) ->
                    obfuscatedFonts[targetKey] = FontObfuscationAlgorithm.IDPF
                algorithm.equals(ADOBE_OBFUSCATION_URI, ignoreCase = true) ->
                    obfuscatedFonts[targetKey] = FontObfuscationAlgorithm.ADOBE
                else -> drmEntries.add(targetKey)
            }
        }
        return EncryptionManifest(obfuscatedFonts, drmEntries)
    }

    private fun resolveEncryptedEntryKey(cipherUri: String): String? {
        if (cipherUri.isEmpty()) return null
        val decodedPath = ReaderPathMath.safeDecodeUrl(cipherUri.replace('\\', '/').removePrefix("/"))
        val targetKey = entryKey(decodedPath)
        return targetKey.takeIf { entryIndex.containsKey(it) }
    }

    private fun readRawTextUnobfuscated(key: String): String {
        val entry = entryIndex[key] ?: return ""
        val raw = synchronized(zipLock) {
            checkNotClosed()
            zipFile.getInputStream(entry.entry).use { it.readBytes() }
        }
        return decodeLenient(raw, Charsets.UTF_8)
    }

    private fun resolveUniqueIdentifierRaw(): String? {
        if (uniqueIdentifierResolved) return cachedUniqueIdentifierRaw
        val opfPath = EpubMetadataParser.locateOpfPathOrNull(this)
        val rawId = opfPath?.let { path ->
            runCatching {
                val opfXml = readRawTextUnobfuscated(entryKey(path))
                val doc = Jsoup.parse(opfXml, "", Parser.xmlParser())
                val uniqueRef = doc.selectFirst("*|package")?.attr("unique-identifier")?.trim()
                val identifiers = doc.select("*|metadata > *|identifier, *|identifier")
                val matched = if (!uniqueRef.isNullOrEmpty()) {
                    identifiers.firstOrNull { it.attr("id").equals(uniqueRef, ignoreCase = true) }
                } else null
                (matched ?: identifiers.firstOrNull())?.text()?.trim()?.ifEmpty { null }
            }.getOrNull()
        }
        cachedUniqueIdentifierRaw = rawId
        uniqueIdentifierResolved = true
        return rawId
    }

    private fun deobfuscateFontBytes(raw: ByteArray, algorithm: FontObfuscationAlgorithm): ByteArray {
        val uniqueId = resolveUniqueIdentifierRaw() ?: return raw
        val key: ByteArray
        val maxBytes: Int
        when (algorithm) {
            FontObfuscationAlgorithm.IDPF -> {
                // IDPF 规范强制要求对去空白的 unique-identifier 取 SHA-1 生成 20 字节 XOR 密钥
                val stripped = WHITESPACE_STRIP_REGEX.replace(uniqueId, "")
                key = MessageDigest.getInstance("SHA-1").digest(stripped.toByteArray(Charsets.UTF_8))
                maxBytes = IDPF_OBFUSCATION_BYTES
            }
            FontObfuscationAlgorithm.ADOBE -> {
                val hex = HEX_STRIP_REGEX.replace(uniqueId, "")
                if (hex.length < 32) return raw
                key = ByteArray(16) { idx -> hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte() }
                maxBytes = ADOBE_OBFUSCATION_BYTES
            }
        }
        if (key.isEmpty()) return raw
        val out = raw.copyOf()
        val limit = minOf(out.size, maxBytes)
        for (i in 0 until limit) {
            out[i] = (out[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        return out
    }

    private class BoundedArchiveInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
    ) : InputStream() {
        private var totalRead = 0L

        override fun read(): Int {
            val b = delegate.read()
            if (b != -1 && ++totalRead > maxBytes) {
                throw IOException("EPUB archive entry exceeds maximum readable size ($maxBytes bytes)")
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = delegate.read(b, off, len)
            if (read > 0) {
                totalRead += read
                if (totalRead > maxBytes) {
                    throw IOException("EPUB archive entry exceeds maximum readable size ($maxBytes bytes)")
                }
            }
            return read
        }

        override fun close() = delegate.close()
    }

    private data class BomInfo(val charset: Charset, val length: Int)

    companion object {
        private const val MAX_ENTRY_CACHE_SIZE = 4 * 1024 * 1024
        private const val DEFAULT_ARCHIVE_CACHE_BYTES = 16 * 1024 * 1024
        private const val MAX_READABLE_ENTRY_SIZE = 50L * 1024 * 1024
        private const val MAX_ARCHIVE_ENTRIES = 20_000
        private const val MAX_DIRECT_DECOMPRESS_ALLOC = 4 * 1024 * 1024
        private const val MAX_INITIAL_DECOMPRESS_ALLOC = 256 * 1024
        private const val DECOMPRESS_BUFFER_SIZE = 32 * 1024

        private fun shouldCacheStaticEntry(path: String): Boolean {
            val ext = path.substringAfterLast('.', "").lowercase()
            return ext != "xhtml" && ext != "html" && ext != "htm"
        }

        private const val ENCRYPTION_XML_KEY = "meta-inf/encryption.xml"
        private const val IDPF_OBFUSCATION_URI = "http://www.idpf.org/2008/embedding"
        private const val ADOBE_OBFUSCATION_URI = "http://ns.adobe.com/pdf/enc#RC"
        private const val IDPF_OBFUSCATION_BYTES = 1040
        private const val ADOBE_OBFUSCATION_BYTES = 1024

        private val XML_ENCODING_REGEX = Regex("""<\?xml[^>]+encoding=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val HTML_META_CHARSET_REGEX = Regex("""<meta[^>]+charset=["']?([^"'>\s/]+)""", RegexOption.IGNORE_CASE)
        private val HTML_META_CONTENT_TYPE_REGEX = Regex("""<meta[^>]+content=["'][^"']*charset=([^"';\s]+)""", RegexOption.IGNORE_CASE)
        private val HEX_STRIP_REGEX = Regex("""[^0-9a-fA-F]""")
        private val WHITESPACE_STRIP_REGEX = Regex("""\s+""")

        private val PREFIX_FALLBACK_CHARSETS: List<Charset> by lazy {
            listOf(LegacyCharsetSniffer.CHARSET_GB18030, LegacyCharsetSniffer.CHARSET_SHIFT_JIS)
        }
        private val FULL_FALLBACK_CHARSETS: List<Charset> by lazy {
            listOfNotNull(
                LegacyCharsetSniffer.CHARSET_GB18030,
                LegacyCharsetSniffer.CHARSET_SHIFT_JIS,
                runCatching { Charset.forName("Big5") }.getOrNull(),
                runCatching { Charset.forName("EUC-JP") }.getOrNull(),
                runCatching { Charset.forName("EUC-KR") }.getOrNull()
            )
        }
        private val LEGACY_ZIP_NAME_CHARSETS: List<Charset> by lazy {
            listOf(LegacyCharsetSniffer.CHARSET_GB18030, LegacyCharsetSniffer.CHARSET_SHIFT_JIS)
        }

        fun open(file: File): EpubArchive {
            val zipFile = CommonsZipFile.builder()
                .setFile(file)
                .setIgnoreLocalFileHeader(true)
                .get()
            return try {
                EpubArchive(zipFile = zipFile)
            } catch (t: Throwable) {
                try { zipFile.close() } catch (_: Throwable) {}
                throw t
            }
        }

        fun open(pfd: ParcelFileDescriptor): EpubArchive {
            var zipFile: CommonsZipFile? = null
            return try {
                val channel = FileInputStream(pfd.fileDescriptor).channel
                zipFile = CommonsZipFile.builder()
                    .setSeekableByteChannel(channel)
                    .setIgnoreLocalFileHeader(true)
                    .get()
                EpubArchive(zipFile = zipFile, pfdToClose = pfd)
            } catch (t: Throwable) {
                try { zipFile?.close() } catch (_: Throwable) {}
                try { pfd.close() } catch (_: Throwable) {}
                throw t
            }
        }

        fun open(context: Context, fileUri: String): EpubArchive {
            val sandboxFile = BookStorageHelper.getSandboxFileOrNull(context, fileUri)
            return if (sandboxFile != null) {
                open(sandboxFile)
            } else {
                open(BookStorageHelper.openFileDescriptor(context, fileUri))
            }
        }

        private fun isSystemNoiseEntry(normalized: String): Boolean {
            val fileName = normalized.substringAfterLast('/')
            return normalized.contains("__MACOSX", ignoreCase = true) ||
                fileName.startsWith("._") ||
                fileName.startsWith(".DS_Store", ignoreCase = true) ||
                fileName.equals("Thumbs.db", ignoreCase = true) ||
                fileName.equals("desktop.ini", ignoreCase = true)
        }

        private fun hasNonAsciiByte(bytes: ByteArray): Boolean {
            for (b in bytes) {
                if ((b.toInt() and 0x80) != 0) return true
            }
            return false
        }

        private fun toIndexKey(normalizedPath: String): String {
            var hasNonAscii = false
            for (i in normalizedPath.indices) {
                if (normalizedPath[i].code >= 0x80) {
                    hasNonAscii = true
                    break
                }
            }
            val nfc = if (hasNonAscii) Normalizer.normalize(normalizedPath, Normalizer.Form.NFC) else normalizedPath
            return nfc.lowercase()
        }

        private fun hasPrefix4(bytes: ByteArray, b0: Int, b1: Int, b2: Int, b3: Int): Boolean =
            bytes.size >= 4 &&
                (bytes[0].toInt() and 0xFF) == b0 &&
                (bytes[1].toInt() and 0xFF) == b1 &&
                (bytes[2].toInt() and 0xFF) == b2 &&
                (bytes[3].toInt() and 0xFF) == b3

        private fun detectBom(bytes: ByteArray): BomInfo? {
            if (hasPrefix4(bytes, 0x00, 0x00, 0xFE, 0xFF)) {
                return runCatching { BomInfo(Charset.forName("UTF-32BE"), 4) }.getOrNull()
            }
            if (hasPrefix4(bytes, 0xFF, 0xFE, 0x00, 0x00)) {
                return runCatching { BomInfo(Charset.forName("UTF-32LE"), 4) }.getOrNull()
            }
            if (hasUtf8Bom(bytes)) return BomInfo(Charsets.UTF_8, 3)
            if (bytes.size >= 2) {
                if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) return BomInfo(Charsets.UTF_16BE, 2)
                if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) return BomInfo(Charsets.UTF_16LE, 2)
            }
            return null
        }

        private fun decodeStrict(
            raw: ByteArray,
            charset: Charset,
            offset: Int = 0,
            length: Int = raw.size - offset
        ): String {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return decoder.decode(ByteBuffer.wrap(raw, offset, length)).toString()
        }

        private fun decodeLenient(
            raw: ByteArray,
            charset: Charset,
            offset: Int = 0,
            length: Int = raw.size - offset
        ): String {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
            val decoded = decoder.decode(ByteBuffer.wrap(raw, offset, length)).toString()
            return if (decoded.startsWith('\uFEFF')) decoded.substring(1) else decoded
        }

        private fun detectEncoding(bytes: ByteArray): Charset? {
            val sampleLen = minOf(bytes.size, 1024)
            if (sampleLen < 10) return null
            val header = String(bytes, 0, sampleLen, Charsets.ISO_8859_1)
            val match = XML_ENCODING_REGEX.find(header)
                ?: HTML_META_CHARSET_REGEX.find(header)
                ?: HTML_META_CONTENT_TYPE_REGEX.find(header)
                ?: return null
            return runCatching { Charset.forName(match.groupValues[1].trim()) }.getOrNull()
        }
    }
}
