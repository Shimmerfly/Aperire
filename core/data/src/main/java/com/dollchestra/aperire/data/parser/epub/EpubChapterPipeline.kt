package com.dollchestra.aperire.data.parser.epub

import androidx.collection.LruCache
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.CachedChapterBundle
import com.dollchestra.aperire.data.parser.HtmlBlockExtractor
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import java.util.IdentityHashMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeVisitor

/**
 * 富文本章节清洗、多分卷切片合并与舞台结构管道（EPUB / MOBI / AZW3）。
 *
 * 内部 LRU 缓存与 in-flight 去重表线程安全；所有 Jsoup DOM 变换在单遍遍历内局部完成。
 */
class EpubChapterPipeline(
    maxCacheBytes: Int = DEFAULT_CACHE_BYTES
) {
    private val processedBundleCache = object : LruCache<String, CachedChapterBundle>(maxCacheBytes) {
        override fun sizeOf(key: String, value: CachedChapterBundle): Int = value.estimatedByteSize
    }
    private val imageDimensionsCache = LruCache<String, Pair<Int, Int>>(512)
    private val inFlightParses = ConcurrentHashMap<String, CompletableFuture<CachedChapterBundle>>()

    fun clearCache() {
        processedBundleCache.evictAll()
        imageDimensionsCache.evictAll()
    }

    fun trimToSize(maxBytes: Int) {
        processedBundleCache.trimToSize(maxBytes.coerceAtLeast(0))
    }

    fun processChapterBundle(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/"
    ): CachedChapterBundle {
        val normPrefix = normalizeResourcePrefix(resourcePrefix)
        val normalizedTarget = archive.extractEntryPath(targetPath)
        val targetChapter = resolvedChapter ?: findMatchingChapter(targetPath, normalizedTarget, chapters)
        val chapterIndex = targetChapter?.index ?: 0
        val cacheKey = "$bookId:$normalizedTarget:$chapterIndex:$normPrefix"

        processedBundleCache.get(cacheKey)?.let { return it }

        val newFuture = CompletableFuture<CachedChapterBundle>()
        val existingFuture = inFlightParses.putIfAbsent(cacheKey, newFuture)
        if (existingFuture != null) {
            return try {
                existingFuture.get()
            } catch (e: ExecutionException) {
                throw (e.cause ?: e)
            }
        }

        return try {
            processedBundleCache.get(cacheKey)?.let { cached ->
                newFuture.complete(cached)
                return cached
            }
            val (_, bundlePayload) = processChapterToDocumentAndBundle(
                archive = archive,
                bookId = bookId,
                normalizedTarget = normalizedTarget,
                targetChapter = targetChapter,
                chapterIndex = chapterIndex,
                resourcePrefix = normPrefix
            )
            val bundle = CachedChapterBundle(bundlePayload)
            processedBundleCache.put(cacheKey, bundle)
            newFuture.complete(bundle)
            bundle
        } catch (t: Throwable) {
            newFuture.completeExceptionally(t)
            throw t
        } finally {
            inFlightParses.remove(cacheKey, newFuture)
        }
    }

    fun processChapterBundleJson(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/"
    ): String = processChapterBundle(
        archive = archive,
        bookId = bookId,
        targetPath = targetPath,
        chapters = chapters,
        resolvedChapter = resolvedChapter,
        resourcePrefix = resourcePrefix
    ).json

    fun processChapterHtml(
        archive: BookArchive,
        bookId: Long,
        targetPath: String,
        chapters: List<Chapter> = emptyList(),
        resolvedChapter: Chapter? = null,
        resourcePrefix: String = "/"
    ): String {
        val normPrefix = normalizeResourcePrefix(resourcePrefix)
        val normalizedTarget = archive.extractEntryPath(targetPath)
        val targetChapter = resolvedChapter ?: findMatchingChapter(targetPath, normalizedTarget, chapters)
        val chapterIndex = targetChapter?.index ?: 0
        val (doc, _) = processChapterToDocumentAndBundle(
            archive = archive,
            bookId = bookId,
            normalizedTarget = normalizedTarget,
            targetChapter = targetChapter,
            chapterIndex = chapterIndex,
            resourcePrefix = normPrefix
        )
        return doc.outerHtml()
    }

    fun harvestChapterIllustrations(
        archive: BookArchive,
        bookId: Long,
        chapter: Chapter
    ): List<BookIllustration> {
        val splitPaths = chapter.resourcePaths
            .map { archive.extractEntryPath(it) }
            .filter { archive.hasEntry(it) }
        val targetPaths = if (splitPaths.isNotEmpty()) {
            splitPaths
        } else {
            val primary = archive.extractEntryPath(chapter.primaryResourcePath)
            if (primary.isNotEmpty() && archive.hasEntry(primary)) listOf(primary) else emptyList()
        }
        if (targetPaths.isEmpty()) return emptyList()

        val rawParts = targetPaths.map { path ->
            path to runCatching { archive.readTextLenient(path) }.getOrNull()
        }
        val lastImagePartIdx = rawParts.indexOfLast { (_, rawHtml) ->
            rawHtml != null && (
                rawHtml.contains("<img", ignoreCase = true) || rawHtml.contains("<image", ignoreCase = true)
                )
        }
        if (lastImagePartIdx < 0) return emptyList()

        val allIllustrations = ArrayList<BookIllustration>()
        var blockOffset = 0
        for (i in 0..lastImagePartIdx) {
            val (path, rawHtml) = rawParts[i]
            if (rawHtml == null) continue
            val doc = Jsoup.parse(normalizeRawChapterHtml(rawHtml))
            val hasImageMarkup = rawHtml.contains("<img", ignoreCase = true) ||
                rawHtml.contains("<image", ignoreCase = true)
            if (hasImageMarkup) {
                val pass = processDocumentSinglePass(
                    doc = doc,
                    chapterFilePath = path,
                    archive = archive,
                    bookId = bookId,
                    chapterIndex = chapter.index,
                    chapterTitle = chapter.title,
                    sanitize = false,
                    rebaseUrls = true,
                    collectIllustrations = true,
                    hoistStyles = false,
                    resourcePrefix = "/",
                    initialBlockIndex = blockOffset,
                    computeDomBlockCount = i < lastImagePartIdx
                )
                allIllustrations.addAll(pass.illustrations)
                blockOffset += pass.domBlockCount
            } else {
                blockOffset += doc.body().select(HtmlBlockExtractor.BLOCK_SELECTOR).size
            }
        }
        return allIllustrations
    }

    fun harvestBookIllustrations(
        archive: BookArchive,
        bookId: Long,
        chapters: List<Chapter>,
        coverPath: String? = null,
        onBeforeChapter: () -> Unit = {}
    ): List<BookIllustration> {
        val perChapterIllustrations = ArrayList<List<BookIllustration>>(chapters.size)
        for (chapter in chapters) {
            onBeforeChapter()
            perChapterIllustrations.add(harvestChapterIllustrations(archive, bookId, chapter))
        }
        return mergeBookIllustrations(perChapterIllustrations, coverPath)
    }

    internal fun wrapInStageStructure(
        doc: Document,
        chapterIndex: Int,
        isSingleIllustration: Boolean = false
    ): String {
        ensureStageSection(doc, chapterIndex, isSingleIllustration)
        return doc.outerHtml()
    }

    internal fun mergeSplitHtml(
        archive: BookArchive,
        splitPaths: List<String>,
        chapterIndex: Int = 0,
        bookId: Long = 0L,
        resourcePrefix: String = "/"
    ): Document = mergeSplitParts(
        archive = archive,
        splitPaths = splitPaths,
        chapterIndex = chapterIndex,
        bookId = bookId,
        chapterTitle = "",
        resourcePrefix = normalizeResourcePrefix(resourcePrefix),
        collectIllustrations = false
    ).first

    internal fun mergeSplitHtml(archive: BookArchive, splitPaths: List<String>): String =
        mergeSplitHtml(archive, splitPaths, 0).outerHtml()

    internal fun rebaseRelativeUrls(
        doc: Document,
        chapterFilePath: String,
        archive: BookArchive? = null,
        bookId: Long = 0L,
        resourcePrefix: String = "/"
    ) {
        processDocumentSinglePass(
            doc = doc,
            chapterFilePath = chapterFilePath,
            archive = archive,
            bookId = bookId,
            chapterIndex = -1,
            chapterTitle = "",
            sanitize = false,
            rebaseUrls = true,
            collectIllustrations = false,
            hoistStyles = false,
            resourcePrefix = normalizeResourcePrefix(resourcePrefix),
            initialBlockIndex = 0
        )
    }

    internal fun transformHtml(html: String): String = normalizeRawChapterHtml(html)

    private fun processChapterToDocumentAndBundle(
        archive: BookArchive,
        bookId: Long,
        normalizedTarget: String,
        targetChapter: Chapter?,
        chapterIndex: Int,
        resourcePrefix: String
    ): Pair<Document, ChapterBundlePayload> {
        val splitPaths = targetChapter?.resourcePaths
            ?.map { archive.extractEntryPath(it) }
            ?.filter { archive.hasEntry(it) }
            ?: emptyList()
        val chapterTitle = targetChapter?.title.orEmpty()

        val (doc, pass) = if (splitPaths.size > 1) {
            mergeSplitParts(
                archive = archive,
                splitPaths = splitPaths,
                chapterIndex = chapterIndex,
                bookId = bookId,
                chapterTitle = chapterTitle,
                resourcePrefix = resourcePrefix,
                collectIllustrations = true
            )
        } else {
            val rawHtml = archive.readTextLenient(normalizedTarget)
            val parsedDoc = Jsoup.parse(normalizeRawChapterHtml(rawHtml))
            val singlePass = processDocumentSinglePass(
                doc = parsedDoc,
                chapterFilePath = normalizedTarget,
                archive = archive,
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                sanitize = true,
                rebaseUrls = true,
                collectIllustrations = true,
                hoistStyles = true,
                resourcePrefix = resourcePrefix,
                initialBlockIndex = 0
            )
            Pair(parsedDoc, singlePass)
        }

        val isSingleIllustration = pass.illustrations.size == 1 && !pass.hasVisibleText
        val section = ensureStageSection(doc, chapterIndex, isSingleIllustration)
        val payload = buildBundlePayload(doc, section, chapterIndex, pass)
        return Pair(doc, payload)
    }

    private fun mergeSplitParts(
        archive: BookArchive,
        splitPaths: List<String>,
        chapterIndex: Int,
        bookId: Long,
        chapterTitle: String,
        resourcePrefix: String,
        collectIllustrations: Boolean
    ): Pair<Document, SinglePassResult> {
        val firstPath = splitPaths.first()
        val primaryDoc = Jsoup.parse(normalizeRawChapterHtml(archive.readTextLenient(firstPath)))
            val firstPass = processDocumentSinglePass(
            doc = primaryDoc,
            chapterFilePath = firstPath,
            archive = archive,
            bookId = bookId,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            sanitize = true,
            rebaseUrls = true,
            collectIllustrations = collectIllustrations,
            hoistStyles = true,
            resourcePrefix = resourcePrefix,
            initialBlockIndex = 0,
            computeDomBlockCount = collectIllustrations
        )

        var hasVisibleText = firstPass.hasVisibleText
        var blockOffset = firstPass.domBlockCount
        val allIllustrations = ArrayList(firstPass.illustrations)
        val externalCssUrls = LinkedHashSet(firstPass.externalCssUrls)
        val inlineCssChunks = ArrayList(firstPass.inlineCssChunks)
        val appendedLinkHrefs = primaryDoc.head().select("link[rel~=stylesheet]")
            .mapNotNullTo(HashSet()) { it.attr("href").takeIf(String::isNotEmpty) }

        val primaryHead = primaryDoc.head()
        val primaryBody = primaryDoc.body()
        val primaryLang = resolveDocumentLanguage(primaryDoc, primaryBody)
        val primaryDir = resolveDocumentDir(primaryDoc, primaryBody)

        for (i in 1 until splitPaths.size) {
            val partPath = splitPaths[i]
            val partRawHtml = runCatching { archive.readTextLenient(partPath) }.getOrNull() ?: continue
            val partDoc = Jsoup.parse(normalizeRawChapterHtml(partRawHtml))
            val partPass = processDocumentSinglePass(
                doc = partDoc,
                chapterFilePath = partPath,
                archive = archive,
                bookId = bookId,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                sanitize = true,
                rebaseUrls = true,
                collectIllustrations = collectIllustrations,
                hoistStyles = true,
                resourcePrefix = resourcePrefix,
                initialBlockIndex = blockOffset,
                computeDomBlockCount = collectIllustrations && i < splitPaths.lastIndex
            )
            if (partPass.hasVisibleText) hasVisibleText = true
            blockOffset += partPass.domBlockCount
            allIllustrations.addAll(partPass.illustrations)
            externalCssUrls.addAll(partPass.externalCssUrls)
            inlineCssChunks.addAll(partPass.inlineCssChunks)

            scopeSplitPartIds(partDoc, "part${i}_")

            for (child in partDoc.head().children().toList()) {
                val tag = child.normalName()
                if (tag == "style") {
                    primaryHead.appendChild(child)
                } else if (tag == "link" && child.attr("rel").contains("stylesheet", ignoreCase = true)) {
                    val href = child.attr("href")
                    if (href.isEmpty() || appendedLinkHrefs.add(href)) {
                        primaryHead.appendChild(child)
                    }
                }
            }
            val partBody = partDoc.body()
            val partLang = resolveDocumentLanguage(partDoc, partBody)?.takeIf { it != primaryLang }
            val partDir = resolveDocumentDir(partDoc, partBody)?.takeIf { it != primaryDir }
            if (partLang != null || partDir != null) {
                val wrapper = primaryDoc.createElement("div")
                if (partLang != null) wrapper.attr("lang", partLang)
                if (partDir != null) wrapper.attr("dir", partDir)
                partBody.childNodes().toList().forEach { node ->
                    wrapper.appendChild(node)
                }
                primaryBody.appendChild(wrapper)
            } else {
                partBody.childNodes().toList().forEach { node ->
                    primaryBody.appendChild(node)
                }
            }
        }

        return Pair(
            primaryDoc,
            SinglePassResult(
                hasVisibleText = hasVisibleText,
                illustrations = allIllustrations,
                externalCssUrls = externalCssUrls,
                inlineCssChunks = inlineCssChunks,
                fixedViewport = null
            )
        )
    }

    /**
     * 单遍深度优先遍历：同步完成安全净化、固定视口提取、URL 变基、图片固有尺寸注入、
     * 样式提取与提升、可见正文短路检测与合格插图收集。
     */
    private fun processDocumentSinglePass(
        doc: Document,
        chapterFilePath: String,
        archive: BookArchive?,
        bookId: Long,
        chapterIndex: Int,
        chapterTitle: String,
        sanitize: Boolean,
        rebaseUrls: Boolean,
        collectIllustrations: Boolean,
        hoistStyles: Boolean,
        resourcePrefix: String,
        initialBlockIndex: Int,
        computeDomBlockCount: Boolean = false
    ): SinglePassResult {
        val normChapterPath = ReaderPathMath.normalizePath(chapterFilePath)
        val baseDir = if (normChapterPath.contains('/')) normChapterPath.substringBeforeLast('/') + "/" else ""
        val chapterIndexAttr = if (chapterIndex >= 0) chapterIndex.toString() else null

        var hasVisibleText = false
        val collectedIllustrations = ArrayList<Pair<BookIllustration, Element>>()
        val externalCssUrls = LinkedHashSet<String>()
        val inlineCssChunks = ArrayList<String>()
        var fixedViewport: Pair<Int, Int>? = null
        var bodyDepth = -1
        var skipDepth = Int.MAX_VALUE

        val nodesToRemove = ArrayList<Element>()
        val stylesToHoist = ArrayList<Element>()

        doc.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                if (depth >= skipDepth) return

                if (node is TextNode) {
                    val needsTextCheck = collectIllustrations && !hasVisibleText && bodyDepth >= 0
                    if (needsTextCheck && node.getWholeText().isNotBlank()) {
                        hasVisibleText = true
                    }
                    return
                }
                if (node !is Element || node === doc) return
                val tag = node.normalName()

                if (sanitize) {
                    if (tag == "meta") {
                        if (fixedViewport == null && node.attr("name").equals("viewport", ignoreCase = true)) {
                            fixedViewport = parseViewportContent(node.attr("content"))
                        }
                        nodesToRemove.add(node)
                        skipDepth = depth
                        return
                    }
                    if (tag in DISALLOWED_TAGS) {
                        nodesToRemove.add(node)
                        skipDepth = depth
                        return
                    }
                    if (tag == "link" && !node.attr("rel").trim().equals("stylesheet", ignoreCase = true)) {
                        nodesToRemove.add(node)
                        skipDepth = depth
                        return
                    }
                    sanitizeAndMaybeRebaseAttributes(node, tag, rebaseUrls, baseDir, resourcePrefix)
                } else if (rebaseUrls && node.hasAttr("style")) {
                    val inlineStyle = node.attr("style")
                    if (inlineStyle.contains("url(", ignoreCase = true)) {
                        node.attr("style", rebaseCssUrls(inlineStyle, baseDir, resourcePrefix))
                    }
                }

                if (bodyDepth < 0 && tag == "body") {
                    bodyDepth = depth
                    return
                }

                when (tag) {
                    "img" -> {
                        handleImgElement(
                            node = node,
                            baseDir = baseDir,
                            normPrefix = resourcePrefix,
                            archive = archive,
                            bookId = bookId,
                            chapterIndex = chapterIndex,
                            chapterTitle = chapterTitle,
                            rebaseUrls = rebaseUrls,
                            alreadyRebasedSrcset = sanitize && rebaseUrls,
                            collectIllustrations = collectIllustrations,
                            outIllustrations = collectedIllustrations,
                            resolveDims = ::resolveImageDimensions
                        )
                    }
                    "style" -> {
                        var css = node.data()
                        if (sanitize) {
                            css = cleanCssPayload(css)
                        }
                        if (rebaseUrls && css.contains("url(", ignoreCase = true)) {
                            css = rebaseCssUrls(css, baseDir, resourcePrefix)
                        }
                        if (sanitize || rebaseUrls) {
                            node.empty().appendChild(DataNode(css))
                        }
                        val cleanedInline = css.replace(CHARSET_DIRECTIVE_REGEX, "").trim()
                        if (cleanedInline.isNotEmpty()) {
                            inlineCssChunks.add(cleanedInline)
                        }
                        if (chapterIndexAttr != null) {
                            node.attr("data-chapter-index", chapterIndexAttr)
                        }
                        if (hoistStyles && bodyDepth >= 0 && depth > bodyDepth) {
                            stylesToHoist.add(node)
                        }
                    }
                    "link" -> {
                        val isStylesheet = node.attr("rel").equals("stylesheet", ignoreCase = true)
                        if (rebaseUrls && (isStylesheet || node.hasAttr("href"))) {
                            rebaseAttr(node, "href", baseDir, resourcePrefix)
                        }
                        if (isStylesheet) {
                            val href = node.attr("href").trim()
                            if (isSafeLocalStylesheetUrl(href)) {
                                externalCssUrls.add(href)
                            }
                            if (chapterIndexAttr != null) {
                                node.attr("data-chapter-index", chapterIndexAttr)
                            }
                            if (hoistStyles && bodyDepth >= 0 && depth > bodyDepth) {
                                stylesToHoist.add(node)
                            }
                        }
                    }
                    else -> if (rebaseUrls) {
                        handleOtherRebasableTag(
                            node = node,
                            tag = tag,
                            baseDir = baseDir,
                            normPrefix = resourcePrefix,
                            archive = archive,
                            bookId = bookId,
                            chapterIndex = chapterIndex,
                            chapterTitle = chapterTitle,
                            alreadyRebasedSrcset = sanitize,
                            collectIllustrations = collectIllustrations,
                            outIllustrations = collectedIllustrations,
                            resolveDims = ::resolveImageDimensions
                        )
                    }
                }
            }

            override fun tail(node: Node, depth: Int) {
                if (depth == skipDepth) {
                    skipDepth = Int.MAX_VALUE
                } else if (depth == bodyDepth) {
                    bodyDepth = -1
                }
            }
        })

        for (el in nodesToRemove) {
            el.remove()
        }
        if (stylesToHoist.isNotEmpty()) {
            val head = doc.head()
            for (el in stylesToHoist) {
                head.appendChild(el)
            }
        }

        val needsDomBlocks = collectedIllustrations.isNotEmpty() || computeDomBlockCount
        val domBlocks = if (needsDomBlocks) doc.body().select(HtmlBlockExtractor.BLOCK_SELECTOR) else null
        val illustrations = if (collectedIllustrations.isEmpty()) {
            emptyList()
        } else {
            val blockIndexByElement = IdentityHashMap<Element, Int>(domBlocks!!.size)
            for (idx in domBlocks.indices) {
                blockIndexByElement[domBlocks[idx]] = idx
            }
            collectedIllustrations.mapIndexed { ordinal, (illust, el) ->
                val resolvedIdx = blockIndexByElement[el]
                    ?: el.parents().firstNotNullOfOrNull { blockIndexByElement[it] }
                    ?: ordinal
                illust.copy(blockIndex = initialBlockIndex + resolvedIdx)
            }
        }

        return SinglePassResult(
            hasVisibleText = hasVisibleText,
            illustrations = illustrations,
            externalCssUrls = externalCssUrls,
            inlineCssChunks = inlineCssChunks,
            fixedViewport = fixedViewport,
            domBlockCount = domBlocks?.size ?: 0
        )
    }

    private fun resolveImageDimensions(archive: BookArchive, imagePath: String, bookId: Long = 0L): Pair<Int, Int>? {
        val normalized = ReaderPathMath.normalizePath(imagePath)
        val cacheKey = if (bookId != 0L) "$bookId:$normalized" else normalized
        imageDimensionsCache.get(cacheKey)?.let { return it }

        val dims = EpubImageHeaderParser.resolveArchiveImageDimensions(archive, normalized)
        if (dims != null && dims.first > 0 && dims.second > 0) {
            imageDimensionsCache.put(cacheKey, dims)
        }
        return dims
    }

    companion object {
        const val DEFAULT_CACHE_BYTES = 8 * 1024 * 1024

        internal fun isSafeResourceUrl(rawUrl: String): Boolean = checkSafeResourceUrl(rawUrl)

        internal fun isSafeNavigationHref(rawUrl: String): Boolean = checkSafeNavigationHref(rawUrl)

        fun sanitizeCss(css: String): String = cleanCssPayload(css)

        fun rebaseRootAbsoluteCssUrls(css: String, resourcePrefix: String): String =
            rebaseExternalRootCssUrls(css, resourcePrefix)

        internal fun isQualifyingIllustration(width: Int, height: Int): Boolean =
            checkQualifyingIllustration(width, height)

        fun aggregateBookIllustrations(
            chapterIllustrations: List<List<BookIllustration>>,
            coverPath: String? = null
        ): List<BookIllustration> = mergeBookIllustrations(chapterIllustrations, coverPath)
    }
}

