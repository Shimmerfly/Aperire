package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import java.io.File
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import uniffi.aperire_core.exportTxtToEpubFileFfi

@Serializable
private data class RustTxtChapterSpecDto(
    val index: Int,
    val title: String,
    val startByteOffset: Long,
    val byteLength: Long,
)

@Serializable
private data class RustTxtToEpubRequestDto(
    val bookUuid: String,
    val charset: String,
    val modifiedIsoUtc: String,
    val metadata: RustExportBookMetadataDto,
    val chapters: List<RustTxtChapterSpecDto>,
    val annotations: RustExportAnnotationsDto? = null,
)

/**
 * 本地 TXT 直读导出标准 EPUB 3.0 电子书（Rust 内按章 `pread` 读取源 TXT 并流式写盘，零跨 FFI 正文拷贝）。
 */
object TxtToEpubExporter {

    private const val UTF8_BOM = "\uFEFF"

    fun exportToEpub(
        sourceTxtFile: File,
        outputFile: File,
        book: Book,
        chapters: List<Chapter>,
        coverJpegBytes: ByteArray? = null,
        annotations: RustExportAnnotationsDto? = null,
    ) {
        val request = RustTxtToEpubRequestDto(
            bookUuid = book.bookUuid.ifBlank { UUID.randomUUID().toString() },
            charset = book.charset.ifBlank { "UTF-8" },
            modifiedIsoUtc = formatExportModifiedUtc(),
            metadata = RustExportBookMetadataDto.fromBook(book),
            chapters = chapters.map { ch ->
                RustTxtChapterSpecDto(
                    index = ch.index,
                    title = ch.title,
                    startByteOffset = ch.startByteOffset,
                    byteLength = ch.byteLength,
                )
            },
            annotations = annotations?.takeUnless { it.isEmpty() },
        )
        translateFfiError {
            exportTxtToEpubFileFfi(
                sourceTxtPath = sourceTxtFile.absolutePath,
                outputPath = outputFile.absolutePath,
                requestJson = ExportFfiJson.encodeToString(request),
                coverJpegBytes = coverJpegBytes,
            )
        }
    }

    internal fun buildChapterBodyXhtml(
        blocks: List<String>,
        chapterTitle: String,
    ): String {
        val cleanedLines = blocks.mapNotNull { rawLine ->
            rawLine.removePrefix(UTF8_BOM).trim().takeIf { it.isNotEmpty() }
        }
        if (cleanedLines.isEmpty()) return "<p></p>"
        val bodyLines = if (TxtParser.resolveHeadingForFirstLine(cleanedLines.first(), chapterTitle) != null) {
            cleanedLines.drop(1)
        } else {
            cleanedLines
        }
        if (bodyLines.isEmpty()) return "<p></p>"
        val sb = StringBuilder(bodyLines.sumOf { it.length + 12 })
        for (line in bodyLines) {
            sb.append("<p>")
            for (ch in line) {
                when (ch) {
                    '&' -> sb.append("&amp;")
                    '<' -> sb.append("&lt;")
                    '>' -> sb.append("&gt;")
                    '"' -> sb.append("&quot;")
                    '\'' -> sb.append("&apos;")
                    else -> sb.append(ch)
                }
            }
            sb.append("</p>\n")
        }
        return sb.toString()
    }
}
