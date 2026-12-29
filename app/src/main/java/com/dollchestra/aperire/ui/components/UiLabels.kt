package com.dollchestra.aperire.ui.components

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchScope
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfRoamArrangement
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.ReadingMilestoneKind
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.stats.StatsDistributionDimension
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.StatsRankDimension
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.system.AppIcon
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference

// 外观与主题偏好

@get:StringRes
val AppLanguage.labelRes: Int
    get() = when (this) {
        AppLanguage.System -> R.string.appearance_language_system
        AppLanguage.English -> R.string.appearance_language_en
        AppLanguage.SimplifiedChinese -> R.string.appearance_language_zh_hans
        AppLanguage.TraditionalChinese -> R.string.appearance_language_zh_hant
        AppLanguage.Japanese -> R.string.appearance_language_ja
    }

@get:StringRes
val AppIcon.labelRes: Int
    get() = when (this) {
        AppIcon.Light -> R.string.appearance_app_icon_light
        AppIcon.Dark -> R.string.appearance_app_icon_dark
        AppIcon.Monet -> R.string.appearance_app_icon_monet
        AppIcon.Sepia -> R.string.appearance_app_icon_sepia
        AppIcon.Wisteria -> R.string.appearance_app_icon_wisteria
        AppIcon.Porcelain -> R.string.appearance_app_icon_porcelain
        AppIcon.Paper -> R.string.appearance_app_icon_paper
        AppIcon.Botanical -> R.string.appearance_app_icon_botanical
        AppIcon.Christmas -> R.string.appearance_app_icon_christmas
        AppIcon.ChineseNewYear -> R.string.appearance_app_icon_chinese_new_year
    }

@get:StringRes
val DarkModePreference.labelRes: Int
    get() = when (this) {
        DarkModePreference.System -> R.string.appearance_theme_mode_system
        DarkModePreference.Light -> R.string.appearance_theme_mode_light
        DarkModePreference.Dark -> R.string.appearance_theme_mode_dark
    }

val DarkModePreference.icon: ImageVector
    get() = when (this) {
        DarkModePreference.System -> AperireIcons.Routine
        DarkModePreference.Light -> AperireIcons.LightMode
        DarkModePreference.Dark -> AperireIcons.DarkMode
    }

@get:StringRes
val PaletteStylePreference.labelRes: Int
    get() = when (this) {
        PaletteStylePreference.TonalSpot -> R.string.appearance_palette_tonal_spot
        PaletteStylePreference.Neutral -> R.string.appearance_palette_neutral
        PaletteStylePreference.Vibrant -> R.string.appearance_palette_vibrant
        PaletteStylePreference.Expressive -> R.string.appearance_palette_expressive
        PaletteStylePreference.Rainbow -> R.string.appearance_palette_rainbow
        PaletteStylePreference.FruitSalad -> R.string.appearance_palette_fruit_salad
        PaletteStylePreference.Monochrome -> R.string.appearance_palette_monochrome
        PaletteStylePreference.Fidelity -> R.string.appearance_palette_fidelity
        PaletteStylePreference.Content -> R.string.appearance_palette_content
        PaletteStylePreference.Cmf -> R.string.appearance_palette_cmf
    }

@get:StringRes
val ColorSpecVersion.labelRes: Int
    get() = when (this) {
        ColorSpecVersion.Spec2021 -> R.string.palette_preview_spec_2021
        ColorSpecVersion.Spec2025 -> R.string.palette_preview_spec_2025
        ColorSpecVersion.Spec2026 -> R.string.palette_preview_spec_2026
    }

@get:StringRes
val ContrastLevelPreference.labelRes: Int
    get() = when (this) {
        ContrastLevelPreference.Default -> R.string.appearance_contrast_default
        ContrastLevelPreference.Medium -> R.string.appearance_contrast_medium
        ContrastLevelPreference.High -> R.string.appearance_contrast_high
    }

