package com.dollchestra.aperire.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.transfer.TransferForegroundService
import com.dollchestra.aperire.data.transfer.TransferManager
import com.dollchestra.aperire.data.tts.TtsPlaybackController
import com.dollchestra.aperire.data.tts.TtsPlaybackService
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class NotificationPermissionReason(
    @get:StringRes val rationaleMessageRes: Int,
    @get:StringRes val settingsMessageRes: Int,
) {
    TtsPlayback(
        rationaleMessageRes = R.string.notification_permission_rationale_tts,
        settingsMessageRes = R.string.notification_permission_settings_tts,
    ),
    Transfer(
        rationaleMessageRes = R.string.notification_permission_rationale_cloud_transfer,
        settingsMessageRes = R.string.notification_permission_settings_cloud_transfer,
    ),
}

internal enum class NotificationPermissionAction {
    None,
    ShowRationale,
    LaunchSystemPrompt,
}

internal enum class NotificationPermissionDialogMode {
    Rationale,
    OpenSettings,
}

internal data class NotificationPermissionDialogState(
    val reason: NotificationPermissionReason,
    val mode: NotificationPermissionDialogMode,
)

internal fun resolveNotificationPermissionRequest(
    sdkInt: Int,
    isGranted: Boolean,
    alreadyPrompted: Boolean,
    shouldShowRationale: Boolean,
): NotificationPermissionAction = when {
    sdkInt < Build.VERSION_CODES.TIRAMISU -> NotificationPermissionAction.None
    isGranted -> NotificationPermissionAction.None
    alreadyPrompted -> NotificationPermissionAction.None
    shouldShowRationale -> NotificationPermissionAction.ShowRationale
    else -> NotificationPermissionAction.LaunchSystemPrompt
}

internal fun resolveNotificationPermissionDenial(
    shouldShowRationale: Boolean,
): NotificationPermissionDialogMode? = if (!shouldShowRationale) {
    NotificationPermissionDialogMode.OpenSettings
} else {
    null
}

