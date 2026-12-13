package com.dollchestra.aperire.ui.discover

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.book.extractLocalRelativeSubdirectories
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.data.extension.repo.InstalledExtensionRecord
import com.dollchestra.aperire.domain.extension.DateRangeFilterValue
import com.dollchestra.aperire.domain.extension.DateRangePreset
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionAuthSpec
import com.dollchestra.aperire.domain.extension.ExtensionAuthStatus
import com.dollchestra.aperire.domain.extension.ExtensionCapabilities
import com.dollchestra.aperire.domain.extension.ExtensionDownloadSpec
import com.dollchestra.aperire.domain.extension.ExtensionManifest
import com.dollchestra.aperire.domain.extension.FeedSpec
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.FilterOption
import com.dollchestra.aperire.domain.extension.FilterOptionGroup
import com.dollchestra.aperire.domain.extension.FilterPlacement
import com.dollchestra.aperire.domain.extension.FilterRole
import com.dollchestra.aperire.domain.extension.FilterValueMap
import com.dollchestra.aperire.domain.extension.FormFieldSpec
import com.dollchestra.aperire.domain.extension.PagedResult
import com.dollchestra.aperire.domain.extension.RangeFilterValue
import com.dollchestra.aperire.domain.extension.RangePreset
import com.dollchestra.aperire.domain.extension.RemoteWorkSummary
import com.dollchestra.aperire.domain.extension.SettingFieldSpec
import com.dollchestra.aperire.domain.extension.SettingSelectStyle
import com.dollchestra.aperire.domain.extension.UserCollectionSpec
import com.dollchestra.aperire.ui.settings.buildExtensionSettingsDefaults
import com.dollchestra.aperire.ui.settings.buildFormFieldUpdates
import com.dollchestra.aperire.ui.settings.decodeMultiSelectSetting
import com.dollchestra.aperire.ui.settings.encodeMultiSelectSetting
import com.dollchestra.aperire.ui.settings.hasCustomExtensionSettings
import com.dollchestra.aperire.ui.settings.isFormDraftValid
import com.dollchestra.aperire.ui.settings.isValidNumberSettingInput
import com.dollchestra.aperire.ui.settings.normalizeSettingUpdate
import java.io.IOException
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.ui.navigation.extractFirstHttpUrl
import com.dollchestra.aperire.ui.resolveShowDiscoverTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverUiLogicTest {

    @Test
    fun buildDefaultFilters_populatesSelectAndTrueToggleDefaults() {
        val specs = listOf(
            FilterFieldSpec.Select(
                key = "period",
                label = "Period",
                options = listOf(FilterOption("daily", "Daily"), FilterOption("weekly", "Weekly")),
                defaultValue = "daily",
                role = FilterRole.Sort,
                placement = FilterPlacement.Bar,
            ),
            FilterFieldSpec.Toggle(
                key = "exclude_r18",
                label = "Exclude R18",
                defaultValue = true,
            ),
            FilterFieldSpec.Toggle(
                key = "only_completed",
                label = "Completed",
                defaultValue = false,
            ),
            FilterFieldSpec.Text(
                key = "tag",
                label = "Tag",
            ),
        )

        val defaults = buildDefaultFilters(specs)
        assertEquals(mapOf("period" to "daily"), defaults.select)
        assertEquals(mapOf("exclude_r18" to true), defaults.toggle)
        assertEquals(0, countActiveFilters(specs, defaults))
    }

    @Test
    fun countActiveFilters_excludesSortAndCountsAllFilterTypesAndSupportsRemoval() {
        val specs = listOf(
            FilterFieldSpec.Select(
                key = "order",
                label = "Order",
                options = listOf(FilterOption("weekly", "Weekly"), FilterOption("popular", "Popular")),
                defaultValue = "weekly",
                role = FilterRole.Sort,
                placement = FilterPlacement.Bar,
            ),
            FilterFieldSpec.Select(
                key = "status",
                label = "Status",
                options = listOf(FilterOption("all", "All"), FilterOption("completed", "Completed")),
                defaultValue = "all",
            ),
            FilterFieldSpec.Multi(
                key = "conditions",
                label = "Conditions",
                options = listOf(
                    FilterOption("CRUEL", "Cruel"),
                    FilterOption("HAS_PUBLICATION", "Published"),
                ),
                supportsExclude = true,
            ),
            FilterFieldSpec.Range(
                key = "char_count",
                label = "Length",
                unit = "chars",
                presets = listOf(RangePreset("100000-", "Long", min = 100000)),
            ),
            FilterFieldSpec.DateRange(
                key = "published_date",
                label = "Published",
                presets = listOf(DateRangePreset("7days", "7 days")),
            ),
            FilterFieldSpec.Toggle(
                key = "completed",
                label = "Completed",
                defaultValue = false,
            ),
            FilterFieldSpec.Text(
                key = "tag",
                label = "Tag",
            ),
        )

        val modified = FilterValueMap(
            select = mapOf("order" to "popular", "status" to "completed"),
            include = mapOf("conditions" to listOf("HAS_PUBLICATION")),
            exclude = mapOf("conditions" to listOf("CRUEL")),
            range = mapOf("char_count" to RangeFilterValue(preset = "100000-", min = 100000)),
            dateRange = mapOf("published_date" to DateRangeFilterValue(preset = "7days")),
            toggle = mapOf("completed" to true),
            text = mapOf("tag" to "異世界"),
        )
        // Sort field ("order") must not be counted in active filter count.
        assertEquals(6, countActiveFilters(specs, modified))
        assertFalse(specs[0].showsInSheet())
        assertTrue(specs[0].showsInBar())

        val reset = resetFilterValuesPreservingSort(specs, modified)
        assertEquals("popular", reset.select["order"])
        assertEquals("all", reset.select["status"])
        assertEquals(0, countActiveFilters(specs, reset))

        val summaries = buildActiveFilterSummaries(specs, modified)
        val cruelChip = summaries.first { it.fieldKey == "conditions" && it.isExcluded }
        val afterRemove = removeActiveFilterChip(specs, modified, cruelChip)
        assertTrue(afterRemove.exclude["conditions"].isNullOrEmpty())
        assertEquals(listOf("HAS_PUBLICATION"), afterRemove.include["conditions"])

        val grouped = listOf(
            FilterOptionGroup("职业", listOf(FilterOption("knight", "騎士"), FilterOption("mage", "賢者"))),
            FilterOptionGroup("展开", listOf(FilterOption("isekai", "異世界転生"))),
        )
        val filtered = filterOptionGroupsByQuery(grouped, "騎士")
        assertEquals(1, filtered.size)
        assertEquals(listOf("knight"), filtered.first().options.map { it.value })
    }

    @Test
    fun extractFirstHttpUrl_parsesSharedJapaneseTextAndStripsTrailingPunctuation() {
        val shared = "『星降る夜に』 - Example https://source.example/works/16818093074123456789。"
        assertEquals(
            "https://source.example/works/16818093074123456789",
            extractFirstHttpUrl(shared),
        )
        assertEquals(
            "https://source.example/works/123/episodes/456",
            extractFirstHttpUrl("Check this out: https://source.example/works/123/episodes/456!"),
        )
        assertNull(extractFirstHttpUrl("just plain text without a link"))
    }

    @Test
    fun extensionSourceUri_resolvesToOnlinePluginOriginWithoutLocalSubdirs() {
        val uri = "ext://com.example.source/16818093074123456789"
        assertEquals(BookSourceOrigin.ONLINE_PLUGIN, BookSourceOrigin.inferFromUri(uri))

        val book = Book(
            id = 1L,
            bookUuid = "uuid-1",
            title = "Sample",
            source = BookSource(
                bookId = 1L,
                originType = BookSourceOrigin.inferFromUri(uri),
                originUri = uri,
                localFileUri = "/sandbox/sample.epub",
            ),
        )
        assertEquals(BookImportOrigin.OnlinePlugin, book.resolveImportOrigin())
        assertTrue(book.extractLocalRelativeSubdirectories().isEmpty())
    }

    @Test
    fun discoverUiState_derivesCollectionSignInRequirementAndClearsFeedFilters() {
        val caps = ExtensionCapabilities(
            feeds = listOf(
                FeedSpec(
                    id = "rankings",
                    label = "Rankings",
                    filters = listOf(
                        FilterFieldSpec.Select(
                            key = "period",
                            label = "Period",
                            options = listOf(FilterOption("weekly", "Weekly")),
                            defaultValue = "weekly",
                        )
                    ),
                )
            ),
            auth = ExtensionAuthSpec(
                loginUrl = "https://source.example/login",
                cookieDomains = listOf("source.example"),
                collections = listOf(UserCollectionSpec("following", "Following")),
            ),
        )

        val unauthenticatedCollection = DiscoverUiState(
            selectedExtensionId = "com.example.source",
            capabilities = caps,
            activeFeedId = "rankings",
            activeCollectionId = "following",
            authStatus = ExtensionAuthStatus(isLoggedIn = false),
        )
        assertTrue(unauthenticatedCollection.isCollectionSignInRequired)
        assertEquals("following", unauthenticatedCollection.activeCollection?.id)
        assertNull(unauthenticatedCollection.activeFeed)
        assertTrue(unauthenticatedCollection.activeFilterSpecs.isEmpty())

        val authenticatedCollection = unauthenticatedCollection.copy(
            authStatus = ExtensionAuthStatus(isLoggedIn = true, displayName = "Reader"),
        )
        assertFalse(authenticatedCollection.isCollectionSignInRequired)
    }

    @Test
    fun shouldProbeSession_respectsDomainsLoginPathAndCookies() {
        val strictSpec = ExtensionAuthSpec(
            loginUrl = "https://source.example/auth/login",
            cookieDomains = listOf("source.example"),
            requiredCookieNames = listOf("_source_session"),
        )
        val openCookieSpec = strictSpec.copy(requiredCookieNames = emptyList())

        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://accounts.google.com/o/oauth2/auth",
                authSpec = strictSpec,
                domainCookies = mapOf("source.example" to "_source_session=abc"),
            )
        )
        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://source.example.evil.com/my",
                authSpec = openCookieSpec,
                domainCookies = mapOf("source.example" to "session=abc"),
            )
        )
        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://source.example/auth/login?location=%2F",
                authSpec = openCookieSpec,
                domainCookies = mapOf("source.example" to "session=abc"),
            )
        )
        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://source.example/login?next=%2Fmy",
                authSpec = strictSpec,
                domainCookies = mapOf("source.example" to "_source_session=abc"),
            )
        )
        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://source.example/my",
                authSpec = openCookieSpec,
                domainCookies = emptyMap(),
            )
        )
        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://source.example/my",
                authSpec = strictSpec,
                domainCookies = mapOf("source.example" to "other_cookie=1"),
            )
        )
        assertFalse(
            shouldProbeSession(
                finishedUrl = "https://source.example/my",
                authSpec = strictSpec,
                domainCookies = mapOf("source.example" to "_source_session="),
            )
        )
        assertTrue(
            shouldProbeSession(
                finishedUrl = "https://source.example/oauth/login_complete",
                authSpec = strictSpec,
                domainCookies = mapOf("source.example" to "_source_session=xyz"),
            )
        )
        assertTrue(
            shouldProbeSession(
                finishedUrl = "https://source.example/",
                authSpec = openCookieSpec,
                domainCookies = mapOf("source.example" to "session=xyz"),
            )
        )
        assertTrue(
            shouldProbeSession(
                finishedUrl = "https://m.source.example/my",
                authSpec = openCookieSpec,
                domainCookies = mapOf("source.example" to "session=xyz"),
            )
        )
    }

    @Test
    fun cloudTransferUnitProgress_computesTaskAndMixedSnapshotProgress() {
        val spec = ExtensionDownloadSpec(
            extensionId = "com.example.source",
            extensionName = "Example Source",
            remoteWorkId = "999",
            remoteUrl = "https://source.example/works/999",
        )
        val unitTask = TransferTask(
            taskId = "t-ext",
            direction = TransferDirection.Download,
            fileName = "Sample.epub",
            displayTitle = "Sample",
            extensionDownload = spec,
            totalUnits = 10,
            completedUnits = 4,
            status = TransferStatus.Downloading,
        )
        assertTrue(unitTask.isUnitProgress)
        assertEquals(0.4f, unitTask.progress!!, 0.001f)
        assertEquals("https://source.example/works/999", unitTask.remoteDisplayPath)
        assertEquals(1f, unitTask.copy(status = TransferStatus.Importing).progress!!, 0.001f)

        val bytesTask = TransferTask(
            taskId = "t-cloud",
            direction = TransferDirection.Download,
            fileName = "Cloud.epub",
            displayTitle = "Cloud",
            totalBytes = 1000L,
            transferredBytes = 800L,
            status = TransferStatus.Downloading,
        )
        val snapshot = TransferSnapshot(
            tasks = listOf(unitTask, bytesTask),
            activeBatchTaskIds = setOf("t-ext", "t-cloud"),
        )
        assertEquals(0.6f, snapshot.overallProgress!!, 0.001f)
    }

    @Test
    fun zeroDownloadOnlineBook_isReadableExportableAndDoesNotOpenAsCover() {
        val canonicalBook = Book(
            id = 10L,
            bookUuid = "online-uuid",
            title = "Web Novel",
            coverPath = "/covers/online.jpg",
            source = BookSource(
                bookId = 10L,
                originType = BookSourceOrigin.ONLINE_PLUGIN,
                originUri = "ext://com.example.source/work/16818093074123456789",
                localFileUri = null,
            ),
        )
        assertFalse(canonicalBook.hasLocalSource)
        assertTrue(canonicalBook.isOnlineStreamable)
        assertTrue(canonicalBook.isReadable)
        assertTrue(canonicalBook.canExportEpub)
        assertEquals("com.example.source" to "16818093074123456789", canonicalBook.parseOnlineExtensionKey())
        assertFalse(canonicalBook.isOpeningAsCover(0))

        val legacyUriBook = canonicalBook.copy(
            source = canonicalBook.source!!.copy(originUri = "ext://com.example.source/16818093074123456789"),
        )
        assertEquals("com.example.source" to "16818093074123456789", legacyUriBook.parseOnlineExtensionKey())

        val archivedOnlineBook = canonicalBook.copy(shelfState = ShelfState.ARCHIVED)
        assertFalse(archivedOnlineBook.isOnlineStreamable)
        assertFalse(archivedOnlineBook.isReadable)
        assertFalse(archivedOnlineBook.canExportEpub)
    }

    @Test
    fun resolveShowDiscoverTab_autoHidesWithoutInstalledExtensionsAndRespectsOverrides() {
        assertFalse(resolveShowDiscoverTab(DiscoverTabVisibility.Auto, hasInstalledExtensions = false))
        assertTrue(resolveShowDiscoverTab(DiscoverTabVisibility.Auto, hasInstalledExtensions = true))
        assertTrue(resolveShowDiscoverTab(DiscoverTabVisibility.AlwaysShow, hasInstalledExtensions = false))
        assertFalse(resolveShowDiscoverTab(DiscoverTabVisibility.AlwaysHide, hasInstalledExtensions = true))
    }

    @Test
    fun discoverUiState_resetsStaleWorksOnContextChangeAndHandlesPullRefreshFailure() {
        val sampleWork = RemoteWorkSummary(
            workId = "w1",
            title = "Ranking Work",
            authorName = "Author",
            webUrl = "https://source.example/works/w1",
        )
        val extRecord = InstalledExtensionRecord(
            manifest = ExtensionManifest(
                id = "com.example.source",
                name = "Example",
                version = "1.0.0",
                lang = "ja",
                domains = listOf("source.example"),
            ),
        )
        val loadedRanking = DiscoverUiState(
            extensions = listOf(extRecord),
            selectedExtensionId = "com.example.source",
            activeFeedId = "rankings",
            works = listOf(sampleWork),
            page = 3,
            hasNextPage = true,
            isSelectionMode = true,
            selectedWorkIds = setOf("w1"),
        )
        assertFalse(loadedRanking.canPullToRefresh)

        val switchedToRecent = loadedRanking.resetForContextChange(loading = true).copy(activeFeedId = "recent")
        assertTrue(switchedToRecent.works.isEmpty())
        assertEquals(1, switchedToRecent.page)
        assertFalse(switchedToRecent.hasNextPage)
        assertTrue(switchedToRecent.isLoading)
        assertFalse(switchedToRecent.isRefreshing)
        assertFalse(switchedToRecent.isSelectionMode)
        assertFalse(switchedToRecent.canPullToRefresh)
        assertEquals("com.example.source|recent", switchedToRecent.listScopeKey)

        val failedInitial = switchedToRecent.withPageFailure(IOException("connection closed"), append = false)
        assertFalse(failedInitial.isLoading)
        assertTrue(failedInitial.error is IOException)
        assertTrue(failedInitial.works.isEmpty())

        val reloaded = failedInitial.withPageSuccess(
            PagedResult(items = listOf(sampleWork), page = 1, hasNextPage = false),
            append = false,
        )
        assertTrue(reloaded.canPullToRefresh)
        assertEquals(1, reloaded.works.size)

        // Pull-to-refresh transient failure preserves existing items and clears isRefreshing.
        val failedPull = reloaded.copy(isRefreshing = true).withPageFailure(
            err = IOException("connection closed"),
            append = false,
            isPullRefresh = true,
        )
        assertFalse(failedPull.isRefreshing)
        assertNull(failedPull.error)
        assertEquals(listOf(sampleWork), failedPull.works)

        // Pull-to-refresh auth expiry clears items and flips auth state to logged out.
        val failedPullAuth = reloaded.copy(
            activeCollectionId = "following",
            authStatus = ExtensionAuthStatus(isLoggedIn = true),
            isRefreshing = true,
        ).withPageFailure(
            err = ExtensionAuthRequiredException("com.example.source"),
            append = false,
            isPullRefresh = true,
        )
        assertFalse(failedPullAuth.isRefreshing)
        assertTrue(failedPullAuth.works.isEmpty())
        assertEquals(false, failedPullAuth.authStatus?.isLoggedIn)
        assertTrue(failedPullAuth.error is ExtensionAuthRequiredException)
    }

    @Test
    fun cascadingFilters_clearTransitiveDependentsAndComputeContextKey() {
        val genreSpec = FilterFieldSpec.Select(
            key = "genre",
            label = "Genre",
            options = listOf(FilterOption("all", "All"), FilterOption("fantasy", "Fantasy")),
            defaultValue = "all",
            placement = FilterPlacement.Bar,
        )
        val subGenreSpec = FilterFieldSpec.Select(
            key = "sub_genre",
            label = "Sub-genre",
            defaultValue = "all",
            dynamicOptions = true,
            dependsOn = listOf("genre"),
        )
        val tagSpec = FilterFieldSpec.Multi(
            key = "tags",
            label = "Tags",
            remoteSearch = true,
            dependsOn = listOf("sub_genre"),
        )
        val specs = listOf(genreSpec, subGenreSpec, tagSpec)

        assertTrue(tagSpec.supportsRemoteSearch())
        assertTrue(tagSpec.requiresSubPicker())

        val current = FilterValueMap(
            select = mapOf("genre" to "fantasy", "sub_genre" to "isekai"),
            include = mapOf("tags" to listOf("dragon")),
        )
        val changed = FilterValueMap(
            select = mapOf("genre" to "all", "sub_genre" to "isekai"),
            include = mapOf("tags" to listOf("dragon")),
        )
        val changedKeys = diffChangedFilterKeys(specs, current, changed)
        assertEquals(setOf("genre"), changedKeys)

        val (cleared, affected) = clearDependentFilterValues(specs, changed, changedKeys)
        assertEquals(setOf("sub_genre", "tags"), affected)
        assertEquals("all", cleared.select["sub_genre"])
        assertTrue(cleared.include["tags"].isNullOrEmpty())

        val ctx1 = buildFilterContextKey(tagSpec, current, "drag")
        val ctx2 = buildFilterContextKey(tagSpec, cleared, "drag")
        assertTrue(ctx1.isNotEmpty() && ctx1 != ctx2)
    }

    @Test
    fun extensionSettingsNormalization_handlesKitFieldsValidationAndDefaults() {
        val toggleSpec = SettingFieldSpec.Toggle(key = "r18", label = "R18", defaultValue = false)
        val selectSpec = SettingFieldSpec.Select(
            key = "mirror",
            label = "Mirror",
            style = SettingSelectStyle.Segmented,
            options = listOf(FilterOption("main", "Main"), FilterOption("alt", "Alt")),
            defaultValue = "main",
        )
        val multiSpec = SettingFieldSpec.MultiSelect(
            key = "muted",
            label = "Muted",
            options = listOf(FilterOption("a", "A"), FilterOption("b", "B")),
            defaultValues = listOf("a"),
        )
        val sliderSpec = SettingFieldSpec.Slider(
            key = "concurrency",
            label = "Concurrency",
            defaultValue = 2.0,
            min = 1.0,
            max = 8.0,
            step = 1.0,
        )
        val secretSpec = SettingFieldSpec.Secret(key = "token", label = "API Token")
        val numberSpec = SettingFieldSpec.Number(key = "limit", label = "Limit", defaultValue = 20.0, min = 5.0, max = 50.0)
        val colorSpec = SettingFieldSpec.Color(key = "accent", label = "Accent", defaultValue = "#6750A4")
        val infoSpec = SettingFieldSpec.Info(key = "note", label = "Note", value = "2 req/s")
        val specs = listOf(toggleSpec, selectSpec, multiSpec, sliderSpec, secretSpec, numberSpec, colorSpec, infoSpec)

        assertTrue(isValidNumberSettingInput(numberSpec, ""))
        assertTrue(isValidNumberSettingInput(numberSpec, "25"))
        assertFalse(isValidNumberSettingInput(numberSpec, "3"))
        assertFalse(isValidNumberSettingInput(numberSpec, "99"))
        assertFalse(isValidNumberSettingInput(numberSpec, "abc"))

        val defaults = buildExtensionSettingsDefaults(specs)
        assertEquals("false", defaults["r18"])
        assertEquals("2", defaults["concurrency"])
        assertEquals("#6750A4", defaults["accent"])
        assertEquals(setOf("a"), decodeMultiSelectSetting(defaults["muted"], listOf("a")))

        assertNull(normalizeSettingUpdate(toggleSpec, "false"))
        assertEquals("true", normalizeSettingUpdate(toggleSpec, "true"))
        assertEquals("alt", normalizeSettingUpdate(selectSpec, "alt"))
        assertNull(normalizeSettingUpdate(selectSpec, "main"))
        assertNull(normalizeSettingUpdate(sliderSpec, "2"))
        assertEquals("8", normalizeSettingUpdate(sliderSpec, "99"))
        assertNull(normalizeSettingUpdate(secretSpec, "   "))
        assertEquals("tok_1", normalizeSettingUpdate(secretSpec, " tok_1 "))
        assertEquals("30", normalizeSettingUpdate(numberSpec, "30"))
        assertNull(normalizeSettingUpdate(colorSpec, "#6750a4"))
        assertEquals("#3B82F6", normalizeSettingUpdate(colorSpec, "#3b82f6"))
        assertNull(normalizeSettingUpdate(infoSpec, "ignored"))

        val encodedMulti = encodeMultiSelectSetting(setOf("b", "a"))
        assertEquals(setOf("a", "b"), decodeMultiSelectSetting(encodedMulti, emptyList()))
        assertEquals(encodedMulti, normalizeSettingUpdate(multiSpec, encodedMulti))
        assertNull(normalizeSettingUpdate(multiSpec, encodeMultiSelectSetting(setOf("a"))))

        assertFalse(hasCustomExtensionSettings(specs, emptyMap()))
        assertTrue(hasCustomExtensionSettings(specs, mapOf("r18" to "true")))

        val formSpec = SettingFieldSpec.Form(
            key = "proxy",
            label = "Proxy",
            fields = listOf(
                FormFieldSpec.Text(key = "proxy_host", label = "Host", required = true),
                FormFieldSpec.Number(key = "proxy_port", label = "Port", min = 1.0, max = 65535.0, required = true),
                FormFieldSpec.Secret(key = "proxy_pass", label = "Password"),
                FormFieldSpec.Toggle(key = "proxy_tls", label = "TLS", defaultValue = true),
            ),
        )
        assertFalse(isFormDraftValid(formSpec, mapOf("proxy_host" to "", "proxy_port" to "7890")))
        assertFalse(isFormDraftValid(formSpec, mapOf("proxy_host" to "127.0.0.1", "proxy_port" to "99999")))
        assertTrue(isFormDraftValid(formSpec, mapOf("proxy_host" to "127.0.0.1", "proxy_port" to "7890")))
        assertEquals(
            mapOf(
                "proxy_host" to "127.0.0.1",
                "proxy_port" to "7890",
                "proxy_pass" to null,
                "proxy_tls" to "false",
            ),
            buildFormFieldUpdates(
                formSpec,
                mapOf(
                    "proxy_host" to " 127.0.0.1 ",
                    "proxy_port" to "7890",
                    "proxy_pass" to "   ",
                    "proxy_tls" to "false",
                ),
            ),
        )
        assertTrue(hasCustomExtensionSettings(listOf(formSpec), mapOf("proxy_host" to "127.0.0.1")))
    }

    @Test
    fun discoverUiState_propagatesAndResetsPaginationCursor() {
        val sampleWork = RemoteWorkSummary(
            workId = "w1",
            title = "Sample",
            authorName = "Author",
            webUrl = "https://source.example/works/w1",
        )
        val page1 = DiscoverUiState().withPageSuccess(
            PagedResult(items = listOf(sampleWork), page = 1, hasNextPage = true, nextCursor = "cursor-2"),
            append = false,
        )
        assertEquals("cursor-2", page1.nextCursor)
        assertTrue(page1.hasNextPage)

        val reset = page1.resetForContextChange(loading = true)
        assertNull(reset.nextCursor)
        assertFalse(reset.hasNextPage)
    }
}
