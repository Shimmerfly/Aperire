package com.dollchestra.aperire.data.parser

import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.util.UUID
import uniffi.aperire_core.detectTxtCharset
import uniffi.aperire_core.encodeChapterBundleWire
import uniffi.aperire_core.extractTxtChaptersBytes
import uniffi.aperire_core.matchTxtChapterTitle
import uniffi.aperire_core.parseTxtBytes
import uniffi.aperire_core.parseTxtContentToHtml
import uniffi.aperire_core.parseTxtFd
import uniffi.aperire_core.parseTxtFile

object TxtParser {

    private const val SNIPPET_MAX_READ_BYTES = 4096L
    private const val MAX_CHAPTER_READ_BYTES = 16L * 1024L * 1024L
    private const val UTF8_BOM = "\uFEFF"

    fun parseBook(file: File, fallbackTitle: String): ParsedBook =
        parseTxtFile(file.absolutePath, fallbackTitle).toTxtDomainParsedBook()

    fun parseBook(
        pfd: ParcelFileDescriptor,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook {
        val dup = runCatching { pfd.dup().detachFd() }.getOrNull()
        if (dup != null && dup >= 0) {
            return runCatching {
                parseTxtFd(dup, fallbackTitle).toTxtDomainParsedBook()
            }.getOrElse {
                ParcelFileDescriptor.AutoCloseInputStream(pfd.dup()).use { stream ->
                    parseTxtBytes(stream.readBytes(), fallbackTitle).toTxtDomainParsedBook()
                }
            }
        }
        return ParcelFileDescriptor.AutoCloseInputStream(pfd.dup()).use { stream ->
            parseTxtBytes(stream.readBytes(), fallbackTitle).toTxtDomainParsedBook()
        }
    }

    fun parseBook(
        inputStreamProvider: () -> InputStream,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook = inputStreamProvider().use { stream ->
        parseTxtBytes(stream.readBytes(), fallbackTitle).toTxtDomainParsedBook()
    }

    fun loadChapterHtml(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): String = loadChapterHtml(channel, resolveCharset(charsetName), chapter)

    fun loadChapterHtml(
        channel: FileChannel,
        charset: Charset,
        chapter: Chapter
    ): String {
        val rawText = readChannelText(channel, charset, chapter.startByteOffset, chapter.byteLength)
        return parseContentToHtml(rawText, chapter.index, chapter.title)
    }

    fun loadChapterBundle(
        channel: FileChannel,
        charset: Charset,
        chapter: Chapter
    ): CachedChapterBundle = CachedChapterBundle(
        ChapterBundlePayload(
            chapterIndex = chapter.index,
            sectionHtml = loadChapterHtml(channel, charset, chapter)
        )
    )

    fun loadChapterBundleWire(
        channel: FileChannel,
        charset: Charset,
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None,
    ): ByteArray {
        val payload = ChapterBundlePayload(
            chapterIndex = chapter.index,
            sectionHtml = loadChapterHtml(channel, charset, chapter),
        )
        return encodeChapterBundleWire(
            bundle = payload.toFfi(),
            preAnnotated = true,
            hasInlineColors = false,
            hasFootnoteCandidates = false,
            conversionMode = conversionMode.toFfi(),
        )
    }

    fun resolveCharset(charsetName: String): Charset =
        runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)

    fun loadChapterSnippet(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter,
        maxLength: Int = 50
    ): String {
        val targetSize = minOf(SNIPPET_MAX_READ_BYTES, chapter.byteLength)
        if (targetSize <= 0L || maxLength <= 0) return ""
        val rawText = readChannelText(channel, charsetName, chapter.startByteOffset, targetSize)
        return extractSnippet(rawText, maxLength, chapter.title)
    }

    fun extractChapterBlocks(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): List<String> {
        if (chapter.byteLength <= 0L) return emptyList()
        val rawText = readChannelText(channel, charsetName, chapter.startByteOffset, chapter.byteLength)
            .removePrefix(UTF8_BOM)
        return splitNonBlankLines(rawText)
    }

    fun extractSearchBlocks(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String> {
        if (chapter.byteLength <= 0L) return emptyList()
        val rawText = readChannelText(channel, charsetName, chapter.startByteOffset, chapter.byteLength)
            .removePrefix(UTF8_BOM)
        val normalized = ChineseScriptConverter.convertText(rawText, conversionMode)
        return splitNonBlankLines(normalized)
    }

    internal fun parseContentToHtml(
        rawContent: String,
        chapterIndex: Int,
        expectedTitle: String? = null,
    ): String = parseTxtContentToHtml(rawContent, chapterIndex, expectedTitle)

    internal fun detectCharset(sampleBytes: ByteArray): Charset =
        resolveCharset(detectTxtCharset(sampleBytes))

    internal fun matchChapterTitle(line: String): String? =
        matchTxtChapterTitle(line)

    data class TxtChaptersResult(
        val chapters: List<Chapter>,
        val wordCount: Long,
        val tocTree: List<TocNode> = chapters.map { ch ->
            TocNode(
                id = "ch_${ch.index}",
                title = ch.title,
                level = 0,
                targetChapterIndex = ch.index
            )
        }
    )

    internal fun extractChaptersWithCount(
        inputStream: InputStream,
        charset: Charset
    ): TxtChaptersResult {
        val raw = inputStream.readBytes()
        val ffi = extractTxtChaptersBytes(raw, charset.name())
        return TxtChaptersResult(
            chapters = ffi.chapters.map { it.toDomain() },
            wordCount = ffi.wordCount,
            tocTree = ffi.tocTree.map { it.toDomain() }
        )
    }

    private fun readChannelText(
        channel: FileChannel,
        charsetName: String,
        startOffset: Long,
        byteLength: Long
    ): String = readChannelText(channel, resolveCharset(charsetName), startOffset, byteLength)

    private fun readChannelText(
        channel: FileChannel,
        charset: Charset,
        startOffset: Long,
        byteLength: Long
    ): String {
        if (byteLength <= 0L) return ""
        val targetSize = byteLength.coerceAtMost(MAX_CHAPTER_READ_BYTES).toInt()
        val bytes = ByteArray(targetSize)
        val buffer = ByteBuffer.wrap(bytes)
        var totalRead = 0
        var currentPos = startOffset
        while (totalRead < targetSize) {
            val read = channel.read(buffer, currentPos)
            if (read == -1) break
            totalRead += read
            currentPos += read
        }
        return String(bytes, 0, totalRead, charset)
    }

    private fun splitNonBlankLines(rawText: String): List<String> {
        val blocks = ArrayList<String>()
        for (rawLine in rawText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isNotEmpty()) blocks.add(line)
        }
        return blocks
    }

    private fun extractSnippet(rawContent: String, maxLength: Int, expectedTitle: String? = null): String {
        val content = rawContent.removePrefix(UTF8_BOM)
        var isFirstNonBlank = true
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (isFirstNonBlank && resolveHeadingForFirstLine(line, expectedTitle) != null) {
                isFirstNonBlank = false
                continue
            }
            return line.take(maxLength)
        }
        return ""
    }

    internal fun resolveHeadingForFirstLine(line: String, expectedTitle: String?): String? {
        if (!expectedTitle.isNullOrBlank()) {
            val cleaned = line.trim().trimEnd { it == '\r' || it == '\n' }
            return if (line == expectedTitle || cleaned == expectedTitle) expectedTitle else null
        }
        return matchChapterTitle(line)
    }

    private fun uniffi.aperire_core.FfiParsedBook.toTxtDomainParsedBook(): ParsedBook =
        toDomainParsedBook(BookFormat.TXT.extension).copy(bookUuid = UUID.randomUUID().toString())
}
