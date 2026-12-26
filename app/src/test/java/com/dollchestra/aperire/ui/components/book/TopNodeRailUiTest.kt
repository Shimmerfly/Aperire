package com.dollchestra.aperire.ui.components.book

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class TopNodeRailUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun openingToc_atSecondVolumeAfterShortIntro_keepsActiveButtonFullyInsideRail() {
        val tocTree = buildVariedLengthTocTree()
        val navState = setTocContent(tocTree = tocTree, currentChapterIndex = 1)

        assertTrue("Expected rail to overflow horizontally", navState.topRailScrollState.maxValue > 0)
        val railBounds = composeRule.onNodeWithTag(RAIL_TAG).getBoundsInRoot()
        val activeNode = railButton("Volume 1: Starfall Over the Northern Citadel")
        activeNode.assertIsOn()
        val buttonBounds = activeNode.getBoundsInRoot()

        assertTrue(
            "Active button left (${buttonBounds.left}) clipped by rail left (${railBounds.left})",
            buttonBounds.left >= railBounds.left,
        )
        assertTrue(
            "Active button right (${buttonBounds.right}) clipped by rail right (${railBounds.right})",
            buttonBounds.right <= railBounds.right,
        )
    }

    @Test
    fun openingToc_atMiddleVolume_centersActiveButtonWithoutClipping() {
        val tocTree = buildVariedLengthTocTree()
        val navState = setTocContent(tocTree = tocTree, currentChapterIndex = 8)

        assertTrue("Expected rail to overflow horizontally", navState.topRailScrollState.maxValue > 0)
        val railBounds = composeRule.onNodeWithTag(RAIL_TAG).getBoundsInRoot()
        val activeNode = railButton("Volume 4: Endless Corridor")
        activeNode.assertIsOn()
        val buttonBounds = activeNode.getBoundsInRoot()

        assertTrue(buttonBounds.left >= railBounds.left)
        assertTrue(buttonBounds.right <= railBounds.right)

        val railCenter = (railBounds.left.value + railBounds.right.value) / 2f
        val buttonCenter = (buttonBounds.left.value + buttonBounds.right.value) / 2f
        assertTrue(
            "Expected middle volume centered near $railCenter dp, but was $buttonCenter dp",
            abs(buttonCenter - railCenter) <= 4f,
        )
    }

    @Test
    fun openingToc_atPenultimateVolumeBeforeShortEpilogue_keepsActiveButtonFullyVisible() {
        val tocTree = buildVariedLengthTocTree()
        val navState = setTocContent(tocTree = tocTree, currentChapterIndex = 14)

        assertTrue("Expected rail to overflow horizontally", navState.topRailScrollState.maxValue > 0)
        val railBounds = composeRule.onNodeWithTag(RAIL_TAG).getBoundsInRoot()
        val activeNode = railButton("Volume 7: Long Night Before Dawn")
        activeNode.assertIsOn()
        val buttonBounds = activeNode.getBoundsInRoot()

        assertTrue(buttonBounds.left >= railBounds.left)
        assertTrue(buttonBounds.right <= railBounds.right)
    }

    @Test
    fun clickingOtherVolume_jumpsListWithoutChangingSelection_andLocateRecentersReadingVolume() {
        val tocTree = buildVariedLengthTocTree()
        val navState = setTocContent(tocTree = tocTree, currentChapterIndex = 0)

        assertTrue("Expected rail to overflow horizontally", navState.topRailScrollState.maxValue > 0)
        val targetTitle = "Volume 5: Ashes and Crown"
        railButton(targetTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        val railBounds = composeRule.onNodeWithTag(RAIL_TAG).getBoundsInRoot()
        val clickedNode = railButton(targetTitle)
        val introNode = railButton("Prologue")
        introNode.assertIsOn()
        clickedNode.assertIsOff()
        val clickedBounds = clickedNode.getBoundsInRoot()
        assertTrue(clickedBounds.left >= railBounds.left)
        assertTrue(clickedBounds.right <= railBounds.right)
        assertTrue(
            "Expected TOC list scrolled down toward target volume",
            navState.listState.firstVisibleItemIndex > 0,
        )

        composeRule.runOnIdle {
            navState.locateCurrentChapter()
        }
        composeRule.waitForIdle()

        introNode.assertIsOn()
        val introBounds = introNode.getBoundsInRoot()
        assertTrue(introBounds.left >= railBounds.left)
        assertTrue(introBounds.right <= railBounds.right)
    }

    @Test
    fun ultraLongVolumeTitle_isConstrainedWithinRailWidthAndNotClipped() {
        val longTitle = "Volume 1: An Extraordinarily Long Volume Title Intended To Verify Max Width Ellipsis Protection"
        val tocTree = listOf(
            TocNode(
                id = "v0",
                title = "Intro",
                targetChapterIndex = null,
                children = listOf(TocNode(id = "c0", title = "Prologue", targetChapterIndex = 0)),
            ),
            TocNode(
                id = "v1",
                title = longTitle,
                targetChapterIndex = null,
                children = listOf(TocNode(id = "c1", title = "Chapter 1", targetChapterIndex = 1)),
            ),
            TocNode(
                id = "v2",
                title = "End",
                targetChapterIndex = null,
                children = listOf(TocNode(id = "c2", title = "Epilogue", targetChapterIndex = 2)),
            ),
        )

        setTocContent(tocTree = tocTree, currentChapterIndex = 1)

        val railBounds = composeRule.onNodeWithTag(RAIL_TAG).getBoundsInRoot()
        val activeNode = railButton(longTitle)
        activeNode.assertIsOn()
        val buttonBounds = activeNode.getBoundsInRoot()
        val buttonWidth = buttonBounds.right - buttonBounds.left

        assertTrue("Expected buttonWidth ($buttonWidth) <= 201.dp", buttonWidth <= 201.dp)
        assertTrue(buttonBounds.left >= railBounds.left)
        assertTrue(buttonBounds.right <= railBounds.right)
    }

    private fun railButton(title: String): SemanticsNodeInteraction =
        composeRule.onNode(hasText(title) and hasAnyAncestor(hasTestTag(RAIL_TAG)))

    private fun setTocContent(
        tocTree: List<TocNode>,
        currentChapterIndex: Int,
    ): TocNavigationState {
        lateinit var capturedState: TocNavigationState
        composeRule.setContent {
            AperireTheme {
                val flatItems = remember(tocTree) { flattenAllNodes(tocTree) }
                val navState = rememberTocNavigationState(
                    flatItems = flatItems,
                    topNodes = tocTree,
                    currentChapterIndex = currentChapterIndex,
                )
                capturedState = navState
                Box(modifier = Modifier.width(328.dp)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        TopNodeRail(
                            navigationState = navState,
                            modifier = Modifier.testTag(RAIL_TAG),
                        )
                        TocPane(
                            flatItems = flatItems,
                            currentChapterIndex = currentChapterIndex,
                            onSelectChapter = { _, _ -> },
                            navigationState = navState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        return capturedState
    }

    private fun buildVariedLengthTocTree(): List<TocNode> {
        val titles = listOf(
            "Prologue",
            "Volume 1: Starfall Over the Northern Citadel",
            "Volume 2: Frost",
            "Volume 3: Ancient Ruins and Lost Chronicles",
            "Volume 4: Endless Corridor",
            "Volume 5: Ashes and Crown",
            "Volume 6: Sea of Skies",
            "Volume 7: Long Night Before Dawn",
            "End",
        )
        var chapterCursor = 0
        return titles.mapIndexed { volIdx, title ->
            val chaptersCount = if (volIdx == 0 || volIdx == titles.lastIndex) 1 else 2
            val children = List(chaptersCount) { offset ->
                val chIndex = chapterCursor++
                TocNode(
                    id = "ch_${volIdx}_$offset",
                    title = "Chapter ${chIndex + 1}",
                    targetChapterIndex = chIndex,
                )
            }
            TocNode(
                id = "vol_$volIdx",
                title = title,
                targetChapterIndex = null,
                children = children,
            )
        }
    }

    companion object {
        private const val RAIL_TAG = "top_node_rail"
    }
}
