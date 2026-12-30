package com.dollchestra.aperire.ui.reader

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookNotesMarkdownLabels
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.book.matchesPlainBookmarkOffset
import com.dollchestra.aperire.domain.reader.AutoScrollMode
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.BookSearchHighlight
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ChapterSeekMode
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.DEFAULT_DOCK_ACTION_ORDER
import com.dollchestra.aperire.domain.reader.JumpTrailDisplayMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderStatusBarMath
import com.dollchestra.aperire.domain.reader.ReadingAnchor
import com.dollchestra.aperire.domain.reader.ReadingJumpHistory
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingTimerSnapshot
import com.dollchestra.aperire.domain.reader.ScreenOrientation
import com.dollchestra.aperire.domain.reader.SelectionAnchorMath
import com.dollchestra.aperire.domain.reader.SideEdgeComponent
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.domain.reader.StatusBarComponent
import com.dollchestra.aperire.domain.reader.TtsHighlightTarget
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.domain.reader.UserFootnotePatchDto
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.components.book.BookImageAnchor
import com.dollchestra.aperire.ui.components.book.BookImagePreview
import com.dollchestra.aperire.ui.components.book.BookImageViewer
import com.dollchestra.aperire.ui.components.book.rememberBookThemeSeed
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.PredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.rememberPredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.LocalAppearanceSettings
import com.dollchestra.aperire.ui.navigation.findActivity
import com.dollchestra.aperire.ui.reader.chrome.BookmarkNoteEditorSheet
import com.dollchestra.aperire.ui.reader.chrome.DockActionItem
import com.dollchestra.aperire.ui.reader.chrome.FootnoteEditorRequest
import com.dollchestra.aperire.ui.reader.chrome.FootnoteEditorSheet
import com.dollchestra.aperire.ui.reader.chrome.ProcessTextHelper
import com.dollchestra.aperire.ui.reader.chrome.ReaderAutoTurnPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderAutoTurnSheet
import com.dollchestra.aperire.ui.reader.chrome.formatAutoScrollLinesPerSec
import com.dollchestra.aperire.ui.reader.chrome.ReaderBrightnessPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderBottomBarMode
import com.dollchestra.aperire.ui.reader.chrome.ReaderDock
import com.dollchestra.aperire.ui.reader.chrome.ReaderDockPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderFootnotePopoverOverlay
import com.dollchestra.aperire.ui.reader.chrome.ReaderJumpTrailOverlay
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationSheet
import com.dollchestra.aperire.ui.reader.chrome.ReaderNavigationTab
import com.dollchestra.aperire.ui.reader.chrome.ReaderSearchCapsuleFlightOverlay
import com.dollchestra.aperire.ui.reader.chrome.ReaderSearchDockContent
import com.dollchestra.aperire.ui.reader.chrome.ReaderSearchSheet
import com.dollchestra.aperire.ui.reader.chrome.computeOriginOnScreen
import com.dollchestra.aperire.ui.reader.chrome.rememberReaderSearchCapsuleFlightState
import com.dollchestra.aperire.ui.reader.chrome.ReaderSelectionToolbar
import com.dollchestra.aperire.ui.reader.chrome.ReaderSideEdgeRails
import com.dollchestra.aperire.ui.reader.chrome.SideEdgeTokens
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarMetrics
import com.dollchestra.aperire.ui.reader.chrome.ReaderStatusBarOverlay
import com.dollchestra.aperire.ui.reader.chrome.ReaderTopBar
import com.dollchestra.aperire.ui.reader.chrome.ReaderTtsDockContent
import com.dollchestra.aperire.ui.reader.chrome.ReaderTtsPanel
import com.dollchestra.aperire.ui.reader.chrome.ReaderTtsSheet
import com.dollchestra.aperire.ui.reader.engine.LocalSnapshotObstructionTracker
import com.dollchestra.aperire.ui.reader.engine.ReaderCanvas
import com.dollchestra.aperire.ui.reader.engine.ReaderCanvasState
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineHandle
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import com.dollchestra.aperire.ui.reader.engine.SnapshotObstructionTracker
import com.dollchestra.aperire.ui.reader.settings.ReaderSettingsSheet
import com.dollchestra.aperire.ui.reader.settings.rememberReaderSettingsSheetState
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private val SCROLL_EDGE_FADE_SIZE = 28.dp
private val DEFAULT_SELECTION_TOOLBAR_WIDTH = 180.dp
private val DEFAULT_SELECTION_TOOLBAR_HEIGHT = 44.dp
private const val ONLINE_LOADING_DELAY_MS = 250L
private const val TTS_DOCK_HANDOFF_TIMEOUT_MS = 1_500L

