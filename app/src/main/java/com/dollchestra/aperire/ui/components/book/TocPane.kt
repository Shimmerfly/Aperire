package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AnimatedAperireFab
import com.dollchestra.aperire.ui.designsystem.kit.AperireFabDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollState
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollerOverlay
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollBubbleTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollHapticStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireFastScrollItemKind
import com.dollchestra.aperire.ui.designsystem.kit.AperireIconButton
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireSingleChoiceMenuGroup
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.rememberIsolatedNestedScrollConnection
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyListFastScrollState
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.hapticClick
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

// region 1. 契约模型、导航状态与目录面板入口 (Layer 1 - Public Entry Points)

internal const val TOC_LIST_TEST_TAG = "aperire_toc_lazy_list"

private object TocPaneConfig {
    const val PRE_JUMP_WINDOW_ITEMS = 8
    const val READING_CONTEXT_LEADING_ITEMS = 2
    const val INDENT_STEP_DP = 18
    const val GUIDE_LINE_OFFSET_DP = 14
    const val FLAT_TOC_HAPTIC_MIN_STEP = 10
    const val FLAT_TOC_HAPTIC_TARGET_BUCKETS = 20
    val RAIL_ITEM_MAX_WIDTH: Dp = 200.dp
    val FAST_SCROLL_BUBBLE_MAX_WIDTH: Dp = 220.dp
    val ROW_SHAPE = RoundedCornerShape(12.dp)
    val VOLUME_HEADER_SHAPE = RoundedCornerShape(12.dp)
    val ACCENT_BAR_SHAPE = RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)
    val ACCENT_BAR_WIDTH: Dp = 3.dp
    val TOOLBAR_BUTTON_HEIGHT: Dp = 32.dp
    val TOOLBAR_CONNECTED_WIDTH: Dp = 36.dp
    val TOOLBAR_CONNECTED_GAP: Dp = 2.dp
    val TOOLBAR_GROUP_GAP: Dp = 6.dp
    val TOOLBAR_ICON_SIZE: Dp = 18.dp
    val TOOLBAR_LOCATE_ICON_SIZE: Dp = 17.dp
    val TOOLBAR_START_SHAPE = RoundedCornerShape(
        topStart = 16.dp,
        bottomStart = 16.dp,
        topEnd = 4.dp,
        bottomEnd = 4.dp,
    )
    val TOOLBAR_END_SHAPE = RoundedCornerShape(
        topStart = 4.dp,
        bottomStart = 4.dp,
        topEnd = 16.dp,
        bottomEnd = 16.dp,
    )
}

data class FlatTocItem(
    val node: TocNode,
    val topLevelId: String,
    val visualDepth: Int
)

/**
 * 目录列表与顶层分卷导轨的统一导航控制器。
 * 收口初始锚点定位、分卷跳转、快速滚动联动与回位协程，确保任意时刻仅有一个滚动任务运行。
 */
