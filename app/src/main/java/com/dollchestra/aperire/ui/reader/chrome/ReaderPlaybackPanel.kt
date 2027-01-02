package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.HoverStateLayerShape
import com.dollchestra.aperire.ui.designsystem.theme.hapticClick
import com.dollchestra.aperire.ui.reader.AutoTurnSessionState
import kotlinx.coroutines.flow.StateFlow

private val PLAYBACK_CONTENT_MAX_WIDTH = 640.dp
private val PLAYBACK_CONTENT_HORIZONTAL_PADDING = 16.dp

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
    var activeTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        ReaderPanelTabs(
            tabs = ReaderPlaybackTab.entries,
            selected = activeTab,
            label = { tab ->
                stringResource(
                    when (tab) {
                        ReaderPlaybackTab.ReadAloud -> R.string.reader_action_read_aloud
                        ReaderPlaybackTab.AutoTurn -> R.string.reader_action_auto_turn
                    }
                )
            },
            icon = { tab ->
                when (tab) {
                    ReaderPlaybackTab.ReadAloud -> AperireIcons.Headphones
                    ReaderPlaybackTab.AutoTurn -> if (autoTurnState.isRunning) AperireIcons.AutoplayFilled else AperireIcons.Autoplay
                }
            },
            onSelect = { activeTab = it },
        )

        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = PLAYBACK_CONTENT_MAX_WIDTH)
                    .fillMaxWidth()
                    .padding(horizontal = PLAYBACK_CONTENT_HORIZONTAL_PADDING),
            ) {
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
    }
}

@Composable
internal fun <T : Enum<T>> ReaderPanelTabs(
    tabs: kotlin.enums.EnumEntries<T>,
    selected: T,
    modifier: Modifier = Modifier,
    label: @Composable (T) -> String,
    icon: (T) -> ImageVector,
    onSelect: (T) -> Unit,
) {
    PrimaryTabRow(
        selectedTabIndex = selected.ordinal,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        divider = {
            HorizontalDivider(
                thickness = 0.8.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            )
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            val title = label(tab)
            Tab(
                selected = isSelected,
                onClick = hapticClick { onSelect(tab) },
                modifier = Modifier.clip(HoverStateLayerShape),
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = icon(tab),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                },
            )
        }
    }
}
