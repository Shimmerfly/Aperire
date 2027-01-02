package com.dollchestra.aperire.ui.navigation

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.showToast
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.OnboardingSettingsStore
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.extension.ClickableTag
import com.dollchestra.aperire.domain.extension.MatchedTargetType
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.ui.MainScreen
import com.dollchestra.aperire.ui.components.TransferTopBarAction
import com.dollchestra.aperire.ui.components.book.peekCachedCoverImageBitmap
import com.dollchestra.aperire.ui.designsystem.kit.LocalScaffoldTopBarLeadingAction
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackScope
import com.dollchestra.aperire.ui.designsystem.theme.LocalAppearanceSettings
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.discover.DiscoverAuthorScreen
import com.dollchestra.aperire.ui.discover.DiscoverAuthorViewModel
import com.dollchestra.aperire.ui.discover.DiscoverViewModel
import com.dollchestra.aperire.ui.discover.DiscoverWorkDetailScreen
import com.dollchestra.aperire.ui.discover.DiscoverWorkDetailViewModel
import com.dollchestra.aperire.ui.discover.ExtensionLoginScreen
import com.dollchestra.aperire.ui.discover.ExtensionLoginViewModel
import com.dollchestra.aperire.ui.library.BookDetailScreen
import com.dollchestra.aperire.ui.library.BookDetailViewModel
import com.dollchestra.aperire.ui.library.BookImportScreen
import com.dollchestra.aperire.ui.library.BookImportViewModel
import com.dollchestra.aperire.ui.library.BookMetadataEditorScreen
import com.dollchestra.aperire.ui.library.BookMetadataEditorViewModel
import com.dollchestra.aperire.ui.library.BookshelfUiState
import com.dollchestra.aperire.ui.library.BookshelfViewModel
import com.dollchestra.aperire.ui.library.TransfersScreen
import com.dollchestra.aperire.ui.onboarding.OnboardingScreen
import com.dollchestra.aperire.ui.history.HistoryViewModel
import com.dollchestra.aperire.ui.history.ReadingStatsScreen
import com.dollchestra.aperire.ui.reader.ReaderScreen
import com.dollchestra.aperire.ui.reader.ReaderUiState
import com.dollchestra.aperire.ui.reader.ReaderViewModel
import com.dollchestra.aperire.ui.reader.resolveColors
import com.dollchestra.aperire.ui.reader.engine.COVER_DECODE_MIN_HEIGHT
import com.dollchestra.aperire.ui.reader.engine.COVER_DECODE_MIN_WIDTH
import com.dollchestra.aperire.ui.settings.AboutSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsScreen
import com.dollchestra.aperire.ui.settings.AccountsSettingsViewModel
import com.dollchestra.aperire.ui.settings.AppearanceSettingsScreen
import com.dollchestra.aperire.ui.settings.AppearanceSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookManagementSettingsScreen
import com.dollchestra.aperire.ui.settings.BookManagementSettingsViewModel
import com.dollchestra.aperire.ui.settings.BookshelfSettingsScreen
import com.dollchestra.aperire.ui.settings.BookshelfSettingsViewModel
import com.dollchestra.aperire.ui.settings.CategoryManagementScreen
import com.dollchestra.aperire.ui.settings.CategoryManagementViewModel
import com.dollchestra.aperire.ui.settings.CustomCssEditorScreen
import com.dollchestra.aperire.ui.settings.DeveloperOptionsScreen
import com.dollchestra.aperire.ui.settings.DiagnosticLogsScreen
import com.dollchestra.aperire.ui.settings.ExtensionDetailScreen
import com.dollchestra.aperire.ui.settings.ExtensionDetailViewModel
import com.dollchestra.aperire.ui.settings.ExtensionManagementScreen
import com.dollchestra.aperire.ui.settings.ExtensionManagementViewModel
import com.dollchestra.aperire.ui.settings.GroupAliasManagementScreen
import com.dollchestra.aperire.ui.settings.GroupAliasManagementViewModel
import com.dollchestra.aperire.ui.settings.LicensesScreen
import com.dollchestra.aperire.ui.settings.PalettePreviewScreen
import com.dollchestra.aperire.ui.settings.ReaderFontSettingsScreen
import com.dollchestra.aperire.ui.settings.ReaderSettingsScreen
import com.dollchestra.aperire.ui.settings.StorageSettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// region 1. Root Navigation Host & Stage Slots

private const val Z_REGULAR_BASE = 0f
private const val Z_READER = 1f
private const val Z_REGULAR_OVERLAY = 2f
private const val Z_COVER_FLIGHT = 3f

data class OpenReaderBookRequest(
    val id: Long,
    val bookId: Long,
)

/**
 * 应用根级导航与统一舞台宿主。
 *
 * 路由栈持久化、SaveableState 隔离与 Entry 级 ViewModelStore 由 Navigation 3 Runtime 统一托管；
 * 渲染层仅维护单一阅读器槽位（按 zIndex 动态分层），同时支持封面飞书与 AOSP 预测式返回。
 */
