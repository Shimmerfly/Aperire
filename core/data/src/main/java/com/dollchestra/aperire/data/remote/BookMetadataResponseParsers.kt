package com.dollchestra.aperire.data.remote

import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import uniffi.aperire_core.parseBangumiSearchFfi
import uniffi.aperire_core.parseBangumiSubjectDetailFfi
import uniffi.aperire_core.parseGoogleBooksVolumesFfi
import uniffi.aperire_core.parseNdlOpensearchCandidatesFfi
import uniffi.aperire_core.parseOpenbdEnrichmentFfi

@Serializable
internal data class OpenBdEnrichment(
    val description: String? = null,
    val coverUrl: String? = null,
    val publishDate: String? = null,
    val series: String? = null,
    val publisher: String? = null,
) {
    val isEmpty: Boolean
        get() = listOf(description, coverUrl, publishDate, series, publisher).all { it == null }
}

@Serializable
private data class RustRemoteMetadataCandidateDto(
    val id: String,
    val source: String,
    val displayTitle: String,
    val subtitleSummary: String? = null,
    val thumbnailUrl: String? = null,
    val fullCoverUrl: String? = null,
    val coverReferer: String? = null,
    val fields: Map<String, String> = emptyMap(),
    val needsDetailEnrichment: Boolean = false,
    val enrichmentKey: String? = null,
) {
    fun toDomain(): RemoteMetadataCandidate? {
        val mappedSource = runCatching { MetadataSearchSource.valueOf(source) }.getOrNull() ?: return null
        val mappedFields = LinkedHashMap<BookMetadataField, String>(fields.size)
        for ((k, v) in fields) {
            val field = BookMetadataField.fromStorageKey(k) ?: continue
            mappedFields[field] = v
        }
        return RemoteMetadataCandidate(
            id = id,
            source = mappedSource,
            displayTitle = displayTitle,
            subtitleSummary = subtitleSummary,
            thumbnailUrl = thumbnailUrl,
            fullCoverUrl = fullCoverUrl,
            coverReferer = coverReferer,
            fields = mappedFields,
            needsDetailEnrichment = needsDetailEnrichment,
            enrichmentKey = enrichmentKey,
        )
    }
}

internal object BookMetadataResponseParsers {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseNdlOpenSearchXml(xml: String): List<RemoteMetadataCandidate> {
        if (xml.isBlank()) return emptyList()
        return decodeCandidateList(parseNdlOpensearchCandidatesFfi(xml))
    }

    fun parseOpenBdEnrichmentJson(jsonText: String): OpenBdEnrichment? {
        if (jsonText.isBlank()) return null
        val parsedJson = parseOpenbdEnrichmentFfi(jsonText) ?: return null
        return runCatching { json.decodeFromString(OpenBdEnrichment.serializer(), parsedJson) }
            .getOrNull()
            ?.takeUnless { it.isEmpty }
    }

    fun parseBangumiSearchJson(jsonText: String): List<RemoteMetadataCandidate> {
        if (jsonText.isBlank()) return emptyList()
        return decodeCandidateList(parseBangumiSearchFfi(jsonText))
    }

    fun parseBangumiSubjectDetailJson(jsonText: String): RemoteMetadataCandidate? {
        if (jsonText.isBlank()) return null
        val parsedJson = parseBangumiSubjectDetailFfi(jsonText) ?: return null
        return runCatching {
            json.decodeFromString(RustRemoteMetadataCandidateDto.serializer(), parsedJson).toDomain()
        }.getOrNull()
    }

    fun parseGoogleBooksVolumesJson(jsonText: String): List<RemoteMetadataCandidate> {
        if (jsonText.isBlank()) return emptyList()
        return decodeCandidateList(parseGoogleBooksVolumesFfi(jsonText))
    }

    private fun decodeCandidateList(rawJson: String): List<RemoteMetadataCandidate> =
        runCatching {
            json.decodeFromString<List<RustRemoteMetadataCandidateDto>>(rawJson)
                .mapNotNull { it.toDomain() }
        }.getOrDefault(emptyList())
}
