package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.components.currentJavaLocale
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// region 1. 入口与配置契约

private const val SELECTED_NODE_SCALE_EXTRA = 0.18f
private const val PEAK_RELATIVE_THRESHOLD = 0.85f
private const val MID_RELATIVE_THRESHOLD = 0.40f
private const val VINE_REVEAL_DURATION_MS = 560
private val NODE_BLOOM_STAGGER = 46.milliseconds

private object StatsTrendingWeekDefaults {
    val TotalCanvasHeight = 182.dp
    val PlotBottomY = 154.dp
    val MaxPlotHeight = 122.dp
    val HorizontalPad = 20.dp
    val AxisLabelGap = 8.dp
    val AxisFallbackWidth = 36.dp
    val SelectedLiftY = 2.8.dp
    val GroundBarHeight = 2.5.dp
    val GroundTopGap = 2.dp
    val DayLabelTopGap = 9.dp
}

@Composable
internal fun StatsTrendingWeekSection(
    weekTrend: List<TrendBarPoint>,
    anchorEpochDay: Long,
    periodAccent: ExpressiveAccentPair,
    hudState: MutableState<HudPillContent?>,
    modifier: Modifier = Modifier,
    textMeasurer: TextMeasurer = rememberTextMeasurer(),
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = AperireHaptics.current
    val palette = remember(colorScheme, periodAccent) {
        createWeekMorningGloryColors(colorScheme, periodAccent)
    }

    val slotCount = weekTrend.size
    val weekStartKey = weekTrend.firstOrNull()?.labelKey ?: 0L

    val defaultSelectedIndex = remember(weekStartKey, slotCount, anchorEpochDay) {
        resolveDefaultSlotIndex(
            items = weekTrend,
            isPreferred = { it.labelKey == anchorEpochDay && it.durationMs > 0L },
            isActive = { it.durationMs > 0L },
            isCurrent = { it.isCurrent },
        )
    }
    val selectedIndexState = remember(weekStartKey, slotCount, anchorEpochDay) {
        mutableIntStateOf(defaultSelectedIndex)
    }

    val maxDurationMs = remember(weekTrend) {
        weekTrend.maxOfOrNull { it.durationMs }?.coerceAtLeast(0L) ?: 0L
    }
    val scale = remember(maxDurationMs) { calculateDurationAxisScale(maxDurationMs) }
    val tickLabels = scale.ticksMs.map { formatDurationScaleTick(it) }

    val locale = currentJavaLocale
    val (dayNarrowNames, dayShortNames) = remember(weekTrend, locale) {
        val narrow = ArrayList<String>(weekTrend.size)
        val short = ArrayList<String>(weekTrend.size)
        for (point in weekTrend) {
            val dow = LocalDate.ofEpochDay(point.labelKey).dayOfWeek
            narrow.add(dow.getDisplayName(JavaTextStyle.NARROW, locale))
            short.add(dow.getDisplayName(JavaTextStyle.SHORT, locale))
        }
        narrow to short
    }

    val tickTextStyle = remember(colorScheme) {
        TextStyle(
            fontFamily = RoundedUiFont,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        )
    }
    val tickLayouts = remember(tickLabels, tickTextStyle, textMeasurer) {
        tickLabels.map { textMeasurer.measure(it, tickTextStyle) }
    }
    val axisWidthPx = remember(tickLayouts, density) {
        val maxW = tickLayouts.maxOfOrNull { it.size.width } ?: 0
        with(density) {
            if (maxW > 0) maxW + StatsTrendingWeekDefaults.AxisLabelGap.toPx()
            else StatsTrendingWeekDefaults.AxisFallbackWidth.toPx()
        }
    }

    val dayLabelBaseStyle = MaterialTheme.typography.labelSmall
    val dayNormalStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontWeight = FontWeight.Medium)
    }
    val dayBoldStyle = remember(dayLabelBaseStyle) {
        dayLabelBaseStyle.copy(fontWeight = FontWeight.Bold)
    }
    val dayNormalLayouts = remember(dayNarrowNames, dayNormalStyle, textMeasurer) {
        dayNarrowNames.map { textMeasurer.measure(it, dayNormalStyle) }
    }
    val dayBoldLayouts = remember(dayNarrowNames, dayBoldStyle, textMeasurer) {
        dayNarrowNames.map { textMeasurer.measure(it, dayBoldStyle) }
    }

    val vineProgress = remember(weekStartKey, slotCount) { Animatable(0f) }
    val nodeGrowAnimatables = remember(weekStartKey, slotCount) {
        List(slotCount) { Animatable(0f) }
    }
    LaunchedEffect(weekStartKey, slotCount) {
        launch {
            vineProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = VINE_REVEAL_DURATION_MS,
                    easing = MotionTokens.M3DecelerateEasing,
                ),
            )
        }
        nodeGrowAnimatables.forEachIndexed { index, anim ->
            launch {
                delay(NODE_BLOOM_STAGGER * index)
                anim.animateTo(1f, MotionTokens.bouncyInteractive())
            }
        }
    }

    val targetRatios = remember(weekTrend, scale.ceilingMs) {
        weekTrend.map { normalizeDurationSqrtRatio(it.durationMs, scale.ceilingMs) }
    }
    val ratioAnimatables = remember(weekStartKey, slotCount) {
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
        key1 = weekStartKey,
        key2 = Unit,
        slotCount = slotCount,
        selectedIndexState = selectedIndexState,
    )

    val sectionDesc = stringResource(R.string.stats_period_week)

    BindStatsHud(hudState = hudState) {
        if (slotCount <= 0) {
            null
        } else {
            val idx = selectedIndexState.intValue
            val point = weekTrend.getOrNull(idx)
            val dayName = dayShortNames.getOrElse(idx) { "" }
            if (point != null && point.durationMs > 0L) {
                HudPillContent(
                    text = stringResource(
                        R.string.stats_week_bookshelf_slot,
                        dayName,
                        formatReadingDuration(point.durationMs),
                    ),
                    orderKey = anchorEpochDay,
                    isActive = true,
                    drillDownEpochDay = point.labelKey,
                )
            } else {
                HudPillContent(
                    text = stringResource(R.string.stats_week_bookshelf_slot_empty, dayName),
                    orderKey = anchorEpochDay,
                    isActive = false,
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        fun resolveSlot(localX: Float, totalWidthPx: Float): Int {
            if (slotCount <= 1) return 0
            val padPx = with(density) { StatsTrendingWeekDefaults.HorizontalPad.toPx() }
            val plotAreaW = (totalWidthPx - axisWidthPx).coerceAtLeast(1f)
            val spanW = (plotAreaW - padPx * 2f).coerceAtLeast(1f)
            val stepX = spanW / (slotCount - 1).toFloat()
            return (((localX - padPx + stepX * 0.5f) / stepX)).toInt().coerceIn(0, slotCount - 1)
        }

        fun selectSlotAt(x: Float, w: Float) {
            val slot = resolveSlot(x, w)
            if (slot != selectedIndexState.intValue) {
                haptics.subtleTick()
                selectedIndexState.intValue = slot
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(StatsTrendingWeekDefaults.TotalCanvasHeight)
                .semantics { contentDescription = sectionDesc }
                .horizontalScrubGesture(
                    key1 = weekStartKey,
                    key2 = slotCount to axisWidthPx,
                    enabled = slotCount > 0,
                    onTap = ::selectSlotAt,
                    onScrubStart = ::selectSlotAt,
                    onScrubMove = ::selectSlotAt,
                    onScrubEnd = { _, _ -> },
                )
                .drawWithCache {
                    val plotBottomPx = StatsTrendingWeekDefaults.PlotBottomY.toPx()
                    val maxPlotPx = StatsTrendingWeekDefaults.MaxPlotHeight.toPx()
                    val padPx = StatsTrendingWeekDefaults.HorizontalPad.toPx()
                    val axisGapPx = StatsTrendingWeekDefaults.AxisLabelGap.toPx()
                    val liftPx = StatsTrendingWeekDefaults.SelectedLiftY.toPx()
                    val groundTopPx = plotBottomPx + StatsTrendingWeekDefaults.GroundTopGap.toPx()
                    val groundHeightPx = StatsTrendingWeekDefaults.GroundBarHeight.toPx()
                    val labelTopPx = groundTopPx + groundHeightPx + StatsTrendingWeekDefaults.DayLabelTopGap.toPx()
                    val plotAreaWidth = (size.width - axisWidthPx).coerceAtLeast(1f)

                    val fieldCache = buildWeekMorningGloryFieldCache(
                        density = this.density,
                        plotAreaWidth = plotAreaWidth,
                        plotBottomPx = plotBottomPx,
                        maxPlotPx = maxPlotPx,
                        padPx = padPx,
                        weekTrend = weekTrend,
                        maxDurationMs = maxDurationMs,
                        targetRatios = targetRatios,
                        palette = palette,
                    )

                    val guideDash = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 3.dp.toPx()))
                    val tickDash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))

                    onDrawBehind {
                        // 1. 刻度虚线与右轴标签
                        scale.ticksMs.forEachIndexed { idx, tickMs ->
                            val tickRatio = normalizeDurationSqrtRatio(tickMs, scale.ceilingMs)
                            val tickY = plotBottomPx - maxPlotPx * tickRatio
                            drawLine(
                                color = palette.tickLine,
                                start = Offset(0f, tickY),
                                end = Offset(plotAreaWidth, tickY),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = tickDash,
                            )
                            tickLayouts.getOrNull(idx)?.let { layout ->
                                val maxLabelY = (plotBottomPx - layout.size.height).coerceAtLeast(0f)
                                val labelY = (tickY - layout.size.height * 0.5f).coerceIn(0f, maxLabelY)
                                drawText(
                                    textLayoutResult = layout,
                                    topLeft = Offset(plotAreaWidth + axisGapPx, labelY),
                                )
                            }
                        }

                        // 2. 苔藓地面基线
                        val groundCorner = CornerRadius(groundHeightPx * 0.5f)
                        drawRoundRect(
                            color = palette.groundBg,
                            topLeft = Offset(0f, groundTopPx),
                            size = Size(plotAreaWidth, groundHeightPx),
                            cornerRadius = groundCorner,
                        )
                        drawLine(
                            color = palette.groundHighlight,
                            start = Offset(0f, groundTopPx + 0.5.dp.toPx()),
                            end = Offset(plotAreaWidth, groundTopPx + 0.5.dp.toPx()),
                            strokeWidth = 1.dp.toPx(),
                        )

                        if (slotCount <= 0) return@onDrawBehind

                        // 依据实时插值高度同步节点坐标；常规浏览静止时直接使用缓存藤蔓路径实现零分配绘制
                        val nodeCenters = fieldCache.resolveFrameCenters(
                            ratioAnimatables = ratioAnimatables,
                            selectionAnimatables = selectionAnimatables,
                            liftPx = liftPx,
                        )

                        // 3. 牵牛花纠缠主藤与藤间卷须（自左向右蔓延）
                        drawCachedMorningGloryVine(
                            cache = fieldCache,
                            nodeCenters = nodeCenters,
                            revealFraction = vineProgress.value.coerceIn(0f, 1f),
                            selectionAnimatables = selectionAnimatables,
                            palette = palette,
                        )

                        // 4. 周一至周日导引线、朝颜叶/蕾/喇叭花群落与星期标签
                        val selectedSlot = selectedIndexState.intValue
                        for (index in 0 until slotCount) {
                            val point = weekTrend[index]
                            val isRead = point.durationMs > 0L
                            val center = nodeCenters[index]
                            val grow = nodeGrowAnimatables[index].value.coerceAtLeast(0f)
                            val selW = selectionAnimatables[index].value

                            if (isRead && grow > 0.02f) {
                                val guideColor = lerpColor(
                                    palette.guideIdle,
                                    palette.botanical.periodAccent.onContainer.copy(alpha = 0.62f),
                                    selW.coerceIn(0f, 1f),
                                )
                                drawLine(
                                    color = guideColor,
                                    start = center,
                                    end = Offset(center.x, plotBottomPx),
                                    strokeWidth = (1f + 0.45f * selW).dp.toPx(),
                                    pathEffect = guideDash,
                                )

                                if (selW > 0.02f) {
                                    translate(left = center.x, top = center.y) {
                                        drawCircle(
                                            brush = fieldCache.nodeGlowBrush,
                                            radius = fieldCache.nodeGlowRadius,
                                            center = Offset.Zero,
                                            alpha = selW * grow.coerceIn(0f, 1f),
                                        )
                                    }
                                }

                                val node = fieldCache.nodes[index]
                                drawCachedMorningGloryNode(
                                    center = center,
                                    node = node,
                                    grow = grow,
                                    selectionWeight = selW,
                                    cache = fieldCache,
                                    palette = palette,
                                )
                            } else {
                                drawCachedEmptyMorningGloryNode(
                                    center = center,
                                    node = fieldCache.nodes[index],
                                    grow = grow,
                                    selectionWeight = selW,
                                    cache = fieldCache,
                                    palette = palette,
                                )
                            }

                            val isSlotSelected = index == selectedSlot
                            val dayLayout = if (isSlotSelected) {
                                dayBoldLayouts.getOrNull(index)
                            } else {
                                dayNormalLayouts.getOrNull(index)
                            }
                            if (dayLayout != null) {
                                val baseColor = if (isRead) colorScheme.onSurface else palette.inactiveDayLabel
                                val textColor = lerpColor(
                                    baseColor,
                                    palette.botanical.periodAccent.onContainer,
                                    selW.coerceIn(0f, 1f),
                                )
                                drawText(
                                    textLayoutResult = dayLayout,
                                    color = textColor,
                                    topLeft = Offset(center.x - dayLayout.size.width * 0.5f, labelTopPx),
                                )
                            }
                        }
                    }
                },
        )
    }
}

