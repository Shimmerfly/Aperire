package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlin.math.roundToInt

@Composable
fun ReaderBrightnessPanel(
    followSystem: Boolean,
    brightness: Float,
    eyeCareWarmth: Float,
    onPreviewBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onCommitBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onPreviewEyeCareWarmth: (Float) -> Unit,
    onCommitEyeCareWarmth: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedBrightness = brightness.coerceIn(
        ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
        ReadingSettings.MAX_CUSTOM_BRIGHTNESS
    )
    val brightnessPercentText = if (followSystem) {
        stringResource(R.string.reader_brightness_auto)
    } else {
        stringResource(R.string.reader_brightness_percent, (clampedBrightness * 100f).roundToInt().coerceIn(1, 100))
    }

    val clampedWarmth = eyeCareWarmth.coerceIn(
        ReadingSettings.MIN_EYE_CARE_WARMTH,
        ReadingSettings.MAX_EYE_CARE_WARMTH
    )
    val warmthPercent = (clampedWarmth * 100f).roundToInt().coerceIn(0, 100)
    val isWarmthOff = warmthPercent == 0
    val warmthBadgeText = if (isWarmthOff) {
        stringResource(R.string.reader_settings_eye_care_warmth_off)
    } else {
        stringResource(R.string.reader_settings_eye_care_warmth_val, warmthPercent)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ChromePanelHeader(
                title = stringResource(R.string.reader_action_brightness),
                icon = if (followSystem) AperireIcons.BrightnessAuto else AperireIcons.BrightnessHigh,
                badges = {
                    ChromePanelBadge(
                        text = brightnessPercentText,
                        numericAnchor = if (followSystem) null else clampedBrightness.toDouble(),
                    )
                },
                trailing = {
                    AperireFilterChip(
                        label = stringResource(R.string.reader_brightness_follow_system),
                        selected = followSystem,
                        tone = AperireChipTone.Primary,
                        onClick = {
                            val nextFollow = !followSystem
                            onPreviewBrightness(nextFollow, clampedBrightness)
                            onCommitBrightness(nextFollow, clampedBrightness)
                        },
                        modifier = Modifier.height(32.dp),
                    )
                }
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = AperireIcons.BrightnessLow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                ChromeValueSlider(
                    value = clampedBrightness,
                    valueRange = ReadingSettings.MIN_CUSTOM_BRIGHTNESS..ReadingSettings.MAX_CUSTOM_BRIGHTNESS,
                    onValueChange = { next -> onPreviewBrightness(false, next) },
                    onValueChangeFinished = { finalValue -> onCommitBrightness(false, finalValue) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = AperireIcons.BrightnessHigh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ChromePanelHeader(
                title = stringResource(R.string.reader_settings_eye_care_warmth),
                icon = AperireIcons.WbTwilight,
                badges = {
                    ChromePanelBadge(
                        text = warmthBadgeText,
                        numericAnchor = if (isWarmthOff) null else warmthPercent.toDouble(),
                    )
                },
                trailing = {
                    AnimatedVisibility(
                        visible = !isWarmthOff,
                        enter = fadeIn(MotionTokens.snappyToggle()) + scaleIn(MotionTokens.snappyToggle(), initialScale = 0.9f),
                        exit = fadeOut(MotionTokens.snappyToggle()) + scaleOut(MotionTokens.snappyToggle(), targetScale = 0.9f),
                    ) {
                        AperireFilterChip(
                            label = stringResource(R.string.reader_settings_eye_care_warmth_off),
                            selected = false,
                            tone = AperireChipTone.Primary,
                            onClick = {
                                onPreviewEyeCareWarmth(ReadingSettings.MIN_EYE_CARE_WARMTH)
                                onCommitEyeCareWarmth(ReadingSettings.MIN_EYE_CARE_WARMTH)
                            },
                            modifier = Modifier.height(32.dp),
                        )
                    }
                },
                modifier = Modifier.heightIn(min = 32.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = AperireIcons.LightMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                ChromeValueSlider(
                    value = clampedWarmth,
                    valueRange = ReadingSettings.MIN_EYE_CARE_WARMTH..ReadingSettings.MAX_EYE_CARE_WARMTH,
                    onValueChange = onPreviewEyeCareWarmth,
                    onValueChangeFinished = onCommitEyeCareWarmth,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = AperireIcons.WbTwilight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
