package com.dollchestra.aperire.ui.library

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfRoamArrangement
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.RoamBookSlot
import com.dollchestra.aperire.domain.library.RoamDepthLayer
import com.dollchestra.aperire.domain.library.RoamSpatialField
import com.dollchestra.aperire.domain.library.RoamWorldBounds
import com.dollchestra.aperire.domain.library.createRoamSpatialField
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.LocalBookCoverTextMeasurer
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.buildBlossomPath
import com.dollchestra.aperire.ui.designsystem.kit.rememberTimeOfDayPair
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.designsystem.theme.rememberThrottledAmbientClock
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val PHONE_BASE_COVER_WIDTH_DP = 104f
private const val TABLET_BASE_COVER_WIDTH_DP = 124f
private const val TABLET_WIDTH_THRESHOLD_DP = 600f
private const val QUERY_QUANTUM_WORLD = 0.65f
private const val QUERY_QUANTUM_ZOOM = 0.16f
private const val VIEWPORT_BUFFER_WORLD = 1.55f
private const val COVER_DECODE_WIDTH_MULTIPLIER = 1.5f
private const val MULTI_TO_SINGLE_FLING_GRACE_MS = 80L
private const val CENTER_FOCUS_MAX_SCALE = 1.032f
private const val EDGE_FOCUS_MIN_SCALE = 0.972f
private const val SPOTLIGHT_EXTRA_SCALE = 1.07f
private const val PRESSED_SLOT_SCALE = 0.955f
private const val SHUFFLE_STAGGER_MIN_SCALE = 0.86f
private const val SPOTLIGHT_CARD_BOTTOM_PADDING_DP = 28
private const val SPOTLIGHT_CARD_DOCK_CLEARANCE_DP = 84

internal data class RoamViewportChunk(
    val qx: Int,
    val qy: Int,
    val qz: Int,
)

internal fun quantizeRoamViewportChunk(cameraWorldOffset: Offset, zoom: Float): RoamViewportChunk {
    val qx = floor(cameraWorldOffset.x / QUERY_QUANTUM_WORLD).toInt()
    val qy = floor(cameraWorldOffset.y / QUERY_QUANTUM_WORLD).toInt()
    val safeZoom = zoom.coerceIn(ROAM_OVERSCROLL_MIN_ZOOM, ROAM_OVERSCROLL_MAX_ZOOM)
    val qz = floor(safeZoom / QUERY_QUANTUM_ZOOM).toInt()
    return RoamViewportChunk(qx = qx, qy = qy, qz = qz)
}

internal fun resolveChunkBucketMinZoom(qz: Int): Float =
    (qz * QUERY_QUANTUM_ZOOM).coerceAtLeast(ROAM_OVERSCROLL_MIN_ZOOM)

/**
 * 全屏二维无限漫游书墙画布：
 * - 2D 视口量化虚拟化（仅挂载视口 + 缓冲圈内约 16~26 个槽位）；
 * - 拖拽、长尾惯性滑行、2.5D 景深视差、中心微聚焦与自然微倾全部在 `graphicsLayer` 阶段零重组执行；
 * - 拖动/缩放期间仅隐藏底部 Dock，长尾收尾即刻自然衔接复现；TopAppBar 保持常显并以顶缘羽化擦除封面露出背景。
 */
