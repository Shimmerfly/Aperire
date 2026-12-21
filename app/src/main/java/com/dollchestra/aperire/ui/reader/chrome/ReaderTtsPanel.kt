package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsErrorReason
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

@Composable
fun ReaderTtsPanel(
    state: TtsPlaybackState,
    sleepTimerRemainingFlow: StateFlow<Int>,
    isCurrentBookActive: Boolean,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onPrevSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onLocateCurrentSentence: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val sleepTimerRemainingSec by sleepTimerRemainingFlow.collectAsState()
    val clampedRate = state.speechRate.coerceIn(
        ReadingSettings.MIN_TTS_SPEECH_RATE,
        ReadingSettings.MAX_TTS_SPEECH_RATE
    )
    val isPlayingThisBook = isCurrentBookActive && state.isPlaying
    val isPreparingThisBook = isCurrentBookActive && state.status == TtsPlaybackStatus.Preparing

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChromePanelHeader(
            title = stringResource(R.string.reader_action_read_aloud),
            icon = AperireIcons.Headphones,
            badges = {
                ChromePanelBadge(
                    text = stringResource(R.string.reader_tts_speed_val, formatTtsMultiplier(clampedRate)),
                    numericAnchor = clampedRate.toDouble(),
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable(role = Role.Button) {
                            haptics.click()
                            onOpenSettings()
                        }
                )
                if (sleepTimerRemainingSec > 0) {
                    ChromePanelBadge(
                        text = formatTtsTimerRemaining(sleepTimerRemainingSec),
                        numericAnchor = sleepTimerRemainingSec.toDouble(),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .clip(PillShape)
                            .clickable(role = Role.Button) {
                                haptics.click()
                                onOpenSettings()
                            }
                    )
                }
            },
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (state.isActive) {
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
                    IconButton(
                        onClick = {
                            haptics.click()
                            onOpenSettings()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Tune,
                            contentDescription = stringResource(R.string.reader_tts_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        )

        val currentSegmentText = if (isCurrentBookActive) state.currentSegment?.text.orEmpty() else ""
        val errorReason = state.errorReason
        when {
            state.status == TtsPlaybackStatus.Error && errorReason != null -> {
                Text(
                    text = stringResource(ttsErrorMessageRes(errorReason)),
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
                            .padding(horizontal = 10.dp, vertical = 7.dp)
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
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
    }
}

@Composable
fun ReaderTtsDockContent(
    state: TtsPlaybackState,
    onOpenPanel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    isPreparingOverride: Boolean = false,
) {
    val haptics = AperireHaptics.current
    val isPreparing = isPreparingOverride || state.status == TtsPlaybackStatus.Preparing
    val isActivePlayback = !isPreparingOverride && state.isPlaying
    val isLit = isActivePlayback || isPreparing

    val playBtnContainerColor by animateColorAsState(
        targetValue = if (isLit) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = MotionTokens.snappyToggle(),
        label = "tts_dock_play_bg"
    )
    val playBtnContentColor by animateColorAsState(
        targetValue = if (isLit) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = MotionTokens.snappyToggle(),
        label = "tts_dock_play_fg"
    )

    val caption = when {
        isPreparing -> stringResource(R.string.reader_tts_status_preparing)
        state.status == TtsPlaybackStatus.Paused -> stringResource(R.string.reader_tts_status_paused)
        else -> state.currentSegment?.text?.ifBlank { state.chapterTitle }
            ?: state.chapterTitle
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(start = 10.dp, end = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 7.dp)
                .clip(PillShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.reader_action_read_aloud)
                ) {
                    haptics.click()
                    onOpenPanel()
                }
                .padding(horizontal = 8.dp)
        ) {
            Icon(
                imageVector = AperireIcons.Headphones,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )

            Text(
                text = caption,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Surface(
            onClick = {
                haptics.toggle(!isLit)
                onTogglePlayPause()
            },
            shape = CircleShape,
            color = playBtnContainerColor,
            contentColor = playBtnContentColor,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = isLit,
                    transitionSpec = {
                        (fadeIn(MotionTokens.snappyToggle()) + scaleIn(MotionTokens.snappyToggle(), initialScale = 0.8f))
                            .togetherWith(
                                fadeOut(MotionTokens.snappyToggle()) + scaleOut(MotionTokens.snappyToggle(), targetScale = 0.8f)
                            )
                    },
                    label = "tts_dock_play_icon"
                ) { playing ->
                    Icon(
                        imageVector = if (playing) AperireIcons.Pause else AperireIcons.PlayArrow,
                        contentDescription = stringResource(
                            if (playing) R.string.reader_tts_pause else R.string.reader_tts_play
                        ),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        IconButton(
            onClick = {
                haptics.click()
                onStop()
            },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = AperireIcons.Stop,
                contentDescription = stringResource(R.string.reader_tts_stop),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ReaderTtsMiniBar(
    visible: Boolean,
    state: TtsPlaybackState,
    onOpenPanel: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    ReaderStandaloneDockContainer(
        visible = visible,
        modifier = modifier
    ) {
        ReaderTtsDockContent(
            state = state,
            onOpenPanel = onOpenPanel,
            onTogglePlayPause = onTogglePlayPause,
            onStop = onStop
        )
    }
}

internal fun snapTtsMultiplier(raw: Float, range: ClosedFloatingPointRange<Float>): Float {
    val clamped = raw.coerceIn(range.start, range.endInclusive)
    return (clamped * 20f).roundToInt() / 20f
}

internal fun formatTtsMultiplier(value: Float): String {
    val rounded = (value * 100f).roundToInt()
    return if (rounded % 10 == 0) {
        String.format(Locale.US, "%.1f", value)
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}

internal fun formatTtsTimerRemaining(totalSeconds: Int): String {
    val clamped = totalSeconds.coerceAtLeast(0)
    val minutes = clamped / 60
    val seconds = clamped % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

private fun ttsErrorMessageRes(reason: TtsErrorReason): Int = when (reason) {
    TtsErrorReason.EngineInitFailed -> R.string.reader_tts_error_engine_init
    TtsErrorReason.NoReadableContent -> R.string.reader_tts_error_no_content
    TtsErrorReason.SynthesisFailed -> R.string.reader_tts_error_synthesis
}
