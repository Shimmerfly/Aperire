package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val ONBOARDING_PREFS_NAME = "onboarding_settings"
private const val KEY_COMPLETED = "completed"
private const val KEY_DOCK_REORDER_DISCOVERED = "dock_reorder_discovered"
private const val KEY_DOCK_REORDER_PEEK_COUNT = "dock_reorder_peek_count"

class OnboardingSettingsStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)

    private val _isCompleted = MutableStateFlow(prefs.getBoolean(KEY_COMPLETED, false))
    val isCompleted: StateFlow<Boolean> = _isCompleted.asStateFlow()

    private val _shouldAutoPeekDockReorder = MutableStateFlow(computeShouldAutoPeek())
    val shouldAutoPeekDockReorder: StateFlow<Boolean> = _shouldAutoPeekDockReorder.asStateFlow()

    private fun computeShouldAutoPeek(): Boolean {
        val discovered = prefs.getBoolean(KEY_DOCK_REORDER_DISCOVERED, false)
        val shownCount = prefs.getInt(KEY_DOCK_REORDER_PEEK_COUNT, 0)
        return !discovered && shownCount < MAX_DOCK_REORDER_AUTO_PEEKS
    }

    fun markCompleted() {
        if (_isCompleted.value) return
        prefs.edit { putBoolean(KEY_COMPLETED, true) }
        _isCompleted.value = true
    }

    fun recordDockReorderPeekShown() {
        val nextCount = (prefs.getInt(KEY_DOCK_REORDER_PEEK_COUNT, 0) + 1)
            .coerceAtMost(MAX_DOCK_REORDER_AUTO_PEEKS)
        prefs.edit { putInt(KEY_DOCK_REORDER_PEEK_COUNT, nextCount) }
        _shouldAutoPeekDockReorder.value = computeShouldAutoPeek()
    }

    fun markDockReorderDiscovered() {
        if (prefs.getBoolean(KEY_DOCK_REORDER_DISCOVERED, false)) return
        prefs.edit { putBoolean(KEY_DOCK_REORDER_DISCOVERED, true) }
        _shouldAutoPeekDockReorder.value = false
    }

    fun reset() {
        prefs.edit {
            putBoolean(KEY_COMPLETED, false)
            remove(KEY_DOCK_REORDER_DISCOVERED)
            remove(KEY_DOCK_REORDER_PEEK_COUNT)
        }
        _isCompleted.value = false
        _shouldAutoPeekDockReorder.value = true
    }

    companion object {
        const val MAX_DOCK_REORDER_AUTO_PEEKS = 2

        fun preloadSyncMirror(context: Context) {
            context.applicationContext.getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)
        }

        fun isCompletedSync(context: Context): Boolean {
            return context.applicationContext
                .getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_COMPLETED, false)
        }
    }
}
