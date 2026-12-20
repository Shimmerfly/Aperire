package com.dollchestra.aperire.ui.designsystem.kit

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ChipColors
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

// region 1. 入口与契约

enum class AperireChipSurfaceStyle {
    /** 表单、弹窗、面板内的标准容器样式。 */
    Standard,

    /** 悬浮在内容画布之上的高不透明度容器样式，搭配动态圆角阴影防止与底层内容粘连。 */
    Floating,
}

enum class AperireChipTone {
    Secondary,
    Primary,
}

private object AperireChipDefaults {
    val CompactHeight: Dp = 28.dp
    val CompactHorizontalPadding: Dp = 6.dp
    const val CompactUnselectedAlpha: Float = 0.65f
    val IconSize: Dp = FilterChipDefaults.IconSize
    val CompactIconSize: Dp = 15.dp
    val TrailingActionHitSize: Dp = 28.dp
    val MenuMaxLabelWidth: Dp = 160.dp

    /** 非聚焦 Popup 接收 ACTION_OUTSIDE 与锚点 Chip 接收同一笔 ACTION_DOWN 的窗口期阈值（ms）。 */
    const val SameTapDismissWindowMs: Long = 64L
    const val SuppressToggleMaxAgeMs: Long = 600L

    val FloatingBorderWidth: Dp = 0.5.dp
    const val FloatingBorderAlpha: Float = 0.55f

    val MorphCornerUnselected: Dp = 12.dp
    val MorphCornerPressed: Dp = 8.dp
    val MorphCornerSelected: Dp = 16.dp
    val CompactCornerUnselected: Dp = 10.dp
    val CompactCornerPressed: Dp = 6.dp
    val CompactCornerSelected: Dp = 14.dp

