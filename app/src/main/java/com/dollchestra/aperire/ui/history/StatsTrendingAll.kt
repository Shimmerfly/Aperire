package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.TrendBarPoint
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.time.LocalTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// region 1. UI 入口与交互状态

private const val HOURS_PER_DAY = 24
private const val HOUR_STEP_RAD = BOTANICAL_TWO_PI / HOURS_PER_DAY
private val SPRIG_GROW_STAGGER = 14.milliseconds
private const val BUD_THRESHOLD_RATIO = 0.34f
private const val SELECTED_SCALE_EXTRA = 0.06f
private const val HUB_TAP_RADIUS_RATIO = 0.86f
private const val CURSOR_ANGLE_SETTLE_EPSILON_RAD = 1e-4f

private object StatsTrendingAllDefaults {
    val DialHeight = 264.dp
    val MinWreathRadius = 76.dp
    val MinInnerHubRadius = 32.dp
    val MaxInnerHubRadius = 38.dp
    val MinSprigSpan = 16.dp
    val WreathRimAllowance = 5.dp
    val CardinalLabelGap = 9.dp
    val MinDragRadius = 10.dp
    val RingDragOuterSlop = 24.dp
    val EdgeFadeWidth = 16.dp
    val ChronicleItemMinWidth = 108.dp
    val ChronicleCorner = 14.dp
}

