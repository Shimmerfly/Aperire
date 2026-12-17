package com.dollchestra.aperire.ui.history

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.domain.stats.StatsPeriod
import com.dollchestra.aperire.domain.stats.canStepStatsForward
import com.dollchestra.aperire.ui.components.personaRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val STATS_MINUTE_MS = 60_000L
internal const val STATS_HOUR_MS = 3_600_000L
internal const val STATS_DAYS_PER_WEEK = 7
internal const val STATS_PERCENT_SCALE = 100f
internal val STATS_HUD_ROW_MIN_HEIGHT = 30.dp
private const val SHARED_TEXT_MEASURER_CACHE_SIZE = 96

// region 1. 趋势分析总览入口与 HUD 指示器 (Layer 1 - Public Entry Points & HUD)

@Composable
internal fun periodAccentFor(period: StatsPeriod): ExpressiveAccentPair {
    val accents = MaterialTheme.accentColors
    return when (period) {
        StatsPeriod.Day -> accents[ExpressiveAccent.Coral]
        StatsPeriod.Week -> accents[ExpressiveAccent.Teal]
        StatsPeriod.Month -> accents[ExpressiveAccent.Blue]
        StatsPeriod.Year -> accents[ExpressiveAccent.Amber]
        StatsPeriod.All -> accents[ExpressiveAccent.Purple]
    }
}

