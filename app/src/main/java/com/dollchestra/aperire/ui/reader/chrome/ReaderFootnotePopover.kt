package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.FootnoteAnchorMath
import com.dollchestra.aperire.domain.reader.ReaderOutboundEvent
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.reader.LocalReadingColors
import com.dollchestra.aperire.ui.reader.ReadingColors
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import com.dollchestra.aperire.ui.reader.resolveReaderFontFamily
import com.materialkolor.ktx.toHct
import com.materialkolor.palettes.TonalPalette
import kotlin.math.min
import kotlin.math.roundToInt

private val POPOVER_CORNER_RADIUS = 18.dp
private val POPOVER_CARET_WIDTH = 14.dp
private val POPOVER_CARET_HEIGHT = 7.dp
private val POPOVER_CARET_BASE_BLEND = 2.dp
private val POPOVER_CARET_EDGE_BUFFER = 4.dp
private val POPOVER_ANCHOR_GAP = 4.dp
private val POPOVER_MIN_WIDTH = 220.dp
private val POPOVER_MAX_WIDTH = 380.dp
private val POPOVER_HORIZONTAL_MARGIN = 16.dp
private val POPOVER_VERTICAL_MARGIN = 12.dp
private val POPOVER_MIN_BODY_CAP = 140.dp
private val POPOVER_BORDER_WIDTH = 0.75.dp
private val POPOVER_SCROLL_FADE_HEIGHT = 20.dp
private const val POPOVER_MAX_HEIGHT_FRACTION = 0.42f
private const val MIN_FOOTNOTE_FONT_SIZE_SP = 14.5f
private const val MAX_FOOTNOTE_FONT_SIZE_SP = 18.5f
private const val FOOTNOTE_LINE_HEIGHT_MULTIPLIER = 1.62f
private const val LIGHT_PAPER_SURFACE_LIFT_TONE = 4.0
private const val DARK_PAPER_SURFACE_LIFT_TONE = 10.0
private const val NEAR_WHITE_TONE_THRESHOLD = 97.5
private const val MIN_DARK_CARD_TONE = 12

private class LastPopoverCache {
    var footnote: ReaderOutboundEvent.FootnoteTap? = null
    var anchor: FootnoteAnchorMath.AnchorBox? = null
}

@Composable
fun ReaderFootnotePopoverOverlay(
    footnote: ReaderOutboundEvent.FootnoteTap?,
    canvasBoundsInRoot: Rect,
    settings: ReadingSettings,
    onCopy: (String) -> Unit,
    onJumpToSource: ((String) -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((ReaderOutboundEvent.FootnoteTap) -> Unit)? = null,
    onDeleteOrHide: ((ReaderOutboundEvent.FootnoteTap) -> Unit)? = null,
    onRestoreNative: ((ReaderOutboundEvent.FootnoteTap) -> Unit)? = null,
) {
    val readingColors = LocalReadingColors.current
    val context = LocalContext.current
    val readerFontFamily = remember(
        context,
        settings.fontPreset,
        settings.customFonts,
        settings.fallbackFontPresets
    ) {
        resolveReaderFontFamily(
            context = context,
            fontPreset = settings.fontPreset,
            customFonts = settings.customFonts,
            fallbackFontPresets = settings.fallbackFontPresets
        )
    }

    val liveAnchor = remember(footnote?.rect, canvasBoundsInRoot) {
        resolveAnchorBox(footnote?.rect, canvasBoundsInRoot)
    }

    val cache = remember { LastPopoverCache() }
    if (footnote != null) {
        cache.footnote = footnote
        cache.anchor = liveAnchor
    }

    val visible = footnote != null
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = visible
    if (!visible && transitionState.isIdle && !transitionState.currentState) return

    val activeFootnote = footnote ?: cache.footnote ?: return
    val activeAnchor = if (footnote != null) liveAnchor else cache.anchor
    val palette = remember(readingColors) { resolveFootnotePopoverPalette(readingColors) }

    Box(modifier = modifier.fillMaxSize()) {
        if (visible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onDismiss() })
                    }
            )
        }

        FootnotePopoverSubcomposeLayer(
            transitionState = transitionState,
            footnote = activeFootnote,
            anchor = activeAnchor,
            readerFontFamily = readerFontFamily,
            settings = settings,
            palette = palette,
            isDark = readingColors.isDark,
            onCopy = onCopy,
            onJumpToSource = onJumpToSource,
            onEdit = onEdit,
            onDeleteOrHide = onDeleteOrHide,
            onRestoreNative = onRestoreNative,
        )
    }
}

