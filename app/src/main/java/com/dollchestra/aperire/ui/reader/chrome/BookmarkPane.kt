package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.copyTextToClipboard
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuActionGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.aperirePopoverTouchAnchor
import com.dollchestra.aperire.ui.designsystem.kit.listItemShape
import com.dollchestra.aperire.ui.designsystem.kit.rememberIsolatedNestedScrollConnection
import com.dollchestra.aperire.ui.designsystem.kit.rememberPopoverTouchAnchorState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// region 1. 配置常量与统一书签面板主入口 (Layer 1 - Public Entry Points)

private object BookmarkPaneDefaults {
    const val DRAG_RESISTANCE_RATIO = 0.33f
    val DragHapticThreshold = 60.dp
    val DragDismissThreshold = 140.dp
    val DragVelocityThreshold = 1000.dp
    val DragMinFlingDistance = 12.dp
    val DeleteIndicatorTransformOrigin = TransformOrigin(1f, 0.5f)
    val QuoteBarShape = RoundedCornerShape(2.dp)
    val DismissSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val MonthDayTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.US)
    val FullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
}

/**
 * 统一阅读器书签面板（纯书签、页笔记与划词弹注同序呈现）。
 * 支持置顶排序、三段式张力左滑删除、长按管理菜单与原地编辑。
 */
@Composable
fun BookmarkPane(
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onEditBookmark: (Bookmark) -> Unit = {},
    onTogglePinBookmark: (Bookmark) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
    isolateNestedScroll: Boolean = true,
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
            key = { _, item -> item.bookmarkUuid.ifBlank { item.id.toString() } }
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
                onEdit = { onEditBookmark(bookmark) },
                onTogglePin = { onTogglePinBookmark(bookmark) },
                onDelete = { onDeleteBookmark(bookmark.id) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// endregion

// region 2. 手势滑动删除容器与统一书签卡片 (Layer 2 - Interaction & Card)

@Composable
private fun SwipeToDismissBookmarkItem(
    bookmark: Bookmark,
    index: Int,
    totalCount: Int,
    globalProgressPercent: Float,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val currentOnDelete by rememberUpdatedState(onDelete)

    val thresholdPx = with(density) { BookmarkPaneDefaults.DragHapticThreshold.toPx() }
    val dismissThresholdPx = with(density) { BookmarkPaneDefaults.DragDismissThreshold.toPx() }
    val velocityThresholdPx = with(density) { BookmarkPaneDefaults.DragVelocityThreshold.toPx() }
    val minFlingDistancePx = with(density) { BookmarkPaneDefaults.DragMinFlingDistance.toPx() }

    val itemKey = bookmark.bookmarkUuid.ifBlank { bookmark.id.toString() }
    var offsetPx by remember(itemKey) { mutableFloatStateOf(0f) }
    val itemShape = remember(index, totalCount) {
        listItemShape(index = index, count = totalCount)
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
            onEdit = onEdit,
            onTogglePin = onTogglePin,
            onDelete = onDelete,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetPx }
                .pointerInput(itemKey, thresholdPx, dismissThresholdPx, velocityThresholdPx, minFlingDistancePx) {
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
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var menuExpanded by remember { mutableStateOf(false) }
    val touchAnchor = rememberPopoverTouchAnchorState()

    val chapterHeading = bookmark.chapterTitle?.takeIf { it.isNotBlank() }
        ?: bookmark.title.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.reader_notes_chapter_fallback, bookmark.chapterIndex + 1)
    val customNoteTitle = bookmark.title.trim().takeIf { it.isNotEmpty() && it != chapterHeading }
    val copyPayload = when {
        bookmark.hasNote -> bookmark.content
        bookmark.isInlineFootnote -> bookmark.quote
        else -> bookmark.snippet.ifBlank { chapterHeading }
    }
    val editLabel = stringResource(
        when {
            bookmark.isInlineFootnote -> R.string.reader_footnote_edit
            bookmark.hasNote -> R.string.reader_notes_edit
            else -> R.string.reader_bookmark_add_note
        }
    )

    Box(
        modifier = modifier.aperirePopoverTouchAnchor(touchAnchor),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true },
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
                if (bookmark.isPinned) {
                    Icon(
                        imageVector = AperireIcons.KeepFilled,
                        contentDescription = stringResource(R.string.reader_bookmark_pinned),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = chapterHeading,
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

            BookmarkItemBody(
                bookmark = bookmark,
                customNoteTitle = customNoteTitle,
                fallbackSnippet = chapterHeading,
            )

            Spacer(modifier = Modifier.height(8.dp))

            val displayTimestamp = bookmark.updatedAt.coerceAtLeast(bookmark.createdAt)
            val formattedDate = remember(displayTimestamp) {
                formatBookmarkTimestamp(displayTimestamp)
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
                    imageVector = if (bookmark.isPlainBookmark) AperireIcons.Bookmark else AperireIcons.EditNote,
                    contentDescription = null,
                    tint = if (bookmark.isPlainBookmark) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                    },
                    modifier = Modifier.size(15.dp)
                )
            }
            }
        }

        AperirePopoverMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            alignment = if (touchAnchor.offset != null) PopoverAlignment.Auto else PopoverAlignment.End,
            anchorOffset = touchAnchor.offset,
            gap = if (touchAnchor.offset != null) AperireMenuDefaults.TouchAnchorSpacing else AperireMenuDefaults.AnchorSpacing,
            width = 212.dp,
        ) {
            AperireMenuActionGroup(
                actions = listOf(
                    AperireMenuAction(
                        label = stringResource(R.string.reader_bookmark_jump),
                        onClick = {
                            menuExpanded = false
                            onClick()
                        },
                        icon = AperireIcons.MyLocation,
                    ),
                    AperireMenuAction(
                        label = stringResource(
                            if (bookmark.isPinned) R.string.reader_bookmark_unpin else R.string.reader_bookmark_pin
                        ),
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                        icon = if (bookmark.isPinned) AperireIcons.KeepOff else AperireIcons.Keep,
                    ),
                    AperireMenuAction(
                        label = editLabel,
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        },
                        icon = AperireIcons.Edit,
                    ),
                    AperireMenuAction(
                        label = stringResource(
                            if (bookmark.isPlainBookmark) R.string.reader_bookmark_copy_snippet else R.string.reader_notes_copy
                        ),
                        onClick = {
                            menuExpanded = false
                            context.copyTextToClipboard(
                                label = chapterHeading,
                                text = copyPayload,
                                toastMessage = resources.getString(R.string.reader_bookmark_copied_toast),
                            )
                        },
                        icon = AperireIcons.ContentCopy,
                    ),
                    AperireMenuAction(
                        label = stringResource(R.string.reader_bookmark_delete),
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        icon = AperireIcons.Delete,
                        destructive = true,
                    ),
                ),
            )
        }
    }
}

