package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escape
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escapeAttr
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.idAttr
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.normalizeInlineText
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.normalizeText
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import java.util.Locale

internal object Fb2BlockRenderer {

    private val BLOCK_TAGS = setOf(
        "title", "subtitle", "p", "epigraph", "poem", "cite", "empty-line", "image", "table", "annotation"
    )
    private val ALIGN_VALUES = setOf("left", "right", "center", "justify")

    fun renderBlock(node: Fb2Node, ctx: Fb2RenderContext): String {
        val nodeId = node.attr("id").trim()
        if (nodeId.isNotEmpty()) ctx.idToChapterPath.putIfAbsent(nodeId, ctx.chapterPath)
        return when (node.tagName) {
            "title" -> renderTitle(node, ctx.depth)
            "subtitle" -> renderSubtitle(node, nodeId, ctx)
            "p" -> renderParagraph(node, nodeId, ctx)
            "epigraph" -> renderEpigraph(node, ctx)
            "poem" -> Fb2PoemRenderer.render(node, ctx)
            "cite" -> renderCite(node, nodeId, ctx)
            "empty-line" -> "<div class=\"fb2-empty-line\"></div>"
            "image" -> renderBlockImage(node, ctx.binaries) ?: ""
            "table" -> renderTable(node, ctx)
            "annotation" -> renderAnnotation(node, ctx)
            "text-author" -> renderTextAuthor(node, ctx)
            "section" -> Fb2SectionRenderer.convertSection(node, ctx.atDepth(ctx.depth + 1), includeRootTitle = true)
            else -> renderFallback(node, ctx)
        }
    }

    fun renderTitle(node: Fb2Node, depth: Int, forcedId: String? = null): String {
        val text = normalizeText(node.text())
        if (text.isEmpty()) return ""
        val level = (depth + 1).coerceIn(1, 4)
        val id = node.attr("id").trim().ifEmpty { forcedId.orEmpty() }
        return "<h$level${idAttr(id)}>${escape(text)}</h$level>"
    }

    private fun renderSubtitle(node: Fb2Node, nodeId: String, ctx: Fb2RenderContext): String {
        val content = renderInlineChildren(node, ctx)
        return """<h4 class="fb2-subtitle"${idAttr(nodeId)}>$content</h4>"""
    }

    private fun renderParagraph(node: Fb2Node, nodeId: String, ctx: Fb2RenderContext): String {
        val type = node.attr("type").trim()
        val classAttr = if (type == "footnote") """ class="fb2-footnote"""" else ""
        val content = renderInlineChildren(node, ctx)
        return "<p${idAttr(nodeId)}$classAttr${langAttr(node)}>$content</p>"
    }

    private fun renderEpigraph(node: Fb2Node, ctx: Fb2RenderContext): String {
        val sb = StringBuilder("""<blockquote class="fb2-epigraph">""")
        appendFlowChildren(sb, node, ctx)
        sb.append("</blockquote>")
        return sb.toString()
    }

    private fun renderCite(node: Fb2Node, nodeId: String, ctx: Fb2RenderContext): String {
        val content = renderFlowChildren(node, ctx)
        return """<blockquote class="fb2-cite"${idAttr(nodeId)}>$content</blockquote>"""
    }

    private fun renderAnnotation(node: Fb2Node, ctx: Fb2RenderContext): String {
        val content = renderFlowChildren(node, ctx)
        return """<div class="fb2-annotation">$content</div>"""
    }

    private fun renderTextAuthor(node: Fb2Node, ctx: Fb2RenderContext): String {
        val content = renderInlineChildren(node, ctx)
        return """<footer class="fb2-author">$content</footer>"""
    }

    private fun renderFallback(node: Fb2Node, ctx: Fb2RenderContext): String {
        val content = renderInline(node, ctx)
        return if (content.isBlank()) "" else "<p>$content</p>"
    }

    private fun renderBlockImage(node: Fb2Node, binaries: Fb2BinaryIndex): String? {
        val href = Fb2SectionRenderer.imageHref(node)
        val path = Fb2Binaries.resolveImagePath(href, binaries.pathByOriginalId) ?: return null
        val alt = node.attr("alt").trim().ifEmpty { node.attr("title").trim() }
        val id = node.attr("id").trim()
        return """<figure class="fb2-image"${idAttr(id)}><img src="../$path" alt="${escapeAttr(alt)}"/></figure>"""
    }

    private fun renderTable(node: Fb2Node, ctx: Fb2RenderContext): String {
        val sb = StringBuilder("""<table class="fb2-table">""")
        for (row in node.elementChildren()) {
            if (row.tagName == "tr") {
                sb.append("<tr>")
                appendTableRowCells(sb, row, ctx)
                sb.append("</tr>")
            }
        }
        sb.append("</table>")
        return sb.toString()
    }

    private fun appendTableRowCells(sb: StringBuilder, row: Fb2Node, ctx: Fb2RenderContext) {
        for (cell in row.elementChildren()) {
            if (cell.tagName == "td" || cell.tagName == "th") {
                val attrs = buildCellAttrs(cell)
                val content = renderFlowChildren(cell, ctx)
                sb.append("<${cell.tagName}$attrs>$content</${cell.tagName}>")
            }
        }
    }

