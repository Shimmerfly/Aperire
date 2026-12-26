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