private const val MIN_ILLUSTRATION_DIMENSION = 120
private const val MIN_ILLUSTRATION_AREA = 36_000L
private const val MAX_ILLUSTRATION_ASPECT_RATIO = 5.5f
private const val MAX_REPEATED_CHAPTER_OCCURRENCES = 3

private val DISALLOWED_TAGS = hashSetOf(
    "script", "iframe", "frame", "frameset", "object", "embed", "applet", "base", "meta",
    "form", "input", "button", "textarea", "select", "foreignobject",
    "animate", "animatemotion", "animatetransform", "set"
)

private val BLOCK_IMAGE_PARENTS = hashSetOf("p", "div")
private val BLOCK_IMAGE_ANCHOR_GRANDPARENTS = hashSetOf("p", "div", "figure")
private val INLINE_IMAGE_PARENTS = hashSetOf("p", "span", "h1", "h2", "h3", "h4", "h5", "h6", "li", "td", "th")
private val RESERVED_BODY_CLASSES = hashSetOf(
    "paged-mode", "scroll-mode", "writing-horizontal", "writing-vertical-rl",
    "progression-ltr", "progression-rtl", "dark-mode", "hide-scrollbar"
)
private val FRAGMENT_ATTRS = arrayOf("href", "xlink:href")
private val URL_REF_ATTRS = arrayOf("fill", "stroke", "clip-path", "filter", "marker-start", "marker-mid", "marker-end")