// region 1. Entry & Orchestration
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    isOpeningAsCover: Boolean = false,
    onBack: () -> Unit,
    onNavigateToBookDetail: ((Long) -> Unit)? = null,
    onNavigateToDiscoverWorkDetail: ((extensionId: String, workId: String) -> Unit)? = null,
    onOpenExtensionLogin: ((extensionId: String) -> Unit)? = null,
    onActiveBookChange: (Long) -> Unit = {},
    onNavigateToCustomCss: () -> Unit = {},
    onNavigateToFontSettings: () -> Unit = {},
    coverBackdropAlphaProvider: () -> Float = { 1f },
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false,
    isTransitionTargetVisible: Boolean = true,
    isParentTransitioning: Boolean = false,
    onCoverChapterChanged: (Boolean) -> Unit = {},
    appDarkTheme: Boolean? = null,
    onInitialContentReady: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val ttsState by viewModel.ttsState.collectAsState()
    val autoTurnState by viewModel.autoTurnState.collectAsState()

    val latestOnActiveBookChange by rememberUpdatedState(onActiveBookChange)
    LaunchedEffect(uiState.book?.id) {
        uiState.book?.id?.takeIf { it > 0L }?.let(latestOnActiveBookChange)
    }

    val isCurrentBookTtsActive = ttsState.isActive && ttsState.bookId == uiState.book?.id
    val activeTtsHighlight = remember(ttsState, uiState.book?.id) {
        ttsState.highlightTargetFor(uiState.book?.id)
    }

    val context = LocalContext.current
    val haptics = AperireHaptics.current

    var previewFollowSystemBrightness by remember(settings.followSystemBrightness) {
        mutableStateOf(settings.followSystemBrightness)
    }
    var previewCustomBrightness by remember(settings.customBrightness, settings.followSystemBrightness) {
        mutableFloatStateOf(
            if (settings.followSystemBrightness) {
                readSystemBrightnessFraction(context) ?: settings.customBrightness
            } else {
                settings.customBrightness
            }
        )
    }
    var previewEyeCareWarmth by remember(settings.eyeCareWarmth) {
        mutableFloatStateOf(settings.eyeCareWarmth)
    }

    ReaderBrightnessEffect(followSystem = previewFollowSystemBrightness, brightness = previewCustomBrightness)
    ReaderScreenOrientationEffect(orientation = settings.screenOrientation)
    ReaderKeepScreenOnEffect(
        keepScreenOn = settings.keepScreenOn || (autoTurnState.isRunning && settings.autoTurnKeepScreenOn)
    )
    val sessionKey = remember(viewModel) { Any() }
    ReaderReadingSessionEffect(
        sessionKey = sessionKey,
        isParentTransitioning = isParentTransitioning,
        onResumeSession = viewModel::resumeReadingSession,
        onPauseSession = viewModel::pauseReadingSession,
        onPruneJumpHistory = viewModel::pruneExpiredJumpHistory,
        onResumeAfterLogin = viewModel::onResumeAfterPotentialLogin,
        onFlushProgress = viewModel::flushProgress
    )

    var chromeMode by rememberSaveable(stateSaver = ReaderChromeModeSaver) {
        mutableStateOf<ReaderChromeMode>(ReaderChromeMode.Immersive)
    }
    var hasInitialContentPainted by remember(viewModel) { mutableStateOf(false) }
    val shouldObserveAdjacentBooks = (hasInitialContentPainted && settings.pullToSwitchBook) ||
        chromeMode is ReaderChromeMode.Modal.Navigation
    val adjacentBooksState = if (shouldObserveAdjacentBooks) {
        viewModel.adjacentBooksState.collectAsState().value
    } else {
        remember { ReaderAdjacentBooksState() }
    }
    var engineController by remember { mutableStateOf<ReaderEngineHandle?>(null) }
    var canvasBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var activeGalleryAnchor by remember { mutableStateOf<BookImageAnchor?>(null) }
    var isJumpTrailMenuOpen by remember { mutableStateOf(false) }
    var activeSideEdgeDragSide by remember { mutableStateOf<SideEdgeSlot?>(null) }
    var autoTurnSpeedHudEpoch by remember { mutableLongStateOf(0L) }
    var showAutoTurnSpeedHud by remember { mutableStateOf(false) }
    var pendingTtsDockHandoff by remember { mutableStateOf(false) }
    var isSearchSheetDismissingToDock by remember { mutableStateOf(false) }
    val searchCapsuleFlightState = rememberReaderSearchCapsuleFlightState()

    LaunchedEffect(autoTurnSpeedHudEpoch) {
        if (autoTurnSpeedHudEpoch == 0L) return@LaunchedEffect
        showAutoTurnSpeedHud = true
        delay(1_100L)
        showAutoTurnSpeedHud = false
    }
    LaunchedEffect(pendingTtsDockHandoff, isCurrentBookTtsActive, ttsState.status, chromeMode) {
        if (!pendingTtsDockHandoff) return@LaunchedEffect
        when {
            ttsState.status == TtsPlaybackStatus.Error -> {
                pendingTtsDockHandoff = false
                if (chromeMode is ReaderChromeMode.Immersive) {
                    chromeMode = chromeMode.reduce(ChromeEvent.OpenReadAloud)
                }
            }
            isCurrentBookTtsActive || chromeMode !is ReaderChromeMode.Immersive -> {
                pendingTtsDockHandoff = false
            }
            else -> {
                delay(TTS_DOCK_HANDOFF_TIMEOUT_MS)
                pendingTtsDockHandoff = false
            }
        }
    }
    LaunchedEffect(chromeMode) {
        if (chromeMode !is ReaderChromeMode.Modal.Search) {
            isSearchSheetDismissingToDock = false
        }
    }

    val isControlsVisible = chromeMode is ReaderChromeMode.Controls
    val activeDockPanel = (chromeMode as? ReaderChromeMode.Controls)?.activePanel ?: ReaderDockPanel.Progress
    val isChromeBlockingReading = isControlsVisible || chromeMode is ReaderChromeMode.Modal
    val isContentReady = uiState.contentState is BookContentState.Ready
    val isTerminalFailure = uiState.contentState is BookContentState.Empty || uiState.contentState is BookContentState.Error
    val searchHighlight by viewModel.searchHighlight.collectAsState()
    val isSearchInspectingActive by viewModel.isSearchInspecting.collectAsState()
    LaunchedEffect(chromeMode, isSearchInspectingActive, isSearchSheetDismissingToDock) {
        val canKeepFlight = isSearchInspectingActive && (
            chromeMode is ReaderChromeMode.Immersive ||
                (chromeMode is ReaderChromeMode.Modal.Search && isSearchSheetDismissingToDock)
            )
        if (!canKeepFlight && searchCapsuleFlightState.isFlying) {
            searchCapsuleFlightState.cancel()
        }
    }
    val canvasSearchHighlight = if (chromeMode is ReaderChromeMode.Modal.Search || isSearchInspectingActive) {
        searchHighlight
    } else {
        BookSearchHighlight()
    }

    val resolvedWritingLayout = remember(
        uiState.book?.primaryWritingMode,
        uiState.book?.pageProgressionDirection,
        uiState.book?.language,
        settings.writingMode
    ) {
        uiState.book?.resolveWritingLayout(settings.writingMode)
    }
    val isVerticalWriting = resolvedWritingLayout?.isVertical == true

    LaunchedEffect(isCurrentBookTtsActive, ttsState.autoFollow, ttsState.chapterIndex, isContentReady) {
        if (isCurrentBookTtsActive && ttsState.autoFollow && isContentReady) {
            val targetChapter = ttsState.chapterIndex
            if (targetChapter in uiState.chapters.indices && targetChapter != uiState.currentChapterIndex) {
                viewModel.switchChapter(
                    chapterIndex = targetChapter,
                    targetCharOffset = ttsState.currentSegment?.blockIndex ?: 0,
                    isJump = false
                )
            }
        }
    }

    LaunchedEffect(isTerminalFailure) {
        if (isTerminalFailure && chromeMode !is ReaderChromeMode.Immersive) {
            chromeMode = ReaderChromeMode.Immersive
        }
    }

    var isControlsPrewarmed by remember { mutableStateOf(false) }
    LaunchedEffect(isParentTransitioning) {
        if (!isParentTransitioning && !isControlsPrewarmed) {
            withFrameNanos { }
            isControlsPrewarmed = true
        }
    }
    val isActionsReady = (isControlsVisible || isControlsPrewarmed) && isContentReady

    val currentOnBack by rememberUpdatedState(onBack)
    val handleBack: () -> Unit = remember { { currentOnBack() } }

    val chromeControlsActions = remember(viewModel) {
        ReaderChromeControlsActions(
            onToggleBookmark = viewModel::toggleBookmarkAtCurrentOffset,
            onCycleThemeMode = viewModel::cycleThemeMode,
            onTogglePageMode = viewModel::togglePageMode,
            onJumpBack = viewModel::jumpBack,
            onToggleBookStyle = viewModel::toggleBookStyle,
            onToggleKeepScreenOn = viewModel::toggleKeepScreenOn,
            onToggleOneHandedMode = viewModel::toggleOneHandedMode,
            onCycleScreenOrientation = viewModel::cycleScreenOrientation,
            onCycleWritingMode = viewModel::cycleWritingMode,
            onCycleChineseConversion = viewModel::cycleChineseConversion,
            onAddOnlineBookToShelf = viewModel::addCurrentOnlineBookToShelf,
            onSeekToGlobalProgress = viewModel::seekToGlobalProgress,
            onSwitchChapter = { index, offset ->
                viewModel.switchChapter(chapterIndex = index, targetCharOffset = offset, isJump = false)
            },
            onUpdateDockActionOrder = viewModel::updateDockActionOrder,
            onToggleAutoTurnRunning = {
                val nextRunning = !viewModel.autoTurnState.value.isRunning
                viewModel.setAutoTurnRunning(nextRunning)
                if (nextRunning) {
                    chromeMode = chromeMode.reduce(ChromeEvent.DismissControls)
                }
            },
            onStopAutoTurn = { viewModel.stopAutoTurn(resetStopMode = true) },
            onCommitAutoTurnInterval = viewModel::updateAutoTurnIntervalSeconds,
            onCommitAutoScrollSpeed = viewModel::updateAutoScrollLinesPerSec,
            onToggleTtsPlayPause = {
                val currentTts = viewModel.ttsState.value
                val isCurrentPlayingOrPreparing = currentTts.bookId == viewModel.uiState.value.book?.id &&
                    (currentTts.isPlaying || currentTts.status == TtsPlaybackStatus.Preparing)
                viewModel.toggleTtsPlayPause()
                if (!isCurrentPlayingOrPreparing) {
                    pendingTtsDockHandoff = true
                    chromeMode = chromeMode.reduce(ChromeEvent.DismissControls)
                }
            },
            onStopTts = {
                pendingTtsDockHandoff = false
                viewModel.stopTts()
            },
            onSkipTtsPreviousSentence = viewModel::skipTtsPreviousSentence,
            onSkipTtsNextSentence = viewModel::skipTtsNextSentence,
            onUpdateBrightness = viewModel::updateBrightness,
            onUpdateEyeCareWarmth = viewModel::updateEyeCareWarmth
        )
    }

    val modalsActions = remember(viewModel) {
        ReaderModalsActions(
            onSelectChapter = { chapterIndex, targetAnchor ->
                viewModel.switchChapter(chapterIndex = chapterIndex, targetAnchor = targetAnchor)
            },
            onSelectBookmark = viewModel::jumpToBookmark,
            onTogglePinBookmark = viewModel::togglePinBookmark,
            onDeleteBookmark = viewModel::deleteBookmark,
            onDeleteBookmarkByUuid = viewModel::deleteBookmarkByUuid,
            onSaveBookmarkNote = viewModel::saveBookmarkNote,
            onSaveCustomFootnote = viewModel::saveCustomFootnote,
            onOverrideNativeFootnote = viewModel::overrideNativeFootnote,
            onHideNativeFootnote = viewModel::hideNativeFootnote,
            onRestoreNativeFootnote = viewModel::restoreNativeFootnote,
            onBuildNotesMarkdown = viewModel::buildNotesMarkdown,
            onSelectRelatedBook = viewModel::selectRelatedBook,
            onResolveImageBytes = viewModel::resolveImageBytes,
            onJumpToImageLocation = { chapterIndex, blockIndex, imagePath ->
                viewModel.switchChapter(
                    chapterIndex = chapterIndex,
                    targetCharOffset = blockIndex,
                    targetImagePath = imagePath
                )
            },
            onSearchRemoteCovers = viewModel::searchRemoteCovers,
            onLoadRemotePreviewBytes = viewModel::fetchRemoteCoverPreviewBytes,
            onApplyCoverFromUri = viewModel::applyCoverFromUri,
            onApplyCoverFromBytes = viewModel::applyCoverFromBytes,
            onApplyCoverFromRemoteCandidate = viewModel::applyCoverFromRemoteCandidate,
            onRestoreOriginalCover = viewModel::restoreOriginalCover,
            onEnsureTtsCatalogLoaded = viewModel::ensureTtsCatalogLoaded,
            onUpdateTtsSpeechRate = viewModel::updateTtsSpeechRate,
            onUpdateTtsPitch = viewModel::updateTtsPitch,
            onSetTtsAutoFollow = viewModel::setTtsAutoFollow,
            onSetTtsStopOnExitReader = viewModel::setTtsStopOnExitReader,
            onSetTtsSleepTimer = viewModel::setTtsSleepTimer,
            onSelectTtsEngine = viewModel::selectTtsEngine,
            onSelectTtsVoice = viewModel::selectTtsVoice,
            onSelectAutoScrollMode = viewModel::updateAutoScrollMode,
            onCommitAutoTurnInterval = viewModel::updateAutoTurnIntervalSeconds,
            onCommitAutoScrollSpeed = viewModel::updateAutoScrollLinesPerSec,
            onSelectAutoTurnStopMode = viewModel::selectAutoTurnStopMode,
            onToggleAutoTurnHoldToPause = viewModel::updateAutoTurnHoldToPause,
            onToggleAutoTurnShowProgress = viewModel::updateAutoTurnShowProgress,
            onToggleAutoTurnKeepScreenOn = viewModel::updateAutoTurnKeepScreenOn,
            onToggleAutoTurnVolumeKeySpeed = viewModel::updateAutoTurnVolumeKeySpeed,
            onPrepareSearchSheet = viewModel::prepareSearchSheet,
            onUpdateSearchQuery = viewModel::updateSearchQuery,
            onUpdateSearchOptions = viewModel::updateSearchOptions,
            onRequestSearchChapterMatches = viewModel::requestSearchChapterMatches,
            onJumpToSearchMatch = viewModel::jumpToSearchMatch,
            onClearSearch = viewModel::clearSearch,
            onRemoveSearchHistoryQuery = viewModel::removeSearchHistoryQuery,
            onClearSearchHistory = viewModel::clearSearchHistory,
        )
    }

    val chromeBackProgressState = rememberPredictiveBackProgressState()
    val isSearchInspecting = chromeMode is ReaderChromeMode.Immersive && isSearchInspectingActive
    ScopedNavigationBackHandler(
        progressState = chromeBackProgressState,
        isBackEnabled = chromeMode !is ReaderChromeMode.Immersive || isJumpTrailMenuOpen || isSearchInspecting,
        onBackComplete = {
            if (isJumpTrailMenuOpen) {
                isJumpTrailMenuOpen = false
                return@ScopedNavigationBackHandler
            }
            if (isSearchInspecting) {
                viewModel.clearSearch()
                return@ScopedNavigationBackHandler
            }
            val shouldClearSelection = chromeMode is ReaderChromeMode.TextSelection
            chromeMode = chromeMode.reduce(ChromeEvent.HandleBack)
            if (shouldClearSelection) {
                engineController?.clearSelection()
            }
        },
    )
    val latestChromeMode by rememberUpdatedState(chromeMode)
    val bookDynamicColorEnabled = LocalAppearanceSettings.current.bookDynamicColor
    val bookThemeSeed = rememberBookThemeSeed(
        book = uiState.book,
        enabled = bookDynamicColorEnabled,
    )

    ReadingThemeProvider(
        settings = settings,
        bookThemeSeed = bookThemeSeed,
    ) {
        val readingColors = LocalReadingColors.current
        val clipboardManager = LocalClipboardManager.current
        val resources = LocalResources.current

        val isCoverChapter = when (uiState.contentState) {
            is BookContentState.Empty, is BookContentState.Error -> false
            is BookContentState.Loading -> if (uiState.book != null && uiState.chapters.isNotEmpty()) {
                uiState.isCurrentChapterCover
            } else {
                isOpeningAsCover
            }
            is BookContentState.Ready -> uiState.isCurrentChapterCover
        }

        val keyboardScope = when {
            isJumpTrailMenuOpen -> ReaderKeyboardScope.Overlay
            chromeMode is ReaderChromeMode.Modal -> ReaderKeyboardScope.Overlay
            chromeMode is ReaderChromeMode.TextSelection -> ReaderKeyboardScope.TextSelection
            chromeMode is ReaderChromeMode.Controls -> ReaderKeyboardScope.Controls
            else -> ReaderKeyboardScope.Immersive
        }
        ReaderKeyboardEffect(
            enabled = isContentReady && isTransitionTargetVisible && !isParentTransitioning,
            scope = keyboardScope,
            isRtlProgression = resolvedWritingLayout?.isRtl == true,
            hasActiveSearchInspecting = isSearchInspecting,
            shortcutOverrides = settings.keyboardShortcutOverrides,
            onAction = { action ->
                when (action) {
                    ReaderKeyAction.NextPage -> {
                        if (isCoverChapter) {
                            if (uiState.currentChapterIndex < uiState.chapters.lastIndex) {
                                if (settings.hapticFeedback) haptics.tick()
                                viewModel.switchChapter(uiState.currentChapterIndex + 1, isJump = false)
                            } else if (settings.boundaryHapticFeedback) {
                                haptics.threshold()
                            }
                        } else {
                            engineController?.requestPageTurn(forward = true)
                        }
                    }
                    ReaderKeyAction.PrevPage -> {
                        if (isCoverChapter) {
                            if (settings.boundaryHapticFeedback) haptics.threshold()
                        } else {
                            engineController?.requestPageTurn(forward = false)
                        }
                    }
                    ReaderKeyAction.NextChapter -> {
                        if (uiState.currentChapterIndex < uiState.chapters.lastIndex) {
                            chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                            viewModel.switchChapter(uiState.currentChapterIndex + 1, isJump = false)
                        }
                    }
                    ReaderKeyAction.PrevChapter -> {
                        if (uiState.currentChapterIndex > 0) {
                            chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                            viewModel.switchChapter(uiState.currentChapterIndex - 1, isJump = false)
                        }
                    }
                    ReaderKeyAction.ToggleControls -> {
                        if (chromeMode is ReaderChromeMode.TextSelection) {
                            engineController?.clearSelection()
                        }
                        chromeMode = chromeMode.reduce(ChromeEvent.ToggleControls)
                    }
                    ReaderKeyAction.DismissOverlay -> {
                        if (isJumpTrailMenuOpen) {
                            isJumpTrailMenuOpen = false
                        } else if (isSearchInspecting) {
                            viewModel.clearSearch()
                        } else {
                            val shouldClearSelection = chromeMode is ReaderChromeMode.TextSelection
                            chromeMode = chromeMode.reduce(ChromeEvent.HandleBack)
                            if (shouldClearSelection) {
                                engineController?.clearSelection()
                            }
                        }
                    }
                    ReaderKeyAction.CopySelection -> {
                        val selectedText = (chromeMode as? ReaderChromeMode.TextSelection)
                            ?.event?.selectedText.orEmpty()
                        if (selectedText.isNotBlank()) {
                            clipboardManager.setText(AnnotatedString(selectedText))
                            haptics.confirm()
                            Toast.makeText(
                                context,
                                resources.getString(R.string.reader_selection_copied_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        chromeMode = chromeMode.reduce(ChromeEvent.ClearSelection)
                        engineController?.clearSelection()
                    }
                    ReaderKeyAction.ToggleBookmark -> chromeControlsActions.onToggleBookmark()
                    ReaderKeyAction.OpenSearch -> chromeMode = chromeMode.reduce(ChromeEvent.OpenSearch)
                    ReaderKeyAction.OpenToc -> chromeMode = chromeMode.reduce(ChromeEvent.OpenNavigation(ReaderNavigationTab.Toc))
                    ReaderKeyAction.OpenSettings -> chromeMode = chromeMode.reduce(ChromeEvent.OpenSettings)
                    ReaderKeyAction.ToggleTts -> chromeControlsActions.onToggleTtsPlayPause()
                    ReaderKeyAction.ToggleAutoTurn -> chromeControlsActions.onToggleAutoTurnRunning()
                }
            },
        )

        val latestOnCoverChapterChanged by rememberUpdatedState(onCoverChapterChanged)
        LaunchedEffect(isCoverChapter) { latestOnCoverChapterChanged(isCoverChapter) }

        val latestOnInitialContentReady by rememberUpdatedState(onInitialContentReady)
        val notifyInitialContentReady: () -> Unit = {
            hasInitialContentPainted = true
            latestOnInitialContentReady()
        }
        LaunchedEffect(isTerminalFailure, isContentReady, isCoverChapter) {
            if (isTerminalFailure || (isContentReady && isCoverChapter)) {
                notifyInitialContentReady()
            }
        }

        ReaderSystemBarsSyncEffect(
            isParentTransitioning = isParentTransitioning,
            isTransitionTargetVisible = isTransitionTargetVisible,
            isSystemBarsVisible = chromeMode.showsSystemBars,
            showSystemStatusBar = settings.showSystemStatusBar && chromeMode !is ReaderChromeMode.Modal.Gallery,
            isDarkReadingTheme = readingColors.isDark,
            isCoverChapter = isCoverChapter,
            appDarkTheme = appDarkTheme
        )

        val currentChapterTitle = uiState.currentDisplayChapterTitle
        val loginActionForAuthError: ((Boolean) -> (() -> Unit)?) = { isAuthError ->
            val extId = uiState.onlineExtensionId
            if (isAuthError && !extId.isNullOrBlank() && onOpenExtensionLogin != null) {
                { onOpenExtensionLogin(extId) }
            } else {
                null
            }
        }

        val rootView = LocalView.current
        val snapshotObstructionTracker = remember { SnapshotObstructionTracker() }
        CompositionLocalProvider(LocalSnapshotObstructionTracker provides snapshotObstructionTracker) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    computeOriginOnScreen(rootView, coords)?.let {
                        searchCapsuleFlightState.rootOriginOnScreen = it
                    }
                }
        ) {
            ReaderBackgroundLayer(
                targetColor = readingColors.background,
                isCoverChapter = isCoverChapter,
                coverBackdropAlphaProvider = coverBackdropAlphaProvider
            )

            if (isTerminalFailure) {
                val loadFailedReason = (uiState.contentState as? BookContentState.Error)
                    ?.reason as? BookContentErrorReason.LoadFailed
                ReaderContentFallbackView(
                    contentState = uiState.contentState,
                    onBack = handleBack,
                    onRetry = if (uiState.isOnlineStreaming) viewModel::retryCurrentChapter else null,
                    onLogin = loginActionForAuthError(
                        loadFailedReason?.onlineErrorKind == ReaderOnlineErrorKind.AUTH_REQUIRED
                    ),
                )
            } else {
                val allBookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
                val allNativePatches by viewModel.nativeFootnotePatches.collectAsStateWithLifecycle()
                val currentChapterFootnotePatches = remember(allBookmarks, allNativePatches, uiState.currentChapterIndex) {
                    val chapterIdx = uiState.currentChapterIndex
                    if (chapterIdx < 0) {
                        emptyList()
                    } else {
                        buildList {
                            allBookmarks
                                .asSequence()
                                .filter { it.chapterIndex == chapterIdx && it.isInlineFootnote && !it.isDeleted }
                                .forEach { fn ->
                                    add(
                                        UserFootnotePatchDto(
                                            footnoteUuid = fn.bookmarkUuid,
                                            op = "CUSTOM",
                                            startCharOffset = fn.charOffset,
                                            endCharOffset = fn.endCharOffset,
                                            quote = fn.quote.takeIf { it.isNotBlank() },
                                            textPrefix = fn.textPrefix.takeIf { it.isNotBlank() },
                                            textSuffix = fn.textSuffix.takeIf { it.isNotBlank() },
                                            isCrossBlock = fn.isCrossBlock,
                                            content = fn.content.takeIf { it.isNotBlank() },
                                        )
                                    )
                                }
                            allNativePatches
                                .asSequence()
                                .filter { it.chapterIndex == chapterIdx && !it.isDeleted }
                                .forEach { patch ->
                                    add(
                                        UserFootnotePatchDto(
                                            footnoteUuid = patch.patchUuid,
                                            op = patch.op.name,
                                            nativeKey = patch.nativeKey,
                                            nativeAnchorId = patch.nativeAnchorId,
                                            content = patch.content.takeIf { it.isNotBlank() },
                                        )
                                    )
                                }
                        }
                    }
                }
                val canvasState = remember(
                    uiState.book?.id,
                    uiState.book?.bookUuid,
                    uiState.chapters,
                    uiState.isEphemeralOnline,
                    uiState.chapterLoadStatus,
                    uiState.currentChapterIndex,
                    uiState.seekRequestId,
                    uiState.initialCharOffset,
                    uiState.initialChapterProgress,
                    uiState.targetImagePath,
                    uiState.targetAnchor,
                    uiState.contentState,
                    settings,
                    isChromeBlockingReading,
                    isCoverChapter,
                    canvasSearchHighlight,
                    activeTtsHighlight,
                    currentChapterFootnotePatches,
                    ttsState.autoFollow,
                    isCurrentBookTtsActive,
                    ttsState.isPlaying,
                    autoTurnState,
                    adjacentBooksState.prevBook,
                    adjacentBooksState.nextBook
                ) {
                    ReaderCanvasState(
                        uiState = uiState,
                        settings = settings,
                        showControls = isChromeBlockingReading,
                        searchHighlight = canvasSearchHighlight,
                        ttsHighlight = activeTtsHighlight,
                        chapterFootnotePatches = currentChapterFootnotePatches,
                        ttsAutoFollow = ttsState.autoFollow,
                        isTtsPlaying = isCurrentBookTtsActive && ttsState.isPlaying,
                        isAutoTurnRunning = autoTurnState.isRunning,
                        autoTurnStopMode = autoTurnState.stopMode,
                        onAutoTurnStop = { viewModel.stopAutoTurn(resetStopMode = true) },
                        onAdjustAutoTurnSpeed = { faster ->
                            viewModel.adjustAutoTurnSpeedByStep(faster)
                            autoTurnSpeedHudEpoch += 1L
                        },
                        onPeekCoverBitmaps = viewModel::peekCachedCoverBitmaps,
                        onResolveCoverBitmaps = viewModel::loadCoverBitmaps,
                        onToggleControls = {
                            if (uiState.contentState is BookContentState.Ready) {
                                if (chromeMode is ReaderChromeMode.TextSelection) {
                                    engineController?.clearSelection()
                                }
                                chromeMode = chromeMode.reduce(ChromeEvent.ToggleControls)
                            }
                        },
                        onTapAction = { action ->
                            if (uiState.contentState is BookContentState.Ready) {
                                if (settings.hapticFeedback) haptics.click()
                                viewModel.handleTapAction(action)
                            }
                        },
                        onDoubleTap = {
                            if (uiState.contentState is BookContentState.Ready) {
                                if (settings.hapticFeedback) haptics.click()
                                viewModel.handleDoubleTap()
                            }
                        },
                        onCoverLongPress = { coverRectInRoot, coverBitmap ->
                            if (uiState.contentState is BookContentState.Ready) {
                                activeGalleryAnchor = coverRectInRoot?.let {
                                    BookImageAnchor(rectInRoot = it, placeholder = coverBitmap)
                                }
                                chromeMode = chromeMode.reduce(
                                    ChromeEvent.OpenGallery(
                                        BookImagePreview(url = BOOK_COVER_VIRTUAL_URL, alt = uiState.book?.title)
                                    )
                                )
                            }
                        },
                        onImageLongPress = { event ->
                            if (uiState.contentState is BookContentState.Ready) {
                                if (chromeMode is ReaderChromeMode.TextSelection) {
                                    engineController?.clearSelection()
                                }
                                val normRect = event.rect
                                activeGalleryAnchor = if (normRect != null && normRect.isValid && !canvasBoundsInRoot.isEmpty) {
                                    BookImageAnchor(
                                        rectInRoot = Rect(
                                            left = canvasBoundsInRoot.left + normRect.left * canvasBoundsInRoot.width,
                                            top = canvasBoundsInRoot.top + normRect.top * canvasBoundsInRoot.height,
                                            right = canvasBoundsInRoot.left + normRect.right * canvasBoundsInRoot.width,
                                            bottom = canvasBoundsInRoot.top + normRect.bottom * canvasBoundsInRoot.height
                                        )
                                    )
                                } else {
                                    null
                                }
                                chromeMode = chromeMode.reduce(
                                    ChromeEvent.OpenGallery(
                                        BookImagePreview(
                                            url = event.url,
                                            alt = event.alt,
                                            width = event.width,
                                            height = event.height
                                        )
                                    )
                                )
                            }
                        },
                        onFootnoteTap = { event ->
                            if (uiState.contentState is BookContentState.Ready) {
                                if (chromeMode is ReaderChromeMode.TextSelection) {
                                    engineController?.clearSelection()
                                }
                                chromeMode = chromeMode.reduce(ChromeEvent.OpenFootnote(event))
                            }
                        },
                        onPrevChapter = {
                            if (uiState.contentState is BookContentState.Ready && uiState.currentChapterIndex > 0) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                viewModel.switchChapterToLastPage(uiState.currentChapterIndex - 1)
                            }
                        },
                        onNextChapter = {
                            val canAdvance = uiState.contentState is BookContentState.Ready &&
                                uiState.currentChapterIndex < uiState.chapters.lastIndex
                            if (canAdvance) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                viewModel.switchChapter(uiState.currentChapterIndex + 1, isJump = false)
                            }
                        },
                        onRevertChapterTurn = { chapterIndex, toEnd ->
                            if (uiState.contentState is BookContentState.Ready && chapterIndex in uiState.chapters.indices) {
                                if (toEnd) {
                                    viewModel.switchChapterToLastPage(chapterIndex)
                                } else {
                                    viewModel.switchChapter(chapterIndex, isJump = false)
                                }
                            }
                        },
                        prevBook = adjacentBooksState.prevBook,
                        nextBook = adjacentBooksState.nextBook,
                        onPrevBook = {
                            if (uiState.contentState is BookContentState.Ready && settings.pullToSwitchBook) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                viewModel.switchToPrevBook()
                            }
                        },
                        onNextBook = {
                            if (uiState.contentState is BookContentState.Ready && settings.pullToSwitchBook) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                viewModel.switchToNextBook()
                            }
                        },
                        onSelectChapter = { newIndex ->
                            if (uiState.contentState is BookContentState.Ready && newIndex in uiState.chapters.indices) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                viewModel.switchChapter(newIndex)
                            }
                        },
                        onSelectChapterWithAnchor = { newIndex, anchor ->
                            if (uiState.contentState is BookContentState.Ready && newIndex in uiState.chapters.indices) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                                viewModel.switchChapter(newIndex, targetAnchor = anchor)
                            }
                        },
                        onProgressUpdate = { chapterIndex, offset, chapterProgress, currentPage, totalPages, epoch, snippet, activeAnchor ->
                            viewModel.updateProgress(
                                chapterIndex = chapterIndex,
                                charOffset = offset,
                                chapterProgress = chapterProgress,
                                currentPage = currentPage,
                                totalPages = totalPages,
                                epoch = epoch,
                                snippet = snippet,
                                activeAnchor = activeAnchor
                            )
                        },
                        onNavigationAck = { requestId, chapterIndex, success, error ->
                            if (!success) {
                                chromeMode = chromeMode.reduce(ChromeEvent.ChapterChanged)
                            }
                            viewModel.onNavigationAck(requestId, chapterIndex, success, error)
                        },
                        onResolveCurrentProgress = {
                            viewModel.uiState.value.currentCharOffset to viewModel.uiState.value.currentChapterProgress
                        },
                        onChaptersHarvested = viewModel::onChaptersHarvested,
                        onTextSelectionChanged = { event ->
                            if (event.active && isCoverChapter) {
                                engineController?.clearSelection()
                            } else {
                                chromeMode = chromeMode.reduce(ChromeEvent.SelectionChanged(event))
                            }
                        },
                        onBindController = { engineController = it },
                        onCanvasBoundsChanged = { canvasBoundsInRoot = it }
                    )
                }

                ReaderCanvas(
                    state = canvasState,
                    isOpeningAsCover = isOpeningAsCover,
                    coverBlurAlphaProvider = coverBlurAlphaProvider,
                    isCoverFlightActive = isCoverFlightActive,
                    isSideEdgeDragging = activeSideEdgeDragSide != null,
                    onWebEngineReady = notifyInitialContentReady,
                ) { pageContent ->
                    val isImmersiveReading = chromeMode is ReaderChromeMode.Immersive &&
                        isContentReady &&
                        !isCoverChapter &&
                        !isJumpTrailMenuOpen
                    val suppressIdleChapterRail = isJumpTrailMenuOpen &&
                        settings.sideOf(SideEdgeComponent.JumpTrail) == settings.sideOf(SideEdgeComponent.ChapterEdgeRail)
                    ReaderSideEdgeRails(
                        enabled = isImmersiveReading,
                        idleVisible = !isControlsVisible && isContentReady && !isCoverChapter,
                        settings = settings,
                        isVerticalWriting = isVerticalWriting,
                        currentPage = uiState.currentPage,
                        totalPages = uiState.totalPages,
                        currentChapterProgress = uiState.currentChapterProgress,
                        isScrollMode = settings.pageMode == PageMode.Scroll,
                        chapterBookmarkFractions = emptyList(),
                        indicatorColor = readingColors.onBackground,
                        suppressIdleChapterRail = suppressIdleChapterRail,
                        resolveStartBrightness = {
                            if (previewFollowSystemBrightness) {
                                readSystemBrightnessFraction(context) ?: previewCustomBrightness
                            } else {
                                previewCustomBrightness
                            }
                        },
                        onPreviewBrightness = { follow, value ->
                            previewFollowSystemBrightness = follow
                            previewCustomBrightness = value
                        },
                        onCommitBrightness = { follow, value ->
                            previewFollowSystemBrightness = follow
                            previewCustomBrightness = value
                            viewModel.updateBrightness(follow, value)
                        },
                        onPreviewChapterPeek = { progress, page ->
                            engineController?.seekInChapter(progress, page, ChapterSeekMode.PREVIEW)
                        },
                        onCommitChapterPeek = { progress, page ->
                            viewModel.recordInChapterJumpOrigin()
                            engineController?.seekInChapter(progress, page, ChapterSeekMode.COMMIT)
                        },
                        onCancelChapterPeek = { originProgress, originPage ->
                            engineController?.seekInChapter(originProgress, originPage, ChapterSeekMode.CANCEL)
                        },
                        onActiveDragSideChange = { activeSideEdgeDragSide = it }
                    ) {
                        ReaderStatusBarHost(
                            visible = !isControlsVisible && isContentReady && !isCoverChapter,
                            uiState = uiState,
                            settings = settings,
                            isVerticalWriting = isVerticalWriting,
                            readingWordsPerMinuteFlow = viewModel.readingWordsPerMinute,
                            readingTimerSnapshotFlow = viewModel.readingTimerSnapshot
                        ) {
                            pageContent()
                            if (settings.pageMode == PageMode.Scroll && settings.edgeFadeMask && !isCoverChapter) {
                                ReaderScrollEdgeFadeMask(
                                    backgroundColor = readingColors.background,
                                    isVerticalWriting = isVerticalWriting
                                )
                            }
                        }
                    }
                }

                if (isContentReady) {
                    val activeFootnote = (chromeMode as? ReaderChromeMode.Modal.Footnote)?.event
                    LaunchedEffect(activeFootnote != null, engineController) {
                        if (activeFootnote == null) {
                            engineController?.clearFootnoteHighlight()
                        }
                    }
                    ReaderFootnotePopoverOverlay(
                        footnote = activeFootnote,
                        canvasBoundsInRoot = canvasBoundsInRoot,
                        settings = settings,
                        onCopy = { text ->
                            clipboardManager.setText(AnnotatedString(text))
                            if (settings.hapticFeedback) haptics.confirm()
                            Toast.makeText(
                                context,
                                resources.getString(R.string.reader_footnote_copied_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onJumpToSource = if (uiState.currentChapterIndex in uiState.chapters.indices) {
                            { anchorId ->
                                chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                                modalsActions.onSelectChapter(uiState.currentChapterIndex, anchorId)
                            }
                        } else {
                            null
                        },
                        onEdit = { tapped ->
                            val existingCustom = tapped.userFootnoteUuid?.let { uuid ->
                                viewModel.bookmarks.value.firstOrNull { it.bookmarkUuid == uuid }
                            }
                            val req = if (!tapped.isNative && existingCustom != null) {
                                FootnoteEditorRequest.EditCustom(
                                    bookmarkUuid = existingCustom.bookmarkUuid,
                                    chapterIndex = existingCustom.chapterIndex,
                                    quote = existingCustom.quote,
                                    initialContent = existingCustom.content,
                                    startCharOffset = existingCustom.charOffset,
                                    endCharOffset = existingCustom.endCharOffset,
                                    textPrefix = existingCustom.textPrefix,
                                    textSuffix = existingCustom.textSuffix,
                                    isCrossBlock = existingCustom.isCrossBlock,
                                    isPinned = existingCustom.isPinned,
                                )
                            } else {
                                val key = tapped.footnoteKey
                                if (key.isNullOrBlank()) return@ReaderFootnotePopoverOverlay
                                FootnoteEditorRequest.EditNative(
                                    chapterIndex = uiState.currentChapterIndex,
                                    nativeKey = key,
                                    nativeAnchorId = tapped.anchorId,
                                    quote = tapped.quote ?: tapped.label.orEmpty(),
                                    initialContent = tapped.text,
                                    existingUuid = tapped.userFootnoteUuid.orEmpty(),
                                )
                            }
                            chromeMode = chromeMode.reduce(ChromeEvent.OpenFootnoteEditor(req))
                        },
                        onDeleteOrHide = { tapped ->
                            chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                            if (!tapped.isNative) {
                                tapped.userFootnoteUuid?.let(modalsActions.onDeleteBookmarkByUuid)
                            } else {
                                tapped.footnoteKey?.let { key ->
                                    modalsActions.onHideNativeFootnote(
                                        key,
                                        tapped.anchorId,
                                        uiState.currentChapterIndex
                                    )
                                }
                            }
                        },
                        onRestoreNative = { tapped ->
                            val key = tapped.footnoteKey ?: return@ReaderFootnotePopoverOverlay
                            chromeMode = chromeMode.reduce(ChromeEvent.DismissModal)
                            modalsActions.onRestoreNativeFootnote(uiState.currentChapterIndex, key)
                            Toast.makeText(
                                context,
                                resources.getString(R.string.reader_footnote_restored_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onDismiss = { chromeMode = chromeMode.reduce(ChromeEvent.DismissModal) }
                    )
                }

                ReaderEyeCareOverlay(
                    warmth = previewEyeCareWarmth,
                    isDark = readingColors.isDark,
                )
            }

            ReaderOnlineStatusOverlay(
                isOnlineStreaming = uiState.isOnlineStreaming,
                contentState = uiState.contentState,
                chapterLoadStatus = uiState.chapterLoadStatus,
                isTerminalFailure = isTerminalFailure,
                onRetry = viewModel::retryCurrentChapter,
                onLoginProvider = loginActionForAuthError,
                onBack = handleBack
            )

            AnimatedVisibility(
                visible = isControlsVisible && isContentReady,
                enter = fadeIn(animationSpec = tween(durationMillis = 150)),
                exit = fadeOut(animationSpec = tween(durationMillis = 200))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (latestChromeMode is ReaderChromeMode.Controls) {
                                        chromeMode = latestChromeMode.reduce(ChromeEvent.HandleBack)
                                    }
                                }
                            )
                        }
                )
            }

            val bottomBarMode = resolveReaderBottomBarMode(
                chromeMode = chromeMode,
                isContentReady = isContentReady,
                isCoverChapter = isCoverChapter,
                isSearchInspecting = isSearchInspectingActive,
                isSearchSheetDismissingToDock = isSearchSheetDismissingToDock,
                isCurrentBookTtsActive = isCurrentBookTtsActive,
                pendingTtsDockHandoff = pendingTtsDockHandoff,
            )

            if (isActionsReady || bottomBarMode != ReaderBottomBarMode.Hidden) {
                ReaderChromeControlsOverlay(
                    uiState = uiState,
                    settings = settings,
                    autoTurnState = autoTurnState,
                    autoTurnTimerRemainingSec = viewModel.autoTurnTimerRemainingSec,
                    ttsState = ttsState,
                    ttsSleepTimerRemainingSec = viewModel.ttsSleepTimerRemainingSec,
                    isCurrentBookTtsActive = isCurrentBookTtsActive,
                    isTtsPreparingOverride = pendingTtsDockHandoff && !isCurrentBookTtsActive,
                    activeTtsHighlight = activeTtsHighlight,
                    searchStateFlow = viewModel.searchState,
                    bookmarksFlow = viewModel.bookmarks,
                    chromeMode = chromeMode,
                    bottomBarMode = bottomBarMode,
                    isActionsReady = isActionsReady,
                    currentChapterTitle = currentChapterTitle,
                    brightnessPreview = BrightnessPreviewState(
                        followSystem = previewFollowSystemBrightness,
                        brightness = previewCustomBrightness,
                        eyeCareWarmth = previewEyeCareWarmth,
                        onPreview = { follow, value ->
                            previewFollowSystemBrightness = follow
                            previewCustomBrightness = value
                        },
                        onPreviewEyeCareWarmth = { warmth ->
                            previewEyeCareWarmth = warmth
                        }
                    ),
                    chromeBackProgressState = chromeBackProgressState,
                    engineController = engineController,
                    actions = chromeControlsActions,
                    onPrevSearchMatch = { viewModel.stepSearchMatch(-1) },
                    onNextSearchMatch = { viewModel.stepSearchMatch(1) },
                    onCloseSearch = viewModel::clearSearch,
                    onCapsuleBoundsOnScreen = searchCapsuleFlightState::updateDockCapsuleRect,
                    capsuleAlphaProvider = {
                        if (searchCapsuleFlightState.isFlying && bottomBarMode == ReaderBottomBarMode.Search) {
                            0f
                        } else {
                            1f
                        }
                    },
                    suppressDockEnterAnimation = searchCapsuleFlightState.isFlying &&
                        bottomBarMode == ReaderBottomBarMode.Search,
                    onBack = handleBack,
                    onNavigateToBookDetail = onNavigateToBookDetail,
                    onNavigateToDiscoverWorkDetail = onNavigateToDiscoverWorkDetail,
                    onResetGalleryAnchor = { activeGalleryAnchor = null },
                    onChromeEvent = { event -> chromeMode = chromeMode.reduce(event) }
                )
            }

            AnimatedVisibility(
                visible = showAutoTurnSpeedHud && !isControlsVisible && isContentReady && !isCoverChapter,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(220)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 20.dp)
            ) {
                ReportSnapshotObstruction()
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 4.dp,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = if (settings.usesContinuousAutoScroll) {
                                AperireIcons.Autoplay
                            } else {
                                AperireIcons.Autoplay
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (settings.usesContinuousAutoScroll) {
                                stringResource(
                                    R.string.reader_auto_turn_scroll_speed_val,
                                    formatAutoScrollLinesPerSec(settings.autoScrollLinesPerSec)
                                )
                            } else {
                                stringResource(
                                    R.string.reader_auto_turn_interval_val,
                                    settings.autoTurnIntervalSeconds
                                )
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            ReaderJumpTrailHost(
                uiState = uiState,
                settings = settings,
                chromeMode = chromeMode,
                isContentReady = isContentReady,
                isCoverChapter = isCoverChapter,
                isVerticalWriting = isVerticalWriting,
                activeEdgeDragSide = activeSideEdgeDragSide,
                indicatorColor = readingColors.onBackground,
                isMenuOpen = isJumpTrailMenuOpen,
                onNotifyMenuOpen = viewModel::setJumpTrailMenuExpanded,
                onPruneExpiredHistory = viewModel::pruneExpiredJumpHistory,
                hasJumpBackProvider = { viewModel.uiState.value.canJumpBack },
                onJumpToAnchor = { viewModel.jumpToTrailAnchor(it) },
                onMenuOpenChange = { isJumpTrailMenuOpen = it }
            )

            if (isContentReady) {
                ReaderModalsHost(
                    uiState = uiState,
                    settings = settings,
                    autoTurnState = autoTurnState,
                    autoTurnTimerRemainingSec = viewModel.autoTurnTimerRemainingSec,
                    adjacentBooksState = adjacentBooksState,
                    ttsState = ttsState,
                    ttsSleepTimerRemainingSec = viewModel.ttsSleepTimerRemainingSec,
                    searchStateFlow = viewModel.searchState,
                    bookmarksFlow = viewModel.bookmarks,
                    bookProgressMapFlow = viewModel.bookProgressMap,
                    chromeMode = chromeMode,
                    currentChapterTitle = currentChapterTitle,
                    isRtlReading = resolvedWritingLayout?.isRtl,
                    isVerticalWriting = resolvedWritingLayout?.isVertical,
                    activeGalleryAnchor = activeGalleryAnchor,
                    actions = modalsActions,
                    onClearGalleryAnchor = { activeGalleryAnchor = null },
                    onSearchBarBoundsOnScreen = searchCapsuleFlightState::updateSearchBarRect,
                    onSearchSheetDismissingToDock = {
                        isSearchSheetDismissingToDock = true
                        searchCapsuleFlightState.launchSheetToDock(viewModel.searchState.value)
                    },
                    onChromeEvent = { event -> chromeMode = chromeMode.reduce(event) },
                    onNavigateToCustomCss = onNavigateToCustomCss,
                    onNavigateToFontSettings = onNavigateToFontSettings
                )

                ReaderSelectionToolbarHost(
                    chromeMode = chromeMode,
                    isCoverChapter = isCoverChapter,
                    canvasBoundsInRoot = canvasBoundsInRoot,
                    currentChapterIndex = uiState.currentChapterIndex,
                    currentCharOffset = uiState.currentCharOffset,
                    engineController = engineController,
                    onStartTtsFromAnchor = { blockIndex, charOffset ->
                        pendingTtsDockHandoff = true
                        viewModel.startTtsFromAnchor(blockIndex, charOffset)
                    },
                    onSearchQuery = { query -> viewModel.updateSearchQuery(query, immediate = true) },
                    onChromeEvent = { event -> chromeMode = chromeMode.reduce(event) }
                )
            }

            if (searchCapsuleFlightState.isFlying) {
                val liveSearchState by viewModel.searchState.collectAsState()
                ReaderSearchCapsuleFlightOverlay(
                    flightState = searchCapsuleFlightState,
                    liveSearchState = liveSearchState,
                )
            }
        }
        }
    }
}
// endregion

