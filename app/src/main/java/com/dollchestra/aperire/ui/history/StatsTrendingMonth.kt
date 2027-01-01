package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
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
import com.dollchestra.aperire.domain.stats.TrendBarPoint
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.history.flora.CachedDayPlant
import com.dollchestra.aperire.ui.history.flora.CachedMonthLeaf
import com.dollchestra.aperire.ui.history.flora.CachedMonthOrgan
import com.dollchestra.aperire.ui.history.flora.FloraCatalog
import com.dollchestra.aperire.ui.components.rememberDateFormatter
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// region 1. UI 入口与交互状态

private val GROW_STAGGER = 52.milliseconds

private object StatsTrendingMonthDefaults {
    val TotalCanvasHeight = 232.dp
    val RailTopY = 8.dp
    val RailHeight = 4.dp
    val RailOverhang = 5.dp
    val GlassBottomY = 196.dp
    val SoilBaseThickness = 7.dp
    val LedgeTopGap = 1.dp
    val LedgeHeight = 3.dp
    val DayLabelTopGap = 8.dp
    val MinPlantHeight = 14.dp
    val TopHeadroom = 10.dp
    val PaneMinWidth = 44.dp
    val PaneMaxWidth = 56.dp
    val ScrollStartPad = 16.dp
    val ScrollEndPad = 8.dp
    val EdgeFadeWidth = 18.dp
    val ScrubEdgeAutoScrollZone = 44.dp
    val ScrubEdgeAutoScrollSpeed = 400.dp
    val AxisLabelGap = 6.dp
    val AxisEndPad = 16.dp
    val AxisFallbackWidth = 46.dp
    val FrameCorner = 6.dp
    const val BudThresholdRatio = 0.30f
    const val SelectedScaleExtra = 0.05f
    const val PlantGrowDurationMs = 1_350
    const val PlantStemGrowEnd = 0.58f
    const val PlantSwayDegrees = 5.5f
    const val PlantBloomStagger = 0.36f
}