// 书架偏好与陈列维度

@get:StringRes
val BookshelfViewMode.labelRes: Int
    get() = when (this) {
        BookshelfViewMode.Grid -> R.string.bookshelf_settings_view_grid
        BookshelfViewMode.List -> R.string.bookshelf_settings_view_list
        BookshelfViewMode.Roam -> R.string.bookshelf_settings_view_roam
    }

val BookshelfViewMode.icon: ImageVector
    get() = when (this) {
        BookshelfViewMode.Grid -> AperireIcons.GridView
        BookshelfViewMode.List -> AperireIcons.ViewList
        BookshelfViewMode.Roam -> AperireIcons.DragPan
    }

@get:StringRes
val BookshelfRoamCanvasMode.labelRes: Int
    get() = when (this) {
        BookshelfRoamCanvasMode.Infinite -> R.string.bookshelf_roam_canvas_infinite
        BookshelfRoamCanvasMode.Finite -> R.string.bookshelf_roam_canvas_finite
    }

@get:StringRes
val BookshelfRoamCanvasMode.descRes: Int
    get() = when (this) {
        BookshelfRoamCanvasMode.Infinite -> R.string.bookshelf_roam_canvas_infinite_desc
        BookshelfRoamCanvasMode.Finite -> R.string.bookshelf_roam_canvas_finite_desc
    }

val BookshelfRoamCanvasMode.icon: ImageVector
    get() = when (this) {
        BookshelfRoamCanvasMode.Infinite -> AperireIcons.AllInclusive
        BookshelfRoamCanvasMode.Finite -> AperireIcons.FitScreen
    }

@get:StringRes
val BookshelfRoamArrangement.labelRes: Int
    get() = when (this) {
        BookshelfRoamArrangement.PseudoRandom -> R.string.bookshelf_roam_arrangement_random
        BookshelfRoamArrangement.CoverHue -> R.string.bookshelf_roam_arrangement_cover_hue
    }

@get:StringRes
val BookshelfRoamArrangement.descRes: Int
    get() = when (this) {
        BookshelfRoamArrangement.PseudoRandom -> R.string.bookshelf_roam_arrangement_random_desc
        BookshelfRoamArrangement.CoverHue -> R.string.bookshelf_roam_arrangement_cover_hue_desc
    }

val BookshelfRoamArrangement.icon: ImageVector
    get() = when (this) {
        BookshelfRoamArrangement.PseudoRandom -> AperireIcons.Shuffle
        BookshelfRoamArrangement.CoverHue -> AperireIcons.Palette
    }

@get:StringRes
val BookshelfGridTitleDisplay.labelRes: Int
    get() = when (this) {
        BookshelfGridTitleDisplay.CoverOnly -> R.string.bookshelf_settings_grid_title_cover_only
        BookshelfGridTitleDisplay.SingleLine -> R.string.bookshelf_settings_grid_title_single_line
        BookshelfGridTitleDisplay.TwoLines -> R.string.bookshelf_settings_grid_title_two_lines
    }

@get:StringRes
val BookshelfListDensity.labelRes: Int
    get() = when (this) {
        BookshelfListDensity.Standard -> R.string.bookshelf_settings_list_density_standard
        BookshelfListDensity.Compact -> R.string.bookshelf_settings_list_density_compact
    }

@get:StringRes
val BookshelfListStyle.labelRes: Int
    get() = when (this) {
        BookshelfListStyle.Card -> R.string.bookshelf_settings_list_style_card
        BookshelfListStyle.Flat -> R.string.bookshelf_settings_list_style_flat
    }

@get:StringRes
val BookshelfGridProgressStyle.labelRes: Int
    get() = when (this) {
        BookshelfGridProgressStyle.Hidden -> R.string.bookshelf_settings_progress_hidden
        BookshelfGridProgressStyle.Ring -> R.string.bookshelf_settings_progress_ring
        BookshelfGridProgressStyle.BottomBar -> R.string.bookshelf_settings_progress_cover_bar
        BookshelfGridProgressStyle.Badge -> R.string.bookshelf_settings_progress_badge
    }

