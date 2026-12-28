package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.preferences.S3ConfigStore
import com.dollchestra.aperire.data.preferences.WebDavConfigStore
import com.dollchestra.aperire.data.remote.RemoteAuthException
import com.dollchestra.aperire.data.remote.RemoteBodyException
import com.dollchestra.aperire.data.remote.google.GoogleAuthManager
import com.dollchestra.aperire.data.remote.google.GoogleDriveClient
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.remote.s3.S3Client
import com.dollchestra.aperire.data.remote.webdav.WebDavClient
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.system.BackupSnapshotSummary
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.domain.system.RestoreSnapshotResult
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val TAG = "CloudSyncRepository"
private const val SYNC_SNAPSHOT_FILENAME = "sync_snapshot.json"
private const val REMOTE_COVERS_DIR = "covers"
private const val APP_FOLDER_COVER_PREFIX = "cover_"
private const val COVER_SYNC_CONCURRENCY = 4

/**
 * 本地 `.aperire` 备份归档与多源云端同步（Google Drive / OneDrive / WebDAV / S3）统一门面仓储。
 *
 * 所有云端同步与本地快照读写均经由 [syncMutex] 串行化，防止锁外读旧凭据及并发撕裂状态；
 * 云端元数据走 `sync_snapshot.json` 收敛，封面按 `coverHash` 有界并发差量同步并单次批量落库。
 */
