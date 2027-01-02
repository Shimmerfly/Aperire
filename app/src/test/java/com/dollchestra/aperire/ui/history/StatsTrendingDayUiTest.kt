package com.dollchestra.aperire.ui.history

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.DayReadingSessionSpan
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import androidx.compose.ui.test.click
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class StatsTrendingDayUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun switchingBetweenEmptyDays_keepsEmptySummaryRevealed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val emptySummaryText = context.getString(R.string.stats_day_track_empty_summary)
        val day1 = 20_000L
        val day2 = day1 - 1L
        val summaryState = mutableStateOf(buildDaySummary(day1, emptyList()))

        composeRule.setContent {
            AperireTheme {
                val bg = MaterialTheme.colorScheme.surfaceContainer
                Box(modifier = Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.TopCenter) {
                    val hudState = remember { mutableStateOf<HudPillContent?>(null) }
                    StatsTrendingDaySection(
                        summary = summaryState.value,
                        periodAccent = MaterialTheme.accentColors[ExpressiveAccent.Coral],
                        hudState = hudState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val emptyNode = composeRule.onNodeWithText(emptySummaryText)
        val initialColors = countDistinctColors(emptyNode.captureToImage().asAndroidBitmap())
        assertTrue("Initial empty day summary should be rendered with visible text", initialColors > 10)

        composeRule.runOnUiThread {
            summaryState.value = buildDaySummary(day2, emptyList())
        }
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.waitForIdle()

        val distinctAfter = countDistinctColors(emptyNode.captureToImage().asAndroidBitmap())
        assertTrue(
            "Expected empty day summary to stay visible after switching to another empty day, distinct=$distinctAfter",
            distinctAfter > 10,
        )
    }

    @Test
    fun switchingToDayWithIdenticalSessions_stillRevealsCanvas() {
        val day1 = 20_000L
        val day2 = day1 - 1L
        val session = DayReadingSessionSpan(
            startMinute = 20 * 60,
            endMinute = 21 * 60,
            durationMinutes = 60,
            startTimeFormatted = "20:00",
            endTimeFormatted = "21:00",
        )
        val summaryState = mutableStateOf(buildDaySummary(day1, listOf(session)))

        composeRule.setContent {
            AperireTheme {
                val bg = MaterialTheme.colorScheme.surfaceContainer
                Box(modifier = Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.TopCenter) {
                    val hudState = remember { mutableStateOf<HudPillContent?>(null) }
                    StatsTrendingDaySection(
                        summary = summaryState.value,
                        periodAccent = MaterialTheme.accentColors[ExpressiveAccent.Coral],
                        hudState = hudState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val canvasNode = composeRule.onNodeWithContentDescription(
            ApplicationProvider.getApplicationContext<Context>().getString(R.string.stats_period_day),
        )
        val initialImage = canvasNode.captureToImage().asAndroidBitmap()
        val bg = initialImage.getPixel(initialImage.width / 2, 10)
        val initialDrawn = countNonBackgroundPixels(initialImage, bg)
        assertTrue("Initial day with session should draw canopy and curtains, drawn=$initialDrawn", initialDrawn > 5_000)

        composeRule.runOnUiThread {
            summaryState.value = buildDaySummary(day2, listOf(session.copy()))
        }
        composeRule.mainClock.advanceTimeBy(4_000L)
        composeRule.waitForIdle()

        val afterDrawn = countNonBackgroundPixels(canvasNode.captureToImage().asAndroidBitmap(), bg)
        assertTrue("Expected curtains and canopy to render after switching day (after=$afterDrawn)", afterDrawn > 5_000)
    }

    @Test
    fun sessionsUpdateOnSameDay_preservesUserSelection() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val day1 = 20_000L
        val morning = DayReadingSessionSpan(9 * 60, 10 * 60, 60, "09:00", "10:00")
        val evening = DayReadingSessionSpan(20 * 60, 21 * 60, 60, "20:00", "21:00")
        val summaryState = mutableStateOf(buildDaySummary(day1, listOf(morning, evening)))
        val hudState = mutableStateOf<HudPillContent?>(null)

        composeRule.setContent {
            AperireTheme {
                StatsTrendingDaySection(
                    summary = summaryState.value,
                    periodAccent = MaterialTheme.accentColors[ExpressiveAccent.Coral],
                    hudState = hudState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(2_000L)
        composeRule.waitForIdle()

        // 1152dp 画布下 20:30 对应的分钟比例约为 855/1440，再换算到 1152dp 像素坐标
        val eveningSpan = evening
        val eveningRatio = (eveningSpan.startMinute + eveningSpan.endMinute) / 2f / 1440f
        val density = context.resources.displayMetrics.density
        val canvasWidthPx = 1152f * density
        val padPx = 16f * density
        val targetX = padPx + eveningRatio * (canvasWidthPx - 2f * padPx)

        composeRule.onNodeWithContentDescription(context.getString(R.string.stats_period_day)).performTouchInput {
            click(Offset(targetX - left, height * 0.5f))
        }
        composeRule.mainClock.advanceTimeBy(1_000L)
        composeRule.waitForIdle()

        val selectedBefore = hudState.value?.text.orEmpty()
        assertTrue("Expected evening session to be selected before refresh, actual=$selectedBefore", selectedBefore.contains("20:00"))

        composeRule.runOnUiThread {
            val lateNight = DayReadingSessionSpan(22 * 60, 23 * 60, 60, "22:00", "23:00")
            summaryState.value = buildDaySummary(day1, listOf(morning, evening, lateNight))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()

        val selectedAfter = hudState.value?.text.orEmpty()
        assertEquals("Session refresh on the same day must not reset cursor selection", selectedBefore, selectedAfter)
    }

    private fun countDistinctColors(bitmap: Bitmap): Int {
        val colors = HashSet<Int>()
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                colors.add(bitmap.getPixel(x, y))
            }
        }
        return colors.size
    }

    private fun countNonBackgroundPixels(bitmap: Bitmap, bg: Int): Int {
        var count = 0
        val topHalf = (bitmap.height * 0.6f).toInt()
        for (y in 0 until topHalf) {
            for (x in 0 until bitmap.width) {
                if (bitmap.getPixel(x, y) != bg) count++
            }
        }
        return count
    }

    private fun buildDaySummary(
        anchorEpochDay: Long,
        sessions: List<DayReadingSessionSpan>,
    ): ReadingStatisticsSummary = ReadingStatisticsSummary(
        anchorEpochDay = anchorEpochDay,
        todayEpochDay = 20_000L,
        todayDurationMs = sessions.sumOf { it.durationMinutes * STATS_MINUTE_MS },
        todaySessions = sessions,
    )
}
