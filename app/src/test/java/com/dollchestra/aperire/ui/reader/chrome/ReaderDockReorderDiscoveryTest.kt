package com.dollchestra.aperire.ui.reader.chrome

import android.os.Looper
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class ReaderDockReorderDiscoveryTest {

    private class TestFrameClock : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            suspendCancellableCoroutine { }
    }

    private lateinit var testScope: CoroutineScope

    @Before
    fun setUp() {
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main + TestFrameClock())
    }

    @After
    fun tearDown() {
        testScope.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun testResolveReorderPeekTargetsSelectsBottomLeftCardAndAlignedDockSlot() {
        assertEquals(8 to 1, resolveReorderPeekTargets(overflowCount = 6, pinnedCount = 4, currentPage = 0))
        assertEquals(12 to 1, resolveReorderPeekTargets(overflowCount = 9, pinnedCount = 4, currentPage = 1))
        assertEquals(4 to 0, resolveReorderPeekTargets(overflowCount = 2, pinnedCount = 1, currentPage = 0))
        assertNull(resolveReorderPeekTargets(overflowCount = 0, pinnedCount = 4, currentPage = 0))
        assertNull(resolveReorderPeekTargets(overflowCount = 6, pinnedCount = 4, currentPage = 1))
    }

    @Test
    fun testDockReorderStateBackfillsCardSlotSizeWhenPanelMountsAfterPinnedDragStart() {
        val actions = ReaderDockAction.entries
        val state = DockReorderState(actions, testScope)
        var panelMounted = false
        state.boundsProvider = { index ->
            when {
                index < 4 -> Rect(Offset(index * 60f, 300f), Size(48f, 48f))
                panelMounted -> Rect(Offset(((index - 4) % 2) * 180f, 100f), Size(168f, 52f))
                else -> null
            }
        }

        state.startDrag(index = 1, localOffset = Offset(24f, 24f), initialLift = 0.4f)
        assertFalse(state.isDraggingFromOverflow)
        assertEquals(1f, state.morph.value, 0.0001f)
        assertEquals(Size(48f, 48f), state.ghostSize())

        panelMounted = true
        testScope.launch(start = CoroutineStart.UNDISPATCHED) {
            state.morph.snapTo(0f)
        }
        assertEquals(Size(168f, 52f), state.ghostSize())
    }

    @Test
    fun testDockReorderStateCompensatesPointerWhenRootExpandsUpwardDuringDrag() {
        val actions = ReaderDockAction.entries
        val state = DockReorderState(actions, testScope)
        var rootTopY = 800f
        state.boundsProvider = { index ->
            if (index < 4) {
                Rect(Offset(index * 60f, 920f - rootTopY), Size(48f, 48f))
            } else {
                Rect(Offset(((index - 4) % 2) * 180f, 20f), Size(168f, 52f))
            }
        }

        state.updateRootOrigin(Offset(0f, rootTopY))
        state.startDrag(index = 1, localOffset = Offset(24f, 24f))
        assertEquals(Offset(84f, 144f), state.currentPointer)
        assertEquals(Offset(84f, 144f), state.ghostCenter())

        rootTopY = 660f
        state.updateRootOrigin(Offset(0f, rootTopY))

        assertEquals(Offset(84f, 284f), state.currentPointer)
        assertEquals(Offset(84f, 284f), state.ghostCenter())
    }

    @Test
    fun testDockReorderStateTracksDraggingFromOverflowAcrossZones() {
        val actions = ReaderDockAction.entries
        val state = DockReorderState(actions, testScope)
        state.boundsProvider = { index ->
            if (index < 4) {
                Rect(Offset(index * 60f, 300f), Size(48f, 48f))
            } else {
                Rect(Offset(((index - 4) % 2) * 180f, ((index - 4) / 2) * 60f), Size(168f, 52f))
            }
        }

        state.startDrag(index = 4, localOffset = Offset(80f, 26f))
        assertTrue(state.isDraggingFromOverflow)

        state.drag(Offset(-56f, 298f))
        assertFalse(state.isDraggingFromOverflow)
    }
}