@get:StringRes
val BookshelfListProgressStyle.labelRes: Int
    get() = when (this) {
        BookshelfListProgressStyle.Hidden -> R.string.bookshelf_settings_progress_hidden
        BookshelfListProgressStyle.LinearBar -> R.string.bookshelf_settings_progress_linear_bar
        BookshelfListProgressStyle.Ring -> R.string.bookshelf_settings_progress_ring
        BookshelfListProgressStyle.Badge -> R.string.bookshelf_settings_progress_pill
    }

@get:StringRes
val BookshelfGroupBy.labelRes: Int
    get() = when (this) {
        BookshelfGroupBy.None -> R.string.bookshelf_group_by_none
        BookshelfGroupBy.Author -> R.string.bookshelf_group_by_author
        BookshelfGroupBy.Series -> R.string.bookshelf_group_by_series
        BookshelfGroupBy.Subject -> R.string.bookshelf_group_by_subject
        BookshelfGroupBy.Directory -> R.string.bookshelf_group_by_directory
        BookshelfGroupBy.Origin -> R.string.bookshelf_group_by_origin
    }

@get:StringRes
val BookshelfSubGroupStyle.labelRes: Int
    get() = when (this) {
        BookshelfSubGroupStyle.Section -> R.string.bookshelf_subgroup_style_section
        BookshelfSubGroupStyle.Folder -> R.string.bookshelf_subgroup_style_folder
    }

@get:StringRes
val BookshelfGroupBy.ungroupedSectionLabelRes: Int
    get() = when (this) {
        BookshelfGroupBy.Series -> R.string.bookshelf_subgroup_ungrouped_series
        BookshelfGroupBy.Author -> R.string.bookshelf_subgroup_ungrouped_author
        BookshelfGroupBy.Subject -> R.string.bookshelf_subgroup_ungrouped_subject
        BookshelfGroupBy.Directory,
        BookshelfGroupBy.Origin,
        BookshelfGroupBy.None -> R.string.bookshelf_subgroup_ungrouped_other
    }

@get:StringRes
val BookshelfSortBy.labelRes: Int
    get() = when (this) {
        BookshelfSortBy.Title -> R.string.bookshelf_settings_sort_book_title
        BookshelfSortBy.FileName -> R.string.bookshelf_settings_sort_file_name
        BookshelfSortBy.Author -> R.string.bookshelf_settings_sort_author
        BookshelfSortBy.Series -> R.string.bookshelf_settings_sort_series
        BookshelfSortBy.DateAdded -> R.string.bookshelf_settings_sort_date_added
        BookshelfSortBy.PublishDate -> R.string.bookshelf_settings_sort_publish_date
        BookshelfSortBy.LastRead -> R.string.bookshelf_settings_sort_last_read
        BookshelfSortBy.ReadingProgress -> R.string.bookshelf_settings_sort_reading_progress
        BookshelfSortBy.WordCount -> R.string.bookshelf_settings_sort_word_count
        BookshelfSortBy.FileSize -> R.string.bookshelf_settings_sort_file_size
    }

@get:StringRes
val BookshelfSortOrder.labelRes: Int
    get() = when (this) {
        BookshelfSortOrder.Descending -> DesignSystemR.string.bookshelf_settings_sort_descending
        BookshelfSortOrder.Ascending -> DesignSystemR.string.bookshelf_settings_sort_ascending
        BookshelfSortOrder.Random -> DesignSystemR.string.bookshelf_settings_sort_random
    }

