package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataDraft
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.StringWriter
import java.nio.charset.Charset
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * FB2 / FB2.ZIP 增量元数据注入器（仅在导出/分享边界执行，绝不改动书库源文件）。
 *
 * - 自动识别裸 `.fb2` 与 `.fb2.zip`，ZIP 容器内其余条目直拷不动；
 * - 仅针对 [dirtyFields] 修补 `<description>/<title-info>` 与 `<publish-info>`，
 *   严格按 FB2 2.0 XSD 顺序放置元素，完整保留 `<body>` 与 `<binary>`；
 * - 兼容 `windows-1251` 等历史编码读取，写出时统一为 UTF-8 以无损承载中日韩及多语种编辑值。
 */
object Fb2MetadataInjector {

    private const val FB2_DEFAULT_NS = "http://www.gribuser.ru/xml/fictionbook/2.0"
    private const val COPY_BUFFER_BYTES = 64 * 1024

    // FB2 2.0 XSD <title-info> 标准元素顺序
    private val TITLE_INFO_ORDER = listOf(
        "genre",
        "author",
        "book-title",
        "annotation",
        "keywords",
        "date",
        "coverpage",
        "lang",
        "src-lang",
        "translator",
        "sequence",
    )

    // FB2 2.0 XSD <publish-info> 标准元素顺序
    private val PUBLISH_INFO_ORDER = listOf(
        "book-name",
        "publisher",
        "city",
        "year",
        "isbn",
        "sequence",
    )

    private val CJK_REGEX = Regex("""[\u4e00-\u9fff\u3040-\u30ff\uac00-\ud7af]""")

    fun injectToFile(
        sourceFile: File,
        outputFile: File,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        if (dirtyFields.isEmpty()) {
            sourceFile.copyTo(outputFile, overwrite = true)
            return
        }
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
        var succeeded = false
        try {
            if (isZipFile(sourceFile)) {
                injectIntoZip(sourceFile, tempFile, book, dirtyFields)
            } else {
                val rawBytes = sourceFile.readBytes()
                val patchedBytes = patchFb2Bytes(rawBytes, book, dirtyFields)
                FileOutputStream(tempFile).use { out ->
                    out.write(patchedBytes)
                    out.flush()
                }
            }
            if (outputFile.exists()) {
                outputFile.delete()
            }
            check(tempFile.renameTo(outputFile)) {
                "Failed to move injected FB2 to ${outputFile.absolutePath}"
            }
            succeeded = true
        } finally {
            if (!succeeded) {
                tempFile.delete()
            }
        }
    }

    internal fun patchFb2Bytes(
        rawBytes: ByteArray,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ): ByteArray {
        val detectedCharset = Fb2XmlReader.resolveCharset(rawBytes)
        val doc = parseFb2Dom(rawBytes, detectedCharset)
        val root = doc.documentElement
            ?: throw IOException("Invalid FB2 XML: missing root element")
        val fb2Ns = root.namespaceURI ?: FB2_DEFAULT_NS

        val descriptionEl = root.firstChildByLocalName("description")
            ?: createElement(doc, fb2Ns, "description").also { desc ->
                root.insertBefore(desc, root.firstChild)
            }
        val titleInfoEl = descriptionEl.firstChildByLocalName("title-info")
            ?: createElement(doc, fb2Ns, "title-info").also { ti ->
                descriptionEl.insertBefore(ti, descriptionEl.firstChild)
            }

        patchTitleInfoCore(doc, fb2Ns, titleInfoEl, book, dirtyFields)
        patchTitleInfoExtra(doc, fb2Ns, titleInfoEl, book, dirtyFields)
        patchPublishInfo(doc, fb2Ns, descriptionEl, book, dirtyFields)

        return serializeFb2DomUtf8(doc)
    }

    private fun patchTitleInfoCore(
        doc: Document,
        fb2Ns: String,
        titleInfoEl: Element,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        if (BookMetadataField.Subjects in dirtyFields) {
            replaceAllChildren(titleInfoEl, "genre")
            for (genre in BookMetadataSanitizer.splitSubjects(book.subjects)) {
                val el = createElement(doc, fb2Ns, "genre").apply { textContent = genre }
                insertInOrder(titleInfoEl, el, "genre", TITLE_INFO_ORDER)
            }
        }
        if (BookMetadataField.Author in dirtyFields) {
            replaceAllChildren(titleInfoEl, "author")
            for (authorName in BookMetadataSanitizer.splitCreators(book.author)) {
                insertInOrder(titleInfoEl, buildAuthorElement(doc, fb2Ns, authorName), "author", TITLE_INFO_ORDER)
            }
        }
        if (BookMetadataField.Title in dirtyFields) {
            replaceAllChildren(titleInfoEl, "book-title")
            val titleEl = createElement(doc, fb2Ns, "book-title").apply { textContent = book.title.trim() }
            insertInOrder(titleInfoEl, titleEl, "book-title", TITLE_INFO_ORDER)
        }
    }

