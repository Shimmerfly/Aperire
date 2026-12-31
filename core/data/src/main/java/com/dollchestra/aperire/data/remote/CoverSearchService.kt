package com.dollchestra.aperire.data.remote

import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import uniffi.aperire_core.extractBingCoverMetaJsonFfi

/**
 * 面向轻小说与出版物的多源网络封面检索与图片下载服务。
 *
 * - [CoverSearchSource.Bangumi]：调用 Bangumi v0 书籍搜索接口，并对命中的系列条目自动展开关联单行本各卷封面。
 * - [CoverSearchSource.GoogleBooks]：检索国际/日文/台版出版物并优先提取高分辨率版本。
 * - [CoverSearchSource.BingImages]：限定竖版比例检索泛用封面（适用于 Web 小说、同人与冷门轻小说）。
 */
class CoverSearchService(
    baseOkHttpClient: OkHttpClient
) {
    internal val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun search(
        query: String,
        source: CoverSearchSource
    ): Result<List<RemoteCoverCandidate>> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
        try {
            val results = when (source) {
                CoverSearchSource.Bangumi -> searchBangumi(trimmed)
                CoverSearchSource.GoogleBooks -> searchGoogleBooks(trimmed)
                CoverSearchSource.BingImages -> searchBingImages(trimmed)
            }
            Result.success(results)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun fetchCandidateImageBytes(candidate: RemoteCoverCandidate): Result<ByteArray> {
        val primary = fetchImageBytes(candidate.fullImageUrl, candidate.referer)
        if (primary.isSuccess) return primary
        if (candidate.thumbnailUrl.isNotBlank() && candidate.thumbnailUrl != candidate.fullImageUrl) {
            return fetchImageBytes(candidate.thumbnailUrl, candidate.referer)
        }
        return primary
    }

    suspend fun fetchImageBytes(
        url: String,
        referer: String? = null
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val normalized = normalizeHttpUrl(url)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported image URL"))
        try {
            val requestBuilder = Request.Builder()
                .url(normalized)
                .header("User-Agent", selectImageUserAgent(normalized))
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            if (!referer.isNullOrBlank()) {
                requestBuilder.header("Referer", referer)
            }
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IOException("HTTP ${response.code}"))
                }
                val body = response.body ?: return@withContext Result.failure(IOException("Empty body"))
                val contentLength = body.contentLength()
                if (contentLength > MAX_IMAGE_BYTES) {
                    return@withContext Result.failure(IOException("Image exceeds size limit"))
                }
                val bytes = readBoundedBytes(body.byteStream(), MAX_IMAGE_BYTES)
                if (bytes.isEmpty()) {
                    return@withContext Result.failure(IOException("Empty image payload"))
                }
                Result.success(bytes)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    // region Bangumi

    private suspend fun searchBangumi(query: String): List<RemoteCoverCandidate> {
        val primary = runCatching { searchBangumiV0(query) }.getOrNull()
        if (!primary.isNullOrEmpty()) return primary
        return searchBangumiLegacy(query)
    }

    private suspend fun searchBangumiV0(query: String): List<RemoteCoverCandidate> {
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
            .header("User-Agent", BANGUMI_USER_AGENT)
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val bodyText = executeTextRequest(request)
        val root = json.parseToJsonElement(bodyText).jsonObject
        val items = root["data"]?.jsonArray ?: return emptyList()

        val baseCandidates = mutableListOf<RemoteCoverCandidate>()
        val seriesSubjectIds = mutableListOf<Int>()
        val seenIds = LinkedHashSet<String>()

        for (element in items) {
            val obj = element as? JsonObject ?: continue
            val subjectId = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
            val isSeries = obj["series"]?.jsonPrimitive?.booleanOrNull == true
            if (isSeries && seriesSubjectIds.size < MAX_BANGUMI_SERIES_EXPANSION) {
                seriesSubjectIds.add(subjectId)
            }
            val candidate = parseBangumiSubject(obj, subjectId) ?: continue
            if (seenIds.add(candidate.id)) {
                baseCandidates.add(candidate)
            }
        }

        // 轻小说主条目通常为系列总条，自动展开其关联单行本以直接提供各卷高清封面
        if (seriesSubjectIds.isNotEmpty()) {
            val relatedVolumes = coroutineScope {
                seriesSubjectIds.map { seriesId ->
                    async {
                        runCatching { fetchBangumiRelatedVolumes(seriesId) }.getOrDefault(emptyList())
                    }
                }.awaitAll().flatten()
            }
            for (volume in relatedVolumes) {
                if (seenIds.add(volume.id)) {
                    baseCandidates.add(volume)
                }
            }
        }

        return baseCandidates
    }

    private fun fetchBangumiRelatedVolumes(seriesSubjectId: Int): List<RemoteCoverCandidate> {
        val request = Request.Builder()
            .url("$BANGUMI_API_BASE/v0/subjects/$seriesSubjectId/subjects")
            .header("User-Agent", BANGUMI_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        val bodyText = executeTextRequest(request)
        val array = json.parseToJsonElement(bodyText).jsonArray
        val volumes = mutableListOf<RemoteCoverCandidate>()

        for (element in array) {
            val obj = element as? JsonObject ?: continue
            val relation = obj["relation"]?.jsonPrimitive?.content.orEmpty()
            val subjectType = obj["type"]?.jsonPrimitive?.intOrNull ?: BANGUMI_SUBJECT_TYPE_BOOK
            if (subjectType != BANGUMI_SUBJECT_TYPE_BOOK) continue
            if (relation !in BANGUMI_VOLUME_RELATIONS) continue

            val id = obj["id"]?.jsonPrimitive?.intOrNull ?: continue
            val rawImage = obj["images"]?.let(::extractBangumiLargeImage)
                ?: obj["image"]?.jsonPrimitive?.content
                ?: continue
            val fullUrl = normalizeBangumiLargeCoverUrl(rawImage) ?: continue
            val thumbUrl = normalizeBangumiCommonCoverUrl(rawImage) ?: fullUrl
            val nameCn = obj["name_cn"]?.jsonPrimitive?.content?.trim().orEmpty()
            val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
            val displayTitle = nameCn.ifEmpty { name }.ifEmpty { continue }

            volumes.add(
                RemoteCoverCandidate(
                    id = "bgm_$id",
                    source = CoverSearchSource.Bangumi,
                    title = displayTitle,
                    subtitle = relation.takeIf { it.isNotEmpty() },
                    thumbnailUrl = thumbUrl,
                    fullImageUrl = fullUrl,
                    referer = BANGUMI_REFERER
                )
            )
            if (volumes.size >= MAX_BANGUMI_VOLUMES_PER_SERIES) break
        }

        return volumes
    }

    private fun searchBangumiLegacy(query: String): List<RemoteCoverCandidate> {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val request = Request.Builder()
            .url("$BANGUMI_API_BASE/search/subject/$encoded?type=$BANGUMI_SUBJECT_TYPE_BOOK&responseGroup=large&max_results=$BANGUMI_SEARCH_LIMIT")
            .header("User-Agent", BANGUMI_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        val bodyText = executeTextRequest(request)
        val root = json.parseToJsonElement(bodyText).jsonObject
        val items = root["list"]?.jsonArray ?: return emptyList()

        return items.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            parseBangumiSubject(obj, id)
        }
    }

    private fun parseBangumiSubject(obj: JsonObject, subjectId: Int): RemoteCoverCandidate? {
        val imagesEl = obj["images"]
        val fullUrl = imagesEl?.let(::extractBangumiLargeImage)
            ?: obj["image"]?.jsonPrimitive?.content?.let(::normalizeBangumiLargeCoverUrl)
            ?: return null
        val thumbUrl = imagesEl?.let(::extractBangumiThumbImage)
            ?: normalizeBangumiCommonCoverUrl(fullUrl)
            ?: fullUrl

        val nameCn = obj["name_cn"]?.jsonPrimitive?.content?.trim().orEmpty()
        val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
        val title = nameCn.ifEmpty { name }.ifEmpty { return null }
        val date = (obj["date"] ?: obj["air_date"])?.jsonPrimitive?.content?.trim().orEmpty()
        val subtitle = buildList {
            if (nameCn.isNotEmpty() && name.isNotEmpty() && name != nameCn) add(name)
            if (date.isNotEmpty()) add(date)
        }.joinToString(" · ").takeIf { it.isNotEmpty() }

        return RemoteCoverCandidate(
            id = "bgm_$subjectId",
            source = CoverSearchSource.Bangumi,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbUrl,
            fullImageUrl = fullUrl,
            referer = BANGUMI_REFERER
        )
    }

    private fun extractBangumiLargeImage(element: JsonElement): String? {
        val obj = element as? JsonObject ?: return null
        val candidate = obj.stringOrNull("large")
            ?: obj.stringOrNull("common")
            ?: obj.stringOrNull("medium")
            ?: obj.stringOrNull("small")
            ?: return null
        return normalizeBangumiLargeCoverUrl(candidate)
    }

    private fun extractBangumiThumbImage(element: JsonElement): String? {
        val obj = element as? JsonObject ?: return null
        val candidate = obj.stringOrNull("common")
            ?: obj.stringOrNull("medium")
            ?: obj.stringOrNull("large")
            ?: return null
        return normalizeHttpUrl(candidate)
    }

    private fun normalizeBangumiLargeCoverUrl(rawUrl: String): String? {
        val normalized = normalizeHttpUrl(rawUrl) ?: return null
        return normalized
            .replace("/r/400/pic/cover/", "/pic/cover/")
            .replace("/r/200/pic/cover/", "/pic/cover/")
            .replace("/pic/cover/c/", "/pic/cover/l/")
            .replace("/pic/cover/m/", "/pic/cover/l/")
            .replace("/pic/cover/s/", "/pic/cover/l/")
            .replace("/pic/cover/g/", "/pic/cover/l/")
    }

    private fun normalizeBangumiCommonCoverUrl(rawUrl: String): String? {
        val normalized = normalizeHttpUrl(rawUrl) ?: return null
        return normalized
            .replace("/pic/cover/l/", "/pic/cover/c/")
            .replace("/pic/cover/s/", "/pic/cover/c/")
            .replace("/pic/cover/g/", "/pic/cover/c/")
    }

    // endregion

    // region Google Books

    private fun searchGoogleBooks(query: String): List<RemoteCoverCandidate> {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val request = Request.Builder()
            .url("https://www.googleapis.com/books/v1/volumes?q=$encoded&maxResults=$GOOGLE_BOOKS_LIMIT&printType=books")
            .header("User-Agent", BANGUMI_USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        val bodyText = executeTextRequest(request)
        val root = json.parseToJsonElement(bodyText).jsonObject
        val items = root["items"]?.jsonArray ?: return emptyList()

        val results = mutableListOf<RemoteCoverCandidate>()
        for (element in items) {
            val itemObj = element as? JsonObject ?: continue
            val volumeId = itemObj.stringOrNull("id") ?: continue
            val volumeInfo = itemObj["volumeInfo"] as? JsonObject ?: continue
            val imageLinks = volumeInfo["imageLinks"] as? JsonObject ?: continue

            val rawThumb = imageLinks.stringOrNull("thumbnail")
                ?: imageLinks.stringOrNull("smallThumbnail")
                ?: continue
            val rawBest = imageLinks.stringOrNull("extraLarge")
                ?: imageLinks.stringOrNull("large")
                ?: imageLinks.stringOrNull("medium")
                ?: rawThumb

            val thumbUrl = upgradeGoogleBooksImageUrl(rawThumb, highRes = false) ?: continue
            val fullUrl = upgradeGoogleBooksImageUrl(rawBest, highRes = true) ?: thumbUrl

            val title = volumeInfo.stringOrNull("title") ?: continue
            val authors = (volumeInfo["authors"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }
                ?.joinToString(" / ")
            val publishedDate = volumeInfo.stringOrNull("publishedDate")
            val subtitle = listOfNotNull(authors?.takeIf { it.isNotEmpty() }, publishedDate)
                .joinToString(" · ")
                .takeIf { it.isNotEmpty() }

            results.add(
                RemoteCoverCandidate(
                    id = "gbooks_$volumeId",
                    source = CoverSearchSource.GoogleBooks,
                    title = title,
                    subtitle = subtitle,
                    thumbnailUrl = thumbUrl,
                    fullImageUrl = fullUrl
                )
            )
        }
        return results
    }

    internal fun upgradeGoogleBooksImageUrl(raw: String, highRes: Boolean): String? {
        val trimmed = raw.trim()
        val upgraded = if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://${trimmed.substring(7)}"
        } else {
            trimmed
        }
        val https = normalizeHttpUrl(upgraded) ?: return null
        val withoutCurl = https.replace("&edge=curl", "").replace("?edge=curl&", "?")
        if (!highRes) return withoutCurl
        return if (withoutCurl.contains("zoom=1")) {
            withoutCurl.replace("zoom=1", "zoom=0")
        } else if (withoutCurl.contains("zoom=5")) {
            withoutCurl.replace("zoom=5", "zoom=0")
        } else {
            withoutCurl
        }
    }

    // endregion

    // region Bing Images

    private fun searchBingImages(query: String): List<RemoteCoverCandidate> {
        val searchQuery = if (query.contains("封面") || query.contains("cover", ignoreCase = true) || query.contains("表紙")) {
            query
        } else {
            "$query 封面"
        }
        val encoded = URLEncoder.encode(searchQuery, StandardCharsets.UTF_8.name())
        val request = Request.Builder()
            .url("https://www.bing.com/images/async?q=$encoded&first=0&count=$BING_SEARCH_LIMIT&qft=+filterui:aspect-tall")
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,ja;q=0.8,en;q=0.7")
            .get()
            .build()

        val html = executeTextRequest(request)
        val rawMetas = extractBingCoverMetaJsonFfi(html)

        val results = mutableListOf<RemoteCoverCandidate>()
        val seenUrls = LinkedHashSet<String>()

        for ((index, rawMeta) in rawMetas.withIndex()) {
            val meta = runCatching { json.parseToJsonElement(rawMeta).jsonObject }.getOrNull() ?: continue
            val fullUrl = meta.stringOrNull("murl")?.let(::normalizeHttpUrl) ?: continue
            val thumbUrl = meta.stringOrNull("turl")?.let(::normalizeHttpUrl) ?: fullUrl
            if (!seenUrls.add(fullUrl)) continue

            val title = meta.stringOrNull("t")?.takeIf { it.isNotBlank() } ?: query
            val width = meta["mw"]?.jsonPrimitive?.intOrNull ?: 0
            val height = meta["mh"]?.jsonPrimitive?.intOrNull ?: 0
            val referer = meta.stringOrNull("purl")?.let(::normalizeHttpUrl)
            val subtitle = if (width > 0 && height > 0) "${width}×${height}" else null

            results.add(
                RemoteCoverCandidate(
                    id = "bing_${index}_${fullUrl.hashCode()}",
                    source = CoverSearchSource.BingImages,
                    title = title,
                    subtitle = subtitle,
                    thumbnailUrl = thumbUrl,
                    fullImageUrl = fullUrl,
                    referer = referer,
                    width = width,
                    height = height
                )
            )
        }

        return results.sortedByDescending { candidate ->
            val isPortrait = candidate.height > candidate.width && candidate.width > 0
            val pixelScore = (candidate.width.toLong() * candidate.height.toLong()).coerceAtMost(4_000_000L)
            (if (isPortrait) 10_000_000L else 0L) + pixelScore
        }
    }

    // endregion

    // region HTTP Helpers

    private fun executeTextRequest(request: Request): String {
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun normalizeHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> null
        }
    }

    private fun selectImageUserAgent(url: String): String {
        return if (url.contains("bgm.tv", ignoreCase = true)) {
            BANGUMI_USER_AGENT
        } else {
            BROWSER_USER_AGENT
        }
    }

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Long): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("Image exceeds maximum allowed size")
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content.trim().takeIf { it.isNotEmpty() }
    }

    // endregion

    companion object {
        private const val REQUEST_TIMEOUT_SECONDS = 12L
        private const val MAX_IMAGE_BYTES = 16L * 1024L * 1024L
        private const val BANGUMI_API_BASE = "https://api.bgm.tv"
        private const val BANGUMI_REFERER = "https://bgm.tv/"
        private const val BANGUMI_SUBJECT_TYPE_BOOK = 1
        private const val BANGUMI_SEARCH_LIMIT = 20
        private const val MAX_BANGUMI_SERIES_EXPANSION = 2
        private const val MAX_BANGUMI_VOLUMES_PER_SERIES = 24
        private const val GOOGLE_BOOKS_LIMIT = 20
        private const val BING_SEARCH_LIMIT = 30
        private val BANGUMI_VOLUME_RELATIONS = setOf("单行本", "书籍", "番外篇", "前传", "续集")
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val BANGUMI_USER_AGENT = "Aperire/1.0 (Android; https://github.com/dollchestra/Aperire)"
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