// endregion

// region 2. 朝颜配色与缓存模型构建

private enum class MorningGloryStage {
    Unread,
    TwistedBud,
    HalfBell,
    FullTrumpet,
}

@Immutable
private data class WeekMorningGloryColors(
    val botanical: BotanicalPalette,
    val tickLine: Color,
    val groundBg: Color,
    val groundHighlight: Color,
    val guideIdle: Color,
    val inactiveDayLabel: Color,
    val leafFrontUnselected: Color,
    val leafShadowUnselected: Color,
    val leafShadowSelected: Color,
    val calyxUnselected: Color,
    val calyxSelected: Color,
    val tubeBackUnselected: Color,
    val tubeBackSelected: Color,
    val corollaMidUnselected: Color,
    val corollaMidSelected: Color,
    val corollaFrontUnselected: Color,
    val corollaFrontSelected: Color,
    val throatCenterUnselected: Color,
    val throatCenterSelected: Color,
    val creaseUnselected: Color,
)

private fun createWeekMorningGloryColors(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): WeekMorningGloryColors {
    val bg = colorScheme.surfaceContainer
    val accent = periodAccent.onContainer
    val accentSoft = periodAccent.container
    val botanical = createBotanicalPalette(colorScheme, periodAccent)
    return WeekMorningGloryColors(
        botanical = botanical,
        tickLine = colorScheme.outlineVariant.copy(alpha = 0.45f),
        groundBg = colorScheme.surfaceContainerHighest,
        groundHighlight = botanical.vineSecondary.copy(alpha = 0.42f),
        guideIdle = colorScheme.outlineVariant.copy(alpha = 0.30f),
        inactiveDayLabel = colorScheme.onSurfaceVariant.copy(alpha = 0.44f),
        leafFrontUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.56f),
        leafShadowUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.34f),
        leafShadowSelected = lerpColor(bg, accent, 0.58f),
        calyxUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.48f),
        calyxSelected = lerpColor(bg, accent, 0.72f),
        tubeBackUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.30f),
        tubeBackSelected = lerpColor(bg, accent, 0.54f),
        corollaMidUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.46f),
        corollaMidSelected = lerpColor(bg, accent, 0.84f),
        corollaFrontUnselected = lerpColor(bg, colorScheme.onSurface, 0.62f),
        corollaFrontSelected = accent,
        throatCenterUnselected = lerpColor(bg, colorScheme.onSurface, 0.22f),
        throatCenterSelected = lerpColor(accentSoft, bg, 0.24f),
        creaseUnselected = colorScheme.onSurface.copy(alpha = 0.16f),
    )
}

private class MorningGloryStrokes(
    val vineHighlight: Stroke,
    val leafVein: Stroke,
    val petalOutline: Stroke,
    val starCrease: Stroke,
    val budSpiral: Stroke,
    val filament: Stroke,
)

private class CachedMorningGloryLeaf(
    val leafPath: Path,
    val veinPath: Path,
    val petiolePath: Path,
    val origin: Offset,
    val leanSign: Float,
)

private class CachedMorningGloryTendril(
    val path: Path,
    val origin: Offset,
    val curlSign: Float,
    val uAlongVine: Float,
    var anchorPos: Offset = Offset.Zero,
)

private class CachedVineSpanLeaf(
    val leafPath: Path,
    val veinPath: Path,
    val uAlongVine: Float,
    val leanSign: Float,
    val isBackTone: Boolean,
    var anchorPos: Offset = Offset.Zero,
    var tangentDeg: Float = 0f,
)

private class CachedTrumpetBlossom(
    val pivot: Offset,
    val tiltSign: Float,
    val pedicelPath: Path,
    val calyxPath: Path,
    val tubeBackPath: Path,
    val midRimPath: Path,
    val frontCorollaPath: Path,
    val starThroatPath: Path,
    val starCreasePath: Path,
    val stamenDots: List<BotanicalDot>,
    val filamentPath: Path,
    val isFullBloom: Boolean,
)

private class CachedSpiralBud(
    val pivot: Offset,
    val tiltSign: Float,
    val pedicelPath: Path,
    val calyxPath: Path,
    val budBodyPath: Path,
    val spiralCreasePath: Path,
)

private class CachedMorningGloryNode(
    val stage: MorningGloryStage,
    val isPeak: Boolean,
    val swaySign: Float,
    val stipulePath: Path,
    val backLeaves: List<CachedMorningGloryLeaf>,
    val frontLeaves: List<CachedMorningGloryLeaf>,
    val tendril: CachedMorningGloryTendril?,
    val mainTrumpet: CachedTrumpetBlossom?,
    val spiralBud: CachedSpiralBud?,
    val pollen: List<BotanicalPollenMote>,
    val dewdrop: DewdropGeometry?,
    val nodeStubLeafPath: Path,
    val nodeStubBudPath: Path,
)

private class WeekMorningGloryFieldCache(
    val density: Float,
    val plotAreaWidth: Float,
    val plotBottomPx: Float,
    val maxPlotPx: Float,
    val padPx: Float,
    val stepX: Float,
    val slotCount: Int,
    val strokes: MorningGloryStrokes,
    val nodes: List<CachedMorningGloryNode>,
    val vineTendrils: List<CachedMorningGloryTendril>,
    val vineSpanLeaves: List<CachedVineSpanLeaf>,
    val nodeGlowRadius: Float,
    val nodeGlowBrush: Brush,
    val blossomGlowRadius: Float,
    val blossomGlowBrush: Brush,
    val dewGlowRadius: Float,
    val dewGlowBrush: Brush,
    val areaGradientBrush: Brush,
    // 稳态复用的藤蔓几何缓冲：仅在节点坐标发生移动时重算
    val scratchCenters: MutableList<Offset>,
    val lastVineCenters: MutableList<Offset>,
    val cachedSpanPts: MutableList<Offset>,
    val cachedSpanTans: MutableList<Offset>,
    val cachedSpanRadii: MutableList<Float>,
    val vineDeepPath: Path,
    val vinePrimaryPath: Path,
    val vineTwinePath: Path,
    val vineRunnerPath: Path,
    val vineHighlightPath: Path,
    val vineAreaPath: Path,
    val vineSegmentHighlightPath: Path,
    var hasVineBuilt: Boolean = false,
) {
    fun resolveFrameCenters(
        ratioAnimatables: List<Animatable<Float, *>>,
        selectionAnimatables: List<Animatable<Float, *>>,
        liftPx: Float,
    ): List<Offset> {
        for (i in 0 until slotCount) {
            val cx = if (slotCount == 1) plotAreaWidth * 0.5f else padPx + i * stepX
            val ratio = ratioAnimatables[i].value.coerceIn(0f, 1f)
            val selW = selectionAnimatables[i].value
            val nodeY = plotBottomPx - maxPlotPx * ratio - liftPx * selW
            scratchCenters[i] = Offset(cx, nodeY)
        }
        return scratchCenters
    }
}

private fun buildWeekMorningGloryFieldCache(
    density: Float,
    plotAreaWidth: Float,
    plotBottomPx: Float,
    maxPlotPx: Float,
    padPx: Float,
    weekTrend: List<TrendBarPoint>,
    maxDurationMs: Long,
    targetRatios: List<Float>,
    palette: WeekMorningGloryColors,
): WeekMorningGloryFieldCache {
    val slotCount = weekTrend.size
    val innerSpan = (plotAreaWidth - padPx * 2f).coerceAtLeast(1f)
    val stepX = if (slotCount > 1) innerSpan / (slotCount - 1).toFloat() else 0f

    val accent = palette.botanical.periodAccent.onContainer
    val strokes = MorningGloryStrokes(
        vineHighlight = Stroke(width = 0.8f * density, cap = StrokeCap.Round, join = StrokeJoin.Round),
        leafVein = Stroke(width = 0.65f * density, cap = StrokeCap.Round),
        petalOutline = Stroke(width = 0.50f * density, join = StrokeJoin.Round),
        starCrease = Stroke(width = 0.58f * density, cap = StrokeCap.Round),
        budSpiral = Stroke(width = 0.52f * density, cap = StrokeCap.Round),
        filament = Stroke(width = 0.45f * density, cap = StrokeCap.Round),
    )

    val nodes = weekTrend.mapIndexed { index, point ->
        val relativeRatio = if (maxDurationMs > 0L) point.durationMs.toFloat() / maxDurationMs else 0f
        val stage = when {
            point.durationMs <= 0L -> MorningGloryStage.Unread
            relativeRatio >= PEAK_RELATIVE_THRESHOLD -> MorningGloryStage.FullTrumpet
            relativeRatio >= MID_RELATIVE_THRESHOLD -> MorningGloryStage.HalfBell
            else -> MorningGloryStage.TwistedBud
        }
        buildCachedMorningGloryNode(
            slotIndex = index,
            slotSeed = (point.labelKey and 0xFFFFL).toInt() + index * 37,
            stage = stage,
            relativeRatio = relativeRatio,
            density = density,
        )
    }

    val vineTendrils = buildVineSpanTendrils(
        slotCount = slotCount,
        plotBottomPx = plotBottomPx,
        maxPlotPx = maxPlotPx,
        targetRatios = targetRatios,
        weekTrend = weekTrend,
        density = density,
    )
    val vineSpanLeaves = buildVineSpanLeaves(
        slotCount = slotCount,
        plotBottomPx = plotBottomPx,
        maxPlotPx = maxPlotPx,
        targetRatios = targetRatios,
        weekTrend = weekTrend,
        density = density,
    )

    val nodeGlowRadius = 17f * density
    val blossomGlowRadius = 14f * density
    val dewGlowRadius = 6.5f * density

    return WeekMorningGloryFieldCache(
        density = density,
        plotAreaWidth = plotAreaWidth,
        plotBottomPx = plotBottomPx,
        maxPlotPx = maxPlotPx,
        padPx = padPx,
        stepX = stepX,
        slotCount = slotCount,
        strokes = strokes,
        nodes = nodes,
        vineTendrils = vineTendrils,
        vineSpanLeaves = vineSpanLeaves,
        nodeGlowRadius = nodeGlowRadius,
        nodeGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.24f),
            0.55f to accent.copy(alpha = 0.08f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = nodeGlowRadius,
        ),
        blossomGlowRadius = blossomGlowRadius,
        blossomGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.26f),
            0.50f to accent.copy(alpha = 0.09f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = blossomGlowRadius,
        ),
        dewGlowRadius = dewGlowRadius,
        dewGlowBrush = Brush.radialGradient(
            0.0f to accent.copy(alpha = 0.45f),
            1.0f to Color.Transparent,
            center = Offset.Zero,
            radius = dewGlowRadius,
        ),
        areaGradientBrush = Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = 0.14f),
                Color.Transparent,
            ),
            startY = plotBottomPx - maxPlotPx,
            endY = plotBottomPx,
        ),
        scratchCenters = MutableList(slotCount) { Offset.Zero },
        lastVineCenters = MutableList(slotCount) { Offset.Zero },
        cachedSpanPts = ArrayList((slotCount - 1).coerceAtLeast(1) * 12 + 16),
        cachedSpanTans = ArrayList((slotCount - 1).coerceAtLeast(1) * 12 + 16),
        cachedSpanRadii = ArrayList((slotCount - 1).coerceAtLeast(1) * 12 + 16),
        vineDeepPath = Path(),
        vinePrimaryPath = Path(),
        vineTwinePath = Path(),
        vineRunnerPath = Path(),
        vineHighlightPath = Path(),
        vineAreaPath = Path(),
        vineSegmentHighlightPath = Path(),
    )
}

