package com.dollchestra.aperire.ui.reader.engine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.reader.chrome.ReaderDock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class SnapshotObstructionTrackerUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun acquireAndReleaseAreReferenceCountedAndIdempotent() {
        val tracker = SnapshotObstructionTracker()
        assertFalse(tracker.isObstructed)

        val releaseFirst = tracker.acquire()
        val releaseSecond = tracker.acquire()
        assertTrue(tracker.isObstructed)

        releaseFirst()
        releaseFirst()
        assertTrue(tracker.isObstructed)

        releaseSecond()
        assertFalse(tracker.isObstructed)
    }

    @Test
    fun animatedOverlayRemainsObstructedUntilExitCompletes() {
        val tracker = SnapshotObstructionTracker()
        var visible by mutableStateOf(true)

        composeRule.setContent {
            CompositionLocalProvider(LocalSnapshotObstructionTracker provides tracker) {
                AnimatedVisibility(
                    visible = visible,
                    exit = fadeOut(animationSpec = tween(durationMillis = 500)),
                ) {
                    ReportSnapshotObstruction()
                    Box(modifier = Modifier.size(48.dp))
                }
            }
        }

        composeRule.waitForIdle()
        assertTrue(tracker.isObstructed)

        composeRule.mainClock.autoAdvance = false
        visible = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(380L)
        assertTrue(tracker.isObstructed)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse(tracker.isObstructed)
    }

    @Test
    fun readerDockReportsObstructionThroughoutVisibleAndExitLifecycle() {
        val tracker = SnapshotObstructionTracker()
        var visible by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                CompositionLocalProvider(LocalSnapshotObstructionTracker provides tracker) {
                    ReaderDock(
                        visible = visible,
                        currentChapterTitle = "Chapter 1",
                        onProgressChange = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(tracker.isObstructed)

        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()
        assertTrue(tracker.isObstructed)

        composeRule.mainClock.autoAdvance = false
        visible = false
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(120L)
        assertTrue(tracker.isObstructed)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertFalse(tracker.isObstructed)
    }
}
