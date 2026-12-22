package com.dollchestra.aperire.data.parser.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.book.Chapter
import java.security.MessageDigest
import java.text.Normalizer

class EpubArchiveTest {

    @Test
    fun testFiltersMacOsAndHiddenFiles() {
        val tempZip = File.createTempFile("test_hidden_files_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.xhtml"))
            zip.write("<html><body>Valid</body></html>".toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("__MACOSX/content.xhtml"))
            zip.write("junk".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/._chapter.xhtml"))
            zip.write("resource fork".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/.DS_Store"))
            zip.write("mac ds".toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertTrue("正常条目应被索引", archive.hasEntry("content.xhtml"))
            assertFalse("__MACOSX 条目应被过滤", archive.hasEntry("__MACOSX/content.xhtml"))
            assertFalse("._ 条目应被过滤", archive.hasEntry("Text/._chapter.xhtml"))
            assertFalse(".DS_Store 应被过滤", archive.hasEntry("Text/.DS_Store"))
        }
    }

    @Test
    fun testCharsetHealingForGb18030AndShiftJis() {
        val tempZip = File.createTempFile("test_charset_heal_", ".epub").apply { deleteOnExit() }
        val gbText = "这是简体中文轻小说正文内容"
        val gbBytes = gbText.toByteArray(Charset.forName("GB18030"))

        val sjisHtml = """<?xml version="1.0" encoding="Shift_JIS"?><html><body>これは日本語のライトノベル本文です</body></html>"""
        val sjisBytes = sjisHtml.toByteArray(Charset.forName("Shift-JIS"))

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            // 未显式声明编码的 GB18030 文件，触发 UTF-8 REPORT 抛出异常后真实降级至 GB18030 自愈
            zip.putNextEntry(ZipEntry("Text/gbk_chapter.xhtml"))
            zip.write(gbBytes)
            zip.closeEntry()

            // 声明了 Shift_JIS 的日文轻小说章节，由 detectEncoding 智能探测并严苛解码
            zip.putNextEntry(ZipEntry("Text/sjis_chapter.xhtml"))
            zip.write(sjisBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val decodedGb = archive.readText("Text/gbk_chapter.xhtml")
            assertEquals("GB18030 文本应被成功自愈解码", gbText, decodedGb)

            val decodedSjis = archive.readText("Text/sjis_chapter.xhtml")
            assertEquals("Shift-JIS 文本应被成功探测与解码", sjisHtml, decodedSjis)
        }
    }

    @Test
    fun testCharsetHealingForWindows1251Koi8RAndWindows1252WithoutDeclaration() {
        val tempZip = File.createTempFile("test_charset_cyrillic_latin_", ".epub").apply { deleteOnExit() }
        val ruHtml = "<html><body><p>Привет, мир! В магистратуре изучают классическую литературу.</p></body></html>"
        val frHtml = "<html><body><p>Café résumé naïve — “Über” et déjà vu en été.</p></body></html>"

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/ru1251.xhtml"))
            zip.write(ruHtml.toByteArray(Charset.forName("windows-1251")))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/ru_koi8r.xhtml"))
            zip.write(ruHtml.toByteArray(Charset.forName("KOI8-R")))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/fr1252.xhtml"))
            zip.write(frHtml.toByteArray(Charset.forName("windows-1252")))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertEquals(ruHtml, archive.readText("Text/ru1251.xhtml"))
            assertEquals(ruHtml, archive.readText("Text/ru_koi8r.xhtml"))
            assertEquals(frHtml, archive.readText("Text/fr1252.xhtml"))
        }
    }

    @Test
    fun testLargeIllustrationCacheRetention() {
        val tempZip = File.createTempFile("test_lru_large_image_", ".epub").apply { deleteOnExit() }
        // 构造一个 2MB 的高清彩插虚拟二进制数据
        val dummyImageBytes = ByteArray(2 * 1024 * 1024) { (it % 128).toByte() }

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Images/color_spread.jpg"))
            zip.write(dummyImageBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val firstRead = archive.readBytes("Images/color_spread.jpg")
            assertEquals(2 * 1024 * 1024, firstRead.size)

            // 第二次读取应直接命中内存热缓存（同引用）
            val secondRead = archive.readBytes("Images/color_spread.jpg")
            assertTrue("第二次读取应命中内存缓存", firstRead === secondRead)
        }
    }