@Composable
fun AperireNavigation(
    bookshelfViewModel: BookshelfViewModel = viewModel(),
    historyViewModel: HistoryViewModel = viewModel(),
    discoverViewModel: DiscoverViewModel = viewModel(),
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    startupResumeBookId: Long? = null,
    openTransfersTrigger: Int = 0,
    pendingOpenReaderBookRequest: OpenReaderBookRequest? = null,
    onConsumeOpenReaderBookRequest: (Long) -> Unit = {},
    pendingExternalBookRequest: ExternalBookRequest? = null,
    onConsumeExternalBookRequest: (Long) -> Unit = {},
    pendingExternalUrlRequest: ExternalUrlRequest? = null,
    onConsumeExternalUrlRequest: (Long) -> Unit = {},
    onReaderFullscreenChanged: (Boolean) -> Unit = {},
    onStartupResumeReady: () -> Unit = {},
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    val stageController = rememberAospStageTransitionController()

    val readerTrackMetaState = rememberSaveable(stateSaver = ReaderTrackMeta.Saver) {
        mutableStateOf(ReaderTrackMeta())
    }

    val onboardingStore = remember(application) { AppDataRegistry.onboardingSettingsStore(application) }
    val hasExternalLaunchTarget = openTransfersTrigger != 0 ||
        pendingOpenReaderBookRequest != null ||
        pendingExternalBookRequest != null ||
        pendingExternalUrlRequest != null
    val shouldStartWithOnboarding = remember {
        !OnboardingSettingsStore.isCompletedSync(application) && !hasExternalLaunchTarget
    }

    val regularBackStack = rememberNavBackStack(
        if (shouldStartWithOnboarding) OnboardingRoute else BookshelfRoute
    )
    val initialReaderKeys = remember {
        val resumeBookId = if (!shouldStartWithOnboarding && !hasExternalLaunchTarget) {
            startupResumeBookId
        } else {
            null
        }
        if (resumeBookId != null) arrayOf<NavKey>(ReaderRoute(bookId = resumeBookId)) else emptyArray()
    }
    val readerBackStack = rememberNavBackStack(*initialReaderKeys)

    val initialReaderRoute = remember { readerBackStack.lastOrNull() as? ReaderRoute }
    val coverController = rememberCoverTransitionController(
        initialOpen = initialReaderRoute != null &&
            readerTrackMetaState.value.isCoverHost &&
            readerTrackMetaState.value.isCoverPresentation,
    )
    val coverFlightCoordinator = remember { CoverFlightCoordinator() }

    val navigator = remember(
        stageController,
        coverController,
        coverFlightCoordinator,
        regularBackStack,
        readerBackStack,
        readerTrackMetaState,
    ) {
        NavigationState(
            stageController = stageController,
            coverController = coverController,
            regularBackStack = regularBackStack,
            readerBackStack = readerBackStack,
            readerTrackMetaState = readerTrackMetaState,
            onActiveReaderBookIdChanged = { bookId ->
                BookshelfSettingsStore.recordActiveReaderBookId(application, bookId)
            },
            isTargetCoverReady = coverFlightCoordinator::hasTargetAnchor,
        )
    }

    val latestOnReaderFullscreenChanged by rememberUpdatedState(onReaderFullscreenChanged)
    val latestOnStartupResumeReady by rememberUpdatedState(onStartupResumeReady)
    val latestOnConsumeOpenReaderBookRequest by rememberUpdatedState(onConsumeOpenReaderBookRequest)
    val latestOnConsumeExternalBookRequest by rememberUpdatedState(onConsumeExternalBookRequest)
    val latestOnConsumeExternalUrlRequest by rememberUpdatedState(onConsumeExternalUrlRequest)
    val currentAppearanceSettings by rememberUpdatedState(appearanceSettings)

    val isReaderFullscreen = navigator.activeRoute != null &&
        !navigator.isSuspendedUnderRegular &&
        !navigator.isReaderTransitioningOut
    LaunchedEffect(isReaderFullscreen) {
        latestOnReaderFullscreenChanged(isReaderFullscreen)
    }

    val initialResumedBookId = remember { initialReaderRoute?.bookId }
    LaunchedEffect(initialResumedBookId) {
        val bookId = initialResumedBookId ?: return@LaunchedEffect
        AppWarmupCoordinator.markStartupRevealHandledByReader()
        if (AppDataRegistry.bookRepository(application).getBook(bookId) == null) {
            BookshelfSettingsStore.recordActiveReaderBookId(application, null)
            navigator.visibleRoute
                ?.takeIf { it.bookId == bookId }
                ?.let(navigator::cleanupReaderRoute)
            latestOnStartupResumeReady()
        }
    }

    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    val windowContainerSize = LocalWindowInfo.current.containerSize
    val effectiveStageSize = if (stageSize.width > 0 && stageSize.height > 0) stageSize else windowContainerSize
    val density = LocalDensity.current.density
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val isDarkTheme = appearanceSettings.isDark(isSystemInDarkTheme())
    val currentTransitionContext by rememberUpdatedState(
        StageTransitionContext(
            widthPx = effectiveStageSize.width.toFloat(),
            darkTheme = isDarkTheme,
            isRtl = isRtl,
            density = density,
        )
    )

    DisposableEffect(navigator) {
        onDispose { navigator.disposeAll() }
    }

    PredictiveBackSessionHandler(
        enabled = navigator.isBackHandled,
        onFallbackBack = { navigator.popBackStackByClick(currentTransitionContext) },
        createSession = {
            navigator.beginPredictiveBack(
                size = effectiveStageSize,
                density = density,
                isRtl = isRtl,
                cornerRadius = view.windowCornerRadius(),
                darkTheme = isDarkTheme,
            )
        },
    )

    val navigateTo: (AperireRoute) -> Unit = remember(navigator, coverFlightCoordinator) {
        { route ->
            val source = if (route is ReaderRoute) {
                coverFlightCoordinator.resolveSource(route.bookId)
            } else {
                null
            }
            navigator.navigateTo(
                route = route,
                context = currentTransitionContext,
                coverSource = source,
            )
        }
    }
    val popBackStack: () -> Unit = remember(navigator) {
        { navigator.popBackStackByClick(currentTransitionContext) }
    }
    val onSearchBookshelfByEntity: (BookshelfSearchEntityFilter) -> Unit = remember(navigator, bookshelfViewModel) {
        { entity ->
            bookshelfViewModel.openSearchWithEntity(entity)
            navigator.popToBookshelfRoot(currentTransitionContext)
        }
    }
    val onSearchDiscoverTag: (String, ClickableTag) -> Unit = remember(navigator, discoverViewModel) {
        { extensionId, tag ->
            discoverViewModel.openSearchWithTag(extensionId, tag)
            navigator.popToBookshelfRoot(currentTransitionContext)
        }
    }
    val isMainScreenTopActiveProvider: () -> Boolean = remember(navigator) {
        { navigator.isMainScreenTopActive }
    }
    val onMainAction: (MainNavAction) -> Unit = remember(navigateTo) {
        { action ->
            when (action) {
                is MainNavAction.OpenBook -> navigateTo(
                    ReaderRoute(
                        bookId = action.bookId,
                        initialChapterIndex = action.chapterIndex,
                        isOpeningAsCover = action.isOpeningAsCover,
                        categoryKey = action.categoryKey,
                    )
                )
                is MainNavAction.OpenOnlineBook -> navigateTo(
                    ReaderRoute(
                        bookId = 0L,
                        onlineExtensionId = action.extensionId,
                        onlineWorkId = action.workId,
                        onlineChapterId = action.chapterId,
                        onlineInitialTitle = action.initialTitle,
                    )
                )
                is MainNavAction.OpenBookDetail -> navigateTo(
                    BookDetailRoute(action.bookId, action.categoryKey)
                )
                MainNavAction.OpenImport -> navigateTo(BookshelfImportRoute)
                MainNavAction.OpenTransfers -> navigateTo(TransfersRoute)
                MainNavAction.OpenReadingStats -> navigateTo(ReadingStatsRoute)
                MainNavAction.OpenCategoryManagement -> navigateTo(CategoryManagementRoute)
                MainNavAction.OpenAccounts -> navigateTo(AccountsSettingsRoute)
                is MainNavAction.OpenSettingsCategory -> navigateTo(action.category.toRoute())
                is MainNavAction.OpenRoute -> navigateTo(action.route)
            }
        }
    }

    val completeOnboarding: (RegularRoute?) -> Unit = remember(onboardingStore, navigator) {
        { targetRoute ->
            onboardingStore.markCompleted()
            navigator.replaceRootWithBookshelf(targetRoute)
        }
    }

    LaunchedEffect(shouldStartWithOnboarding) {
        if (!shouldStartWithOnboarding) return@LaunchedEffect
        val hasExistingUserData = withContext(Dispatchers.IO) {
            AppDataRegistry.bookRepository(application).hasAnyBook() ||
                AppDataRegistry.googleAccountStore(application).profileFlow.first().isConfigured ||
                AppDataRegistry.oneDriveAccountStore(application).profileFlow.first().isConfigured ||
                AppDataRegistry.webDavConfigStore(application).configFlow.first().isValid ||
                AppDataRegistry.s3ConfigStore(application).configFlow.first().isValid
        }
        if (hasExistingUserData && regularBackStack.firstOrNull() == OnboardingRoute) {
            completeOnboarding(null)
        }
    }

    LaunchedEffect(openTransfersTrigger) {
        if (openTransfersTrigger > 0 && regularBackStack.lastOrNull() != TransfersRoute) {
            if (regularBackStack.firstOrNull() == OnboardingRoute) {
                completeOnboarding(TransfersRoute)
            } else {
                navigateTo(TransfersRoute)
            }
        }
    }

    LaunchedEffect(pendingOpenReaderBookRequest?.id) {
        val request = pendingOpenReaderBookRequest ?: return@LaunchedEffect
        latestOnConsumeOpenReaderBookRequest(request.id)
        if (regularBackStack.firstOrNull() == OnboardingRoute) {
            completeOnboarding(null)
        }
        val bookExists = withContext(Dispatchers.IO) {
            AppDataRegistry.bookRepository(application).getBook(request.bookId) != null
        }
        if (bookExists) {
            navigator.openOrFocusReaderBook(
                bookId = request.bookId,
                context = currentTransitionContext,
            )
        }
    }

    LaunchedEffect(pendingExternalBookRequest?.id) {
        val request = pendingExternalBookRequest ?: return@LaunchedEffect
        if (regularBackStack.firstOrNull() == OnboardingRoute) {
            completeOnboarding(null)
        }
        val outcome = try {
            importExternalBooks(
                context = application,
                bookLibraryService = AppDataRegistry.bookLibraryService(application),
                request = request,
            )
        } finally {
            latestOnConsumeExternalBookRequest(request.id)
        }
        when (outcome) {
            is ExternalBookImportOutcome.OpenReader -> {
                navigateTo(
                    ReaderRoute(
                        bookId = outcome.bookId,
                        isOpeningAsCover = false,
                    )
                )
            }
            is ExternalBookImportOutcome.ImportedBatch -> {
                val message = application.resources.getQuantityString(
                    R.plurals.external_import_success_count,
                    outcome.importedCount,
                    outcome.importedCount,
                )
                application.showToast(message)
            }
            ExternalBookImportOutcome.UnsupportedFormat -> {
                application.showToast(R.string.external_import_unsupported_format)
            }
            ExternalBookImportOutcome.Failed -> {
                application.showToast(R.string.external_import_failed)
            }
        }
    }

    LaunchedEffect(pendingExternalUrlRequest?.id) {
        val request = pendingExternalUrlRequest ?: return@LaunchedEffect
        if (regularBackStack.firstOrNull() == OnboardingRoute) {
            completeOnboarding(null)
        }
        val matched = try {
            runCatching {
                AppDataRegistry.extensionRepositoryManager(application).matchUrl(request.url)
            }.getOrNull()
        } finally {
            latestOnConsumeExternalUrlRequest(request.id)
        }
        when (matched?.target?.type) {
            MatchedTargetType.Work -> {
                val workId = matched.target.workId
                if (!workId.isNullOrBlank()) {
                    navigateTo(DiscoverWorkDetailRoute(extensionId = matched.extensionId, workId = workId))
                }
            }
            MatchedTargetType.Episode -> {
                val workId = matched.target.workId
                val chapterId = matched.target.chapterId
                if (!workId.isNullOrBlank() && !chapterId.isNullOrBlank()) {
                    navigateTo(
                        ReaderRoute(
                            bookId = 0L,
                            onlineExtensionId = matched.extensionId,
                            onlineWorkId = workId,
                            onlineChapterId = chapterId,
                        )
                    )
                }
            }
            MatchedTargetType.Author -> {
                val authorId = matched.target.authorId
                if (!authorId.isNullOrBlank()) {
                    navigateTo(DiscoverAuthorRoute(extensionId = matched.extensionId, authorId = authorId))
                }
            }
            null -> {
                application.showToast(R.string.discover_url_unrecognized)
            }
        }
    }

    val settingsTopBarTransferAction: @Composable RowScope.() -> Unit = remember(navigateTo) {
        { TransferTopBarAction(onClick = { navigateTo(TransfersRoute) }) }
    }

    val navEntryProvider = remember(
        application,
        bookshelfViewModel,
        historyViewModel,
        discoverViewModel,
        navigator,
        coverController,
        onMainAction,
        navigateTo,
        popBackStack,
        completeOnboarding,
        onSearchBookshelfByEntity,
        onSearchDiscoverTag,
        isMainScreenTopActiveProvider,
        settingsTopBarTransferAction,
    ) {
        entryProvider<NavKey> {
            entry<OnboardingRoute> {
                OnboardingScreen(
                    onComplete = { openImport ->
                        val isRootOnboarding = regularBackStack.firstOrNull() == OnboardingRoute
                        if (isRootOnboarding) {
                            completeOnboarding(if (openImport) BookshelfImportRoute else null)
                        } else if (openImport) {
                            navigateTo(BookshelfImportRoute)
                        } else {
                            popBackStack()
                        }
                    },
                    onOpenLocalRestore = { navigateTo(StorageSettingsRoute) },
                )
            }
            libraryEntries(
                application = application,
                bookshelfViewModel = bookshelfViewModel,
                historyViewModel = historyViewModel,
                discoverViewModel = discoverViewModel,
                navigator = navigator,
                coverController = coverController,
                isMainScreenTopActiveProvider = isMainScreenTopActiveProvider,
                onMainAction = onMainAction,
                navigateTo = navigateTo,
                popBackStack = popBackStack,
                onSearchBookshelfByEntity = onSearchBookshelfByEntity,
            )
            discoverEntries(
                application = application,
                discoverViewModel = discoverViewModel,
                navigateTo = navigateTo,
                popBackStack = popBackStack,
                onSearchDiscoverTag = onSearchDiscoverTag,
            )
            settingsEntries(
                topBarTransferAction = settingsTopBarTransferAction,
                appearanceSettingsProvider = { currentAppearanceSettings },
                navigateTo = navigateTo,
                popBackStack = popBackStack,
            )
            readerEntry(
                application = application,
                navigator = navigator,
                coverController = coverController,
                transitionContextProvider = { currentTransitionContext },
                onInitialContentReady = { latestOnStartupResumeReady() },
            )
        }
    }

    val combinedBackStack by remember(regularBackStack, readerBackStack) {
        derivedStateOf { regularBackStack.toList() + readerBackStack.toList() }
    }
    val saveableDecorator = rememberSaveableStateHolderNavEntryDecorator<NavKey>()
    val viewModelDecorator = rememberViewModelStoreNavEntryDecorator<NavKey>()
    val entryDecorators = remember(saveableDecorator, viewModelDecorator) {
        listOf(saveableDecorator, viewModelDecorator)
    }
    val decoratedEntries = rememberDecoratedNavEntries(
        backStack = combinedBackStack,
        entryDecorators = entryDecorators,
        entryProvider = navEntryProvider,
    )
    val decoratedByRoute = remember(combinedBackStack, decoratedEntries) {
        combinedBackStack.zip(decoratedEntries).toMap()
    }

    val baseRoutes = navigator.mountedRegularRoutes.filterNot(navigator::isOverlayRegularRoute)
    val overlayRoutes = if (navigator.isSuspendedUnderRegular) {
        navigator.visibleRegularRoutes.filter(navigator::isOverlayRegularRoute)
    } else {
        emptyList()
    }

    val activeCoverBookId = if (navigator.isReaderInCoverHost && navigator.isCoverPresentation) {
        navigator.visibleRoute?.bookId
    } else {
        null
    }
    val flightSnapshot = if (activeCoverBookId != null && navigator.isCoverFlightActive) {
        remember(activeCoverBookId) { bookshelfViewModel.uiState.value }
    } else {
        null
    }
    val skeuomorphicCover = flightSnapshot?.settings?.skeuomorphicCover == true && navigator.visibleRoute?.openedFromBookDetail != true
    val bookOpenFlight = if (activeCoverBookId != null && flightSnapshot != null && navigator.isBookOpen3DFlight) {
        remember(activeCoverBookId, effectiveStageSize, skeuomorphicCover) {
            val stageBounds = Rect(0f, 0f, effectiveStageSize.width.toFloat(), effectiveStageSize.height.toFloat())
            val startedOpening = navigator.isCoverOpening
            val snapshot = navigator.activeCoverSourceSnapshot
            val resolvedSource = if (startedOpening) snapshot else coverFlightCoordinator.resolveSource(activeCoverBookId, snapshot)
            val initialSource = resolvedSource
                ?: CoverFlightSource(stageBounds.scaleCentered(BookCoverTransitionDefaults.FALLBACK_SOURCE_SCALE))
            val initialChapter = if (startedOpening) {
                navigator.visibleRoute?.initialChapterIndex ?: flightSnapshot.readingProgressMap[activeCoverBookId]?.resumeChapterIndex
            } else {
                null
            }
            BookOpen3DFlight(
                skeuomorphicCover = skeuomorphicCover,
                sheetCount = { navigator.bookOpenSheetCount(activeCoverBookId, initialChapter) },
                source = initialSource,
                stageSize = effectiveStageSize,
                expandProgress = { coverController.expandProgress },
                resolveSource = {
                    if (startedOpening && navigator.isCoverOpening) {
                        initialSource
                    } else {
                        coverFlightCoordinator.resolveSource(activeCoverBookId, snapshot) ?: initialSource
                    }
                },
            )
        }
    } else {
        null
    }
    val activeCoverTransition = remember(activeCoverBookId, coverController, navigator, bookOpenFlight) {
        activeCoverBookId?.let { bookId ->
            ActiveCoverTransition(
                bookId = bookId,
                baseAlphaProvider = {
                    if (bookOpenFlight?.hasPageBlock == true && bookOpenFlight.source.sprite == null) {
                        0f
                    } else {
                        computeCoverSourceBaseAlpha(coverController.expandProgress)
                    }
                },
                hideSourceFaceProvider = { navigator.isCoverFlightActive },
            )
        }
    }

    CompositionLocalProvider(
        LocalCoverFlightCoordinator provides coverFlightCoordinator,
        LocalActiveCoverTransition provides activeCoverTransition,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer)
                .clipToBounds()
                .onGloballyPositioned { coverFlightCoordinator.stageRootCoordinates = it }
                .onSizeChanged { if (stageSize != it) stageSize = it }
        ) {
            // 1. 常规底层页面栈（书架根页及进入阅读器之前的二级常规页）
            baseRoutes.forEach { route ->
                val routeKey = route.stageKey()
                key(routeKey) {
                    RegularStageSlot(
                        route = route,
                        navigator = navigator,
                        stageController = stageController,
                        regularBackStack = regularBackStack,
                        entry = decoratedByRoute[route],
                        showScrim = route != regularBackStack.firstOrNull() &&
                            stageController.isActive &&
                            routeKey == stageController.topKey,
                        modifier = Modifier.zIndex(Z_REGULAR_BASE),
                    )
                }
            }

            // 2. 唯一阅读器槽位（全生命周期固定于同一槽位，跨封面/正文/挂起绝不重建 WebView）
            val currentReader = navigator.visibleRoute
            if (bookOpenFlight != null) {
                BookOpen3DBackdrop(bookOpenFlight, modifier = Modifier.zIndex(Z_READER))
            }
            if (currentReader != null) {
                val readerKey = currentReader.stageKey()
                key(readerKey) {
                    StagePageSlot(
                        stageController = stageController,
                        pageKey = readerKey,
                        entry = decoratedByRoute[currentReader],
                        isInteractiveProvider = { navigator.isReaderInteractive },
                        showScrim = !navigator.isCoverPresentation,
                        modifier = Modifier
                            .zIndex(Z_READER)
                            .bookOpen3DPage(bookOpenFlight),
                    )
                }
            }

            // 3. 挂起阅读器之上的常规页面栈（详情/自定义 CSS/字体设置及多层子页）
            overlayRoutes.forEach { route ->
                val routeKey = route.stageKey()
                key(routeKey) {
                    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, regularBackStack, route) {
                        {
                            !stageController.isClosing &&
                                !navigator.isCoverPredictiveSeeking &&
                                route == regularBackStack.lastOrNull()
                        }
                    }
                    StagePageSlot(
                        stageController = stageController,
                        pageKey = routeKey,
                        entry = decoratedByRoute[route],
                        isInteractiveProvider = isInteractiveProvider,
                        showScrim = stageController.isActive && routeKey == stageController.topKey,
                        modifier = Modifier.zIndex(Z_REGULAR_OVERLAY),
                    )
                }
            }

            // 4. 封面飞书 GPU 合成浮层
            if (currentReader != null && flightSnapshot != null) {
                CoverFlightHost(
                    application = application,
                    snapshotState = flightSnapshot,
                    skeuomorphicCover = skeuomorphicCover,
                    bookOpenFlight = bookOpenFlight,
                    flightBookId = currentReader.bookId,
                    coordinator = coverFlightCoordinator,
                    navigator = navigator,
                    coverController = coverController,
                    stageSize = effectiveStageSize,
                    modifier = Modifier.zIndex(Z_COVER_FLIGHT),
                )
            }
        }
        NotificationPermissionHost()
        CrashRecoveryHost(
            enabled = regularBackStack.firstOrNull() != OnboardingRoute &&
                regularBackStack.lastOrNull() != DiagnosticLogsRoute,
            onInspectLogs = {
                if (regularBackStack.lastOrNull() != DiagnosticLogsRoute) {
                    navigateTo(DiagnosticLogsRoute)
                }
            },
        )
        AppUpdateSheetHost(
            canAutoPresent = LocalStartupSplashCleared.current &&
                navigator.isMainScreenTopActive &&
                !navigator.isReaderTransitioning,
        )
    }
}

