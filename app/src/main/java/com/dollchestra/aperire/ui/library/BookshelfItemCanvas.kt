package com.dollchestra.aperire.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGridTitleDisplay
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfListDensity
import com.dollchestra.aperire.domain.library.BookshelfListProgressStyle
import com.dollchestra.aperire.domain.library.BookshelfListStyle
import com.dollchestra.aperire.domain.library.BookshelfRoamArrangement
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.RoamBookBand
import com.dollchestra.aperire.domain.library.RoamCoverColor
import com.dollchestra.aperire.domain.library.RoamFieldConfig
import com.dollchestra.aperire.domain.library.RoamSpatialField
import com.dollchestra.aperire.domain.library.createRoamSpatialField
import com.dollchestra.aperire.ui.components.resolveDisplayTitle
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollerOverlay
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopEffect
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollItemKind
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.headerFeatherScrollOffsetPx
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyGridFastScrollState
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyListFastScrollState
import com.dollchestra.aperire.ui.designsystem.kit.scrollToTopSmoothly
import com.dollchestra.aperire.ui.components.book.BookCard
import com.dollchestra.aperire.ui.components.book.BookCardDefaults
import com.dollchestra.aperire.ui.components.book.BookCardStyle
import com.dollchestra.aperire.ui.components.book.BookGroupCard
import com.dollchestra.aperire.ui.components.book.BookGroupOverlayState
import com.dollchestra.aperire.ui.components.book.BookGroupSelection
import com.dollchestra.aperire.ui.components.book.LocalBookCoverTextMeasurer
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import java.io.File
import kotlin.math.roundToInt
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.sin

private val BOOKSHELF_GRID_ITEM_SPACING = 12.dp

private const val BOOKSHELF_TOP_ANCHOR_KEY = "_bookshelf_top_anchor"

private const val BOOKSHELF_REVEAL_COS = 0.5f
private const val BOOKSHELF_REVEAL_SIN = 0.8660254f
private const val BOOKSHELF_REVEAL_FEATHER_RATIO = 0.22f
private const val BOOKSHELF_REVEAL_BEAM_TRAIL_RATIO = 0.06f
private const val BOOKSHELF_REVEAL_BEAM_LEAD_RATIO = 0.05f
private const val BOOKSHELF_SHIMMER_DURATION_MS = 1100
private const val BOOKSHELF_SHIMMER_BAND_RATIO = 0.42f

// region 1. Bookshelf Pages & Unified Item Canvas

private class RoamSpatialFieldCache {
    var books: List<Book>? = null
    var bands: List<RoamBookBand>? = null
    var sortOrder: BookshelfSortOrder? = null
    var arrangement: BookshelfRoamArrangement? = null
    var canvasMode: BookshelfRoamCanvasMode? = null
    var seed: Long = Long.MIN_VALUE
    var coverColors: Map<Long, RoamCoverColor>? = null
    var field: RoamSpatialField? = null

    fun resolve(
        targetBooks: List<Book>,
        targetBands: List<RoamBookBand>,
        targetSortOrder: BookshelfSortOrder,
        targetArrangement: BookshelfRoamArrangement,
        targetCanvasMode: BookshelfRoamCanvasMode,
        targetSeed: Long,
        targetCoverColors: Map<Long, RoamCoverColor> = emptyMap(),
    ): RoamSpatialField {
        val cached = field
        if (cached != null &&
            matches(
                targetBooks = targetBooks,
                targetBands = targetBands,
                targetSortOrder = targetSortOrder,
                targetArrangement = targetArrangement,
                targetCanvasMode = targetCanvasMode,
                targetSeed = targetSeed,
                targetCoverColors = targetCoverColors,
            )
        ) {
            return cached
        }
        return createRoamSpatialField(
            RoamFieldConfig(
                books = targetBooks,
                bands = targetBands,
                sortOrder = targetSortOrder,
                seed = targetSeed,
                arrangement = targetArrangement,
                canvasMode = targetCanvasMode,
                coverColors = targetCoverColors,
            )
        ).also {
            books = targetBooks
            bands = targetBands
            sortOrder = targetSortOrder
            arrangement = targetArrangement
            canvasMode = targetCanvasMode
            seed = targetSeed
            coverColors = targetCoverColors
            field = it
        }
    }

    private fun matches(
        targetBooks: List<Book>,
        targetBands: List<RoamBookBand>,
        targetSortOrder: BookshelfSortOrder,
        targetArrangement: BookshelfRoamArrangement,
        targetCanvasMode: BookshelfRoamCanvasMode,
        targetSeed: Long,
        targetCoverColors: Map<Long, RoamCoverColor>,
    ): Boolean {
        if (books !== targetBooks || bands !== targetBands) return false
        if (sortOrder != targetSortOrder || arrangement != targetArrangement || canvasMode != targetCanvasMode) {
            return false
        }
        if (targetArrangement == BookshelfRoamArrangement.CoverHue && coverColors !== targetCoverColors) {
            return false
        }
        return seed == targetSeed
    }
}

private const val VIEW_MODE_EXIT_FADE_MS = 110
private const val VIEW_MODE_EXIT_SCALE_MS = 120
private const val VIEW_MODE_ENTER_DELAY_MS = 30
private const val VIEW_MODE_ENTER_FADE_MS = 220
private const val VIEW_MODE_ENTER_INITIAL_SCALE = 0.965f
private const val VIEW_MODE_EXIT_TARGET_SCALE = 0.975f
private val VIEW_MODE_SCALE_ENTER_SPRING = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 480f,
)

private class BookshelfLayerScrollStates(
    val gridState: LazyGridState,
    val listState: LazyListState,
    val featherScrollOffsetProvider: () -> Float,
)

@Composable
private fun rememberBookshelfLayerScrollStates(
    viewMode: BookshelfViewMode,
    listColumns: Int,
    isInitialDataLoaded: Boolean,
    scrollToTopEnabled: Boolean,
    listTopAnchorHeightPx: Float,
    scrollToTopController: AperireDockScrollToTopController?,
): BookshelfLayerScrollStates {
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    val currentViewMode by rememberUpdatedState(viewMode)
    val currentListColumns by rememberUpdatedState(listColumns)
    val currentInitialDataLoaded by rememberUpdatedState(isInitialDataLoaded)
    val usesGridContainer = viewMode == BookshelfViewMode.Grid || listColumns > 1

    AperireDockScrollToTopEffect(
        controller = scrollToTopController,
        gridState = gridState,
        enabled = scrollToTopEnabled && usesGridContainer,
        hasZeroHeightTopAnchor = true,
    )
    AperireDockScrollToTopEffect(
        controller = scrollToTopController,
        listState = listState,
        enabled = scrollToTopEnabled && !usesGridContainer,
        topAnchorHeightPx = listTopAnchorHeightPx,
    )
    val featherScrollOffsetProvider = remember(gridState, listState) {
        {
            if (!currentInitialDataLoaded) 0f
            else if (currentViewMode == BookshelfViewMode.Grid || currentListColumns > 1) gridState.headerFeatherScrollOffsetPx()
            else listState.headerFeatherScrollOffsetPx()
        }
    }
    return remember(gridState, listState, featherScrollOffsetProvider) {
        BookshelfLayerScrollStates(
            gridState = gridState,
            listState = listState,
            featherScrollOffsetProvider = featherScrollOffsetProvider,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookshelfGroupDetailLayer(
    items: List<BookshelfDisplayItem>,
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    listColumns: Int,
    cardStyle: BookCardStyle,
    fastScrollMode: BookshelfFastScrollMode,
    isLayerActive: Boolean,
    isInitialDataLoaded: Boolean,
    isRefreshing: Boolean,
    isRefreshEnabled: Boolean,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    selection: BookshelfSelectionController,
    contentPadding: PaddingValues,
    topBarBottomDp: Dp,
    topBarHeightPx: Int,
    listTopAnchorHeightPx: Float,
    scrollToTopController: AperireDockScrollToTopController?,
    dismissKeyboardOnScroll: NestedScrollConnection,
    onRefresh: () -> Unit,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onGroupClick: ((BookGroup) -> Unit)?,
    allowGroupSelection: Boolean,
) {
    val pullRefreshState = rememberPullToRefreshState()
    val scrollStates = rememberBookshelfLayerScrollStates(
        viewMode = viewMode,
        listColumns = listColumns,
        isInitialDataLoaded = isInitialDataLoaded,
        scrollToTopEnabled = isLayerActive,
        listTopAnchorHeightPx = listTopAnchorHeightPx,
        scrollToTopController = scrollToTopController,
    )
    val topBarHeightPxProvider = remember(topBarHeightPx) { { topBarHeightPx } }

    Box(modifier = Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = pullRefreshState,
            enabled = isLayerActive && isRefreshEnabled,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topBarBottomDp)
                )
            },
            modifier = Modifier.fillMaxSize()
        ) {
            BookshelfItemCanvas(
                items = items,
                viewMode = viewMode,
                gridColumns = gridColumns,
                listColumns = listColumns,
                cardStyle = cardStyle,
                fastScrollMode = fastScrollMode,
                isPageActive = isLayerActive,
                fastScrollerEnabled = isLayerActive,
                readingProgressMap = readingProgressMap,
                uploadingBookProgressMap = uploadingBookProgressMap,
                unreadUpdateBookUuids = unreadUpdateBookUuids,
                selection = selection,
                contentPadding = contentPadding,
                gridState = scrollStates.gridState,
                listState = scrollStates.listState,
                onBookClick = onBookClick,
                onGroupClick = onGroupClick,
                allowGroupSelection = allowGroupSelection,
                modifier = Modifier.nestedScroll(dismissKeyboardOnScroll),
                scrollContainerModifier = Modifier.aperireTopEdgeFade(
                    scrollOffsetPxProvider = scrollStates.featherScrollOffsetProvider,
                    headerHeightPxProvider = topBarHeightPxProvider,
                )
            )
        }
    }
}

