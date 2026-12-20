package com.dollchestra.aperire.ui.history

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.ReadingMilestoneKind
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.ReadingTimelineNode
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.CoverBlurBackdrop
import com.dollchestra.aperire.ui.components.book.CoverBlurScrim
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.appendBambooLeaf
import com.dollchestra.aperire.ui.designsystem.kit.appendGinkgoLeaf
import com.dollchestra.aperire.ui.designsystem.kit.appendKikyoBlossom
import com.dollchestra.aperire.ui.designsystem.kit.appendKikyoBud
import com.dollchestra.aperire.ui.designsystem.kit.appendMapleLeaf
import com.dollchestra.aperire.ui.designsystem.kit.buildBlossomPath
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.kit.rememberHapticLongClick
import com.dollchestra.aperire.ui.designsystem.kit.rememberTimeOfDayPair
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

private const val COVER_OVERLAP_OFFSET_DP = 72f

@Immutable
internal data class ZineDisplayConfig(
    val skeuomorphicCover: Boolean,
    val showProgressIndicator: Boolean,
    val timeFormatter: DateTimeFormatter,
)

@Immutable
internal data class SpecimenNodeCallbacks(
    val onPressDown: (() -> Unit)?,
    val onClick: () -> Unit,
    val onOpenDetail: () -> Unit,
    val onRequestPurge: (() -> Unit)? = null,
)

// region Layer 1: 展页卡片与伴随网格入口

@Composable
internal fun AsymmetricOverlapSpread(
    node: ReadingTimelineNode,
    coverOnRight: Boolean,
    openAsCover: Boolean,
    biasProvider: () -> Float,
    displayConfig: ZineDisplayConfig,
    accentPair: ExpressiveAccentPair,
    callbacks: SpecimenNodeCallbacks,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val isCoverTransitionActive = LocalActiveCoverTransition.current?.bookId == node.book.id
    val lastTimeText = remember(node.lastReadAt, displayConfig.timeFormatter) {
        displayConfig.timeFormatter.format(Instant.ofEpochMilli(node.lastReadAt))
    }

    SpecimenCardShell(
        pressedScale = 0.968f,
        callbacks = callbacks,
    ) {
        Surface(
            shape = ExpressiveShapes.large,
            color = colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            border = BorderStroke(
                width = 0.75.dp,
                color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.18f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (coverOnRight) 0.dp else COVER_OVERLAP_OFFSET_DP.dp,
                    end = if (coverOnRight) COVER_OVERLAP_OFFSET_DP.dp else 0.dp,
                    top = 14.dp,
                )
                .aperireDropShadow(
                    shape = ExpressiveShapes.large,
                    level = AperireShadowLevel.Subtle,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val glowOrigin = Offset(
                            x = if (coverOnRight) size.width * 0.12f else size.width * 0.88f,
                            y = size.height * 0.20f,
                        )
                        val glowRadius = size.maxDimension * 0.62f
                        val glowBrush = Brush.radialGradient(
                            colors = listOf(accentPair.container.copy(alpha = 0.42f), Color.Transparent),
                            center = glowOrigin,
                            radius = glowRadius,
                        )
                        onDrawBehind {
                            drawCircle(brush = glowBrush, radius = glowRadius, center = glowOrigin)
                        }
                    }
                    .padding(
                        start = if (coverOnRight) 18.dp else 34.dp,
                        end = if (coverOnRight) 34.dp else 18.dp,
                        top = 16.dp,
                        bottom = 16.dp,
                    ),
            ) {
                SpecimenTagMetadataContent(
                    node = node,
                    lastTimeText = lastTimeText,
                    accentPair = accentPair,
                    showProgressIndicator = displayConfig.showProgressIndicator,
                    isLargeTitle = false,
                )
            }
        }

        val density = LocalDensity.current
        val coverTargetSizePx = remember(density) { resolveCoverTargetSizePx(88.dp, density) }
        val baseTiltDeg = if (coverOnRight) 4.2f else -4.2f
        Box(
            modifier = Modifier
                .align(if (coverOnRight) Alignment.TopEnd else Alignment.TopStart)
                .padding(horizontal = 4.dp)
                .zIndex(2f)
                .graphicsLayer {
                    if (!isCoverTransitionActive) {
                        val bias = biasProvider()
                        val focusRelax = 1f - (1f - abs(bias).coerceIn(0f, 1f)) * 0.38f
                        rotationZ = baseTiltDeg * focusRelax
                        translationY = -abs(bias) * 4.dp.toPx()
                    }
                },
        ) {
            BookCover(
                book = node.book,
                skeuomorphic = displayConfig.skeuomorphicCover,
                isOpeningAsCover = openAsCover,
                targetSizePx = coverTargetSizePx,
                modifier = Modifier.width(88.dp),
            )
        }
    }
}