@Composable
private fun StagePageSlot(
    stageController: AospStageTransitionController,
    pageKey: String,
    entry: NavEntry<NavKey>?,
    isInteractiveProvider: () -> Boolean,
    modifier: Modifier = Modifier,
    isVisibleProvider: () -> Boolean = { true },
    showScrim: Boolean = false,
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (showScrim) {
            StageScrim(stageController)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .stagePageLayer(
                    controller = stageController,
                    pageKey = pageKey,
                    isInteractiveProvider = isInteractiveProvider,
                    isVisibleProvider = isVisibleProvider,
                )
        ) {
            NavigationBackScope(enabled = isInteractiveProvider()) {
                entry?.Content()
            }
        }
    }
}

@Composable
private fun RegularStageSlot(
    route: RegularRoute,
    navigator: NavigationState,
    stageController: AospStageTransitionController,
    regularBackStack: NavBackStack<NavKey>,
    entry: NavEntry<NavKey>?,
    showScrim: Boolean,
    modifier: Modifier = Modifier,
) {
    val routeKey = route.stageKey()
    val isInteractiveProvider: () -> Boolean = remember(navigator, stageController, regularBackStack, route) {
        {
            navigator.activeRoute == null &&
                !stageController.isClosing &&
                !navigator.isCoverPredictiveSeeking &&
                route == regularBackStack.lastOrNull()
        }
    }
    val isVisibleProvider: () -> Boolean = remember(navigator, route) {
        {
            navigator.visibleRegularRoutes.any { it == route } &&
                !navigator.isOverlayRegularRoute(route)
        }
    }
    val isAnchorVisibleProvider: () -> Boolean = remember(navigator, regularBackStack, route) {
        { route == regularBackStack.lastOrNull() && !navigator.isOverlayRegularRoute(route) }
    }
    CompositionLocalProvider(LocalCoverAnchorVisibleProvider provides isAnchorVisibleProvider) {
        StagePageSlot(
            stageController = stageController,
            pageKey = routeKey,
            entry = entry,
            isInteractiveProvider = isInteractiveProvider,
            isVisibleProvider = isVisibleProvider,
            showScrim = showScrim,
            modifier = modifier,
        )
    }
}

