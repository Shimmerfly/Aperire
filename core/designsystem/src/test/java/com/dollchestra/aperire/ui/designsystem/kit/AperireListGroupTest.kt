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

class AperireListGroupTest {

    @Test
    fun testListItemShapeAllPositions() {
        assertEquals(RoundedCornerShape(16.dp), listItemShape(index = 0, count = 1))
        assertEquals(RoundedCornerShape(16.dp), listItemShape(index = 0, count = 0))
        assertEquals(
            RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
            listItemShape(index = 0, count = 2),
        )
        assertEquals(
            RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
            listItemShape(index = 1, count = 2),
        )
        assertEquals(RoundedCornerShape(4.dp), listItemShape(index = 1, count = 3))
    }

    @Test
    fun testSectionBlockSpacingContract() {
        assertEquals(
            AperireListSpacing.BlockGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = false, isLastSection = false),
        )
        assertEquals(
            AperireListSpacing.BlockGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = false, isLastSection = true),
        )
        assertEquals(
            AperireListSpacing.SectionGap,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = true, isLastSection = false),
        )
        assertEquals(
            0.dp,
            resolveSectionBlockBottomSpacing(isLastBlockInSection = true, isLastSection = true),
        )
    }

    @Test
    fun testSectionHeaderSpacingContract() {
        assertEquals(
            AperireListSpacing.HeaderBottomGap,
            resolveSectionHeaderBottomSpacing(hasBlocks = true, isLastSection = false),
        )
        assertEquals(
            AperireListSpacing.SectionGap,
            resolveSectionHeaderBottomSpacing(hasBlocks = false, isLastSection = false),
        )
        assertEquals(
            0.dp,
            resolveSectionHeaderBottomSpacing(hasBlocks = false, isLastSection = true),
        )
    }

    @Test
    fun testStandaloneBlockSliderPeekDefaultsAndOptOut() {
        val scope = ListSectionScope().apply {
            block(key = "preview") {}
            block(key = "sliders", fadeDuringSliderPeek = false) {}
        }

        val standaloneBlocks = scope.blocks.filterIsInstance<ListSectionBlock.Standalone>()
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
            progressProvider = { progress.floatValue },
        )
        val cache = LuminousRippleOutlineCache()
        var rebuildCount = 0

        val outline1 = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ } as Outline.Rounded
        assertEquals(16f, outline1.roundRect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(1, rebuildCount)

        val outline1Cached = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ }
        assertSame(outline1, outline1Cached)
        assertEquals(1, rebuildCount)

        restBottomDp.value = 4.dp
        val expandedOutline = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ } as Outline.Rounded
        assertNotSame(outline1, expandedOutline)
        assertEquals(4f, expandedOutline.roundRect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(2, rebuildCount)

        pressedBottomDp.value = 12.dp
        progress.floatValue = 0.5f
        val midOutline = cache.resolve(morphShape, size, LayoutDirection.Ltr, density) { rebuildCount++ } as Outline.Rounded
        assertEquals(8f, midOutline.roundRect.bottomLeftCornerRadius.x, 0.01f)
        assertEquals(3, rebuildCount)
    }

    @Test
    fun testExpandableBlockSpacingAvoidsCollapseGapJump() {
        assertEquals(
            0.dp,
            resolveSectionBlockBottomSpacing(
                isLastBlockInSection = false,
                isLastSection = false,
                hasFollowingNonExpandable = false,
            ),
        )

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
            ),
        )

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
            ),
        )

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
            ),
        )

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
            ),
        )
    }

    @Test
    fun testAnimatedItemsDefaultTransitionAndMountingContract() {
        val scope = AperireListGroupScope().apply {
            animatedItems(targetState = false, blockKey = "anim") { show ->
                if (show) {
                    item(key = "a") {}
                }
            }
        }
        assertTrue(scope.hasMountedElements())
        val element = scope.elements.single() as AnimatedListGroupItems<*>
        assertEquals(AperireSwitchTransition.SharedAxis(), element.transition)
        assertEquals("anim", element.blockKey)
        assertFalse(element.hasVisibleItems())
    }
}
