package com.dollchestra.aperire.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import org.robolectric.RuntimeEnvironment
import com.dollchestra.aperire.domain.library.BookManagementSettings
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.library.ImportSortBy
import com.dollchestra.aperire.domain.library.ImportSortOrder
import com.dollchestra.aperire.domain.system.CloudServiceType
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SyncSettings
import com.dollchestra.aperire.domain.system.WebDavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PreferenceStoresTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun appearanceStore_roundTripAndColdBootMirror() = runBlocking {
        val store = AppearanceSettingsStore(context)
        val target = AppearanceSettings(
            darkMode = DarkModePreference.Dark,
            amoledDark = true,
            seedColorHex = "#6200EE",
            tertiarySeedColorHex = "#03DAC5",
            paletteStyle = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
            contrastLevel = ContrastLevelPreference.High,
        )

        store.updateSettings(target)

        val flowValue = store.settingsFlow.first()
        assertEquals(target, flowValue)

        val syncValue = AppearanceSettingsStore.getInitialSettingsSync(context)
        assertEquals(target, syncValue)

        store.updateTertiarySeedColor(null)
        assertNull(store.settingsFlow.first().tertiarySeedColorHex)
        assertNull(AppearanceSettingsStore.getInitialSettingsSync(context).tertiarySeedColorHex)
    }

    @Test
    fun appearanceStore_concurrentUpdatesKeepMirrorConsistent() = runBlocking {
        val primaryStore = AppearanceSettingsStore(context)
        val secondaryStore = AppearanceSettingsStore(context)
        val modes = listOf(DarkModePreference.Dark, DarkModePreference.Light, DarkModePreference.System)
        val seeds = listOf("#6200EE", "#03DAC5", "#B00020", "#1E88E5")
        val styles = listOf(
            PaletteStylePreference.Expressive,
            PaletteStylePreference.TonalSpot,
            PaletteStylePreference.Vibrant
        )

        coroutineScope {
            repeat(24) { index ->
                val store = if (index % 2 == 0) primaryStore else secondaryStore
                launch(Dispatchers.Default) {
                    when (index % 5) {
                        0 -> store.updateDarkMode(modes[index % modes.size])
                        1 -> store.updateAmoledDark(index % 2 == 0)
                        2 -> store.updateSeedColor(seeds[index % seeds.size])
                        3 -> store.updatePaletteStyle(styles[index % styles.size])
                        else -> store.updateSpecVersion(
                            if (index % 2 == 0) ColorSpecVersion.Spec2025 else ColorSpecVersion.Spec2021
                        )
                    }
                }
            }
        }

        val flowValue = primaryStore.settingsFlow.first()
        val syncValue = AppearanceSettingsStore.getInitialSettingsSync(context)
        assertEquals(flowValue, syncValue)
    }

    @Test
    fun bookManagementStore_directoryManipulation() = runBlocking {
        val store = BookManagementSettingsStore(context)
        val testDir = "content://com.android.externalstorage.documents/tree/primary%3ANovels"

        store.addScanDirectory(testDir)
        var settings = store.settingsFlow.first()
        assertTrue(settings.scanDirectories.contains(testDir))

        store.addScanDirectory(testDir)
        settings = store.settingsFlow.first()
        assertEquals(1, settings.scanDirectories.count { it == testDir })

        store.removeScanDirectory(testDir)
        settings = store.settingsFlow.first()
        assertFalse(settings.scanDirectories.contains(testDir))
    }

    @Test
    fun bookManagementStore_portableSettingsCloudDirsAndExtensionGuard() = runBlocking {
        val store = BookManagementSettingsStore(context)
        val localDir = "content://com.android.externalstorage.documents/tree/primary%3ALocal"
        val excludedDir = "content://com.android.externalstorage.documents/tree/primary%3ALocal%2FSkip"
        val cloudDir = CloudScanDirectory(
            id = "WebDAV:/Novels",
            serviceType = CloudServiceType.WebDAV,
            remotePathOrId = "/Novels",
            displayName = "Novels",
            displayPath = "/Novels",
        )

        store.addScanDirectory(localDir)
        store.addExcludedDirectory(excludedDir)
        store.addCloudScanDirectory(cloudDir)
        store.addCloudScanDirectory(cloudDir.copy(id = "WebDAV:/Novels#dup"))
        assertEquals(1, store.settingsFlow.first().cloudScanDirectories.size)

        store.updatePortableSettings(
            BookManagementSettings(
                scanDirectories = listOf("should_be_ignored"),
                excludedDirectories = listOf("should_be_ignored"),
                cloudScanDirectories = emptyList(),
                supportedExtensions = setOf("epub"),
                minFileSizeKb = 100,
                autoSyncOnLaunch = false,
                importGroupByDirectory = false,
                importSortBy = ImportSortBy.Size,
                importSortOrder = ImportSortOrder.Descending,
                hideImportedBooks = true,
                discoverTabVisibility = DiscoverTabVisibility.AlwaysHide,
            )
        )

        val updated = store.settingsFlow.first()
        assertEquals(listOf(localDir), updated.scanDirectories)
        assertEquals(listOf(excludedDir), updated.excludedDirectories)
        assertEquals(listOf(cloudDir), updated.cloudScanDirectories)
        assertEquals(setOf("epub"), updated.supportedExtensions)
        assertEquals(100, updated.minFileSizeKb)
        assertFalse(updated.autoSyncOnLaunch)
        assertFalse(updated.importGroupByDirectory)
        assertEquals(ImportSortBy.Size, updated.importSortBy)
        assertEquals(ImportSortOrder.Descending, updated.importSortOrder)
        assertTrue(updated.hideImportedBooks)
        assertEquals(DiscoverTabVisibility.AlwaysHide, updated.discoverTabVisibility)

        // Last remaining extension must not be removed.
        store.toggleSupportedExtension("epub")
        assertEquals(setOf("epub"), store.settingsFlow.first().supportedExtensions)

        store.removeCloudScanDirectory(cloudDir.id)
        assertTrue(store.settingsFlow.first().cloudScanDirectories.isEmpty())
    }

    @Test
    fun bookManagementSettingsStore_migratesNewExtensionsWithoutReEnablingDisabled() {
        val (merged, seen) = BookManagementSettingsStore.mergeNewExtensionsIntoSupported(
            currentSupported = setOf("epub"),
            seenExtensions = emptySet(),
        )
        assertEquals(setOf("epub", "fb2", "azw"), merged)
        assertEquals(setOf("fb2", "azw"), seen)

        val (unchanged, unchangedSeen) = BookManagementSettingsStore.mergeNewExtensionsIntoSupported(
            currentSupported = setOf("epub"),
            seenExtensions = setOf("fb2", "azw"),
        )
        assertEquals(setOf("epub"), unchanged)
        assertEquals(setOf("fb2", "azw"), unchangedSeen)

        val (partial, partialSeen) = BookManagementSettingsStore.mergeNewExtensionsIntoSupported(
            currentSupported = setOf("epub", "fb2"),
            seenExtensions = setOf("fb2"),
        )
        assertEquals(setOf("epub", "fb2", "azw"), partial)
        assertEquals(setOf("fb2", "azw"), partialSeen)
    }

    @Test
    fun syncSettingsStore_fullUpdate() = runBlocking {
        val store = SyncSettingsStore(context)
        val initial = store.settingsFlow.first()
        assertTrue(initial.syncReadingProgress)

        val updated = SyncSettings(
            syncReadingProgress = false,
            syncAnnotations = false,
            syncCategories = true,
            syncHistory = false,
            syncSettings = true
        )
        store.updateSettings(updated)

        val result = store.settingsFlow.first()
        assertEquals(updated, result)
    }

    @Test
    fun webDavConfigStore_roundTripAndClear() = runBlocking {
        val store = WebDavConfigStore(context)
        val config = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "sayaka",
            password = "",
            rootDirectory = "/CustomAperire"
        )

        store.updateConfig(config)
        store.recordUpload(99999L)
        val result = store.configFlow.first()
        assertEquals(config.serverUrl, result.serverUrl)
        assertEquals(config.username, result.username)
        assertEquals(config.rootDirectory, result.rootDirectory)
        assertEquals(99999L, store.lastUploadTimeFlow.first())

        store.clearConfig()
        val cleared = store.configFlow.first()
        assertEquals("", cleared.serverUrl)
        assertEquals("", cleared.username)
        assertEquals(WebDavConfig().rootDirectory, cleared.rootDirectory)
        assertEquals(0L, store.lastUploadTimeFlow.first())
    }

    @Test
    fun readingSettingsStore_isolatedMarginAndTapGrid() = runBlocking {
        val store = ReadingSettingsStore(context)
        val initial = store.settingsFlow.first()
        val default = com.dollchestra.aperire.domain.reader.ReadingSettings.DEFAULT

        assertEquals(default.pagePaddingTopDp, initial.pagePaddingTopDp, 0.01f)
        assertEquals(default.pagePaddingBottomDp, initial.pagePaddingBottomDp, 0.01f)

        store.updatePageMargins(36f, default.pagePaddingBottomDp, default.pagePaddingLeftDp, default.pagePaddingRightDp)
        val afterTop = store.settingsFlow.first()
        assertEquals(36f, afterTop.pagePaddingTopDp, 0.01f)
        assertEquals(default.pagePaddingBottomDp, afterTop.pagePaddingBottomDp, 0.01f)

        val updatedActions = default.customTapGridActions.toMutableList().also {
            it[4] = com.dollchestra.aperire.domain.reader.ReaderTapAction.NextPage
        }
        store.updateCustomTapGrid(default.customTapGridX1, default.customTapGridX2, default.customTapGridY1, default.customTapGridY2, updatedActions)
        val afterCell = store.settingsFlow.first()
        assertEquals(com.dollchestra.aperire.domain.reader.ReaderTapAction.NextPage, afterCell.customTapGridActions[4])

        store.applyStatusBarPreset(com.dollchestra.aperire.domain.reader.StatusBarLayoutPreset.Book)
        store.updateStatusBarFollowBookFont(true)
        store.updateSideEdgeSlots(
            left = listOf(
                com.dollchestra.aperire.domain.reader.SideEdgeComponent.JumpTrail,
                com.dollchestra.aperire.domain.reader.SideEdgeComponent.ChapterEdgeRail
            ),
            right = listOf(com.dollchestra.aperire.domain.reader.SideEdgeComponent.EdgeBrightness)
        )
        store.updateJumpTrailDisplayMode(com.dollchestra.aperire.domain.reader.JumpTrailDisplayMode.Always)
        store.updateChapterEdgeRailMode(com.dollchestra.aperire.domain.reader.ChapterEdgeRailMode.OnDrag)
        val afterPreset = store.settingsFlow.first()
        assertEquals(com.dollchestra.aperire.domain.reader.StatusBarLayoutPreset.Book, afterPreset.matchedStatusBarPreset())
        assertTrue(afterPreset.statusBarFollowBookFont)
        assertEquals(
            listOf(
                com.dollchestra.aperire.domain.reader.SideEdgeComponent.JumpTrail,
                com.dollchestra.aperire.domain.reader.SideEdgeComponent.ChapterEdgeRail
            ),
            afterPreset.leftEdgeComponents
        )
        assertEquals(
            listOf(com.dollchestra.aperire.domain.reader.SideEdgeComponent.EdgeBrightness),
            afterPreset.rightEdgeComponents
        )
        assertEquals(com.dollchestra.aperire.domain.reader.JumpTrailDisplayMode.Always, afterPreset.jumpTrailDisplayMode)
        assertEquals(com.dollchestra.aperire.domain.reader.ChapterEdgeRailMode.OnDrag, afterPreset.chapterEdgeRailMode)

        store.resetStatusBarSettings()
        val afterReset = store.settingsFlow.first()
        assertEquals(default.statusBarFontSizeSp, afterReset.statusBarFontSizeSp, 0.01f)
        assertEquals(default.headerLeftComponents, afterReset.headerLeftComponents)
        assertEquals(default.footerLeftComponents, afterReset.footerLeftComponents)
        assertEquals(default.footerRightComponents, afterReset.footerRightComponents)
        assertFalse(afterReset.statusBarFollowBookFont)
        assertEquals(default.leftEdgeComponents, afterReset.leftEdgeComponents)
        assertEquals(default.rightEdgeComponents, afterReset.rightEdgeComponents)
        assertEquals(default.jumpTrailDisplayMode, afterReset.jumpTrailDisplayMode)
        assertEquals(default.chapterEdgeRailMode, afterReset.chapterEdgeRailMode)
    }

    @Test
    fun readingSettingsStore_singleThemeIdAndCustomFontsCorruptionBoundary() = runBlocking {
        val store = ReadingSettingsStore(context)
        val fontsKey = stringPreferencesKey("custom_fonts_serialized")
        val sampleFont = CustomFontItem(
            id = "custom_font_1",
            name = "Source Serif",
            fileName = "source_serif.ttf",
            fileSize = 2048L,
            classification = FontClassification.Serif
        )

        store.updateSelectedThemeId("sunset")
        assertEquals("sunset", store.settingsFlow.first().selectedThemeId)

        val customTheme = com.dollchestra.aperire.domain.reader.ReaderThemeItem(
            id = "custom_atom",
            name = "Atom",
            isBuiltIn = false,
            lightBgHex = "#FFFFFF",
            lightTextHex = "#111111",
            darkBgHex = "#000000",
            darkTextHex = "#EEEEEE"
        )
        store.addCustomTheme(customTheme)
        store.renameCustomTheme("custom_atom", "Atom Renamed")
        val afterRename = store.settingsFlow.first()
        assertEquals("custom_atom", afterRename.selectedThemeId)
        assertEquals("Atom Renamed", afterRename.customThemes.first().name)
        store.deleteCustomTheme("custom_atom", fallbackThemeId = "wheat")
        val afterDelete = store.settingsFlow.first()
        assertTrue(afterDelete.customThemes.none { it.id == "custom_atom" })
        assertEquals("wheat", afterDelete.selectedThemeId)

        val validJson = store.serializeCustomFonts(listOf(sampleFont))
        val validParsed = store.parseCustomFontsResult(validJson)
        assertTrue(validParsed is ReadingSettingsStore.CustomFontsParseResult.Valid)
        assertEquals(listOf(sampleFont), (validParsed as ReadingSettingsStore.CustomFontsParseResult.Valid).items)
        assertEquals(listOf(sampleFont), store.cachedFontsForRaw(validJson))

        val corruptedJson = "{corrupted-custom-fonts-json"
        val corruptedParsed = store.parseCustomFontsResult(corruptedJson)
        assertTrue(corruptedParsed is ReadingSettingsStore.CustomFontsParseResult.Corrupted)
        assertNull(store.cachedFontsForRaw(corruptedJson))
        assertEquals(listOf(sampleFont), store.cachedFontsForRaw(validJson))

        try {
            context.readingDataStore.edit { prefs ->
                prefs[fontsKey] = corruptedJson
            }
            assertEquals(emptyList<CustomFontItem>(), store.settingsFlow.first().customFonts)
            assertNull(store.cachedFontsForRaw(corruptedJson))

            try {
                store.updateCustomFonts(listOf(sampleFont))
                fail("Expected IllegalStateException when overwriting corrupted custom fonts")
            } catch (expected: IllegalStateException) {
                assertNotNull(expected.message)
            }

            val persistedAfterRejection = context.readingDataStore.data.first()[fontsKey]
            assertEquals(corruptedJson, persistedAfterRejection)
        } finally {
            context.readingDataStore.edit { prefs ->
                prefs.remove(fontsKey)
            }
        }
    }

    @Test
    fun readingSettingsStore_coldBootMirrorPreservesThemeAndDarkModeImmediately() = runBlocking {
        val store = ReadingSettingsStore(context)
        store.warmup()
        store.updateSelectedThemeId("paper")
        store.updateThemeMode(DarkModePreference.Dark)

        val persisted = store.settingsState.first {
            it.selectedThemeId == "paper" && it.themeMode == DarkModePreference.Dark
        }
        assertEquals("paper", persisted.selectedThemeId)
        assertEquals(DarkModePreference.Dark, persisted.themeMode)

        val mirrored = ReadingSettingsStore.getInitialSettingsSync(context)
        assertEquals("paper", mirrored.selectedThemeId)
        assertEquals(DarkModePreference.Dark, mirrored.themeMode)

        val freshStore = ReadingSettingsStore(context)
        assertEquals("paper", freshStore.settingsState.value.selectedThemeId)
        assertEquals(DarkModePreference.Dark, freshStore.settingsState.value.themeMode)
    }

    @Test
    fun readingSettingsStore_updatePortableSettingsPreservesLocalFonts() = runBlocking {
        val store = ReadingSettingsStore(context)
        val localFont = CustomFontItem(
            id = "custom_local",
            name = "Local Serif",
            fileName = "font_local.ttf",
            fileSize = 4096L,
            classification = FontClassification.Serif
        )
        store.updateSettings(
            com.dollchestra.aperire.domain.reader.ReadingSettings(
                fontSizeSp = 18f,
                selectedThemeId = "wheat",
                fontPreset = localFont.id,
                fallbackFontPresets = listOf("serif"),
                customFonts = listOf(localFont),
                customFontSpecimenText = "Local specimen"
            )
        )

        val remoteFont = CustomFontItem(
            id = "custom_remote",
            name = "Remote Sans",
            fileName = "font_remote.ttf",
            fileSize = 8192L,
            classification = FontClassification.SansSerif
        )
        store.updatePortableSettings(
            com.dollchestra.aperire.domain.reader.ReadingSettings(
                fontSizeSp = 22f,
                selectedThemeId = "deep_sea",
                fontPreset = remoteFont.id,
                fallbackFontPresets = listOf("system"),
                customFonts = listOf(remoteFont),
                customFontSpecimenText = "Remote specimen"
            )
        )

        val result = store.settingsFlow.first()
        assertEquals(22f, result.fontSizeSp, 0.01f)
        assertEquals("deep_sea", result.selectedThemeId)
        assertEquals(localFont.id, result.fontPreset)
        assertEquals(listOf("serif"), result.fallbackFontPresets)
        assertEquals(listOf(localFont), result.customFonts)
        assertEquals("Local specimen", result.customFontSpecimenText)
    }

    @Test
    fun bookshelfSettingsStore_roundTripMirrorResetAndPruneDeletedCategory() = runBlocking {
        val store = BookshelfSettingsStore(context)
        store.resetToDefaults()

        val deletedKey = "${BookshelfCategory.Custom.PREFIX}42"
        val keptKey = "${BookshelfCategory.Custom.PREFIX}7"
        val aliasRule = GroupAliasRule(
            id = "alias_1",
            scope = GroupAliasScope.Author,
            canonicalName = "晓夏目",
            aliases = listOf("暁なつめ"),
        )

        store.updateViewMode(BookshelfViewMode.List)
        store.updateListDensity(BookshelfListDensity.Compact)
        store.updateListStyle(BookshelfListStyle.Flat)
        store.updateGridProgressStyle(BookshelfGridProgressStyle.BottomBar)
        store.updateListProgressStyle(BookshelfListProgressStyle.Badge)
        store.updateShowCategoryBar(false)
        store.updateStartupCategoryKey(deletedKey)
        store.updateCategoryViewConfig(deletedKey) { it.copy(viewMode = BookshelfViewMode.List) }
        store.updateCategoryViewConfig(keptKey) { it.copy(groupBy = BookshelfGroupBy.Author) }
        store.upsertGroupAliasRule(aliasRule)
        store.setPinnedItems(bookUuids = setOf("book-uuid-1"), pinned = true)

        val current = store.settingsState.value
        assertEquals(BookshelfViewMode.List, current.viewMode)
        assertEquals(BookshelfListDensity.Compact, current.listDensity)
        assertEquals(BookshelfListStyle.Flat, current.listStyle)
        assertEquals(BookshelfGridProgressStyle.BottomBar, current.gridProgressStyle)
        assertEquals(BookshelfListProgressStyle.Badge, current.listProgressStyle)
        assertFalse(current.showCategoryBar)
        assertEquals(deletedKey, current.startupCategoryKey)
        assertEquals(2, current.categoryViewConfigs.size)
        assertEquals(listOf(aliasRule), current.groupAliasRules)
        assertTrue("book-uuid-1" in current.pinnedBookUuids)

        val freshBeforePrune = BookshelfSettingsStore(context)
        assertEquals(current, freshBeforePrune.settingsState.value)

        store.pruneDeletedCategoryId(42L)
        val afterPrune = store.settingsFlow.first()
        assertNull(afterPrune.startupCategoryKey)
        assertFalse(deletedKey in afterPrune.categoryViewConfigs)
        assertTrue(keptKey in afterPrune.categoryViewConfigs)
        assertEquals(afterPrune, BookshelfSettingsStore(context).settingsState.value)

        store.resetPreferencesToDefaults()
        val afterReset = store.settingsFlow.first()
        assertFalse(afterReset.hasCustomPreferences())
        assertEquals(BookshelfViewMode.Grid, afterReset.viewMode)
        assertEquals(BookshelfListStyle.Card, afterReset.listStyle)
        assertTrue(afterReset.showCategoryBar)
        assertEquals(listOf(aliasRule), afterReset.groupAliasRules)
        assertTrue("book-uuid-1" in afterReset.pinnedBookUuids)
        assertTrue(keptKey in afterReset.categoryViewConfigs)
    }

    @Test
    fun bookshelfSettingsStore_concurrentUpdatesKeepMirrorConsistent() = runBlocking {
        val primaryStore = BookshelfSettingsStore(context)
        val secondaryStore = BookshelfSettingsStore(context)
        primaryStore.resetToDefaults()

        coroutineScope {
            repeat(20) { index ->
                val store = if (index % 2 == 0) primaryStore else secondaryStore
                launch(Dispatchers.Default) {
                    when (index % 5) {
                        0 -> store.updateViewMode(
                            if (index % 2 == 0) BookshelfViewMode.List else BookshelfViewMode.Grid
                        )
                        1 -> store.updateGridColumns((index % 5) + 2)
                        2 -> store.updateSkeuomorphicCover(index % 2 == 0)
                        3 -> store.updateShowCategoryCount(index % 3 == 0)
                        else -> store.updateResumeReaderOnLaunch(index % 2 == 0)
                    }
                }
            }
        }

        val persisted = primaryStore.settingsFlow.first()
        val mirrored = BookshelfSettingsStore(context).settingsState.value
        assertEquals(persisted, mirrored)
    }

    @Test
    fun interactionStore_defaultsEnabledAndPersistsAcrossInstances() = runBlocking {
        val store = InteractionSettingsStore(context)
        assertTrue(store.hapticFeedbackEnabled.first())
        assertTrue(store.predictiveBackEnabled.first())

        store.setHapticFeedbackEnabled(false)
        store.setPredictiveBackEnabled(false)
        assertFalse(store.hapticFeedbackEnabled.value)
        assertFalse(store.predictiveBackEnabled.value)
        assertFalse(InteractionSettingsStore.isHapticFeedbackEnabledSync())

        val reloaded = InteractionSettingsStore(context)
        assertFalse(reloaded.hapticFeedbackEnabled.first())
        assertFalse(reloaded.predictiveBackEnabled.first())

        reloaded.setHapticFeedbackEnabled(true)
        reloaded.setPredictiveBackEnabled(true)
        assertTrue(InteractionSettingsStore.isHapticFeedbackEnabledSync())
        assertTrue(InteractionSettingsStore(context).hapticFeedbackEnabled.first())
        assertTrue(InteractionSettingsStore(context).predictiveBackEnabled.first())
    }

    @Test
    fun bookshelfSettingsStore_roamOverridesIsolateFromGridAndMigrateLegacyArrangement() = runBlocking {
        val store = BookshelfSettingsStore(context)
        store.resetToDefaults()

        store.updateGroupBy(BookshelfGroupBy.Author)
        store.updateSortBy(BookshelfSortBy.Title)
        store.updateSortOrder(BookshelfSortOrder.Ascending)
        store.updateViewMode(BookshelfViewMode.Roam)

        val inheritedRoam = store.settingsFlow.first()
        assertEquals(BookshelfGroupBy.Author, inheritedRoam.effectiveGroupBy)
        assertEquals(BookshelfSortBy.Title, inheritedRoam.effectiveSortBy)
        assertEquals(BookshelfSortOrder.Ascending, inheritedRoam.effectiveSortOrder)
        assertNull(inheritedRoam.roamGroupBy)

        // Editing in Roam sets roam overrides without overwriting Grid/List base values.
        store.updateGroupBy(BookshelfGroupBy.CoverHue)
        store.updateSortOrder(BookshelfSortOrder.Random)
        val afterRoamEdit = store.settingsFlow.first()
        assertEquals(BookshelfGroupBy.CoverHue, afterRoamEdit.effectiveGroupBy)
        assertEquals(BookshelfSortOrder.Random, afterRoamEdit.effectiveSortOrder)
        assertEquals(BookshelfSortBy.Title, afterRoamEdit.effectiveSortBy)
        assertEquals(BookshelfGroupBy.Author, afterRoamEdit.groupBy)
        assertEquals(BookshelfSortOrder.Ascending, afterRoamEdit.sortOrder)

        // Editing sortBy in Grid updates un-overridden Roam sortBy while keeping CoverHue & Random isolated.
        store.updateViewMode(BookshelfViewMode.Grid)
        store.updateSortBy(BookshelfSortBy.FileSize)
        store.updateViewMode(BookshelfViewMode.Roam)
        val reloaded = BookshelfSettingsStore(context).settingsFlow.first()
        assertEquals(BookshelfGroupBy.CoverHue, reloaded.effectiveGroupBy)
        assertEquals(BookshelfSortOrder.Random, reloaded.effectiveSortOrder)
        assertEquals(BookshelfSortBy.FileSize, reloaded.effectiveSortBy)

        // Legacy roam_arrangement=CoverHue in DataStore and category_view_configs JSON migrates cleanly.
        val legacyArrangementKey = stringPreferencesKey("roam_arrangement")
        val categoryConfigsKey = stringPreferencesKey("category_view_configs")
        context.bookshelfDataStore.edit { prefs ->
            prefs.clear()
            prefs[stringPreferencesKey("view_mode")] = BookshelfViewMode.Roam.name
            prefs[legacyArrangementKey] = "CoverHue"
            prefs[categoryConfigsKey] =
                """{"custom:5":{"viewMode":"Roam","roamArrangement":"CoverHue","groupBy":"None"}}"""
        }

        val migratedStore = BookshelfSettingsStore(context)
        val migrated = migratedStore.settingsFlow.first()
        assertEquals(BookshelfGroupBy.CoverHue, migrated.roamGroupBy)
        assertEquals(BookshelfGroupBy.CoverHue, migrated.effectiveGroupBy)
        assertEquals(
            BookshelfGroupBy.CoverHue,
            migrated.categoryViewConfigs["custom:5"]?.roamGroupBy,
        )

        migratedStore.updateSortOrder(BookshelfSortOrder.Ascending)
        val rawPrefsAfterWrite = context.bookshelfDataStore.data.first()
        assertNull(rawPrefsAfterWrite[legacyArrangementKey])
        assertEquals(BookshelfGroupBy.CoverHue.name, rawPrefsAfterWrite[stringPreferencesKey("roam_group_by")])
    }
}