@Stable
class TocNavigationState internal constructor(
    val listState: LazyListState,
    val topRailScrollState: ScrollState,
    private val scope: CoroutineScope,
) {
    var topNodes: List<TocNode> by mutableStateOf(emptyList())
        internal set
    var showTopRail: Boolean by mutableStateOf(false)
        internal set
    internal var railRecenterSignal: Int by mutableIntStateOf(0)
        private set
    internal var flatItems: List<FlatTocItem> by mutableStateOf(emptyList())
    internal var currentReadingPos: Int by mutableIntStateOf(-1)
    internal var fastScrollAnchorIndex: Int? by mutableStateOf(null)
    internal var fastScrollState: AperireFastScrollState? by mutableStateOf(null)
    var collapsedVolumeIds: Set<String> by mutableStateOf(emptySet())
        internal set
    var isReversed: Boolean by mutableStateOf(false)
        internal set
    private var pinnedTopNodeId: String? by mutableStateOf(null)
    internal var isProgrammaticScrollRunning: Boolean = false
        private set

    val visibleFlatItems: List<FlatTocItem> by derivedStateOf {
        val base = flatItems
        if (base.isEmpty()) return@derivedStateOf emptyList()
        val filtered = if (collapsedVolumeIds.isEmpty()) {
            base
        } else {
            base.filter { item ->
                item.topLevelId !in collapsedVolumeIds || item.node.id == item.topLevelId
            }
        }
        if (!isReversed) {
            filtered
        } else {
            reverseTocItemsPreservingVolumeHeaders(filtered)
        }
    }

    val areAllVolumesCollapsed: Boolean by derivedStateOf {
        val collapsibleIds = topNodes.filter { it.hasChildren }.map { it.id }
        collapsibleIds.isNotEmpty() && collapsibleIds.all { it in collapsedVolumeIds }
    }

    val activeTopNodeId: String? by derivedStateOf {
        val items = visibleFlatItems
        if (items.isEmpty()) return@derivedStateOf null
        val dragAnchor = fastScrollAnchorIndex
        if (dragAnchor != null) {
            return@derivedStateOf items.getOrNull(dragAnchor)?.topLevelId
        }
        val pinned = pinnedTopNodeId
        if (pinned != null) {
            return@derivedStateOf pinned
        }
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.isNotEmpty()) {
            when {
                !listState.canScrollBackward && listState.canScrollForward -> items.first().topLevelId
                !listState.canScrollForward && listState.canScrollBackward -> items.last().topLevelId
                !listState.canScrollBackward && !listState.canScrollForward ->
                    flatItems.getOrNull(currentReadingPos)?.topLevelId ?: items.first().topLevelId
                else -> {
                    val fraction = (fastScrollState?.scrollFraction ?: 0f).coerceIn(0f, 1f)
                    val layoutInfo = listState.layoutInfo
                    val contentEndPx = (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding)
                        .coerceAtLeast(1)
                        .toFloat()
                    val focalOffsetPx = fraction * contentEndPx
                    val focalItem = visible.firstOrNull { item ->
                        focalOffsetPx <= (item.offset + item.size).toFloat()
                    } ?: visible.last()
                    items[focalItem.index.coerceIn(0, items.lastIndex)].topLevelId
                }
            }
        } else {
            flatItems.getOrNull(currentReadingPos)?.topLevelId ?: topNodes.firstOrNull()?.id
        }
    }

    private var activeListScrollJob: Job? = null

    fun toggleVolumeCollapsed(topNodeId: String) {
        collapsedVolumeIds = if (topNodeId in collapsedVolumeIds) {
            collapsedVolumeIds - topNodeId
        } else {
            collapsedVolumeIds + topNodeId
        }
    }

    fun setAllVolumesCollapsed(collapsed: Boolean) {
        collapsedVolumeIds = if (collapsed) {
            topNodes.filter { it.hasChildren }.map { it.id }.toSet()
        } else {
            emptySet()
        }
    }

    fun toggleReversed() {
        isReversed = !isReversed
        pinnedTopNodeId = null
    }

    fun scrollToTopNode(targetNode: TocNode) {
        if (targetNode.id in collapsedVolumeIds) {
            collapsedVolumeIds = collapsedVolumeIds - targetNode.id
        }
        val targetIndex = visibleFlatItems.indexOfFirst { it.node.id == targetNode.id }
        if (targetIndex < 0) return
        pinnedTopNodeId = targetNode.id
        launchExclusiveListScroll {
            listState.smoothJumpToItem(targetIndex)
        }
    }

    fun locateCurrentChapter() {
        val currentItem = flatItems.getOrNull(currentReadingPos) ?: return
        if (currentItem.topLevelId in collapsedVolumeIds) {
            collapsedVolumeIds = collapsedVolumeIds - currentItem.topLevelId
        }
        val visiblePos = visibleFlatItems.indexOfFirst { it.node.id == currentItem.node.id }
        if (visiblePos < 0) return
        val targetScrollIndex = (visiblePos - TocPaneConfig.READING_CONTEXT_LEADING_ITEMS).coerceAtLeast(0)
        pinnedTopNodeId = currentItem.topLevelId
        railRecenterSignal++
        launchExclusiveListScroll {
            listState.smoothJumpToItem(targetScrollIndex)
        }
    }

    fun cancelActiveScroll() {
        activeListScrollJob?.cancel()
        activeListScrollJob = null
        pinnedTopNodeId = null
    }

    internal fun onUserManualScrollStart() {
        pinnedTopNodeId = null
        activeListScrollJob?.cancel()
        activeListScrollJob = null
    }

    internal suspend fun syncToCurrentReading() {
        val targetPos = currentReadingPos
        if (targetPos < 0) return
        val targetScrollIndex = (targetPos - TocPaneConfig.READING_CONTEXT_LEADING_ITEMS).coerceAtLeast(0)
        pinnedTopNodeId = flatItems.getOrNull(targetPos)?.topLevelId
        if (listState.firstVisibleItemIndex != targetScrollIndex) {
            listState.scrollToItem(targetScrollIndex)
        }
    }

    private fun launchExclusiveListScroll(block: suspend CoroutineScope.() -> Unit) {
        activeListScrollJob?.cancel()
        activeListScrollJob = scope.launch {
            isProgrammaticScrollRunning = true
            try {
                block()
            } finally {
                isProgrammaticScrollRunning = false
            }
        }
    }
}

@Composable
fun rememberTocNavigationState(
    flatItems: List<FlatTocItem>,
    topNodes: List<TocNode>,
    currentChapterIndex: Int,
    activeAnchorId: String? = null
): TocNavigationState {
    val coroutineScope = rememberCoroutineScope()
    val activeTocNodeId = remember(flatItems, currentChapterIndex, activeAnchorId) {
        resolveActiveTocNodeId(flatItems, currentChapterIndex, activeAnchorId)
    }
    val currentReadingPos = remember(flatItems, activeTocNodeId) {
        if (activeTocNodeId == null) -1 else flatItems.indexOfFirst { it.node.id == activeTocNodeId }
    }
    val initialScrollIndex = if (currentReadingPos >= 0) {
        (currentReadingPos - TocPaneConfig.READING_CONTEXT_LEADING_ITEMS).coerceAtLeast(0)
    } else {
        0
    }
    val listState = remember(flatItems.isNotEmpty()) {
        LazyListState(firstVisibleItemIndex = initialScrollIndex)
    }
    val itemKindForIndex = remember(flatItems) {
        { index: Int ->
            if (flatItems.getOrNull(index)?.node?.targetChapterIndex == null) {
                AperireFastScrollItemKind.SectionHeader
            } else {
                AperireFastScrollItemKind.Standard
            }
        }
    }
    val fastScrollState = rememberLazyListFastScrollState(
        listState = listState,
        itemCount = flatItems.size,
        itemKindForIndex = itemKindForIndex,
    )
    val topRailScrollState = rememberScrollState()
    val state = remember(listState, topRailScrollState, coroutineScope) {
        TocNavigationState(
            listState = listState,
            topRailScrollState = topRailScrollState,
            scope = coroutineScope,
        )
    }

    val hasMacroStructure = remember(topNodes) {
        topNodes.any { it.hasChildren || it.targetChapterIndex == null }
    }
    state.flatItems = flatItems
    state.topNodes = topNodes
    state.showTopRail = hasMacroStructure && topNodes.size > 1
    state.currentReadingPos = currentReadingPos
    state.fastScrollState = fastScrollState

    LaunchedEffect(state, currentChapterIndex, activeAnchorId, flatItems) {
        state.syncToCurrentReading()
    }

    LaunchedEffect(listState, state) {
        launch {
            listState.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    state.onUserManualScrollStart()
                }
            }
        }
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !state.isProgrammaticScrollRunning) {
                state.onUserManualScrollStart()
            }
        }
    }

    return state
}

