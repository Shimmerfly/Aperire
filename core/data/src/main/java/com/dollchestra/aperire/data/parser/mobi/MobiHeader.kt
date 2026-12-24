package com.dollchestra.aperire.data.parser.mobi

import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import java.io.IOException
import java.nio.charset.Charset

internal data class MobiMetadata(
    val title: String,
    val author: String?,
    val authors: List<String> = emptyList(),
    val titleSort: String? = null,
    val authorSort: String? = null,
    val publisher: String?,
    val publishDate: String?,
    val description: String?,
    val isbn: String?,
    val language: String?,
    val subjects: String?,
    val subjectList: List<String> = emptyList(),
    val rights: String?,
    val sourceUrl: String?,
    val coverOffset: Int?,
    val thumbnailOffset: Int?,
    val hasFakeCover: Boolean,
    val primaryWritingMode: String? = null,
    val pageProgressionDirection: String? = null
)

internal data class MobiSectionHeader(
    val headerRecordIndex: Int,
    val compression: Int,
    val textLength: Long,
    val textRecordCount: Int,
    val charset: Charset,
    val uniqueId: Long,
    val fileVersion: Int,
    val firstImageIndex: Int,
    val huffRecordOffset: Int,
    val huffRecordCount: Int,
    val extraDataFlags: Int,
    val ncxIndex: Int,
    val fdstIndex: Int,
    val fragmentIndex: Int,
    val skeletonIndex: Int,
    val kf8BoundaryOffset: Int?,
    val metadata: MobiMetadata
) {
    val isKf8: Boolean get() = fileVersion >= 8
    val firstTextRecord: Int get() = headerRecordIndex + 1

    fun resolveRecordIndex(relative: Int): Int? {
        if (relative < 0 || relative == NO_INDEX) return null
        return headerRecordIndex + relative
    }

    companion object {
        const val NO_INDEX = -1
    }
}

internal data class MobiBookHeaders(
    val active: MobiSectionHeader,
    val resourceStart: Int,
    val isCombo: Boolean,
    val metadata: MobiMetadata
)

internal object MobiHeaderParser {

    private const val UNSIGNED_NONE = 0xFFFF_FFFFL

    fun parse(pdb: PdbReader): MobiBookHeaders {
        val primaryRecord = pdb.readRecord(0)
        val primary = parseSectionHeader(primaryRecord, headerRecordIndex = 0, pdbName = pdb.name, sourceUri = pdb.sourceUri)

        val boundary = primary.kf8BoundaryOffset
        if (!primary.isKf8 && boundary != null && boundary in 1 until pdb.recordCount) {
            val boundaryRecord = pdb.readRecord(boundary)
            if (boundaryRecord.size >= 24 && readAscii(boundaryRecord, 16, 4) == "MOBI") {
                val kf8 = parseSectionHeader(boundaryRecord, headerRecordIndex = boundary, pdbName = pdb.name, sourceUri = pdb.sourceUri)
                if (kf8.isKf8) {
                    val resourceStart = when {
                        primary.firstImageIndex in 1 until pdb.recordCount -> primary.firstImageIndex
                        kf8.firstImageIndex in 1 until pdb.recordCount -> kf8.firstImageIndex
                        else -> pdb.recordCount
                    }
                    val mergedMeta = mergeMetadata(primary = kf8.metadata, fallback = primary.metadata)
                    return MobiBookHeaders(
                        active = kf8,
                        resourceStart = resourceStart,
                        isCombo = true,
                        metadata = mergedMeta
                    )
                }
            }
        }

        val resourceStart = if (primary.firstImageIndex in 1 until pdb.recordCount) {
            primary.firstImageIndex
        } else {
            pdb.recordCount
        }
        return MobiBookHeaders(
            active = primary,
            resourceStart = resourceStart,
            isCombo = false,
            metadata = primary.metadata
        )
    }

