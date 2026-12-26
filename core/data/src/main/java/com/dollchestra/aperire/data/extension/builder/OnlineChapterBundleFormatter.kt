package com.dollchestra.aperire.data.extension.builder

import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.parser.HtmlBlockExtractor
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.extension.RemoteChapterContent
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.security.MessageDigest
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

data class FormattedOnlineChapter(
    val payload: ChapterBundlePayload,
    val imageUrlMap: Map<String, String>,
)

/**
 * 将在线扩展拉取的 [RemoteChapterContent] 直接转换为阅读器终态 [ChapterBundlePayload]。
 *
 * 所有外链图片均改写至虚拟域名下的 `ext-img/{sha256}.{ext}` 路径，由 Native 代理缓存拦截，
 * 确保 WebView 严格保持在 `https://reader.aperire.local/` 离线沙盒内。
 */
object OnlineChapterBundleFormatter {

    const val PROXY_IMAGE_PREFIX = "ext-img/"

    private const val DANGEROUS_TAG_SELECTOR =
        "script, iframe, object, embed, form, input, button, textarea, select, style, link, meta, base, noscript, applet"

    private val DANGEROUS_CSS_REGEX = Regex("""url\s*\(|expression\s*\(|@import""", RegexOption.IGNORE_CASE)
    private val DANGEROUS_HREF_REGEX = Regex("""^\s*(?:javascript|vbscript|data):""", RegexOption.IGNORE_CASE)

    private val SEMANTIC_INLINE_CSS = """
        .emphasisDots {
          font-style: normal;
          text-emphasis-style: filled dot;
          -webkit-text-emphasis-style: filled dot;
        }
        ruby rt { font-size: 0.55em; }
        .chapter-group { opacity: 0.72; margin-block-end: 0.4em; }
        .chapter-title { margin-block-end: 1.4em; }
        .author-note { opacity: 0.85; margin-block: 1.2em; padding: 0.8em; }
    """.trimIndent()

    fun format(
        content: RemoteChapterContent,
        chapterIndex: Int,
        resourcePrefix: String = "/",
        groupTitle: String? = content.groupTitle,
    ): FormattedOnlineChapter {
        val normPrefix = normalizeResourcePrefix(resourcePrefix)
        val imageUrlMap = LinkedHashMap<String, String>()

        val doc = Document.createShell("")
        doc.outputSettings().prettyPrint(false)

        val section = doc.createElement("section")
            .attr("class", "mr-chapter")
            .attr("id", "chapter-$chapterIndex")
            .attr("data-chapter-index", chapterIndex.toString())

        val resolvedGroup = groupTitle?.trim()?.takeIf { it.isNotEmpty() }
        if (resolvedGroup != null) {
            section.appendElement("p")
                .addClass("chapter-group")
                .text(resolvedGroup)
        }

        val resolvedTitle = content.title.trim()
        if (resolvedTitle.isNotEmpty()) {
            section.appendElement("h1")
                .addClass("chapter-title")
                .text(resolvedTitle)
        }

        content.authorNoteBefore?.takeIf { it.isNotBlank() }?.let { rawNote ->
            val aside = section.appendElement("aside").addClass("author-note")
            appendSanitizedFragment(rawNote, aside, normPrefix, imageUrlMap)
        }

        val bodyDiv = section.appendElement("div").addClass("chapter-body")
        appendSanitizedFragment(content.bodyHtml, bodyDiv, normPrefix, imageUrlMap)

        content.authorNoteAfter?.takeIf { it.isNotBlank() }?.let { rawNote ->
            val aside = section.appendElement("aside").addClass("author-note")
            appendSanitizedFragment(rawNote, aside, normPrefix, imageUrlMap)
        }

        val payload = ChapterBundlePayload(
            chapterIndex = chapterIndex,
            externalCssUrls = emptyList(),
            inlineCss = SEMANTIC_INLINE_CSS,
            bodyClasses = emptyList(),
            sectionHtml = section.outerHtml(),
        )
        return FormattedOnlineChapter(
            payload = payload,
            imageUrlMap = imageUrlMap,
        )
    }

