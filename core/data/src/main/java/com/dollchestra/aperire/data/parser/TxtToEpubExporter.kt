package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.data.extension.builder.Epub3Asset
import com.dollchestra.aperire.data.extension.builder.Epub3BuildSpec
import com.dollchestra.aperire.data.extension.builder.Epub3Builder
import com.dollchestra.aperire.data.extension.builder.Epub3ChapterInput
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.extension.ClickableTag
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.WritingModeHint
import java.io.File
import java.io.FileInputStream
import java.util.UUID

/**
 * 将本地 TXT 书籍结合已解析章节目录、用户编辑后的完整书目元数据及可选封面封装为标准 EPUB 3.0 电子书。
 *
 * 复用 [TxtParser] 章节切分与 [Epub3Builder] 打包引擎，保证导出产物结构与在线书 EPUB 导出一致且原 TXT 文件保持纯净不变。
 */
object TxtToEpubExporter {

    private const val UTF8_BOM = "\uFEFF"

    fun exportToEpub(
        sourceTxtFile: File,
        outputFile: File,
        book: Book,
        chapters: List<Chapter>,
        coverJpegBytes: ByteArray? = null,
    ) {
        val resolvedCharsetName = book.charset.ifBlank { "UTF-8" }
        val resolvedChapters = if (chapters.isNotEmpty()) {
            chapters
        } else {
            TxtParser.parseBook(sourceTxtFile, book.title).chapters
        }
        require(resolvedChapters.isNotEmpty()) { "TXT file contains no exportable chapters" }

        val chapterInputs = ArrayList<Epub3ChapterInput>(resolvedChapters.size)
        FileInputStream(sourceTxtFile).use { fis ->
            val channel = fis.channel
            for (chapter in resolvedChapters) {
                val blocks = TxtParser.extractChapterBlocks(channel, resolvedCharsetName, chapter)
                val bodyHtml = buildChapterBodyXhtml(blocks, chapter.title)
                chapterInputs.add(
                    Epub3ChapterInput(
                        chapterId = (chapter.index + 1).toString(),
                        title = chapter.title.ifBlank { "Chapter ${chapter.index + 1}" },
                        bodyHtml = bodyHtml,
                    )
                )
            }
        }

        val assets = if (coverJpegBytes != null && coverJpegBytes.isNotEmpty()) {
            listOf(
                Epub3Asset(
                    href = "Images/cover.jpg",
                    mediaType = "image/jpeg",
                    bytes = coverJpegBytes,
                    isCoverImage = true,
                )
            )
        } else {
            emptyList()
        }

        val detail = RemoteWorkDetail(
            workId = book.bookUuid.ifBlank { "txt_${book.id}" },
            title = book.title,
            authorName = book.author.orEmpty(),
            subtitle = book.subtitle,
            description = book.description.orEmpty(),
            language = book.language?.takeIf { it.isNotBlank() } ?: "und",
            writingMode = when (book.primaryWritingMode) {
                "vertical-rl" -> WritingModeHint.VerticalRl
                "horizontal-tb" -> WritingModeHint.HorizontalTb
                else -> WritingModeHint.Auto
            },
            tags = book.subjects?.split(',', '、', ';')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.map { ClickableTag(label = it) }
                .orEmpty(),
            webUrl = book.sourceUrls.firstOrNull().orEmpty(),
        )

        Epub3Builder.build(
            spec = Epub3BuildSpec(
                bookUuid = book.bookUuid.ifBlank { UUID.randomUUID().toString() },
                detail = detail,
                chapters = chapterInputs,
                assets = assets,
                bookMetadata = book,
            ),
            outputFile = outputFile,
        )
    }

    internal fun buildChapterBodyXhtml(
        blocks: List<String>,
        chapterTitle: String,
    ): String {
        val cleanedLines = blocks.mapNotNull { rawLine ->
            rawLine.removePrefix(UTF8_BOM).trim().takeIf { it.isNotEmpty() }
        }
        if (cleanedLines.isEmpty()) return "<p></p>"
        // Epub3Builder 已渲染 <h1 class="chapter-title">，剥离首行重复的章节标题
        val bodyLines = if (TxtChapterSplitter.resolveHeadingForFirstLine(cleanedLines.first(), chapterTitle) != null) {
            cleanedLines.drop(1)
        } else {
            cleanedLines
        }
        if (bodyLines.isEmpty()) return "<p></p>"
        val sb = StringBuilder(bodyLines.sumOf { it.length + 12 })
        for (line in bodyLines) {
            sb.append("<p>")
            appendXmlEscaped(sb, line)
            sb.append("</p>\n")
        }
        return sb.toString()
    }

    private fun appendXmlEscaped(sb: StringBuilder, text: String) {
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
    }
}
