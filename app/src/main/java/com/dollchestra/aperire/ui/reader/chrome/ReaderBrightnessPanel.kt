package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import kotlin.math.roundToInt

@Composable
fun ReaderBrightnessPanel(
    followSystem: Boolean,
    brightness: Float,
    onPreviewBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    onCommitBrightness: (followSystem: Boolean, brightness: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = brightness.coerceIn(
        ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
        ReadingSettings.MAX_CUSTOM_BRIGHTNESS
    )
    val percentText = if (followSystem) {
        stringResource(R.string.reader_brightness_auto)
    } else {
        stringResource(R.string.reader_brightness_percent, (clamped * 100f).roundToInt().coerceIn(1, 100))
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChromePanelHeader(
            title = stringResource(R.string.reader_action_brightness),
            icon = if (followSystem) AperireIcons.BrightnessAuto else AperireIcons.BrightnessHigh,
            badges = {
                ChromePanelBadge(
                    text = percentText,
                    numericAnchor = if (followSystem) null else clamped.toDouble(),
                )
            },
            trailing = {
                AperireFilterChip(
                    label = stringResource(R.string.reader_brightness_follow_system),
                    selected = followSystem,
                    tone = AperireChipTone.Primary,
                    onClick = {
                        val nextFollow = !followSystem
                        onPreviewBrightness(nextFollow, clamped)
                        onCommitBrightness(nextFollow, clamped)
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
                value = clamped,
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
}
