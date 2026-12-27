package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.parser.epub.EpubArchive
import com.dollchestra.aperire.data.parser.epub.EpubChapterPipeline
import com.dollchestra.aperire.data.parser.epub.EpubParser
import com.dollchestra.aperire.data.parser.fb2.Fb2Archive
import com.dollchestra.aperire.data.parser.fb2.Fb2Parser
import com.dollchestra.aperire.data.parser.mobi.MobiArchive
import com.dollchestra.aperire.data.parser.mobi.MobiCompression
import com.dollchestra.aperire.data.parser.mobi.MobiHeaderParser
import com.dollchestra.aperire.data.parser.mobi.MobiParser
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GOLDEN_BOOK_ID = 1L
private const val GOLDEN_RESOURCE_PREFIX = "/books/golden-book/"
private const val UPDATE_GOLDEN_PROPERTY = "aperire.updateGolden"

private val GOLDEN_JSON = Json {
    prettyPrint = true
    encodeDefaults = true
}

@Serializable
data class GoldenBookSnapshot(
    val schemaVersion: Int = 1,
    val fixture: String,
    val fixtureSha256: String,
    val metadata: GoldenBookMetadata,
    val chapters: List<GoldenChapter>,
    val tocTree: List<TocNode>,
    val bundles: List<GoldenChapterBundle>,
    val coverBytesSha256: String? = null,
    val snippets: List<String> = emptyList()
)

@Serializable
data class GoldenBookMetadata(
    val title: String,
    val format: String,
    val charset: String,
    val author: String? = null,
    val authors: List<String> = emptyList(),
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val wordCount: Long = 0L,
    val coverPath: String? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null
)

@Serializable
data class GoldenChapter(
    val index: Int,
    val title: String,
    val startByteOffset: Long,
    val byteLength: Long,
    val resourcePath: String?,
    val charCount: Long,
    val anchorId: String?,
    val isCover: Boolean
)

@Serializable
data class GoldenChapterBundle(
    val chapterIndex: Int,
    val externalCssUrls: List<String>,
    val inlineCss: String,
    val bodyClasses: List<String>,
    val sectionHtml: String,
    val sectionHtmlSha256: String,
    val normalizedHtmlSha256: String,
    val isFixedLayout: Boolean,
    val viewportWidth: Int,
    val viewportHeight: Int
)

@Serializable
data class GoldenFontSnapshot(
    val schemaVersion: Int = 1,
    val fixture: String,
    val fixtureSha256: String,
    val familyName: String?,
    val fullName: String?,
    val classification: String?,
    val isVariable: Boolean,
    val minWeight: Int,
    val maxWeight: Int,
    val nativeWeight: Int
)

class GoldenCorpusExportTest {

    private val updateGolden: Boolean
        get() = java.lang.Boolean.getBoolean(UPDATE_GOLDEN_PROPERTY) ||
            System.getenv("APERIRE_UPDATE_GOLDEN").equals("true", ignoreCase = true)