@Composable
internal fun StatsTrendingMonthSection(
    monthTrend: List<TrendBarPoint>,
    anchorEpochDay: Long,
    todayEpochDay: Long,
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

    val slotCount = monthTrend.size
    val monthStartKey = monthTrend.firstOrNull()?.labelKey ?: 0L
    val effectiveTodayEpochDay = remember(todayEpochDay, monthTrend) {
        if (todayEpochDay > 0L) {
            todayEpochDay
        } else {
            monthTrend.firstOrNull { it.isCurrent }?.labelKey ?: Long.MAX_VALUE
        }
    }

    val defaultSelectedIndex = remember(monthStartKey, slotCount, anchorEpochDay) {
        resolveDefaultSlotIndex(
            items = monthTrend,
            isPreferred = { it.labelKey == anchorEpochDay && it.durationMs > 0L },
            isActive = { it.durationMs > 0L },
            isCurrent = { it.isCurrent },
        )
    }
    val selectedIndexState = remember(monthStartKey, slotCount, anchorEpochDay) {
        mutableIntStateOf(defaultSelectedIndex)
    }

    val maxDurationMs = remember(monthTrend) {
        monthTrend.maxOfOrNull { it.durationMs }?.coerceAtLeast(0L) ?: 0L
    }
    val scale = remember(maxDurationMs) { calculateDurationAxisScale(maxDurationMs) }
    val tickLabels = scale.ticksMs.map { formatDurationScaleTick(it) }

    val dateFormatter = rememberDateFormatter("MMMd")
    val dayOfMonthValues = remember(monthTrend) {
        IntArray(monthTrend.size) { idx -> LocalDate.ofEpochDay(monthTrend[idx].labelKey).dayOfMonth }
    }

    val colors = remember(colorScheme, periodAccent) { createConservatoryColors(colorScheme, periodAccent) }
    val tickTextStyle = remember(colors.axisTickText) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.axisTickText,
        )
    }
    val tickLayouts = remember(tickLabels, tickTextStyle, textMeasurer) {
        tickLabels.map { textMeasurer.measure(it, tickTextStyle) }
    }
    val axisWidthDp = remember(tickLayouts, density) {
        val maxW = tickLayouts.maxOfOrNull { it.size.width } ?: 0
        with(density) {
            if (maxW > 0) {
                (maxW.toDp() + StatsTrendingMonthDefaults.AxisLabelGap + StatsTrendingMonthDefaults.AxisEndPad)
            } else {
                StatsTrendingMonthDefaults.AxisFallbackWidth
            }
        }
    }

    val dayLabelBaseStyle = MaterialTheme.typography.labelSmall
    val dayNormalStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
    val dayBoldStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
    val dayLabelCache = remember(dayNormalStyle, dayBoldStyle, textMeasurer) {
        MonthDayLabelCache(
            textMeasurer = textMeasurer,
            normalStyle = dayNormalStyle,
            boldStyle = dayBoldStyle,
        )
    }

    val growAnimatables = remember(monthStartKey, slotCount) {
        List(slotCount) { Animatable(0f) }
    }
    LaunchedEffect(monthStartKey, slotCount) {
        val ordered = (0 until slotCount).sortedBy { abs(it - defaultSelectedIndex) }
        ordered.forEachIndexed { rank, idx ->
            launch {
                delay(GROW_STAGGER * rank)
                growAnimatables[idx].animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = StatsTrendingMonthDefaults.PlantGrowDurationMs,
                        easing = LinearEasing,
                    ),
                )
            }
        }
    }

    val targetRatios = remember(monthTrend, scale.ceilingMs) {
        monthTrend.map { normalizeDurationSqrtRatio(it.durationMs, scale.ceilingMs) }
    }
    val ratioAnimatables = remember(monthStartKey, slotCount) {
        List(slotCount) { idx -> Animatable(targetRatios.getOrElse(idx) { 0f }) }
    }
    LaunchedEffect(targetRatios) {
        ratioAnimatables.forEachIndexed { index, anim ->
            val target = targetRatios.getOrElse(index) { 0f }
            if (anim.targetValue != target) {
                launch { anim.animateTo(target, MotionTokens.SmoothPlacementFloat) }
            }
        }
    }

    val selectionAnimatables = rememberSlotSelectionAnimatables(
        key1 = monthStartKey,
        key2 = Unit,
        slotCount = slotCount,
        selectedIndexState = selectedIndexState,
    )

    val sectionDesc = stringResource(R.string.stats_period_month)

    BindStatsHud(hudState = hudState) {
        if (slotCount <= 0) {
            null
        } else {
            val idx = selectedIndexState.intValue
            val point = monthTrend.getOrNull(idx)
            val dateText = if (point != null) {
                remember(point.labelKey, dateFormatter) {
                    dateFormatter.format(LocalDate.ofEpochDay(point.labelKey))
                }
            } else {
                ""
            }
            if (point != null) {
                val isFuture = point.labelKey > effectiveTodayEpochDay
                when {
                    point.durationMs > 0L -> HudPillContent(
                        text = stringResource(
                            R.string.stats_month_conservatory_slot,
                            dateText,
                            formatReadingDuration(point.durationMs),
                        ),
                        orderKey = anchorEpochDay,
                        isActive = true,
                        drillDownEpochDay = point.labelKey,
                    )
                    isFuture -> HudPillContent(
                        text = stringResource(R.string.stats_month_conservatory_slot_future, dateText),
                        orderKey = anchorEpochDay,
                        isActive = false,
                        textAlpha = 0.65f,
                    )
                    else -> HudPillContent(
                        text = stringResource(R.string.stats_month_conservatory_slot_empty, dateText),
                        orderKey = anchorEpochDay,
                        isActive = false,
                    )
                }
            } else {
                HudPillContent(
                    text = dateText,
                    orderKey = anchorEpochDay,
                    isActive = false,
                )
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingMonthDefaults.TotalCanvasHeight),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val startPadPx = with(density) { StatsTrendingMonthDefaults.ScrollStartPad.toPx() }
                val endPadPx = with(density) { StatsTrendingMonthDefaults.ScrollEndPad.toPx() }

                val paneWidthDp = remember(maxWidth, slotCount) {
                    if (slotCount <= 0) {
                        StatsTrendingMonthDefaults.PaneMinWidth
                    } else {
                        val availableForPanes = maxWidth -
                            StatsTrendingMonthDefaults.ScrollStartPad -
                            StatsTrendingMonthDefaults.ScrollEndPad
                        val fitted = availableForPanes / slotCount
                        fitted.coerceIn(StatsTrendingMonthDefaults.PaneMinWidth, StatsTrendingMonthDefaults.PaneMaxWidth)
                    }
                }
                val paneWidthPx = with(density) { paneWidthDp.toPx() }
                val contentWidthDp = remember(paneWidthDp, slotCount, maxWidth) {
                    if (slotCount <= 0) {
                        maxWidth
                    } else {
                        val computed = StatsTrendingMonthDefaults.ScrollStartPad +
                            paneWidthDp * slotCount +
                            StatsTrendingMonthDefaults.ScrollEndPad
                        maxOf(maxWidth, computed)
                    }
                }
                val contentWidthPx = with(density) { contentWidthDp.roundToPx().toFloat() }
                val isScrollable = contentWidthPx > viewportWidthPx + 4f

                var hasScrolledInitially by remember(monthStartKey, slotCount) { mutableStateOf(false) }
                LaunchedEffect(monthStartKey, slotCount, viewportWidthPx, isScrollable) {
                    if (!hasScrolledInitially && viewportWidthPx > 0f) {
                        if (isScrollable && slotCount > 0) {
                            val maxScroll = snapshotFlow { scrollState.maxValue }.first { it in 1 until Int.MAX_VALUE }
                            val centerX = startPadPx + defaultSelectedIndex * paneWidthPx + paneWidthPx * 0.5f
                            val targetScroll = (centerX - viewportWidthPx * 0.5f)
                                .roundToInt()
                                .coerceIn(0, maxScroll)
                            scrollState.scrollTo(targetScroll)
                        }
                        hasScrolledInitially = true
                    }
                }

                fun resolveSlot(localX: Float): Int {
                    if (slotCount <= 0) return 0
                    return ((localX - startPadPx) / paneWidthPx.coerceAtLeast(1f)).toInt().coerceIn(0, slotCount - 1)
                }

                val edgeMarginPx = with(density) { StatsTrendingMonthDefaults.EdgeFadeWidth.toPx() }
                fun selectSlot(localX: Float, ensureVisible: Boolean) {
                    val slot = resolveSlot(localX)
                    if (slot != selectedIndexState.intValue) {
                        haptics.subtleTick()
                        selectedIndexState.intValue = slot
                    }
                    if (ensureVisible && isScrollable) {
                        val paneLeft = startPadPx + slot * paneWidthPx
                        ensureRangeVisibleInScroll(
                            scrollState = scrollState,
                            rangeLeftPx = paneLeft,
                            rangeRightPx = paneLeft + paneWidthPx,
                            viewportWidthPx = viewportWidthPx,
                            edgeMarginPx = edgeMarginPx,
                            coroutineScope = coroutineScope,
                        )
                    }
                }

                val autoScrollState = rememberHorizontalEdgeAutoScrollState()
                val edgeZonePx = with(density) { StatsTrendingMonthDefaults.ScrubEdgeAutoScrollZone.toPx() }
                val maxEdgeScrollSpeedPx = with(density) { StatsTrendingMonthDefaults.ScrubEdgeAutoScrollSpeed.toPx() }

                HorizontalEdgeAutoScrollEffect(
                    state = autoScrollState,
                    scrollState = scrollState,
                    isScrollable = isScrollable,
                    viewportWidthPx = viewportWidthPx,
                    edgeZonePx = edgeZonePx,
                    maxSpeedPx = maxEdgeScrollSpeedPx,
                ) { contentX, _ ->
                    selectSlot(contentX, ensureVisible = false)
                }

                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .horizontalScrollEdgeFade(
                            scrollState = scrollState,
                            backgroundColor = colorScheme.surfaceContainer,
                            fadeWidth = StatsTrendingMonthDefaults.EdgeFadeWidth,
                        )
                        .horizontalScroll(scrollState, enabled = isScrollable),
                ) {
                    Box(
                        modifier = Modifier
                            .width(contentWidthDp)
                            .fillMaxHeight()
                            .semantics { contentDescription = sectionDesc }
                            .pointerInput(monthStartKey, slotCount, paneWidthPx, isScrollable) {
                                if (slotCount <= 0 || !isScrollable) return@pointerInput
                                detectTapGestures { offset -> selectSlot(offset.x, ensureVisible = true) }
                            }
                            .pointerInput(monthStartKey, slotCount, paneWidthPx, isScrollable, viewportWidthPx) {
                                if (slotCount <= 0 || !isScrollable) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        autoScrollState.viewportX = (offset.x - scrollState.value).coerceIn(0f, viewportWidthPx)
                                        autoScrollState.isScrubbing = true
                                        haptics.longPress()
                                        selectedIndexState.intValue = resolveSlot(offset.x)
                                    },
                                    onDragEnd = { autoScrollState.isScrubbing = false },
                                    onDragCancel = { autoScrollState.isScrubbing = false },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        autoScrollState.viewportX = (change.position.x - scrollState.value).coerceIn(0f, viewportWidthPx)
                                        selectSlot(change.position.x, ensureVisible = false)
                                    },
                                )
                            }
                            .horizontalScrubGesture(
                                key1 = monthStartKey,
                                key2 = Triple(slotCount, paneWidthPx, isScrollable),
                                enabled = slotCount > 0 && !isScrollable,
                                onTap = { x, _ -> selectSlot(x, ensureVisible = false) },
                                onScrubStart = { x, _ -> selectSlot(x, ensureVisible = false) },
                                onScrubMove = { x, _ -> selectSlot(x, ensureVisible = false) },
                                onScrubEnd = { _, _ -> },
                            )
                            .drawWithCache {
                                val cache = buildMonthConservatoryCache(
                                    widthPx = size.width,
                                    density = this.density,
                                    monthTrend = monthTrend,
                                    todayEpochDay = effectiveTodayEpochDay,
                                    paneWidthPx = paneWidthPx,
                                    startPadPx = startPadPx,
                                    endPadPx = endPadPx,
                                    scale = scale,
                                    colors = colors,
                                )

                                onDrawBehind {
                                    if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                                    val cullMarginPx = paneWidthPx * 1.2f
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
                                    drawMonthConservatory(
                                        cache = cache,
                                        monthTrend = monthTrend,
                                        dayOfMonthValues = dayOfMonthValues,
                                        selectedSlot = selectedIndexState.intValue,
                                        growAnimatables = growAnimatables,
                                        ratioAnimatables = ratioAnimatables,
                                        selectionAnimatables = selectionAnimatables,
                                        dayLabelCache = dayLabelCache,
                                        visibleLeftPx = visibleLeftPx,
                                        visibleRightPx = visibleRightPx,
                                        colors = colors,
                                    )
                                }
                            },
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(axisWidthDp)
                    .fillMaxHeight()
                    .drawWithCache {
                        val metrics = createVerticalMetrics(this.density)
                        val axisGapPx = StatsTrendingMonthDefaults.AxisLabelGap.toPx()
                        val dashWidthPx = 4.dp.toPx()

                        onDrawBehind {
                            scale.ticksMs.forEachIndexed { idx, tickMs ->
                                val tickRatio = normalizeDurationSqrtRatio(tickMs, scale.ceilingMs)
                                val tickY = metrics.soilAnchorY - metrics.maxPlantH * tickRatio
                                drawLine(
                                    color = colors.gridLine,
                                    start = Offset(0f, tickY),
                                    end = Offset(dashWidthPx, tickY),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                tickLayouts.getOrNull(idx)?.let { layout ->
                                    val maxLabelY = (metrics.glassBottomY - layout.size.height).coerceAtLeast(0f)
                                    val labelY = (tickY - layout.size.height * 0.5f).coerceIn(0f, maxLabelY)
                                    drawText(
                                        textLayoutResult = layout,
                                        topLeft = Offset(axisGapPx, labelY),
                                    )
                                }
                            }
                        }
                    },
            )
        }
    }
}

