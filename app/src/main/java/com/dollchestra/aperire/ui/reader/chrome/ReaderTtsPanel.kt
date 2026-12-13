package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsErrorReason
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireCompactFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

private val TTS_TIMER_PRESETS_MIN = listOf(0, 15, 30, 60)
private const val TTS_SPEED_STEP = 0.1f

private enum class TtsExpandedPicker {
    None,
    Engine,
    Voice
}

private data class TtsPickerOption(
    val id: String,
    val title: String,
    val subtitle: String?
)

// region 1. Dock 内联朗读控制面板

@Composable
fun ReaderTtsPanel(
    state: TtsPlaybackState,
    sleepTimerRemainingFlow: StateFlow<Int>,
    isCurrentBookActive: Boolean,
    onEnsureCatalogLoaded: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onLocateCurrentSentence: () -> Unit,
    onCommitSpeechRate: (Float) -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onSelectEngine: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        onEnsureCatalogLoaded()
    }

    val haptics = AperireHaptics.current
    val sleepTimerRemainingSec by sleepTimerRemainingFlow.collectAsState()
    val clampedRate = state.speechRate.coerceIn(
        ReadingSettings.MIN_TTS_SPEECH_RATE,
        ReadingSettings.MAX_TTS_SPEECH_RATE
    )
    var previewRate by remember(clampedRate) { mutableFloatStateOf(clampedRate) }
    var expandedPicker by remember { mutableStateOf(TtsExpandedPicker.None) }
    // 保留收起前最后展开的选项卡类型，防止 AnimatedVisibility 退出动画帧内内容瞬间清空。
    var renderedPicker by remember { mutableStateOf(TtsExpandedPicker.Engine) }

    val togglePicker: (TtsExpandedPicker) -> Unit = { target ->
        if (expandedPicker == target) {
            expandedPicker = TtsExpandedPicker.None
        } else {
            renderedPicker = target
            expandedPicker = target
        }
    }

    val commitRate: (Float) -> Unit = { raw ->
        val snapped = snapSpeechRate(raw)
        if (snapped != previewRate || snapped != clampedRate) {
            haptics.tick()
            previewRate = snapped
            onCommitSpeechRate(snapped)
        }
    }

    val isPlayingThisBook = isCurrentBookActive && state.isPlaying
    val isPreparingThisBook = isCurrentBookActive && state.status == TtsPlaybackStatus.Preparing

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChromePanelHeader(
            title = stringResource(R.string.reader_action_read_aloud),
            badges = {
                ChromePanelBadge(
                    text = stringResource(R.string.reader_tts_speed_val, formatSpeechRate(previewRate)),
                    numericAnchor = previewRate.toDouble(),
                )
                if (sleepTimerRemainingSec > 0) {
                    ChromePanelBadge(
                        text = formatTimerRemaining(sleepTimerRemainingSec),
                        numericAnchor = sleepTimerRemainingSec.toDouble(),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            },
            trailing = if (state.isActive) {
                {
                    IconButton(
                        onClick = {
                            haptics.click()
                            onStop()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Stop,
                            contentDescription = stringResource(R.string.reader_tts_stop),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                null
            }
        )

        val currentSegmentText = if (isCurrentBookActive) state.currentSegment?.text.orEmpty() else ""
        val errorReason = state.errorReason
        when {
            state.status == TtsPlaybackStatus.Error && errorReason != null -> {
                Text(
                    text = stringResource(errorMessageRes(errorReason)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            isPreparingThisBook -> {
                Text(
                    text = stringResource(R.string.reader_tts_status_preparing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            currentSegmentText.isNotBlank() -> {
                Surface(
                    onClick = {
                        haptics.click()
                        onLocateCurrentSentence()
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.MyLocation,
                            contentDescription = stringResource(R.string.reader_tts_auto_follow),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = currentSegmentText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        ChromeStepperSliderRow(
            value = previewRate,
            valueRange = ReadingSettings.MIN_TTS_SPEECH_RATE..ReadingSettings.MAX_TTS_SPEECH_RATE,
            valueMapper = ::snapSpeechRate,
            onValueChange = { snapped ->
                if (snapped != previewRate) {
                    haptics.tick()
                    previewRate = snapped
                }
            },
            onValueChangeFinished = { onCommitSpeechRate(previewRate) },
            onDecrease = { commitRate(previewRate - TTS_SPEED_STEP) },
            onIncrease = { commitRate(previewRate + TTS_SPEED_STEP) },
            canDecrease = previewRate > ReadingSettings.MIN_TTS_SPEECH_RATE,
            canIncrease = previewRate < ReadingSettings.MAX_TTS_SPEECH_RATE,
            decreaseContentDescription = stringResource(R.string.reader_tts_decrease_speed),
            increaseContentDescription = stringResource(R.string.reader_tts_increase_speed),
            buttonSize = 34.dp
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = AperireIcons.Timer,
                contentDescription = stringResource(R.string.reader_tts_sleep_timer),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            TTS_TIMER_PRESETS_MIN.forEach { minutes ->
                val selected = state.sleepTimerMinutes == minutes
                val label = if (minutes == 0) {
                    stringResource(R.string.reader_tts_timer_off)
                } else {
                    stringResource(R.string.reader_tts_timer_minutes, minutes)
                }
                AperireCompactFilterChip(
                    label = label,
                    selected = selected,
                    onClick = { onSelectSleepTimer(minutes) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(
                onClick = {
                    haptics.click()
                    onPrevSentence()
                },
                enabled = isCurrentBookActive && state.isActive,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.reader_tts_prev_sentence),
                    modifier = Modifier.size(22.dp)
                )
            }

            ChromePrimaryToggleButton(
                active = isPlayingThisBook,
                activeIcon = AperireIcons.Pause,
                inactiveIcon = AperireIcons.PlayArrow,
                label = stringResource(if (isPlayingThisBook) R.string.reader_tts_pause else R.string.reader_tts_play),
                onClick = {
                    haptics.toggle(!isPlayingThisBook)
                    onTogglePlayPause()
                },
                height = 38.dp,
                horizontalPadding = 16.dp,
                iconSize = 18.dp,
                iconLabelGap = 6.dp,
                textStyle = MaterialTheme.typography.labelLarge,
                animateIconSwap = true,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = {
                    haptics.click()
                    onNextSentence()
                },
                enabled = isCurrentBookActive && state.isActive,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.SkipNext,
                    contentDescription = stringResource(R.string.reader_tts_next_sentence),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        val systemDefaultLabel = stringResource(R.string.reader_tts_system_default)
        val currentEngineLabel = remember(state.availableEngines, state.activeEngineId, systemDefaultLabel) {
            state.availableEngines
                .firstOrNull { it.id == state.activeEngineId }
                ?.label
                ?: systemDefaultLabel
        }
        val currentVoiceLabel = remember(state.availableVoices, state.activeVoiceId, systemDefaultLabel) {
            state.availableVoices
                .firstOrNull { it.id == state.activeVoiceId }
                ?.displayName
                ?: systemDefaultLabel
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TtsPickerTrigger(
                icon = AperireIcons.Tune,
                label = stringResource(R.string.reader_tts_engine),
                value = currentEngineLabel,
                expanded = expandedPicker == TtsExpandedPicker.Engine,
                onClick = { togglePicker(TtsExpandedPicker.Engine) },
                modifier = Modifier.weight(1f)
            )
            TtsPickerTrigger(
                icon = AperireIcons.RecordVoiceOver,
                label = stringResource(R.string.reader_tts_voice),
                value = currentVoiceLabel,
                expanded = expandedPicker == TtsExpandedPicker.Voice,
                onClick = { togglePicker(TtsExpandedPicker.Voice) },
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedVisibility(
            visible = expandedPicker != TtsExpandedPicker.None,
            enter = expandVertically(animationSpec = MotionTokens.smoothPlacement()) +
                fadeIn(animationSpec = MotionTokens.smoothPlacement()),
            exit = shrinkVertically(animationSpec = MotionTokens.smoothPlacement()) +
                fadeOut(animationSpec = MotionTokens.smoothPlacement())
        ) {
            val isEnginePicker = renderedPicker == TtsExpandedPicker.Engine
            val onlineTag = stringResource(R.string.reader_tts_voice_online_tag)
            val pickerOptions = remember(
                isEnginePicker,
                state.availableEngines,
                state.availableVoices,
                onlineTag
            ) {
                if (isEnginePicker) {
                    state.availableEngines.map { TtsPickerOption(it.id, it.label, it.id) }
                } else {
                    state.availableVoices.map { voice ->
                        val subtitle = if (voice.isNetworkRequired) {
                            "${voice.localeTag} · $onlineTag"
                        } else {
                            voice.localeTag
                        }
                        TtsPickerOption(voice.id, voice.displayName, subtitle)
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                TtsPickerOptionList(
                    defaultItemKey = if (isEnginePicker) "engine_default" else "voice_default",
                    defaultLabel = systemDefaultLabel,
                    options = pickerOptions,
                    selectedId = if (isEnginePicker) state.activeEngineId else state.activeVoiceId,
                    maxHeight = if (isEnginePicker) 160.dp else 180.dp,
                    onSelect = { id ->
                        if (isEnginePicker) onSelectEngine(id) else onSelectVoice(id)
                        expandedPicker = TtsExpandedPicker.None
                    }
                )
            }
        }
    }
}

// endregion

// region 2. 沉浸式底部迷你朗读条

@Composable
fun ReaderTtsMiniBar(
    visible: Boolean,
    state: TtsPlaybackState,
    onOpenPanel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { it }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = DockMetrics.BottomMargin),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                onClick = onOpenPanel,
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Headphones,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )

                    val caption = when (state.status) {
                        TtsPlaybackStatus.Preparing -> stringResource(R.string.reader_tts_status_preparing)
                        TtsPlaybackStatus.Paused -> stringResource(R.string.reader_tts_status_paused)
                        else -> state.currentSegment?.text?.ifBlank { state.chapterTitle }
                            ?: state.chapterTitle
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = {
                            haptics.toggle(!state.isPlaying)
                            onTogglePlayPause()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) AperireIcons.Pause else AperireIcons.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isPlaying) R.string.reader_tts_pause else R.string.reader_tts_play
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics.click()
                            onStop()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.reader_tts_stop),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region 3. 子控件与格式化工具

@Composable
private fun TtsPickerOptionList(
    defaultItemKey: String,
    defaultLabel: String,
    options: List<TtsPickerOption>,
    selectedId: String,
    maxHeight: Dp,
    onSelect: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item(key = defaultItemKey) {
            TtsPickerOptionRow(
                title = defaultLabel,
                subtitle = null,
                selected = selectedId.isBlank(),
                onClick = { onSelect("") }
            )
        }
        items(
            items = options,
            key = { it.id }
        ) { option ->
            TtsPickerOptionRow(
                title = option.title,
                subtitle = option.subtitle,
                selected = selectedId == option.id,
                onClick = { onSelect(option.id) }
            )
        }
    }
}

@Composable
private fun TtsPickerTrigger(
    icon: ImageVector,
    label: String,
    value: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (expanded) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
        },
        animationSpec = MotionTokens.smoothPlacement(),
        label = "tts_picker_trigger_$label"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        modifier = modifier.height(40.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = if (expanded) AperireIcons.ExpandLess else AperireIcons.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun TtsPickerOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = AperireIcons.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private fun snapSpeechRate(raw: Float): Float {
    val clamped = raw.coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE)
    return (clamped * 20f).roundToInt() / 20f
}

private fun formatSpeechRate(rate: Float): String {
    val rounded = (rate * 100f).roundToInt()
    return if (rounded % 10 == 0) {
        String.format(Locale.US, "%.1f", rate)
    } else {
        String.format(Locale.US, "%.2f", rate)
    }
}

private fun formatTimerRemaining(totalSeconds: Int): String {
    val clamped = totalSeconds.coerceAtLeast(0)
    val minutes = clamped / 60
    val seconds = clamped % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

private fun errorMessageRes(reason: TtsErrorReason): Int = when (reason) {
    TtsErrorReason.EngineInitFailed -> R.string.reader_tts_error_engine_init
    TtsErrorReason.NoReadableContent -> R.string.reader_tts_error_no_content
    TtsErrorReason.SynthesisFailed -> R.string.reader_tts_error_synthesis
}

// endregion