    private fun buildCellAttrs(cell: Fb2Node): String {
        val sb = StringBuilder()
        val id = cell.attr("id").trim()
        if (id.isNotEmpty()) sb.append(idAttr(id))
        val colspan = cell.attr("colspan").trim()
        if (colspan.isNotEmpty() && colspan.all(Char::isDigit)) sb.append(""" colspan="$colspan"""")
        val rowspan = cell.attr("rowspan").trim()
        if (rowspan.isNotEmpty() && rowspan.all(Char::isDigit)) sb.append(""" rowspan="$rowspan"""")
        val align = cell.attr("align").trim().lowercase(Locale.ROOT)
        if (align in ALIGN_VALUES) sb.append(""" style="text-align:$align"""")
        return sb.toString()
    }

    fun renderFlowChildren(node: Fb2Node, ctx: Fb2RenderContext): String {
        val sb = StringBuilder()
        appendFlowChildren(sb, node, ctx)
        return sb.toString()
    }

    fun appendFlowChildren(
        sb: StringBuilder,
        node: Fb2Node,
        ctx: Fb2RenderContext
    ) {
        var pendingInline = StringBuilder()
        fun flushInline() {
            val inline = pendingInline.toString()
            pendingInline = StringBuilder()
            val trimmed = inline.trim()
            if (trimmed.isNotEmpty()) sb.append("<p>").append(trimmed).append("</p>")
        }
        for (child in node.childNodes()) {
            when (child) {
                is PullText -> if (child.value.isNotBlank()) {
                    pendingInline.append(escape(normalizeText(child.value)))
                }
                is Fb2Node -> when (child.tagName) {
                    in BLOCK_TAGS, "text-author", "section" -> {
                        flushInline()
                        sb.append(renderBlock(child, ctx))
                    }
                    "v" -> {
                        flushInline()
                        sb.append(Fb2PoemRenderer.renderVerseLine(child, ctx))
                    }
                    else -> pendingInline.append(renderInline(child, ctx))
                }
            }
        }
        flushInline()
    }

    fun renderInlineChildren(node: Fb2Node, ctx: Fb2RenderContext): String {
        val sb = StringBuilder()
        for (child in node.childNodes()) {
            when (child) {
                is PullText -> sb.append(escape(normalizeInlineText(child.value)))
                is Fb2Node -> sb.append(renderInline(child, ctx))
            }
        }
        return sb.toString().trim()
    }

    private fun renderInline(node: Fb2Node, ctx: Fb2RenderContext): String {
        val id = node.attr("id").trim()
        if (id.isNotEmpty()) ctx.idToChapterPath.putIfAbsent(id, ctx.chapterPath)
        val lang = langAttr(node)
        return when (node.tagName) {
            "emphasis" -> "<em$lang>${renderInlineChildren(node, ctx)}</em>"
            "strong" -> "<strong$lang>${renderInlineChildren(node, ctx)}</strong>"
            "strikethrough" -> "<del$lang>${renderInlineChildren(node, ctx)}</del>"
            "sub" -> "<sub$lang>${renderInlineChildren(node, ctx)}</sub>"
            "sup" -> "<sup$lang>${renderInlineChildren(node, ctx)}</sup>"
            "code" -> "<code$lang>${renderInlineChildren(node, ctx)}</code>"
            "a" -> renderAnchor(node, ctx)
            "image" -> Fb2SectionRenderer.renderInlineImage(node, ctx.binaries)
            "p", "subtitle", "title" -> renderInlineChildren(node, ctx)
            else -> {
                val inner = renderInlineChildren(node, ctx)
                if (lang.isNotEmpty()) "<span$lang>$inner</span>" else inner
            }
        }
    }

    private fun langAttr(node: Fb2Node): String {
        val raw = node.attr("xml:lang").ifBlank { node.attr("lang") }
        val normalized = BookMetadataSanitizer.normalizeLanguageTag(raw) ?: return ""
        return """ lang="${escapeAttr(normalized)}""""
    }

    private fun renderAnchor(node: Fb2Node, ctx: Fb2RenderContext): String {
        val rawHref = node.attr("href").trim()
        val inner = renderInlineChildren(node, ctx).ifEmpty { escape(rawHref.removePrefix("#")) }
        if (rawHref.startsWith("#")) {
            return renderInternalAnchor(node, rawHref.removePrefix("#").trim(), inner, ctx)
        }
        if (rawHref.isEmpty()) return inner
        val scheme = rawHref.substringBefore(':', "").lowercase(Locale.ROOT)
        if (scheme !in setOf("http", "https", "mailto")) return inner
        return """<a href="${escapeAttr(rawHref)}" rel="noopener noreferrer">$inner</a>"""
    }

    private fun renderInternalAnchor(
        node: Fb2Node,
        id: String,
        inner: String,
        ctx: Fb2RenderContext
    ): String {
        if (id.isEmpty()) return inner
        val isNote = ctx.noteIds.contains(id) || node.attr("type").trim().equals("note", ignoreCase = true)
        val css = if (isNote) """ class="fb2-note-ref"""" else ""
        val target = ctx.idToChapterPath[id]
        val href = if (target != null && target != ctx.chapterPath) {
            "${target.substringAfterLast('/')}#$id"
        } else {
            "#$id"
        }
        return """<a$css href="${escapeAttr(href)}">$inner</a>"""
    }
}
