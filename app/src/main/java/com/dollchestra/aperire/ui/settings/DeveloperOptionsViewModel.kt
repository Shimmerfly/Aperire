package com.dollchestra.aperire.ui.settings

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.BuildConfig
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.data.diagnostics.DiagnosticEnvironmentSnapshot
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.preferences.DeveloperSettingsStore
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.system.DeveloperSettings
import com.dollchestra.aperire.domain.system.ReaderMemoryConfig
import com.dollchestra.aperire.domain.system.ReaderMemoryPolicy
import com.dollchestra.aperire.ui.reader.engine.BookAssetProvider
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DeveloperOptionsUiState(
    val settings: DeveloperSettings = DeveloperSettings.DEFAULT,
    val isDebugBuild: Boolean = BuildConfig.DEBUG,
    val isBusy: Boolean = false,
    val logBytes: Long = 0L,
    val crashCount: Int = 0,
    val webViewLabel: String = "",
    val isWebViewPoolWarmed: Boolean = false,
    val isWebViewPoolReady: Boolean = false,
    val isWebViewPoolDisabled: Boolean = false,
    val renderProcessCrashCount: Int = 0,
)

sealed interface DeveloperOptionsUiEvent {
    data class CopyToClipboard(val text: String, @param:StringRes val feedbackRes: Int) : DeveloperOptionsUiEvent
    data class ShowSnackbar(@param:StringRes val messageRes: Int) : DeveloperOptionsUiEvent
}

