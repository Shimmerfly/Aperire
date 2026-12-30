package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

// region 1. 公开入口与动效配置

private const val TABULAR_FIGURES_FEATURE = "tnum"
private const val MAX_TICKER_INT_DIGITS = 18
private const val MAX_TICKER_FRAC_DIGITS = 12
private const val STRUCTURE_SLIDE_FRACTION = 0.45f
private const val DRUM_RADIX = 10
private const val DRUM_REVERSAL_TOLERANCE = 0.5f
private const val MAX_DRUM_LEAD = 11f
private const val WHEEL_VISIBILITY_THRESHOLD = 0.002f
private const val PRESENCE_EPSILON = 0.001f
private const val HALF_PI = (PI / 2.0).toFloat()

private const val STANDARD_WHEEL_STIFFNESS = 400f
private const val SNAPPY_WHEEL_STIFFNESS = 780f
private const val STANDARD_PRESENCE_STIFFNESS = 400f
private const val SNAPPY_PRESENCE_STIFFNESS = 680f

enum class AperireTickerMotion {
    Standard,
    Snappy,
}

@Immutable
internal data class TickerMotionSpec(
    val wheelSpec: FiniteAnimationSpec<Float>,
    val presenceSpec: FiniteAnimationSpec<Float>,
    val structureOffsetSpec: FiniteAnimationSpec<IntOffset>,
    val structureFadeSpec: FiniteAnimationSpec<Float>,
    val structureSizeSpec: FiniteAnimationSpec<IntSize>,
)

private val StandardMotionSpec = TickerMotionSpec(
    wheelSpec = spring(Spring.DampingRatioNoBouncy, STANDARD_WHEEL_STIFFNESS, WHEEL_VISIBILITY_THRESHOLD),
    presenceSpec = spring(Spring.DampingRatioNoBouncy, STANDARD_PRESENCE_STIFFNESS, WHEEL_VISIBILITY_THRESHOLD),
    structureOffsetSpec = MotionTokens.SmoothPlacementIntOffset,
    structureFadeSpec = MotionTokens.SmoothPlacementFloat,
    structureSizeSpec = MotionTokens.SmoothPlacementIntSize,
)

private val SnappyMotionSpec = TickerMotionSpec(
    wheelSpec = spring(Spring.DampingRatioNoBouncy, SNAPPY_WHEEL_STIFFNESS, WHEEL_VISIBILITY_THRESHOLD),
    presenceSpec = spring(Spring.DampingRatioNoBouncy, SNAPPY_PRESENCE_STIFFNESS, WHEEL_VISIBILITY_THRESHOLD),
    structureOffsetSpec = spring(Spring.DampingRatioNoBouncy, SNAPPY_WHEEL_STIFFNESS),
    structureFadeSpec = MotionTokens.SnappyNoBounceFloat,
    structureSizeSpec = MotionTokens.SnappyNoBounceIntSize,
)

internal fun AperireTickerMotion.toSpec(): TickerMotionSpec = when (this) {
    AperireTickerMotion.Standard -> StandardMotionSpec
    AperireTickerMotion.Snappy -> SnappyMotionSpec
}

@Composable
fun AperireNumberTicker(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    tabularFigures: Boolean = true,
    motion: AperireTickerMotion = AperireTickerMotion.Standard,
) {
    AperireNumberTicker(
        value = value.toLong(),
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
        tabularFigures = tabularFigures,
        motion = motion,
    )
}

@Composable
fun AperireNumberTicker(
    value: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    tabularFigures: Boolean = true,
    motion: AperireTickerMotion = AperireTickerMotion.Standard,
) {
    val parts = remember(value) { decomposeTickerNumber(value) }
    val tracker = remember { LongDirectionTracker(value) }
    val direction = tracker.peek(value)

    SideEffect { tracker.commit(value, direction) }

    TickerNumericRun(
        parts = parts,
        direction = direction,
        style = style,
        color = color,
        fontWeight = fontWeight,
        tabularFigures = tabularFigures,
        motionSpec = motion.toSpec(),
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(parts.formattedText)
        },
    )
}

/**
 * 将已格式化的多语言/带单位文案拆分为字面量与数字槽位，在同一行共享基线并按逻辑推进宽度排版。
 * 传入 [numericAnchor] 时由真实数值统一驱动整段滚动方向；结构变化按签名自动过渡。
 */