private val SAFE_DATA_IMAGE_REGEX = Regex(
    """^data:image/(png|jpeg|jpg|gif|webp|avif|bmp|svg\+xml);base64,[A-Za-z0-9+/=\s]+$""",
    RegexOption.IGNORE_CASE
)
private val SAFE_DATA_FONT_REGEX = Regex(
    """^data:(font/(woff2?|ttf|otf)|application/(font-woff2?|x-font-ttf|vnd\.ms-opentype));base64,[A-Za-z0-9+/=\s]+$""",
    RegexOption.IGNORE_CASE
)
private val SCHEME_PREFIX_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")
private val CSS_IMPORT_REGEX = Regex(
    """@import\s+(?:url\(\s*['"]?([^'")]+)['"]?\s*\)|['"]([^'"]+)['"])[^;]*;?""",
    RegexOption.IGNORE_CASE
)
private val VIEWPORT_WIDTH_REGEX = Regex("""\bwidth\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
private val VIEWPORT_HEIGHT_REGEX = Regex("""\bheight\s*=\s*(\d+)""", RegexOption.IGNORE_CASE)
private val NON_VOID_HTML_TAGS = hashSetOf(
    "title", "script", "style", "div", "p", "span", "a", "section", "article", "aside",
    "header", "footer", "nav", "main", "h1", "h2", "h3", "h4", "h5", "h6",
    "ul", "ol", "li", "dl", "dt", "dd", "table", "thead", "tbody", "tfoot", "tr", "td", "th",
    "blockquote", "pre", "code", "em", "strong", "b", "i", "u", "s", "sub", "sup",
    "ruby", "rt", "rp", "figure", "figcaption", "iframe", "object", "textarea",
    "select", "button", "label", "canvas", "video", "audio"
)
private val SVG_IMAGE_WRAPPER_REGEX = Regex(
    """<svg\b[^>]*>\s*(?:<(?:title|desc)\b[^>]*>[\s\S]*?</(?:title|desc)>\s*)*""" +
        """(?:<g\b[^>]*>\s*)?<image\b[^>]*?(?:xlink:href|href)=(["'][^"']+?["'])[^>]*?\/?>""" +
        """\s*(?:<\/image>\s*)?(?:<\/g>\s*)?<\/svg>""",
    RegexOption.IGNORE_CASE
)
private val CSS_URL_REGEX = Regex("""url\(\s*(['"]?)(.*?)\1\s*\)""", RegexOption.IGNORE_CASE)
private val CHARSET_DIRECTIVE_REGEX = Regex("""@charset\s+["'][^"']*["'];?""", RegexOption.IGNORE_CASE)
private val DECORATIVE_TOKEN_REGEX = Regex(
    """\b(gaiji|emoji|ornament|divider|icon|line|logo|badge|bullet)\b""",
    RegexOption.IGNORE_CASE
)
private val FOOTNOTE_ICON_CLASS_REGEX = Regex(
    """(?:^|[\s_-])(?:duokan-footnote|qqreader-footnote|wr-footnote|zhangyue-footnote|""" +
        """epub-footnote|reader_footer_note|js_readerFooterNote|footnote-icon|footnote-img|""" +
        """noteref|biblioref|glossref)(?:$|[\s_-])""",
    RegexOption.IGNORE_CASE
)
private val FOOTNOTE_REF_TYPE_TOKENS = listOf("noteref", "biblioref", "glossref")
private val FOOTNOTE_REF_ROLES = listOf("doc-noteref", "doc-biblioref", "doc-glossref")

private fun normalizeUrlForSchemeCheck(rawUrl: String): String =
    rawUrl.filterNot { it.isWhitespace() || it.code < 0x20 }.trim()

private fun hasDisallowedScheme(rawUrl: String): Boolean {
    val normalized = normalizeUrlForSchemeCheck(rawUrl)
    return normalized.startsWith("//") || SCHEME_PREFIX_REGEX.containsMatchIn(normalized)
}

private fun checkSafeResourceUrl(rawUrl: String): Boolean {
    val normalized = normalizeUrlForSchemeCheck(rawUrl)
    if (normalized.isEmpty()) return false
    if (normalized.startsWith("#")) return true
    if (SAFE_DATA_IMAGE_REGEX.matches(normalized) || SAFE_DATA_FONT_REGEX.matches(normalized)) return true
    return !hasDisallowedScheme(normalized)
}

private fun checkSafeNavigationHref(rawUrl: String): Boolean {
    val normalized = normalizeUrlForSchemeCheck(rawUrl)
    if (normalized.isEmpty()) return false
    if (normalized.startsWith("#")) return true
    val match = SCHEME_PREFIX_REGEX.find(normalized) ?: return !normalized.startsWith("//")
    val scheme = match.value.removeSuffix(":").lowercase()
    return scheme == "http" || scheme == "https" || scheme == "mailto"
}

private fun cleanCssPayload(css: String): String {
    if (css.isEmpty()) return css
    var result = if (css.contains("@import", ignoreCase = true)) {
        CSS_IMPORT_REGEX.replace(css) { match ->
            val target = (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
            if (checkSafeResourceUrl(target)) match.value else ""
        }
    } else {
        css
    }
    if (result.contains("url(", ignoreCase = true)) {
        result = CSS_URL_REGEX.replace(result) { match ->
            if (checkSafeResourceUrl(match.groupValues[2].trim())) match.value else "url(\"\")"
        }
    }
    return result
}

private fun findMatchingChapter(
    targetPath: String,
    normalizedTarget: String,
    chapters: List<Chapter>
): Chapter? {
    if (chapters.isEmpty()) return null
    val normTarget = ReaderPathMath.normalizePath(targetPath)
    chapters.find { ch ->
        val primary = ch.primaryResourcePath
        ReaderPathMath.normalizePath(primary).equals(normTarget, ignoreCase = true)
    }?.let { return it }

    return chapters.find { ch ->
        val primary = ch.primaryResourcePath.substringBefore('#')
        ReaderPathMath.normalizePath(primary).equals(normalizedTarget, ignoreCase = true) ||
            ch.resourcePaths.any { path ->
                ReaderPathMath.normalizePath(path.substringBefore('#')).equals(normalizedTarget, ignoreCase = true)
            }
    }
}

private fun scopeSplitPartIds(partDoc: Document, prefix: String) {
    val localIds = HashSet<String>()
    partDoc.traverse(object : NodeVisitor {
        override fun head(node: Node, depth: Int) {
            if (node is Element && node.hasAttr("id")) {
                val id = node.id()
                if (id.isNotEmpty()) localIds.add(id)
            }
        }
        override fun tail(node: Node, depth: Int) = Unit
    })
    if (localIds.isEmpty()) return

    partDoc.traverse(object : NodeVisitor {
        override fun head(node: Node, depth: Int) {
            if (node !is Element) return
            if (node.hasAttr("id")) {
                node.attr("id", prefix + node.attr("id"))
            }
            for (attr in FRAGMENT_ATTRS) {
                val value = node.attr(attr)
                if (value.startsWith("#") && localIds.contains(value.substring(1))) {
                    node.attr(attr, "#" + prefix + value.substring(1))
                }
            }
            for (attr in URL_REF_ATTRS) {
                val value = node.attr(attr)
                if (value.startsWith("url(#")) {
                    val targetId = value.removePrefix("url(#").substringBefore(')')
                    if (localIds.contains(targetId)) {
                        node.attr(attr, value.replaceFirst("url(#", "url(#$prefix"))
                    }
                }
            }
        }
        override fun tail(node: Node, depth: Int) = Unit
    })
}

private data class SinglePassResult(
    val hasVisibleText: Boolean,
    val illustrations: List<BookIllustration>,
    val externalCssUrls: LinkedHashSet<String>,
    val inlineCssChunks: ArrayList<String>,
    val fixedViewport: Pair<Int, Int>?,
    val domBlockCount: Int = 0
)

private fun buildBundlePayload(
    doc: Document,
    section: Element?,
    chapterIndex: Int,
    pass: SinglePassResult
): ChapterBundlePayload {
    val bodyClasses = doc.body().classNames()
        .filter { cls -> !cls.startsWith("mr-") && cls !in RESERVED_BODY_CLASSES }
    val sectionHtml = section?.outerHtml() ?: doc.body().html()
    val vpWidth = pass.fixedViewport?.first ?: 0
    val vpHeight = pass.fixedViewport?.second ?: 0
    return ChapterBundlePayload(
        chapterIndex = chapterIndex,
        externalCssUrls = pass.externalCssUrls.toList(),
        inlineCss = pass.inlineCssChunks.joinToString("\n"),
        bodyClasses = bodyClasses,
        sectionHtml = sectionHtml,
        isFixedLayout = vpWidth > 0 && vpHeight > 0,
        viewportWidth = vpWidth,
        viewportHeight = vpHeight
    )
}

private fun parseViewportContent(content: String): Pair<Int, Int>? {
    if (content.isBlank()) return null
    val width = VIEWPORT_WIDTH_REGEX.find(content)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    val height = VIEWPORT_HEIGHT_REGEX.find(content)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    return if (width in 100..8192 && height in 100..8192) Pair(width, height) else null
}

private fun normalizeResourcePrefix(prefix: String): String {
    val trimmed = prefix.trim()
    if (trimmed.isEmpty() || trimmed == "/") return "/"
    val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    return if (withLeading.endsWith("/")) withLeading else "$withLeading/"
}

private fun ensureStageSection(
    doc: Document,
    chapterIndex: Int,
    isSingleIllustration: Boolean = false
): Element {
    val body = doc.body()
    val inheritedLang = resolveDocumentLanguage(doc, body)
    val inheritedDir = resolveDocumentDir(doc, body)
    val existingSection = body.selectFirst("section.mr-chapter")
    if (existingSection != null) {
        existingSection.attr("id", "chapter-$chapterIndex")
        existingSection.attr("data-chapter-index", chapterIndex.toString())
        if (isSingleIllustration && !existingSection.hasClass("mr-single-illustration-chapter")) {
            existingSection.addClass("mr-single-illustration-chapter")
        }
        val sectionLang = extractNormalizedLangAttr(existingSection) ?: inheritedLang
        if (sectionLang != null) {
            existingSection.attr("lang", sectionLang)
        }
        val sectionDir = extractNormalizedDirAttr(existingSection) ?: inheritedDir
        if (sectionDir != null) {
            existingSection.attr("dir", sectionDir)
        }
        return existingSection
    }

    val section = doc.createElement("section")
    val bodyClass = body.className().trim()
    val singleIllustClass = if (isSingleIllustration) " mr-single-illustration-chapter" else ""
    val baseClass = if (bodyClass.isNotEmpty()) "mr-chapter $bodyClass" else "mr-chapter"
    section.attr("class", "$baseClass$singleIllustClass")
    section.attr("id", "chapter-$chapterIndex")
    section.attr("data-chapter-index", chapterIndex.toString())
    if (inheritedLang != null) {
        section.attr("lang", inheritedLang)
    }
    if (inheritedDir != null) {
        section.attr("dir", inheritedDir)
    }

    for (node in body.childNodes().toList()) {
        section.appendChild(node)
    }
    body.appendChild(section)
    return section
}

private fun resolveDocumentLanguage(doc: Document, body: Element): String? =
    extractNormalizedLangAttr(body) ?: doc.selectFirst("html")?.let(::extractNormalizedLangAttr)

private fun extractNormalizedLangAttr(el: Element): String? {
    val raw = el.attr("lang").ifBlank { el.attr("xml:lang") }
    return BookMetadataSanitizer.normalizeLanguageTag(raw)
}

private fun resolveDocumentDir(doc: Document, body: Element): String? =
    extractNormalizedDirAttr(body) ?: doc.selectFirst("html")?.let(::extractNormalizedDirAttr)

private fun extractNormalizedDirAttr(el: Element): String? {
    return when (el.attr("dir").trim().lowercase()) {
        "ltr", "rtl", "auto" -> el.attr("dir").trim().lowercase()
        else -> null
    }
}

private fun rebaseExternalRootCssUrls(css: String, resourcePrefix: String): String {
    if (css.isEmpty()) return css
    val normPrefix = normalizeResourcePrefix(resourcePrefix)
    if (normPrefix == "/") return css

    var result = if (css.contains("@import", ignoreCase = true)) {
        CSS_IMPORT_REGEX.replace(css) { match ->
            val rawUrl = (match.groupValues[1].ifEmpty { match.groupValues[2] }).trim()
            if (isRebasableRootCssUrl(rawUrl, normPrefix)) {
                match.value.replace(rawUrl, "$normPrefix${rawUrl.removePrefix("/")}")
            } else match.value
        }
    } else css

    if (result.contains("url(", ignoreCase = true)) {
        result = CSS_URL_REGEX.replace(result) { match ->
            val quote = match.groupValues[1]
            val rawUrl = match.groupValues[2].trim()
            if (isRebasableRootCssUrl(rawUrl, normPrefix)) {
                "url($quote$normPrefix${rawUrl.removePrefix("/")}$quote)"
            } else match.value
        }
    }
    return result
}

private fun isRebasableRootCssUrl(rawUrl: String, normPrefix: String): Boolean =
    rawUrl.startsWith("/") && !rawUrl.startsWith("//") && !rawUrl.startsWith(normPrefix, ignoreCase = true)

private fun checkQualifyingIllustration(width: Int, height: Int): Boolean {
    if (width < MIN_ILLUSTRATION_DIMENSION || height < MIN_ILLUSTRATION_DIMENSION) return false
    if (width.toLong() * height.toLong() < MIN_ILLUSTRATION_AREA) return false
    val maxDim = maxOf(width, height).toFloat()
    val minDim = minOf(width, height).toFloat()
    return maxDim / minDim <= MAX_ILLUSTRATION_ASPECT_RATIO
}

private fun mergeBookIllustrations(
    chapterIllustrations: List<List<BookIllustration>>,
    coverPath: String?
): List<BookIllustration> {
    val normCover = coverPath?.let { ReaderPathMath.normalizePath(it).lowercase() }
    val chapterOccurrences = HashMap<String, Int>()
    for (chList in chapterIllustrations) {
        val uniqueInChapter = chList.mapTo(HashSet()) { it.path.lowercase() }
        for (p in uniqueInChapter) {
            chapterOccurrences[p] = (chapterOccurrences[p] ?: 0) + 1
        }
    }

    val added = HashSet<String>()
    val result = ArrayList<BookIllustration>()
    for (chList in chapterIllustrations) {
        for (illust in chList) {
            val key = illust.path.lowercase()
            val isCover = normCover != null && key == normCover
            val isRepeatedDecoration = !isCover && (chapterOccurrences[key] ?: 0) >= MAX_REPEATED_CHAPTER_OCCURRENCES
            if (added.add(key) && !isRepeatedDecoration) {
                result.add(illust)
            }
        }
    }
    return result
}

private fun rebaseNavigationHref(el: Element, baseDir: String, normPrefix: String) {
    val value = el.attr("href").trim()
    if (value.isEmpty() || value.startsWith("#") || !isRelativeResourceUrl(value)) return
    val pathWithoutSuffix = value.substringBefore('#').substringBefore('?')
    val suffix = value.removePrefix(pathWithoutSuffix)
    val resolved = ReaderPathMath.resolveRelative(baseDir, ReaderPathMath.safeDecodeUrl(pathWithoutSuffix))
    el.attr("href", "$normPrefix${ReaderPathMath.encodePathSegments(resolved)}$suffix")
}

private fun rebaseAttr(el: Element, attr: String, baseDir: String, normPrefix: String) {
    val value = el.attr(attr).trim()
    if (value.isNotEmpty() && isRelativeResourceUrl(value)) {
        val pathWithoutSuffix = value.substringBefore('#').substringBefore('?')
        val suffix = value.removePrefix(pathWithoutSuffix)
        val resolved = ReaderPathMath.resolveRelative(baseDir, ReaderPathMath.safeDecodeUrl(pathWithoutSuffix))
        el.attr(attr, "$normPrefix${ReaderPathMath.encodePathSegments(resolved)}$suffix")
    }
}

private fun rebaseSrcset(el: Element, baseDir: String, normPrefix: String) {
    val srcset = el.attr("srcset").trim()
    if (srcset.isEmpty()) return
    el.attr("srcset", transformSrcset(srcset, sanitize = false, rebase = true, baseDir = baseDir, normPrefix = normPrefix))
}

private fun transformSrcset(
    srcset: String,
    sanitize: Boolean,
    rebase: Boolean,
    baseDir: String,
    normPrefix: String
): String = srcset.split(",").mapNotNull { part ->
    val trimmed = part.trim()
    if (trimmed.isEmpty()) return@mapNotNull null
    val spaceIdx = trimmed.indexOfFirst { it.isWhitespace() }
    val url = if (spaceIdx != -1) trimmed.substring(0, spaceIdx) else trimmed
    if (sanitize && !checkSafeResourceUrl(url)) return@mapNotNull null
    if (rebase && isRelativeResourceUrl(url)) {
        val descriptor = if (spaceIdx != -1) trimmed.substring(spaceIdx) else ""
        val resolved = ReaderPathMath.resolveRelative(baseDir, ReaderPathMath.safeDecodeUrl(url.substringBefore('#').substringBefore('?')))
        "$normPrefix${ReaderPathMath.encodePathSegments(resolved)}$descriptor"
    } else {
        if (sanitize) trimmed else part
    }
}.joinToString(", ")

private fun rebaseCssUrls(css: String, baseDir: String, normPrefix: String): String =
    CSS_URL_REGEX.replace(css) { match ->
        val quote = match.groupValues[1]
        val rawUrl = match.groupValues[2].trim()
        if (isRelativeResourceUrl(rawUrl)) {
            val pathWithoutSuffix = rawUrl.substringBefore('#').substringBefore('?')
            val suffix = rawUrl.removePrefix(pathWithoutSuffix)
            val resolved = ReaderPathMath.resolveRelative(baseDir, ReaderPathMath.safeDecodeUrl(pathWithoutSuffix))
            "url($quote$normPrefix${ReaderPathMath.encodePathSegments(resolved)}$suffix$quote)"
        } else {
            match.value
        }
    }

private fun isRelativeResourceUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty()) return false
    return !(
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true) ||
            trimmed.startsWith("blob:", ignoreCase = true) ||
            trimmed.startsWith("javascript:", ignoreCase = true) ||
            trimmed.startsWith("/") ||
            trimmed.startsWith("#")
        )
}

internal fun normalizeRawChapterHtml(html: String): String {
    var result = html.removePrefix("\uFEFF")
    val firstNonWs = result.indexOfFirst { !it.isWhitespace() }
    if (firstNonWs != -1 && result.startsWith("<?xml", firstNonWs, ignoreCase = true)) {
        val xmlEnd = result.indexOf("?>", firstNonWs)
        if (xmlEnd != -1) result = result.substring(xmlEnd + 2)
    }
    if (result.contains("/>")) {
        result = expandSelfClosingNonVoidHtmlTags(result)
    }
    if (result.contains("<svg", ignoreCase = true)) {
        result = SVG_IMAGE_WRAPPER_REGEX.replace(result) { match ->
            """<img src=${match.groupValues[1]} class="viewport-img" decoding="async" loading="eager" alt="" />"""
        }
    }
    return result
}

/** 单遍零回溯展开非 void 自闭合 XHTML 标签（如 `<div/>` -> `<div></div>`），无匹配时零分配返回原串。 */
private fun expandSelfClosingNonVoidHtmlTags(html: String): String {
    val len = html.length
    var sb: StringBuilder? = null
    var lastAppend = 0
    var cursor = html.indexOf('<')
    while (cursor >= 0 && cursor + 3 < len) {
        val nextStart = tryExpandTagAt(html, cursor) { attrEnd, tagName, gt ->
            val out = sb ?: StringBuilder(len + 64).also { sb = it }
            out.append(html, lastAppend, attrEnd)
            out.append("></").append(tagName).append('>')
            lastAppend = gt + 1
        }
        cursor = html.indexOf('<', nextStart)
    }
    val out = sb ?: return html
    if (lastAppend < len) out.append(html, lastAppend, len)
    return out.toString()
}

private inline fun tryExpandTagAt(
    html: String,
    lt: Int,
    onMatch: (attrEnd: Int, tagName: String, gt: Int) -> Unit
): Int {
    val len = html.length
    if (!html[lt + 1].isLetter()) return lt + 1
    var nameEnd = lt + 2
    while (nameEnd < len && html[nameEnd].isLetterOrDigit()) nameEnd++
    val sep = if (nameEnd < len) html[nameEnd] else '\u0000'
    val isBoundary = sep.isWhitespace() || sep == '/' || sep == '>'
    val tagName = html.substring(lt + 1, nameEnd)
    if (!isBoundary || tagName.lowercase() !in NON_VOID_HTML_TAGS) return nameEnd

    val gt = findTagCloseBracket(html, nameEnd)
    if (gt < 0) return nameEnd
    if (gt > nameEnd && html[gt - 1] == '/') {
        var attrEnd = gt - 1
        while (attrEnd > nameEnd && html[attrEnd - 1].isWhitespace()) attrEnd--
        onMatch(attrEnd, tagName, gt)
    }
    return gt + 1
}

private fun findTagCloseBracket(html: String, start: Int): Int {
    val len = html.length
    var j = start
    var quote = '\u0000'
    while (j < len) {
        val ch = html[j]
        if (quote != '\u0000') {
            if (ch == quote) quote = '\u0000'
        } else if (ch == '"' || ch == '\'') {
            quote = ch
        } else if (ch == '>') {
            return j
        } else if (ch == '<') {
            return -1
        }
        j++
    }
    return -1
}

private fun sanitizeAndMaybeRebaseAttributes(
    el: Element,
    tag: String,
    rebaseUrls: Boolean,
    baseDir: String,
    normPrefix: String
) {
    if (el.attributesSize() == 0) return
    var attrsToRemove: ArrayList<String>? = null
    val isAnchor = tag == "a" || tag == "area"
    for (attr in el.attributes().asList()) {
        val key = attr.key
        val lowerKey = key.lowercase()
        if (shouldRemoveChapterAttribute(lowerKey, attr.value, isAnchor)) {
            if (attrsToRemove == null) attrsToRemove = ArrayList(2)
            attrsToRemove.add(key)
        } else if (lowerKey == "srcset") {
            val cleaned = transformSrcset(attr.value, sanitize = true, rebase = rebaseUrls, baseDir = baseDir, normPrefix = normPrefix)
            if (cleaned.isEmpty()) {
                if (attrsToRemove == null) attrsToRemove = ArrayList(2)
                attrsToRemove.add(key)
            } else {
                el.attr(key, cleaned)
            }
        } else if (lowerKey == "style") {
            var cleaned = cleanCssPayload(attr.value)
            if (rebaseUrls && cleaned.contains("url(", ignoreCase = true)) {
                cleaned = rebaseCssUrls(cleaned, baseDir, normPrefix)
            }
            if (cleaned.isBlank()) {
                if (attrsToRemove == null) attrsToRemove = ArrayList(2)
                attrsToRemove.add(key)
            } else {
                el.attr(key, cleaned)
            }
        }
    }
    attrsToRemove?.forEach { el.removeAttr(it) }
    syncNormalizedLangAttribute(el)
}

private fun syncNormalizedLangAttribute(el: Element) {
    val hasLang = el.hasAttr("lang")
    val hasXmlLang = el.hasAttr("xml:lang")
    if (!hasLang && !hasXmlLang) return
    val normalized = BookMetadataSanitizer.normalizeLanguageTag(if (hasLang) el.attr("lang") else null)
        ?: BookMetadataSanitizer.normalizeLanguageTag(if (hasXmlLang) el.attr("xml:lang") else null)
    if (normalized != null) {
        el.attr("lang", normalized)
    } else if (hasLang) {
        el.removeAttr("lang")
    }
}

private fun shouldRemoveChapterAttribute(lowerKey: String, value: String, isAnchor: Boolean): Boolean {
    if (lowerKey.startsWith("on") || lowerKey == "srcdoc" || lowerKey == "formaction") return true
    return when (lowerKey) {
        "src", "poster", "data", "background" -> !checkSafeResourceUrl(value)
        "href", "xlink:href" -> !(if (isAnchor) checkSafeNavigationHref(value) else checkSafeResourceUrl(value))
        else -> false
    }
}

private fun isSafeLocalStylesheetUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.contains("..")) return false
    return trimmed.startsWith("/") && !hasDisallowedScheme(trimmed)
}

