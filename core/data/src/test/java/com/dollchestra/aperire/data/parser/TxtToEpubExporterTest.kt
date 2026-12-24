package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubMetadataParser
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.domain.book.Book
import java.io.File
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TxtToEpubExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportToEpub_packagesChaptersMetadataAndCoverIntoValidEpub3() {
        val txtFile = tempFolder.newFile("novel.txt")
        val content = """
            第一章 启程
            夜风拂过湖面，故事开始了。
            这是第二段正文，包含特殊符号 < & >。

            第二章 重逢
            晨光照亮古老的石桥。
        """.trimIndent()
        txtFile.writeText(content, Charsets.UTF_8)

        val parsedTxt = TxtParser.parseBook(txtFile, "novel")
        assertTrue(parsedTxt.chapters.size >= 2)

        val book = Book(
            id = 20L,
            bookUuid = "11111111-2222-3333-4444-555555555555",
            title = "星辰旅人",
            subtitle = "第一部",
            originalTitle = "Star Traveler",
            author = "作者甲 / 作者乙",
            illustrator = "画师丙",
            translator = "译者丁",
            series = "星辰编年史",
            seriesPosition = 1f,
            description = "一段跨越星海的旅程。",
            publisher = "虚构出版社",
            publishDate = "2026-01-15",
            isbn = "9784048677608",
            language = "zh-CN",
            subjects = "奇幻, 轻小说",
            rights = "CC-BY-4.0",
        )

        val outEpub = File(tempFolder.root, "novel.epub")
        TxtToEpubExporter.exportToEpub(
            sourceTxtFile = txtFile,
            outputFile = outEpub,
            book = book,
            chapters = parsedTxt.chapters,
            coverJpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
        )

        CommonsZipFile.builder().setFile(outEpub).get().use { zip ->
            val first = zip.entries.nextElement()
            assertEquals("mimetype", first.name)
            assertEquals(ZipArchiveEntry.STORED, first.method)
            val ch1Entry = zip.getEntry("OEBPS/Text/ep_1.xhtml")
            assertTrue(ch1Entry != null)
            val ch1Text = zip.getInputStream(ch1Entry).use { it.readBytes().toString(Charsets.UTF_8) }
            assertTrue(ch1Text.contains("夜风拂过湖面"))
            assertTrue(ch1Text.contains("&lt; &amp; &gt;"))
            // 章节首行重复标题已被剥离，仅在 <h1 class="chapter-title"> 中出现一次
            assertFalse(ch1Text.contains("<p>第一章 启程</p>"))
        }

        EpubArchive.open(outEpub).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "fallback")
            assertEquals("星辰旅人", pkg.title)
            assertEquals("第一部", pkg.subtitle)
            assertEquals("Star Traveler", pkg.originalTitle)
            assertEquals("作者甲 / 作者乙", pkg.author)
            assertEquals("画师丙", pkg.illustrator)
            assertEquals("译者丁", pkg.translator)
            assertEquals("星辰编年史", pkg.series)
            assertEquals(1f, pkg.seriesPosition)
            assertEquals("一段跨越星海的旅程。", pkg.description)
            assertEquals("虚构出版社", pkg.publisher)
            assertEquals("2026-01-15", pkg.publishDate)
            assertEquals("9784048677608", pkg.isbn)
            assertEquals("zh-CN", pkg.language)
            assertEquals("奇幻, 轻小说", pkg.subjects)
            assertEquals("CC-BY-4.0", pkg.rights)
            assertEquals("OEBPS/Images/cover.jpg", pkg.coverPath)

            val parsedEpub = EpubParser.parseEpub(archive, "fallback")
            assertEquals(parsedTxt.chapters.size, parsedEpub.chapters.size)
        }
    }

    @Test
    fun exportToEpub_usesUndeterminedLanguageWhenBookLanguageIsUnset() {
        val txtFile = tempFolder.newFile("russian.txt")
        txtFile.writeText("Глава 1\nПривет, мир!\n", Charsets.UTF_8)
        val parsedTxt = TxtParser.parseBook(txtFile, "russian")
        val outEpub = File(tempFolder.root, "russian.epub")

        TxtToEpubExporter.exportToEpub(
            sourceTxtFile = txtFile,
            outputFile = outEpub,
            book = Book(id = 21L, bookUuid = "22222222-3333-4444-5555-666666666666", title = "Russian", language = null),
            chapters = parsedTxt.chapters,
        )

        CommonsZipFile.builder().setFile(outEpub).get().use { zip ->
            val opf = zip.getInputStream(zip.getEntry("OEBPS/content.opf")).use { it.readBytes().toString(Charsets.UTF_8) }
            assertTrue(opf.contains("<dc:language>und</dc:language>"))
        }
        EpubArchive.open(outEpub).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "fallback")
            assertEquals(null, pkg.language)
        }
    }
}