@Composable
fun AperireTickerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    numberStyle: TextStyle = style,
    numberColor: Color = color,
    numberFontWeight: FontWeight? = fontWeight,
    numericAnchor: Double? = null,
    tabularFigures: Boolean = false,
    motion: AperireTickerMotion = AperireTickerMotion.Standard,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    label: String = "aperire_ticker_text",
) {
    val parsed = remember(text) { parseTickerTextFrame(text) }
    val motionSpec = motion.toSpec()
    val anchorTracker = remember { DoubleDirectionTracker(numericAnchor) }
    val anchorDirection = numericAnchor?.let { anchorTracker.peek(it) }

    SideEffect { anchorTracker.commit(numericAnchor, anchorDirection) }

    val structureDirection = anchorDirection ?: anchorTracker.lastDirection
    val structureAlignment = when (horizontalArrangement) {
        Arrangement.Center -> Alignment.Center
        Arrangement.End -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

    AnimatedContent(
        targetState = parsed.signature,
        transitionSpec = { tickerStructureTransition(structureDirection, motionSpec) },
        contentAlignment = structureAlignment,
        label = "${label}_structure",
        modifier = modifier.clearAndSetSemantics {
            this.text = AnnotatedString(text)
        },
    ) { targetSignature ->
        // 退场旧结构保留离开该签名时的快照，防止交叉过渡期间旧文案突变为新结构内容。
        val retainedFrame = remember(targetSignature) { Ref(parsed) }
        val activeFrame = if (parsed.signature == targetSignature) parsed else retainedFrame.value
        if (parsed.signature == targetSignature) {
            SideEffect { retainedFrame.value = parsed }
        }

        TickerSegmentedRow(
            segments = activeFrame.segments,
            style = style,
            color = color,
            fontWeight = fontWeight,
            numberStyle = numberStyle,
            numberColor = numberColor,
            numberFontWeight = numberFontWeight,
            forcedDirection = anchorDirection,
            tabularFigures = tabularFigures,
            motionSpec = motionSpec,
            horizontalArrangement = horizontalArrangement,
        )
    }
}

// endregion

// region 2. 单层统一分段布局与独立滚轮节点

@Composable
private fun TickerSegmentedRow(
    segments: List<TickerTextSegment>,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    numberStyle: TextStyle,
    numberColor: Color,
    numberFontWeight: FontWeight?,
    forcedDirection: Int?,
    tabularFigures: Boolean,
    motionSpec: TickerMotionSpec,
    horizontalArrangement: Arrangement.Horizontal,
) {
    val localTextStyle = LocalTextStyle.current
    val localContentColor = LocalContentColor.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)

    val literalMeasureStyle = remember(localTextStyle, style, fontWeight) {
        resolveTickerMeasureStyle(localTextStyle, style, fontWeight, tabularFigures = false)
    }
    val numberMeasureStyle = remember(localTextStyle, numberStyle, numberFontWeight, tabularFigures) {
        resolveTickerMeasureStyle(localTextStyle, numberStyle, numberFontWeight, tabularFigures)
    }

    // 仅按字面量内容缓存，数字高频更新时字面量零重测。
    val literalTexts = segments.map { (it as? TickerTextSegment.Literal)?.text }
    val literalLayouts = remember(literalTexts, literalMeasureStyle, textMeasurer) {
        literalTexts.map { literal ->
            literal?.let { textMeasurer.measure(it, literalMeasureStyle, maxLines = 1, softWrap = false) }
        }
    }

    val numberMask = segments.map { it is TickerTextSegment.Number }
    val numberIndices = remember(numberMask) {
        buildList {
            numberMask.forEachIndexed { index, isNumber ->
                if (isNumber) add(index)
            }
        }
    }
    val numberAtlas = remember(numberIndices.isNotEmpty(), textMeasurer, numberMeasureStyle) {
        if (numberIndices.isNotEmpty()) buildTickerGlyphAtlas(textMeasurer, numberMeasureStyle) else null
    }
    val numberStates = remember(numberIndices) {
        Array(numberIndices.size) { ordinal ->
            val parts = (segments[numberIndices[ordinal]] as TickerTextSegment.Number).parts
            NumberSegmentState(
                controller = TickerRunController(parts),
                tracker = DoubleDirectionTracker(parts.numericValue),
            )
        }
    }
    val segmentToNumberOrdinal = remember(segments.size, numberIndices) {
        IntArray(segments.size) { -1 }.also { map ->
            numberIndices.forEachIndexed { ordinal, segmentIndex -> map[segmentIndex] = ordinal }
        }
    }

    val scope = rememberCoroutineScope()
    val pendingDirections = IntArray(numberStates.size) { ordinal ->
        val parts = (segments[numberIndices[ordinal]] as TickerTextSegment.Number).parts
        forcedDirection ?: numberStates[ordinal].tracker.peek(parts.numericValue)
    }
    SideEffect {
        for (ordinal in numberStates.indices) {
            val parts = (segments[numberIndices[ordinal]] as TickerTextSegment.Number).parts
            val dir = pendingDirections[ordinal]
            val state = numberStates[ordinal]
            state.tracker.commit(parts.numericValue, dir)
            state.controller.syncTo(parts, dir, motionSpec, scope)
        }
    }

    val resolvedLiteralColor = resolveTickerColor(color, style, localTextStyle, localContentColor)
    val resolvedNumberColor = resolveTickerColor(numberColor, numberStyle, localTextStyle, localContentColor)

    Layout(
        modifier = Modifier.drawBehind {
            if (segments.isEmpty()) return@drawBehind
            val advances = FloatArray(segments.size)
            val heights = IntArray(segments.size)
            val baselines = IntArray(segments.size)
            populateSegmentMetrics(
                segments = segments,
                literalLayouts = literalLayouts,
                numberStates = numberStates,
                segmentToNumberOrdinal = segmentToNumberOrdinal,
                numberAtlas = numberAtlas,
                tabularFigures = tabularFigures,
                advances = advances,
                heights = heights,
                baselines = baselines,
            )
            val placement = computeSegmentedRowLayout(
                advances = advances,
                heights = heights,
                baselines = baselines,
                constraints = Constraints.fixed(size.width.roundToInt(), size.height.roundToInt()),
                horizontalArrangement = horizontalArrangement,
                layoutDirection = layoutDirection,
                density = this,
            )
            for (index in segments.indices) {
                val x = placement.placeXs[index].toFloat()
                val y = placement.placeYs[index].toFloat()
                val literal = literalLayouts[index]
                if (literal != null) {
                    drawText(
                        textLayoutResult = literal,
                        color = resolvedLiteralColor,
                        topLeft = Offset(x, y),
                    )
                } else if (numberAtlas != null) {
                    val ordinal = segmentToNumberOrdinal[index]
                    numberStates[ordinal].controller.draw(
                        scope = this,
                        atlas = numberAtlas,
                        color = resolvedNumberColor,
                        tabularFigures = tabularFigures,
                        originX = x,
                        originY = y,
                        runWidthPx = advances[index],
                        clipRightEdge = x + advances[index] > size.width + PRESENCE_EPSILON,
                    )
                }
            }
        },
    ) { _, constraints ->
        if (segments.isEmpty()) {
            return@Layout layout(width = constraints.minWidth, height = constraints.minHeight) {}
        }
        val advances = FloatArray(segments.size)
        val heights = IntArray(segments.size)
        val baselines = IntArray(segments.size)
        populateSegmentMetrics(
            segments = segments,
            literalLayouts = literalLayouts,
            numberStates = numberStates,
            segmentToNumberOrdinal = segmentToNumberOrdinal,
            numberAtlas = numberAtlas,
            tabularFigures = tabularFigures,
            advances = advances,
            heights = heights,
            baselines = baselines,
        )
        val placement = computeSegmentedRowLayout(
            advances = advances,
            heights = heights,
            baselines = baselines,
            constraints = constraints,
            horizontalArrangement = horizontalArrangement,
            layoutDirection = layoutDirection,
            density = this,
        )
        val alignmentLines: Map<AlignmentLine, Int> = if (placement.baseline != AlignmentLine.Unspecified) {
            mapOf(FirstBaseline to placement.baseline, LastBaseline to placement.baseline)
        } else {
            emptyMap()
        }
        layout(
            width = placement.width,
            height = placement.height,
            alignmentLines = alignmentLines,
        ) {}
    }
}

