package com.dollchestra.aperire.ui.navigation

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.repository.AppUpdateEvent
import com.dollchestra.aperire.data.repository.AppUpdateMessage
import com.dollchestra.aperire.data.repository.UpdateSheetTrigger
import com.dollchestra.aperire.ui.settings.AboutUpdateSheet
import com.dollchestra.aperire.ui.settings.openExternalBrowser
import java.io.File

@Composable
fun AppUpdateSheetHost(
    canAutoPresent: Boolean,
) {
    val appContext = LocalContext.current.applicationContext
    val isUpdateManagerInitialized by remember(appContext) {
        AppDataRegistry.observeAppUpdateManagerInitialized(appContext)
    }.collectAsStateWithLifecycle()
    var hasMounted by remember { mutableStateOf(canAutoPresent || isUpdateManagerInitialized) }
    if (!hasMounted && (canAutoPresent || isUpdateManagerInitialized)) {
        hasMounted = true
    }
    if (!hasMounted) return

    AppUpdateSheetHostContent(canAutoPresent = canAutoPresent)
}

@Composable
private fun AppUpdateSheetHostContent(
    canAutoPresent: Boolean,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val updateManager = remember(context) { AppDataRegistry.appUpdateManager(context.applicationContext) }
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    var pendingInstallApkPath by rememberSaveable { mutableStateOf<String?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val queuedPath = pendingInstallApkPath
        pendingInstallApkPath = null
        if (queuedPath != null && context.packageManager.canRequestPackageInstalls()) {
            val apkFile = File(queuedPath)
            if (apkFile.isFile) {
                launchApkInstaller(context, apkFile)
            }
        }
    }

    fun requestInstallApk(apkPath: String) {
        val apkFile = File(apkPath)
        if (!apkFile.isFile) {
            Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
            return
        }
        if (context.packageManager.canRequestPackageInstalls()) {
            launchApkInstaller(context, apkFile)
            return
        }
        pendingInstallApkPath = apkPath
        Toast.makeText(context, R.string.about_update_install_permission_hint, Toast.LENGTH_LONG).show()
        val permissionIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri(),
        )
        if (runCatching { unknownSourcesLauncher.launch(permissionIntent) }.isFailure) {
            pendingInstallApkPath = null
            Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(updateManager, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            updateManager.events.collect { event ->
                when (event) {
                    is AppUpdateEvent.OpenUrl -> openExternalBrowser(context, event.url)
                    is AppUpdateEvent.InstallApk -> requestInstallApk(event.apkPath)
                    is AppUpdateEvent.ShowToast -> {
                        val messageRes = when (event.message) {
                            AppUpdateMessage.UpToDate -> R.string.about_check_update_latest
                            AppUpdateMessage.CheckFailed -> R.string.about_check_update_failed
                            AppUpdateMessage.DownloadFailed -> R.string.about_update_download_failed
                        }
                        Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Trigger background auto-check only when settled on the main bookshelf host and foregrounded.
    LaunchedEffect(canAutoPresent, lifecycleOwner, updateManager) {
        if (!canAutoPresent) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            updateManager.checkForUpdatesIfDue()
        }
    }

    LaunchedEffect(canAutoPresent, updateState.pendingAutoPromptReleaseKey) {
        if (canAutoPresent && updateState.pendingAutoPromptReleaseKey != null) {
            updateManager.presentPendingAutoPromptIfEligible()
        }
    }

    val sheetTrigger = updateState.activeSheetTrigger ?: return
    AboutUpdateSheet(
        updateState = updateState.checkState,
        onDownloadOrInstall = updateManager::startOrResumeInstall,
        onCancelDownload = updateManager::cancelDownload,
        onOpenUrl = { url -> openExternalBrowser(context, url) },
        onDismiss = updateManager::dismissUpdateSheet,
        onSkipVersion = if (sheetTrigger == UpdateSheetTrigger.AutoPrompt) {
            { updateManager.skipCurrentRelease() }
        } else {
            null
        },
    )
}

private fun launchApkInstaller(context: Context, apkFile: File) {
    val apkUri = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    }.getOrNull()
    if (apkUri == null) {
        Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(apkUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(installIntent) }.isFailure) {
        Toast.makeText(context, R.string.about_update_install_failed, Toast.LENGTH_SHORT).show()
    }
}
