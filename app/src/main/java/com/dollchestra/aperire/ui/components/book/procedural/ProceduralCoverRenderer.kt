package com.dollchestra.aperire.ui.components.book.procedural

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.components.book.VerticalGlyphMode
import com.dollchestra.aperire.ui.components.book.VerticalPresentationGlyph
import com.dollchestra.aperire.ui.components.book.isCjkBookTitle
import com.dollchestra.aperire.ui.components.book.planVerticalDaisanLayout
import com.dollchestra.aperire.ui.components.book.splitUnicodeGlyphs
import com.dollchestra.aperire.ui.components.book.toVerticalPresentationGlyph
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import kotlin.math.roundToInt

private const val REFERENCE_WIDTH_DP = 140f
private const val COMPACT_WIDTH_THRESHOLD_DP = 64f
private const val GRAIN_WIDTH_THRESHOLD_DP = 90f
private const val VERTICAL_CJK_MAX_GLYPHS = 10
private const val SPLIT_BAND_RATIO = 0.43f
private const val SPLIT_BAND_MAX_RATIO = 0.54f
private const val TITLE_SAFE_BOTTOM_RATIO = 0.42f
private const val PAPER_GRAIN_ALPHA = 0.05f

private val CJK_TITLE_TIERS_SP = floatArrayOf(12.2f, 10.4f, 9.0f, 7.8f)
private val LATIN_TITLE_TIERS_SP = floatArrayOf(14.8f, 12.8f, 11.0f, 9.4f)

private class MeasuredVerticalGlyph(
    val centerX: Float,
    val centerY: Float,
    val drawX: Float,
    val drawY: Float,
    val glyph: VerticalPresentationGlyph,
    val textResult: TextLayoutResult? = null,
)

private class MeasuredHorizontalTitleBlock(
    val primaryResult: TextLayoutResult,
    val subtitleResult: TextLayoutResult?,
    val subtitleGapPx: Float,
    val totalHeightPx: Float,
)

internal fun CacheDrawScope.drawEditorialProceduralCover(
    cleanTitle: String,
    author: String?,
    isCjk: Boolean,
    spec: ProceduralCoverSpec,
    textMeasurer: TextMeasurer,
): DrawResult {
    val drawBlock = buildEditorialProceduralCoverDrawer(
        size = size,
        density = this,
        cleanTitle = cleanTitle,
        author = author,
        isCjk = isCjk,
        spec = spec,
        textMeasurer = textMeasurer,
    )
    return onDrawBehind(drawBlock)
}

internal fun buildEditorialProceduralCoverDrawer(
    size: Size,
    density: Density,
    cleanTitle: String,
    author: String?,
    isCjk: Boolean,
    spec: ProceduralCoverSpec,
    textMeasurer: TextMeasurer,
): DrawScope.() -> Unit {
    val widthDp = size.width / density.density
    val scale = (widthDp / REFERENCE_WIDTH_DP).coerceAtLeast(0.25f)
    val titleParts = parseEditorialTitle(cleanTitle, isCjk)

    if (widthDp < COMPACT_WIDTH_THRESHOLD_DP) {
        return buildCompactEditorialCoverDrawer(
            size = size,
            density = density,
            titleParts = titleParts,
            isCjk = isCjk,
            scale = scale,
            palette = spec.palette,
            textMeasurer = textMeasurer,
        )
    }

    val cleanAuthor = author?.trim()?.takeIf { it.isNotEmpty() }
    val useVertical = isCjk &&
        titleParts.subtitle == null &&
        spec.composition != CoverComposition.SPLIT_BAND &&
        splitUnicodeGlyphs(titleParts.primaryTitle).count { it.isNotBlank() } <= VERTICAL_CJK_MAX_GLYPHS

    val scene = buildProceduralMotifScene(spec = spec, isVerticalLayout = useVertical)
    val sceneScaleX = size.width / COVER_CANVAS_W
    val sceneScaleY = size.height / COVER_CANVAS_H
    val showGrain = widthDp >= GRAIN_WIDTH_THRESHOLD_DP

    return if (useVertical) {
        buildVerticalEditorialCoverDrawer(
            size = size,
            density = density,
            titleParts = titleParts,
            cleanAuthor = cleanAuthor,
            scale = scale,
            palette = spec.palette,
            scene = scene,
            sceneScaleX = sceneScaleX,
            sceneScaleY = sceneScaleY,
            showGrain = showGrain,
            textMeasurer = textMeasurer,
        )
    } else {
        buildHorizontalEditorialCoverDrawer(
            size = size,
            density = density,
            titleParts = titleParts,
            cleanAuthor = cleanAuthor,
            isCjk = isCjk,
            scale = scale,
            spec = spec,
            scene = scene,
            sceneScaleX = sceneScaleX,
            sceneScaleY = sceneScaleY,
            showGrain = showGrain,
            textMeasurer = textMeasurer,
        )
    }
}

