package com.dollchestra.aperire.ui.designsystem.kit

import android.view.SoundEffectConstants
import android.view.View
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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
class SelectableCardGestureUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun quickTapTriggersClickOnlyAndStaysUnpressed() {
        var clickCount = 0
        var longClickCount = 0
        var pressed = false
        val soundEffects = mutableListOf<Int>()

        setCardContent(soundEffects) {
            val interactionSource = remember { MutableInteractionSource() }
            ObservePressedSync(interactionSource) { pressed = it }
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .testTag("card")
                    .selectableCardGesture(
                        interactionSource = interactionSource,
                        onClick = { clickCount++ },
                        onLongClick = { longClickCount++ },
                    )
            )
        }

        composeRule.onNodeWithTag("card").performTouchInput {
            down(center)
            advanceEventTime(16L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, clickCount)
        assertEquals(0, longClickCount)
        assertEquals(listOf(SoundEffectConstants.CLICK), soundEffects)
        assertFalse(pressed)
    }

    @Test
    fun pressBeyondGuardWithoutLongClickTriggersSystemClickFeedbackOnRelease() {
        var clickCount = 0
        val soundEffects = mutableListOf<Int>()

        setCardContent(soundEffects) {
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .testTag("card")
                    .selectableCardGesture(
                        interactionSource = interactionSource,
                        onClick = { clickCount++ },
                        onLongClick = null,
                    )
            )
        }

        composeRule.onNodeWithTag("card").performTouchInput {
            down(center)
            advanceEventTime(80L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, clickCount)
        assertEquals(listOf(SoundEffectConstants.CLICK), soundEffects)
    }

    @Test
    fun pressPastGuardBeforeLongClickTriggersSystemClickFeedbackOnRelease() {
        var clickCount = 0
        var longClickCount = 0
        val soundEffects = mutableListOf<Int>()

        setCardContent(soundEffects) {
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .testTag("card")
                    .selectableCardGesture(
                        interactionSource = interactionSource,
                        onClick = { clickCount++ },
                        onLongClick = { longClickCount++ },
                    )
            )
        }

        composeRule.onNodeWithTag("card").performTouchInput {
            down(center)
            advanceEventTime(80L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, clickCount)
        assertEquals(0, longClickCount)
        assertEquals(listOf(SoundEffectConstants.CLICK), soundEffects)
    }

    @Test
    fun longPressReleasesPressImmediatelyAtTriggerBeforePointerUp() {
        var clickCount = 0
        var longClickCount = 0
        var pressed = false
        var pressedDuringHold = false
        var pressedAtLongClick = true
        val soundEffects = mutableListOf<Int>()

        setCardContent(soundEffects) {
            val interactionSource = remember { MutableInteractionSource() }
            ObservePressedSync(interactionSource) { pressed = it }
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .testTag("card")
                    .selectableCardGesture(
                        interactionSource = interactionSource,
                        onClick = { clickCount++ },
                        onLongClick = {
                            longClickCount++
                            pressedAtLongClick = pressed
                        },
                    )
            )
        }

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithTag("card").performTouchInput {
                down(center)
            }
            composeRule.mainClock.advanceTimeBy(60L)
            pressedDuringHold = pressed
            assertEquals(0, longClickCount)

            composeRule.mainClock.advanceTimeBy(260L)

            assertTrue(pressedDuringHold)
            assertEquals(1, longClickCount)
            assertFalse(pressedAtLongClick)
            assertFalse(pressed)

            composeRule.onNodeWithTag("card").performTouchInput {
                up()
            }
            composeRule.mainClock.advanceTimeByFrame()

            assertEquals(0, clickCount)
            assertEquals(1, longClickCount)
            assertTrue(soundEffects.isEmpty())
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun dragBeyondSlopCancelsPressWithoutClickOrLongClick() {
        var clickCount = 0
        var longClickCount = 0
        var pressed = false

        composeRule.setContent {
            val interactionSource = remember { MutableInteractionSource() }
            ObservePressedSync(interactionSource) { pressed = it }
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .testTag("card")
                    .selectableCardGesture(
                        interactionSource = interactionSource,
                        onClick = { clickCount++ },
                        onLongClick = { longClickCount++ },
                    )
            )
        }

        composeRule.onNodeWithTag("card").performTouchInput {
            down(center)
            advanceEventTime(60L)
            moveBy(Offset(0f, 120f))
            advanceEventTime(280L)
            up()
        }
        composeRule.waitForIdle()

        assertFalse(pressed)
        assertEquals(0, clickCount)
        assertEquals(0, longClickCount)
    }

    @Test
    fun nestedChildLongPressDoesNotLeakToParentCard() {
        var parentLongClicks = 0
        var childLongClicks = 0

        composeRule.setContent {
            val parentInteraction = remember { MutableInteractionSource() }
            val childInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(200.dp)
                    .testTag("parent")
                    .selectableCardGesture(
                        interactionSource = parentInteraction,
                        onClick = {},
                        onLongClick = { parentLongClicks++ },
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .testTag("child")
                        .selectableCardGesture(
                            interactionSource = childInteraction,
                            onClick = {},
                            onLongClick = { childLongClicks++ },
                        )
                )
            }
        }

        composeRule.onNodeWithTag("child").performTouchInput {
            down(center)
            advanceEventTime(320L)
            up()
        }
        composeRule.waitForIdle()

        assertEquals(1, childLongClicks)
        assertEquals(0, parentLongClicks)
    }

    @Test
    fun pressScaleAnimationPreservesClickAndLongClickBehavior() {
        var clickCount = 0
        var longClickCount = 0
        val soundEffects = mutableListOf<Int>()

        setCardContent(soundEffects) {
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .testTag("card")
                    .selectableCardGesture(
                        interactionSource = interactionSource,
                        onClick = { clickCount++ },
                        onLongClick = { longClickCount++ },
                        pressedScale = 0.94f,
                        useLongPressCharge = true,
                    )
            )
        }

        composeRule.onNodeWithTag("card").performTouchInput {
            down(center)
            advanceEventTime(80L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, clickCount)
        assertEquals(0, longClickCount)

        composeRule.onNodeWithTag("card").performTouchInput {
            down(center)
            advanceEventTime(300L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, clickCount)
        assertEquals(1, longClickCount)
        assertEquals(listOf(SoundEffectConstants.CLICK), soundEffects)
    }

    private fun setCardContent(
        soundEffects: MutableList<Int>,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            val context = LocalContext.current
            val hostView = remember(context) {
                object : View(context) {
                    override fun playSoundEffect(soundConstant: Int) {
                        soundEffects.add(soundConstant)
                    }
                }
            }
            CompositionLocalProvider(LocalView provides hostView) {
                content()
            }
        }
    }

    @Composable
    private fun ObservePressedSync(
        interactionSource: MutableInteractionSource,
        onPressedChange: (Boolean) -> Unit,
    ) {
        val latestOnPressedChange by rememberUpdatedState(onPressedChange)
        DisposableEffect(interactionSource) {
            val scope = CoroutineScope(Dispatchers.Unconfined)
            var activeCount = 0
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                interactionSource.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> {
                            activeCount++
                            latestOnPressedChange(true)
                        }
                        is PressInteraction.Release, is PressInteraction.Cancel -> {
                            activeCount = (activeCount - 1).coerceAtLeast(0)
                            latestOnPressedChange(activeCount > 0)
                        }
                    }
                }
            }
            onDispose { scope.cancel() }
        }
    }
}
