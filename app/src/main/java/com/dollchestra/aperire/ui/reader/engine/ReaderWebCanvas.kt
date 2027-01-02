package com.dollchestra.aperire.ui.reader.engine

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.Toast
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.showToast
import com.dollchestra.aperire.data.diagnostics.AppLog
import com.dollchestra.aperire.data.diagnostics.MIN_RECOMMENDED_WEBVIEW_MAJOR
import com.dollchestra.aperire.data.diagnostics.detectCurrentWebViewMajorVersion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.dollchestra.aperire.ui.designsystem.theme.RoundedUiFont
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.book.collectChapterAnchors
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.ChapterSeekMode
import com.dollchestra.aperire.domain.reader.ChapterTurnMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PageTurnMath
import com.dollchestra.aperire.domain.reader.UserFootnotePatchDto
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.system.ReaderMemoryConfig
import com.dollchestra.aperire.domain.system.ReaderMemoryPolicy
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.reader.BookContentState
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.ReaderAutoTurnEffect
import com.dollchestra.aperire.ui.reader.ReaderFrameRateEffect
import com.dollchestra.aperire.ui.reader.ReaderFrameRateMode
import com.dollchestra.aperire.ui.reader.ReaderNavigationPhase
import com.dollchestra.aperire.ui.reader.ReaderVolumeKeyEffect
import com.dollchestra.aperire.ui.reader.resolveEyeCareCompositedColor
import kotlin.math.roundToInt
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

private const val LOCAL_INITIAL_PAINT_TIMEOUT_MS = 6_000L
private const val MAX_LOCAL_PAINT_TIMEOUT_RETRIES = 1
private const val POST_DRAG_AUTO_SCROLL_RESUME_MS = 1_200L
private const val PAGED_HIGH_REFRESH_HOLD_MS = 400L
private const val POST_CHAPTER_PRELOAD_DELAY_MS = 350L
private val AUTO_TURN_PROGRESS_BAR_HEIGHT = 2.dp
private val webViewOutdatedPrompted = AtomicBoolean(false)

private class AcquiredWebViewHolder(var value: AcquiredReaderWebView? = null)
private class ActiveHostLayoutHolder(var value: ReaderWebHostLayout? = null)

// 承载内缩版心 WebView 并将四边页边距（含页眉/页脚/系统栏区域）内的起手触摸透明转发给 WebView，避免边缘翻页死区。
private class ReaderWebHostLayout(context: Context) : FrameLayout(context) {
    var webView: ReaderWebView? = null
        private set
    private var forwardingMarginGesture: Boolean = false

