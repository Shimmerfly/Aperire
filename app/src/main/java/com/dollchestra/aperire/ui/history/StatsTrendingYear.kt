package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import com.dollchestra.aperire.ui.designsystem.theme.RoundedUiFont
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.HeatmapDayCell
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.currentJavaLocale
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// region 1. UI 入口与交互状态

private const val HEATMAP_MAX_LEVEL = 4
private val GROW_STAGGER = 10.milliseconds
private const val SELECTED_CELL_POP_EXTRA = 0.14f

private object StatsTrendingYearDefaults {
    val MonthHeaderHeight = 18.dp
    val MonthHeaderBottomGap = 4.dp
    val CellSize = 15.dp
    val CellGap = 4.dp
    val GridBottomPad = 7.dp
    val TotalCanvasHeight = MonthHeaderHeight + MonthHeaderBottomGap + CellSize * 7 + CellGap * 6 + GridBottomPad
    val WeekdayStartPad = 16.dp
    val WeekdayAxisGap = 8.dp
    val ScrollStartPad = 6.dp
    val ScrollEndPad = 16.dp
    val EdgeFadeWidth = 18.dp
    val ScrubEdgeAutoScrollZone = 40.dp
    val ScrubEdgeAutoScrollSpeed = 420.dp
    val MonthCollisionGap = 8.dp
    val LegendCellSize = 11.dp
}

private val VISIBLE_WEEKDAY_ROWS = intArrayOf(0, 2, 4, 6)

