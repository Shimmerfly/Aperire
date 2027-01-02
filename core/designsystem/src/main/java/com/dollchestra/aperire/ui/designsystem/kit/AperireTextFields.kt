package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import kotlinx.coroutines.flow.distinctUntilChanged

object AperireTextFieldDefaults {
    val Shape: RoundedCornerShape = RoundedCornerShape(12.dp)
    val SingleLineHeight: Dp = 42.dp
    val MultiLineMinHeight: Dp = 44.dp
    val LabelGap: Dp = 6.dp
    val SupportingTopPadding: Dp = 4.dp
    val SupportingStartPadding: Dp = 4.dp
    val StartPadding: Dp = 14.dp
    val StartPaddingWithLeading: Dp = 10.dp
    val EndPadding: Dp = 14.dp
    val EndPaddingWithTrailing: Dp = 6.dp
    val MultiLineVerticalPadding: Dp = 10.dp
    val ContentSpacing: Dp = 8.dp
    val AffixSpacing: Dp = 4.dp
    val ClearButtonSize: Dp = 30.dp
    val ClearIconSize: Dp = 16.dp
    val ErrorBorderWidth: Dp = 1.25.dp
    const val DisabledAlpha: Float = 0.38f
    const val DisabledContainerAlpha: Float = 0.55f
    const val PlaceholderAlpha: Float = 0.72f
}

private val SearchFieldHeight = 44.dp
private val SearchFieldStartPadding = 14.dp
private val SearchFieldEndPadding = 6.dp
private val SearchFieldContentSpacing = 8.dp
private val SearchFieldLeadingIconSize = 20.dp
private val SearchFieldClearButtonSize = 32.dp
private val SearchFieldClearIconSize = 18.dp
private val SecureTrailingButtonSize = 30.dp
private val SecureVisibilityIconSize = 18.dp
private val SearchKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
private val SecureKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)

@Immutable
data class AperireTextFieldOptions(
    val showClearButton: Boolean = true,
    val clearContentDescription: String? = null,
    val onClear: (() -> Unit)? = null,
    val prefix: String? = null,
    val suffix: String? = null,
    val textStyle: TextStyle? = null,
    val shape: Shape = AperireTextFieldDefaults.Shape,
    val containerColor: Color = Color.Unspecified,
    val readOnly: Boolean = false,
    val inputTransformation: InputTransformation? = null,
    val fieldModifier: Modifier = Modifier,
    val resetKey: Any? = Unit,
) {
    companion object {
        val Default = AperireTextFieldOptions()
    }
}

/**
 * Keeps a [TextFieldState] synchronized with an external [String] state holder while filtering
 * asynchronous echoes of local edits so fast typing and IME composition are never overwritten.
 */
@Composable
fun rememberSyncedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
    resetKey: Any? = Unit,
): TextFieldState {
    val textFieldState = key(resetKey) {
        rememberTextFieldState(initialText = value)
    }
    val pendingLocalEdits = remember(textFieldState) { ArrayDeque<String>() }
    val latestExternalValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { currentText ->
                if (currentText == latestExternalValue && pendingLocalEdits.isEmpty()) return@collect
                pendingLocalEdits.addLast(currentText)
                latestOnValueChange(currentText)
            }
    }

    LaunchedEffect(textFieldState, value) {
        val echoedIndex = pendingLocalEdits.indexOf(value)
        if (echoedIndex >= 0) {
            repeat(echoedIndex + 1) { pendingLocalEdits.removeFirst() }
        } else {
            pendingLocalEdits.clear()
            if (textFieldState.text.toString() != value) {
                textFieldState.setTextAndPlaceCursorAtEnd(value)
            }
        }
    }

    return textFieldState
}

