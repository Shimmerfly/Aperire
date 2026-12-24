package com.dollchestra.aperire.data.db

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookCreator
import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 书目非索引出版与排版扩展元数据载荷，以紧凑 JSON 存入 `books.metadataJson`。
 *
 * 新增非查询型书目属性只需在此追加带默认值的可空字段，无需递增 Room 版本或编写表结构迁移脚本。
 */
@Serializable
data class BookMetadataPayload(
    val originalTitle: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val translator: String? = null,
    val extraCreators: List<BookCreator>? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val rights: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null,
    val editedFields: Set<String>? = null,
) {
    val isEmpty: Boolean
        get() = originalTitle == null &&
            titleSort == null &&
            authorSort == null &&
            subtitle == null &&
            illustrator == null &&
            translator == null &&
            extraCreators.isNullOrEmpty() &&
            publisher == null &&
            publishDate == null &&
            extent == null &&
            publicationType == null &&
            sourceUrl == null &&
            isbn == null &&
            language == null &&
            subjects == null &&
            rights == null &&
            pageProgressionDirection == null &&
            primaryWritingMode == null &&
            editedFields.isNullOrEmpty()

    fun isFieldEdited(field: BookMetadataField): Boolean =
        editedFields?.contains(field.storageKey) == true

    fun normalizedOrNull(): BookMetadataPayload? {
        val cleaned = BookMetadataPayload(
            originalTitle = originalTitle.nonBlankOrNull(),
            titleSort = titleSort.nonBlankOrNull(),
            authorSort = authorSort.nonBlankOrNull(),
            subtitle = subtitle.nonBlankOrNull(),
            illustrator = illustrator.nonBlankOrNull(),
            translator = translator.nonBlankOrNull(),
            extraCreators = extraCreators
                ?.let(BookMetadataSanitizer::normalizeExtraCreators)
                ?.takeIf { it.isNotEmpty() },
            publisher = publisher.nonBlankOrNull(),
            publishDate = publishDate.nonBlankOrNull(),
            extent = extent.nonBlankOrNull(),
            publicationType = publicationType.nonBlankOrNull(),
            sourceUrl = sourceUrl.nonBlankOrNull(),
            isbn = isbn.nonBlankOrNull(),
            language = language.nonBlankOrNull(),
            subjects = subjects.nonBlankOrNull(),
            rights = rights.nonBlankOrNull(),
            pageProgressionDirection = pageProgressionDirection.nonBlankOrNull(),
            primaryWritingMode = primaryWritingMode.nonBlankOrNull(),
            editedFields = editedFields?.filter { it.isNotBlank() }?.toSet()?.takeIf { it.isNotEmpty() },
        )
        return cleaned.takeUnless { it.isEmpty }
    }

    fun mergeWith(other: BookMetadataPayload, preferOther: Boolean): BookMetadataPayload {
        val winner = if (preferOther) other else this
        val winnerEdited = winner.editedFields.orEmpty()
        fun pick(field: BookMetadataField?, primary: String?, fallback: String?): String? {
            val a = primary.nonBlankOrNull()
            val b = fallback.nonBlankOrNull()
            if (field != null && field.storageKey in winnerEdited) {
                return if (preferOther) b else a
            }
            return if (preferOther) b ?: a else a ?: b
        }
        fun pickExtraCreators(primary: List<BookCreator>?, fallback: List<BookCreator>?): List<BookCreator>? {
            val a = primary?.let(BookMetadataSanitizer::normalizeExtraCreators)?.takeIf { it.isNotEmpty() }
            val b = fallback?.let(BookMetadataSanitizer::normalizeExtraCreators)?.takeIf { it.isNotEmpty() }
            if (BookMetadataField.ExtraCreators.storageKey in winnerEdited) {
                return if (preferOther) b else a
            }
            return if (preferOther) b ?: a else a ?: b
        }
        val mergedEditedFields = when {
            winnerEdited.isNotEmpty() -> winnerEdited
            else -> (editedFields.orEmpty() + other.editedFields.orEmpty()).takeIf { it.isNotEmpty() }
        }
        return BookMetadataPayload(
            originalTitle = pick(BookMetadataField.OriginalTitle, originalTitle, other.originalTitle),
            titleSort = pick(BookMetadataField.TitleSort, titleSort, other.titleSort),
            authorSort = pick(BookMetadataField.AuthorSort, authorSort, other.authorSort),
            subtitle = pick(BookMetadataField.Subtitle, subtitle, other.subtitle),
            illustrator = pick(BookMetadataField.Illustrator, illustrator, other.illustrator),
            translator = pick(BookMetadataField.Translator, translator, other.translator),
            extraCreators = pickExtraCreators(extraCreators, other.extraCreators),
            publisher = pick(BookMetadataField.Publisher, publisher, other.publisher),
            publishDate = pick(BookMetadataField.PublishDate, publishDate, other.publishDate),
            extent = pick(BookMetadataField.Extent, extent, other.extent),
            publicationType = pick(BookMetadataField.PublicationType, publicationType, other.publicationType),
            sourceUrl = pick(BookMetadataField.SourceUrl, sourceUrl, other.sourceUrl),
            isbn = pick(BookMetadataField.Isbn, isbn, other.isbn),
            language = pick(BookMetadataField.Language, language, other.language),
            subjects = pick(BookMetadataField.Subjects, subjects, other.subjects),
            rights = pick(BookMetadataField.Rights, rights, other.rights),
            pageProgressionDirection = pick(null, pageProgressionDirection, other.pageProgressionDirection),
            primaryWritingMode = pick(null, primaryWritingMode, other.primaryWritingMode),
            editedFields = mergedEditedFields?.takeIf { it.isNotEmpty() },
        )
    }

    fun encodeOrNull(): String? {
        val cleaned = normalizedOrNull() ?: return null
        return payloadJson.encodeToString(cleaned)
    }

    companion object {
        val EMPTY = BookMetadataPayload()

        @OptIn(ExperimentalSerializationApi::class)
        private val payloadJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = false
            explicitNulls = false
        }

        fun decode(rawJson: String?): BookMetadataPayload {
            if (rawJson.isNullOrBlank()) return EMPTY
            return runCatching { payloadJson.decodeFromString<BookMetadataPayload>(rawJson) }
                .getOrDefault(EMPTY)
        }

        fun fromDomain(book: Book): BookMetadataPayload = BookMetadataPayload(
            originalTitle = book.originalTitle,
            titleSort = book.titleSort,
            authorSort = book.authorSort,
            subtitle = book.subtitle,
            illustrator = book.illustrator,
            translator = book.translator,
            extraCreators = book.extraCreators
                .let(BookMetadataSanitizer::normalizeExtraCreators)
                .takeIf { it.isNotEmpty() },
            publisher = book.publisher,
            publishDate = book.publishDate,
            extent = book.extent,
            publicationType = book.publicationType,
            sourceUrl = book.sourceUrl,
            isbn = book.isbn,
            language = book.language,
            subjects = book.subjects,
            rights = book.rights,
            pageProgressionDirection = book.pageProgressionDirection,
            primaryWritingMode = book.primaryWritingMode,
            editedFields = book.editedMetadataFields.takeIf { it.isNotEmpty() },
        )

        private fun String?.nonBlankOrNull(): String? = this?.takeIf(String::isNotBlank)
    }
}
