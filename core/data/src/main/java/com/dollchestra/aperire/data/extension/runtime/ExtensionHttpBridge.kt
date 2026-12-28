package com.dollchestra.aperire.data.extension.runtime

import com.dollchestra.aperire.domain.extension.ExtensionDomainBlockedException
import com.dollchestra.aperire.domain.extension.ExtensionRateLimitException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
internal data class HostHttpRequestDto(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

@Serializable
internal data class HostHttpResponseDto(
    val status: Int,
    val finalUrl: String,
    val body: String,
    val headers: Map<String, String>,
)

class HostRateLimiter(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 450L
    }

    private class HostSlot {
        val mutex = Mutex()
        var nextAllowedAtMs: Long = 0L
    }

    private val slots = ConcurrentHashMap<String, HostSlot>()

    suspend fun <T> withPermit(host: String, block: suspend () -> T): T {
        val slot = slots.computeIfAbsent(host.lowercase()) { HostSlot() }
        return slot.mutex.withLock {
            val now = clockMillis()
            val waitMs = slot.nextAllowedAtMs - now
            if (waitMs > 0L) {
                delay(waitMs)
            }
            var cancelled = false
            try {
                block()
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } finally {
                if (!cancelled) {
                    slot.nextAllowedAtMs = maxOf(slot.nextAllowedAtMs, clockMillis() + minIntervalMs)
                }
            }
        }
    }

    suspend fun recordBackoff(host: String, retryAfterMs: Long) {
        val slot = slots.computeIfAbsent(host.lowercase()) { HostSlot() }
        slot.mutex.withLock {
            slot.nextAllowedAtMs = maxOf(slot.nextAllowedAtMs, clockMillis() + retryAfterMs)
        }
    }
}

