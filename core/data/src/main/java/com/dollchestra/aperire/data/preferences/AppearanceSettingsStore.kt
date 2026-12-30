package com.dollchestra.aperire.data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.resolveSpecVersion
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val DATA_STORE_NAME = "appearance_settings"
private val Context.appearanceDataStore by preferencesDataStore(name = DATA_STORE_NAME)

/**
 * 应用全局外观与主题偏好持久化数据源，支持深色模式、种子色及冷启动 SharedPreferences 镜像防白屏闪烁。
 */
class AppearanceSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val DARK_MODE = stringPreferencesKey(KEY_DARK_MODE)
        val AMOLED_DARK = booleanPreferencesKey(KEY_AMOLED_DARK)
        val SEED_COLOR_HEX = stringPreferencesKey(KEY_SEED_COLOR_HEX)
        val TERTIARY_SEED_COLOR_HEX = stringPreferencesKey(KEY_TERTIARY_SEED_COLOR_HEX)
        val PALETTE_STYLE = stringPreferencesKey(KEY_PALETTE_STYLE)
        val SPEC_VERSION = stringPreferencesKey(KEY_SPEC_VERSION)
        val CONTRAST_LEVEL = stringPreferencesKey(KEY_CONTRAST_LEVEL)
        val BOOK_DYNAMIC_COLOR = booleanPreferencesKey(KEY_BOOK_DYNAMIC_COLOR)
    }

    val settingsFlow: Flow<AppearanceSettings> = context.appearanceDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { it.toAppearanceSettings() }
        .distinctUntilChanged()

    private val pendingLocalWrites = AtomicInteger(0)

    private val _settingsState: MutableStateFlow<AppearanceSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MutableStateFlow(getInitialSettingsSync(context)).also { state ->
            cacheScope.launch {
                settingsFlow.collect { persisted ->
                    if (pendingLocalWrites.get() == 0) {
                        state.value = persisted
                    }
                }
            }
        }
    }

    val settingsState: StateFlow<AppearanceSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        _settingsState.asStateFlow()
    }

    fun warmup() {
        settingsState
    }

    suspend fun updateSettings(settings: AppearanceSettings) = mutate { settings }

    suspend fun updateDarkMode(mode: DarkModePreference) = mutate { it.copy(darkMode = mode) }

    suspend fun updateAmoledDark(enabled: Boolean) = mutate { it.copy(amoledDark = enabled) }

    suspend fun updateSeedColor(hex: String) {
        val trimmed = hex.trim()
        if (trimmed.isEmpty()) return
        mutate { it.copy(seedColorHex = trimmed) }
    }

    suspend fun updateTertiarySeedColor(hex: String?) = mutate { it.copy(tertiarySeedColorHex = hex) }

    suspend fun updatePaletteStyle(style: PaletteStylePreference) = mutate {
        it.copy(paletteStyle = style, specVersion = style.resolveSpecVersion(it.specVersion))
    }

    suspend fun updateSpecVersion(version: ColorSpecVersion) = mutate {
        it.copy(specVersion = version, paletteStyle = version.resolvePaletteStyle(it.paletteStyle))
    }

    suspend fun updateContrastLevel(level: ContrastLevelPreference) = mutate { it.copy(contrastLevel = level) }

    suspend fun updateBookDynamicColor(enabled: Boolean) = mutate { it.copy(bookDynamicColor = enabled) }

    suspend fun resetToDefaults() = mutate(forceClear = true) { AppearanceSettings.DEFAULT }

    /**
     * 先在内存热态即时生效避免 UI 等待磁盘 fsync，再在互斥临界区内串行落盘并同步冷启动镜像。
     */
    private suspend fun mutate(
        forceClear: Boolean = false,
        transform: (AppearanceSettings) -> AppearanceSettings,
    ) {
        pendingLocalWrites.incrementAndGet()
        _settingsState.update { current -> transform(current).normalized() }
        var decremented = false
        try {
            writeMutex.withLock {
                var parsed: AppearanceSettings? = null
                try {
                    var changed = false
                    val committed = context.appearanceDataStore.edit { preferences ->
                        val current = preferences.toAppearanceSettings()
                        val next = transform(current).normalized()
                        if (forceClear) {
                            preferences.clear()
                            changed = true
                        } else if (next != current) {
                            preferences.writeAppearanceSettings(next)
                            changed = true
                        }
                    }
                    parsed = committed.toAppearanceSettings()
                    if (changed) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            saveSettingsSync(context, parsed)
                        }
                    }
                } finally {
                    decremented = true
                    if (pendingLocalWrites.decrementAndGet() == 0 && parsed != null) {
                        _settingsState.value = parsed
                    }
                }
            }
        } finally {
            if (!decremented) {
                pendingLocalWrites.decrementAndGet()
            }
        }
    }

    private fun Preferences.toAppearanceSettings(): AppearanceSettings = parseAppearanceSettings(
        darkModeName = this[Keys.DARK_MODE],
        amoledDark = this[Keys.AMOLED_DARK] ?: AppearanceSettings.DEFAULT.amoledDark,
        seedColorHex = this[Keys.SEED_COLOR_HEX],
        tertiarySeedColorHex = this[Keys.TERTIARY_SEED_COLOR_HEX],
        paletteStyleName = this[Keys.PALETTE_STYLE],
        specVersionName = this[Keys.SPEC_VERSION],
        contrastLevelName = this[Keys.CONTRAST_LEVEL],
        bookDynamicColor = this[Keys.BOOK_DYNAMIC_COLOR] ?: AppearanceSettings.DEFAULT.bookDynamicColor,
    )

    private fun MutablePreferences.writeAppearanceSettings(settings: AppearanceSettings) {
        this[Keys.DARK_MODE] = settings.darkMode.name
        this[Keys.AMOLED_DARK] = settings.amoledDark
        this[Keys.SEED_COLOR_HEX] = settings.seedColorHex
        val tertiary = settings.tertiarySeedColorHex
        if (tertiary == null) {
            remove(Keys.TERTIARY_SEED_COLOR_HEX)
        } else {
            this[Keys.TERTIARY_SEED_COLOR_HEX] = tertiary
        }
        this[Keys.PALETTE_STYLE] = settings.paletteStyle.name
        this[Keys.SPEC_VERSION] = settings.specVersion.name
        this[Keys.CONTRAST_LEVEL] = settings.contrastLevel.name
        this[Keys.BOOK_DYNAMIC_COLOR] = settings.bookDynamicColor
    }

    companion object {
        private const val TAG = "AppearanceSettingsStore"
        private val writeMutex = Mutex()
        private const val SYNC_PREFS_NAME = "appearance_settings_sync"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_AMOLED_DARK = "amoled_dark"
        private const val KEY_SEED_COLOR_HEX = "seed_color_hex"
        private const val KEY_TERTIARY_SEED_COLOR_HEX = "tertiary_seed_color_hex"
        private const val KEY_PALETTE_STYLE = "palette_style"
        private const val KEY_SPEC_VERSION = "spec_version"
        private const val KEY_CONTRAST_LEVEL = "contrast_level"
        private const val KEY_BOOK_DYNAMIC_COLOR = "book_dynamic_color"

        /**
         * 触发 Android SharedPreferences 底层异步磁盘读取，抢占 Application 到首帧的间隔窗口。
         */
        fun preloadSyncMirror(context: Context) {
            context.applicationContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        }

        /**
         * 同步读取冷启动首帧所需的外观设置镜像，供首帧无阻塞读取防闪烁。
         */
        fun getInitialSettingsSync(context: Context): AppearanceSettings {
            val prefs = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
            return parseAppearanceSettings(
                darkModeName = prefs.getString(KEY_DARK_MODE, null),
                amoledDark = prefs.getBoolean(KEY_AMOLED_DARK, AppearanceSettings.DEFAULT.amoledDark),
                seedColorHex = prefs.getString(KEY_SEED_COLOR_HEX, null),
                tertiarySeedColorHex = prefs.getString(KEY_TERTIARY_SEED_COLOR_HEX, null),
                paletteStyleName = prefs.getString(KEY_PALETTE_STYLE, null),
                specVersionName = prefs.getString(KEY_SPEC_VERSION, null),
                contrastLevelName = prefs.getString(KEY_CONTRAST_LEVEL, null),
                bookDynamicColor = prefs.getBoolean(
                    KEY_BOOK_DYNAMIC_COLOR,
                    AppearanceSettings.DEFAULT.bookDynamicColor,
                ),
            )
        }

        private fun parseAppearanceSettings(
            darkModeName: String?,
            amoledDark: Boolean,
            seedColorHex: String?,
            tertiarySeedColorHex: String?,
            paletteStyleName: String?,
            specVersionName: String?,
            contrastLevelName: String?,
            bookDynamicColor: Boolean,
        ): AppearanceSettings {
            val default = AppearanceSettings.DEFAULT
            return AppearanceSettings(
                darkMode = darkModeName.toEnumOrDefault(default.darkMode),
                amoledDark = amoledDark,
                seedColorHex = seedColorHex ?: default.seedColorHex,
                tertiarySeedColorHex = tertiarySeedColorHex,
                paletteStyle = paletteStyleName.toEnumOrDefault(default.paletteStyle),
                specVersion = specVersionName.toEnumOrDefault(default.specVersion),
                contrastLevel = contrastLevelName.toEnumOrDefault(default.contrastLevel),
                bookDynamicColor = bookDynamicColor,
            ).normalized()
        }

        private fun saveSettingsSync(context: Context, settings: AppearanceSettings) {
            val editor = context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DARK_MODE, settings.darkMode.name)
                .putBoolean(KEY_AMOLED_DARK, settings.amoledDark)
                .putString(KEY_SEED_COLOR_HEX, settings.seedColorHex)
                .putString(KEY_PALETTE_STYLE, settings.paletteStyle.name)
                .putString(KEY_SPEC_VERSION, settings.specVersion.name)
                .putString(KEY_CONTRAST_LEVEL, settings.contrastLevel.name)
                .putBoolean(KEY_BOOK_DYNAMIC_COLOR, settings.bookDynamicColor)
            val tertiary = settings.tertiarySeedColorHex
            if (tertiary == null) {
                editor.remove(KEY_TERTIARY_SEED_COLOR_HEX)
            } else {
                editor.putString(KEY_TERTIARY_SEED_COLOR_HEX, tertiary)
            }
            if (!editor.commit()) {
                Log.w(TAG, "Failed to commit appearance cold-boot mirror synchronously")
            }
        }
    }
}

internal inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
    if (this == null) return default
    return try {
        enumValueOf<T>(this)
    } catch (_: IllegalArgumentException) {
        default
    }
}

internal inline fun <reified T : Enum<T>> String?.toEnumOrNull(): T? {
    if (this == null) return null
    return try {
        enumValueOf<T>(this)
    } catch (_: IllegalArgumentException) {
        null
    }
}
