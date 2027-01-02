package com.dollchestra.aperire

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.Choreographer
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.parser.NativeCoreRuntime
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.InteractionSettingsStore
import com.dollchestra.aperire.data.preferences.OnboardingSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.ui.components.book.resolveBookThemeSeed
import com.dollchestra.aperire.ui.designsystem.theme.parseOptionalHexColor
import com.dollchestra.aperire.ui.designsystem.theme.warmupSeedPresetSwatches
import com.dollchestra.aperire.ui.reader.engine.BookAssetProvider
import com.dollchestra.aperire.ui.reader.engine.COVER_DECODE_MIN_HEIGHT
import com.dollchestra.aperire.ui.reader.engine.COVER_DECODE_MIN_WIDTH
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.settings.AppIconManager
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * 进程级分层预热编排器：
 * - Stage 0 (Application): 同步加载首屏偏好镜像，异步暖 Room、静态资产及冷启动直达书目。
 * - Stage 1 (首帧提交后): 揭幕落稳后调度常驻 WebView 池与最近阅读书目纯数据缓存预热。
 * - Stage 2 (设置/详情按需): 后台预热低频配置与书籍详情数据。
 */
object AppWarmupCoordinator {

    private val BACKGROUND_SCHEDULE_SYNC_DELAY = 1_500.milliseconds
    private val STARTUP_REVEAL_WARMUP_FALLBACK = 1_500.milliseconds
    private const val TAG = "AppWarmupCoordinator"

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val defaultScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val appWarmed = AtomicBoolean(false)
    private val firstFrameCommitted = AtomicBoolean(false)
    private val postFirstFrameObserversStarted = AtomicBoolean(false)
    private val pendingInitialForegroundSync = AtomicBoolean(false)
    private val schedulesSynced = AtomicBoolean(false)
    private val settingsHubWarmed = AtomicBoolean(false)
    private val recentBookWarmed = AtomicBoolean(false)
    private val startupRevealCompleted = AtomicBoolean(false)
    private val readerHandledStartup = AtomicBoolean(false)
    private val inFlightDetailPrewarms = ConcurrentHashMap<Long, Job>()

    @Volatile
    private var recentBookCandidateId: Long = 0L

    fun warmupApplication(context: Context) {
        if (!appWarmed.compareAndSet(false, true)) return
        val appContext = context.applicationContext

        // 非阻塞触发 SharedPreferences 底层异步读盘，抢占 Application 到首帧的间隔窗口。
        AppearanceSettingsStore.preloadSyncMirror(appContext)
        InteractionSettingsStore.preloadSyncMirror(appContext)
        BookshelfSettingsStore.preloadStartupMirror(appContext)
        OnboardingSettingsStore.preloadSyncMirror(appContext)

        ioScope.launch { NativeCoreRuntime.initialize(BuildConfig.DEBUG) }
        ioScope.launch { AppDatabase.getInstance(appContext) }
        ioScope.launch { AppDataRegistry.appearanceSettingsStore(appContext).warmup() }
        ioScope.launch { AppDataRegistry.bookshelfSettingsStore(appContext).warmup() }
        ioScope.launch {
            val startupResumeBookId = BookshelfSettingsStore.getStartupResumeReaderBookIdSync(appContext)
            if (startupResumeBookId != null) {
                recentBookWarmed.set(true)
                ReadingSettingsStore.preloadSyncMirror(appContext)
                ReaderEngineWarmup.warmupForImmediateReader(appContext)
                ReaderEngineWarmup.prewarmBookData(appContext, startupResumeBookId)
            }
        }
    }

    fun schedulePostFirstFrameWarmup(activity: Activity) {
        val appContext = activity.applicationContext
        val decorView = activity.window?.decorView
        if (decorView == null) {
            onFirstFrameCommitted(appContext)
            return
        }
        decorView.post {
            Choreographer.getInstance().postFrameCallback {
                onFirstFrameCommitted(appContext)
            }
        }
    }

    fun onForeground(context: Context) {
        val appContext = context.applicationContext
        if (startupRevealCompleted.get()) {
            ReaderEngineWarmup.ensurePoolWarmedOnIdle(appContext)
        }
        AppDataRegistry.appUpdateManager(appContext).onAppForeground()
        if (!firstFrameCommitted.get()) {
            pendingInitialForegroundSync.set(true)
            return
        }
        triggerForegroundAutoSync(appContext)
    }

