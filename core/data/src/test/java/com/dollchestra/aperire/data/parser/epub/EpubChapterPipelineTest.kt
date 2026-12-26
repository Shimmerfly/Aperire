package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ReaderJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubChapterPipelineTest {

    private val pipeline = EpubChapterPipeline()
    @Test
    fun testSanitizeDocumentStripsXssVectorsAndExternalSubresources() {
        val maliciousHtml = """
            <html>
            <head>
                <meta http-equiv="refresh" content="0;url=https://evil.example">
                <base href="https://evil.example/">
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
                <object data="https://evil.example/a.swf"></object>
                <img src="https://evil.example/track.png" onerror="alert(3)" />
                <img src="../Images/local.png" onclick="alert(4)" />
                <a href="javascript:alert(5)">Click</a>
                <a href="#fn1">Note</a>
                <svg onload="alert(6)">
                    <foreignObject><p>x</p></foreignObject>
                    <rect width="10" height="10" />
                </svg>
            </body>
            </html>
        """.trimIndent()

        val tempZip = File.createTempFile("test_pipeline_xss_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Text/ch0.xhtml"))
            zip.write(maliciousHtml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(Chapter(bookId = 77L, index = 0, title = "Ch", resourcePath = "OEBPS/Text/ch0.xhtml"))
            val bundleJson = pipeline.processChapterBundleJson(
                archive = archive,
                bookId = 77L,
                targetPath = "OEBPS/Text/ch0.xhtml",
                chapters = chapters,
                resourcePrefix = "/books/test-uuid/"
            )
            assertFalse(bundleJson.contains("alert("))
            assertFalse(bundleJson.contains("evil.example"))
            assertFalse(bundleJson.contains("<iframe"))
            assertFalse(bundleJson.contains("<object"))
            assertFalse(bundleJson.contains("foreignObject", ignoreCase = true))
            assertFalse(bundleJson.contains("javascript:", ignoreCase = true))
            assertFalse(bundleJson.contains("onerror", ignoreCase = true))
            assertFalse(bundleJson.contains("onload", ignoreCase = true))
            assertTrue(bundleJson.contains("/books/test-uuid/OEBPS/Styles/local.css"))
            assertTrue(bundleJson.contains("/books/test-uuid/OEBPS/Images/local.png"))
            assertTrue(bundleJson.contains("#fn1"))
        }
    }

    @Test
    fun testTransformHtmlRemovesXmlProlog() {
        val input = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title>Title</title></head>
            <body><p>Hello World</p></body>
            </html>
        """.trimIndent()

        val output = pipeline.transformHtml(input)
        assertFalse("不应包含 XML Prolog 声明", output.contains("<?xml"))
        assertTrue("应包含正文内容", output.contains("Hello World"))
    }

    @Test
    fun testTransformHtmlSvgImageWrapperTransformation() {
        val input = """
            <div class="illustration">
                <svg viewBox="0 0 1000 1500" width="100%" height="100%">
                    <image width="1000" height="1500" xlink:href="../Images/ill_001.jpg" />
                </svg>
            </div>
        """.trimIndent()

        val output = pipeline.transformHtml(input)
        assertFalse("SVG 包装容器应被替换", output.contains("<svg"))
        assertTrue("应提升为现代 img 标签", output.contains("""<img src="../Images/ill_001.jpg" class="viewport-img" decoding="async" loading="eager" alt="" />"""))
    }

    @Test
    fun testRebaseEnsuresDecodingAsyncOnImages() {
        val input = """
            <html><body>
            <p><img src="chapter1.png" alt="插图" /></p>
            <p><img src="chapter2.png" decoding="async" /></p>
            </body></html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(input)
        pipeline.rebaseRelativeUrls(doc, "chapter.xhtml")
        val imgs = doc.select("img")
        assertEquals(2, imgs.size)
        assertTrue(imgs.all { it.attr("decoding") == "async" })
    }

    @Test
    fun testRebaseSvgImageXlinkFallback() {
        val input = """
            <html><body>
            <svg viewBox="0 0 100 100">
                <rect width="100" height="100" fill="none" />
                <image width="100" height="100" xlink:href="graphic.png" />
            </svg>
            </body></html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(input)
        pipeline.rebaseRelativeUrls(doc, "graphic.xhtml")
        val image = doc.selectFirst("image")
        org.junit.Assert.assertNotNull(image)
        assertTrue("普通 SVG 内部 image 标签应补齐 href 属性", image!!.hasAttr("href") && image.attr("href").isNotEmpty())
    }

    @Test
    fun testMergeSplitHtmlScopesIdsAndFragmentsOfLaterParts() {
        val tempZip = File.createTempFile("test_split_ids_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/part1.xhtml"))
            zip.write("""
                <html>
                <head><title>第一章</title></head>
                <body><p id="lead">Part 1</p><a href="#note">见注</a></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/part2.xhtml"))
            zip.write("""
                <html>
                <head><title>第一章</title></head>
                <body><p id="lead">Part 2</p><p id="note">Part 2 note</p><a href="#lead">回看</a></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val merged = pipeline.mergeSplitHtml(
                archive,
                listOf("Text/part1.xhtml", "Text/part2.xhtml"),
                chapterIndex = 0
            )

            // 分卷 2 的 id 必须加前缀，否则与分卷 1 同名 id 在合并后互相覆盖
            assertEquals("Part 1", merged.select("#lead").text())
            assertEquals("Part 2", merged.select("#part1_lead").text())
            assertEquals(1, merged.select("#part1_note").size)

            // 分卷 2 内的页内锚点必须同步指向加前缀后的目标
            assertEquals(1, merged.select("""a[href="#part1_lead"]""").size)
        }
    }

    @Test
    fun testMergeSplitHtmlKeepsCrossPartAnchorsIntact() {
        val tempZip = File.createTempFile("test_split_cross_anchor_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/part1.xhtml"))
            zip.write("""<html><body><p>Part 1</p></body></html>""".trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/part2.xhtml"))
            zip.write("""
                <html><body><p id="note">Note</p><a href="#shared">公共锚点</a><a href="#note">本卷锚点</a></body></html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val merged = pipeline.mergeSplitHtml(
                archive,
                listOf("Text/part1.xhtml", "Text/part2.xhtml"),
                chapterIndex = 0
            )

            // 指向分卷外部的锚点不能被误加前缀，否则链接全部失效
            assertEquals(1, merged.select("""a[href="#shared"]""").size)
            assertEquals(1, merged.select("""a[href="#part1_note"]""").size)
        }
    }

    @Test
    fun testMergeSplitHtmlPreservesStylesAndCombinesBodyNodes() {
        val tempZip = File.createTempFile("test_pipeline_split_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/part1.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                    <title>第一章</title>
                    <style>.style1 { color: red; }</style>
                    <link rel="stylesheet" href="../Styles/main.css"/>
                </head>
                <body>
                    <p class="style1">Part 1 Content</p>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Text/part2.xhtml"))
            zip.write("""
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                    <title>第一章</title>
                    <style>.style2 { color: blue; }</style>
                    <link rel="stylesheet" href="../Styles/main.css"/>
                </head>
                <body>
                    <p class="style2">Part 2 Content</p>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val merged = pipeline.mergeSplitHtml(archive, listOf("Text/part1.xhtml", "Text/part2.xhtml"))

            // 1. 验证合并后包含两部分的样式定义
            assertTrue("应保留 part1 的内联样式", merged.contains(".style1 { color: red; }"))
            assertTrue("应合并 part2 的内联样式", merged.contains(".style2 { color: blue; }"))

            // 2. 验证 stylesheet 链接已去重
            val linkCount = Regex("""link rel="stylesheet"""").findAll(merged).count()
            assertEquals("相同 href 的 link 标签应被去重", 1, linkCount)

            // 3. 验证正文节点合并
            assertTrue("应包含第一部分正文", merged.contains("Part 1 Content"))
            assertTrue("应包含第二部分正文", merged.contains("Part 2 Content"))
        }
    }

    @Test
    fun testProcessChapterHtmlAndLruCaching() {
        val tempZip = File.createTempFile("test_pipeline_cache_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("chapter.xhtml"))
            zip.write("""
                <?xml version="1.0" encoding="utf-8"?>
                <html>
                <body><p>Cache Content</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 42L,
                    index = 0,
                    title = "章",
                    resourcePath = "chapter.xhtml",
                    byteLength = 100L
                )
            )

            val result1 = pipeline.processChapterHtml(archive, 42L, "chapter.xhtml", chapters)
            val result2 = pipeline.processChapterHtml(archive, 42L, "chapter.xhtml", chapters)

            // 两次调用应返回相同内容且命中缓存
            assertEquals(result1, result2)
            assertFalse(result1.contains("<?xml"))

            // 清理缓存后重新生成依然正确
            pipeline.clearCache()
            val result3 = pipeline.processChapterHtml(archive, 42L, "chapter.xhtml", chapters)
            assertEquals(result1, result3)
        }
    }

    @Test
    fun testRebaseRelativeUrlsConvertsToAbsoluteNormalizedPaths() {
        val inputHtml = """
            <html>
            <head>
                <link rel="stylesheet" href="../Styles/style.css"/>
                <style>.c { color: red; }</style>
            </head>
            <body>
                <img src="../Images/pic1.jpg" alt="pic1" />
                <svg viewBox="0 0 100 100">
                    <image href="../Images/pic2.png" />
                    <image xlink:href="./pic3.png" />
                </svg>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml")

        val linkHref = doc.selectFirst("link[rel=stylesheet]")?.attr("href")
        assertEquals("/OEBPS/Styles/style.css", linkHref)

        val imgSrc = doc.selectFirst("img")?.attr("src")
        assertEquals("/OEBPS/Images/pic1.jpg", imgSrc)

        val svgImages = doc.select("image")
        assertEquals("/OEBPS/Images/pic2.png", svgImages[0].attr("href"))
        assertEquals("/OEBPS/Text/pic3.png", svgImages[1].attr("href"))
    }

    @Test
    fun testRebaseRelativeUrlsInjectsImageDimensions() {
        val tempZip = File.createTempFile("test_pipeline_dims_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            // 写入一个合法的 PNG 文件头 (宽 300, 高 500)
            val pngHeader = byteArrayOf(
                0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
                0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
                0x00, 0x00, 0x00, 0x0D, // IHDR chunk length = 13
                'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
                0x00, 0x00, 0x01, 0x2C, // width = 300
                0x00, 0x00, 0x01, 0xF4.toByte(), // height = 500
                0x08, 0x06, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00 // dummy CRC
            )
            zip.putNextEntry(ZipEntry("OEBPS/Images/cover.png"))
            zip.write(pngHeader)
            zip.closeEntry()

            // 写入一个 SVG 文件 (viewBox 0 0 400 600)
            val svgContent = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 600"><rect width="100%" height="100%"/></svg>"""
            zip.putNextEntry(ZipEntry("OEBPS/Images/ill.svg"))
            zip.write(svgContent.toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val inputHtml = """
                <html>
                <body>
                    <img src="../Images/cover.png" alt="Cover" />
                    <img src="../Images/ill.svg" alt="Illustration" />
                    <img src="../Images/cover.png" width="100" height="150" alt="Preserve" />
                </body>
                </html>
            """.trimIndent()

            val doc = org.jsoup.Jsoup.parse(inputHtml)
            pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml", archive, bookId = 1L)

            val imgs = doc.select("img")
            assertEquals(3, imgs.size)

            // 1. 验证 PNG 注入了提取的 300x500 固有宽高
            assertEquals("300", imgs[0].attr("width"))
            assertEquals("500", imgs[0].attr("height"))

            // 2. 验证 SVG 注入了 viewBox 的 400x600 宽高
            assertEquals("400", imgs[1].attr("width"))
            assertEquals("600", imgs[1].attr("height"))

            // 3. 验证原书已有有效宽高的标签保持原样，不被暴力覆盖
            assertEquals("100", imgs[2].attr("width"))
            assertEquals("150", imgs[2].attr("height"))
        }
    }

    @Test
    fun testMergeSplitHtmlWithStyleScopingAndRebasing() {
        val tempZip = File.createTempFile("test_split_scoping_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Text/part1.xhtml"))
            zip.write("""
                <html>
                <head><style>.p1 { color: red; }</style></head>
                <body><img src="../Images/part1.png"/><p>Part 1</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/part2.xhtml"))
            zip.write("""
                <html>
                <head><style>.p2 { color: blue; }</style></head>
                <body><img src="../Images/part2.png"/><p>Part 2</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 1L,
                    index = 3,
                    title = "第三章",
                    resourcePath = "OEBPS/Text/part1.xhtml|OEBPS/Text/part2.xhtml",
                    byteLength = 200L
                )
            )

            val resultHtml = pipeline.processChapterHtml(archive, 1L, "OEBPS/Text/part1.xhtml", chapters)

            // 1. 验证相对路径已全部变为绝对路径
            assertTrue(resultHtml.contains("""src="/OEBPS/Images/part1.png""""))
            assertTrue(resultHtml.contains("""src="/OEBPS/Images/part2.png""""))

            // 2. 验证 style 标签打上了 data-chapter-index="3"
            assertTrue(resultHtml.contains("""data-chapter-index="3""""))

            // 3. 验证外壳直接包装标准 section.mr-chapter，杜绝多余的 #mr-active-stage 节点
            assertFalse("不应强行包裹 #mr-active-stage", resultHtml.contains("""id="mr-active-stage""""))
            assertTrue("应输出标准 section.mr-chapter 结构", resultHtml.contains("""<section class="mr-chapter""""))
            assertTrue(resultHtml.contains("""id="chapter-3""""))
        }
    }

    @Test
    fun testCleanPathPreservesHashInFilename() {
        val tempZip = File.createTempFile("test_hash_filename_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("""
                <html>
                <head><title>C# Guide</title></head>
                <body><p>Welcome to C#</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 1L,
                    index = 0,
                    title = "C# Guide",
                    resourcePath = "Text/C#_Guide.xhtml",
                    byteLength = 100L
                )
            )

            val resultHtml = pipeline.processChapterHtml(archive, 1L, "Text/C#_Guide.xhtml", chapters)
            assertTrue("文件名包含 # 时不应被截断，正文应被成功读取", resultHtml.contains("Welcome to C#"))
            assertTrue("外壳应包含正确的章节 ID", resultHtml.contains("""id="chapter-0""""))
        }
    }

    @Test
    fun testRebaseRelativeUrlsHandlesInlineStylesAndMediaTags() {
        val inputHtml = """
            <html>
            <head>
                <style>
                    body { background: url('../Images/bg_header.png'); }
                </style>
            </head>
            <body>
                <div style="background-image: url('../Images/box_bg.png'); color: black;">
                    <video src="../Media/video.mp4" poster="../Images/poster.jpg"></video>
                    <audio src="../Media/audio.mp3">
                        <source src="../Media/audio_fallback.mp3" type="audio/mpeg"/>
                    </audio>
                </div>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml")

        val divStyle = doc.selectFirst("div")?.attr("style")
        assertTrue("div 标签内联 style url 应被绝对化变基", divStyle?.contains("/OEBPS/Images/box_bg.png") == true)

        val videoSrc = doc.selectFirst("video")?.attr("src")
        assertEquals("/OEBPS/Media/video.mp4", videoSrc)

        val videoPoster = doc.selectFirst("video")?.attr("poster")
        assertEquals("/OEBPS/Images/poster.jpg", videoPoster)

        val audioSrc = doc.selectFirst("audio")?.attr("src")
        assertEquals("/OEBPS/Media/audio.mp3", audioSrc)

        val sourceSrc = doc.selectFirst("source")?.attr("src")
        assertEquals("/OEBPS/Media/audio_fallback.mp3", sourceSrc)
    }

    @Test
    fun testLruCacheKeyIncludesChapterIndex() {
        val tempZip = File.createTempFile("test_multi_anchor_cache_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("content.xhtml"))
            zip.write("""
                <html>
                <body>
                    <h2 id="sec1">Section 1</h2>
                    <p>Text 1</p>
                    <h2 id="sec2">Section 2</h2>
                    <p>Text 2</p>
                </body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 10L,
                    index = 0,
                    title = "Sec 1",
                    resourcePath = "content.xhtml#sec1",
                    byteLength = 50L
                ),
                Chapter(
                    bookId = 10L,
                    index = 1,
                    title = "Sec 2",
                    resourcePath = "content.xhtml#sec2",
                    byteLength = 50L
                )
            )

            // 先后请求同文件的两个不同章节
            val res0 = pipeline.processChapterHtml(archive, 10L, "content.xhtml#sec1", chapters)
            val res1 = pipeline.processChapterHtml(archive, 10L, "content.xhtml#sec2", chapters)

            assertTrue("第0章外壳应带有 chapter-0", res0.contains("""id="chapter-0""""))
            assertTrue("第1章外壳应带有 chapter-1", res1.contains("""id="chapter-1""""))
        }
    }

    @Test
    fun testCleanPathPreservesHashInFilenameWithAnchor() {
        val tempZip = File.createTempFile("test_hash_filename_anchor_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C#_Guide.xhtml"))
            zip.write("""
                <html>
                <head><title>C# Guide</title></head>
                <body><h2 id="intro">Intro to C#</h2><p>Content</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapters = listOf(
                Chapter(
                    bookId = 1L,
                    index = 0,
                    title = "C# Guide Intro",
                    resourcePath = "Text/C#_Guide.xhtml#intro",
                    byteLength = 100L
                )
            )

            val resultHtml = pipeline.processChapterHtml(archive, 1L, "Text/C#_Guide.xhtml#intro", chapters)
            assertTrue("文件名包含 # 且带有锚点时，正文应被成功读取而不被截断为 C", resultHtml.contains("Intro to C#"))
            assertTrue("外壳应包含正确的章节 ID", resultHtml.contains("""id="chapter-0""""))
        }
    }

    @Test
    fun testRebaseRelativeUrlsHandlesTrackTag() {
        val inputHtml = """
            <html>
            <body>
                <video src="../Media/video.mp4">
                    <track src="../Media/subtitles_zh.vtt" kind="subtitles" srclang="zh"/>
                </video>
            </body>
            </html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(inputHtml)
        pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml")

        val trackSrc = doc.selectFirst("track")?.attr("src")
        assertEquals("/OEBPS/Media/subtitles_zh.vtt", trackSrc)
    }

    @Test
    fun testProcessChapterHtmlWithResolvedChapter() {
        val tempZip = File.createTempFile("test_pipeline_resolved_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("chapter_resolved.xhtml"))
            zip.write("""
                <?xml version="1.0" encoding="utf-8"?>
                <html>
                <head><title>Resolved Test</title></head>
                <body><p>Resolved Content</p></body>
                </html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(
                bookId = 99L,
                index = 5,
                title = "第五章",
                resourcePath = "chapter_resolved.xhtml",
                byteLength = 100L
            )

            // 即使 chapters 列表为空，只要传入了 resolvedChapter，就能直接解析并包装出正确的 chapter-5
            val result1 = pipeline.processChapterHtml(
                archive = archive,
                bookId = 99L,
                targetPath = "chapter_resolved.xhtml",
                chapters = emptyList(),
                resolvedChapter = chapter
            )

            assertTrue("外壳应包含正确的章节 ID", result1.contains("""id="chapter-5""""))
            assertTrue("应包含正文内容", result1.contains("Resolved Content"))
            assertFalse("不应包含多余的舞台外壳", result1.contains("""id="mr-active-stage""""))
            assertTrue("应包含标准 section.mr-chapter 结构", result1.contains("""<section class="mr-chapter""""))

            // 第二次调用直接命中缓存
            val result2 = pipeline.processChapterHtml(
                archive = archive,
                bookId = 99L,
                targetPath = "chapter_resolved.xhtml",
                resolvedChapter = chapter
            )
            assertEquals("两次调用结果应完全一致并命中缓存", result1, result2)
        }
    }

    @Test
    fun testRebaseRelativeUrlsExtractsJpegDimensionsPastLargeExifSegment() {
        val tempZip = File.createTempFile("test_jpeg_large_exif_", ".epub").apply { deleteOnExit() }
        val jpegBytes = java.io.ByteArrayOutputStream().apply {
            // SOI (0xFF 0xD8)
            write(0xFF)
            write(0xD8)
            // APP1 (0xFF 0xE1) 段长度 8192 字节 (超过初始 4096 字节缓冲区)
            write(0xFF)
            write(0xE1)
            val app1Len = 8192
            write((app1Len ushr 8) and 0xFF)
            write(app1Len and 0xFF)
            write(ByteArray(app1Len - 2) { 0x20 })
            // SOF0 (0xFF 0xC0) 段：宽 1080，高 1520
            write(0xFF)
            write(0xC0)
            write(0x00)
            write(0x11) // length = 17
            write(0x08) // precision = 8
            write((1520 ushr 8) and 0xFF)
            write(1520 and 0xFF)
            write((1080 ushr 8) and 0xFF)
            write(1080 and 0xFF)
            write(ByteArray(10))
            // EOI (0xFF 0xD9)
            write(0xFF)
            write(0xD9)
        }.toByteArray()

        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Images/spread.jpg"))
            zip.write(jpegBytes)
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val doc = org.jsoup.Jsoup.parse("""<html><body><img src="../Images/spread.jpg"/></body></html>""")
            pipeline.rebaseRelativeUrls(doc, "OEBPS/Text/ch1.xhtml", archive, bookId = 77L)
            val img = doc.selectFirst("img")!!
            assertEquals("1080", img.attr("width"))
            assertEquals("1520", img.attr("height"))
        }
    }

    @Test
    fun testRebaseImageMarksBlockImageAndImageContainer() {
        val input = """
            <html><body>
            <p><img src="chapter1.png" alt="独占插图" /></p>
            <figure><img src="chapter2.png" alt="Figure插图" /><figcaption>插画说明</figcaption></figure>
            <div><a><img src="chapter3.png" alt="链接包裹插图" /></a></div>
            </body></html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(input)
        pipeline.rebaseRelativeUrls(doc, "chapter.xhtml")

        val p = doc.selectFirst("p")!!
        val pImg = p.selectFirst("img")!!
        assertTrue("单图段落应获得 mr-image-container 类", p.hasClass("mr-image-container"))
        assertTrue("独占段落插图应获得 mr-block-img 类", pImg.hasClass("mr-block-img"))

        val figure = doc.selectFirst("figure")!!
        val figImg = figure.selectFirst("img")!!
        assertTrue("Figure 容器应获得 mr-image-container 类", figure.hasClass("mr-image-container"))
        assertTrue("Figure 内插图应获得 mr-block-img 类", figImg.hasClass("mr-block-img"))

        val div = doc.selectFirst("div")!!
        val divImg = div.selectFirst("img")!!
        assertTrue("<a> 包裹的独占单图父容器应获得 mr-image-container 类", div.hasClass("mr-image-container"))
        assertTrue("<a> 包裹的独占单图应获得 mr-block-img 类", divImg.hasClass("mr-block-img"))
    }

    @Test
    fun testRebaseImageMarksInlineImageWhenSurroundedByText() {
        val input = """
            <html><body>
            <p>请按 <img src="button_a.png" width="16" height="16" /> 键继续，或点击 <img src="icon.png" /> 图标。</p>
            </body></html>
        """.trimIndent()

        val doc = org.jsoup.Jsoup.parse(input)
        pipeline.rebaseRelativeUrls(doc, "chapter.xhtml")

        val p = doc.selectFirst("p")!!
        val imgs = p.select("img")
        assertFalse("有文字混排的段落不应获得 mr-image-container 类", p.hasClass("mr-image-container"))
        assertEquals(2, imgs.size)
        assertTrue("行内混排小图应打上 mr-inline-img 类", imgs[0].hasClass("mr-inline-img"))
        assertTrue("行内未标注尺寸的小图也应打上 mr-inline-img 类", imgs[1].hasClass("mr-inline-img"))
        assertFalse("行内图不应打上 mr-block-img 类", imgs[0].hasClass("mr-block-img"))
    }

    @Test
    fun testWrapInStageStructureMarksSingleIllustrationChapter() {
        val doc = org.jsoup.Jsoup.parse("<html><body><p class=\"mr-image-container\"><img class=\"mr-block-img\" src=\"cover.jpg\" /></p></body></html>")
        val html = pipeline.wrapInStageStructure(doc, chapterIndex = 0, isSingleIllustration = true)
        assertTrue("单图彩插章节应在外壳 section 上添加 mr-single-illustration-chapter 类", html.contains("mr-single-illustration-chapter"))
    }

    @Test
    fun testProcessChapterKeepsConsecutiveImageContainersFlatForRuntimeLayout() {
        val tempZip = File.createTempFile("test_flat_images_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("chapter.xhtml"))
            zip.write("""
                <html><body>
                <figure class="illust"><img src="land1.jpg" width="2000" height="1400" /></figure>
                <figure class="illust"><img src="land2.jpg" width="2000" height="1400" /></figure>
                <figure class="illust"><img src="land3.jpg" width="2000" height="1400" /></figure>
                </body></html>
            """.trimIndent().toByteArray())
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(
                bookId = 55L,
                index = 0,
                title = "彩插",
                resourcePath = "chapter.xhtml",
                byteLength = 200L
            )
            val html = pipeline.processChapterHtml(archive, 55L, "chapter.xhtml", listOf(chapter))
            val doc = org.jsoup.Jsoup.parse(html)
            assertEquals("应平铺保留全部 3 个 mr-image-container", 3, doc.select(".mr-image-container").size)
        }
    }

    @Test
    fun testSelfClosingNonVoidXhtmlTagsBodyStylesFixedViewportAndAnchorRebase() {
        val tempZip = File.createTempFile("test_xhtml_compat_", ".epub").apply { deleteOnExit() }
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
            0x00, 0x00, 0x00, 0x0D,
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00, 0x00, 0x03, 0x20, // 800
            0x00, 0x00, 0x04, 0xB0.toByte(), // 1200
            0x08, 0x06, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00
        )
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Images/pic 1.png"))
            zip.write(pngHeader)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml">
                <head>
                    <title/>
                    <meta name="viewport" content="width=800, height=1200"/>
                    <link rel="stylesheet" href="../Styles/head.css"/>
                    <script src="unused.js"/>
                </head>
                <body>
                    <style>.body-rule { color: green; }</style>
                    <a id="top"/>
                    <div class="spacer"/>
                    <p>正文完好无损 <a href="../Text/ch2.xhtml#note1">注释</a></p>
                    <svg viewBox="0 0 800 1200"><title>cover</title><g><image xlink:href="../Images/pic%201.png"/></g></svg>
                </body>
                </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(bookId = 88L, index = 0, title = "Ch1", resourcePath = "OEBPS/Text/ch1.xhtml")
            val json = pipeline.processChapterBundleJson(
                archive = archive,
                bookId = 88L,
                targetPath = "OEBPS/Text/ch1.xhtml",
                chapters = listOf(chapter),
                resourcePrefix = "/books/compat-uuid/"
            )
            val payload = ReaderJson.decodeFromString<ChapterBundlePayload>(json)

            assertTrue(
                "title/> 展开后 head stylesheet 不应被吞噬",
                payload.externalCssUrls.contains("/books/compat-uuid/OEBPS/Styles/head.css")
            )
            assertTrue("body 内 style 应被提取", payload.inlineCss.contains(".body-rule"))
            assertTrue("固定版式 viewport 应被提取", payload.isFixedLayout)
            assertEquals(800, payload.viewportWidth)
            assertEquals(1200, payload.viewportHeight)
            assertTrue("script/> 展开后正文不应被删除", payload.sectionHtml.contains("正文完好无损"))
            assertTrue(
                "书内相对链接应正确变基并保留锚点",
                payload.sectionHtml.contains("""href="/books/compat-uuid/OEBPS/Text/ch2.xhtml#note1"""")
            )
            assertTrue(
                "含空格图片应被按段编码并注入固有宽高",
                payload.sectionHtml.contains("""src="/books/compat-uuid/OEBPS/Images/pic%201.png"""")
            )
            assertTrue(payload.sectionHtml.contains("""width="800""""))
            assertTrue(payload.sectionHtml.contains("""height="1200""""))
        }
    }

    @Test
    fun testTransformHtmlZeroBacktrackSelfClosingExpansionRespectsQuotedAttrsAndVoidTags() {
        val input = """<div data-note="x/>y" class="box" /><br/><img src="a.png"/><span/>"""
        val output = pipeline.transformHtml(input)
        assertEquals(
            """<div data-note="x/>y" class="box"></div><br/><img src="a.png"/><span></span>""",
            output
        )
    }

    @Test
    fun testResolveImgDimensionsPreservesPercentageWidthAndInjectsAspectRatio() {
        val tempZip = File.createTempFile("test_pct_img_", ".epub").apply { deleteOnExit() }
        val pngHeader = byteArrayOf(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
            0x00, 0x00, 0x00, 0x0D,
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00, 0x00, 0x02, 0x58, // 600
            0x00, 0x00, 0x02, 0x04, // 516
            0x08, 0x06, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00
        )
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Images/diagram.png"))
            zip.write(pngHeader)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write(
                """
                <html><body>
                <div class="chatu"><img id="pct" width="50%" src="../Images/diagram.png"/></div>
                <div class="chatu"><img id="styled" width="40%" style="border-radius: 4px" src="../Images/diagram.png"/></div>
                <div class="fenge"><img id="bare" src="../Images/diagram.png"/></div>
                </body></html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(bookId = 99L, index = 0, title = "Ch1", resourcePath = "OEBPS/Text/ch1.xhtml")
            val html = pipeline.processChapterHtml(archive, 99L, "OEBPS/Text/ch1.xhtml", listOf(chapter))
            val doc = org.jsoup.Jsoup.parse(html)

            val pctImg = doc.getElementById("pct")!!
            assertEquals("50%", pctImg.attr("width"))
            assertFalse("百分比宽图片不应被注入像素 height 属性", pctImg.hasAttr("height"))
            assertEquals("aspect-ratio: 600 / 516;", pctImg.attr("style"))

            val styledImg = doc.getElementById("styled")!!
            assertEquals("40%", styledImg.attr("width"))
            assertEquals("border-radius: 4px; aspect-ratio: 600 / 516;", styledImg.attr("style"))

            val bareImg = doc.getElementById("bare")!!
            assertEquals("600", bareImg.attr("width"))
            assertEquals("516", bareImg.attr("height"))
            assertFalse("未声明尺寸的图片应回填像素属性而非内联 aspect-ratio", bareImg.hasAttr("style"))

            val illustrations = pipeline.harvestChapterIllustrations(archive, 99L, chapter)
            assertEquals("百分比宽插图仍应通过固有尺寸被画廊收集", 3, illustrations.size)
            assertEquals(600, illustrations[0].width)
            assertEquals(516, illustrations[0].height)
        }
    }

    @Test
    fun testHarvestIllustrationsAlignsBlockIndexWithDomBlockOrder() {
        val tempZip = File.createTempFile("test_illust_block_index_", ".epub").apply { deleteOnExit() }
        val pngHeader200 = byteArrayOf(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
            0x00, 0x00, 0x00, 0x0D,
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00, 0x00, 0x00, 0xC8.toByte(),
            0x00, 0x00, 0x00, 0xC8.toByte(),
            0x08, 0x06, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00
        )
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Images/scene.png"))
            zip.write(pngHeader200)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write(
                """
                <html><body>
                    <h1>Title</h1>
                    <p>First paragraph</p>
                    <p>Second paragraph</p>
                    <figure><img src="../Images/scene.png" alt="Scene"/></figure>
                </body></html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(bookId = 102L, index = 0, title = "Ch1", resourcePath = "OEBPS/Text/ch1.xhtml")
            val illustrations = pipeline.harvestChapterIllustrations(archive, 102L, chapter)
            assertEquals(1, illustrations.size)
            // DOM BLOCK_SELECTOR order: 0=h1, 1=p, 2=p, 3=figure, 4=img
            assertEquals(4, illustrations[0].blockIndex)
        }
    }

    @Test
    fun testFootnoteIconsAreExcludedFromIllustrationsAndMarkedInline() {
        val tempZip = File.createTempFile("test_footnote_icons_", ".epub").apply { deleteOnExit() }
        val pngHeader200 = byteArrayOf(
            0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
            0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte(),
            0x00, 0x00, 0x00, 0x0D,
            'I'.code.toByte(), 'H'.code.toByte(), 'D'.code.toByte(), 'R'.code.toByte(),
            0x00, 0x00, 0x00, 0xC8.toByte(), // 200
            0x00, 0x00, 0x00, 0xC8.toByte(), // 200
            0x08, 0x06, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00
        )
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Images/note.png"))
            zip.write(pngHeader200)
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write(
                """
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                    <p>
                        多看注释<a class="duokan-footnote" href="#note_1" id="noteref_1"><img id="dk" class="duokan-footnote" src="../Images/note.png"/></a>
                        微信注释<img id="wx" class="qqreader-footnote" alt="制：地名。" src="../Images/note.png"/>
                        掌阅注释<img id="zy" class="zhangyue-footnote" zy-footnote="掌阅注释正文" src="../Images/note.png"/>
                        掌阅内联注释<img id="zyspan" class="epub-footnote" alt="内联注释正文" src="../Images/note.png"/>
                        阅微注释<span class="reader_footer_note js_readerFooterNote" data-wr-footernote="阅微注释正文"></span>
                        EPUB3注释<a epub:type="noteref" href="#note_2"><img id="e3" src="../Images/note.png"/></a>
                        术语注释<a epub:type="glossref" href="#gl1"><img id="gl" src="../Images/note.png"/></a>
                    </p>
                    <aside id="note_2" epub:type="footnote">脚注正文</aside>
                    <aside id="gl1" epub:type="glossdef">术语正文</aside>
                </body>
                </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(bookId = 101L, index = 0, title = "Ch1", resourcePath = "OEBPS/Text/ch1.xhtml")
            val html = pipeline.processChapterHtml(archive, 101L, "OEBPS/Text/ch1.xhtml", listOf(chapter))
            val doc = org.jsoup.Jsoup.parse(html)

            for (id in listOf("dk", "wx", "zy", "zyspan", "e3", "gl")) {
                val img = doc.getElementById(id)!!
                assertTrue("$id 应获得 mr-inline-img 类", img.hasClass("mr-inline-img"))
                assertTrue("$id 应获得 mr-footnote-icon 类", img.hasClass("mr-footnote-icon"))
                assertFalse("$id 不应被标为块级插图", img.hasClass("mr-block-img"))
            }
            assertEquals("微信读书弹注 alt 文本应原样保留", "制：地名。", doc.getElementById("wx")!!.attr("alt"))
            assertEquals("掌阅弹注属性应原样保留", "掌阅注释正文", doc.getElementById("zy")!!.attr("zy-footnote"))
            assertEquals("阅微弹注 span 应保留", "阅微注释正文", doc.selectFirst(".js_readerFooterNote")!!.attr("data-wr-footernote"))

            val illustrations = pipeline.harvestChapterIllustrations(archive, 101L, chapter)
            assertTrue("200x200 弹注图标不应进入插图画廊", illustrations.isEmpty())
        }
    }

    @Test
    fun testPreservesChapterAndInlineLanguageAttributes() {
        val tempZip = File.createTempFile("test_chapter_lang_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Text/ch1.xhtml"))
            zip.write(
                """
                <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="rus">
                <body>
                    <p>Привет, <span id="quote" xml:lang="fre">bonjour</span> и <em id="de" lang="de_de">Hallo</em>.</p>
                </body>
                </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(bookId = 103L, index = 0, title = "Ch1", resourcePath = "OEBPS/Text/ch1.xhtml")
            val bundle = pipeline.processChapterBundle(archive, 103L, "OEBPS/Text/ch1.xhtml", listOf(chapter))
            val doc = org.jsoup.Jsoup.parseBodyFragment(bundle.payload.sectionHtml)
            val section = doc.selectFirst("section.mr-chapter")!!
            assertEquals("ru", section.attr("lang"))
            assertEquals("fr", doc.getElementById("quote")!!.attr("lang"))
            assertEquals("de-DE", doc.getElementById("de")!!.attr("lang"))
        }
    }

    @Test
    fun testPreservesDocumentDirAndSplitPartLangAndDirAttributes() {
        val tempZip = File.createTempFile("test_chapter_dir_", ".epub").apply { deleteOnExit() }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("OEBPS/Text/part1.xhtml"))
            zip.write(
                """
                <html xmlns="http://www.w3.org/1999/xhtml" lang="ar" dir="rtl">
                <body><p>مرحبا بالعالم</p></body>
                </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/Text/part2.xhtml"))
            zip.write(
                """
                <html xmlns="http://www.w3.org/1999/xhtml" lang="en" dir="ltr">
                <body><p id="en-note">English appendix</p></body>
                </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        EpubArchive.open(tempZip).use { archive ->
            val chapter = Chapter(
                bookId = 104L,
                index = 0,
                title = "Ch1",
                resourcePath = "OEBPS/Text/part1.xhtml|OEBPS/Text/part2.xhtml"
            )
            val bundle = pipeline.processChapterBundle(archive, 104L, "OEBPS/Text/part1.xhtml", listOf(chapter))
            val doc = org.jsoup.Jsoup.parseBodyFragment(bundle.payload.sectionHtml)
            val section = doc.selectFirst("section.mr-chapter")!!
            assertEquals("ar", section.attr("lang"))
            assertEquals("rtl", section.attr("dir"))
            val noteWrapper = doc.getElementById("part1_en-note")!!.parent()!!
            assertEquals("en", noteWrapper.attr("lang"))
            assertEquals("ltr", noteWrapper.attr("dir"))
        }
    }
}
