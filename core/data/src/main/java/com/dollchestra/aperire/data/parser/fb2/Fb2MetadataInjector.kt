package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.ExportFfiJson
import com.dollchestra.aperire.data.parser.RustExportBookMetadataDto
import com.dollchestra.aperire.data.parser.translateFfiError
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataField
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import uniffi.aperire_core.injectFb2MetadataFileFfi
import uniffi.aperire_core.patchFb2BytesFfi

@Serializable
private data class RustFb2InjectRequestDto(
    val metadata: RustExportBookMetadataDto,
    val dirtyFields: List<String>,
)

/**
 * FB2 / FB2.ZIP 区间增量元数据注入器（Rust 仅解析修补 `<description>`，`<body>` 与 `<binary>` 原样字节直通）。
 */
object Fb2MetadataInjector {

    fun injectToFile(
        sourceFile: File,
        outputFile: File,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ) {
        if (dirtyFields.isEmpty()) {
            sourceFile.copyTo(outputFile, overwrite = true)
            return
        }
        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.tmp")
        var succeeded = false
        try {
            val requestJson = ExportFfiJson.encodeToString(
                RustFb2InjectRequestDto(
                    metadata = RustExportBookMetadataDto.fromBook(book),
                    dirtyFields = dirtyFields.map { it.storageKey },
                )
            )
            translateFfiError {
                injectFb2MetadataFileFfi(
                    sourcePath = sourceFile.absolutePath,
                    outputPath = tempFile.absolutePath,
                    requestJson = requestJson,
                )
            }
            if (outputFile.exists()) outputFile.delete()
            check(tempFile.renameTo(outputFile)) {
                "Failed to move injected FB2 to ${outputFile.absolutePath}"
            }
            succeeded = true
        } finally {
            if (!succeeded) tempFile.delete()
        }
    }

    internal fun patchFb2Bytes(
        rawBytes: ByteArray,
        book: Book,
        dirtyFields: Set<BookMetadataField>,
    ): ByteArray {
        val requestJson = ExportFfiJson.encodeToString(
            RustFb2InjectRequestDto(
                metadata = RustExportBookMetadataDto.fromBook(book),
                dirtyFields = dirtyFields.map { it.storageKey },
            )
        )
        return translateFfiError {
            patchFb2BytesFfi(
                rawBytes = rawBytes,
                requestJson = requestJson,
            )
        }
    }
}
