@file:Suppress("ViewModelForwarding")

package com.dollchestra.aperire.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.ui.components.TransferTopBarAction
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.components.placeholderRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.LocalMainSearchBar
import com.dollchestra.aperire.ui.designsystem.kit.LocalMainSearchAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireDockAutoHideState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.runWithReveal
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.discover.DiscoverScreen
import com.dollchestra.aperire.ui.discover.DiscoverUiState
import com.dollchestra.aperire.ui.discover.DiscoverViewModel
import com.dollchestra.aperire.ui.library.BookshelfScreen
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.history.HistoryLocatorState
import com.dollchestra.aperire.ui.history.HistoryScreen
import com.dollchestra.aperire.ui.history.HistoryViewModel
import com.dollchestra.aperire.ui.navigation.DiscoverAuthorRoute
import com.dollchestra.aperire.ui.navigation.DiscoverWorkDetailRoute
import com.dollchestra.aperire.ui.navigation.ExtensionDetailRoute
import com.dollchestra.aperire.ui.navigation.ExtensionLoginRoute
import com.dollchestra.aperire.ui.navigation.ExtensionManagementRoute
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.MainNavAction
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackScope
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.navigation.PageLayerTransform
import com.dollchestra.aperire.ui.navigation.RegularRoute
import com.dollchestra.aperire.ui.navigation.runStageSlideAnimation
import com.dollchestra.aperire.ui.navigation.stagePageLayer
import com.dollchestra.aperire.ui.settings.SettingsCategory
import com.dollchestra.aperire.ui.settings.SettingsScreen
import com.dollchestra.aperire.ui.settings.SettingsSearchGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private const val PEER_TAB_DURATION_MS = 300
private const val PEER_EXIT_DURATION_MS = 160f
private const val PEER_ENTER_SHIFT_RATIO = 0.22f
private const val PEER_EXIT_SHIFT_RATIO = 0.10f
private const val DOCK_HIDE_SLIDE_DIVISOR = 3f
private const val DOCK_SELECTION_HIDE_SCALE = 0.92f
private const val DOCK_HIDE_UNPLACE_THRESHOLD = 0.99f
private val DOCK_SEARCH_INPUT_SPACING = 8.dp
private val DOCK_SEARCH_TRAILING_PADDING = 12.dp
private val DOCK_SEARCH_STRIP_ITEM_SPACING = 8.dp
private val DOCK_SELECTION_HIDE_SLIDE = 20.dp
private val DEFAULT_HISTORY_LOCATOR_STATE = HistoryLocatorState()
private val DEFAULT_DISCOVER_UI_STATE = DiscoverUiState()

// region 1. Contracts & Navigation Policy

internal fun resolveShowDiscoverTab(
    visibility: DiscoverTabVisibility,
    hasInstalledExtensions: Boolean,
): Boolean = when (visibility) {
    DiscoverTabVisibility.Auto -> hasInstalledExtensions
    DiscoverTabVisibility.AlwaysShow -> true
    DiscoverTabVisibility.AlwaysHide -> false
}

enum class MainNavTab(
    @get:StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    Bookshelf(R.string.nav_bookshelf, AperireIcons.MenuBook),
    History(R.string.nav_history, AperireIcons.History),
    Discover(R.string.nav_discover, AperireIcons.Explore),
    Settings(R.string.nav_settings, AperireIcons.Settings),
}

enum class MainBackAction {
    CloseSearch,
    NavigateToBookshelf,
    PassThrough,
}

/**
 * 主界面返回优先级策略（搜索态优先于子 Tab 返回，最顶层书架态透传系统返回）。
 */
data class MainBackNavigationPolicy(
    val selectedTab: MainNavTab = MainNavTab.Bookshelf,
    val isSearchOpen: Boolean = false,
) {
    val isSearchBackEnabled: Boolean
        get() = resolveBackAction() == MainBackAction.CloseSearch

    val isTabBackEnabled: Boolean
        get() = resolveBackAction() == MainBackAction.NavigateToBookshelf

    fun resolveBackAction(): MainBackAction = when {
        isSearchOpen -> MainBackAction.CloseSearch
        selectedTab != MainNavTab.Bookshelf -> MainBackAction.NavigateToBookshelf
        else -> MainBackAction.PassThrough
    }
}

// endregion

// region 2. Main Screen Container & Shell

/**
 * 托管书架、阅读历史与设置三大主标签页舞台，协调预测式返回手势与同级微视差切换，
 * 并通过单向动作流派发导航意图。
 */