private fun buildCompactEditorialCoverDrawer(
    size: Size,
    density: Density,
    titleParts: EditorialTitleParts,
    isCjk: Boolean,
    scale: Float,
    palette: HumanistCoverPalette,
    textMeasurer: TextMeasurer,
): DrawScope.() -> Unit = with(density) {
    val padH = 5.dp.toPx()
    val padV = 6.dp.toPx()
    val accentW = (12.dp * scale.coerceAtLeast(0.45f)).toPx()
    val accentH = 2.dp.toPx()
    val accentColor = if (palette.isDark) palette.wash else palette.ink.copy(alpha = 0.72f)
    val fontSize = scaledSp(if (isCjk) 20f else 18f, scale)
    val maxWidth = (size.width - padH * 2f).roundToInt().coerceAtLeast(1)

    val volResult = titleParts.volumeTag?.let { vol ->
        textMeasurer.measure(
            text = vol,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = scaledSp(12f, scale),
                color = palette.ink.copy(alpha = 0.72f),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
    val titleResult = textMeasurer.measure(
        text = titleParts.primaryTitle,
        style = TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            fontSize = fontSize,
            lineHeight = fontSize * 1.18f,
            color = palette.ink,
        ),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        constraints = Constraints(maxWidth = maxWidth),
    )
    val headerBottom = padV + maxOf(accentH, volResult?.size?.height?.toFloat() ?: 0f) + 3.dp.toPx()
    val titleTop = Offset(padH, (size.height - padV - titleResult.size.height).coerceAtLeast(headerBottom))
    val accentCorner = CornerRadius(accentH * 0.5f)
    val volOffsetY = padV - 1.dp.toPx()

    return@with {
        drawRect(color = palette.background)
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(padH, padV),
            size = Size(accentW, accentH),
            cornerRadius = accentCorner,
        )
        volResult?.let { vol ->
            drawText(vol, topLeft = Offset((size.width - padH - vol.size.width).coerceAtLeast(padH), volOffsetY))
        }
        drawText(titleResult, topLeft = titleTop)
    }
}

