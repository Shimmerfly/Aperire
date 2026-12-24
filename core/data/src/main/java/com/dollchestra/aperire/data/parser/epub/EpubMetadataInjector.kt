package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.CRC32
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

private const val MIMETYPE_ENTRY = "mimetype"
private const val MIMETYPE_VALUE = "application/epub+zip"
private const val CONTAINER_PATH = "META-INF/container.xml"
private const val SIGNATURES_PATH = "META-INF/signatures.xml"
private const val DC_NS = "http://purl.org/dc/elements/1.1/"
private const val OPF_NS = "http://www.idpf.org/2007/opf"
private const val XMLNS_NS = "http://www.w3.org/2000/xmlns/"
private const val INJECTED_COVER_FILENAME = "aperire-cover.jpg"
private const val INJECTED_COVER_ITEM_ID = "aperire-cover-img"
private const val COPY_BUFFER_BYTES = 64 * 1024

private val MODIFIED_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

private val TITLE_GROUP_FIELDS = setOf(
    BookMetadataField.Title,
    BookMetadataField.Subtitle,
    BookMetadataField.OriginalTitle,
    BookMetadataField.TitleSort,
)
private val CREATOR_GROUP_FIELDS = setOf(
    BookMetadataField.Author,
    BookMetadataField.Illustrator,
    BookMetadataField.Translator,
    BookMetadataField.ExtraCreators,
    BookMetadataField.AuthorSort,
)
private val SERIES_GROUP_FIELDS = setOf(
    BookMetadataField.Series,
    BookMetadataField.SeriesPosition,
)
private val MANAGED_CREATOR_ROLES = setOf(
    CreatorRole.AUTHOR,
    CreatorRole.ILLUSTRATOR,
    CreatorRole.TRANSLATOR,
)
private val TITLE_META_NAMES = setOf(
    "subtitle",
    "marcrel:sub",
    "original-title",
    "calibre:original_title",
    "calibre:title_sort",
    "title-sort",
)
private val TITLE_META_PROPS = setOf(
    "dcterms:alternative",
    "subtitle",
    "original-title",
    "title-sort",
)
private val CREATOR_META_NAMES = setOf(
    "calibre:illustrator",
    "calibre:author_sort",
    "calibre:author_link_map",
)
private val SERIES_META_NAMES = setOf(
    "calibre:series",
    "calibre:series_index",
    "series",
    "series-name",
    "series_name",
    "series_index",
    "series-index",
)

/**
 * EPUB 外科手术式元数据与封面注入器（仅在导出/分享边界执行，绝不修改原沙箱文件）。
 */
object EpubMetadataInjector {

    fun injectToFile(
        sourceEpubFile: File,
        outputFile: File,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
        coverJpegBytes: ByteArray? = null,
    ) {
        if (dirtyFields.isEmpty() && coverJpegBytes == null) {
            sourceEpubFile.copyTo(outputFile, overwrite = true)
            return
        }
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
        var succeeded = false
        try {
            repackageEpubArchive(sourceEpubFile, tempFile, book, dirtyFields, coverJpegBytes)
            if (outputFile.exists()) outputFile.delete()
            check(tempFile.renameTo(outputFile)) {
                "Failed to move injected EPUB to ${outputFile.absolutePath}"
            }
            succeeded = true
        } finally {
            if (!succeeded) tempFile.delete()
        }
    }

    internal fun patchOpfXml(
        rawOpfXml: String,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
        coverManifestHref: String? = null,
        modifiedTimestamp: Instant = Instant.now(),
    ): String {
        val doc = parseOpfDom(rawOpfXml)
        val packageEl = doc.documentElement
            ?: throw IOException("OPF XML has no root <package> element")
        val isEpub3 = packageEl.getAttribute("version").trim().startsWith("3")
        val uniqueIdRef = packageEl.getAttribute("unique-identifier").trim().ifEmpty { null }
        val metadataEl = packageEl.firstChildByLocalName("metadata")
            ?: throw IOException("OPF XML missing <metadata> element")

        val helper = createOpfDomHelper(doc, packageEl, metadataEl, isEpub3)
        patchCompositeFieldGroups(helper, book, dirtyFields)
        patchScalarFields(helper, book, dirtyFields, uniqueIdRef)
        if (coverManifestHref != null) {
            patchCover(doc, packageEl, helper, coverManifestHref)
        }
        if (isEpub3) {
            upsertDctermsModified(helper, MODIFIED_FORMATTER.format(modifiedTimestamp))
        }
        return serializeOpfDom(doc)
    }
}

