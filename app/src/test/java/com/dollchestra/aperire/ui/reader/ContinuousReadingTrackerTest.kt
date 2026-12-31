package com.dollchestra.aperire.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousReadingTrackerTest {

    private val minMs = ContinuousReadingTracker.DEFAULT_MIN_CONTINUOUS_MS

    @Test
    fun `no commit before continuous window elapses`() {
        val tracker = ContinuousReadingTracker()

        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs - 1,
                chapterIndex = 1,
                charOffset = 100,
                chapterProgress = 0.5f,
                progressPercent = 0.2f
            )
        )
        assertEquals(0, tracker.readChapterIndex)
        assertEquals(0f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `commit after continuous window elapses`() {
        val tracker = ContinuousReadingTracker()

        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 1,
                charOffset = 100,
                chapterProgress = 0.5f,
                progressPercent = 0.2f
            )
        )
        assertEquals(1, tracker.readChapterIndex)
        assertEquals(100, tracker.readCharOffset)
        assertEquals(0.5f, tracker.readChapterProgress, 0.0001f)
        assertEquals(0.2f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `null continuous window never commits`() {
        val tracker = ContinuousReadingTracker()
        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 1,
                charOffset = 100,
                chapterProgress = 0.5f,
                progressPercent = 0.2f
            )
        )

        assertFalse(tracker.isContinuousReadingQualified(continuousWindowStartedAt = null, now = minMs * 2))
        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = null,
                now = minMs * 2,
                chapterIndex = 200,
                charOffset = 0,
                chapterProgress = 0f,
                progressPercent = 0.9f
            )
        )
        assertEquals(1, tracker.readChapterIndex)
    }

    @Test
    fun `restarting continuous window start delays commit until new threshold elapses`() {
        val tracker = ContinuousReadingTracker()
        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 1,
                charOffset = 100,
                chapterProgress = 0.5f,
                progressPercent = 0.2f
            )
        )

        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = minMs,
                now = minMs + 1_000,
                chapterIndex = 200,
                charOffset = 0,
                chapterProgress = 0f,
                progressPercent = 0.9f
            )
        )
        assertEquals(1, tracker.readChapterIndex)

        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = minMs,
                now = minMs * 2,
                chapterIndex = 200,
                charOffset = 500,
                chapterProgress = 0.1f,
                progressPercent = 0.9f
            )
        )
        assertEquals(200, tracker.readChapterIndex)
    }

    @Test
    fun `backward reading never regresses read position`() {
        val tracker = ContinuousReadingTracker()
        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 5,
                charOffset = 300,
                chapterProgress = 0.6f,
                progressPercent = 0.5f
            )
        )

        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs + 1_000,
                chapterIndex = 2,
                charOffset = 50,
                chapterProgress = 0.1f,
                progressPercent = 0.2f
            )
        )
        assertEquals(5, tracker.readChapterIndex)
        assertEquals(0.5f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `restore keeps persisted read position as baseline`() {
        val tracker = ContinuousReadingTracker()
        tracker.restore(chapterIndex = 12, charOffset = 800, chapterProgress = 0.4f, progressPercent = 0.35f)

        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 3,
                charOffset = 10,
                chapterProgress = 0.05f,
                progressPercent = 0.1f
            )
        )
        assertEquals(12, tracker.readChapterIndex)
        assertEquals(0.35f, tracker.readProgressPercent, 0.0001f)

        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 13,
                charOffset = 20,
                chapterProgress = 0.1f,
                progressPercent = 0.4f
            )
        )
        assertEquals(13, tracker.readChapterIndex)
    }

    @Test
    fun `nan progress never commits`() {
        val tracker = ContinuousReadingTracker()

        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = 0L,
                now = minMs,
                chapterIndex = 1,
                charOffset = 100,
                chapterProgress = 0.5f,
                progressPercent = Float.NaN
            )
        )
        assertEquals(0, tracker.readChapterIndex)
        assertEquals(0f, tracker.readProgressPercent, 0.0001f)
    }

    @Test
    fun `bypassContinuousWindow commits completion immediately and preserves initial completedAt`() {
        val tracker = ContinuousReadingTracker()

        assertTrue(
            tracker.tryCommit(
                continuousWindowStartedAt = 10_000L,
                now = 12_000L,
                chapterIndex = 8,
                charOffset = 0,
                chapterProgress = 1f,
                progressPercent = 1f,
                bypassContinuousWindow = true
            )
        )
        assertEquals(1f, tracker.readProgressPercent, 0.0001f)
        assertEquals(12_000L, tracker.completedAt)

        assertFalse(
            tracker.tryCommit(
                continuousWindowStartedAt = 10_000L,
                now = 99_000L,
                chapterIndex = 8,
                charOffset = 0,
                chapterProgress = 1f,
                progressPercent = 1f,
                bypassContinuousWindow = true
            )
        )
        assertEquals(12_000L, tracker.completedAt)
    }
}
