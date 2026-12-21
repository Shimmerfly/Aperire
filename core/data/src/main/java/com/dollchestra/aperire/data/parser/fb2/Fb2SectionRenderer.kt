package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.countWords
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escape
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escapeAttr
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.idAttr
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.normalizeInlineText
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.normalizeText
import java.util.Locale

internal object Fb2SectionRenderer {

    private const val MAX_SECTION_DEPTH = 16
    private const val DEFAULT_SECTION_TITLE_PREFIX = "第 "
    private const val DEFAULT_SECTION_TITLE_SUFFIX = " 节"

    fun convertSection(
        section: Fb2Node,
        ctx: Fb2RenderContext,
        includeRootTitle: Boolean
    ): String {
        if (ctx.depth > MAX_SECTION_DEPTH) return escape(section.text())
        val sb = StringBuilder()
        val sectionId = section.attr("id").trim()
        if (sectionId.isNotEmpty()) ctx.idToChapterPath.putIfAbsent(sectionId, ctx.chapterPath)
        val titleNode = section.firstChild("title")
        val titleId = titleNode?.attr("id")?.trim().orEmpty()
        if (titleId.isNotEmpty()) ctx.idToChapterPath.putIfAbsent(titleId, ctx.chapterPath)
        val anchorId = titleId.ifEmpty { sectionId }.ifEmpty { null }
        val renderTitleWithAnchor = includeRootTitle && anchorId != null &&
            titleNode != null && titleNode.attr("id").trim().isEmpty()

        for (child in section.childNodes()) {
            val rendered = renderSectionChild(
                child = child,
                titleNode = titleNode,
                includeRootTitle = includeRootTitle,
                renderTitleWithAnchor = renderTitleWithAnchor,
                anchorId = anchorId,
                ctx = ctx
            )
            if (rendered.isNotEmpty()) sb.append(rendered)
        }
        appendAnchorFallback(sb, anchorId, renderTitleWithAnchor, titleNode, titleId)
        return sb.toString()
    }

    fun defaultSectionTitle(index: Int): String =
        "$DEFAULT_SECTION_TITLE_PREFIX${index + 1}$DEFAULT_SECTION_TITLE_SUFFIX"

    fun sectionTitle(section: Fb2Node?): String? {
        if (section == null) return null
        val titleText = section.firstChild("title")?.text()?.let(::normalizeText).orEmpty()
        return titleText.takeIf { it.isNotEmpty() }
    }

    fun hasMeaningfulContent(node: Fb2Node): Boolean {
        if (node.text().isNotBlank()) return true
        if (node.childNodesBy("image").isNotEmpty()) return true
        if (node.childNodesBy("empty-line").isNotEmpty()) return true
        if (node.childNodesBy("table").isNotEmpty()) return true
        return node.childNodesBy("section").any(::hasMeaningfulContent)
    }

    fun collectIds(node: Fb2Node, out: MutableSet<String>) {
        val id = node.attr("id").trim()
        if (id.isNotEmpty()) out.add(id)
        for (child in node.elementChildren()) collectIds(child, out)
    }

