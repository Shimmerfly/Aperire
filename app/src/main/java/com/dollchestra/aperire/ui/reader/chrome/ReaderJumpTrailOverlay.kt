package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReaderEdgeRailMath
import com.dollchestra.aperire.domain.reader.ReadingAnchor
import com.dollchestra.aperire.domain.reader.SideEdgeSlot
import com.dollchestra.aperire.ui.designsystem.kit.AperireNumberTicker
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import kotlin.math.roundToInt

private const val MAX_VISIBLE_ANCHORS = 6
private val HEAD_IDLE_WIDTH = 3.dp
private val HEAD_EXPANDED_WIDTH = 4.dp
private val HEAD_IDLE_HEIGHT = 10.dp
private val HEAD_EXPANDED_HEIGHT = 12.dp
private val HEAD_HALO_INFLATE = 2.5.dp
private val RAIL_VERTICAL_PAD = 3.dp
private val TRAIL_DOT_STEP = 7.dp
private val MENU_MIN_WIDTH = 220.dp
private val MENU_MAX_WIDTH = 280.dp
private val MENU_MAX_HEIGHT = 360.dp
private val MENU_CORNER_RADIUS = 20.dp
private val MENU_ITEM_CORNER_RADIUS = 12.dp
private val MENU_SHAPE = RoundedCornerShape(MENU_CORNER_RADIUS)
private val MENU_ITEM_SHAPE = RoundedCornerShape(MENU_ITEM_CORNER_RADIUS)
private val TRAIL_DOT_RADII = arrayOf(1.85.dp, 1.65.dp, 1.45.dp, 1.3.dp, 1.15.dp)
private val TRAIL_DOT_ALPHAS = floatArrayOf(0.56f, 0.44f, 0.36f, 0.28f, 0.24f)

/**
 * 外边距竖排胶囊点列足迹条与展开式预览菜单，与侧边轨共用中轴线与浮层材质。
 *
 * 视觉上仅占用极窄的页边距空间；点击区只消费单击事件，不拦截边缘滑动返回或翻页手势。
 */
