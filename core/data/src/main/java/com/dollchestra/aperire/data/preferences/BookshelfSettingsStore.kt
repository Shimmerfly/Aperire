package com.dollchestra.aperire.data.preferences

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.appendRecentSearchQuery
import com.dollchestra.aperire.domain.library.mergeGroupsIntoAliasRules
import com.dollchestra.aperire.domain.library.migratePinnedGroupsForAliasMerge
import com.dollchestra.aperire.domain.library.orNoneIfRoamOnly
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy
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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

private const val DATA_STORE_NAME = "bookshelf_settings"
private const val STARTUP_MIRROR_PREFS_NAME = "bookshelf_startup_mirror"
private const val MIRROR_KEY_RESUME_ON_LAUNCH = "resume_reader_on_launch"
private const val MIRROR_KEY_ACTIVE_READER_BOOK_ID = "active_reader_book_id"
private const val MIRROR_KEY_SETTINGS_JSON = "settings_json"
private const val NO_ACTIVE_READER_BOOK_ID = -1L
internal val Context.bookshelfDataStore by preferencesDataStore(name = DATA_STORE_NAME)
private val bookshelfSettingsJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

data class GroupAliasMergeSnapshot(
    val rules: List<GroupAliasRule>,
    val pinnedGroups: Set<BookshelfPinnedGroup>,
)

class BookshelfSettingsStore(context: Context) {
    private val context: Context = context.applicationContext
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingLocalWrites = AtomicInteger(0)

    private object Keys {
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val LEGACY_ROAM_ARRANGEMENT = stringPreferencesKey("roam_arrangement")
        val ROAM_CANVAS_MODE = stringPreferencesKey("roam_canvas_mode")
        val LIST_DENSITY = stringPreferencesKey("list_density")
        val LIST_STYLE = stringPreferencesKey("list_style")
        val GROUP_BY = stringPreferencesKey("group_by")
        val SUB_GROUP_BY = stringPreferencesKey("sub_group_by")
        val SUB_GROUP_STYLE = stringPreferencesKey("sub_group_style")
        val GRID_TITLE_DISPLAY = stringPreferencesKey("grid_title_display")
        val DIRECT_READING = booleanPreferencesKey("direct_reading")
        val RESUME_READER_ON_LAUNCH = booleanPreferencesKey("resume_reader_on_launch")
        val STARTUP_CATEGORY_KEY = stringPreferencesKey("startup_category_key")
        val SKEUOMORPHIC_COVER = booleanPreferencesKey("skeuomorphic_cover")
        val GRID_PROGRESS_STYLE = stringPreferencesKey("grid_progress_style")
        val LIST_PROGRESS_STYLE = stringPreferencesKey("list_progress_style")
        val SHOW_IMPORT_ORIGIN_BADGE = booleanPreferencesKey("show_import_origin_badge")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val SORT_BY = stringPreferencesKey("sort_by")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val ROAM_GROUP_BY = stringPreferencesKey("roam_group_by")
        val ROAM_SUB_GROUP_BY = stringPreferencesKey("roam_sub_group_by")
        val ROAM_SORT_BY = stringPreferencesKey("roam_sort_by")
        val ROAM_SORT_ORDER = stringPreferencesKey("roam_sort_order")
        val SHOW_CATEGORY_BAR = booleanPreferencesKey("show_category_bar")
        val SHOW_CATEGORY_COUNT = booleanPreferencesKey("show_category_count")
        val REMEMBER_CATEGORY_VIEW = booleanPreferencesKey("remember_category_view")
        val CATEGORY_VIEW_CONFIGS = stringPreferencesKey("category_view_configs")
        val GROUP_ALIAS_RULES = stringPreferencesKey("group_alias_rules")
        val PINNED_BOOK_UUIDS = stringPreferencesKey("pinned_book_uuids")
        val PINNED_GROUPS = stringPreferencesKey("pinned_groups")
        val RECENT_SEARCH_QUERIES = stringPreferencesKey("recent_search_queries")
    }

