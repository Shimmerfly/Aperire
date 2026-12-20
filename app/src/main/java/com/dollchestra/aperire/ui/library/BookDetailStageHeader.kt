@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.library

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.extractCloudDirectoryPath
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import com.dollchestra.aperire.domain.library.parseBookSubjects
import com.dollchestra.aperire.ui.components.book.BookCardDefaults
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.BookImportOriginStatusGlyph
import com.dollchestra.aperire.ui.components.book.BookImageAnchorRegistry
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.components.book.bookCoverAnchorKey
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.kit.aperireTopEdgeFade
import com.dollchestra.aperire.ui.designsystem.kit.rememberPressStateIndication
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.FlatBookShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal object BookDetailDefaults {
    val HeaderCardTopMargin = 8.dp
    val HeaderActionRowHeight = 48.dp
    val HeaderInfoTopPadding = 2.dp
    val HeaderInfoBottomPadding = 12.dp
    val HeaderCoverSlotHeight = 86.dp
    val HeaderInfoHeight = HeaderInfoTopPadding + HeaderCoverSlotHeight + HeaderInfoBottomPadding
    val HeaderCardHeight = HeaderActionRowHeight + HeaderInfoHeight
    val HeaderCardHorizontalPadding = 16.dp
    val HeaderInfoStartPadding = 12.dp
    val HeaderInfoEndPadding = 12.dp
    val SheetPinnedGap = 12.dp
    val HeroCoverWidth = 128.dp
    val HeroTopPadding = 60.dp
    val HeroHorizontalPadding = 20.dp
    val HeroBottomPadding = 16.dp
    val HeroIndicatorSlotHeight = 32.dp
    val HeroIndicatorVisualCenterOffsetY = (-4).dp
    val HeroCtaTopSpacing = 16.dp
    const val CollapseSnapProgressThreshold = 0.12f
    val CollapseSnapMaxDistance = 30.dp
    val CollapseFlingVelocityThreshold = 90.dp
    val ReadCtaHeight = 48.dp
    val ReadCtaPinnedSize = 48.dp
    // 与吸顶卡片 ExpressiveShapes.large(24.dp) 减去 12.dp 右下内边距构成同心圆角
    val ReadCtaPinnedCornerRadius = 12.dp
    val ReadCtaExpandedCornerRadius = ReadCtaHeight / 2
    val ReadCtaExpandedShadowElevation = 4.dp
    const val TocPreviewLimit = 5
    const val TocSheetHeightFraction = 0.85f
    val IllustrationStripHeight = 188.dp
    const val IllustrationMinAspectRatio = 0.62f
    const val IllustrationMaxAspectRatio = 1.65f
    const val IllustrationThumbCacheSize = 48

    val ExpandedStageMaxWidth = 1400.dp
    val ExpandedOuterMarginCompact = 20.dp
    val ExpandedOuterMarginWide = 24.dp
    val ExpandedWideMarginThreshold = 1000.dp
    val ExpandedCoverMinWidth = 104.dp
    val ExpandedCoverMaxWidth = 140.dp
    val ExpandedCoverScaleMinHeight = 380.dp
    val ExpandedCoverScaleMaxHeight = 560.dp
    val ExpandedHeroTopMinPadding = 12.dp
    val ExpandedHeroBottomMinPadding = 20.dp
    const val ExpandedHeroOpticalCenterBias = 0.42f
    // 40dp 圆形顶栏按钮在 48dp 顶栏行内上下各留 4dp，右侧面板顶边与之切齐
    val ExpandedTopActionCircleInset = 4.dp

    const val SlotHero = 0
    const val SlotSheet = 1
    const val SlotPinnedHeader = 2
    const val SlotCover = 3
    const val SlotCarousel = 4
    const val SlotReadCta = 5
}

private data class BookDetailBackdropKey(
    val bookId: Long,
    val coverPath: String?,
    val bookUuid: String
)

@Stable
internal class BookDetailCollapseState(
    val minSheetTopPx: Float,
    val headerCardTopPx: Float,
    val heroTopPaddingPx: Float,
    val coverSlotLeftPx: Float,
    val coverSlotTopPx: Float,
    val coverSlotHeightPx: Float,
    val heroCoverWidthPx: Float,
    val heroHorizontalPaddingPx: Float,
    val heroBottomPaddingPx: Float,
    val ctaHeightPx: Float,
    val ctaPinnedSizePx: Float,
    val ctaPinnedRightInsetPx: Float,
    private val coroutineScope: CoroutineScope
) {
    var heroHeightPx by mutableFloatStateOf(0f)
        private set

    var collapseOffsetPx by mutableFloatStateOf(0f)
        internal set

    private val heroCoverHeightPx: Float = heroCoverWidthPx / BUNKOBON_ASPECT_RATIO
    val coverTargetScale: Float = if (heroCoverHeightPx > 0f) coverSlotHeightPx / heroCoverHeightPx else 1f
    val coverDeltaY: Float = (coverSlotTopPx + coverSlotHeightPx / 2f) - (heroTopPaddingPx + heroCoverHeightPx / 2f)
    val ctaPinnedTopPx: Float = coverSlotTopPx + coverSlotHeightPx - ctaPinnedSizePx

    private var viewportWidthPx: Float = 0f

    val coverDeltaX: Float
        get() {
            val coverStartX = ((viewportWidthPx - heroCoverWidthPx) / 2f).coerceAtLeast(0f)
            val slotW = coverSlotHeightPx * BUNKOBON_ASPECT_RATIO
            val targetCenterX = coverSlotLeftPx + slotW / 2f
            return targetCenterX - (coverStartX + heroCoverWidthPx / 2f)
        }

    private val animatable = Animatable(0f)
    private var animationJob: Job? = null
    private var isTrackingGesture = false
    private var gestureStartOffsetPx = 0f
    var lastPointerVelocityY: Float = 0f
        private set

    val maxCollapsePx: Float
        get() = (heroHeightPx - minSheetTopPx).coerceAtLeast(0f)

    val collapseProgress: Float
        get() {
            val max = maxCollapsePx
            return if (max > 0f) (collapseOffsetPx / max).coerceIn(0f, 1f) else 0f
        }

    val isExpanded: Boolean
        get() = collapseProgress <= COLLAPSE_HANDOFF_EPSILON

    val isPinnedInteractive: Boolean
        get() = collapseProgress >= 0.72f

    fun updateHeroHeight(heightPx: Float) {
        if (heroHeightPx != heightPx) {
            heroHeightPx = heightPx
            val max = maxCollapsePx
            if (collapseOffsetPx > max) {
                collapseOffsetPx = max
            }
        }
    }

    fun updateViewportWidth(widthPx: Float) {
        viewportWidthPx = widthPx
    }

    fun cancelAnimation() {
        animationJob?.cancel()
        animationJob = null
    }

    fun dispatchRawDelta(dy: Float): Float {
        cancelAnimation()
        val current = collapseOffsetPx
        if (!isTrackingGesture) {
            gestureStartOffsetPx = current
            isTrackingGesture = true
        }
        val target = (current - dy).coerceIn(0f, maxCollapsePx)
        val consumed = current - target
        collapseOffsetPx = target
        return consumed
    }

    val hasTrackedGestureDelta: Boolean
        get() = isTrackingGesture

    fun recordPointerVelocityY(velocityY: Float) {
        lastPointerVelocityY = velocityY
    }

    fun consumeGestureStartOffset(): Float {
        val start = if (isTrackingGesture) gestureStartOffsetPx else collapseOffsetPx
        isTrackingGesture = false
        return start
    }

    fun finishGesture() {
        isTrackingGesture = false
    }

    fun animateTo(
        target: Float,
        initialVelocity: Float = 0f,
        animationSpec: AnimationSpec<Float> = MotionTokens.smoothPlacement()
    ) {
        cancelAnimation()
        isTrackingGesture = false
        val clampedTarget = target.coerceIn(0f, maxCollapsePx)
        animationJob = coroutineScope.launch {
            animatable.snapTo(collapseOffsetPx)
            animatable.animateTo(
                targetValue = clampedTarget,
                initialVelocity = initialVelocity,
                animationSpec = animationSpec
            ) {
                collapseOffsetPx = value
            }
        }
    }
}

