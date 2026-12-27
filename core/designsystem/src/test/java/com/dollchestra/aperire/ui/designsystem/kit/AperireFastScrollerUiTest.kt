package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireFastScrollerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildFastScrollRowMap_accountsForFullSpanHeadersAndListItemKinds() {
        // 3 列布局：[Header0, Book1, Book2, Book3, Book4, Header5, Book6]
        val fullSpanSet = setOf(0, 5)
        val gridRowMap = buildFastScrollRowMap(
            itemCount = 7,
            columns = 3,
            itemKindForIndex = { idx ->
                if (idx in fullSpanSet) AperireFastScrollItemKind.SectionHeader else AperireFastScrollItemKind.Standard
            },
        )

        assertEquals(5, gridRowMap.rowCount)
        assertEquals(listOf(0, 1, 4, 5, 6), gridRowMap.rowFirstDataIndex.toList())
        assertEquals(listOf(0, 1, 1, 1, 2, 3, 4), gridRowMap.dataIndexToRow.toList())
        assertEquals(
            listOf(
                AperireFastScrollItemKind.SectionHeader,
                AperireFastScrollItemKind.Standard,
                AperireFastScrollItemKind.Standard,
                AperireFastScrollItemKind.SectionHeader,
                AperireFastScrollItemKind.Standard,
            ),
            gridRowMap.rowKind.toList(),
        )

        val listRowMap = buildFastScrollRowMap(
            itemCount = 3,
            columns = 1,
            itemKindForIndex = { idx ->
                when (idx) {
                    0 -> AperireFastScrollItemKind.SectionHeader
                    1 -> AperireFastScrollItemKind.ExpandedGroup
                    else -> AperireFastScrollItemKind.Standard
                }
            },
        )
        assertEquals(
            listOf(
                AperireFastScrollItemKind.SectionHeader,
                AperireFastScrollItemKind.ExpandedGroup,
                AperireFastScrollItemKind.Standard,
            ),
            listRowMap.rowKind.toList(),
        )

        val geom = buildLockedDragGeometry(
            rowMap = gridRowMap,
            topAnchorStepPx = 0f,
            standardRowStepPx = 200f,
            sectionRowStepPx = 60f,
            beforePaddingPx = 150f,
            afterPaddingPx = 110f,
            viewportHeightPx = 500f,
        )
        assertEquals(0, resolveDataIndexForPixelFraction(gridRowMap, geom, 0f))
        assertEquals(6, resolveDataIndexForPixelFraction(gridRowMap, geom, 1f))
        assertEquals(0 to 0, geom.locateRowForScrollPx(0f))
        assertEquals(1 to 40, geom.locateRowForScrollPx(100f))
    }

    @Test
    fun lockedDragGeometry_piecewiseAnchorPreventsBottomReversalAndJump() {
        val rowMap = buildFastScrollRowMap(
            itemCount = 40,
            columns = 1,
            itemKindForIndex = { AperireFastScrollItemKind.Standard },
        )
        val base = buildLockedDragGeometry(
            rowMap = rowMap,
            topAnchorStepPx = 40f,
            standardRowStepPx = 300f,
            sectionRowStepPx = 80f,
            beforePaddingPx = 100f,
            afterPaddingPx = 100f,
            viewportHeightPx = 1000f,
        )

        // 模拟底部实际滚动高度小于估算 maxScrollPx 时起拖向上：绝不可产生反向滚动
        val bottomAnchored = base.withDragAnchor(
            startFraction = 1f,
            rawCurrentScrollPx = 7200f,
            canScrollBackward = true,
            canScrollForward = false,
        )
        assertEquals(7200f, bottomAnchored.targetScrollPxForFraction(1f), 0.1f)
        val slightlyUp = bottomAnchored.targetScrollPxForFraction(0.95f)
        assertTrue("Expected strictly upward target from bottom (got $slightlyUp)", slightlyUp < 7200f)
        assertEquals(0f, bottomAnchored.targetScrollPxForFraction(0f), 0.1f)

        // 模拟中部起拖：起拖点零跳变，全程单调递增
        val midAnchored = base.withDragAnchor(
            startFraction = 0.4f,
            rawCurrentScrollPx = 5000f,
            canScrollBackward = true,
            canScrollForward = true,
        )
        assertEquals(5000f, midAnchored.targetScrollPxForFraction(0.4f), 0.1f)
        var prev = -1f
        for (step in 0..20) {
            val current = midAnchored.targetScrollPxForFraction(step / 20f)
            assertTrue("Expected monotonic targetScrollPx at step $step ($prev -> $current)", current >= prev)
            prev = current
        }
    }

    @Test
    fun thumbHorizontalCenter_staysCoaxialWithTrackAcrossIdleAndDragInLtrAndRtl() {
        val containerWidth = 400f
        val bleedEnd = 8f
        val idleMargin = 4f
        val idleWidth = 6f
        val activeMargin = 8f
        val activeWidth = 28f

        for (drag in listOf(0f, 0.5f, 1f)) {
            val centerFromEnd = computeFastScrollerCenterFromEndPx(
                idleEndMarginPx = idleMargin,
                idleThumbWidthPx = idleWidth,
                activeEndMarginPx = activeMargin,
                activeThumbWidthPx = activeWidth,
                dragProgress = drag,
            )
            val ltrTx = computeFastScrollerThumbTranslationXPx(
                bleedEndPx = bleedEnd,
                activeThumbWidthPx = activeWidth,
                centerFromEndPx = centerFromEnd,
                slideOutPx = 0f,
                isRtl = false,
            )
            val ltrInnerBoxCenter = containerWidth - bleedEnd - activeWidth * 0.5f + ltrTx
            assertEquals(containerWidth - centerFromEnd, ltrInnerBoxCenter, 0.001f)

            val rtlTx = computeFastScrollerThumbTranslationXPx(
                bleedEndPx = bleedEnd,
                activeThumbWidthPx = activeWidth,
                centerFromEndPx = centerFromEnd,
                slideOutPx = 0f,
                isRtl = true,
            )
            val rtlInnerBoxCenter = bleedEnd + activeWidth * 0.5f + rtlTx
            assertEquals(centerFromEnd, rtlInnerBoxCenter, 0.001f)
        }
    }

    @Test
    fun thumbCenterY_flushAlignsIdleAndActiveHandleEdgesWithTrackEnds() {
        val trackTop = 24f
        val trackBottom = 624f
        val idleH = 32f
        val activeH = 48f

        val idleTopCenter = computeFastScrollerThumbCenterYPx(trackTop, trackBottom, idleH, 0f)
        val idleBottomCenter = computeFastScrollerThumbCenterYPx(trackTop, trackBottom, idleH, 1f)
        assertEquals(trackTop, idleTopCenter - idleH * 0.5f, 0.001f)
        assertEquals(trackBottom, idleBottomCenter + idleH * 0.5f, 0.001f)

        val activeTopCenter = computeFastScrollerThumbCenterYPx(trackTop, trackBottom, activeH, 0f)
        val activeBottomCenter = computeFastScrollerThumbCenterYPx(trackTop, trackBottom, activeH, 1f)
        assertEquals(trackTop, activeTopCenter - activeH * 0.5f, 0.001f)
        assertEquals(trackBottom, activeBottomCenter + activeH * 0.5f, 0.001f)
    }

    @Test
    fun computePixelScrollFraction_pinsToEndsAndInterpolatesMiddle() {
        assertEquals(0f, computePixelScrollFraction(false, true, 0f, 1000f), 0.0001f)
        assertEquals(1f, computePixelScrollFraction(true, false, 950f, 1000f), 0.0001f)
        assertEquals(0.5f, computePixelScrollFraction(true, true, 500f, 1000f), 0.0001f)
    }

    @Test
    fun fastScroller_appearsOnScroll_dragsToLastBubbleLabel_andHidesAfterIdle() {
        lateinit var gridState: LazyGridState
        lateinit var fastScrollState: AperireFastScrollState
        val itemCount = 78
        val labels = List(itemCount) { idx ->
            val bucket = ('A'.code + (idx / 3).coerceAtMost(25)).toChar()
            bucket.toString()
        }

        composeRule.setContent {
            AperireTheme {
                gridState = rememberLazyGridState()
                fastScrollState = rememberLazyGridFastScrollState(
                    gridState = gridState,
                    itemCount = itemCount,
                    columns = 3,
                    headerItemCount = 1,
                    topAnchorHeightPx = 0f,
                )
                val labelForIndex = remember(labels) { { i: Int -> labels.getOrNull(i) } }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("test_fast_scroll_grid"),
                    ) {
                        item(key = "top_anchor", span = { GridItemSpan(maxLineSpan) }) {
                            Spacer(modifier = Modifier.fillMaxWidth().height(0.dp))
                        }
                        items(itemCount) { index ->
                            Box(modifier = Modifier.height(140.dp)) {
                                Text("Book $index")
                            }
                        }
                    }
                    AperireFastScrollerOverlay(
                        state = fastScrollState,
                        labelForIndex = labelForIndex,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).assertDoesNotExist()

        composeRule.mainClock.autoAdvance = false

        // 主动滑动列表后显现手柄
        composeRule.onNodeWithTag("test_fast_scroll_grid").performTouchInput {
            swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 120)
        }
        composeRule.mainClock.advanceTimeBy(200)
        assertTrue(
            "Expected grid to scroll after swipeUp",
            fastScrollState.scrollFraction > 0f,
        )
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).assertIsDisplayed()

        // 按住握把分段拖动到底部：全程单调且最终气泡精确命中末尾标签 "Z"
        fun scrollCursor(): Long =
            gridState.firstVisibleItemIndex.toLong() * 10_000L + gridState.firstVisibleItemScrollOffset.toLong()

        var prevCursor = scrollCursor()
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
            down(Offset(width * 0.7f, height * 0.5f))
            advanceEventTime(30)
        }
        val dragSteps = listOf(180f, 420f, 760f, 1600f, 2600f)
        for (dy in dragSteps) {
            composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
                moveTo(Offset(width * 0.7f, height * 0.5f + dy))
                advanceEventTime(32)
            }
            composeRule.mainClock.advanceTimeBy(48)
            val nextCursor = scrollCursor()
            assertTrue(
                "Expected monotonic downward scroll without jitter at dy=$dy (prev=$prevCursor, next=$nextCursor)",
                nextCursor >= prevCursor,
            )
            prevCursor = nextCursor
        }
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("Z")

        // 松手并静置超过 1.3s 自动收起
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(2500)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).assertDoesNotExist()
    }

    @Test
    fun listFastScroller_withMixedRowHeights_dragsUpMonotonicallyFromBottom() {
        lateinit var listState: LazyListState
        lateinit var fastScrollState: AperireFastScrollState
        // 混合分区标题（矮）、分组卡片（高）、普通书籍（中）
        val itemCount = 36
        val kinds = List(itemCount) { idx ->
            when {
                idx % 9 == 0 -> AperireFastScrollItemKind.SectionHeader
                idx % 9 == 1 -> AperireFastScrollItemKind.ExpandedGroup
                else -> AperireFastScrollItemKind.Standard
            }
        }
        val labels = List(itemCount) { idx -> "S${idx / 9 + 1}" }

        composeRule.setContent {
            AperireTheme {
                listState = rememberLazyListState()
                fastScrollState = rememberLazyListFastScrollState(
                    listState = listState,
                    itemCount = itemCount,
                    itemKindForIndex = { idx -> kinds.getOrElse(idx) { AperireFastScrollItemKind.Standard } },
                    headerItemCount = 1,
                    topAnchorHeightPx = 96f,
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("test_fast_scroll_list"),
                    ) {
                        item(key = "top_anchor") {
                            Spacer(modifier = Modifier.fillMaxWidth().height(32.dp))
                        }
                        items(itemCount) { idx ->
                            val rowHeight = when (kinds[idx]) {
                                AperireFastScrollItemKind.SectionHeader -> 36.dp
                                AperireFastScrollItemKind.ExpandedGroup -> 180.dp
                                AperireFastScrollItemKind.Standard -> 108.dp
                            }
                            Box(modifier = Modifier.fillMaxWidth().height(rowHeight)) {
                                Text("Item $idx")
                            }
                        }
                    }
                    AperireFastScrollerOverlay(
                        state = fastScrollState,
                        labelForIndex = { i -> labels.getOrNull(i) },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // 先滚到列表最底部，呼出手柄
        composeRule.runOnIdle {
            runBlocking {
                listState.scrollToItem(itemCount, 10_000)
            }
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).assertIsDisplayed()

        fun scrollCursor(): Long =
            listState.firstVisibleItemIndex.toLong() * 10_000L + listState.firstVisibleItemScrollOffset.toLong()

        var prevCursor = scrollCursor()
        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
            down(Offset(width * 0.7f, height * 0.5f))
            advanceEventTime(30)
        }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("S4")

        // 从底部向上拖动：每步必须严格单调向上（cursor <= prevCursor），无反向抖动，并回到 S1
        val upwardSteps = listOf(-120f, -360f, -800f, -1800f, -2600f)
        for (dy in upwardSteps) {
            composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
                moveTo(Offset(width * 0.7f, height * 0.5f + dy))
                advanceEventTime(32)
            }
            composeRule.mainClock.advanceTimeBy(48)
            val nextCursor = scrollCursor()
            assertTrue(
                "Expected monotonic upward scroll from bottom at dy=$dy (prev=$prevCursor, next=$nextCursor)",
                nextCursor <= prevCursor,
            )
            prevCursor = nextCursor
        }
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG).assertTextEquals("S1")
        assertEquals(0, listState.firstVisibleItemIndex)
    }

    @Test
    fun segmentedTrackGeometry_roundTripsFractionsAndMergesDenseBreakpoints() {
        val rowMap = buildFastScrollRowMap(
            itemCount = 60,
            columns = 1,
            itemKindForIndex = { idx ->
                if (idx % 15 == 0) AperireFastScrollItemKind.SectionHeader else AperireFastScrollItemKind.Standard
            },
        )
        val geom = buildLockedDragGeometry(
            rowMap = rowMap,
            topAnchorStepPx = 0f,
            standardRowStepPx = 100f,
            sectionRowStepPx = 50f,
            beforePaddingPx = 0f,
            afterPaddingPx = 0f,
            viewportHeightPx = 600f,
        ).withDragAnchor(
            startFraction = 0.35f,
            rawCurrentScrollPx = 1800f,
            canScrollBackward = true,
            canScrollForward = true,
        )

        for (step in 0..10) {
            val f = step / 10f
            val scrollPx = geom.targetScrollPxForFraction(f)
            assertEquals(f, geom.fractionForScrollPx(scrollPx), 0.002f)
        }
        val tailSectionFraction = resolvePixelFractionForDataIndex(rowMap, geom, 56)
        assertTrue(
            "Expected trailing viewport item fraction strictly below 1f (was $tailSectionFraction)",
            tailSectionFraction in 0.9f..0.98f,
        )
        assertEquals(56, resolveDataIndexForPixelFraction(rowMap, geom, tailSectionFraction))

        // 4 个分卷中第 2/3 个起点极其接近，验证过密断点被合并但逻辑段归属连续覆盖 0..3
        val fractions = floatArrayOf(0f, 0.30f, 0.305f, 0.70f)
        val segments = computeFastScrollTrackSegments(
            segmentStartFractions = fractions,
            railTopPx = 20f,
            railBottomPx = 620f,
            thumbHeightPx = 48f,
            gapPx = 6f,
            minSegmentHeightPx = 16f,
        )
        assertEquals(3, segments.size)
        assertEquals(0..0, segments[0].firstSegmentIndex..segments[0].lastSegmentIndex)
        assertEquals(1..2, segments[1].firstSegmentIndex..segments[1].lastSegmentIndex)
        assertEquals(3..3, segments[2].firstSegmentIndex..segments[2].lastSegmentIndex)
        assertTrue(segments[1].topPx - segments[0].bottomPx >= 5.9f)
        assertTrue(segments[2].topPx - segments[1].bottomPx >= 5.9f)

        assertEquals(0, resolveActiveTrackSegmentIndex(fractions, 0.1f))
        assertEquals(2, resolveActiveTrackSegmentIndex(fractions, 0.5f))
        assertEquals(3, resolveActiveTrackSegmentIndex(fractions, 1f))
    }

    @Test
    fun segmentedFastScroller_showsTrackOnScrollAndReportsDragAnchorIndex() {
        lateinit var listState: LazyListState
        val reportedAnchors = mutableListOf<Int?>()
        val itemCount = 48
        val segmentStarts = intArrayOf(0, 16, 32)

        composeRule.setContent {
            AperireTheme {
                listState = rememberLazyListState()
                val fastScrollState = rememberLazyListFastScrollState(
                    listState = listState,
                    itemCount = itemCount,
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("test_segmented_list"),
                    ) {
                        items(itemCount) { idx ->
                            Box(modifier = Modifier.fillMaxWidth().height(90.dp)) {
                                Text("Chapter $idx")
                            }
                        }
                    }
                    AperireFastScrollerOverlay(
                        state = fastScrollState,
                        labelForIndex = { i -> "Chapter $i" },
                        segmentStartIndices = segmentStarts,
                        hapticBucketForIndex = { i -> i / 16 },
                        hapticStyle = AperireFastScrollHapticStyle.Tick,
                        onAnchorDataIndexChange = { reportedAnchors.add(it) },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FAST_SCROLLER_TRACK_TEST_TAG).assertDoesNotExist()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("test_segmented_list").performTouchInput {
            swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 120)
        }
        composeRule.mainClock.advanceTimeBy(200)
        // 普通滑动露出滚动条时，淡色分段轨道同步显现
        composeRule.onNodeWithTag(FAST_SCROLLER_TRACK_TEST_TAG).assertIsDisplayed()

        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
            down(Offset(width * 0.7f, height * 0.5f))
            advanceEventTime(30)
            moveTo(Offset(width * 0.7f, height * 0.5f + 2200f))
            advanceEventTime(32)
        }
        composeRule.mainClock.advanceTimeBy(150)
        assertEquals(itemCount - 1, reportedAnchors.lastOrNull())
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("Chapter ${itemCount - 1}")

        composeRule.onNodeWithTag(FAST_SCROLLER_THUMB_TEST_TAG).performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(100)
        assertEquals(null, reportedAnchors.lastOrNull())
    }

    @Test
    fun trackRail_quickTapJumpsDirectlyWithoutBubble_andHoldActivatesDragAndBubble() {
        lateinit var listState: LazyListState
        val itemCount = 60

        composeRule.setContent {
            AperireTheme {
                listState = rememberLazyListState()
                val fastScrollState = rememberLazyListFastScrollState(
                    listState = listState,
                    itemCount = itemCount,
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("test_rail_list"),
                    ) {
                        items(itemCount) { idx ->
                            Box(modifier = Modifier.fillMaxWidth().height(90.dp)) {
                                Text("Item $idx")
                            }
                        }
                    }
                    AperireFastScrollerOverlay(
                        state = fastScrollState,
                        labelForIndex = { i -> "L$i" },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false

        // 轻滑呼出滚动条（停在顶部附近）
        composeRule.onNodeWithTag("test_rail_list").performTouchInput {
            swipeUp(startY = height * 0.6f, endY = height * 0.45f, durationMillis = 100)
        }
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).assertIsDisplayed()

        // 1. 快速点击轨道底部：平滑滚动到底部，不弹出激活气泡
        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            down(Offset(width * 0.9f, height * 0.95f))
            advanceEventTime(40)
            up()
        }
        composeRule.mainClock.advanceTimeBy(600)
        assertTrue(
            "Expected quick tap near bottom of rail to jump near end (firstVisible=${listState.firstVisibleItemIndex})",
            listState.firstVisibleItemIndex >= itemCount - 15,
        )
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG).assertDoesNotExist()

        // 2. 按住轨道顶部超过激活阈值：平滑滑回顶部并立即在气泡展示目标位置（不瞬移、不闪烁），随后可继续拖拽到底部
        val preHoldFirstVisible = listState.firstVisibleItemIndex
        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            down(Offset(width * 0.9f, height * 0.05f))
            advanceEventTime(160)
        }
        composeRule.mainClock.advanceTimeBy(140)
        assertTrue(
            "Expected hold-on-track to glide smoothly rather than teleporting in one frame " +
                "(pre=$preHoldFirstVisible, current=${listState.firstVisibleItemIndex})",
            listState.firstVisibleItemIndex in 1 until preHoldFirstVisible,
        )
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("L0")
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals(0, listState.firstVisibleItemIndex)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("L0")

        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            moveTo(Offset(width * 0.9f, height * 0.98f))
            advanceEventTime(40)
        }
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("L${itemCount - 1}")

        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            up()
        }
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeBy(350)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG).assertDoesNotExist()

        // 3. 按住轨道顶部滑行尚未落定时立即拖动：立刻打断滑行并 1:1 跟手滑向目标位置（不卡顿）
        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            down(Offset(width * 0.9f, height * 0.05f))
            advanceEventTime(160)
        }
        composeRule.mainClock.advanceTimeBy(160)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
            .assertTextEquals("L0")
        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            moveTo(Offset(width * 0.9f, height * 0.55f))
            advanceEventTime(32)
        }
        composeRule.mainClock.advanceTimeBy(150)
        composeRule.onNodeWithTag(FAST_SCROLLER_BUBBLE_TEST_TAG)
            .assertIsDisplayed()
        assertTrue(
            "Expected mid-glide drag breakaway to track finger immediately (firstVisible=${listState.firstVisibleItemIndex})",
            listState.firstVisibleItemIndex in 15..35,
        )
        composeRule.onNodeWithTag(FAST_SCROLLER_RAIL_TEST_TAG).performTouchInput {
            up()
        }
    }
}