    // 显式锁定 M3 1.5.0 官方 Chip 默认圆角（12dp / 8dp），避免 ExpressiveShapes.medium=18dp 在 32dp 高度下被夹逼为恒定药丸。
    val UnselectedShape: Shape = RoundedCornerShape(MorphCornerUnselected)
    val PressedShape: Shape = RoundedCornerShape(MorphCornerPressed)

}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AperireFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    showSelectedCheck: Boolean = true,
    trailingIcon: (@Composable () -> Unit)? = null,
    surfaceStyle: AperireChipSurfaceStyle = AperireChipSurfaceStyle.Standard,
    tone: AperireChipTone = AperireChipTone.Secondary,
    labelTextAlign: TextAlign? = null,
    maxLabelWidth: Dp = Dp.Unspecified,
) {
    val haptics = AperireHaptics.current
    AperireFilterChipImpl(
        label = label,
        selected = selected,
        onClick = {
            haptics.toggle(!selected)
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        showSelectedCheck = showSelectedCheck,
        trailingIcon = trailingIcon,
        surfaceStyle = surfaceStyle,
        tone = tone,
        labelTextAlign = labelTextAlign,
        maxLabelWidth = maxLabelWidth,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AperireFilterChipImpl(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
    leadingIcon: ImageVector?,
    showSelectedCheck: Boolean,
    trailingIcon: (@Composable () -> Unit)?,
    surfaceStyle: AperireChipSurfaceStyle,
    tone: AperireChipTone,
    labelTextAlign: TextAlign?,
    maxLabelWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val resolvedLeadingIcon: (@Composable () -> Unit)? = when {
        leadingIcon != null -> {
            {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(AperireChipDefaults.IconSize),
                )
            }
        }
        selected && showSelectedCheck -> {
            {
                Icon(
                    imageVector = AperireIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(AperireChipDefaults.IconSize),
                )
            }
        }
        else -> null
    }

    val labelContent: @Composable () -> Unit = {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = labelTextAlign,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .then(if (labelTextAlign != null) Modifier.fillMaxWidth() else Modifier)
                .then(if (maxLabelWidth != Dp.Unspecified) Modifier.widthIn(max = maxLabelWidth) else Modifier),
        )
    }
    val colors = filterChipColorsFor(surfaceStyle, tone)
    val border = filterChipBorderFor(surfaceStyle, enabled, selected)

    if (surfaceStyle == AperireChipSurfaceStyle.Floating) {
        val interactionSource = remember { MutableInteractionSource() }
        val floatingShape = rememberChipMorphShape(
            interactionSource = interactionSource,
            selected = selected,
        )
        FilterChip(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
            shape = floatingShape,
            interactionSource = interactionSource,
            colors = colors,
            elevation = FilterChipDefaults.filterChipElevation(),
            border = border,
            leadingIcon = resolvedLeadingIcon,
            trailingIcon = trailingIcon,
            label = labelContent,
            modifier = modifier.aperireDropShadow(shape = floatingShape, level = AperireShadowLevel.Subtle),
        )
    } else {
        FilterChip(
            selected = selected,
            onClick = onClick,
            enabled = enabled,
            shapes = aperireFilterChipShapes(),
            colors = colors,
            elevation = FilterChipDefaults.filterChipElevation(),
            border = border,
            leadingIcon = resolvedLeadingIcon,
            trailingIcon = trailingIcon,
            label = labelContent,
            modifier = modifier,
        )
    }
}

/**
 * 单选菜单型筛选 Chip：未选态展示占位名与旋转下拉箭头，选中态自动形变为药丸并切换尾部 `×` 一键清除，
 * 点击 Chip 主体仍可再次展开菜单直接切换选项。
 */
@Composable
fun <T> AperireMenuFilterChip(
    placeholderLabel: String,
    selectedValue: T?,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
    allOptionLabel: String = stringResource(R.string.search_filter_all),
    surfaceStyle: AperireChipSurfaceStyle = AperireChipSurfaceStyle.Standard,
    tone: AperireChipTone = AperireChipTone.Secondary,
    menuDirection: PopoverDirection = PopoverDirection.Auto,
    menuAlignment: PopoverAlignment = PopoverAlignment.Start,
    menuFocusable: Boolean = true,
) {
    val haptics = AperireHaptics.current
    val selected = selectedValue != null
    var expanded by remember { mutableStateOf(false) }
    val dismissGuard = remember { MenuDismissGuard() }
    val activeLabel = selectedValue?.let { optionLabel(it) } ?: placeholderLabel
    val clearContentDescription = stringResource(R.string.search_filter_clear, placeholderLabel)

    // 在 Initial 通道同步捕获 ACTION_DOWN，绕开外层 horizontalScroll 对 PressInteraction 的 100ms 延迟与协程时序差。
    val chipModifier = if (menuFocusable) {
        Modifier
    } else {
        Modifier.pointerInput(menuFocusable) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                        val now = SystemClock.uptimeMillis()
                        val justDismissedByOutside =
                            now - dismissGuard.lastOutsideDismissUptimeMs <= AperireChipDefaults.SameTapDismissWindowMs
                        dismissGuard.suppressNextToggle = expanded || justDismissedByOutside
                        dismissGuard.lastDownUptimeMs = now
                    }
                    if (event.changes.any { it.changedToUpIgnoreConsumed() }) {
                        dismissGuard.lastUpUptimeMs = SystemClock.uptimeMillis()
                    }
                }
            }
        }
    }

    Box(modifier = modifier) {
        AperireFilterChipImpl(
            label = activeLabel,
            selected = selected,
            onClick = {
                val now = SystemClock.uptimeMillis()
                val sameGestureCompleted = dismissGuard.lastUpUptimeMs > 0L &&
                    dismissGuard.lastUpUptimeMs >= dismissGuard.lastDownUptimeMs &&
                    now - dismissGuard.lastUpUptimeMs <= AperireChipDefaults.SameTapDismissWindowMs
                val shouldSuppress = dismissGuard.suppressNextToggle &&
                    (
                        sameGestureCompleted ||
                            now - dismissGuard.lastDownUptimeMs <= AperireChipDefaults.SuppressToggleMaxAgeMs
                    )
                dismissGuard.reset()
                haptics.click()
                expanded = if (shouldSuppress) {
                    false
                } else {
                    !expanded
                }
            },
            modifier = chipModifier,
            enabled = true,
            leadingIcon = null,
            showSelectedCheck = false,
            surfaceStyle = surfaceStyle,
            tone = tone,
            labelTextAlign = null,
            maxLabelWidth = AperireChipDefaults.MenuMaxLabelWidth,
            trailingIcon = {
                if (selected) {
                    ChipRemoveActionIcon(
                        contentDescription = clearContentDescription,
                        onClick = {
                            dismissGuard.reset()
                            haptics.click()
                            expanded = false
                            onSelect(null)
                        },
                    )
                } else {
                    val arrowRotationState = animateFloatAsState(
                        targetValue = if (expanded) 180f else 0f,
                        animationSpec = MotionTokens.SnappyNoBounceFloat,
                        label = "aperire_menu_chip_arrow",
                    )
                    Icon(
                        imageVector = AperireIcons.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(AperireChipDefaults.IconSize)
                            .graphicsLayer { rotationZ = arrowRotationState.value },
                    )
                }
            },
        )

        ExpressiveMenuTheme {
            ExpressiveMenuPopup(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                direction = menuDirection,
                alignment = menuAlignment,
                focusable = menuFocusable,
                onOutsideDismiss = {
                    dismissGuard.lastOutsideDismissUptimeMs = SystemClock.uptimeMillis()
                },
            ) {
                ScrollableMenuGroup(
                    maxHeight = ExpressiveMenuDefaults.MaxHeight,
                    shapes = MenuDefaults.groupShapes(),
                ) {
                    val entries: List<T?> = listOf(null) + options
                    entries.forEachIndexed { index, option ->
                        ExpressiveSelectableMenuItem(
                            text = { Text(if (option == null) allOptionLabel else optionLabel(option)) },
                            selected = if (option == null) selectedValue == null else option == selectedValue,
                            onClick = {
                                onSelect(option)
                                expanded = false
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = entries.size),
                            selectedLeadingIcon = {
                                Icon(
                                    AperireIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AperireInputChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: ImageVector? = null,
    onRemove: (() -> Unit)? = null,
    removeContentDescription: String? = null,
    surfaceStyle: AperireChipSurfaceStyle = AperireChipSurfaceStyle.Standard,
    maxLabelWidth: Dp = Dp.Unspecified,
) {
    val haptics = AperireHaptics.current

    val onChipClick = {
        haptics.toggle(!selected)
        onClick()
    }
    val colors = inputChipColorsFor(surfaceStyle)
    val border = inputChipBorderFor(surfaceStyle, enabled = true, selected = selected)
    val leadingContent: (@Composable () -> Unit)? = leadingIcon?.let { icon ->
        {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AperireChipDefaults.CompactIconSize),
            )
        }
    }
    val trailingContent: (@Composable () -> Unit)? = onRemove?.let { removeAction ->
        {
            ChipRemoveActionIcon(
                contentDescription = removeContentDescription,
                onClick = {
                    haptics.click()
                    removeAction()
                },
            )
        }
    }
    val labelContent: @Composable () -> Unit = {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (maxLabelWidth != Dp.Unspecified) {
                Modifier.widthIn(max = maxLabelWidth)
            } else {
                Modifier
            },
        )
    }

    if (surfaceStyle == AperireChipSurfaceStyle.Floating) {
        val interactionSource = remember { MutableInteractionSource() }
        val floatingShape = rememberChipMorphShape(
            interactionSource = interactionSource,
            selected = selected,
        )
        InputChip(
            selected = selected,
            onClick = onChipClick,
            enabled = true,
            shape = floatingShape,
            interactionSource = interactionSource,
            colors = colors,
            elevation = InputChipDefaults.inputChipElevation(),
            border = border,
            leadingIcon = leadingContent,
            trailingIcon = trailingContent,
            label = labelContent,
            modifier = modifier.aperireDropShadow(shape = floatingShape, level = AperireShadowLevel.Subtle),
        )
    } else {
        InputChip(
            selected = selected,
            onClick = onChipClick,
            enabled = true,
            shapes = aperireInputChipShapes(),
            colors = colors,
            elevation = InputChipDefaults.inputChipElevation(),
            border = border,
            leadingIcon = leadingContent,
            trailingIcon = trailingContent,
            label = labelContent,
            modifier = modifier,
        )
    }
}

@Composable
fun AperireSuggestionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    surfaceStyle: AperireChipSurfaceStyle = AperireChipSurfaceStyle.Standard,
    maxLabelWidth: Dp = Dp.Unspecified,
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val shape = rememberChipMorphShape(interactionSource = interactionSource, selected = false)

    SuggestionChip(
        onClick = {
            haptics.click()
            onClick()
        },
        enabled = enabled,
        shape = shape,
        interactionSource = interactionSource,
        colors = suggestionChipColorsFor(surfaceStyle),
        elevation = SuggestionChipDefaults.suggestionChipElevation(),
        border = suggestionChipBorderFor(surfaceStyle, enabled),
        icon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(AperireChipDefaults.CompactIconSize),
                )
            }
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (maxLabelWidth != Dp.Unspecified) {
                    Modifier.widthIn(max = maxLabelWidth)
                } else {
                    Modifier
                },
            )
        },
        modifier = if (surfaceStyle == AperireChipSurfaceStyle.Floating) {
            modifier.aperireDropShadow(shape = shape, level = AperireShadowLevel.Subtle)
        } else {
            modifier
        },
    )
}

