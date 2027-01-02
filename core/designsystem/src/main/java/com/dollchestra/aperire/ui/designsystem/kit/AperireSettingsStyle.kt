package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.hapticCheckedChange
import com.dollchestra.aperire.ui.designsystem.theme.hapticClick
import com.dollchestra.aperire.ui.designsystem.theme.hapticToggle

internal val SettingsTypography = Typography()
private const val ValueWidthFractionNoSubtitle = 0.50f
private const val ValueWidthFractionWithSubtitle = 0.42f
private val SettingsRowHorizontalPadding = 32.dp
private val LeadingSlotWidth = 40.dp
private val TitleValueMinGap = 16.dp
private val ValueIconGap = 6.dp
private val ValueIconSlotWidth = 24.dp + ValueIconGap
private val ValueMeasureBuffer = 2.dp

@Composable
internal fun MaterialSettingsItem(
    interaction: ListItemInteraction,
    shapes: AperireListItemShapes,
    colors: AperireListItemColors,
    enabled: Boolean,
    selected: Boolean,
    leadingContent: (@Composable () -> Unit)?,
    trailingContent: (@Composable () -> Unit)?,
    supportingContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val itemShapes = ListItemDefaults.shapes(
        shape = shapes.shape,
        pressedShape = StandaloneListShape,
        selectedShape = shapes.shape,
        focusedShape = shapes.shape,
        hoveredShape = shapes.shape,
    )
    val itemColors = resolveSettingsItemColors(colors = colors, highlight = selected)
    val row = modifier.fadeDuringSliderPeek().fillMaxWidth().semantics {
        if (selected && interaction !is ListItemInteraction.Toggleable) this.selected = true
        when (interaction) {
            is ListItemInteraction.Toggleable -> role = interaction.role
            is ListItemInteraction.TriStateToggleable -> {
                role = interaction.role
                toggleableState = interaction.state
            }
            is ListItemInteraction.Selectable -> interaction.role?.let { role = it }
            is ListItemInteraction.Clickable -> interaction.role?.let { role = it }
            ListItemInteraction.Static -> Unit
        }
    }
    val currentContent by rememberUpdatedState(content)
    // Preserve child subtree state when an item toggles between Static and interactive SegmentedListItem overloads.
    val stableContent = remember { movableContentOf { currentContent() } }
    MaterialTheme(typography = SettingsTypography) {
        when (interaction) {
            ListItemInteraction.Static -> SegmentedListItem(
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = leadingContent, trailingContent = trailingContent,
                supportingContent = supportingContent, content = stableContent,
            )
            is ListItemInteraction.Clickable -> SegmentedListItem(
                onClick = hapticClick(interaction.onClick),
                // SegmentedListItem delegates long-press to combinedClickable(hapticFeedbackEnabled = true); avoid duplicate haptics.
                onLongClick = interaction.onLongClick,
                interactionSource = interactionSource,
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = leadingContent, trailingContent = trailingContent,
                supportingContent = supportingContent, content = stableContent,
            )
            is ListItemInteraction.Selectable -> SegmentedListItem(
                selected = interaction.selected,
                onClick = hapticClick(interaction.onClick),
                interactionSource = interactionSource,
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = leadingContent, trailingContent = trailingContent,
                supportingContent = supportingContent, content = stableContent,
            )
            is ListItemInteraction.Toggleable -> SegmentedListItem(
                checked = interaction.checked,
                onCheckedChange = hapticCheckedChange(interaction.onCheckedChange),
                interactionSource = interactionSource,
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = leadingContent, trailingContent = trailingContent,
                supportingContent = supportingContent, content = stableContent,
            )
            is ListItemInteraction.TriStateToggleable -> {
                val onTriStateToggle = hapticToggle(
                    checked = interaction.state == ToggleableState.On,
                    onClick = interaction.onClick,
                )
                SegmentedListItem(
                    checked = interaction.state == ToggleableState.On,
                    onCheckedChange = { onTriStateToggle() },
                    interactionSource = interactionSource,
                    shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = leadingContent, trailingContent = trailingContent,
                    supportingContent = supportingContent, content = stableContent,
                )
            }
        }
    }
}

@Composable
private fun resolveSettingsItemColors(
    colors: AperireListItemColors,
    highlight: Boolean,
) = ListItemDefaults.segmentedColors(
    containerColor = if (highlight) colors.selectedContainerColor else colors.containerColor,
    disabledContainerColor = colors.containerColor,
    selectedContainerColor = if (highlight) colors.selectedContainerColor else colors.containerColor,
    contentColor = if (highlight) colors.selectedContentColor else colors.contentColor,
    selectedContentColor = if (highlight) colors.selectedContentColor else colors.contentColor,
    leadingContentColor = if (highlight) colors.selectedLeadingContentColor else colors.leadingContentColor,
    selectedLeadingContentColor = if (highlight) colors.selectedLeadingContentColor else colors.leadingContentColor,
    trailingContentColor = if (highlight) colors.selectedTrailingContentColor else colors.trailingContentColor,
    selectedTrailingContentColor = if (highlight) colors.selectedTrailingContentColor else colors.trailingContentColor,
    supportingContentColor = if (highlight) colors.selectedSupportingContentColor else colors.supportingContentColor,
    selectedSupportingContentColor = if (highlight) colors.selectedSupportingContentColor else colors.supportingContentColor,
)

@Composable
internal fun SettingsDropdownRow(
    title: String,
    subtitle: String?,
    value: String,
    enabled: Boolean,
    leading: (@Composable () -> Unit)?,
    valueIcon: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = SettingsTypography.labelSmall
    val measurer = rememberTextMeasurer()
    val valueWidth = with(LocalDensity.current) { measurer.measure(value, style, softWrap = false).size.width.toDp() }
    val titleWidth = with(LocalDensity.current) {
        measurer.measure(title, SettingsTypography.bodyLarge, softWrap = false).size.width.toDp()
    }
    val color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val iconWidth = if (valueIcon == null) 0.dp else ValueIconSlotWidth
        val startWidth = if (leading == null) 0.dp else LeadingSlotWidth
        val availableRowWidth = (maxWidth - SettingsRowHorizontalPadding - startWidth - TitleValueMinGap).coerceAtLeast(0.dp)
        val maxValueFraction = if (subtitle == null) ValueWidthFractionNoSubtitle else ValueWidthFractionWithSubtitle
        val valueBudget = (maxWidth * maxValueFraction).coerceAtMost(availableRowWidth)
        val totalValueWidth = valueWidth + iconWidth + ValueMeasureBuffer
        val stacked = totalValueWidth > valueBudget || titleWidth + totalValueWidth > availableRowWidth
        val valueSlot: @Composable () -> Unit = {
            Row(
                modifier = if (stacked) Modifier else Modifier.widthIn(max = valueBudget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (valueIcon != null) {
                    valueIcon()
                    Spacer(Modifier.width(ValueIconGap))
                }
                Text(
                    text = value,
                    style = style,
                    color = color,
                    maxLines = if (stacked) Int.MAX_VALUE else 1,
                    softWrap = stacked,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                )
            }
        }
        AperireListItem(
            enabled = enabled,
            onClick = onClick,
            leadingContent = leading,
            trailingContent = if (stacked) null else valueSlot,
            supportingContent = if (!stacked && subtitle == null) null else {
                {
                    Column {
                        if (subtitle != null) AperireListItemSubtitle(subtitle, enabled)
                        if (stacked) valueSlot()
                    }
                }
            },
        ) { AperireListItemTitle(title, enabled) }
    }
}