@Composable
private fun CoverFlightHost(
    application: Application,
    snapshotState: BookshelfUiState,
    skeuomorphicCover: Boolean,
    bookOpenFlight: BookOpen3DFlight?,
    flightBookId: Long,
    coordinator: CoverFlightCoordinator,
    navigator: NavigationState,
    coverController: CoverTransitionController,
    stageSize: IntSize,
    modifier: Modifier = Modifier,
) {
    val repository = remember(application) { AppDataRegistry.bookRepository(application) }
    val cachedBook = remember(flightBookId, snapshotState) {
        snapshotState.books.find { it.id == flightBookId } ?: repository.peekBook(flightBookId)
    }
    val asyncBook by produceState<Book?>(initialValue = cachedBook, flightBookId, repository) {
        if (cachedBook == null) value = repository.getBook(flightBookId)
    }
    val resolvedBook = cachedBook ?: asyncBook
    val cachedBitmaps = remember(flightBookId) { repository.peekCoverBitmaps(flightBookId) }
    val asyncBitmaps by produceState(initialValue = cachedBitmaps, flightBookId, repository) {
        if (cachedBitmaps == null) {
            value = repository.loadCoverBitmaps(
                bookId = flightBookId,
                reqWidth = stageSize.width.coerceAtLeast(COVER_DECODE_MIN_WIDTH),
                reqHeight = stageSize.height.coerceAtLeast(COVER_DECODE_MIN_HEIGHT),
            )
        }
    }
    val resolvedBundle = cachedBitmaps ?: asyncBitmaps
    val fallbackMemoryCoverBitmap = remember(application, resolvedBook?.coverPath, resolvedBundle) {
        if (resolvedBundle != null) null else peekCachedCoverImageBitmap(application, resolvedBook?.coverPath)
    }
    val flightCoverBitmap = remember(resolvedBundle, fallbackMemoryCoverBitmap) {
        resolvedBundle?.cover?.asImageBitmap() ?: fallbackMemoryCoverBitmap
    }
    val isSystemInDark = isSystemInDarkTheme()

    if (bookOpenFlight != null) {
        val appearanceSettings = LocalAppearanceSettings.current
        val pageBackgroundColor = remember(application, appearanceSettings, isSystemInDark) {
            AppDataRegistry.readingSettingsStore(application).settingsState.value
                .resolveColors(
                    context = application,
                    appearanceSettings = appearanceSettings,
                    isSystemInDark = isSystemInDark,
                )
                .background
        }
        BookOpen3DFlightOverlay(
            bookId = flightBookId,
            book = resolvedBook,
            coverBitmap = flightCoverBitmap,
            pageBackgroundColor = pageBackgroundColor,
            flight = bookOpenFlight,
            modifier = modifier,
        )
    } else {
        CoverFlightOverlay(
            bookId = flightBookId,
            book = resolvedBook,
            coverBitmap = flightCoverBitmap,
            skeuomorphicCover = skeuomorphicCover,
            coordinator = coordinator,
            fallbackSourceRect = navigator.activeCoverSourceSnapshot?.rect,
            freezeSourceRect = navigator.isCoverOpening,
            stageSize = stageSize,
            expandProgressProvider = { coverController.expandProgress },
            modifier = modifier,
        )
    }
}

fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

// endregion

// region 2. Navigation State Machine

@Serializable
internal data class ReaderTrackMeta(
    val nextSessionId: Int = 1,
    val isSuspendedUnderRegular: Boolean = false,
    val suspendedBaseRegularStackSize: Int = 0,
    val isCoverHost: Boolean = false,
    val isCoverPresentation: Boolean = false,
    val flightStyle: CoverFlightStyle = CoverFlightStyle.CoverPage,
) {
    companion object {
        val Saver: Saver<ReaderTrackMeta, String> = Saver(
            save = { Json.encodeToString(it) },
            restore = { Json.decodeFromString(it) },
        )

        fun from(
            state: ReaderStageState,
            isCoverHost: Boolean,
            nextSessionId: Int,
        ): ReaderTrackMeta = when (state) {
            ReaderStageState.Closed -> ReaderTrackMeta(nextSessionId = nextSessionId)
            is ReaderStageState.Suspended -> ReaderTrackMeta(
                nextSessionId = nextSessionId,
                isSuspendedUnderRegular = true,
                suspendedBaseRegularStackSize = state.baseRegularStackSize,
                isCoverHost = isCoverHost,
                isCoverPresentation = state.isCover,
                flightStyle = state.flightStyle,
            )
            else -> ReaderTrackMeta(
                nextSessionId = nextSessionId,
                isCoverHost = isCoverHost,
                isCoverPresentation = state.isCoverPresentation,
                flightStyle = state.activeCoverFlightStyle ?: CoverFlightStyle.CoverPage,
            )
        }
    }
}

internal enum class CoverFlightPhase {
    Opening,
    Active,
    PredictiveBack,
    Closing,
}

/**
 * 阅读器舞台精简四态状态机（Single Source of Truth）。
 */
internal sealed interface ReaderStageState {
    data object Closed : ReaderStageState

    sealed interface Attached : ReaderStageState {
        val route: ReaderRoute
    }

    data class Cover(
        override val route: ReaderRoute,
        val phase: CoverFlightPhase,
        val flightStyle: CoverFlightStyle = CoverFlightStyle.CoverPage,
    ) : Attached

    data class Content(
        override val route: ReaderRoute,
        val isClosing: Boolean = false,
    ) : Attached

    data class Suspended(
        override val route: ReaderRoute,
        val isCover: Boolean,
        val baseRegularStackSize: Int = 1,
        val flightStyle: CoverFlightStyle = CoverFlightStyle.CoverPage,
    ) : Attached

    val activeRoute: ReaderRoute?
        get() = when (this) {
            Closed -> null
            is Cover -> if (phase == CoverFlightPhase.Closing) null else route
            is Content -> if (isClosing) null else route
            is Suspended -> route
        }

    val visibleRoute: ReaderRoute?
        get() = (this as? Attached)?.route

    val isCoverFlightActive: Boolean
        get() = this is Cover && phase != CoverFlightPhase.Active

    val isCoverPresentation: Boolean
        get() = this is Cover || (this is Suspended && isCover)

    val activeCoverFlightStyle: CoverFlightStyle?
        get() = when (this) {
            is Cover -> flightStyle
            is Suspended -> if (isCover) flightStyle else null
            else -> null
        }

    val isInteractive: Boolean
        get() = (this is Cover && (phase == CoverFlightPhase.Opening || phase == CoverFlightPhase.Active)) ||
            (this is Content && !isClosing)
}