    private fun parseSectionHeader(
        record: ByteArray,
        headerRecordIndex: Int,
        pdbName: String,
        sourceUri: String
    ): MobiSectionHeader {
        if (record.size < 16) {
            throw IOException("MOBI header record $headerRecordIndex is truncated (${record.size} bytes)")
        }
        val compression = readU16BE(record, 0)
        val textLength = readU32BE(record, 4)
        val textRecordCount = readU16BE(record, 8)
        val encryptionType = readU16BE(record, 12)

        if (encryptionType != 0) {
            throw BookDrmProtectedException(sourceUri)
        }

        val hasMobiHeader = record.size >= 24 && readAscii(record, 16, 4) == "MOBI"
        if (!hasMobiHeader) {
            return MobiSectionHeader(
                headerRecordIndex = headerRecordIndex,
                compression = compression,
                textLength = textLength,
                textRecordCount = textRecordCount,
                charset = Charsets.UTF_8,
                uniqueId = 0L,
                fileVersion = 1,
                firstImageIndex = MobiSectionHeader.NO_INDEX,
                huffRecordOffset = MobiSectionHeader.NO_INDEX,
                huffRecordCount = 0,
                extraDataFlags = 0,
                ncxIndex = MobiSectionHeader.NO_INDEX,
                fdstIndex = MobiSectionHeader.NO_INDEX,
                fragmentIndex = MobiSectionHeader.NO_INDEX,
                skeletonIndex = MobiSectionHeader.NO_INDEX,
                kf8BoundaryOffset = null,
                metadata = MobiMetadata(
                    title = pdbName,
                    author = null,
                    publisher = null,
                    publishDate = null,
                    description = null,
                    isbn = null,
                    language = null,
                    subjects = null,
                    rights = null,
                    sourceUrl = null,
                    coverOffset = null,
                    thumbnailOffset = null,
                    hasFakeCover = false
                )
            )
        }

        val headerLength = readU32BE(record, 20).toInt()
        val textEncoding = readU32BE(record, 28).toInt()
        val charset = resolveMobiCharset(textEncoding)
        val uniqueId = readU32BE(record, 32)
        val fileVersion = readU32BE(record, 36).toInt()
        val fullNameOffset = readU32BE(record, 84).toInt()
        val fullNameLength = readU32BE(record, 88).toInt()
        val localeCode = readU32BE(record, 92).toInt()
        val firstImageIndex = readOptionalIndex(record, 108)
        val huffRecordOffset = readOptionalIndex(record, 112)
        val huffRecordCount = readU32BE(record, 116).toInt()
        val exthFlags = readU32BE(record, 128).toInt()

        val fullName = if (fullNameOffset > 0 && fullNameLength > 0 && fullNameOffset + fullNameLength <= record.size) {
            String(record, fullNameOffset, fullNameLength, charset).trim()
        } else {
            pdbName.trim()
        }

        val isKf8 = fileVersion >= 8
        val fdstIndex = if (isKf8 && headerLength >= 180) readOptionalIndex(record, 192) else MobiSectionHeader.NO_INDEX
        val extraDataFlags = if (headerLength >= 228 && record.size >= 244) readU16BE(record, 242) else 0
        val ncxIndex = if (headerLength >= 232 && record.size >= 248) readOptionalIndex(record, 244) else MobiSectionHeader.NO_INDEX
        val fragmentIndex = if (isKf8 && headerLength >= 236 && record.size >= 252) readOptionalIndex(record, 248) else MobiSectionHeader.NO_INDEX
        val skeletonIndex = if (isKf8 && headerLength >= 240 && record.size >= 256) readOptionalIndex(record, 252) else MobiSectionHeader.NO_INDEX

        val exth = if ((exthFlags and 0x40) != 0) {
            parseExth(record, 16 + headerLength, charset)
        } else {
            ExthData()
        }

        val title = exth.updatedTitle?.takeIf { it.isNotBlank() } ?: fullName.ifBlank { pdbName }
        val language = BookMetadataSanitizer.normalizeLanguageTag(exth.language) ?: mapKindleLocale(localeCode)

        val authorList = BookMetadataSanitizer.normalizeNameList(exth.authors)
        val subjectList = BookMetadataSanitizer.normalizeNameList(exth.subjects)
        val metadata = MobiMetadata(
            title = title,
            author = BookMetadataSanitizer.joinCreators(authorList),
            authors = authorList,
            titleSort = exth.titleSort,
            authorSort = exth.authorSort,
            publisher = exth.publisher,
            publishDate = exth.publishDate,
            description = exth.description,
            isbn = exth.isbn,
            language = language,
            subjects = BookMetadataSanitizer.joinSubjects(subjectList),
            subjectList = subjectList,
            rights = exth.rights,
            sourceUrl = exth.source,
            coverOffset = exth.coverOffset,
            thumbnailOffset = exth.thumbnailOffset,
            hasFakeCover = exth.hasFakeCover,
            primaryWritingMode = normalizeMobiWritingMode(exth.primaryWritingMode),
            pageProgressionDirection = normalizeMobiPageProgression(exth.pageProgressionDirection)
        )

        return MobiSectionHeader(
            headerRecordIndex = headerRecordIndex,
            compression = compression,
            textLength = textLength,
            textRecordCount = textRecordCount,
            charset = charset,
            uniqueId = uniqueId,
            fileVersion = fileVersion,
            firstImageIndex = firstImageIndex,
            huffRecordOffset = huffRecordOffset,
            huffRecordCount = huffRecordCount,
            extraDataFlags = extraDataFlags,
            ncxIndex = ncxIndex,
            fdstIndex = fdstIndex,
            fragmentIndex = fragmentIndex,
            skeletonIndex = skeletonIndex,
            kf8BoundaryOffset = exth.kf8Boundary,
            metadata = metadata
        )
    }

