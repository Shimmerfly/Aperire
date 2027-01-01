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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

internal val SettingsTypography = Typography()
internal val LocalSettingsStyle = staticCompositionLocalOf { false }
private const val ValueWidthFraction = 0.30f
private val LeadingGap = 12.dp
private val ValueIconGap = 6.dp

@Composable
fun AperireSettingsStyle(enabled: Boolean = true, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSettingsStyle provides enabled, content = content)
}

@Composable
internal fun MaterialSettingsItem(
    interaction: ListItemInteraction,
    shapes: AperireListItemShapes,
    colors: AperireListItemColors,
    enabled: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
    leadingContent: (@Composable (() -> Float) -> Unit)?,
    trailingContent: (@Composable (() -> Float) -> Unit)?,
    supportingContent: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    val itemShapes = ListItemDefaults.segmentedShapes(0, 1).copy(shape = shapes.shape, selectedShape = shapes.shape)
    val highlight = selected && interaction !is ListItemInteraction.Toggleable
    val background = if (highlight) colors.selectedContainerColor else colors.containerColor
    val foreground = if (highlight) colors.selectedContentColor else colors.contentColor
    val leading = if (highlight) colors.selectedLeadingContentColor else colors.leadingContentColor
    val trailing = if (highlight) colors.selectedTrailingContentColor else colors.trailingContentColor
    val supporting = if (highlight) colors.selectedSupportingContentColor else colors.supportingContentColor
    val itemColors = ListItemDefaults.segmentedColors(
        containerColor = background,
        disabledContainerColor = colors.containerColor,
        selectedContainerColor = background,
        contentColor = foreground,
        selectedContentColor = foreground,
        leadingContentColor = leading,
        selectedLeadingContentColor = leading,
        trailingContentColor = trailing,
        selectedTrailingContentColor = trailing,
        supportingContentColor = supporting,
        selectedSupportingContentColor = supporting,
    )
    val start: (@Composable () -> Unit)? = leadingContent?.let { slot -> { slot { 0f } } }
    val end: (@Composable () -> Unit)? = trailingContent?.let { slot -> { slot { 0f } } }
    val row = modifier.fadeDuringSliderPeek().fillMaxWidth().semantics {
        if (selected) this.selected = true
        when (interaction) {
            is ListItemInteraction.Toggleable -> role = interaction.role
            is ListItemInteraction.Selectable -> interaction.role?.let { role = it }
            is ListItemInteraction.Clickable -> interaction.role?.let { role = it }
            ListItemInteraction.Static -> Unit
        }
    }
    MaterialTheme(typography = SettingsTypography) {
        when (interaction) {
            ListItemInteraction.Static -> SegmentedListItem(
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = start, trailingContent = end, supportingContent = supportingContent, content = content,
            )
            is ListItemInteraction.Clickable -> SegmentedListItem(
                onClick = interaction.onClick, onLongClick = interaction.onLongClick, interactionSource = interactionSource,
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = start, trailingContent = end, supportingContent = supportingContent, content = content,
            )
            is ListItemInteraction.Selectable -> SegmentedListItem(
                selected = interaction.selected, onClick = interaction.onClick, interactionSource = interactionSource,
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = start, trailingContent = end, supportingContent = supportingContent, content = content,
            )
            is ListItemInteraction.Toggleable -> SegmentedListItem(
                checked = interaction.checked, onCheckedChange = interaction.onCheckedChange, interactionSource = interactionSource,
                shapes = itemShapes, colors = itemColors, modifier = row, enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                leadingContent = start, trailingContent = end, supportingContent = supportingContent, content = content,
            )
        }
    }
}

@Composable
internal fun SettingsDropdownRow(
    title: String,
    subtitle: String?,
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)?,
    valueIcon: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) {
    val style = SettingsTypography.labelSmall
    val measurer = rememberTextMeasurer()
    val valueWidth = with(LocalDensity.current) { measurer.measure(value, style, softWrap = false).size.width.toDp() }
    val titleWidth = with(LocalDensity.current) {
        measurer.measure(title, SettingsTypography.bodyLarge, softWrap = false).size.width.toDp()
    }
    val color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val budget = maxWidth * ValueWidthFraction
        val iconWidth = if (valueIcon == null) 0.dp else 24.dp + ValueIconGap
        val startWidth = if (leading == null) 0.dp else 24.dp + LeadingGap
        val stacked = valueWidth + iconWidth > budget || titleWidth + startWidth + budget + 48.dp > maxWidth
        val valueSlot: @Composable () -> Unit = {
            Row(
                modifier = if (stacked) Modifier else Modifier.widthIn(max = budget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (valueIcon != null) {
                    valueIcon()
                    Spacer(Modifier.width(ValueIconGap))
                }
                Text(value, style = style, color = color, textAlign = if (stacked) TextAlign.Start else TextAlign.End)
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
