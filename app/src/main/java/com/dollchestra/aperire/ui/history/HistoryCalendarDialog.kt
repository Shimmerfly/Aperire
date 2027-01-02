package com.dollchestra.aperire.ui.history

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.BloomStage
import com.dollchestra.aperire.domain.library.ReadingDayCluster
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.components.currentJavaLocale
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import com.dollchestra.aperire.ui.components.rememberDayOfWeekNames
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireIconButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireTextField
import com.dollchestra.aperire.ui.designsystem.kit.AperireTextFieldOptions
import com.dollchestra.aperire.ui.designsystem.kit.timeOfDayPair
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DialogShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.hapticClick
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import kotlinx.coroutines.launch

private const val DAYS_PER_WEEK = 7
private const val FIXED_WEEK_ROWS = 6
private const val MONTHS_PER_YEAR = 12
private const val MONTH_GRID_COLUMNS = 3
private const val PICKER_TRANSITION_SCALE = 0.96f
private const val MAX_DATE_INPUT_LENGTH = 12
private const val COMPACT_DATE_DIGITS = 8
private const val ISO_DATE_LENGTH = 10
private const val MAX_DAY_INDICATOR_DOTS = 3
private const val SPROUT_INTENSITY_ALPHA = 0.44f
private const val BUD_INTENSITY_ALPHA = 0.64f
private const val FULL_BLOOM_INTENSITY_ALPHA = 0.82f
private const val MILESTONE_INTENSITY_ALPHA = 0.94f
private const val DATE_INPUT_PLACEHOLDER = "YYYY-MM-DD"

private val DateInputRegex = Regex("""^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})日?$""")
private val DateInputKeyboardOptions = KeyboardOptions(
    keyboardType = KeyboardType.Number,
    imeAction = ImeAction.Done,
)

private object HistoryCalendarDefaults {
    val DialogHorizontalMargin = 24.dp
    val DialogMaxWidth = 340.dp
    val DialogTonalElevation = 6.dp
    val NavBarHeight = 48.dp
    val WeekdayHeaderHeight = 20.dp
    val WeekdayToGridSpacing = 8.dp
    val DayRowHeight = 40.dp
    val DayRowSpacing = 4.dp
    val DayGridHeight = DayRowHeight * FIXED_WEEK_ROWS + DayRowSpacing * (FIXED_WEEK_ROWS - 1)
    val CalendarBodyHeight = WeekdayHeaderHeight + WeekdayToGridSpacing + DayGridHeight
    val FooterHeight = 56.dp
    val DayCellSize = 38.dp
    val ActivityDotSize = 3.dp
    val ActivityDotSpacing = 2.dp
    val MonthTileHeight = 56.dp
    val MonthTileCorner = 16.dp
    val MonthGridSpacing = 8.dp
    val NavButtonSize = 36.dp
}

internal enum class HistoryCalendarMode {
    Calendar,
    MonthPicker,
    TextInput,
}

@Immutable
internal data class HistoryCalendarMonthSummary(
    val activeDays: Int,
    val totalDurationMs: Long,
)

@Immutable
internal data class HistoryCalendarDayMeta(
    val timeOfDay: ReadingTimeOfDay,
    val intensityAlpha: Float,
    val indicatorCount: Int,
)

@Immutable
internal data class HistoryCalendarData(
    val dayDurationsMs: Map<Long, Long>,
    val dayMeta: Map<Long, HistoryCalendarDayMeta> = emptyMap(),
    val monthSummaries: Map<YearMonth, HistoryCalendarMonthSummary>,
    val months: List<YearMonth>,
    val earliestDay: Long?,
    val latestDay: Long?,
    val minYear: Int,
    val maxYear: Int,
)

internal fun parseHistoryDateInput(raw: String): LocalDate? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val digitsOnly = trimmed.all(Char::isDigit)
    return try {
        if (digitsOnly && trimmed.length == COMPACT_DATE_DIGITS) {
            val year = trimmed.substring(0, 4).toInt()
            val month = trimmed.substring(4, 6).toInt()
            val day = trimmed.substring(6, 8).toInt()
            LocalDate.of(year, month, day)
        } else {
            val match = DateInputRegex.matchEntire(trimmed) ?: return null
            val year = match.groupValues[1].toInt()
            val month = match.groupValues[2].toInt()
            val day = match.groupValues[3].toInt()
            LocalDate.of(year, month, day)
        }
    } catch (_: NumberFormatException) {
        null
    } catch (_: DateTimeException) {
        null
    }
}

