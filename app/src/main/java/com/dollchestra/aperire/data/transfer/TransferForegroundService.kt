package com.dollchestra.aperire.data.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import com.dollchestra.aperire.MainActivity
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferTopBarIndicatorState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 书籍传输前台保活服务（`dataSync`），负责本地导入、云盘双向传输与扩展下载的后台保活与通知栏进度同步。
 */
class TransferForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var transferManager: TransferManager
    private lateinit var notificationManager: NotificationManager
    private var stateObserverJob: Job? = null
    private var foregroundStarted = false
    private var lastNotifyUptimeMs = 0L
    private var lastNotifiedDoneCount = -1
    private var lastNotifiedIndicatorState: TransferTopBarIndicatorState? = null

    override fun onCreate() {
        super.onCreate()
        transferManager = AppDataRegistry.transferManager(applicationContext)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()

        stateObserverJob = serviceScope.launch {
            transferManager.snapshot.collect { snapshot ->
                if (!snapshot.isForegroundServiceActive) {
                    if (foregroundStarted) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } else {
                    val now = SystemClock.elapsedRealtime()
                    val structuralChange = snapshot.activeBatchDoneCount != lastNotifiedDoneCount ||
                        snapshot.indicatorState != lastNotifiedIndicatorState
                    if (structuralChange || lastNotifyUptimeMs == 0L || now - lastNotifyUptimeMs >= NOTIFICATION_THROTTLE_MS) {
                        lastNotifyUptimeMs = now
                        lastNotifiedDoneCount = snapshot.activeBatchDoneCount
                        lastNotifiedIndicatorState = snapshot.indicatorState
                        postForegroundNotification(snapshot)
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val snapshot = transferManager.snapshot.value
        when (intent?.action) {
            ACTION_PAUSE_ALL -> transferManager.pauseAll()
            ACTION_CANCEL_ALL -> transferManager.cancelAllActive()
            else -> {
                val startedAsForeground = intent?.getBooleanExtra(EXTRA_STARTED_AS_FOREGROUND, false) == true
                if (snapshot.isForegroundServiceActive || startedAsForeground) {
                    lastNotifyUptimeMs = SystemClock.elapsedRealtime()
                    lastNotifiedDoneCount = snapshot.activeBatchDoneCount
                    lastNotifiedIndicatorState = snapshot.indicatorState
                    postForegroundNotification(snapshot)
                }
            }
        }
        if (!transferManager.snapshot.value.isForegroundServiceActive) {
            if (foregroundStarted) stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "dataSync foreground service timeout reached; pausing active transfers")
        transferManager.pauseAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateObserverJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun postForegroundNotification(snapshot: TransferSnapshot) {
        val notification = buildNotification(snapshot)
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                },
            )
            foregroundStarted = true
        } catch (e: SecurityException) {
            fallbackPostNotification(notification, e)
        } catch (e: IllegalStateException) {
            fallbackPostNotification(notification, e)
        }
    }

    private fun fallbackPostNotification(notification: Notification, cause: Exception) {
        Log.w(TAG, "Unable to elevate transfer service to foreground, posting notification directly", cause)
        try {
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Ignore notification fallback failure when notification permission is revoked.
        } catch (_: IllegalStateException) {
            // Ignore notification fallback failure when service context is tearing down.
        }
        stopSelf()
    }

    private fun buildNotification(snapshot: TransferSnapshot): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TRANSFERS, true)
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_pause),
            getString(R.string.transfers_action_pause_all),
            serviceActionIntent(ACTION_PAUSE_ALL, 1)
        ).build()

        val cancelAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            getString(R.string.transfers_action_cancel_all),
            serviceActionIntent(ACTION_CANCEL_ALL, 2)
        ).build()

        val currentBookName = snapshot.runningTasks.firstOrNull()?.displayTitle.orEmpty()
        val activeDirectionCount = snapshot.activeDirectionCount
        val titleRes = when {
            activeDirectionCount > 1 -> R.string.transfers_notification_title_transferring
            snapshot.hasRunningUploads -> R.string.transfers_notification_title_uploading
            snapshot.hasRunningLocalImports -> R.string.transfers_notification_title_importing
            else -> R.string.transfers_notification_title_downloading
        }
        val title = getString(titleRes, snapshot.activeBatchDoneCount, snapshot.activeBatchTotalCount)
        val text = when {
            currentBookName.isNotBlank() -> currentBookName
            snapshot.hasRunningUploads && activeDirectionCount == 1 ->
                getString(R.string.transfers_status_uploading)
            snapshot.hasRunningLocalImports && activeDirectionCount == 1 ->
                getString(R.string.transfers_status_importing)
            else -> getString(R.string.transfers_status_downloading)
        }

        val progress = snapshot.overallProgress
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(pauseAction)
            .addAction(cancelAction)

        if (progress != null) {
            builder.setProgress(100, (progress * 100f).roundToInt().coerceIn(0, 100), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        return builder.build()
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TransferForegroundService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.transfers_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "TransferFgService"
        private const val CHANNEL_ID = "aperire_book_transfers"
        private const val NOTIFICATION_ID = 4207
        private const val NOTIFICATION_THROTTLE_MS = 350L

        const val EXTRA_OPEN_TRANSFERS = "extra_open_transfers"
        private const val EXTRA_STARTED_AS_FOREGROUND = "extra_started_as_foreground"
        private const val ACTION_PAUSE_ALL = "com.dollchestra.aperire.transfer.PAUSE_ALL"
        private const val ACTION_CANCEL_ALL = "com.dollchestra.aperire.transfer.CANCEL_ALL"

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, TransferForegroundService::class.java)
                .putExtra(EXTRA_STARTED_AS_FOREGROUND, true)
            runCatching {
                context.applicationContext.startForegroundService(intent)
            }.onFailure { t ->
                Log.w(TAG, "Failed to start TransferForegroundService", t)
            }
        }
    }
}
