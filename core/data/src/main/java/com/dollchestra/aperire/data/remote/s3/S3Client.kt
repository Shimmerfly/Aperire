package com.dollchestra.aperire.data.remote.s3

import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.RemoteForbiddenException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNetworkException
import com.dollchestra.aperire.data.remote.RemoteSyncException
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okio.BufferedSink
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * S3 兼容对象存储轻量网络客户端（基于 OkHttp + AWS SigV4，无三方 SDK 依赖）。
 */
class S3Client(
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val IO_TIMEOUT_SECONDS = 30L
        private const val UPLOAD_WRITE_TIMEOUT_SECONDS = 120L
        private const val HTTP_CREATED = 201
        private const val HTTP_NO_CONTENT = 204
        private const val HTTP_PARTIAL_CONTENT = 206
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
        private const val STREAM_BUFFER_SIZE = 32 * 1024
        private const val PROGRESS_EMIT_INTERVAL_MS = 120L
        private const val MAX_LIST_PAGES = 200
        private const val LIST_PAGE_SIZE = "1000"
        private val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        private val BinaryMediaType = "application/octet-stream".toMediaType()

        fun defaultOkHttpClient(baseClient: OkHttpClient? = null): OkHttpClient =
            (baseClient?.newBuilder() ?: OkHttpClient.Builder())
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(IO_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(false)
                .build()
    }

    /**
     * 测试 S3 兼容服务器连通性与访问凭证有效性。
     * 先验证桶根 `ListObjectsV2(max-keys=1)`，若因仅授予子前缀权限返回 403 则回退验证同步前缀。
     */
    suspend fun testConnection(config: S3Config): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }

        val rootResult = executeListProbe(config, prefix = "")
        if (rootResult.isSuccess) return@withContext rootResult

        val rootError = rootResult.exceptionOrNull()
        val syncPrefix = config.normalizedRootPrefix
        if (rootError is RemoteSyncException &&
            syncPrefix.isNotEmpty() &&
            rootError.httpCodeOrNull() == HTTP_FORBIDDEN
        ) {
            return@withContext executeListProbe(config, prefix = "$syncPrefix/")
        }
        rootResult
    }

    suspend fun uploadText(
        config: S3Config,
        relativePath: String,
        content: String
    ): Result<Unit> = executeIo {
        val target = resolveSyncTarget(config, relativePath) ?: return@executeIo invalidConfigResult(config)
        val bytes = content.toByteArray(Charsets.UTF_8)
        val request = S3Signer.buildSignedRequest(
            config = config,
            method = "PUT",
            target = target,
            payloadHash = S3Signer.sha256Hex(bytes),
            body = bytes.toRequestBody(JsonMediaType)
        )
        okHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful || response.code == HTTP_CREATED || response.code == HTTP_NO_CONTENT) {
                Result.success(Unit)
            } else {
                Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
        }
    }

    suspend fun downloadText(
        config: S3Config,
        relativePath: String
    ): Result<String?> = executeIo {
        val target = resolveSyncTarget(config, relativePath) ?: return@executeIo invalidConfigResult(config)
        val request = S3Signer.buildSignedRequest(config = config, method = "GET", target = target)
        okHttpClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> Result.success(response.body?.string())
                response.code == HTTP_NOT_FOUND -> Result.success(null)
                else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
        }
    }

    suspend fun deleteFile(
        config: S3Config,
        relativePath: String
    ): Result<Unit> = executeIo {
        val target = resolveSyncTarget(config, relativePath) ?: return@executeIo invalidConfigResult(config)
        val request = S3Signer.buildSignedRequest(config = config, method = "DELETE", target = target)
        okHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful || response.code == HTTP_NO_CONTENT || response.code == HTTP_NOT_FOUND) {
                Result.success(Unit)
            } else {
                Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
        }
    }

    /**
     * 列出同步根前缀下指定相对目录的直接子文件名列表（用于封面差量同步）。
     */
    suspend fun listFiles(
        config: S3Config,
        relativeDirPath: String
    ): Result<List<String>> = executeIo {
        if (!config.isValid) {
            return@executeIo Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }
        val cleanKey = resolveSyncObjectKey(config, relativeDirPath).trimEnd('/')
        val prefix = if (cleanKey.isEmpty()) "" else "$cleanKey/"

        val names = LinkedHashSet<String>()
        iterateListObjectsV2Pages(config = config, prefix = prefix, delimiter = "/") { page ->
            page.objects
                .filter { obj -> obj.key != prefix && !obj.key.endsWith("/") }
                .map { obj -> obj.key.removePrefix(prefix).substringAfterLast('/') }
                .filter { it.isNotEmpty() }
                .forEach(names::add)
        }.map { names.toList() }
    }

    suspend fun uploadBinary(
        config: S3Config,
        relativePath: String,
        bytes: ByteArray
    ): Result<Unit> = executeIo {
        val target = resolveSyncTarget(config, relativePath) ?: return@executeIo invalidConfigResult(config)
        val request = S3Signer.buildSignedRequest(
            config = config,
            method = "PUT",
            target = target,
            payloadHash = S3Signer.sha256Hex(bytes),
            body = bytes.toRequestBody(BinaryMediaType)
        )
        okHttpClient.newCall(request).execute().use { response ->
            if (response.isSuccessful || response.code == HTTP_CREATED || response.code == HTTP_NO_CONTENT) {
                Result.success(Unit)
            } else {
                Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
        }
    }

    suspend fun downloadBinary(
        config: S3Config,
        relativePath: String,
        targetFile: File
    ): Result<Boolean> = executeIo {
        val target = resolveSyncTarget(config, relativePath) ?: return@executeIo invalidConfigResult(config)
        val request = S3Signer.buildSignedRequest(config = config, method = "GET", target = target)
        okHttpClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val body = response.body
                        ?: return@executeIo Result.failure(RemoteBodyException("Empty response body"))
                    targetFile.parentFile?.mkdirs()
                    try {
                        body.byteStream().use { input ->
                            FileOutputStream(targetFile).use { output -> input.copyTo(output) }
                        }
                    } catch (e: IOException) {
                        targetFile.delete()
                        throw e
                    }
                    Result.success(true)
                }
                response.code == HTTP_NOT_FOUND -> Result.success(false)
                else -> Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
        }
    }

    /**
     * 基于桶根目录（不拼接同步专用 `rootDirectory`）列出虚拟目录的直接子项，用于目录选择器浏览。
     */
    suspend fun listDirectoryEntries(
        config: S3Config,
        pathFromBase: String = ""
    ): Result<List<RemoteFileEntry>> = executeIo {
        if (!config.isValid) {
            return@executeIo Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }
        val cleanPrefix = pathFromBase.trim().trim('/')
        val prefix = if (cleanPrefix.isEmpty()) "" else "$cleanPrefix/"
        val directories = LinkedHashMap<String, RemoteFileEntry>()
        val files = LinkedHashMap<String, RemoteFileEntry>()

        iterateListObjectsV2Pages(config = config, prefix = prefix, delimiter = "/") { page ->
            collectDirectoryEntriesFromPage(
                page = page,
                cleanPrefix = cleanPrefix,
                prefix = prefix,
                directories = directories,
                files = files
            )
        }.map {
            buildList(directories.size + files.size) {
                addAll(directories.values.sortedBy { it.name.lowercase() })
                addAll(files.values.sortedBy { it.name.lowercase() })
            }
        }
    }

    /**
     * 基于桶根目录前缀扁平分页拉取子树全部文件（单前缀无 delimiter，避免逐级 BFS 往返）。
     */
    suspend fun listAllFilesRecursive(
        config: S3Config,
        prefixPath: String = "",
        maxDepth: Int = 6,
        onPage: ((List<RemoteFileEntry>) -> Unit)? = null
    ): Result<List<RemoteFileEntry>> = executeIo {
        if (!config.isValid) {
            return@executeIo Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }
        val cleanPrefix = prefixPath.trim().trim('/')
        val prefix = if (cleanPrefix.isEmpty()) "" else "$cleanPrefix/"
        val collected = ArrayList<RemoteFileEntry>()

        iterateListObjectsV2Pages(config = config, prefix = prefix, delimiter = null) { page ->
            val pageEntries = page.objects.mapNotNull { obj ->
                toRecursiveFileEntry(obj = obj, prefix = prefix, maxDepth = maxDepth)
            }
            if (pageEntries.isNotEmpty()) {
                collected.addAll(pageEntries)
                onPage?.invoke(pageEntries)
            }
        }.map { collected }
    }

    /**
     * 基于桶根对象键流式下载文件，支持 HTTP Range 断点续传、实时字节进度与协程取消打断。
     */
    suspend fun downloadAbsoluteFileWithProgress(
        config: S3Config,
        objectKey: String,
        targetFile: File,
        resumeFromExisting: Boolean = false,
        deletePartialOnCancel: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }
        val cleanKey = objectKey.trim().trimStart('/')
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(RemoteBodyException("Invalid S3 object key"))
        }
        val target = S3Signer.buildTarget(config, objectKey = cleanKey)
            ?: return@withContext Result.failure(RemoteBodyException("Invalid S3 endpoint URL"))
        val existingBytes = if (resumeFromExisting && targetFile.isFile) targetFile.length() else 0L
        val extraHeaders = if (existingBytes > 0L) mapOf("Range" to "bytes=$existingBytes-") else emptyMap()

        val call = okHttpClient.newCall(
            S3Signer.buildSignedRequest(config = config, method = "GET", target = target, extraHeaders = extraHeaders)
        )
        try {
            call.execute().use { response ->
                if (response.code == HTTP_RANGE_NOT_SATISFIABLE && existingBytes > 0L) {
                    targetFile.delete()
                    return@withContext downloadAbsoluteFileWithProgress(
                        config = config,
                        objectKey = objectKey,
                        targetFile = targetFile,
                        resumeFromExisting = false,
                        deletePartialOnCancel = deletePartialOnCancel,
                        onProgress = onProgress
                    )
                }
                if (!response.isSuccessful && response.code != HTTP_PARTIAL_CONTENT) {
                    return@withContext Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
                val body = response.body
                    ?: return@withContext Result.failure(RemoteBodyException("Empty response body"))
                writeResponseStreamToFile(
                    call = call,
                    body = body,
                    targetFile = targetFile,
                    isAppending = response.code == HTTP_PARTIAL_CONTENT && existingBytes > 0L,
                    startOffset = if (response.code == HTTP_PARTIAL_CONTENT && existingBytes > 0L) existingBytes else 0L,
                    deletePartialOnCancel = deletePartialOnCancel,
                    onProgress = onProgress
                )
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    /**
     * 基于桶根对象键流式上传文件（HTTPS 采用 `UNSIGNED-PAYLOAD` 零二次读盘，HTTP 计算真实 SHA-256），
     * 支持实时字节进度与协程取消打断。
     */
    suspend fun uploadAbsoluteFileWithProgress(
        config: S3Config,
        objectKey: String,
        contentLength: Long,
        inputStreamProvider: () -> InputStream,
        onProgress: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isValid) {
            return@withContext Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        }
        val cleanKey = objectKey.trim().trimStart('/')
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(RemoteBodyException("Invalid S3 target object key"))
        }
        val target = S3Signer.buildTarget(config, objectKey = cleanKey)
            ?: return@withContext Result.failure(RemoteBodyException("Invalid S3 endpoint URL"))

        val uploadClient = okHttpClient.newBuilder()
            .writeTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(UPLOAD_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        val job = currentCoroutineContext()[Job]
        val activeCall = AtomicReference<Call?>(null)
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) activeCall.get()?.cancel()
        }

        try {
            val payloadHash = if (config.protocol == WebDavProtocol.HTTPS) {
                S3Signer.UNSIGNED_PAYLOAD
            } else {
                S3Signer.sha256Hex(inputStreamProvider())
            }
            onProgress(0L, contentLength)
            val streamBody = buildStreamingUploadBody(contentLength, job, inputStreamProvider, onProgress)
            val request = S3Signer.buildSignedRequest(
                config = config,
                method = "PUT",
                target = target,
                payloadHash = payloadHash,
                body = streamBody
            )
            val call = uploadClient.newCall(request)
            activeCall.set(call)
            call.execute().use { response ->
                if (response.isSuccessful || response.code == HTTP_CREATED || response.code == HTTP_NO_CONTENT) {
                    if (contentLength > 0L) onProgress(contentLength, contentLength)
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (ce: CancellationException) {
            activeCall.get()?.cancel()
            throw ce
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        } finally {
            cancelHandle?.dispose()
        }
    }

    private suspend fun <T> executeIo(block: suspend () -> Result<T>): Result<T> =
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
            }
        }

    private fun <T> invalidConfigResult(config: S3Config): Result<T> = Result.failure(
        RemoteBodyException(
            if (!config.isValid) "Incomplete S3 configuration" else "Invalid S3 endpoint URL"
        )
    )

    private fun resolveSyncTarget(config: S3Config, relativePath: String): S3Signer.BuiltTarget? {
        if (!config.isValid) return null
        return S3Signer.buildTarget(config, objectKey = resolveSyncObjectKey(config, relativePath))
    }

    private suspend fun writeResponseStreamToFile(
        call: Call,
        body: ResponseBody,
        targetFile: File,
        isAppending: Boolean,
        startOffset: Long,
        deletePartialOnCancel: Boolean,
        onProgress: (Long, Long) -> Unit
    ): Result<Unit> {
        val contentLength = body.contentLength()
        val totalBytes = if (contentLength > 0L) startOffset + contentLength else -1L
        targetFile.parentFile?.mkdirs()

        return try {
            val downloaded = copyStreamWithProgress(
                input = body.byteStream(),
                targetFile = targetFile,
                isAppending = isAppending,
                startOffset = startOffset,
                totalBytes = totalBytes,
                onProgress = onProgress
            )
            onProgress(downloaded, totalBytes)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            call.cancel()
            if (deletePartialOnCancel) targetFile.delete()
            throw ce
        } catch (e: IOException) {
            targetFile.delete()
            throw e
        }
    }

    private suspend fun copyStreamWithProgress(
        input: InputStream,
        targetFile: File,
        isAppending: Boolean,
        startOffset: Long,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit
    ): Long {
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var downloaded = startOffset
        var lastEmitTime = 0L
        input.use { stream ->
            FileOutputStream(targetFile, isAppending).use { output ->
                onProgress(downloaded, totalBytes)
                var read = stream.read(buffer)
                while (read != -1) {
                    currentCoroutineContext().ensureActive()
                    output.write(buffer, 0, read)
                    downloaded += read
                    val now = System.currentTimeMillis()
                    if (now - lastEmitTime >= PROGRESS_EMIT_INTERVAL_MS) {
                        lastEmitTime = now
                        onProgress(downloaded, totalBytes)
                    }
                    read = stream.read(buffer)
                }
                output.flush()
            }
        }
        return downloaded
    }

    private fun buildStreamingUploadBody(
        contentLength: Long,
        job: Job?,
        inputStreamProvider: () -> InputStream,
        onProgress: (Long, Long) -> Unit
    ): RequestBody = object : RequestBody() {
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

    private suspend fun iterateListObjectsV2Pages(
        config: S3Config,
        prefix: String,
        delimiter: String?,
        onPage: (ListObjectsV2Page) -> Unit
    ): Result<Unit> {
        var continuationToken: String? = null
        for (pageIndex in 0 until MAX_LIST_PAGES) {
            currentCoroutineContext().ensureActive()
            val page = fetchListObjectsV2Page(
                config = config,
                prefix = prefix,
                delimiter = delimiter,
                continuationToken = continuationToken
            ).getOrElse { return Result.failure(it) }
            onPage(page)
            if (!page.isTruncated || page.nextContinuationToken.isNullOrBlank()) {
                return Result.success(Unit)
            }
            continuationToken = page.nextContinuationToken
        }
        return Result.success(Unit)
    }

    private fun collectDirectoryEntriesFromPage(
        page: ListObjectsV2Page,
        cleanPrefix: String,
        prefix: String,
        directories: MutableMap<String, RemoteFileEntry>,
        files: MutableMap<String, RemoteFileEntry>
    ) {
        page.commonPrefixes
            .map { it.trim('/') }
            .filter { it.isNotEmpty() && it != cleanPrefix }
            .forEach { trimmed ->
                val name = trimmed.substringAfterLast('/')
                if (name.isNotEmpty()) {
                    val normalizedPath = "/$trimmed"
                    directories.putIfAbsent(
                        normalizedPath,
                        RemoteFileEntry(
                            idOrPath = normalizedPath,
                            name = name,
                            isDirectory = true,
                            displayPath = normalizedPath
                        )
                    )
                }
            }

        page.objects
            .filter { obj -> obj.key != prefix && !obj.key.endsWith("/") }
            .forEach { obj ->
                val relative = obj.key.removePrefix(prefix)
                if (relative.isNotEmpty() && !relative.contains('/')) {
                    val normalizedPath = "/${obj.key.trimStart('/')}"
                    files.putIfAbsent(
                        normalizedPath,
                        RemoteFileEntry(
                            idOrPath = normalizedPath,
                            name = relative,
                            isDirectory = false,
                            size = obj.size,
                            lastModifiedMillis = obj.lastModifiedMillis,
                            displayPath = normalizedPath
                        )
                    )
                }
            }
    }

    private fun toRecursiveFileEntry(
        obj: S3ObjectSummary,
        prefix: String,
        maxDepth: Int
    ): RemoteFileEntry? {
        if (obj.key == prefix || obj.key.endsWith("/")) return null
        val relativeKey = obj.key.removePrefix(prefix)
        if (relativeKey.isEmpty() || relativeKey.count { it == '/' } > maxDepth) return null
        val name = relativeKey.substringAfterLast('/')
        if (name.isEmpty()) return null
        val normalizedPath = "/${obj.key.trimStart('/')}"
        return RemoteFileEntry(
            idOrPath = normalizedPath,
            name = name,
            isDirectory = false,
            size = obj.size,
            lastModifiedMillis = obj.lastModifiedMillis,
            displayPath = normalizedPath
        )
    }

    private fun executeListProbe(config: S3Config, prefix: String): Result<Unit> {
        val query = buildList {
            add("list-type" to "2")
            add("max-keys" to "1")
            if (prefix.isNotEmpty()) add("prefix" to prefix)
        }
        val target = S3Signer.buildTarget(config, objectKey = "", queryParams = query)
            ?: return Result.failure(RemoteBodyException("Invalid S3 endpoint URL"))
        return try {
            val request = S3Signer.buildSignedRequest(config = config, method = "GET", target = target)
            okHttpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
                }
            }
        } catch (e: IOException) {
            Result.failure(RemoteNetworkException("Network failure: ${e.message}", e))
        }
    }

    private fun fetchListObjectsV2Page(
        config: S3Config,
        prefix: String,
        delimiter: String?,
        continuationToken: String?
    ): Result<ListObjectsV2Page> {
        val query = buildList {
            add("list-type" to "2")
            add("max-keys" to LIST_PAGE_SIZE)
            if (prefix.isNotEmpty()) add("prefix" to prefix)
            if (!delimiter.isNullOrEmpty()) add("delimiter" to delimiter)
            if (!continuationToken.isNullOrBlank()) add("continuation-token" to continuationToken)
        }
        val target = S3Signer.buildTarget(config, objectKey = "", queryParams = query)
            ?: return Result.failure(RemoteBodyException("Invalid S3 endpoint URL"))
        val request = S3Signer.buildSignedRequest(config = config, method = "GET", target = target)
        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return Result.failure(RemoteSyncException.fromHttpCode(response.code, response.message))
            }
            val xmlBody = response.body?.string().orEmpty()
            runCatching { parseListObjectsV2Xml(xmlBody) }
                .fold(
                    onSuccess = { Result.success(it) },
                    onFailure = { Result.failure(RemoteBodyException("Invalid S3 XML response: ${it.message}", it)) }
                )
        }
    }

    private fun resolveSyncObjectKey(config: S3Config, relativePath: String): String {
        val cleanRoot = config.normalizedRootPrefix
        val cleanRelPath = relativePath.trim().trimStart('/')
        return when {
            cleanRoot.isEmpty() -> cleanRelPath
            cleanRelPath.isEmpty() -> cleanRoot
            else -> "$cleanRoot/$cleanRelPath"
        }
    }

    private fun RemoteSyncException.httpCodeOrNull(): Int? = when (this) {
        is RemoteForbiddenException -> HTTP_FORBIDDEN
        is RemoteHttpException -> statusCode
        else -> null
    }
}