private fun buildVineSpanTendrils(
    slotCount: Int,
    plotBottomPx: Float,
    maxPlotPx: Float,
    targetRatios: List<Float>,
    weekTrend: List<TrendBarPoint>,
    density: Float,
): List<CachedMorningGloryTendril> {
    if (slotCount < 2) return emptyList()
    val tendrils = ArrayList<CachedMorningGloryTendril>(slotCount + 2)
    for (i in 0 until slotCount - 1) {
        val seed = (weekTrend[i].labelKey and 0xFFFFL).toInt() + i * 29
        val ratioMid = (targetRatios[i] + targetRatios[i + 1]) * 0.5f
        val yMid = plotBottomPx - maxPlotPx * ratioMid

        val t = 0.46f + (botanicalHash01(seed, 11) - 0.5f) * 0.14f
        val upward = (yMid > plotBottomPx - maxPlotPx * 0.68f) || (botanicalHash01(seed, 17) > 0.38f)
        val dirY = if (upward) -(0.78f + botanicalHash01(seed, 23) * 0.22f) else (0.64f + botanicalHash01(seed, 23) * 0.24f)
        val dirX = (if (i % 2 == 0) 1f else -1f) * (0.46f + botanicalHash01(seed, 27) * 0.26f)
        val curlSign = if (dirX >= 0f) 1f else -1f
        val reach = (10.5f + botanicalHash01(seed, 31) * 6.5f) * density
        val turns = 1.45f + botanicalHash01(seed, 37) * 0.65f
        val path = Path()
        appendTendril(path, Offset.Zero, Offset(dirX, dirY), reach, turns, curlSign, 0.66f * density, density)
        tendrils.add(
            CachedMorningGloryTendril(
                path = path,
                origin = Offset.Zero,
                curlSign = curlSign,
                uAlongVine = (i + t) / (slotCount - 1).toFloat(),
            ),
        )
    }

    // 末端（周日右延）卷须尾梢
    val endSeed = (weekTrend.last().labelKey and 0xFFFFL).toInt() + 91
    val endUpward = targetRatios.last() < 0.72f
    val endDir = Offset(0.84f, if (endUpward) -0.54f else 0.42f).norm()
    tendrils.add(
        CachedMorningGloryTendril(
            path = Path().also {
                appendTendril(
                    targetPath = it,
                    origin = Offset.Zero,
                    dir = endDir,
                    reach = (11f + botanicalHash01(endSeed, 3) * 4f) * density,
                    turns = 1.65f,
                    curlSign = if (endUpward) -1f else 1f,
                    startRadius = 0.54f * density,
                    density = density,
                )
            },
            origin = Offset.Zero,
            curlSign = if (endUpward) -1f else 1f,
            uAlongVine = 1.02f,
        ),
    )
    return tendrils
}

private fun buildVineSpanLeaves(
    slotCount: Int,
    plotBottomPx: Float,
    maxPlotPx: Float,
    targetRatios: List<Float>,
    weekTrend: List<TrendBarPoint>,
    density: Float,
): List<CachedVineSpanLeaf> {
    if (slotCount < 2) return emptyList()
    val backList = ArrayList<CachedVineSpanLeaf>(slotCount * 3)
    val frontList = ArrayList<CachedVineSpanLeaf>(slotCount * 3)

    fun appendSpanLeaf(
        uAlong: Float,
        yLocal: Float,
        seed: Int,
        salt: Int,
        sideHint: Float,
        sizeScale: Float,
        isBackTone: Boolean,
        trilobed: Boolean,
    ) {
        val isNearTop = yLocal < plotBottomPx - maxPlotPx * 0.72f
        val isNearBottom = yLocal > plotBottomPx - 14f * density
        val side = when {
            isNearTop -> 1f
            isNearBottom -> -1f
            else -> sideHint
        }
        val angleRad = side * (0.52f + botanicalHash01(seed, 11 + salt) * 0.42f)
        val dir = Offset(cos(angleRad), sin(angleRad)).norm()
        val len = (6.8f + botanicalHash01(seed, 19 + salt) * 2.8f) * sizeScale * density
        val halfW = (3.7f + botanicalHash01(seed, 29 + salt) * 1.4f) * sizeScale * density
        val stemOffset = dir * (1.7f * sizeScale * density)

        val leafPath = Path()
        val veinPath = Path()
        buildTaperedCubicStem(
            targetPath = leafPath,
            p0 = Offset.Zero,
            p1 = stemOffset * 0.48f,
            p2 = stemOffset * 0.84f,
            p3 = stemOffset,
            baseRadius = 0.50f * density,
            tipRadius = 0.28f * density,
            steps = 4,
        )
        if (trilobed) {
            appendTrilobedMorningGloryLeaf(
                leafPath = leafPath,
                veinPath = veinPath,
                origin = stemOffset,
                dir = dir,
                length = len,
                halfWidth = halfW,
            )
        } else {
            appendCordateLeaf(
                leafPath = leafPath,
                veinPath = veinPath,
                origin = stemOffset,
                dir = dir,
                length = len,
                halfWidth = halfW,
            )
        }
        val target = if (isBackTone) backList else frontList
        target.add(
            CachedVineSpanLeaf(
                leafPath = leafPath,
                veinPath = veinPath,
                uAlongVine = uAlong,
                leanSign = side,
                isBackTone = isBackTone,
            ),
        )
    }

    val spanAnchors = floatArrayOf(0.20f, 0.42f, 0.64f, 0.82f)
    for (i in 0 until slotCount - 1) {
        val seed = (weekTrend[i].labelKey and 0xFFFFL).toInt() + i * 53
        spanAnchors.forEachIndexed { idx, baseT ->
            val yLocal = plotBottomPx - maxPlotPx * lerpFloat(targetRatios[i], targetRatios[i + 1], baseT)
            val uAlong = (i + baseT) / (slotCount - 1).toFloat()
            val primarySide = if ((i + idx) % 2 == 0) -1f else 1f
            val isLushCenter = idx == 1 || idx == 2
            appendSpanLeaf(
                uAlong = uAlong,
                yLocal = yLocal,
                seed = seed,
                salt = idx * 13,
                sideHint = primarySide,
                sizeScale = if (isLushCenter) 1.06f else 0.90f,
                isBackTone = idx % 2 == 1,
                trilobed = idx == 1 && botanicalHash01(seed, 43 + idx) > 0.48f,
            )
            // 在主跨段中部补生一枚反侧小型暗底护叶，营造簇生层次感
            if (isLushCenter && botanicalHash01(seed, 61 + idx) > 0.30f) {
                appendSpanLeaf(
                    uAlong = (uAlong + 0.015f).coerceAtMost(0.98f),
                    yLocal = yLocal,
                    seed = seed,
                    salt = idx * 17 + 7,
                    sideHint = -primarySide,
                    sizeScale = 0.78f,
                    isBackTone = true,
                    trilobed = false,
                )
            }
        }
    }

    // 首尾藤梢小护叶点缀
    appendSpanLeaf(
        uAlong = 0.05f,
        yLocal = plotBottomPx - maxPlotPx * targetRatios.first(),
        seed = (weekTrend.first().labelKey and 0xFFFFL).toInt() + 7,
        salt = 3,
        sideHint = 1f,
        sizeScale = 0.76f,
        isBackTone = true,
        trilobed = false,
    )
    appendSpanLeaf(
        uAlong = 0.95f,
        yLocal = plotBottomPx - maxPlotPx * targetRatios.last(),
        seed = (weekTrend.last().labelKey and 0xFFFFL).toInt() + 19,
        salt = 5,
        sideHint = -1f,
        sizeScale = 0.74f,
        isBackTone = false,
        trilobed = false,
    )

    return backList + frontList
}

