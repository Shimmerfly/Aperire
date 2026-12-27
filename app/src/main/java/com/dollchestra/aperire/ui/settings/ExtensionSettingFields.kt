package com.dollchestra.aperire.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.extension.FilterOption
import com.dollchestra.aperire.domain.extension.FormFieldSpec
import com.dollchestra.aperire.domain.extension.SemanticIcon
import com.dollchestra.aperire.domain.extension.SettingFieldSpec
import com.dollchestra.aperire.domain.extension.SettingSelectStyle
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitch
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireColorPickerDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedShape
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedGroupScope
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedRadioItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.StandaloneSegmentShape
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.discover.toImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

// region 1. Segmented Group Field Emission

internal fun AperireSegmentedGroupScope.extensionSettingItems(
    specs: List<SettingFieldSpec>,
    values: Map<String, String>,
    enabled: Boolean,
    onCommitValue: (spec: SettingFieldSpec, rawValue: String?) -> Unit,
    onOpenDialog: (ActiveSettingDialog) -> Unit,
    onCopyInfo: (String) -> Unit,
) {
    specs.forEach { spec ->
        when (spec) {
            is SettingFieldSpec.Toggle -> emitToggleSettingItem(spec, values, enabled, onCommitValue)
            is SettingFieldSpec.Select -> emitSelectSettingItems(spec, values, enabled, onCommitValue)
            is SettingFieldSpec.MultiSelect -> emitMultiSelectSettingItem(spec, values, enabled, onCommitValue)
            is SettingFieldSpec.Slider -> emitSliderSettingItem(spec, values, enabled, onCommitValue)
            is SettingFieldSpec.Text -> emitTextSettingItem(spec, values, enabled, onOpenDialog)
            is SettingFieldSpec.Secret -> emitSecretSettingItem(spec, values, enabled, onOpenDialog)
            is SettingFieldSpec.Number -> emitNumberSettingItem(spec, values, enabled, onOpenDialog)
            is SettingFieldSpec.Color -> emitColorSettingItem(spec, values, enabled, onOpenDialog)
            is SettingFieldSpec.Info -> item(key = spec.key) { InfoSettingSegment(spec, onCopyInfo) }
            is SettingFieldSpec.Form -> emitFormSettingItem(spec, values, enabled, onOpenDialog)
        }
    }
}