internal data class S3ObjectSummary(
    val key: String,
    val size: Long,
    val lastModifiedMillis: Long
)

internal data class ListObjectsV2Page(
    val objects: List<S3ObjectSummary>,
    val commonPrefixes: List<String>,
    val isTruncated: Boolean,
    val nextContinuationToken: String?
)

internal fun parseListObjectsV2Xml(xmlBody: String): ListObjectsV2Page {
    if (xmlBody.isBlank()) {
        return ListObjectsV2Page(emptyList(), emptyList(), isTruncated = false, nextContinuationToken = null)
    }

    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        trySetFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        trySetFeature("http://xml.org/sax/features/external-general-entities", false)
        trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlBody)))
    val root = doc.documentElement

    val isTruncated = root.firstDirectChildText("IsTruncated").equals("true", ignoreCase = true)
    val nextToken = root.firstDirectChildText("NextContinuationToken")?.takeIf { it.isNotBlank() }

    val objects = ArrayList<S3ObjectSummary>()
    val contentsNodes = root.getElementsByTagName("Contents")
    for (i in 0 until contentsNodes.length) {
        val elem = contentsNodes.item(i) as? Element
        val key = elem?.firstDirectChildText("Key").orEmpty()
        if (elem != null && key.isNotEmpty()) {
            val size = elem.firstDirectChildText("Size")?.toLongOrNull() ?: 0L
            val lastModified = elem.firstDirectChildText("LastModified")
                ?.let { raw -> runCatching { Instant.parse(raw.trim()).toEpochMilli() }.getOrNull() }
                ?: 0L
            objects.add(S3ObjectSummary(key = key, size = size, lastModifiedMillis = lastModified))
        }
    }

    val prefixes = ArrayList<String>()
    val commonPrefixNodes = root.getElementsByTagName("CommonPrefixes")
    for (i in 0 until commonPrefixNodes.length) {
        val elem = commonPrefixNodes.item(i) as? Element
        val prefix = elem?.firstDirectChildText("Prefix").orEmpty()
        if (prefix.isNotEmpty()) prefixes.add(prefix)
    }

    return ListObjectsV2Page(
        objects = objects,
        commonPrefixes = prefixes,
        isTruncated = isTruncated,
        nextContinuationToken = nextToken
    )
}

private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
    try {
        setFeature(name, value)
    } catch (_: Exception) {
    }
}

private fun Element.firstDirectChildText(tagName: String): String? {
    val children = childNodes
    for (i in 0 until children.length) {
        val node = children.item(i)
        if (node is Element && (node.tagName == tagName || node.tagName.endsWith(":$tagName"))) {
            return node.textContent
        }
    }
    return null
}
