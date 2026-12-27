@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyScopeMarker
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalAbsoluteTonalElevation
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem

internal const val SegmentedDisabledAlpha = 0.38f
private const val LeadingIconPressScaleDelta = 0.08f
private const val DropdownPillPressScaleDelta = 0.05f
private const val RadioPressScaleDelta = 0.06f
private const val ExpandedChevronRotation = 180f
private val DefaultExpandChevronSize = 20.dp
private val NavigationArrowPressNudge = 2.5.dp
private val PressedInnerCorner = 12.dp
private val PressedOuterCornerDelta = 2.dp
private val PressedStandaloneCornerDelta = 4.dp
private val PressedCornerMax = 22.dp
private val LeadingIconContainerSize = 38.dp
private val LeadingIconSize = 20.dp
private val StaticItemMinHeight = 56.dp
private val DefaultDropdownMenuWidth = 200.dp
private val DefaultSingleSegmentShape: CornerBasedShape = RoundedCornerShape(16.dp)
private val DefaultTopSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
private val DefaultBottomSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
private val DefaultMiddleSegmentShape: CornerBasedShape = RoundedCornerShape(4.dp)
private val DefaultPressedSingleSegmentShape: CornerBasedShape = RoundedCornerShape(20.dp)
private val DefaultPressedTopSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
private val DefaultPressedBottomSegmentShape: CornerBasedShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
private val DefaultPressedMiddleSegmentShape: CornerBasedShape = RoundedCornerShape(12.dp)
val StandaloneSegmentShape: CornerBasedShape = DefaultSingleSegmentShape

object AperireListSpacing {
    val SegmentedItemGap: Dp = 2.dp
    val HeaderBottomGap: Dp = 6.dp
    val BlockGap: Dp = 10.dp
    val SectionGap: Dp = 20.dp
}

private val LocalSegmentedListItemShapes = compositionLocalOf<ListItemShapes?> { null }
val LocalSegmentedShape = compositionLocalOf<CornerBasedShape?> { null }
private val LocalSegmentedContainerColor = compositionLocalOf<Color?> { null }

private object ZeroFloatState : State<Float> {
    override val value: Float = 0f
}

@Composable
fun defaultSegmentedContainerColor(): Color =
    LocalSegmentedContainerColor.current ?: MaterialTheme.colorScheme.surfaceBright

// region 1. 契约与分段条目

@Composable
fun SectionHeader(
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
private fun SectionHeaderText(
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
fun SegmentedExpandChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = DefaultExpandChevronSize,
) {
    val rotationState = animateFloatAsState(
        targetValue = if (expanded) ExpandedChevronRotation else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "segmented_expand_chevron",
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
fun SegmentedNavigationItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = AperireIcons.KeyboardArrowRight,
    selected: Boolean = false,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shapes = currentSegmentedShapes()
    val contentAlpha = if (enabled) 1f else SegmentedDisabledAlpha
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
        rippleColor = if (selected) selectedContent else MaterialTheme.colorScheme.primary,
        animatePressProgress = icon != null || trailingIcon != null,
    )
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val itemColors = if (selected) {
        ListItemDefaults.expressiveSegmentedColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = selectedContent,
        )
    } else {
        ListItemDefaults.expressiveSegmentedColors()
    }

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = onClick,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = itemColors,
            leadingContent = icon?.let {
                {
                    SegmentedPressLeadingIcon(
                        icon = it,
                        pressProgressProvider = { pressFeedback.pressProgress.value },
                        enabled = enabled,
                        containerColor = if (selected) MaterialTheme.colorScheme.surfaceBright
                        else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (selected) MaterialTheme.colorScheme.onSurface
                        else selectedContent,
                    )
                }
            },
            content = {
                SegmentedItemTitle(
                    text = title,
                    enabled = enabled,
                    color = if (selected) selectedContent.copy(alpha = contentAlpha) else Color.Unspecified,
                )
            },
            supportingContent = subtitle?.let {
                {
                    SegmentedItemSubtitle(
                        text = it,
                        enabled = enabled,
                        color = if (selected) {
                            selectedContent.copy(alpha = if (enabled) 0.8f else SegmentedDisabledAlpha)
                        } else {
                            Color.Unspecified
                        },
                    )
                }
            },
            trailingContent = trailingIcon?.let { resolvedTrailingIcon ->
                {
                    Icon(
                        imageVector = resolvedTrailingIcon,
                        contentDescription = null,
                        tint = if (selected) {
                            selectedContent.copy(alpha = contentAlpha)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = contentAlpha)
                        },
                        modifier = Modifier.graphicsLayer {
                            val nudge = NavigationArrowPressNudge.toPx() * pressFeedback.pressProgress.value
                            translationX = if (isRtl) -nudge else nudge
                        }
                    )
                }
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                .indication(interactionSource, pressFeedback.ripple),
            enabled = enabled
        )
    }
}

@Composable
fun SegmentedSwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shapes = currentSegmentedShapes()
    val haptics = AperireHaptics.current
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
        animatePressProgress = icon != null && leadingContent == null,
    )
    val parentRippleConfig = LocalRippleConfiguration.current
    val defaultContainer = defaultSegmentedContainerColor()
    val defaultContent = MaterialTheme.colorScheme.onSurface
    val switchColors = ListItemDefaults.expressiveSegmentedColors(
        containerColor = defaultContainer,
        contentColor = defaultContent,
        selectedContainerColor = defaultContainer,
        selectedContentColor = defaultContent,
        selectedLeadingContentColor = defaultContent,
        selectedTrailingContentColor = defaultContent,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            checked = checked,
            onCheckedChange = { next ->
                haptics.toggle(next)
                onCheckedChange(next)
            },
            interactionSource = interactionSource,
            shapes = remember(shapes) { shapes.copy(selectedShape = shapes.shape) },
            verticalAlignment = Alignment.CenterVertically,
            colors = switchColors,
            leadingContent = leadingContent ?: icon?.let {
                {
                    SegmentedPressLeadingIcon(
                        icon = it,
                        pressProgressProvider = { pressFeedback.pressProgress.value },
                        enabled = enabled,
                    )
                }
            },
            content = { SegmentedItemTitle(title, enabled) },
            supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, enabled) } },
            trailingContent = {
                CompositionLocalProvider(LocalRippleConfiguration provides parentRippleConfig) {
                    ExpressiveSwitch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        enabled = enabled,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple),
            enabled = enabled
        )
    }
}