@Stable
internal class NavigationState(
    val stageController: AospStageTransitionController,
    val coverController: CoverTransitionController,
    val regularBackStack: NavBackStack<NavKey>,
    val readerBackStack: NavBackStack<NavKey>,
    private val readerTrackMetaState: MutableState<ReaderTrackMeta> = mutableStateOf(ReaderTrackMeta()),
    private val onActiveReaderBookIdChanged: (Long?) -> Unit = {},
    private val isTargetCoverReady: (Long) -> Boolean = { true },
) {
    private var trackMeta: ReaderTrackMeta
        get() = readerTrackMetaState.value
        set(value) {
            readerTrackMetaState.value = value
        }

    var readerStageState: ReaderStageState by mutableStateOf(ReaderStageState.Closed)
        private set

    val isReaderInCoverHost: Boolean get() = trackMeta.isCoverHost

    var activeCoverSourceSnapshot: CoverFlightSource? by mutableStateOf(null)
        private set

    private var activeReaderBookIdOverride: Long? = null

    private data class BookFlightPage(
        val bookId: Long,
        val chapter: Int,
        val precedingSheets: Int,
        val sheets: Int,
    )

    private var lastFlightPage by mutableStateOf<BookFlightPage?>(null)

    val isCoverFlightActive: Boolean get() = readerStageState.isCoverFlightActive
    val isCoverOpening: Boolean
        get() = (readerStageState as? ReaderStageState.Cover)?.phase == CoverFlightPhase.Opening
    val activeRoute: ReaderRoute? get() = readerStageState.activeRoute
    val visibleRoute: ReaderRoute? get() = readerStageState.visibleRoute
    val isReaderOpen: Boolean get() = readerStageState !is ReaderStageState.Closed
    val isCoverPresentation: Boolean get() = readerStageState.isCoverPresentation
    val activeCoverFlightStyle: CoverFlightStyle? get() = readerStageState.activeCoverFlightStyle
    val isBookOpen3DFlight: Boolean get() = activeCoverFlightStyle == CoverFlightStyle.BookOpen3D
    val isCoverPagePresentation: Boolean get() = isCoverPresentation && !isBookOpen3DFlight
    val isSuspendedUnderRegular: Boolean get() = readerStageState is ReaderStageState.Suspended
    val isCoverPredictiveSeeking: Boolean
        get() = (readerStageState as? ReaderStageState.Cover)?.phase == CoverFlightPhase.PredictiveBack
    val isReaderInteractive: Boolean get() = readerStageState.isInteractive

    init {
        val restoredRoute = readerBackStack.lastOrNull() as? ReaderRoute
        if (restoredRoute == null) {
            if (readerBackStack.isNotEmpty()) readerBackStack.clear()
            transitionReaderStage(ReaderStageState.Closed)
            coverController.snapClosed()
        } else {
            if (readerBackStack.size > 1) {
                readerBackStack.clear()
                readerBackStack.add(restoredRoute)
            }
            val isCoverHost = trackMeta.isCoverHost
            val isCover = isCoverHost && trackMeta.isCoverPresentation
            val flightStyle = trackMeta.flightStyle
            val restoredState = when {
                trackMeta.isSuspendedUnderRegular -> {
                    val maxValidBase = (regularBackStack.size - 1).coerceAtLeast(1)
                    val baseSize = trackMeta.suspendedBaseRegularStackSize
                        .takeIf { it > 0 }?.coerceIn(1, maxValidBase) ?: maxValidBase
                    ReaderStageState.Suspended(
                        route = restoredRoute,
                        isCover = isCover,
                        baseRegularStackSize = baseSize,
                        flightStyle = flightStyle,
                    )
                }
                isCover -> ReaderStageState.Cover(restoredRoute, CoverFlightPhase.Active, flightStyle)
                else -> ReaderStageState.Content(restoredRoute)
            }
            transitionReaderStage(restoredState, isCoverHost = isCoverHost)
            if (isCover) coverController.snapOpen() else coverController.snapClosed()
        }
    }

    val isReaderTransitioningOut: Boolean
        get() = when (val state = readerStageState) {
            ReaderStageState.Closed -> false
            is ReaderStageState.Suspended -> true
            is ReaderStageState.Cover -> state.phase == CoverFlightPhase.PredictiveBack ||
                state.phase == CoverFlightPhase.Closing ||
                stageController.isExiting(state.route.stageKey())
            is ReaderStageState.Content -> state.isClosing || stageController.isExiting(state.route.stageKey())
        }

    val isReaderTransitioning: Boolean
        get() = when (val state = readerStageState) {
            ReaderStageState.Closed -> false
            is ReaderStageState.Suspended -> true
            is ReaderStageState.Cover -> state.phase != CoverFlightPhase.Active ||
                stageController.isExiting(state.route.stageKey())
            is ReaderStageState.Content -> state.isClosing || stageController.isActive
        }

    val isMainScreenTopActive: Boolean
        get() = regularBackStack.size == 1 && regularBackStack.firstOrNull() == BookshelfRoute && (
            readerStageState is ReaderStageState.Closed ||
                (readerStageState as? ReaderStageState.Cover)?.phase == CoverFlightPhase.Closing
            )

    val isBackHandled: Boolean
        get() = (activeRoute != null && !isSuspendedUnderRegular) || regularBackStack.size > 1

    val visibleRegularRoutes: List<RegularRoute> by derivedStateOf {
        val stack = regularBackStack.filterIsInstance<RegularRoute>()
        val hasForegroundReader = visibleRoute != null && !isSuspendedUnderRegular
        val bKey = stageController.bottomKey
        val tKey = stageController.topKey
        when {
            hasForegroundReader && stageController.isActive && bKey != null ->
                listOfNotNull(stack.find { it.stageKey() == bKey } ?: stack.lastOrNull())
            hasForegroundReader && !isCoverFlightActive && !stageController.isActive -> emptyList()
            stageController.isActive && bKey != null && tKey != null ->
                listOfNotNull(
                    stack.find { it.stageKey() == bKey },
                    stack.find { it.stageKey() == tKey },
                ).distinctBy { it.stageKey() }
            else -> listOfNotNull(stack.lastOrNull())
        }
    }

    val mountedRegularRoutes: List<RegularRoute> by derivedStateOf {
        val root = regularBackStack.firstOrNull() as? RegularRoute
        val visible = visibleRegularRoutes
        if (root != null && visible.none { it == root }) listOf(root) + visible else visible
    }

    fun isOverlayRegularRoute(route: RegularRoute): Boolean {
        val suspended = readerStageState as? ReaderStageState.Suspended ?: return false
        return regularBackStack.indexOf(route) >= suspended.baseRegularStackSize
    }

    private fun transitionReaderStage(
        newState: ReaderStageState,
        isCoverHost: Boolean = trackMeta.isCoverHost,
        nextSessionId: Int = trackMeta.nextSessionId,
    ) {
        readerStageState = newState
        val nextMeta = ReaderTrackMeta.from(newState, isCoverHost, nextSessionId)
        if (trackMeta != nextMeta) trackMeta = nextMeta
    }

    private fun resumeSuspendedReader() {
        val current = readerStageState as? ReaderStageState.Suspended ?: return
        val next = if (current.isCover) {
            ReaderStageState.Cover(current.route, CoverFlightPhase.Active, current.flightStyle)
        } else {
            ReaderStageState.Content(current.route)
        }
        transitionReaderStage(next)
        onActiveReaderBookIdChanged(activeReaderBookIdOverride ?: current.route.bookId)
    }

    fun cleanupReaderRoute(readerRoute: ReaderRoute) {
        if (visibleRoute != readerRoute) return
        activeCoverSourceSnapshot = null
        activeReaderBookIdOverride = null
        readerBackStack.remove(readerRoute)
        transitionReaderStage(ReaderStageState.Closed)
        onActiveReaderBookIdChanged(null)
    }

    /**
     * 阅读器内原位切换至相邻书籍时同步活跃书目 ID；
     * 若偏离最初启动封面飞书的书籍，则主动解除封面宿主状态以确保退场走标准 AOSP 过渡动画。
     */
    fun onReaderActiveBookChanged(activeBookId: Long) {
        val currentRoute = visibleRoute ?: return
        activeReaderBookIdOverride = activeBookId
        if (!isSuspendedUnderRegular && !isReaderTransitioningOut) {
            onActiveReaderBookIdChanged(activeBookId)
        }
        if (activeBookId != currentRoute.bookId && isReaderInCoverHost) {
            activeCoverSourceSnapshot = null
            coverController.snapClosed()
            when (val current = readerStageState) {
                is ReaderStageState.Cover -> {
                    transitionReaderStage(ReaderStageState.Content(current.route), isCoverHost = false)
                }
                is ReaderStageState.Content -> {
                    transitionReaderStage(current, isCoverHost = false)
                }
                is ReaderStageState.Suspended -> {
                    transitionReaderStage(current.copy(isCover = false), isCoverHost = false)
                }
                ReaderStageState.Closed -> Unit
            }
        }
    }

    fun openOrFocusReaderBook(
        bookId: Long,
        context: StageTransitionContext,
    ) {
        val currentBookId = activeReaderBookIdOverride ?: visibleRoute?.bookId
        when (val current = readerStageState) {
            is ReaderStageState.Content -> {
                if (!current.isClosing && currentBookId == bookId) return
            }
            is ReaderStageState.Cover -> {
                if ((current.phase == CoverFlightPhase.Opening || current.phase == CoverFlightPhase.Active) &&
                    currentBookId == bookId
                ) {
                    return
                }
            }
            is ReaderStageState.Suspended -> {
                if (currentBookId == bookId) {
                    stageController.completePendingCloseNow()
                    stageController.reset()
                    while (regularBackStack.size > current.baseRegularStackSize) {
                        regularBackStack.removeAt(regularBackStack.lastIndex)
                    }
                    resumeSuspendedReader()
                    return
                }
            }
            ReaderStageState.Closed -> Unit
        }
        openReader(
            route = ReaderRoute(bookId = bookId, isOpeningAsCover = false),
            context = context,
        )
    }

    fun openReader(
        route: ReaderRoute,
        context: StageTransitionContext,
        coverSource: CoverFlightSource? = null,
    ) {
        coverController.snapClosed()
        stageController.completePendingCloseNow()
        stageController.reset()
        val openedFromBookDetail = regularBackStack.lastOrNull() is BookDetailRoute
        if (isSuspendedUnderRegular) {
            regularBackStack.find { it is BookDetailRoute }?.let { regularBackStack.remove(it) }
        }
        visibleRoute?.let(::cleanupReaderRoute)

        val useCoverPageHost = route.isOpeningAsCover && regularBackStack.size == 1
        val useBookOpen3DHost = !useCoverPageHost && coverSource != null
        val useCoverHost = useCoverPageHost || useBookOpen3DHost
        val flightStyle = if (useBookOpen3DHost) CoverFlightStyle.BookOpen3D else CoverFlightStyle.CoverPage
        val nextId = trackMeta.nextSessionId
        val sessionRoute = route.copy(sessionId = nextId, openedFromBookDetail = openedFromBookDetail)
        readerBackStack.clear()
        readerBackStack.add(sessionRoute)

        activeCoverSourceSnapshot = if (useCoverHost) coverSource else null
        activeReaderBookIdOverride = sessionRoute.bookId
        onActiveReaderBookIdChanged(sessionRoute.bookId)

        if (useCoverHost) {
            val opening = ReaderStageState.Cover(sessionRoute, CoverFlightPhase.Opening, flightStyle)
            transitionReaderStage(opening, isCoverHost = true, nextSessionId = nextId + 1)
            val openStiffness = if (useBookOpen3DHost) {
                BookCoverTransitionDefaults.BOOK_OPEN_SPRING_STIFFNESS
            } else {
                BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS
            }
            coverController.startOpening(
                needsComposeSettle = true,
                stiffness = openStiffness,
                isReadyToSettle = if (useCoverPageHost) {
                    { isTargetCoverReady(sessionRoute.bookId) }
                } else {
                    { true }
                },
            ) {
                if (readerStageState == opening) {
                    transitionReaderStage(ReaderStageState.Cover(sessionRoute, CoverFlightPhase.Active, flightStyle))
                }
            }
        } else {
            transitionReaderStage(ReaderStageState.Content(sessionRoute), isCoverHost = false, nextSessionId = nextId + 1)
            val previousTop = regularBackStack.lastOrNull() as? RegularRoute ?: return
            stageController.startForwardOpen(
                exitingBottomKey = previousTop.stageKey(),
                enteringTopKey = sessionRoute.stageKey(),
                context = context,
            )
        }
    }

    fun closeReaderByClick(context: StageTransitionContext) {
        if (stageController.isClosing) return
        when (val current = readerStageState) {
            is ReaderStageState.Cover -> {
                if (current.phase != CoverFlightPhase.Opening && current.phase != CoverFlightPhase.Active) return
                val readerRoute = current.route
                val closing = ReaderStageState.Cover(readerRoute, CoverFlightPhase.Closing, current.flightStyle)
                transitionReaderStage(closing)
                onActiveReaderBookIdChanged(null)
                val closeStiffness = if (current.flightStyle == CoverFlightStyle.BookOpen3D) {
                    BookCoverTransitionDefaults.BOOK_CLOSE_SPRING_STIFFNESS
                } else {
                    BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS
                }
                coverController.startClosing(stiffness = closeStiffness) {
                    if (readerStageState == closing) cleanupReaderRoute(readerRoute)
                }
            }
            is ReaderStageState.Content -> {
                if (current.isClosing) return
                val readerRoute = current.route
                val enteringBottom = regularBackStack.lastOrNull() as? RegularRoute ?: return
                val closing = ReaderStageState.Content(readerRoute, isClosing = true)
                transitionReaderStage(closing)
                onActiveReaderBookIdChanged(null)
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.stageKey(),
                    exitingTopKey = readerRoute.stageKey(),
                    context = context,
                    onFinished = {
                        if (readerStageState == closing) cleanupReaderRoute(readerRoute)
                    },
                )
            }
            else -> return
        }
    }

    fun navigateTo(
        route: AperireRoute,
        context: StageTransitionContext,
        coverSource: CoverFlightSource? = null,
    ) {
        stageController.completePendingCloseNow()
        when (route) {
            is ReaderRoute -> openReader(route, context, coverSource)
            is RegularRoute -> pushRegularRoute(route, context)
        }
    }

    fun suspendReaderAndNavigate(
        route: RegularRoute,
        context: StageTransitionContext,
    ) {
        stageController.completePendingCloseNow()
        val exitingReaderKey = when (val current = readerStageState) {
            is ReaderStageState.Cover -> when (current.phase) {
                CoverFlightPhase.Opening, CoverFlightPhase.Active -> {
                    coverController.snapOpen()
                    val baseSize = regularBackStack.count { it != route }.coerceAtLeast(1)
                    transitionReaderStage(
                        ReaderStageState.Suspended(
                            route = current.route,
                            isCover = true,
                            baseRegularStackSize = baseSize,
                            flightStyle = current.flightStyle,
                        ),
                    )
                    onActiveReaderBookIdChanged(null)
                    current.route.stageKey()
                }
                CoverFlightPhase.PredictiveBack -> return
                CoverFlightPhase.Closing -> null
            }
            is ReaderStageState.Content -> if (!current.isClosing) {
                val baseSize = regularBackStack.count { it != route }.coerceAtLeast(1)
                transitionReaderStage(ReaderStageState.Suspended(current.route, isCover = false, baseRegularStackSize = baseSize))
                onActiveReaderBookIdChanged(null)
                current.route.stageKey()
            } else null
            else -> null
        }
        pushRegularRoute(route, context, exitingKeyOverride = exitingReaderKey)
    }

    private fun pushRegularRoute(
        route: RegularRoute,
        context: StageTransitionContext,
        exitingKeyOverride: String? = null,
    ) {
        val previousTop = regularBackStack.lastOrNull() as? RegularRoute ?: return
        if (exitingKeyOverride == null && previousTop == route) return

        val suspended = readerStageState as? ReaderStageState.Suspended
        if (suspended != null && exitingKeyOverride == null) {
            val removedBelowBase = regularBackStack.withIndex().count { (idx, key) ->
                idx < suspended.baseRegularStackSize && key == route
            }
            if (removedBelowBase > 0) {
                transitionReaderStage(
                    suspended.copy(baseRegularStackSize = (suspended.baseRegularStackSize - removedBelowBase).coerceAtLeast(1))
                )
            }
        }
        regularBackStack.removeAll { it == route }
        regularBackStack.add(route)
        stageController.startForwardOpen(
            exitingBottomKey = exitingKeyOverride ?: previousTop.stageKey(),
            enteringTopKey = route.stageKey(),
            context = context,
        )
    }

    fun popBackStackByClick(context: StageTransitionContext) {
        if (stageController.isClosing) return
        when (val current = readerStageState) {
            is ReaderStageState.Suspended -> {
                if (regularBackStack.size <= 1) return
                val closingTop = regularBackStack.last() as? RegularRoute ?: return
                val popsToReader = regularBackStack.size <= current.baseRegularStackSize + 1
                val enteringKey = if (popsToReader) {
                    current.route.stageKey()
                } else {
                    (regularBackStack[regularBackStack.lastIndex - 1] as? RegularRoute)?.stageKey() ?: return
                }
                stageController.startBackwardClose(
                    enteringBottomKey = enteringKey,
                    exitingTopKey = closingTop.stageKey(),
                    context = context,
                    onFinished = {
                        regularBackStack.remove(closingTop)
                        if (popsToReader) resumeSuspendedReader()
                    },
                )
            }
            is ReaderStageState.Cover,
            is ReaderStageState.Content -> closeReaderByClick(context)
            ReaderStageState.Closed -> {
                if (regularBackStack.size <= 1) return
                val closingTop = regularBackStack.last() as? RegularRoute ?: return
                val enteringBottom = regularBackStack[regularBackStack.lastIndex - 1] as? RegularRoute ?: return
                stageController.startBackwardClose(
                    enteringBottomKey = enteringBottom.stageKey(),
                    exitingTopKey = closingTop.stageKey(),
                    context = context,
                    onFinished = { regularBackStack.remove(closingTop) },
                )
            }
        }
    }

    fun replaceRootWithBookshelf(targetRoute: RegularRoute? = null) {
        stageController.completePendingCloseNow()
        stageController.reset()
        regularBackStack.clear()
        regularBackStack.add(BookshelfRoute)
        if (targetRoute != null && targetRoute != BookshelfRoute) {
            regularBackStack.add(targetRoute)
        }
    }

    fun popToBookshelfRoot(context: StageTransitionContext) {
        if (stageController.isClosing) return
        val root = regularBackStack.firstOrNull() as? RegularRoute ?: return
        visibleRoute?.let {
            coverController.snapClosed()
            cleanupReaderRoute(it)
        }
        if (regularBackStack.size <= 1) return
        val closingTop = regularBackStack.last() as? RegularRoute ?: return
        regularBackStack.subList(1, regularBackStack.lastIndex).toList().forEach { regularBackStack.remove(it) }
        stageController.startBackwardClose(
            enteringBottomKey = root.stageKey(),
            exitingTopKey = closingTop.stageKey(),
            context = context,
            onFinished = { regularBackStack.remove(closingTop) },
        )
    }

    fun bookOpenSheetCount(bookId: Long, initialChapter: Int?): Int {
        val page = lastFlightPage
        val openingChapter = if (isCoverOpening) initialChapter else null
        if (page?.bookId == bookId && (openingChapter == null || page.chapter == openingChapter)) {
            return page.sheets
        }
        return (initialChapter ?: 1).coerceIn(1, BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS)
    }

    fun onReaderPageChanged(state: ReaderUiState, cachedPages: (Int) -> Int?) {
        val book = state.book ?: return
        if (!isReaderInCoverHost || book.id != visibleRoute?.bookId) return
        val chapter = state.currentChapterIndex
        val isCover = state.isCurrentChapterCover
        val awaitingPagination = !isCover && state.totalPages == 0 && state.currentChapterProgress > 0f
        val previous = lastFlightPage?.takeIf { it.bookId == book.id && it.chapter == chapter }
        if (!awaitingPagination || previous == null) {
            val preceding = previous?.precedingSheets ?: countPrecedingBookSheets(chapter, state::isChapterCover, cachedPages)
            val limit = BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS
            val sheets = if (isCover) 0 else (preceding + state.currentPage.coerceIn(1, limit)).coerceAtMost(limit)
            lastFlightPage = BookFlightPage(book.id, chapter, preceding, sheets)
        }
        onCoverChapterChanged(isCover)
    }

    fun onCoverChapterChanged(isCover: Boolean) {
        if (!isReaderInCoverHost) return
        val current = readerStageState
        val style = if (isCover) CoverFlightStyle.CoverPage else CoverFlightStyle.BookOpen3D
        val route = when (current) {
            is ReaderStageState.Cover -> {
                if (current.flightStyle == style) return
                if (current.phase != CoverFlightPhase.Opening && current.phase != CoverFlightPhase.Active) return
                current.route
            }
            is ReaderStageState.Content -> if (!current.isClosing) current.route else return
            else -> return
        }
        transitionReaderStage(ReaderStageState.Cover(route, CoverFlightPhase.Active, style))
        coverController.snapOpen()
    }

    internal fun beginPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? = when {
        activeRoute != null && !isSuspendedUnderRegular ->
            beginReaderPredictiveBack(size, density, isRtl, cornerRadius, darkTheme)
        regularBackStack.size > 1 ->
            beginRegularPredictiveBack(size, density, isRtl, cornerRadius, darkTheme)
        else -> null
    }

    internal fun beginReaderPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? {
        stageController.completePendingCloseNow()
        val enteringBottom = regularBackStack.lastOrNull() as? RegularRoute ?: return null
        val fallbackContext = StageTransitionContext(size.width.toFloat(), darkTheme, isRtl, density)
        return when (val current = readerStageState) {
            is ReaderStageState.Cover -> {
                if (current.phase != CoverFlightPhase.Opening && current.phase != CoverFlightPhase.Active) return null
                val readerRoute = current.route
                val flightStyle = current.flightStyle
                val isBookOpen3D = flightStyle == CoverFlightStyle.BookOpen3D
                val predictive = ReaderStageState.Cover(readerRoute, CoverFlightPhase.PredictiveBack, flightStyle)
                coverController.beginPredictiveBack()
                transitionReaderStage(predictive)
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(event: NavigationEvent) = coverController.updatePredictiveBack(event.progress)

                    override fun onCommit() {
                        if (readerStageState != predictive) return
                        val closing = ReaderStageState.Cover(readerRoute, CoverFlightPhase.Closing, flightStyle)
                        transitionReaderStage(closing)
                        onActiveReaderBookIdChanged(null)
                        val closeStiffness = if (isBookOpen3D) {
                            BookCoverTransitionDefaults.BOOK_CLOSE_SPRING_STIFFNESS
                        } else {
                            BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS
                        }
                        coverController.commitPredictiveBack(stiffness = closeStiffness) {
                            if (readerStageState == closing) cleanupReaderRoute(readerRoute)
                        }
                    }

                    override fun onCancel() {
                        if (readerStageState != predictive) return
                        val opening = ReaderStageState.Cover(readerRoute, CoverFlightPhase.Opening, flightStyle)
                        transitionReaderStage(opening)
                        val openStiffness = if (isBookOpen3D) {
                            BookCoverTransitionDefaults.BOOK_OPEN_SPRING_STIFFNESS
                        } else {
                            BookCoverTransitionDefaults.STATE_SPRING_STIFFNESS
                        }
                        coverController.cancelPredictiveBack(
                            stiffness = openStiffness,
                            isReadyToSettle = if (isBookOpen3D) {
                                { true }
                            } else {
                                { isTargetCoverReady(readerRoute.bookId) }
                            },
                        ) {
                            if (readerStageState == opening) {
                                transitionReaderStage(ReaderStageState.Cover(readerRoute, CoverFlightPhase.Active, flightStyle))
                            }
                        }
                    }
                }
            }
            is ReaderStageState.Content -> {
                if (current.isClosing) return null
                val readerRoute = current.route
                val stageSession = stageController.createPredictiveBackSession(
                    enteringBottomKey = enteringBottom.stageKey(),
                    closingTopKey = readerRoute.stageKey(),
                    size = size,
                    density = density,
                    cornerRadius = cornerRadius,
                    darkTheme = darkTheme,
                    onCommitted = { if (visibleRoute == readerRoute) cleanupReaderRoute(readerRoute) },
                    onClickFallback = { closeReaderByClick(fallbackContext) },
                )
                object : AospStageTransitionController.PredictiveBackGestureSession {
                    override fun onProgress(event: NavigationEvent) = stageSession.onProgress(event)
                    override fun onCommit() {
                        stageSession.onCommit()
                        if (readerStageState == ReaderStageState.Content(readerRoute) && stageController.isClosing) {
                            transitionReaderStage(ReaderStageState.Content(readerRoute, isClosing = true))
                            onActiveReaderBookIdChanged(null)
                        }
                    }
                    override fun onCancel() = stageSession.onCancel()
                }
            }
            else -> null
        }
    }

    internal fun beginRegularPredictiveBack(
        size: IntSize,
        density: Float,
        isRtl: Boolean,
        cornerRadius: Float,
        darkTheme: Boolean,
    ): AospStageTransitionController.PredictiveBackGestureSession? {
        stageController.completePendingCloseNow()
        val stackSnapshot = regularBackStack.filterIsInstance<RegularRoute>()
        if (stackSnapshot.size <= 1) return null
        val closingRoute = stackSnapshot.last()
        val suspended = readerStageState as? ReaderStageState.Suspended
        val popsToReader = suspended != null && stackSnapshot.size <= suspended.baseRegularStackSize + 1
        val enteringBottomKey = if (popsToReader) {
            suspended.route.stageKey()
        } else {
            stackSnapshot[stackSnapshot.lastIndex - 1].stageKey()
        }
        val fallbackContext = StageTransitionContext(size.width.toFloat(), darkTheme, isRtl, density)
        return stageController.createPredictiveBackSession(
            enteringBottomKey = enteringBottomKey,
            closingTopKey = closingRoute.stageKey(),
            size = size,
            density = density,
            cornerRadius = cornerRadius,
            darkTheme = darkTheme,
            onCommitted = {
                regularBackStack.remove(closingRoute)
                if (popsToReader) resumeSuspendedReader()
            },
            onClickFallback = { popBackStackByClick(fallbackContext) },
        )
    }

    fun disposeAll() {
        coverController.cancel()
        stageController.reset()
        // disposeAll 可能在配置变更时触发，不得清空 Nav3 托管的持久化栈与 trackMeta。
        readerStageState = ReaderStageState.Closed
    }
}

