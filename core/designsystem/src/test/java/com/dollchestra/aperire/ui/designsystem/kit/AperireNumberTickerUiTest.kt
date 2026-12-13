package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireNumberTickerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun digitLeafMatcher(digit: String): SemanticsMatcher =
        hasText(digit) and SemanticsMatcher("isNotClearingSemantics") { !it.config.isClearingSemantics }

    @Test
    fun incrementSingleDigit_onlyChangedPlaceSlidesWhileUnchangedDigitsStayStill() {
        composeRule.setContent {
            AperireTheme {
                var count by remember { mutableIntStateOf(12) }
                Column {
                    AperireNumberTicker(
                        value = count,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Inc",
                        modifier = Modifier.clickable { count += 1 },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("12").assertIsDisplayed()

        val initialTensBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val initialOnesBounds = composeRule
            .onNode(digitLeafMatcher("2"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        // 十位未变化：仅存单个 "1" 节点且纵坐标无位移；个位 "2" 向上滑出、"3" 从下滑入。
        assertEquals(
            1,
            composeRule.onAllNodes(digitLeafMatcher("1"), useUnmergedTree = true).fetchSemanticsNodes().size,
        )
        val midTensBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val exitingOnesBounds = composeRule
            .onNode(digitLeafMatcher("2"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val enteringOnesBounds = composeRule
            .onNode(digitLeafMatcher("3"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected unchanged tens digit to remain vertically stationary",
            abs(midTensBounds.top.value - initialTensBounds.top.value) <= 0.5f,
        )
        assertTrue(
            "Expected exiting ones digit '2' to slide upward",
            exitingOnesBounds.top.value < initialOnesBounds.top.value,
        )
        assertTrue(
            "Expected entering ones digit '3' to rise from below",
            enteringOnesBounds.top.value > initialOnesBounds.top.value,
        )

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("13").assertIsDisplayed()
        composeRule.onNode(digitLeafMatcher("2"), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun carryAndBorrowAcrossDigitCount_animatesConsistentlyWithGlobalDirection() {
        composeRule.setContent {
            AperireTheme {
                var count by remember { mutableIntStateOf(9) }
                Column {
                    AperireNumberTicker(
                        value = count,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Inc",
                        modifier = Modifier.clickable { count += 1 },
                    )
                    Text(
                        text = "Dec",
                        modifier = Modifier.clickable { count -= 1 },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("9").assertIsDisplayed()
        val initialNineBounds = composeRule
            .onNode(digitLeafMatcher("9"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        // 9 -> 10：数值增大，尽管 '0' < '9'，个位仍应按全局增幅向上滚出、新位 '1' 从下滚入。
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        val exitingNineBounds = composeRule
            .onNode(digitLeafMatcher("9"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val enteringZeroBounds = composeRule
            .onNode(digitLeafMatcher("0"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val enteringOneBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(exitingNineBounds.top.value < initialNineBounds.top.value)
        assertTrue(enteringZeroBounds.top.value > initialNineBounds.top.value)
        assertTrue(enteringOneBounds.top.value > initialNineBounds.top.value)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("10").assertIsDisplayed()

        val settledOneBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val settledZeroBounds = composeRule
            .onNode(digitLeafMatcher("0"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        // 10 -> 9：数值减小，十位 '1' 与个位 '0' 同步向下滚出，新个位 '9' 从上滚入。
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Dec").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        val exitingOneBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val exitingZeroBounds = composeRule
            .onNode(digitLeafMatcher("0"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val enteringNineBounds = composeRule
            .onNode(digitLeafMatcher("9"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(exitingOneBounds.top.value > settledOneBounds.top.value)
        assertTrue(exitingZeroBounds.top.value > settledZeroBounds.top.value)
        assertTrue(enteringNineBounds.top.value < settledZeroBounds.top.value)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9").assertIsDisplayed()
        composeRule.onNode(digitLeafMatcher("1"), useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNode(digitLeafMatcher("0"), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun tickerText_updatesEmbeddedNumbersAndPreservesFullSemantics() {
        composeRule.setContent {
            AperireTheme {
                var selected by remember { mutableIntStateOf(1) }
                Column {
                    AperireTickerText(
                        text = if (selected == 1) "Selected 1 / 12" else "Selected $selected / 12",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = "Inc",
                        modifier = Modifier.clickable { selected += 1 },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Selected 1 / 12").assertIsDisplayed()

        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Selected 2 / 12").assertIsDisplayed()
    }

    @Test
    fun decimalCarryWithNumericAnchor_slidesIntegerAndFractionInSameDirection() {
        composeRule.setContent {
            AperireTheme {
                var value by remember { mutableDoubleStateOf(1.9) }
                Column {
                    AperireTickerText(
                        text = String.format(java.util.Locale.US, "%.1f sp", value),
                        numericAnchor = value,
                        motion = AperireTickerMotion.Snappy,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Inc",
                        modifier = Modifier.clickable { value = 2.0 },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("1.9 sp").assertIsDisplayed()
        val initialIntBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val initialFracBounds = composeRule
            .onNode(digitLeafMatcher("9"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(32L)

        // 1.9 -> 2.0：整数位 '1' 与小数位 '9' 均由 numericAnchor 驱动向上滚出，'2' 与 '0' 从下滑入。
        val exitingIntBounds = composeRule
            .onNode(digitLeafMatcher("1"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val exitingFracBounds = composeRule
            .onNode(digitLeafMatcher("9"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val enteringFracBounds = composeRule
            .onNode(digitLeafMatcher("0"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue(exitingIntBounds.top.value < initialIntBounds.top.value)
        assertTrue(exitingFracBounds.top.value < initialFracBounds.top.value)
        assertTrue(enteringFracBounds.top.value > initialFracBounds.top.value)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2.0 sp").assertIsDisplayed()
    }

    @Test
    fun negativeDecimalAndStructuralChange_preservesSignAndUpdatesSemantics() {
        composeRule.setContent {
            AperireTheme {
                var badge by remember { mutableStateOf("Auto") }
                var anchor by remember { mutableStateOf<Double?>(null) }
                Column {
                    AperireTickerText(
                        text = badge,
                        numericAnchor = anchor,
                        motion = AperireTickerMotion.Snappy,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text = "ToNegDecimal",
                        modifier = Modifier.clickable {
                            badge = "-0.5 sp"
                            anchor = -0.5
                        },
                    )
                    Text(
                        text = "ToDuration",
                        modifier = Modifier.clickable {
                            badge = "1h 20m"
                            anchor = 80.0
                        },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("Auto").assertIsDisplayed()

        composeRule.onNodeWithText("ToNegDecimal").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("-0.5 sp").assertIsDisplayed()
        composeRule.onNode(digitLeafMatcher("-"), useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithText("ToDuration").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1h 20m").assertIsDisplayed()
    }

    @Test
    fun differentNumberAndUnitStyles_alignsUnitToNumberBaselineInsteadOfCenter() {
        composeRule.setContent {
            AperireTheme {
                val numberStyle = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 52.sp,
                    lineHeight = 56.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Bottom,
                        trim = LineHeightStyle.Trim.None,
                    ),
                )
                val unitStyle = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
                Column {
                    AperireTickerText(
                        text = "45m",
                        numericAnchor = 45.0,
                        style = unitStyle,
                        numberStyle = numberStyle,
                        alignByBaseline = true,
                    )
                    AperireTickerText(
                        text = "45s",
                        numericAnchor = 45.0,
                        style = unitStyle,
                        numberStyle = numberStyle,
                        alignByBaseline = false,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("45m").assertIsDisplayed()
        composeRule.onNodeWithText("45s").assertIsDisplayed()

        val baselineRowBounds = composeRule.onNodeWithText("45m").getUnclippedBoundsInRoot()
        val baselineUnitBounds = composeRule
            .onNode(digitLeafMatcher("m"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val centeredRowBounds = composeRule.onNodeWithText("45s").getUnclippedBoundsInRoot()
        val centeredUnitBounds = composeRule
            .onNode(digitLeafMatcher("s"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        val baselineRelativeTop = baselineUnitBounds.top.value - baselineRowBounds.top.value
        val centeredRelativeTop = centeredUnitBounds.top.value - centeredRowBounds.top.value
        assertTrue(
            "Expected baseline unit ($baselineRelativeTop) lower than centered ($centeredRelativeTop)",
            baselineRelativeTop > centeredRelativeTop + 5f,
        )
    }
}
