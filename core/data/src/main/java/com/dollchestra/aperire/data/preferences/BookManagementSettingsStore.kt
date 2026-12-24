package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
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
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val DATA_STORE_NAME = "book_management_settings"
private val MIGRATED_EXTENSIONS = listOf(BookFormat.FB2.extension, BookFormat.AZW.extension)
private val Context.bookManagementDataStore by preferencesDataStore(name = DATA_STORE_NAME)

class BookManagementSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val migrationCompleted = AtomicBoolean(false)

    private object Keys {
        val SCAN_DIRECTORIES = stringPreferencesKey("scan_directories")
        val CLOUD_SCAN_DIRECTORIES = stringPreferencesKey("cloud_scan_directories")
        val EXCLUDED_DIRECTORIES = stringPreferencesKey("excluded_directories")
        val SUPPORTED_EXTENSIONS = stringSetPreferencesKey("supported_extensions")
        val SEEN_EXTENSIONS = stringSetPreferencesKey("seen_extensions")
        val MIN_FILE_SIZE_KB = intPreferencesKey("min_file_size_kb")
        val AUTO_SYNC_ON_LAUNCH = booleanPreferencesKey("auto_sync_on_launch")
        val SYNC_CLOUD_ON_REFRESH = booleanPreferencesKey("sync_cloud_on_refresh")
        val IMPORT_GROUP_BY_DIRECTORY = booleanPreferencesKey("import_group_by_directory")
        val IMPORT_SORT_BY = stringPreferencesKey("import_sort_by")
        val IMPORT_SORT_ORDER = stringPreferencesKey("import_sort_order")
        val HIDE_IMPORTED_BOOKS = booleanPreferencesKey("hide_imported_books")
        val DISCOVER_TAB_VISIBILITY = stringPreferencesKey("discover_tab_visibility")
    }

    val settingsFlow: Flow<BookManagementSettings> = context.bookManagementDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            scheduleMigrationIfNeeded(preferences)
            preferences.toBookManagementSettings()
        }
        .distinctUntilChanged()

    val settingsState: StateFlow<BookManagementSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        settingsFlow.stateIn(
            scope = cacheScope,
            started = SharingStarted.Eagerly,
            initialValue = BookManagementSettings.DEFAULT,
        )
    }

    fun warmup() {
        settingsState
    }

    private fun scheduleMigrationIfNeeded(preferences: Preferences) {
        if (migrationCompleted.get()) return
        val seen = preferences[Keys.SEEN_EXTENSIONS].orEmpty()
        if (MIGRATED_EXTENSIONS.all { it in seen }) {
            migrationCompleted.set(true)
            return
        }
        if (migrationCompleted.compareAndSet(false, true)) {
            cacheScope.launch {
                runCatching {
                    context.bookManagementDataStore.edit { mutable ->
                        migrateSupportedExtensions(mutable)
                    }
                }.onFailure {
                    migrationCompleted.set(false)
                }
            }
        }
    }

    suspend fun addScanDirectory(path: String) = addPath(Keys.SCAN_DIRECTORIES, path)

    suspend fun removeScanDirectory(path: String) = removePath(Keys.SCAN_DIRECTORIES, path)

    suspend fun addCloudScanDirectory(directory: CloudScanDirectory) {
        context.bookManagementDataStore.edit { preferences ->
            val current = parseCloudDirectories(preferences[Keys.CLOUD_SCAN_DIRECTORIES])
            val exists = current.any {
                it.serviceType == directory.serviceType && it.remotePathOrId == directory.remotePathOrId
            }
            if (!exists) {
                preferences[Keys.CLOUD_SCAN_DIRECTORIES] = json.encodeToString(current + directory)
            }
        }
    }

    suspend fun removeCloudScanDirectory(directoryId: String) {
        if (directoryId.isBlank()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parseCloudDirectories(preferences[Keys.CLOUD_SCAN_DIRECTORIES])
            val next = current.filterNot { it.id == directoryId }
            if (next.size != current.size) {
                preferences[Keys.CLOUD_SCAN_DIRECTORIES] = json.encodeToString(next)
            }
        }
    }

    suspend fun addExcludedDirectory(path: String) = addPath(Keys.EXCLUDED_DIRECTORIES, path)

    suspend fun removeExcludedDirectory(path: String) = removePath(Keys.EXCLUDED_DIRECTORIES, path)

    // At least one extension stays enabled so directory scanning never becomes a silent no-op.
    suspend fun toggleSupportedExtension(ext: String) {
        val normalized = ext.trim().lowercase()
        if (normalized.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            migrateSupportedExtensions(preferences)
            val current = preferences[Keys.SUPPORTED_EXTENSIONS].orEmpty().ifEmpty { BookFormat.DEFAULT_EXTENSIONS }
            if (normalized in current) {
                if (current.size <= 1) return@edit
                preferences[Keys.SUPPORTED_EXTENSIONS] = current - normalized
            } else {
                preferences[Keys.SUPPORTED_EXTENSIONS] = current + normalized
            }
            preferences[Keys.SEEN_EXTENSIONS] = preferences[Keys.SEEN_EXTENSIONS].orEmpty() + normalized
        }
    }

    suspend fun updateMinFileSizeKb(sizeKb: Int) = updateKey(Keys.MIN_FILE_SIZE_KB, sizeKb.coerceAtLeast(0))

    suspend fun updateAutoSyncOnLaunch(enabled: Boolean) = updateKey(Keys.AUTO_SYNC_ON_LAUNCH, enabled)

    suspend fun updateSyncCloudOnRefresh(enabled: Boolean) = updateKey(Keys.SYNC_CLOUD_ON_REFRESH, enabled)

    suspend fun updateImportGroupByDirectory(enabled: Boolean) = updateKey(Keys.IMPORT_GROUP_BY_DIRECTORY, enabled)

    suspend fun updateImportSortBy(sortBy: ImportSortBy) = updateKey(Keys.IMPORT_SORT_BY, sortBy.name)

    suspend fun updateImportSortOrder(order: ImportSortOrder) = updateKey(Keys.IMPORT_SORT_ORDER, order.name)

    suspend fun updateHideImportedBooks(enabled: Boolean) = updateKey(Keys.HIDE_IMPORTED_BOOKS, enabled)

    suspend fun updateDiscoverTabVisibility(visibility: DiscoverTabVisibility) =
        updateKey(Keys.DISCOVER_TAB_VISIBILITY, visibility.name)

    // Writes cross-device preferences only, leaving device-bound SAF and cloud directory bindings untouched.
    suspend fun updatePortableSettings(settings: BookManagementSettings) {
        val target = settings.withoutDirectoryBindings().copy(
            supportedExtensions = settings.supportedExtensions.ifEmpty { BookFormat.DEFAULT_EXTENSIONS },
            minFileSizeKb = settings.minFileSizeKb.coerceAtLeast(0),
        )
        context.bookManagementDataStore.edit { preferences ->
            migrateSupportedExtensions(preferences)
            if (preferences.toBookManagementSettings().withoutDirectoryBindings() == target) return@edit
            preferences[Keys.SUPPORTED_EXTENSIONS] = target.supportedExtensions
            preferences[Keys.MIN_FILE_SIZE_KB] = target.minFileSizeKb
            preferences[Keys.AUTO_SYNC_ON_LAUNCH] = target.autoSyncOnLaunch
            preferences[Keys.SYNC_CLOUD_ON_REFRESH] = target.syncCloudOnRefresh
            preferences[Keys.IMPORT_GROUP_BY_DIRECTORY] = target.importGroupByDirectory
            preferences[Keys.IMPORT_SORT_BY] = target.importSortBy.name
            preferences[Keys.IMPORT_SORT_ORDER] = target.importSortOrder.name
            preferences[Keys.HIDE_IMPORTED_BOOKS] = target.hideImportedBooks
            preferences[Keys.DISCOVER_TAB_VISIBILITY] = target.discoverTabVisibility.name
        }
    }

    suspend fun resetToDefaults() {
        context.bookManagementDataStore.edit { it.clear() }
    }

    private fun Preferences.toBookManagementSettings(): BookManagementSettings {
        val defaults = BookManagementSettings.DEFAULT
        val seen = this[Keys.SEEN_EXTENSIONS].orEmpty()
        val (mergedSupported, _) = mergeNewExtensionsIntoSupported(this[Keys.SUPPORTED_EXTENSIONS], seen)
        return BookManagementSettings(
            scanDirectories = parsePaths(this[Keys.SCAN_DIRECTORIES]),
            cloudScanDirectories = parseCloudDirectories(this[Keys.CLOUD_SCAN_DIRECTORIES]),
            excludedDirectories = parsePaths(this[Keys.EXCLUDED_DIRECTORIES]),
            supportedExtensions = mergedSupported.orEmpty().ifEmpty { BookFormat.DEFAULT_EXTENSIONS },
            minFileSizeKb = this[Keys.MIN_FILE_SIZE_KB] ?: defaults.minFileSizeKb,
            autoSyncOnLaunch = this[Keys.AUTO_SYNC_ON_LAUNCH] ?: defaults.autoSyncOnLaunch,
            syncCloudOnRefresh = this[Keys.SYNC_CLOUD_ON_REFRESH] ?: defaults.syncCloudOnRefresh,
            importGroupByDirectory = this[Keys.IMPORT_GROUP_BY_DIRECTORY] ?: defaults.importGroupByDirectory,
            importSortBy = parseEnumOrDefault(this[Keys.IMPORT_SORT_BY], defaults.importSortBy),
            importSortOrder = parseEnumOrDefault(this[Keys.IMPORT_SORT_ORDER], defaults.importSortOrder),
            hideImportedBooks = this[Keys.HIDE_IMPORTED_BOOKS] ?: defaults.hideImportedBooks,
            discoverTabVisibility = parseEnumOrDefault(this[Keys.DISCOVER_TAB_VISIBILITY], defaults.discoverTabVisibility),
        )
    }

    private fun parseCloudDirectories(raw: String?): List<CloudScanDirectory> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CloudScanDirectory>>(raw) }.getOrDefault(emptyList())
    }

    private fun parsePaths(raw: String?): List<String> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }
    }

    private fun sanitizePath(path: String): String = path.replace("\n", "").replace("\r", "").trim()

    private suspend fun addPath(key: Preferences.Key<String>, path: String) {
        val sanitized = sanitizePath(path)
        if (sanitized.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[key])
            if (sanitized !in current) {
                preferences[key] = (current + sanitized).joinToString("\n")
            }
        }
    }

    private suspend fun removePath(key: Preferences.Key<String>, path: String) {
        val sanitized = sanitizePath(path)
        if (sanitized.isEmpty()) return
        context.bookManagementDataStore.edit { preferences ->
            val current = parsePaths(preferences[key])
            if (sanitized in current) {
                preferences[key] = current.filter { it != sanitized }.joinToString("\n")
            }
        }
    }

    private suspend fun <T> updateKey(key: Preferences.Key<T>, value: T) {
        context.bookManagementDataStore.edit { preferences ->
            if (preferences[key] == value) return@edit
            preferences[key] = value
        }
    }

    private inline fun <reified T : Enum<T>> parseEnumOrDefault(raw: String?, default: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    companion object {
        internal fun migrateSupportedExtensions(preferences: MutablePreferences) {
            val seen = preferences[Keys.SEEN_EXTENSIONS].orEmpty()
            val current = preferences[Keys.SUPPORTED_EXTENSIONS]
            val (mergedSupported, mergedSeen) = mergeNewExtensionsIntoSupported(current, seen)
            if (mergedSupported != null && mergedSupported != current) {
                preferences[Keys.SUPPORTED_EXTENSIONS] = mergedSupported
            }
            if (mergedSeen != seen) {
                preferences[Keys.SEEN_EXTENSIONS] = mergedSeen
            }
        }

        fun mergeNewExtensionsIntoSupported(
            currentSupported: Set<String>?,
            seenExtensions: Set<String>
        ): Pair<Set<String>?, Set<String>> {
            val unseen = MIGRATED_EXTENSIONS.filterNot { it in seenExtensions }
            if (unseen.isEmpty()) return currentSupported to seenExtensions
            val additions = unseen.filterNot { currentSupported.orEmpty().contains(it) }
            val merged = if (currentSupported.isNullOrEmpty() || additions.isEmpty()) {
                currentSupported
            } else {
                currentSupported + additions
            }
            return merged to (seenExtensions + unseen)
        }
    }
}