private fun handleImgElement(
    node: Element,
    baseDir: String,
    normPrefix: String,
    archive: BookArchive?,
    bookId: Long,
    chapterIndex: Int,
    chapterTitle: String,
    rebaseUrls: Boolean,
    alreadyRebasedSrcset: Boolean,
    collectIllustrations: Boolean,
    outIllustrations: MutableList<Pair<BookIllustration, Element>>,
    resolveDims: (BookArchive, String, Long) -> Pair<Int, Int>?
) {
    if (!node.hasAttr("decoding")) node.attr("decoding", "async")
    val resolvedPath = resolveAndRebaseImgSrc(node, baseDir, normPrefix, rebaseUrls)
    if (rebaseUrls && !alreadyRebasedSrcset) rebaseSrcset(node, baseDir, normPrefix)

    val (w, h) = resolveImgDimensions(node, archive, resolvedPath, bookId, resolveDims)
    if (collectIllustrations && archive != null && !resolvedPath.isNullOrEmpty()) {
        maybeCollectImgIllustration(node, resolvedPath, w, h, chapterIndex, chapterTitle, outIllustrations)
    }

    classifyImageContainer(node, w, h)
}

private fun resolveAndRebaseImgSrc(
    node: Element,
    baseDir: String,
    normPrefix: String,
    rebaseUrls: Boolean
): String? {
    val src = node.attr("src").trim()
    return when {
        src.startsWith(normPrefix) -> {
            val rawTail = src.removePrefix(normPrefix).substringBefore('#').substringBefore('?')
            ReaderPathMath.normalizePath(ReaderPathMath.safeDecodeUrl(rawTail))
        }
        src.startsWith("/") -> {
            val decoded = ReaderPathMath.normalizePath(
                ReaderPathMath.safeDecodeUrl(src.removePrefix("/").substringBefore('#').substringBefore('?'))
            )
            if (rebaseUrls && normPrefix != "/") {
                node.attr("src", "$normPrefix${ReaderPathMath.encodePathSegments(decoded)}")
            }
            decoded
        }
        rebaseUrls && isRelativeResourceUrl(src) -> {
            val rawWithoutSuffix = src.substringBefore('#').substringBefore('?')
            val suffix = src.removePrefix(rawWithoutSuffix)
            val resolved = ReaderPathMath.resolveRelative(baseDir, ReaderPathMath.safeDecodeUrl(rawWithoutSuffix))
            node.attr("src", "$normPrefix${ReaderPathMath.encodePathSegments(resolved)}$suffix")
            resolved
        }
        rebaseUrls -> null
        else -> ReaderPathMath.normalizePath(
            ReaderPathMath.safeDecodeUrl(src.substringBefore('#').substringBefore('?'))
        )
    }
}

