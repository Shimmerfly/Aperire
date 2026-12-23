package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataField
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.zip.CRC32
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubMetadataInjectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun patchOpfXml_epub3_preservesUniqueIdUnmanagedRolesRichDescriptionAndCustomMeta() {
        val rawOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="pub-id">urn:uuid:11111111-2222-3333-4444-555555555555</dc:identifier>
                <dc:title>Old Title</dc:title>
                <dc:creator id="c-aut">Old Author</dc:creator>
                <meta refines="#c-aut" property="role" scheme="marc:relators">aut</meta>
                <dc:creator id="c-edt">Chief Editor</dc:creator>
                <meta refines="#c-edt" property="role" scheme="marc:relators">edt</meta>
                <dc:description>&lt;p&gt;&lt;b&gt;Rich&lt;/b&gt; original description&lt;/p&gt;</dc:description>
                <dc:language>ja</dc:language>
                <meta name="custom:vendor_tag" content="keep-me"/>
                <meta property="dcterms:modified">2020-01-01T00:00:00Z</meta>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val editedBook = Book(
            id = 1L,
            title = "Edited Title",
            subtitle = "Arc 1",
            author = "Author One / Author Two",
            illustrator = "Artist X",
            series = "My Series",
            seriesPosition = 2.5f,
            isbn = "9784048677608",
            description = "Plain text description should NOT overwrite rich description when not dirty",
        )

        val patched = EpubMetadataInjector.patchOpfXml(
            rawOpfXml = rawOpf,
            book = editedBook,
            dirtyFields = setOf(
                BookMetadataField.Title,
                BookMetadataField.Subtitle,
                BookMetadataField.Author,
                BookMetadataField.Illustrator,
                BookMetadataField.Series,
                BookMetadataField.SeriesPosition,
                BookMetadataField.Isbn,
            ),
            modifiedTimestamp = Instant.parse("2026-12-23T12:00:00Z"),
        )

        // 主 unique-identifier、未修改的富文本简介、非托管编者角色与未知私有 meta 均完整保留
        assertTrue(patched.contains("urn:uuid:11111111-2222-3333-4444-555555555555"))
        assertTrue(patched.contains("Chief Editor"))
        assertTrue(patched.contains("custom:vendor_tag"))
        assertTrue(patched.contains("Rich"))
        assertFalse(patched.contains("should NOT overwrite"))
        // EPUB 3 标准 + Calibre 系列双写 + 唯一 dcterms:modified
        assertTrue(patched.contains("belongs-to-collection"))
        assertTrue(patched.contains("calibre:series"))
        assertTrue(patched.contains("2.5"))
        assertTrue(patched.contains("urn:isbn:9784048677608"))
        assertTrue(patched.contains("2026-12-23T12:00:00Z"))
        assertFalse(patched.contains("2020-01-01T00:00:00Z"))
    }

    @Test
    fun patchOpfXml_epub2_usesLegacyOpfAttributesWithoutRefines() {
        val rawOpf = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="BookId">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
                <dc:identifier id="BookId">urn:uuid:aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee</dc:identifier>
                <dc:title>Legacy Title</dc:title>
                <dc:creator opf:role="aut">Legacy Author</dc:creator>
                <dc:language>zh-CN</dc:language>
                <meta name="calibre:series" content="Old Series"/>
                <meta name="calibre:series_index" content="1"/>
              </metadata>
              <manifest/>
              <spine/>
            </package>
        """.trimIndent()

        val book = Book(
            id = 2L,
            title = "Updated Legacy Title",
            author = "New Author",
            translator = "Translator T",
            series = null,
            seriesPosition = null,
        )

        val patched = EpubMetadataInjector.patchOpfXml(
            rawOpfXml = rawOpf,
            book = book,
            dirtyFields = setOf(
                BookMetadataField.Title,
                BookMetadataField.Author,
                BookMetadataField.Translator,
                BookMetadataField.Series,
                BookMetadataField.SeriesPosition,
            ),
        )

        assertFalse(patched.contains("refines="))
        assertFalse(patched.contains("belongs-to-collection"))
        assertFalse(patched.contains("Old Series"))
        assertTrue(patched.contains("opf:role=\"aut\""))
        assertTrue(patched.contains("opf:role=\"trl\""))
        assertTrue(patched.contains("Translator T"))
    }

    @Test
    fun injectToFile_roundTripsThroughEpubMetadataParserAndKeepsValidOcfZip() {
        val srcFile = tempFolder.newFile("sample.epub")
        val outFile = File(tempFolder.root, "exported.epub")
        createMinimalEpub(srcFile)

        val editedBook = Book(
            id = 3L,
            title = "刀剑神域 1",
            originalTitle = "ソードアート・オンライン 1",
            author = "川原砾",
            illustrator = "abec",
            series = "刀剑神域",
            seriesPosition = 1f,
            publisher = "天闻角川",
            publishDate = "2011-05-01",
            isbn = "9787535644466",
            subjects = "轻小说, 科幻",
            language = "zh-CN",
            sourceUrl = "https://bgm.tv/subject/5397",
        )

        EpubMetadataInjector.injectToFile(
            sourceEpubFile = srcFile,
            outputFile = outFile,
            book = editedBook,
            dirtyFields = setOf(
                BookMetadataField.Title,
                BookMetadataField.OriginalTitle,
                BookMetadataField.Author,
                BookMetadataField.Illustrator,
                BookMetadataField.Series,
                BookMetadataField.SeriesPosition,
                BookMetadataField.Publisher,
                BookMetadataField.PublishDate,
                BookMetadataField.Isbn,
                BookMetadataField.Subjects,
                BookMetadataField.Language,
                BookMetadataField.SourceUrl,
            ),
            coverJpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
        )

        CommonsZipFile.builder().setFile(outFile).get().use { zip ->
            val first = zip.entries.nextElement()
            assertEquals("mimetype", first.name)
            assertEquals(ZipArchiveEntry.STORED, first.method)
            assertNull(zip.getEntry("META-INF/signatures.xml"))
            assertTrue(zip.getEntry("OEBPS/aperire-cover.jpg") != null)
        }

        EpubArchive.open(outFile).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "fallback")
            assertEquals("刀剑神域 1", pkg.title)
            assertEquals("ソードアート・オンライン 1", pkg.originalTitle)
            assertEquals("川原砾", pkg.author)
            assertEquals("abec", pkg.illustrator)
            assertEquals("刀剑神域", pkg.series)
            assertEquals(1f, pkg.seriesPosition)
            assertEquals("天闻角川", pkg.publisher)
            assertEquals("2011-05-01", pkg.publishDate)
            assertEquals("9787535644466", pkg.isbn)
            assertEquals("轻小说, 科幻", pkg.subjects)
            assertEquals("zh-CN", pkg.language)
            assertEquals("https://bgm.tv/subject/5397", pkg.sourceUrl)
            assertEquals("OEBPS/aperire-cover.jpg", pkg.coverPath)
        }
    }

    private fun createMinimalEpub(target: File) {
        val mimetypeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="bookid">urn:uuid:12345678-1234-1234-1234-1234567890ab</dc:identifier>
                <dc:title>Original</dc:title>
                <dc:language>ja</dc:language>
                <meta property="dcterms:modified">2024-01-01T00:00:00Z</meta>
              </metadata>
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()
        val ch1 = """<html xmlns="http://www.w3.org/1999/xhtml"><body><p>Hello</p></body></html>"""

        ZipArchiveOutputStream(FileOutputStream(target)).use { zip ->
            val crc = CRC32().apply { update(mimetypeBytes) }.value
            zip.putArchiveEntry(
                ZipArchiveEntry("mimetype").apply {
                    method = ZipArchiveEntry.STORED
                    size = mimetypeBytes.size.toLong()
                    compressedSize = mimetypeBytes.size.toLong()
                    this.crc = crc
                }
            )
            zip.write(mimetypeBytes)
            zip.closeArchiveEntry()

            fun addText(path: String, text: String) {
                zip.putArchiveEntry(ZipArchiveEntry(path).apply { method = ZipArchiveEntry.DEFLATED })
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeArchiveEntry()
            }
            addText("META-INF/container.xml", containerXml)
            addText("META-INF/signatures.xml", "<signatures/>")
            addText("OEBPS/content.opf", opfXml)
            addText("OEBPS/ch1.xhtml", ch1)
        }
    }
}
