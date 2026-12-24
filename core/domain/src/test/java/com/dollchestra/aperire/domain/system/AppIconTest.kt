package com.dollchestra.aperire.domain.system

import java.time.LocalDate
import java.time.MonthDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val TEST_CNY_DAYS: Map<Int, LocalDate> = mapOf(
    2025 to LocalDate.of(2025, 1, 29),
    2026 to LocalDate.of(2026, 2, 17),
    2041 to LocalDate.of(2041, 2, 1),
)

private val testChineseNewYearDay: (Int) -> LocalDate = { year ->
    checkNotNull(TEST_CNY_DAYS[year]) { "Missing test CNY anchor for $year" }
}

class AppIconTest {

    @Test
    fun holidayIconsAreDerivedFromHolidayWindowAndPartitionedAfterRegularIcons() {
        assertFalse(AppIcon.Christmas in AppIcon.RegularEntries)
        assertFalse(AppIcon.ChineseNewYear in AppIcon.RegularEntries)
        assertEquals(listOf(AppIcon.Christmas, AppIcon.ChineseNewYear), AppIcon.HolidayEntries)
        assertEquals(AppIcon.RegularEntries + AppIcon.HolidayEntries, AppIcon.entries)
        assertTrue(AppIcon.Christmas.isHoliday)
        assertTrue(AppIcon.ChineseNewYear.isHoliday)
        assertTrue(AppIcon.RegularEntries.none { it.isHoliday })
    }

    @Test
    fun christmasWindowMatchesDecember18ThroughDecember28() {
        assertNull(AppIcon.activeHoliday(LocalDate.of(2026, 12, 17), testChineseNewYearDay))
        assertEquals("2026-christmas", AppIcon.activeHoliday(LocalDate.of(2026, 12, 18), testChineseNewYearDay)?.occurrenceKey)
        assertEquals("2026-christmas", AppIcon.activeHoliday(LocalDate.of(2026, 12, 25), testChineseNewYearDay)?.occurrenceKey)
        assertEquals("2026-christmas", AppIcon.activeHoliday(LocalDate.of(2026, 12, 28), testChineseNewYearDay)?.occurrenceKey)
        assertNull(AppIcon.activeHoliday(LocalDate.of(2026, 12, 29), testChineseNewYearDay))
    }

    @Test
    fun fixedGregorianWindowSharesOccurrenceKeyAcrossYearBoundary() {
        val window = HolidayWindow.FixedGregorian(
            start = MonthDay.of(12, 29),
            end = MonthDay.of(1, 3),
        )
        assertNull(window.occurrenceKeyFor("new_year", LocalDate.of(2026, 12, 28), testChineseNewYearDay))
        assertEquals("2026-new_year", window.occurrenceKeyFor("new_year", LocalDate.of(2026, 12, 31), testChineseNewYearDay))
        assertEquals("2026-new_year", window.occurrenceKeyFor("new_year", LocalDate.of(2027, 1, 2), testChineseNewYearDay))
        assertNull(window.occurrenceKeyFor("new_year", LocalDate.of(2027, 1, 4), testChineseNewYearDay))
    }