@Composable
fun StatsTrendingSection(
    selectedPeriod: StatsPeriod,
    summary: ReadingStatisticsSummary,
    anchorDate: LocalDate,
    onStepPeriod: (StatsPeriod, Int) -> Unit,
    onSelectAnchorDate: (LocalDate) -> Unit,
    onResetAnchorToToday: () -> Unit,
    modifier: Modifier = Modifier,
    onDrillDownToDay: (Long) -> Unit = {},
    onDrillDownToYear: (Int) -> Unit = {},
    onJumpToTimelineDate: ((Long) -> Unit)? = null,
) {
    val sharedTextMeasurer = rememberTextMeasurer(cacheSize = SHARED_TEXT_MEASURER_CACHE_SIZE)
    val periodAccent = periodAccentFor(selectedPeriod)
    val today = remember(summary.todayEpochDay) {
        if (summary.todayEpochDay > 0L) LocalDate.ofEpochDay(summary.todayEpochDay) else LocalDate.now()
    }
    val hasAnyReading = remember(summary.hourlyDistributionMs) {
        summary.hourlyDistributionMs.any { it > 0L }
    }
    val allPersonaLabel = if (selectedPeriod == StatsPeriod.All && hasAnyReading) {
        stringResource(summary.dominantTimeOfDay.personaRes)
    } else {
        null
    }
    val hudHost = remember { StatsTrendingHudHost() }
    var showDatePicker by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        StatsTrendingHeaderRow(
            selectedPeriod = selectedPeriod,
            anchorDate = anchorDate,
            today = today,
            periodAccent = periodAccent,
            allPersonaLabel = allPersonaLabel,
            hudHost = hudHost,
            onStepPrev = { onStepPeriod(selectedPeriod, -1) },
            onStepNext = { onStepPeriod(selectedPeriod, 1) },
            onOpenPicker = { showDatePicker = true },
            onResetToToday = onResetAnchorToToday,
            onDrillDownToDay = onDrillDownToDay,
            onJumpToTimelineDate = onJumpToTimelineDate,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        Spacer(modifier = Modifier.height(6.dp))

        AnimatedContent(
            targetState = selectedPeriod,
            transitionSpec = {
                fadeIn(
                    animationSpec = tween(
                        durationMillis = 140,
                        easing = MotionTokens.M3DecelerateEasing,
                    ),
                ) togetherWith fadeOut(
                    animationSpec = tween(
                        durationMillis = 80,
                        easing = MotionTokens.M3AccelerateEasing,
                    ),
                )
            },
            label = "stats_trending_anim",
            modifier = Modifier.fillMaxWidth(),
        ) { period ->
            val branchAccent = periodAccentFor(period)
            val periodHudState = hudHost.stateFor(period)
            when (period) {
                StatsPeriod.Day -> {
                    StatsTrendingDaySection(
                        summary = summary,
                        periodAccent = branchAccent,
                        textMeasurer = sharedTextMeasurer,
                        hudState = periodHudState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StatsPeriod.Week -> {
                    StatsTrendingWeekSection(
                        weekTrend = summary.weekTrend,
                        anchorEpochDay = summary.anchorEpochDay,
                        periodAccent = branchAccent,
                        textMeasurer = sharedTextMeasurer,
                        hudState = periodHudState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StatsPeriod.Month -> {
                    StatsTrendingMonthSection(
                        monthTrend = summary.monthTrend,
                        anchorEpochDay = summary.anchorEpochDay,
                        todayEpochDay = summary.todayEpochDay,
                        periodAccent = branchAccent,
                        textMeasurer = sharedTextMeasurer,
                        hudState = periodHudState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StatsPeriod.Year -> {
                    StatsTrendingYearSection(
                        days = summary.annualHeatmapDays,
                        anchorEpochDay = summary.anchorEpochDay,
                        periodAccent = branchAccent,
                        textMeasurer = sharedTextMeasurer,
                        hudState = periodHudState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StatsPeriod.All -> {
                    StatsTrendingAllSection(
                        summary = summary,
                        periodAccent = branchAccent,
                        textMeasurer = sharedTextMeasurer,
                        hudState = periodHudState,
                        onSelectYear = onDrillDownToYear,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showDatePicker && selectedPeriod != StatsPeriod.All) {
        StatsDatePickerSheet(
            selectedPeriod = selectedPeriod,
            anchorDate = anchorDate,
            today = today,
            summary = summary,
            periodAccent = periodAccent,
            onSelectDate = onSelectAnchorDate,
            onJumpToCurrent = onResetAnchorToToday,
            onDismissRequest = { showDatePicker = false },
        )
    }
}

@Composable
private fun StatsTrendingHeaderRow(
    selectedPeriod: StatsPeriod,
    anchorDate: LocalDate,
    today: LocalDate,
    periodAccent: ExpressiveAccentPair,
    allPersonaLabel: String?,
    hudHost: StatsTrendingHudHost,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onOpenPicker: () -> Unit,
    onResetToToday: () -> Unit,
    onDrillDownToDay: (Long) -> Unit,
    onJumpToTimelineDate: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.heightIn(min = STATS_HUD_ROW_MIN_HEIGHT),
    ) {
        if (selectedPeriod != StatsPeriod.All) {
            StatsDateNavigator(
                period = selectedPeriod,
                anchorDate = anchorDate,
                today = today,
                periodAccent = periodAccent,
                onStepPrev = onStepPrev,
                onStepNext = onStepNext,
                onOpenPicker = onOpenPicker,
                onResetToToday = onResetToToday,
            )
        } else if (allPersonaLabel != null) {
            Surface(
                shape = PillShape,
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier.height(STATS_HUD_ROW_MIN_HEIGHT),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = allPersonaLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.width(0.dp))
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            HudTrailingSurface(
                selectedPeriod = selectedPeriod,
                hudHost = hudHost,
                periodAccent = periodAccent,
                onDrillDownToDay = onDrillDownToDay,
                onJumpToTimelineDate = onJumpToTimelineDate,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatsDateNavigator(
    period: StatsPeriod,
    anchorDate: LocalDate,
    today: LocalDate,
    periodAccent: ExpressiveAccentPair,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onOpenPicker: () -> Unit,
    onResetToToday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val canStepForward = remember(anchorDate, period, today) {
        canStepStatsForward(anchorDate, period, today)
    }
    val dateLabel = formatStatsNavigatorLabel(period = period, anchorDate = anchorDate, today = today)
    val prevDesc = stringResource(R.string.stats_date_nav_prev)
    val nextDesc = stringResource(R.string.stats_date_nav_next)
    val pickDesc = stringResource(R.string.stats_date_nav_pick)
    val resetDesc = stringResource(
        when (period) {
            StatsPeriod.Day -> R.string.stats_date_picker_jump_today
            StatsPeriod.Week -> R.string.stats_date_picker_jump_this_week
            StatsPeriod.Month -> R.string.stats_date_picker_jump_this_month
            StatsPeriod.Year -> R.string.stats_date_picker_jump_this_year
            StatsPeriod.All -> R.string.stats_date_picker_jump_today
        },
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        Surface(
            shape = PillShape,
            color = colorScheme.surfaceContainerHigh,
            modifier = Modifier.height(STATS_HUD_ROW_MIN_HEIGHT),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = prevDesc
                        }
                        .clickable {
                            haptics.click()
                            onStepPrev()
                        },
                ) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(PillShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = pickDesc
                        }
                        .combinedClickable(
                            onClick = onOpenPicker,
                            onLongClick = if (canStepForward) {
                                {
                                    haptics.longPress()
                                    onResetToToday()
                                }
                            } else {
                                null
                            },
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    StatsDirectionalPillText(
                        state = DirectionalPillTextState(
                            text = dateLabel,
                            orderKey = anchorDate.toEpochDay(),
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        label = "stats_date_nav_label_anim",
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = nextDesc
                        }
                        .clickable(enabled = canStepForward) {
                            haptics.click()
                            onStepNext()
                        },
                ) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant.copy(alpha = if (canStepForward) 1f else 0.30f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = canStepForward,
            enter = fadeIn(tween(120, easing = MotionTokens.M3DecelerateEasing)) +
                expandHorizontally(
                    animationSpec = MotionTokens.smoothPlacement(),
                    expandFrom = Alignment.Start,
                ),
            exit = fadeOut(tween(80, easing = MotionTokens.M3AccelerateEasing)) +
                shrinkHorizontally(
                    animationSpec = MotionTokens.smoothPlacement(),
                    shrinkTowards = Alignment.Start,
                ),
        ) {
            Surface(
                onClick = {
                    haptics.click()
                    onResetToToday()
                },
                shape = CircleShape,
                color = periodAccent.container,
                modifier = Modifier
                    .size(STATS_HUD_ROW_MIN_HEIGHT)
                    .semantics {
                        role = Role.Button
                        contentDescription = resetDesc
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AperireIcons.Today,
                        contentDescription = null,
                        tint = periodAccent.onContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun formatStatsNavigatorLabel(
    period: StatsPeriod,
    anchorDate: LocalDate,
    today: LocalDate,
): String = when (period) {
    StatsPeriod.Day -> when (anchorDate) {
        today -> stringResource(R.string.history_day_today)
        today.minusDays(1) -> stringResource(R.string.history_day_yesterday)
        else -> {
            val formatter = rememberDateFormatter(if (anchorDate.year == today.year) "MMMd" else "yMMMd")
            formatter.format(anchorDate)
        }
    }
    StatsPeriod.Week -> {
        val mdFormatter = rememberDateFormatter("Md")
        val weekStart = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays((STATS_DAYS_PER_WEEK - 1).toLong())
        stringResource(
            R.string.stats_date_range_format,
            mdFormatter.format(weekStart),
            mdFormatter.format(weekEnd),
        )
    }
    StatsPeriod.Month -> rememberDateFormatter("yMMM").format(anchorDate)
    StatsPeriod.Year -> rememberDateFormatter("y").format(anchorDate)
    StatsPeriod.All -> ""
}

@Immutable
internal data class HudPillContent(
    val text: String,
    val orderKey: Long,
    val isActive: Boolean,
    val textAlpha: Float = 1f,
    val drillDownEpochDay: Long? = null,
)

@Stable
internal class StatsTrendingHudHost {
    private val states = StatsPeriod.entries.associateWith { mutableStateOf<HudPillContent?>(null) }

    fun stateFor(period: StatsPeriod): MutableState<HudPillContent?> = states.getValue(period)
}

@Composable
internal fun BindStatsHud(
    hudState: MutableState<HudPillContent?>,
    resolve: @Composable () -> HudPillContent?,
) {
    val content = resolve()
    SideEffect {
        if (hudState.value != content) {
            hudState.value = content
        }
    }
}

@Immutable
private data class DirectionalPillTextState(
    val text: String,
    val orderKey: Long,
    val fontWeight: FontWeight,
    val color: Color,
)

@Composable
private fun StatsDirectionalPillText(
    state: DirectionalPillTextState,
    style: TextStyle,
    label: String,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = state,
        contentKey = { it.orderKey to it.text },
        contentAlignment = Alignment.Center,
        transitionSpec = {
            if (targetState.orderKey == initialState.orderKey) {
                fadeIn(
                    animationSpec = tween(
                        durationMillis = 100,
                        easing = MotionTokens.M3DecelerateEasing,
                    ),
                ) togetherWith fadeOut(
                    animationSpec = tween(
                        durationMillis = 60,
                        easing = MotionTokens.M3AccelerateEasing,
                    ),
                ) using SizeTransform(
                    clip = true,
                    sizeAnimationSpec = { _, _ -> MotionTokens.SmoothPlacementIntSize },
                )
            } else {
                val direction = if (targetState.orderKey > initialState.orderKey) 1 else -1
                MotionTokens.horizontalSlideTransition(
                    direction = direction,
                    slideRatio = 0.18f,
                    clip = true,
                )
            }
        },
        label = label,
        modifier = modifier,
    ) { current ->
        Text(
            text = current.text,
            style = style,
            fontWeight = current.fontWeight,
            color = current.color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HudTrailingSurface(
    selectedPeriod: StatsPeriod,
    hudHost: StatsTrendingHudHost,
    periodAccent: ExpressiveAccentPair,
    onDrillDownToDay: (Long) -> Unit,
    onJumpToTimelineDate: ((Long) -> Unit)?,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val currentHud = hudHost.stateFor(selectedPeriod).value
    var displayedHud by remember { mutableStateOf(currentHud) }
    SideEffect {
        if (currentHud != null && displayedHud != currentHud) {
            displayedHud = currentHud
        }
    }
    val activeHud = currentHud ?: displayedHud ?: return

    val containerColor by animateColorAsState(
        targetValue = if (activeHud.isActive) periodAccent.container else colorScheme.surfaceContainerHighest,
        animationSpec = tween(
            durationMillis = 140,
            easing = MotionTokens.M3DecelerateEasing,
        ),
        label = "stats_hud_container_color",
    )
    val contentColor = if (activeHud.isActive) {
        periodAccent.onContainer
    } else {
        colorScheme.onSurfaceVariant.copy(alpha = activeHud.textAlpha)
    }
    val drillEpochDay = activeHud.drillDownEpochDay
    val canDrillDown = drillEpochDay != null &&
        (selectedPeriod != StatsPeriod.Day || onJumpToTimelineDate != null)
    val drillActionDesc = if (canDrillDown) {
        stringResource(
            if (selectedPeriod == StatsPeriod.Day) {
                R.string.stats_drill_open_timeline
            } else {
                R.string.stats_drill_open_day
            },
        )
    } else {
        null
    }

    Surface(
        onClick = {
            if (canDrillDown) {
                haptics.click()
                if (selectedPeriod == StatsPeriod.Day) {
                    onJumpToTimelineDate?.invoke(drillEpochDay)
                } else {
                    onDrillDownToDay(drillEpochDay)
                }
            }
        },
        enabled = canDrillDown,
        shape = PillShape,
        color = containerColor,
        modifier = Modifier
            .heightIn(min = STATS_HUD_ROW_MIN_HEIGHT)
            .then(
                if (drillActionDesc != null) {
                    Modifier.semantics { contentDescription = "${activeHud.text}, $drillActionDesc" }
                } else {
                    Modifier
                }
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(
                start = 12.dp,
                end = if (canDrillDown) 8.dp else 12.dp,
                top = 4.dp,
                bottom = 4.dp,
            ),
        ) {
            StatsDirectionalPillText(
                state = DirectionalPillTextState(
                    text = activeHud.text,
                    orderKey = activeHud.orderKey,
                    fontWeight = if (activeHud.isActive) FontWeight.Bold else FontWeight.Medium,
                    color = contentColor,
                ),
                style = MaterialTheme.typography.labelLarge,
                label = "stats_trending_hud_text_anim",
            )
            if (canDrillDown) {
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.78f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

// endregion

// region 2. 交互手势与视口调度算子 (Layer 2 - Scrubbing & Viewport Operators)

internal fun Modifier.horizontalScrubGesture(
    key1: Any?,
    key2: Any? = Unit,
    enabled: Boolean = true,
    onTap: (x: Float, widthPx: Float) -> Unit,
    onScrubStart: (x: Float, widthPx: Float) -> Unit,
    onScrubMove: (x: Float, widthPx: Float) -> Unit,
    onScrubEnd: (x: Float, widthPx: Float) -> Unit,
): Modifier = pointerInput(key1, key2, enabled) {
    if (!enabled) return@pointerInput
    val widthPx = size.width.toFloat()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed) return@awaitEachGesture
        val slop = viewConfiguration.touchSlop
        var mode = ScrubGestureMode.Pending
        var lastX = down.position.x
        var ended = false

        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                if (!change.pressed) {
                    if (mode == ScrubGestureMode.Pending &&
                        change.changedToUpIgnoreConsumed() &&
                        !change.isConsumed &&
                        (change.position - down.position).getDistance() <= slop
                    ) {
                        onTap(change.position.x, widthPx)
                    } else if (mode == ScrubGestureMode.Horizontal) {
                        ended = true
                        onScrubEnd(lastX, widthPx)
                    }
                    break
                }

                if (change.isConsumed) break

                when (mode) {
                    ScrubGestureMode.Pending -> {
                        val absDx = abs(change.position.x - down.position.x)
                        val absDy = abs(change.position.y - down.position.y)
                        if (absDx > slop && absDx > absDy) {
                            mode = ScrubGestureMode.Horizontal
                            change.consume()
                            lastX = change.position.x
                            onScrubStart(lastX, widthPx)
                        } else if (absDy > slop && absDy >= absDx) {
                            mode = ScrubGestureMode.Vertical
                            break
                        }
                    }
                    ScrubGestureMode.Horizontal -> {
                        change.consume()
                        lastX = change.position.x
                        onScrubMove(lastX, widthPx)
                    }
                    ScrubGestureMode.Vertical -> break
                }
            }
        } finally {
            if (mode == ScrubGestureMode.Horizontal && !ended) {
                onScrubEnd(lastX, widthPx)
            }
        }
    }
}

internal fun Modifier.horizontalScrollEdgeFade(
    scrollState: ScrollState,
    backgroundColor: Color,
    fadeWidth: Dp = 20.dp,
): Modifier = drawWithContent {
    drawContent()
    val fadeWidthPx = fadeWidth.toPx()
    val scrollVal = scrollState.value
    val maxScroll = scrollState.maxValue
    val leftFade = if (scrollVal > 0) minOf(scrollVal.toFloat(), fadeWidthPx) else 0f
    val rightFade = if (maxScroll > scrollVal) minOf((maxScroll - scrollVal).toFloat(), fadeWidthPx) else 0f

    if (leftFade > 0f) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(backgroundColor, Color.Transparent),
                startX = 0f,
                endX = leftFade,
            ),
            topLeft = Offset.Zero,
            size = Size(leftFade, size.height),
        )
    }
    if (rightFade > 0f) {
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, backgroundColor),
                startX = size.width - rightFade,
                endX = size.width,
            ),
            topLeft = Offset(size.width - rightFade, 0f),
            size = Size(rightFade, size.height),
        )
    }
}

internal inline fun <T> resolveDefaultSlotIndex(
    items: List<T>,
    isActive: (T) -> Boolean,
    isCurrent: (T) -> Boolean,
    isPreferred: (T) -> Boolean = { false },
    emptyFallback: Int = 0,
): Int {
    if (items.isEmpty()) return emptyFallback
    val preferredIdx = items.indexOfFirst(isPreferred)
    if (preferredIdx != -1) return preferredIdx
    val lastActiveIdx = items.indexOfLast(isActive)
    if (lastActiveIdx != -1) return lastActiveIdx
    val currentIdx = items.indexOfFirst(isCurrent)
    return if (currentIdx != -1) currentIdx else items.lastIndex
}

@Composable
internal fun rememberSlotSelectionAnimatables(
    key1: Any?,
    key2: Any?,
    slotCount: Int,
    selectedIndexState: IntState,
    animationSpec: AnimationSpec<Float> = MotionTokens.SnappyNoBounceFloat,
): List<Animatable<Float, *>> {
    // 仅在 key 变更初始化槽位时读取一次初始索引，避免高频拖拽期间反向订阅导致整张趋势图重组。
    val animatables = remember(key1, key2, slotCount) {
        val initialIdx = selectedIndexState.intValue
        List(slotCount) { idx -> Animatable(if (idx == initialIdx) 1f else 0f) }
    }
    LaunchedEffect(animatables, selectedIndexState, animationSpec) {
        snapshotFlow { selectedIndexState.intValue }.collect { targetIdx ->
            animatables.forEachIndexed { idx, anim ->
                val target = if (idx == targetIdx) 1f else 0f
                if (anim.targetValue != target) {
                    launch { anim.animateTo(target, animationSpec) }
                }
            }
        }
    }
    return animatables
}

internal fun ensureRangeVisibleInScroll(
    scrollState: ScrollState,
    rangeLeftPx: Float,
    rangeRightPx: Float,
    viewportWidthPx: Float,
    edgeMarginPx: Float,
    coroutineScope: CoroutineScope,
) {
    val maxScroll = scrollState.maxValue
    if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) return
    val currentScroll = scrollState.value.toFloat()
    val targetScroll = when {
        rangeLeftPx < currentScroll + edgeMarginPx ->
            (rangeLeftPx - edgeMarginPx).roundToInt().coerceIn(0, maxScroll)
        rangeRightPx > currentScroll + viewportWidthPx - edgeMarginPx ->
            (rangeRightPx - viewportWidthPx + edgeMarginPx).roundToInt().coerceIn(0, maxScroll)
        else -> null
    }
    if (targetScroll != null) {
        coroutineScope.launch {
            scrollState.animateScrollTo(targetScroll, MotionTokens.smoothPlacement())
        }
    }
}

internal class HorizontalEdgeAutoScrollState {
    var isScrubbing by mutableStateOf(false)
    var viewportX: Float = 0f
    var localY: Float = 0f
}

@Composable
internal fun rememberHorizontalEdgeAutoScrollState(): HorizontalEdgeAutoScrollState =
    remember { HorizontalEdgeAutoScrollState() }

@Composable
internal fun HorizontalEdgeAutoScrollEffect(
    state: HorizontalEdgeAutoScrollState,
    scrollState: ScrollState,
    isScrollable: Boolean,
    viewportWidthPx: Float,
    edgeZonePx: Float,
    maxSpeedPx: Float,
    onScrollStep: (contentX: Float, localY: Float) -> Unit,
) {
    val currentOnScrollStep by rememberUpdatedState(onScrollStep)
    LaunchedEffect(state.isScrubbing, isScrollable, viewportWidthPx, edgeZonePx, maxSpeedPx) {
        if (!state.isScrubbing || !isScrollable) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (state.isScrubbing) {
            val nowNanos = withFrameNanos { it }
            val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = nowNanos
            val maxScroll = scrollState.maxValue
            if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) continue

            val vx = state.viewportX
            val scrollDelta = when {
                vx < edgeZonePx && scrollState.value > 0 -> {
                    val factor = ((edgeZonePx - vx) / edgeZonePx).coerceIn(0f, 1f)
                    -(factor * maxSpeedPx * dt)
                }
                vx > viewportWidthPx - edgeZonePx && scrollState.value < maxScroll -> {
                    val factor = ((vx - (viewportWidthPx - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                    factor * maxSpeedPx * dt
                }
                else -> 0f
            }
            if (abs(scrollDelta) > 0.01f) {
                scrollState.scrollBy(scrollDelta)
                currentOnScrollStep(scrollState.value + state.viewportX, state.localY)
            }
        }
    }
}

// endregion

// region 3. 统计轴刻度与数值推导工具 (Layer 4 - Axis Scale & Math Utilities)

internal data class DurationAxisScale(
    val ceilingMs: Long,
    val ticksMs: List<Long>,
)

internal fun normalizeDurationSqrtRatio(durationMs: Long, ceilingMs: Long): Float {
    if (durationMs <= 0L || ceilingMs <= 0L) return 0f
    return sqrt((durationMs.toFloat() / ceilingMs.toFloat()).coerceIn(0f, 1f))
}

internal fun calculateDurationAxisScale(maxDurationMs: Long): DurationAxisScale {
    val m = maxDurationMs
    return when {
        m <= 0L -> DurationAxisScale(
            ceilingMs = STATS_HOUR_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 30 * STATS_MINUTE_MS, STATS_HOUR_MS),
        )
        m <= 15 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 15 * STATS_MINUTE_MS,
            ticksMs = listOf(5 * STATS_MINUTE_MS, 15 * STATS_MINUTE_MS),
        )
        m <= 30 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 30 * STATS_MINUTE_MS,
            ticksMs = listOf(10 * STATS_MINUTE_MS, 30 * STATS_MINUTE_MS),
        )
        m <= 45 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 45 * STATS_MINUTE_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 45 * STATS_MINUTE_MS),
        )
        m <= STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = STATS_HOUR_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 30 * STATS_MINUTE_MS, STATS_HOUR_MS),
        )
        m <= 90 * STATS_MINUTE_MS -> DurationAxisScale(
            ceilingMs = 90 * STATS_MINUTE_MS,
            ticksMs = listOf(15 * STATS_MINUTE_MS, 45 * STATS_MINUTE_MS, 90 * STATS_MINUTE_MS),
        )
        m <= 2 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 2 * STATS_HOUR_MS,
            ticksMs = listOf(30 * STATS_MINUTE_MS, STATS_HOUR_MS, 2 * STATS_HOUR_MS),
        )
        m <= 3 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 3 * STATS_HOUR_MS,
            ticksMs = listOf(30 * STATS_MINUTE_MS, STATS_HOUR_MS, 3 * STATS_HOUR_MS),
        )
        m <= 4 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 4 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 2 * STATS_HOUR_MS, 4 * STATS_HOUR_MS),
        )
        m <= 5 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 5 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 2 * STATS_HOUR_MS, 5 * STATS_HOUR_MS),
        )
        m <= 6 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 6 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 3 * STATS_HOUR_MS, 6 * STATS_HOUR_MS),
        )
        m <= 8 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 8 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 4 * STATS_HOUR_MS, 8 * STATS_HOUR_MS),
        )
        m <= 12 * STATS_HOUR_MS -> DurationAxisScale(
            ceilingMs = 12 * STATS_HOUR_MS,
            ticksMs = listOf(STATS_HOUR_MS, 4 * STATS_HOUR_MS, 12 * STATS_HOUR_MS),
        )
        else -> {
            val totalHours = (m + STATS_HOUR_MS - 1L) / STATS_HOUR_MS
            val ceiling = totalHours * STATS_HOUR_MS
            val quarterHours = (totalHours / 4L).coerceAtLeast(1L)
            val halfHours = (totalHours / 2L).coerceAtLeast(2L)
            DurationAxisScale(
                ceilingMs = ceiling,
                ticksMs = listOf(quarterHours * STATS_HOUR_MS, halfHours * STATS_HOUR_MS, ceiling),
            )
        }
    }
}

@Composable
internal fun formatDurationScaleTick(tickMs: Long): String {
    val totalMinutes = (tickMs / STATS_MINUTE_MS).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> stringResource(R.string.history_duration_hours_minutes, hours, minutes)
        hours > 0 -> stringResource(R.string.history_duration_hours_only, hours)
        else -> stringResource(R.string.history_duration_minutes_only, minutes)
    }
}

internal enum class ScrubGestureMode {
    Pending,
    Horizontal,
    Vertical,
}

// endregion
