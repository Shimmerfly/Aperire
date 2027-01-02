package com.dollchestra.aperire.ui.library

import android.content.res.Configuration
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocaleList
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfRoamCanvasMode
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.RoamBookSlot
import com.dollchestra.aperire.domain.library.RoamDepthLayer
import com.dollchestra.aperire.domain.library.RoamSpatialField
import com.dollchestra.aperire.domain.library.RoamWorldBounds
import com.dollchestra.aperire.domain.library.createRoamSpatialField
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireCanopyAtmosphereState
import com.dollchestra.aperire.ui.designsystem.kit.CelestialLightState
import com.dollchestra.aperire.ui.designsystem.kit.appendBambooLeaf
import com.dollchestra.aperire.ui.designsystem.kit.appendGinkgoLeaf
import com.dollchestra.aperire.ui.designsystem.kit.appendKikyoBlossom
import com.dollchestra.aperire.ui.designsystem.kit.appendMapleLeaf
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireCanopyAtmosphereState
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
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.designsystem.theme.rememberThrottledAmbientClock
import com.dollchestra.aperire.ui.navigation.CoverFlightSource
import com.dollchestra.aperire.ui.navigation.CoverFlightSprite
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.LocalCoverFlightCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val PHONE_BASE_COVER_WIDTH_DP = 104f
private const val TABLET_BASE_COVER_WIDTH_DP = 124f
private const val TABLET_WIDTH_THRESHOLD_DP = 600f
private const val QUERY_QUANTUM_WORLD = 0.65f
private const val QUERY_QUANTUM_ZOOM = 0.16f
private const val VIEWPORT_BUFFER_WORLD = 0.90f
private const val MULTI_TO_SINGLE_FLING_GRACE_MS = 80L
private const val CENTER_FOCUS_MAX_SCALE = 1.032f
private const val EDGE_FOCUS_MIN_SCALE = 0.972f
private const val SPOTLIGHT_EXTRA_SCALE = 1.07f
private const val MIN_SPOTLIGHT_BOOST = 0.005f
private const val MIN_SLOT_ROTATION_DEG = 0.01f
private const val PRESSED_SLOT_SCALE = 0.955f
private const val SHUFFLE_STAGGER_MIN_SCALE = 0.86f
private const val SPOTLIGHT_CARD_BOTTOM_PADDING_DP = 28
private const val SPOTLIGHT_CARD_DOCK_CLEARANCE_DP = 84
private const val TOP_BAR_FADE_INSET_DP = 8f
private const val TOP_BAR_FADE_BLEED_DP = 20f
private const val SPRITE_FADE_IN_NANOS = 110_000_000L
private const val SPRITE_FADE_TAIL_NANOS = 32_000_000L
private const val DEG_TO_RAD = (PI / 180.0).toFloat()

// region 1. 公共入口与分桶查询契约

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

/**
 * 单画布硬件加速二维漫游书墙：
 * - 零槽位 Composable 子树：拖拽、双指缩放、惯性滑行、洗牌与偶遇全程 0 重组 / 0 测量 / 0 布局；
 * - 后台烘焙不可变 `HARDWARE` GPU 封面纹理与共享预模糊柔影贴图，每本书仅 2 次 GPU 纹理 Blit；
 * - 局部顶缘溶解层仅覆盖实际与顶栏重叠的书本区域，消除全屏 Offscreen FBO 开销。
 */