private fun repackageEpubArchive(
    sourceEpubFile: File,
    tempFile: File,
    book: Book,
    dirtyFields: Set<BookMetadataField>,
    coverJpegBytes: ByteArray?,
) {
    CommonsZipFile.builder().setFile(sourceEpubFile).get().use { zipFile ->
        val opfEntryName = locateOpfEntryName(zipFile)
            ?: throw IOException("EPUB package document (.opf) not found")
        val opfEntry = zipFile.getEntry(opfEntryName)
            ?: throw IOException("OPF entry missing: $opfEntryName")
        val rawOpfXml = zipFile.getInputStream(opfEntry).use { it.readBytes().toString(Charsets.UTF_8) }

        val opfDir = if (opfEntryName.contains('/')) opfEntryName.substringBeforeLast('/') + "/" else ""
        val coverEntryName = coverJpegBytes?.let { "$opfDir$INJECTED_COVER_FILENAME" }
        val patchedOpfBytes = EpubMetadataInjector.patchOpfXml(
            rawOpfXml = rawOpfXml,
            book = book,
            dirtyFields = dirtyFields,
            coverManifestHref = coverJpegBytes?.let { INJECTED_COVER_FILENAME },
        ).toByteArray(Charsets.UTF_8)

        ZipArchiveOutputStream(FileOutputStream(tempFile)).use { zipOut ->
            writeStoredEntry(zipOut, MIMETYPE_ENTRY, MIMETYPE_VALUE.toByteArray(Charsets.US_ASCII))
            writeFilteredEntries(zipFile, zipOut, opfEntryName, patchedOpfBytes, coverEntryName)
            if (coverJpegBytes != null && coverEntryName != null) {
                writeDeflatedEntry(zipOut, coverEntryName, coverJpegBytes)
            }
        }
    }
}

private fun writeFilteredEntries(
    zipFile: CommonsZipFile,
    zipOut: ZipArchiveOutputStream,
    opfEntryName: String,
    patchedOpfBytes: ByteArray,
    coverEntryName: String?,
) {
    val entries = zipFile.entries
    while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        val name = entry.name
        val shouldSkip = name.equals(MIMETYPE_ENTRY, ignoreCase = true) ||
            name.equals(SIGNATURES_PATH, ignoreCase = true) ||
            (coverEntryName != null && name.equals(coverEntryName, ignoreCase = true))
        if (!shouldSkip) {
            if (name == opfEntryName) {
                writeDeflatedEntry(zipOut, opfEntryName, patchedOpfBytes)
            } else {
                copyEntryPreservingCompression(zipFile, entry, zipOut)
            }
        }
    }
}

private fun createOpfDomHelper(
    doc: Document,
    packageEl: Element,
    metadataEl: Element,
    isEpub3: Boolean,
): OpfDomHelper {
    val dcPrefix = resolveOrDeclareNamespacePrefix(
        packageEl = packageEl,
        metadataEl = metadataEl,
        namespaceUri = DC_NS,
        defaultPrefix = "dc",
        declareOnMetadata = true,
    )
    val opfPrefix = if (!isEpub3) {
        resolveOrDeclareNamespacePrefix(
            packageEl = packageEl,
            metadataEl = metadataEl,
            namespaceUri = OPF_NS,
            defaultPrefix = "opf",
            declareOnMetadata = true,
        )
    } else {
        findDeclaredPrefix(metadataEl, OPF_NS) ?: findDeclaredPrefix(packageEl, OPF_NS)
    }
    return OpfDomHelper(
        doc = doc,
        metadataEl = metadataEl,
        opfNs = metadataEl.namespaceURI ?: packageEl.namespaceURI ?: OPF_NS,
        dcPrefix = dcPrefix,
        opfPrefix = opfPrefix,
        isEpub3 = isEpub3,
    )
}

private fun patchCompositeFieldGroups(
    helper: OpfDomHelper,
    book: Book,
    dirtyFields: Set<BookMetadataField>,
) {
    if (dirtyFields.any { it in TITLE_GROUP_FIELDS }) {
        patchTitleGroup(helper, book)
    }
    if (dirtyFields.any { it in CREATOR_GROUP_FIELDS }) {
        patchCreatorGroup(helper, book)
    }
    if (dirtyFields.any { it in SERIES_GROUP_FIELDS }) {
        patchSeriesGroup(helper, book)
    }
}