/**
 * 树状目录面板。
 * 展示层级缩进引线、大卷分割线、当前阅读章节高亮聚焦胶囊、分卷分段快速滚动手柄与悬浮定位按钮。
 */
@Composable
fun TocPane(
    flatItems: List<FlatTocItem>,
    currentChapterIndex: Int,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    modifier: Modifier = Modifier,
    activeAnchorId: String? = null,
    navigationState: TocNavigationState = rememberTocNavigationState(
        flatItems = flatItems,
        topNodes = emptyList(),
        currentChapterIndex = currentChapterIndex,
        activeAnchorId = activeAnchorId
    ),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    showLocateFab: Boolean = false,
    enableFastScroller: Boolean = true,
    isolateNestedScroll: Boolean = true
) {
    val activeTocNodeId = remember(flatItems, currentChapterIndex, activeAnchorId) {
        resolveActiveTocNodeId(flatItems, currentChapterIndex, activeAnchorId)
    }
    val displayedItems = remember(navigationState.flatItems, navigationState.visibleFlatItems, flatItems) {
        navigationState.visibleFlatItems.ifEmpty { flatItems }
    }
    val volumeChapterCounts = remember(flatItems) { countVolumeChapters(flatItems) }
    val currentReadingTopLevelId = remember(flatItems, activeTocNodeId) {
        activeTocNodeId?.let { id -> flatItems.firstOrNull { it.node.id == id }?.topLevelId }
    }
    var isFastScrolling by remember { mutableStateOf(false) }
    val showLocatePill by rememberLocatePillVisibility(
        navigationState = navigationState,
        showLocateFab = showLocateFab,
        displayedItems = displayedItems,
        activeTocNodeId = activeTocNodeId,
    )
    val fastScrollState = rememberTocFastScrollState(
        navigationState = navigationState,
        displayedItems = displayedItems,
    )
    val segmentStartIndices = remember(displayedItems, navigationState.showTopRail, navigationState.topNodes) {
        buildTocSegmentStartIndices(
            flatItems = displayedItems,
            showTopRail = navigationState.showTopRail,
            topNodes = navigationState.topNodes,
        )
    }
    val hasVolumeSegments = segmentStartIndices.size >= 2
    val labelForIndex = remember(displayedItems) {
        { index: Int -> displayedItems.getOrNull(index)?.node?.title }
    }
    val topTitleById = remember(navigationState.topNodes) {
        navigationState.topNodes.associate { it.id to it.title }
    }
    val subtitleForIndex = remember(displayedItems, topTitleById, hasVolumeSegments) {
        if (hasVolumeSegments) {
            { index: Int -> displayedItems.getOrNull(index)?.topLevelId?.let(topTitleById::get) }
        } else {
            null
        }
    }
    val hapticBucketForIndex = remember(displayedItems, hasVolumeSegments) {
        if (hasVolumeSegments) {
            { index: Int -> displayedItems.getOrNull(index)?.topLevelId }
        } else {
            val total = displayedItems.size
            { index: Int -> resolveFlatTocHapticBucket(index = index, totalCount = total) }
        }
    }

    val listOverscrollEffect = rememberOverscrollEffect()
    val listNestedScrollConnection = rememberIsolatedNestedScrollConnection(listOverscrollEffect, isolateNestedScroll)
    val visualSpec = rememberTocRowVisualSpec()

    Box(modifier = modifier) {
        val listModifier = Modifier
            .fillMaxSize()
            .then(
                if (isolateNestedScroll && listOverscrollEffect != null) {
                    Modifier.overscroll(listOverscrollEffect)
                } else {
                    Modifier
                }
            )
            .nestedScroll(listNestedScrollConnection)
            .testTag(TOC_LIST_TEST_TAG)

        LazyColumn(
            state = navigationState.listState,
            overscrollEffect = if (isolateNestedScroll) null else listOverscrollEffect,
            contentPadding = contentPadding,
            modifier = listModifier,
        ) {
            items(displayedItems, key = { it.node.id }) { item ->
                val isSectionCollapsible = navigationState.showTopRail &&
                    item.node.id == item.topLevelId &&
                    item.node.hasChildren
                TocFlatRow(
                    item = item,
                    isCurrent = activeTocNodeId != null && item.node.id == activeTocNodeId,
                    isPastChapter = item.node.targetChapterIndex?.let { it < currentChapterIndex } == true,
                    isCollapsibleVolume = isSectionCollapsible,
                    isCollapsed = item.topLevelId in navigationState.collapsedVolumeIds,
                    containsCurrentReading = item.topLevelId == currentReadingTopLevelId,
                    volumeChapterCount = volumeChapterCounts[item.topLevelId] ?: 0,
                    visualSpec = visualSpec,
                    onToggleCollapse = { navigationState.toggleVolumeCollapsed(item.topLevelId) },
                    onSelectChapter = onSelectChapter,
                    modifier = Modifier.animateItem(
                        fadeInSpec = MotionTokens.SmoothPlacementFloat,
                        placementSpec = MotionTokens.SmoothPlacementIntOffset,
                        fadeOutSpec = MotionTokens.SnappyNoBounceFloat,
                    ),
                )
            }
        }

        if (showLocateFab) {
            AnimatedAperireFab(
                visible = showLocatePill && !isFastScrolling,
                icon = AperireIcons.MyLocation,
                contentDescription = stringResource(R.string.reader_toc_current_reading),
                onClick = navigationState::locateCurrentChapter,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = AperireFabDefaults.EdgeSpacing, end = AperireFabDefaults.EdgeSpacing),
            )
        }

        if (enableFastScroller) {
            AperireFastScrollerOverlay(
                state = fastScrollState,
                labelForIndex = labelForIndex,
                subtitleForIndex = subtitleForIndex,
                segmentStartIndices = segmentStartIndices,
                hapticBucketForIndex = hapticBucketForIndex,
                hapticStyle = if (hasVolumeSegments) AperireFastScrollHapticStyle.Tick else AperireFastScrollHapticStyle.Subtle,
                bubbleTone = AperireFastScrollBubbleTone.Surface,
                bubbleMaxWidth = TocPaneConfig.FAST_SCROLL_BUBBLE_MAX_WIDTH,
                onAnchorDataIndexChange = { anchorIndex ->
                    navigationState.fastScrollAnchorIndex = anchorIndex
                },
                onTrackTap = navigationState::cancelActiveScroll,
                onDraggingChange = { dragging ->
                    isFastScrolling = dragging
                    if (dragging) {
                        navigationState.cancelActiveScroll()
                    }
                },
            )
        }
    }
}