internal fun buildHistoryCalendarData(
    timeline: List<ReadingDayCluster>,
    focusedDay: Long?,
    today: LocalDate = LocalDate.now(),
): HistoryCalendarData {
    val dayDurations = LinkedHashMap<Long, Long>(timeline.size)
    val dayMeta = LinkedHashMap<Long, HistoryCalendarDayMeta>(timeline.size)
    val monthActiveDays = HashMap<YearMonth, Int>()
    val monthDurations = HashMap<YearMonth, Long>()

    var earliestDay: Long? = null
    var latestDay: Long? = null
    var earliestMonth: YearMonth? = null
    var latestMonth: YearMonth? = null

    for (cluster in timeline) {
        if (cluster.nodes.isEmpty()) continue
        dayDurations[cluster.dateEpochDay] = cluster.totalDurationMs
        val leadTime = cluster.nodes.first().timeOfDay
        val peakStage = cluster.nodes.maxByOrNull { it.bloomStage.ordinal }?.bloomStage ?: BloomStage.Sprout
        dayMeta[cluster.dateEpochDay] = HistoryCalendarDayMeta(
            timeOfDay = leadTime,
            intensityAlpha = when (peakStage) {
                BloomStage.Sprout -> SPROUT_INTENSITY_ALPHA
                BloomStage.Bud -> BUD_INTENSITY_ALPHA
                BloomStage.FullBloom -> FULL_BLOOM_INTENSITY_ALPHA
                BloomStage.GoldenMilestone -> MILESTONE_INTENSITY_ALPHA
            },
            indicatorCount = cluster.nodes.size.coerceIn(1, MAX_DAY_INDICATOR_DOTS),
        )
        if (earliestDay == null || cluster.dateEpochDay < earliestDay) earliestDay = cluster.dateEpochDay
        if (latestDay == null || cluster.dateEpochDay > latestDay) latestDay = cluster.dateEpochDay
        val ym = YearMonth.from(LocalDate.ofEpochDay(cluster.dateEpochDay))
        monthActiveDays[ym] = (monthActiveDays[ym] ?: 0) + 1
        monthDurations[ym] = (monthDurations[ym] ?: 0L) + cluster.totalDurationMs
        if (earliestMonth == null || ym.isBefore(earliestMonth)) earliestMonth = ym
        if (latestMonth == null || ym.isAfter(latestMonth)) latestMonth = ym
    }

    val todayMonth = YearMonth.from(today)
    val focusedMonth = focusedDay?.let { YearMonth.from(LocalDate.ofEpochDay(it)) }
    val minMonth = listOfNotNull(earliestMonth, focusedMonth, todayMonth).min()
    val maxMonth = listOfNotNull(latestMonth, focusedMonth, todayMonth).max()

    val months = buildList {
        var cursor = minMonth
        while (!cursor.isAfter(maxMonth)) {
            add(cursor)
            cursor = cursor.plusMonths(1)
        }
    }

    val summaries = monthActiveDays.mapValues { (ym, count) ->
        HistoryCalendarMonthSummary(
            activeDays = count,
            totalDurationMs = monthDurations[ym] ?: 0L,
        )
    }

    return HistoryCalendarData(
        dayDurationsMs = dayDurations,
        dayMeta = dayMeta,
        monthSummaries = summaries,
        months = months,
        earliestDay = earliestDay,
        latestDay = latestDay,
        minYear = minMonth.year,
        maxYear = maxMonth.year,
    )
}

@Composable
internal fun HistoryCalendarDialog(
    timeline: List<ReadingDayCluster>,
    focusedDay: Long?,
    onDismiss: () -> Unit,
    onSelectDay: (Long) -> Unit,
    today: LocalDate = remember { LocalDate.now() },
) {
    val calendarData = remember(timeline, focusedDay, today) {
        buildHistoryCalendarData(
            timeline = timeline,
            focusedDay = focusedDay,
            today = today,
        )
    }
    var mode by remember { mutableStateOf(HistoryCalendarMode.Calendar) }

    val handleBackOrDismiss: () -> Unit = {
        if (mode == HistoryCalendarMode.MonthPicker) {
            mode = HistoryCalendarMode.Calendar
        } else {
            onDismiss()
        }
    }

    // Keep the Dialog window full-screen without framework resizing so IME transitions and
    // dynamic card height changes remain independent, preventing window-vs-Compose jitter.
    Dialog(
        onDismissRequest = handleBackOrDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                HistoryCalendarDialogCard(
                    calendarData = calendarData,
                    focusedDay = focusedDay,
                    today = today,
                    mode = mode,
                    onModeChange = { mode = it },
                    onDismiss = onDismiss,
                    onSelectDay = onSelectDay,
                )
            }
        }
    }
}

// region 1. 弹窗卡片主体与导航栏

