package com.dollchestra.aperire.ui.settings

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutSheetsTest {

    @Test
    fun formatReleaseNotesForApp_stripsGitHubFooterAfterMarker() {
        val raw = """
            Initial public release of **Aperire**.

            ### Features

            - **Reader**: Paged and vertical scroll modes.

            <!-- aperire-release-footer -->
            ---

            ### Download & Verification

            | File | Size |
            | :--- | :--- |
            | Aperire-0.1.0.apk | 18.4 MB |
        """.trimIndent()

        val expected = """
            Initial public release of **Aperire**.

            ### Features

            - **Reader**: Paged and vertical scroll modes.
        """.trimIndent()

        assertEquals(expected, formatReleaseNotesForApp(raw))
    }

    @Test
    fun formatReleaseNotesForApp_preservesBodyAndRemovesStandaloneHtmlComments() {
        val raw = """
            <!-- metadata -->
            ### Bug Fixes

            - Fix crash on empty EPUB spine.
        """.trimIndent()

        val expected = """
            ### Bug Fixes

            - Fix crash on empty EPUB spine.
        """.trimIndent()

        assertEquals(expected, formatReleaseNotesForApp(raw))
    }

    @Test
    fun formatReleaseNotesForApp_returnsBlankWhenOnlyFooterExists() {
        val raw = "<!-- aperire-release-footer -->\n---\n### Download & Verification"
        assertEquals("", formatReleaseNotesForApp(raw))
    }

    @Test
    fun formatReleaseNotesForApp_selectsSimplifiedChineseOrEnglishFromBilingualNotes() {
        val raw = """
            <!-- lang:en -->
            ### What's New
            - **Roam Mode**: Interactive 2D bookshelf canvas.
            <!-- /lang:en -->

            <details>
            <summary>简体中文更新日志</summary>

            <!-- lang:zh-CN -->
            ### 新功能
            - **漫游模式**：全新 2D 交互式书架画布。
            <!-- /lang:zh-CN -->

            </details>

            **Full Changelog**: [`v0.1.6...v0.1.7`](https://github.com/sayakaho/Aperire/compare/v0.1.6...v0.1.7)

            <!-- aperire-release-footer -->
            ---
            ### Download & Verification
        """.trimIndent()

        assertEquals(
            """
                ### What's New
                - **Roam Mode**: Interactive 2D bookshelf canvas.
            """.trimIndent(),
            formatReleaseNotesForApp(raw, preferSimplifiedChinese = false),
        )
        assertEquals(
            """
                ### 新功能
                - **漫游模式**：全新 2D 交互式书架画布。
            """.trimIndent(),
            formatReleaseNotesForApp(raw, preferSimplifiedChinese = true),
        )
    }

    @Test
    fun isSimplifiedChinese_distinguishesSimplifiedFromTraditionalAndOtherLocales() {
        assertTrue(Locale.SIMPLIFIED_CHINESE.isSimplifiedChinese())
        assertTrue(Locale.forLanguageTag("zh-Hans").isSimplifiedChinese())
        assertTrue(Locale.forLanguageTag("zh-Hans-CN").isSimplifiedChinese())
        assertTrue(Locale.forLanguageTag("zh-SG").isSimplifiedChinese())
        assertTrue(Locale.forLanguageTag("zh").isSimplifiedChinese())

        assertFalse(Locale.TRADITIONAL_CHINESE.isSimplifiedChinese())
        assertFalse(Locale.forLanguageTag("zh-HK").isSimplifiedChinese())
        assertFalse(Locale.forLanguageTag("zh-MO").isSimplifiedChinese())
        assertFalse(Locale.forLanguageTag("zh-Hant").isSimplifiedChinese())
        assertFalse(Locale.forLanguageTag("zh-Hant-CN").isSimplifiedChinese())
        assertFalse(Locale.ENGLISH.isSimplifiedChinese())
        assertFalse(Locale.JAPANESE.isSimplifiedChinese())
    }

    @Test
    fun parseSimpleMarkdownBlocks_parsesHeadingsBulletsDividersAndParagraphs() {
        val markdown = """
            # Release 1.0
            Line one
            line two

            ---
            - First item
              - Nested item
                - Deep item
                  - Clamped item
            <!-- ignored -->
            ### Notes
        """.trimIndent()

        assertEquals(
            listOf(
                MarkdownBlock.Heading(level = 1, text = "Release 1.0"),
                MarkdownBlock.Paragraph("Line one line two"),
                MarkdownBlock.Divider,
                MarkdownBlock.Bullet(indentLevel = 0, text = "First item"),
                MarkdownBlock.Bullet(indentLevel = 1, text = "Nested item"),
                MarkdownBlock.Bullet(indentLevel = 2, text = "Deep item"),
                MarkdownBlock.Bullet(indentLevel = 2, text = "Clamped item"),
                MarkdownBlock.Heading(level = 3, text = "Notes"),
            ),
            parseSimpleMarkdownBlocks(markdown),
        )
    }
}