class ExtensionHttpBridge(
    private val extensionId: String,
    private val allowedDomains: Set<String>,
    baseClient: OkHttpClient,
    cookieJar: CookieJar = CookieJar.NO_COOKIES,
    private val rateLimiter: HostRateLimiter = HostRateLimiter(),
) {
    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36 Aperire/1.0"
        private const val MAX_RATE_LIMIT_RETRIES = 3
        private const val MAX_TRANSIENT_IO_RETRIES = 1
        private const val TRANSIENT_IO_RETRY_DELAY_MS = 250L
        private const val INITIAL_BACKOFF_MS = 1_500L
        private const val MAX_BACKOFF_MS = 15_000L
        private const val CONNECT_TIMEOUT_SEC = 15L
        private const val READ_TIMEOUT_SEC = 25L
        private const val MAX_EXTERNAL_ASSET_BYTES = 15L * 1024L * 1024L
        private const val MAX_INITIAL_BUFFER_BYTES = 256L * 1024L
        private const val COPY_BUFFER_SIZE = 8 * 1024
        private val IPV4_LITERAL_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val client: OkHttpClient = baseClient.newBuilder()
        .cookieJar(cookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    // Cookieless client for external HTTPS image CDNs (e.g. publisher cover hosts) so session cookies never leak.
    private val publicAssetClient: OkHttpClient = baseClient.newBuilder()
        .cookieJar(CookieJar.NO_COOKIES)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    fun isHostAllowed(host: String): Boolean {
        val normalizedHost = host.trim().trimStart('.').lowercase()
        if (normalizedHost.isEmpty()) return false
        return allowedDomains.any { allowed ->
            val domain = allowed.trim().trimStart('.').lowercase()
            domain.isNotEmpty() && (normalizedHost == domain || normalizedHost.endsWith(".$domain"))
        }
    }

    internal fun isPublicExternalAssetHost(host: String): Boolean {
        val lower = host.trim().trimEnd('.').lowercase()
        val isLocalSuffix = lower == "localhost" ||
            lower.endsWith(".localhost") ||
            lower.endsWith(".local") ||
            lower.endsWith(".internal")
        return lower.isNotEmpty() &&
            lower.contains('.') &&
            !lower.contains(':') &&
            !isLocalSuffix &&
            !IPV4_LITERAL_REGEX.matches(lower)
    }

    suspend fun fetchJson(requestJson: String): String {
        val req = json.decodeFromString<HostHttpRequestDto>(requestJson)
        val response = fetch(req)
        return json.encodeToString(response)
    }

    internal suspend fun fetch(req: HostHttpRequestDto): HostHttpResponseDto =
        withContext(Dispatchers.IO) {
            val parsedUrl = req.url.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("Invalid extension request URL: ${req.url}")
            require(parsedUrl.scheme == "https" || parsedUrl.scheme == "http") {
                "Unsupported scheme: ${parsedUrl.scheme}"
            }
            if (!isHostAllowed(parsedUrl.host)) {
                throw ExtensionDomainBlockedException(extensionId, parsedUrl.host)
            }

            val isIdempotent = req.method.equals("GET", ignoreCase = true) ||
                req.method.equals("HEAD", ignoreCase = true)
            var rateLimitAttempt = 0
            var transientIoAttempt = 0
            var backoffMs = INITIAL_BACKOFF_MS

            var finalResponse: HostHttpResponseDto? = null
            while (finalResponse == null) {
                val httpRequest = buildOkHttpRequest(req)
                val outcome = try {
                    rateLimiter.withPermit(parsedUrl.host) {
                        client.newCall(httpRequest).executeCancellable { response ->
                            val finalHost = response.request.url.host
                            if (!isHostAllowed(finalHost)) {
                                throw ExtensionDomainBlockedException(extensionId, finalHost)
                            }
                            if (response.code == 429) {
                                val retryAfterSec = response.header("Retry-After")?.trim()?.toLongOrNull()
                                val waitMs = if (retryAfterSec != null && retryAfterSec > 0L) {
                                    (retryAfterSec * 1_000L).coerceAtMost(MAX_BACKOFF_MS)
                                } else {
                                    backoffMs
                                }
                                return@executeCancellable FetchAttempt.RateLimited(waitMs)
                            }
                            val responseHeaders = LinkedHashMap<String, String>()
                            for (i in 0 until response.headers.size) {
                                responseHeaders[response.headers.name(i).lowercase()] = response.headers.value(i)
                            }
                            val bodyString = response.body.string()
                            FetchAttempt.Done(
                                HostHttpResponseDto(
                                    status = response.code,
                                    finalUrl = response.request.url.toString(),
                                    body = bodyString,
                                    headers = responseHeaders,
                                )
                            )
                        }
                    }
                } catch (e: IOException) {
                    if (isIdempotent &&
                        isRetryableTransientIo(e) &&
                        transientIoAttempt < MAX_TRANSIENT_IO_RETRIES
                    ) {
                        transientIoAttempt++
                        delay(TRANSIENT_IO_RETRY_DELAY_MS)
                        continue
                    }
                    throw e
                }

                when (outcome) {
                    is FetchAttempt.Done -> finalResponse = outcome.response
                    is FetchAttempt.RateLimited -> {
                        rateLimitAttempt++
                        if (rateLimitAttempt > MAX_RATE_LIMIT_RETRIES) {
                            throw ExtensionRateLimitException(extensionId, outcome.retryAfterMs)
                        }
                        rateLimiter.recordBackoff(parsedUrl.host, outcome.retryAfterMs)
                        delay(outcome.retryAfterMs)
                        backoffMs = (backoffMs * 2L).coerceAtMost(MAX_BACKOFF_MS)
                    }
                }
            }
            finalResponse
        }

    suspend fun downloadBytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val parsedUrl = url.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid asset URL: $url")
        val isInAllowedDomain = isHostAllowed(parsedUrl.host)
        if (isInAllowedDomain) {
            require(parsedUrl.scheme == "https" || parsedUrl.scheme == "http") {
                "Unsupported scheme: ${parsedUrl.scheme}"
            }
        } else if (parsedUrl.scheme != "https" || !isPublicExternalAssetHost(parsedUrl.host)) {
            throw ExtensionDomainBlockedException(extensionId, parsedUrl.host)
        }

        val activeClient = if (isInAllowedDomain) client else publicAssetClient
        val request = Request.Builder()
            .url(parsedUrl)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        rateLimiter.withPermit(parsedUrl.host) {
            activeClient.newCall(request).executeCancellable { response ->
                val finalUrl = response.request.url
                val finalInAllowedDomain = isHostAllowed(finalUrl.host)
                if (!finalInAllowedDomain &&
                    (finalUrl.scheme != "https" || !isPublicExternalAssetHost(finalUrl.host))
                ) {
                    throw ExtensionDomainBlockedException(extensionId, finalUrl.host)
                }
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} downloading asset $url")
                }
                if (finalInAllowedDomain) {
                    response.body.bytes()
                } else {
                    readExternalImageBytes(response, url)
                }
            }
        }
    }

    private fun readExternalImageBytes(response: okhttp3.Response, url: String): ByteArray {
        val contentType = response.header("Content-Type")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()
        if (!contentType.startsWith("image/")) {
            throw IOException("Unexpected Content-Type '$contentType' for external asset $url")
        }
        return readBoundedBytes(response.body, MAX_EXTERNAL_ASSET_BYTES, url)
    }

    private fun readBoundedBytes(body: ResponseBody, maxBytes: Long, url: String): ByteArray {
        val declaredLength = body.contentLength()
        if (declaredLength > maxBytes) {
            throw IOException("External asset exceeds size limit ($declaredLength > $maxBytes): $url")
        }
        val out = ByteArrayOutputStream(declaredLength.coerceIn(0L, MAX_INITIAL_BUFFER_BYTES).toInt())
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var total = 0L
        body.byteStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("External asset exceeds size limit (>$maxBytes): $url")
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun buildOkHttpRequest(req: HostHttpRequestDto): Request {
        val builder = Request.Builder()
            .url(req.url)
            .header("User-Agent", USER_AGENT)
        for ((k, v) in req.headers) {
            if (!k.equals("User-Agent", ignoreCase = true)) {
                builder.header(k, v)
            }
        }
        val upperMethod = req.method.uppercase()
        if (upperMethod == "POST") {
            val contentType = req.headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
                ?.toMediaTypeOrNull()
                ?: "application/json; charset=utf-8".toMediaTypeOrNull()
            builder.post((req.body ?: "").toRequestBody(contentType))
        } else {
            builder.get()
        }
        return builder.build()
    }

    private fun isRetryableTransientIo(error: IOException): Boolean =
        error !is UnknownHostException &&
            error !is SSLHandshakeException &&
            error !is SSLPeerUnverifiedException

    private suspend fun <T> Call.executeCancellable(transform: (Response) -> T): T {
        val response = suspendCancellableCoroutine<Response> { cont ->
            cont.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) {
                            cont.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (cont.isActive) {
                            cont.resume(response)
                        } else {
                            response.close()
                        }
                    }
                }
            )
        }
        return response.use(transform)
    }

    private sealed interface FetchAttempt {
        data class Done(val response: HostHttpResponseDto) : FetchAttempt
        data class RateLimited(val retryAfterMs: Long) : FetchAttempt
    }
}