@Composable
fun BookshelfRoamCanvas(
    books: List<Book>,
    readingProgressMap: Map<Long, ReadingProgress>,
    skeuomorphicCover: Boolean,
    roamState: BookshelfRoamState,
    isActive: Boolean,
    isSearchActive: Boolean,
    onBookClick: (Book, Int, Boolean) -> Unit,
    onBookLongClick: (Book) -> Unit,
    onDockHiddenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    groupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    canvasMode: BookshelfRoamCanvasMode = BookshelfRoamCanvasMode.Infinite,
    topInsetPx: Float = 0f,
    bottomInsetPx: Float = 0f,
    timeOfDay: ReadingTimeOfDay? = null,
    hourOfDay: Float? = null,
    precomputedSpatialField: RoamSpatialField? = null,
    emptyStateContent: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val localeList = LocalLocaleList.current
    val haptics = AperireHaptics.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val isInspectionMode = LocalInspectionMode.current
    val coroutineScope = rememberCoroutineScope()
    val unknownTitle = stringResource(R.string.bookshelf_unknown_book)
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val worldUnitDp = remember(viewportSize.width, density) {
        val widthDp = if (viewportSize.width > 0) viewportSize.width / density.density else 411f
        if (widthDp >= TABLET_WIDTH_THRESHOLD_DP) TABLET_BASE_COVER_WIDTH_DP.dp else PHONE_BASE_COVER_WIDTH_DP.dp
    }
    val worldUnitPx = with(density) { worldUnitDp.toPx() }.coerceAtLeast(1f)

    val spatialField: RoamSpatialField = precomputedSpatialField ?: remember(
        books,
        groupBy,
        canvasMode,
        roamState.shuffleSeed,
    ) {
        createRoamSpatialField(
            books = books,
            groupBy = groupBy,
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

    val currentProgressMap by rememberUpdatedState(readingProgressMap)
    val currentSpatialField by rememberUpdatedState(spatialField)
    val currentViewportMetrics by rememberUpdatedState(viewportMetrics)
    val currentOnBookClick by rememberUpdatedState(onBookClick)
    val currentOnBookLongClick by rememberUpdatedState(onBookLongClick)
    val currentWorldUnitPx by rememberUpdatedState(worldUnitPx)
    val currentViewportSize by rememberUpdatedState(viewportSize)

    RoamCanvasEffects(
        books = books,
        readingProgressMap = readingProgressMap,
        spatialField = spatialField,
        viewportMetrics = viewportMetrics,
        roamState = roamState,
        isActive = isActive,
        isSearchActive = isSearchActive,
        onDockHiddenChange = onDockHiddenChange,
        onSerendipityArrive = { haptics.click() },
    )

    val spriteCache = remember(context, fontFamilyResolver, isInspectionMode) {
        RoamCoverSpriteCache(
            context = context,
            scope = coroutineScope,
            fontFamilyResolver = fontFamilyResolver,
            isInspectionMode = isInspectionMode,
        )
    }
    val spriteConfig = remember(
        worldUnitPx,
        skeuomorphicCover,
        isDark,
        density,
        layoutDirection,
        localeList,
        unknownTitle,
        colorScheme.surfaceBright,
    ) {
        RoamSpriteConfig.create(
            worldUnitPx = worldUnitPx,
            skeuomorphic = skeuomorphicCover,
            isDark = isDark,
            density = density,
            layoutDirection = layoutDirection,
            localeList = localeList,
            unknownTitle = unknownTitle,
            surfaceBright = colorScheme.surfaceBright,
        )
    }
    spriteCache.syncConfig(spriteConfig)
    DisposableEffect(spriteCache) {
        onDispose { spriteCache.clear() }
    }

    val renderCache = remember { RoamDrawEngineCache() }
    val canvasCoordsRef = remember { RoamCoordinatesRef() }
    val coverFlightCoordinator = LocalCoverFlightCoordinator.current
    val coverAnchorVisibleProvider = LocalCoverAnchorVisibleProvider.current
    DisposableEffect(coverFlightCoordinator, roamState, spriteConfig, spriteCache, coverAnchorVisibleProvider) {
        val token = Any()
        coverFlightCoordinator?.registerDynamicSourceProvider(token) { bookId ->
            if (!coverAnchorVisibleProvider()) return@registerDynamicSourceProvider null
            resolveRoamCoverFlightSource(
                bookId = bookId,
                coordinator = coverFlightCoordinator,
                canvasCoordinates = canvasCoordsRef.coordinates,
                spriteConfig = spriteConfig,
                spriteCache = spriteCache,
                spatialField = currentSpatialField,
                roamState = roamState,
                viewportSize = currentViewportSize,
                worldUnitPx = currentWorldUnitPx,
                renderCache = renderCache,
            )
        }
        onDispose {
            coverFlightCoordinator?.unregisterDynamicSourceProvider(token)
        }
    }

    val celestial = rememberLiveRoamCelestialLight(
        overrideTimeOfDay = timeOfDay,
        overrideHourOfDay = hourOfDay,
    )
    val accentPair = rememberTimeOfDayPair(celestial.timeOfDay)
    val canopyState = rememberAperireCanopyAtmosphereState()
    val ambientSecondsState = rememberThrottledAmbientClock(enabled = isActive)
    val activeCoverTransition = LocalActiveCoverTransition.current

    // 仅在有刚解码完成的封面处于 110ms 渐显过渡期时按 VSync 发送重绘脉冲；
    // 批量就绪时只平滑延长窗口而不取消帧循环，杜绝旧时钟导致的闪灰。
    val spriteFadePulse = remember { mutableIntStateOf(0) }
    LaunchedEffect(spriteCache, isActive) {
        if (!isActive || isInspectionMode) return@LaunchedEffect
        var observedVersion = spriteCache.readyVersion
        while (true) {
            snapshotFlow { spriteCache.readyVersion }.first { it != observedVersion }
            observedVersion = spriteCache.readyVersion
            var endNanos = System.nanoTime() + SPRITE_FADE_IN_NANOS + SPRITE_FADE_TAIL_NANOS
            while (System.nanoTime() < endNanos) {
                withFrameNanos { }
                val latestVersion = spriteCache.readyVersion
                if (latestVersion != observedVersion) {
                    observedVersion = latestVersion
                    endNanos = System.nanoTime() + SPRITE_FADE_IN_NANOS + SPRITE_FADE_TAIL_NANOS
                }
                spriteFadePulse.intValue += 1
            }
        }
    }

    val cameraOffsetProvider = remember(roamState) { { roamState.cameraWorldOffset } }
    val cameraZoomProvider = remember(roamState) { { roamState.cameraZoom } }
    val ambientSecondsProvider = remember(ambientSecondsState) { { ambientSecondsState.value } }
    val spriteFadePulseProvider = remember(spriteFadePulse) { { spriteFadePulse.intValue } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .onGloballyPositioned { canvasCoordsRef.coordinates = it },
    ) {
        BookshelfRoamBackdrop(
            state = canopyState,
            celestial = celestial,
            ambientSeconds = ambientSecondsProvider,
            cameraWorldOffsetProvider = cameraOffsetProvider,
            cameraZoomProvider = cameraZoomProvider,
            worldUnitPx = worldUnitPx,
        )

        if (books.isEmpty()) {
            RoamEmptyPlaceholder(emptyStateContent = emptyStateContent)
        } else {
            RoamBookWallSurface(
                roamState = roamState,
                spatialField = spatialField,
                renderCache = renderCache,
                spriteCache = spriteCache,
                topInsetPx = topInsetPx,
                worldUnitPx = worldUnitPx,
                skeuomorphicCover = skeuomorphicCover,
                accentPair = accentPair,
                isInspectionMode = isInspectionMode,
                spriteFadePulseProvider = spriteFadePulseProvider,
                activeCoverTransition = activeCoverTransition,
                surfaceContainerHigh = colorScheme.surfaceContainerHigh,
                surfaceBright = colorScheme.surfaceBright,
                modifier = Modifier
                    .fillMaxSize()
                    .roamCanvasGesture(
                        roamState = roamState,
                        canopyState = canopyState,
                        scope = coroutineScope,
                        spatialFieldProvider = { currentSpatialField },
                        renderCache = renderCache,
                        worldUnitPxProvider = { currentWorldUnitPx },
                        viewportSizeProvider = { currentViewportSize },
                        viewportMetricsProvider = { currentViewportMetrics },
                        onDragStartClearFocus = { focusManager.clearFocus() },
                        onZoomBoundaryCrossed = { haptics.click() },
                        onSlotClick = { slot ->
                            val resumeChapter = currentProgressMap[slot.book.id]?.resumeChapterIndex ?: 0
                            val openAsCover = slot.book.isOpeningAsCover(resumeChapter)
                            roamState.markSlotTapped(slot.stableSlotKey)
                            roamState.clearSpotlight()
                            currentOnBookClick(slot.book, resumeChapter, openAsCover)
                        },
                        onSlotLongClick = { slot ->
                            haptics.longPress()
                            roamState.markSlotTapped(slot.stableSlotKey)
                            currentOnBookLongClick(slot.book)
                        },
                    ),
            )

            BookshelfRoamForeground(
                state = canopyState,
                celestial = celestial,
                ambientSeconds = ambientSecondsProvider,
                cameraWorldOffsetProvider = cameraOffsetProvider,
                cameraZoomProvider = cameraZoomProvider,
                worldUnitPx = worldUnitPx,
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
            celestial = celestial,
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

// endregion

// region 2. 零分配 Draw 管线与 GPU 纹理绘制

@Suppress("LongParameterList")
@Composable
private fun RoamCanvasEffects(
    books: List<Book>,
    readingProgressMap: Map<Long, ReadingProgress>,
    spatialField: RoamSpatialField,
    viewportMetrics: RoamViewportMetrics,
    roamState: BookshelfRoamState,
    isActive: Boolean,
    isSearchActive: Boolean,
    onDockHiddenChange: (Boolean) -> Unit,
    onSerendipityArrive: () -> Unit,
) {
    var hasReconciledBounds by remember(roamState) { mutableStateOf(false) }
    LaunchedEffect(spatialField.worldBounds, viewportMetrics) {
        val bounds = spatialField.worldBounds
        val validViewport = viewportMetrics.viewportSize.width > 0 && viewportMetrics.viewportSize.height > 0
        if (bounds != null && validViewport) {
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
    val currentOnSerendipityArrive by rememberUpdatedState(onSerendipityArrive)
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
                onArrived = { currentOnSerendipityArrive() },
            )
        }
    }

    LaunchedEffect(books, isSearchActive) {
        val currentSpotlight = roamState.spotlight
        if (currentSpotlight != null && books.none { it.id == currentSpotlight.book.id }) {
            roamState.clearSpotlight()
        }
    }
}

private class RoamCanvasPaints(
    val fadeEndPx: Float,
    val topFadePaint: Paint?,
    val placeholderCornerPx: Float,
    val placeholderPaint: Paint,
    val borderPaint: Paint,
    val haloRadiusPx: Float,
    val haloPaint: Paint,
    val spotlightMoteGlowPaint: Paint,
    val spotlightMoteCorePaint: Paint,
    val spotlightMoteRadiusPx: Float,
    val bitmapPaint: Paint,
    val shadowPaint: Paint,
)

@Suppress("LongParameterList")
@Composable
private fun RoamBookWallSurface(
    roamState: BookshelfRoamState,
    spatialField: RoamSpatialField,
    renderCache: RoamDrawEngineCache,
    spriteCache: RoamCoverSpriteCache,
    topInsetPx: Float,
    worldUnitPx: Float,
    skeuomorphicCover: Boolean,
    accentPair: ExpressiveAccentPair,
    isInspectionMode: Boolean,
    spriteFadePulseProvider: () -> Int,
    activeCoverTransition: com.dollchestra.aperire.ui.navigation.ActiveCoverTransition?,
    surfaceContainerHigh: Color,
    surfaceBright: Color,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val paints = buildRoamCanvasPaints(
                density = this,
                topInsetPx = topInsetPx,
                worldUnitPx = worldUnitPx,
                skeuomorphicCover = skeuomorphicCover,
                accentPair = accentPair,
                surfaceContainerHigh = surfaceContainerHigh,
                surfaceBright = surfaceBright,
            )
            onDrawBehind {
                drawRoamBookWallFrame(
                    drawScope = this,
                    roamState = roamState,
                    spatialField = spatialField,
                    renderCache = renderCache,
                    spriteCache = spriteCache,
                    worldUnitPx = worldUnitPx,
                    isInspectionMode = isInspectionMode,
                    spriteFadePulseProvider = spriteFadePulseProvider,
                    activeTransition = activeCoverTransition,
                    paints = paints,
                )
            }
        },
    )
}

@Suppress("LongParameterList")
private fun buildRoamCanvasPaints(
    density: androidx.compose.ui.unit.Density,
    topInsetPx: Float,
    worldUnitPx: Float,
    skeuomorphicCover: Boolean,
    accentPair: ExpressiveAccentPair,
    surfaceContainerHigh: Color,
    surfaceBright: Color,
): RoamCanvasPaints = with(density) {
    val fadeInsetPx = TOP_BAR_FADE_INSET_DP.dp.toPx()
    val fadeBleedPx = TOP_BAR_FADE_BLEED_DP.dp.toPx()
    val fadeEndPx = if (topInsetPx > 0f) (topInsetPx + fadeBleedPx).coerceAtLeast(1f) else 0f
    val fadeStartPx = (topInsetPx - fadeInsetPx).coerceAtLeast(0f)
    val startFraction = if (fadeEndPx > 0f) (fadeStartPx / fadeEndPx).coerceIn(0f, 0.96f) else 0f
    val span = 1f - startFraction
    val topFadePaint = if (fadeEndPx > 0f) {
        Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            shader = LinearGradient(
                0f,
                0f,
                0f,
                fadeEndPx,
                intArrayOf(
                    android.graphics.Color.BLACK,
                    android.graphics.Color.BLACK,
                    android.graphics.Color.argb(199, 0, 0, 0),
                    android.graphics.Color.argb(82, 0, 0, 0),
                    android.graphics.Color.TRANSPARENT,
                ),
                floatArrayOf(
                    0f,
                    startFraction,
                    startFraction + span * 0.38f,
                    startFraction + span * 0.72f,
                    1f,
                ),
                Shader.TileMode.CLAMP,
            )
        }
    } else {
        null
    }

    val haloRadiusPx = worldUnitPx * 1.35f
    RoamCanvasPaints(
        fadeEndPx = fadeEndPx,
        topFadePaint = topFadePaint,
        placeholderCornerPx = (if (skeuomorphicCover) 7.dp else 10.dp).toPx(),
        placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = surfaceContainerHigh.copy(alpha = 0.72f).toArgb()
        },
        borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.25.dp.toPx()
            color = accentPair.onContainer.copy(alpha = 0.45f).toArgb()
        },
        haloRadiusPx = haloRadiusPx,
        haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                0f,
                0f,
                haloRadiusPx.coerceAtLeast(1f),
                intArrayOf(
                    accentPair.container.copy(alpha = 0.65f).toArgb(),
                    accentPair.container.copy(alpha = 0.22f).toArgb(),
                    android.graphics.Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        },
        spotlightMoteGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = lerpColor(accentPair.container, surfaceBright, 0.45f).copy(alpha = 0.46f).toArgb()
        },
        spotlightMoteCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = lerpColor(accentPair.onContainer, surfaceBright, 0.55f).copy(alpha = 0.88f).toArgb()
        },
        spotlightMoteRadiusPx = 2.6.dp.toPx(),
        bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG),
    )
}