    private fun patchTitleInfoExtra(
        doc: Document,
        fb2Ns: String,
        titleInfoEl: Element,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        if (BookMetadataField.Description in dirtyFields) {
            replaceAllChildren(titleInfoEl, "annotation")
            book.description?.trim()?.takeIf { it.isNotEmpty() }?.let { descText ->
                val annotationEl = createElement(doc, fb2Ns, "annotation")
                descText.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { paragraph ->
                    annotationEl.appendChild(createElement(doc, fb2Ns, "p").apply { textContent = paragraph })
                }
                insertInOrder(titleInfoEl, annotationEl, "annotation", TITLE_INFO_ORDER)
            }
        }
        if (BookMetadataField.Language in dirtyFields) {
            book.language?.trim()?.takeIf { it.isNotEmpty() }?.let { lang ->
                replaceAllChildren(titleInfoEl, "lang")
                val langEl = createElement(doc, fb2Ns, "lang").apply { textContent = lang }
                insertInOrder(titleInfoEl, langEl, "lang", TITLE_INFO_ORDER)
            }
        }
        if (BookMetadataField.Series in dirtyFields || BookMetadataField.SeriesPosition in dirtyFields) {
            replaceAllChildren(titleInfoEl, "sequence")
            book.series?.trim()?.takeIf { it.isNotEmpty() }?.let { seriesName ->
                val seqEl = createElement(doc, fb2Ns, "sequence").apply {
                    setAttribute("name", seriesName)
                    book.seriesPosition?.let { setAttribute("number", BookMetadataDraft.formatSeriesPosition(it)) }
                }
                insertInOrder(titleInfoEl, seqEl, "sequence", TITLE_INFO_ORDER)
            }
        }
    }

    private fun patchPublishInfo(
        doc: Document,
        fb2Ns: String,
        descriptionEl: Element,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        val touchesPublishInfo = BookMetadataField.Publisher in dirtyFields ||
            BookMetadataField.PublishDate in dirtyFields ||
            BookMetadataField.Isbn in dirtyFields
        if (!touchesPublishInfo) return

        val publishInfoEl = descriptionEl.firstChildByLocalName("publish-info")
            ?: createElement(doc, fb2Ns, "publish-info").also { descriptionEl.appendChild(it) }

        if (BookMetadataField.Publisher in dirtyFields) {
            replaceAllChildren(publishInfoEl, "publisher")
            book.publisher?.trim()?.takeIf { it.isNotEmpty() }?.let { pub ->
                val el = createElement(doc, fb2Ns, "publisher").apply { textContent = pub }
                insertInOrder(publishInfoEl, el, "publisher", PUBLISH_INFO_ORDER)
            }
        }
        if (BookMetadataField.PublishDate in dirtyFields) {
            replaceAllChildren(publishInfoEl, "year")
            book.publishDate?.trim()?.takeIf { it.isNotEmpty() }?.let { year ->
                val el = createElement(doc, fb2Ns, "year").apply { textContent = year }
                insertInOrder(publishInfoEl, el, "year", PUBLISH_INFO_ORDER)
            }
        }
        if (BookMetadataField.Isbn in dirtyFields) {
            replaceAllChildren(publishInfoEl, "isbn")
            BookMetadataSanitizer.normalizeIsbn(book.isbn)?.let { isbn ->
                val el = createElement(doc, fb2Ns, "isbn").apply { textContent = isbn }
                insertInOrder(publishInfoEl, el, "isbn", PUBLISH_INFO_ORDER)
            }
        }
    }

    private fun injectIntoZip(
        sourceZipFile: File,
        tempOutFile: File,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        CommonsZipFile.builder().setFile(sourceZipFile).get().use { zipFile ->
            val targetEntryName = locatePrimaryFb2EntryName(zipFile)
                ?: throw IOException("No FB2 entry found inside archive")

            ZipArchiveOutputStream(FileOutputStream(tempOutFile)).use { zipOut ->
                writeZipEntries(zipFile, zipOut, targetEntryName, book, dirtyFields)
            }
        }
    }

