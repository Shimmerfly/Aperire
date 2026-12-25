package com.dollchestra.aperire.ui.settings

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.preferences.AppIconSettingsStore
import com.dollchestra.aperire.domain.system.AppIcon
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AppIconManagerTest {

    @Test
    fun applySwitchesExclusivelyAndReadCurrentReflectsActiveAlias() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = AppIconManager(context)
        val pm = context.packageManager

        assertEquals(AppIcon.Default, manager.readCurrent())

        AppIcon.entries.forEach { target ->
            manager.apply(target)
            assertEquals(target, manager.readCurrent())

            AppIcon.entries.forEach { icon ->
                val expected = if (icon == target) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                assertEquals(
                    expected,
                    pm.getComponentEnabledSetting(manager.componentName(icon)),
                )
            }
        }
    }

    @Test
    fun syncIfNeededPreservesLegacySelectionSwitchesForHolidayAndRestoresAfterward() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = AppIconManager(context)
        val store = AppIconSettingsStore(context)

        // Simulate a legacy user who already selected Dark before AppIconSettingsStore existed.
        manager.apply(AppIcon.Dark)

        assertEquals(AppIcon.Dark, manager.syncIfNeeded(store, LocalDate.of(2026, 12, 17)))
        assertEquals(AppIcon.Dark, manager.readCurrent())
        assertEquals(AppIcon.Dark, store.preference.value.baseIcon)

        assertEquals(AppIcon.Christmas, manager.syncIfNeeded(store, LocalDate.of(2026, 12, 24)))
        assertEquals(AppIcon.Christmas, manager.readCurrent())

        assertEquals(AppIcon.Dark, manager.syncIfNeeded(store, LocalDate.of(2026, 12, 29)))
        assertEquals(AppIcon.Dark, manager.readCurrent())
    }

    @Test
    fun syncIfNeededRespectsManualOverrideDuringActiveHoliday() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = AppIconManager(context)
        val store = AppIconSettingsStore(context)
        val christmasEve = LocalDate.of(2026, 12, 24)

        manager.syncIfNeeded(store, christmasEve)
        assertEquals(AppIcon.Christmas, manager.readCurrent())

        store.update { it.onUserSelectIcon(AppIcon.Botanical, christmasEve, ::chineseNewYearDay) }
        manager.apply(AppIcon.Botanical)

        assertEquals(AppIcon.Botanical, manager.syncIfNeeded(store, LocalDate.of(2026, 12, 25)))
        assertEquals(AppIcon.Botanical, manager.readCurrent())
    }

    @Test
    fun chineseNewYearDayMatchesKnownGregorianDatesIncludingSpecialLeapYears() {
        assertEquals(LocalDate.of(2025, 1, 29), chineseNewYearDay(2025))
        assertEquals(LocalDate.of(2026, 2, 17), chineseNewYearDay(2026))
        assertEquals(LocalDate.of(2033, 1, 31), chineseNewYearDay(2033))
        assertEquals(LocalDate.of(2034, 2, 19), chineseNewYearDay(2034))
    }

    @Test
    @Config(sdk = [30])
    fun splashThemeOverlayResolvesMatchingAdaptiveIconOnAndroid11() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val expectedForeground = mapOf(
            AppIcon.Light to R.drawable.ic_launcher_foreground,
            AppIcon.Dark to R.drawable.ic_launcher_dark_foreground,
            AppIcon.Monet to R.drawable.ic_launcher_monet_foreground,
            AppIcon.Sepia to R.drawable.ic_launcher_sepia_foreground,
            AppIcon.Wisteria to R.drawable.ic_launcher_wisteria_foreground,
            AppIcon.Porcelain to R.drawable.ic_launcher_porcelain_foreground,
            AppIcon.Paper to R.drawable.ic_launcher_paper_foreground,
            AppIcon.Botanical to R.drawable.ic_launcher_botanical_foreground,
            AppIcon.Christmas to R.drawable.ic_launcher_christmas_foreground,
            AppIcon.ChineseNewYear to R.drawable.ic_launcher_chinese_new_year_foreground,
        )
        assertEquals(AppIcon.entries.toSet(), expectedForeground.keys)
        assertEquals(expectedForeground.values.toSet(), AppIcon.entries.map { it.foregroundRes }.toSet())

        context.theme.applyStyle(R.style.Theme_App_Starting, true)
        val splashIconAttrId = context.resources.getIdentifier(
            "windowSplashScreenAnimatedIcon",
            "attr",
            context.packageName,
        )
        val unoverridden = context.resolveSplashAnimatedIcon(splashIconAttrId)

        AppIcon.entries.forEach { icon ->
            context.theme.applyStyle(icon.splashThemeOverlayRes, true)
            val resolved = context.resolveSplashAnimatedIcon(splashIconAttrId)
            assertEquals(expectedForeground.getValue(icon), resolved)
            assertTrue(unoverridden != resolved || icon == AppIcon.Light)
        }
    }

    private fun android.content.Context.resolveSplashAnimatedIcon(attrId: Int): Int {
        val typedArray = theme.obtainStyledAttributes(intArrayOf(attrId))
        return try {
            typedArray.getResourceId(0, 0)
        } finally {
            typedArray.recycle()
        }
    }

    @Test
    @Config(sdk = [30])
    fun resolveSplashIconOverlayFollowsEffectivePreferenceIncludingHolidayAndDismissal() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = AppIconSettingsStore(context)
        store.update {
            it.copy(baseIcon = AppIcon.Monet, autoHolidayIcon = true, dismissedHolidayKey = null)
        }

        val splashIconAttrId = context.resources.getIdentifier(
            "windowSplashScreenAnimatedIcon",
            "attr",
            context.packageName,
        )
        context.theme.applyStyle(R.style.Theme_App_Starting, true)
        val baseIcon = context.resolveSplashAnimatedIcon(splashIconAttrId)

        applyCompatSplashIconOverlay(
            context.theme,
            store,
            LocalDate.of(2026, 12, 25),
        )
        val holidayIcon = context.resolveSplashAnimatedIcon(splashIconAttrId)
        assertEquals(AppIcon.Christmas.foregroundRes, holidayIcon)

        store.update { it.onUserSelectIcon(AppIcon.Dark, LocalDate.of(2026, 12, 25), ::chineseNewYearDay) }
        applyCompatSplashIconOverlay(
            context.theme,
            store,
            LocalDate.of(2026, 12, 25),
        )
        assertEquals(AppIcon.Dark.foregroundRes, context.resolveSplashAnimatedIcon(splashIconAttrId))
        assertTrue(baseIcon != AppIcon.Christmas.foregroundRes)
    }

    @Test
    @Config(sdk = [34])
    fun nativeSplashThemeIsNotOverriddenOnAndroid12Plus() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = AppIconSettingsStore(context)
        store.update { it.copy(baseIcon = AppIcon.Dark, autoHolidayIcon = false) }

        context.theme.applyStyle(R.style.Theme_App_Starting, true)
        val splashIconAttrId = context.resources.getIdentifier(
            "windowSplashScreenAnimatedIcon",
            "attr",
            context.packageName,
        )
        val before = context.resolveSplashAnimatedIcon(splashIconAttrId)
        applyCompatSplashIconOverlay(context.theme, store, LocalDate.of(2026, 12, 25))
        assertEquals(before, context.resolveSplashAnimatedIcon(splashIconAttrId))
    }
}
