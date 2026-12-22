package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.ByteArrayOutputStream
import java.io.File
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object EpubParser {

    private const val MAX_COVER_ENTRY_BYTES = 32 * 1024 * 1024
    /** Aligns with web-reader/src/utils.ts BLOCK_SELECTOR so search jump blockIndex matches DOM order. */
    private const val SEARCH_BLOCK_SELECTOR =
        "p, h1, h2, h3, h4, h5, h6, blockquote, pre, div.paragraph, div.image-wrapper, div.center, div.illust, figure, img, svg:has(image)"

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
            translator = pkg.translator,
            publisher = pkg.publisher,
            publishDate = pkg.publishDate,
            extent = pkg.extent,
            publicationType = pkg.publicationType,
            sourceUrl = pkg.sourceUrl,
            isbn = pkg.isbn,
            language = pkg.language,
            subjects = pkg.subjects,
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
        for (path in resourcePaths) {
            val entryName = archive.extractEntryPath(path)
            if (!archive.hasEntry(entryName)) continue
            val text = extractFirstVisibleText(archive.readTextPrefix(entryName), maxLength)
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
            extractBlocksFromHtml(archive.readTextLenient(entryName), blocks)
        }
        return blocks
    }

    fun extractSearchBlocks(
        archive: BookArchive,
        chapter: Chapter,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String> {
        if (chapter.isCover) return emptyList()
        val rawPaths = chapter.resourcePaths.ifEmpty { listOfNotNull(chapter.primaryResourcePath) }
        if (rawPaths.isEmpty()) return emptyList()

        val blocks = ArrayList<String>()
        for (path in rawPaths) {
            val entryName = archive.extractEntryPath(path)
            if (!archive.hasEntry(entryName)) continue
            extractBlocksFromHtml(archive.readTextLenient(entryName), blocks)
        }
        return convertSearchBlocks(blocks, conversionMode)
    }

    fun extractSearchBlocksIfCandidate(
        archive: BookArchive,
        chapter: Chapter,
        effectiveQuery: String,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String>? {
        if (effectiveQuery.isEmpty() || chapter.isCover) return null
        val rawPaths = chapter.resourcePaths.ifEmpty { listOfNotNull(chapter.primaryResourcePath) }
        if (rawPaths.isEmpty()) return null

        val entryHtmls = ArrayList<String>(rawPaths.size)
        var anyCandidateHit = false
        for (path in rawPaths) {
            val entryName = archive.extractEntryPath(path)
            if (!archive.hasEntry(entryName)) continue
            val rawHtml = archive.readTextLenient(entryName)
            val prefilterHtml = if (conversionMode == ChineseConversionMode.None) {
                rawHtml
            } else {
                ChineseScriptConverter.convertText(rawHtml, conversionMode)
            }
            entryHtmls.add(rawHtml)
            if (!anyCandidateHit && mayContainQuery(prefilterHtml, effectiveQuery, options.matchCase)) {
                anyCandidateHit = true
            }
        }
        if (!anyCandidateHit) return null

        val blocks = ArrayList<String>()
        for (html in entryHtmls) {
            extractBlocksFromHtml(html, blocks)
        }
        return convertSearchBlocks(blocks, conversionMode)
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
        val blocks = extractSearchBlocksIfCandidate(
            archive = archive,
            chapter = chapter,
            effectiveQuery = effectiveQuery,
            options = options,
            conversionMode = conversionMode
        ) ?: return emptyList()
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

    private fun convertSearchBlocks(
        blocks: MutableList<String>,
        conversionMode: ChineseConversionMode
    ): List<String> {
        if (conversionMode == ChineseConversionMode.None || blocks.isEmpty()) return blocks
        for (i in blocks.indices) {
            blocks[i] = ChineseScriptConverter.convertText(blocks[i], conversionMode)
        }
        return blocks
    }

    private fun extractFirstVisibleText(prefix: String, maxLength: Int): String {
        val len = prefix.length
        val bodyStartIdx = prefix.indexOf("<body", ignoreCase = true).let {
            if (it != -1) prefix.indexOf('>', it).let { gt -> if (gt != -1) gt + 1 else 0 } else 0
        }
        val sb = StringBuilder(maxLength)
        var i = bodyStartIdx
        var inTag = false
        var inScriptOrStyle = false

        while (i < len && sb.length < maxLength) {
            val c = prefix[i]
            if (c == '<') {
                inTag = true
                if (prefix.startsWith("<script", i, ignoreCase = true) ||
                    prefix.startsWith("<style", i, ignoreCase = true)
                ) {
                    inScriptOrStyle = true
                } else if (prefix.startsWith("</script>", i, ignoreCase = true)) {
                    inScriptOrStyle = false
                    i += 8
                    inTag = false
                } else if (prefix.startsWith("</style>", i, ignoreCase = true)) {
                    inScriptOrStyle = false
                    i += 7
                    inTag = false
                }
            } else if (c == '>') {
                inTag = false
            } else if (!inTag && !inScriptOrStyle) {
                if (c == '&') {
                    when {
                        prefix.startsWith("&nbsp;", i, ignoreCase = true) -> { sb.append(' '); i += 6; continue }
                        prefix.startsWith("&quot;", i, ignoreCase = true) -> { sb.append('"'); i += 6; continue }
                        prefix.startsWith("&apos;", i, ignoreCase = true) -> { sb.append('\''); i += 6; continue }
                        prefix.startsWith("&#39;", i, ignoreCase = true) -> { sb.append('\''); i += 5; continue }
                        prefix.startsWith("&amp;", i, ignoreCase = true) -> { sb.append('&'); i += 5; continue }
                        prefix.startsWith("&lt;", i, ignoreCase = true) -> { sb.append('<'); i += 4; continue }
                        prefix.startsWith("&gt;", i, ignoreCase = true) -> { sb.append('>'); i += 4; continue }
                    }
                }
                if (!c.isWhitespace() || (sb.isNotEmpty() && !sb.last().isWhitespace())) {
                    sb.append(if (c.isWhitespace()) ' ' else c)
                }
            }
            i++
        }
        return sb.toString().trim()
    }

    private fun extractBlocksFromHtml(html: String, out: MutableList<String>) {
        val doc = Jsoup.parse(normalizeRawChapterHtml(html))
        doc.select("script, style, rt, rp").remove()
        val body = doc.body()
        val matchedElements = body.select(SEARCH_BLOCK_SELECTOR)
        if (matchedElements.isEmpty()) return

        // 通过向上追溯祖先标记存在嵌套匹配块的父节点，将 O(N^2) selectFirst 降为 O(M * depth)
        val matchedSet = matchedElements.toHashSet()
        val hasNestedBlock = HashSet<Element>()
        for (el in matchedElements) {
            var parent = el.parent()
            while (parent != null && parent !== body) {
                if (parent in matchedSet && !hasNestedBlock.add(parent)) break
                parent = parent.parent()
            }
        }
        for (el in matchedElements) {
            out.add(if (el in hasNestedBlock) el.ownText().trim() else el.text().trim())
        }
    }

    private fun mayContainQuery(html: String, query: String, matchCase: Boolean): Boolean {
        val ignoreCase = !matchCase
        if (html.indexOf(query, ignoreCase = ignoreCase) >= 0) return true
        if (query.length <= 1 || html.indexOf(query[0], ignoreCase = ignoreCase) < 0) return false
        return containsQueryIgnoringTags(html, query, ignoreCase)
    }

    /** 零分配流式跳过 HTML 标签匹配跨标签词组（如 `<b>foo</b>bar`），避免为全书每章分配去标签整串。 */
    private fun containsQueryIgnoringTags(html: String, query: String, ignoreCase: Boolean): Boolean {
        val len = html.length
        val firstChar = query[0]
        var i = findBodyStartOffset(html)
        var inTag = false
        while (i < len) {
            val c = html[i]
            if (c == '<') {
                inTag = true
            } else if (inTag) {
                if (c == '>') inTag = false
            } else if (c.equals(firstChar, ignoreCase = ignoreCase) && matchesQueryIgnoringTagsAt(html, i + 1, query, ignoreCase)) {
                return true
            }
            i++
        }
        return false
    }

    private fun findBodyStartOffset(html: String): Int {
        val bodyIdx = html.indexOf("<body", ignoreCase = true)
        if (bodyIdx < 0) return 0
        val gt = html.indexOf('>', bodyIdx)
        return if (gt >= 0) gt + 1 else 0
    }

    private fun matchesQueryIgnoringTagsAt(html: String, startIndex: Int, query: String, ignoreCase: Boolean): Boolean {
        val len = html.length
        val qLen = query.length
        var hi = startIndex
        var qi = 1
        var inTag = false
        while (hi < len && qi < qLen) {
            val hc = html[hi++]
            if (hc == '<') {
                inTag = true
            } else if (inTag) {
                if (hc == '>') inTag = false
            } else {
                if (!hc.equals(query[qi], ignoreCase = ignoreCase)) return false
                qi++
            }
        }
        return qi == qLen
    }
}
