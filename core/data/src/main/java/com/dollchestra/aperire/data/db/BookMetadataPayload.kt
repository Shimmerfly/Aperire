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
    val authors: List<String>? = null,
    val illustrator: String? = null,
    val illustrators: List<String>? = null,
    val translator: String? = null,
    val translators: List<String>? = null,
    val extraCreators: List<BookCreator>? = null,
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val subjectList: List<String>? = null,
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
            authors.isNullOrEmpty() &&
            illustrator == null &&
            illustrators.isNullOrEmpty() &&
            translator == null &&
            translators.isNullOrEmpty() &&
            extraCreators.isNullOrEmpty() &&
            publisher == null &&
            publishDate == null &&
            extent == null &&
            publicationType == null &&
            sourceUrl == null &&
            isbn == null &&
            language == null &&
            subjects == null &&
            subjectList.isNullOrEmpty() &&
            rights == null &&
            pageProgressionDirection == null &&
            primaryWritingMode == null &&
            editedFields.isNullOrEmpty()

    fun isFieldEdited(field: BookMetadataField): Boolean =
        editedFields?.contains(field.storageKey) == true

    fun normalizedOrNull(): BookMetadataPayload? {
        val cleanAuthors = authors?.let(BookMetadataSanitizer::normalizeNameList)?.takeIf { it.isNotEmpty() }
        val cleanIllustrators = illustrators?.let(BookMetadataSanitizer::normalizeNameList)?.takeIf { it.isNotEmpty() }
        val cleanTranslators = translators?.let(BookMetadataSanitizer::normalizeNameList)?.takeIf { it.isNotEmpty() }
        val cleanSubjects = subjectList?.let(BookMetadataSanitizer::normalizeNameList)?.takeIf { it.isNotEmpty() }
        val cleaned = BookMetadataPayload(
            originalTitle = originalTitle.nonBlankOrNull(),
            titleSort = titleSort.nonBlankOrNull(),
            authorSort = authorSort.nonBlankOrNull(),
            subtitle = subtitle.nonBlankOrNull(),
            authors = cleanAuthors,
            illustrator = cleanIllustrators?.let(BookMetadataSanitizer::joinCreators) ?: illustrator.nonBlankOrNull(),
            illustrators = cleanIllustrators,
            translator = cleanTranslators?.let(BookMetadataSanitizer::joinCreators) ?: translator.nonBlankOrNull(),
            translators = cleanTranslators,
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
            subjects = cleanSubjects?.let(BookMetadataSanitizer::joinSubjects) ?: subjects.nonBlankOrNull(),
            subjectList = cleanSubjects,
            rights = rights.nonBlankOrNull(),
            pageProgressionDirection = pageProgressionDirection.nonBlankOrNull(),
            primaryWritingMode = primaryWritingMode.nonBlankOrNull(),
            editedFields = editedFields?.filter { it.isNotBlank() }?.toSet()?.takeIf { it.isNotEmpty() },
        )
        return cleaned.takeUnless { it.isEmpty }
    }

    fun mergeWith(
        other: BookMetadataPayload,
        preferOther: Boolean,
        selfLegacyAuthor: String? = null,
        otherLegacyAuthor: String? = null,
    ): BookMetadataPayload {
        val winner = if (preferOther) other else this
        val winnerEdited = winner.editedFields.orEmpty()
        val mergedAuthors = mergeStringListField(
            field = BookMetadataField.Author,
            primaryList = authors,
            primaryLegacy = selfLegacyAuthor,
            otherList = other.authors,
            otherLegacy = otherLegacyAuthor,
            preferOther = preferOther,
            winnerEdited = winnerEdited,
            fallbackSplitter = BookMetadataSanitizer::splitCreators,
        )
        val mergedIllustrators = mergeStringListField(
            field = BookMetadataField.Illustrator,
            primaryList = illustrators,
            primaryLegacy = illustrator,
            otherList = other.illustrators,
            otherLegacy = other.illustrator,
            preferOther = preferOther,
            winnerEdited = winnerEdited,
            fallbackSplitter = BookMetadataSanitizer::splitCreators,
        )
        val mergedTranslators = mergeStringListField(
            field = BookMetadataField.Translator,
            primaryList = translators,
            primaryLegacy = translator,
            otherList = other.translators,
            otherLegacy = other.translator,
            preferOther = preferOther,
            winnerEdited = winnerEdited,
            fallbackSplitter = BookMetadataSanitizer::splitCreators,
        )
        val mergedSubjects = mergeStringListField(
            field = BookMetadataField.Subjects,
            primaryList = subjectList,
            primaryLegacy = subjects,
            otherList = other.subjectList,
            otherLegacy = other.subjects,
            preferOther = preferOther,
            winnerEdited = winnerEdited,
            fallbackSplitter = BookMetadataSanitizer::splitSubjects,
        )
        val mergedEditedFields = winnerEdited.ifEmpty {
            editedFields.orEmpty() + other.editedFields.orEmpty()
        }.takeIf { it.isNotEmpty() }
        fun pickText(field: BookMetadataField?, a: String?, b: String?): String? =
            mergeTextField(field, a, b, preferOther, winnerEdited)
        return BookMetadataPayload(
            originalTitle = pickText(BookMetadataField.OriginalTitle, originalTitle, other.originalTitle),
            titleSort = pickText(BookMetadataField.TitleSort, titleSort, other.titleSort),
            authorSort = pickText(BookMetadataField.AuthorSort, authorSort, other.authorSort),
            subtitle = pickText(BookMetadataField.Subtitle, subtitle, other.subtitle),
            authors = mergedAuthors,
            illustrator = mergedIllustrators?.let(BookMetadataSanitizer::joinCreators),
            illustrators = mergedIllustrators,
            translator = mergedTranslators?.let(BookMetadataSanitizer::joinCreators),
            translators = mergedTranslators,
            extraCreators = mergeExtraCreatorsField(extraCreators, other.extraCreators, preferOther, winnerEdited),
            publisher = pickText(BookMetadataField.Publisher, publisher, other.publisher),
            publishDate = pickText(BookMetadataField.PublishDate, publishDate, other.publishDate),
            extent = pickText(BookMetadataField.Extent, extent, other.extent),
            publicationType = pickText(BookMetadataField.PublicationType, publicationType, other.publicationType),
            sourceUrl = pickText(BookMetadataField.SourceUrl, sourceUrl, other.sourceUrl),
            isbn = pickText(BookMetadataField.Isbn, isbn, other.isbn),
            language = pickText(BookMetadataField.Language, language, other.language),
            subjects = mergedSubjects?.let(BookMetadataSanitizer::joinSubjects),
            subjectList = mergedSubjects,
            rights = pickText(BookMetadataField.Rights, rights, other.rights),
            pageProgressionDirection = pickText(null, pageProgressionDirection, other.pageProgressionDirection),
            primaryWritingMode = pickText(null, primaryWritingMode, other.primaryWritingMode),
            editedFields = mergedEditedFields,
        )
    }

    private fun mergeTextField(
        field: BookMetadataField?,
        primary: String?,
        fallback: String?,
        preferOther: Boolean,
        winnerEdited: Set<String>,
    ): String? {
        val a = primary.nonBlankOrNull()
        val b = fallback.nonBlankOrNull()
        if (field != null && field.storageKey in winnerEdited) {
            return if (preferOther) b else a
        }
        return if (preferOther) b ?: a else a ?: b
    }

    private fun mergeStringListField(
        field: BookMetadataField,
        primaryList: List<String>?,
        primaryLegacy: String?,
        otherList: List<String>?,
        otherLegacy: String?,
        preferOther: Boolean,
        winnerEdited: Set<String>,
        fallbackSplitter: (String?) -> List<String>,
    ): List<String>? {
        val a = resolveMergedList(primaryList, primaryLegacy, fallbackSplitter)
        val b = resolveMergedList(otherList, otherLegacy, fallbackSplitter)
        if (field.storageKey in winnerEdited) {
            return if (preferOther) b else a
        }
        return if (preferOther) b ?: a else a ?: b
    }

    private fun resolveMergedList(
        structured: List<String>?,
        legacy: String?,
        fallbackSplitter: (String?) -> List<String>,
    ): List<String>? {
        val normalized = structured?.let(BookMetadataSanitizer::normalizeNameList)?.takeIf { it.isNotEmpty() }
        return normalized ?: fallbackSplitter(legacy).takeIf { it.isNotEmpty() }
    }

    private fun mergeExtraCreatorsField(
        primary: List<BookCreator>?,
        fallback: List<BookCreator>?,
        preferOther: Boolean,
        winnerEdited: Set<String>,
    ): List<BookCreator>? {
        val a = primary?.let(BookMetadataSanitizer::normalizeExtraCreators)?.takeIf { it.isNotEmpty() }
        val b = fallback?.let(BookMetadataSanitizer::normalizeExtraCreators)?.takeIf { it.isNotEmpty() }
        if (BookMetadataField.ExtraCreators.storageKey in winnerEdited) {
            return if (preferOther) b else a
        }
        return if (preferOther) b ?: a else a ?: b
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

        fun fromDomain(book: Book): BookMetadataPayload {
            val cleanAuthors = BookMetadataSanitizer.normalizeNameList(book.authors).takeIf { it.isNotEmpty() }
            val cleanIllustrators = BookMetadataSanitizer.normalizeNameList(book.illustrators).takeIf { it.isNotEmpty() }
            val cleanTranslators = BookMetadataSanitizer.normalizeNameList(book.translators).takeIf { it.isNotEmpty() }
            val cleanSubjects = BookMetadataSanitizer.normalizeNameList(book.subjectList).takeIf { it.isNotEmpty() }
            return BookMetadataPayload(
                originalTitle = book.originalTitle,
                titleSort = book.titleSort,
                authorSort = book.authorSort,
                subtitle = book.subtitle,
                authors = cleanAuthors,
                illustrator = cleanIllustrators?.let(BookMetadataSanitizer::joinCreators) ?: book.illustrator,
                illustrators = cleanIllustrators,
                translator = cleanTranslators?.let(BookMetadataSanitizer::joinCreators) ?: book.translator,
                translators = cleanTranslators,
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
                subjects = cleanSubjects?.let(BookMetadataSanitizer::joinSubjects) ?: book.subjects,
                subjectList = cleanSubjects,
                rights = book.rights,
                pageProgressionDirection = book.pageProgressionDirection,
                primaryWritingMode = book.primaryWritingMode,
                editedFields = book.editedMetadataFields.takeIf { it.isNotEmpty() },
            )
        }

        private fun String?.nonBlankOrNull(): String? = this?.takeIf(String::isNotBlank)
    }
}
