package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private const val LeadingIconPressScaleDelta = 0.08f
private const val DropdownPillPressScaleDelta = 0.05f
private const val RadioPressScaleDelta = 0.06f
private const val CheckboxPressScaleDelta = 0.06f
private const val ExpandedChevronRotation = 180f
private const val ExpandableDividerAlpha = 0.45f
private val NavigationArrowPressNudge = 2.5.dp
private val LeadingIconContainerSize = 38.dp
private val LeadingIconSize = 20.dp
private val CheckboxMarkSize = 20.dp
private val CheckboxMarkCorner = 4.dp
private val CheckboxMarkStroke = 2.dp
private val ListItemHorizontalPadding = 16.dp
private val ListItemVerticalPadding = 10.dp
private val ListItemSlotVerticalMargin = 6.dp
private val ListItemSlotSpacing = 12.dp
private val ListItemTextLineGap = 2.dp
val ListItemDefaultMinHeight: Dp = 60.dp
private val ListItemTwoLineMinHeightOffset = 12.dp
private val ListItemThreeLineMinHeightOffset = 28.dp
private val ListItemMultiLineBaselineDelta = 10.dp
private val DefaultDropdownMenuWidth = 200.dp
private val DefaultExpandChevronSize = 20.dp
private val DefaultExpandableItemHeaderPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
private val DefaultExpandableItemContentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 14.dp)

// region 1. 标题与文本基元

@Composable
fun AperireSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    animateNumbers: Boolean = false,
) {
    SectionHeaderText(
        title = title,
        animateNumbers = animateNumbers,
        modifier = modifier
            .fadeDuringSliderPeek()
            .padding(start = 6.dp, top = 8.dp, bottom = 4.dp),
    )
}

@Composable
internal fun SectionHeaderText(
    title: String,
    modifier: Modifier = Modifier,
    animateNumbers: Boolean = false,
) {
    if (animateNumbers) {
        AperireTickerText(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            label = "section_header_ticker",
            modifier = modifier,
        )
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier,
        )
    }
}

@Composable
fun AperireListItemTitle(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Medium,
    color: Color = Color.Unspecified,
) {
    val resolvedColor = if (color == Color.Unspecified) {
        if (enabled) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurface.copy(alpha = ListDisabledAlpha)
    } else {
        color
    }
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = fontWeight,
        color = resolvedColor,
    )
}

@Composable
fun AperireListItemSubtitle(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val resolvedColor = if (color == Color.Unspecified) listSubtitleColor(enabled) else color
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = resolvedColor,
    )
}

@Composable
internal fun listSubtitleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = ListDisabledAlpha)

// endregion

// region 2. 预设列表行组件

@Composable
fun AperireNavigationItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingIcon: ImageVector? = AperireIcons.KeyboardArrowRight,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val shapes = currentListItemShapes()
    val contentAlpha = if (enabled) 1f else ListDisabledAlpha
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val itemColors = if (selected) {
        aperireListColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = selectedContent,
            supportingContentColor = selectedContent.copy(alpha = 0.8f),
        )
    } else {
        aperireListColors()
    }

    AperireListItemSurface(
        interaction = ListItemInteraction.Clickable(onClick = onClick),
        shapes = shapes,
        colors = itemColors,
        enabled = enabled,
        selected = false,
        rippleColor = if (selected) selectedContent else MaterialTheme.colorScheme.primary,
        animatePressProgress = (icon != null && leadingContent == null) || trailingIcon != null,
        leadingContent = leadingContent?.let { slot -> { _ -> slot() } } ?: icon?.let { iconVector ->
            { pressProgress ->
                ListPressLeadingIcon(
                    icon = iconVector,
                    pressProgressProvider = pressProgress,
                    enabled = enabled,
                    containerColor = if (selected) MaterialTheme.colorScheme.surfaceBright
                    else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSurface else selectedContent,
                )
            }
        },
        supportingContent = subtitle?.let { text ->
            {
                AperireListItemSubtitle(
                    text = text,
                    enabled = enabled,
                    color = if (selected) {
                        selectedContent.copy(alpha = if (enabled) 0.8f else ListDisabledAlpha)
                    } else {
                        Color.Unspecified
                    },
                )
            }
        },
        trailingContent = trailingIcon?.let { resolvedTrailingIcon ->
            { pressProgress ->
                Icon(
                    imageVector = resolvedTrailingIcon,
                    contentDescription = null,
                    tint = if (selected) {
                        selectedContent.copy(alpha = contentAlpha)
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = contentAlpha)
                    },
                    modifier = Modifier.graphicsLayer {
                        val nudge = NavigationArrowPressNudge.toPx() * pressProgress()
                        translationX = if (isRtl) -nudge else nudge
                    },
                )
            }
        },
        modifier = modifier.then(if (selected) Modifier.semantics { this.selected = true } else Modifier),
    ) {
        AperireListItemTitle(
            text = title,
            enabled = enabled,
            color = if (selected) selectedContent.copy(alpha = contentAlpha) else Color.Unspecified,
        )
    }
}

