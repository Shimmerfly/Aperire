package com.dollchestra.aperire.domain.system

import java.time.LocalDate
import java.time.MonthDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun christmasWindowMatchesDecember20ThroughDecember26() {
        assertNull(AppIcon.activeHoliday(LocalDate.of(2026, 12, 19)))
        assertEquals("2026-christmas", AppIcon.activeHoliday(LocalDate.of(2026, 12, 20))?.occurrenceKey)
        assertEquals("2026-christmas", AppIcon.activeHoliday(LocalDate.of(2026, 12, 25))?.occurrenceKey)
        assertEquals("2026-christmas", AppIcon.activeHoliday(LocalDate.of(2026, 12, 26))?.occurrenceKey)
        assertNull(AppIcon.activeHoliday(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun fixedGregorianWindowSharesOccurrenceKeyAcrossYearBoundary() {
        val window = HolidayWindow.FixedGregorian(
            start = MonthDay.of(12, 29),
            end = MonthDay.of(1, 3),
        )
        assertNull(window.occurrenceKeyFor("new_year", LocalDate.of(2026, 12, 28)))
        assertEquals("2026-new_year", window.occurrenceKeyFor("new_year", LocalDate.of(2026, 12, 31)))
        assertEquals("2026-new_year", window.occurrenceKeyFor("new_year", LocalDate.of(2027, 1, 2)))
        assertNull(window.occurrenceKeyFor("new_year", LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun chineseNewYearWindowCoversEveThroughDaySixAcrossLeapAndMonthBoundaries() {
        val window = HolidayWindow.chineseNewYear()

        // 2025: 除夕 1/28 -> 初一 1/29 -> 初六 2/3（跨月）
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2025, 1, 27)))
        assertEquals("2025-cny", window.occurrenceKeyFor("cny", LocalDate.of(2025, 1, 28)))
        assertEquals("2025-cny", window.occurrenceKeyFor("cny", LocalDate.of(2025, 1, 29)))
        assertEquals("2025-cny", window.occurrenceKeyFor("cny", LocalDate.of(2025, 2, 3)))
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2025, 2, 4)))

        // 2026: 除夕 2/16 -> 初一 2/17 -> 初六 2/22
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 15)))
        assertEquals("2026-cny", window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 16)))
        assertEquals("2026-cny", window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 22)))
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2026, 2, 23)))

        // 2041: 除夕 1/31 -> 初一 2/1 -> 初六 2/6（跨月锚点）
        assertEquals("2041-cny", window.occurrenceKeyFor("cny", LocalDate.of(2041, 1, 31)))
        assertEquals("2041-cny", window.occurrenceKeyFor("cny", LocalDate.of(2041, 2, 1)))
        assertEquals("2041-cny", window.occurrenceKeyFor("cny", LocalDate.of(2041, 2, 6)))
        assertNull(window.occurrenceKeyFor("cny", LocalDate.of(2041, 2, 7)))
    }

    @Test
    fun anchoredDaysWindowHandlesCrossYearAnchorBoundary() {
        val window = HolidayWindow.AnchoredDays(
            anchors = mapOf(2027 to LocalDate.of(2027, 1, 1)),
            daysBefore = 2L,
            daysAfter = 2L,
        )
        assertNull(window.occurrenceKeyFor("new_year", LocalDate.of(2026, 12, 29)))
        assertEquals("2027-new_year", window.occurrenceKeyFor("new_year", LocalDate.of(2026, 12, 30)))
        assertEquals("2027-new_year", window.occurrenceKeyFor("new_year", LocalDate.of(2027, 1, 3)))
        assertNull(window.occurrenceKeyFor("new_year", LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun chineseNewYearIconActivatesFromEveThroughDaySixAndRestoresBaseIcon() {
        val pref = AppIconPreference(baseIcon = AppIcon.Dark, autoHolidayIcon = true)

        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 15)))
        assertEquals(AppIcon.ChineseNewYear, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 16)))
        assertEquals(AppIcon.ChineseNewYear, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 17)))
        assertEquals(AppIcon.ChineseNewYear, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 22)))
        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 2, 23)))
    }

    @Test
    fun autoHolidaySwitchesDuringWindowAndRestoresBaseIconAfterward() {
        val pref = AppIconPreference(baseIcon = AppIcon.Dark, autoHolidayIcon = true)

        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 12, 19)))
        assertEquals(AppIcon.Christmas, pref.resolveEffectiveIcon(LocalDate.of(2026, 12, 24)))
        assertEquals(AppIcon.Dark, pref.resolveEffectiveIcon(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun manualOverrideDuringHolidayPersistsForCurrentOccurrenceOnly() {
        val initial = AppIconPreference(baseIcon = AppIcon.Dark, autoHolidayIcon = true)
        val overridden = initial.onUserSelectIcon(AppIcon.Botanical, LocalDate.of(2026, 12, 24))

        assertEquals(AppIcon.Botanical, overridden.baseIcon)
        assertEquals("2026-christmas", overridden.dismissedHolidayKey)
        assertEquals(AppIcon.Botanical, overridden.resolveEffectiveIcon(LocalDate.of(2026, 12, 25)))
        assertEquals(AppIcon.Christmas, overridden.resolveEffectiveIcon(LocalDate.of(2027, 12, 24)))

        val reselectedHoliday = overridden.onUserSelectIcon(AppIcon.Christmas, LocalDate.of(2026, 12, 25))
        assertEquals(AppIcon.Botanical, reselectedHoliday.baseIcon)
        assertNull(reselectedHoliday.dismissedHolidayKey)
        assertEquals(AppIcon.Christmas, reselectedHoliday.resolveEffectiveIcon(LocalDate.of(2026, 12, 25)))
        assertEquals(AppIcon.Botanical, reselectedHoliday.resolveEffectiveIcon(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun togglingAutoHolidayOffRestoresBaseAndTogglingBackOnReappliesHoliday() {
        val christmasEve = LocalDate.of(2026, 12, 24)
        val dismissed = AppIconPreference(baseIcon = AppIcon.Sepia, autoHolidayIcon = true)
            .onUserSelectIcon(AppIcon.Monet, christmasEve)

        val disabled = dismissed.onAutoHolidayChanged(false)
        assertEquals(AppIcon.Monet, disabled.resolveEffectiveIcon(christmasEve))

        val reenabled = disabled.onAutoHolidayChanged(true)
        assertEquals(AppIcon.Christmas, reenabled.resolveEffectiveIcon(christmasEve))
        assertEquals(AppIcon.Monet, reenabled.resolveEffectiveIcon(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun manualChristmasSelectionOutsideHolidayPersistsAsBaseIcon() {
        val summer = LocalDate.of(2026, 7, 15)
        val selected = AppIconPreference(baseIcon = AppIcon.Light, autoHolidayIcon = true)
            .onUserSelectIcon(AppIcon.Christmas, summer)

        assertEquals(AppIcon.Christmas, selected.baseIcon)
        assertEquals(AppIcon.Christmas, selected.resolveEffectiveIcon(summer))
        assertEquals(AppIcon.Christmas, selected.resolveEffectiveIcon(LocalDate.of(2026, 12, 28)))
    }
}