@Composable
internal fun BookshelfCategoryPage(
    category: BookshelfCategory,
    pageData: BookshelfCategoryPageData,
    adaptiveColumns: Int,
    listColumns: Int,
    isCurrentPage: Boolean,
    isMasterActive: Boolean,
    isMasterRevealActive: Boolean,
    isInitialDataLoaded: Boolean,
    isSearchFiltering: Boolean,
    trimmedSearchQuery: String,
    hasActiveSearchFilter: Boolean,
    allMatchedCount: Int,
    effectiveSearchScrollKey: Any,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    selection: BookshelfSelectionController,
    contentPadding: PaddingValues,
    topBarHeightPx: Int,
    headerHeightPxProvider: () -> Int,
    listTopAnchorHeightPx: Float,
    scrollToTopController: AperireDockScrollToTopController?,
    dismissKeyboardOnScroll: NestedScrollConnection,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onGroupClick: (BookGroup) -> Unit,
    onBeforeSelectionMutation: () -> Unit,
    onSelectAllCategory: () -> Unit,
    onClearSearchFilters: () -> Unit,
    totalBookCount: Int = 0,
    customCategory: Category? = null,
    onAddBooksToCategory: (Category) -> Unit = {},
    onEditCategory: (Category) -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    onBookDetail: (Book) -> Unit = {},
    randomSortSeed: Long = BookshelfViewModel.DEFAULT_RANDOM_SORT_SEED,
    roamState: BookshelfRoamState = rememberBookshelfRoamState(),
    onRoamDockHiddenChange: (Boolean) -> Unit = {},
) {
    val pageSettings = pageData.settings
    val sharedCoverTextMeasurer = rememberTextMeasurer(cacheSize = 48)
    val roamFieldCache = remember { RoamSpatialFieldCache() }
    val pageColumnCount = if (pageSettings.gridColumns in 2..8) {
        pageSettings.gridColumns
    } else {
        adaptiveColumns
    }
    val pageCardStyle = remember(
        pageSettings.skeuomorphicCover,
        pageSettings.gridProgressStyle,
        pageSettings.listProgressStyle,
        pageSettings.showImportOriginBadge,
        pageSettings.gridTitleDisplay,
        pageSettings.listDensity,
        pageSettings.listStyle,
    ) {
        BookCardStyle(
            skeuomorphicCover = pageSettings.skeuomorphicCover,
            gridProgressStyle = pageSettings.gridProgressStyle,
            listProgressStyle = pageSettings.listProgressStyle,
            showImportOriginBadge = pageSettings.showImportOriginBadge,
            gridTitleDisplay = pageSettings.gridTitleDisplay,
            listDensity = pageSettings.listDensity,
            listStyle = pageSettings.listStyle,
        )
    }

    val scrollStates = rememberBookshelfLayerScrollStates(
        viewMode = pageSettings.viewMode,
        listColumns = listColumns,
        isInitialDataLoaded = isInitialDataLoaded,
        scrollToTopEnabled = isMasterActive && isCurrentPage,
        listTopAnchorHeightPx = listTopAnchorHeightPx,
        scrollToTopController = scrollToTopController,
    )
    val currentPageViewMode by rememberUpdatedState(pageSettings.viewMode)
    val currentListColumns by rememberUpdatedState(listColumns)
    val currentIsCurrentPage by rememberUpdatedState(isCurrentPage)

    var lastScrolledSearchKey by remember { mutableStateOf(effectiveSearchScrollKey) }
    LaunchedEffect(effectiveSearchScrollKey) {
        if (lastScrolledSearchKey != effectiveSearchScrollKey) {
            lastScrolledSearchKey = effectiveSearchScrollKey
            val currentUsesGrid = currentPageViewMode == BookshelfViewMode.Grid || currentListColumns > 1
            if (currentIsCurrentPage) {
                if (currentUsesGrid) {
                    scrollStates.gridState.scrollToTopSmoothly(hasZeroHeightTopAnchor = true)
                } else {
                    scrollStates.listState.scrollToTopSmoothly(topAnchorHeightPx = listTopAnchorHeightPx)
                }
            } else {
                if (currentUsesGrid) {
                    scrollStates.gridState.scrollToItem(0)
                } else {
                    scrollStates.listState.scrollToItem(0)
                }
            }
        }
    }

    val topBarHeightPxProvider = remember(topBarHeightPx) { { topBarHeightPx } }
    val isPageEmpty = pageData.books.isEmpty()

    CompositionLocalProvider(LocalBookCoverTextMeasurer provides sharedCoverTextMeasurer) {
        AnimatedContent(
            targetState = pageSettings.viewMode,
            transitionSpec = {
                if (!currentIsCurrentPage) {
                    (EnterTransition.None togetherWith ExitTransition.None).using(sizeTransform = null)
                } else {
                    val enter = fadeIn(
                        animationSpec = tween(
                            durationMillis = VIEW_MODE_ENTER_FADE_MS,
                            delayMillis = VIEW_MODE_ENTER_DELAY_MS,
                            easing = MotionTokens.M3DecelerateEasing,
                        ),
                    ) + scaleIn(
                        initialScale = VIEW_MODE_ENTER_INITIAL_SCALE,
                        animationSpec = VIEW_MODE_SCALE_ENTER_SPRING,
                    )
                    val exit = fadeOut(
                        animationSpec = tween(
                            durationMillis = VIEW_MODE_EXIT_FADE_MS,
                            easing = MotionTokens.M3AccelerateEasing,
                        ),
                    ) + scaleOut(
                        targetScale = VIEW_MODE_EXIT_TARGET_SCALE,
                        animationSpec = tween(
                            durationMillis = VIEW_MODE_EXIT_SCALE_MS,
                            easing = MotionTokens.M3AccelerateEasing,
                        ),
                    )
                    (enter togetherWith exit).using(sizeTransform = null)
                }
            },
            label = "bookshelf_view_mode_stage",
            modifier = Modifier.fillMaxSize(),
        ) { activeViewMode ->
            if (activeViewMode == BookshelfViewMode.Roam) {
                BookshelfCategoryRoamStage(
                    category = category,
                    pageData = pageData,
                    roamFieldCache = roamFieldCache,
                    readingProgressMap = readingProgressMap,
                    roamState = roamState,
                    isActive = isMasterActive && isCurrentPage && !isMasterRevealActive,
                    isCurrentPage = isCurrentPage,
                    isSearchFiltering = isSearchFiltering,
                    trimmedSearchQuery = trimmedSearchQuery,
                    hasActiveSearchFilter = hasActiveSearchFilter,
                    allMatchedCount = allMatchedCount,
                    totalBookCount = totalBookCount,
                    customCategory = customCategory,
                    contentPadding = contentPadding,
                    topBarHeightPx = topBarHeightPx,
                    randomSortSeed = randomSortSeed,
                    onBookClick = onBookClick,
                    onBookDetail = onBookDetail,
                    onRoamDockHiddenChange = onRoamDockHiddenChange,
                    onSelectAllCategory = onSelectAllCategory,
                    onClearSearchFilters = onClearSearchFilters,
                    onAddBooksToCategory = onAddBooksToCategory,
                    onEditCategory = onEditCategory,
                    onNavigateToImport = onNavigateToImport,
                )
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    BookshelfItemCanvas(
                        items = pageData.displayItems,
                        viewMode = activeViewMode,
                        gridColumns = pageColumnCount,
                        listColumns = listColumns,
                        cardStyle = pageCardStyle,
                        fastScrollMode = if (trimmedSearchQuery.isNotEmpty() || pageSettings.sortOrder == BookshelfSortOrder.Random) {
                            BookshelfFastScrollMode.SearchRelevance
                        } else {
                            BookshelfFastScrollMode.Sorted(
                                sortBy = pageSettings.sortBy,
                                groupBy = pageSettings.groupBy,
                            )
                        },
                        isPageActive = isMasterActive && isCurrentPage,
                        fastScrollerEnabled = !isMasterRevealActive && !isPageEmpty && isCurrentPage && isMasterActive,
                        readingProgressMap = readingProgressMap,
                        uploadingBookProgressMap = uploadingBookProgressMap,
                        unreadUpdateBookUuids = unreadUpdateBookUuids,
                        selection = selection,
                        contentPadding = contentPadding,
                        gridState = scrollStates.gridState,
                        listState = scrollStates.listState,
                        onBookClick = onBookClick,
                        onGroupClick = onGroupClick,
                        allowGroupSelection = true,
                        onBeforeSelectionMutation = onBeforeSelectionMutation,
                        modifier = Modifier.nestedScroll(dismissKeyboardOnScroll),
                        scrollContainerModifier = Modifier.aperireTopEdgeFade(
                            scrollOffsetPxProvider = scrollStates.featherScrollOffsetProvider,
                            headerHeightPxProvider = headerHeightPxProvider,
                            topBarHeightPxProvider = topBarHeightPxProvider,
                        )
                    )

                    AnimatedVisibility(
                        visible = isPageEmpty,
                        enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
                            scaleIn(initialScale = 0.94f, animationSpec = MotionTokens.SmoothPlacementFloat),
                        exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
                            scaleOut(targetScale = 0.96f, animationSpec = MotionTokens.SnappyNoBounceFloat),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        BookshelfCategoryEmptyState(
                            category = category,
                            isSearchFiltering = isSearchFiltering,
                            trimmedSearchQuery = trimmedSearchQuery,
                            hasActiveSearchFilter = hasActiveSearchFilter,
                            allMatchedCount = allMatchedCount,
                            totalBookCount = totalBookCount,
                            customCategory = customCategory,
                            contentPadding = contentPadding,
                            onSelectAllCategory = onSelectAllCategory,
                            onClearSearchFilters = onClearSearchFilters,
                            onAddBooksToCategory = onAddBooksToCategory,
                            onEditCategory = onEditCategory,
                            onNavigateToImport = onNavigateToImport,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun BookshelfCategoryRoamStage(
    category: BookshelfCategory,
    pageData: BookshelfCategoryPageData,
    roamFieldCache: RoamSpatialFieldCache,
    readingProgressMap: Map<Long, ReadingProgress>,
    roamState: BookshelfRoamState,
    isActive: Boolean,
    isCurrentPage: Boolean,
    isSearchFiltering: Boolean,
    trimmedSearchQuery: String,
    hasActiveSearchFilter: Boolean,
    allMatchedCount: Int,
    totalBookCount: Int,
    customCategory: Category?,
    contentPadding: PaddingValues,
    topBarHeightPx: Int,
    randomSortSeed: Long,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onBookDetail: (Book) -> Unit,
    onRoamDockHiddenChange: (Boolean) -> Unit,
    onSelectAllCategory: () -> Unit,
    onClearSearchFilters: () -> Unit,
    onAddBooksToCategory: (Category) -> Unit,
    onEditCategory: (Category) -> Unit,
    onNavigateToImport: () -> Unit,
) {
    if (!isCurrentPage) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }
    val pageSettings = pageData.settings
    val density = LocalDensity.current
    val context = LocalContext.current
    val isDarkSurface = MaterialTheme.colorScheme.isDark
    val usesCoverHue = pageSettings.roamArrangement == BookshelfRoamArrangement.CoverHue

    var extractedCoverColors by remember(isDarkSurface) {
        mutableStateOf<Map<Long, RoamCoverColor>>(
            if (usesCoverHue) RoamCoverColorExtractor.readCachedColors(pageData.books, isDarkSurface) else emptyMap()
        )
    }
    LaunchedEffect(usesCoverHue, pageData.books, isDarkSurface) {
        if (!usesCoverHue || pageData.books.isEmpty()) {
            if (extractedCoverColors.isNotEmpty()) extractedCoverColors = emptyMap()
            return@LaunchedEffect
        }
        val cached = RoamCoverColorExtractor.readCachedColors(pageData.books, isDarkSurface)
        if (cached.size == pageData.books.size) {
            extractedCoverColors = cached
            return@LaunchedEffect
        }
        if (cached.isNotEmpty()) {
            extractedCoverColors = cached
        }
        extractedCoverColors = RoamCoverColorExtractor.extractAll(
            context = context,
            books = pageData.books,
            isDarkSurface = isDarkSurface,
        )
    }

    val roamTopInsetPx = maxOf(
        topBarHeightPx.toFloat(),
        with(density) { contentPadding.calculateTopPadding().toPx() },
    )
    val roamBottomInsetPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
    val spatialField = roamFieldCache.resolve(
        targetBooks = pageData.books,
        targetBands = pageData.roamBands,
        targetSortOrder = pageSettings.sortOrder,
        targetArrangement = pageSettings.roamArrangement,
        targetCanvasMode = pageSettings.roamCanvasMode,
        targetSeed = randomSortSeed xor roamState.shuffleSeed,
        targetCoverColors = if (usesCoverHue) extractedCoverColors else emptyMap(),
    )
    BookshelfRoamCanvas(
        books = pageData.books,
        readingProgressMap = readingProgressMap,
        arrangement = pageSettings.roamArrangement,
        canvasMode = pageSettings.roamCanvasMode,
        topInsetPx = roamTopInsetPx,
        bottomInsetPx = roamBottomInsetPx,
        skeuomorphicCover = pageSettings.skeuomorphicCover,
        roamState = roamState,
        isActive = isActive,
        isSearchActive = isSearchFiltering,
        onBookClick = onBookClick,
        onBookLongClick = onBookDetail,
        onDockHiddenChange = { hidden ->
            if (isCurrentPage) onRoamDockHiddenChange(hidden)
        },
        precomputedSpatialField = spatialField,
        emptyStateContent = {
            BookshelfCategoryEmptyState(
                category = category,
                isSearchFiltering = isSearchFiltering,
                trimmedSearchQuery = trimmedSearchQuery,
                hasActiveSearchFilter = hasActiveSearchFilter,
                allMatchedCount = allMatchedCount,
                totalBookCount = totalBookCount,
                customCategory = customCategory,
                contentPadding = contentPadding,
                onSelectAllCategory = onSelectAllCategory,
                onClearSearchFilters = onClearSearchFilters,
                onAddBooksToCategory = onAddBooksToCategory,
                onEditCategory = onEditCategory,
                onNavigateToImport = onNavigateToImport,
            )
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookshelfCategoryEmptyState(
    category: BookshelfCategory,
    isSearchFiltering: Boolean,
    trimmedSearchQuery: String,
    hasActiveSearchFilter: Boolean,
    allMatchedCount: Int,
    totalBookCount: Int,
    customCategory: Category?,
    contentPadding: PaddingValues,
    onSelectAllCategory: () -> Unit,
    onClearSearchFilters: () -> Unit,
    onAddBooksToCategory: (Category) -> Unit,
    onEditCategory: (Category) -> Unit,
    onNavigateToImport: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        contentAlignment = Alignment.Center
    ) {
        if (isSearchFiltering) {
            val showSwitchToAllAction = category != BookshelfCategory.All && allMatchedCount > 0
            val emptyTitle = if (trimmedSearchQuery.isNotEmpty()) {
                stringResource(R.string.search_not_found, trimmedSearchQuery)
            } else {
                stringResource(R.string.search_filter_not_found)
            }
            AperireEmptyState(
                icon = AperireIcons.SearchOff,
                title = emptyTitle,
                decoration = AperireEmptyStateDecoration.Catalog,
                compact = true,
                action = when {
                    showSwitchToAllAction -> {
                        {
                            FilledTonalButton(onClick = onSelectAllCategory) {
                                Text(stringResource(R.string.search_view_all_results, allMatchedCount))
                            }
                        }
                    }
                    hasActiveSearchFilter -> {
                        {
                            FilledTonalButton(onClick = onClearSearchFilters) {
                                Text(stringResource(R.string.search_clear_filters))
                            }
                        }
                    }
                    else -> null
                }
            )
        } else if (category is BookshelfCategory.Custom && totalBookCount > 0 && customCategory != null) {
            val hasAutoRule = customCategory.hasActiveAutoRule
            AperireEmptyState(
                icon = if (hasAutoRule) AperireIcons.Rule else AperireIcons.Category,
                title = stringResource(R.string.bookshelf_category_empty_title),
                description = stringResource(
                    if (hasAutoRule) {
                        R.string.bookshelf_category_empty_rule_desc
                    } else {
                        R.string.bookshelf_category_empty_desc
                    }
                ),
                decoration = AperireEmptyStateDecoration.Catalog,
                action = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (hasAutoRule) {
                            FilledTonalButton(onClick = { onEditCategory(customCategory) }) {
                                Icon(
                                    imageVector = AperireIcons.Rule,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.bookshelf_category_empty_action_edit_rule))
                            }
                            OutlinedButton(onClick = { onAddBooksToCategory(customCategory) }) {
                                Icon(
                                    imageVector = AperireIcons.LibraryAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.bookshelf_category_empty_action_add_books))
                            }
                        } else {
                            FilledTonalButton(onClick = { onAddBooksToCategory(customCategory) }) {
                                Icon(
                                    imageVector = AperireIcons.LibraryAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.bookshelf_category_empty_action_add_books))
                            }
                            OutlinedButton(onClick = { onEditCategory(customCategory) }) {
                                Icon(
                                    imageVector = AperireIcons.Rule,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.bookshelf_category_empty_action_set_rule))
                            }
                        }
                    }
                },
            )
        } else {
            AperireEmptyState(
                icon = AperireIcons.MenuBook,
                title = stringResource(R.string.bookshelf_empty_title),
                description = stringResource(R.string.bookshelf_empty_desc),
                decoration = AperireEmptyStateDecoration.Sparkles,
                action = {
                    FilledTonalButton(onClick = onNavigateToImport) {
                        Icon(
                            imageVector = AperireIcons.LibraryAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.bookshelf_import_cd))
                    }
                },
            )
        }
    }
}