@Composable
fun AperireTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    options: AperireTextFieldOptions = AperireTextFieldOptions.Default,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val haptics = AperireHaptics.current
    val isSingleLine = lineLimits == TextFieldLineLimits.SingleLine
    val canShowClear = options.showClearButton && enabled && !options.readOnly && state.text.isNotEmpty()
    val hasTrailing = canShowClear || trailingContent != null
    val resolvedTextStyle = (options.textStyle ?: MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
        .copy(
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = AperireTextFieldDefaults.DisabledAlpha)
            },
        )
    val cursorColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    AperireTextFieldShell(
        label = label,
        supportingText = supportingText,
        enabled = enabled,
        isError = isError,
        isSingleLine = isSingleLine,
        hasLeading = leadingContent != null,
        hasTrailing = hasTrailing,
        shape = options.shape,
        containerColor = options.containerColor,
        leadingContent = leadingContent,
        trailingContent = if (hasTrailing) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (canShowClear) {
                        IconButton(
                            onClick = {
                                haptics.click()
                                state.clearText()
                                options.onClear?.invoke()
                            },
                            modifier = Modifier.size(AperireTextFieldDefaults.ClearButtonSize),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = options.clearContentDescription
                                    ?: stringResource(DesignSystemR.string.action_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(AperireTextFieldDefaults.ClearIconSize),
                            )
                        }
                    }
                    trailingContent?.invoke()
                }
            }
        } else {
            null
        },
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = if (isSingleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(AperireTextFieldDefaults.AffixSpacing),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (!options.prefix.isNullOrEmpty()) {
                Text(
                    text = options.prefix,
                    style = resolvedTextStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    maxLines = 1,
                )
            }
            BasicTextField(
                state = state,
                enabled = enabled,
                readOnly = options.readOnly,
                lineLimits = lineLimits,
                textStyle = resolvedTextStyle,
                cursorBrush = SolidColor(cursorColor),
                keyboardOptions = keyboardOptions,
                onKeyboardAction = onKeyboardAction,
                inputTransformation = options.inputTransformation,
                decorator = { innerTextField ->
                    Box(contentAlignment = if (isSingleLine) Alignment.CenterStart else Alignment.TopStart) {
                        if (state.text.isEmpty() && !placeholder.isNullOrEmpty()) {
                            Text(
                                text = placeholder,
                                style = resolvedTextStyle.copy(
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = AperireTextFieldDefaults.PlaceholderAlpha,
                                    ),
                                ),
                                maxLines = if (isSingleLine) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .then(options.fieldModifier),
            )
            if (!options.suffix.isNullOrEmpty()) {
                Text(
                    text = options.suffix,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun AperireTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    options: AperireTextFieldOptions = AperireTextFieldOptions.Default,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val state = rememberSyncedTextFieldState(
        value = value,
        onValueChange = onValueChange,
        resetKey = options.resetKey,
    )
    AperireTextField(
        state = state,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        supportingText = supportingText,
        enabled = enabled,
        isError = isError,
        lineLimits = lineLimits,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        options = options,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
    )
}

@Composable
fun AperireSearchField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    clearContentDescription: String = stringResource(DesignSystemR.string.action_clear),
    onSubmit: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
) {
    Surface(
        shape = AperireTextFieldDefaults.Shape,
        color = resolveDefaultTextFieldContainerColor(),
        modifier = modifier
            .fillMaxWidth()
            .height(SearchFieldHeight),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SearchFieldContentSpacing),
            modifier = Modifier
                .fillMaxSize()
                .padding(start = SearchFieldStartPadding, end = SearchFieldEndPadding),
        ) {
            Icon(
                imageVector = AperireIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SearchFieldLeadingIconSize),
            )
            BasicTextField(
                state = state,
                enabled = enabled,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = SearchKeyboardOptions,
                onKeyboardAction = onSubmit?.let { submit ->
                    KeyboardActionHandler { submit() }
                },
                decorator = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (state.text.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = AperireTextFieldDefaults.PlaceholderAlpha,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .let { base -> if (focusRequester != null) base.focusRequester(focusRequester) else base },
            )
            if (state.text.isNotEmpty()) {
                AperireIconButton(
                    onClick = {
                        state.clearText()
                        onClear?.invoke()
                    },
                    enabled = enabled,
                    modifier = Modifier.size(SearchFieldClearButtonSize),
                ) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = clearContentDescription,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SearchFieldClearIconSize),
                    )
                }
            }
        }
    }
}

@Composable
fun AperireSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    clearContentDescription: String = stringResource(DesignSystemR.string.action_clear),
    onSubmit: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null,
) {
    val state = rememberSyncedTextFieldState(value = query, onValueChange = onQueryChange)
    AperireSearchField(
        state = state,
        placeholder = placeholder,
        modifier = modifier,
        enabled = enabled,
        focusRequester = focusRequester,
        clearContentDescription = clearContentDescription,
        onSubmit = onSubmit,
        onClear = onClear,
    )
}

