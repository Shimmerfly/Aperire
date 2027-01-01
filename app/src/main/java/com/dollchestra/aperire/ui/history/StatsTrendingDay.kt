package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import com.dollchestra.aperire.domain.stats.DayReadingSessionSpan
import com.dollchestra.aperire.domain.stats.ReadingStatisticsSummary
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.time.LocalTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// region 1. UI 入口与交互状态

private const val MINUTES_PER_DAY = 1440
private const val STRAND_EDGE_INSET_PX = 4f

private object StatsTrendingDayDefaults {
    val CanvasHeight = 240.dp
    val TimelineTotalWidth = 1152.dp
    val EdgeFadeWidth = 20.dp
    val CompactWidthThreshold = 500.dp
    val PadCompact = 16.dp
    val PadWide = 24.dp
    val CanopyBaseY = 32.dp
    val AxisCursorBottomOffset = 24.dp
    val AxisLabelBottomOffset = 8.dp
    val SessionMinVisualWidth = 6.dp
    val ScrubMinHitWidth = 12.dp
    val TapMinHitWidth = 24.dp
    val MagneticSnapMargin = 14.dp
    val MagneticSnapMinHalfWidth = 18.dp
    val TickCollisionGap = 8.dp
    val CanopyEntranceDrop = 8.dp
    val AxisEntranceRise = 6.dp
    val CanopyLeadDelay = 90.milliseconds
    val CurtainGrowInterval = 110.milliseconds
    const val CanopyRevealDurationMs = 720
    const val CurtainGrowDurationMs = 1_450
    const val ReferenceCanopyWidthDp = 360f
    const val MaxRacemeSpanHalfMediumDp = 38f
    const val MaxRacemeSpanHalfWideDp = 50f
    const val MaxLeafSpreadDp = 38f
    const val MaxGravitySagDp = 24f
    const val SagHighlightThreshold = 0.02f
    const val BlossomDensityPerDp = 0.44f
    const val MinBlossomsPerRaceme = 14
    const val MaxBlossomsPerRaceme = 48
    const val CurtainStemGrowEnd = 0.58f
    const val CurtainSwayDegrees = 6.5f
    const val BlossomStagger = 0.34f
}

@Composable
internal fun StatsTrendingDaySection(
    summary: ReadingStatisticsSummary,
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

    val anchorEpochDay = summary.anchorEpochDay
    val isAnchorToday = summary.todayEpochDay <= 0L || anchorEpochDay == summary.todayEpochDay
    val todaySessions = summary.todaySessions
    val initialActiveIdx = remember(anchorEpochDay, todaySessions) {
        if (todaySessions.isNotEmpty()) todaySessions.lastIndex else -1
    }
    val initialCursorMinute = remember(anchorEpochDay, todaySessions, isAnchorToday) {
        if (initialActiveIdx in todaySessions.indices) {
            (todaySessions[initialActiveIdx].startMinute + todaySessions[initialActiveIdx].endMinute) * 0.5f
        } else if (isAnchorToday) {
            val now = LocalTime.now()
            (now.hour * 60 + now.minute).toFloat()
        } else {
            MINUTES_PER_DAY * 0.5f
        }
    }
    val activeSessionIdxState = remember(anchorEpochDay, todaySessions) { mutableIntStateOf(initialActiveIdx) }
    val cursorMinuteState = remember(anchorEpochDay, todaySessions) { mutableFloatStateOf(initialCursorMinute) }
    var hasScrolledInitially by remember(anchorEpochDay, todaySessions.isNotEmpty()) { mutableStateOf(false) }

    val canopyRevealAnim = remember(anchorEpochDay) { Animatable(0f) }
    var animatedSessionCount by remember(anchorEpochDay) { mutableIntStateOf(0) }
    val curtainGrowAnimatables = remember(anchorEpochDay, todaySessions.size) {
        List(todaySessions.size) { idx ->
            Animatable(if (idx < animatedSessionCount) 1f else 0f)
        }
    }
    LaunchedEffect(anchorEpochDay, hasScrolledInitially, todaySessions.size) {
        if (!hasScrolledInitially) return@LaunchedEffect
        if (canopyRevealAnim.targetValue < 1f) {
            launch {
                canopyRevealAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = StatsTrendingDayDefaults.CanopyRevealDurationMs,
                        easing = LinearEasing,
                    ),
                )
            }
        }
        val startIdx = animatedSessionCount.coerceIn(0, curtainGrowAnimatables.size)
        if (startIdx < curtainGrowAnimatables.size) {
            val newIndices = (startIdx until curtainGrowAnimatables.size).sortedBy { idx ->
                if (initialActiveIdx in todaySessions.indices) abs(idx - initialActiveIdx) else idx
            }
            newIndices.forEachIndexed { rank, idx ->
                val anim = curtainGrowAnimatables[idx]
                if (anim.targetValue < 1f) {
                    launch {
                        delay(
                            StatsTrendingDayDefaults.CanopyLeadDelay +
                                StatsTrendingDayDefaults.CurtainGrowInterval * rank,
                        )
                        anim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = StatsTrendingDayDefaults.CurtainGrowDurationMs,
                                easing = LinearEasing,
                            ),
                        )
                    }
                }
            }
        }
        animatedSessionCount = curtainGrowAnimatables.size
    }

    val selectionAnimatables = rememberSlotSelectionAnimatables(
        key1 = todaySessions,
        key2 = Unit,
        slotCount = todaySessions.size,
        selectedIndexState = activeSessionIdxState,
    )

    val colors = remember(colorScheme, periodAccent) { createDayBotanicalColors(colorScheme, periodAccent) }
    val tickTextStyle = remember(colors.axisTickText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = colors.axisTickText,
        )
    }
    val activeTextStyleReading = remember(colors.axisActiveReadingText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.axisActiveReadingText,
        )
    }
    val activeTextStyleEmpty = remember(colors.axisActiveEmptyText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.axisActiveEmptyText,
        )
    }
    val idleMinuteCache = remember { IdleMinuteMeasureCache() }

    BindStatsHud(hudState = hudState) {
        val activeIdx = activeSessionIdxState.intValue
        val session = todaySessions.getOrNull(activeIdx)
        when {
            session != null -> {
                val durText = formatReadingDuration(session.durationMinutes * STATS_MINUTE_MS)
                HudPillContent(
                    text = stringResource(
                        R.string.stats_day_track_hud_reading,
                        session.startTimeFormatted,
                        session.endTimeFormatted,
                        durText,
                    ),
                    orderKey = anchorEpochDay,
                    isActive = true,
                    drillDownEpochDay = anchorEpochDay,
                )
            }
            todaySessions.isEmpty() -> {
                HudPillContent(
                    text = stringResource(R.string.stats_day_track_empty_summary),
                    orderKey = anchorEpochDay,
                    isActive = false,
                )
            }
            else -> {
                val formattedMinute by remember(cursorMinuteState) {
                    derivedStateOf { formatMinuteOfDay(cursorMinuteState.floatValue) }
                }
                HudPillContent(
                    text = stringResource(R.string.stats_day_track_hud_empty, formattedMinute),
                    orderKey = anchorEpochDay,
                    isActive = false,
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {

        val densityValue = density.density
        var nonScrollSnapJob by remember(todaySessions) { mutableStateOf<Job?>(null) }

        fun snapNonScrollCursorTo(targetMinute: Float) {
            nonScrollSnapJob?.cancel()
            nonScrollSnapJob = coroutineScope.launch {
                animate(
                    initialValue = cursorMinuteState.floatValue,
                    targetValue = targetMinute,
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                ) { value, _ ->
                    cursorMinuteState.floatValue = value
                }
            }
        }

        val sectionDesc = stringResource(R.string.stats_period_day)
        val emptySummary = stringResource(R.string.stats_day_track_empty_summary)
        val totalSummary = pluralStringResource(
            R.plurals.stats_day_track_summary_count,
            todaySessions.size,
            todaySessions.size,
            formatReadingDuration(summary.todayDurationMs),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingDayDefaults.CanvasHeight),
        ) {
            val viewportWidthPx = with(density) { maxWidth.toPx() }
            val canvasWidthDp = maxOf(maxWidth, StatsTrendingDayDefaults.TimelineTotalWidth)
            val canvasWidthPx = with(density) { canvasWidthDp.roundToPx().toFloat() }
            val isScrollable = canvasWidthPx > viewportWidthPx + 4f
            val mapper = remember(canvasWidthPx, densityValue, todaySessions) {
                buildDayTimelineMapper(canvasWidthPx, densityValue, todaySessions)
            }
            var activeTapScrollGen by remember { mutableIntStateOf(0) }
            var completedTapScrollGen by remember { mutableIntStateOf(0) }

            fun updateTouch(px: Float, isTap: Boolean) {
                nonScrollSnapJob?.cancel()
                val localX = px.coerceIn(mapper.padX, mapper.widthPx - mapper.padX)
                val previous = activeSessionIdxState.intValue
                val matched = resolveDaySessionAt(localX, mapper, densityValue, isTap)
                if (matched != previous && matched != -1) {
                    haptics.tick()
                }
                activeSessionIdxState.intValue = matched
                if (isTap && matched in mapper.sessionLayouts.indices) {
                    val layout = mapper.sessionLayouts[matched]
                    snapNonScrollCursorTo((layout.session.startMinute + layout.session.endMinute) * 0.5f)
                } else {
                    cursorMinuteState.floatValue = mapper.xToMinute(localX)
                }
            }

            fun snapNonScrollEnd(px: Float) {
                val localX = px.coerceIn(mapper.padX, mapper.widthPx - mapper.padX)
                val snapped = resolveMagneticSnapSession(localX, mapper, densityValue) ?: return
                if (snapped.index != activeSessionIdxState.intValue) {
                    haptics.tick()
                }
                activeSessionIdxState.intValue = snapped.index
                snapNonScrollCursorTo((snapped.session.startMinute + snapped.session.endMinute) * 0.5f)
            }

            LaunchedEffect(todaySessions, canvasWidthPx, viewportWidthPx, isScrollable) {
                if (!hasScrolledInitially && viewportWidthPx > 0f) {
                    if (isScrollable) {
                        val maxScroll = snapshotFlow { scrollState.maxValue }.first { it in 1 until Int.MAX_VALUE }
                        val targetScroll = ((initialCursorMinute / MINUTES_PER_DAY) * maxScroll)
                            .roundToInt()
                            .coerceIn(0, maxScroll)
                        scrollState.scrollTo(targetScroll)
                    }
                    hasScrolledInitially = true
                }
            }

            LaunchedEffect(hasScrolledInitially, mapper, isScrollable) {
                if (!hasScrolledInitially || !isScrollable) return@LaunchedEffect
                snapshotFlow { scrollState.value to scrollState.maxValue }.collect { (scrollVal, maxScroll) ->
                    if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE) return@collect
                    val minute = (scrollVal.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f) * MINUTES_PER_DAY
                    val localX = mapper.minuteToX(minute)
                    val previous = activeSessionIdxState.intValue
                    val matched = resolveDaySessionAt(localX, mapper, densityValue, isTap = false)
                    if (matched != previous && matched != -1 && activeTapScrollGen == completedTapScrollGen) {
                        haptics.tick()
                    }
                    activeSessionIdxState.intValue = matched
                    cursorMinuteState.floatValue = minute
                }
            }

            fun handleTapOnTimeline(px: Float) {
                if (!isScrollable || scrollState.maxValue <= 0 || scrollState.maxValue == Int.MAX_VALUE) {
                    updateTouch(px, isTap = true)
                    return
                }
                val localX = px.coerceIn(mapper.padX, mapper.widthPx - mapper.padX)
                val previous = activeSessionIdxState.intValue
                val matched = resolveDaySessionAt(localX, mapper, densityValue, isTap = true)
                if (matched != previous && matched != -1) {
                    haptics.tick()
                }
                val targetMinute = if (matched in mapper.sessionLayouts.indices) {
                    val layout = mapper.sessionLayouts[matched]
                    (layout.session.startMinute + layout.session.endMinute) * 0.5f
                } else {
                    mapper.xToMinute(localX)
                }
                val maxScroll = scrollState.maxValue
                val targetScroll = ((targetMinute / MINUTES_PER_DAY) * maxScroll)
                    .roundToInt()
                    .coerceIn(0, maxScroll)
                val gen = ++activeTapScrollGen
                coroutineScope.launch {
                    try {
                        scrollState.animateScrollTo(targetScroll, MotionTokens.smoothPlacement())
                    } finally {
                        if (activeTapScrollGen == gen) {
                            completedTapScrollGen = gen
                        }
                    }
                }
            }

            val decaySpec = rememberSplineBasedDecay<Float>()
            val defaultFling = ScrollableDefaults.flingBehavior()
            val magneticFlingBehavior = remember(
                scrollState,
                defaultFling,
                decaySpec,
                mapper,
                densityValue,
                isScrollable,
            ) {
                object : FlingBehavior {
                    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                        if (!isScrollable || todaySessions.isEmpty()) {
                            return with(defaultFling) { performFling(initialVelocity) }
                        }
                        val maxScrollInt = scrollState.maxValue
                        if (maxScrollInt <= 0 || maxScrollInt == Int.MAX_VALUE) {
                            return with(defaultFling) { performFling(initialVelocity) }
                        }
                        val maxScroll = maxScrollInt.toFloat()
                        val currentScroll = scrollState.value.toFloat()
                        val deltaTarget = decaySpec.calculateTargetValue(0f, initialVelocity)
                        val rawProjected = currentScroll + deltaTarget
                        val boundaryTolerancePx = StatsTrendingDayDefaults.MagneticSnapMargin.value * densityValue
                        if (rawProjected < -boundaryTolerancePx || rawProjected > maxScroll + boundaryTolerancePx) {
                            return with(defaultFling) { performFling(initialVelocity) }
                        }

                        val projectedScroll = rawProjected.coerceIn(0f, maxScroll)
                        val projectedMinute = (projectedScroll / maxScroll) * MINUTES_PER_DAY
                        val snapped = resolveMagneticSnapSession(mapper.minuteToX(projectedMinute), mapper, densityValue)
                            ?: return with(defaultFling) { performFling(initialVelocity) }

                        val midMinute = (snapped.session.startMinute + snapped.session.endMinute) * 0.5f
                        val targetScroll = ((midMinute / MINUTES_PER_DAY) * maxScroll)
                            .roundToInt()
                            .coerceIn(0, maxScrollInt)
                            .toFloat()

                        if (abs(targetScroll - currentScroll) < 1f && abs(initialVelocity) < 50f) {
                            return 0f
                        }

                        var previousValue = currentScroll
                        var velocityLeft = initialVelocity
                        AnimationState(
                            initialValue = currentScroll,
                            initialVelocity = initialVelocity,
                        ).animateTo(
                            targetValue = targetScroll,
                            animationSpec = MotionTokens.SmoothPlacementFloat,
                        ) {
                            val delta = value - previousValue
                            val consumed = scrollBy(delta)
                            previousValue += consumed
                            velocityLeft = velocity
                            if (abs(delta - consumed) > 0.5f) {
                                cancelAnimation()
                            }
                        }
                        return velocityLeft
                    }
                }
            }

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .horizontalScrollEdgeFade(
                        scrollState = scrollState,
                        backgroundColor = colorScheme.surfaceContainer,
                        fadeWidth = StatsTrendingDayDefaults.EdgeFadeWidth,
                    )
                    .horizontalScroll(
                        state = scrollState,
                        enabled = isScrollable,
                        flingBehavior = magneticFlingBehavior,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .width(canvasWidthDp)
                        .fillMaxHeight()
                        .semantics {
                            contentDescription = sectionDesc
                            stateDescription = if (todaySessions.isEmpty()) emptySummary else totalSummary
                        }
                        .pointerInput(mapper, isScrollable) {
                            if (todaySessions.isEmpty() || !isScrollable) return@pointerInput
                            detectTapGestures { offset -> handleTapOnTimeline(offset.x) }
                        }
                        .horizontalScrubGesture(
                            key1 = mapper,
                            key2 = isScrollable,
                            enabled = todaySessions.isNotEmpty() && !isScrollable,
                            onTap = { x, _ -> updateTouch(x, isTap = true) },
                            onScrubStart = { x, _ -> updateTouch(x, isTap = false) },
                            onScrubMove = { x, _ -> updateTouch(x, isTap = false) },
                            onScrubEnd = { x, _ -> snapNonScrollEnd(x) },
                        )
                        .drawWithCache {
                            val cache = buildStatsTrendingDayCache(
                                mapper = mapper,
                                density = this.density,
                                sessions = todaySessions,
                                colors = colors,
                                tickTextStyle = tickTextStyle,
                                activeReadingStyle = activeTextStyleReading,
                                textMeasurer = textMeasurer,
                            )
                            val axisCursorY = size.height - StatsTrendingDayDefaults.AxisCursorBottomOffset.toPx()
                            val axisLabelY = size.height - StatsTrendingDayDefaults.AxisLabelBottomOffset.toPx()

                            onDrawBehind {
                                if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                                val selectedIdx = activeSessionIdxState.intValue
                                val cursorMinute = cursorMinuteState.floatValue
                                val canopyReveal = canopyRevealAnim.value
                                val cullMarginPx = 96.dp.toPx()
                                val visibleLeftPx = if (isScrollable) {
                                    (scrollState.value.toFloat() - cullMarginPx).coerceAtLeast(0f)
                                } else {
                                    0f
                                }
                                val visibleRightPx = if (isScrollable) {
                                    scrollState.value.toFloat() + viewportWidthPx + cullMarginPx
                                } else {
                                    size.width
                                }

                                cache.curtains.forEachIndexed { idx, curtain ->
                                    if (idx != selectedIdx) {
                                        val cx = curtain.anchorPivot.x
                                        val reach = maxOf(curtain.cullReachPx, cullMarginPx)
                                        if (cx + reach < visibleLeftPx || cx - reach > visibleRightPx) {
                                            return@forEachIndexed
                                        }
                                        val w = selectionAnimatables.getOrNull(idx)?.value ?: 0f
                                        val g = curtainGrowAnimatables.getOrNull(idx)?.value ?: 1f
                                        drawCachedSessionCurtain(curtain, cache, w, g, colors)
                                    }
                                }

                                drawCachedCanopy(
                                    cache = cache,
                                    selectionAnimatables = selectionAnimatables,
                                    curtainGrowAnimatables = curtainGrowAnimatables,
                                    canopyReveal = canopyReveal,
                                    focusX = mapper.minuteToX(initialCursorMinute),
                                    visibleLeftPx = visibleLeftPx,
                                    visibleRightPx = visibleRightPx,
                                    cursorMinute = cursorMinute,
                                    hasSessions = todaySessions.isNotEmpty(),
                                    isIdleSelected = selectedIdx == -1,
                                    colors = colors,
                                )

                                if (selectedIdx in cache.curtains.indices) {
                                    val curtain = cache.curtains[selectedIdx]
                                    val cx = curtain.anchorPivot.x
                                    val reach = maxOf(curtain.cullReachPx, cullMarginPx)
                                    if (cx + reach >= visibleLeftPx && cx - reach <= visibleRightPx) {
                                        val w = selectionAnimatables.getOrNull(selectedIdx)?.value ?: 1f
                                        val g = curtainGrowAnimatables.getOrNull(selectedIdx)?.value ?: 1f
                                        drawCachedSessionCurtain(curtain, cache, w, g, colors)
                                    }
                                }

                                drawCachedTimeAxis(
                                    cache = cache,
                                    selectionAnimatables = selectionAnimatables,
                                    curtainGrowAnimatables = curtainGrowAnimatables,
                                    canopyReveal = canopyReveal,
                                    activeSessionIdx = selectedIdx,
                                    cursorMinute = cursorMinute,
                                    hasSessions = todaySessions.isNotEmpty(),
                                    axisCursorY = axisCursorY,
                                    axisLabelY = axisLabelY,
                                    colors = colors,
                                    activeStyleEmpty = activeTextStyleEmpty,
                                    idleMinuteCache = idleMinuteCache,
                                    textMeasurer = textMeasurer,
                                )
                            }
                        },
                )
            }

            if (todaySessions.isEmpty()) {
                Text(
                    text = emptySummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                        .padding(top = 12.dp)
                        .graphicsLayer { alpha = canopyRevealAnim.value.coerceIn(0f, 1f) },
                )
            }
        }
    }
}

