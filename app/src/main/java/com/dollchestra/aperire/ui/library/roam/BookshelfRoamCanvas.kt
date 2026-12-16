package com.dollchestra.aperire.ui.library.roam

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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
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
import com.dollchestra.aperire.domain.library.RoamBookSlot
import com.dollchestra.aperire.domain.library.RoamDepthLayer
import com.dollchestra.aperire.domain.library.RoamSpatialField
import com.dollchestra.aperire.domain.library.createRoamSpatialField
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.LocalBookCoverTextMeasurer
import com.dollchestra.aperire.ui.components.book.preloadBookCovers
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val PHONE_BASE_COVER_WIDTH_DP = 112f
private const val TABLET_BASE_COVER_WIDTH_DP = 132f
private const val TABLET_WIDTH_THRESHOLD_DP = 600f
private const val QUERY_QUANTUM_WORLD = 0.65f
private const val VIEWPORT_BUFFER_WORLD = 1.65f
private const val CENTER_FOCUS_MAX_SCALE = 1.038f
private const val EDGE_FOCUS_MIN_SCALE = 0.968f
private const val SPOTLIGHT_EXTRA_SCALE = 1.07f
private const val SHUFFLE_STAGGER_MIN_SCALE = 0.86f
private const val SPOTLIGHT_CARD_BOTTOM_PADDING_DP = 28
private const val SPOTLIGHT_CARD_DOCK_CLEARANCE_DP = 84