    private fun writeZipEntries(
        zipFile: CommonsZipFile,
        zipOut: ZipArchiveOutputStream,
        targetEntryName: String,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        val entries = zipFile.entries
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.name == targetEntryName) {
                val rawBytes = zipFile.getInputStream(entry).use { it.readBytes() }
                val patchedBytes = patchFb2Bytes(rawBytes, book, dirtyFields)
                zipOut.putArchiveEntry(ZipArchiveEntry(entry.name).apply { method = ZipArchiveEntry.DEFLATED })
                zipOut.write(patchedBytes)
                zipOut.closeArchiveEntry()
            } else {
                copyCompanionZipEntry(zipFile, entry, zipOut)
            }
        }
    }

    private fun copyCompanionZipEntry(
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
            zipFile.getRawInputStream(entry).use { raw ->
                zipOut.addRawArchiveEntry(ZipArchiveEntry(entry), raw)
            }
        } else {
            zipOut.putArchiveEntry(ZipArchiveEntry(entry.name).apply { method = ZipArchiveEntry.DEFLATED })
            zipFile.getInputStream(entry).use { input -> input.copyTo(zipOut, COPY_BUFFER_BYTES) }
            zipOut.closeArchiveEntry()
        }
    }

    private fun locatePrimaryFb2EntryName(zipFile: CommonsZipFile): String? {
        var bestByExt: ZipArchiveEntry? = null
        var largestFallback: ZipArchiveEntry? = null
        val entries = zipFile.entries
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory) continue
            if (entry.name.endsWith(".fb2", ignoreCase = true)) {
                if (bestByExt == null || entry.size > bestByExt.size) {
                    bestByExt = entry
                }
            }
            if (largestFallback == null || entry.size > largestFallback.size) {
                largestFallback = entry
            }
        }
        return (bestByExt ?: largestFallback)?.name
    }

    private fun isZipFile(file: File): Boolean {
        if (file.length() < 4L) return false
        val header = ByteArray(4)
        file.inputStream().use { if (it.read(header) < 4) return false }
        return header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    private fun buildAuthorElement(doc: Document, ns: String, fullName: String): Element {
        val authorEl = createElement(doc, ns, "author")
        val trimmed = fullName.trim()
        val parts = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (!CJK_REGEX.containsMatchIn(trimmed) && parts.size >= 2) {
            authorEl.appendChild(createElement(doc, ns, "first-name").apply { textContent = parts.first() })
            if (parts.size >= 3) {
                authorEl.appendChild(
                    createElement(doc, ns, "middle-name").apply {
                        textContent = parts.subList(1, parts.size - 1).joinToString(" ")
                    }
                )
            }
            authorEl.appendChild(createElement(doc, ns, "last-name").apply { textContent = parts.last() })
        } else {
            authorEl.appendChild(createElement(doc, ns, "first-name").apply { textContent = trimmed })
            authorEl.appendChild(createElement(doc, ns, "last-name"))
        }
        return authorEl
    }

    private fun parseFb2Dom(rawBytes: ByteArray, charset: Charset): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            try {
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            } catch (_: Exception) {
            }
            try {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            } catch (_: Exception) {
            }
            try {
                setFeature("http://xml.org/sax/features/external-general-entities", false)
            } catch (_: Exception) {
            }
            try {
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            } catch (_: Exception) {
            }
        }
        val builder = factory.newDocumentBuilder()
        val decoded = Fb2XmlReader.decode(rawBytes, charset)
        val normalizedXml = XML_ENCODING_ATTR_REGEX.replace(decoded, "encoding=\"UTF-8\"")
        return builder.parse(ByteArrayInputStream(normalizedXml.toByteArray(Charsets.UTF_8)))
    }

    private fun serializeFb2DomUtf8(doc: Document): ByteArray {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            setOutputProperty(OutputKeys.METHOD, "xml")
            setOutputProperty(OutputKeys.INDENT, "yes")
            try {
                setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
            } catch (_: Exception) {
            }
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(doc), StreamResult(writer))
        val xmlText = XML_ENCODING_ATTR_REGEX.replace(writer.toString(), "encoding=\"UTF-8\"")
        return xmlText.toByteArray(Charsets.UTF_8)
    }

    private fun createElement(doc: Document, ns: String?, localName: String): Element =
        if (!ns.isNullOrBlank()) doc.createElementNS(ns, localName) else doc.createElement(localName)

    private fun Element.firstChildByLocalName(localName: String): Element? {
        var child = firstChild
        while (child != null) {
            if (child is Element) {
                val name = child.localName ?: child.tagName.substringAfterLast(':')
                if (name.equals(localName, ignoreCase = true)) return child
            }
            child = child.nextSibling
        }
        return null
    }

    private fun replaceAllChildren(parent: Element, localName: String) {
        val toRemove = ArrayList<Node>()
        var child = parent.firstChild
        while (child != null) {
            if (child is Element) {
                val name = child.localName ?: child.tagName.substringAfterLast(':')
                if (name.equals(localName, ignoreCase = true)) {
                    toRemove.add(child)
                }
            }
            child = child.nextSibling
        }
        toRemove.forEach { parent.removeChild(it) }
    }

    private fun insertInOrder(
        parent: Element,
        newNode: Element,
        localName: String,
        orderList: List<String>,
    ) {
        val targetRank = orderList.indexOf(localName)
        if (targetRank < 0) {
            parent.appendChild(newNode)
            return
        }
        var child = parent.firstChild
        while (child != null) {
            if (child is Element) {
                val childName = (child.localName ?: child.tagName.substringAfterLast(':')).lowercase()
                val childRank = orderList.indexOf(childName)
                if (childRank > targetRank) {
                    parent.insertBefore(newNode, child)
                    return
                }
            }
            child = child.nextSibling
        }
        parent.appendChild(newNode)
    }

    private val XML_ENCODING_ATTR_REGEX = Regex("""encoding\s*=\s*["'][^"']+["']""", RegexOption.IGNORE_CASE)
}