@Composable
private fun BookmarkItemBody(
    bookmark: Bookmark,
    customNoteTitle: String?,
    fallbackSnippet: String,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (bookmark.isInlineFootnote) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp)
                        .clip(BookmarkPaneDefaults.QuoteBarShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = bookmark.quote,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (bookmark.hasNote) {
                Text(
                    text = bookmark.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else if (bookmark.hasNote) {
            if (!customNoteTitle.isNullOrBlank()) {
                Text(
                    text = customNoteTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = bookmark.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = bookmark.snippet.ifBlank { fallbackSnippet },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// endregion

// region 3. 辅助计算与预览 (Layer 4 - Helpers & Previews)

private fun visualOffsetToRawDrag(
    visualOffset: Float,
    thresholdPx: Float,
    resistedThresholdPx: Float,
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

@Preview(name = "Bookmark Pane - Unified", showBackground = true)
@Composable
private fun BookmarkPanePreview() {
    AperireTheme {
        BookmarkPane(
            bookmarks = listOf(
                Bookmark(
                    id = 1L,
                    bookmarkUuid = "u1",
                    bookId = 1L,
                    chapterIndex = 0,
                    charOffset = 10,
                    chapterTitle = "序章 迷失之风",
                    title = "世界观伏笔",
                    content = "银色迷雾与后文第三卷的钟塔回响遥相呼应。",
                    pinnedAt = System.currentTimeMillis(),
                    createdAt = System.currentTimeMillis() - 1000 * 60 * 5
                ),
                Bookmark(
                    id = 2L,
                    bookmarkUuid = "u2",
                    bookId = 1L,
                    chapterIndex = 2,
                    charOffset = 128,
                    endCharOffset = 138,
                    chapterTitle = "第二章 星象仪",
                    quote = "古老的星象仪指向北方",
                    content = "此处暗示旅团原本的目的地并非王都。",
                    createdAt = System.currentTimeMillis() - 1000 * 60 * 40
                ),
                Bookmark(
                    id = 3L,
                    bookmarkUuid = "u3",
                    bookId = 1L,
                    chapterIndex = 3,
                    charOffset = 45,
                    chapterTitle = "第三章 幽暗密林的相遇",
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
