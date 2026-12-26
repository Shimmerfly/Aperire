package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escape
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.normalizeText

internal object Fb2PoemRenderer {

    fun render(node: Fb2Node, ctx: Fb2RenderContext): String {
        val sb = StringBuilder("""<div class="fb2-poem">""")
        for (child in node.childNodes()) {
            appendPoemChild(sb, child, ctx)
        }
        sb.append("</div>")
        return sb.toString()
    }

    fun renderVerseLine(node: Fb2Node, ctx: Fb2RenderContext): String {
        val content = Fb2BlockRenderer.renderInlineChildren(node, ctx)
        return """<p class="fb2-v">$content</p>"""
    }

    private fun appendPoemChild(sb: StringBuilder, child: NXmlNode, ctx: Fb2RenderContext) {
        when (child) {
            is PullText -> appendVerseText(sb, child.value)
            is Fb2Node -> appendPoemElement(sb, child, ctx)
        }
    }

    private fun appendPoemElement(sb: StringBuilder, element: Fb2Node, ctx: Fb2RenderContext) {
        when (element.tagName) {
            "stanza" -> appendStanza(sb, element, ctx)
            "v" -> sb.append(renderVerseLine(element, ctx))
            else -> sb.append(Fb2BlockRenderer.renderBlock(element, ctx))
        }
    }

    private fun appendStanza(sb: StringBuilder, stanza: Fb2Node, ctx: Fb2RenderContext) {
        sb.append("""<div class="fb2-stanza">""")
        for (line in stanza.childNodes()) {
            appendStanzaLine(sb, line, ctx)
        }
        sb.append("</div>")
    }

    private fun appendStanzaLine(sb: StringBuilder, line: NXmlNode, ctx: Fb2RenderContext) {
        when (line) {
            is PullText -> appendVerseText(sb, line.value)
            is Fb2Node -> appendPoemElement(sb, line, ctx)
        }
    }

    private fun appendVerseText(sb: StringBuilder, raw: String) {
        val text = raw.trim()
        if (text.isNotEmpty()) {
            sb.append("""<p class="fb2-v">""").append(escape(normalizeText(text))).append("</p>")
        }
    }
}
