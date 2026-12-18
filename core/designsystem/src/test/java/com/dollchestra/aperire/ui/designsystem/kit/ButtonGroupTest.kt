package com.dollchestra.aperire.ui.designsystem.kit

import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonGroupTest {

    private enum class SampleMode { First, Second, Third }

    @Test
    fun testButtonGroupVariantEntries() {
        val variants = ButtonGroupVariant.entries
        assertEquals(3, variants.size)
        assertTrue(variants.contains(ButtonGroupVariant.Connected))
        assertTrue(variants.contains(ButtonGroupVariant.Standard))
        assertTrue(variants.contains(ButtonGroupVariant.Scrollable))
    }

    @Test
    fun testResolveSlideDirectionFollowsOrderedItems() {
        val ordered = listOf("C", "A", "B")
        assertEquals(1, MotionTokens.resolveSlideDirection(ordered, initial = "C", target = "A"))
        assertEquals(1, MotionTokens.resolveSlideDirection(ordered, initial = "A", target = "B"))
        assertEquals(-1, MotionTokens.resolveSlideDirection(ordered, initial = "B", target = "C"))
        assertEquals(1, MotionTokens.resolveSlideDirection(ordered, initial = "A", target = "A"))
    }

    @Test
    fun testResolveSlideDirectionFallsBackToEnumOrdinalWhenUnordered() {
        assertEquals(
            1,
            MotionTokens.resolveSlideDirection(emptyList(), initial = SampleMode.First, target = SampleMode.Third),
        )
        assertEquals(
            -1,
            MotionTokens.resolveSlideDirection(emptyList(), initial = SampleMode.Third, target = SampleMode.Second),
        )
    }

    @Test
    fun testFlexibleHorizontalPaddingAbsorbsCompressionBeforeText() {
        // 静止态（无界宽度）：上报文本宽 + 理想双侧留白
        val unboundedMax = resolveFlexibleContentMaxWidth(
            availableMaxWidth = Int.MAX_VALUE,
            hasBoundedWidth = false,
            minPaddingPx = 6,
        )
        val (restWidth, restStart) = resolveFlexibleHorizontalLayout(
            availableMinWidth = 0,
            availableMaxWidth = Int.MAX_VALUE,
            hasBoundedWidth = false,
            contentWidth = 60,
            idealStartPx = 16,
            idealEndPx = 20,
        )
        assertEquals(Int.MAX_VALUE, unboundedMax)
        assertEquals(96, restWidth)
        assertEquals(16, restStart)

        // 挤压态：总宽从 96 压窄到 80（压缩 16px），内容可用上限 80 - 12 = 68 >= 60，文本零截断
        val squeezedContentMax = resolveFlexibleContentMaxWidth(
            availableMaxWidth = 80,
            hasBoundedWidth = true,
            minPaddingPx = 6,
        )
        assertTrue(squeezedContentMax >= 60)
        val (squeezedWidth, squeezedStart) = resolveFlexibleHorizontalLayout(
            availableMinWidth = 0,
            availableMaxWidth = 80,
            hasBoundedWidth = true,
            contentWidth = 60,
            idealStartPx = 16,
            idealEndPx = 20,
        )
        assertEquals(80, squeezedWidth)
        assertEquals(9, squeezedStart)

        // 极端窄宽态：总宽仅 50，保留双侧 6px 安全留白，将 38px 交给文本触发省略号
        val tightContentMax = resolveFlexibleContentMaxWidth(
            availableMaxWidth = 50,
            hasBoundedWidth = true,
            minPaddingPx = 6,
        )
        assertEquals(38, tightContentMax)
    }

    @Test
    fun testSwitchTransitionDefaultsAndClipOverride() {
        val sharedAxis = SwitchTransition.SharedAxis()
        assertEquals(MotionTokens.DefaultSlideRatio, sharedAxis.slideRatio, 0.0001f)
        assertTrue(sharedAxis.clip)
        assertFalse(sharedAxis.withClip(false).clip)

        val crossfade = SwitchTransition.Crossfade()
        assertTrue(crossfade.clip)
        assertFalse(crossfade.withClip(false).clip)
    }

    @Test
    fun testResolveScrollableButtonGroupTargetPxCentersAndClampsLtrAndRtl() {
        val middle = resolveScrollableButtonGroupTargetPx(
            physicalBounds = ButtonGroupItemBounds(left = 500, right = 620),
            contentWidth = 1360,
            viewportWidth = 360,
            maxScroll = 1000,
        )
        assertEquals(380, middle)

        val secondAfterShortFirst = resolveScrollableButtonGroupTargetPx(
            physicalBounds = ButtonGroupItemBounds(left = 74, right = 214),
            contentWidth = 1860,
            viewportWidth = 360,
            maxScroll = 1500,
        )
        assertEquals(0, secondAfterShortFirst)

        val penultimateBeforeShortLast = resolveScrollableButtonGroupTargetPx(
            physicalBounds = ButtonGroupItemBounds(left = 1500, right = 1660),
            contentWidth = 1740,
            viewportWidth = 360,
            maxScroll = 1380,
        )
        assertEquals(1380, penultimateBeforeShortLast)
        assertTrue(1500 - penultimateBeforeShortLast >= 0)
        assertTrue(1660 - penultimateBeforeShortLast <= 360)

        val widerThanViewport = resolveScrollableButtonGroupTargetPx(
            physicalBounds = ButtonGroupItemBounds(left = 420, right = 860),
            contentWidth = 1300,
            viewportWidth = 300,
            maxScroll = 1000,
        )
        assertEquals(420, widerThanViewport)

        val rtlMiddle = resolveScrollableButtonGroupTargetPx(
            physicalBounds = ButtonGroupItemBounds(left = 740, right = 860),
            contentWidth = 1360,
            viewportWidth = 360,
            maxScroll = 1000,
            isRtl = true,
        )
        // RTL 物理 [740, 860] -> 逻辑距右端 [500, 620]，中心 560 - 180 = 380
        assertEquals(380, rtlMiddle)
    }
}