internal fun resolveBookDetailCollapseTarget(
    currentOffsetPx: Float,
    gestureStartOffsetPx: Float,
    maxCollapsePx: Float,
    velocityY: Float,
    snapDistanceThresholdPx: Float,
    flingVelocityThresholdPx: Float
): Float {
    if (maxCollapsePx <= 0f) return 0f
    if (velocityY <= -flingVelocityThresholdPx) return maxCollapsePx
    if (velocityY >= flingVelocityThresholdPx) return 0f

    val effectiveThreshold = snapDistanceThresholdPx.coerceIn(0f, maxCollapsePx * 0.45f)
    val startedCollapsed = gestureStartOffsetPx >= maxCollapsePx * 0.5f
    return if (startedCollapsed) {
        val pulledDownPx = maxCollapsePx - currentOffsetPx
        if (pulledDownPx >= effectiveThreshold) 0f else maxCollapsePx
    } else {
        if (currentOffsetPx >= effectiveThreshold) maxCollapsePx else 0f
    }
}

@Composable
internal fun BookDetailBackdrop(
    displayBook: Book,
    isScrubbingSeries: Boolean,
    onPeekBackdropBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onResolveBackdropBitmap: (suspend (bookId: Long) -> ImageBitmap?)?
) {
    val targetBackdropKey = remember(displayBook.id, displayBook.coverPath, displayBook.bookUuid) {
        BookDetailBackdropKey(
            bookId = displayBook.id,
            coverPath = displayBook.coverPath,
            bookUuid = displayBook.bookUuid
        )
    }
    // 始终走 CPU 预模糊位图通道（0dp GPU 模糊），冷态不触发全屏 24dp 实时 RenderEffect 模糊掉帧。
    val lastBackdropKeyRef = remember { arrayOf(targetBackdropKey) }
    val hasWarmBackdrop = remember(targetBackdropKey) {
        onPeekBackdropBitmap?.invoke(targetBackdropKey.bookId) != null
    }
    val activeBackdropKey = if (!isScrubbingSeries || hasWarmBackdrop) {
        lastBackdropKeyRef[0] = targetBackdropKey
        targetBackdropKey
    } else {
        lastBackdropKeyRef[0]
    }
    val canvasColor = MaterialTheme.colorScheme.canvasContainer

    Box(modifier = Modifier.fillMaxSize()) {
        CoverBlurBackdrop(
            coverFile = null,
            coverBitmap = null,
            blurRadius = 0.dp,
            alignment = Alignment.TopCenter,
            scrim = CoverBlurScrim.HeroGradient(canvasColor),
            modifier = Modifier.fillMaxSize()
        )
        Crossfade(
            targetState = activeBackdropKey,
            animationSpec = tween(
                durationMillis = 280,
                easing = MotionTokens.M3DecelerateEasing
            ),
            label = "book_detail_backdrop_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { keyItem ->
            val initialBitmap = remember(keyItem) { onPeekBackdropBitmap?.invoke(keyItem.bookId) }
            val preBlurredBackdrop by produceState<ImageBitmap?>(
                initialValue = initialBitmap,
                key1 = keyItem
            ) {
                if (value == null) {
                    val resolved = onResolveBackdropBitmap?.invoke(keyItem.bookId)
                    if (resolved != null) {
                        value = resolved
                    }
                }
            }
            val revealAlpha = if (initialBitmap != null) {
                null
            } else {
                animateFloatAsState(
                    targetValue = if (preBlurredBackdrop != null) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = 160,
                        easing = MotionTokens.M3DecelerateEasing
                    ),
                    label = "book_detail_backdrop_reveal"
                )
            }
            if (preBlurredBackdrop != null) {
                CoverBlurBackdrop(
                    coverFile = null,
                    coverBitmap = preBlurredBackdrop,
                    blurRadius = 0.dp,
                    alignment = Alignment.TopCenter,
                    scrim = CoverBlurScrim.HeroGradient(canvasColor),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (revealAlpha != null) {
                                Modifier.graphicsLayer { alpha = revealAlpha.value }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}

@Composable
internal fun BookDetailExpandedTwoPaneStage(
    statusBarTop: Dp,
    bottomPadding: Dp,
    topBarContent: @Composable (horizontalPadding: Dp) -> Unit,
    heroBodyContent: @Composable (coverWidth: Dp, horizontalPadding: Dp) -> Unit,
    sheetContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val leftScrollState = rememberScrollState()

    BoxWithConstraints(modifier = modifier) {
        val totalWidth = maxWidth
        val totalHeight = maxHeight
        val paneMargin = if (totalWidth >= BookDetailDefaults.ExpandedWideMarginThreshold) {
            BookDetailDefaults.ExpandedOuterMarginWide
        } else {
            BookDetailDefaults.ExpandedOuterMarginCompact
        }
        val leadWidth = (totalWidth * 0.36f).coerceIn(
            AdaptiveBreakpoints.BookDetailLeadPaneMinWidth,
            AdaptiveBreakpoints.BookDetailLeadPaneMaxWidth
        )
        val topBarTop = statusBarTop + BookDetailDefaults.HeaderCardTopMargin
        val topBarBottom = topBarTop + BookDetailDefaults.HeaderActionRowHeight
        val topBarBottomPx = with(density) { topBarBottom.roundToPx() }
        val availableBodyHeight = (totalHeight - topBarBottom - bottomPadding).coerceAtLeast(0.dp)
        val heightScaleSpan = BookDetailDefaults.ExpandedCoverScaleMaxHeight -
            BookDetailDefaults.ExpandedCoverScaleMinHeight
        val heightFraction = ((availableBodyHeight - BookDetailDefaults.ExpandedCoverScaleMinHeight) / heightScaleSpan)
            .coerceIn(0f, 1f)
        val maxCoverWidthForPane = ((leadWidth - paneMargin * 2) * 0.56f)
            .coerceAtLeast(BookDetailDefaults.ExpandedCoverMinWidth)
        val coverWidth = (
            BookDetailDefaults.ExpandedCoverMinWidth +
                (BookDetailDefaults.ExpandedCoverMaxWidth - BookDetailDefaults.ExpandedCoverMinWidth) * heightFraction
            ).coerceAtMost(maxCoverWidthForPane)

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .width(leadWidth)
                    .fillMaxHeight()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .aperireTopEdgeFade(
                            scrollOffsetPxProvider = { leftScrollState.value.toFloat() },
                            headerHeightPxProvider = { topBarBottomPx },
                            topBarHeightPxProvider = { topBarBottomPx }
                        )
                        .verticalScroll(leftScrollState)
                ) {
                    BookDetailTwoPaneHeroViewport(
                        viewportHeight = totalHeight,
                        topClearance = topBarBottom,
                        topMinPadding = BookDetailDefaults.ExpandedHeroTopMinPadding,
                        bottomMinPadding = bottomPadding + BookDetailDefaults.ExpandedHeroBottomMinPadding,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        heroBodyContent(coverWidth, paneMargin)
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(top = topBarTop)
                ) {
                    topBarContent(paneMargin)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        top = topBarTop + BookDetailDefaults.ExpandedTopActionCircleInset,
                        end = paneMargin
                    )
            ) {
                sheetContent()
            }
        }
    }
}

@Composable
private fun BookDetailTwoPaneHeroViewport(
    viewportHeight: Dp,
    topClearance: Dp,
    topMinPadding: Dp,
    bottomMinPadding: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
    ) { measurables, constraints ->
        val viewportHeightPx = viewportHeight.roundToPx().coerceAtLeast(0)
        val topClearancePx = topClearance.roundToPx().coerceAtLeast(0)
        val topMinPadPx = topMinPadding.roundToPx().coerceAtLeast(0)
        val bottomMinPadPx = bottomMinPadding.roundToPx().coerceAtLeast(0)

        val placeable = measurables.firstOrNull()?.measure(
            constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        )
        val contentHeightPx = placeable?.height ?: 0
        val requiredHeightPx = topClearancePx + topMinPadPx + contentHeightPx + bottomMinPadPx
        val fitsViewport = requiredHeightPx <= viewportHeightPx
        val layoutHeightPx = maxOf(viewportHeightPx, requiredHeightPx)

        val contentY = if (fitsViewport) {
            val availableCenterSpacePx = (viewportHeightPx - topClearancePx - bottomMinPadPx - contentHeightPx)
                .coerceAtLeast(0)
            (topClearancePx + (availableCenterSpacePx * BookDetailDefaults.ExpandedHeroOpticalCenterBias).roundToInt())
                .coerceAtLeast(topClearancePx + topMinPadPx)
        } else {
            topClearancePx + topMinPadPx
        }

        layout(constraints.maxWidth, layoutHeightPx) {
            placeable?.placeRelative(0, contentY)
        }
    }
}

@Composable
internal fun BookDetailTwoPaneHeroBody(
    book: Book,
    seriesBooks: List<Book>,
    pagerState: PagerState,
    coverWidth: Dp,
    horizontalPadding: Dp,
    canSwipeHero: Boolean,
    canSwipeCarousel: Boolean,
    isScrubbingSeries: Boolean,
    showReadCta: Boolean,
    hasStartedReading: Boolean,
    imageAnchorRegistry: BookImageAnchorRegistry,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onOpenActiveCoverPreview: (Book) -> Unit,
    onScrubbingSeriesChange: (Boolean) -> Unit,
    onScrubToExactPage: (Float) -> Unit,
    onFinishScrub: (Int) -> Unit,
    onStepToIndex: (Int) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    onReadClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val searchByEntityLabel = stringResource(R.string.book_detail_search_by_entity)
    val isMultiVolumeSeries = seriesBooks.size >= 2
    val heroSwipeFlingBehavior = rememberBookDetailCarouselFlingBehavior(pagerState)
    val reverseSwipeDirection = ScrollableDefaults.reverseDirection(
        layoutDirection = LocalLayoutDirection.current,
        orientation = Orientation.Horizontal,
        reverseScrolling = false
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isMultiVolumeSeries) {
                    Modifier.scrollable(
                        state = pagerState,
                        orientation = Orientation.Horizontal,
                        enabled = canSwipeHero,
                        reverseDirection = reverseSwipeDirection,
                        flingBehavior = heroSwipeFlingBehavior
                    )
                } else {
                    Modifier
                }
            )
    ) {
        if (isMultiVolumeSeries) {
            BookDetailCoverCarousel(
                carouselBooks = seriesBooks,
                pagerState = pagerState,
                coverWidth = coverWidth,
                collapseProgress = { 0f },
                canSwipeCarousel = canSwipeCarousel,
                isPinnedInteractive = false,
                isScrubbing = isScrubbingSeries,
                imageAnchorRegistry = imageAnchorRegistry,
                onPeekCoverBitmap = onPeekCoverBitmap,
                onOpenActiveCoverPreview = onOpenActiveCoverPreview,
                onRequestSelectPage = onStepToIndex
            )
        } else {
            BookDetailSingleCover(
                book = book,
                coverWidth = coverWidth,
                isMultiVolumeSeries = false,
                isPinnedInteractive = false,
                collapseState = null,
                imageAnchorRegistry = imageAnchorRegistry,
                onPeekCoverBitmap = onPeekCoverBitmap,
                onOpenCoverPreview = { onOpenActiveCoverPreview(book) }
            )
        }

        if (isMultiVolumeSeries) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            ) {
                BookDetailHeroMetaContent(
                    targetBook = book,
                    searchByEntityLabel = searchByEntityLabel,
                    onSearchByEntity = onSearchByEntity,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = BookDetailDefaults.HeroIndicatorSlotHeight)
                        .animateContentSize(animationSpec = MotionTokens.smoothPlacement())
                        .pagerCoupledSlideFade(
                            pagerState = pagerState,
                            enabled = true,
                            maxShiftDp = 40.dp
                        )
                )
                BookDetailCarouselIndicator(
                    carouselBooks = seriesBooks,
                    pagerState = pagerState,
                    isScrubbing = isScrubbingSeries,
                    onScrubbingChange = onScrubbingSeriesChange,
                    onScrubToExactPage = onScrubToExactPage,
                    onFinishScrub = onFinishScrub,
                    onStepToIndex = onStepToIndex,
                    visualCenterOffsetY = BookDetailDefaults.HeroIndicatorVisualCenterOffsetY
                )
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
            BookDetailHeroMetaContent(
                targetBook = book,
                searchByEntityLabel = searchByEntityLabel,
                onSearchByEntity = onSearchByEntity,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            )
        }

        if (showReadCta) {
            Spacer(modifier = Modifier.height(BookDetailDefaults.HeroCtaTopSpacing))
            BookDetailMorphingReadCta(
                hasStartedReading = hasStartedReading,
                collapseProgress = { 0f },
                heroHorizontalPaddingPx = with(density) { horizontalPadding.toPx() },
                pinnedRightInsetPx = 0f,
                onClick = onReadClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BookDetailDefaults.ReadCtaHeight)
            )
        }
    }
}

