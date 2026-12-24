package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.HtmlBlockExtractor
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.ByteArrayOutputStream
import java.io.File

object EpubParser {

    private const val MAX_COVER_ENTRY_BYTES = 32 * 1024 * 1024

    fun parseEpub(file: File, fallbackTitle: String): ParsedBook =
        EpubArchive.open(file).use { archive -> parseEpub(archive, fallbackTitle) }

    fun parseEpub(archive: EpubArchive, fallbackTitle: String): ParsedBook {
        val pkg = EpubMetadataParser.parsePackage(archive, fallbackTitle)
        val result = EpubTocParser.buildChapters(pkg, archive)

        return ParsedBook(
            title = pkg.title.ifEmpty { fallbackTitle },
            format = BookFormat.EPUB.extension,
            charset = "UTF-8",
            author = pkg.author,
            authors = pkg.authors,
            description = pkg.description,
            series = pkg.series,
            seriesPosition = pkg.seriesPosition,
            bookUuid = pkg.bookUuid,
            wordCount = result.wordCount,
            chapters = result.chapters,
            tocTree = result.tocTree,
            coverPath = pkg.coverPath,
            originalTitle = pkg.originalTitle,
            titleSort = pkg.fileAsTitle,
            authorSort = pkg.fileAsAuthor,
            subtitle = pkg.subtitle,
            illustrator = pkg.illustrator,
            illustrators = pkg.illustrators,
            translator = pkg.translator,
            translators = pkg.translators,
            publisher = pkg.publisher,
            publishDate = pkg.publishDate,
            extent = pkg.extent,
            publicationType = pkg.publicationType,
            sourceUrl = pkg.sourceUrl,
            isbn = pkg.isbn,
            language = pkg.language,
            subjects = pkg.subjects,
            subjectList = pkg.subjectList,
            rights = pkg.rights,
            pageProgressionDirection = pkg.pageProgressionDirection,
            primaryWritingMode = pkg.primaryWritingMode
        )
    }

    fun readCoverBytes(archive: BookArchive, coverPath: String?): ByteArray? {
        if (coverPath == null || !archive.hasEntry(coverPath)) return null
        return archive.useEntryStream(coverPath) { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_COVER_ENTRY_BYTES) return@useEntryStream null
                output.write(buffer, 0, read)
            }
            output.toByteArray().takeIf { it.isNotEmpty() }
        }
    }

    fun readCoverBytes(archive: EpubArchive): ByteArray? =
        readCoverBytes(archive, EpubMetadataParser.findCoverPath(archive))

    fun extractChapterSnippet(
        archive: BookArchive,
        resourcePaths: List<String>,
        maxLength: Int
    ): String {
        if (maxLength <= 0) return ""
        for (path in resourcePaths) {
            val entryName = archive.extractEntryPath(path)
            if (!archive.hasEntry(entryName)) continue
            val text = HtmlBlockExtractor.extractVisibleSnippet(archive.readTextPrefix(entryName), maxLength)
            if (text.isNotEmpty()) return text
        }
        return ""
    }

    fun extractChapterBlocks(
        archive: BookArchive,
        chapter: Chapter
    ): List<String> {
        if (chapter.isCover) return emptyList()
        val rawPaths = chapter.resourcePaths.ifEmpty { listOfNotNull(chapter.primaryResourcePath) }
        if (rawPaths.isEmpty()) return emptyList()

        val blocks = ArrayList<String>()
        for (path in rawPaths) {
            val entryName = archive.extractEntryPath(path)
            if (!archive.hasEntry(entryName)) continue
            HtmlBlockExtractor.extractBlocksFromHtml(archive.readTextLenient(entryName), blocks)
        }
        return blocks
    }

    fun extractSearchBlocks(
        archive: BookArchive,
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String> {
        val blocks = extractChapterBlocks(archive, chapter)
        if (conversionMode == ChineseConversionMode.None || blocks.isEmpty()) return blocks
        return blocks.map { ChineseScriptConverter.convertText(it, conversionMode) }
    }

    fun searchChapter(
        archive: BookArchive,
        chapter: Chapter,
        query: String,
        maxMatches: Int = Int.MAX_VALUE,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<BookSearchMatch> {
        if (query.isEmpty() || maxMatches <= 0 || chapter.isCover) return emptyList()
        val effectiveQuery = ChineseScriptConverter.convertText(query, conversionMode)
        val blocks = extractSearchBlocks(
            archive = archive,
            chapter = chapter,
            conversionMode = conversionMode
        )
        if (blocks.isEmpty()) return emptyList()
        val displayTitle = ChineseScriptConverter.convertText(chapter.title, conversionMode)
        return BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = chapter.index,
            chapterTitle = displayTitle,
            blocks = blocks,
            query = effectiveQuery,
            maxMatches = maxMatches,
            options = options
        )
    }
}
