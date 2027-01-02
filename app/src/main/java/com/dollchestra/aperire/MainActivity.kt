package com.dollchestra.aperire

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.Window
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.preferences.AppLanguageStore
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.transfer.TransferForegroundService
import com.dollchestra.aperire.data.tts.TtsPlaybackService
import com.dollchestra.aperire.ui.navigation.AperireNavigation
import com.dollchestra.aperire.ui.navigation.ExternalBookRequest
import com.dollchestra.aperire.ui.navigation.ExternalUrlRequest
import com.dollchestra.aperire.ui.navigation.OpenReaderBookRequest
import com.dollchestra.aperire.ui.navigation.extractExternalBookRequest
import com.dollchestra.aperire.ui.navigation.extractExternalUrlRequest
import com.dollchestra.aperire.ui.reader.HardwareKeyManager
import com.dollchestra.aperire.ui.reader.LocalReaderKeyDispatcher
import com.dollchestra.aperire.ui.reader.LocalVolumeKeyDispatcher
import com.dollchestra.aperire.ui.reader.VolumeKeyManager
import com.dollchestra.aperire.ui.reader.engine.ReaderEngineWarmup
import com.dollchestra.aperire.ui.reader.resolveColors
import com.dollchestra.aperire.ui.settings.applyCompatSplashIconOverlay
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.kit.LocalPredictiveBackEnabled
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dollchestra.aperire.ui.designsystem.theme.LocalHapticFeedbackEnabled
import com.dollchestra.aperire.ui.designsystem.theme.gatedHapticFeedback
import com.dollchestra.aperire.ui.designsystem.theme.LocalThemeRevealController
import com.dollchestra.aperire.ui.designsystem.theme.ThemeRevealHost
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.rememberThemeRevealController

/** 指示冷启动系统 Splash 退场动画是否已完成；默认 true 以确保预览与测试环境无需宿主注入。 */
val LocalStartupSplashCleared = compositionLocalOf { true }

class MainActivity : ComponentActivity() {