@Composable
fun BookshelfRoamCanvas(
    books: List<Book>,
    readingProgressMap: Map<Long, ReadingProgress>,
    arrangement: BookshelfRoamArrangement,
    skeuomorphicCover: Boolean,
    roamState: BookshelfRoamState,
    isActive: Boolean,
    isSearchActive: Boolean,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onBookLongClick: (Book) -> Unit,
    onDockHiddenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite,
    topInsetPx: Float = 0f,
    bottomInsetPx: Float = 0f,
    timeOfDay: ReadingTimeOfDay = rememberCurrentRoamTimeOfDay(),
    precomputedSpatialField: RoamSpatialField? = null,
    emptyStateContent: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coverTextMeasurer = LocalBookCoverTextMeasurer.current ?: rememberTextMeasurer()

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val worldUnitDp = remember(viewportSize.width, density) {
        val widthDp = if (viewportSize.width > 0) viewportSize.width / density.density else 411f
        if (widthDp >= TABLET_WIDTH_THRESHOLD_DP) TABLET_BASE_COVER_WIDTH_DP.dp else PHONE_BASE_COVER_WIDTH_DP.dp
    }
    val worldUnitPx = with(density) { worldUnitDp.toPx() }.coerceAtLeast(1f)
    val coverTargetSizePx = remember(worldUnitDp, density) {
        resolveCoverTargetSizePx(worldUnitDp * COVER_DECODE_WIDTH_MULTIPLIER, density)
    }

    val spatialField: RoamSpatialField = precomputedSpatialField ?: remember(books, arrangement, canvasMode, roamState.shuffleSeed) {
        createRoamSpatialField(
            books = books,
            arrangement = arrangement,
            seed = roamState.shuffleSeed,
            canvasMode = canvasMode,
        )
    }
    val viewportMetrics = remember(viewportSize, worldUnitPx, topInsetPx, bottomInsetPx) {
        RoamViewportMetrics(
            viewportSize = viewportSize,
            worldUnitPx = worldUnitPx,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx,
        )
    }
    var hasReconciledBounds by remember(roamState) { mutableStateOf(false) }
    LaunchedEffect(spatialField.worldBounds, viewportMetrics) {
        val bounds = spatialField.worldBounds
        if (bounds != null && viewportMetrics.viewportSize.width > 0 && viewportMetrics.viewportSize.height > 0) {
            roamState.reconcileCameraBounds(
                worldBounds = bounds,
                viewportMetrics = viewportMetrics,
                animate = hasReconciledBounds,
            )
            hasReconciledBounds = true
        }
    }

    val currentOnDockHiddenChange by rememberUpdatedState(onDockHiddenChange)
    LaunchedEffect(roamState.isDockHidden, isActive) {
        currentOnDockHiddenChange(isActive && roamState.isDockHidden)
    }
    DisposableEffect(Unit) {
        onDispose {
            roamState.restoreDockImmediately()
            currentOnDockHiddenChange(false)
        }
    }

    var handledSerendipityEpoch by remember(roamState) { mutableStateOf(roamState.serendipityRequestEpoch) }
    val currentBooks by rememberUpdatedState(books)
    val currentProgressMap by rememberUpdatedState(readingProgressMap)
    val currentSpatialField by rememberUpdatedState(spatialField)
    val currentViewportMetrics by rememberUpdatedState(viewportMetrics)
    LaunchedEffect(roamState.serendipityRequestEpoch, isActive) {
        val epoch = roamState.serendipityRequestEpoch
        if (isActive && epoch > handledSerendipityEpoch) {
            handledSerendipityEpoch = epoch
            val unreadIds = currentBooks.asSequence()
                .filter { it.resolveReadingStatus(currentProgressMap[it.id]) == BookshelfReadingStatusFilter.Unread }
                .mapTo(HashSet()) { it.id }
            roamState.flyToSerendipity(
                field = currentSpatialField,
                preferredBookIds = unreadIds,
                viewportMetrics = currentViewportMetrics,
                onArrived = { haptics.click() },
            )
        }
    }

    LaunchedEffect(books, isSearchActive) {
        val currentSpotlight = roamState.spotlight
        if (currentSpotlight != null && books.none { it.id == currentSpotlight.book.id }) {
            roamState.clearSpotlight()
        }
    }

    // 将相机位置与缩放倍率联合分桶量化，拖曳与缩放停留在桶内期间不触发任何槽位列表重组。
    val quantizedCameraChunk by remember(roamState) {
        derivedStateOf {
            quantizeRoamViewportChunk(
                cameraWorldOffset = roamState.cameraWorldOffset.value,
                zoom = roamState.cameraZoom.value,
            )
        }
    }

    val visibleSlots by remember(spatialField, viewportSize, worldUnitPx) {
        derivedStateOf {
            queryChunkVisibleSlots(
                spatialField = spatialField,
                chunk = quantizedCameraChunk,
                viewportSize = viewportSize,
                worldUnitPx = worldUnitPx,
            )
        }
    }

    LaunchedEffect(visibleSlots, coverTargetSizePx) {
        if (visibleSlots.isNotEmpty()) {
            val coverFiles = visibleSlots
                .mapNotNull { resolveCoverFileHandle(context, it.book.coverPath) }
                .distinct()
            if (coverFiles.isNotEmpty()) {
                preloadBookCovers(
                    context = context,
                    files = coverFiles,
                    targetSizePx = coverTargetSizePx,
                )
            }
        }
    }

    // 同屏存在相同书 ID 时仅允许唯一主槽位注册 coverAnchor，避免展开转场目标冲突。
    val primaryAnchorKeyByBookId = remember(visibleSlots, roamState.lastTappedSlotKey, quantizedCameraChunk) {
        resolvePrimaryAnchorKeys(
            visibleSlots = visibleSlots,
            cameraWorldOffset = roamState.cameraWorldOffset.value,
            lastTappedSlotKey = roamState.lastTappedSlotKey,
        )
    }

    val currentWorldUnitPx by rememberUpdatedState(worldUnitPx)
    val currentViewportSize by rememberUpdatedState(viewportSize)
    val currentWorldBounds by rememberUpdatedState(spatialField.worldBounds)
    val currentBooksEmpty by rememberUpdatedState(books.isEmpty())
    val featherThresholdPx = with(density) { AperireScaffoldDefaults.FeatherThreshold.toPx() }
    val accentPair = rememberTimeOfDayPair(timeOfDay)
    val ambientSecondsState = rememberThrottledAmbientClock(enabled = isActive)

    CompositionLocalProvider(LocalBookCoverTextMeasurer provides coverTextMeasurer) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .roamPanAndTapGesture(
                    roamState = roamState,
                    isBooksEmptyProvider = { currentBooksEmpty },
                    worldUnitPxProvider = { currentWorldUnitPx },
                    viewportSizeProvider = { currentViewportSize },
                    worldBoundsProvider = { currentWorldBounds },
                    viewportMetricsProvider = { currentViewportMetrics },
                    onDragStartClearFocus = { focusManager.clearFocus() },
                    onZoomBoundaryCrossed = { haptics.click() },
                ),
        ) {
            BookshelfRoamBackdrop(
                ambientSeconds = { ambientSecondsState.value },
                cameraWorldOffsetProvider = { roamState.cameraWorldOffset.value },
                cameraZoomProvider = { roamState.cameraZoom.value },
                worldUnitPx = worldUnitPx,
                timeOfDay = timeOfDay,
            )

            if (books.isEmpty()) {
                RoamEmptyPlaceholder(emptyStateContent = emptyStateContent)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .aperireTopEdgeFade(
                            scrollOffsetPxProvider = { featherThresholdPx },
                        ),
                ) {
                    RoamVisibleSlotsLayer(
                        visibleSlots = visibleSlots,
                        primaryAnchorKeyByBookId = primaryAnchorKeyByBookId,
                        readingProgressMap = readingProgressMap,
                        worldUnitDp = worldUnitDp,
                        worldUnitPx = worldUnitPx,
                        viewportSize = viewportSize,
                        skeuomorphicCover = skeuomorphicCover,
                        coverTargetSizePx = coverTargetSizePx,
                        accentPair = accentPair,
                        roamState = roamState,
                        onBookClick = onBookClick,
                        onBookLongClick = onBookLongClick,
                    )
                }

                BookshelfRoamForeground(
                    ambientSeconds = { ambientSecondsState.value },
                    cameraWorldOffsetProvider = { roamState.cameraWorldOffset.value },
                    cameraZoomProvider = { roamState.cameraZoom.value },
                    worldUnitPx = worldUnitPx,
                    timeOfDay = timeOfDay,
                )
            }

            val spotlightLiftProgress by animateFloatAsState(
                targetValue = if (roamState.isDockHidden) 0f else 1f,
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "roam_spotlight_dock_lift",
            )
            RoamSpotlightTagOverlay(
                spotlight = roamState.spotlight,
                readingProgressMap = readingProgressMap,
                accentPair = accentPair,
                onOpenBook = { book ->
                    val resumeChapter = readingProgressMap[book.id]?.resumeChapterIndex ?: 0
                    val openAsCover = book.isOpeningAsCover(resumeChapter)
                    roamState.clearSpotlight()
                    onBookClick(book, resumeChapter, openAsCover)
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = SPOTLIGHT_CARD_BOTTOM_PADDING_DP.dp, start = 24.dp, end = 24.dp)
                    .graphicsLayer {
                        translationY = -spotlightLiftProgress * SPOTLIGHT_CARD_DOCK_CLEARANCE_DP.dp.toPx()
                    },
            )
        }
    }
}