    @Test
    fun goldenBookAndFontCorpusMatchesDeterministicSnapshots() {
        val repoRoot = resolveRepoRoot()
        val fixturesDir = File(repoRoot, "core-rust/tests/fixtures")
        val goldenDir = File(repoRoot, "core-rust/tests/golden")

        val bookSpecs = listOf(
            FixtureSpec("epub_multi_slice_toc.epub", buildEpubMultiSliceAndAnchorBytes()) { file, relPath ->
                exportEpubGolden(file, relPath, fallbackTitle = "Multi Slice Fallback")
            },
            FixtureSpec("epub_resilience_edge.epub", buildEpubResilienceEdgeBytes()) { file, relPath ->
                exportEpubGolden(file, relPath, fallbackTitle = "Resilience Fallback")
            },
            FixtureSpec("mobi6_standard.mobi", buildMobi6StandardBytes()) { file, relPath ->
                exportMobiGolden(file, relPath, fallbackTitle = "MOBI Fallback")
            },
            FixtureSpec("fb2_rich_structure.fb2", buildFb2RichStructureBytes()) { file, relPath ->
                exportFb2Golden(file, relPath, fallbackTitle = "FB2 Fallback")
            },
            FixtureSpec("txt_utf8_chapters.txt", buildTxtUtf8Bytes()) { file, relPath ->
                exportTxtGolden(file, relPath, fallbackTitle = "TXT UTF-8")
            },
            FixtureSpec("txt_gb18030_legacy.txt", buildTxtGb18030Bytes()) { file, relPath ->
                exportTxtGolden(file, relPath, fallbackTitle = "TXT GB18030")
            },
            FixtureSpec("txt_utf16le_0x0a.txt", buildTxtUtf16LeBytes()) { file, relPath ->
                exportTxtGolden(file, relPath, fallbackTitle = "TXT UTF-16LE")
            }
        )

        for (spec in bookSpecs) {
            val fixtureFile = syncOrVerifyFixture(fixturesDir, spec.fileName, spec.bytes)
            val snapshot = spec.exporter(fixtureFile, "fixtures/${spec.fileName}")
            val secondRun = spec.exporter(fixtureFile, "fixtures/${spec.fileName}")
            assertEquals("Golden export must be deterministic for ${spec.fileName}", snapshot, secondRun)

            val jsonName = spec.fileName.substringBeforeLast('.') + ".json"
            val serialized = GOLDEN_JSON.encodeToString(snapshot) + "\n"
            syncOrVerifyGoldenText(goldenDir, jsonName, serialized)
        }

        val fontName = "font_variable_serif.ttf"
        val fontFile = syncOrVerifyFixture(fixturesDir, fontName, buildVariableSerifFontBytes())
        val fontSnapshot = exportFontGolden(fontFile, "fixtures/$fontName")
        val fontJson = GOLDEN_JSON.encodeToString(fontSnapshot) + "\n"
        syncOrVerifyGoldenText(goldenDir, "font_variable_serif.json", fontJson)
    }

    // region 1. Exporters & Determinism Verification

    private data class FixtureSpec(
        val fileName: String,
        val bytes: ByteArray,
        val exporter: (File, String) -> GoldenBookSnapshot
    )

    private fun exportEpubGolden(file: File, relPath: String, fallbackTitle: String): GoldenBookSnapshot {
        val parsed = EpubParser.parseEpub(file, fallbackTitle = fallbackTitle)
        val pipeline = EpubChapterPipeline()
        var coverSha: String? = null
        val bundles = EpubArchive.open(file).use { archive ->
            coverSha = parsed.coverPath
                ?.let { EpubParser.readCoverBytes(archive, it) }
                ?.let(::sha256Hex)
            parsed.chapters.map { ch ->
                val targetPath = ch.resourcePath?.takeIf { it.isNotBlank() } ?: ch.primaryResourcePath
                val payload = pipeline.processChapterBundle(
                    archive = archive,
                    bookId = GOLDEN_BOOK_ID,
                    targetPath = targetPath,
                    chapters = parsed.chapters,
                    resolvedChapter = ch,
                    resourcePrefix = GOLDEN_RESOURCE_PREFIX
                ).payload
                payload.toGoldenBundle()
            }
        }
        return buildBookSnapshot(file, relPath, parsed, bundles, coverSha)
    }

    private fun exportMobiGolden(file: File, relPath: String, fallbackTitle: String): GoldenBookSnapshot {
        val pipeline = EpubChapterPipeline()
        return MobiArchive.open(file).use { archive ->
            val parsed = MobiParser.parseMobi(archive, fallbackTitle = fallbackTitle, formatExtension = "mobi")
            val coverSha = parsed.coverPath
                ?.let { archive.readBytesOrNull(it) }
                ?.let(::sha256Hex)
            val bundles = parsed.chapters.map { ch ->
                val targetPath = ch.resourcePath?.takeIf { it.isNotBlank() } ?: ch.primaryResourcePath
                val payload = pipeline.processChapterBundle(
                    archive = archive,
                    bookId = GOLDEN_BOOK_ID,
                    targetPath = targetPath,
                    chapters = parsed.chapters,
                    resolvedChapter = ch,
                    resourcePrefix = GOLDEN_RESOURCE_PREFIX
                ).payload
                payload.toGoldenBundle()
            }
            buildBookSnapshot(file, relPath, parsed, bundles, coverSha)
        }
    }

