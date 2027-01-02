@file:Suppress("ViewModelForwarding")

package com.dollchestra.aperire.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.dollchestra.aperire.ui.designsystem.kit.AperireTabPager
import com.dollchestra.aperire.ui.designsystem.kit.rememberSyncedTextFieldState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.DiscoverTabVisibility
import com.dollchestra.aperire.domain.system.GoogleAccountProfile
import com.dollchestra.aperire.domain.system.OneDriveAccountProfile
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.domain.system.S3Config
import com.dollchestra.aperire.domain.system.WebDavConfig
import com.dollchestra.aperire.ui.components.TransferTopBarAction
import com.dollchestra.aperire.ui.components.placeholderRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.LocalMainSearchBar
import com.dollchestra.aperire.ui.designsystem.kit.LocalMainSearchAction
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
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
import com.dollchestra.aperire.ui.navigation.stagePageLayer
import com.dollchestra.aperire.ui.settings.SettingsCategory
import com.dollchestra.aperire.ui.settings.SettingsScreen
import com.dollchestra.aperire.ui.settings.SettingsSearchGroup
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val DOCK_HIDE_SLIDE_DIVISOR = 3f
private const val DOCK_SELECTION_HIDE_SCALE = 0.92f
private const val DOCK_HIDE_UNPLACE_THRESHOLD = 0.99f
private val DOCK_SEARCH_INPUT_SPACING = 6.dp
private val DOCK_SEARCH_LEADING_PADDING = 4.dp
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
    val selectedIcon: ImageVector,
) {
    Bookshelf(R.string.nav_bookshelf, AperireIcons.MenuBook, AperireIcons.MenuBookFilled),
    History(R.string.nav_history, AperireIcons.History, AperireIcons.ScheduleFilled),
    Discover(R.string.nav_discover, AperireIcons.Explore, AperireIcons.ExploreFilled),
    Settings(R.string.nav_settings, AperireIcons.Settings, AperireIcons.SettingsFilled),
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
    val bookCount by remember(bookshelfViewModel) {
        bookshelfViewModel.uiState.map { it.totalBookCount }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = bookshelfViewModel.uiState.value.totalBookCount)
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
        historyViewModel.warmupTimeline()
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val currentIsTopActiveProvider by rememberUpdatedState(isTopActiveProvider)
    val backPolicy = MainBackNavigationPolicy(
        selectedTab = selectedTab,
        isSearchOpen = isSearchActive,
    )
    val onSearchClose: () -> Unit = remember(
        bookshelfViewModel,
        historyViewModel,
        discoverViewModel,
        focusManager,
        keyboardController,
    ) {
        {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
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
            selectedTab = MainNavTab.Bookshelf
        },
    )

    val tabSaveableStateHolder = rememberSaveableStateHolder()

    val onOpenTransfers: () -> Unit = remember(onAction, focusManager) {
        {
            focusManager.clearFocus()
            onAction(MainNavAction.OpenTransfers)
        }
    }
    val transferAction: @Composable RowScope.() -> Unit = remember(onOpenTransfers) {
        {
            TransferTopBarAction(
                onClick = onOpenTransfers,
                alwaysVisible = false,
            )
        }
    }
    val settingsTopBarActions: @Composable RowScope.() -> Unit = remember(onOpenTransfers) {
        { TransferTopBarAction(onClick = onOpenTransfers, alwaysVisible = true) }
    }

    val onTabPrewarm: (MainNavTab) -> Unit = remember(historyViewModel, discoverViewModel, context) {
        { tab ->
            when (tab) {
                MainNavTab.History -> historyViewModel.warmupTimeline()
                MainNavTab.Discover -> discoverViewModel.ensureLoaded()
                MainNavTab.Settings -> AppWarmupCoordinator.warmupSettingsHub(context)
                MainNavTab.Bookshelf -> Unit
            }
        }
    }
    val onTabSelected = remember(onSearchClose, scrollToTopControllers) {
        { targetTab: MainNavTab ->
            if (isSearchActive) {
                onSearchClose()
            }
            if (selectedTab != targetTab) {
                selectedTab = targetTab
            } else {
                scrollToTopControllers.getValue(targetTab).scrollToTop()
            }
        }
    }
    LaunchedEffect(bookshelfViewModel) {
        bookshelfViewModel.searchLaunchRequests.collect { request ->
            if (isSearchActive && currentSelectedTab != MainNavTab.Bookshelf) {
                onSearchClose()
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
            if (isSearchActive && currentSelectedTab != MainNavTab.Discover) {
                onSearchClose()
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
        bookCount = bookCount,
        visibleTabs = visibleTabs,
        isSearchActive = isSearchActive,
        autoFocusSearchOnOpen = autoFocusSearchOnOpen,
        searchState = dockSearchState,
        searchTrailingContent = dockSearchTrailingContent,
        searchAccessoryContent = dockSearchAccessoryContent,
        onTabSelected = onTabSelected,
        onTabPrewarm = onTabPrewarm,
        isDockHiddenBySelection = isDockHiddenBySelection,
        mainScreenAlphaProvider = mainScreenAlphaProvider,
        navBarHideProgressProvider = navBarHideProgressProvider,
    ) {
        MainTabPages(
            selectedTab = selectedTab,
            visibleTabs = visibleTabs,
            prewarmAdjacentPages = isSplashCleared && isBookshelfInitialRevealDone,
        ) { tab ->
            val isVisibleProvider: () -> Boolean = remember(tab) { { tab == selectedTabState.value } }
            val isTabAmbientActive by remember(tab, selectedTab, currentIsTopActiveProvider) {
                derivedStateOf {
                    selectedTab == tab && currentIsTopActiveProvider()
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .stagePageLayer(
                        transformProvider = { PageLayerTransform.Identity },
                        pointerKey = tab.name,
                        isInteractiveProvider = isVisibleProvider,
                        isVisibleProvider = { true },
                    )
            ) {
                val parentAnchorVisible = LocalCoverAnchorVisibleProvider.current
                val tabAnchorVisibleProvider = remember(parentAnchorVisible, isVisibleProvider) {
                    { parentAnchorVisible() && isVisibleProvider() }
                }
                CompositionLocalProvider(
                    LocalCoverAnchorVisibleProvider provides tabAnchorVisibleProvider,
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
                                    transferAction = transferAction,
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
                                    actions = transferAction,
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
                                    actions = transferAction,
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
    bookCount: Int = 0,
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

    Box(
        modifier = modifier
            .fillMaxSize()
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
                    modifier = if (selectedTab == MainNavTab.History) {
                        Modifier
                    } else {
                        Modifier.background(MaterialTheme.colorScheme.canvasContainer)
                    },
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
                    if (selectionHideProgressState.value < DOCK_HIDE_UNPLACE_THRESHOLD) {
                        placeable.place(0, 0)
                    }
                }
            }
            .graphicsLayer {
                val navHide = navBarHideProgressProvider().coerceIn(0f, 1f)
                val selectionHide = selectionHideProgressState.value.coerceIn(0f, 1f)
                alpha = (1f - navHide) * (1f - selectionHide)
                val scale = lerp(1f, DOCK_SELECTION_HIDE_SCALE, selectionHide)
                scaleX = scale
                scaleY = scale
                translationY = (size.height / DOCK_HIDE_SLIDE_DIVISOR) * navHide +
                    DOCK_SELECTION_HIDE_SLIDE.toPx() * selectionHide
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .then(
                if (isDockHiddenBySelection) {
                    Modifier.clearAndSetSemantics {}
                } else {
                    Modifier
                }
            )

        AnimatedVisibility(
            visible = !isSearchActive,
            modifier = navBarModifier,
            enter = slideInVertically(MotionTokens.ExpressiveCollapseIntOffset) { it },
            exit = slideOutVertically(MotionTokens.ExpressiveCollapseIntOffset) { it },
            label = "main_navigation_search_slide",
        ) {
            MainNavigationBar(
                bookCount = bookCount,
                selectedTab = selectedTab,
                visibleTabs = visibleTabs,
                onTabSelected = { if (!isSearchActive) onTabSelected(it) },
                onTabPrewarm = { if (!isSearchActive) onTabPrewarm(it) },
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

// region 3. Peer tab motion

@Composable
internal fun MainTabPages(
    selectedTab: MainNavTab,
    modifier: Modifier = Modifier,
    visibleTabs: List<MainNavTab> = MainNavTab.entries,
    prewarmAdjacentPages: Boolean = false,
    content: @Composable (MainNavTab) -> Unit,
) {
    AperireTabPager(
        selectedTab = selectedTab,
        tabs = visibleTabs,
        beyondViewportPageCount = if (prewarmAdjacentPages) 1 else 0,
        modifier = modifier,
    ) { tab ->
        Box(Modifier.fillMaxSize().clipToBounds()) {
            content(tab)
        }
    }
}

// endregion

// region 4. Main navigation and top search

@Composable
private fun MainNavigationBar(
    bookCount: Int,
    selectedTab: MainNavTab,
    visibleTabs: List<MainNavTab>,
    onTabSelected: (MainNavTab) -> Unit,
    onTabPrewarm: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val currentOnTabPrewarm by rememberUpdatedState(onTabPrewarm)
    NavigationBar(modifier = modifier) {
        visibleTabs.forEach { tab ->
            key(tab) {
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                LaunchedEffect(pressed) { if (pressed) currentOnTabPrewarm(tab) }
                NavigationBarItem(
                    selected = tab == selectedTab,
                    onClick = {
                        haptics.click()
                        onTabSelected(tab)
                    },
                    icon = {
                        val icon = if (tab == selectedTab) tab.selectedIcon else tab.icon
                        if (tab == MainNavTab.Bookshelf && bookCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ) { Text(bookCount.toString(), maxLines = 1) }
                                },
                            ) { Icon(icon, contentDescription = null) }
                        } else {
                            Icon(icon, contentDescription = null)
                        }
                    },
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
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    accessoryContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val textFieldState = rememberSyncedTextFieldState(
        value = searchState.query,
        onValueChange = searchState.onQueryChange,
    )
    val latestOnSubmit by rememberUpdatedState(searchState.onSubmit)
    LaunchedEffect(autoFocusOnOpen) {
        if (autoFocusOnOpen) focusRequester.requestFocus()
    }
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .background(colors.surfaceContainerHigh, CircleShape)
                .padding(start = DOCK_SEARCH_LEADING_PADDING, end = DOCK_SEARCH_TRAILING_PADDING),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_INPUT_SPACING),
        ) {
            IconButton(
                onClick = {
                    keyboardController?.hide()
                    focusManager.clearFocus(force = true)
                    searchState.onClose()
                },
            ) {
                Icon(AperireIcons.ArrowBack, contentDescription = stringResource(R.string.search_close))
            }
            BasicTextField(
                state = textFieldState,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = {
                    latestOnSubmit()
                    focusManager.clearFocus()
                },
                decorator = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (textFieldState.text.isEmpty()) {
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
