package com.dollchestra.aperire.ui.reader.engine

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.reader.DampedPullDirection
import com.dollchestra.aperire.domain.reader.DampedPullStep
import com.dollchestra.aperire.domain.reader.DampedPullTracker
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

const val BOOK_SWITCH_PULL_THRESHOLD_MULTIPLIER: Float = 1.35f

@Immutable
data class DampedPullBookTarget(
    val bookId: Long,
    val title: String,
    val coverPath: String?,
    val isNext: Boolean
)

internal fun Book.toDampedPullTarget(isNext: Boolean): DampedPullBookTarget =
    DampedPullBookTarget(
        bookId = id,
        title = title,
        coverPath = coverPath,
        isNext = isNext,
    )

private object DampedPullDefaults {
    val IndicatorEdgeMargin = 32.dp
    val ShadowBleedPadding = 16.dp
    const val BaseOffsetDp = 28f
    const val ElasticOvershootGain = 12f
    const val ExitDriftDp = 14f
    const val RestScale = 0.85f
    const val PullingScaleBase = 0.90f
    const val PullingScaleSpan = 0.10f
    const val ThresholdScaleBoost = 1.12f
    const val BookThresholdScaleBoost = 1.05f
    const val VisibilityEpsilon = 0.005f
    val ContainerSize = 56.dp
    val ContainerPadding = 6.dp
    val ProgressSize = 44.dp
    val ArrowSize = 20.dp
    val BookCapsuleCornerRadius = 28.dp
    val BookProgressSize = 36.dp
    val BookArrowSize = 18.dp
    val BookCoverWidth = 28.dp
    val BookCoverHeight = 38.dp
    val BookCoverCornerRadius = 6.dp
    val BookTextMaxWidthVertical = 200.dp
    val BookTextMaxWidthHorizontal = 152.dp
}

@Stable
class DampedPullController(
    private val tracker: DampedPullTracker = DampedPullTracker()
) {
    var isVisible by mutableStateOf(false)
        private set

    var isOverlayRendered by mutableStateOf(false)
        internal set

    // 退场淡出期冻结末帧视觉进度、方向与跨书目标，避免松手瞬间圆环归零、位置跳移或形态闪切。
    internal var displayProgress by mutableFloatStateOf(0f)
        private set

    val progress: Float
        get() = if (isVisible) displayProgress else 0f

    var direction by mutableStateOf(DampedPullDirection.Up)
        private set

    var bookTarget by mutableStateOf<DampedPullBookTarget?>(null)
        private set

    fun onPullDelta(
        rawDeltaPx: Float,
        pullDirection: DampedPullDirection,
        thresholdPx: Float,
        onBoundaryHaptic: () -> Unit,
        bookTarget: DampedPullBookTarget? = null
    ): DampedPullStep {
        val effectiveThresholdPx = if (bookTarget != null) {
            thresholdPx * BOOK_SWITCH_PULL_THRESHOLD_MULTIPLIER
        } else {
            thresholdPx
        }
        val step = tracker.onPullDelta(rawDeltaPx, pullDirection, effectiveThresholdPx)
        isVisible = step.isActive
        if (step.isActive) {
            displayProgress = step.progress
            direction = step.direction
            this.bookTarget = bookTarget
        } else {
            displayProgress = 0f
        }
        if (step.shouldTriggerBoundaryHaptic) {
            onBoundaryHaptic()
        }
        return step
    }

    fun onRelease(
        isRtl: Boolean = false,
        onTurnHaptic: () -> Unit,
        onPrevChapter: () -> Unit,
        onNextChapter: () -> Unit,
        onPrevBook: (() -> Unit)? = null,
        onNextBook: (() -> Unit)? = null
    ): Boolean {
        val activeBookTarget = if (isVisible) bookTarget else null
        val triggeredDirection = tracker.onRelease()
        isVisible = false
        if (triggeredDirection != null) {
            onTurnHaptic()
            if (activeBookTarget != null) {
                if (activeBookTarget.isNext) {
                    onNextBook?.invoke()
                } else {
                    onPrevBook?.invoke()
                }
            } else if (triggeredDirection.isNextChapter(isRtl)) {
                onNextChapter()
            } else {
                onPrevChapter()
            }
            return true
        }
        return false
    }

    fun reset() {
        tracker.reset()
        isVisible = false
    }
}

