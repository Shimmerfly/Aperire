package com.dollchestra.aperire.ui.reader.chrome

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.rememberIsolatedNestedScrollConnection
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// region 1. 配置常量与书签面板主入口 (Layer 1 - Public Entry Points)

private object BookmarkPaneDefaults {
    const val DRAG_RESISTANCE_RATIO = 0.33f
    val DragHapticThreshold = 60.dp
    val DragDismissThreshold = 140.dp
    val DragVelocityThreshold = 1000.dp
    val DragMinFlingDistance = 12.dp
    val DeleteIndicatorTransformOrigin = TransformOrigin(1f, 0.5f)
    val DismissSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val MonthDayTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US)
    val FullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
}

/**
 * 阅读器书签面板。
 * 支持三段式张力手势左滑删除、长按管理菜单与空状态展示。
 */
@Composable
fun BookmarkPane(
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
    isolateNestedScroll: Boolean = true
) {
    if (bookmarks.isEmpty()) {
        AperireEmptyState(
            title = stringResource(R.string.reader_bookmark_empty_title),
            description = stringResource(R.string.reader_bookmark_empty_desc),
            icon = AperireIcons.BookmarkBorder,
            decoration = AperireEmptyStateDecoration.Reading,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val listOverscrollEffect = rememberOverscrollEffect()
    val nestedScrollConnection = rememberIsolatedNestedScrollConnection(listOverscrollEffect, isolateNestedScroll)

    LazyColumn(
        state = listState,
        overscrollEffect = if (isolateNestedScroll) null else listOverscrollEffect,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .then(
                if (isolateNestedScroll && listOverscrollEffect != null) {
                    Modifier.overscroll(listOverscrollEffect)
                } else {
                    Modifier
                }
            )
            .nestedScroll(nestedScrollConnection)
    ) {
        itemsIndexed(
            items = bookmarks,
            key = { _, item -> item.id }
        ) { index, bookmark ->
            val percent = remember(bookmark.chapterIndex, chapterByteOffsets, totalBytes) {
                ReaderSeekMath.calculateGlobalProgress(
                    chapterIndex = bookmark.chapterIndex,
                    chapterProgress = 0f,
                    chapterByteOffsets = chapterByteOffsets,
                    totalBytes = totalBytes
                )
            }

            SwipeToDismissBookmarkItem(
                bookmark = bookmark,
                index = index,
                totalCount = bookmarks.size,
                globalProgressPercent = percent,
                onClick = { onSelectBookmark(bookmark) },
                onDelete = { onDeleteBookmark(bookmark.id) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// endregion

// region 2. 手势滑动删除容器与书签卡片 (Layer 2 - Interaction & Card)

@Composable
private fun SwipeToDismissBookmarkItem(
    bookmark: Bookmark,
    index: Int,
    totalCount: Int,
    globalProgressPercent: Float,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val currentOnDelete by rememberUpdatedState(onDelete)

    val thresholdPx = with(density) { BookmarkPaneDefaults.DragHapticThreshold.toPx() }
    val dismissThresholdPx = with(density) { BookmarkPaneDefaults.DragDismissThreshold.toPx() }
    val velocityThresholdPx = with(density) { BookmarkPaneDefaults.DragVelocityThreshold.toPx() }
    val minFlingDistancePx = with(density) { BookmarkPaneDefaults.DragMinFlingDistance.toPx() }

    var offsetPx by remember(bookmark.id) { mutableFloatStateOf(0f) }
    val itemShape = remember(index, totalCount) {
        segmentedShape(index = index, count = totalCount)
    }

    Box(
        modifier = modifier
            .clip(itemShape)
            .background(MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 20.dp)
                .graphicsLayer {
                    val progressFraction = (abs(offsetPx) / dismissThresholdPx).coerceIn(0f, 1f)
                    alpha = progressFraction
                    scaleX = 0.8f + 0.2f * progressFraction
                    scaleY = 0.8f + 0.2f * progressFraction
                    transformOrigin = BookmarkPaneDefaults.DeleteIndicatorTransformOrigin
                },
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AperireIcons.Delete,
                contentDescription = stringResource(R.string.reader_bookmark_delete),
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.reader_bookmark_delete),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }

        BookmarkItemCard(
            bookmark = bookmark,
            globalProgressPercent = globalProgressPercent,
            onClick = onClick,
            onDelete = onDelete,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetPx }
                .pointerInput(bookmark.id, thresholdPx, dismissThresholdPx, velocityThresholdPx, minFlingDistancePx) {
                    val velocityTracker = VelocityTracker()
                    val resistedThresholdPx = thresholdPx * BookmarkPaneDefaults.DRAG_RESISTANCE_RATIO
                    var rawDragX = 0f
                    var hasHapticTriggered = false
                    var settleJob: Job? = null
                    detectHorizontalDragGestures(
                        onDragStart = {
                            settleJob?.cancel()
                            settleJob = null
                            val existingVisualOffset = offsetPx.coerceAtMost(0f)
                            rawDragX = visualOffsetToRawDrag(
                                visualOffset = existingVisualOffset,
                                thresholdPx = thresholdPx,
                                resistedThresholdPx = resistedThresholdPx
                            )
                            hasHapticTriggered = abs(rawDragX) > thresholdPx
                            velocityTracker.resetTracking()
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            // 仅拦截向左滑动或已处于向左偏移状态，放行向右滑动手势给外层抽屉与预测性返回
                            if (dragAmount < 0f || rawDragX < 0f) {
                                rawDragX = (rawDragX + dragAmount).coerceAtMost(0f)
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)

                                offsetPx = if (abs(rawDragX) <= thresholdPx) {
                                    rawDragX * BookmarkPaneDefaults.DRAG_RESISTANCE_RATIO
                                } else {
                                    if (!hasHapticTriggered) {
                                        haptics.threshold()
                                        hasHapticTriggered = true
                                    }
                                    -resistedThresholdPx + (rawDragX + thresholdPx)
                                }
                            }
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity().x
                            val shouldDismiss = abs(offsetPx) >= dismissThresholdPx ||
                                (velocity <= -velocityThresholdPx && rawDragX < -minFlingDistancePx)
                            val itemWidthPx = size.width.toFloat()
                            settleJob = coroutineScope.launch {
                                if (shouldDismiss) {
                                    val targetOffset = -maxOf(itemWidthPx * 1.15f, dismissThresholdPx * 2.5f)
                                    animate(
                                        initialValue = offsetPx,
                                        targetValue = targetOffset,
                                        animationSpec = BookmarkPaneDefaults.DismissSpring
                                    ) { value, _ -> offsetPx = value }
                                    currentOnDelete()
                                } else {
                                    animate(
                                        initialValue = offsetPx,
                                        targetValue = 0f,
                                        animationSpec = MotionTokens.bouncyInteractive()
                                    ) { value, _ -> offsetPx = value }
                                }
                            }
                        },
                        onDragCancel = {
                            settleJob = coroutineScope.launch {
                                animate(
                                    initialValue = offsetPx,
                                    targetValue = 0f,
                                    animationSpec = MotionTokens.bouncyInteractive()
                                ) { value, _ -> offsetPx = value }
                            }
                        }
                    )
                }
        )
    }
}

@Composable
private fun BookmarkItemCard(
    bookmark: Bookmark,
    globalProgressPercent: Float,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptics = AperireHaptics.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = {
                haptics.longPress()
                menuExpanded = true
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f%%", globalProgressPercent * 100f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val snippetText = bookmark.snippet.ifBlank { bookmark.title }
            Text(
                text = snippetText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            val formattedDate = remember(bookmark.createdAt) {
                formatBookmarkTimestamp(bookmark.createdAt)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )

                Spacer(modifier = Modifier.weight(1f))

                Icon(
                    imageVector = AperireIcons.Bookmark,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(14.dp)
                )
            }

            MaterialTheme(shapes = Shapes(), typography = Typography()) {
                DropdownMenuPopup(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuGroup(
                        shapes = MenuDefaults.groupShapes(),
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.reader_bookmark_jump)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                menuExpanded = false
                                onClick()
                            },
                            shapes = MenuDefaults.itemShape(index = 0, count = 3),
                            leadingIcon = { Icon(AperireIcons.MyLocation, contentDescription = null) },
                        )
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.reader_bookmark_copy_snippet)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                menuExpanded = false
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(ClipData.newPlainText(bookmark.title, snippetText))
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.reader_bookmark_copied_toast),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            shapes = MenuDefaults.itemShape(index = 1, count = 3),
                            leadingIcon = { Icon(AperireIcons.ContentCopy, contentDescription = null) },
                        )
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.reader_bookmark_delete)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                menuExpanded = false
                                onDelete()
                            },
                            shapes = MenuDefaults.itemShape(index = 2, count = 3),
                            leadingIcon = { Icon(AperireIcons.Delete, contentDescription = null) },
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