    fun extractBlocks(
        content: RemoteChapterContent,
        groupTitle: String? = content.groupTitle,
    ): List<String> {
        val formatted = format(
            content = content,
            chapterIndex = 0,
            resourcePrefix = "/",
            groupTitle = groupTitle,
        )
        return HtmlBlockExtractor.extractBlocksFromFragment(formatted.payload.sectionHtml)
    }

    fun countReadableChars(content: RemoteChapterContent): Long {
        val doc = Jsoup.parseBodyFragment(buildString {
            append(content.title)
            append('\n')
            content.authorNoteBefore?.let { append(it).append('\n') }
            append(content.bodyHtml)
            content.authorNoteAfter?.let { append('\n').append(it) }
        })
        doc.select("script, style, rt, rp").remove()
        var count = 0L
        for (ch in doc.text()) {
            if (!ch.isWhitespace()) {
                count++
            }
        }
        return count.coerceAtLeast(1L)
    }

    fun extractSnippet(content: RemoteChapterContent, maxLength: Int): String =
        HtmlBlockExtractor.extractVisibleSnippet(content.bodyHtml, maxLength, isFragment = true)

    fun extractSearchBlocks(
        content: RemoteChapterContent,
        groupTitle: String? = content.groupTitle,
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<String> {
        val raw = extractBlocks(content, groupTitle)
        if (conversionMode == ChineseConversionMode.None || raw.isEmpty()) return raw
        return raw.map { ChineseScriptConverter.convertText(it, conversionMode) }
    }

    fun searchChapter(
        chapter: Chapter,
        content: RemoteChapterContent,
        query: String,
        maxMatches: Int = Int.MAX_VALUE,
        groupTitle: String? = content.groupTitle,
        options: BookSearchOptions = BookSearchOptions(),
        conversionMode: ChineseConversionMode = ChineseConversionMode.None
    ): List<BookSearchMatch> {
        if (query.isEmpty() || maxMatches <= 0) return emptyList()
        val effectiveQuery = ChineseScriptConverter.convertText(query, conversionMode)
        val blocks = extractSearchBlocks(content, groupTitle, conversionMode)
        if (blocks.isEmpty()) return emptyList()
        val displayTitle = ChineseScriptConverter.convertText(chapter.title, conversionMode)
        return BookSearchSnippetExtractor.findMatchesInBlocks(
            chapterIndex = chapter.index,
            chapterTitle = displayTitle,
            blocks = blocks,
            query = effectiveQuery,
            maxMatches = maxMatches,
            options = options,
        )
    }

    /**
     * 将 HTML 中的外链图片重写为 EPUB 内部相对路径（用于按需导出 EPUB 3）。
     */
    fun rewriteHtmlImagesForEpub(
        rawHtml: String,
        imageUrlToHref: (String) -> String?,
    ): String {
        val fragment = Jsoup.parseBodyFragment(rawHtml)
        fragment.outputSettings().prettyPrint(false)
        sanitizeElements(fragment.body()) { imgEl, rawUrl ->
            val href = imageUrlToHref(rawUrl)
            if (href != null) {
                imgEl.attr("src", "../${href.trimStart('/')}")
            } else {
                imgEl.remove()
            }
        }
        return fragment.body().html()
    }

    fun extractRemoteImageUrls(content: RemoteChapterContent): List<String> {
        val urls = LinkedHashSet<String>()
        urls.addAll(content.imageUrls.mapNotNull(::normalizeHttpUrl))
        val combined = buildString {
            content.authorNoteBefore?.let { append(it) }
            append(content.bodyHtml)
            content.authorNoteAfter?.let { append(it) }
        }
        if (combined.contains("<img", ignoreCase = true)) {
            val fragment = Jsoup.parseBodyFragment(combined)
            for (img in fragment.select("img")) {
                val raw = img.attr("src").ifBlank { img.attr("data-src") }.ifBlank { img.attr("data-original") }
                normalizeHttpUrl(raw)?.let { urls.add(it) }
            }
        }
        return urls.toList()
    }

    fun buildProxyRelativePath(remoteUrl: String): String {
        val hash = sha256Hex(remoteUrl.toByteArray(Charsets.UTF_8))
        val ext = guessImageExtension(remoteUrl)
        return "$PROXY_IMAGE_PREFIX$hash.$ext"
    }

    private fun appendSanitizedFragment(
        rawHtml: String,
        target: Element,
        normPrefix: String,
        imageUrlMap: MutableMap<String, String>,
    ) {
        val fragment = Jsoup.parseBodyFragment(rawHtml)
        fragment.outputSettings().prettyPrint(false)
        sanitizeElements(fragment.body()) { imgEl, normalizedUrl ->
            val relativePath = buildProxyRelativePath(normalizedUrl)
            imageUrlMap[relativePath] = normalizedUrl
            imgEl.attr("src", "$normPrefix$relativePath")
            imgEl.attr("decoding", "async")
        }
        for (node in fragment.body().childNodes().toList()) {
            target.appendChild(node)
        }
    }

    private fun sanitizeElements(
        root: Element,
        onRemoteImage: (imgEl: Element, normalizedUrl: String) -> Unit,
    ) {
        root.select(DANGEROUS_TAG_SELECTOR).remove()

        val allElements = root.allElements.toList()
        for (el in allElements) {
            if (el === root || el.parent() == null) continue
            sanitizeElementAttributes(el)
            if (el.normalName() == "img") {
                sanitizeImageElement(el, onRemoteImage)
            }
        }
    }

    private fun sanitizeElementAttributes(el: Element) {
        val attrsToRemove = ArrayList<String>()
        var explicitLang: String? = null
        var xmlLang: String? = null
        for (attr in el.attributes()) {
            val key = attr.key.lowercase(Locale.ROOT)
            when {
                isDangerousAttribute(key, attr.value) -> attrsToRemove.add(attr.key)
                key == "lang" -> explicitLang = attr.value
                key == "xml:lang" -> xmlLang = attr.value
            }
        }
        attrsToRemove.forEach { el.removeAttr(it) }
        syncNormalizedLangAttr(el, explicitLang, xmlLang)
    }

    private fun isDangerousAttribute(lowerKey: String, value: String): Boolean =
        lowerKey.startsWith("on") ||
            lowerKey == "srcdoc" ||
            lowerKey == "formaction" ||
            ((lowerKey == "href" || lowerKey == "xlink:href") && DANGEROUS_HREF_REGEX.containsMatchIn(value)) ||
            (lowerKey == "style" && DANGEROUS_CSS_REGEX.containsMatchIn(value))

    private fun syncNormalizedLangAttr(el: Element, explicitLang: String?, xmlLang: String?) {
        if (explicitLang == null && xmlLang == null) return
        val normalized = BookMetadataSanitizer.normalizeLanguageTag(explicitLang)
            ?: BookMetadataSanitizer.normalizeLanguageTag(xmlLang)
        if (normalized != null) {
            el.attr("lang", normalized)
        } else if (explicitLang != null) {
            el.removeAttr("lang")
        }
    }

    private fun sanitizeImageElement(
        el: Element,
        onRemoteImage: (imgEl: Element, normalizedUrl: String) -> Unit,
    ) {
        val rawSrc = el.attr("src").trim()
            .ifEmpty { el.attr("data-src").trim() }
            .ifEmpty { el.attr("data-original").trim() }
        el.removeAttr("srcset")
        el.removeAttr("loading")
        el.removeAttr("data-src")
        el.removeAttr("data-original")

        val normalizedUrl = normalizeHttpUrl(rawSrc)
        when {
            normalizedUrl != null -> onRemoteImage(el, normalizedUrl)
            rawSrc.startsWith("data:image/", ignoreCase = true) -> {
                el.attr("src", rawSrc)
                el.attr("decoding", "async")
            }
            else -> el.remove()
        }
    }

    private fun normalizeHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> null
        }
    }

    private fun normalizeResourcePrefix(prefix: String): String {
        val trimmed = prefix.trim()
        if (trimmed.isEmpty() || trimmed == "/") return "/"
        val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return if (withLeading.endsWith("/")) withLeading else "$withLeading/"
    }

    private fun guessImageExtension(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            path.endsWith(".png") -> "png"
            path.endsWith(".webp") -> "webp"
            path.endsWith(".gif") -> "gif"
            path.endsWith(".avif") -> "avif"
            path.endsWith(".svg") -> "svg"
            else -> "jpg"
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
