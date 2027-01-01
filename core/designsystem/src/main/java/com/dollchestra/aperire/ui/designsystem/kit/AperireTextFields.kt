package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.flow.distinctUntilChanged

private val SearchFieldHeight = 46.dp
private val SearchFieldBorderWidth = 0.5.dp
private const val SEARCH_FIELD_BORDER_ALPHA = 0.4f
private val SearchFieldStartPadding = 14.dp
private val SearchFieldEndPadding = 6.dp
private val SearchFieldContentSpacing = 8.dp
private val SearchFieldLeadingIconSize = 20.dp
private val SearchFieldClearButtonSize = 34.dp
private val SearchFieldClearIconSize = 18.dp
private val CompactTrailingButtonSize = 32.dp
private val CompactVisibilityIconSize = 18.dp
private val CompactClearIconSize = 16.dp
private val CompactTrailingEndPadding = 4.dp
private val SearchKeyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
private val SecureKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)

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
    val haptics = AperireHaptics.current

    Surface(
        shape = PillShape,
        color = defaultListContainerColor(),
        border = BorderStroke(
            SearchFieldBorderWidth,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = SEARCH_FIELD_BORDER_ALPHA),
        ),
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
                textStyle = MaterialTheme.typography.bodyMedium.copy(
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
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                IconButton(
                    onClick = {
                        haptics.click()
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
    enabled: Boolean = true,
    label: (@Composable TextFieldLabelScope.() -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    showClearButton: Boolean = false,
    keyboardOptions: KeyboardOptions = SecureKeyboardOptions,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    var revealed by remember(state) { mutableStateOf(false) }
    val toggleContentDescription = stringResource(
        if (revealed) DesignSystemR.string.text_field_hide_secret else DesignSystemR.string.text_field_show_secret,
    )
    val trailingIcon: (@Composable () -> Unit)? = if (showClearButton) {
        if (state.text.isNotEmpty()) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = CompactTrailingEndPadding),
                ) {
                    IconButton(
                        onClick = { revealed = !revealed },
                        enabled = enabled,
                        modifier = Modifier.size(CompactTrailingButtonSize),
                    ) {
                        Icon(
                            imageVector = if (revealed) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                            contentDescription = toggleContentDescription,
                            modifier = Modifier.size(CompactVisibilityIconSize),
                        )
                    }
                    IconButton(
                        onClick = { state.clearText() },
                        enabled = enabled,
                        modifier = Modifier.size(CompactTrailingButtonSize),
                    ) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(DesignSystemR.string.action_clear),
                            modifier = Modifier.size(CompactClearIconSize),
                        )
                    }
                }
            }
        } else {
            null
        }
    } else {
        {
            IconButton(
                onClick = { revealed = !revealed },
                enabled = enabled,
            ) {
                Icon(
                    imageVector = if (revealed) AperireIcons.VisibilityOff else AperireIcons.Visibility,
                    contentDescription = toggleContentDescription,
                )
            }
        }
    }

    OutlinedSecureTextField(
        state = state,
        enabled = enabled,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = shape,
        textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        modifier = modifier,
    )
}

@Composable
fun AperireSecureTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    resetKey: Any? = Unit,
    label: (@Composable TextFieldLabelScope.() -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    showClearButton: Boolean = false,
    keyboardOptions: KeyboardOptions = SecureKeyboardOptions,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    val state = rememberSyncedTextFieldState(
        value = value,
        onValueChange = onValueChange,
        resetKey = resetKey,
    )
    AperireSecureTextField(
        state = state,
        modifier = modifier,
        enabled = enabled,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        shape = shape,
        showClearButton = showClearButton,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
    )
}