// endregion

// region 3. Route Entry Definitions

private fun EntryProviderScope<NavKey>.libraryEntries(
    application: Application,
    bookshelfViewModel: BookshelfViewModel,
    historyViewModel: HistoryViewModel,
    discoverViewModel: DiscoverViewModel,
    navigator: NavigationState,
    coverController: CoverTransitionController,
    isMainScreenTopActiveProvider: () -> Boolean,
    onMainAction: (MainNavAction) -> Unit,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
    onSearchBookshelfByEntity: (BookshelfSearchEntityFilter) -> Unit,
) {
    entry<BookshelfRoute> {
        MainScreen(
            onAction = onMainAction,
            bookshelfViewModel = bookshelfViewModel,
            historyViewModel = historyViewModel,
            discoverViewModel = discoverViewModel,
            isTopActiveProvider = isMainScreenTopActiveProvider,
            mainScreenAlphaProvider = {
                if (navigator.isReaderInCoverHost && navigator.isCoverPagePresentation) coverController.mainScreenAlpha else 1f
            },
            navBarHideProgressProvider = {
                if (navigator.isReaderInCoverHost && navigator.isCoverPagePresentation) coverController.navBarHideProgress else 0f
            },
        )
    }

    entry<BookshelfImportRoute> {
        val importViewModel: BookImportViewModel = viewModel()
        BookImportScreen(
            viewModel = importViewModel,
            onBack = popBackStack,
            onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
            onOpenTransfers = { navigateTo(TransfersRoute) },
        )
    }

    entry<TransfersRoute> {
        TransfersScreen(
            onBack = popBackStack,
            onOpenBook = { bookId -> navigateTo(ReaderRoute(bookId)) },
            onOpenBookDetail = { bookId -> navigateTo(BookDetailRoute(bookId)) },
        )
    }

    entry<ReadingStatsRoute> {
        ReadingStatsScreen(
            viewModel = historyViewModel,
            onBack = popBackStack,
            onOpenBookDetail = { bookId -> navigateTo(BookDetailRoute(bookId)) },
        )
    }

    entry<BookDetailRoute> { route ->
        val bookshelfSnapshot = remember(route.bookId, route.categoryKey) {
            bookshelfViewModel.uiState.value
        }
        val initialBook = remember(route.bookId, bookshelfSnapshot) {
            bookshelfSnapshot.books.firstOrNull { it.id == route.bookId }
        }
        val initialProgress = remember(route.bookId, bookshelfSnapshot) {
            bookshelfSnapshot.readingProgressMap[route.bookId]
        }
        val initialCategoryBookIds = remember(route.categoryKey, bookshelfSnapshot) {
            route.categoryKey?.let { key ->
                bookshelfSnapshot.categoryPages[key]?.books?.mapTo(HashSet()) { it.id }
            }
        }
        val detailViewModel: BookDetailViewModel = viewModel(
            key = "BookDetailViewModel_${route.bookId}_${route.categoryKey.orEmpty()}",
            factory = BookDetailViewModel.provideFactory(
                application = application,
                bookId = route.bookId,
                bookshelfCategoryKey = route.categoryKey,
                initialBook = initialBook,
                initialProgress = initialProgress,
                initialAllBooks = bookshelfSnapshot.books.takeIf { it.isNotEmpty() },
                initialReadingProgressMap = bookshelfSnapshot.readingProgressMap.takeIf { it.isNotEmpty() },
                initialCategoryBookIds = initialCategoryBookIds,
            ),
        )
        val routeStageKey = remember(route) { route.stageKey() }
        val isEnteringTransitionProvider = remember(navigator, routeStageKey) {
            { navigator.stageController.isEntering(routeStageKey) }
        }
        BookDetailScreen(
            viewModel = detailViewModel,
            onBack = popBackStack,
            onOpenReader = { bookId, chapterIndex, targetAnchor ->
                navigateTo(
                    ReaderRoute(
                        bookId = bookId,
                        initialChapterIndex = chapterIndex,
                        initialAnchor = targetAnchor,
                        categoryKey = route.categoryKey,
                    )
                )
            },
            onSearchByEntity = onSearchBookshelfByEntity,
            onOpenTransfers = { navigateTo(TransfersRoute) },
            onOpenAccounts = { navigateTo(AccountsSettingsRoute) },
            onOpenDiscoverWorkDetail = { extId, workId, title ->
                navigateTo(DiscoverWorkDetailRoute(extId, workId, title))
            },
            onEditMetadata = { bookId -> navigateTo(BookMetadataEditorRoute(bookId)) },
            isEnteringTransitionProvider = isEnteringTransitionProvider,
        )
    }

    entry<BookMetadataEditorRoute> { route ->
        val bookshelfSnapshot = remember(route.bookId) {
            bookshelfViewModel.uiState.value
        }
        val initialBook = remember(route.bookId, bookshelfSnapshot) {
            bookshelfSnapshot.books.firstOrNull { it.id == route.bookId }
        }
        val editorViewModel: BookMetadataEditorViewModel = viewModel(
            key = "BookMetadataEditorViewModel_${route.bookId}",
            factory = BookMetadataEditorViewModel.provideFactory(
                application = application,
                bookId = route.bookId,
                initialBook = initialBook,
                initialAllBooks = bookshelfSnapshot.books.takeIf { it.isNotEmpty() },
            ),
        )
        BookMetadataEditorScreen(
            viewModel = editorViewModel,
            onBack = popBackStack,
        )
    }
}

