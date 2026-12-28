package com.dollchestra.aperire.data.parser.mobi

import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.reader.BookSearchSnippetExtractor
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MobiArchiveTest {

    @Test
    fun `parses MOBI6 metadata cover pagebreak chapters recindex images and search`() {
        val chapter1 = "<html><body><h1>第一章</h1><p>你好，世界。</p><img recindex=\"00002\"/><a filepos=\"999999\">跳到第二章</a></body></html>"
        val pageBreak = "<mbp:pagebreak/>"
        val chapter2 = "<h1>第二章</h1><p>这是第二章正文内容，包含关键词星辰大海。</p>"
        val fullHtml = (chapter1 + pageBreak + chapter2).toByteArray(Charsets.UTF_8)

        val pngCover = minimalPngBytes()
        val jpgIllust = minimalJpegBytes()

        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = fullHtml.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fullName = "Fallback Title",
            exthRecords = listOf(
                100 to "张三".toByteArray(Charsets.UTF_8),
                101 to "测试出版社".toByteArray(Charsets.UTF_8),
                103 to "一部测试小说".toByteArray(Charsets.UTF_8),
                104 to "978-7-0000-0000-1".toByteArray(Charsets.UTF_8),
                503 to "银河铁道测试".toByteArray(Charsets.UTF_8),
                524 to "zh-CN".toByteArray(Charsets.UTF_8),
                201 to u32Bytes(0)
            )
        )

        val pdbBytes = buildPdb(
            name = "test_mobi6",
            records = listOf(record0, fullHtml, pngCover, jpgIllust)
        )

        BookArchiveOpener.openBytes(pdbBytes, "mobi").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "File Title", formatHint = "mobi")
            assertEquals("银河铁道测试", parsed.title)
            assertEquals("张三", parsed.author)
            assertEquals("测试出版社", parsed.publisher)
            assertEquals("zh-CN", parsed.language)
            assertEquals(BookFormat.MOBI.extension, parsed.format)
            assertEquals("images/res00001.png", parsed.coverPath)
            assertEquals(2, parsed.chapters.size)

            val ch0Html = archive.readText(parsed.chapters[0].primaryResourcePath)
            assertTrue(ch0Html.contains("""src="../images/res00002.jpg""""))
            assertTrue(ch0Html.contains("""href="part0001.xhtml""""))
            assertFalse(ch0Html.contains("mbp:pagebreak"))

            assertTrue(archive.hasEntry("images/res00001.png"))
            assertTrue(archive.hasEntry("images/res00002.jpg"))

            val pipeline = EpubChapterPipeline()
            val bundle = pipeline.processChapterBundle(
                archive = archive,
                bookId = 1L,
                targetPath = parsed.chapters[0].primaryResourcePath,
                chapters = parsed.chapters,
                resourcePrefix = "/books/test/"
            ).json
            assertTrue(bundle.contains("/books/test/images/res00002.jpg"))

            val matches = BookSearchSnippetExtractor.findMatchesInBlocks(
                chapterIndex = parsed.chapters[1].index,
                chapterTitle = parsed.chapters[1].title,
                blocks = archive.extractChapterBlocks(parsed.chapters[1]),
                query = "星辰大海",
                maxMatches = 10,
            )
            assertEquals(1, matches.size)
            assertTrue(matches[0].snippet.contains("星辰大海"))
        }
    }

    @Test
    fun `parses AZW file through MOBI container and preserves azw format`() {
        val html = "<html><body><h1>第一章</h1><p>AZW 测试正文。</p></body></html>".toByteArray(Charsets.UTF_8)
        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = html.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fullName = "AZW Test",
            exthRecords = listOf(
                100 to "AZW 作者".toByteArray(Charsets.UTF_8),
                201 to u32Bytes(0)
            )
        )
        val pdbBytes = buildPdb(name = "test_azw", records = listOf(record0, html, minimalPngBytes()))

        BookArchiveOpener.openBytes(pdbBytes, "azw").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "azw")
            assertEquals("AZW Test", parsed.title)
            assertEquals("AZW 作者", parsed.author)
            assertEquals(BookFormat.AZW.extension, parsed.format)
            assertEquals(1, parsed.chapters.size)
            assertTrue(archive.readText(parsed.chapters[0].primaryResourcePath).contains("AZW 测试正文"))
        }
    }

    @Test
    fun `rejects DRM protected MOBI files with BookDrmProtectedException`() {
        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = 10,
            textRecordCount = 1,
            encryptionType = 2,
            firstImageIndex = 2,
            fullName = "Encrypted Book"
        )
        val pdbBytes = buildPdb("drm_book", listOf(record0, "encrypted!".toByteArray()))

        try {
            BookArchiveOpener.openBytes(pdbBytes, "azw3").use { }
            fail("Expected BookDrmProtectedException")
        } catch (_: BookDrmProtectedException) {
            // Expected
        }
    }

    @Test
    fun `parses KF8 AZW3 with FDST SKEL FRAG NCX kindle links and obfuscated FONT`() {
        val skel0 = "<html><head><link rel=\"stylesheet\" href=\"kindle:flow:0001?mime=text/css\"/></head><body></body></html>"
        val skel1 = "<html><body></body></html>"
        val frag0 = "<div id=\"c1\"><h1>序章</h1><p>欢迎阅读 KF8。</p><img src=\"kindle:embed:0001\"/><a href=\"kindle:pos:fid:0001:off:0000\">下一章</a></div>"
        val frag1a = "<div id=\"c2\"><h1>第一章</h1><p>正文展开第一段。</p>"
        val frag1b = "<p>正文展开第二段。</p></div>"
        val cssFlow = "@import url(kindle:flow:0002?mime=text/css); @font-face { font-family: 'Custom'; src: url(kindle:embed:0002); } p { text-indent: 2em; }"
        val cssImported = "body { line-height: 1.6; }"

        val skel0Bytes = skel0.toByteArray(Charsets.UTF_8)
        val frag0Bytes = frag0.toByteArray(Charsets.UTF_8)
        val skel1Bytes = skel1.toByteArray(Charsets.UTF_8)
        val frag1aBytes = frag1a.toByteArray(Charsets.UTF_8)
        val frag1bBytes = frag1b.toByteArray(Charsets.UTF_8)
        val cssBytes = cssFlow.toByteArray(Charsets.UTF_8)
        val cssImportedBytes = cssImported.toByteArray(Charsets.UTF_8)

        // Real KF8 physical layout: each skeleton is immediately followed by its fragments
        val skel0Pos = 0
        val skel1Pos = skel0Bytes.size + frag0Bytes.size
        val flow0End = skel1Pos + skel1Bytes.size + frag1aBytes.size + frag1bBytes.size
        val flow1End = flow0End + cssBytes.size
        val flow2End = flow1End + cssImportedBytes.size

        val fullStream = skel0Bytes + frag0Bytes + skel1Bytes + frag1aBytes + frag1bBytes + cssBytes + cssImportedBytes

        // Cumulative insert offsets matching real KindleGen KF8 files
        val skel0Insert = skel0Pos + skel0.indexOf("</body>")
        val skel1InsertA = skel1Pos + skel1.indexOf("</body>")
        val skel1InsertB = skel1InsertA + frag1aBytes.size

        val fdstRecord = buildFdstRecord(listOf(0 to flow0End, flow0End to flow1End, flow1End to flow2End))
        val (skelHeader, skelData) = buildSimpleIndx(
            tagDefs = listOf(
                Triple(1, 1, 0x01), // chunkCount
                Triple(6, 2, 0x02)  // [start, length]
            ),
            entries = listOf(
                "SKEL0000000000" to mapOf(1 to listOf(1), 6 to listOf(skel0Pos, skel0Bytes.size)),
                "SKEL0000000001" to mapOf(1 to listOf(2), 6 to listOf(skel1Pos, skel1Bytes.size))
            )
        )
        val (fragHeader, fragData) = buildSimpleIndx(
            tagDefs = listOf(
                Triple(6, 2, 0x01) // [relOffsetFromSkelEnd, length]
            ),
            entries = listOf(
                skel0Insert.toString().padStart(10, '0') to mapOf(6 to listOf(0, frag0Bytes.size)),
                skel1InsertA.toString().padStart(10, '0') to mapOf(6 to listOf(0, frag1aBytes.size)),
                skel1InsertB.toString().padStart(10, '0') to mapOf(6 to listOf(frag1aBytes.size, frag1bBytes.size))
            )
        )
        val (ncxHeader, ncxData, ncxCncx) = buildNcxIndx(
            listOf(
                NcxSpec(label = "序章", depth = 0, fid = 0),
                NcxSpec(label = "第一章", depth = 1, fid = 1)
            )
        )

        // Records layout:
        // 0: Header
        // 1: Text stream
        // 2: Image (resId 1 -> kindle:embed:0001)
        // 3: Obfuscated FONT (resId 2 -> kindle:embed:0002)
        // 4: FDST
        // 5, 6: SKEL header + data
        // 7, 8: FRAG header + data
        // 9, 10, 11: NCX header + data + CNCX
        val rawFontPayload = byteArrayOf('O'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 'O'.code.toByte(), 1, 2, 3, 4)
        val fontRecord = buildObfuscatedFontRecord(rawFontPayload, xorKey = byteArrayOf(0x5A, 0x3C, 0x1F, 0x7E))

        val record0 = buildMobiHeaderRecord(
            fileVersion = 8,
            compression = 1,
            textLength = fullStream.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fdstIndex = 4,
            fdstCount = 2,
            skeletonIndex = 5,
            fragmentIndex = 7,
            ncxIndex = 9,
            fullName = "KF8 Test Book",
            exthRecords = listOf(
                100 to "Author KF8".toByteArray(Charsets.UTF_8),
                201 to u32Bytes(0)
            )
        )

        val pdbBytes = buildPdb(
            name = "test_kf8",
            records = listOf(
                record0,
                fullStream,
                minimalPngBytes(),
                fontRecord,
                fdstRecord,
                skelHeader,
                skelData,
                fragHeader,
                fragData,
                ncxHeader,
                ncxData,
                ncxCncx
            )
        )

        BookArchiveOpener.openBytes(pdbBytes, "azw3").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "azw3")
            assertEquals("KF8 Test Book", parsed.title)
            assertEquals("Author KF8", parsed.author)
            assertEquals(BookFormat.AZW3.extension, parsed.format)
            assertEquals(2, parsed.chapters.size)
            assertEquals("序章", parsed.chapters[0].title)
            assertEquals("第一章", parsed.chapters[1].title)

            // Verify nested NCX TOC tree
            assertEquals(1, parsed.tocTree.size)
            assertEquals("序章", parsed.tocTree[0].title)
            assertEquals(0, parsed.tocTree[0].targetChapterIndex)
            assertEquals(1, parsed.tocTree[0].children.size)
            assertEquals("第一章", parsed.tocTree[0].children[0].title)
            assertEquals(1, parsed.tocTree[0].children[0].targetChapterIndex)

            // Verify rewritten HTML links & multi-fragment cumulative assembly
            val ch0 = archive.readText("text/part0000.xhtml")
            assertTrue(ch0.contains("""href="../styles/flow0001.css""""))
            assertTrue(ch0.contains("""src="../images/res00001.png""""))
            assertTrue(ch0.contains("""href="part0001.xhtml""""))
            assertTrue(ch0.contains("欢迎阅读 KF8"))
            val ch1 = archive.readText("text/part0001.xhtml")
            assertTrue(ch1.contains("正文展开第一段"))
            assertTrue(ch1.contains("正文展开第二段"))
            assertTrue(ch1.indexOf("正文展开第二段") < ch1.indexOf("</body>"))

            // Verify rewritten CSS @import flow & font URL & de-obfuscated font bytes
            val css = archive.readText("styles/flow0001.css")
            assertTrue(css.contains("@import url(flow0002.css);"))
            assertTrue(css.contains("../fonts/res00002.otf"))
            val decodedFont = archive.readBytes("fonts/res00002.otf")
            assertEquals("OTTO", String(decodedFont, 0, 4, Charsets.ISO_8859_1))
            assertEquals(rawFontPayload.size, decodedFont.size)
        }
    }

    @Test
    fun `Combo MOBI6 plus KF8 automatically selects KF8 section and shared cover`() {
        val mobi6Text = "<html><body><p>Legacy MOBI6 stream</p></body></html>".toByteArray(Charsets.UTF_8)
        val kf8Text = "<html><body><h1>KF8 Preferred</h1><img src=\"kindle:embed:0001\"/></body></html>".toByteArray(Charsets.UTF_8)
        val fdst = buildFdstRecord(listOf(0 to kf8Text.size))

        // Records:
        // 0: MOBI6 header (EXTH 121 -> boundary = 4)
        // 1: MOBI6 text
        // 2: Shared PNG cover (firstImageIndex = 2)
        // 3: BOUNDARY marker
        // 4: KF8 header (fdstIndex = 2 relative to record 4 -> record 6)
        // 5: KF8 text
        // 6: KF8 FDST
        val mobi6Header = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = mobi6Text.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fullName = "Combo Book",
            exthRecords = listOf(
                100 to "Combo Author".toByteArray(Charsets.UTF_8),
                121 to u32Bytes(4),
                201 to u32Bytes(0)
            )
        )
        val kf8Header = buildMobiHeaderRecord(
            fileVersion = 8,
            compression = 1,
            textLength = kf8Text.size,
            textRecordCount = 1,
            firstImageIndex = -1,
            fdstIndex = 2,
            fdstCount = 1,
            fullName = "Combo Book KF8"
        )

        val pdb = buildPdb(
            name = "combo",
            records = listOf(
                mobi6Header,
                mobi6Text,
                minimalPngBytes(),
                "BOUNDARY".toByteArray(Charsets.ISO_8859_1),
                kf8Header,
                kf8Text,
                fdst
            )
        )

        BookArchiveOpener.openBytes(pdb, "mobi").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "mobi")
            assertEquals("Combo Author", parsed.author)
            assertEquals("images/res00001.png", parsed.coverPath)
            val html = archive.readText(parsed.chapters[0].primaryResourcePath)
            assertTrue(html.contains("KF8 Preferred"))
            assertTrue(html.contains("""src="../images/res00001.png""""))
            assertNotNull(archive.readBytesOrNull("images/res00001.png"))
        }
    }

    @Test
    fun `merges KF8 mid-chapter illustrations and front-matter color inserts while isolating cover`() {
        val skel0 = "<html><body><img src=\"kindle:embed:0001\"/></body></html>" // Cover
        val skel1 = "<html><body><img src=\"kindle:embed:0002\"/></body></html>" // Color insert 1
        val skel2 = "<html><body><img src=\"kindle:embed:0002\"/></body></html>" // Color insert 2
        val skel3 = "<html><body><h1>第1話</h1><p>前半正文。</p></body></html>" // Ch1 start (in TOC)
        val skel4 = "<html><body><img src=\"kindle:embed:0002\"/></body></html>" // Ch1 illustration
        val skel5 = "<html><body><p>後半正文。</p></body></html>" // Ch1 continuation
        val skel6 = "<html><body><h1>第2話</h1><p>第二章正文。</p></body></html>" // Ch2 (in TOC)

        val rawParts = listOf(skel0, skel1, skel2, skel3, skel4, skel5, skel6).map { it.toByteArray(Charsets.UTF_8) }
        val streamBuf = ByteArrayOutputStream()
        val offsets = IntArray(rawParts.size)
        for ((i, bytes) in rawParts.withIndex()) {
            offsets[i] = streamBuf.size()
            streamBuf.write(bytes)
        }
        val fullStream = streamBuf.toByteArray()
        val fdst = buildFdstRecord(listOf(0 to fullStream.size))

        val (skelHeader, skelData) = buildSimpleIndx(
            tagDefs = listOf(Triple(1, 1, 0x01), Triple(6, 2, 0x02)),
            entries = rawParts.mapIndexed { idx, bytes ->
                "SKEL${idx.toString().padStart(10, '0')}" to mapOf(
                    1 to listOf(1),
                    6 to listOf(offsets[idx], bytes.size)
                )
            }
        )
        val (fragHeader, fragData) = buildSimpleIndx(
            tagDefs = listOf(Triple(6, 2, 0x01)),
            entries = rawParts.mapIndexed { idx, _ ->
                offsets[idx].toString().padStart(10, '0') to mapOf(6 to listOf(0, 0))
            }
        )
        val (ncxHeader, ncxData, ncxCncx) = buildNcxIndx(
            listOf(
                NcxSpec(label = "第1話", depth = 0, fid = 3),
                NcxSpec(label = "第2話", depth = 0, fid = 6)
            )
        )

        val record0 = buildMobiHeaderRecord(
            fileVersion = 8,
            compression = 1,
            textLength = fullStream.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fdstIndex = 4,
            fdstCount = 1,
            skeletonIndex = 5,
            fragmentIndex = 7,
            ncxIndex = 9,
            fullName = "Light Novel KF8",
            exthRecords = listOf(201 to u32Bytes(0))
        )

        val pdb = buildPdb(
            name = "ln_kf8",
            records = listOf(
                record0,
                fullStream,
                minimalPngBytes(),
                minimalJpegBytes(),
                fdst,
                skelHeader,
                skelData,
                fragHeader,
                fragData,
                ncxHeader,
                ncxData,
                ncxCncx
            )
        )

        BookArchiveOpener.openBytes(pdb, "azw3").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "azw3")
            // 7 physical sections -> 4 logical chapters: Cover (0), Front-matter inserts (1..2), 第1話 (3..5), 第2話 (6)
            assertEquals(4, parsed.chapters.size)

            assertTrue(parsed.chapters[0].isCover)
            assertEquals(listOf("text/part0000.xhtml"), parsed.chapters[0].resourcePaths)

            assertFalse(parsed.chapters[1].isCover)
            assertEquals(listOf("text/part0001.xhtml", "text/part0002.xhtml"), parsed.chapters[1].resourcePaths)

            assertEquals("第1話", parsed.chapters[2].title)
            assertEquals(
                listOf("text/part0003.xhtml", "text/part0004.xhtml", "text/part0005.xhtml"),
                parsed.chapters[2].resourcePaths
            )

            assertEquals("第2話", parsed.chapters[3].title)
            assertEquals(listOf("text/part0006.xhtml"), parsed.chapters[3].resourcePaths)

            // Verify TOC target indices were remapped from physical (3, 6) to logical (2, 3)
            assertEquals(2, parsed.tocTree.size)
            assertEquals(2, parsed.tocTree[0].targetChapterIndex)
            assertEquals(3, parsed.tocTree[1].targetChapterIndex)

            // Verify EpubChapterPipeline seamlessly merges all 3 parts of 第1話 into one bundle
            val pipeline = EpubChapterPipeline()
            val bundle = pipeline.processChapterBundle(
                archive = archive,
                bookId = 42L,
                targetPath = parsed.chapters[2].primaryResourcePath,
                chapters = parsed.chapters,
                resourcePrefix = "/books/ln/",
                resolvedChapter = parsed.chapters[2]
            ).json
            assertTrue(bundle.contains("前半正文"))
            assertTrue(bundle.contains("/books/ln/images/res00002.jpg"))
            assertTrue(bundle.contains("後半正文"))
        }
    }

    @Test
    fun `merges standalone image slices in TOC-less MOBI6 into preceding chapter`() {
        val html = "<html><body><h1>第一章</h1><p>开头正文</p><mbp:pagebreak/><p><img recindex=\"00001\"/></p><mbp:pagebreak/><p>后续正文</p></body></html>"
        val textBytes = html.toByteArray(Charsets.UTF_8)
        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = textBytes.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fullName = "No TOC MOBI6"
        )
        val pdb = buildPdb("no_toc", listOf(record0, textBytes, minimalJpegBytes()))

        BookArchiveOpener.openBytes(pdb, "mobi").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "mobi")
            // Image-only slice merges into ch0 instead of becoming a standalone 1-image chapter
            assertEquals(2, parsed.chapters.size)
            assertEquals("第一章", parsed.chapters[0].title)
            assertEquals(listOf("text/part0000.xhtml", "text/part0001.xhtml"), parsed.chapters[0].resourcePaths)
            assertEquals(listOf("text/part0002.xhtml"), parsed.chapters[1].resourcePaths)
        }
    }

    @Test
    fun `rewrites KF8 SVG image flows with data uri and normalizes viewBox intrinsic dimensions`() {
        val html = "<html><body>" +
            "<img src=\"kindle:flow:0001?mime=image/svg+xml\"/>" +
            "<img src=\"kindle:flow:0002?mime=image/svg+xml\"/>" +
            "<img src=\"kindle:flow:0003?mime=image/svg+xml\"/>" +
            "</body></html>"
        val svgNoDims = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 100 100\">" +
            "<image xlink:href=\"kindle:embed:0001\"/></svg>"
        val svgPercent = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100%\" height=\"100%\" " +
            "viewBox=\"0 0 1443 2048\"><image width=\"1443\" height=\"2048\" xlink:href=\"kindle:embed:0001\"/></svg>"
        val svgExplicit = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"640\" height=\"480\" " +
            "viewBox=\"0 0 1280 960\"><image xlink:href=\"kindle:embed:0001\"/></svg>"
        val htmlBytes = html.toByteArray(Charsets.UTF_8)
        val svg1Bytes = svgNoDims.toByteArray(Charsets.UTF_8)
        val svg2Bytes = svgPercent.toByteArray(Charsets.UTF_8)
        val svg3Bytes = svgExplicit.toByteArray(Charsets.UTF_8)
        val s1Start = htmlBytes.size
        val s2Start = s1Start + svg1Bytes.size
        val s3Start = s2Start + svg2Bytes.size
        val stream = htmlBytes + svg1Bytes + svg2Bytes + svg3Bytes
        val fdst = buildFdstRecord(
            listOf(
                0 to s1Start,
                s1Start to s2Start,
                s2Start to s3Start,
                s3Start to stream.size
            )
        )

        val record0 = buildMobiHeaderRecord(
            fileVersion = 8,
            compression = 1,
            textLength = stream.size,
            textRecordCount = 1,
            firstImageIndex = 2,
            fdstIndex = 3,
            fdstCount = 4,
            fullName = "SVG Flow Book"
        )
        val pdb = buildPdb("svg_flow", listOf(record0, stream, minimalPngBytes(), fdst))

        BookArchiveOpener.openBytes(pdb, "azw3").use { archive ->
            val ch0 = archive.readText("text/part0000.xhtml")
            assertTrue(ch0.contains("""src="../flows/flow0001.svg""""))
            assertTrue(archive.hasEntry("flows/flow0001.svg"))

            val svg1Out = archive.readText("flows/flow0001.svg")
            assertTrue(svg1Out.contains("data:image/png;base64,"))
            assertFalse(svg1Out.contains("kindle:embed:"))
            assertTrue(svg1Out.contains("""width="100""""))
            assertTrue(svg1Out.contains("""height="100""""))

            val svg2Out = archive.readText("flows/flow0002.svg")
            assertTrue(svg2Out.contains("""width="1443""""))
            assertTrue(svg2Out.contains("""height="2048""""))
            assertFalse(svg2Out.contains("100%"))

            val svg3Out = archive.readText("flows/flow0003.svg")
            assertTrue(svg3Out.contains("""width="640""""))
            assertTrue(svg3Out.contains("""height="480""""))
        }
    }

    @Test
    fun `decodes MOBI6 with Windows-1251 encoding for Russian text and metadata`() {
        val cp1251 = java.nio.charset.Charset.forName("windows-1251")
        val html = "<html><body><h1>Глава 1</h1><p>Привет, магистратура!</p></body></html>"
        val htmlBytes = html.toByteArray(cp1251)
        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = htmlBytes.size,
            textRecordCount = 1,
            encoding = 1251,
            fullName = "Русская книга",
            exthRecords = listOf(100 to "Иван Иванов".toByteArray(cp1251))
        )
        val pdb = buildPdb("ru_mobi", listOf(record0, htmlBytes))

        BookArchiveOpener.openBytes(pdb, "mobi").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "mobi")
            assertEquals("Русская книга", parsed.title)
            assertEquals("Иван Иванов", parsed.author)
            val chHtml = archive.readText(parsed.chapters[0].primaryResourcePath)
            assertTrue(chHtml.contains("Привет, магистратура!"))
            assertEquals(
                1,
                BookSearchSnippetExtractor.findMatchesInBlocks(
                    chapterIndex = parsed.chapters[0].index,
                    chapterTitle = parsed.chapters[0].title,
                    blocks = archive.extractChapterBlocks(parsed.chapters[0]),
                    query = "магистратура",
                ).size
            )
        }
    }

    @Test
    fun `extracts primary-writing-mode and page-progression-direction from EXTH 525 and 527`() {
        val html = "<html><body><p>縦書き本文</p></body></html>"
        val htmlBytes = html.toByteArray(Charsets.UTF_8)
        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = 1,
            textLength = htmlBytes.size,
            textRecordCount = 1,
            fullName = "Vertical Book",
            exthRecords = listOf(
                524 to "ja".toByteArray(Charsets.UTF_8),
                525 to "vertical-rl".toByteArray(Charsets.UTF_8),
                527 to "rtl".toByteArray(Charsets.UTF_8)
            )
        )
        val pdb = buildPdb("vrtl_mobi", listOf(record0, htmlBytes))

        BookArchiveOpener.openBytes(pdb, "azw3").use { archive ->
            val parsed = archive.parseBook(fallbackTitle = "Fallback", formatHint = "azw3")
            assertEquals("ja", parsed.language)
            assertEquals("vertical-rl", parsed.primaryWritingMode)
            assertEquals("rtl", parsed.pageProgressionDirection)
        }
    }

    // region Synthetic PDB / MOBI / INDX Builders

    private data class NcxSpec(val label: String, val depth: Int, val fid: Int)

    private fun buildPdb(name: String, records: List<ByteArray>): ByteArray {
        val headerSize = 78 + records.size * 8
        val out = ByteArrayOutputStream()
        val header = ByteArray(headerSize)
        val nameBytes = name.toByteArray(Charsets.ISO_8859_1)
        System.arraycopy(nameBytes, 0, header, 0, minOf(31, nameBytes.size))
        System.arraycopy("BOOK".toByteArray(Charsets.ISO_8859_1), 0, header, 60, 4)
        System.arraycopy("MOBI".toByteArray(Charsets.ISO_8859_1), 0, header, 64, 4)
        writeU16BE(header, 76, records.size)

        var offset = headerSize
        for ((i, rec) in records.withIndex()) {
            writeU32BE(header, 78 + i * 8, offset.toLong())
            offset += rec.size
        }
        out.write(header)
        for (rec in records) {
            out.write(rec)
        }
        return out.toByteArray()
    }

    private fun buildMobiHeaderRecord(
        fileVersion: Int,
        compression: Int,
        textLength: Int,
        textRecordCount: Int,
        encryptionType: Int = 0,
        firstImageIndex: Int = -1,
        fdstIndex: Int = -1,
        fdstCount: Int = 0,
        ncxIndex: Int = -1,
        fragmentIndex: Int = -1,
        skeletonIndex: Int = -1,
        encoding: Int = 65001,
        fullName: String,
        exthRecords: List<Pair<Int, ByteArray>> = emptyList()
    ): ByteArray {
        val mobiHeaderLen = 248
        val charset = when (encoding) {
            1251 -> java.nio.charset.Charset.forName("windows-1251")
            1252 -> java.nio.charset.Charset.forName("windows-1252")
            else -> Charsets.UTF_8
        }
        val exthBytes = if (exthRecords.isNotEmpty()) buildExth(exthRecords) else ByteArray(0)
        val fullNameBytes = fullName.toByteArray(charset)
        val fullNameOffset = 16 + mobiHeaderLen + exthBytes.size

        val rec = ByteArray(fullNameOffset + fullNameBytes.size + 4)
        writeU16BE(rec, 0, compression)
        writeU32BE(rec, 4, textLength.toLong())
        writeU16BE(rec, 8, textRecordCount)
        writeU16BE(rec, 10, 4096)
        writeU16BE(rec, 12, encryptionType)

        System.arraycopy("MOBI".toByteArray(Charsets.ISO_8859_1), 0, rec, 16, 4)
        writeU32BE(rec, 20, mobiHeaderLen.toLong())
        writeU32BE(rec, 24, 2L)
        writeU32BE(rec, 28, encoding.toLong())
        writeU32BE(rec, 32, 123456L)
        writeU32BE(rec, 36, fileVersion.toLong())
        writeU32BE(rec, 80, (textRecordCount + 1).toLong())
        writeU32BE(rec, 84, fullNameOffset.toLong())
        writeU32BE(rec, 88, fullNameBytes.size.toLong())
        writeU32BE(rec, 92, 0x0804L)
        writeOptionalU32BE(rec, 108, firstImageIndex)
        writeU32BE(rec, 128, if (exthBytes.isNotEmpty()) 0x40L else 0L)
        if (fileVersion >= 8) {
            writeOptionalU32BE(rec, 192, fdstIndex)
            writeU32BE(rec, 196, fdstCount.toLong())
        }
        writeU16BE(rec, 242, 0)
        writeOptionalU32BE(rec, 244, ncxIndex)
        if (fileVersion >= 8) {
            writeOptionalU32BE(rec, 248, fragmentIndex)
            writeOptionalU32BE(rec, 252, skeletonIndex)
        }
        if (exthBytes.isNotEmpty()) {
            System.arraycopy(exthBytes, 0, rec, 16 + mobiHeaderLen, exthBytes.size)
        }
        System.arraycopy(fullNameBytes, 0, rec, fullNameOffset, fullNameBytes.size)
        return rec
    }

    private fun buildExth(records: List<Pair<Int, ByteArray>>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((type, payload) in records) {
            body.write(u32Bytes(type))
            body.write(u32Bytes(payload.size + 8))
            body.write(payload)
        }
        val bodyBytes = body.toByteArray()
        val rawLen = 12 + bodyBytes.size
        val paddedLen = (rawLen + 3) and 3.inv()
        val out = ByteArray(paddedLen)
        System.arraycopy("EXTH".toByteArray(Charsets.ISO_8859_1), 0, out, 0, 4)
        writeU32BE(out, 4, paddedLen.toLong())
        writeU32BE(out, 8, records.size.toLong())
        System.arraycopy(bodyBytes, 0, out, 12, bodyBytes.size)
        return out
    }

    private fun buildFdstRecord(flows: List<Pair<Int, Int>>): ByteArray {
        val rec = ByteArray(12 + flows.size * 8)
        System.arraycopy("FDST".toByteArray(Charsets.ISO_8859_1), 0, rec, 0, 4)
        writeU32BE(rec, 4, 12L)
        writeU32BE(rec, 8, flows.size.toLong())
        for ((i, pair) in flows.withIndex()) {
            writeU32BE(rec, 12 + i * 8, pair.first.toLong())
            writeU32BE(rec, 12 + i * 8 + 4, pair.second.toLong())
        }
        return rec
    }

    private fun buildSimpleIndx(
        tagDefs: List<Triple<Int, Int, Int>>,
        entries: List<Pair<String, Map<Int, List<Int>>>>,
        numCncx: Int = 0
    ): Pair<ByteArray, ByteArray> {
        val headerLen = 64
        val tagxLen = 12 + (tagDefs.size + 1) * 4
        val header = ByteArray(headerLen + tagxLen)
        System.arraycopy("INDX".toByteArray(Charsets.ISO_8859_1), 0, header, 0, 4)
        writeU32BE(header, 4, headerLen.toLong())
        writeU32BE(header, 24, 1L) // 1 data record
        writeU32BE(header, 28, 65001L)
        writeU32BE(header, 52, numCncx.toLong())

        System.arraycopy("TAGX".toByteArray(Charsets.ISO_8859_1), 0, header, headerLen, 4)
        writeU32BE(header, headerLen + 4, tagxLen.toLong())
        writeU32BE(header, headerLen + 8, 1L) // 1 control byte
        var p = headerLen + 12
        for ((tagId, numVals, mask) in tagDefs) {
            header[p] = tagId.toByte()
            header[p + 1] = numVals.toByte()
            header[p + 2] = mask.toByte()
            header[p + 3] = 0
            p += 4
        }
        header[p + 3] = 1 // EOF tag

        val dataHeaderLen = 32
        val body = ByteArrayOutputStream()
        val offsets = IntArray(entries.size)
        for ((idx, item) in entries.withIndex()) {
            offsets[idx] = dataHeaderLen + body.size()
            val (name, tags) = item
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            body.write(nameBytes.size)
            body.write(nameBytes)

            var control = 0
            val valsBuf = ByteArrayOutputStream()
            for ((tagId, numVals, mask) in tagDefs) {
                val values = tags[tagId] ?: continue
                val shift = Integer.numberOfTrailingZeros(mask)
                val countUnits = (values.size / numVals).coerceAtLeast(1)
                control = control or ((countUnits shl shift) and mask)
                for (v in values) {
                    writeForwardVwi(valsBuf, v)
                }
            }
            body.write(control)
            body.write(valsBuf.toByteArray())
        }
        val bodyBytes = body.toByteArray()
        val idxtOffset = dataHeaderLen + bodyBytes.size
        val data = ByteArray(idxtOffset + 4 + entries.size * 2)
        System.arraycopy("INDX".toByteArray(Charsets.ISO_8859_1), 0, data, 0, 4)
        writeU32BE(data, 4, dataHeaderLen.toLong())
        writeU32BE(data, 20, idxtOffset.toLong())
        writeU32BE(data, 24, entries.size.toLong())
        System.arraycopy(bodyBytes, 0, data, dataHeaderLen, bodyBytes.size)
        System.arraycopy("IDXT".toByteArray(Charsets.ISO_8859_1), 0, data, idxtOffset, 4)
        for (i in offsets.indices) {
            writeU16BE(data, idxtOffset + 4 + i * 2, offsets[i])
        }
        return Pair(header, data)
    }

    private fun buildNcxIndx(specs: List<NcxSpec>): Triple<ByteArray, ByteArray, ByteArray> {
        val cncxBuf = ByteArrayOutputStream()
        val entries = ArrayList<Pair<String, Map<Int, List<Int>>>>(specs.size)
        for ((idx, spec) in specs.withIndex()) {
            val labelOffset = cncxBuf.size()
            val labelBytes = spec.label.toByteArray(Charsets.UTF_8)
            writeForwardVwi(cncxBuf, labelBytes.size)
            cncxBuf.write(labelBytes)
            entries.add(
                idx.toString().padStart(4, '0') to mapOf(
                    3 to listOf(labelOffset),
                    4 to listOf(spec.depth),
                    6 to listOf(spec.fid, 0)
                )
            )
        }
        val (hdr, data) = buildSimpleIndx(
            tagDefs = listOf(
                Triple(3, 1, 0x01), // label CNCX offset
                Triple(4, 1, 0x02), // depth
                Triple(6, 2, 0x04)  // [fid, off]
            ),
            entries = entries,
            numCncx = 1
        )
        return Triple(hdr, data, cncxBuf.toByteArray())
    }

    private fun buildObfuscatedFontRecord(rawFont: ByteArray, xorKey: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(rawFont)
        deflater.finish()
        val compressedBuf = ByteArrayOutputStream()
        val tmp = ByteArray(256)
        while (!deflater.finished()) {
            val n = deflater.deflate(tmp)
            if (n > 0) compressedBuf.write(tmp, 0, n)
        }
        deflater.end()
        val payload = compressedBuf.toByteArray()
        for (i in payload.indices) {
            payload[i] = (payload[i].toInt() xor xorKey[i % xorKey.size].toInt()).toByte()
        }
        val keyStart = 24
        val dataStart = keyStart + xorKey.size
        val rec = ByteArray(dataStart + payload.size)
        System.arraycopy("FONT".toByteArray(Charsets.ISO_8859_1), 0, rec, 0, 4)
        writeU32BE(rec, 4, rawFont.size.toLong())
        writeU32BE(rec, 8, 0x03L) // zlib + xor
        writeU32BE(rec, 12, dataStart.toLong())
        writeU32BE(rec, 16, xorKey.size.toLong())
        writeU32BE(rec, 20, keyStart.toLong())
        System.arraycopy(xorKey, 0, rec, keyStart, xorKey.size)
        System.arraycopy(payload, 0, rec, dataStart, payload.size)
        return rec
    }

    private fun minimalPngBytes(): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01
    )

    private fun minimalJpegBytes(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01
    )

    private fun writeForwardVwi(out: ByteArrayOutputStream, value: Int) {
        val bytes = ArrayList<Int>(4)
        var v = value
        bytes.add((v and 0x7F) or 0x80)
        v = v ushr 7
        while (v > 0) {
            bytes.add(v and 0x7F)
            v = v ushr 7
        }
        for (i in bytes.size - 1 downTo 0) {
            out.write(bytes[i])
        }
    }

    private fun u32Bytes(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte()
    )

    private fun writeU16BE(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeU32BE(dst: ByteArray, offset: Int, value: Long) {
        dst[offset] = ((value ushr 24) and 0xFF).toByte()
        dst[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        dst[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 3] = (value and 0xFF).toByte()
    }

    private fun writeOptionalU32BE(dst: ByteArray, offset: Int, value: Int) {
        writeU32BE(dst, offset, if (value < 0) 0xFFFF_FFFFL else value.toLong())
    }

    // endregion
}
