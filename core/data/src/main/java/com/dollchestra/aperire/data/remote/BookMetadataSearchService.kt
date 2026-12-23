package com.dollchestra.aperire.data.remote

import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import com.dollchestra.aperire.domain.book.RemoteMetadataCandidate
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 面向书籍元数据自动填写的公开书目检索服务（NDL OpenSearch + openBD、Bangumi v0、Google Books）。
 */
class BookMetadataSearchService(
    baseOkHttpClient: OkHttpClient,
) {
    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .dns(SafePublicDns)
        .build()

    suspend fun search(
        query: String,
        source: MetadataSearchSource,
    ): Result<List<RemoteMetadataCandidate>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
        try {
            val results = when (source) {
                MetadataSearchSource.Ndl -> searchNdl(trimmed)
                MetadataSearchSource.Bangumi -> searchBangumi(trimmed)
                MetadataSearchSource.GoogleBooks -> searchGoogleBooks(trimmed)
            }
            Result.success(results)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        }
    }

    suspend fun enrichCandidate(
        candidate: RemoteMetadataCandidate,
    ): RemoteMetadataCandidate = withContext(Dispatchers.IO) {
        if (!candidate.needsDetailEnrichment) return@withContext candidate
        val key = candidate.enrichmentKey?.takeIf { it.isNotBlank() } ?: return@withContext candidate
        try {
            when (candidate.source) {
                MetadataSearchSource.Ndl -> enrichNdlWithOpenBd(candidate, key)
                MetadataSearchSource.Bangumi -> enrichBangumiSubject(candidate, key)
                MetadataSearchSource.GoogleBooks -> candidate
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            candidate.copy(needsDetailEnrichment = false)
        } catch (_: IllegalArgumentException) {
            candidate.copy(needsDetailEnrichment = false)
        }
    }

    internal fun parseNdlOpenSearchXml(xml: String): List<RemoteMetadataCandidate> =
        BookMetadataResponseParsers.parseNdlOpenSearchXml(xml)

    internal fun parseOpenBdEnrichmentJson(jsonText: String): OpenBdEnrichment? =
        BookMetadataResponseParsers.parseOpenBdEnrichmentJson(jsonText)

    internal fun parseBangumiSubjectDetailJson(jsonText: String): RemoteMetadataCandidate? =
        BookMetadataResponseParsers.parseBangumiSubjectDetailJson(jsonText)

    internal fun parseGoogleBooksVolumesJson(jsonText: String): List<RemoteMetadataCandidate> =
        BookMetadataResponseParsers.parseGoogleBooksVolumesJson(jsonText)

    private fun searchNdl(query: String): List<RemoteMetadataCandidate> {
        val compactIsbn = BookMetadataSanitizer.compactIsbnDigits(query)
            ?.takeIf { it.length == 10 || it.length == 13 }
        val encoded = URLEncoder.encode(compactIsbn ?: query, StandardCharsets.UTF_8.name())
        val paramName = if (compactIsbn != null) "isbn" else "title"
        val url = "$NDL_OPENSEARCH_BASE?$paramName=$encoded&mediatype=books&cnt=$NDL_SEARCH_LIMIT"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/rss+xml, application/xml, text/xml")
            .get()
            .build()
        return parseNdlOpenSearchXml(executeBoundedTextRequest(request))
    }

    private fun enrichNdlWithOpenBd(
        candidate: RemoteMetadataCandidate,
        isbn: String,
    ): RemoteMetadataCandidate {
        val encoded = URLEncoder.encode(isbn, StandardCharsets.UTF_8.name())
        val request = Request.Builder()
            .url("$OPENBD_API_BASE?isbn=$encoded")
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        val enrichment = parseOpenBdEnrichmentJson(executeBoundedTextRequest(request))
            ?: return candidate.copy(needsDetailEnrichment = false)

        val mergedFields = LinkedHashMap(candidate.fields)
        if (!enrichment.description.isNullOrBlank() && mergedFields[BookMetadataField.Description].isNullOrBlank()) {
            mergedFields[BookMetadataField.Description] = enrichment.description
        }
        if (!enrichment.publishDate.isNullOrBlank() &&
            mergedFields[BookMetadataField.PublishDate].orEmpty().length < enrichment.publishDate.length
        ) {
            mergedFields[BookMetadataField.PublishDate] = enrichment.publishDate
        }
        if (!enrichment.series.isNullOrBlank() && mergedFields[BookMetadataField.Series].isNullOrBlank()) {
            mergedFields[BookMetadataField.Series] = enrichment.series
        }
        if (!enrichment.publisher.isNullOrBlank() && mergedFields[BookMetadataField.Publisher].isNullOrBlank()) {
            mergedFields[BookMetadataField.Publisher] = enrichment.publisher
        }

        val resolvedCover = enrichment.coverUrl ?: candidate.fullCoverUrl
        return candidate.copy(
            fields = mergedFields,
            thumbnailUrl = resolvedCover ?: candidate.thumbnailUrl,
            fullCoverUrl = resolvedCover,
            needsDetailEnrichment = false,
        )
    }

    private fun searchBangumi(query: String): List<RemoteMetadataCandidate> {
        val payload = JsonObject(
            mapOf(
                "keyword" to JsonPrimitive(query),
                "filter" to JsonObject(
                    mapOf("type" to JsonArray(listOf(JsonPrimitive(BANGUMI_SUBJECT_TYPE_BOOK))))
                )
            )
        ).toString()
        val request = Request.Builder()
            .url("$BANGUMI_API_BASE/v0/search/subjects?limit=$BANGUMI_SEARCH_LIMIT")
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return BookMetadataResponseParsers.parseBangumiSearchJson(executeBoundedTextRequest(request))
    }

    private fun enrichBangumiSubject(
        candidate: RemoteMetadataCandidate,
        subjectId: String,
    ): RemoteMetadataCandidate {
        val request = Request.Builder()
            .url("$BANGUMI_API_BASE/v0/subjects/$subjectId")
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        val detailed = parseBangumiSubjectDetailJson(executeBoundedTextRequest(request))
            ?: return candidate.copy(needsDetailEnrichment = false)
        val mergedFields = LinkedHashMap(candidate.fields)
        detailed.fields.forEach { (field, value) ->
            if (value.isNotBlank()) mergedFields[field] = value
        }
        return candidate.copy(
            displayTitle = detailed.displayTitle.ifBlank { candidate.displayTitle },
            subtitleSummary = detailed.subtitleSummary ?: candidate.subtitleSummary,
            thumbnailUrl = detailed.thumbnailUrl ?: candidate.thumbnailUrl,
            fullCoverUrl = detailed.fullCoverUrl ?: candidate.fullCoverUrl,
            fields = mergedFields,
            needsDetailEnrichment = false,
        )
    }

    private fun searchGoogleBooks(query: String): List<RemoteMetadataCandidate> {
        val compactIsbn = BookMetadataSanitizer.compactIsbnDigits(query)
            ?.takeIf { it.length == 10 || it.length == 13 }
        val qValue = if (compactIsbn != null) "isbn:$compactIsbn" else query
        val encoded = URLEncoder.encode(qValue, StandardCharsets.UTF_8.name())
        val request = Request.Builder()
            .url("https://www.googleapis.com/books/v1/volumes?q=$encoded&maxResults=$GOOGLE_BOOKS_LIMIT&printType=books")
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return parseGoogleBooksVolumesJson(executeBoundedTextRequest(request))
    }

    private fun executeBoundedTextRequest(request: Request): String {
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val body = response.body ?: return ""
            ensureWithinSizeLimit(body.contentLength())
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(READ_BUFFER_BYTES)
            var total = 0L
            body.byteStream().use { stream ->
                var read = stream.read(buffer)
                while (read > 0) {
                    total += read
                    ensureWithinSizeLimit(total)
                    output.write(buffer, 0, read)
                    read = stream.read(buffer)
                }
            }
            return output.toString(StandardCharsets.UTF_8.name())
        }
    }

    private fun ensureWithinSizeLimit(bytes: Long) {
        if (bytes > MAX_RESPONSE_BYTES) {
            throw IOException("Metadata response exceeds maximum allowed size")
        }
    }

    companion object {
        private const val REQUEST_TIMEOUT_SECONDS = 12L
        private const val MAX_RESPONSE_BYTES = 2L * 1024L * 1024L
        private const val READ_BUFFER_BYTES = 16 * 1024
        private const val NDL_OPENSEARCH_BASE = "https://ndlsearch.ndl.go.jp/api/opensearch"
        private const val OPENBD_API_BASE = "https://api.openbd.jp/v1/get"
        private const val BANGUMI_API_BASE = "https://api.bgm.tv"
        private const val BANGUMI_SUBJECT_TYPE_BOOK = 1
        private const val NDL_SEARCH_LIMIT = 15
        private const val BANGUMI_SEARCH_LIMIT = 15
        private const val GOOGLE_BOOKS_LIMIT = 15
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val APP_USER_AGENT = "Aperire/1.0 (Android; https://github.com/dollchestra/Aperire)"
    }
}
