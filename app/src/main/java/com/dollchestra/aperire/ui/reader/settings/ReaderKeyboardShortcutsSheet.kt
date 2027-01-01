package com.dollchestra.aperire.ui.reader.settings

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.theme.RoundedUiFont
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.reader.KeyShortcutBinding
import com.dollchestra.aperire.domain.reader.ReaderKeyboardShortcuts
import com.dollchestra.aperire.domain.reader.ReaderShortcutAction
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.LocalReaderKeyDispatcher
import java.util.Locale

private val NavigationShortcutActions = listOf(
    ReaderShortcutAction.NextPage,
    ReaderShortcutAction.PrevPage,
    ReaderShortcutAction.NextChapter,
    ReaderShortcutAction.PrevChapter,
)

private val ToolShortcutActions = listOf(
    ReaderShortcutAction.ToggleControls,
    ReaderShortcutAction.ToggleBookmark,
    ReaderShortcutAction.OpenSearch,
    ReaderShortcutAction.OpenToc,
    ReaderShortcutAction.OpenSettings,
    ReaderShortcutAction.ToggleTts,
    ReaderShortcutAction.ToggleAutoTurn,
)

private sealed interface ShortcutCaptureNotice {
    data class Reassigned(
        val fromAction: ReaderShortcutAction,
        val toAction: ReaderShortcutAction,
    ) : ShortcutCaptureNotice

    data object UnsupportedKey : ShortcutCaptureNotice
}

@Composable
internal fun ReaderKeyboardShortcutsSheet(
    overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
    isRtlProgression: Boolean,
    onOverridesChange: (Map<ReaderShortcutAction, List<KeyShortcutBinding>>) -> Unit,
    onDismiss: () -> Unit,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        ReaderKeyboardShortcutsContent(
            overrides = overrides,
            isRtlProgression = isRtlProgression,
            onOverridesChange = onOverridesChange,
        )
    }
}