private fun buildCachedMorningGloryNode(
    slotIndex: Int,
    slotSeed: Int,
    stage: MorningGloryStage,
    relativeRatio: Float,
    density: Float,
): CachedMorningGloryNode {
    val tiltSign = if (slotIndex % 2 == 0) 1f else -1f
    val swaySign = if (botanicalHash01(slotSeed, 5) > 0.5f) 1f else -1f
    val stipulePath = Path().apply {
        appendBotanicalBud(this, Offset.Zero, Offset(-0.68f, -0.74f).norm(), 3.8f * density, 1.25f * density)
        appendBotanicalBud(this, Offset.Zero, Offset(0.68f, -0.74f).norm(), 3.6f * density, 1.18f * density)
    }

    val nodeStubLeafPath = Path().apply {
        appendCordateLeaf(
            leafPath = this,
            veinPath = null,
            origin = Offset(-0.6f * density * tiltSign, -1.2f * density),
            dir = Offset(-0.68f * tiltSign, -0.74f).norm(),
            length = 6.8f * density,
            halfWidth = 3.5f * density,
        )
        appendCordateLeaf(
            leafPath = this,
            veinPath = null,
            origin = Offset(0.8f * density * tiltSign, -0.8f * density),
            dir = Offset(0.76f * tiltSign, -0.64f).norm(),
            length = 5.4f * density,
            halfWidth = 2.9f * density,
        )
    }
    val nodeStubBudPath = Path().apply {
        appendTwistedMorningGloryBudBody(
            target = this,
            creaseTarget = null,
            origin = Offset(0f, -1.5f * density),
            dir = Offset(0.18f * tiltSign, -0.98f).norm(),
            length = 6.6f * density,
            halfWidth = 2.4f * density,
            twistSign = tiltSign,
        )
    }

    if (stage == MorningGloryStage.Unread) {
        return CachedMorningGloryNode(
            stage = stage,
            isPeak = false,
            swaySign = swaySign,
            stipulePath = stipulePath,
            backLeaves = emptyList(),
            frontLeaves = emptyList(),
            tendril = null,
            mainTrumpet = null,
            spiralBud = null,
            pollen = emptyList(),
            dewdrop = null,
            nodeStubLeafPath = nodeStubLeafPath,
            nodeStubBudPath = nodeStubBudPath,
        )
    }

    val backLeaves = ArrayList<CachedMorningGloryLeaf>(3)
    val frontLeaves = ArrayList<CachedMorningGloryLeaf>(3)

    fun makeLeaf(
        origin: Offset,
        petioleCtrl: Offset,
        baseOffset: Offset,
        dir: Offset,
        lengthDp: Float,
        halfWidthDp: Float,
        trilobed: Boolean,
    ): CachedMorningGloryLeaf {
        val petiolePath = Path().apply {
            buildTaperedCubicStem(
                targetPath = this,
                p0 = origin,
                p1 = petioleCtrl,
                p2 = lerpOffset(petioleCtrl, baseOffset, 0.65f),
                p3 = baseOffset,
                baseRadius = 0.62f * density,
                tipRadius = 0.34f * density,
                steps = 8,
            )
        }
        val leafPath = Path()
        val veinPath = Path()
        if (trilobed) {
            appendTrilobedMorningGloryLeaf(
                leafPath = leafPath,
                veinPath = veinPath,
                origin = baseOffset,
                dir = dir,
                length = lengthDp * density,
                halfWidth = halfWidthDp * density,
            )
        } else {
            appendCordateLeaf(
                leafPath = leafPath,
                veinPath = veinPath,
                origin = baseOffset,
                dir = dir,
                length = lengthDp * density,
                halfWidth = halfWidthDp * density,
            )
        }
        return CachedMorningGloryLeaf(
            leafPath = leafPath,
            veinPath = veinPath,
            petiolePath = petiolePath,
            origin = origin,
            leanSign = if (dir.x >= 0f) 1f else -1f,
        )
    }

    var tendril: CachedMorningGloryTendril? = null
    var mainTrumpet: CachedTrumpetBlossom? = null
    var spiralBud: CachedSpiralBud? = null
    val pollen = ArrayList<BotanicalPollenMote>()
    var dewdrop: DewdropGeometry? = null

    when (stage) {
        MorningGloryStage.TwistedBud -> {
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-1.5f * density * tiltSign, 0.8f * density),
                baseOffset = Offset(-3.2f * density * tiltSign, 1.0f * density),
                dir = Offset(-0.88f * tiltSign, -0.44f).norm(),
                lengthDp = 9.0f,
                halfWidthDp = 4.9f,
                trilobed = false,
            )
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(1.4f * density * tiltSign, 1.4f * density),
                baseOffset = Offset(2.8f * density * tiltSign, 2.0f * density),
                dir = Offset(0.92f * tiltSign, 0.28f).norm(),
                lengthDp = 7.8f,
                halfWidthDp = 4.3f,
                trilobed = false,
            )

            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(1.6f * density * tiltSign, 0.3f * density),
                baseOffset = Offset(3.5f * density * tiltSign, 0.4f * density),
                dir = Offset(0.84f * tiltSign, -0.50f).norm(),
                lengthDp = 9.8f,
                halfWidthDp = 5.4f,
                trilobed = false,
            )
            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-1.2f * density * tiltSign, -0.5f * density),
                baseOffset = Offset(-2.6f * density * tiltSign, -0.8f * density),
                dir = Offset(-0.74f * tiltSign, -0.66f).norm(),
                lengthDp = 7.6f,
                halfWidthDp = 4.2f,
                trilobed = false,
            )

            spiralBud = buildSpiralBudGeometry(
                origin = Offset.Zero,
                tiltSign = tiltSign,
                pedicelLen = 7.4f * density,
                budLen = 9.2f * density,
                budHalfW = 3.1f * density,
                density = density,
            )
        }

        MorningGloryStage.HalfBell -> {
            // 双层护叶 + 三裂/心形丰盈主叶簇
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-2.0f * density * tiltSign, 1.0f * density),
                baseOffset = Offset(-3.8f * density * tiltSign, 1.2f * density),
                dir = Offset(-0.92f * tiltSign, -0.34f).norm(),
                lengthDp = 10.2f,
                halfWidthDp = 5.5f,
                trilobed = false,
            )
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(1.5f * density * tiltSign, 1.8f * density),
                baseOffset = Offset(3.2f * density * tiltSign, 2.4f * density),
                dir = Offset(0.88f * tiltSign, 0.36f).norm(),
                lengthDp = 8.8f,
                halfWidthDp = 4.8f,
                trilobed = false,
            )

            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(1.8f * density * tiltSign, 0.6f * density),
                baseOffset = Offset(3.8f * density * tiltSign, 0.8f * density),
                dir = Offset(0.86f * tiltSign, -0.46f).norm(),
                lengthDp = 12.0f,
                halfWidthDp = 6.5f,
                trilobed = relativeRatio >= 0.60f,
            )
            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-1.5f * density * tiltSign, -0.2f * density),
                baseOffset = Offset(-3.1f * density * tiltSign, -0.6f * density),
                dir = Offset(-0.78f * tiltSign, -0.60f).norm(),
                lengthDp = 9.4f,
                halfWidthDp = 5.1f,
                trilobed = false,
            )
            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-0.8f * density * tiltSign, 1.8f * density),
                baseOffset = Offset(-2.2f * density * tiltSign, 2.8f * density),
                dir = Offset(-0.62f * tiltSign, 0.76f).norm(),
                lengthDp = 8.2f,
                halfWidthDp = 4.4f,
                trilobed = false,
            )

            val bellPivot = Offset(-1.2f * density * tiltSign, -7.8f * density)
            mainTrumpet = buildTrumpetBlossomGeometry(
                origin = Offset.Zero,
                pivot = bellPivot,
                facing = Offset(-0.22f * tiltSign, -0.97f).norm(),
                tubeLen = 6.2f * density,
                mouthRadius = 7.6f * density,
                mouthAspectY = 0.56f,
                isFullBloom = false,
                density = density,
            )

            if (relativeRatio >= 0.62f) {
                spiralBud = buildSpiralBudGeometry(
                    origin = Offset(0.5f * density * tiltSign, -1.2f * density),
                    tiltSign = -tiltSign,
                    pedicelLen = 5.2f * density,
                    budLen = 7.0f * density,
                    budHalfW = 2.2f * density,
                    density = density,
                )
            }

            val tOrigin = Offset(-2.4f * density * tiltSign, -0.4f * density)
            tendril = CachedMorningGloryTendril(
                path = Path().also {
                    appendTendril(
                        targetPath = it,
                        origin = tOrigin,
                        dir = Offset(-0.76f * tiltSign, -0.64f).norm(),
                        reach = 9.2f * density,
                        turns = 1.45f,
                        curlSign = -tiltSign,
                        startRadius = 0.56f * density,
                        density = density,
                    )
                },
                origin = tOrigin,
                curlSign = -tiltSign,
                uAlongVine = 0f,
            )
        }

        MorningGloryStage.FullTrumpet -> {
            // 盛放朝颜：三背三前繁茂三裂主叶簇 + 伴生小蕾 + 完整三维漏斗花冠 + 花粉与晨露
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-2.4f * density * tiltSign, 1.4f * density),
                baseOffset = Offset(-4.8f * density * tiltSign, 1.8f * density),
                dir = Offset(-0.90f * tiltSign, -0.36f).norm(),
                lengthDp = 12.2f,
                halfWidthDp = 6.8f,
                trilobed = true,
            )
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(1.8f * density * tiltSign, 1.6f * density),
                baseOffset = Offset(3.6f * density * tiltSign, 2.4f * density),
                dir = Offset(0.84f * tiltSign, -0.52f).norm(),
                lengthDp = 10.2f,
                halfWidthDp = 5.5f,
                trilobed = false,
            )
            backLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-1.2f * density * tiltSign, 2.2f * density),
                baseOffset = Offset(-2.4f * density * tiltSign, 3.6f * density),
                dir = Offset(-0.60f * tiltSign, 0.78f).norm(),
                lengthDp = 9.6f,
                halfWidthDp = 5.2f,
                trilobed = false,
            )

            val heroLeafBase = Offset(4.4f * density * tiltSign, 0.8f * density)
            val heroLeafDir = Offset(0.84f * tiltSign, -0.44f).norm()
            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(2.2f * density * tiltSign, 0.8f * density),
                baseOffset = heroLeafBase,
                dir = heroLeafDir,
                lengthDp = 14.4f,
                halfWidthDp = 7.8f,
                trilobed = true,
            )
            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(-2.0f * density * tiltSign, -0.2f * density),
                baseOffset = Offset(-4.1f * density * tiltSign, -0.4f * density),
                dir = Offset(-0.92f * tiltSign, -0.30f).norm(),
                lengthDp = 11.4f,
                halfWidthDp = 6.1f,
                trilobed = false,
            )
            frontLeaves += makeLeaf(
                origin = Offset.Zero,
                petioleCtrl = Offset(1.6f * density * tiltSign, 1.8f * density),
                baseOffset = Offset(3.1f * density * tiltSign, 2.8f * density),
                dir = Offset(0.76f * tiltSign, 0.62f).norm(),
                lengthDp = 9.8f,
                halfWidthDp = 5.3f,
                trilobed = false,
            )

            val flowerPivot = Offset(0.8f * density * tiltSign, -8.2f * density)
            val flowerFacing = Offset(0.14f * tiltSign, -0.98f).norm()
            mainTrumpet = buildTrumpetBlossomGeometry(
                origin = Offset.Zero,
                pivot = flowerPivot,
                facing = flowerFacing,
                tubeLen = 7.2f * density,
                mouthRadius = 11.0f * density,
                mouthAspectY = 0.72f,
                isFullBloom = true,
                density = density,
            )

            spiralBud = buildSpiralBudGeometry(
                origin = Offset(-1.2f * density * tiltSign, -1.6f * density),
                tiltSign = -tiltSign,
                pedicelLen = 5.4f * density,
                budLen = 7.6f * density,
                budHalfW = 2.4f * density,
                density = density,
            )

            val tOrigin = Offset(-3.2f * density * tiltSign, -1.2f * density)
            tendril = CachedMorningGloryTendril(
                path = Path().also {
                    appendTendril(
                        targetPath = it,
                        origin = tOrigin,
                        dir = Offset(-0.72f * tiltSign, -0.68f).norm(),
                        reach = 11.5f * density,
                        turns = 1.65f,
                        curlSign = -tiltSign,
                        startRadius = 0.62f * density,
                        density = density,
                    )
                },
                origin = tOrigin,
                curlSign = -tiltSign,
                uAlongVine = 0f,
            )

            val mouthCenter = flowerPivot + flowerFacing * (7.2f * density)
            for (m in 0 until 4) {
                val angle = -BOTANICAL_HALF_PI + (botanicalHash01(slotSeed, 71 + m) - 0.5f) * 1.9f
                val dist = (4.5f + botanicalHash01(slotSeed, 83 + m) * 6.5f) * density
                val driftDist = (6.5f + botanicalHash01(slotSeed, 97 + m) * 6.5f) * density
                pollen += BotanicalPollenMote(
                    origin = mouthCenter + Offset(cos(angle) * dist, sin(angle) * dist * 0.75f),
                    drift = Offset(cos(angle) * driftDist * 0.45f, -driftDist),
                    radius = (0.85f + botanicalHash01(slotSeed, 109 + m) * 0.55f) * density,
                    delay = 0.46f + m * 0.08f,
                )
            }

            // 晨露悬垂于主三裂叶尖下方
            val leafTip = heroLeafBase + heroLeafDir * (13.6f * density)
            dewdrop = buildDewdropGeometry(
                origin = leafTip + Offset(-0.4f * density * tiltSign, 0.3f * density),
                dir = Offset(0.08f * tiltSign, 1f),
                radius = 1.65f * density,
                lengthRatio = 2.45f,
            )
        }

        MorningGloryStage.Unread -> Unit
    }

    return CachedMorningGloryNode(
        stage = stage,
        isPeak = stage == MorningGloryStage.FullTrumpet,
        swaySign = swaySign,
        stipulePath = stipulePath,
        backLeaves = backLeaves,
        frontLeaves = frontLeaves,
        tendril = tendril,
        mainTrumpet = mainTrumpet,
        spiralBud = spiralBud,
        pollen = pollen,
        dewdrop = dewdrop,
        nodeStubLeafPath = nodeStubLeafPath,
        nodeStubBudPath = nodeStubBudPath,
    )
}

// endregion

// region 3. Canvas 分层绘制