/**
 * 纯粹的图书陈列画布，合并网格/列表渲染管线与封面预热，供 Master 与 Detail 双层复用。
 */
@Composable
private fun BookshelfItemCanvas(
    items: List<BookshelfDisplayItem>,
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    cardStyle: BookCardStyle,
    fastScrollMode: BookshelfFastScrollMode,
    fastScrollerEnabled: Boolean,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    selection: BookshelfSelectionController,
    contentPadding: PaddingValues,
    gridState: LazyGridState,
    listState: LazyListState,
    onBookClick: (Book, lastChapter: Int, isOpeningAsCover: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    scrollContainerModifier: Modifier = Modifier,
    isPageActive: Boolean = true,
    listColumns: Int = 1,
    onGroupClick: ((BookGroup) -> Unit)? = null,
    allowGroupSelection: Boolean = true,
    onBeforeSelectionMutation: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val haptics = AperireHaptics.current
    val containerWidthPx = LocalWindowInfo.current.containerSize.width
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnGroupClick by rememberUpdatedState(onGroupClick)
    val currentOnBeforeSelectionMutation by rememberUpdatedState(onBeforeSelectionMutation)
    val currentReadingProgressMap by rememberUpdatedState(readingProgressMap)
    var isFastScrollDragging by remember { mutableStateOf(false) }

    val usesGridContainer = viewMode == BookshelfViewMode.Grid || listColumns > 1
    val effectiveGridColumns = if (viewMode == BookshelfViewMode.Grid) gridColumns else listColumns

    val gridCoverSizePx = remember(containerWidthPx, contentPadding, layoutDirection, gridColumns, density) {
        val horizontalPaddingPx = with(density) {
            (contentPadding.calculateLeftPadding(layoutDirection) +
                contentPadding.calculateRightPadding(layoutDirection)).toPx()
        }
        val spacingPx = with(density) { BOOKSHELF_GRID_ITEM_SPACING.toPx() * (gridColumns - 1).coerceAtLeast(0) }
        val cellWidthPx = ((containerWidthPx - horizontalPaddingPx - spacingPx) / gridColumns.coerceAtLeast(1))
            .roundToInt()
            .coerceAtLeast(1)
        val cellHeightPx = (cellWidthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
        IntSize(cellWidthPx, cellHeightPx)
    }
    val listCoverSizePx = remember(density, cardStyle.listDensity, cardStyle.listStyle) {
        BookCardDefaults.resolveListCoverSizePx(density, cardStyle.listDensity, cardStyle.listStyle)
    }

    LaunchedEffect(isPageActive, items, viewMode, usesGridContainer, effectiveGridColumns, gridCoverSizePx, listCoverSizePx) {
        if (!isPageActive || items.isEmpty()) return@LaunchedEffect
        val targetSize = if (viewMode == BookshelfViewMode.Grid) gridCoverSizePx else listCoverSizePx
        val lookaheadCount = if (usesGridContainer) effectiveGridColumns * 3 else 8
        val fallbackLastVisible = if (usesGridContainer) effectiveGridColumns * 2 else 6
        val prefetchedIndices = HashSet<Int>(lookaheadCount * 2)
        snapshotFlow {
            var firstVisible = -1
            var lastVisible = -1
            if (usesGridContainer) {
                val visible = gridState.layoutInfo.visibleItemsInfo
                for (i in visible.indices) {
                    val dataIndex = visible[i].index - 1
                    if (dataIndex >= 0) {
                        if (firstVisible < 0) firstVisible = dataIndex
                        lastVisible = dataIndex
                    }
                }
            } else {
                val visible = listState.layoutInfo.visibleItemsInfo
                for (i in visible.indices) {
                    val dataIndex = visible[i].index - 1
                    if (dataIndex >= 0) {
                        if (firstVisible < 0) firstVisible = dataIndex
                        lastVisible = dataIndex
                    }
                }
            }
            Triple(
                isFastScrollDragging,
                if (firstVisible >= 0) firstVisible else 0,
                if (lastVisible >= 0) lastVisible else fallbackLastVisible,
            )
        }.collectLatest { (dragging, firstVisible, lastVisible) ->
            if (dragging) {
                delay(80L)
            }
            val startIndex = firstVisible.coerceIn(0, items.lastIndex)
            val endExclusive = (lastVisible + 1 + lookaheadCount).coerceAtMost(items.size)
            val singleCoverFiles = mutableListOf<File>()
            val collageTileFiles = mutableListOf<File>()
            collectDisplayItemCoverFiles(
                context = context,
                items = items,
                startIndex = startIndex,
                endExclusive = endExclusive,
                singleCoverFiles = singleCoverFiles,
                collageTileFiles = collageTileFiles,
                prefetchedIndices = prefetchedIndices,
            )
            if (singleCoverFiles.isNotEmpty()) {
                preloadBookCovers(context, singleCoverFiles, targetSize)
            }
            if (collageTileFiles.isNotEmpty()) {
                val tileTargetSize = IntSize(
                    (targetSize.width / 2).coerceAtLeast(32),
                    (targetSize.height / 2).coerceAtLeast(45)
                )
                preloadBookCovers(context, collageTileFiles, tileTargetSize)
            }
        }
    }

    val isFastScrollerActive = fastScrollerEnabled && items.isNotEmpty()
    val progressPercentForFastScroll = remember(isFastScrollerActive, fastScrollMode, readingProgressMap) {
        if (isFastScrollerActive &&
            fastScrollMode is BookshelfFastScrollMode.Sorted &&
            fastScrollMode.sortBy == BookshelfSortBy.ReadingProgress
        ) {
            readingProgressMap.mapValues { (_, progress) -> progress.readProgressPercent }
        } else {
            emptyMap()
        }
    }
    val fastScrollLabels = rememberBookshelfFastScrollLabels(
        items = items,
        mode = fastScrollMode,
        readingProgressByBookId = progressPercentForFastScroll,
        enabled = isFastScrollerActive,
    )
    val isFullSpanItem = remember(items, viewMode) {
        { index: Int ->
            val item = items.getOrNull(index)
            item is BookshelfDisplayItem.SectionHeader ||
                (viewMode == BookshelfViewMode.List && item is BookshelfDisplayItem.Group)
        }
    }
    val listItemKindForIndex = remember(items) {
        { index: Int ->
            when (val item = items.getOrNull(index)) {
                is BookshelfDisplayItem.SectionHeader -> AperireFastScrollItemKind.SectionHeader
                is BookshelfDisplayItem.Group -> if (item.group.bookCount > 1) {
                    AperireFastScrollItemKind.ExpandedGroup
                } else {
                    AperireFastScrollItemKind.Standard
                }
                else -> AperireFastScrollItemKind.Standard
            }
        }
    }
    val listTopAnchorHeightPx = with(density) { BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT.toPx() }
    val fastScrollState = if (usesGridContainer) {
        rememberLazyGridFastScrollState(
            gridState = gridState,
            itemCount = items.size,
            columns = effectiveGridColumns,
            isFullSpanItem = isFullSpanItem,
            headerItemCount = 1,
            topAnchorHeightPx = 0f,
        )
    } else {
        rememberLazyListFastScrollState(
            listState = listState,
            itemCount = items.size,
            itemKindForIndex = listItemKindForIndex,
            headerItemCount = 1,
            topAnchorHeightPx = listTopAnchorHeightPx,
        )
    }
    val fastScrollLabelForIndex = remember(fastScrollLabels) {
        { dataIndex: Int -> fastScrollLabels.getOrNull(dataIndex) }
    }

    val anchoredGridPadding = remember(contentPadding, layoutDirection) {
        PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = (contentPadding.calculateTopPadding() - BOOKSHELF_GRID_ITEM_SPACING).coerceAtLeast(0.dp),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding()
        )
    }
    val listOuterHorizontal = BookCardDefaults.listItemOuterHorizontal(cardStyle.listStyle)
    val listOuterTop = BookCardDefaults.listItemOuterTop(cardStyle.listStyle)
    val listOuterBottom = BookCardDefaults.listItemOuterBottom(cardStyle.listStyle)
    val anchoredListPadding = remember(contentPadding, layoutDirection, listOuterHorizontal, listOuterTop, listOuterBottom) {
        PaddingValues(
            start = (
                contentPadding.calculateStartPadding(layoutDirection) -
                    listOuterHorizontal
                ).coerceAtLeast(0.dp),
            top = (
                contentPadding.calculateTopPadding() -
                    BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT -
                    listOuterTop
                ).coerceAtLeast(0.dp),
            end = (
                contentPadding.calculateEndPadding(layoutDirection) -
                    listOuterHorizontal
                ).coerceAtLeast(0.dp),
            bottom = (
                contentPadding.calculateBottomPadding() -
                    listOuterBottom
                ).coerceAtLeast(0.dp)
        )
    }
    val viewportTopInsetPx = with(density) { contentPadding.calculateTopPadding().toPx() }
    val viewportBottomInsetPx = with(density) { contentPadding.calculateBottomPadding().toPx() }
    val activeContainerPadding = if (viewMode == BookshelfViewMode.Grid) anchoredGridPadding else anchoredListPadding
    val dragSelectEnabled = isPageActive && !isFastScrollDragging
    val dragSelectionController = rememberBookshelfDragSelectionController(
        enabled = dragSelectEnabled,
        items = items,
        selectionProvider = { selection.selectedBookIds },
        usesGridContainer = usesGridContainer,
        gridState = gridState,
        listState = listState,
        containerContentPadding = activeContainerPadding,
        viewportTopInsetPx = viewportTopInsetPx,
        viewportBottomInsetPx = viewportBottomInsetPx,
        onSelectionChange = selection::setSelectedBookIds,
        onDragActiveChange = selection::updateDragSelecting,
        onItemCross = { haptics.subtleTick() },
    )
    val containerModifier = Modifier
        .bookshelfDragSelect(controller = dragSelectionController, enabled = isPageActive)
        .then(scrollContainerModifier)
        .fillMaxSize()

    val activeCoverTargetSizePx = if (viewMode == BookshelfViewMode.Grid) gridCoverSizePx else listCoverSizePx
    val sectionHorizontalPadding = if (viewMode == BookshelfViewMode.Grid) 0.dp else listOuterHorizontal
    val cellCallbacks = remember(selection, dragSelectionController, allowGroupSelection) {
        BookshelfCellCallbacks(
            selection = selection,
            readingProgressMapProvider = { currentReadingProgressMap },
            onBookClick = { book, lastChapter, isOpeningAsCover ->
                currentOnBookClick(book, lastChapter, isOpeningAsCover)
            },
            onBookLongClick = { bookId ->
                currentOnBeforeSelectionMutation?.invoke()
                selection.toggleBookSelectionFromLongPress(bookId)
            },
            onGroupClick = { group -> currentOnGroupClick?.invoke(group) },
            onGroupSelectToggle = if (allowGroupSelection) {
                { group ->
                    currentOnBeforeSelectionMutation?.invoke()
                    selection.toggleGroupSelection(group)
                }
            } else {
                null
            },
            startItemDragSelection = { itemId ->
                currentOnBeforeSelectionMutation?.invoke()
                selection.prepareDragSelection()
                dragSelectionController.startFromHostLongPress(itemId)
            },
        )
    }

    val sharedCoverTextMeasurer = LocalBookCoverTextMeasurer.current ?: rememberTextMeasurer(cacheSize = 48)
    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBookCoverTextMeasurer provides sharedCoverTextMeasurer) {
            if (usesGridContainer) {
                val isGridView = viewMode == BookshelfViewMode.Grid
                val gridHorizontalSpacing = when {
                    isGridView -> BOOKSHELF_GRID_ITEM_SPACING
                    cardStyle.listStyle == BookshelfListStyle.Flat -> 12.dp
                    else -> 8.dp
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(effectiveGridColumns),
                    contentPadding = activeContainerPadding,
                    horizontalArrangement = Arrangement.spacedBy(gridHorizontalSpacing),
                    verticalArrangement = if (isGridView) Arrangement.spacedBy(BOOKSHELF_GRID_ITEM_SPACING) else Arrangement.Top,
                    modifier = containerModifier
                ) {
                    // 零高度稳定顶部锚点，防止排序/搜索导致首项移位时 LazyGrid 追随旧首项 key 瞬移滚动位置，确保重排动画完整播放。
                    item(
                        key = BOOKSHELF_TOP_ANCHOR_KEY,
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "top_anchor"
                    ) {
                        Spacer(modifier = Modifier.fillMaxWidth().height(0.dp))
                    }
                    itemsIndexed(
                        items = items,
                        key = { _, item -> item.id },
                        span = { _, item ->
                            if (item is BookshelfDisplayItem.SectionHeader || (!isGridView && item is BookshelfDisplayItem.Group)) {
                                GridItemSpan(maxLineSpan)
                            } else {
                                GridItemSpan(1)
                            }
                        },
                        contentType = { _, item -> bookshelfItemContentType(item) }
                    ) { index, item ->
                        BookshelfDisplayItemCell(
                            index = index,
                            item = item,
                            viewMode = viewMode,
                            cardStyle = cardStyle,
                            coverTargetSizePx = activeCoverTargetSizePx,
                            sectionHorizontalPadding = sectionHorizontalPadding,
                            isPageActive = isPageActive,
                            readingProgressMap = readingProgressMap,
                            uploadingBookProgressMap = uploadingBookProgressMap,
                            unreadUpdateBookUuids = unreadUpdateBookUuids,
                            callbacks = cellCallbacks,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = anchoredListPadding,
                    modifier = containerModifier
                ) {
                    // 高度匹配顶栏羽化阈值，同时稳定首项锚点并保持顶部羽化滚动偏移连续递进。
                    item(key = BOOKSHELF_TOP_ANCHOR_KEY, contentType = "top_anchor") {
                        Spacer(modifier = Modifier.fillMaxWidth().height(BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT))
                    }
                    itemsIndexed(
                        items = items,
                        key = { _, item -> item.id },
                        contentType = { _, item -> bookshelfItemContentType(item) }
                    ) { index, item ->
                        BookshelfDisplayItemCell(
                            index = index,
                            item = item,
                            viewMode = viewMode,
                            cardStyle = cardStyle,
                            coverTargetSizePx = activeCoverTargetSizePx,
                            sectionHorizontalPadding = sectionHorizontalPadding,
                            isPageActive = isPageActive,
                            readingProgressMap = readingProgressMap,
                            uploadingBookProgressMap = uploadingBookProgressMap,
                            unreadUpdateBookUuids = unreadUpdateBookUuids,
                            callbacks = cellCallbacks,
                            modifier = Modifier.aperireAnimateItem(this),
                        )
                    }
                }
            }
        }

        AperireFastScrollerOverlay(
            state = fastScrollState,
            enabled = isFastScrollerActive && !dragSelectionController.isActive,
            trackPadding = contentPadding,
            labelForIndex = fastScrollLabelForIndex,
            onDraggingChange = { isFastScrollDragging = it },
        )
    }
}

private fun bookshelfItemContentType(item: BookshelfDisplayItem): String = when (item) {
    is BookshelfDisplayItem.SingleBook -> "single_book"
    is BookshelfDisplayItem.Group -> "group"
    is BookshelfDisplayItem.SectionHeader -> "section_header"
}

@Stable
private class BookshelfCellCallbacks(
    val selection: BookshelfSelectionController,
    val readingProgressMapProvider: () -> Map<Long, ReadingProgress>,
    val onBookClick: (Book, Int, Boolean) -> Unit,
    val onBookLongClick: (Long) -> Unit,
    val onGroupClick: (BookGroup) -> Unit,
    val onGroupSelectToggle: ((BookGroup) -> Unit)?,
    val startItemDragSelection: (String) -> Unit,
)

@Composable
private fun BookshelfDisplayItemCell(
    index: Int,
    item: BookshelfDisplayItem,
    viewMode: BookshelfViewMode,
    cardStyle: BookCardStyle,
    coverTargetSizePx: IntSize,
    sectionHorizontalPadding: Dp,
    isPageActive: Boolean,
    readingProgressMap: Map<Long, ReadingProgress>,
    uploadingBookProgressMap: Map<Long, Float?>,
    unreadUpdateBookUuids: Set<String>,
    callbacks: BookshelfCellCallbacks,
    modifier: Modifier = Modifier,
) {
    when (item) {
        is BookshelfDisplayItem.SectionHeader -> {
            BookshelfSectionHeader(
                header = item,
                isFirstSection = index == 0,
                isPageActive = isPageActive,
                callbacks = callbacks,
                horizontalPadding = sectionHorizontalPadding,
                modifier = modifier,
            )
        }
        is BookshelfDisplayItem.SingleBook -> {
            val book = item.book
            val readingProgress = readingProgressMap[book.id]
            val lastChapter = readingProgress?.resumeChapterIndex ?: 0
            val isOpeningAsCover = book.isOpeningAsCover(lastChapter)
            val isUploading = uploadingBookProgressMap.isNotEmpty() && uploadingBookProgressMap.containsKey(book.id)
            BookshelfSingleBookCell(
                itemId = item.id,
                book = book,
                viewMode = viewMode,
                cardStyle = cardStyle,
                coverTargetSizePx = coverTargetSizePx,
                lastChapter = lastChapter,
                isOpeningAsCover = isOpeningAsCover,
                progressPercent = readingProgress?.readProgressPercent ?: 0f,
                isUploading = isUploading,
                uploadProgress = if (isUploading) uploadingBookProgressMap[book.id] else null,
                hasRemoteUpdate = unreadUpdateBookUuids.isNotEmpty() && book.bookUuid in unreadUpdateBookUuids,
                isPinned = item.isPinned,
                isPageActive = isPageActive,
                callbacks = callbacks,
                modifier = modifier,
            )
        }
        is BookshelfDisplayItem.Group -> {
            val group = item.group
            val soloBookProgress = if (group.bookCount == 1) {
                readingProgressMap[group.books[0].id]?.readProgressPercent ?: 0f
            } else {
                0f
            }
            val groupOverlayState = remember(
                group,
                uploadingBookProgressMap,
                unreadUpdateBookUuids,
                viewMode,
                soloBookProgress,
            ) {
                BookGroupOverlayState.resolve(
                    group = group,
                    uploadingBookProgressMap = uploadingBookProgressMap,
                    unreadUpdateBookUuids = unreadUpdateBookUuids,
                    includePerBookDetails = viewMode == BookshelfViewMode.List || group.bookCount == 1,
                    soloBookProgressPercent = soloBookProgress,
                )
            }
            BookshelfGroupCell(
                itemId = item.id,
                group = group,
                isPinned = item.isPinned,
                viewMode = viewMode,
                cardStyle = cardStyle,
                coverTargetSizePx = coverTargetSizePx,
                isPageActive = isPageActive,
                overlayState = groupOverlayState,
                callbacks = callbacks,
                modifier = modifier,
            )
        }
    }
}

/**
 * 通过 derivedStateOf 仅订阅自身选中布尔值，拖选划过其他书籍时保持 0 次重组。
 */
@Composable
private fun BookshelfSingleBookCell(
    itemId: String,
    book: Book,
    viewMode: BookshelfViewMode,
    cardStyle: BookCardStyle,
    coverTargetSizePx: IntSize,
    lastChapter: Int,
    isOpeningAsCover: Boolean,
    progressPercent: Float,
    isUploading: Boolean,
    uploadProgress: Float?,
    hasRemoteUpdate: Boolean,
    isPinned: Boolean,
    isPageActive: Boolean,
    callbacks: BookshelfCellCallbacks,
    modifier: Modifier = Modifier,
) {
    val selection = callbacks.selection
    val isSelected by remember(book.id, selection, isPageActive) {
        derivedStateOf { isPageActive && book.id in selection.selectedBookIds }
    }
    val isInSelectionMode by remember(selection, isPageActive) {
        derivedStateOf { isPageActive && selection.isInSelectionMode }
    }
    val itemOnClick = remember(book, lastChapter, isOpeningAsCover, callbacks) {
        { callbacks.onBookClick(book, lastChapter, isOpeningAsCover) }
    }
    val itemOnLongClick = remember(itemId, callbacks) {
        { callbacks.startItemDragSelection(itemId) }
    }
    BookCard(
        book = book,
        onClick = itemOnClick,
        onLongClick = itemOnLongClick,
        viewMode = viewMode,
        style = cardStyle,
        progressPercent = progressPercent,
        isUploading = isUploading,
        uploadProgress = uploadProgress,
        hasRemoteUpdate = hasRemoteUpdate,
        isOpeningAsCover = isOpeningAsCover,
        isPinned = isPinned,
        isSelected = isSelected,
        isInSelectionMode = isInSelectionMode,
        coverTargetSizePx = coverTargetSizePx,
        modifier = modifier,
    )
}

@Composable
private fun BookshelfGroupCell(
    itemId: String,
    group: BookGroup,
    isPinned: Boolean,
    viewMode: BookshelfViewMode,
    cardStyle: BookCardStyle,
    coverTargetSizePx: IntSize,
    isPageActive: Boolean,
    overlayState: BookGroupOverlayState,
    callbacks: BookshelfCellCallbacks,
    modifier: Modifier = Modifier,
) {
    val selection = callbacks.selection
    val groupSelection by remember(group, selection, isPageActive) {
        derivedStateOf {
            if (!isPageActive) BookGroupSelection.None
            else BookGroupSelection.resolve(group, selection.selectedBookIds)
        }
    }
    val isInSelectionMode by remember(selection, isPageActive) {
        derivedStateOf { isPageActive && selection.isInSelectionMode }
    }
    val soloBook = group.books.singleOrNull()
    val itemOnClick = remember(group, soloBook, callbacks) {
        {
            if (callbacks.selection.isInSelectionMode) {
                callbacks.onGroupSelectToggle?.invoke(group)
            } else if (soloBook != null) {
                val lastChapter = callbacks.readingProgressMapProvider()[soloBook.id]?.resumeChapterIndex ?: 0
                val isOpeningAsCover = soloBook.isOpeningAsCover(lastChapter)
                callbacks.onBookClick(soloBook, lastChapter, isOpeningAsCover)
            } else {
                callbacks.onGroupClick(group)
            }
            Unit
        }
    }
    val itemOnLongClick = remember(itemId, callbacks) {
        { callbacks.startItemDragSelection(itemId) }
    }
    val isListMode = viewMode == BookshelfViewMode.List
    val needsPerBookOpeningCheck = isListMode || soloBook != null
    val itemOnBookClick = remember(itemId, callbacks, isListMode, soloBook) {
        if (!isListMode || soloBook != null) {
            null
        } else {
            { clickedBook: Book ->
                val lastChapter = callbacks.readingProgressMapProvider()[clickedBook.id]?.resumeChapterIndex ?: 0
                val isOpeningAsCover = clickedBook.isOpeningAsCover(lastChapter)
                callbacks.onBookClick(clickedBook, lastChapter, isOpeningAsCover)
            }
        }
    }
    val itemOnBookLongClick = remember(itemId, callbacks, isListMode, soloBook) {
        if (!isListMode || soloBook != null) null else ({ clickedBook: Book -> callbacks.onBookLongClick(clickedBook.id) })
    }
    val itemIsBookOpeningAsCover = remember(itemId, callbacks, needsPerBookOpeningCheck) {
        if (!needsPerBookOpeningCheck) {
            null
        } else {
            { clickedBook: Book ->
                val lastChapter = callbacks.readingProgressMapProvider()[clickedBook.id]?.resumeChapterIndex ?: 0
                clickedBook.isOpeningAsCover(lastChapter)
            }
        }
    }
    BookGroupCard(
        group = group,
        onClick = itemOnClick,
        onLongClick = itemOnLongClick,
        onBookClick = itemOnBookClick,
        onBookLongClick = itemOnBookLongClick,
        isBookOpeningAsCover = itemIsBookOpeningAsCover,
        isPinned = isPinned,
        selection = groupSelection,
        isInSelectionMode = isInSelectionMode,
        viewMode = viewMode,
        style = cardStyle,
        overlayState = overlayState,
        coverTargetSizePx = if (isListMode && soloBook == null) null else coverTargetSizePx,
        modifier = modifier,
    )
}

internal fun resolveAdaptiveBookshelfGridColumns(contentWidthDp: Dp): Int = when {
    contentWidthDp < 600.dp -> 3
    contentWidthDp < 760.dp -> 4
    contentWidthDp < 920.dp -> 5
    contentWidthDp < 1120.dp -> 6
    contentWidthDp < 1320.dp -> 7
    else -> 8
}

internal fun resolveAdaptiveBookshelfListColumns(contentWidthDp: Dp): Int = when {
    contentWidthDp < 600.dp -> 1
    contentWidthDp < 1200.dp -> 2
    else -> 3
}

private fun sectionHeaderIcon(subGroupType: BookshelfGroupBy) = when (subGroupType) {
    BookshelfGroupBy.Author -> AperireIcons.Person
    BookshelfGroupBy.Series -> AperireIcons.LibraryBooks
    BookshelfGroupBy.Subject -> AperireIcons.Tag
    BookshelfGroupBy.Directory -> AperireIcons.Folder
    BookshelfGroupBy.Origin -> AperireIcons.Cloud
    BookshelfGroupBy.None -> null
}

@Composable
private fun BookshelfSectionHeader(
    header: BookshelfDisplayItem.SectionHeader,
    isFirstSection: Boolean,
    isPageActive: Boolean,
    callbacks: BookshelfCellCallbacks,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier
) {
    val sectionTitle = header.resolveDisplayTitle()
    val sectionGroup = header.group
    val selection = callbacks.selection
    val onToggleGroupSelection = callbacks.onGroupSelectToggle
    val isInSelectionMode by remember(selection, isPageActive) {
        derivedStateOf { isPageActive && selection.isInSelectionMode }
    }
    val isAllSelected by remember(sectionGroup, selection, isPageActive) {
        derivedStateOf {
            isPageActive && sectionGroup != null &&
                sectionGroup.books.isNotEmpty() &&
                sectionGroup.books.all { it.id in selection.selectedBookIds }
        }
    }
    val sectionIcon = sectionHeaderIcon(header.subGroupType)
    val canToggleSelection = isInSelectionMode && sectionGroup != null && onToggleGroupSelection != null

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = if (isFirstSection) 2.dp else 14.dp,
                bottom = 2.dp
            )
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (canToggleSelection) {
                    Modifier.clickable(
                        role = Role.Checkbox,
                        onClick = { onToggleGroupSelection.invoke(sectionGroup) }
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        if (sectionIcon != null && header.title != null) {
            Icon(
                imageVector = sectionIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = sectionTitle,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (header.isPinned) {
            Icon(
                imageVector = AperireIcons.KeepFilled,
                contentDescription = stringResource(R.string.bookshelf_pinned_badge_cd),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = pluralStringResource(R.plurals.bookshelf_group_book_count, header.bookCount, header.bookCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        if (canToggleSelection) {
            Icon(
                imageVector = if (isAllSelected) AperireIcons.CheckCircle else AperireIcons.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isAllSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// endregion

// region 2. Startup Reveal Curtain

private data class CurtainRoundedRect(
    val topLeft: Offset,
    val size: Size,
    val cornerRadius: CornerRadius,
    val color: Color,
)

/**
 * 纯 Canvas 硬件绘制的冷启动扫光揭幕帷幕。
 *
 * 零子组件树与零指针拦截（100% 透传滑动与点击）；所有骨架几何在 [drawWithCache] 内按真实视口尺寸一次计算并铺满全屏，
 * 沿精确单位对角向量 `(cos60°, sin60°)` 执行单层离屏 `DstIn` 剥离与零离屏前沿光带，做到 `p = 1f` 与视觉揭完精确同帧收束。
 */
private val REVEAL_DST_IN_COLORS = listOf(Color.Transparent, Color.Black)

@Composable
internal fun BookshelfRevealCurtain(
    viewMode: BookshelfViewMode,
    gridColumns: Int,
    cardStyle: BookCardStyle,
    showCategoryDock: Boolean,
    topBarBottomDp: Dp,
    contentTopDp: Dp,
    horizontalPadding: Dp,
    isWaitingForData: Boolean,
    revealProgressProvider: () -> Float,
    sheenColor: Color,
    sheenMaxAlpha: Float,
    isDarkSurface: Boolean,
    modifier: Modifier = Modifier,
) {
    // 仅在等待首份数据期间挂载无限 Shimmer 动画，进入揭幕即卸载以避免 680ms 额外 120Hz 空转。
    val shimmerPhaseProvider: () -> Float = if (isWaitingForData) {
        val shimmerTransition = rememberInfiniteTransition(label = "bookshelf_curtain_shimmer")
        val shimmerPhaseState = shimmerTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = BOOKSHELF_SHIMMER_DURATION_MS,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "bookshelf_curtain_shimmer_phase",
        )
        remember(shimmerPhaseState) { { shimmerPhaseState.value } }
    } else {
        remember { { 0f } }
    }

    val curtainBgColor = AperireScaffoldDefaults.containerColor
    val dockContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val dockActivePillColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val listCardContainerColor = MaterialTheme.colorScheme.surfaceBright
    val boneBaseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val shimmerIdleAlpha = if (isDarkSurface) 0.08f else 0.28f
    val shimmerIdleColors = remember(sheenColor, shimmerIdleAlpha) {
        listOf(Color.Transparent, sheenColor.copy(alpha = shimmerIdleAlpha), Color.Transparent)
    }

    Box(modifier = modifier) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val canvasWidth = size.width
                    val canvasHeight = size.height
                    val totalSpan = canvasWidth * BOOKSHELF_REVEAL_COS + canvasHeight * BOOKSHELF_REVEAL_SIN
                    val feather = totalSpan * BOOKSHELF_REVEAL_FEATHER_RATIO
                    val shimmerBand = totalSpan * BOOKSHELF_SHIMMER_BAND_RATIO

                    val padH = horizontalPadding.toPx()
                    val topBarPx = topBarBottomDp.toPx()
                    val contentTopPx = contentTopDp.toPx()
                    val coverRadiusPx = (if (cardStyle.skeuomorphicCover) 3.dp else 6.dp).toPx()
                    val coverCorner = CornerRadius(coverRadiusPx, coverRadiusPx)
                    val textCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    val boneStrong = boneBaseColor.copy(alpha = 0.60f)
                    val boneMedium = boneBaseColor.copy(alpha = 0.48f)
                    val boneLight = boneBaseColor.copy(alpha = 0.34f)
                    val boneFaint = boneBaseColor.copy(alpha = 0.24f)

                    val shapes = buildList {
                        if (showCategoryDock) {
                            // 1. 悬浮分类栏骨架（与 BookshelfCategoryFloatingDock 像素级对齐）
                            val dockTop = topBarPx + CategoryDockMetrics.VerticalPadding.toPx()
                            val dockHeight = CategoryDockMetrics.Height.toPx()
                            val dockWidth = (canvasWidth - padH * 2f).coerceAtLeast(0f)
                            val dockCorner = CornerRadius(dockHeight / 2f, dockHeight / 2f)
                            add(CurtainRoundedRect(Offset(padH, dockTop), Size(dockWidth, dockHeight), dockCorner, dockContainerColor))

                            val pillGap = 6.dp.toPx()
                            val dockInnerPad = 6.dp.toPx()
                            var pillX = padH + dockInnerPad
                            val pillSpecs = listOf(
                                Triple(64.dp.toPx(), 26.dp.toPx(), dockActivePillColor),
                                Triple(54.dp.toPx(), 22.dp.toPx(), boneMedium),
                                Triple(68.dp.toPx(), 22.dp.toPx(), boneLight),
                            )
                            for ((pw, ph, color) in pillSpecs) {
                                if (pillX + pw < padH + dockWidth - dockInnerPad) {
                                    add(
                                        CurtainRoundedRect(
                                            topLeft = Offset(pillX, dockTop + (dockHeight - ph) / 2f),
                                            size = Size(pw, ph),
                                            cornerRadius = CornerRadius(ph / 2f, ph / 2f),
                                            color = color,
                                        )
                                    )
                                    pillX += pw + pillGap
                                }
                            }
                        }

                        // 2. 书架网格 / 列表骨架（自动铺满视口高度）
                        if (viewMode == BookshelfViewMode.Grid) {
                            val cols = gridColumns.coerceAtLeast(1)
                            val spacing = BOOKSHELF_GRID_ITEM_SPACING.toPx()
                            val cellWidth = ((canvasWidth - padH * 2f - spacing * (cols - 1)) / cols).coerceAtLeast(1f)
                            val coverHeight = cellWidth / BUNKOBON_ASPECT_RATIO
                            val titleGap = 6.dp.toPx()
                            val lineGap = 4.dp.toPx()
                            val titleH = 14.dp.toPx()
                            val subH = 11.dp.toPx()
                            val textInset = 2.dp.toPx()
                            val isCoverOnly = cardStyle.gridTitleDisplay == BookshelfGridTitleDisplay.CoverOnly
                            val isTwoLines = cardStyle.gridTitleDisplay == BookshelfGridTitleDisplay.TwoLines
                            val rowHeight = if (isCoverOnly) {
                                coverHeight
                            } else {
                                coverHeight + titleGap + titleH +
                                    (if (isTwoLines) lineGap + titleH else 0f) +
                                    lineGap + subH
                            }

                            var rowTop = contentTopPx
                            while (rowTop < canvasHeight) {
                                for (col in 0 until cols) {
                                    val left = padH + col * (cellWidth + spacing)
                                    add(
                                        CurtainRoundedRect(
                                            Offset(left, rowTop),
                                            Size(cellWidth, coverHeight),
                                            coverCorner,
                                            boneStrong,
                                        )
                                    )
                                    if (!isCoverOnly) {
                                        var textY = rowTop + coverHeight + titleGap
                                        val innerW = (cellWidth - textInset * 2f).coerceAtLeast(0f)
                                        add(
                                            CurtainRoundedRect(
                                                Offset(left + textInset, textY),
                                                Size(innerW * 0.85f, titleH),
                                                textCorner,
                                                boneMedium,
                                            )
                                        )
                                        textY += titleH + lineGap
                                        if (isTwoLines) {
                                            add(
                                                CurtainRoundedRect(
                                                    Offset(left + textInset, textY),
                                                    Size(innerW * 0.62f, titleH),
                                                    textCorner,
                                                    boneLight,
                                                )
                                            )
                                            textY += titleH + lineGap
                                        }
                                        add(
                                            CurtainRoundedRect(
                                                Offset(left + textInset, textY),
                                                Size(innerW * 0.50f, subH),
                                                textCorner,
                                                boneLight,
                                            )
                                        )
                                    }
                                }
                                rowTop += rowHeight + spacing
                            }
                        } else {
                            appendListRevealCurtainShapes(
                                cardStyle = cardStyle,
                                canvasWidth = canvasWidth,
                                canvasHeight = canvasHeight,
                                padH = padH,
                                contentTopPx = contentTopPx,
                                coverCorner = coverCorner,
                                textCorner = textCorner,
                                listCardContainerColor = listCardContainerColor,
                                boneStrong = boneStrong,
                                boneMedium = boneMedium,
                                boneLight = boneLight,
                                boneFaint = boneFaint,
                                density = this@drawWithCache,
                            )
                        }
                    }

                    onDrawBehind {
                        drawRect(curtainBgColor)
                        for (index in shapes.indices) {
                            val rect = shapes[index]
                            drawRoundRect(
                                color = rect.color,
                                topLeft = rect.topLeft,
                                size = rect.size,
                                cornerRadius = rect.cornerRadius,
                            )
                        }

                        val p = revealProgressProvider()
                        if (p <= 0.001f) {
                            val phase = shimmerPhaseProvider()
                            val bandStart = lerp(-shimmerBand, totalSpan, phase)
                            val bandEnd = bandStart + shimmerBand
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = shimmerIdleColors,
                                    start = Offset(BOOKSHELF_REVEAL_COS * bandStart, BOOKSHELF_REVEAL_SIN * bandStart),
                                    end = Offset(BOOKSHELF_REVEAL_COS * bandEnd, BOOKSHELF_REVEAL_SIN * bandEnd),
                                ),
                            )
                        } else {
                            val tailDist = lerp(-feather, totalSpan, p)
                            val headDist = tailDist + feather
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = REVEAL_DST_IN_COLORS,
                                    start = Offset(BOOKSHELF_REVEAL_COS * tailDist, BOOKSHELF_REVEAL_SIN * tailDist),
                                    end = Offset(BOOKSHELF_REVEAL_COS * headDist, BOOKSHELF_REVEAL_SIN * headDist),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                }
        )

        // 零离屏前景光带，紧贴帷幕剥离前沿自左上向右下扫过。
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val p = revealProgressProvider()
                    if (p in 0.001f..0.999f) {
                        val envelope = sin(p * PI).toFloat().coerceIn(0f, 1f)
                        if (envelope > 0.001f) {
                            val totalSpan = size.width * BOOKSHELF_REVEAL_COS + size.height * BOOKSHELF_REVEAL_SIN
                            val feather = totalSpan * BOOKSHELF_REVEAL_FEATHER_RATIO
                            val tailDist = lerp(-feather, totalSpan, p)
                            val headDist = tailDist + feather
                            val beamStart = tailDist - totalSpan * BOOKSHELF_REVEAL_BEAM_TRAIL_RATIO
                            val beamEnd = headDist + totalSpan * BOOKSHELF_REVEAL_BEAM_LEAD_RATIO
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        sheenColor.copy(alpha = sheenMaxAlpha * envelope),
                                        Color.Transparent,
                                    ),
                                    start = Offset(BOOKSHELF_REVEAL_COS * beamStart, BOOKSHELF_REVEAL_SIN * beamStart),
                                    end = Offset(BOOKSHELF_REVEAL_COS * beamEnd, BOOKSHELF_REVEAL_SIN * beamEnd),
                                ),
                            )
                        }
                    }
                }
        )
    }
}

private fun MutableList<CurtainRoundedRect>.appendListRevealCurtainShapes(
    cardStyle: BookCardStyle,
    canvasWidth: Float,
    canvasHeight: Float,
    padH: Float,
    contentTopPx: Float,
    coverCorner: CornerRadius,
    textCorner: CornerRadius,
    listCardContainerColor: Color,
    boneStrong: Color,
    boneMedium: Color,
    boneLight: Color,
    boneFaint: Color,
    density: androidx.compose.ui.unit.Density,
) = with(density) {
    val isCompactList = cardStyle.listDensity == BookshelfListDensity.Compact
    val isFlatList = cardStyle.listStyle == BookshelfListStyle.Flat
    val cardHeight = BookCardDefaults.listCardHeight(cardStyle.listDensity, cardStyle.listStyle).toPx()
    val cardGap = (
        BookCardDefaults.listItemOuterTop(cardStyle.listStyle) +
            BookCardDefaults.listItemOuterBottom(cardStyle.listStyle)
        ).toPx()
    val cardWidth = (canvasWidth - padH * 2f).coerceAtLeast(0f)
    val cardCorner = CornerRadius(BookCardDefaults.CardCornerRadius.toPx(), BookCardDefaults.CardCornerRadius.toPx())
    val innerPad = BookCardDefaults.listContentPadding(cardStyle.listStyle).toPx()
    val coverH = (cardHeight - innerPad * 2f).coerceAtLeast(1f)
    val coverW = coverH * BUNKOBON_ASPECT_RATIO
    val textStartOffset = innerPad + coverW + BookCardDefaults.listCoverGap(cardStyle.listDensity).toPx()
    val textWidth = (cardWidth - textStartOffset - innerPad - 2.dp.toPx()).coerceAtLeast(0f)
    val titleH = 16.dp.toPx()
    val authorH = 12.dp.toPx()
    val descH = 11.dp.toPx()
    val lineGap = 6.dp.toPx()
    val progressH = 4.dp.toPx()
    val progressCorner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

    var cardTop = contentTopPx
    while (cardTop < canvasHeight) {
        if (!isFlatList) {
            add(CurtainRoundedRect(Offset(padH, cardTop), Size(cardWidth, cardHeight), cardCorner, listCardContainerColor))
        }
        add(CurtainRoundedRect(Offset(padH + innerPad, cardTop + innerPad), Size(coverW, coverH), coverCorner, boneStrong))
        val textLeft = padH + textStartOffset
        var textY = cardTop + innerPad + 4.dp.toPx()
        add(CurtainRoundedRect(Offset(textLeft, textY), Size(textWidth * 0.70f, titleH), textCorner, boneMedium))
        textY += titleH + lineGap
        add(CurtainRoundedRect(Offset(textLeft, textY), Size(textWidth * 0.45f, authorH), textCorner, boneLight))
        if (!isCompactList) {
            textY += authorH + lineGap
            add(CurtainRoundedRect(Offset(textLeft, textY), Size(textWidth * 0.60f, descH), textCorner, boneFaint))
        }
        when (cardStyle.listProgressStyle) {
            BookshelfListProgressStyle.LinearBar -> {
                add(
                    CurtainRoundedRect(
                        Offset(textLeft, cardTop + cardHeight - innerPad - 4.dp.toPx() - progressH),
                        Size(textWidth, progressH),
                        progressCorner,
                        boneLight,
                    )
                )
            }
            BookshelfListProgressStyle.Ring,
            BookshelfListProgressStyle.Badge -> {
                val pillW = 36.dp.toPx().coerceAtMost(textWidth)
                val pillH = 10.dp.toPx()
                val pillCorner = CornerRadius(pillH / 2f, pillH / 2f)
                add(
                    CurtainRoundedRect(
                        Offset(textLeft + textWidth - pillW, cardTop + cardHeight - innerPad - 4.dp.toPx() - pillH),
                        Size(pillW, pillH),
                        pillCorner,
                        boneLight,
                    )
                )
            }
            BookshelfListProgressStyle.Hidden -> Unit
        }
        cardTop += cardHeight + cardGap
    }
}

// endregion