@Composable
internal fun ReaderKeyboardShortcutsContent(
    overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
    isRtlProgression: Boolean,
    onOverridesChange: (Map<ReaderShortcutAction, List<KeyShortcutBinding>>) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) = AperireSettingsStyle {
    var recordingAction by remember { mutableStateOf<ReaderShortcutAction?>(null) }
    var lastCapturedKeyCode by remember { mutableStateOf<Int?>(null) }
    var captureNotice by remember { mutableStateOf<ShortcutCaptureNotice?>(null) }
    val captureFocusRequester = remember { FocusRequester() }
    val keyDispatcher = LocalReaderKeyDispatcher.current
    val haptics = AperireHaptics.current

    val currentOverrides by rememberUpdatedState(overrides)
    val currentOnOverridesChange by rememberUpdatedState(onOverridesChange)
    val currentIsRtl by rememberUpdatedState(isRtlProgression)
    val currentHaptics by rememberUpdatedState(haptics)

    fun handleCaptureKeyEvent(nativeEvent: KeyEvent): Boolean {
        if (nativeEvent.action == KeyEvent.ACTION_UP && lastCapturedKeyCode == nativeEvent.keyCode) {
            lastCapturedKeyCode = null
            return true
        }
        val targetAction = recordingAction ?: return false
        if (nativeEvent.action != KeyEvent.ACTION_DOWN) return true
        if (nativeEvent.repeatCount > 0) return true
        if (nativeEvent.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            lastCapturedKeyCode = nativeEvent.keyCode
            recordingAction = null
            captureNotice = null
            return true
        }
        val hasDisallowedModifier = nativeEvent.isAltPressed || nativeEvent.isMetaPressed
        if (hasDisallowedModifier || !ReaderKeyboardShortcuts.isCapturableKeyCode(nativeEvent.keyCode)) {
            captureNotice = ShortcutCaptureNotice.UnsupportedKey
            return true
        }
        val binding = KeyShortcutBinding(
            keyCode = nativeEvent.keyCode,
            shift = nativeEvent.isShiftPressed,
            ctrl = nativeEvent.isCtrlPressed,
        )
        val result = ReaderKeyboardShortcuts.bindShortcut(
            overrides = currentOverrides,
            targetAction = targetAction,
            binding = binding,
            isRtlProgression = currentIsRtl,
        )
        lastCapturedKeyCode = nativeEvent.keyCode
        currentOnOverridesChange(result.overrides)
        currentHaptics.click()
        recordingAction = null
        captureNotice = result.reassignedFrom?.let { previous ->
            ShortcutCaptureNotice.Reassigned(fromAction = previous, toAction = targetAction)
        }
        return true
    }

    LaunchedEffect(recordingAction) {
        if (recordingAction != null) {
            try {
                captureFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Focus node may detach while sheet animates out.
            }
        }
    }

    DisposableEffect(keyDispatcher, recordingAction) {
        val activeRecording = recordingAction
        if (activeRecording == null || keyDispatcher == null) {
            onDispose {}
        } else {
            val unregister = keyDispatcher.registerListener { event -> handleCaptureKeyEvent(event) }
            onDispose { unregister() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(captureFocusRequester)
            .focusable()
            .onPreviewKeyEvent { composeEvent ->
                handleCaptureKeyEvent(composeEvent.nativeKeyEvent)
            }
            .padding(horizontal = 16.dp),
    ) {
        ReaderKeyboardShortcutsHeader(
            canReset = overrides.isNotEmpty(),
            onBack = onBack,
            onReset = {
                recordingAction = null
                captureNotice = null
                onOverridesChange(emptyMap())
                haptics.click()
            },
        )

        AnimatedVisibility(visible = recordingAction != null) {
            val activeAction = recordingAction
            if (activeAction != null) {
                ShortcutRecordingBanner(
                    action = activeAction,
                    onCancel = {
                        recordingAction = null
                        captureNotice = null
                    },
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )
            }
        }

        AnimatedVisibility(visible = recordingAction == null && captureNotice != null) {
            val notice = captureNotice
            if (notice != null) {
                ShortcutNoticeBanner(
                    notice = notice,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                )
            }
        }

        val onToggleRecord: (ReaderShortcutAction) -> Unit = { action ->
            captureNotice = null
            recordingAction = if (recordingAction == action) null else action
        }
        val onRemoveBinding: (ReaderShortcutAction, KeyShortcutBinding) -> Unit = { action, binding ->
            captureNotice = null
            onOverridesChange(
                ReaderKeyboardShortcuts.removeShortcut(
                    overrides = overrides,
                    targetAction = action,
                    binding = binding,
                    isRtlProgression = isRtlProgression,
                )
            )
            haptics.click()
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AperireListSpacing.SettingsGroupGap),
        ) {
            ShortcutActionSection(
                title = stringResource(R.string.reader_settings_keyboard_section_navigation),
                actions = NavigationShortcutActions,
                overrides = overrides,
                isRtlProgression = isRtlProgression,
                recordingAction = recordingAction,
                onToggleRecord = onToggleRecord,
                onRemoveBinding = onRemoveBinding,
            )

            ShortcutActionSection(
                title = stringResource(R.string.reader_settings_keyboard_section_tools),
                actions = ToolShortcutActions,
                overrides = overrides,
                isRtlProgression = isRtlProgression,
                recordingAction = recordingAction,
                onToggleRecord = onToggleRecord,
                onRemoveBinding = onRemoveBinding,
            )

            Text(
                text = stringResource(R.string.reader_settings_keyboard_builtin_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ReaderKeyboardShortcutsHeader(
    canReset: Boolean,
    onBack: (() -> Unit)?,
    onReset: () -> Unit,
) {
    val haptics = AperireHaptics.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(
                onClick = {
                    haptics.click()
                    onBack()
                },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.ArrowBack,
                    contentDescription = stringResource(DesignSystemR.string.action_back),
                )
            }
        }
        Text(
            text = stringResource(R.string.reader_settings_keyboard_shortcuts),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            enabled = canReset,
            onClick = onReset,
        ) {
            Text(text = stringResource(R.string.reader_settings_keyboard_shortcuts_reset))
        }
    }
}

@Composable
private fun ShortcutActionSection(
    title: String,
    actions: List<ReaderShortcutAction>,
    overrides: Map<ReaderShortcutAction, List<KeyShortcutBinding>>,
    isRtlProgression: Boolean,
    recordingAction: ReaderShortcutAction?,
    onToggleRecord: (ReaderShortcutAction) -> Unit,
    onRemoveBinding: (ReaderShortcutAction, KeyShortcutBinding) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        AperireSectionHeader(title = title)
        AperireListGroup(modifier = Modifier.fillMaxWidth()) {
            items(
                items = actions,
                key = { it.name },
            ) { action ->
                val bindings = ReaderKeyboardShortcuts.effectiveBindings(
                    action = action,
                    overrides = overrides,
                    isRtlProgression = isRtlProgression,
                )
                ShortcutActionRow(
                    action = action,
                    bindings = bindings,
                    isRecording = recordingAction == action,
                    onStartRecord = { onToggleRecord(action) },
                    onRemoveBinding = { binding -> onRemoveBinding(action, binding) },
                )
            }
        }
    }
}

@Composable
private fun ShortcutRecordingBanner(
    action: ReaderShortcutAction,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(
                    R.string.reader_settings_keyboard_recording_prompt,
                    stringResource(action.labelRes()),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onCancel,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Text(text = stringResource(R.string.reader_settings_keyboard_recording_cancel))
            }
        }
    }
}