@Composable
fun ReaderJumpTrailOverlay(
    railVisible: Boolean,
    menuExpanded: Boolean,
    anchors: List<ReadingAnchor>,
    edgeMarginDp: Float,
    indicatorColor: Color,
    onToggleMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onSelectAnchor: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    side: SideEdgeSlot = SideEdgeSlot.Right,
    verticalBias: Float = SideEdgeTokens.TRACK_VERTICAL_BIAS
) {
    val haptics = AperireHaptics.current
    val isRight = side == SideEdgeSlot.Right
    val edgeInset = ReaderEdgeRailMath.computeEdgeMarginInsetDp(edgeMarginDp).dp
    val railAlignment = BiasAlignment(
        horizontalBias = if (isRight) 1f else -1f,
        verticalBias = verticalBias
    )
    val menuTransformOrigin = TransformOrigin(if (isRight) 1f else 0f, 0.5f)

    Box(modifier = modifier.fillMaxSize()) {
        if (menuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClick = onDismissMenu
                    )
            )
        }

        AnimatedVisibility(
            visible = menuExpanded && anchors.isNotEmpty(),
            enter = scaleIn(
                animationSpec = MotionTokens.bouncyInteractive(),
                initialScale = SideEdgeTokens.OVERLAY_ENTER_SCALE,
                transformOrigin = menuTransformOrigin
            ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
            exit = scaleOut(
                animationSpec = MotionTokens.smoothPlacement(),
                targetScale = SideEdgeTokens.OVERLAY_EXIT_SCALE,
                transformOrigin = menuTransformOrigin
            ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
            modifier = Modifier
                .align(railAlignment)
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(
                    start = if (isRight) 24.dp else edgeInset + SideEdgeTokens.OverlayInwardGap,
                    end = if (isRight) edgeInset + SideEdgeTokens.OverlayInwardGap else 24.dp,
                    top = 12.dp,
                    bottom = 12.dp
                )
        ) {
            ReportSnapshotObstruction()
            JumpTrailMenuCard(
                anchors = anchors,
                onSelectAnchor = { index ->
                    haptics.click()
                    onSelectAnchor(index)
                }
            )
        }

        AnimatedVisibility(
            visible = (railVisible || menuExpanded) && anchors.isNotEmpty(),
            enter = slideInHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                initialOffsetX = { if (isRight) it else -it }
            ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
            exit = slideOutHorizontally(
                animationSpec = MotionTokens.smoothPlacement(),
                targetOffsetX = { if (isRight) it else -it }
            ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
            modifier = Modifier
                .align(railAlignment)
                .displayCutoutPadding()
        ) {
            JumpTrailMarginRail(
                anchorCount = anchors.size,
                edgeInset = edgeInset,
                isRight = isRight,
                indicatorColor = indicatorColor,
                menuExpanded = menuExpanded,
                onToggleMenu = {
                    haptics.toggle(!menuExpanded)
                    onToggleMenu()
                }
            )
        }
    }
}

@Composable
private fun JumpTrailMarginRail(
    anchorCount: Int,
    edgeInset: Dp,
    isRight: Boolean,
    indicatorColor: Color,
    menuExpanded: Boolean,
    onToggleMenu: () -> Unit
) {
    val railDesc = stringResource(R.string.reader_jump_trail_desc)
    val trailingDotCount = (anchorCount - 1).coerceIn(0, MAX_VISIBLE_ANCHORS - 1)
    val expandProgressState = animateFloatAsState(
        targetValue = if (menuExpanded) 1f else 0f,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "jumpTrailExpandProgress"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val idleHeadColor = indicatorColor.copy(alpha = 0.76f)
    val railContentHeight = RAIL_VERTICAL_PAD * 2 + HEAD_EXPANDED_HEIGHT + TRAIL_DOT_STEP * trailingDotCount

    Box(
        contentAlignment = if (isRight) Alignment.CenterEnd else Alignment.CenterStart,
        modifier = Modifier
            .width(SideEdgeTokens.EdgeTouchStripWidth)
            .semantics(mergeDescendants = true) {
                contentDescription = railDesc
                role = Role.Button
                onClick {
                    onToggleMenu()
                    true
                }
            }
            .pointerInput(onToggleMenu) {
                detectTapGestures(onTap = { onToggleMenu() })
            }
            .padding(
                top = 12.dp,
                bottom = 12.dp,
                start = if (isRight) 0.dp else edgeInset,
                end = if (isRight) edgeInset else 0.dp
            )
    ) {
        Canvas(
            modifier = Modifier
                .width(SideEdgeTokens.TrackCanvasWidth)
                .height(railContentHeight)
        ) {
            val expand = expandProgressState.value
            val centerX = size.width / 2f
            val padPx = RAIL_VERTICAL_PAD.toPx()
            val headSlotHeightPx = HEAD_EXPANDED_HEIGHT.toPx()
            val headWidthPx = lerpFloat(HEAD_IDLE_WIDTH.toPx(), HEAD_EXPANDED_WIDTH.toPx(), expand)
            val headHeightPx = lerpFloat(HEAD_IDLE_HEIGHT.toPx(), headSlotHeightPx, expand)
            val headTop = padPx + (headSlotHeightPx - headHeightPx) / 2f
            val headLeft = centerX - headWidthPx / 2f

            if (expand > 0.01f) {
                val haloInflatePx = HEAD_HALO_INFLATE.toPx()
                val haloW = headWidthPx + haloInflatePx * 2f
                val haloH = headHeightPx + haloInflatePx * 2f
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.20f * expand),
                    topLeft = Offset(centerX - haloW / 2f, headTop - haloInflatePx),
                    size = Size(haloW, haloH),
                    cornerRadius = CornerRadius(haloW / 2f, haloW / 2f)
                )
            }

            drawRoundRect(
                color = lerp(idleHeadColor, primaryColor, expand),
                topLeft = Offset(headLeft, headTop),
                size = Size(headWidthPx, headHeightPx),
                cornerRadius = CornerRadius(headWidthPx / 2f, headWidthPx / 2f)
            )

            val dotStepPx = TRAIL_DOT_STEP.toPx()
            var cursorY = padPx + headSlotHeightPx + dotStepPx * 0.72f
            for (index in 0 until trailingDotCount) {
                val radiusPx = TRAIL_DOT_RADII[index.coerceAtMost(TRAIL_DOT_RADII.lastIndex)].toPx()
                val baseAlpha = TRAIL_DOT_ALPHAS[index.coerceAtMost(TRAIL_DOT_ALPHAS.lastIndex)]
                val dotColor = if (index == 0) {
                    lerp(indicatorColor.copy(alpha = baseAlpha), primaryColor.copy(alpha = 0.74f), expand)
                } else {
                    val targetAlpha = (baseAlpha + 0.16f).coerceAtMost(0.82f)
                    indicatorColor.copy(alpha = baseAlpha + (targetAlpha - baseAlpha) * expand)
                }
                drawCircle(
                    color = dotColor,
                    radius = radiusPx,
                    center = Offset(centerX, cursorY)
                )
                cursorY += dotStepPx
            }
        }
    }
}

@Composable
private fun JumpTrailMenuCard(
    anchors: List<ReadingAnchor>,
    onSelectAnchor: (index: Int) -> Unit
) {
    Surface(
        shape = MENU_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = SideEdgeTokens.SURFACE_BORDER_ALPHA)
        ),
        modifier = Modifier
            .widthIn(min = MENU_MIN_WIDTH, max = MENU_MAX_WIDTH)
            .heightIn(max = MENU_MAX_HEIGHT)
            .aperireDropShadow(shape = MENU_SHAPE, level = AperireShadowLevel.Panel)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_jump_trail_title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    AperireNumberTicker(
                        value = anchors.size,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f))

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                anchors.forEachIndexed { index, anchor ->
                    JumpTrailMenuItem(
                        anchor = anchor,
                        isMostRecent = index == 0,
                        onClick = { onSelectAnchor(index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun JumpTrailMenuItem(
    anchor: ReadingAnchor,
    isMostRecent: Boolean,
    onClick: () -> Unit
) {
    val hasSnippet = anchor.snippet.isNotBlank()
    val fallbackTitle = anchor.chapterTitle.ifBlank {
        stringResource(R.string.reader_action_jump_back)
    }
    val primaryText = if (hasSnippet) anchor.snippet else fallbackTitle
    val progressLabel = stringResource(
        R.string.reader_jump_trail_progress,
        (anchor.progressPercent.coerceIn(0f, 1f) * 100f).roundToInt()
    )
    val metaText = if (hasSnippet && anchor.chapterTitle.isNotBlank()) {
        "${anchor.chapterTitle} · $progressLabel"
    } else {
        progressLabel
    }

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MENU_ITEM_SHAPE)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(width = 6.dp, height = 6.dp)
                .clip(CircleShape)
                .background(
                    if (isMostRecent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = primaryText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