@Composable
fun AperireSwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    val shapes = currentListItemShapes()
    val haptics = AperireHaptics.current
    val defaultContainer = defaultListContainerColor()
    val defaultContent = MaterialTheme.colorScheme.onSurface
    val switchColors = aperireListColors(
        containerColor = defaultContainer,
        contentColor = defaultContent,
        selectedContainerColor = defaultContainer,
        selectedContentColor = defaultContent,
        selectedLeadingContentColor = defaultContent,
        selectedTrailingContentColor = defaultContent,
    )

    AperireListItemSurface(
        interaction = ListItemInteraction.Toggleable(
            checked = checked,
            onCheckedChange = { next ->
                haptics.toggle(next)
                onCheckedChange(next)
            },
        ),
        shapes = shapes,
        colors = switchColors,
        enabled = enabled,
        selected = false,
        animatePressProgress = icon != null && leadingContent == null,
        leadingContent = leadingContent?.let { slot -> { _ -> slot() } } ?: icon?.let { iconVector ->
            { pressProgress ->
                ListPressLeadingIcon(
                    icon = iconVector,
                    pressProgressProvider = pressProgress,
                    enabled = enabled,
                )
            }
        },
        supportingContent = subtitle?.let { { AperireListItemSubtitle(it, enabled) } },
        trailingContent = { _ ->
            // Clear switch semantics so the row exposes a single toggleable node while keeping direct switch clicks & ripple.
            AperireSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        modifier = modifier,
    ) {
        AperireListItemTitle(title, enabled)
    }
}

@Composable
fun <T> AperireDropdownItem(
    title: String,
    selectedValue: T,
    options: List<T>,
    onSelectOption: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    labelProvider: @Composable (T) -> String = { it.toString() },
    pillLeadingContent: (@Composable () -> Unit)? = null,
    itemLeadingContent: (@Composable (T) -> Unit)? = null,
) {
    val haptics = AperireHaptics.current
    val effectiveEnabled = enabled && options.isNotEmpty()
    var expanded by remember { mutableStateOf(false) }

    val arrowRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "list_dropdown_arrow",
    )
    val pillAlpha = if (effectiveEnabled) 1f else ListDisabledAlpha

    AperireListItemSurface(
        interaction = ListItemInteraction.Clickable(
            onClick = {
                if (effectiveEnabled) {
                    haptics.click()
                    expanded = true
                }
            },
        ),
        shapes = currentListItemShapes(),
        colors = aperireListColors(),
        enabled = effectiveEnabled,
        animatePressProgress = true,
        leadingContent = leadingContent?.let { slot -> { _ -> slot() } } ?: icon?.let { iconVector ->
            { pressProgress ->
                ListPressLeadingIcon(
                    icon = iconVector,
                    pressProgressProvider = pressProgress,
                    enabled = effectiveEnabled,
                )
            }
        },
        supportingContent = subtitle?.let { { AperireListItemSubtitle(it, effectiveEnabled) } },
        trailingContent = { pressProgress ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pillLeadingContent?.invoke()

                Box {
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = pillAlpha),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = pillAlpha),
                        modifier = Modifier.graphicsLayer {
                            val scale = 1f - DropdownPillPressScaleDelta * pressProgress()
                            scaleX = scale
                            scaleY = scale
                        },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = labelProvider(selectedValue),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = AperireIcons.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = arrowRotationState.value },
                            )
                        }
                    }

                    AperirePopoverMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                        alignment = PopoverAlignment.End,
                        width = DefaultDropdownMenuWidth,
                    ) {
                        AperireSingleChoiceMenuGroup(
                            options = options,
                            selectedOption = selectedValue,
                            onSelect = onSelectOption,
                            labelProvider = labelProvider,
                            leadingIcon = itemLeadingContent,
                        )
                    }
                }
            }
        },
        modifier = modifier,
    ) {
        AperireListItemTitle(title, effectiveEnabled)
    }
}

