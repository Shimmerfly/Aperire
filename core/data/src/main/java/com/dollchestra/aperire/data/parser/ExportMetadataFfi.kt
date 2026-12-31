package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.NativeFootnotePatch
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

@Serializable
data class RustExportFootnoteItemDto(
    val chapterIndex: Int,
    val resourcePath: String? = null,
    val op: String,
    val nativeKey: String? = null,
    val nativeAnchorId: String? = null,
    val startCharOffset: Int? = null,
    val quote: String = "",
    val textPrefix: String = "",
    val textSuffix: String = "",
    val content: String = "",
)

@Serializable
data class RustExportBookNoteItemDto(
    val chapterIndex: Int? = null,
    val resourcePath: String? = null,
    val title: String = "",
    val content: String,
)

@Serializable
data class RustExportAnnotationsDto(
    val footnotes: List<RustExportFootnoteItemDto> = emptyList(),
    val notes: List<RustExportBookNoteItemDto> = emptyList(),
    val chapterNotesHeading: String = "Notes",
    val bookNotesHeading: String = "Book Notes",
    val footnoteMarker: String = "注",
) {
    fun isEmpty(): Boolean = footnotes.isEmpty() && notes.isEmpty()

    companion object {
        fun fromDomain(
            bookmarks: List<Bookmark>,
            nativePatches: List<NativeFootnotePatch>,
            chapters: List<Chapter>,
            chapterNotesHeading: String = "Notes",
            bookNotesHeading: String = "Book Notes",
            footnoteMarker: String = "注",
        ): RustExportAnnotationsDto? {
            val activeBookmarks = bookmarks.filterNot { it.isDeleted }
            val activePatches = nativePatches.filterNot { it.isDeleted }
            val inlineFootnotes = activeBookmarks.filter { it.isInlineFootnote }
            val chapterNotes = activeBookmarks.filter { !it.isInlineFootnote && it.hasNote }
            if (inlineFootnotes.isEmpty() && activePatches.isEmpty() && chapterNotes.isEmpty()) return null

            val pathByIndex = chapters.associate { it.index to it.resourcePath }
            val footnoteDtos = buildList {
                inlineFootnotes.forEach { fn ->
                    add(
                        RustExportFootnoteItemDto(
                            chapterIndex = fn.chapterIndex,
                            resourcePath = pathByIndex[fn.chapterIndex],
                            op = "CUSTOM",
                            startCharOffset = fn.charOffset,
                            quote = fn.quote,
                            textPrefix = fn.textPrefix,
                            textSuffix = fn.textSuffix,
                            content = fn.content,
                        )
                    )
                }
                activePatches.forEach { patch ->
                    add(
                        RustExportFootnoteItemDto(
                            chapterIndex = patch.chapterIndex,
                            resourcePath = pathByIndex[patch.chapterIndex],
                            op = patch.op.name,
                            nativeKey = patch.nativeKey,
                            nativeAnchorId = patch.nativeAnchorId,
                            content = patch.content,
                        )
                    )
                }
            }

            return RustExportAnnotationsDto(
                footnotes = footnoteDtos,
                notes = chapterNotes.map { note ->
                    RustExportBookNoteItemDto(
                        chapterIndex = note.chapterIndex,
                        resourcePath = pathByIndex[note.chapterIndex],
                        title = note.title,
                        content = note.content,
                    )
                },
                chapterNotesHeading = chapterNotesHeading,
                bookNotesHeading = bookNotesHeading,
                footnoteMarker = footnoteMarker,
            )
        }
    }
}
