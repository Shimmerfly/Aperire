package com.dollchestra.aperire.ui.components.book

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireSkeletonBox

private const val BANGUMI_USER_AGENT = "Aperire/1.0 (Android; https://github.com/dollchestra/Aperire)"
private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

internal fun normalizeRemoteImageUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("http://", ignoreCase = true) -> "https://${trimmed.substring(7)}"
        else -> null
    }
}

internal fun buildRemoteImageRequest(
    context: Context,
    rawUrl: String?,
    referer: String?,
    targetWidthPx: Int? = null,
    targetHeightPx: Int? = null,
    scale: Scale = Scale.FILL,
): ImageRequest? {
    val normalized = normalizeRemoteImageUrl(rawUrl) ?: return null
    val headers = NetworkHeaders.Builder()
        .set("User-Agent", if (normalized.contains("bgm.tv", ignoreCase = true)) BANGUMI_USER_AGENT else BROWSER_USER_AGENT)
        .set("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
        .apply {
            val normalizedReferer = normalizeRemoteImageUrl(referer)
            if (normalizedReferer != null) set("Referer", normalizedReferer)
        }
        .build()
    val cacheKey = if (!referer.isNullOrBlank()) "$normalized|referer=$referer" else normalized
    return ImageRequest.Builder(context)
        .data(normalized)
        .httpHeaders(headers)
        .memoryCacheKey(cacheKey)
        .diskCacheKey(cacheKey)
        .apply {
            if (targetWidthPx != null && targetHeightPx != null) {
                size(targetWidthPx, targetHeightPx)
                scale(scale)
                precision(Precision.INEXACT)
            }
        }
        .build()
}

@Composable
internal fun RemotePreviewImage(
    url: String?,
    referer: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    fallbackIcon: ImageVector = AperireIcons.Book,
    fallbackIconSize: Dp = 20.dp,
    borderWidth: Dp = 0.5.dp,
    contentScale: ContentScale = ContentScale.Crop,
    targetSizePx: Pair<Int, Int>? = null,
    placeholderUrl: String? = null,
    onIntrinsicSizeChange: (Pair<Int, Int>) -> Unit = {},
) {
    val context = LocalContext.current
    val coilScale = if (contentScale == ContentScale.Fit) Scale.FIT else Scale.FILL
    val request = remember(context, url, referer, targetSizePx, coilScale) {
        buildRemoteImageRequest(context, url, referer, targetSizePx?.first, targetSizePx?.second, coilScale)
    }
    val painter = rememberAsyncImagePainter(model = request, contentScale = contentScale)
    val state by painter.state.collectAsState()
    val latestOnIntrinsicSizeChange by rememberUpdatedState(onIntrinsicSizeChange)
    val showFallbackThumb = state is AsyncImagePainter.State.Loading &&
        !placeholderUrl.isNullOrBlank() &&
        placeholderUrl != url

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (showFallbackThumb) {
            RemotePlaceholderThumb(
                placeholderUrl = placeholderUrl,
                referer = referer,
                contentScale = contentScale,
                shape = shape,
            )
        } else if (state is AsyncImagePainter.State.Loading) {
            AperireSkeletonBox(shape = shape, modifier = Modifier.fillMaxSize())
        }

        when (val currentState = state) {
            is AsyncImagePainter.State.Success -> {
                LaunchedEffect(url, currentState.result.image) {
                    val w = currentState.result.image.width
                    val h = currentState.result.image.height
                    if (w > 0 && h > 0) latestOnIntrinsicSizeChange(w to h)
                }
                Image(
                    painter = painter,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            is AsyncImagePainter.State.Loading -> Unit
            is AsyncImagePainter.State.Empty,
            is AsyncImagePainter.State.Error -> {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(fallbackIconSize),
                )
            }
        }
        if (borderWidth > 0.dp) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = borderWidth,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        shape = shape,
                    ),
            )
        }
    }
}

@Composable
private fun RemotePlaceholderThumb(
    placeholderUrl: String?,
    referer: String?,
    contentScale: ContentScale,
    shape: Shape,
) {
    val context = LocalContext.current
    val thumbRequest = remember(context, placeholderUrl, referer) {
        buildRemoteImageRequest(context, placeholderUrl, referer)
    }
    val thumbPainter = rememberAsyncImagePainter(model = thumbRequest, contentScale = contentScale)
    val thumbState by thumbPainter.state.collectAsState()
    if (thumbState is AsyncImagePainter.State.Success) {
        Image(
            painter = thumbPainter,
            contentDescription = null,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        AperireSkeletonBox(shape = shape, modifier = Modifier.fillMaxSize())
    }
}