class DeveloperOptionsViewModel(
    application: Application,
    private val settingsStore: DeveloperSettingsStore = AppDataRegistry.developerSettingsStore(application),
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        settingsStore = AppDataRegistry.developerSettingsStore(application),
    )

    private val _uiState = MutableStateFlow(DeveloperOptionsUiState())
    val uiState: StateFlow<DeveloperOptionsUiState> = _uiState.asStateFlow()

    private val _uiEvents = Channel<DeveloperOptionsUiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<DeveloperOptionsUiEvent> = _uiEvents.receiveAsFlow()

    @Volatile
    private var lastEnvironment: DiagnosticEnvironmentSnapshot? = null

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { devSettings ->
                _uiState.update { it.copy(settings = devSettings) }
            }
        }
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val snapshot = withContext(Dispatchers.IO) {
                val env = DiagnosticLogManager.collectEnvironment(app)
                lastEnvironment = env
                val storage = DiagnosticLogManager.readStorageSummary(app)
                val engine = ReaderEngineWarmup.diagnosticSnapshot()
                LoadedDiagnostics(
                    webViewLabel = env.webView?.let { "${it.packageName} ${it.versionName}" }.orEmpty(),
                    logBytes = storage.totalLogBytes,
                    crashCount = storage.crashCount,
                    isPoolWarmed = engine.isPoolWarmed,
                    isPoolReady = engine.isPoolInitReady,
                    isPoolDisabled = engine.isPoolDisabled,
                    renderProcessCrashCount = engine.renderProcessCrashCount,
                )
            }
            _uiState.update { current ->
                current.copy(
                    logBytes = snapshot.logBytes,
                    crashCount = snapshot.crashCount,
                    webViewLabel = snapshot.webViewLabel,
                    isWebViewPoolWarmed = snapshot.isPoolWarmed,
                    isWebViewPoolReady = snapshot.isPoolReady,
                    isWebViewPoolDisabled = snapshot.isPoolDisabled,
                    renderProcessCrashCount = snapshot.renderProcessCrashCount,
                )
            }
        }
    }

    fun setVerboseLoggingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateVerboseLoggingEnabled(enabled)
            DiagnosticLogManager.verboseLoggingEnabled = enabled
            AppLog.i(TAG, "Verbose diagnostic logging set to $enabled")
            refreshDiagnostics()
        }
    }

    fun setReaderDebugHudEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateReaderDebugHudEnabled(enabled)
        }
    }

    fun setShowBookParseDiagnostics(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateShowBookParseDiagnostics(enabled)
        }
    }

    fun setWebViewDebuggingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateWebViewDebuggingEnabled(enabled)
            ReaderEngineWarmup.applyWebViewDebugging(getApplication(), enabled)
            AppLog.i(TAG, "WebView remote debugging set to $enabled")
        }
    }

    fun setReaderMemoryPolicy(policy: ReaderMemoryPolicy) {
        viewModelScope.launch {
            val effective = policy.resolveConfig(_uiState.value.settings.customMemoryConfig)
            settingsStore.updateReaderMemoryPolicy(policy)
            BookAssetProvider.memoryConfig = effective
            ReaderEngineWarmup.setMemoryPolicy(getApplication(), policy, effective)
            AppLog.i(TAG, "Reader WebView memory policy set to ${policy.wireValue}")
            refreshDiagnostics()
        }
    }

    fun updateCustomMemoryConfig(config: ReaderMemoryConfig) {
        viewModelScope.launch {
            val normalized = config.normalized()
            settingsStore.updateCustomMemoryConfig(normalized)
            BookAssetProvider.memoryConfig = normalized
            ReaderEngineWarmup.setMemoryPolicy(getApplication(), ReaderMemoryPolicy.Custom, normalized)
            AppLog.i(
                TAG,
                "Reader WebView custom memory config updated: prewarm=${normalized.enableWebViewPrewarm}, " +
                    "chapters=${normalized.maxCachedChapters}, preload=${normalized.preloadScope.wireValue}, " +
                    "dom=${normalized.enablePreparedDom}, img=${normalized.enableImagePrewarm}, trim=${normalized.aggressiveTrim}",
            )
            refreshDiagnostics()
        }
    }

    fun copyEngineSummary() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val summary = withContext(Dispatchers.IO) {
                val env = lastEnvironment ?: DiagnosticLogManager.collectEnvironment(app).also {
                    lastEnvironment = it
                }
                val bookCount = runCatching {
                    AppDataRegistry.bookRepository(app).getAllBooks().first().size
                }.getOrDefault(0)
                val engine = ReaderEngineWarmup.diagnosticSnapshot()
                val cfg = engine.memoryConfig
                val engineSummary = "memoryPolicy=${engine.memoryPolicy.wireValue}" +
                    "(prewarm=${cfg.enableWebViewPrewarm},chapters=${cfg.maxCachedChapters}," +
                    "preload=${cfg.preloadScope.wireValue},dom=${cfg.enablePreparedDom}," +
                    "img=${cfg.enableImagePrewarm},trim=${cfg.aggressiveTrim}), " +
                    "poolWarmed=${engine.isPoolWarmed}, " +
                    "poolReady=${engine.isPoolInitReady}, " +
                    "renderCrashes=${engine.renderProcessCrashCount}"
                DiagnosticLogManager.formatEnvironmentSummary(
                    env = env,
                    bookCount = bookCount,
                    engineSummary = engineSummary,
                )
            }
            _uiEvents.send(
                DeveloperOptionsUiEvent.CopyToClipboard(
                    text = summary,
                    feedbackRes = R.string.developer_msg_env_copied,
                ),
            )
        }
    }

    fun resetReaderEngine() {
        viewModelScope.launch {
            ReaderEngineWarmup.resetEngineAndCache(getApplication())
            refreshDiagnostics()
            _uiEvents.send(DeveloperOptionsUiEvent.ShowSnackbar(R.string.developer_msg_engine_reset))
        }
    }

    fun resetAppPreferences() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val app = getApplication<Application>()
                withContext(Dispatchers.IO) {
                    AppDataRegistry.readingSettingsStore(app).resetToDefaults()
                    AppDataRegistry.appearanceSettingsStore(app).resetToDefaults()
                    AppDataRegistry.bookshelfSettingsStore(app).resetToDefaults()
                    AppDataRegistry.bookManagementSettingsStore(app).resetToDefaults()
                    ReaderResourceStorage.deleteCustomCss(app)
                }
                ReaderEngineWarmup.syncSettingsToPooledShell(app)
                AppLog.i(TAG, "Application preferences reset to defaults")
                _uiEvents.send(DeveloperOptionsUiEvent.ShowSnackbar(R.string.developer_msg_preferences_reset))
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    private data class LoadedDiagnostics(
        val webViewLabel: String,
        val logBytes: Long,
        val crashCount: Int,
        val isPoolWarmed: Boolean,
        val isPoolReady: Boolean,
        val isPoolDisabled: Boolean,
        val renderProcessCrashCount: Int,
    )

    companion object {
        private const val TAG = "DeveloperOptionsViewModel"
    }
}
