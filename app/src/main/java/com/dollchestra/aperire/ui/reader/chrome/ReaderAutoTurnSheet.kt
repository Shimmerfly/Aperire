package com.dollchestra.aperire.ui.reader.chrome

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.AutoScrollMode
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSliderItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.settingsSections
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.reader.AutoTurnSessionState
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

private object AutoTurnSheetDefaults {
    val IntervalRange =
        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS.toFloat()..ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS.toFloat()
    const val IntervalStep = 1f

    val ScrollSpeedRange =
        ReadingSettings.MIN_AUTO_SCROLL_LINES_PER_SEC..ReadingSettings.MAX_AUTO_SCROLL_LINES_PER_SEC
    const val ScrollSpeedStep = ReadingSettings.AUTO_SCROLL_LINES_PER_SEC_STEP
}

@Composable
fun ReaderAutoTurnSheet(
    settings: ReadingSettings,
    sessionState: AutoTurnSessionState,
    timerRemainingFlow: StateFlow<Int>,
    onSelectAutoScrollMode: (AutoScrollMode) -> Unit,
    onCommitIntervalSeconds: (Int) -> Unit,
    onCommitScrollSpeed: (Float) -> Unit,
    onSelectStopMode: (AutoTurnStopMode) -> Unit,
    onToggleHoldToPause: (Boolean) -> Unit,
    onToggleShowProgress: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleVolumeKeySpeed: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        fixedHeightFraction = 0.72f,
        sideSheetEdge = AdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.SideSheetWidth,
        immersiveSystemBars = true,
        modifier = modifier,
    ) {
        ReaderAutoTurnSheetContent(
            settings = settings,
            sessionState = sessionState,
            timerRemainingFlow = timerRemainingFlow,
            onSelectAutoScrollMode = onSelectAutoScrollMode,
            onCommitIntervalSeconds = onCommitIntervalSeconds,
            onCommitScrollSpeed = onCommitScrollSpeed,
            onSelectStopMode = onSelectStopMode,
            onToggleHoldToPause = onToggleHoldToPause,
            onToggleShowProgress = onToggleShowProgress,
            onToggleKeepScreenOn = onToggleKeepScreenOn,
            onToggleVolumeKeySpeed = onToggleVolumeKeySpeed,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
internal fun ReaderAutoTurnSheetContent(
    settings: ReadingSettings,
    sessionState: AutoTurnSessionState,
    timerRemainingFlow: StateFlow<Int>,
    onSelectAutoScrollMode: (AutoScrollMode) -> Unit,
    onCommitIntervalSeconds: (Int) -> Unit,
    onCommitScrollSpeed: (Float) -> Unit,
    onSelectStopMode: (AutoTurnStopMode) -> Unit,
    onToggleHoldToPause: (Boolean) -> Unit,
    onToggleShowProgress: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleVolumeKeySpeed: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val timerRemainingSec by timerRemainingFlow.collectAsState()
    val isScrollPageMode = settings.pageMode == PageMode.Scroll
    val isContinuous = settings.usesContinuousAutoScroll

    val clampedInterval = settings.autoTurnIntervalSeconds.coerceIn(
        ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
        ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
    )
    var previewInterval by remember(clampedInterval) { mutableIntStateOf(clampedInterval) }

    val clampedSpeed = snapAutoScrollLinesPerSec(settings.autoScrollLinesPerSec)
    var previewSpeed by remember(clampedSpeed) { mutableFloatStateOf(clampedSpeed) }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listPadding = PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = 8.dp,
        bottom = navBarBottom + 16.dp
    )

    Column(modifier = modifier.fillMaxSize()) {
        AutoTurnSheetHeader(
            title = stringResource(R.string.reader_action_auto_turn),
            stopMode = sessionState.stopMode,
            timerRemainingSec = timerRemainingSec,
        )

        LazyColumn(
            contentPadding = listPadding,
            verticalArrangement = Arrangement.Top,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            settingsSections {
                section(
                    keyPrefix = "auto_turn_playback",
                    titleRes = R.string.reader_auto_turn_section_playback
                ) {
                    segmentedGroup(key = "pace") {
                        item(key = "scrollMode") {
                            SegmentedDropdownItem(
                                title = stringResource(R.string.reader_auto_turn_scroll_mode),
                                subtitle = if (isScrollPageMode) {
                                    stringResource(
                                        when (settings.autoScrollMode) {
                                            AutoScrollMode.Paged -> R.string.reader_auto_turn_scroll_mode_paged_desc
                                            AutoScrollMode.Continuous -> R.string.reader_auto_turn_scroll_mode_continuous_desc
                                        }
                                    )
                                } else {
                                    stringResource(R.string.reader_auto_turn_scroll_mode_disabled_paged)
                                },
                                selectedValue = settings.autoScrollMode,
                                options = AutoScrollMode.entries,
                                enabled = isScrollPageMode,
                                onOptionSelected = onSelectAutoScrollMode,
                                labelProvider = { mode ->
                                    when (mode) {
                                        AutoScrollMode.Paged -> stringResource(R.string.reader_auto_turn_scroll_mode_paged)
                                        AutoScrollMode.Continuous -> stringResource(R.string.reader_auto_turn_scroll_mode_continuous)
                                    }
                                }
                            )
                        }

                        if (isContinuous) {
                            item(key = "scrollSpeed") {
                                SegmentedSliderItem(
                                    title = stringResource(R.string.reader_auto_turn_scroll_speed),
                                    valueBadgeText = stringResource(
                                        R.string.reader_auto_turn_scroll_speed_val,
                                        formatAutoScrollLinesPerSec(previewSpeed)
                                    ),
                                    value = previewSpeed,
                                    onValueChange = { raw -> previewSpeed = snapAutoScrollLinesPerSec(raw) },
                                    onValueChangeFinished = { onCommitScrollSpeed(previewSpeed) },
                                    onResetToDefault = {
                                        previewSpeed = ReadingSettings.DEFAULT_AUTO_SCROLL_LINES_PER_SEC
                                        onCommitScrollSpeed(ReadingSettings.DEFAULT_AUTO_SCROLL_LINES_PER_SEC)
                                    },
                                    valueRange = AutoTurnSheetDefaults.ScrollSpeedRange,
                                    step = AutoTurnSheetDefaults.ScrollSpeedStep,
                                    defaultValue = ReadingSettings.DEFAULT_AUTO_SCROLL_LINES_PER_SEC,
                                    minLabel = stringResource(R.string.reader_auto_turn_scroll_speed_min),
                                    maxLabel = stringResource(R.string.reader_auto_turn_scroll_speed_max)
                                )
                            }
                        } else {
                            item(key = "interval") {
                                SegmentedSliderItem(
                                    title = stringResource(R.string.reader_auto_turn_interval),
                                    valueBadgeText = stringResource(
                                        R.string.reader_auto_turn_interval_val,
                                        previewInterval
                                    ),
                                    value = previewInterval.toFloat(),
                                    onValueChange = { raw ->
                                        previewInterval = raw.roundToInt().coerceIn(
                                            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
                                            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
                                        )
                                    },
                                    onValueChangeFinished = { onCommitIntervalSeconds(previewInterval) },
                                    onResetToDefault = {
                                        previewInterval = ReadingSettings.DEFAULT_AUTO_TURN_INTERVAL_SECONDS
                                        onCommitIntervalSeconds(ReadingSettings.DEFAULT_AUTO_TURN_INTERVAL_SECONDS)
                                    },
                                    valueRange = AutoTurnSheetDefaults.IntervalRange,
                                    step = AutoTurnSheetDefaults.IntervalStep,
                                    defaultValue = ReadingSettings.DEFAULT_AUTO_TURN_INTERVAL_SECONDS.toFloat(),
                                    minLabel = stringResource(R.string.reader_auto_turn_interval_min),
                                    maxLabel = stringResource(R.string.reader_auto_turn_interval_max)
                                )
                            }
                        }

                        item(key = "stopTimer") {
                            SegmentedDropdownItem(
                                title = stringResource(R.string.reader_auto_turn_stop_timer),
                                subtitle = if (sessionState.stopMode == AutoTurnStopMode.EndOfChapter) {
                                    stringResource(R.string.reader_auto_turn_stop_chapter_desc)
                                } else {
                                    null
                                },
                                selectedValue = sessionState.stopMode,
                                options = AutoTurnStopMode.entries,
                                onOptionSelected = onSelectStopMode,
                                labelProvider = { mode ->
                                    when (mode) {
                                        AutoTurnStopMode.Off -> stringResource(R.string.reader_auto_turn_timer_off)
                                        AutoTurnStopMode.EndOfChapter -> stringResource(R.string.reader_auto_turn_stop_chapter)
                                        AutoTurnStopMode.Minutes15,
                                        AutoTurnStopMode.Minutes30,
                                        AutoTurnStopMode.Minutes60 -> stringResource(
                                            R.string.reader_auto_turn_timer_minutes,
                                            mode.timerMinutes
                                        )
                                    }
                                }
                            )
                        }
                    }
                }

                section(
                    keyPrefix = "auto_turn_behavior",
                    titleRes = R.string.reader_auto_turn_section_behavior
                ) {
                    segmentedGroup(key = "toggles") {
                        item(key = "holdToPause") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_auto_turn_hold_to_pause),
                                subtitle = stringResource(R.string.reader_auto_turn_hold_to_pause_desc),
                                checked = settings.autoTurnHoldToPause,
                                onCheckedChange = onToggleHoldToPause
                            )
                        }
                        item(key = "showProgress") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_auto_turn_show_progress),
                                subtitle = stringResource(
                                    if (isContinuous) {
                                        R.string.reader_auto_turn_show_progress_disabled_continuous
                                    } else {
                                        R.string.reader_auto_turn_show_progress_desc
                                    }
                                ),
                                checked = settings.autoTurnShowProgress,
                                enabled = !isContinuous,
                                onCheckedChange = onToggleShowProgress
                            )
                        }
                        item(key = "keepScreenOn") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_auto_turn_keep_screen_on),
                                subtitle = stringResource(R.string.reader_auto_turn_keep_screen_on_desc),
                                checked = settings.autoTurnKeepScreenOn,
                                onCheckedChange = onToggleKeepScreenOn
                            )
                        }
                        item(key = "volumeKeySpeed") {
                            SegmentedSwitchItem(
                                title = stringResource(R.string.reader_auto_turn_volume_key_speed),
                                subtitle = stringResource(R.string.reader_auto_turn_volume_key_speed_desc),
                                checked = settings.autoTurnVolumeKeySpeed,
                                onCheckedChange = onToggleVolumeKeySpeed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoTurnSheetHeader(
    title: String,
    stopMode: AutoTurnStopMode,
    timerRemainingSec: Int,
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
            imageVector = AperireIcons.PlayArrow,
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
        if (stopMode == AutoTurnStopMode.EndOfChapter) {
            ChromePanelBadge(
                text = stringResource(R.string.reader_auto_turn_stop_chapter_badge),
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        } else if (timerRemainingSec > 0) {
            ChromePanelBadge(
                text = formatAutoTurnTimerRemaining(timerRemainingSec),
                numericAnchor = timerRemainingSec.toDouble(),
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}