private fun patchScalarFields(
    helper: OpfDomHelper,
    book: Book,
    dirtyFields: Set<BookMetadataField>,
    uniqueIdRef: String?,
) {
    if (BookMetadataField.Description in dirtyFields) patchSingleDcText(helper, "description", book.description)
    if (BookMetadataField.Publisher in dirtyFields) {
        helper.removeMetasWhere { el ->
            el.getAttribute("property").equals("dcterms:publisher", ignoreCase = true) ||
                el.getAttribute("name").equals("publisher", ignoreCase = true)
        }
        patchSingleDcText(helper, "publisher", book.publisher)
    }
    if (BookMetadataField.PublishDate in dirtyFields) patchPublishDate(helper, book.publishDate)
    if (BookMetadataField.Isbn in dirtyFields) patchIsbn(helper, book.isbn, uniqueIdRef)
    if (BookMetadataField.Language in dirtyFields) {
        book.language?.trim()?.takeIf { it.isNotEmpty() }?.let { patchLanguage(helper, it) }
    }
    if (BookMetadataField.Subjects in dirtyFields) patchSubjects(helper, book.subjects)
    if (BookMetadataField.Rights in dirtyFields) patchSingleDcText(helper, "rights", book.rights)
    if (BookMetadataField.PublicationType in dirtyFields) patchSingleDcText(helper, "type", book.publicationType)
    if (BookMetadataField.Extent in dirtyFields) patchSingleDcText(helper, "extent", book.extent)
    if (BookMetadataField.SourceUrl in dirtyFields) patchSourceUrl(helper, book.sourceUrl)
}

private fun patchTitleGroup(helper: OpfDomHelper, book: Book) {
    val oldTitles = helper.childrenByLocalName("title")
    val removedIds = oldTitles.mapNotNull { it.getAttribute("id").trim().ifEmpty { null } }.toSet()
    oldTitles.forEach(helper::removeNode)
    helper.removeRefiningMetas(removedIds)
    helper.removeMetasWhere { el ->
        val name = el.getAttribute("name").trim().lowercase(Locale.ROOT)
        val prop = el.getAttribute("property").trim().lowercase(Locale.ROOT)
        name in TITLE_META_NAMES || prop in TITLE_META_PROPS
    }

    val mainTitle = book.title.trim()
    val subtitle = book.subtitle?.trim()?.takeIf { it.isNotEmpty() }
    val originalTitle = book.originalTitle?.trim()?.takeIf { it.isNotEmpty() }
    val titleSort = book.titleSort?.trim()?.takeIf { it.isNotEmpty() }

    if (helper.isEpub3) {
        val mainId = helper.allocateId("aperire-title-main")
        helper.appendDcElement("title", mainTitle).setAttribute("id", mainId)
        helper.appendRefiningMeta(mainId, "title-type", "main")
        helper.appendRefiningMeta(mainId, "display-seq", "1")
        if (titleSort != null) {
            helper.appendRefiningMeta(mainId, "file-as", titleSort)
            helper.appendLegacyMeta("calibre:title_sort", titleSort)
        }
        var seq = 2
        if (subtitle != null) {
            val subId = helper.allocateId("aperire-title-sub")
            helper.appendDcElement("title", subtitle).setAttribute("id", subId)
            helper.appendRefiningMeta(subId, "title-type", "subtitle")
            helper.appendRefiningMeta(subId, "display-seq", (seq++).toString())
        }
        if (originalTitle != null) {
            val altId = helper.allocateId("aperire-title-alt")
            helper.appendDcElement("title", originalTitle).setAttribute("id", altId)
            helper.appendRefiningMeta(altId, "title-type", "alternative")
            helper.appendRefiningMeta(altId, "display-seq", seq.toString())
        }
    } else {
        val mainEl = helper.appendDcElement("title", mainTitle)
        if (titleSort != null) {
            helper.setOpfAttr(mainEl, "file-as", titleSort)
            helper.appendLegacyMeta("calibre:title_sort", titleSort)
        }
        subtitle?.let { helper.appendLegacyMeta("subtitle", it) }
        originalTitle?.let { helper.appendLegacyMeta("calibre:original_title", it) }
    }
}