// endregion

// region 2. 时间轴映射与触摸命中

private class DayTimelineMapper(
    val widthPx: Float,
    val padX: Float,
    val timelineSpanW: Float,
    val isCompact: Boolean,
    val sessionLayouts: List<SessionLayout>,
) {
    fun minuteToX(minute: Float): Float = padX + (minute / MINUTES_PER_DAY) * timelineSpanW

    fun xToMinute(x: Float): Float =
        (((x - padX) / timelineSpanW) * MINUTES_PER_DAY).coerceIn(0f, MINUTES_PER_DAY.toFloat())
}

private data class SessionLayout(
    val session: DayReadingSessionSpan,
    val index: Int,
    val xStart: Float,
    val xEnd: Float,
    val xMid: Float,
    val intervalPx: Float,
)

private fun formatMinuteOfDay(minute: Float): String {
    val totalMinutes = minute.roundToInt().coerceIn(0, MINUTES_PER_DAY)
    return String.format(Locale.ROOT, "%02d:%02d", totalMinutes / 60, totalMinutes % 60)
}

private fun buildDayTimelineMapper(
    widthPx: Float,
    density: Float,
    sessions: List<DayReadingSessionSpan>,
): DayTimelineMapper {
    val isCompact = widthPx < StatsTrendingDayDefaults.CompactWidthThreshold.value * density
    val padX = (if (isCompact) StatsTrendingDayDefaults.PadCompact else StatsTrendingDayDefaults.PadWide).value * density
    val timelineSpanW = (widthPx - 2f * padX).coerceAtLeast(1f)
    val layouts = sessions.mapIndexed { idx, s ->
        val xStart = padX + (s.startMinute.toFloat() / MINUTES_PER_DAY) * timelineSpanW
        val xEnd = maxOf(xStart, padX + (s.endMinute.toFloat() / MINUTES_PER_DAY) * timelineSpanW)
        SessionLayout(
            session = s,
            index = idx,
            xStart = xStart,
            xEnd = xEnd,
            xMid = (xStart + xEnd) * 0.5f,
            intervalPx = maxOf(2f, xEnd - xStart),
        )
    }
    return DayTimelineMapper(widthPx, padX, timelineSpanW, isCompact, layouts)
}

private fun resolveDaySessionAt(
    localX: Float,
    mapper: DayTimelineMapper,
    density: Float,
    isTap: Boolean,
): Int {
    val layouts = mapper.sessionLayouts
    if (layouts.isEmpty()) return -1
    val minHalf = (if (isTap) StatsTrendingDayDefaults.TapMinHitWidth else StatsTrendingDayDefaults.ScrubMinHitWidth).value * density * 0.5f

    var bestCandidate = -1
    var bestCandidateDist = Float.MAX_VALUE
    for (i in layouts.indices) {
        val curr = layouts[i]
        val halfW = maxOf(minHalf, curr.intervalPx * 0.5f)
        if (localX in (curr.xMid - halfW)..(curr.xMid + halfW)) {
            val distToCenter = abs(localX - curr.xMid)
            if (distToCenter < bestCandidateDist) {
                bestCandidateDist = distToCenter
                bestCandidate = i
            }
        }
    }

    return bestCandidate
}