private fun EntryProviderScope<NavKey>.discoverEntries(
    application: Application,
    discoverViewModel: DiscoverViewModel,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
    onSearchDiscoverTag: (String, ClickableTag) -> Unit,
) {
    entry<DiscoverWorkDetailRoute> { route ->
        val detailViewModel: DiscoverWorkDetailViewModel = viewModel(
            key = "DiscoverWorkDetail_${route.extensionId}_${route.workId}",
            factory = DiscoverWorkDetailViewModel.provideFactory(
                application = application,
                extensionId = route.extensionId,
                workId = route.workId,
                initialTitle = route.initialTitle,
            ),
        )
        DiscoverWorkDetailScreen(
            viewModel = detailViewModel,
            onBack = popBackStack,
            onOpenBook = { bookId -> navigateTo(ReaderRoute(bookId)) },
            onOpenOnlineReader = { extId, workId, chapterId, workTitle ->
                navigateTo(
                    ReaderRoute(
                        bookId = 0L,
                        onlineExtensionId = extId,
                        onlineWorkId = workId,
                        onlineChapterId = chapterId,
                        onlineInitialTitle = workTitle,
                    )
                )
            },
            onOpenTransfers = { navigateTo(TransfersRoute) },
            onOpenAuthor = { extId, authorId, authorName ->
                navigateTo(DiscoverAuthorRoute(extId, authorId, authorName))
            },
            onSearchTag = onSearchDiscoverTag,
        )
    }

    entry<DiscoverAuthorRoute> { route ->
        val authorViewModel: DiscoverAuthorViewModel = viewModel(
            key = "DiscoverAuthor_${route.extensionId}_${route.authorId}",
            factory = DiscoverAuthorViewModel.provideFactory(
                application = application,
                extensionId = route.extensionId,
                authorId = route.authorId,
                initialAuthorName = route.initialAuthorName,
            ),
        )
        DiscoverAuthorScreen(
            viewModel = authorViewModel,
            onBack = popBackStack,
            onOpenWorkDetail = { extId, workId, title ->
                navigateTo(DiscoverWorkDetailRoute(extId, workId, title))
            },
        )
    }

    entry<ExtensionLoginRoute> { route ->
        val loginViewModel: ExtensionLoginViewModel = viewModel(
            key = "ExtensionLogin_${route.extensionId}",
            factory = ExtensionLoginViewModel.provideFactory(
                application = application,
                extensionId = route.extensionId,
            ),
        )
        ExtensionLoginScreen(
            viewModel = loginViewModel,
            onBack = popBackStack,
        )
    }
}