@Composable
fun <T> SegmentedDropdownItem(
    title: String,
    selectedValue: T,
    options: List<T>,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    labelProvider: @Composable (T) -> String = { it.toString() },
    pillLeadingContent: (@Composable () -> Unit)? = null,
    itemLeadingContent: (@Composable (T) -> Unit)? = null
) {
    val haptics = AperireHaptics.current
    val effectiveEnabled = enabled && options.isNotEmpty()
    var expanded by remember { mutableStateOf(false) }

    val arrowRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "segmented_dropdown_arrow"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val shapes = currentSegmentedShapes()
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = effectiveEnabled,
    )
    val parentRippleConfig = LocalRippleConfiguration.current
    val pillAlpha = if (effectiveEnabled) 1f else SegmentedDisabledAlpha

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            onClick = {
                if (effectiveEnabled) {
                    haptics.click()
                    expanded = true
                }
            },
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.expressiveSegmentedColors(),
            leadingContent = leadingContent ?: icon?.let {
                {
                    SegmentedPressLeadingIcon(
                        icon = it,
                        pressProgressProvider = { pressFeedback.pressProgress.value },
                        enabled = effectiveEnabled,
                    )
                }
            },
            content = { SegmentedItemTitle(title, effectiveEnabled) },
            supportingContent = subtitle?.let { { SegmentedItemSubtitle(it, effectiveEnabled) } },
            trailingContent = {
                CompositionLocalProvider(LocalRippleConfiguration provides parentRippleConfig) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pillLeadingContent?.invoke()

                        Box {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = pillAlpha),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = pillAlpha),
                                modifier = Modifier.graphicsLayer {
                                    val scale = 1f - DropdownPillPressScaleDelta * pressFeedback.pressProgress.value
                                    scaleX = scale
                                    scaleY = scale
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = labelProvider(selectedValue),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = AperireIcons.ArrowDropDown,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .graphicsLayer { rotationZ = arrowRotationState.value }
                                    )
                                }
                            }

                            AperireMenuTheme {
                                AperirePopoverMenu(
                                    expanded = expanded,
                                    onDismissRequest = { expanded = false },
                                    alignment = PopoverAlignment.End,
                                    width = DefaultDropdownMenuWidth,
                                ) {
                                    ScrollableMenuGroup(
                                        maxHeight = AperireMenuDefaults.MaxHeight,
                                        shapes = MenuDefaults.groupShapes(),
                                    ) {
                                        options.forEachIndexed { index, option ->
                                            AperireSelectableMenuItem(
                                                text = { Text(labelProvider(option)) },
                                                selected = option == selectedValue,
                                                onClick = {
                                                    onOptionSelected(option)
                                                    expanded = false
                                                },
                                                shapes = MenuDefaults.itemShape(index = index, count = options.size),
                                                leadingIcon = itemLeadingContent?.let { { it(option) } },
                                                selectedLeadingIcon = itemLeadingContent?.let {
                                                    {
                                                        Icon(
                                                            AperireIcons.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple),
            enabled = effectiveEnabled
        )
    }
}

@Composable
fun SegmentedRadioItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val baseShapes = currentSegmentedShapes()
    val shapes = remember(baseShapes, selected) {
        if (selected) baseShapes.copy(pressedShape = baseShapes.selectedShape) else baseShapes
    }
    val selectedContent = MaterialTheme.colorScheme.onSecondaryContainer
    val contentAlpha = if (enabled) 1f else SegmentedDisabledAlpha
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
        selected = selected,
        rippleColor = if (selected) selectedContent else MaterialTheme.colorScheme.primary,
    )

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            selected = selected,
            onClick = onClick,
            interactionSource = interactionSource,
            shapes = shapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = ListItemDefaults.expressiveSegmentedColors(),
            leadingContent = icon?.let {
                {
                    SegmentedPressLeadingIcon(
                        icon = it,
                        pressProgressProvider = { pressFeedback.pressProgress.value },
                        enabled = enabled,
                        containerColor = if (selected) MaterialTheme.colorScheme.surfaceBright
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            content = {
                SegmentedItemTitle(
                    text = title,
                    enabled = enabled,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) selectedContent.copy(alpha = contentAlpha) else Color.Unspecified
                )
            },
            supportingContent = subtitle?.let {
                {
                    SegmentedItemSubtitle(
                        text = it,
                        enabled = enabled,
                        color = if (selected) {
                            selectedContent.copy(alpha = if (enabled) 0.8f else SegmentedDisabledAlpha)
                        } else {
                            Color.Unspecified
                        }
                    )
                }
            },
            trailingContent = {
                RadioButton(
                    selected = selected,
                    onClick = null,
                    enabled = enabled,
                    modifier = Modifier.graphicsLayer {
                        val scale = 1f - RadioPressScaleDelta * pressFeedback.pressProgress.value
                        scaleX = scale
                        scaleY = scale
                    }
                )
            },
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(interactionSource, pressFeedback.ripple),
            enabled = enabled
        )
    }
}

@Composable
fun ExpressiveSegmentedListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shapes: ListItemShapes = currentSegmentedShapes(),
    selected: Boolean = false,
    colors: ListItemColors? = null,
    interactionSource: MutableInteractionSource? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val resolvedColors = colors ?: ListItemDefaults.expressiveSegmentedColors()
    if (onClick == null && onLongClick == null) {
        val containerColor = when {
            !enabled -> resolvedColors.disabledContainerColor
            selected -> resolvedColors.selectedContainerColor
            else -> resolvedColors.containerColor
        }
        val contentColor = when {
            !enabled -> resolvedColors.disabledContentColor
            selected -> resolvedColors.selectedContentColor
            else -> resolvedColors.contentColor
        }
        val itemShape = if (selected) shapes.selectedShape else shapes.shape
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Box(
                modifier = modifier
                    .fadeDuringSliderPeek()
                    .fillMaxWidth()
                    .clip(itemShape)
                    .background(containerColor),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = StaticItemMinHeight)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    leadingContent?.invoke()
                    Column(modifier = Modifier.weight(1f)) {
                        content()
                        supportingContent?.invoke()
                    }
                    trailingContent?.invoke()
                }
            }
        }
        return
    }

    val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val hapticLongClick = rememberHapticLongClick(onLongClick)
    val resolvedShapes = remember(shapes, selected) {
        if (selected) shapes.copy(pressedShape = shapes.selectedShape) else shapes
    }
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = resolvedInteractionSource,
        shapes = resolvedShapes,
        enabled = enabled,
        selected = selected,
        rippleColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
        animatePressProgress = false,
    )
    val parentRippleConfig = LocalRippleConfiguration.current

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        SegmentedListItem(
            selected = selected,
            onClick = onClick ?: {},
            onLongClick = hapticLongClick,
            enabled = enabled,
            shapes = resolvedShapes,
            verticalAlignment = Alignment.CenterVertically,
            colors = resolvedColors,
            leadingContent = restoreRippleSlot(parentRippleConfig, leadingContent),
            trailingContent = restoreRippleSlot(parentRippleConfig, trailingContent),
            supportingContent = restoreRippleSlot(parentRippleConfig, supportingContent),
            content = {
                CompositionLocalProvider(LocalRippleConfiguration provides parentRippleConfig, content = content)
            },
            interactionSource = resolvedInteractionSource,
            modifier = modifier
                .fadeDuringSliderPeek()
                .fillMaxWidth()
                .indication(resolvedInteractionSource, pressFeedback.ripple)
        )
    }
}

