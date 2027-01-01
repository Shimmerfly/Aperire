package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics

@Composable
fun AperireSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val haptics = AperireHaptics.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange?.let { callback ->
            { next ->
                haptics.toggle(next)
                callback(next)
            }
        },
        modifier = modifier,
        thumbContent = {
            Icon(
                imageVector = if (checked) AperireIcons.Check else AperireIcons.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource
    )
}
