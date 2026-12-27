package com.dollchestra.aperire.ui.settings

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.SafDirectoryPermissions
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.system.CloudServiceType
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BookManagementSettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = AppDataRegistry.bookManagementSettingsStore(application)

    val settings: StateFlow<BookManagementSettings> = settingsStore.settingsState

    val configuredCloudServices: StateFlow<Set<CloudServiceType>> =
        AppDataRegistry.configuredCloudServicesFlow(application)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SETTINGS_FLOW_STOP_TIMEOUT_MS), emptySet())

    private val _persistedUris = MutableStateFlow<Set<String>>(emptySet())
    val persistedUris: StateFlow<Set<String>> = _persistedUris.asStateFlow()

    fun refreshPersistedUris() {
        viewModelScope.launch {
            _persistedUris.value = SafDirectoryPermissions.queryPersistedReadUris(getApplication())
        }
    }

    fun addScanDirectory(uri: Uri, onPermissionRevoked: () -> Unit = {}) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (!SafDirectoryPermissions.takePersistableReadPermission(app, uri)) {
                onPermissionRevoked()
                return@launch
            }
            try {
                settingsStore.addScanDirectory(uri.toString())
            } catch (e: IOException) {
                Log.w(TAG, "Failed to save scan directory", e)
            }
            _persistedUris.value = SafDirectoryPermissions.queryPersistedReadUris(app)
        }
    }

    fun removeScanDirectory(path: String) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            SafDirectoryPermissions.releasePersistableReadPermission(app, path)
            try {
                settingsStore.removeScanDirectory(path)
            } catch (e: IOException) {
                Log.w(TAG, "Failed to remove scan directory", e)
            }
            _persistedUris.value = SafDirectoryPermissions.queryPersistedReadUris(app)
        }
    }

    fun addCloudScanDirectory(directory: CloudScanDirectory) =
        launchStoreWrite("addCloudScanDirectory") { settingsStore.addCloudScanDirectory(directory) }

    fun removeCloudScanDirectory(directoryId: String) =
        launchStoreWrite("removeCloudScanDirectory") { settingsStore.removeCloudScanDirectory(directoryId) }

    fun addExcludedDirectory(path: String) =
        launchStoreWrite("addExcludedDirectory") { settingsStore.addExcludedDirectory(path) }

    fun removeExcludedDirectory(path: String) =
        launchStoreWrite("removeExcludedDirectory") { settingsStore.removeExcludedDirectory(path) }

    fun toggleExtension(ext: String) =
        launchStoreWrite("toggleExtension") { settingsStore.toggleSupportedExtension(ext) }

    fun setMinFileSizeKb(sizeKb: Int) =
        launchStoreWrite("setMinFileSizeKb") { settingsStore.updateMinFileSizeKb(sizeKb) }

    fun setAutoSyncOnLaunch(enabled: Boolean) =
        launchStoreWrite("setAutoSyncOnLaunch") { settingsStore.updateAutoSyncOnLaunch(enabled) }

    fun setDiscoverTabVisibility(visibility: DiscoverTabVisibility) =
        launchStoreWrite("setDiscoverTabVisibility") { settingsStore.updateDiscoverTabVisibility(visibility) }

    private fun launchStoreWrite(action: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: IOException) {
                Log.w(TAG, "Failed to update book management setting: $action", e)
            }
        }
    }

    private companion object {
        const val TAG = "BookManagementVM"
    }
}
