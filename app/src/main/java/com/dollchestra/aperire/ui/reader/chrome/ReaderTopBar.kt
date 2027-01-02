package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuActionGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.PredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneListShape
import com.dollchestra.aperire.ui.designsystem.kit.rememberLatchedBackProgress
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import com.dollchestra.aperire.ui.reader.rememberReaderChromePalette
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

private val MARQUEE_INITIAL_DELAY = 1500.milliseconds
private val MARQUEE_VELOCITY = 28.dp
private val MARQUEE_SPACING = 32.dp
private val MARQUEE_EDGE_FADE_WIDTH = 20.dp
private val TOP_BAR_BACK_PARALLAX_OFFSET = 32.dp
private const val TOP_BAR_BACK_ALPHA_FACTOR = 0.85f
private const val TOP_BAR_PEEK_ALPHA = 0.18f
private val TOP_BAR_BACK_TRANSFORM_ORIGIN = TransformOrigin(0.5f, 0f)
private val TOP_BAR_CONTENT_HEIGHT = 54.dp

@Immutable
data class ReaderTopBarActions(
    val onSearch: (() -> Unit)? = null,
    val isBookmarked: Boolean = false,
    val onToggleBookmark: (() -> Unit)? = null,
    val onOpenDetail: (() -> Unit)? = null,
    val onOpenGallery: (() -> Unit)? = null,
    val onOpenNote: (() -> Unit)? = null,
    val showAddToShelf: Boolean = false,
    val isAddingToShelf: Boolean = false,
    val onAddToShelf: (() -> Unit)? = null,
)