@Composable
fun AperireRadioItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val contentAlpha = if (enabled) 1f else ListDisabledAlpha
    val baseShapes = currentListItemShapes()
    val radioShapes = remember(baseShapes) { baseShapes.copy(selectedShape = PillShape) }

    AperireListItemSurface(
        interaction = ListItemInteraction.Selectable(
            selected = selected,
            onClick = onClick,
            role = Role.RadioButton,
        ),
        shapes = radioShapes,
        colors = aperireListColors(),
        enabled = enabled,
        selected = selected,
        rippleColor = if (selected) selectedContent else MaterialTheme.colorScheme.primary,
        animatePressProgress = true,
        leadingContent = icon?.let { iconVector ->
            { pressProgress ->
                ListPressLeadingIcon(
                    icon = iconVector,
                    pressProgressProvider = pressProgress,
                    enabled = enabled,
                    containerColor = if (selected) MaterialTheme.colorScheme.surfaceBright
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        supportingContent = subtitle?.let { text ->
            {
                AperireListItemSubtitle(
                    text = text,
                    enabled = enabled,
                    color = if (selected) {
                        selectedContent.copy(alpha = if (enabled) 0.8f else ListDisabledAlpha)
                    } else {
                        Color.Unspecified
                    },
                )
            }
        },
        trailingContent = { pressProgress ->
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
                modifier = Modifier.graphicsLayer {
                    val scale = 1f - RadioPressScaleDelta * pressProgress()
                    scaleX = scale
                    scaleY = scale
                },
            )
        },
        modifier = modifier,
    ) {
        AperireListItemTitle(
            text = title,
            enabled = enabled,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) selectedContent.copy(alpha = contentAlpha) else Color.Unspecified,
        )
    }
}

enum class AperireCheckboxPosition {
    Leading,
    Trailing,
}

/**
 * Zero-coroutine static checkbox mark drawn in the Draw phase so high-speed scrolling
 * and recycling across large selectable lists stay free of Material transition allocations.
 */