@Composable
internal fun StatsTrendingYearSection(
    days: List<HeatmapDayCell>,
    anchorEpochDay: Long,
    periodAccent: ExpressiveAccentPair,
    hudState: MutableState<HudPillContent?>,
    modifier: Modifier = Modifier,
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    val heatmapStartKey = days.firstOrNull()?.dateEpochDay ?: 0L
    val totalDays = days.size
    val matrix = remember(days) { buildYearHeatmapMatrix(days) }
    val colCount = matrix.columns.size

    val defaultSelectedIndex = remember(heatmapStartKey, totalDays, anchorEpochDay) {
        resolveDefaultSlotIndex(
            items = days,
            isPreferred = { it.dateEpochDay == anchorEpochDay && it.durationMs > 0L },
            isActive = { it.durationMs > 0L },
            isCurrent = { it.isToday },
            emptyFallback = -1,
        )
    }
    val selectedIndexState = remember(heatmapStartKey, totalDays, anchorEpochDay) {
        mutableIntStateOf(defaultSelectedIndex)
    }

    val locale = currentJavaLocale
    val dateFormatter = rememberDateFormatter("yMMMd")

    val colors = remember(colorScheme, periodAccent) { createHerbariumColors(colorScheme, periodAccent) }
    val weekdayTextStyle = remember(colors.axisText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.axisText,
        )
    }
    val monthTextStyle = remember(colors.axisText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.axisText,
        )
    }
    val yearBoundaryTextStyle = remember(colors.yearMarkerText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = colors.yearMarkerText,
        )
    }

    val weekdayLayouts = remember(weekdayTextStyle, textMeasurer, locale) {
        VISIBLE_WEEKDAY_ROWS.associateWith { rowIdx ->
            val label = DayOfWeek.of(rowIdx + 1).getDisplayName(JavaTextStyle.NARROW, locale)
            textMeasurer.measure(label, weekdayTextStyle)
        }
    }
    val weekdayAxisWidthDp = remember(weekdayLayouts, density) {
        val maxW = weekdayLayouts.values.maxOfOrNull { it.size.width } ?: 0
        with(density) { StatsTrendingYearDefaults.WeekdayStartPad + maxW.toDp() + StatsTrendingYearDefaults.WeekdayAxisGap }
    }

    val monthFormatter = rememberDateFormatter("MMM")
    val monthHeaderLayouts = remember(matrix.monthMarkers, monthTextStyle, yearBoundaryTextStyle, textMeasurer, monthFormatter) {
        matrix.monthMarkers.map { marker ->
            val text = if (marker.isYearBoundary) {
                marker.date.year.toString()
            } else {
                monthFormatter.format(marker.date)
            }
            val style = if (marker.isYearBoundary) yearBoundaryTextStyle else monthTextStyle
            marker.columnIndex to textMeasurer.measure(text, style)
        }
    }

    val defaultColIndex = remember(defaultSelectedIndex, matrix.flatToColumn) {
        matrix.flatToColumn.getOrElse(defaultSelectedIndex) { (colCount - 1).coerceAtLeast(0) }
    }
    val growAnimatables = remember(heatmapStartKey, colCount) {
        List(colCount) { Animatable(0f) }
    }
    LaunchedEffect(heatmapStartKey, colCount) {
        val ordered = (0 until colCount).sortedBy { abs(it - defaultColIndex) }
        ordered.forEachIndexed { rank, colIdx ->
            launch {
                delay(GROW_STAGGER * rank)
                growAnimatables[colIdx].animateTo(1f, MotionTokens.BouncyInteractiveFloat)
            }
        }
    }

    val selectBounceAnim = remember(heatmapStartKey, totalDays) { Animatable(1f) }
    LaunchedEffect(heatmapStartKey, totalDays) {
        var settledIndex = defaultSelectedIndex
        snapshotFlow { selectedIndexState.intValue }.collect { target ->
            if (target != settledIndex) {
                settledIndex = target
                selectBounceAnim.snapTo(0f)
                selectBounceAnim.animateTo(1f, MotionTokens.BouncyInteractiveFloat)
            }
        }
    }

    val sectionDesc = stringResource(R.string.stats_period_year)

    BindStatsHud(hudState = hudState) {
        val cell = days.getOrNull(selectedIndexState.intValue) ?: return@BindStatsHud null
        val dateText = remember(cell.dateEpochDay, dateFormatter) {
            dateFormatter.format(LocalDate.ofEpochDay(cell.dateEpochDay))
        }
        if (cell.durationMs > 0L) {
            HudPillContent(
                text = stringResource(
                    R.string.stats_year_herbarium_slot,
                    dateText,
                    formatReadingDuration(cell.durationMs),
                ),
                orderKey = anchorEpochDay,
                isActive = true,
                drillDownEpochDay = cell.dateEpochDay,
            )
        } else {
            HudPillContent(
                text = stringResource(R.string.stats_year_herbarium_slot_empty, dateText),
                orderKey = anchorEpochDay,
                isActive = false,
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingYearDefaults.TotalCanvasHeight),
        ) {
            Canvas(
                modifier = Modifier
                    .width(weekdayAxisWidthDp)
                    .fillMaxHeight(),
            ) {
                val metrics = createYearVerticalMetrics(this.density)
                val startPadPx = StatsTrendingYearDefaults.WeekdayStartPad.toPx()
                weekdayLayouts.forEach { (rowIdx, layout) ->
                    val centerY = metrics.gridTopY + rowIdx * metrics.rowPitch + metrics.cellSize * 0.5f
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(startPadPx, centerY - layout.size.height * 0.5f),
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val startPadPx = with(density) { StatsTrendingYearDefaults.ScrollStartPad.toPx() }
                val gridTopPx = with(density) {
                    (StatsTrendingYearDefaults.MonthHeaderHeight + StatsTrendingYearDefaults.MonthHeaderBottomGap).toPx()
                }
                val cellSizePx = with(density) { StatsTrendingYearDefaults.CellSize.toPx() }
                val cellGapPx = with(density) { StatsTrendingYearDefaults.CellGap.toPx() }
                val colPitchPx = cellSizePx + cellGapPx

                val computedGridWidthDp = if (colCount > 0) {
                    StatsTrendingYearDefaults.ScrollStartPad +
                        StatsTrendingYearDefaults.CellSize * colCount +
                        StatsTrendingYearDefaults.CellGap * (colCount - 1) +
                        StatsTrendingYearDefaults.ScrollEndPad
                } else {
                    maxWidth
                }
                val contentWidthDp = maxOf(maxWidth, computedGridWidthDp)
                val contentWidthPx = with(density) { contentWidthDp.roundToPx().toFloat() }
                val isScrollable = contentWidthPx > viewportWidthPx + 4f

                var hasScrolledInitially by remember(heatmapStartKey, colCount) { mutableStateOf(false) }
                LaunchedEffect(heatmapStartKey, colCount, viewportWidthPx, isScrollable) {
                    if (!hasScrolledInitially && viewportWidthPx > 0f) {
                        if (isScrollable && colCount > 0) {
                            val maxScroll = snapshotFlow { scrollState.maxValue }.first { it in 1 until Int.MAX_VALUE }
                            val colCenterX = startPadPx + defaultColIndex * colPitchPx + cellSizePx * 0.5f
                            val targetScroll = if (colCenterX >= maxScroll) {
                                maxScroll
                            } else {
                                (colCenterX - viewportWidthPx * 0.5f).roundToInt().coerceIn(0, maxScroll)
                            }
                            scrollState.scrollTo(targetScroll)
                        }
                        hasScrolledInitially = true
                    }
                }

                val edgeMarginPx = with(density) { StatsTrendingYearDefaults.EdgeFadeWidth.toPx() }
                fun selectCellAt(
                    localX: Float,
                    localY: Float,
                    clampToNearest: Boolean,
                    ensureVisible: Boolean,
                ) {
                    val slot = resolveHeatmapSlotAt(
                        localX = localX,
                        localY = localY,
                        matrix = matrix,
                        startPadPx = startPadPx,
                        gridTopPx = gridTopPx,
                        cellSizePx = cellSizePx,
                        cellGapPx = cellGapPx,
                        clampToNearest = clampToNearest,
                    ) ?: return

                    if (slot != selectedIndexState.intValue) {
                        haptics.subtleTick()
                        selectedIndexState.intValue = slot
                    }
                    if (ensureVisible && isScrollable) {
                        val colIdx = matrix.flatToColumn.getOrNull(slot) ?: return
                        val colLeft = startPadPx + colIdx * colPitchPx
                        ensureRangeVisibleInScroll(
                            scrollState = scrollState,
                            rangeLeftPx = colLeft,
                            rangeRightPx = colLeft + cellSizePx,
                            viewportWidthPx = viewportWidthPx,
                            edgeMarginPx = edgeMarginPx,
                            coroutineScope = coroutineScope,
                        )
                    }
                }

                val autoScrollState = rememberHorizontalEdgeAutoScrollState()
                val edgeZonePx = with(density) { StatsTrendingYearDefaults.ScrubEdgeAutoScrollZone.toPx() }
                val maxEdgeScrollSpeedPx = with(density) { StatsTrendingYearDefaults.ScrubEdgeAutoScrollSpeed.toPx() }

                HorizontalEdgeAutoScrollEffect(
                    state = autoScrollState,
                    scrollState = scrollState,
                    isScrollable = isScrollable,
                    viewportWidthPx = viewportWidthPx,
                    edgeZonePx = edgeZonePx,
                    maxSpeedPx = maxEdgeScrollSpeedPx,
                ) { contentX, localY ->
                    selectCellAt(
                        localX = contentX,
                        localY = localY,
                        clampToNearest = true,
                        ensureVisible = false,
                    )
                }

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .horizontalScrollEdgeFade(
                            scrollState = scrollState,
                            backgroundColor = colorScheme.surfaceContainer,
                            fadeWidth = StatsTrendingYearDefaults.EdgeFadeWidth,
                        )
                        .horizontalScroll(scrollState, enabled = isScrollable),
                ) {
                    Box(
                        modifier = Modifier
                            .width(contentWidthDp)
                            .fillMaxHeight()
                            .semantics { contentDescription = sectionDesc }
                            .pointerInput(heatmapStartKey, totalDays, isScrollable) {
                                if (totalDays <= 0) return@pointerInput
                                detectTapGestures { offset ->
                                    selectCellAt(
                                        localX = offset.x,
                                        localY = offset.y,
                                        clampToNearest = false,
                                        ensureVisible = true,
                                    )
                                }
                            }
                            .pointerInput(heatmapStartKey, totalDays, isScrollable, viewportWidthPx) {
                                if (totalDays <= 0) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        autoScrollState.viewportX = (offset.x - scrollState.value).coerceIn(0f, viewportWidthPx)
                                        autoScrollState.localY = offset.y
                                        autoScrollState.isScrubbing = true
                                        haptics.longPress()
                                        selectCellAt(
                                            localX = offset.x,
                                            localY = offset.y,
                                            clampToNearest = true,
                                            ensureVisible = false,
                                        )
                                    },
                                    onDragEnd = { autoScrollState.isScrubbing = false },
                                    onDragCancel = { autoScrollState.isScrubbing = false },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        autoScrollState.viewportX = (change.position.x - scrollState.value).coerceIn(0f, viewportWidthPx)
                                        autoScrollState.localY = change.position.y
                                        selectCellAt(
                                            localX = change.position.x,
                                            localY = change.position.y,
                                            clampToNearest = true,
                                            ensureVisible = false,
                                        )
                                    },
                                )
                            }
                            .drawWithCache {
                                val cache = buildYearHerbariumCache(
                                    density = this.density,
                                    contentWidthPx = size.width,
                                    startPadPx = startPadPx,
                                    matrix = matrix,
                                    monthHeaderLayouts = monthHeaderLayouts,
                                    colors = colors,
                                )

                                onDrawBehind {
                                    if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                                    val marginPx = cache.metrics.rowPitch
                                    val visibleLeftPx = if (isScrollable) {
                                        (scrollState.value.toFloat() - marginPx).coerceAtLeast(0f)
                                    } else {
                                        0f
                                    }
                                    val visibleRightPx = if (isScrollable) {
                                        scrollState.value.toFloat() + viewportWidthPx + marginPx
                                    } else {
                                        size.width
                                    }
                                    drawYearHerbarium(
                                        cache = cache,
                                        selectedIndex = selectedIndexState.intValue,
                                        selectBounce = selectBounceAnim.value,
                                        growAnimatables = growAnimatables,
                                        visibleLeftPx = visibleLeftPx,
                                        visibleRightPx = visibleRightPx,
                                        colors = colors,
                                    )
                                }
                            },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        StatsTrendingYearLegend(
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun StatsTrendingYearLegend(
    colors: HerbariumColors,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.stats_heatmap_legend_seed),
                style = MaterialTheme.typography.labelSmall,
                color = colors.axisText,
            )
            for (level in 0..HEATMAP_MAX_LEVEL) {
                Box(
                    modifier = Modifier
                        .size(StatsTrendingYearDefaults.LegendCellSize)
                        .drawWithCache {
                            val corner = CornerRadius(size.minDimension * 0.28f)
                            val emptyStroke = Stroke(width = 0.85.dp.toPx())
                            val blossomRadius = size.minDimension * 0.31f
                            val blossomPath = if (level == HEATMAP_MAX_LEVEL) {
                                buildRoundedBlossomPath(blossomRadius)
                            } else {
                                null
                            }
                            val stamenRadius = blossomRadius * 0.27f
                            val levelFillColor = colors.fillForLevel(level)
                            onDrawBehind {
                                drawRoundRect(
                                    color = levelFillColor,
                                    cornerRadius = corner,
                                )
                                if (level == 0) {
                                    drawRoundRect(
                                        color = colors.level0Stroke,
                                        cornerRadius = corner,
                                        style = emptyStroke,
                                    )
                                } else if (blossomPath != null) {
                                    translate(left = size.width * 0.5f, top = size.height * 0.5f) {
                                        drawPath(path = blossomPath, color = colors.level4Blossom.copy(alpha = 0.92f))
                                        drawCircle(color = levelFillColor, radius = stamenRadius, center = Offset.Zero)
                                    }
                                }
                            }
                        },
                )
            }
            Text(
                text = stringResource(R.string.stats_heatmap_legend_bloom),
                style = MaterialTheme.typography.labelSmall,
                color = colors.axisText,
            )
        }
    }
}

