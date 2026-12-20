package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.book.findAncestorsForChapter
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubMetadataAndTocTest {

    @Test
    fun testExtractBookUuidReturnsLowercase() {
        val opfContent = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookID">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="BookID">URN:UUID:A1B2C3D4-E5F6-7890-ABCD-EF1234567890</dc:identifier>
                </metadata>
            </package>
        """.trimIndent()
        val doc = Jsoup.parse(opfContent, "", Parser.xmlParser())
        val uuid = EpubMetadataParser.extractBookUuid(doc)

        assertEquals("a1b2c3d4-e5f6-7890-abcd-ef1234567890", uuid)
    }

    @Test
    fun testParsePackageHandlesColonIdsAndPlusInHref() {
        val tempZip = File.createTempFile("test_colon_id_plus_href_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="calibre:id.1">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:identifier id="calibre:id.1">urn:uuid:12345678-1234-1234-1234-1234567890ab</dc:identifier>
                        <dc:title id="title:main.1">C++ Primer</dc:title>
                        <dc:creator id="creator:aut.1">Stanley B. Lippman</dc:creator>
                        <meta refines="#creator:aut.1" property="role">aut</meta>
                        <meta property="belongs-to-collection" id="series:col.1">C++ Series</meta>
                        <meta refines="#series:col.1" property="group-position">1.5</meta>
                    </metadata>
                    <manifest>
                        <item id="ch1" href="Text/C++_Guide%201.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="ch1"/>
                    </spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("12345678-1234-1234-1234-1234567890ab", pkg.bookUuid)
            assertEquals("C++ Primer", pkg.title)
            assertEquals("Stanley B. Lippman", pkg.author)
            assertEquals("C++ Series", pkg.series)
            assertEquals(1.5f, pkg.seriesPosition)
            assertEquals(listOf("Text/C++_Guide 1.xhtml"), pkg.spine)
        }
    }

    @Test
    fun testFlattenTocFiltersParentChildDuplicatesWithoutAnchor() {
        val tocTree = listOf(
            EpubTocItem(
                title = "第一章 序幕",
                href = "OEBPS/Text/ch1.xhtml",
                children = listOf(
                    EpubTocItem(
                        title = "第一章 序幕 (重复)",
                        href = "OEBPS/Text/ch1.xhtml",
                        children = emptyList()
                    )
                )
            ),
            EpubTocItem(
                title = "第二章 进发",
                href = "OEBPS/Text/ch2.xhtml",
                children = listOf(
                    EpubTocItem(
                        title = "第一节 启程",
                        href = "OEBPS/Text/ch2.xhtml#section1",
                        children = emptyList()
                    )
                )
            )
        )

        val flat = EpubTocParser.flattenToc(tocTree)
        // 第一章的重复子节点应被过滤，第二章带锚点的子节点应被保留
        assertEquals(3, flat.size)
        assertEquals("第一章 序幕", flat[0].title)
        assertEquals("第二章 进发", flat[1].title)
        assertEquals("第一节 启程", flat[2].title)
        assertEquals("OEBPS/Text/ch2.xhtml#section1", flat[2].href)
    }

    @Test
    fun testBuildChaptersPreservesAnchorAndDoesNotResetToPrologue() {
        val tempZip = File.createTempFile("test_toc_anchors_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>测试书籍</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="multi.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="subsequent.xhtml" media-type="application/xhtml+xml"/>
                        <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("multi.xhtml"))
            zip.write("<html><body><h2 id='a1'>A1</h2><h2 id='a2'>A2</h2></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("subsequent.xhtml"))
            zip.write("<html><body><p>Subsequent Content</p></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("nav.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <nav epub:type="toc">
                        <ol>
                            <li><a href="multi.xhtml#a1">切片 1</a></li>
                            <li><a href="multi.xhtml#a2">切片 2</a></li>
                        </ol>
                    </nav>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val packageInfo = EpubMetadataParser.parsePackage(archive, "测试书籍")
            val result = EpubTocParser.buildChapters(packageInfo, archive)

            // 同一物理 spine 文件被多个 TOC 锚点指向时只生成 1 条物理 Chapter，多小节留在 tocTree 携带独立 targetAnchor
            assertEquals(2, result.chapters.size)
            assertEquals("切片 1", result.chapters[0].title)
            assertEquals("multi.xhtml", result.chapters[0].resourcePath)
            assertEquals(null, result.chapters[0].anchorId)
            assertEquals("第 2 节", result.chapters[1].title)
            assertEquals("subsequent.xhtml", result.chapters[1].resourcePath)

            assertEquals(2, result.tocTree.size)
            assertEquals("切片 1", result.tocTree[0].title)
            assertEquals(0, result.tocTree[0].targetChapterIndex)
            assertEquals("a1", result.tocTree[0].targetAnchor)
            assertEquals("切片 2", result.tocTree[1].title)
            assertEquals(0, result.tocTree[1].targetChapterIndex)
            assertEquals("a2", result.tocTree[1].targetAnchor)
        }
    }

    @Test
    fun testArchiveExtractEntryPathAndSplitHrefWithHash() {
        val tempZip = File.createTempFile("test_archive_hash_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("<html><body>C#</body></html>".toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            assertEquals("Text/C#_Guide.xhtml", archive.extractEntryPath("Text/C#_Guide.xhtml"))
            assertEquals("Text/C#_Guide.xhtml", archive.extractEntryPath("Text/C#_Guide.xhtml#sec1"))

            val (file1, anchor1) = archive.splitHref("Text/C#_Guide.xhtml")
            assertEquals("Text/C#_Guide.xhtml", file1)
            assertEquals(null, anchor1)

            val (file2, anchor2) = archive.splitHref("Text/C#_Guide.xhtml#sec1")
            assertEquals("Text/C#_Guide.xhtml", file2)
            assertEquals("sec1", anchor2)
        }
    }

    @Test
    fun testBuildChaptersMatchesSpineWithHashInFilename() {
        val tempZip = File.createTempFile("test_spine_hash_toc_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write("""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>C# Book</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="Text/C%23_Guide.xhtml" media-type="application/xhtml+xml"/>
                        <item id="nav" href="Text/nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                    </spine>
                </package>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("<html><head><title>C# Chapter</title></head><body><h2 id='intro'>Intro</h2></body></html>".toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/nav.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <nav epub:type="toc">
                        <ol>
                            <li><a href="C%23_Guide.xhtml#intro">第一章 C# 入门</a></li>
                        </ol>
                    </nav>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "C# Book")
            val result = EpubTocParser.buildChapters(pkg, archive)

            assertEquals(1, result.chapters.size)
            assertEquals("第一章 C# 入门", result.chapters[0].title)
            assertEquals("Text/C#_Guide.xhtml#intro", result.chapters[0].resourcePath)
        }
    }

    @Test
    fun testNormalizeTocTreeGroupsFlatCategoryHeadings() {
        val rawToc = listOf(
            EpubTocItem(title = "前言", href = "Text/preface.xhtml"),
            EpubTocItem(title = "第1部 崛起", href = ""),
            EpubTocItem(
                title = "Episode 1 起步",
                href = "Text/part1.xhtml",
                children = listOf(
                    EpubTocItem(title = "Chapter 1-1", href = "Text/c1.xhtml"),
                    EpubTocItem(title = "Chapter 1-2", href = "Text/c2.xhtml")
                )
            ),
            EpubTocItem(
                title = "Episode 2 突破",
                href = "Text/part2.xhtml",
                children = listOf(
                    EpubTocItem(title = "Chapter 2-1", href = "Text/c3.xhtml")
                )
            ),
            EpubTocItem(title = "第2部 决战", href = ""),
            EpubTocItem(title = "Episode 3 终局", href = "Text/part3.xhtml")
        )

        val normalized = EpubTocParser.normalizeTocTree(rawToc)
        assertEquals(3, normalized.size)
        assertEquals("前言", normalized[0].title)

        val part1 = normalized[1]
        assertEquals("第1部 崛起", part1.title)
        assertEquals(2, part1.children.size)
        assertEquals("Episode 1 起步", part1.children[0].title)
        assertEquals(2, part1.children[0].children.size)
        assertEquals("Episode 2 突破", part1.children[1].title)

        val part2 = normalized[2]
        assertEquals("第2部 决战", part2.title)
        assertEquals(1, part2.children.size)
        assertEquals("Episode 3 终局", part2.children[0].title)
    }

    @Test
    fun testBuildTocTreeMapsToChapterIndicesCorrectly() {
        val chapters = listOf(
            Chapter(bookId = 1L, index = 0, title = "前言", resourcePath = "Text/preface.xhtml"),
            Chapter(bookId = 1L, index = 1, title = "Episode 1 扉页", resourcePath = "Text/part1.xhtml"),
            Chapter(bookId = 1L, index = 2, title = "Chapter 1-1", resourcePath = "Text/c1.xhtml")
        )

        val tocItems = listOf(
            EpubTocItem(
                title = "第1部",
                href = "",
                children = listOf(
                    EpubTocItem(
                        title = "Episode 1",
                        href = "Text/part1.xhtml",
                        children = listOf(
                            EpubTocItem(title = "Chapter 1-1", href = "Text/c1.xhtml")
                        )
                    )
                )
            )
        )

        val tree = EpubTocParser.buildTocTree(tocItems, chapters)
        assertEquals(1, tree.size)
        val root = tree[0]
        assertEquals("第1部", root.title)
        assertEquals(0, root.level)
        // 纯分类节点自身无直接章节对应，保留 null 并支持 isCategoryHeader / firstNavigableChapterIndex
        assertEquals(null, root.targetChapterIndex)
        assertEquals(true, root.isCategoryHeader)
        assertEquals(1, root.firstNavigableChapterIndex)
        assertEquals(1, root.children.size)

        val ep1 = root.children[0]
        assertEquals("Episode 1", ep1.title)
        assertEquals(1, ep1.level)
        assertEquals(1, ep1.targetChapterIndex)
        assertEquals(1, ep1.children.size)

        val ch1 = ep1.children[0]
        assertEquals("Chapter 1-1", ch1.title)
        assertEquals(2, ch1.level)
        assertEquals(2, ch1.targetChapterIndex)
        assertEquals(emptyList<TocNode>(), ch1.children)
    }

    @Test
    fun testExtractTocFromNavWithFlatCategoryHeadingsAndNestedEpisodes() {
        val navHtml = """
            <?xml version="1.0" encoding="utf-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
            <body>
                <nav epub:type="toc" id="toc">
                    <h1>目次</h1>
                    <ol>
                        <li><a href="Text/preface.xhtml">前書</a></li>
                        <li><a href="Text/toc.xhtml">目次</a></li>
                        <li><span>第1部 ゴーストの登場</span></li>
                        <li><a href="Text/part1.xhtml">Episode1</a>
                            <ol>
                                <li><a href="Text/chapter1.xhtml">Chapter1</a></li>
                            </ol>
                        </li>
                        <li><span>第2部 秩序への抵抗</span></li>
                        <li><a href="Text/part2.xhtml">Episode2</a>
                            <ol>
                                <li><a href="Text/chapter2.xhtml">Chapter2</a></li>
                            </ol>
                        </li>
                    </ol>
                </nav>
            </body>
            </html>
        """.trimIndent()

        val tempZip = File.createTempFile("test_nav_ghostpunk_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/nav.xhtml"))
            zip.write(navHtml.toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val navItem = EpubManifestItem(
                id = "nav",
                href = "nav.xhtml",
                fullPath = "OEBPS/nav.xhtml",
                mediaType = "application/xhtml+xml",
                properties = "nav"
            )
            val pkg = EpubPackageInfo(
                title = "Ghostpunk",
                author = null,
                description = null,
                series = null,
                seriesPosition = null,
                bookUuid = "uuid",
                coverPath = null,
                opfDir = "OEBPS/",
                manifest = mapOf("nav" to navItem),
                spine = emptyList()
            )

            val toc = EpubTocParser.parseToc(archive, pkg)
            assertEquals(6, toc.size)
            assertEquals("前書", toc[0].title)
            assertEquals("目次", toc[1].title)
            assertEquals("第1部 ゴーストの登場", toc[2].title)
            assertEquals("", toc[2].href)
            assertEquals("Episode1", toc[3].title)
            assertEquals(1, toc[3].children.size)

            val normalized = EpubTocParser.normalizeTocTree(toc)
            assertEquals(4, normalized.size)
            assertEquals("前書", normalized[0].title)
            assertEquals("目次", normalized[1].title)
            assertEquals("第1部 ゴーストの登場", normalized[2].title)
            assertEquals(1, normalized[2].children.size)
            assertEquals("Episode1", normalized[2].children[0].title)
            assertEquals("第2部 秩序への抵抗", normalized[3].title)
            assertEquals(1, normalized[3].children.size)
            assertEquals("Episode2", normalized[3].children[0].title)
        }
    }

    @Test
    fun testFindAncestorsWithCategoryHeader() {
        val root = TocNode(
            id = "cat_1",
            title = "第1部",
            level = 0,
            targetChapterIndex = null,
            children = listOf(
                TocNode(
                    id = "ep_1",
                    title = "Episode 1",
                    level = 1,
                    targetChapterIndex = 1,
                    children = listOf(
                        TocNode(
                            id = "ch_1",
                            title = "Chapter 1-1",
                            level = 2,
                            targetChapterIndex = 2
                        )
                    )
                )
            )
        )

        val ancestorsForEp1 = root.findAncestors(1)
        assertEquals(listOf("cat_1"), ancestorsForEp1)

        val ancestorsForCh1 = root.findAncestors(2)
        assertEquals(listOf("cat_1", "ep_1"), ancestorsForCh1)

        val setForCh1 = listOf(root).findAncestorsForChapter(2)
        assertEquals(setOf("cat_1", "ep_1"), setForCh1)
    }

    @Test
    fun testFindAncestorsWhenParentSharesIndexWithFirstChild() {
        val root = TocNode(
            id = "vol_1",
            title = "第一卷",
            level = 0,
            targetChapterIndex = 0,
            children = listOf(
                TocNode(
                    id = "ch_0",
                    title = "第一章",
                    level = 1,
                    targetChapterIndex = 0
                ),
                TocNode(
                    id = "ch_1",
                    title = "第二章",
                    level = 1,
                    targetChapterIndex = 1
                )
            )
        )

        // 当阅读第 0 章时，vol_1 必须作为 ch_0 的祖先节点返回，以便目录抽屉自动展开第一卷
        val ancestors = listOf(root).findAncestorsForChapter(0)
        assertEquals(setOf("vol_1"), ancestors)
    }

    private fun createFakePngHeader(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(byteArrayOf(0, 0, 0, 13, 'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte()))
        out.write(ByteBuffer.allocate(4).putInt(width).array())
        out.write(ByteBuffer.allocate(4).putInt(height).array())
        out.write(ByteArray(16))
        return out.toByteArray()
    }

    @Test
    fun testIllustrationsExtractionFiltersSmallDividersAndRepeatedOrnaments() {
        assertTrue(EpubChapterPipeline.isQualifyingIllustration(800, 1200))
        assertFalse(EpubChapterPipeline.isQualifyingIllustration(48, 48))
        assertFalse(EpubChapterPipeline.isQualifyingIllustration(800, 30))

        val tempZip = File.createTempFile("test_epub_illust_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Illust Book</dc:title></metadata>
                    <manifest>
                        <item id="c1" href="Text/ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c2" href="Text/ch2.xhtml" media-type="application/xhtml+xml"/>
                        <item id="c3" href="Text/ch3.xhtml" media-type="application/xhtml+xml"/>
                    </manifest>
                    <spine>
                        <itemref idref="c1"/>
                        <itemref idref="c2"/>
                        <itemref idref="c3"/>
                    </spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            // 合规插图 1 & 2
            zip.putNextEntry(ZipEntry("OEBPS/Images/illust1.png"))
            zip.write(createFakePngHeader(800, 1200))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Images/illust2.png"))
            zip.write(createFakePngHeader(900, 1300))
            zip.closeEntry()

            // 小图标 (32x32)
            zip.putNextEntry(ZipEntry("OEBPS/Images/gaiji.png"))
            zip.write(createFakePngHeader(32, 32))
            zip.closeEntry()

            // 细长分割线 (800x24)
            zip.putNextEntry(ZipEntry("OEBPS/Images/divider.png"))
            zip.write(createFakePngHeader(800, 24))
            zip.closeEntry()

            // 3 章重复出现的章节头徽标 (300x300)
            zip.putNextEntry(ZipEntry("OEBPS/Images/header_ornament.png"))
            zip.write(createFakePngHeader(300, 300))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write(
                """
                <html><body>
                    <h1>第一章</h1>
                    <img src="../Images/header_ornament.png"/>
                    <img src="../Images/gaiji.png"/>
                    <img src="../Images/illust1.png" alt="插画一"/>
                </body></html>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch2.xhtml"))
            zip.write(
                """
                <html><body>
                    <h1>第二章</h1>
                    <img src="../Images/header_ornament.png"/>
                    <img src="../Images/divider.png"/>
                    <figure>
                        <img src="../Images/illust2.png"/>
                        <figcaption>插画二说明</figcaption>
                    </figure>
                </body></html>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch3.xhtml"))
            zip.write(
                """
                <html><body>
                    <h1>第三章</h1>
                    <img src="../Images/header_ornament.png"/>
                </body></html>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Illust Book")
            val chaptersResult = EpubTocParser.buildChapters(pkg, archive)
            val pipeline = EpubChapterPipeline()

            val allIllustrations = pipeline.harvestBookIllustrations(
                archive = archive,
                bookId = 1L,
                chapters = chaptersResult.chapters
            )

            assertEquals(2, allIllustrations.size)
            assertEquals("OEBPS/Images/illust1.png", allIllustrations[0].path)
            assertEquals(0, allIllustrations[0].chapterIndex)
            assertEquals("第一章", allIllustrations[0].chapterTitle)
            assertEquals("插画一", allIllustrations[0].alt)
            assertEquals(800, allIllustrations[0].width)
            assertEquals(1200, allIllustrations[0].height)

            assertEquals("OEBPS/Images/illust2.png", allIllustrations[1].path)
            assertEquals(1, allIllustrations[1].chapterIndex)
            assertEquals("第二章", allIllustrations[1].chapterTitle)
            assertEquals("插画二说明", allIllustrations[1].alt)
            assertEquals(900, allIllustrations[1].width)
            assertEquals(1300, allIllustrations[1].height)
        }
    }

    @Test
    fun testParsePackageSupportsOpfRoleMultiCreatorsAndRoleSuffixes() {
        val multiCreatorZip = File.createTempFile("test_opf_multi_creators_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(multiCreatorZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Multi Creator Book</dc:title>
                        <dc:creator opf:role="aut">Author A</dc:creator>
                        <dc:creator opf:role="aut">Author B</dc:creator>
                        <dc:creator opf:role="ill">Illust X</dc:creator>
                        <dc:contributor opf:role="ill">Illust Y</dc:contributor>
                        <dc:contributor opf:role="trl">Trans Z</dc:contributor>
                    </metadata>
                    <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                    <spine><itemref idref="c1"/></spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(multiCreatorZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("Author A / Author B", pkg.author)
            assertEquals("Illust X / Illust Y", pkg.illustrator)
            assertEquals("Trans Z", pkg.translator)
        }

        val illustOnlyAndSuffixZip = File.createTempFile("test_opf_suffix_roles_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(illustOnlyAndSuffixZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Role Suffix Book</dc:title>
                        <dc:creator>久慈マサムネ（著）</dc:creator>
                        <dc:creator>Hisasi (イラスト)</dc:creator>
                    </metadata>
                    <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                    <spine><itemref idref="c1"/></spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(illustOnlyAndSuffixZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals("久慈マサムネ", pkg.author)
            assertEquals("Hisasi", pkg.illustrator)
        }

        val illustOnlyZip = File.createTempFile("test_opf_illust_only_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(illustOnlyZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.opf"))
            zip.write(
                """
                <package xmlns="http://www.idpf.org/2007/opf" xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
                    <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>Artbook</dc:title>
                        <dc:creator opf:role="ill">Illust Only</dc:creator>
                    </metadata>
                    <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                    <spine><itemref idref="c1"/></spine>
                </package>
                """.trimIndent().toByteArray()
            )
            zip.closeEntry()
        }

        EpubArchive.open(illustOnlyZip).use { archive ->
            val pkg = EpubMetadataParser.parsePackage(archive, "Fallback")
            assertEquals(null, pkg.author)
            assertEquals("Illust Only", pkg.illustrator)
        }
    }
}