/**
 * 全屏二维无限漫游书墙画布：
 * - 2D 视口量化虚拟化（仅挂载视口 + 缓冲圈内约 16~26 个槽位）；
 * - 拖拽、惯性滑行、2.5D 景深视差、中心微聚焦与自然微倾全部在 `graphicsLayer` 阶段零重组执行；
 * - 单指任意方向拖动自动隐藏外层 Chrome，惯性停稳 ~1.2s 回显，轻点空白处随时切换显隐。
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
    onChromeHiddenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    emptyStateContent: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coverTextMeasurer = rememberTextMeasurer()

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val worldUnitDp = remember(viewportSize.width, density) {
        val widthDp = if (viewportSize.width > 0) viewportSize.width / density.density else 411f
        if (widthDp >= TABLET_WIDTH_THRESHOLD_DP) TABLET_BASE_COVER_WIDTH_DP.dp else PHONE_BASE_COVER_WIDTH_DP.dp
    }
    val worldUnitPx = with(density) { worldUnitDp.toPx() }.coerceAtLeast(1f)
    val coverTargetSizePx = remember(worldUnitDp, density) {
        resolveCoverTargetSizePx(worldUnitDp * 1.25f, density)
    }

    val spatialField: RoamSpatialField = remember(books, arrangement, roamState.shuffleSeed) {
        createRoamSpatialField(
            books = books,
            arrangement = arrangement,
            seed = roamState.shuffleSeed,
        )
    }

    val currentOnChromeHiddenChange by rememberUpdatedState(onChromeHiddenChange)
    LaunchedEffect(roamState.isChromeHidden, isActive) {
        currentOnChromeHiddenChange(isActive && roamState.isChromeHidden)
    }
    DisposableEffect(Unit) {
        onDispose {
            roamState.restoreChromeImmediately()
            currentOnChromeHiddenChange(false)
        }
    }

    var handledSerendipityEpoch by remember(roamState) { mutableStateOf(roamState.serendipityRequestEpoch) }
    val currentBooks by rememberUpdatedState(books)
    val currentProgressMap by rememberUpdatedState(readingProgressMap)
    val currentSpatialField by rememberUpdatedState(spatialField)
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

    // 将相机坐标按 0.65 世界单位分桶量化，拖曳在桶内移动期间不触发任何槽位列表重组。
    val quantizedCameraChunk by remember(roamState) {
        derivedStateOf {
            val cam = roamState.cameraWorldOffset.value
            val qx = floor(cam.x / QUERY_QUANTUM_WORLD).toInt()
            val qy = floor(cam.y / QUERY_QUANTUM_WORLD).toInt()
            qx to qy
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
    val currentBooksEmpty by rememberUpdatedState(books.isEmpty())

    CompositionLocalProvider(LocalBookCoverTextMeasurer provides coverTextMeasurer) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .roamPanAndTapGesture(
                    roamState = roamState,
                    isBooksEmptyProvider = { currentBooksEmpty },
                    worldUnitPxProvider = { currentWorldUnitPx },
                    onDragStartClearFocus = { focusManager.clearFocus() },
                ),
        ) {
            BookshelfRoamBackdrop(
                cameraWorldOffsetProvider = { roamState.cameraWorldOffset.value },
                worldUnitPx = worldUnitPx,
                isAmbientActive = isActive,
            )

            if (books.isEmpty()) {
                RoamEmptyPlaceholder(emptyStateContent = emptyStateContent)
            } else {
                RoamVisibleSlotsLayer(
                    visibleSlots = visibleSlots,
                    primaryAnchorKeyByBookId = primaryAnchorKeyByBookId,
                    readingProgressMap = readingProgressMap,
                    worldUnitDp = worldUnitDp,
                    worldUnitPx = worldUnitPx,
                    viewportSize = viewportSize,
                    skeuomorphicCover = skeuomorphicCover,
                    coverTargetSizePx = coverTargetSizePx,
                    roamState = roamState,
                    onBookClick = onBookClick,
                    onBookLongClick = onBookLongClick,
                )
            }

            val spotlightLiftProgress by animateFloatAsState(
                targetValue = if (roamState.isChromeHidden) 0f else 1f,
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "roam_spotlight_dock_lift",
            )
            RoamSpotlightTagOverlay(
                spotlight = roamState.spotlight,
                readingProgressMap = readingProgressMap,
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

private fun queryChunkVisibleSlots(
    spatialField: RoamSpatialField,
    chunk: Pair<Int, Int>,
    viewportSize: IntSize,
    worldUnitPx: Float,
): List<RoamBookSlot> {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || spatialField.bookCount == 0) {
        return emptyList()
    }
    val (qx, qy) = chunk
    val chunkCenterX = (qx + 0.5f) * QUERY_QUANTUM_WORLD
    val chunkCenterY = (qy + 0.5f) * QUERY_QUANTUM_WORLD
    val halfWorldW = (viewportSize.width / worldUnitPx) * 0.5f + VIEWPORT_BUFFER_WORLD
    val halfWorldH = (viewportSize.height / worldUnitPx) * 0.5f + VIEWPORT_BUFFER_WORLD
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
}

private fun Modifier.roamPanAndTapGesture(
    roamState: BookshelfRoamState,
    isBooksEmptyProvider: () -> Boolean,
    worldUnitPxProvider: () -> Float,
    onDragStartClearFocus: () -> Unit,
): Modifier = pointerInput(roamState) {
    val touchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (isBooksEmptyProvider()) return@awaitEachGesture

        val pointerId = down.id
        val tracker = RoamGestureTracker(touchSlop = touchSlop)
        tracker.velocityTracker.addPosition(down.uptimeMillis, down.position)
        var tracking = true

        while (tracking) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == pointerId }
            tracking = when {
                change == null -> false
                !change.pressed -> {
                    finishRoamPointerGesture(
                        tracker = tracker,
                        wasConsumed = change.isConsumed,
                        roamState = roamState,
                        worldUnitPx = worldUnitPxProvider(),
                    )
                    false
                }
                else -> {
                    advanceRoamPointerMove(
                        change = change,
                        tracker = tracker,
                        roamState = roamState,
                        worldUnitPx = worldUnitPxProvider(),
                        onDragStartClearFocus = onDragStartClearFocus,
                    )
                    true
                }
            }
        }
    }
}

private fun finishRoamPointerGesture(
    tracker: RoamGestureTracker,
    wasConsumed: Boolean,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
) {
    if (tracker.isDragging) {
        val velocity = tracker.velocityTracker.calculateVelocity()
        roamState.onDragEnded(
            velocityPxPerSec = Offset(velocity.x, velocity.y),
            worldUnitPx = worldUnitPx,
        )
    } else if (!wasConsumed) {
        roamState.toggleChromeVisibility()
    }
}

private fun advanceRoamPointerMove(
    change: androidx.compose.ui.input.pointer.PointerInputChange,
    tracker: RoamGestureTracker,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    onDragStartClearFocus: () -> Unit,
) {
    val delta = change.positionChange()
    if (delta == Offset.Zero) return
    tracker.velocityTracker.addPosition(change.uptimeMillis, change.position)
    if (tracker.isDragging) {
        roamState.onPanDelta(delta, worldUnitPx)
        change.consume()
        return
    }
    tracker.totalDelta += delta
    if (hypot(tracker.totalDelta.x, tracker.totalDelta.y) > tracker.touchSlop) {
        tracker.isDragging = true
        onDragStartClearFocus()
        roamState.onDragStarted()
        roamState.onPanDelta(tracker.totalDelta, worldUnitPx)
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
                icon = AperireIcons.Style,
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
                isPrimaryAnchor = isPrimaryAnchor,
                openAsCover = openAsCover,
                isSpotlighted = isSpotlighted,
                isTransitioning = isTransitioningThisSlot,
                cameraWorldOffsetProvider = { roamState.cameraWorldOffset.value },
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
    isPrimaryAnchor: Boolean,
    openAsCover: Boolean,
    isSpotlighted: Boolean,
    isTransitioning: Boolean,
    cameraWorldOffsetProvider: () -> Offset,
    shuffleWaveProvider: () -> Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val coverWidthDp = baseWidthDp * slot.scaleTier.scale
    val coverShape = bookCoverShape(skeuomorphicCover)
    val spotlightBoost by animateFloatAsState(
        targetValue = if (isSpotlighted) 1f else 0f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "roam_spotlight_boost",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val zOrder = when {
        isTransitioning -> 20f
        isSpotlighted -> 10f
        else -> slot.depthLayer.elevationTier.toFloat()
    }
    val spotlightBorder = if (isSpotlighted) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Box(
        modifier = Modifier
            .zIndex(zOrder)
            .width(coverWidthDp)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .graphicsLayer {
                val cam = cameraWorldOffsetProvider()
                val relWorldX = slot.worldCenterX - cam.x
                val relWorldY = slot.worldCenterY - cam.y
                val parallax = slot.depthLayer.parallaxFactor

                val screenCenterX = viewportSize.width * 0.5f + relWorldX * worldUnitPx * parallax
                val screenCenterY = viewportSize.height * 0.5f + relWorldY * worldUnitPx * parallax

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
                val finalScale = opticalScale * waveScale * spotlightScale
                scaleX = finalScale
                scaleY = finalScale

                // 聚焦定焦或展开进入阅读器时将微倾回正，呈现“从桌上拿起”的自然手感。
                val tiltDamp = if (isTransitioning) 0f else (1f - spotlightBoost * 0.85f)
                rotationZ = slot.rotationDegrees * tiltDamp

                shape = coverShape
                shadowElevation = when (slot.depthLayer) {
                    RoamDepthLayer.Far -> 0.dp.toPx()
                    RoamDepthLayer.Mid -> 4.dp.toPx()
                    RoamDepthLayer.Near -> 9.dp.toPx()
                } + spotlightBoost * 10.dp.toPx()
            }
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
        val progressPercent = ((readingProgressMap[target.book.id]?.readProgressPercent ?: 0f) * 100f)
            .toInt()
            .coerceIn(0, 100)
        val author = target.book.author?.trim().orEmpty()

        Surface(
            onClick = { onOpenBook(target.book) },
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            tonalElevation = 4.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Text(
                        text = target.book.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontFamily = FontFamily.Serif),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (author.isNotEmpty() || progressPercent > 0) {
                        val meta = buildString {
                            if (author.isNotEmpty()) append(author)
                            if (progressPercent > 0) {
                                if (isNotEmpty()) append(" · ")
                                append(progressPercent)
                                append('%')
                            }
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = AperireIcons.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 411, heightDp = 915)
@Composable
private fun BookshelfRoamCanvasPreview() {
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
            onBookClick = { _, _, _ -> },
            onBookLongClick = {},
            onChromeHiddenChange = {},
        )
    }
}