private fun EntryProviderScope<NavKey>.settingsEntries(
    topBarTransferAction: @Composable RowScope.() -> Unit,
    appearanceSettingsProvider: () -> AppearanceSettings,
    navigateTo: (AperireRoute) -> Unit,
    popBackStack: () -> Unit,
) {
    settingsEntry<AppearanceSettingsRoute>(topBarTransferAction) {
        AppearanceSettingsScreen(
            viewModel = viewModel<AppearanceSettingsViewModel>(),
            onBack = popBackStack,
            onNavigateToPalettePreview = { navigateTo(PalettePreviewRoute) },
        )
    }
    settingsEntry<PalettePreviewRoute>(topBarTransferAction) {
        PalettePreviewScreen(settings = appearanceSettingsProvider(), onBack = popBackStack)
    }
    settingsEntry<BookshelfSettingsRoute>(topBarTransferAction) {
        BookshelfSettingsScreen(
            viewModel = viewModel<BookshelfSettingsViewModel>(),
            onBack = popBackStack,
            onNavigateToCategoryManagement = { navigateTo(CategoryManagementRoute) },
            onNavigateToGroupAliasManagement = { navigateTo(GroupAliasManagementRoute) },
        )
    }
    settingsEntry<CategoryManagementRoute>(topBarTransferAction) {
        CategoryManagementScreen(viewModel = viewModel<CategoryManagementViewModel>(), onBack = popBackStack)
    }
    settingsEntry<GroupAliasManagementRoute>(topBarTransferAction) {
        GroupAliasManagementScreen(viewModel = viewModel<GroupAliasManagementViewModel>(), onBack = popBackStack)
    }
    settingsEntry<StorageSettingsRoute>(topBarTransferAction) {
        StorageSettingsScreen(onBack = popBackStack)
    }
    settingsEntry<BookManagementSettingsRoute>(topBarTransferAction) {
        BookManagementSettingsScreen(
            viewModel = viewModel<BookManagementSettingsViewModel>(),
            onBack = popBackStack,
            onNavigateToImport = { navigateTo(BookshelfImportRoute) },
            onNavigateToAccounts = { navigateTo(AccountsSettingsRoute) },
            onNavigateToExtensions = { navigateTo(ExtensionManagementRoute) },
        )
    }
    settingsEntry<ExtensionManagementRoute>(topBarTransferAction) {
        ExtensionManagementScreen(
            viewModel = viewModel<ExtensionManagementViewModel>(),
            onBack = popBackStack,
            onOpenExtensionDetail = { extId -> navigateTo(ExtensionDetailRoute(extId)) },
        )
    }
    settingsEntry<ExtensionDetailRoute>(topBarTransferAction) { route ->
        val app = LocalContext.current.applicationContext as Application
        val detailViewModel: ExtensionDetailViewModel = viewModel(
            key = "ExtensionDetail_${route.extensionId}",
            factory = ExtensionDetailViewModel.provideFactory(
                application = app,
                extensionId = route.extensionId,
            ),
        )
        ExtensionDetailScreen(
            viewModel = detailViewModel,
            onBack = popBackStack,
            onOpenExtensionLogin = { extId -> navigateTo(ExtensionLoginRoute(extId)) },
        )
    }
    settingsEntry<ReaderSettingsRoute>(topBarTransferAction) {
        ReaderSettingsScreen(
            onBack = popBackStack,
            onNavigateToCustomCss = { navigateTo(CustomCssEditorRoute) },
            onNavigateToFontSettings = { navigateTo(ReaderFontSettingsRoute) },
        )
    }
    settingsEntry<CustomCssEditorRoute>(topBarTransferAction) {
        CustomCssEditorScreen(onBack = popBackStack)
    }
    settingsEntry<ReaderFontSettingsRoute>(topBarTransferAction) {
        ReaderFontSettingsScreen(onBack = popBackStack)
    }
    settingsEntry<AboutSettingsRoute>(topBarTransferAction) {
        AboutSettingsScreen(
            onBack = popBackStack,
            onNavigateToLicenses = { navigateTo(LicensesRoute) },
            onNavigateToDeveloperOptions = { navigateTo(DeveloperOptionsRoute) },
        )
    }
    settingsEntry<DeveloperOptionsRoute>(topBarTransferAction) {
        DeveloperOptionsScreen(
            onBack = popBackStack,
            onNavigateToDiagnosticLogs = { navigateTo(DiagnosticLogsRoute) },
            onNavigateToOnboarding = { navigateTo(OnboardingRoute) },
        )
    }
    settingsEntry<DiagnosticLogsRoute>(topBarTransferAction) {
        DiagnosticLogsScreen(onBack = popBackStack)
    }
    settingsEntry<LicensesRoute>(topBarTransferAction) {
        LicensesScreen(onBack = popBackStack)
    }
    settingsEntry<AccountsSettingsRoute>(topBarTransferAction) {
        AccountsSettingsScreen(viewModel = viewModel<AccountsSettingsViewModel>(), onBack = popBackStack)
    }
}

private fun EntryProviderScope<NavKey>.readerEntry(
    application: Application,
    navigator: NavigationState,
    coverController: CoverTransitionController,
    transitionContextProvider: () -> StageTransitionContext,
    onInitialContentReady: () -> Unit,
) {
    entry<ReaderRoute> { route ->
        val readerViewModelKey = buildString {
            append("ReaderViewModel_${route.bookId}_")
            append("${route.onlineExtensionId.orEmpty()}_${route.onlineWorkId.orEmpty()}_")
            append("${route.onlineChapterId.orEmpty()}_${route.initialChapterIndex}_${route.initialAnchor.orEmpty()}_")
            append("${route.categoryKey.orEmpty()}_${route.sessionId}")
        }
        val readerViewModel: ReaderViewModel = viewModel(
            key = readerViewModelKey,
            factory = ReaderViewModel.provideFactory(
                application = application,
                bookId = route.bookId,
                initialChapterIndex = route.initialChapterIndex,
                initialAnchor = route.initialAnchor,
                bookshelfCategoryKey = route.categoryKey,
                onlineExtensionId = route.onlineExtensionId,
                onlineWorkId = route.onlineWorkId,
                onlineChapterId = route.onlineChapterId,
                onlineInitialTitle = route.onlineInitialTitle.takeIf { it.isNotBlank() },
            ),
        )
        val isCoverHost = navigator.isReaderInCoverHost
        ReaderScreen(
            viewModel = readerViewModel,
            isOpeningAsCover = route.isOpeningAsCover,
            onBack = { navigator.closeReaderByClick(transitionContextProvider()) },
            onNavigateToBookDetail = { bookId ->
                navigator.suspendReaderAndNavigate(
                    BookDetailRoute(bookId, route.categoryKey),
                    transitionContextProvider(),
                )
            },
            onNavigateToDiscoverWorkDetail = { extId, workId ->
                navigator.suspendReaderAndNavigate(
                    DiscoverWorkDetailRoute(extId, workId),
                    transitionContextProvider(),
                )
            },
            onOpenExtensionLogin = { extId ->
                navigator.suspendReaderAndNavigate(
                    ExtensionLoginRoute(extId),
                    transitionContextProvider(),
                )
            },
            onActiveBookChange = navigator::onReaderActiveBookChanged,
            onNavigateToCustomCss = {
                navigator.suspendReaderAndNavigate(CustomCssEditorRoute, transitionContextProvider())
            },
            onNavigateToFontSettings = {
                navigator.suspendReaderAndNavigate(ReaderFontSettingsRoute, transitionContextProvider())
            },
            coverBackdropAlphaProvider = {
                if (isCoverHost && navigator.isCoverPagePresentation) coverController.readerBackdropAlpha else 1f
            },
            coverBlurAlphaProvider = {
                if (isCoverHost && navigator.isCoverPagePresentation) coverController.coverBlurAlpha else 1f
            },
            isCoverFlightActive = isCoverHost && navigator.isCoverPagePresentation && navigator.isCoverFlightActive,
            isTransitionTargetVisible = !navigator.isReaderTransitioningOut && !navigator.isSuspendedUnderRegular,
            isParentTransitioning = navigator.isReaderTransitioning,
            onReaderPageChange = { navigator.onReaderPageChanged(it, readerViewModel::cachedChapterPageCount) },
            appDarkTheme = transitionContextProvider().darkTheme,
            onInitialContentReady = onInitialContentReady,
        )
    }
}

private inline fun <reified T : RegularRoute> EntryProviderScope<NavKey>.settingsEntry(
    noinline topBarTransferAction: @Composable RowScope.() -> Unit,
    noinline content: @Composable (T) -> Unit,
) {
    entry<T> { route ->
        CompositionLocalProvider(LocalScaffoldTopBarLeadingAction provides topBarTransferAction) {
            content(route)
        }
    }
}

// endregion
