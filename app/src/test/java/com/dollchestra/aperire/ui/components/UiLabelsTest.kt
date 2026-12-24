package com.dollchestra.aperire.ui.components

import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.library.BookshelfGridProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchScope
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfRoamArrangement
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.domain.reader.BookCssStyleFilter
import com.dollchestra.aperire.domain.system.AppIcon
import com.dollchestra.aperire.domain.system.AppLanguage
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.cloud.formatDisplayPath
import org.junit.Assert.assertEquals
import org.junit.Test

class UiLabelsTest {

    @Test
    fun appearanceEnums_haveCorrectLabelResources() {
        assertEquals(R.string.appearance_contrast_default, ContrastLevelPreference.Default.labelRes)
        assertEquals(R.string.appearance_contrast_medium, ContrastLevelPreference.Medium.labelRes)
        assertEquals(R.string.appearance_contrast_high, ContrastLevelPreference.High.labelRes)

        assertEquals(R.string.appearance_language_system, AppLanguage.System.labelRes)
        assertEquals(R.string.appearance_language_en, AppLanguage.English.labelRes)
        assertEquals(R.string.appearance_language_zh_hans, AppLanguage.SimplifiedChinese.labelRes)
        assertEquals(R.string.appearance_language_zh_hant, AppLanguage.TraditionalChinese.labelRes)
        assertEquals(R.string.appearance_language_ja, AppLanguage.Japanese.labelRes)

        assertEquals(R.string.appearance_theme_mode_system, DarkModePreference.System.labelRes)
        assertEquals(R.string.appearance_theme_mode_light, DarkModePreference.Light.labelRes)
        assertEquals(R.string.appearance_theme_mode_dark, DarkModePreference.Dark.labelRes)

        assertEquals(R.string.appearance_app_icon_light, AppIcon.Light.labelRes)
        assertEquals(R.string.appearance_app_icon_dark, AppIcon.Dark.labelRes)
        assertEquals(R.string.appearance_app_icon_monet, AppIcon.Monet.labelRes)
        assertEquals(R.string.appearance_app_icon_sepia, AppIcon.Sepia.labelRes)
        assertEquals(R.string.appearance_app_icon_wisteria, AppIcon.Wisteria.labelRes)
        assertEquals(R.string.appearance_app_icon_porcelain, AppIcon.Porcelain.labelRes)
        assertEquals(R.string.appearance_app_icon_paper, AppIcon.Paper.labelRes)
        assertEquals(R.string.appearance_app_icon_botanical, AppIcon.Botanical.labelRes)
        assertEquals(R.string.appearance_app_icon_christmas, AppIcon.Christmas.labelRes)
        assertEquals(R.string.appearance_app_icon_chinese_new_year, AppIcon.ChineseNewYear.labelRes)
    }

    @Test
    fun bookCssStyleFilter_hasCorrectResourceMapping() {
        assertEquals(R.string.reader_settings_disable_css_opt_color, BookCssStyleFilter.Colors.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_color_desc, BookCssStyleFilter.Colors.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_font, BookCssStyleFilter.Fonts.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_font_desc, BookCssStyleFilter.Fonts.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_size_height, BookCssStyleFilter.Sizes.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_size_height_desc, BookCssStyleFilter.Sizes.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_margins, BookCssStyleFilter.Margins.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_margins_desc, BookCssStyleFilter.Margins.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_align, BookCssStyleFilter.Alignment.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_align_desc, BookCssStyleFilter.Alignment.descRes)

        assertEquals(R.string.reader_settings_disable_css_opt_decorations, BookCssStyleFilter.Decorations.titleRes)
        assertEquals(R.string.reader_settings_disable_css_opt_decorations_desc, BookCssStyleFilter.Decorations.descRes)
    }

