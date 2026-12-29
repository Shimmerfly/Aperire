package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.domain.book.BookDrmProtectedException
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChapterBundleWireCodec
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RustBookArchiveBridgeTest {

    @Test
    fun epubPipeline_sanitizesXssAndCssUnwrapsSvgAndStreamsAssets() {
        val maliciousHtml = """
            <html>
            <head>
              <meta http-equiv="refresh" content="0;url=https://evil.example"/>
              <link rel="stylesheet" href="https://evil.example/ext.css"/>
              <link rel="stylesheet" href="../Styles/local.css"/>
              <style>
                @import url("https://evil.example/imp.css");
                body { background: url("https://evil.example/bg.png"); color: #111; }
              </style>
            </head>
            <body onload="alert(1)">
              <script>alert('script')</script>
              <iframe srcdoc="<script>alert(2)</script>"></iframe>
              <p>简体正文内容</p>
              <a href="javascript:alert(5)">Bad</a>
              <a href="#fn1">Good</a>
              <svg viewBox="0 0 800 1200" width="100%" height="100%">
                <image width="800" height="1200" xlink:href="../Images/ill.png"/>
              </svg>
            </body>
            </html>
        """.trimIndent()
        val localCss = """
            @import url("https://evil.example/track.css");
            .ok { background: url("/OEBPS/Images/ill.png"); }
        """.trimIndent()

        val epubBytes = buildZipBytes(
            mapOf(
                "OEBPS/Text/ch0.xhtml" to maliciousHtml.toByteArray(Charsets.UTF_8),
                "OEBPS/Styles/local.css" to localCss.toByteArray(Charsets.UTF_8),
                "OEBPS/Images/ill.png" to minimalPngBytes(800, 1200),
            )
        )

        val pipeline = EpubChapterPipeline()
        BookArchiveOpener.openBytes(epubBytes, "epub").use { archive ->
            val chapters = listOf(Chapter(bookId = 7L, index = 0, title = "Ch0", resourcePath = "OEBPS/Text/ch0.xhtml"))
            val wireBytes = pipeline.processChapterBundleWire(
                archive = archive,
                bookId = 7L,
                targetPath = "OEBPS/Text/ch0.xhtml",
                chapters = chapters,
                resourcePrefix = "/books/uuid-7/",
            )
            assertTrue(ChapterBundleWireCodec.isWireFormat(wireBytes))
            val decoded = ChapterBundleWireCodec.decode(wireBytes)
            assertTrue(decoded.preAnnotated)
            assertTrue(decoded.hasFootnoteCandidates)
            assertFalse(decoded.sectionHtml.contains("alert("))
            assertFalse(decoded.sectionHtml.contains("evil.example"))
            assertFalse(decoded.inlineCss.contains("evil.example"))
            assertFalse(decoded.sectionHtml.contains("<iframe"))
            assertFalse(decoded.sectionHtml.contains("javascript:", ignoreCase = true))
            // Local safe external CSS is sanitized, rebased, and inlined on the wire to avoid async double layout
            assertTrue(decoded.externalCssUrls.isEmpty())
            assertTrue(decoded.inlineCss.contains("/books/uuid-7/OEBPS/Images/ill.png"))
            assertTrue(decoded.sectionHtml.contains("data-mr-blocks=\"1\""))
            assertTrue(decoded.sectionHtml.contains("/books/uuid-7/OEBPS/Images/ill.png"))
            assertTrue(decoded.sectionHtml.contains("#fn1"))
            // Single-image SVG wrapper unwrapped to <img>
            assertTrue(decoded.sectionHtml.contains("<img"))

            // LRU cache returns exact cached ByteArray instance on repeat call
            val second = pipeline.processChapterBundleWire(
                archive = archive,
                bookId = 7L,
                targetPath = "OEBPS/Text/ch0.xhtml",
                chapters = chapters,
                resourcePrefix = "/books/uuid-7/",
            )
            assertTrue(wireBytes === second)

            // Chinese script conversion emits distinct cached APRB frame in one FFI hop
            val tradWire = pipeline.processChapterBundleWire(
                archive = archive,
                bookId = 7L,
                targetPath = "OEBPS/Text/ch0.xhtml",
                chapters = chapters,
                resourcePrefix = "/books/uuid-7/",
                conversionMode = ChineseConversionMode.ToTraditional,
            )
            assertTrue(tradWire !== wireBytes)
            assertTrue(ChapterBundleWireCodec.decode(tradWire).sectionHtml.contains("簡體"))

            // Chunked AssetStreamHandle sanitizes & rebases CSS via streaming InputStream
            val streamedCss = archive.openAssetInputStream("OEBPS/Styles/local.css", "/books/uuid-7/")
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            assertNotNull(streamedCss)
            assertFalse(streamedCss!!.contains("evil.example"))
            assertTrue(streamedCss.contains("/books/uuid-7/OEBPS/Images/ill.png"))

            // Illustration harvesting & block extraction with Traditional Chinese conversion
            val illustrations = pipeline.harvestBookIllustrations(archive, 7L, chapters)
            assertEquals(1, illustrations.size)
            assertEquals("OEBPS/Images/ill.png", illustrations[0].path)

            val tradBlocks = archive.extractChapterBlocks(chapters[0], ChineseConversionMode.ToTraditional)
            assertTrue(tradBlocks.any { it.contains("簡體") })
        }
    }

    @Test
    fun epubArchive_closedHandleRejectsSubsequentReadsAndDrmThrowsDomainException() {
        val drmEncryptionXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:enc="http://www.w3.org/2001/04/xmlenc#">
              <enc:EncryptedData>
                <enc:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>
                <enc:CipherData><enc:CipherReference URI="OEBPS/Text/ch0.xhtml"/></enc:CipherData>
              </enc:EncryptedData>
            </encryption>
        """.trimIndent()
        val drmEpub = buildZipBytes(
            mapOf(
                "META-INF/encryption.xml" to drmEncryptionXml.toByteArray(Charsets.UTF_8),
                "OEBPS/Text/ch0.xhtml" to "encrypted".toByteArray(Charsets.UTF_8),
            )
        )
        BookArchiveOpener.openBytes(drmEpub, "epub").use { archive ->
            try {
                archive.readBytes("OEBPS/Text/ch0.xhtml")
                fail("Expected BookDrmProtectedException")
            } catch (_: BookDrmProtectedException) {
                // Expected
            }
        }

        val plainEpub = buildZipBytes(mapOf("OEBPS/a.txt" to "hello".toByteArray(Charsets.UTF_8)))
        val archive = BookArchiveOpener.openBytes(plainEpub, "epub")
        assertEquals("hello", archive.readText("OEBPS/a.txt"))
        archive.close()
        archive.close() // idempotent
        try {
            archive.readBytes("OEBPS/a.txt")
            fail("Expected IOException after close")
        } catch (_: IOException) {
            // Expected
        }
    }

    private fun buildZipBytes(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun minimalPngBytes(width: Int, height: Int): ByteArray = byteArrayOf(
        0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
        0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D,
        'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
        ((width shr 24) and 0xFF).toByte(),
        ((width shr 16) and 0xFF).toByte(),
        ((width shr 8) and 0xFF).toByte(),
        (width and 0xFF).toByte(),
        ((height shr 24) and 0xFF).toByte(),
        ((height shr 16) and 0xFF).toByte(),
        ((height shr 8) and 0xFF).toByte(),
        (height and 0xFF).toByte(),
        0x08, 0x02, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00,
    )
}
