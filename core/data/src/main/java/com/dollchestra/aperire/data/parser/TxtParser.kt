package com.dollchestra.aperire.data.parser

import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.WordCounter
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.ReaderJson
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID

object TxtParser {

    private const val CHARSET_SAMPLE_SIZE = 8192
    private const val SNIPPET_MAX_READ_BYTES = 4096L
    private const val MAX_CHAPTER_READ_BYTES = 16L * 1024L * 1024L
    private const val LINE_READER_BUFFER_SIZE = 64 * 1024
    private const val INITIAL_LINE_BYTES_CAPACITY = 512
    private const val UTF8_BOM = "\uFEFF"

    private val CHARSET_GB18030: Charset by lazy { Charset.forName("GB18030") }

    fun parseBook(file: File, fallbackTitle: String): ParsedBook =
        FileInputStream(file).use { stream ->
            parseBookFromStream(stream, file.length(), fallbackTitle)
        }

    fun parseBook(
        pfd: ParcelFileDescriptor,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook {
        val stream = FileInputStream(pfd.fileDescriptor)
        stream.channel.position(0L)
        return parseBookFromStream(stream, fileSize, fallbackTitle)
    }

    fun parseBook(
        inputStreamProvider: () -> InputStream,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook = inputStreamProvider().use { stream ->
        parseBookFromStream(stream, fileSize, fallbackTitle)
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

    fun loadChapterBundleJson(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter
    ): String = encodeChapterBundleJson(chapter.index, loadChapterHtml(channel, charsetName, chapter))

    fun resolveCharset(charsetName: String): Charset =
        runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)

    fun encodeChapterBundleJson(chapterIndex: Int, sectionHtml: String): String =
        ReaderJson.encodeToString(
            ChapterBundlePayload.serializer(),
            ChapterBundlePayload(chapterIndex = chapterIndex, sectionHtml = sectionHtml)
        )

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

    fun searchChapter(
        channel: FileChannel,
        charsetName: String,
        chapter: Chapter,
        query: String,
        maxMatches: Int = Int.MAX_VALUE,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<BookSearchMatch> {
        if (query.isEmpty() || maxMatches <= 0 || chapter.byteLength <= 0L) return emptyList()
        val effectiveQuery = ChineseScriptConverter.convertText(query, conversionMode)
        val rawText = readChannelText(channel, charsetName, chapter.startByteOffset, chapter.byteLength)
            .removePrefix(UTF8_BOM)
        val normalized = ChineseScriptConverter.convertText(rawText, conversionMode)
        if (normalized.indexOf(effectiveQuery, ignoreCase = !options.matchCase) < 0) return emptyList()

        val displayTitle = ChineseScriptConverter.convertText(chapter.title, conversionMode)
        return BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = chapter.index,
            chapterTitle = displayTitle,
            blocks = splitNonBlankLines(normalized),
            query = effectiveQuery,
            maxMatches = maxMatches,
            options = options
        )
    }

    internal fun escapeHtml(text: String): String =
        buildString(text.length) { appendEscapedHtml(this, text, 0, text.length) }

    internal fun parseContentToHtml(
        rawContent: String,
        chapterIndex: Int,
        expectedTitle: String? = null,
    ): String {
        val startOffset = if (rawContent.startsWith(UTF8_BOM)) 1 else 0
        val len = rawContent.length
        return buildString((len - startOffset + 64).coerceAtLeast(128)) {
            append("<section class=\"mr-chapter\" id=\"chapter-")
            append(chapterIndex)
            append("\" data-chapter-index=\"")
            append(chapterIndex)
            append("\">")
            var isFirstNonBlank = true
            var cursor = startOffset
            while (cursor < len) {
                val nlIdx = rawContent.indexOf('\n', cursor)
                val lineEnd = if (nlIdx >= 0) nlIdx else len
                var s = cursor
                var e = lineEnd
                while (s < e && rawContent[s].isWhitespace()) s++
                while (e > s && rawContent[e - 1].isWhitespace()) e--
                if (s < e) {
                    if (isFirstNonBlank) {
                        isFirstNonBlank = false
                        val firstLine = rawContent.substring(s, e)
                        val matchedTitle = TxtChapterSplitter.resolveHeadingForFirstLine(firstLine, expectedTitle)
                        if (matchedTitle != null) {
                            append("<h2>")
                            appendEscapedHtml(this, matchedTitle, 0, matchedTitle.length)
                            append("</h2>")
                        } else {
                            append("<p>")
                            appendEscapedHtml(this, rawContent, s, e)
                            append("</p>")
                        }
                    } else {
                        append("<p>")
                        appendEscapedHtml(this, rawContent, s, e)
                        append("</p>")
                    }
                }
                cursor = if (nlIdx >= 0) nlIdx + 1 else len
            }
            append("</section>")
        }
    }

    internal fun detectCharset(sampleBytes: ByteArray): Charset {
        if (sampleBytes.isEmpty()) return Charsets.UTF_8
        if (hasUtf8Bom(sampleBytes)) return Charsets.UTF_8
        if (sampleBytes.size >= 2) {
            if (sampleBytes[0] == 0xFF.toByte() && sampleBytes[1] == 0xFE.toByte()) return Charsets.UTF_16LE
            if (sampleBytes[0] == 0xFE.toByte() && sampleBytes[1] == 0xFF.toByte()) return Charsets.UTF_16BE
        }
        val validUtf8Len = trimIncompleteUtf8TrailingBytes(sampleBytes)
        return if (isValidUtf8(sampleBytes, 0, validUtf8Len)) Charsets.UTF_8 else CHARSET_GB18030
    }

    internal fun matchChapterTitle(line: String): String? =
        TxtChapterSplitter.matchPrimaryTitle(line)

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
        val lineReader = ByteLineReader(inputStream, charset)
        val isUtf8 = charset == Charsets.UTF_8

        val primaryCandidates = ArrayList<TxtChapterSplitter.CandidateMatch>()
        val fallbackCandidates = ArrayList<TxtChapterSplitter.CandidateMatch>()
        val checkpoints = TxtChapterSplitter.BoundaryCheckpoints()

        var totalBytesRead = 0L
        var totalWordCount = 0L
        var lastCheckpointOffset = 0L
        var prevLineBlank = true
        var firstContentOffset = -1L

        while (lineReader.readNextLine()) {
            val lineStartOffset = totalBytesRead
            val lineWordsBefore = totalWordCount
            val lineBytes = lineReader.lastLineByteCount
            val lineWords: Long
            val isBlankLine: Boolean
            val candidateLine: String?

            if (isUtf8) {
                val slice = lineReader.currentBytes
                val sliceOffset = lineReader.currentByteOffset
                val sliceLen = lineReader.currentByteLength
                lineWords = WordCounter.countUtf8Bytes(slice, sliceOffset, sliceLen)
                val firstNonBlank = findFirstNonBlankUtf8Offset(slice, sliceOffset, sliceOffset + sliceLen)
                isBlankLine = firstNonBlank < 0
                val remainingLen = if (isBlankLine) 0 else (sliceOffset + sliceLen - firstNonBlank)
                val fitsTitleBudget = !isBlankLine && remainingLen <= TxtChapterSplitter.MAX_TITLE_UTF8_BYTES
                candidateLine = if (
                    fitsTitleBudget &&
                    TxtChapterSplitter.isPossibleUtf8ChapterStart(slice, firstNonBlank, sliceOffset + sliceLen)
                ) {
                    String(slice, firstNonBlank, remainingLen, Charsets.UTF_8).trim()
                } else {
                    null
                }
            } else {
                val charLen = lineReader.decodeCurrentToChars()
                val chars = lineReader.charBuffer
                lineWords = WordCounter.countWords(chars, 0, charLen)
                val firstNonWs = findFirstNonWhitespace(chars, charLen)
                isBlankLine = firstNonWs < 0
                candidateLine = if (!isBlankLine && TxtChapterSplitter.isPossibleChapterStart(chars[firstNonWs])) {
                    val lastNonWs = findLastNonWhitespace(chars, firstNonWs, charLen)
                    val trimmedLen = lastNonWs - firstNonWs + 1
                    if (trimmedLen <= TxtChapterSplitter.MAX_TITLE_LENGTH) {
                        String(chars, firstNonWs, trimmedLen)
                    } else {
                        null
                    }
                } else {
                    null
                }
            }

            if (!isBlankLine && firstContentOffset < 0L) {
                firstContentOffset = lineStartOffset
            }

            if (candidateLine != null && candidateLine.length <= TxtChapterSplitter.MAX_TITLE_LENGTH) {
                recordCandidate(
                    candidateLine = candidateLine,
                    lineStartOffset = lineStartOffset,
                    lineWordsBefore = lineWordsBefore,
                    prevLineBlank = prevLineBlank,
                    primaryOut = primaryCandidates,
                    fallbackOut = fallbackCandidates,
                )
            }

            totalBytesRead += lineBytes
            totalWordCount += lineWords
            prevLineBlank = isBlankLine

            if (totalBytesRead - lastCheckpointOffset >= TxtChapterSplitter.CHECKPOINT_INTERVAL_BYTES) {
                checkpoints.record(totalBytesRead, totalWordCount)
                lastCheckpointOffset = totalBytesRead
            }
        }

        val splitResult = TxtChapterSplitter.buildChapters(
            primaryRaw = primaryCandidates,
            fallbackRaw = fallbackCandidates,
            firstContentOffset = firstContentOffset,
            totalBytes = totalBytesRead,
            totalWords = totalWordCount,
            checkpoints = checkpoints,
        )

        return TxtChaptersResult(splitResult.chapters, totalWordCount, splitResult.tocTree)
    }

    private fun recordCandidate(
        candidateLine: String,
        lineStartOffset: Long,
        lineWordsBefore: Long,
        prevLineBlank: Boolean,
        primaryOut: MutableList<TxtChapterSplitter.CandidateMatch>,
        fallbackOut: MutableList<TxtChapterSplitter.CandidateMatch>,
    ) {
        val primary = TxtChapterSplitter.classifyPrimaryCandidate(candidateLine)
        if (primary != null) {
            primaryOut.add(
                primary.copy(
                    byteOffset = lineStartOffset,
                    cumWordsBefore = lineWordsBefore,
                    prevLineBlank = prevLineBlank,
                )
            )
            return
        }
        val tier2 = TxtChapterSplitter.classifyTier2Candidate(candidateLine, prevLineBlank)
        if (tier2 != null) {
            fallbackOut.add(
                tier2.copy(
                    byteOffset = lineStartOffset,
                    cumWordsBefore = lineWordsBefore,
                    prevLineBlank = prevLineBlank,
                )
            )
        }
    }

    private fun parseBookFromStream(
        stream: InputStream,
        fileSize: Long,
        fallbackTitle: String
    ): ParsedBook {
        val sampleSize = fileSize.coerceIn(0L, CHARSET_SAMPLE_SIZE.toLong()).toInt()
        val sampleBytes = ByteArray(sampleSize)
        var bytesRead = 0
        while (bytesRead < sampleSize) {
            val r = stream.read(sampleBytes, bytesRead, sampleSize - bytesRead)
            if (r <= 0) break
            bytesRead += r
        }
        val actualSample = if (bytesRead == sampleSize) sampleBytes else sampleBytes.copyOf(bytesRead)
        val detectedCharset = detectCharset(actualSample)

        val fullStream = if (bytesRead > 0) {
            SequenceInputStream(ByteArrayInputStream(actualSample), stream)
        } else {
            stream
        }
        val chaptersResult = extractChaptersWithCount(fullStream, detectedCharset)

        return ParsedBook(
            title = fallbackTitle,
            format = BookFormat.TXT.extension,
            charset = detectedCharset.name(),
            bookUuid = UUID.randomUUID().toString(),
            wordCount = chaptersResult.wordCount,
            chapters = chaptersResult.chapters,
            tocTree = chaptersResult.tocTree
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
            if (isFirstNonBlank && TxtChapterSplitter.resolveHeadingForFirstLine(line, expectedTitle) != null) {
                isFirstNonBlank = false
                continue
            }
            return line.take(maxLength)
        }
        return ""
    }

    private fun appendEscapedHtml(sb: StringBuilder, text: String, start: Int, end: Int) {
        var lastAppend = start
        for (i in start until end) {
            val replacement = when (text[i]) {
                '&' -> "&amp;"
                '<' -> "&lt;"
                '>' -> "&gt;"
                '"' -> "&quot;"
                '\'' -> "&#39;"
                else -> null
            }
            if (replacement != null) {
                if (i > lastAppend) sb.append(text, lastAppend, i)
                sb.append(replacement)
                lastAppend = i + 1
            }
        }
        if (lastAppend < end) sb.append(text, lastAppend, end)
    }

    /** 跳过前导 ASCII 空白、全角空格 U+3000 与 UTF-8 BOM，返回首个有效字节偏移；全空返回 -1。 */
    private fun findFirstNonBlankUtf8Offset(bytes: ByteArray, offset: Int, end: Int): Int {
        var i = offset
        while (i < end) {
            val b0 = bytes[i].toInt() and 0xFF
            when {
                b0 <= 0x20 -> i++
                b0 == 0xE3 && i + 2 < end &&
                    (bytes[i + 1].toInt() and 0xFF) == 0x80 &&
                    (bytes[i + 2].toInt() and 0xFF) == 0x80 -> i += 3
                b0 == 0xEF && i + 2 < end &&
                    (bytes[i + 1].toInt() and 0xFF) == 0xBB &&
                    (bytes[i + 2].toInt() and 0xFF) == 0xBF -> i += 3
                else -> return i
            }
        }
        return -1
    }

    private fun findFirstNonWhitespace(chars: CharArray, length: Int): Int {
        for (i in 0 until length) {
            val c = chars[i]
            if (!c.isWhitespace() && c.code != 0xFEFF) return i
        }
        return -1
    }

    private fun findLastNonWhitespace(chars: CharArray, start: Int, length: Int): Int {
        for (i in length - 1 downTo start) {
            val c = chars[i]
            if (!c.isWhitespace() && c.code != 0xFEFF) return i
        }
        return start
    }

    private class ByteLineReader(
        private val inputStream: InputStream,
        charset: Charset
    ) {
        private val buffer = ByteArray(LINE_READER_BUFFER_SIZE)
        private var bufferPos = 0
        private var bufferLimit = 0
        private var isEof = false

        private var lineBuffer = ByteArray(INITIAL_LINE_BYTES_CAPACITY)
        private var lineLen = 0

        var currentBytes: ByteArray = buffer
            private set
        var currentByteOffset: Int = 0
            private set
        var currentByteLength: Int = 0
            private set
        var lastLineByteCount: Long = 0L
            private set

        private val isUtf16Le = charset == Charsets.UTF_16LE
        private val isUtf16Be = charset == Charsets.UTF_16BE
        private val decoder by lazy(LazyThreadSafetyMode.NONE) {
            charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
        }
        var charBuffer = CharArray(INITIAL_LINE_BYTES_CAPACITY)
            private set

        private fun appendToLine(b: Byte) {
            if (lineLen >= lineBuffer.size) {
                lineBuffer = lineBuffer.copyOf(lineBuffer.size * 2)
            }
            lineBuffer[lineLen++] = b
        }

        private fun appendRangeToLine(src: ByteArray, offset: Int, length: Int) {
            if (length <= 0) return
            if (lineLen + length > lineBuffer.size) {
                var newCap = lineBuffer.size * 2
                while (newCap < lineLen + length) newCap *= 2
                lineBuffer = lineBuffer.copyOf(newCap)
            }
            System.arraycopy(src, offset, lineBuffer, lineLen, length)
            lineLen += length
        }

        fun readNextLine(): Boolean {
            if (isEof && bufferPos >= bufferLimit) return false

            lineLen = 0
            lastLineByteCount = 0L

            if (isUtf16Le || isUtf16Be) {
                readUtf16Line()
                if (lastLineByteCount == 0L && isEof) return false
                var contentLen = lineLen
                val hasTrailingCr = contentLen >= 2 && if (isUtf16Le) {
                    lineBuffer[contentLen - 2] == '\r'.code.toByte() && lineBuffer[contentLen - 1] == 0.toByte()
                } else {
                    lineBuffer[contentLen - 2] == 0.toByte() && lineBuffer[contentLen - 1] == '\r'.code.toByte()
                }
                if (hasTrailingCr) contentLen -= 2
                currentBytes = lineBuffer
                currentByteOffset = 0
                currentByteLength = contentLen
                return true
            }

            if (!readSingleByteDelimitedLine()) return false
            if (currentByteLength >= 1 && currentBytes[currentByteOffset + currentByteLength - 1] == '\r'.code.toByte()) {
                currentByteLength -= 1
            }
            return true
        }

        fun decodeCurrentToChars(): Int {
            if (currentByteLength <= 0) return 0
            val maxChars = (currentByteLength * decoder.maxCharsPerByte()).toInt() + 2
            if (charBuffer.size < maxChars) {
                var newCap = charBuffer.size * 2
                while (newCap < maxChars) newCap *= 2
                charBuffer = CharArray(newCap)
            }
            decoder.reset()
            val inBuf = ByteBuffer.wrap(currentBytes, currentByteOffset, currentByteLength)
            val outBuf = CharBuffer.wrap(charBuffer)
            decoder.decode(inBuf, outBuf, true)
            decoder.flush(outBuf)
            val len = outBuf.position()
            if (len > 0 && charBuffer[0].code == 0xFEFF) {
                System.arraycopy(charBuffer, 1, charBuffer, 0, len - 1)
                return len - 1
            }
            return len
        }

        private fun readSingleByteDelimitedLine(): Boolean {
            var copied = false
            while (true) {
                if (bufferPos >= bufferLimit) {
                    if (isEof) break
                    bufferLimit = inputStream.read(buffer)
                    bufferPos = 0
                    if (bufferLimit <= 0) {
                        isEof = true
                        break
                    }
                }

                var newlineIdx = -1
                for (i in bufferPos until bufferLimit) {
                    if (buffer[i] == '\n'.code.toByte()) {
                        newlineIdx = i
                        break
                    }
                }

                if (newlineIdx != -1) {
                    val len = newlineIdx - bufferPos
                    lastLineByteCount += (len + 1)
                    if (!copied) {
                        currentBytes = buffer
                        currentByteOffset = bufferPos
                        currentByteLength = len
                    } else {
                        appendRangeToLine(buffer, bufferPos, len)
                        currentBytes = lineBuffer
                        currentByteOffset = 0
                        currentByteLength = lineLen
                    }
                    bufferPos = newlineIdx + 1
                    return true
                } else {
                    val len = bufferLimit - bufferPos
                    appendRangeToLine(buffer, bufferPos, len)
                    copied = true
                    lastLineByteCount += len
                    bufferPos = bufferLimit
                }
            }
            if (lastLineByteCount == 0L) return false
            currentBytes = lineBuffer
            currentByteOffset = 0
            currentByteLength = lineLen
            return true
        }

        private fun readNextByte(): Int {
            if (bufferPos >= bufferLimit) {
                if (isEof) return -1
                bufferLimit = inputStream.read(buffer)
                bufferPos = 0
                if (bufferLimit <= 0) {
                    isEof = true
                    return -1
                }
            }
            return buffer[bufferPos++].toInt() and 0xFF
        }

        private fun readUtf16Line() {
            while (true) {
                val b0 = readNextByte()
                if (b0 == -1) break
                val b1 = readNextByte()
                if (b1 == -1) {
                    appendToLine(b0.toByte())
                    lastLineByteCount += 1L
                    break
                }
                lastLineByteCount += 2L
                val isLf = if (isUtf16Le) {
                    b0 == '\n'.code && b1 == 0
                } else {
                    b0 == 0 && b1 == '\n'.code
                }
                if (isLf) break
                appendToLine(b0.toByte())
                appendToLine(b1.toByte())
            }
        }
    }
}