    private fun exportFb2Golden(file: File, relPath: String, fallbackTitle: String): GoldenBookSnapshot {
        val pipeline = EpubChapterPipeline()
        return Fb2Archive.open(file).use { archive ->
            val parsed = Fb2Parser.parse(archive, fallbackTitle = fallbackTitle)
            val coverSha = parsed.coverPath
                ?.let { archive.readBytesOrNull(it) }
                ?.let(::sha256Hex)
            val bundles = parsed.chapters.map { ch ->
                val targetPath = ch.resourcePath?.takeIf { it.isNotBlank() } ?: ch.primaryResourcePath
                val payload = pipeline.processChapterBundle(
                    archive = archive,
                    bookId = GOLDEN_BOOK_ID,
                    targetPath = targetPath,
                    chapters = parsed.chapters,
                    resolvedChapter = ch,
                    resourcePrefix = GOLDEN_RESOURCE_PREFIX
                ).payload
                payload.toGoldenBundle()
            }
            buildBookSnapshot(file, relPath, parsed, bundles, coverSha)
        }
    }

    private fun exportTxtGolden(file: File, relPath: String, fallbackTitle: String): GoldenBookSnapshot {
        val parsed = TxtParser.parseBook(file, fallbackTitle)
        val charset = TxtParser.resolveCharset(parsed.charset)
        val bundles = ArrayList<GoldenChapterBundle>(parsed.chapters.size)
        val snippets = ArrayList<String>(parsed.chapters.size)
        FileInputStream(file).channel.use { channel ->
            for (ch in parsed.chapters) {
                val bundle = TxtParser.loadChapterBundle(channel, charset, ch).payload
                bundles.add(bundle.toGoldenBundle())
                snippets.add(TxtParser.loadChapterSnippet(channel, charset.name(), ch, maxLength = 32))
            }
        }
        return buildBookSnapshot(file, relPath, parsed, bundles, coverSha = null, snippets = snippets)
    }

    private fun exportFontGolden(file: File, relPath: String): GoldenFontSnapshot {
        val meta = OpenTypeParser.parse(file)
        return GoldenFontSnapshot(
            fixture = relPath,
            fixtureSha256 = sha256Hex(file.readBytes()),
            familyName = meta.familyName,
            fullName = meta.fullName,
            classification = meta.classification?.name,
            isVariable = meta.isVariable,
            minWeight = meta.minWeight,
            maxWeight = meta.maxWeight,
            nativeWeight = meta.nativeWeight
        )
    }

    private fun buildBookSnapshot(
        file: File,
        relPath: String,
        parsed: ParsedBook,
        bundles: List<GoldenChapterBundle>,
        coverSha: String?,
        snippets: List<String> = emptyList()
    ): GoldenBookSnapshot = GoldenBookSnapshot(
        fixture = relPath,
        fixtureSha256 = sha256Hex(file.readBytes()),
        metadata = GoldenBookMetadata(
            title = parsed.title,
            format = parsed.format,
            charset = parsed.charset,
            author = parsed.author,
            authors = parsed.authors,
            description = parsed.description,
            series = parsed.series,
            seriesPosition = parsed.seriesPosition,
            wordCount = parsed.wordCount,
            coverPath = parsed.coverPath,
            publisher = parsed.publisher,
            publishDate = parsed.publishDate,
            isbn = parsed.isbn,
            language = parsed.language,
            subjects = parsed.subjects,
            pageProgressionDirection = parsed.pageProgressionDirection,
            primaryWritingMode = parsed.primaryWritingMode
        ),
        chapters = parsed.chapters.map { ch -> ch.toGoldenChapter() },
        tocTree = parsed.tocTree,
        bundles = bundles,
        coverBytesSha256 = coverSha,
        snippets = snippets
    )

