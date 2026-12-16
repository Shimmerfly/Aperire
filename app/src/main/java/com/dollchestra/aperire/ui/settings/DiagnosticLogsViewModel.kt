package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.diagnostics.DiagnosticPreviewContent
import com.dollchestra.aperire.data.repository.AppUpdateRepository
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DiagnosticLogsUiState(
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val logBytes: Long = 0L,
    val crashCount: Int = 0,
    val content: DiagnosticPreviewContent = DiagnosticPreviewContent(
        latestCrashFileName = null,
        latestCrashText = "",
        runtimeLogText = "",
        exitHistoryText = "",
    ),
) {
    val hasLogsToClear: Boolean
        get() = logBytes > 0L || crashCount > 0
}

sealed interface DiagnosticLogsUiEvent {
    data class OpenGitHubIssue(val url: String) : DiagnosticLogsUiEvent
    data class ShareReportFile(val file: File) : DiagnosticLogsUiEvent
    data class SendEmailReport(
        val file: File,
        val recipient: String,
        val subject: String,
        val body: String,
    ) : DiagnosticLogsUiEvent
    data class ShowSnackbar(@param:StringRes val messageRes: Int) : DiagnosticLogsUiEvent
}

class DiagnosticLogsViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(DiagnosticLogsUiState())
    val uiState: StateFlow<DiagnosticLogsUiState> = _uiState.asStateFlow()

    private val _uiEvents = Channel<DiagnosticLogsUiEvent>(Channel.BUFFERED)
    val uiEvents: Flow<DiagnosticLogsUiEvent> = _uiEvents.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (summary, preview) = withContext(Dispatchers.IO) {
                val storage = DiagnosticLogManager.readStorageSummary(app)
                val previewContent = DiagnosticLogManager.readPreviewContent(app)
                previewContent.latestCrashFileName?.let { fileName ->
                    DiagnosticLogManager.markCrashPrompted(fileName, app)
                }
                storage to previewContent
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    logBytes = summary.totalLogBytes,
                    crashCount = summary.crashCount,
                    content = preview,
                )
            }
        }
    }

    fun reportOnGitHub() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val app = getApplication<Application>()
                val currentCrashText = _uiState.value.content.latestCrashText
                val url = withContext(Dispatchers.IO) {
                    val env = DiagnosticLogManager.collectEnvironment(app)
                    val crashText = currentCrashText.takeIf { it.isNotBlank() }
                        ?: DiagnosticLogManager.readPreviewContent(app).latestCrashText.takeIf { it.isNotBlank() }
                    AppUpdateRepository.buildPrefilledCrashIssueUrl(
                        env = env,
                        crashText = crashText,
                        engineSummary = buildEngineSummary(),
                    )
                }
                _uiEvents.send(DiagnosticLogsUiEvent.OpenGitHubIssue(url))
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun sendReportByEmail() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val app = getApplication<Application>()
                val currentCrashText = _uiState.value.content.latestCrashText
                val payload = withContext(Dispatchers.IO) {
                    val reportContent = buildReportContent(app)
                    val reportFile = DiagnosticLogManager.writeSharedReportFile(app, reportContent)
                    val env = DiagnosticLogManager.collectEnvironment(app)
                    val crashText = currentCrashText.takeIf { it.isNotBlank() }
                        ?: DiagnosticLogManager.readPreviewContent(app).latestCrashText.takeIf { it.isNotBlank() }
                    val headline = crashText?.let(DiagnosticLogManager::extractCrashHeadline)
                    val subject = if (!headline.isNullOrBlank()) {
                        "[Aperire Crash] $headline"
                    } else {
                        "[Aperire] Diagnostic Report (${env.appVersionName})"
                    }
                    val body = buildString {
                        appendLine("Please describe what happened before the issue occurred:")
                        appendLine()
                        appendLine()
                        appendLine("--- Environment ---")
                        appendLine(
                            DiagnosticLogManager.formatEnvironmentSummary(
                                env = env,
                                engineSummary = buildEngineSummary(),
                            ),
                        )
                    }
                    DiagnosticLogsUiEvent.SendEmailReport(
                        file = reportFile,
                        recipient = AppUpdateRepository.CONTACT_EMAIL,
                        subject = subject,
                        body = body,
                    )
                }
                _uiEvents.send(payload)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                AppLog.e(TAG, "Failed to prepare email diagnostic report", e)
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_failed))
            } catch (e: SecurityException) {
                AppLog.e(TAG, "Failed to prepare email diagnostic report", e)
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_failed))
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun shareReport() {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val app = getApplication<Application>()
                val reportFile = withContext(Dispatchers.IO) {
                    val content = buildReportContent(app)
                    DiagnosticLogManager.writeSharedReportFile(app, content)
                }
                _uiEvents.send(DiagnosticLogsUiEvent.ShareReportFile(reportFile))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                AppLog.e(TAG, "Failed to share diagnostic report", e)
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_failed))
            } catch (e: SecurityException) {
                AppLog.e(TAG, "Failed to share diagnostic report", e)
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_failed))
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun exportReport(targetUri: Uri) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val app = getApplication<Application>()
                withContext(Dispatchers.IO) {
                    val content = buildReportContent(app)
                    val stream = app.contentResolver.openOutputStream(targetUri)
                        ?: throw IOException("Unable to open output stream for diagnostic report")
                    stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writer.write(content)
                    }
                }
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_saved))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                AppLog.e(TAG, "Failed to export diagnostic report", e)
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_failed))
            } catch (e: SecurityException) {
                AppLog.e(TAG, "Failed to export diagnostic report", e)
                _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_export_failed))
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                DiagnosticLogManager.clearAllLogs(getApplication())
            }
            refresh()
            _uiEvents.send(DiagnosticLogsUiEvent.ShowSnackbar(R.string.developer_msg_logs_cleared))
        }
    }

    fun createSuggestedReportFileName(): String = DiagnosticLogManager.createReportFileName()

    private suspend fun buildReportContent(app: Application): String {
        val devSettings = AppDataRegistry.developerSettingsStore(app).settingsState.value
        val bookCount = runCatching {
            AppDataRegistry.bookRepository(app).countOnShelfBooks()
        }.getOrDefault(0)
        val engineSummary = buildEngineSummary()
        return DiagnosticLogManager.buildDiagnosticReport(
            context = app,
            bookCount = bookCount,
            verboseEnabled = devSettings.verboseLoggingEnabled,
            webViewDebuggingEnabled = devSettings.webViewDebuggingEnabled,
            engineSummary = engineSummary,
        )
    }

    private fun buildEngineSummary(): String {
        val engine = ReaderEngineWarmup.diagnosticSnapshot()
        return "poolWarmed=${engine.isPoolWarmed}, " +
            "poolReady=${engine.isPoolInitReady}, " +
            "renderCrashes=${engine.renderProcessCrashCount}"
    }

    companion object {
        private const val TAG = "DiagnosticLogsViewModel"
    }
}
