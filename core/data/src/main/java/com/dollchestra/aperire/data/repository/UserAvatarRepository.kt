package com.dollchestra.aperire.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.graphics.scale
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.data.preferences.GoogleAccountStore
import com.dollchestra.aperire.data.preferences.OneDriveAccountStore
import com.dollchestra.aperire.data.remote.onedrive.OneDriveAuthManager
import com.dollchestra.aperire.data.remote.onedrive.OneDriveClient
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.system.AvatarSource
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import com.dollchestra.aperire.data.storage.lossyWebpCompressFormat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

private const val AVATAR_PREFS_NAME = "user_avatar_prefs"
private val Context.userAvatarDataStore by preferencesDataStore(name = AVATAR_PREFS_NAME)

/**
 * 用户头像本地沙盒 SSOT。
 *
 * 优先级恒定为：本地自定义头像 > 已登录 Google 账号离线缓存 > 已登录 OneDrive 账号离线缓存 > 默认占位。
 * 所有头像均归一化为 512x512 WebP 并以版本化文件名原子写入 `filesDir/avatars/`，
 * 确保离线可用且彻底规避 Coil 内存缓存命中旧图。
 */
class UserAvatarRepository(
    context: Context,
    private val googleAccountStore: GoogleAccountStore,
    httpClient: OkHttpClient,
    private val imageEncoder: AvatarImageEncoder = ImageDecoderAvatarEncoder(context.applicationContext),
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    autoSyncGoogleAvatar: Boolean = true,
    private val oneDriveAccountStore: OneDriveAccountStore? = null,
    private val oneDriveAuthManager: OneDriveAuthManager? = null,
    private val oneDriveClient: OneDriveClient = OneDriveClient()
) {
    private val context: Context = context.applicationContext
    private val avatarHttpClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(DOWNLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileMutationMutex = Mutex()

    private object Keys {
        val CUSTOM_AVATAR_PATH = stringPreferencesKey("custom_avatar_path")
        val GOOGLE_AVATAR_PATH = stringPreferencesKey("google_avatar_path")
        val GOOGLE_AVATAR_URL = stringPreferencesKey("google_avatar_url")
        val ONEDRIVE_AVATAR_PATH = stringPreferencesKey("onedrive_avatar_path")
        val ONEDRIVE_AVATAR_ACCOUNT = stringPreferencesKey("onedrive_avatar_account")
    }

    private data class StoredAvatarPaths(
        val customPath: String?,
        val googlePath: String?,
        val googleUrl: String?,
        val oneDrivePath: String?,
        val oneDriveAccount: String?
    )

    private val storedPathsFlow: Flow<StoredAvatarPaths> = context.userAvatarDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            StoredAvatarPaths(
                customPath = prefs[Keys.CUSTOM_AVATAR_PATH],
                googlePath = prefs[Keys.GOOGLE_AVATAR_PATH],
                googleUrl = prefs[Keys.GOOGLE_AVATAR_URL],
                oneDrivePath = prefs[Keys.ONEDRIVE_AVATAR_PATH],
                oneDriveAccount = prefs[Keys.ONEDRIVE_AVATAR_ACCOUNT]
            )
        }
        .distinctUntilChanged()

    private val oneDriveProfileFlow: Flow<OneDriveAccountProfile> =
        oneDriveAccountStore?.profileFlow ?: flowOf(OneDriveAccountProfile.DEFAULT)

    val avatarFlow: Flow<UserAvatar> = combine(
        storedPathsFlow,
        googleAccountStore.profileFlow,
        oneDriveProfileFlow
    ) { stored, googleProfile, oneDriveProfile ->
        val customPath = stored.customPath
        if (!customPath.isNullOrBlank() && resolveAvatarFile(customPath).isValidAvatarFile()) {
            return@combine UserAvatar(localPath = customPath, source = AvatarSource.Custom)
        }
        if (googleProfile.isConfigured) {
            val googlePath = stored.googlePath
            if (!googlePath.isNullOrBlank() && resolveAvatarFile(googlePath).isValidAvatarFile()) {
                return@combine UserAvatar(localPath = googlePath, source = AvatarSource.Google)
            }
        }
        if (oneDriveProfile.isConfigured) {
            val oneDrivePath = stored.oneDrivePath
            if (!oneDrivePath.isNullOrBlank() && resolveAvatarFile(oneDrivePath).isValidAvatarFile()) {
                return@combine UserAvatar(localPath = oneDrivePath, source = AvatarSource.OneDrive)
            }
        }
        UserAvatar.DEFAULT
    }
        .flowOn(Dispatchers.IO)
        .distinctUntilChanged()

    init {
        if (autoSyncGoogleAvatar) {
            syncScope.launch {
                googleAccountStore.profileFlow
                    .map { it.isConfigured to it.profilePictureUri }
                    .distinctUntilChanged()
                    .collect { (isConfigured, rawUrl) ->
                        runCatching {
                            syncGoogleAvatarInternal(isConfigured = isConfigured, rawRemoteUrl = rawUrl)
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                        }
                    }
            }
            if (oneDriveAccountStore != null && oneDriveAuthManager != null) {
                syncScope.launch {
                    oneDriveAccountStore.profileFlow
                        .map { it.isConfigured to it.accountFingerprint }
                        .distinctUntilChanged()
                        .collect { (isConfigured, fingerprint) ->
                            runCatching {
                                syncOneDriveAvatarInternal(
                                    isConfigured = isConfigured,
                                    accountFingerprint = fingerprint
                                )
                            }.onFailure { err ->
                                if (err is CancellationException) throw err
                            }
                        }
                }
            }
        }
    }

    suspend fun setCustomAvatar(sourceUri: Uri): Result<UserAvatar> = withContext(Dispatchers.IO) {
        runCatching {
            fileMutationMutex.withLock {
                val avatarsDir = ensureAvatarsDir()
                val fileName = "${CUSTOM_AVATAR_PREFIX}${nowMs()}.$AVATAR_EXTENSION"
                val relativePath = "$AVATARS_DIR/$fileName"
                val targetFile = File(avatarsDir, fileName)
                val stagingFile = File(avatarsDir, "$fileName${BookStorageHelper.TEMP_FILE_SUFFIX}")

                try {
                    imageEncoder.encodeUriToSquareWebp(sourceUri, stagingFile, AVATAR_TARGET_SIZE_PX)
                    if (!BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                        throw IOException("Failed to commit custom avatar file")
                    }
                } catch (t: Throwable) {
                    stagingFile.delete()
                    throw t
                }

                context.userAvatarDataStore.edit { prefs ->
                    prefs[Keys.CUSTOM_AVATAR_PATH] = relativePath
                }
                deleteFilesWithPrefix(avatarsDir, CUSTOM_AVATAR_PREFIX, keepFileName = fileName)

                UserAvatar(localPath = relativePath, source = AvatarSource.Custom)
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    suspend fun clearCustomAvatar(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            fileMutationMutex.withLock {
                context.userAvatarDataStore.edit { prefs ->
                    prefs.remove(Keys.CUSTOM_AVATAR_PATH)
                }
                deleteFilesWithPrefix(ensureAvatarsDir(), CUSTOM_AVATAR_PREFIX, keepFileName = null)
            }
            syncGoogleAvatarIfNeeded()
            syncOneDriveAvatarIfNeeded()
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    suspend fun syncOneDriveAvatarIfNeeded() {
        val store = oneDriveAccountStore ?: return
        if (oneDriveAuthManager == null) return
        withContext(Dispatchers.IO) {
            val profile = store.profileFlow.first()
            runCatching {
                syncOneDriveAvatarInternal(
                    isConfigured = profile.isConfigured,
                    accountFingerprint = profile.accountFingerprint
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }
        }
    }

    private suspend fun syncOneDriveAvatarInternal(
        isConfigured: Boolean,
        accountFingerprint: String
    ) {
        val auth = oneDriveAuthManager ?: return
        val store = oneDriveAccountStore ?: return
        if (!isConfigured || accountFingerprint.isBlank()) {
            fileMutationMutex.withLock {
                clearOneDriveAvatarLocked()
            }
            return
        }

        val currentStored = storedPathsFlow.first()
        if (currentStored.oneDriveAccount == accountFingerprint &&
            !currentStored.oneDrivePath.isNullOrBlank() &&
            resolveAvatarFile(currentStored.oneDrivePath).isValidAvatarFile()
        ) {
            return
        }

        val token = auth.getAccessToken(forceRefresh = false).getOrNull() ?: return
        val bytes = oneDriveClient.fetchUserPhotoBytes(token).getOrNull() ?: return

        fileMutationMutex.withLock {
            val latestProfile = store.profileFlow.first()
            if (!latestProfile.isConfigured || latestProfile.accountFingerprint != accountFingerprint) {
                return@withLock
            }

            val avatarsDir = ensureAvatarsDir()
            val accountHash = shortSha256(accountFingerprint)
            val fileName = "${ONEDRIVE_AVATAR_PREFIX}${accountHash}.$AVATAR_EXTENSION"
            val relativePath = "$AVATARS_DIR/$fileName"
            val targetFile = File(avatarsDir, fileName)
            val stagingFile = File(avatarsDir, "$fileName${BookStorageHelper.TEMP_FILE_SUFFIX}")

            try {
                imageEncoder.encodeBytesToSquareWebp(bytes, stagingFile, AVATAR_TARGET_SIZE_PX)
                if (!BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                    return@withLock
                }
            } catch (t: Throwable) {
                stagingFile.delete()
                if (t is CancellationException) throw t
                return@withLock
            }

            context.userAvatarDataStore.edit { prefs ->
                prefs[Keys.ONEDRIVE_AVATAR_PATH] = relativePath
                prefs[Keys.ONEDRIVE_AVATAR_ACCOUNT] = accountFingerprint
            }
            deleteFilesWithPrefix(avatarsDir, ONEDRIVE_AVATAR_PREFIX, keepFileName = fileName)
        }
    }

    private suspend fun clearOneDriveAvatarLocked() {
        context.userAvatarDataStore.edit { prefs ->
            prefs.remove(Keys.ONEDRIVE_AVATAR_PATH)
            prefs.remove(Keys.ONEDRIVE_AVATAR_ACCOUNT)
        }
        deleteFilesWithPrefix(ensureAvatarsDir(), ONEDRIVE_AVATAR_PREFIX, keepFileName = null)
    }

    suspend fun syncGoogleAvatarIfNeeded() {
        withContext(Dispatchers.IO) {
            val profile = googleAccountStore.profileFlow.first()
            runCatching {
                syncGoogleAvatarInternal(
                    isConfigured = profile.isConfigured,
                    rawRemoteUrl = profile.profilePictureUri
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
            }
        }
    }

    private suspend fun syncGoogleAvatarInternal(isConfigured: Boolean, rawRemoteUrl: String?) {
        val normalizedUrl = rawRemoteUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { normalizeGoogleAvatarUrl(it, AVATAR_TARGET_SIZE_PX) }

        if (!isConfigured || normalizedUrl == null) {
            fileMutationMutex.withLock {
                clearGoogleAvatarLocked()
            }
            return
        }

        val currentStored = storedPathsFlow.first()
        if (currentStored.googleUrl == normalizedUrl &&
            !currentStored.googlePath.isNullOrBlank() &&
            resolveAvatarFile(currentStored.googlePath).isValidAvatarFile()
        ) {
            return
        }

        val bytes = downloadAvatarBytes(normalizedUrl) ?: return

        fileMutationMutex.withLock {
            val latestProfile = googleAccountStore.profileFlow.first()
            val latestNormalized = latestProfile.profilePictureUri?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { normalizeGoogleAvatarUrl(it, AVATAR_TARGET_SIZE_PX) }
            if (!latestProfile.isConfigured || latestNormalized != normalizedUrl) {
                return@withLock
            }

            val avatarsDir = ensureAvatarsDir()
            val urlHash = shortSha256(normalizedUrl)
            val fileName = "${GOOGLE_AVATAR_PREFIX}${urlHash}.$AVATAR_EXTENSION"
            val relativePath = "$AVATARS_DIR/$fileName"
            val targetFile = File(avatarsDir, fileName)
            val stagingFile = File(avatarsDir, "$fileName${BookStorageHelper.TEMP_FILE_SUFFIX}")

            try {
                imageEncoder.encodeBytesToSquareWebp(bytes, stagingFile, AVATAR_TARGET_SIZE_PX)
                if (!BookStorageHelper.commitStagingFile(stagingFile, targetFile)) {
                    return@withLock
                }
            } catch (t: Throwable) {
                stagingFile.delete()
                if (t is CancellationException) throw t
                return@withLock
            }

            context.userAvatarDataStore.edit { prefs ->
                prefs[Keys.GOOGLE_AVATAR_PATH] = relativePath
                prefs[Keys.GOOGLE_AVATAR_URL] = normalizedUrl
            }
            deleteFilesWithPrefix(avatarsDir, GOOGLE_AVATAR_PREFIX, keepFileName = fileName)
        }
    }

    private suspend fun clearGoogleAvatarLocked() {
        context.userAvatarDataStore.edit { prefs ->
            prefs.remove(Keys.GOOGLE_AVATAR_PATH)
            prefs.remove(Keys.GOOGLE_AVATAR_URL)
        }
        deleteFilesWithPrefix(ensureAvatarsDir(), GOOGLE_AVATAR_PREFIX, keepFileName = null)
    }

    private fun downloadAvatarBytes(url: String): ByteArray? {
        val request = Request.Builder().url(url).get().build()
        return avatarHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val contentLength = body.contentLength()
            if (contentLength > MAX_REMOTE_AVATAR_BYTES) return null

            body.byteStream().use { input ->
                val buffer = ByteArray(8 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_REMOTE_AVATAR_BYTES) return null
                    out.write(buffer, 0, read)
                }
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
        }
    }

    private fun ensureAvatarsDir(): File =
        File(context.filesDir, AVATARS_DIR).apply { if (!exists()) mkdirs() }

    private fun resolveAvatarFile(relativePath: String): File =
        File(context.filesDir, relativePath)

    private fun File.isValidAvatarFile(): Boolean = isFile && length() > 0L

    private fun deleteFilesWithPrefix(dir: File, prefix: String, keepFileName: String?) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (!child.isFile) continue
            val name = child.name
            if (name.startsWith(prefix) && name != keepFileName) {
                child.delete()
            }
        }
    }

    companion object {
        const val AVATARS_DIR = "avatars"
        const val AVATAR_TARGET_SIZE_PX = 512

        private const val CUSTOM_AVATAR_PREFIX = "custom_"
        private const val GOOGLE_AVATAR_PREFIX = "google_"
        private const val ONEDRIVE_AVATAR_PREFIX = "onedrive_"
        private const val AVATAR_EXTENSION = "webp"
        private const val DOWNLOAD_TIMEOUT_SECONDS = 15L
        private const val MAX_REMOTE_AVATAR_BYTES = 8L * 1024L * 1024L

        private val GOOGLE_AVATAR_SIZE_REGEX = Regex("=s\\d+.*$")

        fun normalizeGoogleAvatarUrl(url: String, targetSizePx: Int = AVATAR_TARGET_SIZE_PX): String {
            if (!url.contains("googleusercontent.com")) return url
            return when {
                GOOGLE_AVATAR_SIZE_REGEX.containsMatchIn(url) ->
                    url.replace(GOOGLE_AVATAR_SIZE_REGEX, "=s$targetSizePx-c")
                !url.contains("=") ->
                    "$url=s$targetSizePx-c"
                else -> url
            }
        }

        @OptIn(ExperimentalStdlibApi::class)
        private fun shortSha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .toHexString()
                .take(12)
    }
}

interface AvatarImageEncoder {
    fun encodeUriToSquareWebp(sourceUri: Uri, outputFile: File, targetSizePx: Int)
    fun encodeBytesToSquareWebp(bytes: ByteArray, outputFile: File, targetSizePx: Int)
}

/**
 * 基于 Android 9+ `ImageDecoder` 的头像编码器：自动应用 EXIF 旋转、按短边预降采样防 OOM、
 * 居中裁切为 1:1 正方形并以 WebP Lossy 压缩落盘。
 */
private class ImageDecoderAvatarEncoder(
    private val context: Context
) : AvatarImageEncoder {

    override fun encodeUriToSquareWebp(sourceUri: Uri, outputFile: File, targetSizePx: Int) {
        val source = ImageDecoder.createSource(context.contentResolver, sourceUri)
        decodeAndWriteSquareWebp(source, outputFile, targetSizePx)
    }

    override fun encodeBytesToSquareWebp(bytes: ByteArray, outputFile: File, targetSizePx: Int) {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        decodeAndWriteSquareWebp(source, outputFile, targetSizePx)
    }

    private fun decodeAndWriteSquareWebp(
        source: ImageDecoder.Source,
        outputFile: File,
        targetSizePx: Int
    ) {
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val srcWidth = info.size.width
            val srcHeight = info.size.height
            val shortEdge = min(srcWidth, srcHeight)
            if (shortEdge > targetSizePx) {
                val scale = targetSizePx.toFloat() / shortEdge.toFloat()
                decoder.setTargetSize(
                    (srcWidth * scale).roundToInt().coerceAtLeast(1),
                    (srcHeight * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }

        val square = cropCenterSquare(decoded, targetSizePx)
        try {
            FileOutputStream(outputFile).use { stream ->
                val ok = square.compress(lossyWebpCompressFormat, WEBP_QUALITY, stream)
                if (!ok) throw IOException("Failed to encode avatar as WebP")
            }
        } finally {
            if (square !== decoded) {
                square.recycle()
            }
            decoded.recycle()
        }
    }

    private fun cropCenterSquare(source: Bitmap, maxEdgePx: Int): Bitmap {
        val edge = min(source.width, source.height).coerceAtLeast(1)
        val left = (source.width - edge) / 2
        val top = (source.height - edge) / 2
        val cropped = if (source.width == edge && source.height == edge) {
            source
        } else {
            Bitmap.createBitmap(source, left, top, edge, edge)
        }
        if (edge <= maxEdgePx) return cropped
        val scaled = cropped.scale(maxEdgePx, maxEdgePx)
        if (cropped !== source) {
            cropped.recycle()
        }
        return scaled
    }

    private companion object {
        const val WEBP_QUALITY = 88
    }
}
