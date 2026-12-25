package com.dollchestra.aperire.ui.reader.engine

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.DampedOverscrollMath
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.components.book.peekCachedCoverImageBitmap
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.navigation.LocalCoverFlightCoordinator

private val SYSTEM_GESTURE_EDGE_SLOP = 36.dp
private const val COVER_WHEEL_COOLDOWN_MS = 250L
private class CoordinatesRef(var coords: LayoutCoordinates? = null)

private class CoverGestureBindings(var haptics: AperireHaptics) {
    lateinit var settings: ReadingSettings
    var isRtl: Boolean = false
    var isVerticalScroll: Boolean = false
    var pullThresholdPx: Float = 0f
    var edgeSlopPx: Float = 0f
    var forwardPullDirection: DampedPullDirection = DampedPullDirection.Left
    var backwardPullDirection: DampedPullDirection = DampedPullDirection.Right
    var hasNextChapter: Boolean = true
    var prevBook: Book? = null
    var nextBook: Book? = null
    lateinit var dampedPullController: DampedPullController
    var coverBitmap: ImageBitmap? = null
    lateinit var onToggleControls: () -> Unit
    var onTapAction: ((ReaderTapAction) -> Unit)? = null
    var onDoubleTap: (() -> Unit)? = null
    var onLongPress: ((Rect?, ImageBitmap?) -> Unit)? = null
    lateinit var onNextChapter: () -> Unit
    lateinit var onPrevChapter: () -> Unit
    var onPrevBook: (() -> Unit)? = null
    var onNextBook: (() -> Unit)? = null
}

