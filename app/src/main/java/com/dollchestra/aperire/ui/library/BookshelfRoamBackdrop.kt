package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.domain.library.resolveTimeOfDay
import com.dollchestra.aperire.ui.designsystem.kit.BotanicalAtmosphereBackdrop
import com.dollchestra.aperire.ui.designsystem.kit.BotanicalAtmosphereForeground
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import java.time.LocalTime

private const val ROAM_BACKDROP_INTENSITY_SCALE = 0.92f
private const val ROAM_FOREGROUND_VEIL_ALPHA_SCALE = 0.80f
private const val ROAM_FOREGROUND_PETAL_ALPHA_SCALE = 0.70f

@Composable
internal fun rememberCurrentRoamTimeOfDay(): ReadingTimeOfDay = remember {
    resolveTimeOfDay(LocalTime.now().hour)
}

@Composable
internal fun BookshelfRoamBackdrop(
    ambientSeconds: () -> Float,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    worldUnitPx: Float,
    timeOfDay: ReadingTimeOfDay,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.canvasContainer),
    ) {
        BotanicalAtmosphereBackdrop(
            ambientSeconds = ambientSeconds,
            parallaxOffsetPx = {
                val cam = cameraWorldOffsetProvider()
                Offset(cam.x * worldUnitPx, cam.y * worldUnitPx)
            },
            timeOfDay = timeOfDay,
            enableHorizontalParallax = true,
            intensityScale = ROAM_BACKDROP_INTENSITY_SCALE,
            zoomScale = cameraZoomProvider,
        )
    }
}

@Composable
internal fun BookshelfRoamForeground(
    ambientSeconds: () -> Float,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    worldUnitPx: Float,
    timeOfDay: ReadingTimeOfDay,
    modifier: Modifier = Modifier,
) {
    BotanicalAtmosphereForeground(
        ambientSeconds = ambientSeconds,
        parallaxOffsetPx = {
            val cam = cameraWorldOffsetProvider()
            Offset(cam.x * worldUnitPx, cam.y * worldUnitPx)
        },
        timeOfDay = timeOfDay,
        enableHorizontalParallax = true,
        veilAlphaScale = ROAM_FOREGROUND_VEIL_ALPHA_SCALE,
        petalAlphaScale = ROAM_FOREGROUND_PETAL_ALPHA_SCALE,
        zoomScale = cameraZoomProvider,
        modifier = modifier,
    )
}