@Composable
fun ReaderTopBar(
    visible: Boolean,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    isPeeking: Boolean = false,
    backProgressState: PredictiveBackProgressState? = null,
    isBackTarget: () -> Boolean = { true },
    topBarActions: ReaderTopBarActions = ReaderTopBarActions(),
) {
    val chromePalette = rememberReaderChromePalette()
    val haptics = AperireHaptics.current
    var overflowMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) overflowMenuExpanded = false
    }

    val peekAlpha by animateFloatAsState(
        targetValue = if (isPeeking) TOP_BAR_PEEK_ALPHA else 1f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "reader_top_bar_peek_alpha",
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { -it },
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { -it },
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = modifier,
    ) {
        ReportSnapshotObstruction()
        val backProgress = rememberLatchedBackProgress(
            progressState = backProgressState,
            visible = visible,
            isActiveTarget = isBackTarget,
        )
        Surface(
            shape = StandaloneListShape.copy(topStart = CornerSize(0.dp), topEnd = CornerSize(0.dp)),
            color = chromePalette.surface,
            contentColor = chromePalette.content,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = backProgress()
                    val backAlpha = (1f - p * TOP_BAR_BACK_ALPHA_FACTOR).coerceIn(0f, 1f)
                    alpha = backAlpha * peekAlpha
                    if (p > 0f) {
                        translationY = -p * TOP_BAR_BACK_PARALLAX_OFFSET.toPx()
                        transformOrigin = TOP_BAR_BACK_TRANSFORM_ORIGIN
                    }
                },
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.statusBars
                                .union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                                .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
                        )
                        .height(TOP_BAR_CONTENT_HEIGHT)
                        .padding(start = 4.dp, end = 6.dp),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AperireIcons.ArrowBack,
                            contentDescription = stringResource(R.string.reader_back),
                            tint = chromePalette.content,
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 4.dp),
                    ) {
                        ReaderTopBarTitle(
                            title = title,
                            visible = visible,
                            color = chromePalette.content,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = chromePalette.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (topBarActions.showAddToShelf && topBarActions.onAddToShelf != null) {
                        Spacer(modifier = Modifier.width(4.dp))
                        FilledTonalButton(
                            onClick = topBarActions.onAddToShelf,
                            enabled = !topBarActions.isAddingToShelf,
                            shape = PillShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            if (topBarActions.isAddingToShelf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = AperireIcons.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = stringResource(R.string.reader_add_to_shelf),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    topBarActions.onSearch?.let { onSearch ->
                        IconButton(
                            onClick = {
                                haptics.click()
                                onSearch()
                            },
                        ) {
                            Icon(
                                imageVector = AperireIcons.Search,
                                contentDescription = stringResource(R.string.reader_action_search),
                                tint = chromePalette.content,
                            )
                        }
                    }

                    topBarActions.onToggleBookmark?.let { onToggleBookmark ->
                        IconButton(
                            onClick = {
                                haptics.toggle(!topBarActions.isBookmarked)
                                onToggleBookmark()
                            },
                        ) {
                            Icon(
                                imageVector = if (topBarActions.isBookmarked) {
                                    AperireIcons.Bookmark
                                } else {
                                    AperireIcons.BookmarkBorder
                                },
                                contentDescription = stringResource(R.string.reader_action_bookmark),
                                tint = if (topBarActions.isBookmarked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    chromePalette.content
                                },
                            )
                        }
                    }

                    val hasOverflowItems = topBarActions.onOpenDetail != null ||
                        topBarActions.onOpenGallery != null ||
                        topBarActions.onOpenNote != null
                    if (hasOverflowItems) {
                        Box {
                            IconButton(
                                onClick = {
                                    haptics.click()
                                    overflowMenuExpanded = true
                                },
                            ) {
                                Icon(
                                    imageVector = AperireIcons.MoreVert,
                                    contentDescription = stringResource(R.string.reader_top_more_options),
                                    tint = chromePalette.content,
                                )
                            }
                            ReaderTopBarOverflowMenu(
                                expanded = overflowMenuExpanded,
                                onDismiss = { overflowMenuExpanded = false },
                                topBarActions = topBarActions,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTopBarOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    topBarActions: ReaderTopBarActions,
) {
    val detailLabel = stringResource(R.string.book_detail_title)
    val galleryLabel = stringResource(R.string.reader_action_gallery)
    val noteLabel = stringResource(R.string.reader_action_note)
    val menuActions = buildList {
        topBarActions.onOpenDetail?.let { openDetail ->
            add(
                AperireMenuAction(
                    label = detailLabel,
                    icon = AperireIcons.Info,
                    onClick = {
                        onDismiss()
                        openDetail()
                    },
                ),
            )
        }
        topBarActions.onOpenGallery?.let { openGallery ->
            add(
                AperireMenuAction(
                    label = galleryLabel,
                    icon = AperireIcons.PhotoLibrary,
                    onClick = {
                        onDismiss()
                        openGallery()
                    },
                ),
            )
        }
        topBarActions.onOpenNote?.let { openNote ->
            add(
                AperireMenuAction(
                    label = noteLabel,
                    icon = AperireIcons.EditNote,
                    onClick = {
                        onDismiss()
                        openNote()
                    },
                ),
            )
        }
    }
    if (menuActions.isEmpty()) return

    AperirePopoverMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        alignment = PopoverAlignment.End,
        width = 168.dp,
    ) {
        AperireMenuActionGroup(actions = menuActions)
    }
}

@Composable
private fun ReaderTopBarTitle(
    title: String,
    visible: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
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
            animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
        )
        scrollOffset.snapTo(0f)
    }

    Layout(
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = color,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.onSizeChanged { size ->
                    if (textWidthPx != size.width) textWidthPx = size.width
                },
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
                offsetProvider = { scrollOffset.value },
            ),
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(
            constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity),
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
    offsetProvider: () -> Float,
): Modifier = drawWithCache {
    val effectiveFadePx = edgeFadeWidthPx.coerceAtMost(size.width * 0.25f)
    val leftBrush = if (effectiveFadePx > 0f) {
        Brush.horizontalGradient(
            colors = listOf(Color.Black, Color.Transparent),
            startX = 0f,
            endX = effectiveFadePx,
        )
    } else {
        null
    }
    val rightStartX = size.width - effectiveFadePx
    val rightBrush = if (effectiveFadePx > 0f) {
        Brush.horizontalGradient(
            colors = listOf(Color.Transparent, Color.Black),
            startX = rightStartX,
            endX = size.width,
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
                    blendMode = BlendMode.DstOut,
                )
            }
            if (rightAlpha > 0f && rightBrush != null) {
                drawRect(
                    brush = rightBrush,
                    topLeft = rightTopLeft,
                    size = fadeSize,
                    alpha = rightAlpha,
                    blendMode = BlendMode.DstOut,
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
            title = "山海回声录",
            subtitle = "林疏影 · 第 5/16 章 · 35.2%",
            onBack = {},
            topBarActions = ReaderTopBarActions(
                onSearch = {},
                isBookmarked = true,
                onToggleBookmark = {},
                onOpenDetail = {},
                onOpenGallery = {},
                onOpenNote = {},
            ),
        )
    }
}
