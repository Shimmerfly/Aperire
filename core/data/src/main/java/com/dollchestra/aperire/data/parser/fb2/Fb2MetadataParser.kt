package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import java.util.Locale

internal object Fb2MetadataParser {

    fun parse(document: Fb2Document, fallbackTitle: String): Fb2Metadata {
        val description = document.description
        val titleInfo = description?.firstChild("title-info")
        val publishInfo = description?.firstChild("publish-info")

        val rawTitle = titleInfo?.firstChild("book-title")?.text()?.let(::normalizeText).orEmpty()
        val author = extractAuthors(titleInfo)
        val descriptionText = titleInfo?.firstChild("annotation")?.let(::extractAnnotation)
        val sequenceNode = titleInfo?.childNodesBy("sequence")?.firstOrNull()
        val series = sequenceNode?.attr("name")?.let(::normalizeText)?.takeIf { it.isNotEmpty() }
        val seriesPosition = sequenceNode?.attr("number")?.trim()?.toFloatOrNull()?.takeIf { it >= 0f }
        val genres = titleInfo?.childNodesBy("genre").orEmpty()
            .mapNotNull { normalizeText(it.text()).takeIf(String::isNotEmpty) }
            .distinct()
        val language = titleInfo?.firstChild("lang")?.text()?.let(::normalizeLanguage)
        val publisher = publishInfo?.firstChild("publisher")?.text()?.let(::normalizeText)?.takeIf { it.isNotEmpty() }
        val publishDate = publishInfo?.firstChild("year")?.text()?.let(::normalizeText)?.takeIf { it.isNotEmpty() }
        val isbn = publishInfo?.firstChild("isbn")?.text()?.let(::normalizeIsbn)?.takeIf { it.isNotEmpty() }

        return Fb2Metadata(
            title = rawTitle,
            author = author,
            description = descriptionText,
            series = series,
            seriesPosition = seriesPosition,
            publisher = publisher,
            publishDate = publishDate,
            isbn = isbn,
            language = language,
            subjects = genres.takeIf { it.isNotEmpty() }?.joinToString(", "),
            rights = null
        )
    }

    private fun extractAuthors(titleInfo: Fb2Node?): String? {
        val authors = titleInfo?.childNodesBy("author").orEmpty()
        if (authors.isEmpty()) return null
        val names = authors.mapNotNull { author ->
            val parts = listOf("first-name", "middle-name", "last-name")
                .mapNotNull { part ->
                    author.firstChild(part)?.text()?.let(::normalizeText)?.takeIf { it.isNotEmpty() }
                }
            val full = parts.joinToString(if (parts.any(::containsCjk)) "" else " ").trim()
            full.ifEmpty { author.firstChild("nickname")?.text()?.let(::normalizeText)?.takeIf { it.isNotEmpty() } }
        }.distinct()
        return names.joinToString(", ").ifEmpty { null }
    }

    private fun containsCjk(text: String): Boolean =
        text.any { ch ->
            ch in '一'..'鿿' || ch in '぀'..'ヿ' || ch in '가'..'힯'
        }

    private fun extractAnnotation(node: Fb2Node): String? {
        val paragraphs = ArrayList<String>()
        fun collect(current: Fb2Node) {
            for (child in current.childNodes()) {
                when (child) {
                    is PullText -> {
                        val text = normalizeText(child.value)
                        if (text.isNotEmpty()) paragraphs.add(text)
                    }
                    is Fb2Node -> {
                        if (child.tagName == "p" || child.tagName == "subtitle" || child.tagName == "empty-line") {
                            val text = normalizeText(child.text())
                            if (text.isNotEmpty()) paragraphs.add(text)
                        } else {
                            collect(child)
                        }
                    }
                }
            }
        }
        collect(node)
        if (paragraphs.isEmpty()) {
            return normalizeText(node.text()).takeIf { it.isNotEmpty() }
        }
        return paragraphs.joinToString("\n")
    }

    private fun normalizeLanguage(raw: String): String? {
        val cleaned = normalizeText(raw).replace('_', '-')
        if (cleaned.isEmpty()) return null
        return cleaned.split('-').firstOrNull()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
    }

    private fun normalizeIsbn(raw: String): String {
        return raw.trim()
            .replace("ISBN", "", ignoreCase = true)
            .replace(Regex("""[^0-9Xx]"""), "")
    }

    private fun normalizeText(raw: String): String {
        val unescaped = if (raw.contains('&')) {
            org.jsoup.parser.Parser.unescapeEntities(raw, false)
        } else raw
        return unescaped.replace(WHITESPACE_REGEX, " ").trim()
    }

    private val WHITESPACE_REGEX = Regex("""\s+""")
}