@Suppress("LongParameterList")
private fun drawRoamBookWallFrame(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    roamState: BookshelfRoamState,
    spatialField: RoamSpatialField,
    renderCache: RoamDrawEngineCache,
    spriteCache: RoamCoverSpriteCache,
    worldUnitPx: Float,
    isInspectionMode: Boolean,
    spriteFadePulseProvider: () -> Int,
    activeTransition: com.dollchestra.aperire.ui.navigation.ActiveCoverTransition?,
    paints: RoamCanvasPaints,
) {
    val vw = drawScope.size.width
    val vh = drawScope.size.height
    if (vw <= 1f || vh <= 1f) return

    val camX = roamState.cameraX
    val camY = roamState.cameraY
    val zoom = roamState.cameraZoom
    // 订阅封面烘焙完成版本与渐显脉冲，仅触发 Draw 阶段重绘（0 重组）；时间戳直接取同源 System.nanoTime()。
    @Suppress("UNUSED_VARIABLE")
    val readyVer = spriteCache.readyVersion
    @Suppress("UNUSED_VARIABLE")
    val fadePulse = spriteFadePulseProvider()
    val nowNanos = System.nanoTime()

    val vpIntSize = IntSize(vw.roundToInt(), vh.roundToInt())
    renderCache.ensureBuckets(spatialField, camX, camY, zoom, vpIntSize, worldUnitPx)

    val transitioningSlotKey = activeTransition?.bookId?.let { bookId ->
        resolvePrimarySlotKeyForBook(
            renderCache = renderCache,
            spatialField = spatialField,
            camX = camX,
            camY = camY,
            zoom = zoom,
            viewportSize = vpIntSize,
            worldUnitPx = worldUnitPx,
            bookId = bookId,
            lastTappedSlotKey = roamState.lastTappedSlotKey,
        )
    } ?: ROAM_NO_SLOT_KEY

    collectVisibleSlotDraws(
        renderCache = renderCache,
        roamState = roamState,
        camX = camX,
        camY = camY,
        zoom = zoom,
        worldUnitPx = worldUnitPx,
        vw = vw,
        vh = vh,
        transitioningSlotKey = transitioningSlotKey,
    )

    spriteCache.syncPinnedBooks(renderCache.onScreenBookIds)
    if (renderCache.pruneCounter++ % 8 == 0) {
        spriteCache.pruneInFlightOutside(renderCache.bufferedBookIds)
    }

    val shadows = spriteCache.shadows()
    var hasMissingOnScreen = false
    drawScope.drawIntoCanvas { canvas ->
        hasMissingOnScreen = renderSlotDrawsWithTargetedTopFade(
            native = canvas.nativeCanvas,
            vw = vw,
            vh = vh,
            renderCache = renderCache,
            spriteCache = spriteCache,
            shadows = shadows,
            nowNanos = nowNanos,
            isInspectionMode = isInspectionMode,
            activeTransition = activeTransition,
            paints = paints,
        )
    }

    if (!hasMissingOnScreen) {
        prefetchBufferSprites(renderCache, spriteCache)
    }
}

@Suppress("LongParameterList")
private fun collectVisibleSlotDraws(
    renderCache: RoamDrawEngineCache,
    roamState: BookshelfRoamState,
    camX: Float,
    camY: Float,
    zoom: Float,
    worldUnitPx: Float,
    vw: Float,
    vh: Float,
    transitioningSlotKey: Long,
) {
    val wave = roamState.shuffleWaveProgress
    val pressedKey = roamState.pressedSlotKey
    val pressProgress = roamState.pressFeedbackProgress
    val spotlightKey = roamState.spotlightVisualSlotKey
    val spotlightBoost = roamState.spotlightBoostProgress
    val halfViewW = vw * 0.5f
    val halfViewH = vh * 0.5f
    val halfDiagPx = max(1f, hypot(halfViewW, halfViewH))
    val scaledUnitPx = worldUnitPx * zoom

    val bufferedBookIds = renderCache.bufferedBookIds
    bufferedBookIds.clear()
    val onScreenBookIds = renderCache.onScreenBookIds
    onScreenBookIds.clear()
    val frameDraws = renderCache.frameDraws
    frameDraws.clear()

    var spotlightItem: RoamComputedSlotDraw? = null
    var transitioningItem: RoamComputedSlotDraw? = null
    var drawPoolIdx = 0

    for (b in 0 until renderCache.orderedBuckets.size) {
        val bucket = renderCache.orderedBuckets[b]
        for (i in 0 until bucket.size) {
            val slot = bucket[i]
            bufferedBookIds.add(slot.book.id)
            val isSpotlight = slot.stableSlotKey == spotlightKey && spotlightBoost > MIN_SPOTLIGHT_BOOST
            val isTransitioning = slot.stableSlotKey == transitioningSlotKey
            val item = renderCache.obtainDrawItem(drawPoolIdx++)
            val visible = computeSlotScreenDraw(
                out = item,
                slot = slot,
                camX = camX,
                camY = camY,
                zoom = zoom,
                worldUnitPx = worldUnitPx,
                scaledUnitPx = scaledUnitPx,
                halfViewW = halfViewW,
                halfViewH = halfViewH,
                halfDiagPx = halfDiagPx,
                viewportW = vw,
                viewportH = vh,
                wave = wave,
                isPressed = slot.stableSlotKey == pressedKey,
                pressProgress = pressProgress,
                spotlightBoost = if (isSpotlight) spotlightBoost else 0f,
                isTransitioning = isTransitioning,
            )
            if (!visible) continue
            onScreenBookIds.add(slot.book.id)
            when {
                isTransitioning -> transitioningItem = item
                isSpotlight -> spotlightItem = item
                else -> frameDraws.add(item)
            }
        }
    }
    if (spotlightItem != null) frameDraws.add(spotlightItem)
    if (transitioningItem != null) frameDraws.add(transitioningItem)
}