    private data class ExthData(
        val authors: MutableList<String> = mutableListOf(),
        var publisher: String? = null,
        var description: String? = null,
        var isbn: String? = null,
        val subjects: MutableList<String> = mutableListOf(),
        var publishDate: String? = null,
        var rights: String? = null,
        var source: String? = null,
        var updatedTitle: String? = null,
        var titleSort: String? = null,
        var authorSort: String? = null,
        var language: String? = null,
        var primaryWritingMode: String? = null,
        var pageProgressionDirection: String? = null,
        var kf8Boundary: Int? = null,
        var coverOffset: Int? = null,
        var thumbnailOffset: Int? = null,
        var hasFakeCover: Boolean = false
    )

    private fun parseExth(record: ByteArray, startOffset: Int, charset: Charset): ExthData {
        val result = ExthData()
        if (startOffset < 0 || startOffset + 12 > record.size) return result
        if (readAscii(record, startOffset, 4) != "EXTH") return result

        val exthLength = readU32BE(record, startOffset + 4).toInt()
        val recordCount = readU32BE(record, startOffset + 8).toInt()
        val limit = minOf(startOffset + exthLength, record.size)
        var pos = startOffset + 12

        for (i in 0 until recordCount) {
            if (pos + 8 > limit) break
            val type = readU32BE(record, pos).toInt()
            val len = readU32BE(record, pos + 4).toInt()
            if (len < 8 || pos + len > limit) break
            val payloadStart = pos + 8
            val payloadLen = len - 8

            when (type) {
                100 -> decodeExthString(record, payloadStart, payloadLen, charset)?.let { result.authors.add(it) }
                101 -> result.publisher = decodeExthString(record, payloadStart, payloadLen, charset)
                103 -> result.description = decodeExthString(record, payloadStart, payloadLen, charset)
                104 -> result.isbn = decodeExthString(record, payloadStart, payloadLen, charset)
                105 -> decodeExthString(record, payloadStart, payloadLen, charset)?.let { result.subjects.add(it) }
                106 -> result.publishDate = decodeExthString(record, payloadStart, payloadLen, charset)
                109 -> result.rights = decodeExthString(record, payloadStart, payloadLen, charset)
                112 -> result.source = decodeExthString(record, payloadStart, payloadLen, charset)
                121 -> readExthU32(record, payloadStart, payloadLen)?.let { result.kf8Boundary = it }
                201 -> readExthU32(record, payloadStart, payloadLen)?.let { result.coverOffset = it }
                202 -> readExthU32(record, payloadStart, payloadLen)?.let { result.thumbnailOffset = it }
                203 -> readExthU32(record, payloadStart, payloadLen)?.let { result.hasFakeCover = (it == 1) }
                503 -> result.updatedTitle = decodeExthString(record, payloadStart, payloadLen, charset)
                508 -> result.titleSort = decodeExthString(record, payloadStart, payloadLen, charset)
                517 -> result.authorSort = decodeExthString(record, payloadStart, payloadLen, charset)
                524 -> result.language = decodeExthString(record, payloadStart, payloadLen, charset)
                525 -> result.primaryWritingMode = decodeExthString(record, payloadStart, payloadLen, charset)
                527 -> result.pageProgressionDirection = decodeExthString(record, payloadStart, payloadLen, charset)
            }
            pos += len
        }
        return result
    }