private fun buildVerticalEditorialCoverDrawer(
    size: Size,
    density: Density,
    titleParts: EditorialTitleParts,
    cleanAuthor: String?,
    scale: Float,
    palette: HumanistCoverPalette,
    scene: HandInkScene,
    sceneScaleX: Float,
    sceneScaleY: Float,
    showGrain: Boolean,
    textMeasurer: TextMeasurer,
): DrawScope.() -> Unit = with(density) {
    val topMarginPx = 14.dp.toPx() * scale
    val endMarginPx = 13.dp.toPx() * scale
    val startMarginPx = 14.dp.toPx() * scale
    val maxTitleHeightDp = ((size.height / density.density) / scale) * 0.64f
    val layout = planVerticalDaisanLayout(
        title = titleParts.primaryTitle,
        maxDaisanWidthDp = 58f,
        maxDaisanHeightDp = maxTitleHeightDp.coerceAtLeast(56f),
    )

    val glyphSize = scaledSp(layout.glyphSizeDp * 1.06f, scale)
    val cellSizePx = layout.cellSizeDp.dp.toPx() * scale * 1.04f
    val glyphGapPx = layout.glyphGapDp.dp.toPx() * scale
    val colGapPx = layout.colGapDp.dp.toPx() * scale
    val numCols = layout.columns.size.coerceAtLeast(1)
    val titleBlockWidthPx = numCols * cellSizePx + (numCols - 1) * colGapPx
    val titleLeftPx = size.width - endMarginPx - titleBlockWidthPx

    val glyphStyle = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = glyphSize,
        color = palette.ink,
        textAlign = TextAlign.Center,
    )
    val measuredTitle = measureVerticalColumns(
        columns = layout.columns,
        startX = titleLeftPx,
        startY = topMarginPx,
        cellSizePx = cellSizePx,
        glyphGapPx = glyphGapPx,
        colGapPx = colGapPx,
        glyphStyle = glyphStyle,
        textMeasurer = textMeasurer,
    )

    val authorGlyphSize = scaledSp(7.4f, scale)
    val authorCellPx = 9.0.dp.toPx() * scale
    val authorGapPx = 1.4.dp.toPx() * scale
    val authorGapFromTitlePx = 5.dp.toPx() * scale
    val measuredAuthor = if (cleanAuthor != null) {
        val authorGlyphs = splitUnicodeGlyphs(cleanAuthor)
            .filterNot { it.isBlank() }
            .take(10)
            .map(::toVerticalPresentationGlyph)
        val authorX = titleLeftPx - authorGapFromTitlePx - authorCellPx
        measureVerticalColumns(
            columns = listOf(authorGlyphs),
            startX = authorX,
            startY = topMarginPx + 2.dp.toPx() * scale,
            cellSizePx = authorCellPx,
            glyphGapPx = authorGapPx,
            colGapPx = 0f,
            glyphStyle = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Normal,
                fontSize = authorGlyphSize,
                color = palette.ink.copy(alpha = 0.68f),
                textAlign = TextAlign.Center,
            ),
            textMeasurer = textMeasurer,
        )
    } else {
        emptyList()
    }

    val volumeResult = titleParts.volumeTag?.let { vol ->
        textMeasurer.measure(
            text = vol,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = scaledSp(6.5f, scale),
                letterSpacing = scaledSp(0.5f, scale),
                color = palette.ink.copy(alpha = 0.62f),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }

    val ruleGapPx = if (measuredAuthor.isNotEmpty()) {
        authorGapFromTitlePx + authorCellPx + 4.5.dp.toPx() * scale
    } else {
        5.5.dp.toPx() * scale
    }
    val ruleX = titleLeftPx - ruleGapPx
    val ruleTop = topMarginPx + 2.dp.toPx() * scale
    val ruleHeight = 44.dp.toPx() * scale
    val ruleWidth = (0.75.dp * scale).toPx().coerceAtLeast(1f)
    val volOffsetY = topMarginPx + 1.dp.toPx() * scale

    return@with {
        drawRect(color = palette.background)
        scene.draw(this, sceneScaleX, sceneScaleY)
        volumeResult?.let { vol ->
            drawText(vol, topLeft = Offset(startMarginPx, volOffsetY))
        }
        drawLine(
            color = palette.rule,
            start = Offset(ruleX, ruleTop),
            end = Offset(ruleX, ruleTop + ruleHeight),
            strokeWidth = ruleWidth,
        )
        drawMeasuredVerticalGlyphs(measuredTitle, cellSizePx, palette.ink)
        if (measuredAuthor.isNotEmpty()) {
            drawMeasuredVerticalGlyphs(measuredAuthor, authorCellPx, palette.ink.copy(alpha = 0.68f))
        }
        if (showGrain) {
            drawRect(brush = PaperGrainTexture.brush, alpha = PAPER_GRAIN_ALPHA)
        }
    }
}

