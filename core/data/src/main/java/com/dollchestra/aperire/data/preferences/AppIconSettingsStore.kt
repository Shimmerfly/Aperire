package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.core.content.edit
import com.dollchestra.aperire.domain.system.AppIcon
import com.dollchestra.aperire.domain.system.AppIconPreference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val APP_ICON_PREFS_NAME = "app_icon_settings"
private const val KEY_BASE_ICON = "base_icon"
private const val KEY_AUTO_HOLIDAY_ICON = "auto_holiday_icon"
private const val KEY_DISMISSED_HOLIDAY_KEY = "dismissed_holiday_key"

class AppIconSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(APP_ICON_PREFS_NAME, Context.MODE_PRIVATE)

    private val _preference = MutableStateFlow(readPreference())
    val preference: StateFlow<AppIconPreference> = _preference.asStateFlow()

    @Synchronized
    fun seedBaseIconIfUnset(activeIcon: AppIcon): AppIconPreference {
        if (prefs.contains(KEY_BASE_ICON)) return _preference.value
        val seeded = _preference.value.copy(baseIcon = activeIcon)
        persist(seeded)
        return seeded
    }

    @Synchronized
    fun update(transform: (AppIconPreference) -> AppIconPreference): AppIconPreference {
        val next = transform(_preference.value)
        if (next == _preference.value && prefs.contains(KEY_BASE_ICON)) return next
        persist(next)
        return next
    }

    private fun readPreference(): AppIconPreference = AppIconPreference(
        baseIcon = prefs.getString(KEY_BASE_ICON, null).toEnumOrDefault(AppIcon.Default),
        autoHolidayIcon = prefs.getBoolean(KEY_AUTO_HOLIDAY_ICON, true),
        dismissedHolidayKey = prefs.getString(KEY_DISMISSED_HOLIDAY_KEY, null),
    )

    private fun persist(value: AppIconPreference) {
        _preference.value = value
        prefs.edit {
            putString(KEY_BASE_ICON, value.baseIcon.name)
            putBoolean(KEY_AUTO_HOLIDAY_ICON, value.autoHolidayIcon)
            if (value.dismissedHolidayKey == null) {
                remove(KEY_DISMISSED_HOLIDAY_KEY)
            } else {
                putString(KEY_DISMISSED_HOLIDAY_KEY, value.dismissedHolidayKey)
            }
        }
    }
}
