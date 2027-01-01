package com.dollchestra.aperire.ui.reader.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.BookSearchHighlight
import com.dollchestra.aperire.domain.reader.ChapterSeekMode
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReaderTapZoneMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsHighlightTarget
import com.dollchestra.aperire.domain.reader.UserFootnotePatchDto
import com.dollchestra.aperire.ui.reader.BookContentState
import com.dollchestra.aperire.ui.reader.ReaderUiState

private class BooleanLatch(var latched: Boolean)

@Stable
internal class SnapshotObstructionTracker {
    private var activeCount by mutableIntStateOf(0)

    val isObstructed: Boolean
        get() = activeCount > 0

    fun acquire(): () -> Unit {
        activeCount += 1
        var released = false
        return {
            if (!released) {
                released = true
                activeCount = (activeCount - 1).coerceAtLeast(0)
            }
        }
    }
}

internal val LocalSnapshotObstructionTracker = compositionLocalOf<SnapshotObstructionTracker?> { null }

@Immutable
internal data class ReaderContentInsets(
    val left: Dp = 0.dp,
    val top: Dp = 0.dp,
    val right: Dp = 0.dp,
    val bottom: Dp = 0.dp,
)

internal val LocalReaderContentInsets =
    compositionLocalOf { ReaderContentInsets() }

internal val LocalReaderPageDecorOverlay =
    compositionLocalOf<(@Composable BoxScope.() -> Unit)?> { null }

@Composable
internal fun ReportSnapshotObstruction(active: Boolean = true) {
    if (!active) return
    val tracker = LocalSnapshotObstructionTracker.current ?: return
    DisposableEffect(tracker) {
        val release = tracker.acquire()
        onDispose(release)
    }
}

interface ReaderEngineHandle {
    fun clearSelection()
    fun clearFootnoteHighlight()
    fun locateTtsHighlight(target: TtsHighlightTarget)
    fun seekInChapter(
        progress: Float,
        page: Int = 0,
        mode: ChapterSeekMode = ChapterSeekMode.PREVIEW
    )
    fun setAutoScroll(active: Boolean, speedPxPerSec: Float)
    fun requestPageTurn(forward: Boolean)
}

@Immutable
data class ReaderCanvasState(
    val uiState: ReaderUiState,
    val settings: ReadingSettings,
    val showControls: Boolean,
    val searchHighlight: BookSearchHighlight = BookSearchHighlight(),
    val ttsHighlight: TtsHighlightTarget? = null,
    val chapterFootnotePatches: List<UserFootnotePatchDto> = emptyList(),
    val ttsAutoFollow: Boolean = true,
    val isTtsPlaying: Boolean = false,
    val isAutoTurnRunning: Boolean = false,
    val autoTurnStopMode: AutoTurnStopMode = AutoTurnStopMode.Off,
    val onAutoTurnStop: (() -> Unit)? = null,
    val onAdjustAutoTurnSpeed: ((faster: Boolean) -> Unit)? = null,
    val onPeekCoverBitmaps: (() -> BookRepository.CoverBitmapBundle?)? = null,
    val onResolveCoverBitmaps: (suspend (reqWidth: Int, reqHeight: Int) -> BookRepository.CoverBitmapBundle?)? = null,
    val onToggleControls: () -> Unit,
    val onTapAction: ((ReaderTapAction) -> Unit)? = null,
    val onDoubleTap: (() -> Unit)? = null,
    val onCoverLongPress: ((coverRectInRoot: Rect?, coverBitmap: ImageBitmap?) -> Unit)? = null,
    val onImageLongPress: ((ReaderOutboundEvent.ImageLongPress) -> Unit)? = null,
    val onFootnoteTap: ((ReaderOutboundEvent.FootnoteTap) -> Unit)? = null,
    val onPrevChapter: () -> Unit,
    val onNextChapter: () -> Unit,
    val onRevertChapterTurn: ((chapterIndex: Int, toEnd: Boolean) -> Unit)? = null,
    val prevBook: Book? = null,
    val nextBook: Book? = null,
    val onPrevBook: (() -> Unit)? = null,
    val onNextBook: (() -> Unit)? = null,
    val onSelectChapter: ((Int) -> Unit)? = null,
    val onSelectChapterWithAnchor: ((Int, String?) -> Unit)? = null,
    val onProgressUpdate: (
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        currentPage: Int,
        totalPages: Int,
        epoch: Long,
        snippet: String,
        activeAnchor: String?
    ) -> Unit,
    val onNavigationAck: ((requestId: Long, chapterIndex: Int, success: Boolean, error: String?) -> Unit)? = null,
    val onResolveCurrentProgress: (() -> Pair<Int, Float>)? = null,
    val onChaptersHarvested: ((illustrations: List<BookIllustration>) -> Unit)? = null,
    val onSelectionAction: ((ReaderSelectionAction) -> Unit)? = null,
    val onTextSelectionChanged: ((ReaderOutboundEvent.TextSelectionChanged) -> Unit)? = null,
    val onBindController: ((ReaderEngineHandle) -> Unit)? = null,
    val onCanvasBoundsChanged: ((Rect) -> Unit)? = null,
) {
    val pullPrevBook: Book?
        get() = prevBook.takeIf { settings.pullToSwitchBook }

    val pullNextBook: Book?
        get() = nextBook.takeIf { settings.pullToSwitchBook }
}

