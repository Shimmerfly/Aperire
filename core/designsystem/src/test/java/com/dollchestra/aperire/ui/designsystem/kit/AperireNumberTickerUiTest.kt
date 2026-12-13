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
import kotlin.math.floor
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireNumberTickerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun leafMatcher(text: String): SemanticsMatcher =
        hasText(text) and SemanticsMatcher("isNotClearingSemantics") { !it.config.isClearingSemantics }

    @Test
    fun incrementSingleDigit_onlyChangedPlaceRollsWhileUnchangedDigitsStayStill() {
        var controller: TickerRunController? = null
        composeRule.setContent {
            AperireTheme {
                var count by remember { mutableIntStateOf(12) }
                val parts = remember(count) { decomposeTickerNumber(count.toLong()) }
                val runController = remember { TickerRunController(parts) }.also { controller = it }
                Column {
                    TickerNumericRun(
                        parts = parts,
                        direction = 1,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = null,
                        tabularFigures = true,
                        motionSpec = AperireTickerMotion.Standard.toSpec(),
                        exposeBaseline = false,
                        controller = runController,
                    )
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
        val activeController = requireNotNull(controller)

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        // 十位未变化保持静止，个位连续从 2.0 向上滚向 3.0。
        assertEquals(1f, activeController.intSlots[1].wheelAnim.value, 1e-4f)
        val onesWheel = activeController.intSlots[0].wheelAnim.value
        assertTrue("Expected ones wheel in (2.0, 3.0), got $onesWheel", onesWheel > 2.05f && onesWheel < 2.98f)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithText("13").assertIsDisplayed()
        assertEquals(3f, activeController.intSlots[0].wheelAnim.value, 0.01f)
    }

    @Test
    fun carryAndBorrowAcrossDigitCount_rollsContinuouslyAndAnimatesWidth() {
        var controller: TickerRunController? = null
        composeRule.setContent {
            AperireTheme {
                var count by remember { mutableIntStateOf(9) }
                var dir by remember { mutableIntStateOf(1) }
                val parts = remember(count) { decomposeTickerNumber(count.toLong()) }
                val runController = remember { TickerRunController(parts) }.also { controller = it }
                Column {
                    TickerNumericRun(
                        parts = parts,
                        direction = dir,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = null,
                        tabularFigures = true,
                        motionSpec = AperireTickerMotion.Standard.toSpec(),
                        exposeBaseline = false,
                        controller = runController,
                    )
                    AperireNumberTicker(
                        value = count,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Inc",
                        modifier = Modifier.clickable {
                            dir = 1
                            count += 1
                        },
                    )
                    Text(
                        text = "Dec",
                        modifier = Modifier.clickable {
                            dir = -1
                            count -= 1
                        },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val singleDigitWidth = composeRule.onNodeWithText("9").getUnclippedBoundsInRoot().run { right - left }
        val activeController = requireNotNull(controller)

        // 9 -> 10：个位沿正方向 9 -> 10（对应数字 '0'）滚过，新十位从 presence=0 展开至 1。
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        val midCarryOnes = activeController.intSlots[0].wheelAnim.value
        val midCarryTensPresence = activeController.intSlots[1].presenceAnim.value
        assertTrue(
            "Expected ones wheel rolling upward past 9, got $midCarryOnes",
            midCarryOnes > 9.05f && midCarryOnes < 9.98f,
        )
        assertTrue(
            "Expected tens slot expanding in (0, 1), got $midCarryTensPresence",
            midCarryTensPresence > 0.05f && midCarryTensPresence < 0.98f,
        )

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val twoDigitWidth = composeRule.onNodeWithText("10").getUnclippedBoundsInRoot().run { right - left }
        assertTrue(
            "Expected two-digit width ($twoDigitWidth) > single-digit width ($singleDigitWidth)",
            twoDigitWidth > singleDigitWidth,
        )

        // 10 -> 9：个位从 10 向下滚回 9，十位 presence 收缩至 0 并回收。
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Dec").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        val midBorrowOnes = activeController.intSlots[0].wheelAnim.value
        val midBorrowTensPresence = activeController.intSlots[1].presenceAnim.value
        assertTrue(
            "Expected ones wheel rolling downward from 10 to 9, got $midBorrowOnes",
            midBorrowOnes > 9.02f && midBorrowOnes < 9.95f,
        )
        assertTrue(
            "Expected tens slot shrinking in (0, 1), got $midBorrowTensPresence",
            midBorrowTensPresence > 0.02f && midBorrowTensPresence < 0.95f,
        )

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9").assertIsDisplayed()
        val restoredWidth = composeRule.onNodeWithText("9").getUnclippedBoundsInRoot().run { right - left }
        assertTrue("Expected width restored after borrow", abs(restoredWidth.value - singleDigitWidth.value) <= 1f)
    }

    @Test
    fun rapidSliderScrubbing_rollsContinuouslyAcrossCenterWithoutStickingAtEdges() {
        var controller: TickerRunController? = null
        var setValue: ((Int) -> Unit)? = null
        composeRule.setContent {
            AperireTheme {
                var value by remember { mutableIntStateOf(0) }
                setValue = { value = it }
                val parts = remember(value) { decomposeTickerNumber(value.toLong()) }
                val runController = remember { TickerRunController(parts) }.also { controller = it }
                Column {
                    TickerNumericRun(
                        parts = parts,
                        direction = 1,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold,
                        tabularFigures = true,
                        motionSpec = AperireTickerMotion.Snappy.toSpec(),
                        exposeBaseline = false,
                        controller = runController,
                    )
                    AperireTickerText(
                        text = "$value%",
                        numericAnchor = value.toDouble(),
                        motion = AperireTickerMotion.Snappy,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val activeController = requireNotNull(controller)
        val updateValue = requireNotNull(setValue)

        composeRule.mainClock.autoAdvance = false
        val wheelSamples = mutableListOf<Float>()
        for (step in 1..20) {
            composeRule.runOnUiThread { updateValue(step) }
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeBy(16L)
            wheelSamples += activeController.intSlots[0].wheelAnim.value
        }

        // 快速滑动期间滚轮位置必须单调递增，并多次经过整数中心而非卡死在边界。
        for (i in 1 until wheelSamples.size) {
            assertTrue(
                "Expected monotonic wheel progression at frame $i: ${wheelSamples[i - 1]} -> ${wheelSamples[i]}",
                wheelSamples[i] >= wheelSamples[i - 1],
            )
        }
        val totalTravel = wheelSamples.last() - wheelSamples.first()
        assertTrue("Expected continuous multi-digit travel during 20-frame scrub, got $totalTravel", totalTravel >= 4f)
        val distinctDigitsCrossed = wheelSamples.map { floor(it).toInt() }.distinct().size
        assertTrue("Expected wheel to roll across multiple digits, crossed $distinctDigitsCrossed", distinctDigitsCrossed >= 5)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("20%").assertIsDisplayed()
        assertEquals(0, Math.floorMod(activeController.intSlots[0].wheelAnim.value.roundToInt(), 10))
        assertEquals(2, Math.floorMod(activeController.intSlots[1].wheelAnim.value.roundToInt(), 10))
    }

    @Test
    fun tickerText_updatesEmbeddedNumbersAndPreservesFullSemantics() {
        composeRule.setContent {
            AperireTheme {
                var selected by remember { mutableIntStateOf(1) }
                Column {
                    AperireTickerText(
                        text = "Selected $selected / 12",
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
    fun decimalCarryWithNumericAnchor_rollsIntegerAndFractionInSameDirection() {
        var controller: TickerRunController? = null
        composeRule.setContent {
            AperireTheme {
                var value by remember { mutableDoubleStateOf(1.9) }
                val text = String.format(java.util.Locale.US, "%.1f sp", value)
                val numParts = remember(text) {
                    (parseTickerTextSegments(text).first() as TickerTextSegment.Number).parts
                }
                val runController = remember { TickerRunController(numParts) }.also { controller = it }
                Column {
                    TickerNumericRun(
                        parts = numParts,
                        direction = 1,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = null,
                        tabularFigures = true,
                        motionSpec = AperireTickerMotion.Snappy.toSpec(),
                        exposeBaseline = false,
                        controller = runController,
                    )
                    AperireTickerText(
                        text = text,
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
        val activeController = requireNotNull(controller)

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Inc").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(32L)

        // 1.9 -> 2.0：整数位与小数位同步正向滚动（1 -> 2, 9 -> 10）。
        val intWheel = activeController.intSlots[0].wheelAnim.value
        val fracWheel = activeController.fracSlots[0].wheelAnim.value
        assertTrue("Expected integer wheel rolling 1 -> 2, got $intWheel", intWheel > 1.05f && intWheel < 1.98f)
        assertTrue("Expected fraction wheel rolling 9 -> 10, got $fracWheel", fracWheel > 9.05f && fracWheel < 9.98f)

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
            .onNode(leafMatcher("m"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val centeredRowBounds = composeRule.onNodeWithText("45s").getUnclippedBoundsInRoot()
        val centeredUnitBounds = composeRule
            .onNode(leafMatcher("s"), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        val baselineRelativeTop = baselineUnitBounds.top.value - baselineRowBounds.top.value
        val centeredRelativeTop = centeredUnitBounds.top.value - centeredRowBounds.top.value
        assertTrue(
            "Expected baseline unit ($baselineRelativeTop) lower than centered ($centeredRelativeTop)",
            baselineRelativeTop > centeredRelativeTop + 5f,
        )
    }
}
