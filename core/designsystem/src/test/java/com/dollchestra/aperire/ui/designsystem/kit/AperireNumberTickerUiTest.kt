package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireNumberTickerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun centeredSliderValuesRenderDigitsAndUnitsInsideTheirBounds() {
        val labels = listOf("900", "1.65x", "12 dp", "0.0 sp")
        composeRule.setContent {
            AperireTheme {
                Column {
                    labels.forEach { label ->
                        AperireTickerText(
                            text = label,
                            modifier = Modifier.testTag(label),
                            horizontalArrangement = Arrangement.Center,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        labels.forEach { label ->
            val image = composeRule.onNodeWithTag(label).captureToImage().asAndroidBitmap()
            val half = image.width / 2
            for (left in listOf(0, half)) {
                val part = android.graphics.Bitmap.createBitmap(image, left, 0, half, image.height)
                assertTrue("Missing text in $label at x=$left", rowInkCounts(part).sum() > 0)
            }
        }
    }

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
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun differentNumberAndUnitStyles_alignsUnitToNumberBaseline() {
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
                AperireTickerText(
                    text = "45m",
                    numericAnchor = 45.0,
                    style = unitStyle,
                    numberStyle = numberStyle,
                    modifier = Modifier.testTag("mixed_baseline"),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("45m").assertIsDisplayed()

        val bitmap = composeRule.onNodeWithTag("mixed_baseline").captureToImage().asAndroidBitmap()
        // 取右侧 22% 区域（单位 "m"）与左侧 65% 区域（数字 "45"）对比垂直墨迹底边，确认共享基线而非垂直居中。
        val numberBounds = inkVerticalBoundsInXRange(bitmap, 0, (bitmap.width * 0.65f).roundToInt())
        val unitBounds = inkVerticalBoundsInXRange(bitmap, (bitmap.width * 0.78f).roundToInt(), bitmap.width)
        val (numTop, numBottom) = requireNotNull(numberBounds)
        val (unitTop, unitBottom) = requireNotNull(unitBounds)
        assertTrue(
            "Expected unit bottom ($unitBottom) to align with number bottom ($numBottom) within 3px",
            abs(unitBottom - numBottom) <= 3,
        )
        assertTrue(
            "Expected 18sp unit top ($unitTop) to sit well below 52sp number top ($numTop)",
            unitTop - numTop > (numBottom - numTop) / 3,
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun horizontalArrangements_renderVisibleInkAtExpectedHorizontalPosition() {
        composeRule.setContent {
            AperireTheme {
                Column {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .testTag("center_pill")
                            .height(24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 10.dp),
                    ) {
                        AperireTickerText(
                            text = "18.5 sp",
                            numericAnchor = 18.5,
                            tabularFigures = true,
                            motion = AperireTickerMotion.Snappy,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            horizontalArrangement = Arrangement.Center,
                        )
                    }
                    AperireTickerText(
                        text = "Selected 3",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        horizontalArrangement = Arrangement.Start,
                        modifier = Modifier
                            .width(240.dp)
                            .testTag("start_wide"),
                    )
                    AperireTickerText(
                        text = "18.5 sp",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier
                            .width(240.dp)
                            .testTag("end_wide"),
                    )
                    AperireTickerText(
                        text = "",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.testTag("empty_ticker"),
                    )
                }
            }
        }

        composeRule.waitForIdle()

        val pillBitmap = composeRule.onNodeWithTag("center_pill").captureToImage().asAndroidBitmap()
        val (pillLeft, pillRight) = requireNotNull(inkHorizontalBounds(pillBitmap)) {
            "Expected Arrangement.Center pill to render visible ink inside bounds"
        }
        val pillCenter = pillBitmap.width / 2f
        val inkCenter = (pillLeft + pillRight) / 2f
        assertTrue(
            "Expected pill ink centered near $pillCenter, got $inkCenter (bounds=$pillLeft..$pillRight, w=${pillBitmap.width})",
            abs(inkCenter - pillCenter) <= 6f,
        )

        val startBitmap = composeRule.onNodeWithTag("start_wide").captureToImage().asAndroidBitmap()
        val (startLeft, startRight) = requireNotNull(inkHorizontalBounds(startBitmap))
        assertTrue(
            "Expected Arrangement.Start text near left edge, got $startLeft..$startRight in width ${startBitmap.width}",
            startLeft < startBitmap.width / 8 && startRight < startBitmap.width * 0.7f,
        )

        val endBitmap = composeRule.onNodeWithTag("end_wide").captureToImage().asAndroidBitmap()
        val (endLeft, endRight) = requireNotNull(inkHorizontalBounds(endBitmap))
        assertTrue(
            "Expected Arrangement.End text near right edge, got $endLeft..$endRight in width ${endBitmap.width}",
            endRight > endBitmap.width * 7 / 8 && endLeft > endBitmap.width * 0.3f,
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun mixedCjkTextAndNumber_alignsGlyphInkToNativeText() {
        composeRule.setContent {
            AperireTheme {
                val badgeStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                Column {
                    AperireTickerText(
                        text = "已导入 (4)",
                        style = badgeStyle,
                        modifier = Modifier.testTag("ticker"),
                    )
                    Text(
                        text = "已导入 (4)",
                        style = badgeStyle,
                        modifier = Modifier.testTag("native"),
                    )
                }
            }
        }

        composeRule.waitForIdle()

        val tickerRows = rowInkCounts(composeRule.onNodeWithTag("ticker").captureToImage().asAndroidBitmap())
        val nativeRows = rowInkCounts(composeRule.onNodeWithTag("native").captureToImage().asAndroidBitmap())
        assertEquals(nativeRows.toList(), tickerRows.toList())

        // 横向也要收敛：分段拼接消除重复尾字距后，墨迹总宽和末字符右边界必须与原生 Text 误差 <= 1px。
        val tickerBox = composeRule.onNodeWithTag("ticker").fetchSemanticsNode()
        val nativeBox = composeRule.onNodeWithTag("native").fetchSemanticsNode()
        assertTrue(
            "Expected ticker width (${tickerBox.size.width}) within 1px of native Text width (${nativeBox.size.width})",
            abs(tickerBox.size.width - nativeBox.size.width) <= 1,
        )
    }

    private fun inkHorizontalBounds(bitmap: android.graphics.Bitmap): Pair<Int, Int>? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val bg = pixels[0] and 0xFFFFFF
        var minX = w
        var maxX = -1
        for (y in 0 until h) {
            for (x in 0 until w) {
                if ((pixels[y * w + x] and 0xFFFFFF) != bg) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                }
            }
        }
        return if (maxX >= minX) minX to maxX else null
    }

    private fun inkVerticalBoundsInXRange(
        bitmap: android.graphics.Bitmap,
        startX: Int,
        endX: Int,
    ): Pair<Int, Int>? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val bg = pixels[0] and 0xFFFFFF
        var minY = h
        var maxY = -1
        for (y in 0 until h) {
            for (x in startX.coerceAtLeast(0) until endX.coerceAtMost(w)) {
                if ((pixels[y * w + x] and 0xFFFFFF) != bg) {
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxY >= minY) minY to maxY else null
    }

    private fun rowInkCounts(bitmap: android.graphics.Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val bg = pixels[0] and 0xFFFFFF
        val counts = IntArray(h)
        var minY = h
        var maxY = -1
        for (y in 0 until h) {
            var c = 0
            for (x in 0 until w) {
                if ((pixels[y * w + x] and 0xFFFFFF) != bg) c++
            }
            counts[y] = c
            if (c > 0) {
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        return if (maxY < minY) IntArray(0) else counts.copyOfRange(minY, maxY + 1)
    }
}
