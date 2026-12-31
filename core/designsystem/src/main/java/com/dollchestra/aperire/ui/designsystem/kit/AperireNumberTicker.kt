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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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

    val latestParsed = parsed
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
        // 退场旧结构保留离开该签名时最近一帧快照，防止交叉过渡期间旧文案突变为新结构内容。
        val retainedFrame = remember(targetSignature) { Ref(latestParsed) }
        val activeFrame = if (latestParsed.signature == targetSignature) latestParsed else retainedFrame.value
        if (latestParsed.signature == targetSignature) {
            SideEffect { retainedFrame.value = latestParsed }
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

// region 2. 分段行与零重排机械滚轮节点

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
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val localTextStyle = LocalTextStyle.current
    val literalMeasureStyle = remember(localTextStyle, style, fontWeight) {
        val merged = localTextStyle.merge(style)
        if (fontWeight != null) merged.copy(fontWeight = fontWeight) else merged
    }
    val literalAdvances = remember(segments, literalMeasureStyle, textMeasurer) {
        segments.map { segment ->
            if (segment is TickerTextSegment.Literal) {
                textMeasurer.measure(segment.text, literalMeasureStyle, maxLines = 1, softWrap = false).inlineAdvancePx
            } else {
                0f
            }
        }
    }

    Layout(
        content = {
            var literalOrdinal = 0
            var numberOrdinal = 0
            segments.forEach { segment ->
                when (segment) {
                    is TickerTextSegment.Literal -> key("l_${literalOrdinal++}") {
                        Text(
                            text = segment.text,
                            style = style,
                            color = color,
                            fontWeight = fontWeight,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    is TickerTextSegment.Number -> key("n_${numberOrdinal++}") {
                        val parts = segment.parts
                        val tracker = remember { DoubleDirectionTracker(parts.numericValue) }
                        val segmentDirection = forcedDirection ?: tracker.peek(parts.numericValue)
                        SideEffect { tracker.commit(parts.numericValue, segmentDirection) }

                        TickerNumericRun(
                            parts = parts,
                            direction = segmentDirection,
                            style = numberStyle,
                            color = numberColor,
                            fontWeight = numberFontWeight,
                            tabularFigures = tabularFigures,
                            motionSpec = motionSpec,
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val advances = placeables.mapIndexed { index, placeable ->
            (if (segments[index] is TickerTextSegment.Literal) literalAdvances[index] else placeable.width.toFloat())
        }
        val spacingTotal = advances.sum()
        val targetWidth = spacingTotal.roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
        val maxBaseline = placeables.maxOf { placeable ->
            val baseline = placeable[FirstBaseline]
            if (baseline != AlignmentLine.Unspecified) baseline else 0
        }
        val placeYs = placeables.map { placeable ->
            val baseline = placeable[FirstBaseline]
            if (baseline != AlignmentLine.Unspecified) maxBaseline - baseline else 0
        }
        val maxBottom = placeables.indices.maxOf { index -> placeYs[index] + placeables[index].height }
        val targetHeight = maxOf(maxBaseline, maxBottom).coerceIn(constraints.minHeight, constraints.maxHeight)

        // 以各段逻辑推进宽度而非含尾字距的 Placeable.width 作为排布槽宽，消除接缝重复 letterSpacing。
        val advancesRounded = IntArray(advances.size)
        var remainder = 0f
        for (index in advances.indices) {
            val exact = advances[index] + remainder
            val rounded = exact.roundToInt()
            advancesRounded[index] = rounded
            remainder = exact - rounded
        }
        val placeXs = IntArray(advancesRounded.size)
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val isEndAligned = (horizontalArrangement == Arrangement.End && !isRtl) ||
            (horizontalArrangement == Arrangement.Start && isRtl)
        val isCenterAligned = horizontalArrangement == Arrangement.Center
        val contentWidth = advancesRounded.sum()
        val leadingFree = (targetWidth - contentWidth).coerceAtLeast(0)
        var cursorX = when {
            isEndAligned -> targetWidth
            isCenterAligned -> targetWidth - leadingFree / 2
            else -> leadingFree
        }
        val step = if (isEndAligned) -1 else 1
        for (index in placeables.indices) {
            if (step > 0) {
                placeXs[index] = cursorX
                cursorX += advancesRounded[index]
            } else {
                cursorX -= advancesRounded[index]
                placeXs[index] = cursorX
            }
        }
        layout(width = targetWidth, height = targetHeight) {
            placeables.forEachIndexed { index, placeable ->
                placeable.place(x = placeXs[index], y = placeYs[index])
            }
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

    // 剥离颜色后再测量字形图集，颜色动画仅在 Draw 阶段覆盖着色，零重测开销。
    val measureStyle = remember(localTextStyle, style, fontWeight, tabularFigures) {
        val merged = localTextStyle.merge(style)
        val withWeight = if (fontWeight != null) merged.copy(fontWeight = fontWeight) else merged
        val withFeatures = if (tabularFigures && withWeight.fontFeatureSettings == null) {
            withWeight.copy(fontFeatureSettings = TABULAR_FIGURES_FEATURE)
        } else {
            withWeight
        }
        withFeatures.copy(color = Color.Unspecified)
    }
    val atlas = remember(textMeasurer, measureStyle) {
        buildTickerGlyphAtlas(textMeasurer, measureStyle)
    }
    val resolvedColor = color.takeOrElse {
        style.color.takeOrElse { localTextStyle.color.takeOrElse { localContentColor } }
    }

    val scope = rememberCoroutineScope()
    val runController = controller ?: remember { TickerRunController(parts) }

    SideEffect {
        runController.syncTo(parts, direction, motionSpec, scope)
    }

    Layout(
        modifier = modifier.drawBehind {
            clipRect {
                runController.draw(this, atlas, resolvedColor, tabularFigures)
            }
        },
    ) { _, constraints ->
        val width = runController
            .measureWidthPx(atlas, tabularFigures)
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = atlas.lineHeightPx.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width = width, height = height, alignmentLines = atlas.baselineAlignmentLines) {}
    }
}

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

    fun measureWidthPx(atlas: TickerGlyphAtlas, tabularFigures: Boolean): Int {
        @Suppress("UNUSED_VARIABLE")
        val structureVersion = slotStructureVersion
        var total = signSlot.measureWidthPx(atlas)
        for (place in intSlots.lastIndex downTo 0) {
            total += intSlots[place].measureWidthPx(atlas, tabularFigures)
        }
        total += dotSlot.measureWidthPx(atlas)
        for (index in fracSlots.indices) {
            total += fracSlots[index].measureWidthPx(atlas, tabularFigures)
        }
        return total.roundToInt()
    }

    fun draw(
        scope: DrawScope,
        atlas: TickerGlyphAtlas,
        color: Color,
        tabularFigures: Boolean,
    ) {
        @Suppress("UNUSED_VARIABLE")
        val structureVersion = slotStructureVersion
        val stepHeight = atlas.lineHeightPx.toFloat()
        var x = 0f
        x += signSlot.draw(scope, atlas, color, x, stepHeight)
        for (place in intSlots.lastIndex downTo 0) {
            x += intSlots[place].draw(scope, atlas, color, x, stepHeight, tabularFigures, alignRightOnResize = true)
        }
        x += dotSlot.draw(scope, atlas, color, x, stepHeight)
        for (index in fracSlots.indices) {
            x += fracSlots[index].draw(scope, atlas, color, x, stepHeight, tabularFigures, alignRightOnResize = false)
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
        return fullSlotWidth(atlas, tabularFigures, wheelAnim.value) * presence
    }

    fun draw(
        scope: DrawScope,
        atlas: TickerGlyphAtlas,
        color: Color,
        xStart: Float,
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

        val fullWidth = if (tabularFigures) {
            atlas.tabularDigitAdvancePx
        } else {
            lerp(topGlyph.inlineAdvancePx, bottomGlyph.inlineAdvancePx, fraction)
        }
        val slotWidth = fullWidth * presence
        val isResizing = presence < 1f - PRESENCE_EPSILON
        val presenceOffsetY = if (isResizing) presenceSlideOffsetY(presence, isTargetVisible, presenceDirection, stepHeight) else 0f
        val presenceAlpha = if (isResizing) drumGlyphAlpha(1f - presence) else 1f
        val cellLeft = if (isResizing && alignRightOnResize) xStart + slotWidth - fullWidth else xStart

        scope.drawClippedSlot(xStart, slotWidth, stepHeight, clip = isResizing) {
            drawGlyph(
                glyph = topGlyph,
                color = color,
                alpha = drumGlyphAlpha(fraction) * presenceAlpha,
                x = cellLeft,
                y = -fraction * stepHeight + presenceOffsetY,
            )
            if (fraction > PRESENCE_EPSILON) {
                drawGlyph(
                    glyph = bottomGlyph,
                    color = color,
                    alpha = drumGlyphAlpha(1f - fraction) * presenceAlpha,
                    x = cellLeft,
                    y = (1f - fraction) * stepHeight + presenceOffsetY,
                )
            }
        }
        return slotWidth
    }

    private fun fullSlotWidth(atlas: TickerGlyphAtlas, tabularFigures: Boolean, wheelPos: Float): Float {
        if (tabularFigures) return atlas.tabularDigitAdvancePx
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
        stepHeight: Float,
    ): Float {
        val presence = presenceAnim.value
        if (presence <= PRESENCE_EPSILON) return 0f

        val activeGlyph = atlas.symbolGlyph(activeChar)
        val fullWidth = activeGlyph.inlineAdvancePx
        val slotWidth = fullWidth * presence
        val isResizing = presence < 1f - PRESENCE_EPSILON
        val presenceOffsetY = if (isResizing) presenceSlideOffsetY(presence, isTargetVisible, slideDirection, stepHeight) else 0f
        val presenceAlpha = if (isResizing) drumGlyphAlpha(1f - presence) else 1f
        val cellLeft = if (isResizing && alignRightOnResize) xStart + slotWidth - fullWidth else xStart

        scope.drawClippedSlot(xStart, slotWidth, stepHeight, clip = isResizing) {
            val flip = flipAnim.value
            if (flip < 1f - PRESENCE_EPSILON) {
                val prevGlyph = atlas.symbolGlyph(previousChar)
                drawGlyph(
                    glyph = prevGlyph,
                    color = color,
                    alpha = drumGlyphAlpha(flip) * presenceAlpha,
                    x = cellLeft,
                    y = -flip * stepHeight * slideDirection + presenceOffsetY,
                )
                drawGlyph(
                    glyph = activeGlyph,
                    color = color,
                    alpha = drumGlyphAlpha(1f - flip) * presenceAlpha,
                    x = cellLeft,
                    y = (1f - flip) * stepHeight * slideDirection + presenceOffsetY,
                )
            } else {
                drawGlyph(activeGlyph, color, presenceAlpha, cellLeft, presenceOffsetY)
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
    val baselineAlignmentLines: Map<AlignmentLine, Int> = mapOf(FirstBaseline to firstBaselinePx)

    fun symbolGlyph(symbol: Char): TextLayoutResult = when (symbol) {
        '+' -> plus
        '.' -> dot
        else -> minus
    }
}

// TextLayoutResult.size.width 末尾包含一个额外 letterSpacing 配额，getBoundingBox(lastIndex).right 才是逻辑推进终点。
private val TextLayoutResult.inlineAdvancePx: Float
    get() = if (layoutInput.text.isEmpty()) 0f else getBoundingBox(layoutInput.text.lastIndex).right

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

/**
 * 计算连续机械滚轮的下一次展开目标位：
 * - 单向同向推进保留模 10 连续惯性，绝不重置到窗口边界；
 * - 方向反转时立刻将目标模 10 折返至当前视觉位置对应侧，消除“先正转再倒转”滞后；
 * - 超高速拖动时以 [MAX_DRUM_LEAD] 封顶剩余圈数，松手后迅速利落落位且不急刹。
 */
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

/** 柱面余弦柔和衰减：数字经过视窗中心时保持高清晰度，仅在上下边缘自然隐没。 */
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
    slotWidth: Float,
    stepHeight: Float,
    clip: Boolean,
    block: DrawScope.() -> Unit,
) {
    if (clip) {
        clipRect(left = xStart, top = 0f, right = xStart + slotWidth, bottom = stepHeight, block = block)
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
