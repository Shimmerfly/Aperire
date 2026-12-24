package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.CSS_ENTRY_PATH
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.HREF_HASH_REGEX
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.buildCss
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.countWords
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escape
import com.dollchestra.aperire.data.parser.fb2.Fb2HtmlSupport.escapeAttr
import com.dollchestra.aperire.data.parser.fb2.Fb2SectionRenderer.DEFAULT_COVER_TITLE
import com.dollchestra.aperire.data.parser.fb2.Fb2SectionRenderer.chapterPath
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode

internal object Fb2HtmlConverter {

    private const val MAX_CHAPTERS = 2000

    fun convert(
        document: Fb2Document,
        binaries: Fb2BinaryIndex,
        metadata: Fb2Metadata,
        fallbackTitle: String
    ): Fb2ConvertedBook {
        val docTitle = metadata.title.ifBlank { fallbackTitle }.trim().ifBlank { fallbackTitle }
        val notesBodies = document.bodies.filter(Fb2SectionRenderer::isNotesBody)
        val notesBodySet = notesBodies.toSet()
        val mainBody = document.bodies.firstOrNull { it !in notesBodySet } ?: document.bodies.firstOrNull()
        val noteIds = Fb2SectionRenderer.noteIdsFrom(notesBodies)

        val idToChapterPath = HashMap<String, String>()
        val drafts = ArrayList<Fb2ChapterDraft>()
        val tocNodes = ArrayList<Fb2TocNodeBuilder>()
        val context = Fb2RenderContext(
            binaries = binaries,
            idToChapterPath = idToChapterPath,
            noteIds = noteIds,
            chapterPath = "",
            depth = 0
        )

        val coverPath = Fb2SectionRenderer.resolveCoverPath(document, binaries)
        appendCoverChapter(coverPath, drafts, tocNodes)

        val sectionNodes = mainBody?.childNodesBy("section").orEmpty()
        if (sectionNodes.isEmpty()) {
            appendSingleBodyChapter(document, mainBody, docTitle, context, drafts, tocNodes)
        } else {
            appendSectionChapters(sectionNodes, docTitle, context, drafts, tocNodes)
        }
        appendNotesChapter(notesBodies, context, drafts, tocNodes)

        val finalDrafts = drafts.map { draft ->
            draft.copy(bodyHtml = rewriteAnchors(draft.bodyHtml, idToChapterPath, draft.path))
        }
        val chapters = finalDrafts.map { it.toChapter(countWords(it.bodyHtml)) }
        val chapterBytesByPath = finalDrafts.associate { draft ->
            draft.path to wrapChapterDocument(draft.bodyHtml, draft.title, metadata.language).toByteArray(Charsets.UTF_8)
        }
        val finalToc = mapTocBuilders(tocNodes, chapters)
        return Fb2ConvertedBook(
            title = docTitle,
            author = metadata.author,
            authors = metadata.authors,
            description = metadata.description,
            series = metadata.series,
            seriesPosition = metadata.seriesPosition,
            publisher = metadata.publisher,
            publishDate = metadata.publishDate,
            isbn = metadata.isbn,
            language = metadata.language,
            subjects = metadata.subjects,
            subjectList = metadata.subjectList,
            rights = metadata.rights,
            coverPath = coverPath,
            chapters = chapters,
            chapterBytesByPath = chapterBytesByPath,
            tocTree = finalToc,
            wordCount = chapters.sumOf { it.charCount }
        )
    }

