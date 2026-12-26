package com.dollchestra.aperire.domain.book

enum class MetadataSearchSource {
    Ndl,
    Bangumi,
    GoogleBooks,
}

data class RemoteMetadataCandidate(
    val id: String,
    val source: MetadataSearchSource,
    val displayTitle: String,
    val subtitleSummary: String? = null,
    val thumbnailUrl: String? = null,
    val fullCoverUrl: String? = null,
    val coverReferer: String? = null,
    val fields: Map<BookMetadataField, String> = emptyMap(),
    val needsDetailEnrichment: Boolean = false,
    val enrichmentKey: String? = null,
) {
    val populatedFieldCount: Int
        get() = fields.count { (_, value) -> value.isNotBlank() }
}

data class MetadataFieldDiff(
    val field: BookMetadataField,
    val currentValue: String?,
    val remoteValue: String,
    val isCurrentEmpty: Boolean,
) {
    val isInitiallySelected: Boolean
        get() = isCurrentEmpty
}

object MetadataLookupHelper {

    fun buildSuggestedQueries(book: Book): List<String> {
        val ordered = LinkedHashSet<String>()
        val isbn = BookMetadataSanitizer.compactIsbnDigits(book.isbn)
            ?.takeIf { it.length == 10 || it.length == 13 }
        if (isbn != null) {
            ordered.add(isbn)
        }
        ordered.addAll(CoverSearchQueryBuilder.buildSuggestedQueries(book))
        return ordered.toList()
    }

    fun buildInitialQuery(book: Book): String {
        val isbn = BookMetadataSanitizer.compactIsbnDigits(book.isbn)
            ?.takeIf { it.length == 10 || it.length == 13 }
        return isbn ?: CoverSearchQueryBuilder.buildInitialQuery(book)
    }

    fun buildFieldDiffs(
        current: BookMetadataDraft,
        candidate: RemoteMetadataCandidate,
    ): List<MetadataFieldDiff> = BookMetadataField.entries.mapNotNull { field ->
        val remoteRaw = candidate.fields[field]?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@mapNotNull null
        val currentRaw = current.valueFor(field)?.trim()?.takeIf { it.isNotEmpty() }
        if (currentRaw == remoteRaw) {
            null
        } else {
            MetadataFieldDiff(
                field = field,
                currentValue = currentRaw,
                remoteValue = remoteRaw,
                isCurrentEmpty = currentRaw == null,
            )
        }
    }

    fun applySelectedFields(
        current: BookMetadataDraft,
        candidate: RemoteMetadataCandidate,
        selectedFields: Set<BookMetadataField>,
    ): BookMetadataDraft {
        var result = current
        // 先应用 Series 再应用 SeriesPosition，避免 Series 为空时 SeriesPosition 被拦截
        val orderedFields = BookMetadataField.entries.filter { it in selectedFields }
        for (field in orderedFields) {
            val remoteVal = candidate.fields[field]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            result = result.withField(field, remoteVal)
        }
        return result
    }
}
