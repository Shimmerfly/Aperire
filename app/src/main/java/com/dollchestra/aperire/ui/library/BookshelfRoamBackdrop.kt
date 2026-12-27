package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.designsystem.kit.AperireCanopyAtmosphereBackdrop
import com.dollchestra.aperire.ui.designsystem.kit.AperireCanopyAtmosphereForeground
import com.dollchestra.aperire.ui.designsystem.kit.AperireCanopyAtmosphereState
import com.dollchestra.aperire.ui.designsystem.kit.CelestialLightState
import com.dollchestra.aperire.ui.designsystem.kit.defaultHourForTimeOfDay
import com.dollchestra.aperire.ui.designsystem.kit.resolveCelestialLight
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import java.time.LocalTime
import kotlinx.coroutines.delay

private const val ROAM_BACKDROP_INTENSITY_SCALE = 0.94f
private const val ROAM_FOREGROUND_VEIL_ALPHA_SCALE = 0.78f
private const val ROAM_FOREGROUND_PETAL_ALPHA_SCALE = 0.72f
private const val CELESTIAL_POLL_INTERVAL_MS = 60_000L
private const val CELESTIAL_QUANTUM_MINUTES = 5

/**
 * 漫游模式实时日月天光感知：
 * - 运行时按 5 分钟步进采样本地时钟，并在 `ON_RESUME` 立即刷新，保证光束倾角与树影方向平滑跟随真实时段变化，
 *   同时避免每分钟频繁重建离屏渐变缓存；
 * - 显式传入 `overrideHourOfDay` 或 `overrideTimeOfDay` 时返回确定性天光（用于 Preview 与单测）。
 */
@Composable
internal fun rememberLiveRoamCelestialLight(
    overrideTimeOfDay: ReadingTimeOfDay? = null,
    overrideHourOfDay: Float? = null,
): CelestialLightState {
    if (overrideHourOfDay != null) {
        return remember(overrideHourOfDay) { resolveCelestialLight(overrideHourOfDay) }
    }
    if (overrideTimeOfDay != null) {
        return remember(overrideTimeOfDay) {
            resolveCelestialLight(defaultHourForTimeOfDay(overrideTimeOfDay))
        }
    }

    val isInspection = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var quantizedHour by remember { mutableFloatStateOf(currentQuantizedLocalHour()) }

    DisposableEffect(lifecycleOwner, isInspection) {
        if (isInspection) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                quantizedHour = currentQuantizedLocalHour()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isInspection) {
        if (isInspection) return@LaunchedEffect
        while (true) {
            delay(CELESTIAL_POLL_INTERVAL_MS)
            quantizedHour = currentQuantizedLocalHour()
        }
    }

    return remember(quantizedHour) { resolveCelestialLight(quantizedHour) }
}

private fun currentQuantizedLocalHour(): Float {
    val now = LocalTime.now()
    val totalMinutes = now.hour * 60 + now.minute
    val bucketedMinutes = (totalMinutes / CELESTIAL_QUANTUM_MINUTES) * CELESTIAL_QUANTUM_MINUTES
    return bucketedMinutes / 60f
}

@Composable
internal fun BookshelfRoamBackdrop(
    state: AperireCanopyAtmosphereState,
    celestial: CelestialLightState,
    ambientSeconds: () -> Float,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    worldUnitPx: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.canvasContainer),
    ) {
        AperireCanopyAtmosphereBackdrop(
            state = state,
            celestial = celestial,
            ambientSeconds = ambientSeconds,
            cameraWorldOffsetProvider = cameraWorldOffsetProvider,
            cameraZoomProvider = cameraZoomProvider,
            worldUnitPx = worldUnitPx,
            intensityScale = ROAM_BACKDROP_INTENSITY_SCALE,
        )
    }
}

@Composable
internal fun BookshelfRoamForeground(
    state: AperireCanopyAtmosphereState,
    celestial: CelestialLightState,
    ambientSeconds: () -> Float,
    cameraWorldOffsetProvider: () -> Offset,
    cameraZoomProvider: () -> Float,
    worldUnitPx: Float,
    modifier: Modifier = Modifier,
) {
    AperireCanopyAtmosphereForeground(
        state = state,
        celestial = celestial,
        ambientSeconds = ambientSeconds,
        cameraWorldOffsetProvider = cameraWorldOffsetProvider,
        cameraZoomProvider = cameraZoomProvider,
        worldUnitPx = worldUnitPx,
        veilAlphaScale = ROAM_FOREGROUND_VEIL_ALPHA_SCALE,
        petalAlphaScale = ROAM_FOREGROUND_PETAL_ALPHA_SCALE,
        modifier = modifier,
    )
}
