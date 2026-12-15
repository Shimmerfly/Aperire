package com.dollchestra.aperire.ui.navigation

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.diagnostics.DiagnosticLogManager
import com.dollchestra.aperire.data.diagnostics.PendingCrashReport
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object CrashRecoveryDefaults {
    val HeadlinePaddingHorizontal = 12.dp
    val HeadlinePaddingVertical = 10.dp
    const val HeadlineMaxLines = 3
}

@Composable
fun CrashRecoveryHost(
    enabled: Boolean,
    onInspectLogs: () -> Unit,
) {
    val appContext = LocalContext.current.applicationContext
    val coroutineScope = rememberCoroutineScope()
    var hasChecked by rememberSaveable { mutableStateOf(false) }
    var pendingCrash by remember { mutableStateOf<PendingCrashReport?>(null) }

    LaunchedEffect(enabled, hasChecked) {
        if (!enabled || hasChecked) return@LaunchedEffect
        hasChecked = true
        pendingCrash = withContext(Dispatchers.IO) {
            DiagnosticLogManager.readPendingCrashReport(appContext)
        }
    }

    val currentCrash = pendingCrash ?: return
    CrashRecoveryDialog(
        headline = currentCrash.headline,
        onInspectLogs = {
            pendingCrash = null
            coroutineScope.launch(Dispatchers.IO) {
                DiagnosticLogManager.markCrashPrompted(currentCrash.fileName, appContext)
            }
            onInspectLogs()
        },
        onDismiss = {
            pendingCrash = null
            coroutineScope.launch(Dispatchers.IO) {
                DiagnosticLogManager.markCrashPrompted(currentCrash.fileName, appContext)
            }
        },
    )
}

@Composable
internal fun CrashRecoveryDialog(
    headline: String?,
    onInspectLogs: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AperireConfirmDialog(
        title = stringResource(R.string.crash_recovery_dialog_title),
        message = stringResource(R.string.crash_recovery_dialog_message),
        icon = AperireIcons.Warning,
        confirmText = stringResource(R.string.crash_recovery_action_review),
        dismissText = stringResource(R.string.crash_recovery_action_dismiss),
        onConfirm = onInspectLogs,
        onDismiss = onDismiss,
        modifier = modifier,
        content = if (!headline.isNullOrBlank()) {
            {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = CrashRecoveryDefaults.HeadlineMaxLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            horizontal = CrashRecoveryDefaults.HeadlinePaddingHorizontal,
                            vertical = CrashRecoveryDefaults.HeadlinePaddingVertical,
                        ),
                    )
                }
            }
        } else {
            null
        },
    )
}

@Preview(name = "Crash Recovery Dialog", showBackground = true)
@Composable
private fun CrashRecoveryDialogPreview() {
    AperireTheme {
        CrashRecoveryDialog(
            headline = "java.lang.IllegalStateException: Reader bridge disconnected unexpectedly",
            onInspectLogs = {},
            onDismiss = {},
        )
    }
}