private fun AperireSegmentedGroupScope.emitToggleSettingItem(
    spec: SettingFieldSpec.Toggle,
    values: Map<String, String>,
    enabled: Boolean,
    onCommitValue: (spec: SettingFieldSpec, rawValue: String?) -> Unit,
) {
    item(key = spec.key) {
        val checked = values[spec.key]?.toBooleanStrictOrNull() ?: spec.defaultValue
        AperireSegmentedSwitchItem(
            title = spec.label,
            subtitle = spec.description,
            icon = spec.icon?.toImageVector(),
            checked = checked,
            enabled = enabled,
            onCheckedChange = { next -> onCommitValue(spec, next.toString()) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitMultiSelectSettingItem(
    spec: SettingFieldSpec.MultiSelect,
    values: Map<String, String>,
    enabled: Boolean,
    onCommitValue: (spec: SettingFieldSpec, rawValue: String?) -> Unit,
) {
    item(key = spec.key) {
        val selected = remember(values[spec.key], spec.defaultValues) {
            decodeMultiSelectSetting(values[spec.key], spec.defaultValues)
        }
        MultiSelectSettingSegment(
            spec = spec,
            selectedValues = selected,
            enabled = enabled,
            onToggle = { optionValue ->
                val next = if (optionValue in selected) selected - optionValue else selected + optionValue
                onCommitValue(spec, encodeMultiSelectSetting(next))
            },
        )
    }
}

private fun AperireSegmentedGroupScope.emitSliderSettingItem(
    spec: SettingFieldSpec.Slider,
    values: Map<String, String>,
    enabled: Boolean,
    onCommitValue: (spec: SettingFieldSpec, rawValue: String?) -> Unit,
) {
    item(key = spec.key) {
        SliderSettingSegment(
            spec = spec,
            storedRaw = values[spec.key],
            enabled = enabled,
            onCommit = { committed -> onCommitValue(spec, committed) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitTextSettingItem(
    spec: SettingFieldSpec.Text,
    values: Map<String, String>,
    enabled: Boolean,
    onOpenDialog: (ActiveSettingDialog) -> Unit,
) {
    item(key = spec.key) {
        val current = values[spec.key] ?: spec.defaultValue.orEmpty()
        val subtitle = current.ifBlank {
            spec.description ?: stringResource(R.string.extensions_detail_not_set)
        }
        AperireSegmentedNavigationItem(
            title = spec.label,
            subtitle = subtitle,
            icon = spec.icon?.toImageVector(),
            enabled = enabled,
            onClick = { onOpenDialog(ActiveSettingDialog.TextEdit(spec, current)) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitSecretSettingItem(
    spec: SettingFieldSpec.Secret,
    values: Map<String, String>,
    enabled: Boolean,
    onOpenDialog: (ActiveSettingDialog) -> Unit,
) {
    item(key = spec.key) {
        val current = values[spec.key].orEmpty()
        val subtitle = if (current.isNotEmpty()) {
            stringResource(R.string.extensions_detail_secret_configured)
        } else {
            spec.description ?: stringResource(R.string.extensions_detail_not_set)
        }
        AperireSegmentedNavigationItem(
            title = spec.label,
            subtitle = subtitle,
            icon = spec.icon?.toImageVector() ?: AperireIcons.Lock,
            enabled = enabled,
            onClick = { onOpenDialog(ActiveSettingDialog.SecretEdit(spec, current)) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitNumberSettingItem(
    spec: SettingFieldSpec.Number,
    values: Map<String, String>,
    enabled: Boolean,
    onOpenDialog: (ActiveSettingDialog) -> Unit,
) {
    item(key = spec.key) {
        val current = values[spec.key] ?: spec.defaultValue?.let(::formatSettingNumber).orEmpty()
        val formatted = if (current.isNotBlank()) {
            formatNumberWithUnit(current, spec.unit)
        } else {
            spec.description ?: stringResource(R.string.extensions_detail_not_set)
        }
        AperireSegmentedNavigationItem(
            title = spec.label,
            subtitle = formatted,
            icon = spec.icon?.toImageVector(),
            enabled = enabled,
            onClick = { onOpenDialog(ActiveSettingDialog.NumberEdit(spec, current)) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitColorSettingItem(
    spec: SettingFieldSpec.Color,
    values: Map<String, String>,
    enabled: Boolean,
    onOpenDialog: (ActiveSettingDialog) -> Unit,
) {
    item(key = spec.key) {
        ColorSettingSegment(
            spec = spec,
            storedRaw = values[spec.key],
            enabled = enabled,
            onClick = { hex -> onOpenDialog(ActiveSettingDialog.ColorEdit(spec, hex)) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitFormSettingItem(
    spec: SettingFieldSpec.Form,
    values: Map<String, String>,
    enabled: Boolean,
    onOpenDialog: (ActiveSettingDialog) -> Unit,
) {
    item(key = spec.key) {
        val formValues = remember(spec.fields, values) {
            buildFormInitialDraft(spec, values)
        }
        val subtitle = summarizeFormSetting(spec, values)
            ?: spec.description
            ?: stringResource(R.string.extensions_detail_not_set)
        AperireSegmentedNavigationItem(
            title = spec.label,
            subtitle = subtitle,
            icon = spec.icon?.toImageVector() ?: AperireIcons.Tune,
            enabled = enabled,
            onClick = { onOpenDialog(ActiveSettingDialog.FormEdit(spec, formValues)) },
        )
    }
}

private fun AperireSegmentedGroupScope.emitSelectSettingItems(
    spec: SettingFieldSpec.Select,
    values: Map<String, String>,
    enabled: Boolean,
    onCommitValue: (spec: SettingFieldSpec, rawValue: String?) -> Unit,
) {
    val selectedValue = values[spec.key] ?: spec.defaultValue
    when (spec.style) {
        SettingSelectStyle.Dropdown -> {
            item(key = spec.key) {
                val options = spec.options
                val selectedOption = options.firstOrNull { it.value == selectedValue }
                    ?: options.firstOrNull()
                if (selectedOption != null) {
                    AperireSegmentedDropdownItem(
                        title = spec.label,
                        subtitle = spec.description,
                        icon = spec.icon?.toImageVector(),
                        selectedValue = selectedOption,
                        options = options,
                        enabled = enabled,
                        labelProvider = { it.label },
                        onOptionSelected = { next -> onCommitValue(spec, next.value) },
                    )
                }
            }
        }

        SettingSelectStyle.Segmented -> {
            item(key = spec.key) {
                SegmentedSelectSegment(
                    spec = spec,
                    selectedValue = selectedValue,
                    enabled = enabled,
                    onSelect = { next -> onCommitValue(spec, next) },
                )
            }
        }

        SettingSelectStyle.Radio -> {
            spec.options.forEach { option ->
                item(key = "${spec.key}::${option.value}") {
                    AperireSegmentedRadioItem(
                        title = option.label,
                        subtitle = option.subtitle,
                        selected = option.value == selectedValue,
                        enabled = enabled,
                        onClick = { onCommitValue(spec, option.value) },
                    )
                }
            }
        }
    }
}

// endregion

// region 2. Inline Kit Segments

@Composable
private fun SegmentedSelectSegment(
    spec: SettingFieldSpec.Select,
    selectedValue: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()
    val selectedOption = spec.options.firstOrNull { it.value == selectedValue }
    val variant = if (spec.options.size <= 3) AperireButtonGroupVariant.Connected else AperireButtonGroupVariant.Scrollable

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            SegmentHeaderText(label = spec.label, description = spec.description)
            AperireButtonGroup(
                items = spec.options,
                selectedItem = selectedOption,
                onSelectItem = { onSelect(it.value) },
                variant = variant,
                enabled = enabled,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                itemLabel = { it.label },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiSelectSettingSegment(
    spec: SettingFieldSpec.MultiSelect,
    selectedValues: Set<String>,
    enabled: Boolean,
    onToggle: (String) -> Unit,
) {
    val shape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val containerColor = defaultSegmentedContainerColor()

    Surface(
        shape = shape,
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SegmentHeaderText(
                    label = spec.label,
                    description = spec.description,
                    modifier = Modifier.weight(1f),
                )
                if (selectedValues.isNotEmpty()) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.extensions_detail_multi_selected,
                            selectedValues.size,
                            selectedValues.size,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                spec.options.forEach { option ->
                    AperireFilterChip(
                        label = option.label,
                        selected = option.value in selectedValues,
                        enabled = enabled,
                        onClick = { onToggle(option.value) },
                        tone = AperireChipTone.Primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderSettingSegment(
    spec: SettingFieldSpec.Slider,
    storedRaw: String?,
    enabled: Boolean,
    onCommit: (String) -> Unit,
) {
    val minVal = spec.min.toFloat()
    val maxVal = spec.max.toFloat().coerceAtLeast(minVal + 0.01f)
    val defaultVal = spec.defaultValue.toFloat().coerceIn(minVal, maxVal)
    val externalVal = (storedRaw?.toDoubleOrNull()?.toFloat() ?: defaultVal).coerceIn(minVal, maxVal)
    var liveValue by remember(spec.key, externalVal) { mutableFloatStateOf(externalVal) }

    val badgeText = formatNumberWithUnit(formatSettingNumber(liveValue.toDouble()), spec.unit)
    val minLabel = spec.minLabel ?: formatNumberWithUnit(formatSettingNumber(minVal.toDouble()), spec.unit)
    val maxLabel = spec.maxLabel ?: formatNumberWithUnit(formatSettingNumber(maxVal.toDouble()), spec.unit)

    AperireSegmentedSliderItem(
        title = spec.label,
        subtitle = spec.description,
        valueBadgeText = badgeText,
        value = liveValue,
        onValueChange = { liveValue = it },
        valueRange = minVal..maxVal,
        defaultValue = defaultVal,
        step = spec.step?.toFloat()?.takeIf { it > 0f },
        minLabel = minLabel,
        maxLabel = maxLabel,
        enabled = enabled,
        onValueChangeFinished = {
            if (abs(liveValue - externalVal) > 0.0001f) {
                onCommit(formatSettingNumber(liveValue.toDouble()))
            }
        },
        onResetToDefault = {
            liveValue = defaultVal
            onCommit(formatSettingNumber(defaultVal.toDouble()))
        },
    )
}

@Composable
private fun ColorSettingSegment(
    spec: SettingFieldSpec.Color,
    storedRaw: String?,
    enabled: Boolean,
    onClick: (currentHex: String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val effectiveHex = (storedRaw?.takeIf { it.isNotBlank() } ?: spec.defaultValue ?: "#6750A4").uppercase()
    val parsedColor = remember(effectiveHex) { parseOptionalHexColor(effectiveHex) }

    AperireSegmentedListItem(
        selected = false,
        enabled = enabled,
        onClick = { onClick(effectiveHex) },
        leadingContent = spec.icon?.let { semantic ->
            {
                ExtensionSettingLeadingIcon(
                    icon = semantic.toImageVector(),
                    enabled = enabled,
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                val description = spec.description
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = effectiveHex,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = colors.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(parsedColor ?: colors.primary)
                        .border(BorderStroke(1.dp, colors.outlineVariant), CircleShape),
                )
                Icon(
                    imageVector = AperireIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.outline,
                )
            }
        },
    )
}

@Composable
private fun InfoSettingSegment(
    spec: SettingFieldSpec.Info,
    onCopy: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val copyTarget = spec.value?.takeIf { it.isNotBlank() } ?: spec.description.orEmpty()
    val canCopy = spec.copyable && copyTarget.isNotBlank()

    AperireSegmentedListItem(
        selected = false,
        onClick = if (canCopy) ({ onCopy(copyTarget) }) else null,
        leadingContent = spec.icon?.let { semantic ->
            {
                ExtensionSettingLeadingIcon(
                    icon = semantic.toImageVector(),
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurfaceVariant,
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                )
                val description = spec.description
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val specValue = spec.value
                if (!specValue.isNullOrBlank()) {
                    Text(
                        text = specValue,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (canCopy) {
                    Icon(
                        imageVector = AperireIcons.ContentCopy,
                        contentDescription = null,
                        tint = colors.outline,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        },
    )
}

@Composable
internal fun ExtensionSettingLeadingIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    val resolvedContainer = if (enabled) containerColor else containerColor.copy(alpha = 0.38f)
    val resolvedContent = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(resolvedContainer),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = resolvedContent,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SegmentHeaderText(
    label: String,
    description: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// endregion

// region 3. Edit Dialogs

@Composable
internal fun ExtensionSettingEditDialog(
    dialog: ActiveSettingDialog,
    onDismiss: () -> Unit,
    onConfirm: (spec: SettingFieldSpec, value: String) -> Unit,
    onConfirmBatch: (Map<String, String?>) -> Unit = {},
) {
    when (dialog) {
        is ActiveSettingDialog.TextEdit -> TextSettingDialog(
            spec = dialog.spec,
            initialValue = dialog.current,
            onDismiss = onDismiss,
            onConfirm = { onConfirm(dialog.spec, it) },
        )
        is ActiveSettingDialog.SecretEdit -> SecretSettingDialog(
            spec = dialog.spec,
            initialValue = dialog.current,
            onDismiss = onDismiss,
            onConfirm = { onConfirm(dialog.spec, it) },
        )
        is ActiveSettingDialog.NumberEdit -> NumberSettingDialog(
            spec = dialog.spec,
            initialValue = dialog.current,
            onDismiss = onDismiss,
            onConfirm = { onConfirm(dialog.spec, it) },
        )
        is ActiveSettingDialog.ColorEdit -> AperireColorPickerDialog(
            title = dialog.spec.label,
            initialColorHex = dialog.currentHex,
            onConfirm = { hex -> onConfirm(dialog.spec, hex) },
            onDismiss = onDismiss,
        )
        is ActiveSettingDialog.FormEdit -> FormSettingDialog(
            spec = dialog.spec,
            initialValues = dialog.currentValues,
            onDismiss = onDismiss,
            onConfirm = { draft -> onConfirmBatch(buildFormFieldUpdates(dialog.spec, draft)) },
        )
    }
}

@Composable
private fun FormSettingDialog(
    spec: SettingFieldSpec.Form,
    initialValues: Map<String, String>,
    onDismiss: () -> Unit,
    onConfirm: (Map<String, String>) -> Unit,
) {
    var draft by remember(spec.key, initialValues) { mutableStateOf(initialValues) }
    val isValid = remember(spec.fields, draft) { isFormDraftValid(spec, draft) }

    AperireDialog(
        title = spec.label,
        icon = spec.icon?.toImageVector(),
        onDismissRequest = onDismiss,
        confirmButton = {
            AperireDialogConfirmButton(
                text = spec.confirmLabel?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.discover_extension_preferences_save),
                enabled = isValid,
                onClick = { onConfirm(draft) },
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = onDismiss,
            )
        },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            val description = spec.description
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            spec.fields.forEach { field ->
                FormFieldInputRow(
                    field = field,
                    value = draft[field.key].orEmpty(),
                    onValueChange = { next -> draft = draft + (field.key to next) },
                )
            }
        }
    }
}

@Composable
private fun FormFieldInputRow(
    field: FormFieldSpec,
    value: String,
    onValueChange: (String) -> Unit,
) {
    when (field) {
        is FormFieldSpec.Text -> FormTextInputField(field, value, onValueChange)
        is FormFieldSpec.Secret -> FormSecretInputField(field, value, onValueChange)
        is FormFieldSpec.Number -> FormNumberInputField(field, value, onValueChange)
        is FormFieldSpec.Toggle -> FormToggleInputField(field, value, onValueChange)
    }
}

@Composable
private fun FormTextInputField(
    field: FormFieldSpec.Text,
    value: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        shape = ExpressiveShapes.medium,
        label = { Text(field.label) },
        placeholder = field.placeholder?.let { hint ->
            { Text(text = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        trailingIcon = if (value.isNotEmpty()) {
            {
                IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = stringResource(R.string.discover_extension_preferences_clear),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FormSecretInputField(
    field: FormFieldSpec.Secret,
    value: String,
    onValueChange: (String) -> Unit,
) {
    var revealed by remember(field.key) { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        shape = ExpressiveShapes.medium,
        label = { Text(field.label) },
        visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
        placeholder = field.placeholder?.let { hint ->
            { Text(text = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        trailingIcon = if (value.isNotEmpty()) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    IconButton(onClick = { revealed = !revealed }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (revealed) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                            contentDescription = stringResource(
                                if (revealed) {
                                    R.string.discover_extension_preferences_hide_secret
                                } else {
                                    R.string.discover_extension_preferences_show_secret
                                }
                            ),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.discover_extension_preferences_clear),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FormNumberInputField(
    field: FormFieldSpec.Number,
    value: String,
    onValueChange: (String) -> Unit,
) {
    val numberValid = isValidFormNumberInput(field, value)
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filter { it.isDigit() || it == '.' || it == '-' }) },
        singleLine = true,
        isError = !numberValid,
        shape = ExpressiveShapes.medium,
        label = { Text(field.label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        placeholder = field.placeholder?.let { hint ->
            { Text(text = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        suffix = field.unit?.takeIf { it.isNotBlank() }?.let { unit -> { Text(unit) } },
        supportingText = if (field.min != null || field.max != null) {
            {
                Text(
                    text = stringResource(
                        R.string.discover_extension_preferences_range_hint,
                        field.min?.let(::formatSettingNumber) ?: "−∞",
                        field.max?.let(::formatSettingNumber) ?: "∞",
                    )
                )
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FormToggleInputField(
    field: FormFieldSpec.Toggle,
    value: String,
    onValueChange: (String) -> Unit,
) {
    val checked = value.toBooleanStrictOrNull() ?: field.defaultValue
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(
            text = field.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        AperireSwitch(
            checked = checked,
            onCheckedChange = { next -> onValueChange(next.toString()) },
        )
    }
}

@Composable
private fun TextSettingDialog(
    spec: SettingFieldSpec.Text,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(spec.key, initialValue) { mutableStateOf(initialValue) }
    AperireDialog(
        title = spec.label,
        onDismissRequest = onDismiss,
        confirmButton = {
            AperireDialogConfirmButton(
                text = stringResource(R.string.discover_extension_preferences_save),
                onClick = { onConfirm(input) },
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = onDismiss,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val description = spec.description
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                placeholder = spec.placeholder?.let { hint ->
                    { Text(text = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                },
                trailingIcon = if (input.isNotEmpty()) {
                    {
                        IconButton(onClick = { input = "" }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.discover_extension_preferences_clear),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SecretSettingDialog(
    spec: SettingFieldSpec.Secret,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(spec.key, initialValue) { mutableStateOf(initialValue) }
    var revealed by remember(spec.key) { mutableStateOf(false) }

    AperireDialog(
        title = spec.label,
        icon = AperireIcons.Lock,
        onDismissRequest = onDismiss,
        confirmButton = {
            AperireDialogConfirmButton(
                text = stringResource(R.string.discover_extension_preferences_save),
                onClick = { onConfirm(input) },
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = onDismiss,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val description = spec.description
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                shape = ExpressiveShapes.medium,
                visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                placeholder = {
                    Text(
                        text = spec.placeholder ?: stringResource(R.string.discover_extension_preferences_secret_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        if (input.isNotEmpty()) {
                            IconButton(onClick = { revealed = !revealed }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (revealed) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                                    contentDescription = stringResource(
                                        if (revealed) {
                                            R.string.discover_extension_preferences_hide_secret
                                        } else {
                                            R.string.discover_extension_preferences_show_secret
                                        }
                                    ),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(onClick = { input = "" }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = stringResource(R.string.discover_extension_preferences_clear),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NumberSettingDialog(
    spec: SettingFieldSpec.Number,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var input by remember(spec.key, initialValue) { mutableStateOf(initialValue) }
    val isValid = isValidNumberSettingInput(spec, input)

    AperireDialog(
        title = spec.label,
        onDismissRequest = onDismiss,
        confirmButton = {
            AperireDialogConfirmButton(
                text = stringResource(R.string.discover_extension_preferences_save),
                enabled = isValid,
                onClick = { onConfirm(input) },
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = onDismiss,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val description = spec.description
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { raw -> input = raw.filter { it.isDigit() || it == '.' || it == '-' } },
                singleLine = true,
                isError = !isValid,
                shape = ExpressiveShapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                placeholder = spec.placeholder?.let { hint ->
                    { Text(text = hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                },
                suffix = spec.unit?.takeIf { it.isNotBlank() }?.let { unit -> { Text(unit) } },
                supportingText = if (spec.min != null || spec.max != null) {
                    {
                        Text(
                            text = stringResource(
                                R.string.discover_extension_preferences_range_hint,
                                spec.min?.let(::formatSettingNumber) ?: "−∞",
                                spec.max?.let(::formatSettingNumber) ?: "∞",
                            )
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// endregion

// region 4. Value Normalization & Serialization Helpers

private val settingListJson = Json { ignoreUnknownKeys = true }

internal fun decodeMultiSelectSetting(raw: String?, defaults: List<String>): Set<String> {
    if (raw == null) return defaults.toSet()
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptySet()
    if (trimmed.startsWith("[")) {
        return runCatching { settingListJson.decodeFromString<List<String>>(trimmed).toSet() }
            .getOrElse { defaults.toSet() }
    }
    return trimmed.split(',').mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet()
}

internal fun encodeMultiSelectSetting(values: Set<String>): String =
    settingListJson.encodeToString(values.toList().sorted())

internal fun buildExtensionSettingsDefaults(specs: List<SettingFieldSpec>): Map<String, String> =
    buildMap(specs.size) {
        for (spec in specs) {
            val defaultStr = when (spec) {
                is SettingFieldSpec.Toggle -> spec.defaultValue.toString()
                is SettingFieldSpec.Select -> spec.defaultValue
                is SettingFieldSpec.MultiSelect -> encodeMultiSelectSetting(spec.defaultValues.toSet())
                is SettingFieldSpec.Slider -> formatSettingNumber(spec.defaultValue)
                is SettingFieldSpec.Text -> spec.defaultValue.orEmpty()
                is SettingFieldSpec.Secret -> ""
                is SettingFieldSpec.Number -> spec.defaultValue?.let(::formatSettingNumber).orEmpty()
                is SettingFieldSpec.Color -> spec.defaultValue.orEmpty().uppercase()
                is SettingFieldSpec.Info,
                is SettingFieldSpec.Form,
                -> ""
            }
            if (spec is SettingFieldSpec.Form) {
                spec.fields.forEach { field ->
                    put(field.key, formFieldDefaultValue(field))
                }
            } else {
                put(spec.key, defaultStr)
            }
        }
    }

internal fun collectPersistableSettingKeys(specs: List<SettingFieldSpec>): List<String> =
    buildList {
        specs.forEach { spec ->
            when (spec) {
                is SettingFieldSpec.Info -> Unit
                is SettingFieldSpec.Form -> spec.fields.forEach { add(it.key) }
                else -> add(spec.key)
            }
        }
    }

internal fun buildFormInitialDraft(
    spec: SettingFieldSpec.Form,
    storedValues: Map<String, String>,
): Map<String, String> = buildMap(spec.fields.size) {
    spec.fields.forEach { field ->
        put(field.key, storedValues[field.key] ?: formFieldDefaultValue(field))
    }
}

internal fun isFormDraftValid(
    spec: SettingFieldSpec.Form,
    draft: Map<String, String>,
): Boolean = spec.fields.all { field ->
    val raw = draft[field.key].orEmpty()
    when (field) {
        is FormFieldSpec.Text -> !field.required || raw.isNotBlank()
        is FormFieldSpec.Secret -> !field.required || raw.isNotBlank()
        is FormFieldSpec.Number -> isValidFormNumberInput(field, raw)
        is FormFieldSpec.Toggle -> true
    }
}

internal fun buildFormFieldUpdates(
    spec: SettingFieldSpec.Form,
    draft: Map<String, String>,
): Map<String, String?> = buildMap(spec.fields.size) {
    spec.fields.forEach { field ->
        val raw = draft[field.key].orEmpty()
        val defaultVal = formFieldDefaultValue(field)
        val normalized: String? = when (field) {
            is FormFieldSpec.Text -> raw.trim().let { if (it == defaultVal) null else it }
            is FormFieldSpec.Secret -> raw.trim().ifEmpty { null }
            is FormFieldSpec.Number -> {
                val parsed = raw.trim().toDoubleOrNull()
                val formatted = if (parsed != null && parsed.isFinite()) formatSettingNumber(parsed) else ""
                if (formatted.isEmpty() || formatted == defaultVal) null else formatted
            }
            is FormFieldSpec.Toggle -> {
                val boolStr = (raw.toBooleanStrictOrNull() ?: field.defaultValue).toString()
                if (boolStr == defaultVal) null else boolStr
            }
        }
        put(field.key, normalized)
    }
}

private fun formFieldDefaultValue(field: FormFieldSpec): String = when (field) {
    is FormFieldSpec.Text -> field.defaultValue.orEmpty()
    is FormFieldSpec.Secret -> ""
    is FormFieldSpec.Number -> field.defaultValue?.let(::formatSettingNumber).orEmpty()
    is FormFieldSpec.Toggle -> field.defaultValue.toString()
}

private fun isValidFormNumberInput(field: FormFieldSpec.Number, raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return !field.required
    val parsed = trimmed.toDoubleOrNull() ?: return false
    if (!parsed.isFinite()) return false
    val min = field.min
    val max = field.max
    if (min != null && parsed < min) return false
    if (max != null && parsed > max) return false
    return true
}

private fun summarizeFormSetting(
    spec: SettingFieldSpec.Form,
    storedValues: Map<String, String>,
): String? {
    val visibleParts = spec.fields.mapNotNull { field ->
        val raw = storedValues[field.key]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        when (field) {
            is FormFieldSpec.Text -> raw
            is FormFieldSpec.Number -> formatNumberWithUnit(raw, field.unit)
            is FormFieldSpec.Secret -> null
            is FormFieldSpec.Toggle -> null
        }
    }
    return visibleParts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

internal fun normalizeSettingUpdate(spec: SettingFieldSpec, rawValue: String?): String? {
    val raw = rawValue.orEmpty()
    val defaultStr = buildExtensionSettingsDefaults(listOf(spec))[spec.key].orEmpty()
    val normalized = normalizeRawSettingValue(spec, raw) ?: return null
    return if (normalized == defaultStr) null else normalized
}

private fun normalizeRawSettingValue(spec: SettingFieldSpec, raw: String): String? = when (spec) {
    is SettingFieldSpec.Info,
    is SettingFieldSpec.Form,
    -> null
    is SettingFieldSpec.Toggle -> (raw.toBooleanStrictOrNull() ?: spec.defaultValue).toString()
    is SettingFieldSpec.Select -> raw
    is SettingFieldSpec.MultiSelect -> encodeMultiSelectSetting(decodeMultiSelectSetting(raw, emptyList()))
    is SettingFieldSpec.Slider -> raw.trim().toDoubleOrNull()
        ?.coerceIn(spec.min, spec.max)
        ?.let(::formatSettingNumber)
    is SettingFieldSpec.Text -> raw.trim()
    is SettingFieldSpec.Secret -> raw.trim().ifEmpty { null }
    is SettingFieldSpec.Number -> raw.trim().toDoubleOrNull()
        ?.takeIf { it.isFinite() }
        ?.let(::formatSettingNumber)
    is SettingFieldSpec.Color -> raw.trim().uppercase().ifEmpty { null }
}

internal fun hasCustomExtensionSettings(
    specs: List<SettingFieldSpec>,
    storedValues: Map<String, String>,
): Boolean = collectPersistableSettingKeys(specs).any { key ->
    storedValues.containsKey(key)
}

internal fun isValidNumberSettingInput(
    spec: SettingFieldSpec.Number,
    raw: String,
): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return true
    val parsed = trimmed.toDoubleOrNull() ?: return false
    if (!parsed.isFinite()) return false
    val min = spec.min
    val max = spec.max
    if (min != null && parsed < min) return false
    if (max != null && parsed > max) return false
    return true
}

internal fun formatSettingNumber(value: Double): String {
    val asLong = value.toLong()
    return if (value == asLong.toDouble()) asLong.toString() else value.toString()
}

private fun formatNumberWithUnit(number: String, unit: String?): String =
    if (unit.isNullOrBlank()) number else "$number $unit"

// endregion

// region 5. Previews

@Preview(name = "Secret Form Dialog - Light", showBackground = true, widthDp = 411, heightDp = 440)
@Preview(
    name = "Secret Form Dialog - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 440,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SecretSettingDialogPreview() {
    AperireTheme {
        SecretSettingDialog(
            spec = SettingFieldSpec.Secret(
                key = "api_token",
                label = "API Token",
                description = "Encrypted with Android Keystore on this device",
                placeholder = "Enter personal access token",
            ),
            initialValue = "tok_live_9876543210",
            onDismiss = {},
            onConfirm = {},
        )
    }
}

@Preview(name = "Number Form Dialog - Light", showBackground = true, widthDp = 411, heightDp = 380)
@Preview(
    name = "Number Form Dialog - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 380,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun NumberSettingDialogPreview() {
    AperireTheme {
        NumberSettingDialog(
            spec = SettingFieldSpec.Number(
                key = "timeout",
                label = "Request timeout",
                description = "Maximum wait time before aborting slow mirrors",
                defaultValue = 15.0,
                min = 5.0,
                max = 120.0,
                unit = "s",
            ),
            initialValue = "30",
            onDismiss = {},
            onConfirm = {},
        )
    }
}

@Preview(name = "Text Form Dialog - Light", showBackground = true, widthDp = 411, heightDp = 360)
@Preview(
    name = "Text Form Dialog - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 360,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TextSettingDialogPreview() {
    AperireTheme {
        TextSettingDialog(
            spec = SettingFieldSpec.Text(
                key = "accept_lang",
                label = "Accept-Language",
                description = "Custom HTTP language preference header",
                placeholder = "ja,zh-CN;q=0.8",
                defaultValue = "ja",
            ),
            initialValue = "ja,zh-CN;q=0.8",
            onDismiss = {},
            onConfirm = {},
        )
    }
}

@Preview(name = "Multi-Field Form Dialog - Light", showBackground = true, widthDp = 411, heightDp = 620)
@Preview(
    name = "Multi-Field Form Dialog - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 620,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun FormSettingDialogPreview() {
    val spec = SettingFieldSpec.Form(
        key = "custom_proxy",
        label = "Proxy server",
        description = "Route requests for this source through a custom proxy",
        icon = SemanticIcon.Dns,
        fields = listOf(
            FormFieldSpec.Text(
                key = "proxy_host",
                label = "Host",
                placeholder = "127.0.0.1",
                required = true,
            ),
            FormFieldSpec.Number(
                key = "proxy_port",
                label = "Port",
                min = 1.0,
                max = 65535.0,
                placeholder = "7890",
                required = true,
            ),
            FormFieldSpec.Secret(
                key = "proxy_pass",
                label = "Password",
                placeholder = "Optional",
            ),
            FormFieldSpec.Toggle(
                key = "proxy_tls",
                label = "Verify TLS certificate",
                defaultValue = true,
            ),
        ),
    )
    AperireTheme {
        FormSettingDialog(
            spec = spec,
            initialValues = mapOf(
                "proxy_host" to "proxy.example.net",
                "proxy_port" to "7890",
                "proxy_pass" to "my_secret_pwd",
                "proxy_tls" to "true",
            ),
            onDismiss = {},
            onConfirm = {},
        )
    }
}

@Preview(name = "Radio Select Group - Light", showBackground = true, widthDp = 411, heightDp = 280)
@Preview(
    name = "Radio Select Group - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 280,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun RadioSelectSettingPreview() {
    val options = listOf(
        FilterOption("auto", "Automatic", "Follow source mirror availability"),
        FilterOption("jp", "Tokyo CDN", "Lowest latency in East Asia"),
        FilterOption("global", "Global Edge", "Fallback route outside Japan"),
    )
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            AperireSegmentedGroup(modifier = Modifier.padding(16.dp)) {
                options.forEach { opt ->
                    item(key = opt.value) {
                        AperireSegmentedRadioItem(
                            title = opt.label,
                            subtitle = opt.subtitle,
                            selected = opt.value == "jp",
                            onClick = {},
                        )
                    }
                }
            }
        }
    }
}

// endregion