@Composable
fun ReaderCanvas(
    state: ReaderCanvasState,
    modifier: Modifier = Modifier,
    isOpeningAsCover: Boolean = false,
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false,
    isSideEdgeDragging: Boolean = false,
    onWebEngineReady: () -> Unit = {},
    pageWrapper: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val contentState = state.uiState.contentState
    if (contentState is BookContentState.Empty || contentState is BookContentState.Error) return
    val book = state.uiState.book
    if (book == null) {
        if (isOpeningAsCover) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = coverBlurAlphaProvider().coerceIn(0f, 1f) }
                    .background(Color.Black)
            )
        }
        return
    }
    val isLoading = contentState is BookContentState.Loading
    val hasChapters = state.uiState.chapters.isNotEmpty()
    val isCover = if (hasChapters) state.uiState.isCurrentChapterCover else isOpeningAsCover
    if (!hasChapters && !isCover) return
    if (isLoading && !isCover) return

    val sessionKey = book.bookUuid.ifBlank { book.id.toString() }
    val dampedPullController = remember(sessionKey) { DampedPullController() }
    LaunchedEffect(state.uiState.currentChapterIndex, state.settings.pageMode, isCover) {
        dampedPullController.reset()
    }
    LaunchedEffect(isSideEdgeDragging) {
        if (isSideEdgeDragging) {
            dampedPullController.reset()
        }
    }

    val shouldMountWeb = rememberShouldMountReaderWeb(
        sessionKey = sessionKey,
        hasChapters = hasChapters,
        isCover = isCover,
        isLoading = isLoading,
        isCoverFlightActive = isCoverFlightActive,
    )

    Box(modifier = modifier.fillMaxSize()) {
        pageWrapper {
            if (shouldMountWeb) {
                ReaderWebCanvas(
                    state = state,
                    dampedPullController = dampedPullController,
                    isSideEdgeDragging = isSideEdgeDragging,
                    onEngineReady = onWebEngineReady,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (isCover) 0.01f else 1f },
                )
            }
        }

        AnimatedVisibility(
            visible = isCover,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(durationMillis = 200, easing = FastOutSlowInEasing)),
        ) {
            ReportSnapshotObstruction()
            ReaderCoverCanvas(
                book = book,
                settings = state.settings,
                dampedPullController = dampedPullController,
                isInteractive = isCover && hasChapters,
                hasNextChapter = state.uiState.chapters.size > 1,
                prevBook = state.pullPrevBook,
                nextBook = state.pullNextBook,
                onPeekCoverBitmaps = state.onPeekCoverBitmaps,
                onResolveCoverBitmaps = state.onResolveCoverBitmaps,
                onToggleControls = state.onToggleControls,
                onTapAction = state.onTapAction,
                onDoubleTap = state.onDoubleTap,
                onLongPress = state.onCoverLongPress,
                onNextChapter = state.onNextChapter,
                onPrevChapter = state.onPrevChapter,
                onPrevBook = state.onPrevBook,
                onNextBook = state.onNextBook,
                coverBlurAlphaProvider = coverBlurAlphaProvider,
                isCoverFlightActive = isCoverFlightActive,
                modifier = Modifier.fillMaxSize(),
            )
        }

        DampedPullOverlay(controller = dampedPullController)
    }
}

// 封面飞书结束后延后一帧挂载底层 WebView，避免 WebView 构造撞击落地交接帧；封面盖在上方时保持 0.01f 避免 HWUI 节流 rAF。
@Composable
private fun rememberShouldMountReaderWeb(
    sessionKey: String,
    hasChapters: Boolean,
    isCover: Boolean,
    isLoading: Boolean,
    isCoverFlightActive: Boolean,
): Boolean {
    val webMountedLatch = remember(sessionKey) { BooleanLatch(!isCover) }
    var allowCoverBackgroundWebMount by remember(sessionKey) { mutableStateOf(!isCover) }
    val readyForCoverBackgroundMount = hasChapters && !isLoading && !isCoverFlightActive
    LaunchedEffect(sessionKey, isCover, readyForCoverBackgroundMount) {
        if (!allowCoverBackgroundWebMount && readyForCoverBackgroundMount) {
            if (isCover) {
                withFrameNanos { }
            }
            allowCoverBackgroundWebMount = true
        }
    }
    val shouldMount = hasChapters && (webMountedLatch.latched || !isCover || allowCoverBackgroundWebMount)
    if (shouldMount) {
        webMountedLatch.latched = true
    }
    return shouldMount
}

fun resolveTapAction(
    offset: Offset,
    size: IntSize,
    settings: ReadingSettings,
    isRtl: Boolean = false,
): ReaderTapAction {
    if (!settings.tapSidesToTurn || size.width <= 0 || size.height <= 0) {
        return ReaderTapAction.ToggleControls
    }
    return ReaderTapZoneMath.resolveTapAction(
        fractionX = offset.x / size.width,
        fractionY = offset.y / size.height,
        layout = settings.tapZoneLayout,
        tapSidesToTurn = settings.tapSidesToTurn,
        swapTapZones = settings.swapTapZones,
        oneHandedMode = settings.oneHandedMode,
        isRtl = isRtl,
        customGridX1 = settings.customTapGridX1,
        customGridX2 = settings.customTapGridX2,
        customGridY1 = settings.customTapGridY1,
        customGridY2 = settings.customTapGridY2,
        customGridActions = settings.customTapGridActions,
    )
}
