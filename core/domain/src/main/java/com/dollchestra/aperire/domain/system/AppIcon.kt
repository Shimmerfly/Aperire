package com.dollchestra.aperire.domain.system

import java.time.LocalDate
import java.time.MonthDay
import java.util.Locale

sealed interface HolidayWindow {
    /**
     * 返回 `date` 命中的当期节日实例 key（如 `"2026-christmas"`），未命中返回 `null`。
     * [chineseNewYearDay] 返回指定公历年份的农历正月初一公历日期。
     */
    fun occurrenceKeyFor(
        id: String,
        date: LocalDate,
        chineseNewYearDay: (year: Int) -> LocalDate,
    ): String?

    data class FixedGregorian(
        val start: MonthDay,
        val end: MonthDay,
    ) : HolidayWindow {
        override fun occurrenceKeyFor(
            id: String,
            date: LocalDate,
            chineseNewYearDay: (year: Int) -> LocalDate,
        ): String? {
            val current = MonthDay.from(date)
            return if (start <= end) {
                if (current in start..end) "${date.year}-$id" else null
            } else {
                when {
                    current >= start -> "${date.year}-$id"
                    current <= end -> "${date.year - 1}-$id"
                    else -> null
                }
            }
        }
    }

    /**
     * 正月初一前 [daysBefore] 天至后 [daysAfter] 天的窗口（默认前 7 天至初四，共 11 天）。
     * 春节公历日期恒在 1 月 21 日至 2 月 20 日之间，偏移窗口必落在同一公历年内。
     */
    data class LunarNewYear(
        val daysBefore: Long = 7L,
        val daysAfter: Long = 3L,
    ) : HolidayWindow {
        init {
            require(daysBefore >= 0L && daysAfter >= 0L) {
                "Holiday window offsets must be non-negative"
            }
        }

        override fun occurrenceKeyFor(
            id: String,
            date: LocalDate,
            chineseNewYearDay: (year: Int) -> LocalDate,
        ): String? {
            val anchor = chineseNewYearDay(date.year)
            return if (date in anchor.minusDays(daysBefore)..anchor.plusDays(daysAfter)) {
                "${date.year}-$id"
            } else {
                null
            }
        }
    }
}

data class ActiveHolidayAppIcon(
    val icon: AppIcon,
    val occurrenceKey: String,
)

enum class AppIcon(
    val aliasClassName: String,
    val holidayWindow: HolidayWindow? = null,
) {
    Light("MainActivityLight"),
    Dark("MainActivityDark"),
    Monet("MainActivityMonet"),
    Sepia("MainActivitySepia"),
    Wisteria("MainActivityWisteria"),
    Porcelain("MainActivityPorcelain"),
    Paper("MainActivityPaper"),
    Botanical("MainActivityBotanical"),
    Christmas(
        aliasClassName = "MainActivityChristmas",
        holidayWindow = HolidayWindow.FixedGregorian(
            start = MonthDay.of(12, 18),
            end = MonthDay.of(12, 28),
        ),
    ),
    ChineseNewYear(
        aliasClassName = "MainActivityChineseNewYear",
        holidayWindow = HolidayWindow.LunarNewYear(),
    );

    val isHoliday: Boolean
        get() = holidayWindow != null

    internal val holidayId: String
        get() = name.lowercase(Locale.ROOT)

    companion object {
        val Default: AppIcon = Light
        val RegularEntries: List<AppIcon> = entries.filter { !it.isHoliday }
        val HolidayEntries: List<AppIcon> = entries.filter { it.isHoliday }

        fun activeHoliday(
            date: LocalDate,
            chineseNewYearDay: (year: Int) -> LocalDate,
            candidates: List<AppIcon> = HolidayEntries,
        ): ActiveHolidayAppIcon? = candidates.firstNotNullOfOrNull { icon ->
            icon.holidayWindow?.occurrenceKeyFor(icon.holidayId, date, chineseNewYearDay)?.let { key ->
                ActiveHolidayAppIcon(icon = icon, occurrenceKey = key)
            }
        }
    }
}

data class AppIconPreference(
    val baseIcon: AppIcon = AppIcon.Default,
    val autoHolidayIcon: Boolean = true,
    val dismissedHolidayKey: String? = null,
) {
    fun resolveEffectiveIcon(date: LocalDate, chineseNewYearDay: (year: Int) -> LocalDate): AppIcon {
        if (!autoHolidayIcon) return baseIcon
        val active = AppIcon.activeHoliday(date, chineseNewYearDay) ?: return baseIcon
        return if (dismissedHolidayKey == active.occurrenceKey) baseIcon else active.icon
    }

    fun onUserSelectIcon(
        icon: AppIcon,
        date: LocalDate,
        chineseNewYearDay: (year: Int) -> LocalDate,
    ): AppIconPreference {
        val active = AppIcon.activeHoliday(date, chineseNewYearDay)
        return when {
            active != null && autoHolidayIcon && icon == active.icon ->
                copy(dismissedHolidayKey = null)
            active != null && autoHolidayIcon ->
                copy(baseIcon = icon, dismissedHolidayKey = active.occurrenceKey)
            else ->
                copy(baseIcon = icon, dismissedHolidayKey = null)
        }
    }

    fun onAutoHolidayChanged(enabled: Boolean): AppIconPreference =
        copy(autoHolidayIcon = enabled, dismissedHolidayKey = null)
}