// region 2. Isolated Sub-Hosts & Effects
private class MiniBarStateHolder(var value: BookSearchState)

@Composable
private fun ReaderSearchDockContentHost(
    active: Boolean,
    searchStateFlow: StateFlow<BookSearchState>,
    onOpenSheet: () -> Unit,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val retained = remember { MiniBarStateHolder(searchStateFlow.value) }
    val activeState = if (active) {
        searchStateFlow.collectAsState().value.also { retained.value = it }
    } else {
        retained.value
    }
    ReaderSearchDockContent(
        searchState = activeState,
        onOpenSheet = onOpenSheet,
        onPrevMatch = onPrevMatch,
        onNextMatch = onNextMatch,
        onCloseSearch = onCloseSearch,
        modifier = modifier
    )
}

@Immutable
private data class BrightnessPreviewState(
    val followSystem: Boolean,
    val brightness: Float,
    val eyeCareWarmth: Float,
    val onPreview: (Boolean, Float) -> Unit,
    val onPreviewEyeCareWarmth: (Float) -> Unit
)

@Immutable
private data class ReaderChromeControlsActions(
    val onToggleBookmark: () -> Unit,
    val onCycleThemeMode: () -> Unit,
    val onTogglePageMode: () -> Unit,
    val onJumpBack: () -> ReadingAnchor?,
    val onToggleBookStyle: () -> Unit,
    val onToggleKeepScreenOn: () -> Unit,
    val onToggleOneHandedMode: () -> Unit,
    val onCycleScreenOrientation: (isCurrentlyLandscape: Boolean, isSystemAutoRotateEnabled: Boolean) -> Unit,
    val onCycleWritingMode: () -> Unit,
    val onCycleChineseConversion: () -> Unit,
    val onAddOnlineBookToShelf: suspend () -> Result<Long>,
    val onSeekToGlobalProgress: (Float) -> Unit,
    val onSwitchChapter: (chapterIndex: Int, targetCharOffset: Int) -> Unit,
    val onUpdateDockActionOrder: (List<ReaderDockAction>) -> Unit,
    val onToggleAutoTurnRunning: () -> Unit,
    val onStopAutoTurn: () -> Unit,
    val onCommitAutoTurnInterval: (Int) -> Unit,
    val onCommitAutoScrollSpeed: (Float) -> Unit,
    val onToggleTtsPlayPause: () -> Unit,
    val onStopTts: () -> Unit,
    val onSkipTtsPreviousSentence: () -> Unit,
    val onSkipTtsNextSentence: () -> Unit,
    val onUpdateBrightness: (Boolean, Float) -> Unit,
    val onUpdateEyeCareWarmth: (Float) -> Unit
)

