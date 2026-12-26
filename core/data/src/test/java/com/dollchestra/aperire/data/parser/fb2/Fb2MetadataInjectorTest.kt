package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataField
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Fb2MetadataInjectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun injectToFile_windows1251BareFb2_upgradesToUtf8PreservesBodyBinaryAndRoundTrips() {
        val cp1251 = Charset.forName("windows-1251")
        val rawXml = """
            <?xml version="1.0" encoding="windows-1251"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <genre>sf</genre>
                  <author><first-name>Иван</first-name><last-name>Петров</last-name></author>
                  <book-title>Старое название</book-title>
                  <lang>ru</lang>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>Глава 1</p></title>
                  <p>Привет мир из исходного файла.</p>
                </section>
              </body>
              <binary id="pic1.png" content-type="image/png">iVBORw0KGgo=</binary>
            </FictionBook>
        """.trimIndent()

        val src = tempFolder.newFile("legacy.fb2")
        src.writeBytes(rawXml.toByteArray(cp1251))
        val out = File(tempFolder.root, "patched.fb2")

        val editedBook = Book(
            id = 10L,
            title = "银河铁道之夜",
            author = "宫泽贤治 / Isaac Asimov",
            description = "第一段简介\n第二段简介",
            series = "经典文库",
            seriesPosition = 2f,
            publisher = "人民文学出版社",
            publishDate = "2024",
            isbn = "9787020000012",
            language = "zh-CN",
            subjects = "文学, 科幻",
        )

        Fb2MetadataInjector.injectToFile(
            sourceFile = src,
            outputFile = out,
            book = editedBook,
            dirtyFields = setOf(
                BookMetadataField.Title,
                BookMetadataField.Author,
                BookMetadataField.Description,
                BookMetadataField.Series,
                BookMetadataField.SeriesPosition,
                BookMetadataField.Publisher,
                BookMetadataField.PublishDate,
                BookMetadataField.Isbn,
                BookMetadataField.Language,
                BookMetadataField.Subjects,
            ),
        )

        val outText = out.readText(Charsets.UTF_8)
        assertTrue(outText.contains("Привет мир из исходного файла."))
        assertTrue(outText.contains("iVBORw0KGgo="))

        Fb2Archive.open(out).use { archive ->
            val parsed = Fb2Parser.parse(archive, "fallback")
            assertEquals("银河铁道之夜", parsed.title)
            assertEquals("宫泽贤治 / Isaac Asimov", parsed.author)
            assertEquals(listOf("宫泽贤治", "Isaac Asimov"), parsed.authors)
            assertEquals("第一段简介\n第二段简介", parsed.description)
            assertEquals("经典文库", parsed.series)
            assertEquals(2f, parsed.seriesPosition)
            assertEquals("人民文学出版社", parsed.publisher)
            assertEquals("2024", parsed.publishDate)
            assertEquals("9787020000012", parsed.isbn)
            assertEquals("zh-CN", parsed.language)
            assertEquals("文学, 科幻", parsed.subjects)
        }
    }

    @Test
    fun injectToFile_fb2Zip_preservesArchiveAndCompanionEntries() {
        val fb2Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <book-title>Before</book-title>
                  <lang>en</lang>
                </title-info>
              </description>
              <body>
                <section><p>Body text</p></section>
              </body>
            </FictionBook>
        """.trimIndent()

        val srcZip = tempFolder.newFile("sample.fb2.zip")
        ZipArchiveOutputStream(FileOutputStream(srcZip)).use { zip ->
            zip.putArchiveEntry(ZipArchiveEntry("book.fb2").apply { method = ZipArchiveEntry.DEFLATED })
            zip.write(fb2Xml.toByteArray(Charsets.UTF_8))
            zip.closeArchiveEntry()
            zip.putArchiveEntry(ZipArchiveEntry("readme.txt").apply { method = ZipArchiveEntry.DEFLATED })
            zip.write("keep me".toByteArray(Charsets.UTF_8))
            zip.closeArchiveEntry()
        }

        val outZip = File(tempFolder.root, "out.fb2.zip")
        val book = Book(id = 11L, title = "After Zip Title", series = "Zip Series", seriesPosition = 3f)

        Fb2MetadataInjector.injectToFile(
            sourceFile = srcZip,
            outputFile = outZip,
            book = book,
            dirtyFields = setOf(
                BookMetadataField.Title,
                BookMetadataField.Series,
                BookMetadataField.SeriesPosition,
            ),
        )

        CommonsZipFile.builder().setFile(outZip).get().use { zip ->
            assertNotNull(zip.getEntry("readme.txt"))
            assertNotNull(zip.getEntry("book.fb2"))
        }

        Fb2Archive.open(outZip).use { archive ->
            val parsed = Fb2Parser.parse(archive, "fallback")
            assertEquals("After Zip Title", parsed.title)
            assertEquals("Zip Series", parsed.series)
            assertEquals(3f, parsed.seriesPosition)
        }
    }
}