private fun populateSegmentMetrics(
    segments: List<TickerTextSegment>,
    literalLayouts: List<TextLayoutResult?>,
    numberStates: Array<NumberSegmentState>,
    segmentToNumberOrdinal: IntArray,
    numberAtlas: TickerGlyphAtlas?,
    tabularFigures: Boolean,
    advances: FloatArray,
    heights: IntArray,
    baselines: IntArray,
) {
    for (index in segments.indices) {
        val literal = literalLayouts[index]
        if (literal != null) {
            advances[index] = literal.inlineAdvancePx
            heights[index] = literal.size.height
            baselines[index] = literal.firstBaseline.roundToInt()
        } else if (numberAtlas != null) {
            val ordinal = segmentToNumberOrdinal[index]
            advances[index] = numberStates[ordinal].controller.measureAdvancePx(numberAtlas, tabularFigures)
            heights[index] = numberAtlas.lineHeightPx
            baselines[index] = numberAtlas.firstBaselinePx
        }
    }
}

@Composable
internal fun TickerNumericRun(
    parts: TickerNumberParts,
    direction: Int,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    tabularFigures: Boolean,
    motionSpec: TickerMotionSpec,
    modifier: Modifier = Modifier,
    controller: TickerRunController? = null,
) {
    val localTextStyle = LocalTextStyle.current
    val localContentColor = LocalContentColor.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)

    val measureStyle = remember(localTextStyle, style, fontWeight, tabularFigures) {
        resolveTickerMeasureStyle(localTextStyle, style, fontWeight, tabularFigures)
    }
    val atlas = remember(textMeasurer, measureStyle) {
        buildTickerGlyphAtlas(textMeasurer, measureStyle)
    }
    val resolvedColor = resolveTickerColor(color, style, localTextStyle, localContentColor)

    val scope = rememberCoroutineScope()
    val runController = controller ?: remember { TickerRunController(parts) }

    SideEffect {
        runController.syncTo(parts, direction, motionSpec, scope)
    }

    Layout(
        modifier = modifier.drawBehind {
            val runWidth = runController.measureAdvancePx(atlas, tabularFigures)
            val verticalOffset = ((size.height - atlas.lineHeightPx) * 0.5f).coerceAtLeast(0f)
            runController.draw(
                scope = this,
                atlas = atlas,
                color = resolvedColor,
                tabularFigures = tabularFigures,
                originX = 0f,
                originY = verticalOffset,
                runWidthPx = runWidth,
                clipRightEdge = runWidth > size.width + PRESENCE_EPSILON,
            )
        },
    ) { _, constraints ->
        val width = runController
            .measureWidthPx(atlas, tabularFigures)
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = atlas.lineHeightPx.coerceIn(constraints.minHeight, constraints.maxHeight)
        val verticalOffset = ((height - atlas.lineHeightPx) / 2).coerceAtLeast(0)
        val alignmentLines: Map<AlignmentLine, Int> = if (verticalOffset == 0) {
            atlas.baselineAlignmentLines
        } else {
            val baseline = atlas.firstBaselinePx + verticalOffset
            mapOf(FirstBaseline to baseline, LastBaseline to baseline)
        }
        layout(width = width, height = height, alignmentLines = alignmentLines) {}
    }
}

internal class SegmentedRowLayout(
    val width: Int,
    val height: Int,
    val baseline: Int,
    val placeXs: IntArray,
    val placeYs: IntArray,
)

internal fun computeSegmentedRowLayout(
    advances: FloatArray,
    heights: IntArray,
    baselines: IntArray,
    constraints: Constraints,
    horizontalArrangement: Arrangement.Horizontal,
    layoutDirection: LayoutDirection,
    density: Density,
): SegmentedRowLayout {
    val count = advances.size
    if (count == 0) {
        return SegmentedRowLayout(
            width = constraints.minWidth,
            height = constraints.minHeight,
            baseline = AlignmentLine.Unspecified,
            placeXs = IntArray(0),
            placeYs = IntArray(0),
        )
    }

    val slotWidths = IntArray(count)
    var exactTotal = 0f
    var remainder = 0f
    for (index in 0 until count) {
        val advance = advances[index].coerceAtLeast(0f)
        exactTotal += advance
        val exact = advance + remainder
        val rounded = exact.roundToInt()
        slotWidths[index] = rounded
        remainder = exact - rounded
    }

    val spacingPx = with(density) { horizontalArrangement.spacing.roundToPx() }
    val totalSpacing = spacingPx * (count - 1).coerceAtLeast(0)
    val contentWidth = maxOf(slotWidths.sum(), ceil(exactTotal).toInt()) + totalSpacing
    val targetWidth = contentWidth.coerceIn(constraints.minWidth, constraints.maxWidth)

    val placeXs = IntArray(count)
    with(horizontalArrangement) {
        density.arrange(
            totalSize = targetWidth,
            sizes = slotWidths,
            layoutDirection = layoutDirection,
            outPositions = placeXs,
        )
    }

    var maxBaseline = 0
    for (index in 0 until count) {
        if (baselines[index] > maxBaseline) maxBaseline = baselines[index]
    }
    val placeYs = IntArray(count)
    var contentHeight = maxBaseline
    for (index in 0 until count) {
        val y = maxBaseline - baselines[index]
        placeYs[index] = y
        val bottom = y + heights[index]
        if (bottom > contentHeight) contentHeight = bottom
    }
    val targetHeight = contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
    val verticalOffset = ((targetHeight - contentHeight) / 2).coerceAtLeast(0)
    if (verticalOffset != 0) {
        for (index in 0 until count) {
            placeYs[index] += verticalOffset
        }
    }

    return SegmentedRowLayout(
        width = targetWidth,
        height = targetHeight,
        baseline = maxBaseline + verticalOffset,
        placeXs = placeXs,
        placeYs = placeYs,
    )
}

