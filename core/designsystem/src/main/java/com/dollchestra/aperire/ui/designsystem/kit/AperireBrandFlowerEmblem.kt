package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.isDark

@Composable
fun AperireBrandFlowerEmblem(
    modifier: Modifier = Modifier,
    isDark: Boolean = MaterialTheme.colorScheme.isDark,
    isNightly: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightly) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]

    val petalTint = if (isDark) {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.42f).copy(alpha = 0.94f)
    } else {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.65f).copy(alpha = 0.96f)
    }
    val stamenTint = if (isDark) {
        lerp(amberPair.onContainer, amberPair.container, 0.25f)
    } else {
        lerp(amberPair.onContainer, brandPair.container, 0.28f)
    }
    val inkTint = lerp(brandPair.onContainer, colorScheme.primary, 0.35f)
        .copy(alpha = if (isDark) 0.88f else 0.90f)

    val petalsPainter = painterResource(R.drawable.ic_aperire_flower_petals)
    val stamenPainter = painterResource(R.drawable.ic_aperire_flower_stamen)
    val inkPainter = painterResource(R.drawable.ic_aperire_flower_ink)
    val petalFilter = remember(petalTint) { ColorFilter.tint(petalTint) }
    val stamenFilter = remember(stamenTint) { ColorFilter.tint(stamenTint) }
    val inkFilter = remember(inkTint) { ColorFilter.tint(inkTint) }

    Spacer(
        modifier = modifier.drawBehind {
            with(petalsPainter) { draw(size = size, colorFilter = petalFilter) }
            with(stamenPainter) { draw(size = size, colorFilter = stamenFilter) }
            with(inkPainter) { draw(size = size, colorFilter = inkFilter) }
        }
    )
}
