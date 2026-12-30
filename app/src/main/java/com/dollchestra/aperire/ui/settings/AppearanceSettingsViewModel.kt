package com.dollchestra.aperire.ui.settings

import androidx.activity.ComponentActivity
import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.AppIcon
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppearanceSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appearanceStore = AppDataRegistry.appearanceSettingsStore(application)
    private val interactionStore = AppDataRegistry.interactionSettingsStore(application)
    private val appIconStore = AppDataRegistry.appIconSettingsStore(application)
    private val languageStore = AppDataRegistry.appLanguageStore(application)
    private val appIconManager = AppIconManager(application)

    val settings: StateFlow<AppearanceSettings> = appearanceStore.settingsState
    val hapticFeedbackEnabled: StateFlow<Boolean> = interactionStore.hapticFeedbackEnabled
    val predictiveBackEnabled: StateFlow<Boolean> = interactionStore.predictiveBackEnabled

    private val _currentLanguage = MutableStateFlow(languageStore.peekCached() ?: AppLanguage.System)
    val currentLanguage: StateFlow<AppLanguage> = _currentLanguage.asStateFlow()

    val currentAppIcon: StateFlow<AppIcon> = appIconStore.preference
        .map { preference -> preference.resolveEffectiveIcon(LocalDate.now(), ::chineseNewYearDay) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = appIconStore.preference.value.resolveEffectiveIcon(LocalDate.now(), ::chineseNewYearDay),
        )

    val autoHolidayIcon: StateFlow<Boolean> = appIconStore.preference
        .map { it.autoHolidayIcon }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = appIconStore.preference.value.autoHolidayIcon,
        )

    private var languageLoadJob: Job? = null

    init {
        languageLoadJob = viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                languageStore.readCurrent()
            }
            _currentLanguage.value = resolved
        }
    }

    fun setDarkMode(mode: DarkModePreference) =
        updateAppearance("darkMode") { appearanceStore.updateDarkMode(mode) }

    fun setAmoledDark(enabled: Boolean) =
        updateAppearance("amoledDark") { appearanceStore.updateAmoledDark(enabled) }

    fun setSeedColor(hex: String) =
        updateAppearance("seedColor") { appearanceStore.updateSeedColor(hex) }

    fun setTertiarySeedColor(hex: String?) =
        updateAppearance("tertiarySeedColor") { appearanceStore.updateTertiarySeedColor(hex) }

    fun setPaletteStyle(style: PaletteStylePreference) =
        updateAppearance("paletteStyle") { appearanceStore.updatePaletteStyle(style) }

    fun setSpecVersion(version: ColorSpecVersion) =
        updateAppearance("specVersion") { appearanceStore.updateSpecVersion(version) }

    fun setContrastLevel(level: ContrastLevelPreference) =
        updateAppearance("contrastLevel") { appearanceStore.updateContrastLevel(level) }

    fun setBookDynamicColor(enabled: Boolean) =
        updateAppearance("bookDynamicColor") { appearanceStore.updateBookDynamicColor(enabled) }

    fun resetToDefaults() =
        updateAppearance("reset") { appearanceStore.resetToDefaults() }

    fun setHapticFeedbackEnabled(enabled: Boolean) = interactionStore.setHapticFeedbackEnabled(enabled)

    fun setPredictiveBackEnabled(enabled: Boolean) = interactionStore.setPredictiveBackEnabled(enabled)

    /** 返回 `true` 表示需由调用方重建 Activity 以立即应用新语言（API 31–32）。 */
    fun setLanguage(language: AppLanguage): Boolean {
        languageLoadJob?.cancel()
        languageLoadJob = null
        _currentLanguage.value = language
        return languageStore.apply(language)
    }

    fun setAppIcon(icon: AppIcon, activity: ComponentActivity? = null) {
        val today = LocalDate.now()
        val updated = appIconStore.update { it.onUserSelectIcon(icon, today, ::chineseNewYearDay) }
        applyResolvedAppIcon(updated.resolveEffectiveIcon(today, ::chineseNewYearDay), activity)
    }

    fun setAutoHolidayIcon(enabled: Boolean, activity: ComponentActivity? = null) {
        val today = LocalDate.now()
        val updated = appIconStore.update { it.onAutoHolidayChanged(enabled) }
        applyResolvedAppIcon(updated.resolveEffectiveIcon(today, ::chineseNewYearDay), activity)
    }

    private fun applyResolvedAppIcon(target: AppIcon, activity: ComponentActivity?) {
        if (activity != null) {
            appIconManager.applyInteractive(activity, target)
        } else {
            appIconManager.apply(target)
        }
    }

    private fun updateAppearance(field: String, block: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update appearance setting: $field", e)
            }
        }
    }

    private companion object {
        const val TAG = "AppearanceSettingsVM"
    }
}
