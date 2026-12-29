package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireExpandableListTest {

    @Test
    fun testConditionalSegmentedGroupItemsVisibilityAndMountingContract() {
        val hiddenScope = AperireSegmentedGroupScope().apply {
            conditionalItems(visible = false) {
                item(key = "a") {}
                item(key = "b") {}
            }
        }
        val hiddenElement = hiddenScope.elements.single() as ConditionalSegmentedGroupItems
        assertFalse(hiddenElement.hasVisibleItems())
        assertTrue(hiddenElement.staysMountedWhenEmpty())
        assertTrue(hiddenScope.hasMountedElements())
        assertEquals(2, hiddenElement.getItems().size)

        val shownScope = AperireSegmentedGroupScope().apply {
            conditionalItems(visible = true) {
                item(key = "a") {}
                item(key = "hidden", visible = false) {}
            }
        }
        val shownElement = shownScope.elements.single() as ConditionalSegmentedGroupItems
        assertTrue(shownElement.hasVisibleItems())
        assertEquals(1, shownElement.getItems().size)

        val emptyShownScope = AperireSegmentedGroupScope().apply {
            conditionalItems(visible = true) {
                item(key = "hidden", visible = false) {}
            }
        }
        assertFalse(emptyShownScope.elements.single().hasVisibleItems())

        val hiddenSugarBlock = SettingsSectionBlock.Segmented(
            key = "dyn",
            outerCorner = 16.dp,
            innerCorner = 4.dp,
            containerColor = null,
            elements = AperireSegmentedGroupScope().apply {
                conditionalItem(visible = false, key = "detail") {}
            }.elements,
        )
        assertTrue(hiddenSugarBlock.hasMountedElements())
    }

    @Test
    fun testResolveSegmentedGroupTopologyAccordionSplitAndNeighborSeal() {
        val collapsedScope = AperireSegmentedGroupScope().apply {
            accordionItem(key = "theme", expanded = false, header = {}) {
                item(key = "lightBg") {}
            }
            item(key = "mode") {}
            item(key = "warmth") {}
        }
        assertEquals(
            listOf(
                SegmentedElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                SegmentedElementTopology(isTop = false, isBottom = false, topGap = true, bottomGap = false),
                SegmentedElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveSegmentedGroupTopology(collapsedScope.elements),
        )

        val expandedScope = AperireSegmentedGroupScope().apply {
            accordionItem(key = "theme", expanded = true, header = {}) {
                item(key = "lightBg") {}
            }
            item(key = "mode") {}
            item(key = "warmth") {}
        }
        assertEquals(
            listOf(
                SegmentedElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                SegmentedElementTopology(isTop = true, isBottom = false, topGap = true, bottomGap = false),
                SegmentedElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveSegmentedGroupTopology(expandedScope.elements),
        )

        // Expanded accordion with zero visible children does not split adjacent rows
        val emptyAccordionScope = AperireSegmentedGroupScope().apply {
            item(key = "summary") {}
            accordionItem(key = "empty", expanded = true, header = {}) {
                item(key = "hidden", visible = false) {}
            }
            item(key = "tail") {}
        }
        assertFalse(emptyAccordionScope.elements[1].isSplitIsland())
        assertEquals(
            listOf(
                SegmentedElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                SegmentedElementTopology(isTop = false, isBottom = false, topGap = true, bottomGap = false),
                SegmentedElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveSegmentedGroupTopology(emptyAccordionScope.elements),
        )

        // Summary card above an expanded accordion seals its bottom corner automatically
        val summaryAboveExpanded = AperireSegmentedGroupScope().apply {
            item(key = "summary") {}
            accordionItem(key = "slice0", expanded = true, header = {}) {
                item(key = "book1") {}
            }
            accordionItem(key = "slice1", expanded = false, header = {}) {
                item(key = "book2") {}
            }
        }
        assertEquals(
            listOf(
                SegmentedElementTopology(isTop = true, isBottom = true, topGap = false, bottomGap = false),
                SegmentedElementTopology(isTop = true, isBottom = false, topGap = true, bottomGap = false),
                SegmentedElementTopology(isTop = true, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveSegmentedGroupTopology(summaryAboveExpanded.elements),
        )
    }

    @Test
    fun testResolveSegmentedGroupTopologyGapOwnershipPreventsCollapseJump() {
        // Leading conditional owns bottomGap so the following stable item keeps topGap = false across toggles
        val leadingShown = AperireSegmentedGroupScope().apply {
            conditionalItem(key = "first", visible = true) {}
            item(key = "stable") {}
        }
        val leadingHidden = AperireSegmentedGroupScope().apply {
            conditionalItem(key = "first", visible = false) {}
            item(key = "stable") {}
        }
        val shownTopo = resolveSegmentedGroupTopology(leadingShown.elements)
        val hiddenTopo = resolveSegmentedGroupTopology(leadingHidden.elements)
        assertEquals(
            SegmentedElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = true),
            shownTopo[0],
        )
        assertEquals(
            SegmentedElementTopology(isTop = false, isBottom = true, topGap = false, bottomGap = false),
            shownTopo[1],
        )
        assertEquals(false, hiddenTopo[1].topGap)
        assertTrue(hiddenTopo[1].isTop)

        // Middle conditional owns topGap; trailing stable item keeps topGap = true across toggles
        val middleShown = AperireSegmentedGroupScope().apply {
            item(key = "a") {}
            conditionalItem(key = "b", visible = true) {}
            item(key = "c") {}
        }
        val middleHidden = AperireSegmentedGroupScope().apply {
            item(key = "a") {}
            conditionalItem(key = "b", visible = false) {}
            item(key = "c") {}
        }
        assertEquals(
            SegmentedElementTopology(isTop = false, isBottom = false, topGap = true, bottomGap = false),
            resolveSegmentedGroupTopology(middleShown.elements)[1],
        )
        assertTrue(resolveSegmentedGroupTopology(middleShown.elements)[2].topGap)
        assertTrue(resolveSegmentedGroupTopology(middleHidden.elements)[2].topGap)

        // Dynamic-only group assigns topGap to subsequent visible conditionals
        val dynamicOnly = AperireSegmentedGroupScope().apply {
            conditionalItem(key = "a", visible = true) {}
            conditionalItem(key = "b", visible = true) {}
        }
        assertEquals(
            listOf(
                SegmentedElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                SegmentedElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveSegmentedGroupTopology(dynamicOnly.elements),
        )
    }

    @Test
    fun testResolveAccordionSegmentPositionsVirtualizedLazyList() {
        assertEquals(emptyList<AccordionSegmentPosition>(), resolveAccordionSegmentPositions(0) { false })

        val middleExpanded = resolveAccordionSegmentPositions(count = 3) { it == 1 }
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = true, isBottom = true),
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = true),
            ),
            middleExpanded,
        )

        val multiExpanded = resolveAccordionSegmentPositions(count = 4) { it == 0 || it == 2 }
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = true),
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = true),
            ),
            multiExpanded,
        )
    }
}
