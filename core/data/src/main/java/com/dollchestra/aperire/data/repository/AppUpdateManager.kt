package com.dollchestra.aperire.data.repository

import android.content.Context
import android.os.Build
import android.util.Log
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.UpdateSettingsStore
import com.dollchestra.aperire.domain.system.UpdateChannel
import com.dollchestra.aperire.domain.system.UpdateSettings
import com.dollchestra.aperire.domain.system.VersionMath
import java.io.File
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val release: RemoteRelease) : UpdateCheckState
    data class Downloading(
        val release: RemoteRelease,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateCheckState
    data class ReadyToInstall(
        val release: RemoteRelease,
        val apkPath: String,
    ) : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object Failed : UpdateCheckState
}

fun UpdateCheckState.releaseOrNull(): RemoteRelease? = when (this) {
    is UpdateCheckState.Available -> release
    is UpdateCheckState.Downloading -> release
    is UpdateCheckState.ReadyToInstall -> release
    else -> null
}

enum class UpdateSheetTrigger {
    AutoPrompt,
    Manual,
}

data class AppUpdateState(
    val isNightlyBuild: Boolean = AppDataRegistry.config.isNightly,
    val updateChannel: UpdateChannel = if (AppDataRegistry.config.isNightly) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
    val autoCheckEnabled: Boolean = true,
    val checkState: UpdateCheckState = UpdateCheckState.Idle,
    val activeSheetTrigger: UpdateSheetTrigger? = null,
    val pendingAutoPromptReleaseKey: String? = null,
)

enum class AppUpdateMessage {
    UpToDate,
    CheckFailed,
    DownloadFailed,
}

sealed interface AppUpdateEvent {
    data class OpenUrl(val url: String) : AppUpdateEvent
    data class InstallApk(val apkPath: String) : AppUpdateEvent
    data class ShowToast(val message: AppUpdateMessage) : AppUpdateEvent
}

