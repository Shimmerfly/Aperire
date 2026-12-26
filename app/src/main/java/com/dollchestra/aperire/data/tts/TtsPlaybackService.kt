package com.dollchestra.aperire.data.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import com.dollchestra.aperire.MainActivity
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 语音朗读前台服务，承载系统 [MediaSession]、锁屏媒体通知栏控件及耳机断开防外放监听。
 */
class TtsPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: TtsPlaybackController
    private lateinit var notificationManager: NotificationManager
    private var mediaSession: MediaSession? = null
    private var stateObserverJob: Job? = null
    private var coverLoadJob: Job? = null
    private var cachedCoverPath: String? = null
    private var cachedCoverBitmap: Bitmap? = null
    private var isInForeground = false
    private var noisyReceiverRegistered = false

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                controller.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        controller = AppDataRegistry.ttsPlaybackController(applicationContext)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()
        initMediaSession()
        registerReceiver(
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        )
        noisyReceiverRegistered = true

        stateObserverJob = serviceScope.launch {
            controller.state
                .distinctUntilChangedBy { state ->
                    NotificationRenderKey(
                        isActive = state.isActive,
                        status = state.status,
                        bookId = state.bookId,
                        bookTitle = state.bookTitle,
                        bookCoverPath = state.bookCoverPath,
                        chapterTitle = state.chapterTitle,
                        segmentId = state.currentSegment?.id,
                        segmentText = state.currentSegment?.text,
                        speechRate = state.speechRate
                    )
                }
                .collect { state ->
                    if (!state.isActive) {
                        clearCoverCache()
                        dismissNotificationAndStop()
                    } else {
                        ensureCoverLoaded(state.bookCoverPath)
                        renderActiveState(state, promotedByFgsStart = false)
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PLAY_PAUSE -> controller.togglePlayPause()
            ACTION_PREV -> controller.skipPreviousSentence()
            ACTION_NEXT -> controller.skipNextSentence()
            ACTION_STOP -> controller.stop()
            else -> {
                val state = controller.state.value
                if (state.isActive) {
                    ensureCoverLoaded(state.bookCoverPath)
                    renderActiveState(state, promotedByFgsStart = true)
                } else {
                    dismissNotificationAndStop()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateObserverJob?.cancel()
        clearCoverCache()
        serviceScope.cancel()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
                .onFailure { Log.w(TAG, "Failed to unregister becoming-noisy receiver", it) }
            noisyReceiverRegistered = false
        }
        mediaSession?.let { session ->
            session.isActive = false
            session.release()
        }
        mediaSession = null
        isInForeground = false
        super.onDestroy()
    }

    private fun initMediaSession() {
        val session = MediaSession(this, MEDIA_SESSION_TAG)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                controller.resume()
            }

            override fun onPause() {
                controller.pause()
            }

            override fun onSkipToNext() {
                controller.skipNextSentence()
            }

            override fun onSkipToPrevious() {
                controller.skipPreviousSentence()
            }

            override fun onStop() {
                controller.stop()
            }

            override fun onCustomAction(action: String, extras: Bundle?) {
                if (action == CUSTOM_ACTION_STOP) {
                    controller.stop()
                }
            }
        })
        session.isActive = true
        mediaSession = session
    }

    private fun renderActiveState(state: TtsPlaybackState, promotedByFgsStart: Boolean) {
        val contentIntent = buildContentIntent(state.bookId)
        val coverBitmap = resolvedCoverBitmap(state.bookCoverPath)
        syncMediaSession(state, contentIntent, coverBitmap)
        postNotification(state, contentIntent, coverBitmap, promotedByFgsStart)
    }

    private fun syncMediaSession(
        state: TtsPlaybackState,
        contentIntent: PendingIntent,
        coverBitmap: Bitmap?,
    ) {
        val session = mediaSession ?: return
        session.setSessionActivity(contentIntent)

        val subtitle = state.chapterTitle.ifBlank {
            state.currentSegment?.text.orEmpty()
        }
        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, state.bookTitle.ifBlank { getString(R.string.app_name) })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
        if (coverBitmap != null) {
            metadataBuilder
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, coverBitmap)
                .putBitmap(MediaMetadata.METADATA_KEY_ART, coverBitmap)
        }
        session.setMetadata(metadataBuilder.build())

        val playbackStateCode = when (state.status) {
            TtsPlaybackStatus.Playing -> PlaybackState.STATE_PLAYING
            TtsPlaybackStatus.Paused -> PlaybackState.STATE_PAUSED
            TtsPlaybackStatus.Preparing -> PlaybackState.STATE_BUFFERING
            TtsPlaybackStatus.Idle,
            TtsPlaybackStatus.Error -> PlaybackState.STATE_STOPPED
        }
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_STOP

        val stopCustomAction = PlaybackState.CustomAction.Builder(
            CUSTOM_ACTION_STOP,
            getString(R.string.reader_tts_stop),
            R.drawable.ic_tts_media_stop,
        ).build()

        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .addCustomAction(stopCustomAction)
            .setState(playbackStateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, state.speechRate)
            .build()
        session.setPlaybackState(playbackState)
    }

    private fun postNotification(
        state: TtsPlaybackState,
        contentIntent: PendingIntent,
        coverBitmap: Bitmap?,
        promotedByFgsStart: Boolean,
    ) {
        val shouldKeepForeground = state.isPlaying || state.status == TtsPlaybackStatus.Preparing
        val notification = buildNotification(state, contentIntent, coverBitmap, ongoing = shouldKeepForeground)
        if (shouldKeepForeground) {
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    } else {
                        0
                    },
                )
                isInForeground = true
            }.onFailure { t ->
                Log.w(TAG, "Unable to elevate TTS service to foreground, updating notification directly", t)
                runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
                    .onFailure { Log.w(TAG, "Failed to update TTS notification", it) }
            }
            return
        }

        // Satisfy startForegroundService() contract before detaching so paused media notifications stay swipe-dismissible.
        if (promotedByFgsStart && !isInForeground) {
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    } else {
                        0
                    },
                )
                isInForeground = true
            }.onFailure { t ->
                Log.w(TAG, "Unable to satisfy initial foreground promotion while paused", t)
            }
        }
        if (isInForeground) {
            runCatching { stopForeground(STOP_FOREGROUND_DETACH) }
                .onFailure { Log.w(TAG, "Failed to detach foreground TTS service", it) }
            isInForeground = false
        }
        runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
            .onFailure { Log.w(TAG, "Failed to post paused TTS notification", it) }
    }

    private fun dismissNotificationAndStop() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            .onFailure { Log.w(TAG, "Failed to stop foreground TTS service", it) }
        isInForeground = false
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
            .onFailure { Log.w(TAG, "Failed to cancel TTS notification", it) }
        stopSelf()
    }

    private fun buildContentIntent(bookId: Long?): PendingIntent {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (bookId != null && bookId > 0L) {
                putExtra(EXTRA_OPEN_TTS_BOOK_ID, bookId)
            }
        }
        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(
        state: TtsPlaybackState,
        contentIntent: PendingIntent,
        coverBitmap: Bitmap?,
        ongoing: Boolean,
    ): Notification {
        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            getString(R.string.reader_tts_prev_sentence),
            serviceActionIntent(ACTION_PREV, 1)
        ).build()

        val playPauseAction = if (state.isPlaying) {
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                getString(R.string.reader_tts_pause),
                serviceActionIntent(ACTION_TOGGLE_PLAY_PAUSE, 2)
            ).build()
        } else {
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_play),
                getString(R.string.reader_tts_play),
                serviceActionIntent(ACTION_TOGGLE_PLAY_PAUSE, 2)
            ).build()
        }

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            getString(R.string.reader_tts_next_sentence),
            serviceActionIntent(ACTION_NEXT, 3)
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_tts_media_stop),
            getString(R.string.reader_tts_stop),
            serviceActionIntent(ACTION_STOP, 4)
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        mediaSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        val contentTitle = state.bookTitle.ifBlank { getString(R.string.reader_action_read_aloud) }
        val contentText = when (state.status) {
            TtsPlaybackStatus.Preparing -> getString(R.string.reader_tts_status_preparing)
            else -> state.currentSegment?.text?.ifBlank { state.chapterTitle }
                ?: state.chapterTitle
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setSubText(state.chapterTitle.takeIf { it.isNotBlank() && it != contentText })
            .setContentIntent(contentIntent)
            .setDeleteIntent(serviceActionIntent(ACTION_STOP, 5))
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(mediaStyle)
        if (coverBitmap != null) {
            builder.setLargeIcon(coverBitmap)
        }
        return builder.build()
    }

    private fun ensureCoverLoaded(coverPath: String?) {
        val normalized = coverPath?.takeIf { it.isNotBlank() }
        if (normalized == null) {
            clearCoverCache()
            return
        }
        if (cachedCoverPath == normalized && (cachedCoverBitmap != null || coverLoadJob?.isActive == true)) {
            return
        }
        coverLoadJob?.cancel()
        cachedCoverPath = normalized
        cachedCoverBitmap = null
        coverLoadJob = serviceScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                val file = resolveCoverFileHandle(applicationContext, normalized)
                if (file != null && file.isFile) {
                    decodeSampledCoverBitmap(file, COVER_MAX_DIMENSION_PX)
                } else {
                    null
                }
            }
            if (cachedCoverPath != normalized) return@launch
            cachedCoverBitmap = decoded
            val latest = controller.state.value
            if (decoded != null && latest.isActive && latest.bookCoverPath == normalized) {
                renderActiveState(latest, promotedByFgsStart = false)
            }
        }
    }

    private fun resolvedCoverBitmap(coverPath: String?): Bitmap? {
        val normalized = coverPath?.takeIf { it.isNotBlank() } ?: return null
        return cachedCoverBitmap?.takeIf { cachedCoverPath == normalized }
    }

    private fun clearCoverCache() {
        coverLoadJob?.cancel()
        coverLoadJob = null
        cachedCoverPath = null
        cachedCoverBitmap = null
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.reader_tts_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notificationManager.createNotificationChannel(channel)
    }

    private data class NotificationRenderKey(
        val isActive: Boolean,
        val status: TtsPlaybackStatus,
        val bookId: Long?,
        val bookTitle: String,
        val bookCoverPath: String?,
        val chapterTitle: String,
        val segmentId: String?,
        val segmentText: String?,
        val speechRate: Float
    )

    companion object {
        private const val TAG = "TtsPlaybackService"
        private const val CHANNEL_ID = "aperire_tts_playback"
        private const val MEDIA_SESSION_TAG = "AperireTtsSession"
        private const val NOTIFICATION_ID = 4102
        private const val COVER_MAX_DIMENSION_PX = 512

        const val EXTRA_OPEN_TTS_BOOK_ID = "com.dollchestra.aperire.extra.OPEN_TTS_BOOK_ID"

        private const val CUSTOM_ACTION_STOP = "com.dollchestra.aperire.tts.CUSTOM_STOP"
        private const val ACTION_TOGGLE_PLAY_PAUSE = "com.dollchestra.aperire.tts.TOGGLE_PLAY_PAUSE"
        private const val ACTION_PREV = "com.dollchestra.aperire.tts.PREV"
        private const val ACTION_NEXT = "com.dollchestra.aperire.tts.NEXT"
        private const val ACTION_STOP = "com.dollchestra.aperire.tts.STOP"

        private fun decodeSampledCoverBitmap(file: File, maxDimensionPx: Int): Bitmap? {
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val rawWidth = bounds.outWidth
                val rawHeight = bounds.outHeight
                if (rawWidth <= 0 || rawHeight <= 0) return null

                var sampleSize = 1
                while ((rawWidth / sampleSize) > maxDimensionPx * 2 || (rawHeight / sampleSize) > maxDimensionPx * 2) {
                    sampleSize *= 2
                }
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
            }.getOrNull()
        }

        fun startOrUpdate(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, TtsPlaybackService::class.java)
            runCatching {
                appContext.startForegroundService(intent)
            }.onFailure { t ->
                Log.w(TAG, "Failed to start foreground TTS service", t)
            }
        }

        fun stop(context: Context) {
            val appContext = context.applicationContext
            runCatching {
                appContext.stopService(Intent(appContext, TtsPlaybackService::class.java))
            }
        }
    }
}