// endregion

// region 2. 配色与玻璃花橱分层绘制

@Immutable
private data class ConservatoryColors(
    val colorScheme: ColorScheme,
    val botanical: BotanicalPalette,
    val railBody: Color,
    val railHighlight: Color,
    val mullionLine: Color,
    val mullionHighlight: Color,
    val glassTopTint: Color,
    val glassMidTint: Color,
    val glassBottomTint: Color,
    val glassFutureTint: Color,
    val glassSelectedGlow: Color,
    val glassOuterBorder: Color,
    val glassSelectedBorder: Color,
    val glassSheen: Color,
    val ledgeBg: Color,
    val ledgeTop: Color,
    val gridLine: Color,
    val axisTickText: Color,
    val soilDeep: Color,
    val soilMid: Color,
    val soilHighlight: Color,
    val soilTuft: Color,
    val labelInactive: Color,
)

private class MonthConservatoryStrokes(
    val soilHighlight: Stroke,
    val leafVein: Stroke,
    val pedicel: Stroke,
    val petalOutline: Stroke,
    val crease: Stroke,
    val outerFrame: Stroke,
    val selectedBay: Stroke,
    val mullion: Stroke,
)

private fun createConservatoryColors(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): ConservatoryColors {
    val bg = colorScheme.surfaceContainer
    val accent = periodAccent.onContainer
    val accentSoft = periodAccent.container
    return ConservatoryColors(
        colorScheme = colorScheme,
        botanical = createBotanicalPalette(colorScheme, periodAccent),
        railBody = lerpColor(bg, colorScheme.onSurfaceVariant, 0.42f),
        railHighlight = colorScheme.surfaceBright.copy(alpha = 0.55f),
        mullionLine = colorScheme.outlineVariant.copy(alpha = 0.42f),
        mullionHighlight = colorScheme.surfaceBright.copy(alpha = 0.24f),
        glassTopTint = colorScheme.surfaceBright.copy(alpha = 0.22f),
        glassMidTint = colorScheme.surfaceContainerHigh.copy(alpha = 0.06f),
        glassBottomTint = colorScheme.surfaceContainerHighest.copy(alpha = 0.16f),
        glassFutureTint = colorScheme.surfaceContainerLow.copy(alpha = 0.28f),
        glassSelectedGlow = accentSoft.copy(alpha = 0.20f),
        glassOuterBorder = colorScheme.outlineVariant.copy(alpha = 0.54f),
        glassSelectedBorder = accent.copy(alpha = 0.80f),
        glassSheen = colorScheme.surfaceBright.copy(alpha = 0.14f),
        ledgeBg = colorScheme.surfaceContainerHighest,
        ledgeTop = colorScheme.outlineVariant,
        gridLine = colorScheme.outlineVariant.copy(alpha = 0.34f),
        axisTickText = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        soilDeep = lerpColor(bg, colorScheme.onSurfaceVariant, 0.30f),
        soilMid = lerpColor(bg, colorScheme.onSurfaceVariant, 0.44f),
        soilHighlight = colorScheme.onSurface.copy(alpha = 0.16f),
        soilTuft = lerpColor(bg, colorScheme.onSurfaceVariant, 0.34f),
        labelInactive = colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
    )
}

