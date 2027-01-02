@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.library

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.repository.PreparedShareBook
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookExportOptions
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.domain.extension.RemoteUpdateCheckResult
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.ui.components.category.CategoryAssignmentDialog
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.copyTextToClipboard
import com.dollchestra.aperire.ui.components.cloud.CloudUploadDestinationSheet
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.components.book.BookImageAnchorRegistry
import com.dollchestra.aperire.ui.components.book.BookImagePreview
import com.dollchestra.aperire.ui.components.book.BookImageViewer
import com.dollchestra.aperire.ui.components.book.rememberBookThemeSeed
import com.dollchestra.aperire.ui.components.book.resolveBookThemeSeed
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireColorSchemeOverride
import com.dollchestra.aperire.ui.designsystem.theme.LocalAppearanceSettings
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

sealed interface BookDetailAction {
    data object Back : BookDetailAction
    data class OpenChapter(
        val chapterIndex: Int,
        val bookId: Long? = null,
        val targetAnchor: String? = null
    ) : BookDetailAction
    data class SelectSeriesBook(val bookId: Long) : BookDetailAction
    data object ToggleDescription : BookDetailAction
    data object ToggleBookmarks : BookDetailAction
    data object MarkAsFinished : BookDetailAction
    data object ResetProgress : BookDetailAction
    data object RemoveFromShelf : BookDetailAction
    data object PurgeBook : BookDetailAction
    data class CopyText(val label: String, val text: String) : BookDetailAction
    data class SetCategories(val categoryIds: List<Long>) : BookDetailAction
    data class CreateAndAssignCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null
    ) : BookDetailAction
    data class DeleteBookmark(val bookmarkId: Long) : BookDetailAction
    data class SearchByEntity(val entity: BookshelfSearchEntityFilter) : BookDetailAction
}

@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    onBack: () -> Unit,
    onOpenReader: (bookId: Long, chapterIndex: Int, targetAnchor: String?) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenDiscoverWorkDetail: ((extensionId: String, workId: String, title: String) -> Unit)? = null,
    onEditMetadata: ((bookId: Long) -> Unit)? = null,
    isEnteringTransitionProvider: () -> Boolean = { false }
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val seriesBooks by viewModel.seriesBooks.collectAsState()
    val isMultiVolume = seriesBooks.size >= 2
    val allReadingProgressMap = if (isMultiVolume) {
        viewModel.allReadingProgressMap.collectAsState().value
    } else {
        emptyMap()
    }
    val allBookCategoriesMap = if (isMultiVolume) {
        viewModel.allBookCategoriesMap.collectAsState().value
    } else {
        emptyMap()
    }

    BookDetailContent(
        uiState = uiState,
        allBooksFlow = viewModel.allBooks,
        seriesBooks = seriesBooks,
        allReadingProgressMap = allReadingProgressMap,
        allReadingProgressFlow = viewModel.allReadingProgressMap,
        allBookCategoriesMap = allBookCategoriesMap,
        isEnteringTransitionProvider = isEnteringTransitionProvider,
        onOpenTransfers = onOpenTransfers,
        onOpenAccounts = onOpenAccounts,
        onOpenDiscoverWorkDetail = onOpenDiscoverWorkDetail,
        onCheckRemoteUpdates = viewModel::checkRemoteUpdates,
        onEnqueueRemoteUpdate = viewModel::enqueueRemoteUpdate,
        onClearRemoteCache = viewModel::clearRemoteChapterCache,
        onLoadBookImageBytes = { targetBookId, path ->
            viewModel.resolveImageBytes(path, targetBookId)
        },
        onPeekCoverBitmap = viewModel::peekCoverBitmap,
        onPeekBackdropBitmap = viewModel::peekBackdropBitmap,
        onResolveBackdropBitmap = viewModel::loadBackdropBitmap,
        onSearchRemoteCovers = viewModel::searchRemoteCovers,
        onApplyCoverFromUri = viewModel::applyCoverFromUri,
        onApplyCoverFromBytes = viewModel::applyCoverFromBytes,
        onApplyCoverFromRemoteCandidate = viewModel::applyCoverFromRemoteCandidate,
        onRestoreOriginalCover = viewModel::restoreOriginalCover,
        onReparseBook = viewModel::reparseBook,
        onReleaseLocalFile = viewModel::releaseLocalFile,
        onAttachLocalSource = viewModel::attachLocalSource,
        onResolveExportSpec = viewModel::resolveExportSpec,
        onExportBookToUri = viewModel::exportBookToUri,
        onPrepareShareBook = viewModel::prepareShareBook,
        onEditMetadata = onEditMetadata,
        onAction = { action ->
            dispatchBookDetailAction(
                action = action,
                context = context,
                viewModel = viewModel,
                uiState = uiState,
                seriesBooks = seriesBooks,
                onBack = onBack,
                onOpenReader = onOpenReader,
                onSearchByEntity = onSearchByEntity
            )
        }
    )
}

private fun dispatchBookDetailAction(
    action: BookDetailAction,
    context: Context,
    viewModel: BookDetailViewModel,
    uiState: BookDetailUiState,
    seriesBooks: List<Book>,
    onBack: () -> Unit,
    onOpenReader: (bookId: Long, chapterIndex: Int, targetAnchor: String?) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit
) {
    when (action) {
        BookDetailAction.Back -> onBack()
        is BookDetailAction.OpenChapter -> {
            val resolvedBookId = resolveOpenChapterBookId(
                requestedBookId = action.bookId,
                uiState = uiState,
                seriesBooks = seriesBooks,
            ) ?: return
            onOpenReader(resolvedBookId, action.chapterIndex, action.targetAnchor)
        }
        is BookDetailAction.SelectSeriesBook -> viewModel.selectBook(action.bookId)
        BookDetailAction.ToggleDescription -> viewModel.toggleDescriptionExpanded()
        BookDetailAction.ToggleBookmarks -> viewModel.toggleBookmarksExpanded()
        BookDetailAction.MarkAsFinished -> viewModel.markAsFinished()
        BookDetailAction.ResetProgress -> viewModel.resetProgress()
        BookDetailAction.RemoveFromShelf -> viewModel.removeFromShelf(onRemoved = onBack)
        BookDetailAction.PurgeBook -> viewModel.purgeBook(onPurged = onBack)
        is BookDetailAction.CopyText -> context.copyTextToClipboard(
            label = action.label,
            text = action.text,
            toastRes = R.string.book_detail_copied,
        )
        is BookDetailAction.SetCategories -> viewModel.setBookCategories(action.categoryIds)
        is BookDetailAction.CreateAndAssignCategory -> viewModel.createAndAssignCategory(
            name = action.name,
            autoRule = action.autoRule
        )
        is BookDetailAction.DeleteBookmark -> viewModel.deleteBookmark(action.bookmarkId)
        is BookDetailAction.SearchByEntity -> onSearchByEntity(action.entity)
    }
}

private fun resolveOpenChapterBookId(
    requestedBookId: Long?,
    uiState: BookDetailUiState,
    seriesBooks: List<Book>,
): Long? {
    val readyBook = (uiState.loadState as? BookDetailLoadState.Ready)?.book
    val targetBook = requestedBookId?.let { id ->
        seriesBooks.firstOrNull { it.id == id } ?: readyBook?.takeIf { it.id == id }
    } ?: readyBook
    if (targetBook?.isReadable != true) return null
    return targetBook.id
}