private fun resolveImgDimensions(
    node: Element,
    archive: BookArchive?,
    resolvedPath: String?,
    bookId: Long,
    resolveDims: (BookArchive, String, Long) -> Pair<Int, Int>?
): Pair<Int, Int> {
    val rawWidth = node.attr("width").trim()
    val rawHeight = node.attr("height").trim()
    val attrW = rawWidth.toIntOrNull() ?: 0
    val attrH = rawHeight.toIntOrNull() ?: 0
    if (attrW > 0 && attrH > 0) return Pair(attrW, attrH)
    if (archive == null || resolvedPath.isNullOrEmpty()) return Pair(attrW, attrH)
    val dims = resolveDims(archive, resolvedPath, bookId) ?: return Pair(attrW, attrH)
    val (w, h) = dims
    if (w <= 0 || h <= 0) return Pair(attrW, attrH)

    if (rawWidth.isEmpty() && rawHeight.isEmpty()) {
        node.attr("width", w.toString())
        node.attr("height", h.toString())
    } else {
        appendAspectRatioStyle(node, w, h)
    }
    return Pair(w, h)
}

private fun appendAspectRatioStyle(node: Element, width: Int, height: Int) {
    val existingStyle = node.attr("style").trim()
    if (existingStyle.contains("aspect-ratio", ignoreCase = true)) return
    val ratioDecl = "aspect-ratio: $width / $height;"
    val nextStyle = when {
        existingStyle.isEmpty() -> ratioDecl
        existingStyle.endsWith(';') -> "$existingStyle $ratioDecl"
        else -> "$existingStyle; $ratioDecl"
    }
    node.attr("style", nextStyle)
}

