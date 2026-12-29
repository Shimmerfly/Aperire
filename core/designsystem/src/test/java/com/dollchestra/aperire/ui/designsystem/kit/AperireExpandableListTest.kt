package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireExpandableListTest {

    @Test
    fun testConditionalSegmentedGroupItemsVisibilityContract() {
        val hiddenScope = AperireSegmentedGroupScope().apply {
            conditionalItems(visible = false) {
                item(key = "a") {}
                item(key = "b") {}
            }
        }
        val hiddenElement = hiddenScope.elements.single() as ConditionalSegmentedGroupItems
        assertFalse(hiddenElement.hasVisibleItems())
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
        val emptyShownElement = emptyShownScope.elements.single() as ConditionalSegmentedGroupItems
        assertFalse(emptyShownElement.hasVisibleItems())
    }

    @Test
    fun testConditionalItemSugarAndDynamicGroupMounting() {
        val hiddenScope = AperireSegmentedGroupScope().apply {
            conditionalItem(visible = false, key = "detail") {}
        }
        assertTrue(hiddenScope.hasMountedElements())
        val hiddenBlock = SettingsSectionBlock.Segmented(
            key = "dyn",
            outerCorner = 16.dp,
            innerCorner = 4.dp,
            containerColor = null,
            elements = hiddenScope.elements,
        )
        assertTrue(hiddenBlock.hasMountedElements())
        val hiddenElement = hiddenScope.elements.single() as ConditionalSegmentedGroupItems
        assertFalse(hiddenElement.hasVisibleItems())

        val shownScope = AperireSegmentedGroupScope().apply {
            conditionalItem(visible = true, key = "detail") {}
        }
        val shownElement = shownScope.elements.single() as ConditionalSegmentedGroupItems
        assertTrue(shownElement.hasVisibleItems())
        assertEquals("detail", shownElement.getItems().single().key)
    }

    @Test
    fun testResolveAccordionSegmentPositionsSingleExpandSplitsNeighbors() {
        assertEquals(emptyList<AccordionSegmentPosition>(), resolveAccordionSegmentPositions(0, { false }))

        // Middle item expanded splits item 0 into a standalone capsule and opens item 2 at top
        val positions = resolveAccordionSegmentPositions(
            count = 3,
            isExpanded = { it == 1 },
        )
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = true, isBottom = true),
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = true),
            ),
            positions,
        )
    }

    @Test
    fun testResolveAccordionSegmentPositionsAttachedToTopCard() {
        // When attached to a top summary card, index 0 keeps inner top corner until expanded
        val collapsed = resolveAccordionSegmentPositions(
            count = 3,
            isExpanded = { false },
            attachedToTop = true,
        )
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = false, isBottom = false),
                AccordionSegmentPosition(isTop = false, isBottom = false),
                AccordionSegmentPosition(isTop = false, isBottom = true),
            ),
            collapsed,
        )

        val firstExpanded = resolveAccordionSegmentPositions(
            count = 3,
            isExpanded = { it == 0 },
            attachedToTop = true,
        )
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = false, isBottom = true),
            ),
            firstExpanded,
        )

        val secondExpanded = resolveAccordionSegmentPositions(
            count = 3,
            isExpanded = { it == 1 },
            attachedToTop = true,
        )
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = false, isBottom = true),
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = true),
            ),
            secondExpanded,
        )
    }

    @Test
    fun testResolveAccordionSegmentPositionsMultiExpand() {
        val positions = resolveAccordionSegmentPositions(
            count = 4,
            isExpanded = { it == 0 || it == 2 },
            attachedToBottom = true,
        )
        assertEquals(
            listOf(
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = true),
                AccordionSegmentPosition(isTop = true, isBottom = false),
                AccordionSegmentPosition(isTop = true, isBottom = false),
            ),
            positions,
        )
    }

    @Test
    fun testAccordionChildShapeKeepsInnerTopAndOuterLastBottom() {
        val density = Density(1f)
        val size = Size(200f, 60f)

        val firstChild = accordionChildShape(childIndex = 0, childCount = 2)
            .createOutline(size, LayoutDirection.Ltr, density) as Outline.Rounded
        assertEquals(4f, firstChild.roundRect.topLeftCornerRadius.x, 0.01f)
        assertEquals(4f, firstChild.roundRect.bottomLeftCornerRadius.x, 0.01f)

        val lastChild = accordionChildShape(childIndex = 1, childCount = 2)
            .createOutline(size, LayoutDirection.Ltr, density) as Outline.Rounded
        assertEquals(4f, lastChild.roundRect.topLeftCornerRadius.x, 0.01f)
        assertEquals(16f, lastChild.roundRect.bottomLeftCornerRadius.x, 0.01f)
    }
}