// endregion

// region 2. 日历矩阵构建与坐标命中

private class CalendarCellEntry(
    val flatIndex: Int,
    val cell: HeatmapDayCell,
)

private class CalendarWeekColumn(
    val cells: Array<CalendarCellEntry?>,
)

private class MonthMarkerPlacement(
    val columnIndex: Int,
    val date: LocalDate,
    val isYearBoundary: Boolean,
)

private class YearHeatmapMatrix(
    val columns: List<CalendarWeekColumn>,
    val flatToColumn: IntArray,
    val monthMarkers: List<MonthMarkerPlacement>,
)

private fun findMonthStartDate(col: CalendarWeekColumn): LocalDate? {
    for (entry in col.cells) {
        if (entry != null) {
            val d = LocalDate.ofEpochDay(entry.cell.dateEpochDay)
            if (d.dayOfMonth == 1) return d
        }
    }
    return null
}

private fun buildYearHeatmapMatrix(days: List<HeatmapDayCell>): YearHeatmapMatrix {
    if (days.isEmpty()) {
        return YearHeatmapMatrix(
            columns = emptyList(),
            flatToColumn = IntArray(0),
            monthMarkers = emptyList(),
        )
    }
    val firstDate = LocalDate.ofEpochDay(days.first().dateEpochDay)
    val firstDowOffset = firstDate.dayOfWeek.value - 1
    val totalSlots = firstDowOffset + days.size
    val colCount = (totalSlots + STATS_DAYS_PER_WEEK - 1) / STATS_DAYS_PER_WEEK

    val columns = ArrayList<CalendarWeekColumn>(colCount)
    val flatToColumn = IntArray(days.size)
    for (colIdx in 0 until colCount) {
        val cells = arrayOfNulls<CalendarCellEntry>(STATS_DAYS_PER_WEEK)
        for (rowIdx in 0 until STATS_DAYS_PER_WEEK) {
            val flatIdx = colIdx * STATS_DAYS_PER_WEEK + rowIdx - firstDowOffset
            if (flatIdx in days.indices) {
                cells[rowIdx] = CalendarCellEntry(
                    flatIndex = flatIdx,
                    cell = days[flatIdx],
                )
                flatToColumn[flatIdx] = colIdx
            }
        }
        columns.add(CalendarWeekColumn(cells = cells))
    }

    val firstYear = firstDate.year
    val markers = ArrayList<MonthMarkerPlacement>(14)
    val col0MonthStart = findMonthStartDate(columns[0])
    if (col0MonthStart != null) {
        markers.add(
            MonthMarkerPlacement(
                columnIndex = 0,
                date = col0MonthStart,
                isYearBoundary = col0MonthStart.monthValue == 1 && col0MonthStart.year > firstYear,
            ),
        )
    } else if (colCount <= 1 || findMonthStartDate(columns[1]) == null) {
        markers.add(
            MonthMarkerPlacement(
                columnIndex = 0,
                date = firstDate,
                isYearBoundary = false,
            ),
        )
    }

    for (colIdx in 1 until colCount) {
        val d = findMonthStartDate(columns[colIdx]) ?: continue
        markers.add(
            MonthMarkerPlacement(
                columnIndex = colIdx,
                date = d,
                isYearBoundary = d.monthValue == 1 && d.year > firstYear,
            ),
        )
    }

    return YearHeatmapMatrix(
        columns = columns,
        flatToColumn = flatToColumn,
        monthMarkers = markers,
    )
}