internal fun queryChunkVisibleSlots(
    spatialField: RoamSpatialField,
    chunk: RoamViewportChunk,
    viewportSize: IntSize,
    worldUnitPx: Float,
): List<RoamBookSlot> {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || spatialField.bookCount == 0) {
        return emptyList()
    }
    val chunkCenterX = (chunk.qx + 0.5f) * QUERY_QUANTUM_WORLD
    val chunkCenterY = (chunk.qy + 0.5f) * QUERY_QUANTUM_WORLD
    val effectiveUnitPx = worldUnitPx * resolveChunkBucketMinZoom(chunk.qz)
    val halfWorldW = (viewportSize.width / effectiveUnitPx) * 0.5f + VIEWPORT_BUFFER_WORLD
    val halfWorldH = (viewportSize.height / effectiveUnitPx) * 0.5f + VIEWPORT_BUFFER_WORLD
    return spatialField.queryVisibleSlots(
        minX = chunkCenterX - halfWorldW,
        minY = chunkCenterY - halfWorldH,
        maxX = chunkCenterX + halfWorldW,
        maxY = chunkCenterY + halfWorldH,
    )
}

private fun resolvePrimaryAnchorKeys(
    visibleSlots: List<RoamBookSlot>,
    cameraWorldOffset: Offset,
    lastTappedSlotKey: Long?,
): Map<Long, Long> {
    val map = HashMap<Long, Long>(visibleSlots.size)
    val bestDist = HashMap<Long, Float>(visibleSlots.size)
    for (slot in visibleSlots) {
        val bookId = slot.book.id
        if (slot.stableSlotKey == lastTappedSlotKey) {
            map[bookId] = slot.stableSlotKey
            bestDist[bookId] = -1f
        } else {
            val currentBest = bestDist[bookId]
            val lockedByTap = currentBest != null && currentBest < 0f
            if (!lockedByTap) {
                val dist = hypot(slot.worldCenterX - cameraWorldOffset.x, slot.worldCenterY - cameraWorldOffset.y)
                if (currentBest == null || dist < currentBest) {
                    map[bookId] = slot.stableSlotKey
                    bestDist[bookId] = dist
                }
            }
        }
    }
    return map
}

