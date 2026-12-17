package com.dollchestra.aperire.ui.history

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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
class StatsTrendingAllUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun scrubIntent_distinguishesTangentialDialDragFromVerticalPageScroll() {
        val metrics = WreathDialMetrics(
            center = Offset(300f, 300f),
            wreathRadius = 200f,
            innerSafeRadius = 72f,
            sprigSpan = 128f,
            minSprigSpan = 32f,
            labelGap = 28f,
        )
        val outerSlop = 48f

        // 12 点位横向沿环拖拽 -> 拨盘
        assertTrue(
            isWreathDialScrubIntent(
                downOffset = Offset(300f, 100f),
                currentOffset = Offset(340f, 104f),
                metrics = metrics,
                outerSlopPx = outerSlop,
            ),
        )
        // 3 点位纵向沿环拖拽 -> 拨盘（切向为垂直方向）
        assertTrue(
            isWreathDialScrubIntent(
                downOffset = Offset(500f, 300f),
                currentOffset = Offset(496f, 345f),
                metrics = metrics,
                outerSlopPx = outerSlop,
            ),
        )
        // 12 点位纯纵向滑动 -> 让渡给父级 LazyColumn
        assertFalse(
            isWreathDialScrubIntent(
                downOffset = Offset(300f, 100f),
                currentOffset = Offset(302f, 150f),
                metrics = metrics,
                outerSlopPx = outerSlop,
            ),
        )
        // 中心读数圆盘纯纵向滑动 -> 让渡给父级 LazyColumn
        assertFalse(
            isWreathDialScrubIntent(
                downOffset = Offset(300f, 300f),
                currentOffset = Offset(302f, 350f),
                metrics = metrics,
                outerSlopPx = outerSlop,
            ),
        )
        // 环外留白拖拽 -> 不拦截
        assertFalse(
            isWreathDialScrubIntent(
                downOffset = Offset(20f, 300f),
                currentOffset = Offset(60f, 300f),
                metrics = metrics,
                outerSlopPx = outerSlop,
            ),
        )
    }

    @Test
    fun normalizeAngleDeltaRad_wrapsAcrossZeroSeamViaShortestArc() {
        val from23 = hourToCenterAngleRad(23)
        val to0 = hourToCenterAngleRad(0)
        val forwardDelta = normalizeAngleDeltaRad(to0 - from23)
        assertEquals((2.0 * PI / 24.0).toFloat(), forwardDelta, 1e-4f)

        val backwardDelta = normalizeAngleDeltaRad(from23 - to0)
        assertEquals(-(2.0 * PI / 24.0).toFloat(), backwardDelta, 1e-4f)
    }

    @Test
    fun directDragWithoutLongPress_tracksFingerImmediatelyAcrossHours() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialDesc = context.getString(R.string.stats_period_all)
        val summary = buildTestSummary(peakHour = 2)

        composeRule.setContent {
            AperireTheme {
                val hudState = remember { mutableStateOf<HudPillContent?>(null) }
                StatsTrendingAllSection(
                    summary = summary,
                    periodAccent = MaterialTheme.accentColors[ExpressiveAccent.Purple],
                    hudState = hudState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("02:00").assertIsDisplayed()

        val dialNode = composeRule.onNodeWithContentDescription(dialDesc)
        dialNode.performTouchInput {
            val radius = height * 0.34f
            fun pointAtHour(hour: Int): Offset {
                val angle = hourToCenterAngleRad(hour)
                return Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
            }
            // 不经过长按，直接从 06:00 沿花环连续滑到 12:00
            down(pointAtHour(6))
            moveTo(pointAtHour(8))
            moveTo(pointAtHour(10))
            moveTo(pointAtHour(12))
            up()
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("12:00").assertIsDisplayed()
    }

    @Test
    fun rapidTapsAndCenterHubReset_updateSelectedHourImmediately() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialDesc = context.getString(R.string.stats_period_all)
        val summary = buildTestSummary(peakHour = 20)

        composeRule.setContent {
            AperireTheme {
                val hudState = remember { mutableStateOf<HudPillContent?>(null) }
                StatsTrendingAllSection(
                    summary = summary,
                    periodAccent = MaterialTheme.accentColors[ExpressiveAccent.Purple],
                    hudState = hudState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("20:00").assertIsDisplayed()

        val dialNode = composeRule.onNodeWithContentDescription(dialDesc)
        dialNode.performTouchInput {
            val radius = height * 0.34f
            fun pointAtHour(hour: Int): Offset {
                val angle = hourToCenterAngleRad(hour)
                return Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
            }
            click(pointAtHour(3))
            click(pointAtHour(9))
            click(pointAtHour(15))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("15:00").assertIsDisplayed()

        // 点击圆心恢复到峰值小时
        dialNode.performTouchInput {
            click(center)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("20:00").assertIsDisplayed()
    }

    @Test
    fun verticalSwipeOnCenterHub_yieldsToParentLazyColumnScroll() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialDesc = context.getString(R.string.stats_period_all)
        val summary = buildTestSummary(peakHour = 10)
        lateinit var listState: androidx.compose.foundation.lazy.LazyListState

        composeRule.setContent {
            AperireTheme {
                listState = rememberLazyListState()
                val hudState = remember { mutableStateOf<HudPillContent?>(null) }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "dial") {
                        StatsTrendingAllSection(
                            summary = summary,
                            periodAccent = MaterialTheme.accentColors[ExpressiveAccent.Purple],
                            hudState = hudState,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    items(12) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(dialDesc).performTouchInput {
            down(center)
            moveBy(Offset(0f, -240f), delayMillis = 300L)
            up()
        }
        composeRule.waitForIdle()

        assertTrue(
            "Expected parent LazyColumn to scroll vertically when swiping from center hub",
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0,
        )
        composeRule.onNodeWithText("10:00").assertExists()
    }

    private fun buildTestSummary(peakHour: Int): ReadingStatisticsSummary {
        val hourly = MutableList(24) { 10 * STATS_MINUTE_MS }
        hourly[peakHour] = 90 * STATS_MINUTE_MS
        return ReadingStatisticsSummary(
            anchorEpochDay = 20_000L,
            todayEpochDay = 20_000L,
            totalDurationMs = hourly.sum(),
            totalSessions = 24,
            longestStreakDays = 7,
            hourlyDistributionMs = hourly,
        )
    }
}
