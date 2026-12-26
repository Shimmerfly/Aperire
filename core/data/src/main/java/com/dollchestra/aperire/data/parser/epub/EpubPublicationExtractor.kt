package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import java.util.UUID
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal data class ExtractedTitles(
    val mainTitle: String,
    val subtitle: String? = null,
    val originalTitle: String? = null,
    val fileAsTitle: String? = null
)

internal data class ExtractedSeries(
    val name: String?,
    val position: Float?
)

internal object EpubPublicationExtractor {

    private const val SUBJECT_JOIN_SEPARATOR = ", "

    private val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
    private val IDENTIFIER_PREFIXES = arrayOf("urn:uuid:", "urn:isbn:", "uuid:", "isbn:", "urn:")
    private val SANITIZE_IDENTIFIER_REGEX = Regex("""[^a-zA-Z0-9_\-.]""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val SIGNED_FLOAT_REGEX = Regex("""-?\d+(?:\.\d+)?\b""")
    private val SUBJECT_DELIMITER_REGEX = Regex("""[,;、]+""")
    private val EXCESS_NEWLINE_REGEX = Regex("""\n{3,}""")

    private val ORIGINAL_TITLE_TYPES = setOf("expanded", "alternative", "original", "alt", "collection", "edition", "short")
    private val MAIN_TITLE_IDS = setOf("title-main", "main-title", "title_main", "main_title")
    private val SUBTITLE_IDS = setOf("title-sub", "subtitle", "sub-title", "title_sub", "sub_title")
    private val ORIGINAL_TITLE_IDS = setOf("title-orig", "original-title", "title_orig", "original_title", "title-alt", "alt-title")
    private val PREFERRED_DATE_EVENTS = arrayOf("publication", "original-publication", "creation")

    fun extractTitles(
        titles: List<Element>,
        metas: List<Element>,
        refiningMetas: Map<String, Map<String, String>>,
        fallbackTitle: String
    ): ExtractedTitles {
        var mainTitleCandidate: Pair<String, Int>? = null
        var subtitleCandidate: String? = null
        var originalTitleCandidate: String? = null
        var fileAsTitleCandidate: String? = null
        val unrefinedTitles = ArrayList<Pair<String, Int>>(titles.size)

        titles.forEachIndexed { index, el ->
            val id = el.attr("id").trim()
            val idLower = id.lowercase()
            val clean = cleanText(el.text()) ?: return@forEachIndexed
            val refines = if (id.isNotEmpty()) refiningMetas[id] else null
            val titleType = refines?.get("title-type")?.lowercase()
            val displaySeq = refines?.get("display-seq")?.toIntOrNull() ?: (index + 1)
            val fileAs = refines?.get("file-as") ?: el.attrByLocalName("file-as").trim().ifEmpty { null }

            when {
                titleType == "main" -> {
                    val current = mainTitleCandidate
                    if (current == null || displaySeq < current.second) {
                        mainTitleCandidate = clean to displaySeq
                        if (fileAs != null) fileAsTitleCandidate = fileAs
                    }
                }
                titleType == "subtitle" -> if (subtitleCandidate == null) subtitleCandidate = clean
                titleType in ORIGINAL_TITLE_TYPES -> if (originalTitleCandidate == null) originalTitleCandidate = clean
                idLower in MAIN_TITLE_IDS -> if (mainTitleCandidate == null) {
                    mainTitleCandidate = clean to 0
                    if (fileAs != null) fileAsTitleCandidate = fileAs
                }
                idLower in SUBTITLE_IDS -> if (subtitleCandidate == null) subtitleCandidate = clean
                idLower in ORIGINAL_TITLE_IDS -> if (originalTitleCandidate == null) originalTitleCandidate = clean
                else -> {
                    unrefinedTitles.add(clean to displaySeq)
                    if (fileAsTitleCandidate == null && fileAs != null) fileAsTitleCandidate = fileAs
                }
            }
        }

        if (subtitleCandidate == null) {
            subtitleCandidate = findCleanMetaValue(metas, "subtitle", "marcrel:sub")
        }
        if (originalTitleCandidate == null) {
            originalTitleCandidate = findCleanMetaValue(metas, "dcterms:alternative", "original-title", "calibre:original_title")
        }
        if (fileAsTitleCandidate == null) {
            fileAsTitleCandidate = findCleanMetaValue(metas, "calibre:title_sort", "title-sort", preferContentAttr = true)
        }

        val resolvedMainTitle = mainTitleCandidate?.first
            ?: unrefinedTitles.minByOrNull { it.second }?.first
            ?: titles.firstOrNull()?.text()?.let(::cleanText)
            ?: fallbackTitle

        return ExtractedTitles(
            mainTitle = resolvedMainTitle,
            subtitle = subtitleCandidate,
            originalTitle = originalTitleCandidate,
            fileAsTitle = fileAsTitleCandidate
        )
    }

    fun extractSeries(
        metas: List<Element>,
        refiningMetas: Map<String, Map<String, String>>
    ): ExtractedSeries {
        val collectionEls = metas.filter { it.attr("property").equals("belongs-to-collection", ignoreCase = true) }
        val seriesEl = collectionEls.firstOrNull { el ->
            val id = el.attr("id").trim()
            val type = if (id.isNotEmpty()) refiningMetas[id]?.get("collection-type")?.lowercase() else null
            type == null || type == "series"
        } ?: collectionEls.firstOrNull()

        if (seriesEl != null) {
            val seriesName = cleanText(seriesEl.text().ifEmpty { seriesEl.attr("content") })
            if (seriesName != null) {
                val id = seriesEl.attr("id").trim()
                val posStr = if (id.isNotEmpty()) refiningMetas[id]?.get("group-position") else null
                return ExtractedSeries(seriesName, parseSeriesPosition(posStr))
            }
        }

        val calSeries = findCleanMetaValue(metas, "calibre:series", preferContentAttr = true)
        if (calSeries != null) {
            val calPos = findRawMetaValue(metas, "calibre:series_index", preferContentAttr = true)
            return ExtractedSeries(calSeries, parseSeriesPosition(calPos))
        }

        val sigilSeries = findCleanMetaValue(metas, "series", "series-name", "series_name", preferContentAttr = true)
        if (sigilSeries != null) {
            val sigilPos = findRawMetaValue(metas, "series_index", "series-index", preferContentAttr = true)
            return ExtractedSeries(sigilSeries, parseSeriesPosition(sigilPos))
        }

        return ExtractedSeries(null, null)
    }

    fun parseSeriesPosition(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        trimmed.toFloatOrNull()?.let { return if (it >= 0f) it else null }
        return SIGNED_FLOAT_REGEX.find(trimmed)?.value?.toFloatOrNull()?.takeIf { it >= 0f }
    }

    fun extractBookUuid(doc: Document): String {
        val uniqueIdRef = doc.selectFirst("*|package")?.attr("unique-identifier")?.trim()
        val identifierEls = doc.select("*|metadata > *|identifier, *|identifier")
        return extractBookUuid(uniqueIdRef, identifierEls)
    }

    fun extractBookUuid(uniqueIdRef: String?, identifierEls: List<Element>): String {
        var candidate: String? = null
        if (!uniqueIdRef.isNullOrEmpty()) {
            candidate = identifierEls.firstOrNull { it.attr("id").equals(uniqueIdRef, ignoreCase = true) }
                ?.text()?.trim()?.ifEmpty { null }
        }
        if (candidate.isNullOrEmpty()) {
            val allIds = identifierEls.map { it.text().trim() }.filter { it.isNotEmpty() }
            candidate = allIds.firstOrNull { UUID_REGEX.containsMatchIn(it) }
                ?: allIds.firstOrNull { it.contains("isbn", ignoreCase = true) }
                ?: allIds.firstOrNull()
        }
        candidate?.let { UUID_REGEX.find(it)?.value }?.let { return it.lowercase() }
        return (sanitizeIdentifier(candidate) ?: UUID.randomUUID().toString()).lowercase()
    }

    fun extractIsbn(identifiers: List<Element>, metas: List<Element>): String? {
        val direct = identifiers.firstOrNull {
            it.attr("id").equals("isbn", ignoreCase = true) ||
                it.attrByLocalName("scheme").equals("isbn", ignoreCase = true)
        }?.text()?.let(::cleanText)
        if (!direct.isNullOrEmpty()) return sanitizeIdentifier(direct)

        for (idEl in identifiers) {
            val text = idEl.text().trim()
            if (text.contains("isbn", ignoreCase = true)) return sanitizeIdentifier(text)
        }
        return findCleanMetaValue(metas, "bibo:isbn", "isbn")?.let(::sanitizeIdentifier)
    }

    fun sanitizeIdentifier(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var clean = raw.trim()
        for (p in IDENTIFIER_PREFIXES) {
            if (clean.startsWith(p, ignoreCase = true)) {
                clean = clean.substring(p.length).trim()
            }
        }
        return clean.replace(SANITIZE_IDENTIFIER_REGEX, "").ifEmpty { null }
    }

    fun extractPublishDate(metadataEl: Element?, metas: List<Element>): String? =
        extractPublishDateFromList(metadataEl?.select("*|date").orEmpty(), metas)

    internal fun extractPublishDateFromList(dateEls: List<Element>, metas: List<Element>): String? {
        for (event in PREFERRED_DATE_EVENTS) {
            val matched = dateEls.firstOrNull {
                it.attrByLocalName("event").trim().equals(event, ignoreCase = true)
            }?.text()?.let(::cleanText)
            if (matched != null) return matched
        }
        val dateWithoutEvent = dateEls.firstOrNull { el ->
            val ev = el.attrByLocalName("event").trim()
            ev.isEmpty() || (!ev.equals("modification", ignoreCase = true) && !ev.equals("update", ignoreCase = true))
        }?.text()?.let(::cleanText)
        if (dateWithoutEvent != null) return dateWithoutEvent

        findCleanMetaValue(metas, "dcterms:issued", "dcterms:date", "dcterms:created")?.let { return it }
        return dateEls.firstOrNull()?.text()?.let(::cleanText)
    }

    fun extractPublisher(metadataEl: Element?, metas: List<Element>): String? {
        metadataEl?.selectFirst("*|publisher")?.text()?.let(::cleanText)?.let { return it }
        return findCleanMetaValue(metas, "dcterms:publisher", "publisher")
    }

    fun extractLanguage(raw: String?): String? =
        cleanText(raw)?.let(BookMetadataSanitizer::normalizeLanguageTag)

    fun extractSubjectList(subjectEls: List<Element>): List<String> {
        if (subjectEls.isEmpty()) return emptyList()
        val tags = LinkedHashSet<String>()
        for (el in subjectEls) {
            val text = cleanText(el.text()) ?: continue
            for (part in text.split(SUBJECT_DELIMITER_REGEX)) {
                cleanText(part)?.let(tags::add)
            }
        }
        return tags.toList()
    }

    fun extractSubjects(subjectEls: List<Element>): String? {
        val tags = extractSubjectList(subjectEls)
        return tags.joinToString(SUBJECT_JOIN_SEPARATOR).ifEmpty { null }
    }

    fun extractDescription(metadataEl: Element?): String? {
        val descEl = metadataEl?.selectFirst("*|description") ?: return null
        return cleanDescription(if (descEl.children().isEmpty()) descEl.text() else descEl.html())
    }

    fun cleanDescription(rawHtml: String?): String? {
        if (rawHtml.isNullOrBlank()) return null
        var text = rawHtml.trim()
        if (text.contains("&lt;") || text.contains("&gt;")) {
            text = Parser.unescapeEntities(text, false)
        }
        if (!text.contains('<') && !text.contains('&')) {
            return text
        }

        val doc = Jsoup.parseBodyFragment(text)
        doc.outputSettings().prettyPrint(false)
        doc.select("script, style").remove()
        doc.select("br").after("\\n")
        doc.select("p, div, li, tr, h1, h2, h3, h4, h5, h6, blockquote").prepend("\\n")

        val docText = doc.text().replace("\\n", "\n")
        val fullyUnescaped = Parser.unescapeEntities(docText, false)
        val normalized = fullyUnescaped.lines()
            .joinToString("\n") { it.trim() }
            .replace(EXCESS_NEWLINE_REGEX, "\n\n")
            .trim()
        return normalized.ifEmpty { null }
    }

    fun cleanText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val unescaped = if (raw.contains('&')) Parser.unescapeEntities(raw, false) else raw
        val stripped = if (unescaped.contains('<') && unescaped.contains('>')) {
            Jsoup.parseBodyFragment(unescaped).text()
        } else {
            unescaped
        }
        return stripped.replace(WHITESPACE_REGEX, " ").trim().ifEmpty { null }
    }

    fun extractPageProgressionDirection(metas: List<Element>, spineEl: Element?): String? =
        spineEl?.attr("page-progression-direction")?.trim()?.lowercase()?.ifEmpty { null }
            ?: findRawMetaValue(metas, "page-progression-direction", preferContentAttr = true)?.trim()?.lowercase()?.ifEmpty { null }

    fun extractPrimaryWritingMode(metas: List<Element>): String? =
        findRawMetaValue(metas, "primary-writing-mode", preferContentAttr = true)?.trim()?.lowercase()?.ifEmpty { null }

    private fun findRawMetaValue(
        metas: List<Element>,
        vararg keys: String,
        preferContentAttr: Boolean = false
    ): String? {
        val el = metas.firstOrNull { meta ->
            val prop = meta.attr("property")
            val name = meta.attr("name")
            keys.any { k -> prop.equals(k, ignoreCase = true) || name.equals(k, ignoreCase = true) }
        } ?: return null
        return if (preferContentAttr) {
            el.attr("content").ifEmpty { el.text() }
        } else {
            el.text().ifEmpty { el.attr("content") }
        }
    }

    private fun findCleanMetaValue(
        metas: List<Element>,
        vararg keys: String,
        preferContentAttr: Boolean = false
    ): String? = cleanText(findRawMetaValue(metas, *keys, preferContentAttr = preferContentAttr))
}