    private val volumeKeyManager = VolumeKeyManager()
    private val hardwareKeyManager = HardwareKeyManager()
    private var isSplashCleared by mutableStateOf(false)
    private var openTransfersTrigger by mutableIntStateOf(0)
    private var pendingOpenReaderBookRequest by mutableStateOf<OpenReaderBookRequest?>(null)
    private var nextOpenReaderBookRequestId = 0L
    private var pendingExternalBookRequest by mutableStateOf<ExternalBookRequest?>(null)
    private var nextExternalBookRequestId = 0L
    private var pendingExternalUrlRequest by mutableStateOf<ExternalUrlRequest?>(null)
    private var nextExternalUrlRequestId = 0L
    private var splashWatchdog: Runnable? = null
    private var startupResumeWatchdog: Runnable? = null
    private var originalWindowCallback: Window.Callback? = null
    private var wrappedWindowCallback: Window.Callback? = null
    @Volatile
    private var isStartupResumeReady: Boolean = true

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageStore.wrapContext(newBase))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(TransferForegroundService.EXTRA_OPEN_TRANSFERS, false) == true) {
            intent.removeExtra(TransferForegroundService.EXTRA_OPEN_TRANSFERS)
            openTransfersTrigger += 1
        }
        val openTtsBookId = intent?.getLongExtra(TtsPlaybackService.EXTRA_OPEN_TTS_BOOK_ID, -1L) ?: -1L
        if (openTtsBookId > 0L) {
            intent?.removeExtra(TtsPlaybackService.EXTRA_OPEN_TTS_BOOK_ID)
            nextOpenReaderBookRequestId += 1L
            pendingOpenReaderBookRequest = OpenReaderBookRequest(
                id = nextOpenReaderBookRequestId,
                bookId = openTtsBookId,
            )
        }
        val externalRequest = extractExternalBookRequest(
            intent = intent,
            context = this,
            requestId = nextExternalBookRequestId + 1L,
        )
        if (externalRequest != null) {
            nextExternalBookRequestId = externalRequest.id
            pendingExternalBookRequest = externalRequest
        } else {
            val externalUrl = extractExternalUrlRequest(
                intent = intent,
                requestId = nextExternalUrlRequestId + 1L,
            )
            if (externalUrl != null) {
                nextExternalUrlRequestId = externalUrl.id
                pendingExternalUrlRequest = externalUrl
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return volumeKeyManager.handleKeyEvent(keyCode, isDown = true) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        return volumeKeyManager.handleKeyEvent(keyCode, isDown = false) || super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyCompatSplashIconOverlay(
            theme = theme,
            store = AppDataRegistry.appIconSettingsStore(applicationContext),
        )
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        installWindowKeyInterceptor()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = AndroidColor.TRANSPARENT,
                darkScrim = AndroidColor.TRANSPARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        handleLaunchIntent(intent)

        val hasLaunchOverride = openTransfersTrigger != 0 ||
            pendingOpenReaderBookRequest != null ||
            pendingExternalBookRequest != null ||
            pendingExternalUrlRequest != null
        val startupResumeBookId = if (savedInstanceState == null && !hasLaunchOverride) {
            BookshelfSettingsStore.getStartupResumeReaderBookIdSync(applicationContext)
        } else {
            null
        }

        if (startupResumeBookId != null) {
            val systemIsDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val initialAppearance = AppearanceSettingsStore.getInitialSettingsSync(applicationContext)
            val initialReadingColors = ReadingSettingsStore.getInitialSettingsSync(applicationContext)
                .resolveColors(
                    context = applicationContext,
                    appearanceSettings = initialAppearance,
                    isSystemInDark = systemIsDark,
                )
            window.setBackgroundDrawable(initialReadingColors.background.toArgb().toDrawable())
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                hide(WindowInsetsCompat.Type.systemBars())
                val lightIcons = !initialReadingColors.isDark
                isAppearanceLightStatusBars = lightIcons
                isAppearanceLightNavigationBars = lightIcons
            }
            isStartupResumeReady = false
            splashScreen.setKeepOnScreenCondition { !isStartupResumeReady }
        }

        isSplashCleared = savedInstanceState != null
        if (savedInstanceState == null) {
            splashScreen.setOnExitAnimationListener { splashScreenViewProvider ->
                cancelSplashWatchdog()
                isSplashCleared = false
                splashScreenViewProvider.view.animate()
                    .alpha(0f)
                    .setDuration(SPLASH_EXIT_FADE_MS)
                    .withEndAction {
                        splashScreenViewProvider.remove()
                        isSplashCleared = true
                    }
                    .start()
            }
        }

        val appearanceStore = AppDataRegistry.appearanceSettingsStore(applicationContext)
        val interactionStore = AppDataRegistry.interactionSettingsStore(applicationContext)

        setContent {
            val appearanceSettings by appearanceStore.settingsState.collectAsState()
            val hapticFeedbackEnabled by interactionStore.hapticFeedbackEnabled.collectAsState()
            val predictiveBackEnabled by interactionStore.predictiveBackEnabled.collectAsState()
            var isReaderFullscreen by remember { mutableStateOf(startupResumeBookId != null) }
            val themeRevealController = rememberThemeRevealController()

            CompositionLocalProvider(
                LocalThemeRevealController provides themeRevealController,
            ) {
                ThemeRevealHost(controller = themeRevealController) {
                    AperireTheme(appearanceSettings = appearanceSettings) {
                        val isDark = appearanceSettings.isDark(isSystemInDarkTheme())
                        val windowBackgroundColor = MaterialTheme.colorScheme.canvasContainer

                        DisposableEffect(isDark, isReaderFullscreen) {
                            if (!isReaderFullscreen) {
                                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                                val lightIcons = !isDark
                                insetsController.isAppearanceLightStatusBars = lightIcons
                                insetsController.isAppearanceLightNavigationBars = lightIcons
                            }
                            onDispose {}
                        }

                        DisposableEffect(windowBackgroundColor, isReaderFullscreen) {
                            if (!isReaderFullscreen) {
                                window.setBackgroundDrawable(windowBackgroundColor.toArgb().toDrawable())
                            }
                            onDispose {}
                        }

                        CompositionLocalProvider(
                            LocalHapticFeedbackEnabled provides hapticFeedbackEnabled,
                            LocalHapticFeedback provides gatedHapticFeedback(hapticFeedbackEnabled),
                            LocalPredictiveBackEnabled provides predictiveBackEnabled,
                            LocalVolumeKeyDispatcher provides volumeKeyManager,
                            LocalReaderKeyDispatcher provides hardwareKeyManager,
                            LocalStartupSplashCleared provides isSplashCleared,
                        ) {
                            AperireNavigation(
                                appearanceSettings = appearanceSettings,
                                startupResumeBookId = startupResumeBookId,
                                openTransfersTrigger = openTransfersTrigger,
                                pendingOpenReaderBookRequest = pendingOpenReaderBookRequest,
                                onConsumeOpenReaderBookRequest = { consumedId ->
                                    if (pendingOpenReaderBookRequest?.id == consumedId) {
                                        pendingOpenReaderBookRequest = null
                                    }
                                },
                                pendingExternalBookRequest = pendingExternalBookRequest,
                                onConsumeExternalBookRequest = { consumedId ->
                                    if (pendingExternalBookRequest?.id == consumedId) {
                                        pendingExternalBookRequest = null
                                    }
                                },
                                pendingExternalUrlRequest = pendingExternalUrlRequest,
                                onConsumeExternalUrlRequest = { consumedId ->
                                    if (pendingExternalUrlRequest?.id == consumedId) {
                                        pendingExternalUrlRequest = null
                                    }
                                },
                                onReaderFullscreenChanged = { active -> isReaderFullscreen = active },
                                onStartupResumeReady = ::markStartupResumeReady,
                            )
                        }
                    }
                }
            }
        }

        if (startupResumeBookId != null && !isStartupResumeReady) {
            val resumeWatchdog = Runnable {
                startupResumeWatchdog = null
                markStartupResumeReady()
            }
            startupResumeWatchdog = resumeWatchdog
            window.decorView.postDelayed(resumeWatchdog, STARTUP_RESUME_SPLASH_TIMEOUT_MS)
        }

        if (savedInstanceState == null && !isSplashCleared) {
            val watchdog = Runnable {
                splashWatchdog = null
                isSplashCleared = true
            }
            splashWatchdog = watchdog
            val delayMs = if (startupResumeBookId != null) {
                STARTUP_RESUME_SPLASH_TIMEOUT_MS + SPLASH_EXIT_WATCHDOG_MS
            } else {
                SPLASH_EXIT_WATCHDOG_MS
            }
            window.decorView.postDelayed(watchdog, delayMs)
        }

        AppWarmupCoordinator.schedulePostFirstFrameWarmup(this)
    }

    override fun onDestroy() {
        cancelSplashWatchdog()
        cancelStartupResumeWatchdog()
        val wrapped = wrappedWindowCallback
        val original = originalWindowCallback
        if (wrapped != null && original != null && window?.callback === wrapped) {
            window.callback = original
        }
        wrappedWindowCallback = null
        originalWindowCallback = null
        super.onDestroy()
    }

    private fun installWindowKeyInterceptor() {
        val currentWindow = window ?: return
        val original = currentWindow.callback ?: return
        val wrapped = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (currentFocus !is EditText && hardwareKeyManager.dispatchKeyEvent(event)) {
                    onUserInteraction()
                    return true
                }
                return original.dispatchKeyEvent(event)
            }
        }
        originalWindowCallback = original
        wrappedWindowCallback = wrapped
        currentWindow.callback = wrapped
    }

    private fun markStartupResumeReady() {
        cancelStartupResumeWatchdog()
        isStartupResumeReady = true
    }

    private fun cancelSplashWatchdog() {
        splashWatchdog?.let { window?.decorView?.removeCallbacks(it) }
        splashWatchdog = null
    }

    private fun cancelStartupResumeWatchdog() {
        startupResumeWatchdog?.let { window?.decorView?.removeCallbacks(it) }
        startupResumeWatchdog = null
    }

    private companion object {
        const val SPLASH_EXIT_FADE_MS = 120L
        const val SPLASH_EXIT_WATCHDOG_MS = 350L
        const val STARTUP_RESUME_SPLASH_TIMEOUT_MS = 1_000L
    }

    override fun onStart() {
        super.onStart()
        ReaderEngineWarmup.onAppForeground()
        AppWarmupCoordinator.onForeground(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        ReaderEngineWarmup.onAppBackground()
        if (!isChangingConfigurations) {
            AppWarmupCoordinator.onBackground(applicationContext)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ReaderEngineWarmup.trimMemory(level)
        AppDataRegistry.bookRepository(applicationContext).trimMemory(level)
    }
}