    private fun Chapter.toGoldenChapter(): GoldenChapter = GoldenChapter(
        index = index,
        title = title,
        startByteOffset = startByteOffset,
        byteLength = byteLength,
        resourcePath = resourcePath,
        charCount = charCount,
        anchorId = anchorId,
        isCover = isCover
    )

    private fun com.dollchestra.aperire.domain.reader.ChapterBundlePayload.toGoldenBundle(): GoldenChapterBundle =
        GoldenChapterBundle(
            chapterIndex = chapterIndex,
            externalCssUrls = externalCssUrls,
            inlineCss = inlineCss,
            bodyClasses = bodyClasses,
            sectionHtml = sectionHtml,
            sectionHtmlSha256 = sha256Hex(sectionHtml.toByteArray(Charsets.UTF_8)),
            normalizedHtmlSha256 = sha256Hex(normalizeHtmlWhitespace(sectionHtml).toByteArray(Charsets.UTF_8)),
            isFixedLayout = isFixedLayout,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )

    private fun normalizeHtmlWhitespace(html: String): String =
        html.replace(Regex("\\s+"), " ").replace("> <", "><").trim()

    private fun syncOrVerifyFixture(fixturesDir: File, fileName: String, expectedBytes: ByteArray): File {
        val target = File(fixturesDir, fileName)
        if (updateGolden) {
            fixturesDir.mkdirs()
            target.writeBytes(expectedBytes)
        } else {
            assertTrue("Missing golden fixture: ${target.path}. Re-run with -D$UPDATE_GOLDEN_PROPERTY=true", target.isFile)
            assertArrayEquals("Fixture bytes drifted: $fileName", expectedBytes, target.readBytes())
        }
        return target
    }

    private fun syncOrVerifyGoldenText(goldenDir: File, fileName: String, expectedJson: String) {
        val target = File(goldenDir, fileName)
        if (updateGolden) {
            goldenDir.mkdirs()
            target.writeText(expectedJson, Charsets.UTF_8)
        } else {
            assertTrue("Missing golden snapshot: ${target.path}. Re-run with -D$UPDATE_GOLDEN_PROPERTY=true", target.isFile)
            assertEquals("Golden snapshot mismatch: $fileName", target.readText(Charsets.UTF_8), expectedJson)
        }
    }