    fun onBackground(context: Context) {
        val appContext = context.applicationContext
        AppDataRegistry.appUpdateManager(appContext).onAppBackground()
        ioScope.launch {
            runCatching {
                AppIconManager(appContext).syncIfNeeded(
                    store = AppDataRegistry.appIconSettingsStore(appContext),
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to sync holiday app icon on background", error)
            }
        }
    }

    fun onStartupRevealCompleted(context: Context) {
        val appContext = context.applicationContext
        if (!startupRevealCompleted.compareAndSet(false, true)) return
        ReaderEngineWarmup.warmupOnIdle(appContext)
        val recentId = recentBookCandidateId
        if (recentId > 0L && recentBookWarmed.compareAndSet(false, true)) {
            ReaderEngineWarmup.prewarmBookData(appContext, recentId)
        }
    }

    fun markStartupRevealHandledByReader() {
        readerHandledStartup.set(true)
        startupRevealCompleted.set(true)
    }

    fun warmupSettingsHub(context: Context) {
        if (!settingsHubWarmed.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        ioScope.launch { AppDataRegistry.appLanguageStore(appContext).warmup() }
        ioScope.launch { AppDataRegistry.bookManagementSettingsStore(appContext).warmup() }
        ioScope.launch { AppDataRegistry.localBackupSettingsStore(appContext).warmup() }
        defaultScope.launch {
            val appearance = AppDataRegistry.appearanceSettingsStore(appContext).settingsState.value.normalized()
            warmupSeedPresetSwatches(
                style = appearance.paletteStyle,
                specVersion = appearance.specVersion,
                contrastLevel = appearance.contrastLevel,
                tertiarySeedColor = parseOptionalHexColor(appearance.tertiarySeedColorHex),
            )
        }
    }

    fun prewarmRecentBookMetadataOnce(context: Context, bookId: Long) {
        if (bookId <= 0L) return
        recentBookCandidateId = bookId
        if (startupRevealCompleted.get() && !readerHandledStartup.get() && recentBookWarmed.compareAndSet(false, true)) {
            ReaderEngineWarmup.prewarmBookData(context.applicationContext, bookId)
        }
    }

    fun prewarmBookDetail(context: Context, bookId: Long) {
        if (bookId <= 0L || inFlightDetailPrewarms[bookId]?.isActive == true) return
        val appContext = context.applicationContext
        val job = ioScope.launch {
            runCatching {
                val repository = AppDataRegistry.bookRepository(appContext)
                val libraryService = AppDataRegistry.bookLibraryService(appContext)
                coroutineScope {
                    val metadataJob = launch { libraryService.ensureBookMetadata(bookId) }
                    val chaptersJob = launch { repository.getChapters(bookId) }
                    launch { repository.getProgress(bookId) }
                    launch {
                        val metrics = appContext.resources.displayMetrics
                        repository.loadCoverBitmaps(
                            bookId = bookId,
                            reqWidth = metrics.widthPixels.coerceAtLeast(COVER_DECODE_MIN_WIDTH),
                            reqHeight = metrics.heightPixels.coerceAtLeast(COVER_DECODE_MIN_HEIGHT),
                        )
                    }
                    if (AppDataRegistry.appearanceSettingsStore(appContext).settingsState.value.bookDynamicColor) {
                        launch {
                            val book = repository.getBook(bookId)
                            if (book != null && book.validCoverColorProfile() == null) {
                                resolveBookThemeSeed(appContext, book)
                            }
                        }
                    }
                    launch {
                        metadataJob.join()
                        chaptersJob.join()
                        libraryService.ensureBookIllustrations(bookId)
                    }
                }
            }
        }
        inFlightDetailPrewarms[bookId] = job
        job.invokeOnCompletion { inFlightDetailPrewarms.remove(bookId, job) }
    }

    private fun onFirstFrameCommitted(appContext: Context) {
        firstFrameCommitted.set(true)
        startPostFirstFrameObservers(appContext)
        AppDataRegistry.appUpdateManager(appContext).onAppForeground()

        if (!readerHandledStartup.get()) {
            if (startupRevealCompleted.get()) {
                ReaderEngineWarmup.warmupOnIdle(appContext)
            } else {
                ioScope.launch {
                    delay(STARTUP_REVEAL_WARMUP_FALLBACK)
                    onStartupRevealCompleted(appContext)
                }
            }
        }

        if (schedulesSynced.compareAndSet(false, true)) {
            ioScope.launch {
                delay(BACKGROUND_SCHEDULE_SYNC_DELAY)
                if (pendingInitialForegroundSync.compareAndSet(true, false)) {
                    triggerForegroundAutoSync(appContext)
                }
                runCatching { AppDataRegistry.cloudAutoSyncManager(appContext).syncWorkSchedule() }
                runCatching { AppDataRegistry.localAutoBackupManager(appContext).syncWorkSchedule() }
            }
        } else if (pendingInitialForegroundSync.compareAndSet(true, false)) {
            triggerForegroundAutoSync(appContext)
        }
    }

    private fun startPostFirstFrameObservers(appContext: Context) {
        if (!postFirstFrameObserversStarted.compareAndSet(false, true)) return
        ioScope.launch {
            val developerStore = AppDataRegistry.developerSettingsStore(appContext)
            developerStore.warmup()
            developerStore.settingsFlow.collect { devSettings ->
                val effectiveConfig = devSettings.effectiveMemoryConfig
                DiagnosticLogManager.verboseLoggingEnabled = devSettings.verboseLoggingEnabled
                BookAssetProvider.memoryConfig = effectiveConfig
                ReaderEngineWarmup.setMemoryPolicy(appContext, devSettings.readerMemoryPolicy, effectiveConfig)
                ReaderEngineWarmup.applyWebViewDebugging(appContext, devSettings.webViewDebuggingEnabled)
            }
        }
        ioScope.launch {
            val readingStore = AppDataRegistry.readingSettingsStore(appContext)
            readingStore.warmup()
            ReaderEngineWarmup.warmupStaticAssets(appContext)
            readingStore.settingsFlow.drop(1).collect {
                ReaderEngineWarmup.syncSettingsToPooledShell(appContext)
            }
        }
    }

    private fun triggerForegroundAutoSync(appContext: Context) {
        ioScope.launch {
            val syncSettings = runCatching {
                AppDataRegistry.syncSettingsStore(appContext).settingsFlow.first()
            }.getOrNull() ?: return@launch
            if (!syncSettings.autoSyncEnabled || !syncSettings.autoSyncOnAppStart) return@launch
            if (!syncSettings.autoSyncScope.hasAnySelected) return@launch
            AppDataRegistry.cloudAutoSyncManager(appContext).requestPullOnForeground(syncSettings)
        }
    }
}