private class RoamGestureTracker(
    val touchSlop: Float,
    val velocityTracker: VelocityTracker = VelocityTracker(),
) {
    var totalDelta: Offset = Offset.Zero
    var isDragging: Boolean = false
    var isMultiTouch: Boolean = false
    var hasEverBeenMultiTouch: Boolean = false
    var activeSinglePointerId: PointerId? = null
    var singlePointerSinceUptimeMs: Long = 0L
    var lastEventUptimeMs: Long = 0L
    var lastFocalFromCenterPx: Offset = Offset.Zero
}

private fun Modifier.roamPanAndTapGesture(
    roamState: BookshelfRoamState,
    isBooksEmptyProvider: () -> Boolean,
    worldUnitPxProvider: () -> Float,
    viewportSizeProvider: () -> IntSize,
    worldBoundsProvider: () -> RoamWorldBounds?,
    viewportMetricsProvider: () -> RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
    onZoomBoundaryCrossed: () -> Unit,
): Modifier = pointerInput(roamState) {
    val touchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (isBooksEmptyProvider()) return@awaitEachGesture

        val caughtActiveMotion = roamState.stopMotionOnTouch()
        val tracker = RoamGestureTracker(touchSlop = touchSlop).apply {
            activeSinglePointerId = down.id
            singlePointerSinceUptimeMs = down.uptimeMillis
            lastEventUptimeMs = down.uptimeMillis
        }
        tracker.velocityTracker.addPointerInputChange(down)

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val pressedChanges = event.changes.filter { it.pressed }
            if (pressedChanges.isEmpty()) {
                val worldUnitPx = worldUnitPxProvider()
                val worldBounds = worldBoundsProvider()
                val viewportMetrics = viewportMetricsProvider()
                val releasedSingle = event.changes.firstOrNull { it.id == tracker.activeSinglePointerId }
                if (releasedSingle != null && !tracker.isMultiTouch) {
                    tracker.velocityTracker.addPointerInputChange(releasedSingle)
                    val upDelta = releasedSingle.positionChange()
                    if (upDelta != Offset.Zero) {
                        if (tracker.isDragging || tracker.hasEverBeenMultiTouch) {
                            roamState.onPanDelta(upDelta, worldUnitPx, worldBounds, viewportMetrics)
                        } else {
                            tracker.totalDelta += upDelta
                            if (hypot(tracker.totalDelta.x, tracker.totalDelta.y) > tracker.touchSlop) {
                                tracker.isDragging = true
                                onDragStartClearFocus()
                                roamState.onDragStarted()
                                roamState.onPanDelta(tracker.totalDelta, worldUnitPx, worldBounds, viewportMetrics)
                            }
                        }
                    }
                }
                val isInterceptedByRoam = tracker.isDragging || tracker.hasEverBeenMultiTouch || caughtActiveMotion
                val wasConsumedByChild = if (isInterceptedByRoam) {
                    event.changes.forEach { it.consume() }
                    false
                } else {
                    val finalEvent = awaitPointerEvent(PointerEventPass.Final)
                    finalEvent.changes.firstOrNull { it.id == tracker.activeSinglePointerId }?.isConsumed == true
                }
                val upUptimeMs = event.changes.maxOfOrNull { it.uptimeMillis } ?: tracker.lastEventUptimeMs
                finishRoamPointerGesture(
                    tracker = tracker,
                    upUptimeMs = upUptimeMs,
                    wasConsumedByChild = wasConsumedByChild,
                    caughtActiveMotion = caughtActiveMotion,
                    roamState = roamState,
                    worldUnitPx = worldUnitPx,
                    worldBounds = worldBounds,
                    viewportMetrics = viewportMetrics,
                )
                break
            }

            val worldUnitPx = worldUnitPxProvider()
            val worldBounds = worldBoundsProvider()
            val viewportMetrics = viewportMetricsProvider()
            if (pressedChanges.size >= 2) {
                advanceRoamMultiTouch(
                    event = event,
                    tracker = tracker,
                    roamState = roamState,
                    worldUnitPx = worldUnitPx,
                    viewportSize = viewportSizeProvider(),
                    worldBounds = worldBounds,
                    viewportMetrics = viewportMetrics,
                    onDragStartClearFocus = onDragStartClearFocus,
                    onZoomBoundaryCrossed = onZoomBoundaryCrossed,
                )
            } else {
                advanceRoamSinglePointer(
                    change = pressedChanges[0],
                    tracker = tracker,
                    roamState = roamState,
                    worldUnitPx = worldUnitPx,
                    worldBounds = worldBounds,
                    viewportMetrics = viewportMetrics,
                    onDragStartClearFocus = onDragStartClearFocus,
                )
            }
        }
    }
}

