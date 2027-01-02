package com.dollchestra.aperire.ui.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.navigation.BookshelfImportRoute
import com.dollchestra.aperire.ui.navigation.CategoryManagementRoute
import com.dollchestra.aperire.ui.navigation.CustomCssEditorRoute
import com.dollchestra.aperire.ui.navigation.DeveloperOptionsRoute
import com.dollchestra.aperire.ui.navigation.DiagnosticLogsRoute
import com.dollchestra.aperire.ui.navigation.ExtensionManagementRoute
import com.dollchestra.aperire.ui.navigation.GroupAliasManagementRoute
import com.dollchestra.aperire.ui.navigation.LicensesRoute
import com.dollchestra.aperire.ui.navigation.PalettePreviewRoute
import com.dollchestra.aperire.ui.navigation.ReaderFontSettingsRoute
import com.dollchestra.aperire.ui.navigation.RegularRoute

enum class SettingsSearchGroup(
    @get:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    Accounts(R.string.settings_account_title, AperireIcons.CloudSync),
    Appearance(R.string.settings_category_appearance, AperireIcons.Palette),
    BookManagement(R.string.settings_category_book_management, AperireIcons.LibraryBooks),
    Bookshelf(R.string.settings_category_bookshelf, AperireIcons.MenuBook),
    Reader(R.string.settings_category_reader, AperireIcons.AutoStories),
    DataAndBackup(R.string.settings_category_data, AperireIcons.Storage),
    About(R.string.settings_category_about, AperireIcons.Info),
}

sealed interface SettingsSearchTarget {
    data object OpenAccounts : SettingsSearchTarget
    data class OpenCategory(val category: SettingsCategory) : SettingsSearchTarget
    data class OpenRoute(val route: RegularRoute) : SettingsSearchTarget
}

@Immutable
data class SettingsSearchEntry(
    val id: String,
    val group: SettingsSearchGroup,
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int? = null,
    val icon: ImageVector,
    val target: SettingsSearchTarget,
    val extraKeywords: List<String> = emptyList(),
)

@Immutable
data class ResolvedSettingsSearchItem(
    val entry: SettingsSearchEntry,
    val title: String,
    val groupLabel: String,
    val description: String?,
    val haystack: String,
)

