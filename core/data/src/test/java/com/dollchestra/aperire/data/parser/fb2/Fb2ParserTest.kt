package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.Base64
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Fb2ParserTest {

    private val minimalPngBytes = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Z8a8AAAAASUVORK5CYII="
    )

    private fun buildFb2Xml(
        title: String = "测试之书",
        author: String = "张三",
        annotation: String = "这是一本测试用的 FB2 书籍。",
        bodySections: String,
        binaries: String = ""
    ): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
          <description>
            <title-info>
              <genre>sf</genre>
              <author>
                <first-name>张</first-name>
                <last-name>三</last-name>
              </author>
              <book-title>$title</book-title>
              <annotation><p>$annotation</p></annotation>
              <lang>zh</lang>
              <sequence name="银河系列" number="2"/>
              <coverpage><image l:href="#cover.png"/></coverpage>
            </title-info>
            <publish-info>
              <publisher>测试出版社</publisher>
              <year>2024</year>
              <isbn>978-7-0000-0000-1</isbn>
            </publish-info>
          </description>
          <body>$bodySections</body>
          $binaries
        </FictionBook>
    """.trimIndent()

    private fun writeFb2File(content: String, charset: Charset = Charsets.UTF_8): File {
        val file = File.createTempFile("test_fb2_", ".fb2").apply { deleteOnExit() }
        FileOutputStream(file).use { it.write(content.toByteArray(charset)) }
        return file
    }

    private fun writeFb2ZipFile(entries: Map<String, ByteArray>): File {
        val file = File.createTempFile("test_fb2_zip_", ".fb2.zip").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return file
    }

    private val coverBinary = """
        <binary id="cover.png" content-type="image/png">${Base64.getEncoder().encodeToString(minimalPngBytes)}</binary>
    """.trimIndent()

    private val imageBinary = """
        <binary id="pic.png" content-type="image/png">${Base64.getEncoder().encodeToString(minimalPngBytes)}</binary>
    """.trimIndent()

    @Test
    fun `parses metadata, nested toc, poetry, epigraph, table, footnote and cover`() {
        val body = """
            <section id="chapter1">
              <title><p>第一章 启程</p></title>
              <epigraph>
                <p>星辰在前方。</p>
                <text-author>旅人</text-author>
              </epigraph>
              <p>这是正文段落，点击<emphasis>这里</emphasis>或<strong>强调</strong>，并参考<a l:href="#note1" type="note">注释一</a>。</p>
              <image l:href="#pic.png"/>
              <poem>
                <title><p>远行</p></title>
                <stanza>
                  <v>第一行诗</v>
                  <v>第二行诗</v>
                </stanza>
              </poem>
              <cite><p>引用的一句话</p></cite>
              <empty-line/>
              <table>
                <tr><th align="left">列一</th><th colspan="2">列二</th></tr>
                <tr><td>值一</td><td>值二</td><td>值三</td></tr>
              </table>
              <section id="sub1">
                <title><p>第一节 子章</p></title>
                <p>子章内容。</p>
                <section id="sub2">
                  <title><p>细目</p></title>
                  <p>更深层内容。</p>
                </section>
              </section>
            </section>
            <section id="chapter2">
              <title><p>第二章 旅途</p></title>
              <p>第二章&nbsp;正文 <emphasis>斜体</emphasis>。</p>
            </section>
        """.trimIndent()

        val notesBody = """
            <body name="notes">
              <title><p>注释</p></title>
              <section id="note1">
                <title><p>注释一</p></title>
                <p>这是注释内容。</p>
              </section>
            </body>
        """.trimIndent()

        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <genre>sf</genre>
                  <author><first-name>张</first-name><last-name>三</last-name></author>
                  <book-title>测试之书</book-title>
                  <annotation><p>这是一本测试用的 FB2 书籍。</p></annotation>
                  <lang>zh</lang>
                  <sequence name="银河系列" number="2"/>
                  <coverpage><image l:href="#cover.png"/></coverpage>
                </title-info>
                <publish-info>
                  <publisher>测试出版社</publisher>
                  <year>2024</year>
                  <isbn>978-7-0000-0000-1</isbn>
                </publish-info>
              </description>
              <body>
                $body
              </body>
              $notesBody
              $coverBinary
              $imageBinary
            </FictionBook>
        """.trimIndent()

        val file = writeFb2File(xml)
        BookArchiveOpener.open(file, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            assertEquals("测试之书", parsed.title)
            assertEquals("张三", parsed.author)
            assertEquals("这是一本测试用的 FB2 书籍。", parsed.description)
            assertEquals("银河系列", parsed.series)
            assertEquals(2f, parsed.seriesPosition)
            assertEquals("测试出版社", parsed.publisher)
            assertEquals("2024", parsed.publishDate)
            assertEquals("9787000000001", parsed.isbn)
            assertEquals("zh", parsed.language)
            assertEquals("sf", parsed.subjects)
            assertEquals(BookFormat.FB2.extension, parsed.format)
            assertEquals("images/cover.png", parsed.coverPath)
            assertEquals(minimalPngBytes.size.toLong(), archive.readBytes("images/cover.png").size.toLong())
            assertEquals(4, parsed.chapters.size)

            val coverChapter = parsed.chapters[0]
            assertEquals("封面", coverChapter.title)
            assertTrue(coverChapter.isCover)
            assertTrue(archive.readText(coverChapter.primaryResourcePath).contains("images/cover.png"))

            val ch1 = parsed.chapters[1]
            assertEquals("第一章 启程", ch1.title)
            val ch1Html = archive.readText(ch1.primaryResourcePath)
            assertTrue(ch1Html.contains("fb2-epigraph"))
            assertTrue(ch1Html.contains("fb2-author"))
            assertTrue(ch1Html.contains("fb2-poem"))
            assertTrue(ch1Html.contains("fb2-stanza"))
            assertTrue(ch1Html.contains("fb2-v"))
            assertTrue(ch1Html.contains("fb2-cite"))
            assertTrue(ch1Html.contains("fb2-empty-line"))
            assertTrue(ch1Html.contains("fb2-table"))
            assertTrue(ch1Html.contains("colspan=\"2\""))
            assertTrue(ch1Html.contains("<em>"))
            assertTrue(ch1Html.contains("<strong>"))
            assertTrue(ch1Html.contains("id=\"sub1\""))
            assertTrue(ch1Html.contains("第一节 子章"))
            assertTrue(ch1Html.contains("id=\"sub2\""))
            assertTrue(ch1Html.contains("细目"))
            assertTrue(ch1Html.contains("href=\"ch0004.xhtml#note1\""))
            assertTrue(ch1Html.contains("fb2-note-ref"))
            val notesChapter = parsed.chapters.first { it.title == "注释" }
            assertTrue(archive.readText(notesChapter.primaryResourcePath).contains("id=\"note1\""))

            assertEquals("第二章 旅途", parsed.chapters[2].title)
            val ch2Html = archive.readText(parsed.chapters[2].primaryResourcePath)
            assertTrue(ch2Html, ch2Html.contains("第二章 正文"))
            assertTrue(ch2Html.contains("<em>斜体</em>"))

            assertTrue(parsed.tocTree.isNotEmpty())
            val firstToc = parsed.tocTree.first { it.title == "第一章 启程" }
            assertEquals(1, firstToc.targetChapterIndex)
            val subToc = firstToc.children.firstOrNull { it.title == "第一节 子章" }
            assertNotNull(subToc)
            assertEquals("sub1", subToc!!.targetAnchor)
            assertTrue(subToc.children.any { it.title == "细目" && it.targetAnchor == "sub2" })

            val pipeline = EpubChapterPipeline()
            val bundle = pipeline.processChapterBundle(
                archive = archive,
                bookId = 1L,
                targetPath = ch1.primaryResourcePath,
                chapters = parsed.chapters,
                resourcePrefix = "/books/test/"
            ).json
            assertTrue(bundle, bundle.contains("mr-chapter"))
            assertTrue(bundle, bundle.contains("/books/test/images/pic.png"))
            assertTrue(bundle, bundle.contains("/books/test/styles/fb2.css"))
            assertTrue(bundle, bundle.contains("/books/test/chapters/ch0004.xhtml#note1"))
            val blocks = archive.extractChapterBlocks(parsed.chapters[1])
            val matches = BookSearchSnippetExtractor.findMatchesInBlocks(
                chapterIndex = parsed.chapters[1].index,
                chapterTitle = parsed.chapters[1].title,
                blocks = blocks,
                query = "正文段落",
                maxMatches = 10,
            )
            assertEquals(1, matches.size)
        }
    }

    @Test
    fun `parses windows-1251 and utf-16 encodings`() {
        val body = "<section><title><p>Глава</p></title><p>Привет, <emphasis xml:lang=\"fr\">bonjour</emphasis>.</p></section>"
        val cp1251Xml = buildFb2Xml(title = "Русская книга", author = "Иван", annotation = "Описание", bodySections = body)
            .replace("encoding=\"utf-8\"", "encoding=\"windows-1251\"")
            .replace("<lang>zh</lang>", "<lang>rus</lang>")
        val cp1251File = writeFb2File(cp1251Xml, Charset.forName("windows-1251"))
        BookArchiveOpener.open(cp1251File, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            assertEquals("Русская книга", parsed.title)
            assertEquals("ru", parsed.language)
            val chHtml = archive.readText(parsed.chapters.first { !it.isCover }.primaryResourcePath)
            assertTrue(chHtml.contains("lang=\"ru\""))
            assertTrue(chHtml.contains("<em lang=\"fr\">bonjour</em>"))
            assertTrue(chHtml.contains("Привет,"))
        }

        val utf16Xml = """<?xml version="1.0" encoding="UTF-16"?>""" + buildFb2Xml(
            title = "UTF16 书籍",
            author = "李四",
            bodySections = "<section><title><p>第一章</p></title><p>内容内容</p></section>"
        ).substringAfter("?>")
        val utf16File = File.createTempFile("test_fb2_utf16_", ".fb2").apply { deleteOnExit() }
        FileOutputStream(utf16File).use { out ->
            out.write(byteArrayOf(0xFE.toByte(), 0xFF.toByte()))
            out.write(utf16Xml.toByteArray(Charsets.UTF_16BE))
        }
        BookArchiveOpener.open(utf16File, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            assertEquals("UTF16 书籍", parsed.title)
            assertTrue(parsed.chapters.any { archive.readText(it.primaryResourcePath).contains("内容内容") })
        }
    }

    @Test
    fun `parses single file and multi file fb2 zip with noise entries`() {
        val xml = buildFb2Xml(
            title = "压缩包之书",
            bodySections = "<section><title><p>第一章</p></title><p>压缩包正文。</p></section>"
        )
        val zip = writeFb2ZipFile(
            mapOf(
                "__MACOSX/._book.fb2" to "junk".toByteArray(),
                "book.fb2" to xml.toByteArray(Charsets.UTF_8),
                ".DS_Store" to "ds".toByteArray(),
                "cover.jpg" to minimalPngBytes
            )
        )
        BookArchiveOpener.open(zip, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            assertEquals("压缩包之书", parsed.title)
            assertTrue(parsed.chapters.any { it.title == "第一章" })
        }

        val zipWithoutExt = writeFb2ZipFile(
            mapOf(
                "content.xml" to xml.toByteArray(Charsets.UTF_8),
                "cover.jpg" to minimalPngBytes
            )
        )
        BookArchiveOpener.open(zipWithoutExt, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            assertEquals("压缩包之书", parsed.title)
        }
    }

    @Test
    fun `falls back to jsoup on malformed xml and handles missing cover`() {
        val malformed = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <book-title>脏 XML & 容错</book-title>
                  <author><first-name>王</first-name></author>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>第一章 & 测试</p></title>
                  <p>包含未转义 & 符号和未闭合标签
                </section>
              </body>
            </FictionBook>
        """.trimIndent()
        val file = writeFb2File(malformed)
        BookArchiveOpener.open(file, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            assertEquals("脏 XML & 容错", parsed.title)
            assertEquals(null, parsed.coverPath)
            val chapter = parsed.chapters.first { !it.isCover }
            assertTrue(archive.readText(chapter.primaryResourcePath).contains("测试"))
            assertTrue(archive.readCoverBytes() == null)
        }
    }

    @Test
    fun `fallback single body without sections and link rewriting across chapters`() {
        val xml = buildFb2Xml(
            title = "无节之书",
            bodySections = """
                <section id="s1">
                  <p>第一章内容</p>
                  <a l:href="#s2">跳到第二章</a>
                </section>
                <section id="s2">
                  <p>第二章内容</p>
                  <a l:href="#s1">回到第一章</a>
                </section>
            """.trimIndent()
        )
        val file = writeFb2File(xml)
        BookArchiveOpener.open(file, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            val ch1 = parsed.chapters.first { it.title.contains("第一章") || archive.readText(it.primaryResourcePath).contains("第一章内容") }
            val ch1Html = archive.readText(ch1.primaryResourcePath)
            assertTrue(ch1Html.contains("ch0002.xhtml#s2"))
        }

        val noSection = buildFb2Xml(
            title = "素体之书",
            bodySections = "<p>直接段落一</p><p>直接段落二</p>"
        )
        val noSectionFile = writeFb2File(noSection)
        BookArchiveOpener.open(noSectionFile, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            val contentChapters = parsed.chapters.filter { !it.isCover }
            assertEquals(1, contentChapters.size)
            val html = archive.readText(contentChapters[0].primaryResourcePath)
            assertTrue(html.contains("直接段落一"))
            assertTrue(html.contains("直接段落二"))
        }
    }

    @Test
    fun `concurrent reads are thread safe`() {
        val body = (1..6).joinToString("\n") { idx ->
            "<section id=\"s$idx\"><title><p>第 $idx 章</p></title><p>正文 $idx</p></section>"
        }
        val xml = buildFb2Xml(title = "并发之书", bodySections = body, binaries = imageBinary)
        val file = writeFb2File(xml)
        BookArchiveOpener.open(file, "fb2").use { archive ->
            val parsed = archive.parseBook("Fallback", "fb2")
            val pool = Executors.newFixedThreadPool(8)
            try {
                val tasks = (1..40).map {
                    Callable {
                        val chapter = parsed.chapters[it % parsed.chapters.size]
                        val html = archive.readText(chapter.primaryResourcePath)
                        val image = archive.readBytes("images/pic.png")
                        html.isNotEmpty() && image.isNotEmpty()
                    }
                }
                val results = pool.invokeAll(tasks)
                assertTrue(results.all { it.get() })
            } finally {
                pool.shutdownNow()
            }
        }
    }
}