private fun resolveHeatmapSlotAt(
    localX: Float,
    localY: Float,
    matrix: YearHeatmapMatrix,
    startPadPx: Float,
    gridTopPx: Float,
    cellSizePx: Float,
    cellGapPx: Float,
    clampToNearest: Boolean,
): Int? {
    val colCount = matrix.columns.size
    if (colCount <= 0) return null
    val pitchPx = cellSizePx + cellGapPx
    val gridRightPx = startPadPx + colCount * cellSizePx + (colCount - 1) * cellGapPx
    val gridBottomPx = gridTopPx + STATS_DAYS_PER_WEEK * cellSizePx + (STATS_DAYS_PER_WEEK - 1) * cellGapPx

    if (!clampToNearest) {
        if (localX < startPadPx - cellGapPx || localX > gridRightPx + cellGapPx) return null
        if (localY < gridTopPx - cellGapPx || localY > gridBottomPx + cellGapPx) return null
    }

    val rawCol = ((localX - startPadPx + cellGapPx * 0.5f) / pitchPx).toInt()
    val rawRow = ((localY - gridTopPx + cellGapPx * 0.5f) / pitchPx).toInt()

    if (!clampToNearest) {
        if (rawCol !in 0 until colCount || rawRow !in 0 until STATS_DAYS_PER_WEEK) return null
        return matrix.columns[rawCol].cells[rawRow]?.flatIndex
    }

    val col = rawCol.coerceIn(0, colCount - 1)
    val row = rawRow.coerceIn(0, STATS_DAYS_PER_WEEK - 1)
    val columnCells = matrix.columns[col].cells
    columnCells[row]?.let { return it.flatIndex }

    var bestEntry: CalendarCellEntry? = null
    var bestRowDiff = Int.MAX_VALUE
    for (r in 0 until STATS_DAYS_PER_WEEK) {
        val candidate = columnCells[r] ?: continue
        val diff = abs(r - row)
        if (diff < bestRowDiff) {
            bestRowDiff = diff
            bestEntry = candidate
        }
    }
    return bestEntry?.flatIndex
}

