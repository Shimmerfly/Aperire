package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSettingsTest {

    @Test
    fun isAutoCheckDue_returnsTrueOnFirstCheckWhenEnabled() {
        val settings = UpdateSettings()
        assertTrue(settings.isAutoCheckDue(nowMs = 1_000L, isNightlyBuild = false))
    }

    @Test
    fun isAutoCheckDue_returnsFalseWhenAutoCheckDisabledOrBackingOff() {
        val disabled = UpdateSettings(autoCheckEnabled = false, lastAutoCheckAtMs = 0L)
        assertFalse(disabled.isAutoCheckDue(nowMs = 10_000L, isNightlyBuild = false))

        val backingOff = UpdateSettings(
            autoCheckEnabled = true,
            lastAutoCheckAtMs = 0L,
            autoCheckBackoffUntilMs = 20_000L,
        )
        assertFalse(backingOff.isAutoCheckDue(nowMs = 10_000L, isNightlyBuild = false))
        assertEquals(20_000L, backingOff.nextAutoCheckAtMs(nowMs = 10_000L, isNightlyBuild = false))
        assertTrue(backingOff.isAutoCheckDue(nowMs = 20_000L, isNightlyBuild = false))
    }

    @Test
    fun isAutoCheckDue_respectsChannelCooldowns() {
        val lastCheck = 1_000_000L
        val stable = UpdateSettings(channel = UpdateChannel.STABLE, lastAutoCheckAtMs = lastCheck)
        assertFalse(stable.isAutoCheckDue(lastCheck + UpdateSettings.STABLE_CHECK_COOLDOWN_MS - 1L, false))
        assertTrue(stable.isAutoCheckDue(lastCheck + UpdateSettings.STABLE_CHECK_COOLDOWN_MS, false))

        val preview = UpdateSettings(channel = UpdateChannel.PREVIEW, lastAutoCheckAtMs = lastCheck)
        assertFalse(preview.isAutoCheckDue(lastCheck + UpdateSettings.PREVIEW_CHECK_COOLDOWN_MS - 1L, false))
        assertTrue(preview.isAutoCheckDue(lastCheck + UpdateSettings.PREVIEW_CHECK_COOLDOWN_MS, false))
    }

    @Test
    fun isAutoCheckDue_nightlyAlignsWithDailyReleaseSlot() {
        val lastCheck = java.time.Instant.parse("2026-12-25T20:00:00Z").toEpochMilli()
        val slotMs = java.time.Instant.parse("2026-12-26T19:30:00Z").toEpochMilli()
        val settings = UpdateSettings(
            channel = UpdateChannel.NIGHTLY,
            lastAutoCheckAtMs = lastCheck,
        )
        assertEquals(slotMs, UpdateSettings.nightlyReleaseSlotAtOrBefore(slotMs + 60_000L))
        assertFalse(settings.isAutoCheckDue(slotMs - 1L, isNightlyBuild = false))
        assertTrue(settings.isAutoCheckDue(slotMs, isNightlyBuild = false))
        assertEquals(slotMs, settings.nextAutoCheckAtMs(lastCheck + 60_000L, isNightlyBuild = false))
    }

    @Test
    fun isAutoCheckDue_recoversWhenSystemClockMovesBackward() {
        val settings = UpdateSettings(
            autoCheckEnabled = true,
            lastAutoCheckAtMs = 5_000_000L,
        )
        assertTrue(settings.isAutoCheckDue(nowMs = 1_000_000L, isNightlyBuild = false))
    }

    @Test
    fun isReleaseSkipped_matchesExactNonBlankKey() {
        val settings = UpdateSettings(skippedReleaseKey = "v0.2.0")
        assertTrue(settings.isReleaseSkipped("v0.2.0"))
        assertFalse(settings.isReleaseSkipped("v0.3.0"))
        assertFalse(UpdateSettings(skippedReleaseKey = null).isReleaseSkipped("v0.2.0"))
    }
}