@Composable
fun AperireCheckboxMark(
    state: ToggleableState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val isFilled = state != ToggleableState.Off
    val boxColor = when {
        !enabled -> colors.onSurface.copy(alpha = ListDisabledAlpha)
        isFilled -> colors.primary
        else -> colors.onSurfaceVariant
    }
    val glyphColor = if (enabled) colors.onPrimary else colors.surface

    Spacer(
        modifier = modifier
            .size(CheckboxMarkSize)
            .drawBehind {
                val strokePx = CheckboxMarkStroke.toPx()
                val cornerPx = CheckboxMarkCorner.toPx()
                val cornerRadius = CornerRadius(cornerPx, cornerPx)
                if (isFilled) {
                    drawRoundRect(
                        color = boxColor,
                        cornerRadius = cornerRadius,
                    )
                    if (state == ToggleableState.On) {
                        val w = size.width
                        val h = size.height
                        val p1 = Offset(w * 0.22f, h * 0.52f)
                        val p2 = Offset(w * 0.42f, h * 0.72f)
                        val p3 = Offset(w * 0.78f, h * 0.30f)
                        drawLine(
                            color = glyphColor,
                            start = p1,
                            end = p2,
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = glyphColor,
                            start = p2,
                            end = p3,
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    } else {
                        val y = size.height * 0.5f
                        drawLine(
                            color = glyphColor,
                            start = Offset(size.width * 0.24f, y),
                            end = Offset(size.width * 0.76f, y),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                } else {
                    val halfStroke = strokePx * 0.5f
                    drawRoundRect(
                        color = boxColor,
                        topLeft = Offset(halfStroke, halfStroke),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        cornerRadius = cornerRadius,
                        style = Stroke(width = strokePx),
                    )
                }
            },
    )
}

@Composable
fun AperireCheckboxMark(
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AperireCheckboxMark(
        state = if (checked) ToggleableState.On else ToggleableState.Off,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
fun AperireCheckboxItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    checkboxPosition: AperireCheckboxPosition = AperireCheckboxPosition.Leading,
    shapes: AperireListItemShapes = currentListItemShapes(),
    colors: AperireListItemColors? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    AperireCheckboxItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        checkboxPosition = checkboxPosition,
        shapes = shapes,
        colors = colors,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = subtitle?.let { { AperireListItemSubtitle(it, enabled) } },
    ) {
        AperireListItemTitle(title, enabled)
    }
}

@Composable
fun AperireCheckboxItem(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    checkboxPosition: AperireCheckboxPosition = AperireCheckboxPosition.Leading,
    shapes: AperireListItemShapes = currentListItemShapes(),
    colors: AperireListItemColors? = null,
    minHeight: Dp = ListItemDefaultMinHeight,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val haptics = AperireHaptics.current
    AperireCheckboxListItemSurface(
        state = if (checked) ToggleableState.On else ToggleableState.Off,
        interaction = ListItemInteraction.Toggleable(
            checked = checked,
            onCheckedChange = { next ->
                haptics.toggle(next)
                onCheckedChange(next)
            },
            role = Role.Checkbox,
        ),
        shapes = shapes,
        colors = colors,
        enabled = enabled,
        checkboxPosition = checkboxPosition,
        minHeight = minHeight,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = supportingContent,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun AperireTriStateCheckboxItem(
    title: String,
    state: ToggleableState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    checkboxPosition: AperireCheckboxPosition = AperireCheckboxPosition.Leading,
    shapes: AperireListItemShapes = currentListItemShapes(),
    colors: AperireListItemColors? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val haptics = AperireHaptics.current
    AperireCheckboxListItemSurface(
        state = state,
        interaction = ListItemInteraction.TriStateToggleable(
            state = state,
            onClick = {
                haptics.toggle(state != ToggleableState.On)
                onClick()
            },
            role = Role.Checkbox,
        ),
        shapes = shapes,
        colors = colors,
        enabled = enabled,
        checkboxPosition = checkboxPosition,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = subtitle?.let { { AperireListItemSubtitle(it, enabled) } },
        modifier = modifier,
    ) {
        AperireListItemTitle(title, enabled)
    }
}

@Composable
private fun AperireCheckboxListItemSurface(
    state: ToggleableState,
    interaction: ListItemInteraction,
    shapes: AperireListItemShapes,
    colors: AperireListItemColors?,
    enabled: Boolean,
    checkboxPosition: AperireCheckboxPosition,
    leadingContent: (@Composable () -> Unit)?,
    trailingContent: (@Composable () -> Unit)?,
    supportingContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    minHeight: Dp = ListItemDefaultMinHeight,
    content: @Composable () -> Unit,
) {
    val resolvedColors = colors ?: aperireListColors()
    val checkboxSlot: @Composable (pressProgress: () -> Float) -> Unit = { pressProgress ->
        AperireCheckboxMark(
            state = state,
            enabled = enabled,
            modifier = Modifier
                .clearAndSetSemantics {}
                .graphicsLayer {
                    val scale = 1f - CheckboxPressScaleDelta * pressProgress()
                    scaleX = scale
                    scaleY = scale
                },
        )
    }

    val resolvedLeading: (@Composable (pressProgress: () -> Float) -> Unit)? = when (checkboxPosition) {
        AperireCheckboxPosition.Leading -> {
            if (leadingContent != null) {
                { pressProgress ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ListItemSlotSpacing),
                    ) {
                        checkboxSlot(pressProgress)
                        leadingContent()
                    }
                }
            } else {
                checkboxSlot
            }
        }
        AperireCheckboxPosition.Trailing -> leadingContent?.let { slot -> { _ -> slot() } }
    }

    val resolvedTrailing: (@Composable (pressProgress: () -> Float) -> Unit)? = when (checkboxPosition) {
        AperireCheckboxPosition.Leading -> trailingContent?.let { slot -> { _ -> slot() } }
        AperireCheckboxPosition.Trailing -> {
            if (trailingContent != null) {
                { pressProgress ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(ListItemSlotSpacing),
                    ) {
                        trailingContent()
                        checkboxSlot(pressProgress)
                    }
                }
            } else {
                checkboxSlot
            }
        }
    }

    AperireListItemSurface(
        interaction = interaction,
        shapes = shapes,
        colors = resolvedColors,
        enabled = enabled,
        selected = false,
        rippleColor = MaterialTheme.colorScheme.primary,
        animatePressProgress = true,
        minHeight = minHeight,
        leadingContent = resolvedLeading,
        trailingContent = resolvedTrailing,
        supportingContent = supportingContent,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun AperireListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shapes: AperireListItemShapes = currentListItemShapes(),
    selected: Boolean = false,
    colors: AperireListItemColors? = null,
    minHeight: Dp = ListItemDefaultMinHeight,
    interactionSource: MutableInteractionSource? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val resolvedColors = colors ?: aperireListColors()
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val interaction = if (onClick == null && hapticLongClick == null) {
        ListItemInteraction.Static
    } else {
        ListItemInteraction.Clickable(
            onClick = onClick ?: {},
            onLongClick = hapticLongClick,
        )
    }

    AperireListItemSurface(
        interaction = interaction,
        shapes = shapes,
        colors = resolvedColors,
        enabled = enabled,
        selected = selected,
        rippleColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
        animatePressProgress = false,
        minHeight = minHeight,
        interactionSource = interactionSource,
        leadingContent = leadingContent?.let { slot -> { _ -> slot() } },
        trailingContent = trailingContent?.let { slot -> { _ -> slot() } },
        supportingContent = supportingContent,
        modifier = modifier,
        content = content,
    )
}

// endregion

// region 3. 展开与折叠原语

@Composable
fun AperireExpandChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = DefaultExpandChevronSize,
) {
    val rotationState = animateFloatAsState(
        targetValue = if (expanded) ExpandedChevronRotation else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "aperire_expand_chevron",
    )
    Icon(
        imageVector = AperireIcons.ExpandMore,
        contentDescription = null,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotationState.value },
    )
}

@Composable
fun AperireExpandableBlock(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    expandFrom: Alignment.Vertical = Alignment.Top,
    label: String = "aperire_expandable_block",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = expanded,
        enter = MotionTokens.verticalExpandEnter(expandFrom = expandFrom),
        exit = MotionTokens.verticalExpandExit(shrinkTowards = expandFrom),
        label = label,
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

@Composable
fun AperireCollapsibleSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailingBadge: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth()
            .clip(ExpressiveShapes.medium)
            .semantics {
                if (expanded) {
                    collapse {
                        onToggle()
                        true
                    }
                } else {
                    expand {
                        onToggle()
                        true
                    }
                }
            }
            .clickable(
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onToggle()
                },
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        trailingBadge?.invoke()
        AperireExpandChevron(expanded = expanded)
    }
}

