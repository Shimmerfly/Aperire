package com.dollchestra.aperire.ui.settings

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.icu.util.Calendar
import android.icu.util.ChineseCalendar
import android.icu.util.TimeZone
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.annotation.StyleRes
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import com.dollchestra.aperire.MainActivity
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.preferences.AppIconSettingsStore
import com.dollchestra.aperire.domain.system.AppIcon
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

private val CHINESE_NEW_YEAR_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
private val CHINESE_NEW_YEAR_TZ: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")
private val mainHandler = Handler(Looper.getMainLooper())

/** 农历正月初一在东八区对应的公历日期，按当年 6 月 1 日锁定农历年（不受闰月影响），由 ICU 实时推算。 */
internal fun chineseNewYearDay(year: Int): LocalDate {
    val calendar = ChineseCalendar(CHINESE_NEW_YEAR_TZ)
    calendar.timeInMillis = LocalDate.of(year, 6, 1).atStartOfDay(CHINESE_NEW_YEAR_ZONE).toInstant().toEpochMilli()
    val extendedYear = calendar.get(Calendar.EXTENDED_YEAR)
    calendar.clear()
    calendar.set(Calendar.EXTENDED_YEAR, extendedYear)
    calendar.set(Calendar.MONTH, 0)
    calendar.set(Calendar.DAY_OF_MONTH, 1)
    return Instant.ofEpochMilli(calendar.timeInMillis).atZone(CHINESE_NEW_YEAR_ZONE).toLocalDate()
}

@get:DrawableRes
internal val AppIcon.backgroundRes: Int
    get() = when (this) {
        AppIcon.Light -> R.drawable.ic_launcher_background
        AppIcon.Dark -> R.drawable.ic_launcher_dark_background
        AppIcon.Monet -> R.drawable.ic_launcher_monet_background
        AppIcon.Sepia -> R.drawable.ic_launcher_sepia_background
        AppIcon.Wisteria -> R.drawable.ic_launcher_wisteria_background
        AppIcon.Porcelain -> R.drawable.ic_launcher_porcelain_background
        AppIcon.Paper -> R.drawable.ic_launcher_paper_background
        AppIcon.Botanical -> R.drawable.ic_launcher_botanical_background
        AppIcon.Christmas -> R.drawable.ic_launcher_christmas_background
        AppIcon.ChineseNewYear -> R.drawable.ic_launcher_chinese_new_year_background
    }

@get:DrawableRes
internal val AppIcon.foregroundRes: Int
    get() = when (this) {
        AppIcon.Light -> R.drawable.ic_launcher_foreground
        AppIcon.Dark -> R.drawable.ic_launcher_dark_foreground
        AppIcon.Monet -> R.drawable.ic_launcher_monet_foreground
        AppIcon.Sepia -> R.drawable.ic_launcher_sepia_foreground
        AppIcon.Wisteria -> R.drawable.ic_launcher_wisteria_foreground
        AppIcon.Porcelain -> R.drawable.ic_launcher_porcelain_foreground
        AppIcon.Paper -> R.drawable.ic_launcher_paper_foreground
        AppIcon.Botanical -> R.drawable.ic_launcher_botanical_foreground
        AppIcon.Christmas -> R.drawable.ic_launcher_christmas_foreground
        AppIcon.ChineseNewYear -> R.drawable.ic_launcher_chinese_new_year_foreground
    }

@get:StyleRes
internal val AppIcon.splashThemeOverlayRes: Int
    get() = when (this) {
        AppIcon.Light -> R.style.Theme_App_Starting_Icon_Light
        AppIcon.Dark -> R.style.Theme_App_Starting_Icon_Dark
        AppIcon.Monet -> R.style.Theme_App_Starting_Icon_Monet
        AppIcon.Sepia -> R.style.Theme_App_Starting_Icon_Sepia
        AppIcon.Wisteria -> R.style.Theme_App_Starting_Icon_Wisteria
        AppIcon.Porcelain -> R.style.Theme_App_Starting_Icon_Porcelain
        AppIcon.Paper -> R.style.Theme_App_Starting_Icon_Paper
        AppIcon.Botanical -> R.style.Theme_App_Starting_Icon_Botanical
        AppIcon.Christmas -> R.style.Theme_App_Starting_Icon_Christmas
        AppIcon.ChineseNewYear -> R.style.Theme_App_Starting_Icon_ChineseNewYear
    }