private fun restoreRippleSlot(
    configuration: RippleConfiguration?,
    slot: (@Composable () -> Unit)?,
): (@Composable () -> Unit)? = slot?.let { content ->
    {
        CompositionLocalProvider(LocalRippleConfiguration provides configuration, content = content)
    }
}

// endregion

// region 2. 容器与作用域

@Composable
fun SegmentedGroup(
    modifier: Modifier = Modifier,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    content: SegmentedGroupScope.() -> Unit
) {
    val scope = SegmentedGroupScope().apply(content)
    RenderSegmentedGroupElements(
        elements = scope.elements,
        outerCorner = outerCorner,
        innerCorner = innerCorner,
        containerColor = containerColor,
        modifier = modifier,
    )
}

@Composable
private fun RenderSegmentedGroupElements(
    elements: List<SegmentedGroupElement>,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    // 动态块即便当前目标态为空也必须保持挂载，避免直接卸载丢失退场收缩动画；保留声明序索引作为无 key 项的稳定兜底键
    val mountedElements = elements.mapIndexedNotNull { originalIndex, element ->
        if (element.isDynamicElement() || element.hasVisibleItems()) {
            originalIndex to element
        } else {
            null
        }
    }
    if (mountedElements.isEmpty()) return

    val hasAnimatedBlocks = mountedElements.any { it.second.isDynamicElement() }
    var firstActiveIndex = -1
    var lastActiveIndex = -1
    mountedElements.forEachIndexed { index, (_, element) ->
        if (element.hasVisibleItems()) {
            if (firstActiveIndex == -1) firstActiveIndex = index
            lastActiveIndex = index
        }
    }

    Column(modifier = modifier) {
        mountedElements.forEachIndexed { elemIndex, (originalIndex, element) ->
            val hasActivePrior = firstActiveIndex != -1 && firstActiveIndex < elemIndex
            val hasActiveSubsequent = lastActiveIndex > elemIndex

            when (element) {
                is SingleSegmentedGroupItem -> key(element.data.key ?: originalIndex) {
                    val slotModifier = if (hasActivePrior) {
                        Modifier.padding(top = AperireListSpacing.SegmentedItemGap)
                    } else {
                        Modifier
                    }
                    SegmentedItemHost(
                        itemData = element.data,
                        isTop = !hasActivePrior,
                        isBottom = !hasActiveSubsequent,
                        outerCorner = outerCorner,
                        innerCorner = innerCorner,
                        groupContainerColor = containerColor,
                        animateCorners = hasAnimatedBlocks,
                        modifier = slotModifier,
                    )
                }

                is AnimatedSegmentedGroupItems<*> -> RenderAnimatedSegmentedItems(
                    element = element,
                    hasActivePrior = hasActivePrior,
                    hasActiveSubsequent = hasActiveSubsequent,
                    outerCorner = outerCorner,
                    innerCorner = innerCorner,
                    containerColor = containerColor,
                )

                is ExpandableSegmentedGroupItems -> RenderExpandableSegmentedItems(
                    element = element,
                    hasActivePrior = hasActivePrior,
                    hasActiveSubsequent = hasActiveSubsequent,
                    outerCorner = outerCorner,
                    innerCorner = innerCorner,
                    containerColor = containerColor,
                )
            }
        }
    }
}

@Composable
private fun SegmentedItemHost(
    itemData: SegmentedGroupItemData,
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    groupContainerColor: Color?,
    modifier: Modifier = Modifier,
    animateCorners: Boolean = false,
) {
    val baseShape: CornerBasedShape = if (animateCorners) {
        rememberAnimatedVerticalCornersShape(
            topCorner = if (isTop) outerCorner else innerCorner,
            bottomCorner = if (isBottom) outerCorner else innerCorner,
            labelPrefix = "segmented_item",
        )
    } else {
        remember(isTop, isBottom, outerCorner, innerCorner) {
            segmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
        }
    }
    val pressedShape: CornerBasedShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        pressedSegmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    val itemShapes = rememberExpressiveShapes(baseShape, pressedShape)
    val itemContainerColor = itemData.containerColor ?: groupContainerColor ?: MaterialTheme.colorScheme.surfaceBright

    CompositionLocalProvider(
        LocalSegmentedShape provides baseShape,
        LocalSegmentedListItemShapes provides itemShapes,
        LocalSegmentedContainerColor provides itemContainerColor,
        LocalAbsoluteTonalElevation provides 0.dp,
    ) {
        if (modifier === Modifier) {
            itemData.content()
        } else {
            Box(modifier = modifier) {
                itemData.content()
            }
        }
    }
}

fun LazyListScope.segmentedGroup(
    keyPrefix: String,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    containerColor: Color? = null,
    bottomSpacing: Dp = 0.dp,
    animateItems: Boolean = false,
    content: SegmentedGroupScope.() -> Unit,
) {
    val scope = SegmentedGroupScope().apply(content)
    if (!scope.hasMountedElements()) return

    emitSegmentedGroupInLazyList(
        keyPrefix = keyPrefix,
        elements = scope.elements,
        outerCorner = outerCorner,
        innerCorner = innerCorner,
        containerColor = containerColor,
        bottomSpacing = bottomSpacing,
        animateItems = animateItems,
    )
}