@Suppress("LongParameterList")
private fun finishRoamPointerGesture(
    tracker: RoamGestureTracker,
    upUptimeMs: Long,
    wasConsumedByChild: Boolean,
    caughtActiveMotion: Boolean,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
) {
    if (tracker.hasEverBeenMultiTouch) {
        val allowTrailingFling = !tracker.isMultiTouch &&
            (upUptimeMs - tracker.singlePointerSinceUptimeMs) >= MULTI_TO_SINGLE_FLING_GRACE_MS
        val velocityPxPerSec = if (allowTrailingFling) {
            val velocity = tracker.velocityTracker.calculateVelocity()
            Offset(velocity.x, velocity.y)
        } else {
            Offset.Zero
        }
        roamState.onTransformEnded(
            velocityPxPerSec = velocityPxPerSec,
            worldUnitPx = worldUnitPx,
            focalFromCenterPx = tracker.lastFocalFromCenterPx,
            worldBounds = worldBounds,
            viewportMetrics = viewportMetrics,
        )
        return
    }
    if (tracker.isDragging) {
        val velocity = tracker.velocityTracker.calculateVelocity()
        roamState.onDragEnded(
            velocityPxPerSec = Offset(velocity.x, velocity.y),
            worldUnitPx = worldUnitPx,
            worldBounds = worldBounds,
            viewportMetrics = viewportMetrics,
        )
    } else if (caughtActiveMotion) {
        roamState.restoreDockImmediately()
    } else if (!wasConsumedByChild) {
        roamState.toggleDockVisibility()
    }
}

@Suppress("LongParameterList")
private fun advanceRoamMultiTouch(
    event: androidx.compose.ui.input.pointer.PointerEvent,
    tracker: RoamGestureTracker,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    viewportSize: IntSize,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
    onZoomBoundaryCrossed: () -> Unit,
) {
    if (!tracker.isMultiTouch) {
        tracker.isMultiTouch = true
        tracker.hasEverBeenMultiTouch = true
        tracker.activeSinglePointerId = null
        tracker.velocityTracker.resetTracking()
        if (!tracker.isDragging) {
            tracker.isDragging = true
            onDragStartClearFocus()
            roamState.onDragStarted()
        }
    }
    tracker.lastEventUptimeMs = event.changes.maxOfOrNull { it.uptimeMillis } ?: tracker.lastEventUptimeMs

    val currentCentroid = event.calculateCentroid(useCurrent = true)
    val previousCentroid = event.calculateCentroid(useCurrent = false)
    if (currentCentroid != Offset.Unspecified && previousCentroid != Offset.Unspecified) {
        val viewportCenter = Offset(viewportSize.width * 0.5f, viewportSize.height * 0.5f)
        val prevFocal = previousCentroid - viewportCenter
        val currFocal = currentCentroid - viewportCenter
        tracker.lastFocalFromCenterPx = currFocal

        val zoomChange = event.calculateZoom()
        val panChange = event.calculatePan()
        if (zoomChange != 1f || panChange != Offset.Zero) {
            val crossedBoundary = roamState.onZoomAndPan(
                zoomChange = zoomChange,
                previousFocalFromCenterPx = prevFocal,
                currentFocalFromCenterPx = currFocal,
                worldUnitPx = worldUnitPx,
                worldBounds = worldBounds,
                viewportMetrics = viewportMetrics,
            )
            if (crossedBoundary) {
                onZoomBoundaryCrossed()
            }
        }
    }
    event.changes.forEach { it.consume() }
}

