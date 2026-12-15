package com.dollchestra.aperire.ui.reader

import android.content.Context
import android.content.pm.ActivityInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ScreenOrientation
import com.dollchestra.aperire.ui.navigation.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val MILLIS_PER_SECOND = 1000L
private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val AUTO_TURN_POLL_MS = 50L
private const val SYSTEM_BRIGHTNESS_MAX = 255f

fun interface VolumeKeyDispatcher {
    fun setListener(listener: ((keyCode: Int, isDown: Boolean) -> Boolean)?)
}

val LocalVolumeKeyDispatcher = staticCompositionLocalOf<VolumeKeyDispatcher?> { null }

class VolumeKeyManager : VolumeKeyDispatcher {
    private var listener: ((keyCode: Int, isDown: Boolean) -> Boolean)? = null

    override fun setListener(listener: ((keyCode: Int, isDown: Boolean) -> Boolean)?) {
        this.listener = listener
    }

    fun handleKeyEvent(keyCode: Int, isDown: Boolean): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return listener?.invoke(keyCode, isDown) == true
        }
        return false
    }
}

@Composable
fun ReaderVolumeKeyEffect(
    enabled: Boolean,
    reverse: Boolean,
    autoTurnSpeedAdjustActive: Boolean = false,
    volumeDispatcher: VolumeKeyDispatcher? = LocalVolumeKeyDispatcher.current,
    onAdjustAutoTurnSpeed: ((faster: Boolean) -> Unit)? = null,
    onTurnPage: (forward: Boolean) -> Unit
) {
    val currentOnTurnPage by rememberUpdatedState(onTurnPage)
    val currentOnAdjustSpeed by rememberUpdatedState(onAdjustAutoTurnSpeed)
    val isActive = enabled || (autoTurnSpeedAdjustActive && onAdjustAutoTurnSpeed != null)
    DisposableEffect(volumeDispatcher, isActive, enabled, reverse, autoTurnSpeedAdjustActive) {
        if (isActive && volumeDispatcher != null) {
            volumeDispatcher.setListener { keyCode, isDown ->
                if (!isDown) return@setListener true
                val speedHandler = currentOnAdjustSpeed
                if (autoTurnSpeedAdjustActive && speedHandler != null) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_VOLUME_UP -> {
                            speedHandler(true)
                            true
                        }
                        KeyEvent.KEYCODE_VOLUME_DOWN -> {
                            speedHandler(false)
                            true
                        }
                        else -> false
                    }
                } else if (enabled) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_VOLUME_UP -> {
                            currentOnTurnPage(reverse)
                            true
                        }
                        KeyEvent.KEYCODE_VOLUME_DOWN -> {
                            currentOnTurnPage(!reverse)
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
        }
        onDispose {
            volumeDispatcher?.setListener(null)
        }
    }
}

@Composable
fun ReaderAutoTurnEffect(
    enabled: Boolean,
    intervalSeconds: Int,
    suspended: Boolean,
    holdPaused: Boolean,
    resetKey: Any?,
    showProgress: Boolean,
    onProgressFraction: (Float) -> Unit,
    onTurnPage: () -> Unit
) {
    val currentOnTurnPage by rememberUpdatedState(onTurnPage)
    val currentOnProgress by rememberUpdatedState(onProgressFraction)
    val currentHoldPaused by rememberUpdatedState(holdPaused)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner, enabled, intervalSeconds, suspended, resetKey, showProgress) {
        currentOnProgress(0f)
        if (!enabled || suspended) return@LaunchedEffect
        val intervalSec = intervalSeconds.coerceIn(
            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
        )
        val intervalMs = intervalSec * MILLIS_PER_SECOND
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (showProgress) {
                var elapsedSec = 0.0
                var lastFrameNs = 0L
                while (isActive) {
                    withFrameNanos { frameNs ->
                        if (lastFrameNs != 0L && !currentHoldPaused) {
                            val dtSec = ((frameNs - lastFrameNs).coerceIn(0L, 100_000_000L)) / NANOS_PER_SECOND
                            elapsedSec += dtSec
                        }
                        lastFrameNs = frameNs
                    }
                    if (elapsedSec >= intervalSec) {
                        elapsedSec = 0.0
                        currentOnProgress(0f)
                        currentOnTurnPage()
                    } else {
                        currentOnProgress((elapsedSec / intervalSec).toFloat().coerceIn(0f, 1f))
                    }
                }
            } else {
                var elapsedMs = 0L
                while (isActive) {
                    delay(AUTO_TURN_POLL_MS)
                    if (!currentHoldPaused) {
                        elapsedMs += AUTO_TURN_POLL_MS
                        if (elapsedMs >= intervalMs) {
                            elapsedMs = 0L
                            currentOnTurnPage()
                        }
                    }
                }
            }
        }
    }
}