@Composable
fun NotificationPermissionHost() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val context = LocalContext.current
    val appContext = context.applicationContext
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val ttsController = remember(appContext) { AppDataRegistry.ttsPlaybackController(appContext) }
    val transferManager = remember(appContext) { AppDataRegistry.transferManager(appContext) }
    val controller = remember(appContext, ttsController, transferManager) {
        NotificationPermissionController(
            appContext = appContext,
            ttsController = ttsController,
            transferManager = transferManager,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        controller.onPermissionResult(activity = activity, isGranted = isGranted)
    }

    LaunchedEffect(ttsController, activity) {
        ttsController.state
            .map { it.isActive }
            .distinctUntilChanged()
            .collect { isActive ->
                if (isActive) {
                    controller.requestForReason(
                        context = context,
                        activity = activity,
                        reason = NotificationPermissionReason.TtsPlayback,
                        launchSystemPrompt = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    )
                }
            }
    }

    LaunchedEffect(transferManager, activity) {
        transferManager.snapshot
            .map { it.isForegroundServiceActive }
            .distinctUntilChanged()
            .collect { isActive ->
                if (isActive) {
                    controller.requestForReason(
                        context = context,
                        activity = activity,
                        reason = NotificationPermissionReason.Transfer,
                        launchSystemPrompt = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    )
                }
            }
    }

    DisposableEffect(lifecycleOwner, context, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                controller.onResume(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    controller.dialogState?.let { current ->
        NotificationPermissionDialog(
            state = current,
            onConfirm = {
                controller.onDialogConfirm(
                    context = context,
                    current = current,
                    launchSystemPrompt = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                )
            },
            onDismiss = controller::dismissDialog,
        )
    }
}

@Stable
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class NotificationPermissionController(
    private val appContext: Context,
    private val ttsController: TtsPlaybackController,
    private val transferManager: TransferManager,
) {
    private val promptedReasons = mutableSetOf<NotificationPermissionReason>()
    private var activeRequestReason: NotificationPermissionReason? = null
    private var awaitingSettingsReturn = false

    var dialogState by mutableStateOf<NotificationPermissionDialogState?>(null)
        private set

    fun requestForReason(
        context: Context,
        activity: Activity?,
        reason: NotificationPermissionReason,
        launchSystemPrompt: () -> Unit,
    ) {
        val hostActivity = activity ?: return
        if (dialogState != null || activeRequestReason != null) return

        val action = resolveNotificationPermissionRequest(
            sdkInt = Build.VERSION.SDK_INT,
            isGranted = hasPostNotificationsPermission(context),
            alreadyPrompted = reason in promptedReasons,
            shouldShowRationale = ActivityCompat.shouldShowRequestPermissionRationale(
                hostActivity,
                Manifest.permission.POST_NOTIFICATIONS,
            ),
        )
        when (action) {
            NotificationPermissionAction.None -> Unit
            NotificationPermissionAction.ShowRationale -> {
                promptedReasons.add(reason)
                dialogState = NotificationPermissionDialogState(
                    reason = reason,
                    mode = NotificationPermissionDialogMode.Rationale,
                )
            }
            NotificationPermissionAction.LaunchSystemPrompt -> {
                promptedReasons.add(reason)
                activeRequestReason = reason
                launchSystemPrompt()
            }
        }
    }

    fun onPermissionResult(activity: Activity?, isGranted: Boolean) {
        val reason = activeRequestReason
        activeRequestReason = null
        if (isGranted) {
            refreshActiveForegroundNotifications()
            return
        }
        if (reason == null || activity == null) return
        val shouldShowRationale = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        resolveNotificationPermissionDenial(shouldShowRationale)?.let { mode ->
            dialogState = NotificationPermissionDialogState(reason = reason, mode = mode)
        }
    }

    fun onDialogConfirm(
        context: Context,
        current: NotificationPermissionDialogState,
        launchSystemPrompt: () -> Unit,
    ) {
        dialogState = null
        when (current.mode) {
            NotificationPermissionDialogMode.Rationale -> {
                activeRequestReason = current.reason
                launchSystemPrompt()
            }
            NotificationPermissionDialogMode.OpenSettings -> {
                awaitingSettingsReturn = true
                openAppSettings(context)
            }
        }
    }

    fun dismissDialog() {
        dialogState = null
    }

    fun onResume(context: Context) {
        if (!awaitingSettingsReturn) return
        awaitingSettingsReturn = false
        if (hasPostNotificationsPermission(context)) {
            refreshActiveForegroundNotifications()
        }
    }

    private fun refreshActiveForegroundNotifications() {
        if (ttsController.state.value.isActive) {
            TtsPlaybackService.startOrUpdate(appContext)
        }
        if (transferManager.snapshot.value.isForegroundServiceActive) {
            TransferForegroundService.start(appContext)
        }
    }
}

@Composable
internal fun NotificationPermissionDialog(
    state: NotificationPermissionDialogState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val messageRes = when (state.mode) {
        NotificationPermissionDialogMode.Rationale -> state.reason.rationaleMessageRes
        NotificationPermissionDialogMode.OpenSettings -> state.reason.settingsMessageRes
    }
    val confirmRes = when (state.mode) {
        NotificationPermissionDialogMode.Rationale -> R.string.notification_permission_allow
        NotificationPermissionDialogMode.OpenSettings -> R.string.notification_permission_open_settings
    }

    AperireConfirmDialog(
        title = stringResource(R.string.notification_permission_title),
        message = stringResource(messageRes),
        icon = AperireIcons.Notifications,
        confirmText = stringResource(confirmRes),
        dismissText = stringResource(R.string.notification_permission_not_now),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

private fun hasPostNotificationsPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching { context.startActivity(intent) }
}
