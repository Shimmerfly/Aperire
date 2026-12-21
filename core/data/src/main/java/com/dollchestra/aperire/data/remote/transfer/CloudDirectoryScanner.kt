package com.dollchestra.aperire.data.remote.transfer

import android.os.SystemClock
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.google.DriveChangesPage
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.RemoteFileEntry
import com.dollchestra.aperire.data.remote.RemoteForbiddenException
import com.dollchestra.aperire.data.remote.RemoteHttpException
import com.dollchestra.aperire.data.remote.RemoteNotFoundException

@Serializable
data class CloudScannedBook(
    val source: CloudImportSource,
    val name: String,
    val size: Long,
    val lastModifiedMillis: Long,
    val directoryDisplayName: String,
    val boundDirectoryId: String,
    val parentFolderId: String? = null,
)

data class CloudScanReport(
    val books: List<CloudScannedBook> = emptyList(),
    val errorsByService: Map<CloudServiceType, Throwable> = emptyMap(),
)

data class CloudCacheLookupResult(
    val cachedBooks: List<CloudScannedBook> = emptyList(),
    val freshDirectoryIds: Set<String> = emptySet(),
    val staleDirectoryIds: Set<String> = emptySet(),
    val missingDirectoryIds: Set<String> = emptySet(),
) {
    val hasAllFresh: Boolean
        get() = staleDirectoryIds.isEmpty() && missingDirectoryIds.isEmpty()

    val hasAnyCached: Boolean
        get() = freshDirectoryIds.isNotEmpty() || staleDirectoryIds.isNotEmpty()
}

@Serializable
internal data class TrackedDriveFolder(
    val id: String,
    val parentId: String?,
    val name: String,
    val depth: Int,
)

@Serializable
internal data class CloudCachedDirectoryBucket(
    val directoryId: String,
    val serviceType: CloudServiceType,
    val accountFingerprint: String,
    val rawFiles: List<CloudScannedBook>,
    val scannedAtMillis: Long,
    val rootRemoteIdOrPath: String = "",
    val rootDisplayPath: String = "",
    val driveCanonicalRootId: String? = null,
    val driveChangePageToken: String? = null,
    val trackedDriveFolders: List<TrackedDriveFolder> = emptyList(),
)

/**
 * 云端目录原始文件缓存（支持可选磁盘持久化），提供 5 分钟 Fresh 命中与冷启动 SWR 复用，
 * 过滤规则变更（扩展名/最小体积）纯内存重算零网络开销。
 */
internal class CloudScanMemoryCache(
    private val freshTtlMillis: Long = DEFAULT_FRESH_TTL_MILLIS,
    private val persistence: CloudScanCacheStore? = null,
) {
    companion object {
        const val DEFAULT_FRESH_TTL_MILLIS = 5L * 60L * 1000L
    }

    private val loadLock = Any()
    private val loadedFromDisk = AtomicBoolean(persistence == null)
    private val buckets = ConcurrentHashMap<String, CloudCachedDirectoryBucket>()

    private fun ensureLoaded() {
        if (loadedFromDisk.get()) return
        synchronized(loadLock) {
            if (loadedFromDisk.get()) return
            persistence?.loadBuckets()?.forEach { bucket ->
                buckets[bucket.directoryId] = bucket
            }
            loadedFromDisk.set(true)
        }
    }

    private fun persistSnapshot() {
        persistence?.saveBuckets(buckets.values.toList())
    }

    fun getBucket(directoryId: String): CloudCachedDirectoryBucket? {
        ensureLoaded()
        return buckets[directoryId]
    }

    fun put(bucket: CloudCachedDirectoryBucket) {
        ensureLoaded()
        buckets[bucket.directoryId] = bucket
        persistSnapshot()
    }

    fun retainOnly(activeDirectoryIds: Set<String>) {
        ensureLoaded()
        var removed = false
        val iterator = buckets.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() !in activeDirectoryIds) {
                iterator.remove()
                removed = true
            }
        }
        if (removed) {
            persistSnapshot()
        }
    }

    fun markAllStale() {
        ensureLoaded()
        if (buckets.isEmpty()) return
        for ((key, bucket) in buckets) {
            buckets[key] = bucket.copy(scannedAtMillis = 0L)
        }
        persistSnapshot()
    }

    fun lookup(
        directories: List<CloudScanDirectory>,
        accountFingerprints: Map<CloudServiceType, String>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
        nowMillis: Long,
    ): CloudCacheLookupResult {
        ensureLoaded()
        if (directories.isEmpty()) return CloudCacheLookupResult()

        val normalizedExts = supportedExtensions.map { it.trim().lowercase() }.toSet()
        val minBytes = minFileSizeKb.coerceAtLeast(0).toLong() * 1024L

        val freshIds = LinkedHashSet<String>()
        val staleIds = LinkedHashSet<String>()
        val missingIds = LinkedHashSet<String>()
        val matchedBooks = ArrayList<CloudScannedBook>()

        for (dir in directories) {
            val expectedFingerprint = accountFingerprints[dir.serviceType].orEmpty()
            val cached = buckets[dir.id]
            if (cached == null ||
                cached.serviceType != dir.serviceType ||
                cached.accountFingerprint != expectedFingerprint
            ) {
                missingIds.add(dir.id)
                continue
            }

            val ageMillis = nowMillis - cached.scannedAtMillis
            if (cached.scannedAtMillis > 0L && ageMillis in 0L..freshTtlMillis) {
                freshIds.add(dir.id)
            } else {
                staleIds.add(dir.id)
            }

            for (file in cached.rawFiles) {
                if (matchesCloudBookFilter(file.name, file.size, normalizedExts, minBytes)) {
                    matchedBooks.add(file)
                }
            }
        }

        return CloudCacheLookupResult(
            cachedBooks = matchedBooks.distinctBy { it.source.canonicalUri },
            freshDirectoryIds = freshIds,
            staleDirectoryIds = staleIds,
            missingDirectoryIds = missingIds,
        )
    }

    fun clear() {
        synchronized(loadLock) {
            buckets.clear()
            loadedFromDisk.set(true)
        }
        persistence?.clear()
    }
}

