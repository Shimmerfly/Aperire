package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireInWindowModalSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedRadioItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.rememberPredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.flow.StateFlow

private object TtsSheetDefaults {
    val SpeedRange = ReadingSettings.MIN_TTS_SPEECH_RATE..ReadingSettings.MAX_TTS_SPEECH_RATE
    val PitchRange = ReadingSettings.MIN_TTS_PITCH..ReadingSettings.MAX_TTS_PITCH
    const val SliderStep = 0.05f
    val TimerPresetsMin = listOf(0, 15, 30, 60)
}

internal enum class TtsSheetPage {
    Main,
    EnginePicker,
    VoicePicker
}

private data class TtsSheetPickerOption(
    val id: String,
    val title: String,
    val subtitle: String?
)

// region 1. 朗读配置抽屉入口

@Composable
fun ReaderTtsSheet(
    visible: Boolean,
    state: TtsPlaybackState,
    sleepTimerRemainingFlow: StateFlow<Int>,
    onLoadCatalog: () -> Unit,
    onCommitSpeechRate: (Float) -> Unit,
    onCommitPitch: (Float) -> Unit,
    onToggleAutoFollow: (Boolean) -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onSelectEngine: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activePage by remember { mutableStateOf(TtsSheetPage.Main) }
    val currentOnLoadCatalog by rememberUpdatedState(onLoadCatalog)

    LaunchedEffect(visible) {
        if (visible) {
            currentOnLoadCatalog()
        } else {
            activePage = TtsSheetPage.Main
        }
    }

    AperireInWindowModalSheet(
        visible = visible,
        heightFraction = 0.72f,
        sideSheetEdge = AdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.SideSheetWidth,
        onDismiss = onDismiss,
        modifier = modifier
    ) {
        val subPageBackProgress = rememberPredictiveBackProgressState()
        ScopedNavigationBackHandler(
            progressState = subPageBackProgress,
            isBackEnabled = visible && activePage != TtsSheetPage.Main,
            onBackComplete = { activePage = TtsSheetPage.Main }
        )

        ReaderTtsSheetContent(
            state = state,
            sleepTimerRemainingFlow = sleepTimerRemainingFlow,
            activePage = activePage,
            onNavigatePage = { activePage = it },
            onCommitSpeechRate = onCommitSpeechRate,
            onCommitPitch = onCommitPitch,
            onToggleAutoFollow = onToggleAutoFollow,
            onSelectSleepTimer = onSelectSleepTimer,
            onSelectEngine = onSelectEngine,
            onSelectVoice = onSelectVoice,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

// endregion

// region 2. 页面路由与主设置页

@Composable
internal fun ReaderTtsSheetContent(
    state: TtsPlaybackState,
    sleepTimerRemainingFlow: StateFlow<Int>,
    activePage: TtsSheetPage,
    onNavigatePage: (TtsSheetPage) -> Unit,
    onCommitSpeechRate: (Float) -> Unit,
    onCommitPitch: (Float) -> Unit,
    onToggleAutoFollow: (Boolean) -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onSelectEngine: (String) -> Unit,
    onSelectVoice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sleepTimerRemainingSec by sleepTimerRemainingFlow.collectAsState()
    val systemDefaultLabel = stringResource(R.string.reader_tts_system_default)
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listPadding = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 8.dp,
        bottom = navBarBottom + 16.dp
    )

    AnimatedContent(
        targetState = activePage,
        transitionSpec = {
            val forward = targetState != TtsSheetPage.Main && initialState == TtsSheetPage.Main
            val dir = if (forward) 1 else -1
            (slideInHorizontally(
                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                initialOffsetX = { (it * 0.22f * dir).toInt() }
            ) + fadeIn(MotionTokens.SmoothPlacementFloat)).togetherWith(
                slideOutHorizontally(
                    animationSpec = MotionTokens.SmoothPlacementIntOffset,
                    targetOffsetX = { (-it * 0.22f * dir).toInt() }
                ) + fadeOut(MotionTokens.SmoothPlacementFloat)
            )
        },
        label = "reader_tts_sheet_page",
        modifier = modifier.fillMaxSize()
    ) { page ->
        when (page) {
            TtsSheetPage.Main -> {
                TtsSheetMainPage(
                    state = state,
                    sleepTimerRemainingSec = sleepTimerRemainingSec,
                    systemDefaultLabel = systemDefaultLabel,
                    contentPadding = listPadding,
                    onCommitSpeechRate = onCommitSpeechRate,
                    onCommitPitch = onCommitPitch,
                    onToggleAutoFollow = onToggleAutoFollow,
                    onSelectSleepTimer = onSelectSleepTimer,
                    onOpenEnginePicker = { onNavigatePage(TtsSheetPage.EnginePicker) },
                    onOpenVoicePicker = { onNavigatePage(TtsSheetPage.VoicePicker) }
                )
            }
            TtsSheetPage.EnginePicker -> {
                val options = remember(state.availableEngines) {
                    state.availableEngines.map { TtsSheetPickerOption(it.id, it.label, it.id) }
                }
                TtsSheetPickerPage(
                    title = stringResource(R.string.reader_tts_engine),
                    defaultLabel = systemDefaultLabel,
                    options = options,
                    selectedId = state.activeEngineId,
                    contentPadding = listPadding,
                    onBack = { onNavigatePage(TtsSheetPage.Main) },
                    onSelect = { id ->
                        onSelectEngine(id)
                        onNavigatePage(TtsSheetPage.Main)
                    }
                )
            }
            TtsSheetPage.VoicePicker -> {
                val onlineTag = stringResource(R.string.reader_tts_voice_online_tag)
                val options = remember(state.availableVoices, onlineTag) {
                    state.availableVoices.map { voice ->
                        val subtitle = if (voice.isNetworkRequired) {
                            "${voice.localeTag} · $onlineTag"
                        } else {
                            voice.localeTag
                        }
                        TtsSheetPickerOption(voice.id, voice.displayName, subtitle)
                    }
                }
                TtsSheetPickerPage(
                    title = stringResource(R.string.reader_tts_voice),
                    defaultLabel = systemDefaultLabel,
                    options = options,
                    selectedId = state.activeVoiceId,
                    contentPadding = listPadding,
                    onBack = { onNavigatePage(TtsSheetPage.Main) },
                    onSelect = { id ->
                        onSelectVoice(id)
                        onNavigatePage(TtsSheetPage.Main)
                    }
                )
            }
        }
    }
}

@Composable
private fun TtsSheetMainPage(
    state: TtsPlaybackState,
    sleepTimerRemainingSec: Int,
    systemDefaultLabel: String,
    contentPadding: PaddingValues,
    onCommitSpeechRate: (Float) -> Unit,
    onCommitPitch: (Float) -> Unit,
    onToggleAutoFollow: (Boolean) -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onOpenEnginePicker: () -> Unit,
    onOpenVoicePicker: () -> Unit
) {
    val clampedRate = state.speechRate.coerceIn(TtsSheetDefaults.SpeedRange)
    var previewRate by remember(clampedRate) { mutableFloatStateOf(clampedRate) }
    val clampedPitch = state.pitch.coerceIn(TtsSheetDefaults.PitchRange)
    var previewPitch by remember(clampedPitch) { mutableFloatStateOf(clampedPitch) }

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

    Column(modifier = Modifier.fillMaxSize()) {
        TtsSheetHeader(
            title = stringResource(R.string.reader_action_read_aloud),
            sleepTimerRemainingSec = sleepTimerRemainingSec
        )

        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            settingsSections {
                section(
                    keyPrefix = "tts_playback",
                    titleRes = R.string.reader_tts_section_playback
                ) {
                    segmentedGroup(key = "controls") {
                        item(key = "speechRate") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_tts_speed),
                                valueBadgeText = stringResource(
                                    R.string.reader_tts_speed_val,
                                    formatTtsMultiplier(previewRate)
                                ),
                                value = previewRate,
                                onValueChange = { raw ->
                                    previewRate = snapTtsMultiplier(raw, TtsSheetDefaults.SpeedRange)
                                },
                                onValueChangeFinished = { onCommitSpeechRate(previewRate) },
                                onResetToDefault = {
                                    previewRate = ReadingSettings.DEFAULT_TTS_SPEECH_RATE
                                    onCommitSpeechRate(ReadingSettings.DEFAULT_TTS_SPEECH_RATE)
                                },
                                valueRange = TtsSheetDefaults.SpeedRange,
                                step = TtsSheetDefaults.SliderStep,
                                defaultValue = ReadingSettings.DEFAULT_TTS_SPEECH_RATE,
                                minLabel = stringResource(
                                    R.string.reader_tts_speed_val,
                                    formatTtsMultiplier(ReadingSettings.MIN_TTS_SPEECH_RATE)
                                ),
                                maxLabel = stringResource(
                                    R.string.reader_tts_speed_val,
                                    formatTtsMultiplier(ReadingSettings.MAX_TTS_SPEECH_RATE)
                                )
                            )
                        }
                        item(key = "pitch") {
                            SegmentedSliderItem(
                                title = stringResource(R.string.reader_tts_pitch),
                                valueBadgeText = stringResource(
                                    R.string.reader_tts_pitch_val,
                                    formatTtsMultiplier(previewPitch)
                                ),
                                value = previewPitch,
                                onValueChange = { raw ->
                                    previewPitch = snapTtsMultiplier(raw, TtsSheetDefaults.PitchRange)
                                },
                                onValueChangeFinished = { onCommitPitch(previewPitch) },
                                onResetToDefault = {
                                    previewPitch = ReadingSettings.DEFAULT_TTS_PITCH
                                    onCommitPitch(ReadingSettings.DEFAULT_TTS_PITCH)
                                },
                                valueRange = TtsSheetDefaults.PitchRange,
                                step = TtsSheetDefaults.SliderStep,
                                defaultValue = ReadingSettings.DEFAULT_TTS_PITCH,
                                minLabel = stringResource(
                                    R.string.reader_tts_pitch_val,
                                    formatTtsMultiplier(ReadingSettings.MIN_TTS_PITCH)
                                ),
                                maxLabel = stringResource(
                                    R.string.reader_tts_pitch_val,
                                    formatTtsMultiplier(ReadingSettings.MAX_TTS_PITCH)
                                )
                            )
                        }
                        item(key = "autoFollow") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_tts_auto_follow),
                                subtitle = stringResource(R.string.reader_tts_auto_follow_desc),
                                checked = state.autoFollow,
                                onCheckedChange = onToggleAutoFollow
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "tts_timer",
                    titleRes = R.string.reader_tts_sleep_timer
                ) {
                    block(key = "timer_presets", contentType = "tts_timer_group") {
                        ButtonGroup(
                            items = TtsSheetDefaults.TimerPresetsMin,
                            selectedItem = state.sleepTimerMinutes,
                            onItemSelected = onSelectSleepTimer,
                            itemLabel = { minutes ->
                                if (minutes == 0) {
                                    stringResource(R.string.reader_tts_timer_off)
                                } else {
                                    stringResource(R.string.reader_tts_timer_minutes, minutes)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                section(
                    keyPrefix = "tts_voice",
                    titleRes = R.string.reader_tts_section_voice
                ) {
                    segmentedGroup(key = "voice_selectors") {
                        item(key = "engine") {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.reader_tts_engine),
                                subtitle = currentEngineLabel,
                                icon = AperireIcons.Tune,
                                onClick = onOpenEnginePicker
                            )
                        }
                        item(key = "voice") {
                            SegmentedNavigationItem(
                                title = stringResource(R.string.reader_tts_voice),
                                subtitle = currentVoiceLabel,
                                icon = AperireIcons.RecordVoiceOver,
                                onClick = onOpenVoicePicker
                            )
                        }
                    }
                }
            }
        }
    }
}

// endregion

// region 3. 引擎与音色二级选择页

@Composable
private fun TtsSheetPickerPage(
    title: String,
    defaultLabel: String,
    options: List<TtsSheetPickerOption>,
    selectedId: String,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onSelect: (String) -> Unit
) {
    val haptics = AperireHaptics.current

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
        ) {
            IconButton(
                onClick = {
                    haptics.click()
                    onBack()
                },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.ArrowBack,
                    contentDescription = stringResource(R.string.reader_back)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (options.isNotEmpty()) {
                ChromePanelBadge(text = options.size.toString())
            }
        }

        LazyColumn(
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            settingsSections {
                section(keyPrefix = "tts_picker") {
                    segmentedGroup(key = "options") {
                        item(key = "system_default") {
                            SegmentedRadioItem(
                                title = defaultLabel,
                                selected = selectedId.isBlank(),
                                onClick = {
                                    haptics.click()
                                    onSelect("")
                                }
                            )
                        }
                        options.forEach { option ->
                            item(key = option.id) {
                                SegmentedRadioItem(
                                    title = option.title,
                                    subtitle = option.subtitle,
                                    selected = selectedId == option.id,
                                    onClick = {
                                        haptics.click()
                                        onSelect(option.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TtsSheetHeader(
    title: String,
    sleepTimerRemainingSec: Int,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = AperireIcons.Headphones,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (sleepTimerRemainingSec > 0) {
            ChromePanelBadge(
                text = formatTtsTimerRemaining(sleepTimerRemainingSec),
                numericAnchor = sleepTimerRemainingSec.toDouble(),
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

// endregion