private fun patchCreatorGroup(helper: OpfDomHelper, book: Book) {
    val refiningMap = helper.buildRefiningRoleMap()
    val removedIds = HashSet<String>()

    // 仅移除归属于 author/illustrator/translator 及此前由本引擎写入的扩展贡献者节点，保留原书未托管角色
    removeManagedCreators(helper, "creator", CreatorRole.AUTHOR, refiningMap, removedIds)
    removeManagedCreators(helper, "contributor", CreatorRole.OTHER_NON_AUTHOR, refiningMap, removedIds)
    for (el in helper.childrenByLocalName("contributor")) {
        val id = el.getAttribute("id").trim()
        if (id.startsWith("aperire-extra-")) {
            removedIds.add(id)
            helper.removeNode(el)
        }
    }
    helper.removeRefiningMetas(removedIds)
    helper.removeMetasWhere { el ->
        val name = el.getAttribute("name").trim().lowercase(Locale.ROOT)
        val prop = el.getAttribute("property").trim().lowercase(Locale.ROOT)
        name in CREATOR_META_NAMES || prop == "dcterms:creator"
    }

    val authorSort = book.authorSort?.trim()?.takeIf { it.isNotEmpty() }
    var seq = 1
    fun emitCreators(names: List<String>, marcRole: String, fileAs: String?) {
        names.forEachIndexed { idx, name ->
            val el = helper.appendDcElement("creator", name)
            val effectiveFileAs = if (idx == 0) fileAs else null
            if (helper.isEpub3) {
                val id = helper.allocateId("aperire-$marcRole-${idx + 1}")
                el.setAttribute("id", id)
                helper.appendRefiningMeta(id, "role", marcRole, scheme = "marc:relators")
                helper.appendRefiningMeta(id, "display-seq", (seq++).toString())
                effectiveFileAs?.let { helper.appendRefiningMeta(id, "file-as", it) }
            } else {
                helper.setOpfAttr(el, "role", marcRole)
                effectiveFileAs?.let { helper.setOpfAttr(el, "file-as", it) }
            }
        }
    }

    emitCreators(BookMetadataSanitizer.splitCreators(book.author), "aut", authorSort)
    emitCreators(BookMetadataSanitizer.splitCreators(book.illustrator), "ill", null)
    emitCreators(BookMetadataSanitizer.splitCreators(book.translator), "trl", null)
    BookMetadataSanitizer.normalizeExtraCreators(book.extraCreators).forEachIndexed { idx, extra ->
        val el = helper.appendDcElement("contributor", extra.name)
        val marcRole = extra.role.marcRelator
        if (helper.isEpub3) {
            val id = helper.allocateId("aperire-extra-$marcRole-${idx + 1}")
            el.setAttribute("id", id)
            helper.appendRefiningMeta(id, "role", marcRole, scheme = "marc:relators")
            helper.appendRefiningMeta(id, "display-seq", (seq++).toString())
        } else {
            helper.setOpfAttr(el, "role", marcRole)
        }
    }
    authorSort?.let { helper.appendLegacyMeta("calibre:author_sort", it) }
}

private fun removeManagedCreators(
    helper: OpfDomHelper,
    localName: String,
    defaultRole: CreatorRole,
    refiningMap: Map<String, String>,
    removedIds: MutableSet<String>,
) {
    for (el in helper.childrenByLocalName(localName)) {
        val role = resolveDomCreatorRole(el, defaultRole = defaultRole, refiningMap = refiningMap)
        if (role in MANAGED_CREATOR_ROLES) {
            el.getAttribute("id").trim().takeIf { it.isNotEmpty() }?.let(removedIds::add)
            helper.removeNode(el)
        }
    }
}

private fun patchSeriesGroup(helper: OpfDomHelper, book: Book) {
    val refiningMap = helper.buildRefiningPropertyMap()
    val removedCollectionIds = HashSet<String>()

    for (meta in helper.childrenByLocalName("meta")) {
        val prop = meta.getAttribute("property").trim().lowercase(Locale.ROOT)
        val name = meta.getAttribute("name").trim().lowercase(Locale.ROOT)
        if (prop == "belongs-to-collection") {
            val id = meta.getAttribute("id").trim()
            val type = id.takeIf { it.isNotEmpty() }?.let { refiningMap[it]?.get("collection-type") }?.lowercase(Locale.ROOT)
            if (type == null || type == "series") {
                if (id.isNotEmpty()) removedCollectionIds.add(id)
                helper.removeNode(meta)
            }
        } else if (name in SERIES_META_NAMES || prop in SERIES_META_NAMES) {
            helper.removeNode(meta)
        }
    }
    helper.removeRefiningMetas(removedCollectionIds)

    val series = book.series?.trim()?.takeIf { it.isNotEmpty() } ?: return
    val positionText = book.seriesPosition?.let(BookMetadataDraft::formatSeriesPosition)

    if (helper.isEpub3) {
        val collectionId = helper.allocateId("aperire-series")
        helper.appendPropertyMeta("belongs-to-collection", series).setAttribute("id", collectionId)
        helper.appendRefiningMeta(collectionId, "collection-type", "series")
        positionText?.let { helper.appendRefiningMeta(collectionId, "group-position", it) }
    }
    helper.appendLegacyMeta("calibre:series", series)
    positionText?.let { helper.appendLegacyMeta("calibre:series_index", it) }
}