@get:StringRes
val BookshelfSearchScope.labelRes: Int
    get() = when (this) {
        BookshelfSearchScope.Title -> R.string.search_scope_title
        BookshelfSearchScope.Author -> R.string.search_scope_author
        BookshelfSearchScope.Illustrator -> R.string.search_scope_illustrator
        BookshelfSearchScope.Series -> R.string.search_scope_series
        BookshelfSearchScope.Subject -> R.string.search_scope_subject
    }

@get:StringRes
val BookshelfSearchScope.placeholderRes: Int
    get() = when (this) {
        BookshelfSearchScope.Title -> R.string.search_placeholder_title
        BookshelfSearchScope.Author -> R.string.search_placeholder_author
        BookshelfSearchScope.Illustrator -> R.string.search_placeholder_illustrator
        BookshelfSearchScope.Series -> R.string.search_placeholder_series
        BookshelfSearchScope.Subject -> R.string.search_placeholder_subject
    }

@get:StringRes
val BookshelfReadingStatusFilter.labelRes: Int
    get() = when (this) {
        BookshelfReadingStatusFilter.Reading -> R.string.search_filter_status_reading
        BookshelfReadingStatusFilter.Unread -> R.string.search_filter_status_unread
        BookshelfReadingStatusFilter.Finished -> R.string.search_filter_status_finished
    }

@get:StringRes
val BookImportOrigin.labelRes: Int
    get() = when (this) {
        BookImportOrigin.Local -> R.string.book_detail_import_source_local
        BookImportOrigin.WebDAV -> R.string.book_detail_import_source_webdav
        BookImportOrigin.S3 -> R.string.book_detail_import_source_s3
        BookImportOrigin.GoogleDrive -> R.string.book_detail_import_source_google_drive
        BookImportOrigin.OneDrive -> R.string.book_detail_import_source_onedrive
        BookImportOrigin.OnlinePlugin -> R.string.book_detail_import_source_online_plugin
    }

@get:StringRes
val BookImportOrigin.searchFilterLabelRes: Int
    get() = when (this) {
        BookImportOrigin.Local -> R.string.search_filter_origin_local
        BookImportOrigin.WebDAV,
        BookImportOrigin.S3,
        BookImportOrigin.GoogleDrive,
        BookImportOrigin.OneDrive,
        BookImportOrigin.OnlinePlugin -> labelRes
    }

@Composable
fun rememberFormattedCreatorList(names: List<String>): String? {
    val separator = stringResource(R.string.creator_list_separator)
    return remember(names, separator) {
        BookMetadataSanitizer.formatCreatorNames(names, separator)
    }
}

fun formatCreatorListForContext(context: Context, names: List<String>): String? {
    if (names.isEmpty()) return null
    val separator = context.getString(R.string.creator_list_separator)
    return BookMetadataSanitizer.formatCreatorNames(names, separator)
}

@Composable
fun BookGroup.resolveDisplayName(): String {
    if (type == BookshelfGroupBy.Author && displayAuthors.size >= 2) {
        return rememberFormattedCreatorList(displayAuthors) ?: name
    }
    if (type != BookshelfGroupBy.Origin) return name
    val origin = BookImportOrigin.fromRuleValue(key) ?: return name
    return stringResource(origin.labelRes)
}

@Composable
fun BookshelfDisplayItem.SectionHeader.resolveDisplayTitle(): String {
    val currentGroup = group
    if (subGroupType == BookshelfGroupBy.Author && currentGroup != null && currentGroup.displayAuthors.size >= 2) {
        return rememberFormattedCreatorList(currentGroup.displayAuthors)
            ?: title
            ?: stringResource(subGroupType.ungroupedSectionLabelRes)
    }
    val rawTitle = title ?: return stringResource(subGroupType.ungroupedSectionLabelRes)
    if (subGroupType != BookshelfGroupBy.Origin) return rawTitle
    val origin = BookImportOrigin.fromRuleValue(currentGroup?.key ?: rawTitle) ?: return rawTitle
    return stringResource(origin.labelRes)
}

// 阅读器排版与样式过滤

