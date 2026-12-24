package com.dollchestra.aperire.ui.designsystem.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Test

class HapticsTest {

    @Test
    fun resolveHapticConstant_api28To29_fallsBackConfirmToVirtualKey() {
        for (sdk in Build.VERSION_CODES.P..Build.VERSION_CODES.Q) {
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.Click, sdk))
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.ToggleOn, sdk))
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, resolveHapticConstant(HapticEffect.ToggleOff, sdk))
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, resolveHapticConstant(HapticEffect.Tick, sdk))
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, resolveHapticConstant(HapticEffect.SubtleTick, sdk))
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.Threshold, sdk))
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.Confirm, sdk))
            assertEquals(HapticFeedbackConstants.LONG_PRESS, resolveHapticConstant(HapticEffect.LongPress, sdk))
        }
    }

    @Test
    fun resolveHapticConstant_api30To33_usesSupportedFallbacks() {
        for (sdk in Build.VERSION_CODES.R..Build.VERSION_CODES.TIRAMISU) {
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.Click, sdk))
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.ToggleOn, sdk))
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, resolveHapticConstant(HapticEffect.ToggleOff, sdk))
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, resolveHapticConstant(HapticEffect.Tick, sdk))
            assertEquals(HapticFeedbackConstants.CLOCK_TICK, resolveHapticConstant(HapticEffect.SubtleTick, sdk))
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.Threshold, sdk))
            assertEquals(HapticFeedbackConstants.CONFIRM, resolveHapticConstant(HapticEffect.Confirm, sdk))
            assertEquals(HapticFeedbackConstants.LONG_PRESS, resolveHapticConstant(HapticEffect.LongPress, sdk))
        }
    }

    @Test
    fun resolveHapticConstant_api34Plus_usesModernSemanticConstants() {
        for (sdk in listOf(Build.VERSION_CODES.UPSIDE_DOWN_CAKE, Build.VERSION_CODES.VANILLA_ICE_CREAM, 36)) {
            assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, resolveHapticConstant(HapticEffect.Click, sdk))
            assertEquals(HapticFeedbackConstants.TOGGLE_ON, resolveHapticConstant(HapticEffect.ToggleOn, sdk))
            assertEquals(HapticFeedbackConstants.TOGGLE_OFF, resolveHapticConstant(HapticEffect.ToggleOff, sdk))
            assertEquals(HapticFeedbackConstants.SEGMENT_TICK, resolveHapticConstant(HapticEffect.Tick, sdk))
            assertEquals(
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK,
                resolveHapticConstant(HapticEffect.SubtleTick, sdk),
            )
            assertEquals(
                HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE,
                resolveHapticConstant(HapticEffect.Threshold, sdk),
            )
            assertEquals(HapticFeedbackConstants.CONFIRM, resolveHapticConstant(HapticEffect.Confirm, sdk))
            assertEquals(HapticFeedbackConstants.LONG_PRESS, resolveHapticConstant(HapticEffect.LongPress, sdk))
        }
    }
}