@Suppress("LongParameterList")
private fun renderSlotDrawsWithTargetedTopFade(
    native: android.graphics.Canvas,
    vw: Float,
    vh: Float,
    renderCache: RoamDrawEngineCache,
    spriteCache: RoamCoverSpriteCache,
    shadows: RoamShadowTextures?,
    nowNanos: Long,
    isInspectionMode: Boolean,
    activeTransition: com.dollchestra.aperire.ui.navigation.ActiveCoverTransition?,
    paints: RoamCanvasPaints,
): Boolean {
    val frameDraws = renderCache.frameDraws
    val topStripDraws = renderCache.topStripDraws
    topStripDraws.clear()
    val fadeEndPx = paints.fadeEndPx
    val topFadePaint = paints.topFadePaint
    val hasTopFade = fadeEndPx > 0f && topFadePaint != null
    var hasMissingOnScreen = false

    // Pass 1：主帧缓冲直接绘制全部位于顶缘溶解线以下的区域（零离屏 FBO）。
    val mainSave = if (hasTopFade) {
        native.save().also { native.clipRect(0f, fadeEndPx, vw, vh) }
    } else {
        -1
    }
    for (i in 0 until frameDraws.size) {
        val item = frameDraws[i]
        if (hasTopFade && item.minScreenY < fadeEndPx) {
            topStripDraws.add(item)
        }
        if (!hasTopFade || item.maxScreenY > fadeEndPx) {
            val ready = drawSingleBookSlot(
                native = native,
                item = item,
                spriteCache = spriteCache,
                shadows = shadows,
                nowNanos = nowNanos,
                isInspectionMode = isInspectionMode,
                activeTransition = activeTransition,
                paints = paints,
                destRect = renderCache.tempRectF,
                shadowRect = renderCache.tempShadowRectF,
            )
            hasMissingOnScreen = hasMissingOnScreen || !ready
        }
    }
    if (mainSave >= 0) {
        native.restoreToCount(mainSave)
    }

    // Pass 2：仅当存在跨越顶缘溶解区的少数书本时，在顶部窄条执行局部 saveLayer + DstOut。
    if (hasTopFade && topStripDraws.isNotEmpty()) {
        val layerSave = native.saveLayer(0f, 0f, vw, fadeEndPx, null)
        native.clipRect(0f, 0f, vw, fadeEndPx)
        for (i in 0 until topStripDraws.size) {
            val ready = drawSingleBookSlot(
                native = native,
                item = topStripDraws[i],
                spriteCache = spriteCache,
                shadows = shadows,
                nowNanos = nowNanos,
                isInspectionMode = isInspectionMode,
                activeTransition = activeTransition,
                paints = paints,
                destRect = renderCache.tempRectF,
                shadowRect = renderCache.tempShadowRectF,
            )
            hasMissingOnScreen = hasMissingOnScreen || !ready
        }
        native.drawRect(0f, 0f, vw, fadeEndPx, topFadePaint)
        native.restoreToCount(layerSave)
    }
    return hasMissingOnScreen
}

private fun prefetchBufferSprites(
    renderCache: RoamDrawEngineCache,
    spriteCache: RoamCoverSpriteCache,
) {
    if (!spriteCache.hasPrefetchHeadroom()) return
    val onScreenIds = renderCache.onScreenBookIds
    for (b in 0 until renderCache.orderedBuckets.size) {
        val bucket = renderCache.orderedBuckets[b]
        for (i in 0 until bucket.size) {
            val book = bucket[i].book
            if (book.id in onScreenIds) continue
            if (!spriteCache.prefetchIfHeadroom(book)) return
        }
    }
}

private class RoamCoordinatesRef {
    var coordinates: LayoutCoordinates? = null
}

private class RoamComputedSlotDraw {
    lateinit var slot: RoamBookSlot
    var screenCenterX: Float = 0f
    var screenCenterY: Float = 0f
    var drawWidthPx: Float = 0f
    var drawHeightPx: Float = 0f
    var rotationDeg: Float = 0f
    var spotlightBoost: Float = 0f
    var isTransitioning: Boolean = false
    var minScreenY: Float = 0f
    var maxScreenY: Float = 0f
}

private class RoamDrawEngineCache {
    private var lastField: RoamSpatialField? = null
    private var lastQx: Int = Int.MIN_VALUE
    private var lastQy: Int = Int.MIN_VALUE
    private var lastQz: Int = Int.MIN_VALUE
    private var lastViewportSize: IntSize = IntSize.Zero
    private var lastWorldUnitPx: Float = -1f

    val farSlots = ArrayList<RoamBookSlot>(32)
    val midSlots = ArrayList<RoamBookSlot>(32)
    val nearSlots = ArrayList<RoamBookSlot>(32)
    val orderedBuckets: Array<ArrayList<RoamBookSlot>> = arrayOf(farSlots, midSlots, nearSlots)

    val bufferedBookIds = HashSet<Long>(128)
    val onScreenBookIds = HashSet<Long>(96)
    val frameDraws = ArrayList<RoamComputedSlotDraw>(96)
    val topStripDraws = ArrayList<RoamComputedSlotDraw>(16)
    private val drawItemPool = ArrayList<RoamComputedSlotDraw>(96)

    val tempRectF = RectF()
    val tempShadowRectF = RectF()
    var pruneCounter: Int = 0

    fun obtainDrawItem(index: Int): RoamComputedSlotDraw {
        while (drawItemPool.size <= index) {
            drawItemPool.add(RoamComputedSlotDraw())
        }
        return drawItemPool[index]
    }

    fun ensureBuckets(
        spatialField: RoamSpatialField,
        camX: Float,
        camY: Float,
        zoom: Float,
        viewportSize: IntSize,
        worldUnitPx: Float,
    ) {
        val chunk = quantizeRoamViewportChunk(Offset(camX, camY), zoom)
        if (matchesCachedChunk(spatialField, chunk, viewportSize, worldUnitPx)) return
        lastField = spatialField
        lastQx = chunk.qx
        lastQy = chunk.qy
        lastQz = chunk.qz
        lastViewportSize = viewportSize
        lastWorldUnitPx = worldUnitPx

        farSlots.clear()
        midSlots.clear()
        nearSlots.clear()

        val slots = queryChunkVisibleSlots(
            spatialField = spatialField,
            chunk = chunk,
            viewportSize = viewportSize,
            worldUnitPx = worldUnitPx,
        )
        for (i in 0 until slots.size) {
            val slot = slots[i]
            when (slot.depthLayer) {
                RoamDepthLayer.Far -> farSlots.add(slot)
                RoamDepthLayer.Mid -> midSlots.add(slot)
                RoamDepthLayer.Near -> nearSlots.add(slot)
            }
        }
    }

    private fun matchesCachedChunk(
        spatialField: RoamSpatialField,
        chunk: RoamViewportChunk,
        viewportSize: IntSize,
        worldUnitPx: Float,
    ): Boolean {
        val sameChunk = lastQx == chunk.qx && lastQy == chunk.qy && lastQz == chunk.qz
        val sameEnv = lastField === spatialField && lastViewportSize == viewportSize && lastWorldUnitPx == worldUnitPx
        return sameChunk && sameEnv
    }
}

