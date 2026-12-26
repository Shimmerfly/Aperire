package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.data.parser.trimIncompleteUtf8TrailingBytes
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.WordCounter
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import java.io.InputStream
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal data class EpubTocItem(
    val title: String,
    val href: String,
    val children: List<EpubTocItem> = emptyList()
)

internal data class EpubChaptersResult(
    val chapters: List<Chapter>,
    val wordCount: Long,
    val tocTree: List<TocNode> = emptyList()
)

internal object EpubTocParser {

    private const val HEADING_SNIFF_MAX_BYTES = 8192
    private const val MAX_MERGED_SLICE_COUNT = 8
    private const val MAX_MERGED_CHAPTER_BYTES = 96L * 1024L
    private const val MAX_HEADING_LENGTH = 60

    private val HEADING_REGEX = Regex("""<h[12]\b[^>]*>(.*?)</h[12]>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
    private val FALLBACK_CHAPTER_EXTENSIONS = setOf("xhtml", "html", "htm")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    internal fun sniffHtmlHeading(html: String, bookTitle: String): String? {
        val raw = HEADING_REGEX.find(html)?.groupValues?.get(1) ?: return null
        val plain = Parser.unescapeEntities(HTML_TAG_REGEX.replace(raw, ""), false).trim()
        return plain.takeIf {
            it.isNotEmpty() && it.length <= MAX_HEADING_LENGTH && !it.equals(bookTitle, ignoreCase = true)
        }
    }

    internal fun parseToc(archive: EpubArchive, packageInfo: EpubPackageInfo): List<EpubTocItem> {
        val navItem = packageInfo.manifest.values.firstOrNull { it.properties.contains("nav", ignoreCase = true) }
        if (navItem != null && archive.hasEntry(navItem.fullPath)) {
            val navItems = extractTocFromNav(archive, navItem)
            if (navItems.isNotEmpty()) return navItems
        }

        val ncxItem = packageInfo.spineTocId?.let { tocId ->
            packageInfo.manifest[tocId]
                ?: packageInfo.manifest.values.firstOrNull { it.id.equals(tocId, ignoreCase = true) }
        } ?: packageInfo.manifest.values.firstOrNull {
            it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) ||
                it.id.equals("ncx", ignoreCase = true) ||
                it.fullPath.endsWith(".ncx", ignoreCase = true)
        }
        if (ncxItem != null && archive.hasEntry(ncxItem.fullPath)) {
            val ncxItems = extractTocFromNcx(archive, ncxItem.fullPath)
            if (ncxItems.isNotEmpty()) return ncxItems
        }

        val fallbackNcxPath = archive.findFirstEntry { it.endsWith(".ncx", ignoreCase = true) }
        if (fallbackNcxPath != null) {
            val ncxItems = extractTocFromNcx(archive, fallbackNcxPath)
            if (ncxItems.isNotEmpty()) return ncxItems
        }

        return emptyList()
    }

    internal fun flattenToc(items: List<EpubTocItem>): List<EpubTocItem> {
        val result = ArrayList<EpubTocItem>()
        fun collect(item: EpubTocItem, parentHref: String?) {
            val hasHref = item.href.isNotEmpty()
            val isDuplicateOfParent = hasHref && !parentHref.isNullOrEmpty() && (
                parentHref.equals(item.href, ignoreCase = true) || (
                    !parentHref.contains('#') && !item.href.contains('#') &&
                        ReaderPathMath.normalizePath(parentHref)
                            .equals(ReaderPathMath.normalizePath(item.href), ignoreCase = true)
                    )
                )
            if (hasHref && !isDuplicateOfParent) {
                result.add(item)
            }
            val nextParent = if (hasHref && !isDuplicateOfParent) item.href else parentHref
            for (child in item.children) {
                collect(child, nextParent)
            }
        }
        for (item in items) collect(item, null)
        return result
    }

    internal fun buildChapters(
        packageInfo: EpubPackageInfo,
        archive: EpubArchive
    ): EpubChaptersResult {
        val tocTree = parseToc(archive, packageInfo)
        val flatToc = flattenToc(tocTree)
        val bookTitle = packageInfo.title.trim()

        val tocItemsBySpine = HashMap<String, MutableList<EpubTocItem>>()
        for (item in flatToc) {
            val filePath = archive.extractEntryPath(item.href)
            tocItemsBySpine.getOrPut(filePath.lowercase()) { ArrayList() }.add(item)
        }

        val scratchBuffer = ByteArray(16 * 1024)
        val headingBuf = ByteArray(HEADING_SNIFF_MAX_BYTES)
        var totalWordCount = 0L

        val validSpinePaths = packageInfo.spine.filter { archive.hasEntry(ReaderPathMath.normalizePath(it)) }
        val effectiveSpine = when {
            validSpinePaths.isNotEmpty() -> validSpinePaths
            packageInfo.spine.isNotEmpty() -> packageInfo.spine
            else -> discoverFallbackHtmlSpine(archive, packageInfo)
        }

        val spineMetas = effectiveSpine.mapIndexed { index, entryPath ->
            val normPath = ReaderPathMath.normalizePath(entryPath)
            val byteSize = archive.getEntrySize(normPath)
            val tocItems = tocItemsBySpine[normPath.lowercase()] ?: emptyList()
            val isCover = index == 0 && (
                normPath.contains("cover", ignoreCase = true) ||
                    (packageInfo.coverPath != null && normPath.contains(packageInfo.coverPath.substringAfterLast('/'), ignoreCase = true))
                )
            val needsHeading = flatToc.isEmpty() || tocItems.isEmpty()

            var exactWords = 0L
            var heading: String? = null
            if (archive.hasEntry(normPath)) {
                var capturedLen = 0
                val streamed = archive.useEntryStream(normPath) { stream ->
                    if (needsHeading) {
                        val tee = PrefixCaptureInputStream(stream, headingBuf)
                        val count = WordCounter.countHtmlUtf8Stream(tee, scratchBuffer)
                        capturedLen = tee.capturedLength
                        count
                    } else {
                        WordCounter.countHtmlUtf8Stream(stream, scratchBuffer)
                    }
                } ?: 0L

                if (streamed >= 0L) {
                    exactWords = streamed
                    if (needsHeading && capturedLen > 0) {
                        val validLen = trimIncompleteUtf8TrailingBytes(headingBuf, capturedLen)
                        if (validLen > 0) {
                            heading = sniffHtmlHeading(String(headingBuf, 0, validLen, Charsets.UTF_8), bookTitle)
                        }
                    }
                } else {
                    val decoded = runCatching { archive.readTextLenient(normPath) }.getOrNull()
                    if (decoded != null) {
                        exactWords = WordCounter.countHtml(decoded)
                        if (needsHeading) {
                            val snippet = if (decoded.length > HEADING_SNIFF_MAX_BYTES) {
                                decoded.substring(0, HEADING_SNIFF_MAX_BYTES)
                            } else {
                                decoded
                            }
                            heading = sniffHtmlHeading(snippet, bookTitle)
                        }
                    }
                }
            }
            totalWordCount += exactWords

            SpineItemMeta(
                path = normPath,
                heading = heading,
                isCover = isCover,
                byteSize = byteSize,
                wordCount = exactWords,
                tocItems = tocItems
            )
        }

        val chapters = assembleLogicalChapters(spineMetas, flatToc)
        val normalizedTocTree = normalizeTocTree(tocTree)
        val finalTocTree = if (normalizedTocTree.isNotEmpty()) {
            buildTocTree(normalizedTocTree, chapters, lookup = ChapterIndexLookup(chapters))
        } else {
            chapters.map { ch ->
                TocNode(id = "ch_${ch.index}", title = ch.title, level = 0, targetChapterIndex = ch.index)
            }
        }

        return EpubChaptersResult(chapters = chapters, wordCount = totalWordCount, tocTree = finalTocTree)
    }

    internal fun normalizeTocTree(items: List<EpubTocItem>): List<EpubTocItem> {
        if (items.isEmpty()) return emptyList()
        val normalized = ArrayList<EpubTocItem>(items.size)
        var currentCategory: EpubTocItem? = null
        val categoryChildren = ArrayList<EpubTocItem>()

        fun flushCategory() {
            val cat = currentCategory ?: return
            val resolvedChildren = if (categoryChildren.isEmpty()) emptyList() else normalizeTocTree(categoryChildren)
            normalized.add(cat.copy(children = resolvedChildren))
            currentCategory = null
            categoryChildren.clear()
        }

        for (item in items) {
            if (item.href.isEmpty() && item.children.isEmpty()) {
                flushCategory()
                currentCategory = item
            } else if (currentCategory != null) {
                categoryChildren.add(item)
            } else {
                normalized.add(if (item.children.isEmpty()) item else item.copy(children = normalizeTocTree(item.children)))
            }
        }
        flushCategory()
        return normalized
    }

    internal class ChapterIndexLookup(chapters: List<Chapter>) {
        private val exactMap = HashMap<String, Chapter>()
        private val baseMap = HashMap<String, Chapter>()

        init {
            for (ch in chapters) {
                for (path in ch.resourcePaths) {
                    val hashIdx = path.indexOf('#')
                    if (hashIdx != -1) {
                        val normBase = ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(path.substring(0, hashIdx))).lowercase()
                        val rawAnchor = path.substring(hashIdx + 1)
                        val chAnchor = (if (rawAnchor.contains('%')) ReaderPathMath.safeDecodeUrl(rawAnchor) else rawAnchor).trim()
                        exactMap.putIfAbsent("$normBase#$chAnchor".lowercase(), ch)
                        baseMap.putIfAbsent(normBase, ch)
                    } else {
                        baseMap.putIfAbsent(ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(path)).lowercase(), ch)
                    }
                }
            }
        }

        fun findChapter(href: String): Chapter? {
            if (href.isEmpty()) return null
            val normBase = ReaderPathMath.normalizePath(
                ReaderPathMath.safeDecodeUrl(href.substringBefore('#').substringBefore('?'))
            ).lowercase()
            val decodedAnchor = ReaderPathMath.safeDecodeUrl(href.substringAfter('#', "").substringBefore('?')).trim()
            if (decodedAnchor.isNotEmpty()) {
                exactMap["$normBase#$decodedAnchor".lowercase()]?.let { return it }
            }
            return if (normBase.isNotEmpty()) baseMap[normBase] else null
        }
    }

    internal fun buildTocTree(
        tocItems: List<EpubTocItem>,
        chapters: List<Chapter>,
        level: Int = 0,
        idPrefix: String = "toc",
        lookup: ChapterIndexLookup = ChapterIndexLookup(chapters)
    ): List<TocNode> {
        if (tocItems.isEmpty()) return emptyList()
        return tocItems.mapIndexed { idx, item ->
            val nodeId = "${idPrefix}_${level}_$idx"
            val targetChapter = if (item.href.isNotEmpty()) lookup.findChapter(item.href) else null
            val explicitAnchor = item.href.substringAfter('#', "").takeIf { it.isNotEmpty() }
            val anchor = explicitAnchor
                ?: targetChapter?.anchorId
                ?: targetChapter?.primaryResourcePath?.substringAfter('#', "")?.takeIf { it.isNotEmpty() }
            TocNode(
                id = nodeId,
                title = item.title,
                level = level,
                targetChapterIndex = targetChapter?.index,
                targetAnchor = anchor,
                children = if (item.children.isEmpty()) {
                    emptyList()
                } else {
                    buildTocTree(item.children, chapters, level + 1, nodeId, lookup)
                }
            )
        }
    }

    private data class SpineItemMeta(
        val path: String,
        val heading: String?,
        val isCover: Boolean,
        val byteSize: Long,
        val wordCount: Long,
        val tocItems: List<EpubTocItem>
    )

    private class ChapterDraft(
        val title: String,
        initialPath: String,
        initialByteLength: Long,
        initialWordCount: Long
    ) {
        val spinePaths = ArrayList<String>(4).apply { add(initialPath) }
        var byteLength: Long = initialByteLength
        var wordCount: Long = initialWordCount

        fun toChapter(index: Int): Chapter {
            val firstPath = spinePaths.firstOrNull().orEmpty()
            return Chapter(
                bookId = 0L,
                index = index,
                title = title,
                byteLength = byteLength,
                resourcePath = spinePaths.joinToString("|"),
                charCount = wordCount,
                anchorId = firstPath.substringAfter('#', "").takeIf { it.isNotEmpty() }
            )
        }
    }

    /** 在单次流式读取中顺带截留前 N 字节用于标题嗅探，避免对同一 ZIP 条目二次解压。 */
    private class PrefixCaptureInputStream(
        private val delegate: InputStream,
        private val prefixBuf: ByteArray
    ) : InputStream() {
        var capturedLength: Int = 0
            private set

        override fun read(): Int {
            val b = delegate.read()
            if (b != -1 && capturedLength < prefixBuf.size) {
                prefixBuf[capturedLength++] = b.toByte()
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = delegate.read(b, off, len)
            if (read > 0 && capturedLength < prefixBuf.size) {
                val toCopy = minOf(read, prefixBuf.size - capturedLength)
                System.arraycopy(b, off, prefixBuf, capturedLength, toCopy)
                capturedLength += toCopy
            }
            return read
        }

        override fun close() = delegate.close()
    }

    private fun assembleLogicalChapters(
        spineMetas: List<SpineItemMeta>,
        flatToc: List<EpubTocItem>
    ): List<Chapter> {
        val chapters = ArrayList<Chapter>()
        if (flatToc.isEmpty()) {
            appendFallbackSpineChapters(spineMetas, chapters)
        } else {
            appendTocGuidedChapters(spineMetas, chapters)
        }
        if (chapters.isEmpty() && flatToc.isNotEmpty()) {
            val baseCounts = HashMap<String, Int>()
            for (item in flatToc) {
                val basePath = ReaderPathMath.normalizePath(item.href.substringBefore('|').substringBefore('#')).lowercase()
                if (basePath.isNotEmpty()) {
                    baseCounts[basePath] = (baseCounts[basePath] ?: 0) + 1
                }
            }
            val seenPaths = HashSet<String>()
            for (item in flatToc) {
                val firstPath = item.href.substringBefore('|')
                val basePath = ReaderPathMath.normalizePath(firstPath.substringBefore('#')).lowercase()
                if (basePath.isNotEmpty() && !seenPaths.add(basePath)) continue
                val isMultiTocFile = (baseCounts[basePath] ?: 0) > 1
                chapters.add(
                    Chapter(
                        bookId = 0L,
                        index = chapters.size,
                        title = item.title,
                        resourcePath = if (isMultiTocFile) firstPath.substringBefore('#') else item.href,
                        anchorId = if (isMultiTocFile) {
                            null
                        } else {
                            firstPath.substringAfter('#', "").takeIf { it.isNotEmpty() }
                        }
                    )
                )
            }
        }
        return chapters
    }

    private fun appendFallbackSpineChapters(
        spineMetas: List<SpineItemMeta>,
        chapters: MutableList<Chapter>
    ) {
        for (meta in spineMetas) {
            val title = meta.heading?.ifEmpty { null }
                ?: if (meta.isCover) "封面" else "第 ${chapters.size + 1} 节"
            chapters.add(
                Chapter(
                    bookId = 0L,
                    index = chapters.size,
                    title = title,
                    byteLength = meta.byteSize,
                    resourcePath = meta.path,
                    charCount = meta.wordCount
                )
            )
        }
    }

    private fun appendTocGuidedChapters(
        spineMetas: List<SpineItemMeta>,
        chapters: MutableList<Chapter>
    ) {
        var currentDraft: ChapterDraft? = null
        for (meta in spineMetas) {
            currentDraft = stepTocGuidedDraft(meta, currentDraft, chapters)
        }
        currentDraft?.let { chapters.add(it.toChapter(chapters.size)) }
    }

    private fun stepTocGuidedDraft(
        meta: SpineItemMeta,
        currentDraft: ChapterDraft?,
        chapters: MutableList<Chapter>
    ): ChapterDraft? {
        if (meta.tocItems.size > 1) {
            currentDraft?.let { chapters.add(it.toChapter(chapters.size)) }
            val primaryTitle = meta.tocItems
                .firstOrNull { !it.href.contains('#') && it.title.isNotEmpty() }
                ?.title
                ?: meta.tocItems.firstOrNull { it.title.isNotEmpty() }?.title
                ?: "第 ${chapters.size + 1} 节"
            chapters.add(
                Chapter(
                    bookId = 0L,
                    index = chapters.size,
                    title = primaryTitle,
                    byteLength = meta.byteSize,
                    resourcePath = meta.path,
                    charCount = meta.wordCount,
                    anchorId = null
                )
            )
            return null
        }
        if (meta.tocItems.size == 1) {
            currentDraft?.let { chapters.add(it.toChapter(chapters.size)) }
            val item = meta.tocItems.first()
            return ChapterDraft(
                title = item.title.ifEmpty { "第 ${chapters.size + 1} 节" },
                initialPath = item.href.ifEmpty { meta.path },
                initialByteLength = meta.byteSize,
                initialWordCount = meta.wordCount
            )
        }
        val canMerge = currentDraft != null &&
            currentDraft.spinePaths.size < MAX_MERGED_SLICE_COUNT &&
            (currentDraft.byteLength + meta.byteSize) <= MAX_MERGED_CHAPTER_BYTES
        if (canMerge) {
            currentDraft.spinePaths.add(meta.path)
            currentDraft.byteLength += meta.byteSize
            currentDraft.wordCount += meta.wordCount
            return currentDraft
        }
        currentDraft?.let { chapters.add(it.toChapter(chapters.size)) }
        val title = if (meta.isCover) {
            "封面"
        } else {
            meta.heading?.ifEmpty { null }
                ?: if (chapters.isEmpty()) "序言" else "第 ${chapters.size + 1} 节"
        }
        return ChapterDraft(title, meta.path, meta.byteSize, meta.wordCount)
    }

    private fun extractTocFromNav(archive: EpubArchive, navItem: EpubManifestItem): List<EpubTocItem> {
        val navBaseDir = if (navItem.fullPath.contains('/')) navItem.fullPath.substringBeforeLast('/') + "/" else ""
        val doc = Jsoup.parse(normalizeRawChapterHtml(archive.readTextLenient(navItem.fullPath)))

        val tocNav = doc.select("*|nav").firstOrNull { nav ->
            nav.attributes().any { attr ->
                (attr.key.equals("type", ignoreCase = true) || attr.key.endsWith(":type", ignoreCase = true)) &&
                    attr.value.trim().split(WHITESPACE_REGEX).any { it.equals("toc", ignoreCase = true) }
            } || nav.hasClass("toc") || nav.id().equals("toc", ignoreCase = true)
        } ?: doc.selectFirst("*|nav:has(*|ol), *|nav:has(*|ul)") ?: doc.selectFirst("*|nav") ?: return emptyList()

        val topList = tocNav.selectFirst("> *|ol, > *|ul") ?: tocNav.selectFirst("*|ol, *|ul") ?: return emptyList()

        fun parseList(listEl: Element): List<EpubTocItem> {
            val items = ArrayList<EpubTocItem>()
            for (li in listEl.children()) {
                if (!li.localTagName().equals("li", ignoreCase = true)) continue
                val a = li.selectFirst("> *|a, > *|span > *|a") ?: li.selectFirst("*|a")
                val title = a?.text()?.trim()
                    ?: li.selectFirst("> *|span, > *|h1, > *|h2, > *|h3")?.text()?.trim()
                    ?: ""
                val rawHref = a?.attr("href")?.trim().orEmpty()
                val subList = li.selectFirst("> *|ol, > *|ul") ?: li.selectFirst("*|ol, *|ul")
                val subItems = if (subList != null) parseList(subList) else emptyList()

                if (title.isNotEmpty() && rawHref.isNotEmpty()) {
                    val resolvedHref = resolveTocHref(archive, navItem.fullPath, navBaseDir, rawHref)
                    items.add(EpubTocItem(title = title, href = resolvedHref, children = subItems))
                } else if (title.isNotEmpty()) {
                    items.add(EpubTocItem(title = title, href = "", children = subItems))
                }
            }
            return items
        }
        return parseList(topList)
    }

    private fun extractTocFromNcx(archive: EpubArchive, ncxPath: String): List<EpubTocItem> {
        val ncxBaseDir = if (ncxPath.contains('/')) ncxPath.substringBeforeLast('/') + "/" else ""
        val doc = Jsoup.parse(archive.readTextLenient(ncxPath), "", Parser.xmlParser())
        val navMap = doc.selectFirst("*|navMap") ?: return emptyList()

        fun parseNavPoint(np: Element): EpubTocItem? {
            val label = np.selectFirst("> *|navLabel > *|text")?.text()?.trim() ?: return null
            val rawSrc = np.selectFirst("> *|content")?.attr("src")?.trim().orEmpty()
            val resolvedHref = if (rawSrc.isNotEmpty()) resolveTocHref(archive, ncxPath, ncxBaseDir, rawSrc) else ""
            val subPoints = np.select("> *|navPoint").mapNotNull(::parseNavPoint)
            return EpubTocItem(title = label, href = resolvedHref, children = subPoints)
        }
        return navMap.select("> *|navPoint").mapNotNull(::parseNavPoint)
    }

    private fun resolveTocHref(archive: EpubArchive, docPath: String, baseDir: String, rawHref: String): String {
        val fullHref = if (rawHref.startsWith("#")) {
            docPath + rawHref
        } else {
            ReaderPathMath.resolveRelative(baseDir, ReaderPathMath.safeDecodeUrl(rawHref))
        }
        val (filePath, anchor) = archive.splitHref(fullHref)
        return if (!anchor.isNullOrEmpty()) "$filePath#$anchor" else filePath
    }

    private fun discoverFallbackHtmlSpine(archive: EpubArchive, packageInfo: EpubPackageInfo): List<String> {
        val navPaths = packageInfo.manifest.values
            .filter { it.properties.contains("nav", ignoreCase = true) }
            .mapTo(HashSet()) { it.fullPath.lowercase() }
        return archive.listEntries()
            .filter { path ->
                path.substringAfterLast('.', "").lowercase() in FALLBACK_CHAPTER_EXTENSIONS &&
                    path.lowercase() !in navPaths
            }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
}