@Immutable
private data class ReaderModalsActions(
    val onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    val onSelectBookmark: (Bookmark) -> Unit,
    val onTogglePinBookmark: (Bookmark) -> Unit,
    val onDeleteBookmark: (Long) -> Unit,
    val onDeleteBookmarkByUuid: (String) -> Unit,
    val onSaveBookmarkNote: (content: String, title: String, pinned: Boolean, existingBookmark: Bookmark?) -> Unit,
    val onSaveCustomFootnote: (
        quote: String,
        content: String,
        startCharOffset: Int?,
        endCharOffset: Int?,
        textPrefix: String,
        textSuffix: String,
        isCrossBlock: Boolean,
        pinned: Boolean,
        existingUuid: String,
        chapterIndex: Int
    ) -> Unit,
    val onOverrideNativeFootnote: (
        nativeKey: String,
        content: String,
        nativeAnchorId: String?,
        existingUuid: String,
        chapterIndex: Int
    ) -> Unit,
    val onHideNativeFootnote: (nativeKey: String, nativeAnchorId: String?, chapterIndex: Int) -> Unit,
    val onRestoreNativeFootnote: (chapterIndex: Int, nativeKey: String) -> Unit,
    val onBuildNotesMarkdown: (BookNotesMarkdownLabels) -> String,
    val onSelectRelatedBook: (Long) -> Unit,
    val onResolveImageBytes: suspend (String) -> ByteArray?,
    val onJumpToImageLocation: (chapterIndex: Int, blockIndex: Int, imagePath: String) -> Unit,
    val onSearchRemoteCovers: suspend (String, CoverSearchSource) -> Result<List<RemoteCoverCandidate>>,
    val onLoadRemotePreviewBytes: suspend (String, String?) -> ByteArray?,
    val onApplyCoverFromUri: suspend (Uri) -> Result<Book>,
    val onApplyCoverFromBytes: suspend (ByteArray) -> Result<Book>,
    val onApplyCoverFromRemoteCandidate: suspend (RemoteCoverCandidate) -> Result<Book>,
    val onRestoreOriginalCover: suspend () -> Result<Book>,
    val onEnsureTtsCatalogLoaded: () -> Unit,
    val onUpdateTtsSpeechRate: (Float) -> Unit,
    val onUpdateTtsPitch: (Float) -> Unit,
    val onSetTtsAutoFollow: (Boolean) -> Unit,
    val onSetTtsStopOnExitReader: (Boolean) -> Unit,
    val onSetTtsSleepTimer: (Int) -> Unit,
    val onSelectTtsEngine: (String) -> Unit,
    val onSelectTtsVoice: (String) -> Unit,
    val onSelectAutoScrollMode: (AutoScrollMode) -> Unit,
    val onCommitAutoTurnInterval: (Int) -> Unit,
    val onCommitAutoScrollSpeed: (Float) -> Unit,
    val onSelectAutoTurnStopMode: (AutoTurnStopMode) -> Unit,
    val onToggleAutoTurnHoldToPause: (Boolean) -> Unit,
    val onToggleAutoTurnShowProgress: (Boolean) -> Unit,
    val onToggleAutoTurnKeepScreenOn: (Boolean) -> Unit,
    val onToggleAutoTurnVolumeKeySpeed: (Boolean) -> Unit,
    val onPrepareSearchSheet: () -> Unit,
    val onUpdateSearchQuery: (String, Boolean) -> Unit,
    val onUpdateSearchOptions: (BookSearchOptions) -> Unit,
    val onRequestSearchChapterMatches: (List<Int>) -> Unit,
    val onJumpToSearchMatch: (BookSearchMatch) -> Unit,
    val onClearSearch: () -> Unit,
    val onRemoveSearchHistoryQuery: (String) -> Unit,
    val onClearSearchHistory: () -> Unit,
)

@Composable
private fun ReaderBackgroundLayer(
    targetColor: Color,
    isCoverChapter: Boolean,
    coverBackdropAlphaProvider: () -> Float
) {
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = if (isCoverChapter) coverBackdropAlphaProvider().coerceIn(0f, 1f) else 1f
            }
            .drawBehind { drawRect(targetColor) }
    )
}

@Composable
private fun ReaderReadingSessionEffect(
    sessionKey: Any,
    isParentTransitioning: Boolean,
    onResumeSession: () -> Unit,
    onPauseSession: () -> Unit,
    onPruneJumpHistory: () -> Unit,
    onResumeAfterLogin: () -> Unit,
    onFlushProgress: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsParentTransitioning by rememberUpdatedState(isParentTransitioning)
    val latestResume by rememberUpdatedState(onResumeSession)
    val latestPause by rememberUpdatedState(onPauseSession)
    val latestPrune by rememberUpdatedState(onPruneJumpHistory)
    val latestResumeAfterLogin by rememberUpdatedState(onResumeAfterLogin)
    val latestFlush by rememberUpdatedState(onFlushProgress)

    DisposableEffect(lifecycleOwner, sessionKey) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!latestIsParentTransitioning) {
                        latestResume()
                        latestPrune()
                        latestResumeAfterLogin()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    latestPause()
                    latestFlush()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestPause()
        }
    }

    LaunchedEffect(sessionKey, isParentTransitioning) {
        if (isParentTransitioning) {
            latestPause()
        } else {
            latestResume()
            latestPrune()
        }
    }
}

@Composable
private fun ReaderSystemBarsSyncEffect(
    isParentTransitioning: Boolean,
    isTransitionTargetVisible: Boolean,
    isSystemBarsVisible: Boolean,
    showSystemStatusBar: Boolean,
    isDarkReadingTheme: Boolean,
    isCoverChapter: Boolean,
    appDarkTheme: Boolean?
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentView = LocalView.current
    val insetsController = remember(currentView) {
        currentView.context.findActivity()?.window?.let { WindowCompat.getInsetsController(it, currentView) }
    }
    val prevLightStatusBars = remember(insetsController, appDarkTheme) {
        appDarkTheme?.let { !it } ?: (insetsController?.isAppearanceLightStatusBars ?: true)
    }
    val prevLightNavBars = remember(insetsController, appDarkTheme) {
        appDarkTheme?.let { !it } ?: (insetsController?.isAppearanceLightNavigationBars ?: true)
    }

    var windowSyncState by remember(lifecycleOwner, currentView) {
        mutableStateOf(
            ReaderSystemBarsState(
                isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                hasWindowFocus = currentView.hasWindowFocus(),
            )
        )
    }

    val systemBarsState = remember(
        isParentTransitioning,
        isTransitionTargetVisible,
        isSystemBarsVisible,
        showSystemStatusBar,
        isDarkReadingTheme,
        isCoverChapter,
        windowSyncState
    ) {
        windowSyncState.copy(
            isParentTransitioning = isParentTransitioning,
            isTransitionTargetVisible = isTransitionTargetVisible,
            isSystemBarsVisible = isSystemBarsVisible,
            showSystemStatusBar = showSystemStatusBar,
            isDarkReadingTheme = isDarkReadingTheme,
            isCoverChapter = isCoverChapter,
        )
    }
    val systemBarPolicy = systemBarsState.policy
    val effectiveSyncGeneration = systemBarsState.effectiveSyncGeneration

    val latestSystemBarPolicy by rememberUpdatedState(systemBarPolicy)
    val latestEffectiveSyncGeneration by rememberUpdatedState(effectiveSyncGeneration)
    val syncTracker = remember(insetsController, currentView) { SystemBarSyncTracker() }

    DisposableEffect(lifecycleOwner, currentView, insetsController, prevLightStatusBars, prevLightNavBars) {
        if (latestSystemBarPolicy is ReaderSystemBarPolicy.ImmersiveSynced) {
            applySystemBarPolicy(
                insetsController = insetsController,
                view = currentView,
                policy = latestSystemBarPolicy,
                prevLightStatusBars = prevLightStatusBars,
                prevLightNavBars = prevLightNavBars,
            )
            syncTracker.lastApplied = latestSystemBarPolicy to latestEffectiveSyncGeneration
        }

        var isObserverActive = false
        val observer = LifecycleEventObserver { _, event ->
            if (!isObserverActive) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> windowSyncState = windowSyncState.onLifecycleResumed()
                Lifecycle.Event.ON_PAUSE -> windowSyncState = windowSyncState.onLifecyclePaused()
                else -> Unit
            }
        }
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            windowSyncState = windowSyncState.onWindowFocusChanged(hasFocus)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        isObserverActive = true
        currentView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            currentView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            syncTracker.lastApplied = null
            applySystemBarPolicy(
                insetsController = insetsController,
                view = currentView,
                policy = ReaderSystemBarPolicy.Restored,
                prevLightStatusBars = prevLightStatusBars,
                prevLightNavBars = prevLightNavBars,
            )
        }
    }

    LaunchedEffect(insetsController, systemBarPolicy, effectiveSyncGeneration, prevLightStatusBars, prevLightNavBars) {
        val targetSyncState = systemBarPolicy to effectiveSyncGeneration
        if (syncTracker.lastApplied == targetSyncState) return@LaunchedEffect
        if (systemBarPolicy is ReaderSystemBarPolicy.Restored && syncTracker.lastApplied == null) {
            return@LaunchedEffect
        }
        applySystemBarPolicy(
            insetsController = insetsController,
            view = currentView,
            policy = systemBarPolicy,
            prevLightStatusBars = prevLightStatusBars,
            prevLightNavBars = prevLightNavBars,
        )
        syncTracker.lastApplied = targetSyncState
    }
}

@Composable
private fun ReaderStatusBarHost(
    visible: Boolean,
    uiState: ReaderUiState,
    settings: ReadingSettings,
    isVerticalWriting: Boolean,
    readingWordsPerMinuteFlow: StateFlow<Float>,
    readingTimerSnapshotFlow: StateFlow<ReadingTimerSnapshot>,
    content: @Composable BoxScope.() -> Unit
) {
    val needsTimeRemaining = remember(settings) {
        settings.hasStatusBarComponent(StatusBarComponent.TimeRemaining)
    }
    val needsReadingTimer = remember(settings) {
        settings.hasStatusBarComponent(StatusBarComponent.ReadingTimer)
    }
    val readingWordsPerMinute = if (visible && needsTimeRemaining) {
        readingWordsPerMinuteFlow.collectAsState().value
    } else {
        ReaderStatusBarMath.DEFAULT_MIXED_WORDS_PER_MINUTE
    }
    val readingTimerSnapshot = if (visible && needsReadingTimer) {
        readingTimerSnapshotFlow.collectAsState().value
    } else {
        ReadingTimerSnapshot()
    }
    val metrics = remember(
        uiState.book?.title,
        uiState.book?.wordCount,
        uiState.chapters,
        uiState.tocTree,
        uiState.chapterByteOffsets,
        uiState.currentChapterIndex,
        uiState.activeAnchorId,
        uiState.currentChapterProgress,
        uiState.currentPage,
        uiState.totalPages,
        uiState.currentProgressPercent,
        uiState.totalBytes,
        settings.standardPageCharCount,
        readingWordsPerMinute
    ) {
        ReaderStatusBarMetrics.from(
            uiState = uiState,
            standardPageCharCount = settings.standardPageCharCount,
            readingWordsPerMinute = readingWordsPerMinute
        )
    }

    ReaderStatusBarOverlay(
        visible = visible,
        metrics = metrics,
        settings = settings,
        isVerticalWriting = isVerticalWriting,
        readingTimerSnapshot = readingTimerSnapshot,
        content = content
    )
}

@Composable
private fun ReaderScrollEdgeFadeMask(
    backgroundColor: Color,
    isVerticalWriting: Boolean
) {
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val fadePx = SCROLL_EDGE_FADE_SIZE.toPx()
                if (isVerticalWriting) {
                    val startBrush = Brush.horizontalGradient(
                        colors = listOf(backgroundColor, Color.Transparent),
                        startX = 0f,
                        endX = fadePx
                    )
                    val endBrush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, backgroundColor),
                        startX = (size.width - fadePx).coerceAtLeast(0f),
                        endX = size.width
                    )
                    onDrawBehind {
                        drawRect(brush = startBrush, size = Size(fadePx, size.height))
                        drawRect(
                            brush = endBrush,
                            topLeft = Offset((size.width - fadePx).coerceAtLeast(0f), 0f),
                            size = Size(fadePx, size.height)
                        )
                    }
                } else {
                    val topBrush = Brush.verticalGradient(
                        colors = listOf(backgroundColor, Color.Transparent),
                        startY = 0f,
                        endY = fadePx
                    )
                    val bottomBrush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, backgroundColor),
                        startY = (size.height - fadePx).coerceAtLeast(0f),
                        endY = size.height
                    )
                    onDrawBehind {
                        drawRect(brush = topBrush, size = Size(size.width, fadePx))
                        drawRect(
                            brush = bottomBrush,
                            topLeft = Offset(0f, (size.height - fadePx).coerceAtLeast(0f)),
                            size = Size(size.width, fadePx)
                        )
                    }
                }
            }
    )
}

