package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfRoamArrangement
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BookshelfSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookshelfSettingsStore(application)
    private val categoryRepository = AppDataRegistry.categoryRepository(application)

    val settings: StateFlow<BookshelfSettings> = settingsStore.settingsState

    val customCategories: StateFlow<List<Category>> = categoryRepository.getAllCategories()
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS),
            initialValue = emptyList(),
        )

    fun setViewMode(mode: BookshelfViewMode) =
        updateSetting("viewMode") { settingsStore.updateViewMode(mode) }

    fun setRoamArrangement(arrangement: BookshelfRoamArrangement) =
        updateSetting("roamArrangement") { settingsStore.updateRoamArrangement(arrangement) }

    fun setRoamCanvasMode(mode: BookshelfRoamCanvasMode) =
        updateSetting("roamCanvasMode") { settingsStore.updateRoamCanvasMode(mode) }

    fun setListDensity(density: BookshelfListDensity) =
        updateSetting("listDensity") { settingsStore.updateListDensity(density) }

    fun setListStyle(style: BookshelfListStyle) =
        updateSetting("listStyle") { settingsStore.updateListStyle(style) }

    fun setGridTitleDisplay(display: BookshelfGridTitleDisplay) =
        updateSetting("gridTitleDisplay") { settingsStore.updateGridTitleDisplay(display) }

    fun setDirectReading(enabled: Boolean) =
        updateSetting("directReading") { settingsStore.updateDirectReading(enabled) }

    fun setResumeReaderOnLaunch(enabled: Boolean) =
        updateSetting("resumeReaderOnLaunch") { settingsStore.updateResumeReaderOnLaunch(enabled) }

    fun setStartupCategoryKey(categoryKey: String?) =
        updateSetting("startupCategoryKey") { settingsStore.updateStartupCategoryKey(categoryKey) }

    fun setSkeuomorphicCover(enabled: Boolean) =
        updateSetting("skeuomorphicCover") { settingsStore.updateSkeuomorphicCover(enabled) }

    fun setGridProgressStyle(style: BookshelfGridProgressStyle) =
        updateSetting("gridProgressStyle") { settingsStore.updateGridProgressStyle(style) }

    fun setListProgressStyle(style: BookshelfListProgressStyle) =
        updateSetting("listProgressStyle") { settingsStore.updateListProgressStyle(style) }

    fun setShowImportOriginBadge(enabled: Boolean) =
        updateSetting("showImportOriginBadge") { settingsStore.updateShowImportOriginBadge(enabled) }

    fun setGridColumns(columns: Int) =
        updateSetting("gridColumns") { settingsStore.updateGridColumns(columns) }

    fun setShowCategoryBar(showBar: Boolean) =
        updateSetting("showCategoryBar") { settingsStore.updateShowCategoryBar(showBar) }

    fun setShowCategoryCount(showCount: Boolean) =
        updateSetting("showCategoryCount") { settingsStore.updateShowCategoryCount(showCount) }

    fun setUnwrapSingleBookGroups(enabled: Boolean) =
        updateSetting("unwrapSingleBookGroups") { settingsStore.updateUnwrapSingleBookGroups(enabled) }

    fun setRememberCategoryView(enabled: Boolean) =
        updateSetting("rememberCategoryView") { settingsStore.updateRememberCategoryView(enabled) }

    fun clearCategoryViewConfigs() =
        updateSetting("clearCategoryViewConfigs") { settingsStore.clearCategoryViewConfigs() }

    fun resetToDefaults() =
        updateSetting("resetPreferencesToDefaults") { settingsStore.resetPreferencesToDefaults() }

    private fun updateSetting(field: String, persist: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                persist()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update bookshelf setting: $field", e)
            }
        }
    }

    private companion object {
        const val TAG = "BookshelfSettingsVM"
    }
}