internal fun matchesCloudBookFilter(
    fileName: String,
    sizeBytes: Long,
    supportedExtensions: Set<String>,
    minBytes: Long,
): Boolean {
    val ext = BookFormat.resolveExtension(fileName)
    if (ext.isEmpty() || ext !in supportedExtensions) return false
    if (minBytes > 0L && sizeBytes in 1 until minBytes) return false
    return true
}

/**
 * 统一云端目录浏览器与绑定目录递归扫描器（WebDAV / Google Drive / OneDrive）。
 *
 * - 持久化缓存 + 5 分钟 Fresh + 冷启动 SWR 瞬开；
 * - Google Drive 冷扫采用官方 Batch API（`/batch/drive/v3`）按层合并至多 100 目录/往返，
 *   复扫优先通过 `changes.list` 增量同步；
 * - OneDrive 冷扫并发 BFS 并记录 `/me/drive/root/delta` 游标，复扫走 Graph Delta 增量收敛；
 * - 支持流式回调 [onPartialBooks]，首次冷扫边扫边产出结果。
 */
class CloudDirectoryScanner(
    private val webDavConfigStore: WebDavConfigStore,
    private val googleAccountStore: GoogleAccountStore,
    private val googleAuthManager: GoogleAuthManager,
    private val webDavClient: WebDavClient = WebDavClient(),
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    cacheStore: CloudScanCacheStore? = null,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val oneDriveAccountStore: OneDriveAccountStore? = null,
    private val oneDriveAuthManager: OneDriveAuthManager? = null,
    private val oneDriveClient: OneDriveClient = OneDriveClient(),
    private val s3ConfigStore: S3ConfigStore? = null,
    private val s3Client: S3Client = S3Client(),
) {
    companion object {
        internal const val MAX_RECURSION_DEPTH = 6
        private const val MAX_CONCURRENT_REQUESTS_PER_SERVICE = 6
        private const val PARTIAL_EMIT_INTERVAL_MS = 250L
    }

    private val memoryCache = CloudScanMemoryCache(persistence = cacheStore)
    private val oneDriveSubtreeScanner = OneDriveSubtreeScanner(
        oneDriveClient = oneDriveClient,
        memoryCache = memoryCache,
        maxDepth = MAX_RECURSION_DEPTH,
        clockMillis = clockMillis,
    )
    private val s3SubtreeScanner = S3SubtreeScanner(
        s3Client = s3Client,
        memoryCache = memoryCache,
        maxDepth = MAX_RECURSION_DEPTH,
        clockMillis = clockMillis,
    )

    /** 标记缓存过期以便下次打开后台刷新，但保留磁盘 SWR 与 Drive 增量游标。 */
    fun invalidateCache() {
        memoryCache.markAllStale()
    }

    suspend fun browseDirectory(
        serviceType: CloudServiceType,
        folderIdOrPath: String = "",
    ): Result<List<RemoteFileEntry>> = when (serviceType) {
        CloudServiceType.WebDAV -> {
            val config = webDavConfigStore.configFlow.first()
            if (!config.isValid) {
                Result.failure(RemoteBodyException("WebDAV is not configured"))
            } else {
                webDavClient.listDirectoryEntries(config, folderIdOrPath)
            }
        }
        CloudServiceType.GoogleDrive -> browseGoogleDriveDirectory(folderIdOrPath)
        CloudServiceType.OneDrive -> oneDriveSubtreeScanner.browseDirectory(oneDriveAuthManager, folderIdOrPath)
        CloudServiceType.S3 -> s3SubtreeScanner.browseDirectory(s3ConfigStore, folderIdOrPath)
    }

    private suspend fun browseGoogleDriveDirectory(folderIdOrPath: String): Result<List<RemoteFileEntry>> {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) {
            return Result.failure(RemoteBodyException("Google account is not connected"))
        }
        return withGoogleBrowseTokenRetry { token ->
            if (!shouldUseGoogleAppLibraryRoot(folderIdOrPath)) {
                val parentId = folderIdOrPath.ifBlank { GoogleDriveClient.DRIVE_ROOT_FOLDER_ID }
                googleDriveClient.listDriveChildren(token, parentId)
            } else {
                val appRootResult = googleDriveClient.findAppLibraryRootFolderId(token, profile.email.trim().lowercase())
                if (appRootResult.isFailure) {
                    Result.failure(requireNotNull(appRootResult.exceptionOrNull()))
                } else {
                    val appRootId = appRootResult.getOrNull()
                    if (appRootId.isNullOrBlank()) {
                        Result.success(emptyList())
                    } else {
                        googleDriveClient.listDriveChildren(token, appRootId)
                    }
                }
            }
        }
    }

    private suspend fun <T> withGoogleBrowseTokenRetry(
        block: suspend (accessToken: String) -> Result<T>
    ): Result<T> {
        val token = googleAuthManager.getDriveBrowseAccessToken(forceRefresh = false)
            .getOrElse { return Result.failure(it) }
        val first = block(token)
        if (first.isFailure && first.exceptionOrNull() is RemoteAuthException) {
            val refreshed = googleAuthManager.getDriveBrowseAccessToken(forceRefresh = true)
                .getOrElse { return Result.failure(it) }
            return block(refreshed)
        }
        return first
    }

    suspend fun readCachedScanState(
        directories: List<CloudScanDirectory>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
    ): CloudCacheLookupResult {
        if (directories.isEmpty()) return CloudCacheLookupResult()
        val fingerprints = resolveAccountFingerprints()
        return withContext(Dispatchers.IO) {
            memoryCache.lookup(
                directories = directories,
                accountFingerprints = fingerprints,
                supportedExtensions = supportedExtensions,
                minFileSizeKb = minFileSizeKb,
                nowMillis = clockMillis(),
            )
        }
    }

    suspend fun scanBoundDirectories(
        directories: List<CloudScanDirectory>,
        supportedExtensions: Set<String>,
        minFileSizeKb: Int,
        forceRefresh: Boolean = false,
        onProgress: ((scannedCount: Int) -> Unit)? = null,
        onPartialBooks: ((books: List<CloudScannedBook>) -> Unit)? = null,
    ): CloudScanReport = coroutineScope {
        if (directories.isEmpty()) return@coroutineScope CloudScanReport()

        val now = clockMillis()
        val fingerprints = resolveAccountFingerprints()
        val lookup = withContext(Dispatchers.IO) {
            memoryCache.lookup(
                directories = directories,
                accountFingerprints = fingerprints,
                supportedExtensions = supportedExtensions,
                minFileSizeKb = minFileSizeKb,
                nowMillis = now,
            )
        }

        val dirsToScan = if (forceRefresh) {
            directories
        } else {
            val neededIds = lookup.staleDirectoryIds + lookup.missingDirectoryIds
            directories.filter { it.id in neededIds }
        }

        if (dirsToScan.isEmpty()) {
            return@coroutineScope CloudScanReport(books = lookup.cachedBooks)
        }

        val normalizedExts = supportedExtensions.map { it.trim().lowercase() }.toSet()
        val minBytes = minFileSizeKb.coerceAtLeast(0).toLong() * 1024L
        val foundCount = AtomicInteger(0)
        val errors = ConcurrentHashMap<CloudServiceType, Throwable>()
        val emitPartial = buildPartialEmitter(
            directories = directories,
            freshIds = if (forceRefresh) emptySet() else lookup.freshDirectoryIds,
            normalizedExts = normalizedExts,
            minBytes = minBytes,
            onPartialBooks = onPartialBooks,
        )

        val grouped = dirsToScan.groupBy { it.serviceType }
        grouped.map { (serviceType, serviceDirs) ->
            async {
                when (serviceType) {
                    CloudServiceType.WebDAV -> scanWebDavDirectories(
                        directories = serviceDirs,
                        accountFingerprint = fingerprints[CloudServiceType.WebDAV].orEmpty(),
                        supportedExtensions = normalizedExts,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        errors = errors,
                        onProgress = onProgress,
                        onPartialDirSnapshot = emitPartial,
                    )
                    CloudServiceType.GoogleDrive -> scanGoogleDriveDirectories(
                        directories = serviceDirs,
                        accountFingerprint = fingerprints[CloudServiceType.GoogleDrive].orEmpty(),
                        supportedExtensions = normalizedExts,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        errors = errors,
                        onProgress = onProgress,
                        onPartialDirSnapshot = emitPartial,
                    )
                    CloudServiceType.OneDrive -> oneDriveSubtreeScanner.scanDirectories(
                        accountStore = oneDriveAccountStore,
                        authManager = oneDriveAuthManager,
                        directories = serviceDirs,
                        accountFingerprint = fingerprints[CloudServiceType.OneDrive].orEmpty(),
                        semaphore = Semaphore(MAX_CONCURRENT_REQUESTS_PER_SERVICE),
                        supportedExtensions = normalizedExts,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        errors = errors,
                        onProgress = onProgress,
                        onPartialDirSnapshot = emitPartial,
                    )
                    CloudServiceType.S3 -> s3SubtreeScanner.scanDirectories(
                        configStore = s3ConfigStore,
                        directories = serviceDirs,
                        accountFingerprint = fingerprints[CloudServiceType.S3].orEmpty(),
                        semaphore = Semaphore(MAX_CONCURRENT_REQUESTS_PER_SERVICE),
                        supportedExtensions = normalizedExts,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        errors = errors,
                        onProgress = onProgress,
                        onPartialDirSnapshot = emitPartial,
                    )
                }
            }
        }.awaitAll()

        val mergedLookup = withContext(Dispatchers.IO) {
            memoryCache.retainOnly(directories.mapTo(HashSet(directories.size)) { it.id })
            memoryCache.lookup(
                directories = directories,
                accountFingerprints = fingerprints,
                supportedExtensions = supportedExtensions,
                minFileSizeKb = minFileSizeKb,
                nowMillis = clockMillis(),
            )
        }
        CloudScanReport(
            books = mergedLookup.cachedBooks,
            errorsByService = errors.toMap()
        )
    }

    private fun buildPartialEmitter(
        directories: List<CloudScanDirectory>,
        freshIds: Set<String>,
        normalizedExts: Set<String>,
        minBytes: Long,
        onPartialBooks: ((List<CloudScannedBook>) -> Unit)?,
    ): (String, List<CloudScannedBook>) -> Unit {
        if (onPartialBooks == null) return { _, _ -> }
        val partialRawByDir = ConcurrentHashMap<String, List<CloudScannedBook>>()
        for (dir in directories) {
            if (dir.id in freshIds) {
                memoryCache.getBucket(dir.id)?.let { bucket ->
                    partialRawByDir[dir.id] = bucket.rawFiles
                }
            }
        }
        val lastEmitMs = AtomicLong(0L)
        return { dirId, rawFiles ->
            partialRawByDir[dirId] = rawFiles
            val nowUptime = SystemClock.uptimeMillis()
            val prev = lastEmitMs.get()
            if (nowUptime - prev >= PARTIAL_EMIT_INTERVAL_MS && lastEmitMs.compareAndSet(prev, nowUptime)) {
                val filtered = collectFilteredPartial(directories, partialRawByDir, normalizedExts, minBytes)
                if (filtered.isNotEmpty()) {
                    onPartialBooks(filtered)
                }
            }
        }
    }

    private fun collectFilteredPartial(
        directories: List<CloudScanDirectory>,
        partialRawByDir: Map<String, List<CloudScannedBook>>,
        normalizedExts: Set<String>,
        minBytes: Long,
    ): List<CloudScannedBook> {
        val matched = ArrayList<CloudScannedBook>()
        for (dir in directories) {
            val files = partialRawByDir[dir.id] ?: continue
            for (file in files) {
                if (matchesCloudBookFilter(file.name, file.size, normalizedExts, minBytes)) {
                    matched.add(file)
                }
            }
        }
        return matched.distinctBy { it.source.canonicalUri }
    }

    private suspend fun resolveAccountFingerprints(): Map<CloudServiceType, String> {
        val webDavConfig = webDavConfigStore.configFlow.first()
        val s3Config = s3ConfigStore?.configFlow?.first()
        val googleProfile = googleAccountStore.profileFlow.first()
        val oneDriveProfile = oneDriveAccountStore?.profileFlow?.first()
        return mapOf(
            CloudServiceType.WebDAV to if (webDavConfig.isValid) {
                "${webDavConfig.normalizedBaseUrl}|${webDavConfig.username.trim()}"
            } else {
                ""
            },
            CloudServiceType.S3 to s3Config?.accountFingerprint.orEmpty(),
            CloudServiceType.GoogleDrive to if (googleProfile.isConfigured) {
                googleProfile.email.trim().lowercase()
            } else {
                ""
            },
            CloudServiceType.OneDrive to if (oneDriveProfile?.isConfigured == true) {
                oneDriveProfile.accountFingerprint
            } else {
                ""
            }
        )
    }

    // region WebDAV Scanning

    private suspend fun scanWebDavDirectories(
        directories: List<CloudScanDirectory>,
        accountFingerprint: String,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
        onPartialDirSnapshot: (String, List<CloudScannedBook>) -> Unit,
    ) {
        val config = webDavConfigStore.configFlow.first()
        if (!config.isValid) {
            errors[CloudServiceType.WebDAV] = RemoteBodyException("WebDAV is not configured")
            return
        }
        val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS_PER_SERVICE)

        coroutineScope {
            directories.map { rootDir ->
                async {
                    val rawCollected = Collections.synchronizedList(mutableListOf<CloudScannedBook>())
                    val visited = ConcurrentHashMap.newKeySet<String>()
                    val dirHadError = AtomicBoolean(false)
                    walkWebDavRecursive(
                        config = config,
                        boundDirectory = rootDir,
                        currentPath = rootDir.remotePathOrId,
                        currentDisplayPath = rootDir.displayPath,
                        depth = 0,
                        visited = visited,
                        semaphore = semaphore,
                        supportedExtensions = supportedExtensions,
                        minBytes = minBytes,
                        foundCount = foundCount,
                        rawCollected = rawCollected,
                        dirHadError = dirHadError,
                        errors = errors,
                        onProgress = onProgress,
                        onPartialDirSnapshot = onPartialDirSnapshot,
                    )
                    if (!dirHadError.get()) {
                        val snapshot = synchronized(rawCollected) {
                            rawCollected.distinctBy { it.source.canonicalUri }
                        }
                        withContext(Dispatchers.IO) {
                            memoryCache.put(
                                CloudCachedDirectoryBucket(
                                    directoryId = rootDir.id,
                                    serviceType = CloudServiceType.WebDAV,
                                    accountFingerprint = accountFingerprint,
                                    rawFiles = snapshot,
                                    scannedAtMillis = clockMillis(),
                                    rootRemoteIdOrPath = rootDir.remotePathOrId,
                                    rootDisplayPath = rootDir.displayPath,
                                )
                            )
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun walkWebDavRecursive(
        config: WebDavConfig,
        boundDirectory: CloudScanDirectory,
        currentPath: String,
        currentDisplayPath: String,
        depth: Int,
        visited: MutableSet<String>,
        semaphore: Semaphore,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        rawCollected: MutableList<CloudScannedBook>,
        dirHadError: AtomicBoolean,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
        onPartialDirSnapshot: (String, List<CloudScannedBook>) -> Unit,
    ) {
        currentCoroutineContext().ensureActive()
        if (depth > MAX_RECURSION_DEPTH) return
        val normalizedPath = currentPath.trim().trimEnd('/').ifEmpty { "/" }
        if (!visited.add(normalizedPath)) return

        val listResult = semaphore.withPermit {
            webDavClient.listDirectoryEntries(config, currentPath)
        }
        if (listResult.isFailure) {
            val error = listResult.exceptionOrNull()
            if (error is CancellationException) throw error
            dirHadError.set(true)
            if (error != null) errors.putIfAbsent(CloudServiceType.WebDAV, error)
            return
        }

        val entries = listResult.getOrDefault(emptyList())
        val subDirs = mutableListOf<RemoteFileEntry>()
        var addedAnyBook = false
        for (entry in entries) {
            if (entry.isDirectory) {
                subDirs.add(entry)
            } else {
                val itemDisplayPath = "${currentDisplayPath.trimEnd('/')}/${entry.name}"
                rawCollected.add(
                    CloudScannedBook(
                        source = CloudImportSource(
                            serviceType = CloudServiceType.WebDAV,
                            remoteIdOrPath = entry.idOrPath,
                            displayPath = itemDisplayPath,
                        ),
                        name = entry.name,
                        size = entry.size,
                        lastModifiedMillis = entry.lastModifiedMillis,
                        directoryDisplayName = currentDisplayPath,
                        boundDirectoryId = boundDirectory.id,
                    )
                )
                if (matchesCloudBookFilter(entry.name, entry.size, supportedExtensions, minBytes)) {
                    addedAnyBook = true
                    onProgress?.invoke(foundCount.incrementAndGet())
                }
            }
        }
        if (addedAnyBook) {
            val snapshot = synchronized(rawCollected) { ArrayList(rawCollected) }
            onPartialDirSnapshot(boundDirectory.id, snapshot)
        }

        if (depth < MAX_RECURSION_DEPTH && subDirs.isNotEmpty()) {
            coroutineScope {
                subDirs.map { child ->
                    async {
                        val childDisplayPath = "${currentDisplayPath.trimEnd('/')}/${child.name}"
                        walkWebDavRecursive(
                            config = config,
                            boundDirectory = boundDirectory,
                            currentPath = child.idOrPath,
                            currentDisplayPath = childDisplayPath,
                            depth = depth + 1,
                            visited = visited,
                            semaphore = semaphore,
                            supportedExtensions = supportedExtensions,
                            minBytes = minBytes,
                            foundCount = foundCount,
                            rawCollected = rawCollected,
                            dirHadError = dirHadError,
                            errors = errors,
                            onProgress = onProgress,
                            onPartialDirSnapshot = onPartialDirSnapshot,
                        )
                    }
                }.awaitAll()
            }
        }
    }

    // endregion

    // region Google Drive Batch BFS & Incremental Changes Sync

    private suspend fun scanGoogleDriveDirectories(
        directories: List<CloudScanDirectory>,
        accountFingerprint: String,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
        onPartialDirSnapshot: (String, List<CloudScannedBook>) -> Unit,
    ) {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) {
            errors[CloudServiceType.GoogleDrive] = RemoteBodyException("Google account is not connected")
            return
        }
        val tokenResult = googleAuthManager.getDriveBrowseAccessToken(forceRefresh = false)
        if (tokenResult.isFailure) {
            val error = tokenResult.exceptionOrNull()
            if (error is CancellationException) throw error
            if (error != null) errors[CloudServiceType.GoogleDrive] = error
            return
        }
        val cacheNamespace = profile.email.trim().lowercase()
        val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS_PER_SERVICE)

        suspend fun runScanPass(accessToken: String) {
            val sharedChangesByToken = ConcurrentHashMap<String, Result<DriveChangesPage>>()
            coroutineScope {
                directories.map { rootDir ->
                    async {
                        val existingBucket = memoryCache.getBucket(rootDir.id)
                        val deltaSynced = if (existingBucket != null && canUseDriveDeltaSync(existingBucket, rootDir, accountFingerprint)) {
                            tryIncrementalDriveSync(
                                accessToken = accessToken,
                                cacheNamespace = cacheNamespace,
                                rootDir = rootDir,
                                existingBucket = existingBucket,
                                accountFingerprint = accountFingerprint,
                                semaphore = semaphore,
                                sharedChangesByToken = sharedChangesByToken,
                                supportedExtensions = supportedExtensions,
                                minBytes = minBytes,
                                foundCount = foundCount,
                                errors = errors,
                                onProgress = onProgress,
                            )
                        } else {
                            false
                        }
                        if (!deltaSynced && errors[CloudServiceType.GoogleDrive] !is RemoteAuthException) {
                            scanGoogleDriveDirectoryCold(
                                accessToken = accessToken,
                                cacheNamespace = cacheNamespace,
                                rootDir = rootDir,
                                accountFingerprint = accountFingerprint,
                                semaphore = semaphore,
                                supportedExtensions = supportedExtensions,
                                minBytes = minBytes,
                                foundCount = foundCount,
                                errors = errors,
                                onProgress = onProgress,
                                onPartialDirSnapshot = onPartialDirSnapshot,
                            )
                        }
                    }
                }.awaitAll()
            }
        }

        runScanPass(tokenResult.getOrThrow())
        if (errors[CloudServiceType.GoogleDrive] is RemoteAuthException) {
            errors.remove(CloudServiceType.GoogleDrive)
            val refreshedResult = googleAuthManager.getDriveBrowseAccessToken(forceRefresh = true)
            if (refreshedResult.isFailure) {
                val error = refreshedResult.exceptionOrNull()
                if (error is CancellationException) throw error
                if (error != null) errors[CloudServiceType.GoogleDrive] = error
                return
            }
            runScanPass(refreshedResult.getOrThrow())
        }
    }

    private fun shouldUseGoogleAppLibraryRoot(remoteIdOrPath: String): Boolean =
        remoteIdOrPath == GoogleDriveClient.APP_LIBRARY_ROOT_SENTINEL_ID ||
            (!googleAuthManager.isDriveReadOnlyEnabled &&
                (remoteIdOrPath.isBlank() || remoteIdOrPath == GoogleDriveClient.DRIVE_ROOT_FOLDER_ID))

    private fun canUseDriveDeltaSync(
        bucket: CloudCachedDirectoryBucket,
        rootDir: CloudScanDirectory,
        accountFingerprint: String,
    ): Boolean = bucket.serviceType == CloudServiceType.GoogleDrive &&
        bucket.accountFingerprint == accountFingerprint &&
        bucket.rootRemoteIdOrPath == rootDir.remotePathOrId &&
        bucket.rootDisplayPath == rootDir.displayPath &&
        !bucket.driveCanonicalRootId.isNullOrBlank() &&
        !bucket.driveChangePageToken.isNullOrBlank() &&
        bucket.trackedDriveFolders.isNotEmpty()

    private suspend fun tryIncrementalDriveSync(
        accessToken: String,
        cacheNamespace: String,
        rootDir: CloudScanDirectory,
        existingBucket: CloudCachedDirectoryBucket,
        accountFingerprint: String,
        semaphore: Semaphore,
        sharedChangesByToken: ConcurrentHashMap<String, Result<DriveChangesPage>>,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
    ): Boolean {
        val pageToken = existingBucket.driveChangePageToken ?: return false
        val canonicalRootId = existingBucket.driveCanonicalRootId ?: return false

        val changesResult = sharedChangesByToken[pageToken] ?: semaphore.withPermit {
            googleDriveClient.listChanges(accessToken, pageToken)
        }.also { sharedChangesByToken.putIfAbsent(pageToken, it) }

        if (changesResult.isFailure) {
            val error = changesResult.exceptionOrNull()
            if (error is CancellationException) throw error
            if (isDriveInvalidTokenError(error)) return false
            if (error != null) errors.putIfAbsent(CloudServiceType.GoogleDrive, error)
            return true
        }

        val changesPage = changesResult.getOrThrow()
        val outcome = applyDriveChangesToSubtree(
            boundDirectoryId = rootDir.id,
            canonicalRootId = canonicalRootId,
            rootDisplayPath = rootDir.displayPath,
            existingFolders = existingBucket.trackedDriveFolders,
            existingFiles = existingBucket.rawFiles,
            changes = changesPage.changes,
            maxDepth = MAX_RECURSION_DEPTH,
        )
        if (outcome !is DriveDeltaApplyOutcome.Applied) {
            googleDriveClient.invalidateFolderCache(cacheNamespace)
            return false
        }

        val trackedFolders = LinkedHashMap<String, TrackedDriveFolder>(outcome.updatedFolders.size)
        outcome.updatedFolders.forEach { trackedFolders[it.id] = it }
        val rawFilesById = LinkedHashMap<String, CloudScannedBook>(outcome.updatedFiles.size)
        outcome.updatedFiles.forEach { rawFilesById[it.source.remoteIdOrPath] = it }

        if (outcome.newlyEnteredFolderIds.isNotEmpty()) {
            val dirHadError = AtomicBoolean(false)
            val crawler = DriveBatchCrawlContext(
                googleDriveClient = googleDriveClient,
                accessToken = accessToken,
                boundDirectory = rootDir,
                semaphore = semaphore,
                trackedFolders = trackedFolders,
                folderDisplayPaths = HashMap(outcome.folderDisplayPaths),
                folderDepths = HashMap(outcome.folderDepths),
                rawFilesById = rawFilesById,
                supportedExtensions = supportedExtensions,
                minBytes = minBytes,
                foundCount = foundCount,
                dirHadError = dirHadError,
                errors = errors,
                maxDepth = MAX_RECURSION_DEPTH,
                onProgress = onProgress,
                onPartialWave = null,
            )
            crawler.crawl(outcome.newlyEnteredFolderIds.map { id -> id to (outcome.folderDepths[id] ?: 1) })
            if (dirHadError.get()) return true
        }

        withContext(Dispatchers.IO) {
            memoryCache.put(
                CloudCachedDirectoryBucket(
                    directoryId = rootDir.id,
                    serviceType = CloudServiceType.GoogleDrive,
                    accountFingerprint = accountFingerprint,
                    rawFiles = rawFilesById.values.distinctBy { it.source.canonicalUri },
                    scannedAtMillis = clockMillis(),
                    rootRemoteIdOrPath = rootDir.remotePathOrId,
                    rootDisplayPath = rootDir.displayPath,
                    driveCanonicalRootId = canonicalRootId,
                    driveChangePageToken = changesPage.newStartPageToken,
                    trackedDriveFolders = trackedFolders.values.toList(),
                )
            )
        }
        return true
    }

    private fun isDriveInvalidTokenError(error: Throwable?): Boolean = when (error) {
        is RemoteNotFoundException, is RemoteBodyException -> true
        is RemoteHttpException -> error.statusCode == 400 || error.statusCode == 410
        else -> false
    }

    private suspend fun scanGoogleDriveDirectoryCold(
        accessToken: String,
        cacheNamespace: String,
        rootDir: CloudScanDirectory,
        accountFingerprint: String,
        semaphore: Semaphore,
        supportedExtensions: Set<String>,
        minBytes: Long,
        foundCount: AtomicInteger,
        errors: MutableMap<CloudServiceType, Throwable>,
        onProgress: ((Int) -> Unit)?,
        onPartialDirSnapshot: (String, List<CloudScannedBook>) -> Unit,
    ) {
        val initialRootId = if (shouldUseGoogleAppLibraryRoot(rootDir.remotePathOrId)) {
            val appRootResult = semaphore.withPermit {
                googleDriveClient.findAppLibraryRootFolderId(accessToken, cacheNamespace)
            }
            if (appRootResult.isFailure) {
                val rootErr = appRootResult.exceptionOrNull()
                if (rootErr is CancellationException) throw rootErr
                if (rootErr != null) errors.putIfAbsent(CloudServiceType.GoogleDrive, rootErr)
                return
            }
            val resolvedAppRootId = appRootResult.getOrNull()
            if (resolvedAppRootId.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    memoryCache.put(
                        CloudCachedDirectoryBucket(
                            directoryId = rootDir.id,
                            serviceType = CloudServiceType.GoogleDrive,
                            accountFingerprint = accountFingerprint,
                            rawFiles = emptyList(),
                            scannedAtMillis = clockMillis(),
                            rootRemoteIdOrPath = rootDir.remotePathOrId,
                            rootDisplayPath = rootDir.displayPath,
                            driveCanonicalRootId = null,
                            driveChangePageToken = null,
                            trackedDriveFolders = emptyList(),
                        )
                    )
                }
                return
            }
            resolvedAppRootId
        } else {
            rootDir.remotePathOrId.ifBlank { GoogleDriveClient.DRIVE_ROOT_FOLDER_ID }
        }

        val startTokenResult = semaphore.withPermit {
            googleDriveClient.getChangesStartPageToken(accessToken)
        }
        val startPageToken = if (startTokenResult.isSuccess) {
            startTokenResult.getOrNull()
        } else {
            val tokenErr = startTokenResult.exceptionOrNull()
            if (tokenErr is CancellationException) throw tokenErr
            if (tokenErr is RemoteAuthException || tokenErr is RemoteForbiddenException) {
                errors.putIfAbsent(CloudServiceType.GoogleDrive, tokenErr)
                return
            }
            null
        }

        val trackedFolders = LinkedHashMap<String, TrackedDriveFolder>().apply {
            put(
                initialRootId,
                TrackedDriveFolder(id = initialRootId, parentId = null, name = rootDir.displayPath, depth = 0)
            )
        }
        val rawFilesById = LinkedHashMap<String, CloudScannedBook>()
        val dirHadError = AtomicBoolean(false)

        val crawler = DriveBatchCrawlContext(
            googleDriveClient = googleDriveClient,
            accessToken = accessToken,
            boundDirectory = rootDir,
            semaphore = semaphore,
            trackedFolders = trackedFolders,
            folderDisplayPaths = HashMap<String, String>().apply { put(initialRootId, rootDir.displayPath) },
            folderDepths = HashMap<String, Int>().apply { put(initialRootId, 0) },
            rawFilesById = rawFilesById,
            supportedExtensions = supportedExtensions,
            minBytes = minBytes,
            foundCount = foundCount,
            dirHadError = dirHadError,
            errors = errors,
            maxDepth = MAX_RECURSION_DEPTH,
            onProgress = onProgress,
            onPartialWave = { snapshot -> onPartialDirSnapshot(rootDir.id, snapshot) },
        )
        val discoveredCanonicalRoot = crawler.crawl(listOf(initialRootId to 0))
        if (dirHadError.get()) return

        val canonicalRootId = when {
            initialRootId != GoogleDriveClient.DRIVE_ROOT_FOLDER_ID -> initialRootId
            !discoveredCanonicalRoot.isNullOrBlank() -> discoveredCanonicalRoot
            else -> semaphore.withPermit {
                googleDriveClient.resolveCanonicalFolderId(accessToken, initialRootId)
            }.getOrNull() ?: initialRootId
        }

        val finalizedFolders = remapDriveRootIdInFolders(trackedFolders.values, initialRootId, canonicalRootId)
        val finalizedFiles = remapDriveRootIdInFiles(rawFilesById.values, initialRootId, canonicalRootId)

        withContext(Dispatchers.IO) {
            memoryCache.put(
                CloudCachedDirectoryBucket(
                    directoryId = rootDir.id,
                    serviceType = CloudServiceType.GoogleDrive,
                    accountFingerprint = accountFingerprint,
                    rawFiles = finalizedFiles.distinctBy { it.source.canonicalUri },
                    scannedAtMillis = clockMillis(),
                    rootRemoteIdOrPath = rootDir.remotePathOrId,
                    rootDisplayPath = rootDir.displayPath,
                    driveCanonicalRootId = canonicalRootId,
                    driveChangePageToken = startPageToken,
                    trackedDriveFolders = finalizedFolders,
                )
            )
        }
    }

    // endregion
}
