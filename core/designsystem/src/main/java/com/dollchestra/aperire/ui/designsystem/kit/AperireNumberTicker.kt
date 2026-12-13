package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.roundToInt

// region 1. 公开入口与动效配置

private const val TABULAR_FIGURES_FEATURE = "tnum"
private const val MAX_TICKER_INT_DIGITS = 18
private const val MAX_TICKER_FRAC_DIGITS = 12
private const val STANDARD_SLIDE_FRACTION = 1f
private const val SNAPPY_SLIDE_FRACTION = 0.65f
private const val STRUCTURE_SLIDE_FRACTION = 0.45f
private const val BASELINE_PROBE_CHAR = "0"

private val SnappyTickerIntOffset = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 900f,
    visibilityThreshold = IntOffset.VisibilityThreshold,
)

enum class AperireTickerMotion {
    Standard,
    Snappy,
}

@Immutable
private data class TickerMotionSpec(
    val offsetSpec: FiniteAnimationSpec<IntOffset>,
    val fadeSpec: FiniteAnimationSpec<Float>,
    val sizeSpec: FiniteAnimationSpec<IntSize>,
    val slideFraction: Float,
)

private val StandardMotionSpec = TickerMotionSpec(
    offsetSpec = MotionTokens.SmoothPlacementIntOffset,
    fadeSpec = MotionTokens.SmoothPlacementFloat,
    sizeSpec = MotionTokens.SmoothPlacementIntSize,
    slideFraction = STANDARD_SLIDE_FRACTION,
)

private val SnappyMotionSpec = TickerMotionSpec(
    offsetSpec = SnappyTickerIntOffset,
    fadeSpec = MotionTokens.SnappyNoBounceFloat,
    sizeSpec = MotionTokens.SnappyNoBounceIntSize,
    slideFraction = SNAPPY_SLIDE_FRACTION,
)

private fun AperireTickerMotion.toSpec(): TickerMotionSpec = when (this) {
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
    label: String = "aperire_number_ticker",
) {
    AperireNumberTicker(
        value = value.toLong(),
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
        tabularFigures = tabularFigures,
        motion = motion,
        label = label,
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
    label: String = "aperire_number_ticker",
) {
    val parts = remember(value) { decomposeTickerNumber(value) }
    val previousValueRef = remember { LongHolder(value) }
    val lastDirectionRef = remember { IntHolder(1) }
    val direction = resolveTickerDirection(
        previousValue = previousValueRef.value,
        currentValue = value,
        lastDirection = lastDirectionRef.value,
    )

    SideEffect {
        previousValueRef.value = value
        lastDirectionRef.value = direction
    }

    TickerNumericRun(
        parts = parts,
        direction = direction,
        style = style,
        color = color,
        fontWeight = fontWeight,
        tabularFigures = tabularFigures,
        motionSpec = motion.toSpec(),
        exposeBaseline = false,
        label = label,
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(parts.formattedText)
        },
    )
}

