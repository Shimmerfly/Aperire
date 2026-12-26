package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.PredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.rememberLatchedBackProgress
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

private val MARQUEE_INITIAL_DELAY = 1500.milliseconds
private val MARQUEE_VELOCITY = 28.dp
private val MARQUEE_SPACING = 32.dp
private val MARQUEE_EDGE_FADE_WIDTH = 20.dp
private val TOP_BAR_BACK_PARALLAX_OFFSET = 36.dp
private const val TOP_BAR_BACK_ALPHA_FACTOR = 0.85f
private const val TOP_BAR_BACK_SCALE_FACTOR = 0.04f
private val TOP_BAR_BACK_TRANSFORM_ORIGIN = TransformOrigin(0.5f, 0f)

@Composable
fun ReaderTopBar(
    visible: Boolean,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backProgressState: PredictiveBackProgressState? = null,
    isBackTarget: () -> Boolean = { true },
    onOpenDetail: (() -> Unit)? = null,
    showAddToShelf: Boolean = false,
    isAddingToShelf: Boolean = false,
    onAddToShelf: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { -it }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { -it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = modifier
    ) {
        ReportSnapshotObstruction()
        val backProgress = rememberLatchedBackProgress(
            progressState = backProgressState,
            visible = visible,
            isActiveTarget = isBackTarget,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = backProgress()
                    if (p > 0f) {
                        alpha = (1f - p * TOP_BAR_BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                        translationY = -p * TOP_BAR_BACK_PARALLAX_OFFSET.toPx()
                        val scale = 1f - p * TOP_BAR_BACK_SCALE_FACTOR
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TOP_BAR_BACK_TRANSFORM_ORIGIN
                    }
                }
                .displayCutoutPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .statusBarsPadding()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = AperireShadowLevel.Floating.bleedTop,
                    bottom = AperireShadowLevel.Floating.bleedBottom
                ),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Floating)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AperireIcons.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    ReaderTopBarTitle(
                        title = title,
                        visible = visible,
                        modifier = Modifier.weight(1f)
                    )
                    if (showAddToShelf && onAddToShelf != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        FilledTonalButton(
                            onClick = onAddToShelf,
                            enabled = !isAddingToShelf,
                            shape = PillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(34.dp),
                        ) {
                            if (isAddingToShelf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = AperireIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.reader_add_to_shelf),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (onOpenDetail != null) {
                        IconButton(onClick = onOpenDetail) {
                            Icon(
                                imageVector = AperireIcons.Info,
                                contentDescription = stringResource(R.string.book_detail_title)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTopBarTitle(
    title: String,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val spacingPx = with(density) { MARQUEE_SPACING.toPx() }
    val velocityPxPerSec = with(density) { MARQUEE_VELOCITY.toPx() }
    val edgeFadeWidthPx = with(density) { MARQUEE_EDGE_FADE_WIDTH.toPx() }

    var textWidthPx by remember { mutableIntStateOf(0) }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    val isOverflowing = textWidthPx > viewportWidthPx && viewportWidthPx > 0
    val cyclePx = if (isOverflowing) textWidthPx + spacingPx else 0f
    val scrollOffset = remember { Animatable(0f) }

    LaunchedEffect(visible, title, isOverflowing, cyclePx, velocityPxPerSec) {
        scrollOffset.snapTo(0f)
        if (!visible || cyclePx <= 0f || velocityPxPerSec <= 0f) {
            return@LaunchedEffect
        }
        delay(MARQUEE_INITIAL_DELAY)
        val durationMs = ((cyclePx / velocityPxPerSec) * 1000f).roundToInt().coerceAtLeast(1)
        scrollOffset.animateTo(
            targetValue = cyclePx,
            animationSpec = tween(durationMillis = durationMs, easing = LinearEasing)
        )
        scrollOffset.snapTo(0f)
    }

    Layout(
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.onSizeChanged { size ->
                    if (textWidthPx != size.width) textWidthPx = size.width
                }
            )
        },
        modifier = modifier
            .onSizeChanged { size ->
                if (viewportWidthPx != size.width) viewportWidthPx = size.width
            }
            .clipToBounds()
            .graphicsLayer {
                if (isOverflowing) {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
            }
            .marqueeEdgeFadeDraw(
                isOverflowing = isOverflowing,
                cyclePx = cyclePx,
                edgeFadeWidthPx = edgeFadeWidthPx,
                offsetProvider = { scrollOffset.value }
            )
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(
            constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity)
        )
        val layoutWidth = constraints.constrainWidth(placeable.width)
        layout(layoutWidth, placeable.height) {
            placeable.placeRelative(0, 0)
        }
    }
}

private fun Modifier.marqueeEdgeFadeDraw(
    isOverflowing: Boolean,
    cyclePx: Float,
    edgeFadeWidthPx: Float,
    offsetProvider: () -> Float
): Modifier = drawWithCache {
    val effectiveFadePx = edgeFadeWidthPx.coerceAtMost(size.width * 0.25f)
    val leftBrush = if (effectiveFadePx > 0f) {
        Brush.horizontalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startX = 0f,
            endX = effectiveFadePx
        )
    } else {
        null
    }
    val rightStartX = size.width - effectiveFadePx
    val rightBrush = if (effectiveFadePx > 0f) {
        Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startX = rightStartX,
            endX = size.width
        )
    } else {
        null
    }
    val fadeSize = Size(effectiveFadePx, size.height)
    val rightTopLeft = Offset(rightStartX, 0f)

    onDrawWithContent {
        val offset = offsetProvider()
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val direction = if (isRtl) 1f else -1f
        if (isOverflowing && offset > 0f && cyclePx > 0f) {
            withTransform({ translate(left = direction * offset) }) {
                this@onDrawWithContent.drawContent()
            }
            withTransform({ translate(left = direction * (offset - cyclePx)) }) {
                this@onDrawWithContent.drawContent()
            }
        } else {
            drawContent()
        }
        if (isOverflowing && effectiveFadePx > 0f) {
            val remaining = (cyclePx - offset).coerceAtLeast(0f)
            val leadingFadeAlpha = (minOf(offset, remaining) / effectiveFadePx).coerceIn(0f, 1f)
            val leftAlpha = if (isRtl) 1f else leadingFadeAlpha
            val rightAlpha = if (isRtl) leadingFadeAlpha else 1f
            if (leftAlpha > 0f && leftBrush != null) {
                drawRect(
                    brush = leftBrush,
                    topLeft = Offset.Zero,
                    size = fadeSize,
                    alpha = leftAlpha,
                    blendMode = BlendMode.DstOut
                )
            }
            if (rightAlpha > 0f && rightBrush != null) {
                drawRect(
                    brush = rightBrush,
                    topLeft = rightTopLeft,
                    size = fadeSize,
                    alpha = rightAlpha,
                    blendMode = BlendMode.DstOut
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderTopBarPreview() {
    AperireTheme {
        ReaderTopBar(
            visible = true,
            title = "魔女之夜 第一章 序幕",
            onBack = {},
            onOpenDetail = {}
        )
    }
}