private fun buildHorizontalEditorialCoverDrawer(
    size: Size,
    density: Density,
    titleParts: EditorialTitleParts,
    cleanAuthor: String?,
    isCjk: Boolean,
    scale: Float,
    spec: ProceduralCoverSpec,
    scene: HandInkScene,
    sceneScaleX: Float,
    sceneScaleY: Float,
    showGrain: Boolean,
    textMeasurer: TextMeasurer,
): DrawScope.() -> Unit = with(density) {
    val palette = spec.palette
    val isSplit = spec.composition == CoverComposition.SPLIT_BAND
    val topBg = if (isSplit) palette.splitTopBackground else palette.background
    val titleInk = if (isSplit) palette.splitTopInk else palette.ink
    val ruleColor = if (isSplit) palette.splitTopRule else palette.rule

    val padStart = 14.dp.toPx() * scale
    val padEnd = 12.dp.toPx() * scale
    val padTop = 12.dp.toPx() * scale
    val ruleStrokePx = (0.75.dp * scale).toPx().coerceAtLeast(1f)
    val contentMaxWidth = (size.width - padStart - padEnd).roundToInt().coerceAtLeast(1)

    val (authorResult, volumeResult) = measureHorizontalHeader(
        density = density,
        volumeTag = titleParts.volumeTag,
        cleanAuthor = cleanAuthor,
        isCjk = isCjk,
        scale = scale,
        titleInk = titleInk,
        contentMaxWidth = contentMaxWidth,
        textMeasurer = textMeasurer,
    )

    val headerRowHeight = maxOf(authorResult?.size?.height ?: 0, volumeResult?.size?.height ?: 0).toFloat()
    val ruleY = if (headerRowHeight > 0f) padTop + headerRowHeight + 4.5.dp.toPx() * scale else padTop
    val titleY = ruleY + 6.5.dp.toPx() * scale
    val maxTitleHeightPx = (size.height * 0.35f).coerceAtLeast(24.dp.toPx() * scale)

    val titleBlock = measureAdaptiveHorizontalTitle(
        density = density,
        titleParts = titleParts,
        isCjk = isCjk,
        scale = scale,
        titleInk = titleInk,
        maxWidthPx = contentMaxWidth,
        maxBlockHeightPx = maxTitleHeightPx,
        textMeasurer = textMeasurer,
    )

    val titleBottomY = titleY + titleBlock.totalHeightPx
    val splitY = if (isSplit) {
        maxOf(size.height * SPLIT_BAND_RATIO, titleBottomY + 9.dp.toPx() * scale)
            .coerceAtMost(size.height * SPLIT_BAND_MAX_RATIO)
    } else {
        0f
    }

    val overflowRatio = ((titleBottomY - size.height * TITLE_SAFE_BOTTOM_RATIO) / size.height).coerceIn(0f, 0.14f)
    val motifScale = 1f - overflowRatio * 1.15f
    val motifOffsetY = overflowRatio * COVER_CANVAS_H * 0.42f

    return@with {
        drawRect(color = palette.background)
        if (isSplit) {
            drawRect(color = topBg, topLeft = Offset.Zero, size = Size(size.width, splitY))
            drawLine(
                color = palette.rule,
                start = Offset(0f, splitY),
                end = Offset(size.width, splitY),
                strokeWidth = ruleStrokePx,
            )
        }
        scene.draw(this, sceneScaleX, sceneScaleY, motifScale = motifScale, offsetYCanvas = motifOffsetY)

        authorResult?.let { drawText(it, topLeft = Offset(padStart, padTop)) }
        volumeResult?.let { vol ->
            drawText(vol, topLeft = Offset(size.width - padEnd - vol.size.width, padTop))
        }
        drawLine(
            color = ruleColor,
            start = Offset(padStart, ruleY),
            end = Offset(size.width - padEnd, ruleY),
            strokeWidth = ruleStrokePx,
        )
        drawText(titleBlock.primaryResult, topLeft = Offset(padStart, titleY))
        titleBlock.subtitleResult?.let { sub ->
            val subY = titleY + titleBlock.primaryResult.size.height + titleBlock.subtitleGapPx
            drawText(sub, topLeft = Offset(padStart, subY))
        }
        if (showGrain) {
            drawRect(brush = PaperGrainTexture.brush, alpha = PAPER_GRAIN_ALPHA)
        }
    }
}

