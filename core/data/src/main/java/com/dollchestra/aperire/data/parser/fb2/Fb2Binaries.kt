package com.dollchestra.aperire.data.parser.fb2

import java.util.Base64
import java.util.Locale

internal data class Fb2BinaryRef(
    val id: String,
    val contentType: String,
    val source: Fb2Node
)

internal data class Fb2BinaryIndex(
    val refsById: Map<String, Fb2BinaryRef>,
    val pathByOriginalId: Map<String, String>
)

internal object Fb2Binaries {

    private const val MAX_BINARY_DECODED_BYTES = 24 * 1024 * 1024
    private const val DEFAULT_IMAGE_EXTENSION = "bin"

    private val SAFE_FILE_NAME_CHARS = Regex("""[^A-Za-z0-9._-]""")
    private val IMAGE_CONTENT_TYPE_EXTENSIONS = mapOf(
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/bmp" to "bmp",
        "image/svg+xml" to "svg",
        "image/avif" to "avif",
        "image/x-icon" to "ico",
    )
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "avif", "ico")

    fun index(document: Fb2Document): Fb2BinaryIndex {
        val refs = LinkedHashMap<String, Fb2BinaryRef>()
        val pathById = LinkedHashMap<String, String>()
        val usedNames = HashSet<String>()
        var collisionCounter = 0

        for (binary in document.binaries) {
            val originalId = binary.attr("id").trim()
            if (originalId.isNotEmpty()) {
                collisionCounter = registerBinary(binary, originalId, refs, pathById, usedNames, collisionCounter)
            }
        }
        return Fb2BinaryIndex(refsById = refs, pathByOriginalId = pathById)
    }

    private fun registerBinary(
        binary: Fb2Node,
        originalId: String,
        refs: MutableMap<String, Fb2BinaryRef>,
        pathById: MutableMap<String, String>,
        usedNames: MutableSet<String>,
        collisionCounter: Int
    ): Int {
        val normalizedId = normalizeId(originalId)
        if (normalizedId.isEmpty() || normalizedId in refs) return collisionCounter
        if (!hasNonBlankContent(binary)) return collisionCounter
        val contentType = binary.attr("content-type").trim()
        refs[normalizedId] = Fb2BinaryRef(id = normalizedId, contentType = contentType, source = binary)

        val extension = extensionFor(contentType, normalizedId)
        val baseName = sanitizeFileName(normalizedId)
        val preferred = if (baseName.endsWith(".$extension", ignoreCase = true)) {
            baseName
        } else {
            "$baseName.$extension"
        }
        var candidate = preferred
        var counter = collisionCounter
        while (!usedNames.add(candidate)) {
            counter += 1
            candidate = "${preferred}_$counter"
        }
        pathById[normalizedId] = "images/$candidate"
        return counter
    }

    fun decode(ref: Fb2BinaryRef): ByteArray? {
        val base64 = ref.source.textContent()
        val decoder = Base64.getMimeDecoder()
        val decoded = runCatching { decoder.decode(base64.toByteArray(Charsets.ISO_8859_1)) }.getOrNull() ?: return null
        return if (decoded.size in 1..MAX_BINARY_DECODED_BYTES) decoded else null
    }

    fun resolveImagePath(rawHref: String, pathByOriginalId: Map<String, String>): String? {
        val normalized = normalizeId(rawHref)
        if (normalized.isEmpty()) return null
        pathByOriginalId[normalized]?.let { return it }
        val lastSegment = normalized.substringAfterLast('/')
        return pathByOriginalId[lastSegment]
    }

    fun isImageBinary(id: String, contentType: String): Boolean {
        val normalizedType = contentType.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (normalizedType.startsWith("image/")) return true
        val ext = id.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in IMAGE_EXTENSIONS
    }

    fun normalizeId(rawId: String): String {
        return rawId.trim().removePrefix("#").replace('\\', '/').trim('/')
    }

    private fun hasNonBlankContent(node: Fb2Node): Boolean {
        for (child in node.childNodes()) {
            when (child) {
                is PullText -> if (child.value.isNotBlank()) return true
                is Fb2Node -> if (hasNonBlankContent(child)) return true
            }
        }
        return false
    }

    private fun extensionFor(contentType: String, id: String): String {
        val normalizedType = contentType.substringBefore(';').trim().lowercase(Locale.ROOT)
        IMAGE_CONTENT_TYPE_EXTENSIONS[normalizedType]?.let { return it }
        val extFromId = id.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extFromId in IMAGE_EXTENSIONS) return extFromId
        return if (normalizedType.startsWith("image/")) {
            normalizedType.substringAfter('/').ifEmpty { DEFAULT_IMAGE_EXTENSION }
        } else {
            DEFAULT_IMAGE_EXTENSION
        }
    }

    private fun sanitizeFileName(id: String): String {
        val flattened = id.replace('/', '_')
        val cleaned = SAFE_FILE_NAME_CHARS.replace(flattened, "_").trim('.', '_')
        return cleaned.ifEmpty { "image" }
    }
}
