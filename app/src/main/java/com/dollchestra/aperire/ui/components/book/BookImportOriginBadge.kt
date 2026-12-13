package com.dollchestra.aperire.ui.components.book

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

private const val ORIGIN_SWAP_DURATION_MS = 180
private val BADGE_SIZE_REGULAR = 20.dp
private val BADGE_SIZE_COMPACT = 16.dp
private val BADGE_ICON_SIZE_REGULAR = 15.dp
private val BADGE_ICON_SIZE_COMPACT = 13.dp
private val BADGE_PROGRESS_SIZE_REGULAR = 16.dp
private val BADGE_PROGRESS_SIZE_COMPACT = 14.dp

@Composable
fun BookImportOriginIcon(
    origin: BookImportOrigin,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    contentDescription: String? = stringResource(origin.labelRes)
) {
    when (origin) {
        BookImportOrigin.GoogleDrive -> {
            Icon(
                painter = painterResource(R.drawable.ic_google_drive),
                contentDescription = contentDescription,
                tint = Color.Unspecified,
                modifier = modifier
            )
        }
        BookImportOrigin.OneDrive -> {
            Icon(
                painter = painterResource(R.drawable.ic_onedrive),
                contentDescription = contentDescription,
                tint = Color.Unspecified,
                modifier = modifier
            )
        }
        BookImportOrigin.WebDAV -> {
            Icon(
                imageVector = AperireIcons.Cloud,
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier
            )
        }
        BookImportOrigin.S3 -> {
            Icon(
                painter = painterResource(R.drawable.ic_s3),
                contentDescription = contentDescription,
                tint = Color.Unspecified,
                modifier = modifier
            )
        }
        BookImportOrigin.Local -> {
            Icon(
                imageVector = AperireIcons.Smartphone,
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier
            )
        }
        BookImportOrigin.OnlinePlugin -> {
            Icon(
                imageVector = AperireIcons.Public,
                contentDescription = contentDescription,
                tint = tint,
                modifier = modifier
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookImportOriginWavyProgress(
    progress: Float?,
    size: Dp,
    strokeWidth: Dp,
    wavelength: Dp,
    waveSpeed: Dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val density = LocalDensity.current
    val strokePx = with(density) { strokeWidth.toPx() }
    val stroke = remember(strokePx) {
        Stroke(width = strokePx, cap = StrokeCap.Round)
    }
    val uploadingDesc = stringResource(R.string.transfers_status_uploading)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .semantics { contentDescription = uploadingDesc }
    ) {
        if (progress == null) {
            CircularWavyProgressIndicator(
                color = color,
                trackColor = trackColor,
                stroke = stroke,
                trackStroke = stroke,
                wavelength = wavelength,
                waveSpeed = waveSpeed,
                amplitude = 1f,
                modifier = Modifier.size(size)
            )
        } else {
            val animatedProgress by animateFloatAsState(
                targetValue = progress.coerceIn(0f, 1f),
                animationSpec = MotionTokens.SmoothPlacementFloat,
                label = "origin_upload_wavy_progress"
            )
            CircularWavyProgressIndicator(
                progress = { animatedProgress },
                color = color,
                trackColor = trackColor,
                stroke = stroke,
                trackStroke = stroke,
                wavelength = wavelength,
                waveSpeed = waveSpeed,
                amplitude = { current ->
                    if (current <= 0.01f || current >= 0.99f) 0f else 1f
                },
                modifier = Modifier.size(size)
            )
        }
    }
}

private data class OriginGlyphVisualKey(
    val origin: BookImportOrigin,
    val isUploading: Boolean
)

@Composable
fun BookImportOriginStatusGlyph(
    origin: BookImportOrigin,
    isUploading: Boolean,
    uploadProgress: Float?,
    iconSize: Dp,
    progressSize: Dp,
    progressStrokeWidth: Dp,
    progressWavelength: Dp,
    progressWaveSpeed: Dp,
    modifier: Modifier = Modifier,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    progressTrackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val visualKey = remember(origin, isUploading) {
        OriginGlyphVisualKey(origin = origin, isUploading = isUploading)
    }
    val initialKey = remember { visualKey }
    var everTransitioned by remember { mutableStateOf(false) }
    if (!everTransitioned && visualKey != initialKey) {
        everTransitioned = true
    }

    @Composable
    fun RenderGlyph(state: OriginGlyphVisualKey) {
        if (state.isUploading) {
            BookImportOriginWavyProgress(
                progress = uploadProgress,
                size = progressSize,
                strokeWidth = progressStrokeWidth,
                wavelength = progressWavelength,
                waveSpeed = progressWaveSpeed,
                color = progressColor,
                trackColor = progressTrackColor
            )
        } else {
            BookImportOriginIcon(
                origin = state.origin,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }

    if (!everTransitioned) {
        Box(contentAlignment = Alignment.Center, modifier = modifier) {
            RenderGlyph(visualKey)
        }
        return
    }

    val transitionState = remember { MutableTransitionState(initialKey) }
    transitionState.targetState = visualKey
    val transition = rememberTransition(transitionState, label = "book_origin_status_glyph")
    transition.AnimatedContent(
        transitionSpec = {
            (scaleIn(
                animationSpec = MotionTokens.snappyToggle(),
                initialScale = 0.65f
            ) + fadeIn(animationSpec = tween(ORIGIN_SWAP_DURATION_MS)))
                .togetherWith(
                    scaleOut(
                        animationSpec = tween(120),
                        targetScale = 0.65f
                    ) + fadeOut(animationSpec = tween(120))
                )
        },
        contentAlignment = Alignment.Center,
        modifier = modifier
    ) { state ->
        RenderGlyph(state)
    }
}

@Composable
fun BookCoverOriginBadge(
    origin: BookImportOrigin,
    modifier: Modifier = Modifier,
    isUploading: Boolean = false,
    uploadProgress: Float? = null,
    compact: Boolean = false
) {
    val badgeSize = if (compact) BADGE_SIZE_COMPACT else BADGE_SIZE_REGULAR
    val iconSize = if (compact) BADGE_ICON_SIZE_COMPACT else BADGE_ICON_SIZE_REGULAR
    val progressSize = if (compact) BADGE_PROGRESS_SIZE_COMPACT else BADGE_PROGRESS_SIZE_REGULAR
    val strokeWidth = if (compact) 1.5.dp else 1.75.dp
    val wavelength = if (compact) 5.dp else 6.dp

    BookImportOriginStatusGlyph(
        origin = origin,
        isUploading = isUploading,
        uploadProgress = uploadProgress,
        iconSize = iconSize,
        progressSize = progressSize,
        progressStrokeWidth = strokeWidth,
        progressWavelength = wavelength,
        progressWaveSpeed = wavelength,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        progressColor = MaterialTheme.colorScheme.primary,
        progressTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
        modifier = modifier.size(badgeSize),
    )
}