open class CloudSyncRepository(
    private val googleAccountStore: GoogleAccountStore,
    private val webDavConfigStore: WebDavConfigStore,
    private val syncCoordinator: SyncCoordinator,
    private val googleAuthManager: GoogleAuthManager,
    private val googleDriveClient: GoogleDriveClient = GoogleDriveClient(),
    private val webDavClient: WebDavClient = WebDavClient(),
    private val context: Context? = null,
    private val oneDriveAccountStore: OneDriveAccountStore? = null,
    private val oneDriveAuthManager: OneDriveAuthManager? = null,
    private val oneDriveClient: OneDriveClient = OneDriveClient(),
    private val s3ConfigStore: S3ConfigStore? = null,
    private val s3Client: S3Client = S3Client()
) {
    private val syncMutex = Mutex()

    private class CloudSyncChannel(
        val label: String,
        val uploadText: suspend (String, String) -> Result<Unit>,
        val downloadText: suspend (String) -> Result<String?>,
        val listRemoteCovers: suspend () -> Result<Map<String, String>>,
        val uploadCover: suspend (String, ByteArray) -> Result<Unit>,
        val downloadCover: suspend (String, String, File) -> Result<Boolean>,
        val recordUpload: suspend () -> Unit,
        val recordSync: suspend () -> Unit
    )

    open suspend fun exportBackup(uri: Uri, scope: DataScopeOptions): Unit = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup export")
            ctx.contentResolver.openOutputStream(uri)?.use { stream ->
                writeLocalArchiveToStreamLocked(stream, scope)
            } ?: error("Failed to open output stream")
        }
    }

    open suspend fun writeLocalArchiveToStream(
        outputStream: OutputStream,
        scope: DataScopeOptions
    ): Unit = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            writeLocalArchiveToStreamLocked(outputStream, scope)
        }
    }

    open suspend fun readBackupSummary(uri: Uri): BackupSnapshotSummary? = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup reading")
            val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR)
            val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            if (pfd != null) {
                return@withContext pfd.use { fd ->
                    val manifest = AperireArchiveIO.readManifest(fd, cacheDir = ctx.cacheDir)
                    if (manifest != null) return@use manifest.toSummary()
                    val archive = AperireArchiveIO.readArchive(
                        pfd = fd,
                        extractCovers = false,
                        coversDir = coversDir,
                        cacheDir = ctx.cacheDir,
                    )
                    syncCoordinator.parseSnapshotSummary(archive.snapshotJson)
                }
            }
            val manifest = ctx.contentResolver.openInputStream(uri)?.use { input ->
                AperireArchiveIO.readManifest(input)
            }
            if (manifest != null) {
                return@withContext manifest.toSummary()
            }
            val archive = ctx.contentResolver.openInputStream(uri)?.use { input ->
                AperireArchiveIO.readArchive(input, extractCovers = false, coversDir = coversDir)
            } ?: return@withContext null
            syncCoordinator.parseSnapshotSummary(archive.snapshotJson)
        }
    }

    open suspend fun restoreLocalBackup(
        uri: Uri,
        scope: DataScopeOptions
    ): RestoreSnapshotResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val ctx = context ?: error("Context not available for backup restore")
            val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR)
            val pfd = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
            val archive = if (pfd != null) {
                pfd.use { fd ->
                    AperireArchiveIO.readArchive(
                        pfd = fd,
                        extractCovers = scope.includeCovers,
                        coversDir = coversDir,
                        cacheDir = ctx.cacheDir,
                    )
                }
            } else {
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    AperireArchiveIO.readArchive(
                        inputStream = input,
                        extractCovers = scope.includeCovers,
                        coversDir = coversDir
                    )
                } ?: throw IllegalArgumentException("Failed to open backup stream")
            }
            syncCoordinator.restoreLocalSnapshotJson(
                content = archive.snapshotJson,
                scope = scope,
                extractedCoverHashes = archive.extractedCoverHashes
            )
        }
    }

    suspend fun testWebDavConnection(config: WebDavConfig): Result<Unit> =
        webDavClient.testConnection(config).onSuccess { webDavConfigStore.recordVerified() }

    suspend fun testS3Connection(config: S3Config): Result<Unit> =
        s3Client.testConnection(config).onSuccess { s3ConfigStore?.recordVerified() }

    suspend fun upload(service: CloudServiceType): Result<Unit> = syncMutex.withLock {
        val channel = openChannelLocked(service).getOrElse { return@withLock Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope = false)
        val result = uploadSnapshotLocked(channel, scope)
        if (result.isSuccess && scope.includeCovers) {
            uploadMissingCoversBestEffort(channel, cachedRemoteCovers = null)
        }
        result
    }

    suspend fun pull(service: CloudServiceType): Result<String?> = syncMutex.withLock {
        pullServiceLocked(service, useAutoSyncScope = false)
    }

    /** 按当前生效凭据解析优先云渠道；均未配置时返回 null。 */
    suspend fun resolveActiveService(): CloudServiceType? = when {
        googleAccountStore.profileFlow.first().isConfigured -> CloudServiceType.GoogleDrive
        oneDriveAccountStore?.profileFlow?.first()?.isConfigured == true -> CloudServiceType.OneDrive
        webDavConfigStore.configFlow.first().isValid -> CloudServiceType.WebDAV
        s3ConfigStore?.configFlow?.first()?.isValid == true -> CloudServiceType.S3
        else -> null
    }

    /** 响应式监听是否已配置任一有效云同步渠道。 */
    fun observeHasActiveService(): Flow<Boolean> = combine(
        googleAccountStore.profileFlow.map { it.isConfigured },
        oneDriveAccountStore?.profileFlow?.map { it.isConfigured } ?: flowOf(false),
        webDavConfigStore.configFlow.map { it.isValid },
        s3ConfigStore?.configFlow?.map { it.isValid } ?: flowOf(false),
    ) { google, oneDrive, webDav, s3 ->
        google || oneDrive || webDav || s3
    }.distinctUntilChanged()

    /** 按当前生效凭据选择渠道拉取；各渠道均未配置时返回 null 内容表示跳过。 */
    suspend fun pullActive(useAutoSyncScope: Boolean = false): Result<String?> = syncMutex.withLock {
        val service = resolveActiveService() ?: return@withLock Result.success(null)
        pullServiceLocked(service, useAutoSyncScope)
    }

    /** 先拉取合并远端增量，再将当前本地最新快照推送至云端；均未配置时返回 false。 */
    suspend fun syncActiveBidirectional(useAutoSyncScope: Boolean = true): Result<Boolean> = syncMutex.withLock {
        val service = resolveActiveService() ?: return@withLock Result.success(false)
        val channel = openChannelLocked(service).getOrElse { return@withLock Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)

        val pullResult = pullSnapshotLocked(channel, scope)
        if (pullResult.isFailure) {
            return@withLock Result.failure(pullResult.exceptionOrNull() ?: Exception("Pull failed"))
        }
        val remoteCovers = if (scope.includeCovers) downloadMissingCoversBestEffort(channel) else null

        val uploadResult = uploadSnapshotLocked(channel, scope)
        if (uploadResult.isSuccess && scope.includeCovers) {
            uploadMissingCoversBestEffort(channel, cachedRemoteCovers = remoteCovers)
        }
        uploadResult.map { true }
    }

    private suspend fun pullServiceLocked(service: CloudServiceType, useAutoSyncScope: Boolean): Result<String?> {
        val channel = openChannelLocked(service).getOrElse { return Result.failure(it) }
        val scope = syncCoordinator.resolveSyncScope(useAutoSyncScope)
        val result = pullSnapshotLocked(channel, scope)
        if (result.isSuccess && scope.includeCovers) {
            downloadMissingCoversBestEffort(channel)
        }
        return result
    }

    private suspend fun writeLocalArchiveToStreamLocked(
        outputStream: OutputStream,
        scope: DataScopeOptions
    ) {
        val payload = syncCoordinator.buildSnapshot(scope)
        val snapshotJson = syncCoordinator.encodeSnapshot(payload)
        val ctx = context
        if (ctx != null) {
            val coverSources = if (scope.includeCovers) {
                syncCoordinator.collectExportableCoverSources(payload)
            } else {
                SyncCoordinator.ExportableCoverSources(emptyMap(), emptyMap())
            }
            val manifest = syncCoordinator.buildBackupManifest(payload, scope, coverSources.totalCount)
            val stagingDir = File(ctx.cacheDir, "export_staging").apply { mkdirs() }
            val tempArchive = File.createTempFile("backup_", AperireArchiveIO.ARCHIVE_EXTENSION, stagingDir)
            try {
                AperireArchiveIO.writeArchiveToFile(
                    outputFile = tempArchive,
                    manifest = manifest,
                    snapshotJson = snapshotJson,
                    coverFiles = coverSources.coverFiles,
                    inlineCovers = coverSources.inlineCovers,
                )
                tempArchive.inputStream().use { input ->
                    input.copyTo(outputStream, 64 * 1024)
                }
                outputStream.flush()
            } finally {
                tempArchive.delete()
            }
            return
        }
        val covers = if (scope.includeCovers) syncCoordinator.collectExportableCovers(payload) else emptyMap()
        val manifest = syncCoordinator.buildBackupManifest(payload, scope, covers.size)
        AperireArchiveIO.writeArchive(outputStream, manifest, snapshotJson, covers)
    }

    private suspend fun uploadSnapshotLocked(channel: CloudSyncChannel, scope: DataScopeOptions): Result<Unit> {
        val payload = syncCoordinator.buildSnapshotPayloadJson(scope)
        return channel.uploadText(SYNC_SNAPSHOT_FILENAME, payload).onSuccess {
            channel.recordUpload()
        }
    }

    private suspend fun pullSnapshotLocked(channel: CloudSyncChannel, scope: DataScopeOptions): Result<String?> {
        val result = channel.downloadText(SYNC_SNAPSHOT_FILENAME)
        val content = result.getOrElse { return Result.failure(it) }
        if (!content.isNullOrBlank()) {
            try {
                syncCoordinator.mergeRemoteSnapshotJson(content = content, scope = scope)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return Result.failure(RemoteBodyException("Snapshot merge failed: ${e.message}", e))
            }
            channel.recordSync()
        }
        return result
    }

    private suspend fun uploadMissingCoversBestEffort(
        channel: CloudSyncChannel,
        cachedRemoteCovers: Map<String, String>?
    ) {
        val localCovers = syncCoordinator.getLocalAvailableCovers()
        if (localCovers.isEmpty()) return
        val remoteCovers = cachedRemoteCovers ?: channel.listRemoteCovers().getOrElse { return }
        val toUpload = localCovers.entries.filter { (hash, _) -> hash !in remoteCovers }
        if (toUpload.isEmpty()) return

        val semaphore = Semaphore(COVER_SYNC_CONCURRENCY)
        coroutineScope {
            toUpload.map { (hash, file) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val bytes = BookStorageHelper.encodeBackupCoverWebp(file) ?: return@withPermit
                        channel.uploadCover(hash, bytes).onFailure { err ->
                            Log.w(TAG, "${channel.label} cover upload skipped for $hash: ${err.message}")
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun downloadMissingCoversBestEffort(channel: CloudSyncChannel): Map<String, String>? {
        val ctx = context ?: return null
        val missingHashes = syncCoordinator.getMissingLocalCoverHashes()
        if (missingHashes.isEmpty()) return null
        val remoteCovers = channel.listRemoteCovers().getOrElse { return null }
        val candidates = missingHashes.mapNotNull { hash ->
            if (!BookStorageHelper.isValidCoverHash(hash)) return@mapNotNull null
            remoteCovers[hash]?.let { ref -> hash to ref }
        }
        if (candidates.isEmpty()) return remoteCovers

        val coversDir = File(ctx.filesDir, BookStorageHelper.COVERS_DIR).apply { mkdirs() }
        val semaphore = Semaphore(COVER_SYNC_CONCURRENCY)
        val downloadedHashes = coroutineScope {
            candidates.map { (hash, remoteRef) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val targetFile = BookStorageHelper.resolveCoverFileByHash(ctx, hash)
                        val stagingFile = File.createTempFile("sync_cover_", BookStorageHelper.TEMP_FILE_SUFFIX, coversDir)
                        try {
                            val downloaded = channel.downloadCover(hash, remoteRef, stagingFile).getOrDefault(false)
                            if (downloaded && BookStorageHelper.commitStagingFile(stagingFile, targetFile)) hash else null
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            Log.w(TAG, "${channel.label} cover download skipped for $hash: ${e.message}")
                            null
                        } finally {
                            if (stagingFile.exists()) stagingFile.delete()
                        }
                    }
                }
            }.awaitAll().filterNotNullTo(LinkedHashSet())
        }
        if (downloadedHashes.isNotEmpty()) {
            syncCoordinator.applyDownloadedCovers(downloadedHashes)
        }
        return remoteCovers
    }

    private suspend fun openChannelLocked(service: CloudServiceType): Result<CloudSyncChannel> = when (service) {
        CloudServiceType.GoogleDrive -> openGoogleChannel()
        CloudServiceType.OneDrive -> openOneDriveChannel()
        CloudServiceType.WebDAV -> openWebDavChannel()
        CloudServiceType.S3 -> openS3Channel()
    }

    private suspend fun openGoogleChannel(): Result<CloudSyncChannel> {
        val profile = googleAccountStore.profileFlow.first()
        if (!profile.isConfigured) return Result.failure(RemoteBodyException("Missing Google account"))
        val tokenMutex = Mutex()
        var cachedToken: String? = null

        suspend fun <T> withToken(block: suspend (String) -> Result<T>): Result<T> {
            val token = cachedToken ?: tokenMutex.withLock {
                cachedToken ?: googleAuthManager.getAccessToken(forceRefresh = false)
                    .getOrElse { return Result.failure(it) }
                    .also { cachedToken = it }
            }
            val firstResult = block(token)
            if (firstResult.isFailure && firstResult.exceptionOrNull() is RemoteAuthException) {
                val refreshed = tokenMutex.withLock {
                    cachedToken?.takeIf { it != token }
                        ?: googleAuthManager.getAccessToken(forceRefresh = true)
                            .getOrElse { return Result.failure(it) }
                            .also { cachedToken = it }
                }
                return block(refreshed)
            }
            return firstResult
        }

        // Eagerly verify/refresh token before opening channel so missing scopes fail fast.
        googleAuthManager.getAccessToken(forceRefresh = false)
            .onSuccess { cachedToken = it }
            .onFailure { return Result.failure(it) }

        return Result.success(
            CloudSyncChannel(
                label = "Google Drive",
                uploadText = { name, content -> withToken { googleDriveClient.uploadText(it, name, content) } },
                downloadText = { name -> withToken { googleDriveClient.downloadText(it, name) } },
                listRemoteCovers = {
                    withToken { googleDriveClient.listFileIdsByName(it) }.map { idsByName ->
                        mapCoverRefs(idsByName.entries, APP_FOLDER_COVER_PREFIX, { it.key }, { it.value })
                    }
                },
                uploadCover = { hash, bytes ->
                    withToken { token ->
                        googleDriveClient.uploadBinary(
                            accessToken = token,
                            fileName = coverFileName(hash, APP_FOLDER_COVER_PREFIX),
                            contentLength = bytes.size.toLong(),
                            knownMissing = true,
                            inputStreamProvider = { ByteArrayInputStream(bytes) }
                        )
                    }
                },
                downloadCover = { hash, fileId, target ->
                    withToken { token ->
                        if (fileId.isNotBlank()) {
                            googleDriveClient.downloadBinaryById(token, fileId, target)
                        } else {
                            googleDriveClient.downloadBinary(token, coverFileName(hash, APP_FOLDER_COVER_PREFIX), target)
                        }
                    }
                },
                recordUpload = googleAccountStore::recordUpload,
                recordSync = googleAccountStore::recordSync
            )
        )
    }

    private fun openOneDriveChannel(): Result<CloudSyncChannel> {
        val store = oneDriveAccountStore ?: return Result.failure(RemoteBodyException("OneDrive store unavailable"))
        val auth = oneDriveAuthManager ?: return Result.failure(RemoteBodyException("OneDrive auth unavailable"))
        val tokenMutex = Mutex()
        var cachedToken: String? = null

        suspend fun <T> withToken(block: suspend (String) -> Result<T>): Result<T> {
            val token = cachedToken ?: tokenMutex.withLock {
                cachedToken ?: auth.getAccessToken(forceRefresh = false)
                    .getOrElse { return Result.failure(it) }
                    .also { cachedToken = it }
            }
            val firstResult = block(token)
            if (firstResult.isFailure && firstResult.exceptionOrNull() is RemoteAuthException) {
                val refreshed = tokenMutex.withLock {
                    cachedToken?.takeIf { it != token }
                        ?: auth.getAccessToken(forceRefresh = true)
                            .getOrElse { return firstResult }
                            .also { cachedToken = it }
                }
                return block(refreshed)
            }
            return firstResult
        }

        return Result.success(
            CloudSyncChannel(
                label = "OneDrive",
                uploadText = { name, content -> withToken { oneDriveClient.uploadText(it, name, content) } },
                downloadText = { name -> withToken { oneDriveClient.downloadText(it, name) } },
                listRemoteCovers = {
                    withToken { oneDriveClient.listFileNames(it) }.map { names ->
                        mapCoverRefs(names, APP_FOLDER_COVER_PREFIX, { it }, { it })
                    }
                },
                uploadCover = { hash, bytes ->
                    withToken { token ->
                        oneDriveClient.uploadBinary(
                            accessToken = token,
                            fileName = coverFileName(hash, APP_FOLDER_COVER_PREFIX),
                            contentLength = bytes.size.toLong(),
                            inputStreamProvider = { ByteArrayInputStream(bytes) }
                        )
                    }
                },
                downloadCover = { _, remoteName, target ->
                    withToken { oneDriveClient.downloadBinary(it, remoteName, target) }
                },
                recordUpload = store::recordUpload,
                recordSync = store::recordSync
            )
        )
    }

    private suspend fun openWebDavChannel(): Result<CloudSyncChannel> {
        val config = webDavConfigStore.configFlow.first()
        if (!config.isValid) return Result.failure(RemoteBodyException("Incomplete WebDAV configuration"))
        return Result.success(
            CloudSyncChannel(
                label = "WebDAV",
                uploadText = { name, content -> webDavClient.uploadText(config, name, content) },
                downloadText = { name -> webDavClient.downloadText(config, name) },
                listRemoteCovers = {
                    webDavClient.listFiles(config, REMOTE_COVERS_DIR).map { names ->
                        mapCoverRefs(names, "", { it }, { "$REMOTE_COVERS_DIR/$it" })
                    }
                },
                uploadCover = { hash, bytes ->
                    webDavClient.uploadBinary(
                        config = config,
                        relativePath = "$REMOTE_COVERS_DIR/${coverFileName(hash)}",
                        contentLength = bytes.size.toLong(),
                        inputStreamProvider = { ByteArrayInputStream(bytes) }
                    )
                },
                downloadCover = { _, path, target -> webDavClient.downloadBinary(config, path, target) },
                recordUpload = webDavConfigStore::recordUpload,
                recordSync = webDavConfigStore::recordSync
            )
        )
    }

    private suspend fun openS3Channel(): Result<CloudSyncChannel> {
        val store = s3ConfigStore ?: return Result.failure(RemoteBodyException("S3 store unavailable"))
        val config = store.configFlow.first()
        if (!config.isValid) return Result.failure(RemoteBodyException("Incomplete S3 configuration"))
        return Result.success(
            CloudSyncChannel(
                label = "S3",
                uploadText = { name, content -> s3Client.uploadText(config, name, content) },
                downloadText = { name -> s3Client.downloadText(config, name) },
                listRemoteCovers = {
                    s3Client.listFiles(config, REMOTE_COVERS_DIR).map { names ->
                        mapCoverRefs(names, "", { it }, { "$REMOTE_COVERS_DIR/$it" })
                    }
                },
                uploadCover = { hash, bytes ->
                    s3Client.uploadBinary(config, "$REMOTE_COVERS_DIR/${coverFileName(hash)}", bytes)
                },
                downloadCover = { _, path, target -> s3Client.downloadBinary(config, path, target) },
                recordUpload = store::recordUpload,
                recordSync = store::recordSync
            )
        )
    }

    private fun coverFileName(hash: String, prefix: String = ""): String =
        "$prefix$hash.${BookStorageHelper.COVER_IMAGE_EXTENSION}"

    private inline fun <T> mapCoverRefs(
        items: Iterable<T>,
        prefix: String,
        nameOf: (T) -> String,
        refOf: (T) -> String
    ): Map<String, String> = buildMap {
        val suffix = ".${BookStorageHelper.COVER_IMAGE_EXTENSION}"
        for (item in items) {
            val name = nameOf(item)
            if (name.startsWith(prefix) && name.endsWith(suffix)) {
                val hash = name.substring(prefix.length, name.length - suffix.length)
                if (BookStorageHelper.isValidCoverHash(hash)) {
                    put(hash, refOf(item))
                }
            }
        }
    }
}
