package com.dollchestra.aperire.ui.settings

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.data.preferences.AppIconSettingsStore
import com.dollchestra.aperire.domain.system.AppIcon
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
}
