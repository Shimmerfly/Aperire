package com.dollchestra.aperire.ui.designsystem.kit

import android.animation.ValueAnimator
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription as semanticsContentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.domain.system.UserAvatar
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.LocalPowerSaveMode
import java.io.File

private const val AVATAR_ICON_RATIO = 0.62f
private const val HEARTBEAT_DURATION_MS = 2200
private val EDIT_BADGE_SIZE = 28.dp
private val EDIT_BADGE_ICON_SIZE = 15.dp
private val EDIT_BADGE_BORDER_WIDTH = 2.dp
private val AvatarRotationEasing = CubicBezierEasing(0.333f, 0.0f, 0.833f, 0.809f)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val AvatarCookieMorph by lazy {
    Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveUserAvatar(
    avatar: UserAvatar,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    isHeartbeating: Boolean = false,
    isConfigured: Boolean = false,
    showEditBadge: Boolean = false,
    contentDescription: String? = null,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = remember(size, density) { with(density) { size.roundToPx() }.coerceAtLeast(1) }
    val localPath = avatar.localPath?.takeIf { it.isNotBlank() }
    var loadFailed by remember(localPath) { mutableStateOf(false) }

    val imageRequest = remember(context, localPath, sizePx) {
        localPath?.let { path ->
            ImageRequest.Builder(context)
                .data(File(context.filesDir, path))
                .size(sizePx, sizePx)
                .memoryCacheKey("$path#$sizePx")
                .crossfade(true)
                .build()
        }
    }

    val containerColor = if (isConfigured) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val clickableModifier = if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Modifier
            .semantics {
                if (contentDescription != null) {
                    semanticsContentDescription = contentDescription
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = size / 2),
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick
            )
    } else {
        Modifier
    }

    val shouldAnimateHeartbeat = isHeartbeating &&
        !LocalPowerSaveMode.current &&
        ValueAnimator.areAnimatorsEnabled()

    val clipModifier = if (shouldAnimateHeartbeat) {
        val infiniteTransition = rememberInfiniteTransition(label = "avatar_heartbeat")
        val animProgressState = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = HEARTBEAT_DURATION_MS, easing = LinearEasing)
            ),
            label = "avatar_heartbeat_progress",
        )
        val clipScratch = remember { CookieClipScratch(AvatarCookieMorph, AvatarRotationEasing) }
        Modifier
            .graphicsLayer {
                val scale = resolveHeartbeatScale(animProgressState.value)
                scaleX = scale
                scaleY = scale
            }
            .drawWithContent {
                clipPath(clipScratch.updatePath(this@drawWithContent.size, animProgressState.value)) {
                    this@drawWithContent.drawContent()
                }
            }
    } else {
        Modifier.clip(CircleShape)
    }

    val innerContentDescription = if (onClick != null) null else contentDescription

    Box(
        modifier = modifier
            .size(size)
            .then(clickableModifier),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(clipModifier)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            if (imageRequest != null && !loadFailed) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = innerContentDescription,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    onSuccess = { loadFailed = false },
                    onError = { loadFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = AperireIcons.AccountCircle,
                    contentDescription = innerContentDescription,
                    tint = if (isConfigured) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(size * AVATAR_ICON_RATIO)
                )
            }
        }

        if (showEditBadge) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                border = BorderStroke(EDIT_BADGE_BORDER_WIDTH, MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(EDIT_BADGE_SIZE)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AperireIcons.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(EDIT_BADGE_ICON_SIZE)
                    )
                }
            }
        }
    }
}

private fun resolveHeartbeatScale(t: Float): Float = when {
    t < 0.25f -> 1.0f + 0.10f * (t / 0.25f)
    t < 0.60f -> 1.10f - 0.16f * ((t - 0.25f) / 0.35f)
    t < 0.85f -> 0.94f + 0.09f * ((t - 0.60f) / 0.25f)
    else -> 1.03f - 0.03f * ((t - 0.85f) / 0.15f)
}

private class CookieClipScratch(
    private val morph: Morph,
    private val rotationEasing: CubicBezierEasing,
) {
    private val androidPath = AndroidPath()
    private val matrix = Matrix()
    private val composePath = androidPath.asComposePath()

    fun updatePath(size: Size, t: Float): Path {
        val morphProgress = when {
            t <= 0.001f || t >= 0.999f -> 0f
            t < 0.2f -> FastOutSlowInEasing.transform(t / 0.2f)
            t < 0.8f -> 1f
            else -> 1f - FastOutSlowInEasing.transform((t - 0.8f) / 0.2f)
        }
        val rotationAngle = 184f * (1f - rotationEasing.transform(t))

        androidPath.rewind()
        morph.toPath(morphProgress, androidPath)
        matrix.reset()
        val baseScale = minOf(size.width, size.height)
        matrix.postTranslate(-0.5f, -0.5f)
        matrix.postRotate(rotationAngle)
        matrix.postScale(baseScale, baseScale)
        matrix.postTranslate(size.width / 2f, size.height / 2f)
        androidPath.transform(matrix)
        return composePath
    }
}

@Preview(name = "Expressive User Avatar - Unconfigured", showBackground = true)
@Composable
private fun ExpressiveUserAvatarUnconfiguredPreview() {
    AperireTheme {
        ExpressiveUserAvatar(
            avatar = UserAvatar.DEFAULT,
            size = 48.dp,
            isConfigured = false,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Preview(name = "Expressive User Avatar - Configured with Badge", showBackground = true)
@Composable
private fun ExpressiveUserAvatarConfiguredPreview() {
    AperireTheme {
        ExpressiveUserAvatar(
            avatar = UserAvatar.DEFAULT,
            size = 92.dp,
            isConfigured = true,
            showEditBadge = true,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Preview(name = "Expressive User Avatar - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExpressiveUserAvatarDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        ExpressiveUserAvatar(
            avatar = UserAvatar.DEFAULT,
            size = 72.dp,
            isConfigured = true,
            showEditBadge = true,
            modifier = Modifier.padding(16.dp)
        )
    }
}