@Composable
internal fun HistoryCalendarDialogCard(
    calendarData: HistoryCalendarData,
    focusedDay: Long?,
    today: LocalDate,
    mode: HistoryCalendarMode,
    onModeChange: (HistoryCalendarMode) -> Unit,
    onDismiss: () -> Unit,
    onSelectDay: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val locale = currentJavaLocale
    val firstDayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val weekdayHeaders = rememberDayOfWeekNames(JavaTextStyle.NARROW, firstDayOfWeek = firstDayOfWeek)
    val yearMonthFormatter = rememberDateFormatter("yMMMM")
    val shortMonthFormatter = rememberDateFormatter("MMM")
    val daySummaryFormatter = rememberDateFormatter("MMMd")

    val initialAnchorDay = remember(focusedDay, calendarData.latestDay, today) {
        focusedDay?.takeIf(calendarData.dayDurationsMs::containsKey) ?: calendarData.latestDay
    }
    val initialMonth = remember(initialAnchorDay, today) {
        if (initialAnchorDay != null) YearMonth.from(LocalDate.ofEpochDay(initialAnchorDay)) else YearMonth.from(today)
    }
    val initialPage = remember(calendarData.months, initialMonth) {
        calendarData.months.indexOf(initialMonth).coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { calendarData.months.size },
    )
    val displayedMonth = calendarData.months[pagerState.currentPage.coerceIn(0, calendarData.months.lastIndex)]
    var pickerYear by remember(displayedMonth.year, mode) {
        mutableIntStateOf(displayedMonth.year)
    }

    val initialInputText = remember(initialAnchorDay) {
        initialAnchorDay?.let { LocalDate.ofEpochDay(it).toString() }.orEmpty()
    }
    val inputTextState = rememberTextFieldState(initialText = initialInputText)
    var failedSubmitText by remember(mode) { mutableStateOf<String?>(null) }

    val currentInputText = inputTextState.text.toString()
    val parsedInputDate = parseHistoryDateInput(currentInputText)
    val matchedInputEpochDay = parsedInputDate?.toEpochDay()?.takeIf(calendarData.dayDurationsMs::containsKey)

    val hideKeyboardAndSelect: (Long) -> Unit = { epochDay ->
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        haptics.click()
        onSelectDay(epochDay)
    }
    val submitInputDate: () -> Unit = {
        val target = matchedInputEpochDay
        if (target != null) {
            hideKeyboardAndSelect(target)
        } else {
            failedSubmitText = currentInputText
        }
    }

    val latestDay = calendarData.latestDay
    val showJumpLatest = latestDay != null && (
        latestDay != focusedDay || YearMonth.from(LocalDate.ofEpochDay(latestDay)) != displayedMonth
        )
    val isTextInputMode = mode == HistoryCalendarMode.TextInput

    Surface(
        shape = DialogShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = HistoryCalendarDefaults.DialogTonalElevation,
        modifier = modifier
            .padding(horizontal = HistoryCalendarDefaults.DialogHorizontalMargin)
            .widthIn(max = HistoryCalendarDefaults.DialogMaxWidth)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            CalendarDialogHeader(
                displayedMonth = displayedMonth,
                summary = calendarData.monthSummaries[displayedMonth],
                isTextInputMode = isTextInputMode,
                onToggleInputMode = {
                    if (isTextInputMode) {
                        focusManager.clearFocus(force = true)
                        keyboardController?.hide()
                        onModeChange(HistoryCalendarMode.Calendar)
                    } else {
                        onModeChange(HistoryCalendarMode.TextInput)
                    }
                },
            )

            // Dynamic height via non-bouncy SizeTransform stays smooth because the full-screen
            // Dialog window never resizes during IME or mode transitions.
            AnimatedContent(
                targetState = isTextInputMode,
                transitionSpec = {
                    val enter = fadeIn(MotionTokens.SmoothPlacementFloat)
                    val exit = fadeOut(MotionTokens.SnappyPlacementFloat)
                    (enter togetherWith exit) using SizeTransform(clip = true) { _, _ ->
                        MotionTokens.SmoothPlacementIntSize
                    }
                },
                label = "history_calendar_input_mode",
                modifier = Modifier.fillMaxWidth(),
            ) { inputMode ->
                if (inputMode) {
                    DateTextInputPanel(
                        state = inputTextState,
                        calendarData = calendarData,
                        parsedDate = parsedInputDate,
                        matchedEpochDay = matchedInputEpochDay,
                        hasFailedSubmit = failedSubmitText == currentInputText,
                        daySummaryFormatter = daySummaryFormatter,
                        onSubmit = submitInputDate,
                    )
                } else {
                    val isMonthPickerOpen = mode == HistoryCalendarMode.MonthPicker
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CalendarNavigationBar(
                            displayedMonth = displayedMonth,
                            pickerYear = pickerYear,
                            isMonthPickerOpen = isMonthPickerOpen,
                            canStepPrev = if (isMonthPickerOpen) {
                                pickerYear > calendarData.minYear
                            } else {
                                pagerState.currentPage > 0
                            },
                            canStepNext = if (isMonthPickerOpen) {
                                pickerYear < calendarData.maxYear
                            } else {
                                pagerState.currentPage < calendarData.months.lastIndex
                            },
                            yearMonthLabel = yearMonthFormatter.format(displayedMonth.atDay(1)),
                            onToggleMonthPicker = {
                                onModeChange(
                                    if (isMonthPickerOpen) HistoryCalendarMode.Calendar else HistoryCalendarMode.MonthPicker,
                                )
                            },
                            onStepPrev = {
                                if (isMonthPickerOpen) {
                                    pickerYear = (pickerYear - 1).coerceAtLeast(calendarData.minYear)
                                } else if (pagerState.currentPage > 0) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(
                                            page = pagerState.currentPage - 1,
                                            animationSpec = MotionTokens.SmoothPlacementFloat,
                                        )
                                    }
                                }
                            },
                            onStepNext = {
                                if (isMonthPickerOpen) {
                                    pickerYear = (pickerYear + 1).coerceAtMost(calendarData.maxYear)
                                } else if (pagerState.currentPage < calendarData.months.lastIndex) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(
                                            page = pagerState.currentPage + 1,
                                            animationSpec = MotionTokens.SmoothPlacementFloat,
                                        )
                                    }
                                }
                            },
                        )

                        AnimatedContent(
                            targetState = isMonthPickerOpen,
                            transitionSpec = {
                                val enter = fadeIn(MotionTokens.SmoothPlacementFloat) +
                                    scaleIn(
                                        initialScale = PICKER_TRANSITION_SCALE,
                                        animationSpec = MotionTokens.SmoothPlacementFloat,
                                    )
                                val exit = fadeOut(MotionTokens.SnappyPlacementFloat) +
                                    scaleOut(
                                        targetScale = PICKER_TRANSITION_SCALE,
                                        animationSpec = MotionTokens.SnappyPlacementFloat,
                                    )
                                (enter togetherWith exit).using(null)
                            },
                            label = "history_calendar_body_mode",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(HistoryCalendarDefaults.CalendarBodyHeight),
                        ) { pickerOpen ->
                            if (pickerOpen) {
                                MonthYearPickerGrid(
                                    year = pickerYear,
                                    selectedMonth = displayedMonth,
                                    calendarData = calendarData,
                                    shortMonthFormatter = shortMonthFormatter,
                                    onSelectMonth = { targetMonth ->
                                        val targetPage = calendarData.months.indexOf(targetMonth)
                                        if (targetPage >= 0) {
                                            coroutineScope.launch {
                                                pagerState.scrollToPage(targetPage)
                                            }
                                        }
                                        onModeChange(HistoryCalendarMode.Calendar)
                                    },
                                )
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    WeekdayHeaderRow(
                                        weekdayHeaders = weekdayHeaders,
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                                    Spacer(modifier = Modifier.height(HistoryCalendarDefaults.WeekdayToGridSpacing))
                                    HorizontalPager(
                                        state = pagerState,
                                        beyondViewportPageCount = 1,
                                        key = { index -> calendarData.months[index].toString() },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(HistoryCalendarDefaults.DayGridHeight),
                                    ) { page ->
                                        MonthDaysGrid(
                                            month = calendarData.months[page],
                                            firstDayOfWeek = firstDayOfWeek,
                                            today = today,
                                            focusedDay = focusedDay,
                                            dayDurationsMs = calendarData.dayDurationsMs,
                                            dayMeta = calendarData.dayMeta,
                                            daySummaryFormatter = daySummaryFormatter,
                                            onSelectDay = hideKeyboardAndSelect,
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            CalendarDialogFooter(
                showJumpLatest = showJumpLatest,
                showConfirm = isTextInputMode,
                confirmEnabled = matchedInputEpochDay != null,
                onJumpLatest = {
                    if (latestDay != null) hideKeyboardAndSelect(latestDay)
                },
                onConfirm = submitInputDate,
                onDismiss = {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun CalendarDialogHeader(
    displayedMonth: YearMonth,
    summary: HistoryCalendarMonthSummary?,
    isTextInputMode: Boolean,
    onToggleInputMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasActiveDays = summary != null && summary.activeDays > 0
    val summaryText = if (hasActiveDays) {
        val daysLabel = pluralStringResource(
            R.plurals.history_calendar_month_active_days,
            summary.activeDays,
            summary.activeDays,
        )
        if (summary.totalDurationMs > 0L) {
            stringResource(
                R.string.history_calendar_month_summary,
                daysLabel,
                formatReadingDuration(summary.totalDurationMs),
            )
        } else {
            daysLabel
        }
    } else {
        stringResource(R.string.history_calendar_month_empty)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 6.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = stringResource(R.string.history_calendar_open),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AnimatedContent(
                targetState = Triple(displayedMonth, summaryText, hasActiveDays),
                transitionSpec = {
                    (fadeIn(MotionTokens.SnappyPlacementFloat) togetherWith fadeOut(MotionTokens.SnappyPlacementFloat))
                        .using(null)
                },
                label = "history_calendar_header_summary",
            ) { (_, text, active) ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        AperireIconButton(
            onClick = onToggleInputMode,
            modifier = Modifier.size(HistoryCalendarDefaults.NavButtonSize),
        ) {
            Icon(
                imageVector = if (isTextInputMode) AperireIcons.CalendarMonth else AperireIcons.Edit,
                contentDescription = stringResource(
                    if (isTextInputMode) {
                        R.string.history_calendar_switch_to_calendar
                    } else {
                        R.string.history_calendar_switch_to_input
                    },
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun CalendarNavigationBar(
    displayedMonth: YearMonth,
    pickerYear: Int,
    isMonthPickerOpen: Boolean,
    canStepPrev: Boolean,
    canStepNext: Boolean,
    yearMonthLabel: String,
    onToggleMonthPicker: () -> Unit,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (isMonthPickerOpen) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "history_calendar_chevron",
    )
    val toggleDesc = stringResource(R.string.history_calendar_jump_month)
    val selectorLabel = if (isMonthPickerOpen) pickerYear.toString() else yearMonthLabel
    val prevDesc = stringResource(
        if (isMonthPickerOpen) R.string.history_calendar_prev_year else R.string.history_calendar_prev_month,
    )
    val nextDesc = stringResource(
        if (isMonthPickerOpen) R.string.history_calendar_next_year else R.string.history_calendar_next_month,
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(HistoryCalendarDefaults.NavBarHeight)
            .padding(horizontal = 12.dp),
    ) {
        Surface(
            shape = PillShape,
            color = if (isMonthPickerOpen) colorScheme.secondaryContainer else Color.Transparent,
            modifier = Modifier
                .clip(PillShape)
                .semantics {
                    role = Role.Button
                    contentDescription = "$toggleDesc ($displayedMonth)"
                }
                .clickable(onClick = hapticClick(onToggleMonthPicker)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Text(
                    text = selectorLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = if (isMonthPickerOpen) colorScheme.onSecondaryContainer else colorScheme.onSurface,
                    maxLines = 1,
                )
                Icon(
                    imageVector = AperireIcons.ArrowDropDown,
                    contentDescription = null,
                    tint = if (isMonthPickerOpen) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            AperireIconButton(
                onClick = onStepPrev,
                enabled = canStepPrev,
                modifier = Modifier.size(HistoryCalendarDefaults.NavButtonSize),
            ) {
                Icon(
                    imageVector = AperireIcons.KeyboardArrowLeft,
                    contentDescription = prevDesc,
                    modifier = Modifier.size(20.dp),
                )
            }
            AperireIconButton(
                onClick = onStepNext,
                enabled = canStepNext,
                modifier = Modifier.size(HistoryCalendarDefaults.NavButtonSize),
            ) {
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = nextDesc,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

// endregion

// region 2. 手动日期输入面板

@Composable
private fun DateTextInputPanel(
    state: TextFieldState,
    calendarData: HistoryCalendarData,
    parsedDate: LocalDate?,
    matchedEpochDay: Long?,
    hasFailedSubmit: Boolean,
    daySummaryFormatter: DateTimeFormatter,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val rawText = state.text.toString()
    val trimmed = rawText.trim()
    val isInvalidFormat = trimmed.isNotEmpty() && parsedDate == null && (
        hasFailedSubmit ||
            trimmed.length >= ISO_DATE_LENGTH ||
            (trimmed.all(Char::isDigit) && trimmed.length >= COMPACT_DATE_DIGITS)
        )
    val isUnrecordedDate = parsedDate != null && matchedEpochDay == null
    val matchedDurationMs = matchedEpochDay?.let(calendarData.dayDurationsMs::get)

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: IllegalStateException) {
        }
    }

    val supportingMessage = when {
        isUnrecordedDate -> stringResource(R.string.history_calendar_input_no_record)
        isInvalidFormat -> stringResource(R.string.history_calendar_input_format_error)
        else -> DATE_INPUT_PLACEHOLDER
    }
    val rangeText = formatRecordedRangeText(calendarData.earliestDay, calendarData.latestDay)
    val currentMatchedPreview = if (parsedDate != null && matchedDurationMs != null) {
        MatchedDatePreview(date = parsedDate, durationMs = matchedDurationMs)
    } else {
        null
    }
    // Keep the last matched preview rendered while AnimatedVisibility exits so height shrinks smoothly instead of snapping to 0.
    var lastMatchedPreview by remember { mutableStateOf(currentMatchedPreview) }
    SideEffect {
        if (currentMatchedPreview != null) {
            lastMatchedPreview = currentMatchedPreview
        }
    }
    val displayPreview = currentMatchedPreview ?: lastMatchedPreview

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        AperireTextField(
            state = state,
            label = stringResource(R.string.history_calendar_input_label),
            placeholder = DATE_INPUT_PLACEHOLDER,
            supportingText = supportingMessage,
            isError = isInvalidFormat || isUnrecordedDate,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = DateInputKeyboardOptions,
            onKeyboardAction = { onSubmit() },
            options = AperireTextFieldOptions(
                inputTransformation = DateInputTransformation,
                fieldModifier = Modifier.focusRequester(focusRequester),
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        // Include the 10.dp top gap inside AnimatedVisibility rather than Column Arrangement.spacedBy,
        // avoiding an abrupt extra gap jump when the exiting child leaves composition.
        AnimatedVisibility(
            visible = currentMatchedPreview != null,
            enter = MotionTokens.verticalExpandEnter(),
            exit = MotionTokens.verticalExpandExit(),
        ) {
            if (displayPreview != null) {
                MatchedDatePreviewCard(
                    date = displayPreview.date,
                    durationMs = displayPreview.durationMs,
                    daySummaryFormatter = daySummaryFormatter,
                    enabled = currentMatchedPreview != null,
                    onClick = onSubmit,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        if (rangeText != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = rangeText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Immutable
private data class MatchedDatePreview(
    val date: LocalDate,
    val durationMs: Long,
)

private val DateInputTransformation = InputTransformation {
    val filtered = asCharSequence()
        .filter { it.isDigit() || it == '-' || it == '/' || it == '.' }
        .take(MAX_DATE_INPUT_LENGTH)
        .toString()
    if (filtered != asCharSequence().toString()) {
        replace(0, length, filtered)
    }
}

@Composable
private fun formatRecordedRangeText(earliestDay: Long?, latestDay: Long?): String? {
    if (earliestDay == null || latestDay == null) return null
    return stringResource(
        R.string.history_calendar_input_range,
        LocalDate.ofEpochDay(earliestDay).toString(),
        LocalDate.ofEpochDay(latestDay).toString(),
    )
}

@Composable
private fun MatchedDatePreviewCard(
    date: LocalDate,
    durationMs: Long,
    daySummaryFormatter: DateTimeFormatter,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dateLabel = daySummaryFormatter.format(date)
    val previewText = if (durationMs > 0L) {
        stringResource(R.string.history_calendar_day_summary, dateLabel, formatReadingDuration(durationMs))
    } else {
        dateLabel
    }
    Surface(
        shape = ExpressiveShapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = modifier
            .fillMaxWidth()
            .clip(ExpressiveShapes.medium)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = AperireIcons.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = previewText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// endregion

// region 3. 月历网格与年月快速选择网格

@Composable
private fun WeekdayHeaderRow(
    weekdayHeaders: List<String>,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(HistoryCalendarDefaults.WeekdayHeaderHeight),
    ) {
        weekdayHeaders.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthDaysGrid(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
    today: LocalDate,
    focusedDay: Long?,
    dayDurationsMs: Map<Long, Long>,
    dayMeta: Map<Long, HistoryCalendarDayMeta>,
    daySummaryFormatter: DateTimeFormatter,
    onSelectDay: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridStart = remember(month, firstDayOfWeek) {
        month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    }
    val lastDayOfWeek = remember(firstDayOfWeek) { firstDayOfWeek.plus(6L) }
    val weekCount = remember(month, gridStart, lastDayOfWeek) {
        val gridEnd = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(lastDayOfWeek))
        ((ChronoUnit.DAYS.between(gridStart, gridEnd).toInt() + 1) / DAYS_PER_WEEK)
            .coerceIn(1, FIXED_WEEK_ROWS)
    }
    val trailingEmptyRows = FIXED_WEEK_ROWS - weekCount

    Column(
        verticalArrangement = Arrangement.spacedBy(HistoryCalendarDefaults.DayRowSpacing),
        modifier = modifier.fillMaxWidth(),
    ) {
        repeat(weekCount) { weekIndex ->
            val weekStart = gridStart.plusWeeks(weekIndex.toLong())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HistoryCalendarDefaults.DayRowHeight),
            ) {
                repeat(DAYS_PER_WEEK) { dayOffset ->
                    val date = weekStart.plusDays(dayOffset.toLong())
                    if (date.month != month.month) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val epochDay = date.toEpochDay()
                        val durationMs = dayDurationsMs[epochDay]
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(HistoryCalendarDefaults.DayRowHeight),
                        ) {
                            CalendarDayCell(
                                date = date,
                                durationMs = durationMs,
                                meta = dayMeta[epochDay],
                                isFocused = focusedDay == epochDay,
                                isToday = date == today,
                                daySummaryFormatter = daySummaryFormatter,
                                onClick = { onSelectDay(epochDay) },
                            )
                        }
                    }
                }
            }
        }
        repeat(trailingEmptyRows) {
            Spacer(modifier = Modifier.height(HistoryCalendarDefaults.DayRowHeight))
        }
    }
}

private data class CalendarDayCellVisuals(
    val containerColor: Color,
    val textColor: Color,
    val dotColor: Color,
    val border: BorderStroke?,
    val fontWeight: FontWeight,
)

@Composable
private fun rememberDayCellVisuals(
    isRecorded: Boolean,
    isHighlighted: Boolean,
    isToday: Boolean,
    meta: HistoryCalendarDayMeta?,
): CalendarDayCellVisuals {
    val colorScheme = MaterialTheme.colorScheme
    val accentPair = meta?.let { MaterialTheme.accentColors.timeOfDayPair(it.timeOfDay) }
    if (isRecorded && accentPair != null) {
        val alpha = if (isHighlighted) 1f else meta.intensityAlpha.coerceIn(0.35f, 1f)
        return CalendarDayCellVisuals(
            containerColor = accentPair.container.copy(alpha = alpha),
            textColor = accentPair.onContainer,
            dotColor = accentPair.onContainer.copy(alpha = 0.85f),
            border = when {
                isHighlighted -> BorderStroke(1.5.dp, accentPair.onContainer.copy(alpha = 0.72f))
                isToday -> BorderStroke(1.25.dp, colorScheme.primary.copy(alpha = 0.56f))
                else -> null
            },
            fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
    return CalendarDayCellVisuals(
        containerColor = when {
            isHighlighted -> colorScheme.primary
            isRecorded -> colorScheme.primaryContainer.copy(alpha = 0.72f)
            else -> Color.Transparent
        },
        textColor = when {
            isHighlighted -> colorScheme.onPrimary
            isRecorded -> colorScheme.onPrimaryContainer
            isToday -> colorScheme.primary
            else -> colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
        },
        dotColor = if (isHighlighted) colorScheme.onPrimary.copy(alpha = 0.88f) else colorScheme.primary,
        border = if (!isHighlighted && isToday) BorderStroke(1.25.dp, colorScheme.primary.copy(alpha = 0.56f)) else null,
        fontWeight = when {
            isHighlighted -> FontWeight.Bold
            isRecorded || isToday -> FontWeight.SemiBold
            else -> FontWeight.Normal
        },
    )
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    durationMs: Long?,
    meta: HistoryCalendarDayMeta?,
    isFocused: Boolean,
    isToday: Boolean,
    daySummaryFormatter: DateTimeFormatter,
    onClick: () -> Unit,
) {
    val isRecorded = durationMs != null
    val isHighlighted = isFocused && isRecorded
    val visuals = rememberDayCellVisuals(
        isRecorded = isRecorded,
        isHighlighted = isHighlighted,
        isToday = isToday,
        meta = meta,
    )
    val indicatorCount = (meta?.indicatorCount ?: 1).coerceIn(1, MAX_DAY_INDICATOR_DOTS)
    val cellDescription = if (isRecorded) {
        val dateText = daySummaryFormatter.format(date)
        if (durationMs > 0L) {
            stringResource(R.string.history_calendar_day_summary, dateText, formatReadingDuration(durationMs))
        } else {
            dateText
        }
    } else {
        null
    }

    Surface(
        shape = CircleShape,
        color = visuals.containerColor,
        border = visuals.border,
        modifier = Modifier
            .size(HistoryCalendarDefaults.DayCellSize)
            .then(
                if (isRecorded) {
                    Modifier
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            selected = isHighlighted
                            if (cellDescription != null) contentDescription = cellDescription
                        }
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = visuals.fontWeight,
                color = visuals.textColor,
                maxLines = 1,
            )
            if (isRecorded) {
                Spacer(modifier = Modifier.height(1.5.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(HistoryCalendarDefaults.ActivityDotSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(indicatorCount) {
                        Box(
                            modifier = Modifier
                                .size(HistoryCalendarDefaults.ActivityDotSize)
                                .clip(CircleShape)
                                .background(visuals.dotColor),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthYearPickerGrid(
    year: Int,
    selectedMonth: YearMonth,
    calendarData: HistoryCalendarData,
    shortMonthFormatter: DateTimeFormatter,
    onSelectMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    val minMonth = calendarData.months.first()
    val maxMonth = calendarData.months.last()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(HistoryCalendarDefaults.MonthGridSpacing),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val rowCount = MONTHS_PER_YEAR / MONTH_GRID_COLUMNS
            repeat(rowCount) { rowIndex ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(HistoryCalendarDefaults.MonthGridSpacing),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    repeat(MONTH_GRID_COLUMNS) { colIndex ->
                        val ym = YearMonth.of(year, rowIndex * MONTH_GRID_COLUMNS + colIndex + 1)
                        val inRange = !ym.isBefore(minMonth) && !ym.isAfter(maxMonth)
                        MonthYearPickerTile(
                            label = shortMonthFormatter.format(ym.atDay(1)),
                            activeDays = calendarData.monthSummaries[ym]?.activeDays ?: 0,
                            inRange = inRange,
                            isSelected = ym == selectedMonth,
                            onClick = hapticClick { onSelectMonth(ym) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthYearPickerTile(
    label: String,
    activeDays: Int,
    inRange: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tileShape = RoundedCornerShape(HistoryCalendarDefaults.MonthTileCorner)
    val hasReading = activeDays > 0

    val containerColor = when {
        isSelected -> colorScheme.primary
        hasReading && inRange -> colorScheme.primaryContainer.copy(alpha = 0.60f)
        inRange -> colorScheme.surfaceContainer
        else -> Color.Transparent
    }
    val labelColor = when {
        isSelected -> colorScheme.onPrimary
        hasReading && inRange -> colorScheme.onPrimaryContainer
        inRange -> colorScheme.onSurfaceVariant
        else -> colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    }
    val subLabelColor = if (isSelected) colorScheme.onPrimary.copy(alpha = 0.82f) else colorScheme.primary

    Surface(
        shape = tileShape,
        color = containerColor,
        modifier = modifier
            .height(HistoryCalendarDefaults.MonthTileHeight)
            .then(
                if (inRange) {
                    Modifier
                        .clip(tileShape)
                        .semantics {
                            role = Role.Button
                            selected = isSelected
                        }
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected || hasReading) FontWeight.SemiBold else FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hasReading) {
                Text(
                    text = pluralStringResource(R.plurals.history_calendar_month_active_days, activeDays, activeDays),
                    style = MaterialTheme.typography.labelSmall,
                    color = subLabelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CalendarDialogFooter(
    showJumpLatest: Boolean,
    showConfirm: Boolean,
    confirmEnabled: Boolean,
    onJumpLatest: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(HistoryCalendarDefaults.FooterHeight)
            .padding(start = 12.dp, end = 16.dp),
    ) {
        if (showJumpLatest) {
            TextButton(
                onClick = onJumpLatest,
                shape = PillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.Today,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.history_calendar_jump_latest),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = onDismiss,
            )
            if (showConfirm) {
                AperireDialogConfirmButton(
                    text = stringResource(DesignSystemR.string.action_confirm),
                    enabled = confirmEnabled,
                    onClick = onConfirm,
                )
            }
        }
    }
}

// endregion

@Preview(name = "History Calendar - Light", showBackground = true)
@Preview(name = "History Calendar - Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun HistoryCalendarDialogCardPreview() {
    val today = LocalDate.of(2027, 1, 18)
    val sampleDays = listOf(2, 5, 9, 10, 14, 18).associate { day ->
        LocalDate.of(2027, 1, day).toEpochDay() to (day * 10L * 60_000L)
    }
    val ym = YearMonth.of(2027, 1)
    val data = HistoryCalendarData(
        dayDurationsMs = sampleDays,
        monthSummaries = mapOf(
            ym to HistoryCalendarMonthSummary(
                activeDays = sampleDays.size,
                totalDurationMs = sampleDays.values.sum(),
            ),
        ),
        months = listOf(YearMonth.of(2026, 12), ym),
        earliestDay = LocalDate.of(2027, 1, 2).toEpochDay(),
        latestDay = LocalDate.of(2027, 1, 18).toEpochDay(),
        minYear = 2026,
        maxYear = 2027,
    )
    AperireTheme {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
        ) {
            HistoryCalendarDialogCard(
                calendarData = data,
                focusedDay = LocalDate.of(2027, 1, 10).toEpochDay(),
                today = today,
                mode = HistoryCalendarMode.Calendar,
                onModeChange = {},
                onDismiss = {},
                onSelectDay = {},
            )
        }
    }
}