private fun isFootnoteIconElement(node: Element): Boolean {
    if (node.hasAttr("zy-footnote")) return true
    if (FOOTNOTE_ICON_CLASS_REGEX.containsMatchIn(node.className())) return true
    val parent = node.parent() ?: return false
    if (FOOTNOTE_ICON_CLASS_REGEX.containsMatchIn(parent.className())) return true
    if (parent.normalName() == "a") {
        val epubType = parent.attr("epub:type")
        val role = parent.attr("role")
        if (
            FOOTNOTE_REF_TYPE_TOKENS.any { epubType.contains(it, ignoreCase = true) } ||
            FOOTNOTE_REF_ROLES.any { role.equals(it, ignoreCase = true) }
        ) {
            return true
        }
    }
    return false
}

private fun maybeCollectImgIllustration(
    node: Element,
    resolvedPath: String,
    w: Int,
    h: Int,
    chapterIndex: Int,
    chapterTitle: String,
    outIllustrations: MutableList<Pair<BookIllustration, Element>>
) {
    if (isFootnoteIconElement(node)) return
    val validDims = w > 0 && h > 0 && checkQualifyingIllustration(w, h)
    if (!validDims) return
    val combinedClass = "${node.className()} ${node.parent()?.className().orEmpty()}"
    if (DECORATIVE_TOKEN_REGEX.containsMatchIn(combinedClass)) return
    val rawAlt = node.attr("alt").trim().ifEmpty { null }
    val figcaptionAlt = if (rawAlt == null) {
        node.parents().firstOrNull { it.normalName() == "figure" }
            ?.selectFirst("figcaption")?.text()?.trim()?.ifEmpty { null }
    } else null
    outIllustrations.add(
        BookIllustration(
            path = resolvedPath,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            alt = rawAlt ?: figcaptionAlt,
            width = w,
            height = h,
            blockIndex = 0
        ) to node
    )
}