/**
 * 紧凑等宽预设 Chip（28dp 高度），用于阅读器等单行多档预设条，保留按压与选中态圆角形变并避免窄列文字被默认内边距裁切。
 */
@Composable
fun AperireCompactFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val shape = rememberChipMorphShape(
        interactionSource = interactionSource,
        selected = selected,
        unselectedCorner = AperireChipDefaults.CompactCornerUnselected,
        pressedCorner = AperireChipDefaults.CompactCornerPressed,
        selectedCorner = AperireChipDefaults.CompactCornerSelected,
    )

    val containerColorState = animateColorAsState(
        targetValue = if (selected) {
            colors.primaryContainer
        } else {
            colors.surfaceContainerHighest.copy(alpha = AperireChipDefaults.CompactUnselectedAlpha)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "aperire_compact_chip_container",
    )
    val contentColorState = animateColorAsState(
        targetValue = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "aperire_compact_chip_content",
    )
    val baseStyle = MaterialTheme.typography.labelSmall
    val textStyle = remember(baseStyle, selected) {
        baseStyle.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(AperireChipDefaults.CompactHeight)
            .clip(shape)
            .drawBehind { drawRect(containerColorState.value) }
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.Tab,
                onClick = {
                    haptics.click()
                    onClick()
                },
            )
            .padding(horizontal = AperireChipDefaults.CompactHorizontalPadding),
    ) {
        BasicText(
            text = label,
            style = textStyle,
            color = { contentColorState.value },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// endregion

// region 2. 内部绘制、动态圆角与样式解析

private class MenuDismissGuard {
    var lastOutsideDismissUptimeMs: Long = 0L
    var lastDownUptimeMs: Long = 0L
    var lastUpUptimeMs: Long = 0L
    var suppressNextToggle: Boolean = false

    fun reset() {
        suppressNextToggle = false
        lastOutsideDismissUptimeMs = 0L
        lastDownUptimeMs = 0L
        lastUpUptimeMs = 0L
    }
}

@Composable
private fun ChipRemoveActionIcon(
    contentDescription: String?,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AperireChipDefaults.TrailingActionHitSize)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
    ) {
        Icon(
            imageVector = AperireIcons.Close,
            contentDescription = contentDescription,
            modifier = Modifier.size(AperireChipDefaults.CompactIconSize),
        )
    }
}