// endregion

// region 3. 琥珀压花配色、缓存与分层绘制

@Immutable
private data class HerbariumColors(
    val level0Fill: Color,
    val level0Stroke: Color,
    val level1Fill: Color,
    val level2Fill: Color,
    val level3Fill: Color,
    val level4Fill: Color,
    val level4Blossom: Color,
    val todayOutline: Color,
    val selectedOuterRing: Color,
    val selectedInnerGap: Color,
    val selectedGlow: Color,
    val axisText: Color,
    val yearMarkerText: Color,
) {
    fun fillForLevel(level: Int): Color = when (level) {
        0 -> level0Fill
        1 -> level1Fill
        2 -> level2Fill
        3 -> level3Fill
        else -> level4Fill
    }
}

private class YearHerbariumStrokes(
    val emptyOutline: Stroke,
    val todayRing: Stroke,
    val selectedGap: Stroke,
    val selectedRing: Stroke,
)

// Light 模式下 periodAccent.onContainer 为极深棕褐（tone 20），需向 container（tone 90）插值以保持明亮琥珀质地；Dark 模式直接向上过渡至高亮琥珀金
private fun createHerbariumColors(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): HerbariumColors {
    val bg = colorScheme.surfaceContainer
    val isDark = colorScheme.surface.luminance() < 0.5f
    val softAmber = periodAccent.container
    val deepOrBrightAmber = periodAccent.onContainer

    val lv1: Color
    val lv2: Color
    val lv3: Color
    val lv4: Color
    val lv4Blossom: Color
    if (isDark) {
        lv1 = lerpColor(bg, softAmber, 0.52f)
        lv2 = softAmber
        lv3 = lerpColor(softAmber, deepOrBrightAmber, 0.54f)
        lv4 = deepOrBrightAmber
        lv4Blossom = lerpColor(bg, softAmber, 0.35f)
    } else {
        lv1 = lerpColor(bg, softAmber, 0.68f)
        lv2 = softAmber
        lv3 = lerpColor(softAmber, deepOrBrightAmber, 0.36f)
        lv4 = lerpColor(softAmber, deepOrBrightAmber, 0.64f)
        lv4Blossom = softAmber
    }

    return HerbariumColors(
        level0Fill = lerpColor(bg, colorScheme.surfaceContainerHighest, 0.72f),
        level0Stroke = colorScheme.outlineVariant.copy(alpha = 0.30f),
        level1Fill = lv1,
        level2Fill = lv2,
        level3Fill = lv3,
        level4Fill = lv4,
        level4Blossom = lv4Blossom,
        todayOutline = deepOrBrightAmber.copy(alpha = 0.75f),
        selectedOuterRing = colorScheme.onSurface,
        selectedInnerGap = bg,
        selectedGlow = deepOrBrightAmber.copy(alpha = 0.24f),
        axisText = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        yearMarkerText = deepOrBrightAmber.copy(alpha = 0.88f),
    )
}

private class YearVerticalMetrics(
    val monthHeaderCenterY: Float,
    val gridTopY: Float,
    val cellSize: Float,
    val cellGap: Float,
    val rowPitch: Float,
)

