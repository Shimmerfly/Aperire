package com.dollchestra.aperire.data.remote

import com.dollchestra.aperire.data.parser.epub.EpubCreatorExtractor
import com.dollchestra.aperire.data.parser.epub.EpubPublicationExtractor
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal data class OpenBdEnrichment(
    val description: String? = null,
    val coverUrl: String? = null,
    val publishDate: String? = null,
    val series: String? = null,
    val publisher: String? = null,
) {
    val isEmpty: Boolean
        get() = listOf(description, coverUrl, publishDate, series, publisher).all { it == null }
}

internal object BookMetadataResponseParsers {

    private const val BANGUMI_REFERER = "https://bgm.tv/"
    private const val MAX_SUBJECT_TAGS = 10

    private val NDL_LIFESPAN_REGEX = Regex(""",?\s*\d{3,4}-\d{0,4}\s*$""")
    private val CJK_REGEX = Regex("""[\u4e00-\u9fa5\u3040-\u30ff]""")
    private val NDC_CODE_REGEX = Regex("""^\d{3}(?:\.\d+)?$""")
    private val VOLUME_NUMBER_REGEX = Regex("""\d+(?:\.\d+)?""")
    private val YMD_PARTS_REGEX = Regex("""(\d{4})(?:-(\d{1,2})(?:-(\d{1,2}))?)?""")

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseNdlOpenSearchXml(xml: String): List<RemoteMetadataCandidate> {
        if (xml.isBlank()) return emptyList()
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        return doc.select("channel > item, item").mapIndexedNotNull { index, item ->
            parseNdlItem(item, index)
        }
    }

    fun parseOpenBdEnrichmentJson(jsonText: String): OpenBdEnrichment? {
        if (jsonText.isBlank()) return null
        val rootArray = runCatching { json.parseToJsonElement(jsonText).jsonArray }.getOrNull()
            ?: return null
        val entry = rootArray.firstOrNull() as? JsonObject ?: return null
        val summary = entry["summary"] as? JsonObject
        val onix = entry["onix"] as? JsonObject
        val textContents = ((onix?.get("CollateralDetail") as? JsonObject)
            ?.get("TextContent") as? JsonArray)
            .orEmpty()
            .mapNotNull { it as? JsonObject }

        val description = textContents
            .sortedBy { obj ->
                when (obj.stringOrNull("TextType")) {
                    "03" -> 0
                    "02" -> 1
                    "01" -> 2
                    else -> 3
                }
            }
            .firstNotNullOfOrNull { obj ->
                obj.stringOrNull("Text")?.let(EpubPublicationExtractor::cleanDescription)
            }

        val enrichment = OpenBdEnrichment(
            description = description,
            coverUrl = summary?.stringOrNull("cover")?.let(::normalizeHttpsUrl),
            publishDate = summary?.stringOrNull("pubdate")?.let(::normalizeCompactYmdDate),
            series = summary?.stringOrNull("series"),
            publisher = summary?.stringOrNull("publisher"),
        )
        return enrichment.takeUnless { it.isEmpty }
    }

    fun parseBangumiSearchJson(jsonText: String): List<RemoteMetadataCandidate> {
        if (jsonText.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(jsonText).jsonObject }.getOrNull()
            ?: return emptyList()
        val items = root["data"]?.jsonArray ?: return emptyList()
        return items.mapNotNull { element ->
            (element as? JsonObject)?.let(::parseBangumiSearchItem)
        }
    }

