package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.reader.AutoTurnSessionState
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ReaderAutoTurnPanel(
    settings: ReadingSettings,
    sessionState: AutoTurnSessionState,
    timerRemainingFlow: StateFlow<Int>,
    onToggleRunning: () -> Unit,
    onStop: () -> Unit,
    onCommitIntervalSeconds: (Int) -> Unit,
    onCommitScrollSpeed: (Float) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val timerRemainingSec by timerRemainingFlow.collectAsState()
    val isContinuous = settings.usesContinuousAutoScroll

    val clampedInterval = settings.autoTurnIntervalSeconds.coerceIn(
        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
        ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
    )
    var previewInterval by remember(clampedInterval) { mutableIntStateOf(clampedInterval) }

    val clampedSpeed = snapAutoScrollLinesPerSec(settings.autoScrollLinesPerSec)
    var previewSpeed by remember(clampedSpeed) { mutableFloatStateOf(clampedSpeed) }

    val hasActiveStopRule = timerRemainingSec > 0 || sessionState.stopMode == AutoTurnStopMode.EndOfChapter

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ChromePanelHeader(
            title = stringResource(R.string.reader_action_auto_turn),
            icon = if (isContinuous) AperireIcons.SwipeVertical else AperireIcons.PlayArrow,
            badges = {
                ChromePanelBadge(
                    text = if (isContinuous) {
                        stringResource(
                            R.string.reader_auto_turn_scroll_speed_val,
                            formatAutoScrollLinesPerSec(previewSpeed)
                        )
                    } else {
                        stringResource(R.string.reader_auto_turn_interval_val, previewInterval)
                    },
                    numericAnchor = if (isContinuous) previewSpeed.toDouble() else previewInterval.toDouble(),
                    modifier = Modifier
                        .clip(PillShape)
                        .clickable(role = Role.Button) {
                            haptics.click()
                            onOpenSettings()
                        }
                )
                if (hasActiveStopRule) {
                    val stopBadgeText = if (sessionState.stopMode == AutoTurnStopMode.EndOfChapter) {
                        stringResource(R.string.reader_auto_turn_stop_chapter_badge)
                    } else {
                        formatAutoTurnTimerRemaining(timerRemainingSec)
                    }
                    ChromePanelBadge(
                        text = stopBadgeText,
                        numericAnchor = if (timerRemainingSec > 0) timerRemainingSec.toDouble() else null,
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
                    if (sessionState.isRunning || hasActiveStopRule) {
                        IconButton(
                            onClick = {
                                haptics.click()
                                onStop()
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = AperireIcons.Stop,
                                contentDescription = stringResource(R.string.reader_auto_turn_stop),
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
                            contentDescription = stringResource(R.string.reader_auto_turn_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isContinuous) {
                val canDecrease = previewSpeed > ReadingSettings.MIN_AUTO_SCROLL_LINES_PER_SEC + 0.001f
                val canIncrease = previewSpeed < ReadingSettings.MAX_AUTO_SCROLL_LINES_PER_SEC - 0.001f
                IconButton(
                    onClick = {
                        val next = snapAutoScrollLinesPerSec(previewSpeed - ReadingSettings.AUTO_SCROLL_LINES_PER_SEC_STEP)
                        haptics.click()
                        previewSpeed = next
                        onCommitScrollSpeed(next)
                    },
                    enabled = canDecrease,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Remove,
                        contentDescription = stringResource(R.string.reader_auto_turn_speed_decrease),
                        tint = if (canDecrease) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
                ChromeValueSlider(
                    value = previewSpeed,
                    valueRange = ReadingSettings.MIN_AUTO_SCROLL_LINES_PER_SEC..ReadingSettings.MAX_AUTO_SCROLL_LINES_PER_SEC,
                    valueMapper = { raw -> snapAutoScrollLinesPerSec(raw) },
                    onValueChange = { mapped -> previewSpeed = mapped },
                    onValueChangeFinished = { finalVal -> onCommitScrollSpeed(snapAutoScrollLinesPerSec(finalVal)) },
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val next = snapAutoScrollLinesPerSec(previewSpeed + ReadingSettings.AUTO_SCROLL_LINES_PER_SEC_STEP)
                        haptics.click()
                        previewSpeed = next
                        onCommitScrollSpeed(next)
                    },
                    enabled = canIncrease,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Add,
                        contentDescription = stringResource(R.string.reader_auto_turn_speed_increase),
                        tint = if (canIncrease) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                val canDecrease = previewInterval > ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS
                val canIncrease = previewInterval < ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
                IconButton(
                    onClick = {
                        val next = (previewInterval - 1)
                            .coerceAtLeast(ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS)
                        haptics.click()
                        previewInterval = next
                        onCommitIntervalSeconds(next)
                    },
                    enabled = canDecrease,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Remove,
                        contentDescription = stringResource(R.string.reader_auto_turn_interval_decrease),
                        tint = if (canDecrease) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
                ChromeValueSlider(
                    value = previewInterval.toFloat(),
                    valueRange = ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS.toFloat()..
                        ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS.toFloat(),
                    valueMapper = { raw ->
                        raw.roundToInt().coerceIn(
                            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
                            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
                        ).toFloat()
                    },
                    onValueChange = { mapped -> previewInterval = mapped.roundToInt() },
                    onValueChangeFinished = { finalVal ->
                        onCommitIntervalSeconds(
                            finalVal.roundToInt().coerceIn(
                                ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
                                ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val next = (previewInterval + 1)
                            .coerceAtMost(ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS)
                        haptics.click()
                        previewInterval = next
                        onCommitIntervalSeconds(next)
                    },
                    enabled = canIncrease,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Add,
                        contentDescription = stringResource(R.string.reader_auto_turn_interval_increase),
                        tint = if (canIncrease) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        ChromePrimaryToggleButton(
            active = sessionState.isRunning,
            activeIcon = AperireIcons.Pause,
            inactiveIcon = AperireIcons.PlayArrow,
            label = stringResource(
                if (sessionState.isRunning) R.string.reader_auto_turn_pause else R.string.reader_auto_turn_start
            ),
            onClick = {
                haptics.toggle(!sessionState.isRunning)
                onToggleRunning()
            },
            height = 38.dp,
            horizontalPadding = 16.dp,
            iconSize = 18.dp,
            iconLabelGap = 6.dp,
            textStyle = MaterialTheme.typography.labelLarge,
            animateIconSwap = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

internal fun snapAutoScrollLinesPerSec(raw: Float): Float {
    val clamped = raw.coerceIn(
        ReadingSettings.MIN_AUTO_SCROLL_LINES_PER_SEC,
        ReadingSettings.MAX_AUTO_SCROLL_LINES_PER_SEC
    )
    return ((clamped * 10f).roundToInt() / 10f).coerceIn(
        ReadingSettings.MIN_AUTO_SCROLL_LINES_PER_SEC,
        ReadingSettings.MAX_AUTO_SCROLL_LINES_PER_SEC
    )
}

internal fun formatAutoScrollLinesPerSec(value: Float): String =
    String.format(Locale.US, "%.1f", snapAutoScrollLinesPerSec(value))

internal fun formatAutoTurnTimerRemaining(totalSeconds: Int): String {
    val clamped = totalSeconds.coerceAtLeast(0)
    val minutes = clamped / 60
    val seconds = clamped % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
