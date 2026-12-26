package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.normalizeRawChapterHtml
import com.dollchestra.aperire.domain.reader.BookSearchMatcher
import java.util.IdentityHashMap
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * 富文本章节块提取与可见摘要提取单一事实源。
 *
 * [BLOCK_SELECTOR] 与遍历规则严格镜像 `web-reader/src/utils.ts` 与 `web-reader/src/search-highlight.ts`，
 * 确保 Native 端搜索/TTS/插图 `blockIndex` 与 WebView DOM 序号、跨 `<br>` 分词与嵌套块文本完全一致。
 */
internal object HtmlBlockExtractor {

    const val BLOCK_SELECTOR =
        "p, h1, h2, h3, h4, h5, h6, blockquote, pre, li, td, th, dt, dd, figcaption, footer, address, " +
            "div.paragraph, div.image-wrapper, div.center, div.illust, " +
            "div:not(:has(p, h1, h2, h3, h4, h5, h6, blockquote, pre, " +
            "li, td, th, dt, dd, figcaption, footer, address, div, figure, img, svg)), " +
            "figure, img, svg:has(image)"

    private val SKIP_TAGS = hashSetOf("script", "style", "rt", "rp")

    fun extractBlocksFromHtml(rawHtml: String, out: MutableList<String>) {
        if (rawHtml.isBlank()) return
        val doc = Jsoup.parse(normalizeRawChapterHtml(rawHtml))
        extractBlocksFromRoot(doc.body(), out)
    }

    fun extractBlocksFromFragment(fragmentHtml: String): List<String> {
        if (fragmentHtml.isBlank()) return emptyList()
        val doc = Jsoup.parseBodyFragment(fragmentHtml)
        val out = ArrayList<String>()
        extractBlocksFromRoot(doc.body(), out)
        return out
    }

    fun extractBlocksFromRoot(root: Element, out: MutableList<String>) {
        val matchedElements = root.select(BLOCK_SELECTOR)
        if (matchedElements.isEmpty()) return

        val blockSet = IdentityHashMap<Element, Boolean>(matchedElements.size)
        for (el in matchedElements) {
            blockSet[el] = true
        }

        val sb = StringBuilder(128)
        for (el in matchedElements) {
            sb.setLength(0)
            val collector = BlockTextCollector(sb, maxLength = Int.MAX_VALUE)
            collectBlockText(el, el, blockSet, collector)
            out.add(sb.toString())
        }
    }

    fun extractVisibleSnippet(
        rawHtml: String,
        maxLength: Int,
        isFragment: Boolean = false
    ): String {
        if (maxLength <= 0 || rawHtml.isBlank()) return ""
        val doc = if (isFragment) {
            Jsoup.parseBodyFragment(rawHtml)
        } else {
            Jsoup.parse(normalizeRawChapterHtml(rawHtml))
        }
        val sb = StringBuilder(maxLength)
        val collector = BlockTextCollector(sb, maxLength = maxLength)
        collectVisibleText(doc.body(), collector)
        return sb.toString().trimEnd()
    }

    private class BlockTextCollector(
        val out: StringBuilder,
        val maxLength: Int
    ) {
        var hasContent = false
        var pendingSpace = false

        val isFull: Boolean get() = out.length >= maxLength

        fun markSeparator() {
            if (hasContent) pendingSpace = true
        }

        fun appendText(text: String) {
            for (i in text.indices) {
                if (isFull) return
                val c = text[i]
                if (BookSearchMatcher.isSearchWhitespace(c)) {
                    if (hasContent) pendingSpace = true
                    continue
                }
                if (pendingSpace) {
                    if (out.length + 1 >= maxLength) return
                    out.append(' ')
                    pendingSpace = false
                }
                hasContent = true
                out.append(c)
            }
        }
    }

    private fun collectBlockText(
        node: Node,
        rootBlock: Element,
        blockSet: IdentityHashMap<Element, Boolean>,
        collector: BlockTextCollector
    ) {
        for (child in node.childNodes()) {
            when (child) {
                is TextNode -> collector.appendText(child.wholeText)
                is Element -> {
                    val tag = child.normalName()
                    val isNestedBlock = child !== rootBlock && blockSet.containsKey(child)
                    when {
                        tag in SKIP_TAGS || isNestedBlock -> Unit
                        tag == "br" -> collector.markSeparator()
                        else -> collectBlockText(child, rootBlock, blockSet, collector)
                    }
                }
            }
        }
    }

    private fun collectVisibleText(node: Node, collector: BlockTextCollector) {
        if (collector.isFull) return
        for (child in node.childNodes()) {
            if (collector.isFull) return
            when (child) {
                is TextNode -> collector.appendText(child.wholeText)
                is Element -> {
                    val tag = child.normalName()
                    if (tag in SKIP_TAGS) continue
                    if (tag == "br" || child.isBlock) {
                        collector.markSeparator()
                    }
                    if (tag != "br") {
                        collectVisibleText(child, collector)
                        if (child.isBlock) collector.markSeparator()
                    }
                }
            }
        }
    }
}