@Stable
private class DynamicCornerShape(
    private val cornerRadiusState: State<Dp>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radiusPx = with(density) { cornerRadiusState.value.toPx() }
            .coerceIn(0f, minOf(size.width, size.height) / 2f)
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radiusPx)))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun aperireFilterChipShapes(): ChipShapes = FilterChipDefaults.shapes(
    shape = AperireChipDefaults.UnselectedShape,
    pressedShape = AperireChipDefaults.PressedShape,
    selectedShape = CircleShape,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun aperireInputChipShapes(): ChipShapes = InputChipDefaults.shapes(
    shape = AperireChipDefaults.UnselectedShape,
    pressedShape = AperireChipDefaults.PressedShape,
    selectedShape = CircleShape,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberChipMorphShape(
    interactionSource: MutableInteractionSource,
    selected: Boolean,
    unselectedCorner: Dp = AperireChipDefaults.MorphCornerUnselected,
    pressedCorner: Dp = AperireChipDefaults.MorphCornerPressed,
    selectedCorner: Dp = AperireChipDefaults.MorphCornerSelected,
): Shape {
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetCorner = when {
        isPressed -> pressedCorner
        selected -> selectedCorner
        else -> unselectedCorner
    }
    val cornerRadiusState = animateDpAsState(
        targetValue = targetCorner,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "aperire_chip_corner_morph",
    )
    return remember(cornerRadiusState) { DynamicCornerShape(cornerRadiusState) }
}

@Composable
private fun selectedContainerColor(tone: AperireChipTone): Color = when (tone) {
    AperireChipTone.Secondary -> MaterialTheme.colorScheme.secondaryContainer
    AperireChipTone.Primary -> MaterialTheme.colorScheme.primaryContainer
}

@Composable
private fun selectedContentColor(tone: AperireChipTone): Color = when (tone) {
    AperireChipTone.Secondary -> MaterialTheme.colorScheme.onSecondaryContainer
    AperireChipTone.Primary -> MaterialTheme.colorScheme.onPrimaryContainer
}

@Composable
private fun floatingChipBorderColor(): Color =
    MaterialTheme.colorScheme.outlineVariant.copy(alpha = AperireChipDefaults.FloatingBorderAlpha)

@Composable
private fun filterChipColorsFor(
    surfaceStyle: AperireChipSurfaceStyle,
    tone: AperireChipTone,
): SelectableChipColors {
    val colors = MaterialTheme.colorScheme
    val selectedContainer = selectedContainerColor(tone)
    val selectedContent = selectedContentColor(tone)
    return when (surfaceStyle) {
        AperireChipSurfaceStyle.Standard -> FilterChipDefaults.filterChipColors(
            selectedContainerColor = selectedContainer,
            selectedLabelColor = selectedContent,
            selectedLeadingIconColor = selectedContent,
            selectedTrailingIconColor = selectedContent,
        )
        AperireChipSurfaceStyle.Floating -> FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerHighest,
            labelColor = colors.onSurfaceVariant,
            iconColor = colors.onSurfaceVariant,
            selectedContainerColor = selectedContainer,
            selectedLabelColor = selectedContent,
            selectedLeadingIconColor = selectedContent,
            selectedTrailingIconColor = selectedContent,
        )
    }
}

@Composable
private fun filterChipBorderFor(
    surfaceStyle: AperireChipSurfaceStyle,
    enabled: Boolean,
    selected: Boolean,
): BorderStroke? =
    when (surfaceStyle) {
        AperireChipSurfaceStyle.Standard -> FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
        )
        AperireChipSurfaceStyle.Floating -> FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = floatingChipBorderColor(),
            borderWidth = AperireChipDefaults.FloatingBorderWidth,
        )
    }