private data class FootnotePopoverPalette(
    val cardBackground: Color,
    val borderColor: Color,
    val primaryTextColor: Color,
    val metaColor: Color,
)

private fun resolveFootnotePopoverPalette(readingColors: ReadingColors): FootnotePopoverPalette =
    FootnotePopoverPalette(
        cardBackground = resolveFootnoteCardBackground(readingColors),
        borderColor = readingColors.onBackground.copy(alpha = if (readingColors.isDark) 0.14f else 0.10f),
        primaryTextColor = readingColors.onBackground,
        metaColor = readingColors.onBackground.copy(alpha = 0.56f),
    )

private fun resolveAnchorBox(
    norm: ReaderOutboundEvent.NormalizedRect?,
    canvasBoundsInRoot: Rect,
): FootnoteAnchorMath.AnchorBox? {
    if (norm == null || !norm.isValid || canvasBoundsInRoot.isEmpty) return null
    return FootnoteAnchorMath.AnchorBox(
        left = canvasBoundsInRoot.left + norm.left * canvasBoundsInRoot.width,
        top = canvasBoundsInRoot.top + norm.top * canvasBoundsInRoot.height,
        right = canvasBoundsInRoot.left + norm.right * canvasBoundsInRoot.width,
        bottom = canvasBoundsInRoot.top + norm.bottom * canvasBoundsInRoot.height
    )
}

private fun resolvePopoverTransformOrigin(layoutSpec: FootnoteAnchorMath.PopoverLayout): TransformOrigin {
    val caretPivotFractionX = (layoutSpec.caretCenterXInCard / layoutSpec.width.coerceAtLeast(1f))
        .coerceIn(0.08f, 0.92f)
    return when (layoutSpec.placement) {
        FootnoteAnchorMath.Placement.BELOW -> TransformOrigin(caretPivotFractionX, 0f)
        FootnoteAnchorMath.Placement.ABOVE -> TransformOrigin(caretPivotFractionX, 1f)
        FootnoteAnchorMath.Placement.CENTER -> TransformOrigin(0.5f, 0.5f)
    }
}