@Composable
private fun BoxScope.ReaderOnlineStatusOverlay(
    isOnlineStreaming: Boolean,
    contentState: BookContentState,
    chapterLoadStatus: ReaderChapterLoadStatus,
    isTerminalFailure: Boolean,
    onRetry: () -> Unit,
    onLoginProvider: (Boolean) -> (() -> Unit)?,
    onBack: () -> Unit
) {
    val isOnlineBusy = isOnlineStreaming && (
        contentState is BookContentState.Loading ||
            chapterLoadStatus is ReaderChapterLoadStatus.Loading
        )
    var showDelayedOnlineLoading by remember { mutableStateOf(false) }
    LaunchedEffect(isOnlineBusy) {
        if (isOnlineBusy) {
            delay(ONLINE_LOADING_DELAY_MS)
            showDelayedOnlineLoading = true
        } else {
            showDelayedOnlineLoading = false
        }
    }

    AnimatedVisibility(
        visible = showDelayedOnlineLoading && !isTerminalFailure && chapterLoadStatus !is ReaderChapterLoadStatus.Error,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(150)),
        modifier = Modifier.align(Alignment.Center),
    ) {
        ReportSnapshotObstruction()
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            tonalElevation = 4.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.2.dp)
                Text(
                    text = stringResource(R.string.reader_online_loading_chapter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    val chapterError = chapterLoadStatus as? ReaderChapterLoadStatus.Error
    if (chapterError != null && !isTerminalFailure) {
        ReportSnapshotObstruction()
        OnlineChapterErrorOverlay(
            error = chapterError,
            onRetry = onRetry,
            onLogin = onLoginProvider(chapterError.kind == ReaderOnlineErrorKind.AUTH_REQUIRED),
            onBack = onBack,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun BoxScope.ReaderChromeControlsOverlay(
    uiState: ReaderUiState,
    settings: ReadingSettings,
    autoTurnState: AutoTurnSessionState,
    autoTurnTimerRemainingSec: StateFlow<Int>,
    ttsState: TtsPlaybackState,
    ttsSleepTimerRemainingSec: StateFlow<Int>,
    isCurrentBookTtsActive: Boolean,
    isTtsPreparingOverride: Boolean,
    activeTtsHighlight: TtsHighlightTarget?,
    searchStateFlow: StateFlow<BookSearchState>,
    bookmarksFlow: StateFlow<List<Bookmark>>,
    chromeMode: ReaderChromeMode,
    bottomBarMode: ReaderBottomBarMode,
    isActionsReady: Boolean,
    currentChapterTitle: String,
    brightnessPreview: BrightnessPreviewState,
    chromeBackProgressState: PredictiveBackProgressState,
    engineController: ReaderEngineHandle?,
    actions: ReaderChromeControlsActions,
    onPrevSearchMatch: () -> Unit,
    onNextSearchMatch: () -> Unit,
    onCloseSearch: () -> Unit,
    onCapsuleBoundsOnScreen: (Rect) -> Unit,
    capsuleAlphaProvider: () -> Float,
    suppressDockEnterAnimation: Boolean,
    onBack: () -> Unit,
    onNavigateToBookDetail: ((Long) -> Unit)? = null,
    onNavigateToDiscoverWorkDetail: ((extensionId: String, workId: String) -> Unit)? = null,
    onResetGalleryAnchor: () -> Unit = {},
    onChromeEvent: (ChromeEvent) -> Unit = {}
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val isCurrentlyLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isSystemAutoRotateEnabled = rememberSystemAutoRotateEnabled()
    val screenScope = rememberCoroutineScope()

    val isControlsVisible = chromeMode is ReaderChromeMode.Controls
    val activeDockPanel = (chromeMode as? ReaderChromeMode.Controls)?.activePanel ?: ReaderDockPanel.Progress
    val onboardingStore = remember(context) { AppDataRegistry.onboardingSettingsStore(context) }
    val shouldAutoPeekDockReorder by onboardingStore.shouldAutoPeekDockReorder.collectAsState()
    val isCustomDockOrder = settings.dockActionOrder != DEFAULT_DOCK_ACTION_ORDER
    LaunchedEffect(isCustomDockOrder) {
        if (isCustomDockOrder) {
            onboardingStore.markDockReorderDiscovered()
        }
    }
    val bookmarks by bookmarksFlow.collectAsState()
    val isCurrentBookmarked = remember(bookmarks, uiState.currentChapterIndex, uiState.currentCharOffset) {
        bookmarks.any { it.matchesPlainBookmarkOffset(uiState.currentChapterIndex, uiState.currentCharOffset) }
    }

    val dockActions = remember(
        isActionsReady,
        chromeMode,
        isCurrentBookTtsActive,
        autoTurnState.isRunning,
        settings.dockActionOrder,
        settings.themeMode,
        settings.pageMode,
        settings.overrideBookFont,
        settings.overrideBookLayout,
        settings.keepScreenOn,
        settings.oneHandedMode,
        settings.screenOrientation,
        settings.writingMode,
        settings.chineseConversion,
        isCurrentlyLandscape,
        isSystemAutoRotateEnabled,
        brightnessPreview.followSystem,
        isCurrentBookmarked,
        uiState.illustrations,
        uiState.canJumpBack,
        uiState.isCurrentChapterCover,
        uiState.book,
        resources
    ) {
        if (!isActionsReady) {
            emptyList()
        } else {
            buildReaderDockActions(
                context = context,
                resources = resources,
                uiState = uiState,
                settings = settings,
                isCurrentlyLandscape = isCurrentlyLandscape,
                isSystemAutoRotateEnabled = isSystemAutoRotateEnabled,
                autoTurnRunning = autoTurnState.isRunning,
                chromeMode = chromeMode,
                isCurrentBookTtsActive = isCurrentBookTtsActive,
                isCurrentBookmarked = isCurrentBookmarked,
                brightnessPreview = brightnessPreview,
                actions = actions,
                onResetGalleryAnchor = onResetGalleryAnchor,
                onChromeEvent = onChromeEvent
            )
        }
    }

    val openDetailAction = resolveOpenDetailAction(
        uiState = uiState,
        onNavigateToBookDetail = onNavigateToBookDetail,
        onNavigateToDiscoverWorkDetail = onNavigateToDiscoverWorkDetail,
        onDismissControls = { onChromeEvent(ChromeEvent.DismissControls) }
    )

    ReaderTopBar(
        visible = isControlsVisible,
        title = uiState.book?.title.orEmpty(),
        onBack = onBack,
        backProgressState = chromeBackProgressState,
        isBackTarget = { activeDockPanel == ReaderDockPanel.Progress },
        onOpenDetail = openDetailAction,
        showAddToShelf = uiState.isEphemeralOnline,
        isAddingToShelf = uiState.isAddingToShelf,
        onAddToShelf = {
            screenScope.launch {
                val msgRes = if (actions.onAddOnlineBookToShelf().isSuccess) {
                    R.string.reader_added_to_shelf_toast
                } else {
                    R.string.reader_add_to_shelf_failed_toast
                }
                Toast.makeText(context, resources.getString(msgRes), Toast.LENGTH_SHORT).show()
            }
        },
        modifier = Modifier.align(Alignment.TopCenter)
    )

    ReaderDock(
        visible = isControlsVisible,
        barMode = bottomBarMode,
        currentChapterTitle = currentChapterTitle,
        currentProgressPercent = uiState.currentProgressPercent,
        currentChapterIndex = uiState.currentChapterIndex,
        chapters = uiState.chapters,
        chapterBreakpoints = uiState.chapterBreakpoints,
        visibleDividers = uiState.visibleDividers,
        canPrevChapter = uiState.currentChapterIndex > 0,
        canNextChapter = uiState.currentChapterIndex < uiState.chapters.lastIndex,
        onProgressChange = actions.onSeekToGlobalProgress,
        onPrevChapter = {
            if (uiState.currentChapterIndex > 0) {
                actions.onSwitchChapter(uiState.currentChapterIndex - 1, 0)
            }
        },
        onNextChapter = {
            if (uiState.currentChapterIndex < uiState.chapters.lastIndex) {
                actions.onSwitchChapter(uiState.currentChapterIndex + 1, 0)
            }
        },
        actions = dockActions,
        activePanel = activeDockPanel,
        onSelectPanel = { onChromeEvent(ChromeEvent.SelectDockPanel(it)) },
        onReorderActions = { updatedOrder ->
            onboardingStore.markDockReorderDiscovered()
            actions.onUpdateDockActionOrder(updatedOrder)
        },
        shouldAutoPeekReorder = shouldAutoPeekDockReorder && !isCustomDockOrder,
        onConsumeReorderPeek = onboardingStore::recordDockReorderPeekShown,
        backProgressState = chromeBackProgressState,
        actionConfigContent = { action ->
            ReaderDockActionConfigContent(
                action = action,
                uiState = uiState,
                settings = settings,
                autoTurnState = autoTurnState,
                autoTurnTimerRemainingSec = autoTurnTimerRemainingSec,
                ttsState = ttsState,
                ttsSleepTimerRemainingSec = ttsSleepTimerRemainingSec,
                isCurrentBookTtsActive = isCurrentBookTtsActive,
                activeTtsHighlight = activeTtsHighlight,
                brightnessPreview = brightnessPreview,
                engineController = engineController,
                actions = actions,
                onOpenAutoTurnSettings = { onChromeEvent(ChromeEvent.OpenAutoTurnSettings) },
                onOpenTtsSettings = { onChromeEvent(ChromeEvent.OpenTtsSettings) }
            )
        },
        searchDockContent = {
            ReaderSearchDockContentHost(
                active = bottomBarMode == ReaderBottomBarMode.Search,
                searchStateFlow = searchStateFlow,
                onOpenSheet = { onChromeEvent(ChromeEvent.OpenSearch) },
                onPrevMatch = onPrevSearchMatch,
                onNextMatch = onNextSearchMatch,
                onCloseSearch = onCloseSearch
            )
        },
        readAloudDockContent = {
            ReaderTtsDockContent(
                state = ttsState,
                isPreparingOverride = isTtsPreparingOverride,
                onOpenPanel = { onChromeEvent(ChromeEvent.OpenReadAloud) },
                onTogglePlayPause = actions.onToggleTtsPlayPause,
                onStop = actions.onStopTts
            )
        },
        onCapsuleBoundsOnScreen = onCapsuleBoundsOnScreen,
        capsuleAlphaProvider = capsuleAlphaProvider,
        suppressEnterAnimation = suppressDockEnterAnimation,
        modifier = Modifier.align(Alignment.BottomCenter)
    )
}

@Composable
private fun ReaderDockActionConfigContent(
    action: ReaderDockAction,
    uiState: ReaderUiState,
    settings: ReadingSettings,
    autoTurnState: AutoTurnSessionState,
    autoTurnTimerRemainingSec: StateFlow<Int>,
    ttsState: TtsPlaybackState,
    ttsSleepTimerRemainingSec: StateFlow<Int>,
    isCurrentBookTtsActive: Boolean,
    activeTtsHighlight: TtsHighlightTarget?,
    brightnessPreview: BrightnessPreviewState,
    engineController: ReaderEngineHandle?,
    actions: ReaderChromeControlsActions,
    onOpenAutoTurnSettings: () -> Unit,
    onOpenTtsSettings: () -> Unit
) {
    when (action) {
        ReaderDockAction.AutoTurn -> ReaderAutoTurnPanel(
            settings = settings,
            sessionState = autoTurnState,
            timerRemainingFlow = autoTurnTimerRemainingSec,
            onToggleRunning = actions.onToggleAutoTurnRunning,
            onStop = actions.onStopAutoTurn,
            onCommitIntervalSeconds = actions.onCommitAutoTurnInterval,
            onCommitScrollSpeed = actions.onCommitAutoScrollSpeed,
            onOpenSettings = onOpenAutoTurnSettings
        )
        ReaderDockAction.ReadAloud -> ReaderTtsPanel(
            state = ttsState,
            sleepTimerRemainingFlow = ttsSleepTimerRemainingSec,
            isCurrentBookActive = isCurrentBookTtsActive,
            onTogglePlayPause = actions.onToggleTtsPlayPause,
            onStop = actions.onStopTts,
            onPrevSentence = actions.onSkipTtsPreviousSentence,
            onNextSentence = actions.onSkipTtsNextSentence,
            onLocateCurrentSentence = {
                val highlight = activeTtsHighlight ?: return@ReaderTtsPanel
                if (highlight.chapterIndex != uiState.currentChapterIndex &&
                    highlight.chapterIndex in uiState.chapters.indices
                ) {
                    actions.onSwitchChapter(highlight.chapterIndex, highlight.blockIndex)
                } else {
                    engineController?.locateTtsHighlight(highlight)
                }
            },
            onOpenSettings = onOpenTtsSettings
        )
        ReaderDockAction.Brightness -> ReaderBrightnessPanel(
            followSystem = brightnessPreview.followSystem,
            brightness = brightnessPreview.brightness,
            eyeCareWarmth = brightnessPreview.eyeCareWarmth,
            onPreviewBrightness = brightnessPreview.onPreview,
            onCommitBrightness = actions.onUpdateBrightness,
            onPreviewEyeCareWarmth = brightnessPreview.onPreviewEyeCareWarmth,
            onCommitEyeCareWarmth = actions.onUpdateEyeCareWarmth
        )
        else -> Unit
    }
}

private fun resolveOpenDetailAction(
    uiState: ReaderUiState,
    onNavigateToBookDetail: ((Long) -> Unit)?,
    onNavigateToDiscoverWorkDetail: ((extensionId: String, workId: String) -> Unit)?,
    onDismissControls: () -> Unit
): (() -> Unit)? {
    val extId = uiState.onlineExtensionId
    val workId = uiState.onlineWorkId
    val hasOnlineTarget = uiState.isEphemeralOnline && !extId.isNullOrBlank() && !workId.isNullOrBlank()
    if (hasOnlineTarget && onNavigateToDiscoverWorkDetail != null) {
        return {
            onDismissControls()
            onNavigateToDiscoverWorkDetail(extId, workId)
        }
    }
    val bookId = uiState.book?.id?.takeIf { it > 0L } ?: return null
    val detailNavigator = onNavigateToBookDetail ?: return null
    return {
        onDismissControls()
        detailNavigator(bookId)
    }
}

private fun buildReaderDockActions(
    context: Context,
    resources: Resources,
    uiState: ReaderUiState,
    settings: ReadingSettings,
    isCurrentlyLandscape: Boolean,
    isSystemAutoRotateEnabled: Boolean,
    autoTurnRunning: Boolean,
    chromeMode: ReaderChromeMode,
    isCurrentBookTtsActive: Boolean,
    isCurrentBookmarked: Boolean,
    brightnessPreview: BrightnessPreviewState,
    actions: ReaderChromeControlsActions,
    onResetGalleryAnchor: () -> Unit,
    onChromeEvent: (ChromeEvent) -> Unit
): List<DockActionItem> {
    val activeDockPanel = (chromeMode as? ReaderChromeMode.Controls)?.activePanel ?: ReaderDockPanel.Progress
    val isBrightnessPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.Brightness)
    val isAutoTurnPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn)
    val isReadAloudPanelOpen = activeDockPanel == ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud)

    fun togglePanel(action: ReaderDockAction, isOpen: Boolean) {
        val nextPanel = if (isOpen) ReaderDockPanel.Progress else ReaderDockPanel.ActionConfig(action)
        onChromeEvent(ChromeEvent.SelectDockPanel(nextPanel))
    }

    val isScrollPageMode = settings.pageMode == PageMode.Scroll
    val pageModeLabel = resources.getString(
        if (isScrollPageMode) R.string.reader_settings_page_mode_scroll else R.string.reader_settings_page_mode_paged
    )
    val themeModeLabel = resources.getString(settings.themeMode.labelRes)
    val autoTurnDesc = resources.getString(R.string.reader_action_auto_turn)
    val readAloudDesc = resources.getString(R.string.reader_action_read_aloud)
    val brightnessDesc = resources.getString(R.string.reader_action_brightness)
    val searchDesc = resources.getString(R.string.reader_action_search)
    val bookStyleDesc = resources.getString(R.string.reader_action_book_style)
    val keepScreenOnDesc = resources.getString(R.string.reader_action_keep_screen_on)
    val oneHandedModeDesc = resources.getString(R.string.reader_action_one_handed_mode)
    val screenOrientationLabel = resources.getString(
        settings.screenOrientation.dockLabelRes(isSystemAutoRotateEnabled)
    )
    val writingModeLabel = resources.getString(settings.writingMode.dockLabelRes())
    val chineseConversionLabel = resources.getString(settings.chineseConversion.dockLabelRes())

    val builders: Map<ReaderDockAction, DockActionItem> = mapOf(
        ReaderDockAction.Toc to DockActionItem.SheetLauncher(
            action = ReaderDockAction.Toc,
            icon = AperireIcons.Toc,
            contentDescription = resources.getString(R.string.reader_toc),
            isSheetOpen = chromeMode is ReaderChromeMode.Modal.Navigation,
            onClick = { onChromeEvent(ChromeEvent.OpenNavigation(ReaderNavigationTab.Toc)) }
        ),
        ReaderDockAction.Gallery to DockActionItem.SheetLauncher(
            action = ReaderDockAction.Gallery,
            icon = AperireIcons.PhotoLibrary,
            contentDescription = resources.getString(R.string.reader_action_gallery),
            isSheetOpen = chromeMode is ReaderChromeMode.Modal.Gallery,
            onClick = {
                openGalleryEntry(context, resources, uiState, onResetGalleryAnchor, onChromeEvent)
            }
        ),
        ReaderDockAction.AutoTurn to DockActionItem.PanelLauncher(
            action = ReaderDockAction.AutoTurn,
            icon = if (autoTurnRunning) AperireIcons.AutoplayFilled else AperireIcons.Autoplay,
            contentDescription = autoTurnDesc,
            label = autoTurnDesc,
            isPanelOpen = isAutoTurnPanelOpen,
            isHighlighted = isAutoTurnPanelOpen || autoTurnRunning,
            onOpenPanel = { togglePanel(ReaderDockAction.AutoTurn, isAutoTurnPanelOpen) }
        ),
        ReaderDockAction.ReadAloud to DockActionItem.PanelLauncher(
            action = ReaderDockAction.ReadAloud,
            icon = AperireIcons.Headphones,
            contentDescription = readAloudDesc,
            label = readAloudDesc,
            isPanelOpen = isReadAloudPanelOpen,
            isHighlighted = isReadAloudPanelOpen || isCurrentBookTtsActive,
            onOpenPanel = { togglePanel(ReaderDockAction.ReadAloud, isReadAloudPanelOpen) }
        ),
        ReaderDockAction.Bookmark to DockActionItem.ToggleShortcut(
            action = ReaderDockAction.Bookmark,
            inactiveIcon = AperireIcons.BookmarkBorder,
            activeIcon = AperireIcons.Bookmark,
            contentDescription = resources.getString(R.string.reader_action_bookmark),
            isActive = isCurrentBookmarked,
            onToggle = actions.onToggleBookmark
        ),
        ReaderDockAction.Note to DockActionItem.SheetLauncher(
            action = ReaderDockAction.Note,
            icon = AperireIcons.EditNote,
            contentDescription = resources.getString(R.string.reader_action_note),
            isSheetOpen = chromeMode is ReaderChromeMode.Modal.BookmarkNoteEditor,
            onClick = { onChromeEvent(ChromeEvent.OpenBookmarkNoteEditor()) }
        ),
        ReaderDockAction.Settings to DockActionItem.SheetLauncher(
            action = ReaderDockAction.Settings,
            icon = AperireIcons.Tune,
            contentDescription = resources.getString(R.string.reader_settings),
            isSheetOpen = chromeMode is ReaderChromeMode.Modal.Settings,
            onClick = { onChromeEvent(ChromeEvent.OpenSettings) }
        ),
        ReaderDockAction.ThemeMode to DockActionItem.CycleShortcut(
            action = ReaderDockAction.ThemeMode,
            icon = settings.themeMode.dockIcon(),
            contentDescription = resources.getString(R.string.appearance_theme_mode_toggle, themeModeLabel),
            label = themeModeLabel,
            onCycle = actions.onCycleThemeMode
        ),
        ReaderDockAction.Brightness to DockActionItem.PanelLauncher(
            action = ReaderDockAction.Brightness,
            icon = if (brightnessPreview.followSystem) AperireIcons.BrightnessAuto else AperireIcons.BrightnessHigh,
            contentDescription = brightnessDesc,
            label = brightnessDesc,
            isPanelOpen = isBrightnessPanelOpen,
            onOpenPanel = {
                syncSystemBrightnessIfNeeded(context, isBrightnessPanelOpen, brightnessPreview)
                togglePanel(ReaderDockAction.Brightness, isBrightnessPanelOpen)
            }
        ),
        ReaderDockAction.PageMode to DockActionItem.CycleShortcut(
            action = ReaderDockAction.PageMode,
            icon = if (isScrollPageMode) AperireIcons.ViewDay else AperireIcons.ViewCarousel,
            contentDescription = pageModeLabel,
            label = pageModeLabel,
            onCycle = actions.onTogglePageMode
        ),
        ReaderDockAction.Search to DockActionItem.SheetLauncher(
            action = ReaderDockAction.Search,
            icon = AperireIcons.Search,
            contentDescription = searchDesc,
            label = searchDesc,
            isSheetOpen = chromeMode is ReaderChromeMode.Modal.Search,
            onClick = { onChromeEvent(ChromeEvent.OpenSearch) }
        ),
        ReaderDockAction.JumpBack to DockActionItem.SheetLauncher(
            action = ReaderDockAction.JumpBack,
            icon = AperireIcons.Undo,
            contentDescription = resources.getString(R.string.reader_action_jump_back),
            enabled = uiState.canJumpBack,
            dismissOnInvoke = false,
            onClick = { performJumpBackWithToast(context, resources, actions.onJumpBack) }
        ),
        ReaderDockAction.BookStyle to DockActionItem.ToggleShortcut(
            action = ReaderDockAction.BookStyle,
            inactiveIcon = AperireIcons.Style,
            activeIcon = AperireIcons.StyleFilled,
            contentDescription = bookStyleDesc,
            label = bookStyleDesc,
            isActive = !settings.overrideBookFont && !settings.overrideBookLayout,
            onToggle = actions.onToggleBookStyle
        ),
        ReaderDockAction.KeepScreenOn to DockActionItem.ToggleShortcut(
            action = ReaderDockAction.KeepScreenOn,
            inactiveIcon = AperireIcons.Aod,
            activeIcon = AperireIcons.AodFilled,
            contentDescription = keepScreenOnDesc,
            label = keepScreenOnDesc,
            isActive = settings.keepScreenOn,
            onToggle = actions.onToggleKeepScreenOn
        ),
        ReaderDockAction.OneHandedMode to DockActionItem.ToggleShortcut(
            action = ReaderDockAction.OneHandedMode,
            inactiveIcon = AperireIcons.PanToolAlt,
            activeIcon = AperireIcons.PanToolAltFilled,
            contentDescription = oneHandedModeDesc,
            label = oneHandedModeDesc,
            isActive = settings.oneHandedMode,
            onToggle = actions.onToggleOneHandedMode
        ),
        ReaderDockAction.ScreenOrientation to DockActionItem.CycleShortcut(
            action = ReaderDockAction.ScreenOrientation,
            icon = settings.screenOrientation.dockIcon(
                isCurrentlyLandscape = isCurrentlyLandscape,
                isSystemAutoRotateEnabled = isSystemAutoRotateEnabled
            ),
            contentDescription = resources.getString(
                R.string.reader_action_screen_orientation_desc,
                screenOrientationLabel
            ),
            label = screenOrientationLabel,
            isHighlighted = settings.screenOrientation != ScreenOrientation.System,
            onCycle = {
                actions.onCycleScreenOrientation(isCurrentlyLandscape, isSystemAutoRotateEnabled)
            }
        ),
        ReaderDockAction.WritingMode to DockActionItem.CycleShortcut(
            action = ReaderDockAction.WritingMode,
            icon = settings.writingMode.dockIcon(),
            contentDescription = resources.getString(
                R.string.reader_action_writing_mode_desc,
                writingModeLabel
            ),
            label = writingModeLabel,
            isHighlighted = settings.writingMode != WritingMode.Auto,
            onCycle = actions.onCycleWritingMode
        ),
        ReaderDockAction.ChineseConversion to DockActionItem.CycleShortcut(
            action = ReaderDockAction.ChineseConversion,
            icon = settings.chineseConversion.dockIcon(),
            contentDescription = resources.getString(
                R.string.reader_action_chinese_conversion_desc,
                chineseConversionLabel
            ),
            label = chineseConversionLabel,
            isHighlighted = settings.chineseConversion != ChineseConversionMode.None,
            onCycle = actions.onCycleChineseConversion
        )
    )
    return settings.dockActionOrder.mapNotNull { builders[it] }
}

private fun DarkModePreference.dockIcon(): ImageVector = when (this) {
    DarkModePreference.System -> AperireIcons.Routine
    DarkModePreference.Light -> AperireIcons.LightMode
    DarkModePreference.Dark -> AperireIcons.DarkMode
}

private fun ScreenOrientation.dockIcon(
    isCurrentlyLandscape: Boolean,
    isSystemAutoRotateEnabled: Boolean
): ImageVector = when (this) {
    ScreenOrientation.System -> when {
        isSystemAutoRotateEnabled -> AperireIcons.ScreenRotation
        isCurrentlyLandscape -> AperireIcons.StayCurrentLandscape
        else -> AperireIcons.StayCurrentPortrait
    }
    ScreenOrientation.Portrait -> AperireIcons.ScreenLockPortrait
    ScreenOrientation.Landscape -> AperireIcons.ScreenLockLandscape
}

private fun ScreenOrientation.dockLabelRes(isSystemAutoRotateEnabled: Boolean): Int = when (this) {
    ScreenOrientation.System -> if (isSystemAutoRotateEnabled) {
        R.string.reader_action_screen_orientation_auto
    } else {
        R.string.reader_settings_screen_orientation_system
    }
    ScreenOrientation.Portrait -> R.string.reader_action_screen_orientation_portrait
    ScreenOrientation.Landscape -> R.string.reader_action_screen_orientation_landscape
}

private fun WritingMode.dockIcon(): ImageVector = when (this) {
    WritingMode.Auto -> AperireIcons.MenuBook
    WritingMode.Horizontal -> AperireIcons.FormatTextdirectionLToR
    WritingMode.VerticalRtl -> AperireIcons.FormatTextdirectionVertical
}

private fun WritingMode.dockLabelRes(): Int = when (this) {
    WritingMode.Auto -> R.string.reader_settings_writing_mode
    WritingMode.Horizontal -> R.string.reader_settings_writing_mode_horizontal
    WritingMode.VerticalRtl -> R.string.reader_settings_writing_mode_vertical_rtl
}

private fun ChineseConversionMode.dockIcon(): ImageVector = when (this) {
    ChineseConversionMode.None -> AperireIcons.ChineseScript
    ChineseConversionMode.ToSimplified -> AperireIcons.ChineseSimplified
    ChineseConversionMode.ToTraditional -> AperireIcons.ChineseTraditional
}

private fun ChineseConversionMode.dockLabelRes(): Int = when (this) {
    ChineseConversionMode.None -> R.string.reader_settings_chinese_conversion
    ChineseConversionMode.ToSimplified -> R.string.reader_settings_chinese_conversion_simplified
    ChineseConversionMode.ToTraditional -> R.string.reader_settings_chinese_conversion_traditional
}

private fun openGalleryEntry(
    context: Context,
    resources: Resources,
    uiState: ReaderUiState,
    onResetGalleryAnchor: () -> Unit,
    onChromeEvent: (ChromeEvent) -> Unit
) {
    val preview = resolveGalleryEntryPreview(uiState)
    if (preview != null) {
        onResetGalleryAnchor()
        onChromeEvent(ChromeEvent.OpenGallery(preview))
    } else {
        Toast.makeText(context, resources.getString(R.string.reader_no_illustrations), Toast.LENGTH_SHORT).show()
    }
}

private fun syncSystemBrightnessIfNeeded(
    context: Context,
    isBrightnessPanelOpen: Boolean,
    brightnessPreview: BrightnessPreviewState
) {
    if (!isBrightnessPanelOpen && brightnessPreview.followSystem) {
        readSystemBrightnessFraction(context)?.let { brightnessPreview.onPreview(true, it) }
    }
}

private fun performJumpBackWithToast(
    context: Context,
    resources: Resources,
    onJumpBack: () -> ReadingAnchor?
) {
    val restored = onJumpBack() ?: return
    val label = restored.chapterTitle.ifBlank { resources.getString(R.string.reader_action_jump_back) }
    Toast.makeText(context, resources.getString(R.string.reader_jump_back_toast, label), Toast.LENGTH_SHORT).show()
}

private fun resolveGalleryEntryPreview(uiState: ReaderUiState): BookImagePreview? {
    val firstIllust = uiState.illustrations.firstOrNull()
    return when {
        uiState.isCurrentChapterCover || (firstIllust == null && uiState.book != null) ->
            BookImagePreview(url = BOOK_COVER_VIRTUAL_URL, alt = uiState.book?.title)
        firstIllust != null -> BookImagePreview(
            url = firstIllust.path,
            alt = firstIllust.alt,
            width = firstIllust.width,
            height = firstIllust.height
        )
        else -> null
    }
}

private data class JumpTrailLayout(
    val side: SideEdgeSlot,
    val edgeMarginDp: Float,
    val verticalBias: Float
)

private fun computeJumpTrailLayout(
    settings: ReadingSettings,
    totalPages: Int,
    isVerticalWriting: Boolean
): JumpTrailLayout {
    val jumpTrailSide = settings.sideOf(SideEdgeComponent.JumpTrail)
    val chapterRailSide = settings.sideOf(SideEdgeComponent.ChapterEdgeRail)
    val brightnessSide = settings.sideOf(SideEdgeComponent.EdgeBrightness)
    val hasInteractiveChapterRail = settings.pageMode == PageMode.Scroll || totalPages > 1
    val sharesSideWithVerticalRail = jumpTrailSide != null && (
        jumpTrailSide == brightnessSide ||
            (jumpTrailSide == chapterRailSide && hasInteractiveChapterRail)
        )
    val effectiveSide = jumpTrailSide ?: SideEdgeSlot.Right
    val trailMargins = settings.pageMarginsFor(isVerticalWriting)
    return JumpTrailLayout(
        side = effectiveSide,
        edgeMarginDp = if (effectiveSide == SideEdgeSlot.Left) trailMargins.leftDp else trailMargins.rightDp,
        verticalBias = if (sharesSideWithVerticalRail) {
            SideEdgeTokens.SHARED_JUMP_TRAIL_VERTICAL_BIAS
        } else {
            SideEdgeTokens.TRACK_VERTICAL_BIAS
        }
    )
}

@Composable
private fun rememberAutoHideJumpRailVisible(
    isEligible: Boolean,
    latestTrailTimestamp: Long,
    currentChapterIndex: Int,
    currentPage: Int,
    displayMode: JumpTrailDisplayMode,
    isMenuOpen: Boolean,
    onCloseMenu: () -> Unit
): Boolean {
    var isAutoHideRailVisible by remember { mutableStateOf(false) }
    var lastShownTrailTimestamp by remember { mutableLongStateOf(0L) }
    var autoHideAnchorChapter by remember { mutableIntStateOf(-1) }
    var autoHideAnchorPage by remember { mutableIntStateOf(-1) }
    val latestOnCloseMenu by rememberUpdatedState(onCloseMenu)

    LaunchedEffect(latestTrailTimestamp) {
        if (latestTrailTimestamp == 0L) {
            isAutoHideRailVisible = false
            lastShownTrailTimestamp = 0L
            latestOnCloseMenu()
        }
    }

    LaunchedEffect(isEligible, isMenuOpen) {
        if (!isEligible && isMenuOpen) latestOnCloseMenu()
    }

    LaunchedEffect(isEligible, latestTrailTimestamp, displayMode) {
        if (isEligible && latestTrailTimestamp > 0L && latestTrailTimestamp != lastShownTrailTimestamp) {
            lastShownTrailTimestamp = latestTrailTimestamp
            autoHideAnchorChapter = currentChapterIndex
            autoHideAnchorPage = currentPage
            if (displayMode == JumpTrailDisplayMode.AutoHide) {
                isAutoHideRailVisible = true
            }
        }
    }

    val isCountdownActive = displayMode == JumpTrailDisplayMode.AutoHide && isAutoHideRailVisible && !isMenuOpen
    LaunchedEffect(currentChapterIndex, currentPage, isCountdownActive) {
        val movedPastAnchor = currentChapterIndex != autoHideAnchorChapter ||
            abs(currentPage - autoHideAnchorPage) >= 2
        if (isCountdownActive && autoHideAnchorChapter >= 0 && movedPastAnchor) {
            isAutoHideRailVisible = false
        }
    }

    LaunchedEffect(latestTrailTimestamp, isCountdownActive, isEligible) {
        if (isCountdownActive && isEligible) {
            delay(ReadingJumpHistory.AUTO_HIDE_TIMEOUT_MS)
            isAutoHideRailVisible = false
        }
    }

    return isAutoHideRailVisible
}

@Composable
private fun ReaderJumpTrailHost(
    uiState: ReaderUiState,
    settings: ReadingSettings,
    chromeMode: ReaderChromeMode,
    isContentReady: Boolean,
    isCoverChapter: Boolean,
    isVerticalWriting: Boolean,
    activeEdgeDragSide: SideEdgeSlot?,
    indicatorColor: Color,
    isMenuOpen: Boolean,
    onNotifyMenuOpen: (Boolean) -> Unit,
    onPruneExpiredHistory: () -> Unit,
    hasJumpBackProvider: () -> Boolean,
    onJumpToAnchor: (Int) -> Unit,
    onMenuOpenChange: (Boolean) -> Unit
) {
    val latestOnNotifyMenuOpen by rememberUpdatedState(onNotifyMenuOpen)
    LaunchedEffect(isMenuOpen) { latestOnNotifyMenuOpen(isMenuOpen) }

    val jumpTrailSide = settings.sideOf(SideEdgeComponent.JumpTrail)
    val isEligible = chromeMode is ReaderChromeMode.Immersive &&
        isContentReady &&
        !isCoverChapter &&
        uiState.canJumpBack &&
        jumpTrailSide != null
    val latestTrailTimestamp = uiState.jumpHistory.firstOrNull()?.lastVisitedAtMs ?: 0L

    val isAutoHideRailVisible = rememberAutoHideJumpRailVisible(
        isEligible = isEligible,
        latestTrailTimestamp = latestTrailTimestamp,
        currentChapterIndex = uiState.currentChapterIndex,
        currentPage = uiState.currentPage,
        displayMode = settings.jumpTrailDisplayMode,
        isMenuOpen = isMenuOpen,
        onCloseMenu = { onMenuOpenChange(false) }
    )

    val showJumpTrailRail = isEligible && activeEdgeDragSide != jumpTrailSide && when (settings.jumpTrailDisplayMode) {
        JumpTrailDisplayMode.AutoHide -> isAutoHideRailVisible
        JumpTrailDisplayMode.Always -> true
    }
    val layout = computeJumpTrailLayout(settings, uiState.totalPages, isVerticalWriting)

    ReaderJumpTrailOverlay(
        railVisible = showJumpTrailRail,
        menuExpanded = isMenuOpen && isEligible,
        anchors = uiState.jumpHistory,
        edgeMarginDp = layout.edgeMarginDp,
        side = layout.side,
        indicatorColor = indicatorColor,
        verticalBias = layout.verticalBias,
        onToggleMenu = {
            if (!isMenuOpen) {
                onPruneExpiredHistory()
                if (hasJumpBackProvider()) onMenuOpenChange(true)
            } else {
                onMenuOpenChange(false)
            }
        },
        onDismissMenu = { onMenuOpenChange(false) },
        onSelectAnchor = { index ->
            onMenuOpenChange(false)
            onJumpToAnchor(index)
        }
    )
}

@Composable
private fun ReaderModalsHost(
    uiState: ReaderUiState,
    settings: ReadingSettings,
    autoTurnState: AutoTurnSessionState,
    autoTurnTimerRemainingSec: StateFlow<Int>,
    adjacentBooksState: ReaderAdjacentBooksState,
    ttsState: TtsPlaybackState,
    ttsSleepTimerRemainingSec: StateFlow<Int>,
    searchStateFlow: StateFlow<BookSearchState>,
    bookmarksFlow: StateFlow<List<Bookmark>>,
    bookProgressMapFlow: StateFlow<Map<Long, ReadingProgress>>,
    chromeMode: ReaderChromeMode,
    currentChapterTitle: String,
    isRtlReading: Boolean?,
    isVerticalWriting: Boolean?,
    activeGalleryAnchor: BookImageAnchor?,
    actions: ReaderModalsActions,
    onClearGalleryAnchor: () -> Unit,
    onSearchBarBoundsOnScreen: (Rect) -> Unit,
    onSearchSheetDismissingToDock: () -> Unit,
    onChromeEvent: (ChromeEvent) -> Unit,
    onNavigateToCustomCss: () -> Unit,
    onNavigateToFontSettings: () -> Unit
) {
    val settingsSheetState = rememberReaderSettingsSheetState()
    if (chromeMode is ReaderChromeMode.Modal.Settings) {
        ReaderSettingsSheet(
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) },
            state = settingsSheetState,
            isRtlReading = isRtlReading,
            isVerticalWriting = isVerticalWriting,
            onNavigateToCustomCss = {
                onChromeEvent(ChromeEvent.DismissModal)
                onNavigateToCustomCss()
            },
            onNavigateToFontSettings = {
                onChromeEvent(ChromeEvent.DismissModal)
                onNavigateToFontSettings()
            }
        )
    }

    if (chromeMode is ReaderChromeMode.Modal.TtsSettings) {
        ReaderTtsSheet(
            state = ttsState,
            sleepTimerRemainingFlow = ttsSleepTimerRemainingSec,
            onLoadCatalog = actions.onEnsureTtsCatalogLoaded,
            onCommitSpeechRate = actions.onUpdateTtsSpeechRate,
            onCommitPitch = actions.onUpdateTtsPitch,
            onToggleAutoFollow = actions.onSetTtsAutoFollow,
            onToggleStopOnExitReader = actions.onSetTtsStopOnExitReader,
            onSelectSleepTimer = actions.onSetTtsSleepTimer,
            onSelectEngine = actions.onSelectTtsEngine,
            onSelectVoice = actions.onSelectTtsVoice,
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) }
        )
    }

    if (chromeMode is ReaderChromeMode.Modal.AutoTurnSettings) {
        ReaderAutoTurnSheet(
            settings = settings,
            sessionState = autoTurnState,
            timerRemainingFlow = autoTurnTimerRemainingSec,
            onSelectAutoScrollMode = actions.onSelectAutoScrollMode,
            onCommitIntervalSeconds = actions.onCommitAutoTurnInterval,
            onCommitScrollSpeed = actions.onCommitAutoScrollSpeed,
            onSelectStopMode = actions.onSelectAutoTurnStopMode,
            onToggleHoldToPause = actions.onToggleAutoTurnHoldToPause,
            onToggleShowProgress = actions.onToggleAutoTurnShowProgress,
            onToggleKeepScreenOn = actions.onToggleAutoTurnKeepScreenOn,
            onToggleVolumeKeySpeed = actions.onToggleAutoTurnVolumeKeySpeed,
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) }
        )
    }

    if (chromeMode is ReaderChromeMode.Modal.Search) {
        val modalSearchState by searchStateFlow.collectAsState()
        LaunchedEffect(Unit) { actions.onPrepareSearchSheet() }
        ReaderSearchSheet(
            searchState = modalSearchState,
            currentChapterIndex = uiState.currentChapterIndex,
            currentChapterProgress = uiState.currentChapterProgress,
            onQueryChange = { actions.onUpdateSearchQuery(it, false) },
            onSubmitQuery = { actions.onUpdateSearchQuery(it, true) },
            onClearQuery = actions.onClearSearch,
            onUpdateOptions = actions.onUpdateSearchOptions,
            onRequestChapterMatches = actions.onRequestSearchChapterMatches,
            onSelectMatch = actions.onJumpToSearchMatch,
            onRemoveHistoryQuery = actions.onRemoveSearchHistoryQuery,
            onClearHistory = actions.onClearSearchHistory,
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) },
            onSearchBarBoundsOnScreen = onSearchBarBoundsOnScreen,
            onBeforeAnimatedDismissToDock = onSearchSheetDismissingToDock
        )
    }

    val navMode = chromeMode as? ReaderChromeMode.Modal.Navigation
    val modalContext = LocalContext.current
    val modalResources = LocalResources.current
    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val labels = BookNotesMarkdownLabels(
            authorPrefix = modalResources.getString(R.string.reader_md_author_prefix),
            pinnedHeading = modalResources.getString(R.string.reader_md_pinned_heading),
            chapterFallbackPrefix = modalResources.getString(R.string.reader_md_chapter_prefix),
        )
        val markdown = actions.onBuildNotesMarkdown(labels)
        val written = runCatching {
            modalContext.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(markdown.toByteArray(Charsets.UTF_8))
            } != null
        }.getOrDefault(false)
        Toast.makeText(
            modalContext,
            modalResources.getString(
                if (written) R.string.reader_notes_export_markdown_success else R.string.reader_notes_export_markdown_failed
            ),
            Toast.LENGTH_SHORT
        ).show()
    }

    if (navMode != null) {
        val navBookmarks = bookmarksFlow.collectAsState().value
        val navBookProgress = bookProgressMapFlow.collectAsState().value
        ReaderNavigationSheet(
            initialTab = navMode.tab,
            tocTree = uiState.tocTree,
            currentChapterIndex = uiState.currentChapterIndex,
            activeAnchorId = uiState.activeAnchorId,
            bookmarks = navBookmarks,
            chapterByteOffsets = uiState.chapterByteOffsets,
            totalBytes = uiState.totalBytes,
            onSelectChapter = actions.onSelectChapter,
            onSelectBookmark = actions.onSelectBookmark,
            onEditBookmark = { bookmark ->
                if (bookmark.isInlineFootnote) {
                    onChromeEvent(
                        ChromeEvent.OpenFootnoteEditor(
                            FootnoteEditorRequest.EditCustom(
                                bookmarkUuid = bookmark.bookmarkUuid,
                                chapterIndex = bookmark.chapterIndex,
                                quote = bookmark.quote,
                                initialContent = bookmark.content,
                                startCharOffset = bookmark.charOffset,
                                endCharOffset = bookmark.endCharOffset,
                                textPrefix = bookmark.textPrefix,
                                textSuffix = bookmark.textSuffix,
                                isCrossBlock = bookmark.isCrossBlock,
                                isPinned = bookmark.isPinned,
                            )
                        )
                    )
                } else {
                    onChromeEvent(ChromeEvent.OpenBookmarkNoteEditor(bookmark))
                }
            },
            onTogglePinBookmark = actions.onTogglePinBookmark,
            onDeleteBookmark = actions.onDeleteBookmark,
            onExportNotesMarkdown = {
                val hasExportable = navBookmarks.any { it.hasNote || it.isInlineFootnote }
                if (!hasExportable) {
                    Toast.makeText(
                        modalContext,
                        modalResources.getString(R.string.reader_notes_export_empty_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val safeTitle = (uiState.book?.title.orEmpty().ifBlank { "notes" })
                        .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    exportMarkdownLauncher.launch("$safeTitle-notes.md")
                }
            },
            relatedBooks = adjacentBooksState.books,
            currentBookId = uiState.book?.id ?: 0L,
            progressByBookId = navBookProgress,
            onSelectBook = { targetBookId ->
                onChromeEvent(ChromeEvent.ChapterChanged)
                actions.onSelectRelatedBook(targetBookId)
            },
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) }
        )
    }

    ReaderAnnotationEditorModalsHost(
        chromeMode = chromeMode,
        currentChapterIndex = uiState.currentChapterIndex,
        currentChapterTitle = currentChapterTitle,
        actions = actions,
        onChromeEvent = onChromeEvent,
    )

    val galleryMode = chromeMode as? ReaderChromeMode.Modal.Gallery
    BookImageViewer(
        preview = galleryMode?.preview,
        bookId = uiState.book?.id ?: 0L,
        book = uiState.book,
        isFirstChapterCover = uiState.isChapterCover(0),
        illustrations = uiState.illustrations,
        currentChapterIndex = uiState.currentChapterIndex,
        currentChapterTitle = currentChapterTitle,
        onLoadImageBytes = actions.onResolveImageBytes,
        onJumpToLocation = { chapterIndex, blockIndex, imagePath ->
            onClearGalleryAnchor()
            onChromeEvent(ChromeEvent.DismissModal)
            actions.onJumpToImageLocation(chapterIndex, blockIndex, imagePath)
        },
        onSearchRemoteCovers = actions.onSearchRemoteCovers,
        onLoadRemotePreviewBytes = actions.onLoadRemotePreviewBytes,
        onApplyCoverFromUri = actions.onApplyCoverFromUri,
        onApplyCoverFromBytes = actions.onApplyCoverFromBytes,
        onApplyCoverFromRemoteCandidate = actions.onApplyCoverFromRemoteCandidate,
        onRestoreOriginalCover = actions.onRestoreOriginalCover,
        initialSourceAnchor = activeGalleryAnchor,
        onDismiss = {
            onClearGalleryAnchor()
            onChromeEvent(ChromeEvent.DismissModal)
        }
    )
}