/**
 * 将已格式化的多语言/带单位文案拆分为字面量与数字槽位：
 * - 支持整数、小数、正负号与前导零（如 `1.05 sp`、`-0.5`、`14:05`、`+25%`）；
 * - 传入 [numericAnchor] 时由真实数值统一驱动整段滚动方向，避免 `1.9 -> 2.0` 等跨位反向；
 * - 文本结构变化（如 `自动 <-> 3 列`、`45 分钟 <-> 1 小时 20 分`）按结构指纹自动平滑过渡。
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
    tabularFigures: Boolean = true,
    alignByBaseline: Boolean = numberStyle != style,
    motion: AperireTickerMotion = AperireTickerMotion.Standard,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    label: String = "aperire_ticker_text",
) {
    val parsed = remember(text) { parseTickerTextFrame(text) }
    val motionSpec = motion.toSpec()

    val previousAnchorRef = remember { NullableDoubleHolder(numericAnchor) }
    val lastAnchorDirectionRef = remember { IntHolder(1) }
    val anchorDirection = if (numericAnchor != null) {
        resolveTickerDirection(
            previousValue = previousAnchorRef.value ?: numericAnchor,
            currentValue = numericAnchor,
            lastDirection = lastAnchorDirectionRef.value,
        )
    } else {
        null
    }

    SideEffect {
        previousAnchorRef.value = numericAnchor
        if (anchorDirection != null) {
            lastAnchorDirectionRef.value = anchorDirection
        }
    }

    // 结构签名相同时跳过 AnimatedContent 切换，保证各数字槽位原地持久滚动；
    // 仅在结构突变时按最新锚点方向执行整行过渡，且直接读最新 parsed 避免旧帧冻结。
    val latestParsed = parsed
    val structureDirection = anchorDirection ?: lastAnchorDirectionRef.value
    val structureAlignment = when (horizontalArrangement) {
        Arrangement.Center -> Alignment.Center
        Arrangement.End -> Alignment.CenterEnd
        else -> Alignment.CenterStart
    }

    AnimatedContent(
        targetState = parsed.signature,
        transitionSpec = {
            tickerStructureTransition(
                direction = structureDirection,
                motionSpec = motionSpec,
            )
        },
        contentAlignment = structureAlignment,
        label = "${label}_structure",
        modifier = modifier.clearAndSetSemantics {
            this.text = AnnotatedString(text)
        },
    ) { targetSignature ->
        // 退场旧结构保留进入该签名时最近一次匹配的快照，确保交叉过渡期间旧文案不闪烁。
        val retainedFrameRef = remember(targetSignature) { FrameHolder(latestParsed) }
        val activeFrame = if (latestParsed.signature == targetSignature) {
            latestParsed
        } else {
            retainedFrameRef.value
        }
        if (latestParsed.signature == targetSignature) {
            SideEffect { retainedFrameRef.value = latestParsed }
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
            alignByBaseline = alignByBaseline,
            motionSpec = motionSpec,
            horizontalArrangement = horizontalArrangement,
            label = label,
        )
    }
}

// endregion

// region 2. 统一数字核与分段行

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
    alignByBaseline: Boolean,
    motionSpec: TickerMotionSpec,
    horizontalArrangement: Arrangement.Horizontal,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement,
    ) {
        var literalOrdinal = 0
        var numberOrdinal = 0
        segments.forEach { segment ->
            when (segment) {
                is TickerTextSegment.Literal -> {
                    val slotKey = literalOrdinal++
                    key("l_$slotKey") {
                        Text(
                            text = segment.text,
                            style = style,
                            color = color,
                            fontWeight = fontWeight,
                            maxLines = 1,
                            softWrap = false,
                            modifier = if (alignByBaseline) Modifier.alignByBaseline() else Modifier,
                        )
                    }
                }
                is TickerTextSegment.Number -> {
                    val slotKey = numberOrdinal++
                    key("n_$slotKey") {
                        val parts = segment.parts
                        val prevValRef = remember { DoubleHolder(parts.numericValue) }
                        val lastDirRef = remember { IntHolder(1) }
                        val segmentDirection = forcedDirection ?: resolveTickerDirection(
                            previousValue = prevValRef.value,
                            currentValue = parts.numericValue,
                            lastDirection = lastDirRef.value,
                        )
                        SideEffect {
                            prevValRef.value = parts.numericValue
                            lastDirRef.value = segmentDirection
                        }

                        TickerNumericRun(
                            parts = parts,
                            direction = segmentDirection,
                            style = numberStyle,
                            color = numberColor,
                            fontWeight = numberFontWeight,
                            tabularFigures = tabularFigures,
                            motionSpec = motionSpec,
                            exposeBaseline = alignByBaseline,
                            label = "${label}_num_$slotKey",
                            modifier = if (alignByBaseline) Modifier.alignByBaseline() else Modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TickerNumericRun(
    parts: TickerNumberParts,
    direction: Int,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    tabularFigures: Boolean,
    motionSpec: TickerMotionSpec,
    exposeBaseline: Boolean,
    label: String,
    modifier: Modifier = Modifier,
) {
    val resolvedStyle = remember(style, tabularFigures) {
        if (tabularFigures && style.fontFeatureSettings == null) {
            style.copy(fontFeatureSettings = TABULAR_FIGURES_FEATURE)
        } else {
            style
        }
    }
    val localTextStyle = LocalTextStyle.current
    val baselinePx = if (exposeBaseline) {
        val textMeasurer = rememberTextMeasurer()
        val measureStyle = remember(localTextStyle, resolvedStyle, fontWeight) {
            localTextStyle.merge(resolvedStyle).let { merged ->
                if (fontWeight != null) merged.copy(fontWeight = fontWeight) else merged
            }
        }
        remember(textMeasurer, measureStyle) {
            textMeasurer.measure(BASELINE_PROBE_CHAR, style = measureStyle).firstBaseline.roundToInt()
        }
    } else {
        null
    }

    val initialParts = remember { parts }
    val hasSeenSignRef = remember { BooleanHolder(initialParts.sign != null) }
    val peakIntCountRef = remember { IntHolder(initialParts.integerDigits.length) }
    val peakFracCountRef = remember { IntHolder(initialParts.fractionDigits?.length ?: 0) }
    val hasSeenFractionRef = remember { BooleanHolder(initialParts.fractionDigits != null) }

    val hasSeenSign = hasSeenSignRef.value || parts.sign != null
    val currentIntCount = parts.integerDigits.length
    val currentFracDigits = parts.fractionDigits
    val currentFracCount = currentFracDigits?.length ?: 0
    val peakIntCount = maxOf(peakIntCountRef.value, currentIntCount)
    val peakFracCount = maxOf(peakFracCountRef.value, currentFracCount)
    val hasSeenFraction = hasSeenFractionRef.value || currentFracDigits != null

    SideEffect {
        hasSeenSignRef.value = hasSeenSign
        peakIntCountRef.value = peakIntCount
        peakFracCountRef.value = peakFracCount
        hasSeenFractionRef.value = hasSeenFraction
    }

    val rowModifier = if (baselinePx != null) {
        modifier
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(
                    width = placeable.width,
                    height = placeable.height,
                    alignmentLines = mapOf(FirstBaseline to baselinePx),
                ) {
                    placeable.placeRelative(0, 0)
                }
            }
    } else {
        modifier.clipToBounds()
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowModifier,
    ) {
        if (hasSeenSign) {
            TickerSignSlot(
                sign = parts.sign,
                initialSign = initialParts.sign,
                direction = direction,
                style = resolvedStyle,
                color = color,
                fontWeight = fontWeight,
                motionSpec = motionSpec,
                label = "${label}_sign",
            )
        }

        // 整数位右对齐按位权（place = 0 为个位）分配稳定键，增减位数时低位不错位。
        for (place in (peakIntCount - 1) downTo 0) {
            key("i_$place") {
                val digit = if (place < currentIntCount) {
                    parts.integerDigits[currentIntCount - 1 - place]
                } else {
                    null
                }
                TickerDigitSlot(
                    digit = digit,
                    initialVisible = place < initialParts.integerDigits.length,
                    direction = direction,
                    expandEdge = Alignment.End,
                    tabularFigures = tabularFigures,
                    style = resolvedStyle,
                    color = color,
                    fontWeight = fontWeight,
                    motionSpec = motionSpec,
                    label = "${label}_int_$place",
                )
            }
        }

        if (hasSeenFraction) {
            TickerDecimalPointSlot(
                visible = currentFracDigits != null,
                initialVisible = initialParts.fractionDigits != null,
                direction = direction,
                style = resolvedStyle,
                color = color,
                fontWeight = fontWeight,
                motionSpec = motionSpec,
                label = "${label}_dot",
            )

            // 小数位左对齐按索引分配稳定键，精度增减（如 1.0 <-> 1.05）时十分位原地稳定。
            for (fracIndex in 0 until peakFracCount) {
                key("f_$fracIndex") {
                    val digit = if (currentFracDigits != null && fracIndex < currentFracCount) {
                        currentFracDigits[fracIndex]
                    } else {
                        null
                    }
                    TickerDigitSlot(
                        digit = digit,
                        initialVisible = fracIndex < (initialParts.fractionDigits?.length ?: 0),
                        direction = direction,
                        expandEdge = Alignment.Start,
                        tabularFigures = tabularFigures,
                        style = resolvedStyle,
                        color = color,
                        fontWeight = fontWeight,
                        motionSpec = motionSpec,
                        label = "${label}_frac_$fracIndex",
                    )
                }
            }
        }
    }
}

@Composable
private fun TickerSignSlot(
    sign: Char?,
    initialSign: Char?,
    direction: Int,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    motionSpec: TickerMotionSpec,
    label: String,
) {
    val visibleState = remember { MutableTransitionState(initialSign != null) }
    visibleState.targetState = sign != null

    val lastSignRef = remember { CharHolder(sign ?: initialSign ?: '-') }
    val displaySign = sign ?: lastSignRef.value
    if (sign != null) {
        SideEffect { lastSignRef.value = sign }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = tickerSlotEnter(direction, Alignment.End, motionSpec),
        exit = tickerSlotExit(direction, Alignment.End, motionSpec),
        label = "${label}_visibility",
    ) {
        AnimatedContent(
            targetState = displaySign,
            transitionSpec = {
                tickerDigitTransition(
                    direction = direction,
                    motionSpec = motionSpec,
                    animateSize = true,
                )
            },
            contentAlignment = Alignment.Center,
            label = label,
        ) { char ->
            Text(
                text = char.toString(),
                style = style,
                color = color,
                fontWeight = fontWeight,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun TickerDecimalPointSlot(
    visible: Boolean,
    initialVisible: Boolean,
    direction: Int,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    motionSpec: TickerMotionSpec,
    label: String,
) {
    val visibleState = remember { MutableTransitionState(initialVisible) }
    visibleState.targetState = visible

    AnimatedVisibility(
        visibleState = visibleState,
        enter = tickerSlotEnter(direction, Alignment.Start, motionSpec),
        exit = tickerSlotExit(direction, Alignment.Start, motionSpec),
        label = label,
    ) {
        Text(
            text = ".",
            style = style,
            color = color,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TickerDigitSlot(
    digit: Char?,
    initialVisible: Boolean,
    direction: Int,
    expandEdge: Alignment.Horizontal,
    tabularFigures: Boolean,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    motionSpec: TickerMotionSpec,
    label: String,
) {
    val visibleState = remember { MutableTransitionState(initialVisible) }
    visibleState.targetState = digit != null

    val lastDigitRef = remember { CharHolder(digit ?: '0') }
    val displayDigit = digit ?: lastDigitRef.value
    if (digit != null) {
        SideEffect { lastDigitRef.value = digit }
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = tickerSlotEnter(direction, expandEdge, motionSpec),
        exit = tickerSlotExit(direction, expandEdge, motionSpec),
        label = "${label}_visibility",
    ) {
        AnimatedContent(
            targetState = displayDigit,
            transitionSpec = {
                tickerDigitTransition(
                    direction = direction,
                    motionSpec = motionSpec,
                    animateSize = !tabularFigures,
                )
            },
            contentAlignment = Alignment.Center,
            label = label,
        ) { char ->
            Text(
                text = char.toString(),
                style = style,
                color = color,
                fontWeight = fontWeight,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

// endregion

// region 3. 过渡规格与词法解析

private fun tickerSlotEnter(
    direction: Int,
    expandEdge: Alignment.Horizontal,
    motionSpec: TickerMotionSpec,
) = expandHorizontally(
    animationSpec = motionSpec.sizeSpec,
    expandFrom = expandEdge,
) + slideInVertically(
    animationSpec = motionSpec.offsetSpec,
    initialOffsetY = { (it * motionSpec.slideFraction * direction).roundToInt() },
) + fadeIn(animationSpec = motionSpec.fadeSpec)

private fun tickerSlotExit(
    direction: Int,
    shrinkEdge: Alignment.Horizontal,
    motionSpec: TickerMotionSpec,
) = shrinkHorizontally(
    animationSpec = motionSpec.sizeSpec,
    shrinkTowards = shrinkEdge,
) + slideOutVertically(
    animationSpec = motionSpec.offsetSpec,
    targetOffsetY = { (-it * motionSpec.slideFraction * direction).roundToInt() },
) + fadeOut(animationSpec = motionSpec.fadeSpec)

private fun tickerDigitTransition(
    direction: Int,
    motionSpec: TickerMotionSpec,
    animateSize: Boolean,
): ContentTransform = ContentTransform(
    targetContentEnter = slideInVertically(
        animationSpec = motionSpec.offsetSpec,
        initialOffsetY = { (it * motionSpec.slideFraction * direction).roundToInt() },
    ) + fadeIn(animationSpec = motionSpec.fadeSpec),
    initialContentExit = slideOutVertically(
        animationSpec = motionSpec.offsetSpec,
        targetOffsetY = { (-it * motionSpec.slideFraction * direction).roundToInt() },
    ) + fadeOut(animationSpec = motionSpec.fadeSpec),
    sizeTransform = if (animateSize) {
        SizeTransform(
            clip = true,
            sizeAnimationSpec = { _, _ -> motionSpec.sizeSpec },
        )
    } else {
        null
    },
)

private fun tickerStructureTransition(
    direction: Int,
    motionSpec: TickerMotionSpec,
): ContentTransform = ContentTransform(
    targetContentEnter = slideInVertically(
        animationSpec = motionSpec.offsetSpec,
        initialOffsetY = { (it * STRUCTURE_SLIDE_FRACTION * direction).roundToInt() },
    ) + fadeIn(animationSpec = motionSpec.fadeSpec),
    initialContentExit = slideOutVertically(
        animationSpec = motionSpec.offsetSpec,
        targetOffsetY = { (-it * STRUCTURE_SLIDE_FRACTION * direction).roundToInt() },
    ) + fadeOut(animationSpec = motionSpec.fadeSpec),
    sizeTransform = SizeTransform(
        clip = false,
        sizeAnimationSpec = { _, _ -> motionSpec.sizeSpec },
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

private class LongHolder(var value: Long)
private class DoubleHolder(var value: Double)
private class NullableDoubleHolder(var value: Double?)
private class IntHolder(var value: Int)
private class CharHolder(var value: Char)
private class BooleanHolder(var value: Boolean)
private class FrameHolder(var value: TickerTextFrame)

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
                    motion = AperireTickerMotion.Snappy,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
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