private fun resolveMagneticSnapSession(
    localX: Float,
    mapper: DayTimelineMapper,
    density: Float,
): SessionLayout? {
    val layouts = mapper.sessionLayouts
    if (layouts.isEmpty()) return null
    val marginPx = StatsTrendingDayDefaults.MagneticSnapMargin.value * density
    val minHalf = StatsTrendingDayDefaults.MagneticSnapMinHalfWidth.value * density

    var bestLayout: SessionLayout? = null
    var bestDist = Float.MAX_VALUE
    for (curr in layouts) {
        val halfCapture = maxOf(minHalf, curr.intervalPx * 0.5f + marginPx)
        if (localX in (curr.xMid - halfCapture)..(curr.xMid + halfCapture)) {
            val dist = abs(localX - curr.xMid)
            if (dist < bestDist) {
                bestDist = dist
                bestLayout = curr
            }
        }
    }
    return bestLayout
}

// endregion

// region 3. 配色主题与 Canvas 绘制

@Immutable
private data class DayBotanicalColors(
    val colorScheme: ColorScheme,
    val botanical: BotanicalPalette,
    val vineSelectedSag: Color,
    val leafFront: Color,
    val leafSelected: Color,
    val leafVein: Color,
    val floretBackUnselected: Color,
    val floretWingUnselected: Color,
    val floretBannerUnselected: Color,
    val floretFrontBannerUnselected: Color,
    val budUnselected: Color,
    val floretBackSelected: Color,
    val floretWingSelected: Color,
    val floretBannerSelected: Color,
    val floretFrontBannerSelected: Color,
    val axisTickText: Color,
    val axisSessionIdle: Color,
    val axisActiveReadingText: Color,
    val axisActiveEmptyText: Color,
)

private class StatsTrendingDayStrokes(
    val canopyHighlight: Stroke,
    val leafVein: Stroke,
    val pedicel: Stroke,
    val petalOutline: Stroke,
    val crease: Stroke,
)

private class IdleMinuteMeasureCache {
    private var lastMinuteInt: Int = -1
    private var lastLayout: TextLayoutResult? = null

    fun getOrMeasure(
        minute: Float,
        style: TextStyle,
        textMeasurer: TextMeasurer,
    ): TextLayoutResult {
        val minuteInt = minute.roundToInt().coerceIn(0, MINUTES_PER_DAY)
        val cached = lastLayout
        if (minuteInt == lastMinuteInt && cached != null) {
            return cached
        }
        val measured = textMeasurer.measure(
            text = formatMinuteOfDay(minuteInt.toFloat()),
            style = style,
        )
        lastMinuteInt = minuteInt
        lastLayout = measured
        return measured
    }
}

private fun createStatsTrendingDayStrokes(density: Float): StatsTrendingDayStrokes = StatsTrendingDayStrokes(
    canopyHighlight = Stroke(width = 0.65f * density),
    leafVein = Stroke(width = 0.65f * density, cap = StrokeCap.Round),
    pedicel = Stroke(width = 0.55f * density, cap = StrokeCap.Round),
    petalOutline = Stroke(width = 0.46f * density),
    crease = Stroke(width = 0.45f * density, cap = StrokeCap.Round),
)

// 日级紫藤保留四段花瓣层次与时间轴碰撞配色，其余共用 BotanicalPalette
private fun createDayBotanicalColors(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): DayBotanicalColors {
    val bg = colorScheme.surfaceContainer
    val accent = periodAccent.onContainer
    return DayBotanicalColors(
        colorScheme = colorScheme,
        botanical = createBotanicalPalette(colorScheme, periodAccent),
        vineSelectedSag = accent,
        leafFront = lerpColor(bg, colorScheme.onSurfaceVariant, 0.62f),
        leafSelected = accent,
        leafVein = lerpColor(bg, colorScheme.onSurface, 0.36f),
        floretBackUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.24f),
        floretWingUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.38f),
        floretBannerUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.52f),
        floretFrontBannerUnselected = lerpColor(bg, colorScheme.onSurface, 0.62f),
        budUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.46f),
        floretBackSelected = lerpColor(bg, accent, 0.45f),
        floretWingSelected = lerpColor(bg, accent, 0.78f),
        floretBannerSelected = accent,
        floretFrontBannerSelected = lerpColor(periodAccent.container, accent, 0.38f),
        axisTickText = colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
        axisSessionIdle = colorScheme.outlineVariant.copy(alpha = 0.58f),
        axisActiveReadingText = accent,
        axisActiveEmptyText = colorScheme.onSurfaceVariant,
    )
}

private fun DrawScope.drawCachedCanopy(
    cache: StatsTrendingDayCache,
    selectionAnimatables: List<Animatable<Float, *>>,
    curtainGrowAnimatables: List<Animatable<Float, *>>,
    canopyReveal: Float,
    focusX: Float,
    visibleLeftPx: Float,
    visibleRightPx: Float,
    cursorMinute: Float,
    hasSessions: Boolean,
    isIdleSelected: Boolean,
    colors: DayBotanicalColors,
) {
    val reveal = canopyReveal.coerceIn(0f, 1f)
    if (reveal <= 0.01f) return
    val canopy = cache.canopy
    val strokes = cache.strokes
    val b = colors.botanical
    val dropPx = (1f - easeOutCubic(reveal)) * StatsTrendingDayDefaults.CanopyEntranceDrop.toPx()
    val maxReachX = maxOf(focusX, size.width - focusX).coerceAtLeast(1f)
    val vineProgress = easeOutCubic(botanicalStage(reveal, 0f, 0.72f))
    val vineLeft = (focusX - maxReachX * vineProgress).coerceAtLeast(0f)
    val vineRight = (focusX + maxReachX * vineProgress).coerceAtMost(size.width)

    translate(top = -dropPx) {
        if (vineRight > vineLeft) {
            clipRect(left = vineLeft, right = vineRight) {
                drawPath(canopy.deepPath, color = b.vineDeep)
                drawPath(canopy.twinePath, color = b.vineSecondary)
                drawPath(canopy.primaryPath, color = b.vinePrimary)
                drawPath(canopy.highlightPath, color = b.vinePrimaryHighlight, style = strokes.canopyHighlight)
                drawPath(canopy.runnerPath, color = b.vineRunner)

                canopy.sessionSagPaths.forEachIndexed { idx, sagPath ->
                    val selW = selectionAnimatables.getOrNull(idx)?.value ?: 0f
                    val growW = (curtainGrowAnimatables.getOrNull(idx)?.value ?: 1f).coerceIn(0f, 1f)
                    val w = selW * growW
                    if (sagPath != null && w > StatsTrendingDayDefaults.SagHighlightThreshold) {
                        drawPath(sagPath, color = lerpColor(b.vinePrimary, colors.vineSelectedSag, w))
                    }
                }
            }
        }

        for (tendril in canopy.tendrils) {
            if (tendril.origin.x < visibleLeftPx || tendril.origin.x > visibleRightPx) continue
            val distRatio = (abs(tendril.origin.x - focusX) / maxReachX).coerceIn(0f, 1f)
            val start = 0.22f + distRatio * 0.42f
            val tg = botanicalStage(reveal, start, start + 0.36f)
            if (tg <= 0f) continue
            val tScale = easeOutBack(tg, 1.35f).coerceAtLeast(0.01f)
            val uncurl = tendril.curlSign * (1f - easeOutCubic(tg)) * 28f
            withTransform({
                rotate(degrees = uncurl, pivot = tendril.origin)
                scale(scaleX = tScale, scaleY = tScale, pivot = tendril.origin)
            }) {
                drawPath(tendril.path, color = b.tendril)
            }
        }

        for (leaf in canopy.canopyLeaves) {
            if (leaf.origin.x < visibleLeftPx || leaf.origin.x > visibleRightPx) continue
            val distRatio = (abs(leaf.origin.x - focusX) / maxReachX).coerceIn(0f, 1f)
            val start = 0.14f + distRatio * 0.42f
            val lg = botanicalStage(reveal, start, start + 0.36f)
            if (lg <= 0f) continue
            val lScale = easeOutBack(lg, 1.25f).coerceAtLeast(0.01f)
            val lean = (if (leaf.origin.x >= focusX) 1f else -1f) * (1f - easeOutCubic(lg)) * 14f
            withTransform({
                rotate(degrees = lean, pivot = leaf.origin)
                scale(scaleX = 0.20f + 0.80f * lScale, scaleY = lScale, pivot = leaf.origin)
            }) {
                drawPath(leaf.leafPath, color = if (leaf.isEven) b.leafMidUnselected else b.leafBackUnselected)
                val veinAlpha = botanicalStage(lg, 0.30f, 1f)
                if (veinAlpha > 0f) {
                    drawPath(
                        leaf.veinPath,
                        color = colors.leafVein.copy(alpha = colors.leafVein.alpha * veinAlpha),
                        style = strokes.leafVein,
                    )
                }
            }
        }

        if (hasSessions) {
            val cursorReveal = easeOutBack(botanicalStage(reveal, 0.35f, 1f), 1.3f).coerceAtLeast(0f)
            if (cursorReveal > 0.01f) {
                val topCx = cache.mapper.minuteToX(cursorMinute)
                val topPt = canopy.strandPrimary.sampleAtX(topCx).first
                val topGlowColor = if (isIdleSelected) colors.axisActiveEmptyText else b.periodAccent.onContainer
                val glowBrush = if (isIdleSelected) cache.canopyCursorGlowIdleBrush else cache.canopyCursorGlowReadingBrush
                translate(left = topPt.x, top = topPt.y) {
                    drawCircle(
                        brush = glowBrush,
                        radius = cache.canopyCursorGlowRadius * cursorReveal,
                        center = Offset.Zero,
                        alpha = cursorReveal.coerceAtMost(1f),
                    )
                }
                drawCircle(
                    color = topGlowColor.copy(alpha = topGlowColor.alpha * cursorReveal.coerceAtMost(1f)),
                    radius = 2.dp.toPx() * cursorReveal,
                    center = topPt,
                )
            }
        }
    }
}