@Suppress("LongParameterList")
private fun computeSlotScreenDraw(
    out: RoamComputedSlotDraw,
    slot: RoamBookSlot,
    camX: Float,
    camY: Float,
    zoom: Float,
    worldUnitPx: Float,
    scaledUnitPx: Float,
    halfViewW: Float,
    halfViewH: Float,
    halfDiagPx: Float,
    viewportW: Float,
    viewportH: Float,
    wave: Float,
    isPressed: Boolean,
    pressProgress: Float,
    spotlightBoost: Float,
    isTransitioning: Boolean,
): Boolean {
    val relWorldX = slot.worldCenterX - camX
    val relWorldY = slot.worldCenterY - camY
    val parallax = slot.depthLayer.parallaxFactor
    val screenCenterX = halfViewW + relWorldX * scaledUnitPx * parallax
    val screenCenterY = halfViewH + relWorldY * scaledUnitPx * parallax

    val dxCenter = screenCenterX - halfViewW
    val dyCenter = screenCenterY - halfViewH
    val distFromCenterPx = sqrt(dxCenter * dxCenter + dyCenter * dyCenter)
    val normalizedEdge = (distFromCenterPx / halfDiagPx).coerceIn(0f, 1f)
    val opticalScale = lerp(CENTER_FOCUS_MAX_SCALE, EDGE_FOCUS_MIN_SCALE, normalizedEdge * normalizedEdge)

    val waveScale = if (wave < 0.999f) {
        val stagger = min(0.32f, normalizedEdge * 0.28f)
        val localProgress = ((wave - stagger) / (1f - stagger)).coerceIn(0f, 1f)
        lerp(SHUFFLE_STAGGER_MIN_SCALE, 1f, localProgress)
    } else {
        1f
    }

    val pressScale = if (isPressed && pressProgress > 0.001f) {
        lerp(1f, PRESSED_SLOT_SCALE, pressProgress)
    } else {
        1f
    }
    val spotlightScale = if (spotlightBoost > 0.001f) {
        lerp(1f, SPOTLIGHT_EXTRA_SCALE, spotlightBoost)
    } else {
        1f
    }

    val baseWidthPx = worldUnitPx * slot.scaleTier.scale
    val baseHeightPx = baseWidthPx / BUNKOBON_ASPECT_RATIO
    val finalScale = zoom * opticalScale * waveScale * spotlightScale * pressScale
    val drawW = baseWidthPx * finalScale
    val drawH = baseHeightPx * finalScale

    val tiltDamp = 1f - spotlightBoost * 0.85f
    val rotationDeg = slot.rotationDegrees * tiltDamp

    // 旋转与阴影外扩后的保守屏幕包围盒用于快速视锥裁剪与顶缘溶解区判定。
    val halfExtentX = drawW * 0.62f + 16f
    val halfExtentY = drawH * 0.62f + 20f
    val minX = screenCenterX - halfExtentX
    val maxX = screenCenterX + halfExtentX
    val minY = screenCenterY - halfExtentY
    val maxY = screenCenterY + halfExtentY
    val outX = maxX <= 0f || minX >= viewportW
    val outY = maxY <= 0f || minY >= viewportH
    if (outX || outY) return false

    out.slot = slot
    out.screenCenterX = screenCenterX
    out.screenCenterY = screenCenterY
    out.drawWidthPx = drawW
    out.drawHeightPx = drawH
    out.rotationDeg = if (abs(rotationDeg) > MIN_SLOT_ROTATION_DEG) rotationDeg else 0f
    out.spotlightBoost = spotlightBoost
    out.isTransitioning = isTransitioning
    out.minScreenY = minY
    out.maxScreenY = maxY
    return true
}

@Suppress("LongParameterList")
private fun drawSingleBookSlot(
    native: android.graphics.Canvas,
    item: RoamComputedSlotDraw,
    spriteCache: RoamCoverSpriteCache,
    shadows: RoamShadowTextures?,
    nowNanos: Long,
    isInspectionMode: Boolean,
    activeTransition: com.dollchestra.aperire.ui.navigation.ActiveCoverTransition?,
    paints: RoamCanvasPaints,
    destRect: RectF,
    shadowRect: RectF,
): Boolean {
    val hideFace = item.isTransitioning && activeTransition?.hideSourceFaceProvider?.invoke() == true
    val baseAlpha = if (item.isTransitioning && activeTransition != null) {
        activeTransition.baseAlphaProvider().coerceIn(0f, 1f)
    } else {
        1f
    }
    if (hideFace && baseAlpha <= 0.001f) return true

    val halfW = item.drawWidthPx * 0.5f
    val halfH = item.drawHeightPx * 0.5f
    destRect.set(-halfW, -halfH, halfW, halfH)

    native.save()
    native.translate(item.screenCenterX, item.screenCenterY)
    if (item.rotationDeg != 0f) {
        native.rotate(item.rotationDeg)
    }

    if (item.spotlightBoost > 0.01f && !hideFace) {
        paints.haloPaint.alpha = (item.spotlightBoost * 255f).roundToInt().coerceIn(0, 255)
        native.drawCircle(0f, 0f, paints.haloRadiusPx, paints.haloPaint)
        drawSpotlightOrbitingMotes(
            native = native,
            halfW = halfW,
            halfH = halfH,
            boost = item.spotlightBoost,
            nowNanos = nowNanos,
            isInspectionMode = isInspectionMode,
            paints = paints,
        )
    }

    if (shadows != null && baseAlpha > 0.005f) {
        drawSlotShadow(native, item, shadows, baseAlpha, halfW, halfH, paints.shadowPaint, shadowRect)
    }

    val coverReady = if (!hideFace) {
        drawSlotCoverFace(native, item, spriteCache, nowNanos, isInspectionMode, baseAlpha, paints, destRect)
    } else {
        true
    }

    native.restore()
    return coverReady
}

private fun drawSpotlightOrbitingMotes(
    native: android.graphics.Canvas,
    halfW: Float,
    halfH: Float,
    boost: Float,
    nowNanos: Long,
    isInspectionMode: Boolean,
    paints: RoamCanvasPaints,
) {
    val timeSec = if (isInspectionMode) 1.2f else ((nowNanos / 1_000_000_000.0) % 600.0).toFloat()
    val orbitRx = halfW * (1.16f + 0.16f * boost)
    val orbitRy = halfH * (1.12f + 0.14f * boost)
    val baseRadius = paints.spotlightMoteRadiusPx * (0.72f + 0.28f * boost)

    for (i in 0 until 5) {
        val phase = i * 1.256637f
        val angle = phase + timeSec * (0.28f + (i % 2) * 0.08f)
        val radialBreath = 0.92f + 0.12f * sin(timeSec * 1.1f + phase * 1.7f)
        val mx = cos(angle) * orbitRx * radialBreath
        val my = sin(angle) * orbitRy * radialBreath
        val twinkle = (0.48f + 0.52f * sin(timeSec * 1.9f + phase * 2.3f)) * boost
        val glowAlpha = (twinkle * 0.44f * 255f).roundToInt().coerceIn(0, 255)
        val coreAlpha = (twinkle * 0.88f * 255f).roundToInt().coerceIn(0, 255)
        val r = baseRadius * (0.75f + (i % 3) * 0.18f)

        paints.spotlightMoteGlowPaint.alpha = glowAlpha
        native.drawCircle(mx, my, r * 2.4f, paints.spotlightMoteGlowPaint)
        paints.spotlightMoteCorePaint.alpha = coreAlpha
        native.drawCircle(mx, my, r * 0.65f, paints.spotlightMoteCorePaint)
    }
}

@Suppress("LongParameterList")
private fun drawSlotShadow(
    native: android.graphics.Canvas,
    item: RoamComputedSlotDraw,
    shadows: RoamShadowTextures,
    baseAlpha: Float,
    halfW: Float,
    halfH: Float,
    shadowPaint: Paint,
    shadowRect: RectF,
) {
    val depthLayer = item.slot.depthLayer
    val isSpotlight = item.spotlightBoost > 0.01f
    val shadow = if (isSpotlight || depthLayer == RoamDepthLayer.Near) shadows.card else shadows.subtle
    val tierAlpha = when {
        isSpotlight -> 1f
        depthLayer == RoamDepthLayer.Far -> 0.65f
        depthLayer == RoamDepthLayer.Mid -> 0.92f
        else -> 0.85f
    }
    val finalShadowAlpha = (tierAlpha * baseAlpha * 255f).roundToInt().coerceIn(0, 255)
    if (finalShadowAlpha <= 0) return

    shadowPaint.alpha = finalShadowAlpha
    shadowRect.set(
        -halfW - item.drawWidthPx * shadow.bleedLeftFraction,
        -halfH - item.drawHeightPx * shadow.bleedTopFraction,
        halfW + item.drawWidthPx * shadow.bleedRightFraction,
        halfH + item.drawHeightPx * shadow.bleedBottomFraction,
    )
    native.drawBitmap(shadow.bitmap, null, shadowRect, shadowPaint)
}

