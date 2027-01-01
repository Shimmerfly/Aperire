package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalMaterial3Api::class)
class AperireScaffoldTest {

    private class FakePinnedScrollBehavior(
        override val state: TopAppBarState = TopAppBarState(
            initialHeightOffsetLimit = -Float.MAX_VALUE,
            initialHeightOffset = 0f,
            initialContentOffset = 0f,
        ),
        private val onPostFlingDriftY: Float = 0f,
    ) : TopAppBarScrollBehavior {
        override val isPinned: Boolean = true
        override val snapAnimationSpec: AnimationSpec<Float>? = null
        override val flingAnimationSpec: DecayAnimationSpec<Float>? = null

        override val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y == 0f && available.y > 0f) {
                    state.contentOffset = 0f
                } else {
                    state.contentOffset += consumed.y
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                state.contentOffset += onPostFlingDriftY
                return Velocity.Zero
            }
        }
    }

    @Test
    fun testPullToRefreshPositivePostScrollDoesNotCreatePositiveDebt() {
        val behavior = FakePinnedScrollBehavior()
        val connection = behavior.clampedNestedScrollConnection()

        // 模拟 PullToRefreshBox 在顶部消费向下拖拽偏移（consumed.y > 0）
        connection.onPostScroll(
            consumed = Offset(0f, 320f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput,
        )
        assertEquals(0f, behavior.state.contentOffset, 0.001f)

        // 松手刷新后立刻向上滑动，顶缘偏移应零延迟生效而非先抵消正偏移欠债
        connection.onPostScroll(
            consumed = Offset(0f, -40f),
            available = Offset.Zero,
            source = NestedScrollSource.UserInput,
        )
        assertEquals(-40f, behavior.state.contentOffset, 0.001f)
    }

    @Test
    fun testScrollDownThenPullToRefreshAndCancelPreservesZeroOffset() {
        val behavior = FakePinnedScrollBehavior()
        val connection = behavior.clampedNestedScrollConnection()

        connection.onPostScroll(Offset(0f, -200f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-200f, behavior.state.contentOffset, 0.001f)

        connection.onPostScroll(Offset(0f, 200f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(0f, behavior.state.contentOffset, 0.001f)

        connection.onPostScroll(Offset(0f, 300f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(0f, behavior.state.contentOffset, 0.001f)

        // 模拟拉出一半后上推取消刷新（由 PullToRefreshBox 在 onPreScroll 消费，内层列表零位移）
        connection.onPostScroll(Offset.Zero, Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(0f, behavior.state.contentOffset, 0.001f)

        connection.onPostScroll(Offset(0f, -20f), Offset.Zero, NestedScrollSource.UserInput)
        assertEquals(-20f, behavior.state.contentOffset, 0.001f)
    }

    @Test
    fun testPostFlingPositiveDriftIsClampedToZero() = runTest {
        val behavior = FakePinnedScrollBehavior(onPostFlingDriftY = 120f)
        val connection = behavior.clampedNestedScrollConnection()

        connection.onPostFling(Velocity(0f, 500f), Velocity.Zero)
        assertEquals(0f, behavior.state.contentOffset, 0.001f)
    }
}
