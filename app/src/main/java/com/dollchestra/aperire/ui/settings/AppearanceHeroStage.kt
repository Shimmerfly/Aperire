package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import kotlin.math.roundToInt

// region 1. 入口与常量契约

private object AppearanceHeroDefaults {
    val MockupWidth = 234.dp
    val MockupHeight = 394.dp
    val MockupFrameShape = RoundedCornerShape(32.dp)
    val MockupHorizontalPadding = 13.dp
    val MockupTopPadding = 14.dp
    val MockupBorderWidth = 1.25.dp
    const val MOCKUP_BORDER_ALPHA = 0.78f

    val TopBarHeight = 18.dp
    val TopBarActionIconSize = 14.dp
    val TopBarActionGap = 7.dp
    val TopBarToCategoryGap = 8.dp
    val CategoryDockHeight = 22.dp
    val CategoryToGridGap = 11.dp
    val GridToListGap = 11.dp

    const val GRID_COLUMNS = 3
    val GridBookSpacing = 9.dp
    const val COVER_ASPECT_RATIO = 0.71f

    val ListCardHeight = 48.dp
    val ListCardGap = 7.dp
    val ListCardCorner = 12.dp
    const val LIST_CARD_COUNT = 3

    val FloatingDockHeight = 30.dp
    val FloatingDockBottomPadding = 11.dp
    val FloatingDockGap = 8.dp
    val FloatingDockInnerPadding = 3.5.dp
    val FloatingDockActiveTabHeight = 22.dp
    val FloatingDockTabIconSize = 12.dp
    val FloatingDockSearchIconSize = 13.dp
    val FloatingDockActiveLabelWidth = 16.dp
    val FloatingDockActiveLabelHeight = 3.5.dp
    val FloatingDockFadeHeight = 44.dp
    val FloatingDockHairlineWidth = 0.5.dp
    const val FLOATING_DOCK_HAIRLINE_ALPHA = 0.35f

    val MockupToModeDockGap = 14.dp
    val ModeDockHeight = 44.dp
    val ModeDockInnerPadding = 4.dp
    val ModeIconSize = 18.dp
    const val REVEAL_SLIDE_START = 0.3f

    val CategoryInactiveWidthsDp = floatArrayOf(24f, 30f, 20f)
    val GridProgressValues = floatArrayOf(0.72f, 0.38f, 0.91f)
    val GridTitleFractions = floatArrayOf(0.86f, 0.70f, 0.90f)
    val GridAuthorFractions = floatArrayOf(0.56f, 0.44f, 0.52f)

    val ListProgressValues = floatArrayOf(0.68f, 0.42f, 0.84f)
    val ListTitleFractions = floatArrayOf(0.76f, 0.62f, 0.70f)
    val ListAuthorFractions = floatArrayOf(0.46f, 0.38f, 0.44f)
}