@Composable
private fun ReaderAnnotationEditorModalsHost(
    chromeMode: ReaderChromeMode,
    currentChapterIndex: Int,
    currentChapterTitle: String,
    actions: ReaderModalsActions,
    onChromeEvent: (ChromeEvent) -> Unit,
) {
    val resources = LocalResources.current
    val noteEditorMode = chromeMode as? ReaderChromeMode.Modal.BookmarkNoteEditor
    if (noteEditorMode != null) {
        val editingBookmark = noteEditorMode.editingBookmark
        val chapterLabel = editingBookmark?.chapterTitle?.takeIf { it.isNotBlank() }
            ?: currentChapterTitle.ifBlank {
                val idx = editingBookmark?.chapterIndex ?: currentChapterIndex
                if (idx >= 0) resources.getString(R.string.reader_notes_chapter_fallback, idx + 1) else ""
            }
        BookmarkNoteEditorSheet(
            chapterLabel = chapterLabel,
            editingBookmark = editingBookmark,
            onSave = { content, title, pinned ->
                actions.onSaveBookmarkNote(content, title, pinned, editingBookmark)
            },
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) }
        )
    }

    val footnoteEditorMode = chromeMode as? ReaderChromeMode.Modal.FootnoteEditor
    if (footnoteEditorMode != null) {
        val req = footnoteEditorMode.request
        FootnoteEditorSheet(
            request = req,
            onSave = { content, pinned ->
                when (req) {
                    is FootnoteEditorRequest.NewCustom -> actions.onSaveCustomFootnote(
                        req.quote,
                        content,
                        req.startCharOffset,
                        req.endCharOffset,
                        req.textPrefix,
                        req.textSuffix,
                        req.isCrossBlock,
                        pinned,
                        "",
                        req.chapterIndex
                    )
                    is FootnoteEditorRequest.EditCustom -> actions.onSaveCustomFootnote(
                        req.quote,
                        content,
                        req.startCharOffset,
                        req.endCharOffset,
                        req.textPrefix,
                        req.textSuffix,
                        req.isCrossBlock,
                        pinned,
                        req.bookmarkUuid,
                        req.chapterIndex
                    )
                    is FootnoteEditorRequest.EditNative -> actions.onOverrideNativeFootnote(
                        req.nativeKey,
                        content,
                        req.nativeAnchorId,
                        req.existingUuid,
                        req.chapterIndex
                    )
                }
            },
            onDismiss = { onChromeEvent(ChromeEvent.DismissModal) }
        )
    }
}