@Composable
internal fun MilestoneFullBleedSpread(
    node: ReadingTimelineNode,
    openAsCover: Boolean,
    biasProvider: () -> Float,
    displayConfig: ZineDisplayConfig,
    accentPair: ExpressiveAccentPair,
    callbacks: SpecimenNodeCallbacks,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val stamenPair = MaterialTheme.accentColors[ExpressiveAccent.Amber]
    val coverFile = remember(context, node.book.coverPath) {
        resolveCoverFileHandle(context, node.book.coverPath)
    }
    val lastTimeText = remember(node.lastReadAt, displayConfig.timeFormatter) {
        displayConfig.timeFormatter.format(Instant.ofEpochMilli(node.lastReadAt))
    }

    SpecimenCardShell(
        pressedScale = 0.97f,
        callbacks = callbacks,
    ) {
        Surface(
            shape = ExpressiveShapes.extraLarge,
            color = colorScheme.surfaceContainer,
            tonalElevation = 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aperireDropShadow(
                    shape = ExpressiveShapes.extraLarge,
                    level = AperireShadowLevel.Card,
                ),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (coverFile != null) {
                    CoverBlurBackdrop(
                        coverFile = coverFile,
                        scrim = CoverBlurScrim.HeroGradient(colorScheme.surfaceBright),
                        blurRadius = 30.dp,
                        imageAlpha = 0.62f,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                Spacer(
                    modifier = Modifier
                        .matchParentSize()
                        .drawWithCache {
                            val haloCenter = Offset(66.dp.toPx(), size.height * 0.50f)
                            val crownPath = Path().apply {
                                buildBlossomPath(
                                    path = this,
                                    center = haloCenter,
                                    outerRadius = 74.dp.toPx(),
                                    petalCount = 5,
                                    innerRadiusRatio = 0.24f,
                                    rotationRad = (-PI / 2.0).toFloat(),
                                )
                            }
                            val fillColor = stamenPair.container.copy(alpha = 0.35f)
                            val strokeColor = stamenPair.onContainer.copy(alpha = 0.24f)
                            val strokeStyle = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                            onDrawBehind {
                                val biasDeg = biasProvider() * 0.22f * RAD_TO_DEG
                                rotate(degrees = biasDeg, pivot = haloCenter) {
                                    drawPath(path = crownPath, color = fillColor)
                                    drawPath(path = crownPath, color = strokeColor, style = strokeStyle)
                                }
                            }
                        },
                )

                val density = LocalDensity.current
                val coverTargetSizePx = remember(density) { resolveCoverTargetSizePx(96.dp, density) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                ) {
                    BookCover(
                        book = node.book,
                        skeuomorphic = displayConfig.skeuomorphicCover,
                        isOpeningAsCover = openAsCover,
                        targetSizePx = coverTargetSizePx,
                        modifier = Modifier.width(96.dp),
                    )

                    Spacer(modifier = Modifier.width(18.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        SpecimenTagMetadataContent(
                            node = node,
                            lastTimeText = lastTimeText,
                            accentPair = accentPair,
                            showProgressIndicator = displayConfig.showProgressIndicator,
                            isLargeTitle = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CompanionFoliageCluster(
    nodes: List<ReadingTimelineNode>,
    leadTimeOfDay: ReadingTimeOfDay,
    leadAccentPair: ExpressiveAccentPair,
    displayConfig: ZineDisplayConfig,
    nodeBindingProvider: (ReadingTimelineNode) -> Pair<Boolean, SpecimenNodeCallbacks>,
) {
    val totalCount = nodes.size
    Column(
        verticalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        nodes.forEachIndexed { idx, node ->
            val (openAsCover, callbacks) = nodeBindingProvider(node)
            CompanionFoliageTile(
                node = node,
                index = idx,
                totalCount = totalCount,
                leadTimeOfDay = leadTimeOfDay,
                leadAccentPair = leadAccentPair,
                skeuomorphicCover = displayConfig.skeuomorphicCover,
                openAsCover = openAsCover,
                timeFormatter = displayConfig.timeFormatter,
                callbacks = callbacks,
            )
        }
    }
}

// endregion

// region Layer 2: 统一交互外壳与紧凑伴随卡片

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpecimenCardShell(
    pressedScale: Float,
    callbacks: SpecimenNodeCallbacks,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = MotionTokens.BouncyInteractiveFloat,
        label = "specimen_card_press_scale",
    )
    var showContextMenu by remember { mutableStateOf(false) }
    val hapticLongClick = rememberHapticLongClick { showContextMenu = true }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .onPressDownPrewarm(
                    onPressDown = callbacks.onPressDown,
                    guardScroll = true,
                )
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = callbacks.onClick,
                    onLongClick = hapticLongClick,
                ),
            content = content,
        )

        ZineDetailContextMenu(
            expanded = showContextMenu,
            onDismiss = { showContextMenu = false },
            onOpenDetail = callbacks.onOpenDetail,
            onRequestPurge = callbacks.onRequestPurge,
        )
    }
}

private val COMPANION_RIBBON_SHAPE = RoundedCornerShape(
    topStart = 14.dp,
    bottomStart = 14.dp,
    topEnd = 4.dp,
    bottomEnd = 4.dp,
)

@Composable
private fun CompanionFoliageTile(
    node: ReadingTimelineNode,
    index: Int,
    totalCount: Int,
    leadTimeOfDay: ReadingTimeOfDay,
    leadAccentPair: ExpressiveAccentPair,
    skeuomorphicCover: Boolean,
    openAsCover: Boolean,
    timeFormatter: DateTimeFormatter,
    callbacks: SpecimenNodeCallbacks,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val accentPair = rememberTimeOfDayPair(node.timeOfDay)
    val isCoverTransitionActive = LocalActiveCoverTransition.current?.bookId == node.book.id
    val timeText = remember(node.lastReadAt, timeFormatter) {
        timeFormatter.format(Instant.ofEpochMilli(node.lastReadAt))
    }
    val density = LocalDensity.current
    val coverTargetSizePx = remember(density) { resolveCoverTargetSizePx(34.dp, density) }
    val ribbonStartColor = accentPair.container.copy(alpha = if (isDark) 0.48f else 0.44f)
    val ribbonMidColor = accentPair.container.copy(alpha = 0.18f)
    val stalkColor = lerp(colorScheme.outlineVariant, leadAccentPair.onContainer, 0.36f)
        .copy(alpha = if (isDark) 0.56f else 0.48f)
    val motifInkColor = lerp(colorScheme.outline, leadAccentPair.onContainer, 0.58f)
        .copy(alpha = if (isDark) 0.76f else 0.66f)
    val motifVeinColor = motifInkColor.copy(alpha = motifInkColor.alpha * 0.62f)
    val motifWashColor = leadAccentPair.container.copy(alpha = if (isDark) 0.40f else 0.54f)
    val coverTiltDeg = if (index % 2 == 0) -1.8f else 1.5f
    val isFirst = index == 0
    val isLast = index == totalCount - 1

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val stemAxisX = 9.5.dp.toPx()
                val nodeSign = if (index % 2 == 0) 1f else -1f
                val nodeX = stemAxisX + nodeSign * 0.85.dp.toPx()
                val nodeY = size.height * 0.50f
                val topY = if (isFirst) (-10).dp.toPx() else (-3.5).dp.toPx()
                val bottomY = if (isLast) {
                    (nodeY + 18.dp.toPx()).coerceAtMost(size.height + 2.dp.toPx())
                } else {
                    size.height + 3.5.dp.toPx()
                }

                // 节间微弓主茎：上下衔接点锁定在 stemAxisX，保证多条伴随书间严丝合缝且富手绘弧度。
                val upperStalkPath = Path().apply {
                    moveTo(stemAxisX, topY)
                    quadraticTo(
                        stemAxisX + nodeSign * 0.55.dp.toPx(),
                        (topY + nodeY) * 0.50f,
                        nodeX,
                        nodeY,
                    )
                }
                val lowerStalkPath = Path().apply {
                    moveTo(nodeX, nodeY)
                    quadraticTo(
                        stemAxisX + nodeSign * 0.45.dp.toPx(),
                        (nodeY + bottomY) * 0.52f,
                        stemAxisX,
                        bottomY,
                    )
                }

                val washPath = Path()
                val outlinePath = Path()
                val veinPath = Path()
                val accentDots = mutableListOf<Pair<Offset, Float>>()
                val nodeOrigin = Offset(nodeX, nodeY)

                // 按当日主阅读时段呈现对应日式书签压花：朝・银杏 / 昼・笹竹 / 夕・红叶 / 夜・桔梗
                when (leadTimeOfDay) {
                    ReadingTimeOfDay.Dawn -> {
                        val leafSize = (if (index % 2 == 0) 11.8f else 10.6f).dp.toPx()
                        val angle = if (index % 2 == 0) -42f else -132f
                        appendGinkgoLeaf(
                            origin = nodeOrigin,
                            sizePx = leafSize,
                            angleDeg = angle,
                            washPath = washPath,
                            outlinePath = outlinePath,
                            veinPath = veinPath,
                        )
                    }

                    ReadingTimeOfDay.Day -> {
                        // 竹节斜鞘 + 锐利三/两撇青竹叶
                        outlinePath.moveTo(nodeX - 1.7.dp.toPx(), nodeY + 0.7.dp.toPx())
                        outlinePath.lineTo(nodeX + 1.9.dp.toPx(), nodeY - 0.8.dp.toPx())
                        appendBambooLeaf(
                            origin = nodeOrigin,
                            lengthPx = (if (index % 2 == 0) 12.2f else 11.0f).dp.toPx(),
                            widthPx = 2.1.dp.toPx(),
                            angleDeg = if (index % 2 == 0) -34f else -42f,
                            curveSign = -1f,
                            washPath = washPath,
                            outlinePath = outlinePath,
                            veinPath = veinPath,
                        )
                        if (index % 2 == 0) {
                            appendBambooLeaf(
                                origin = nodeOrigin,
                                lengthPx = 9.4.dp.toPx(),
                                widthPx = 1.7.dp.toPx(),
                                angleDeg = 6f,
                                curveSign = 1f,
                                washPath = washPath,
                                outlinePath = outlinePath,
                            )
                        }
                        appendBambooLeaf(
                            origin = nodeOrigin,
                            lengthPx = 8.4.dp.toPx(),
                            widthPx = 1.6.dp.toPx(),
                            angleDeg = -134f,
                            curveSign = 1f,
                            washPath = washPath,
                            outlinePath = outlinePath,
                        )
                    }

                    ReadingTimeOfDay.Dusk -> {
                        val mapleRadius = (if (index % 2 == 0) 10.4f else 9.2f).dp.toPx()
                        val angle = if (index % 2 == 0) -38f else -128f
                        appendMapleLeaf(
                            origin = nodeOrigin,
                            radiusPx = mapleRadius,
                            angleDeg = angle,
                            washPath = washPath,
                            outlinePath = outlinePath,
                            veinPath = veinPath,
                        )
                    }

                    ReadingTimeOfDay.Night -> {
                        // 偶数节盛放五角星形桔梗花冠，奇数节生出精致气球小花苞 + 对生细叶
                        if (index % 2 == 0) {
                            val blossomCenter = Offset(nodeX + 1.8.dp.toPx(), nodeY - 0.6.dp.toPx())
                            appendKikyoBlossom(
                                center = blossomCenter,
                                radiusPx = 6.6.dp.toPx(),
                                rotationDeg = -18f,
                                washPath = washPath,
                                outlinePath = outlinePath,
                                veinPath = veinPath,
                                accentDots = accentDots,
                            )
                        } else {
                            appendKikyoBud(
                                base = nodeOrigin,
                                lengthPx = 9.2.dp.toPx(),
                                angleDeg = -46f,
                                washPath = washPath,
                                outlinePath = outlinePath,
                                veinPath = veinPath,
                            )
                            appendBambooLeaf(
                                origin = nodeOrigin,
                                lengthPx = 7.4.dp.toPx(),
                                widthPx = 1.9.dp.toPx(),
                                angleDeg = -138f,
                                curveSign = 1f,
                                washPath = washPath,
                                outlinePath = outlinePath,
                            )
                        }
                    }
                }

                val stalkStroke = Stroke(width = 1.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val outlineStroke = Stroke(width = 0.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val veinStroke = Stroke(width = 0.55.dp.toPx(), cap = StrokeCap.Round)
                val upperBrush = if (isFirst) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to stalkColor.copy(alpha = stalkColor.alpha * 0.65f),
                            0.35f to stalkColor,
                            1.00f to stalkColor,
                        ),
                        startY = topY,
                        endY = nodeY,
                    )
                } else {
                    null
                }
                val lowerFadeBrush = if (isLast) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to stalkColor,
                            0.45f to stalkColor.copy(alpha = stalkColor.alpha * 0.55f),
                            1.00f to Color.Transparent,
                        ),
                        startY = nodeY,
                        endY = bottomY,
                    )
                } else {
                    null
                }

                onDrawBehind {
                    if (upperBrush != null) {
                        drawPath(path = upperStalkPath, brush = upperBrush, style = stalkStroke)
                    } else {
                        drawPath(path = upperStalkPath, color = stalkColor, style = stalkStroke)
                    }
                    if (lowerFadeBrush != null) {
                        drawPath(path = lowerStalkPath, brush = lowerFadeBrush, style = stalkStroke)
                    } else {
                        drawPath(path = lowerStalkPath, color = stalkColor, style = stalkStroke)
                    }
                    drawPath(path = washPath, color = motifWashColor)
                    drawPath(path = outlinePath, color = motifInkColor, style = outlineStroke)
                    drawPath(path = veinPath, color = motifVeinColor, style = veinStroke)
                    for ((dotCenter, dotRadius) in accentDots) {
                        drawCircle(color = motifInkColor, radius = dotRadius, center = dotCenter)
                    }
                }
            }
            .padding(start = 24.dp),
    ) {
        SpecimenCardShell(
            pressedScale = 0.975f,
            callbacks = callbacks,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(COMPANION_RIBBON_SHAPE)
                    .drawWithCache {
                        val washBrush = Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to ribbonStartColor,
                                0.52f to ribbonMidColor,
                                0.98f to Color.Transparent,
                            ),
                            startX = 0f,
                            endX = size.width,
                        )
                        onDrawBehind {
                            drawRect(brush = washBrush)
                        }
                    }
                    .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
            ) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        if (!isCoverTransitionActive) {
                            rotationZ = coverTiltDeg
                        }
                    },
                ) {
                    BookCover(
                        book = node.book,
                        skeuomorphic = skeuomorphicCover,
                        isOpeningAsCover = openAsCover,
                        targetSizePx = coverTargetSizePx,
                        modifier = Modifier.width(34.dp),
                    )
                }

                Spacer(modifier = Modifier.width(11.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = node.book.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = formatReadingDuration(node.totalDurationMs),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentPair.onContainer,
                        )
                        Box(
                            modifier = Modifier
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(colorScheme.outlineVariant),
                        )
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region Layer 3: 元数据内容与植物标本装饰部件

@Composable
private fun SpecimenTagMetadataContent(
    node: ReadingTimelineNode,
    lastTimeText: String,
    accentPair: ExpressiveAccentPair,
    showProgressIndicator: Boolean,
    isLargeTitle: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            val milestoneKind = node.milestoneKind
            if (milestoneKind != null) {
                MilestoneSealPill(kind = milestoneKind, accentPair = accentPair)
            } else {
                BloomStageGlyphPill(
                    durationMs = node.totalDurationMs,
                    accentPair = accentPair,
                )
            }

            Text(
                text = lastTimeText,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = node.book.title,
            style = if (isLargeTitle) {
                MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 25.sp)
            } else {
                MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            },
            color = colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        SpecimenChapterSpanText(node = node)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (node.milestoneKind != null) {
                BloomStageGlyphPill(
                    durationMs = node.totalDurationMs,
                    accentPair = accentPair,
                )
            }

            if (node.book.isArchived) {
                Box(
                    modifier = Modifier
                        .clip(PillShape)
                        .background(colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.book_removed_from_shelf_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (node.sessionCount > 1) {
                Text(
                    text = pluralStringResource(R.plurals.history_sessions_badge, node.sessionCount, node.sessionCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (showProgressIndicator && node.progressPercent > 0f) {
                Text(
                    text = stringResource(
                        R.string.book_progress_percent_format,
                        (node.progressPercent * 100f).roundToInt(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                )
            }
        }

        if (showProgressIndicator && node.progressPercent > 0f) {
            BotanicalProgressRibbon(
                progress = node.progressPercent,
                accentColor = accentPair.onContainer,
                trackColor = colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun MilestoneSealPill(
    kind: ReadingMilestoneKind,
    accentPair: ExpressiveAccentPair,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(PillShape)
            .background(accentPair.container)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Icon(
            imageVector = AperireIcons.WorkspacePremium,
            contentDescription = null,
            tint = accentPair.onContainer,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = stringResource(kind.labelRes),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accentPair.onContainer,
        )
    }
}

@Composable
private fun BloomStageGlyphPill(
    durationMs: Long,
    accentPair: ExpressiveAccentPair,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(PillShape)
            .background(accentPair.container.copy(alpha = 0.72f))
            .padding(horizontal = 8.dp, vertical = 2.5.dp),
    ) {
        Icon(
            imageVector = AperireIcons.Timer,
            contentDescription = null,
            tint = accentPair.onContainer,
            modifier = Modifier.size(11.dp),
        )
        Text(
            text = formatReadingDuration(durationMs),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = accentPair.onContainer,
        )
    }
}

@Composable
private fun SpecimenChapterSpanText(node: ReadingTimelineNode) {
    val startNum = node.startChapterIndex + 1
    val endNum = node.endChapterIndex + 1
    val startTitle = node.startChapterTitle
    val endTitle = node.endChapterTitle
    val spanText = when {
        node.startChapterIndex == node.endChapterIndex -> {
            endTitle ?: stringResource(R.string.history_chapter_single, endNum)
        }
        startTitle != null && endTitle != null -> {
            stringResource(R.string.history_chapter_named_span, startTitle, endTitle)
        }
        else -> {
            stringResource(R.string.history_chapter_span, startNum, endNum)
        }
    }

    Text(
        text = spanText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BotanicalProgressRibbon(
    progress: Float,
    accentColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(PillShape)
            .background(trackColor)
            .drawBehind {
                val fillW = size.width * clamped
                if (fillW > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accentColor.copy(alpha = 0.55f), accentColor),
                            startX = 0f,
                            endX = fillW,
                        ),
                        size = size.copy(width = fillW),
                    )
                }
            },
    )
}

@Composable
private fun ZineDetailContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpenDetail: () -> Unit,
    onRequestPurge: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    MaterialTheme(shapes = Shapes(), typography = Typography()) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismiss,
        ) {
            val menuItems = buildList {
                add(Triple(stringResource(R.string.bookshelf_action_detail), AperireIcons.Info, onOpenDetail))
                if (onRequestPurge != null) {
                    add(
                        Triple(
                            stringResource(R.string.book_purge_record_action),
                            AperireIcons.Delete,
                            onRequestPurge,
                        )
                    )
                }
            }
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShapes(),
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                menuItems.forEachIndexed { index, (label, icon, action) ->
                    val destructive = index == menuItems.lastIndex && onRequestPurge != null
                    SelectableDropdownMenuItem(
                        text = { Text(label) },
                        selected = false,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onDismiss()
                            action()
                        },
                        shapes = MenuDefaults.itemShape(index = index, count = menuItems.size),
                        leadingIcon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                            )
                        },
                        colors = if (destructive) {
                            MenuDefaults.selectableItemColors(
                                textColor = MaterialTheme.colorScheme.error,
                                leadingIconColor = MaterialTheme.colorScheme.error,
                                trailingContentColor = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            MenuDefaults.selectableItemColors()
                        },
                    )
                }
            }
        }
    }
}

// endregion
