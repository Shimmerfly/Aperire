package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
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
class AperireArcGaugeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun centerStateSwitch_animatesBothDirectionsWithoutHorizontalJitter() {
        val slices = listOf(
            AperireArcGaugeSlice(key = "a", fraction = 0.7f, color = Color(0xFF00897B)),
            AperireArcGaugeSlice(key = "b", fraction = 0.3f, color = Color(0xFF1E88E5)),
        )

        composeRule.setContent {
            AperireTheme {
                var centerState by remember { mutableStateOf(0 to ("436.8 MB" to "Total Storage")) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AperireArcGauge(
                        slices = slices,
                        centerState = centerState,
                        diameter = 196.dp,
                        strokeWidth = 22.dp,
                        centerTransitionDirection = { initial, target ->
                            if (target.first >= initial.first) 1 else -1
                        },
                        modifier = Modifier.testTag("arc_gauge"),
                    ) { (_, texts) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = texts.first)
                            Text(text = texts.second)
                        }
                    }
                    Text(
                        text = "Forward",
                        modifier = Modifier.clickable {
                            centerState = 1 to ("0 B" to "Temp")
                        },
                    )
                    Text(
                        text = "Back",
                        modifier = Modifier.clickable {
                            centerState = 0 to ("436.8 MB" to "Total Storage")
                        },
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val gaugeBounds = composeRule.onNodeWithTag("arc_gauge").getUnclippedBoundsInRoot()
        val gaugeCenterX = (gaugeBounds.left.value + gaugeBounds.right.value) / 2f

        val initialBounds = composeRule
            .onNodeWithText("436.8 MB", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val initialCenterX = (initialBounds.left.value + initialBounds.right.value) / 2f
        val initialCenterY = (initialBounds.top.value + initialBounds.bottom.value) / 2f
        assertEquals(gaugeCenterX, initialCenterX, 1.5f)

        // 正向切换（宽文本 -> 窄文本）：旧文本上滑退场、新文本从下滑入，水平中心锁死圆心
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Forward").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        val forwardExitBounds = composeRule
            .onNodeWithText("436.8 MB", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val forwardEnterBounds = composeRule
            .onNodeWithText("0 B", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val forwardExitCenterX = (forwardExitBounds.left.value + forwardExitBounds.right.value) / 2f
        val forwardEnterCenterX = (forwardEnterBounds.left.value + forwardEnterBounds.right.value) / 2f
        val forwardExitCenterY = (forwardExitBounds.top.value + forwardExitBounds.bottom.value) / 2f
        val forwardEnterCenterY = (forwardEnterBounds.top.value + forwardEnterBounds.bottom.value) / 2f
        assertTrue(abs(forwardExitCenterX - gaugeCenterX) <= 1.5f)
        assertTrue(abs(forwardEnterCenterX - gaugeCenterX) <= 1.5f)
        assertTrue(forwardExitCenterY < initialCenterY)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        val narrowSettledBounds = composeRule
            .onNodeWithText("0 B", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val narrowSettledCenterX = (narrowSettledBounds.left.value + narrowSettledBounds.right.value) / 2f
        val narrowSettledCenterY = (narrowSettledBounds.top.value + narrowSettledBounds.bottom.value) / 2f
        assertEquals(gaugeCenterX, narrowSettledCenterX, 1.5f)
        assertTrue(forwardEnterCenterY > narrowSettledCenterY)
        composeRule.onNodeWithText("436.8 MB", useUnmergedTree = true).assertDoesNotExist()

        // 反向切换（窄文本 -> 宽文本）：旧文本下滑退场、新文本从上滑入，水平中心依旧锁死圆心
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Back").performSemanticsAction(SemanticsActions.OnClick)
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(64L)

        val backExitBounds = composeRule
            .onNodeWithText("0 B", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val backEnterBounds = composeRule
            .onNodeWithText("436.8 MB", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val backExitCenterX = (backExitBounds.left.value + backExitBounds.right.value) / 2f
        val backEnterCenterX = (backEnterBounds.left.value + backEnterBounds.right.value) / 2f
        val backExitCenterY = (backExitBounds.top.value + backExitBounds.bottom.value) / 2f
        val backEnterCenterY = (backEnterBounds.top.value + backEnterBounds.bottom.value) / 2f
        assertTrue(abs(backExitCenterX - gaugeCenterX) <= 1.5f)
        assertTrue(abs(backEnterCenterX - gaugeCenterX) <= 1.5f)
        assertTrue(backExitCenterY > narrowSettledCenterY)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        val wideSettledBounds = composeRule
            .onNodeWithText("436.8 MB", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val wideSettledCenterX = (wideSettledBounds.left.value + wideSettledBounds.right.value) / 2f
        val wideSettledCenterY = (wideSettledBounds.top.value + wideSettledBounds.bottom.value) / 2f
        assertEquals(gaugeCenterX, wideSettledCenterX, 1.5f)
        assertTrue(backEnterCenterY < wideSettledCenterY)
        composeRule.onNodeWithText("0 B", useUnmergedTree = true).assertDoesNotExist()
    }
}
