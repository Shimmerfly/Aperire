package com.dollchestra.aperire.ui.settings

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.domain.system.AppIcon
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppIconManagerTest {

    @Test
    fun applySwitchesExclusivelyAndReadCurrentReflectsActiveAlias() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = AppIconManager(context)
        val pm = context.packageManager

        assertEquals(AppIcon.Default, manager.readCurrent())

        AppIcon.entries.forEach { target ->
            manager.apply(target)
            assertEquals(target, manager.readCurrent())

            AppIcon.entries.forEach { icon ->
                val expected = if (icon == target) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                assertEquals(
                    expected,
                    pm.getComponentEnabledSetting(manager.componentName(icon)),
                )
            }
        }
    }
}
