package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.InputStream
import uniffi.aperire_core.AssetStreamHandle
import uniffi.aperire_core.FfiBookIllustration
import uniffi.aperire_core.FfiBookSearchMatch
import uniffi.aperire_core.FfiChapter
import uniffi.aperire_core.FfiChapterBundle
import uniffi.aperire_core.FfiChapterSearchResult
import uniffi.aperire_core.FfiChineseConversionMode
import uniffi.aperire_core.FfiParsedBook
import uniffi.aperire_core.FfiTocNode

internal fun FfiParsedBook.toDomainParsedBook(fallbackFormat: String? = null): ParsedBook = ParsedBook(
    title = title,
    format = format.ifBlank { fallbackFormat ?: BookFormat.EPUB.extension },
    charset = charset,
    author = author,
    authors = authors.ifEmpty { BookMetadataSanitizer.splitCreators(author) },
    description = description,
    series = series,
    seriesPosition = seriesPosition,
    bookUuid = bookUuid,
    wordCount = wordCount,
    chapters = chapters.map { it.toDomain() },
    tocTree = tocTree.map { it.toDomain() },
    coverPath = coverPath,
    originalTitle = originalTitle,
    titleSort = titleSort,
    authorSort = authorSort,
    subtitle = subtitle,
    illustrator = illustrator,
    illustrators = illustrators.ifEmpty { BookMetadataSanitizer.splitCreators(illustrator) },
    translator = translator,
    translators = translators.ifEmpty { BookMetadataSanitizer.splitCreators(translator) },
    publisher = publisher,
    publishDate = publishDate,
    extent = extent,
    publicationType = publicationType,
    sourceUrl = sourceUrl,
    isbn = isbn,
    language = language,
    subjects = subjects,
    subjectList = subjectList.ifEmpty { BookMetadataSanitizer.splitSubjects(subjects) },
    rights = rights,
    pageProgressionDirection = pageProgressionDirection,
    primaryWritingMode = primaryWritingMode,
)

internal fun FfiChapter.toDomain(): Chapter = Chapter(
    bookId = 0L,
    index = index,
    title = title,
    startByteOffset = startByteOffset,
    byteLength = byteLength,
    resourcePath = resourcePath,
    charCount = charCount,
    anchorId = anchorId,
)

internal fun Chapter.toFfi(): FfiChapter = FfiChapter(
    index = index,
    title = title,
    startByteOffset = startByteOffset,
    byteLength = byteLength,
    resourcePath = resourcePath,
    charCount = charCount,
    anchorId = anchorId,
)

internal fun FfiTocNode.toDomain(): TocNode = TocNode(
    id = id,
    title = title,
    level = level,
    targetChapterIndex = targetChapterIndex,
    targetAnchor = targetAnchor,
    children = children.map { it.toDomain() },
)

internal fun FfiChapterBundle.toDomain(): ChapterBundlePayload = ChapterBundlePayload(
    chapterIndex = chapterIndex,
    externalCssUrls = externalCssUrls,
    inlineCss = inlineCss,
    bodyClasses = bodyClasses,
    sectionHtml = sectionHtml,
    isFixedLayout = isFixedLayout,
    viewportWidth = viewportWidth,
    viewportHeight = viewportHeight,
)

internal fun ChapterBundlePayload.toFfi(): FfiChapterBundle = FfiChapterBundle(
    chapterIndex = chapterIndex,
    externalCssUrls = externalCssUrls,
    inlineCss = inlineCss,
    bodyClasses = bodyClasses,
    sectionHtml = sectionHtml,
    isFixedLayout = isFixedLayout,
    viewportWidth = viewportWidth,
    viewportHeight = viewportHeight,
)

internal fun FfiBookIllustration.toDomain(): BookIllustration = BookIllustration(
    path = path,
    chapterIndex = chapterIndex,
    chapterTitle = chapterTitle,
    alt = alt,
    width = width,
    height = height,
    blockIndex = blockIndex,
)

internal fun BookIllustration.toFfi(): FfiBookIllustration = FfiBookIllustration(
    path = path,
    chapterIndex = chapterIndex,
    chapterTitle = chapterTitle,
    alt = alt,
    width = width,
    height = height,
    blockIndex = blockIndex,
)

internal fun ChineseConversionMode.toFfi(): FfiChineseConversionMode = when (this) {
    ChineseConversionMode.None -> FfiChineseConversionMode.NONE
    ChineseConversionMode.ToSimplified -> FfiChineseConversionMode.TO_SIMPLIFIED
    ChineseConversionMode.ToTraditional -> FfiChineseConversionMode.TO_TRADITIONAL
}

internal fun FfiBookSearchMatch.toDomain(): BookSearchMatch = BookSearchMatch(
    chapterIndex = chapterIndex,
    chapterTitle = chapterTitle,
    blockIndex = blockIndex,
    chapterProgress = chapterProgress,
    snippet = snippet,
    matchStartInSnippet = matchStartInSnippet,
    matchEndInSnippet = matchEndInSnippet,
    occurrenceIndexInBlock = occurrenceIndexInBlock,
    occurrenceIndexInChapter = occurrenceIndexInChapter,
)

internal fun FfiChapterSearchResult.toDomain(): ChapterSearchGroup = ChapterSearchGroup(
    chapterIndex = chapterIndex,
    chapterTitle = chapterTitle,
    matchCount = matchCount,
    matches = matches?.map { it.toDomain() },
)

internal class RustAssetInputStream(
    private val handle: AssetStreamHandle,
    private val chunkSize: UInt = 65536u,
) : InputStream() {
    private var buffer: ByteArray = EMPTY_BYTES
    private var offset: Int = 0
    private var closed: Boolean = false

    override fun read(): Int {
        if (!ensureChunk()) return -1
        return buffer[offset++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!ensureChunk()) return -1
        val avail = buffer.size - offset
        val toCopy = minOf(len, avail)
        System.arraycopy(buffer, offset, b, off, toCopy)
        offset += toCopy
        return toCopy
    }

    private fun ensureChunk(): Boolean {
        if (closed) return false
        if (offset < buffer.size) return true
        val next = handle.nextChunk(chunkSize)
        if (next.isEmpty()) {
            buffer = EMPTY_BYTES
            offset = 0
            return false
        }
        buffer = next
        offset = 0
        return true
    }

    override fun close() {
        if (closed) return
        closed = true
        buffer = EMPTY_BYTES
        offset = 0
        runCatching { handle.release() }
        runCatching { handle.close() }
    }

    private companion object {
        val EMPTY_BYTES = ByteArray(0)
    }
}
