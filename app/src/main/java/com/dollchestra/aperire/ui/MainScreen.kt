@file:Suppress("ViewModelForwarding")

package com.dollchestra.aperire.ui

import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.roundToInt
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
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
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedBookshelfIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedDiscoverIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedHistoryIcon
import com.dollchestra.aperire.ui.designsystem.icons.AnimatedSettingsIcon
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockTabItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireDockAutoHideState
import com.dollchestra.aperire.ui.designsystem.kit.rememberPressStateIndication
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.runWithReveal
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.discover.DiscoverScreen
import com.dollchestra.aperire.ui.discover.DiscoverUiState
import com.dollchestra.aperire.ui.discover.DiscoverViewModel
import com.dollchestra.aperire.ui.library.BookshelfScreen
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.history.HistoryLocatorState
import com.dollchestra.aperire.ui.history.HistoryScreen
import com.dollchestra.aperire.ui.history.HistoryViewModel
import com.dollchestra.aperire.ui.navigation.AospStageTransitionController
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
import com.dollchestra.aperire.ui.navigation.PredictiveBackSessionHandler
import com.dollchestra.aperire.ui.navigation.RegularRoute
import com.dollchestra.aperire.ui.navigation.StageScrim
import com.dollchestra.aperire.ui.navigation.rememberAospStageTransitionController
import com.dollchestra.aperire.ui.navigation.runStageSlideAnimation
import com.dollchestra.aperire.ui.navigation.stagePageLayer
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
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
private const val DOCK_SEARCH_LEADING_PRESS_SCALE = 0.86f
private const val DOCK_SEARCH_DISABLED_ALPHA = 0.38f
private const val DOCK_TABS_FADE_OUT_END = 0.45f
private const val DOCK_TABS_EXIT_SCALE = 0.88f
private const val DOCK_TABS_PIVOT_X = 0.25f
private const val DOCK_TABS_SETTLE_EPSILON = 0.001f
private const val DOCK_SEARCH_EXPANSION_STIFFNESS = 520f
private const val DOCK_SEARCH_EXPANSION_VISIBILITY_THRESHOLD = 0.0005f
private const val DOCK_SEARCH_ICON_FADE_OUT_END = 0.52f
private const val DOCK_SEARCH_BACK_FADE_IN_START = 0.34f
private const val DOCK_SEARCH_BACK_INITIAL_SCALE = 0.78f
private const val DOCK_SEARCH_BACK_INITIAL_ROTATION = -24f
private const val DOCK_SEARCH_INPUT_FADE_IN_START = 0.25f
private const val DOCK_SEARCH_BACK_DAMPING = 0.42f
private const val DOCK_SEARCH_ACCESSORY_FADE_IN_START = 0.18f
private const val DOCK_ACCESSORY_VISIBILITY_THRESHOLD = 0.001f
private const val DOCK_SEARCH_BORDER_VISIBILITY_THRESHOLD = 0.01f
private const val DOCK_SEARCH_BORDER_IDLE_ALPHA = 0.48f
private const val DOCK_SEARCH_BORDER_FOCUSED_ALPHA = 0.42f
private const val SLOT_DOCK_TABS = 0
private const val SLOT_DOCK_SEARCH = 1
private const val SLOT_DOCK_ACCESSORY = 2
private const val SLOT_SEARCH_LEADING = 0
private const val SLOT_SEARCH_INPUT = 1
private val DOCK_ITEM_GAP = 10.dp
private val DOCK_TABS_ITEM_SPACING = 4.dp
private val DOCK_TABS_HORIZONTAL_PADDING = 6.dp
private val DOCK_TABS_EXIT_SLIDE_DISTANCE = 12.dp
private val DOCK_SEARCH_BORDER_WIDTH = 1.dp
private val DOCK_SEARCH_ICON_SIZE = 24.dp
private val DOCK_SEARCH_BACK_ICON_SIZE = 22.dp
private val DOCK_SEARCH_INPUT_SPACING = 8.dp
private val DOCK_SEARCH_INPUT_SLIDE_DISTANCE = 10.dp
private val DOCK_SEARCH_LEADING_EXPANDED_WIDTH = 52.dp
private val DOCK_SEARCH_LEADING_BUTTON_SIZE = 40.dp
private val DOCK_SEARCH_TRAILING_PADDING = 12.dp
private val DOCK_SEARCH_EXPANSION_SPEC = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = DOCK_SEARCH_EXPANSION_STIFFNESS,
    visibilityThreshold = DOCK_SEARCH_EXPANSION_VISIBILITY_THRESHOLD,
)
private val DOCK_SEARCH_ACCESSORY_GAP = 3.5.dp
private val DOCK_SEARCH_ACCESSORY_SLIDE = 14.dp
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
    val currentView = LocalView.current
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
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isDarkTheme = appearanceSettings.isDark(isSystemInDarkTheme())

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val fallbackSize = LocalWindowInfo.current.containerSize
    val tabStageController = rememberAospStageTransitionController()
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

    PredictiveBackSessionHandler(
        enabled = backPolicy.isTabBackEnabled,
        onFallbackBack = {
            cancelActiveTabTransitions(tabStageController, peerTabController)
            selectedTab = MainNavTab.Bookshelf
        },
        createSession = {
            cancelActiveTabTransitions(tabStageController, peerTabController)
            val effectiveSize = if (containerSize.width > 0 && containerSize.height > 0) containerSize else fallbackSize
            tabStageController.createPredictiveBackSession(
                enteringBottomKey = MainNavTab.Bookshelf.name,
                closingTopKey = selectedTab.name,
                size = effectiveSize,
                density = density,
                cornerRadius = currentView.windowCornerRadius(),
                darkTheme = isDarkTheme,
                onCommitted = { selectedTab = MainNavTab.Bookshelf },
                onClickFallback = {
                    cancelActiveTabTransitions(tabStageController, peerTabController)
                    selectedTab = MainNavTab.Bookshelf
                },
            )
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
    val onTabSelected = remember(tabStageController, peerTabController) {
        { targetTab: MainNavTab ->
            if (targetTab !in mountedTabs) {
                mountedTabs = mountedTabs + targetTab
            }
            cancelActiveTabTransitions(tabStageController, peerTabController)
            if (isSearchActive) {
                onSearchClose()
            }
            if (!tabStageController.isActive) {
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
    }
    LaunchedEffect(bookshelfViewModel) {
        bookshelfViewModel.searchLaunchRequests.collect { request ->
            cancelActiveTabTransitions(tabStageController, peerTabController)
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
            cancelActiveTabTransitions(tabStageController, peerTabController)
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
        searchBackProgressProvider = {
            (searchBackState.transitionState as? NavigationEventTransitionState.InProgress)
                ?.latestEvent?.progress ?: 0f
        },
        isDockHiddenBySelection = isDockHiddenBySelection,
        modifier = Modifier.onSizeChanged { containerSize = it },
        mainScreenAlphaProvider = mainScreenAlphaProvider,
        navBarHideProgressProvider = navBarHideProgressProvider,
    ) {
        if (tabStageController.isPredictiveActive) {
            StageScrim(
                controller = tabStageController,
                modifier = Modifier.zIndex(1f),
            )
        }
        MainNavTab.entries.forEach { tab ->
            if (tab in mountedTabs) {
                key(tab.name) {
                    val isVisibleProvider: () -> Boolean = remember(tab, tabStageController, peerTabController) {
                        {
                            when {
                                tabStageController.isPredictiveActive ->
                                    tab == MainNavTab.Bookshelf || tab == selectedTabState.value
                                peerTabController.isAnimating ->
                                    tab == peerTabController.animatingFromTab || tab == peerTabController.animatingToTab
                                else -> tab == selectedTabState.value
                            }
                        }
                    }
                    val isInteractiveProvider: () -> Boolean = remember(tab, tabStageController, peerTabController) {
                        {
                            !tabStageController.isPredictiveActive &&
                                !(peerTabController.isAnimating && tab == peerTabController.animatingFromTab) &&
                                tab == selectedTabState.value
                        }
                    }
                    val transformProvider: () -> PageLayerTransform = remember(tab, tabStageController, peerTabController) {
                        {
                            when {
                                tabStageController.isPredictiveActive -> tabStageController.transformFor(tab.name)
                                peerTabController.isAnimating -> peerTabController.transformFor(tab)
                                else -> PageLayerTransform.Identity
                            }
                        }
                    }
                    val tabZIndex = when {
                        tabStageController.isPredictiveActive -> if (tab == MainNavTab.Bookshelf) 0f else 2f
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
                        CompositionLocalProvider(LocalCoverAnchorVisibleProvider provides isVisibleProvider) {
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
 * 应用主界面内容布局外壳：组织主内容视图与底部悬浮导航条，并向上传递交互意图。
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
    searchBackProgressProvider: () -> Float = { 0f },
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
        content()

        // 多选态与下滑隐藏完成时跳过 place 释放底部命中区域，同时保留组合树避免搜索态重建弹键盘。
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
            .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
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

        MainFloatingNavBar(
            selectedTab = selectedTab,
            visibleTabs = visibleTabs,
            isSearchActive = isSearchActive,
            autoFocusSearchOnOpen = autoFocusSearchOnOpen,
            searchState = searchState,
            searchTrailingContent = searchTrailingContent,
            searchAccessoryContent = searchAccessoryContent,
            onTabSelected = onTabSelected,
            onTabPrewarm = onTabPrewarm,
            searchBackProgressProvider = searchBackProgressProvider,
            modifier = navBarModifier,
        )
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

private fun cancelActiveTabTransitions(
    tabStageController: AospStageTransitionController,
    peerTabController: PeerTabTransitionController,
) {
    tabStageController.completePendingCloseNow()
    if (tabStageController.isPredictiveActive) {
        tabStageController.reset()
    }
    peerTabController.completeNow()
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

// region 4. Floating Navigation & Search Dock

/**
 * 主界面悬浮导航条：左侧为 Tab 药丸，右侧为可展开搜索药丸，展开态上方浮出快捷筛选/搜索历史条。
 *
 * 全部几何宽度与分层过渡由单一弹簧进度 `expansion`（0 = 导航态，1 = 搜索态）驱动，且仅在 Layout / Draw 阶段求值：
 * 展开时 Tab 药丸向左缩放淡出让位，搜索药丸铺满整行并由左端返回按钮一击退出，上方辅助胶囊条向上生长不牵动底座纵向位置；
 * 底部避让取导航栏、系统手势区与输入法三者最大值，在 Layout 阶段读取以消除键盘升降期间的重组开销。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainFloatingNavBar(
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
    searchBackProgressProvider: () -> Float = { 0f },
) {
    val targetExpansion = if (isSearchActive) {
        (1f - searchBackProgressProvider().coerceIn(0f, 1f) * DOCK_SEARCH_BACK_DAMPING).coerceIn(0f, 1f)
    } else {
        0f
    }
    val expansionState = animateFloatAsState(
        targetValue = targetExpansion,
        animationSpec = DOCK_SEARCH_EXPANSION_SPEC,
        visibilityThreshold = DOCK_SEARCH_EXPANSION_VISIBILITY_THRESHOLD,
        label = "dock_search_expansion",
    )
    val expansionProvider: () -> Float = remember(expansionState) { { expansionState.value } }
    val isAccessoryMounted by remember(isSearchActive, expansionState) {
        derivedStateOf {
            isSearchActive ||
                expansionState.value.progressIn(DOCK_SEARCH_ACCESSORY_FADE_IN_START, 1f) > DOCK_ACCESSORY_VISIBILITY_THRESHOLD
        }
    }
    val expandedSearchWidthHolder = remember { IntArray(1) }
    val navInsets = WindowInsets.navigationBarsIgnoringVisibility
    val cutoutInsets = WindowInsets.displayCutout
    val gestureInsets = WindowInsets.mandatorySystemGestures
    val imeInsets = WindowInsets.ime

    Layout(
        content = {
            DockTabsPill(
                selectedTab = selectedTab,
                visibleTabs = visibleTabs,
                isSearchActive = isSearchActive,
                expansionProvider = expansionProvider,
                onTabSelected = onTabSelected,
                onTabPrewarm = onTabPrewarm,
            )
            DockSearchPill(
                isActive = isSearchActive,
                autoFocusOnOpen = autoFocusSearchOnOpen,
                searchState = searchState,
                trailingContent = searchTrailingContent,
                expansionProvider = expansionProvider,
                expandedWidthPxProvider = { expandedSearchWidthHolder[0] },
            )
            if (isAccessoryMounted && searchAccessoryContent != null) {
                DockSearchAccessoryStrip(
                    isSearchActive = isSearchActive,
                    expansionProvider = expansionProvider,
                    content = searchAccessoryContent,
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val bottom = AperireDockMetrics.resolveBottomOffsetPx(
                    navigationBarBottomPx = navInsets.getBottom(this),
                    mandatoryGesturesBottomPx = gestureInsets.getBottom(this),
                    imeBottomPx = imeInsets.getBottom(this),
                    bottomMarginPx = AperireDockMetrics.BottomMargin.roundToPx(),
                )
                // 下游保持恒定高度约束以命中 MeasureCache，键盘升降期间零重测。
                val placeable = measurable.measure(constraints.copy(minHeight = 0))
                val totalHeight = (placeable.height + bottom).coerceAtMost(constraints.maxHeight)
                layout(placeable.width, totalHeight) { placeable.place(0, 0) }
            }
            .padding(top = AperireDockMetrics.ContentGap),
    ) { measurables, constraints ->
        val fullWidth = constraints.maxWidth
        val leftSafePx = maxOf(navInsets.getLeft(this, layoutDirection), cutoutInsets.getLeft(this, layoutDirection))
        val rightSafePx = maxOf(navInsets.getRight(this, layoutDirection), cutoutInsets.getRight(this, layoutDirection))
        val horizontalMarginPx = AperireDockMetrics.HorizontalMargin.roundToPx()
        val dockRowMaxWidth = (fullWidth - leftSafePx - rightSafePx - horizontalMarginPx * 2).coerceAtLeast(0)
        val expandedSearchMaxWidth = minOf(dockRowMaxWidth, AdaptiveBreakpoints.ExpandedSearchMaxWidth.roundToPx())
        val expandedSearchStartX = leftSafePx + horizontalMarginPx +
            ((dockRowMaxWidth - expandedSearchMaxWidth) / 2).coerceAtLeast(0)
        val dockHeight = AperireDockMetrics.Height.roundToPx()
        val gap = DOCK_ITEM_GAP.roundToPx()
        val accessoryGap = DOCK_SEARCH_ACCESSORY_GAP.roundToPx()
        val expansion = expansionProvider()
        val searchMaxWidth = expandedSearchMaxWidth.coerceAtLeast(dockHeight)
        expandedSearchWidthHolder[0] = searchMaxWidth

        val tabsPlaceable = measurables[SLOT_DOCK_TABS].measure(
            Constraints(maxWidth = dockRowMaxWidth, maxHeight = dockHeight),
        )
        val collapsedTotalWidth = (tabsPlaceable.width + gap + dockHeight).coerceAtMost(dockRowMaxWidth)
        val collapsedStartX = leftSafePx + horizontalMarginPx + ((dockRowMaxWidth - collapsedTotalWidth) / 2).coerceAtLeast(0)
        val collapsedSearchX = (collapsedStartX + tabsPlaceable.width + gap)
            .coerceAtMost(leftSafePx + horizontalMarginPx + dockRowMaxWidth - dockHeight)

        // 先以浮点计算左右边界再导出宽度并做亚像素平移，消除双取整进位不同步导致的尾段 ±1px 颤动。
        val searchLeftPx = lerp(collapsedSearchX.toFloat(), expandedSearchStartX.toFloat(), expansion)
        val searchRightPx = lerp(
            (collapsedSearchX + dockHeight).toFloat(),
            (expandedSearchStartX + searchMaxWidth).toFloat(),
            expansion,
        )
        val currentSearchWidth = (searchRightPx - searchLeftPx).roundToInt().coerceIn(dockHeight, searchMaxWidth)
        val searchPlaceable = measurables[SLOT_DOCK_SEARCH].measure(
            Constraints.fixed(currentSearchWidth, dockHeight),
        )

        val accessoryWidth = (expandedSearchMaxWidth + horizontalMarginPx * 2).coerceAtMost(fullWidth)
        val accessoryStartX = (expandedSearchStartX - horizontalMarginPx).coerceIn(0, (fullWidth - accessoryWidth).coerceAtLeast(0))
        val accessoryPlaceable = if (measurables.size > SLOT_DOCK_ACCESSORY) {
            measurables[SLOT_DOCK_ACCESSORY].measure(Constraints(minWidth = accessoryWidth, maxWidth = accessoryWidth))
        } else {
            null
        }
        // 展开与收起动画期固定辅助条槽位高度，避免外层容器高度每帧变化引发重排与底座抖动；进退场交由子层 GPU 平移淡入。
        val accessorySlotHeight = if (accessoryPlaceable != null && accessoryPlaceable.height > 0) {
            accessoryPlaceable.height + accessoryGap
        } else {
            0
        }
        val totalHeight = dockHeight + accessorySlotHeight
        val isRtlLayout = layoutDirection == LayoutDirection.Rtl
        val searchTranslationX = if (isRtlLayout) {
            (fullWidth - searchPlaceable.width) - searchLeftPx
        } else {
            searchLeftPx
        }

        layout(fullWidth, totalHeight) {
            accessoryPlaceable?.placeRelative(accessoryStartX, 0)
            // 先完成 collapsedTotalWidth 测量后再在完全淡出时跳过 placeRelative，释放底部命中区域。
            if (expansion < DOCK_TABS_FADE_OUT_END) {
                tabsPlaceable.placeRelative(
                    collapsedStartX,
                    accessorySlotHeight + (dockHeight - tabsPlaceable.height) / 2,
                )
            }
            searchPlaceable.placeWithLayer(
                x = 0,
                y = accessorySlotHeight + (dockHeight - searchPlaceable.height) / 2,
            ) {
                translationX = searchTranslationX
            }
        }
    }
}

/**
 * 导航 Tab 药丸：搜索展开时整体向起始侧轻微缩放淡出让位，避免残留多余圆标占用搜索宽度。
 */
@Composable
private fun DockTabsPill(
    selectedTab: MainNavTab,
    visibleTabs: List<MainNavTab>,
    isSearchActive: Boolean,
    expansionProvider: () -> Float,
    onTabSelected: (MainNavTab) -> Unit,
    onTabPrewarm: (MainNavTab) -> Unit,
) {
    AperireDockSurface(
        modifier = Modifier
            .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
                val rawProgress = expansionProvider().progressIn(0f, DOCK_TABS_FADE_OUT_END)
                val progress = if (rawProgress < DOCK_TABS_SETTLE_EPSILON) 0f else rawProgress
                alpha = 1f - progress
                val scale = lerp(1f, DOCK_TABS_EXIT_SCALE, progress)
                scaleX = scale
                scaleY = scale
                translationX = -DOCK_TABS_EXIT_SLIDE_DISTANCE.toPx() * progress
                transformOrigin = TransformOrigin(DOCK_TABS_PIVOT_X, 0.5f)
            }
            .then(if (isSearchActive) Modifier.clearAndSetSemantics {} else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DOCK_TABS_ITEM_SPACING),
            modifier = Modifier
                .height(AperireDockMetrics.Height)
                .padding(horizontal = DOCK_TABS_HORIZONTAL_PADDING),
        ) {
            visibleTabs.forEach { tab ->
                val tabTitle = stringResource(tab.titleRes)
                val isTabSelected = tab == selectedTab
                AperireDockTabItem(
                    title = tabTitle,
                    isSelected = isTabSelected,
                    onPressDown = { if (!isSearchActive) onTabPrewarm(tab) },
                    onClick = { if (!isSearchActive) onTabSelected(tab) },
                ) { tintProvider, reselectTick ->
                    when (tab) {
                        MainNavTab.Bookshelf -> AnimatedBookshelfIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                        MainNavTab.History -> AnimatedHistoryIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                        MainNavTab.Discover -> AnimatedDiscoverIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                        MainNavTab.Settings -> AnimatedSettingsIcon(
                            isSelected = isTabSelected,
                            tintProvider = tintProvider,
                            contentDescription = tabTitle,
                            pulseTick = reselectTick,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 全宽搜索药丸：收起态为独立圆标搜索按钮；展开态铺满整行，左端图标由搜索平滑切换为返回箭头（一击退出搜索），
 * 右侧保留文本域与过滤结果计数徽章。
 */
@Composable
private fun DockSearchPill(
    isActive: Boolean,
    autoFocusOnOpen: Boolean,
    searchState: DockSearchInputState,
    trailingContent: (@Composable RowScope.() -> Unit)?,
    expansionProvider: () -> Float,
    expandedWidthPxProvider: () -> Int,
) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val query = searchState.query

    var isTextFieldFocused by remember { mutableStateOf(false) }
    val focusProgressState = animateFloatAsState(
        targetValue = if (isActive && isTextFieldFocused) 1f else 0f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "dock_search_focus_border",
    )

    val wasActiveHolder = remember { BooleanArray(1) }
    val currentAutoFocusOnOpen by rememberUpdatedState(autoFocusOnOpen)
    LaunchedEffect(isActive) {
        if (isActive) {
            wasActiveHolder[0] = true
            if (currentAutoFocusOnOpen) {
                focusRequester.requestFocus()
            }
        } else if (wasActiveHolder[0]) {
            wasActiveHolder[0] = false
            isTextFieldFocused = false
            focusManager.clearFocus(force = true)
        }
    }
    val isTrailingMounted by remember(isActive, expansionProvider) {
        derivedStateOf {
            isActive || expansionProvider() > DOCK_SEARCH_INPUT_FADE_IN_START
        }
    }

    AperireDockSurface(
        modifier = Modifier.drawWithContent {
            drawContent()
            val expansion = expansionProvider()
            if (expansion > DOCK_SEARCH_BORDER_VISIBILITY_THRESHOLD) {
                val strokePx = DOCK_SEARCH_BORDER_WIDTH.toPx()
                val halfStroke = strokePx / 2f
                val cornerRadius = (size.height - strokePx) / 2f
                val borderColor = lerp(
                    colors.outlineVariant.copy(alpha = DOCK_SEARCH_BORDER_IDLE_ALPHA),
                    colors.primary.copy(alpha = DOCK_SEARCH_BORDER_FOCUSED_ALPHA),
                    focusProgressState.value,
                )
                drawRoundRect(
                    color = borderColor,
                    topLeft = Offset(halfStroke, halfStroke),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius),
                    style = Stroke(width = strokePx),
                    alpha = expansion,
                )
            }
        },
    ) {
        Layout(
            content = {
                DockSearchLeadingButton(
                    isActive = isActive,
                    isEnabled = searchState.isEnabled,
                    expansionProvider = expansionProvider,
                    onOpen = searchState.onOpen,
                    onClose = searchState.onClose,
                )

                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .clipToBounds()
                        .then(if (isActive) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_INPUT_SPACING),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val progress = expansionProvider().progressIn(DOCK_SEARCH_INPUT_FADE_IN_START, 1f)
                                alpha = progress
                                translationX = -DOCK_SEARCH_INPUT_SLIDE_DISTANCE.toPx() * (1f - progress)
                            }
                            .padding(end = DOCK_SEARCH_TRAILING_PADDING),
                    ) {
                        BasicTextField(
                            value = query,
                            onValueChange = searchState.onQueryChange,
                            enabled = isActive,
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
                                .focusRequester(focusRequester)
                                .onFocusChanged { isTextFieldFocused = it.isFocused },
                        )

                        if (isTrailingMounted) {
                            trailingContent?.invoke(this)
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val currentWidth = constraints.maxWidth
            val height = constraints.maxHeight
            val expandedLeadingWidth = DOCK_SEARCH_LEADING_EXPANDED_WIDTH.roundToPx()
            val expansion = expansionProvider()
            val steadyInputWidth = (expandedWidthPxProvider() - expandedLeadingWidth).coerceAtLeast(0)
            val isRtlLayout = layoutDirection == LayoutDirection.Rtl
            val leadingShiftPx = ((expandedLeadingWidth - height) / 2f) * expansion

            val leadingCap = measurables[SLOT_SEARCH_LEADING].measure(Constraints.fixed(height, height))
            val shouldAttachInput = (isActive || expansion > DOCK_SEARCH_INPUT_FADE_IN_START) && steadyInputWidth > 0
            val textInput = if (shouldAttachInput) {
                measurables[SLOT_SEARCH_INPUT].measure(Constraints.fixed(steadyInputWidth, height))
            } else {
                null
            }

            layout(currentWidth, height) {
                leadingCap.placeWithLayer(
                    x = if (isRtlLayout) currentWidth - height else 0,
                    y = 0,
                ) {
                    translationX = if (isRtlLayout) -leadingShiftPx else leadingShiftPx
                }
                textInput?.placeRelative(expandedLeadingWidth, 0)
            }
        }
    }
}

@Composable
private fun DockSearchLeadingButton(
    isActive: Boolean,
    isEnabled: Boolean,
    expansionProvider: () -> Float,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) DOCK_SEARCH_LEADING_PRESS_SCALE else 1f,
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "dock_search_leading_press",
    )
    val searchLabel = stringResource(R.string.nav_search)
    val closeLabel = stringResource(R.string.search_close)
    val searchIconPainter = rememberVectorPainter(AperireIcons.Search)
    val backIconPainter = rememberVectorPainter(AperireIcons.ArrowBack)
    val pressIndication = rememberPressStateIndication(
        color = colors.onSurface,
        shape = CircleShape,
        overlaySizeProvider = {
            val collapsedDiameter = minOf(size.width, size.height)
            val expandedDiameter = DOCK_SEARCH_LEADING_BUTTON_SIZE.toPx()
            val diameter = lerp(collapsedDiameter, expandedDiameter, expansionProvider())
            Size(diameter, diameter)
        },
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                enabled = isActive || isEnabled,
                interactionSource = interactionSource,
                indication = pressIndication,
                onClickLabel = if (isActive) closeLabel else searchLabel,
            ) {
                haptics.click()
                if (isActive) onClose() else onOpen()
            },
    ) {
        Icon(
            painter = searchIconPainter,
            contentDescription = if (isActive) null else searchLabel,
            tint = {
                if (isEnabled) colors.primary
                else colors.onSurfaceVariant.copy(alpha = DOCK_SEARCH_DISABLED_ALPHA)
            },
            modifier = Modifier
                .size(DOCK_SEARCH_ICON_SIZE)
                .graphicsLayer {
                    val fade = expansionProvider().progressIn(0f, DOCK_SEARCH_ICON_FADE_OUT_END)
                    alpha = 1f - fade
                    val scale = lerp(1f, DOCK_SEARCH_BACK_INITIAL_SCALE, fade) * pressScaleState.value
                    scaleX = scale
                    scaleY = scale
                },
        )
        Icon(
            painter = backIconPainter,
            contentDescription = if (isActive) closeLabel else null,
            tint = { colors.onSurfaceVariant },
            modifier = Modifier
                .size(DOCK_SEARCH_BACK_ICON_SIZE)
                .graphicsLayer {
                    val progress = expansionProvider().progressIn(DOCK_SEARCH_BACK_FADE_IN_START, 1f)
                    alpha = progress
                    val scale = lerp(DOCK_SEARCH_BACK_INITIAL_SCALE, 1f, progress) * pressScaleState.value
                    scaleX = scale
                    scaleY = scale
                    rotationZ = lerp(DOCK_SEARCH_BACK_INITIAL_ROTATION, 0f, progress)
                },
        )
    }
}

@Composable
private fun DockSearchAccessoryStrip(
    isSearchActive: Boolean,
    expansionProvider: () -> Float,
    content: @Composable RowScope.() -> Unit,
) {
    val scrollState = rememberScrollState()

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DOCK_SEARCH_STRIP_ITEM_SPACING),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val progress = expansionProvider().progressIn(DOCK_SEARCH_ACCESSORY_FADE_IN_START, 1f)
                    alpha = progress
                    translationY = DOCK_SEARCH_ACCESSORY_SLIDE.toPx() * (1f - progress)
                }
                .then(if (isSearchActive) Modifier else Modifier.clearAndSetSemantics {})
                .horizontalScroll(scrollState)
                .padding(
                    start = AperireDockMetrics.HorizontalMargin,
                    top = AperireShadowLevel.Subtle.bleedTop,
                    end = AperireDockMetrics.HorizontalMargin,
                    bottom = AperireShadowLevel.Subtle.bleedBottom,
                ),
            content = content,
        )
    }
}

/** 将进度映射到 `[start, end]` 子区间并做 Hermite smoothstep 插值，用于多层元素的错峰交接。 */
private fun Float.progressIn(start: Float, end: Float): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// endregion