/**
 * Declares structured settings sections directly in a [LazyListScope] with automatic,
 * contract-enforced vertical spacing across headers, standalone blocks (cards, button groups,
 * galleries), expandable blocks, and segmented groups without sacrificing per-row lazy virtualization
 * for static lists.
 */
fun LazyListScope.settingsSections(
    headerBottomSpacing: Dp = AperireListSpacing.HeaderBottomGap,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
    content: SettingsSectionsScope.() -> Unit,
) {
    val scope = SettingsSectionsScope().apply(content)
    val resolvedSections = scope.sections.mapNotNull { section ->
        val mountedBlocks = section.blocks.mapNotNull { block ->
            when (block) {
                is SettingsSectionBlock.Standalone -> block
                is SettingsSectionBlock.Expandable -> block
                is SettingsSectionBlock.Segmented -> {
                    if (block.hasMountedElements()) block else null
                }
            }
        }
        if (section.header == null && mountedBlocks.isEmpty()) null
        else section.copy(blocks = mountedBlocks)
    }

    resolvedSections.forEachIndexed { sectionIndex, section ->
        val isLastSection = sectionIndex == resolvedSections.lastIndex

        section.header?.let { headerContent ->
            val headerBottom = resolveSectionHeaderBottomSpacing(
                hasBlocks = section.blocks.isNotEmpty(),
                isLastSection = isLastSection,
                headerBottomSpacing = headerBottomSpacing,
                sectionSpacing = sectionSpacing,
            )
            item(
                key = "${section.keyPrefix}_header",
                contentType = "settings_section_header",
            ) {
                Box(
                    modifier = Modifier
                        .fadeDuringSliderPeek()
                        .fillMaxWidth()
                        .padding(bottom = headerBottom)
                ) {
                    headerContent()
                }
            }
        }

        val lastNonExpandableIndex = section.blocks.indexOfLast { it !is SettingsSectionBlock.Expandable }
        section.blocks.forEachIndexed { blockIndex, block ->
            val isLastBlockInSection = blockIndex == section.blocks.lastIndex
            val hasFollowingNonExpandable = lastNonExpandableIndex > blockIndex

            when (block) {
                is SettingsSectionBlock.Standalone -> {
                    val blockBottom = resolveSectionBlockBottomSpacing(
                        isLastBlockInSection = isLastBlockInSection,
                        isLastSection = isLastSection,
                        hasFollowingNonExpandable = hasFollowingNonExpandable,
                        blockSpacing = blockSpacing,
                        sectionSpacing = sectionSpacing,
                    )
                    item(
                        key = "${section.keyPrefix}_${block.key}",
                        contentType = block.contentType,
                    ) {
                        val peekModifier = if (block.fadeDuringSliderPeek) {
                            Modifier.fadeDuringSliderPeek()
                        } else {
                            Modifier
                        }
                        Box(
                            modifier = peekModifier
                                .fillMaxWidth()
                                .padding(bottom = blockBottom)
                        ) {
                            block.content()
                        }
                    }
                }

                is SettingsSectionBlock.Expandable -> {
                    val spacing = resolveExpandableBlockSpacing(
                        hasPriorBlock = blockIndex > 0,
                        isLastBlockInSection = isLastBlockInSection,
                        isLastSection = isLastSection,
                        hasFollowingNonExpandable = hasFollowingNonExpandable,
                        blockSpacing = blockSpacing,
                        sectionSpacing = sectionSpacing,
                    )
                    item(
                        key = "${section.keyPrefix}_${block.key}",
                        contentType = block.contentType,
                    ) {
                        val peekModifier = if (block.fadeDuringSliderPeek) {
                            Modifier.fadeDuringSliderPeek()
                        } else {
                            Modifier
                        }
                        val outerModifier = if (spacing.outerBottom > 0.dp) {
                            peekModifier
                                .fillMaxWidth()
                                .padding(bottom = spacing.outerBottom)
                        } else {
                            peekModifier.fillMaxWidth()
                        }
                        Box(modifier = outerModifier) {
                            AnimatedVisibility(
                                visible = block.expanded,
                                enter = MotionTokens.verticalExpandEnter(),
                                exit = MotionTokens.verticalExpandExit(),
                                label = "settings_expandable_block_${block.key}",
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            top = spacing.innerTop,
                                            bottom = spacing.innerBottom,
                                        )
                                ) {
                                    block.content()
                                }
                            }
                        }
                    }
                }

                is SettingsSectionBlock.Segmented -> {
                    val blockBottom = resolveSectionBlockBottomSpacing(
                        isLastBlockInSection = isLastBlockInSection,
                        isLastSection = isLastSection,
                        hasFollowingNonExpandable = hasFollowingNonExpandable,
                        blockSpacing = blockSpacing,
                        sectionSpacing = sectionSpacing,
                    )
                    val groupPrefix = if (block.key != null) {
                        "${section.keyPrefix}_${block.key}"
                    } else {
                        "${section.keyPrefix}_group_$blockIndex"
                    }
                    emitSegmentedGroupInLazyList(
                        keyPrefix = groupPrefix,
                        elements = block.elements,
                        outerCorner = block.outerCorner,
                        innerCorner = block.innerCorner,
                        containerColor = block.containerColor,
                        bottomSpacing = blockBottom,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.emitSegmentedGroupInLazyList(
    keyPrefix: String,
    elements: List<SegmentedGroupElement>,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color?,
    bottomSpacing: Dp,
    animateItems: Boolean = false,
) {
    if (elements.any { it.isDynamicElement() }) {
        item(
            key = "${keyPrefix}_group",
            contentType = "dynamic_segmented_group",
        ) {
            val groupModifier = (if (bottomSpacing > 0.dp) {
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomSpacing)
            } else {
                Modifier.fillMaxWidth()
            }).then(if (animateItems) Modifier.aperireAnimateItem(this) else Modifier)
            RenderSegmentedGroupElements(
                elements = elements,
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                containerColor = containerColor ?: defaultSegmentedContainerColor(),
                modifier = groupModifier,
            )
        }
        return
    }

    val visibleItems = elements.mapNotNull { (it as? SingleSegmentedGroupItem)?.data?.takeIf(SegmentedGroupItemData::visible) }
    if (visibleItems.isEmpty()) return

    val lastIndex = visibleItems.lastIndex
    visibleItems.forEachIndexed { index, itemData ->
        val isTop = index == 0
        val isBottom = index == lastIndex
        val resolvedKey = itemData.key?.let { "${keyPrefix}_$it" } ?: "${keyPrefix}_$index"
        val itemBottomPadding = if (isBottom) bottomSpacing else AperireListSpacing.SegmentedItemGap
        val baseSlotModifier = if (itemBottomPadding > 0.dp) {
            Modifier.padding(bottom = itemBottomPadding)
        } else {
            Modifier
        }

        item(
            key = resolvedKey,
            contentType = itemData.contentType,
        ) {
            val slotModifier = if (animateItems) {
                baseSlotModifier.aperireAnimateItem(this)
            } else {
                baseSlotModifier
            }
            SegmentedItemHost(
                itemData = itemData,
                isTop = isTop,
                isBottom = isBottom,
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                groupContainerColor = containerColor,
                modifier = slotModifier,
            )
        }
    }
}

internal data class ExpandableBlockSpacing(
    val innerTop: Dp,
    val innerBottom: Dp,
    val outerBottom: Dp,
)

internal fun resolveSectionHeaderBottomSpacing(
    hasBlocks: Boolean,
    isLastSection: Boolean,
    headerBottomSpacing: Dp = AperireListSpacing.HeaderBottomGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): Dp = when {
    hasBlocks -> headerBottomSpacing
    isLastSection -> 0.dp
    else -> sectionSpacing
}

internal fun resolveSectionBlockBottomSpacing(
    isLastBlockInSection: Boolean,
    isLastSection: Boolean,
    hasFollowingNonExpandable: Boolean = !isLastBlockInSection,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): Dp = when {
    !isLastBlockInSection && hasFollowingNonExpandable -> blockSpacing
    !isLastBlockInSection -> 0.dp
    !isLastSection -> sectionSpacing
    else -> 0.dp
}

internal fun resolveExpandableBlockSpacing(
    hasPriorBlock: Boolean,
    isLastBlockInSection: Boolean,
    isLastSection: Boolean,
    hasFollowingNonExpandable: Boolean,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): ExpandableBlockSpacing = if (hasFollowingNonExpandable) {
    ExpandableBlockSpacing(
        innerTop = 0.dp,
        innerBottom = blockSpacing,
        outerBottom = 0.dp,
    )
} else {
    ExpandableBlockSpacing(
        innerTop = if (hasPriorBlock) blockSpacing else 0.dp,
        innerBottom = 0.dp,
        outerBottom = if (isLastBlockInSection && !isLastSection) sectionSpacing else 0.dp,
    )
}

@LazyScopeMarker
class SettingsSectionsScope {
    internal val sections = mutableListOf<SettingsSectionData>()

    fun section(
        keyPrefix: String,
        @StringRes titleRes: Int? = null,
        title: String? = null,
        header: (@Composable () -> Unit)? = null,
        content: SettingsSectionScope.() -> Unit,
    ) {
        val resolvedHeader: (@Composable () -> Unit)? = header
            ?: title?.let { text ->
                {
                    SectionHeaderText(
                        title = text,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            ?: titleRes?.let { res ->
                {
                    SectionHeaderText(
                        title = stringResource(res),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        val sectionScope = SettingsSectionScope().apply(content)
        sections.add(
            SettingsSectionData(
                keyPrefix = keyPrefix,
                header = resolvedHeader,
                blocks = sectionScope.blocks,
            )
        )
    }
}

@LazyScopeMarker
class SettingsSectionScope {
    internal val blocks = mutableListOf<SettingsSectionBlock>()

    fun block(
        key: String,
        contentType: Any? = "settings_block",
        fadeDuringSliderPeek: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        blocks.add(
            SettingsSectionBlock.Standalone(
                key = key,
                contentType = contentType,
                fadeDuringSliderPeek = fadeDuringSliderPeek,
                content = content,
            )
        )
    }

    fun expandableBlock(
        key: String,
        expanded: Boolean,
        contentType: Any? = "settings_expandable_block",
        fadeDuringSliderPeek: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        blocks.add(
            SettingsSectionBlock.Expandable(
                key = key,
                expanded = expanded,
                contentType = contentType,
                fadeDuringSliderPeek = fadeDuringSliderPeek,
                content = content,
            )
        )
    }

    fun segmentedGroup(
        key: String? = null,
        outerCorner: Dp = 16.dp,
        innerCorner: Dp = 4.dp,
        containerColor: Color? = null,
        content: SegmentedGroupScope.() -> Unit,
    ) {
        val groupScope = SegmentedGroupScope().apply(content)
        blocks.add(
            SettingsSectionBlock.Segmented(
                key = key,
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                containerColor = containerColor,
                elements = groupScope.elements,
            )
        )
    }
}

internal data class SettingsSectionData(
    val keyPrefix: String,
    val header: (@Composable () -> Unit)?,
    val blocks: List<SettingsSectionBlock>,
)

internal sealed interface SettingsSectionBlock {
    data class Standalone(
        val key: String,
        val contentType: Any?,
        val fadeDuringSliderPeek: Boolean,
        val content: @Composable () -> Unit,
    ) : SettingsSectionBlock

    data class Expandable(
        val key: String,
        val expanded: Boolean,
        val contentType: Any?,
        val fadeDuringSliderPeek: Boolean,
        val content: @Composable () -> Unit,
    ) : SettingsSectionBlock

    data class Segmented(
        val key: String?,
        val outerCorner: Dp,
        val innerCorner: Dp,
        val containerColor: Color?,
        val elements: List<SegmentedGroupElement>,
    ) : SettingsSectionBlock {
        fun hasMountedElements(): Boolean = elements.hasMountedElements()
    }
}

private fun List<SegmentedGroupElement>.hasMountedElements(): Boolean =
    any { it.isDynamicElement() || it.hasVisibleItems() }

@LazyScopeMarker
open class SegmentedItemsScope {
    internal val elements = mutableListOf<SegmentedGroupElement>()

    internal fun visibleItems(): List<SegmentedGroupItemData> =
        elements.mapNotNull { (it as? SingleSegmentedGroupItem)?.data?.takeIf(SegmentedGroupItemData::visible) }

    fun item(
        key: Any? = null,
        contentType: Any? = "segmented_item",
        visible: Boolean = true,
        containerColor: Color? = null,
        content: @Composable () -> Unit
    ) {
        elements.add(
            SingleSegmentedGroupItem(
                SegmentedGroupItemData(
                    key = key,
                    contentType = contentType,
                    visible = visible,
                    containerColor = containerColor,
                    content = content
                )
            )
        )
    }

    fun <T> items(
        items: List<T>,
        key: ((T) -> Any)? = null,
        contentType: (T) -> Any? = { "segmented_item" },
        visible: (T) -> Boolean = { true },
        containerColor: ((T) -> Color?)? = null,
        itemContent: @Composable (T) -> Unit
    ) {
        items.forEach { data ->
            item(
                key = key?.invoke(data),
                contentType = contentType(data),
                visible = visible(data),
                containerColor = containerColor?.invoke(data),
                content = { itemContent(data) }
            )
        }
    }
}

@LazyScopeMarker
class SegmentedGroupScope : SegmentedItemsScope() {
    internal fun hasMountedElements(): Boolean = elements.hasMountedElements()

    fun <S> animatedItems(
        targetState: S,
        orderedStates: List<S> = emptyList(),
        key: ((S) -> Any)? = null,
        transition: SwitchTransition = SwitchTransition.SharedAxis(),
        content: SegmentedItemsScope.(S) -> Unit
    ) {
        elements.add(
            AnimatedSegmentedGroupItems(
                targetState = targetState,
                orderedStates = orderedStates,
                key = key,
                transition = transition,
                content = content
            )
        )
    }

    fun expandableItems(
        expanded: Boolean,
        content: SegmentedItemsScope.() -> Unit,
    ) {
        elements.add(
            ExpandableSegmentedGroupItems(
                expanded = expanded,
                content = content,
            )
        )
    }

    fun expandableItem(
        visible: Boolean,
        key: Any? = null,
        containerColor: Color? = null,
        content: @Composable () -> Unit,
    ) {
        expandableItems(expanded = visible) {
            item(
                key = key,
                containerColor = containerColor,
                content = content,
            )
        }
    }
}

internal sealed interface SegmentedGroupElement {
    fun hasVisibleItems(): Boolean
}

private fun SegmentedGroupElement.isDynamicElement(): Boolean =
    this is AnimatedSegmentedGroupItems<*> || this is ExpandableSegmentedGroupItems

internal data class SingleSegmentedGroupItem(
    val data: SegmentedGroupItemData
) : SegmentedGroupElement {
    override fun hasVisibleItems(): Boolean = data.visible
}

internal class ExpandableSegmentedGroupItems(
    val expanded: Boolean,
    val content: SegmentedItemsScope.() -> Unit,
) : SegmentedGroupElement {
    private var cachedItems: List<SegmentedGroupItemData>? = null

    fun getItems(): List<SegmentedGroupItemData> =
        cachedItems ?: SegmentedItemsScope().apply(content).visibleItems().also { cachedItems = it }

    override fun hasVisibleItems(): Boolean = expanded && getItems().isNotEmpty()
}

internal class AnimatedSegmentedGroupItems<S>(
    val targetState: S,
    val orderedStates: List<S> = emptyList(),
    val key: ((S) -> Any)? = null,
    val transition: SwitchTransition = SwitchTransition.SharedAxis(),
    val content: SegmentedItemsScope.(S) -> Unit
) : SegmentedGroupElement {
    private var cachedTargetItems: List<SegmentedGroupItemData>? = null

    fun getTargetItems(): List<SegmentedGroupItemData> =
        cachedTargetItems ?: build(targetState).visibleItems().also { cachedTargetItems = it }

    fun build(state: S): SegmentedItemsScope = SegmentedItemsScope().apply { content(this, state) }

    override fun hasVisibleItems(): Boolean = getTargetItems().isNotEmpty()
}

internal data class SegmentedGroupItemData(
    val key: Any? = null,
    val contentType: Any? = "segmented_item",
    val visible: Boolean,
    val containerColor: Color? = null,
    val content: @Composable () -> Unit
)

@Composable
private fun <S> RenderAnimatedSegmentedItems(
    element: AnimatedSegmentedGroupItems<S>,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    // 使用跟随动态尺寸的圆角外框裁切，避免 SizeTransform 默认矩形裁切在高度收缩时把底部圆角削平
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (hasActivePrior) 0.dp else outerCorner,
        bottomCorner = if (hasActiveSubsequent) innerCorner else outerCorner,
        labelPrefix = "segmented_animated_clip",
    )

    DirectionalSwitchContent(
        targetState = element.targetState,
        orderedItems = element.orderedStates,
        transition = element.transition.withClip(false),
        contentKey = element.key ?: { state: S -> state ?: Unit },
        label = "segmented_animated_items",
        modifier = Modifier
            .fillMaxWidth()
            .clip(blockClipShape),
    ) { state ->
        val subItems = if (state == element.targetState) {
            element.getTargetItems()
        } else {
            element.build(state).visibleItems()
        }

        DynamicSegmentedItemsColumn(
            subItems = subItems,
            hasActivePrior = hasActivePrior,
            hasActiveSubsequent = hasActiveSubsequent,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            containerColor = containerColor,
        )
    }
}

@Composable
private fun RenderExpandableSegmentedItems(
    element: ExpandableSegmentedGroupItems,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    val subItems = element.getItems()
    val isVisible = element.expanded && subItems.isNotEmpty()
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (hasActivePrior) 0.dp else outerCorner,
        bottomCorner = if (hasActiveSubsequent) innerCorner else outerCorner,
        labelPrefix = "segmented_expandable_clip",
    )

    AnimatedVisibility(
        visible = isVisible,
        enter = MotionTokens.verticalExpandEnter(),
        exit = MotionTokens.verticalExpandExit(),
        label = "segmented_expandable_items",
        modifier = Modifier
            .fillMaxWidth()
            .clip(blockClipShape),
    ) {
        DynamicSegmentedItemsColumn(
            subItems = subItems,
            hasActivePrior = hasActivePrior,
            hasActiveSubsequent = hasActiveSubsequent,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            containerColor = containerColor,
        )
    }
}

@Composable
private fun DynamicSegmentedItemsColumn(
    subItems: List<SegmentedGroupItemData>,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    if (subItems.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.SegmentedItemGap),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasActivePrior) {
                    Modifier.padding(top = AperireListSpacing.SegmentedItemGap)
                } else {
                    Modifier
                }
            ),
    ) {
        val lastIndex = subItems.lastIndex
        subItems.forEachIndexed { subIndex, itemData ->
            key(itemData.key ?: subIndex) {
                SegmentedItemHost(
                    itemData = itemData,
                    isTop = !hasActivePrior && subIndex == 0,
                    isBottom = !hasActiveSubsequent && subIndex == lastIndex,
                    outerCorner = outerCorner,
                    innerCorner = innerCorner,
                    groupContainerColor = containerColor,
                    animateCorners = true,
                )
            }
        }
    }
}

// endregion

// region 3. 形状、按压反馈与配色

@Composable
fun rememberHapticLongClick(onLongClick: (() -> Unit)?): (() -> Unit)? {
    val haptics = AperireHaptics.current
    val latest by rememberUpdatedState(onLongClick)
    val hasAction = onLongClick != null
    return remember(haptics, hasAction) {
        if (hasAction) {
            val action: () -> Unit = {
                haptics.longPress()
                latest?.invoke()
            }
            action
        } else {
            null
        }
    }
}

@Stable
internal class SegmentedPressFeedback(
    val ripple: IndicationNodeFactory,
    val pressProgress: State<Float>,
)

@Composable
internal fun rememberSegmentedPressFeedback(
    interactionSource: MutableInteractionSource,
    shapes: ListItemShapes,
    enabled: Boolean,
    selected: Boolean = false,
    rippleColor: Color = MaterialTheme.colorScheme.primary,
    animatePressProgress: Boolean = true,
): SegmentedPressFeedback {
    val restShape = if (selected) shapes.selectedShape else shapes.shape
    val pressedShape = if (selected) shapes.selectedShape else shapes.pressedShape
    val needsCornerMorph = restShape != pressedShape
    val activePressed = if (animatePressProgress || needsCornerMorph) {
        val isPressed by interactionSource.collectIsPressedAsState()
        isPressed && enabled
    } else {
        false
    }

    val choreographyProgress: State<Float> = if (animatePressProgress) {
        animateFloatAsState(
            targetValue = if (activePressed) 1f else 0f,
            animationSpec = MotionTokens.BouncyInteractiveFloat,
            label = "segmented_press_choreography",
        )
    } else {
        ZeroFloatState
    }

    val rippleShape = if (needsCornerMorph) {
        val cornerProgress = animateFloatAsState(
            targetValue = if (activePressed) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "segmented_press_corner",
        )
        rememberMorphingCornerShape(
            restShape = restShape,
            pressedShape = pressedShape,
            progress = cornerProgress,
        )
    } else {
        restShape
    }
    val ripple = rememberLuminousRipple(
        shape = rippleShape,
        color = rippleColor,
    )

    return remember(ripple, choreographyProgress) {
        SegmentedPressFeedback(
            ripple = ripple,
            pressProgress = choreographyProgress,
        )
    }
}

@Composable
fun currentSegmentedShapes(): ListItemShapes =
    LocalSegmentedListItemShapes.current ?: ListItemDefaults.expressiveSegmentedShapes(0, 1)

@Composable
private fun rememberExpressiveShapes(
    baseShape: CornerBasedShape,
    pressedShape: CornerBasedShape,
): ListItemShapes {
    val defaultShapes = ListItemDefaults.shapes()
    return remember(baseShape, pressedShape, defaultShapes) {
        defaultShapes.copy(
            shape = baseShape,
            selectedShape = PillShape,
            focusedShape = baseShape,
            hoveredShape = baseShape,
            pressedShape = pressedShape,
        )
    }
}

@Composable
private fun titleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurface
    else MaterialTheme.colorScheme.onSurface.copy(alpha = SegmentedDisabledAlpha)

@Composable
internal fun subtitleColor(enabled: Boolean): Color =
    if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = SegmentedDisabledAlpha)

@Composable
fun SegmentedItemTitle(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Medium,
    color: Color = Color.Unspecified,
) {
    val resolvedColor = if (color == Color.Unspecified) titleColor(enabled) else color
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = fontWeight,
        color = resolvedColor,
    )
}

@Composable
fun SegmentedItemSubtitle(
    text: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    val resolvedColor = if (color == Color.Unspecified) subtitleColor(enabled) else color
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = resolvedColor,
    )
}

@Composable
private fun SegmentedPressLeadingIcon(
    icon: ImageVector,
    pressProgressProvider: () -> Float,
    enabled: Boolean,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val alpha = if (enabled) 1f else SegmentedDisabledAlpha
    Surface(
        shape = CircleShape,
        color = containerColor.copy(alpha = containerColor.alpha * alpha),
        modifier = Modifier
            .size(LeadingIconContainerSize)
            .graphicsLayer {
                val scale = 1f - LeadingIconPressScaleDelta * pressProgressProvider()
                scaleX = scale
                scaleY = scale
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor.copy(alpha = contentColor.alpha * alpha),
                modifier = Modifier.size(LeadingIconSize)
            )
        }
    }
}