@get:StringRes
val BookCssStyleFilter.titleRes: Int
    get() = when (this) {
        BookCssStyleFilter.Colors -> R.string.reader_settings_disable_css_opt_color
        BookCssStyleFilter.Fonts -> R.string.reader_settings_disable_css_opt_font
        BookCssStyleFilter.Sizes -> R.string.reader_settings_disable_css_opt_size_height
        BookCssStyleFilter.Margins -> R.string.reader_settings_disable_css_opt_margins
        BookCssStyleFilter.Alignment -> R.string.reader_settings_disable_css_opt_align
        BookCssStyleFilter.Decorations -> R.string.reader_settings_disable_css_opt_decorations
    }

@get:StringRes
val BookCssStyleFilter.descRes: Int
    get() = when (this) {
        BookCssStyleFilter.Colors -> R.string.reader_settings_disable_css_opt_color_desc
        BookCssStyleFilter.Fonts -> R.string.reader_settings_disable_css_opt_font_desc
        BookCssStyleFilter.Sizes -> R.string.reader_settings_disable_css_opt_size_height_desc
        BookCssStyleFilter.Margins -> R.string.reader_settings_disable_css_opt_margins_desc
        BookCssStyleFilter.Alignment -> R.string.reader_settings_disable_css_opt_align_desc
        BookCssStyleFilter.Decorations -> R.string.reader_settings_disable_css_opt_decorations_desc
    }

// 阅读历史与统计

@get:StringRes
val StatsPeriod.labelRes: Int
    get() = when (this) {
        StatsPeriod.Day -> R.string.stats_period_day
        StatsPeriod.Week -> R.string.stats_period_week
        StatsPeriod.Month -> R.string.stats_period_month
        StatsPeriod.Year -> R.string.stats_period_year
        StatsPeriod.All -> R.string.stats_period_all
    }

@get:StringRes
val StatsRankDimension.labelRes: Int
    get() = when (this) {
        StatsRankDimension.Books -> R.string.stats_rank_tab_books
        StatsRankDimension.Creators -> R.string.stats_rank_tab_creators
        StatsRankDimension.Series -> R.string.stats_rank_tab_series
    }

@get:StringRes
val StatsDistributionDimension.labelRes: Int
    get() = when (this) {
        StatsDistributionDimension.Category -> R.string.stats_dist_tab_category
        StatsDistributionDimension.Subject -> R.string.stats_dist_tab_subject
    }

@get:StringRes
val ReadingMilestoneKind.labelRes: Int
    get() = when (this) {
        ReadingMilestoneKind.FirstOpen -> R.string.history_milestone_first_open
        ReadingMilestoneKind.Completed -> R.string.history_milestone_completed
        ReadingMilestoneKind.DeepImmersion -> R.string.history_milestone_deep_immersion
    }

@get:StringRes
val ReadingTimeOfDay.personaRes: Int
    get() = when (this) {
        ReadingTimeOfDay.Dawn -> R.string.stats_clock_persona_dawn
        ReadingTimeOfDay.Day -> R.string.stats_clock_persona_day
        ReadingTimeOfDay.Dusk -> R.string.stats_clock_persona_dusk
        ReadingTimeOfDay.Night -> R.string.stats_clock_persona_night
    }

private const val DURATION_MINUTE_MS = 60_000L

@Composable
fun formatReadingDuration(durationMs: Long): String {
    if (durationMs <= 0L) return stringResource(R.string.history_duration_minutes_only, 0)
    if (durationMs < DURATION_MINUTE_MS) return stringResource(R.string.history_duration_under_minute)
    val totalMinutes = (durationMs / DURATION_MINUTE_MS).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> stringResource(R.string.history_duration_hours_minutes, hours, minutes)
        hours > 0 -> stringResource(R.string.history_duration_hours_only, hours)
        else -> stringResource(R.string.history_duration_minutes_only, minutes)
    }
}