private fun DrawScope.drawCachedMorningGloryVine(
    cache: WeekMorningGloryFieldCache,
    nodeCenters: List<Offset>,
    revealFraction: Float,
    selectionAnimatables: List<Animatable<Float, *>>,
    palette: WeekMorningGloryColors,
) {
    val n = nodeCenters.size
    if (n < 2 || revealFraction <= 0.005f) return

    val vineDeep = cache.vineDeepPath
    val vinePrimary = cache.vinePrimaryPath
    val vineTwine = cache.vineTwinePath
    val vineRunner = cache.vineRunnerPath
    val vineHighlight = cache.vineHighlightPath
    val areaPath = cache.vineAreaPath
    val spanPts = cache.cachedSpanPts
    val spanTans = cache.cachedSpanTans
    val spanRadii = cache.cachedSpanRadii

    var vineDirty = !cache.hasVineBuilt
    if (!vineDirty) {
        for (i in 0 until n) {
            if (cache.lastVineCenters[i] != nodeCenters[i]) {
                vineDirty = true
                break
            }
        }
    }

    val stepsPerSpan = 12
    val extSteps = 5
    val leadDx = 11f * cache.density
    val trailDx = 13f * cache.density

    if (vineDirty) {
        for (i in 0 until n) {
            cache.lastVineCenters[i] = nodeCenters[i]
        }
        cache.hasVineBuilt = true

        vineDeep.reset()
        vinePrimary.reset()
        vineTwine.reset()
        vineRunner.reset()
        vineHighlight.reset()
        areaPath.reset()
        spanPts.clear()
        spanTans.clear()
        spanRadii.clear()

        // 计算 0..1 主跨度样本点（周一..周日），确保沿藤叶与节点锚定精准
        val spanSampleCount = (n - 1) * stepsPerSpan + 1
        for (span in 0 until n - 1) {
            val p0 = nodeCenters[span]
            val p3 = nodeCenters[span + 1]
            val midX = (p0.x + p3.x) * 0.5f
            val p1 = Offset(midX, p0.y)
            val p2 = Offset(midX, p3.y)
            val archSign = if (span % 2 == 0) -1f else 1f
            val archAmp = 1.65f * cache.density * archSign

            val startStep = if (span == 0) 0 else 1
            for (step in startStep..stepsPerSpan) {
                val localT = step.toFloat() / stepsPerSpan
                val globalT = (span + localT) / (n - 1).toFloat()
                val rawPos = evalCubic(p0, p1, p2, p3, localT)
                val tan = evalCubicTangent(p0, p1, p2, p3, localT)

                // 节点间增加轻柔微拱弧，但两端端点严格归零以保持数值精准
                val microArch = sin(localT * PI.toFloat()) * archAmp
                val pos = Offset(rawPos.x, (rawPos.y + microArch).coerceIn(4f * cache.density, cache.plotBottomPx))
                val nodeProximity = cos(localT * BOTANICAL_TWO_PI) * 0.16f + 0.16f
                val swell = sin(globalT * PI.toFloat() * 11f) * 0.16f + cos(globalT * PI.toFloat() * 17f) * 0.10f
                val baseR = lerpFloat(2.15f * cache.density, 1.32f * cache.density, globalT.pow(0.86f))

                spanPts.add(pos)
                spanTans.add(tan)
                spanRadii.add(maxOf(0.55f * cache.density, baseR * (1f + nodeProximity * 0.42f + swell)))
            }
        }

        // 前后延展主干样本（左端探入 + 周一..周日 + 右端收尾）
        val fullPts = ArrayList<Offset>(spanSampleCount + extSteps * 2)
        val fullRadii = ArrayList<Float>(spanSampleCount + extSteps * 2)
        val deepPts = ArrayList<Offset>(spanSampleCount + extSteps * 2)
        val deepRadii = ArrayList<Float>(spanSampleCount + extSteps * 2)
        val twinePts = ArrayList<Offset>(spanSampleCount + extSteps * 2)
        val twineRadii = ArrayList<Float>(spanSampleCount + extSteps * 2)
        val runnerPts = ArrayList<Offset>(spanSampleCount + extSteps * 2)
        val runnerRadii = ArrayList<Float>(spanSampleCount + extSteps * 2)

        val firstPt = spanPts.first()
        for (k in extSteps downTo 1) {
            val f = k.toFloat() / extSteps
            val p = firstPt - Offset(leadDx * f, -3.2f * cache.density * f * f)
            val taper = 1f - f * 0.62f
            fullPts.add(p)
            fullRadii.add(spanRadii.first() * taper)
            deepPts.add(p + Offset(0f, 1.6f * cache.density))
            deepRadii.add(1.35f * cache.density * taper)
            twinePts.add(p + Offset(0f, -1.2f * cache.density * f))
            twineRadii.add(0.68f * cache.density * taper)
            runnerPts.add(p + Offset(0f, 2.6f * cache.density * f))
            runnerRadii.add(0.45f * cache.density * taper)
        }

        for (i in spanPts.indices) {
            val globalT = i.toFloat() / (spanPts.size - 1).coerceAtLeast(1)
            val p = spanPts[i]
            val nrm = spanTans[i].perp()

            fullPts.add(p)
            fullRadii.add(spanRadii[i])

            // 1) 背影粗藤：错峰宽波起伏，衬出前后深浅层次
            val deepWave = sin(globalT * PI.toFloat() * 4.2f + 0.5f) * 1.9f * cache.density +
                cos(globalT * PI.toFloat() * 7.4f - 0.6f) * 0.9f * cache.density
            deepPts.add(p + nrm * deepWave)
            deepRadii.add(lerpFloat(1.95f * cache.density, 1.15f * cache.density, globalT.pow(0.9f)))

            // 2) 缠绕副藤：中频双螺旋绕行主藤
            val twineWave = sin(globalT * PI.toFloat() * 6.8f + 0.4f) * lerpFloat(2.5f * cache.density, 1.6f * cache.density, globalT)
            twinePts.add(p + nrm * twineWave)
            twineRadii.add(lerpFloat(0.88f * cache.density, 0.48f * cache.density, globalT))

            // 3) 游丝副梢：轻盈疏朗的长波飘蔓
            val runnerWave = cos(globalT * PI.toFloat() * 3.6f - 0.9f) * lerpFloat(2.8f * cache.density, 2.0f * cache.density, globalT)
            runnerPts.add(p + nrm * runnerWave)
            runnerRadii.add(lerpFloat(0.50f * cache.density, 0.28f * cache.density, globalT))
        }

        val lastPt = spanPts.last()
        val lastTan = spanTans.last()
        val tailArch = if (lastPt.y > cache.plotBottomPx - cache.maxPlotPx * 0.65f) -3.4f else 2.2f
        for (k in 1..extSteps) {
            val f = k.toFloat() / extSteps
            val p = lastPt + Offset(trailDx * f, tailArch * cache.density * f * f)
            val taper = (1f - f * 0.72f).coerceAtLeast(0.22f)
            fullPts.add(p)
            fullRadii.add(spanRadii.last() * taper)
            deepPts.add(p + Offset(0f, 1.2f * cache.density * (1f - f * 0.5f)))
            deepRadii.add(1.05f * cache.density * taper)
            twinePts.add(p + lastTan.perp() * (sin(f * PI.toFloat()) * 1.6f * cache.density))
            twineRadii.add(0.45f * cache.density * taper)
            runnerPts.add(p + Offset(1.5f * cache.density * f, -1.8f * cache.density * f))
            runnerRadii.add(0.24f * cache.density * taper)
        }

        traceTaperedRibbon(vineDeep, deepPts, deepRadii)
        traceTaperedRibbon(vinePrimary, fullPts, fullRadii)
        traceTaperedRibbon(vineTwine, twinePts, twineRadii)
        traceTaperedRibbon(vineRunner, runnerPts, runnerRadii)

        fullPts.forEachIndexed { idx, p ->
            val yOff = p.y - fullRadii[idx] * 0.44f
            if (idx == 0) vineHighlight.moveTo(p.x, yOff) else vineHighlight.lineTo(p.x, yOff)
        }

        areaPath.moveTo(spanPts.first().x, spanPts.first().y)
        for (i in 1 until spanPts.size) {
            areaPath.lineTo(spanPts[i].x, spanPts[i].y)
        }
        areaPath.lineTo(spanPts.last().x, cache.plotBottomPx)
        areaPath.lineTo(spanPts.first().x, cache.plotBottomPx)
        areaPath.close()

        // 同步更新沿藤嫩叶与藤间卷须在曲线上的精确附着点与切向角
        val maxIdx = (spanPts.size - 1).coerceAtLeast(1)
        for (tendril in cache.vineTendrils) {
            tendril.anchorPos = if (tendril.uAlongVine > 1f) {
                fullPts.last()
            } else {
                val uClamped = tendril.uAlongVine.coerceIn(0f, 1f)
                val fIdx = uClamped * maxIdx
                val i0 = fIdx.toInt().coerceIn(0, maxIdx)
                val i1 = (i0 + 1).coerceIn(0, maxIdx)
                lerpOffset(spanPts[i0], spanPts[i1], fIdx - i0)
            }
        }
        for (leaf in cache.vineSpanLeaves) {
            val uClamped = leaf.uAlongVine.coerceIn(0f, 1f)
            val fIdx = uClamped * maxIdx
            val i0 = fIdx.toInt().coerceIn(0, maxIdx)
            val i1 = (i0 + 1).coerceIn(0, maxIdx)
            val frac = fIdx - i0
            leaf.anchorPos = lerpOffset(spanPts[i0], spanPts[i1], frac)
            val tan = lerpOffset(spanTans[i0], spanTans[i1], frac).norm(Offset(1f, 0f))
            leaf.tangentDeg = (atan2(tan.y, tan.x) * (180.0 / PI)).toFloat()
        }
    }

    val startClipX = nodeCenters.first().x - leadDx - 2.dp.toPx()
    val endClipX = nodeCenters.last().x + trailDx + 2.dp.toPx()
    val clipRight = lerpFloat(startClipX, endClipX, revealFraction)
    val vineBaseColor = lerpColor(palette.botanical.vinePrimary, palette.botanical.periodAccent.onContainer, 0.34f)
    val twineColor = lerpColor(palette.botanical.vineSecondary, palette.botanical.periodAccent.onContainer, 0.24f)

    clipRect(
        left = 0f,
        top = 0f,
        right = clipRight,
        bottom = cache.plotBottomPx + 2.dp.toPx(),
    ) {
        drawPath(path = areaPath, brush = cache.areaGradientBrush)
        drawPath(path = vineDeep, color = palette.botanical.vineDeep)
        drawPath(path = vineRunner, color = palette.botanical.vineRunner)
        drawPath(path = vineTwine, color = twineColor)
        drawPath(path = vinePrimary, color = vineBaseColor)
        drawPath(path = vineHighlight, color = palette.botanical.vinePrimaryHighlight, style = cache.strokes.vineHighlight)

        // 选中节点邻域藤蔓高亮过渡
        val segPath = cache.vineSegmentHighlightPath
        for (i in 0 until n) {
            val selW = selectionAnimatables[i].value
            if (selW <= 0.03f) continue
            val centerU = i.toFloat() / (n - 1).toFloat()
            val halfSpanU = 0.85f / (n - 1).toFloat()
            val segPts = ArrayList<Offset>(24)
            val segRadii = ArrayList<Float>(24)
            for (k in spanPts.indices) {
                val u = k.toFloat() / (spanPts.size - 1).coerceAtLeast(1)
                val dist = abs(u - centerU)
                if (dist <= halfSpanU) {
                    val weight = 1f - (dist / halfSpanU).pow(1.4f)
                    segPts.add(spanPts[k])
                    segRadii.add(spanRadii[k] * (1f + 0.16f * weight * selW))
                }
            }
            if (segPts.size >= 2) {
                traceTaperedRibbon(segPath, segPts, segRadii)
                drawPath(
                    path = segPath,
                    color = lerpColor(vineBaseColor, palette.botanical.periodAccent.onContainer, selW),
                )
            }
        }
    }

    // 沿藤心形与三裂嫩叶：背叶暗底先行，前叶中明度铺展
    for (leaf in cache.vineSpanLeaves) {
        val lg = botanicalStage(revealFraction, leaf.uAlongVine * 0.74f, leaf.uAlongVine * 0.74f + 0.30f)
        if (lg <= 0.01f) continue
        val lScale = easeOutBack(lg, 1.24f).coerceAtLeast(0.01f)
        val lean = leaf.leanSign * (1f - easeOutCubic(lg)) * 18f
        val leafColor = if (leaf.isBackTone) palette.botanical.leafBackUnselected else palette.botanical.leafMidUnselected
        withTransform({
            translate(left = leaf.anchorPos.x, top = leaf.anchorPos.y)
            rotate(degrees = leaf.tangentDeg + lean, pivot = Offset.Zero)
            scale(scaleX = 0.22f + 0.78f * lScale, scaleY = lScale, pivot = Offset.Zero)
        }) {
            drawPath(leaf.leafPath, color = leafColor)
            val veinAlpha = botanicalStage(lg, 0.32f, 1f)
            if (veinAlpha > 0f) {
                drawPath(
                    path = leaf.veinPath,
                    color = palette.botanical.leafVein.copy(alpha = palette.botanical.leafVein.alpha * veinAlpha),
                    style = cache.strokes.leafVein,
                )
            }
        }
    }

    // 藤间卷须与末端尾须：随藤蔓经过所在横向区间而旋开舒展
    for (tendril in cache.vineTendrils) {
        val triggerU = tendril.uAlongVine.coerceAtMost(0.96f)
        val tg = botanicalStage(revealFraction, triggerU * 0.74f, triggerU * 0.74f + 0.30f)
        if (tg <= 0.01f) continue
        val tScale = easeOutBack(tg, 1.35f).coerceAtLeast(0.01f)
        val uncurl = tendril.curlSign * (1f - easeOutCubic(tg)) * 28f
        withTransform({
            translate(left = tendril.anchorPos.x, top = tendril.anchorPos.y)
            rotate(degrees = uncurl, pivot = Offset.Zero)
            scale(scaleX = tScale, scaleY = tScale, pivot = Offset.Zero)
        }) {
            drawPath(tendril.path, color = palette.botanical.tendril)
        }
    }
}