private fun resolveTickerMeasureStyle(
    localTextStyle: TextStyle,
    style: TextStyle,
    fontWeight: FontWeight?,
    tabularFigures: Boolean,
): TextStyle {
    val merged = localTextStyle.merge(style)
    val withWeight = if (fontWeight != null) merged.copy(fontWeight = fontWeight) else merged
    val withFeatures = if (tabularFigures && withWeight.fontFeatureSettings == null) {
        withWeight.copy(fontFeatureSettings = TABULAR_FIGURES_FEATURE)
    } else {
        withWeight
    }
    // 剥离颜色后再测量，颜色动画仅在 Draw 阶段着色，避免逐帧重测。
    return withFeatures.copy(color = Color.Unspecified)
}

private fun resolveTickerColor(
    color: Color,
    style: TextStyle,
    localTextStyle: TextStyle,
    localContentColor: Color,
): Color = color.takeOrElse {
    style.color.takeOrElse { localTextStyle.color.takeOrElse { localContentColor } }
}

private class NumberSegmentState(
    val controller: TickerRunController,
    val tracker: DoubleDirectionTracker,
)

// endregion

// region 3. 连续机械滚轮状态机与绘制内核

@Stable
internal class TickerRunController(initialParts: TickerNumberParts) {
    val signSlot = StaticGlyphSlot(initialParts.sign, alignRightOnResize = true)
    val dotSlot = StaticGlyphSlot(if (initialParts.fractionDigits != null) '.' else null, alignRightOnResize = false)

    // 索引即位权（0 = 个位，1 = 十位...），增减位数时低位保持原地滚轮连续性。
    val intSlots = mutableListOf<DigitDrumSlot>()

    // 索引即小数位序（0 = 十分位，1 = 百分位...），精度增减时高位小数原地稳定。
    val fracSlots = mutableListOf<DigitDrumSlot>()

    private var slotStructureVersion by mutableIntStateOf(0)
    private var lastSyncedParts: TickerNumberParts = initialParts

    init {
        val intDigits = initialParts.integerDigits
        for (place in 0 until intDigits.length) {
            intSlots += DigitDrumSlot(intDigits[intDigits.length - 1 - place] - '0', initiallyVisible = true)
        }
        initialParts.fractionDigits?.forEach { ch ->
            fracSlots += DigitDrumSlot(ch - '0', initiallyVisible = true)
        }
    }

    fun syncTo(
        parts: TickerNumberParts,
        direction: Int,
        motionSpec: TickerMotionSpec,
        scope: CoroutineScope,
    ) {
        if (parts == lastSyncedParts) return
        lastSyncedParts = parts

        signSlot.update(parts.sign, direction, motionSpec, scope)
        dotSlot.update(if (parts.fractionDigits != null) '.' else null, direction, motionSpec, scope)

        val intDigits = parts.integerDigits
        syncDigitSlots(
            slots = intSlots,
            activeCount = intDigits.length,
            digitAt = { place -> intDigits[intDigits.length - 1 - place] - '0' },
            direction = direction,
            motionSpec = motionSpec,
            scope = scope,
        )
        val fracDigits = parts.fractionDigits
        syncDigitSlots(
            slots = fracSlots,
            activeCount = fracDigits?.length ?: 0,
            digitAt = { index -> fracDigits!![index] - '0' },
            direction = direction,
            motionSpec = motionSpec,
            scope = scope,
        )
    }

    fun measureAdvancePx(atlas: TickerGlyphAtlas, tabularFigures: Boolean): Float {
        if (slotStructureVersion < 0) return 0f
        var total = signSlot.measureWidthPx(atlas)
        for (place in intSlots.lastIndex downTo 0) {
            total += intSlots[place].measureWidthPx(atlas, tabularFigures)
        }
        total += dotSlot.measureWidthPx(atlas)
        for (index in fracSlots.indices) {
            total += fracSlots[index].measureWidthPx(atlas, tabularFigures)
        }
        return total
    }

    fun measureWidthPx(atlas: TickerGlyphAtlas, tabularFigures: Boolean): Int =
        ceil(measureAdvancePx(atlas, tabularFigures)).toInt()