/**
 * 非滚动静态目录列表，用于在外层滚动容器内直接渲染少量预览项，避免同向嵌套滚动冲突。
 */
@Composable
fun TocPreviewList(
    items: List<FlatTocItem>,
    currentChapterIndex: Int,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    modifier: Modifier = Modifier,
    activeAnchorId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val visualSpec = rememberTocRowVisualSpec()
    val activeTocNodeId = remember(items, currentChapterIndex, activeAnchorId) {
        resolveActiveTocNodeId(items, currentChapterIndex, activeAnchorId)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding)
    ) {
        items.forEach { item ->
            key(item.node.id) {
                TocFlatRow(
                    item = item,
                    isCurrent = activeTocNodeId != null && item.node.id == activeTocNodeId,
                    isPastChapter = item.node.targetChapterIndex?.let { it < currentChapterIndex } == true,
                    isCollapsibleVolume = false,
                    isCollapsed = false,
                    containsCurrentReading = false,
                    volumeChapterCount = 0,
                    visualSpec = visualSpec,
                    onToggleCollapse = {},
                    onSelectChapter = onSelectChapter,
                )
            }
        }
    }
}

@Composable
fun TocUtilityBar(
    navigationState: TocNavigationState,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    chipColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    dividerColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
) {
    val topNodes = navigationState.topNodes
    val showVolumePicker = navigationState.showTopRail && topNodes.size > 1
    val activeTopNode = remember(topNodes, navigationState.activeTopNodeId) {
        topNodes.firstOrNull { it.id == navigationState.activeTopNodeId } ?: topNodes.firstOrNull()
    }
    val currentReadingTopId = remember(navigationState.flatItems, navigationState.currentReadingPos) {
        navigationState.flatItems.getOrNull(navigationState.currentReadingPos)?.topLevelId
    }
    val chapterCountsByTopId = remember(navigationState.flatItems) {
        countVolumeChapters(navigationState.flatItems)
    }
    var pickerExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            if (showVolumePicker && activeTopNode != null) {
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = hapticClick { pickerExpanded = true },
                        shape = TocPaneConfig.VOLUME_HEADER_SHAPE,
                        color = chipColor,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.height(32.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp),
                        ) {
                            Text(
                                text = activeTopNode.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 196.dp),
                            )
                            val arrowRotation by animateFloatAsState(
                                targetValue = if (pickerExpanded) 180f else 0f,
                                animationSpec = MotionTokens.snappyToggle(),
                                label = "toc_volume_picker_arrow",
                            )
                            Icon(
                                imageVector = AperireIcons.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.reader_toc_volume_picker_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = arrowRotation },
                            )
                        }
                    }

                    AperirePopoverMenu(
                        expanded = pickerExpanded,
                        onDismissRequest = { pickerExpanded = false },
                        alignment = PopoverAlignment.Start,
                        width = 268.dp,
                    ) {
                        AperireSingleChoiceMenuGroup(
                            options = topNodes,
                            selectedOption = activeTopNode,
                            onSelect = { vol -> navigationState.scrollToTopNode(vol) },
                            labelProvider = { vol -> vol.title },
                            maxHeight = Dp.Unspecified,
                            optionTrailingContent = { vol, isSelected ->
                                val isReadingVolume = vol.id == currentReadingTopId
                                val count = chapterCountsByTopId[vol.id] ?: 0
                                if (isReadingVolume || count > 0) {
                                    val contentColor = LocalContentColor.current
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (isReadingVolume) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isSelected) contentColor else MaterialTheme.colorScheme.primary,
                                                    ),
                                            )
                                        }
                                        if (count > 0) {
                                            Text(
                                                text = pluralStringResource(
                                                    R.plurals.reader_toc_volume_chapters_count,
                                                    count,
                                                    count,
                                                ),
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Medium,
                                                color = if (isSelected) {
                                                    contentColor.copy(alpha = 0.88f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f)
                                                },
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            TocHeaderActionControls(
                showCollapseToggle = showVolumePicker,
                allCollapsed = navigationState.areAllVolumesCollapsed,
                showLocate = navigationState.currentReadingPos >= 0,
                isReversed = navigationState.isReversed,
                chipColor = chipColor,
                onToggleCollapseAll = {
                    navigationState.setAllVolumesCollapsed(!navigationState.areAllVolumesCollapsed)
                },
                onLocateCurrent = navigationState::locateCurrentChapter,
                onToggleReversed = navigationState::toggleReversed,
            )
        }
        HorizontalDivider(thickness = 0.8.dp, color = dividerColor)
    }
}

