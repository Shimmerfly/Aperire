package com.dollchestra.aperire.ui.reader.settings

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class ReaderSettingsViewModelTest {

    private lateinit var context: Context
    private lateinit var settingsStore: ReadingSettingsStore
    private val activeStores = mutableListOf<ViewModelStore>()
    private val activeJobs = mutableListOf<Job>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        settingsStore = ReadingSettingsStore(context)
        runBlocking {
            settingsStore.updateSettings(ReadingSettings.DEFAULT)
        }
    }

    @After
    fun tearDown() {
        activeStores.forEach { it.clear() }
        activeStores.clear()
        runBlocking {
            activeJobs.forEach { job ->
                job.cancel()
                job.join()
            }
        }
        activeJobs.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun createViewModel(
        flushScope: CoroutineScope? = null
    ): Pair<ReaderSettingsViewModel, ViewModelStore> {
        val vmStore = ViewModelStore()
        activeStores.add(vmStore)

        val scope = flushScope ?: run {
            val job = SupervisorJob()
            activeJobs.add(job)
            CoroutineScope(job + Dispatchers.IO)
        }

        val viewModel = ReaderSettingsViewModel(
            application = context as Application,
            settingsStore = settingsStore,
            flushScope = scope
        )
        vmStore.put("settings", viewModel)
        return Pair(viewModel, vmStore)
    }

    private fun drainMainUntil(
        timeoutMs: Long = 3000L,
        predicate: (ReadingSettings) -> Boolean
    ): ReadingSettings {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val snapshot = runBlocking(Dispatchers.IO) { settingsStore.settingsFlow.first() }
            if (predicate(snapshot)) return snapshot
            Thread.sleep(10L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val finalSnapshot = runBlocking(Dispatchers.IO) { settingsStore.settingsFlow.first() }
        if (!predicate(finalSnapshot)) {
            throw AssertionError("Settings condition was not satisfied within ${timeoutMs}ms: $finalSnapshot")
        }
        return finalSnapshot
    }

    @Test
    fun debounceEpoch_rapidSliderUpdatesProtectAgainstStaleValues() {
        val (viewModel, _) = createViewModel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.onTypographyAction(TypographyAction.SetFontSizeSp(18f))
        assertEquals(18f, viewModel.settings.value.fontSizeSp, 0.01f)
        assertTrue(viewModel.hasPendingTypographyCommit)

        viewModel.onTypographyAction(TypographyAction.SetFontSizeSp(22f))
        assertEquals(22f, viewModel.settings.value.fontSizeSp, 0.01f)
        assertTrue(viewModel.hasPendingTypographyCommit)

        // 模拟外部/旧磁盘变更回弹，内存中最新的未决变更不受旧值覆盖
        runBlocking(Dispatchers.IO) {
            settingsStore.updateTypographySliderSettings(
                fontSizeSp = 14f,
                fontWeight = 400,
                lineHeightMultiplier = 1.4f,
                paragraphSpacingDp = 8f,
                letterSpacingSp = 0f,
                wordSpacingSp = 0f,
                indentChars = 2f
            )
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val afterStaleDisk = viewModel.settings.value.fontSizeSp
        assertEquals(22f, afterStaleDisk, 0.01f)
        assertTrue(viewModel.hasPendingTypographyCommit)

        runBlocking(Dispatchers.IO) {
            viewModel.flushPendingChanges()
        }
        assertFalse(viewModel.hasPendingTypographyCommit)

        val persisted = runBlocking(Dispatchers.IO) { settingsStore.settingsFlow.first() }
        assertEquals(22f, persisted.fontSizeSp, 0.01f)
    }

    @Test
    fun flushPendingChanges_immediatePersistenceEvenWhenCallerScopeCancelled() = runBlocking {
        val (viewModel, _) = createViewModel()

        viewModel.onTypographyAction(TypographyAction.SetFontSizeSp(25f))
        viewModel.onPageThemeAction(PageThemeAction.SetMarginTopDp(48f))
        viewModel.onControlsAction(ControlsAction.SetScrollStepFraction(0.65f))
        viewModel.onPageThemeAction(PageThemeAction.SetStatusBarFontSize(15f))

        assertTrue(viewModel.hasPendingTypographyCommit)
        assertTrue(viewModel.hasPendingMarginsCommit)
        assertTrue(viewModel.hasPendingControlsCommit)
        assertTrue(viewModel.hasPendingStatusBarCommit)

        // 在被取消的协程内调用 flushPendingChanges，由于内部受 NonCancellable 保护，落库不可阻断
        val callerJob = launch(Dispatchers.Default) {
            cancel(CancellationException("Simulated caller navigation teardown"))
            viewModel.flushPendingChanges()
        }
        callerJob.join()

        assertFalse(viewModel.hasPendingTypographyCommit)
        assertFalse(viewModel.hasPendingMarginsCommit)
        assertFalse(viewModel.hasPendingControlsCommit)
        assertFalse(viewModel.hasPendingStatusBarCommit)

        val persisted = settingsStore.settingsFlow.first()
        assertEquals(25f, persisted.fontSizeSp, 0.01f)
        assertEquals(48f, persisted.pagePaddingTopDp, 0.01f)
        assertEquals(0.65f, persisted.scrollStepFraction, 0.01f)
        assertEquals(15f, persisted.statusBarFontSizeSp, 0.01f)
    }

    @Test
    fun onCleared_flushesPendingChangesWithoutSilentDataLoss() = runBlocking {
        val bgJob = SupervisorJob()
        activeJobs.add(bgJob)
        val flushScope = CoroutineScope(bgJob + Dispatchers.IO)

        val (viewModel, _) = createViewModel(flushScope = flushScope)

        viewModel.onTypographyAction(TypographyAction.SetFontSizeSp(28f))
        viewModel.onPageThemeAction(PageThemeAction.SetMarginBottomDp(50f))
        assertTrue(viewModel.hasPendingTypographyCommit)
        assertTrue(viewModel.hasPendingMarginsCommit)

        // 反射调用 onCleared 模拟 ViewModel 销毁
        val onClearedMethod = ReaderSettingsViewModel::class.java.getDeclaredMethod("onCleared")
        onClearedMethod.isAccessible = true
        onClearedMethod.invoke(viewModel)

        // 等待后台 NonCancellable 任务执行完毕
        runBlocking(Dispatchers.IO) {
            var retries = 50
            while (retries-- > 0) {
                val persisted = settingsStore.settingsFlow.first()
                if (persisted.fontSizeSp == 28f && persisted.pagePaddingBottomDp == 50f) break
                kotlinx.coroutines.delay(20L)
            }
        }

        val persisted = settingsStore.settingsFlow.first()
        assertEquals(28f, persisted.fontSizeSp, 0.01f)
        assertEquals(50f, persisted.pagePaddingBottomDp, 0.01f)
    }

    @Test
    fun atomicCustomThemeTransaction_addAndDeleteMaintainsConsistency() {
        val (viewModel, _) = createViewModel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val customTheme1 = ReaderThemeItem(
            id = "custom_theme_alpha",
            name = "Alpha Theme",
            isBuiltIn = false,
            lightBgHex = "#FAFAFA",
            lightTextHex = "#111111",
            darkBgHex = "#121212",
            darkTextHex = "#EEEEEE"
        )

        viewModel.onPageThemeAction(PageThemeAction.AddCustomTheme(customTheme1))

        var persisted = drainMainUntil {
            it.customThemes.any { t -> t.id == "custom_theme_alpha" } &&
                it.selectedThemeId == "custom_theme_alpha"
        }
        assertTrue(persisted.customThemes.any { it.id == "custom_theme_alpha" })
        assertEquals("custom_theme_alpha", persisted.selectedThemeId)

        val customTheme2 = ReaderThemeItem(
            id = "custom_theme_beta",
            name = "Beta Theme",
            isBuiltIn = false,
            lightBgHex = "#F0F0F0",
            lightTextHex = "#222222",
            darkBgHex = "#202020",
            darkTextHex = "#DDDDDD"
        )
        viewModel.onPageThemeAction(PageThemeAction.AddCustomTheme(customTheme2))

        persisted = drainMainUntil {
            it.selectedThemeId == "custom_theme_beta" && it.customThemes.size == 2
        }
        assertEquals("custom_theme_beta", persisted.selectedThemeId)
        assertEquals(2, persisted.customThemes.size)

        // 删除当前激活的 custom_theme_beta，原子回退至 custom_theme_alpha
        viewModel.onPageThemeAction(
            PageThemeAction.DeleteCustomTheme(
                themeId = "custom_theme_beta",
                fallbackThemeId = "custom_theme_alpha"
            )
        )

        persisted = drainMainUntil {
            it.customThemes.none { t -> t.id == "custom_theme_beta" } &&
                it.selectedThemeId == "custom_theme_alpha"
        }
        assertFalse(persisted.customThemes.any { it.id == "custom_theme_beta" })
        assertEquals("custom_theme_alpha", persisted.selectedThemeId)
    }

    @Test
    fun atomicCustomFontTransaction_updateAndFallbackMaintainsConsistency() = runBlocking {
        val fontItem = CustomFontItem(
            id = "custom_font_1",
            name = "Test Font",
            fileName = "test.ttf",
            fileSize = 1024L,
            classification = FontClassification.Serif
        )

        settingsStore.updateCustomFonts(listOf(fontItem), fontPreset = "custom_font_1")

        var persisted = settingsStore.settingsFlow.first()
        assertEquals(listOf(fontItem), persisted.customFonts)
        assertEquals("custom_font_1", persisted.fontPreset)

        settingsStore.updateCustomFonts(emptyList(), fontPreset = "system")

        persisted = settingsStore.settingsFlow.first()
        assertTrue(persisted.customFonts.isEmpty())
        assertEquals("system", persisted.fontPreset)
    }

    @Test
    fun fallbackFontStack_addMoveRemoveAndPrimaryDedup() {
        val (viewModel, _) = createViewModel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val customLatin = CustomFontItem(id = "custom_latin", name = "Literata", fileName = "latin.ttf")
        val customCjk = CustomFontItem(id = "custom_cjk", name = "LXGW", fileName = "cjk.ttf")
        runBlocking(Dispatchers.IO) {
            settingsStore.updateCustomFonts(listOf(customLatin, customCjk), fontPreset = "custom_latin")
        }
        drainMainUntil { it.fontPreset == "custom_latin" && it.customFonts.size == 2 }

        viewModel.addFallbackFont("custom_cjk")
        viewModel.addFallbackFont("serif")
        var persisted = drainMainUntil {
            it.fallbackFontPresets == listOf("custom_cjk", "serif") &&
                viewModel.settings.value.fallbackFontPresets == listOf("custom_cjk", "serif")
        }
        assertEquals(listOf("custom_cjk", "serif"), persisted.fallbackFontPresets)

        viewModel.moveFallbackFont(1, 0)
        persisted = drainMainUntil { it.fallbackFontPresets == listOf("serif", "custom_cjk") }
        assertEquals(listOf("serif", "custom_cjk"), persisted.fallbackFontPresets)

        // Moving primary down (0 -> 1) promotes the first fallback to primary atomically.
        viewModel.moveFontInStack(0, 1)
        persisted = drainMainUntil {
            it.fontPreset == "serif" && it.fallbackFontPresets == listOf("custom_latin", "custom_cjk")
        }
        assertEquals("serif", persisted.fontPreset)
        assertEquals(listOf("custom_latin", "custom_cjk"), persisted.fallbackFontPresets)

        // Moving the second slot up (1 -> 0) restores it to primary.
        viewModel.moveFontInStack(1, 0)
        persisted = drainMainUntil {
            it.fontPreset == "custom_latin" && it.fallbackFontPresets == listOf("serif", "custom_cjk")
        }
        assertEquals("custom_latin", persisted.fontPreset)
        assertEquals(listOf("serif", "custom_cjk"), persisted.fallbackFontPresets)

        viewModel.setFontPreset("custom_cjk")
        persisted = drainMainUntil {
            it.fontPreset == "custom_cjk" && it.fallbackFontPresets == listOf("serif")
        }
        assertEquals("custom_cjk", persisted.fontPreset)
        assertEquals(listOf("serif"), persisted.fallbackFontPresets)

        viewModel.removeFallbackFont("serif")
        persisted = drainMainUntil { it.fallbackFontPresets.isEmpty() }
        assertTrue(persisted.fallbackFontPresets.isEmpty())
    }

    @Test
    fun resetTypography_discardsPendingSliderCommitAndPreservesCustomFonts() {
        val (viewModel, _) = createViewModel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val customFont = CustomFontItem(id = "custom_font_keep", name = "KeepMe", fileName = "keep.ttf")
        runBlocking(Dispatchers.IO) {
            settingsStore.updateCustomFonts(listOf(customFont), fontPreset = "custom_font_keep")
        }
        drainMainUntil { it.fontPreset == "custom_font_keep" }

        viewModel.onTypographyAction(TypographyAction.SetFontSizeSp(28f))
        viewModel.onTypographyAction(TypographyAction.ToggleCollapseBlankLines(true))
        viewModel.addFallbackFont("serif")
        assertTrue(viewModel.hasPendingTypographyCommit)

        viewModel.onTypographyAction(TypographyAction.ResetTypographySettings)
        assertFalse(viewModel.hasPendingTypographyCommit)

        val persisted = drainMainUntil {
            it.fontSizeSp == ReadingSettings.DEFAULT.fontSizeSp &&
                it.fontPreset == ReadingSettings.DEFAULT.fontPreset &&
                it.fallbackFontPresets.isEmpty() &&
                !it.collapseBlankLines
        }
        assertEquals(ReadingSettings.DEFAULT.fontSizeSp, persisted.fontSizeSp, 0.01f)
        assertEquals(ReadingSettings.DEFAULT.fontPreset, persisted.fontPreset)
        assertTrue(persisted.fallbackFontPresets.isEmpty())
        assertFalse(persisted.collapseBlankLines)
        assertEquals(listOf(customFont), persisted.customFonts)
    }

    @Test
    fun resetTypography_preservesPendingMarginsCommit() {
        val (viewModel, _) = createViewModel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.onTypographyAction(TypographyAction.ToggleCollapseBlankLines(true))
        drainMainUntil { it.collapseBlankLines }

        viewModel.onTypographyAction(TypographyAction.SetFontSizeSp(26f))
        viewModel.onPageThemeAction(PageThemeAction.SetMarginTopDp(44f))
        assertTrue(viewModel.hasPendingTypographyCommit)
        assertTrue(viewModel.hasPendingMarginsCommit)

        viewModel.onTypographyAction(TypographyAction.ResetTypographySettings)
        assertFalse(viewModel.hasPendingTypographyCommit)
        assertTrue(viewModel.hasPendingMarginsCommit)

        drainMainUntil { !it.collapseBlankLines }
        assertTrue(viewModel.hasPendingMarginsCommit)

        viewModel.flushPendingChangesNow()
        val persisted = drainMainUntil {
            !viewModel.hasPendingMarginsCommit &&
                !it.collapseBlankLines &&
                it.pagePaddingTopDp == 44f
        }
        assertFalse(viewModel.hasPendingMarginsCommit)
        assertEquals(ReadingSettings.DEFAULT.fontSizeSp, persisted.fontSizeSp, 0.01f)
        assertEquals(44f, persisted.pagePaddingTopDp, 0.01f)
    }
}
