package com.dollchestra.aperire.ui.history

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import android.text.format.DateFormat as AndroidDateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.buildBlossomPath
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.components.currentJavaLocale
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import com.dollchestra.aperire.ui.components.rememberDayOfWeekNames
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import com.dollchestra.aperire.ui.components.formatReadingDuration

private const val CALENDAR_DAYS_PER_WEEK = 7
private const val CALENDAR_FIXED_WEEK_ROWS = 6
private const val MAX_INDICATOR_PIPS = 3
private const val DAY_TILE_PRESSED_SCALE = 0.90f

private object BotanicalCalendarDefaults {
    val DayCellHeight = 46.dp
    val WeekRowHeight = 46.dp
    val DayTileWidth = 40.dp
    val DayTileHeight = 42.dp
    val DayTileCorner = 13.dp
    val PipSize = 3.dp
    val CompactDotSize = 4.dp
    val MilestoneBlossomRadius = 3.6.dp
    val StepperButtonSize = 36.dp
}

enum class BotanicalCalendarSelectionMode {
    Day,
    Week,
    Month,
}

@Immutable
data class BotanicalCalendarDayData(
    val durationMs: Long,
    val accentPair: ExpressiveAccentPair? = null,
    val intensityAlpha: Float = 0.65f,
    val indicatorCount: Int = 1,
    val isMilestone: Boolean = false,
)

@Immutable
data class BotanicalCalendarMonthDigest(
    val activeDayCount: Int,
    val totalDurationMs: Long,
    val accentPair: ExpressiveAccentPair? = null,
)

// region 1. 公共抽屉外壳、日历主体与快捷跳转胶囊

@Composable
fun BotanicalCalendarSheetShell(
    atmosphereAccent: ExpressiveAccentPair,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val mistOrigin = Offset(size.width * 0.90f, size.height * 0.08f)
                    val mistRadius = size.maxDimension * 0.62f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                atmosphereAccent.container.copy(alpha = if (isDark) 0.22f else 0.34f),
                                Color.Transparent,
                            ),
                            center = mistOrigin,
                            radius = mistRadius,
                        ),
                        radius = mistRadius,
                        center = mistOrigin,
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp),
                content = content,
            )
        }
    }
}

@Composable
fun BotanicalCalendarView(
    displayedMonth: YearMonth,
    onDisplayedMonthChange: (YearMonth) -> Unit,
    today: LocalDate,
    maxYearMonth: YearMonth,
    availableMonths: List<YearMonth>,
    dayDataMap: Map<Long, BotanicalCalendarDayData>,
    monthDigests: Map<YearMonth, BotanicalCalendarMonthDigest>,
    defaultAccentPair: ExpressiveAccentPair,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: BotanicalCalendarSelectionMode = BotanicalCalendarSelectionMode.Day,
    selectedDate: LocalDate? = null,
    allowSelectEmptyDays: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val locale = currentJavaLocale
    var showMonthMenu by remember { mutableStateOf(false) }

    val displayedDigest = monthDigests[displayedMonth]
    val activeAccent = displayedDigest?.accentPair ?: defaultAccentPair
    val monthShortFormatter = remember(locale) {
        DateTimeFormatter.ofPattern(
            AndroidDateFormat.getBestDateTimePattern(locale, "MMM"),
            locale,
        )
    }
    val monthPopoverFormatter = rememberDateFormatter("yMMM")
    val daySummaryFormatter = rememberDateFormatter("MMMd")
    val weekdayHeaders = rememberDayOfWeekNames(JavaTextStyle.NARROW, firstDayOfWeek = DayOfWeek.MONDAY)

    Column(modifier = modifier.fillMaxWidth()) {
        ZineCalendarMasthead(
            displayedMonth = displayedMonth,
            monthShortLabel = monthShortFormatter.format(displayedMonth.atDay(1)).uppercase(locale),
            digest = displayedDigest,
            accentPair = activeAccent,
            defaultAccentPair = defaultAccentPair,
            canStepNext = displayedMonth.isBefore(maxYearMonth),
            menuExpanded = showMonthMenu,
            availableMonths = availableMonths,
            monthDigests = monthDigests,
            formatPopoverMonth = { ym -> monthPopoverFormatter.format(ym.atDay(1)) },
            onStepPrev = { onDisplayedMonthChange(displayedMonth.minusMonths(1)) },
            onStepNext = {
                val next = displayedMonth.plusMonths(1)
                if (!next.isAfter(maxYearMonth)) onDisplayedMonthChange(next)
            },
            onToggleMenu = { showMonthMenu = !showMonthMenu },
            onDismissMenu = { showMonthMenu = false },
            onSelectMonth = { ym ->
                onDisplayedMonthChange(ym)
                showMonthMenu = false
            },
        )

        Spacer(modifier = Modifier.height(14.dp))

        BotanicalCalendarGridCard(
            displayedMonth = displayedMonth,
            today = today,
            selectionMode = selectionMode,
            selectedDate = selectedDate,
            allowSelectEmptyDays = allowSelectEmptyDays,
            dayDataMap = dayDataMap,
            weekdayHeaders = weekdayHeaders,
            atmosphereAccent = activeAccent,
            defaultAccentPair = defaultAccentPair,
            daySummaryFormatter = daySummaryFormatter,
            isDark = isDark,
            onSelectDate = onSelectDate,
        )
    }
}

