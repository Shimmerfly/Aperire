package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.AutoTurnSessionState
import com.dollchestra.aperire.ui.reader.rememberReaderChromePalette
import kotlinx.coroutines.flow.StateFlow

enum class ReaderPlaybackTab {
    ReadAloud,
    AutoTurn,
}

@Immutable
data class ReaderPlaybackPanelCallbacks(
    val onToggleTtsPlayPause: () -> Unit,
    val onStopTts: () -> Unit,
    val onPrevTtsSentence: () -> Unit,
    val onNextTtsSentence: () -> Unit,
    val onLocateTtsSentence: () -> Unit,
    val onOpenTtsSettings: () -> Unit,
    val onToggleAutoTurnRunning: () -> Unit,
    val onStopAutoTurn: () -> Unit,
    val onCommitAutoTurnInterval: (Int) -> Unit,
    val onCommitAutoScrollSpeed: (Float) -> Unit,
    val onOpenAutoTurnSettings: () -> Unit,
)

@Composable
fun ReaderPlaybackPanel(
    initialTab: ReaderPlaybackTab,
    settings: ReadingSettings,
    ttsState: TtsPlaybackState,
    ttsSleepTimerRemainingFlow: StateFlow<Int>,
    isCurrentBookTtsActive: Boolean,
    autoTurnState: AutoTurnSessionState,
    autoTurnTimerRemainingFlow: StateFlow<Int>,
    callbacks: ReaderPlaybackPanelCallbacks,
    modifier: Modifier = Modifier,
) {
    val chromePalette = rememberReaderChromePalette()
    val haptics = AperireHaptics.current
    var activeTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = PillShape,
                color = chromePalette.surfaceElevated,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(3.dp),
                ) {
                    PlaybackSegmentChip(
                        label = stringResource(R.string.reader_action_read_aloud),
                        icon = AperireIcons.Headphones,
                        selected = activeTab == ReaderPlaybackTab.ReadAloud,
                        mutedColor = chromePalette.muted,
                        onClick = {
                            haptics.click()
                            activeTab = ReaderPlaybackTab.ReadAloud
                        },
                    )
                    PlaybackSegmentChip(
                        label = stringResource(R.string.reader_action_auto_turn),
                        icon = if (autoTurnState.isRunning) AperireIcons.AutoplayFilled else AperireIcons.Autoplay,
                        selected = activeTab == ReaderPlaybackTab.AutoTurn,
                        mutedColor = chromePalette.muted,
                        onClick = {
                            haptics.click()
                            activeTab = ReaderPlaybackTab.AutoTurn
                        },
                    )
                }
            }
        }

        when (activeTab) {
            ReaderPlaybackTab.ReadAloud -> ReaderTtsPanel(
                state = ttsState,
                sleepTimerRemainingFlow = ttsSleepTimerRemainingFlow,
                isCurrentBookActive = isCurrentBookTtsActive,
                onTogglePlayPause = callbacks.onToggleTtsPlayPause,
                onStop = callbacks.onStopTts,
                onPrevSentence = callbacks.onPrevTtsSentence,
                onNextSentence = callbacks.onNextTtsSentence,
                onLocateCurrentSentence = callbacks.onLocateTtsSentence,
                onOpenSettings = callbacks.onOpenTtsSettings,
            )
            ReaderPlaybackTab.AutoTurn -> ReaderAutoTurnPanel(
                settings = settings,
                sessionState = autoTurnState,
                timerRemainingFlow = autoTurnTimerRemainingFlow,
                onToggleRunning = callbacks.onToggleAutoTurnRunning,
                onStop = callbacks.onStopAutoTurn,
                onCommitIntervalSeconds = callbacks.onCommitAutoTurnInterval,
                onCommitScrollSpeed = callbacks.onCommitAutoScrollSpeed,
                onOpenSettings = callbacks.onOpenAutoTurnSettings,
            )
        }
    }
}

@Composable
private fun PlaybackSegmentChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    mutedColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = PillShape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else mutedColor,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