@Suppress("LongParameterList")
private fun measureHorizontalHeader(
    density: Density,
    volumeTag: String?,
    cleanAuthor: String?,
    isCjk: Boolean,
    scale: Float,
    titleInk: Color,
    contentMaxWidth: Int,
    textMeasurer: TextMeasurer,
): Pair<TextLayoutResult?, TextLayoutResult?> = with(density) {
    val volumeResult = volumeTag?.let { vol ->
        textMeasurer.measure(
            text = vol,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                fontSize = scaledSp(6.3f, scale),
                letterSpacing = scaledSp(0.55f, scale),
                color = titleInk.copy(alpha = 0.78f),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
    val authorAvailableWidth = if (volumeResult != null) {
        (contentMaxWidth - volumeResult.size.width - (8.dp * scale).toPx().roundToInt()).coerceAtLeast(1)
    } else {
        contentMaxWidth
    }
    val authorResult = cleanAuthor?.takeIf { authorAvailableWidth > (24.dp * scale).toPx() }?.let { authorText ->
        textMeasurer.measure(
            text = if (isCjk) authorText else authorText.uppercase(),
            style = TextStyle(
                fontFamily = if (isCjk) FontFamily.Serif else FontFamily.Monospace,
                fontWeight = FontWeight.Normal,
                fontSize = scaledSp(if (isCjk) 7.2f else 6.1f, scale),
                letterSpacing = scaledSp(if (isCjk) 0.45f else 0.65f, scale),
                color = titleInk.copy(alpha = 0.64f),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = authorAvailableWidth),
        )
    }
    authorResult to volumeResult
}

private fun measureAdaptiveHorizontalTitle(
    density: Density,
    titleParts: EditorialTitleParts,
    isCjk: Boolean,
    scale: Float,
    titleInk: Color,
    maxWidthPx: Int,
    maxBlockHeightPx: Float,
    textMeasurer: TextMeasurer,
): MeasuredHorizontalTitleBlock = with(density) {
    val tiers = if (isCjk) CJK_TITLE_TIERS_SP else LATIN_TITLE_TIERS_SP
    val subGapPx = 3.2.dp.toPx() * scale
    val hasSubtitle = !titleParts.subtitle.isNullOrBlank()
    val primaryMaxLines = if (hasSubtitle) 3 else 5
    val subMaxLines = 2
    val lineHeightFactor = if (isCjk) 1.24f else 1.14f

    var fallback: MeasuredHorizontalTitleBlock? = null
    for (tierSp in tiers) {
        val primarySize = scaledSp(tierSp, scale)
        val primaryResult = textMeasurer.measure(
            text = titleParts.primaryTitle,
            style = TextStyle(
                fontFamily = FontFamily.Serif,
                fontWeight = if (isCjk) FontWeight.Medium else FontWeight.Normal,
                fontSize = primarySize,
                lineHeight = primarySize * lineHeightFactor,
                color = titleInk,
            ),
            maxLines = primaryMaxLines,
            overflow = TextOverflow.Ellipsis,
            constraints = Constraints(maxWidth = maxWidthPx),
        )
        val subtitleResult = titleParts.subtitle?.let { subText ->
            val subSize = scaledSp((tierSp * 0.78f).coerceAtLeast(7.0f), scale)
            textMeasurer.measure(
                text = subText,
                style = TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Normal,
                    fontSize = subSize,
                    lineHeight = subSize * 1.22f,
                    color = titleInk.copy(alpha = 0.72f),
                ),
                maxLines = subMaxLines,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = maxWidthPx),
            )
        }
        val totalHeight = primaryResult.size.height.toFloat() +
            if (subtitleResult != null) subGapPx + subtitleResult.size.height.toFloat() else 0f
        val block = MeasuredHorizontalTitleBlock(
            primaryResult = primaryResult,
            subtitleResult = subtitleResult,
            subtitleGapPx = subGapPx,
            totalHeightPx = totalHeight,
        )
        fallback = block
        val fitsHeight = totalHeight <= maxBlockHeightPx
        val clipped = primaryResult.hasVisualOverflow || (subtitleResult?.hasVisualOverflow == true)
        if (fitsHeight && !clipped) {
            return@with block
        }
    }
    return@with fallback!!
}