@Composable
fun rememberAnimatedVerticalCornersShape(
    topCorner: Dp,
    bottomCorner: Dp,
    labelPrefix: String = "segmented_vertical_corners",
): CornerBasedShape {
    val topCornerState = animateDpAsState(
        targetValue = topCorner,
        animationSpec = MotionTokens.expressiveCorner(),
        label = "${labelPrefix}_top_corner",
    )
    val bottomCornerState = animateDpAsState(
        targetValue = bottomCorner,
        animationSpec = MotionTokens.expressiveCorner(),
        label = "${labelPrefix}_bottom_corner",
    )
    // 通过 CornerSize 将动画 State 读取延迟至 Draw/Outline 阶段，避免圆角过渡期间逐帧穿透重组
    return remember(topCornerState, bottomCornerState) {
        val topSize = object : CornerSize {
            override fun toPx(shapeSize: Size, density: Density): Float =
                with(density) { topCornerState.value.toPx() }
        }
        val bottomSize = object : CornerSize {
            override fun toPx(shapeSize: Size, density: Density): Float =
                with(density) { bottomCornerState.value.toPx() }
        }
        RoundedCornerShape(
            topStart = topSize,
            topEnd = topSize,
            bottomStart = bottomSize,
            bottomEnd = bottomSize,
        )
    }
}