@Composable
internal fun AppearanceHeroForeground(
    selectedDarkMode: DarkModePreference,
    onSelectDarkMode: (DarkModePreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AperirePhoneMockupCard()

        Spacer(modifier = Modifier.height(AppearanceHeroDefaults.MockupToModeDockGap))

        ThemeModeCapsuleDock(
            selectedMode = selectedDarkMode,
            onSelectMode = onSelectDarkMode,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// endregion

// region 2. 主题明暗滑动胶囊

@Composable
private fun ThemeModeCapsuleDock(
    selectedMode: DarkModePreference,
    onSelectMode: (DarkModePreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val modes = DarkModePreference.entries
    val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(0)
    var lastCommittedIndex by remember { mutableIntStateOf(selectedIndex) }
    val animatedIndexState = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = MotionTokens.SnappyNoBounceFloat,
        label = "hero_mode_indicator_index",
    )
    val revealController = LocalThemeRevealController.current
    LaunchedEffect(revealController, revealController?.isRevealing) {
        if (revealController?.isRevealing != true) {
            lastCommittedIndex = selectedIndex
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .height(AppearanceHeroDefaults.ModeDockHeight)
            .clip(CircleShape)
            .background(scheme.surfaceBright)
            .padding(AppearanceHeroDefaults.ModeDockInnerPadding)
            .selectableGroup(),
    ) {
        val density = LocalDensity.current
        val innerWidthPx = with(density) { maxWidth.toPx() }
        val slotWidth = maxWidth / modes.size
        val slotWidthPx = innerWidthPx / modes.size

        Box(
            modifier = Modifier
                .offset {
                    val displayIndex = if (revealController?.isRevealing == true) {
                        val progress = revealController.revealProgress
                        val start = AppearanceHeroDefaults.REVEAL_SLIDE_START
                        val slideFraction = ((progress - start) / (1f - start)).coerceIn(0f, 1f)
                        val eased = 1f - (1f - slideFraction) * (1f - slideFraction) * (1f - slideFraction)
                        lastCommittedIndex + (selectedIndex - lastCommittedIndex) * eased
                    } else {
                        animatedIndexState.value
                    }
                    IntOffset(
                        x = (displayIndex * slotWidthPx).roundToInt(),
                        y = 0,
                    )
                }
                .width(slotWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(scheme.primary),
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            modes.forEach { mode ->
                val isSelected = mode == selectedMode
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant,
                    animationSpec = MotionTokens.smoothPlacement(),
                    label = "hero_mode_content_color_${mode.name}",
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = {
                                if (!isSelected) {
                                    haptics.click()
                                    onSelectMode(mode)
                                }
                            },
                        )
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = mode.icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(AppearanceHeroDefaults.ModeIconSize),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(mode.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// endregion

// region 3. 微缩手机预览（书架 Grid + List 同屏）

@Composable
private fun AperirePhoneMockupCard(
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val bottomFadeBrush = remember(scheme.canvasContainer) {
        Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                scheme.canvasContainer.copy(alpha = 0.92f),
            ),
        )
    }

    Surface(
        shape = AppearanceHeroDefaults.MockupFrameShape,
        color = scheme.canvasContainer,
        modifier = modifier
            .width(AppearanceHeroDefaults.MockupWidth)
            .height(AppearanceHeroDefaults.MockupHeight)
            .border(
                width = AppearanceHeroDefaults.MockupBorderWidth,
                color = scheme.outlineVariant.copy(alpha = AppearanceHeroDefaults.MOCKUP_BORDER_ALPHA),
                shape = AppearanceHeroDefaults.MockupFrameShape,
            )
            .clearAndSetSemantics { },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = AppearanceHeroDefaults.MockupHorizontalPadding,
                        end = AppearanceHeroDefaults.MockupHorizontalPadding,
                        top = AppearanceHeroDefaults.MockupTopPadding,
                    ),
            ) {
                PreviewBookshelfTopBar()
                Spacer(modifier = Modifier.height(AppearanceHeroDefaults.TopBarToCategoryGap))
                PreviewCategoryFloatingDock()
                Spacer(modifier = Modifier.height(AppearanceHeroDefaults.CategoryToGridGap))
                PreviewBookshelfGridAndListCanvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(AppearanceHeroDefaults.FloatingDockFadeHeight)
                    .background(bottomFadeBrush),
            )

            PreviewFloatingNavDock(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = AppearanceHeroDefaults.FloatingDockBottomPadding),
            )
        }
    }
}

@Composable
private fun PreviewBookshelfTopBar(
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(AppearanceHeroDefaults.TopBarHeight),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = scheme.onSurface,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(AppearanceHeroDefaults.TopBarActionGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AperireIcons.Sort,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(AppearanceHeroDefaults.TopBarActionIconSize),
            )
            Icon(
                imageVector = AperireIcons.MoreVert,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(AppearanceHeroDefaults.TopBarActionIconSize),
            )
        }
    }
}

@Composable
private fun PreviewCategoryFloatingDock(
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(AppearanceHeroDefaults.CategoryDockHeight)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest),
    ) {
        val inset = 3.dp.toPx()
        val pillHeight = (size.height - inset * 2f).coerceAtLeast(1f)
        val activeWidth = 44.dp.toPx().coerceAtMost(size.width * 0.4f)
        drawRoundRect(
            color = scheme.primaryContainer,
            topLeft = Offset(inset, inset),
            size = Size(activeWidth, pillHeight),
            cornerRadius = CornerRadius(pillHeight * 0.5f, pillHeight * 0.5f),
        )

        val labelH = 3.6.dp.toPx()
        val labelTop = (size.height - labelH) * 0.5f
        val activeBarLeft = inset + 8.dp.toPx()
        val activeBarW = 18.dp.toPx()
        drawPillBar(labelTop, activeBarW, labelH, scheme.onPrimaryContainer, left = activeBarLeft)
        drawPillBar(
            top = labelTop + 0.3.dp.toPx(),
            width = 5.5.dp.toPx(),
            height = labelH - 0.6.dp.toPx(),
            color = scheme.onPrimaryContainer.copy(alpha = 0.55f),
            left = activeBarLeft + activeBarW + 3.5.dp.toPx(),
        )

        var cursorX = inset + activeWidth + 11.dp.toPx()
        val inactiveColor = scheme.onSurfaceVariant.copy(alpha = 0.42f)
        val gap = 11.dp.toPx()
        AppearanceHeroDefaults.CategoryInactiveWidthsDp.forEach { widthDp ->
            val barW = widthDp.dp.toPx()
            if (cursorX + barW <= size.width - inset * 2f) {
                drawPillBar(labelTop, barW, labelH, inactiveColor, left = cursorX)
                cursorX += barW + gap
            }
        }
    }
}