    private fun resolveRepoRoot(): File {
        var cur: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (cur != null) {
            if (File(cur, "settings.gradle.kts").isFile) return cur
            cur = cur.parentFile
        }
        error("Unable to locate repository root from ${System.getProperty("user.dir")}")
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    // endregion

    // region 2. Deterministic Binary & Text Fixture Builders

    private fun buildDeterministicZip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, payload) in entries) {
                val entry = ZipEntry(name).apply { time = 0L }
                zip.putNextEntry(entry)
                zip.write(payload)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildEpubMultiSliceAndAnchorBytes(): ByteArray {
        val coverPng = valid1x1PngBytes()
        val illustPng = valid1x1PngBytes()
        return buildDeterministicZip(
            listOf(
                "mimetype" to "application/epub+zip".toByteArray(Charsets.US_ASCII),
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:identifier id="uid">urn:isbn:9787000000002</dc:identifier>
                        <dc:title>星海航路</dc:title>
                        <dc:creator>林深</dc:creator>
                        <dc:language>zh-CN</dc:language>
                        <dc:publisher>群星出版社</dc:publisher>
                        <dc:date>2025-05-01</dc:date>
                        <dc:description>跨越星海的黄金语料测试书。</dc:description>
                        <dc:subject>科幻</dc:subject>
                        <meta name="cover" content="cover-img"/>
                        <meta property="belongs-to-collection" id="c01">星海三部曲</meta>
                        <meta refines="#c01" property="group-position">1</meta>
                      </metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="css" href="styles/main.css" media-type="text/css"/>
                        <item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>
                        <item id="fig1" href="images/fig1.png" media-type="image/png"/>
                        <item id="c1a" href="text/ch01_a.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c1b" href="text/ch01_b.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="text/ch02_anchors.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx" page-progression-direction="ltr">
                        <itemref idref="c1a"/>
                        <itemref idref="c1b"/>
                        <itemref idref="c2"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/toc.ncx" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                      <navMap>
                        <navPoint id="np1" playOrder="1">
                          <navLabel><text>第一章 启航</text></navLabel>
                          <content src="text/ch01_a.xhtml"/>
                        </navPoint>
                        <navPoint id="np2" playOrder="2">
                          <navLabel><text>第二章 双锚点</text></navLabel>
                          <content src="text/ch02_anchors.xhtml#sec1"/>
                          <navPoint id="np2a" playOrder="3">
                            <navLabel><text>第一节 航标</text></navLabel>
                            <content src="text/ch02_anchors.xhtml#sec1"/>
                          </navPoint>
                          <navPoint id="np2b" playOrder="4">
                            <navLabel><text>第二节 跃迁</text></navLabel>
                            <content src="text/ch02_anchors.xhtml#sec2"/>
                          </navPoint>
                        </navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/nav.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                    <body>
                      <nav epub:type="toc">
                        <ol>
                          <li><a href="text/ch01_a.xhtml">第一章 启航</a></li>
                          <li>
                            <a href="text/ch02_anchors.xhtml#sec1">第二章 双锚点</a>
                            <ol>
                              <li><a href="text/ch02_anchors.xhtml#sec1">第一节 航标</a></li>
                              <li><a href="text/ch02_anchors.xhtml#sec2">第二节 跃迁</a></li>
                            </ol>
                          </li>
                        </ol>
                      </nav>
                    </body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/styles/main.css" to "body { line-height: 1.7; } .lead { font-weight: bold; }".toByteArray(Charsets.UTF_8),
                "OEBPS/images/cover.png" to coverPng,
                "OEBPS/images/fig1.png" to illustPng,
                "OEBPS/text/ch01_a.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head>
                      <title>第一章 启航</title>
                      <link rel="stylesheet" type="text/css" href="../styles/main.css"/>
                      <style>.accent { color: #336699; }</style>
                    </head>
                    <body class="chapter-body">
                      <h1>第一章 启航</h1>
                      <script>alert('xss')</script>
                      <p class="lead" onclick="evil()">舰船驶离泊位，前半切片正文。</p>
                      <img src="../images/fig1.png" alt="航图"/>
                    </body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/text/ch01_b.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head><title>第一章 启航</title></head>
                    <body>
                      <p>引擎点火，后半切片正文合并于同一章。</p>
                    </body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "OEBPS/text/ch02_anchors.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head><title>第二章 双锚点</title></head>
                    <body>
                      <h2 id="sec1">第一节 航标</h2>
                      <p>同一物理 Spine 文件中的第一个子节。</p>
                      <h2 id="sec2">第二节 跃迁</h2>
                      <p>同一物理 Spine 文件中的第二个子节，<a href="ch01_a.xhtml">回到第一章</a>。</p>
                    </body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
        )
    }

    private fun buildEpubResilienceEdgeBytes(): ByteArray {
        val coverPng = valid1x1PngBytes()
        return buildDeterministicZip(
            listOf(
                "META-INF/container.xml" to """
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles><rootfile full-path="content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                    </container>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "content.opf" to """
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>神秘复苏</dc:title>
                      </metadata>
                      <manifest>
                        <item id="cov" href="cover.xhtml" media-type="application/xhtml+xml"/>
                        <item id="img" href="cover.png" media-type="image/png"/>
                        <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="c2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="cov"/>
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "cover.png" to coverPng,
                "cover.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:xlink="http://www.w3.org/1999/xlink">
                    <head><title>封面</title></head>
                    <body>
                      <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1 1">
                        <image width="1" height="1" xlink:href="cover.png"/>
                      </svg>
                    </body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "c1.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head><title>神秘复苏</title></head>
                    <body><div class="spacer"/><h1>第一章 敲门声</h1><p>自闭合 div 容错正文。</p></body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8),
                "c2.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml">
                    <head><title>神秘复苏</title></head>
                    <body><h1>第二章 绝境</h1><p>同名 title 不得误合并。</p></body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
        )
    }

    private fun buildMobi6StandardBytes(): ByteArray {
        val chapter1 = "<html><body><h1>第一章</h1><p>你好，世界。</p>" +
            "<img recindex=\"00002\"/><a filepos=\"999999\">跳到第二章</a></body></html>"
        val pageBreak = "<mbp:pagebreak/>"
        val chapter2 = "<h1>第二章</h1><p>这是第二章正文内容，包含关键词星辰大海。</p>"
        val fullHtml = (chapter1 + pageBreak + chapter2).toByteArray(Charsets.UTF_8)

        val record0 = buildMobiHeaderRecord(
            fileVersion = 6,
            compression = MobiCompression.COMPRESSION_NONE,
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
        return buildPdb("golden_mobi6", listOf(record0, fullHtml, valid1x1PngBytes(), minimalJpegBytes()))
    }

    private fun buildFb2RichStructureBytes(): ByteArray {
        val pngBase64 = Base64.getEncoder().encodeToString(valid1x1PngBytes())
        return """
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
                  </section>
                </section>
                <section id="chapter2">
                  <title><p>第二章 旅途</p></title>
                  <p>第二章 正文 <emphasis>斜体</emphasis>。</p>
                </section>
              </body>
              <body name="notes">
                <title><p>注释</p></title>
                <section id="note1">
                  <title><p>注释一</p></title>
                  <p>这是注释内容。</p>
                </section>
              </body>
              <binary id="cover.png" content-type="image/png">$pngBase64</binary>
              <binary id="pic.png" content-type="image/png">$pngBase64</binary>
            </FictionBook>
        """.trimIndent().toByteArray(Charsets.UTF_8)
    }

    private fun buildTxtUtf8Bytes(): ByteArray = (
        "序言内容，这里是前言部分。\r\n" +
            "第一章 <风起 & 云涌>\r\n" +
            "江畔\"春草\"青青，剑客独行。\r\n" +
            "'远望'长河落日 & 孤烟直。\n" +
            "第二章 刀光剑影\n" +
            "决战紫禁之巅。\n"
        ).toByteArray(Charsets.UTF_8)

    private fun buildTxtGb18030Bytes(): ByteArray = (
        "楔子\r\n" +
            "旧时光里的山海奇谭，这是一段标准中文测试文本，用于验证编码统计嗅探准确性。\r\n" +
            "第一章 初入江湖\r\n" +
            "少年背剑离乡，踏入漫天风雪之中，心中燃着不灭的灯火。\r\n" +
            "第二章 客栈夜话\r\n" +
            "烛影摇红，江湖传闻在雨夜里渐渐铺陈开来。\r\n"
        ).toByteArray(Charset.forName("GB18030"))

    private fun buildTxtUtf16LeBytes(): ByteArray {
        val text = "序言 强者至上\r\n第一章 迎难而上\r\n她是最强剑客，凌驾于九天之上。\r\n第二章 至高无上\r\n终局之战。\r\n"
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        return bom + text.toByteArray(Charsets.UTF_16LE)
    }

    private fun buildVariableSerifFontBytes(): ByteArray {
        val familyBytes = "AperireSerif".toByteArray(StandardCharsets.UTF_16BE)
        val fullBytes = "AperireSerif Variable".toByteArray(StandardCharsets.UTF_16BE)
        val stringOffset = 6 + 2 * 12
        val nameTable = ByteBuffer.allocate(stringOffset + familyBytes.size + fullBytes.size)
            .order(ByteOrder.BIG_ENDIAN).apply {
                putShort(0)
                putShort(2)
                putShort(stringOffset.toShort())
                putShort(3); putShort(1); putShort(0x0409); putShort(1)
                putShort(familyBytes.size.toShort()); putShort(0)
                putShort(3); putShort(1); putShort(0x0409); putShort(4)
                putShort(fullBytes.size.toShort()); putShort(familyBytes.size.toShort())
                put(familyBytes)
                put(fullBytes)
            }.array()

        val os2Table = ByteBuffer.allocate(64).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(4)
            putShort(0)
            putShort(500) // usWeightClass = 500
            put(ByteArray(24))
            putShort(0x0102) // Oldstyle Serifs
            put(ByteArray(32))
        }.array()

        val fvarTable = ByteBuffer.allocate(36).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(1); putShort(0) // version 1.0
            putShort(16) // axesArrayOffset
            putShort(2) // reserved
            putShort(1) // axisCount
            putShort(20) // axisSize
            putShort(0); putShort(0)
            putInt(0x77676874) // 'wght'
            putInt(100 shl 16)
            putInt(400 shl 16)
            putInt(900 shl 16)
            putShort(0); putShort(0)
        }.array()

        val headerSize = 12
        val tableDirSize = 16 * 3
        val os2Offset = headerSize + tableDirSize
        val fvarOffset = os2Offset + os2Table.size
        val nameOffset = fvarOffset + fvarTable.size

        return ByteBuffer.allocate(nameOffset + nameTable.size).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0x00010000)
            putShort(3); putShort(0); putShort(0); putShort(0)
            putInt(0x4F532F32); putInt(0); putInt(os2Offset); putInt(os2Table.size)
            putInt(0x66766172); putInt(0); putInt(fvarOffset); putInt(fvarTable.size)
            putInt(0x6E616D65); putInt(0); putInt(nameOffset); putInt(nameTable.size)
            put(os2Table)
            put(fvarTable)
            put(nameTable)
        }.array()
    }

    private fun valid1x1PngBytes(): ByteArray = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Z8a8AAAAASUVORK5CYII="
    )

    private fun minimalJpegBytes(): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01
    )

    private fun buildPdb(name: String, records: List<ByteArray>): ByteArray {
        val headerSize = 78 + records.size * 8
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
        return ByteArrayOutputStream().apply {
            write(header)
            records.forEach(::write)
        }.toByteArray()
    }

    private fun buildMobiHeaderRecord(
        fileVersion: Int,
        compression: Int,
        textLength: Int,
        textRecordCount: Int,
        firstImageIndex: Int,
        fullName: String,
        exthRecords: List<Pair<Int, ByteArray>>
    ): ByteArray {
        val mobiHeaderLen = 248
        val encoding = 65001
        val charset = MobiHeaderParser.resolveMobiCharset(encoding)
        val exthBytes = buildExth(exthRecords)
        val fullNameBytes = fullName.toByteArray(charset)
        val fullNameOffset = 16 + mobiHeaderLen + exthBytes.size
        val rec = ByteArray(fullNameOffset + fullNameBytes.size + 4)
        writeU16BE(rec, 0, compression)
        writeU32BE(rec, 4, textLength.toLong())
        writeU16BE(rec, 8, textRecordCount)
        writeU16BE(rec, 10, 4096)
        writeU16BE(rec, 12, 0)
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
        writeU32BE(rec, 108, firstImageIndex.toLong())
        writeU32BE(rec, 128, 0x40L)
        writeU16BE(rec, 242, 0)
        writeU32BE(rec, 244, 0xFFFF_FFFFL)
        System.arraycopy(exthBytes, 0, rec, 16 + mobiHeaderLen, exthBytes.size)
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
        return ByteArray(paddedLen).also { out ->
            System.arraycopy("EXTH".toByteArray(Charsets.ISO_8859_1), 0, out, 0, 4)
            writeU32BE(out, 4, paddedLen.toLong())
            writeU32BE(out, 8, records.size.toLong())
            System.arraycopy(bodyBytes, 0, out, 12, bodyBytes.size)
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

    // endregion
}
