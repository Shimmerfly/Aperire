package com.dollchestra.aperire.ui.designsystem.kit

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireSegmentedSliderUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sliderDragWithPeekController_switchesToStandaloneShapeAndReleasesCleanly() {
        val peekController = AperireSliderPeekController()
        var currentValue by mutableFloatStateOf(19f)
        var finishedCount = 0

        composeRule.setContent {
            AperireTheme {
                val peekProgressState = animateFloatAsState(
                    targetValue = if (peekController.isPeeking) 1f else 0f,
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                    label = "test_slider_peek"
                )
                CompositionLocalProvider(
                    LocalAperireSliderPeekController provides peekController,
                    LocalAperireSliderPeekProgress provides { peekProgressState.value }
                ) {
                    AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        item(key = "slider") {
                            AperireSegmentedSliderItem(
                                title = "Font size",
                                valueBadgeText = "${currentValue} sp",
                                value = currentValue,
                                onValueChange = { currentValue = it },
                                onValueChangeFinished = { finishedCount += 1 },
                                valueRange = 12f..36f,
                                step = 0.5f,
                                defaultValue = 19f
                            )
                        }
                    }
                }
            }
        }

        val sliderNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        )
        assertFalse(peekController.isPeeking)

        sliderNode.performTouchInput {
            down(center)
            moveBy(Offset(x = 120f, y = 0f))
        }
        composeRule.waitForIdle()
        assertTrue("Expected slider peek state to activate while dragging", peekController.isPeeking)

        sliderNode.performTouchInput {
            up()
        }
        composeRule.waitForIdle()

        assertFalse("Expected slider peek state to deactivate after release", peekController.isPeeking)
        assertTrue("Expected slider drag to change value from default 19f, got $currentValue", currentValue > 19f)
        assertTrue("Expected onValueChangeFinished callback to fire", finishedCount >= 1)
    }

    @Test
    fun sliderTapWithPeekController_updatesValueWithoutTriggeringPeek() {
        val peekController = AperireSliderPeekController()
        var currentValue by mutableFloatStateOf(19f)
        var observedPeeking = false

        composeRule.setContent {
            AperireTheme {
                if (peekController.isPeeking) {
                    observedPeeking = true
                }
                CompositionLocalProvider(
                    LocalAperireSliderPeekController provides peekController,
                    LocalAperireSliderPeekProgress provides { if (peekController.isPeeking) 1f else 0f }
                ) {
                    AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        item(key = "slider") {
                            AperireSegmentedSliderItem(
                                title = "Font size",
                                valueBadgeText = "${currentValue} sp",
                                value = currentValue,
                                onValueChange = { currentValue = it },
                                valueRange = 12f..36f,
                                step = 0.5f,
                                defaultValue = 19f
                            )
                        }
                    }
                }
            }
        }

        val sliderNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        )
        sliderNode.performTouchInput {
            down(Offset(x = width * 0.8f, y = centerY))
        }
        composeRule.waitForIdle()
        assertFalse("Pressing slider without dragging must not trigger peek", peekController.isPeeking)

        sliderNode.performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertFalse("Tapping slider must never trigger peek", observedPeeking)
        assertFalse(peekController.isPeeking)
        assertTrue("Expected tap on right track to increase value, got $currentValue", currentValue > 19f)
    }

    @Test
    fun modalBottomSheetWithPeekController_mountsAndComposesSliderWithoutCrash() {
        val peekController = AperireSliderPeekController()
        composeRule.setContent {
            AperireTheme {
                AperireModalBottomSheet(
                    onDismissRequest = {},
                    fixedHeightFraction = 0.72f,
                    peekController = peekController,
                ) {
                    AperireSegmentedGroup(modifier = Modifier.fillMaxWidth()) {
                        item(key = "slider") {
                            AperireSegmentedSliderItem(
                                title = "Font size",
                                valueBadgeText = "19.0 sp",
                                value = 19f,
                                onValueChange = {},
                                valueRange = 12f..36f,
                                step = 0.5f,
                                defaultValue = 19f
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertExists()
    }

    @Test
    fun standaloneSliderOutsideSegmentedGroup_dragsAndResetsWithoutCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resetDesc = context.getString(R.string.action_reset)
        var currentValue by mutableFloatStateOf(19f)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedSliderItem(
                    title = "Font size",
                    valueBadgeText = "${currentValue} sp",
                    value = currentValue,
                    onValueChange = { currentValue = it },
                    valueRange = 12f..36f,
                    step = 0.5f,
                    defaultValue = 19f
                )
            }
        }

        val sliderNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        )
        sliderNode.performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertTrue("Expected value to increase after swipeRight, got $currentValue", currentValue > 19f)

        composeRule.onNodeWithContentDescription(resetDesc).performClick()
        composeRule.waitForIdle()
        assertEquals(19f, currentValue, 0.001f)
    }

    @Test
    fun resetSplitPillVisibility_doesNotChangeSliderItemHeight() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resetDesc = context.getString(R.string.action_reset)
        var currentValue by mutableFloatStateOf(19f)

        composeRule.setContent {
            AperireTheme {
                AperireSegmentedSliderItem(
                    title = "Font size",
                    valueBadgeText = "${currentValue} sp",
                    value = currentValue,
                    onValueChange = { currentValue = it },
                    valueRange = 12f..36f,
                    step = 0.5f,
                    defaultValue = 19f,
                    modifier = Modifier.testTag("slider_item")
                )
            }
        }

        composeRule.waitForIdle()
        val defaultHeight = composeRule.onNodeWithTag("slider_item").getUnclippedBoundsInRoot().height

        val sliderNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        )
        sliderNode.performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertTrue("Expected value to move away from default", currentValue > 19f)

        val modifiedHeight = composeRule.onNodeWithTag("slider_item").getUnclippedBoundsInRoot().height
        assertEquals(
            "Reset split pill should not change AperireSegmentedSliderItem height",
            defaultHeight.value,
            modifiedHeight.value,
            0.01f
        )

        composeRule.onNodeWithContentDescription(resetDesc).performClick()
        composeRule.waitForIdle()
        assertEquals(19f, currentValue, 0.001f)

        val resetHeight = composeRule.onNodeWithTag("slider_item").getUnclippedBoundsInRoot().height
        assertEquals(
            "Resetting slider back to default should preserve height",
            defaultHeight.value,
            resetHeight.value,
            0.01f
        )
    }

    @Test
    fun settingsSectionsBlock_fadesDuringSliderPeekByDefault() {
        val peekController = AperireSliderPeekController()
        var defaultBlockReads = 0

        composeRule.setContent {
            AperireTheme {
                CompositionLocalProvider(
                    LocalAperireSliderPeekController provides peekController,
                    LocalAperireSliderPeekProgress provides {
                        defaultBlockReads += 1
                        1f
                    }
                ) {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        settingsSections {
                            section(keyPrefix = "default_peek") {
                                block(key = "preview") {
                                    Box(modifier = Modifier.size(40.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "Default settingsSections block should read slider peek progress during draw",
            defaultBlockReads > 0
        )
    }

    @Test
    fun settingsSectionsBlock_optOutSkipsOuterSliderPeekFade() {
        val peekController = AperireSliderPeekController()
        var optOutBlockReads = 0

        composeRule.setContent {
            AperireTheme {
                CompositionLocalProvider(
                    LocalAperireSliderPeekController provides peekController,
                    LocalAperireSliderPeekProgress provides {
                        optOutBlockReads += 1
                        1f
                    }
                ) {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        settingsSections {
                            section(keyPrefix = "opt_out_peek") {
                                block(key = "sliders", fadeDuringSliderPeek = false) {
                                    Box(modifier = Modifier.size(40.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(
            "Opted-out settingsSections block should not apply outer slider peek fade",
            0,
            optOutBlockReads
        )
    }
}