@Composable
private fun PreviewBookshelfGridAndListCanvas(
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier = modifier) {
        val coverContainers = listOf(
            scheme.primaryContainer,
            scheme.secondaryContainer,
            scheme.tertiaryContainer,
        )
        val coverAccents = listOf(
            scheme.onPrimaryContainer,
            scheme.onSecondaryContainer,
            scheme.onTertiaryContainer,
        )
        val borderColor = scheme.outlineVariant.copy(alpha = 0.48f)
        val spineShadeColor = scheme.scrim.copy(alpha = 0.12f)
        val borderStroke = Stroke(width = 0.75.dp.toPx())
        val ringStrokeWidth = 1.4.dp.toPx()
        val ringTrackStroke = Stroke(width = ringStrokeWidth)
        val ringFillStroke = Stroke(width = ringStrokeWidth, cap = StrokeCap.Round)

        clipRect {
            // 1. 书架 3 列 Grid 展示
            val columns = AppearanceHeroDefaults.GRID_COLUMNS
            val gridGapPx = AppearanceHeroDefaults.GridBookSpacing.toPx()
            val bookWidthPx = ((size.width - gridGapPx * (columns - 1)) / columns).coerceAtLeast(1f)
            val coverHeightPx = bookWidthPx / AppearanceHeroDefaults.COVER_ASPECT_RATIO

            val titleTopGap = 5.dp.toPx()
            val gridTitleH = 3.8.dp.toPx()
            val gridAuthorH = 2.8.dp.toPx()
            val gridLineGap = 3.dp.toPx()
            val ringSize = 7.5.dp.toPx()

            for (index in 0 until columns) {
                val left = index * (bookWidthPx + gridGapPx)
                val containerColor = coverContainers[index]
                val accentColor = coverAccents[index]
                val spineHighlightColor = resolveSpineHighlightColor(containerColor, scheme.surfaceBright, scheme.onSurface)

                drawPreviewBookCover(
                    topLeft = Offset(left, 0f),
                    coverSize = Size(bookWidthPx, coverHeightPx),
                    containerColor = containerColor,
                    accentColor = accentColor,
                    borderColor = borderColor,
                    spineShadeColor = spineShadeColor,
                    spineHighlightColor = spineHighlightColor,
                    borderStroke = borderStroke,
                    motifVariant = index,
                )

                val textTop = coverHeightPx + titleTopGap
                val innerW = (bookWidthPx - 2.dp.toPx()).coerceAtLeast(0f)
                drawPillBar(
                    top = textTop,
                    width = innerW * AppearanceHeroDefaults.GridTitleFractions[index],
                    height = gridTitleH,
                    color = scheme.onSurface.copy(alpha = 0.78f),
                    left = left + 1.dp.toPx(),
                )
                val secondRowTop = textTop + gridTitleH + gridLineGap
                drawPillBar(
                    top = secondRowTop + (ringSize - gridAuthorH) * 0.5f,
                    width = (innerW - ringSize - 3.5.dp.toPx()).coerceAtLeast(0f) *
                        AppearanceHeroDefaults.GridAuthorFractions[index],
                    height = gridAuthorH,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.48f),
                    left = left + 1.dp.toPx(),
                )
                drawProgressRing(
                    topLeft = Offset(left + bookWidthPx - 1.dp.toPx() - ringSize, secondRowTop),
                    ringSizePx = ringSize,
                    progress = AppearanceHeroDefaults.GridProgressValues[index],
                    trackColor = scheme.surfaceContainerHighest,
                    fillColor = scheme.primary,
                    trackStroke = ringTrackStroke,
                    fillStroke = ringFillStroke,
                )
            }

            // 2. 书架卡片式 List 展示（展示 surfaceBright 表面层级与进度条）
            val gridBottomY = coverHeightPx + titleTopGap + gridTitleH + gridLineGap + ringSize
            val listStartY = gridBottomY + AppearanceHeroDefaults.GridToListGap.toPx()
            val cardHeightPx = AppearanceHeroDefaults.ListCardHeight.toPx()
            val cardGapPx = AppearanceHeroDefaults.ListCardGap.toPx()
            val cardRadius = AppearanceHeroDefaults.ListCardCorner.toPx()
            val cardPadPx = 6.dp.toPx()
            val thumbH = (cardHeightPx - cardPadPx * 2f).coerceAtLeast(1f)
            val thumbW = thumbH * AppearanceHeroDefaults.COVER_ASPECT_RATIO

            val listTitleH = 4.2.dp.toPx()
            val listAuthorH = 3.dp.toPx()
            val listBarH = 3.dp.toPx()

            for (index in 0 until AppearanceHeroDefaults.LIST_CARD_COUNT) {
                val cardTop = listStartY + index * (cardHeightPx + cardGapPx)
                if (cardTop >= size.height) break

                drawRoundRect(
                    color = scheme.surfaceBright,
                    topLeft = Offset(0f, cardTop),
                    size = Size(size.width, cardHeightPx),
                    cornerRadius = CornerRadius(cardRadius, cardRadius),
                )

                val paletteIndex = (index + 2) % coverContainers.size
                val thumbContainer = coverContainers[paletteIndex]
                val thumbAccent = coverAccents[paletteIndex]
                val thumbSpineHighlight = resolveSpineHighlightColor(thumbContainer, scheme.surfaceBright, scheme.onSurface)

                drawPreviewBookCover(
                    topLeft = Offset(cardPadPx, cardTop + cardPadPx),
                    coverSize = Size(thumbW, thumbH),
                    containerColor = thumbContainer,
                    accentColor = thumbAccent,
                    borderColor = borderColor,
                    spineShadeColor = spineShadeColor,
                    spineHighlightColor = thumbSpineHighlight,
                    borderStroke = borderStroke,
                    motifVariant = (index + 1) % 3,
                    cornerRadiusDp = 4.dp.toPx(),
                )

                val textLeft = cardPadPx + thumbW + 8.dp.toPx()
                val textWidth = (size.width - textLeft - cardPadPx - 2.dp.toPx()).coerceAtLeast(0f)
                val titleTop = cardTop + cardPadPx + 2.dp.toPx()
                drawPillBar(
                    top = titleTop,
                    width = textWidth * AppearanceHeroDefaults.ListTitleFractions[index],
                    height = listTitleH,
                    color = scheme.onSurface.copy(alpha = 0.80f),
                    left = textLeft,
                )
                val authorTop = titleTop + listTitleH + 4.dp.toPx()
                drawPillBar(
                    top = authorTop,
                    width = textWidth * AppearanceHeroDefaults.ListAuthorFractions[index],
                    height = listAuthorH,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.48f),
                    left = textLeft,
                )
                val progressTop = cardTop + cardHeightPx - cardPadPx - listBarH - 2.dp.toPx()
                drawPillBar(
                    top = progressTop,
                    width = textWidth,
                    height = listBarH,
                    color = scheme.surfaceContainerHighest,
                    left = textLeft,
                )
                drawPillBar(
                    top = progressTop,
                    width = textWidth * AppearanceHeroDefaults.ListProgressValues[index],
                    height = listBarH,
                    color = scheme.primary,
                    left = textLeft,
                )
            }
        }
    }
}

