package com.dollchestra.aperire.ui.components.book

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import com.dollchestra.aperire.domain.book.BookTitleVolumeSuffix
import com.dollchestra.aperire.domain.book.splitTrailingVolumeSuffix
import kotlin.math.roundToInt

private const val ELLIPSIS_CHAR = '\u2026'
private const val NBSP_CHAR = '\u00A0'
private const val MIN_PRESERVED_BODY_CODE_POINTS = 2
private const val DANGLING_PREFIX_CHARS = "-–—_:：,，·~～（([【「『"

/**
 * 书名展示组件：常规书名直接走标准尾部截断；当 [preserveVolumeSuffix] 启用且书名末尾识别出卷号时，
 * 仅在超出 [maxLines] 发生溢出时保尾截断为 `主体… 卷号`，并在单次 Layout 内完成测量与绘制以避免二次重组闪烁。
 */
@Composable
internal fun BookTitleText(
    title: String,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    preserveVolumeSuffix: Boolean = true,
) {
    val volumeParts = remember(title, preserveVolumeSuffix) {
        if (preserveVolumeSuffix && maxLines >= 1) splitTrailingVolumeSuffix(title) else null
    }
    if (volumeParts == null) {
        Text(
            text = title,
            style = style,
            fontWeight = fontWeight,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        return
    }

    val textColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val mergedStyle = LocalTextStyle.current.merge(style).merge(
        fontWeight = fontWeight,
        color = textColor,
    )
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val layoutCache = remember { VolumeTitleLayoutCache() }

    Layout(
        modifier = modifier
            .semantics { this.text = AnnotatedString(title) }
            .drawBehind {
                layoutCache.layoutResult?.let { drawText(it) }
            },
        measurePolicy = { _, constraints ->
            val result = layoutCache.resolve(
                title = title,
                parts = volumeParts,
                style = mergedStyle,
                maxLines = maxLines,
                constraints = constraints,
                layoutDirection = layoutDirection,
                density = density,
                fontScale = fontScale,
                textMeasurer = textMeasurer,
            )
            val width = constraints.constrainWidth(result.size.width)
            val height = constraints.constrainHeight(result.size.height)
            layout(
                width = width,
                height = height,
                alignmentLines = mapOf(
                    FirstBaseline to result.firstBaseline.roundToInt(),
                    LastBaseline to result.lastBaseline.roundToInt(),
                ),
            ) {}
        },
    )
}

private data class VolumeTitleLayoutKey(
    val title: String,
    val style: TextStyle,
    val maxLines: Int,
    val maxWidth: Int,
    val maxHeight: Int,
    val layoutDirection: LayoutDirection,
    val density: Float,
    val fontScale: Float,
)

private class VolumeTitleLayoutCache {
    private var lastKey: VolumeTitleLayoutKey? = null
    var layoutResult: TextLayoutResult? = null
        private set

    fun resolve(
        title: String,
        parts: BookTitleVolumeSuffix,
        style: TextStyle,
        maxLines: Int,
        constraints: Constraints,
        layoutDirection: LayoutDirection,
        density: Float,
        fontScale: Float,
        textMeasurer: TextMeasurer,
    ): TextLayoutResult {
        val key = VolumeTitleLayoutKey(
            title = title,
            style = style,
            maxLines = maxLines,
            maxWidth = constraints.maxWidth,
            maxHeight = constraints.maxHeight,
            layoutDirection = layoutDirection,
            density = density,
            fontScale = fontScale,
        )
        val cached = layoutResult
        if (cached != null && lastKey == key) {
            return cached
        }

        val computed = measureVolumePreservingTitle(
            title = title,
            parts = parts,
            style = style,
            maxLines = maxLines,
            constraints = constraints,
            textMeasurer = textMeasurer,
        )
        lastKey = key
        layoutResult = computed
        return computed
    }
}

internal fun measureVolumePreservingTitle(
    title: String,
    parts: BookTitleVolumeSuffix,
    style: TextStyle,
    maxLines: Int,
    constraints: Constraints,
    textMeasurer: TextMeasurer,
): TextLayoutResult {
    val measureConstraints = constraints.copy(minWidth = 0, minHeight = 0)
    val fullResult = textMeasurer.measure(
        text = title,
        style = style,
        overflow = TextOverflow.Ellipsis,
        softWrap = true,
        maxLines = maxLines,
        constraints = measureConstraints,
    )
    if (!fullResult.hasVisualOverflow || measureConstraints.maxWidth <= 0) {
        return fullResult
    }

    val cutOffsets = collectCodePointEndOffsets(parts.body)
    if (cutOffsets.size < MIN_PRESERVED_BODY_CODE_POINTS) {
        return fullResult
    }

    val atomicSuffix = parts.suffix.replace(' ', NBSP_CHAR)
    val tail = if (parts.needsSpaceBeforeSuffix) {
        "$ELLIPSIS_CHAR$NBSP_CHAR$atomicSuffix"
    } else {
        "$ELLIPSIS_CHAR$atomicSuffix"
    }

    var low = MIN_PRESERVED_BODY_CODE_POINTS
    var high = cutOffsets.size
    var bestResult: TextLayoutResult? = null

    while (low <= high) {
        val mid = (low + high) ushr 1
        val candidatePrefix = parts.body
            .substring(0, cutOffsets[mid - 1])
            .trimEnd { it.isWhitespace() || it in DANGLING_PREFIX_CHARS }
        if (candidatePrefix.codePointCount(0, candidatePrefix.length) < MIN_PRESERVED_BODY_CODE_POINTS) {
            low = mid + 1
            continue
        }
        val candidateResult = textMeasurer.measure(
            text = candidatePrefix + tail,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = maxLines,
            constraints = measureConstraints,
        )
        if (!candidateResult.hasVisualOverflow) {
            bestResult = candidateResult
            low = mid + 1
        } else {
            high = mid - 1
        }
    }

    return bestResult ?: fullResult
}

private fun collectCodePointEndOffsets(text: String): IntArray {
    val count = text.codePointCount(0, text.length)
    val offsets = IntArray(count)
    var index = 0
    var pos = 0
    while (index < text.length) {
        index += Character.charCount(text.codePointAt(index))
        offsets[pos++] = index
    }
    return offsets
}
