package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.WordCounter

internal data class Fb2ChapterDraft(
    val index: Int,
    val path: String,
    val title: String,
    val bodyHtml: String
) {
    fun toChapter(wordCount: Long): Chapter = Chapter(
        bookId = 0L,
        index = index,
        title = title,
        byteLength = bodyHtml.length.toLong(),
        resourcePath = path,
        charCount = wordCount
    )
}

internal data class Fb2TocNodeBuilder(
    val title: String,
    val chapterIndex: Int,
    val anchorId: String?,
    val children: List<Fb2TocNodeBuilder> = emptyList()
)

internal data class Fb2RenderContext(
    val binaries: Fb2BinaryIndex,
    val idToChapterPath: MutableMap<String, String>,
    val noteIds: Set<String>,
    val chapterPath: String,
    val depth: Int
) {
    fun atDepth(nextDepth: Int): Fb2RenderContext = copy(depth = nextDepth)
    fun withChapterPath(nextPath: String): Fb2RenderContext = copy(chapterPath = nextPath)
}

internal object Fb2HtmlSupport {

    const val CSS_ENTRY_PATH = "styles/fb2.css"

    private val XML_INVALID_CHARS = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val INLINE_WHITESPACE_REGEX = Regex("""[ \t\r\n]+""")

    val HREF_HASH_REGEX = Regex("""href="#([^"]+)"""")

    fun normalizeText(raw: String): String {
        val unescaped = if (raw.contains('&')) {
            org.jsoup.parser.Parser.unescapeEntities(raw, false)
        } else raw
        return unescaped.replace(WHITESPACE_REGEX, " ").trim()
    }

    fun normalizeInlineText(raw: String): String {
        val unescaped = if (raw.contains('&')) {
            org.jsoup.parser.Parser.unescapeEntities(raw, false)
        } else raw
        return unescaped.replace(INLINE_WHITESPACE_REGEX, " ").trim()
    }

    fun countWords(html: String): Long = WordCounter.countHtml(html)

    fun escape(raw: String): String {
        val cleaned = XML_INVALID_CHARS.replace(raw, "")
        val sb = StringBuilder(cleaned.length + 16)
        for (ch in cleaned) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun escapeAttr(raw: String): String = escape(raw)

    fun idAttr(id: String): String = if (id.isNotEmpty()) """ id="${escapeAttr(id)}"""" else ""

    fun buildCss(): String = """
        body { margin: 0; padding: 0; }
        .fb2-chapter { display: block; }
        .fb2-subtitle { margin-block: 0.8em 0.4em; text-align: center; font-weight: 600; font-size: 1.05em; }
        .fb2-epigraph { margin-block: 0.9em 1.1em; margin-inline: auto 0; padding-inline-start: 1.2em; max-inline-size: 82%; font-style: italic; }
        .fb2-author { margin-block-start: 0.4em; text-align: end; font-style: normal; }
        .fb2-poem { margin-block: 1em; }
        .fb2-stanza { margin-block: 0.65em; padding-inline-start: 1em; }
        .fb2-v { margin-block: 0.15em; text-indent: 0; }
        .fb2-cite { margin-block: 0.9em; margin-inline: 1.2em 0; padding-inline-start: 0.9em; border-inline-start: 2px solid currentColor; opacity: 0.88; }
        .fb2-empty-line { block-size: 1em; }
        .fb2-image { margin-block: 1em; text-align: center; }
        .fb2-image img { max-width: 100%; height: auto; }
        .fb2-inline-image { vertical-align: middle; max-width: 1.6em; height: auto; }
        .fb2-table { width: 100%; border-collapse: collapse; margin-block: 1em; }
        .fb2-table th, .fb2-table td { border: 1px solid currentColor; padding: 0.35em 0.5em; vertical-align: top; }
        .fb2-note-ref { text-decoration: none; }
        .fb2-footnote { font-size: 0.92em; }
        .fb2-annotation { font-style: italic; }
    """.trimIndent()
}