@Composable
fun AperireExpandableItem(
    expanded: Boolean,
    onToggle: () -> Unit,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showDivider: Boolean = true,
    containerColor: Color = defaultListContainerColor(),
    headerPadding: PaddingValues = DefaultExpandableItemHeaderPadding,
    contentPadding: PaddingValues = DefaultExpandableItemContentPadding,
    chevronTint: Color = MaterialTheme.colorScheme.outline,
    headerLeadingContent: (@Composable () -> Unit)? = null,
    headerTrailingContent: (@Composable () -> Unit)? = null,
    expandedContent: @Composable ColumnScope.() -> Unit,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val shapes = currentListItemShapes()
    val restShape = LocalListItemShape.current ?: StandaloneListShape
    val pressState = rememberListItemPressState(
        interactionSource = interactionSource,
        restShape = restShape,
        pressedShape = if (expanded) restShape else shapes.pressedShape,
        enabled = enabled,
        rippleColor = colorScheme.primary,
    )
    val headerRipple = if (expanded) {
        val headerOnlyShape = remember(restShape) {
            RoundedCornerShape(
                topStart = restShape.topStart,
                topEnd = restShape.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            )
        }
        rememberLuminousRipple(shape = headerOnlyShape, color = colorScheme.primary)
    } else {
        pressState.ripple
    }
    val resolvedContainerColor = if (enabled) containerColor else containerColor.copy(alpha = ListDisabledAlpha)
    val resolvedChevronTint = if (enabled) chevronTint else chevronTint.copy(alpha = ListDisabledAlpha)

    Column(
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth()
            .clip(pressState.activeShape)
            .background(resolvedContainerColor),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    if (enabled) {
                        if (expanded) {
                            collapse {
                                onToggle()
                                true
                            }
                        } else {
                            expand {
                                onToggle()
                                true
                            }
                        }
                    }
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        haptics.click()
                        onToggle()
                    },
                )
                .indication(interactionSource, headerRipple)
                .heightIn(min = ListItemDefaultMinHeight)
                .padding(headerPadding),
        ) {
            headerLeadingContent?.invoke()
            Box(modifier = Modifier.weight(1f)) {
                headerContent()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                headerTrailingContent?.invoke()
                AperireExpandChevron(
                    expanded = expanded,
                    tint = resolvedChevronTint,
                )
            }
        }

        AperireExpandableBlock(
            expanded = expanded,
            label = "list_expandable_card_body",
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
            ) {
                if (showDivider) {
                    HorizontalDivider(
                        color = colorScheme.outlineVariant.copy(alpha = ExpandableDividerAlpha),
                    )
                }
                expandedContent()
            }
        }
    }
}

// endregion

// region 4. 统一单源行底座

internal sealed interface ListItemInteraction {
    data object Static : ListItemInteraction

    data class Clickable(
        val onClick: () -> Unit,
        val onLongClick: (() -> Unit)? = null,
        val role: Role? = null,
    ) : ListItemInteraction