@Composable
fun BotanicalCalendarJumpPill(
    label: String,
    accentPair: ExpressiveAccentPair,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = PillShape,
        color = accentPair.container,
        modifier = modifier
            .clip(PillShape)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Today,
                contentDescription = null,
                tint = accentPair.onContainer,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accentPair.onContainer,
                maxLines = 1,
            )
        }
    }
}

fun buildAvailableCalendarMonths(
    earliestActiveMonth: YearMonth?,
    anchorMonth: YearMonth?,
    maxMonth: YearMonth,
    minSpanMonths: Long = 12L,
): List<YearMonth> {
    val minBySpan = maxMonth.minusMonths((minSpanMonths - 1L).coerceAtLeast(0L))
    val earliest = listOfNotNull(earliestActiveMonth, anchorMonth, minBySpan).min()
    return buildList {
        var cursor = maxMonth
        while (!cursor.isBefore(earliest)) {
            add(cursor)
            cursor = cursor.minusMonths(1)
        }
    }
}

// endregion

// region 2. 杂志刊头月份导航

@Composable
private fun ZineCalendarMasthead(
    displayedMonth: YearMonth,
    monthShortLabel: String,
    digest: BotanicalCalendarMonthDigest?,
    accentPair: ExpressiveAccentPair,
    defaultAccentPair: ExpressiveAccentPair,
    canStepNext: Boolean,
    menuExpanded: Boolean,
    availableMonths: List<YearMonth>,
    monthDigests: Map<YearMonth, BotanicalCalendarMonthDigest>,
    formatPopoverMonth: (YearMonth) -> String,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val monthNumberStr = remember(displayedMonth) {
        String.format(Locale.US, "%02d", displayedMonth.monthValue)
    }
    val yearMonthLabel = stringResource(
        R.string.history_year_month_format,
        displayedMonth.year,
        monthShortLabel,
    )
    val jumpMonthDesc = stringResource(R.string.history_calendar_jump_month)
    val chevronRotation by animateFloatAsState(
        targetValue = if (menuExpanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "botanical_calendar_chevron_rot",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.weight(1f, fill = false)) {
            Surface(
                shape = ExpressiveShapes.medium,
                color = if (menuExpanded) colorScheme.surfaceContainerHigh else Color.Transparent,
                modifier = Modifier
                    .clip(ExpressiveShapes.medium)
                    .semantics {
                        role = Role.DropdownList
                        contentDescription = jumpMonthDesc
                    }
                    .clickable(onClick = onToggleMenu),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = monthNumberStr,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 38.sp,
                            lineHeight = 38.sp,
                            letterSpacing = (-1.4).sp,
                            fontFeatureSettings = "tnum",
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary.copy(alpha = 0.88f),
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = yearMonthLabel,
                                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.1.sp),
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = AperireIcons.ArrowDropDown,
                                contentDescription = null,
                                tint = colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = chevronRotation },
                            )
                        }

                        if (digest != null && digest.activeDayCount > 0) {
                            val daysLabel = pluralStringResource(
                                R.plurals.history_calendar_month_active_days,
                                digest.activeDayCount,
                                digest.activeDayCount,
                            )
                            val summaryText = if (digest.totalDurationMs > 0L) {
                                stringResource(
                                    R.string.history_calendar_month_summary,
                                    daysLabel,
                                    formatReadingDuration(digest.totalDurationMs),
                                )
                            } else {
                                daysLabel
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = AperireIcons.LocalFlorist,
                                    contentDescription = null,
                                    tint = accentPair.onContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.primary.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.history_calendar_month_empty),
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            MaterialTheme(shapes = Shapes(), typography = Typography()) {
                DropdownMenuPopup(
                    expanded = menuExpanded,
                    onDismissRequest = onDismissMenu,
                ) {
                    DropdownMenuGroup(
                        shapes = MenuDefaults.groupShapes(),
                        modifier = Modifier
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        availableMonths.forEachIndexed { index, ym ->
                            val isSelected = ym == displayedMonth
                            val itemDigest = monthDigests[ym]
                            SelectableDropdownMenuItem(
                                text = { Text(formatPopoverMonth(ym)) },
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onSelectMonth(ym)
                                },
                                shapes = MenuDefaults.itemShape(
                                    index = index,
                                    count = availableMonths.size
                                ),
                                trailingContent = if (itemDigest != null && itemDigest.activeDayCount > 0) {
                                    {
                                        val itemPair = itemDigest.accentPair ?: defaultAccentPair
                                        val daysText = pluralStringResource(
                                            R.plurals.history_calendar_month_active_days,
                                            itemDigest.activeDayCount,
                                            itemDigest.activeDayCount,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Text(
                                                text = daysText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isSelected) {
                                                    colorScheme.onTertiaryContainer
                                                } else {
                                                    colorScheme.onSurfaceVariant
                                                },
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(itemPair.onContainer.copy(alpha = 0.85f)),
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                                selectedLeadingIcon = {
                                    Icon(
                                        AperireIcons.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = PillShape,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                width = 0.75.dp,
                color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f),
            ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
            ) {
                IconButton(
                    onClick = onStepPrev,
                    modifier = Modifier.size(BotanicalCalendarDefaults.StepperButtonSize),
                ) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.history_calendar_prev_month),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onStepNext,
                    enabled = canStepNext,
                    modifier = Modifier.size(BotanicalCalendarDefaults.StepperButtonSize),
                ) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.history_calendar_next_month),
                        tint = colorScheme.onSurfaceVariant.copy(alpha = if (canStepNext) 1f else 0.28f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 月历网格卡片与 Day / Week / Month 选择态

@Composable
private fun BotanicalCalendarGridCard(
    displayedMonth: YearMonth,
    today: LocalDate,
    selectionMode: BotanicalCalendarSelectionMode,
    selectedDate: LocalDate?,
    allowSelectEmptyDays: Boolean,
    dayDataMap: Map<Long, BotanicalCalendarDayData>,
    weekdayHeaders: List<String>,
    atmosphereAccent: ExpressiveAccentPair,
    defaultAccentPair: ExpressiveAccentPair,
    daySummaryFormatter: DateTimeFormatter,
    isDark: Boolean,
    onSelectDate: (LocalDate) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val currentMonth = remember(today) { YearMonth.from(today) }
    val selectedYearMonth = remember(selectedDate) { selectedDate?.let(YearMonth::from) }
    val selectedWeekStart = remember(selectedDate) {
        selectedDate?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val currentWeekStart = remember(today) {
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val preferredDowOffset = remember(selectedDate) {
        ((selectedDate?.dayOfWeek?.value ?: 1) - 1).toLong()
    }
    val preferredDayOfMonth = selectedDate?.dayOfMonth ?: today.dayOfMonth

    val isMonthModeSelected = selectionMode == BotanicalCalendarSelectionMode.Month &&
        displayedMonth == selectedYearMonth
    val isMonthModeCurrent = selectionMode == BotanicalCalendarSelectionMode.Month &&
        displayedMonth == currentMonth

    val cardColor = when {
        isMonthModeSelected -> defaultAccentPair.container.copy(alpha = if (isDark) 0.42f else 0.52f)
        else -> colorScheme.surfaceContainer
    }
    val cardBorder = when {
        isMonthModeSelected -> BorderStroke(1.25.dp, defaultAccentPair.onContainer.copy(alpha = 0.48f))
        isMonthModeCurrent -> BorderStroke(1.dp, defaultAccentPair.onContainer.copy(alpha = 0.36f))
        else -> BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f))
    }

    Surface(
        shape = ExpressiveShapes.large,
        color = cardColor,
        tonalElevation = 1.dp,
        border = cardBorder,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selectionMode == BotanicalCalendarSelectionMode.Month) {
                    Modifier
                        .clip(ExpressiveShapes.large)
                        .clickable {
                            onSelectDate(resolveDateInYearMonth(displayedMonth, preferredDayOfMonth, today))
                        }
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val glowOrigin = Offset(size.width * 0.14f, size.height * 0.92f)
                    val glowRadius = size.maxDimension * 0.56f
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(
                            atmosphereAccent.container.copy(alpha = if (isDark) 0.14f else 0.22f),
                            Color.Transparent,
                        ),
                        center = glowOrigin,
                        radius = glowRadius,
                    )
                    onDrawBehind {
                        drawCircle(brush = glowBrush, radius = glowRadius, center = glowOrigin)
                    }
                }
                .padding(horizontal = 10.dp, vertical = 12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdayHeaders.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isMonthModeSelected) {
                            defaultAccentPair.onContainer.copy(alpha = 0.78f)
                        } else {
                            colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedContent(
                targetState = displayedMonth,
                transitionSpec = {
                    val direction = if (targetState.isAfter(initialState)) 1 else -1
                    MotionTokens.horizontalSlideTransition(direction = direction, slideRatio = 0.14f)
                },
                label = "botanical_calendar_month_grid",
            ) { month ->
                val gridStart = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val gridEnd = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                val weekCount = ((ChronoUnit.DAYS.between(gridStart, gridEnd).toInt() + 1) / CALENDAR_DAYS_PER_WEEK)
                    .coerceIn(1, CALENDAR_FIXED_WEEK_ROWS)
                val trailingEmptyRows = CALENDAR_FIXED_WEEK_ROWS - weekCount

                when (selectionMode) {
                    BotanicalCalendarSelectionMode.Day -> DayModeCalendarGrid(
                        month = month,
                        gridStart = gridStart,
                        weekCount = weekCount,
                        trailingEmptyRows = trailingEmptyRows,
                        today = today,
                        selectedDate = selectedDate,
                        allowSelectEmptyDays = allowSelectEmptyDays,
                        dayDataMap = dayDataMap,
                        defaultAccentPair = defaultAccentPair,
                        daySummaryFormatter = daySummaryFormatter,
                        onSelectDate = onSelectDate,
                    )

                    BotanicalCalendarSelectionMode.Week -> WeekModeCalendarGrid(
                        month = month,
                        gridStart = gridStart,
                        weekCount = weekCount,
                        trailingEmptyRows = trailingEmptyRows,
                        today = today,
                        selectedWeekStart = selectedWeekStart,
                        currentWeekStart = currentWeekStart,
                        preferredDowOffset = preferredDowOffset,
                        dayDataMap = dayDataMap,
                        defaultAccentPair = defaultAccentPair,
                        onSelectDate = onSelectDate,
                    )

                    BotanicalCalendarSelectionMode.Month -> MonthModeCalendarGrid(
                        month = month,
                        gridStart = gridStart,
                        weekCount = weekCount,
                        trailingEmptyRows = trailingEmptyRows,
                        today = today,
                        isSelectedMonth = month == selectedYearMonth,
                        dayDataMap = dayDataMap,
                        defaultAccentPair = defaultAccentPair,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayModeCalendarGrid(
    month: YearMonth,
    gridStart: LocalDate,
    weekCount: Int,
    trailingEmptyRows: Int,
    today: LocalDate,
    selectedDate: LocalDate?,
    allowSelectEmptyDays: Boolean,
    dayDataMap: Map<Long, BotanicalCalendarDayData>,
    defaultAccentPair: ExpressiveAccentPair,
    daySummaryFormatter: DateTimeFormatter,
    onSelectDate: (LocalDate) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        repeat(weekCount) { weekIndex ->
            val weekMonday = gridStart.plusWeeks(weekIndex.toLong())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BotanicalCalendarDefaults.DayCellHeight),
            ) {
                repeat(CALENDAR_DAYS_PER_WEEK) { dowIdx ->
                    val date = weekMonday.plusDays(dowIdx.toLong())
                    if (date.month != month.month) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val isFuture = date.isAfter(today)
                        val dayData = if (isFuture) null else dayDataMap[date.toEpochDay()]
                        val isSelected = date == selectedDate
                        val isToday = date == today

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(BotanicalCalendarDefaults.DayCellHeight),
                        ) {
                            if (dayData != null) {
                                ActiveSpecimenDayTile(
                                    date = date,
                                    dayData = dayData,
                                    accentPair = dayData.accentPair ?: defaultAccentPair,
                                    isSelected = isSelected,
                                    isToday = isToday,
                                    daySummaryFormatter = daySummaryFormatter,
                                    onClick = { onSelectDate(date) },
                                )
                            } else {
                                EmptyCalendarDayTile(
                                    date = date,
                                    isSelected = isSelected,
                                    isToday = isToday,
                                    isFuture = isFuture,
                                    selectable = allowSelectEmptyDays && !isFuture,
                                    accentPair = defaultAccentPair,
                                    onClick = { onSelectDate(date) },
                                )
                            }
                        }
                    }
                }
            }
        }

        repeat(trailingEmptyRows) {
            Spacer(modifier = Modifier.height(BotanicalCalendarDefaults.DayCellHeight))
        }
    }
}

@Composable
private fun WeekModeCalendarGrid(
    month: YearMonth,
    gridStart: LocalDate,
    weekCount: Int,
    trailingEmptyRows: Int,
    today: LocalDate,
    selectedWeekStart: LocalDate?,
    currentWeekStart: LocalDate,
    preferredDowOffset: Long,
    dayDataMap: Map<Long, BotanicalCalendarDayData>,
    defaultAccentPair: ExpressiveAccentPair,
    onSelectDate: (LocalDate) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        repeat(weekCount) { weekIndex ->
            val weekMonday = gridStart.plusWeeks(weekIndex.toLong())
            val isSelectedWeek = weekMonday == selectedWeekStart
            val isCurrentWeek = weekMonday == currentWeekStart
            val isFutureWeek = weekMonday.isAfter(today)

            val rowContainerColor = if (isSelectedWeek) defaultAccentPair.container else Color.Transparent
            val rowBorder = when {
                isSelectedWeek -> BorderStroke(1.25.dp, defaultAccentPair.onContainer.copy(alpha = 0.45f))
                isCurrentWeek -> BorderStroke(1.dp, defaultAccentPair.onContainer.copy(alpha = 0.40f))
                else -> null
            }

            Surface(
                shape = PillShape,
                color = rowContainerColor,
                border = rowBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BotanicalCalendarDefaults.WeekRowHeight)
                    .clip(PillShape)
                    .clickable(enabled = !isFutureWeek) {
                        val target = weekMonday.plusDays(preferredDowOffset).coerceAtMost(today)
                        onSelectDate(target)
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    repeat(CALENDAR_DAYS_PER_WEEK) { dowIdx ->
                        val date = weekMonday.plusDays(dowIdx.toLong())
                        val inMonth = date.month == month.month
                        val isFutureDay = date.isAfter(today)
                        val dayData = if (isFutureDay) null else dayDataMap[date.toEpochDay()]
                        val dayAccent = dayData?.accentPair ?: defaultAccentPair

                        val textColor = when {
                            isFutureWeek || isFutureDay -> colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
                            isSelectedWeek -> defaultAccentPair.onContainer.copy(alpha = if (inMonth) 1f else 0.68f)
                            inMonth -> colorScheme.onSurface
                            else -> colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                        }
                        val markColor = if (isSelectedWeek) {
                            defaultAccentPair.onContainer
                        } else {
                            dayAccent.onContainer.copy(alpha = if (inMonth) 0.80f else 0.38f)
                        }

                        CompactCalendarDayCell(
                            dayOfMonth = date.dayOfMonth,
                            textColor = textColor,
                            isBold = isSelectedWeek || date == today || dayData != null,
                            hasReading = dayData != null,
                            isMilestone = dayData?.isMilestone == true,
                            markColor = markColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        repeat(trailingEmptyRows) {
            Spacer(modifier = Modifier.height(BotanicalCalendarDefaults.WeekRowHeight))
        }
    }
}

@Composable
private fun MonthModeCalendarGrid(
    month: YearMonth,
    gridStart: LocalDate,
    weekCount: Int,
    trailingEmptyRows: Int,
    today: LocalDate,
    isSelectedMonth: Boolean,
    dayDataMap: Map<Long, BotanicalCalendarDayData>,
    defaultAccentPair: ExpressiveAccentPair,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        repeat(weekCount) { weekIndex ->
            val weekMonday = gridStart.plusWeeks(weekIndex.toLong())
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BotanicalCalendarDefaults.DayCellHeight),
            ) {
                repeat(CALENDAR_DAYS_PER_WEEK) { dowIdx ->
                    val date = weekMonday.plusDays(dowIdx.toLong())
                    if (date.month != month.month) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val isFuture = date.isAfter(today)
                        val dayData = if (isFuture) null else dayDataMap[date.toEpochDay()]
                        val dayAccent = dayData?.accentPair ?: defaultAccentPair

                        val textColor = when {
                            isFuture -> colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
                            isSelectedMonth -> defaultAccentPair.onContainer
                            else -> colorScheme.onSurface
                        }
                        val markColor = if (isSelectedMonth) {
                            defaultAccentPair.onContainer
                        } else {
                            dayAccent.onContainer.copy(alpha = 0.80f)
                        }

                        CompactCalendarDayCell(
                            dayOfMonth = date.dayOfMonth,
                            textColor = textColor,
                            isBold = isSelectedMonth || date == today || dayData != null,
                            hasReading = dayData != null,
                            isMilestone = dayData?.isMilestone == true,
                            markColor = markColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        repeat(trailingEmptyRows) {
            Spacer(modifier = Modifier.height(BotanicalCalendarDefaults.DayCellHeight))
        }
    }
}

// endregion

// region 4. 标本日历单元格与五瓣花印

@Composable
private fun ActiveSpecimenDayTile(
    date: LocalDate,
    dayData: BotanicalCalendarDayData,
    accentPair: ExpressiveAccentPair,
    isSelected: Boolean,
    isToday: Boolean,
    daySummaryFormatter: DateTimeFormatter,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tileShape = RoundedCornerShape(BotanicalCalendarDefaults.DayTileCorner)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) DAY_TILE_PRESSED_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "botanical_calendar_day_press",
    )

    val containerAlpha = if (isSelected) 1f else dayData.intensityAlpha.coerceIn(0.35f, 1f)
    val border = when {
        isSelected -> BorderStroke(1.5.dp, accentPair.onContainer.copy(alpha = 0.72f))
        isToday -> BorderStroke(1.25.dp, colorScheme.primary.copy(alpha = 0.56f))
        else -> null
    }
    val dayDescription = if (dayData.durationMs > 0L) {
        stringResource(
            R.string.history_calendar_day_summary,
            daySummaryFormatter.format(date),
            formatReadingDuration(dayData.durationMs),
        )
    } else {
        daySummaryFormatter.format(date)
    }
    val pipCount = dayData.indicatorCount.coerceIn(1, MAX_INDICATOR_PIPS)

    Surface(
        shape = tileShape,
        color = accentPair.container.copy(alpha = containerAlpha),
        border = border,
        modifier = Modifier
            .size(
                width = BotanicalCalendarDefaults.DayTileWidth,
                height = BotanicalCalendarDefaults.DayTileHeight,
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(tileShape)
            .semantics {
                role = Role.Button
                contentDescription = dayDescription
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accentPair.onContainer,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            if (dayData.isMilestone) {
                MilestoneBlossomMark(tint = accentPair.onContainer)
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(7.dp),
                ) {
                    repeat(pipCount) {
                        Box(
                            modifier = Modifier
                                .size(BotanicalCalendarDefaults.PipSize)
                                .clip(CircleShape)
                                .background(accentPair.onContainer.copy(alpha = 0.85f)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCalendarDayTile(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    isFuture: Boolean,
    selectable: Boolean,
    accentPair: ExpressiveAccentPair,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val tileShape = RoundedCornerShape(BotanicalCalendarDefaults.DayTileCorner)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (selectable && isPressed) DAY_TILE_PRESSED_SCALE else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "botanical_calendar_empty_press",
    )

    val containerColor = if (isSelected && selectable) {
        accentPair.container.copy(alpha = 0.78f)
    } else {
        Color.Transparent
    }
    val border = when {
        isSelected && selectable -> BorderStroke(1.5.dp, accentPair.onContainer.copy(alpha = 0.65f))
        isToday -> BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.44f))
        else -> null
    }
    val textColor = when {
        isSelected && selectable -> accentPair.onContainer
        isFuture -> colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
        isToday -> colorScheme.primary.copy(alpha = 0.82f)
        selectable -> colorScheme.onSurface.copy(alpha = 0.78f)
        else -> colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    }

    val tileModifier = Modifier
        .size(
            width = BotanicalCalendarDefaults.DayTileWidth,
            height = BotanicalCalendarDefaults.DayTileHeight,
        )
        .then(
            if (selectable) {
                Modifier
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(tileShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
            } else {
                Modifier
            },
        )

    Surface(
        shape = tileShape,
        color = containerColor,
        border = border,
        modifier = tileModifier,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CompactCalendarDayCell(
    dayOfMonth: Int,
    textColor: Color,
    isBold: Boolean,
    hasReading: Boolean,
    isMilestone: Boolean,
    markColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Text(
            text = dayOfMonth.toString(),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.height(7.dp),
        ) {
            when {
                hasReading && isMilestone -> MilestoneBlossomMark(tint = markColor)
                hasReading -> Box(
                    modifier = Modifier
                        .size(BotanicalCalendarDefaults.CompactDotSize)
                        .clip(CircleShape)
                        .background(markColor),
                )
            }
        }
    }
}

@Composable
private fun MilestoneBlossomMark(tint: Color) {
    Spacer(
        modifier = Modifier
            .size(width = 8.dp, height = 7.dp)
            .drawWithCache {
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val blossomPath = Path().apply {
                    buildBlossomPath(
                        path = this,
                        center = center,
                        outerRadius = BotanicalCalendarDefaults.MilestoneBlossomRadius.toPx(),
                        petalCount = 5,
                        innerRadiusRatio = 0.24f,
                    )
                }
                onDrawBehind {
                    drawPath(path = blossomPath, color = tint)
                }
            },
    )
}

private fun resolveDateInYearMonth(
    targetYearMonth: YearMonth,
    preferredDayOfMonth: Int,
    today: LocalDate,
): LocalDate {
    val day = preferredDayOfMonth.coerceIn(1, targetYearMonth.lengthOfMonth())
    return targetYearMonth.atDay(day).coerceAtMost(today)
}

// endregion