private fun patchSingleDcText(helper: OpfDomHelper, localName: String, value: String?) {
    val existing = helper.childrenByLocalName(localName)
    val removedIds = existing.mapNotNull { it.getAttribute("id").trim().ifEmpty { null } }.toSet()
    existing.forEach(helper::removeNode)
    helper.removeRefiningMetas(removedIds)
    value?.trim()?.takeIf { it.isNotEmpty() }?.let { helper.appendDcElement(localName, it) }
}

private fun patchPublishDate(helper: OpfDomHelper, publishDate: String?) {
    val targetDates = helper.childrenByLocalName("date").filter { el ->
        val ev = el.attrByLocalName("event").lowercase(Locale.ROOT)
        ev.isEmpty() || ev == "publication" || ev == "original-publication"
    }
    val removedIds = targetDates.mapNotNull { it.getAttribute("id").trim().ifEmpty { null } }.toSet()
    targetDates.forEach(helper::removeNode)
    helper.removeRefiningMetas(removedIds)
    helper.removeMetasWhere { el ->
        val prop = el.getAttribute("property").trim().lowercase(Locale.ROOT)
        prop == "dcterms:issued" || prop == "dcterms:date"
    }

    val cleaned = publishDate?.trim()?.takeIf { it.isNotEmpty() } ?: return
    val el = helper.appendDcElement("date", cleaned)
    if (!helper.isEpub3) {
        helper.setOpfAttr(el, "event", "publication")
    }
}

private fun patchIsbn(helper: OpfDomHelper, isbn: String?, uniqueIdRef: String?) {
    val removedIds = HashSet<String>()
    for (el in helper.childrenByLocalName("identifier")) {
        val id = el.getAttribute("id").trim()
        val isPrimaryUnique = uniqueIdRef != null && id.equals(uniqueIdRef, ignoreCase = true)
        val isIsbnNode = !isPrimaryUnique && (
            id.equals("isbn", ignoreCase = true) ||
                el.attrByLocalName("scheme").equals("isbn", ignoreCase = true) ||
                el.textContent.orEmpty().contains("isbn", ignoreCase = true)
            )
        if (isIsbnNode) {
            if (id.isNotEmpty()) removedIds.add(id)
            helper.removeNode(el)
        }
    }
    helper.removeRefiningMetas(removedIds)
    helper.removeMetasWhere { el ->
        val name = el.getAttribute("name").trim().lowercase(Locale.ROOT)
        val prop = el.getAttribute("property").trim().lowercase(Locale.ROOT)
        name == "isbn" || prop == "bibo:isbn" || prop == "isbn"
    }

    val cleaned = BookMetadataSanitizer.normalizeIsbn(isbn) ?: return
    val idEl = helper.appendDcElement("identifier", "urn:isbn:$cleaned")
    val newId = helper.allocateId("aperire-isbn")
    idEl.setAttribute("id", newId)
    if (helper.isEpub3) {
        helper.appendRefiningMeta(newId, "identifier-type", "15", scheme = "onix:codelist5")
    } else {
        helper.setOpfAttr(idEl, "scheme", "ISBN")
    }
}

private fun patchLanguage(helper: OpfDomHelper, language: String) {
    val languages = helper.childrenByLocalName("language")
    if (languages.isNotEmpty()) {
        languages.first().textContent = language
    } else {
        helper.appendDcElement("language", language)
    }
}

private fun patchSubjects(helper: OpfDomHelper, subjects: String?) {
    val existing = helper.childrenByLocalName("subject")
    val removedIds = existing.mapNotNull { it.getAttribute("id").trim().ifEmpty { null } }.toSet()
    existing.forEach(helper::removeNode)
    helper.removeRefiningMetas(removedIds)
    BookMetadataSanitizer.splitSubjects(subjects).forEach { tag ->
        helper.appendDcElement("subject", tag)
    }
}

