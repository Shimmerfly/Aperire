package com.dollchestra.aperire.ui.navigation

import androidx.navigation3.runtime.NavKey
import com.dollchestra.aperire.ui.settings.SettingsCategory
import kotlinx.serialization.Serializable

/**
 * 主界面对外触发的统一导航意图动作密封契约。
 */
sealed interface MainNavAction {
    data class OpenBook(
        val bookId: Long,
        val chapterIndex: Int? = null,
        val isOpeningAsCover: Boolean = false,
        val categoryKey: String? = null,
    ) : MainNavAction

    data class OpenOnlineBook(
        val extensionId: String,
        val workId: String,
        val chapterId: String? = null,
        val initialTitle: String = "",
    ) : MainNavAction

    data class OpenBookDetail(
        val bookId: Long,
        val categoryKey: String? = null,
    ) : MainNavAction
    data object OpenImport : MainNavAction
    data object OpenTransfers : MainNavAction
    data object OpenReadingStats : MainNavAction
    data object OpenCategoryManagement : MainNavAction
    data object OpenAccounts : MainNavAction
    data class OpenSettingsCategory(val category: SettingsCategory) : MainNavAction
    data class OpenRoute(val route: RegularRoute) : MainNavAction
}

/**
 * 全局导航路由顶层密封契约（Navigation 3 [NavKey]）。
 *
 * 划分独立全屏阅读器舞台路由（[ReaderRoute]）与常规页面栈路由（[RegularRoute]），
 * 驱动双轨舞台架构在进退场时分别执行原生 AOSP 动画与共享元素转场。
 */
@Serializable
sealed interface AperireRoute : NavKey

/**
 * 常规页面栈（Regular Stack）路由密封契约。
 *
 * 纳入常规页面栈管理，支持 AOSP Activity 进退场动画与 Pixel 系统级预测式返回手势。
 */
@Serializable
sealed interface RegularRoute : AperireRoute

@Serializable
data object OnboardingRoute : RegularRoute

@Serializable
data object BookshelfRoute : RegularRoute

@Serializable
data object BookshelfImportRoute : RegularRoute

@Serializable
data object TransfersRoute : RegularRoute

@Serializable
data object ReadingStatsRoute : RegularRoute

/**
 * 全屏阅读器独立舞台路由。
 *
 * [sessionId] 用于区分同书籍连续打开的不同会话，确保 Nav3 装饰器按独立 [contentKey] 隔离与回收 ViewModel/SaveableState。
 */
@Serializable
data class ReaderRoute(
    val bookId: Long = 0L,
    val initialChapterIndex: Int? = null,
    val initialAnchor: String? = null,
    val isOpeningAsCover: Boolean = false,
    val sessionId: Int = 0,
    val categoryKey: String? = null,
    val onlineExtensionId: String? = null,
    val onlineWorkId: String? = null,
    val onlineChapterId: String? = null,
    val onlineInitialTitle: String = "",
    val openedFromBookDetail: Boolean = false,
) : AperireRoute

@Serializable
data class BookDetailRoute(
    val bookId: Long,
    val categoryKey: String? = null,
) : RegularRoute

@Serializable
data class BookMetadataEditorRoute(
    val bookId: Long,
) : RegularRoute

@Serializable
data class DiscoverWorkDetailRoute(
    val extensionId: String,
    val workId: String,
    val initialTitle: String = "",
) : RegularRoute

@Serializable
data class DiscoverAuthorRoute(
    val extensionId: String,
    val authorId: String,
    val initialAuthorName: String = "",
) : RegularRoute

@Serializable
data class ExtensionLoginRoute(
    val extensionId: String,
) : RegularRoute

@Serializable
data object ExtensionManagementRoute : RegularRoute

@Serializable
data class ExtensionDetailRoute(
    val extensionId: String,
) : RegularRoute

@Serializable
data object AppearanceSettingsRoute : RegularRoute

@Serializable
data object PalettePreviewRoute : RegularRoute

@Serializable
data object BookManagementSettingsRoute : RegularRoute

@Serializable
data object BookshelfSettingsRoute : RegularRoute

@Serializable
data object CategoryManagementRoute : RegularRoute

@Serializable
data object GroupAliasManagementRoute : RegularRoute

@Serializable
data object StorageSettingsRoute : RegularRoute

@Serializable
data object AccountsSettingsRoute : RegularRoute

@Serializable
data object ReaderSettingsRoute : RegularRoute

@Serializable
data object CustomCssEditorRoute : RegularRoute

@Serializable
data object ReaderFontSettingsRoute : RegularRoute

@Serializable
data object AboutSettingsRoute : RegularRoute

@Serializable
data object DeveloperOptionsRoute : RegularRoute

@Serializable
data object DiagnosticLogsRoute : RegularRoute

@Serializable
data object LicensesRoute : RegularRoute

fun SettingsCategory.toRoute(): RegularRoute = when (this) {
    SettingsCategory.Appearance -> AppearanceSettingsRoute
    SettingsCategory.BookManagement -> BookManagementSettingsRoute
    SettingsCategory.Bookshelf -> BookshelfSettingsRoute
    SettingsCategory.Reader -> ReaderSettingsRoute
    SettingsCategory.DataAndBackup -> StorageSettingsRoute
    SettingsCategory.About -> AboutSettingsRoute
}

/**
 * 与 Nav3 `NavEntry.contentKey` 及 `AospStageTransitionController` 共用的稳定舞台页面标识。
 */
internal fun AperireRoute.stageKey(): String = toString()