@Suppress("LongParameterList")
private fun drawSlotCoverFace(
    native: android.graphics.Canvas,
    item: RoamComputedSlotDraw,
    spriteCache: RoamCoverSpriteCache,
    nowNanos: Long,
    isInspectionMode: Boolean,
    baseAlpha: Float,
    paints: RoamCanvasPaints,
    destRect: RectF,
): Boolean {
    val cornerPx = paints.placeholderCornerPx
    val sprite = spriteCache.ensureVisibleLoaded(item.slot.book)
    if (sprite != null) {
        val fadeAlpha = if (isInspectionMode || sprite.readyNanos == 0L) {
            1f
        } else {
            ((nowNanos - sprite.readyNanos).toFloat() / SPRITE_FADE_IN_NANOS.toFloat()).coerceIn(0f, 1f)
        }
        if (fadeAlpha < 0.999f) {
            paints.placeholderPaint.alpha = (0.72f * baseAlpha * 255f).roundToInt().coerceIn(0, 255)
            native.drawRoundRect(destRect, cornerPx, cornerPx, paints.placeholderPaint)
        }
        paints.bitmapPaint.alpha = (fadeAlpha * baseAlpha * 255f).roundToInt().coerceIn(0, 255)
        native.drawBitmap(sprite.bitmap, null, destRect, paints.bitmapPaint)
    } else {
        paints.placeholderPaint.alpha = (0.72f * baseAlpha * 255f).roundToInt().coerceIn(0, 255)
        native.drawRoundRect(destRect, cornerPx, cornerPx, paints.placeholderPaint)
    }

    if (item.spotlightBoost > 0.01f) {
        paints.borderPaint.alpha = (item.spotlightBoost * 0.45f * 255f).roundToInt().coerceIn(0, 255)
        native.drawRoundRect(destRect, cornerPx, cornerPx, paints.borderPaint)
    }
    return sprite != null
}

// endregion

// region 3. 精确数学命中测试、飞书源矩形计算与统一手势引擎

private fun hitTestRoamSlot(
    pointPx: Offset,
    spatialField: RoamSpatialField,
    roamState: BookshelfRoamState,
    viewportSize: IntSize,
    worldUnitPx: Float,
    renderCache: RoamDrawEngineCache,
): RoamBookSlot? {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || worldUnitPx <= 1f) return null
    val camX = roamState.cameraX
    val camY = roamState.cameraY
    val zoom = roamState.cameraZoom
    val wave = roamState.shuffleWaveProgress
    val spotlightKey = roamState.spotlightVisualSlotKey
    val spotlightBoost = roamState.spotlightBoostProgress
    renderCache.ensureBuckets(spatialField, camX, camY, zoom, viewportSize, worldUnitPx)

    val halfViewW = viewportSize.width * 0.5f
    val halfViewH = viewportSize.height * 0.5f
    val halfDiagPx = max(1f, hypot(halfViewW, halfViewH))
    val scaledUnitPx = worldUnitPx * zoom
    val probe = RoamComputedSlotDraw()

    // 先检查置顶定焦槽位，再按 Near -> Mid -> Far 反向 Z-Order 检查，保证与视觉遮挡严格一致。
    if (spotlightKey != ROAM_NO_SLOT_KEY && spotlightBoost > 0.01f) {
        val spotlightSlot = findSlotByKey(renderCache, spotlightKey)
        if (spotlightSlot != null && isPointInsideSlot(
                pointPx,
                probe,
                spotlightSlot,
                camX,
                camY,
                zoom,
                worldUnitPx,
                scaledUnitPx,
                halfViewW,
                halfViewH,
                halfDiagPx,
                viewportSize,
                wave,
                spotlightBoost,
            )
        ) {
            return spotlightSlot
        }
    }

    for (b in renderCache.orderedBuckets.lastIndex downTo 0) {
        val bucket = renderCache.orderedBuckets[b]
        for (i in bucket.lastIndex downTo 0) {
            val slot = bucket[i]
            if (isPointInsideSlot(
                    pointPx,
                    probe,
                    slot,
                    camX,
                    camY,
                    zoom,
                    worldUnitPx,
                    scaledUnitPx,
                    halfViewW,
                    halfViewH,
                    halfDiagPx,
                    viewportSize,
                    wave,
                    spotlightBoost = 0f,
                )
            ) {
                return slot
            }
        }
    }
    return null
}

private fun findSlotByKey(
    renderCache: RoamDrawEngineCache,
    slotKey: Long,
): RoamBookSlot? {
    for (b in renderCache.orderedBuckets.lastIndex downTo 0) {
        val bucket = renderCache.orderedBuckets[b]
        for (i in bucket.lastIndex downTo 0) {
            val slot = bucket[i]
            if (slot.stableSlotKey == slotKey) return slot
        }
    }
    return null
}

@Suppress("LongParameterList")
private fun isPointInsideSlot(
    pointPx: Offset,
    probe: RoamComputedSlotDraw,
    slot: RoamBookSlot,
    camX: Float,
    camY: Float,
    zoom: Float,
    worldUnitPx: Float,
    scaledUnitPx: Float,
    halfViewW: Float,
    halfViewH: Float,
    halfDiagPx: Float,
    viewportSize: IntSize,
    wave: Float,
    spotlightBoost: Float,
): Boolean {
    val visible = computeSlotScreenDraw(
        out = probe,
        slot = slot,
        camX = camX,
        camY = camY,
        zoom = zoom,
        worldUnitPx = worldUnitPx,
        scaledUnitPx = scaledUnitPx,
        halfViewW = halfViewW,
        halfViewH = halfViewH,
        halfDiagPx = halfDiagPx,
        viewportW = viewportSize.width.toFloat(),
        viewportH = viewportSize.height.toFloat(),
        wave = wave,
        isPressed = false,
        pressProgress = 0f,
        spotlightBoost = spotlightBoost,
        isTransitioning = false,
    )
    if (!visible) return false

    val dx = pointPx.x - probe.screenCenterX
    val dy = pointPx.y - probe.screenCenterY
    val rad = -probe.rotationDeg * DEG_TO_RAD
    val cosA = cos(rad)
    val sinA = sin(rad)
    val localX = dx * cosA - dy * sinA
    val localY = dx * sinA + dy * cosA
    return abs(localX) <= probe.drawWidthPx * 0.5f && abs(localY) <= probe.drawHeightPx * 0.5f
}

@Suppress("LongParameterList")
private fun resolvePrimarySlotKeyForBook(
    renderCache: RoamDrawEngineCache,
    spatialField: RoamSpatialField,
    camX: Float,
    camY: Float,
    zoom: Float,
    viewportSize: IntSize,
    worldUnitPx: Float,
    bookId: Long,
    lastTappedSlotKey: Long?,
): Long {
    renderCache.ensureBuckets(spatialField, camX, camY, zoom, viewportSize, worldUnitPx)
    var bestKey = ROAM_NO_SLOT_KEY
    var bestDistSq = Float.POSITIVE_INFINITY
    for (b in 0 until renderCache.orderedBuckets.size) {
        val bucket = renderCache.orderedBuckets[b]
        for (i in 0 until bucket.size) {
            val slot = bucket[i]
            if (slot.book.id != bookId) continue
            if (slot.stableSlotKey == lastTappedSlotKey) return slot.stableSlotKey
            val dx = slot.worldCenterX - camX
            val dy = slot.worldCenterY - camY
            val distSq = dx * dx + dy * dy
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestKey = slot.stableSlotKey
            }
        }
    }
    return bestKey
}

