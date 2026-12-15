package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.DeveloperSettings
import com.dollchestra.aperire.domain.system.ReaderMemoryConfig
import com.dollchestra.aperire.domain.system.ReaderMemoryPolicy
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json

private const val DATA_STORE_NAME = "developer_settings"
private val Context.developerSettingsDataStore by preferencesDataStore(name = DATA_STORE_NAME)
private val developerSettingsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

class DeveloperSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val VERBOSE_LOGGING_ENABLED = booleanPreferencesKey("verbose_logging_enabled")
        val WEBVIEW_DEBUGGING_ENABLED = booleanPreferencesKey("webview_debugging_enabled")
        val READER_DEBUG_HUD_ENABLED = booleanPreferencesKey("reader_debug_hud_enabled")
        val SHOW_BOOK_PARSE_DIAGNOSTICS = booleanPreferencesKey("show_book_parse_diagnostics")
        val READER_MEMORY_POLICY = stringPreferencesKey("reader_memory_policy")
        val READER_MEMORY_CUSTOM_CONFIG = stringPreferencesKey("reader_memory_custom_config")
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.developerSettingsDataStore.edit { prefs ->
            if (prefs[key] == value) return@edit
            prefs[key] = value
        }
    }

    val settingsFlow: Flow<DeveloperSettings> = context.developerSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            DeveloperSettings(
                verboseLoggingEnabled = prefs[Keys.VERBOSE_LOGGING_ENABLED]
                    ?: DeveloperSettings.DEFAULT.verboseLoggingEnabled,
                webViewDebuggingEnabled = prefs[Keys.WEBVIEW_DEBUGGING_ENABLED]
                    ?: DeveloperSettings.DEFAULT.webViewDebuggingEnabled,
                readerDebugHudEnabled = prefs[Keys.READER_DEBUG_HUD_ENABLED]
                    ?: DeveloperSettings.DEFAULT.readerDebugHudEnabled,
                showBookParseDiagnostics = prefs[Keys.SHOW_BOOK_PARSE_DIAGNOSTICS]
                    ?: DeveloperSettings.DEFAULT.showBookParseDiagnostics,
                readerMemoryPolicy = ReaderMemoryPolicy.fromWireValue(prefs[Keys.READER_MEMORY_POLICY]),
                customMemoryConfig = decodeCustomMemoryConfig(prefs[Keys.READER_MEMORY_CUSTOM_CONFIG]),
            )
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<DeveloperSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = DeveloperSettings.DEFAULT,
        )
    }

    fun warmup() {
        settingsState
    }

    suspend fun updateVerboseLoggingEnabled(enabled: Boolean) =
        updateKey(Keys.VERBOSE_LOGGING_ENABLED, enabled)

    suspend fun updateWebViewDebuggingEnabled(enabled: Boolean) =
        updateKey(Keys.WEBVIEW_DEBUGGING_ENABLED, enabled)

    suspend fun updateReaderDebugHudEnabled(enabled: Boolean) =
        updateKey(Keys.READER_DEBUG_HUD_ENABLED, enabled)

    suspend fun updateShowBookParseDiagnostics(enabled: Boolean) =
        updateKey(Keys.SHOW_BOOK_PARSE_DIAGNOSTICS, enabled)

    suspend fun updateReaderMemoryPolicy(policy: ReaderMemoryPolicy) =
        updateKey(Keys.READER_MEMORY_POLICY, policy.wireValue)

    suspend fun updateCustomMemoryConfig(config: ReaderMemoryConfig) {
        val normalized = config.normalized()
        val encoded = developerSettingsJson.encodeToString(ReaderMemoryConfig.serializer(), normalized)
        context.developerSettingsDataStore.edit { prefs ->
            prefs[Keys.READER_MEMORY_POLICY] = ReaderMemoryPolicy.Custom.wireValue
            prefs[Keys.READER_MEMORY_CUSTOM_CONFIG] = encoded
        }
    }

    private fun decodeCustomMemoryConfig(raw: String?): ReaderMemoryConfig {
        if (raw.isNullOrBlank()) return ReaderMemoryConfig.STANDARD
        return runCatching {
            developerSettingsJson.decodeFromString(ReaderMemoryConfig.serializer(), raw).normalized()
        }.getOrDefault(ReaderMemoryConfig.STANDARD)
    }
}
