package com.dollchestra.aperire.data.parser.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubParserTest {

    @Test
    fun testReadCoverBytesReturnsExactPayload() {
        val tempZip = File.createTempFile("test_cover_bytes_", ".epub").apply { deleteOnExit() }
        val coverBytes = ByteArray(64 * 1024) { (it % 251).toByte() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Images/cover.png"))
            zip.write(coverBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val read = EpubParser.readCoverBytes(archive, "Images/cover.png")
            assertTrue(read != null && read.contentEquals(coverBytes))
        }
    }

    @Test
    fun testSplitChaptersWithIdenticalTitleMerged() {
        val tempZip = File.createTempFile("test_split_merge_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>测试分片合并</dc:title></metadata>
                    <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="c1" href="chn_001.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="chn_002.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c3" href="chn_003.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine toc="ncx">
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                        <itemref idref="c3"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("toc.ncx"))
            zip.write("""
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                    <navMap>
                        <navPoint id="p1" playOrder="1">
                            <navLabel><text>第一章 初始之地</text></navLabel>
                            <content src="chn_001.xhtml"/>
                        </navPoint>
                        <navPoint id="p2" playOrder="2">
                            <navLabel><text>第二章 远行</text></navLabel>
                            <content src="chn_003.xhtml"/>
                        </navPoint>
                    </navMap>
                </ncx>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("chn_001.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第一章 初始之地</title></head>
                <body><p>这是第一章前半部分</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("chn_002.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第一章 初始之地</title></head>
                <body><p>这是第一章后半部分</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("chn_003.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第二章 远行</title></head>
                <body><p>这是第二章内容</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        val bookInfo = EpubParser.parseEpub(tempZip, fallbackTitle = "测试分片合并")
        // chn_001 和 chn_002 title 相同且属于连续切片，应合并为 1 章；总章节数应为 2
        assertEquals(2, bookInfo.chapters.size)

        val ch1 = bookInfo.chapters[0]
        assertEquals("第一章 初始之地", ch1.title)
        assertEquals("chn_001.xhtml|chn_002.xhtml", ch1.resourcePath)
        assertEquals(listOf("chn_001.xhtml", "chn_002.xhtml"), ch1.resourcePaths)
        assertEquals("chn_001.xhtml", ch1.primaryResourcePath)

        val ch2 = bookInfo.chapters[1]
        assertEquals("第二章 远行", ch2.title)
        assertEquals("chn_003.xhtml", ch2.resourcePath)

        // 验证多切片通过 EpubChapterPipeline 合并后包含全部切片的内容
        EpubArchive.open(tempZip).use { archive ->
            val pipeline = EpubChapterPipeline()
            val mergedHtml = pipeline.processChapterHtml(archive, 1L, ch1.resourcePath!!, bookInfo.chapters)
            assertTrue("应包含第一章前半部分内容", mergedHtml.contains("这是第一章前半部分"))
            assertTrue("应包含第一章后半部分内容", mergedHtml.contains("这是第一章后半部分"))
        }
    }

    @Test
    fun testBookTitleNotMergedAcrossChapters() {
        val tempZip = File.createTempFile("test_book_title_protect_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>神秘复苏</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="c2.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("c1.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>神秘复苏</title></head>
                <body><h1>第一章 敲门声</h1><p>正文一</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("c2.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>神秘复苏</title></head>
                <body><h1>第二章 绝境</h1><p>正文二</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        val bookInfo = EpubParser.parseEpub(tempZip, fallbackTitle = "神秘复苏")
        // 尽管两个文件的 <title> 都是书名，但它们拥有不同的 h1 章节标题且非书名，绝不能合并为同一章
        assertEquals(2, bookInfo.chapters.size)
        assertEquals("第一章 敲门声", bookInfo.chapters[0].title)
        assertEquals("第二章 绝境", bookInfo.chapters[1].title)
    }

    @Test
    fun testSeriesPositionZeroSupported() {
        val tempZip = File.createTempFile("test_series_zero_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>测试第0卷书籍</dc:title>
                        <meta property="belongs-to-collection" id="series">测试系列</meta>
                        <meta refines="#series" property="group-position">0</meta>
                    </metadata>
                    <manifest>
                        <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("c1.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head><title>第0章</title></head>
                <body><h1>序章</h1><p>正文</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        val bookInfo = EpubParser.parseEpub(tempZip, fallbackTitle = "测试第0卷书籍")
        assertEquals("测试系列", bookInfo.series)
        assertEquals(0.0f, bookInfo.seriesPosition)
    }

    @Test
    fun testSearchChapterMatchesAcrossInlineTagsAndLenientEncoding() {
        val tempZip = File.createTempFile("test_search_cross_tag_", ".epub").apply { deleteOnExit() }
        val html = """
            <html><body>
                <p>启程奔赴<strong>星辰</strong><span>大海</span>的彼岸。</p>
                <p>第二段无关文字。</p>
            </body></html>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
            // 末尾注入非法 UTF-8 字节验证宽容解码与阅读器渲染一致
            zip.write(html.toByteArray(Charsets.UTF_8) + byteArrayOf(0xFF.toByte()))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L,
                index = 0,
                title = "Ch1",
                resourcePath = "OEBPS/ch1.xhtml"
            )
            val hits = EpubParser.searchChapter(archive, chapter, "星辰大海", 10)
            assertEquals(1, hits.size)
            assertTrue(hits[0].snippet.contains("星辰大海"))

            val misses = EpubParser.searchChapter(archive, chapter, "星辰不存在", 10)
            assertTrue(misses.isEmpty())
        }
    }

    @Test
    fun testSearchChapterSupportsOptionsAndChineseScriptConversion() {
        val tempZip = File.createTempFile("test_search_options_conv_", ".epub").apply { deleteOnExit() }
        val html = """
            <html><body>
                <p>Cat category cat's 的故事，黑長直的頭髮在風中飄揚。</p>
            </body></html>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
            zip.write(html.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L,
                index = 0,
                title = "第一章 頭髮",
                resourcePath = "OEBPS/ch1.xhtml"
            )
            val wholeWord = EpubParser.searchChapter(
                archive = archive,
                chapter = chapter,
                query = "cat",
                options = com.dollchestra.aperire.domain.reader.BookSearchOptions(wholeWord = true)
            )
            assertEquals(2, wholeWord.size)

            val caseSensitive = EpubParser.searchChapter(
                archive = archive,
                chapter = chapter,
                query = "Cat",
                options = com.dollchestra.aperire.domain.reader.BookSearchOptions(matchCase = true)
            )
            assertEquals(1, caseSensitive.size)

            val icuAvailable = com.dollchestra.aperire.data.parser.ChineseScriptConverter.convertText(
                "頭髮",
                com.dollchestra.aperire.domain.reader.ChineseConversionMode.ToSimplified
            ) == "头发"
            if (icuAvailable) {
                val simplifiedFromTraditional = EpubParser.searchChapter(
                    archive = archive,
                    chapter = chapter,
                    query = "头发",
                    conversionMode = com.dollchestra.aperire.domain.reader.ChineseConversionMode.ToSimplified
                )
                assertEquals(1, simplifiedFromTraditional.size)
                assertTrue(simplifiedFromTraditional[0].snippet.contains("头发"))
                assertTrue(simplifiedFromTraditional[0].chapterTitle.contains("头发"))
            }
        }
    }

    @Test
    fun testSearchChapterHandlesSelfClosingTitleAndXmlProlog() {
        val tempZip = File.createTempFile("test_search_xhtml_prolog_", ".epub").apply { deleteOnExit() }
        val html = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title/><link rel="stylesheet" href="style.css" type="text/css"/></head>
            <body class="z"><span id="id1"><p class="p1">В книге есть ответ.</p></span></body>
            </html>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OPS/ch1.xhtml"))
            zip.write(html.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L,
                index = 0,
                title = "Ch1",
                resourcePath = "OPS/ch1.xhtml"
            )
            val hits = EpubParser.searchChapter(archive, chapter, "книге", 10)
            assertEquals(1, hits.size)
            assertTrue(hits[0].snippet.contains("книге"))
        }
    }

    @Test
    fun testExtractChapterSnippetNormalizesSelfClosingTitleAndDecodesNumericEntities() {
        val tempZip = File.createTempFile("test_snippet_xhtml_", ".epub").apply { deleteOnExit() }
        val html = """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title/><link rel="stylesheet" href="style.css"/></head>
            <body><p>&#1055;&#1088;&#1080;&#1074;&#1077;&#1090;&nbsp;&mdash;&nbsp;мир!<br/>Вторая строка.</p></body>
            </html>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OPS/ch1.xhtml"))
            zip.write(html.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val snippet = EpubParser.extractChapterSnippet(archive, listOf("OPS/ch1.xhtml"), 60)
            assertEquals("Привет — мир! Вторая строка.", snippet)
        }
    }

    @Test
    fun testSearchChapterMatchesNbspBrCalibreDivListTableAndFooterBlocks() {
        val tempZip = File.createTempFile("test_search_blocks_extended_", ".epub").apply { deleteOnExit() }
        val html = """
            <html><body>
                <div class="calibre1">Учился в&nbsp;магистратуре и ел ёлку.</div>
                <ul><li><span>Пункт</span><p>Вложенный параграф</p></li></ul>
                <table><tr><td>Ячейка<br/>таблицы</td></tr></table>
                <footer class="fb2-author">Автор книги</footer>
            </body></html>
        """.trimIndent()
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OPS/ch1.xhtml"))
            zip.write(html.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = com.dollchestra.aperire.domain.book.Chapter(
                bookId = 1L,
                index = 0,
                title = "Ch1",
                resourcePath = "OPS/ch1.xhtml"
            )
            assertEquals(1, EpubParser.searchChapter(archive, chapter, "в магистратуре").size)
            assertEquals(1, EpubParser.searchChapter(archive, chapter, "елку").size)
            assertEquals(1, EpubParser.searchChapter(archive, chapter, "Ячейка таблицы").size)
            assertEquals(1, EpubParser.searchChapter(archive, chapter, "Автор книги").size)
            val blocks = EpubParser.extractChapterBlocks(archive, chapter)
            assertTrue(blocks.contains("Пункт"))
            assertTrue(blocks.contains("Вложенный параграф"))
        }
    }

    @Test
    fun testEpub3NavWithSelfClosingTitlePreservesToc() {
        val tempZip = File.createTempFile("test_nav_self_closing_title_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Nav Test</dc:title></metadata>
                    <manifest>
                        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                        <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine><itemref idref="c1"/></spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("nav.xhtml"))
            zip.write("""
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <head><title/><link rel="stylesheet" href="nav.css"/></head>
                <body><nav epub:type="toc"><ol><li><a href="ch1.xhtml">Глава 1</a></li></ol></nav></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("ch1.xhtml"))
            zip.write("<html><body><p>Текст</p></body></html>".toByteArray())
            zip.closeEntry()
        }

        val parsed = EpubParser.parseEpub(tempZip, "Fallback")
        assertEquals(1, parsed.chapters.size)
        assertEquals("Глава 1", parsed.chapters[0].title)
    }
}