    fun draw(
        scope: DrawScope,
        atlas: TickerGlyphAtlas,
        color: Color,
        tabularFigures: Boolean,
        originX: Float = 0f,
        originY: Float = 0f,
        runWidthPx: Float = measureAdvancePx(atlas, tabularFigures),
        clipRightEdge: Boolean = false,
    ) {
        if (slotStructureVersion < 0) return
        val stepHeight = atlas.lineHeightPx.toFloat()
        val overhangPadding = stepHeight
        val clipRight = if (clipRightEdge) scope.size.width else originX + runWidthPx + overhangPadding
        // 仅严格裁切上下滚轮视窗，横向保留衬线/负字距字形溢出空间。
        scope.clipRect(
            left = originX - overhangPadding,
            top = originY,
            right = clipRight,
            bottom = originY + stepHeight,
        ) {
            var x = originX
            x += signSlot.draw(this, atlas, color, x, originY, stepHeight)
            for (place in intSlots.lastIndex downTo 0) {
                x += intSlots[place].draw(this, atlas, color, x, originY, stepHeight, tabularFigures, alignRightOnResize = true)
            }
            x += dotSlot.draw(this, atlas, color, x, originY, stepHeight)
            for (index in fracSlots.indices) {
                x += fracSlots[index].draw(this, atlas, color, x, originY, stepHeight, tabularFigures, alignRightOnResize = false)
            }
        }
    }

    private inline fun syncDigitSlots(
        slots: MutableList<DigitDrumSlot>,
        activeCount: Int,
        digitAt: (Int) -> Int,
        direction: Int,
        motionSpec: TickerMotionSpec,
        scope: CoroutineScope,
    ) {
        var structureChanged = false
        for (index in 0 until activeCount) {
            val digit = digitAt(index)
            if (index < slots.size) {
                slots[index].updateVisible(digit, direction, motionSpec, scope)
            } else {
                val slot = DigitDrumSlot(digit, initiallyVisible = false)
                slots += slot
                structureChanged = true
                slot.updateVisible(digit, direction, motionSpec, scope)
            }
        }
        for (index in activeCount until slots.size) {
            slots[index].updateHidden(direction, motionSpec, scope) {
                if (trimTrailingHiddenSlots(slots)) {
                    slotStructureVersion++
                }
            }
        }
        if (trimTrailingHiddenSlots(slots) || structureChanged) {
            slotStructureVersion++
        }
    }

    private fun trimTrailingHiddenSlots(slots: MutableList<DigitDrumSlot>): Boolean {
        var removed = false
        while (slots.isNotEmpty()) {
            val last = slots.last()
            if (!last.isTargetVisible && !last.presenceAnim.isRunning && last.presenceAnim.value <= PRESENCE_EPSILON) {
                slots.removeAt(slots.lastIndex)
                removed = true
            } else {
                break
            }
        }
        return removed
    }
}

@Stable
internal class DigitDrumSlot(
    initialDigit: Int,
    initiallyVisible: Boolean,
) {
    val wheelAnim = Animatable(initialDigit.toFloat())
    val presenceAnim = Animatable(if (initiallyVisible) 1f else 0f)
    var targetStep: Int = initialDigit
        private set
    var isTargetVisible: Boolean = initiallyVisible
        private set
    private var presenceDirection: Int = 1

    fun updateVisible(
        digit: Int,
        direction: Int,
        motionSpec: TickerMotionSpec,
        scope: CoroutineScope,
    ) {
        val wasVisible = isTargetVisible
        isTargetVisible = true
        if (!wasVisible) {
            presenceDirection = direction
            if (presenceAnim.value <= PRESENCE_EPSILON) {
                targetStep = digit
                scope.launch { wheelAnim.snapTo(digit.toFloat()) }
            } else {
                advanceWheel(digit, direction, motionSpec, scope)
            }
            scope.launch { presenceAnim.animateTo(1f, motionSpec.presenceSpec) }
        } else {
            advanceWheel(digit, direction, motionSpec, scope)
        }
    }

    fun updateHidden(
        direction: Int,
        motionSpec: TickerMotionSpec,
        scope: CoroutineScope,
        onSettledHidden: () -> Unit,
    ) {
        if (!isTargetVisible) return
        isTargetVisible = false
        presenceDirection = direction
        scope.launch {
            presenceAnim.animateTo(0f, motionSpec.presenceSpec)
            if (!isTargetVisible && presenceAnim.value <= PRESENCE_EPSILON) {
                onSettledHidden()
            }
        }
    }

    fun measureWidthPx(atlas: TickerGlyphAtlas, tabularFigures: Boolean): Float {
        val presence = presenceAnim.value
        if (presence <= PRESENCE_EPSILON) return 0f
        // 等宽模式下严禁在 Measure 阶段读取 wheelAnim.value，保证滚轮转动零重测重排。
        val fullWidth = if (tabularFigures) {
            atlas.tabularDigitAdvancePx
        } else {
            proportionalSlotWidth(atlas, wheelAnim.value)
        }
        return fullWidth * presence
    }

    fun draw(
        scope: DrawScope,
        atlas: TickerGlyphAtlas,
        color: Color,
        xStart: Float,
        originY: Float,
        stepHeight: Float,
        tabularFigures: Boolean,
        alignRightOnResize: Boolean,
    ): Float {
        val presence = presenceAnim.value
        if (presence <= PRESENCE_EPSILON) return 0f

        val wheelPos = wheelAnim.value
        val floorIndex = floor(wheelPos).toInt()
        val fraction = wheelPos - floorIndex
        val topGlyph = atlas.digits[Math.floorMod(floorIndex, DRUM_RADIX)]
        val bottomGlyph = atlas.digits[Math.floorMod(floorIndex + 1, DRUM_RADIX)]
        val topAdvance = topGlyph.inlineAdvancePx
        val bottomAdvance = bottomGlyph.inlineAdvancePx

        val fullWidth = if (tabularFigures) {
            atlas.tabularDigitAdvancePx
        } else {
            lerp(topAdvance, bottomAdvance, fraction)
        }
        val slotWidth = fullWidth * presence
        val isResizing = presence < 1f - PRESENCE_EPSILON
        val presenceOffsetY = if (isResizing) presenceSlideOffsetY(presence, isTargetVisible, presenceDirection, stepHeight) else 0f
        val presenceAlpha = if (isResizing) drumGlyphAlpha(1f - presence) else 1f
        val cellLeft = if (isResizing && alignRightOnResize) xStart + slotWidth - fullWidth else xStart

        scope.drawClippedSlot(xStart, originY, slotWidth, stepHeight, clip = isResizing) {
            drawGlyph(
                glyph = topGlyph,
                color = color,
                alpha = drumGlyphAlpha(fraction) * presenceAlpha,
                x = cellLeft + (fullWidth - topAdvance) * 0.5f,
                y = originY - fraction * stepHeight + presenceOffsetY,
            )
            if (fraction > PRESENCE_EPSILON) {
                drawGlyph(
                    glyph = bottomGlyph,
                    color = color,
                    alpha = drumGlyphAlpha(1f - fraction) * presenceAlpha,
                    x = cellLeft + (fullWidth - bottomAdvance) * 0.5f,
                    y = originY + (1f - fraction) * stepHeight + presenceOffsetY,
                )
            }
        }
        return slotWidth
    }

    private fun proportionalSlotWidth(atlas: TickerGlyphAtlas, wheelPos: Float): Float {
        val floorIndex = floor(wheelPos).toInt()
        val w0 = atlas.digits[Math.floorMod(floorIndex, DRUM_RADIX)].inlineAdvancePx
        val w1 = atlas.digits[Math.floorMod(floorIndex + 1, DRUM_RADIX)].inlineAdvancePx
        return lerp(w0, w1, wheelPos - floorIndex)
    }

    private fun advanceWheel(
        digit: Int,
        direction: Int,
        motionSpec: TickerMotionSpec,
        scope: CoroutineScope,
    ) {
        val nextTarget = resolveNextDrumTarget(wheelAnim.value, targetStep, digit, direction)
        if (nextTarget == targetStep) return
        targetStep = nextTarget
        scope.launch { wheelAnim.animateTo(nextTarget.toFloat(), motionSpec.wheelSpec) }
    }
}

