package com.dollchestra.aperire.ui.settings

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.dollchestra.aperire.MainActivity
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.preferences.AppIconSettingsStore
import com.dollchestra.aperire.domain.system.AppIcon
import java.time.LocalDate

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

internal class AppIconManager(context: Context) {
    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private val componentNames = AppIcon.entries.associateWith { icon ->
        ComponentName(
            appContext,
            "${MainActivity::class.java.name.substringBeforeLast('.')}.${icon.aliasClassName}",
        )
    }

    fun readCurrent(): AppIcon = AppIcon.entries.firstOrNull { icon ->
        icon != AppIcon.Default && isEnabled(icon)
    } ?: AppIcon.Default

    fun apply(target: AppIcon) = synchronized(applyLock) {
        // Enable the target before disabling peers so a launcher icon never disappears mid-switch.
        setState(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
        AppIcon.entries.forEach { icon ->
            if (icon != target) {
                setState(icon, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
            }
        }
    }

    fun syncIfNeeded(
        store: AppIconSettingsStore,
        today: LocalDate = LocalDate.now(),
    ): AppIcon = synchronized(applyLock) {
        val current = readCurrent()
        val preference = store.seedBaseIconIfUnset(current)
        val target = preference.resolveEffectiveIcon(today)
        if (current != target) {
            apply(target)
        }
        target
    }

    internal fun componentName(icon: AppIcon): ComponentName = componentNames.getValue(icon)

    private fun isEnabled(icon: AppIcon): Boolean =
        packageManager.getComponentEnabledSetting(componentName(icon)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun setState(icon: AppIcon, state: Int) {
        if (packageManager.getComponentEnabledSetting(componentName(icon)) != state) {
            packageManager.setComponentEnabledSetting(
                componentName(icon),
                state,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    private companion object {
        val applyLock = Any()
    }
}