// endregion

// region 3. 辅助计算与预览 (Layer 4 - Helpers & Previews)

private fun visualOffsetToRawDrag(
    visualOffset: Float,
    thresholdPx: Float,
    resistedThresholdPx: Float
): Float {
    if (visualOffset >= 0f) return 0f
    return if (abs(visualOffset) <= resistedThresholdPx) {
        visualOffset / BookmarkPaneDefaults.DRAG_RESISTANCE_RATIO
    } else {
        (visualOffset + resistedThresholdPx) - thresholdPx
    }
}

private fun formatBookmarkTimestamp(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val zone = ZoneId.systemDefault()
    val itemDateTime = Instant.ofEpochMilli(timestamp).atZone(zone)
    val itemDate = itemDateTime.toLocalDate()
    val today = LocalDate.now(zone)

    return when {
        itemDate == today -> itemDateTime.format(BookmarkPaneDefaults.TimeFormatter)
        itemDate.year == today.year -> itemDateTime.format(BookmarkPaneDefaults.MonthDayTimeFormatter)
        else -> itemDateTime.format(BookmarkPaneDefaults.FullDateFormatter)
    }
}

@Preview(name = "Bookmark Pane - Normal", showBackground = true)
@Composable
private fun BookmarkPanePreview() {
    AperireTheme {
        BookmarkPane(
            bookmarks = listOf(
                Bookmark(
                    id = 1L,
                    bookId = 1L,
                    chapterIndex = 0,
                    charOffset = 10,
                    title = "序章 迷失之风",
                    snippet = "少年站在山崖边缘，凝望着被银色迷雾笼罩的远方大地，耳边回荡着来自远古的声音。",
                    createdAt = System.currentTimeMillis() - 1000 * 60 * 5
                ),
                Bookmark(
                    id = 2L,
                    bookId = 1L,
                    chapterIndex = 3,
                    charOffset = 45,
                    title = "第三章 幽暗密林的相遇",
                    snippet = "树影婆娑之间，一道修长的身影轻巧跃下，手中所持长剑闪烁着淡淡的微光。",
                    createdAt = System.currentTimeMillis() - 1000 * 60 * 60 * 26
                )
            ),
            chapterByteOffsets = longArrayOf(0L, 5000L, 12000L, 20000L, 30000L),
            totalBytes = 30000L,
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}

@Preview(name = "Bookmark Pane - Empty", showBackground = true)
@Composable
private fun BookmarkPaneEmptyPreview() {
    AperireTheme {
        BookmarkPane(
            bookmarks = emptyList(),
            chapterByteOffsets = longArrayOf(),
            totalBytes = 1L,
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}

// endregion