@Suppress("LongParameterList")
private fun resolveRoamCoverFlightSource(
    bookId: Long,
    coordinator: com.dollchestra.aperire.ui.navigation.CoverFlightCoordinator,
    canvasCoordinates: LayoutCoordinates?,
    spriteConfig: RoamSpriteConfig,
    spriteCache: RoamCoverSpriteCache,
    spatialField: RoamSpatialField,
    roamState: BookshelfRoamState,
    viewportSize: IntSize,
    worldUnitPx: Float,
    renderCache: RoamDrawEngineCache,
): CoverFlightSource? {
    val root = coordinator.stageRootCoordinates ?: return null
    val canvasCoords = canvasCoordinates ?: return null
    if (!root.isAttached || !canvasCoords.isAttached) return null
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || worldUnitPx <= 1f) return null

    val camX = roamState.cameraX
    val camY = roamState.cameraY
    val zoom = roamState.cameraZoom
    val targetKey = resolvePrimarySlotKeyForBook(
        renderCache = renderCache,
        spatialField = spatialField,
        camX = camX,
        camY = camY,
        zoom = zoom,
        viewportSize = viewportSize,
        worldUnitPx = worldUnitPx,
        bookId = bookId,
        lastTappedSlotKey = roamState.lastTappedSlotKey,
    )
    if (targetKey == ROAM_NO_SLOT_KEY) return null

    val slot = findSlotByKey(renderCache, targetKey) ?: return null
    val isSpotlight = targetKey == roamState.spotlightVisualSlotKey && roamState.spotlightBoostProgress > MIN_SPOTLIGHT_BOOST
    val halfViewW = viewportSize.width * 0.5f
    val halfViewH = viewportSize.height * 0.5f
    val halfDiagPx = max(1f, hypot(halfViewW, halfViewH))
    val scaledUnitPx = worldUnitPx * zoom
    val probe = RoamComputedSlotDraw()
    val visible = computeSlotScreenDraw(
        out = probe,
        slot = slot,
        camX = camX,
        camY = camY,
        zoom = zoom,
        worldUnitPx = worldUnitPx,
        scaledUnitPx = scaledUnitPx,
        halfViewW = halfViewW,
        halfViewH = halfViewH,
        halfDiagPx = halfDiagPx,
        viewportW = viewportSize.width.toFloat(),
        viewportH = viewportSize.height.toFloat(),
        wave = roamState.shuffleWaveProgress,
        isPressed = targetKey == roamState.pressedSlotKey,
        pressProgress = roamState.pressFeedbackProgress,
        spotlightBoost = if (isSpotlight) roamState.spotlightBoostProgress else 0f,
        isTransitioning = true,
    )
    if (!visible) return null
    val canvasOriginInRoot = root.localPositionOf(canvasCoords, Offset.Zero)
    val halfW = probe.drawWidthPx * 0.5f
    val halfH = probe.drawHeightPx * 0.5f
    val left = canvasOriginInRoot.x + probe.screenCenterX - halfW
    val top = canvasOriginInRoot.y + probe.screenCenterY - halfH
    return CoverFlightSource(
        rect = Rect(left, top, left + probe.drawWidthPx, top + probe.drawHeightPx),
        hasPageBlock = spriteConfig.skeuomorphic,
        rotationZ = probe.rotationDeg,
        sprite = CoverFlightSprite(
            size = IntSize(spriteConfig.spriteWidthPx, spriteConfig.spriteHeightPx),
            faceSize = spriteConfig.faceSize,
            image = spriteCache.getCached(slot.book)?.bitmap?.asImageBitmap(),
        ),
    )
}

private class RoamGestureTracker(
    val touchSlop: Float,
    val velocityTracker: VelocityTracker = VelocityTracker(),
) {
    var totalDelta: Offset = Offset.Zero
    var isDragging: Boolean = false
    var isMultiTouch: Boolean = false
    var hasEverBeenMultiTouch: Boolean = false
    var longPressFired: Boolean = false
    var pressedSlot: RoamBookSlot? = null
    var longPressJob: Job? = null
    var activeSinglePointerId: PointerId? = null
    var singlePointerSinceUptimeMs: Long = 0L
    var lastEventUptimeMs: Long = 0L
    var lastFocalFromCenterPx: Offset = Offset.Zero

    fun cancelLongPress(roamState: BookshelfRoamState) {
        longPressJob?.cancel()
        longPressJob = null
        if (pressedSlot != null) {
            roamState.setPressedSlot(null)
        }
    }
}

@Suppress("LongParameterList")
private fun Modifier.roamCanvasGesture(
    roamState: BookshelfRoamState,
    canopyState: AperireCanopyAtmosphereState,
    scope: CoroutineScope,
    spatialFieldProvider: () -> RoamSpatialField,
    renderCache: RoamDrawEngineCache,
    worldUnitPxProvider: () -> Float,
    viewportSizeProvider: () -> IntSize,
    viewportMetricsProvider: () -> RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
    onZoomBoundaryCrossed: () -> Unit,
    onSlotClick: (RoamBookSlot) -> Unit,
    onSlotLongClick: (RoamBookSlot) -> Unit,
): Modifier = pointerInput(roamState) {
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)

        val caughtActiveMotion = roamState.stopMotionOnTouch()
        val tracker = RoamGestureTracker(touchSlop = touchSlop).apply {
            activeSinglePointerId = down.id
            singlePointerSinceUptimeMs = down.uptimeMillis
            lastEventUptimeMs = down.uptimeMillis
        }
        tracker.velocityTracker.addPointerInputChange(down)

        if (!caughtActiveMotion) {
            val hitSlot = hitTestRoamSlot(
                pointPx = down.position,
                spatialField = spatialFieldProvider(),
                roamState = roamState,
                viewportSize = viewportSizeProvider(),
                worldUnitPx = worldUnitPxProvider(),
                renderCache = renderCache,
            )
            tracker.pressedSlot = hitSlot
            if (hitSlot != null) {
                roamState.setPressedSlot(hitSlot.stableSlotKey)
                tracker.longPressJob = scope.launch {
                    delay(longPressTimeoutMs)
                    if (!tracker.isDragging && !tracker.hasEverBeenMultiTouch) {
                        tracker.longPressFired = true
                        roamState.setPressedSlot(null)
                        onSlotLongClick(hitSlot)
                    }
                }
            }
        }

        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val pressedChanges = event.changes.filter { it.pressed }
                if (pressedChanges.isEmpty()) {
                    handleRoamPointerRelease(
                        event = event,
                        tracker = tracker,
                        caughtActiveMotion = caughtActiveMotion,
                        roamState = roamState,
                        worldUnitPx = worldUnitPxProvider(),
                        worldBounds = spatialFieldProvider().worldBounds,
                        viewportMetrics = viewportMetricsProvider(),
                        onDragStartClearFocus = onDragStartClearFocus,
                        onSlotClick = onSlotClick,
                    )
                    break
                }

                if (tracker.longPressFired) {
                    event.changes.forEach { it.consume() }
                } else {
                    if (pressedChanges.size >= 2) {
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (centroid != Offset.Unspecified) {
                            canopyState.onTouchWake(centroid, event.calculatePan())
                        }
                    } else {
                        val lead = pressedChanges[0]
                        canopyState.onTouchWake(lead.position, lead.positionChange())
                    }
                    dispatchRoamActivePointers(
                        event = event,
                        pressedChanges = pressedChanges,
                        tracker = tracker,
                        roamState = roamState,
                        worldUnitPx = worldUnitPxProvider(),
                        viewportSize = viewportSizeProvider(),
                        worldBounds = spatialFieldProvider().worldBounds,
                        viewportMetrics = viewportMetricsProvider(),
                        onDragStartClearFocus = onDragStartClearFocus,
                        onZoomBoundaryCrossed = onZoomBoundaryCrossed,
                    )
                }
            }
        } finally {
            canopyState.endTouchWake()
            tracker.cancelLongPress(roamState)
        }
    }
}

@Suppress("LongParameterList")
private fun handleRoamPointerRelease(
    event: PointerEvent,
    tracker: RoamGestureTracker,
    caughtActiveMotion: Boolean,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
    onSlotClick: (RoamBookSlot) -> Unit,
) {
    val releasedSingle = event.changes.firstOrNull { it.id == tracker.activeSinglePointerId }
    if (releasedSingle != null && !tracker.isMultiTouch && !tracker.longPressFired) {
        tracker.velocityTracker.addPointerInputChange(releasedSingle)
        val upDelta = releasedSingle.positionChange()
        if (upDelta != Offset.Zero) {
            applySingleReleaseDelta(
                upDelta = upDelta,
                tracker = tracker,
                roamState = roamState,
                worldUnitPx = worldUnitPx,
                worldBounds = worldBounds,
                viewportMetrics = viewportMetrics,
                onDragStartClearFocus = onDragStartClearFocus,
            )
        }
    }
    tracker.cancelLongPress(roamState)
    val upUptimeMs = event.changes.maxOfOrNull { it.uptimeMillis } ?: tracker.lastEventUptimeMs
    finishRoamPointerGesture(
        tracker = tracker,
        upUptimeMs = upUptimeMs,
        caughtActiveMotion = caughtActiveMotion,
        roamState = roamState,
        worldUnitPx = worldUnitPx,
        worldBounds = worldBounds,
        viewportMetrics = viewportMetrics,
        onSlotClick = onSlotClick,
    )
}