@Stable
internal class StaticGlyphSlot(
    initialGlyph: Char?,
    private val alignRightOnResize: Boolean,
) {
    val presenceAnim = Animatable(if (initialGlyph != null) 1f else 0f)
    private val flipAnim = Animatable(1f)
    private var activeChar: Char = initialGlyph ?: '-'
    private var previousChar: Char = activeChar
    private var isTargetVisible: Boolean = initialGlyph != null
    private var slideDirection: Int = 1

    fun update(glyph: Char?, direction: Int, motionSpec: TickerMotionSpec, scope: CoroutineScope) {
        val nextVisible = glyph != null
        if (glyph != null && glyph != activeChar) {
            if (isTargetVisible) {
                previousChar = activeChar
                activeChar = glyph
                slideDirection = direction
                scope.launch {
                    flipAnim.snapTo(0f)
                    flipAnim.animateTo(1f, motionSpec.wheelSpec)
                }
            } else {
                activeChar = glyph
                previousChar = glyph
            }
        }
        if (nextVisible != isTargetVisible) {
            isTargetVisible = nextVisible
            slideDirection = direction
            scope.launch { presenceAnim.animateTo(if (nextVisible) 1f else 0f, motionSpec.presenceSpec) }
        }
    }

    fun measureWidthPx(atlas: TickerGlyphAtlas): Float {
        val presence = presenceAnim.value
        if (presence <= PRESENCE_EPSILON) return 0f
        val flip = flipAnim.value
        val activeWidth = atlas.symbolGlyph(activeChar).inlineAdvancePx
        val width = if (flip < 1f - PRESENCE_EPSILON) {
            lerp(atlas.symbolGlyph(previousChar).inlineAdvancePx, activeWidth, flip)
        } else {
            activeWidth
        }
        return width * presence
    }

    fun draw(
        scope: DrawScope,
        atlas: TickerGlyphAtlas,
        color: Color,
        xStart: Float,
        originY: Float,
        stepHeight: Float,
    ): Float {
        val presence = presenceAnim.value
        if (presence <= PRESENCE_EPSILON) return 0f

        val activeGlyph = atlas.symbolGlyph(activeChar)
        val activeAdvance = activeGlyph.inlineAdvancePx
        val flip = flipAnim.value
        val isFlipping = flip < 1f - PRESENCE_EPSILON
        val prevGlyph = if (isFlipping) atlas.symbolGlyph(previousChar) else activeGlyph
        val prevAdvance = prevGlyph.inlineAdvancePx
        val fullWidth = if (isFlipping) lerp(prevAdvance, activeAdvance, flip) else activeAdvance
        val slotWidth = fullWidth * presence
        val isResizing = presence < 1f - PRESENCE_EPSILON
        val presenceOffsetY = if (isResizing) presenceSlideOffsetY(presence, isTargetVisible, slideDirection, stepHeight) else 0f
        val presenceAlpha = if (isResizing) drumGlyphAlpha(1f - presence) else 1f
        val cellLeft = if (isResizing && alignRightOnResize) xStart + slotWidth - fullWidth else xStart

        scope.drawClippedSlot(xStart, originY, slotWidth, stepHeight, clip = isResizing) {
            if (isFlipping) {
                drawGlyph(
                    glyph = prevGlyph,
                    color = color,
                    alpha = drumGlyphAlpha(flip) * presenceAlpha,
                    x = cellLeft + (fullWidth - prevAdvance) * 0.5f,
                    y = originY - flip * stepHeight * slideDirection + presenceOffsetY,
                )
                drawGlyph(
                    glyph = activeGlyph,
                    color = color,
                    alpha = drumGlyphAlpha(1f - flip) * presenceAlpha,
                    x = cellLeft + (fullWidth - activeAdvance) * 0.5f,
                    y = originY + (1f - flip) * stepHeight * slideDirection + presenceOffsetY,
                )
            } else {
                drawGlyph(activeGlyph, color, presenceAlpha, cellLeft, originY + presenceOffsetY)
            }
        }
        return slotWidth
    }
}

