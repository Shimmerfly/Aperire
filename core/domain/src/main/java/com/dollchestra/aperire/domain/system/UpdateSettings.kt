package com.dollchestra.aperire.domain.system

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

data class UpdateSettings(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoCheckEnabled: Boolean = true,
    val lastAutoCheckAtMs: Long = 0L,
    val skippedReleaseKey: String? = null,
    val autoCheckBackoffUntilMs: Long = 0L,
    val autoCheckFailureCount: Int = 0,
) {
    fun effectiveChannel(isNightlyBuild: Boolean): UpdateChannel =
        if (isNightlyBuild) UpdateChannel.NIGHTLY else channel

    fun isAutoCheckDue(nowMs: Long, isNightlyBuild: Boolean): Boolean {
        if (!autoCheckEnabled) return false
        if (nowMs < autoCheckBackoffUntilMs) return false
        if (lastAutoCheckAtMs <= 0L || nowMs < lastAutoCheckAtMs) return true
        return nextScheduledCheckAtMs(nowMs, isNightlyBuild) <= nowMs
    }

    fun nextAutoCheckAtMs(nowMs: Long, isNightlyBuild: Boolean): Long {
        if (!autoCheckEnabled) return Long.MAX_VALUE
        if (nowMs < autoCheckBackoffUntilMs) return autoCheckBackoffUntilMs
        if (lastAutoCheckAtMs <= 0L || nowMs < lastAutoCheckAtMs) return nowMs
        return nextScheduledCheckAtMs(nowMs, isNightlyBuild).coerceAtLeast(nowMs)
    }

    fun isReleaseSkipped(releaseKey: String): Boolean =
        !skippedReleaseKey.isNullOrBlank() && skippedReleaseKey == releaseKey

    private fun nextScheduledCheckAtMs(nowMs: Long, isNightlyBuild: Boolean): Long {
        val channel = effectiveChannel(isNightlyBuild)
        val intervalAt = lastAutoCheckAtMs + channel.checkCooldownMs
        if (channel != UpdateChannel.NIGHTLY) return intervalAt
        val slotAtOrBeforeNow = nightlyReleaseSlotAtOrBefore(nowMs)
        return if (lastAutoCheckAtMs < slotAtOrBeforeNow) {
            slotAtOrBeforeNow
        } else {
            nextNightlySlotAfter(slotAtOrBeforeNow)
        }
    }

    companion object {
        val STABLE_CHECK_COOLDOWN_MS: Long = Duration.ofHours(6).toMillis()
        val PREVIEW_CHECK_COOLDOWN_MS: Long = Duration.ofHours(4).toMillis()

        // nightly.yml cron is 18:17 UTC (02:17 UTC+8); 19:30 UTC leaves margin for CI build & publish.
        private const val NIGHTLY_SLOT_UTC_MINUTES = 19 * 60 + 30
        private const val DAY_MS = 24L * 60L * 60L * 1_000L

        internal fun nightlyReleaseSlotAtOrBefore(nowMs: Long): Long {
            val todaySlot = nightlySlotOfDay(nowMs)
            return if (todaySlot <= nowMs) todaySlot else todaySlot - DAY_MS
        }

        private fun nextNightlySlotAfter(slotMs: Long): Long = slotMs + DAY_MS

        private fun nightlySlotOfDay(epochMs: Long): Long {
            val date = Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC).toLocalDate()
            return date.atTime(0, 0)
                .plusMinutes(NIGHTLY_SLOT_UTC_MINUTES.toLong())
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli()
        }
    }
}

val UpdateChannel.checkCooldownMs: Long
    get() = when (this) {
        UpdateChannel.STABLE -> UpdateSettings.STABLE_CHECK_COOLDOWN_MS
        UpdateChannel.PREVIEW -> UpdateSettings.PREVIEW_CHECK_COOLDOWN_MS
        UpdateChannel.NIGHTLY -> Duration.ofDays(1).toMillis()
    }