    val settingsFlow: Flow<BookshelfSettings> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> preferences.toBookshelfSettings() }
        .distinctUntilChanged()

    private val initialMirroredSettings: BookshelfSettings? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        readSettingsMirrorOrNull(context)
    }

    @Volatile
    private var lastMirroredSettings: BookshelfSettings? = null

    private val _persistedSettings: MutableStateFlow<BookshelfSettings?> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MutableStateFlow(initialMirroredSettings)
    }

    private val _settingsState: MutableStateFlow<BookshelfSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val initial = initialMirroredSettings?.also { lastMirroredSettings = it }
            ?: BookshelfSettings.DEFAULT
        MutableStateFlow(initial).also { state ->
            cacheScope.launch {
                settingsFlow.collect { persisted ->
                    if (pendingLocalWrites.get() == 0) {
                        state.value = persisted
                        _persistedSettings.value = persisted
                        if (lastMirroredSettings != persisted) {
                            lastMirroredSettings = persisted
                            saveSettingsMirrorSync(context, persisted)
                        }
                    }
                }
            }
        }
    }

    val settingsState: StateFlow<BookshelfSettings> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        _settingsState.asStateFlow()
    }

    /** 仅在冷启动镜像或磁盘配置首次就绪后发射，避免书架首帧以默认布局抢跑造成二次跳变。 */
    val loadedSettingsFlow: Flow<BookshelfSettings>
        get() {
            settingsState
            return _persistedSettings.filterNotNull()
        }

    fun warmup() {
        settingsState
    }

    suspend fun updateViewMode(mode: BookshelfViewMode) {
        mutateSettings { it.copy(viewMode = mode) }
    }

    suspend fun updateRoamCanvasMode(mode: BookshelfRoamCanvasMode) {
        mutateSettings { it.copy(roamCanvasMode = mode) }
    }

    suspend fun updateListDensity(density: BookshelfListDensity) {
        mutateSettings { it.copy(listDensity = density) }
    }

    suspend fun updateListStyle(style: BookshelfListStyle) {
        mutateSettings { it.copy(listStyle = style) }
    }

    suspend fun updateGroupBy(groupBy: BookshelfGroupBy) {
        mutateSettings { it.withGroupByForActiveView(groupBy) }
    }

    suspend fun updateSubGroupBy(subGroupBy: BookshelfGroupBy) {
        mutateSettings { it.withSubGroupByForActiveView(subGroupBy) }
    }

    suspend fun updateSubGroupStyle(style: BookshelfSubGroupStyle) {
        mutateSettings { it.copy(subGroupStyle = style) }
    }

    suspend fun updateGridTitleDisplay(display: BookshelfGridTitleDisplay) {
        mutateSettings { it.copy(gridTitleDisplay = display) }
    }

    suspend fun updateDirectReading(enabled: Boolean) {
        mutateSettings { it.copy(directReading = enabled) }
    }

    suspend fun updateResumeReaderOnLaunch(enabled: Boolean) {
        mutateSettings { it.copy(resumeReaderOnLaunch = enabled) }
    }

    suspend fun updateStartupCategoryKey(categoryKey: String?) {
        mutateSettings { it.copy(startupCategoryKey = categoryKey) }
    }

    suspend fun updateSkeuomorphicCover(enabled: Boolean) {
        mutateSettings { it.copy(skeuomorphicCover = enabled) }
    }

    suspend fun updateGridProgressStyle(style: BookshelfGridProgressStyle) {
        mutateSettings { it.copy(gridProgressStyle = style) }
    }

    suspend fun updateListProgressStyle(style: BookshelfListProgressStyle) {
        mutateSettings { it.copy(listProgressStyle = style) }
    }

    suspend fun updateShowImportOriginBadge(enabled: Boolean) {
        mutateSettings { it.copy(showImportOriginBadge = enabled) }
    }

    suspend fun updateGridColumns(columns: Int) {
        mutateSettings { it.copy(gridColumns = columns) }
    }

    suspend fun updateSortBy(sortBy: BookshelfSortBy) {
        mutateSettings { it.withSortByForActiveView(sortBy) }
    }

    suspend fun updateSortOrder(order: BookshelfSortOrder) {
        mutateSettings { it.withSortOrderForActiveView(order) }
    }

    suspend fun updateShowCategoryBar(showBar: Boolean) {
        mutateSettings { it.copy(showCategoryBar = showBar) }
    }

    suspend fun updateShowCategoryCount(showCount: Boolean) {
        mutateSettings { it.copy(showCategoryCount = showCount) }
    }

    suspend fun updateRememberCategoryView(enabled: Boolean) {
        mutateSettings { it.copy(rememberCategoryView = enabled) }
    }

    suspend fun clearCategoryViewConfigs() {
        mutateSettings { it.copy(categoryViewConfigs = emptyMap()) }
    }

    /** 清理已删除或被合并自定义分类在启动分类与独立视图记忆中的残留键，避免设置页出现失效计数。 */
    suspend fun pruneDeletedCategoryId(categoryId: Long) {
        val targetKey = "${BookshelfCategory.Custom.PREFIX}$categoryId"
        mutateSettings { current ->
            current.copy(
                startupCategoryKey = if (current.startupCategoryKey == targetKey) null else current.startupCategoryKey,
                categoryViewConfigs = if (targetKey in current.categoryViewConfigs) {
                    current.categoryViewConfigs - targetKey
                } else {
                    current.categoryViewConfigs
                },
            )
        }
    }

    suspend fun migrateMergedCategoryId(sourceCategoryId: Long, targetCategoryId: Long) {
        val sourceKey = "${BookshelfCategory.Custom.PREFIX}$sourceCategoryId"
        val targetKey = "${BookshelfCategory.Custom.PREFIX}$targetCategoryId"
        mutateSettings { current ->
            val nextStartup = if (current.startupCategoryKey == sourceKey) targetKey else current.startupCategoryKey
            val nextViewConfigs = if (sourceKey in current.categoryViewConfigs) {
                current.categoryViewConfigs - sourceKey
            } else {
                current.categoryViewConfigs
            }
            current.copy(
                startupCategoryKey = nextStartup,
                categoryViewConfigs = nextViewConfigs,
            )
        }
    }

    suspend fun updateCategoryViewConfig(
        categoryKey: String,
        transform: (BookshelfCategoryViewConfig) -> BookshelfCategoryViewConfig,
    ) {
        mutateSettings { current ->
            val baseConfig = current.categoryViewConfigs[categoryKey] ?: current.currentViewConfig()
            val updated = transform(baseConfig).normalizedConfig()
            if (current.categoryViewConfigs[categoryKey] == updated) {
                current
            } else {
                current.copy(categoryViewConfigs = current.categoryViewConfigs + (categoryKey to updated))
            }
        }
    }

    suspend fun updateSettings(settings: BookshelfSettings) {
        mutateSettings { settings }
    }

    suspend fun upsertGroupAliasRule(rule: GroupAliasRule) {
        mutateSettings { current ->
            val index = current.groupAliasRules.indexOfFirst { it.id == rule.id }
            val updated = if (index >= 0) {
                current.groupAliasRules.toMutableList().apply { set(index, rule) }
            } else {
                current.groupAliasRules + rule
            }
            current.copy(groupAliasRules = updated)
        }
    }

    suspend fun deleteGroupAliasRule(ruleId: String) {
        mutateSettings { current ->
            current.copy(groupAliasRules = current.groupAliasRules.filterNot { it.id == ruleId })
        }
    }

    suspend fun mergeGroupAliasRules(
        scope: GroupAliasScope,
        canonicalName: String,
        sourceNames: List<String>,
    ): GroupAliasMergeSnapshot {
        val previous = mutateSettings { current ->
            val updatedRules = mergeGroupsIntoAliasRules(
                existingRules = current.groupAliasRules,
                scope = scope,
                canonicalName = canonicalName,
                sourceNames = sourceNames,
            )
            if (updatedRules == current.groupAliasRules) {
                current
            } else {
                val migratedPins = migratePinnedGroupsForAliasMerge(
                    pinnedGroups = current.pinnedGroups,
                    previousRules = current.groupAliasRules,
                    updatedRules = updatedRules,
                    scope = scope,
                    canonicalName = canonicalName,
                    sourceNames = sourceNames,
                )
                current.copy(groupAliasRules = updatedRules, pinnedGroups = migratedPins)
            }
        }
        return GroupAliasMergeSnapshot(
            rules = previous.groupAliasRules,
            pinnedGroups = previous.pinnedGroups,
        )
    }

    suspend fun restoreGroupAliasMergeSnapshot(snapshot: GroupAliasMergeSnapshot) {
        mutateSettings { current ->
            current.copy(
                groupAliasRules = snapshot.rules,
                pinnedGroups = snapshot.pinnedGroups,
            )
        }
    }

    suspend fun setPinnedItems(
        bookUuids: Set<String> = emptySet(),
        groups: Set<BookshelfPinnedGroup> = emptySet(),
        pinned: Boolean,
    ) {
        val validBookUuids = bookUuids.filterTo(LinkedHashSet()) { it.isNotBlank() }
        val validGroups = groups.filterTo(LinkedHashSet()) {
            it.type != BookshelfGroupBy.None && it.key.isNotBlank()
        }
        if (validBookUuids.isEmpty() && validGroups.isEmpty()) return

        mutateSettings { current ->
            val nextBooks = if (validBookUuids.isEmpty()) {
                current.pinnedBookUuids
            } else if (pinned) {
                current.pinnedBookUuids + validBookUuids
            } else {
                current.pinnedBookUuids - validBookUuids
            }
            val nextGroups = if (validGroups.isEmpty()) {
                current.pinnedGroups
            } else if (pinned) {
                current.pinnedGroups + validGroups
            } else {
                current.pinnedGroups - validGroups
            }
            current.copy(pinnedBookUuids = nextBooks, pinnedGroups = nextGroups)
        }
    }

    val recentSearchQueriesFlow: Flow<List<String>> = context.bookshelfDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences -> decodeJson(preferences[Keys.RECENT_SEARCH_QUERIES], emptyList<String>()) }
        .distinctUntilChanged()

    suspend fun addRecentSearchQuery(query: String) {
        context.bookshelfDataStore.edit { preferences ->
            val current = decodeJson(preferences[Keys.RECENT_SEARCH_QUERIES], emptyList<String>())
            val updated = appendRecentSearchQuery(current, query)
            if (updated != current) {
                preferences[Keys.RECENT_SEARCH_QUERIES] = bookshelfSettingsJson.encodeToString(updated)
            }
        }
    }

    suspend fun removeRecentSearchQuery(query: String) {
        context.bookshelfDataStore.edit { preferences ->
            val current = decodeJson(preferences[Keys.RECENT_SEARCH_QUERIES], emptyList<String>())
            val updated = current.filterNot { it == query }
            if (updated != current) {
                preferences[Keys.RECENT_SEARCH_QUERIES] = bookshelfSettingsJson.encodeToString(updated)
            }
        }
    }

    suspend fun clearRecentSearchQueries() {
        context.bookshelfDataStore.edit { preferences ->
            preferences.remove(Keys.RECENT_SEARCH_QUERIES)
        }
    }

    suspend fun resetPreferencesToDefaults() {
        mutateSettings { it.withDefaultPreferences() }
    }

    suspend fun resetToDefaults() {
        mutateSettings(clearAll = true) { BookshelfSettings.DEFAULT }
    }

    /** 单源纯变换管线：内存热态与 DataStore 落盘共用同一份 [transform]，消除双份逻辑漂移。 */
    private suspend fun mutateSettings(
        clearAll: Boolean = false,
        transform: (BookshelfSettings) -> BookshelfSettings,
    ): BookshelfSettings {
        var previousPersisted = BookshelfSettings.DEFAULT
        pendingLocalWrites.incrementAndGet()
        val optimistic = _settingsState.updateAndGet { current -> transform(current).normalized() }
        if (_persistedSettings.value != null) {
            _persistedSettings.value = optimistic
        }
        var decremented = false
        try {
            writeMutex.withLock {
                var committedSettings: BookshelfSettings? = null
                try {
                    var changed = false
                    val committed = context.bookshelfDataStore.edit { preferences ->
                        val current = preferences.toBookshelfSettings()
                        previousPersisted = current
                        if (clearAll) {
                            changed = preferences.asMap().isNotEmpty() || current != BookshelfSettings.DEFAULT
                            preferences.clear()
                        } else {
                            val next = transform(current).normalized()
                            changed = next != current
                            if (changed) {
                                preferences.writeDisplayDiff(current, next)
                                preferences.writeOrganizationDiff(current, next)
                            }
                        }
                    }
                    committedSettings = committed.toBookshelfSettings()
                    if (changed || clearAll) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            lastMirroredSettings = committedSettings
                            saveSettingsMirrorSync(context, committedSettings)
                        }
                    }
                } finally {
                    decremented = true
                    if (pendingLocalWrites.decrementAndGet() == 0 && committedSettings != null) {
                        _settingsState.value = committedSettings
                        _persistedSettings.value = committedSettings
                    }
                }
            }
        } finally {
            if (!decremented) {
                pendingLocalWrites.decrementAndGet()
            }
        }
        return previousPersisted
    }

    private fun BookshelfCategoryViewConfig.normalizedConfig(): BookshelfCategoryViewConfig {
        val safeGroupBy = groupBy.orNoneIfRoamOnly()
        val safeSubGroupBy = sanitizeSubGroupBy(safeGroupBy, subGroupBy)
        val safeRoamSubGroupBy = roamSubGroupBy?.let {
            sanitizeSubGroupBy(roamGroupBy ?: safeGroupBy, it)
        }
        return copy(
            groupBy = safeGroupBy,
            subGroupBy = safeSubGroupBy,
            roamSubGroupBy = safeRoamSubGroupBy,
        )
    }

    private fun BookshelfSettings.normalized(): BookshelfSettings {
        val safeGroupBy = groupBy.orNoneIfRoamOnly()
        val safeSubGroupBy = sanitizeSubGroupBy(safeGroupBy, subGroupBy)
        val safeRoamSubGroupBy = roamSubGroupBy?.let {
            sanitizeSubGroupBy(roamGroupBy ?: safeGroupBy, it)
        }
        return copy(
            groupBy = safeGroupBy,
            subGroupBy = safeSubGroupBy,
            roamSubGroupBy = safeRoamSubGroupBy,
            startupCategoryKey = startupCategoryKey?.takeIf { it.isNotBlank() },
            gridColumns = gridColumns.coerceAtLeast(0),
            pinnedBookUuids = pinnedBookUuids.filterTo(LinkedHashSet()) { it.isNotBlank() },
            pinnedGroups = pinnedGroups.filterTo(LinkedHashSet()) {
                it.type != BookshelfGroupBy.None && !it.type.isRoamOnly && it.key.isNotBlank()
            },
        )
    }

    private fun Preferences.toBookshelfSettings(): BookshelfSettings {
        val defaults = BookshelfSettings.DEFAULT
        val groupBy = this[Keys.GROUP_BY].toEnumOrDefault(defaults.groupBy).orNoneIfRoamOnly()
        val rawSubGroupBy = this[Keys.SUB_GROUP_BY].toEnumOrDefault(defaults.subGroupBy)
        val roamGroupBy = this[Keys.ROAM_GROUP_BY]?.toEnumOrNull<BookshelfGroupBy>()
            ?: if (Keys.ROAM_GROUP_BY !in this && this[Keys.LEGACY_ROAM_ARRANGEMENT] == LEGACY_ARRANGEMENT_COVER_HUE) {
                BookshelfGroupBy.CoverHue
            } else {
                null
            }
        val roamSubGroupBy = this[Keys.ROAM_SUB_GROUP_BY]?.toEnumOrNull<BookshelfGroupBy>()?.let {
            sanitizeSubGroupBy(roamGroupBy ?: groupBy, it)
        }
        return BookshelfSettings(
            viewMode = this[Keys.VIEW_MODE].toEnumOrDefault(defaults.viewMode),
            roamCanvasMode = this[Keys.ROAM_CANVAS_MODE].toEnumOrDefault(defaults.roamCanvasMode),
            listDensity = this[Keys.LIST_DENSITY].toEnumOrDefault(defaults.listDensity),
            listStyle = this[Keys.LIST_STYLE].toEnumOrDefault(defaults.listStyle),
            groupBy = groupBy,
            subGroupBy = sanitizeSubGroupBy(groupBy, rawSubGroupBy),
            subGroupStyle = this[Keys.SUB_GROUP_STYLE].toEnumOrDefault(defaults.subGroupStyle),
            gridTitleDisplay = this[Keys.GRID_TITLE_DISPLAY].toEnumOrDefault(defaults.gridTitleDisplay),
            directReading = this[Keys.DIRECT_READING] ?: defaults.directReading,
            resumeReaderOnLaunch = this[Keys.RESUME_READER_ON_LAUNCH] ?: defaults.resumeReaderOnLaunch,
            startupCategoryKey = this[Keys.STARTUP_CATEGORY_KEY]?.takeIf { it.isNotBlank() },
            skeuomorphicCover = this[Keys.SKEUOMORPHIC_COVER] ?: defaults.skeuomorphicCover,
            gridProgressStyle = this[Keys.GRID_PROGRESS_STYLE].toEnumOrDefault(defaults.gridProgressStyle),
            listProgressStyle = this[Keys.LIST_PROGRESS_STYLE].toEnumOrDefault(defaults.listProgressStyle),
            showImportOriginBadge = this[Keys.SHOW_IMPORT_ORIGIN_BADGE] ?: defaults.showImportOriginBadge,
            gridColumns = (this[Keys.GRID_COLUMNS] ?: defaults.gridColumns).coerceAtLeast(0),
            sortBy = this[Keys.SORT_BY].toEnumOrDefault(defaults.sortBy),
            sortOrder = this[Keys.SORT_ORDER].toEnumOrDefault(defaults.sortOrder),
            roamGroupBy = roamGroupBy,
            roamSubGroupBy = roamSubGroupBy,
            roamSortBy = this[Keys.ROAM_SORT_BY]?.toEnumOrNull<BookshelfSortBy>(),
            roamSortOrder = this[Keys.ROAM_SORT_ORDER]?.toEnumOrNull<BookshelfSortOrder>(),
            showCategoryBar = this[Keys.SHOW_CATEGORY_BAR] ?: defaults.showCategoryBar,
            showCategoryCount = this[Keys.SHOW_CATEGORY_COUNT] ?: defaults.showCategoryCount,
            rememberCategoryView = this[Keys.REMEMBER_CATEGORY_VIEW] ?: defaults.rememberCategoryView,
            categoryViewConfigs = decodeCategoryViewConfigs(this[Keys.CATEGORY_VIEW_CONFIGS]),
            groupAliasRules = decodeJson(this[Keys.GROUP_ALIAS_RULES], emptyList()),
            pinnedBookUuids = decodeJson<List<String>>(this[Keys.PINNED_BOOK_UUIDS], emptyList())
                .filterTo(LinkedHashSet()) { it.isNotBlank() },
            pinnedGroups = decodeJson<List<BookshelfPinnedGroup>>(this[Keys.PINNED_GROUPS], emptyList())
                .filterTo(LinkedHashSet()) {
                    it.type != BookshelfGroupBy.None && !it.type.isRoamOnly && it.key.isNotBlank()
                },
        )
    }

    private fun MutablePreferences.writeDisplayDiff(prev: BookshelfSettings, next: BookshelfSettings) {
        if (prev.viewMode != next.viewMode) this[Keys.VIEW_MODE] = next.viewMode.name
        if (prev.roamCanvasMode != next.roamCanvasMode) this[Keys.ROAM_CANVAS_MODE] = next.roamCanvasMode.name
        if (prev.listDensity != next.listDensity) this[Keys.LIST_DENSITY] = next.listDensity.name
        if (prev.listStyle != next.listStyle) this[Keys.LIST_STYLE] = next.listStyle.name
        if (prev.gridTitleDisplay != next.gridTitleDisplay) this[Keys.GRID_TITLE_DISPLAY] = next.gridTitleDisplay.name
        if (prev.gridColumns != next.gridColumns) this[Keys.GRID_COLUMNS] = next.gridColumns
        if (prev.skeuomorphicCover != next.skeuomorphicCover) this[Keys.SKEUOMORPHIC_COVER] = next.skeuomorphicCover
        if (prev.gridProgressStyle != next.gridProgressStyle) {
            this[Keys.GRID_PROGRESS_STYLE] = next.gridProgressStyle.name
        }
        if (prev.listProgressStyle != next.listProgressStyle) {
            this[Keys.LIST_PROGRESS_STYLE] = next.listProgressStyle.name
        }
        if (prev.showImportOriginBadge != next.showImportOriginBadge) {
            this[Keys.SHOW_IMPORT_ORIGIN_BADGE] = next.showImportOriginBadge
        }
        if (prev.directReading != next.directReading) this[Keys.DIRECT_READING] = next.directReading
        if (prev.resumeReaderOnLaunch != next.resumeReaderOnLaunch) {
            this[Keys.RESUME_READER_ON_LAUNCH] = next.resumeReaderOnLaunch
        }
        if (prev.startupCategoryKey != next.startupCategoryKey) {
            val key = next.startupCategoryKey
            if (key == null) remove(Keys.STARTUP_CATEGORY_KEY) else this[Keys.STARTUP_CATEGORY_KEY] = key
        }
    }

    private fun MutablePreferences.writeOrganizationDiff(prev: BookshelfSettings, next: BookshelfSettings) {
        if (prev.groupBy != next.groupBy) this[Keys.GROUP_BY] = next.groupBy.name
        if (prev.subGroupBy != next.subGroupBy) {
            this[Keys.SUB_GROUP_BY] = sanitizeSubGroupBy(next.groupBy, next.subGroupBy).name
        }
        if (prev.subGroupStyle != next.subGroupStyle) this[Keys.SUB_GROUP_STYLE] = next.subGroupStyle.name
        if (prev.sortBy != next.sortBy) this[Keys.SORT_BY] = next.sortBy.name
        if (prev.sortOrder != next.sortOrder) this[Keys.SORT_ORDER] = next.sortOrder.name
        writeRoamOverridesDiff(prev, next)
        if (prev.showCategoryBar != next.showCategoryBar) this[Keys.SHOW_CATEGORY_BAR] = next.showCategoryBar
        if (prev.showCategoryCount != next.showCategoryCount) this[Keys.SHOW_CATEGORY_COUNT] = next.showCategoryCount
        if (prev.rememberCategoryView != next.rememberCategoryView) {
            this[Keys.REMEMBER_CATEGORY_VIEW] = next.rememberCategoryView
        }
        if (prev.categoryViewConfigs != next.categoryViewConfigs) {
            if (next.categoryViewConfigs.isEmpty()) {
                remove(Keys.CATEGORY_VIEW_CONFIGS)
            } else {
                this[Keys.CATEGORY_VIEW_CONFIGS] = bookshelfSettingsJson.encodeToString(next.categoryViewConfigs)
            }
        }
        if (prev.groupAliasRules != next.groupAliasRules) {
            this[Keys.GROUP_ALIAS_RULES] = bookshelfSettingsJson.encodeToString(next.groupAliasRules)
        }
        if (prev.pinnedBookUuids != next.pinnedBookUuids) {
            this[Keys.PINNED_BOOK_UUIDS] = bookshelfSettingsJson.encodeToString(next.pinnedBookUuids.toList())
        }
        if (prev.pinnedGroups != next.pinnedGroups) {
            this[Keys.PINNED_GROUPS] = bookshelfSettingsJson.encodeToString(next.pinnedGroups.toList())
        }
    }

    private fun MutablePreferences.writeRoamOverridesDiff(prev: BookshelfSettings, next: BookshelfSettings) {
        if (prev.roamGroupBy != next.roamGroupBy || (next.roamGroupBy != null && Keys.ROAM_GROUP_BY !in this)) {
            writeOptionalEnum(Keys.ROAM_GROUP_BY, next.roamGroupBy)
        }
        remove(Keys.LEGACY_ROAM_ARRANGEMENT)
        if (prev.roamSubGroupBy != next.roamSubGroupBy) {
            writeOptionalEnum(Keys.ROAM_SUB_GROUP_BY, next.roamSubGroupBy)
        }
        if (prev.roamSortBy != next.roamSortBy) {
            writeOptionalEnum(Keys.ROAM_SORT_BY, next.roamSortBy)
        }
        if (prev.roamSortOrder != next.roamSortOrder) {
            writeOptionalEnum(Keys.ROAM_SORT_ORDER, next.roamSortOrder)
        }
    }

    private fun <T : Enum<T>> MutablePreferences.writeOptionalEnum(
        key: Preferences.Key<String>,
        value: T?,
    ) {
        if (value == null) remove(key) else this[key] = value.name
    }

    private inline fun <reified T> decodeJson(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return runCatching { bookshelfSettingsJson.decodeFromString<T>(raw) }
            .getOrDefault(default)
    }

    private fun decodeCategoryViewConfigs(raw: String?): Map<String, BookshelfCategoryViewConfig> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = bookshelfSettingsJson.parseToJsonElement(raw) as? JsonObject ?: return emptyMap()
            decodeCategoryViewConfigsObject(root).mapValues { (_, config) -> config.normalizedConfig() }
        }.getOrDefault(emptyMap())
    }

    companion object {
        private const val TAG = "BookshelfSettingsStore"
        private const val LEGACY_ARRANGEMENT_COVER_HUE = "CoverHue"
        private val writeMutex = Mutex()

        private fun decodeCategoryViewConfigsObject(root: JsonObject): Map<String, BookshelfCategoryViewConfig> =
            buildMap(root.size) {
                root.forEach { (key, value) ->
                    val obj = value as? JsonObject
                    val decoded = obj?.let(::decodeCategoryViewConfigObject)
                    if (decoded != null) {
                        put(key, decoded)
                    }
                }
            }

        private fun decodeCategoryViewConfigObject(obj: JsonObject): BookshelfCategoryViewConfig? {
            val base = runCatching {
                bookshelfSettingsJson.decodeFromJsonElement<BookshelfCategoryViewConfig>(obj)
            }.getOrNull() ?: return null
            val legacyArrangement = (obj["roamArrangement"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            return if (base.roamGroupBy == null && legacyArrangement == LEGACY_ARRANGEMENT_COVER_HUE) {
                base.copy(roamGroupBy = BookshelfGroupBy.CoverHue)
            } else {
                base
            }
        }

        private fun startupMirrorPrefs(context: Context) =
            context.applicationContext.getSharedPreferences(STARTUP_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)

        fun preloadStartupMirror(context: Context) {
            startupMirrorPrefs(context)
        }

        private fun readSettingsMirrorOrNull(context: Context): BookshelfSettings? {
            val raw = startupMirrorPrefs(context)
                .getString(MIRROR_KEY_SETTINGS_JSON, null)
                ?.takeIf { it.isNotBlank() }
                ?: return null
            return runCatching {
                val root = bookshelfSettingsJson.parseToJsonElement(raw) as? JsonObject ?: return null
                val decoded = bookshelfSettingsJson.decodeFromJsonElement<BookshelfSettings>(root)
                val legacyArrangement = (root["roamArrangement"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val migratedTopLevel = if (decoded.roamGroupBy == null && legacyArrangement == LEGACY_ARRANGEMENT_COVER_HUE) {
                    decoded.copy(roamGroupBy = BookshelfGroupBy.CoverHue)
                } else {
                    decoded
                }
                val rawConfigs = root["categoryViewConfigs"] as? JsonObject
                if (rawConfigs == null) {
                    migratedTopLevel
                } else {
                    migratedTopLevel.copy(categoryViewConfigs = decodeCategoryViewConfigsObject(rawConfigs))
                }
            }.getOrNull()
        }

        private fun saveSettingsMirrorSync(context: Context, settings: BookshelfSettings) {
            val serialized = runCatching { bookshelfSettingsJson.encodeToString(settings) }.getOrNull()
            val committed = startupMirrorPrefs(context).edit().apply {
                putBoolean(MIRROR_KEY_RESUME_ON_LAUNCH, settings.resumeReaderOnLaunch)
                if (serialized != null) {
                    putString(MIRROR_KEY_SETTINGS_JSON, serialized)
                }
            }.commit()
            if (!committed) {
                Log.w(TAG, "Failed to commit bookshelf startup mirror synchronously")
            }
        }

        /**
         * 记录用户当前是否正停留在阅读器及对应书籍 ID（`null` 表示已主动离开阅读器）。
         * 仅在主动导航切换时调用，不随进程回收清空，用于冷启动判断退出前停留界面。
         */
        fun recordActiveReaderBookId(context: Context, bookId: Long?) {
            startupMirrorPrefs(context).edit()
                .putLong(MIRROR_KEY_ACTIVE_READER_BOOK_ID, bookId ?: NO_ACTIVE_READER_BOOK_ID)
                .apply()
        }

        /**
         * 冷启动同步读取：当开启自动续读且上次退出时停留在阅读器，返回待恢复的 `bookId`，否则返回 `null`。
         */
        fun getStartupResumeReaderBookIdSync(context: Context): Long? {
            val prefs = startupMirrorPrefs(context)
            if (!prefs.getBoolean(MIRROR_KEY_RESUME_ON_LAUNCH, BookshelfSettings.DEFAULT.resumeReaderOnLaunch)) {
                return null
            }
            val bookId = prefs.getLong(MIRROR_KEY_ACTIVE_READER_BOOK_ID, NO_ACTIVE_READER_BOOK_ID)
            return bookId.takeIf { it > 0L }
        }
    }
}