@Immutable
internal class TickerGlyphAtlas(
    val digits: Array<TextLayoutResult>,
    private val minus: TextLayoutResult,
    private val plus: TextLayoutResult,
    private val dot: TextLayoutResult,
    val tabularDigitAdvancePx: Float,
    val lineHeightPx: Int,
    val firstBaselinePx: Int,
) {
    val baselineAlignmentLines: Map<AlignmentLine, Int> = mapOf(
        FirstBaseline to firstBaselinePx,
        LastBaseline to firstBaselinePx,
    )

    fun symbolGlyph(symbol: Char): TextLayoutResult = when (symbol) {
        '+' -> plus
        '.' -> dot
        else -> minus
    }
}

// TextLayoutResult.size.width 末尾包含额外 letterSpacing 配额；取首尾字符右界极大值同时兼容 LTR、RTL 与代理对。
private val TextLayoutResult.inlineAdvancePx: Float
    get() {
        val text = layoutInput.text
        if (text.isEmpty()) return 0f
        val lastCharIndex = if (text.lastIndex > 0 && text[text.lastIndex].isLowSurrogate()) {
            text.lastIndex - 1
        } else {
            text.lastIndex
        }
        val boxRight = maxOf(getBoundingBox(0).right, getBoundingBox(lastCharIndex).right)
        return if (boxRight > 0f) boxRight else (getLineRight(0) - getLineLeft(0)).coerceAtLeast(0f)
    }

private fun buildTickerGlyphAtlas(textMeasurer: TextMeasurer, style: TextStyle): TickerGlyphAtlas {
    val digits = Array(DRUM_RADIX) { digit ->
        textMeasurer.measure(digit.toString(), style = style, maxLines = 1, softWrap = false)
    }
    return TickerGlyphAtlas(
        digits = digits,
        minus = textMeasurer.measure("-", style = style, maxLines = 1, softWrap = false),
        plus = textMeasurer.measure("+", style = style, maxLines = 1, softWrap = false),
        dot = textMeasurer.measure(".", style = style, maxLines = 1, softWrap = false),
        tabularDigitAdvancePx = digits.maxOf { it.inlineAdvancePx },
        lineHeightPx = digits[0].size.height,
        firstBaselinePx = digits[0].firstBaseline.roundToInt(),
    )
}

internal fun resolveNextDrumTarget(
    visualPosition: Float,
    currentTargetStep: Int,
    newDigit: Int,
    direction: Int,
): Int {
    val currentDigit = Math.floorMod(currentTargetStep, DRUM_RADIX)
    if (newDigit == currentDigit) return currentTargetStep

    var nextTarget = if (direction >= 0) {
        currentTargetStep + (newDigit - currentDigit + DRUM_RADIX) % DRUM_RADIX
    } else {
        currentTargetStep - (currentDigit - newDigit + DRUM_RADIX) % DRUM_RADIX
    }

    if (direction >= 0) {
        while (nextTarget < visualPosition - DRUM_REVERSAL_TOLERANCE) nextTarget += DRUM_RADIX
        while (nextTarget - visualPosition > MAX_DRUM_LEAD) nextTarget -= DRUM_RADIX
    } else {
        while (nextTarget > visualPosition + DRUM_REVERSAL_TOLERANCE) nextTarget -= DRUM_RADIX
        while (visualPosition - nextTarget > MAX_DRUM_LEAD) nextTarget += DRUM_RADIX
    }
    return nextTarget
}

internal fun drumGlyphAlpha(normalizedDistance: Float): Float =
    cos(normalizedDistance.coerceIn(0f, 1f) * HALF_PI).coerceIn(0f, 1f)

private fun presenceSlideOffsetY(
    presence: Float,
    isTargetVisible: Boolean,
    slideDirection: Int,
    stepHeight: Float,
): Float = (if (isTargetVisible) 1f else -1f) * (1f - presence) * stepHeight * slideDirection

private inline fun DrawScope.drawClippedSlot(
    xStart: Float,
    originY: Float,
    slotWidth: Float,
    stepHeight: Float,
    clip: Boolean,
    block: DrawScope.() -> Unit,
) {
    if (clip) {
        clipRect(
            left = xStart,
            top = originY,
            right = xStart + slotWidth,
            bottom = originY + stepHeight,
            block = block,
        )
    } else {
        block()
    }
}

private fun DrawScope.drawGlyph(
    glyph: TextLayoutResult,
    color: Color,
    alpha: Float,
    x: Float,
    y: Float,
) {
    if (alpha <= PRESENCE_EPSILON) return
    drawText(
        textLayoutResult = glyph,
        color = color.copy(alpha = color.alpha * alpha),
        topLeft = Offset(x, y),
    )
}

// endregion

// region 4. 结构过渡、词法解析与预览

private fun tickerStructureTransition(
    direction: Int,
    motionSpec: TickerMotionSpec,
): ContentTransform = ContentTransform(
    targetContentEnter = slideInVertically(
        animationSpec = motionSpec.structureOffsetSpec,
        initialOffsetY = { (it * STRUCTURE_SLIDE_FRACTION * direction).roundToInt() },
    ) + fadeIn(animationSpec = motionSpec.structureFadeSpec),
    initialContentExit = slideOutVertically(
        animationSpec = motionSpec.structureOffsetSpec,
        targetOffsetY = { (-it * STRUCTURE_SLIDE_FRACTION * direction).roundToInt() },
    ) + fadeOut(animationSpec = motionSpec.structureFadeSpec),
    sizeTransform = SizeTransform(
        clip = false,
        sizeAnimationSpec = { _, _ -> motionSpec.structureSizeSpec },
    ),
)

internal sealed interface TickerTextSegment {
    data class Literal(val text: String) : TickerTextSegment
    data class Number(val parts: TickerNumberParts) : TickerTextSegment
}

internal data class TickerTextFrame(
    val segments: List<TickerTextSegment>,
    val signature: String,
)