    @Test
    fun lunarNewYearWindowCoversSevenDaysBeforeThroughDayFourAcrossMonthBoundaries() {
        val window = HolidayWindow.LunarNewYear()

        // 2025: 初一前 7 天 1/22 -> 初一 1/29 -> 初四 2/1（跨月）
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2025, 1, 21), testChineseNewYearDay))
        assertEquals("2025-cny", window.occurrenceKeyFor("cny", LocalDate.of(2025, 1, 22), testChineseNewYearDay))
        assertEquals("2025-cny", window.occurrenceKeyFor("cny", LocalDate.of(2025, 1, 29), testChineseNewYearDay))
        assertEquals("2025-cny", window.occurrenceKeyFor("cny", LocalDate.of(2025, 2, 1), testChineseNewYearDay))
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2025, 2, 2), testChineseNewYearDay))

        // 2026: 初一前 7 天 2/10 -> 初一 2/17 -> 初四 2/20
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 9), testChineseNewYearDay))
        assertEquals("2026-cny", window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 10), testChineseNewYearDay))
        assertEquals("2026-cny", window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 20), testChineseNewYearDay))
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 21), testChineseNewYearDay))

        // 2041: 初一前 7 天 1/25 -> 初一 2/1 -> 初四 2/4（跨月锚点）
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2041, 1, 24), testChineseNewYearDay))
        assertEquals("2041-cny", window.occurrenceKeyFor("cny", LocalDate.of(2041, 1, 25), testChineseNewYearDay))
        assertEquals("2041-cny", window.occurrenceKeyFor("cny", LocalDate.of(2041, 2, 1), testChineseNewYearDay))
        assertEquals("2041-cny", window.occurrenceKeyFor("cny", LocalDate.of(2041, 2, 4), testChineseNewYearDay))
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2041, 2, 5), testChineseNewYearDay))
    }

    @Test
    fun chineseNewYearIconActivatesFromSevenDaysBeforeThroughDayFourAndRestoresBaseIcon() {
        val pref = AppIconPreference(baseIcon = AppIcon.Dark, autoHolidayIcon = true)

        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 9), testChineseNewYearDay))
        assertEquals(AppIcon.ChineseNewYear, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 10), testChineseNewYearDay))
        assertEquals(AppIcon.ChineseNewYear, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 17), testChineseNewYearDay))
        assertEquals(AppIcon.ChineseNewYear, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 20), testChineseNewYearDay))
        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 21), testChineseNewYearDay))
    }

    @Test
    fun autoHolidaySwitchesDuringWindowAndRestoresBaseIconAfterward() {
        val pref = AppIconPreference(baseIcon = AppIcon.Dark, autoHolidayIcon = true)

        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 12, 17), testChineseNewYearDay))
        assertEquals(AppIcon.Christmas, pref.resolveEffectiveIcon(LocalDate.of(2026, 12, 24), testChineseNewYearDay))
        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 12, 29), testChineseNewYearDay))
    }

    @Test
    fun manualOverrideDuringHolidayPersistsForCurrentOccurrenceOnly() {
        val initial = AppIconPreference(baseIcon = AppIcon.Dark, autoHolidayIcon = true)
        val overridden = initial.onUserSelectIcon(AppIcon.Botanical, LocalDate.of(2026, 12, 24), testChineseNewYearDay)

        assertEquals(AppIcon.Botanical, overridden.baseIcon)
        assertEquals("2026-christmas", overridden.dismissedHolidayKey)
        assertEquals(AppIcon.Botanical, overridden.resolveEffectiveIcon(LocalDate.of(2026, 12, 25), testChineseNewYearDay))
        assertEquals(AppIcon.Christmas, overridden.resolveEffectiveIcon(LocalDate.of(2027, 12, 24), testChineseNewYearDay))

        val reselectedHoliday = overridden.onUserSelectIcon(AppIcon.Christmas, LocalDate.of(2026, 12, 25), testChineseNewYearDay)
        assertEquals(AppIcon.Botanical, reselectedHoliday.baseIcon)
        assertNull(reselectedHoliday.dismissedHolidayKey)
        assertEquals(AppIcon.Christmas, reselectedHoliday.resolveEffectiveIcon(LocalDate.of(2026, 12, 25), testChineseNewYearDay))
        assertEquals(AppIcon.Botanical, reselectedHoliday.resolveEffectiveIcon(LocalDate.of(2026, 12, 29), testChineseNewYearDay))
    }

    @Test
    fun togglingAutoHolidayOffRestoresBaseAndTogglingBackOnReappliesHoliday() {
        val christmasEve = LocalDate.of(2026, 12, 24)
        val dismissed = AppIconPreference(baseIcon = AppIcon.Sepia, autoHolidayIcon = true)
            .onUserSelectIcon(AppIcon.Monet, christmasEve, testChineseNewYearDay)

        val disabled = dismissed.onAutoHolidayChanged(false)
        assertEquals(AppIcon.Monet, disabled.resolveEffectiveIcon(christmasEve, testChineseNewYearDay))

        val reenabled = disabled.onAutoHolidayChanged(true)
        assertEquals(AppIcon.Christmas, reenabled.resolveEffectiveIcon(christmasEve, testChineseNewYearDay))
        assertEquals(AppIcon.Monet, reenabled.resolveEffectiveIcon(LocalDate.of(2026, 12, 29), testChineseNewYearDay))
    }

    @Test
    fun manualChristmasSelectionOutsideHolidayPersistsAsBaseIcon() {
        val summer = LocalDate.of(2026, 7, 15)
        val selected = AppIconPreference(baseIcon = AppIcon.Light, autoHolidayIcon = true)
            .onUserSelectIcon(AppIcon.Christmas, summer, testChineseNewYearDay)

        assertEquals(AppIcon.Christmas, selected.baseIcon)
        assertEquals(AppIcon.Christmas, selected.resolveEffectiveIcon(summer, testChineseNewYearDay))
        assertEquals(AppIcon.Christmas, selected.resolveEffectiveIcon(LocalDate.of(2026, 12, 29), testChineseNewYearDay))
    }
}
