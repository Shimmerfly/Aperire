package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseScriptConverterTest {

    @Test
    fun convertHtml_convertsOnlyTextWhilePreservingTagsAttributesEntitiesAndRawBlocks() {
        val html = """
            <section class="mr-chapter" data-title="繁體屬性">
                <style>.正文 { content: "繁體樣式"; }</style>
                <p id="段落">&nbsp;這是&amp;測試<span>內容</span><!-- 註釋繁體 --></p>
                <script>const msg = "繁體腳本";</script>
                <p>Plain English 123</p>
            </section>
        """.trimIndent()

        val result = ChineseScriptConverter.convertHtml(html, ChineseConversionMode.ToSimplified)

        assertEquals(html.length, result.length)
        assertTrue(result.contains("data-title=\"繁體屬性\""))
        assertTrue(result.contains("<style>.正文 { content: \"繁體樣式\"; }</style>"))
        assertTrue(result.contains("id=\"段落\""))
        assertTrue(result.contains("&nbsp;这是&amp;测试<span>内容</span>"))
        assertTrue(result.contains("<!-- 註釋繁體 -->"))
        assertTrue(result.contains("<script>const msg = \"繁體腳本\";</script>"))
        assertTrue(result.contains("<p>Plain English 123</p>"))
    }

    @Test
    fun convertHtml_handlesGreaterThanInsideQuotedAttribute() {
        val html = """<p data-expr="a > b">繁體中文</p>"""
        val result = ChineseScriptConverter.convertHtml(html, ChineseConversionMode.ToSimplified)
        assertEquals("""<p data-expr="a > b">繁体中文</p>""", result)
    }

    @Test
    fun containsCjkIdeograph_detectsOnlyIdeographs() {
        assertTrue(ChineseScriptConverter.containsCjkIdeograph("Hello 世界"))
        assertFalse(ChineseScriptConverter.containsCjkIdeograph("Hello 123 !@#"))
        assertFalse(ChineseScriptConverter.containsCjkIdeograph("ひらがな カタカナ"))
    }
}
