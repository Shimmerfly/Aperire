package com.dollchestra.aperire.domain.book

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterTest {

    @Test
    fun countWords_emptyAndNull() {
        assertEquals(0L, WordCounter.countWords(null))
        assertEquals(0L, WordCounter.countWords(""))
        assertEquals(0L, WordCounter.countWords("   \n\t  "))
        assertEquals(0L, WordCounter.countUtf8Bytes(ByteArray(0)))
        assertEquals(0L, WordCounter.countHtml(null))
        assertEquals(0L, WordCounter.countHtml(""))
    }

    @Test
    fun countWords_pureChinese() {
        assertEquals(4L, WordCounter.countWords("你好，世界！"))
        assertEquals(12L, WordCounter.countWords("给岁月以文明，给时光以生命。"))
        assertEquals(5L, WordCounter.countWords("第二〇一章"))
        assertEquals(2L, WordCounter.countWords("한국"))
    }

    @Test
    fun countWords_pureEnglish() {
        assertEquals(2L, WordCounter.countWords("Aperire 2.0"))
        assertEquals(5L, WordCounter.countWords("The quick brown fox jumps"))
        assertEquals(3L, WordCounter.countWords("Don't look back"))
        assertEquals(2L, WordCounter.countWords("e-mail don’t"))
    }

    @Test
    fun countWords_mixedChineseAndEnglish() {
        val text = "三体 (The Three-Body Problem) - 刘慈欣"
        assertEquals(8L, WordCounter.countWords(text))
        assertEquals(8L, WordCounter.countUtf8Bytes(text.toByteArray(Charsets.UTF_8)))
        assertEquals(8L, WordCounter.countWords(text.toCharArray(), 0, text.length))
    }

    @Test
    fun countHtmlUtf8Stream_matchesSemanticsAndHandlesChunkBoundaries() {
        val html = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head>
                <title>不应该计入标题</title>
                <style>.p { color: red; }</style>
                <script>var ignored = "should not count"; if (a < b) {}</script>
            </head>
            <body>
                <!-- 注释也不计入 -->
                <h1>第一章</h1>
                <p>你好，<span>世界</span>！<ruby>漢字<rt>かんじ</rt></ruby></p>
                <p>Don&apos;t&nbsp;stop <strong>believ</strong>ing in Aperire 2.0 &#x4E2D;&#25991;!</p>
            </body>
            </html>
        """.trimIndent()
        val bytes = html.toByteArray(Charsets.UTF_8)

        // 第一章(3) + 你好世界(4) + 漢字(2, rt跳过) + Don't(1) + stop(1) + believing(1, inline不断词) + in(1) + Aperire(1) + 2.0(1) + 中文(2) = 17
        assertEquals(17L, WordCounter.countHtml(html))
        assertEquals(17L, WordCounter.countHtmlUtf8Bytes(bytes))
        // 使用极小 7 字节缓冲区，强制跨 UTF-8 多字节、标签与实体边界分块
        assertEquals(17L, WordCounter.countHtmlUtf8Stream(ByteArrayInputStream(bytes), ByteArray(7)))
    }

    @Test
    fun countHtmlUtf8Stream_rejectsInvalidUtf8Bytes() {
        val invalidUtf8 = byteArrayOf(0x3C, 0x70, 0x3E, 0xFF.toByte(), 0xFE.toByte(), 0x3C, 0x2F, 0x70, 0x3E)
        assertEquals(-1L, WordCounter.countHtmlUtf8Bytes(invalidUtf8))
        assertEquals(-1L, WordCounter.countHtmlUtf8Stream(ByteArrayInputStream(invalidUtf8), ByteArray(4)))
    }

    @Test
    fun countHtmlUtf8Stream_matchesExpectedBodyTextTotal() {
        val paragraphText = "给岁月以文明，给时光以生命。Aperire 2.0 is a fast e-book reader, don't blink!"
        val chapterHtml = buildString {
            append("""<?xml version="1.0" encoding="utf-8"?>""")
            append("""<html xmlns="http://www.w3.org/1999/xhtml">""")
            append("""<head><title>Chapter</title><style>p{margin:0;}</style></head><body>""")
            repeat(60) {
                append("""<p class="body-text">给岁月以文明，给时光以生命。""")
                append("""<span>Aperire 2.0</span> is a fast e-book reader, don't blink!</p>""")
            }
            append("</body></html>")
        }
        val chapters = List(80) { chapterHtml.toByteArray(Charsets.UTF_8) }
        val scratch = ByteArray(16 * 1024)

        var streamTotal = 0L
        for (raw in chapters) {
            streamTotal += WordCounter.countHtmlUtf8Stream(ByteArrayInputStream(raw), scratch)
        }

        val expectedTotal = 80L * 60L * WordCounter.countWords(paragraphText)
        assertEquals(expectedTotal, streamTotal)
    }
}