@Composable
internal fun StatsTrendingAllSection(
    summary: ReadingStatisticsSummary,
    periodAccent: ExpressiveAccentPair,
    hudState: MutableState<HudPillContent?>,
    modifier: Modifier = Modifier,
    onSelectYear: (Int) -> Unit = {},
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val coroutineScope = rememberCoroutineScope()

    val hourlyDurations = remember(summary.hourlyDistributionMs) {
        List(HOURS_PER_DAY) { h -> summary.hourlyDistributionMs.getOrElse(h) { 0L }.coerceAtLeast(0L) }
    }
    val totalHourlyMs = remember(hourlyDurations) { hourlyDurations.sum() }
    val maxHourlyMs = remember(hourlyDurations) { hourlyDurations.maxOrNull()?.coerceAtLeast(0L) ?: 0L }
    val hasAnyReading = maxHourlyMs > 0L

    val peakHour = remember(hourlyDurations, maxHourlyMs) {
        if (maxHourlyMs > 0L) {
            hourlyDurations.indices.maxByOrNull { hourlyDurations[it] } ?: 0
        } else {
            LocalTime.now().hour
        }
    }
    val selectedHourState = remember { mutableIntStateOf(peakHour) }
    val cursorAngleState = remember { mutableFloatStateOf(hourToCenterAngleRad(selectedHourState.intValue)) }
    var cursorAngleJob by remember { mutableStateOf<Job?>(null) }

    var hasSyncedInitialPeak by remember { mutableStateOf(hasAnyReading) }
    LaunchedEffect(hasAnyReading, peakHour) {
        if (!hasSyncedInitialPeak && hasAnyReading) {
            selectedHourState.intValue = peakHour
            hasSyncedInitialPeak = true
            cursorAngleJob?.cancel()
            cursorAngleJob = null
            cursorAngleState.floatValue = hourToCenterAngleRad(peakHour)
        }
    }

    val growAnimatables = remember {
        List(HOURS_PER_DAY) { Animatable(0f) }
    }
    LaunchedEffect(Unit) {
        val initialHour = selectedHourState.intValue
        val ordered = (0 until HOURS_PER_DAY).sortedBy { h ->
            val diff = abs(h - initialHour)
            minOf(diff, HOURS_PER_DAY - diff)
        }
        ordered.forEachIndexed { rank, hour ->
            launch {
                delay(SPRIG_GROW_STAGGER * rank)
                growAnimatables[hour].animateTo(1f, MotionTokens.BouncyInteractiveFloat)
            }
        }
    }

    val selectionAnimatables = rememberSlotSelectionAnimatables(
        key1 = Unit,
        key2 = Unit,
        slotCount = HOURS_PER_DAY,
        selectedIndexState = selectedHourState,
    )

    fun selectHour(hour: Int) {
        if (hour != selectedHourState.intValue) {
            haptics.subtleTick()
            selectedHourState.intValue = hour
        }
    }

    fun snapCursorToAngle(targetAngleRad: Float) {
        cursorAngleJob?.cancel()
        cursorAngleJob = null
        val current = cursorAngleState.floatValue
        cursorAngleState.floatValue = current + normalizeAngleDeltaRad(targetAngleRad - current)
    }

    fun animateCursorToHour(targetHour: Int) {
        cursorAngleJob?.cancel()
        val start = cursorAngleState.floatValue
        val delta = normalizeAngleDeltaRad(hourToCenterAngleRad(targetHour) - start)
        if (abs(delta) < CURSOR_ANGLE_SETTLE_EPSILON_RAD) {
            cursorAngleJob = null
            cursorAngleState.floatValue = start + delta
            return
        }
        val target = start + delta
        cursorAngleJob = coroutineScope.launch {
            animate(
                initialValue = start,
                targetValue = target,
                animationSpec = MotionTokens.SnappyPlacementFloat,
            ) { value, _ ->
                cursorAngleState.floatValue = value
            }
        }
    }

    val colors = remember(colorScheme, periodAccent) {
        createWreathBotanicalColors(colorScheme, periodAccent)
    }
    val cardinalStyle = remember(colors.cardinalText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = colors.cardinalText,
        )
    }
    val cardinalLayouts = remember(cardinalStyle, textMeasurer) {
        listOf("00:00", "06:00", "12:00", "18:00").map { textMeasurer.measure(it, cardinalStyle) }
    }

    val sectionDesc = stringResource(R.string.stats_period_all)

    BindStatsHud(hudState = hudState) {
        val hour = selectedHourState.intValue
        val durationMs = hourlyDurations.getOrElse(hour) { 0L }
        if (durationMs > 0L) {
            HudPillContent(
                text = stringResource(
                    R.string.stats_clock_hour_slot,
                    hour,
                    hour + 1,
                    formatReadingDuration(durationMs),
                ),
                orderKey = summary.anchorEpochDay,
                isActive = true,
            )
        } else {
            HudPillContent(
                text = stringResource(R.string.stats_all_clock_slot_empty, hour, hour + 1),
                orderKey = summary.anchorEpochDay,
                isActive = false,
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {

        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingAllDefaults.DialHeight)
                .padding(horizontal = 16.dp)
                .semantics { contentDescription = sectionDesc },
        ) {
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val dialMetrics = remember(widthPx, heightPx, density.density, cardinalLayouts) {
                createWreathDialMetrics(
                    widthPx = widthPx,
                    heightPx = heightPx,
                    density = density.density,
                    cardinalLayouts = cardinalLayouts,
                )
            }

            val minDragRadiusPx = with(density) { StatsTrendingAllDefaults.MinDragRadius.toPx() }
            val outerSlopPx = with(density) { StatsTrendingAllDefaults.RingDragOuterSlop.toPx() }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .wreathDialGesture(
                        metrics = dialMetrics,
                        peakHour = peakHour,
                        minDragRadiusPx = minDragRadiusPx,
                        outerSlopPx = outerSlopPx,
                        onTapHour = { hour ->
                            selectHour(hour)
                            animateCursorToHour(hour)
                        },
                        onScrubAngle = { angleRad, hour ->
                            snapCursorToAngle(angleRad)
                            selectHour(hour)
                        },
                        onScrubEnd = {
                            animateCursorToHour(selectedHourState.intValue)
                        },
                    )
                    .drawWithCache {
                        val cache = buildWreathBotanicalCache(
                            metrics = dialMetrics,
                            density = this.density,
                            hourlyDurations = hourlyDurations,
                            cardinalLayouts = cardinalLayouts,
                            colors = colors,
                        )

                        onDrawBehind {
                            if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                            drawBotanicalWreathClock(
                                cache = cache,
                                selectedHour = selectedHourState.intValue,
                                cursorAngleRad = cursorAngleState.floatValue,
                                growAnimatables = growAnimatables,
                                selectionAnimatables = selectionAnimatables,
                                colors = colors,
                            )
                        }
                    },
            ) {
                WreathCenterHub(
                    selectedHourProvider = { selectedHourState.intValue },
                    hourlyDurations = hourlyDurations,
                    totalHourlyMs = totalHourlyMs,
                    periodAccent = periodAccent,
                )
            }
        }

        if (summary.allTrend.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            StatsTrendingAllChronicleRow(
                years = summary.allTrend,
                totalSessions = summary.totalSessions,
                longestStreakDays = summary.longestStreakDays,
                periodAccent = periodAccent,
                onSelectYear = onSelectYear,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WreathCenterHub(
    selectedHourProvider: () -> Int,
    hourlyDurations: List<Long>,
    totalHourlyMs: Long,
    periodAccent: ExpressiveAccentPair,
) {
    val colorScheme = MaterialTheme.colorScheme
    val activeHour = selectedHourProvider()
    val activeDuration = hourlyDurations.getOrElse(activeHour) { 0L }
    val sharePct = if (totalHourlyMs > 0L) {
        ((activeDuration * STATS_PERCENT_SCALE) / totalHourlyMs.toFloat()).roundToInt()
    } else {
        0
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = String.format(Locale.ROOT, "%02d:00", activeHour),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (activeDuration > 0L) periodAccent.onContainer else colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.stats_progress_percent, sharePct),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatsTrendingAllChronicleRow(
    years: List<TrendBarPoint>,
    totalSessions: Int,
    longestStreakDays: Int,
    periodAccent: ExpressiveAccentPair,
    onSelectYear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val maxYearMs = remember(years) { years.maxOfOrNull { it.durationMs }?.coerceAtLeast(0L) ?: 0L }
    val scrollState = rememberScrollState()

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.stats_all_clock_chronicle_title),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
            val sessionsLabel = pluralStringResource(R.plurals.stats_all_clock_sessions, totalSessions, totalSessions)
            val streakLabel = stringResource(R.string.stats_kpi_longest_streak_sub, longestStreakDays)
            Text(
                text = stringResource(R.string.stats_all_clock_chronicle_subtitle, sessionsLabel, streakLabel),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (years.size <= 3) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                years.forEach { pt ->
                    ChronicleYearItem(
                        point = pt,
                        ratio = normalizeDurationSqrtRatio(pt.durationMs, maxYearMs),
                        isPeak = maxYearMs > 0L && pt.durationMs == maxYearMs,
                        stackedLabels = years.size > 1,
                        periodAccent = periodAccent,
                        onSelectYear = onSelectYear,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            LaunchedEffect(years.size) {
                scrollState.scrollTo(scrollState.maxValue)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScrollEdgeFade(
                        scrollState = scrollState,
                        backgroundColor = colorScheme.surfaceContainer,
                        fadeWidth = StatsTrendingAllDefaults.EdgeFadeWidth,
                    ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scrollState)
                        .padding(horizontal = 16.dp),
                ) {
                    years.forEach { pt ->
                        ChronicleYearItem(
                            point = pt,
                            ratio = normalizeDurationSqrtRatio(pt.durationMs, maxYearMs),
                            isPeak = maxYearMs > 0L && pt.durationMs == maxYearMs,
                            stackedLabels = true,
                            periodAccent = periodAccent,
                            onSelectYear = onSelectYear,
                            modifier = Modifier.width(StatsTrendingAllDefaults.ChronicleItemMinWidth),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChronicleYearItem(
    point: TrendBarPoint,
    ratio: Float,
    isPeak: Boolean,
    stackedLabels: Boolean,
    periodAccent: ExpressiveAccentPair,
    onSelectYear: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val isActive = point.durationMs > 0L
    val containerColor = if (isPeak) {
        periodAccent.container.copy(alpha = 0.72f)
    } else {
        colorScheme.surfaceContainerHigh
    }
    val trackColor = colorScheme.outlineVariant.copy(alpha = 0.28f)
    val fillColor = when {
        isPeak -> periodAccent.onContainer
        isActive -> periodAccent.onContainer.copy(alpha = 0.62f)
        else -> Color.Transparent
    }
    val yearLabelColor = if (isPeak) periodAccent.onContainer else colorScheme.onSurfaceVariant

    Surface(
        onClick = {
            if (isActive) {
                haptics.click()
                onSelectYear(point.labelKey.toInt())
            }
        },
        enabled = isActive,
        shape = RoundedCornerShape(StatsTrendingAllDefaults.ChronicleCorner),
        color = containerColor,
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(if (stackedLabels) 3.dp else 5.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (stackedLabels) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = point.labelKey.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isPeak || point.isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = yearLabelColor,
                    )
                    if (isActive) {
                        Icon(
                            imageVector = AperireIcons.KeyboardArrowRight,
                            contentDescription = null,
                            tint = yearLabelColor.copy(alpha = 0.68f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    text = formatReadingDuration(point.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isPeak) periodAccent.onContainer else colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = point.labelKey.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isPeak) periodAccent.onContainer else colorScheme.onSurface,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = formatReadingDuration(point.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPeak) periodAccent.onContainer else colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                            Icon(
                                imageVector = AperireIcons.KeyboardArrowRight,
                                contentDescription = null,
                                tint = yearLabelColor.copy(alpha = 0.68f),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
            ) {
                val corner = CornerRadius(size.height * 0.5f)
                val fillWidth = (size.width * ratio.coerceIn(0f, 1f)).let {
                    if (isActive) it.coerceAtLeast(size.height) else 0f
                }
                drawRoundRect(color = trackColor, cornerRadius = corner)
                if (fillWidth > 0f) {
                    drawRoundRect(
                        color = fillColor,
                        size = Size(fillWidth, size.height),
                        cornerRadius = corner,
                    )
                }
            }
        }
    }
}

// endregion

// region 2. 极坐标映射与触摸命中

private enum class WreathDialGestureMode {
    Pending,
    Scrub,
    Yield,
}

internal class WreathDialMetrics(
    val center: Offset,
    val wreathRadius: Float,
    val innerSafeRadius: Float,
    val sprigSpan: Float,
    val minSprigSpan: Float,
    val labelGap: Float,
)

private fun createWreathDialMetrics(
    widthPx: Float,
    heightPx: Float,
    density: Float,
    cardinalLayouts: List<TextLayoutResult>,
): WreathDialMetrics {
    val maxLabelW = cardinalLayouts.maxOfOrNull { it.size.width }?.toFloat() ?: (28f * density)
    val maxLabelH = cardinalLayouts.maxOfOrNull { it.size.height }?.toFloat() ?: (12f * density)
    val labelGap = StatsTrendingAllDefaults.CardinalLabelGap.value * density
    val rimAllowance = StatsTrendingAllDefaults.WreathRimAllowance.value * density

    val maxAvailX = widthPx * 0.5f - maxLabelW - labelGap - rimAllowance - 4f * density
    val maxAvailY = heightPx * 0.5f - maxLabelH - labelGap - rimAllowance - 2f * density
    val wreathRadius = minOf(maxAvailX, maxAvailY).coerceAtLeast(StatsTrendingAllDefaults.MinWreathRadius.value * density)
    val innerSafeRadius = (wreathRadius * 0.36f).coerceIn(
        StatsTrendingAllDefaults.MinInnerHubRadius.value * density,
        StatsTrendingAllDefaults.MaxInnerHubRadius.value * density,
    )
    val sprigSpan = (wreathRadius - innerSafeRadius).coerceAtLeast(24f * density)

    return WreathDialMetrics(
        center = Offset(widthPx * 0.5f, heightPx * 0.5f),
        wreathRadius = wreathRadius,
        innerSafeRadius = innerSafeRadius,
        sprigSpan = sprigSpan,
        minSprigSpan = StatsTrendingAllDefaults.MinSprigSpan.value * density,
        labelGap = labelGap + rimAllowance,
    )
}

/** 环面切向与横向意图进入 1:1 拨盘拖拽；中心圆盘及顶部/底部象限的纯纵向滑动让渡给父级 LazyColumn。 */
private fun Modifier.wreathDialGesture(
    metrics: WreathDialMetrics,
    peakHour: Int,
    minDragRadiusPx: Float,
    outerSlopPx: Float,
    onTapHour: (hour: Int) -> Unit,
    onScrubAngle: (angleRad: Float, hour: Int) -> Unit,
    onScrubEnd: () -> Unit,
): Modifier = pointerInput(metrics, peakHour, minDragRadiusPx, outerSlopPx) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed) return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        var mode = WreathDialGestureMode.Pending
        var ended = false
        var tracking = true

        try {
            while (tracking) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                when {
                    change == null -> tracking = false
                    !change.pressed -> {
                        if (mode == WreathDialGestureMode.Pending &&
                            isWreathTapRelease(down.position, change, slop)
                        ) {
                            resolveWreathTapHour(change.position, metrics, peakHour)?.let(onTapHour)
                        } else if (mode == WreathDialGestureMode.Scrub) {
                            ended = true
                            onScrubEnd()
                        }
                        tracking = false
                    }
                    change.isConsumed -> tracking = false
                    mode == WreathDialGestureMode.Pending -> {
                        if ((change.position - down.position).getDistance() > slop) {
                            if (isWreathDialScrubIntent(down.position, change.position, metrics, outerSlopPx)) {
                                mode = WreathDialGestureMode.Scrub
                                change.consume()
                                dispatchWreathScrubPosition(change.position, metrics, minDragRadiusPx, onScrubAngle)
                            } else {
                                mode = WreathDialGestureMode.Yield
                                tracking = false
                            }
                        }
                    }
                    mode == WreathDialGestureMode.Scrub -> {
                        change.consume()
                        dispatchWreathScrubPosition(change.position, metrics, minDragRadiusPx, onScrubAngle)
                    }
                    else -> tracking = false
                }
            }
        } finally {
            if (mode == WreathDialGestureMode.Scrub && !ended) {
                onScrubEnd()
            }
        }
    }
}

private fun isWreathTapRelease(
    downPosition: Offset,
    upChange: PointerInputChange,
    slopPx: Float,
): Boolean = upChange.changedToUpIgnoreConsumed() &&
    !upChange.isConsumed &&
    (upChange.position - downPosition).getDistance() <= slopPx

private inline fun dispatchWreathScrubPosition(
    position: Offset,
    metrics: WreathDialMetrics,
    minDragRadiusPx: Float,
    onScrubAngle: (angleRad: Float, hour: Int) -> Unit,
) {
    val dx = position.x - metrics.center.x
    val dy = position.y - metrics.center.y
    if (hypot(dx, dy) >= minDragRadiusPx) {
        onScrubAngle(atan2(dy, dx), angleToHour(dx, dy))
    }
}

internal fun isWreathDialScrubIntent(
    downOffset: Offset,
    currentOffset: Offset,
    metrics: WreathDialMetrics,
    outerSlopPx: Float,
): Boolean {
    val downDx = downOffset.x - metrics.center.x
    val downDy = downOffset.y - metrics.center.y
    val downDist = hypot(downDx, downDy)
    val maxRingDist = metrics.wreathRadius + outerSlopPx
    if (downDist > maxRingDist) return false

    val moveX = currentOffset.x - downOffset.x
    val moveY = currentOffset.y - downOffset.y
    val absDx = abs(moveX)
    val absDy = abs(moveY)

    if (downDist < metrics.innerSafeRadius * HUB_TAP_RADIUS_RATIO) {
        return absDx > absDy
    }
    val invDist = 1f / downDist
    val uRx = downDx * invDist
    val uRy = downDy * invDist
    val tangential = abs(moveX * (-uRy) + moveY * uRx)
    val radial = abs(moveX * uRx + moveY * uRy)
    return tangential > radial || absDx > absDy
}

internal fun hourToCenterAngleRad(hour: Int): Float = -BOTANICAL_HALF_PI + (hour + 0.5f) * HOUR_STEP_RAD

internal fun normalizeAngleDeltaRad(delta: Float): Float {
    var d = delta % BOTANICAL_TWO_PI
    if (d > PI) d -= BOTANICAL_TWO_PI
    if (d < -PI) d += BOTANICAL_TWO_PI
    return d
}

internal fun angleToHour(dx: Float, dy: Float): Int {
    val angleFromTop = ((atan2(dy, dx) + BOTANICAL_HALF_PI) % BOTANICAL_TWO_PI + BOTANICAL_TWO_PI) % BOTANICAL_TWO_PI
    return (angleFromTop / HOUR_STEP_RAD).toInt().coerceIn(0, HOURS_PER_DAY - 1)
}

internal fun resolveWreathTapHour(
    offset: Offset,
    metrics: WreathDialMetrics,
    peakHour: Int,
): Int? {
    val dx = offset.x - metrics.center.x
    val dy = offset.y - metrics.center.y
    val dist = hypot(dx, dy)
    if (dist <= metrics.innerSafeRadius * HUB_TAP_RADIUS_RATIO) return peakHour
    if (dist > metrics.wreathRadius + metrics.labelGap * 3f) return null
    return angleToHour(dx, dy)
}

// endregion

// region 3. 花环配色主题与分层绘制

@Immutable
private data class WreathBotanicalColors(
    val botanical: BotanicalPalette,
    val pointerBladeActive: Color,
    val pointerBladeIdle: Color,
    val pointerMidribActive: Color,
    val pointerMidribIdle: Color,
    val pointerCalyxActive: Color,
    val pointerCalyxIdle: Color,
    val cardinalText: Color,
)

private class WreathBotanicalStrokes(
    val vineHighlight: Stroke,
    val leafVein: Stroke,
    val petalOutline: Stroke,
    val crease: Stroke,
    val pointerHalo: Stroke,
    val pointerMidrib: Stroke,
)

private fun createWreathBotanicalColors(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): WreathBotanicalColors {
    val bg = colorScheme.surfaceContainer
    val accent = periodAccent.onContainer
    val accentSoft = periodAccent.container
    return WreathBotanicalColors(
        botanical = createBotanicalPalette(colorScheme, periodAccent),
        pointerBladeActive = lerpColor(accentSoft, accent, 0.36f),
        pointerBladeIdle = lerpColor(bg, colorScheme.onSurfaceVariant, 0.48f),
        pointerMidribActive = accent,
        pointerMidribIdle = lerpColor(bg, colorScheme.onSurface, 0.62f),
        pointerCalyxActive = accent,
        pointerCalyxIdle = lerpColor(bg, colorScheme.onSurfaceVariant, 0.56f),
        cardinalText = colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
    )
}

private fun DrawScope.drawBotanicalWreathClock(
    cache: WreathBotanicalCache,
    selectedHour: Int,
    cursorAngleRad: Float,
    growAnimatables: List<Animatable<Float, *>>,
    selectionAnimatables: List<Animatable<Float, *>>,
    colors: WreathBotanicalColors,
) {
    val strokes = cache.strokes
    val b = colors.botanical

    // 1. 外周四象限时间微标
    for (placement in cache.cardinalPlacements) {
        drawText(textLayoutResult = placement.layout, topLeft = placement.topLeft)
    }

    // 2. 外环有机藤蔓花环（环抱整个时钟外缘）
    val wreath = cache.wreath
    drawPath(wreath.deepPath, color = b.vineDeep)
    drawPath(wreath.twinePath, color = b.vineSecondary)
    drawPath(wreath.primaryPath, color = b.vinePrimary)
    drawPath(wreath.highlightPath, color = b.vinePrimaryHighlight, style = strokes.vineHighlight)
    drawPath(wreath.runnerPath, color = b.vineRunner)
    drawPath(wreath.tendrilsPath, color = b.tendril)
    drawPath(wreath.leavesEvenPath, color = b.leafFrontUnselected)
    drawPath(wreath.leavesOddPath, color = b.leafBackUnselected)
    drawPath(wreath.leafVeinsPath, color = b.leafVein, style = strokes.leafVein)

    // 3. 24 枝自外环向圆心垂落收束的花枝（选中花枝置顶亮起）
    for (h in 0 until HOURS_PER_DAY) {
        if (h == selectedHour) continue
        val sprig = cache.sprigs[h]
        val grow = growAnimatables[h].value
        val selW = selectionAnimatables[h].value
        drawCachedHourSprig(sprig, cache, grow, selW, colors)
    }
    if (selectedHour in cache.sprigs.indices) {
        val sprig = cache.sprigs[selectedHour]
        val grow = growAnimatables[selectedHour].value
        val selW = selectionAnimatables[selectedHour].value
        drawCachedHourSprig(sprig, cache, grow, selW, colors)
    }

    // 4. 自外环节点向圆心垂探的剑叶指针（随选中平滑旋转）
    drawInwardLeafSpirePointer(
        cache = cache,
        cursorAngleRad = cursorAngleRad,
        selectedSprigActive = cache.sprigs.getOrNull(selectedHour)?.isActive == true,
        selectionWeight = selectionAnimatables.getOrNull(selectedHour)?.value ?: 1f,
        colors = colors,
    )
}

private fun DrawScope.drawInwardLeafSpirePointer(
    cache: WreathBotanicalCache,
    cursorAngleRad: Float,
    selectedSprigActive: Boolean,
    selectionWeight: Float,
    colors: WreathBotanicalColors,
) {
    val anchor = cache.wreath.samplePrimaryAtAngle(cursorAngleRad)
    val inwardAngleDeg = cursorAngleRad * RAD_TO_DEG + 180f
    val w = selectionWeight.coerceIn(0f, 1f)
    val activeWeight = if (selectedSprigActive) w else 0f
    val b = colors.botanical

    val bladeColor = lerpColor(colors.pointerBladeIdle, colors.pointerBladeActive, activeWeight)
    val midribColor = lerpColor(colors.pointerMidribIdle, colors.pointerMidribActive, activeWeight)
    val calyxColor = lerpColor(colors.pointerCalyxIdle, colors.pointerCalyxActive, activeWeight)
    val tipPearlColor = if (selectedSprigActive) b.floretTipTint else b.dewHighlightUnselected

    val pointer = cache.leafPointer
    val strokes = cache.strokes

    translate(left = anchor.x, top = anchor.y) {
        drawCircle(
            brush = if (selectedSprigActive) cache.pointerRootGlowActiveBrush else cache.pointerRootGlowIdleBrush,
            radius = cache.pointerRootGlowRadius,
            center = Offset.Zero,
        )

        rotate(degrees = inwardAngleDeg, pivot = Offset.Zero) {
            drawPath(
                path = pointer.bladePath,
                color = b.surfaceBg.copy(alpha = 0.85f),
                style = strokes.pointerHalo,
            )
            drawPath(path = pointer.bladePath, color = bladeColor)
            drawPath(
                path = pointer.bladePath,
                color = midribColor.copy(alpha = 0.45f),
                style = strokes.petalOutline,
            )
            drawPath(
                path = pointer.midribPath,
                color = midribColor,
                style = strokes.pointerMidrib,
            )
            drawPath(path = pointer.calyxPath, color = calyxColor)
            drawCircle(
                color = midribColor,
                radius = pointer.tipPearlRadius,
                center = pointer.tipPearlCenter,
            )
            drawCircle(
                color = tipPearlColor.copy(alpha = 0.85f),
                radius = pointer.tipPearlRadius * 0.48f,
                center = pointer.tipGlintCenter,
            )
        }
    }
}

private fun DrawScope.drawCachedHourSprig(
    sprig: CachedHourSprig,
    cache: WreathBotanicalCache,
    grow: Float,
    selW: Float,
    colors: WreathBotanicalColors,
) {
    val g = grow.coerceAtLeast(0f)
    if (g <= 0.01f) return
    val gClamped = g.coerceIn(0f, 1f)
    val w = selW.coerceIn(0f, 1f)

    if (sprig.isActive && w > 0.02f) {
        drawCircle(
            brush = sprig.auraBrush,
            radius = sprig.auraRadius,
            center = sprig.auraCenter,
            alpha = w * gClamped,
        )
    }

    val selectBoost = 1f + SELECTED_SCALE_EXTRA * w
    val scaleRadial = (g * selectBoost).coerceAtLeast(0.01f)
    val scaleLateral = (if (sprig.isActive) (0.72f + 0.28f * g) else (0.78f + 0.22f * g)).coerceAtLeast(0.01f) * selectBoost

    val b = colors.botanical
    val stemColor = lerpColor(b.stemUnselected, b.stemSelected, w)
    val leafBackColor = lerpColor(b.leafBackUnselected, b.leafBackSelected, w)
    val leafFrontColor = lerpColor(b.leafFrontUnselected, b.leafFrontSelected, w)
    val floretBackColor = lerpColor(b.floretBackUnselected, b.floretBackSelected, w)
    val floretMidColor = lerpColor(b.floretMidUnselected, b.floretMidSelected, w)
    val floretFrontColor = lerpColor(b.floretFrontUnselected, b.floretFrontSelected, w)
    val budColor = lerpColor(b.budUnselected, b.budSelected, w)
    val berryColor = lerpColor(b.berryUnselected, b.berrySelected, w)
    val dewdropColor = lerpColor(b.dewdropUnselected, b.dewdropSelected, w)
    val dewHighlightColor = lerpColor(b.dewHighlightUnselected, b.dewHighlightSelected, w)
    val petalOutlineColor = if (w > 0.5f) b.petalOutlineSelected else b.petalOutlineUnselected
    val showCrease = w > 0.45f
    val strokes = cache.strokes

    translate(left = sprig.anchor.x, top = sprig.anchor.y) {
        rotate(degrees = sprig.inwardAngleDeg, pivot = Offset.Zero) {
            scale(scaleX = scaleRadial, scaleY = scaleLateral, pivot = Offset.Zero) {
                drawPath(sprig.backLeavesPath, color = leafBackColor)
                drawPath(sprig.stemPath, color = stemColor)
                drawPath(sprig.backPetalsPath, color = floretBackColor)
                drawPath(sprig.backPetalsPath, color = petalOutlineColor, style = strokes.petalOutline)

                drawPath(sprig.frontLeavesPath, color = leafFrontColor)
                drawPath(sprig.leafVeinsPath, color = b.leafVein, style = strokes.leafVein)

                drawPath(sprig.midPetalsPath, color = floretMidColor)
                drawPath(sprig.midPetalsPath, color = petalOutlineColor, style = strokes.petalOutline)

                drawPath(sprig.frontPetalsPath, color = floretFrontColor)
                drawPath(sprig.frontPetalsPath, color = petalOutlineColor, style = strokes.petalOutline)

                drawPath(sprig.budsPath, color = budColor)
                drawPath(sprig.budsPath, color = petalOutlineColor, style = strokes.petalOutline)

                if (showCrease) {
                    drawPath(sprig.creasesPath, color = b.creaseSelected, style = strokes.crease)
                }

                for (berry in sprig.berries) {
                    drawCircle(color = berryColor, radius = berry.radius, center = berry.pos)
                }

                sprig.dewdrop?.let { dew ->
                    if (w > 0.02f) {
                        translate(left = dew.center.x, top = dew.center.y) {
                            drawCircle(
                                brush = cache.dewGlowBrush,
                                radius = cache.dewGlowRadius,
                                center = Offset.Zero,
                                alpha = w * gClamped,
                            )
                        }
                    }
                    drawPath(dew.path, color = dewdropColor)
                    drawCircle(
                        color = dewHighlightColor.copy(alpha = 0.65f + 0.25f * w),
                        radius = dew.glintRadius,
                        center = dew.glintPos,
                    )
                }
            }
        }
    }
}

// endregion

// region 4. 外环藤蔓、内收花枝与剑叶指针缓存构建

private class CachedCardinalPlacement(
    val topLeft: Offset,
    val layout: TextLayoutResult,
)

private class CachedLeafPointer(
    val bladePath: Path,
    val midribPath: Path,
    val calyxPath: Path,
    val tipPearlCenter: Offset,
    val tipGlintCenter: Offset,
    val tipPearlRadius: Float,
)

private class CachedWreathRing(
    val center: Offset,
    val primaryPoints: List<Offset>,
    val deepPath: Path,
    val twinePath: Path,
    val primaryPath: Path,
    val highlightPath: Path,
    val runnerPath: Path,
    val tendrilsPath: Path,
    val leavesEvenPath: Path,
    val leavesOddPath: Path,
    val leafVeinsPath: Path,
) {
    fun samplePrimaryAtAngle(angleRad: Float): Offset {
        if (primaryPoints.isEmpty()) return center
        val normAngle = ((angleRad + BOTANICAL_HALF_PI) % BOTANICAL_TWO_PI + BOTANICAL_TWO_PI) % BOTANICAL_TWO_PI
        val u = normAngle / BOTANICAL_TWO_PI
        val idxF = u * primaryPoints.size
        val idx0 = idxF.toInt() % primaryPoints.size
        val idx1 = (idx0 + 1) % primaryPoints.size
        val f = idxF - idxF.toInt()
        return lerpOffset(primaryPoints[idx0], primaryPoints[idx1], f)
    }
}

private class CachedHourSprig(
    val anchor: Offset,
    val inwardAngleDeg: Float,
    val isActive: Boolean,
    val auraCenter: Offset,
    val auraRadius: Float,
    val auraBrush: Brush,
    val stemPath: Path,
    val backLeavesPath: Path,
    val frontLeavesPath: Path,
    val leafVeinsPath: Path,
    val backPetalsPath: Path,
    val midPetalsPath: Path,
    val frontPetalsPath: Path,
    val budsPath: Path,
    val creasesPath: Path,
    val berries: List<BotanicalDot>,
    val dewdrop: DewdropGeometry?,
)

private class WreathBotanicalCache(
    val strokes: WreathBotanicalStrokes,
    val wreath: CachedWreathRing,
    val leafPointer: CachedLeafPointer,
    val cardinalPlacements: List<CachedCardinalPlacement>,
    val sprigs: List<CachedHourSprig>,
    val dewGlowBrush: Brush,
    val dewGlowRadius: Float,
    val pointerRootGlowActiveBrush: Brush,
    val pointerRootGlowIdleBrush: Brush,
    val pointerRootGlowRadius: Float,
)

private fun buildWreathBotanicalCache(
    metrics: WreathDialMetrics,
    density: Float,
    hourlyDurations: List<Long>,
    cardinalLayouts: List<TextLayoutResult>,
    colors: WreathBotanicalColors,
): WreathBotanicalCache {
    val maxHourlyMs = hourlyDurations.maxOrNull()?.coerceAtLeast(0L) ?: 0L
    val wreath = buildCachedWreathRing(
        center = metrics.center,
        wreathRadius = metrics.wreathRadius,
        density = density,
        hourlyDurations = hourlyDurations,
    )

    val cx = metrics.center.x
    val cy = metrics.center.y
    val rimR = metrics.wreathRadius
    val gap = metrics.labelGap
    val topL = cardinalLayouts[0]
    val rightL = cardinalLayouts[1]
    val bottomL = cardinalLayouts[2]
    val leftL = cardinalLayouts[3]
    val cardinalPlacements = listOf(
        CachedCardinalPlacement(Offset(cx - topL.size.width * 0.5f, cy - rimR - gap - topL.size.height), topL),
        CachedCardinalPlacement(Offset(cx + rimR + gap, cy - rightL.size.height * 0.5f), rightL),
        CachedCardinalPlacement(Offset(cx - bottomL.size.width * 0.5f, cy + rimR + gap), bottomL),
        CachedCardinalPlacement(Offset(cx - rimR - gap - leftL.size.width, cy - leftL.size.height * 0.5f), leftL),
    )

    val accent = colors.botanical.periodAccent.onContainer
    val sprigs = (0 until HOURS_PER_DAY).map { h ->
        val angleRad = hourToCenterAngleRad(h)
        val anchor = wreath.samplePrimaryAtAngle(angleRad)
        val durationMs = hourlyDurations.getOrElse(h) { 0L }
        val ratio = normalizeDurationSqrtRatio(durationMs, maxHourlyMs)
        buildCachedHourSprig(
            hour = h,
            anchor = anchor,
            outerAngleRad = angleRad,
            isActive = durationMs > 0L,
            ratio = ratio,
            metrics = metrics,
            density = density,
            accentColor = accent,
        )
    }

    val leafPointer = buildCachedLeafPointer(metrics = metrics, density = density)
    val dewGlowRadius = 9.5f * density
    val rootGlowRadius = 9f * density

    return WreathBotanicalCache(
        strokes = WreathBotanicalStrokes(
            vineHighlight = Stroke(width = 0.65f * density),
            leafVein = Stroke(width = 0.55f * density, cap = StrokeCap.Round),
            petalOutline = Stroke(width = 0.44f * density),
            crease = Stroke(width = 0.42f * density, cap = StrokeCap.Round),
            pointerHalo = Stroke(width = 2.0f * density, join = StrokeJoin.Round),
            pointerMidrib = Stroke(width = 0.85f * density, cap = StrokeCap.Round),
        ),
        wreath = wreath,
        leafPointer = leafPointer,
        cardinalPlacements = cardinalPlacements,
        sprigs = sprigs,
        dewGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.34f),
            0.45f to accent.copy(alpha = 0.10f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = dewGlowRadius,
        ),
        dewGlowRadius = dewGlowRadius,
        pointerRootGlowActiveBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.46f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = rootGlowRadius,
        ),
        pointerRootGlowIdleBrush = Brush.radialGradient(
            0.0f to colors.botanical.vinePrimary.copy(alpha = 0.30f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = rootGlowRadius,
        ),
        pointerRootGlowRadius = rootGlowRadius,
    )
}

private fun buildCachedLeafPointer(
    metrics: WreathDialMetrics,
    density: Float,
): CachedLeafPointer {
    val len = (metrics.sprigSpan - 4f * density).coerceAtLeast(22f * density)
    val maxHalfW = 2.15f * density
    val tipX = len - 2.6f * density

    val bladePath = Path().apply {
        moveTo(0f, 0f)
        cubicTo(
            len * 0.14f, maxHalfW * 0.95f,
            len * 0.46f, maxHalfW * 0.85f,
            tipX, 0f,
        )
        cubicTo(
            len * 0.46f, -maxHalfW * 0.85f,
            len * 0.14f, -maxHalfW * 0.95f,
            0f, 0f,
        )
        close()
    }

    val midribPath = Path().apply {
        moveTo(1.5f * density, 0f)
        lineTo((tipX - 3.5f * density).coerceAtLeast(4f * density), 0f)
    }

    val calyxReach = 6.5f * density
    val calyxW = 2.6f * density
    val calyxPath = Path().apply {
        moveTo(0f, -1.3f * density)
        quadraticTo(calyxReach * 0.42f, -calyxW, calyxReach, -calyxW * 0.42f)
        quadraticTo(calyxReach * 0.35f, 0f, calyxReach, calyxW * 0.42f)
        quadraticTo(calyxReach * 0.42f, calyxW, 0f, 1.3f * density)
        close()
    }

    val pearlR = 1.45f * density
    val pearlCenter = Offset(len - pearlR, 0f)
    val glintCenter = Offset(pearlCenter.x - pearlR * 0.22f, -pearlR * 0.26f)
    return CachedLeafPointer(
        bladePath = bladePath,
        midribPath = midribPath,
        calyxPath = calyxPath,
        tipPearlCenter = pearlCenter,
        tipGlintCenter = glintCenter,
        tipPearlRadius = pearlR,
    )
}

private fun buildCachedWreathRing(
    center: Offset,
    wreathRadius: Float,
    density: Float,
    hourlyDurations: List<Long>,
): CachedWreathRing {
    val segCount = 120
    val deepPts = ArrayList<Offset>(segCount)
    val deepR = ArrayList<Float>(segCount)
    val twinePts = ArrayList<Offset>(segCount)
    val twineR = ArrayList<Float>(segCount)
    val primaryPts = ArrayList<Offset>(segCount)
    val primaryR = ArrayList<Float>(segCount)
    val runnerPts = ArrayList<Offset>(segCount)
    val runnerR = ArrayList<Float>(segCount)

    for (i in 0 until segCount) {
        val u = i.toFloat() / segCount
        val theta = -BOTANICAL_HALF_PI + u * BOTANICAL_TWO_PI
        val cosT = cos(theta)
        val sinT = sin(theta)

        val rDeep = wreathRadius + 1.3f * density + sin(theta * 5f + 0.4f) * 1.4f * density
        deepPts.add(Offset(center.x + rDeep * cosT, center.y + rDeep * sinT))
        deepR.add((0.68f + 0.20f * sin(theta * 9f + 0.7f)) * density)

        val rTwine = wreathRadius + sin(theta * 7f - 1.1f) * 2.0f * density
        twinePts.add(Offset(center.x + rTwine * cosT, center.y + rTwine * sinT))
        twineR.add((0.80f + 0.24f * cos(theta * 6f - 0.5f)) * density)

        val rPrimary = wreathRadius + sin(theta * 4f + 0.8f) * 1.2f * density
        primaryPts.add(Offset(center.x + rPrimary * cosT, center.y + rPrimary * sinT))
        primaryR.add((1.15f + 0.30f * sin(theta * 8f + 1.3f)) * density)

        val rRunner = wreathRadius - 1.2f * density + cos(theta * 6f + 2.1f) * 2.1f * density
        runnerPts.add(Offset(center.x + rRunner * cosT, center.y + rRunner * sinT))
        runnerR.add((0.46f + 0.16f * sin(theta * 11f)) * density)
    }

    val deepPath = Path().also { traceClosedVineRibbon(it, deepPts, deepR) }
    val twinePath = Path().also { traceClosedVineRibbon(it, twinePts, twineR) }
    val primaryPath = Path().also { traceClosedVineRibbon(it, primaryPts, primaryR) }
    val runnerPath = Path().also { traceClosedVineRibbon(it, runnerPts, runnerR) }
    val highlightPath = Path().apply {
        for (i in 0 until segCount) {
            val pt = primaryPts[i]
            val dir = (pt - center).norm()
            val edge = pt + dir * (primaryR[i] * 0.45f)
            if (i == 0) moveTo(edge.x, edge.y) else lineTo(edge.x, edge.y)
        }
        close()
    }

    val tendrilsPath = Path()
    val leavesEvenPath = Path()
    val leavesOddPath = Path()
    val leafVeinsPath = Path()

    val tendrilCount = 12
    for (i in 0 until tendrilCount) {
        val hourIdx = (i * 2) % HOURS_PER_DAY
        if (hourlyDurations.getOrElse(hourIdx) { 0L } > 0L && botanicalHash01(i, 17) > 0.40f) continue
        val theta = -BOTANICAL_HALF_PI + (i.toFloat() / tendrilCount) * BOTANICAL_TWO_PI + (botanicalHash01(i, 23) - 0.5f) * 0.14f
        val uIdx = (((theta + BOTANICAL_HALF_PI) / BOTANICAL_TWO_PI * segCount).roundToInt() % segCount + segCount) % segCount
        val origin = runnerPts[uIdx]
        val inwardRadial = Offset(-cos(theta), -sin(theta))
        val tan = Offset(-sin(theta), cos(theta))
        val curlSign = if (i % 2 == 0) 1f else -1f
        val reach = (6.8f + botanicalHash01(i, 31) * 4.5f) * density
        appendTendril(
            targetPath = tendrilsPath,
            origin = origin,
            dir = (inwardRadial * 0.62f + tan * (0.48f * curlSign)).norm(),
            reach = reach,
            turns = 1.35f,
            curlSign = curlSign,
            startRadius = 0.52f * density,
            density = density,
        )
    }

    val wreathLeafCount = 18
    for (i in 0 until wreathLeafCount) {
        val theta = -BOTANICAL_HALF_PI + (i.toFloat() / wreathLeafCount) * BOTANICAL_TWO_PI + 0.11f
        val uIdx = (((theta + BOTANICAL_HALF_PI) / BOTANICAL_TWO_PI * segCount).roundToInt() % segCount + segCount) % segCount
        val origin = primaryPts[uIdx]
        val radial = Offset(cos(theta), sin(theta))
        val tan = Offset(-sin(theta), cos(theta))
        val outBias = if (i % 3 == 0) 0.28f else -0.45f
        val dirSign = if (botanicalHash01(i, 43) > 0.5f) 1f else -1f
        val leafDir = (radial * outBias + tan * dirSign).norm()
        val leafLen = (7.5f + botanicalHash01(i, 53) * 3.8f) * density
        val leafW = (1.50f + botanicalHash01(i, 59) * 0.55f) * density
        appendLanceolateLeaf(
            leafPath = if (i % 2 == 0) leavesEvenPath else leavesOddPath,
            veinPath = leafVeinsPath,
            origin = origin,
            dir = leafDir,
            length = leafLen,
            halfWidth = leafW,
            bend = (botanicalHash01(i, 61) - 0.5f) * 1.8f * density,
        )
    }

    return CachedWreathRing(
        center = center,
        primaryPoints = primaryPts,
        deepPath = deepPath,
        twinePath = twinePath,
        primaryPath = primaryPath,
        highlightPath = highlightPath,
        runnerPath = runnerPath,
        tendrilsPath = tendrilsPath,
        leavesEvenPath = leavesEvenPath,
        leavesOddPath = leavesOddPath,
        leafVeinsPath = leafVeinsPath,
    )
}

private fun buildCachedHourSprig(
    hour: Int,
    anchor: Offset,
    outerAngleRad: Float,
    isActive: Boolean,
    ratio: Float,
    metrics: WreathDialMetrics,
    density: Float,
    accentColor: Color,
): CachedHourSprig {
    val stemPath = Path()
    val backLeavesPath = Path()
    val frontLeavesPath = Path()
    val leafVeinsPath = Path()
    val backPetalsPath = Path()
    val midPetalsPath = Path()
    val frontPetalsPath = Path()
    val budsPath = Path()
    val creasesPath = Path()
    val berries = ArrayList<BotanicalDot>()

    val swaySign = if (hour % 2 == 0) 1f else -1f
    val inwardAngleRad = outerAngleRad + PI.toFloat()
    val inwardAngleDeg = inwardAngleRad * RAD_TO_DEG

    if (!isActive) {
        val angleTilt = 0.40f * swaySign
        val leafDir = Offset(cos(angleTilt), sin(angleTilt)).norm()
        val leafLen = (5.8f + botanicalHash01(hour, 101) * 2.4f) * density
        val leafW = 1.50f * density
        appendLanceolateLeaf(backLeavesPath, leafVeinsPath, Offset.Zero, leafDir, leafLen, leafW, 0.9f * swaySign * density)
        val budDir = Offset(1f, -0.22f * swaySign).norm()
        appendBotanicalBud(budsPath, Offset(1.2f * density, 0f), budDir, 4.0f * density, 1.50f * density)

        val auraBrush = Brush.radialGradient(0f to Color.Transparent, 1f to Color.Transparent, center = anchor, radius = 1f)
        return CachedHourSprig(
            anchor = anchor,
            inwardAngleDeg = inwardAngleDeg,
            isActive = false,
            auraCenter = anchor,
            auraRadius = 1f,
            auraBrush = auraBrush,
            stemPath = stemPath,
            backLeavesPath = backLeavesPath,
            frontLeavesPath = frontLeavesPath,
            leafVeinsPath = leafVeinsPath,
            backPetalsPath = backPetalsPath,
            midPetalsPath = midPetalsPath,
            frontPetalsPath = frontPetalsPath,
            budsPath = budsPath,
            creasesPath = creasesPath,
            berries = berries,
            dewdrop = null,
        )
    }

    val nominalLen = (metrics.sprigSpan * ratio.coerceIn(0f, 1f)).coerceAtLeast(metrics.minSprigSpan)
    val swayAmp = (1.8f + (nominalLen / (64f * density)).coerceIn(0f, 1f) * 3.0f) * density * swaySign
    val p0 = Offset.Zero
    val p1 = Offset(nominalLen * 0.34f, swayAmp * 0.55f)
    val p2 = Offset(nominalLen * 0.68f, -swayAmp * 0.45f)
    val tipShift = if (ratio < BUD_THRESHOLD_RATIO) 4.2f * density else 5.5f * density
    val p3 = Offset((nominalLen - tipShift).coerceAtLeast(6f * density), swayAmp * 0.14f)

    buildTaperedCubicStem(stemPath, p0, p1, p2, p3, 0.92f * density, 0.28f * density, steps = 12)

    val basalLen = minOf(nominalLen * 0.40f, 14.5f * density)
    appendLanceolateLeaf(
        backLeavesPath,
        leafVeinsPath,
        Offset(1.0f * density, 0f),
        Offset(0.70f, -0.70f * swaySign),
        basalLen,
        2.05f * density,
        -1.2f * swaySign * density,
    )
    appendLanceolateLeaf(
        frontLeavesPath,
        leafVeinsPath,
        evalCubic(p0, p1, p2, p3, 0.20f),
        Offset(0.74f, 0.66f * swaySign),
        basalLen * 0.88f,
        1.80f * density,
        1.1f * swaySign * density,
    )

    var dewdrop: DewdropGeometry? = null

    if (ratio < BUD_THRESHOLD_RATIO) {
        val mainTan = evalCubicTangent(p0, p1, p2, p3, 1f)
        val budLen = minOf(4.8f * density, nominalLen * 0.30f)
        appendBotanicalBud(budsPath, p3, mainTan, budLen, minOf(2.0f * density, budLen * 0.45f))

        val sidePt = evalCubic(p0, p1, p2, p3, 0.62f)
        val sideDir = Offset(0.76f, -0.60f * swaySign).norm()
        val sideReach = minOf(3.2f * density, nominalLen * 0.18f)
        stemPath.moveTo(sidePt.x, sidePt.y)
        val sideTip = sidePt + sideDir * sideReach
        stemPath.quadraticTo(sidePt.x + sideReach * 0.42f, sidePt.y - swaySign * sideReach * 0.34f, sideTip.x, sideTip.y)
        appendBotanicalBud(budsPath, sideTip, sideDir, minOf(3.4f * density, nominalLen * 0.22f), 1.45f * density)

        berries.add(
            BotanicalDot(
                evalCubic(p0, p1, p2, p3, 0.48f) + Offset(0.5f * density, 2.1f * swaySign * density),
                0.70f * density,
            ),
        )
    } else {
        val bloomIntensity = ((ratio - BUD_THRESHOLD_RATIO) / (1f - BUD_THRESHOLD_RATIO)).coerceIn(0f, 1f)
        val clusterCount = if (bloomIntensity > 0.50f) 5 else 3
        val baseFloretScale = 0.86f + bloomIntensity * 0.28f

        for (idx in 0 until clusterCount) {
            val u = 0.36f + (idx.toFloat() / (clusterCount - 1).coerceAtLeast(1)) * 0.54f
            val basePt = evalCubic(p0, p1, p2, p3, u)
            val tangent = evalCubicTangent(p0, p1, p2, p3, u)
            val side = if (idx % 2 == 0) swaySign else -swaySign
            val isTip = idx == clusterCount - 1
            val flowerOrigin = if (isTip) p3 else basePt + Offset(0.4f * density, side * 1.5f * density)
            val flowerAxis = if (isTip) {
                tangent
            } else {
                (tangent * 0.78f + Offset(0f, side * 0.62f)).norm()
            }
            val taperRatio = 1.0f - (idx.toFloat() / clusterCount) * 0.32f
            val sizeFactor = taperRatio * baseFloretScale

            if (isTip) {
                appendBotanicalBud(budsPath, flowerOrigin, flowerAxis, 4.2f * density * sizeFactor, 1.80f * density * sizeFactor)
            } else {
                appendRadialBlossom(
                    backPath = backPetalsPath,
                    midPath = midPetalsPath,
                    frontPath = frontPetalsPath,
                    creasePath = creasesPath,
                    origin = flowerOrigin,
                    axisDir = flowerAxis,
                    sideSign = side,
                    petalLength = 5.8f * density * sizeFactor,
                    petalWidth = 2.6f * density * sizeFactor,
                )
            }
        }

        for (b in 0 until 2) {
            val uB = 0.34f + b * 0.24f
            val bSide = if (b % 2 == 0) -swaySign else swaySign
            val bPt = evalCubic(p0, p1, p2, p3, uB) + Offset(0.6f * density, bSide * (2.8f + b * 0.5f) * density)
            berries.add(BotanicalDot(bPt, (0.64f + bloomIntensity * 0.20f) * density))
        }

        val tipTan = evalCubicTangent(p0, p1, p2, p3, 1f)
        val dewR = (1.05f + bloomIntensity * 0.42f) * density
        val dewStart = p3 + tipTan * (1.8f * density)
        dewdrop = buildDewdropGeometry(dewStart, tipTan, dewR)
    }

    val auraDist = nominalLen * 0.56f
    val auraCenter = anchor + Offset(cos(inwardAngleRad) * auraDist, sin(inwardAngleRad) * auraDist)
    val auraRadius = maxOf(18f * density, nominalLen * 0.52f)
    val auraBrush = Brush.radialGradient(
        0.0f to accentColor.copy(alpha = 0.16f),
        0.55f to accentColor.copy(alpha = 0.05f),
        1.0f to Color.Transparent,
        center = auraCenter,
        radius = auraRadius,
    )

    return CachedHourSprig(
        anchor = anchor,
        inwardAngleDeg = inwardAngleDeg,
        isActive = true,
        auraCenter = auraCenter,
        auraRadius = auraRadius,
        auraBrush = auraBrush,
        stemPath = stemPath,
        backLeavesPath = backLeavesPath,
        frontLeavesPath = frontLeavesPath,
        leafVeinsPath = leafVeinsPath,
        backPetalsPath = backPetalsPath,
        midPetalsPath = midPetalsPath,
        frontPetalsPath = frontPetalsPath,
        budsPath = budsPath,
        creasesPath = creasesPath,
        berries = berries,
        dewdrop = dewdrop,
    )
}

// endregion

// region 5. 程序化植物几何与矢量数学细节

private fun appendRadialBlossom(
    backPath: Path,
    midPath: Path,
    frontPath: Path,
    creasePath: Path,
    origin: Offset,
    axisDir: Offset,
    sideSign: Float,
    petalLength: Float,
    petalWidth: Float,
) {
    val uAxis = axisDir.norm()
    val uNrm = uAxis.perp() * sideSign

    appendSinglePetal(
        path = backPath,
        origin = origin,
        dir = (uAxis * 0.74f - uNrm * 0.68f).norm(),
        length = petalLength * 0.92f,
        halfWidth = petalWidth * 0.62f,
        bend = -petalWidth * 0.20f * sideSign,
    )
    appendSinglePetal(
        path = midPath,
        origin = origin,
        dir = (uAxis * 0.88f + uNrm * 0.48f).norm(),
        length = petalLength,
        halfWidth = petalWidth * 0.68f,
        bend = petalWidth * 0.22f * sideSign,
    )
    appendSinglePetal(
        path = frontPath,
        origin = origin,
        dir = uAxis,
        length = petalLength * 0.86f,
        halfWidth = petalWidth * 0.56f,
        bend = 0f,
    )
    val c0 = origin + uAxis * (petalLength * 0.18f)
    val c1 = origin + uAxis * (petalLength * 0.68f)
    creasePath.moveTo(c0.x, c0.y)
    creasePath.lineTo(c1.x, c1.y)
}

private fun appendSinglePetal(
    path: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    bend: Float,
) {
    val uDir = dir.norm()
    val uNrm = uDir.perp()
    val tip = origin + uDir * length
    val c1R = origin + uDir * (length * 0.34f) + uNrm * (halfWidth * 1.15f + bend * 0.45f)
    val c2R = origin + uDir * (length * 0.78f) + uNrm * (halfWidth * 0.72f + bend * 0.82f)
    val c2L = origin + uDir * (length * 0.78f) + uNrm * (-halfWidth * 0.72f + bend * 0.82f)
    val c1L = origin + uDir * (length * 0.34f) + uNrm * (-halfWidth * 1.15f + bend * 0.45f)
    path.moveTo(origin.x, origin.y)
    path.cubicTo(c1R.x, c1R.y, c2R.x, c2R.y, tip.x, tip.y)
    path.cubicTo(c2L.x, c2L.y, c1L.x, c1L.y, origin.x, origin.y)
    path.close()
}

private fun traceClosedVineRibbon(
    path: Path,
    points: List<Offset>,
    radii: List<Float>,
) {
    val n = points.size
    if (n < 3) return
    path.reset()
    val outer = ArrayList<Offset>(n)
    val inner = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val prev = points[(i - 1 + n) % n]
        val next = points[(i + 1) % n]
        val tan = (next - prev).norm()
        val nrm = tan.perp()
        val r = radii[i]
        outer.add(points[i] + nrm * r)
        inner.add(points[i] - nrm * r)
    }

    path.moveTo(outer[0].x, outer[0].y)
    for (i in 1 until n) {
        path.lineTo(outer[i].x, outer[i].y)
    }
    path.close()

    path.moveTo(inner[n - 1].x, inner[n - 1].y)
    for (i in n - 2 downTo 0) {
        path.lineTo(inner[i].x, inner[i].y)
    }
    path.close()
}

// endregion
