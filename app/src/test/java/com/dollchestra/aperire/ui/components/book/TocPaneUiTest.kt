package com.dollchestra.aperire.ui.components.book

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class TocPaneUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildTocSegmentStartIndices_extractsVolumeStartsOnlyWhenTopRailVisible() {
        val tree = buildMultiVolumeTree(volumes = 3, chaptersPerVolume = 5)
        val flat = flattenAllNodes(tree)

        assertArrayEquals(
            intArrayOf(0, 6, 12),
            buildTocSegmentStartIndices(flatItems = flat, showTopRail = true, topNodes = tree),
        )
        assertArrayEquals(
            IntArray(0),
            buildTocSegmentStartIndices(flatItems = flat, showTopRail = false, topNodes = tree),
        )
        assertEquals(0, resolveFlatTocHapticBucket(index = 9, totalCount = 50))
        assertEquals(1, resolveFlatTocHapticBucket(index = 10, totalCount = 50))
        assertEquals(0, resolveFlatTocHapticBucket(index = 24, totalCount = 500))
        assertEquals(1, resolveFlatTocHapticBucket(index = 25, totalCount = 500))
    }

    @Test
    fun tocPane_fastScrollSyncsTopNodeRail_showsChapterTitleBubble_andHidesLocateFabWhileDragging() {
        val tree = buildMultiVolumeTree(volumes = 4, chaptersPerVolume = 20)
        val flat = flattenAllNodes(tree)
        lateinit var navState: TocNavigationState

        composeRule.setContent {
            AperireTheme {
                navState = rememberTocNavigationState(
                    flatItems = flat,
                    topNodes = tree,
                    currentChapterIndex = 0,
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    TopNodeRail(navigationState = navState)
                    TocPane(
                        flatItems = flat,
                        currentChapterIndex = 0,
                        onSelectChapter = { _, _ -> },
                        navigationState = navState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        showLocateFab = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        }

        val locateFabLabel = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.reader_toc_current_reading)

        composeRule.waitForIdle()
        assertEquals("vol_0", navState.activeTopNodeId)

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("aperire_fast_scroller_segmented_track").assertDoesNotExist()
        composeRule.onNodeWithTag("aperire_fast_scroller_thumb").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(locateFabLabel).assertDoesNotExist()

        composeRule.onNodeWithTag(TOC_LIST_TEST_TAG).performTouchInput {
            swipeUp(startY = height * 0.8f, endY = height * 0.15f, durationMillis = 120)
        }
        composeRule.mainClock.advanceTimeBy(200)

        composeRule.onNodeWithTag("aperire_fast_scroller_thumb").assertIsDisplayed()
        composeRule.onNodeWithTag("aperire_fast_scroller_segmented_track").assertIsDisplayed()

        // 抓住手柄拖到底部最后一卷：气泡展示末章纯净标题，TopNodeRail 联动到 vol_3，拖拽期间隐藏定位 FAB
        composeRule.onNodeWithTag("aperire_fast_scroller_thumb").performTouchInput {
            down(Offset(width * 0.7f, height * 0.5f))
            advanceEventTime(30)
            moveTo(Offset(width * 0.7f, height * 0.5f + 2400f))
            advanceEventTime(32)
        }
        composeRule.mainClock.advanceTimeBy(180)

        assertEquals("vol_3", navState.activeTopNodeId)
        composeRule.onNodeWithTag("aperire_fast_scroller_bubble")
            .assertIsDisplayed()
            .assertTextEquals("Volume 4", "Volume 4 Chapter 20")
        composeRule.onNodeWithContentDescription(locateFabLabel).assertDoesNotExist()

        // 松手后仍不在当前阅读章，定位 FAB 恢复显示
        composeRule.onNodeWithTag("aperire_fast_scroller_thumb").performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(300)
        assertTrue(navState.listState.firstVisibleItemIndex > 0)
        composeRule.onNodeWithContentDescription(locateFabLabel).assertIsDisplayed()
    }

    @Test
    fun tocPane_scrollingToTopAndBottomEdges_activatesEveryTrailingShortVolumeWithoutSkipping() {
        val tree = listOf(
            buildVolumeNode(volIdx = 0, chapterStart = 0, chapterCount = 2),
            buildVolumeNode(volIdx = 1, chapterStart = 2, chapterCount = 25),
            buildVolumeNode(volIdx = 2, chapterStart = 27, chapterCount = 25),
            buildVolumeNode(volIdx = 3, chapterStart = 52, chapterCount = 3),
            buildVolumeNode(volIdx = 4, chapterStart = 55, chapterCount = 3),
            buildVolumeNode(volIdx = 5, chapterStart = 58, chapterCount = 3),
        )
        val flat = flattenAllNodes(tree)
        lateinit var navState: TocNavigationState

        composeRule.setContent {
            AperireTheme {
                navState = rememberTocNavigationState(
                    flatItems = flat,
                    topNodes = tree,
                    currentChapterIndex = 10,
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    TopNodeRail(navigationState = navState)
                    TocPane(
                        flatItems = flat,
                        currentChapterIndex = 10,
                        onSelectChapter = { _, _ -> },
                        navigationState = navState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals("vol_1", navState.activeTopNodeId)

        // 逐步下拉到末尾（无甩尾惯性）：尾部多个不足一屏的短分卷应逐个按顺序被激活，绝不跳过中间卷
        composeRule.mainClock.autoAdvance = false
        val visitedVolumes = linkedSetOf<String>()
        composeRule.onNodeWithTag(TOC_LIST_TEST_TAG).performTouchInput {
            down(Offset(width * 0.5f, height * 0.85f))
            advanceEventTime(30)
        }
        for (step in 1..38) {
            composeRule.onNodeWithTag(TOC_LIST_TEST_TAG).performTouchInput {
                val targetY = height * 0.85f - step * 180f
                moveTo(Offset(width * 0.5f, targetY))
                advanceEventTime(32)
            }
            composeRule.mainClock.advanceTimeBy(32)
            navState.activeTopNodeId?.let(visitedVolumes::add)
        }
        composeRule.onNodeWithTag(TOC_LIST_TEST_TAG).performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(200)
        navState.activeTopNodeId?.let(visitedVolumes::add)
        assertTrue(
            "Expected trailing short volumes vol_3, vol_4, vol_5 all visited without skipping (visited=$visitedVolumes)",
            visitedVolumes.containsAll(listOf("vol_3", "vol_4", "vol_5")),
        )
        assertEquals("vol_5", navState.activeTopNodeId)

        // 拖拽快速滚动条到顶部并松手：首卷仅 2 章也应稳定激活首卷节点
        composeRule.onNodeWithTag("aperire_fast_scroller_rail").performTouchInput {
            down(Offset(width * 0.9f, height * 0.05f))
            advanceEventTime(160)
        }
        composeRule.mainClock.advanceTimeBy(650)
        assertEquals("vol_0", navState.activeTopNodeId)
        composeRule.onNodeWithTag("aperire_fast_scroller_rail").performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(150)
        assertEquals("vol_0", navState.activeTopNodeId)
    }

    private fun buildVolumeNode(volIdx: Int, chapterStart: Int, chapterCount: Int): TocNode =
        TocNode(
            id = "vol_$volIdx",
            title = "Volume ${volIdx + 1}",
            targetChapterIndex = null,
            children = List(chapterCount) { chIdx ->
                TocNode(
                    id = "vol_${volIdx}_ch_$chIdx",
                    title = "Volume ${volIdx + 1} Chapter ${chIdx + 1}",
                    targetChapterIndex = chapterStart + chIdx,
                )
            },
        )

    private fun buildMultiVolumeTree(volumes: Int, chaptersPerVolume: Int): List<TocNode> {
        var chapterCounter = 0
        return List(volumes) { volIdx ->
            val children = List(chaptersPerVolume) { chIdx ->
                val globalIndex = chapterCounter++
                TocNode(
                    id = "vol_${volIdx}_ch_$chIdx",
                    title = "Volume ${volIdx + 1} Chapter ${chIdx + 1}",
                    targetChapterIndex = globalIndex,
                )
            }
            TocNode(
                id = "vol_$volIdx",
                title = "Volume ${volIdx + 1}",
                targetChapterIndex = null,
                children = children,
            )
        }
    }
}
