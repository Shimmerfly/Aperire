package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireSegmentedListTest {

    @Test
    fun testSegmentedShapeSingleItem() {
        val shape = segmentedShape(index = 0, count = 1, outerCorner = 16.dp, innerCorner = 4.dp)
        assertEquals(RoundedCornerShape(16.dp), shape)
    }

    @Test
    fun testSegmentedShapeEmptyOrNegative() {
        val shape = segmentedShape(index = 0, count = 0, outerCorner = 16.dp, innerCorner = 4.dp)
        assertEquals(RoundedCornerShape(16.dp), shape)
    }

    @Test
    fun testSegmentedShapeTwoItems() {
        val top = segmentedShape(index = 0, count = 2, outerCorner = 16.dp, innerCorner = 4.dp)
        val expectedTop = RoundedCornerShape(
            topStart = 16.dp,
            topEnd = 16.dp,
            bottomStart = 4.dp,
            bottomEnd = 4.dp
        )
        assertEquals(expectedTop, top)

        val bottom = segmentedShape(index = 1, count = 2, outerCorner = 16.dp, innerCorner = 4.dp)
        val expectedBottom = RoundedCornerShape(
            topStart = 4.dp,
            topEnd = 4.dp,
            bottomStart = 16.dp,
            bottomEnd = 16.dp
        )
        assertEquals(expectedBottom, bottom)
    }

    @Test
    fun testSegmentedShapeThreeItemsMiddle() {
        val middle = segmentedShape(index = 1, count = 3, outerCorner = 16.dp, innerCorner = 4.dp)
        val expectedMiddle = RoundedCornerShape(4.dp)
        assertEquals(expectedMiddle, middle)
    }

    @Test
    fun testSectionBlockSpacingContract() {
        // Standalone block or segmentedGroup followed by another block in the same section
        assertEquals(
            AperireListSpacing.BlockGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = false, isLastSection = false)
        )
        assertEquals(
            AperireListSpacing.BlockGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = false, isLastSection = true)
        )
        // Last block in a non-final section separates from next section
        assertEquals(
            AperireListSpacing.SectionGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = true, isLastSection = false)
        )
        // Final block in final section adds no dead trailing padding
        assertEquals(
            0.dp,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = true, isLastSection = true)
        )
    }

    @Test
    fun testSectionHeaderSpacingContract() {
        assertEquals(
            AperireListSpacing.HeaderBottomGap,
            resolveSectionHeaderBottomSpacing(hasBlocks = true, isLastSection = false)
        )
        assertEquals(
            AperireListSpacing.SectionGap,
            resolveSectionHeaderBottomSpacing(hasBlocks = false, isLastSection = false)
        )
        assertEquals(
            0.dp,
            resolveSectionHeaderBottomSpacing(hasBlocks = false, isLastSection = true)
        )
    }

    @Test
    fun testStandaloneBlockSliderPeekDefaultsAndOptOut() {
        val scope = SettingsSectionScope().apply {
            block(key = "preview") {}
            block(key = "sliders", fadeDuringSliderPeek = false) {}
        }

        val standaloneBlocks = scope.blocks.filterIsInstance<SettingsSectionBlock.Standalone>()
        assertEquals(2, standaloneBlocks.size)
        assertTrue(standaloneBlocks[0].fadeDuringSliderPeek)
        assertFalse(standaloneBlocks[1].fadeDuringSliderPeek)
    }

    @Test
    fun testResolvePressedCornerDpsMatchesAllPositions() {
        assertEquals(20.dp to 20.dp, resolvePressedCornerDps(isTop = true, isBottom = true))
        assertEquals(18.dp to 12.dp, resolvePressedCornerDps(isTop = true, isBottom = false))
        assertEquals(12.dp to 18.dp, resolvePressedCornerDps(isTop = false, isBottom = true))
        assertEquals(12.dp to 12.dp, resolvePressedCornerDps(isTop = false, isBottom = false))
    }

    @Test
    fun testMorphingCornerShapeTracksDynamicCornerSizeAcrossCacheReads() {
        val density = Density(density = 1f)
        val size = Size(width = 300f, height = 80f)
        val restBottomDp = mutableStateOf(16.dp)
        val pressedBottomDp = mutableStateOf(20.dp)
        val progress = mutableFloatStateOf(0f)

        val dynamicRestShape = RoundedCornerShape(
            topStart = CornerSize(16.dp),
            topEnd = CornerSize(16.dp),
            bottomStart = object : CornerSize {
                override fun toPx(shapeSize: Size, density: Density): Float = with(density) { restBottomDp.value.toPx() }
            },
            bottomEnd = object : CornerSize {
                override fun toPx(shapeSize: Size, density: Density): Float = with(density) { restBottomDp.value.toPx() }
            },
        )
        val dynamicPressedShape = RoundedCornerShape(
            topStart = CornerSize(18.dp),
            topEnd = CornerSize(18.dp),
            bottomStart = object : CornerSize {
                override fun toPx(shapeSize: Size, density: Density): Float = with(density) { pressedBottomDp.value.toPx() }
            },
            bottomEnd = object : CornerSize {
                override fun toPx(shapeSize: Size, density: Density): Float = with(density) { pressedBottomDp.value.toPx() }
            },
        )
        val morphShape = MorphingCornerShape(
            start = dynamicRestShape,
            end = dynamicPressedShape,
            progress = progress,
        )
        val cache = LuminousRippleOutlineCache()
        var rebuildCount = 0

        val outline1 = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ } as Outline.Rounded
        assertEquals(16f, outline1.roundRect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(1, rebuildCount)

        // Stable frame hits cache without reallocating Outline or rebuilding Path
        val outline1Cached = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ }
        assertSame(outline1, outline1Cached)
        assertEquals(1, rebuildCount)

        // Expand animation mutates dynamic CornerSize on the SAME shape instance while progress == 0f
        restBottomDp.value = 4.dp
        val expandedOutline = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ } as Outline.Rounded
        assertNotSame(outline1, expandedOutline)
        assertEquals(4f, expandedOutline.roundRect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(2, rebuildCount)

        // Mid-press interpolates between dynamic rest (4dp) and dynamic pressed (12dp)
        pressedBottomDp.value = 12.dp
        progress.floatValue = 0.5f
        val midOutline = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ } as Outline.Rounded
        assertEquals(8f, midOutline.roundRect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(3, rebuildCount)
    }

    @Test
    fun testExpandableSegmentedGroupItemsVisibilityContract() {
        val collapsedScope = AperireSegmentedGroupScope().apply {
            expandableItems(expanded = false) {
                item(key = "a") {}
                item(key = "b") {}
            }
        }
        val collapsedElement = collapsedScope.elements.single() as ExpandableSegmentedGroupItems
        assertFalse(collapsedElement.hasVisibleItems())
        assertEquals(2, collapsedElement.getItems().size)

        val expandedScope = AperireSegmentedGroupScope().apply {
            expandableItems(expanded = true) {
                item(key = "a") {}
                item(key = "hidden", visible = false) {}
            }
        }
        val expandedElement = expandedScope.elements.single() as ExpandableSegmentedGroupItems
        assertTrue(expandedElement.hasVisibleItems())
        assertEquals(1, expandedElement.getItems().size)

        val emptyExpandedScope = AperireSegmentedGroupScope().apply {
            expandableItems(expanded = true) {
                item(key = "hidden", visible = false) {}
            }
        }
        val emptyExpandedElement = emptyExpandedScope.elements.single() as ExpandableSegmentedGroupItems
        assertFalse(emptyExpandedElement.hasVisibleItems())
    }

    @Test
    fun testExpandableItemSugarAndDynamicGroupMounting() {
        val collapsedScope = AperireSegmentedGroupScope().apply {
            expandableItem(visible = false, key = "detail") {}
        }
        assertTrue(collapsedScope.hasMountedElements())
        val collapsedBlock = SettingsSectionBlock.Segmented(
            key = "dyn",
            outerCorner = 16.dp,
            innerCorner = 4.dp,
            containerColor = null,
            elements = collapsedScope.elements,
        )
        assertTrue(collapsedBlock.hasMountedElements())
        val collapsedElement = collapsedScope.elements.single() as ExpandableSegmentedGroupItems
        assertFalse(collapsedElement.hasVisibleItems())

        val expandedScope = AperireSegmentedGroupScope().apply {
            expandableItem(visible = true, key = "detail") {}
        }
        val expandedElement = expandedScope.elements.single() as ExpandableSegmentedGroupItems
        assertTrue(expandedElement.hasVisibleItems())
        assertEquals("detail", expandedElement.getItems().single().key)
    }

    @Test
    fun testExpandableBlockSpacingAvoidsCollapseGapJump() {
        // Non-expandable block followed only by trailing expandable blocks yields 0.dp outer bottom
        assertEquals(
            0.dp,
            resolveSectionBlockBottomSpacing(
                isLastBlockInSection = false,
                isLastSection = false,
                hasFollowingNonExpandable = false,
            )
        )

        // Trailing expandable block after a prior block owns inner top BlockGap and outer SectionGap
        assertEquals(
            ExpandableBlockSpacing(
                innerTop = AperireListSpacing.BlockGap,
                innerBottom = 0.dp,
                outerBottom = AperireListSpacing.SectionGap,
            ),
            resolveExpandableBlockSpacing(
                hasPriorBlock = true,
                isLastBlockInSection = true,
                isLastSection = false,
                hasFollowingNonExpandable = false,
            )
        )

        // Trailing expandable block in the final section adds no trailing SectionGap
        assertEquals(
            ExpandableBlockSpacing(
                innerTop = AperireListSpacing.BlockGap,
                innerBottom = 0.dp,
                outerBottom = 0.dp,
            ),
            resolveExpandableBlockSpacing(
                hasPriorBlock = true,
                isLastBlockInSection = true,
                isLastSection = true,
                hasFollowingNonExpandable = false,
            )
        )

        // Expandable block followed by a static block owns inner bottom BlockGap and 0.dp outer bottom
        assertEquals(
            ExpandableBlockSpacing(
                innerTop = 0.dp,
                innerBottom = AperireListSpacing.BlockGap,
                outerBottom = 0.dp,
            ),
            resolveExpandableBlockSpacing(
                hasPriorBlock = true,
                isLastBlockInSection = false,
                isLastSection = false,
                hasFollowingNonExpandable = true,
            )
        )

        // First expandable block in a trailing tail has no inner top padding
        assertEquals(
            ExpandableBlockSpacing(
                innerTop = 0.dp,
                innerBottom = 0.dp,
                outerBottom = AperireListSpacing.SectionGap,
            ),
            resolveExpandableBlockSpacing(
                hasPriorBlock = false,
                isLastBlockInSection = true,
                isLastSection = false,
                hasFollowingNonExpandable = false,
            )
        )
    }

    @Test
    fun testAnimatedItemsDefaultTransitionAndMountingContract() {
        val scope = AperireSegmentedGroupScope().apply {
            animatedItems(targetState = false) { show ->
                if (show) {
                    item(key = "a") {}
                }
            }
        }
        assertTrue(scope.hasMountedElements())
        val element = scope.elements.single() as AnimatedSegmentedGroupItems<*>
        assertEquals(AperireSwitchTransition.SharedAxis(), element.transition)
        assertFalse(element.hasVisibleItems())
    }
}
