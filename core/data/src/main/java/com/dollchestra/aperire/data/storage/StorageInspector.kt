package com.dollchestra.aperire.data.storage

import android.content.Context
import com.dollchestra.aperire.data.extension.repo.ExtensionRepositoryManager
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.remote.transfer.CloudScanCacheStore
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.UserAvatarRepository
import com.dollchestra.aperire.domain.system.OrphanCoverCleanupResult
import com.dollchestra.aperire.domain.system.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 物理磁盘五分类占用测量与联动清理服务。
 *
 * 采用单次分区遍历 `filesDir` + 兜底归类策略，保证应用持久化目录无漏算黑洞；
 * 清理动作与内存缓存、Room 索引及 Coil DiskCache 保持联动一致。
 */
open class StorageInspector(
    private val context: Context,
    private val bookRepository: BookRepository? = null,
    private val onlineChapterAssetLoaderProvider: (() -> OnlineChapterAssetLoader)? = null,
    private val onClearCloudScanCache: (() -> Unit)? = null,
    private val onClearImageDiskCache: (() -> File?)? = null,
) {

    open suspend fun queryStorageBreakdown(): StorageBreakdown = withContext(Dispatchers.IO) {
        var bookBytes = 0L
        var onlineCacheBytes = 0L
        var resourceBytes = 0L
        var appDataBytes = 0L
        var temporaryCacheBytes = calculatePathSize(context.cacheDir)

        context.filesDir.listFiles()?.forEach { entry ->
            when (entry.name) {
                BookStorageHelper.SANDBOX_BOOKS_DIR -> {
                    bookBytes += calculatePathSize(entry)
                }
                BookStorageHelper.COVERS_DIR,
                ReaderResourceStorage.FONTS_DIR,
                ReaderResourceStorage.CUSTOM_CSS_FILE_NAME,
                UserAvatarRepository.AVATARS_DIR -> {
                    resourceBytes += calculatePathSize(entry)
                }
                CloudScanCacheStore.BASE_DIR_NAME -> {
                    temporaryCacheBytes += calculatePathSize(entry)
                }
                ExtensionRepositoryManager.EXTENSIONS_ROOT_DIR -> {
                    val (extOnlineBytes, extAppBytes) = measureExtensionsDirectory(entry)
                    onlineCacheBytes += extOnlineBytes
                    appDataBytes += extAppBytes
                }
                else -> {
                    appDataBytes += calculatePathSize(entry)
                }
            }
        }

        val databasesDir = context.getDatabasePath(DATABASE_NAME).parentFile
        appDataBytes += calculatePathSize(databasesDir)

        val sharedPrefsDir = context.filesDir.parentFile?.let { File(it, SHARED_PREFS_DIR) }
        appDataBytes += calculatePathSize(sharedPrefsDir)

        StorageBreakdown(
            bookBytes = bookBytes,
            onlineCacheBytes = onlineCacheBytes,
            resourceBytes = resourceBytes,
            appDataBytes = appDataBytes,
            temporaryCacheBytes = temporaryCacheBytes,
        )
    }

    /**
     * 清理全部可安全重建的临时缓存（`cacheDir`、Coil 磁盘缓存与云盘扫描索引）。
     * 不触碰 `codeCacheDir`，确保清理结果与 [StorageBreakdown.temporaryCacheBytes] 口径一致。
     */
    open suspend fun clearTemporaryCache(): Long = withContext(Dispatchers.IO) {
        val cacheDir = context.cacheDir
        val cloudScanCacheDir = File(context.filesDir, CloudScanCacheStore.BASE_DIR_NAME)
        val before = calculatePathSize(cacheDir) + calculatePathSize(cloudScanCacheDir)

        onClearCloudScanCache?.invoke()
        deleteDirectoryContents(cloudScanCacheDir)

        val excludedCoilDir = if (cacheDir.listFiles()?.any { it.isDirectory } == true) {
            onClearImageDiskCache?.invoke()
        } else {
            null
        }

        deleteDirectoryContents(cacheDir, excludedCanonicalDir = excludedCoilDir)

        val after = calculatePathSize(cacheDir) + calculatePathSize(cloudScanCacheDir)
        (before - after).coerceAtLeast(0L)
    }

    /**
     * 清理已入库在线书的持久化章节与插图缓存，保留书架绑定关系与阅读进度。
     */
    open suspend fun clearOnlineReadingCache(): Long = withContext(Dispatchers.IO) {
        val loader = onlineChapterAssetLoaderProvider?.invoke()
        if (loader != null) {
            return@withContext loader.clearAllPersistentCaches()
        }
        val chaptersRoot = File(context.filesDir, OnlineChapterAssetLoader.CHAPTER_CACHE_ROOT)
        val imagesRoot = File(context.filesDir, OnlineChapterAssetLoader.IMAGE_CACHE_ROOT)
        val before = calculatePathSize(chaptersRoot) + calculatePathSize(imagesRoot)
        deleteDirectoryContents(chaptersRoot)
        deleteDirectoryContents(imagesRoot)
        val after = calculatePathSize(chaptersRoot) + calculatePathSize(imagesRoot)
        (before - after).coerceAtLeast(0L)
    }

    open suspend fun cleanOrphanCovers(): OrphanCoverCleanupResult {
        val repo = bookRepository ?: error("BookRepository is required for cleanOrphanCovers")
        return cleanOrphanCovers(repo)
    }

    suspend fun cleanOrphanCovers(bookRepository: BookRepository): OrphanCoverCleanupResult {
        val refs = bookRepository.getAllCoverRefs()
        val activeHashes = refs.mapNotNull { it.coverHash?.takeIf(String::isNotBlank) }.toSet()
        val activeCovers = refs.mapNotNull { it.coverPath?.takeIf(String::isNotEmpty) }.toSet()
        return cleanOrphanCovers(activeHashes, activeCovers)
    }

    suspend fun cleanOrphanCovers(
        activeCoverKeys: Set<String>,
        activeCoverFileNames: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        staleTempThresholdMs: Long = DEFAULT_STALE_TEMP_THRESHOLD_MS,
    ): OrphanCoverCleanupResult = withContext(Dispatchers.IO) {
        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR)
        if (!coversDir.exists() || !coversDir.isDirectory) {
            return@withContext OrphanCoverCleanupResult()
        }

        val coverEntries = coversDir.listFiles() ?: return@withContext OrphanCoverCleanupResult()
        val protectedFileNames = activeCoverFileNames
            .mapNotNull { it.substringAfterLast('/').takeIf { name -> name.isNotEmpty() } }
            .toSet()
        var deletedCount = 0
        var freedBytes = 0L

        for (entry in coverEntries) {
            if (entry.isDirectory) {
                if (entry.listFiles()?.isEmpty() == true) {
                    entry.delete()
                }
            } else if (isDeletableOrphanCover(entry, protectedFileNames, activeCoverKeys, nowMs, staleTempThresholdMs)) {
                val fileSize = entry.length()
                if (entry.delete()) {
                    deletedCount++
                    freedBytes += fileSize
                }
            }
        }
        OrphanCoverCleanupResult(deletedCount = deletedCount, freedBytes = freedBytes)
    }

    private fun isDeletableOrphanCover(
        entry: File,
        protectedFileNames: Set<String>,
        activeCoverKeys: Set<String>,
        nowMs: Long,
        staleTempThresholdMs: Long,
    ): Boolean {
        val fileName = entry.name
        return when {
            !entry.isFile || fileName.startsWith(".") -> false
            fileName.endsWith(BookStorageHelper.TEMP_FILE_SUFFIX, ignoreCase = true) ->
                nowMs - entry.lastModified() >= staleTempThresholdMs
            else -> fileName !in protectedFileNames && entry.nameWithoutExtension !in activeCoverKeys
        }
    }

    private fun measureExtensionsDirectory(extensionsDir: File): Pair<Long, Long> {
        if (!extensionsDir.exists()) return 0L to 0L
        if (extensionsDir.isFile) return 0L to extensionsDir.length()

        var onlineBytes = 0L
        var appBytes = 0L
        extensionsDir.listFiles()?.forEach { child ->
            val size = calculatePathSize(child)
            if (child.name == ONLINE_CHAPTERS_SUBDIR || child.name == ONLINE_IMAGES_SUBDIR) {
                onlineBytes += size
            } else {
                appBytes += size
            }
        }
        return onlineBytes to appBytes
    }

    private fun calculatePathSize(path: File?): Long {
        if (path == null || !path.exists()) return 0L
        if (path.isFile) return path.length()
        var size = 0L
        val children = path.listFiles() ?: return 0L
        for (child in children) {
            size += if (child.isDirectory) calculatePathSize(child) else child.length()
        }
        return size
    }

    private fun deleteDirectoryContents(
        dir: File?,
        excludedCanonicalDir: File? = null,
    ) {
        if (dir == null || !dir.exists() || !dir.isDirectory) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (excludedCanonicalDir != null && runCatching { child.canonicalFile == excludedCanonicalDir }.getOrDefault(false)) {
                continue
            }
            if (child.isDirectory) {
                deleteDirectoryContents(child, excludedCanonicalDir)
            }
            runCatching { child.delete() }
        }
    }

    private companion object {
        const val DATABASE_NAME = "aperire.db"
        const val SHARED_PREFS_DIR = "shared_prefs"
        const val DEFAULT_STALE_TEMP_THRESHOLD_MS = 60L * 60L * 1000L
        val ONLINE_CHAPTERS_SUBDIR = OnlineChapterAssetLoader.CHAPTER_CACHE_ROOT.substringAfterLast('/')
        val ONLINE_IMAGES_SUBDIR = OnlineChapterAssetLoader.IMAGE_CACHE_ROOT.substringAfterLast('/')
    }
}
