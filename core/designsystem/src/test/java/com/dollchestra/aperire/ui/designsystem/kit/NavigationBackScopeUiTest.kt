package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class NavigationBackScopeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `rememberLatchedBackProgress keeps progress latched during AnimatedVisibility exit and resets on reopen`() {
        var visible by mutableStateOf(true)
        var observedProgress = -1f
        var dispatcherOwner: NavigationEventDispatcherOwner? = null

        composeRule.setContent {
            dispatcherOwner = LocalNavigationEventDispatcherOwner.current
            val backProgressState = rememberPredictiveBackProgressState()
            ScopedNavigationBackHandler(
                progressState = backProgressState,
                isBackEnabled = visible,
                onBackComplete = { visible = false },
            )
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120)),
            ) {
                val latchedProgress = rememberLatchedBackProgress(
                    progressState = backProgressState,
                    visible = visible,
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer {
                            observedProgress = latchedProgress()
                        },
                )
            }
        }

        composeRule.waitForIdle()
        assertEquals(0f, observedProgress, 0.0001f)

        val input = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dispatcherOwner!!.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.2f))
            input.backProgressed(NavigationEvent(progress = 0.85f))
        }
        composeRule.waitForIdle()
        assertEquals(0.85f, observedProgress, 0.0001f)

        composeRule.mainClock.autoAdvance = false
        observedProgress = -1f
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(
            "Exit frame must redraw and stay latched at last dragged progress",
            0.85f,
            observedProgress,
            0.0001f,
        )

        // Mid-exit reopen must immediately unlock and return to 0.
        observedProgress = -1f
        composeRule.runOnUiThread { visible = true }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(0f, observedProgress, 0.0001f)

        // Full exit followed by reopen also starts clean at 0.
        composeRule.mainClock.autoAdvance = true
        composeRule.runOnIdle {
            input.backStarted(NavigationEvent(progress = 0.4f))
            input.backProgressed(NavigationEvent(progress = 0.9f))
            input.backCompleted()
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()
        assertEquals(0f, observedProgress, 0.0001f)
    }

    @Test
    fun `rememberLatchedBackProgress resets to zero when predictive back is cancelled`() {
        var dispatcherOwner: NavigationEventDispatcherOwner? = null
        var observedProgress = -1f

        composeRule.setContent {
            dispatcherOwner = LocalNavigationEventDispatcherOwner.current
            val backProgressState = rememberPredictiveBackProgressState()
            ScopedNavigationBackHandler(
                progressState = backProgressState,
                isBackEnabled = true,
                onBackComplete = {},
            )
            AnimatedVisibility(visible = true) {
                val latchedProgress = rememberLatchedBackProgress(
                    progressState = backProgressState,
                    visible = true,
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer {
                            observedProgress = latchedProgress()
                        },
                )
            }
        }

        composeRule.waitForIdle()
        val input = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dispatcherOwner!!.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.1f))
            input.backProgressed(NavigationEvent(progress = 0.55f))
        }
        composeRule.waitForIdle()
        assertEquals(0.55f, observedProgress, 0.0001f)

        composeRule.runOnIdle { input.backCancelled() }
        composeRule.waitForIdle()
        assertEquals(0f, observedProgress, 0.0001f)
    }

    @Test
    fun `rememberLatchedBackProgress isolates exiting sub-panel inside AnimatedContent without moving root`() {
        var controlsVisible by mutableStateOf(true)
        var showSubPanel by mutableStateOf(true)
        var dispatcherOwner: NavigationEventDispatcherOwner? = null
        var rootProgress = -1f
        var subPanelProgress = -1f

        composeRule.setContent {
            dispatcherOwner = LocalNavigationEventDispatcherOwner.current
            val backProgressState = rememberPredictiveBackProgressState()
            ScopedNavigationBackHandler(
                progressState = backProgressState,
                isBackEnabled = controlsVisible,
                onBackComplete = {
                    if (showSubPanel) {
                        showSubPanel = false
                    } else {
                        controlsVisible = false
                    }
                },
            )
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120)),
            ) {
                val dockBackProgress = rememberLatchedBackProgress(
                    progressState = backProgressState,
                    visible = controlsVisible,
                    isActiveTarget = { !showSubPanel },
                )
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .graphicsLayer {
                            rootProgress = dockBackProgress()
                        },
                ) {
                    AnimatedContent(
                        targetState = showSubPanel,
                        transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(120)) },
                        label = "sub_panel_back_test",
                    ) { isSubPanel ->
                        if (isSubPanel) {
                            val subBack = rememberLatchedBackProgress(
                                progressState = backProgressState,
                                visible = showSubPanel,
                            )
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .graphicsLayer {
                                        subPanelProgress = subBack()
                                    },
                            )
                        } else {
                            Box(modifier = Modifier.size(48.dp))
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val input = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dispatcherOwner!!.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.2f))
            input.backProgressed(NavigationEvent(progress = 0.8f))
        }
        composeRule.waitForIdle()
        assertEquals(0f, rootProgress, 0.0001f)
        assertEquals(0.8f, subPanelProgress, 0.0001f)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(0f, rootProgress, 0.0001f)
        assertEquals(
            "Exiting sub-panel must stay latched at 0.8 during AnimatedContent exit",
            0.8f,
            subPanelProgress,
            0.0001f,
        )

        // Second back gesture after sub-panel settles dismisses root controls with its own latch.
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            input.backStarted(NavigationEvent(progress = 0.3f))
            input.backProgressed(NavigationEvent(progress = 0.7f))
        }
        composeRule.waitForIdle()
        assertEquals(0.7f, rootProgress, 0.0001f)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(
            "Exiting root controls must stay latched at 0.7 during AnimatedVisibility exit",
            0.7f,
            rootProgress,
            0.0001f,
        )
    }

    @Test
    fun `disabled predictive back skips preview callbacks and completes on topmost local handler`() {
        var predictiveEnabled by mutableStateOf(false)
        var startCount = 0
        var progressCount = 0
        var completeCount = 0
        var cancelCount = 0
        var outerCompleteCount = 0
        var dispatcherOwner: NavigationEventDispatcherOwner? = null

        composeRule.setContent {
            dispatcherOwner = LocalNavigationEventDispatcherOwner.current
            CompositionLocalProvider(LocalPredictiveBackEnabled provides predictiveEnabled) {
                NavigationBackGestureHandler(
                    enabled = true,
                    onBackComplete = { outerCompleteCount++ },
                )
                NavigationBackGestureHandler(
                    enabled = true,
                    onBackStart = { startCount++ },
                    onBackProgress = { progressCount++ },
                    onBackCancel = { cancelCount++ },
                    onBackComplete = { completeCount++ },
                )
            }
        }

        composeRule.waitForIdle()
        val input = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dispatcherOwner!!.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.1f))
            input.backProgressed(NavigationEvent(progress = 0.6f))
        }
        composeRule.waitForIdle()
        assertEquals(0, startCount)
        assertEquals(0, progressCount)
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.waitForIdle()
        assertEquals(1, completeCount)
        assertEquals(0, outerCompleteCount)

        composeRule.runOnUiThread { input.backCancelled() }
        composeRule.waitForIdle()
        assertEquals(0, cancelCount)

        composeRule.runOnIdle { predictiveEnabled = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            input.backStarted(NavigationEvent(progress = 0.2f))
            input.backProgressed(NavigationEvent(progress = 0.5f))
        }
        composeRule.waitForIdle()
        assertEquals(1, startCount)
        assertEquals(1, progressCount)
        composeRule.runOnUiThread { input.backCancelled() }
        composeRule.waitForIdle()
        assertEquals(1, cancelCount)
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.waitForIdle()
        assertEquals(2, completeCount)
        assertEquals(0, outerCompleteCount)
    }

    @Test
    fun `rememberLatchedBackProgress returns zero when predictive back is disabled`() {
        var predictiveEnabled by mutableStateOf(false)
        var observedProgress = -1f
        var dispatcherOwner: NavigationEventDispatcherOwner? = null

        composeRule.setContent {
            dispatcherOwner = LocalNavigationEventDispatcherOwner.current
            CompositionLocalProvider(LocalPredictiveBackEnabled provides predictiveEnabled) {
                val backProgressState = rememberPredictiveBackProgressState()
                ScopedNavigationBackHandler(
                    progressState = backProgressState,
                    onBackComplete = {},
                )
                val latched = rememberLatchedBackProgress(
                    progressState = backProgressState,
                    visible = true,
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .graphicsLayer { observedProgress = latched() },
                )
            }
        }

        composeRule.waitForIdle()
        val input = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dispatcherOwner!!.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.3f))
            input.backProgressed(NavigationEvent(progress = 0.7f))
        }
        composeRule.waitForIdle()
        assertEquals(0f, observedProgress, 0.0001f)
        composeRule.runOnUiThread { input.backCancelled() }
        composeRule.waitForIdle()

        composeRule.runOnIdle { predictiveEnabled = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            input.backStarted(NavigationEvent(progress = 0.2f))
            input.backProgressed(NavigationEvent(progress = 0.65f))
        }
        composeRule.waitForIdle()
        assertEquals(0.65f, observedProgress, 0.0001f)
        composeRule.runOnUiThread { input.backCancelled() }
    }

    @Test
    fun `NavigationBackScope cascades disabled state to mounted child handlers and falls back to root`() {
        val input = DirectNavigationEventInput()
        var isChildScopeActive by mutableStateOf(true)
        val handledBy = mutableListOf<String>()

        composeRule.setContent {
            val owner = LocalNavigationEventDispatcherOwner.current!!
            DisposableEffect(owner) {
                owner.navigationEventDispatcher.addInput(input)
                onDispose {
                    owner.navigationEventDispatcher.removeInput(input)
                }
            }
            NavigationBackGestureHandler(
                enabled = true,
                onBackComplete = { handledBy.add("root") },
            )
            NavigationBackScope(enabled = isChildScopeActive) {
                val childState = rememberNavigationEventState(NavigationEventInfo.None)
                ScopedNavigationBackHandler(
                    state = childState,
                    isBackEnabled = true,
                    onBackComplete = { handledBy.add("child") },
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle { input.backCompleted() }
        assertEquals(listOf("child"), handledBy)

        composeRule.runOnIdle { isChildScopeActive = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { input.backCompleted() }
        assertEquals(listOf("child", "root"), handledBy)

        composeRule.runOnIdle { isChildScopeActive = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { input.backCompleted() }
        assertEquals(listOf("child", "root", "child"), handledBy)
    }
}
