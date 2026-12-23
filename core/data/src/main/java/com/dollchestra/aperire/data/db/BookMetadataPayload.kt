package com.dollchestra.aperire.data.db

import com.dollchestra.aperire.domain.book.Book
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
) {
    val isEmpty: Boolean
        get() = originalTitle == null &&
            titleSort == null &&
            authorSort == null &&
            subtitle == null &&
            illustrator == null &&
            translator == null &&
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
            primaryWritingMode == null

    fun normalizedOrNull(): BookMetadataPayload? {
        val cleaned = BookMetadataPayload(
            originalTitle = originalTitle.nonBlankOrNull(),
            titleSort = titleSort.nonBlankOrNull(),
            authorSort = authorSort.nonBlankOrNull(),
            subtitle = subtitle.nonBlankOrNull(),
            illustrator = illustrator.nonBlankOrNull(),
            translator = translator.nonBlankOrNull(),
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
        )
        return cleaned.takeUnless { it.isEmpty }
    }

    fun mergeWith(other: BookMetadataPayload, preferOther: Boolean): BookMetadataPayload {
        fun pick(primary: String?, fallback: String?): String? {
            val a = primary.nonBlankOrNull()
            val b = fallback.nonBlankOrNull()
            return if (preferOther) b ?: a else a ?: b
        }
        return BookMetadataPayload(
            originalTitle = pick(originalTitle, other.originalTitle),
            titleSort = pick(titleSort, other.titleSort),
            authorSort = pick(authorSort, other.authorSort),
            subtitle = pick(subtitle, other.subtitle),
            illustrator = pick(illustrator, other.illustrator),
            translator = pick(translator, other.translator),
            publisher = pick(publisher, other.publisher),
            publishDate = pick(publishDate, other.publishDate),
            extent = pick(extent, other.extent),
            publicationType = pick(publicationType, other.publicationType),
            sourceUrl = pick(sourceUrl, other.sourceUrl),
            isbn = pick(isbn, other.isbn),
            language = pick(language, other.language),
            subjects = pick(subjects, other.subjects),
            rights = pick(rights, other.rights),
            pageProgressionDirection = pick(pageProgressionDirection, other.pageProgressionDirection),
            primaryWritingMode = pick(primaryWritingMode, other.primaryWritingMode),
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
        )

        private fun String?.nonBlankOrNull(): String? = this?.takeIf(String::isNotBlank)
    }
}