    private fun decodeExthString(data: ByteArray, offset: Int, length: Int, charset: Charset): String? {
        if (length <= 0) return null
        val text = String(data, offset, length, charset).trim().trim('\u0000')
        return text.takeIf { it.isNotEmpty() }
    }

    private fun readExthU32(data: ByteArray, offset: Int, length: Int): Int? {
        if (length < 4) return null
        val v = readU32BE(data, offset)
        return if (v == UNSIGNED_NONE) null else v.toInt()
    }

    private fun readOptionalIndex(record: ByteArray, offset: Int): Int {
        if (offset + 4 > record.size) return MobiSectionHeader.NO_INDEX
        val v = readU32BE(record, offset)
        return if (v == UNSIGNED_NONE) MobiSectionHeader.NO_INDEX else v.toInt()
    }

    private val MOBI_CODEPAGE_NAMES = mapOf(
        1252 to "windows-1252",
        1251 to "windows-1251",
        1250 to "windows-1250",
        1253 to "windows-1253",
        1254 to "windows-1254",
        1255 to "windows-1255",
        1256 to "windows-1256",
        1257 to "windows-1257",
        1258 to "windows-1258",
        936 to "GB18030",
        54936 to "GB18030",
        932 to "Shift-JIS",
        950 to "Big5",
        949 to "EUC-KR",
        20866 to "KOI8-R",
        21866 to "KOI8-U",
        28591 to "ISO-8859-1",
        28595 to "ISO-8859-5"
    )

    internal fun resolveMobiCharset(encoding: Int, fallback: Charset = Charsets.UTF_8): Charset {
        if (encoding == 65001) return Charsets.UTF_8
        val name = MOBI_CODEPAGE_NAMES[encoding] ?: return fallback
        return runCatching { Charset.forName(name) }.getOrElse {
            if (encoding == 1252) Charsets.ISO_8859_1 else fallback
        }
    }