@Composable
private fun ReaderSelectionToolbarHost(
    chromeMode: ReaderChromeMode,
    isCoverChapter: Boolean,
    canvasBoundsInRoot: Rect,
    currentChapterIndex: Int,
    currentCharOffset: Int,
    engineController: ReaderEngineHandle?,
    onStartTtsFromAnchor: (blockIndex: Int, charOffset: Int) -> Unit,
    onSearchQuery: (String) -> Unit,
    onChromeEvent: (ChromeEvent) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val clipboardManager = LocalClipboardManager.current
    val haptics = AperireHaptics.current
    val containerSize = LocalWindowInfo.current.containerSize

    val currentSelection = (chromeMode as? ReaderChromeMode.TextSelection)?.event
    val activeSelectionRect = currentSelection
        ?.takeIf { it.active && !it.isScrolling && !isCoverChapter }
        ?.rect
    var measuredToolbarSize by remember { mutableStateOf(IntSize.Zero) }

    // 缓存最后一次有效选区与锚点，确保退出动画期间工具栏停留在原位平滑收起。
    val lastToolbarCache = remember {
        object {
            var position = SelectionAnchorMath.ToolbarPosition(
                x = 0f,
                y = 0f,
                placement = SelectionAnchorMath.VerticalPlacement.ABOVE
            )
            var selection: ReaderOutboundEvent.TextSelectionChanged? = null
        }
    }

    val toolbarPos = if (activeSelectionRect != null) {
        val absoluteRect = remember(activeSelectionRect, canvasBoundsInRoot) {
            val offset = canvasBoundsInRoot.topLeft
            activeSelectionRect.copy(
                left = activeSelectionRect.left + offset.x,
                top = activeSelectionRect.top + offset.y,
                right = activeSelectionRect.right + offset.x,
                bottom = activeSelectionRect.bottom + offset.y,
                firstLineTop = activeSelectionRect.firstLineTop + offset.y,
                firstLineBottom = activeSelectionRect.firstLineBottom + offset.y,
                lastLineTop = activeSelectionRect.lastLineTop + offset.y,
                lastLineBottom = activeSelectionRect.lastLineBottom + offset.y
            )
        }
        val topInset = WindowInsets.statusBars.getTop(density).toFloat()
        val bottomInset = WindowInsets.navigationBars.getBottom(density).toFloat()
        val toolbarWidthPx = if (measuredToolbarSize.width > 0) {
            measuredToolbarSize.width.toFloat()
        } else {
            with(density) { DEFAULT_SELECTION_TOOLBAR_WIDTH.toPx() }
        }
        val toolbarHeightPx = if (measuredToolbarSize.height > 0) {
            measuredToolbarSize.height.toFloat()
        } else {
            with(density) { DEFAULT_SELECTION_TOOLBAR_HEIGHT.toPx() }
        }

        remember(
            absoluteRect,
            toolbarWidthPx,
            toolbarHeightPx,
            containerSize.width,
            containerSize.height,
            topInset,
            bottomInset
        ) {
            SelectionAnchorMath.calculatePosition(
                selectionRect = absoluteRect,
                toolbarWidthPx = toolbarWidthPx,
                toolbarHeightPx = toolbarHeightPx,
                viewportWidthPx = containerSize.width,
                viewportHeightPx = containerSize.height,
                topSafeInsetPx = topInset,
                bottomSafeInsetPx = bottomInset
            )
        }.also { computed ->
            lastToolbarCache.position = computed
            lastToolbarCache.selection = currentSelection
        }
    } else {
        lastToolbarCache.position
    }

    fun dispatchTextAction(action: (String) -> Unit) {
        val text = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty()
        action(text)
        onChromeEvent(ChromeEvent.ClearSelection)
        engineController?.clearSelection()
    }

    ReaderSelectionToolbar(
        visible = activeSelectionRect != null,
        position = toolbarPos,
        onCopy = {
            dispatchTextAction { text ->
                clipboardManager.setText(AnnotatedString(text))
                haptics.confirm()
                Toast.makeText(context, resources.getString(R.string.reader_selection_copied_toast), Toast.LENGTH_SHORT).show()
            }
        },
        onAddFootnote = {
            val sel = currentSelection ?: lastToolbarCache.selection
            val quote = sel?.selectedText.orEmpty().trim()
            val anchor = sel?.anchor
            engineController?.clearSelection()
            if (quote.isNotEmpty() && currentChapterIndex >= 0) {
                onChromeEvent(
                    ChromeEvent.OpenFootnoteEditor(
                        FootnoteEditorRequest.NewCustom(
                            chapterIndex = currentChapterIndex,
                            quote = quote,
                            startCharOffset = anchor?.chapterStartOffset,
                            endCharOffset = anchor?.chapterEndOffset,
                            textPrefix = anchor?.textPrefix.orEmpty(),
                            textSuffix = anchor?.textSuffix.orEmpty(),
                            isCrossBlock = anchor?.isCrossBlock ?: false
                        )
                    )
                )
            } else {
                onChromeEvent(ChromeEvent.ClearSelection)
            }
        },
        onReadAloud = {
            val anchor = (currentSelection ?: lastToolbarCache.selection)?.anchor
            engineController?.clearSelection()
            onChromeEvent(ChromeEvent.ClearSelection)
            onStartTtsFromAnchor(anchor?.blockIndex ?: currentCharOffset, anchor?.startOffset ?: 0)
        },
        onSearch = {
            val query = (currentSelection ?: lastToolbarCache.selection)?.selectedText.orEmpty().trim()
            engineController?.clearSelection()
            if (query.isNotEmpty()) {
                onSearchQuery(query)
                onChromeEvent(ChromeEvent.OpenSearch)
            } else {
                onChromeEvent(ChromeEvent.ClearSelection)
            }
        },
        onShare = { dispatchTextAction { ProcessTextHelper.executeShare(context, it) } },
        onWebSearch = { dispatchTextAction { ProcessTextHelper.executeWebSearch(context, it) } },
        onProcessTextAction = { action ->
            dispatchTextAction { ProcessTextHelper.executeProcessText(context, it, action.component) }
        },
        onSizeMeasured = { measuredToolbarSize = it }
    )
}
// endregion