@Composable
private fun PreviewFloatingNavDock(
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val hairlineColor = scheme.outlineVariant.copy(alpha = AppearanceHeroDefaults.FLOATING_DOCK_HAIRLINE_ALPHA)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(AppearanceHeroDefaults.FloatingDockGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = scheme.surfaceContainerHighest,
            modifier = Modifier
                .height(AppearanceHeroDefaults.FloatingDockHeight)
                .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Panel)
                .border(AppearanceHeroDefaults.FloatingDockHairlineWidth, hairlineColor, CircleShape),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = AppearanceHeroDefaults.FloatingDockInnerPadding),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .height(AppearanceHeroDefaults.FloatingDockActiveTabHeight)
                        .clip(CircleShape)
                        .background(scheme.secondaryContainer)
                        .padding(horizontal = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = AperireIcons.MenuBook,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(AppearanceHeroDefaults.FloatingDockTabIconSize),
                    )
                    Box(
                        modifier = Modifier
                            .width(AppearanceHeroDefaults.FloatingDockActiveLabelWidth)
                            .height(AppearanceHeroDefaults.FloatingDockActiveLabelHeight)
                            .clip(CircleShape)
                            .background(scheme.onSecondaryContainer),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(AppearanceHeroDefaults.FloatingDockActiveTabHeight),
                ) {
                    Icon(
                        imageVector = AperireIcons.History,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(AppearanceHeroDefaults.FloatingDockTabIconSize),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(AppearanceHeroDefaults.FloatingDockActiveTabHeight),
                ) {
                    Icon(
                        imageVector = AperireIcons.Settings,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(AppearanceHeroDefaults.FloatingDockTabIconSize),
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = scheme.surfaceContainerHighest,
            modifier = Modifier
                .size(AppearanceHeroDefaults.FloatingDockHeight)
                .aperireDropShadow(shape = CircleShape, level = AperireShadowLevel.Panel)
                .border(AppearanceHeroDefaults.FloatingDockHairlineWidth, hairlineColor, CircleShape),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AperireIcons.Search,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(AppearanceHeroDefaults.FloatingDockSearchIconSize),
                )
            }
        }
    }
}

