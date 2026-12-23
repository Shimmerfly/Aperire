package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.BotanicalAtmosphereBackdrop
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.rememberThrottledAmbientClock
import kotlin.math.roundToInt

// region 1. 入口与契约

private object AppearanceHeroDefaults {
    val MockupWidth = 234.dp
    val MockupHeight = 394.dp
    val MockupFrameShape = RoundedCornerShape(32.dp)
    val MockupCardShape = RoundedCornerShape(17.dp)
    val MockupSubCardShape = RoundedCornerShape(13.dp)
    val MockupCoverShape = RoundedCornerShape(6.dp)
    val MockupDockCircleSize = 32.dp
    val MockupDockPillHeight = 34.dp

    val MockupToDockGap = 14.dp
    val DockHeight = 46.dp
    val DockInnerPadding = 4.dp
    val CelestialIconSize = 18.dp

    val ExcerptLineFractions = floatArrayOf(0.92f, 0.78f, 0.55f)
    const val MOCKUP_PROGRESS_RATIO = 0.68f
    const val MOCKUP_SKELETON_ALPHA = 0.5f
    const val MOCKUP_DOCK_SURFACE_ALPHA = 0.94f

    const val BACKDROP_INTENSITY = 0.92f
    const val BACKDROP_AMOLED_INTENSITY = 0.72f
    const val REVEAL_SLIDE_START = 0.3f
    const val SUN_RAY_COUNT = 8
}

/**
 * 复用历史/漫游页同款自然天光引擎的全屏背景：
 * 浅色呈现清朗日光（Day）、深色呈现静谧月光（Night）、跟随系统按当前明暗映射晨曦/暮色（Dawn / Dusk）。
 */
@Composable
internal fun AppearanceAtmosphereBackdrop(
    selectedDarkMode: DarkModePreference,
    amoledDark: Boolean,
    scrollOffsetPx: () -> Float,
    modifier: Modifier = Modifier,
) {
    val systemInDark = isSystemInDarkTheme()
    val effectiveDark = resolveEffectiveDark(selectedDarkMode, systemInDark)
    val ambientSecondsState = rememberThrottledAmbientClock()
    val timeOfDay = when (selectedDarkMode) {
        DarkModePreference.Light -> ReadingTimeOfDay.Day
        DarkModePreference.Dark -> ReadingTimeOfDay.Night
        DarkModePreference.System -> if (systemInDark) ReadingTimeOfDay.Dusk else ReadingTimeOfDay.Dawn
    }
    val intensityScale = if (effectiveDark && amoledDark) {
        AppearanceHeroDefaults.BACKDROP_AMOLED_INTENSITY
    } else {
        AppearanceHeroDefaults.BACKDROP_INTENSITY
    }

    BotanicalAtmosphereBackdrop(
        ambientSeconds = { ambientSecondsState.value },
        scrollOffsetPx = scrollOffsetPx,
        timeOfDay = timeOfDay,
        intensityScale = intensityScale,
        modifier = modifier,
    )
}

/**
 * 外观设置无边框 Hero 前景：微缩手机预览 + 底部三态胶囊切换器。
 */