private val SETTINGS_SEARCH_ENTRIES: List<SettingsSearchEntry> = listOf(
    // Cloud Sync & Accounts
    SettingsSearchEntry(
        id = "accounts_hub",
        group = SettingsSearchGroup.Accounts,
        titleRes = R.string.settings_account_title,
        descRes = R.string.settings_account_desc,
        icon = AperireIcons.CloudSync,
        target = SettingsSearchTarget.OpenAccounts,
        extraKeywords = listOf("sync", "cloud", "account", "同步", "云盘", "账号", "クラウド", "同期"),
    ),
    SettingsSearchEntry(
        id = "accounts_google_drive",
        group = SettingsSearchGroup.Accounts,
        titleRes = R.string.accounts_service_google_drive,
        descRes = R.string.accounts_google_desc,
        icon = AperireIcons.Cloud,
        target = SettingsSearchTarget.OpenAccounts,
        extraKeywords = listOf("google", "drive", "gdrive", "谷歌"),
    ),
    SettingsSearchEntry(
        id = "accounts_onedrive",
        group = SettingsSearchGroup.Accounts,
        titleRes = R.string.accounts_service_onedrive,
        descRes = R.string.accounts_onedrive_desc,
        icon = AperireIcons.Cloud,
        target = SettingsSearchTarget.OpenAccounts,
        extraKeywords = listOf("microsoft", "onedrive", "微软"),
    ),
    SettingsSearchEntry(
        id = "accounts_webdav",
        group = SettingsSearchGroup.Accounts,
        titleRes = R.string.accounts_service_webdav,
        descRes = R.string.accounts_server_url,
        icon = AperireIcons.Cloud,
        target = SettingsSearchTarget.OpenAccounts,
        extraKeywords = listOf("webdav", "nas", "alist", "jianguoyun", "坚果云"),
    ),
    SettingsSearchEntry(
        id = "accounts_s3",
        group = SettingsSearchGroup.Accounts,
        titleRes = R.string.accounts_service_s3,
        descRes = R.string.accounts_s3_path_style_desc,
        icon = AperireIcons.Cloud,
        target = SettingsSearchTarget.OpenAccounts,
        extraKeywords = listOf("s3", "r2", "minio", "aws", "cloudflare", "oss"),
    ),
    SettingsSearchEntry(
        id = "accounts_auto_sync",
        group = SettingsSearchGroup.Accounts,
        titleRes = R.string.accounts_auto_sync_title,
        descRes = R.string.accounts_auto_sync_switch_desc,
        icon = AperireIcons.Sync,
        target = SettingsSearchTarget.OpenAccounts,
        extraKeywords = listOf("wifi", "schedule", "auto", "自动同步"),
    ),

    // Appearance
    SettingsSearchEntry(
        id = "appearance_theme_mode",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_theme_mode,
        descRes = R.string.settings_category_appearance_desc,
        icon = AperireIcons.DarkMode,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("dark", "light", "theme", "深色", "浅色", "暗黑", "夜间", "ダーク"),
    ),
    SettingsSearchEntry(
        id = "appearance_amoled",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_amoled_black,
        descRes = R.string.appearance_amoled_black_desc,
        icon = AperireIcons.DarkMode,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("oled", "amoled", "pure black", "纯黑"),
    ),
    SettingsSearchEntry(
        id = "appearance_book_dynamic_color",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_book_dynamic_color,
        descRes = R.string.appearance_book_dynamic_color_desc,
        icon = AperireIcons.Palette,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf(
            "book",
            "cover",
            "dynamic",
            "reader",
            "theme",
            "书籍主题色",
            "封面取色",
            "封面配色",
            "書籍主題色",
            "表紙テーマカラー",
        ),
    ),
    SettingsSearchEntry(
        id = "appearance_language",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_language_title,
        descRes = R.string.appearance_language_system,
        icon = AperireIcons.Language,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("language", "locale", "i18n", "语言", "語言", "中文", "繁體", "繁體中文", "日本語", "english"),
    ),
    SettingsSearchEntry(
        id = "appearance_haptic_feedback",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_haptic_feedback,
        descRes = R.string.appearance_haptic_feedback_desc,
        icon = AperireIcons.TouchApp,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("haptic", "vibration", "vibrate", "震动", "振動", "触感", "觸感", "振動フィードバック"),
    ),
    SettingsSearchEntry(
        id = "appearance_predictive_back",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_predictive_back,
        descRes = R.string.appearance_predictive_back_desc,
        icon = AperireIcons.ArrowBack,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("predictive", "back gesture", "预测返回", "預測返回", "手势", "手勢", "ジェスチャー"),
    ),
    SettingsSearchEntry(
        id = "appearance_app_icon",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_app_icon,
        descRes = null,
        icon = AperireIcons.Brush,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf(
            "icon",
            "launcher",
            "holiday",
            "seasonal",
            "christmas",
            "lunar new year",
            "chinese new year",
            "spring festival",
            "monet",
            "sepia",
            "wisteria",
            "porcelain",
            "paper",
            "botanical",
            "图标",
            "桌面图标",
            "节日",
            "圣诞",
            "春节",
            "新年",
            "醒狮",
            "莫奈海盐",
            "羊皮书卷",
            "紫藤暮色",
            "青花霁蓝",
            "宣纸水墨",
            "茶绿森系",
            "圖示",
            "節日",
            "聖誕",
            "春節",
            "アイコン",
            "ホリデー",
            "祝日",
            "クリスマス",
            "旧正月",
        ),
    ),
    SettingsSearchEntry(
        id = "appearance_color_style",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_color_system_title,
        descRes = R.string.appearance_palette_style,
        icon = AperireIcons.Palette,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("color", "monet", "dynamic", "seed", "palette", "动态取色", "配色", "主题色"),
    ),
    SettingsSearchEntry(
        id = "appearance_contrast",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_contrast_level,
        icon = AperireIcons.Contrast,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Appearance),
        extraKeywords = listOf("contrast", "对比度", "コントラスト"),
    ),
    SettingsSearchEntry(
        id = "appearance_palette_preview",
        group = SettingsSearchGroup.Appearance,
        titleRes = R.string.appearance_palette_preview_entry,
        descRes = R.string.appearance_palette_preview_entry_desc,
        icon = AperireIcons.Gradient,
        target = SettingsSearchTarget.OpenRoute(PalettePreviewRoute),
        extraKeywords = listOf("palette", "tokens", "调色板", "色板"),
    ),

    // Book Management
    SettingsSearchEntry(
        id = "book_mgmt_scan_dirs",
        group = SettingsSearchGroup.BookManagement,
        titleRes = R.string.book_management_section_scan_dirs,
        descRes = R.string.settings_category_book_management_desc,
        icon = AperireIcons.FolderOpen,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.BookManagement),
        extraKeywords = listOf("scan", "folder", "directory", "目录", "扫描", "文件夹"),
    ),
    SettingsSearchEntry(
        id = "book_mgmt_filters",
        group = SettingsSearchGroup.BookManagement,
        titleRes = R.string.book_management_section_filters,
        descRes = R.string.book_management_min_size_desc,
        icon = AperireIcons.FilterAlt,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.BookManagement),
        extraKeywords = listOf("epub", "txt", "mobi", "azw3", "azw", "fb2", "size", "过滤", "格式"),
    ),
    SettingsSearchEntry(
        id = "book_mgmt_extensions",
        group = SettingsSearchGroup.BookManagement,
        titleRes = R.string.extensions_management_title,
        descRes = R.string.extensions_management_desc,
        icon = AperireIcons.Extension,
        target = SettingsSearchTarget.OpenRoute(ExtensionManagementRoute),
        extraKeywords = listOf("extension", "plugin", "repository", "repo", "source", "插件", "扩展", "书源", "仓库", "拡張", "ソース"),
    ),
    SettingsSearchEntry(
        id = "book_mgmt_discover_tab",
        group = SettingsSearchGroup.BookManagement,
        titleRes = R.string.extensions_discover_tab_title,
        descRes = R.string.extensions_discover_tab_desc,
        icon = AperireIcons.Visibility,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.BookManagement),
        extraKeywords = listOf("discover", "tab", "dock", "navigation", "发现", "标签页", "导航", "探す"),
    ),
    SettingsSearchEntry(
        id = "book_mgmt_import",
        group = SettingsSearchGroup.BookManagement,
        titleRes = R.string.book_management_open_import_button,
        icon = AperireIcons.LibraryAdd,
        target = SettingsSearchTarget.OpenRoute(BookshelfImportRoute),
        extraKeywords = listOf("import", "导入", "インポート"),
    ),
    SettingsSearchEntry(
        id = "book_mgmt_auto_sync",
        group = SettingsSearchGroup.BookManagement,
        titleRes = R.string.book_management_auto_sync_title,
        descRes = R.string.book_management_auto_sync_desc,
        icon = AperireIcons.Sync,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.BookManagement),
        extraKeywords = listOf("launch", "startup", "启动同步"),
    ),

    // Bookshelf
    SettingsSearchEntry(
        id = "bookshelf_layout",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_layout_title,
        descRes = R.string.settings_category_bookshelf_desc,
        icon = AperireIcons.GridView,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Bookshelf),
        extraKeywords = listOf(
            "grid", "list", "roam", "canvas", "infinite", "finite", "hue", "color", "columns", "density", "compact",
            "网格", "列表", "漫游", "画布", "无限", "有限", "色相", "主色调", "色相书墙", "列数", "密度", "紧凑", "散策", "カラー", "コンパクト",
        ),
    ),
    SettingsSearchEntry(
        id = "bookshelf_cover",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_skeuomorphic_cover,
        descRes = R.string.bookshelf_settings_show_progress_indicator,
        icon = AperireIcons.Book,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Bookshelf),
        extraKeywords = listOf("3d", "cover", "progress", "ring", "bar", "badge", "封面", "进度", "圆环", "进度条", "百分比", "拟物"),
    ),
    SettingsSearchEntry(
        id = "bookshelf_direct_reading",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_direct_reading,
        descRes = R.string.bookshelf_settings_direct_reading_desc,
        icon = AperireIcons.TouchApp,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Bookshelf),
        extraKeywords = listOf("tap", "detail", "直达阅读", "详情"),
    ),
    SettingsSearchEntry(
        id = "bookshelf_resume_on_launch",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_resume_reader_on_launch,
        descRes = R.string.bookshelf_settings_resume_reader_on_launch_desc,
        icon = AperireIcons.AutoStories,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Bookshelf),
        extraKeywords = listOf("resume", "launch", "启动恢复", "继续阅读"),
    ),
    SettingsSearchEntry(
        id = "bookshelf_startup_category",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_startup_category,
        descRes = R.string.bookshelf_settings_startup_category_desc,
        icon = AperireIcons.CollectionsBookmark,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Bookshelf),
        extraKeywords = listOf("startup", "default", "category", "launch", "启动", "默认分类", "起動"),
    ),
    SettingsSearchEntry(
        id = "bookshelf_remember_category_view",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_view_options_remember_per_category,
        descRes = R.string.bookshelf_view_options_remember_per_category_desc,
        icon = AperireIcons.Tune,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Bookshelf),
        extraKeywords = listOf("category", "view", "remember", "per category", "分类", "记住", "独立视图", "カテゴリ"),
    ),
    SettingsSearchEntry(
        id = "bookshelf_categories",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_manage_categories,
        descRes = R.string.bookshelf_settings_manage_categories_desc,
        icon = AperireIcons.Category,
        target = SettingsSearchTarget.OpenRoute(CategoryManagementRoute),
        extraKeywords = listOf("category", "tag", "rule", "分类", "分组", "カテゴリ"),
    ),
    SettingsSearchEntry(
        id = "bookshelf_group_aliases",
        group = SettingsSearchGroup.Bookshelf,
        titleRes = R.string.bookshelf_settings_group_aliases,
        descRes = R.string.bookshelf_settings_group_aliases_desc,
        icon = AperireIcons.Merge,
        target = SettingsSearchTarget.OpenRoute(GroupAliasManagementRoute),
        extraKeywords = listOf("alias", "merge", "author", "series", "别名", "合并"),
    ),

    // Reader
    SettingsSearchEntry(
        id = "reader_typography",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.reader_settings_cat_typography,
        descRes = R.string.reader_settings_section_layout,
        icon = AperireIcons.FormatSize,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
        extraKeywords = listOf("font size", "line height", "indent", "spacing", "align", "字号", "行距", "段距", "缩进", "排版"),
    ),
    SettingsSearchEntry(
        id = "reader_fonts",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.reader_settings_font_family,
        descRes = R.string.reader_settings_override_book_font,
        icon = AperireIcons.TextFields,
        target = SettingsSearchTarget.OpenRoute(ReaderFontSettingsRoute),
        extraKeywords = listOf("font", "ttf", "otf", "typeface", "字体", "フォント"),
    ),
    SettingsSearchEntry(
        id = "reader_chinese_script",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.reader_settings_chinese_conversion,
        descRes = R.string.reader_settings_section_text_processing,
        icon = AperireIcons.ChineseScript,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
        extraKeywords = listOf("simplified", "traditional", "chinese", "简繁", "繁体", "简体", "转换"),
    ),
    SettingsSearchEntry(
        id = "reader_page_theme",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.reader_settings_cat_page_theme,
        descRes = R.string.reader_settings_section_page_margins,
        icon = AperireIcons.AutoStories,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
        extraKeywords = listOf("margin", "background", "vertical", "rtl", "页边距", "竖排", "背景"),
    ),
    SettingsSearchEntry(
        id = "reader_status_bar",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.status_bar_editor_title,
        descRes = R.string.status_bar_editor_shelf_desc,
        icon = AperireIcons.ViewAgenda,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
        extraKeywords = listOf("header", "footer", "battery", "clock", "页眉", "页脚", "状态栏"),
    ),
    SettingsSearchEntry(
        id = "reader_controls",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.reader_settings_cat_controls,
        descRes = R.string.settings_category_reader_desc,
        icon = AperireIcons.TouchApp,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.Reader),
        extraKeywords = listOf("volume", "tap", "swipe", "turn page", "翻页", "音量键", "手势"),
    ),
    SettingsSearchEntry(
        id = "reader_custom_css",
        group = SettingsSearchGroup.Reader,
        titleRes = R.string.css_editor_title,
        icon = AperireIcons.Code,
        target = SettingsSearchTarget.OpenRoute(CustomCssEditorRoute),
        extraKeywords = listOf("css", "style", "stylesheet", "自定义样式"),
    ),

    // Storage & Backup
    SettingsSearchEntry(
        id = "storage_breakdown",
        group = SettingsSearchGroup.DataAndBackup,
        titleRes = R.string.data_backup_storage_breakdown,
        descRes = R.string.settings_category_data_desc,
        icon = AperireIcons.Storage,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.DataAndBackup),
        extraKeywords = listOf("storage", "space", "disk", "存储", "空间"),
    ),
    SettingsSearchEntry(
        id = "storage_backup_export",
        group = SettingsSearchGroup.DataAndBackup,
        titleRes = R.string.data_backup_export_title,
        descRes = R.string.data_backup_export_desc,
        icon = AperireIcons.SaveAlt,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.DataAndBackup),
        extraKeywords = listOf("backup", "export", "备份", "导出", "バックアップ"),
    ),
    SettingsSearchEntry(
        id = "storage_backup_restore",
        group = SettingsSearchGroup.DataAndBackup,
        titleRes = R.string.data_backup_restore_title,
        descRes = R.string.data_backup_restore_desc,
        icon = AperireIcons.SettingsBackupRestore,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.DataAndBackup),
        extraKeywords = listOf("restore", "import", "恢复", "还原", "復元"),
    ),
    SettingsSearchEntry(
        id = "storage_auto_backup",
        group = SettingsSearchGroup.DataAndBackup,
        titleRes = R.string.data_backup_auto_title,
        descRes = R.string.data_backup_auto_switch_desc,
        icon = AperireIcons.Save,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.DataAndBackup),
        extraKeywords = listOf("auto backup", "schedule", "自动备份"),
    ),
    SettingsSearchEntry(
        id = "storage_clear_cache",
        group = SettingsSearchGroup.DataAndBackup,
        titleRes = R.string.data_backup_clear_cache_title,
        descRes = R.string.data_backup_clean_orphan_covers_desc,
        icon = AperireIcons.DeleteSweep,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.DataAndBackup),
        extraKeywords = listOf("cache", "clean", "cover", "缓存", "清理", "キャッシュ"),
    ),

    // About & Developer
    SettingsSearchEntry(
        id = "about_updates",
        group = SettingsSearchGroup.About,
        titleRes = R.string.about_check_update,
        descRes = R.string.about_update_channel,
        icon = AperireIcons.SystemUpdate,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.About),
        extraKeywords = listOf("update", "auto", "automatic", "version", "nightly", "release", "更新", "自动", "版本", "アップデート", "自動"),
    ),
    SettingsSearchEntry(
        id = "about_changelog",
        group = SettingsSearchGroup.About,
        titleRes = R.string.about_changelog,
        descRes = R.string.about_changelog_desc,
        icon = AperireIcons.ReceiptLong,
        target = SettingsSearchTarget.OpenCategory(SettingsCategory.About),
        extraKeywords = listOf("changelog", "notes", "更新日志"),
    ),
    SettingsSearchEntry(
        id = "about_licenses",
        group = SettingsSearchGroup.About,
        titleRes = R.string.about_licenses,
        descRes = R.string.about_licenses_desc,
        icon = AperireIcons.Description,
        target = SettingsSearchTarget.OpenRoute(LicensesRoute),
        extraKeywords = listOf("license", "open source", "开源", "许可", "ライセンス"),
    ),
    SettingsSearchEntry(
        id = "about_developer_options",
        group = SettingsSearchGroup.About,
        titleRes = R.string.about_developer_options,
        descRes = R.string.about_developer_options_desc,
        icon = AperireIcons.DeveloperMode,
        target = SettingsSearchTarget.OpenRoute(DeveloperOptionsRoute),
        extraKeywords = listOf("developer", "debug", "webview", "hud", "开发者", "调试", "開発者"),
    ),
    SettingsSearchEntry(
        id = "about_diagnostic_logs",
        group = SettingsSearchGroup.About,
        titleRes = R.string.developer_logs_title,
        descRes = R.string.developer_verbose_logging_desc,
        icon = AperireIcons.Article,
        target = SettingsSearchTarget.OpenRoute(DiagnosticLogsRoute),
        extraKeywords = listOf("log", "crash", "diagnostic", "日志", "崩溃", "诊断", "ログ"),
    ),
)