private fun createYearVerticalMetrics(density: Float): YearVerticalMetrics {
    val headerH = StatsTrendingYearDefaults.MonthHeaderHeight.value * density
    val headerGap = StatsTrendingYearDefaults.MonthHeaderBottomGap.value * density
    val cellSize = StatsTrendingYearDefaults.CellSize.value * density
    val cellGap = StatsTrendingYearDefaults.CellGap.value * density
    return YearVerticalMetrics(
        monthHeaderCenterY = headerH * 0.5f,
        gridTopY = headerH + headerGap,
        cellSize = cellSize,
        cellGap = cellGap,
        rowPitch = cellSize + cellGap,
    )
}

private class CachedMonthLabel(
    val x: Float,
    val y: Float,
    val layout: TextLayoutResult,
)

private class CachedVerticalBridge(
    val rect: Rect,
    val color: Color,
)

private class CachedCrossWeekTab(
    val rect: Rect,
    val cornerRadius: CornerRadius,
    val color: Color,
)

private class CachedHeatmapCell(
    val columnIndex: Int,
    val flatIndex: Int,
    val left: Float,
    val top: Float,
    val centerX: Float,
    val centerY: Float,
    val level: Int,
    val isToday: Boolean,
    val fillColor: Color,
    val verticalBridge: CachedVerticalBridge?,
    val crossWeekTabRight: CachedCrossWeekTab?,
    val crossWeekTabLeft: CachedCrossWeekTab?,
)

private class YearHerbariumCache(
    val metrics: YearVerticalMetrics,
    val strokes: YearHerbariumStrokes,
    val cellCorner: CornerRadius,
    val bridgeCorner: CornerRadius,
    val blossomPath: Path,
    val blossomStamenRadius: Float,
    val selectedGlowRadius: Float,
    val selectedGlowBrush: Brush,
    val monthLabels: List<CachedMonthLabel>,
    val cells: List<CachedHeatmapCell>,
    val flatIndexToCellPos: Map<Int, CachedHeatmapCell>,
)