@Composable
internal fun BookDetailSingleCover(
    book: Book,
    coverWidth: Dp,
    isMultiVolumeSeries: Boolean,
    isPinnedInteractive: Boolean,
    collapseState: BookDetailCollapseState?,
    imageAnchorRegistry: BookImageAnchorRegistry,
    onPeekCoverBitmap: ((bookId: Long) -> ImageBitmap?)?,
    onOpenCoverPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val coverAnchorKey = remember(book.id) { bookCoverAnchorKey(book.id) }
    val latestPeekCover by rememberUpdatedState(onPeekCoverBitmap)
    var coverCoords by remember(book.id) { mutableStateOf<LayoutCoordinates?>(null) }

    if (!isMultiVolumeSeries) {
        DisposableEffect(imageAnchorRegistry, coverAnchorKey) {
            onDispose {
                imageAnchorRegistry.unregister(coverAnchorKey, coverCoords)
            }
        }

        LaunchedEffect(isPinnedInteractive, coverCoords, imageAnchorRegistry, coverAnchorKey) {
            val coords = coverCoords
            if (!isPinnedInteractive && coords != null && coords.isAttached) {
                imageAnchorRegistry.register(
                    key = coverAnchorKey,
                    coordinates = coords,
                    shape = FlatBookShape,
                    placeholderProvider = { latestPeekCover?.invoke(book.id) }
                )
            } else {
                imageAnchorRegistry.unregister(coverAnchorKey, coords)
            }
        }
    }

    Box(
        modifier = modifier
            .width(coverWidth)
            .graphicsLayer {
                val t = collapseState?.collapseProgress ?: 0f
                val scale = if (collapseState != null) lerp(1f, collapseState.coverTargetScale, t) else 1f
                val shadowProgress = 1f - (t / 0.45f).coerceIn(0f, 1f)
                val isHiddenForFlight = imageAnchorRegistry.activeHiddenKey == coverAnchorKey
                val isHandedOffToCarousel = isMultiVolumeSeries && t <= COLLAPSE_HANDOFF_EPSILON
                alpha = if (isHiddenForFlight || isHandedOffToCarousel) 0f else 1f
                scaleX = scale
                scaleY = scale
                translationX = (collapseState?.coverDeltaX ?: 0f) * t
                translationY = (collapseState?.coverDeltaY ?: 0f) * t
                shadowElevation = 10.dp.toPx() * shadowProgress
                ambientShadowColor = Color.Black.copy(alpha = 0.24f * shadowProgress)
                spotShadowColor = Color.Black.copy(alpha = 0.38f * shadowProgress)
                shape = FlatBookShape
                clip = false
            }
    ) {
        val heroCoverSizePx = remember(density, coverWidth) {
            resolveCoverTargetSizePx(coverWidth, density)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!isMultiVolumeSeries) {
                        Modifier.onGloballyPositioned { coords ->
                            coverCoords = coords
                            if (!isPinnedInteractive) {
                                imageAnchorRegistry.register(
                                    key = coverAnchorKey,
                                    coordinates = coords,
                                    shape = FlatBookShape,
                                    placeholderProvider = { latestPeekCover?.invoke(book.id) }
                                )
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .clip(FlatBookShape)
                .then(
                    if (!isMultiVolumeSeries && !isPinnedInteractive) {
                        Modifier.clickable(onClick = onOpenCoverPreview)
                    } else {
                        Modifier
                    }
                )
        ) {
            BookCover(
                book = book,
                skeuomorphic = false,
                border = BorderStroke(1.dp, borderColor),
                targetSizePx = heroCoverSizePx,
                crossfadeMillis = 0,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Sheet 采用最大可用视口高度固定测量一次，并在 placement 阶段读取偏移；
 * 多槽位按语义索引独立解包，MeasurePolicy 严格保持纯函数无状态写回。
 */
@Composable
internal fun BookDetailCollapsingStage(
    collapseState: BookDetailCollapseState,
    heroContent: @Composable () -> Unit,
    sheetContent: @Composable () -> Unit,
    pinnedCardContent: @Composable () -> Unit,
    coverContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    carouselContent: (@Composable () -> Unit)? = null,
    readCtaContent: (@Composable () -> Unit)? = null
) {
    val hasCarousel = carouselContent != null
    val hasReadCta = readCtaContent != null
    Layout(
        contents = listOf(
            heroContent,
            sheetContent,
            pinnedCardContent,
            coverContent,
            carouselContent ?: {},
            readCtaContent ?: {}
        ),
        modifier = modifier.onSizeChanged { size ->
            collapseState.updateViewportWidth(size.width.toFloat())
        }
    ) { measurables, constraints ->
        val heroPlaceable = measurables[BookDetailDefaults.SlotHero].firstOrNull()
            ?.measure(constraints.copy(minHeight = 0))
        val measuredHeroHeight = heroPlaceable?.height?.toFloat() ?: 0f

        val sheetMaxHeight = (constraints.maxHeight - collapseState.minSheetTopPx.roundToInt()).coerceAtLeast(0)
        val sheetPlaceable = measurables[BookDetailDefaults.SlotSheet].firstOrNull()?.measure(
            constraints.copy(
                minHeight = sheetMaxHeight,
                maxHeight = sheetMaxHeight
            )
        )
        val pinnedCardPlaceable = measurables[BookDetailDefaults.SlotPinnedHeader].firstOrNull()
            ?.measure(constraints.copy(minHeight = 0))
        val coverPlaceable = measurables[BookDetailDefaults.SlotCover].firstOrNull()
            ?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val carouselPlaceable = if (hasCarousel) {
            measurables[BookDetailDefaults.SlotCarousel].firstOrNull()
                ?.measure(constraints.copy(minHeight = 0))
        } else {
            null
        }
        val readCtaHeightPx = collapseState.ctaHeightPx.roundToInt().coerceAtLeast(0)
        val readCtaPlaceable = if (hasReadCta) {
            measurables[BookDetailDefaults.SlotReadCta].firstOrNull()
                ?.measure(Constraints.fixed(constraints.maxWidth, readCtaHeightPx))
        } else {
            null
        }

        val coverW = coverPlaceable?.width?.toFloat() ?: 0f
        val coverStartX = ((constraints.maxWidth - coverW) / 2f).coerceAtLeast(0f)
        val coverStartY = collapseState.heroTopPaddingPx

        layout(constraints.maxWidth, constraints.maxHeight) {
            val currentOffset = collapseState.collapseOffsetPx
            val progress = collapseState.collapseProgress
            val currentSheetTop = (measuredHeroHeight - currentOffset)
                .coerceAtLeast(collapseState.minSheetTopPx)
                .roundToInt()
            val isExpanded = collapseState.isExpanded

            heroPlaceable?.placeRelative(0, 0, zIndex = 0f)
            carouselPlaceable?.placeRelative(
                x = 0,
                y = coverStartY.roundToInt(),
                zIndex = if (isExpanded) 3.5f else 1f
            )
            sheetPlaceable?.placeRelative(0, currentSheetTop, zIndex = 2f)
            pinnedCardPlaceable?.placeRelative(0, collapseState.headerCardTopPx.roundToInt(), zIndex = 3f)
            if (!hasCarousel || !isExpanded) {
                coverPlaceable?.placeRelative(coverStartX.roundToInt(), coverStartY.roundToInt(), zIndex = 4f)
            }
            if (readCtaPlaceable != null && measuredHeroHeight > 0f) {
                val ctaStartTop = measuredHeroHeight - collapseState.heroBottomPaddingPx - collapseState.ctaHeightPx
                val ctaTop = lerp(ctaStartTop, collapseState.ctaPinnedTopPx, progress).roundToInt()
                readCtaPlaceable.placeRelative(0, ctaTop, zIndex = 4f)
            }
        }
    }
}

private class DynamicRoundedRectShape(
    private val cornerRadiusPx: () -> Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val radius = cornerRadiusPx().coerceIn(0f, minOf(size.width, size.height) / 2f)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(radius, radius)
            )
        )
    }
}

@Composable
internal fun BookDetailMorphingReadCta(
    hasStartedReading: Boolean,
    collapseProgress: () -> Float,
    heroHorizontalPaddingPx: Float,
    pinnedRightInsetPx: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(
        if (hasStartedReading) {
            R.string.book_detail_action_continue_reading
        } else {
            R.string.book_detail_action_start_reading
        }
    )
    val density = LocalDensity.current
    val containerColor = MaterialTheme.colorScheme.primary
    val contentColor = MaterialTheme.colorScheme.onPrimary
    val pinnedSizePx = with(density) { BookDetailDefaults.ReadCtaPinnedSize.toPx() }
    val startRadiusPx = with(density) { BookDetailDefaults.ReadCtaExpandedCornerRadius.toPx() }
    val endRadiusPx = with(density) { BookDetailDefaults.ReadCtaPinnedCornerRadius.toPx() }
    val maxShadowPx = with(density) { BookDetailDefaults.ReadCtaExpandedShadowElevation.toPx() }
    val iconTextGapPx = with(density) { 8.dp.toPx() }
    val textExitShiftPx = with(density) { 6.dp.toPx() }

    val widthMorphProgress = remember(collapseProgress) {
        {
            val raw = (collapseProgress().coerceIn(0f, 1f) / 0.85f).coerceIn(0f, 1f)
            1f - (1f - raw) * (1f - raw)
        }
    }
    val dynamicShape = remember(startRadiusPx, endRadiusPx, widthMorphProgress) {
        DynamicRoundedRectShape {
            lerp(startRadiusPx, endRadiusPx, widthMorphProgress())
        }
    }
    val interactionSource = remember { MutableInteractionSource() }

    // 外层满宽透明载体仅作 relayout 边界隔离与右缘对齐，不拦截非按钮区域的触摸事件
    Layout(
        content = {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val t = collapseProgress().coerceIn(0f, 1f)
                        val shadowProgress = 1f - ((t - 0.50f) / (0.84f - 0.50f)).coerceIn(0f, 1f)
                        shadowElevation = maxShadowPx * shadowProgress
                        ambientShadowColor = Color.Black.copy(alpha = 0.20f * shadowProgress)
                        spotShadowColor = Color.Black.copy(alpha = 0.30f * shadowProgress)
                        shape = dynamicShape
                        clip = true
                    }
                    .background(containerColor)
                    .semantics {
                        contentDescription = label
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = rememberPressStateIndication(color = contentColor),
                        onClick = onClick
                    )
            ) {
                Layout(
                    content = {
                        Icon(
                            imageVector = AperireIcons.PlayArrow,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    val t = collapseProgress().coerceIn(0f, 1f)
                                    val iconProgress = MotionTokens.M3DecelerateEasing.transform(
                                        (t / 0.55f).coerceIn(0f, 1f)
                                    )
                                    val scale = lerp(1f, 1.1f, iconProgress)
                                    scaleX = scale
                                    scaleY = scale
                                }
                        )
                        Crossfade(
                            targetState = label,
                            animationSpec = tween(durationMillis = 160),
                            label = "book_detail_read_cta_label",
                            modifier = Modifier.graphicsLayer {
                                val t = collapseProgress().coerceIn(0f, 1f)
                                val textAlpha = 1f - (t / 0.26f).coerceIn(0f, 1f)
                                alpha = textAlpha
                                translationX = -(1f - textAlpha) * textExitShiftPx
                            }
                        ) { currentLabel ->
                            Text(
                                text = currentLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.clearAndSetSemantics {}
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { innerMeasurables, innerConstraints ->
                    val iconPlaceable = innerMeasurables[0].measure(Constraints())
                    val textPlaceable = innerMeasurables[1].measure(Constraints())
                    val boxWidth = innerConstraints.maxWidth
                    val boxHeight = innerConstraints.maxHeight

                    layout(boxWidth, boxHeight) {
                        val t = collapseProgress().coerceIn(0f, 1f)
                        val iconProgress = MotionTokens.M3DecelerateEasing.transform(
                            (t / 0.55f).coerceIn(0f, 1f)
                        )
                        val groupWidth = iconPlaceable.width + iconTextGapPx + textPlaceable.width
                        val iconStartX = (boxWidth - groupWidth) / 2f
                        val iconEndX = (boxWidth - iconPlaceable.width) / 2f
                        val iconX = lerp(iconStartX, iconEndX, iconProgress)
                        val iconY = (boxHeight - iconPlaceable.height) / 2
                        val textX = iconX + iconPlaceable.width + iconTextGapPx
                        val textY = (boxHeight - textPlaceable.height) / 2

                        iconPlaceable.placeRelative(iconX.roundToInt(), iconY)
                        textPlaceable.placeRelative(textX.roundToInt(), textY)
                    }
                }
            }
        },
        modifier = modifier
    ) { measurables, constraints ->
        val maxWidth = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight
        val t = collapseProgress().coerceIn(0f, 1f)
        val morphT = widthMorphProgress()
        val startWidth = (maxWidth - heroHorizontalPaddingPx * 2f).coerceAtLeast(pinnedSizePx)
        val currentWidth = lerp(startWidth, pinnedSizePx, morphT)
            .roundToInt()
            .coerceIn(pinnedSizePx.roundToInt(), constraints.maxWidth.coerceAtLeast(pinnedSizePx.roundToInt()))
        val buttonPlaceable = measurables[0].measure(
            Constraints.fixed(width = currentWidth, height = heightPx)
        )
        val startRight = maxWidth - heroHorizontalPaddingPx
        val endRight = maxWidth - pinnedRightInsetPx
        val currentRight = lerp(startRight, endRight, t)
        val currentLeft = (currentRight - currentWidth).roundToInt().coerceAtLeast(0)

        layout(constraints.maxWidth, heightPx) {
            buttonPlaceable.placeRelative(currentLeft, 0)
        }
    }
}

@Composable
internal fun BookDetailPinnedHeader(
    book: Book,
    showReadCtaSlot: Boolean,
    collapseProgress: () -> Float,
    isInteractive: Boolean,
    onExpandToTop: () -> Unit,
    actionBar: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val cutEdgeColor = BookCardDefaults.rememberCutEdgeColor()
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh

    val creatorSummary = rememberPinnedCreatorText(book)
    val seriesLabel = rememberBookSeriesLabel(book)
    val subtitle = book.subtitle?.takeIf { it.isNotBlank() }
    val originalTitle = book.originalTitle?.takeIf { it.isNotBlank() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BookDetailDefaults.HeaderCardHorizontalPadding)
            .height(BookDetailDefaults.HeaderCardHeight)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val shadowProgress = ((collapseProgress() - 0.84f) / (0.98f - 0.84f)).coerceIn(0f, 1f)
                    shadowElevation = 6.dp.toPx() * shadowProgress
                    ambientShadowColor = Color.Black.copy(alpha = 0.22f * shadowProgress)
                    spotShadowColor = Color.Black.copy(alpha = 0.32f * shadowProgress)
                    shape = ExpressiveShapes.large
                    clip = false
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val morph = ((collapseProgress() - 0.44f) / (0.84f - 0.44f)).coerceIn(0f, 1f)
                        alpha = morph
                        compositingStrategy = if (morph > 0f && morph < 1f) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleX = lerp(0.96f, 1f, morph)
                        scaleY = lerp(0.94f, 1f, morph)
                    }
                    .clip(ExpressiveShapes.large)
                    .background(containerColor)
                    .border(0.5.dp, cutEdgeColor, ExpressiveShapes.large)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (isInteractive) Modifier.clickable(onClick = onExpandToTop) else Modifier)
                ) {
                    Spacer(modifier = Modifier.height(BookDetailDefaults.HeaderActionRowHeight))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(
                                start = BookDetailDefaults.HeaderInfoStartPadding,
                                end = BookDetailDefaults.HeaderInfoEndPadding,
                                top = BookDetailDefaults.HeaderInfoTopPadding,
                                bottom = BookDetailDefaults.HeaderInfoBottomPadding
                            )
                    ) {
                        // 左侧透明占位槽，宽度与高度严格对齐飞入后的封面尺寸
                        Spacer(
                            modifier = Modifier
                                .fillMaxHeight()
                                .aspectRatio(BUNKOBON_ASPECT_RATIO)
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        BookDetailPinnedInfoMeta(
                            subtitle = subtitle,
                            originalTitle = originalTitle,
                            creatorSummary = creatorSummary,
                            formatLabel = book.format.uppercase(),
                            seriesLabel = seriesLabel,
                            showReadCtaSlot = showReadCtaSlot,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
        }

        actionBar()
    }
}

@Composable
internal fun BookDetailTopActionBar(
    book: Book,
    isUploadingToCloud: Boolean,
    uploadProgress: Float?,
    isFinished: Boolean,
    isReparsing: Boolean,
    collapseProgress: () -> Float,
    showCollapsingTitle: Boolean,
    horizontalPadding: Dp,
    onBack: () -> Unit,
    onCopyTitle: () -> Unit,
    onCopyRemotePath: (String) -> Unit,
    onOpenTransfers: () -> Unit,
    modifier: Modifier = Modifier,
    onMarkComplete: (() -> Unit)? = null,
    onResetProgress: (() -> Unit)? = null,
    onReparseBook: (() -> Unit)? = null,
    onExportBook: (() -> Unit)? = null,
    onShareBook: (() -> Unit)? = null,
    onUploadToCloud: (() -> Unit)? = null,
    onReleaseLocalFile: (() -> Unit)? = null,
    onRequestRemove: (() -> Unit)? = null,
    onRequestPurge: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var showMoreMenu by remember { mutableStateOf(false) }
    var showOriginMenu by remember { mutableStateOf(false) }
    val cutEdgeColor = BookCardDefaults.rememberCutEdgeColor()
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val importOrigin = remember(book.sourceUri) { book.resolveImportOrigin() }
    val cloudRemotePath = remember(book.sourceUri, book.sourceDisplayPath) { book.extractCloudDirectoryPath() }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(BookDetailDefaults.HeaderActionRowHeight)
            .padding(horizontal = horizontalPadding)
    ) {
        HeaderFloatingIconButton(
            buttonColor = containerColor,
            cutEdgeColor = cutEdgeColor,
            collapseProgress = collapseProgress,
            onClick = onBack
        ) {
            Icon(
                imageVector = AperireIcons.ArrowBack,
                contentDescription = stringResource(R.string.reader_back),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }

        if (showCollapsingTitle) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .graphicsLayer {
                        val morph = ((collapseProgress() - 0.44f) / (0.84f - 0.44f)).coerceIn(0f, 1f)
                        alpha = morph
                        translationY = (1f - morph) * 6.dp.toPx()
                    }
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        Box {
            val originClickHandler: (() -> Unit)? = when {
                isUploadingToCloud -> onOpenTransfers
                importOrigin == BookImportOrigin.Local -> onUploadToCloud
                else -> {
                    { showOriginMenu = true }
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .then(
                        if (originClickHandler != null) {
                            Modifier.clickable(onClick = originClickHandler)
                        } else {
                            Modifier
                        }
                    )
            ) {
                BookImportOriginStatusGlyph(
                    origin = importOrigin,
                    isUploading = isUploadingToCloud,
                    uploadProgress = uploadProgress,
                    iconSize = 20.dp,
                    progressSize = 22.dp,
                    progressStrokeWidth = 2.2.dp,
                    progressWavelength = 8.dp,
                    progressWaveSpeed = 8.dp,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    progressColor = MaterialTheme.colorScheme.primary,
                    progressTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
                )
            }

            if (importOrigin.isCloud && !isUploadingToCloud) {
                MaterialTheme(shapes = Shapes(), typography = Typography()) {
                    DropdownMenuPopup(
                        expanded = showOriginMenu,
                        onDismissRequest = { showOriginMenu = false },
                    ) {
                        val hasRemotePath = !cloudRemotePath.isNullOrBlank()
                        val itemCount = if (hasRemotePath) 2 else 1
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShapes(),
                            modifier = Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            SelectableDropdownMenuItem(
                                text = { Text(stringResource(importOrigin.labelRes)) },
                                selected = false,
                                onClick = {},
                                enabled = false,
                                shapes = MenuDefaults.itemShape(index = 0, count = itemCount),
                            )
                            if (hasRemotePath) {
                                SelectableDropdownMenuItem(
                                    text = { Text(cloudRemotePath) },
                                    selected = false,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        showOriginMenu = false
                                        onCopyRemotePath(cloudRemotePath)
                                    },
                                    shapes = MenuDefaults.itemShape(index = 1, count = itemCount),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = AperireIcons.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Box {
            HeaderFloatingIconButton(
                buttonColor = containerColor,
                cutEdgeColor = cutEdgeColor,
                collapseProgress = collapseProgress,
                onClick = { showMoreMenu = true }
            ) {
                Icon(
                    imageVector = AperireIcons.MoreVert,
                    contentDescription = stringResource(R.string.book_detail_more_actions),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            BookDetailMoreDropdownMenu(
                expanded = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
                isFinished = isFinished,
                isReparsing = isReparsing,
                onCopyTitle = onCopyTitle,
                onMarkComplete = onMarkComplete,
                onResetProgress = onResetProgress,
                onReparseBook = onReparseBook,
                onExportBook = onExportBook,
                onShareBook = onShareBook,
                onUploadToCloud = onUploadToCloud,
                onReleaseLocalFile = onReleaseLocalFile,
                onRequestRemove = onRequestRemove,
                onRequestPurge = onRequestPurge
            )
        }
    }
}

@Composable
private fun BookDetailPinnedInfoMeta(
    subtitle: String?,
    originalTitle: String?,
    creatorSummary: String?,
    formatLabel: String,
    seriesLabel: String?,
    showReadCtaSlot: Boolean,
    modifier: Modifier = Modifier
) {
    val readCtaClearance = if (showReadCtaSlot) {
        BookDetailDefaults.ReadCtaPinnedSize + 12.dp
    } else {
        0.dp
    }
    // 按钮位于 86.dp 信息区底部 48.dp 区域；仅当副标题与原标题同时存在时，第 3 行创作者才会进入按钮上沿高度区间
    val creatorClearance = if (subtitle != null && originalTitle != null) {
        readCtaClearance
    } else {
        0.dp
    }

    Box(modifier = modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
        ) {
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (originalTitle != null) {
                Text(
                    text = originalTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (creatorSummary != null) {
                Text(
                    text = creatorSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (subtitle == null && originalTitle == null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = creatorClearance)
                )
            } else if (subtitle == null && originalTitle == null) {
                Text(
                    text = formatLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        if (seriesLabel != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(end = readCtaClearance)
                    .clip(PillShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = seriesLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HeaderFloatingIconButton(
    buttonColor: Color,
    cutEdgeColor: Color,
    collapseProgress: () -> Float,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Box(modifier = Modifier.size(40.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val shadowProgress = 1f - ((collapseProgress() - 0.26f) / (0.46f - 0.26f)).coerceIn(0f, 1f)
                    shadowElevation = 4.dp.toPx() * shadowProgress
                    ambientShadowColor = Color.Black.copy(alpha = 0.22f * shadowProgress)
                    spotShadowColor = Color.Black.copy(alpha = 0.32f * shadowProgress)
                    shape = CircleShape
                    clip = false
                }
        ) {
            Surface(
                shape = CircleShape,
                color = buttonColor,
                border = BorderStroke(0.5.dp, cutEdgeColor),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val bgAlpha = 1f - ((collapseProgress() - 0.44f) / (0.76f - 0.44f)).coerceIn(0f, 1f)
                        alpha = bgAlpha
                    }
            ) {}
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            icon()
        }
    }
}

@Composable
private fun rememberPinnedCreatorText(book: Book): String? {
    val illLabel = stringResource(R.string.book_detail_illustrator)
    val trlLabel = stringResource(R.string.book_detail_translator)

    return remember(book.author, book.illustrator, book.translator, illLabel, trlLabel) {
        book.author?.takeIf { it.isNotBlank() }
            ?: buildList {
                book.illustrator?.takeIf { it.isNotBlank() }?.let { add("$illLabel $it") }
                book.translator?.takeIf { it.isNotBlank() }?.let { add("$trlLabel $it") }
            }.takeIf { it.isNotEmpty() }?.joinToString("  ")
    }
}

@Composable
private fun rememberBookSeriesLabel(book: Book): String? {
    return remember(book.series, book.seriesPosition) {
        book.series?.takeIf { it.isNotBlank() }?.let { series ->
            val pos = book.seriesPosition
            if (pos != null && pos > 0f) {
                val posStr = if (pos % 1f == 0f) pos.toInt().toString() else pos.toString()
                "$series #$posStr"
            } else {
                series
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookDetailHeroSection(
    book: Book,
    seriesBooks: List<Book>,
    pagerState: PagerState,
    canSwipeHero: Boolean,
    showReadCtaSlot: Boolean,
    isScrubbingSeries: Boolean,
    onScrubbingSeriesChange: (Boolean) -> Unit,
    onScrubToExactPage: (Float) -> Unit,
    onFinishScrub: (Int) -> Unit,
    onStepToIndex: (Int) -> Unit,
    collapseOffset: () -> Float,
    collapseProgress: () -> Float,
    statusBarTop: Dp,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchByEntityLabel = stringResource(R.string.book_detail_search_by_entity)
    val isMultiVolumeSeries = seriesBooks.size >= 2
    val heroSwipeFlingBehavior = rememberBookDetailCarouselFlingBehavior(pagerState)
    val reverseSwipeDirection = ScrollableDefaults.reverseDirection(
        layoutDirection = LocalLayoutDirection.current,
        orientation = Orientation.Horizontal,
        reverseScrolling = false
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isMultiVolumeSeries) {
                    Modifier.scrollable(
                        state = pagerState,
                        orientation = Orientation.Horizontal,
                        enabled = canSwipeHero,
                        reverseDirection = reverseSwipeDirection,
                        flingBehavior = heroSwipeFlingBehavior
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                val offset = collapseOffset()
                val progress = collapseProgress()
                translationY = -offset * 0.30f
                alpha = 1f - (progress / 0.48f).coerceIn(0f, 1f)
            }
            .padding(
                start = BookDetailDefaults.HeroHorizontalPadding,
                end = BookDetailDefaults.HeroHorizontalPadding,
                top = statusBarTop + BookDetailDefaults.HeroTopPadding,
                bottom = BookDetailDefaults.HeroBottomPadding
            )
    ) {
        // 占位尺寸与顶层独立飞行的 BookCover 起始尺寸严格对齐
        Spacer(
            modifier = Modifier
                .width(BookDetailDefaults.HeroCoverWidth)
                .aspectRatio(BUNKOBON_ASPECT_RATIO)
        )

        if (isMultiVolumeSeries) {
            // 视觉间距收紧至 32dp，但通过叠层保持指示器完整 40dp 触摸热区（向下延伸覆盖标题顶部非交互留白）
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxWidth()
            ) {
                BookDetailHeroMetaContent(
                    targetBook = book,
                    searchByEntityLabel = searchByEntityLabel,
                    onSearchByEntity = onSearchByEntity,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = BookDetailDefaults.HeroIndicatorSlotHeight)
                        .animateContentSize(animationSpec = MotionTokens.smoothPlacement())
                        .pagerCoupledSlideFade(
                            pagerState = pagerState,
                            enabled = true,
                            maxShiftDp = 40.dp
                        )
                )
                BookDetailCarouselIndicator(
                    carouselBooks = seriesBooks,
                    pagerState = pagerState,
                    isScrubbing = isScrubbingSeries,
                    onScrubbingChange = onScrubbingSeriesChange,
                    onScrubToExactPage = onScrubToExactPage,
                    onFinishScrub = onFinishScrub,
                    onStepToIndex = onStepToIndex,
                    visualCenterOffsetY = BookDetailDefaults.HeroIndicatorVisualCenterOffsetY
                )
            }
        } else {
            Spacer(modifier = Modifier.height(16.dp))
            BookDetailHeroMetaContent(
                targetBook = book,
                searchByEntityLabel = searchByEntityLabel,
                onSearchByEntity = onSearchByEntity,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showReadCtaSlot) {
            Spacer(modifier = Modifier.height(BookDetailDefaults.HeroCtaTopSpacing))
            // 占位尺寸与顶层独立飞行的继续阅读按钮起始尺寸严格对齐
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BookDetailDefaults.ReadCtaHeight)
            )
        }
    }
}

/**
 * 将内容位移与透明度直接耦合到 [PagerState.currentPageOffsetFraction]（纯 Draw 阶段执行）：
 * 离开当前卷时随封面同向淡出微移，过中线 alpha=0 处无痕换卷后再从对侧滑入，
 * 避免 `AnimatedContent` 叠层重建子树导致快拖掉帧或生硬闪现。
 */
internal fun Modifier.pagerCoupledSlideFade(
    pagerState: PagerState,
    enabled: Boolean,
    maxShiftDp: Dp
): Modifier = if (!enabled) {
    this
} else {
    this.graphicsLayer {
        val offset = pagerState.currentPageOffsetFraction
        val normalized = (abs(offset) / 0.45f).coerceIn(0f, 1f)
        alpha = 1f - normalized * normalized
        translationX = -offset * maxShiftDp.toPx()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailHeroMetaContent(
    targetBook: Book,
    searchByEntityLabel: String,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = targetBook.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(0.92f)
        )

        val subtitle = targetBook.subtitle
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val originalTitle = targetBook.originalTitle
        if (!originalTitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = originalTitle,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.outline
            )
        }

        val author = targetBook.author?.trim()?.takeIf { it.isNotEmpty() }
        val illustrator = targetBook.illustrator?.trim()?.takeIf { it.isNotEmpty() }
        val illustratorNames = remember(illustrator) { parseBookSubjects(illustrator) }
        val translator = targetBook.translator?.trim()?.takeIf { it.isNotEmpty() }

        if (author != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = author,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(PillShape)
                    .clickable(onClickLabel = searchByEntityLabel) {
                        onSearchByEntity(
                            BookshelfSearchEntityFilter(
                                kind = BookshelfSearchSuggestionKind.Author,
                                value = author
                            )
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
        }

        if (illustrator != null || translator != null) {
            Spacer(modifier = Modifier.height(if (author != null) 2.dp else 6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(0.92f)
            ) {
                if (illustratorNames.size > 1) {
                    illustratorNames.forEach { artist ->
                        HeroSecondaryCredit(
                            roleLabel = stringResource(R.string.book_detail_illustrator),
                            names = artist,
                            onClickLabel = searchByEntityLabel,
                            onClick = {
                                onSearchByEntity(
                                    BookshelfSearchEntityFilter(
                                        kind = BookshelfSearchSuggestionKind.Illustrator,
                                        value = artist
                                    )
                                )
                            }
                        )
                    }
                } else if (illustrator != null) {
                    HeroSecondaryCredit(
                        roleLabel = stringResource(R.string.book_detail_illustrator),
                        names = illustrator,
                        onClickLabel = searchByEntityLabel,
                        onClick = {
                            onSearchByEntity(
                                BookshelfSearchEntityFilter(
                                    kind = BookshelfSearchSuggestionKind.Illustrator,
                                    value = illustrator
                                )
                            )
                        }
                    )
                }
                if (translator != null) {
                    HeroSecondaryCredit(
                        roleLabel = stringResource(R.string.book_detail_translator),
                        names = translator
                    )
                }
            }
        }

        val seriesName = targetBook.series?.trim()?.takeIf { it.isNotEmpty() }
        val seriesLabel = rememberBookSeriesLabel(targetBook)
        if (seriesLabel != null && seriesName != null) {
            Spacer(modifier = Modifier.height(10.dp))
            StaticInfoPill(
                text = seriesLabel,
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClickLabel = searchByEntityLabel,
                onClick = {
                    onSearchByEntity(
                        BookshelfSearchEntityFilter(
                            kind = BookshelfSearchSuggestionKind.Series,
                            value = seriesName
                        )
                    )
                }
            )
        }
    }
}

@Composable
private fun HeroSecondaryCredit(
    roleLabel: String,
    names: String,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    val labelStyle = SpanStyle(
        color = MaterialTheme.colorScheme.outline,
        fontSize = MaterialTheme.typography.labelSmall.fontSize,
        fontWeight = FontWeight.Normal
    )
    val nameStyle = SpanStyle(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = MaterialTheme.typography.bodySmall.fontSize
    )
    val text = remember(roleLabel, names, labelStyle, nameStyle) {
        buildAnnotatedString {
            withStyle(labelStyle) {
                append(roleLabel)
            }
            append(' ')
            withStyle(nameStyle) {
                append(names)
            }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(PillShape)
                        .clickable(onClickLabel = onClickLabel, onClick = onClick)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                } else {
                    Modifier.padding(vertical = 2.dp)
                }
            )
    )
}

@Composable
internal fun StaticInfoPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.then(
            if (onClick != null) {
                Modifier
                    .clip(PillShape)
                    .clickable(onClickLabel = onClickLabel, onClick = onClick)
            } else {
                Modifier
            }
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun BookDetailMoreDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    isFinished: Boolean,
    isReparsing: Boolean,
    onCopyTitle: () -> Unit,
    onMarkComplete: (() -> Unit)? = null,
    onResetProgress: (() -> Unit)? = null,
    onReparseBook: (() -> Unit)? = null,
    onExportBook: (() -> Unit)? = null,
    onShareBook: (() -> Unit)? = null,
    onUploadToCloud: (() -> Unit)? = null,
    onReleaseLocalFile: (() -> Unit)? = null,
    onRequestRemove: (() -> Unit)? = null,
    onRequestPurge: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val uploadToCloudLabel = stringResource(R.string.book_detail_upload_to_cloud)
    val copyTitleLabel = stringResource(R.string.book_detail_copy_title)
    val exportFileLabel = stringResource(R.string.book_detail_export_file)
    val shareFileLabel = stringResource(R.string.book_detail_share_file)
    val reparseBookLabel = stringResource(R.string.book_detail_reparse_book)
    val markFinishedLabel = stringResource(R.string.book_detail_mark_finished)
    val resetProgressLabel = stringResource(R.string.book_detail_reset_progress)
    val releaseLocalFileLabel = stringResource(R.string.book_detail_action_release_local_file)
    val removeFromShelfLabel = stringResource(R.string.book_detail_remove_from_shelf)
    val purgeRecordLabel = stringResource(R.string.book_purge_record_action)

    val mainActions = buildList {
        if (onUploadToCloud != null) {
            add(BookDetailMenuAction(uploadToCloudLabel, AperireIcons.CloudUpload) { onUploadToCloud() })
        }
        add(BookDetailMenuAction(copyTitleLabel, AperireIcons.ContentCopy) { onCopyTitle() })
        if (onExportBook != null) {
            add(BookDetailMenuAction(exportFileLabel, AperireIcons.Output) { onExportBook() })
        }
        if (onShareBook != null) {
            add(BookDetailMenuAction(shareFileLabel, AperireIcons.Share) { onShareBook() })
        }
        if (onReparseBook != null) {
            add(
                BookDetailMenuAction(
                    label = reparseBookLabel,
                    icon = AperireIcons.Refresh,
                    enabled = !isReparsing,
                ) { onReparseBook() }
            )
        }
    }
    val progressActions = buildList {
        if (onMarkComplete != null) {
            add(
                BookDetailMenuAction(
                    label = markFinishedLabel,
                    icon = AperireIcons.CheckCircleOutline,
                    enabled = !isFinished,
                ) { onMarkComplete() }
            )
        }
        if (onResetProgress != null) {
            add(BookDetailMenuAction(resetProgressLabel, AperireIcons.RestartAlt) { onResetProgress() })
        }
    }
    val destructiveActions = buildList {
        if (onReleaseLocalFile != null) {
            add(BookDetailMenuAction(releaseLocalFileLabel, AperireIcons.FolderDelete) { onReleaseLocalFile() })
        }
        if (onRequestRemove != null) {
            add(BookDetailMenuAction(removeFromShelfLabel, AperireIcons.Delete) { onRequestRemove() })
        }
        if (onRequestPurge != null) {
            add(BookDetailMenuAction(purgeRecordLabel, AperireIcons.DeleteForever) { onRequestPurge() })
        }
    }
    val hasProgressSection = progressActions.isNotEmpty()
    val hasDestructiveFooter = destructiveActions.isNotEmpty()
    val groupCount = 1 + (if (hasProgressSection) 1 else 0) + (if (hasDestructiveFooter) 1 else 0)
    val destructiveGroupIndex = 1 + (if (hasProgressSection) 1 else 0)

    MaterialTheme(shapes = Shapes(), typography = Typography()) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
        ) {
            val bodyMaxHeight = if (hasDestructiveFooter) 260.dp else 420.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = bodyMaxHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = groupCount)) {
                    mainActions.forEachIndexed { index, action ->
                        SelectableDropdownMenuItem(
                            text = { Text(action.label) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onDismissRequest()
                                action.onClick()
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = mainActions.size),
                            leadingIcon = {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null
                                )
                            },
                            enabled = action.enabled,
                        )
                    }
                }
                if (hasProgressSection) {
                    Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = groupCount)) {
                        progressActions.forEachIndexed { index, action ->
                            SelectableDropdownMenuItem(
                                text = { Text(action.label) },
                                selected = false,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onDismissRequest()
                                    action.onClick()
                                },
                                shapes = MenuDefaults.itemShape(index = index, count = progressActions.size),
                                leadingIcon = {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = null
                                    )
                                },
                                enabled = action.enabled,
                            )
                        }
                    }
                }
            }
            if (hasDestructiveFooter) {
                Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = destructiveGroupIndex, count = groupCount)) {
                    destructiveActions.forEachIndexed { index, action ->
                        SelectableDropdownMenuItem(
                            text = { Text(action.label) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onDismissRequest()
                                action.onClick()
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = destructiveActions.size),
                            leadingIcon = {
                                Icon(
                                    imageVector = action.icon,
                                    contentDescription = null
                                )
                            },
                            enabled = action.enabled,
                            colors = MenuDefaults.selectableItemColors(
                                textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error,
                                trailingContentColor = MaterialTheme.colorScheme.error,
                            ),
                        )
                    }
                }
            }
        }
    }
}

private data class BookDetailMenuAction(
    val label: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)