// endregion

// region 4. 封面与微缩几何绘制

private fun resolveSpineHighlightColor(
    containerColor: Color,
    surfaceBright: Color,
    onSurface: Color,
): Color = if (containerColor.luminance() > 0.5f) {
    surfaceBright.copy(alpha = 0.32f)
} else {
    onSurface.copy(alpha = 0.14f)
}

@Suppress("LongParameterList")
private fun DrawScope.drawPreviewBookCover(
    topLeft: Offset,
    coverSize: Size,
    containerColor: Color,
    accentColor: Color,
    borderColor: Color,
    spineShadeColor: Color,
    spineHighlightColor: Color,
    borderStroke: Stroke,
    motifVariant: Int,
    cornerRadiusDp: Float = 5.5.dp.toPx(),
) {
    val cornerRadius = CornerRadius(cornerRadiusDp, cornerRadiusDp)

    drawRoundRect(
        color = containerColor,
        topLeft = topLeft,
        size = coverSize,
        cornerRadius = cornerRadius,
    )

    val spineX = topLeft.x + coverSize.width * 0.09f
    val spineShadeW = (coverSize.width * 0.025f).coerceAtLeast(1.dp.toPx())
    val spineInsetY = (coverSize.height * 0.03f).coerceAtLeast(1.dp.toPx())
    drawRect(
        color = spineShadeColor,
        topLeft = Offset(spineX, topLeft.y + spineInsetY),
        size = Size(spineShadeW, coverSize.height - spineInsetY * 2f),
    )
    drawRect(
        color = spineHighlightColor,
        topLeft = Offset(spineX + spineShadeW, topLeft.y + spineInsetY),
        size = Size(0.8.dp.toPx(), coverSize.height - spineInsetY * 2f),
    )

    val contentLeft = topLeft.x + coverSize.width * 0.22f
    val contentWidth = coverSize.width * 0.64f
    val barH = (coverSize.height * 0.038f).coerceAtLeast(1.8.dp.toPx())
    val subBarH = (coverSize.height * 0.028f).coerceAtLeast(1.4.dp.toPx())

    when (motifVariant) {
        0 -> {
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.16f,
                width = contentWidth * 0.78f,
                height = barH,
                color = accentColor.copy(alpha = 0.72f),
                left = contentLeft,
            )
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.26f,
                width = contentWidth * 0.48f,
                height = subBarH,
                color = accentColor.copy(alpha = 0.42f),
                left = contentLeft,
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.18f),
                radius = coverSize.width * 0.19f,
                center = Offset(
                    x = topLeft.x + coverSize.width * 0.56f,
                    y = topLeft.y + coverSize.height * 0.66f,
                ),
            )
        }
        1 -> {
            drawRoundRect(
                color = accentColor.copy(alpha = 0.16f),
                topLeft = Offset(contentLeft, topLeft.y + coverSize.height * 0.18f),
                size = Size(contentWidth, coverSize.height * 0.42f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            )
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.72f,
                width = contentWidth * 0.82f,
                height = barH,
                color = accentColor.copy(alpha = 0.68f),
                left = contentLeft,
            )
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.81f,
                width = contentWidth * 0.46f,
                height = subBarH,
                color = accentColor.copy(alpha = 0.38f),
                left = contentLeft,
            )
        }
        else -> {
            drawRoundRect(
                color = accentColor.copy(alpha = 0.22f),
                topLeft = Offset(contentLeft, topLeft.y + coverSize.height * 0.14f),
                size = Size(contentWidth * 0.44f, coverSize.height * 0.16f),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            )
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.46f,
                width = contentWidth * 0.84f,
                height = barH,
                color = accentColor.copy(alpha = 0.72f),
                left = contentLeft,
            )
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.56f,
                width = contentWidth * 0.60f,
                height = barH,
                color = accentColor.copy(alpha = 0.50f),
                left = contentLeft,
            )
            drawPillBar(
                top = topLeft.y + coverSize.height * 0.78f,
                width = contentWidth * 0.38f,
                height = subBarH,
                color = accentColor.copy(alpha = 0.36f),
                left = contentLeft,
            )
        }
    }

    drawRoundRect(
        color = borderColor,
        topLeft = topLeft,
        size = coverSize,
        cornerRadius = cornerRadius,
        style = borderStroke,
    )
}