private fun measureVerticalColumns(
    columns: List<List<VerticalPresentationGlyph>>,
    startX: Float,
    startY: Float,
    cellSizePx: Float,
    glyphGapPx: Float,
    colGapPx: Float,
    glyphStyle: TextStyle,
    textMeasurer: TextMeasurer,
): List<MeasuredVerticalGlyph> {
    val cache = HashMap<String, TextLayoutResult>(16)
    val result = ArrayList<MeasuredVerticalGlyph>(16)
    var visualCol = 0
    for (colIndex in columns.lastIndex downTo 0) {
        val colLeft = startX + visualCol * (cellSizePx + colGapPx)
        val colGlyphs = columns[colIndex]
        for (rowIndex in colGlyphs.indices) {
            val glyph = colGlyphs[rowIndex]
            val cellTop = startY + rowIndex * (cellSizePx + glyphGapPx)
            val centerX = colLeft + cellSizePx * 0.5f
            val centerY = cellTop + cellSizePx * 0.5f
            val layoutResult = if (
                glyph.mode != VerticalGlyphMode.VerticalColon &&
                glyph.mode != VerticalGlyphMode.VerticalSemicolon
            ) {
                cache.getOrPut(glyph.text) {
                    textMeasurer.measure(
                        text = glyph.text,
                        style = glyphStyle,
                        softWrap = false,
                        maxLines = 1,
                    )
                }
            } else {
                null
            }
            val drawX: Float
            val drawY: Float
            when (glyph.mode) {
                VerticalGlyphMode.UpperRightOffset -> {
                    drawX = centerX - (layoutResult?.size?.width ?: 0) * 0.5f + cellSizePx * 0.20f
                    drawY = centerY - (layoutResult?.size?.height ?: 0) * 0.5f - cellSizePx * 0.22f
                }
                VerticalGlyphMode.Rotate90, VerticalGlyphMode.Upright -> {
                    drawX = centerX - (layoutResult?.size?.width ?: 0) * 0.5f
                    drawY = centerY - (layoutResult?.size?.height ?: 0) * 0.5f
                }
                else -> {
                    drawX = centerX
                    drawY = centerY
                }
            }
            result.add(MeasuredVerticalGlyph(centerX, centerY, drawX, drawY, glyph, layoutResult))
        }
        visualCol++
    }
    return result
}

private fun DrawScope.drawMeasuredVerticalGlyphs(
    glyphs: List<MeasuredVerticalGlyph>,
    cellSizePx: Float,
    inkColor: Color,
) {
    val punctRadius = cellSizePx * 0.085f
    val punctDy = cellSizePx * 0.16f
    for (item in glyphs) {
        when (item.glyph.mode) {
            VerticalGlyphMode.VerticalColon -> {
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, item.centerY - punctDy))
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, item.centerY + punctDy))
            }
            VerticalGlyphMode.VerticalSemicolon -> {
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, item.centerY - punctDy))
                val lowerY = item.centerY + punctDy * 0.85f
                drawCircle(color = inkColor, radius = punctRadius, center = Offset(item.centerX, lowerY))
                drawLine(
                    color = inkColor,
                    start = Offset(item.centerX + punctRadius * 0.35f, lowerY),
                    end = Offset(item.centerX - punctRadius * 0.9f, lowerY + punctRadius * 1.9f),
                    strokeWidth = punctRadius * 1.15f,
                    cap = StrokeCap.Round,
                )
            }
            VerticalGlyphMode.Rotate90 -> {
                item.textResult?.let { res ->
                    withTransform({ rotate(90f, pivot = Offset(item.centerX, item.centerY)) }) {
                        drawText(res, topLeft = Offset(item.drawX, item.drawY))
                    }
                }
            }
            VerticalGlyphMode.UpperRightOffset, VerticalGlyphMode.Upright -> {
                item.textResult?.let { res ->
                    drawText(res, topLeft = Offset(item.drawX, item.drawY))
                }
            }
        }
    }
}

