package com.dollchestra.aperire.ui.components.book

import android.content.res.Configuration
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.dollchestra.aperire.ui.designsystem.kit.rememberIsolatedNestedScrollConnection
import com.dollchestra.aperire.ui.designsystem.kit.rememberLazyListFastScrollState
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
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
    private var pinnedTopNodeId: String? by mutableStateOf(null)
    internal var isProgrammaticScrollRunning: Boolean = false
        private set

    val activeTopNodeId: String? by derivedStateOf {
        val items = flatItems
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
                    items.getOrNull(currentReadingPos)?.topLevelId ?: items.first().topLevelId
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
            items.getOrNull(currentReadingPos)?.topLevelId ?: topNodes.firstOrNull()?.id
        }
    }

    private var activeListScrollJob: Job? = null

    fun scrollToTopNode(targetNode: TocNode) {
        val targetIndex = flatItems.indexOfFirst { it.node.id == targetNode.id }
        if (targetIndex < 0) return
        pinnedTopNodeId = targetNode.id
        launchExclusiveListScroll {
            listState.smoothJumpToItem(targetIndex)
        }
    }

    fun locateCurrentChapter() {
        val targetPos = currentReadingPos
        if (targetPos < 0) return
        val targetScrollIndex = (targetPos - TocPaneConfig.READING_CONTEXT_LEADING_ITEMS).coerceAtLeast(0)
        pinnedTopNodeId = flatItems.getOrNull(targetPos)?.topLevelId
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
    var isFastScrolling by remember { mutableStateOf(false) }
    val showLocatePill by remember(navigationState, showLocateFab) {
        derivedStateOf {
            val targetPos = navigationState.currentReadingPos
            if (!showLocateFab || targetPos < 0) {
                false
            } else {
                val visibleItems = navigationState.listState.layoutInfo.visibleItemsInfo
                visibleItems.isNotEmpty() && visibleItems.none { it.index == targetPos }
            }
        }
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
    val fastScrollState = navigationState.fastScrollState ?: rememberLazyListFastScrollState(
        listState = navigationState.listState,
        itemCount = flatItems.size,
        itemKindForIndex = itemKindForIndex,
    )
    val segmentStartIndices = remember(flatItems, navigationState.showTopRail, navigationState.topNodes) {
        buildTocSegmentStartIndices(
            flatItems = flatItems,
            showTopRail = navigationState.showTopRail,
            topNodes = navigationState.topNodes,
        )
    }
    val hasVolumeSegments = segmentStartIndices.size >= 2
    val labelForIndex = remember(flatItems) {
        { index: Int -> flatItems.getOrNull(index)?.node?.title }
    }
    val topTitleById = remember(navigationState.topNodes) {
        navigationState.topNodes.associate { it.id to it.title }
    }
    val subtitleForIndex = remember(flatItems, topTitleById, hasVolumeSegments) {
        if (hasVolumeSegments) {
            { index: Int -> flatItems.getOrNull(index)?.topLevelId?.let(topTitleById::get) }
        } else {
            null
        }
    }
    val hapticBucketForIndex = remember(flatItems, hasVolumeSegments) {
        if (hasVolumeSegments) {
            { index: Int -> flatItems.getOrNull(index)?.topLevelId }
        } else {
            val total = flatItems.size
            { index: Int -> resolveFlatTocHapticBucket(index = index, totalCount = total) }
        }
    }

    val listOverscrollEffect = rememberOverscrollEffect()
    val listNestedScrollConnection = rememberIsolatedNestedScrollConnection(listOverscrollEffect, isolateNestedScroll)
    val visualSpec = rememberTocRowVisualSpec()

    Box(modifier = modifier) {
        LazyColumn(
            state = navigationState.listState,
            overscrollEffect = if (isolateNestedScroll) null else listOverscrollEffect,
            contentPadding = contentPadding,
            modifier = Modifier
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
        ) {
            items(flatItems, key = { it.node.id }) { item ->
                TocFlatRow(
                    item = item,
                    isCurrent = activeTocNodeId != null && item.node.id == activeTocNodeId,
                    visualSpec = visualSpec,
                    onSelectChapter = onSelectChapter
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
                    visualSpec = visualSpec,
                    onSelectChapter = onSelectChapter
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
    visualSpec: TocRowVisualSpec,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit
) {
    val node = item.node
    val targetIndex = node.targetChapterIndex
    if (targetIndex == null) {
        TocSectionDivider(
            title = node.title,
            textStyle = visualSpec.sectionHeaderTextStyle,
            dividerLineColor = visualSpec.dividerLineColor
        )
    } else {
        TocChapterRow(
            title = node.title,
            visualDepth = item.visualDepth,
            isCurrent = isCurrent,
            textStyle = visualSpec.chapterTextStyle,
            guideLineColor = visualSpec.guideLineColor,
            onClick = { onSelectChapter(targetIndex, node.targetAnchor) }
        )
    }
}

@Composable
private fun TocSectionDivider(
    title: String,
    textStyle: TextStyle,
    dividerLineColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp)
    ) {
        Text(
            text = title,
            style = textStyle,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.width(8.dp))

        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.8.dp,
            color = dividerLineColor
        )
    }
}

@Composable
private fun TocChapterRow(
    title: String,
    visualDepth: Int,
    isCurrent: Boolean,
    textStyle: TextStyle,
    guideLineColor: Color,
    onClick: () -> Unit
) {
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
                        strokeWidth = strokeWidthPx
                    )
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(guideLineModifier)
            .padding(vertical = 1.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = PillShape,
            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = baseIndentDp)
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = title,
                    style = textStyle,
                    fontWeight = when {
                        isCurrent -> FontWeight.SemiBold
                        visualDepth == 0 -> FontWeight.Medium
                        else -> FontWeight.Normal
                    },
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 跨距超出阈值时先预置视口锚点，再通过物理弹簧减速落位，消除超长跨距滚动时的中间项连续测量掉帧。
 */
private suspend fun LazyListState.smoothJumpToItem(targetIndex: Int) {
    if (targetIndex < 0) return

    val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visibleItem != null) {
        if (visibleItem.offset != 0) {
            animateScrollBy(
                value = visibleItem.offset.toFloat(),
                animationSpec = MotionTokens.SmoothPlacementFloat
            )
        }
        return
    }

    val delta = targetIndex - firstVisibleItemIndex
    if (abs(delta) > TocPaneConfig.PRE_JUMP_WINDOW_ITEMS) {
        val preJumpIndex = if (delta > 0) {
            (targetIndex - TocPaneConfig.PRE_JUMP_WINDOW_ITEMS).coerceAtLeast(0)
        } else {
            targetIndex + TocPaneConfig.PRE_JUMP_WINDOW_ITEMS
        }
        scrollToItem(preJumpIndex)
    }

    val settledVisibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (settledVisibleItem != null) {
        if (settledVisibleItem.offset != 0) {
            animateScrollBy(
                value = settledVisibleItem.offset.toFloat(),
                animationSpec = MotionTokens.SmoothPlacementFloat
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
