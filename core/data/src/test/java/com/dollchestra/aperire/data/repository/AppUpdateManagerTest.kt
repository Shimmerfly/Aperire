package com.dollchestra.aperire.data.repository

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.UpdateSettingsStore
import com.dollchestra.aperire.domain.system.UpdateSettings
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdateManagerTest {

    private val createdScopes = mutableListOf<CoroutineScope>()
    private val tempDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        createdScopes.forEach { it.cancel() }
        createdScopes.clear()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
        AppDataRegistry.resetForTest()
    }

    private fun createIsolatedStore(): UpdateSettingsStore {
        val dir = Files.createTempDirectory("update_store_test_${UUID.randomUUID()}").toFile()
        tempDirs.add(dir)
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        createdScopes.add(storeScope)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = storeScope,
            produceFile = { File(dir, "update_settings.preferences_pb") },
        )
        return UpdateSettingsStore(dataStore)
    }

    @Test
    fun autoCheck_queuesAutoPromptAndEnforcesCooldown() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = createIsolatedStore()
        val requestCount = AtomicInteger(0)
        var nowMs = 1_000_000L
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockClient(requestCount) { releaseJson(tag = "v0.2.0") }
        )

        val manager = createManager(
            context = context,
            repository = repository,
            store = store,
            clockMs = { nowMs },
        )

        manager.checkForUpdatesIfDue()?.join()

        assertEquals(1, requestCount.get())
        assertTrue(manager.state.value.checkState is UpdateCheckState.Available)
        assertEquals("v0.2.0", manager.state.value.pendingAutoPromptReleaseKey)
        assertEquals(nowMs, store.settingsFlow.first().lastAutoCheckAtMs)

        manager.presentPendingAutoPromptIfEligible()
        assertEquals(UpdateSheetTrigger.AutoPrompt, manager.state.value.activeSheetTrigger)
        assertNull(manager.state.value.pendingAutoPromptReleaseKey)

        manager.dismissUpdateSheet()
        assertNull(manager.state.value.activeSheetTrigger)

        nowMs += 60_000L
        manager.checkForUpdatesIfDue()?.join()
        assertEquals(1, requestCount.get())

        nowMs += UpdateSettings.STABLE_CHECK_COOLDOWN_MS
        manager.checkForUpdatesIfDue()?.join()
        assertEquals(2, requestCount.get())
        assertNull(manager.state.value.pendingAutoPromptReleaseKey)
    }

    @Test
    fun availableState_doesNotBlockFutureReleasesInSameProcess() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = createIsolatedStore()
        val requestCount = AtomicInteger(0)
        var remoteTag = "v0.2.0"
        var nowMs = 1_000_000L
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockClient(requestCount) { releaseJson(tag = remoteTag) }
        )

        val manager = createManager(
            context = context,
            repository = repository,
            store = store,
            clockMs = { nowMs },
        )
        manager.checkForUpdatesIfDue()?.join()
        manager.presentPendingAutoPromptIfEligible()
        manager.dismissUpdateSheet()
        assertTrue(manager.state.value.checkState is UpdateCheckState.Available)

        remoteTag = "v0.3.0"
        nowMs += UpdateSettings.STABLE_CHECK_COOLDOWN_MS + 1L
        manager.checkForUpdatesIfDue()?.join()

        assertEquals("v0.3.0", (manager.state.value.checkState as UpdateCheckState.Available).release.tagName)
        assertEquals("v0.3.0", manager.state.value.pendingAutoPromptReleaseKey)
    }

    @Test
    fun skipRelease_suppressesAutoPromptForSameVersionButAllowsManualAndNewerRelease() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = createIsolatedStore()
        val requestCount = AtomicInteger(0)
        var remoteTag = "v0.2.0"
        var nowMs = 1_000_000L
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockClient(requestCount) { releaseJson(tag = remoteTag) }
        )

        val manager = createManager(
            context = context,
            repository = repository,
            store = store,
            clockMs = { nowMs },
        )
        manager.checkForUpdatesIfDue()?.join()
        manager.presentPendingAutoPromptIfEligible()
        manager.skipCurrentRelease()?.join()

        assertEquals("v0.2.0", store.settingsFlow.first().skippedReleaseKey)
        assertNull(manager.state.value.activeSheetTrigger)

        nowMs += UpdateSettings.STABLE_CHECK_COOLDOWN_MS + 1L
        manager.checkForUpdatesIfDue()?.join()
        assertEquals(2, requestCount.get())
        assertTrue(manager.state.value.checkState is UpdateCheckState.Available)
        assertNull(manager.state.value.pendingAutoPromptReleaseKey)

        manager.checkForUpdatesManually()?.join()
        assertEquals(UpdateSheetTrigger.Manual, manager.state.value.activeSheetTrigger)
        manager.dismissUpdateSheet()

        remoteTag = "v0.3.0"
        nowMs += UpdateSettings.STABLE_CHECK_COOLDOWN_MS + 1L
        manager.checkForUpdatesIfDue()?.join()
        assertEquals("v0.3.0", manager.state.value.pendingAutoPromptReleaseKey)
    }

    @Test
    fun autoCheck_skipsNetworkWhenDisabled() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = createIsolatedStore()
        store.setAutoCheckEnabled(false)
        val requestCount = AtomicInteger(0)
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockClient(requestCount) { releaseJson(tag = "v0.2.0") }
        )

        val manager = createManager(
            context = context,
            repository = repository,
            store = store,
        )
        manager.checkForUpdatesIfDue()?.join()

        assertEquals(0, requestCount.get())
        assertEquals(UpdateCheckState.Idle, manager.state.value.checkState)
    }

    @Test
    fun autoCheck_failureBacksOffPersistentlyWithoutToastOrCooldownLockout() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = createIsolatedStore()
        val requestCount = AtomicInteger(0)
        var nowMs = 1_000_000L
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockClient(requestCount, statusCode = 500) { """{"message":"boom"}""" }
        )

        val manager = createManager(
            context = context,
            repository = repository,
            store = store,
            clockMs = { nowMs },
        )
        val capturedEvents = mutableListOf<AppUpdateEvent>()
        val collector = launch(Dispatchers.Unconfined) {
            manager.events.collect { capturedEvents.add(it) }
        }

        manager.checkForUpdatesIfDue()?.join()

        assertEquals(1, requestCount.get())
        assertEquals(UpdateCheckState.Idle, manager.state.value.checkState)
        assertTrue(capturedEvents.isEmpty())
        assertEquals(0L, store.settingsFlow.first().lastAutoCheckAtMs)

        nowMs += 60_000L
        manager.checkForUpdatesIfDue()?.join()
        assertEquals(1, requestCount.get())

        val freshManager = createManager(
            context = context,
            repository = repository,
            store = store,
            clockMs = { nowMs },
        )
        freshManager.checkForUpdatesIfDue()?.join()
        assertEquals(1, requestCount.get())

        nowMs += 15L * 60L * 1_000L
        manager.checkForUpdatesIfDue()?.join()
        assertEquals(2, requestCount.get())
        collector.cancel()
    }

    @Test
    fun nightlySkip_distinguishesBuildsByVersionCode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = createIsolatedStore()
        val requestCount = AtomicInteger(0)
        var remoteCode = 200L
        var nowMs = 1_000_000L
        val repository = AppUpdateRepository(
            baseOkHttpClient = mockClient(requestCount) {
                nightlyReleaseJson(versionName = "0.1.0-nightly.$remoteCode", versionCode = remoteCode)
            }
        )

        val manager = createManager(
            context = context,
            repository = repository,
            store = store,
            isNightlyBuild = true,
            installedVersionCode = 100L,
            clockMs = { nowMs },
        )
        manager.checkForUpdatesIfDue()?.join()
        assertEquals("nightly:200", manager.state.value.pendingAutoPromptReleaseKey)
        manager.presentPendingAutoPromptIfEligible()
        manager.skipCurrentRelease()?.join()

        remoteCode = 201L
        nowMs = java.time.Instant.parse("2026-12-26T20:00:00Z").toEpochMilli()
        val nextDayManager = createManager(
            context = context,
            repository = repository,
            store = store,
            isNightlyBuild = true,
            installedVersionCode = 100L,
            clockMs = { nowMs },
        )
        nextDayManager.checkForUpdatesIfDue()?.join()
        assertEquals("nightly:201", nextDayManager.state.value.pendingAutoPromptReleaseKey)
    }

    private fun createManager(
        context: Context,
        repository: AppUpdateRepository,
        store: UpdateSettingsStore,
        isNightlyBuild: Boolean = false,
        installedVersionName: String = "0.1.0",
        installedVersionCode: Long = 1L,
        clockMs: () -> Long = { 1_000_000L },
    ): AppUpdateManager {
        val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        createdScopes.add(managerScope)
        return AppUpdateManager(
            context = context,
            updateRepository = repository,
            updateSettingsStore = store,
            isNightlyBuild = isNightlyBuild,
            installedVersionName = installedVersionName,
            installedVersionCode = installedVersionCode,
            supportedAbisProvider = { listOf("arm64-v8a") },
            clockMs = { clockMs() },
            updatesDirProvider = { File(context.cacheDir, "test_updates") },
            apkVerifier = { Result.success(Unit) },
            scope = managerScope,
        )
    }

    private fun mockClient(
        counter: AtomicInteger,
        statusCode: Int = 200,
        bodyProvider: () -> String,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(
            Interceptor { chain ->
                counter.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCode)
                    .message("Mock")
                    .body(bodyProvider().toResponseBody("application/json".toMediaType()))
                    .build()
            }
        )
        .build()

    private fun releaseJson(tag: String): String = """
        {
          "tag_name": "$tag",
          "name": "Aperire $tag",
          "body": "Release notes for $tag",
          "published_at": "2026-12-11T08:00:00Z",
          "html_url": "https://github.com/sayakaho/Aperire/releases/tag/$tag",
          "prerelease": false,
          "assets": []
        }
    """.trimIndent()

    private fun nightlyReleaseJson(versionName: String, versionCode: Long): String = """
        {
          "tag_name": "nightly",
          "name": "Aperire Nightly",
          "body": "<!-- aperire-nightly-meta: versionName=$versionName versionCode=$versionCode -->\nDaily build",
          "published_at": "2026-12-11T08:00:00Z",
          "html_url": "https://github.com/sayakaho/Aperire/releases/tag/nightly",
          "prerelease": true,
          "assets": []
        }
    """.trimIndent()
}
