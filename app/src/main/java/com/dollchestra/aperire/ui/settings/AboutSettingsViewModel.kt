package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.BuildConfig
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.AppUpdateManager
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.data.repository.RemoteRelease
import com.dollchestra.aperire.data.repository.UpdateCheckState
import com.dollchestra.aperire.domain.system.UpdateChannel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LegalDocumentType(
    @get:StringRes val titleRes: Int,
    val assetPath: String,
    val fallbackUrl: String,
    val isMarkdown: Boolean,
) {
    ProjectLicense(
        titleRes = R.string.about_project_license,
        assetPath = "legal/LICENSE",
        fallbackUrl = AppUpdateRepository.GITHUB_LICENSE,
        isMarkdown = false,
    ),
    PrivacyPolicy(
        titleRes = R.string.about_privacy_policy,
        assetPath = "legal/PRIVACY.md",
        fallbackUrl = AppUpdateRepository.GITHUB_PRIVACY_POLICY,
        isMarkdown = true,
    ),
}

sealed interface SheetLoadState<out T> {
    data object Loading : SheetLoadState<Nothing>
    data class Loaded<T>(val data: T) : SheetLoadState<T>
    data object Error : SheetLoadState<Nothing>
}

sealed interface AboutSheetState {
    data object None : AboutSheetState
    data class Changelog(val state: SheetLoadState<List<RemoteRelease>>) : AboutSheetState
    data class LegalDocument(
        val document: LegalDocumentType,
        val state: SheetLoadState<String>,
    ) : AboutSheetState
}

data class AboutUiState(
    val versionName: String = BuildConfig.VERSION_NAME,
    val versionCode: Long = BuildConfig.VERSION_CODE.toLong(),
    val isNightlyBuild: Boolean = BuildConfig.IS_NIGHTLY,
    val updateChannel: UpdateChannel = if (BuildConfig.IS_NIGHTLY) UpdateChannel.NIGHTLY else UpdateChannel.STABLE,
    val autoCheckUpdates: Boolean = true,
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val activeSheet: AboutSheetState = AboutSheetState.None,
)

class AboutSettingsViewModel @JvmOverloads constructor(
    application: Application,
    private val updateRepository: AppUpdateRepository = AppDataRegistry.appUpdateRepository(application),
    private val updateManager: AppUpdateManager = AppDataRegistry.appUpdateManager(application),
    private val isNightlyBuild: Boolean = BuildConfig.IS_NIGHTLY,
    private val installedVersionName: String = BuildConfig.VERSION_NAME,
    private val installedVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        AboutUiState(
            versionName = installedVersionName,
            versionCode = installedVersionCode,
            isNightlyBuild = isNightlyBuild,
            updateChannel = updateManager.state.value.updateChannel,
            autoCheckUpdates = updateManager.state.value.autoCheckEnabled,
            updateState = updateManager.state.value.checkState,
        )
    )
    val uiState: StateFlow<AboutUiState> = _uiState.asStateFlow()

    private var changelogJob: Job? = null
    private var legalDocJob: Job? = null
    private var cachedReleases: List<RemoteRelease>? = null
    private val cachedLegalDocuments = mutableMapOf<LegalDocumentType, String>()

    init {
        viewModelScope.launch {
            updateManager.state.collect { appUpdate ->
                _uiState.update { current ->
                    if (
                        current.updateChannel == appUpdate.updateChannel &&
                        current.autoCheckUpdates == appUpdate.autoCheckEnabled &&
                        current.updateState == appUpdate.checkState
                    ) {
                        current
                    } else {
                        current.copy(
                            updateChannel = appUpdate.updateChannel,
                            autoCheckUpdates = appUpdate.autoCheckEnabled,
                            updateState = appUpdate.checkState,
                        )
                    }
                }
            }
        }
    }

    fun selectUpdateChannel(channel: UpdateChannel) = updateManager.selectUpdateChannel(channel)

    fun setAutoCheckUpdates(enabled: Boolean) = updateManager.setAutoCheckEnabled(enabled)

    fun checkForUpdates() {
        updateManager.checkForUpdatesManually()
    }

    fun openChangelog(forceRefresh: Boolean = false) {
        val cached = cachedReleases
        if (!forceRefresh && cached != null) {
            _uiState.update { it.copy(activeSheet = AboutSheetState.Changelog(SheetLoadState.Loaded(cached))) }
            return
        }

        changelogJob?.cancel()
        _uiState.update { it.copy(activeSheet = AboutSheetState.Changelog(SheetLoadState.Loading)) }
        changelogJob = viewModelScope.launch {
            val result = updateRepository.fetchReleases(supportedAbis = Build.SUPPORTED_ABIS.toList())
            val nextState = result.fold(
                onSuccess = { releases ->
                    cachedReleases = releases
                    SheetLoadState.Loaded(releases)
                },
                onFailure = { SheetLoadState.Error },
            )
            _uiState.update { current ->
                if (current.activeSheet is AboutSheetState.Changelog) {
                    current.copy(activeSheet = AboutSheetState.Changelog(nextState))
                } else {
                    current
                }
            }
        }
    }

    fun openLegalDocument(document: LegalDocumentType) {
        cachedLegalDocuments[document]?.let { content ->
            _uiState.update {
                it.copy(activeSheet = AboutSheetState.LegalDocument(document, SheetLoadState.Loaded(content)))
            }
            return
        }

        legalDocJob?.cancel()
        _uiState.update {
            it.copy(activeSheet = AboutSheetState.LegalDocument(document, SheetLoadState.Loading))
        }
        legalDocJob = viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    getApplication<Application>().assets.open(document.assetPath)
                        .bufferedReader()
                        .use { it.readText().trim() }
                        .takeIf { it.isNotEmpty() }
                } catch (e: IOException) {
                    Log.w(TAG, "Failed to read legal asset ${document.assetPath}", e)
                    null
                }
            }
            val nextState = if (text != null) {
                cachedLegalDocuments[document] = text
                SheetLoadState.Loaded(text)
            } else {
                SheetLoadState.Error
            }
            _uiState.update { current ->
                val sheet = current.activeSheet
                if (sheet is AboutSheetState.LegalDocument && sheet.document == document) {
                    current.copy(activeSheet = AboutSheetState.LegalDocument(document, nextState))
                } else {
                    current
                }
            }
        }
    }

    fun dismissSheet() {
        _uiState.update { it.copy(activeSheet = AboutSheetState.None) }
    }

    fun buildReportIssueUrl(): String = AppUpdateRepository.GITHUB_ISSUE_TEMPLATE_CHOOSER

    private companion object {
        const val TAG = "AboutSettingsViewModel"
    }
}
