package com.dollchestra.aperire.data.extension.builder

import com.dollchestra.aperire.data.parser.ExportFfiJson
import com.dollchestra.aperire.data.parser.RustExportAnnotationsDto
import com.dollchestra.aperire.data.parser.RustExportBookMetadataDto
import com.dollchestra.aperire.data.parser.formatExportModifiedUtc
import com.dollchestra.aperire.data.parser.translateFfiError
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.WritingModeHint
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import uniffi.aperire_core.FfiEpub3Asset
import uniffi.aperire_core.buildEpub3FileFfi

data class Epub3ChapterInput(
    val chapterId: String,
    val title: String,
    val bodyHtml: String,
    val groupId: String? = null,
    val groupTitle: String? = null,
    val authorNoteBefore: String? = null,
    val authorNoteAfter: String? = null,
)

data class Epub3Asset(
    val href: String,
    val mediaType: String,
    val bytes: ByteArray,
    val isCoverImage: Boolean = false,
)

data class Epub3BuildSpec(
    val bookUuid: String,
    val detail: RemoteWorkDetail,
    val chapters: List<Epub3ChapterInput>,
    val assets: List<Epub3Asset> = emptyList(),
    val bookMetadata: Book? = null,
    val annotations: RustExportAnnotationsDto? = null,
)

@Serializable
private data class RustEpub3ChapterDto(
    val chapterId: String,
    val title: String,
    val bodyHtml: String,
    val groupId: String? = null,
    val groupTitle: String? = null,
    val authorNoteBefore: String? = null,
    val authorNoteAfter: String? = null,
)

@Serializable
private data class RustEpub3BuildRequestDto(
    val bookUuid: String,
    val title: String,
    val language: String,
    val isVertical: Boolean,
    val modifiedIsoUtc: String,
    val metadata: RustExportBookMetadataDto,
    val chapters: List<RustEpub3ChapterDto>,
    val annotations: RustExportAnnotationsDto? = null,
)

/**
 * 标准 EPUB 3.0 打包器（底层 XHTML/OPF/Nav 生成与流式 ZIP 写盘由 Rust `aperire-parser::export` 承担）。
 */
object Epub3Builder {

    fun chapterHref(chapterId: String): String {
        val safe = chapterId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "Text/ep_$safe.xhtml"
    }

    fun build(spec: Epub3BuildSpec, outputFile: File) {
        require(spec.chapters.isNotEmpty()) { "EPUB 3 requires at least one chapter" }
        val request = RustEpub3BuildRequestDto(
            bookUuid = spec.bookUuid,
            title = spec.detail.title,
            language = spec.detail.language.trim().ifEmpty { "und" },
            isVertical = spec.detail.writingMode == WritingModeHint.VerticalRl,
            modifiedIsoUtc = formatExportModifiedUtc(),
            metadata = RustExportBookMetadataDto.fromEpub3Spec(spec.detail, spec.bookMetadata),
            chapters = spec.chapters.map { ch ->
                RustEpub3ChapterDto(
                    chapterId = ch.chapterId,
                    title = ch.title,
                    bodyHtml = ch.bodyHtml,
                    groupId = ch.groupId,
                    groupTitle = ch.groupTitle,
                    authorNoteBefore = ch.authorNoteBefore,
                    authorNoteAfter = ch.authorNoteAfter,
                )
            },
            annotations = spec.annotations?.takeUnless { it.isEmpty() },
        )
        val ffiAssets = spec.assets.map { a ->
            FfiEpub3Asset(
                href = a.href,
                mediaType = a.mediaType,
                bytes = a.bytes,
                isCoverImage = a.isCoverImage,
            )
        }
        translateFfiError {
            buildEpub3FileFfi(
                requestJson = ExportFfiJson.encodeToString(request),
                assets = ffiAssets,
                outputPath = outputFile.absolutePath,
            )
        }
    }
}