@Composable
private fun TocHeaderActionControls(
    showCollapseToggle: Boolean,
    allCollapsed: Boolean,
    showLocate: Boolean,
    isReversed: Boolean,
    chipColor: Color,
    onToggleCollapseAll: () -> Unit,
    onLocateCurrent: () -> Unit,
    onToggleReversed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasConnectedPair = showCollapseToggle
    val collapseBg by animateColorAsState(
        targetValue = if (allCollapsed) colorScheme.secondaryContainer else chipColor,
        label = "toc_collapse_bg",
    )
    val collapseTint by animateColorAsState(
        targetValue = if (allCollapsed) colorScheme.primary else colorScheme.onSurfaceVariant,
        label = "toc_collapse_tint",
    )
    val reverseBg by animateColorAsState(
        targetValue = if (isReversed) colorScheme.secondaryContainer else chipColor,
        label = "toc_reverse_bg",
    )
    val reverseTint by animateColorAsState(
        targetValue = if (isReversed) colorScheme.primary else colorScheme.onSurfaceVariant,
        label = "toc_reverse_tint",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TocPaneConfig.TOOLBAR_GROUP_GAP),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TocPaneConfig.TOOLBAR_CONNECTED_GAP),
        ) {
            if (showCollapseToggle) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(width = TocPaneConfig.TOOLBAR_CONNECTED_WIDTH, height = TocPaneConfig.TOOLBAR_BUTTON_HEIGHT)
                        .clip(TocPaneConfig.TOOLBAR_START_SHAPE)
                        .background(collapseBg)
                        .clickable(role = Role.Button, onClick = hapticClick(onToggleCollapseAll)),
                ) {
                    Icon(
                        imageVector = if (allCollapsed) AperireIcons.UnfoldMore else AperireIcons.UnfoldLess,
                        contentDescription = stringResource(
                            if (allCollapsed) R.string.reader_toc_expand_all else R.string.reader_toc_collapse_all,
                        ),
                        tint = collapseTint,
                        modifier = Modifier.size(TocPaneConfig.TOOLBAR_ICON_SIZE),
                    )
                }
            }

            val reverseShape = if (hasConnectedPair) TocPaneConfig.TOOLBAR_END_SHAPE else CircleShape
            val reverseWidth = if (hasConnectedPair) {
                TocPaneConfig.TOOLBAR_CONNECTED_WIDTH
            } else {
                TocPaneConfig.TOOLBAR_BUTTON_HEIGHT
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = reverseWidth, height = TocPaneConfig.TOOLBAR_BUTTON_HEIGHT)
                    .clip(reverseShape)
                    .background(reverseBg)
                    .clickable(role = Role.Button, onClick = hapticClick(onToggleReversed)),
            ) {
                Icon(
                    imageVector = AperireIcons.SwapVert,
                    contentDescription = stringResource(R.string.reader_toc_reverse_order),
                    tint = reverseTint,
                    modifier = Modifier.size(TocPaneConfig.TOOLBAR_ICON_SIZE),
                )
            }
        }

        if (showLocate) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(TocPaneConfig.TOOLBAR_BUTTON_HEIGHT)
                    .clip(CircleShape)
                    .background(chipColor)
                    .clickable(role = Role.Button, onClick = hapticClick(onLocateCurrent)),
            ) {
                Icon(
                    imageVector = AperireIcons.MyLocation,
                    contentDescription = stringResource(R.string.reader_toc_current_reading),
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(TocPaneConfig.TOOLBAR_LOCATE_ICON_SIZE),
                )
            }
        }
    }
}

/**
 * 顶层大卷（分卷）横向快速选择栏，复用设计系统 [AperireButtonGroupVariant.Scrollable]。
 */
@Composable
fun TopNodeRail(
    navigationState: TocNavigationState,
    modifier: Modifier = Modifier
) {
    val topNodes = navigationState.topNodes
    val activeTopNode = remember(topNodes, navigationState.activeTopNodeId) {
        topNodes.firstOrNull { it.id == navigationState.activeTopNodeId }
    }

    AperireButtonGroup(
        items = topNodes,
        selectedItem = activeTopNode,
        onSelectItem = navigationState::scrollToTopNode,
        variant = AperireButtonGroupVariant.Scrollable,
        maxItemWidth = TocPaneConfig.RAIL_ITEM_MAX_WIDTH,
        scrollState = navigationState.topRailScrollState,
        recenterSignal = navigationState.railRecenterSignal,
        itemLabel = { it.title },
        modifier = modifier.fillMaxWidth(),
    )
}