private class MonthDayLabelCache(
    private val textMeasurer: TextMeasurer,
    private val normalStyle: TextStyle,
    private val boldStyle: TextStyle,
) {
    private val normalCache = arrayOfNulls<TextLayoutResult>(32)
    private val boldCache = arrayOfNulls<TextLayoutResult>(32)

    fun resolve(dayOfMonth: Int, isBold: Boolean): TextLayoutResult {
        val clamped = dayOfMonth.coerceIn(1, 31)
        val table = if (isBold) boldCache else normalCache
        return table[clamped] ?: textMeasurer.measure(
            text = clamped.toString(),
            style = if (isBold) boldStyle else normalStyle,
        ).also { table[clamped] = it }
    }
}

private fun DrawScope.drawMonthConservatory(
    cache: MonthConservatoryCache,
    monthTrend: List<TrendBarPoint>,
    dayOfMonthValues: IntArray,
    selectedSlot: Int,
    growAnimatables: List<Animatable<Float, *>>,
    ratioAnimatables: List<Animatable<Float, *>>,
    selectionAnimatables: List<Animatable<Float, *>>,
    dayLabelCache: MonthDayLabelCache,
    visibleLeftPx: Float,
    visibleRightPx: Float,
    colors: ConservatoryColors,
) {
    val metrics = cache.metrics
    val strokes = cache.strokes
    val accentColor = colors.botanical.periodAccent.onContainer

    // 1~3. 橱窗内部：背板玻璃、纵轴虚线、连绵花坛土壤与植物剪影统一裁剪至玻璃框内
    clipPath(cache.showcaseGlassPath) {
        drawPath(cache.showcaseGlassPath, brush = cache.glassGradient)
        cache.futureMaskPath?.let { drawPath(it, color = colors.glassFutureTint) }

        for (tickY in cache.tickYs) {
            drawLine(
                color = colors.gridLine,
                start = Offset(cache.frameLeftX, tickY),
                end = Offset(cache.frameRightX, tickY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = cache.dashEffect,
            )
        }

        cache.bays.forEachIndexed { idx, bay ->
            if (bay.right < visibleLeftPx || bay.left > visibleRightPx) return@forEachIndexed
            val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
            if (selW > 0.02f) {
                drawRect(
                    color = colors.glassSelectedGlow.copy(alpha = colors.glassSelectedGlow.alpha * selW),
                    topLeft = Offset(bay.left, metrics.glassTopY),
                    size = Size(bay.right - bay.left, metrics.glassBottomY - metrics.glassTopY),
                )
            }
        }

        val soilBed = cache.soilBed
        drawPath(soilBed.deepPath, color = colors.soilDeep)
        drawPath(soilBed.midPath, color = colors.soilMid)
        drawPath(soilBed.highlightPath, color = colors.soilHighlight, style = strokes.soilHighlight)
        drawPath(soilBed.tuftsPath, color = colors.soilTuft)

        cache.bays.forEachIndexed { idx, bay ->
            if (idx == selectedSlot) return@forEachIndexed
            if (bay.right < visibleLeftPx || bay.left > visibleRightPx) return@forEachIndexed
            val point = monthTrend.getOrNull(idx) ?: return@forEachIndexed
            if (point.labelKey > cache.todayEpochDay) return@forEachIndexed
            val grow = (growAnimatables.getOrNull(idx)?.value ?: 1f).coerceAtLeast(0f)
            val ratio = ratioAnimatables.getOrNull(idx)?.value ?: 0f
            val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
            drawBayPlant(bay, cache, point.durationMs > 0L, ratio, grow, selW, colors.botanical)
        }
        if (selectedSlot in cache.bays.indices) {
            val bay = cache.bays[selectedSlot]
            val point = monthTrend[selectedSlot]
            if (point.labelKey <= cache.todayEpochDay &&
                bay.right >= visibleLeftPx &&
                bay.left <= visibleRightPx
            ) {
                val grow = (growAnimatables.getOrNull(selectedSlot)?.value ?: 1f).coerceAtLeast(0f)
                val ratio = ratioAnimatables.getOrNull(selectedSlot)?.value ?: 0f
                val selW = (selectionAnimatables.getOrNull(selectedSlot)?.value ?: 1f).coerceIn(0f, 1f)
                drawBayPlant(bay, cache, point.durationMs > 0L, ratio, grow, selW, colors.botanical)
            }
        }

        // 4. 前景橱窗玻璃反光斜纹
        drawPath(cache.sheenOverlayPath, color = colors.glassSheen)
    }

    for (i in 1 until cache.bays.size) {
        val mx = cache.bays[i].left
        if (mx < visibleLeftPx || mx > visibleRightPx) continue
        drawLine(
            color = colors.mullionLine,
            start = Offset(mx, metrics.glassTopY),
            end = Offset(mx, metrics.glassBottomY),
            strokeWidth = strokes.mullion.width,
        )
        drawLine(
            color = colors.mullionHighlight,
            start = Offset(mx + 0.9.dp.toPx(), metrics.glassTopY + 4.dp.toPx()),
            end = Offset(mx + 0.9.dp.toPx(), metrics.glassBottomY - 4.dp.toPx()),
            strokeWidth = 0.6.dp.toPx(),
        )
    }

    drawPath(cache.showcaseGlassPath, color = colors.glassOuterBorder, style = strokes.outerFrame)

    cache.bays.forEachIndexed { idx, bay ->
        if (bay.right < visibleLeftPx || bay.left > visibleRightPx) return@forEachIndexed
        val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
        if (selW > 0.05f) {
            drawRect(
                color = colors.glassSelectedBorder.copy(alpha = colors.glassSelectedBorder.alpha * selW),
                topLeft = Offset(bay.left, metrics.glassTopY),
                size = Size(bay.right - bay.left, metrics.glassBottomY - metrics.glassTopY),
                style = strokes.selectedBay,
            )
        }
    }

    drawRoundRect(
        color = colors.railBody,
        topLeft = Offset(cache.railLeftX, metrics.railTopY),
        size = Size(cache.railWidth, metrics.railHeight),
        cornerRadius = cache.railCorner,
    )
    drawLine(
        color = colors.railHighlight,
        start = Offset(cache.railLeftX + cache.railCorner.x, metrics.railTopY + 0.7.dp.toPx()),
        end = Offset(cache.railRightX - cache.railCorner.x, metrics.railTopY + 0.7.dp.toPx()),
        strokeWidth = 0.9.dp.toPx(),
        cap = StrokeCap.Round,
    )

    drawRoundRect(
        color = colors.ledgeBg,
        topLeft = Offset(cache.frameLeftX, metrics.ledgeTopY),
        size = Size(cache.frameRightX - cache.frameLeftX, metrics.ledgeHeight),
        cornerRadius = cache.ledgeCorner,
    )
    drawLine(
        color = colors.ledgeTop,
        start = Offset(cache.frameLeftX, metrics.ledgeTopY + 0.5.dp.toPx()),
        end = Offset(cache.frameRightX, metrics.ledgeTopY + 0.5.dp.toPx()),
        strokeWidth = 1.dp.toPx(),
    )

    // 5. 底部日期刻度与今日圆点（仅按视口懒测并绘制可见日期）
    cache.bays.forEachIndexed { idx, bay ->
        if (bay.right < visibleLeftPx || bay.left > visibleRightPx) return@forEachIndexed
        val point = monthTrend.getOrNull(idx) ?: return@forEachIndexed
        val dayOfMonth = dayOfMonthValues.getOrNull(idx) ?: return@forEachIndexed
        val isFuture = point.labelKey > cache.todayEpochDay
        val isActive = point.durationMs > 0L
        val selW = (selectionAnimatables.getOrNull(idx)?.value ?: 0f).coerceIn(0f, 1f)
        val isSelected = idx == selectedSlot
        val dayLayout = dayLabelCache.resolve(dayOfMonth = dayOfMonth, isBold = isSelected)
        val baseColor = when {
            isFuture -> colors.labelInactive.copy(alpha = 0.55f)
            isActive -> colors.colorScheme.onSurface
            else -> colors.labelInactive
        }
        val textColor = lerpColor(baseColor, accentColor, selW)
        drawText(
            textLayoutResult = dayLayout,
            color = textColor,
            topLeft = Offset(bay.centerX - dayLayout.size.width * 0.5f, metrics.dayLabelTopY),
        )
        if (point.isCurrent) {
            drawCircle(
                color = accentColor,
                radius = 2.dp.toPx(),
                center = Offset(bay.centerX, metrics.dayLabelTopY + dayLayout.size.height + 4.dp.toPx()),
            )
        }
    }
}

private fun DrawScope.drawBayPlant(
    bay: CachedWindowBay,
    cache: MonthConservatoryCache,
    isActive: Boolean,
    ratio: Float,
    grow: Float,
    selW: Float,
    colors: BotanicalPalette,
) {
    val g = grow.coerceIn(0f, 1f)
    if (g <= 0.005f) return
    val plant = bay.resolvePlant()

    val stemColor = lerpColor(colors.stemUnselected, colors.stemSelected, selW)
    val leafBackColor = lerpColor(colors.leafBackUnselected, colors.leafBackSelected, selW)
    val leafFrontColor = lerpColor(colors.leafFrontUnselected, colors.leafFrontSelected, selW)
    val floretBackColor = lerpColor(colors.floretBackUnselected, colors.floretBackSelected, selW)
    val floretMidColor = lerpColor(colors.floretMidUnselected, colors.floretMidSelected, selW)
    val floretFrontColor = lerpColor(colors.floretFrontUnselected, colors.floretFrontSelected, selW)
    val budColor = lerpColor(colors.budUnselected, colors.budSelected, selW)
    val berryColor = lerpColor(colors.berryUnselected, colors.berrySelected, selW)
    val dewdropColor = lerpColor(colors.dewdropUnselected, colors.dewdropSelected, selW)
    val dewHighlightColor = lerpColor(colors.dewHighlightUnselected, colors.dewHighlightSelected, selW)
    val petalOutlineColor = if (selW > 0.5f) colors.petalOutlineSelected else colors.petalOutlineUnselected
    val showCrease = selW > 0.45f
    val strokes = cache.strokes

    if (isActive && selW > 0.02f) {
        drawCircle(
            brush = plant.auraBrush,
            radius = plant.auraRadius,
            center = plant.auraCenter,
            alpha = selW * g,
        )
    }

    val selectBoost = 1f + StatsTrendingMonthDefaults.SelectedScaleExtra * selW
    val heightFactor = if (isActive) {
        val targetPlantH = (cache.metrics.maxPlantH * ratio.coerceIn(0f, 1f)).coerceAtLeast(cache.metrics.minPlantH)
        targetPlantH / plant.nominalPlantH.coerceAtLeast(1f)
    } else {
        1f
    }
    val swayDegrees = dampedSway(
        progress = g,
        cycles = 1.6f,
        decay = 2.3f,
        maxDegrees = plant.swaySign * StatsTrendingMonthDefaults.PlantSwayDegrees,
    )

    fun drawLeaf(leaf: CachedMonthLeaf) {
        val lg = botanicalStage(g, leaf.growthDelay, leaf.growthDelay + 0.40f)
        if (lg <= 0f) return
        val leafScale = easeOutBack(lg, 1.25f).coerceAtLeast(0.01f)
        val leafRot = leaf.dirX * (1f - easeOutCubic(lg)) * 18f
        withTransform({
            rotate(degrees = leafRot, pivot = leaf.origin)
            scale(scaleX = 0.22f + 0.78f * leafScale, scaleY = leafScale, pivot = leaf.origin)
        }) {
            drawPath(leaf.leafPath, color = if (leaf.isBack) leafBackColor else leafFrontColor)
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

    fun drawOrgan(organ: CachedMonthOrgan) {
        organ.pedicelPath?.let { pedicel ->
            val pedStart = (organ.growthStart - 0.12f).coerceAtLeast(0f)
            val pedProgress = easeOutCubic(botanicalStage(g, pedStart, organ.growthStart + 0.06f))
            if (pedProgress > 0.01f) {
                scale(scaleX = pedProgress, scaleY = pedProgress, pivot = organ.pedicelOrigin) {
                    drawPath(pedicel, color = stemColor, style = strokes.pedicel)
                }
            }
        }

        val og = botanicalStage(g, organ.growthStart, organ.growthStart + 0.30f)
        if (og <= 0f) return

        if (organ.isBud) {
            val budScale = easeOutBack(og, 1.38f).coerceAtLeast(0.01f)
            withTransform({
                rotate(degrees = (1f - easeOutCubic(og)) * -10f * organ.unfurlSide, pivot = organ.pivot)
                scale(scaleX = budScale, scaleY = budScale, pivot = organ.pivot)
            }) {
                drawPath(organ.mainPath, color = budColor)
                drawPath(organ.mainPath, color = petalOutlineColor, style = strokes.petalOutline)
            }
            return
        }

        val open = easeOutCubic(og)
        val back = easeOutBack(og, 1.18f).coerceAtLeast(0.01f)
        val flare = if (og >= 1f) 1f else 1f + sin(og * PI.toFloat()) * (1f - og) * 0.26f
        val petalColor = when (organ.layer) {
            0 -> floretBackColor
            1 -> floretMidColor
            else -> floretFrontColor
        }

        withTransform({
            rotate(degrees = (1f - open) * -14f * organ.unfurlSide, pivot = organ.pivot)
            scale(
                scaleX = (back * flare).coerceAtLeast(0.01f),
                scaleY = (back * (2f - flare)).coerceAtLeast(0.01f),
                pivot = organ.pivot,
            )
        }) {
            if (og < 0.98f) {
                drawCircle(
                    brush = cache.blossomGlowBrush,
                    radius = cache.blossomGlowRadius,
                    center = organ.pivot,
                    alpha = sin(og * PI.toFloat()) * lerpFloat(0.18f, 0.48f, selW),
                )
            }
            organ.calyxPath?.let { drawPath(it, color = leafBackColor) }
            organ.backPath?.let { drawPath(it, color = floretBackColor) }
            drawPath(organ.mainPath, color = petalColor)
            drawPath(organ.mainPath, color = petalOutlineColor, style = strokes.petalOutline)
            if (showCrease) {
                val creaseAlpha = botanicalStage(og, 0.55f, 1f)
                if (creaseAlpha > 0f) {
                    organ.creasePath?.let { crease ->
                        drawPath(
                            crease,
                            color = colors.creaseSelected.copy(alpha = colors.creaseSelected.alpha * creaseAlpha),
                            style = strokes.crease,
                        )
                    }
                }
            }
        }
    }

    withTransform({
        rotate(degrees = swayDegrees, pivot = plant.soilAnchor)
        scale(scaleX = selectBoost, scaleY = heightFactor * selectBoost, pivot = plant.soilAnchor)
    }) {
        for (leaf in plant.leaves) {
            if (leaf.isBack) drawLeaf(leaf)
        }

        val stemEase = easeOutCubic(botanicalStage(g, 0f, StatsTrendingMonthDefaults.PlantStemGrowEnd))
        if (stemEase > 0.005f) {
            val clipTop = lerpFloat(plant.soilAnchor.y, plant.stemTopY, stemEase)
            clipRect(
                left = plant.soilAnchor.x - plant.maxHalfExtentX,
                top = clipTop,
                right = plant.soilAnchor.x + plant.maxHalfExtentX,
                bottom = plant.soilAnchor.y + 4.dp.toPx(),
            ) {
                drawPath(plant.stemPath, color = stemColor)
            }
        }

        for (organ in plant.organs) {
            if (organ.layer == 0) drawOrgan(organ)
        }
        for (leaf in plant.leaves) {
            if (!leaf.isBack) drawLeaf(leaf)
        }
        for (organ in plant.organs) {
            if (organ.layer == 1) drawOrgan(organ)
        }
        for (organ in plant.organs) {
            if (organ.layer == 2) drawOrgan(organ)
        }
        for (organ in plant.organs) {
            if (organ.layer == 3) drawOrgan(organ)
        }

        for (berry in plant.berries) {
            val bg = botanicalStage(g, berry.growthStart, berry.growthStart + 0.22f)
            if (bg <= 0f) continue
            val r = berry.dot.radius * easeOutBack(bg, 1.4f).coerceAtLeast(0f)
            drawCircle(color = berryColor, radius = r, center = berry.dot.pos)
        }

        drawBotanicalPollenMotes(plant.pollen, g, colors.floretTipTint)

        plant.dew?.let { dew ->
            drawBotanicalDewdrop(
                dewdrop = dew,
                dewGrowth = botanicalStage(g, 0.72f, 1f),
                selectionWeight = selW,
                glowBrush = cache.dewGlowBrush,
                glowRadius = cache.dewGlowRadius,
                dewdropColor = dewdropColor,
                dewHighlightColor = dewHighlightColor,
            )
        }
    }
}

// endregion

// region 3. 连续土层、玻璃橱窗与植物剪影缓存构建

private class MonthVerticalMetrics(
    val railTopY: Float,
    val railHeight: Float,
    val glassTopY: Float,
    val glassBottomY: Float,
    val ledgeTopY: Float,
    val ledgeHeight: Float,
    val dayLabelTopY: Float,
    val soilAnchorY: Float,
    val minPlantH: Float,
    val maxPlantH: Float,
)

private fun createVerticalMetrics(density: Float): MonthVerticalMetrics {
    val railTopY = StatsTrendingMonthDefaults.RailTopY.value * density
    val railHeight = StatsTrendingMonthDefaults.RailHeight.value * density
    val glassTopY = railTopY + railHeight
    val glassBottomY = StatsTrendingMonthDefaults.GlassBottomY.value * density
    val ledgeTopY = glassBottomY + StatsTrendingMonthDefaults.LedgeTopGap.value * density
    val ledgeHeight = StatsTrendingMonthDefaults.LedgeHeight.value * density
    val dayLabelTopY = ledgeTopY + ledgeHeight + StatsTrendingMonthDefaults.DayLabelTopGap.value * density
    val soilAnchorY = glassBottomY - StatsTrendingMonthDefaults.SoilBaseThickness.value * density
    val minPlantH = StatsTrendingMonthDefaults.MinPlantHeight.value * density
    val maxPlantTopY = glassTopY + StatsTrendingMonthDefaults.TopHeadroom.value * density
    val maxPlantH = (soilAnchorY - maxPlantTopY).coerceAtLeast(minPlantH + 12f * density)
    return MonthVerticalMetrics(
        railTopY = railTopY,
        railHeight = railHeight,
        glassTopY = glassTopY,
        glassBottomY = glassBottomY,
        ledgeTopY = ledgeTopY,
        ledgeHeight = ledgeHeight,
        dayLabelTopY = dayLabelTopY,
        soilAnchorY = soilAnchorY,
        minPlantH = minPlantH,
        maxPlantH = maxPlantH,
    )
}

private class SoilTerrainSample(
    val points: List<Offset>,
    val minX: Float,
    val maxX: Float,
) {
    fun sampleYAtX(x: Float): Float {
        if (points.isEmpty()) return 0f
        if (points.size == 1) return points[0].y
        val u = ((x - minX) / (maxX - minX).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val idxF = u * (points.size - 1)
        val idx = idxF.toInt().coerceIn(0, points.size - 2)
        val f = idxF - idx
        return lerpFloat(points[idx].y, points[idx + 1].y, f)
    }
}

private class CachedSoilBed(
    val deepPath: Path,
    val midPath: Path,
    val highlightPath: Path,
    val tuftsPath: Path,
)

private class CachedWindowBay(
    val left: Float,
    val right: Float,
    val centerX: Float,
    private val plantFactory: () -> CachedDayPlant,
) {
    private var cachedPlant: CachedDayPlant? = null

    fun resolvePlant(): CachedDayPlant = cachedPlant ?: plantFactory().also { cachedPlant = it }
}

private class MonthConservatoryCache(
    val metrics: MonthVerticalMetrics,
    val strokes: MonthConservatoryStrokes,
    val todayEpochDay: Long,
    val frameLeftX: Float,
    val frameRightX: Float,
    val railLeftX: Float,
    val railRightX: Float,
    val railWidth: Float,
    val railCorner: CornerRadius,
    val ledgeCorner: CornerRadius,
    val showcaseGlassPath: Path,
    val futureMaskPath: Path?,
    val sheenOverlayPath: Path,
    val soilBed: CachedSoilBed,
    val tickYs: List<Float>,
    val bays: List<CachedWindowBay>,
    val glassGradient: Brush,
    val dashEffect: PathEffect,
    val dewGlowBrush: Brush,
    val dewGlowRadius: Float,
    val blossomGlowBrush: Brush,
    val blossomGlowRadius: Float,
)

private fun buildMonthConservatoryCache(
    widthPx: Float,
    density: Float,
    monthTrend: List<TrendBarPoint>,
    todayEpochDay: Long,
    paneWidthPx: Float,
    startPadPx: Float,
    endPadPx: Float,
    scale: DurationAxisScale,
    colors: ConservatoryColors,
): MonthConservatoryCache {
    val metrics = createVerticalMetrics(density)
    val slotCount = monthTrend.size
    val overhangPx = StatsTrendingMonthDefaults.RailOverhang.value * density
    val frameLeftX = startPadPx
    val frameRightX = if (slotCount > 0) {
        startPadPx + slotCount * paneWidthPx
    } else {
        (widthPx - endPadPx).coerceAtLeast(frameLeftX + 1f)
    }
    val railLeftX = (frameLeftX - overhangPx).coerceAtLeast(2f * density)
    val railRightX = (frameRightX + overhangPx).coerceAtMost(widthPx - 2f * density)
    val frameCorner = CornerRadius(StatsTrendingMonthDefaults.FrameCorner.value * density)

    val showcaseGlassPath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(frameLeftX, metrics.glassTopY, frameRightX, metrics.glassBottomY),
                topLeft = CornerRadius(2f * density),
                topRight = CornerRadius(2f * density),
                bottomLeft = frameCorner,
                bottomRight = frameCorner,
            ),
        )
    }

    val firstFutureIdx = monthTrend.indexOfFirst { it.labelKey > todayEpochDay }
    val futureMaskPath = if (firstFutureIdx != -1) {
        val fx = frameLeftX + firstFutureIdx * paneWidthPx
        Path().apply {
            addRect(Rect(fx, metrics.glassTopY, frameRightX, metrics.glassBottomY))
        }
    } else {
        null
    }

    val sheenOverlayPath = buildShowcaseSheenPath(
        frameLeftX = frameLeftX,
        frameRightX = frameRightX,
        glassTopY = metrics.glassTopY,
        glassBottomY = metrics.glassBottomY,
        paneWidthPx = paneWidthPx,
        slotCount = slotCount,
        density = density,
    )

    val soilSample = sampleContinuousSoilTerrain(
        frameLeftX = frameLeftX,
        frameRightX = frameRightX,
        paneWidthPx = paneWidthPx,
        monthTrend = monthTrend,
        todayEpochDay = todayEpochDay,
        baseY = metrics.soilAnchorY,
        density = density,
    )
    val soilBed = buildContinuousSoilBed(
        sample = soilSample,
        glassBottomY = metrics.glassBottomY,
        todayEpochDay = todayEpochDay,
        frameLeftX = frameLeftX,
        paneWidthPx = paneWidthPx,
        monthTrend = monthTrend,
        density = density,
    )

    val tickYs = scale.ticksMs.map { tickMs ->
        val r = normalizeDurationSqrtRatio(tickMs, scale.ceilingMs)
        metrics.soilAnchorY - metrics.maxPlantH * r
    }

    val accent = colors.botanical.periodAccent.onContainer
    val bays = monthTrend.mapIndexed { idx, point ->
        val left = startPadPx + idx * paneWidthPx
        val right = left + paneWidthPx
        val centerX = left + paneWidthPx * 0.5f
        val ratio = normalizeDurationSqrtRatio(point.durationMs, scale.ceilingMs)
        val date = LocalDate.ofEpochDay(point.labelKey)
        val anchorY = soilSample.sampleYAtX(centerX) + 1.5f * density
        val isActive = point.durationMs > 0L

        CachedWindowBay(
            left = left,
            right = right,
            centerX = centerX,
            plantFactory = {
                FloraCatalog.buildDayBotanicalPlant(
                    centerX = centerX,
                    soilAnchorY = anchorY,
                    paneWidthPx = paneWidthPx,
                    minPlantH = metrics.minPlantH,
                    maxPlantH = metrics.maxPlantH,
                    density = density,
                    date = date,
                    dayIndex = idx,
                    isActive = isActive,
                    ratio = ratio,
                    budThresholdRatio = StatsTrendingMonthDefaults.BudThresholdRatio,
                    bloomStagger = StatsTrendingMonthDefaults.PlantBloomStagger,
                    accentColor = accent,
                )
            },
        )
    }

    val dewGlowRadius = 11f * density
    val blossomGlowRadius = 7.5f * density
    return MonthConservatoryCache(
        metrics = metrics,
        strokes = MonthConservatoryStrokes(
            soilHighlight = Stroke(width = 0.75f * density, cap = StrokeCap.Round),
            leafVein = Stroke(width = 0.55f * density, cap = StrokeCap.Round),
            pedicel = Stroke(width = 0.55f * density, cap = StrokeCap.Round),
            petalOutline = Stroke(width = 0.44f * density),
            crease = Stroke(width = 0.42f * density, cap = StrokeCap.Round),
            outerFrame = Stroke(width = 0.95f * density),
            selectedBay = Stroke(width = 1.35f * density),
            mullion = Stroke(width = 0.85f * density),
        ),
        todayEpochDay = todayEpochDay,
        frameLeftX = frameLeftX,
        frameRightX = frameRightX,
        railLeftX = railLeftX,
        railRightX = railRightX,
        railWidth = (railRightX - railLeftX).coerceAtLeast(1f),
        railCorner = CornerRadius(metrics.railHeight * 0.5f),
        ledgeCorner = CornerRadius(metrics.ledgeHeight * 0.5f),
        showcaseGlassPath = showcaseGlassPath,
        futureMaskPath = futureMaskPath,
        sheenOverlayPath = sheenOverlayPath,
        soilBed = soilBed,
        tickYs = tickYs,
        bays = bays,
        glassGradient = Brush.verticalGradient(
            colors = listOf(colors.glassTopTint, colors.glassMidTint, colors.glassBottomTint),
            startY = metrics.glassTopY,
            endY = metrics.glassBottomY,
        ),
        dashEffect = PathEffect.dashPathEffect(floatArrayOf(4f * density, 4f * density)),
        dewGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.32f),
            0.48f to accent.copy(alpha = 0.10f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = dewGlowRadius,
        ),
        dewGlowRadius = dewGlowRadius,
        blossomGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.36f),
            0.48f to accent.copy(alpha = 0.11f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = blossomGlowRadius,
        ),
        blossomGlowRadius = blossomGlowRadius,
    )
}

