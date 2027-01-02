package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.hapticClick

private const val ExpandedChevronRotation = 180f
private const val ExpandableDividerAlpha = 0.45f
private val ListItemHorizontalPadding = 16.dp
private val ListItemOneLineMinHeight = 60.dp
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
            .padding(start = ListItemHorizontalPadding, bottom = AperireListSpacing.SettingsHeaderGap),
    )
}

@Composable
internal fun SectionHeaderText(
    title: String,
    modifier: Modifier = Modifier,
    animateNumbers: Boolean = false,
) {
    val style = SettingsTypography.titleSmallEmphasized
    if (animateNumbers) {
        AperireTickerText(
            text = title,
            style = style,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            label = "section_header_ticker",
            modifier = modifier,
        )
    } else {
        Text(
            text = title,
            style = style,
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
    fontWeight: FontWeight = FontWeight.Normal,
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
        style = SettingsTypography.bodyLarge,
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
        style = SettingsTypography.bodyMedium,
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
        leadingContent = leadingContent ?: icon?.let { iconVector ->
            { ListLeadingIcon(icon = iconVector, enabled = enabled) }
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
            {
                Icon(
                    imageVector = resolvedTrailingIcon,
                    contentDescription = null,
                    tint = if (selected) {
                        selectedContent.copy(alpha = contentAlpha)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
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
fun AperireCheckboxItem(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    leadingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val checkbox: @Composable () -> Unit = { Checkbox(checked = checked, onCheckedChange = null) }
    AperireListItemSurface(
        interaction = ListItemInteraction.Toggleable(checked, onCheckedChange, Role.Checkbox),
        shapes = currentListItemShapes(),
        colors = aperireListColors(),
        selected = checked,
        leadingContent = leadingContent ?: checkbox,
        trailingContent = if (leadingContent != null) checkbox else null,
        modifier = modifier,
        content = content,
    )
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
            onCheckedChange = onCheckedChange,
        ),
        shapes = shapes,
        colors = switchColors,
        enabled = enabled,
        selected = false,
        leadingContent = leadingContent ?: icon?.let { iconVector ->
            { ListLeadingIcon(icon = iconVector, enabled = enabled) }
        },
        supportingContent = subtitle?.let { { AperireListItemSubtitle(it, enabled) } },
        trailingContent = {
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
    val effectiveEnabled = enabled && options.isNotEmpty()
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        SettingsDropdownRow(
            title = title,
            subtitle = subtitle,
            value = if (options.isEmpty()) "" else labelProvider(selectedValue),
            enabled = effectiveEnabled,
            leading = leadingContent ?: icon?.let { vector ->
                { ListLeadingIcon(icon = vector, enabled = effectiveEnabled) }
            },
            valueIcon = pillLeadingContent,
            onClick = { expanded = true },
        )
        AperirePopoverMenu(
            expanded = expanded && effectiveEnabled,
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

    AperireListItemSurface(
        interaction = ListItemInteraction.Selectable(
            selected = selected,
            onClick = onClick,
            role = Role.RadioButton,
        ),
        shapes = currentListItemShapes(),
        colors = aperireListColors(),
        enabled = enabled,
        selected = selected,
        leadingContent = icon?.let { iconVector ->
            { ListLeadingIcon(icon = iconVector, enabled = enabled) }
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
        trailingContent = {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled,
            )
        },
        modifier = modifier,
    ) {
        AperireListItemTitle(
            text = title,
            enabled = enabled,
            color = if (selected) selectedContent.copy(alpha = contentAlpha) else Color.Unspecified,
        )
    }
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
    interactionSource: MutableInteractionSource? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val resolvedColors = colors ?: aperireListColors()
    val interaction = if (onClick == null && onLongClick == null) {
        ListItemInteraction.Static
    } else {
        ListItemInteraction.Clickable(
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }

    AperireListItemSurface(
        interaction = interaction,
        shapes = shapes,
        colors = resolvedColors,
        enabled = enabled,
        selected = selected,
        interactionSource = interactionSource,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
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
                onClick = hapticClick(onToggle),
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
    headerTrailingContent: (@Composable () -> Unit)? = null,
    expandedContent: @Composable ColumnScope.() -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val restShape = LocalListItemShape.current ?: StandaloneListShape
    val pressState = rememberListItemPressState(
        interactionSource = interactionSource,
        restShape = restShape,
        pressedShape = if (expanded) restShape else StandaloneListShape,
        enabled = enabled,
    )
    val resolvedChevronTint = if (enabled) chevronTint else chevronTint.copy(alpha = ListDisabledAlpha)

    Column(
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth()
            .clip(pressState.activeShape)
            .background(containerColor),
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
                    indication = ripple(color = colorScheme.primary),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = hapticClick(onToggle),
                )
                .heightIn(min = ListItemOneLineMinHeight)
                .padding(headerPadding),
        ) {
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
        val onClick: (() -> Unit)? = null,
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
}

@Composable
internal fun AperireListItemSurface(
    interaction: ListItemInteraction,
    shapes: AperireListItemShapes,
    colors: AperireListItemColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    MaterialSettingsItem(
        interaction = interaction,
        shapes = shapes,
        colors = colors,
        enabled = enabled,
        selected = selected,
        modifier = modifier,
        interactionSource = interactionSource,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = supportingContent,
        content = content,
    )
}

@Composable
private fun ListLeadingIcon(
    icon: ImageVector,
    enabled: Boolean,
) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = listSubtitleColor(enabled),
        modifier = Modifier.size(24.dp),
    )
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