/**
 * 在 installSplashScreen() 绘制前应用 Splash 图标主题。
 * API 31+ 原生 Splash 在属性未设置时自动跟随启动 alias 的图标，不做干预；
 * API 28~30 由 compat 库绘制，默认主题属性会回落为系统占位图，需显式覆写为当前生效图标前景。
 */
internal fun applyCompatSplashIconOverlay(
    theme: android.content.res.Resources.Theme,
    store: AppIconSettingsStore,
    today: LocalDate = LocalDate.now(),
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
    val overlay = store.preference.value
        .resolveEffectiveIcon(today, ::chineseNewYearDay)
        .splashThemeOverlayRes
    theme.applyStyle(overlay, true)
}

internal class AppIconManager(context: Context) {
    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val componentNames = AppIcon.entries.associateWith { icon ->
        ComponentName(
            appContext,
            "${MainActivity::class.java.name.substringBeforeLast('.')}.${icon.aliasClassName}",
        )
    }

    fun readCurrent(): AppIcon = AppIcon.entries.firstOrNull { icon ->
        icon != AppIcon.Default && isEnabled(icon)
    } ?: AppIcon.Default

    fun syncIfNeeded(
        store: AppIconSettingsStore,
        today: LocalDate = LocalDate.now(),
    ): AppIcon = synchronized(applyLock) {
        val preference = store.seedBaseIconIfUnset(readCurrent())
        val target = preference.resolveEffectiveIcon(today, ::chineseNewYearDay)
        applyLocked(target)
        target
    }

    /**
     * 前台手动切换图标。禁用当前任务根 alias 后，系统可能销毁原任务（进程存活）或直接杀进程。
     * 先挂一个系统闹钟兜底拉起新 alias 任务，待系统处置窗口结束后若前台 Activity 仍存活则取消闹钟，
     * 两种情况都不会把用户留在桌面；组件切换同步提交以避免 Activity 销毁导致协程取消而写一半。
     */
    fun applyInteractive(activity: ComponentActivity, target: AppIcon) {
        val relaunch = relaunchPendingIntent(target)
        if (readCurrent() == target) return
        alarmManager.setWindow(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + RELAUNCH_DELAY_MS,
            RELAUNCH_WINDOW_MS,
            relaunch,
        )
        ioExecutor.execute {
            synchronized(applyLock) {
                applyLocked(target)
            }
            mainHandler.postDelayed({
                val stillForeground = !activity.isFinishing &&
                    !activity.isDestroyed &&
                    activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (stillForeground) {
                    alarmManager.cancel(relaunch)
                }
            }, VERIFY_SURVIVAL_DELAY_MS)
        }
    }

    internal fun apply(target: AppIcon) = synchronized(applyLock) {
        applyLocked(target)
    }

    private fun applyLocked(target: AppIcon) {
        // Enable the target before disabling peers so a launcher icon never disappears mid-switch.
        setState(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        AppIcon.entries.forEach { icon ->
            if (icon != target) setState(icon, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        }
    }

    private fun relaunchPendingIntent(target: AppIcon): PendingIntent {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            component = componentNames.getValue(target)
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return PendingIntent.getActivity(
            appContext,
            RELAUNCH_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun isEnabled(icon: AppIcon): Boolean =
        packageManager.getComponentEnabledSetting(componentName(icon)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun setState(icon: AppIcon, state: Int) {
        if (packageManager.getComponentEnabledSetting(componentName(icon)) != state) {
            packageManager.setComponentEnabledSetting(componentName(icon), state, PackageManager.DONT_KILL_APP)
        }
    }

    internal fun componentName(icon: AppIcon): ComponentName = componentNames.getValue(icon)

    private companion object {
        val applyLock = Any()
        val ioExecutor = Executors.newSingleThreadExecutor()
        const val RELAUNCH_REQUEST_CODE = 4101
        const val RELAUNCH_DELAY_MS = 900L
        const val RELAUNCH_WINDOW_MS = 300L
        const val VERIFY_SURVIVAL_DELAY_MS = 500L
    }
}