private fun buildShowcaseSheenPath(
    frameLeftX: Float,
    frameRightX: Float,
    glassTopY: Float,
    glassBottomY: Float,
    paneWidthPx: Float,
    slotCount: Int,
    density: Float,
): Path {
    val path = Path()
    val h = glassBottomY - glassTopY
    val skew = h * 0.24f
    val periodPanes = 3
    var i = 0
    while (i < slotCount.coerceAtLeast(1)) {
        val x0 = frameLeftX + i * paneWidthPx + 8f * density
        if (x0 < frameRightX) {
            val w1 = 6f * density
            path.moveTo(x0, glassTopY)
            path.lineTo(x0 + w1, glassTopY)
            path.lineTo(x0 + w1 - skew, glassBottomY)
            path.lineTo(x0 - skew, glassBottomY)
            path.close()

            val x1 = x0 + 10f * density
            val w2 = 2.2f * density
            path.moveTo(x1, glassTopY)
            path.lineTo(x1 + w2, glassTopY)
            path.lineTo(x1 + w2 - skew, glassBottomY)
            path.lineTo(x1 - skew, glassBottomY)
            path.close()
        }
        i += periodPanes
    }
    return path
}

private fun sampleContinuousSoilTerrain(
    frameLeftX: Float,
    frameRightX: Float,
    paneWidthPx: Float,
    monthTrend: List<TrendBarPoint>,
    todayEpochDay: Long,
    baseY: Float,
    density: Float,
): SoilTerrainSample {
    val totalW = (frameRightX - frameLeftX).coerceAtLeast(1f)
    val stepPx = 6f * density
    val count = (totalW / stepPx).roundToInt().coerceAtLeast(24)
    val pts = ArrayList<Offset>(count + 1)

    for (i in 0..count) {
        val u = i.toFloat() / count
        val x = frameLeftX + u * totalW
        val wave = sin(u * PI.toFloat() * 7.5f + 0.4f) * (1.8f * density) +
            cos(u * PI.toFloat() * 14f - 0.8f) * (0.9f * density)

        var moundBump = 0f
        for (idx in monthTrend.indices) {
            val pt = monthTrend[idx]
            if (pt.labelKey > todayEpochDay) continue
            val cx = frameLeftX + idx * paneWidthPx + paneWidthPx * 0.5f
            val halfSpan = paneWidthPx * 0.55f
            val dist = abs(x - cx)
            if (dist < halfSpan) {
                val q = dist / halfSpan
                val bell = (0.5f * (1f + cos(PI.toFloat() * q))).pow(1.4f)
                val rise = if (pt.durationMs > 0L) (2.6f + pt.normalizedRatio * 2.2f) * density else 1.2f * density
                moundBump += rise * bell
            }
        }
        val y = baseY + wave - moundBump.coerceAtMost(5.5f * density)
        pts.add(Offset(x, y))
    }
    return SoilTerrainSample(pts, frameLeftX, frameRightX)
}