internal fun resolvePressedCornerDps(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
): Pair<Dp, Dp> {
    val pressedInner = maxOf(innerCorner, minOf(outerCorner, PressedInnerCorner))
    val pressedOuter = (outerCorner + PressedOuterCornerDelta).coerceAtMost(PressedCornerMax)
    val pressedStandalone = (outerCorner + PressedStandaloneCornerDelta).coerceAtMost(PressedCornerMax)
    return when {
        isTop && isBottom -> pressedStandalone to pressedStandalone
        isTop -> pressedOuter to pressedInner
        isBottom -> pressedInner to pressedOuter
        else -> pressedInner to pressedInner
    }
}

private fun pressedSegmentedItemShape(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
): CornerBasedShape {
    if (outerCorner == 16.dp && innerCorner == 4.dp) {
        return when {
            isTop && isBottom -> DefaultPressedSingleSegmentShape
            isTop -> DefaultPressedTopSegmentShape
            isBottom -> DefaultPressedBottomSegmentShape
            else -> DefaultPressedMiddleSegmentShape
        }
    }
    val (topCorner, bottomCorner) = resolvePressedCornerDps(isTop, isBottom, outerCorner, innerCorner)
    return if (topCorner == bottomCorner) {
        RoundedCornerShape(topCorner)
    } else {
        RoundedCornerShape(
            topStart = topCorner,
            topEnd = topCorner,
            bottomStart = bottomCorner,
            bottomEnd = bottomCorner,
        )
    }
}