    fun convertFlowContainer(container: Fb2Node?, ctx: Fb2RenderContext): String {
        if (container == null) return ""
        val sb = StringBuilder()
        for (child in container.childNodes()) {
            when (child) {
                is PullText -> appendTextParagraph(sb, child.value)
                is Fb2Node -> {
                    if (child.tagName == "section") {
                        sb.append(convertSection(child, ctx.atDepth(0), includeRootTitle = true))
                    } else {
                        sb.append(Fb2BlockRenderer.renderBlock(child, ctx))
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun appendTextParagraph(sb: StringBuilder, raw: String) {
        val text = raw.trim()
        if (text.isNotEmpty()) sb.append("<p>").append(escape(text)).append("</p>")
    }

    private fun renderSectionChild(
        child: NXmlNode,
        titleNode: Fb2Node?,
        includeRootTitle: Boolean,
        renderTitleWithAnchor: Boolean,
        anchorId: String?,
        ctx: Fb2RenderContext
    ): String {
        return when (child) {
            is PullText -> {
                val text = child.value.trim()
                if (text.isEmpty()) "" else "<p>${escape(text)}</p>"
            }
            is Fb2Node -> renderElementChild(
                child = child,
                titleNode = titleNode,
                includeRootTitle = includeRootTitle,
                renderTitleWithAnchor = renderTitleWithAnchor,
                anchorId = anchorId,
                ctx = ctx
            )
            else -> ""
        }
    }

    private fun renderElementChild(
        child: Fb2Node,
        titleNode: Fb2Node?,
        includeRootTitle: Boolean,
        renderTitleWithAnchor: Boolean,
        anchorId: String?,
        ctx: Fb2RenderContext
    ): String {
        return when {
            child.tagName == "section" ->
                convertSection(child, ctx.atDepth(ctx.depth + 1), includeRootTitle = true)
            child.tagName == "title" && !includeRootTitle -> ""
            child === titleNode && renderTitleWithAnchor ->
                Fb2BlockRenderer.renderTitle(child, ctx.depth, anchorId)
            else -> Fb2BlockRenderer.renderBlock(child, ctx)
        }
    }

    private fun appendAnchorFallback(
        sb: StringBuilder,
        anchorId: String?,
        renderTitleWithAnchor: Boolean,
        titleNode: Fb2Node?,
        titleId: String
    ) {
        if (anchorId == null || renderTitleWithAnchor) return
        if (titleNode != null && titleId.isNotEmpty()) return
        val hasRenderedId = sb.contains("""id="${escapeAttr(anchorId)}"""")
        if (!hasRenderedId) {
            sb.insert(0, """<span class="fb2-anchor" id="${escapeAttr(anchorId)}"></span>""")
        }
    }

    fun buildSectionChildren(
        section: Fb2Node,
        ctx: Fb2RenderContext,
        chapterIndex: Int
    ): List<Fb2TocNodeBuilder> {
        if (ctx.depth > MAX_SECTION_DEPTH) return emptyList()
        val result = ArrayList<Fb2TocNodeBuilder>()
        for (child in section.childNodesBy("section")) {
            val title = if (hasMeaningfulContent(child)) sectionTitle(child) else null
            if (title != null) {
                val anchor = child.attr("id").trim().ifEmpty {
                    child.firstChild("title")?.attr("id")?.trim().orEmpty()
                }.takeIf { it.isNotEmpty() }
                result.add(
                    Fb2TocNodeBuilder(
                        title = title,
                        chapterIndex = chapterIndex,
                        anchorId = anchor,
                        children = buildSectionChildren(child, ctx.atDepth(ctx.depth + 1), chapterIndex)
                    )
                )
            }
        }
        return result
    }

    fun convertNotesBodies(
        notesBodies: List<Fb2Node>,
        index: Int,
        ctx: Fb2RenderContext
    ): Pair<Fb2ChapterDraft, List<Fb2TocNodeBuilder>>? {
        val path = chapterPath(index)
        val notesCtx = ctx.withChapterPath(path)
        val sb = StringBuilder()
        for (body in notesBodies) {
            body.firstChild("title")?.let { sb.append(Fb2BlockRenderer.renderTitle(it, 0)) }
            for (section in body.childNodesBy("section")) {
                val sectionId = section.attr("id").trim()
                if (sectionId.isNotEmpty()) notesCtx.idToChapterPath.putIfAbsent(sectionId, path)
                sb.append(Fb2BlockRenderer.renderBlock(section, notesCtx))
            }
        }
        val html = sb.toString()
        if (html.isBlank()) return null
        val title = notesBodies.firstNotNullOfOrNull { body ->
            body.firstChild("title")?.text()?.trim()?.takeIf { it.isNotEmpty() }
        } ?: DEFAULT_NOTES_TITLE
        return Fb2ChapterDraft(index, path, title, html, countWords(html)) to emptyList()
    }

    fun chapterPath(index: Int): String = "chapters/ch${(index + 1).toString().padStart(4, '0')}.xhtml"

    fun coverHtml(coverPath: String): String =
        """<figure class="fb2-image"><img src="../$coverPath" alt="$DEFAULT_COVER_TITLE"/></figure>"""

    fun noteIdsFrom(bodies: List<Fb2Node>): Set<String> {
        val result = LinkedHashSet<String>()
        for (body in bodies) collectIds(body, result)
        return result
    }

    fun isNotesBody(body: Fb2Node): Boolean {
        val name = body.attr("name").trim().lowercase(Locale.ROOT)
        return name == "notes" || name == "comments" || name == "footnotes"
    }

    fun resolveCoverPath(document: Fb2Document, binaries: Fb2BinaryIndex): String? {
        val coverImage = document.description
            ?.firstChild("title-info")
            ?.firstChild("coverpage")
            ?.firstChild("image")
        if (coverImage != null) {
            val resolved = Fb2Binaries.resolveImagePath(imageHref(coverImage), binaries.pathByOriginalId)
            if (resolved != null) return resolved
        }
        val coverByHint = binaries.refsById.entries.firstOrNull { (id, ref) ->
            id.contains("cover", ignoreCase = true) && Fb2Binaries.isImageBinary(id, ref.contentType)
        }?.key
        return coverByHint?.let { binaries.pathByOriginalId[it] }
    }

    fun imageHref(node: Fb2Node): String {
        val href = node.attr("href").trim()
        if (href.isNotEmpty()) return href
        val xlink = node.attr("xlink:href").trim()
        if (xlink.isNotEmpty()) return xlink
        return node.attrs.entries.firstOrNull { it.key.endsWith(":href", ignoreCase = true) }?.value?.trim().orEmpty()
    }

    fun renderInlineImage(node: Fb2Node, binaries: Fb2BinaryIndex): String {
        val path = Fb2Binaries.resolveImagePath(imageHref(node), binaries.pathByOriginalId) ?: return ""
        val alt = node.attr("alt").trim()
        return """<img class="fb2-inline-image" src="../$path" alt="${escapeAttr(alt)}"/>"""
    }

    fun inlineTextNodeText(raw: String): String = escape(normalizeInlineText(raw))

    const val DEFAULT_COVER_TITLE = "封面"
    const val DEFAULT_NOTES_TITLE = "注释"
}
