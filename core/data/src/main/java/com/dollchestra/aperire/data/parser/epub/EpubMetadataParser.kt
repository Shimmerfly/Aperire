package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

internal fun Element.localTagName(): String {
    val name = tagName()
    val colon = name.lastIndexOf(':')
    return if (colon >= 0) name.substring(colon + 1) else name
}

internal fun Element.attrByLocalName(localName: String): String {
    val direct = attr(localName)
    if (direct.isNotEmpty()) return direct
    val suffix = ":$localName"
    return attributes().firstOrNull { attr ->
        attr.value.isNotEmpty() && (
            attr.key.equals(localName, ignoreCase = true) ||
                attr.key.endsWith(suffix, ignoreCase = true)
            )
    }?.value.orEmpty()
}

internal data class EpubManifestItem(
    val id: String,
    val href: String,
    val fullPath: String,
    val mediaType: String,
    val properties: String
)

internal data class EpubPackageInfo(
    val title: String,
    val author: String?,
    val authors: List<String> = emptyList(),
    val description: String?,
    val series: String?,
    val seriesPosition: Float?,
    val bookUuid: String,
    val coverPath: String?,
    val opfDir: String,
    val manifest: Map<String, EpubManifestItem>,
    val spine: List<String>,
    val originalTitle: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val illustrators: List<String> = emptyList(),
    val translator: String? = null,
    val translators: List<String> = emptyList(),
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val subjectList: List<String> = emptyList(),
    val rights: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
    val fileAsTitle: String? = null,
    val fileAsAuthor: String? = null,
    val spineTocId: String? = null
)

internal object EpubMetadataParser {

    private const val DEFAULT_CONTAINER_PATH = "META-INF/container.xml"

    private class MetadataBuckets {
        val titles = ArrayList<Element>()
        val metas = ArrayList<Element>()
        val creators = ArrayList<Element>()
        val contributors = ArrayList<Element>()
        val identifiers = ArrayList<Element>()
        val dates = ArrayList<Element>()
        val subjects = ArrayList<Element>()
        var descriptionEl: Element? = null
        var publisherEl: Element? = null
        var extentEl: Element? = null
        var typeEl: Element? = null
        var languageEl: Element? = null
        var rightsEl: Element? = null
        var sourceEl: Element? = null
        var relatedLinkHref: String? = null

        fun addElement(el: Element) {
            when (val tag = el.localTagName().lowercase()) {
                "title" -> titles.add(el)
                "meta" -> metas.add(el)
                "creator" -> creators.add(el)
                "contributor" -> contributors.add(el)
                "identifier" -> identifiers.add(el)
                "date" -> dates.add(el)
                "subject" -> subjects.add(el)
                else -> recordScalarElement(tag, el)
            }
        }

        private fun recordScalarElement(tag: String, el: Element) {
            when (tag) {
                "description" -> if (descriptionEl == null) descriptionEl = el
                "publisher" -> if (publisherEl == null) publisherEl = el
                "extent" -> if (extentEl == null) extentEl = el
                "type" -> if (typeEl == null) typeEl = el
                "language" -> if (languageEl == null) languageEl = el
                "rights" -> if (rightsEl == null) rightsEl = el
                "source" -> if (sourceEl == null) sourceEl = el
                "link" -> if (relatedLinkHref == null && el.attr("rel").equals("related", ignoreCase = true)) {
                    relatedLinkHref = el.attr("href").trim().ifEmpty { null }
                }
            }
        }
    }

    private fun collectMetadataBuckets(metadataEl: Element?): MetadataBuckets {
        val buckets = MetadataBuckets()
        metadataEl?.allElements?.forEach { el ->
            if (el !== metadataEl) buckets.addElement(el)
        }
        return buckets
    }