private fun segmentedItemShape(
    isTop: Boolean,
    isBottom: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp
): CornerBasedShape {
    if (outerCorner == 16.dp && innerCorner == 4.dp) {
        return when {
            isTop && isBottom -> DefaultSingleSegmentShape
            isTop -> DefaultTopSegmentShape
            isBottom -> DefaultBottomSegmentShape
            else -> DefaultMiddleSegmentShape
        }
    }
    return when {
        isTop && isBottom -> RoundedCornerShape(outerCorner)
        isTop -> RoundedCornerShape(
            topStart = outerCorner,
            topEnd = outerCorner,
            bottomStart = innerCorner,
            bottomEnd = innerCorner
        )
        isBottom -> RoundedCornerShape(
            topStart = innerCorner,
            topEnd = innerCorner,
            bottomStart = outerCorner,
            bottomEnd = outerCorner
        )
        else -> RoundedCornerShape(innerCorner)
    }
}

fun segmentedShape(
    index: Int,
    count: Int,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp
): CornerBasedShape = segmentedItemShape(
    isTop = (index == 0),
    isBottom = (count <= 1 || index == count - 1),
    outerCorner = outerCorner,
    innerCorner = innerCorner
)

@Composable
fun ListItemDefaults.expressiveSegmentedShapes(
    index: Int,
    count: Int,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
): ListItemShapes {
    val isTop = index == 0
    val isBottom = count <= 1 || index == count - 1
    val baseShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        segmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    val pressedShape = remember(isTop, isBottom, outerCorner, innerCorner) {
        pressedSegmentedItemShape(isTop, isBottom, outerCorner, innerCorner)
    }
    return rememberExpressiveShapes(baseShape, pressedShape)
}