    @Test
    fun bookshelfEnums_haveCorrectStringResources() {
        assertEquals(R.string.bookshelf_group_by_none, BookshelfGroupBy.None.labelRes)
        assertEquals(R.string.bookshelf_group_by_author, BookshelfGroupBy.Author.labelRes)
        assertEquals(R.string.bookshelf_group_by_series, BookshelfGroupBy.Series.labelRes)
        assertEquals(R.string.bookshelf_group_by_directory, BookshelfGroupBy.Directory.labelRes)
        assertEquals(R.string.bookshelf_group_by_origin, BookshelfGroupBy.Origin.labelRes)

        assertEquals(R.string.bookshelf_settings_view_grid, BookshelfViewMode.Grid.labelRes)
        assertEquals(R.string.bookshelf_settings_view_list, BookshelfViewMode.List.labelRes)
        assertEquals(R.string.bookshelf_settings_view_roam, BookshelfViewMode.Roam.labelRes)
        assertEquals(AperireIcons.GridView, BookshelfViewMode.Grid.icon)
        assertEquals(AperireIcons.ViewList, BookshelfViewMode.List.icon)
        assertEquals(AperireIcons.DragPan, BookshelfViewMode.Roam.icon)
        assertEquals(R.string.bookshelf_roam_canvas_infinite, BookshelfRoamCanvasMode.Infinite.labelRes)
        assertEquals(R.string.bookshelf_roam_canvas_infinite_desc, BookshelfRoamCanvasMode.Infinite.descRes)
        assertEquals(R.string.bookshelf_roam_canvas_finite, BookshelfRoamCanvasMode.Finite.labelRes)
        assertEquals(R.string.bookshelf_roam_canvas_finite_desc, BookshelfRoamCanvasMode.Finite.descRes)
        assertEquals(AperireIcons.AllInclusive, BookshelfRoamCanvasMode.Infinite.icon)
        assertEquals(AperireIcons.FitScreen, BookshelfRoamCanvasMode.Finite.icon)
        assertEquals(R.string.bookshelf_roam_arrangement_random, BookshelfRoamArrangement.PseudoRandom.labelRes)
        assertEquals(R.string.bookshelf_roam_arrangement_random_desc, BookshelfRoamArrangement.PseudoRandom.descRes)
        assertEquals(R.string.bookshelf_settings_list_density_standard, BookshelfListDensity.Standard.labelRes)
        assertEquals(R.string.bookshelf_settings_list_density_compact, BookshelfListDensity.Compact.labelRes)
        assertEquals(R.string.bookshelf_settings_list_style_card, BookshelfListStyle.Card.labelRes)
        assertEquals(R.string.bookshelf_settings_list_style_flat, BookshelfListStyle.Flat.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_hidden, BookshelfGridProgressStyle.Hidden.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_ring, BookshelfGridProgressStyle.Ring.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_cover_bar, BookshelfGridProgressStyle.BottomBar.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_badge, BookshelfGridProgressStyle.Badge.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_hidden, BookshelfListProgressStyle.Hidden.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_linear_bar, BookshelfListProgressStyle.LinearBar.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_ring, BookshelfListProgressStyle.Ring.labelRes)
        assertEquals(R.string.bookshelf_settings_progress_pill, BookshelfListProgressStyle.Badge.labelRes)

        assertEquals(R.string.bookshelf_settings_sort_book_title, BookshelfSortBy.Title.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_file_name, BookshelfSortBy.FileName.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_author, BookshelfSortBy.Author.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_series, BookshelfSortBy.Series.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_date_added, BookshelfSortBy.DateAdded.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_publish_date, BookshelfSortBy.PublishDate.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_last_read, BookshelfSortBy.LastRead.labelRes)
        assertEquals(R.string.bookshelf_settings_sort_reading_progress, BookshelfSortBy.ReadingProgress.labelRes)
        assertEquals(DesignSystemR.string.bookshelf_settings_sort_descending, BookshelfSortOrder.Descending.labelRes)
        assertEquals(DesignSystemR.string.bookshelf_settings_sort_ascending, BookshelfSortOrder.Ascending.labelRes)
        assertEquals(DesignSystemR.string.bookshelf_settings_sort_random, BookshelfSortOrder.Random.labelRes)

        assertEquals(R.string.search_filter_status_reading, BookshelfReadingStatusFilter.Reading.labelRes)
        assertEquals(R.string.search_filter_status_unread, BookshelfReadingStatusFilter.Unread.labelRes)
        assertEquals(R.string.search_filter_status_finished, BookshelfReadingStatusFilter.Finished.labelRes)
        assertEquals(R.string.search_filter_origin_local, BookImportOrigin.Local.searchFilterLabelRes)
        assertEquals(R.string.book_detail_import_source_webdav, BookImportOrigin.WebDAV.searchFilterLabelRes)
        assertEquals(R.string.book_detail_import_source_google_drive, BookImportOrigin.GoogleDrive.searchFilterLabelRes)
        assertEquals(R.string.book_detail_import_source_online_plugin, BookImportOrigin.OnlinePlugin.searchFilterLabelRes)

        assertEquals(R.string.search_scope_title, BookshelfSearchScope.Title.labelRes)
        assertEquals(R.string.search_scope_author, BookshelfSearchScope.Author.labelRes)
        assertEquals(R.string.search_scope_illustrator, BookshelfSearchScope.Illustrator.labelRes)
        assertEquals(R.string.search_scope_series, BookshelfSearchScope.Series.labelRes)
        assertEquals(R.string.search_scope_subject, BookshelfSearchScope.Subject.labelRes)
        assertEquals(R.string.search_placeholder_subject, BookshelfSearchScope.Subject.placeholderRes)

        assertEquals(R.string.bookshelf_subgroup_style_section, BookshelfSubGroupStyle.Section.labelRes)
        assertEquals(R.string.bookshelf_subgroup_style_folder, BookshelfSubGroupStyle.Folder.labelRes)
        assertEquals(R.string.bookshelf_subgroup_ungrouped_series, BookshelfGroupBy.Series.ungroupedSectionLabelRes)
        assertEquals(R.string.bookshelf_subgroup_ungrouped_author, BookshelfGroupBy.Author.ungroupedSectionLabelRes)
        assertEquals(R.string.bookshelf_subgroup_ungrouped_other, BookshelfGroupBy.Directory.ungroupedSectionLabelRes)
    }

    @Test
    fun formatDisplayPath_handlesRootAndNestedSafUris() {
        assertEquals(
            "Books/Sci-Fi",
            formatDisplayPath("content://com.android.externalstorage.documents/tree/primary%3ABooks%2FSci-Fi"),
        )
        assertEquals(
            "/",
            formatDisplayPath("content://com.android.externalstorage.documents/tree/primary%3A"),
        )
        assertEquals(
            "SDCard:Novels",
            formatDisplayPath("content://com.android.externalstorage.documents/tree/SDCard%3ANovels"),
        )
    }
}