    fun attachWebView(
        view: ReaderWebView,
        leftMarginPx: Int,
        topMarginPx: Int,
        rightMarginPx: Int,
        bottomMarginPx: Int,
    ) {
        if (webView === view && view.parent === this) {
            setMargins(leftMarginPx, topMarginPx, rightMarginPx, bottomMarginPx)
            return
        }
        detachWebView()
        (view.parent as? ViewGroup)?.removeView(view)
        val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            leftMargin = leftMarginPx
            topMargin = topMarginPx
            rightMargin = rightMarginPx
            bottomMargin = bottomMarginPx
        }
        addView(view, lp)
        webView = view
    }

    fun setMargins(leftMarginPx: Int, topMarginPx: Int, rightMarginPx: Int, bottomMarginPx: Int) {
        val child = webView ?: return
        val lp = (child.layoutParams as? LayoutParams)
            ?: LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        val changed = lp.leftMargin != leftMarginPx ||
            lp.topMargin != topMarginPx ||
            lp.rightMargin != rightMarginPx ||
            lp.bottomMargin != bottomMarginPx
        if (changed) {
            lp.leftMargin = leftMarginPx
            lp.topMargin = topMarginPx
            lp.rightMargin = rightMarginPx
            lp.bottomMargin = bottomMarginPx
            child.layoutParams = lp
        }
    }

    fun detachWebView(): ReaderWebView? {
        val child = webView
        webView = null
        forwardingMarginGesture = false
        if (child != null && child.parent === this) {
            removeView(child)
        }
        return child
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val child = webView
        if (child == null || child.parent !== this) {
            forwardingMarginGesture = false
            return super.dispatchTouchEvent(ev)
        }
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            forwardingMarginGesture = child.width > 0 && child.height > 0 &&
                (ev.x < child.left || ev.x >= child.right || ev.y < child.top || ev.y >= child.bottom)
        }
        if (!forwardingMarginGesture) {
            return super.dispatchTouchEvent(ev)
        }
        val dx = -child.left.toFloat()
        val dy = -child.top.toFloat()
        ev.offsetLocation(dx, dy)
        val handled = try {
            child.dispatchTouchEvent(ev)
        } finally {
            ev.offsetLocation(-dx, -dy)
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            forwardingMarginGesture = false
        }
        return handled
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebCanvas(
    state: ReaderCanvasState,
    dampedPullController: DampedPullController,
    modifier: Modifier = Modifier,
    isSideEdgeDragging: Boolean = false,
    onEngineReady: () -> Unit = {},
) {
    val book = state.uiState.book ?: return
    val chapters = state.uiState.chapters
    val targetIndex = (state.uiState.navigationPhase as? ReaderNavigationPhase.Seeking)?.targetChapterIndex
        ?: state.uiState.currentChapterIndex
    val chapter = chapters.getOrNull(targetIndex)
        ?: chapters.getOrNull(state.uiState.currentChapterIndex)
        ?: return
    val settings = state.settings
    val initialCharOffset = state.uiState.initialCharOffset
    val initialChapterProgress = state.uiState.initialChapterProgress
    val targetImagePath = state.uiState.targetImagePath
    val targetAnchor = state.uiState.targetAnchor
    val navigationPhase = state.uiState.navigationPhase
    val seekRequestId = state.uiState.seekRequestId
    val showControls = state.showControls
    val isCover = state.uiState.isCurrentChapterCover
    val warmupChapter = if (isCover && seekRequestId == 0L) {
        chapters.getOrNull(ReaderSeekMath.resolveMinChapterIndex(chapters)) ?: chapter
    } else {
        chapter
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(Unit) {
        if (!webViewOutdatedPrompted.get()) {
            val major = detectCurrentWebViewMajorVersion()
            if (major != null &&
                major < MIN_RECOMMENDED_WEBVIEW_MAJOR &&
                webViewOutdatedPrompted.compareAndSet(false, true)
            ) {
                AppLog.w(
                    "ReaderWebCanvas",
                    "Outdated system WebView detected: v$major (< $MIN_RECOMMENDED_WEBVIEW_MAJOR)",
                )
                context.applicationContext.showToast(
                    resources.getString(
                        R.string.reader_webview_outdated_toast,
                        major,
                        MIN_RECOMMENDED_WEBVIEW_MAJOR,
                    ),
                    duration = Toast.LENGTH_LONG,
                )
            }
        }
    }
    val densityState = LocalDensity.current
    val density = densityState.density
    val contentInsets = LocalReaderContentInsets.current
    val pageDecorOverlay = LocalReaderPageDecorOverlay.current
    val contentLeftIntPx = with(densityState) { contentInsets.left.toPx().roundToInt().coerceAtLeast(0) }
    val contentTopIntPx = with(densityState) { contentInsets.top.toPx().roundToInt().coerceAtLeast(0) }
    val contentRightIntPx = with(densityState) { contentInsets.right.toPx().roundToInt().coerceAtLeast(0) }
    val contentBottomIntPx = with(densityState) { contentInsets.bottom.toPx().roundToInt().coerceAtLeast(0) }
    val haptics = AperireHaptics.current
    val readingColors = LocalReadingColors.current
    val effectivePaperColor = remember(readingColors.background, settings.eyeCareWarmth, readingColors.isDark) {
        resolveEyeCareCompositedColor(readingColors.background, settings.eyeCareWarmth, readingColors.isDark)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    val coroutineScope = rememberCoroutineScope()

    val primaryColor = MaterialTheme.colorScheme.primary
    val bgHex = remember(readingColors.background) { readingColors.background.toRgbHex() }
    val fgHex = remember(readingColors.onBackground) { readingColors.onBackground.toRgbHex() }
    val accentHex = remember(primaryColor) { primaryColor.toRgbHex() }
    val bookVirtualBase = remember(book.bookUuid) { BookAssetProvider.getVirtualDomain(book.bookUuid) }

    val latestStateRef = rememberUpdatedState(state)
    val latestContextRef = rememberUpdatedState(context)
    val latestHapticsRef = rememberUpdatedState(haptics)
    val latestDensityRef = rememberUpdatedState(density)

    val obstructionTracker = LocalSnapshotObstructionTracker.current
    val latestObstructionTrackerRef = rememberUpdatedState(obstructionTracker)
    val isStartupSplashCleared = LocalStartupSplashCleared.current
    val isPullOverlayActive = dampedPullController.isVisible || dampedPullController.isOverlayRendered

    val resolvedLayout = remember(book.primaryWritingMode, book.pageProgressionDirection, book.language, settings.writingMode) {
        book.resolveWritingLayout(settings.writingMode)
    }
    val latestResolvedLayout by rememberUpdatedState(resolvedLayout)

    val sessionKey = book.bookUuid.ifBlank { book.id.toString() }
    var webViewRecreateEpoch by remember(sessionKey) { mutableIntStateOf(0) }
    var renderProcessCrashed by remember(sessionKey, webViewRecreateEpoch) { mutableStateOf(false) }
    var pendingRecreateOnStart by remember(sessionKey) { mutableStateOf(false) }
    var paintTimeoutRetryCount by remember(sessionKey) { mutableIntStateOf(0) }
    val activeWebViewHolder = remember(sessionKey) { AcquiredWebViewHolder() }
    val activeHostLayoutHolder = remember(sessionKey) { ActiveHostLayoutHolder() }
    var isCanvasTouchHeld by remember(sessionKey) { mutableStateOf(false) }
    var postDragResumeEpoch by remember(sessionKey) { mutableLongStateOf(0L) }
    var isPostDragResumeDelay by remember(sessionKey) { mutableStateOf(false) }
    var pagedMotionBoostEpoch by remember(sessionKey) { mutableLongStateOf(0L) }
    var isPagedMotionBoostActive by remember(sessionKey) { mutableStateOf(false) }
    val autoTurnProgressFraction = remember(sessionKey) { mutableFloatStateOf(0f) }
    val overlayWidthState = remember(sessionKey) { mutableFloatStateOf(0f) }
    var outerBoundsInRoot by remember(sessionKey) { mutableStateOf(Rect.Zero) }
    lateinit var pageTurnController: NativePageTurnController

    val handleNextChapterRequest: () -> Unit = {
        val currentState = latestStateRef.value
        val ui = currentState.uiState
        val atLastChapter = ui.chapters.isNotEmpty() && ui.currentChapterIndex >= ui.chapters.lastIndex
        val isAutoScrollBoundary = currentState.isAutoTurnRunning &&
            currentState.settings.usesContinuousAutoScroll &&
            !isCanvasTouchHeld
        if (isAutoScrollBoundary && (atLastChapter || currentState.autoTurnStopMode == AutoTurnStopMode.EndOfChapter)) {
            currentState.onAutoTurnStop?.invoke()
        } else {
            if (atLastChapter && currentState.isAutoTurnRunning) {
                currentState.onAutoTurnStop?.invoke()
            }
            currentState.onNextChapter()
        }
    }

    val controller = remember(sessionKey) {
        WebEngineController().apply {
            seedSettingsSnapshot(
                settings = settings,
                bgHex = bgHex,
                fgHex = fgHex,
                isDark = readingColors.isDark,
                resolvedLayout = resolvedLayout,
                virtualOrigin = READER_VIRTUAL_ORIGIN,
            )
            bindHost(
                object : WebHostBridge {
                    override val state: ReaderCanvasState get() = latestStateRef.value
                    override val virtualOrigin: String get() = READER_VIRTUAL_ORIGIN
                    override fun resolveCustomCss(): String =
                        ReaderResourceStorage.readCustomCss(latestContextRef.value)

                    override fun onHaptic(type: String) {
                        val currentSettings = latestStateRef.value.settings
                        if (type == "turn") {
                            if (currentSettings.hapticFeedback) {
                                latestHapticsRef.value.tick()
                            }
                        } else if (currentSettings.boundaryHapticFeedback) {
                            latestHapticsRef.value.longPress()
                        }
                    }

                    override fun onPageTurnRequest(forward: Boolean, tapFractionX: Float, tapFractionY: Float) {
                        pageTurnController.requestProgrammaticTurn(
                            forward = forward,
                            tapFractionY = tapFractionY,
                        )
                    }

                    override fun onPageVisualSettled(chapterIndex: Int, currentPage: Int, totalPages: Int) {
                        if (latestStateRef.value.settings.pageMode == PageMode.Paged) {
                            pagedMotionBoostEpoch += 1L
                        }
                        pageTurnController.onPageVisualSettled(chapterIndex, currentPage, totalPages)
                    }

                    override fun onNavigationAckSettled(chapterIndex: Int, success: Boolean) {
                        pageTurnController.onChapterNavigationAck(chapterIndex, success)
                    }

                    override fun onNextChapterRequest() = handleNextChapterRequest()
                }
            )
        }
    }

    val isSelectionActive by controller.selectionActive.collectAsState()
    val isAnySurfaceObstructed = !isStartupSplashCleared ||
        showControls ||
        isCover ||
        isPullOverlayActive ||
        isSelectionActive ||
        (obstructionTracker?.isObstructed == true)
    var isWindowSurfaceSettled by remember { mutableStateOf(!isAnySurfaceObstructed) }
    LaunchedEffect(isAnySurfaceObstructed) {
        if (isAnySurfaceObstructed) {
            isWindowSurfaceSettled = false
        } else if (!isWindowSurfaceSettled) {
            // 窗口内浮层在当帧撤除组合，等待 2 帧 VSync 确保 HWUI RenderThread 与 Window Surface 完成净空提交。
            withFrameNanos { }
            withFrameNanos { }
            isWindowSurfaceSettled = true
        }
    }
    val isWindowClearForSnapshot = !isAnySurfaceObstructed && isWindowSurfaceSettled
    val latestWindowClearRef = rememberUpdatedState(isWindowClearForSnapshot)

    pageTurnController = remember(sessionKey, controller) {
        NativePageTurnController(
            scope = coroutineScope,
            host = object : NativePageTurnHost {
                override val currentAnimation get() = latestStateRef.value.settings.pageTurnAnimation
                override val isPagedMode get() = latestStateRef.value.settings.pageMode == PageMode.Paged
                override val isRtlProgression get() = latestResolvedLayout.isRtl
                override val isCaptureAllowed: Boolean
                    get() = latestWindowClearRef.value &&
                        latestObstructionTrackerRef.value?.isObstructed != true &&
                        !dampedPullController.isVisible &&
                        !dampedPullController.isOverlayRendered &&
                        !controller.isSelectionActive &&
                        controller.currentPhase is WebEnginePhase.Ready &&
                        controller.paintedBookUuid.value == latestStateRef.value.uiState.book?.bookUuid
                override val isAtFirstPageInChapter: Boolean
                    get() = activeWebViewHolder.value?.webView?.isAtFirstPageInChapter ?: true
                override val isAtLastPageInChapter: Boolean
                    get() = activeWebViewHolder.value?.webView?.isAtLastPageInChapter ?: true
                override val density: Float get() = latestDensityRef.value
                override val overlayWidthPx: Float
                    get() = overlayWidthState.floatValue.takeIf { it > 1f }
                        ?: activeHostLayoutHolder.value?.width?.toFloat()?.takeIf { it > 1f }
                        ?: activeWebViewHolder.value?.webView?.width?.toFloat()
                        ?: 0f
                override val webView: ReaderWebView? get() = activeWebViewHolder.value?.webView
                override val captureView: android.view.View?
                    get() = activeHostLayoutHolder.value ?: activeWebViewHolder.value?.webView

                override fun canNativeChapterTurn(forward: Boolean): Boolean {
                    val ui = latestStateRef.value.uiState
                    if (ui.contentState !is BookContentState.Ready) return false
                    val list = ui.chapters
                    if (list.isEmpty()) return false
                    val minContentIdx = ReaderSeekMath.resolveMinChapterIndex(list)
                    val targetIdx = if (forward) ui.currentChapterIndex + 1 else ui.currentChapterIndex - 1
                    val target = list.getOrNull(targetIdx) ?: return false
                    return targetIdx >= minContentIdx && !target.isCover
                }

                override fun turnWebPage(forward: Boolean, instant: Boolean, silent: Boolean) {
                    controller.turnPage(forward = forward, instant = instant, silent = silent)
                }

                override fun onChapterBoundaryTurn(forward: Boolean): Boolean {
                    val currentState = latestStateRef.value
                    val ui = currentState.uiState
                    val canCross = ui.contentState is BookContentState.Ready && if (forward) {
                        ui.chapters.isNotEmpty() && ui.currentChapterIndex < ui.chapters.lastIndex
                    } else {
                        ui.currentChapterIndex > 0
                    }
                    if (forward) {
                        handleNextChapterRequest()
                    } else if (canCross) {
                        currentState.onPrevChapter()
                    }
                    return canCross
                }

                override fun onRevertChapterTurn(chapterIndex: Int, toEnd: Boolean): Boolean {
                    val currentState = latestStateRef.value
                    val ui = currentState.uiState
                    val revert = currentState.onRevertChapterTurn ?: return false
                    if (ui.contentState !is BookContentState.Ready || chapterIndex !in ui.chapters.indices) return false
                    revert(chapterIndex, toEnd)
                    return true
                }

                override fun performTurnHaptic() {
                    if (latestStateRef.value.settings.hapticFeedback) {
                        latestHapticsRef.value.tick()
                    }
                }
            }
        )
    }

    DisposableEffect(pageTurnController) {
        onDispose { pageTurnController.dispose() }
    }

    DisposableEffect(lifecycleOwner, activeWebViewHolder) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    isLifecycleStarted = true
                    if (pendingRecreateOnStart) {
                        pendingRecreateOnStart = false
                        webViewRecreateEpoch++
                    } else {
                        activeWebViewHolder.value
                            ?.takeUnless { it.isDestroyed }
                            ?.webView
                            ?.let(ReaderEngineWarmup::wakeWebViewForActiveUse)
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    isLifecycleStarted = false
                    pageTurnController.trimIdleSnapshots(clearCurrent = true)
                    activeWebViewHolder.value
                        ?.takeUnless { it.isDestroyed }
                        ?.webView
                        ?.let(ReaderEngineWarmup::suspendWebViewForBackground)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val engineHandle = remember(controller, pageTurnController) {
        object : ReaderEngineHandle by controller {
            override fun seekInChapter(progress: Float, page: Int, mode: ChapterSeekMode) {
                if (mode == ChapterSeekMode.COMMIT) {
                    pageTurnController.clearSnapshots()
                }
                controller.seekInChapter(progress, page, mode)
            }

            override fun requestPageTurn(forward: Boolean) {
                pageTurnController.requestProgrammaticTurn(forward = forward)
            }
        }
    }

    LaunchedEffect(engineHandle) {
        latestStateRef.value.onBindController?.invoke(engineHandle)
    }

    val onlineChapterLoader = remember(context) {
        AppDataRegistry.onlineChapterAssetLoader(context)
    }
    val assetProvider = remember(sessionKey, book.fileUri) {
        BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { latestStateRef.value.uiState.chapters },
            chineseConversionProvider = { latestStateRef.value.settings.chineseConversion },
            onlineChapterLoader = onlineChapterLoader,
            isEphemeralOnline = state.uiState.isEphemeralOnline,
        )
    }
    val latestAssetProviderRef = rememberUpdatedState(assetProvider)
    LaunchedEffect(assetProvider, book.id, state.uiState.isEphemeralOnline) {
        if (!state.uiState.isEphemeralOnline && book.id > 0L) {
            assetProvider.promoteToPersistedBook(book.id)
        }
    }
    DisposableEffect(assetProvider) {
        onDispose { assetProvider.close() }
    }

    DisposableEffect(controller, pageTurnController, activeWebViewHolder) {
        val trimHandler: (Int) -> Unit = {
            controller.trimMemory()
            pageTurnController.trimIdleSnapshots(clearCurrent = true)
            latestAssetProviderRef.value.trimMemory()
            if (ReaderEngineWarmup.currentMemoryConfig().aggressiveTrim) {
                activeWebViewHolder.value
                    ?.takeUnless { it.isDestroyed }
                    ?.webView
                    ?.let(ReaderEngineWarmup::clearWebViewRamCache)
            }
        }
        ReaderEngineWarmup.registerActiveTrimHandler(trimHandler)
        onDispose { ReaderEngineWarmup.unregisterActiveTrimHandler(trimHandler) }
    }

    SideEffect {
        controller.dispatchSettings(
            settings = settings,
            bgHex = bgHex,
            fgHex = fgHex,
            isDark = readingColors.isDark,
            resolvedLayout = resolvedLayout,
            virtualOrigin = READER_VIRTUAL_ORIGIN,
            accentHex = accentHex,
        )
    }

    var lastDispatchedSeekId by remember(controller) { mutableLongStateOf(0L) }
    val enginePhase by controller.phase.collectAsState()
    val paintedBookUuid by controller.paintedBookUuid.collectAsState()
    val visualStyleSignature by controller.visualStyleSignature.collectAsState()
    val isBookPainted = paintedBookUuid == book.bookUuid
    val isOnlineStreamingBook = !book.hasLocalSource && book.isOnlineStreamable
    val latestOnEngineReady by rememberUpdatedState(onEngineReady)
    LaunchedEffect(isBookPainted) {
        if (isBookPainted) latestOnEngineReady()
    }
    val requestWebViewRecreate: (alreadyDestroyed: Boolean) -> Unit = { alreadyDestroyed ->
        renderProcessCrashed = true
        if (alreadyDestroyed) {
            activeWebViewHolder.value?.isDestroyed = true
        }
        controller.deactivateBridge()
        controller.recoverFromFailure(forceReload = true)
        if (isLifecycleStarted || lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            pendingRecreateOnStart = false
            webViewRecreateEpoch++
        } else {
            pendingRecreateOnStart = true
        }
    }

    LaunchedEffect(
        webViewRecreateEpoch,
        book.bookUuid,
        isBookPainted,
        isCover,
        isOnlineStreamingBook,
        isLifecycleStarted,
        pendingRecreateOnStart,
    ) {
        val needsLocalPaintWatchdog = isLifecycleStarted &&
            !isBookPainted &&
            !isCover &&
            !isOnlineStreamingBook &&
            !pendingRecreateOnStart &&
            paintTimeoutRetryCount < MAX_LOCAL_PAINT_TIMEOUT_RETRIES
        if (!needsLocalPaintWatchdog) return@LaunchedEffect
        delay(LOCAL_INITIAL_PAINT_TIMEOUT_MS)
        if (isLifecycleStarted && !renderProcessCrashed && controller.paintedBookUuid.value != book.bookUuid) {
            AppLog.w(
                "ReaderWebCanvas",
                "Local book initial paint timed out after ${LOCAL_INITIAL_PAINT_TIMEOUT_MS}ms; recreating WebView",
            )
            paintTimeoutRetryCount++
            requestWebViewRecreate(false)
        }
    }

    val canPullPrevBook = settings.pullToSwitchBook && state.prevBook != null
    val canPullNextBook = settings.pullToSwitchBook && state.nextBook != null

    val searchHighlight = state.searchHighlight
    val activeSearchMatch = searchHighlight.activeMatch
    LaunchedEffect(controller, searchHighlight) {
        val shouldLocateInCurrentChapter = activeSearchMatch != null &&
            searchHighlight.locateRequestEpoch > 0L &&
            activeSearchMatch.chapterIndex == state.uiState.currentChapterIndex
        controller.setSearchHighlights(
            query = searchHighlight.query,
            activeChapterIndex = activeSearchMatch?.chapterIndex ?: -1,
            activeBlockIndex = activeSearchMatch?.blockIndex ?: -1,
            activeOccurrenceInBlock = activeSearchMatch?.occurrenceIndexInBlock ?: 0,
            activeOccurrenceInChapter = activeSearchMatch?.occurrenceIndexInChapter ?: -1,
            matchCase = searchHighlight.matchCase,
            wholeWord = searchHighlight.wholeWord,
            locateActive = shouldLocateInCurrentChapter,
            locateRequestEpoch = searchHighlight.locateRequestEpoch,
        )
    }

    val ttsHighlight = state.ttsHighlight
    val ttsAutoFollow = state.ttsAutoFollow
    var hasDispatchedTtsHighlight by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(controller, ttsHighlight, ttsAutoFollow, isLifecycleStarted) {
        if (!isLifecycleStarted) return@LaunchedEffect
        if (ttsHighlight != null) {
            hasDispatchedTtsHighlight = true
            controller.setTtsHighlight(
                chapterIndex = ttsHighlight.chapterIndex,
                blockIndex = ttsHighlight.blockIndex,
                startOffset = ttsHighlight.startOffset,
                endOffset = ttsHighlight.endOffset,
                autoScroll = ttsAutoFollow,
            )
        } else if (hasDispatchedTtsHighlight) {
            hasDispatchedTtsHighlight = false
            controller.setTtsHighlight(-1, -1, 0, 0, false)
        }
    }

    val chapterFootnotePatches = state.chapterFootnotePatches
    val activeChapterIdx = chapter.index
    LaunchedEffect(controller, activeChapterIdx, chapterFootnotePatches, isCover) {
        if (isCover || activeChapterIdx < 0) return@LaunchedEffect
        controller.setChapterFootnotes(activeChapterIdx, chapterFootnotePatches)
    }

    val snapshotStyleSignature = remember(
        visualStyleSignature,
        settings.eyeCareWarmth,
        contentLeftIntPx,
        contentTopIntPx,
        contentRightIntPx,
        contentBottomIntPx,
        settings.showSystemStatusBar,
        settings.statusBarDimmed,
        settings.statusBarFontSizeSp,
        settings.statusBarFollowBookFont,
        settings.headerLeftComponents,
        settings.headerCenterComponents,
        settings.headerRightComponents,
        settings.footerLeftComponents,
        settings.footerCenterComponents,
        settings.footerRightComponents,
    ) {
        var hash = visualStyleSignature
        hash = 31 * hash + settings.eyeCareWarmth.toBits()
        hash = 31 * hash + contentLeftIntPx
        hash = 31 * hash + contentTopIntPx
        hash = 31 * hash + contentRightIntPx
        hash = 31 * hash + contentBottomIntPx
        hash = 31 * hash + settings.showSystemStatusBar.hashCode()
        hash = 31 * hash + settings.statusBarDimmed.hashCode()
        hash = 31 * hash + settings.statusBarFontSizeSp.toBits()
        hash = 31 * hash + settings.statusBarFollowBookFont.hashCode()
        hash = 31 * hash + settings.headerLeftComponents.hashCode()
        hash = 31 * hash + settings.headerCenterComponents.hashCode()
        hash = 31 * hash + settings.headerRightComponents.hashCode()
        hash = 31 * hash + settings.footerLeftComponents.hashCode()
        hash = 31 * hash + settings.footerCenterComponents.hashCode()
        hash = 31 * hash + settings.footerRightComponents.hashCode()
        hash
    }
    LaunchedEffect(pageTurnController, snapshotStyleSignature) {
        pageTurnController.updateStyleSignature(snapshotStyleSignature)
    }

    val isNativePagedActive = settings.pageMode == PageMode.Paged &&
        settings.pageTurnAnimation != PageTurnAnimation.None
    LaunchedEffect(pageTurnController, isNativePagedActive, isWindowClearForSnapshot, isBookPainted) {
        if (!isNativePagedActive) {
            pageTurnController.cancelAndClear()
            pageTurnController.clearSnapshots()
        } else if (!isWindowClearForSnapshot) {
            pageTurnController.cancelAndClear()
        }
        pageTurnController.onChromeOrCoverChanged(isNativePagedActive && isWindowClearForSnapshot && isBookPainted)
    }

    LaunchedEffect(isSideEdgeDragging) {
        if (isSideEdgeDragging) {
            activeWebViewHolder.value?.webView?.cancelActiveEdgeCompetingGesture()
            pageTurnController.cancelAndClear()
        }
    }

    LaunchedEffect(seekRequestId) {
        if (seekRequestId > 0L && seekRequestId != lastDispatchedSeekId) {
            if (!pageTurnController.consumeSelfInitiatedChapterSeek()) {
                pageTurnController.cancelAndClear()
                pageTurnController.clearSnapshots()
            }
            lastDispatchedSeekId = seekRequestId
            val seekingPhase = navigationPhase as? ReaderNavigationPhase.Seeking
            if (seekingPhase?.isResync == true) {
                controller.recoverFromFailure(seekingPhase.confirmedChapterIndex)
            }
            val conservativePreload = !book.hasLocalSource && book.isOnlineStreamable
            val chapterTocAnchors = state.uiState.tocTree.collectChapterAnchors(chapter.index)
            controller.performSeek(
                bookUuid = book.bookUuid,
                chapter = chapter,
                chapters = chapters,
                seekRequestId = seekRequestId,
                initialProgress = initialChapterProgress,
                initialCharOffset = initialCharOffset,
                targetImagePath = targetImagePath,
                targetAnchor = targetAnchor,
                tocAnchors = chapterTocAnchors,
                conservativePreload = conservativePreload,
                bookLanguage = book.language,
            )
        }
    }

    LaunchedEffect(book.bookUuid, book.language) {
        controller.syncBookLanguage(
            bookUuid = book.bookUuid,
            chapters = chapters,
            bookLanguage = book.language,
            conservativePreload = !book.hasLocalSource && book.isOnlineStreamable,
        )
    }

    LaunchedEffect(assetProvider, warmupChapter.index, isBookPainted) {
        if (isBookPainted) {
            // 跨章后错峰 350ms 启动后台窗口解压，避开翻页动效黄金帧窗口与 CPU/IO 争抢。
            if (lastDispatchedSeekId > 0L) {
                delay(POST_CHAPTER_PRELOAD_DELAY_MS)
            }
            assetProvider.preloadWindowAsync(scope = this, centerChapterIndex = warmupChapter.index)
        }
    }

    LaunchedEffect(assetProvider) {
        assetProvider.harvestBookIllustrationsAsync(
            scope = this,
            initialCenterChapterIndex = warmupChapter.index,
            onHarvestComplete = { latestStateRef.value.onChaptersHarvested?.invoke(it) },
        )
    }

    LaunchedEffect(postDragResumeEpoch) {
        if (postDragResumeEpoch == 0L) return@LaunchedEffect
        isPostDragResumeDelay = true
        delay(POST_DRAG_AUTO_SCROLL_RESUME_MS)
        isPostDragResumeDelay = false
    }

    LaunchedEffect(pagedMotionBoostEpoch) {
        if (pagedMotionBoostEpoch == 0L) return@LaunchedEffect
        isPagedMotionBoostActive = true
        delay(PAGED_HIGH_REFRESH_HOLD_MS)
        isPagedMotionBoostActive = false
    }

    ReaderVolumeKeyEffect(
        enabled = settings.volumeKeyTurn && !showControls && !isCover,
        reverse = settings.reverseVolumeKeys,
        autoTurnSpeedAdjustActive = state.isAutoTurnRunning &&
            settings.autoTurnVolumeKeySpeed &&
            !showControls &&
            !isCover,
        onAdjustAutoTurnSpeed = state.onAdjustAutoTurnSpeed,
        onTurnPage = { forward -> pageTurnController.requestProgrammaticTurn(forward = forward) },
    )

    val autoTurnSuspended = showControls ||
        isCover ||
        state.isTtsPlaying ||
        enginePhase !is WebEnginePhase.Ready ||
        isSelectionActive
    val isHoldPaused = settings.autoTurnHoldToPause && isCanvasTouchHeld
    val isTimedAutoTurnActive = state.isAutoTurnRunning && !settings.usesContinuousAutoScroll
    val shouldRunContinuousAutoScroll = state.isAutoTurnRunning &&
        settings.usesContinuousAutoScroll &&
        !autoTurnSuspended &&
        !isHoldPaused &&
        !isPostDragResumeDelay

    ReaderAutoTurnEffect(
        enabled = isTimedAutoTurnActive,
        intervalSeconds = settings.autoTurnIntervalSeconds,
        suspended = autoTurnSuspended,
        holdPaused = isHoldPaused,
        resetKey = Triple(state.uiState.currentChapterIndex, state.uiState.currentPage, settings.pageMode),
        showProgress = settings.autoTurnShowProgress,
        onProgressFraction = { autoTurnProgressFraction.floatValue = it },
        onTurnPage = {
            val currentState = latestStateRef.value
            val ui = currentState.uiState
            val atLastChapter = ui.chapters.isNotEmpty() && ui.currentChapterIndex >= ui.chapters.lastIndex
            val atLastPage = activeWebViewHolder.value?.webView?.isAtLastPageInChapter == true ||
                (ui.totalPages > 0 && ui.currentPage >= ui.totalPages)
            if (atLastPage && (atLastChapter || currentState.autoTurnStopMode == AutoTurnStopMode.EndOfChapter)) {
                currentState.onAutoTurnStop?.invoke()
            } else {
                pageTurnController.requestProgrammaticTurn(forward = true)
            }
        },
    )

    val resolvedAutoScrollPxPerSec = settings.resolvedAutoScrollSpeedPxPerSec
    LaunchedEffect(
        controller,
        shouldRunContinuousAutoScroll,
        resolvedAutoScrollPxPerSec,
        enginePhase,
    ) {
        if (enginePhase is WebEnginePhase.Ready) {
            controller.setAutoScroll(
                active = shouldRunContinuousAutoScroll,
                speedPxPerSec = resolvedAutoScrollPxPerSec,
            )
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller.setAutoScroll(active = false, speedPxPerSec = 0f)
        }
    }

    var acquiredFromPool by remember(webViewRecreateEpoch, controller) { mutableStateOf(false) }
    val developerSettings by remember(context) {
        AppDataRegistry.developerSettingsStore(context).settingsState
    }.collectAsState()
    val isScrollMode = settings.pageMode == PageMode.Scroll
    val isPageTurnAnimating = pageTurnController.activeTransition != null
    val readerFrameRateMode = when {
        isScrollMode -> ReaderFrameRateMode.Default
        isCanvasTouchHeld || isPageTurnAnimating || isPagedMotionBoostActive || isPullOverlayActive || showControls || isCover ->
            ReaderFrameRateMode.High
        else -> ReaderFrameRateMode.Low
    }
    ReaderFrameRateEffect(mode = readerFrameRateMode)

    LaunchedEffect(outerBoundsInRoot, contentLeftIntPx, contentTopIntPx, contentRightIntPx, contentBottomIntPx) {
        if (outerBoundsInRoot == Rect.Zero) return@LaunchedEffect
        val webLeft = (outerBoundsInRoot.left + contentLeftIntPx).coerceAtMost(outerBoundsInRoot.right)
        val webTop = (outerBoundsInRoot.top + contentTopIntPx).coerceAtMost(outerBoundsInRoot.bottom)
        val webRight = (outerBoundsInRoot.right - contentRightIntPx).coerceAtLeast(webLeft)
        val webBottom = (outerBoundsInRoot.bottom - contentBottomIntPx).coerceAtLeast(webTop)
        latestStateRef.value.onCanvasBoundsChanged?.invoke(
            Rect(
                left = webLeft,
                top = webTop,
                right = webRight,
                bottom = webBottom,
            )
        )
    }

    val activeTransition = pageTurnController.activeTransition
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                overlayWidthState.floatValue = coordinates.size.width.toFloat()
                outerBoundsInRoot = coordinates.boundsInRoot()
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val transition = activeTransition
                    if (transition != null && transition.animation == PageTurnAnimation.Slide && size.width > 1f) {
                        val effectiveProgress = if (transition.isWebUnderlayReady) transition.progress else 0f
                        val visualReveal = PageTurnMath.toVisualRevealFraction(
                            progress = effectiveProgress,
                            layerMode = transition.layerMode,
                        )
                        val fromRightEdge = PageTurnMath.isRightEdgeMotion(
                            forward = transition.forward,
                            isRtl = transition.isRtl,
                            layerMode = transition.layerMode,
                        )
                        translationX = PageTurnMath.computeSlideUnderlayOffsetPx(
                            visualRevealFraction = visualReveal,
                            viewportWidth = size.width,
                            fromRightEdge = fromRightEdge,
                        )
                    } else {
                        translationX = 0f
                    }
                }
                .background(readingColors.background),
        ) {
            key(webViewRecreateEpoch, controller) {
                AndroidView(
                    factory = { ctx ->
                        val hostLayout = ReaderWebHostLayout(ctx)
                        activeHostLayoutHolder.value = hostLayout
                    val activeBridgeHandler = controller.prepareActiveBridgeHandler()
                    val acquired = ReaderEngineWarmup.acquireWebView(ctx, activeBridgeHandler)
                    activeWebViewHolder.value = acquired
                    acquiredFromPool = acquired.acquiredFromPool
                    acquired.webView.apply {
                        isChromeBlockingInput = latestStateRef.value.showControls
                        onNativePageTurnDown = pageTurnController::onTouchDown
                        onNativePageTurnDragStart = pageTurnController::beginDrag
                        onNativePageTurnDragMove = pageTurnController::updateDrag
                        onNativePageTurnDragEnd = pageTurnController::endDrag
                        onMouseWheelTurnPage = { rawForward ->
                            val currentState = latestStateRef.value
                            val canTurn = currentState.settings.mouseWheelTurn && !currentState.showControls
                            val isContentActive = !currentState.uiState.isCurrentChapterCover && !controller.isSelectionActive
                            if (canTurn && isContentActive) {
                                val forward = if (currentState.settings.reverseMouseWheel) !rawForward else rawForward
                                pageTurnController.requestProgrammaticTurn(forward = forward)
                            }
                        }
                        onSelectionAction = { latestStateRef.value.onSelectionAction?.invoke(it) }
                        onTouchActiveChanged = { active, didDrag ->
                            isCanvasTouchHeld = active
                            if (active) {
                                isPostDragResumeDelay = false
                            } else if (didDrag && latestStateRef.value.isAutoTurnRunning &&
                                latestStateRef.value.settings.usesContinuousAutoScroll
                            ) {
                                postDragResumeEpoch += 1L
                            }
                        }
                        onOverscrollPullDelta = { rawDeltaPx, dir, thresholdPx ->
                            val currentState = latestStateRef.value
                            val bookTarget = resolveOverscrollBookTarget(
                                state = currentState,
                                isNext = dir.isNextChapter(latestResolvedLayout.isRtl),
                            )
                            val step = dampedPullController.onPullDelta(
                                rawDeltaPx = rawDeltaPx,
                                pullDirection = dir,
                                thresholdPx = thresholdPx,
                                onBoundaryHaptic = {
                                    if (currentState.settings.boundaryHapticFeedback) {
                                        latestHapticsRef.value.threshold()
                                    }
                                },
                                bookTarget = bookTarget,
                            )
                            if (!step.isActive) notifyOverscrollExited()
                            step.deltaDampedOffsetPx
                        }
                        onOverscrollRelease = {
                            dampedPullController.onRelease(
                                isRtl = latestResolvedLayout.isRtl,
                                onTurnHaptic = {
                                    if (latestStateRef.value.settings.hapticFeedback) {
                                        latestHapticsRef.value.tick()
                                    }
                                },
                                onPrevChapter = latestStateRef.value.onPrevChapter,
                                onNextChapter = latestStateRef.value.onNextChapter,
                                onPrevBook = latestStateRef.value.onPrevBook,
                                onNextBook = latestStateRef.value.onNextBook,
                            )
                        }
                        onOverscrollReset = { dampedPullController.reset() }

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                val msg = consoleMessage?.message()
                                val line = consoleMessage?.lineNumber()
                                val src = consoleMessage?.sourceId()
                                val text = "$msg -- line $line [$src]"
                                when (consoleMessage?.messageLevel()) {
                                    ConsoleMessage.MessageLevel.ERROR -> AppLog.e("ReaderConsole", text)
                                    ConsoleMessage.MessageLevel.WARNING -> AppLog.w("ReaderConsole", text)
                                    else -> AppLog.d("ReaderConsole", text)
                                }
                                return true
                            }
                        }

                        webViewClient = BookWebViewClient(
                            bookVirtualBase = bookVirtualBase,
                            chaptersProvider = { latestStateRef.value.uiState.chapters },
                            assetProviderProvider = { latestAssetProviderRef.value },
                            onSelectChapter = { latestStateRef.value.onSelectChapter?.invoke(it) },
                            onSelectChapterWithAnchor = { index, anchor ->
                                val handler = latestStateRef.value.onSelectChapterWithAnchor
                                if (handler != null) {
                                    handler.invoke(index, anchor)
                                } else {
                                    latestStateRef.value.onSelectChapter?.invoke(index)
                                }
                            },
                            onPageFinished = { view, url ->
                                if (activeWebViewHolder.value?.webView !== this@apply) return@BookWebViewClient
                                if (url != null && url.startsWith(READER_VIRTUAL_ORIGIN, ignoreCase = true)) {
                                    (view as? ReaderWebView)?.syncTouchSlopToWeb()
                                }
                                controller.onPageFinished(url, READER_VIRTUAL_ORIGIN)
                            },
                            onMainFrameError = { url ->
                                if (activeWebViewHolder.value?.webView !== this@apply) return@BookWebViewClient
                                controller.onMainFrameError(url)
                            },
                            onRenderProcessCrashed = { crashedView, _ ->
                                val active = activeWebViewHolder.value
                                if (active == null || active.webView !== crashedView || active.isDestroyed) {
                                    return@BookWebViewClient
                                }
                                requestWebViewRecreate(true)
                            },
                        )

                        controller.attachWebView(
                            view = this,
                            bridgeRouter = acquired.bridgeRouter,
                            isPageFinished = acquired.isPageFinished,
                            isInitReady = acquired.isInitReady,
                            isShellLoading = acquired.isShellLoading,
                            warmedStyleSnapshot = acquired.warmedStyleSnapshot,
                        )
                        if (acquired.isPageFinished && acquired.isInitReady) {
                            syncTouchSlopToWeb()
                        }
                        // 首帧同步直推首章指令，省去等下一帧 LaunchedEffect 的 1~2 帧延迟。
                        dispatchInitialChapter(
                            controller = controller,
                            state = latestStateRef.value,
                            onExplicitSeekDispatched = { lastDispatchedSeekId = it },
                        )
                    }
                    hostLayout.attachWebView(
                        view = acquired.webView,
                        leftMarginPx = contentLeftIntPx,
                        topMarginPx = contentTopIntPx,
                        rightMarginPx = contentRightIntPx,
                        bottomMarginPx = contentBottomIntPx,
                    )
                    hostLayout
                },
                update = { hostLayout ->
                    activeHostLayoutHolder.value = hostLayout
                    hostLayout.setMargins(
                        leftMarginPx = contentLeftIntPx,
                        topMarginPx = contentTopIntPx,
                        rightMarginPx = contentRightIntPx,
                        bottomMarginPx = contentBottomIntPx,
                    )
                    val webView = hostLayout.webView ?: return@AndroidView
                    webView.isScrollMode = isScrollMode
                    webView.isVerticalWriting = resolvedLayout.isVertical
                    webView.isRtlProgression = resolvedLayout.isRtl
                    webView.useNativePageTurn = !isScrollMode &&
                        settings.pageTurnAnimation.usesNativeSnapshot
                    val isDampedChapterPull = isScrollMode || settings.chapterTurnMode == ChapterTurnMode.DampedPull
                    val minContentIdx = ReaderSeekMath.resolveMinChapterIndex(chapters)
                    val prevChapterTarget = chapters.getOrNull(warmupChapter.index - 1)
                    val nextChapterTarget = chapters.getOrNull(warmupChapter.index + 1)
                    val allowNativeSeamlessChapter = !isScrollMode &&
                        !isDampedChapterPull &&
                        settings.pageTurnAnimation != PageTurnAnimation.None
                    webView.canNativeCrossChapterPrev = allowNativeSeamlessChapter &&
                        prevChapterTarget != null &&
                        (warmupChapter.index - 1) >= minContentIdx &&
                        !prevChapterTarget.isCover
                    webView.canNativeCrossChapterNext = allowNativeSeamlessChapter &&
                        nextChapterTarget != null &&
                        !nextChapterTarget.isCover
                    webView.mouseWheelTurnEnabled = settings.mouseWheelTurn
                    webView.isChromeBlockingInput = showControls
                    webView.pullThresholdDp = settings.dampedPullSensitivity.thresholdDp
                    val hasPrevChapter = warmupChapter.index > 0
                    val hasNextChapter = chapters.isEmpty() || warmupChapter.index < chapters.size - 1
                    webView.canPullPrev = (isDampedChapterPull && hasPrevChapter) || (!hasPrevChapter && canPullPrevBook)
                    webView.canPullNext = (isDampedChapterPull && hasNextChapter) || (!hasNextChapter && canPullNextBook)
                },
                onRelease = { hostLayout ->
                    if (activeHostLayoutHolder.value === hostLayout) {
                        activeHostLayoutHolder.value = null
                    }
                    val webView = hostLayout.detachWebView()
                    pageTurnController.cancelAndClear()
                    val shellReadyNow = controller.isReady
                    val paintedBeforeRelease = controller.paintedBookUuid.value != null
                    val wasCoverOnlySession = latestStateRef.value.uiState.isCurrentChapterCover
                    val healthyForPool = shellReadyNow && (paintedBeforeRelease || wasCoverOnlySession)
                    val appliedStyleSnapshot = controller.exportAppliedStyleSnapshot()
                    controller.detachWebView()
                    val acquired = activeWebViewHolder.value
                    if (acquired != null && (webView == null || acquired.webView === webView)) {
                        activeWebViewHolder.value = null
                        ReaderEngineWarmup.releaseWebView(
                            acquired = acquired,
                            crashed = renderProcessCrashed || acquired.isDestroyed || !healthyForPool,
                            shellReadyNow = shellReadyNow,
                            appliedStyleSnapshot = appliedStyleSnapshot,
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            }
            pageDecorOverlay?.invoke(this)
        }

        NativePageTurnOverlay(
            transition = activeTransition,
            paperColor = effectivePaperColor,
            isDark = readingColors.isDark,
            modifier = Modifier.fillMaxSize(),
            contentLeftPx = 0f,
            contentRightPx = 0f,
        )

        if (isTimedAutoTurnActive && settings.autoTurnShowProgress && !autoTurnSuspended) {
            val progressTrackColor = readingColors.onBackground.copy(alpha = 0.08f)
            val progressFillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            Spacer(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(AUTO_TURN_PROGRESS_BAR_HEIGHT)
                    .drawBehind {
                        drawRect(color = progressTrackColor)
                        val fraction = autoTurnProgressFraction.floatValue.coerceIn(0f, 1f)
                        if (fraction > 0f) {
                            drawRect(
                                color = progressFillColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width * fraction, size.height),
                            )
                        }
                    }
            )
        }

        // 就绪即刻撤幕零延迟直出，不再叠放 120ms 淡出幕布遮挡已绘制正文。
        if (!isBookPainted && !isCover) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(readingColors.background)
            )
        }

        if (developerSettings.readerDebugHudEnabled) {
            ReaderDebugHudOverlay(
                enginePhase = enginePhase,
                chapterIndex = state.uiState.currentChapterIndex,
                totalChapters = chapters.size,
                charOffset = state.uiState.currentCharOffset,
                chapterProgress = state.uiState.currentChapterProgress,
                pageMode = settings.pageMode,
                isVertical = resolvedLayout.isVertical,
                isRtl = resolvedLayout.isRtl,
                acquiredFromPool = acquiredFromPool,
                memoryPolicy = developerSettings.readerMemoryPolicy,
                memoryConfig = developerSettings.effectiveMemoryConfig,
                renderCrashCount = ReaderEngineWarmup.diagnosticSnapshot().renderProcessCrashCount,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

private fun dispatchInitialChapter(
    controller: WebEngineController,
    state: ReaderCanvasState,
    onExplicitSeekDispatched: (Long) -> Unit,
) {
    val currentBook = state.uiState.book ?: return
    val currentChapters = state.uiState.chapters
    if (currentChapters.isEmpty()) return

    val currentSeekId = state.uiState.seekRequestId
    val isExplicitSeek = currentSeekId > 0L
    val isWarmupOnCover = state.uiState.isCurrentChapterCover && !isExplicitSeek
    val activeIdx = (state.uiState.navigationPhase as? ReaderNavigationPhase.Seeking)?.targetChapterIndex
        ?: state.uiState.currentChapterIndex
    val resolvedChapter = if (isWarmupOnCover) {
        currentChapters.getOrNull(ReaderSeekMath.resolveMinChapterIndex(currentChapters))
            ?: currentChapters.getOrNull(activeIdx)
    } else {
        currentChapters.getOrNull(activeIdx) ?: currentChapters.getOrNull(state.uiState.currentChapterIndex)
    } ?: return

    val (latestOffset, latestProgress) = if (isWarmupOnCover) {
        0 to 0f
    } else {
        state.onResolveCurrentProgress?.invoke()
            ?: (state.uiState.currentCharOffset to state.uiState.currentChapterProgress)
    }
    val seekingPhase = state.uiState.navigationPhase as? ReaderNavigationPhase.Seeking
    if (seekingPhase?.isResync == true) {
        controller.recoverFromFailure(seekingPhase.confirmedChapterIndex)
    }
    if (isExplicitSeek) onExplicitSeekDispatched(currentSeekId)
    val chapterTocAnchors = state.uiState.tocTree.collectChapterAnchors(resolvedChapter.index)
    controller.onChapterChanged(
        bookUuid = currentBook.bookUuid,
        chapter = resolvedChapter,
        chapters = currentChapters,
        seekRequestId = currentSeekId,
        initialProgress = if (isExplicitSeek) state.uiState.initialChapterProgress else latestProgress,
        initialCharOffset = if (isExplicitSeek) state.uiState.initialCharOffset else latestOffset,
        targetImagePath = if (isWarmupOnCover) null else state.uiState.targetImagePath,
        targetAnchor = if (isWarmupOnCover) null else state.uiState.targetAnchor,
        tocAnchors = chapterTocAnchors,
        conservativePreload = !currentBook.hasLocalSource && currentBook.isOnlineStreamable,
        bookLanguage = currentBook.language,
    )
}

private fun resolveOverscrollBookTarget(
    state: ReaderCanvasState,
    isNext: Boolean,
): DampedPullBookTarget? {
    if (!state.settings.pullToSwitchBook) return null
    val currentChapterIndex = state.uiState.currentChapterIndex
    val totalChapters = state.uiState.chapters.size
    return when {
        !isNext && currentChapterIndex == 0 -> state.prevBook?.toDampedPullTarget(isNext = false)
        isNext && totalChapters > 0 && currentChapterIndex >= totalChapters - 1 ->
            state.nextBook?.toDampedPullTarget(isNext = true)
        else -> null
    }
}

@Composable
private fun ReaderDebugHudOverlay(
    enginePhase: WebEnginePhase,
    chapterIndex: Int,
    totalChapters: Int,
    charOffset: Int,
    chapterProgress: Float,
    pageMode: PageMode,
    isVertical: Boolean,
    isRtl: Boolean,
    acquiredFromPool: Boolean,
    memoryPolicy: ReaderMemoryPolicy,
    memoryConfig: ReaderMemoryConfig,
    renderCrashCount: Int,
    modifier: Modifier = Modifier,
) {
    val phaseLabel = when (enginePhase) {
        is WebEnginePhase.Ready -> "READY"
        is WebEnginePhase.LoadingDocument -> "LOADING"
        is WebEnginePhase.AwaitingLoad -> "AWAIT"
        is WebEnginePhase.Detached -> "DETACHED"
    }
    val modeLabel = if (pageMode == PageMode.Scroll) "Scroll" else "Paged"
    val dirLabel = when {
        isVertical -> "V-RTL"
        isRtl -> "H-RTL"
        else -> "H-LTR"
    }
    val poolLabel = when {
        !memoryConfig.enableWebViewPrewarm -> "off"
        acquiredFromPool -> "hit"
        else -> "cold"
    }
    val policyLabel = when (memoryPolicy) {
        ReaderMemoryPolicy.Conservative -> "low"
        ReaderMemoryPolicy.Standard -> "std"
        ReaderMemoryPolicy.Performance -> "high"
        ReaderMemoryPolicy.Custom -> "cst(${memoryConfig.maxCachedChapters})"
    }
    val percent = (chapterProgress * 100f).toInt().coerceIn(0, 100)
    val line1 = "$phaseLabel · ch ${chapterIndex + 1}/$totalChapters · char $charOffset ($percent%)"
    val line2 = buildString {
        append("$modeLabel $dirLabel · pool:$poolLabel · mem:$policyLabel")
        if (renderCrashCount > 0) append(" · crash:$renderCrashCount")
    }

    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.78f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = line1,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            fontFamily = RoundedUiFont,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
        Text(
            text = line2,
            color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.88f),
            fontFamily = RoundedUiFont,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
    }
}