    data class Selectable(
        val selected: Boolean,
        val onClick: () -> Unit,
        val role: Role? = null,
    ) : ListItemInteraction

    data class Toggleable(
        val checked: Boolean,
        val onCheckedChange: (Boolean) -> Unit,
        val role: Role = Role.Switch,
    ) : ListItemInteraction

    data class TriStateToggleable(
        val state: ToggleableState,
        val onClick: () -> Unit,
        val role: Role = Role.Checkbox,
    ) : ListItemInteraction
}

@Composable
internal fun AperireListItemSurface(
    interaction: ListItemInteraction,
    shapes: AperireListItemShapes,
    colors: AperireListItemColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    rippleColor: Color = MaterialTheme.colorScheme.primary,
    animatePressProgress: Boolean = false,
    minHeight: Dp = ListItemDefaultMinHeight,
    interactionSource: MutableInteractionSource? = null,
    leadingContent: (@Composable (pressProgress: () -> Float) -> Unit)? = null,
    trailingContent: (@Composable (pressProgress: () -> Float) -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val containerColor = colors.resolveContainerColor(enabled, selected)
    val contentColor = colors.resolveContentColor(enabled, selected)
    val leadingColor = colors.resolveLeadingColor(enabled, selected)
    val supportingColor = colors.resolveSupportingColor(enabled, selected)
    val trailingColor = colors.resolveTrailingColor(enabled, selected)

    val restShape = if (selected) shapes.selectedShape else shapes.shape
    val pressedShape = if (selected && shapes.selectedShape != shapes.shape) {
        shapes.selectedShape
    } else {
        shapes.pressedShape
    }

    val activeShape: androidx.compose.ui.graphics.Shape
    val pressProgressProvider: () -> Float
    val surfaceInteractionModifier: Modifier

    if (interaction is ListItemInteraction.Static) {
        activeShape = restShape
        pressProgressProvider = { 0f }
        surfaceInteractionModifier = if (selected) Modifier.semantics { this.selected = true } else Modifier
    } else {
        val resolvedSource = interactionSource ?: remember { MutableInteractionSource() }
        val pressState = rememberListItemPressState(
            interactionSource = resolvedSource,
            restShape = restShape,
            pressedShape = pressedShape,
            enabled = enabled,
            rippleColor = rippleColor,
            animatePressProgress = animatePressProgress,
        )
        activeShape = pressState.activeShape
        pressProgressProvider = { pressState.pressProgress.value }
        surfaceInteractionModifier = buildListItemInteractionModifier(
            interaction = interaction,
            interactionSource = resolvedSource,
            enabled = enabled,
            selected = selected,
        ).indication(resolvedSource, pressState.ripple)
    }

    val measurePolicy = remember(minHeight) { createListItemMeasurePolicy(minHeight) }

    Box(
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth()
            .clip(activeShape)
            .background(containerColor)
            .then(surfaceInteractionModifier),
    ) {
        Layout(
            content = {
                leadingContent?.let { slot ->
                    Box(modifier = Modifier.layoutId(ListItemSlot.Leading)) {
                        CompositionLocalProvider(LocalContentColor provides leadingColor) {
                            slot(pressProgressProvider)
                        }
                    }
                }
                Box(modifier = Modifier.layoutId(ListItemSlot.Content)) {
                    CompositionLocalProvider(
                        LocalContentColor provides contentColor,
                        LocalTextStyle provides MaterialTheme.typography.bodyLarge,
                        content = content,
                    )
                }
                supportingContent?.let { slot ->
                    Box(modifier = Modifier.layoutId(ListItemSlot.Supporting)) {
                        CompositionLocalProvider(
                            LocalContentColor provides supportingColor,
                            LocalTextStyle provides MaterialTheme.typography.bodySmall,
                            content = slot,
                        )
                    }
                }
                trailingContent?.let { slot ->
                    Box(modifier = Modifier.layoutId(ListItemSlot.Trailing)) {
                        CompositionLocalProvider(LocalContentColor provides trailingColor) {
                            slot(pressProgressProvider)
                        }
                    }
                }
            },
            measurePolicy = measurePolicy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private enum class ListItemSlot {
    Leading,
    Content,
    Supporting,
    Trailing,
}

// MeasurePolicy applies vertical padding only to the text block so 48dp interactive slots (Switch/IconButton)
// fit inside the single-line tier without inflating row height; two-/three-line tiers offset from minHeight.
private fun createListItemMeasurePolicy(minHeight: Dp): MeasurePolicy = MeasurePolicy { measurables, constraints ->
    val horizontalPaddingPx = ListItemHorizontalPadding.roundToPx()
    val verticalPaddingPx = ListItemVerticalPadding.roundToPx()
    val slotSpacingPx = ListItemSlotSpacing.roundToPx()
    val textLineGapPx = ListItemTextLineGap.roundToPx()
    val multiLineDeltaPx = ListItemMultiLineBaselineDelta.roundToPx()

    val innerMaxWidth = if (constraints.hasBoundedWidth) {
        (constraints.maxWidth - horizontalPaddingPx * 2).coerceAtLeast(0)
    } else {
        Constraints.Infinity
    }
    val slotConstraints = Constraints(
        minWidth = 0,
        maxWidth = innerMaxWidth,
        minHeight = 0,
        maxHeight = constraints.maxHeight,
    )

    val leading = measurables.firstOrNull { it.layoutId == ListItemSlot.Leading }?.measure(slotConstraints)
    val trailing = measurables.firstOrNull { it.layoutId == ListItemSlot.Trailing }?.measure(slotConstraints)

    val leadingOccupied = leading?.let { it.width + slotSpacingPx } ?: 0
    val trailingOccupied = trailing?.let { it.width + slotSpacingPx } ?: 0
    val textMaxWidth = if (innerMaxWidth == Constraints.Infinity) {
        Constraints.Infinity
    } else {
        (innerMaxWidth - leadingOccupied - trailingOccupied).coerceAtLeast(0)
    }
    val textConstraints = Constraints(
        minWidth = 0,
        maxWidth = textMaxWidth,
        minHeight = 0,
        maxHeight = constraints.maxHeight,
    )

    val content = measurables.first { it.layoutId == ListItemSlot.Content }.measure(textConstraints)
    val supporting = measurables.firstOrNull { it.layoutId == ListItemSlot.Supporting }?.measure(textConstraints)

    val textWidth = maxOf(content.width, supporting?.width ?: 0)
    val textHeight = content.height + (supporting?.let { textLineGapPx + it.height } ?: 0)

    val baseMinHeightPx = minHeight.roundToPx()
    val contentMultiLine = content.isMultiLineText(multiLineDeltaPx)
    val supportingMultiLine = supporting?.isMultiLineText(multiLineDeltaPx) == true
    val tierMinHeightPx = when {
        supporting != null && (contentMultiLine || supportingMultiLine) ->
            baseMinHeightPx + ListItemThreeLineMinHeightOffset.roundToPx()
        supporting != null || contentMultiLine ->
            baseMinHeightPx + ListItemTwoLineMinHeightOffset.roundToPx()
        else -> baseMinHeightPx
    }

    val slotVerticalMarginPx = ListItemSlotVerticalMargin.roundToPx()
    val maxSlotHeightWithMargin = maxOf(leading?.height ?: 0, trailing?.height ?: 0) + slotVerticalMarginPx * 2
    val containerWidth = constraints.constrainWidth(
        horizontalPaddingPx * 2 + leadingOccupied + textWidth + trailingOccupied,
    )
    val containerHeight = constraints.constrainHeight(
        maxOf(tierMinHeightPx, textHeight + verticalPaddingPx * 2, maxSlotHeightWithMargin),
    )

    layout(containerWidth, containerHeight) {
        leading?.placeRelative(
            x = horizontalPaddingPx,
            y = (containerHeight - leading.height) / 2,
        )
        val textX = horizontalPaddingPx + leadingOccupied
        val textTop = (containerHeight - textHeight) / 2
        content.placeRelative(x = textX, y = textTop)
        supporting?.placeRelative(
            x = textX,
            y = textTop + content.height + textLineGapPx,
        )
        trailing?.placeRelative(
            x = containerWidth - horizontalPaddingPx - trailing.width,
            y = (containerHeight - trailing.height) / 2,
        )
    }
}

private fun Placeable.isMultiLineText(minLineDeltaPx: Int): Boolean {
    val first = this[FirstBaseline]
    val last = this[LastBaseline]
    return first != AlignmentLine.Unspecified &&
        last != AlignmentLine.Unspecified &&
        (last - first) >= minLineDeltaPx
}

private fun AperireListItemColors.resolveContainerColor(enabled: Boolean, selected: Boolean): Color = when {
    !enabled -> disabledContainerColor
    selected -> selectedContainerColor
    else -> containerColor
}

private fun AperireListItemColors.resolveContentColor(enabled: Boolean, selected: Boolean): Color = when {
    !enabled -> disabledContentColor
    selected -> selectedContentColor
    else -> contentColor
}

private fun AperireListItemColors.resolveLeadingColor(enabled: Boolean, selected: Boolean): Color = when {
    !enabled -> disabledContentColor
    selected -> selectedLeadingContentColor
    else -> leadingContentColor
}

private fun AperireListItemColors.resolveSupportingColor(enabled: Boolean, selected: Boolean): Color = when {
    !enabled -> disabledSupportingContentColor
    selected -> selectedSupportingContentColor
    else -> supportingContentColor
}

private fun AperireListItemColors.resolveTrailingColor(enabled: Boolean, selected: Boolean): Color = when {
    !enabled -> disabledTrailingContentColor
    selected -> selectedTrailingContentColor
    else -> trailingContentColor
}

@OptIn(ExperimentalFoundationApi::class)
private fun buildListItemInteractionModifier(
    interaction: ListItemInteraction,
    interactionSource: MutableInteractionSource,
    enabled: Boolean,
    selected: Boolean,
): Modifier = when (interaction) {
    is ListItemInteraction.Clickable -> {
        val base = if (interaction.onLongClick != null) {
            Modifier.combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = interaction.role,
                onClick = interaction.onClick,
                onLongClick = interaction.onLongClick,
            )
        } else {
            Modifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = interaction.role,
                onClick = interaction.onClick,
            )
        }
        if (selected) base.semantics { this.selected = true } else base
    }

    is ListItemInteraction.Selectable -> Modifier.selectable(
        selected = interaction.selected,
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = interaction.role,
        onClick = interaction.onClick,
    )

    is ListItemInteraction.Toggleable -> Modifier.toggleable(
        value = interaction.checked,
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = interaction.role,
        onValueChange = interaction.onCheckedChange,
    )

    is ListItemInteraction.TriStateToggleable -> Modifier.triStateToggleable(
        state = interaction.state,
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = interaction.role,
        onClick = interaction.onClick,
    )

    ListItemInteraction.Static -> Modifier
}

@Composable
private fun ListPressLeadingIcon(
    icon: ImageVector,
    pressProgressProvider: () -> Float,
    enabled: Boolean,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val alpha = if (enabled) 1f else ListDisabledAlpha
    Surface(
        shape = CircleShape,
        color = containerColor.copy(alpha = containerColor.alpha * alpha),
        modifier = Modifier
            .size(LeadingIconContainerSize)
            .graphicsLayer {
                val scale = 1f - LeadingIconPressScaleDelta * pressProgressProvider()
                scaleX = scale
                scaleY = scale
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor.copy(alpha = contentColor.alpha * alpha),
                modifier = Modifier.size(LeadingIconSize),
            )
        }
    }
}

// endregion

// region 5. 预览

@Preview(name = "List Group - Normal", showBackground = true)
@Composable
private fun ListGroupPreview() {
    AperireTheme {
        var switchChecked by remember { mutableStateOf(true) }
        var sliderValue by remember { mutableFloatStateOf(16f) }
        var selectedRadio by remember { mutableStateOf("系统") }

        Box(modifier = Modifier.padding(16.dp)) {
            AperireListGroup {
                item {
                    AperireNavigationItem(
                        title = "主题调色板",
                        subtitle = "探索 Material You 动态配色与调色风格",
                        icon = AperireIcons.Palette,
                        onClick = {},
                    )
                }
                item {
                    AperireSwitchItem(
                        title = "音效反馈",
                        subtitle = "按键与手势微触觉提示",
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it },
                        icon = AperireIcons.VolumeUp,
                    )
                }
                item {
                    AperireSliderItem(
                        title = "正文字号",
                        valueBadgeText = "${sliderValue.toInt()} sp",
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = 12f..28f,
                        defaultValue = 16f,
                        minLabel = "小",
                        maxLabel = "大",
                    )
                }
                item {
                    AperireRadioItem(
                        title = "跟随系统语言",
                        selected = selectedRadio == "系统",
                        icon = AperireIcons.Language,
                        onClick = { selectedRadio = "系统" },
                    )
                }
            }
        }
    }
}

@Preview(name = "List Group - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ListGroupDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var switchChecked by remember { mutableStateOf(false) }
        Box(modifier = Modifier.padding(16.dp)) {
            AperireListGroup {
                item {
                    AperireNavigationItem(
                        title = "书籍分类管理",
                        onClick = {},
                    )
                }
                item {
                    AperireSwitchItem(
                        title = "自动同步",
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it },
                    )
                }
            }
        }
    }
}

// endregion