private fun patchSourceUrl(helper: OpfDomHelper, sourceUrl: String?) {
    helper.childrenByLocalName("link")
        .filter { it.getAttribute("rel").equals("related", ignoreCase = true) }
        .forEach(helper::removeNode)
    val oldSources = helper.childrenByLocalName("source")
    val removedIds = oldSources.mapNotNull { it.getAttribute("id").trim().ifEmpty { null } }.toSet()
    oldSources.forEach(helper::removeNode)
    helper.removeRefiningMetas(removedIds)

    val urls = BookMetadataSanitizer.splitSourceUrls(sourceUrl)
    if (urls.isEmpty()) return
    for (url in urls) {
        if (helper.isEpub3) {
            val linkEl = helper.doc.createElementNS(helper.opfNs, "link")
            linkEl.setAttribute("rel", "related")
            linkEl.setAttribute("href", url)
            helper.metadataEl.appendChild(linkEl)
        } else {
            helper.appendDcElement("source", url)
        }
    }
}

private fun patchCover(
    doc: Document,
    packageEl: Element,
    helper: OpfDomHelper,
    coverManifestHref: String,
) {
    val manifestEl = packageEl.firstChildByLocalName("manifest") ?: return
    for (item in manifestEl.childElementsByLocalName("item")) {
        if (item.getAttribute("href").equals(coverManifestHref, ignoreCase = true)) {
            manifestEl.removeChild(item)
        } else {
            stripCoverImageProperty(item)
        }
    }

    val coverId = helper.allocateId(INJECTED_COVER_ITEM_ID)
    val coverItem = doc.createElementNS(helper.opfNs, "item").apply {
        setAttribute("id", coverId)
        setAttribute("href", coverManifestHref)
        setAttribute("media-type", "image/jpeg")
        if (helper.isEpub3) {
            setAttribute("properties", "cover-image")
        }
    }
    manifestEl.appendChild(coverItem)
    helper.removeMetasWhere { el -> el.getAttribute("name").equals("cover", ignoreCase = true) }
    helper.appendLegacyMeta("cover", coverId)
}

private fun stripCoverImageProperty(item: Element) {
    val props = item.getAttribute("properties").trim()
    if (props.isEmpty()) return
    val filtered = props.split(Regex("\\s+")).filterNot { it == "cover-image" }
    if (filtered.isEmpty()) {
        item.removeAttribute("properties")
    } else {
        item.setAttribute("properties", filtered.joinToString(" "))
    }
}

private fun upsertDctermsModified(helper: OpfDomHelper, isoTimestamp: String) {
    val existing = helper.childrenByLocalName("meta").filter {
        it.getAttribute("property").trim().equals("dcterms:modified", ignoreCase = true) &&
            it.getAttribute("refines").isBlank()
    }
    if (existing.isNotEmpty()) {
        existing.first().textContent = isoTimestamp
        existing.drop(1).forEach(helper::removeNode)
    } else {
        helper.appendPropertyMeta("dcterms:modified", isoTimestamp)
    }
}