@Suppress("LongParameterList")
private fun advanceRoamSinglePointer(
    change: androidx.compose.ui.input.pointer.PointerInputChange,
    tracker: RoamGestureTracker,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
) {
    tracker.lastEventUptimeMs = change.uptimeMillis
    if (tracker.isMultiTouch) {
        tracker.isMultiTouch = false
        tracker.activeSinglePointerId = change.id
        tracker.singlePointerSinceUptimeMs = change.uptimeMillis
        tracker.velocityTracker.resetTracking()
        tracker.velocityTracker.addPointerInputChange(change)
        val delta = change.positionChange()
        if (delta != Offset.Zero) {
            roamState.onPanDelta(delta, worldUnitPx, worldBounds, viewportMetrics)
        }
        change.consume()
        return
    }
    if (tracker.activeSinglePointerId != change.id) {
        tracker.activeSinglePointerId = change.id
        tracker.singlePointerSinceUptimeMs = change.uptimeMillis
        tracker.velocityTracker.resetTracking()
    }
    tracker.velocityTracker.addPointerInputChange(change)
    val delta = change.positionChange()
    if (delta == Offset.Zero) {
        if (tracker.hasEverBeenMultiTouch) change.consume()
        return
    }
    if (tracker.isDragging || tracker.hasEverBeenMultiTouch) {
        roamState.onPanDelta(delta, worldUnitPx, worldBounds, viewportMetrics)
        change.consume()
        return
    }
    tracker.totalDelta += delta
    if (hypot(tracker.totalDelta.x, tracker.totalDelta.y) > tracker.touchSlop) {
        tracker.isDragging = true
        onDragStartClearFocus()
        roamState.onDragStarted()
        roamState.onPanDelta(tracker.totalDelta, worldUnitPx, worldBounds, viewportMetrics)
        change.consume()
    }
}

@Composable
private fun RoamEmptyPlaceholder(
    emptyStateContent: (@Composable () -> Unit)?,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (emptyStateContent != null) {
            emptyStateContent()
        } else {
            AperireEmptyState(
                icon = BookshelfViewMode.Roam.icon,
                title = "",
                decoration = AperireEmptyStateDecoration.Sparkles,
            )
        }
    }
}

@Composable
private fun RoamVisibleSlotsLayer(
    visibleSlots: List<RoamBookSlot>,
    primaryAnchorKeyByBookId: Map<Long, Long>,
    readingProgressMap: Map<Long, ReadingProgress>,
    worldUnitDp: androidx.compose.ui.unit.Dp,
    worldUnitPx: Float,
    viewportSize: IntSize,
    skeuomorphicCover: Boolean,
    coverTargetSizePx: IntSize,
    accentPair: ExpressiveAccentPair,
    roamState: BookshelfRoamState,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onBookLongClick: (Book) -> Unit,
) {
    val haptics = AperireHaptics.current
    val activeSpotlightKey = roamState.spotlight?.slotKey
    val activeCoverTransition = LocalActiveCoverTransition.current

    for (slot in visibleSlots) {
        key(slot.stableSlotKey) {
            val isPrimaryAnchor = primaryAnchorKeyByBookId[slot.book.id] == slot.stableSlotKey
            val isSpotlighted = activeSpotlightKey == slot.stableSlotKey
            val progress = readingProgressMap[slot.book.id]
            val resumeChapter = progress?.resumeChapterIndex ?: 0
            val openAsCover = slot.book.isOpeningAsCover(resumeChapter)
            val isTransitioningThisSlot = isPrimaryAnchor &&
                activeCoverTransition?.bookId == slot.book.id

            RoamBookSlotNode(
                slot = slot,
                baseWidthDp = worldUnitDp,
                worldUnitPx = worldUnitPx,
                viewportSize = viewportSize,
                skeuomorphicCover = skeuomorphicCover,
                coverTargetSizePx = coverTargetSizePx,
                accentPair = accentPair,
                isPrimaryAnchor = isPrimaryAnchor,
                openAsCover = openAsCover,
                isSpotlighted = isSpotlighted,
                isTransitioning = isTransitioningThisSlot,
                cameraWorldOffsetProvider = { roamState.cameraWorldOffset.value },
                cameraZoomProvider = { roamState.cameraZoom.value },
                shuffleWaveProvider = { roamState.shuffleWaveProgress.value },
                onClick = {
                    roamState.markSlotTapped(slot.stableSlotKey)
                    roamState.clearSpotlight()
                    onBookClick(slot.book, resumeChapter, openAsCover)
                },
                onLongClick = {
                    haptics.longPress()
                    roamState.markSlotTapped(slot.stableSlotKey)
                    onBookLongClick(slot.book)
                },
            )
        }
    }
}