private fun DrawScope.drawCachedMorningGloryNode(
    center: Offset,
    node: CachedMorningGloryNode,
    grow: Float,
    selectionWeight: Float,
    cache: WeekMorningGloryFieldCache,
    palette: WeekMorningGloryColors,
) {
    val g = grow.coerceIn(0f, 1f)
    val w = selectionWeight.coerceIn(0f, 1f)
    val strokes = cache.strokes
    val b = palette.botanical

    val stemColor = lerpColor(b.stemUnselected, b.stemSelected, w)
    val leafShadowColor = lerpColor(palette.leafShadowUnselected, palette.leafShadowSelected, w)
    val leafFrontColor = lerpColor(palette.leafFrontUnselected, b.leafFrontSelected, 0.35f + 0.65f * w)
    val calyxColor = lerpColor(palette.calyxUnselected, palette.calyxSelected, 0.35f + 0.65f * w)
    val petalOutlineColor = if (w > 0.5f) b.petalOutlineSelected else b.petalOutlineUnselected

    val nodeScale = (1f + SELECTED_NODE_SCALE_EXTRA * w).coerceAtLeast(0.01f)
    val settlingSway = dampedSway(
        progress = g,
        cycles = 1.45f,
        decay = 2.3f,
        maxDegrees = node.swaySign * 5.2f,
    )

    withTransform({
        translate(left = center.x, top = center.y)
        rotate(degrees = settlingSway, pivot = Offset.Zero)
        scale(scaleX = nodeScale, scaleY = nodeScale, pivot = Offset.Zero)
    }) {
        // 节点卷须
        node.tendril?.let { tendril ->
            val tg = botanicalStage(g, 0.34f, 0.94f)
            if (tg > 0.01f) {
                val tScale = easeOutBack(tg, 1.32f).coerceAtLeast(0.01f)
                val uncurl = tendril.curlSign * (1f - easeOutCubic(tg)) * 26f
                withTransform({
                    rotate(degrees = uncurl, pivot = tendril.origin)
                    scale(scaleX = tScale, scaleY = tScale, pivot = tendril.origin)
                }) {
                    drawPath(tendril.path, color = lerpColor(b.tendril, stemColor, 0.35f + 0.65f * w))
                }
            }
        }

        // 背层心形叶片
        node.backLeaves.forEachIndexed { idx, leaf ->
            val lg = botanicalStage(g, 0.06f + idx * 0.06f, 0.54f + idx * 0.06f)
            if (lg > 0.01f) {
                drawCachedMorningGloryLeaf(leaf, lg, stemColor, leafShadowColor, palette.botanical.leafVein, strokes)
            }
        }

        // 螺旋伴生/主花蕾
        node.spiralBud?.let { bud ->
            val bg = botanicalStage(g, 0.24f, 0.86f)
            if (bg > 0.01f) {
                val budColor = lerpColor(b.budUnselected, b.budSelected, 0.42f + 0.58f * w)
                val budCrease = lerpColor(palette.creaseUnselected, b.creaseSelected, w)
                drawCachedSpiralBud(
                    bud = bud,
                    growth = bg,
                    stemColor = stemColor,
                    calyxColor = calyxColor,
                    budColor = budColor,
                    outlineColor = petalOutlineColor,
                    spiralColor = budCrease,
                    strokes = strokes,
                )
            }
        }

        // 前层心形/三裂主叶（含掌状叶脉渐显）
        node.frontLeaves.forEachIndexed { idx, leaf ->
            val lg = botanicalStage(g, 0.14f + idx * 0.06f, 0.64f + idx * 0.06f)
            if (lg > 0.01f) {
                drawCachedMorningGloryLeaf(leaf, lg, stemColor, leafFrontColor, palette.botanical.leafVein, strokes)
            }
        }

        // 主花冠（半绽铃铛 / 盛开喇叭花）
        node.mainTrumpet?.let { trumpet ->
            val fg = botanicalStage(g, 0.30f, 1.0f)
            if (fg > 0.01f) {
                val showPeakRichness = if (trumpet.isFullBloom) maxOf(w, 0.48f) else w
                val tubeColor = lerpColor(palette.tubeBackUnselected, palette.tubeBackSelected, showPeakRichness)
                val midColor = lerpColor(palette.corollaMidUnselected, palette.corollaMidSelected, showPeakRichness)
                val frontColor = lerpColor(palette.corollaFrontUnselected, palette.corollaFrontSelected, showPeakRichness)
                val throatColor = lerpColor(palette.throatCenterUnselected, palette.throatCenterSelected, showPeakRichness)
                val creaseColor = lerpColor(palette.creaseUnselected, b.creaseSelected, showPeakRichness)

                drawCachedTrumpetBlossom(
                    trumpet = trumpet,
                    growth = fg,
                    selectionWeight = w,
                    stemColor = stemColor,
                    calyxColor = calyxColor,
                    tubeColor = tubeColor,
                    midColor = midColor,
                    frontColor = frontColor,
                    throatColor = throatColor,
                    outlineColor = petalOutlineColor,
                    creaseColor = creaseColor,
                    stamenColor = b.floretTipTint,
                    cache = cache,
                )
            }
        }

        // 节结托叶与锚点
        val stipuleScale = easeOutBack(botanicalStage(g, 0f, 0.34f), 1.25f).coerceAtLeast(0f)
        if (stipuleScale > 0.01f) {
            scale(scaleX = stipuleScale, scaleY = stipuleScale, pivot = Offset.Zero) {
                drawPath(node.stipulePath, color = calyxColor)
            }
        }
        drawCircle(
            color = lerpColor(b.vinePrimary, b.periodAccent.onContainer, w),
            radius = lerpFloat(1.9f * cache.density, 2.5f * cache.density, w),
            center = Offset.Zero,
        )

        // 峰值花粉微粒与叶尖晨露
        if (node.pollen.isNotEmpty()) {
            drawBotanicalPollenMotes(node.pollen, g, b.floretTipTint)
        }
        node.dewdrop?.let { dew ->
            val dg = botanicalStage(g, 0.66f, 1.0f)
            if (dg > 0.01f) {
                val dewColor = lerpColor(b.dewdropUnselected, b.dewdropSelected, 0.28f + 0.72f * w)
                val glintColor = lerpColor(b.dewHighlightUnselected, b.dewHighlightSelected, w)
                drawBotanicalDewdrop(
                    dewdrop = dew,
                    dewGrowth = dg,
                    selectionWeight = maxOf(w, if (node.isPeak) 0.25f else 0f),
                    glowBrush = cache.dewGlowBrush,
                    glowRadius = cache.dewGlowRadius,
                    dewdropColor = dewColor,
                    dewHighlightColor = glintColor,
                )
            }
        }
    }
}

private fun DrawScope.drawCachedEmptyMorningGloryNode(
    center: Offset,
    node: CachedMorningGloryNode,
    grow: Float,
    selectionWeight: Float,
    cache: WeekMorningGloryFieldCache,
    palette: WeekMorningGloryColors,
) {
    val g = grow.coerceIn(0f, 1f)
    val w = selectionWeight.coerceIn(0f, 1f)
    val b = palette.botanical

    val dotRadius = (2.0f * cache.density + 1.1f * cache.density * w) * g
    if (dotRadius > 0.2f) {
        drawCircle(
            color = lerpColor(b.vineRunner.copy(alpha = 0.72f), b.periodAccent.onContainer, w),
            radius = dotRadius,
            center = center,
        )
    }

    if (w > 0.05f && g > 0.05f) {
        val sproutScale = easeOutBack(w, 1.25f).coerceAtLeast(0.01f) * g
        withTransform({
            translate(left = center.x, top = center.y)
            scale(scaleX = sproutScale, scaleY = sproutScale, pivot = Offset.Zero)
        }) {
            drawPath(
                path = node.nodeStubLeafPath,
                color = lerpColor(palette.leafFrontUnselected, b.leafFrontSelected, w * 0.85f).copy(alpha = w),
            )
            drawPath(
                path = node.nodeStubBudPath,
                color = b.periodAccent.onContainer.copy(alpha = 0.72f * w),
            )
        }
    }
}

private fun DrawScope.drawCachedMorningGloryLeaf(
    leaf: CachedMorningGloryLeaf,
    growth: Float,
    stemColor: Color,
    leafColor: Color,
    veinColor: Color,
    strokes: MorningGloryStrokes,
) {
    val lg = growth.coerceIn(0f, 1f)
    val petioleEase = easeOutCubic(botanicalStage(lg, 0f, 0.45f))
    if (petioleEase > 0.01f) {
        scale(scaleX = petioleEase, scaleY = petioleEase, pivot = leaf.origin) {
            drawPath(leaf.petiolePath, color = stemColor)
        }
    }
    val bladeStage = botanicalStage(lg, 0.14f, 1f)
    if (bladeStage <= 0.01f) return
    val lScale = easeOutBack(bladeStage, 1.24f).coerceAtLeast(0.01f)
    val lean = leaf.leanSign * (1f - easeOutCubic(bladeStage)) * 16f
    withTransform({
        rotate(degrees = lean, pivot = leaf.origin)
        scale(scaleX = 0.18f + 0.82f * lScale, scaleY = lScale, pivot = leaf.origin)
    }) {
        drawPath(leaf.leafPath, color = leafColor)
        val veinAlpha = botanicalStage(bladeStage, 0.30f, 1f)
        if (veinAlpha > 0f) {
            drawPath(
                path = leaf.veinPath,
                color = veinColor.copy(alpha = veinColor.alpha * veinAlpha),
                style = strokes.leafVein,
            )
        }
    }
}

private fun DrawScope.drawCachedSpiralBud(
    bud: CachedSpiralBud,
    growth: Float,
    stemColor: Color,
    calyxColor: Color,
    budColor: Color,
    outlineColor: Color,
    spiralColor: Color,
    strokes: MorningGloryStrokes,
) {
    val bg = growth.coerceIn(0f, 1f)
    val pedicelStage = easeOutCubic(botanicalStage(bg, 0f, 0.42f))
    if (pedicelStage > 0.01f) {
        scale(scaleX = pedicelStage, scaleY = pedicelStage, pivot = Offset.Zero) {
            drawPath(bud.pedicelPath, color = stemColor)
        }
    }
    val coneStage = botanicalStage(bg, 0.22f, 1f)
    if (coneStage <= 0.01f) return
    val bScale = easeOutBack(coneStage, 1.32f).coerceAtLeast(0.01f)
    val tilt = (1f - easeOutCubic(coneStage)) * -10f * bud.tiltSign
    withTransform({
        rotate(degrees = tilt, pivot = bud.pivot)
        scale(scaleX = bScale, scaleY = bScale, pivot = bud.pivot)
    }) {
        drawPath(bud.budBodyPath, color = budColor)
        drawPath(bud.budBodyPath, color = outlineColor, style = strokes.petalOutline)
        drawPath(bud.spiralCreasePath, color = spiralColor, style = strokes.budSpiral)
        drawPath(bud.calyxPath, color = calyxColor)
    }
}