private fun Density.scaledSp(refDp: Float, scale: Float) = (refDp * scale).dp.toSp()

@Preview(
    name = "ProceduralCoverGallery",
    showBackground = true,
    backgroundColor = 0xFFF5F2EB,
    widthDp = 420,
    heightDp = 760,
)
@Composable
private fun ProceduralCoverGalleryPreview() {
    val samples = listOf(
        "浮生六记" to "沈复",
        "The Design of Everyday Things" to "Don Norman",
        "枕草子" to "清少納言",
        "陶庵梦忆" to "张岱",
        "Thinking, Fast and Slow" to "Daniel Kahneman",
        "羅生門" to "芥川龍之介",
        "山海经·选" to null,
        "Meditations" to "Marcus Aurelius",
        "人类群星闪耀时：十四个历史瞬间" to "茨威格",
    )
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)
    val coverShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 9.dp, bottomEnd = 9.dp)

    Column(
        modifier = Modifier
            .background(Color(0xFFF5F2EB))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        samples.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { (title, author) ->
                    val spec = resolveProceduralCoverSpec(title, isDarkSurface = false)
                    val isCjk = isCjkBookTitle(title)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(BUNKOBON_ASPECT_RATIO)
                            .clip(coverShape),
                    ) {
                        Spacer(
                            modifier = Modifier
                                .matchParentSize()
                                .drawWithCache {
                                    drawEditorialProceduralCover(
                                        cleanTitle = title,
                                        author = author,
                                        isCjk = isCjk,
                                        spec = spec,
                                        textMeasurer = textMeasurer,
                                    )
                                },
                        )
                    }
                }
            }
        }
    }
}

@Preview(
    name = "LightNovelLongTitlePreview",
    showBackground = true,
    backgroundColor = 0xFFF5F2EB,
    widthDp = 420,
    heightDp = 520,
)
@Composable
private fun LightNovelLongTitlePreview() {
    val samples = listOf(
        "关于我在无意间被隔壁的天使变成废柴这件事（第10卷）" to "佐伯さん",
        "无职转生～到了异世界就拿出真本事～ 第18卷" to "理不尽な孫の手",
        "在地下城寻求邂逅是否搞错了什么 外传 剑姬神圣谭 12" to "大森藤ノ",
        "Re：从零开始的异世界生活（第36卷）" to "長月達平",
        "关于我在异世界开了一家安静的旧书店并顺手拯救世界这件事（下）" to null,
        "That Time I Got Reincarnated as a Slime: Tempest Chronicle Vol. 14" to "Fuse",
    )
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)
    val coverShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 9.dp, bottomEnd = 9.dp)

    Column(
        modifier = Modifier
            .background(Color(0xFFF5F2EB))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        samples.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { (title, author) ->
                    val spec = resolveProceduralCoverSpec(title, isDarkSurface = false)
                    val isCjk = isCjkBookTitle(title)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(BUNKOBON_ASPECT_RATIO)
                            .clip(coverShape),
                    ) {
                        Spacer(
                            modifier = Modifier
                                .matchParentSize()
                                .drawWithCache {
                                    drawEditorialProceduralCover(
                                        cleanTitle = title,
                                        author = author,
                                        isCjk = isCjk,
                                        spec = spec,
                                        textMeasurer = textMeasurer,
                                    )
                                },
                        )
                    }
                }
            }
        }
    }
}
