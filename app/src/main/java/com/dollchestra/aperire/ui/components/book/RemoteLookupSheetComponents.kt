package com.dollchestra.aperire.ui.components.book

import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.data.storage.BitmapScaleMode
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.defaultListContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val REMOTE_LOOKUP_SHEET_HEIGHT_FRACTION = 0.85f
private val SEARCH_BAR_HEIGHT = 46.dp
private val SUGGESTION_CHIP_HEIGHT = 30.dp
private val SUGGESTION_CHIP_MAX_WIDTH = 180.dp
private const val SHIMMER_DURATION_MS = 1200
private const val SHIMMER_COS = 0.88f
private const val SHIMMER_SIN = 0.47f
private const val SHIMMER_BAND_RATIO = 0.48f
private const val SHIMMER_DARK_ALPHA = 0.12f
private const val SHIMMER_LIGHT_ALPHA = 0.36f

@Immutable
internal data class DecodedRemoteImage(
    val bitmap: ImageBitmap,
    val sourceWidth: Int,
    val sourceHeight: Int,
)

internal sealed interface RemoteImageLoadState {
    data object Loading : RemoteImageLoadState
    data class Loaded(val image: DecodedRemoteImage) : RemoteImageLoadState
    data object Failed : RemoteImageLoadState
}