private fun classifyImageContainer(node: Element, w: Int, h: Int) {
    if (isFootnoteIconElement(node)) {
        node.addClass("mr-inline-img")
        node.addClass("mr-footnote-icon")
        return
    }
    val parent = node.parent() ?: return
    val parentTag = parent.normalName()
    val isDirectSingleChild = parent.children().size == 1 && parent.ownText().isBlank()

    when {
        parentTag == "figure" -> {
            node.addClass("mr-block-img")
            parent.addClass("mr-image-container")
        }
        isDirectSingleChild && parentTag in BLOCK_IMAGE_PARENTS -> {
            parent.addClass("mr-image-container")
            node.addClass("mr-block-img")
        }
        parentTag == "a" && isDirectSingleChild -> {
            val grandParent = parent.parent()
            val isSingleInGrandParent = grandParent != null &&
                grandParent.children().size == 1 &&
                grandParent.ownText().isBlank()
            if (isSingleInGrandParent && grandParent.normalName() in BLOCK_IMAGE_ANCHOR_GRANDPARENTS) {
                grandParent.addClass("mr-image-container")
                node.addClass("mr-block-img")
            }
        }
        parentTag in INLINE_IMAGE_PARENTS -> {
            val isSmall = w in 1..120 || h in 1..120
            val isUnknown = w <= 0 && h <= 0
            if (isSmall || isUnknown) {
                node.addClass("mr-inline-img")
            }
        }
    }
}

