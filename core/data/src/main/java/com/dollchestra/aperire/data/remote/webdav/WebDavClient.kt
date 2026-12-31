package com.dollchestra.aperire.data.remote.webdav

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.URLDecoder
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.xml.parsers.DocumentBuilderFactory

/**
 * WebDAV 协议轻量网络通信客户端。
 */
class WebDavClient(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val IO_TIMEOUT_SECONDS = 30L
        private const val UPLOAD_WRITE_TIMEOUT_SECONDS = 120L
        private const val MAX_DIRECTORY_ENSURE_ATTEMPTS = 2
        private const val MAX_UPLOAD_ATTEMPTS = 2
        private const val HTTP_CREATED = 201
        private const val HTTP_NO_CONTENT = 204
        private const val HTTP_PARTIAL_CONTENT = 206
        private const val HTTP_MULTI_STATUS = 207
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_METHOD_NOT_ALLOWED = 405
        private const val HTTP_CONFLICT = 409
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private const val STREAM_BUFFER_SIZE = 32 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private val HREF_REGEX = Regex("""<(?:\w+:)?href[^>]*>(.*?)</(?:\w+:)?href>""", RegexOption.IGNORE_CASE)
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val XmlMediaType = "application/xml; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()
        private val EmptyRequestBody = ByteArray(0).toRequestBody(null, 0, 0)
        private const val PROPFIND_LIST_BODY = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:">
  <d:prop>
    <d:displayname/>
    <d:resourcetype/>
    <d:getcontentlength/>
    <d:getlastmodified/>
  </d:prop>
</d:propfind>"""

        fun defaultOkHttpClient(baseClient: OkHttpClient? = null): OkHttpClient =
            (baseClient?.newBuilder() ?: OkHttpClient.Builder())
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(false)
                .build()
    }

    private val verifiedDirectoryUrls = ConcurrentHashMap.newKeySet<String>()

    /**
     * 测试 WebDAV 服务器连接连通性与账号凭证有效性。
     */
    suspend fun testConnection(config: WebDavConfig): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        try {
            val credential = buildBasicAuthHeader(config)
            val request = Request.Builder()
                .url(config.normalizedBaseUrl)
                .header("Authorization", credential)
                .header("Depth", "0")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful || response.code == HTTP_MULTI_STATUS) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 确保远端指定目录存在，支持多级目录逐级创建并缓存已验证路径。
     */
    suspend fun ensureDirectory(config: WebDavConfig, dirPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val segments = dirPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return@withContext Result.success(Unit)

        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val credential = buildBasicAuthHeader(config)

        try {
            for (attempt in 0 until MAX_DIRECTORY_ENSURE_ATTEMPTS) {
                var accumulatedPath = ""
                var usedCachedSegment = false
                var retryAfterInvalidation = false

                for (segment in segments) {
                    accumulatedPath = if (accumulatedPath.isEmpty()) segment else "$accumulatedPath/$segment"
                    val currentUrl = buildEncodedUrl(
                        normalizedBaseUrl = config.normalizedBaseUrl,
                        pathFromBase = accumulatedPath,
                        trailingSlash = true
                    )?.toString() ?: return@withContext Result.failure(RemoteBodyException("Invalid WebDAV server URL"))
                    if (verifiedDirectoryUrls.contains(currentUrl)) {
                        usedCachedSegment = true
                        continue
                    }

                    val checkRequest = Request.Builder()
                        .url(currentUrl)
                        .header("Authorization", credential)
                        .header("Depth", "0")
                        .method("PROPFIND", EmptyRequestBody)
                        .build()

                    val exists = okHttpClient.newCall(checkRequest).execute().use { response ->
                        when {
                            response.isSuccessful || response.code == HTTP_MULTI_STATUS -> true
                            response.code == HTTP_UNAUTHORIZED || response.code == HTTP_FORBIDDEN -> {
                                return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                            }
                            else -> false
                        }
                    }

                    if (!exists) {
                        val mkcolRequest = Request.Builder()
                            .url(currentUrl)
                            .header("Authorization", credential)
                            .method("MKCOL", null)
                            .build()

                        val mkcolFailure = okHttpClient.newCall(mkcolRequest).execute().use { response ->
                            when {
                                response.isSuccessful ||
                                    response.code == HTTP_CREATED ||
                                    response.code == HTTP_METHOD_NOT_ALLOWED -> null
                                (response.code == HTTP_NOT_FOUND || response.code == HTTP_CONFLICT) &&
                                    usedCachedSegment &&
                                    attempt == 0 -> {
                                    invalidateDirectoryCache(
                                        directoryUrl = currentUrl,
                                        includeAncestors = true,
                                        includeDescendants = true
                                    )
                                    retryAfterInvalidation = true
                                    null
                                }
                                else -> Result.failure<Unit>(RemoteSyncException.fromHttpCode(response.code, response.message))
                            }
                        }
                        if (mkcolFailure != null) return@withContext mkcolFailure
                        if (retryAfterInvalidation) break
                    }

                    verifiedDirectoryUrls.add(currentUrl)
                }

                if (!retryAfterInvalidation) {
                    return@withContext Result.success(Unit)
                }
            }
            Result.failure(RemoteSyncException.fromHttpCode(HTTP_CONFLICT, "Failed to create directory: $dirPath"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 上传纯文本/JSON 内容到指定远端相对路径。
     */
    suspend fun uploadText(
        config: WebDavConfig,
        relativePath: String,
        content: String
    ): Result<Unit> = executePutWithDirectoryRetry(config, relativePath) {
        content.toByteArray(Charsets.UTF_8).toRequestBody(JsonMediaType)
    }

    /**
     * 从指定远端相对路径下载文本/JSON 内容。
     */
    suspend fun downloadText(
        config: WebDavConfig,
        relativePath: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> Result.success(response.body?.string())
                    response.code == HTTP_NOT_FOUND -> {
                        resolveParentDirUrl(config, fullPath)?.let { parentDirUrl ->
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                        }
                        Result.success(null)
                    }
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 删除指定远端相对路径的文件。
     */
    suspend fun deleteFile(
        config: WebDavConfig,
        relativePath: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .delete()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful || response.code == HTTP_NO_CONTENT -> {
                        invalidateDirectoryCache(
                            directoryUrl = targetUrl,
                            includeAncestors = false,
                            includeDescendants = true
                        )
                        Result.success(Unit)
                    }
                    response.code == HTTP_NOT_FOUND -> {
                        invalidateDirectoryCache(
                            directoryUrl = targetUrl,
                            includeAncestors = false,
                            includeDescendants = true
                        )
                        resolveParentDirUrl(config, fullPath)?.let { parentDirUrl ->
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                        }
                        Result.success(Unit)
                    }
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 列出指定远端目录下的直接子项文件名列表（Depth: 1）。
     */
    suspend fun listFiles(
        config: WebDavConfig,
        relativeDirPath: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullRelativePath = resolveFullRelativePath(config, relativeDirPath).trimEnd('/')
        val fullPath = if (fullRelativePath.isEmpty()) "" else "$fullRelativePath/"
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .header("Depth", "1")
                .method("PROPFIND", EmptyRequestBody)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.code == HTTP_NOT_FOUND) {
                    invalidateDirectoryCache(
                        directoryUrl = targetUrl,
                        includeAncestors = true,
                        includeDescendants = true
                    )
                    return@withContext Result.success(emptyList())
                }
                if (!response.isSuccessful && response.code != HTTP_MULTI_STATUS) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }

                val xmlBody = response.body?.string().orEmpty()
                val hrefs = HREF_REGEX.findAll(xmlBody).map { it.groupValues[1].trim() }.toList()

                val decodedHrefs = hrefs.map {
                    runCatching {
                        URLDecoder.decode(it.replace("+", "%2B"), Charsets.UTF_8.name())
                    }.getOrDefault(it)
                }

                val targetPath = targetUrl.substringAfter("://").substringAfter('/', "").trimEnd('/')
                val resultFiles = decodedHrefs
                    .map { it.trimEnd('/') }
                    .filter { href ->
                        val cleanHref = href.substringAfter("://").substringAfter('/', "").trimEnd('/')
                        cleanHref.isNotEmpty() && !cleanHref.equals(targetPath, ignoreCase = true)
                    }
                    .map { it.substringAfterLast('/') }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .toList()

                Result.success(resultFiles)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 流式上传二进制文件到远端相对路径。
     */
    suspend fun uploadBinary(
        config: WebDavConfig,
        relativePath: String,
        contentLength: Long = -1L,
        inputStreamProvider: () -> InputStream
    ): Result<Unit> = executePutWithDirectoryRetry(config, relativePath) {
        object : RequestBody() {
            override fun contentType(): MediaType = BinaryMediaType
            override fun contentLength(): Long = contentLength
            override fun writeTo(sink: BufferedSink) {
                inputStreamProvider().source().use { source ->
                    sink.writeAll(source)
                }
            }
        }
    }

    /**
     * 流式下载远端二进制文件到本地目标文件，写入中断或失败时清理残留残缺文件。
     */
    suspend fun downloadBinary(
        config: WebDavConfig,
        relativePath: String,
        targetFile: File
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val body = response.body ?: return@withContext Result.failure(RemoteBodyException("Empty response body"))
                        targetFile.parentFile?.mkdirs()
                        try {
                            body.byteStream().use { input ->
                                FileOutputStream(targetFile).use { output ->
                                    input.copyTo(output)
                                }
                            }
                        } catch (e: Throwable) {
                            targetFile.delete()
                            throw e
                        }
                        Result.success(true)
                    }
                    response.code == HTTP_NOT_FOUND -> {
                        resolveParentDirUrl(config, fullPath)?.let { parentDirUrl ->
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                        }
                        Result.success(false)
                    }
                    else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private suspend fun executePutWithDirectoryRetry(
        config: WebDavConfig,
        relativePath: String,
        bodyProvider: () -> RequestBody
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val fullPath = resolveFullRelativePath(config, relativePath)
        val parentDirPath = fullPath.substringBeforeLast('/', "")
        val parentDirUrl = resolveParentDirUrl(config, fullPath)
        val targetUrl = "${config.normalizedBaseUrl}$fullPath"
        val credential = buildBasicAuthHeader(config)

        try {
            for (attempt in 0 until MAX_UPLOAD_ATTEMPTS) {
                if (parentDirPath.isNotEmpty()) {
                    val ensureResult = ensureDirectory(config, parentDirPath)
                    if (ensureResult.isFailure) return@withContext ensureResult
                }

                val request = Request.Builder()
                    .url(targetUrl)
                    .header("Authorization", credential)
                    .put(bodyProvider())
                    .build()

                val retryNeeded = okHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful ||
                            response.code == HTTP_CREATED ||
                            response.code == HTTP_NO_CONTENT -> {
                            return@withContext Result.success(Unit)
                        }
                        (response.code == HTTP_NOT_FOUND || response.code == HTTP_CONFLICT) &&
                            attempt == 0 &&
                            parentDirUrl != null -> {
                            invalidateDirectoryCache(
                                directoryUrl = parentDirUrl,
                                includeAncestors = true,
                                includeDescendants = true
                            )
                            true
                        }
                        else -> {
                            return@withContext Result.failure(
                                RemoteSyncException.fromHttpCode(response.code, response.message)
                            )
                        }
                    }
                }
                if (!retryNeeded) break
            }
            Result.failure(RemoteSyncException.fromHttpCode(HTTP_CONFLICT, "Upload failed after directory refresh"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun invalidateDirectoryCache(
        directoryUrl: String,
        includeAncestors: Boolean,
        includeDescendants: Boolean
    ) {
        val normalizedDirUrl = if (directoryUrl.endsWith("/")) directoryUrl else "$directoryUrl/"
        verifiedDirectoryUrls.removeIf { cached ->
            cached == normalizedDirUrl ||
                (includeDescendants && cached.startsWith(normalizedDirUrl)) ||
                (includeAncestors && normalizedDirUrl.startsWith(cached))
        }
    }

    private fun resolveParentDirUrl(config: WebDavConfig, fullPath: String): String? {
        val parentDirPath = fullPath.substringBeforeLast('/', "").trim('/')
        if (parentDirPath.isEmpty()) return null
        return "${config.normalizedBaseUrl}$parentDirPath/"
    }

    private fun resolveFullRelativePath(config: WebDavConfig, relativePath: String): String {
        val cleanRoot = config.normalizedRootDir.trimStart('/')
        val cleanRelPath = relativePath.trim().trimStart('/')
        return when {
            cleanRoot.isEmpty() -> cleanRelPath
            cleanRelPath.isEmpty() -> cleanRoot
            else -> "$cleanRoot/$cleanRelPath"
        }
    }

    private fun buildBasicAuthHeader(config: WebDavConfig): String =
        Credentials.basic(config.username.trim(), config.password)

    /**
     * 基于服务器根路径（不拼接同步专用 `rootDirectory`）列出用户自管目录的直接子项元数据。
     */
    suspend fun listDirectoryEntries(
        config: WebDavConfig,
        pathFromBase: String = ""
    ): Result<List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }

        val targetUrl = buildEncodedUrl(config.normalizedBaseUrl, pathFromBase, trailingSlash = true)
            ?: return@withContext Result.failure(RemoteBodyException("Invalid WebDAV server URL"))
        val baseUrl = runCatching { config.normalizedBaseUrl.toHttpUrl() }.getOrNull()
            ?: return@withContext Result.failure(RemoteBodyException("Invalid WebDAV server URL"))
        val credential = buildBasicAuthHeader(config)

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .header("Depth", "1")
                .method("PROPFIND", PROPFIND_LIST_BODY.toRequestBody(XmlMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.code == HTTP_NOT_FOUND) {
                    return@withContext Result.success(emptyList())
                }
                if (!response.isSuccessful && response.code != HTTP_MULTI_STATUS) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val xmlBody = response.body?.string().orEmpty()
                val entries = parseWebDavPropfindXml(
                    xmlBody = xmlBody,
                    baseUrlEncodedPath = baseUrl.encodedPath,
                    requestedPathFromBase = pathFromBase
                )
                Result.success(entries)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 基于服务器根路径流式下载指定远端文件，支持断点续传（HTTP Range）与字节进度回调。
     */
    suspend fun downloadAbsoluteFileWithProgress(
        config: WebDavConfig,
        pathFromBase: String,
        targetFile: File,
        resumeFromExisting: Boolean = false,
        deletePartialOnCancel: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }
        val targetUrl = buildEncodedUrl(config.normalizedBaseUrl, pathFromBase, trailingSlash = false)
            ?: return@withContext Result.failure(RemoteBodyException("Invalid WebDAV file URL"))
        val credential = buildBasicAuthHeader(config)
        val existingBytes = if (resumeFromExisting && targetFile.isFile) targetFile.length() else 0L

        val requestBuilder = Request.Builder()
            .url(targetUrl)
            .header("Authorization", credential)
            .get()
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = okHttpClient.newCall(requestBuilder.build())
        try {
            call.execute().use { response ->
                if (response.code == HTTP_RANGE_NOT_SATISFIABLE && existingBytes > 0L) {
                    targetFile.delete()
                    return@withContext downloadAbsoluteFileWithProgress(
                        config = config,
                        pathFromBase = pathFromBase,
                        targetFile = targetFile,
                        resumeFromExisting = false,
                        deletePartialOnCancel = deletePartialOnCancel,
                        onProgress = onProgress
                    )
                }
                if (!response.isSuccessful && response.code != HTTP_PARTIAL_CONTENT) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val body = response.body ?: return@withContext Result.failure(RemoteBodyException("Empty response body"))
                val isAppending = response.code == HTTP_PARTIAL_CONTENT && existingBytes > 0L
                val startOffset = if (isAppending) existingBytes else 0L
                val contentLength = body.contentLength()
                val totalBytes = if (contentLength > 0L) startOffset + contentLength else -1L

                targetFile.parentFile?.mkdirs()
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                var downloaded = startOffset
                var lastEmitTime = 0L

                try {
                    body.byteStream().use { input ->
                        FileOutputStream(targetFile, isAppending).use { output ->
                            onProgress(downloaded, totalBytes)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastEmitTime = now
                                    onProgress(downloaded, totalBytes)
                                }
                            }
                            output.flush()
                        }
                    }
                    onProgress(downloaded, totalBytes)
                    Result.success(Unit)
                } catch (ce: CancellationException) {
                    call.cancel()
                    if (deletePartialOnCancel) targetFile.delete()
                    throw ce
                } catch (t: Throwable) {
                    targetFile.delete()
                    throw t
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (e: Exception) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 基于服务器根路径（不拼接同步专用 `rootDirectory`）流式上传文件至用户选定目录，支持实时字节进度与协程取消打断。
     */
    suspend fun uploadAbsoluteFileWithProgress(
        config: WebDavConfig,
        pathFromBase: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        }
        val normalizedPath = pathFromBase.trim().trimStart('/')
        if (normalizedPath.isEmpty()) {
            return@withContext Result.failure(RemoteBodyException("Invalid WebDAV target file path"))
        }
        val targetUrl = buildEncodedUrl(config.normalizedBaseUrl, normalizedPath, trailingSlash = false)
            ?: return@withContext Result.failure(RemoteBodyException("Invalid WebDAV file URL"))
        val credential = buildBasicAuthHeader(config)
        val parentDirPath = normalizedPath.substringBeforeLast('/', "")
        val uploadClient = okHttpClient.newBuilder()
            .writeTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        val job = currentCoroutineContext()[Job]
        val activeCall = AtomicReference<Call?>(null)
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                activeCall.get()?.cancel()
            }
        }

        try {
            if (parentDirPath.isNotEmpty()) {
                val ensureResult = ensureDirectory(config, parentDirPath)
                if (ensureResult.isFailure) return@withContext ensureResult
            }

            onProgress(0L, contentLength)
            val streamBody = object : RequestBody() {
                override fun contentType(): MediaType = BinaryMediaType
                override fun contentLength(): Long = if (contentLength >= 0L) contentLength else -1L
                override fun writeTo(sink: BufferedSink) {
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    var uploaded = 0L
                    var lastEmit = 0L
                    inputStreamProvider().use { input ->
                        while (true) {
                            if (job?.isActive == false) throw CancellationException("Upload cancelled")
                            val read = input.read(buffer)
                            if (read == -1) break
                            sink.write(buffer, 0, read)
                            uploaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= PROGRESS_EMIT_INTERVAL_MS) {
                                lastEmit = now
                                onProgress(uploaded, contentLength)
                            }
                        }
                        sink.flush()
                    }
                    onProgress(uploaded, if (contentLength > 0L) contentLength else uploaded)
                }
            }

            val request = Request.Builder()
                .url(targetUrl)
                .header("Authorization", credential)
                .put(streamBody)
                .build()

            val call = uploadClient.newCall(request)
            activeCall.set(call)
            call.execute().use { response ->
                if (response.isSuccessful ||
                    response.code == HTTP_CREATED ||
                    response.code == HTTP_NO_CONTENT
                ) {
                    if (contentLength > 0L) {
                        onProgress(contentLength, contentLength)
                    }
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (ce: CancellationException) {
            activeCall.get()?.cancel()
            throw ce
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun buildEncodedUrl(
        normalizedBaseUrl: String,
        pathFromBase: String,
        trailingSlash: Boolean
    ): HttpUrl? {
        val base = runCatching { normalizedBaseUrl.toHttpUrl() }.getOrNull() ?: return null
        val builder = base.newBuilder()
        val segments = pathFromBase.split('/').filter { it.isNotEmpty() }
        for (segment in segments) {
            builder.addPathSegment(segment)
        }
        if (trailingSlash && segments.isNotEmpty()) {
            builder.addPathSegment("")
        }
        return builder.build()
    }
}

internal fun parseWebDavPropfindXml(
    xmlBody: String,
    baseUrlEncodedPath: String,
    requestedPathFromBase: String
): List<RemoteFileEntry> {
    if (xmlBody.isBlank()) return emptyList()

    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        trySetXmlFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        trySetXmlFeature("http://xml.org/sax/features/external-general-entities", false)
        trySetXmlFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val document = runCatching {
        factory.newDocumentBuilder().parse(InputSource(StringReader(xmlBody)))
    }.getOrNull() ?: return emptyList()

    val decodedBasePath = decodeWebDavPath(baseUrlEncodedPath).trimEnd('/')
    val normalizedRequested = requestedPathFromBase.trim().trim('/')
    val requestedFullPath = when {
        decodedBasePath.isEmpty() && normalizedRequested.isEmpty() -> ""
        decodedBasePath.isEmpty() -> "/$normalizedRequested"
        normalizedRequested.isEmpty() -> decodedBasePath
        else -> "$decodedBasePath/$normalizedRequested"
    }.trimEnd('/')

    val responseNodes = document.getElementsByTagNameNS("*", "response")
    val entries = mutableListOf<RemoteFileEntry>()
    val seenPaths = mutableSetOf<String>()

    for (i in 0 until responseNodes.length) {
        val responseEl = responseNodes.item(i) as? Element ?: continue
        val rawHref = responseEl.firstChildTextByLocalName("href")?.trim().orEmpty()
        if (rawHref.isEmpty()) continue

        val pathOnly = extractUrlPath(rawHref)
        val isTrailingSlash = pathOnly.endsWith("/")
        val decodedHrefPath = decodeWebDavPath(pathOnly).trimEnd('/')

        if (decodedHrefPath.equals(requestedFullPath, ignoreCase = true)) continue

        val relativeToBase = when {
            decodedBasePath.isEmpty() -> decodedHrefPath
            decodedHrefPath.startsWith("$decodedBasePath/", ignoreCase = true) ->
                decodedHrefPath.substring(decodedBasePath.length)
            decodedHrefPath.equals(decodedBasePath, ignoreCase = true) -> continue
            else -> decodedHrefPath
        }.let { if (it.startsWith("/")) it else "/$it" }

        val cleanRel = relativeToBase.trimEnd('/')
        if (cleanRel.isEmpty() || !seenPaths.add(cleanRel)) continue

        val isCollection = responseEl.hasElementByLocalName("collection") || isTrailingSlash
        val size = responseEl.firstChildTextByLocalName("getcontentlength")?.trim()?.toLongOrNull() ?: 0L
        val lastModifiedMillis = responseEl.firstChildTextByLocalName("getlastmodified")
            ?.trim()
            ?.let(::parseHttpDateMillis)
            ?: 0L
        val fallbackName = cleanRel.substringAfterLast('/')
        val displayName = responseEl.firstChildTextByLocalName("displayname")
            ?.trim()
            ?.takeIf { it.isNotEmpty() && '/' !in it }
            ?: fallbackName
        if (displayName.isBlank()) continue

        entries.add(
            RemoteFileEntry(
                idOrPath = cleanRel,
                name = displayName,
                isDirectory = isCollection,
                size = if (isCollection) 0L else size,
                lastModifiedMillis = lastModifiedMillis,
                displayPath = cleanRel
            )
        )
    }

    return entries.sortedWith(
        compareByDescending<RemoteFileEntry> { it.isDirectory }
            .thenBy { it.name.lowercase() }
    )
}

private fun extractUrlPath(rawHref: String): String {
    val afterScheme = if ("://" in rawHref) {
        val rest = rawHref.substringAfter("://")
        val slashIndex = rest.indexOf('/')
        if (slashIndex >= 0) rest.substring(slashIndex) else "/"
    } else {
        rawHref
    }
    return afterScheme.substringBefore('?').substringBefore('#')
}

private fun decodeWebDavPath(path: String): String =
    runCatching { URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8.name()) }.getOrDefault(path)

private fun parseHttpDateMillis(raw: String): Long =
    runCatching { ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        .recoverCatching { Instant.parse(raw).toEpochMilli() }
        .getOrDefault(0L)

private fun DocumentBuilderFactory.trySetXmlFeature(name: String, value: Boolean) {
    try {
        setFeature(name, value)
    } catch (_: Exception) {
    }
}

private fun Element.firstChildTextByLocalName(localName: String): String? {
    val nodes = getElementsByTagNameNS("*", localName)
    for (i in 0 until nodes.length) {
        val text = nodes.item(i)?.textContent
        if (!text.isNullOrBlank()) return text
    }
    return null
}

private fun Element.hasElementByLocalName(localName: String): Boolean =
    getElementsByTagNameNS("*", localName).length > 0
