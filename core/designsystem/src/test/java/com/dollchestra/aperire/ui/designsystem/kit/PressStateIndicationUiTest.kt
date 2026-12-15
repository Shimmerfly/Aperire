package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class PressStateIndicationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rememberPressStateIndication_keepsStableFactoryAcrossColorShapeAndSizeChanges() {
        var tint by mutableStateOf(Color.Black)
        var shape: Shape by mutableStateOf(CircleShape)
        var diameterDp by mutableFloatStateOf(58f)
        val captured = mutableListOf<IndicationNodeFactory>()

        composeRule.setContent {
            AperireTheme {
                val indication = rememberPressStateIndication(
                    color = tint,
                    shape = shape,
                    overlaySizeProvider = {
                        val px = diameterDp.dp.toPx()
                        Size(px, px)
                    },
                )
                captured += indication
                Box(modifier = Modifier.size(58.dp))
            }
        }

        composeRule.waitForIdle()
        tint = Color.Red
        shape = RoundedCornerShape(12.dp)
        diameterDp = 40f
        composeRule.waitForIdle()

        assertNotNull(captured.firstOrNull())
        assertSame(captured.first(), captured.last())
    }

    @Test
    fun pressStateIndication_handlesTapCancelDetachAndDynamicOverlaySizing() {
        val interactionSource = MutableInteractionSource()
        var expansion by mutableFloatStateOf(0f)
        var shape: Shape by mutableStateOf(CircleShape)
        var mounted by mutableStateOf(true)
        var clickCount by mutableIntStateOf(0)

        composeRule.setContent {
            AperireTheme {
                if (mounted) {
                    val indication = rememberPressStateIndication(
                        color = Color.Black,
                        shape = shape,
                        overlaySizeProvider = {
                            val collapsed = minOf(size.width, size.height)
                            val expanded = 40.dp.toPx()
                            val d = lerp(collapsed, expanded, expansion)
                            Size(d, d)
                        },
                    )
                    Box(
                        modifier = Modifier
                            .testTag("morph_button")
                            .size(width = 58.dp, height = 58.dp)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = indication,
                            ) {
                                clickCount++
                                expansion = if (expansion < 0.5f) 1f else 0f
                            },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("morph_button").performTouchInput {
            down(center)
        }
        composeRule.mainClock.advanceTimeBy(60)
        composeRule.onNodeWithTag("morph_button").performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, clickCount)

        // 模拟多指并发按压与取消、圆角/矩形形状切换以及节点卸下重挂
        runBlocking {
            val press1 = PressInteraction.Press(Offset.Zero)
            val press2 = PressInteraction.Press(Offset(4f, 4f))
            interactionSource.emit(press1)
            interactionSource.emit(press2)
            interactionSource.emit(PressInteraction.Cancel(press1))
            interactionSource.emit(PressInteraction.Release(press2))
        }
        shape = RoundedCornerShape(16.dp)
        composeRule.waitForIdle()

        shape = RectangleShape
        composeRule.waitForIdle()

        mounted = false
        composeRule.waitForIdle()
        mounted = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("morph_button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(2, clickCount)
    }
}