private fun buildYearHerbariumCache(
    density: Float,
    contentWidthPx: Float,
    startPadPx: Float,
    matrix: YearHeatmapMatrix,
    monthHeaderLayouts: List<Pair<Int, TextLayoutResult>>,
    colors: HerbariumColors,
): YearHerbariumCache {
    val metrics = createYearVerticalMetrics(density)
    val cellSize = metrics.cellSize
    val cellGap = metrics.cellGap
    val pitch = metrics.rowPitch

    val collisionGapPx = StatsTrendingYearDefaults.MonthCollisionGap.value * density
    val endPadPx = StatsTrendingYearDefaults.ScrollEndPad.value * density
    val maxHeaderRight = (contentWidthPx - endPadPx * 0.4f).coerceAtLeast(startPadPx)
    var lastLabelRight = Float.NEGATIVE_INFINITY
    val monthLabels = ArrayList<CachedMonthLabel>(monthHeaderLayouts.size)
    for ((colIdx, layout) in monthHeaderLayouts) {
        val rawX = startPadPx + colIdx * pitch
        val labelW = layout.size.width.toFloat()
        val labelX = minOf(rawX, (maxHeaderRight - labelW).coerceAtLeast(startPadPx))
        if (labelX >= lastLabelRight + collisionGapPx) {
            monthLabels.add(
                CachedMonthLabel(
                    x = labelX,
                    y = metrics.monthHeaderCenterY - layout.size.height * 0.5f,
                    layout = layout,
                ),
            )
            lastLabelRight = labelX + labelW
        }
    }

    val bridgeWidth = cellSize * 0.40f
    val bridgeOverlap = 1.0f * density
    val tabWidth = cellGap * 0.44f
    val tabHeight = cellSize * 0.34f
    val tabCorner = CornerRadius(tabHeight * 0.5f)

    val cells = ArrayList<CachedHeatmapCell>(matrix.columns.size * STATS_DAYS_PER_WEEK)
    val flatMap = HashMap<Int, CachedHeatmapCell>(matrix.columns.size * STATS_DAYS_PER_WEEK)
    val cols = matrix.columns

    for (colIdx in cols.indices) {
        val col = cols[colIdx]
        val colLeft = startPadPx + colIdx * pitch
        val colCenterX = colLeft + cellSize * 0.5f

        for (rowIdx in 0 until STATS_DAYS_PER_WEEK) {
            val entry = col.cells[rowIdx] ?: continue
            val cellTop = metrics.gridTopY + rowIdx * pitch
            val cellCenterY = cellTop + cellSize * 0.5f
            val fillColor = colors.fillForLevel(entry.cell.level)
            val isActive = entry.cell.durationMs > 0L

            val verticalBridge = if (isActive && rowIdx < STATS_DAYS_PER_WEEK - 1) {
                val nextEntry = col.cells[rowIdx + 1]
                if (nextEntry != null && nextEntry.cell.durationMs > 0L) {
                    val nextColor = colors.fillForLevel(nextEntry.cell.level)
                    val bridgeColor = lerpColor(fillColor, nextColor, 0.5f).copy(alpha = 0.56f)
                    CachedVerticalBridge(
                        rect = Rect(
                            left = colCenterX - bridgeWidth * 0.5f,
                            top = cellTop + cellSize - bridgeOverlap,
                            right = colCenterX + bridgeWidth * 0.5f,
                            bottom = cellTop + cellSize + cellGap + bridgeOverlap,
                        ),
                        color = bridgeColor,
                    )
                } else {
                    null
                }
            } else {
                null
            }

            val crossWeekTabRight = if (isActive && rowIdx == STATS_DAYS_PER_WEEK - 1 && colIdx + 1 < cols.size) {
                val nextMon = cols[colIdx + 1].cells[0]
                if (nextMon != null && nextMon.cell.durationMs > 0L) {
                    CachedCrossWeekTab(
                        rect = Rect(
                            left = colLeft + cellSize - bridgeOverlap,
                            top = cellCenterY - tabHeight * 0.5f,
                            right = colLeft + cellSize + tabWidth,
                            bottom = cellCenterY + tabHeight * 0.5f,
                        ),
                        cornerRadius = tabCorner,
                        color = fillColor.copy(alpha = 0.56f),
                    )
                } else {
                    null
                }
            } else {
                null
            }

            val crossWeekTabLeft = if (isActive && rowIdx == 0 && colIdx > 0) {
                val prevSun = cols[colIdx - 1].cells[STATS_DAYS_PER_WEEK - 1]
                if (prevSun != null && prevSun.cell.durationMs > 0L) {
                    CachedCrossWeekTab(
                        rect = Rect(
                            left = colLeft - tabWidth,
                            top = cellCenterY - tabHeight * 0.5f,
                            right = colLeft + bridgeOverlap,
                            bottom = cellCenterY + tabHeight * 0.5f,
                        ),
                        cornerRadius = tabCorner,
                        color = fillColor.copy(alpha = 0.56f),
                    )
                } else {
                    null
                }
            } else {
                null
            }

            val cached = CachedHeatmapCell(
                columnIndex = colIdx,
                flatIndex = entry.flatIndex,
                left = colLeft,
                top = cellTop,
                centerX = colCenterX,
                centerY = cellCenterY,
                level = entry.cell.level,
                isToday = entry.cell.isToday,
                fillColor = fillColor,
                verticalBridge = verticalBridge,
                crossWeekTabRight = crossWeekTabRight,
                crossWeekTabLeft = crossWeekTabLeft,
            )
            cells.add(cached)
            flatMap[entry.flatIndex] = cached
        }
    }

    val selectedGlowRadius = cellSize * 0.95f
    val blossomRadius = cellSize * 0.30f
    return YearHerbariumCache(
        metrics = metrics,
        strokes = YearHerbariumStrokes(
            emptyOutline = Stroke(width = 0.85f * density),
            todayRing = Stroke(width = 1.25f * density),
            selectedGap = Stroke(width = 2.6f * density),
            selectedRing = Stroke(width = 1.45f * density),
        ),
        cellCorner = CornerRadius(cellSize * 0.28f),
        bridgeCorner = CornerRadius(bridgeWidth * 0.5f),
        blossomPath = buildRoundedBlossomPath(blossomRadius),
        blossomStamenRadius = blossomRadius * 0.27f,
        selectedGlowRadius = selectedGlowRadius,
        selectedGlowBrush = Brush.radialGradient(
            0.0f to colors.selectedGlow,
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = selectedGlowRadius,
        ),
        monthLabels = monthLabels,
        cells = cells,
        flatIndexToCellPos = flatMap,
    )
}

