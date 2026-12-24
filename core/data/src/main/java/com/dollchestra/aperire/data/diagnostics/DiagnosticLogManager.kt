package com.dollchestra.aperire.data.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.webkit.WebView
import androidx.annotation.RequiresApi
import androidx.core.content.pm.PackageInfoCompat
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.system.DiagnosticLogSanitizer
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class DiagnosticStorageSummary(
    val totalLogBytes: Long,
    val crashCount: Int,
    val hasRuntimeLog: Boolean,
)

data class DiagnosticPreviewContent(
    val latestCrashFileName: String?,
    val latestCrashText: String,
    val runtimeLogText: String,
    val exitHistoryText: String,
)

data class PendingCrashReport(
    val fileName: String,
    val headline: String?,
    val content: String,
)

data class WebViewPackageSnapshot(
    val packageName: String,
    val versionName: String,
) {
    val majorVersion: Int?
        get() = parseChromiumMajorVersion(versionName)
}

const val MIN_RECOMMENDED_WEBVIEW_MAJOR = 105

fun parseChromiumMajorVersion(versionName: String?): Int? {
    val head = versionName?.trim()?.substringBefore('.') ?: return null
    return head.toIntOrNull()?.takeIf { it > 0 }
}

fun detectCurrentWebViewMajorVersion(): Int? =
    runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        ?.versionName
        ?.let(::parseChromiumMajorVersion)

data class DiagnosticEnvironmentSnapshot(
    val appVersionName: String,
    val appVersionCode: Long,
    val buildType: String,
    val packageName: String,
    val androidVersion: String,
    val apiLevel: Int,
    val deviceModel: String,
    val supportedAbis: String,
    val localeTag: String,
    val webView: WebViewPackageSnapshot?,
)

/**
 * 进程级诊断日志与崩溃落盘管理器。
 *
 * - 运行日志保存在 `filesDir/diagnostics/runtime.log`（双文件轮转，单文件上限 512 KB）。
 * - 未捕获异常同步写入 `filesDir/diagnostics/crashes/`（保留最近 10 条），确保进程终止前落盘完成。
 * - 所有写入与导出内容均经 [DiagnosticLogSanitizer] 自动脱敏。
 */
object DiagnosticLogManager {

    private const val TAG = "DiagnosticLogManager"
    private const val DIAGNOSTICS_DIR = "diagnostics"
    private const val CRASHES_DIR = "crashes"
    private const val SHARED_DIAGNOSTICS_DIR = "shared_diagnostics"
    private const val LAST_PROMPTED_CRASH_FILE = ".last_prompted_crash"
    private const val CURRENT_LOG_FILE = "runtime.log"
    private const val ARCHIVE_LOG_FILE = "runtime.log.1"
    private const val MAX_LOG_FILE_BYTES = 512L * 1024L
    private const val MAX_RETAINED_CRASH_FILES = 10
    private const val MAX_PREVIEW_CHARS = 60_000
    private const val MAX_EXPORT_CRASH_FILES = 3
    private const val MAX_EXIT_INFO_COUNT = 5
    private const val MAX_CRASH_HEADLINE_CHARS = 120