@Composable
private fun FootnotePopoverSubcomposeLayer(
    transitionState: MutableTransitionState<Boolean>,
    footnote: ReaderOutboundEvent.FootnoteTap,
    anchor: FootnoteAnchorMath.AnchorBox?,
    readerFontFamily: FontFamily,
    settings: ReadingSettings,
    palette: FootnotePopoverPalette,
    isDark: Boolean,
    onCopy: (String) -> Unit,
    onJumpToSource: ((String) -> Unit)?,
    onEdit: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    onDeleteOrHide: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    onRestoreNative: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
) {
    val density = LocalDensity.current
    val topSafeInsetPx = WindowInsets.statusBars.getTop(density).toFloat()
    val bottomSafeInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val shadowLevel = AperireShadowLevel.Floating

    SubcomposeLayout(modifier = Modifier.fillMaxSize()) { constraints ->
        val viewportW = constraints.maxWidth
        val viewportH = constraints.maxHeight
        val minWidthPx = POPOVER_MIN_WIDTH.toPx()
        val maxWidthPx = POPOVER_MAX_WIDTH.toPx()
        val horizontalMarginPx = POPOVER_HORIZONTAL_MARGIN.toPx()
        val verticalMarginPx = POPOVER_VERTICAL_MARGIN.toPx()
        val caretHeightPx = POPOVER_CARET_HEIGHT.toPx()
        val caretWidthPx = POPOVER_CARET_WIDTH.toPx()
        val caretEdgePaddingPx = (
            POPOVER_CORNER_RADIUS +
                POPOVER_CARET_WIDTH / 2 +
                POPOVER_CARET_BASE_BLEND +
                POPOVER_CARET_EDGE_BUFFER
            ).toPx()
        val anchorGapPx = POPOVER_ANCHOR_GAP.toPx()
        val minBodyCapPx = POPOVER_MIN_BODY_CAP.toPx()

        val safeWidthPx = (viewportW - horizontalMarginPx * 2f).coerceAtLeast(1f)
        val effectiveMaxWidthPx = min(maxWidthPx, safeWidthPx).roundToInt().coerceAtLeast(1)
        val effectiveMinWidthPx = min(minWidthPx, effectiveMaxWidthPx.toFloat()).roundToInt().coerceAtLeast(1)
        val maxPossibleBodyH = (viewportH * POPOVER_MAX_HEIGHT_FRACTION)
            .roundToInt()
            .coerceAtLeast(1)

        val probePlaceables = subcompose("measure") {
            FootnoteCardBody(
                footnote = footnote,
                readerFontFamily = readerFontFamily,
                readerFontSizeSp = settings.fontSizeSp,
                readerFontWeight = settings.fontWeight,
                cardBackground = palette.cardBackground,
                primaryTextColor = palette.primaryTextColor,
                metaColor = palette.metaColor,
                onCopy = {},
                onJumpToSource = onJumpToSource,
                onEdit = onEdit,
                onDeleteOrHide = onDeleteOrHide,
                onRestoreNative = onRestoreNative,
                modifier = Modifier.heightIn(max = maxPossibleBodyH.toDp())
            )
        }.map {
            it.measure(
                Constraints(
                    minWidth = effectiveMinWidthPx,
                    maxWidth = effectiveMaxWidthPx,
                    minHeight = 0,
                    maxHeight = maxPossibleBodyH
                )
            )
        }
        val measuredW = probePlaceables.maxOfOrNull { it.width }?.toFloat() ?: effectiveMinWidthPx.toFloat()
        val measuredH = probePlaceables.maxOfOrNull { it.height }?.toFloat() ?: 0f

        val layoutSpec = FootnoteAnchorMath.calculateLayout(
            anchor = anchor,
            measuredBodyWidthPx = measuredW,
            measuredBodyHeightPx = measuredH,
            minWidthPx = minWidthPx,
            maxWidthPx = maxWidthPx,
            caretHeightPx = caretHeightPx,
            caretEdgePaddingPx = caretEdgePaddingPx,
            anchorGapPx = anchorGapPx,
            viewportWidthPx = viewportW,
            viewportHeightPx = viewportH,
            topSafeInsetPx = topSafeInsetPx,
            bottomSafeInsetPx = bottomSafeInsetPx,
            horizontalMarginPx = horizontalMarginPx,
            verticalMarginPx = verticalMarginPx,
            maxHeightFraction = POPOVER_MAX_HEIGHT_FRACTION,
            minBodyMaxHeightPx = minBodyCapPx
        )

        val bleedHorizontalPx = shadowLevel.bleedHorizontal.roundToPx()
        val bleedTopPx = shadowLevel.bleedTop.roundToPx()
        val cardWidthPx = layoutSpec.width.roundToInt().coerceAtLeast(1)
        val popoverShape = FootnotePopoverShape(
            cornerRadiusPx = POPOVER_CORNER_RADIUS.toPx(),
            caretWidthPx = caretWidthPx,
            caretHeightPx = if (layoutSpec.hasCaret) caretHeightPx else 0f,
            caretBaseBlendPx = POPOVER_CARET_BASE_BLEND.toPx(),
            caretCenterX = layoutSpec.caretCenterXInCard,
            placement = layoutSpec.placement
        )

        val cardPlaceables = subcompose("card") {
            FootnotePopoverCardAnimated(
                transitionState = transitionState,
                layoutSpec = layoutSpec,
                cardWidthDp = cardWidthPx.toDp(),
                bodyMaxHeightDp = layoutSpec.bodyMaxHeight.toDp(),
                popoverShape = popoverShape,
                shadowLevel = shadowLevel,
                footnote = footnote,
                readerFontFamily = readerFontFamily,
                settings = settings,
                palette = palette,
                isDark = isDark,
                onCopy = onCopy,
                onJumpToSource = onJumpToSource,
                onEdit = onEdit,
                onDeleteOrHide = onDeleteOrHide,
                onRestoreNative = onRestoreNative,
            )
        }.map {
            it.measure(
                Constraints(
                    minWidth = 0,
                    maxWidth = viewportW + bleedHorizontalPx * 2,
                    minHeight = 0,
                    maxHeight = viewportH + bleedTopPx + shadowLevel.bleedBottom.roundToPx()
                )
            )
        }

        layout(viewportW, viewportH) {
            val placeX = layoutSpec.x.roundToInt() - bleedHorizontalPx
            val placeY = layoutSpec.y.roundToInt() - bleedTopPx
            cardPlaceables.forEach { it.placeRelative(placeX, placeY) }
        }
    }
}