    fun wrapChapterDocument(bodyHtml: String, title: String, language: String? = null): String {
        val langAttr = language?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { """ lang="${escapeAttr(it)}"""" }
            .orEmpty()
        return "<!DOCTYPE html><html xmlns=\"http://www.w3.org/1999/xhtml\"$langAttr><head><meta charset=\"utf-8\"/>" +
            "<title>${escape(title)}</title><link rel=\"stylesheet\" href=\"../$CSS_ENTRY_PATH\"/></head>" +
            "<body><section class=\"fb2-chapter\">$bodyHtml</section></body></html>"
    }

    private fun appendCoverChapter(
        coverPath: String?,
        drafts: MutableList<Fb2ChapterDraft>,
        tocNodes: MutableList<Fb2TocNodeBuilder>
    ) {
        if (coverPath == null) return
        val coverHtml = Fb2SectionRenderer.coverHtml(coverPath)
        val coverIndex = drafts.size
        drafts.add(Fb2ChapterDraft(coverIndex, chapterPath(coverIndex), DEFAULT_COVER_TITLE, coverHtml))
        tocNodes.add(Fb2TocNodeBuilder(title = DEFAULT_COVER_TITLE, chapterIndex = coverIndex, anchorId = null))
    }

    private fun appendSingleBodyChapter(
        document: Fb2Document,
        mainBody: Fb2Node?,
        docTitle: String,
        context: Fb2RenderContext,
        drafts: MutableList<Fb2ChapterDraft>,
        tocNodes: MutableList<Fb2TocNodeBuilder>
    ) {
        val index = drafts.size
        val path = chapterPath(index)
        val html = Fb2SectionRenderer.convertFlowContainer(mainBody, context.withChapterPath(path))
        val firstSection = mainBody?.childNodesBy("section")?.firstOrNull()
        val title = Fb2SectionRenderer.sectionTitle(firstSection) ?: docTitle
        drafts.add(Fb2ChapterDraft(index, path, title, html))
        tocNodes.add(Fb2TocNodeBuilder(title = title, chapterIndex = index, anchorId = null))
    }

    private fun appendSectionChapters(
        sectionNodes: List<Fb2Node>,
        docTitle: String,
        context: Fb2RenderContext,
        drafts: MutableList<Fb2ChapterDraft>,
        tocNodes: MutableList<Fb2TocNodeBuilder>
    ) {
        for (section in sectionNodes) {
            if (drafts.size >= MAX_CHAPTERS) return
            if (Fb2SectionRenderer.hasMeaningfulContent(section)) {
                appendSectionChapter(section, docTitle, context, drafts, tocNodes)
            }
        }
    }

    private fun appendSectionChapter(
        section: Fb2Node,
        docTitle: String,
        context: Fb2RenderContext,
        drafts: MutableList<Fb2ChapterDraft>,
        tocNodes: MutableList<Fb2TocNodeBuilder>
    ) {
        val index = drafts.size
        val path = chapterPath(index)
        val sectionContext = context.withChapterPath(path)
        val html = Fb2SectionRenderer.convertSection(section, sectionContext, includeRootTitle = true)
        val resolvedTitle = Fb2SectionRenderer.sectionTitle(section)
            ?: if (html.isBlank()) return else Fb2SectionRenderer.defaultSectionTitle(index)
        drafts.add(Fb2ChapterDraft(index, path, resolvedTitle, html))
        val sectionAnchor = section.attr("id").trim().takeIf { it.isNotEmpty() }
        tocNodes.add(
            Fb2TocNodeBuilder(
                title = resolvedTitle,
                chapterIndex = index,
                anchorId = sectionAnchor,
                children = Fb2SectionRenderer.buildSectionChildren(
                    section = section,
                    ctx = sectionContext.atDepth(1),
                    chapterIndex = index
                )
            )
        )
    }

    private fun appendNotesChapter(
        notesBodies: List<Fb2Node>,
        context: Fb2RenderContext,
        drafts: MutableList<Fb2ChapterDraft>,
        tocNodes: MutableList<Fb2TocNodeBuilder>
    ) {
        if (notesBodies.isEmpty() || drafts.size >= MAX_CHAPTERS) return
        val notes = Fb2SectionRenderer.convertNotesBodies(notesBodies, drafts.size, context) ?: return
        drafts.add(notes.first)
        tocNodes.add(Fb2TocNodeBuilder(title = notes.first.title, chapterIndex = notes.first.index, anchorId = null))
    }

    private fun rewriteAnchors(html: String, idToChapterPath: Map<String, String>, currentPath: String): String {
        if (!html.contains("href=\"#")) return html
        return HREF_HASH_REGEX.replace(html) { match ->
            val id = match.groupValues[1]
            val target = idToChapterPath[id]
            if (target != null && target != currentPath) {
                """href="${target.substringAfterLast('/')}#$id""""
            } else {
                match.value
            }
        }
    }

    private fun mapTocBuilders(builders: List<Fb2TocNodeBuilder>, chapters: List<Chapter>): List<TocNode> {
        return builders.mapIndexed { idx, builder ->
            val id = "toc_${builder.chapterIndex}_$idx"
            TocNode(
                id = id,
                title = builder.title,
                level = 0,
                targetChapterIndex = chapters.getOrNull(builder.chapterIndex)?.index ?: builder.chapterIndex,
                targetAnchor = builder.anchorId,
                children = mapChildTocBuilders(builder.children, chapters, level = 1, parentId = id)
            )
        }
    }

    private fun mapChildTocBuilders(
        builders: List<Fb2TocNodeBuilder>,
        chapters: List<Chapter>,
        level: Int,
        parentId: String
    ): List<TocNode> {
        return builders.mapIndexed { idx, builder ->
            val id = "${parentId}_$idx"
            TocNode(
                id = id,
                title = builder.title,
                level = level,
                targetChapterIndex = chapters.getOrNull(builder.chapterIndex)?.index ?: builder.chapterIndex,
                targetAnchor = builder.anchorId,
                children = mapChildTocBuilders(builder.children, chapters, level + 1, id)
            )
        }
    }
}