    private fun mergeMetadata(primary: MobiMetadata, fallback: MobiMetadata): MobiMetadata {
        val mergedAuthors = primary.authors.ifEmpty { fallback.authors }
        val mergedSubjects = primary.subjectList.ifEmpty { fallback.subjectList }
        return MobiMetadata(
            title = primary.title.ifBlank { fallback.title },
            author = primary.author ?: fallback.author,
            authors = mergedAuthors,
            titleSort = primary.titleSort ?: fallback.titleSort,
            authorSort = primary.authorSort ?: fallback.authorSort,
            publisher = primary.publisher ?: fallback.publisher,
            publishDate = primary.publishDate ?: fallback.publishDate,
            description = primary.description ?: fallback.description,
            isbn = primary.isbn ?: fallback.isbn,
            language = primary.language ?: fallback.language,
            subjects = primary.subjects ?: fallback.subjects,
            subjectList = mergedSubjects,
            rights = primary.rights ?: fallback.rights,
            sourceUrl = primary.sourceUrl ?: fallback.sourceUrl,
            coverOffset = primary.coverOffset ?: fallback.coverOffset,
            thumbnailOffset = primary.thumbnailOffset ?: fallback.thumbnailOffset,
            hasFakeCover = primary.hasFakeCover && fallback.hasFakeCover,
            primaryWritingMode = primary.primaryWritingMode ?: fallback.primaryWritingMode,
            pageProgressionDirection = primary.pageProgressionDirection ?: fallback.pageProgressionDirection
        )
    }

    private fun normalizeMobiWritingMode(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            cleaned.contains("vertical") || cleaned.contains("horizontal") -> cleaned
            else -> null
        }
    }

    private fun normalizeMobiPageProgression(raw: String?): String? {
        return when (raw?.trim()?.lowercase()) {
            "ltr", "rtl" -> raw.trim().lowercase()
            else -> null
        }
    }

    private val KINDLE_PRIMARY_LANG_MAP: Map<Int, String> = mapOf(
        0x01 to "ar",
        0x02 to "bg",
        0x03 to "ca",
        0x05 to "cs",
        0x06 to "da",
        0x07 to "de",
        0x08 to "el",
        0x09 to "en",
        0x0A to "es",
        0x0B to "fi",
        0x0C to "fr",
        0x0D to "he",
        0x0E to "hu",
        0x0F to "is",
        0x10 to "it",
        0x11 to "ja",
        0x12 to "ko",
        0x13 to "nl",
        0x15 to "pl",
        0x18 to "ro",
        0x19 to "ru",
        0x1B to "sk",
        0x1C to "sq",
        0x1D to "sv",
        0x1E to "th",
        0x1F to "tr",
        0x20 to "ur",
        0x21 to "id",
        0x22 to "uk",
        0x23 to "be",
        0x24 to "sl",
        0x25 to "et",
        0x26 to "lv",
        0x27 to "lt",
        0x29 to "fa",
        0x2A to "vi",
        0x2B to "hy",
        0x2C to "az",
        0x2D to "eu",
        0x2F to "mk",
        0x36 to "af",
        0x37 to "ka",
        0x39 to "hi",
        0x3A to "mt",
        0x3E to "ms",
        0x3F to "kk",
        0x41 to "sw",
        0x43 to "uz",
        0x45 to "bn",
        0x46 to "pa",
        0x47 to "gu",
        0x49 to "ta",
        0x4A to "te",
        0x4B to "kn",
        0x4C to "ml",
        0x4E to "mr",
        0x4F to "sa",
        0x52 to "cy",
        0x53 to "km",
        0x54 to "lo",
        0x55 to "my",
        0x56 to "gl",
        0x58 to "si",
        0x5E to "am",
        0x61 to "ne",
    )

    internal fun mapKindleLocale(locale: Int): String? {
        val primary = locale and 0xFF
        val sub = (locale ushr 8) and 0xFF
        return when (primary) {
            0x04 -> when (sub) {
                0x04, 0x0C, 0x14 -> "zh-TW"
                0x08, 0x10 -> "zh-CN"
                else -> "zh"
            }
            0x14 -> if (sub == 0x08) "nn" else "nb"
            0x16 -> when (sub) {
                0x04 -> "pt-BR"
                0x08 -> "pt-PT"
                else -> "pt"
            }
            0x1A -> when (sub) {
                0x08, 0x18 -> "sr-Latn"
                0x0C, 0x1C -> "sr-Cyrl"
                0x14 -> "bs"
                else -> "hr"
            }
            else -> KINDLE_PRIMARY_LANG_MAP[primary]
        }
    }
}