@Composable
private fun FootnotePopoverCardAnimated(
    transitionState: MutableTransitionState<Boolean>,
    layoutSpec: FootnoteAnchorMath.PopoverLayout,
    cardWidthDp: androidx.compose.ui.unit.Dp,
    bodyMaxHeightDp: androidx.compose.ui.unit.Dp,
    popoverShape: Shape,
    shadowLevel: AperireShadowLevel,
    footnote: ReaderOutboundEvent.FootnoteTap,
    readerFontFamily: FontFamily,
    settings: ReadingSettings,
    palette: FootnotePopoverPalette,
    isDark: Boolean,
    onCopy: (String) -> Unit,
    onJumpToSource: ((String) -> Unit)?,
    onEdit: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    onDeleteOrHide: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    onRestoreNative: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
) {
    val transformOrigin = resolvePopoverTransformOrigin(layoutSpec)
    val topCaretPadding = if (layoutSpec.hasCaret && layoutSpec.placement == FootnoteAnchorMath.Placement.BELOW) {
        POPOVER_CARET_HEIGHT
    } else {
        0.dp
    }
    val bottomCaretPadding = if (layoutSpec.hasCaret && layoutSpec.placement == FootnoteAnchorMath.Placement.ABOVE) {
        POPOVER_CARET_HEIGHT
    } else {
        0.dp
    }

    AnimatedVisibility(
        visibleState = transitionState,
        enter = fadeIn(animationSpec = MotionTokens.smoothPlacement()) + scaleIn(
            animationSpec = MotionTokens.bouncyInteractive(),
            transformOrigin = transformOrigin,
            initialScale = 0.88f
        ),
        exit = fadeOut(animationSpec = MotionTokens.smoothPlacement()) + scaleOut(
            animationSpec = MotionTokens.smoothPlacement(),
            transformOrigin = transformOrigin,
            targetScale = 0.92f
        )
    ) {
        ReportSnapshotObstruction()
        Box(modifier = Modifier.padding(shadowLevel.bleedInsets)) {
            Box(
                modifier = Modifier
                    .width(cardWidthDp)
                    .aperireDropShadow(
                        shape = popoverShape,
                        level = shadowLevel,
                        isDark = isDark
                    )
                    .background(palette.cardBackground, popoverShape)
                    .border(POPOVER_BORDER_WIDTH, palette.borderColor, popoverShape)
                    .clip(popoverShape)
                    .consumeResidualCardPointerEvents()
                    .padding(top = topCaretPadding, bottom = bottomCaretPadding)
            ) {
                FootnoteCardBody(
                    footnote = footnote,
                    readerFontFamily = readerFontFamily,
                    readerFontSizeSp = settings.fontSizeSp,
                    readerFontWeight = settings.fontWeight,
                    cardBackground = palette.cardBackground,
                    primaryTextColor = palette.primaryTextColor,
                    metaColor = palette.metaColor,
                    onCopy = onCopy,
                    onJumpToSource = onJumpToSource,
                    onEdit = onEdit,
                    onDeleteOrHide = onDeleteOrHide,
                    onRestoreNative = onRestoreNative,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = bodyMaxHeightDp)
                )
            }
        }
    }
}