@Composable
fun AperireSecureTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    showClearButton: Boolean = false,
    shape: Shape = AperireTextFieldDefaults.Shape,
    keyboardOptions: KeyboardOptions = SecureKeyboardOptions,
    onKeyboardAction: KeyboardActionHandler? = null,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val haptics = AperireHaptics.current
    var revealed by remember(state) { mutableStateOf(false) }
    val toggleContentDescription = stringResource(
        if (revealed) DesignSystemR.string.text_field_hide_secret else DesignSystemR.string.text_field_show_secret,
    )
    val showTrailingActions = !showClearButton || state.text.isNotEmpty()
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        fontWeight = FontWeight.Medium,
        color = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = AperireTextFieldDefaults.DisabledAlpha)
        },
    )

    AperireTextFieldShell(
        label = label,
        supportingText = supportingText,
        enabled = enabled,
        isError = isError,
        isSingleLine = true,
        hasLeading = leadingContent != null,
        hasTrailing = showTrailingActions,
        shape = shape,
        containerColor = Color.Unspecified,
        leadingContent = leadingContent,
        trailingContent = if (showTrailingActions) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            haptics.click()
                            revealed = !revealed
                        },
                        enabled = enabled,
                        modifier = Modifier.size(SecureTrailingButtonSize),
                    ) {
                        Icon(
                            imageVector = if (revealed) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                            contentDescription = toggleContentDescription,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(SecureVisibilityIconSize),
                        )
                    }
                    if (showClearButton && state.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptics.click()
                                state.clearText()
                            },
                            enabled = enabled,
                            modifier = Modifier.size(SecureTrailingButtonSize),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(DesignSystemR.string.action_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(AperireTextFieldDefaults.ClearIconSize),
                            )
                        }
                    }
                }
            }
        } else {
            null
        },
        modifier = modifier,
    ) {
        BasicSecureTextField(
            state = state,
            enabled = enabled,
            textStyle = textStyle,
            cursorBrush = SolidColor(
                if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            ),
            textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            decorator = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty() && !placeholder.isNullOrEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = AperireTextFieldDefaults.PlaceholderAlpha,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun AperireSecureTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    resetKey: Any? = Unit,
    showClearButton: Boolean = false,
    shape: Shape = AperireTextFieldDefaults.Shape,
    keyboardOptions: KeyboardOptions = SecureKeyboardOptions,
    onKeyboardAction: KeyboardActionHandler? = null,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val state = rememberSyncedTextFieldState(
        value = value,
        onValueChange = onValueChange,
        resetKey = resetKey,
    )
    AperireSecureTextField(
        state = state,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        supportingText = supportingText,
        enabled = enabled,
        isError = isError,
        showClearButton = showClearButton,
        shape = shape,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        leadingContent = leadingContent,
    )
}

@Composable
private fun AperireTextFieldShell(
    label: String?,
    supportingText: String?,
    enabled: Boolean,
    isError: Boolean,
    isSingleLine: Boolean,
    hasLeading: Boolean,
    hasTrailing: Boolean,
    shape: Shape,
    containerColor: Color,
    leadingContent: (@Composable () -> Unit)?,
    trailingContent: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    fieldContent: @Composable () -> Unit,
) {
    val baseContainerColor = if (containerColor != Color.Unspecified) {
        containerColor
    } else {
        resolveDefaultTextFieldContainerColor()
    }
    val resolvedContainerColor = if (enabled) {
        baseContainerColor
    } else {
        baseContainerColor.copy(alpha = AperireTextFieldDefaults.DisabledContainerAlpha)
    }
    val labelColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = AperireTextFieldDefaults.DisabledAlpha)
        isError -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val supportingColor = if (isError) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (!label.isNullOrEmpty()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = AperireTextFieldDefaults.LabelGap),
            )
        }
        Surface(
            shape = shape,
            color = resolvedContainerColor,
            border = if (isError) {
                BorderStroke(AperireTextFieldDefaults.ErrorBorderWidth, MaterialTheme.colorScheme.error)
            } else {
                null
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(
                    min = if (isSingleLine) {
                        AperireTextFieldDefaults.SingleLineHeight
                    } else {
                        AperireTextFieldDefaults.MultiLineMinHeight
                    },
                ),
        ) {
            Row(
                verticalAlignment = if (isSingleLine) Alignment.CenterVertically else Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(AperireTextFieldDefaults.ContentSpacing),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (hasLeading) {
                            AperireTextFieldDefaults.StartPaddingWithLeading
                        } else {
                            AperireTextFieldDefaults.StartPadding
                        },
                        end = if (hasTrailing) {
                            AperireTextFieldDefaults.EndPaddingWithTrailing
                        } else {
                            AperireTextFieldDefaults.EndPadding
                        },
                        top = if (isSingleLine) 0.dp else AperireTextFieldDefaults.MultiLineVerticalPadding,
                        bottom = if (isSingleLine) 0.dp else AperireTextFieldDefaults.MultiLineVerticalPadding,
                    ),
            ) {
                if (leadingContent != null) {
                    CompositionLocalProvider(
                        LocalContentColor provides if (enabled) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = AperireTextFieldDefaults.DisabledAlpha,
                            )
                        },
                    ) {
                        leadingContent()
                    }
                }
                Box(
                    contentAlignment = if (isSingleLine) Alignment.CenterStart else Alignment.TopStart,
                    modifier = Modifier.weight(1f),
                ) {
                    fieldContent()
                }
                if (trailingContent != null) {
                    CompositionLocalProvider(
                        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        trailingContent()
                    }
                }
            }
        }
        if (!supportingText.isNullOrEmpty()) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = supportingColor,
                modifier = Modifier.padding(
                    start = AperireTextFieldDefaults.SupportingStartPadding,
                    top = AperireTextFieldDefaults.SupportingTopPadding,
                ),
            )
        }
    }
}

@Composable
private fun resolveDefaultTextFieldContainerColor(): Color {
    val colors = MaterialTheme.colorScheme
    // Avoid blending invisibly when hosted directly on a surfaceContainer modal sheet.
    return if (LocalSheetContainerColor.current == colors.surfaceContainer) {
        colors.surfaceContainerLow
    } else {
        colors.surfaceContainer
    }
}