internal data class TickerNumberParts(
    val sign: Char?,
    val integerDigits: String,
    val fractionDigits: String?,
    val numericValue: Double,
    val formattedText: String,
) {
    val isNegative: Boolean get() = sign == '-'
}

internal fun parseTickerTextFrame(text: String): TickerTextFrame {
    val segments = parseTickerTextSegments(text)
    val signature = buildString(segments.size) {
        for (segment in segments) {
            append(if (segment is TickerTextSegment.Number) 'N' else 'L')
        }
    }
    return TickerTextFrame(segments = segments, signature = signature)
}

internal fun parseTickerTextSegments(text: String): List<TickerTextSegment> {
    if (text.isEmpty()) return emptyList()
    val segments = mutableListOf<TickerTextSegment>()
    val literalBuffer = StringBuilder()
    var index = 0
    while (index < text.length) {
        if (text[index].isAsciiDigit() || text.isLeadingSignAt(index)) {
            val (parts, nextIndex) = text.readTickerNumberAt(index)
            if (parts != null) {
                if (literalBuffer.isNotEmpty()) {
                    segments += TickerTextSegment.Literal(literalBuffer.toString())
                    literalBuffer.clear()
                }
                segments += TickerTextSegment.Number(parts)
            } else {
                literalBuffer.append(text, index, nextIndex)
            }
            index = nextIndex
        } else {
            literalBuffer.append(text[index])
            index++
        }
    }
    if (literalBuffer.isNotEmpty()) {
        segments += TickerTextSegment.Literal(literalBuffer.toString())
    }
    return segments
}

private fun String.readTickerNumberAt(start: Int): Pair<TickerNumberParts?, Int> {
    var index = start
    val sign = if (this[index] == '-' || this[index] == '+') this[index++] else null
    val intStart = index
    while (index < length && this[index].isAsciiDigit()) {
        index++
    }
    val integerDigits = substring(intStart, index)
    var fractionDigits: String? = null
    if (index + 1 < length && this[index] == '.' && this[index + 1].isAsciiDigit()) {
        val fracStart = index + 1
        index = fracStart
        while (index < length && this[index].isAsciiDigit()) {
            index++
        }
        fractionDigits = substring(fracStart, index)
    }
    val token = substring(start, index)
    val withinPrecision = integerDigits.length <= MAX_TICKER_INT_DIGITS &&
        (fractionDigits?.length ?: 0) <= MAX_TICKER_FRAC_DIGITS
    val parsedValue = if (withinPrecision) token.toDoubleOrNull()?.takeIf { it.isFinite() } else null
    val parts = parsedValue?.let { value ->
        TickerNumberParts(
            sign = sign,
            integerDigits = integerDigits,
            fractionDigits = fractionDigits,
            numericValue = if (value == 0.0) 0.0 else value,
            formattedText = token,
        )
    }
    return parts to index
}

private fun String.isLeadingSignAt(index: Int): Boolean {
    val ch = this[index]
    if (ch != '-' && ch != '+') return false
    val hasFollowingDigit = index + 1 < length && this[index + 1].isAsciiDigit()
    if (!hasFollowingDigit) return false
    return index == 0 || this[index - 1].isWhitespace() || this[index - 1] in "([{"
}

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

internal fun decomposeTickerNumber(value: Long): TickerNumberParts {
    val formatted = value.toString()
    val isNegative = value < 0L
    val digits = if (isNegative) formatted.substring(1) else formatted
    return TickerNumberParts(
        sign = if (isNegative) '-' else null,
        integerDigits = digits,
        fractionDigits = null,
        numericValue = value.toDouble(),
        formattedText = formatted,
    )
}

internal fun resolveTickerDirection(
    previousValue: Long,
    currentValue: Long,
    lastDirection: Int,
): Int = when {
    currentValue > previousValue -> 1
    currentValue < previousValue -> -1
    else -> lastDirection
}

internal fun resolveTickerDirection(
    previousValue: Double,
    currentValue: Double,
    lastDirection: Int,
): Int = when {
    currentValue > previousValue -> 1
    currentValue < previousValue -> -1
    else -> lastDirection
}

private class Ref<T>(var value: T)

private class LongDirectionTracker(initialValue: Long) {
    private var previousValue: Long = initialValue
    var lastDirection: Int = 1
        private set

    fun peek(currentValue: Long): Int =
        resolveTickerDirection(previousValue, currentValue, lastDirection)

    fun commit(currentValue: Long, direction: Int) {
        previousValue = currentValue
        lastDirection = direction
    }
}

private class DoubleDirectionTracker(initialValue: Double?) {
    private var previousValue: Double? = initialValue?.takeIf { it.isFinite() }
    var lastDirection: Int = 1
        private set

    fun peek(currentValue: Double): Int {
        if (!currentValue.isFinite()) return lastDirection
        return resolveTickerDirection(previousValue ?: currentValue, currentValue, lastDirection)
    }

    fun commit(currentValue: Double?, direction: Int?) {
        if (currentValue == null || currentValue.isFinite()) {
            previousValue = currentValue
        }
        if (direction != null) lastDirection = direction
    }
}

// endregion

@Preview(showBackground = true)
@Composable
private fun AperireNumberTickerPreview() {
    AperireTheme {
        Surface {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                AperireNumberTicker(
                    value = 128,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                AperireTickerText(
                    text = "18.5 sp",
                    numericAnchor = 18.5,
                    tabularFigures = true,
                    motion = AperireTickerMotion.Snappy,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    horizontalArrangement = Arrangement.Center,
                )
                AperireTickerText(
                    text = "2h 15m",
                    numericAnchor = 135.0,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    numberStyle = MaterialTheme.typography.displayMedium.copy(fontSize = 44.sp),
                    numberColor = MaterialTheme.colorScheme.onSurface,
                    numberFontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