    private val writeLock = Any()
    private val crashHandlerInstalled = AtomicBoolean(false)
    private val writeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "aperire-diag-log").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var diagnosticsRootOverride: File? = null

    @Volatile
    var verboseLoggingEnabled: Boolean = false

    fun initialize(context: Context) {
        appContext = context.applicationContext
        installCrashHandlerIfNeeded(context.applicationContext)
    }

    @androidx.annotation.VisibleForTesting
    fun resetForTest(rootDir: File? = null) {
        synchronized(writeLock) {
            diagnosticsRootOverride = rootDir
            verboseLoggingEnabled = false
        }
    }

    fun record(level: Int, tag: String, message: String, throwable: Throwable? = null) {
        val shouldPersist = level >= Log.WARN || verboseLoggingEnabled
        if (!shouldPersist) return
        val root = resolveDiagnosticsRoot() ?: return
        val timestamp = formatTimestamp(System.currentTimeMillis())
        val entry = formatLogLine(timestamp, level, tag, message, throwable)
        writeExecutor.execute {
            appendLogLineLocked(root, entry)
        }
    }

    /**
     * 供需要确保立即可见的测试或关键节点同步写入（避免后台队列竞态）。
     */
    @androidx.annotation.VisibleForTesting
    internal fun recordSync(level: Int, tag: String, message: String, throwable: Throwable? = null) {
        val shouldPersist = level >= Log.WARN || verboseLoggingEnabled
        if (!shouldPersist) return
        val root = resolveDiagnosticsRoot() ?: return
        val timestamp = formatTimestamp(System.currentTimeMillis())
        val entry = formatLogLine(timestamp, level, tag, message, throwable)
        appendLogLineLocked(root, entry)
    }

    fun recordCrashSync(threadName: String, throwable: Throwable, context: Context? = appContext): File? {
        val root = resolveDiagnosticsRoot(context) ?: return null
        val crashDir = File(root, CRASHES_DIR).apply { mkdirs() }
        val now = System.currentTimeMillis()
        val fileName = "crash_${formatFileTimestamp(now)}.txt"
        val crashFile = File(crashDir, fileName)
        val env = context?.let { collectEnvironment(it) }
        val stackTrace = stackTraceToString(throwable)
        val body = buildString {
            appendLine("=== Aperire Uncaught Exception ===")
            appendLine("Time: ${formatTimestamp(now)}")
            appendLine("Thread: $threadName")
            if (env != null) {
                appendLine("App: ${env.appVersionName} (${env.appVersionCode}) [${env.buildType}]")
                appendLine("Android: ${env.androidVersion} (API ${env.apiLevel}) | ${env.deviceModel}")
                env.webView?.let { appendLine("WebView: ${it.packageName} ${it.versionName}") }
            }
            appendLine()
            appendLine(DiagnosticLogSanitizer.sanitize(stackTrace))
        }
        synchronized(writeLock) {
            runCatching {
                crashFile.writeText(body, Charsets.UTF_8)
                pruneOldCrashFilesLocked(crashDir)
            }
        }
        return crashFile.takeIf { it.exists() }
    }

    fun readStorageSummary(context: Context? = appContext): DiagnosticStorageSummary {
        val root = resolveDiagnosticsRoot(context)
            ?: return DiagnosticStorageSummary(totalLogBytes = 0L, crashCount = 0, hasRuntimeLog = false)
        synchronized(writeLock) {
            val currentLog = File(root, CURRENT_LOG_FILE)
            val archiveLog = File(root, ARCHIVE_LOG_FILE)
            val crashFiles = listCrashFilesLocked(root)
            val totalBytes = (if (currentLog.exists()) currentLog.length() else 0L) +
                (if (archiveLog.exists()) archiveLog.length() else 0L) +
                crashFiles.sumOf { it.length() }
            return DiagnosticStorageSummary(
                totalLogBytes = totalBytes,
                crashCount = crashFiles.size,
                hasRuntimeLog = (currentLog.exists() && currentLog.length() > 0L) ||
                    (archiveLog.exists() && archiveLog.length() > 0L),
            )
        }
    }

    fun readPreviewContent(context: Context): DiagnosticPreviewContent {
        val root = resolveDiagnosticsRoot(context)
        var latestCrashName: String? = null
        var latestCrashBody = ""
        var runtimeBody = ""
        if (root != null) {
            synchronized(writeLock) {
                val latestCrash = listCrashFilesLocked(root).firstOrNull()
                if (latestCrash != null) {
                    latestCrashName = latestCrash.name
                    latestCrashBody = readTailText(latestCrash, MAX_PREVIEW_CHARS)
                }
                runtimeBody = readMergedRuntimeLogsLocked(root, MAX_PREVIEW_CHARS)
            }
        }
        val exitHistory = collectHistoricalProcessExitInfo(context)
        return DiagnosticPreviewContent(
            latestCrashFileName = latestCrashName,
            latestCrashText = latestCrashBody,
            runtimeLogText = runtimeBody,
            exitHistoryText = exitHistory,
        )
    }

    fun readPendingCrashReport(context: Context? = appContext): PendingCrashReport? {
        val root = resolveDiagnosticsRoot(context) ?: return null
        synchronized(writeLock) {
            val latestCrash = listCrashFilesLocked(root).firstOrNull() ?: return null
            val lastPrompted = runCatching {
                File(root, LAST_PROMPTED_CRASH_FILE)
                    .takeIf { it.isFile }
                    ?.readText(Charsets.UTF_8)
                    ?.trim()
            }.getOrNull()
            if (lastPrompted == latestCrash.name) return null
            val content = readTailText(latestCrash, MAX_PREVIEW_CHARS)
            if (content.isBlank()) return null
            return PendingCrashReport(
                fileName = latestCrash.name,
                headline = extractCrashHeadline(content),
                content = content,
            )
        }
    }

    fun markCrashPrompted(fileName: String, context: Context? = appContext) {
        val normalized = fileName.trim()
        if (normalized.isEmpty()) return
        val root = resolveDiagnosticsRoot(context) ?: return
        synchronized(writeLock) {
            runCatching {
                if (!root.exists()) root.mkdirs()
                File(root, LAST_PROMPTED_CRASH_FILE).writeText(normalized, Charsets.UTF_8)
            }.onFailure { error ->
                Log.w(TAG, "Failed to persist prompted crash marker", error)
            }
        }
    }

    fun extractCrashHeadline(crashText: String): String? {
        val lines = crashText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { line ->
                line.startsWith("===") ||
                    line.startsWith("Time:") ||
                    line.startsWith("Thread:") ||
                    line.startsWith("App:") ||
                    line.startsWith("Android:") ||
                    line.startsWith("WebView:")
            }
        val firstLine = lines.firstOrNull() ?: return null
        val sanitized = DiagnosticLogSanitizer.sanitize(firstLine)
            .replace(Regex("\\s+"), " ")
            .trim()
        if (sanitized.isEmpty()) return null
        return if (sanitized.length <= MAX_CRASH_HEADLINE_CHARS) {
            sanitized
        } else {
            sanitized.take(MAX_CRASH_HEADLINE_CHARS - 1).trimEnd() + "…"
        }
    }

    fun clearAllLogs(context: Context? = appContext) {
        val root = resolveDiagnosticsRoot(context) ?: return
        synchronized(writeLock) {
            File(root, CURRENT_LOG_FILE).delete()
            File(root, ARCHIVE_LOG_FILE).delete()
            File(root, LAST_PROMPTED_CRASH_FILE).delete()
            File(root, CRASHES_DIR).listFiles()?.forEach { it.delete() }
        }
        context?.cacheDir?.let { cache ->
            File(cache, SHARED_DIAGNOSTICS_DIR).listFiles()?.forEach { it.delete() }
        }
    }

    fun collectEnvironment(context: Context): DiagnosticEnvironmentSnapshot {
        val appCtx = context.applicationContext
        val packageInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.packageManager.getPackageInfo(
                    appCtx.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                appCtx.packageManager.getPackageInfo(appCtx.packageName, 0)
            }
        }.getOrNull()

        val webViewInfo = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()?.let { pkg ->
            WebViewPackageSnapshot(
                packageName = pkg.packageName,
                versionName = pkg.versionName.orEmpty().ifBlank { "unknown" },
            )
        }

        val model = buildString {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            val rawModel = Build.MODEL.orEmpty().trim()
            if (manufacturer.isNotEmpty() && !rawModel.startsWith(manufacturer, ignoreCase = true)) {
                append(manufacturer)
                append(' ')
            }
            append(rawModel.ifEmpty { "Unknown" })
        }

        val dataConfig = AppDataRegistry.config
        return DiagnosticEnvironmentSnapshot(
            appVersionName = packageInfo?.versionName ?: dataConfig.versionName,
            appVersionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
                ?: dataConfig.versionCode,
            buildType = dataConfig.buildType,
            packageName = appCtx.packageName,
            androidVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { "unknown" },
            apiLevel = Build.VERSION.SDK_INT,
            deviceModel = model,
            supportedAbis = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "unknown" },
            localeTag = Locale.getDefault().toLanguageTag(),
            webView = webViewInfo,
        )
    }

    fun formatEnvironmentSummary(
        env: DiagnosticEnvironmentSnapshot,
        bookCount: Int? = null,
        engineSummary: String? = null,
    ): String = buildString {
        appendLine("App: Aperire ${env.appVersionName} (${env.appVersionCode}) [${env.buildType}]")
        appendLine("Package: ${env.packageName}")
        appendLine("Android: ${env.androidVersion} (API ${env.apiLevel})")
        appendLine("Device: ${env.deviceModel} (${env.supportedAbis})")
        appendLine("Locale: ${env.localeTag}")
        val webViewText = env.webView?.let { "${it.packageName} ${it.versionName}" } ?: "Unavailable"
        appendLine("WebView: $webViewText")
        if (bookCount != null) appendLine("Library Books: $bookCount")
        if (!engineSummary.isNullOrBlank()) appendLine("Reader Engine: $engineSummary")
    }.trimEnd()

    fun buildDiagnosticReport(
        context: Context,
        bookCount: Int,
        verboseEnabled: Boolean,
        webViewDebuggingEnabled: Boolean,
        engineSummary: String,
    ): String {
        val env = collectEnvironment(context)
        val root = resolveDiagnosticsRoot(context)
        val now = formatTimestamp(System.currentTimeMillis())

        val crashEntries = mutableListOf<Pair<String, String>>()
        val remainingCrashNames = mutableListOf<String>()
        var runtimeLog = ""

        if (root != null) {
            synchronized(writeLock) {
                val crashFiles = listCrashFilesLocked(root)
                crashFiles.take(MAX_EXPORT_CRASH_FILES).forEach { file ->
                    crashEntries.add(file.name to readTailText(file, MAX_PREVIEW_CHARS))
                }
                crashFiles.drop(MAX_EXPORT_CRASH_FILES).forEach { file ->
                    remainingCrashNames.add(file.name)
                }
                runtimeLog = readMergedRuntimeLogsLocked(root, MAX_PREVIEW_CHARS * 4)
            }
        }

        val exitHistory = collectHistoricalProcessExitInfo(context)

        return buildString {
            appendLine("# Aperire Diagnostic Report")
            appendLine("Generated: $now")
            appendLine("Privacy: Credentials, tokens, emails, and external hostnames are automatically redacted.")
            appendLine()
            appendLine("## 1. Environment")
            appendLine(formatEnvironmentSummary(env, bookCount = bookCount, engineSummary = engineSummary))
            appendLine("Verbose Logging: $verboseEnabled")
            appendLine("WebView Remote Debugging: $webViewDebuggingEnabled")
            appendLine()
            appendLine("## 2. System Process Exit History")
            appendLine(exitHistory.ifBlank { "(No abnormal process exits recorded)" })
            appendLine()
            appendLine("## 3. Crash Reports (${crashEntries.size + remainingCrashNames.size})")
            if (crashEntries.isEmpty()) {
                appendLine("(No uncaught crashes recorded)")
            } else {
                crashEntries.forEach { (name, body) ->
                    appendLine("--- $name ---")
                    appendLine(body.trimEnd())
                    appendLine()
                }
                if (remainingCrashNames.isNotEmpty()) {
                    appendLine("Older crash files omitted: ${remainingCrashNames.joinToString(", ")}")
                }
            }
            appendLine()
            appendLine("## 4. Runtime Logs")
            appendLine(runtimeLog.ifBlank { "(No runtime logs recorded)" })
        }
    }

    fun writeSharedReportFile(context: Context, reportContent: String): File {
        val shareDir = File(context.cacheDir, SHARED_DIAGNOSTICS_DIR).apply { mkdirs() }
        shareDir.listFiles()?.forEach { it.delete() }
        val fileName = createReportFileName()
        return File(shareDir, fileName).apply {
            writeText(reportContent, Charsets.UTF_8)
        }
    }

    fun createReportFileName(nowMs: Long = System.currentTimeMillis()): String =
        "Aperire_Diagnostics_${formatFileTimestamp(nowMs)}.txt"

    private fun installCrashHandlerIfNeeded(context: Context) {
        if (!crashHandlerInstalled.compareAndSet(false, true)) return
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                recordCrashSync(thread.name, throwable, context)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun collectHistoricalProcessExitInfo(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        return collectHistoricalProcessExitInfoApi30(context)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun collectHistoricalProcessExitInfoApi30(context: Context): String {
        val activityManager = context.getSystemService(ActivityManager::class.java) ?: return ""
        val exitInfos = runCatching {
            activityManager.getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXIT_INFO_COUNT * 2)
        }.getOrNull().orEmpty()

        val abnormal = exitInfos.filter { info ->
            val isPackageUpdated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                info.reason == ApplicationExitInfo.REASON_PACKAGE_UPDATED
            info.reason != ApplicationExitInfo.REASON_EXIT_SELF &&
                info.reason != ApplicationExitInfo.REASON_USER_REQUESTED &&
                info.reason != ApplicationExitInfo.REASON_USER_STOPPED &&
                !isPackageUpdated
        }.take(MAX_EXIT_INFO_COUNT)

        if (abnormal.isEmpty()) return ""

        return buildString {
            abnormal.forEach { info ->
                val ts = formatTimestamp(info.timestamp)
                val reasonName = exitReasonName(info.reason)
                val desc = DiagnosticLogSanitizer.sanitize(info.description.orEmpty().ifBlank { "-" })
                appendLine(
                    "[$ts] reason=$reasonName(${info.reason}) status=${info.status} " +
                        "importance=${info.importance} pss=${info.pss}KB rss=${info.rss}KB desc=$desc",
                )
            }
        }.trimEnd()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun exitReasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "UNKNOWN"
    }

    private fun resolveDiagnosticsRoot(context: Context? = appContext): File? {
        diagnosticsRootOverride?.let { return it }
        val ctx = context?.applicationContext ?: return null
        return File(ctx.filesDir, DIAGNOSTICS_DIR)
    }

    private fun appendLogLineLocked(root: File, line: String) {
        synchronized(writeLock) {
            runCatching {
                if (!root.exists()) root.mkdirs()
                val current = File(root, CURRENT_LOG_FILE)
                if (current.exists() && current.length() + line.toByteArray(Charsets.UTF_8).size > MAX_LOG_FILE_BYTES) {
                    val archive = File(root, ARCHIVE_LOG_FILE)
                    if (archive.exists()) archive.delete()
                    current.renameTo(archive)
                }
                current.appendText(line, Charsets.UTF_8)
            }.onFailure { error ->
                Log.w(TAG, "Failed to persist diagnostic log line", error)
            }
        }
    }

    private fun listCrashFilesLocked(root: File): List<File> {
        val dir = File(root, CRASHES_DIR)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { file -> file.isFile && file.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            .orEmpty()
    }

    private fun pruneOldCrashFilesLocked(crashDir: File) {
        val files = crashDir.listFiles { file -> file.isFile && file.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            .orEmpty()
        files.drop(MAX_RETAINED_CRASH_FILES).forEach { it.delete() }
    }

    private fun readMergedRuntimeLogsLocked(root: File, maxChars: Int): String {
        val archive = File(root, ARCHIVE_LOG_FILE)
        val current = File(root, CURRENT_LOG_FILE)
        val combined = buildString {
            if (archive.exists()) append(archive.readText(Charsets.UTF_8))
            if (current.exists()) append(current.readText(Charsets.UTF_8))
        }
        return if (combined.length <= maxChars) {
            combined
        } else {
            "…(truncated older logs)…\n" + combined.takeLast(maxChars)
        }
    }

    private fun readTailText(file: File, maxChars: Int): String = runCatching {
        val text = file.readText(Charsets.UTF_8)
        if (text.length <= maxChars) text else text.take(maxChars) + "\n…(truncated)…"
    }.getOrDefault("")

    private fun formatLogLine(
        timestamp: String,
        level: Int,
        tag: String,
        message: String,
        throwable: Throwable?,
    ): String {
        val levelChar = when (level) {
            Log.VERBOSE -> 'V'
            Log.DEBUG -> 'D'
            Log.INFO -> 'I'
            Log.WARN -> 'W'
            Log.ERROR -> 'E'
            Log.ASSERT -> 'A'
            else -> '?'
        }
        val sanitizedMessage = DiagnosticLogSanitizer.sanitize(message)
        return buildString {
            append(timestamp)
            append(' ')
            append(levelChar)
            append('/')
            append(tag)
            append(": ")
            appendLine(sanitizedMessage)
            if (throwable != null) {
                appendLine(DiagnosticLogSanitizer.sanitize(stackTraceToString(throwable)).trimEnd())
            }
        }
    }

    private fun stackTraceToString(throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        return sw.toString()
    }

    private fun formatTimestamp(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(epochMs))

    private fun formatFileTimestamp(epochMs: Long): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(epochMs))
}

/**
 * 轻量统一日志入口：同步透传系统 Logcat，并按当前诊断策略将关键日志写入 [DiagnosticLogManager]。
 */
object AppLog {
    fun d(tag: String, message: String) {
        Log.d(tag, message)
        DiagnosticLogManager.record(Log.DEBUG, tag, message)
    }

    fun i(tag: String, message: String) {
        Log.i(tag, message)
        DiagnosticLogManager.record(Log.INFO, tag, message)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
        DiagnosticLogManager.record(Log.WARN, tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
        DiagnosticLogManager.record(Log.ERROR, tag, message, throwable)
    }
}
