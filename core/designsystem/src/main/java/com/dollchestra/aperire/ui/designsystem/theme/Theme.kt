package com.dollchestra.aperire.ui.designsystem.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.core.content.ContextCompat
import com.dollchestra.aperire.domain.system.AppearanceSettings

val LocalAppearanceSettings = staticCompositionLocalOf { AppearanceSettings() }
val LocalPowerSaveMode = compositionLocalOf { false }

/**
 * Aperire 应用程序顶级主题根容器。
 *
 * 聚合动态 Material 3 [ColorScheme]、[MotionScheme.expressive] 物理动效规范、
 * [ExpressiveTypography] 排版体系与 [ExpressiveShapes] 形状规范。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AperireTheme(
    appearanceSettings: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val isDark = appearanceSettings.isDark(isSystemInDarkTheme())
    val seedColor = remember(appearanceSettings.seedColorHex, context) {
        resolveSeedColor(context, appearanceSettings.seedColorHex)
    }
    // Material 3 通过 staticCompositionLocalOf 下发 ColorScheme，直接传递终态色板避免逐帧全树重组。
    val colorScheme = rememberAppColorScheme(
        settings = appearanceSettings,
        isDark = isDark,
        seedColor = seedColor,
    )
    val accentColors = rememberAppAccentColors(isDark = isDark, seedColor = seedColor)

    val adaptiveLayout = rememberWindowAdaptiveLayout()
    val isPowerSaveMode = rememberSystemPowerSaveMode()

    CompositionLocalProvider(
        LocalAppearanceSettings provides appearanceSettings,
        LocalExpressiveAccentColors provides accentColors,
        LocalAperireAdaptiveLayout provides adaptiveLayout,
        LocalPowerSaveMode provides isPowerSaveMode,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = ExpressiveTypography,
            shapes = ExpressiveShapes,
            content = content,
        )
    }
}

/**
 * 在保留当前动态取色、色板风格与排版体系的前提下，为局部子树覆写浅/深色 [ColorScheme]。
 * 始终保持稳定的组合节点结构，避免切换明暗时触发子树状态与 WebView 重建。
 */
@Composable
fun AperireColorSchemeOverride(
    isDark: Boolean,
    content: @Composable () -> Unit
) {
    val currentScheme = MaterialTheme.colorScheme
    val currentAccents = LocalExpressiveAccentColors.current
    val colorScheme: ColorScheme
    val accentColors: ExpressiveAccentColors
    if (currentScheme.isDark != isDark) {
        val context = LocalContext.current
        val appearanceSettings = LocalAppearanceSettings.current
        val seedColor = remember(appearanceSettings.seedColorHex, context) {
            resolveSeedColor(context, appearanceSettings.seedColorHex)
        }
        colorScheme = rememberAppColorScheme(
            settings = appearanceSettings,
            isDark = isDark,
            seedColor = seedColor,
        )
        accentColors = rememberAppAccentColors(isDark = isDark, seedColor = seedColor)
    } else {
        colorScheme = currentScheme
        accentColors = currentAccents
    }

    CompositionLocalProvider(LocalExpressiveAccentColors provides accentColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}

@Composable
private fun rememberSystemPowerSaveMode(): Boolean {
    if (LocalInspectionMode.current) return false
    val context = LocalContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    var isPowerSaveMode by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }

    DisposableEffect(context, powerManager) {
        if (powerManager == null) return@DisposableEffect onDispose {}
        isPowerSaveMode = powerManager.isPowerSaveMode
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                    isPowerSaveMode = powerManager.isPowerSaveMode
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
                // 宿主提前销毁或重复解绑时安全忽略
            }
        }
    }

    return isPowerSaveMode
}