@Composable
private fun RoamBookSlotNode(
    slot: RoamBookSlot,
    baseWidthDp: androidx.compose.ui.unit.Dp,
    worldUnitPx: Float,
    viewportSize: IntSize,
    skeuomorphicCover: Boolean,
    coverTargetSizePx: IntSize,
    accentPair: ExpressiveAccentPair,
    isPrimaryAnchor: Boolean,
    openAsCover: Boolean,
    isSpotlighted: Boolean,
    isTransitioning: Boolean,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    shuffleWaveProvider: () -> Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val coverWidthDp = baseWidthDp * slot.scaleTier.scale
    val coverShape = bookCoverShape(skeuomorphicCover)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) PRESSED_SLOT_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "roam_slot_press_scale",
    )
    val spotlightBoost by animateFloatAsState(
        targetValue = if (isSpotlighted) 1f else 0f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "roam_spotlight_boost",
    )
    val zOrder = when {
        isTransitioning -> 20f
        isSpotlighted -> 10f
        else -> slot.depthLayer.elevationTier.toFloat()
    }
    val spotlightBorder = if (isSpotlighted) {
        BorderStroke(1.25.dp, accentPair.onContainer.copy(alpha = 0.45f))
    } else {
        null
    }
    val shadowLevel = when {
        isSpotlighted -> AperireShadowLevel.Card
        slot.depthLayer == RoamDepthLayer.Near -> AperireShadowLevel.Card
        else -> AperireShadowLevel.Subtle
    }
    val shadowAlpha = when {
        isSpotlighted -> 1f
        slot.depthLayer == RoamDepthLayer.Far -> 0.65f
        slot.depthLayer == RoamDepthLayer.Mid -> 0.92f
        else -> 0.85f
    }

    Box(
        modifier = Modifier
            .zIndex(zOrder)
            .width(coverWidthDp)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .graphicsLayer {
                val cam = cameraWorldOffsetProvider()
                val zoom = cameraZoomProvider()
                val relWorldX = slot.worldCenterX - cam.x
                val relWorldY = slot.worldCenterY - cam.y
                val parallax = slot.depthLayer.parallaxFactor
                val scaledUnitPx = worldUnitPx * zoom

                val screenCenterX = viewportSize.width * 0.5f + relWorldX * scaledUnitPx * parallax
                val screenCenterY = viewportSize.height * 0.5f + relWorldY * scaledUnitPx * parallax

                translationX = screenCenterX - size.width * 0.5f
                translationY = screenCenterY - size.height * 0.5f
                transformOrigin = TransformOrigin.Center

                val halfDiagPx = max(1f, hypot(viewportSize.width * 0.5f, viewportSize.height * 0.5f))
                val distFromCenterPx = hypot(
                    screenCenterX - viewportSize.width * 0.5f,
                    screenCenterY - viewportSize.height * 0.5f,
                )
                val normalizedEdge = (distFromCenterPx / halfDiagPx).coerceIn(0f, 1f)
                val opticalScale = lerp(CENTER_FOCUS_MAX_SCALE, EDGE_FOCUS_MIN_SCALE, normalizedEdge * normalizedEdge)

                val wave = shuffleWaveProvider()
                val waveScale = if (wave < 0.999f) {
                    val stagger = min(0.32f, normalizedEdge * 0.28f)
                    val localProgress = ((wave - stagger) / (1f - stagger)).coerceIn(0f, 1f)
                    lerp(SHUFFLE_STAGGER_MIN_SCALE, 1f, localProgress)
                } else {
                    1f
                }

                val spotlightScale = lerp(1f, SPOTLIGHT_EXTRA_SCALE, spotlightBoost)
                val finalScale = zoom * opticalScale * waveScale * spotlightScale * pressScale
                scaleX = finalScale
                scaleY = finalScale

                // 聚焦定焦或展开进入阅读器时将微倾回正，呈现“从桌上拿起”的自然手感。
                val tiltDamp = if (isTransitioning) 0f else (1f - spotlightBoost * 0.85f)
                rotationZ = slot.rotationDegrees * tiltDamp
            }
            .drawWithCache {
                val haloCenter = Offset(size.width * 0.5f, size.height * 0.5f)
                val haloRadius = size.maxDimension * 0.88f
                val haloBrush = Brush.radialGradient(
                    colors = listOf(
                        accentPair.container.copy(alpha = 0.65f),
                        accentPair.container.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    center = haloCenter,
                    radius = haloRadius,
                )
                onDrawBehind {
                    if (spotlightBoost > 0.01f) {
                        drawCircle(
                            brush = haloBrush,
                            radius = haloRadius,
                            center = haloCenter,
                            alpha = spotlightBoost,
                        )
                    }
                }
            }
            .aperireDropShadow(
                shape = coverShape,
                level = shadowLevel,
                alpha = shadowAlpha,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        BookCover(
            book = slot.book,
            skeuomorphic = skeuomorphicCover,
            isOpeningAsCover = isPrimaryAnchor && openAsCover,
            border = spotlightBorder,
            targetSizePx = coverTargetSizePx,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun RoamSpotlightTagOverlay(
    spotlight: RoamSpotlight?,
    readingProgressMap: Map<Long, ReadingProgress>,
    accentPair: ExpressiveAccentPair,
    onOpenBook: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    var cachedSpotlight by remember { mutableStateOf<RoamSpotlight?>(null) }
    if (spotlight != null) {
        cachedSpotlight = spotlight
    }
    val display = spotlight ?: cachedSpotlight

    AnimatedVisibility(
        visible = spotlight != null && display != null,
        enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
            slideInVertically(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { it / 2 },
            ) +
            scaleIn(initialScale = 0.92f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
            slideOutVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                targetOffsetY = { it / 3 },
            ) +
            scaleOut(targetScale = 0.94f, animationSpec = spring(stiffness = Spring.StiffnessMedium)),
        modifier = modifier,
    ) {
        val target = display ?: return@AnimatedVisibility
        val colorScheme = MaterialTheme.colorScheme
        val isDark = colorScheme.surface.luminance() < 0.5f
        val progressPercent = ((readingProgressMap[target.book.id]?.readProgressPercent ?: 0f) * 100f)
            .toInt()
            .coerceIn(0, 100)
        val author = target.book.author?.trim().orEmpty()

        Surface(
            onClick = { onOpenBook(target.book) },
            shape = ExpressiveShapes.large,
            color = colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            border = BorderStroke(
                width = 0.75.dp,
                color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.30f else 0.20f),
            ),
            modifier = Modifier
                .widthIn(max = 328.dp)
                .aperireDropShadow(
                    shape = ExpressiveShapes.large,
                    level = AperireShadowLevel.Card,
                ),
        ) {
            Box(
                modifier = Modifier.drawWithCache {
                    val glowOrigin = Offset(size.width * 0.14f, size.height * 0.26f)
                    val glowRadius = size.maxDimension * 0.62f
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(
                            accentPair.container.copy(alpha = if (isDark) 0.36f else 0.48f),
                            Color.Transparent,
                        ),
                        center = glowOrigin,
                        radius = glowRadius,
                    )
                    val blossomCenter = Offset(28.dp.toPx(), size.height * 0.50f)
                    val blossomPath = Path().apply {
                        buildBlossomPath(
                            path = this,
                            center = blossomCenter,
                            outerRadius = 22.dp.toPx(),
                            petalCount = 5,
                            innerRadiusRatio = 0.24f,
                            rotationRad = (-PI / 2.0).toFloat(),
                        )
                    }
                    val blossomFill = accentPair.container.copy(alpha = if (isDark) 0.52f else 0.68f)
                    val blossomStrokeColor = accentPair.onContainer.copy(alpha = if (isDark) 0.28f else 0.20f)
                    val blossomStroke = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)

                    onDrawBehind {
                        drawCircle(brush = glowBrush, radius = glowRadius, center = glowOrigin)
                        drawPath(path = blossomPath, color = blossomFill)
                        drawPath(path = blossomPath, color = blossomStrokeColor, style = blossomStroke)
                    }
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(start = 18.dp, end = 16.dp, top = 13.dp, bottom = 13.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(22.dp),
                    ) {
                        Icon(
                            imageVector = AperireIcons.LocalFlorist,
                            contentDescription = null,
                            tint = accentPair.onContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Text(
                            text = target.book.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (author.isNotEmpty() || progressPercent > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (progressPercent > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(PillShape)
                                            .background(accentPair.container)
                                            .padding(horizontal = 7.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = "$progressPercent%",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accentPair.onContainer,
                                        )
                                    }
                                }
                                if (author.isNotEmpty()) {
                                    Text(
                                        text = author,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = AperireIcons.ArrowForward,
                        contentDescription = null,
                        tint = accentPair.onContainer,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 411, heightDp = 915)
@Composable
private fun BookshelfRoamCanvasPreview() {
    BookshelfRoamPreviewScene(timeOfDay = ReadingTimeOfDay.Day)
}

@Preview(
    showBackground = true,
    widthDp = 411,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun BookshelfRoamCanvasNightPreview() {
    BookshelfRoamPreviewScene(timeOfDay = ReadingTimeOfDay.Night)
}

@Composable
private fun BookshelfRoamPreviewScene(
    timeOfDay: ReadingTimeOfDay,
) {
    val sampleBooks = remember {
        List(16) { index ->
            Book(
                id = (index + 1).toLong(),
                bookUuid = "preview-${index + 1}",
                title = listOf(
                    "银河铁道之夜",
                    "雪国",
                    "看不见的城市",
                    "沙丘",
                    "百年孤独",
                    "人间失格",
                    "小王子",
                    "挪威的森林",
                )[index % 8],
                author = listOf(
                    "宫泽贤治",
                    "川端康成",
                    "卡尔维诺",
                    "弗兰克·赫伯特",
                    "马尔克斯",
                    "太宰治",
                    "圣埃克苏佩里",
                    "村上春树",
                )[index % 8],
            )
        }
    }
    AperireTheme {
        val roamState = rememberBookshelfRoamState()
        BookshelfRoamCanvas(
            books = sampleBooks,
            readingProgressMap = emptyMap(),
            arrangement = BookshelfRoamArrangement.PseudoRandom,
            skeuomorphicCover = true,
            roamState = roamState,
            isActive = true,
            isSearchActive = false,
            timeOfDay = timeOfDay,
            onBookClick = { _, _, _ -> },
            onBookLongClick = {},
            onDockHiddenChange = {},
        )
    }
}
