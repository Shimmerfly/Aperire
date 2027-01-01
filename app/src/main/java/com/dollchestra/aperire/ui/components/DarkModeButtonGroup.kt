package com.dollchestra.aperire.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup

@Composable
internal fun DarkModeButtonGroup(
    selectedMode: DarkModePreference,
    onSelectMode: (DarkModePreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    AperireButtonGroup(
        items = DarkModePreference.entries,
        selectedItem = selectedMode,
        onSelectItem = onSelectMode,
        itemIcon = { it.icon },
        itemLabel = { stringResource(it.labelRes) },
        modifier = modifier.fillMaxWidth(),
    )
}
