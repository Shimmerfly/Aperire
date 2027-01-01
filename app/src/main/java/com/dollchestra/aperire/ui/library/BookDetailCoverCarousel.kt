package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.BookImageAnchorRegistry
import com.dollchestra.aperire.ui.components.book.bookCoverAnchorKey
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.FlatBookShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val COLLAPSE_HANDOFF_EPSILON = 0.001f

private object CarouselDefaults {
    val PageSpacing = 22.dp
    const val SideCoverMinScale = 0.78f
    const val SideCoverMinAlpha = 0.64f
    const val SideCoverTiltDegrees = 14f
    const val SideCoverCameraDistance = 14f
    val SideCoverDropOffset = 8.dp
    val SideCoverMaxBlur = 3.dp
    const val SideCoverBlurLevels = 6
    const val CollapseSideFadeEnd = 0.24f
    const val SnapPositionalThreshold = 0.35f

    const val MaxVisibleIndicatorSlots = 9
    val IndicatorRestDotSize = 5.dp
    val IndicatorScrubDotSize = 6.dp
    val IndicatorRestPillWidth = 18.dp
    val IndicatorScrubPillWidth = 22.dp
    val IndicatorRestSpacing = 6.dp
    val IndicatorScrubSpacing = 9.dp
    val IndicatorCapsuleHorizontalPadding = 16.dp
    val IndicatorCapsuleHeight = 26.dp
    val IndicatorTouchHeight = 40.dp
    val IndicatorMinScrubSpan = 110.dp
    val IndicatorMaxTouchWidth = 260.dp
    val IndicatorEdgeMargin = 36.dp
    const val ScrubHoldTimeoutMs = 140L
    val ScrubMinAnchorSpan = 20.dp
}

@Composable
internal fun rememberBookDetailCarouselFlingBehavior(
    pagerState: PagerState
): TargetedFlingBehavior = PagerDefaults.flingBehavior(
    state = pagerState,
    pagerSnapDistance = PagerSnapDistance.atMost(1),
    snapPositionalThreshold = CarouselDefaults.SnapPositionalThreshold
)

/**
 * Hero 区域同系列或同分组多卷纯封面轮播：居中主封面保持完整清晰度与投影，左右相邻卷次以轻微 3D 翻折与高斯景深微模糊呈现。
 * 一旦开始向上折叠（`collapseProgress > 0.001f`），相邻卷迅速向两侧淡出，主封面隐身并由顶层无裁剪单封面无缝接力飞入吸顶卡槽。
 */
@Composable
internal fun BookDetailCoverCarousel(
    carouselBooks: List<Book>,
    pagerState: PagerState,
    coverWidth: Dp,
    collapseProgress: () -> Float,
    canSwipeCarousel: Boolean,
    isPinnedInteractive: Boolean,
    isScrubbing: Boolean,
    imageAnchorRegistry: BookImageAnchorRegistry,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onOpenActiveCoverPreview: (Book) -> Unit,
    onRequestSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val initialWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
        .coerceAtMost(AdaptiveBreakpoints.EditorialContentMaxWidth)
    var containerWidthDp by remember(density) { mutableStateOf(initialWidthDp) }
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val heroCoverSizePx = remember(density, coverWidth) {
        resolveCoverTargetSizePx(coverWidth, density)
    }
    val latestPeekCover by rememberUpdatedState(onPeekCoverBitmap)
    val blurEffectLevels = rememberSideCoverBlurLevels(density)
    val flingBehavior = rememberBookDetailCarouselFlingBehavior(pagerState)
    val horizontalContentPadding = ((containerWidthDp - coverWidth) / 2f).coerceAtLeast(0.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                if (size.width > 0) {
                    val nextWidthDp = with(density) { size.width.toDp() }
                    if (nextWidthDp != containerWidthDp) {
                        containerWidthDp = nextWidthDp
                    }
                }
            }
    ) {
        HorizontalPager(
            state = pagerState,
            pageSize = PageSize.Fixed(coverWidth),
            contentPadding = PaddingValues(horizontal = horizontalContentPadding),
            pageSpacing = CarouselDefaults.PageSpacing,
            beyondViewportPageCount = 1,
            flingBehavior = flingBehavior,
            userScrollEnabled = canSwipeCarousel,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val pageBook = carouselBooks.getOrNull(page) ?: return@HorizontalPager
            BookDetailCoverCarouselPage(
                page = page,
                pageBook = pageBook,
                pagerState = pagerState,
                coverWidth = coverWidth,
                heroCoverSizePx = heroCoverSizePx,
                borderColor = borderColor,
                blurEffectLevels = blurEffectLevels,
                collapseProgress = collapseProgress,
                isPinnedInteractive = isPinnedInteractive,
                isScrubbing = isScrubbing,
                imageAnchorRegistry = imageAnchorRegistry,
                peekCoverProvider = { latestPeekCover?.invoke(pageBook.id) },
                onOpenActiveCoverPreview = { onOpenActiveCoverPreview(pageBook) },
                onRequestSelectPage = { onRequestSelectPage(page) }
            )
        }
    }
}