private fun buildContinuousSoilBed(
    sample: SoilTerrainSample,
    glassBottomY: Float,
    todayEpochDay: Long,
    frameLeftX: Float,
    paneWidthPx: Float,
    monthTrend: List<TrendBarPoint>,
    density: Float,
): CachedSoilBed {
    val pts = sample.points
    val deepPath = Path().apply {
        if (pts.isNotEmpty()) {
            moveTo(pts.first().x, glassBottomY)
            for (p in pts) lineTo(p.x, p.y)
            lineTo(pts.last().x, glassBottomY)
            close()
        }
    }

    val midPath = Path().apply {
        if (pts.isNotEmpty()) {
            moveTo(pts.first().x, pts.first().y + 2.8f * density)
            for (p in pts) lineTo(p.x, p.y)
            for (i in pts.indices.reversed()) {
                val p = pts[i]
                val thickness = (2.4f + 0.9f * sin(i * 0.55f)) * density
                lineTo(p.x, (p.y + thickness).coerceAtMost(glassBottomY))
            }
            close()
        }
    }

    val highlightPath = Path().apply {
        pts.forEachIndexed { idx, p ->
            if (idx == 0) moveTo(p.x, p.y + 0.4f * density) else lineTo(p.x, p.y + 0.4f * density)
        }
    }

    val tuftsPath = Path()
    for (idx in monthTrend.indices) {
        val pt = monthTrend[idx]
        if (pt.labelKey > todayEpochDay) continue
        val leftX = frameLeftX + idx * paneWidthPx
        val cx = leftX + paneWidthPx * 0.5f
        for (k in 0..2) {
            val side = if (k == 0) -1f else if (k == 1) 1f else (if (idx % 2 == 0) -0.55f else 0.55f)
            val tx = cx + side * paneWidthPx * (0.28f + botanicalHash01(idx, k * 7 + 3) * 0.14f)
            val ty = sample.sampleYAtX(tx) + 0.8f * density
            val dir = Offset(side * (0.35f + botanicalHash01(idx, k * 11) * 0.35f), -0.92f)
            val len = (3.4f + botanicalHash01(idx, k * 13 + 5) * 3.0f) * density
            appendBladeSilhouette(tuftsPath, Offset(tx, ty), dir, len, 0.72f * density, side * 0.8f * density)
        }
    }

    return CachedSoilBed(deepPath, midPath, highlightPath, tuftsPath)
}

private fun appendBladeSilhouette(
    path: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    bend: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length + n * bend
    val mid = origin + d * (length * 0.45f) + n * (bend * 0.45f)
    path.moveTo(origin.x + n.x * halfWidth, origin.y + n.y * halfWidth)
    path.quadraticTo(mid.x + n.x * halfWidth * 0.5f, mid.y + n.y * halfWidth * 0.5f, tip.x, tip.y)
    path.quadraticTo(mid.x - n.x * halfWidth * 0.5f, mid.y - n.y * halfWidth * 0.5f, origin.x - n.x * halfWidth, origin.y - n.y * halfWidth)
    path.close()
}

// endregion