    fun parseBangumiSubjectDetailJson(jsonText: String): RemoteMetadataCandidate? {
        if (jsonText.isBlank()) return null
        val obj = runCatching { json.parseToJsonElement(jsonText).jsonObject }.getOrNull()
            ?: return null
        val subjectId = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val nameCn = obj.stringOrNull("name_cn")
        val nameOrig = obj.stringOrNull("name")
        val displayTitle = nameCn ?: nameOrig ?: return null
        val (thumb, full) = extractBangumiCovers(obj["images"] as? JsonObject)
        val fields = buildBangumiDetailFields(obj, subjectId, displayTitle, nameCn, nameOrig)

        val subtitleSummary = listOfNotNull(
            fields[BookMetadataField.Author],
            fields[BookMetadataField.Publisher],
            fields[BookMetadataField.PublishDate],
        ).joinToString(" · ").takeIf { it.isNotEmpty() }

        return RemoteMetadataCandidate(
            id = "bgm_$subjectId",
            source = MetadataSearchSource.Bangumi,
            displayTitle = displayTitle,
            subtitleSummary = subtitleSummary,
            thumbnailUrl = thumb,
            fullCoverUrl = full,
            coverReferer = BANGUMI_REFERER,
            fields = fields,
            needsDetailEnrichment = false,
        )
    }

    fun parseGoogleBooksVolumesJson(jsonText: String): List<RemoteMetadataCandidate> {
        if (jsonText.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(jsonText).jsonObject }.getOrNull()
            ?: return emptyList()
        val items = root["items"]?.jsonArray ?: return emptyList()
        return items.mapNotNull { element ->
            (element as? JsonObject)?.let(::parseGoogleBooksVolumeItem)
        }
    }

    private fun parseNdlItem(item: Element, index: Int): RemoteMetadataCandidate? {
        val rawTitle = item.firstChildText("dc:title") ?: item.firstChildText("title") ?: return null
        val title = rawTitle.trim().takeIf { it.isNotEmpty() } ?: return null
        val volumeText = item.firstChildText("dcndl:volume")
        val resolvedTitle = if (!volumeText.isNullOrBlank() && !title.contains(volumeText)) {
            "$title $volumeText"
        } else {
            title
        }
        val isbn = extractNdlIsbn(item)
        val fields = buildNdlFields(item, resolvedTitle, volumeText, isbn)
        val isbn13 = isbn?.takeIf { it.length == 13 }
        val ndlThumb = isbn13?.let { "https://ndlsearch.ndl.go.jp/thumbnail/$it.jpg" }
        val summary = listOfNotNull(
            fields[BookMetadataField.Author],
            fields[BookMetadataField.Publisher],
            fields[BookMetadataField.PublishDate],
            isbn,
        ).joinToString(" · ").takeIf { it.isNotEmpty() }

        return RemoteMetadataCandidate(
            id = "ndl_${isbn ?: index}_${resolvedTitle.hashCode()}",
            source = MetadataSearchSource.Ndl,
            displayTitle = resolvedTitle,
            subtitleSummary = summary,
            thumbnailUrl = ndlThumb,
            fullCoverUrl = ndlThumb,
            fields = fields,
            needsDetailEnrichment = isbn != null,
            enrichmentKey = isbn,
        )
    }

    private fun buildNdlFields(
        item: Element,
        resolvedTitle: String,
        volumeText: String?,
        isbn: String?,
    ): Map<BookMetadataField, String> {
        val rawCreators = item.allChildTexts("dc:creator").ifEmpty { item.allChildTexts("author") }
        val parsedCreators = extractNdlCreators(rawCreators)
        val subjects = item.allChildTexts("dc:subject")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !NDC_CODE_REGEX.matches(it) }
            .distinct()
            .take(MAX_SUBJECT_TAGS)
            .joinToString(", ")
            .takeIf { it.isNotEmpty() }