@Composable
fun BookDetailContent(
    uiState: BookDetailUiState,
    onAction: (BookDetailAction) -> Unit,
    modifier: Modifier = Modifier,
    allBooks: List<Book> = emptyList(),
    allBooksFlow: StateFlow<List<Book>>? = null,
    seriesBooks: List<Book> = emptyList(),
    allReadingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    allReadingProgressFlow: StateFlow<Map<Long, ReadingProgress>>? = null,
    allBookCategoriesMap: Map<Long, List<Category>> = emptyMap(),
    isEnteringTransitionProvider: () -> Boolean = { false },
    onOpenTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    onOpenDiscoverWorkDetail: ((extensionId: String, workId: String, title: String) -> Unit)? = null,
    onCheckRemoteUpdates: (suspend () -> Result<RemoteUpdateCheckResult>)? = null,
    onEnqueueRemoteUpdate: (() -> Boolean)? = null,
    onClearRemoteCache: (suspend () -> Result<Unit>)? = null,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)? = null,
    onLoadBookImageBytes: (suspend (bookId: Long, path: String) -> ByteArray?)? = null,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)? = null,
    onPeekBackdropBitmap: ((bookId: Long) -> ImageBitmap?)? = null,
    onResolveBackdropBitmap: (suspend (bookId: Long) -> ImageBitmap?)? = null,
    onSearchRemoteCovers: (suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>)? = null,
    onApplyCoverFromUri: (suspend (Uri) -> Result<Book>)? = null,
    onApplyCoverFromBytes: (suspend (ByteArray) -> Result<Book>)? = null,
    onApplyCoverFromRemoteCandidate: (suspend (RemoteCoverCandidate) -> Result<Book>)? = null,
    onRestoreOriginalCover: (suspend () -> Result<Book>)? = null,
    onReparseBook: (suspend () -> Result<Unit>)? = null,
    onReleaseLocalFile: (suspend () -> Result<Unit>)? = null,
    onAttachLocalSource: (suspend (Uri, String) -> Result<Book>)? = null,
    onResolveExportSpec: ((Book, BookExportOptions) -> BookExportSpec)? = null,
    onExportBookToUri: (suspend (bookId: Long, destinationUri: Uri, options: BookExportOptions) -> Result<Unit>)? = null,
    onPrepareShareBook: (suspend (bookId: Long, options: BookExportOptions) -> Result<PreparedShareBook>)? = null,
    onEditMetadata: ((bookId: Long) -> Unit)? = null,
) {
    var showResetDialog by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf(false) }
    var showPurgeDialog by remember { mutableStateOf(false) }
    var showUploadToCloudSheet by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showCreateCategorySheet by remember { mutableStateOf(false) }
    var showFullTocSheet by remember { mutableStateOf(false) }
    var exportOptionsRequest by remember { mutableStateOf<Pair<Book, BookExportMode>?>(null) }
    var activeImagePreview by remember { mutableStateOf<BookImagePreview?>(null) }
    var pendingExportBookId by remember { mutableStateOf<Long?>(null) }
    var pendingExportOptions by remember { mutableStateOf(BookExportOptions.ORIGINAL) }
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val currentSnackbarResources by rememberUpdatedState(LocalResources.current)
    val currentOnExportBookToUri by rememberUpdatedState(onExportBookToUri)
    val currentOnAttachLocalSource by rememberUpdatedState(onAttachLocalSource)
    val contentContext = LocalContext.current

    val attachSourceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri ->
        if (pickedUri == null) return@rememberLauncherForActivityResult
        val displayName = resolveDocumentDisplayName(contentContext, pickedUri)
        snackbarScope.launch {
            val result = currentOnAttachLocalSource?.invoke(pickedUri, displayName)
                ?: Result.failure(IllegalStateException("Attach handler unavailable"))
            val message = if (result.isSuccess) {
                currentSnackbarResources.getString(R.string.book_detail_attach_success)
            } else {
                val reason = result.exceptionOrNull()?.localizedMessage.orEmpty()
                currentSnackbarResources.getString(R.string.book_detail_attach_failed, reason)
            }
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val exportBookLauncher = rememberLauncherForActivityResult(
        contract = CreateBookDocumentContract()
    ) { destinationUri ->
        val bookId = pendingExportBookId
        val options = pendingExportOptions
        pendingExportBookId = null
        pendingExportOptions = BookExportOptions.ORIGINAL
        if (destinationUri == null || bookId == null) return@rememberLauncherForActivityResult
        snackbarScope.launch {
            val result = currentOnExportBookToUri?.invoke(bookId, destinationUri, options)
                ?: Result.failure(IllegalStateException("Export handler unavailable"))
            val msgRes = if (result.isSuccess) {
                R.string.book_detail_export_success
            } else {
                R.string.book_detail_export_failed
            }
            snackbarHostState.showSnackbar(
                message = currentSnackbarResources.getString(msgRes),
                duration = SnackbarDuration.Short
            )
        }
    }

    val bookDynamicColorEnabled = LocalAppearanceSettings.current.bookDynamicColor

    when (val loadState = uiState.loadState) {
        is BookDetailLoadState.Loading -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.canvasContainer),
                contentAlignment = Alignment.Center
            ) {
                ContainedLoadingIndicator()
            }
        }
        is BookDetailLoadState.Error -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.canvasContainer),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = loadState.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    IconButton(onClick = { onAction(BookDetailAction.Back) }) {
                        Icon(
                            imageVector = AperireIcons.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        is BookDetailLoadState.Ready -> {
            val book = loadState.book
            val coroutineScope = rememberCoroutineScope()
            val haptics = AperireHaptics.current
            val imageAnchorRegistry = remember { BookImageAnchorRegistry() }
            val resolvedLoadImageBytes: (suspend (String) -> ByteArray?)? = remember(
                book.id,
                onLoadBookImageBytes,
                onLoadImageBytes
            ) {
                when {
                    onLoadBookImageBytes != null -> { path -> onLoadBookImageBytes(book.id, path) }
                    else -> onLoadImageBytes
                }
            }

            val effectiveSeriesBooks = remember(seriesBooks, book) {
                if (seriesBooks.size >= 2 && seriesBooks.any { it.id == book.id }) {
                    seriesBooks.map { candidate -> if (candidate.id == book.id) book else candidate }
                } else {
                    listOf(book)
                }
            }
            val isMultiVolumeSeries = effectiveSeriesBooks.size >= 2
            val seriesIds = remember(effectiveSeriesBooks) { effectiveSeriesBooks.map { it.id } }
            val activeSeriesIndex = remember(seriesIds, book.id) {
                seriesIds.indexOf(book.id).coerceAtLeast(0)
            }
            val pagerState = key(seriesIds) {
                rememberPagerState(
                    initialPage = activeSeriesIndex,
                    pageCount = { seriesIds.size.coerceAtLeast(1) }
                )
            }
            var isScrubbingSeries by remember(seriesIds) { mutableStateOf(false) }
            val displayBook by remember(effectiveSeriesBooks, pagerState, book) {
                derivedStateOf {
                    if (isMultiVolumeSeries) {
                        effectiveSeriesBooks.getOrNull(pagerState.currentPage) ?: book
                    } else {
                        book
                    }
                }
            }
            val bookThemeSeed = rememberBookThemeSeed(
                book = displayBook,
                enabled = bookDynamicColorEnabled,
            )
            val scrubPageChannel = remember(seriesIds) { Channel<Float>(Channel.CONFLATED) }
            val latestCommittedBookId by rememberUpdatedState(book.id)
            val latestOnAction by rememberUpdatedState(onAction)
            val latestResolveBackdrop by rememberUpdatedState(onResolveBackdropBitmap)

            if (isMultiVolumeSeries) {
                LaunchedEffect(pagerState, scrubPageChannel, seriesIds) {
                    val maxIdx = (seriesIds.size - 1).coerceAtLeast(0)
                    for (exactPage in scrubPageChannel) {
                        val targetPage = exactPage.roundToInt().coerceIn(0, maxIdx)
                        val fraction = (exactPage - targetPage).coerceIn(-0.5f, 0.5f)
                        pagerState.scrollToPage(targetPage, fraction)
                    }
                }

                LaunchedEffect(pagerState, seriesIds) {
                    var lastFeedbackPage = pagerState.currentPage
                    snapshotFlow { pagerState.currentPage }
                        .distinctUntilChanged()
                        .collect { page ->
                            if (page != lastFeedbackPage) {
                                lastFeedbackPage = page
                                if (!isScrubbingSeries && pagerState.isScrollInProgress) {
                                    haptics.tick()
                                }
                            }
                        }
                }

                LaunchedEffect(pagerState, seriesIds) {
                    snapshotFlow {
                        Triple(pagerState.settledPage, pagerState.isScrollInProgress, isScrubbingSeries)
                    }
                        .distinctUntilChanged()
                        .collect { (settledPage, scrolling, scrubbing) ->
                            if (!scrolling && !scrubbing) {
                                val targetId = seriesIds.getOrNull(settledPage) ?: return@collect
                                if (targetId != latestCommittedBookId) {
                                    latestOnAction(BookDetailAction.SelectSeriesBook(targetId))
                                }
                            }
                        }
                }

                // 入场转场落地并静止后预热 ±2 卷的模糊背景图，保证左右连续切卷时 0ms 命中内存缓存
                LaunchedEffect(displayBook.id, seriesIds, isScrubbingSeries, isEnteringTransitionProvider) {
                    if (isScrubbingSeries) return@LaunchedEffect
                    snapshotFlow { isEnteringTransitionProvider() }.first { !it }
                    val idx = seriesIds.indexOf(displayBook.id)
                    if (idx >= 0) {
                        val seriesBooksById = effectiveSeriesBooks.associateBy { it.id }
                        val neighbors = listOfNotNull(
                            seriesIds.getOrNull(idx - 1),
                            seriesIds.getOrNull(idx + 1),
                            seriesIds.getOrNull(idx - 2),
                            seriesIds.getOrNull(idx + 2)
                        )
                        neighbors.forEach { neighborId ->
                            launch {
                                val _ = latestResolveBackdrop?.invoke(neighborId)
                            }
                            if (bookDynamicColorEnabled) {
                                seriesBooksById[neighborId]
                                    ?.takeIf { it.validCoverColorProfile() == null }
                                    ?.let { neighborBook ->
                                        launch {
                                            resolveBookThemeSeed(contentContext, neighborBook)
                                        }
                                    }
                            }
                        }
                    }
                }
            }

            val listState = key(displayBook.id) { rememberLazyListState() }
            val collapseProgress = rememberSaveable { mutableFloatStateOf(0f) }

            val context = LocalContext.current
            LaunchedEffect(
                displayBook.id,
                displayBook.isReadable,
                isScrubbingSeries,
                isEnteringTransitionProvider
            ) {
                if (displayBook.isReadable && !isScrubbingSeries) {
                    snapshotFlow { isEnteringTransitionProvider() }.first { !it }
                    ReaderEngineWarmup.prewarmBookData(context, displayBook.id)
                }
            }

            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val density = LocalDensity.current
            val collapseState = remember(density, statusBarTop, coroutineScope) {
                with(density) {
                    val headerCardTop = statusBarTop + BookDetailDefaults.HeaderCardTopMargin
                    val minSheetTop = headerCardTop + BookDetailDefaults.HeaderCardHeight +
                        BookDetailDefaults.SheetPinnedGap
                    val slotLeft = BookDetailDefaults.HeaderCardHorizontalPadding +
                        BookDetailDefaults.HeaderInfoStartPadding
                    val slotTop = headerCardTop + BookDetailDefaults.HeaderActionRowHeight +
                        BookDetailDefaults.HeaderInfoTopPadding
                    BookDetailCollapseState(
                        progress = collapseProgress,
                        minSheetTopPx = minSheetTop.toPx(),
                        headerCardTopPx = headerCardTop.toPx(),
                        heroTopPaddingPx = (statusBarTop + BookDetailDefaults.HeroTopPadding).toPx(),
                        coverSlotLeftPx = slotLeft.toPx(),
                        coverSlotTopPx = slotTop.toPx(),
                        coverSlotHeightPx = BookDetailDefaults.HeaderCoverSlotHeight.toPx(),
                        heroCoverWidthPx = BookDetailDefaults.HeroCoverWidth.toPx(),
                        heroHorizontalPaddingPx = BookDetailDefaults.HeroHorizontalPadding.toPx(),
                        heroBottomPaddingPx = BookDetailDefaults.HeroBottomPadding.toPx(),
                        ctaHeightPx = BookDetailDefaults.ReadCtaHeight.toPx(),
                        ctaPinnedSizePx = BookDetailDefaults.ReadCtaPinnedSize.toPx(),
                        ctaPinnedRightInsetPx = (
                            BookDetailDefaults.HeaderCardHorizontalPadding +
                                BookDetailDefaults.HeaderInfoEndPadding
                        ).toPx(),
                        coroutineScope = coroutineScope
                    )
                }
            }

            val isPinnedInteractive by remember(collapseState) {
                derivedStateOf { collapseState.isPinnedInteractive }
            }
            val canSwipeSeries by remember(collapseState) {
                derivedStateOf { !collapseState.isPinnedInteractive && collapseState.isExpanded }
            }

            val currentView = LocalView.current
            val window = remember(currentView) { currentView.context.findActivity()?.window }
            val insetsController = remember(window, currentView) {
                window?.let { WindowCompat.getInsetsController(it, currentView) }
            }
            val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val isImageViewerOpen = activeImagePreview != null

            DisposableEffect(insetsController, isDarkTheme, isImageViewerOpen) {
                val controller = insetsController
                val desiredLightStatusBars = if (isImageViewerOpen) false else !isDarkTheme
                val prevLightStatusBars = controller?.isAppearanceLightStatusBars
                val needsUpdate = controller != null && prevLightStatusBars != desiredLightStatusBars
                if (needsUpdate) {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                    controller.isAppearanceLightStatusBars = desiredLightStatusBars
                }
                onDispose {
                    if (needsUpdate && prevLightStatusBars != null) {
                        controller.isAppearanceLightStatusBars = prevLightStatusBars
                    }
                }
            }

            val nestedScrollConnection = remember(collapseState, listState, density) {
                val maxSnapDistancePx = with(density) { BookDetailDefaults.CollapseSnapMaxDistance.toPx() }
                val flingVelocityThresholdPx = with(density) { BookDetailDefaults.CollapseFlingVelocityThreshold.toPx() }
                var settledInPreFling = false

                fun settleHeroCollapse(
                    velocityY: Float,
                    allowEdgeFlingExpand: Boolean,
                    allowPointerVelocityFallback: Boolean,
                ): Boolean {
                    val current = collapseState.collapseOffsetPx
                    val max = collapseState.maxCollapsePx
                    val hadTrackedDelta = collapseState.hasTrackedGestureDelta
                    val start = collapseState.consumeGestureStartOffset()
                    if (max <= 0f) return false

                    // Sheet 随手指 1:1 位移会导致 LazyColumn 局部坐标速度衰减，仅在预甩动阶段合并固定根坐标系采样速度
                    val effectiveVelocityY = when {
                        abs(velocityY) >= flingVelocityThresholdPx -> velocityY
                        allowPointerVelocityFallback && hadTrackedDelta -> collapseState.lastPointerVelocityY
                        else -> velocityY
                    }

                    if (effectiveVelocityY <= -flingVelocityThresholdPx && current < max - 0.5f) {
                        collapseState.animateTo(
                            target = max,
                            initialVelocity = -effectiveVelocityY,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return true
                    }

                    val canEdgeExpand = allowEdgeFlingExpand && !listState.canScrollBackward
                    if (canEdgeExpand && effectiveVelocityY >= flingVelocityThresholdPx && current > 0.5f) {
                        collapseState.animateTo(
                            target = 0f,
                            initialVelocity = -effectiveVelocityY,
                            animationSpec = MotionTokens.smoothPlacement()
                        )
                        return true
                    }

                    if (current > 0.5f && current < max - 0.5f) {
                        val snapDistancePx = minOf(
                            max * BookDetailDefaults.CollapseSnapProgressThreshold,
                            maxSnapDistancePx
                        )
                        val target = resolveBookDetailCollapseTarget(
                            currentOffsetPx = current,
                            gestureStartOffsetPx = start,
                            maxCollapsePx = max,
                            velocityY = effectiveVelocityY,
                            snapDistanceThresholdPx = snapDistancePx,
                            flingVelocityThresholdPx = flingVelocityThresholdPx
                        )
                        val isFastFling = abs(effectiveVelocityY) >= flingVelocityThresholdPx
                        val startedCollapsed = start >= max * 0.5f
                        val isStateSwitch = (startedCollapsed && target == 0f) || (!startedCollapsed && target == max)
                        val initialVelocity = when {
                            target == 0f && effectiveVelocityY > 0f -> -effectiveVelocityY
                            target == max && effectiveVelocityY < 0f -> -effectiveVelocityY
                            else -> 0f
                        }
                        collapseState.animateTo(
                            target = target,
                            initialVelocity = initialVelocity,
                            animationSpec = if (isFastFling || isStateSwitch) {
                                MotionTokens.smoothPlacement()
                            } else {
                                MotionTokens.bouncyInteractive()
                            }
                        )
                        return true
                    }

                    return false
                }

                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput) {
                            settledInPreFling = false
                            collapseState.cancelAnimation()
                        }
                        val dy = available.y
                        if (dy < 0f && collapseState.collapseOffsetPx < collapseState.maxCollapsePx - 0.5f) {
                            return Offset(0f, collapseState.dispatchRawDelta(dy))
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        val dy = available.y
                        val isPullDown = dy > 0f &&
                            (source == NestedScrollSource.UserInput || source == NestedScrollSource.SideEffect)
                        val canExpandFromTop = collapseState.collapseOffsetPx > 0.5f &&
                            !listState.canScrollBackward
                        if (isPullDown && canExpandFromTop) {
                            return Offset(0f, collapseState.dispatchRawDelta(dy))
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        settledInPreFling = settleHeroCollapse(
                            velocityY = available.y,
                            allowEdgeFlingExpand = true,
                            allowPointerVelocityFallback = true,
                        )
                        return if (settledInPreFling) {
                            Velocity(0f, available.y)
                        } else {
                            Velocity.Zero
                        }
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (settledInPreFling) {
                            settledInPreFling = false
                            return Velocity.Zero
                        }
                        return if (
                            settleHeroCollapse(
                                velocityY = available.y,
                                allowEdgeFlingExpand = true,
                                allowPointerVelocityFallback = false,
                            )
                        ) {
                            Velocity(0f, available.y)
                        } else {
                            collapseState.finishGesture()
                            Velocity.Zero
                        }
                    }
                }
            }

            fun handleToggleDescription() {
                val descriptionText = book.description.orEmpty()
                if (descriptionText.isNotBlank()) {
                    if (uiState.isDescriptionExpanded) {
                        coroutineScope.launch {
                            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 40) {
                                listState.animateScrollToItem(index = 0, scrollOffset = 0)
                            }
                            onAction(BookDetailAction.ToggleDescription)
                        }
                    } else {
                        onAction(BookDetailAction.ToggleDescription)
                    }
                }
            }

            val adaptiveLayout = currentAperireAdaptiveLayout()
            val isExpandedTwoPane = adaptiveLayout.isExpanded
            LaunchedEffect(isExpandedTwoPane) {
                if (isExpandedTwoPane && collapseState.collapseOffsetPx > 0f) {
                    collapseState.animateTo(target = 0f, animationSpec = MotionTokens.smoothPlacement())
                }
            }

            AperireColorSchemeOverride(bookThemeSeed = bookThemeSeed) {
                if (showResetDialog) {
                    AperireConfirmDialog(
                        title = stringResource(R.string.book_detail_reset_confirm_title),
                        message = stringResource(R.string.book_detail_reset_confirm_msg),
                        icon = AperireIcons.RestartAlt,
                        isDestructive = true,
                        confirmText = stringResource(DesignSystemR.string.action_confirm),
                        onConfirm = {
                            onAction(BookDetailAction.ResetProgress)
                            showResetDialog = false
                            snackbarScope.launch {
                                snackbarHostState.showSnackbar(
                                    message = currentSnackbarResources.getString(
                                        R.string.book_detail_reset_progress_done
                                    ),
                                    duration = SnackbarDuration.Short
                                )
                            }
                        },
                        onDismiss = { showResetDialog = false }
                    )
                }

                if (showRemoveDialog) {
                    BookDetailRemoveDialog(
                        book = book,
                        onConfirm = {
                            showRemoveDialog = false
                            onAction(BookDetailAction.RemoveFromShelf)
                        },
                        onDismiss = { showRemoveDialog = false }
                    )
                }
                if (showPurgeDialog) {
                    AperireConfirmDialog(
                        title = stringResource(R.string.book_purge_confirm_title),
                        message = stringResource(R.string.book_purge_confirm_msg, book.title),
                        icon = AperireIcons.DeleteForever,
                        isDestructive = true,
                        confirmText = stringResource(R.string.book_purge_record_action),
                        onConfirm = {
                            showPurgeDialog = false
                            onAction(BookDetailAction.PurgeBook)
                        },
                        onDismiss = { showPurgeDialog = false }
                    )
                }
                if (showUploadToCloudSheet) {
                    CloudUploadDestinationSheet(
                        books = listOf(book),
                        onDismissRequest = { showUploadToCloudSheet = false },
                        onEnqueued = { count ->
                            if (count > 0) {
                                snackbarScope.launch {
                                    val res = snackbarHostState.showSnackbar(
                                        message = currentSnackbarResources.getQuantityString(
                                            R.plurals.cloud_upload_enqueued_snackbar,
                                            count,
                                            count
                                        ),
                                        actionLabel = currentSnackbarResources.getString(R.string.cloud_upload_snackbar_view),
                                        withDismissAction = true,
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        onOpenTransfers()
                                    }
                                }
                            }
                        },
                        onOpenAccounts = onOpenAccounts
                    )
                }
                if (showCategoryDialog) {
                    CategoryAssignmentDialog(
                        allCategories = loadState.allCategories,
                        assignedCategories = loadState.bookCategories,
                        onDismissRequest = { showCategoryDialog = false },
                        onCreateCategory = {
                            showCategoryDialog = false
                            showCreateCategorySheet = true
                        },
                        onConfirm = { selectedIds ->
                            onAction(BookDetailAction.SetCategories(selectedIds))
                            showCategoryDialog = false
                        }
                    )
                }
                if (showCreateCategorySheet) {
                    val resolvedAllBooks = allBooksFlow?.collectAsState()?.value ?: allBooks
                    val resolvedProgressMap = allReadingProgressFlow?.collectAsState()?.value ?: allReadingProgressMap
                    val existingNames = remember(loadState.allCategories) {
                        loadState.allCategories.map { it.name }.toSet()
                    }
                    CategoryEditorSheet(
                        books = resolvedAllBooks,
                        existingCategoryNames = existingNames,
                        readingProgressMap = resolvedProgressMap,
                        onDismissRequest = {
                            showCreateCategorySheet = false
                            showCategoryDialog = true
                        },
                        onConfirm = { result ->
                            onAction(
                                BookDetailAction.CreateAndAssignCategory(
                                    name = result.name,
                                    autoRule = result.autoRule
                                )
                            )
                            showCreateCategorySheet = false
                            showCategoryDialog = true
                        }
                    )
                }

                Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.navigationBars,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                modifier = modifier
            ) { innerPadding ->
                val collapseGestureModifier = if (isExpandedTwoPane) {
                    Modifier
                } else {
                    Modifier
                        .pointerInput(collapseState) {
                            val velocityTracker = VelocityTracker()
                            awaitEachGesture {
                                val down = awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = PointerEventPass.Initial
                                )
                                velocityTracker.resetTracking()
                                velocityTracker.addPointerInputChange(down)
                                collapseState.recordPointerVelocityY(0f)
                                var tracking = true
                                while (tracking) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        tracking = false
                                    } else {
                                        velocityTracker.addPointerInputChange(change)
                                        if (!change.pressed) {
                                            collapseState.recordPointerVelocityY(velocityTracker.calculateVelocity().y)
                                            tracking = false
                                        }
                                    }
                                }
                            }
                        }
                        .nestedScroll(nestedScrollConnection)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(collapseGestureModifier)
                ) {
                    BookDetailBackdrop(
                        displayBook = displayBook,
                        isScrubbingSeries = isScrubbingSeries,
                        onPeekBackdropBitmap = onPeekBackdropBitmap,
                        onResolveBackdropBitmap = latestResolveBackdrop
                    )

                    val isSameAsCommitted = displayBook.id == loadState.book.id
                    val previewProgress = if (isSameAsCommitted) {
                        loadState.progress
                    } else {
                        allReadingProgressMap[displayBook.id]
                    }
                    val previewResumeChapterIndex = previewProgress?.resumeChapterIndex ?: 0
                    val previewHasStartedReading = previewProgress != null && (
                        previewProgress.resumeChapterIndex > 0 ||
                            previewProgress.resumeCharOffset > 0 ||
                            previewProgress.readProgressPercent > 0f
                    )
                    val showReadCta = displayBook.isReadable

                    val stageModifier = when {
                        isExpandedTwoPane -> Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(
                                WindowInsets.navigationBars
                                    .union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Horizontal)
                            )
                            .widthIn(max = BookDetailDefaults.ExpandedStageMaxWidth)
                            .fillMaxSize()
                        adaptiveLayout.isMediumOrWider -> Modifier
                            .align(Alignment.TopCenter)
                            .widthIn(max = AdaptiveBreakpoints.EditorialContentMaxWidth)
                            .fillMaxSize()
                        else -> Modifier.fillMaxSize()
                    }

                    val remotePathLabel = stringResource(R.string.book_detail_remote_path)
                    val canOperateOnShelfFile = isSameAsCommitted && displayBook.hasLocalSource
                    val canExportOrShare = isSameAsCommitted && displayBook.canExportEpub
                    val canRemoveFromShelf = isSameAsCommitted && displayBook.isOnShelf
                    val canUploadToCloud = canOperateOnShelfFile &&
                        displayBook.resolveImportOrigin() == BookImportOrigin.Local
                    val isBookFinished = remember(displayBook, previewProgress) {
                        displayBook.resolveReadingStatus(previewProgress) ==
                            BookshelfReadingStatusFilter.Finished
                    }
                    val previewCategories = if (isSameAsCommitted) {
                        loadState.bookCategories
                    } else {
                        allBookCategoriesMap[displayBook.id].orEmpty()
                    }

                    val triggerDirectExport: (Book, BookExportOptions) -> Unit = { targetBook, options ->
                        val spec = onResolveExportSpec?.invoke(targetBook, options)
                        if (spec != null) {
                            pendingExportBookId = spec.bookId
                            pendingExportOptions = options
                            exportBookLauncher.launch(spec)
                        }
                    }

                    val triggerDirectShare: (Book, BookExportOptions) -> Unit = { targetBook, options ->
                        val targetId = targetBook.id
                        snackbarScope.launch {
                            val shareResult = onPrepareShareBook?.invoke(targetId, options)
                                ?.mapCatching { prepared ->
                                    sharePreparedBookFile(
                                        context = context,
                                        prepared = prepared,
                                        chooserTitle = currentSnackbarResources.getString(
                                            R.string.book_detail_share_file
                                        )
                                    )
                                }
                                ?: Result.failure(IllegalStateException("Share handler unavailable"))
                            if (shareResult.isFailure) {
                                snackbarHostState.showSnackbar(
                                    message = currentSnackbarResources.getString(
                                        R.string.book_detail_share_failed
                                    ),
                                    duration = SnackbarDuration.Short
                                )
                            }
                        }
                    }

                    val shouldPromptExportOptions: (Book) -> Boolean = { targetBook ->
                        val isLocalEpub = targetBook.hasLocalSource &&
                            targetBook.format.equals(BookFormat.EPUB.extension, ignoreCase = true)
                        val isLocalTxt = targetBook.hasLocalSource &&
                            targetBook.format.equals(BookFormat.TXT.extension, ignoreCase = true)
                        targetBook.isMetadataUserEdited || isLocalTxt || (isLocalEpub && !targetBook.coverPath.isNullOrBlank())
                    }

                    val topActionBarContent: @Composable (
                        collapseProgressProvider: () -> Float,
                        showCollapsingTitle: Boolean,
                        horizontalPadding: Dp
                    ) -> Unit = { collapseProgressProvider, showCollapsingTitle, horizontalPadding ->
                        BookDetailTopActionBar(
                            book = displayBook,
                            isUploadingToCloud = if (isSameAsCommitted) loadState.isUploadingToCloud else false,
                            uploadProgress = if (isSameAsCommitted) loadState.uploadProgress else null,
                            isFinished = isBookFinished,
                            isReparsing = uiState.isReparsing,
                            collapseProgress = collapseProgressProvider,
                            showCollapsingTitle = showCollapsingTitle,
                            horizontalPadding = horizontalPadding,
                            onBack = { onAction(BookDetailAction.Back) },
                            onCopyTitle = { onAction(BookDetailAction.CopyText(displayBook.title, displayBook.title)) },
                            onCopyRemotePath = { path -> onAction(BookDetailAction.CopyText(remotePathLabel, path)) },
                            onOpenTransfers = onOpenTransfers,
                            onEditMetadata = if (isSameAsCommitted && onEditMetadata != null) {
                                { onEditMetadata(displayBook.id) }
                            } else {
                                null
                            },
                            onMarkComplete = if (isSameAsCommitted) {
                                {
                                    onAction(BookDetailAction.MarkAsFinished)
                                    snackbarScope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = currentSnackbarResources.getString(
                                                R.string.book_detail_mark_finished_done
                                            ),
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            onResetProgress = if (isSameAsCommitted) {
                                { showResetDialog = true }
                            } else {
                                null
                            },
                            onReparseBook = if (canOperateOnShelfFile && onReparseBook != null) {
                                {
                                    snackbarScope.launch {
                                        val result = onReparseBook()
                                        val msgRes = if (result.isSuccess) {
                                            R.string.book_detail_reparse_success
                                        } else {
                                            R.string.book_detail_reparse_failed
                                        }
                                        snackbarHostState.showSnackbar(
                                            message = currentSnackbarResources.getString(msgRes),
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            onExportBook = if (
                                canExportOrShare &&
                                onExportBookToUri != null &&
                                onResolveExportSpec != null
                            ) {
                                {
                                    if (shouldPromptExportOptions(displayBook)) {
                                        exportOptionsRequest = displayBook to BookExportMode.ExportToUri
                                    } else {
                                        triggerDirectExport(displayBook, BookExportOptions.ORIGINAL)
                                    }
                                }
                            } else {
                                null
                            },
                            onShareBook = if (canExportOrShare && onPrepareShareBook != null) {
                                {
                                    if (shouldPromptExportOptions(displayBook)) {
                                        exportOptionsRequest = displayBook to BookExportMode.ShareFile
                                    } else {
                                        triggerDirectShare(displayBook, BookExportOptions.ORIGINAL)
                                    }
                                }
                            } else {
                                null
                            },
                            onUploadToCloud = if (canUploadToCloud) {
                                { showUploadToCloudSheet = true }
                            } else {
                                null
                            },
                            onReleaseLocalFile = if (canOperateOnShelfFile && onReleaseLocalFile != null) {
                                {
                                    snackbarScope.launch {
                                        if (onReleaseLocalFile().isSuccess) {
                                            snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(
                                                    R.string.book_detail_release_local_success
                                                ),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onRequestRemove = if (canRemoveFromShelf) {
                                { showRemoveDialog = true }
                            } else {
                                null
                            },
                            onRequestPurge = if (isSameAsCommitted && (displayBook.isArchived || !displayBook.isReadable)) {
                                { showPurgeDialog = true }
                            } else {
                                null
                            }
                        )
                    }

                    val sheetBodyContent: @Composable (showDragHandle: Boolean) -> Unit = { showDragHandle ->
                        BookDetailSheet(
                            loadState = loadState,
                            previewBook = displayBook,
                            previewProgress = previewProgress,
                            previewCategories = previewCategories,
                            pagerState = pagerState,
                            isMultiVolumeSeries = isMultiVolumeSeries,
                            isDescriptionExpanded = uiState.isDescriptionExpanded,
                            isBookmarksExpanded = uiState.isBookmarksExpanded,
                            showDragHandle = showDragHandle,
                            onToggleDescription = { handleToggleDescription() },
                            onToggleBookmarks = { onAction(BookDetailAction.ToggleBookmarks) },
                            onSelectChapter = { index, anchor ->
                                onAction(BookDetailAction.OpenChapter(index, displayBook.id, anchor))
                            },
                            onOpenFullToc = { showFullTocSheet = true },
                            onDeleteBookmark = { bookmarkId -> onAction(BookDetailAction.DeleteBookmark(bookmarkId)) },
                            onOpenCategoryEditor = {
                                if (isSameAsCommitted) {
                                    showCategoryDialog = true
                                }
                            },
                            onCopyText = { label, text -> onAction(BookDetailAction.CopyText(label, text)) },
                            onSearchByEntity = { entity -> onAction(BookDetailAction.SearchByEntity(entity)) },
                            onRequestPurge = {
                                if (isSameAsCommitted) {
                                    showPurgeDialog = true
                                }
                            },
                            onRequestAttachLocalSource = if (isSameAsCommitted && onAttachLocalSource != null) {
                                {
                                    attachSourceLauncher.launch(
                                        arrayOf(
                                            "application/epub+zip",
                                            "text/plain",
                                            "application/x-mobipocket-ebook",
                                            "application/vnd.amazon.ebook",
                                            "application/x-fictionbook+xml",
                                            "application/fb2+zip",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            } else {
                                null
                            },
                            onLoadImageBytes = resolvedLoadImageBytes,
                            anchorRegistry = imageAnchorRegistry,
                            onOpenIllustration = { illustration ->
                                activeImagePreview = BookImagePreview(
                                    url = illustration.path,
                                    alt = illustration.alt,
                                    width = illustration.width,
                                    height = illustration.height
                                )
                            },
                            onOpenDiscoverWorkDetail = if (isSameAsCommitted) onOpenDiscoverWorkDetail else null,
                            onCheckRemoteUpdates = if (isSameAsCommitted && onCheckRemoteUpdates != null) {
                                {
                                    snackbarScope.launch {
                                        val result = onCheckRemoteUpdates()
                                        result.onSuccess { check ->
                                            val delta = check.newChapterCount + check.updatedChapterCount
                                            val msg = if (delta > 0) {
                                                currentSnackbarResources.getString(R.string.discover_remote_updates_found, delta)
                                            } else {
                                                currentSnackbarResources.getString(R.string.discover_remote_up_to_date)
                                            }
                                            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                                        }.onFailure {
                                            snackbarHostState.showSnackbar(
                                                currentSnackbarResources.getString(R.string.discover_remote_check_failed),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onEnqueueRemoteUpdate = if (isSameAsCommitted && onEnqueueRemoteUpdate != null) {
                                {
                                    if (onEnqueueRemoteUpdate()) {
                                        snackbarScope.launch {
                                            val snackbarResult = snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(R.string.discover_work_cache_queued),
                                                actionLabel = currentSnackbarResources.getString(R.string.discover_work_view_transfers),
                                                duration = SnackbarDuration.Short
                                            )
                                            if (snackbarResult == SnackbarResult.ActionPerformed) {
                                                onOpenTransfers()
                                            }
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            onClearRemoteCache = if (isSameAsCommitted && onClearRemoteCache != null) {
                                {
                                    snackbarScope.launch {
                                        if (onClearRemoteCache().isSuccess) {
                                            snackbarHostState.showSnackbar(
                                                message = currentSnackbarResources.getString(R.string.discover_remote_cache_cleared),
                                                duration = SnackbarDuration.Short
                                            )
                                        }
                                    }
                                }
                            } else {
                                null
                            },
                            bottomPadding = innerPadding.calculateBottomPadding(),
                            listState = listState
                        )
                    }

                    if (isExpandedTwoPane) {
                        BookDetailExpandedTwoPaneStage(
                            statusBarTop = statusBarTop,
                            bottomPadding = innerPadding.calculateBottomPadding(),
                            modifier = stageModifier,
                            topBarContent = { horizontalPadding ->
                                topActionBarContent({ 0f }, false, horizontalPadding)
                            },
                            heroBodyContent = { coverWidth, horizontalPadding ->
                                BookDetailTwoPaneHeroBody(
                                    book = displayBook,
                                    seriesBooks = effectiveSeriesBooks,
                                    pagerState = pagerState,
                                    coverWidth = coverWidth,
                                    horizontalPadding = horizontalPadding,
                                    canSwipeHero = isMultiVolumeSeries && canSwipeSeries && !isScrubbingSeries,
                                    canSwipeCarousel = canSwipeSeries,
                                    isScrubbingSeries = isScrubbingSeries,
                                    showReadCta = showReadCta,
                                    hasStartedReading = previewHasStartedReading,
                                    imageAnchorRegistry = imageAnchorRegistry,
                                    onPeekCoverBitmap = onPeekCoverBitmap,
                                    onOpenActiveCoverPreview = { targetBook ->
                                        if (targetBook.id != book.id) {
                                            onAction(BookDetailAction.SelectSeriesBook(targetBook.id))
                                        }
                                        activeImagePreview = BookImagePreview(
                                            url = BOOK_COVER_VIRTUAL_URL,
                                            alt = targetBook.title
                                        )
                                    },
                                    onScrubbingSeriesChange = { isScrubbingSeries = it },
                                    onScrubToExactPage = { exactPage -> scrubPageChannel.trySend(exactPage) },
                                    onFinishScrub = { finalIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(finalIndex)
                                        }
                                    },
                                    onStepToIndex = { targetIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(targetIndex)
                                        }
                                    },
                                    onSearchByEntity = { entity -> onAction(BookDetailAction.SearchByEntity(entity)) },
                                    onReadClick = {
                                        onAction(
                                            BookDetailAction.OpenChapter(
                                                chapterIndex = previewResumeChapterIndex,
                                                bookId = displayBook.id
                                            )
                                        )
                                    }
                                )
                            },
                            sheetContent = { sheetBodyContent(false) }
                        )
                    } else {
                        BookDetailCollapsingStage(
                            collapseState = collapseState,
                            modifier = stageModifier,
                            heroContent = {
                                BookDetailHeroSection(
                                    book = displayBook,
                                    seriesBooks = effectiveSeriesBooks,
                                    pagerState = pagerState,
                                    canSwipeHero = isMultiVolumeSeries && canSwipeSeries && !isScrubbingSeries,
                                    showReadCtaSlot = showReadCta,
                                    isScrubbingSeries = isScrubbingSeries,
                                    onScrubbingSeriesChange = { isScrubbingSeries = it },
                                    onScrubToExactPage = { exactPage -> scrubPageChannel.trySend(exactPage) },
                                    onFinishScrub = { finalIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(finalIndex)
                                        }
                                    },
                                    onStepToIndex = { targetIndex ->
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(targetIndex)
                                        }
                                    },
                                    collapseOffset = { collapseState.collapseOffsetPx },
                                    collapseProgress = { collapseState.collapseProgress },
                                    statusBarTop = statusBarTop,
                                    onSearchByEntity = { entity -> onAction(BookDetailAction.SearchByEntity(entity)) },
                                    modifier = Modifier.onSizeChanged { size ->
                                        collapseState.updateHeroHeight(size.height.toFloat())
                                    }
                                )
                            },
                            carouselContent = if (isMultiVolumeSeries) {
                                {
                                    BookDetailCoverCarousel(
                                        carouselBooks = effectiveSeriesBooks,
                                        pagerState = pagerState,
                                        coverWidth = BookDetailDefaults.HeroCoverWidth,
                                        collapseProgress = { collapseState.collapseProgress },
                                        canSwipeCarousel = canSwipeSeries,
                                        isPinnedInteractive = isPinnedInteractive,
                                        isScrubbing = isScrubbingSeries,
                                        imageAnchorRegistry = imageAnchorRegistry,
                                        onPeekCoverBitmap = onPeekCoverBitmap,
                                        onOpenActiveCoverPreview = { targetBook ->
                                            if (targetBook.id != book.id) {
                                                onAction(BookDetailAction.SelectSeriesBook(targetBook.id))
                                            }
                                            activeImagePreview = BookImagePreview(
                                                url = BOOK_COVER_VIRTUAL_URL,
                                                alt = targetBook.title
                                            )
                                        },
                                        onRequestSelectPage = { targetPage ->
                                            coroutineScope.launch {
                                                pagerState.animateScrollToPage(targetPage)
                                            }
                                        }
                                    )
                                }
                            } else {
                                null
                            },
                            readCtaContent = if (showReadCta) {
                                {
                                    BookDetailMorphingReadCta(
                                        hasStartedReading = previewHasStartedReading,
                                        collapseProgress = { collapseState.collapseProgress },
                                        heroHorizontalPaddingPx = collapseState.heroHorizontalPaddingPx,
                                        pinnedRightInsetPx = collapseState.ctaPinnedRightInsetPx,
                                        onClick = {
                                            onAction(
                                                BookDetailAction.OpenChapter(
                                                    chapterIndex = previewResumeChapterIndex,
                                                    bookId = displayBook.id
                                                )
                                            )
                                        }
                                    )
                                }
                            } else {
                                null
                            },
                            sheetContent = { sheetBodyContent(true) },
                            pinnedCardContent = {
                                BookDetailPinnedHeader(
                                    book = displayBook,
                                    showReadCtaSlot = showReadCta,
                                    collapseProgress = { collapseState.collapseProgress },
                                    isInteractive = isPinnedInteractive,
                                    onExpandToTop = {
                                        collapseState.animateTo(
                                            target = 0f,
                                            animationSpec = MotionTokens.smoothPlacement()
                                        )
                                    },
                                    actionBar = {
                                        topActionBarContent({ collapseState.collapseProgress }, true, 4.dp)
                                    }
                                )
                            },
                            coverContent = {
                                BookDetailSingleCover(
                                    book = displayBook,
                                    coverWidth = BookDetailDefaults.HeroCoverWidth,
                                    isMultiVolumeSeries = isMultiVolumeSeries,
                                    isPinnedInteractive = isPinnedInteractive,
                                    collapseState = collapseState,
                                    imageAnchorRegistry = imageAnchorRegistry,
                                    onPeekCoverBitmap = onPeekCoverBitmap,
                                    onOpenCoverPreview = {
                                        activeImagePreview = BookImagePreview(
                                            url = BOOK_COVER_VIRTUAL_URL,
                                            alt = displayBook.title
                                        )
                                    }
                                )
                            }
                        )
                    }

                    exportOptionsRequest?.let { (targetBook, exportMode) ->
                        BookExportOptionsSheet(
                            book = targetBook,
                            mode = exportMode,
                            onConfirm = { options ->
                                exportOptionsRequest = null
                                when (exportMode) {
                                    BookExportMode.ExportToUri -> triggerDirectExport(targetBook, options)
                                    BookExportMode.ShareFile -> triggerDirectShare(targetBook, options)
                                }
                            },
                            onDismiss = { exportOptionsRequest = null },
                        )
                    }

                    if (showFullTocSheet) {
                        BookDetailTocSheet(
                            tocTree = loadState.tocTree,
                            flatItems = loadState.flatItems,
                            totalChapters = loadState.totalChapters,
                            currentChapterIndex = loadState.progress?.resumeChapterIndex ?: 0,
                            onSelectChapter = { index, anchor ->
                                onAction(BookDetailAction.OpenChapter(index, targetAnchor = anchor))
                            },
                            onDismiss = { showFullTocSheet = false }
                        )
                    }

                    var imageViewerMounted by remember { mutableStateOf(false) }
                    if (activeImagePreview != null) imageViewerMounted = true
                    if (imageViewerMounted) {
                        val allowArchiveActions = book.hasLocalSource
                        BookImageViewer(
                            preview = activeImagePreview,
                            bookId = book.id,
                            book = book,
                            isFirstChapterCover = loadState.isFirstChapterCover,
                            illustrations = if (allowArchiveActions) loadState.illustrations else emptyList(),
                            currentChapterIndex = loadState.progress?.resumeChapterIndex ?: 0,
                            currentChapterTitle = book.title,
                            onLoadImageBytes = resolvedLoadImageBytes,
                            onJumpToLocation = if (allowArchiveActions) {
                                { chapterIndex, _, _ ->
                                    activeImagePreview = null
                                    onAction(BookDetailAction.OpenChapter(chapterIndex))
                                }
                            } else {
                                null
                            },
                            onSearchRemoteCovers = if (allowArchiveActions) onSearchRemoteCovers else null,
                            onApplyCoverFromUri = if (allowArchiveActions) onApplyCoverFromUri else null,
                            onApplyCoverFromBytes = if (allowArchiveActions) onApplyCoverFromBytes else null,
                            onApplyCoverFromRemoteCandidate = if (allowArchiveActions) onApplyCoverFromRemoteCandidate else null,
                            onRestoreOriginalCover = if (allowArchiveActions) onRestoreOriginalCover else null,
                            anchorRegistry = imageAnchorRegistry,
                            onDismiss = { activeImagePreview = null }
                        )
                    }
                }
            }
            }
        }
    }
}

private class CreateBookDocumentContract : ActivityResultContract<BookExportSpec, Uri?>() {
    override fun createIntent(context: Context, input: BookExportSpec): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.fileName)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

private fun sharePreparedBookFile(
    context: Context,
    prepared: PreparedShareBook,
    chooserTitle: String
) {
    val contentUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        prepared.file
    )
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = prepared.mimeType
        putExtra(Intent.EXTRA_STREAM, contentUri)
        putExtra(Intent.EXTRA_SUBJECT, prepared.fileName)
        clipData = ClipData.newRawUri(prepared.fileName, contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    context.startActivity(chooser)
}

private fun resolveDocumentDisplayName(context: Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
    return queried?.takeIf(String::isNotBlank)
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
        ?: "book.epub"
}

@Preview(showBackground = true)
@Composable
private fun BookDetailRemoveDialogPreview() {
    MaterialTheme {
        BookDetailRemoveDialog(
            book = Book(
                id = 1L,
                title = "银河铁道之夜",
                author = "宫泽贤治",
                totalChapters = 12,
                source = com.dollchestra.aperire.domain.book.BookSource(
                    bookId = 1L,
                    localFileUri = "content://preview/book.epub",
                    fileSize = 1024L * 1024L,
                    format = "epub",
                    charset = "UTF-8"
                )
            ),
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview(
    name = "Phone Portrait",
    device = "spec:width=411dp,height=915dp,dpi=420",
    showBackground = true
)
@Composable
private fun BookDetailContentPreview() {
    MaterialTheme {
        BookDetailContent(
            uiState = BookDetailUiState(
                loadState = BookDetailLoadState.Ready(
                    book = Book(
                        id = 1L,
                        title = "浮生六记",
                        author = "沈复",
                        description = "清代沈复自传体散文名作，记闺房之乐、闲情记趣、坎坷记愁与浪游记快。",
                        totalChapters = 3,
                        source = com.dollchestra.aperire.domain.book.BookSource(
                            bookId = 1L,
                            localFileUri = "content://preview/book.epub",
                            fileSize = 1024L * 1024L,
                            format = "epub",
                            charset = "UTF-8"
                        )
                    )
                )
            ),
            onAction = {}
        )
    }
}

@Preview(
    name = "Tablet Landscape",
    device = "spec:width=1280dp,height=800dp,dpi=320",
    showBackground = true
)
@Composable
private fun BookDetailTabletLandscapePreview() {
    BookDetailContentPreview()
}

@Preview(
    name = "Tablet Compact Height Overflow",
    device = "spec:width=960dp,height=480dp,dpi=320",
    showBackground = true
)
@Composable
private fun BookDetailCompactHeightTwoPanePreview() {
    MaterialTheme {
        BookDetailContent(
            uiState = BookDetailUiState(
                loadState = BookDetailLoadState.Ready(
                    book = Book(
                        id = 2L,
                        title = "银河铁道之夜与春与修罗全集典藏版（附手稿校勘与导读长卷）",
                        subtitle = "宫泽贤治幻想文学经典合集",
                        originalTitle = "銀河鉄道の夜・春と修羅",
                        author = "宫泽贤治",
                        translator = "周作人",
                        series = "日本近代文学文库",
                        seriesPosition = 1f,
                        description = "收录宫泽贤治代表童话与心象素描诗集，呈现清澄而深邃的星空叙事。",
                        totalChapters = 12,
                        source = com.dollchestra.aperire.domain.book.BookSource(
                            bookId = 2L,
                            localFileUri = "content://preview/book2.epub",
                            fileSize = 2048L * 1024L,
                            format = "epub",
                            charset = "UTF-8"
                        )
                    )
                )
            ),
            onAction = {}
        )
    }
}