@Composable
fun BoxScope.DampedPullOverlay(
    controller: DampedPullController,
    modifier: Modifier = Modifier
) {
    val dir = controller.direction
    val alignment = when (dir) {
        DampedPullDirection.Down -> Alignment.TopCenter
        DampedPullDirection.Up -> Alignment.BottomCenter
        DampedPullDirection.Right -> Alignment.CenterStart
        DampedPullDirection.Left -> Alignment.CenterEnd
    }
    val edgePaddingModifier = when (dir) {
        DampedPullDirection.Down -> Modifier.statusBarsPadding().padding(top = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Up -> Modifier.navigationBarsPadding().padding(bottom = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Right -> Modifier.padding(start = DampedPullDefaults.IndicatorEdgeMargin)
        DampedPullDirection.Left -> Modifier.padding(end = DampedPullDefaults.IndicatorEdgeMargin)
    }

    DampedPullIndicator(
        progressProvider = { controller.displayProgress },
        visible = controller.isVisible,
        direction = dir,
        bookTarget = controller.bookTarget,
        onRenderedChange = { controller.isOverlayRendered = it },
        modifier = modifier
            .align(alignment)
            .then(edgePaddingModifier)
    )
}

@Composable
fun DampedPullIndicator(
    progressProvider: () -> Float,
    visible: Boolean,
    direction: DampedPullDirection,
    modifier: Modifier = Modifier,
    bookTarget: DampedPullBookTarget? = null,
    onRenderedChange: ((Boolean) -> Unit)? = null
) {
    val latestOnRenderedChange by rememberUpdatedState(onRenderedChange)
    val visibilityState = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) MotionTokens.BouncyInteractiveFloat else MotionTokens.SnappyNoBounceFloat,
        label = "DampedVisibility",
    )
    val isRendered by remember(visible) {
        derivedStateOf { visible || visibilityState.value > DampedPullDefaults.VisibilityEpsilon }
    }

    if (latestOnRenderedChange != null) {
        LaunchedEffect(isRendered) {
            latestOnRenderedChange?.invoke(isRendered)
        }
        DisposableEffect(Unit) {
            onDispose { latestOnRenderedChange?.invoke(false) }
        }
    }
    if (!isRendered) return

    val isThresholdReached by remember(progressProvider) {
        derivedStateOf { progressProvider() >= 1f }
    }
    val thresholdState = animateFloatAsState(
        targetValue = if (isThresholdReached) 1f else 0f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "DampedThreshold",
    )

    val isVertical = direction.isVertical
    val isPositiveEdge = direction.isPositiveEdge
    val baseRotation = when (direction) {
        DampedPullDirection.Up -> 0f
        DampedPullDirection.Down -> 180f
        DampedPullDirection.Left -> 270f
        DampedPullDirection.Right -> 90f
    }
    val boostSpan = (if (bookTarget != null) {
        DampedPullDefaults.BookThresholdScaleBoost
    } else {
        DampedPullDefaults.ThresholdScaleBoost
    }) - 1f

    val shape = if (bookTarget != null) {
        RoundedCornerShape(DampedPullDefaults.BookCapsuleCornerRadius)
    } else {
        CircleShape
    }
    val restSurfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
    val activeSurfaceColor = MaterialTheme.colorScheme.primaryContainer
    val contentColor = if (isThresholdReached) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                val vis = visibilityState.value
                val clampedVis = vis.coerceIn(0f, 1f)
                val rawProgress = progressProvider()
                val clampedProgress = rawProgress.coerceIn(0f, 1f)
                val baseOffset = (1f - clampedProgress) * DampedPullDefaults.BaseOffsetDp
                val elasticOvershoot = (rawProgress - 1f).coerceAtLeast(0f) * DampedPullDefaults.ElasticOvershootGain
                val exitDrift = (1f - clampedVis) * DampedPullDefaults.ExitDriftDp
                val netOffset = baseOffset - elasticOvershoot + exitDrift
                val offsetPx = (if (isPositiveEdge) netOffset else -netOffset).dp.toPx()
                if (isVertical) {
                    translationY = offsetPx
                    translationX = 0f
                } else {
                    translationX = offsetPx
                    translationY = 0f
                }

                val visScale = DampedPullDefaults.RestScale + (1f - DampedPullDefaults.RestScale) * vis
                val pullScale = DampedPullDefaults.PullingScaleBase + clampedProgress * DampedPullDefaults.PullingScaleSpan
                val scale = visScale * pullScale * (1f + thresholdState.value * boostSpan)
                scaleX = scale
                scaleY = scale
                alpha = clampedVis
            }
            .padding(DampedPullDefaults.ShadowBleedPadding)
            .aperireDropShadow(shape = shape, level = AperireShadowLevel.Floating)
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                onDrawBehind {
                    val tone = thresholdState.value.coerceIn(0f, 1f)
                    drawOutline(
                        outline = outline,
                        color = lerp(restSurfaceColor, activeSurfaceColor, tone),
                    )
                }
            }
    ) {
        if (bookTarget != null) {
            DampedPullBookCapsuleContent(
                bookTarget = bookTarget,
                progressProvider = progressProvider,
                isVertical = isVertical,
                isThresholdReached = isThresholdReached,
                arrowRotationProvider = { baseRotation + thresholdState.value * 180f },
                contentColor = contentColor,
            )
        } else {
            Box(
                modifier = Modifier
                    .size(DampedPullDefaults.ContainerSize)
                    .padding(DampedPullDefaults.ContainerPadding),
                contentAlignment = Alignment.Center,
            ) {
                DampedPullProgressRing(
                    progressProvider = progressProvider,
                    arrowRotationProvider = { baseRotation + thresholdState.value * 180f },
                    contentColor = contentColor,
                    ringSize = DampedPullDefaults.ProgressSize,
                    arrowSize = DampedPullDefaults.ArrowSize,
                )
            }
        }
    }
}