private fun DrawScope.drawYearHerbarium(
    cache: YearHerbariumCache,
    selectedIndex: Int,
    selectBounce: Float,
    growAnimatables: List<Animatable<Float, *>>,
    visibleLeftPx: Float,
    visibleRightPx: Float,
    colors: HerbariumColors,
) {
    val cellSize = cache.metrics.cellSize
    val cellSizeObj = Size(cellSize, cellSize)

    // 1. 顶部月份边界刻度（仅绘制当前水平视口内）
    for (label in cache.monthLabels) {
        val labelRight = label.x + label.layout.size.width
        if (labelRight < visibleLeftPx || label.x > visibleRightPx) continue
        drawText(
            textLayoutResult = label.layout,
            topLeft = Offset(label.x, label.y),
        )
    }

    // 2. 连续阅读链连桥与跨周衔接耳片（仅绘制视口内格块）
    for (cell in cache.cells) {
        if (cell.left + cellSize < visibleLeftPx || cell.left > visibleRightPx) continue
        val grow = (growAnimatables.getOrNull(cell.columnIndex)?.value ?: 1f).coerceIn(0f, 1f)
        if (grow <= 0.05f) continue

        cell.verticalBridge?.let { bridge ->
            drawRoundRect(
                color = bridge.color.copy(alpha = bridge.color.alpha * grow),
                topLeft = bridge.rect.topLeft,
                size = bridge.rect.size,
                cornerRadius = cache.bridgeCorner,
            )
        }
        cell.crossWeekTabRight?.let { tab ->
            drawRoundRect(
                color = tab.color.copy(alpha = tab.color.alpha * grow),
                topLeft = tab.rect.topLeft,
                size = tab.rect.size,
                cornerRadius = tab.cornerRadius,
            )
        }
        cell.crossWeekTabLeft?.let { tab ->
            drawRoundRect(
                color = tab.color.copy(alpha = tab.color.alpha * grow),
                topLeft = tab.rect.topLeft,
                size = tab.rect.size,
                cornerRadius = tab.cornerRadius,
            )
        }
    }

    // 3. 热力格块与 Lv.4 压花小花
    for (cell in cache.cells) {
        if (cell.flatIndex == selectedIndex) continue
        if (cell.left + cellSize < visibleLeftPx || cell.left > visibleRightPx) continue
        val grow = (growAnimatables.getOrNull(cell.columnIndex)?.value ?: 1f).coerceAtLeast(0f)
        if (grow <= 0.01f) continue
        val cellScale = (0.62f + 0.38f * grow).coerceAtLeast(0.01f)
        val alpha = grow.coerceIn(0f, 1f)

        scale(scale = cellScale, pivot = Offset(cell.centerX, cell.centerY)) {
            drawSpecimenCell(
                cell = cell,
                cellSizeObj = cellSizeObj,
                alpha = alpha,
                cache = cache,
                colors = colors,
            )
        }
    }

    // 4. 选中日高亮浮雕、双环轮廓与星芒聚焦
    val selectedCell = cache.flatIndexToCellPos[selectedIndex]
    if (selectedCell != null &&
        selectedCell.left + cellSize >= visibleLeftPx &&
        selectedCell.left <= visibleRightPx
    ) {
        val grow = (growAnimatables.getOrNull(selectedCell.columnIndex)?.value ?: 1f).coerceAtLeast(0f)
        if (grow > 0.01f) {
            val bounce = selectBounce.coerceAtLeast(0f)
            val popScale = (1f + SELECTED_CELL_POP_EXTRA * bounce) * (0.62f + 0.38f * grow)
            val pivot = Offset(selectedCell.centerX, selectedCell.centerY)

            translate(left = pivot.x, top = pivot.y) {
                drawCircle(
                    brush = cache.selectedGlowBrush,
                    radius = cache.selectedGlowRadius,
                    center = Offset.Zero,
                    alpha = grow.coerceIn(0f, 1f),
                )
            }

            scale(scale = popScale.coerceAtLeast(0.01f), pivot = pivot) {
                drawRoundRect(
                    color = colors.selectedInnerGap,
                    topLeft = Offset(selectedCell.left, selectedCell.top),
                    size = cellSizeObj,
                    cornerRadius = cache.cellCorner,
                    style = cache.strokes.selectedGap,
                )
                drawSpecimenCell(
                    cell = selectedCell,
                    cellSizeObj = cellSizeObj,
                    alpha = grow.coerceIn(0f, 1f),
                    cache = cache,
                    colors = colors,
                )
                drawRoundRect(
                    color = colors.selectedOuterRing,
                    topLeft = Offset(selectedCell.left, selectedCell.top),
                    size = cellSizeObj,
                    cornerRadius = cache.cellCorner,
                    style = cache.strokes.selectedRing,
                )
            }
        }
    }
}

private fun DrawScope.drawSpecimenCell(
    cell: CachedHeatmapCell,
    cellSizeObj: Size,
    alpha: Float,
    cache: YearHerbariumCache,
    colors: HerbariumColors,
) {
    val topLeft = Offset(cell.left, cell.top)
    drawRoundRect(
        color = cell.fillColor.copy(alpha = cell.fillColor.alpha * alpha),
        topLeft = topLeft,
        size = cellSizeObj,
        cornerRadius = cache.cellCorner,
    )
    if (cell.level == 0) {
        drawRoundRect(
            color = colors.level0Stroke.copy(alpha = colors.level0Stroke.alpha * alpha),
            topLeft = topLeft,
            size = cellSizeObj,
            cornerRadius = cache.cellCorner,
            style = cache.strokes.emptyOutline,
        )
    }
    if (cell.level == HEATMAP_MAX_LEVEL) {
        translate(left = cell.centerX, top = cell.centerY) {
            drawPath(
                path = cache.blossomPath,
                color = colors.level4Blossom.copy(alpha = 0.92f * alpha),
            )
            drawCircle(
                color = cell.fillColor.copy(alpha = cell.fillColor.alpha * alpha),
                radius = cache.blossomStamenRadius,
                center = Offset.Zero,
            )
        }
    }
    if (cell.isToday) {
        drawRoundRect(
            color = colors.todayOutline.copy(alpha = colors.todayOutline.alpha * alpha),
            topLeft = topLeft,
            size = cellSizeObj,
            cornerRadius = cache.cellCorner,
            style = cache.strokes.todayRing,
        )
    }
}

// endregion

// region 4. 压花几何图元与图例绘制

// endregion
