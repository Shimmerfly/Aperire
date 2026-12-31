package com.dollchestra.aperire.ui.designsystem.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireExpandableListTest {

    @Test
    fun testConditionalListGroupItemsVisibilityAndMountingContract() {
        val hiddenScope = AperireListGroupScope().apply {
            conditionalItems(visible = false, key = "hidden_group") {
                item(key = "a") {}
                item(key = "b") {}
            }
        }
        val hiddenElement = hiddenScope.elements.single() as ConditionalListGroupItems
        assertFalse(hiddenElement.hasVisibleItems())
        assertTrue(hiddenElement.staysMountedWhenEmpty())
        assertTrue(hiddenScope.hasMountedElements())
        assertEquals("hidden_group", hiddenElement.key)
        assertEquals(2, hiddenElement.getItems().size)

        val shownScope = AperireListGroupScope().apply {
            conditionalItems(visible = true) {
                item(key = "a") {}
                item(key = "hidden", visible = false) {}
            }
        }
        val shownElement = shownScope.elements.single() as ConditionalListGroupItems
        assertTrue(shownElement.hasVisibleItems())
        assertEquals(1, shownElement.getItems().size)

        val emptyShownScope = AperireListGroupScope().apply {
            conditionalItems(visible = true) {
                item(key = "hidden", visible = false) {}
            }
        }
        assertFalse(emptyShownScope.elements.single().hasVisibleItems())

        val hiddenSugarBlock = ListSectionBlock.Group(
            key = "dyn",
            containerColor = null,
            elements = AperireListGroupScope().apply {
                conditionalItem(visible = false, key = "detail") {}
            }.elements,
        )
        assertTrue(hiddenSugarBlock.hasMountedElements())
    }

    @Test
    fun testResolveListGroupTopologyAccordionSplitAndNeighborSeal() {
        val collapsedScope = AperireListGroupScope().apply {
            accordionItem(key = "theme", expanded = false, header = {}) {
                item(key = "lightBg") {}
            }
            item(key = "mode") {}
            item(key = "warmth") {}
        }
        assertEquals(
            listOf(
                ListElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                ListElementTopology(isTop = false, isBottom = false, topGap = true, bottomGap = false),
                ListElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveListGroupTopology(collapsedScope.elements),
        )

        val expandedScope = AperireListGroupScope().apply {
            accordionItem(key = "theme", expanded = true, header = {}) {
                item(key = "lightBg") {}
            }
            item(key = "mode") {}
            item(key = "warmth") {}
        }
        assertEquals(
            listOf(
                ListElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                ListElementTopology(isTop = true, isBottom = false, topGap = true, bottomGap = false),
                ListElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveListGroupTopology(expandedScope.elements),
        )

        val emptyAccordionScope = AperireListGroupScope().apply {
            item(key = "summary") {}
            accordionItem(key = "empty", expanded = true, header = {}) {
                item(key = "hidden", visible = false) {}
            }
            item(key = "tail") {}
        }
        assertFalse(emptyAccordionScope.elements[1].isSplitIsland())
        assertEquals(
            listOf(
                ListElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                ListElementTopology(isTop = false, isBottom = false, topGap = true, bottomGap = false),
                ListElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveListGroupTopology(emptyAccordionScope.elements),
        )

        val summaryAboveExpanded = AperireListGroupScope().apply {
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
                ListElementTopology(isTop = true, isBottom = true, topGap = false, bottomGap = false),
                ListElementTopology(isTop = true, isBottom = false, topGap = true, bottomGap = false),
                ListElementTopology(isTop = true, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveListGroupTopology(summaryAboveExpanded.elements),
        )
    }

    @Test
    fun testResolveListGroupTopologyGapOwnershipPreventsCollapseJump() {
        val leadingShown = AperireListGroupScope().apply {
            conditionalItem(key = "first", visible = true) {}
            item(key = "stable") {}
        }
        val leadingHidden = AperireListGroupScope().apply {
            conditionalItem(key = "first", visible = false) {}
            item(key = "stable") {}
        }
        val shownTopo = resolveListGroupTopology(leadingShown.elements)
        val hiddenTopo = resolveListGroupTopology(leadingHidden.elements)
        assertEquals(
            ListElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = true),
            shownTopo[0],
        )
        assertEquals(
            ListElementTopology(isTop = false, isBottom = true, topGap = false, bottomGap = false),
            shownTopo[1],
        )
        assertEquals(false, hiddenTopo[1].topGap)
        assertTrue(hiddenTopo[1].isTop)

        val middleShown = AperireListGroupScope().apply {
            item(key = "a") {}
            conditionalItem(key = "b", visible = true) {}
            item(key = "c") {}
        }
        val middleHidden = AperireListGroupScope().apply {
            item(key = "a") {}
            conditionalItem(key = "b", visible = false) {}
            item(key = "c") {}
        }
        assertEquals(
            ListElementTopology(isTop = false, isBottom = false, topGap = true, bottomGap = false),
            resolveListGroupTopology(middleShown.elements)[1],
        )
        assertTrue(resolveListGroupTopology(middleShown.elements)[2].topGap)
        assertTrue(resolveListGroupTopology(middleHidden.elements)[2].topGap)

        val dynamicOnly = AperireListGroupScope().apply {
            conditionalItem(key = "a", visible = true) {}
            conditionalItem(key = "b", visible = true) {}
        }
        assertEquals(
            listOf(
                ListElementTopology(isTop = true, isBottom = false, topGap = false, bottomGap = false),
                ListElementTopology(isTop = false, isBottom = true, topGap = true, bottomGap = false),
            ),
            resolveListGroupTopology(dynamicOnly.elements),
        )
    }

    @Test
    fun testResolveAccordionListPositionsVirtualizedLazyList() {
        assertEquals(emptyList<AccordionListPosition>(), resolveAccordionListPositions(0) { false })

        val middleExpanded = resolveAccordionListPositions(count = 3) { it == 1 }
        assertEquals(
            listOf(
                AccordionListPosition(isTop = true, isBottom = true),
                AccordionListPosition(isTop = true, isBottom = false),
                AccordionListPosition(isTop = true, isBottom = true),
            ),
            middleExpanded,
        )

        val multiExpanded = resolveAccordionListPositions(count = 4) { it == 0 || it == 2 }
        assertEquals(
            listOf(
                AccordionListPosition(isTop = true, isBottom = false),
                AccordionListPosition(isTop = true, isBottom = true),
                AccordionListPosition(isTop = true, isBottom = false),
                AccordionListPosition(isTop = true, isBottom = true),
            ),
            multiExpanded,
        )
    }
}