fun readSystemBrightnessFraction(context: Context): Float? {
    val raw = runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrNull() ?: return null
    if (raw < 0) return null
    return (raw / SYSTEM_BRIGHTNESS_MAX).coerceIn(
        ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
        ReadingSettings.MAX_CUSTOM_BRIGHTNESS
    )
}

@Composable
fun ReaderBrightnessEffect(
    followSystem: Boolean,
    brightness: Float
) {
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }

    DisposableEffect(window) {
        val originalBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        onDispose {
            val targetWindow = window ?: return@onDispose
            val params = targetWindow.attributes
            if (params.screenBrightness != originalBrightness) {
                params.screenBrightness = originalBrightness
                targetWindow.attributes = params
            }
        }
    }

    DisposableEffect(window, followSystem, brightness) {
        val targetWindow = window
        if (targetWindow != null) {
            val targetBrightness = if (followSystem) {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                brightness.coerceIn(
                    ReadingSettings.MIN_CUSTOM_BRIGHTNESS,
                    ReadingSettings.MAX_CUSTOM_BRIGHTNESS
                )
            }
            val params = targetWindow.attributes
            if (params.screenBrightness != targetBrightness) {
                params.screenBrightness = targetBrightness
                targetWindow.attributes = params
            }
        }
        onDispose {}
    }
}

fun readSystemAutoRotateEnabled(context: Context): Boolean = runCatching {
    Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
}.getOrDefault(false)

@Composable
fun rememberSystemAutoRotateEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember(context) { mutableStateOf(readSystemAutoRotateEnabled(context)) }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                enabled = readSystemAutoRotateEnabled(context)
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(uri, false, observer)
        }.isSuccess
        enabled = readSystemAutoRotateEnabled(context)
        onDispose {
            if (registered) {
                resolver.unregisterContentObserver(observer)
            }
        }
    }

    return enabled
}

@Composable
fun ReaderScreenOrientationEffect(orientation: ScreenOrientation) {
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() }

    DisposableEffect(activity) {
        onDispose {
            // 配置变更触发 Activity 重建时不重置方向，避免锁定状态反复横跳
            if (activity != null && !activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    DisposableEffect(activity, orientation) {
        if (activity != null) {
            val targetOrientation = when (orientation) {
                ScreenOrientation.System -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                ScreenOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                ScreenOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            if (activity.requestedOrientation != targetOrientation) {
                activity.requestedOrientation = targetOrientation
            }
        }
        onDispose {}
    }
}

@Composable
fun ReaderKeepScreenOnEffect(keepScreenOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose {
            view.keepScreenOn = false
        }
    }
}

enum class ReaderFrameRateMode {
    Low,
    Normal,
    High,
    Default,
}

/**
 * 基于 Android 15+ (API 35) ARR 无闪烁帧率投票，引导 LTPO / 高刷屏在静态翻页阅读时回落低刷，
 * 仅在翻页动画与交互期请求高刷；低版本不主动切换显示模式，避免 OEM 屏切模黑闪。
 */
@Composable
fun ReaderFrameRateEffect(mode: ReaderFrameRateMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    val view = LocalView.current
    DisposableEffect(view) {
        onDispose {
            view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
    }
    DisposableEffect(view, mode) {
        view.requestedFrameRate = when (mode) {
            ReaderFrameRateMode.Low -> View.REQUESTED_FRAME_RATE_CATEGORY_LOW
            ReaderFrameRateMode.Normal -> View.REQUESTED_FRAME_RATE_CATEGORY_NORMAL
            ReaderFrameRateMode.High -> View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            ReaderFrameRateMode.Default -> View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
        onDispose {}
    }
}