// endregion

// region 2. 列表项子组件与平滑定位算子 (Layer 2 - Rows & Scroll Operators)

private data class TocRowVisualSpec(
    val chapterTextStyle: TextStyle,
    val sectionHeaderTextStyle: TextStyle,
    val guideLineColor: Color,
    val dividerLineColor: Color
)

@Composable
private fun rememberTocRowVisualSpec(): TocRowVisualSpec {
    val primaryColor = MaterialTheme.colorScheme.primary
    val typography = MaterialTheme.typography
    return remember(primaryColor, typography) {
        TocRowVisualSpec(
            chapterTextStyle = typography.bodyLarge.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both
                )
            ),
            sectionHeaderTextStyle = typography.labelLarge.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both
                )
            ),
            guideLineColor = primaryColor.copy(alpha = 0.22f),
            dividerLineColor = primaryColor.copy(alpha = 0.25f)
        )
    }
}

@Composable
private fun TocFlatRow(
    item: FlatTocItem,
    isCurrent: Boolean,
    isPastChapter: Boolean,
    isCollapsibleVolume: Boolean,
    isCollapsed: Boolean,
    containsCurrentReading: Boolean,
    volumeChapterCount: Int,
    visualSpec: TocRowVisualSpec,
    onToggleCollapse: () -> Unit,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val node = item.node
    val targetIndex = node.targetChapterIndex
    if (targetIndex == null) {
        TocSectionDivider(
            title = node.title,
            textStyle = visualSpec.sectionHeaderTextStyle,
            isCollapsible = isCollapsibleVolume,
            isCollapsed = isCollapsed,
            containsCurrentReading = containsCurrentReading,
            chapterCount = volumeChapterCount,
            onToggleCollapse = onToggleCollapse,
            modifier = modifier,
        )
    } else {
        TocChapterRow(
            title = node.title,
            visualDepth = item.visualDepth,
            isCurrent = isCurrent,
            isPastChapter = isPastChapter,
            textStyle = visualSpec.chapterTextStyle,
            guideLineColor = visualSpec.guideLineColor,
            onClick = { onSelectChapter(targetIndex, node.targetAnchor) },
            modifier = modifier,
        )
    }
}