@Suppress("LongParameterList")
private fun applySingleReleaseDelta(
    upDelta: Offset,
    tracker: RoamGestureTracker,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
) {
    if (tracker.isDragging || tracker.hasEverBeenMultiTouch) {
        roamState.onPanDelta(upDelta, worldUnitPx, worldBounds, viewportMetrics)
        return
    }
    tracker.totalDelta += upDelta
    if (hypot(tracker.totalDelta.x, tracker.totalDelta.y) > tracker.touchSlop) {
        tracker.cancelLongPress(roamState)
        tracker.isDragging = true
        onDragStartClearFocus()
        roamState.onDragStarted()
        roamState.onPanDelta(tracker.totalDelta, worldUnitPx, worldBounds, viewportMetrics)
    }
}

@Suppress("LongParameterList")
private fun dispatchRoamActivePointers(
    event: PointerEvent,
    pressedChanges: List<PointerInputChange>,
    tracker: RoamGestureTracker,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    viewportSize: IntSize,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
    onDragStartClearFocus: () -> Unit,
    onZoomBoundaryCrossed: () -> Unit,
) {
    if (pressedChanges.size >= 2) {
        tracker.cancelLongPress(roamState)
        advanceRoamMultiTouch(
            event = event,
            tracker = tracker,
            roamState = roamState,
            worldUnitPx = worldUnitPx,
            viewportSize = viewportSize,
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

@Suppress("LongParameterList")
private fun finishRoamPointerGesture(
    tracker: RoamGestureTracker,
    upUptimeMs: Long,
    caughtActiveMotion: Boolean,
    roamState: BookshelfRoamState,
    worldUnitPx: Float,
    worldBounds: RoamWorldBounds?,
    viewportMetrics: RoamViewportMetrics,
    onSlotClick: (RoamBookSlot) -> Unit,
) {
    if (tracker.longPressFired) return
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
    } else {
        val tappedSlot = tracker.pressedSlot
        if (tappedSlot != null) {
            onSlotClick(tappedSlot)
        } else {
            roamState.toggleDockVisibility()
        }
    }
}

@Suppress("LongParameterList")
private fun advanceRoamMultiTouch(
    event: PointerEvent,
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
    change: PointerInputChange,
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
        tracker.cancelLongPress(roamState)
        tracker.isDragging = true
        onDragStartClearFocus()
        roamState.onDragStarted()
        roamState.onPanDelta(tracker.totalDelta, worldUnitPx, worldBounds, viewportMetrics)
        change.consume()
    }
}

// endregion

// region 4. 空态占位、偶遇浮标与预览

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
private fun RoamSpotlightTagOverlay(
    spotlight: RoamSpotlight?,
    readingProgressMap: Map<Long, ReadingProgress>,
    accentPair: ExpressiveAccentPair,
    celestial: CelestialLightState,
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
        val author = rememberFormattedCreatorList(target.book.authors).orEmpty()

        Surface(
            onClick = { onOpenBook(target.book) },
            shape = ExpressiveShapes.large,
            color = colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            border = BorderStroke(
                width = 0.75.dp,
                color = lerpColor(
                    colorScheme.outlineVariant,
                    accentPair.onContainer,
                    0.26f,
                ).copy(alpha = if (isDark) 0.34f else 0.24f),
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
                    val lightX = lerp(size.width * 0.14f, size.width * 0.86f, celestial.sourceAnchorX)
                    val glowOrigin = Offset(lightX, size.height * 0.18f)
                    val glowRadius = size.maxDimension * 0.68f
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(
                            accentPair.container.copy(alpha = if (isDark) 0.34f else 0.44f),
                            Color.Transparent,
                        ),
                        center = glowOrigin,
                        radius = glowRadius,
                    )
                    val emblemCenter = Offset(28.dp.toPx(), size.height * 0.50f)
                    val emblemSize = 21.dp.toPx()
                    val emblemFillPath = Path()
                    val emblemOutlinePath = Path()
                    val emblemVeinPath = Path()
                    val emblemDots = mutableListOf<Pair<Offset, Float>>()
                    when (celestial.timeOfDay) {
                        ReadingTimeOfDay.Dawn -> {
                            appendGinkgoLeaf(
                                origin = Offset(emblemCenter.x - emblemSize * 0.44f, emblemCenter.y + emblemSize * 0.38f),
                                sizePx = emblemSize * 1.18f,
                                angleDeg = -34f,
                                washPath = emblemFillPath,
                                outlinePath = emblemOutlinePath,
                                veinPath = emblemVeinPath,
                            )
                        }
                        ReadingTimeOfDay.Day -> {
                            val base = Offset(emblemCenter.x - emblemSize * 0.46f, emblemCenter.y + emblemSize * 0.28f)
                            appendBambooLeaf(
                                origin = base,
                                lengthPx = emblemSize * 1.24f,
                                widthPx = emblemSize * 0.22f,
                                angleDeg = -40f,
                                curveSign = 1f,
                                washPath = emblemFillPath,
                                outlinePath = emblemOutlinePath,
                                veinPath = emblemVeinPath,
                            )
                            appendBambooLeaf(
                                origin = Offset(base.x + emblemSize * 0.12f, base.y + emblemSize * 0.06f),
                                lengthPx = emblemSize * 0.96f,
                                widthPx = emblemSize * 0.19f,
                                angleDeg = -10f,
                                curveSign = -1f,
                                washPath = emblemFillPath,
                                outlinePath = emblemOutlinePath,
                                veinPath = emblemVeinPath,
                            )
                        }
                        ReadingTimeOfDay.Dusk -> {
                            appendMapleLeaf(
                                origin = Offset(emblemCenter.x - emblemSize * 0.10f, emblemCenter.y + emblemSize * 0.14f),
                                radiusPx = emblemSize * 0.92f,
                                angleDeg = -64f,
                                washPath = emblemFillPath,
                                outlinePath = emblemOutlinePath,
                                veinPath = emblemVeinPath,
                            )
                        }
                        ReadingTimeOfDay.Night -> {
                            appendKikyoBlossom(
                                center = emblemCenter,
                                radiusPx = emblemSize * 0.94f,
                                rotationDeg = -18f,
                                washPath = emblemFillPath,
                                outlinePath = emblemOutlinePath,
                                veinPath = emblemVeinPath,
                                accentDots = emblemDots,
                            )
                        }
                    }
                    val emblemFill = accentPair.container.copy(alpha = if (isDark) 0.54f else 0.72f)
                    val emblemStrokeColor = accentPair.onContainer.copy(alpha = if (isDark) 0.30f else 0.22f)
                    val emblemVeinColor = accentPair.onContainer.copy(alpha = if (isDark) 0.22f else 0.16f)
                    val emblemStroke = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round)
                    val emblemVeinStroke = Stroke(width = 0.55.dp.toPx(), cap = StrokeCap.Round)

                    onDrawBehind {
                        drawCircle(brush = glowBrush, radius = glowRadius, center = glowOrigin)
                        drawPath(path = emblemFillPath, color = emblemFill)
                        drawPath(path = emblemOutlinePath, color = emblemStrokeColor, style = emblemStroke)
                        drawPath(path = emblemVeinPath, color = emblemVeinColor, style = emblemVeinStroke)
                        for ((dotCenter, dotR) in emblemDots) {
                            drawCircle(color = emblemStrokeColor, radius = dotR, center = dotCenter)
                        }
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
private fun BookshelfRoamCanvasDawnPreview() {
    BookshelfRoamPreviewScene(timeOfDay = ReadingTimeOfDay.Dawn)
}

@Preview(showBackground = true, widthDp = 411, heightDp = 915)
@Composable
private fun BookshelfRoamCanvasPreview() {
    BookshelfRoamPreviewScene(timeOfDay = ReadingTimeOfDay.Day)
}

@Preview(showBackground = true, widthDp = 411, heightDp = 915)
@Composable
private fun BookshelfRoamCanvasDuskPreview() {
    BookshelfRoamPreviewScene(timeOfDay = ReadingTimeOfDay.Dusk)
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

// endregion