private fun handleOtherRebasableTag(
    node: Element,
    tag: String,
    baseDir: String,
    normPrefix: String,
    archive: BookArchive?,
    bookId: Long,
    chapterIndex: Int,
    chapterTitle: String,
    alreadyRebasedSrcset: Boolean,
    collectIllustrations: Boolean,
    outIllustrations: MutableList<Pair<BookIllustration, Element>>,
    resolveDims: (BookArchive, String, Long) -> Pair<Int, Int>?
) {
    when (tag) {
        "a", "area" -> rebaseNavigationHref(node, baseDir, normPrefix)
        "source" -> {
            rebaseAttr(node, "src", baseDir, normPrefix)
            if (!alreadyRebasedSrcset) rebaseSrcset(node, baseDir, normPrefix)
        }
        "image" -> handleSvgImageElement(
            node, baseDir, normPrefix, archive, bookId, chapterIndex, chapterTitle,
            collectIllustrations, outIllustrations, resolveDims
        )
        "use" -> {
            rebaseAttr(node, "href", baseDir, normPrefix)
            rebaseAttr(node, "xlink:href", baseDir, normPrefix)
            if (node.hasAttr("xlink:href") && !node.hasAttr("href")) {
                node.attr("href", node.attr("xlink:href"))
            }
        }
        "video" -> {
            rebaseAttr(node, "src", baseDir, normPrefix)
            rebaseAttr(node, "poster", baseDir, normPrefix)
        }
        "audio", "track" -> rebaseAttr(node, "src", baseDir, normPrefix)
    }
}

private fun handleSvgImageElement(
    node: Element,
    baseDir: String,
    normPrefix: String,
    archive: BookArchive?,
    bookId: Long,
    chapterIndex: Int,
    chapterTitle: String,
    collectIllustrations: Boolean,
    outIllustrations: MutableList<Pair<BookIllustration, Element>>,
    resolveDims: (BookArchive, String, Long) -> Pair<Int, Int>?
) {
    val rawHref = node.attr("href").trim().ifEmpty { node.attr("xlink:href").trim() }
    val resolvedSvgImgPath: String? = when {
        rawHref.startsWith(normPrefix) -> ReaderPathMath.normalizePath(
            ReaderPathMath.safeDecodeUrl(rawHref.removePrefix(normPrefix).substringBefore('#').substringBefore('?'))
        )
        rawHref.isNotEmpty() && isRelativeResourceUrl(rawHref) -> {
            val decodedRel = ReaderPathMath.safeDecodeUrl(rawHref.substringBefore('#').substringBefore('?'))
            val resolved = ReaderPathMath.resolveRelative(baseDir, decodedRel)
            val encodedUrl = "$normPrefix${ReaderPathMath.encodePathSegments(resolved)}"
            node.attr("href", encodedUrl)
            if (node.hasAttr("xlink:href")) node.attr("xlink:href", encodedUrl)
            resolved
        }
        else -> {
            val xlinkHref = node.attr("xlink:href").trim()
            if (xlinkHref.isNotEmpty() && !node.hasAttr("href")) node.attr("href", xlinkHref)
            null
        }
    }
    val canCollect = collectIllustrations && archive != null && !resolvedSvgImgPath.isNullOrEmpty()
    if (!canCollect) return
    val dims = resolveDims(archive, resolvedSvgImgPath, bookId)
    val w = dims?.first ?: node.attr("width").toFloatOrNull()?.toInt() ?: 0
    val h = dims?.second ?: node.attr("height").toFloatOrNull()?.toInt() ?: 0
    if (w <= 0 || h <= 0 || !checkQualifyingIllustration(w, h)) return
    val blockAnchorEl = node.parents().firstOrNull { it.normalName() == "svg" } ?: node
    outIllustrations.add(
        BookIllustration(
            path = resolvedSvgImgPath,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            alt = null,
            width = w,
            height = h,
            blockIndex = 0
        ) to blockAnchorEl
    )
}
