package com.dollchestra.aperire.ui.designsystem.theme

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

enum class HapticEffect {
    Click,
    ToggleOn,
    ToggleOff,
    Tick,
    SubtleTick,
    Threshold,
    Confirm,
    LongPress,
}

/**
 * 统一触觉反馈入口，基于 `View.performHapticFeedback` 驱动系统原生触感引擎（无需 `VIBRATE` 权限，
 * 自动遵循系统触感总开关，并为 Android 14+ 高精度常量提供 Android 12–13 语义回退）。
 */
@Immutable
data class AperireHaptics(
    private val view: View,
    private val enabled: Boolean = true,
) {
    fun perform(effect: HapticEffect) {
        if (!enabled) return
        view.performHapticFeedback(resolveHapticConstant(effect, Build.VERSION.SDK_INT))
    }

    fun click() = perform(HapticEffect.Click)

    fun toggle(selected: Boolean) = perform(if (selected) HapticEffect.ToggleOn else HapticEffect.ToggleOff)

    fun tick() = perform(HapticEffect.Tick)

    fun subtleTick() = perform(HapticEffect.SubtleTick)

    fun threshold() = perform(HapticEffect.Threshold)

    fun confirm() = perform(HapticEffect.Confirm)

    fun longPress() = perform(HapticEffect.LongPress)

    companion object {
        val current: AperireHaptics
            @Composable
            @ReadOnlyComposable
            get() = AperireHaptics(LocalView.current, LocalHapticFeedbackEnabled.current)
    }
}

// Bind feedback at the interactive control so callbacks shared by multiple controls stay feedback-free.
@Composable
fun hapticClick(onClick: (() -> Unit)?): () -> Unit {
    if (onClick == null) return {}
    val haptics = AperireHaptics.current
    return {
        haptics.click()
        onClick()
    }
}

@Composable
fun hapticToggle(checked: Boolean, onClick: () -> Unit): () -> Unit {
    val haptics = AperireHaptics.current
    return {
        haptics.toggle(!checked)
        onClick()
    }
}

@Composable
fun hapticCheckedChange(onCheckedChange: (Boolean) -> Unit): (Boolean) -> Unit {
    val haptics = AperireHaptics.current
    return { checked ->
        haptics.toggle(checked)
        onCheckedChange(checked)
    }
}

val LocalHapticFeedbackEnabled = staticCompositionLocalOf { true }

private object NoOpHapticFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

@Composable
@ReadOnlyComposable
fun gatedHapticFeedback(enabled: Boolean): HapticFeedback =
    if (enabled) LocalHapticFeedback.current else NoOpHapticFeedback

// sdkInt 显式按 API 34 边界分流，避免静态 Lint 对内联常量误报 InlinedApi。
@SuppressLint("InlinedApi")
internal fun resolveHapticConstant(
    effect: HapticEffect,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Int {
    val isApi34Plus = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val isApi30Plus = sdkInt >= Build.VERSION_CODES.R
    return when (effect) {
        HapticEffect.Click -> HapticFeedbackConstants.VIRTUAL_KEY
        HapticEffect.ToggleOn ->
            if (isApi34Plus) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.VIRTUAL_KEY
        HapticEffect.ToggleOff ->
            if (isApi34Plus) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        HapticEffect.Tick ->
            if (isApi34Plus) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        HapticEffect.SubtleTick ->
            if (isApi34Plus) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        HapticEffect.Threshold ->
            if (isApi34Plus) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.VIRTUAL_KEY
        HapticEffect.Confirm ->
            if (isApi30Plus) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        HapticEffect.LongPress -> HapticFeedbackConstants.LONG_PRESS
    }
}