private class OpfDomHelper(
    val doc: Document,
    val metadataEl: Element,
    val opfNs: String,
    val dcPrefix: String,
    val opfPrefix: String?,
    val isEpub3: Boolean,
) {
    private val usedIds = collectAllDocumentIds(doc)

    fun allocateId(base: String): String {
        if (usedIds.add(base)) return base
        var suffix = 2
        while (true) {
            val candidate = "$base-$suffix"
            if (usedIds.add(candidate)) return candidate
            suffix++
        }
    }

    fun childrenByLocalName(localName: String): List<Element> =
        metadataEl.childElementsByLocalName(localName)

    fun removeNode(node: Node) {
        node.parentNode?.removeChild(node)
    }

    fun removeRefiningMetas(targetIds: Set<String>) {
        if (targetIds.isEmpty()) return
        for (meta in childrenByLocalName("meta")) {
            val refines = meta.getAttribute("refines").trim().removePrefix("#")
            if (refines in targetIds) removeNode(meta)
        }
    }

    fun removeMetasWhere(predicate: (Element) -> Boolean) {
        childrenByLocalName("meta").filter(predicate).forEach(::removeNode)
    }

    fun appendDcElement(localName: String, text: String): Element {
        val qualified = if (dcPrefix.isNotEmpty()) "$dcPrefix:$localName" else localName
        return doc.createElementNS(DC_NS, qualified).also {
            it.textContent = text
            metadataEl.appendChild(it)
        }
    }

    fun appendPropertyMeta(property: String, text: String): Element =
        doc.createElementNS(opfNs, "meta").also {
            it.setAttribute("property", property)
            it.textContent = text
            metadataEl.appendChild(it)
        }

    fun appendRefiningMeta(targetId: String, property: String, text: String, scheme: String? = null): Element =
        doc.createElementNS(opfNs, "meta").also {
            it.setAttribute("refines", "#$targetId")
            it.setAttribute("property", property)
            if (scheme != null) it.setAttribute("scheme", scheme)
            it.textContent = text
            metadataEl.appendChild(it)
        }

    fun appendLegacyMeta(name: String, content: String): Element =
        doc.createElementNS(opfNs, "meta").also {
            it.setAttribute("name", name)
            it.setAttribute("content", content)
            metadataEl.appendChild(it)
        }

    fun setOpfAttr(el: Element, localName: String, value: String) {
        val prefix = opfPrefix ?: "opf"
        el.setAttributeNS(OPF_NS, "$prefix:$localName", value)
    }

    fun buildRefiningPropertyMap(): Map<String, Map<String, String>> {
        val map = HashMap<String, MutableMap<String, String>>()
        for (meta in childrenByLocalName("meta")) {
            val refines = meta.getAttribute("refines").trim().removePrefix("#")
            val prop = meta.getAttribute("property").trim().lowercase(Locale.ROOT)
            if (refines.isNotEmpty() && prop.isNotEmpty()) {
                map.getOrPut(refines) { HashMap() }[prop] = meta.textContent.orEmpty().trim()
            }
        }
        return map
    }

    fun buildRefiningRoleMap(): Map<String, String> {
        val roles = HashMap<String, String>()
        for (meta in childrenByLocalName("meta")) {
            val refines = meta.getAttribute("refines").trim().removePrefix("#")
            val prop = meta.getAttribute("property").trim().lowercase(Locale.ROOT)
            if (refines.isNotEmpty() && prop == "role") {
                roles[refines] = meta.textContent.orEmpty().trim()
            }
        }
        return roles
    }
}

private fun resolveDomCreatorRole(
    el: Element,
    defaultRole: CreatorRole,
    refiningMap: Map<String, String>,
): CreatorRole {
    val id = el.getAttribute("id").trim()
    val refinedRole = id.takeIf { it.isNotEmpty() }?.let(refiningMap::get)
    val attrRole = el.attrByLocalName("role").ifEmpty { null }
    return (refinedRole ?: attrRole)?.let(EpubCreatorExtractor::mapRoleKeyword) ?: defaultRole
}

private fun parseOpfDom(rawXml: String): Document {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        trySetFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        trySetFeature("http://xml.org/sax/features/external-general-entities", false)
        trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val cleanXml = rawXml.removePrefix("\uFEFF")
    return factory.newDocumentBuilder().parse(ByteArrayInputStream(cleanXml.toByteArray(Charsets.UTF_8)))
}

private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
    try {
        setFeature(name, value)
    } catch (_: javax.xml.parsers.ParserConfigurationException) {
    }
}

private fun serializeOpfDom(doc: Document): String {
    val transformer = TransformerFactory.newInstance().newTransformer().apply {
        setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        setOutputProperty(OutputKeys.METHOD, "xml")
        setOutputProperty(OutputKeys.INDENT, "yes")
        try {
            setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
        } catch (_: IllegalArgumentException) {
        }
    }
    val writer = StringWriter()
    transformer.transform(DOMSource(doc), StreamResult(writer))
    return writer.toString()
}

private fun resolveOrDeclareNamespacePrefix(
    packageEl: Element,
    metadataEl: Element,
    namespaceUri: String,
    defaultPrefix: String,
    declareOnMetadata: Boolean,
): String {
    val existing = findDeclaredPrefix(metadataEl, namespaceUri)
        ?: findDeclaredPrefix(packageEl, namespaceUri)
    if (existing != null) return existing
    val target = if (declareOnMetadata) metadataEl else packageEl
    target.setAttributeNS(XMLNS_NS, "xmlns:$defaultPrefix", namespaceUri)
    return defaultPrefix
}

private fun findDeclaredPrefix(el: Element, namespaceUri: String): String? {
    val attrs = el.attributes ?: return null
    for (i in 0 until attrs.length) {
        val attr = attrs.item(i) ?: continue
        if (attr.nodeName.startsWith("xmlns:") && attr.nodeValue == namespaceUri) {
            return attr.nodeName.substringAfter("xmlns:")
        }
    }
    return null
}