@Composable
private fun inputChipColorsFor(surfaceStyle: AperireChipSurfaceStyle): SelectableChipColors {
    val colors = MaterialTheme.colorScheme
    return when (surfaceStyle) {
        AperireChipSurfaceStyle.Standard -> InputChipDefaults.inputChipColors()
        AperireChipSurfaceStyle.Floating -> InputChipDefaults.inputChipColors(
            containerColor = colors.surfaceContainerHighest,
            labelColor = colors.onSurfaceVariant,
            leadingIconColor = colors.onSurfaceVariant,
            trailingIconColor = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun inputChipBorderFor(
    surfaceStyle: AperireChipSurfaceStyle,
    enabled: Boolean,
    selected: Boolean,
): BorderStroke? =
    when (surfaceStyle) {
        AperireChipSurfaceStyle.Standard -> InputChipDefaults.inputChipBorder(
            enabled = enabled,
            selected = selected,
        )
        AperireChipSurfaceStyle.Floating -> InputChipDefaults.inputChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = floatingChipBorderColor(),
            borderWidth = AperireChipDefaults.FloatingBorderWidth,
        )
    }

@Composable
private fun suggestionChipColorsFor(surfaceStyle: AperireChipSurfaceStyle): ChipColors {
    val colors = MaterialTheme.colorScheme
    return when (surfaceStyle) {
        AperireChipSurfaceStyle.Standard -> SuggestionChipDefaults.suggestionChipColors()
        AperireChipSurfaceStyle.Floating -> SuggestionChipDefaults.suggestionChipColors(
            containerColor = colors.surfaceContainerHighest,
            labelColor = colors.onSurfaceVariant,
            iconContentColor = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun suggestionChipBorderFor(
    surfaceStyle: AperireChipSurfaceStyle,
    enabled: Boolean,
): BorderStroke? =
    when (surfaceStyle) {
        AperireChipSurfaceStyle.Standard -> SuggestionChipDefaults.suggestionChipBorder(enabled = enabled)
        AperireChipSurfaceStyle.Floating -> SuggestionChipDefaults.suggestionChipBorder(
            enabled = enabled,
            borderColor = floatingChipBorderColor(),
            borderWidth = AperireChipDefaults.FloatingBorderWidth,
        )
    }

// endregion