@Composable
private fun TocSectionDivider(
    title: String,
    textStyle: TextStyle,
    isCollapsible: Boolean,
    isCollapsed: Boolean,
    containsCurrentReading: Boolean,
    chapterCount: Int,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isCollapsed) -90f else 0f,
        animationSpec = MotionTokens.snappyToggle(),
        label = "toc_section_chevron",
    )
    val headerBg = if (isCollapsed) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        Color.Transparent
    }

    Surface(
        shape = TocPaneConfig.VOLUME_HEADER_SHAPE,
        color = headerBg,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 3.dp)
            .clip(TocPaneConfig.VOLUME_HEADER_SHAPE)
            .then(
                if (isCollapsible) {
                    Modifier.clickable(onClick = hapticClick(onToggleCollapse))
                } else {
                    Modifier
                },
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (isCollapsible) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowDown,
                        contentDescription = null,
                        tint = if (containsCurrentReading) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
                Text(
                    text = title,
                    style = textStyle,
                    fontWeight = FontWeight.Bold,
                    color = if (containsCurrentReading) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (containsCurrentReading && isCollapsed) {
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = stringResource(R.string.reader_toc_current_reading),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            if (chapterCount > 0) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = pluralStringResource(
                        R.plurals.reader_toc_volume_chapters_count,
                        chapterCount,
                        chapterCount,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TocChapterRow(
    title: String,
    visualDepth: Int,
    isCurrent: Boolean,
    isPastChapter: Boolean,
    textStyle: TextStyle,
    guideLineColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val baseIndentDp = (visualDepth * TocPaneConfig.INDENT_STEP_DP).dp
    val guideLineModifier = if (visualDepth > 0) {
        Modifier.drawWithCache {
            val strokeWidthPx = 1.dp.toPx()
            val lineXs = FloatArray(visualDepth) { depthIndex ->
                (depthIndex * TocPaneConfig.INDENT_STEP_DP + TocPaneConfig.GUIDE_LINE_OFFSET_DP).dp.toPx()
            }
            onDrawBehind {
                val height = size.height
                for (lineX in lineXs) {
                    drawLine(
                        color = guideLineColor,
                        start = Offset(lineX, 0f),
                        end = Offset(lineX, height),
                        strokeWidth = strokeWidthPx,
                    )
                }
            }
        }
    } else {
        Modifier
    }

    val activeWash = colorScheme.primary.copy(alpha = if (colorScheme.isDark) 0.14f else 0.09f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(guideLineModifier)
            .padding(vertical = 1.dp),
    ) {
        Surface(
            onClick = onClick,
            shape = TocPaneConfig.ROW_SHAPE,
            color = if (isCurrent) activeWash else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = baseIndentDp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(TocPaneConfig.ACCENT_BAR_WIDTH)
                            .height(16.dp)
                            .clip(TocPaneConfig.ACCENT_BAR_SHAPE)
                            .background(colorScheme.primary),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                ) {
                    Text(
                        text = title,
                        style = textStyle,
                        fontWeight = when {
                            isCurrent -> FontWeight.SemiBold
                            visualDepth == 0 -> FontWeight.Medium
                            else -> FontWeight.Normal
                        },
                        color = when {
                            isCurrent -> colorScheme.primary
                            isPastChapter -> colorScheme.onSurfaceVariant
                            else -> colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isCurrent) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = PillShape,
                            color = colorScheme.primary.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = stringResource(R.string.reader_toc_current_reading),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberLocatePillVisibility(
    navigationState: TocNavigationState,
    showLocateFab: Boolean,
    displayedItems: List<FlatTocItem>,
    activeTocNodeId: String?,
): androidx.compose.runtime.State<Boolean> = remember(navigationState, showLocateFab, displayedItems, activeTocNodeId) {
    derivedStateOf {
        val targetPos = activeTocNodeId?.let { id ->
            displayedItems.indexOfFirst { it.node.id == id }
        } ?: navigationState.currentReadingPos
        if (!showLocateFab || targetPos < 0) {
            false
        } else {
            val visibleItems = navigationState.listState.layoutInfo.visibleItemsInfo
            visibleItems.isNotEmpty() && visibleItems.none { it.index == targetPos }
        }
    }
}

@Composable
private fun rememberTocFastScrollState(
    navigationState: TocNavigationState,
    displayedItems: List<FlatTocItem>,
): AperireFastScrollState {
    val itemKindForIndex = remember(displayedItems) {
        { index: Int ->
            if (displayedItems.getOrNull(index)?.node?.targetChapterIndex == null) {
                AperireFastScrollItemKind.SectionHeader
            } else {
                AperireFastScrollItemKind.Standard
            }
        }
    }
    return if (navigationState.collapsedVolumeIds.isEmpty() && !navigationState.isReversed) {
        navigationState.fastScrollState ?: rememberLazyListFastScrollState(
            listState = navigationState.listState,
            itemCount = displayedItems.size,
            itemKindForIndex = itemKindForIndex,
        )
    } else {
        rememberLazyListFastScrollState(
            listState = navigationState.listState,
            itemCount = displayedItems.size,
            itemKindForIndex = itemKindForIndex,
        )
    }
}

private fun countVolumeChapters(flatItems: List<FlatTocItem>): Map<String, Int> {
    val counts = LinkedHashMap<String, Int>()
    val topHasChildren = HashSet<String>()
    for (item in flatItems) {
        if (item.node.id == item.topLevelId && item.node.hasChildren) {
            topHasChildren.add(item.topLevelId)
        }
    }
    for (item in flatItems) {
        val isContainerHeader = item.node.id == item.topLevelId && item.topLevelId in topHasChildren
        if (item.node.targetChapterIndex != null && !isContainerHeader) {
            counts[item.topLevelId] = (counts[item.topLevelId] ?: 0) + 1
        }
    }
    return counts
}

private fun reverseTocItemsPreservingVolumeHeaders(items: List<FlatTocItem>): List<FlatTocItem> {
    if (items.size <= 1) return items
    val groups = mutableListOf<MutableList<FlatTocItem>>()
    for (item in items) {
        val currentGroup = groups.lastOrNull()
        if (currentGroup != null && currentGroup.first().topLevelId == item.topLevelId) {
            currentGroup.add(item)
        } else {
            groups.add(mutableListOf(item))
        }
    }
    return buildList(items.size) {
        for (group in groups.asReversed()) {
            val first = group.first()
            if (first.node.targetChapterIndex == null && group.size > 1) {
                add(first)
                addAll(group.subList(1, group.size).asReversed())
            } else {
                addAll(group.asReversed())
            }
        }
    }
}

/**
 * 跨距超出阈值时先预置视口锚点，再通过物理弹簧减速落位，消除超长跨距滚动时的中间项连续测量掉帧；
 * 同时按列表实际可滚动的最大首项索引夹紧锚点，避免跳向末尾短分卷时预跳直接触底导致丢失动画。
 */
private suspend fun LazyListState.smoothJumpToItem(targetIndex: Int) {
    if (targetIndex < 0) return

    val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visibleItem != null) {
        if (visibleItem.offset != 0 && (visibleItem.offset < 0 || canScrollForward)) {
            animateScrollBy(
                value = visibleItem.offset.toFloat(),
                animationSpec = MotionTokens.SmoothPlacementFloat,
            )
        }
        return
    }

    val totalCount = layoutInfo.totalItemsCount
    val contentEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val fullyVisibleCount = layoutInfo.visibleItemsInfo.count { item ->
        item.offset >= layoutInfo.viewportStartOffset && item.offset + item.size <= contentEnd
    }.coerceAtLeast(1)
    val maxScrollTopIndex = if (totalCount > 0) {
        (totalCount - fullyVisibleCount).coerceAtLeast(0)
    } else {
        targetIndex
    }
    val effectiveStopIndex = targetIndex.coerceAtMost(maxScrollTopIndex)
    val delta = effectiveStopIndex - firstVisibleItemIndex
    if (delta > 0 && !canScrollForward) return

    if (abs(delta) > TocPaneConfig.PRE_JUMP_WINDOW_ITEMS) {
        val preJumpIndex = if (delta > 0) {
            (effectiveStopIndex - TocPaneConfig.PRE_JUMP_WINDOW_ITEMS).coerceAtLeast(0)
        } else {
            (effectiveStopIndex + TocPaneConfig.PRE_JUMP_WINDOW_ITEMS).coerceAtMost(maxScrollTopIndex)
        }
        if (preJumpIndex != firstVisibleItemIndex) {
            scrollToItem(preJumpIndex)
        }
    }

    val settledVisibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (settledVisibleItem != null) {
        if (settledVisibleItem.offset != 0) {
            animateScrollBy(
                value = settledVisibleItem.offset.toFloat(),
                animationSpec = MotionTokens.SmoothPlacementFloat,
            )
        }
    } else {
        animateScrollToItem(targetIndex)
    }
}

// endregion

// region 3. 树状目录展平与分段索引算法 (Layer 4 - Tree Flatten & Segment Algorithms)

internal fun buildTocSegmentStartIndices(
    flatItems: List<FlatTocItem>,
    showTopRail: Boolean,
    topNodes: List<TocNode>,
): IntArray {
    if (!showTopRail || topNodes.size < 2 || flatItems.isEmpty()) return IntArray(0)
    val startIndices = ArrayList<Int>(topNodes.size)
    var lastTopId: String? = null
    for (index in flatItems.indices) {
        val topId = flatItems[index].topLevelId
        if (topId != lastTopId) {
            startIndices.add(index)
            lastTopId = topId
        }
    }
    return if (startIndices.size >= 2) {
        IntArray(startIndices.size) { startIndices[it] }
    } else {
        IntArray(0)
    }
}

internal fun resolveFlatTocHapticBucket(index: Int, totalCount: Int): Int {
    if (totalCount <= 0) return 0
    val step = maxOf(
        TocPaneConfig.FLAT_TOC_HAPTIC_MIN_STEP,
        totalCount / TocPaneConfig.FLAT_TOC_HAPTIC_TARGET_BUCKETS,
    )
    return index.coerceAtLeast(0) / step
}

internal fun resolveActiveTocNodeId(
    flatItems: List<FlatTocItem>,
    currentChapterIndex: Int,
    activeAnchorId: String?
): String? {
    val normalizedAnchor = activeAnchorId?.trim()?.takeIf { it.isNotEmpty() }
    var rootCandidateId: String? = null
    var firstCandidateId: String? = null
    for (item in flatItems) {
        val node = item.node
        if (node.targetChapterIndex != currentChapterIndex) continue
        if (firstCandidateId == null) firstCandidateId = node.id
        val nodeAnchor = node.targetAnchor?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedAnchor != null && nodeAnchor.equals(normalizedAnchor, ignoreCase = true)) {
            return node.id
        }
        if (rootCandidateId == null && nodeAnchor == null) {
            rootCandidateId = node.id
        }
    }
    return rootCandidateId ?: firstCandidateId
}

/**
 * 将多叉树状目录结构递归展平为适合 [LazyColumn] 渲染的一维扁平列表。
 */
fun flattenAllNodes(nodes: List<TocNode>): List<FlatTocItem> {
    if (nodes.isEmpty()) return emptyList()
    val result = ArrayList<FlatTocItem>(nodes.size * 2)
    for (topNode in nodes) {
        appendFlattenedNode(topNode, topNode.id, 0, result)
    }
    return result
}

private fun appendFlattenedNode(
    item: TocNode,
    topId: String,
    currentVisualDepth: Int,
    result: MutableList<FlatTocItem>
) {
    val isDivider = item.targetChapterIndex == null
    val selfDepth = if (isDivider) 0 else currentVisualDepth
    result.add(
        FlatTocItem(
            node = item,
            topLevelId = topId,
            visualDepth = selfDepth
        )
    )

    val nextDepth = if (isDivider) 0 else currentVisualDepth + 1
    for (child in item.children) {
        appendFlattenedNode(child, topId, nextDepth, result)
    }
}

// endregion

// region 4. 预览与模拟数据 (Previews)

private val previewMockTocNodes = listOf(
    TocNode(
        id = "vol_1",
        title = "第一卷 · 暮秋之章",
        targetChapterIndex = null,
        children = listOf(
            TocNode(id = "ch_1", title = "第一章 初始之旅", targetChapterIndex = 0),
            TocNode(id = "ch_2", title = "第二章 林中回响", targetChapterIndex = 1)
        )
    ),
    TocNode(
        id = "vol_2",
        title = "第二卷 · 凛冬之境",
        targetChapterIndex = null,
        children = listOf(
            TocNode(id = "ch_3", title = "第三章 冰晶城堡", targetChapterIndex = 2)
        )
    )
)

@Preview(name = "TOC Components - Normal", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun TocComponentsPreview() {
    AperireTheme {
        val flatItems = remember { flattenAllNodes(previewMockTocNodes) }
        val navState = rememberTocNavigationState(
            flatItems = flatItems,
            topNodes = previewMockTocNodes,
            currentChapterIndex = 1
        )

        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp)
        ) {
            TocPane(
                flatItems = flatItems,
                currentChapterIndex = 1,
                onSelectChapter = { _, _ -> },
                navigationState = navState,
                showLocateFab = true
            )
        }
    }
}

@Preview(name = "TOC Pane - Dark", showBackground = true, widthDp = 360, heightDp = 480, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TocPaneDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val flatItems = remember { flattenAllNodes(previewMockTocNodes) }
        Box(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp)
        ) {
            TocPane(
                flatItems = flatItems,
                currentChapterIndex = 2,
                onSelectChapter = { _, _ -> },
                showLocateFab = true
            )
        }
    }
}

// endregion
