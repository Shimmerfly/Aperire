package com.dollchestra.aperire.data.diagnostics

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiagnosticLogManagerTest {

    private lateinit var tempDir: File
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "diag_test_${System.nanoTime()}").apply { mkdirs() }
        DiagnosticLogManager.resetForTest(tempDir)
    }

    @After
    fun tearDown() {
        DiagnosticLogManager.resetForTest(null)
        tempDir.deleteRecursively()
    }

    @Test
    fun recordSync_filtersDebugUnlessVerboseEnabledAndSanitizesSecrets() {
        DiagnosticLogManager.recordSync(Log.DEBUG, "TestTag", "debug-should-skip")
        DiagnosticLogManager.recordSync(Log.WARN, "TestTag", "warn token=superSecretToken123")

        val initialPreview = DiagnosticLogManager.readPreviewContent(context)
        assertFalse(initialPreview.runtimeLogText.contains("debug-should-skip"))
        assertTrue(initialPreview.runtimeLogText.contains("warn token=[REDACTED]"))
        assertFalse(initialPreview.runtimeLogText.contains("superSecretToken123"))

        DiagnosticLogManager.verboseLoggingEnabled = true
        DiagnosticLogManager.recordSync(Log.DEBUG, "TestTag", "debug-visible-now")

        val verbosePreview = DiagnosticLogManager.readPreviewContent(context)
        assertTrue(verbosePreview.runtimeLogText.contains("debug-visible-now"))
    }

    @Test
    fun recordCrashAndBuildReport_includesSanitizedStackTraceAndClearsCleanly() {
        val crashFile = DiagnosticLogManager.recordCrashSync(
            threadName = "main",
            throwable = IllegalStateException("Sync failed for user@example.com"),
            context = context,
        )
        assertNotNull(crashFile)

        val summary = DiagnosticLogManager.readStorageSummary(context)
        assertEquals(1, summary.crashCount)
        assertTrue(summary.totalLogBytes > 0L)

        val report = DiagnosticLogManager.buildDiagnosticReport(
            context = context,
            bookCount = 12,
            verboseEnabled = false,
            webViewDebuggingEnabled = false,
            engineSummary = "poolWarmed=true, poolReady=true, renderCrashes=0",
        )
        assertTrue(report.contains("Library Books: 12"))
        assertTrue(report.contains("u***@example.com"))
        assertFalse(report.contains("user@example.com"))
        assertTrue(report.contains("IllegalStateException"))

        DiagnosticLogManager.clearAllLogs(context)
        val cleared = DiagnosticLogManager.readStorageSummary(context)
        assertEquals(0, cleared.crashCount)
        assertEquals(0L, cleared.totalLogBytes)
    }

    @Test
    fun pendingCrashReport_tracksPromptedStateAndClearsWithLogs() {
        assertNull(DiagnosticLogManager.readPendingCrashReport(context))

        val crashFile = DiagnosticLogManager.recordCrashSync(
            threadName = "main",
            throwable = IllegalStateException("Token token=secret123 failed for reader@example.com"),
            context = context,
        )
        assertNotNull(crashFile)

        val pending = DiagnosticLogManager.readPendingCrashReport(context)
        assertNotNull(pending)
        assertEquals(crashFile!!.name, pending!!.fileName)
        assertTrue(pending.headline.orEmpty().contains("IllegalStateException"))
        assertFalse(pending.headline.orEmpty().contains("secret123"))
        assertFalse(pending.headline.orEmpty().contains("reader@example.com"))

        DiagnosticLogManager.markCrashPrompted(pending.fileName, context)
        assertNull(DiagnosticLogManager.readPendingCrashReport(context))

        val newerCrash = File(File(tempDir, "crashes"), "crash_20991231_235959.txt").apply {
            writeText(
                """
                === Aperire Uncaught Exception ===
                Time: 2099-12-31 23:59:59.000
                Thread: main

                java.lang.NullPointerException: Missing chapter
                """.trimIndent(),
                Charsets.UTF_8,
            )
        }
        val newerPending = DiagnosticLogManager.readPendingCrashReport(context)
        assertNotNull(newerPending)
        assertEquals(newerCrash.name, newerPending!!.fileName)
        assertEquals("java.lang.NullPointerException: Missing chapter", newerPending.headline)

        DiagnosticLogManager.clearAllLogs(context)
        assertNull(DiagnosticLogManager.readPendingCrashReport(context))
    }

    @Test
    fun parseChromiumMajorVersion_handlesStandardAndMalformedStrings() {
        assertEquals(124, parseChromiumMajorVersion("124.0.6367.179"))
        assertEquals(95, parseChromiumMajorVersion("95.0.4638.74"))
        assertEquals(105, parseChromiumMajorVersion(" 105.0 "))
        assertNull(parseChromiumMajorVersion("unknown"))
        assertNull(parseChromiumMajorVersion(""))
        assertNull(parseChromiumMajorVersion(null))
        assertEquals(
            104,
            WebViewPackageSnapshot("com.google.android.webview", "104.0.5112.97").majorVersion,
        )
    }
}
