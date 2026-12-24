package com.dollchestra.aperire.domain.system

import java.time.LocalDate
import java.time.MonthDay
import java.util.Locale

sealed interface HolidayWindow {
    /**
     * 返回 `date` 命中的当期节日实例 key（如 `"2026-christmas"`），未命中返回 `null`。
     * 同一期节日跨公历年边界时必须返回相同 key，避免 1 月 1 日误重置当期手动覆盖状态。
     */
    fun occurrenceKeyFor(id: String, date: LocalDate): String?

    data class FixedGregorian(
        val start: MonthDay,
        val end: MonthDay,
    ) : HolidayWindow {
        override fun occurrenceKeyFor(id: String, date: LocalDate): String? {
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
     * 基于预置公历锚点日（如每年农历正月初一、中秋节）及前后偏移天数的窗口。
     * 仅探查相邻三年锚点（O(1)），锚点所属年份即为当期 key 年份。
     */
    data class AnchoredDays(
        val anchors: Map<Int, LocalDate>,
        val daysBefore: Long = 0L,
        val daysAfter: Long = 0L,
    ) : HolidayWindow {
        init {
            require(daysBefore >= 0L && daysAfter >= 0L) {
                "Holiday window offsets must be non-negative"
            }
        }

        override fun occurrenceKeyFor(id: String, date: LocalDate): String? {
            for (year in (date.year - 1)..(date.year + 1)) {
                val anchor = anchors[year] ?: continue
                if (date in anchor.minusDays(daysBefore)..anchor.plusDays(daysAfter)) {
                    return "$year-$id"
                }
            }
            return null
        }
    }

    companion object {
        // 东八区农历正月初一公历锚点（2025–2045），新增春节图标时直接调用 chineseNewYear() 即可接入。
        val CHINESE_NEW_YEAR_ANCHORS: Map<Int, LocalDate> = mapOf(
            2025 to LocalDate.of(2025, 1, 29),
            2026 to LocalDate.of(2026, 2, 17),
            2027 to LocalDate.of(2027, 2, 6),
            2028 to LocalDate.of(2028, 1, 26),
            2029 to LocalDate.of(2029, 2, 13),
            2030 to LocalDate.of(2030, 2, 3),
            2031 to LocalDate.of(2031, 1, 23),
            2032 to LocalDate.of(2032, 2, 11),
            2033 to LocalDate.of(2033, 1, 31),
            2034 to LocalDate.of(2034, 2, 19),
            2035 to LocalDate.of(2035, 2, 8),
            2036 to LocalDate.of(2036, 1, 28),
            2037 to LocalDate.of(2037, 2, 15),
            2038 to LocalDate.of(2038, 2, 4),
            2039 to LocalDate.of(2039, 1, 24),
            2040 to LocalDate.of(2040, 2, 12),
            2041 to LocalDate.of(2041, 2, 1),
            2042 to LocalDate.of(2042, 1, 22),
            2043 to LocalDate.of(2043, 2, 10),
            2044 to LocalDate.of(2044, 1, 30),
            2045 to LocalDate.of(2045, 2, 17),
        )

        /** 默认覆盖除夕（初一前 1 天）至正月初六（初一后 5 天），共 7 天。 */
        fun chineseNewYear(
            daysBefore: Long = 1L,
            daysAfter: Long = 5L,
        ): AnchoredDays = AnchoredDays(
            anchors = CHINESE_NEW_YEAR_ANCHORS,
            daysBefore = daysBefore,
            daysAfter = daysAfter,
        )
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
            start = MonthDay.of(12, 20),
            end = MonthDay.of(12, 26),
        ),
    ),
    ChineseNewYear(
        aliasClassName = "MainActivityChineseNewYear",
        holidayWindow = HolidayWindow.chineseNewYear(),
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
            candidates: List<AppIcon> = HolidayEntries,
        ): ActiveHolidayAppIcon? = candidates.firstNotNullOfOrNull { icon ->
            icon.holidayWindow?.occurrenceKeyFor(icon.holidayId, date)?.let { key ->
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
    fun resolveEffectiveIcon(date: LocalDate): AppIcon {
        if (!autoHolidayIcon) return baseIcon
        val active = AppIcon.activeHoliday(date) ?: return baseIcon
        return if (dismissedHolidayKey == active.occurrenceKey) baseIcon else active.icon
    }

    fun onUserSelectIcon(icon: AppIcon, date: LocalDate): AppIconPreference {
        val active = AppIcon.activeHoliday(date)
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