@Composable
fun MainScreen(
    onAction: (MainNavAction) -> Unit,
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    historyViewModel: HistoryViewModel = viewModel(),
    discoverViewModel: DiscoverViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    isTopActiveProvider: () -> Boolean = { true },
    mainScreenAlphaProvider: () -> Float = { 1f },
    navBarHideProgressProvider: () -> Float = { 0f },
) {
    val selectedTabState = rememberSaveable { mutableStateOf(MainNavTab.Bookshelf) }
    var selectedTab by selectedTabState
    val scrollToTopControllers = remember {
        MainNavTab.entries.associateWith { AperireDockScrollToTopController() }
    }
    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var autoFocusSearchOnOpen by remember { mutableStateOf(true) }
    val searchBarState by bookshelfViewModel.searchBarState.collectAsStateWithLifecycle()
    val historyLocatorState = if (selectedTab == MainNavTab.History) {
        historyViewModel.locatorState.collectAsStateWithLifecycle().value
    } else {
        DEFAULT_HISTORY_LOCATOR_STATE
    }
    val discoverUiState = if (selectedTab == MainNavTab.Discover) {
        discoverViewModel.uiState.collectAsStateWithLifecycle().value
    } else {
        DEFAULT_DISCOVER_UI_STATE
    }
    var settingsSearchQuery by rememberSaveable { mutableStateOf("") }
    var settingsSearchGroup by rememberSaveable { mutableStateOf<SettingsSearchGroup?>(null) }
    var settingsSearchMatchCount by remember { mutableIntStateOf(0) }
    val currentSearchQuery by rememberUpdatedState(searchBarState.query)
    val currentSelectedTab by rememberUpdatedState(selectedTab)
    val context = LocalContext.current
    val bookManagementSettings by remember(context) {
        AppDataRegistry.bookManagementSettingsStore(context).settingsState
    }.collectAsStateWithLifecycle()
    val hasEnabledExtensions = if (bookManagementSettings.discoverTabVisibility == DiscoverTabVisibility.Auto) {
        remember(context) {
            AppDataRegistry.extensionRepositoryManager(context).installedExtensions
        }.collectAsStateWithLifecycle().value.any { it.enabled }
    } else {
        false
    }
    val showDiscoverTab = resolveShowDiscoverTab(
        visibility = bookManagementSettings.discoverTabVisibility,
        hasInstalledExtensions = hasEnabledExtensions,
    )
    val visibleTabs = remember(showDiscoverTab) {
        if (showDiscoverTab) {
            MainNavTab.entries
        } else {
            MainNavTab.entries.filter { it != MainNavTab.Discover }
        }
    }
    LaunchedEffect(showDiscoverTab) {
        if (!showDiscoverTab && selectedTab == MainNavTab.Discover) {
            if (isSearchActive) {
                discoverViewModel.exitSearchMode()
                isSearchActive = false
            }
            selectedTab = MainNavTab.Bookshelf
        }
    }
    // 仅挂载已访问 Tab；其余 Tab 在底部栏按下（onTabPrewarm）或选中时按需挂载，避免冷启动激活未访问页的数据库与网络开销。
    var mountedTabs by remember { mutableStateOf(setOf(selectedTab)) }
    val isSplashCleared = LocalStartupSplashCleared.current
    var isBookshelfInitialRevealDone by remember {
        mutableStateOf(selectedTab != MainNavTab.Bookshelf)
    }
    val onBookshelfInitialRevealComplete = remember {
        { isBookshelfInitialRevealDone = true }
    }

    LaunchedEffect(isSplashCleared, isBookshelfInitialRevealDone) {
        if (!isSplashCleared || !isBookshelfInitialRevealDone) return@LaunchedEffect
        AppWarmupCoordinator.onStartupRevealCompleted(context)
    }

    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val fallbackSize = LocalWindowInfo.current.containerSize
    val peerTabController = rememberPeerTabTransitionController()

    val currentIsTopActiveProvider by rememberUpdatedState(isTopActiveProvider)
    val backPolicy = MainBackNavigationPolicy(
        selectedTab = selectedTab,
        isSearchOpen = isSearchActive,
    )
    val onSearchClose: () -> Unit = remember(bookshelfViewModel, historyViewModel, discoverViewModel) {
        {
            isSearchActive = false
            when (currentSelectedTab) {
                MainNavTab.Bookshelf -> bookshelfViewModel.clearSearch()
                MainNavTab.History -> historyViewModel.clearLocator()
                MainNavTab.Discover -> discoverViewModel.exitSearchMode()
                MainNavTab.Settings -> {
                    settingsSearchQuery = ""
                    settingsSearchGroup = null
                }
            }
        }
    }

    val searchBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = searchBackState,
        isBackEnabled = backPolicy.isSearchBackEnabled,
        onBackComplete = onSearchClose,
    )

    val tabBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = tabBackState,
        isBackEnabled = backPolicy.isTabBackEnabled,
        onBackComplete = {
            peerTabController.completeNow()
            mountedTabs = mountedTabs + MainNavTab.Bookshelf
            selectedTab = MainNavTab.Bookshelf
        },
    )

    val tabSaveableStateHolder = rememberSaveableStateHolder()

    val appearanceStore = remember(context) { AppDataRegistry.appearanceSettingsStore(context.applicationContext) }
    val themeRevealController = LocalThemeRevealController.current
    val currentDarkMode by rememberUpdatedState(appearanceSettings.darkMode)
    val systemInDark by rememberUpdatedState(isSystemInDarkTheme())
    val onOpenTransfers: () -> Unit = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenTransfers)
        }
    }
    val onToggleTheme: (Offset) -> Unit = remember(appearanceStore, coroutineScope, themeRevealController) {
        { origin ->
            val currentMode = currentDarkMode
            val nextMode = currentMode.next()
            val willChangeVisualBrightness =
                currentMode.isDark(systemInDark) != nextMode.isDark(systemInDark)
            themeRevealController.runWithReveal(
                shouldReveal = willChangeVisualBrightness,
                origin = origin,
            ) {
                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    appearanceStore.updateDarkMode(nextMode)
                }
            }
        }
    }
    val bookshelfTransferAction: @Composable RowScope.() -> Unit = remember(onOpenTransfers) {
        {
            TransferTopBarAction(
                onClick = onOpenTransfers,
                alwaysVisible = false,
            )
        }
    }
    val themeToggleAction: @Composable RowScope.() -> Unit = remember(onToggleTheme, onOpenTransfers) {
        {
            MainTopBarActions(
                darkMode = currentDarkMode,
                onOpenTransfers = onOpenTransfers,
                onToggleTheme = onToggleTheme,
                cloudActionAlwaysVisible = false,
            )
        }
    }
    val settingsTopBarActions: @Composable RowScope.() -> Unit = remember(onToggleTheme, onOpenTransfers) {
        {
            MainTopBarActions(
                darkMode = currentDarkMode,
                onOpenTransfers = onOpenTransfers,
                onToggleTheme = onToggleTheme,
                cloudActionAlwaysVisible = true,
            )
        }
    }

    val currentIsRtl by rememberUpdatedState(isRtl)
    val currentFallbackSize by rememberUpdatedState(fallbackSize)
    val onTabPrewarm: (MainNavTab) -> Unit = remember(historyViewModel, discoverViewModel, context) {
        { tab ->
            if (tab !in mountedTabs) {
                mountedTabs = mountedTabs + tab
            }
            when (tab) {
                MainNavTab.History -> historyViewModel.warmupTimeline()
                MainNavTab.Discover -> discoverViewModel.ensureLoaded()
                MainNavTab.Settings -> AppWarmupCoordinator.warmupSettingsHub(context)
                MainNavTab.Bookshelf -> Unit
            }
        }
    }
    val onTabSelected = remember(peerTabController) {
        { targetTab: MainNavTab ->
            if (targetTab !in mountedTabs) {
                mountedTabs = mountedTabs + targetTab
            }
            peerTabController.completeNow()
            if (isSearchActive) {
                onSearchClose()
            }
            if (selectedTab != targetTab) {
                val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else currentFallbackSize
                val from = selectedTab
                selectedTab = targetTab
                peerTabController.startTransition(
                    fromTab = from,
                    toTab = targetTab,
                    containerWidthPx = effectiveSize.width.toFloat(),
                    isRtl = currentIsRtl,
                )
            } else {
                scrollToTopControllers.getValue(targetTab).scrollToTop()
            }
        }
    }
    LaunchedEffect(bookshelfViewModel) {
        bookshelfViewModel.searchLaunchRequests.collect { request ->
            peerTabController.completeNow()
            if (isSearchActive && currentSelectedTab != MainNavTab.Bookshelf) {
                onSearchClose()
            }
            if (MainNavTab.Bookshelf !in mountedTabs) {
                mountedTabs = mountedTabs + MainNavTab.Bookshelf
            }
            selectedTab = MainNavTab.Bookshelf
            autoFocusSearchOnOpen = request.focusKeyboard
            isSearchActive = true
            if (!request.focusKeyboard) {
                focusManager.clearFocus(force = true)
            }
        }
    }
    LaunchedEffect(discoverViewModel) {
        discoverViewModel.tabActivationRequests.collect { request ->
            peerTabController.completeNow()
            if (isSearchActive && currentSelectedTab != MainNavTab.Discover) {
                onSearchClose()
            }
            if (MainNavTab.Discover !in mountedTabs) {
                mountedTabs = mountedTabs + MainNavTab.Discover
            }
            selectedTab = MainNavTab.Discover
            if (request.openSearch) {
                autoFocusSearchOnOpen = request.focusKeyboard
                isSearchActive = true
                if (!request.focusKeyboard) {
                    focusManager.clearFocus(force = true)
                }
            }
        }
    }

    val bookshelfSearchCallbacks = remember(bookshelfViewModel) {
        BookshelfDockSearchCallbacks(
            onSelectScope = { bookshelfViewModel.setSearchScope(it) },
            onAddEntity = { entity ->
                bookshelfViewModel.addSearchEntityFilter(entity)
                bookshelfViewModel.recordSearchHistory(entity.value)
            },
            onRemoveEntity = { bookshelfViewModel.removeSearchEntityFilter(it) },
            onSelectReadingStatus = { bookshelfViewModel.setReadingStatusFilter(it) },
            onSelectFormat = { bookshelfViewModel.setFormatFilter(it) },
            onSelectOrigin = { bookshelfViewModel.setOriginFilter(it) },
            onSelectHistory = { historyQuery ->
                bookshelfViewModel.updateSearchQuery(historyQuery)
                bookshelfViewModel.recordSearchHistory(historyQuery)
            },
            onRemoveHistory = { bookshelfViewModel.removeRecentSearchQuery(it) },
        )
    }

    val dockSearchState = when (selectedTab) {
        MainNavTab.Bookshelf -> DockSearchInputState(
            query = searchBarState.query,
            placeholder = stringResource(
                searchBarState.filter.scope?.placeholderRes ?: R.string.search_placeholder,
            ),
            onOpen = {
                bookshelfViewModel.clearActiveGroup()
                autoFocusSearchOnOpen = true
                isSearchActive = true
            },
            onClose = onSearchClose,
            onQueryChange = bookshelfViewModel::updateSearchQuery,
            onSubmit = {
                if (searchBarState.query.isNotBlank()) {
                    bookshelfViewModel.recordSearchHistory(searchBarState.query)
                }
            },
        )
        MainNavTab.History -> DockSearchInputState(
            query = historyLocatorState.criteria.query,
            placeholder = stringResource(R.string.history_locator_placeholder),
            onOpen = {
                historyViewModel.warmupTimeline()
                autoFocusSearchOnOpen = true
                isSearchActive = true
            },
            onClose = onSearchClose,
            onQueryChange = historyViewModel::updateLocatorQuery,
            onSubmit = {
                if (historyLocatorState.matches.size > 1) {
                    historyViewModel.stepLocatorMatch(1)
                } else {
                    historyViewModel.jumpToCurrentLocatorMatch()
                }
            },
        )
        MainNavTab.Discover -> DockSearchInputState(
            query = discoverUiState.searchQuery,
            placeholder = stringResource(R.string.discover_search_placeholder),
            isEnabled = discoverUiState.capabilities?.supportsSearch != false,
            onOpen = {
                if (discoverUiState.capabilities?.supportsSearch == true) {
                    discoverViewModel.enterSearchMode()
                    autoFocusSearchOnOpen = true
                    isSearchActive = true
                }
            },
            onClose = onSearchClose,
            onQueryChange = discoverViewModel::updateSearchQuery,
            onSubmit = discoverViewModel::submitSearch,
        )
        MainNavTab.Settings -> DockSearchInputState(
            query = settingsSearchQuery,
            placeholder = stringResource(R.string.settings_search_placeholder),
            onOpen = {
                autoFocusSearchOnOpen = true
                isSearchActive = true
            },
            onClose = onSearchClose,
            onQueryChange = { settingsSearchQuery = it },
            onSubmit = {},
        )
    }

    val dockSearchTrailingContent: @Composable RowScope.() -> Unit = {
        when (selectedTab) {
            MainNavTab.Bookshelf -> BookshelfSearchTrailingContent(
                isActive = isSearchActive,
                searchBarState = searchBarState,
            )
            MainNavTab.History -> HistorySearchTrailingContent(
                isActive = isSearchActive,
                locatorState = historyLocatorState,
                onStepMatch = { delta ->
                    focusManager.clearFocus()
                    historyViewModel.stepLocatorMatch(delta)
                },
            )
            MainNavTab.Discover -> DiscoverSearchTrailingContent(
                isActive = isSearchActive,
                discoverState = discoverUiState,
                onClearQuery = { discoverViewModel.updateSearchQuery("") },
                onSubmitSearch = {
                    focusManager.clearFocus()
                    discoverViewModel.submitSearch()
                },
            )
            MainNavTab.Settings -> SettingsSearchTrailingContent(
                isActive = isSearchActive,
                query = settingsSearchQuery,
                hasGroupFilter = settingsSearchGroup != null,
                matchedCount = settingsSearchMatchCount,
                onClearQuery = { settingsSearchQuery = "" },
            )
        }
    }

    val dockSearchAccessoryContent: @Composable RowScope.() -> Unit = {
        when (selectedTab) {
            MainNavTab.Bookshelf -> BookshelfSearchAccessoryContent(
                searchBarState = searchBarState,
                callbacks = bookshelfSearchCallbacks,
            )
            MainNavTab.History -> HistorySearchAccessoryContent(
                locatorState = historyLocatorState,
                onSelectTimeOfDay = historyViewModel::setLocatorTimeOfDay,
                onSelectMilestone = historyViewModel::setLocatorMilestone,
                onSelectMinDuration = historyViewModel::setLocatorMinDuration,
                onOpenCalendar = {
                    focusManager.clearFocus()
                    historyViewModel.requestOpenCalendar()
                },
                onClearLocator = historyViewModel::clearLocator,
            )
            MainNavTab.Discover -> DiscoverSearchAccessoryContent(
                discoverState = discoverUiState,
                onSelectSort = discoverViewModel::updateSelectFilter,
                onOpenFilterSheet = { fieldKey ->
                    focusManager.clearFocus()
                    discoverViewModel.openFilterSheet(fieldKey)
                },
                onRemoveFilterChip = discoverViewModel::removeActiveFilterChip,
                onResetFilters = discoverViewModel::resetActiveFilters,
            )
            MainNavTab.Settings -> SettingsSearchAccessoryContent(
                selectedGroup = settingsSearchGroup,
                onSelectGroup = { settingsSearchGroup = it },
            )
        }
    }
    val onOpenBook = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long, chapter: Int?, cover: Boolean ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            onAction(MainNavAction.OpenBook(bookId, chapter, cover))
        }
    }
    val onOpenBookshelfBook = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long, chapter: Int?, cover: Boolean ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            val categoryKey = bookshelfViewModel.uiState.value.selectedCategory.key
            onAction(MainNavAction.OpenBook(bookId, chapter, cover, categoryKey = categoryKey))
        }
    }
    val onOpenBookDetail = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            onAction(MainNavAction.OpenBookDetail(bookId))
        }
    }
    val onOpenBookshelfBookDetail = remember(onAction, focusManager, bookshelfViewModel) {
        { bookId: Long ->
            prepareBookNavigation(isSearchActive, currentSearchQuery, bookshelfViewModel, focusManager)
            val categoryKey = bookshelfViewModel.uiState.value.selectedCategory.key
            onAction(MainNavAction.OpenBookDetail(bookId, categoryKey = categoryKey))
        }
    }
    val onNavigateToImport = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenImport)
        }
    }
    val onNavigateToCategoryManagement = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenCategoryManagement)
        }
    }
    val onOpenStats = remember(onAction) {
        { onAction(MainNavAction.OpenReadingStats) }
    }
    val onNavigateToSettingsCategory = remember(onAction) {
        { category: SettingsCategory -> onAction(MainNavAction.OpenSettingsCategory(category)) }
    }
    val onAccountClick = remember(onAction) {
        { onAction(MainNavAction.OpenAccounts) }
    }
    val onOpenRoute = remember(onAction) {
        { route: RegularRoute -> onAction(MainNavAction.OpenRoute(route)) }
    }
    var isBookshelfSelectionMode by remember { mutableStateOf(false) }
    var isBookshelfImmersiveChrome by remember { mutableStateOf(false) }
    var isDiscoverSelectionMode by remember { mutableStateOf(false) }
    val onBookshelfSelectionModeChange: (Boolean) -> Unit = remember {
        { inSelection -> isBookshelfSelectionMode = inSelection }
    }
    val onBookshelfImmersiveChromeChange: (Boolean) -> Unit = remember {
        { hidden -> isBookshelfImmersiveChrome = hidden }
    }
    val onDiscoverSelectionModeChange: (Boolean) -> Unit = remember {
        { inSelection -> isDiscoverSelectionMode = inSelection }
    }
    val isDockHiddenBySelection = (selectedTab == MainNavTab.Bookshelf && (isBookshelfSelectionMode || isBookshelfImmersiveChrome)) ||
        (selectedTab == MainNavTab.Discover && isDiscoverSelectionMode)

    MainScreenContent(
        selectedTab = selectedTab,
        visibleTabs = visibleTabs,
        isSearchActive = isSearchActive,
        autoFocusSearchOnOpen = autoFocusSearchOnOpen,
        searchState = dockSearchState,
        searchTrailingContent = dockSearchTrailingContent,
        searchAccessoryContent = dockSearchAccessoryContent,
        onTabSelected = onTabSelected,
        onTabPrewarm = onTabPrewarm,
        isDockHiddenBySelection = isDockHiddenBySelection,
        modifier = Modifier.onSizeChanged { containerSize = it },
        mainScreenAlphaProvider = mainScreenAlphaProvider,
        navBarHideProgressProvider = navBarHideProgressProvider,
    ) {
        MainNavTab.entries.forEach { tab ->
            if (tab in mountedTabs) {
                key(tab.name) {
                    val isVisibleProvider: () -> Boolean = remember(tab, peerTabController) {
                        {
                            when {
                                peerTabController.isAnimating ->
                                    tab == peerTabController.animatingFromTab || tab == peerTabController.animatingToTab
                                else -> tab == selectedTabState.value
                            }
                        }
                    }
                    val isInteractiveProvider: () -> Boolean = remember(tab, peerTabController) {
                        {
                            tab == selectedTabState.value &&
                                !(peerTabController.isAnimating && tab == peerTabController.animatingFromTab)
                        }
                    }
                    val transformProvider: () -> PageLayerTransform = remember(tab, peerTabController) {
                        {
                            when {
                                peerTabController.isAnimating -> peerTabController.transformFor(tab)
                                else -> PageLayerTransform.Identity
                            }
                        }
                    }
                    val tabZIndex = when {
                        peerTabController.isAnimating -> if (tab == peerTabController.animatingToTab) 1f else 0f
                        else -> 0f
                    }
                    val isTabAmbientActive by remember(tab, selectedTab, currentIsTopActiveProvider) {
                        derivedStateOf {
                            selectedTab == tab && currentIsTopActiveProvider()
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(tabZIndex)
                            .stagePageLayer(
                                transformProvider = transformProvider,
                                pointerKey = tab.name,
                                isInteractiveProvider = isInteractiveProvider,
                                isVisibleProvider = isVisibleProvider,
                            )
                    ) {
                        CompositionLocalProvider(
                            LocalCoverAnchorVisibleProvider provides isVisibleProvider,
                            LocalMainSearchBar provides LocalMainSearchBar.current.takeIf { tab == selectedTab },
                            LocalMainSearchAction provides LocalMainSearchAction.current.takeIf { tab == selectedTab },
                        ) {
                            NavigationBackScope(enabled = tab == selectedTab) {
                                tabSaveableStateHolder.SaveableStateProvider(tab.name) {
                                    when (tab) {
                                        MainNavTab.Bookshelf -> BookshelfScreen(
                                            viewModel = bookshelfViewModel,
                                            onOpenBook = onOpenBookshelfBook,
                                            onOpenBookDetail = onOpenBookshelfBookDetail,
                                            onNavigateToImport = onNavigateToImport,
                                            onNavigateToCategoryManagement = onNavigateToCategoryManagement,
                                            onOpenTransfers = onOpenTransfers,
                                            onOpenAccounts = onAccountClick,
                                            darkMode = currentDarkMode,
                                            onToggleTheme = onToggleTheme,
                                            transferAction = bookshelfTransferAction,
                                            onInitialRevealComplete = onBookshelfInitialRevealComplete,
                                            onSelectionModeChange = onBookshelfSelectionModeChange,
                                            onImmersiveChromeChange = onBookshelfImmersiveChromeChange,
                                            isAmbientActive = isTabAmbientActive,
                                            scrollToTopController = scrollToTopControllers.getValue(MainNavTab.Bookshelf),
                                        )
                                        MainNavTab.History -> HistoryScreen(
                                            viewModel = historyViewModel,
                                            onOpenBook = onOpenBook,
                                            onOpenBookDetail = onOpenBookDetail,
                                            onOpenStats = onOpenStats,
                                            actions = themeToggleAction,
                                            isAmbientActive = isTabAmbientActive,
                                            scrollToTopController = scrollToTopControllers.getValue(MainNavTab.History),
                                        )
                                        MainNavTab.Discover -> DiscoverScreen(
                                            viewModel = discoverViewModel,
                                            onOpenWorkDetail = { extId, workId, title ->
                                                onOpenRoute(DiscoverWorkDetailRoute(extId, workId, title))
                                            },
                                            onOpenOnlineChapter = { extId, workId, chapterId ->
                                                onAction(MainNavAction.OpenOnlineBook(extId, workId, chapterId))
                                            },
                                            onOpenAuthor = { extId, authorId ->
                                                onOpenRoute(DiscoverAuthorRoute(extId, authorId))
                                            },
                                            onOpenExtensionLogin = { extId ->
                                                onOpenRoute(ExtensionLoginRoute(extId))
                                            },
                                            onOpenExtensionDetail = { extId ->
                                                onOpenRoute(ExtensionDetailRoute(extId))
                                            },
                                            onOpenExtensionManagement = {
                                                onOpenRoute(ExtensionManagementRoute)
                                            },
                                            onOpenTransfers = onOpenTransfers,
                                            onSelectionModeChange = onDiscoverSelectionModeChange,
                                            actions = themeToggleAction,
                                            scrollToTopController = scrollToTopControllers.getValue(MainNavTab.Discover),
                                        )
                                        MainNavTab.Settings -> SettingsTabHost(
                                            onNavigateToCategory = onNavigateToSettingsCategory,
                                            onAccountClick = onAccountClick,
                                            onOpenRoute = onOpenRoute,
                                            searchQuery = settingsSearchQuery,
                                            searchGroup = settingsSearchGroup,
                                            isSearchActive = isSearchActive && selectedTab == MainNavTab.Settings,
                                            onSearchMatchCountChange = { settingsSearchMatchCount = it },
                                            onSearchResultNavigate = { focusManager.clearFocus() },
                                            actions = settingsTopBarActions,
                                            scrollToTopController = scrollToTopControllers.getValue(MainNavTab.Settings),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 应用主界面内容布局外壳：组织主内容视图与底部导航条，并向上传递交互意图。
 */
@Composable
fun MainScreenContent(
    selectedTab: MainNavTab,
    isSearchActive: Boolean,
    searchState: DockSearchInputState,
    onTabSelected: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
    visibleTabs: List<MainNavTab> = MainNavTab.entries,
    searchTrailingContent: (@Composable RowScope.() -> Unit)? = null,
    searchAccessoryContent: (@Composable RowScope.() -> Unit)? = null,
    onTabPrewarm: (MainNavTab) -> Unit = {},
    autoFocusSearchOnOpen: Boolean = true,
    isDockHiddenBySelection: Boolean = false,
    mainScreenAlphaProvider: () -> Float = { 1f },
    navBarHideProgressProvider: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    val selectionHideProgressState = animateFloatAsState(
        targetValue = if (isDockHiddenBySelection) 1f else 0f,
        animationSpec = if (isDockHiddenBySelection) {
            MotionTokens.SnappyNoBounceFloat
        } else {
            MotionTokens.SmoothPlacementFloat
        },
        label = "main_dock_selection_hide",
    )
    val isScrollAutoHideLocked = isSearchActive || isDockHiddenBySelection
    val dockAutoHideState = rememberAperireDockAutoHideState()
    LaunchedEffect(selectedTab) {
        dockAutoHideState.show()
    }
    SideEffect {
        dockAutoHideState.setLockedVisible(isScrollAutoHideLocked)
    }
    val isDockHiddenByScroll = !isScrollAutoHideLocked && dockAutoHideState.isHidden
    val scrollHideProgressState = animateFloatAsState(
        targetValue = if (isDockHiddenByScroll) 1f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "main_dock_scroll_hide",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(dockAutoHideState.nestedScrollConnection)
            .graphicsLayer {
                alpha = mainScreenAlphaProvider().coerceIn(0f, 1f)
            }
            .background(MaterialTheme.colorScheme.canvasContainer),
    ) {
        val searchAction: (@Composable () -> Unit)? = if (isDockHiddenBySelection || isSearchActive) null else {
            { MainSearchButton(searchState) }
        }
        val searchBar: (@Composable () -> Unit)? = if (!isSearchActive || isDockHiddenBySelection) null else {
            {
                MainSearchBar(
                    searchState = searchState,
                    autoFocusOnOpen = autoFocusSearchOnOpen,
                    trailingContent = searchTrailingContent,
                    accessoryContent = searchAccessoryContent,
                )
            }
        }
        CompositionLocalProvider(
            LocalMainSearchAction provides searchAction,
            LocalMainSearchBar provides searchBar,
        ) { content() }

        val navBarModifier = Modifier
            .align(Alignment.BottomCenter)
            .zIndex(10f)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    if (
                        selectionHideProgressState.value < DOCK_HIDE_UNPLACE_THRESHOLD &&
                        scrollHideProgressState.value < DOCK_HIDE_UNPLACE_THRESHOLD
                    ) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer {
                val navHide = navBarHideProgressProvider().coerceIn(0f, 1f)
                val selectionHide = selectionHideProgressState.value.coerceIn(0f, 1f)
                val scrollHide = scrollHideProgressState.value.coerceIn(0f, 1f)
                alpha = (1f - navHide) * (1f - selectionHide) * (1f - scrollHide)
                val scale = lerp(1f, DOCK_SELECTION_HIDE_SCALE, selectionHide)
                scaleX = scale
                scaleY = scale
                translationY = (size.height / DOCK_HIDE_SLIDE_DIVISOR) * maxOf(navHide, scrollHide) +
                    DOCK_SELECTION_HIDE_SLIDE.toPx() * selectionHide
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .then(
                if (isDockHiddenBySelection || isDockHiddenByScroll) {
                    Modifier.clearAndSetSemantics {}
                } else {
                    Modifier
                }
            )

        if (!isSearchActive) {
            MainNavigationBar(
                selectedTab = selectedTab,
                visibleTabs = visibleTabs,
                onTabSelected = onTabSelected,
                onTabPrewarm = onTabPrewarm,
                modifier = navBarModifier,
            )
        }
    }
}

@Composable
private fun SettingsTabHost(
    onNavigateToCategory: (SettingsCategory) -> Unit,
    onAccountClick: () -> Unit,
    onOpenRoute: (RegularRoute) -> Unit,
    searchQuery: String,
    searchGroup: SettingsSearchGroup?,
    isSearchActive: Boolean,
    onSearchMatchCountChange: (Int) -> Unit,
    onSearchResultNavigate: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    scrollToTopController: AperireDockScrollToTopController,
) {
    val appContext = LocalContext.current.applicationContext
    val googleProfile by remember(appContext) {
        AppDataRegistry.googleAccountStore(appContext).profileFlow
    }.collectAsStateWithLifecycle(initialValue = GoogleAccountProfile())
    val oneDriveProfile by remember(appContext) {
        AppDataRegistry.oneDriveAccountStore(appContext).profileFlow
    }.collectAsStateWithLifecycle(initialValue = OneDriveAccountProfile())
    val webDavConfig by remember(appContext) {
        AppDataRegistry.webDavConfigStore(appContext).configFlow
    }.collectAsStateWithLifecycle(initialValue = WebDavConfig())
    val s3Config by remember(appContext) {
        AppDataRegistry.s3ConfigStore(appContext).configFlow
    }.collectAsStateWithLifecycle(initialValue = S3Config())
    val userAvatar by remember(appContext) {
        AppDataRegistry.userAvatarRepository(appContext).avatarFlow
    }.collectAsStateWithLifecycle(initialValue = UserAvatar.DEFAULT)

    SettingsScreen(
        googleProfile = googleProfile,
        oneDriveProfile = oneDriveProfile,
        webDavConfig = webDavConfig,
        s3Config = s3Config,
        userAvatar = userAvatar,
        onNavigateToCategory = onNavigateToCategory,
        onAccountClick = onAccountClick,
        onOpenRoute = onOpenRoute,
        searchQuery = searchQuery,
        searchGroup = searchGroup,
        isSearchActive = isSearchActive,
        onSearchMatchCountChange = onSearchMatchCountChange,
        onSearchResultNavigate = onSearchResultNavigate,
        actions = actions,
        scrollToTopController = scrollToTopController,
    )
}

@Composable
private fun MainTopBarActions(
    darkMode: DarkModePreference,
    onOpenTransfers: () -> Unit,
    onToggleTheme: (Offset) -> Unit,
    cloudActionAlwaysVisible: Boolean,
) {
    TransferTopBarAction(
        onClick = onOpenTransfers,
        alwaysVisible = cloudActionAlwaysVisible,
    )
    ThemeModeIconButton(
        darkMode = darkMode,
        onToggle = onToggleTheme,
    )
}

@Composable
internal fun ThemeModeIconButton(
    darkMode: DarkModePreference,
    onToggle: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var buttonCenterInRoot by remember { mutableStateOf(Offset.Unspecified) }
    val tooltipText = stringResource(
        R.string.appearance_theme_mode_toggle,
        stringResource(darkMode.labelRes),
    )

    AperireToggleIconButton(
        icon = darkMode.icon,
        contentDescription = tooltipText,
        onClick = { onToggle(buttonCenterInRoot) },
        modifier = modifier.onGloballyPositioned { coordinates ->
            buttonCenterInRoot = coordinates.boundsInRoot().center
        },
        tooltip = tooltipText,
    )
}

private fun prepareBookNavigation(
    isSearchActive: Boolean,
    query: String,
    bookshelfViewModel: BookshelfViewModel,
    focusManager: FocusManager,
) {
    if (isSearchActive && query.isNotBlank()) {
        bookshelfViewModel.recordSearchHistory(query)
    }
    focusManager.clearFocus()
}

// endregion

// region 3. Peer Tab Transition Controller

@Composable
internal fun rememberPeerTabTransitionController(): PeerTabTransitionController {
    val scope = rememberCoroutineScope()
    return remember(scope) { PeerTabTransitionController(scope) }
}

/**
 * 主界面同级 Tab（书架、历史、设置）非对称水平共享轴微视差切换控制器。
 * 在 Draw 阶段（graphicsLayer）执行位移与透明度过渡，避免 Recomposition 掉帧，
 * 并在新的 Tab 切换或预测返回触发时支持即时收敛与状态重置。
 */
@Stable
internal class PeerTabTransitionController(
    private val scope: CoroutineScope,
) {
    var animatingFromTab: MainNavTab? by mutableStateOf(null)
        private set
    var animatingToTab: MainNavTab? by mutableStateOf(null)
        private set

    var fromTransform by mutableStateOf(PageLayerTransform.Identity)
        private set
    var toTransform by mutableStateOf(PageLayerTransform.Identity)
        private set

    val isAnimating: Boolean
        get() = animatingFromTab != null && animatingToTab != null

    private var animationJob: Job? = null

    fun transformFor(tab: MainNavTab): PageLayerTransform = when (tab) {
        animatingToTab -> toTransform
        animatingFromTab -> fromTransform
        else -> PageLayerTransform.Identity
    }

    fun completeNow() {
        val job = animationJob
        animationJob = null
        job?.cancel()
        animatingFromTab = null
        animatingToTab = null
        fromTransform = PageLayerTransform.Identity
        toTransform = PageLayerTransform.Identity
    }

    fun startTransition(
        fromTab: MainNavTab,
        toTab: MainNavTab,
        containerWidthPx: Float,
        isRtl: Boolean = false,
    ) {
        completeNow()
        val isForward = toTab.ordinal > fromTab.ordinal
        val sign = if (isRtl) (if (isForward) -1f else 1f) else (if (isForward) 1f else -1f)
        val enterShift = containerWidthPx * PEER_ENTER_SHIFT_RATIO * sign
        val exitShift = -containerWidthPx * PEER_EXIT_SHIFT_RATIO * sign

        animatingFromTab = fromTab
        animatingToTab = toTab

        fromTransform = PageLayerTransform(translationX = 0f, alpha = 1f)
        toTransform = PageLayerTransform(translationX = enterShift, alpha = 0f)

        animationJob = scope.launch {
            try {
                runStageSlideAnimation(
                    easing = LinearEasing,
                    durationMillis = PEER_TAB_DURATION_MS,
                ) { rawFraction ->
                    val slideFraction = MotionTokens.M3EmphasizedEasing.transform(rawFraction)
                    val enterAlpha = MotionTokens.M3DecelerateEasing.transform(rawFraction)
                    val exitFraction = (rawFraction * (PEER_TAB_DURATION_MS.toFloat() / PEER_EXIT_DURATION_MS)).coerceIn(0f, 1f)
                    val exitAlpha = (1f - MotionTokens.M3AccelerateEasing.transform(exitFraction)).coerceIn(0f, 1f)

                    fromTransform = PageLayerTransform(
                        translationX = exitShift * slideFraction,
                        alpha = exitAlpha,
                    )
                    toTransform = PageLayerTransform(
                        translationX = enterShift * (1f - slideFraction),
                        alpha = enterAlpha,
                    )
                }
                if (animationJob == coroutineContext[Job]) {
                    animatingFromTab = null
                    animatingToTab = null
                    fromTransform = PageLayerTransform.Identity
                    toTransform = PageLayerTransform.Identity
                    animationJob = null
                }
            } catch (_: CancellationException) {
                // 协程被取消时由外部触发者管理状态，防止旧任务清理新任务状态
            }
        }
    }
}

// endregion

// region 4. Main navigation and top search

@Composable
private fun MainNavigationBar(
    selectedTab: MainNavTab,
    visibleTabs: List<MainNavTab>,
    modifier: Modifier = Modifier,
    onTabSelected: (MainNavTab) -> Unit,
    onTabPrewarm: (MainNavTab) -> Unit,
) {
    val haptics = AperireHaptics.current
    NavigationBar(modifier = modifier) {
        visibleTabs.forEach { tab ->
            key(tab) {
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                LaunchedEffect(pressed) { if (pressed) onTabPrewarm(tab) }
                NavigationBarItem(
                    selected = tab == selectedTab,
                    onClick = {
                        haptics.click()
                        onTabSelected(tab)
                    },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(stringResource(tab.titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    interactionSource = source,
                )
            }
        }
    }
}

@Composable
private fun MainSearchButton(searchState: DockSearchInputState, modifier: Modifier = Modifier) {
    val haptics = AperireHaptics.current
    IconButton(
        enabled = searchState.isEnabled,
        modifier = modifier,
        onClick = {
            haptics.click()
            searchState.onOpen()
        },
    ) {
        Icon(AperireIcons.Search, contentDescription = stringResource(R.string.nav_search))
    }
}

@Composable
private fun MainSearchBar(
    searchState: DockSearchInputState,
    autoFocusOnOpen: Boolean,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable RowScope.() -> Unit)?,
    accessoryContent: (@Composable RowScope.() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val query = searchState.query
    LaunchedEffect(autoFocusOnOpen) {
        if (autoFocusOnOpen) focusRequester.requestFocus()
    }
    Column(
        modifier = modifier.fillMaxWidth().background(colors.canvasContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp, vertical = 4.dp)
                .background(colors.surfaceContainerHigh, CircleShape).padding(end = DOCK_SEARCH_TRAILING_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_INPUT_SPACING),
        ) {
            IconButton(onClick = searchState.onClose, modifier = Modifier.size(48.dp)) {
                Icon(AperireIcons.ArrowBack, contentDescription = stringResource(R.string.search_close))
            }
            BasicTextField(
                value = query,
                onValueChange = searchState.onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        searchState.onSubmit()
                        focusManager.clearFocus()
                    },
                ),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = searchState.placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
            trailingContent?.invoke(this)
        }
        if (accessoryContent != null) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = AperireDockMetrics.HorizontalMargin, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_STRIP_ITEM_SPACING),
                    content = accessoryContent,
                )
            }
        }
    }
}

// endregion
