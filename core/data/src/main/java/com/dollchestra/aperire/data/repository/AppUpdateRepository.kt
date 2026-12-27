package com.dollchestra.aperire.data.repository

import android.content.Context
import android.content.pm.PackageManager
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.domain.system.VersionMath
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class ReleaseApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String? = null,
    val apiUrl: String? = null,
)

class UpdateRateLimitException(
    val retryAfterMs: Long?,
    val resetAtMs: Long?,
) : Exception("GitHub API rate limit exceeded")

data class ReleaseCheckResult(
    val release: RemoteRelease?,
    val etag: String?,
    val rawBody: String?,
)

data class RemoteRelease(
    val tagName: String,
    val name: String = tagName,
    val body: String = "",
    val publishedAt: String = "",
    val htmlUrl: String,
    val isPrerelease: Boolean = false,
    val apkAsset: ReleaseApkAsset? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
) {
    val displayVersion: String
        get() = versionName?.takeIf { it.isNotBlank() } ?: tagName

    // Nightly releases reuse the fixed "nightly" tag, so append versionCode to distinguish daily builds.
    val updateIdentityKey: String
        get() = if (VersionMath.isNightlyTag(tagName) && versionCode != null) {
            "nightly:$versionCode"
        } else {
            tagName.trim()
        }
}