fun buildResolvedSettingsSearchIndex(resources: Resources): List<ResolvedSettingsSearchItem> =
    SETTINGS_SEARCH_ENTRIES.map { entry ->
        val title = resources.getString(entry.titleRes)
        val groupLabel = resources.getString(entry.group.labelRes)
        val desc = entry.descRes?.let { resources.getString(it) }
        val haystack = buildString {
            append(title)
            append(' ')
            append(groupLabel)
            if (!desc.isNullOrBlank()) {
                append(' ')
                append(desc)
            }
            for (kw in entry.extraKeywords) {
                append(' ')
                append(kw)
            }
        }
        ResolvedSettingsSearchItem(
            entry = entry,
            title = title,
            groupLabel = groupLabel,
            description = desc,
            haystack = haystack,
        )
    }

fun filterSettingsSearchItems(
    items: List<ResolvedSettingsSearchItem>,
    query: String,
    selectedGroup: SettingsSearchGroup? = null,
): List<ResolvedSettingsSearchItem> {
    val trimmed = query.trim()
    val scoped = if (selectedGroup != null) {
        items.filter { it.entry.group == selectedGroup }
    } else {
        items
    }
    if (trimmed.isEmpty()) {
        return if (selectedGroup != null) scoped else emptyList()
    }
    val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val matched = scoped.filter { item ->
        tokens.all { token -> item.haystack.contains(token, ignoreCase = true) }
    }
    return matched.sortedWith(
        compareByDescending<ResolvedSettingsSearchItem> { item ->
            item.title.startsWith(trimmed, ignoreCase = true)
        }.thenByDescending { item ->
            item.title.contains(trimmed, ignoreCase = true)
        }
    )
}
