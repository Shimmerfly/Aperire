package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val INTERACTION_PREFS_NAME = "interaction_settings"
private const val KEY_HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled"
private const val KEY_PREDICTIVE_BACK_ENABLED = "predictive_back_enabled"

class InteractionSettingsStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences(INTERACTION_PREFS_NAME, Context.MODE_PRIVATE)

    private val _hapticFeedbackEnabled = MutableStateFlow(prefs.getBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, true))
    val hapticFeedbackEnabled: StateFlow<Boolean> = _hapticFeedbackEnabled.asStateFlow()

    private val _predictiveBackEnabled = MutableStateFlow(prefs.getBoolean(KEY_PREDICTIVE_BACK_ENABLED, true))
    val predictiveBackEnabled: StateFlow<Boolean> = _predictiveBackEnabled.asStateFlow()

    init {
        hapticFeedbackEnabledCache = _hapticFeedbackEnabled.value
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        if (_hapticFeedbackEnabled.value == enabled) return
        _hapticFeedbackEnabled.value = enabled
        hapticFeedbackEnabledCache = enabled
        prefs.edit { putBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, enabled) }
    }

    fun setPredictiveBackEnabled(enabled: Boolean) {
        if (_predictiveBackEnabled.value == enabled) return
        _predictiveBackEnabled.value = enabled
        prefs.edit { putBoolean(KEY_PREDICTIVE_BACK_ENABLED, enabled) }
    }

    companion object {
        @Volatile
        private var hapticFeedbackEnabledCache: Boolean = true

        fun isHapticFeedbackEnabledSync(): Boolean = hapticFeedbackEnabledCache

        fun preloadSyncMirror(context: Context) {
            val prefs = context.applicationContext.getSharedPreferences(INTERACTION_PREFS_NAME, Context.MODE_PRIVATE)
            hapticFeedbackEnabledCache = prefs.getBoolean(KEY_HAPTIC_FEEDBACK_ENABLED, true)
        }
    }
}
