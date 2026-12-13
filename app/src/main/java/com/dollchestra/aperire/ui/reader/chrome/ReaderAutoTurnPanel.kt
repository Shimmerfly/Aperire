package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireCompactFilterChip
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import kotlin.math.roundToInt

private val AUTO_TURN_PRESET_SECONDS = listOf(3, 5, 10, 15, 20)

@Composable
fun ReaderAutoTurnPanel(
    enabled: Boolean,
    intervalSeconds: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onCommitIntervalSeconds: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val clamped = intervalSeconds.coerceIn(
        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
        ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
    )
    var previewInterval by remember(clamped) { mutableIntStateOf(clamped) }

    val commitStep: (Int) -> Unit = { target ->
        val next = target.coerceIn(
            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
        )
        if (next != previewInterval || next != clamped) {
            haptics.tick()
            previewInterval = next
            onCommitIntervalSeconds(next)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChromePanelHeader(
            title = stringResource(R.string.reader_action_auto_turn),
            icon = if (enabled) AperireIcons.Pause else AperireIcons.PlayArrow,
            badges = {
                ChromePanelBadge(
                    text = stringResource(R.string.reader_settings_auto_turn_interval_val, previewInterval),
                    numericAnchor = previewInterval.toDouble(),
                )
            },
            trailing = {
                ChromePrimaryToggleButton(
                    active = enabled,
                    activeIcon = AperireIcons.Pause,
                    inactiveIcon = AperireIcons.PlayArrow,
                    label = stringResource(
                        if (enabled) R.string.reader_auto_turn_stop else R.string.reader_auto_turn_start
                    ),
                    onClick = {
                        haptics.toggle(!enabled)
                        if (previewInterval != clamped) {
                            onCommitIntervalSeconds(previewInterval)
                        }
                        onToggleEnabled(!enabled)
                    }
                )
            }
        )

        ChromeStepperSliderRow(
            value = previewInterval.toFloat(),
            valueRange = ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS.toFloat()..ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS.toFloat(),
            valueMapper = { raw ->
                raw.roundToInt().coerceIn(
                    ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
                    ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
                ).toFloat()
            },
            onValueChange = { mapped ->
                val next = mapped.roundToInt()
                if (next != previewInterval) {
                    haptics.tick()
                    previewInterval = next
                }
            },
            onValueChangeFinished = { onCommitIntervalSeconds(previewInterval) },
            onDecrease = { commitStep(previewInterval - 1) },
            onIncrease = { commitStep(previewInterval + 1) },
            canDecrease = previewInterval > ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
            canIncrease = previewInterval < ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS,
            decreaseContentDescription = stringResource(R.string.reader_auto_turn_decrease_interval),
            increaseContentDescription = stringResource(R.string.reader_auto_turn_increase_interval)
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AUTO_TURN_PRESET_SECONDS.forEach { preset ->
                AperireCompactFilterChip(
                    label = stringResource(R.string.reader_settings_auto_turn_interval_val, preset),
                    selected = previewInterval == preset,
                    onClick = { commitStep(preset) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