class AppUpdateRepository(
    private val baseOkHttpClientProvider: () -> OkHttpClient = ::defaultOkHttpClient,
    githubRepo: String = AppDataRegistry.config.updateGithubRepo,
    githubToken: String = AppDataRegistry.config.updateGithubToken,
) {
    constructor(
        baseOkHttpClient: OkHttpClient,
        githubRepo: String = AppDataRegistry.config.updateGithubRepo,
        githubToken: String = AppDataRegistry.config.updateGithubToken,
    ) : this(
        baseOkHttpClientProvider = { baseOkHttpClient },
        githubRepo = githubRepo,
        githubToken = githubToken,
    )

    private val normalizedRepo: String = githubRepo.trim().trim('/').ifBlank { DEFAULT_GITHUB_REPO }
    private val normalizedToken: String = githubToken.trim()
    private val latestReleaseApiUrl: String = "https://api.github.com/repos/$normalizedRepo/releases/latest"
    private val nightlyReleaseApiUrl: String = "https://api.github.com/repos/$normalizedRepo/releases/tags/$NIGHTLY_RELEASE_TAG"
    private val releasesApiUrl: String = "https://api.github.com/repos/$normalizedRepo/releases"
    private val fallbackReleasesHtmlUrl: String = "https://github.com/$normalizedRepo/releases"

    private val apiClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        baseOkHttpClientProvider().newBuilder()
            .connectTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        baseOkHttpClientProvider().newBuilder()
            .connectTimeout(DOWNLOAD_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(DOWNLOAD_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                if (!isTrustedDownloadUrl(request.url.toString())) {
                    throw IOException("Blocked untrusted APK download host")
                }
                val safeRequest = if (
                    request.header("Authorization") != null &&
                    !request.url.host.equals(GITHUB_API_HOST, ignoreCase = true)
                ) {
                    request.newBuilder().removeHeader("Authorization").build()
                } else {
                    request
                }
                chain.proceed(safeRequest)
            }
            .build()
    }

    suspend fun fetchLatestRelease(
        channel: UpdateChannel = UpdateChannel.STABLE,
        supportedAbis: List<String> = emptyList(),
    ): Result<RemoteRelease?> = checkLatestRelease(channel = channel, supportedAbis = supportedAbis).map { it.release }

    suspend fun checkLatestRelease(
        channel: UpdateChannel = UpdateChannel.STABLE,
        supportedAbis: List<String> = emptyList(),
        etag: String? = null,
        cachedBody: String? = null,
    ): Result<ReleaseCheckResult> {
        val url = when (channel) {
            UpdateChannel.STABLE -> latestReleaseApiUrl
            UpdateChannel.NIGHTLY -> nightlyReleaseApiUrl
            UpdateChannel.PREVIEW -> "$releasesApiUrl?per_page=$DEFAULT_RELEASES_PER_PAGE"
        }
        return withContext(Dispatchers.IO) {
            try {
                apiClient.newCall(buildGitHubApiRequest(url, etag)).execute().use { response ->
                    Result.success(parseReleaseCheckResponse(channel, response, etag, cachedBody, supportedAbis))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun parseReleaseCheckResponse(
        channel: UpdateChannel,
        response: okhttp3.Response,
        etag: String?,
        cachedBody: String?,
        supportedAbis: List<String>,
    ): ReleaseCheckResult {
        if (response.code == HTTP_NOT_MODIFIED) {
            if (cachedBody.isNullOrBlank()) throw IOException("ETag matched without cached release body")
            return ReleaseCheckResult(
                release = parseCachedBody(channel, cachedBody, supportedAbis),
                etag = response.header("ETag") ?: etag,
                rawBody = cachedBody,
            )
        }
        // GitHub returns 404 when no matching published release exists yet.
        if (response.code == HTTP_NOT_FOUND) {
            return ReleaseCheckResult(
                release = null,
                etag = response.header("ETag"),
                rawBody = if (channel == UpdateChannel.PREVIEW) "[]" else null,
            )
        }
        if (!response.isSuccessful) {
            throw response.toReleaseHttpException()
        }

        val body = response.body.string()
        return ReleaseCheckResult(
            release = parseRawBody(channel, body, supportedAbis),
            etag = response.header("ETag"),
            rawBody = body.takeIf { it.isNotBlank() },
        )
    }

    private fun okhttp3.Response.toReleaseHttpException(): Exception {
        if (code == HTTP_FORBIDDEN || code == HTTP_TOO_MANY_REQUESTS) {
            val remaining = header("X-RateLimit-Remaining")?.toLongOrNull()
            val resetMs = header("X-RateLimit-Reset")?.toLongOrNull()?.let { it * 1_000L }
            val retryAfterMs = header("Retry-After")?.trim()?.toLongOrNull()?.let { it * 1_000L }
            if (code == HTTP_TOO_MANY_REQUESTS || remaining == 0L || retryAfterMs != null) {
                return UpdateRateLimitException(retryAfterMs = retryAfterMs, resetAtMs = resetMs)
            }
        }
        return IllegalStateException("HTTP $code")
    }

    private fun parseCachedBody(
        channel: UpdateChannel,
        body: String,
        supportedAbis: List<String>,
    ): RemoteRelease? = runCatching { parseRawBody(channel, body, supportedAbis) }.getOrNull()

    private fun parseRawBody(
        channel: UpdateChannel,
        body: String,
        supportedAbis: List<String>,
    ): RemoteRelease? {
        if (body.isBlank()) return null
        return if (channel == UpdateChannel.PREVIEW) {
            selectLatestPreviewRelease(parseReleaseArray(JSONArray(body), supportedAbis))
        } else {
            parseRelease(JSONObject(body), supportedAbis, fallbackReleasesHtmlUrl)
        }
    }

    private fun parseReleaseArray(array: JSONArray, supportedAbis: List<String>): List<RemoteRelease> =
        buildList(array.length()) {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index)
                if (item != null && !item.optBoolean("draft", false)) {
                    parseRelease(item, supportedAbis, fallbackReleasesHtmlUrl)?.let(::add)
                }
            }
        }

    suspend fun fetchReleases(
        perPage: Int = DEFAULT_RELEASES_PER_PAGE,
        supportedAbis: List<String> = emptyList(),
    ): Result<List<RemoteRelease>> = withContext(Dispatchers.IO) {
        try {
            val clampedPerPage = perPage.coerceIn(1, MAX_RELEASES_PER_PAGE)
            val request = buildGitHubApiRequest("$releasesApiUrl?per_page=$clampedPerPage")

            apiClient.newCall(request).execute().use { response ->
                if (response.code == HTTP_NOT_FOUND) {
                    return@withContext Result.success(emptyList())
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val body = response.body?.string() ?: return@withContext Result.success(emptyList())
                Result.success(parseReleaseArray(JSONArray(body), supportedAbis))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildGitHubApiRequest(url: String, etag: String? = null): Request = Request.Builder()
        .url(url)
        .header("Accept", GITHUB_ACCEPT_HEADER)
        .header("User-Agent", GITHUB_USER_AGENT)
        .apply {
            if (!etag.isNullOrBlank()) {
                header("If-None-Match", etag)
            }
            if (normalizedToken.isNotEmpty()) {
                header("Authorization", "Bearer $normalizedToken")
            }
        }
        .build()

    suspend fun downloadApk(
        asset: ReleaseApkAsset,
        updatesDir: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        val useAuthenticatedAssetApi = normalizedToken.isNotEmpty() && !asset.apiUrl.isNullOrBlank()
        val targetUrl = if (useAuthenticatedAssetApi) requireNotNull(asset.apiUrl) else asset.downloadUrl
        if (!isTrustedDownloadUrl(targetUrl)) {
            return@withContext Result.failure(IOException("Untrusted APK download URL"))
        }
        val expectedSha256 = asset.sha256?.trim()?.takeIf { HEX_SHA256_REGEX.matches(it) }
            ?: return@withContext Result.failure(IOException("Missing or invalid APK SHA-256 checksum"))
        if (asset.sizeBytes > MAX_APK_DOWNLOAD_BYTES) {
            return@withContext Result.failure(IOException("APK exceeds maximum allowed size"))
        }

        val safeName = sanitizeApkFileName(asset.name)
        val targetFile = File(updatesDir, safeName)
        val partFile = File(updatesDir, "$safeName.part")

        try {
            if (!updatesDir.exists() && !updatesDir.mkdirs()) {
                return@withContext Result.failure(IOException("Failed to create updates directory"))
            }
            cleanupStaleUpdateFiles(updatesDir, keepNames = setOf(partFile.name))

            val request = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", GITHUB_USER_AGENT)
                .apply {
                    if (useAuthenticatedAssetApi) {
                        header("Accept", GITHUB_ASSET_BINARY_ACCEPT_HEADER)
                        header("Authorization", "Bearer $normalizedToken")
                    }
                }
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val responseBody = response.body
                    ?: return@withContext Result.failure(IOException("Empty APK response body"))
                val reportedLength = responseBody.contentLength()
                if (reportedLength > MAX_APK_DOWNLOAD_BYTES) {
                    return@withContext Result.failure(IOException("APK exceeds maximum allowed size"))
                }
                val totalBytes = reportedLength
                    .takeIf { it > 0L }
                    ?: asset.sizeBytes.coerceAtLeast(0L)
                val actualSha256 = streamToPartFile(
                    input = responseBody.byteStream(),
                    partFile = partFile,
                    totalBytes = totalBytes,
                    onProgress = onProgress,
                )
                finalizeDownloadedApk(
                    partFile = partFile,
                    targetFile = targetFile,
                    expectedSha256 = expectedSha256,
                    actualSha256 = actualSha256,
                )
            }
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        }
    }

    private suspend fun streamToPartFile(
        input: java.io.InputStream,
        partFile: File,
        totalBytes: Long,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var downloadedBytes = 0L
        var lastReportedBytes = 0L
        onProgress(0L, totalBytes)

        input.use { source ->
            partFile.outputStream().buffered().use { output ->
                val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    downloadedBytes += read
                    if (downloadedBytes > MAX_APK_DOWNLOAD_BYTES) {
                        throw IOException("Downloaded APK exceeds maximum allowed size")
                    }
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    if (downloadedBytes - lastReportedBytes >= PROGRESS_REPORT_STEP_BYTES) {
                        lastReportedBytes = downloadedBytes
                        onProgress(downloadedBytes, totalBytes)
                    }
                }
                output.flush()
            }
        }
        onProgress(downloadedBytes, totalBytes)
        return digest.digest().toLowerHex()
    }

    private fun finalizeDownloadedApk(
        partFile: File,
        targetFile: File,
        expectedSha256: String,
        actualSha256: String,
    ): Result<File> {
        if (!expectedSha256.equals(actualSha256, ignoreCase = true)) {
            partFile.delete()
            return Result.failure(IOException("Downloaded APK checksum mismatch"))
        }
        if (targetFile.exists() && !targetFile.delete()) {
            partFile.delete()
            return Result.failure(IOException("Failed to replace existing APK"))
        }
        if (!partFile.renameTo(targetFile)) {
            partFile.delete()
            return Result.failure(IOException("Failed to finalize downloaded APK"))
        }
        return Result.success(targetFile)
    }

    private fun cleanupStaleUpdateFiles(updatesDir: File, keepNames: Set<String>) {
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in keepNames) {
                file.delete()
            }
        }
    }

    companion object {
        const val GITHUB_REPO = "https://github.com/sayakaho/Aperire"
        const val GITHUB_RELEASES = "$GITHUB_REPO/releases"
        const val GITHUB_NIGHTLY_RELEASE = "$GITHUB_RELEASES/tag/nightly"
        const val GITHUB_ISSUES = "$GITHUB_REPO/issues"
        const val GITHUB_NEW_ISSUE = "$GITHUB_ISSUES/new"
        const val GITHUB_ISSUE_TEMPLATE_CHOOSER = "$GITHUB_NEW_ISSUE/choose"
        const val GITHUB_NEW_BUG_REPORT_ISSUE = "$GITHUB_NEW_ISSUE?template=bug_report.yml"
        const val GITHUB_LICENSE = "$GITHUB_REPO/blob/main/LICENSE"
        const val GITHUB_PRIVACY_POLICY = "$GITHUB_REPO/blob/main/PRIVACY.md"
        const val GITHUB_THIRD_PARTY_NOTICES = "$GITHUB_REPO/blob/main/THIRD_PARTY_NOTICES.md"
        const val CONTACT_EMAIL = "contact@dollchestra.com"

        private const val DEFAULT_GITHUB_REPO = "sayakaho/Aperire"
        private const val NIGHTLY_RELEASE_TAG = "nightly"
        private const val GITHUB_API_HOST = "api.github.com"
        private const val GITHUB_ACCEPT_HEADER = "application/vnd.github+json"
        private const val GITHUB_ASSET_BINARY_ACCEPT_HEADER = "application/octet-stream"
        private const val GITHUB_USER_AGENT = "Aperire-Android-App"
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_NOT_MODIFIED = 304
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val API_TIMEOUT_SECONDS = 8L
        private const val DOWNLOAD_CONNECT_TIMEOUT_SECONDS = 12L
        private const val DOWNLOAD_READ_TIMEOUT_SECONDS = 30L
        private const val DEFAULT_RELEASES_PER_PAGE = 20
        private const val MAX_RELEASES_PER_PAGE = 50
        private const val DOWNLOAD_BUFFER_SIZE = 8 * 1024
        private const val PROGRESS_REPORT_STEP_BYTES = 64 * 1024L
        private const val MAX_APK_DOWNLOAD_BYTES = 256L * 1024L * 1024L
        private const val SHA256_PREFIX = "sha256:"
        private val HEX_SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")
        // Matches machine-readable nightly metadata emitted by .github/workflows/nightly.yml
        private val NIGHTLY_META_REGEX = Regex(
            """<!--\s*aperire-nightly-meta:\s*versionName=([^\s]+)\s+versionCode=(\d+)\s*-->"""
        )
        private val TRUSTED_DOWNLOAD_HOST_SUFFIXES = listOf(
            "github.com",
            "githubusercontent.com",
            "aperire.dollchestra.com",
        )
        private val KNOWN_ABI_MARKERS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        internal fun isTrustedDownloadUrl(rawUrl: String): Boolean {
            val parsed = rawUrl.toHttpUrlOrNull() ?: return false
            if (!parsed.isHttps) return false
            val host = parsed.host.lowercase(Locale.ROOT)
            return TRUSTED_DOWNLOAD_HOST_SUFFIXES.any { suffix ->
                host == suffix || host.endsWith(".$suffix")
            }
        }

        fun verifyDownloadedApk(context: Context, apkFile: File): Result<Unit> {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: return Result.failure(IOException("Failed to inspect downloaded APK"))
            if (archiveInfo.packageName != context.packageName) {
                return Result.failure(SecurityException("APK package name mismatch"))
            }
            @Suppress("DEPRECATION")
            val installedInfo = runCatching {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }.getOrElse { return Result.failure(it) }
            if (archiveInfo.longVersionCode <= installedInfo.longVersionCode) {
                return Result.failure(SecurityException("APK version downgrade blocked"))
            }
            val installedDigests = extractSigningCertDigests(installedInfo)
            val archiveDigests = extractSigningCertDigests(archiveInfo)
            if (installedDigests.isEmpty() || archiveDigests.isEmpty() || archiveDigests.none { it in installedDigests }) {
                return Result.failure(SecurityException("APK signing certificate mismatch"))
            }
            return Result.success(Unit)
        }

        private fun extractSigningCertDigests(info: android.content.pm.PackageInfo): Set<String> {
            val signingInfo = info.signingInfo ?: return emptySet()
            val signers = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            } ?: return emptySet()
            val sha256 = MessageDigest.getInstance("SHA-256")
            return signers.mapTo(HashSet(signers.size)) { sig ->
                sha256.digest(sig.toByteArray()).toLowerHex()
            }
        }

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(API_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        internal fun parseRelease(
            json: JSONObject,
            supportedAbis: List<String> = emptyList(),
            fallbackHtmlUrl: String = GITHUB_RELEASES,
        ): RemoteRelease? {
            val tagName = json.optString("tag_name").trim()
            if (tagName.isEmpty()) return null
            val releaseName = json.optString("name").trim().ifEmpty { tagName }
            val htmlUrl = json.optString("html_url").trim().ifEmpty { fallbackHtmlUrl }
            val body = json.optString("body").trim()
            val publishedAt = json.optString("published_at").trim()
            val isPrerelease = json.optBoolean("prerelease", false)
            val assets = parseApkAssets(json.optJSONArray("assets"))
            val nightlyMeta = NIGHTLY_META_REGEX.find(body)
            val metaVersionName = nightlyMeta?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
            val metaVersionCode = nightlyMeta?.groupValues?.getOrNull(2)?.toLongOrNull()

            return RemoteRelease(
                tagName = tagName,
                name = releaseName,
                body = body,
                publishedAt = publishedAt,
                htmlUrl = htmlUrl,
                isPrerelease = isPrerelease,
                apkAsset = selectBestApkAsset(assets, supportedAbis),
                versionName = metaVersionName,
                versionCode = metaVersionCode,
            )
        }

        internal fun selectLatestPreviewRelease(releases: List<RemoteRelease>): RemoteRelease? {
            return releases
                .filterNot { VersionMath.isNightlyTag(it.tagName) }
                .maxWithOrNull { left, right -> VersionMath.compareVersions(left.tagName, right.tagName) }
        }

        internal fun selectBestApkAsset(
            assets: List<ReleaseApkAsset>,
            supportedAbis: List<String>,
        ): ReleaseApkAsset? {
            if (assets.isEmpty()) return null
            val normalizedAbis = supportedAbis.map { it.lowercase(Locale.ROOT) }
            for (abi in normalizedAbis) {
                assets.firstOrNull { it.name.lowercase(Locale.ROOT).contains(abi) }?.let { return it }
            }
            assets.firstOrNull { asset ->
                val lower = asset.name.lowercase(Locale.ROOT)
                lower.contains("universal") || KNOWN_ABI_MARKERS.none { lower.contains(it) }
            }?.let { return it }
            return assets.first()
        }

        internal fun sanitizeApkFileName(rawName: String): String {
            val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "aperire-update.apk" }
            return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
        }

        private fun parseApkAssets(assetsArray: JSONArray?): List<ReleaseApkAsset> {
            if (assetsArray == null) return emptyList()
            return buildList(assetsArray.length()) {
                for (index in 0 until assetsArray.length()) {
                    parseSingleApkAsset(assetsArray.optJSONObject(index))?.let(::add)
                }
            }
        }

        private fun parseSingleApkAsset(assetObj: JSONObject?): ReleaseApkAsset? {
            if (assetObj == null) return null
            val name = assetObj.optString("name").trim()
            val downloadUrl = assetObj.optString("browser_download_url").trim()
            val apiUrl = assetObj.optString("url").trim().takeIf { it.isNotEmpty() }
            if (!name.endsWith(".apk", ignoreCase = true) || downloadUrl.isEmpty()) return null
            val sizeBytes = assetObj.optLong("size", 0L).coerceAtLeast(0L)
            val digest = assetObj.optString("digest").trim()
                .takeIf { it.startsWith(SHA256_PREFIX, ignoreCase = true) }
                ?.substring(SHA256_PREFIX.length)
                ?.takeIf { HEX_SHA256_REGEX.matches(it) }
            return ReleaseApkAsset(
                name = name,
                downloadUrl = downloadUrl,
                sizeBytes = sizeBytes,
                sha256 = digest,
                apiUrl = apiUrl,
            )
        }

        private fun ByteArray.toLowerHex(): String = joinToString(separator = "") { byte ->
            "%02x".format(Locale.US, byte.toInt() and 0xFF)
        }
    }
}