private fun DrawScope.drawCachedSessionCurtain(
    curtain: CachedSessionCurtain,
    cache: StatsTrendingDayCache,
    selectionWeight: Float,
    growProgress: Float,
    colors: DayBotanicalColors,
) {
    val g = growProgress.coerceIn(0f, 1f)
    if (g <= 0.001f) return
    val w = selectionWeight.coerceIn(0f, 1f)

    val b = colors.botanical
    val stemColor = lerpColor(b.stemUnselected, b.stemSelected, w)
    val floretBackColor = lerpColor(colors.floretBackUnselected, colors.floretBackSelected, w)
    val wingColor = lerpColor(colors.floretWingUnselected, colors.floretWingSelected, w)
    val bannerColor = lerpColor(colors.floretBannerUnselected, colors.floretBannerSelected, w)
    val frontBannerColor = lerpColor(colors.floretFrontBannerUnselected, colors.floretFrontBannerSelected, w)
    val budColor = lerpColor(colors.budUnselected, b.budSelected, w)
    val petalOutlineColor = if (w > 0.5f) b.petalOutlineSelected else b.petalOutlineUnselected
    val showCrease = w > 0.5f

    val strokes = cache.strokes
    val leafPrimaryColor = lerpColor(colors.leafFront, colors.leafSelected, w)
    val leafShadowColor = lerpColor(b.leafMidUnselected, b.periodAccent.onContainer.copy(alpha = 0.75f), w)
    val calyxColor = lerpColor(stemColor, leafShadowColor, 0.42f)
    val settlingSway = dampedSway(
        progress = g,
        cycles = 1.6f,
        decay = 2.4f,
        maxDegrees = curtain.swaySign * StatsTrendingDayDefaults.CurtainSwayDegrees,
    )

    rotate(degrees = settlingSway, pivot = curtain.anchorPivot) {
        scale(scaleX = 1f + 0.035f * w, scaleY = 1f + 0.02f * w, pivot = curtain.anchorPivot) {
            for (raceme in curtain.racemes) {
                val rg = botanicalStage(g, raceme.growthDelay, 1f)
                if (rg <= 0f) continue
                val stemGrowth = botanicalStage(rg, 0f, StatsTrendingDayDefaults.CurtainStemGrowEnd)
                val stemEase = easeOutCubic(stemGrowth)
                val racemeSway = dampedSway(
                    progress = rg,
                    cycles = 1.5f,
                    decay = 2.1f,
                    maxDegrees = raceme.swaySign * 4.5f,
                )

                rotate(degrees = racemeSway, pivot = raceme.anchor) {
                    clipRect(
                        top = raceme.anchor.y - 2.dp.toPx(),
                        bottom = lerpFloat(raceme.anchor.y, raceme.growthBottomY, stemEase),
                    ) {
                        drawPath(raceme.stemPath, color = stemColor)
                        drawPath(raceme.pedicelsPath, color = stemColor, style = strokes.pedicel)
                    }

                    val bractScale = easeOutBack(botanicalStage(rg, 0f, 0.28f), 1.25f).coerceAtLeast(0f)
                    if (bractScale > 0.01f) {
                        scale(scaleX = bractScale, scaleY = bractScale, pivot = raceme.anchor) {
                            drawPath(raceme.bractPath, color = calyxColor)
                        }
                    }

                    fun drawBloom(
                        blossom: CachedBlossom,
                        baseWing: Color,
                        baseBanner: Color,
                    ) {
                        val bloomStart = 0.24f + blossom.u * StatsTrendingDayDefaults.BlossomStagger
                        val bloom = botanicalStage(rg, bloomStart, bloomStart + 0.30f)
                        val upperLift = ((0.45f - blossom.u) / 0.45f).coerceIn(0f, 1f) * lerpFloat(0.10f, 0.38f, w)
                        val lowerShade = ((blossom.u - 0.48f) / 0.52f).coerceIn(0f, 1f) * 0.32f
                        val shadedWing = lerpColor(baseWing, floretBackColor, lowerShade)
                        val tintedBanner = lerpColor(
                            lerpColor(baseBanner, floretBackColor, lowerShade * 0.72f),
                            b.floretTipTint,
                            upperLift,
                        )
                        val tintedBud = lerpColor(budColor, shadedWing, (1f - blossom.u).coerceIn(0f, 0.35f))
                        drawCachedBlossom(
                            blossom = blossom,
                            calyxColor = calyxColor,
                            wingColor = shadedWing,
                            bannerColor = tintedBanner,
                            budColor = tintedBud,
                            outlineColor = petalOutlineColor,
                            creaseColor = if (showCrease) b.creaseSelected else null,
                            growth = bloom,
                            selectionWeight = w,
                            cache = cache,
                        )
                    }

                    raceme.backBlossoms.forEach { drawBloom(it, floretBackColor, floretBackColor) }
                    raceme.midBlossoms.forEach { drawBloom(it, wingColor, bannerColor) }
                    raceme.frontBlossoms.forEach { drawBloom(it, bannerColor, frontBannerColor) }

                    drawBotanicalPollenMotes(raceme.pollen, rg, b.floretTipTint)
                }
            }

            curtain.leaves.forEachIndexed { index, leaf ->
                val leafStart = 0.10f + index * 0.025f
                val leafGrowth = botanicalStage(g, leafStart, leafStart + 0.42f)
                if (leafGrowth <= 0f) return@forEachIndexed
                val leafScale = easeOutBack(leafGrowth, 1.25f).coerceAtLeast(0.01f)
                val direction = if (leaf.origin.x < curtain.anchorPivot.x) -1f else 1f
                withTransform({
                    rotate(degrees = direction * (1f - easeOutCubic(leafGrowth)) * 18f, pivot = leaf.origin)
                    scale(
                        scaleX = 0.14f + 0.86f * leafScale,
                        scaleY = 0.42f + 0.58f * leafScale,
                        pivot = leaf.origin,
                    )
                }) {
                    drawPath(leaf.leafPath, color = if (leaf.isPrimary) leafPrimaryColor else leafShadowColor)
                    val veinAlpha = botanicalStage(leafGrowth, 0.35f, 1f)
                    if (veinAlpha > 0f) {
                        drawPath(
                            leaf.veinPath,
                            color = colors.leafVein.copy(alpha = colors.leafVein.alpha * veinAlpha),
                            style = strokes.leafVein,
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawCachedBlossom(
    blossom: CachedBlossom,
    calyxColor: Color,
    wingColor: Color,
    bannerColor: Color,
    budColor: Color,
    outlineColor: Color,
    creaseColor: Color?,
    growth: Float,
    selectionWeight: Float,
    cache: StatsTrendingDayCache,
) {
    if (growth <= 0f) return
    val bloom = growth.coerceIn(0f, 1f)
    val strokes = cache.strokes

    val bud = blossom.budPath
    if (bud != null) {
        if (bloom >= 1f) {
            drawPath(bud, color = budColor)
            drawPath(bud, color = outlineColor, style = strokes.petalOutline)
            blossom.calyxPath?.let { drawPath(it, color = calyxColor) }
            return
        }
        val budScale = easeOutBack(bloom, 1.35f).coerceAtLeast(0.01f)
        withTransform({
            rotate(degrees = (1f - easeOutCubic(bloom)) * -8f * blossom.bloomSide, pivot = blossom.pivot)
            scale(scaleX = budScale, scaleY = budScale, pivot = blossom.pivot)
        }) {
            drawPath(bud, color = budColor)
            drawPath(bud, color = outlineColor, style = strokes.petalOutline)
            blossom.calyxPath?.let { drawPath(it, color = calyxColor) }
        }
        return
    }

    if (bloom >= 1f) {
        blossom.keelPath?.let { keel ->
            drawPath(keel, color = wingColor)
            drawPath(keel, color = outlineColor, style = strokes.petalOutline)
        }
        blossom.bannerPath?.let { banner ->
            drawPath(banner, color = bannerColor)
            drawPath(banner, color = outlineColor, style = strokes.petalOutline)
        }
        blossom.calyxPath?.let { drawPath(it, color = calyxColor) }
        if (creaseColor != null) {
            blossom.creasePath?.let { crease ->
                drawPath(crease, color = creaseColor, style = strokes.crease)
            }
        }
        return
    }

    val open = easeOutCubic(bloom)
    val back = easeOutBack(bloom, 1.15f).coerceAtLeast(0.01f)
    val flareWave = if (bloom >= 1f) 0f else sin(bloom * PI.toFloat()) * (1f - bloom) * 0.30f

    withTransform({
        rotate(degrees = (1f - open) * -14f * blossom.bloomSide, pivot = blossom.pivot)
        scale(
            scaleX = (back * (1f + flareWave)).coerceAtLeast(0.01f),
            scaleY = (back * (1f - flareWave * 0.65f)).coerceAtLeast(0.01f),
            pivot = blossom.pivot,
        )
    }) {
        if (selectionWeight > 0.05f && bloom < 0.98f) {
            drawCircle(
                brush = cache.blossomGlowBrush,
                radius = cache.blossomGlowRadius,
                center = blossom.pivot,
                alpha = sin(bloom * PI.toFloat()) * 0.42f * selectionWeight,
            )
        }
        blossom.keelPath?.let { keel ->
            drawPath(keel, color = wingColor)
            drawPath(keel, color = outlineColor, style = strokes.petalOutline)
        }
        blossom.bannerPath?.let { banner ->
            val bannerStage = easeOutCubic(botanicalStage(bloom, 0.10f, 1f))
            if (bannerStage > 0.01f) {
                scale(scaleX = bannerStage, scaleY = bannerStage, pivot = blossom.pivot) {
                    drawPath(banner, color = bannerColor)
                    drawPath(banner, color = outlineColor, style = strokes.petalOutline)
                }
            }
        }
        blossom.calyxPath?.let { drawPath(it, color = calyxColor) }
        if (creaseColor != null) {
            val creaseAlpha = botanicalStage(bloom, 0.58f, 1f)
            if (creaseAlpha > 0f) {
                blossom.creasePath?.let { crease ->
                    drawPath(
                        crease,
                        color = creaseColor.copy(alpha = creaseColor.alpha * creaseAlpha),
                        style = strokes.crease,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawCachedTimeAxis(
    cache: StatsTrendingDayCache,
    selectionAnimatables: List<Animatable<Float, *>>,
    curtainGrowAnimatables: List<Animatable<Float, *>>,
    canopyReveal: Float,
    activeSessionIdx: Int,
    cursorMinute: Float,
    hasSessions: Boolean,
    axisCursorY: Float,
    axisLabelY: Float,
    colors: DayBotanicalColors,
    activeStyleEmpty: TextStyle,
    idleMinuteCache: IdleMinuteMeasureCache,
    textMeasurer: TextMeasurer,
) {
    val reveal = canopyReveal.coerceIn(0f, 1f)
    if (reveal <= 0.01f) return
    val risePx = (1f - reveal) * StatsTrendingDayDefaults.AxisEntranceRise.toPx()

    val mapper = cache.mapper
    val pointerX = mapper.minuteToX(cursorMinute)
    val isSessionHit = activeSessionIdx in cache.curtains.indices

    val activeMeasured = if (hasSessions) {
        if (isSessionHit) {
            cache.curtains[activeSessionIdx].measuredTimeRange
        } else {
            idleMinuteCache.getOrMeasure(cursorMinute, activeStyleEmpty, textMeasurer)
        }
    } else {
        null
    }

    val halfActiveW = (activeMeasured?.size?.width ?: 0) * 0.5f
    val minCenterX = mapper.padX + halfActiveW
    val maxCenterX = (size.width - mapper.padX - halfActiveW).coerceAtLeast(minCenterX)
    val clampedActiveCenterX = pointerX.coerceIn(minCenterX, maxCenterX)
    val collisionMarginPx = StatsTrendingDayDefaults.TickCollisionGap.toPx()

    translate(top = risePx) {
        // 1) 整点刻度文字（基于真实测宽执行碰撞避让）
        val tickColor = colors.axisTickText.copy(alpha = colors.axisTickText.alpha * reveal)
        for (tick in cache.axisTicks) {
            val tickW = tick.measured.size.width.toFloat()
            if (activeMeasured != null) {
                val tickLeft = tick.x - tickW * 0.5f - collisionMarginPx
                val tickRight = tick.x + tickW * 0.5f + collisionMarginPx
                val activeLeft = clampedActiveCenterX - halfActiveW
                val activeRight = clampedActiveCenterX + halfActiveW
                if (tickRight > activeLeft && tickLeft < activeRight) continue
            }
            val clampedTickX = (tick.x - tickW * 0.5f).coerceIn(0f, (size.width - tickW).coerceAtLeast(0f))
            drawText(
                textLayoutResult = tick.measured,
                color = tickColor,
                topLeft = Offset(
                    clampedTickX,
                    axisLabelY - tick.measured.size.height * 0.5f,
                ),
            )
        }

        if (!hasSessions) {
            drawLine(
                color = colors.axisSessionIdle.copy(alpha = colors.axisSessionIdle.alpha * reveal),
                start = Offset(mapper.padX, axisCursorY),
                end = Offset(size.width - mapper.padX, axisCursorY),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            return@translate
        }

        // 2) 各会话区间底部范围标线
        for (i in mapper.sessionLayouts.indices) {
            val s = mapper.sessionLayouts[i]
            val w = selectionAnimatables.getOrNull(i)?.value ?: 0f
            val grow = (curtainGrowAnimatables.getOrNull(i)?.value ?: 1f).coerceIn(0f, 1f)
            if (grow <= 0.01f) continue
            val lineW = maxOf(StatsTrendingDayDefaults.SessionMinVisualWidth.toPx(), s.intervalPx) *
                easeOutCubic(botanicalStage(grow, 0f, 0.45f))
            val x0 = s.xMid - lineW * 0.5f
            val x1 = s.xMid + lineW * 0.5f
            val baseColor = lerpColor(colors.axisSessionIdle, colors.axisActiveReadingText, w)
            drawLine(
                color = baseColor.copy(alpha = baseColor.alpha * reveal),
                start = Offset(x0, axisCursorY),
                end = Offset(x1, axisCursorY),
                strokeWidth = 1.8.dp.toPx() + 1.2.dp.toPx() * w,
                cap = StrokeCap.Round,
            )
        }

        // 3) 垂直指引发光短针与横轴光点
        val guideColor = if (isSessionHit) {
            colors.axisActiveReadingText.copy(alpha = 0.35f * reveal)
        } else {
            colors.colorScheme.onSurface.copy(alpha = 0.18f * reveal)
        }
        drawLine(
            color = guideColor,
            start = Offset(pointerX, axisCursorY - 12.dp.toPx() * reveal),
            end = Offset(pointerX, axisCursorY + 3.dp.toPx() * reveal),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round,
        )

        val cursorDotColor = if (isSessionHit) colors.axisActiveReadingText else colors.colorScheme.onSurface
        val glowBrush = if (isSessionHit) cache.axisCursorGlowReadingBrush else cache.axisCursorGlowIdleBrush
        val glowRadius = if (isSessionHit) cache.axisCursorGlowReadingRadius else cache.axisCursorGlowIdleRadius
        val dotRadius = (if (isSessionHit) 3.8.dp.toPx() else 2.8.dp.toPx()) * reveal
        translate(left = pointerX, top = axisCursorY) {
            drawCircle(
                brush = glowBrush,
                radius = glowRadius * reveal,
                center = Offset.Zero,
                alpha = reveal,
            )
        }
        drawCircle(
            color = cursorDotColor.copy(alpha = cursorDotColor.alpha * reveal),
            radius = dotRadius,
            center = Offset(pointerX, axisCursorY),
        )

        // 4) 活跃时刻/区间的高亮文字
        if (activeMeasured != null) {
            val activeBaseColor = if (isSessionHit) colors.axisActiveReadingText else colors.axisActiveEmptyText
            drawText(
                textLayoutResult = activeMeasured,
                color = activeBaseColor.copy(alpha = activeBaseColor.alpha * reveal),
                topLeft = Offset(
                    clampedActiveCenterX - activeMeasured.size.width * 0.5f,
                    axisLabelY - activeMeasured.size.height * 0.5f,
                ),
            )
        }
    }
}

// endregion

// region 4. 几何缓存模型与构建入口

private data class StrandSample(
    val points: List<Offset>,
    val tangents: List<Offset>,
    val radii: List<Float>,
)

private class CachedBlossom(
    val calyxPath: Path?,
    val keelPath: Path?,
    val bannerPath: Path?,
    val creasePath: Path?,
    val budPath: Path?,
    val u: Float,
    val pivot: Offset,
    val bloomSide: Float,
)

private class CachedRaceme(
    val bractPath: Path,
    val pedicelsPath: Path,
    val backBlossoms: List<CachedBlossom>,
    val stemPath: Path,
    val midBlossoms: List<CachedBlossom>,
    val frontBlossoms: List<CachedBlossom>,
    val anchor: Offset,
    val growthBottomY: Float,
    val growthDelay: Float,
    val swaySign: Float,
    val pollen: List<BotanicalPollenMote>,
)

private class CachedLeaf(
    val leafPath: Path,
    val veinPath: Path,
    val isPrimary: Boolean,
    val origin: Offset,
)

private class CachedCanopyTendril(
    val path: Path,
    val origin: Offset,
    val curlSign: Float,
)

private class CachedCanopyLeaf(
    val leafPath: Path,
    val veinPath: Path,
    val origin: Offset,
    val isEven: Boolean,
)

private class CachedSessionCurtain(
    val anchorPivot: Offset,
    val cullReachPx: Float,
    val racemes: List<CachedRaceme>,
    val leaves: List<CachedLeaf>,
    val swaySign: Float,
    val measuredTimeRange: TextLayoutResult,
)

private class CachedCanopy(
    val deepPath: Path,
    val twinePath: Path,
    val primaryPath: Path,
    val highlightPath: Path,
    val runnerPath: Path,
    val strandPrimary: StrandSample,
    val sessionSagPaths: List<Path?>,
    val tendrils: List<CachedCanopyTendril>,
    val canopyLeaves: List<CachedCanopyLeaf>,
)

private class CachedAxisTick(
    val x: Float,
    val measured: TextLayoutResult,
)

private class StatsTrendingDayCache(
    val mapper: DayTimelineMapper,
    val canopy: CachedCanopy,
    val curtains: List<CachedSessionCurtain>,
    val axisTicks: List<CachedAxisTick>,
    val strokes: StatsTrendingDayStrokes,
    val blossomGlowBrush: Brush,
    val blossomGlowRadius: Float,
    val canopyCursorGlowRadius: Float,
    val canopyCursorGlowReadingBrush: Brush,
    val canopyCursorGlowIdleBrush: Brush,
    val axisCursorGlowReadingRadius: Float,
    val axisCursorGlowIdleRadius: Float,
    val axisCursorGlowReadingBrush: Brush,
    val axisCursorGlowIdleBrush: Brush,
)

private fun buildStatsTrendingDayCache(
    mapper: DayTimelineMapper,
    density: Float,
    sessions: List<DayReadingSessionSpan>,
    colors: DayBotanicalColors,
    tickTextStyle: TextStyle,
    activeReadingStyle: TextStyle,
    textMeasurer: TextMeasurer,
): StatsTrendingDayCache {
    val widthPx = mapper.widthPx
    val baseY = StatsTrendingDayDefaults.CanopyBaseY.value * density
    val rightX = (widthPx - STRAND_EDGE_INSET_PX).coerceAtLeast(STRAND_EDGE_INSET_PX + 1f)

    val strandDeep = buildStrand(0.76f, 2.2f * density, 5.2f, 0.4f, 0.62f * density, 0.22f * density, rightX, density, mapper, baseY, sessions)
    val strandTwine = buildStrand(1.14f, 3.4f * density, 7.6f, 2.8f, 0.74f * density, 0.26f * density, rightX, density, mapper, baseY, sessions)
    val strandPrimary = buildStrand(1.00f, 1.9f * density, 4.4f, 1.4f, 1.12f * density, 0.32f * density, rightX, density, mapper, baseY, sessions)
    val strandRunner = buildStrand(0.88f, 4.0f * density, 6.1f, 4.1f, 0.44f * density, 0.16f * density, rightX, density, mapper, baseY, sessions)

    val canopy = buildCachedCanopy(
        widthPx = widthPx,
        density = density,
        mapper = mapper,
        strandDeep = strandDeep,
        strandTwine = strandTwine,
        strandPrimary = strandPrimary,
        strandRunner = strandRunner,
    )

    val accentColor = colors.botanical.periodAccent.onContainer
    val curtains = mapper.sessionLayouts.map { layout ->
        buildCachedSessionCurtain(
            widthPx = widthPx,
            density = density,
            layout = layout,
            strandPrimary = strandPrimary,
            activeReadingStyle = activeReadingStyle,
            textMeasurer = textMeasurer,
        )
    }

    val majorHours = if (mapper.isCompact) listOf(0, 6, 12, 18, 24) else (0..24 step 2).toList()
    val axisTicks = majorHours.map { h ->
        val label = if (mapper.isCompact) String.format(Locale.ROOT, "%02d", h) else String.format(Locale.ROOT, "%02d:00", h)
        CachedAxisTick(
            x = mapper.minuteToX(h * 60f),
            measured = textMeasurer.measure(label, style = tickTextStyle),
        )
    }

    val blossomGlowRadius = 7.5f * density
    val canopyCursorGlowRadius = 8f * density
    val axisCursorGlowReadingRadius = 9f * density
    val axisCursorGlowIdleRadius = 6f * density

    return StatsTrendingDayCache(
        mapper = mapper,
        canopy = canopy,
        curtains = curtains,
        axisTicks = axisTicks,
        strokes = createStatsTrendingDayStrokes(density),
        blossomGlowBrush = Brush.radialGradient(
            0.0f to accentColor.copy(alpha = 0.24f),
            0.50f to accentColor.copy(alpha = 0.08f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = blossomGlowRadius,
        ),
        blossomGlowRadius = blossomGlowRadius,
        canopyCursorGlowRadius = canopyCursorGlowRadius,
        canopyCursorGlowReadingBrush = Brush.radialGradient(
            0.0f to accentColor.copy(alpha = 0.50f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = canopyCursorGlowRadius,
        ),
        canopyCursorGlowIdleBrush = Brush.radialGradient(
            0.0f to colors.axisActiveEmptyText.copy(alpha = 0.35f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = canopyCursorGlowRadius,
        ),
        axisCursorGlowReadingRadius = axisCursorGlowReadingRadius,
        axisCursorGlowIdleRadius = axisCursorGlowIdleRadius,
        axisCursorGlowReadingBrush = Brush.radialGradient(
            0.0f to colors.axisActiveReadingText.copy(alpha = 0.45f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = axisCursorGlowReadingRadius,
        ),
        axisCursorGlowIdleBrush = Brush.radialGradient(
            0.0f to colors.colorScheme.onSurface.copy(alpha = 0.22f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = axisCursorGlowIdleRadius,
        ),
    )
}

private fun buildCachedCanopy(
    widthPx: Float,
    density: Float,
    mapper: DayTimelineMapper,
    strandDeep: StrandSample,
    strandTwine: StrandSample,
    strandPrimary: StrandSample,
    strandRunner: StrandSample,
): CachedCanopy {
    val deepPath = Path().also { traceTaperedRibbon(it, strandDeep.points, strandDeep.radii) }
    val twinePath = Path().also { traceTaperedRibbon(it, strandTwine.points, strandTwine.radii) }
    val primaryPath = Path().also { traceTaperedRibbon(it, strandPrimary.points, strandPrimary.radii) }
    val highlightPath = Path().apply {
        strandPrimary.points.forEachIndexed { idx, p ->
            val yOff = p.y - strandPrimary.radii[idx] * 0.45f
            if (idx == 0) moveTo(p.x, yOff) else lineTo(p.x, yOff)
        }
    }
    val runnerPath = Path().also { traceTaperedRibbon(it, strandRunner.points, strandRunner.radii) }

    val sessionSagPaths = mapper.sessionLayouts.map { layout ->
        val halfHighlightMin = maxOf((layout.session.endMinute - layout.session.startMinute) * 0.6f, 22f) + 28f
        val midMin = (layout.session.startMinute + layout.session.endMinute) * 0.5f
        val xMin = mapper.minuteToX(midMin - halfHighlightMin)
        val xMax = mapper.minuteToX(midMin + halfHighlightMin)
        val pts = ArrayList<Offset>()
        val radii = ArrayList<Float>()
        for (i in strandPrimary.points.indices) {
            val p = strandPrimary.points[i]
            if (p.x in xMin..xMax) {
                pts.add(p)
                radii.add(strandPrimary.radii[i] * 1.14f)
            }
        }
        if (pts.size > 2) Path().also { traceTaperedRibbon(it, pts, radii) } else null
    }

    val widthScale = (widthPx / (StatsTrendingDayDefaults.ReferenceCanopyWidthDp * density)).coerceAtLeast(1f)
    val tendrilCount = (9f * widthScale).roundToInt().coerceIn(8, 30)
    val tendrils = ArrayList<CachedCanopyTendril>(tendrilCount)
    for (i in 0 until tendrilCount) {
        val u = 0.06f + (i.toFloat() / (tendrilCount - 1)) * 0.88f + (botanicalHash01(i, 71) - 0.5f) * 0.03f
        val src = if (i % 2 == 0) strandRunner else strandPrimary
        val idx = (u * (src.points.size - 1)).toInt().coerceIn(2, srcIndexMax(src))
        val origin = src.points[idx]
        val tan = src.tangents[idx]
        val dirX = (if (botanicalHash01(i, 79) > 0.5f) 1f else -1f) * (0.45f + botanicalHash01(i, 83) * 0.45f) + tan.x * 0.25f
        val dirY = -(0.68f + botanicalHash01(i, 89) * 0.32f)
        val reach = (10f + botanicalHash01(i, 97) * 8f) * density
        val turns = 1.4f + botanicalHash01(i, 101) * 0.6f
        val curlSign = if (dirX >= 0f) 1f else -1f
        val tendrilPath = Path()
        appendTendril(tendrilPath, origin, Offset(dirX, dirY), reach, turns, curlSign, 0.8f * density, density)
        tendrils.add(CachedCanopyTendril(tendrilPath, origin, curlSign))
    }

    val leafCount = (12f * widthScale).roundToInt().coerceIn(11, 44)
    val canopyLeaves = ArrayList<CachedCanopyLeaf>(leafCount)
    for (i in 0 until leafCount) {
        val u = 0.05f + (i.toFloat() / (leafCount - 1)) * 0.90f + (botanicalHash01(i, 107) - 0.5f) * 0.03f
        val idx = (u * (strandPrimary.points.size - 1)).toInt().coerceIn(2, srcIndexMax(strandPrimary))
        val origin = strandPrimary.points[idx]
        val tan = strandPrimary.tangents[idx]
        val m = mapper.xToMinute(origin.x)
        val inSession = mapper.sessionLayouts.any { s ->
            val mid = (s.session.startMinute + s.session.endMinute) * 0.5f
            abs(m - mid) < 18f
        }
        if (inSession) continue

        val forward = if (botanicalHash01(i, 127) > 0.45f) 1f else -1f
        val leafDir = Offset(tan.x * forward, tan.y * forward - 0.32f).norm()
        val leafLen = (12f + botanicalHash01(i, 137) * 7f) * density
        val leafW = (1.9f + botanicalHash01(i, 149) * 1.0f) * density
        val bend = (botanicalHash01(i, 151) - 0.5f) * 3.2f * density
        val leafPath = Path()
        val veinPath = Path()
        appendLanceolateLeaf(
            leafPath = leafPath,
            veinPath = veinPath,
            origin = origin,
            dir = leafDir,
            length = leafLen,
            halfWidth = leafW,
            bend = bend,
        )
        canopyLeaves.add(CachedCanopyLeaf(leafPath, veinPath, origin, isEven = i % 2 == 0))
    }

    return CachedCanopy(
        deepPath = deepPath,
        twinePath = twinePath,
        primaryPath = primaryPath,
        highlightPath = highlightPath,
        runnerPath = runnerPath,
        strandPrimary = strandPrimary,
        sessionSagPaths = sessionSagPaths,
        tendrils = tendrils,
        canopyLeaves = canopyLeaves,
    )
}

private fun buildCachedSessionCurtain(
    widthPx: Float,
    density: Float,
    layout: SessionLayout,
    strandPrimary: StrandSample,
    activeReadingStyle: TextStyle,
    textMeasurer: TextMeasurer,
): CachedSessionCurtain {
    val durationMinutes = layout.session.durationMinutes
    val spreadScale = (widthPx / (420f * density)).coerceIn(0.68f, 1.05f)
    val primaryLen = ((38f + (durationMinutes / 70f) * 98f) * density).coerceIn(50f * density, 140f * density)
    val primaryHalfW = ((5.4f + (durationMinutes / 70f) * 3.8f) * density)
        .coerceIn(5.2f * density, 9.2f * density) * spreadScale

    val edgeMargin = 8f * density
    val maxSafeX = (widthPx - edgeMargin).coerceAtLeast(edgeMargin)
    val centerAnchor = strandPrimary.sampleAtX(layout.xMid).first
    val tiltSign = if (layout.index % 2 == 0) 1f else -1f
    val primaryDx = tiltSign * (1.2f + botanicalHash01(layout.index, 2) * 2.2f) * density

    val racemeConfigs = ArrayList<RacemeConfig>(6)
    if (durationMinutes < 30) {
        val sideSpan = maxOf(layout.intervalPx * 0.48f, 10f * density * spreadScale)
        if (durationMinutes >= 15) {
            racemeConfigs.add(
                RacemeConfig(
                    dx = -tiltSign * sideSpan * 0.92f,
                    len = primaryLen * (0.56f + botanicalHash01(layout.index, 5) * 0.10f),
                    halfW = primaryHalfW * 0.76f,
                    isBudHeavy = false,
                    seed = layout.index * 31 + 3,
                ),
            )
            racemeConfigs.add(
                RacemeConfig(
                    dx = tiltSign * sideSpan * 0.82f,
                    len = primaryLen * (0.36f + botanicalHash01(layout.index, 9) * 0.08f),
                    halfW = primaryHalfW * 0.64f,
                    isBudHeavy = true,
                    seed = layout.index * 31 + 11,
                ),
            )
        } else {
            racemeConfigs.add(
                RacemeConfig(
                    dx = -tiltSign * sideSpan * 0.72f,
                    len = primaryLen * (0.46f + botanicalHash01(layout.index, 5) * 0.08f),
                    halfW = primaryHalfW * 0.68f,
                    isBudHeavy = true,
                    seed = layout.index * 31 + 3,
                ),
            )
        }
        racemeConfigs.add(
            RacemeConfig(
                dx = primaryDx * 0.6f,
                len = primaryLen,
                halfW = primaryHalfW * 0.96f,
                isBudHeavy = durationMinutes < 15,
                seed = layout.index * 31 + 7,
            ),
        )
    } else if (durationMinutes < 45) {
        val spanHalf = maxOf(layout.intervalPx * 0.58f, 13f * density * spreadScale)
            .coerceAtMost(StatsTrendingDayDefaults.MaxRacemeSpanHalfMediumDp * density)
        racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 1.02f, primaryLen * (0.46f + botanicalHash01(layout.index, 7) * 0.08f), primaryHalfW * 0.72f, true, layout.index * 31 + 1))
        racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 0.46f, primaryLen * (0.68f + botanicalHash01(layout.index, 11) * 0.08f), primaryHalfW * 0.84f, false, layout.index * 31 + 3))
        racemeConfigs.add(RacemeConfig(tiltSign * spanHalf * 0.84f, primaryLen * (0.54f + botanicalHash01(layout.index, 13) * 0.08f), primaryHalfW * 0.76f, false, layout.index * 31 + 11))
        racemeConfigs.add(RacemeConfig(primaryDx, primaryLen, primaryHalfW, false, layout.index * 31 + 7))
    } else {
        val isDeepLong = durationMinutes >= 60
        val spanHalf = maxOf(layout.intervalPx * 0.64f, (if (isDeepLong) 22f else 15f) * density * spreadScale)
            .coerceAtMost(StatsTrendingDayDefaults.MaxRacemeSpanHalfWideDp * density)
        if (isDeepLong) {
            racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 1.06f, primaryLen * (0.36f + botanicalHash01(layout.index, 13) * 0.08f), primaryHalfW * 0.64f, true, layout.index * 37 + 1))
            racemeConfigs.add(RacemeConfig(tiltSign * spanHalf * 1.00f, primaryLen * (0.30f + botanicalHash01(layout.index, 17) * 0.08f), primaryHalfW * 0.60f, true, layout.index * 37 + 19))
            racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 0.62f, primaryLen * (0.76f + botanicalHash01(layout.index, 23) * 0.08f), primaryHalfW * 0.86f, false, layout.index * 37 + 5))
            racemeConfigs.add(RacemeConfig(tiltSign * spanHalf * 0.56f, primaryLen * (0.62f + botanicalHash01(layout.index, 29) * 0.08f), primaryHalfW * 0.80f, false, layout.index * 37 + 13))
            racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 0.24f, primaryLen * (0.48f + botanicalHash01(layout.index, 41) * 0.08f), primaryHalfW * 0.74f, false, layout.index * 37 + 23))
            racemeConfigs.add(RacemeConfig(primaryDx, primaryLen, primaryHalfW, false, layout.index * 37 + 9))
        } else {
            racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 1.02f, primaryLen * (0.42f + botanicalHash01(layout.index, 31) * 0.08f), primaryHalfW * 0.70f, true, layout.index * 37 + 1))
            racemeConfigs.add(RacemeConfig(tiltSign * spanHalf * 0.94f, primaryLen * (0.34f + botanicalHash01(layout.index, 37) * 0.08f), primaryHalfW * 0.66f, true, layout.index * 37 + 19))
            racemeConfigs.add(RacemeConfig(-tiltSign * spanHalf * 0.48f, primaryLen * (0.72f + botanicalHash01(layout.index, 43) * 0.08f), primaryHalfW * 0.84f, false, layout.index * 37 + 5))
            racemeConfigs.add(RacemeConfig(tiltSign * spanHalf * 0.44f, primaryLen * (0.58f + botanicalHash01(layout.index, 47) * 0.08f), primaryHalfW * 0.78f, false, layout.index * 37 + 13))
            racemeConfigs.add(RacemeConfig(primaryDx, primaryLen, primaryHalfW, false, layout.index * 37 + 9))
        }
    }

    val racemes = racemeConfigs.mapIndexed { racemeIndex, r ->
        val rx = (layout.xMid + r.dx).coerceIn(edgeMargin, maxSafeX)
        val anchor = strandPrimary.sampleAtX(rx).first
        buildCachedRaceme(
            x = rx,
            startY = anchor.y,
            lengthPx = r.len,
            maxHalfW = r.halfW,
            spreadScale = spreadScale,
            density = density,
            seed = r.seed,
            isBudHeavy = r.isBudHeavy,
            growthDelay = racemeIndex * 0.045f,
        )
    }

    val leafPairs = if (durationMinutes >= 60) 3 else 2
    val leafBaseSpread = maxOf(layout.intervalPx * 0.42f, 8f * density * spreadScale)
        .coerceAtMost(StatsTrendingDayDefaults.MaxLeafSpreadDp * density)
    val leaves = ArrayList<CachedLeaf>(leafPairs * 2)
    for (p in 0 until leafPairs) {
        val ratio = when (p) {
            0 -> 0.35f
            1 -> 0.85f
            else -> 1.25f
        }
        val lx = (layout.xMid - leafBaseSpread * ratio).coerceIn(edgeMargin, maxSafeX)
        val rx = (layout.xMid + leafBaseSpread * ratio).coerceIn(edgeMargin, maxSafeX)
        val lAnchor = strandPrimary.sampleAtX(lx).first
        val rAnchor = strandPrimary.sampleAtX(rx).first
        val lLen = (15f - p * 2.2f) * density * spreadScale
        val lWid = (2.5f - p * 0.35f) * density * spreadScale
        val isPrimary = p == 0

        val leftLeaf = Path()
        val leftVein = Path()
        appendLanceolateLeaf(leftLeaf, leftVein, lAnchor, Offset(-0.68f - p * 0.08f, 0.58f + p * 0.10f), lLen, lWid, -2.0f * density * spreadScale)
        leaves.add(CachedLeaf(leftLeaf, leftVein, isPrimary, lAnchor))

        val rightLeaf = Path()
        val rightVein = Path()
        appendLanceolateLeaf(rightLeaf, rightVein, rAnchor, Offset(0.68f + p * 0.08f, 0.58f + p * 0.10f), lLen * 0.94f, lWid, 1.9f * density * spreadScale)
        leaves.add(CachedLeaf(rightLeaf, rightVein, isPrimary, rAnchor))
    }

    val measuredTimeRange = textMeasurer.measure(
        text = "${layout.session.startTimeFormatted} – ${layout.session.endTimeFormatted}",
        style = activeReadingStyle,
    )

    val cullReachPx = maxOf(36f * density, StatsTrendingDayDefaults.MaxRacemeSpanHalfWideDp * density + 24f * density)
    return CachedSessionCurtain(
        anchorPivot = centerAnchor,
        cullReachPx = cullReachPx,
        racemes = racemes,
        leaves = leaves,
        swaySign = tiltSign,
        measuredTimeRange = measuredTimeRange,
    )
}

// endregion

// region 5. 程序化植物几何与矢量数学细节

private data class RacemeItem(
    val origin: Offset,
    val tan: Offset,
    val side: Float,
    val depthFactor: Float,
    val pedicelReach: Float,
    val blossomW: Float,
    val blossomH: Float,
    val flare: Float,
    val isBud: Boolean,
    val u: Float,
)

private data class RacemeConfig(
    val dx: Float,
    val len: Float,
    val halfW: Float,
    val isBudHeavy: Boolean,
    val seed: Int,
)

private fun buildCachedRaceme(
    x: Float,
    startY: Float,
    lengthPx: Float,
    maxHalfW: Float,
    spreadScale: Float,
    density: Float,
    seed: Int,
    isBudHeavy: Boolean,
    growthDelay: Float,
): CachedRaceme {
    val swayDir = if (seed % 2 == 0) 1f else -1f
    val lengthDp = lengthPx / density
    val swayAmp = (2.0f + (lengthDp / 140f) * 3.8f) * density * swayDir * spreadScale
    val windLean = (botanicalHash01(seed, 11) - 0.5f) * 7.5f * density * spreadScale

    val p0 = Offset(x, startY)
    val p1 = Offset(x + swayAmp * 0.34f + windLean * 0.18f, startY + lengthPx * 0.32f)
    val p2 = Offset(x - swayAmp * 0.44f + windLean * 0.62f, startY + lengthPx * 0.68f)
    val p3 = Offset(x + swayAmp * 0.16f + windLean, startY + lengthPx)

    val bractPath = Path()
    val bractLen = (4.2f + (lengthDp / 140f) * 1.4f) * density * spreadScale
    val bractHalfW = 1.35f * density * spreadScale
    appendBotanicalBud(bractPath, p0, Offset(-0.55f, 0.84f), bractLen, bractHalfW)
    appendBotanicalBud(bractPath, p0, Offset(0.55f, 0.84f), bractLen * 0.92f, bractHalfW * 0.92f)

    // 按 dp 密度无关计算花朵数量，防止高分屏花朵密度过载与粘连
    val blossomCount = (lengthDp * StatsTrendingDayDefaults.BlossomDensityPerDp)
        .roundToInt()
        .coerceIn(StatsTrendingDayDefaults.MinBlossomsPerRaceme, StatsTrendingDayDefaults.MaxBlossomsPerRaceme)
    val tStart = 0.045f
    val tEnd = 0.985f

    val backBlossoms = ArrayList<RacemeItem>()
    val midBlossoms = ArrayList<RacemeItem>()
    val frontBlossoms = ArrayList<RacemeItem>()

    fun coneEnvelope(u: Float): Float {
        if (u < 0.15f) return lerpFloat(0.68f, 1.02f, u / 0.15f)
        val falloff = (u - 0.15f) / 0.85f
        val wave = 0.93f + 0.07f * sin(u * 19f + seed * 0.3f)
        return (0.18f + 0.82f * (1f - falloff).coerceAtLeast(0f).pow(1.08f)) * wave
    }

    val goldenAngle = 2.39996323.toFloat()
    val baseAzimuth = botanicalHash01(seed, 5) * BOTANICAL_TWO_PI
    val budThreshold = if (isBudHeavy) 0.38f else 0.66f

    for (i in 0 until blossomCount) {
        val u = if (blossomCount == 1) 0.3f else i.toFloat() / (blossomCount - 1)
        val jitterT = (botanicalHash01(seed, i, 1) - 0.5f) * 0.008f
        val t = (lerpFloat(tStart, tEnd, u) + jitterT).coerceIn(0.040f, 0.988f)

        val spinePt = evalCubic(p0, p1, p2, p3, t)
        val spineTan = evalCubicTangent(p0, p1, p2, p3, t)
        val env = coneEnvelope(u)
        val phi = baseAzimuth + i * goldenAngle
        val rawSide = sin(phi)
        val depthFactor = cos(phi)
        val tiltSign = if (rawSide >= 0f) 1f else -1f
        val side = if (abs(rawSide) < 0.24f) tiltSign * 0.24f else rawSide
        val isBud = u > budThreshold
        val sizeJitter = 0.90f + botanicalHash01(seed, i, 3) * 0.20f
        val radialSpan = maxHalfW * env * sizeJitter
        val pedicelReach = if (isBud) {
            radialSpan * (0.06f + 0.08f * (1f - u))
        } else {
            radialSpan * 0.28f
        }
        val minBudW = 1.45f * density * spreadScale
        val blossomW = maxOf(
            if (isBud) minBudW else 2.55f * density * spreadScale,
            radialSpan * (if (isBud) 0.54f else 0.78f),
        )
        val blossomH = blossomW * (if (isBud) 1.82f else 1.38f)
        val flare = (if (isBud) lerpFloat(0.14f, 0.04f, u) else lerpFloat(0.38f, 0.18f, u)).coerceIn(0.04f, 0.44f)

        val item = RacemeItem(spinePt, spineTan, side, depthFactor, pedicelReach, blossomW, blossomH, flare, isBud, u)
        when {
            depthFactor < -0.22f && u < 0.84f -> backBlossoms.add(item)
            depthFactor > 0.30f && u < 0.74f -> frontBlossoms.add(item)
            else -> midBlossoms.add(item)
        }
    }

    val pedicelsPath = Path()
    val cachedBack = backBlossoms.map { f ->
        appendWisteriaBlossomGeometry(
            pedicelPath = pedicelsPath,
            origin = f.origin,
            stemTan = f.tan,
            side = f.side,
            pedicelReach = f.pedicelReach,
            blossomW = f.blossomW * 0.94f,
            blossomH = f.blossomH * 0.94f,
            flare = f.flare,
            isBud = f.isBud,
            density = density,
            u = f.u,
        )
    }

    val stemPts = ArrayList<Offset>(17)
    val stemRadii = ArrayList<Float>(17)
    val stemSegs = 16
    val stemBaseR = (0.82f + (lengthDp / 140f) * 0.34f) * density * spreadScale
    val stemTipR = 0.22f * density * spreadScale
    for (s in 0..stemSegs) {
        val t = s.toFloat() / stemSegs
        stemPts.add(evalCubic(p0, p1, p2, p3, t))
        stemRadii.add(lerpFloat(stemBaseR, stemTipR, t.coerceAtLeast(0f).pow(0.85f)))
    }
    val stemPath = Path().also { traceTaperedRibbon(it, stemPts, stemRadii) }

    val cachedMid = midBlossoms.map { f ->
        appendWisteriaBlossomGeometry(
            pedicelPath = pedicelsPath,
            origin = f.origin,
            stemTan = f.tan,
            side = f.side,
            pedicelReach = f.pedicelReach,
            blossomW = f.blossomW,
            blossomH = f.blossomH,
            flare = f.flare,
            isBud = f.isBud,
            density = density,
            u = f.u,
        )
    }

    val cachedFront = frontBlossoms.map { f ->
        appendWisteriaBlossomGeometry(
            pedicelPath = pedicelsPath,
            origin = f.origin,
            stemTan = f.tan,
            side = f.side,
            pedicelReach = f.pedicelReach * 0.85f,
            blossomW = f.blossomW * 1.02f,
            blossomH = f.blossomH * 1.02f,
            flare = f.flare,
            isBud = f.isBud,
            density = density,
            u = f.u,
        )
    }

    val pollen = (cachedBack + cachedMid + cachedFront)
        .filter { it.budPath == null }
        .filterIndexed { index, _ -> index % 4 == 0 }
        .mapIndexed { index, blossom ->
            val angle = botanicalHash01(seed, index, 43) * BOTANICAL_TWO_PI
            BotanicalPollenMote(
                origin = blossom.pivot,
                drift = Offset(cos(angle), sin(angle) * 0.65f) * (3.2f * density),
                radius = (0.32f + botanicalHash01(seed, index, 47) * 0.24f) * density,
                delay = 0.30f + blossom.u * StatsTrendingDayDefaults.BlossomStagger,
            )
        }

    return CachedRaceme(
        bractPath = bractPath,
        pedicelsPath = pedicelsPath,
        backBlossoms = cachedBack,
        stemPath = stemPath,
        midBlossoms = cachedMid,
        frontBlossoms = cachedFront,
        anchor = p0,
        growthBottomY = p3.y + maxHalfW * 2.2f + 4f * density,
        growthDelay = growthDelay,
        swaySign = swayDir,
        pollen = pollen,
    )
}

private fun appendWisteriaBlossomGeometry(
    pedicelPath: Path,
    origin: Offset,
    stemTan: Offset,
    side: Float,
    pedicelReach: Float,
    blossomW: Float,
    blossomH: Float,
    flare: Float,
    isBud: Boolean,
    density: Float,
    u: Float = 0f,
): CachedBlossom {
    val outSign = if (side >= 0f) 1f else -1f
    val attachPt = Offset(
        origin.x + side * pedicelReach,
        origin.y + maxOf(0.5f, abs(side) * pedicelReach * 0.45f + 0.4f),
    )

    if (abs(side) * pedicelReach > 0.5f) {
        val pCtrl = Offset(origin.x + side * pedicelReach * 0.72f, origin.y + 0.2f)
        pedicelPath.moveTo(origin.x, origin.y)
        pedicelPath.quadraticTo(pCtrl.x, pCtrl.y, attachPt.x, attachPt.y)
    }

    val axisDir = Offset(stemTan.x * 0.88f + side * flare, stemTan.y * 0.94f + 0.18f).norm()
    val rightNrm = Offset(axisDir.y, -axisDir.x)
    val outNrm = rightNrm * outSign
    val inNrm = outNrm * -1f

    val calyxLen = blossomH * 0.24f
    val calyxW = blossomW * 0.34f
    val calyxPath = Path().apply {
        val cLeft = attachPt + axisDir * (calyxLen * 0.85f) + outNrm * calyxW
        val cRight = attachPt + axisDir * (calyxLen * 0.85f) + inNrm * (calyxW * 0.82f)
        val cMid = attachPt + axisDir * (calyxLen * 1.05f)
        moveTo(attachPt.x, attachPt.y)
        quadraticTo(
            attachPt.x + outNrm.x * calyxW * 0.9f,
            attachPt.y + outNrm.y * calyxW * 0.9f,
            cLeft.x,
            cLeft.y,
        )
        quadraticTo(cMid.x, cMid.y, cRight.x, cRight.y)
        quadraticTo(
            attachPt.x + inNrm.x * calyxW * 0.78f,
            attachPt.y + inNrm.y * calyxW * 0.78f,
            attachPt.x,
            attachPt.y,
        )
        close()
    }

    if (isBud) {
        val bLen = blossomH
        val bWid = blossomW
        val top = attachPt
        val tip = top + axisDir * bLen + inNrm * (bWid * 0.22f)
        val midOut = top + axisDir * (bLen * 0.52f) + outNrm * (bWid * 0.54f)
        val midIn = top + axisDir * (bLen * 0.50f) + inNrm * (bWid * 0.40f)
        val budPath = Path()
        budPath.moveTo(top.x, top.y)
        budPath.cubicTo(
            top.x + axisDir.x * bLen * 0.18f + outNrm.x * bWid * 0.36f,
            top.y + axisDir.y * bLen * 0.18f + outNrm.y * bWid * 0.36f,
            midOut.x - axisDir.x * bLen * 0.15f,
            midOut.y - axisDir.y * bLen * 0.15f,
            midOut.x,
            midOut.y,
        )
        budPath.cubicTo(
            midOut.x + axisDir.x * bLen * 0.24f,
            midOut.y + axisDir.y * bLen * 0.24f,
            tip.x + outNrm.x * bWid * 0.18f,
            tip.y + outNrm.y * bWid * 0.18f,
            tip.x,
            tip.y,
        )
        budPath.cubicTo(
            tip.x + inNrm.x * bWid * 0.16f,
            tip.y + inNrm.y * bWid * 0.16f,
            midIn.x + axisDir.x * bLen * 0.22f,
            midIn.y + axisDir.y * bLen * 0.22f,
            midIn.x,
            midIn.y,
        )
        budPath.cubicTo(
            midIn.x - axisDir.x * bLen * 0.15f,
            midIn.y - axisDir.y * bLen * 0.15f,
            top.x + axisDir.x * bLen * 0.18f + inNrm.x * bWid * 0.26f,
            top.y + axisDir.y * bLen * 0.18f + inNrm.y * bWid * 0.26f,
            top.x,
            top.y,
        )
        budPath.close()
        return CachedBlossom(
            calyxPath = calyxPath,
            keelPath = null,
            bannerPath = null,
            creasePath = null,
            budPath = budPath,
            u = u,
            pivot = attachPt,
            bloomSide = outSign,
        )
    }

    val kLen = blossomH * 1.06f
    val kWid = blossomW * 0.56f
    val kTip = attachPt + axisDir * kLen + inNrm * (kWid * 0.30f)
    val kOut = attachPt + axisDir * (kLen * 0.54f) + outNrm * (kWid * 0.42f)
    val kIn = attachPt + axisDir * (kLen * 0.56f) + inNrm * (kWid * 0.58f)
    val keelTarget = Path()
    keelTarget.moveTo(attachPt.x, attachPt.y)
    keelTarget.cubicTo(
        attachPt.x + axisDir.x * kLen * 0.20f + outNrm.x * kWid * 0.34f,
        attachPt.y + axisDir.y * kLen * 0.20f + outNrm.y * kWid * 0.34f,
        kOut.x - axisDir.x * kLen * 0.16f,
        kOut.y - axisDir.y * kLen * 0.16f,
        kOut.x,
        kOut.y,
    )
    keelTarget.cubicTo(
        kOut.x + axisDir.x * kLen * 0.24f,
        kOut.y + axisDir.y * kLen * 0.24f,
        kTip.x + outNrm.x * kWid * 0.22f,
        kTip.y + outNrm.y * kWid * 0.22f,
        kTip.x,
        kTip.y,
    )
    keelTarget.cubicTo(
        kTip.x + inNrm.x * kWid * 0.22f,
        kTip.y + inNrm.y * kWid * 0.22f,
        kIn.x + axisDir.x * kLen * 0.22f,
        kIn.y + axisDir.y * kLen * 0.22f,
        kIn.x,
        kIn.y,
    )
    keelTarget.cubicTo(
        kIn.x - axisDir.x * kLen * 0.16f,
        kIn.y - axisDir.y * kLen * 0.16f,
        attachPt.x + axisDir.x * kLen * 0.18f + inNrm.x * kWid * 0.34f,
        attachPt.y + axisDir.y * kLen * 0.18f + inNrm.y * kWid * 0.34f,
        attachPt.x,
        attachPt.y,
    )
    keelTarget.close()

    val bDir = (axisDir * 0.72f + outNrm * 0.68f).norm()
    val bLat = (outNrm * 0.72f - axisDir * 0.68f).norm()
    val bLen = blossomH * 0.78f
    val bWid = blossomW * 0.64f
    val bTip = attachPt + bDir * bLen + axisDir * (bLen * 0.18f)
    val bUpper = attachPt + bDir * (bLen * 0.48f) + bLat * (bWid * 0.64f)
    val bLower = attachPt + bDir * (bLen * 0.50f) + bLat * (-bWid * 0.42f)
    val bannerTarget = Path()
    bannerTarget.moveTo(attachPt.x, attachPt.y)
    bannerTarget.cubicTo(
        attachPt.x + bDir.x * bLen * 0.16f + bLat.x * bWid * 0.50f,
        attachPt.y + bDir.y * bLen * 0.16f + bLat.y * bWid * 0.50f,
        bUpper.x - bDir.x * bLen * 0.14f,
        bUpper.y - bDir.y * bLen * 0.14f,
        bUpper.x,
        bUpper.y,
    )
    bannerTarget.cubicTo(
        bUpper.x + bDir.x * bLen * 0.24f,
        bUpper.y + bDir.y * bLen * 0.24f,
        bTip.x + bLat.x * bWid * 0.24f,
        bTip.y + bLat.y * bWid * 0.24f,
        bTip.x,
        bTip.y,
    )
    bannerTarget.cubicTo(
        bTip.x - bLat.x * bWid * 0.22f,
        bTip.y - bLat.y * bWid * 0.22f,
        bLower.x + bDir.x * bLen * 0.20f,
        bLower.y + bDir.y * bLen * 0.20f,
        bLower.x,
        bLower.y,
    )
    bannerTarget.cubicTo(
        bLower.x - bDir.x * bLen * 0.14f,
        bLower.y - bDir.y * bLen * 0.14f,
        attachPt.x + bDir.x * bLen * 0.16f - bLat.x * bWid * 0.28f,
        attachPt.y + bDir.y * bLen * 0.16f - bLat.y * bWid * 0.28f,
        attachPt.x,
        attachPt.y,
    )
    bannerTarget.close()

    val creasePath = if (blossomW > 3.0f * density) {
        val c0 = attachPt + bDir * (bLen * 0.14f)
        val cCtrl = attachPt + bDir * (bLen * 0.42f) + bLat * (bWid * 0.26f)
        val c1 = attachPt + bDir * (bLen * 0.72f) + bLat * (bWid * 0.08f)
        Path().apply {
            moveTo(c0.x, c0.y)
            quadraticTo(cCtrl.x, cCtrl.y, c1.x, c1.y)
        }
    } else {
        null
    }

    return CachedBlossom(
        calyxPath = calyxPath,
        keelPath = keelTarget,
        bannerPath = bannerTarget,
        creasePath = creasePath,
        budPath = null,
        u = u,
        pivot = attachPt,
        bloomSide = outSign,
    )
}

private fun buildStrand(
    sagFactor: Float,
    waveAmp: Float,
    waveFreq: Float,
    phase: Float,
    widthBase: Float,
    widthAmp: Float,
    rightX: Float,
    density: Float,
    mapper: DayTimelineMapper,
    baseY: Float,
    sessions: List<DayReadingSessionSpan>,
): StrandSample {
    val leftX = STRAND_EDGE_INSET_PX
    val widthScale = ((rightX - leftX) / (StatsTrendingDayDefaults.ReferenceCanopyWidthDp * density)).coerceAtLeast(1f)
    val segCount = (24f * widthScale).roundToInt().coerceIn(24, 96)
    val stepX = (rightX - leftX) / segCount
    val effectiveFreq = waveFreq * widthScale

    fun evalStrandY(x: Float): Float {
        val m = ((x - mapper.padX) / mapper.timelineSpanW) * MINUTES_PER_DAY
        val sag = computeSessionGravitySag(m, density, sessions) * sagFactor
        val u = (x - leftX) / maxOf(1f, rightX - leftX)
        val wave = sin(u * PI.toFloat() * effectiveFreq + phase) * waveAmp +
            cos(u * PI.toFloat() * (effectiveFreq * 0.55f) - phase * 0.7f) * (waveAmp * 0.45f)
        return baseY + sag + wave
    }

    val knots = ArrayList<Offset>(segCount + 1)
    val slopes = FloatArray(segCount + 1)
    for (i in 0..segCount) {
        val x = leftX + i * stepX
        val y = evalStrandY(x)
        val eps = 2.0f
        slopes[i] = (evalStrandY(x + eps) - evalStrandY(x - eps)) / (2f * eps)
        knots.add(Offset(x, y))
    }

    val pts = ArrayList<Offset>(segCount * 8 + 1)
    val tans = ArrayList<Offset>(segCount * 8 + 1)
    val radii = ArrayList<Float>(segCount * 8 + 1)
    val samplesPerSeg = 8

    for (s in 0 until segCount) {
        val k0 = knots[s]
        val k1 = knots[s + 1]
        val dx = k1.x - k0.x
        val p0 = k0
        val p1 = Offset(k0.x + dx * 0.35f, k0.y + slopes[s] * dx * 0.35f)
        val p2 = Offset(k1.x - dx * 0.35f, k1.y - slopes[s + 1] * dx * 0.35f)
        val p3 = k1

        val startI = if (s == 0) 0 else 1
        for (i in startI..samplesPerSeg) {
            val t = i.toFloat() / samplesPerSeg
            val globalU = (s + t) / segCount
            val edgeTaper = sin(PI.toFloat() * (globalU * 0.94f + 0.03f).coerceIn(0.03f, 0.97f))
            val swell = sin(globalU * PI.toFloat() * 11f * widthScale + phase) * 0.6f +
                cos(globalU * PI.toFloat() * 17f * widthScale - phase) * 0.4f
            val r = (widthBase + widthAmp * swell) * (0.48f + 0.52f * edgeTaper.coerceAtLeast(0f).pow(0.35f))
            pts.add(evalCubic(p0, p1, p2, p3, t))
            tans.add(evalCubicTangent(p0, p1, p2, p3, t))
            radii.add(maxOf(0.35f, r))
        }
    }
    return StrandSample(pts, tans, radii)
}

private fun computeSessionGravitySag(
    minute: Float,
    density: Float,
    sessions: List<DayReadingSessionSpan>,
): Float {
    var totalSag = 0f
    for (s in sessions) {
        val midMin = (s.startMinute + s.endMinute) * 0.5f
        val halfSpan = maxOf((s.endMinute - s.startMinute) * 0.55f, 22f) + 34f
        val dist = abs(minute - midMin)
        if (dist < halfSpan) {
            val q = dist / halfSpan
            val bell = (0.5f * (1f + cos(PI.toFloat() * q))).pow(1.25f)
            val depth = (6.0f + (s.durationMinutes.toFloat() / 70f).coerceIn(0f, 1f) * 11.5f) * density
            totalSag += depth * bell
        }
    }
    return totalSag.coerceAtMost(StatsTrendingDayDefaults.MaxGravitySagDp * density)
}

private fun StrandSample.sampleAtX(targetX: Float): Pair<Offset, Offset> {
    if (points.isEmpty()) return Offset.Zero to Offset(0f, 1f)
    if (targetX <= points.first().x) return points.first() to tangents.first()
    if (targetX >= points.last().x) return points.last() to tangents.last()
    var lo = 0
    var hi = points.size - 1
    while (hi - lo > 1) {
        val mid = (lo + hi) ushr 1
        if (points[mid].x <= targetX) lo = mid else hi = mid
    }
    val span = maxOf(1e-5f, points[hi].x - points[lo].x)
    val f = (targetX - points[lo].x) / span
    return lerpOffset(points[lo], points[hi], f) to lerpOffset(tangents[lo], tangents[hi], f).norm(Offset(1f, 0f))
}

private fun srcIndexMax(strand: StrandSample): Int = (strand.points.size - 3).coerceAtLeast(2)

// endregion
