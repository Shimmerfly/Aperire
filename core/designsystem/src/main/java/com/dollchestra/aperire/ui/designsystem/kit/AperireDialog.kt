package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private object AperireDialogDefaults {
    val IconContainerSize = 56.dp
    val IconSize = 28.dp
    const val IconInitialScale = 0.72f
    val ContentSpacing = 16.dp
}

@Composable
fun AperireDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isDestructive: Boolean = false,
    dismissButton: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = if (icon != null) {
            { DialogIconContainer(icon = icon, isDestructive = isDestructive) }
        } else {
            null
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = if (icon != null) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = content,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        shape = ExpressiveShapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    )
}

@Composable
fun AperireDialogConfirmButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding
) {
    val colors = if (isDestructive) {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError
        )
    } else {
        ButtonDefaults.filledTonalButtonColors()
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = PillShape,
        contentPadding = contentPadding,
        colors = colors,
        modifier = modifier
    ) {
        Text(
            text = text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AperireDialogDismissButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding
) {
    TextButton(
        onClick = onClick,
        shape = PillShape,
        colors = ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = contentPadding,
        modifier = modifier
    ) {
        Text(
            text = text,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AperireConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isDestructive: Boolean = false,
    confirmText: String = stringResource(R.string.action_confirm),
    dismissText: String = stringResource(R.string.action_cancel),
    content: (@Composable () -> Unit)? = null
) {
    AperireDialog(
        title = title,
        onDismissRequest = onDismiss,
        icon = icon,
        isDestructive = isDestructive,
        confirmButton = {
            AperireDialogConfirmButton(
                text = confirmText,
                onClick = onConfirm,
                isDestructive = isDestructive
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = dismissText,
                onClick = onDismiss
            )
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (icon != null) Alignment.CenterHorizontally else Alignment.Start
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (icon != null) TextAlign.Center else TextAlign.Start
            )
            if (content != null) {
                Spacer(modifier = Modifier.height(AperireDialogDefaults.ContentSpacing))
                content()
            }
        }
    }
}

@Composable
private fun DialogIconContainer(
    icon: ImageVector,
    isDestructive: Boolean
) {
    val scale = remember { Animatable(AperireDialogDefaults.IconInitialScale) }
    LaunchedEffect(Unit) {
        scale.animateTo(
            targetValue = 1f,
            animationSpec = MotionTokens.BouncyInteractiveFloat
        )
    }

    Surface(
        shape = PillShape,
        color = if (isDestructive) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        modifier = Modifier
            .size(AperireDialogDefaults.IconContainerSize)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AperireDialogDefaults.IconSize),
                tint = if (isDestructive) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
        }
    }
}

@Preview(name = "Confirm Dialog - Normal", showBackground = true)
@Composable
private fun AperireConfirmDialogPreview() {
    AperireTheme {
        AperireConfirmDialog(
            title = "清除缓存",
            message = "是否确认清除临时解压文件？清除后不影响书籍元数据。",
            icon = AperireIcons.DeleteSweep,
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview(name = "Confirm Dialog - Destructive", showBackground = true)
@Composable
private fun AperireConfirmDialogDestructivePreview() {
    AperireTheme {
        AperireConfirmDialog(
            title = "删除书籍",
            message = "删除后本地文件将无法恢复，确定要继续吗？",
            icon = AperireIcons.Delete,
            isDestructive = true,
            confirmText = "删除",
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview(name = "Confirm Dialog - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AperireConfirmDialogDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        AperireConfirmDialog(
            title = "重置设置",
            message = "所有自定义排版与外观偏好将恢复为初始值。",
            icon = AperireIcons.RestartAlt,
            onConfirm = {},
            onDismiss = {}
        )
    }
}