@Composable
fun ReaderCoverCanvas(
    book: Book,
    settings: ReadingSettings,
    dampedPullController: DampedPullController,
    onToggleControls: () -> Unit,
    onNextChapter: () -> Unit,
    onPrevChapter: () -> Unit,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true,
    hasNextChapter: Boolean = true,
    prevBook: Book? = null,
    nextBook: Book? = null,
    onPrevBook: (() -> Unit)? = null,
    onNextBook: (() -> Unit)? = null,
    onPeekCoverBitmaps: (() -> BookRepository.CoverBitmapBundle?)? = null,
    onResolveCoverBitmaps: (suspend (reqWidth: Int, reqHeight: Int) -> BookRepository.CoverBitmapBundle?)? = null,
    onTapAction: ((ReaderTapAction) -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onLongPress: ((coverRectInRoot: Rect?, coverBitmap: ImageBitmap?) -> Unit)? = null,
    coverBlurAlphaProvider: () -> Float = { 1f },
    isCoverFlightActive: Boolean = false
) {
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val flightCoordinator = LocalCoverFlightCoordinator.current

    val initialBundle = remember(book.id, book.coverPath) {
        onPeekCoverBitmaps?.invoke()
    }
    val coverBundle by produceState(
        initialValue = initialBundle,
        key1 = book.id,
        key2 = book.coverPath
    ) {
        if (value == null) {
            val displayMetrics = currentResources.displayMetrics
            val reqWidth = displayMetrics.widthPixels.coerceAtLeast(COVER_DECODE_MIN_WIDTH)
            val reqHeight = displayMetrics.heightPixels.coerceAtLeast(COVER_DECODE_MIN_HEIGHT)
            value = onResolveCoverBitmaps?.invoke(reqWidth, reqHeight)
        }
    }
    val fallbackCoverBitmap = remember(context, book.coverPath, coverBundle) {
        if (coverBundle != null) null else peekCachedCoverImageBitmap(context, book.coverPath)
    }
    val coverBitmap = remember(coverBundle, fallbackCoverBitmap) {
        coverBundle?.cover?.asImageBitmap() ?: fallbackCoverBitmap
    }
    val backdropBitmap = remember(coverBundle) { coverBundle?.backdrop?.asImageBitmap() }
    val isCoverAspectResolved = coverBitmap != null || book.coverPath.isNullOrBlank()

    val resolvedLayout = remember(book.primaryWritingMode, book.pageProgressionDirection, book.language, settings.writingMode) {
        book.resolveWritingLayout(settings.writingMode)
    }
    val isRtl = resolvedLayout.isRtl
    val isVerticalScroll = settings.pageMode == PageMode.Scroll && !resolvedLayout.isVertical
    val pullThresholdPx = DampedOverscrollMath.thresholdPx(density.density, settings.dampedPullSensitivity.thresholdDp)
    val edgeSlopPx = with(density) { SYSTEM_GESTURE_EDGE_SLOP.toPx() }
    val forwardPullDirection = when {
        isVerticalScroll -> DampedPullDirection.Up
        isRtl -> DampedPullDirection.Right
        else -> DampedPullDirection.Left
    }
    val backwardPullDirection = when {
        isVerticalScroll -> DampedPullDirection.Down
        isRtl -> DampedPullDirection.Left
        else -> DampedPullDirection.Right
    }

    val bindings = remember { CoverGestureBindings(haptics) }.apply {
        this.settings = settings
        this.isRtl = isRtl
        this.isVerticalScroll = isVerticalScroll
        this.pullThresholdPx = pullThresholdPx
        this.edgeSlopPx = edgeSlopPx
        this.forwardPullDirection = forwardPullDirection
        this.backwardPullDirection = backwardPullDirection
        this.hasNextChapter = hasNextChapter
        this.prevBook = prevBook
        this.nextBook = nextBook
        this.dampedPullController = dampedPullController
        this.haptics = haptics
        this.coverBitmap = coverBitmap
        this.onToggleControls = onToggleControls
        this.onTapAction = onTapAction
        this.onDoubleTap = onDoubleTap
        this.onLongPress = onLongPress
        this.onNextChapter = onNextChapter
        this.onPrevChapter = onPrevChapter
        this.onPrevBook = onPrevBook
        this.onNextBook = onNextBook
    }

    fun performTurnHaptic() {
        if (bindings.settings.hapticFeedback) {
            bindings.haptics.tick()
        }
    }

    fun handleDragStart() {
        bindings.dampedPullController.reset()
    }

    fun handleDragDelta(
        rawPullDeltaPx: Float,
        pullDirection: DampedPullDirection,
        bookTarget: DampedPullBookTarget?
    ) {
        bindings.dampedPullController.onPullDelta(
            rawDeltaPx = rawPullDeltaPx,
            pullDirection = pullDirection,
            thresholdPx = bindings.pullThresholdPx,
            onBoundaryHaptic = {
                if (bindings.settings.boundaryHapticFeedback) {
                    bindings.haptics.threshold()
                }
            },
            bookTarget = bookTarget
        )
    }

    fun handleDragFinish() {
        bindings.dampedPullController.onRelease(
            isRtl = bindings.isRtl,
            onTurnHaptic = ::performTurnHaptic,
            onPrevChapter = bindings.onPrevChapter,
            onNextChapter = bindings.onNextChapter,
            onPrevBook = bindings.onPrevBook,
            onNextBook = bindings.onNextBook
        )
    }

    LaunchedEffect(isInteractive) {
        if (!isInteractive) {
            dampedPullController.reset()
        }
    }

    // 退场淡出期不挂载 pointerInput，避免中止后的残余修饰符阻挡底层 WebView 命中测试
    val gestureModifier = if (isInteractive) {
        Modifier.pointerInput(book.id) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val screenWidth = size.width
                val currentEdgeSlopPx = bindings.edgeSlopPx

                // 边缘 36dp 彻底放行，完整保障系统原生双侧侧滑返回（含 Predictive Back）
                if (down.position.x <= currentEdgeSlopPx || down.position.x >= (screenWidth - currentEdgeSlopPx)) {
                    return@awaitEachGesture
                }

                var accumulatedForward = 0f
                var accumulatedBackward = 0f
                var activeDirection: DampedPullDirection? = null
                var activeIsForward = true
                var activeBookTarget: DampedPullBookTarget? = null
                var isFinished = false

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (activeDirection != null) {
                                handleDragFinish()
                                isFinished = true
                            }
                            break
                        }

                        // 统一映射为沿翻入正文方向的正向增量：上拉 (-dy)、左拉 (-dx)、RTL 右拉 (+dx)
                        val signedDelta = when {
                            bindings.isVerticalScroll -> -(change.position.y - change.previousPosition.y)
                            bindings.isRtl -> change.position.x - change.previousPosition.x
                            else -> -(change.position.x - change.previousPosition.x)
                        }

                        val lockedDir = activeDirection
                        if (lockedDir == null) {
                            if (signedDelta > 0f) {
                                accumulatedBackward = 0f
                                val canPullForward = bindings.hasNextChapter || bindings.nextBook != null
                                if (!canPullForward) continue
                                accumulatedForward += signedDelta
                                if (accumulatedForward > viewConfiguration.touchSlop) {
                                    activeDirection = bindings.forwardPullDirection
                                    activeIsForward = true
                                    activeBookTarget = if (!bindings.hasNextChapter) {
                                        bindings.nextBook?.toDampedPullTarget(isNext = true)
                                    } else {
                                        null
                                    }
                                    handleDragStart()
                                    change.consume()
                                    handleDragDelta(accumulatedForward, bindings.forwardPullDirection, activeBookTarget)
                                }
                            } else if (signedDelta < 0f) {
                                accumulatedForward = 0f
                                val prevCandidate = bindings.prevBook ?: continue
                                accumulatedBackward += -signedDelta
                                if (accumulatedBackward > viewConfiguration.touchSlop) {
                                    activeDirection = bindings.backwardPullDirection
                                    activeIsForward = false
                                    activeBookTarget = prevCandidate.toDampedPullTarget(isNext = false)
                                    handleDragStart()
                                    change.consume()
                                    handleDragDelta(accumulatedBackward, bindings.backwardPullDirection, activeBookTarget)
                                }
                            }
                        } else {
                            change.consume()
                            val directionalDelta = if (activeIsForward) signedDelta else -signedDelta
                            handleDragDelta(directionalDelta, lockedDir, activeBookTarget)
                        }
                    }
                } finally {
                    if (activeDirection != null && !isFinished) {
                        bindings.dampedPullController.reset()
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val wheelModifier = if (isInteractive) {
        Modifier.pointerInput(book.id) {
            var lastWheelUptimeMs = 0L
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type != PointerEventType.Scroll) continue
                    if (!bindings.settings.mouseWheelTurn) continue
                    val scrollDelta = event.changes.fold(Offset.Zero) { acc, change -> acc + change.scrollDelta }
                    val rawForward = resolveCoverWheelForward(scrollDelta, bindings.isRtl) ?: continue
                    val forward = if (bindings.settings.reverseMouseWheel) !rawForward else rawForward
                    val nowMs = event.changes.firstOrNull()?.uptimeMillis ?: 0L
                    if (nowMs > 0L && nowMs - lastWheelUptimeMs < COVER_WHEEL_COOLDOWN_MS) {
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    lastWheelUptimeMs = nowMs
                    event.changes.forEach { it.consume() }
                    if (forward) {
                        if (bindings.hasNextChapter) {
                            performTurnHaptic()
                            bindings.onNextChapter()
                        } else if (bindings.nextBook != null) {
                            performTurnHaptic()
                            bindings.onNextBook?.invoke()
                        } else if (bindings.settings.boundaryHapticFeedback) {
                            bindings.haptics.threshold()
                        }
                    } else if (bindings.prevBook != null) {
                        performTurnHaptic()
                        bindings.onPrevBook?.invoke()
                    } else if (bindings.settings.boundaryHapticFeedback) {
                        bindings.haptics.threshold()
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val targetCoordinates = remember { CoordinatesRef() }

    val hasDoubleTap = settings.doubleTapAction != DoubleTapAction.None
    val hasLongPress = onLongPress != null
    val tapModifier = if (isInteractive) {
        Modifier.pointerInput(book.id, hasDoubleTap, hasLongPress) {
            detectTapGestures(
                onDoubleTap = if (hasDoubleTap) {
                    { bindings.onDoubleTap?.invoke() }
                } else null,
                onLongPress = if (hasLongPress) {
                    {
                        bindings.haptics.longPress()
                        val rect = targetCoordinates.coords?.takeIf { it.isAttached }?.boundsInRoot()
                        bindings.onLongPress?.invoke(rect, bindings.coverBitmap)
                    }
                } else null,
                onTap = { offset ->
                    val currentSettings = bindings.settings
                    when (val action = resolveTapAction(offset, size, currentSettings, isRtl = bindings.isRtl)) {
                        ReaderTapAction.None -> Unit
                        ReaderTapAction.PrevPage -> {
                            if (currentSettings.boundaryHapticFeedback) {
                                bindings.haptics.threshold()
                            }
                        }
                        ReaderTapAction.NextPage -> {
                            performTurnHaptic()
                            bindings.onNextChapter()
                        }
                        ReaderTapAction.ToggleControls -> {
                            bindings.onToggleControls()
                        }
                        ReaderTapAction.ToggleBookmark,
                        ReaderTapAction.ToggleTheme,
                        ReaderTapAction.ToggleTts,
                        ReaderTapAction.ToggleAutoTurn -> {
                            bindings.onTapAction?.invoke(action)
                        }
                    }
                }
            )
        }
    } else {
        Modifier
    }

    if (flightCoordinator != null) {
        LaunchedEffect(flightCoordinator, book.id, isCoverAspectResolved) {
            if (isCoverAspectResolved) {
                targetCoordinates.coords?.takeIf { it.isAttached }?.let { coords ->
                    flightCoordinator.registerTargetAnchor(book.id, coords)
                }
            }
        }
        DisposableEffect(flightCoordinator, book.id) {
            onDispose {
                val coords = targetCoordinates.coords
                if (coords != null) {
                    flightCoordinator.unregisterTargetAnchor(book.id, coords)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(gestureModifier)
            .then(wheelModifier)
            .then(tapModifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = coverBlurAlphaProvider().coerceIn(0f, 1f) }
                .background(Color.Black)
        ) {
            CoverBlurBackdrop(
                coverBitmap = backdropBitmap,
                scrim = CoverBlurScrim.ReaderDark(),
                blurRadius = 0.dp,
                modifier = Modifier.fillMaxSize()
            )
        }

        val containerRatio = if (constraints.maxWidth > 0 && constraints.maxHeight > 0) {
            constraints.maxWidth.toFloat() / constraints.maxHeight.toFloat()
        } else {
            9f / 16f
        }
        val targetRatio = coverBitmap?.let { it.width.toFloat() / it.height.toFloat() } ?: BUNKOBON_ASPECT_RATIO
        val fitModifier = if (targetRatio > containerRatio) {
            Modifier.fillMaxWidth().aspectRatio(targetRatio)
        } else {
            Modifier.fillMaxHeight().aspectRatio(targetRatio)
        }

        val targetAnchorModifier = Modifier.onGloballyPositioned { coords ->
            targetCoordinates.coords = coords
            if (isCoverAspectResolved) {
                flightCoordinator?.registerTargetAnchor(book.id, coords)
            }
        }

        Box(
            modifier = fitModifier
                .then(targetAnchorModifier)
                .graphicsLayer { alpha = if (isCoverFlightActive) 0f else 1f }
        ) {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = book.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                BookCoverArtwork(
                    title = book.title,
                    author = book.author,
                    bookId = book.id,
                    coverPath = book.coverPath,
                    shape = RectangleShape,
                    showSpineLine = false,
                    enforceAspectRatio = false,
                    crossfadeMillis = 0,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

internal fun resolveCoverWheelForward(scrollDelta: Offset, isRtl: Boolean): Boolean? {
    val absY = kotlin.math.abs(scrollDelta.y)
    val absX = kotlin.math.abs(scrollDelta.x)
    if (absY == 0f && absX == 0f) return null
    return if (absY >= absX) {
        scrollDelta.y > 0f
    } else {
        if (isRtl) scrollDelta.x < 0f else scrollDelta.x > 0f
    }
}