private fun DrawScope.drawCachedTrumpetBlossom(
    trumpet: CachedTrumpetBlossom,
    growth: Float,
    selectionWeight: Float,
    stemColor: Color,
    calyxColor: Color,
    tubeColor: Color,
    midColor: Color,
    frontColor: Color,
    throatColor: Color,
    outlineColor: Color,
    creaseColor: Color,
    stamenColor: Color,
    cache: WeekMorningGloryFieldCache,
) {
    val fg = growth.coerceIn(0f, 1f)
    val strokes = cache.strokes

    val pedicelStage = easeOutCubic(botanicalStage(fg, 0f, 0.40f))
    if (pedicelStage > 0.01f) {
        scale(scaleX = pedicelStage, scaleY = pedicelStage, pivot = Offset.Zero) {
            drawPath(trumpet.pedicelPath, color = stemColor)
        }
    }

    val corollaStage = botanicalStage(fg, 0.22f, 1f)
    if (corollaStage <= 0.01f) return

    val openEase = easeOutCubic(corollaStage)
    val backScale = easeOutBack(corollaStage, 1.18f).coerceAtLeast(0.01f)
    val flareWave = if (corollaStage >= 0.99f) 0f else sin(corollaStage * PI.toFloat()) * (1f - corollaStage) * 0.24f

    withTransform({
        rotate(degrees = (1f - openEase) * -12f * trumpet.tiltSign, pivot = trumpet.pivot)
        scale(
            scaleX = (backScale * (1f + flareWave)).coerceAtLeast(0.01f),
            scaleY = (backScale * (1f - flareWave * 0.55f)).coerceAtLeast(0.01f),
            pivot = trumpet.pivot,
        )
    }) {
        if (selectionWeight > 0.05f && corollaStage < 0.98f) {
            drawCircle(
                brush = cache.blossomGlowBrush,
                radius = cache.blossomGlowRadius,
                center = trumpet.pivot,
                alpha = sin(corollaStage * PI.toFloat()) * 0.36f * selectionWeight,
            )
        }

        // 1. 漏斗花筒背面 + 轮廓
        drawPath(trumpet.tubeBackPath, color = tubeColor)
        drawPath(trumpet.tubeBackPath, color = outlineColor, style = strokes.petalOutline)

        // 2. 花冠展开阶段：背侧浅檐 -> 合瓣五裂花冠 -> 五星喉斑 -> 五折放射痕 -> 雄蕊
        val mouthStage = easeOutCubic(botanicalStage(corollaStage, 0.14f, 1f))
        if (mouthStage > 0.02f) {
            scale(scaleX = mouthStage, scaleY = mouthStage, pivot = trumpet.pivot) {
                drawPath(trumpet.midRimPath, color = midColor)
                drawPath(trumpet.frontCorollaPath, color = frontColor)
                drawPath(trumpet.frontCorollaPath, color = outlineColor, style = strokes.petalOutline)

                val detailAlpha = botanicalStage(corollaStage, 0.42f, 1f)
                if (detailAlpha > 0f) {
                    drawPath(
                        path = trumpet.starThroatPath,
                        color = throatColor.copy(alpha = throatColor.alpha * detailAlpha),
                    )
                    drawPath(
                        path = trumpet.starCreasePath,
                        color = creaseColor.copy(alpha = creaseColor.alpha * detailAlpha),
                        style = strokes.starCrease,
                    )
                    if (trumpet.stamenDots.isNotEmpty()) {
                        drawPath(
                            path = trumpet.filamentPath,
                            color = stamenColor.copy(alpha = 0.72f * detailAlpha),
                            style = strokes.filament,
                        )
                        for (dot in trumpet.stamenDots) {
                            drawCircle(
                                color = stamenColor.copy(alpha = 0.92f * detailAlpha),
                                radius = dot.radius,
                                center = dot.pos,
                            )
                        }
                    }
                }
            }
        }

        // 3. 五枚尖齿花萼包覆基部
        drawPath(trumpet.calyxPath, color = calyxColor)
    }
}

// endregion

// region 4. 朝颜植物几何构造底层算子

private fun buildSpiralBudGeometry(
    origin: Offset,
    tiltSign: Float,
    pedicelLen: Float,
    budLen: Float,
    budHalfW: Float,
    density: Float,
): CachedSpiralBud {
    val stemDir = Offset(0.26f * tiltSign, -0.96f).norm()
    val pivot = origin + stemDir * pedicelLen
    val ctrl1 = origin + Offset(0.05f * tiltSign, -0.45f) * pedicelLen
    val ctrl2 = pivot - stemDir * (pedicelLen * 0.25f)
    val pedicelPath = Path().apply {
        buildTaperedCubicStem(
            targetPath = this,
            p0 = origin,
            p1 = ctrl1,
            p2 = ctrl2,
            p3 = pivot,
            baseRadius = 0.64f * density,
            tipRadius = 0.46f * density,
            steps = 8,
        )
    }

    val budDir = Offset(stemDir.x * 0.85f + 0.12f * tiltSign, stemDir.y).norm()
    val budBodyPath = Path()
    val spiralCreasePath = Path()
    appendTwistedMorningGloryBudBody(
        target = budBodyPath,
        creaseTarget = spiralCreasePath,
        origin = pivot,
        dir = budDir,
        length = budLen,
        halfWidth = budHalfW,
        twistSign = tiltSign,
    )

    val calyxPath = Path().apply {
        appendPointedCalyx(
            target = this,
            base = pivot,
            dir = budDir,
            length = budLen * 0.44f,
            halfWidth = budHalfW * 0.92f,
        )
    }

    return CachedSpiralBud(
        pivot = pivot,
        tiltSign = tiltSign,
        pedicelPath = pedicelPath,
        calyxPath = calyxPath,
        budBodyPath = budBodyPath,
        spiralCreasePath = spiralCreasePath,
    )
}