    fun parsePackage(archive: EpubArchive, fallbackTitle: String): EpubPackageInfo {
        if (archive.hasUnsupportedDrm()) {
            throw BookDrmProtectedException(fallbackTitle)
        }
        val opfPath = locateOpfPathOrNull(archive)
            ?: error("Invalid EPUB: package document (.opf) not found")
        val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
        val doc = Jsoup.parse(archive.readTextLenient(opfPath), "", Parser.xmlParser())

        val packageEl = doc.selectFirst("*|package")
        val uniqueIdRef = packageEl?.attr("unique-identifier")?.trim()
        val metadataEl = packageEl?.children()?.firstOrNull { it.localTagName().equals("metadata", ignoreCase = true) }
            ?: doc.selectFirst("*|metadata")
        val buckets = collectMetadataBuckets(metadataEl)

        val rawUniqueId = resolveRawUniqueId(uniqueIdRef, buckets.identifiers)
        archive.setPublicationUniqueIdentifier(rawUniqueId)

        val refiningMetas = EpubCreatorExtractor.extractRefiningMetas(buckets.metas)
        val titlesResult = EpubPublicationExtractor.extractTitles(
            buckets.titles, buckets.metas, refiningMetas, fallbackTitle
        )
        val creatorsResult = EpubCreatorExtractor.extractCreators(
            buckets.creators, buckets.contributors, buckets.metas, refiningMetas
        )
        val description = buckets.descriptionEl?.let { el ->
            EpubPublicationExtractor.cleanDescription(if (el.children().isEmpty()) el.text() else el.html())
        }
        val seriesResult = EpubPublicationExtractor.extractSeries(buckets.metas, refiningMetas)
        val publisher = buckets.publisherEl?.text()?.let(EpubPublicationExtractor::cleanText)
            ?: EpubPublicationExtractor.extractPublisher(null, buckets.metas)
        val publishDate = EpubPublicationExtractor.extractPublishDateFromList(buckets.dates, buckets.metas)
        val sourceUrl = buckets.relatedLinkHref
            ?: doc.selectFirst("*|link[rel=related][href]")?.attr("href")?.trim()?.ifEmpty { null }
            ?: buckets.sourceEl?.text()?.let(EpubPublicationExtractor::cleanText)

        val manifest = EpubCoverSniffer.parseManifest(doc, opfDir)
        val spineEl = packageEl?.children()?.firstOrNull { it.localTagName().equals("spine", ignoreCase = true) }
            ?: doc.selectFirst("*|spine")
        val spineResult = extractSpine(spineEl, manifest)

        val subjectList = EpubPublicationExtractor.extractSubjectList(buckets.subjects)
        return EpubPackageInfo(
            title = titlesResult.mainTitle,
            author = creatorsResult.author,
            authors = creatorsResult.authors,
            description = description,
            series = seriesResult.name,
            seriesPosition = seriesResult.position,
            bookUuid = EpubPublicationExtractor.extractBookUuid(uniqueIdRef, buckets.identifiers),
            coverPath = EpubCoverSniffer.findCoverPath(doc, manifest, archive, opfDir, buckets.metas),
            opfDir = opfDir,
            manifest = manifest,
            spine = spineResult.spinePaths,
            originalTitle = titlesResult.originalTitle,
            subtitle = titlesResult.subtitle,
            illustrator = creatorsResult.illustrator,
            illustrators = creatorsResult.illustrators,
            translator = creatorsResult.translator,
            translators = creatorsResult.translators,
            publisher = publisher,
            publishDate = publishDate,
            extent = buckets.extentEl?.text()?.let(EpubPublicationExtractor::cleanText),
            publicationType = buckets.typeEl?.text()?.let(EpubPublicationExtractor::cleanText),
            sourceUrl = sourceUrl,
            isbn = EpubPublicationExtractor.extractIsbn(buckets.identifiers, buckets.metas),
            language = EpubPublicationExtractor.extractLanguage(buckets.languageEl?.text()),
            subjects = subjectList.joinToString(", ").ifEmpty { null },
            subjectList = subjectList,
            rights = buckets.rightsEl?.text()?.let(EpubPublicationExtractor::cleanText),
            pageProgressionDirection = spineResult.pageProgressionDirection
                ?: EpubPublicationExtractor.extractPageProgressionDirection(buckets.metas, spineEl),
            primaryWritingMode = EpubPublicationExtractor.extractPrimaryWritingMode(buckets.metas),
            fileAsTitle = titlesResult.fileAsTitle,
            fileAsAuthor = creatorsResult.fileAsAuthor,
            spineTocId = spineResult.tocId
        )
    }

    private fun resolveRawUniqueId(uniqueIdRef: String?, identifiers: List<Element>): String? {
        val matched = if (!uniqueIdRef.isNullOrEmpty()) {
            identifiers.firstOrNull { it.attr("id").equals(uniqueIdRef, ignoreCase = true) }?.text()?.trim()
        } else null
        return matched ?: identifiers.firstOrNull()?.text()?.trim()
    }

    fun extractBookUuid(doc: Document): String = EpubPublicationExtractor.extractBookUuid(doc)

    fun findCoverPath(archive: EpubArchive): String? = EpubCoverSniffer.findCoverPath(archive)

    internal fun locateOpfPathOrNull(archive: EpubArchive): String? {
        val containerXml = archive.readTextOrNull(DEFAULT_CONTAINER_PATH)
            ?: archive.findFirstEntry { it.equals(DEFAULT_CONTAINER_PATH, ignoreCase = true) }
                ?.let { archive.readTextOrNull(it) }

        if (containerXml != null) {
            val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val rootfiles = doc.select("*|rootfiles > *|rootfile[full-path], *|rootfile[full-path]")
            val orderedCandidates = rootfiles.sortedByDescending {
                it.attr("media-type").equals("application/oebps-package+xml", ignoreCase = true)
            }
            for (rf in orderedCandidates) {
                val rawFullPath = rf.attr("full-path").trim()
                if (rawFullPath.isEmpty()) continue
                val cleaned = ReaderPathMath.safeDecodeUrl(rawFullPath.replace('\\', '/').removePrefix("/"))
                val resolved = archive.resolveEntryPath(ReaderPathMath.normalizePath(cleaned))
                if (resolved != null) return resolved
            }
        }
        return archive.findFirstEntry { it.endsWith(".opf", ignoreCase = true) }
    }

    private data class SpineExtractResult(
        val spinePaths: List<String>,
        val pageProgressionDirection: String?,
        val tocId: String?
    )

    private fun extractSpine(spineEl: Element?, manifest: Map<String, EpubManifestItem>): SpineExtractResult {
        val direction = spineEl?.attr("page-progression-direction")?.trim()?.lowercase()?.ifEmpty { null }
        val tocId = spineEl?.attr("toc")?.trim()?.ifEmpty { null }

        val manifestIgnoreCase by lazy(LazyThreadSafetyMode.NONE) {
            manifest.entries.associateBy({ it.key.lowercase() }, { it.value })
        }

        val spinePaths = ArrayList<String>()
        if (spineEl != null) {
            for (child in spineEl.children()) {
                if (!child.localTagName().equals("itemref", ignoreCase = true)) continue
                val idref = child.attr("idref").trim()
                val item = manifest[idref] ?: manifestIgnoreCase[idref.lowercase()]
                if (item != null) {
                    spinePaths.add(item.fullPath)
                }
            }
        }
        return SpineExtractResult(spinePaths, direction, tocId)
    }
}