// region 3. Chrome Mode & System Bar Policies
internal fun resolveReaderBottomBarMode(
    chromeMode: ReaderChromeMode,
    isContentReady: Boolean,
    isCoverChapter: Boolean,
    isSearchInspecting: Boolean,
    isSearchSheetDismissingToDock: Boolean,
    isCurrentBookTtsActive: Boolean,
    pendingTtsDockHandoff: Boolean,
): ReaderBottomBarMode {
    if (!isContentReady) return ReaderBottomBarMode.Hidden
    if (chromeMode is ReaderChromeMode.Controls) return ReaderBottomBarMode.Controls
    if (isCoverChapter) return ReaderBottomBarMode.Hidden

    val showSearchDock = isSearchInspecting && (
        chromeMode is ReaderChromeMode.Immersive ||
            (chromeMode is ReaderChromeMode.Modal.Search && isSearchSheetDismissingToDock)
        )
    if (showSearchDock) return ReaderBottomBarMode.Search

    val showReadAloudDock = (isCurrentBookTtsActive || pendingTtsDockHandoff) &&
        chromeMode is ReaderChromeMode.Immersive
    return if (showReadAloudDock) ReaderBottomBarMode.ReadAloud else ReaderBottomBarMode.Hidden
}

sealed interface ReaderChromeMode {
    data object Immersive : ReaderChromeMode

    data class TextSelection(
        val event: ReaderOutboundEvent.TextSelectionChanged
    ) : ReaderChromeMode

    data class Controls(
        val activePanel: ReaderDockPanel = ReaderDockPanel.Progress
    ) : ReaderChromeMode

    sealed interface Modal : ReaderChromeMode {
        data class Navigation(val tab: ReaderNavigationTab) : Modal
        data object Settings : Modal
        data object Search : Modal
        data object TtsSettings : Modal
        data object AutoTurnSettings : Modal
        data class Gallery(val preview: BookImagePreview) : Modal
        data class Footnote(val event: ReaderOutboundEvent.FootnoteTap) : Modal
        data class BookmarkNoteEditor(val editingBookmark: Bookmark? = null) : Modal
        data class FootnoteEditor(val request: FootnoteEditorRequest) : Modal
    }

    val showsSystemBars: Boolean
        get() = when (this) {
            is Controls -> true
            is Modal -> this !is Modal.Gallery && this !is Modal.Footnote
            is Immersive, is TextSelection -> false
        }

    fun reduce(event: ChromeEvent): ReaderChromeMode = when (event) {
        ChromeEvent.ToggleControls -> when (this) {
            is Immersive, is TextSelection -> Controls()
            is Controls -> if (activePanel != ReaderDockPanel.Progress) Controls(ReaderDockPanel.Progress) else Immersive
            is Modal -> this
        }
        ChromeEvent.DismissControls -> if (this is Controls) Immersive else this
        is ChromeEvent.SelectDockPanel -> if (this is Controls) copy(activePanel = event.panel) else this
        is ChromeEvent.OpenNavigation -> Modal.Navigation(event.tab)
        ChromeEvent.OpenSettings -> Modal.Settings
        ChromeEvent.OpenTtsSettings -> Modal.TtsSettings
        ChromeEvent.OpenAutoTurnSettings -> Modal.AutoTurnSettings
        is ChromeEvent.OpenGallery -> Modal.Gallery(event.preview)
        is ChromeEvent.OpenFootnote -> Modal.Footnote(event.event)
        is ChromeEvent.OpenBookmarkNoteEditor -> Modal.BookmarkNoteEditor(event.editingBookmark)
        is ChromeEvent.OpenFootnoteEditor -> Modal.FootnoteEditor(event.request)
        ChromeEvent.OpenSearch -> Modal.Search
        ChromeEvent.OpenReadAloud -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud))
        ChromeEvent.DismissModal -> when (this) {
            is Modal.TtsSettings -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud))
            is Modal.AutoTurnSettings -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn))
            is Modal -> Immersive
            else -> this
        }
        is ChromeEvent.SelectionChanged -> if (event.event.active) {
            when (this) {
                is Immersive, is TextSelection -> TextSelection(event.event)
                is Controls, is Modal -> this
            }
        } else {
            if (this is TextSelection) Immersive else this
        }
        ChromeEvent.ClearSelection,
        ChromeEvent.ChapterChanged -> if (this is TextSelection) Immersive else this
        ChromeEvent.HandleBack -> when (this) {
            is Modal.TtsSettings -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.ReadAloud))
            is Modal.AutoTurnSettings -> Controls(activePanel = ReaderDockPanel.ActionConfig(ReaderDockAction.AutoTurn))
            is Immersive, is TextSelection, is Modal -> Immersive
            is Controls -> if (activePanel != ReaderDockPanel.Progress) Controls(ReaderDockPanel.Progress) else Immersive
        }
    }
}

sealed interface ChromeEvent {
    data object ToggleControls : ChromeEvent
    data object DismissControls : ChromeEvent
    data class SelectDockPanel(val panel: ReaderDockPanel) : ChromeEvent
    data class OpenNavigation(val tab: ReaderNavigationTab) : ChromeEvent
    data object OpenSettings : ChromeEvent
    data object OpenTtsSettings : ChromeEvent
    data object OpenAutoTurnSettings : ChromeEvent
    data class OpenGallery(val preview: BookImagePreview) : ChromeEvent
    data class OpenFootnote(val event: ReaderOutboundEvent.FootnoteTap) : ChromeEvent
    data class OpenBookmarkNoteEditor(val editingBookmark: Bookmark? = null) : ChromeEvent
    data class OpenFootnoteEditor(val request: FootnoteEditorRequest) : ChromeEvent
    data object OpenSearch : ChromeEvent
    data object OpenReadAloud : ChromeEvent
    data object DismissModal : ChromeEvent
    data class SelectionChanged(val event: ReaderOutboundEvent.TextSelectionChanged) : ChromeEvent
    data object ClearSelection : ChromeEvent
    data object ChapterChanged : ChromeEvent
    data object HandleBack : ChromeEvent
}

internal sealed interface ReaderSystemBarPolicy {
    data object Restored : ReaderSystemBarPolicy

    data class ImmersiveSynced(
        val statusBarVisible: Boolean,
        val navigationBarVisible: Boolean,
        val lightSystemIcons: Boolean,
    ) : ReaderSystemBarPolicy
}

internal data class ReaderSystemBarsState(
    val isParentTransitioning: Boolean = false,
    val isTransitionTargetVisible: Boolean = true,
    val isSystemBarsVisible: Boolean = false,
    val showSystemStatusBar: Boolean = false,
    val isDarkReadingTheme: Boolean = false,
    val isCoverChapter: Boolean = false,
    val isResumed: Boolean = true,
    val hasWindowFocus: Boolean = true,
    val syncGeneration: Long = 0L,
) {
    val policy: ReaderSystemBarPolicy
        get() = resolveReaderSystemBarPolicy(this)

    val effectiveSyncGeneration: Long
        get() = if (policy is ReaderSystemBarPolicy.ImmersiveSynced) syncGeneration else 0L

    fun onLifecycleResumed(): ReaderSystemBarsState =
        copy(isResumed = true, syncGeneration = syncGeneration + 1L)

    fun onLifecyclePaused(): ReaderSystemBarsState =
        copy(isResumed = false)

    fun onWindowFocusChanged(hasFocus: Boolean): ReaderSystemBarsState =
        if (hasFocus) {
            copy(hasWindowFocus = true, syncGeneration = syncGeneration + 1L)
        } else {
            copy(hasWindowFocus = false)
        }
}
// endregion

// region 4. Fallback & Error Cards
@Composable
private fun OnlineChapterErrorOverlay(
    error: ReaderChapterLoadStatus.Error,
    onRetry: () -> Unit,
    onLogin: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (icon, titleRes, descRes) = when (error.kind) {
        ReaderOnlineErrorKind.AUTH_REQUIRED -> Triple(
            AperireIcons.Lock,
            R.string.reader_online_error_auth_title,
            R.string.reader_online_error_auth_desc,
        )
        ReaderOnlineErrorKind.RATE_LIMITED -> Triple(
            AperireIcons.HourglassBottom,
            R.string.reader_online_error_rate_limit_title,
            R.string.reader_online_error_rate_limit_desc,
        )
        ReaderOnlineErrorKind.NETWORK_ERROR,
        ReaderOnlineErrorKind.UNKNOWN -> Triple(
            AperireIcons.CloudOff,
            R.string.reader_online_error_network_title,
            R.string.reader_online_error_network_desc,
        )
    }

    ReaderErrorStatusCard(
        icon = icon,
        iconTint = MaterialTheme.colorScheme.primary,
        title = stringResource(titleRes),
        description = stringResource(descRes),
        onBack = onBack,
        onRetry = onRetry,
        onLogin = onLogin,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = modifier.padding(horizontal = 28.dp).fillMaxWidth()
    )
}

@Composable
private fun ReaderContentFallbackView(
    contentState: BookContentState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onLogin: (() -> Unit)? = null,
) {
    val isEmpty = contentState is BookContentState.Empty
    val titleRes = when (contentState) {
        is BookContentState.Empty -> R.string.reader_empty_book
        is BookContentState.Error -> when (contentState.reason) {
            BookContentErrorReason.NotFound -> R.string.reader_book_not_found
            is BookContentErrorReason.LoadFailed -> R.string.reader_book_load_failed
        }
        BookContentState.Loading, BookContentState.Ready -> return
    }
    val detailMessage = ((contentState as? BookContentState.Error)?.reason as? BookContentErrorReason.LoadFailed)
        ?.message
        ?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        ReaderErrorStatusCard(
            icon = if (isEmpty) AperireIcons.Info else AperireIcons.ErrorOutline,
            iconTint = if (isEmpty) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            title = stringResource(titleRes),
            description = detailMessage,
            onBack = onBack,
            onRetry = onRetry,
            onLogin = onLogin,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            descriptionMaxLines = 3
        )
    }
}

@Composable
private fun ReaderErrorStatusCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String?,
    onBack: () -> Unit,
    onRetry: (() -> Unit)?,
    onLogin: (() -> Unit)?,
    containerColor: Color,
    tonalElevation: Dp,
    modifier: Modifier = Modifier,
    descriptionMaxLines: Int = Int.MAX_VALUE
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = tonalElevation,
        modifier = modifier.widthIn(max = 360.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = descriptionMaxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onLogin != null) {
                    Button(onClick = onLogin) {
                        Text(text = stringResource(R.string.reader_online_action_login))
                    }
                    if (onRetry != null) {
                        FilledTonalButton(onClick = onRetry) {
                            Text(text = stringResource(R.string.reader_online_action_retry))
                        }
                    } else {
                        TextButton(onClick = onBack) {
                            Text(text = stringResource(R.string.reader_back))
                        }
                    }
                } else if (onRetry != null) {
                    Button(onClick = onRetry) {
                        Text(text = stringResource(R.string.reader_online_action_retry))
                    }
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.reader_back))
                    }
                } else {
                    Button(onClick = onBack) {
                        Text(text = stringResource(R.string.reader_back))
                    }
                }
            }
            if (onLogin != null && onRetry != null) {
                TextButton(onClick = onBack) {
                    Text(text = stringResource(R.string.reader_back))
                }
            }
        }
    }
}
// endregion

// region 5. Low-Level System Bar & State Savers
private val ReaderChromeModeSaver: Saver<ReaderChromeMode, Any> = listSaver(
    save = { mode ->
        when (mode) {
            is ReaderChromeMode.Immersive,
            is ReaderChromeMode.TextSelection -> listOf("immersive")
            is ReaderChromeMode.Controls -> when (val panel = mode.activePanel) {
                ReaderDockPanel.Progress -> listOf("controls", "progress")
                ReaderDockPanel.MoreActions -> listOf("controls", "more_actions")
                is ReaderDockPanel.ActionConfig -> listOf("controls", "action_config", panel.action.name)
            }
            is ReaderChromeMode.Modal.Navigation -> listOf("navigation", mode.tab.name)
            is ReaderChromeMode.Modal.Settings -> listOf("settings")
            is ReaderChromeMode.Modal.Search -> listOf("search")
            is ReaderChromeMode.Modal.TtsSettings -> listOf("tts_settings")
            is ReaderChromeMode.Modal.AutoTurnSettings -> listOf("auto_turn_settings")
            is ReaderChromeMode.Modal.Gallery -> listOf(
                "gallery",
                mode.preview.url,
                mode.preview.alt != null,
                mode.preview.alt.orEmpty(),
                mode.preview.width,
                mode.preview.height
            )
            is ReaderChromeMode.Modal.Footnote -> listOf(
                "footnote",
                mode.event.text,
                mode.event.label.orEmpty(),
                mode.event.anchorId.orEmpty()
            )
            is ReaderChromeMode.Modal.BookmarkNoteEditor -> listOf("bookmark_note_editor")
            is ReaderChromeMode.Modal.FootnoteEditor -> listOf("immersive")
        }
    },
    restore = { saved ->
        when (saved.firstOrNull() as? String) {
            "bookmark_note_editor" -> ReaderChromeMode.Modal.BookmarkNoteEditor()
            "controls" -> {
                val panel = when (saved.getOrNull(1) as? String) {
                    "more_actions" -> ReaderDockPanel.MoreActions
                    "action_config" -> {
                        val actionName = saved.getOrNull(2) as? String
                        ReaderDockAction.entries.firstOrNull { it.name == actionName }
                            ?.let { ReaderDockPanel.ActionConfig(it) }
                            ?: ReaderDockPanel.Progress
                    }
                    else -> ReaderDockPanel.Progress
                }
                ReaderChromeMode.Controls(activePanel = panel)
            }
            "navigation" -> {
                val tabName = saved.getOrNull(1) as? String
                ReaderNavigationTab.entries.firstOrNull { it.name == tabName }
                    ?.let { ReaderChromeMode.Modal.Navigation(it) }
                    ?: ReaderChromeMode.Immersive
            }
            "settings" -> ReaderChromeMode.Modal.Settings
            "search" -> ReaderChromeMode.Modal.Search
            "tts_settings" -> ReaderChromeMode.Modal.TtsSettings
            "auto_turn_settings" -> ReaderChromeMode.Modal.AutoTurnSettings
            "gallery" -> {
                val url = saved.getOrNull(1) as? String
                if (url != null) {
                    val hasAlt = saved.getOrNull(2) as? Boolean ?: false
                    val alt = if (hasAlt) saved.getOrNull(3) as? String else null
                    val width = saved.getOrNull(4) as? Int ?: 0
                    val height = saved.getOrNull(5) as? Int ?: 0
                    ReaderChromeMode.Modal.Gallery(BookImagePreview(url, alt, width, height))
                } else {
                    ReaderChromeMode.Immersive
                }
            }
            "footnote" -> {
                val text = saved.getOrNull(1) as? String
                if (!text.isNullOrBlank()) {
                    val label = (saved.getOrNull(2) as? String)?.ifBlank { null }
                    val anchorId = (saved.getOrNull(3) as? String)?.ifBlank { null }
                    ReaderChromeMode.Modal.Footnote(
                        ReaderOutboundEvent.FootnoteTap(
                            text = text,
                            label = label,
                            anchorId = anchorId
                        )
                    )
                } else {
                    ReaderChromeMode.Immersive
                }
            }
            else -> ReaderChromeMode.Immersive
        }
    }
)

internal fun resolveReaderSystemBarPolicy(
    state: ReaderSystemBarsState,
): ReaderSystemBarPolicy {
    if (state.isParentTransitioning || !state.isTransitionTargetVisible) {
        return ReaderSystemBarPolicy.Restored
    }
    return ReaderSystemBarPolicy.ImmersiveSynced(
        statusBarVisible = state.isSystemBarsVisible || state.showSystemStatusBar,
        navigationBarVisible = state.isSystemBarsVisible,
        lightSystemIcons = state.isCoverChapter || state.isDarkReadingTheme,
    )
}

private class SystemBarSyncTracker {
    var lastApplied: Pair<ReaderSystemBarPolicy, Long>? = null
}

private fun applySystemBarPolicy(
    insetsController: WindowInsetsControllerCompat?,
    view: View?,
    policy: ReaderSystemBarPolicy,
    prevLightStatusBars: Boolean,
    prevLightNavBars: Boolean,
) {
    insetsController ?: return
    when (policy) {
        ReaderSystemBarPolicy.Restored -> {
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            insetsController.isAppearanceLightStatusBars = prevLightStatusBars
            insetsController.isAppearanceLightNavigationBars = prevLightNavBars
            view?.requestApplyInsets()
        }
        is ReaderSystemBarPolicy.ImmersiveSynced -> {
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            when {
                policy.statusBarVisible && policy.navigationBarVisible -> {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                }
                !policy.statusBarVisible && !policy.navigationBarVisible -> {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                }
                else -> {
                    if (policy.statusBarVisible) {
                        insetsController.show(WindowInsetsCompat.Type.statusBars())
                    } else {
                        insetsController.hide(WindowInsetsCompat.Type.statusBars())
                    }
                    if (policy.navigationBarVisible) {
                        insetsController.show(WindowInsetsCompat.Type.navigationBars())
                    } else {
                        insetsController.hide(WindowInsetsCompat.Type.navigationBars())
                    }
                }
            }
            val appearanceLightBars = !policy.lightSystemIcons
            insetsController.isAppearanceLightStatusBars = appearanceLightBars
            insetsController.isAppearanceLightNavigationBars = appearanceLightBars
        }
    }
}
// endregion