private fun buildTrumpetBlossomGeometry(
    origin: Offset,
    pivot: Offset,
    facing: Offset,
    tubeLen: Float,
    mouthRadius: Float,
    mouthAspectY: Float,
    isFullBloom: Boolean,
    density: Float,
): CachedTrumpetBlossom {
    val uFace = facing.norm()
    val uLat = uFace.perp()
    val tiltSign = if (pivot.x >= origin.x) 1f else -1f

    val pedicelPath = Path().apply {
        val midY = lerpFloat(origin.y, pivot.y, 0.52f)
        buildTaperedCubicStem(
            targetPath = this,
            p0 = origin,
            p1 = Offset(origin.x + 1.2f * density * tiltSign, midY),
            p2 = Offset(pivot.x - uFace.x * 2.2f * density, pivot.y - uFace.y * 2.2f * density),
            p3 = pivot,
            baseRadius = 0.72f * density,
            tipRadius = 0.52f * density,
            steps = 10,
        )
    }

    val calyxPath = Path().apply {
        appendPointedCalyx(
            target = this,
            base = pivot - uFace * (0.4f * density),
            dir = uFace,
            length = tubeLen * 0.62f,
            halfWidth = 2.6f * density,
        )
    }

    // 漏斗管体（自花萼基部优雅扩口至花冠檐下沿）
    val mouthCenter = pivot + uFace * tubeLen
    val tubeBaseW = 1.15f * density
    val tubeNeckL = pivot + uFace * (tubeLen * 0.42f) - uLat * (mouthRadius * 0.24f)
    val tubeNeckR = pivot + uFace * (tubeLen * 0.42f) + uLat * (mouthRadius * 0.24f)
    val mouthLeft = mouthCenter - uLat * (mouthRadius * 0.88f)
    val mouthRight = mouthCenter + uLat * (mouthRadius * 0.88f)
    val tubeBackPath = Path().apply {
        moveTo(pivot.x - uLat.x * tubeBaseW, pivot.y - uLat.y * tubeBaseW)
        cubicTo(
            tubeNeckL.x,
            tubeNeckL.y,
            mouthLeft.x - uFace.x * (tubeLen * 0.22f),
            mouthLeft.y - uFace.y * (tubeLen * 0.22f),
            mouthLeft.x,
            mouthLeft.y,
        )
        lineTo(mouthRight.x, mouthRight.y)
        cubicTo(
            mouthRight.x - uFace.x * (tubeLen * 0.22f),
            mouthRight.y - uFace.y * (tubeLen * 0.22f),
            tubeNeckR.x,
            tubeNeckR.y,
            pivot.x + uLat.x * tubeBaseW,
            pivot.y + uLat.y * tubeBaseW,
        )
        close()
    }

    // 合瓣五裂牵牛花冠：极坐标五波微浅裂轮廓投射至 3/4 透视椭圆
    val rotOffset = -BOTANICAL_HALF_PI + 0.14f * tiltSign
    val lobeMod = if (isFullBloom) 0.088f else 0.112f
    val secondaryMod = if (isFullBloom) 0.026f else 0.032f
    val steps = 40

    fun corollaPoint(theta: Float, scaleFactor: Float): Offset {
        val wave = 0.94f + lobeMod * cos(5f * (theta - rotOffset)) - secondaryMod * cos(10f * (theta - rotOffset))
        val rx = mouthRadius * wave * scaleFactor
        val ry = mouthRadius * mouthAspectY * wave * scaleFactor
        val localX = cos(theta) * rx
        val localY = sin(theta) * ry
        return mouthCenter + uLat * localX - uFace * localY
    }

    // 背檐略微后移，表现碗状深凹花心
    val backCenterShift = uFace * (mouthRadius * mouthAspectY * 0.12f)
    val midRimPath = Path().apply {
        for (i in 0 until steps) {
            val theta = (i.toFloat() / steps) * BOTANICAL_TWO_PI
            val p = corollaPoint(theta, 1.03f) + backCenterShift
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }

    val frontCorollaPath = Path().apply {
        for (i in 0 until steps) {
            val theta = (i.toFloat() / steps) * BOTANICAL_TWO_PI
            val p = corollaPoint(theta, 1.0f)
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }

    // 牵牛花经典五角星喉斑 + 五道放射中脉褶皱
    val throatCenter = mouthCenter - uFace * (mouthRadius * mouthAspectY * 0.08f)
    val starThroatPath = Path().apply {
        val tipR = mouthRadius * 0.64f
        val valleyR = mouthRadius * 0.25f
        for (i in 0 until 10) {
            val angle = rotOffset + i * (PI.toFloat() / 5f)
            val baseR = if (i % 2 == 0) tipR else valleyR
            val px = cos(angle) * baseR
            val py = sin(angle) * baseR * mouthAspectY
            val p = throatCenter + uLat * px - uFace * py
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }

    val starCreasePath = Path().apply {
        val outerExtent = mouthRadius * 0.86f
        for (i in 0 until 5) {
            val angle = rotOffset + i * (BOTANICAL_TWO_PI / 5f)
            val tipP = throatCenter +
                uLat * (cos(angle) * outerExtent) -
                uFace * (sin(angle) * outerExtent * mouthAspectY)
            val midP = lerpOffset(throatCenter, tipP, 0.52f) + uFace * (0.4f * density)
            moveTo(throatCenter.x, throatCenter.y)
            quadraticTo(midP.x, midP.y, tipP.x, tipP.y)
        }
    }

    val stamenDots = ArrayList<BotanicalDot>(if (isFullBloom) 4 else 2)
    val filamentPath = Path()
    if (isFullBloom) {
        val angles = floatArrayOf(-0.55f, -0.15f, 0.28f, 0.68f)
        for (k in angles.indices) {
            val a = -BOTANICAL_HALF_PI + angles[k]
            val r = (1.6f + (k % 2) * 0.7f) * density
            val head = throatCenter + uLat * (cos(a) * r) - uFace * (sin(a) * r * mouthAspectY)
            filamentPath.moveTo(throatCenter.x, throatCenter.y)
            filamentPath.lineTo(head.x, head.y)
            stamenDots += BotanicalDot(pos = head, radius = 0.62f * density)
        }
    }

    return CachedTrumpetBlossom(
        pivot = pivot,
        tiltSign = tiltSign,
        pedicelPath = pedicelPath,
        calyxPath = calyxPath,
        tubeBackPath = tubeBackPath,
        midRimPath = midRimPath,
        frontCorollaPath = frontCorollaPath,
        starThroatPath = starThroatPath,
        starCreasePath = starCreasePath,
        stamenDots = stamenDots,
        filamentPath = filamentPath,
        isFullBloom = isFullBloom,
    )
}

private fun appendTwistedMorningGloryBudBody(
    target: Path,
    creaseTarget: Path?,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    twistSign: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length + n * (halfWidth * 0.16f * twistSign)
    val waistL = origin + d * (length * 0.36f) - n * halfWidth
    val waistR = origin + d * (length * 0.40f) + n * halfWidth

    target.moveTo(origin.x, origin.y)
    target.cubicTo(
        origin.x + d.x * length * 0.14f - n.x * halfWidth * 0.90f,
        origin.y + d.y * length * 0.14f - n.y * halfWidth * 0.90f,
        waistL.x - d.x * length * 0.10f,
        waistL.y - d.y * length * 0.10f,
        waistL.x,
        waistL.y,
    )
    target.cubicTo(
        waistL.x + d.x * length * 0.32f + n.x * halfWidth * 0.36f,
        waistL.y + d.y * length * 0.32f + n.y * halfWidth * 0.36f,
        tip.x - d.x * length * 0.14f - n.x * halfWidth * 0.14f,
        tip.y - d.y * length * 0.14f - n.y * halfWidth * 0.14f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - d.x * length * 0.16f + n.x * halfWidth * 0.20f,
        tip.y - d.y * length * 0.16f + n.y * halfWidth * 0.20f,
        waistR.x + d.x * length * 0.28f - n.x * halfWidth * 0.24f,
        waistR.y + d.y * length * 0.28f - n.y * halfWidth * 0.24f,
        waistR.x,
        waistR.y,
    )
    target.cubicTo(
        waistR.x - d.x * length * 0.12f,
        waistR.y - d.y * length * 0.12f,
        origin.x + d.x * length * 0.14f + n.x * halfWidth * 0.92f,
        origin.y + d.y * length * 0.14f + n.y * halfWidth * 0.92f,
        origin.x,
        origin.y,
    )
    target.close()

    // 牵牛花蕾特有的螺旋折叠纹路
    if (creaseTarget != null) {
        val s1Start = origin + d * (length * 0.22f) - n * (halfWidth * 0.56f * twistSign)
        val s1Mid = origin + d * (length * 0.54f) + n * (halfWidth * 0.12f * twistSign)
        val s1End = origin + d * (length * 0.86f) + n * (halfWidth * 0.24f * twistSign)
        creaseTarget.moveTo(s1Start.x, s1Start.y)
        creaseTarget.quadraticTo(s1Mid.x, s1Mid.y, s1End.x, s1End.y)

        val s2Start = origin + d * (length * 0.26f) + n * (halfWidth * 0.12f * twistSign)
        val s2Mid = origin + d * (length * 0.50f) + n * (halfWidth * 0.52f * twistSign)
        val s2End = origin + d * (length * 0.72f) + n * (halfWidth * 0.34f * twistSign)
        creaseTarget.moveTo(s2Start.x, s2Start.y)
        creaseTarget.quadraticTo(s2Mid.x, s2Mid.y, s2End.x, s2End.y)
    }
}

private fun appendPointedCalyx(
    target: Path,
    base: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val angles = floatArrayOf(-0.48f, 0f, 0.48f)
    for (i in angles.indices) {
        val scaleL = if (i == 1) 1.0f else 0.86f
        val scaleW = if (i == 1) 0.38f else 0.34f
        val a = angles[i]
        val sepalDir = Offset(
            d.x * cos(a) - n.x * sin(a),
            d.y * cos(a) - n.y * sin(a),
        ).norm()
        val sepalNrm = sepalDir.perp()
        val sepalLen = length * scaleL
        val sepalW = halfWidth * scaleW
        val origin = base + n * (a * halfWidth * 0.48f)
        val tip = origin + sepalDir * sepalLen
        target.moveTo(origin.x - sepalNrm.x * sepalW, origin.y - sepalNrm.y * sepalW)
        target.quadraticTo(
            origin.x + sepalDir.x * sepalLen * 0.45f - sepalNrm.x * sepalW * 0.8f,
            origin.y + sepalDir.y * sepalLen * 0.45f - sepalNrm.y * sepalW * 0.8f,
            tip.x,
            tip.y,
        )
        target.quadraticTo(
            origin.x + sepalDir.x * sepalLen * 0.45f + sepalNrm.x * sepalW * 0.8f,
            origin.y + sepalDir.y * sepalLen * 0.45f + sepalNrm.y * sepalW * 0.8f,
            origin.x + sepalNrm.x * sepalW,
            origin.y + sepalNrm.y * sepalW,
        )
        target.close()
    }
}

// 朝颜心形叶（深心基耳垂 + 饱满叶腹 + 渐尖叶端 + 掌状三出主脉）
private fun appendCordateLeaf(
    leafPath: Path,
    veinPath: Path?,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length
    val auricleL = origin - d * (length * 0.14f) - n * (halfWidth * 0.56f)
    val auricleR = origin - d * (length * 0.14f) + n * (halfWidth * 0.56f)
    val cheekL = origin + d * (length * 0.32f) - n * halfWidth
    val cheekR = origin + d * (length * 0.32f) + n * halfWidth

    leafPath.moveTo(origin.x, origin.y)
    leafPath.cubicTo(
        origin.x - d.x * length * 0.12f - n.x * halfWidth * 0.18f,
        origin.y - d.y * length * 0.12f - n.y * halfWidth * 0.18f,
        auricleL.x + d.x * length * 0.04f + n.x * halfWidth * 0.24f,
        auricleL.y + d.y * length * 0.04f + n.y * halfWidth * 0.24f,
        auricleL.x,
        auricleL.y,
    )
    leafPath.cubicTo(
        auricleL.x - n.x * halfWidth * 0.48f,
        auricleL.y - n.y * halfWidth * 0.48f,
        cheekL.x - d.x * length * 0.24f,
        cheekL.y - d.y * length * 0.24f,
        cheekL.x,
        cheekL.y,
    )
    leafPath.cubicTo(
        cheekL.x + d.x * length * 0.28f,
        cheekL.y + d.y * length * 0.28f,
        tip.x - d.x * length * 0.22f - n.x * halfWidth * 0.26f,
        tip.y - d.y * length * 0.22f - n.y * halfWidth * 0.26f,
        tip.x,
        tip.y,
    )
    leafPath.cubicTo(
        tip.x - d.x * length * 0.22f + n.x * halfWidth * 0.26f,
        tip.y - d.y * length * 0.22f + n.y * halfWidth * 0.26f,
        cheekR.x + d.x * length * 0.28f,
        cheekR.y + d.y * length * 0.28f,
        cheekR.x,
        cheekR.y,
    )
    leafPath.cubicTo(
        cheekR.x - d.x * length * 0.24f,
        cheekR.y - d.y * length * 0.24f,
        auricleR.x + n.x * halfWidth * 0.48f,
        auricleR.y + n.y * halfWidth * 0.48f,
        auricleR.x,
        auricleR.y,
    )
    leafPath.cubicTo(
        auricleR.x + d.x * length * 0.04f - n.x * halfWidth * 0.24f,
        auricleR.y + d.y * length * 0.04f - n.y * halfWidth * 0.24f,
        origin.x - d.x * length * 0.12f + n.x * halfWidth * 0.18f,
        origin.y - d.y * length * 0.12f + n.y * halfWidth * 0.18f,
        origin.x,
        origin.y,
    )
    leafPath.close()

    if (veinPath != null) {
        val midEnd = origin + d * (length * 0.78f)
        veinPath.moveTo(origin.x, origin.y)
        veinPath.lineTo(midEnd.x, midEnd.y)

        val latStart = origin + d * (length * 0.08f)
        val latEndL = origin + d * (length * 0.42f) - n * (halfWidth * 0.56f)
        val latEndR = origin + d * (length * 0.42f) + n * (halfWidth * 0.56f)
        veinPath.moveTo(latStart.x, latStart.y)
        veinPath.quadraticTo(
            origin.x + d.x * length * 0.22f - n.x * halfWidth * 0.36f,
            origin.y + d.y * length * 0.22f - n.y * halfWidth * 0.36f,
            latEndL.x,
            latEndL.y,
        )
        veinPath.moveTo(latStart.x, latStart.y)
        veinPath.quadraticTo(
            origin.x + d.x * length * 0.22f + n.x * halfWidth * 0.36f,
            origin.y + d.y * length * 0.22f + n.y * halfWidth * 0.36f,
            latEndR.x,
            latEndR.y,
        )
    }
}

// 朝颜典型三裂叶（心形叶基 + 两侧斜裂片 + 细长中裂片）
private fun appendTrilobedMorningGloryLeaf(
    leafPath: Path,
    veinPath: Path?,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val centerTip = origin + d * (length * 1.04f)
    val auricleL = origin - d * (length * 0.12f) - n * (halfWidth * 0.52f)
    val auricleR = origin - d * (length * 0.12f) + n * (halfWidth * 0.52f)
    val lobeTipL = origin + d * (length * 0.42f) - n * (halfWidth * 1.06f)
    val lobeTipR = origin + d * (length * 0.42f) + n * (halfWidth * 1.06f)
    val sinusL = origin + d * (length * 0.50f) - n * (halfWidth * 0.48f)
    val sinusR = origin + d * (length * 0.50f) + n * (halfWidth * 0.48f)

    leafPath.moveTo(origin.x, origin.y)
    leafPath.cubicTo(
        origin.x - d.x * length * 0.10f - n.x * halfWidth * 0.20f,
        origin.y - d.y * length * 0.10f - n.y * halfWidth * 0.20f,
        auricleL.x + n.x * halfWidth * 0.22f,
        auricleL.y + n.y * halfWidth * 0.22f,
        auricleL.x,
        auricleL.y,
    )
    leafPath.cubicTo(
        auricleL.x - n.x * halfWidth * 0.52f,
        auricleL.y - n.y * halfWidth * 0.52f,
        lobeTipL.x - d.x * length * 0.22f,
        lobeTipL.y - d.y * length * 0.22f,
        lobeTipL.x,
        lobeTipL.y,
    )
    leafPath.quadraticTo(
        sinusL.x - n.x * halfWidth * 0.26f,
        sinusL.y - n.y * halfWidth * 0.26f,
        sinusL.x,
        sinusL.y,
    )
    leafPath.cubicTo(
        sinusL.x + d.x * length * 0.20f - n.x * halfWidth * 0.14f,
        sinusL.y + d.y * length * 0.20f - n.y * halfWidth * 0.14f,
        centerTip.x - d.x * length * 0.22f - n.x * halfWidth * 0.20f,
        centerTip.y - d.y * length * 0.22f - n.y * halfWidth * 0.20f,
        centerTip.x,
        centerTip.y,
    )
    leafPath.cubicTo(
        centerTip.x - d.x * length * 0.22f + n.x * halfWidth * 0.20f,
        centerTip.y - d.y * length * 0.22f + n.y * halfWidth * 0.20f,
        sinusR.x + d.x * length * 0.20f + n.x * halfWidth * 0.14f,
        sinusR.y + d.y * length * 0.20f + n.y * halfWidth * 0.14f,
        sinusR.x,
        sinusR.y,
    )
    leafPath.quadraticTo(
        sinusR.x + n.x * halfWidth * 0.26f,
        sinusR.y + n.y * halfWidth * 0.26f,
        lobeTipR.x,
        lobeTipR.y,
    )
    leafPath.cubicTo(
        lobeTipR.x - d.x * length * 0.22f,
        lobeTipR.y - d.y * length * 0.22f,
        auricleR.x + n.x * halfWidth * 0.52f,
        auricleR.y + n.y * halfWidth * 0.52f,
        auricleR.x,
        auricleR.y,
    )
    leafPath.cubicTo(
        auricleR.x - n.x * halfWidth * 0.22f,
        auricleR.y - n.y * halfWidth * 0.22f,
        origin.x - d.x * length * 0.10f + n.x * halfWidth * 0.20f,
        origin.y - d.y * length * 0.10f + n.y * halfWidth * 0.20f,
        origin.x,
        origin.y,
    )
    leafPath.close()

    if (veinPath != null) {
        val midEnd = origin + d * (length * 0.84f)
        veinPath.moveTo(origin.x, origin.y)
        veinPath.lineTo(midEnd.x, midEnd.y)

        val branchStart = origin + d * (length * 0.06f)
        val sideEndL = lerpOffset(origin, lobeTipL, 0.78f)
        val sideEndR = lerpOffset(origin, lobeTipR, 0.78f)
        veinPath.moveTo(branchStart.x, branchStart.y)
        veinPath.quadraticTo(
            origin.x + d.x * length * 0.22f - n.x * halfWidth * 0.44f,
            origin.y + d.y * length * 0.22f - n.y * halfWidth * 0.44f,
            sideEndL.x,
            sideEndL.y,
        )
        veinPath.moveTo(branchStart.x, branchStart.y)
        veinPath.quadraticTo(
            origin.x + d.x * length * 0.22f + n.x * halfWidth * 0.44f,
            origin.y + d.y * length * 0.22f + n.y * halfWidth * 0.44f,
            sideEndR.x,
            sideEndR.y,
        )
    }
}

// endregion