@Composable
internal fun AppearanceHeroForeground(
    selectedDarkMode: DarkModePreference,
    onSelectDarkMode: (DarkModePreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    val systemInDark = isSystemInDarkTheme()
    val effectiveDark = resolveEffectiveDark(selectedDarkMode, systemInDark)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AperirePhoneMockupCard(effectiveDark = effectiveDark)

        Spacer(modifier = Modifier.height(AppearanceHeroDefaults.MockupToDockGap))

        CelestialThemeModeDock(
            selectedMode = selectedDarkMode,
            effectiveDark = effectiveDark,
            onSelectMode = onSelectDarkMode,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// endregion

// region 2. 悬浮三态胶囊切换器

@Composable
private fun CelestialThemeModeDock(
    selectedMode: DarkModePreference,
    effectiveDark: Boolean,
    onSelectMode: (DarkModePreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    val modes = DarkModePreference.entries
    val selectedIndex = modes.indexOf(selectedMode).coerceAtLeast(0)
    var lastCommittedIndex by remember { mutableStateOf(selectedIndex) }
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

    val dockBackground = if (effectiveDark) {
        scheme.surfaceContainerHigh.copy(alpha = 0.84f)
    } else {
        scheme.surfaceBright.copy(alpha = 0.90f)
    }
    val dockBorderBrush = remember(scheme, effectiveDark) {
        Brush.verticalGradient(
            colors = listOf(
                scheme.onSurface.copy(alpha = if (effectiveDark) 0.14f else 0.08f),
                scheme.outlineVariant.copy(alpha = if (effectiveDark) 0.48f else 0.58f),
            ),
        )
    }
    val indicatorBrush = remember(scheme) {
        Brush.horizontalGradient(
            colors = listOf(
                scheme.primary,
                lerp(scheme.primary, scheme.tertiary, 0.24f),
            ),
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .height(AppearanceHeroDefaults.DockHeight)
            .clip(CircleShape)
            .background(dockBackground)
            .border(1.dp, dockBorderBrush, CircleShape)
            .padding(AppearanceHeroDefaults.DockInnerPadding)
            .selectableGroup(),
    ) {
        val density = LocalDensity.current
        val innerWidthPx = with(density) { maxWidth.toPx() }
        val slotWidth = maxWidth / modes.size
        val slotWidthPx = innerWidthPx / modes.size

        Box(
            modifier = Modifier
                .offset {
                    val isRevealing = revealController?.isRevealing == true
                    val displayIndex = if (isRevealing && revealController != null) {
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
                .background(indicatorBrush)
                .border(
                    width = 0.75.dp,
                    color = scheme.onPrimary.copy(alpha = 0.18f),
                    shape = CircleShape,
                ),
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
                        modifier = Modifier.size(AppearanceHeroDefaults.CelestialIconSize),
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

// region 3. 微缩手机预览与几何绘制

@Composable
private fun AperirePhoneMockupCard(
    effectiveDark: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val frameBorderBrush = remember(scheme, effectiveDark) {
        Brush.verticalGradient(
            colors = listOf(
                scheme.outlineVariant.copy(alpha = if (effectiveDark) 0.90f else 0.78f),
                scheme.outlineVariant.copy(alpha = if (effectiveDark) 0.65f else 0.92f),
            ),
        )
    }

    Surface(
        shape = AppearanceHeroDefaults.MockupFrameShape,
        color = scheme.canvasContainer,
        modifier = Modifier
            .width(AppearanceHeroDefaults.MockupWidth)
            .height(AppearanceHeroDefaults.MockupHeight)
            .border(1.5.dp, frameBorderBrush, AppearanceHeroDefaults.MockupFrameShape)
            .clearAndSetSemantics { },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(AperireListSpacing.BlockGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(scheme.primaryContainer),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Search,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                // 主推书籍卡片：封面 + Canvas 绘制标题/副标题/进度条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppearanceHeroDefaults.MockupCardShape)
                        .background(scheme.surfaceBright)
                        .padding(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .height(42.dp)
                            .clip(AppearanceHeroDefaults.MockupCoverShape)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = AperireIcons.MenuBook,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(9.dp))
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(23.dp),
                    ) {
                        val titleH = 5.5.dp.toPx()
                        val subH = 3.8.dp.toPx()
                        val gap = 4.8.dp.toPx()
                        drawPillBar(0f, 74.dp.toPx().coerceAtMost(size.width), titleH, scheme.onSurface)
                        drawPillBar(titleH + gap, 48.dp.toPx().coerceAtMost(size.width), subH, scheme.onSurfaceVariant)
                        val trackTop = titleH + subH + gap * 2f
                        drawPillBar(trackTop, size.width, subH, scheme.surfaceContainerHighest)
                        drawPillBar(
                            trackTop,
                            size.width * AppearanceHeroDefaults.MOCKUP_PROGRESS_RATIO,
                            subH,
                            scheme.primary,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MockupMiniBookItem(accentColor = scheme.secondaryContainer, modifier = Modifier.weight(1f))
                    MockupMiniBookItem(accentColor = scheme.tertiaryContainer, modifier = Modifier.weight(1f))
                }

                val skeletonColor = scheme.onSurfaceVariant.copy(alpha = AppearanceHeroDefaults.MOCKUP_SKELETON_ALPHA)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AppearanceHeroDefaults.MockupSubCardShape)
                        .background(scheme.surfaceBright)
                        .padding(9.dp)
                        .height(21.dp),
                ) {
                    val lineH = 3.8.dp.toPx()
                    val step = lineH + 4.8.dp.toPx()
                    AppearanceHeroDefaults.ExcerptLineFractions.forEachIndexed { idx, fraction ->
                        drawPillBar(idx * step, size.width * fraction, lineH, skeletonColor)
                    }
                }
            }

            // 底部浮动 Dock
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                MockupDockCircle(
                    icon = AperireIcons.Search,
                    containerColor = scheme.surfaceContainerHighest.copy(
                        alpha = AppearanceHeroDefaults.MOCKUP_DOCK_SURFACE_ALPHA,
                    ),
                    iconTint = scheme.primary,
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(AppearanceHeroDefaults.MockupDockPillHeight)
                        .clip(CircleShape)
                        .background(scheme.surfaceContainerHigh)
                        .border(1.dp, scheme.outlineVariant, CircleShape),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AperireIcons.MenuBook, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(14.dp))
                    Icon(AperireIcons.History, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Icon(AperireIcons.Settings, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                }

                MockupDockCircle(
                    icon = AperireIcons.AutoStories,
                    containerColor = scheme.primaryContainer,
                    iconTint = scheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun MockupDockCircle(
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AppearanceHeroDefaults.MockupDockCircleSize)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun MockupMiniBookItem(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Canvas(
        modifier = modifier
            .height(58.dp)
            .clip(AppearanceHeroDefaults.MockupSubCardShape)
            .background(scheme.surfaceBright)
            .padding(7.dp),
    ) {
        val coverW = 21.dp.toPx()
        val coverH = 32.dp.toPx()
        val coverTop = (size.height - coverH) * 0.5f
        val coverRadius = 4.dp.toPx()
        drawRoundRect(
            color = accentColor,
            topLeft = Offset(0f, coverTop),
            size = Size(coverW, coverH),
            cornerRadius = CornerRadius(coverRadius, coverRadius),
        )
        val textX = coverW + 6.dp.toPx()
        val bar1H = 4.5.dp.toPx()
        val bar2H = 3.dp.toPx()
        val gap = 4.dp.toPx()
        val textTop = (size.height - (bar1H + gap + bar2H)) * 0.5f
        drawPillBar(textTop, 34.dp.toPx().coerceAtMost(size.width - textX), bar1H, scheme.onSurface, left = textX)
        drawPillBar(textTop + bar1H + gap, 22.dp.toPx().coerceAtMost(size.width - textX), bar2H, scheme.onSurfaceVariant, left = textX)
    }
}

private fun resolveEffectiveDark(
    selectedDarkMode: DarkModePreference,
    systemInDark: Boolean,
): Boolean = when (selectedDarkMode) {
    DarkModePreference.System -> systemInDark
    DarkModePreference.Light -> false
    DarkModePreference.Dark -> true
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

@Preview(name = "Appearance Hero - Light", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
private fun AppearanceHeroLightPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Light)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer),
        ) {
            AppearanceAtmosphereBackdrop(
                selectedDarkMode = DarkModePreference.Light,
                amoledDark = false,
                scrollOffsetPx = { 0f },
            )
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.Light,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 128.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Preview(name = "Appearance Hero - System", showBackground = true, widthDp = 411, heightDp = 640)
@Composable
private fun AppearanceHeroSystemPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.System)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.canvasContainer),
        ) {
            AppearanceAtmosphereBackdrop(
                selectedDarkMode = DarkModePreference.System,
                amoledDark = false,
                scrollOffsetPx = { 0f },
            )
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.System,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 128.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Preview(
    name = "Appearance Hero - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 640,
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
            AppearanceAtmosphereBackdrop(
                selectedDarkMode = DarkModePreference.Dark,
                amoledDark = false,
                scrollOffsetPx = { 0f },
            )
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.Dark,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 128.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

@Preview(
    name = "Appearance Hero - AMOLED Pure Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 640,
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
            AppearanceAtmosphereBackdrop(
                selectedDarkMode = DarkModePreference.Dark,
                amoledDark = true,
                scrollOffsetPx = { 0f },
            )
            AppearanceHeroForeground(
                selectedDarkMode = DarkModePreference.Dark,
                onSelectDarkMode = {},
                modifier = Modifier.padding(top = 128.dp, start = 16.dp, end = 16.dp),
            )
        }
    }
}

// endregion