        return buildMap {
            put(BookMetadataField.Title, resolvedTitle)
            parsedCreators.author?.let { put(BookMetadataField.Author, it) }
            parsedCreators.illustrator?.let { put(BookMetadataField.Illustrator, it) }
            parsedCreators.translator?.let { put(BookMetadataField.Translator, it) }
            item.firstChildText("dcndl:seriesTitle")?.let { put(BookMetadataField.Series, it) }
            volumeText?.let(::extractSeriesPositionFromVolume)?.let { put(BookMetadataField.SeriesPosition, it) }
            item.firstChildText("dc:publisher")?.let { put(BookMetadataField.Publisher, it) }
            (item.firstChildText("dcterms:issued") ?: item.firstChildText("pubDate"))
                ?.let(::normalizeNdlDate)?.let { put(BookMetadataField.PublishDate, it) }
            isbn?.let { put(BookMetadataField.Isbn, it) }
            put(BookMetadataField.Language, item.firstChildText("dc:language")?.let(::mapIso639ToBcp47) ?: "ja")
            item.firstChildText("dc:extent")?.let { put(BookMetadataField.Extent, it) }
            subjects?.let { put(BookMetadataField.Subjects, it) }
            item.firstChildText("dcndl:titleTranscription")?.let { put(BookMetadataField.TitleSort, it) }
            item.firstChildText("dcndl:creatorTranscription")?.let { put(BookMetadataField.AuthorSort, it) }
            item.firstChildText("link")?.let(::normalizeHttpsUrl)?.let { put(BookMetadataField.SourceUrl, it) }
        }
    }

    private fun parseBangumiSearchItem(obj: JsonObject): RemoteMetadataCandidate? {
        val subjectId = obj["id"]?.jsonPrimitive?.intOrNull ?: return null
        val nameCn = obj.stringOrNull("name_cn")
        val nameOrig = obj.stringOrNull("name")
        val displayTitle = nameCn ?: nameOrig ?: return null
        val date = obj.stringOrNull("date")
        val (thumb, full) = extractBangumiCovers(obj["images"] as? JsonObject)
        val fields = buildMap {
            put(BookMetadataField.Title, displayTitle)
            if (nameCn != null && nameOrig != null && nameOrig != nameCn) {
                put(BookMetadataField.OriginalTitle, nameOrig)
            }
            date?.let { put(BookMetadataField.PublishDate, it) }
            obj.stringOrNull("summary")?.let { put(BookMetadataField.Description, it) }
            extractBangumiTags(obj)?.let { put(BookMetadataField.Subjects, it) }
            put(BookMetadataField.SourceUrl, "https://bgm.tv/subject/$subjectId")
        }
        val subtitleSummary = listOfNotNull(
            nameOrig?.takeIf { it != displayTitle },
            date,
        ).joinToString(" · ").takeIf { it.isNotEmpty() }

        return RemoteMetadataCandidate(
            id = "bgm_$subjectId",
            source = MetadataSearchSource.Bangumi,
            displayTitle = displayTitle,
            subtitleSummary = subtitleSummary,
            thumbnailUrl = thumb,
            fullCoverUrl = full,
            coverReferer = BANGUMI_REFERER,
            fields = fields,
            needsDetailEnrichment = true,
            enrichmentKey = subjectId.toString(),
        )
    }

    private fun buildBangumiDetailFields(
        obj: JsonObject,
        subjectId: Int,
        displayTitle: String,
        nameCn: String?,
        nameOrig: String?,
    ): Map<BookMetadataField, String> {
        val infobox = parseBangumiInfobox(obj["infobox"] as? JsonArray)
        return buildMap {
            put(BookMetadataField.Title, displayTitle)
            if (nameCn != null && nameOrig != null && nameOrig != nameCn) {
                put(BookMetadataField.OriginalTitle, nameOrig)
            }
            BookMetadataSanitizer.joinCreators(infobox.collectValues("作者", "原作", "著者"))
                ?.let { put(BookMetadataField.Author, it) }
            BookMetadataSanitizer.joinCreators(infobox.collectValues("插图", "插画", "作画", "绘制", "人物原案", "角色原案"))
                ?.let { put(BookMetadataField.Illustrator, it) }
            BookMetadataSanitizer.joinCreators(infobox.collectValues("译者", "翻译"))
                ?.let { put(BookMetadataField.Translator, it) }
            infobox.firstValue("出版社", "发售出版社")?.let { put(BookMetadataField.Publisher, it) }
            (infobox.firstValue("发售日", "出版日期") ?: obj.stringOrNull("date"))
                ?.let { put(BookMetadataField.PublishDate, it) }
            infobox.firstValue("ISBN")?.let(BookMetadataSanitizer::normalizeIsbn)
                ?.let { put(BookMetadataField.Isbn, it) }
            infobox.firstValue("页数", "话数")?.let { put(BookMetadataField.Extent, it) }
            infobox.firstValue("所属系列", "系列", "文库")?.let { put(BookMetadataField.Series, it) }
            obj.stringOrNull("summary")?.let { put(BookMetadataField.Description, it) }
            extractBangumiTags(obj)?.let { put(BookMetadataField.Subjects, it) }
            put(BookMetadataField.SourceUrl, "https://bgm.tv/subject/$subjectId")
        }
    }

    private fun parseGoogleBooksVolumeItem(itemObj: JsonObject): RemoteMetadataCandidate? {
        val volumeId = itemObj.stringOrNull("id") ?: return null
        val info = itemObj["volumeInfo"] as? JsonObject ?: return null
        val title = info.stringOrNull("title") ?: return null
        val fields = buildGoogleBooksFields(info, title)
        val (thumb, full) = extractGoogleBooksCovers(info["imageLinks"] as? JsonObject)
        val summary = listOfNotNull(
            fields[BookMetadataField.Author],
            fields[BookMetadataField.Publisher],
            fields[BookMetadataField.PublishDate],
            fields[BookMetadataField.Isbn],
        ).joinToString(" · ").takeIf { it.isNotEmpty() }

        return RemoteMetadataCandidate(
            id = "gbooks_$volumeId",
            source = MetadataSearchSource.GoogleBooks,
            displayTitle = title,
            subtitleSummary = summary,
            thumbnailUrl = thumb,
            fullCoverUrl = full,
            fields = fields,
            needsDetailEnrichment = false,
        )
    }

    private fun buildGoogleBooksFields(info: JsonObject, title: String): Map<BookMetadataField, String> {
        val authors = (info["authors"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()
        val categories = (info["categories"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }
            ?.distinct()
            ?.take(MAX_SUBJECT_TAGS)
            ?.joinToString(", ")
            ?.takeIf { it.isNotEmpty() }
        val infoLink = info.stringOrNull("canonicalVolumeLink")?.let(::normalizeHttpsUrl)
            ?: info.stringOrNull("infoLink")?.let(::normalizeHttpsUrl)

        return buildMap {
            put(BookMetadataField.Title, title)
            info.stringOrNull("subtitle")?.let { put(BookMetadataField.Subtitle, it) }
            BookMetadataSanitizer.joinCreators(authors)?.let { put(BookMetadataField.Author, it) }
            info.stringOrNull("publisher")?.let { put(BookMetadataField.Publisher, it) }
            info.stringOrNull("publishedDate")?.let { put(BookMetadataField.PublishDate, it) }
            info.stringOrNull("description")?.let(EpubPublicationExtractor::cleanDescription)
                ?.let { put(BookMetadataField.Description, it) }
            extractGoogleBooksIsbn(info["industryIdentifiers"] as? JsonArray)?.let { put(BookMetadataField.Isbn, it) }
            info.stringOrNull("language")?.let(BookMetadataSanitizer::normalizeLanguageTag)
                ?.let { put(BookMetadataField.Language, it) }
            info["pageCount"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
                ?.let { put(BookMetadataField.Extent, "${it}p") }
            categories?.let { put(BookMetadataField.Subjects, it) }
            infoLink?.let { put(BookMetadataField.SourceUrl, it) }
        }
    }

    private fun extractBangumiCovers(images: JsonObject?): Pair<String?, String?> {
        val thumb = images?.stringOrNull("common")?.let(::normalizeHttpsUrl)
            ?: images?.stringOrNull("medium")?.let(::normalizeHttpsUrl)
        val full = images?.stringOrNull("large")?.let(::normalizeHttpsUrl) ?: thumb
        return thumb to full
    }

    private fun extractGoogleBooksCovers(imageLinks: JsonObject?): Pair<String?, String?> {
        val thumb = (imageLinks?.stringOrNull("thumbnail") ?: imageLinks?.stringOrNull("smallThumbnail"))
            ?.let { normalizeGoogleBooksImageUrl(it, highRes = false) }
        val full = (imageLinks?.stringOrNull("extraLarge")
            ?: imageLinks?.stringOrNull("large")
            ?: imageLinks?.stringOrNull("medium")
            ?: imageLinks?.stringOrNull("thumbnail"))
            ?.let { normalizeGoogleBooksImageUrl(it, highRes = true) }
            ?: thumb
        return thumb to full
    }

    private fun extractNdlIsbn(item: Element): String? =
        item.children()
            .firstOrNull { child ->
                (child.tagName().equals("dc:identifier", ignoreCase = true) ||
                    child.tagName().endsWith(":identifier", ignoreCase = true)) &&
                    child.attr("xsi:type").contains("ISBN", ignoreCase = true)
            }
            ?.let { child ->
                BookMetadataSanitizer.compactIsbnDigits(child.text())
                    ?.takeIf { it.length == 10 || it.length == 13 }
            }

    private data class NdlParsedCreators(
        val author: String?,
        val illustrator: String?,
        val translator: String?,
    )

    private fun extractNdlCreators(rawCreators: List<String>): NdlParsedCreators {
        if (rawCreators.isEmpty()) return NdlParsedCreators(null, null, null)
        val syntheticDoc = Jsoup.parse("<metadata/>", "", Parser.xmlParser())
        val metadataEl = syntheticDoc.selectFirst("metadata")!!
        rawCreators.mapNotNull(::cleanNdlCreatorText).forEach { cleaned ->
            metadataEl.appendElement("dc:creator").text(cleaned)
        }
        val extracted = EpubCreatorExtractor.extractCreators(metadataEl)
        return NdlParsedCreators(
            author = extracted.author,
            illustrator = extracted.illustrator,
            translator = extracted.translator,
        )
    }

    private fun cleanNdlCreatorText(raw: String): String? {
        var text = NDL_LIFESPAN_REGEX.replace(raw.trim(), "").trim()
        if (text.isEmpty()) return null
        val commaParts = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (commaParts.size == 2 && commaParts.all { CJK_REGEX.containsMatchIn(it) }) {
            text = "${commaParts[0]}${commaParts[1]}"
        }
        return text.trim().takeIf { it.isNotEmpty() }
    }

    private fun extractSeriesPositionFromVolume(volumeRaw: String): String? {
        val halfWidth = buildString(volumeRaw.length) {
            for (ch in volumeRaw) {
                append(if (ch in '０'..'９') ('0' + (ch - '０')) else ch)
            }
        }
        val parsed = VOLUME_NUMBER_REGEX.find(halfWidth)?.value?.toFloatOrNull()?.takeIf { it >= 0f }
            ?: return null
        val intVal = parsed.toInt()
        return if (parsed == intVal.toFloat()) intVal.toString() else parsed.toString()
    }

    private fun normalizeNdlDate(raw: String): String? {
        val trimmed = raw.trim().replace('/', '-').replace('.', '-')
        if (trimmed.isEmpty()) return null
        val match = YMD_PARTS_REGEX.find(trimmed) ?: return trimmed
        val year = match.groupValues[1]
        val month = match.groupValues[2].takeIf { it.isNotEmpty() }?.padStart(2, '0')
        val day = match.groupValues[3].takeIf { it.isNotEmpty() }?.padStart(2, '0')
        return listOfNotNull(year, month, day).joinToString("-")
    }

    private fun normalizeCompactYmdDate(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        return when (digits.length) {
            8 -> "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}"
            6 -> "${digits.substring(0, 4)}-${digits.substring(4, 6)}"
            4 -> digits
            else -> normalizeNdlDate(raw)
        }
    }

    private fun mapIso639ToBcp47(raw: String): String {
        val lower = raw.trim().lowercase(Locale.ROOT)
        return ISO_639_MAP[lower] ?: BookMetadataSanitizer.normalizeLanguageTag(raw) ?: lower
    }

    private fun parseBangumiInfobox(array: JsonArray?): Map<String, List<String>> {
        if (array == null) return emptyMap()
        val result = LinkedHashMap<String, MutableList<String>>()
        array.mapNotNull { it as? JsonObject }.forEach { obj ->
            val key = obj.stringOrNull("key")
            val valueEl = obj["value"]
            if (key != null && valueEl != null) {
                val list = result.getOrPut(key) { ArrayList() }
                extractInfoboxValues(valueEl, list)
            }
        }
        return result
    }

    private fun extractInfoboxValues(valueEl: kotlinx.serialization.json.JsonElement, out: MutableList<String>) {
        when (valueEl) {
            is JsonPrimitive -> valueEl.content.trim().takeIf { it.isNotEmpty() }?.let(out::add)
            is JsonArray -> {
                valueEl.mapNotNull { entry ->
                    (entry as? JsonObject)?.stringOrNull("v")
                        ?: (entry as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
                }.forEach(out::add)
            }
            else -> Unit
        }
    }

    private fun Map<String, List<String>>.collectValues(vararg keys: String): List<String> = buildList {
        for (key in keys) {
            this@collectValues[key]?.forEach { raw -> addAll(BookMetadataSanitizer.splitCreators(raw)) }
        }
    }.distinct()

    private fun Map<String, List<String>>.firstValue(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key -> this[key]?.firstOrNull { it.isNotBlank() }?.trim() }

    private fun extractBangumiTags(obj: JsonObject): String? {
        val tagsArray = obj["tags"] as? JsonArray ?: return null
        return tagsArray.mapNotNull { (it as? JsonObject)?.stringOrNull("name") }
            .distinct()
            .take(MAX_SUBJECT_TAGS)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ")
    }

    private fun extractGoogleBooksIsbn(array: JsonArray?): String? {
        val entries = array?.mapNotNull { it as? JsonObject }.orEmpty()
        val isbn13 = entries.firstOrNull { it.stringOrNull("type").equals("ISBN_13", ignoreCase = true) }
            ?.stringOrNull("identifier")
        val isbn10 = entries.firstOrNull { it.stringOrNull("type").equals("ISBN_10", ignoreCase = true) }
            ?.stringOrNull("identifier")
        return (isbn13 ?: isbn10)?.let(BookMetadataSanitizer::compactIsbnDigits)
    }

    private fun normalizeGoogleBooksImageUrl(raw: String, highRes: Boolean): String? {
        val https = normalizeHttpsUrl(raw.replace("http://", "https://")) ?: return null
        val withoutCurl = https.replace("&edge=curl", "").replace("?edge=curl&", "?")
        return if (highRes) {
            withoutCurl.replace("zoom=1", "zoom=0").replace("zoom=5", "zoom=0")
        } else {
            withoutCurl
        }
    }

    private fun normalizeHttpsUrl(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://${trimmed.substring(7)}"
            else -> null
        }
    }

    private fun Element.firstChildText(tagName: String): String? =
        children().firstOrNull { it.tagName().equals(tagName, ignoreCase = true) }
            ?.text()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun Element.allChildTexts(tagName: String): List<String> =
        children()
            .filter { it.tagName().equals(tagName, ignoreCase = true) }
            .mapNotNull { it.text().trim().takeIf(String::isNotEmpty) }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content.trim().takeIf { it.isNotEmpty() }
    }

    private val ISO_639_MAP = mapOf(
        "jpn" to "ja",
        "chi" to "zh",
        "zho" to "zh",
        "eng" to "en",
        "kor" to "ko",
        "fre" to "fr",
        "fra" to "fr",
        "ger" to "de",
        "deu" to "de",
        "spa" to "es",
        "rus" to "ru",
    )
}
