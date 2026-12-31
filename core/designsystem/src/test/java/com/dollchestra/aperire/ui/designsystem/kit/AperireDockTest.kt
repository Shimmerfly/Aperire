package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AperireDockTest {

    @Test
    fun resolveBottomOffset_unifiesGestureHiddenPillThreeButtonAndIme() {
        assertEquals(
            36.dp,
            AperireDockMetrics.resolveBottomOffset(
                navigationBarBottom = 24.dp,
                mandatoryGesturesBottom = 32.dp,
            ),
        )
        assertEquals(
            28.dp,
            AperireDockMetrics.resolveBottomOffset(
                navigationBarBottom = 0.dp,
                mandatoryGesturesBottom = 28.dp,
            ),
        )
        assertEquals(
            60.dp,
            AperireDockMetrics.resolveBottomOffset(
                navigationBarBottom = 48.dp,
                mandatoryGesturesBottom = 48.dp,
            ),
        )
        assertEquals(
            312.dp,
            AperireDockMetrics.resolveBottomOffset(
                navigationBarBottom = 24.dp,
                mandatoryGesturesBottom = 32.dp,
                imeBottom = 300.dp,
            ),
        )
        assertEquals(
            12.dp,
            AperireDockMetrics.resolveBottomOffset(
                navigationBarBottom = 0.dp,
                mandatoryGesturesBottom = 0.dp,
            ),
        )
        assertEquals(
            108,
            AperireDockMetrics.resolveBottomOffsetPx(
                navigationBarBottomPx = 72,
                mandatoryGesturesBottomPx = 96,
                bottomMarginPx = 36,
            ),
        )
    }

    @Test
    fun autoHideState_hidesOnDownScrollPastThresholdAndWakesOnUpScroll() {
        val state = AperireDockAutoHideState(hideThresholdPx = 72f, showThresholdPx = 36f)
        val connection = state.nestedScrollConnection

        connection.onPostScroll(Offset(0f, -40f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(state.isHidden)

        connection.onPostScroll(Offset(0f, -32f), Offset.Zero, NestedScrollSource.UserInput)
        assertTrue(state.isHidden)

        connection.onPostScroll(Offset(0f, 20f), Offset.Zero, NestedScrollSource.UserInput)
        assertTrue(state.isHidden)

        connection.onPostScroll(Offset(0f, 16f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(state.isHidden)
    }

    @Test
    fun autoHideState_resetsOppositeAccumulationAndClearsAfterFling() = runTest {
        val state = AperireDockAutoHideState(hideThresholdPx = 72f, showThresholdPx = 36f)
        val connection = state.nestedScrollConnection

        connection.onPostScroll(Offset(0f, -50f), Offset.Zero, NestedScrollSource.UserInput)
        connection.onPostScroll(Offset(0f, 10f), Offset.Zero, NestedScrollSource.UserInput)
        connection.onPostScroll(Offset(0f, -50f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(state.isHidden)

        connection.onPostFling(Velocity.Zero, Velocity.Zero)
        connection.onPostScroll(Offset(0f, -50f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(state.isHidden)
    }

    @Test
    fun autoHideState_ignoresHorizontalAndBottomOverscrollButWakesOnTopOverscroll() {
        val state = AperireDockAutoHideState(hideThresholdPx = 72f, showThresholdPx = 36f)
        val connection = state.nestedScrollConnection

        connection.onPostScroll(Offset(120f, -80f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(state.isHidden)

        connection.onPostScroll(Offset.Zero, Offset(0f, -150f), NestedScrollSource.UserInput)
        assertFalse(state.isHidden)

        connection.onPostScroll(Offset(0f, -80f), Offset.Zero, NestedScrollSource.UserInput)
        assertTrue(state.isHidden)

        connection.onPostScroll(Offset.Zero, Offset(0f, 40f), NestedScrollSource.UserInput)
        assertFalse(state.isHidden)
    }

    @Test
    fun autoHideState_lockedVisibleForcesShowAndBlocksHide() {
        val state = AperireDockAutoHideState(hideThresholdPx = 72f, showThresholdPx = 36f)
        val connection = state.nestedScrollConnection

        connection.onPostScroll(Offset(0f, -80f), Offset.Zero, NestedScrollSource.UserInput)
        assertTrue(state.isHidden)

        state.setLockedVisible(true)
        assertFalse(state.isHidden)

        connection.onPostScroll(Offset(0f, -160f), Offset.Zero, NestedScrollSource.UserInput)
        assertFalse(state.isHidden)

        state.setLockedVisible(false)
        connection.onPostScroll(Offset(0f, -80f), Offset.Zero, NestedScrollSource.UserInput)
        assertTrue(state.isHidden)
    }
}
