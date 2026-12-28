package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@OptIn(ExperimentalSerializationApi::class)
internal val ExportFfiJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

internal val EXPORT_MODIFIED_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

@Serializable
internal data class RustExportExtraCreatorDto(
    val name: String,
    val marcRelator: String,
)

@Serializable
internal data class RustExportBookMetadataDto(
    val title: String,
    val subtitle: String? = null,
    val originalTitle: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val authors: List<String> = emptyList(),
    val illustrators: List<String> = emptyList(),
    val translators: List<String> = emptyList(),
    val extraCreators: List<RustExportExtraCreatorDto> = emptyList(),
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjectList: List<String> = emptyList(),
    val rights: String? = null,
    val publicationType: String? = null,
    val extent: String? = null,
    val sourceUrl: String? = null,
    val primaryWritingMode: String? = null,
) {
    companion object {
        fun fromBook(book: Book): RustExportBookMetadataDto = RustExportBookMetadataDto(
            title = book.title,
            subtitle = book.subtitle,
            originalTitle = book.originalTitle,
            titleSort = book.titleSort,
            authorSort = book.authorSort,
            authors = book.authors,
            illustrators = book.illustrators,
            translators = book.translators,
            extraCreators = BookMetadataSanitizer.normalizeExtraCreators(book.extraCreators)
                .map { RustExportExtraCreatorDto(name = it.name, marcRelator = it.role.marcRelator) },
            description = book.description,
            series = book.series,
            seriesPosition = book.seriesPosition,
            publisher = book.publisher,
            publishDate = book.publishDate,
            isbn = book.isbn,
            language = book.language,
            subjectList = book.subjectList,
            rights = book.rights,
            publicationType = book.publicationType,
            extent = book.extent,
            sourceUrl = book.sourceUrl,
            primaryWritingMode = book.primaryWritingMode,
        )

        fun fromEpub3Spec(detail: RemoteWorkDetail, meta: Book?): RustExportBookMetadataDto {
            val mainTitle = meta?.title?.takeIf { it.isNotBlank() } ?: detail.title
            val subtitle = meta?.subtitle?.takeIf { it.isNotBlank() } ?: detail.subtitle?.takeIf { it.isNotBlank() }
            val authors = meta?.authors?.takeIf { it.isNotEmpty() }
                ?: BookMetadataSanitizer.splitCreators(meta?.author ?: detail.authorName)
            val subjects = meta?.subjectList
                ?.takeIf { it.isNotEmpty() }
                ?: buildList {
                    detail.genre?.takeIf { it.isNotBlank() }?.let(::add)
                    detail.tags.mapNotNull { it.label.takeIf(String::isNotBlank) }.forEach(::add)
                }.distinct()
            val description = meta?.description?.takeIf { it.isNotBlank() }
                ?: detail.description.takeIf { it.isNotBlank() }
            val sourceUrl = meta?.sourceUrl?.takeIf { it.isNotBlank() }
                ?: detail.webUrl.takeIf { it.isNotBlank() }

            return RustExportBookMetadataDto(
                title = mainTitle,
                subtitle = subtitle,
                originalTitle = meta?.originalTitle,
                titleSort = meta?.titleSort,
                authorSort = meta?.authorSort,
                authors = authors,
                illustrators = meta?.illustrators.orEmpty(),
                translators = meta?.translators.orEmpty(),
                description = description,
                series = meta?.series,
                seriesPosition = meta?.seriesPosition,
                publisher = meta?.publisher,
                publishDate = meta?.publishDate,
                isbn = meta?.isbn,
                language = detail.language.trim().ifEmpty { "und" },
                subjectList = subjects,
                rights = meta?.rights,
                publicationType = meta?.publicationType,
                extent = meta?.extent,
                sourceUrl = sourceUrl,
                primaryWritingMode = meta?.primaryWritingMode,
            )
        }
    }
}

internal fun formatExportModifiedUtc(timestamp: Instant = Instant.now()): String =
    EXPORT_MODIFIED_FORMATTER.format(timestamp)