private fun DrawScope.drawProgressRing(
    topLeft: Offset,
    ringSizePx: Float,
    progress: Float,
    trackColor: Color,
    fillColor: Color,
    trackStroke: Stroke,
    fillStroke: Stroke,
) {
    val ringSize = Size(ringSizePx, ringSizePx)
    drawArc(
        color = trackColor,
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = topLeft,
        size = ringSize,
        style = trackStroke,
    )
    drawArc(
        color = fillColor,
        startAngle = -90f,
        sweepAngle = 360f * progress.coerceIn(0f, 1f),
        useCenter = false,
        topLeft = topLeft,
        size = ringSize,
        style = fillStroke,
    )
}

private fun DrawScope.drawPillBar(
    top: Float,
    width: Float,
    height: Float,
    color: Color,
    left: Float = 0f,
) {
    if (width <= 0f) return
    val radius = height * 0.5f
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius, radius),
    )
}

@Preview(name = "Appearance Hero - Light", showBackground = true, widthDp = 411, heightDp = 520)
@Composable
private fun AppearanceHeroLightPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Light)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer),
        ) {
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.Light,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 24.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Preview(name = "Appearance Hero - System", showBackground = true, widthDp = 411, heightDp = 520)
@Composable
private fun AppearanceHeroSystemPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.System)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer),
        ) {
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.System,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 24.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Preview(
    name = "Appearance Hero - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 520,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AppearanceHeroDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer),
        ) {
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.Dark,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 24.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Preview(
    name = "Appearance Hero - AMOLED Pure Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 520,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AppearanceHeroAmoledPreview() {
    AperireTheme(
        appearanceSettings = AppearanceSettings(
            darkMode = DarkModePreference.Dark,
            amoledDark = true,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer),
        ) {
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.Dark,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 24.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

// endregion
