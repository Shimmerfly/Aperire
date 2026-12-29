package com.dollchestra.aperire.data.parser.epub

import com.dollchestra.aperire.data.parser.ExportFfiJson
import com.dollchestra.aperire.data.parser.RustExportAnnotationsDto
import com.dollchestra.aperire.data.parser.RustExportBookMetadataDto
import com.dollchestra.aperire.data.parser.formatExportModifiedUtc
import com.dollchestra.aperire.data.parser.translateFfiError
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataField
import java.io.File
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import uniffi.aperire_core.injectEpubMetadataFileFfi
import uniffi.aperire_core.patchEpubOpfXmlFfi

@Serializable
private data class RustEpubInjectRequestDto(
    val metadata: RustExportBookMetadataDto,
    val dirtyFields: List<String>,
    val modifiedIsoUtc: String,
    val annotations: RustExportAnnotationsDto? = null,
)

/**
 * EPUB 外科手术式元数据与封面注入器（由 Rust `aperire-parser::export` 实现 OPF 精准修补与无重压缩重打包）。
 */
object EpubMetadataInjector {

    fun injectToFile(
        sourceEpubFile: File,
        outputFile: File,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
        coverJpegBytes: ByteArray? = null,
        annotations: RustExportAnnotationsDto? = null,
    ) {
        val activeAnnotations = annotations?.takeUnless { it.isEmpty() }
        if (dirtyFields.isEmpty() && coverJpegBytes == null && activeAnnotations == null) {
            sourceEpubFile.copyTo(outputFile, overwrite = true)
            return
        }
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
        var succeeded = false
        try {
            val requestJson = ExportFfiJson.encodeToString(
                RustEpubInjectRequestDto(
                    metadata = RustExportBookMetadataDto.fromBook(book),
                    dirtyFields = dirtyFields.map { it.storageKey },
                    modifiedIsoUtc = formatExportModifiedUtc(),
                    annotations = activeAnnotations,
                )
            )
            translateFfiError {
                injectEpubMetadataFileFfi(
                    sourcePath = sourceEpubFile.absolutePath,
                    outputPath = tempFile.absolutePath,
                    requestJson = requestJson,
                    coverJpegBytes = coverJpegBytes,
                )
            }
            if (outputFile.exists()) outputFile.delete()
            check(tempFile.renameTo(outputFile)) {
                "Failed to move injected EPUB to ${outputFile.absolutePath}"
            }
            succeeded = true
        } finally {
            if (!succeeded) tempFile.delete()
        }
    }

    internal fun patchOpfXml(
        rawOpfXml: String,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
        coverManifestHref: String? = null,
        modifiedTimestamp: Instant = Instant.now(),
    ): String {
        val requestJson = ExportFfiJson.encodeToString(
            RustEpubInjectRequestDto(
                metadata = RustExportBookMetadataDto.fromBook(book),
                dirtyFields = dirtyFields.map { it.storageKey },
                modifiedIsoUtc = formatExportModifiedUtc(modifiedTimestamp),
            )
        )
        return translateFfiError {
            patchEpubOpfXmlFfi(
                rawOpfXml = rawOpfXml,
                requestJson = requestJson,
                coverManifestHref = coverManifestHref,
            )
        }
    }
}