private fun collectAllDocumentIds(doc: Document): MutableSet<String> {
    val ids = HashSet<String>()
    val all = doc.getElementsByTagName("*")
    for (i in 0 until all.length) {
        val el = all.item(i) as? Element ?: continue
        el.getAttribute("id").trim().takeIf { it.isNotEmpty() }?.let(ids::add)
    }
    return ids
}

private fun Element.firstChildByLocalName(localName: String): Element? =
    childElementsByLocalName(localName).firstOrNull()

private fun Element.childElementsByLocalName(localName: String): List<Element> {
    val result = ArrayList<Element>()
    var child = firstChild
    while (child != null) {
        if (child is Element) {
            val name = child.localName ?: child.tagName.substringAfterLast(':')
            if (name.equals(localName, ignoreCase = true)) result.add(child)
        }
        child = child.nextSibling
    }
    return result
}

private fun Element.attrByLocalName(localName: String): String {
    val attrs = attributes ?: return ""
    for (i in 0 until attrs.length) {
        val attr = attrs.item(i) ?: continue
        val name = attr.localName ?: attr.nodeName.substringAfterLast(':')
        if (name.equals(localName, ignoreCase = true) && !attr.nodeValue.isNullOrEmpty()) {
            return attr.nodeValue.trim()
        }
    }
    return ""
}

private fun locateOpfEntryName(zipFile: CommonsZipFile): String? {
    val containerEntry = zipFile.getEntry(CONTAINER_PATH)
        ?: findEntryIgnoreCase(zipFile, CONTAINER_PATH)
    if (containerEntry != null) {
        val containerXml = zipFile.getInputStream(containerEntry).use { it.readBytes().toString(Charsets.UTF_8) }
        val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
        val rootfiles = doc.select("*|rootfiles > *|rootfile[full-path], *|rootfile[full-path]")
            .sortedByDescending {
                it.attr("media-type").equals("application/oebps-package+xml", ignoreCase = true)
            }
        for (rf in rootfiles) {
            val rawPath = rf.attr("full-path").trim()
            if (rawPath.isNotEmpty()) {
                val normalized = ReaderPathMath.normalizePath(
                    ReaderPathMath.safeDecodeUrl(rawPath.replace('\\', '/').removePrefix("/"))
                )
                val resolved = zipFile.getEntry(normalized) ?: findEntryIgnoreCase(zipFile, normalized)
                if (resolved != null) return resolved.name
            }
        }
    }
    val entries = zipFile.entries
    while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        if (entry.name.endsWith(".opf", ignoreCase = true)) return entry.name
    }
    return null
}

private fun findEntryIgnoreCase(zipFile: CommonsZipFile, target: String): ZipArchiveEntry? {
    val entries = zipFile.entries
    while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        if (entry.name.equals(target, ignoreCase = true)) return entry
    }
    return null
}

private fun writeStoredEntry(zipOut: ZipArchiveOutputStream, name: String, bytes: ByteArray) {
    val crc = CRC32().apply { update(bytes) }.value
    val entry = ZipArchiveEntry(name).apply {
        method = ZipArchiveEntry.STORED
        size = bytes.size.toLong()
        compressedSize = bytes.size.toLong()
        this.crc = crc
    }
    zipOut.putArchiveEntry(entry)
    zipOut.write(bytes)
    zipOut.closeArchiveEntry()
}

private fun writeDeflatedEntry(zipOut: ZipArchiveOutputStream, name: String, bytes: ByteArray) {
    zipOut.putArchiveEntry(ZipArchiveEntry(name).apply { method = ZipArchiveEntry.DEFLATED })
    zipOut.write(bytes)
    zipOut.closeArchiveEntry()
}

private fun copyEntryPreservingCompression(
    zipFile: CommonsZipFile,
    entry: ZipArchiveEntry,
    zipOut: ZipArchiveOutputStream,
) {
    if (entry.isDirectory) {
        zipOut.putArchiveEntry(ZipArchiveEntry(entry.name))
        zipOut.closeArchiveEntry()
        return
    }
    val canRawCopy = entry.size >= 0L && entry.compressedSize >= 0L && entry.crc >= 0L
    if (canRawCopy) {
        zipFile.getRawInputStream(entry).use { rawStream ->
            zipOut.addRawArchiveEntry(ZipArchiveEntry(entry), rawStream)
        }
    } else {
        zipOut.putArchiveEntry(ZipArchiveEntry(entry.name).apply { method = ZipArchiveEntry.DEFLATED })
        zipFile.getInputStream(entry).use { input -> input.copyTo(zipOut, COPY_BUFFER_BYTES) }
        zipOut.closeArchiveEntry()
    }
}
