package com.dollchestra.aperire.data.remote.s3

import com.dollchestra.aperire.domain.system.S3Config
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TreeMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * AWS Signature Version 4 (SigV4) 签名与 S3 请求构造器（零外部 SDK 依赖）。
 *
 * 严格使用 AWS RFC 3986 百分号编码直接写入 [HttpUrl]，确保 wire-level 路径/查询串与
 * Canonical Request 逐字节一致，避免特殊字符引发 `SignatureDoesNotMatch`。
 */
internal object S3Signer {
    const val EMPTY_PAYLOAD_HASH = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    const val UNSIGNED_PAYLOAD = "UNSIGNED-PAYLOAD"

    private const val ALGORITHM = "AWS4-HMAC-SHA256"
    private const val SERVICE = "s3"
    private const val TERMINATOR = "aws4_request"
    private const val HMAC_SHA256 = "HmacSHA256"
    private const val HASH_BUFFER_SIZE = 32 * 1024
    private const val HEX_UPPER = "0123456789ABCDEF"
    private const val HEX_LOWER = "0123456789abcdef"

    private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")
    private val AMZ_DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.US).withZone(ZoneOffset.UTC)
    private val DATE_STAMP_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US).withZone(ZoneOffset.UTC)

    data class BuiltTarget(
        val url: HttpUrl,
        val canonicalUri: String,
        val canonicalQuery: String,
        val hostHeader: String
    )

    fun buildTarget(
        config: S3Config,
        objectKey: String = "",
        queryParams: List<Pair<String, String>> = emptyList()
    ): BuiltTarget? {
        val endpoint = config.normalizedEndpointUrl
        if (endpoint.isEmpty()) return null
        val baseUrl = endpoint.toHttpUrlOrNull() ?: return null
        val bucket = config.bucket.trim()
        if (bucket.isEmpty()) return null

        val targetHost = if (config.pathStyle) {
            baseUrl.host
        } else {
            "$bucket.${baseUrl.host}"
        }

        val pathSegments = buildList {
            for (seg in baseUrl.pathSegments) {
                if (seg.isNotEmpty()) add(seg)
            }
            if (config.pathStyle) {
                add(bucket)
            }
            val cleanKey = objectKey.trimStart('/')
            if (cleanKey.isNotEmpty()) {
                for (seg in cleanKey.split('/')) {
                    add(seg)
                }
            }
        }

        val encodedSegments = pathSegments.map { awsUriEncode(it) }
        val canonicalUri = if (encodedSegments.isEmpty()) {
            "/"
        } else {
            "/${encodedSegments.joinToString("/")}"
        }

        val sortedEncodedQuery = queryParams
            .map { (k, v) -> awsUriEncode(k) to awsUriEncode(v) }
            .sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })

        val canonicalQuery = sortedEncodedQuery.joinToString("&") { (k, v) -> "$k=$v" }

        val urlBuilder = runCatching {
            HttpUrl.Builder()
                .scheme(baseUrl.scheme)
                .host(targetHost)
                .port(baseUrl.port)
        }.getOrNull() ?: return null

        if (encodedSegments.isEmpty()) {
            urlBuilder.addEncodedPathSegment("")
        } else {
            for (encodedSeg in encodedSegments) {
                urlBuilder.addEncodedPathSegment(encodedSeg)
            }
        }

        for ((encodedKey, encodedVal) in sortedEncodedQuery) {
            urlBuilder.addEncodedQueryParameter(encodedKey, encodedVal)
        }

        val builtUrl = urlBuilder.build()
        val hostHeader = formatHostHeader(builtUrl)
        return BuiltTarget(
            url = builtUrl,
            canonicalUri = canonicalUri,
            canonicalQuery = canonicalQuery,
            hostHeader = hostHeader
        )
    }

    fun buildSignedRequest(
        config: S3Config,
        method: String,
        target: BuiltTarget,
        payloadHash: String = EMPTY_PAYLOAD_HASH,
        body: RequestBody? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        instant: Instant = Instant.now()
    ): Request {
        val amzDate = AMZ_DATE_FORMATTER.format(instant)
        val dateStamp = DATE_STAMP_FORMATTER.format(instant)
        val region = config.effectiveRegion

        val headersToSign = TreeMap<String, String>()
        headersToSign["host"] = target.hostHeader
        headersToSign["x-amz-content-sha256"] = payloadHash
        headersToSign["x-amz-date"] = amzDate
        for ((name, value) in extraHeaders) {
            val lower = name.trim().lowercase(Locale.US)
            if (lower.isNotEmpty()) {
                headersToSign[lower] = value.trim().replace(WHITESPACE_COLLAPSE_REGEX, " ")
            }
        }

        val canonicalHeaders = buildString {
            for ((k, v) in headersToSign) {
                append(k).append(':').append(v).append('\n')
            }
        }
        val signedHeaders = headersToSign.keys.joinToString(";")

        val canonicalRequest = buildString {
            append(method.uppercase(Locale.US)).append('\n')
            append(target.canonicalUri).append('\n')
            append(target.canonicalQuery).append('\n')
            append(canonicalHeaders).append('\n')
            append(signedHeaders).append('\n')
            append(payloadHash)
        }

        val credentialScope = "$dateStamp/$region/$SERVICE/$TERMINATOR"
        val stringToSign = buildString {
            append(ALGORITHM).append('\n')
            append(amzDate).append('\n')
            append(credentialScope).append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8)))
        }

        val signingKey = deriveSigningKey(config.secretAccessKey, dateStamp, region)
        val signature = hmacSha256(signingKey, stringToSign.toByteArray(Charsets.UTF_8)).toHexLower()
        val authorization = "$ALGORITHM Credential=${config.accessKeyId.trim()}/$credentialScope, " +
            "SignedHeaders=$signedHeaders, Signature=$signature"

        val builder = Request.Builder()
            .url(target.url)
            .header("x-amz-date", amzDate)
            .header("x-amz-content-sha256", payloadHash)
            .header("Authorization", authorization)
            .method(method.uppercase(Locale.US), body)

        for ((name, value) in extraHeaders) {
            builder.header(name, value)
        }
        return builder.build()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.toHexLower()
    }

    fun sha256Hex(inputStream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(HASH_BUFFER_SIZE)
        inputStream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexLower()
    }

    fun awsUriEncode(input: String): String {
        val bytes = input.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size)
        for (b in bytes) {
            val ch = b.toInt() and 0xFF
            if (isAwsUnreserved(ch)) {
                out.append(ch.toChar())
            } else {
                out.append('%')
                out.append(HEX_UPPER[ch ushr 4])
                out.append(HEX_UPPER[ch and 0x0F])
            }
        }
        return out.toString()
    }

    private fun deriveSigningKey(secretAccessKey: String, dateStamp: String, region: String): ByteArray {
        val kSecret = ("AWS4$secretAccessKey").toByteArray(Charsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp.toByteArray(Charsets.UTF_8))
        val kRegion = hmacSha256(kDate, region.toByteArray(Charsets.UTF_8))
        val kService = hmacSha256(kRegion, SERVICE.toByteArray(Charsets.UTF_8))
        return hmacSha256(kService, TERMINATOR.toByteArray(Charsets.UTF_8))
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_SHA256)
        mac.init(SecretKeySpec(key, HMAC_SHA256))
        return mac.doFinal(data)
    }

    private fun formatHostHeader(url: HttpUrl): String {
        val hostPart = if (url.host.contains(':')) "[${url.host}]" else url.host
        val isDefaultPort = (url.scheme == "http" && url.port == 80) ||
            (url.scheme == "https" && url.port == 443)
        return if (isDefaultPort) hostPart else "$hostPart:${url.port}"
    }

    private fun isAwsUnreserved(byteVal: Int): Boolean =
        (byteVal in 'A'.code..'Z'.code) ||
            (byteVal in 'a'.code..'z'.code) ||
            (byteVal in '0'.code..'9'.code) ||
            byteVal == '-'.code ||
            byteVal == '_'.code ||
            byteVal == '.'.code ||
            byteVal == '~'.code

    private fun ByteArray.toHexLower(): String {
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = HEX_LOWER[v ushr 4]
            out[i * 2 + 1] = HEX_LOWER[v and 0x0F]
        }
        return String(out)
    }
}