@Composable
fun ListItemDefaults.rememberReorderableSegmentedShapes(
    index: Int,
    count: Int,
    isPressed: Boolean,
    isDragged: Boolean,
    outerCorner: Dp = 16.dp,
    innerCorner: Dp = 4.dp,
    draggedCorner: Dp = (outerCorner + PressedStandaloneCornerDelta).coerceAtMost(PressedCornerMax),
): ListItemShapes {
    val isTop = index == 0
    val isBottom = count <= 1 || index == count - 1
    val (targetTopCorner, targetBottomCorner) = when {
        isDragged -> draggedCorner to draggedCorner
        isPressed -> resolvePressedCornerDps(isTop, isBottom, outerCorner, innerCorner)
        else -> (if (isTop) outerCorner else innerCorner) to (if (isBottom) outerCorner else innerCorner)
    }
    val animatedShape = rememberAnimatedVerticalCornersShape(
        topCorner = targetTopCorner,
        bottomCorner = targetBottomCorner,
        labelPrefix = "segmented_reorder_item",
    )
    return rememberExpressiveShapes(baseShape = animatedShape, pressedShape = animatedShape)
}

@Composable
fun ListItemDefaults.expressiveSegmentedColors(
    containerColor: Color = defaultSegmentedContainerColor(),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    selectedLeadingContentColor: Color = selectedContentColor,
    selectedTrailingContentColor: Color = MaterialTheme.colorScheme.primary,
): ListItemColors = segmentedColors(
    containerColor = containerColor,
    contentColor = contentColor,
    selectedContainerColor = selectedContainerColor,
    selectedContentColor = selectedContentColor,
    selectedLeadingContentColor = selectedLeadingContentColor,
    selectedTrailingContentColor = selectedTrailingContentColor,
    disabledContainerColor = containerColor.copy(alpha = SegmentedDisabledAlpha),
    disabledContentColor = contentColor.copy(alpha = SegmentedDisabledAlpha)
)

// endregion

// region 4. 预览

@Preview(name = "Segmented Group - Normal", showBackground = true)
@Composable
private fun SegmentedGroupPreview() {
    AperireTheme {
        var switchChecked by remember { mutableStateOf(true) }
        var sliderValue by remember { mutableFloatStateOf(16f) }
        var selectedRadio by remember { mutableStateOf("系统") }

        Box(modifier = Modifier.padding(16.dp)) {
            SegmentedGroup {
                item {
                    SegmentedNavigationItem(
                        title = "主题调色板",
                        subtitle = "探索 Material You 动态配色与调色风格",
                        icon = AperireIcons.Palette,
                        onClick = {}
                    )
                }
                item {
                    SegmentedSwitchItem(
                        title = "音效反馈",
                        subtitle = "按键与手势微触觉提示",
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it },
                        icon = AperireIcons.VolumeUp
                    )
                }
                item {
                    SegmentedSliderItem(
                        title = "正文字号",
                        valueBadgeText = "${sliderValue.toInt()} sp",
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = 12f..28f,
                        defaultValue = 16f,
                        minLabel = "小",
                        maxLabel = "大"
                    )
                }
                item {
                    SegmentedRadioItem(
                        title = "跟随系统语言",
                        selected = selectedRadio == "系统",
                        icon = AperireIcons.Language,
                        onClick = { selectedRadio = "系统" }
                    )
                }
            }
        }
    }
}

@Preview(name = "Segmented Group - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SegmentedGroupDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        var switchChecked by remember { mutableStateOf(false) }
        Box(modifier = Modifier.padding(16.dp)) {
            SegmentedGroup {
                item {
                    SegmentedNavigationItem(
                        title = "书籍分类管理",
                        onClick = {}
                    )
                }
                item {
                    SegmentedSwitchItem(
                        title = "自动同步",
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it }
                    )
                }
            }
        }
    }
}

// endregion