@Composable
private fun DampedPullProgressRing(
    progressProvider: () -> Float,
    arrowRotationProvider: () -> Float,
    contentColor: Color,
    ringSize: Dp,
    arrowSize: Dp,
) {
    Box(
        modifier = Modifier.size(ringSize),
        contentAlignment = Alignment.Center,
    ) {
        CircularWavyProgressIndicator(
            progress = { progressProvider().coerceIn(0f, 1f) },
            color = contentColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
            modifier = Modifier.size(ringSize),
        )
        Icon(
            imageVector = AperireIcons.KeyboardArrowUp,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .size(arrowSize)
                .graphicsLayer { rotationZ = arrowRotationProvider() },
        )
    }
}

@Composable
private fun DampedPullBookCapsuleContent(
    bookTarget: DampedPullBookTarget,
    progressProvider: () -> Float,
    isVertical: Boolean,
    isThresholdReached: Boolean,
    arrowRotationProvider: () -> Float,
    contentColor: Color,
) {
    val actionLabel = stringResource(
        when {
            bookTarget.isNext && isThresholdReached -> R.string.reader_pull_release_next_book
            bookTarget.isNext -> R.string.reader_pull_next_book
            isThresholdReached -> R.string.reader_pull_release_prev_book
            else -> R.string.reader_pull_prev_book
        }
    )
    val titleColor = if (isThresholdReached) contentColor else MaterialTheme.colorScheme.onSurface
    val eyebrowColor = if (isThresholdReached) {
        contentColor.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
    ) {
        DampedPullProgressRing(
            progressProvider = progressProvider,
            arrowRotationProvider = arrowRotationProvider,
            contentColor = contentColor,
            ringSize = DampedPullDefaults.BookProgressSize,
            arrowSize = DampedPullDefaults.BookArrowSize,
        )

        BookCoverArtwork(
            title = bookTarget.title,
            bookId = bookTarget.bookId,
            coverPath = bookTarget.coverPath,
            shape = RoundedCornerShape(DampedPullDefaults.BookCoverCornerRadius),
            showSpineLine = false,
            enforceAspectRatio = false,
            modifier = Modifier.size(
                width = DampedPullDefaults.BookCoverWidth,
                height = DampedPullDefaults.BookCoverHeight
            )
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.widthIn(
                max = if (isVertical) {
                    DampedPullDefaults.BookTextMaxWidthVertical
                } else {
                    DampedPullDefaults.BookTextMaxWidthHorizontal
                }
            )
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = eyebrowColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = bookTarget.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DampedPullIndicatorPullingPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(24.dp)) {
            DampedPullIndicator(
                progressProvider = { 0.75f },
                visible = true,
                direction = DampedPullDirection.Down
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DampedPullIndicatorThresholdReachedPreview() {
    AperireTheme {
        Box(modifier = Modifier.padding(24.dp)) {
            DampedPullIndicator(
                progressProvider = { 1.2f },
                visible = true,
                direction = DampedPullDirection.Up
            )
        }
    }
}