@Composable
internal fun RemoteLookupSearchBar(
    query: String,
    placeholder: String,
    clearContentDescription: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = AperireHaptics.current
    val textFieldState = rememberTextFieldState(initialText = query)
    val lastSyncedQuery = remember { arrayOf(query) }
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)

    LaunchedEffect(query) {
        if (query != lastSyncedQuery[0]) {
            lastSyncedQuery[0] = query
            if (textFieldState.text.toString() != query) {
                textFieldState.setTextAndPlaceCursorAtEnd(query)
            }
        }
    }
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { current ->
            if (current != lastSyncedQuery[0]) {
                lastSyncedQuery[0] = current
                latestOnQueryChange(current)
            }
        }
    }

    Surface(
        shape = PillShape,
        color = defaultListContainerColor(),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .height(SEARCH_BAR_HEIGHT),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.weight(1f),
            ) {
                if (textFieldState.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    state = textFieldState,
                    enabled = enabled,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = { onSubmit() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (textFieldState.text.isNotEmpty()) {
                IconButton(
                    onClick = {
                        haptics.click()
                        lastSyncedQuery[0] = ""
                        textFieldState.clearText()
                        onQueryChange("")
                    },
                    enabled = enabled,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = clearContentDescription,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun RemoteLookupSuggestedQueriesRow(
    suggestedQueries: List<String>,
    currentQuery: String,
    onSelectSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val trimmedCurrent = currentQuery.trim()
    val filtered = remember(suggestedQueries, trimmedCurrent) {
        suggestedQueries.filter { !it.equals(trimmedCurrent, ignoreCase = true) }
    }
    if (filtered.isEmpty()) return

    val haptics = AperireHaptics.current
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(filtered, key = { it }) { suggestion ->
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .height(SUGGESTION_CHIP_HEIGHT)
                    .widthIn(max = SUGGESTION_CHIP_MAX_WIDTH)
                    .clip(PillShape)
                    .clickable(enabled = enabled) {
                        haptics.click()
                        onSelectSuggestion(suggestion)
                    },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun <T> RemoteLookupSourceSwitcher(
    sources: List<T>,
    selectedSource: T,
    onSelectSource: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (T) -> String,
) {
    AperireButtonGroup(
        items = sources,
        selectedItem = selectedSource,
        onSelectItem = onSelectSource,
        variant = AperireButtonGroupVariant.Scrollable,
        enabled = enabled,
        containerColor = defaultListContainerColor(),
        itemLabel = label,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
internal fun RemoteLookupEmptyState(
    title: String,
    description: String?,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        AperireEmptyState(
            title = title,
            description = description,
            icon = AperireIcons.SearchOff,
            decoration = AperireEmptyStateDecoration.Catalog,
            tone = AperireEmptyStateTone.Neutral,
            compact = true,
            action = if (actionLabel != null && onAction != null) {
                {
                    FilledTonalButton(
                        onClick = onAction,
                        enabled = actionEnabled,
                        shape = PillShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    ) {
                        Text(text = actionLabel)
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
internal fun RemoteLookupErrorState(
    title: String,
    description: String?,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryEnabled: Boolean = true,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        AperireEmptyState(
            title = title,
            description = description,
            icon = AperireIcons.BrokenImage,
            decoration = AperireEmptyStateDecoration.Interrupted,
            tone = AperireEmptyStateTone.Error,
            compact = true,
            action = {
                FilledTonalButton(
                    onClick = onRetry,
                    enabled = retryEnabled,
                    shape = PillShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = retryLabel,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            },
        )
    }
}

@Composable
internal fun RemoteLookupSourceBadge(
    label: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun rememberRemoteShimmerPhaseProvider(): () -> Float {
    val transition = rememberInfiniteTransition(label = "remote_lookup_shimmer")
    val phaseState = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = SHIMMER_DURATION_MS,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "remote_lookup_shimmer_phase",
    )
    return remember(phaseState) { { phaseState.value } }
}

@Composable
internal fun Modifier.remoteSkeletonShimmer(
    phaseProvider: () -> Float,
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    sheenColor: Color? = null,
): Modifier {
    val isDark = MaterialTheme.colorScheme.isDark
    val sheenBase = sheenColor ?: if (isDark) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceBright
    val sheenAlpha = if (isDark) SHIMMER_DARK_ALPHA else SHIMMER_LIGHT_ALPHA
    val shimmerColors = remember(sheenBase, sheenAlpha) {
        listOf(Color.Transparent, sheenBase.copy(alpha = sheenAlpha), Color.Transparent)
    }
    return this.drawWithCache {
        val totalSpan = size.width * SHIMMER_COS + size.height * SHIMMER_SIN
        val band = (totalSpan * SHIMMER_BAND_RATIO).coerceAtLeast(1f)
        onDrawBehind {
            drawRect(color = baseColor)
            val phase = phaseProvider()
            val bandStart = lerp(-band, totalSpan, phase)
            val bandEnd = bandStart + band
            drawRect(
                brush = Brush.linearGradient(
                    colors = shimmerColors,
                    start = Offset(SHIMMER_COS * bandStart, SHIMMER_SIN * bandStart),
                    end = Offset(SHIMMER_COS * bandEnd, SHIMMER_SIN * bandEnd),
                ),
            )
        }
    }
}

@Composable
internal fun rememberDecodedRemoteImageState(
    url: String?,
    referer: String?,
    cache: LruCache<String, DecodedRemoteImage>,
    reqWidth: Int,
    reqHeight: Int,
    scaleMode: BitmapScaleMode,
    onLoadPreviewBytes: (suspend (url: String, referer: String?) -> ByteArray?)?,
): RemoteImageLoadState {
    val loadState by produceState<RemoteImageLoadState>(
        initialValue = when {
            url.isNullOrBlank() || onLoadPreviewBytes == null -> RemoteImageLoadState.Failed
            else -> cache[url]?.let { RemoteImageLoadState.Loaded(it) } ?: RemoteImageLoadState.Loading
        },
        key1 = url,
        key2 = onLoadPreviewBytes,
    ) {
        if (value is RemoteImageLoadState.Loaded || url.isNullOrBlank() || onLoadPreviewBytes == null) {
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            val bytes = onLoadPreviewBytes(url, referer) ?: return@withContext null
            decodeRemoteImageWithBounds(
                bytes = bytes,
                reqWidth = reqWidth,
                reqHeight = reqHeight,
                scaleMode = scaleMode,
            )?.also { cache.put(url, it) }
        }
        value = if (decoded != null) {
            RemoteImageLoadState.Loaded(decoded)
        } else {
            RemoteImageLoadState.Failed
        }
    }
    return loadState
}

@Composable
internal fun RemoteLookupImageBox(
    loadState: RemoteImageLoadState,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    fallbackIcon: ImageVector = AperireIcons.Book,
    fallbackIconSize: Dp = 20.dp,
    borderWidth: Dp = 0.5.dp,
    contentScale: ContentScale = ContentScale.Crop,
    shimmerPhaseProvider: (() -> Float)? = null,
) {
    val resolvedPhaseProvider = when {
        loadState !is RemoteImageLoadState.Loading -> null
        shimmerPhaseProvider != null -> shimmerPhaseProvider
        else -> rememberRemoteShimmerPhaseProvider()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        AnimatedContent(
            targetState = loadState,
            transitionSpec = { MotionTokens.crossfadeTransition() },
            contentKey = { state -> state::class },
            label = "remote_lookup_image_fade",
            modifier = Modifier.fillMaxSize(),
        ) { state ->
            when (state) {
                is RemoteImageLoadState.Loaded -> {
                    Image(
                        bitmap = state.image.bitmap,
                        contentDescription = contentDescription,
                        contentScale = contentScale,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                RemoteImageLoadState.Loading -> {
                    val phaseProvider = resolvedPhaseProvider ?: rememberRemoteShimmerPhaseProvider()
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .remoteSkeletonShimmer(phaseProvider = phaseProvider),
                    )
                }
                RemoteImageLoadState.Failed -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.size(fallbackIconSize),
                        )
                    }
                }
            }
        }
        if (borderWidth > 0.dp) {
            Surface(
                shape = shape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                border = BorderStroke(
                    width = borderWidth,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier.fillMaxSize(),
            ) {}
        }
    }
}

internal fun decodeRemoteImageWithBounds(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int,
    scaleMode: BitmapScaleMode = BitmapScaleMode.FILL,
): DecodedRemoteImage? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val bitmap = BookStorageHelper.decodeSampledBitmap(
        bytes = bytes,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        scaleMode = scaleMode,
    )?.asImageBitmap() ?: return null
    val rawWidth = bounds.outWidth.takeIf { it > 0 } ?: bitmap.width
    val rawHeight = bounds.outHeight.takeIf { it > 0 } ?: bitmap.height
    return DecodedRemoteImage(
        bitmap = bitmap,
        sourceWidth = rawWidth,
        sourceHeight = rawHeight,
    )
}