@Composable
private fun ShortcutNoticeBanner(
    notice: ShortcutCaptureNotice,
    modifier: Modifier = Modifier,
) {
    val text = when (notice) {
        is ShortcutCaptureNotice.Reassigned -> stringResource(
            R.string.reader_settings_keyboard_reassigned_notice,
            stringResource(notice.fromAction.labelRes()),
            stringResource(notice.toAction.labelRes()),
        )
        ShortcutCaptureNotice.UnsupportedKey -> stringResource(
            R.string.reader_settings_keyboard_unsupported_notice,
        )
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShortcutActionRow(
    action: ReaderShortcutAction,
    bindings: List<KeyShortcutBinding>,
    isRecording: Boolean,
    onStartRecord: () -> Unit,
    onRemoveBinding: (KeyShortcutBinding) -> Unit,
    modifier: Modifier = Modifier,
) {
    AperireListItem(
        selected = isRecording,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(action.labelRes()),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isRecording) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f),
                )
                val addBg = if (isRecording) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                }
                val addFg = if (isRecording) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
                Surface(
                    shape = PillShape,
                    color = addBg,
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable(role = Role.Button, onClick = onStartRecord),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!isRecording) {
                            Icon(
                                imageVector = AperireIcons.Add,
                                contentDescription = null,
                                tint = addFg,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isRecording) {
                                    R.string.reader_settings_keyboard_recording_badge
                                } else {
                                    R.string.reader_settings_keyboard_add_key
                                }
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = addFg,
                        )
                    }
                }
            }

            if (bindings.isEmpty()) {
                Text(
                    text = stringResource(R.string.reader_settings_keyboard_unbound),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isRecording) {
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    bindings.forEach { binding ->
                        KeycapChip(
                            binding = binding,
                            elevatedOnSelected = isRecording,
                            onRemove = { onRemoveBinding(binding) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeycapChip(
    binding: KeyShortcutBinding,
    elevatedOnSelected: Boolean,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = formatKeyShortcutLabel(binding)
    val removeDesc = stringResource(R.string.reader_settings_keyboard_remove_key_cd, label)
    val chipShape = RoundedCornerShape(8.dp)
    val chipColor = if (elevatedOnSelected) {
        MaterialTheme.colorScheme.surfaceBright
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(
        shape = chipShape,
        color = chipColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .clip(chipShape)
            .semantics {
                role = Role.Button
                contentDescription = removeDesc
            }
            .clickable(onClick = onRemove),
    ) {
        Row(
            modifier = Modifier.padding(start = 9.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = RoundedUiFont,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                imageVector = AperireIcons.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

@StringRes
internal fun ReaderShortcutAction.labelRes(): Int = when (this) {
    ReaderShortcutAction.NextPage -> R.string.reader_settings_keyboard_action_next_page
    ReaderShortcutAction.PrevPage -> R.string.reader_settings_keyboard_action_prev_page
    ReaderShortcutAction.NextChapter -> R.string.reader_settings_keyboard_action_next_chapter
    ReaderShortcutAction.PrevChapter -> R.string.reader_settings_keyboard_action_prev_chapter
    ReaderShortcutAction.ToggleControls -> R.string.reader_settings_keyboard_action_toggle_controls
    ReaderShortcutAction.ToggleBookmark -> R.string.reader_settings_keyboard_action_toggle_bookmark
    ReaderShortcutAction.OpenSearch -> R.string.reader_settings_keyboard_action_search
    ReaderShortcutAction.OpenToc -> R.string.reader_settings_keyboard_action_toc
    ReaderShortcutAction.OpenSettings -> R.string.reader_settings_keyboard_action_settings
    ReaderShortcutAction.ToggleTts -> R.string.reader_settings_keyboard_action_tts
    ReaderShortcutAction.ToggleAutoTurn -> R.string.reader_settings_keyboard_action_auto_turn
}

internal fun formatKeyShortcutLabel(binding: KeyShortcutBinding): String {
    val parts = ArrayList<String>(3)
    if (binding.ctrl) parts.add("Ctrl")
    if (binding.shift) parts.add("Shift")
    parts.add(formatKeyCodeName(binding.keyCode))
    return parts.joinToString(" + ")
}

private val SPECIAL_KEY_LABELS: Map<Int, String> = mapOf(
    KeyEvent.KEYCODE_DPAD_LEFT to "←",
    KeyEvent.KEYCODE_DPAD_RIGHT to "→",
    KeyEvent.KEYCODE_DPAD_UP to "↑",
    KeyEvent.KEYCODE_DPAD_DOWN to "↓",
    KeyEvent.KEYCODE_DPAD_CENTER to "Center",
    KeyEvent.KEYCODE_SPACE to "Space",
    KeyEvent.KEYCODE_ENTER to "Enter",
    KeyEvent.KEYCODE_NUMPAD_ENTER to "NumEnter",
    KeyEvent.KEYCODE_PAGE_UP to "PgUp",
    KeyEvent.KEYCODE_PAGE_DOWN to "PgDn",
    KeyEvent.KEYCODE_LEFT_BRACKET to "[",
    KeyEvent.KEYCODE_RIGHT_BRACKET to "]",
    KeyEvent.KEYCODE_SLASH to "/",
    KeyEvent.KEYCODE_BACKSLASH to "\\",
    KeyEvent.KEYCODE_COMMA to ",",
    KeyEvent.KEYCODE_PERIOD to ".",
    KeyEvent.KEYCODE_SEMICOLON to ";",
    KeyEvent.KEYCODE_MINUS to "-",
    KeyEvent.KEYCODE_EQUALS to "=",
    KeyEvent.KEYCODE_TAB to "Tab",
    KeyEvent.KEYCODE_DEL to "Backspace",
    KeyEvent.KEYCODE_FORWARD_DEL to "Del",
    KeyEvent.KEYCODE_MEDIA_NEXT to "Media Next",
    KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Media Prev",
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Play/Pause",
)

private fun formatKeyCodeName(keyCode: Int): String {
    SPECIAL_KEY_LABELS[keyCode]?.let { return it }
    if (keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) {
        return ('A' + (keyCode - KeyEvent.KEYCODE_A)).toString()
    }
    if (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
        return ('0' + (keyCode - KeyEvent.KEYCODE_0)).toString()
    }
    if (keyCode in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12) {
        return "F${keyCode - KeyEvent.KEYCODE_F1 + 1}"
    }
    return formatFallbackKeyCode(keyCode)
}

private fun formatFallbackKeyCode(keyCode: Int): String {
    val raw = KeyEvent.keyCodeToString(keyCode)
    val stripped = raw.removePrefix("KEYCODE_")
    if (stripped.length == 1) return stripped.uppercase(Locale.ROOT)
    return stripped
        .split('_')
        .filter { it.isNotEmpty() }
        .joinToString(" ") { token ->
            token.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) }
        }
        .ifEmpty { "#$keyCode" }
}