@Composable
private fun FootnoteCardBody(
    footnote: ReaderOutboundEvent.FootnoteTap,
    readerFontFamily: FontFamily,
    readerFontSizeSp: Float,
    readerFontWeight: Int,
    cardBackground: Color,
    primaryTextColor: Color,
    metaColor: Color,
    onCopy: (String) -> Unit,
    onJumpToSource: ((String) -> Unit)?,
    onEdit: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    onDeleteOrHide: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    onRestoreNative: ((ReaderOutboundEvent.FootnoteTap) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val label = footnote.label?.trim()?.takeIf { it.isNotEmpty() }
    val title = if (label != null) {
        stringResource(R.string.reader_footnote_title_with_label, label)
    } else {
        stringResource(R.string.reader_footnote_title)
    }
    val paragraphs = remember(footnote.text) {
        footnote.text
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    val bodyFontSizeSp = (readerFontSizeSp - 1.5f).coerceIn(MIN_FOOTNOTE_FONT_SIZE_SP, MAX_FOOTNOTE_FONT_SIZE_SP)
    val bodyFontWeight = FontWeight(readerFontWeight.coerceIn(300, 500))
    val anchorId = footnote.anchorId?.trim()?.takeIf { it.isNotEmpty() }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = metaColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onEdit != null && (!footnote.isNative || !footnote.footnoteKey.isNullOrBlank())) {
                IconButton(
                    onClick = { onEdit(footnote) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Edit,
                        contentDescription = stringResource(R.string.reader_footnote_edit),
                        tint = metaColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (footnote.isNative && footnote.isOverridden && onRestoreNative != null) {
                IconButton(
                    onClick = { onRestoreNative(footnote) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Restore,
                        contentDescription = stringResource(R.string.reader_footnote_restore),
                        tint = metaColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (onDeleteOrHide != null && (!footnote.isNative || !footnote.footnoteKey.isNullOrBlank())) {
                IconButton(
                    onClick = { onDeleteOrHide(footnote) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = if (footnote.isNative) AperireIcons.VisibilityOff else AperireIcons.Delete,
                        contentDescription = stringResource(
                            if (footnote.isNative) R.string.reader_footnote_hide else R.string.reader_footnote_delete
                        ),
                        tint = metaColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (footnote.isNative && anchorId != null && onJumpToSource != null) {
                IconButton(
                    onClick = { onJumpToSource(anchorId) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.MyLocation,
                        contentDescription = stringResource(R.string.reader_footnote_jump_to_source),
                        tint = metaColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            IconButton(
                onClick = { onCopy(footnote.text) },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.ContentCopy,
                    contentDescription = stringResource(R.string.reader_footnote_copy),
                    tint = metaColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 4.dp)
                .drawWithContent {
                    drawContent()
                    if (scrollState.canScrollForward) {
                        val fadeHeightPx = min(POPOVER_SCROLL_FADE_HEIGHT.toPx(), size.height * 0.35f)
                        if (fadeHeightPx > 0.5f) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, cardBackground),
                                    startY = size.height - fadeHeightPx,
                                    endY = size.height
                                ),
                                topLeft = Offset(0f, size.height - fadeHeightPx),
                                size = Size(size.width, fadeHeightPx)
                            )
                        }
                    }
                }
        ) {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paragraphs.forEach { paragraph ->
                        Text(
                            text = paragraph,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = readerFontFamily,
                                fontWeight = bodyFontWeight,
                                fontSize = bodyFontSizeSp.sp,
                                lineHeight = (bodyFontSizeSp * FOOTNOTE_LINE_HEIGHT_MULTIPLIER).sp
                            ),
                            color = primaryTextColor
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.consumeResidualCardPointerEvents(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            event.changes.forEach { it.consume() }
        }
    }
}

internal fun resolveFootnoteCardBackground(readingColors: ReadingColors): Color {
    val bg = readingColors.background
    val bgTone = bg.toHct().tone
    if (!readingColors.isDark) {
        if (bgTone >= NEAR_WHITE_TONE_THRESHOLD) return Color.White
        val targetTone = (bgTone + LIGHT_PAPER_SURFACE_LIFT_TONE).roundToInt().coerceIn(0, 100)
        return Color(TonalPalette.fromInt(bg.toArgb()).tone(targetTone))
    }
    val targetTone = (bgTone + DARK_PAPER_SURFACE_LIFT_TONE).roundToInt().coerceIn(MIN_DARK_CARD_TONE, 100)
    return Color(TonalPalette.fromInt(bg.toArgb()).tone(targetTone))
}

private class FootnotePopoverShape(
    private val cornerRadiusPx: Float,
    private val caretWidthPx: Float,
    private val caretHeightPx: Float,
    private val caretBaseBlendPx: Float,
    private val caretCenterX: Float,
    private val placement: FootnoteAnchorMath.Placement,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val hasCaret = caretHeightPx > 0.5f && placement != FootnoteAnchorMath.Placement.CENTER
        val topY = if (hasCaret && placement == FootnoteAnchorMath.Placement.BELOW) caretHeightPx else 0f
        val bottomY = if (hasCaret && placement == FootnoteAnchorMath.Placement.ABOVE) h - caretHeightPx else h
        val bodyH = (bottomY - topY).coerceAtLeast(0f)
        val r = min(cornerRadiusPx, min(w, bodyH) * 0.5f)
        val caretHalfW = caretWidthPx * 0.5f
        val shoulderHalf = caretHalfW + caretBaseBlendPx
        val clampedCaretX = caretCenterX.coerceIn(
            r + shoulderHalf,
            (w - r - shoulderHalf).coerceAtLeast(r + shoulderHalf)
        )
        val tipHalf = caretWidthPx * 0.13f
        val tipOffset = caretHeightPx * 0.2f

        val path = Path().apply {
            moveTo(r, topY)

            if (hasCaret && placement == FootnoteAnchorMath.Placement.BELOW) {
                lineTo(clampedCaretX - shoulderHalf, topY)
                quadraticTo(
                    clampedCaretX - caretHalfW * 0.48f,
                    topY,
                    clampedCaretX - tipHalf,
                    tipOffset
                )
                quadraticTo(
                    clampedCaretX,
                    0f,
                    clampedCaretX + tipHalf,
                    tipOffset
                )
                quadraticTo(
                    clampedCaretX + caretHalfW * 0.48f,
                    topY,
                    clampedCaretX + shoulderHalf,
                    topY
                )
            }

            lineTo(w - r, topY)
            quadraticTo(w, topY, w, topY + r)
            lineTo(w, bottomY - r)
            quadraticTo(w, bottomY, w - r, bottomY)

            if (hasCaret && placement == FootnoteAnchorMath.Placement.ABOVE) {
                lineTo(clampedCaretX + shoulderHalf, bottomY)
                quadraticTo(
                    clampedCaretX + caretHalfW * 0.48f,
                    bottomY,
                    clampedCaretX + tipHalf,
                    h - tipOffset
                )
                quadraticTo(
                    clampedCaretX,
                    h,
                    clampedCaretX - tipHalf,
                    h - tipOffset
                )
                quadraticTo(
                    clampedCaretX - caretHalfW * 0.48f,
                    bottomY,
                    clampedCaretX - shoulderHalf,
                    bottomY
                )
            }

            lineTo(r, bottomY)
            quadraticTo(0f, bottomY, 0f, bottomY - r)
            lineTo(0f, topY + r)
            quadraticTo(0f, topY, r, topY)
            close()
        }
        return Outline.Generic(path)
    }
}
