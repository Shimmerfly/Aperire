package com.dollchestra.aperire.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset

class TxtParserTest {

    @Test
    fun testDetectCharsetUtf8() {
        val sampleUtf8 = "这是一段标准的中文UTF-8编码文本".toByteArray(Charsets.UTF_8)
        val charset = TxtParser.detectCharset(sampleUtf8)
        assertEquals(Charsets.UTF_8, charset)
    }

    @Test
    fun testDetectCharsetGbk() {
        val gbkCharset = Charset.forName("GBK")
        val sampleGbk = "这是一段GBK编码的中文小说内容".toByteArray(gbkCharset)
        val detected = TxtParser.detectCharset(sampleGbk)
        assertEquals(Charset.forName("GB18030"), detected)
    }

    @Test
    fun testMatchChapterTitle() {
        assertEquals("第一章 初始之旅", TxtParser.matchChapterTitle("第一章 初始之旅"))
        assertEquals("第105回 英雄相聚", TxtParser.matchChapterTitle("  第105回 英雄相聚  "))
        assertEquals("Chapter 1 Beginning", TxtParser.matchChapterTitle("Chapter 1 Beginning"))
        assertEquals("楔子", TxtParser.matchChapterTitle("楔子"))
        assertNull(TxtParser.matchChapterTitle("今天天气不错，我和朋友去散步。"))
    }

