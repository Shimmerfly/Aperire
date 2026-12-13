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
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.util.Log
import com.dollchestra.aperire.MainActivity
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * 语音朗读前台服务，承载系统 [MediaSession]、锁屏媒体通知栏控件及耳机断开防外放监听。
 */
class TtsPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: TtsPlaybackController
    private lateinit var notificationManager: NotificationManager
    private var mediaSession: MediaSession? = null
    private var stateObserverJob: Job? = null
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
                        chapterTitle = state.chapterTitle,
                        segmentId = state.currentSegment?.id,
                        segmentText = state.currentSegment?.text,
                        speechRate = state.speechRate
                    )
                }
                .collect { state ->
                    if (!state.isActive) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        syncMediaSession(state)
                        postForegroundNotification(state)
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
                    syncMediaSession(state)
                    postForegroundNotification(state)
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateObserverJob?.cancel()
        serviceScope.cancel()
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        mediaSession?.let { session ->
            session.isActive = false
            session.release()
        }
        mediaSession = null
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
        })
        session.isActive = true
        mediaSession = session
    }

    private fun syncMediaSession(state: TtsPlaybackState) {
        val session = mediaSession ?: return
        val subtitle = state.chapterTitle.ifBlank {
            state.currentSegment?.text.orEmpty()
        }
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, state.bookTitle.ifBlank { getString(R.string.app_name) })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
            .build()
        session.setMetadata(metadata)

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

        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(playbackStateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, state.speechRate)
            .build()
        session.setPlaybackState(playbackState)
    }

    private fun postForegroundNotification(state: TtsPlaybackState) {
        val notification = buildNotification(state)
        runCatching {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        }.onFailure { t ->
            Log.w(TAG, "Unable to elevate TTS service to foreground, updating notification directly", t)
            runCatching { notificationManager.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun buildNotification(state: TtsPlaybackState): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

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
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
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

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setSubText(state.chapterTitle.takeIf { it.isNotBlank() && it != contentText })
            .setContentIntent(contentIntent)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(mediaStyle)
            .build()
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

        private const val ACTION_TOGGLE_PLAY_PAUSE = "com.dollchestra.aperire.tts.TOGGLE_PLAY_PAUSE"
        private const val ACTION_PREV = "com.dollchestra.aperire.tts.PREV"
        private const val ACTION_NEXT = "com.dollchestra.aperire.tts.NEXT"
        private const val ACTION_STOP = "com.dollchestra.aperire.tts.STOP"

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