@Composable
private fun rememberSideCoverBlurLevels(
    density: androidx.compose.ui.unit.Density
): Array<BlurEffect?> = remember(density) {
    val maxBlurPx = with(density) { CarouselDefaults.SideCoverMaxBlur.toPx() }
    Array<BlurEffect?>(CarouselDefaults.SideCoverBlurLevels + 1) { level ->
        if (level == 0) {
            null
        } else {
            val radius = (maxBlurPx * level / CarouselDefaults.SideCoverBlurLevels).coerceAtLeast(0.5f)
            BlurEffect(radius, radius, TileMode.Clamp)
        }
    }
}

@Composable
private fun BookDetailCoverCarouselPage(
    page: Int,
    pageBook: Book,
    pagerState: PagerState,
    coverWidth: Dp,
    heroCoverSizePx: androidx.compose.ui.unit.IntSize,
    borderColor: Color,
    blurEffectLevels: Array<BlurEffect?>,
    collapseProgress: () -> Float,
    isPinnedInteractive: Boolean,
    isScrubbing: Boolean,
    imageAnchorRegistry: BookImageAnchorRegistry,
    peekCoverProvider: () -> ImageBitmap?,
    onOpenActiveCoverPreview: () -> Unit,
    onRequestSelectPage: () -> Unit
) {
    val isCurrentPage by remember(pagerState, page) {
        derivedStateOf { page == pagerState.currentPage }
    }
    val handedOffToSingleCover by remember(collapseProgress) {
        derivedStateOf { collapseProgress() > COLLAPSE_HANDOFF_EPSILON }
    }
    val coverAnchorKey = remember(pageBook.id) { bookCoverAnchorKey(pageBook.id) }
    val activeCoverTransition = LocalActiveCoverTransition.current
    var coverCoords by remember(pageBook.id) { mutableStateOf<LayoutCoordinates?>(null) }

    DisposableEffect(imageAnchorRegistry, coverAnchorKey) {
        onDispose {
            imageAnchorRegistry.unregister(coverAnchorKey, coverCoords)
        }
    }

    LaunchedEffect(isCurrentPage, isPinnedInteractive, isScrubbing, coverCoords, imageAnchorRegistry, coverAnchorKey) {
        val coords = coverCoords
        val canRegisterAnchor = isCurrentPage && !isPinnedInteractive && !isScrubbing
        if (canRegisterAnchor && coords?.isAttached == true) {
            imageAnchorRegistry.register(
                key = coverAnchorKey,
                coordinates = coords,
                shape = FlatBookShape,
                placeholderProvider = peekCoverProvider
            )
        } else {
            imageAnchorRegistry.unregister(coverAnchorKey, coords)
        }
    }

    Box(
        modifier = Modifier
            .width(coverWidth)
            .aspectRatio(BUNKOBON_ASPECT_RATIO)
            .graphicsLayer {
                val t = collapseProgress()
                val currentPage = pagerState.currentPage
                val pageOffset = (currentPage - page) + pagerState.currentPageOffsetFraction
                val absDist = abs(pageOffset).coerceIn(0f, 1f)
                val isActiveInDraw = page == currentPage
                val isHandedOffToFlyingLayer = isActiveInDraw && handedOffToSingleCover
                val isHiddenForViewerFlight = imageAnchorRegistry.activeHiddenKey == coverAnchorKey
                val isHiddenForCoverFlight = activeCoverTransition?.bookId == pageBook.id &&
                    activeCoverTransition.hideSourceFaceProvider()
                val sideCollapseFade = if (isActiveInDraw) {
                    1f
                } else {
                    1f - (t / CarouselDefaults.CollapseSideFadeEnd).coerceIn(0f, 1f)
                }

                val baseScale = lerp(1f, CarouselDefaults.SideCoverMinScale, absDist)
                val collapseScale = if (isActiveInDraw) 1f else lerp(0.84f, 1f, sideCollapseFade)
                val finalScale = baseScale * collapseScale
                val shadowStrength = lerp(1f, 0.2f, absDist) * sideCollapseFade

                alpha = if (isHandedOffToFlyingLayer || isHiddenForViewerFlight || isHiddenForCoverFlight) {
                    0f
                } else {
                    lerp(1f, CarouselDefaults.SideCoverMinAlpha, absDist) * sideCollapseFade
                }
                scaleX = finalScale
                scaleY = finalScale
                rotationY = pageOffset.coerceIn(-1.25f, 1.25f) * CarouselDefaults.SideCoverTiltDegrees
                cameraDistance = CarouselDefaults.SideCoverCameraDistance * this.density
                translationY = absDist * CarouselDefaults.SideCoverDropOffset.toPx()
                shadowElevation = 10.dp.toPx() * shadowStrength
                ambientShadowColor = Color.Black.copy(alpha = 0.24f * shadowStrength)
                spotShadowColor = Color.Black.copy(alpha = 0.38f * shadowStrength)
                shape = FlatBookShape
                clip = false
            }
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .onGloballyPositioned { coords ->
                    coverCoords = coords
                    if (isCurrentPage && !isPinnedInteractive && !isScrubbing) {
                        imageAnchorRegistry.register(
                            key = coverAnchorKey,
                            coordinates = coords,
                            shape = FlatBookShape,
                            placeholderProvider = peekCoverProvider
                        )
                    }
                }
                .clip(FlatBookShape)
                .graphicsLayer {
                    if (blurEffectLevels.isNotEmpty()) {
                        val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                        val absDist = abs(pageOffset).coerceIn(0f, 1f)
                        val level = (absDist * CarouselDefaults.SideCoverBlurLevels)
                            .roundToInt()
                            .coerceIn(0, CarouselDefaults.SideCoverBlurLevels)
                        renderEffect = blurEffectLevels[level]
                    }
                }
                .then(
                    if (!isPinnedInteractive) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                        ) {
                            if (page == pagerState.currentPage) {
                                onOpenActiveCoverPreview()
                            } else {
                                onRequestSelectPage()
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            BookCover(
                book = pageBook,
                skeuomorphic = false,
                registerCoverAnchor = isCurrentPage && !handedOffToSingleCover,
                border = BorderStroke(1.dp, borderColor),
                targetSizePx = heroCoverSizePx,
                crossfadeMillis = 0,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

/**
 * 封面下方的多卷页码指示器（全局比例圆点 + 当前项横条）。
 *
 * 按下或横拖时保留同一套圆点与横条语言，仅在背后浮起随数量自适应宽度的半透明磨砂胶囊并舒展点距；
 * 手势以起手位置为锚点分段映射至胶囊边界，确保首尾项均可在屏幕安全区内轻松抵达，且绘制全程零重组。
 */
@Composable
internal fun BookDetailCarouselIndicator(
    carouselBooks: List<Book>,
    pagerState: PagerState,
    isScrubbing: Boolean,
    onScrubbingChange: (Boolean) -> Unit,
    onScrubToExactPage: (Float) -> Unit,
    onFinishScrub: (Int) -> Unit,
    onStepToIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    visualCenterOffsetY: Dp = 0.dp
) {
    val count = carouselBooks.size
    if (count < 2) return

    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current
    val gestureScope = rememberCoroutineScope()

    val maxIndex = (count - 1).coerceAtLeast(1)
    val slotCount = count.coerceAtMost(CarouselDefaults.MaxVisibleIndicatorSlots)
    val latestOnScrubbingChange by rememberUpdatedState(onScrubbingChange)
    val latestOnScrubToExactPage by rememberUpdatedState(onScrubToExactPage)
    val latestOnFinishScrub by rememberUpdatedState(onFinishScrub)
    val latestOnStepToIndex by rememberUpdatedState(onStepToIndex)

    val scrubExpandState = animateFloatAsState(
        targetValue = if (isScrubbing) 1f else 0f,
        animationSpec = MotionTokens.bouncyInteractive(),
        label = "carousel_scrub_expand"
    )

    val activeDotColor = MaterialTheme.colorScheme.onSurface
    val inactiveDotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
    val capsuleColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val capsuleBorderColor = MaterialTheme.colorScheme.outlineVariant

    val expandedDotsWidth = (CarouselDefaults.IndicatorScrubDotSize + CarouselDefaults.IndicatorScrubSpacing) *
        (slotCount - 1) + CarouselDefaults.IndicatorScrubPillWidth
    val expandedCapsuleWidth = expandedDotsWidth + CarouselDefaults.IndicatorCapsuleHorizontalPadding * 2
    val initialContainerWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
        .coerceAtMost(AdaptiveBreakpoints.EditorialContentMaxWidth)
    var containerWidthDp by remember(density) { mutableStateOf(initialContainerWidthDp) }
    val availableWidth = (containerWidthDp - CarouselDefaults.IndicatorEdgeMargin * 2).coerceAtLeast(140.dp)
    val touchWidth = availableWidth.coerceAtMost(CarouselDefaults.IndicatorMaxTouchWidth)
    val scrubSpanWidth = expandedCapsuleWidth
        .coerceAtLeast(CarouselDefaults.IndicatorMinScrubSpan)
        .coerceAtMost(touchWidth)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                if (size.width > 0) {
                    val nextWidthDp = with(density) { size.width.toDp() }
                    if (nextWidthDp != containerWidthDp) {
                        containerWidthDp = nextWidthDp
                    }
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(touchWidth)
                .height(CarouselDefaults.IndicatorTouchHeight)
                .carouselScrubGesture(
                    count = count,
                    scrubSpanWidth = scrubSpanWidth,
                    density = density,
                    touchSlop = viewConfiguration.touchSlop,
                    gestureScope = gestureScope,
                    haptics = haptics,
                    continuousPageProvider = {
                        (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, maxIndex.toFloat())
                    },
                    currentIndexProvider = { pagerState.currentPage.coerceIn(0, maxIndex) },
                    onScrubbingChange = { latestOnScrubbingChange(it) },
                    onScrubToExactPage = { latestOnScrubToExactPage(it) },
                    onFinishScrub = { latestOnFinishScrub(it) },
                    onStepToIndex = { latestOnStepToIndex(it) }
                )
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val expand = scrubExpandState.value.coerceIn(0f, 1f)
                        val dotSizePx = lerp(
                            CarouselDefaults.IndicatorRestDotSize.toPx(),
                            CarouselDefaults.IndicatorScrubDotSize.toPx(),
                            expand
                        )
                        val pillWidthPx = lerp(
                            CarouselDefaults.IndicatorRestPillWidth.toPx(),
                            CarouselDefaults.IndicatorScrubPillWidth.toPx(),
                            expand
                        )
                        val spacingPx = lerp(
                            CarouselDefaults.IndicatorRestSpacing.toPx(),
                            CarouselDefaults.IndicatorScrubSpacing.toPx(),
                            expand
                        )
                        val hPadPx = CarouselDefaults.IndicatorCapsuleHorizontalPadding.toPx()
                        val dotsTotalW = (slotCount - 1) * (dotSizePx + spacingPx) + pillWidthPx
                        val visualCenterY = size.height / 2f + visualCenterOffsetY.toPx()

                        if (expand > 0.01f) {
                            val capsuleW = dotsTotalW + hPadPx * 2f
                            val capsuleH = lerp(
                                dotSizePx * 3.2f,
                                CarouselDefaults.IndicatorCapsuleHeight.toPx(),
                                expand
                            )
                            val capsuleLeft = (size.width - capsuleW) / 2f
                            val capsuleTop = visualCenterY - capsuleH / 2f
                            val capsuleCorner = CornerRadius(capsuleH / 2f, capsuleH / 2f)

                            drawRoundRect(
                                color = capsuleColor.copy(alpha = 0.88f * expand),
                                topLeft = Offset(capsuleLeft, capsuleTop),
                                size = Size(capsuleW, capsuleH),
                                cornerRadius = capsuleCorner
                            )
                            drawRoundRect(
                                color = capsuleBorderColor.copy(alpha = 0.36f * expand),
                                topLeft = Offset(capsuleLeft, capsuleTop),
                                size = Size(capsuleW, capsuleH),
                                cornerRadius = capsuleCorner,
                                style = Stroke(width = 0.5.dp.toPx())
                            )
                        }

                        val continuousPage = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                            .coerceIn(0f, maxIndex.toFloat())
                        drawDriftingCarouselDots(
                            count = count,
                            visibleSlots = slotCount,
                            continuousPage = continuousPage,
                            dotSizePx = dotSizePx,
                            pillWidthPx = pillWidthPx,
                            spacingPx = spacingPx,
                            centerY = visualCenterY,
                            activeColor = activeDotColor,
                            inactiveColor = inactiveDotColor
                        )
                    }
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDriftingCarouselDots(
    count: Int,
    visibleSlots: Int,
    continuousPage: Float,
    dotSizePx: Float,
    pillWidthPx: Float,
    spacingPx: Float,
    centerY: Float,
    activeColor: Color,
    inactiveColor: Color
) {
    val pitch = dotSizePx + spacingPx
    val extraPillW = pillWidthPx - dotSizePx
    val viewportW = (visibleSlots - 1) * pitch + pillWidthPx
    val viewportLeft = (size.width - viewportW) / 2f

    val overflowCount = (count - visibleSlots).coerceAtLeast(0)
    val cameraStart = resolveDriftingCameraStart(continuousPage, count, visibleSlots)
    val cameraLeftPx = cameraStart * pitch

    val floorPage = floor(continuousPage).toInt().coerceIn(0, count - 1)
    val frac = (continuousPage - floorPage).coerceIn(0f, 1f)

    val firstIndex = (floor(cameraStart).toInt() - 1).coerceAtLeast(0)
    val lastIndex = (ceil(cameraStart + visibleSlots).toInt() + 1).coerceAtMost(count - 1)
    val hasLeadingOverflow = cameraStart > 0.01f
    val hasTrailingOverflow = cameraStart < overflowCount - 0.01f
    val featherZone = pitch * 1.45f

    for (index in firstIndex..lastIndex) {
        val extraBefore = when {
            index <= floorPage -> 0f
            index == floorPage + 1 -> (1f - frac) * extraPillW
            else -> extraPillW
        }
        val localLeft = index * pitch + extraBefore - cameraLeftPx
        val dist = abs(continuousPage - index).coerceIn(0f, 1f)
        val dotW = lerp(pillWidthPx, dotSizePx, dist)
        if (localLeft + dotW > 0f && localLeft < viewportW) {
            val localCenter = localLeft + dotW / 2f
            val leftFade = if (hasLeadingOverflow) {
                val edgeStrength = (cameraStart / 0.8f).coerceIn(0f, 1f)
                val raw = (localCenter / featherZone).coerceIn(0f, 1f)
                lerp(1f, raw, edgeStrength)
            } else {
                1f
            }
            val rightFade = if (hasTrailingOverflow) {
                val edgeStrength = ((overflowCount - cameraStart) / 0.8f).coerceIn(0f, 1f)
                val raw = ((viewportW - localCenter) / featherZone).coerceIn(0f, 1f)
                lerp(1f, raw, edgeStrength)
            } else {
                1f
            }
            val visibility = minOf(leftFade, rightFade)
            if (visibility > 0.02f) {
                val scale = lerp(0.38f, 1f, visibility)
                val scaledW = dotW * scale
                val scaledH = dotSizePx * scale
                val drawX = viewportLeft + localLeft + (dotW - scaledW) / 2f
                val drawY = centerY - scaledH / 2f
                val baseColor = lerpColor(activeColor, inactiveColor, dist)

                drawRoundRect(
                    color = baseColor.copy(alpha = baseColor.alpha * visibility * visibility),
                    topLeft = Offset(drawX, drawY),
                    size = Size(scaledW, scaledH),
                    cornerRadius = CornerRadius(scaledH / 2f, scaledH / 2f)
                )
            }
        }
    }
}

/**
 * 计算 1:1 真实点阵的全局漂移窗口起点：
 * 使任意当前卷在视窗内的相对位置严格线性映射到 [0, visibleSlots - 1]，同时保持每卷 1:1 离散对应。
 */
internal fun resolveDriftingCameraStart(
    continuousPage: Float,
    count: Int,
    visibleSlots: Int
): Float {
    val overflow = (count - visibleSlots).coerceAtLeast(0)
    if (overflow == 0 || count <= 1) return 0f
    val progress = (continuousPage / (count - 1).toFloat()).coerceIn(0f, 1f)
    return progress * overflow.toFloat()
}

private fun Modifier.carouselScrubGesture(
    count: Int,
    scrubSpanWidth: Dp,
    density: androidx.compose.ui.unit.Density,
    touchSlop: Float,
    gestureScope: kotlinx.coroutines.CoroutineScope,
    haptics: AperireHaptics,
    continuousPageProvider: () -> Float,
    currentIndexProvider: () -> Int,
    onScrubbingChange: (Boolean) -> Unit,
    onScrubToExactPage: (Float) -> Unit,
    onFinishScrub: (Int) -> Unit,
    onStepToIndex: (Int) -> Unit
): Modifier = pointerInput(count, scrubSpanWidth, density) {
    val maxIndex = (count - 1).coerceAtLeast(1)
    val minAnchorSpanPx = with(density) { CarouselDefaults.ScrubMinAnchorSpan.toPx() }
    val spanPx = with(density) { scrubSpanWidth.toPx() }
    val slopPx = touchSlop * 0.4f

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val startIndex = currentIndexProvider()
        val startFraction = (continuousPageProvider() / maxIndex.toFloat()).coerceIn(0f, 1f)
        val halfSpan = (spanPx / 2f).coerceAtMost(size.width / 2f)
        val centerX = size.width / 2f
        val trackLeft = (centerX - halfSpan).coerceAtLeast(0f)
        val trackRight = (centerX + halfSpan).coerceAtLeast(trackLeft + 1f)
        val anchorX = down.position.x.coerceIn(trackLeft, trackRight)

        var activeScrub = false
        var gestureFinished = false
        var lastTickIndex = startIndex
        var lastExactPage = continuousPageProvider()

        val holdJob = gestureScope.launch {
            delay(CarouselDefaults.ScrubHoldTimeoutMs)
            if (!gestureFinished && !activeScrub) {
                activeScrub = true
                onScrubbingChange(true)
                haptics.longPress()
            }
        }

        try {
            var tracking = true
            while (tracking) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: event.changes.firstOrNull()

                if (change == null || !change.pressed) {
                    if (change != null && !activeScrub) {
                        val tappedRight = change.position.x >= size.width / 2f
                        val next = (startIndex + if (tappedRight) 1 else -1).coerceIn(0, maxIndex)
                        if (next != startIndex) {
                            haptics.click()
                            onStepToIndex(next)
                        }
                    }
                    tracking = false
                } else {
                    val dxFromDown = change.position.x - down.position.x
                    if (!activeScrub && abs(dxFromDown) > slopPx) {
                        holdJob.cancel()
                        activeScrub = true
                        onScrubbingChange(true)
                        haptics.longPress()
                    }
                    if (activeScrub) {
                        change.consume()
                        val mappedFraction = mapScrubPositionToFraction(
                            pointerX = change.position.x,
                            anchorX = anchorX,
                            startFraction = startFraction,
                            trackLeft = trackLeft,
                            trackRight = trackRight,
                            minAnchorSpanPx = minAnchorSpanPx
                        )
                        val exactPage = (mappedFraction * maxIndex).coerceIn(0f, maxIndex.toFloat())
                        lastExactPage = exactPage
                        onScrubToExactPage(exactPage)
                        val snappedIndex = exactPage.roundToInt().coerceIn(0, maxIndex)
                        if (snappedIndex != lastTickIndex) {
                            lastTickIndex = snappedIndex
                            haptics.tick()
                        }
                    }
                }
            }
        } finally {
            gestureFinished = true
            holdJob.cancel()
            if (activeScrub) {
                val finalIndex = lastExactPage.roundToInt().coerceIn(0, maxIndex)
                onFinishScrub(finalIndex)
                onScrubbingChange(false)
            }
        }
    }
}

/**
 * 以起手位置为锚点做左右分段线性映射：保持起手零跳变，且滑到轨道左右边界时必达 0f（第 1 卷）与 1f（最后一卷）。
 */
internal fun mapScrubPositionToFraction(
    pointerX: Float,
    anchorX: Float,
    startFraction: Float,
    trackLeft: Float,
    trackRight: Float,
    minAnchorSpanPx: Float
): Float {
    val clampedX = pointerX.coerceIn(trackLeft, trackRight)
    return if (clampedX <= anchorX) {
        val leftSpan = (anchorX - trackLeft).coerceAtLeast(minAnchorSpanPx)
        val t = ((anchorX - clampedX) / leftSpan).coerceIn(0f, 1f)
        (startFraction * (1f - t)).coerceIn(0f, 1f)
    } else {
        val rightSpan = (trackRight - anchorX).coerceAtLeast(minAnchorSpanPx)
        val t = ((clampedX - anchorX) / rightSpan).coerceIn(0f, 1f)
        (startFraction + (1f - startFraction) * t).coerceIn(0f, 1f)
    }
}
