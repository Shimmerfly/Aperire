package com.dollchestra.aperire.ui.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.IntSize
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class HistoryCalendarDialogUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleCalendarData(): HistoryCalendarData {
        val decDay = LocalDate.of(2026, 12, 20).toEpochDay()
        val janDay1 = LocalDate.of(2027, 1, 5).toEpochDay()
        val janDay2 = LocalDate.of(2027, 1, 18).toEpochDay()
        return HistoryCalendarData(
            dayDurationsMs = mapOf(
                decDay to 45L * 60_000L,
                janDay1 to 30L * 60_000L,
                janDay2 to 60L * 60_000L,
            ),
            monthSummaries = mapOf(
                YearMonth.of(2026, 12) to HistoryCalendarMonthSummary(activeDays = 1, totalDurationMs = 45L * 60_000L),
                YearMonth.of(2027, 1) to HistoryCalendarMonthSummary(activeDays = 2, totalDurationMs = 90L * 60_000L),
            ),
            months = listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1)),
            earliestDay = decDay,
            latestDay = janDay2,
            minYear = 2026,
            maxYear = 2027,
        )
    }

    @Test
    fun parseHistoryDateInputHandlesCommonFormatsAndRejectsInvalidDates() {
        assertEquals(LocalDate.of(2027, 1, 5), parseHistoryDateInput("2027-01-05"))
        assertEquals(LocalDate.of(2027, 1, 5), parseHistoryDateInput("2027/1/5"))
        assertEquals(LocalDate.of(2027, 1, 5), parseHistoryDateInput("2027.01.05"))
        assertEquals(LocalDate.of(2027, 1, 5), parseHistoryDateInput("20270105"))
        assertNull(parseHistoryDateInput("2027-02-29"))
        assertNull(parseHistoryDateInput("2027-13-01"))
        assertNull(parseHistoryDateInput("2027-01"))
    }

    @Test
    fun clickingRecordedDaySelectsImmediatelyAndEmptyDaysAreNotClickable() {
        val data = sampleCalendarData()
        val today = LocalDate.of(2027, 1, 20)
        val janDay1 = LocalDate.of(2027, 1, 5).toEpochDay()
        val janDay2 = LocalDate.of(2027, 1, 18).toEpochDay()
        var selectedDay: Long? = null

        composeRule.setContent {
            AperireTheme {
                HistoryCalendarDialogCard(
                    calendarData = data,
                    focusedDay = janDay2,
                    today = today,
                    mode = HistoryCalendarMode.Calendar,
                    onModeChange = {},
                    onDismiss = {},
                    onSelectDay = { selectedDay = it },
                )
            }
        }

        composeRule.onNode(hasText("6") and hasClickAction()).assertDoesNotExist()
        assertNull(selectedDay)

        composeRule.onNode(hasText("5") and hasClickAction()).performClick()
        assertEquals(janDay1, selectedDay)
    }

    @Test
    fun switchingModesKeepsCalendarHeightStableAndCompactsTextInputMode() {
        val data = sampleCalendarData()
        val today = LocalDate.of(2027, 1, 20)
        val decDay = LocalDate.of(2026, 12, 20).toEpochDay()
        val janDay2 = LocalDate.of(2027, 1, 18).toEpochDay()
        var mode by mutableStateOf(HistoryCalendarMode.Calendar)
        var measuredSize = IntSize.Zero
        var selectedDay: Long? = null

        composeRule.setContent {
            AperireTheme {
                HistoryCalendarDialogCard(
                    calendarData = data,
                    focusedDay = janDay2,
                    today = today,
                    mode = mode,
                    onModeChange = { mode = it },
                    onDismiss = {},
                    onSelectDay = { selectedDay = it },
                    modifier = Modifier.onSizeChanged { measuredSize = it },
                )
            }
        }
        composeRule.waitForIdle()
        val calendarHeight = measuredSize.height
        assertTrue("Expected positive card dimensions", calendarHeight > 0 && measuredSize.width > 0)

        // Calendar -> MonthPicker: exact same height (no month-grid jump).
        composeRule.onNode(hasContentDescription("Select month", substring = true)).performClick()
        composeRule.waitForIdle()
        assertEquals(HistoryCalendarMode.MonthPicker, mode)
        assertEquals(calendarHeight, measuredSize.height)

        // MonthPicker -> TextInput: dynamically compacts to fit input content without dead whitespace.
        composeRule.onNodeWithContentDescription("Enter date").performClick()
        composeRule.waitForIdle()
        assertEquals(HistoryCalendarMode.TextInput, mode)
        assertTrue(
            "Expected compact text input height (< $calendarHeight), got ${measuredSize.height}",
            measuredSize.height in 1 until calendarHeight,
        )

        // TextInput -> Calendar: cleanly restores exact calendar height.
        composeRule.onNodeWithContentDescription("Choose from calendar").performClick()
        composeRule.waitForIdle()
        assertEquals(HistoryCalendarMode.Calendar, mode)
        assertEquals(calendarHeight, measuredSize.height)

        // Jump to Dec 2026 via MonthPicker and pick recorded day.
        composeRule.onNode(hasContentDescription("Select month", substring = true)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Previous year").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Dec").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(HistoryCalendarMode.Calendar, mode)

        composeRule.onNode(hasText("20") and hasClickAction()).performClick()
        assertEquals(decDay, selectedDay)
    }

    @Test
    fun textInputModeValidatesRecordedDatesAndConfirmsSelection() {
        val data = sampleCalendarData()
        val today = LocalDate.of(2027, 1, 20)
        val decDay = LocalDate.of(2026, 12, 20).toEpochDay()
        val janDay2 = LocalDate.of(2027, 1, 18).toEpochDay()
        var mode by mutableStateOf(HistoryCalendarMode.TextInput)
        var selectedDay: Long? = null

        composeRule.setContent {
            AperireTheme {
                HistoryCalendarDialogCard(
                    calendarData = data,
                    focusedDay = janDay2,
                    today = today,
                    mode = mode,
                    onModeChange = { mode = it },
                    onDismiss = {},
                    onSelectDay = { selectedDay = it },
                )
            }
        }

        // Prefilled with focused recorded day -> OK enabled.
        composeRule.onNodeWithText("OK").assertIsEnabled()

        // Clear and type an unrecorded date -> shows error and disables OK.
        composeRule.onNodeWithContentDescription("Clear").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("2027-01-06")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No reading record on this date").assertIsDisplayed()
        composeRule.onNodeWithText("OK").assertIsNotEnabled()

        // Clear and type a compact recorded date -> enables OK and jumps on click.
        composeRule.onNodeWithContentDescription("Clear").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("20261220")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("OK").assertIsEnabled().performClick()
        assertEquals(decDay, selectedDay)
    }

    @Test
    fun jumpLatestButtonAppearsWhenFocusedOnOlderDayAndJumpsToLatest() {
        val data = sampleCalendarData()
        val today = LocalDate.of(2027, 1, 20)
        val decDay = LocalDate.of(2026, 12, 20).toEpochDay()
        val janDay2 = LocalDate.of(2027, 1, 18).toEpochDay()
        var selectedDay: Long? = null

        composeRule.setContent {
            AperireTheme {
                HistoryCalendarDialogCard(
                    calendarData = data,
                    focusedDay = decDay,
                    today = today,
                    mode = HistoryCalendarMode.Calendar,
                    onModeChange = {},
                    onDismiss = {},
                    onSelectDay = { selectedDay = it },
                )
            }
        }

        composeRule.onNodeWithText("Latest").assertIsDisplayed().performClick()
        assertEquals(janDay2, selectedDay)
    }
}