    @Test
    fun testExtractChapters() {
        val text = """
            序言内容，这里是前言部分。
            第一章 风起云涌
            江畔春草青青，剑客独行。
            第二章 刀光剑影
            决战紫禁之巅。
        """.trimIndent()

        val inputStream = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))
        val chapters = TxtParser.extractChaptersWithCount(inputStream, Charsets.UTF_8).chapters

        assertEquals(3, chapters.size)
        assertEquals("序言", chapters[0].title)
        assertEquals("第一章 风起云涌", chapters[1].title)
        assertEquals("第二章 刀光剑影", chapters[2].title)
    }

    @Test
    fun testParseContentToHtml() {
        val raw = """
            第一章 <风起 & 云涌>
            江畔"春草"青青。
            '剑客'独行 & 远望。
        """.trimIndent()

        val html = TxtParser.parseContentToHtml(raw, 1)
        val expected = "<section class=\"mr-chapter\" id=\"chapter-1\" data-chapter-index=\"1\">" +
            "<h2>第一章 &lt;风起 &amp; 云涌&gt;</h2>" +
            "<p>江畔&quot;春草&quot;青青。</p>" +
            "<p>&#39;剑客&#39;独行 &amp; 远望。</p>" +
            "</section>"
        assertEquals(expected, html)
    }

    @Test
    fun testExtractChaptersWithResourcePath() {
        val text = """
            序言内容
            第一章 风起云涌
            江畔春草青青。
            第二章 刀光剑影
            决战紫禁之巅。
        """.trimIndent()

        val inputStream = ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))
        val chapters = TxtParser.extractChaptersWithCount(inputStream, Charsets.UTF_8).chapters

        assertEquals(3, chapters.size)
        assertEquals("chapter_0.html", chapters[0].resourcePath)
        assertEquals("chapter_1.html", chapters[1].resourcePath)
        assertEquals("chapter_2.html", chapters[2].resourcePath)
        assertEquals("chapter_0.html", chapters[0].primaryResourcePath)
        assertEquals("chapter_1.html", chapters[1].primaryResourcePath)
        assertEquals("chapter_2.html", chapters[2].primaryResourcePath)
    }

    @Test
    fun testExtractChaptersWithWindowsCrlf() {
        // Windows \r\n 换行符测试
        val text = "序言内容\r\n第一章 真实开篇\r\n正文内容第一行\r\n第二章 风暴来临\r\n正文第二行\r\n"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val inputStream = ByteArrayInputStream(bytes)
        val chapters = TxtParser.extractChaptersWithCount(inputStream, Charsets.UTF_8).chapters

        assertEquals(3, chapters.size)
        assertEquals("序言", chapters[0].title)
        assertEquals("第一章 真实开篇", chapters[1].title)
        assertEquals("第二章 风暴来临", chapters[2].title)

        // 验证物理切片能否精准还原内容
        val ch1Bytes = bytes.sliceArray(chapters[1].startByteOffset.toInt() until (chapters[1].startByteOffset + chapters[1].byteLength).toInt())
        val ch1Text = String(ch1Bytes, Charsets.UTF_8)
        assertTrue(ch1Text.startsWith("第一章 真实开篇\r\n"))
        assertTrue(ch1Text.contains("正文内容第一行\r\n"))

        val ch2Bytes = bytes.sliceArray(chapters[2].startByteOffset.toInt() until (chapters[2].startByteOffset + chapters[2].byteLength).toInt())
        val ch2Text = String(ch2Bytes, Charsets.UTF_8)
        assertTrue(ch2Text.startsWith("第二章 风暴来临\r\n"))
        assertTrue(ch2Text.contains("正文第二行\r\n"))
    }

    @Test
    fun testDetectCharsetEmptyBytesReturnsUtf8() {
        assertEquals(Charsets.UTF_8, TxtParser.detectCharset(ByteArray(0)))
    }

    @Test
    fun testExtractChaptersUtf16LeAndBeWith0x0ALowByteCharacters() {
        // “上”(U+4E0A) 与 “强”(U+5F3A) 低字节均为 0x0A ('\n')，验证 UTF-16LE/BE 不会将汉字腰斩或错位
        val text = "序言 强者至上\r\n第一章 迎难而上\r\n她是最强剑客，凌驾于九天之上。\r\n第二章 至高无上\r\n终局之战。\r\n"

        for (charset in listOf(Charsets.UTF_16LE, Charsets.UTF_16BE)) {
            val bom = if (charset == Charsets.UTF_16LE) {
                byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            } else {
                byteArrayOf(0xFE.toByte(), 0xFF.toByte())
            }
            val fullBytes = bom + text.toByteArray(charset)
            assertEquals(charset, TxtParser.detectCharset(fullBytes))

            val result = TxtParser.extractChaptersWithCount(ByteArrayInputStream(fullBytes), charset)
            val chapters = result.chapters
            assertEquals(3, chapters.size)
            assertEquals("序言", chapters[0].title)
            assertEquals("第一章 迎难而上", chapters[1].title)
            assertEquals("第二章 至高无上", chapters[2].title)

            val tmp = File.createTempFile("txt_utf16_", ".txt").apply {
                writeBytes(fullBytes)
                deleteOnExit()
            }
            val ch1Html = FileInputStream(tmp).channel.use { ch ->
                TxtParser.loadChapterHtml(ch, charset.name(), chapters[1])
            }
            assertTrue(ch1Html.contains("<section class=\"mr-chapter\" id=\"chapter-1\" data-chapter-index=\"1\">"))
            assertTrue(ch1Html.contains("<h2>第一章 迎难而上</h2>"))
            assertTrue(ch1Html.contains("<p>她是最强剑客，凌驾于九天之上。</p>"))
        }
    }

    @Test
    fun testLoadChapterSnippet() {
        val text = """
            第一章 标题测试
            这是第一段内容，用来作为摘要提取测试。
            这是第二段内容。
        """.trimIndent()
        val bytes = text.toByteArray(Charsets.UTF_8)
        val chapters = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytes), Charsets.UTF_8).chapters
        assertEquals(1, chapters.size)

        val tmp = File.createTempFile("txt_snippet_", ".txt").apply {
            writeBytes(bytes)
            deleteOnExit()
        }
        val snippet = FileInputStream(tmp).channel.use { ch ->
            TxtParser.loadChapterSnippet(ch, "UTF-8", chapters[0], maxLength = 10)
        }
        assertEquals("这是第一段内容，用来", snippet)

        val textNoTitle = "没有标题的第一段内容\n第二段内容"
        val bytesNoTitle = textNoTitle.toByteArray(Charsets.UTF_8)
        val chaptersNoTitle = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytesNoTitle), Charsets.UTF_8).chapters
        val tmpNoTitle = File.createTempFile("txt_snippet_notitle_", ".txt").apply {
            writeBytes(bytesNoTitle)
            deleteOnExit()
        }
        val snippetNoTitle = FileInputStream(tmpNoTitle).channel.use { ch ->
            TxtParser.loadChapterSnippet(ch, "UTF-8", chaptersNoTitle[0], maxLength = 6)
        }
        assertEquals("没有标题的第", snippetNoTitle)
    }

    @Test
    fun testDetectCharsetWithTruncatedUtf8TrailingByteDoesNotFallbackToGbk() {
        val full = "这是标准UTF-8中文文本，用来测试在采样边界恰好切断多字节汉字时能否正确探测UTF-8而不误判为GB18030"
        val bytes = full.toByteArray(Charsets.UTF_8)
        // 切断最后 1 或 2 字节（处于末尾多字节汉字内部）
        val truncated = bytes.copyOf(bytes.size - 1)
        assertEquals(Charsets.UTF_8, TxtParser.detectCharset(truncated))
    }

    @Test
    fun testUtf8FastValidatorRejectsOverlongAndSurrogateSequences() {
        assertTrue(isValidUtf8("Hello 世界 🌍".toByteArray(Charsets.UTF_8)))
        // Overlong 2-byte encoding of ASCII '/' (0xC0 0xAF)
        assertTrue(!isValidUtf8(byteArrayOf(0xC0.toByte(), 0xAF.toByte())))
        // UTF-16 surrogate U+D800 encoded in UTF-8 (0xED 0xA0 0x80)
        assertTrue(!isValidUtf8(byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte())))
    }

    @Test
    fun testMatchChapterTitleSpacedDecorativeAndSpecialVariants() {
        assertEquals("第 1 章", TxtParser.matchChapterTitle("第 1 章"))
        assertEquals("第 134 章", TxtParser.matchChapterTitle("  第 134 章  "))
        assertEquals("第 一 章 初遇", TxtParser.matchChapterTitle("第 一 章 初遇"))
        assertEquals("第１２话 决胜", TxtParser.matchChapterTitle("第１２话 决胜"))
        assertEquals("☆、第1章 启程", TxtParser.matchChapterTitle("☆、第1章 启程"))
        assertEquals("【第二章】重逢", TxtParser.matchChapterTitle("【第二章】重逢"))
        assertEquals("番外一 婚后日常", TxtParser.matchChapterTitle("番外一 婚后日常"))
        assertEquals("番外 2：甜饼", TxtParser.matchChapterTitle("番外 2：甜饼"))
        assertEquals("Chapter IV: Finale", TxtParser.matchChapterTitle("Chapter IV: Finale"))
        assertEquals("Prologue", TxtParser.matchChapterTitle("Prologue"))

        // Prose sentences must NOT be falsely classified as headings.
        assertNull(TxtParser.matchChapterTitle("第四局比赛结束的那一瞬间，他转身离开了赛场。"))
        assertNull(TxtParser.matchChapterTitle("第一章里他曾经说过这样一句话。"))
        assertNull(TxtParser.matchChapterTitle("第一百回他终于明白了真相。"))
        assertNull(TxtParser.matchChapterTitle("序言里写满了作者的感慨。"))
    }

    @Test
    fun testExtractSpacedChaptersIgnoresAuthorNumberedNotes() {
        val text = buildString {
            appendLine("文案：电竞小说")
            appendLine("第 1 章")
            appendLine("正文第一段内容。")
            appendLine("1.作者普通玩家，操作都是yy。")
            appendLine("2.角色言论与作者无关。")
            appendLine("第 2 章")
            appendLine("1.5秒，在三人包夹下他反杀了对手。")
            appendLine("第 3 章")
            appendLine("番外一 婚后日常")
            appendLine("番外正文。")
        }

        val chapters = TxtParser.extractChaptersWithCount(
            ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)),
            Charsets.UTF_8,
        ).chapters

        assertEquals(5, chapters.size)
        assertEquals(listOf("序言", "第 1 章", "第 2 章", "第 3 章", "番外一 婚后日常"), chapters.map { it.title })
    }

    @Test
    fun testEmbeddedTocBlockIsNotSplitIntoEmptyStubChapters() {
        val bodyParagraph = "这是一段足够长的正常小说正文内容，用来确保真实章节之间拥有合理的字节间距。".repeat(20)
        val text = buildString {
            appendLine("目录")
            for (i in 1..6) appendLine("第 $i 章 标题$i")
            appendLine()
            for (i in 1..6) {
                appendLine("第 $i 章 标题$i")
                appendLine(bodyParagraph)
            }
        }

        val chapters = TxtParser.extractChaptersWithCount(
            ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)),
            Charsets.UTF_8,
        ).chapters

        assertEquals(7, chapters.size)
        assertEquals("序言", chapters[0].title)
        assertEquals("第 1 章 标题1", chapters[1].title)
        assertEquals("第 6 章 标题6", chapters[6].title)
    }

    @Test
    fun testTier2NumericFallbackWinsWhenNoPrimaryHeadings() {
        val body = "这是没有带第字章节标题的小说正文段落，测试二级数字编号竞选机制。".repeat(25)
        val text = buildString {
            appendLine("简介部分")
            for (i in 1..5) {
                appendLine()
                appendLine("$i. 章节标题$i")
                appendLine(body)
            }
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        val chapters = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytes), Charsets.UTF_8).chapters

        assertEquals(6, chapters.size)
        assertEquals("序言", chapters[0].title)
        assertEquals("1. 章节标题1", chapters[1].title)
        assertEquals("5. 章节标题5", chapters[5].title)

        val tmp = File.createTempFile("txt_tier2_", ".txt").apply {
            writeBytes(bytes)
            deleteOnExit()
        }
        val ch1Html = FileInputStream(tmp).channel.use { ch ->
            TxtParser.loadChapterHtml(ch, "UTF-8", chapters[1])
        }
        assertTrue(ch1Html.contains("<h2>1. 章节标题1</h2>"))
    }

    @Test
    fun testOversizedChapterWithoutHeadingsAutoSplitsAtParagraphBoundaries() {
        val line = "这是一段没有任何章节标题的超长小说正文，用来验证单章超过上限时按段落边界安全自动切片。\n"
        val text = buildString {
            repeat(1_800) { append(line) }
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        assertTrue("Expected > 128KB payload, got ${bytes.size}", bytes.size > 128 * 1024)

        val result = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytes), Charsets.UTF_8)
        val chapters = result.chapters

        assertTrue("Expected auto-chunking into >= 3 sections, got ${chapters.size}", chapters.size >= 3)
        assertEquals("第 1 节", chapters[0].title)
        assertEquals("第 2 节", chapters[1].title)
        assertEquals(bytes.size.toLong(), chapters.sumOf { it.byteLength })
        assertEquals(result.wordCount, chapters.sumOf { it.charCount })
        assertTrue(chapters.all { it.byteLength <= TxtChapterSplitter.MAX_CHAPTER_BYTES })
        assertEquals(chapters.size, result.tocTree.size)

        // Verify byte ranges reconstruct exact UTF-8 lines with zero truncation and render as <p>.
        val reconstructed = buildString {
            for (ch in chapters) {
                val slice = bytes.sliceArray(ch.startByteOffset.toInt() until (ch.startByteOffset + ch.byteLength).toInt())
                append(String(slice, Charsets.UTF_8))
            }
        }
        assertEquals(text, reconstructed)

        val firstSlice = String(
            bytes.sliceArray(0 until chapters[0].byteLength.toInt()),
            Charsets.UTF_8,
        )
        val html = TxtParser.parseContentToHtml(firstSlice, 0, chapters[0].title)
        assertTrue(!html.contains("<h2>"))
    }

    @Test
    fun testOversizedTitledChapterSplitsWithinLimitWithoutPollutingTocTree() {
        val line = "这是一段用于测试有标题超长章节自动按物理上限切片且不污染逻辑目录树的正文段落。\n"
        val text = buildString {
            append("第一章 漫长征途\n")
            repeat(1_200) { append(line) }
            append("第二章 终章\n")
            append("简洁结尾。\n")
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        assertTrue(bytes.size > TxtChapterSplitter.MAX_CHAPTER_BYTES)

        val result = TxtParser.extractChaptersWithCount(ByteArrayInputStream(bytes), Charsets.UTF_8)
        assertTrue("Expected ch1 split into multiple chunks", result.chapters.size >= 4)
        assertTrue(result.chapters.all { it.byteLength <= TxtChapterSplitter.MAX_CHAPTER_BYTES })
        assertEquals(listOf("第一章 漫长征途", "第二章 终章"), result.tocTree.map { it.title })
        assertEquals(0, result.tocTree[0].targetChapterIndex)
        assertEquals(result.chapters.lastIndex, result.tocTree[1].targetChapterIndex)
    }

    @Test
    fun testDetectCharsetSupportsWindows1251Koi8RWindows1252Big5AndShiftJis() {
        val ruText = "Глава 1. Привет, мир! В магистратуре изучают литературу и историю."
        assertEquals(
            Charset.forName("windows-1251"),
            TxtParser.detectCharset(ruText.toByteArray(Charset.forName("windows-1251")))
        )
        val ukText = "Розділ 1. Київ — єдина історія України, їжак і ґрунт у лісі."
        assertEquals(
            Charset.forName("windows-1251"),
            TxtParser.detectCharset(ukText.toByteArray(Charset.forName("windows-1251")))
        )
        assertEquals(
            Charset.forName("KOI8-R"),
            TxtParser.detectCharset(ruText.toByteArray(Charset.forName("KOI8-R")))
        )

        val frText = "Café résumé naïve — “Über” et déjà vu en été, mañana."
        assertEquals(
            Charset.forName("windows-1252"),
            TxtParser.detectCharset(frText.toByteArray(Charset.forName("windows-1252")))
        )

        val jpText = "これは日本語のライトノベル本文です。第一章の始まり。"
        assertEquals(
            Charset.forName("Shift_JIS"),
            TxtParser.detectCharset(jpText.toByteArray(Charset.forName("Shift_JIS")))
        )
    }

    @Test
    fun testExtractRussianAndJapaneseChaptersAndUtf8StartConsistency() {
        val ruText = """
            Пролог
            Начало истории.
            Глава 1. Первая встреча
            Герой вошёл в зал.
            Глава II — Испытание
            Битва началась.
            Эпилог
            Конец истории.
        """.trimIndent()
        val ruChapters = TxtParser.extractChaptersWithCount(
            ByteArrayInputStream(ruText.toByteArray(Charsets.UTF_8)),
            Charsets.UTF_8
        ).chapters
        assertEquals(
            listOf("Пролог", "Глава 1. Первая встреча", "Глава II — Испытание", "Эпилог"),
            ruChapters.map { it.title }
        )

        val jpText = """
            プロローグ
            導入の文章。
            第1巻 旅立ち
            本文その一。
            第一節 邂逅
            本文その二。
            あとがき
            おわりに。
        """.trimIndent()
        val jpChapters = TxtParser.extractChaptersWithCount(
            ByteArrayInputStream(jpText.toByteArray(Charsets.UTF_8)),
            Charsets.UTF_8
        ).chapters
        assertEquals(
            listOf("プロローグ", "第1巻 旅立ち", "第一節 邂逅", "あとがき"),
            jpChapters.map { it.title }
        )

        for (code in 0..0xFFFF) {
            val ch = code.toChar()
            if (TxtChapterSplitter.isPossibleChapterStart(ch)) {
                val utf8 = ch.toString().toByteArray(Charsets.UTF_8)
                assertTrue(
                    "UTF-8 precheck missing starter char '$ch' (U+${code.toString(16)})",
                    TxtChapterSplitter.isPossibleUtf8ChapterStart(utf8, 0, utf8.size)
                )
            }
        }
    }
}