class AppUpdateManager(
    context: Context,
    private val updateRepository: AppUpdateRepository,
    private val updateSettingsStore: UpdateSettingsStore,
    private val isNightlyBuild: Boolean = AppDataRegistry.config.isNightly,
    private val installedVersionName: String = AppDataRegistry.config.versionName,
    private val installedVersionCode: Long = AppDataRegistry.config.versionCode,
    private val supportedAbisProvider: () -> List<String> = { Build.SUPPORTED_ABIS.toList() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val updatesDirProvider: () -> File = { File(context.applicationContext.cacheDir, APP_UPDATES_DIR_NAME) },
    private val apkVerifier: (File) -> Result<Unit> = { apkFile ->
        AppUpdateRepository.verifyDownloadedApk(context.applicationContext, apkFile)
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _state = MutableStateFlow(
        AppUpdateState(
            isNightlyBuild = isNightlyBuild,
            updateChannel = if (isNightlyBuild) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private val _events = Channel<AppUpdateEvent>(Channel.BUFFERED)
    val events: Flow<AppUpdateEvent> = _events.receiveAsFlow()

    private val checkMutex = Mutex()
    private var checkUpdateJob: Job? = null
    private var downloadJob: Job? = null
    private var sessionDismissedReleaseKey: String? = null
    private var skippedReleaseKey: String? = null
    private var isForeground: Boolean = false
    private var foregroundLoopJob: Job? = null
    private var channelEpoch: Long = 0L

    init {
        scope.launch {
            updateSettingsStore.settingsFlow.collect { settings ->
                skippedReleaseKey = settings.skippedReleaseKey
                _state.update { current ->
                    val resolvedChannel = settings.effectiveChannel(isNightlyBuild)
                    val nextPending = if (settings.autoCheckEnabled) {
                        current.pendingAutoPromptReleaseKey?.takeUnless(settings::isReleaseSkipped)
                    } else {
                        null
                    }
                    if (
                        current.updateChannel == resolvedChannel &&
                        current.autoCheckEnabled == settings.autoCheckEnabled &&
                        current.pendingAutoPromptReleaseKey == nextPending
                    ) {
                        current
                    } else {
                        current.copy(
                            updateChannel = resolvedChannel,
                            autoCheckEnabled = settings.autoCheckEnabled,
                            pendingAutoPromptReleaseKey = nextPending,
                        )
                    }
                }
            }
        }
    }

    fun onAppForeground() {
        if (isForeground) return
        isForeground = true
        restartForegroundLoop()
    }

    fun onAppBackground() {
        isForeground = false
        foregroundLoopJob?.cancel()
        foregroundLoopJob = null
    }

    private fun restartForegroundLoop() {
        foregroundLoopJob?.cancel()
        foregroundLoopJob = null
        if (!isForeground) return
        foregroundLoopJob = scope.launch {
            while (isActive && isForeground) {
                val settings = updateSettingsStore.settingsFlow.first()
                if (!settings.autoCheckEnabled) return@launch
                val nowMs = clockMs()
                if (settings.isAutoCheckDue(nowMs, isNightlyBuild)) {
                    checkForUpdatesIfDue()?.join()
                }
                val afterMs = clockMs()
                val latestSettings = updateSettingsStore.settingsFlow.first()
                val nextAtMs = latestSettings.nextAutoCheckAtMs(afterMs, isNightlyBuild)
                val delayMs = (nextAtMs - afterMs).coerceIn(
                    MIN_FOREGROUND_DELAY_MS,
                    MAX_FOREGROUND_DELAY_MS,
                )
                delay(delayMs)
            }
        }
    }

    fun selectUpdateChannel(channel: UpdateChannel) {
        if (isNightlyBuild || channel == UpdateChannel.NIGHTLY) return
        if (_state.value.updateChannel == channel) return
        resetForChannelSwitch(channel)
        scope.launch {
            updateSettingsStore.updateChannel(channel)
        }
    }

    private fun resetForChannelSwitch(channel: UpdateChannel) {
        channelEpoch += 1L
        checkUpdateJob?.cancel()
        checkUpdateJob = null
        sessionDismissedReleaseKey = null
        skippedReleaseKey = null
        _state.update { current ->
            val isDownloading = current.checkState is UpdateCheckState.Downloading
            current.copy(
                updateChannel = channel,
                checkState = if (isDownloading) current.checkState else UpdateCheckState.Idle,
                activeSheetTrigger = if (isDownloading) current.activeSheetTrigger else null,
                pendingAutoPromptReleaseKey = null,
            )
        }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        if (_state.value.autoCheckEnabled == enabled) return
        _state.update { current ->
            current.copy(
                autoCheckEnabled = enabled,
                pendingAutoPromptReleaseKey = if (enabled) current.pendingAutoPromptReleaseKey else null,
            )
        }
        scope.launch {
            updateSettingsStore.setAutoCheckEnabled(enabled)
            if (enabled) {
                checkForUpdatesIfDue()
                restartForegroundLoop()
            } else {
                onDisableAutoCheck()
            }
        }
    }

    private fun onDisableAutoCheck() {
        foregroundLoopJob?.cancel()
        foregroundLoopJob = null
    }

    fun checkForUpdatesIfDue(): Job? {
        if (!_state.value.autoCheckEnabled) return null
        when (_state.value.checkState) {
            is UpdateCheckState.Downloading,
            is UpdateCheckState.ReadyToInstall -> return null
            else -> Unit
        }
        checkUpdateJob?.let { if (it.isActive) return it }

        val startEpoch = channelEpoch
        val job = scope.launch {
            checkMutex.withLock {
                runAutoCheck(startEpoch)
            }
        }
        checkUpdateJob = job
        job.invokeOnCompletion {
            if (checkUpdateJob === job) checkUpdateJob = null
        }
        return job
    }

    private suspend fun runAutoCheck(startEpoch: Long) {
        val settings = updateSettingsStore.settingsFlow.first()
        val nowMs = clockMs()
        if (channelEpoch != startEpoch || !settings.isAutoCheckDue(nowMs, isNightlyBuild)) return
        val channel = settings.effectiveChannel(isNightlyBuild)
        fetchWithCache(channel)
            .onSuccess { release -> applyRemoteRelease(release) }
            .onFailure { error ->
                val nextBackoffMs = computeFailureBackoffMs(error, settings.autoCheckFailureCount, clockMs())
                updateSettingsStore.recordAutoCheckFailure(
                    backoffUntilMs = nextBackoffMs,
                    failureCount = settings.autoCheckFailureCount + 1,
                )
            }
    }

    private suspend fun fetchWithCache(channel: UpdateChannel): Result<RemoteRelease?> {
        val cached = updateSettingsStore.getCachedReleaseEtag()
        val result = updateRepository.checkLatestRelease(
            channel = channel,
            supportedAbis = supportedAbisProvider(),
            etag = cached.etag,
            cachedBody = cached.releaseJson,
        )
        result.onSuccess { checkResult ->
            updateSettingsStore.recordAutoCheckSuccess(
                timestampMs = clockMs(),
                etag = checkResult.etag,
                cachedReleaseJson = checkResult.rawBody ?: checkResult.release?.let(::serializeReleaseCache),
            )
        }
        return result.map { it.release }
    }

    fun checkForUpdatesManually(): Job? {
        when (_state.value.checkState) {
            is UpdateCheckState.Available,
            is UpdateCheckState.Downloading,
            is UpdateCheckState.ReadyToInstall -> {
                _state.update {
                    it.copy(
                        activeSheetTrigger = UpdateSheetTrigger.Manual,
                        pendingAutoPromptReleaseKey = null,
                    )
                }
                return null
            }
            is UpdateCheckState.Checking -> return checkUpdateJob
            UpdateCheckState.Idle,
            UpdateCheckState.UpToDate,
            UpdateCheckState.Failed -> Unit
        }
        checkUpdateJob?.cancel()
        checkUpdateJob = null

        val startEpoch = channelEpoch
        _state.update {
            it.copy(
                checkState = UpdateCheckState.Checking,
                pendingAutoPromptReleaseKey = null,
            )
        }

        val job = scope.launch {
            try {
                checkMutex.withLock {
                    if (channelEpoch != startEpoch) return@withLock
                    val channel = updateSettingsStore.settingsFlow.first().effectiveChannel(isNightlyBuild)
                    fetchWithCache(channel)
                        .onSuccess { release ->
                            if (release != null && isReleaseNewer(release)) {
                                _state.update {
                                    it.copy(
                                        checkState = UpdateCheckState.Available(release),
                                        activeSheetTrigger = UpdateSheetTrigger.Manual,
                                        pendingAutoPromptReleaseKey = null,
                                    )
                                }
                            } else {
                                _state.update {
                                    val keep = it.checkState is UpdateCheckState.Downloading ||
                                        it.checkState is UpdateCheckState.ReadyToInstall
                                    it.copy(checkState = if (keep) it.checkState else UpdateCheckState.UpToDate)
                                }
                                _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.UpToDate))
                            }
                        }
                        .onFailure {
                            _state.update { state ->
                                val keep = state.checkState is UpdateCheckState.Downloading ||
                                    state.checkState is UpdateCheckState.ReadyToInstall ||
                                    state.checkState is UpdateCheckState.Available
                                state.copy(checkState = if (keep) state.checkState else UpdateCheckState.Failed)
                            }
                            _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.CheckFailed))
                        }
                }
            } finally {
                if (checkUpdateJob?.isActive != true) checkUpdateJob = null
            }
        }
        checkUpdateJob = job
        job.invokeOnCompletion {
            if (checkUpdateJob === job) checkUpdateJob = null
        }
        return job
    }

    private fun applyRemoteRelease(release: RemoteRelease?) {
        val current = _state.value
        val currentRelease = current.checkState.releaseOrNull()
        val candidate = release?.takeIf(::isReleaseNewer)

        if (candidate == null) {
            if (currentRelease != null && current.checkState !is UpdateCheckState.Available) {
                // A download is in flight or finished; keep it untouched.
                return
            }
            _state.update { it.copy(checkState = UpdateCheckState.UpToDate) }
            return
        }

        val candidateKey = candidate.updateIdentityKey
        val isNewerThanDisplayed = currentRelease != null && isReleaseStrictlyNewer(candidate, currentRelease)
        val isSkipped = skippedReleaseKey == candidateKey
        val isDismissedThisSession = sessionDismissedReleaseKey == candidateKey && !isNewerThanDisplayed
        val alreadyKnownSameRelease = currentRelease?.updateIdentityKey == candidateKey

        _state.update { state ->
            val keepDownloadState = state.checkState is UpdateCheckState.Downloading ||
                state.checkState is UpdateCheckState.ReadyToInstall
            val nextPending = when {
                isSkipped || isDismissedThisSession -> null
                state.activeSheetTrigger != null -> state.pendingAutoPromptReleaseKey ?: candidateKey
                isNewerThanDisplayed -> candidateKey
                alreadyKnownSameRelease -> state.pendingAutoPromptReleaseKey
                else -> candidateKey
            }
            state.copy(
                checkState = if (keepDownloadState) state.checkState else UpdateCheckState.Available(candidate),
                pendingAutoPromptReleaseKey = nextPending,
            )
        }
    }

    fun presentPendingAutoPromptIfEligible() {
        _state.update { current ->
            val pendingKey = current.pendingAutoPromptReleaseKey ?: return@update current
            if (current.activeSheetTrigger != null) return@update current
            val release = current.checkState.releaseOrNull()
            if (release == null || release.updateIdentityKey != pendingKey) {
                return@update current.copy(pendingAutoPromptReleaseKey = null)
            }
            current.copy(
                activeSheetTrigger = UpdateSheetTrigger.AutoPrompt,
                pendingAutoPromptReleaseKey = null,
            )
        }
    }

    fun dismissUpdateSheet() {
        val current = _state.value
        if (current.checkState is UpdateCheckState.Downloading) return
        if (current.activeSheetTrigger == UpdateSheetTrigger.AutoPrompt) {
            sessionDismissedReleaseKey = current.checkState.releaseOrNull()?.updateIdentityKey
        }
        _state.update {
            it.copy(
                activeSheetTrigger = null,
                pendingAutoPromptReleaseKey = null,
            )
        }
    }

    fun skipCurrentRelease(): Job? {
        val current = _state.value
        if (current.checkState is UpdateCheckState.Downloading) return null
        val releaseKey = current.checkState.releaseOrNull()?.updateIdentityKey ?: return null
        sessionDismissedReleaseKey = releaseKey
        skippedReleaseKey = releaseKey
        _state.update {
            it.copy(
                activeSheetTrigger = null,
                pendingAutoPromptReleaseKey = null,
            )
        }
        return scope.launch {
            updateSettingsStore.setSkippedReleaseKey(releaseKey)
        }
    }

    fun startOrResumeInstall() {
        when (val current = _state.value.checkState) {
            is UpdateCheckState.ReadyToInstall -> {
                scope.launch {
                    val exists = withContext(Dispatchers.IO) { File(current.apkPath).isFile }
                    if (exists) {
                        _events.send(AppUpdateEvent.InstallApk(current.apkPath))
                    } else {
                        beginApkDownload(current.release)
                    }
                }
            }
            is UpdateCheckState.Available -> beginApkDownload(current.release)
            else -> Unit
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update { current ->
            val state = current.checkState
            if (state is UpdateCheckState.Downloading) {
                current.copy(checkState = UpdateCheckState.Available(state.release))
            } else {
                current
            }
        }
    }

    private fun computeFailureBackoffMs(error: Throwable, failureCount: Int, nowMs: Long): Long {
        if (error is UpdateRateLimitException) {
            val suggested = listOfNotNull(
                error.retryAfterMs?.let { nowMs + it },
                error.resetAtMs,
            ).maxOrNull()
            return suggested ?: (nowMs + MIN_RATE_LIMIT_BACKOFF_MS)
        }
        val multiplier = 1L shl failureCount.coerceIn(0, MAX_FAILURE_SHIFT)
        val backoff = min(FAILED_AUTO_CHECK_MAX_BACKOFF_MS, FAILED_AUTO_CHECK_INITIAL_BACKOFF_MS * multiplier)
        return nowMs + backoff
    }

    private fun isReleaseNewer(release: RemoteRelease): Boolean = VersionMath.isUpdateAvailable(
        remoteTag = release.tagName,
        currentVersion = installedVersionName,
        remoteVersionCode = release.versionCode,
        currentVersionCode = installedVersionCode,
    )

    private fun isReleaseStrictlyNewer(candidate: RemoteRelease, current: RemoteRelease): Boolean {
        if (VersionMath.isNightlyTag(candidate.tagName)) {
            val candidateCode = candidate.versionCode ?: return false
            val currentCode = current.versionCode ?: return true
            return candidateCode > currentCode
        }
        return VersionMath.compareVersions(candidate.tagName, current.tagName) > 0
    }

    private fun serializeReleaseCache(release: RemoteRelease): String = JSONObject()
        .put("tag_name", release.tagName)
        .put("name", release.name)
        .put("body", release.body)
        .put("published_at", release.publishedAt)
        .put("html_url", release.htmlUrl)
        .put("prerelease", release.isPrerelease)
        .toString()

    private fun beginApkDownload(release: RemoteRelease) {
        val asset = release.apkAsset
        if (asset == null) {
            scope.launch { _events.send(AppUpdateEvent.OpenUrl(release.htmlUrl)) }
            return
        }
        if (downloadJob?.isActive == true) return

        val updatesDir = updatesDirProvider()
        _state.update { current ->
            current.copy(
                checkState = UpdateCheckState.Downloading(
                    release = release,
                    downloadedBytes = 0L,
                    totalBytes = asset.sizeBytes,
                ),
                activeSheetTrigger = current.activeSheetTrigger ?: UpdateSheetTrigger.Manual,
            )
        }

        downloadJob = scope.launch {
            try {
                val result = updateRepository.downloadApk(
                    asset = asset,
                    updatesDir = updatesDir,
                    onProgress = { downloaded, total ->
                        _state.update { current ->
                            if (current.checkState is UpdateCheckState.Downloading) {
                                current.copy(
                                    checkState = UpdateCheckState.Downloading(
                                        release = release,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    },
                )
                result.onSuccess { apkFile ->
                    val verifyResult = withContext(Dispatchers.IO) {
                        apkVerifier(apkFile).also { res ->
                            if (res.isFailure) apkFile.delete()
                        }
                    }
                    if (verifyResult.isFailure) {
                        Log.w(TAG, "APK signature or version verification failed", verifyResult.exceptionOrNull())
                        _state.update { it.copy(checkState = UpdateCheckState.Available(release)) }
                        _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.DownloadFailed))
                        return@onSuccess
                    }
                    _state.update {
                        it.copy(checkState = UpdateCheckState.ReadyToInstall(release, apkFile.absolutePath))
                    }
                    _events.send(AppUpdateEvent.InstallApk(apkFile.absolutePath))
                }.onFailure { e ->
                    Log.w(TAG, "APK download failed", e)
                    _state.update { it.copy(checkState = UpdateCheckState.Available(release)) }
                    _events.send(AppUpdateEvent.ShowToast(AppUpdateMessage.DownloadFailed))
                }
            } finally {
                downloadJob = null
            }
        }
    }

    private companion object {
        const val TAG = "AppUpdateManager"
        const val APP_UPDATES_DIR_NAME = "app_updates"
        const val FAILED_AUTO_CHECK_INITIAL_BACKOFF_MS = 15L * 60L * 1_000L
        const val FAILED_AUTO_CHECK_MAX_BACKOFF_MS = 2L * 60L * 60L * 1_000L
        const val MIN_RATE_LIMIT_BACKOFF_MS = 60L * 60L * 1_000L
        const val MIN_FOREGROUND_DELAY_MS = 30L * 1_000L
        const val MAX_FOREGROUND_DELAY_MS = 12L * 60L * 60L * 1_000L
        const val MAX_FAILURE_SHIFT = 4
    }
}