    @Test
    fun testReadTextPrefixMidUtf8CharDoesNotFallbackToGb18030() {
        val tempZip = File.createTempFile("test_prefix_utf8_cut_", ".epub").apply { deleteOnExit() }
        val html = "<html><body><p>这是一段标准的UTF-8中文正文内容</p></body></html>"
        val utf8Bytes = html.toByteArray(Charsets.UTF_8)

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/ch1.xhtml"))
            zip.write(utf8Bytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            // “这”在偏移 15..17 (3 字节)，在偏移 16 和 17 处截断处于汉字内部
            val prefixCut1 = archive.readTextPrefix("Text/ch1.xhtml", maxBytes = 16)
            assertEquals("<html><body><p>", prefixCut1)

            val prefixCut2 = archive.readTextPrefix("Text/ch1.xhtml", maxBytes = 17)
            assertEquals("<html><body><p>", prefixCut2)

            val prefixFullChar = archive.readTextPrefix("Text/ch1.xhtml", maxBytes = 18)
            assertEquals("<html><body><p>这", prefixFullChar)
        }
    }

    @Test
    fun testCloseIsIdempotentAndForbidsSubsequentRead() {
        val tempZip = File.createTempFile("test_close_idempotent_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.xhtml"))
            zip.write("<html><body>Test</body></html>".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val archive = EpubArchive.open(tempZip)
        assertTrue(archive.hasEntry("content.xhtml"))
        assertEquals("<html><body>Test</body></html>", archive.readText("content.xhtml"))

        archive.close()
        archive.close()
        archive.close()

        try {
            archive.readBytes("content.xhtml")
            fail("关闭后读取字节数组必须抛出 IllegalStateException")
        } catch (_: IllegalStateException) {
        }

        try {
            archive.readText("content.xhtml")
            fail("关闭后读取文本必须抛出 IllegalStateException")
        } catch (_: IllegalStateException) {
        }

        try {
            archive.hasEntry("content.xhtml")
            fail("关闭后检查条目必须抛出 IllegalStateException")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun testStrictCharsetWaterfallBOMDetection() {
        val tempZip = File.createTempFile("test_bom_detection_", ".epub").apply { deleteOnExit() }
        val utf8WithBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "UTF-8 带 BOM 正文".toByteArray(Charsets.UTF_8)
        val utf16BeWithBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "UTF-16BE 文本".toByteArray(Charsets.UTF_16BE)
        val utf16LeWithBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "UTF-16LE 文本".toByteArray(Charsets.UTF_16LE)

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/utf8_bom.xhtml"))
            zip.write(utf8WithBom)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/utf16_be.xhtml"))
            zip.write(utf16BeWithBom)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/utf16_le.xhtml"))
            zip.write(utf16LeWithBom)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertEquals("UTF-8 带 BOM 正文", archive.readText("Text/utf8_bom.xhtml"))
            assertEquals("UTF-16BE 文本", archive.readText("Text/utf16_be.xhtml"))
            assertEquals("UTF-16LE 文本", archive.readText("Text/utf16_le.xhtml"))
        }
    }

    @Test
    fun testStrictCharsetWaterfallFailsFastOnCorruptedBytes() {
        val tempZip = File.createTempFile("test_corrupt_bytes_", ".epub").apply { deleteOnExit() }
        val corruptBytes = byteArrayOf(0x81.toByte(), 0x30.toByte(), 0x81.toByte())

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/corrupted.xhtml"))
            zip.write(corruptBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            try {
                archive.readText("Text/corrupted.xhtml")
                fail("无法解码的损坏文本必须抛出 EpubEncodingException，杜绝静默产生乱码")
            } catch (e: EpubEncodingException) {
                assertEquals("Text/corrupted.xhtml", e.entryPath)
            }

            assertNull(archive.readTextOrNull("Text/corrupted.xhtml"))
        }
    }

    @Test
    fun testChapterDraftExtractsAnchorFromFirstSliceOnly() {
        val tempZip = File.createTempFile("test_first_slice_anchor_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>分卷测试</dc:title></metadata>
                    <manifest>
                        <item id="p1" href="part1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="p2" href="part2.xhtml" media-type="application/xhtml+xml"/>
                        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="p1"/>
                        <itemref idref="p2"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("part1.xhtml"))
            zip.write("<html><body><h2 id='sec_anchor'>第1章</h2></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("part2.xhtml"))
            zip.write("<html><body><p>Part 2</p></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("nav.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <nav epub:type="toc">
                        <ol>
                            <li><a href="part1.xhtml#sec_anchor">第1章</a></li>
                        </ol>
                    </nav>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "分卷测试")
            val result = EpubTocParser.buildChapters(pkg, archive)

            assertEquals(1, result.chapters.size)
            val chapter = result.chapters[0]
            assertEquals("第1章", chapter.title)
            assertEquals("part1.xhtml#sec_anchor|part2.xhtml", chapter.resourcePath)
            assertEquals("sec_anchor", chapter.anchorId)
        }
    }

    @Test
    fun testBuildTocTreeAssociatesMissingFragmentWithTargetChapterAnchor() {
        val chapters = listOf(
            Chapter(
                bookId = 0L,
                index = 0,
                title = "第一章 初始",
                resourcePath = "part1.xhtml#start_anchor",
                anchorId = "start_anchor"
            ),
            Chapter(
                bookId = 0L,
                index = 1,
                title = "第二章 进发",
                resourcePath = "part2.xhtml"
            )
        )

        val tocItems = listOf(
            EpubTocItem(title = "第一章 初始", href = "part1.xhtml"),
            EpubTocItem(title = "第一章 初始（空锚点）", href = "part1.xhtml#"),
            EpubTocItem(title = "第二章 进发", href = "part2.xhtml")
        )

        val tocNodes = EpubTocParser.buildTocTree(tocItems, chapters)
        assertEquals(3, tocNodes.size)

        assertEquals(0, tocNodes[0].targetChapterIndex)
        assertEquals("start_anchor", tocNodes[0].targetAnchor)

        assertEquals(0, tocNodes[1].targetChapterIndex)
        assertEquals("start_anchor", tocNodes[1].targetAnchor)

        assertEquals(1, tocNodes[2].targetChapterIndex)
        assertNull(tocNodes[2].targetAnchor)
    }

    @Test
    fun testNfcNfdPathLookupAndLenientDecodeFallback() {
        val tempZip = File.createTempFile("test_nfc_lenient_", ".epub").apply { deleteOnExit() }
        val nfdName = Normalizer.normalize("Text/が.xhtml", Normalizer.Form.NFD)
        val nfcName = Normalizer.normalize("Text/が.xhtml", Normalizer.Form.NFC)
        val brokenUtf8 = "<html><body><p>Hello ".toByteArray(Charsets.UTF_8) +
            byteArrayOf(0x81.toByte(), 0x30.toByte(), 0x81.toByte()) +
            " World</p></body></html>".toByteArray(Charsets.UTF_8)

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry(nfdName))
            zip.write(brokenUtf8)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertTrue("NFD 路径应能通过 NFC 键命中", archive.hasEntry(nfcName))
            val lenient = archive.readTextLenient(nfcName)
            assertTrue(lenient.contains("Hello "))
            assertTrue(lenient.contains("World"))
        }
    }

    @Test
    fun testEncryptionXmlDrmDetectionAndIdpfFontDeobfuscation() {
        val uniqueId = "urn:uuid:12345678-1234-1234-1234-1234567890ab"
        val plainFont = ByteArray(1100) { idx -> (idx % 251).toByte() }
        val key = MessageDigest.getInstance("SHA-1").digest(uniqueId.toByteArray(Charsets.UTF_8))
        val obfuscatedFont = plainFont.copyOf()
        for (i in 0 until 1040) {
            obfuscatedFont[i] = (obfuscatedFont[i].toInt() xor key[i % key.size].toInt()).toByte()
        }

        val fontZip = File.createTempFile("test_idpf_font_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(fontZip)).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(
                """
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                    <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Font Book</dc:title>
                        <dc:identifier id="uid">$uniqueId</dc:identifier>
                    </metadata>
                    <manifest><item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/></manifest>
                    <spine><itemref idref="c1"/></spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("OEBPS/ch1.xhtml"))
            zip.write("<html><body><p>Hi</p></body></html>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("OEBPS/Fonts/book.otf"))
            zip.write(obfuscatedFont)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("META-INF/encryption.xml"))
            zip.write(
                """
                <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
                    <enc:EncryptedData>
                        <enc:EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>
                        <enc:CipherData><enc:CipherReference URI="OEBPS/Fonts/book.otf"/></enc:CipherData>
                    </enc:EncryptedData>
                </encryption>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(fontZip).use { archive ->
            assertFalse("字体混淆不应被误判为 DRM", archive.hasUnsupportedDrm())
            val decoded = archive.readBytes("OEBPS/Fonts/book.otf")
            assertTrue("IDPF 混淆字体应透明还原为原始字节", plainFont.contentEquals(decoded))
        }

        val drmZip = File.createTempFile("test_drm_epub_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(drmZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("<package xmlns='http://www.idpf.org/2007/opf'><metadata/><manifest/><spine/></package>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("ch1.xhtml"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("META-INF/encryption.xml"))
            zip.write(
                """
                <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
                    <enc:EncryptedData>
                        <enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
                        <enc:CipherData><enc:CipherReference URI="ch1.xhtml"/></enc:CipherData>
                    </enc:EncryptedData>
                </encryption>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(drmZip).use { archive ->
            assertTrue("AES 加密章节应被识别为 DRM", archive.hasUnsupportedDrm())
            try {
                EpubMetadataParser.parsePackage(archive, "DRM Book")
                fail("DRM 保护的 EPUB 应抛出 BookDrmProtectedException")
            } catch (_: BookDrmProtectedException) {
            }
        }
    }
}
