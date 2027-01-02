
package com.dollchestra.aperire.ui.components.book

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.collection.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.graphics.createBitmap
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.components.showToast
import com.dollchestra.aperire.data.storage.BitmapScaleMode
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.data.storage.ImageBackdropKind
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuAction
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuActionGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuGroupDivider
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.NavigationBackGestureHandler
import com.dollchestra.aperire.ui.designsystem.kit.aperireSkeletonShimmer
import com.dollchestra.aperire.ui.designsystem.kit.rememberAperireShimmerPhase
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.PopoverDirection
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

// region 1. 入口、锚点注册表与对外契约

const val BOOK_COVER_VIRTUAL_URL = "aperire://cover"

private const val VIEWER_BACKDROP_MAX_ALPHA = 1.0f
private const val VIEWER_BACKDROP_DISMISS_FACTOR = 0.75f
private const val VIEWER_HUD_FADE_END = 0.35f
private const val VIEWER_BACKDROP_SCALE_FACTOR = 0.14f
private const val FLIGHT_VISIBILITY_THRESHOLD = 0.001f
private const val ENTRY_BITMAP_WAIT_TIMEOUT_MS = 80L
private const val FALLBACK_ENTER_START_SCALE = 0.90f
private const val FALLBACK_EXIT_END_SCALE = 0.84f
private const val FULL_BITMAP_CACHE_SIZE = 8
private const val THUMB_BITMAP_CACHE_SIZE = 64
private const val FULL_IMAGE_MAX_DIMENSION_PX = 4096
private val GALLERY_THUMB_WIDTH = 54.dp
private val GALLERY_THUMB_HEIGHT = 74.dp
private const val GALLERY_THUMB_SELECTED_SCALE = 1.06f
private const val GALLERY_THUMB_UNSELECTED_SCALE = 0.92f
private const val GALLERY_THUMB_UNSELECTED_SCRIM_ALPHA = 0.28f
private val ViewerHudBackground = Color.Black.copy(alpha = 0.56f)
private val ViewerAltTagBackground = Color.Black.copy(alpha = 0.62f)
private val ViewerThumbnailBorderColor = Color.White.copy(alpha = 0.28f)
private val ViewerPageCounterTextColor = Color.White.copy(alpha = 0.90f)
private val ViewerContentColor = Color.White
private const val DEFAULT_UNKNOWN_IMAGE_ASPECT_RATIO = 1f
private val ViewerMenuWidth = 224.dp
private val ViewerMenuSurfaceColor = Color(0xFF1E1F22)
private val ViewerMenuOutlineColor = Color.White.copy(alpha = 0.45f)
private val ViewerMenuMutedContentColor = Color.White.copy(alpha = 0.68f)
private val ViewerMenuSegmentTrackColor = Color.White.copy(alpha = 0.08f)
private val ViewerMenuSegmentSelectedColor = Color.White.copy(alpha = 0.20f)
private val ViewerMenuSegmentSelectedBorderColor = Color.White.copy(alpha = 0.34f)
private val ViewerHudDarkColorScheme = darkColorScheme(
    surfaceContainerHigh = ViewerMenuSurfaceColor,
    onSurface = ViewerContentColor,
    onSurfaceVariant = ViewerMenuMutedContentColor,
    outlineVariant = ViewerMenuOutlineColor
)

private val ViewerFlightSpring: FiniteAnimationSpec<Float> = spring(
    dampingRatio = 0.90f,
    stiffness = 1500f,
    visibilityThreshold = FLIGHT_VISIBILITY_THRESHOLD
)

// 中性无偏色画板令牌：独立于动态取色，确保黑线透明图/SVG 色彩准确与暗夜护眼反差。
internal object GalleryArtboardTokens {
    val LightThemePaper = Color(0xFFFAF8F4)
    val DarkThemePaper = Color(0xFFEAE7E0)
    val DarkMatteSurface = Color(0xFF1A1B1E)
    val DarkInvertSurface = Color(0xFF141518)
    val CheckerboardLight = Color(0xFFE6E6EA)
    val CheckerboardDark = Color(0xFFCFD0D6)
    val FullscreenCornerRadius = 12.dp
    val FullscreenPadding = 12.dp
    val ThumbnailPadding = 4.dp
    val DetailCardPadding = 6.dp
    val CheckerTileSize = 10.dp

    // 等价于 invert + hue-rotate(180deg) + 柔和峰值亮度 235，保留彩色线条色相并将黑线转为护眼柔白。
    val SmartDarkInvertColorFilter: ColorFilter = ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.528f, -1.316f, -0.132f, 0f, 235f,
                -0.392f, -0.396f, -0.132f, 0f, 235f,
                -0.392f, -1.316f, 0.788f, 0f, 235f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )

    fun paperColor(isDarkTheme: Boolean): Color =
        if (isDarkTheme) DarkThemePaper else LightThemePaper
}

enum class TransparentCanvasMode {
    Paper,
    DarkInvert,
    Checkerboard,
    DarkMatte
}

private val ViewerCanvasModeOptions: List<TransparentCanvasMode> = listOf(
    TransparentCanvasMode.Paper,
    TransparentCanvasMode.DarkMatte,
    TransparentCanvasMode.DarkInvert,
    TransparentCanvasMode.Checkerboard
)

data class DecodedGalleryImage(
    val bitmap: ImageBitmap,
    val backdropKind: ImageBackdropKind
)

@Serializable
data class BookImagePreview(
    val url: String,
    val alt: String? = null,
    val width: Int = 0,
    val height: Int = 0
)

private val ViewerFlatRectShape: CornerBasedShape = RoundedCornerShape(0.dp)

/**
 * 触发全屏看图时的源视觉锚点，复用源卡片的 [CornerBasedShape] 与 [backdropKind] 保证起止转场无缝一致。
 */
data class BookImageAnchor(
    val rectInRoot: Rect,
    val shape: CornerBasedShape = ViewerFlatRectShape,
    val placeholder: ImageBitmap? = null,
    val backdropKind: ImageBackdropKind = ImageBackdropKind.Opaque
)

fun bookCoverAnchorKey(bookId: Long): String = "cover_$bookId"

fun bookIllustrationAnchorKey(
    bookId: Long,
    chapterIndex: Int,
    blockIndex: Int,
    path: String
): String = "${bookId}_${chapterIndex}_${blockIndex}_${ReaderPathMath.normalizePath(path)}"

fun bookIllustrationAnchorKey(bookId: Long, illustration: BookIllustration): String =
    bookIllustrationAnchorKey(bookId, illustration.chapterIndex, illustration.blockIndex, illustration.path)

private class BookImageAnchorEntry(
    var coordinates: LayoutCoordinates,
    var shape: CornerBasedShape,
    var placeholderProvider: () -> ImageBitmap?,
    var backdropKindProvider: () -> ImageBackdropKind
)

/**
 * 页内轻量图片锚点坐标表：仅在布局回调与转场起止瞬间读写边界，零列表滑动重组开销。
 */
@Stable
class BookImageAnchorRegistry {
    private val entries = LinkedHashMap<String, BookImageAnchorEntry>()

    var activeHiddenKey by mutableStateOf<String?>(null)
        internal set

    fun register(
        key: String,
        coordinates: LayoutCoordinates,
        shape: CornerBasedShape = ViewerFlatRectShape,
        placeholderProvider: () -> ImageBitmap? = { null },
        backdropKindProvider: () -> ImageBackdropKind = { ImageBackdropKind.Opaque }
    ) {
        val existing = entries[key]
        if (existing != null) {
            existing.coordinates = coordinates
            existing.shape = shape
            existing.placeholderProvider = placeholderProvider
            existing.backdropKindProvider = backdropKindProvider
        } else {
            entries[key] = BookImageAnchorEntry(
                coordinates = coordinates,
                shape = shape,
                placeholderProvider = placeholderProvider,
                backdropKindProvider = backdropKindProvider
            )
        }
    }

    fun unregister(key: String, coordinates: LayoutCoordinates? = null) {
        val existing = entries[key] ?: return
        if (coordinates == null || existing.coordinates === coordinates) {
            entries.remove(key)
        }
    }

    fun resolve(key: String): BookImageAnchor? {
        val entry = entries[key] ?: return null
        val coords = entry.coordinates
        if (!coords.isAttached) return null
        val rect = coords.boundsInRoot()
        if (rect.width <= 1f || rect.height <= 1f) return null
        return BookImageAnchor(
            rectInRoot = rect,
            shape = entry.shape,
            placeholder = entry.placeholderProvider(),
            backdropKind = entry.backdropKindProvider()
        )
    }
}

/**
 * 根据转场进度 [progressProvider]（0=源卡片，1=全屏直角）以二次收敛曲线平滑缩放 [sourceShape] 四角半径。
 */
internal class MorphingAnchorShape(
    private val sourceShape: CornerBasedShape,
    private val progressProvider: () -> Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val p = progressProvider().coerceIn(0f, 1f)
        val shapeFactor = (1f - p) * (1f - p)
        if (shapeFactor <= FLIGHT_VISIBILITY_THRESHOLD) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }
        val topStart = sourceShape.topStart.toPx(size, density) * shapeFactor
        val topEnd = sourceShape.topEnd.toPx(size, density) * shapeFactor
        val bottomEnd = sourceShape.bottomEnd.toPx(size, density) * shapeFactor
        val bottomStart = sourceShape.bottomStart.toPx(size, density) * shapeFactor
        val maxCorner = maxOf(topStart, topEnd, bottomEnd, bottomStart)
        if (maxCorner <= 0.1f) {
            return Outline.Rectangle(Rect(Offset.Zero, size))
        }
        val isLtr = layoutDirection == LayoutDirection.Ltr
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = CornerRadius(if (isLtr) topStart else topEnd),
                topRightCornerRadius = CornerRadius(if (isLtr) topEnd else topStart),
                bottomRightCornerRadius = CornerRadius(if (isLtr) bottomEnd else bottomStart),
                bottomLeftCornerRadius = CornerRadius(if (isLtr) bottomStart else bottomEnd)
            )
        )
    }
}

private enum class ViewerTransitionPhase {
    Closed,
    Entering,
    Open,
    Exiting
}

private data class ActiveFlightSnapshot(
    val item: GalleryImageItem,
    val anchor: BookImageAnchor?,
    val startRectLocal: Rect?,
    val dismissProgress: Float = 0f
)

@Stable
private class GalleryImageCache(maxEntries: Int) {
    private val cache = LruCache<String, DecodedGalleryImage>(maxEntries)
    private val inFlight = ConcurrentHashMap<String, Deferred<DecodedGalleryImage?>>()

    operator fun get(key: String): DecodedGalleryImage? = cache[key]

    suspend fun getOrDecode(
        key: String,
        scope: CoroutineScope,
        decode: suspend () -> DecodedGalleryImage?
    ): DecodedGalleryImage? {
        cache[key]?.let { return it }
        inFlight[key]?.let { return it.await() }
        val created = scope.async(Dispatchers.IO, start = CoroutineStart.LAZY) {
            decode()?.also { cache.put(key, it) }
        }
        val active = inFlight.putIfAbsent(key, created) ?: created
        if (active === created) {
            created.invokeOnCompletion { inFlight.remove(key, created) }
            created.start()
        } else {
            created.cancel()
        }
        return active.await()
    }

    fun clear() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        cache.evictAll()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookImageViewer(
    preview: BookImagePreview?,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bookId: Long = 0L,
    book: Book? = null,
    isFirstChapterCover: Boolean = false,
    illustrations: List<BookIllustration> = emptyList(),
    currentChapterIndex: Int = 0,
    currentChapterTitle: String = "",
    onJumpToLocation: ((chapterIndex: Int, blockIndex: Int, imagePath: String) -> Unit)? = null,
    onSearchRemoteCovers: (suspend (query: String, source: CoverSearchSource) -> Result<List<RemoteCoverCandidate>>)? = null,
    onApplyCoverFromUri: (suspend (Uri) -> Result<Book>)? = null,
    onApplyCoverFromBytes: (suspend (ByteArray) -> Result<Book>)? = null,
    onApplyCoverFromRemoteCandidate: (suspend (RemoteCoverCandidate) -> Result<Book>)? = null,
    onRestoreOriginalCover: (suspend () -> Result<Book>)? = null,
    viewerState: GalleryViewerState = rememberGalleryViewerState(),
    anchorRegistry: BookImageAnchorRegistry? = null,
    initialSourceAnchor: BookImageAnchor? = null
) {
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val thumbnailCache = remember(bookId) { LruCache<String, DecodedGalleryImage>(THUMB_BITMAP_CACHE_SIZE) }
    val fullImageCache = remember(bookId) { GalleryImageCache(FULL_BITMAP_CACHE_SIZE) }
    val coverLabel = stringResource(R.string.reader_cover_label)

    val latestOnLoadImageBytes by rememberUpdatedState(onLoadImageBytes)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val latestInitialSourceAnchor by rememberUpdatedState(initialSourceAnchor)

    var retainedPreview by remember { mutableStateOf<BookImagePreview?>(null) }
    var phase by remember { mutableStateOf(ViewerTransitionPhase.Closed) }
    val transitionProgress = remember { Animatable(0f) }
    var activeFlight by remember { mutableStateOf<ActiveFlightSnapshot?>(null) }
    var activeFlightImage by remember { mutableStateOf<DecodedGalleryImage?>(null) }
    var openedAnchorKey by remember { mutableStateOf<String?>(null) }
    var canvasModeOverride by remember(bookId) { mutableStateOf<TransparentCanvasMode?>(null) }
    var currentPageBackdropKind by remember { mutableStateOf(ImageBackdropKind.Opaque) }

    val windowContainerSize = LocalWindowInfo.current.containerSize
    var viewerOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var viewerSize by remember { mutableStateOf(windowContainerSize) }

    var showCoverCustomizer by remember(retainedPreview != null) { mutableStateOf(false) }
    var isApplyingCover by remember(retainedPreview != null) { mutableStateOf(false) }
    var applyingCandidateId by remember(retainedPreview != null) { mutableStateOf<String?>(null) }

    fun runCoverAction(
        candidateId: String? = null,
        successMsgRes: Int = R.string.reader_cover_updated,
        closeSheetOnSuccess: Boolean = true,
        action: suspend () -> Boolean
    ) {
        if (isApplyingCover) return
        scope.launch {
            isApplyingCover = true
            applyingCandidateId = candidateId
            val success = action()
            isApplyingCover = false
            applyingCandidateId = null
            if (success && closeSheetOnSuccess) {
                showCoverCustomizer = false
            }
            val msgRes = if (success) successMsgRes else R.string.reader_cover_update_failed
            context.showToast(currentResources.getString(msgRes))
        }
    }

    val localCoverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || onApplyCoverFromUri == null) return@rememberLauncherForActivityResult
        runCoverAction { onApplyCoverFromUri(uri).isSuccess }
    }

    DisposableEffect(bookId, thumbnailCache, fullImageCache, anchorRegistry) {
        onDispose {
            thumbnailCache.evictAll()
            fullImageCache.clear()
            anchorRegistry?.activeHiddenKey = null
        }
    }

    val activeCoverPath = book?.coverPath
    val effectivePreview = preview ?: retainedPreview
    val (galleryItems, initialIndex) = remember(
        effectivePreview,
        bookId,
        activeCoverPath,
        isFirstChapterCover,
        coverLabel,
        illustrations,
        currentChapterIndex,
        currentChapterTitle
    ) {
        if (effectivePreview == null) {
            emptyList<GalleryImageItem>() to 0
        } else {
            resolveGalleryItems(
                preview = effectivePreview,
                bookId = bookId,
                illustrations = illustrations,
                currentChapterIndex = currentChapterIndex,
                currentChapterTitle = currentChapterTitle,
                coverPath = activeCoverPath,
                coverLabel = coverLabel,
                isFirstChapterCover = isFirstChapterCover
            )
        }
    }

    fun resolveAnchorForKey(anchorKey: String, allowInitialFallback: Boolean): BookImageAnchor? {
        anchorRegistry?.resolve(anchorKey)?.let { return it }
        return if (allowInitialFallback) latestInitialSourceAnchor else null
    }

    fun resetClosedState() {
        phase = ViewerTransitionPhase.Closed
        retainedPreview = null
        activeFlight = null
        activeFlightImage = null
        openedAnchorKey = null
        currentPageBackdropKind = ImageBackdropKind.Opaque
        anchorRegistry?.activeHiddenKey = null
        showCoverCustomizer = false
        isApplyingCover = false
        applyingCandidateId = null
        viewerState.resetAll()
        thumbnailCache.evictAll()
        fullImageCache.clear()
    }

    LaunchedEffect(preview) {
        if (preview != null) {
            val isFreshOpen = retainedPreview == null ||
                phase == ViewerTransitionPhase.Closed ||
                phase == ViewerTransitionPhase.Exiting
            retainedPreview = preview
            if (isFreshOpen) {
                val targetItem = galleryItems.getOrNull(initialIndex)
                if (targetItem == null) {
                    resetClosedState()
                    return@LaunchedEffect
                }
                openedAnchorKey = targetItem.anchorKey
                val entryAnchor = resolveAnchorForKey(targetItem.anchorKey, allowInitialFallback = true)
                activeFlight = ActiveFlightSnapshot(
                    item = targetItem,
                    anchor = entryAnchor,
                    startRectLocal = null,
                )

                val cachedFull = fullImageCache[targetItem.key]
                val initialImage = cachedFull ?: entryAnchor?.placeholder?.let {
                    DecodedGalleryImage(it, entryAnchor.backdropKind)
                }
                activeFlightImage = initialImage
                currentPageBackdropKind = initialImage?.backdropKind
                    ?: entryAnchor?.backdropKind
                    ?: ImageBackdropKind.Opaque
                anchorRegistry?.activeHiddenKey = targetItem.anchorKey

                if (cachedFull == null) {
                    val loader = latestOnLoadImageBytes
                    if (initialImage == null) {
                        val decoded = withTimeoutOrNull(ENTRY_BITMAP_WAIT_TIMEOUT_MS) {
                            fullImageCache.getOrDecode(targetItem.key, scope) {
                                decodeFullGalleryImage(targetItem, loader)
                            }
                        }
                        if (decoded != null) {
                            activeFlightImage = decoded
                            currentPageBackdropKind = decoded.backdropKind
                        }
                    } else {
                        scope.launch {
                            val decoded = fullImageCache.getOrDecode(targetItem.key, scope) {
                                decodeFullGalleryImage(targetItem, loader)
                            }
                            if (decoded != null && activeFlight?.item?.key == targetItem.key) {
                                activeFlightImage = decoded
                                currentPageBackdropKind = decoded.backdropKind
                            }
                        }
                    }
                }

                phase = ViewerTransitionPhase.Entering
                transitionProgress.snapTo(0f)
                // 等待首帧组合与布局落盘，防止首帧耗时吞掉弹簧动画前段
                withFrameNanos { }
                try {
                    transitionProgress.animateTo(1f, ViewerFlightSpring)
                    if (phase == ViewerTransitionPhase.Entering) {
                        phase = ViewerTransitionPhase.Open
                        activeFlight = null
                        activeFlightImage = null
                    }
                } catch (ce: CancellationException) {
                    throw ce
                }
            }
        } else if (phase != ViewerTransitionPhase.Exiting && phase != ViewerTransitionPhase.Closed) {
            resetClosedState()
        }
    }

    if (phase == ViewerTransitionPhase.Closed || effectivePreview == null || galleryItems.isEmpty()) {
        return
    }

    val clampedInitialPage = initialIndex.coerceIn(0, (galleryItems.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = clampedInitialPage,
        pageCount = { galleryItems.size }
    )
    val thumbnailListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (clampedInitialPage - 2).coerceAtLeast(0)
    )

    var showHud by remember(effectivePreview.url) { mutableStateOf(true) }
    var showOverflowMenu by remember(effectivePreview.url) { mutableStateOf(false) }
    val tapHudAlphaState = animateFloatAsState(
        targetValue = if (showHud) 1f else 0f,
        animationSpec = tween(160),
        label = "viewer_tap_hud_alpha"
    )
    var hasAlignedFullGallery by remember(effectivePreview.url) { mutableStateOf(false) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }
    var dismissReboundJob by remember { mutableStateOf<Job?>(null) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveBackReboundJob by remember { mutableStateOf<Job?>(null) }
    var predictiveSwipeEdge by remember { mutableIntStateOf(NavigationEvent.EDGE_LEFT) }

    val dismissThresholdPx = with(density) { 110.dp.toPx() }
    val currentItem = galleryItems.getOrNull(pagerState.currentPage)

    fun combinedDismissProgress(): Float {
        val pull = (dismissDragY / dismissThresholdPx).coerceIn(0f, 1f)
        return maxOf(pull, predictiveBackProgress)
    }

    fun currentDismissProgress(): Float = when (phase) {
        ViewerTransitionPhase.Open -> combinedDismissProgress()
        ViewerTransitionPhase.Exiting -> activeFlight?.dismissProgress ?: 0f
        else -> 0f
    }

    fun resolveBackdropAlpha(): Float {
        val opacity = 1f - currentDismissProgress() * VIEWER_BACKDROP_DISMISS_FACTOR
        return transitionProgress.value.coerceIn(0f, 1f) * opacity * VIEWER_BACKDROP_MAX_ALPHA
    }

    fun resolveHudProgress(): Float {
        val gestureAlpha = (1f - currentDismissProgress() / VIEWER_HUD_FADE_END).coerceIn(0f, 1f)
        return transitionProgress.value.coerceIn(0f, 1f) * gestureAlpha * tapHudAlphaState.value
    }

    val isPagerScrollEnabled by remember(phase) {
        derivedStateOf {
            phase == ViewerTransitionPhase.Open &&
                !viewerState.isCurrentPageZoomed &&
                dismissDragY <= 2f &&
                predictiveBackProgress <= 0.01f
        }
    }

    val hudInteractive by remember(phase, showHud) {
        derivedStateOf {
            phase == ViewerTransitionPhase.Open && showHud && combinedDismissProgress() < 0.175f
        }
    }

    fun animateDismissDragBack() {
        dismissReboundJob?.cancel()
        val start = dismissDragY
        if (start <= 0.5f) {
            dismissDragY = 0f
            return
        }
        dismissReboundJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) { value, _ ->
                dismissDragY = value
            }
        }
    }

    fun animatePredictiveBackCancel() {
        predictiveBackReboundJob?.cancel()
        val start = predictiveBackProgress
        if (start <= 0.005f) {
            predictiveBackProgress = 0f
            return
        }
        predictiveBackReboundJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) { value, _ ->
                predictiveBackProgress = value.coerceIn(0f, 1f)
            }
        }
    }

    fun requestDismiss() {
        if (phase == ViewerTransitionPhase.Exiting || phase == ViewerTransitionPhase.Closed) return
        val item = currentItem
        if (item == null) {
            resetClosedState()
            latestOnDismiss()
            return
        }
        dismissReboundJob?.cancel()
        predictiveBackReboundJob?.cancel()
        val canUseInitialFallback = item.anchorKey == openedAnchorKey
        val exitAnchor = resolveAnchorForKey(item.anchorKey, allowInitialFallback = canUseInitialFallback)
        val cachedFull = fullImageCache[item.key]
        val flightImg = cachedFull
            ?: exitAnchor?.placeholder?.let { DecodedGalleryImage(it, exitAnchor.backdropKind) }
            ?: activeFlightImage
        val aspectRatio = resolveItemAspectRatio(item, flightImg?.bitmap, exitAnchor?.rectInRoot)
        val baseRect = computeCenteredImageRect(viewerSize, aspectRatio)
        val containerCenter = Offset(viewerSize.width / 2f, viewerSize.height / 2f)
        val pageState = viewerState.getPageState(item.key)
        val dismissProgress = currentDismissProgress()
        val dragScale = 1f - dismissProgress * VIEWER_BACKDROP_SCALE_FACTOR
        val edgeDirection = if (predictiveSwipeEdge == NavigationEvent.EDGE_LEFT) 1f else -1f
        val predictiveTx = edgeDirection * predictiveBackProgress * with(density) { 36.dp.toPx() }
        val startRect = baseRect
            .transformAroundCenter(
                center = containerCenter,
                scale = pageState.scale,
                translateX = pageState.offsetX,
                translateY = pageState.offsetY
            )
            .transformAroundCenter(
                center = containerCenter,
                scale = dragScale,
                translateX = predictiveTx,
                translateY = dismissDragY
            )

        activeFlight = ActiveFlightSnapshot(
            item = item,
            anchor = exitAnchor,
            startRectLocal = startRect,
            dismissProgress = dismissProgress
        )
        activeFlightImage = flightImg
        anchorRegistry?.activeHiddenKey = if (exitAnchor != null) item.anchorKey else null
        showOverflowMenu = false
        showCoverCustomizer = false
        phase = ViewerTransitionPhase.Exiting

        scope.launch {
            try {
                val startProgress = transitionProgress.value.coerceIn(0f, 1f)
                transitionProgress.snapTo(startProgress)
                transitionProgress.animateTo(0f, ViewerFlightSpring)
            } finally {
                resetClosedState()
                latestOnDismiss()
            }
        }
    }

    NavigationBackGestureHandler(
        enabled = (phase == ViewerTransitionPhase.Open || phase == ViewerTransitionPhase.Entering) &&
            !showCoverCustomizer &&
            !showOverflowMenu,
        onBackStart = { event ->
            predictiveBackReboundJob?.cancel()
            predictiveBackProgress = event.progress
            predictiveSwipeEdge = event.swipeEdge
        },
        onBackProgress = { event ->
            predictiveBackReboundJob?.cancel()
            predictiveBackProgress = event.progress
            predictiveSwipeEdge = event.swipeEdge
        },
        onBackCancel = {
            animatePredictiveBackCancel()
        },
        onBackComplete = {
            requestDismiss()
        }
    )

    LaunchedEffect(effectivePreview.url, galleryItems.size, initialIndex) {
        viewerState.resetAll()
        dismissReboundJob?.cancel()
        predictiveBackReboundJob?.cancel()
        dismissDragY = 0f
        predictiveBackProgress = 0f
        if (galleryItems.isNotEmpty()) {
            val isFullList = galleryItems.size > 1
            if (!hasAlignedFullGallery || isFullList) {
                val targetPage = initialIndex.coerceIn(0, galleryItems.size - 1)
                val targetItem = galleryItems.getOrNull(targetPage)
                if (pagerState.currentPage != targetPage) {
                    pagerState.scrollToPage(targetPage)
                }
                if (targetItem != null) {
                    viewerState.selectPage(targetPage, targetItem.key)
                    currentPageBackdropKind = fullImageCache[targetItem.key]?.backdropKind
                        ?: ImageBackdropKind.Opaque
                }
                if (isFullList) {
                    hasAlignedFullGallery = true
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, galleryItems.size, phase) {
        showOverflowMenu = false
        val item = galleryItems.getOrNull(pagerState.currentPage)
        if (item != null) {
            viewerState.selectPage(pagerState.currentPage, item.key)
            val cachedBackdrop = fullImageCache[item.key]?.backdropKind
            if (cachedBackdrop != null) {
                currentPageBackdropKind = cachedBackdrop
            } else if (phase == ViewerTransitionPhase.Open) {
                currentPageBackdropKind = ImageBackdropKind.Opaque
            }
            if (phase == ViewerTransitionPhase.Open) {
                anchorRegistry?.activeHiddenKey = item.anchorKey
            }
        }
        if (galleryItems.size > 1) {
            val targetIndex = (pagerState.currentPage - 2).coerceAtLeast(0)
            thumbnailListState.animateScrollToItem(targetIndex)
        }
    }

    LaunchedEffect(showHud, phase) {
        if (!showHud || phase != ViewerTransitionPhase.Open) {
            showOverflowMenu = false
        }
    }

    val hasCoverCustomizerActions = onSearchRemoteCovers != null &&
        onApplyCoverFromRemoteCandidate != null &&
        onRestoreOriginalCover != null

    val isFlightActive = phase == ViewerTransitionPhase.Entering || phase == ViewerTransitionPhase.Exiting

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                viewerOriginInRoot = coords.positionInRoot()
                viewerSize = coords.size
            }
            .drawBehind {
                val alpha = resolveBackdropAlpha()
                if (alpha > FLIGHT_VISIBILITY_THRESHOLD) {
                    drawRect(Color.Black, alpha = alpha)
                }
            }
            .pointerInput(effectivePreview.url, phase) {
                if (phase != ViewerTransitionPhase.Open) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var isDraggingDismiss = false

                    do {
                        val event = awaitPointerEvent()
                        val count = event.changes.size
                        if (count > 1 || viewerState.isCurrentPageZoomed || pagerState.isScrollInProgress) {
                            if (isDraggingDismiss) {
                                isDraggingDismiss = false
                                animateDismissDragBack()
                            }
                            break
                        }

                        val change = event.changes.firstOrNull() ?: break
                        val deltaX = change.position.x - change.previousPosition.x
                        val deltaY = change.position.y - change.previousPosition.y

                        if (!isDraggingDismiss) {
                            if (abs(deltaX) > abs(deltaY) && abs(deltaX) > 6f) {
                                break
                            }
                            if (deltaY > 10f && dismissDragY <= 0f) {
                                showOverflowMenu = false
                                dismissReboundJob?.cancel()
                                isDraggingDismiss = true
                            }
                        }

                        if (isDraggingDismiss) {
                            change.consume()
                            dismissDragY = (dismissDragY + deltaY).coerceAtLeast(0f)
                        }
                    } while (event.changes.any { it.pressed })

                    if (isDraggingDismiss) {
                        if (dismissDragY >= dismissThresholdPx) {
                            requestDismiss()
                        } else {
                            animateDismissDragBack()
                        }
                    }
                }
            }
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = isPagerScrollEnabled,
            beyondViewportPageCount = 1,
            key = { page -> galleryItems[page].key },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (phase == ViewerTransitionPhase.Open) 1f else 0f
                    val dragScale = 1f - combinedDismissProgress() * VIEWER_BACKDROP_SCALE_FACTOR
                    scaleX = dragScale
                    scaleY = dragScale
                    val edgeDirection = if (predictiveSwipeEdge == NavigationEvent.EDGE_LEFT) 1f else -1f
                    translationX = edgeDirection * predictiveBackProgress * 36.dp.toPx()
                    translationY = dismissDragY
                }
        ) { pageIndex ->
            val item = galleryItems[pageIndex]
            val isSelectedPage = pagerState.currentPage == pageIndex
            val pageState = viewerState.getPageState(item.key)
            GalleryZoomablePage(
                item = item,
                isSelectedPage = isSelectedPage,
                pageState = pageState,
                fullImageCache = fullImageCache,
                canvasModeOverride = canvasModeOverride,
                isDarkTheme = isDarkTheme,
                onLoadImageBytes = onLoadImageBytes,
                onResolveBackdrop = { kind ->
                    if (isSelectedPage) {
                        currentPageBackdropKind = kind
                    }
                },
                onToggleHud = {
                    if (phase != ViewerTransitionPhase.Open) return@GalleryZoomablePage
                    if (galleryItems.size > 1) {
                        showHud = !showHud
                    } else {
                        requestDismiss()
                    }
                }
            )
        }

        if (isFlightActive) {
            val flight = activeFlight
            if (flight != null && viewerSize.width > 0 && viewerSize.height > 0) {
                BookImageFlightOverlay(
                    flight = flight,
                    image = activeFlightImage,
                    canvasModeOverride = canvasModeOverride,
                    isDarkTheme = isDarkTheme,
                    isExiting = phase == ViewerTransitionPhase.Exiting,
                    viewerOriginInRoot = viewerOriginInRoot,
                    viewerSize = viewerSize,
                    progressProvider = { transitionProgress.value }
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    val p = resolveHudProgress()
                    alpha = p
                    translationY = -(1f - p) * 24.dp.toPx()
                }
                .windowInsetsPadding(
                    WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout)
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ViewerHudIconButton(
                icon = AperireIcons.Close,
                contentDescription = stringResource(R.string.reader_image_viewer_close),
                enabled = hudInteractive,
                onClick = { requestDismiss() }
            )

            Text(
                text = currentItem?.chapterTitle.orEmpty(),
                color = ViewerContentColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            )

            val showCanvasModeControls = currentPageBackdropKind != ImageBackdropKind.Opaque
            val activeCanvasMode = resolveEffectiveCanvasMode(canvasModeOverride)
            val canCustomizeCover = currentItem?.isCover == true &&
                book != null &&
                onApplyCoverFromUri != null &&
                onSearchRemoteCovers != null &&
                onApplyCoverFromRemoteCandidate != null &&
                onRestoreOriginalCover != null
            val canSetAsCover = currentItem != null && !currentItem.isCover && onApplyCoverFromBytes != null
            val hasOverflowMenu = canCustomizeCover || canSetAsCover || showCanvasModeControls

            if (onJumpToLocation != null && currentItem != null && !currentItem.isCover) {
                ViewerHudIconButton(
                    icon = AperireIcons.MyLocation,
                    contentDescription = stringResource(R.string.reader_image_jump_to_location),
                    enabled = hudInteractive,
                    onClick = {
                        showOverflowMenu = false
                        onJumpToLocation(
                            currentItem.chapterIndex,
                            currentItem.blockIndex,
                            currentItem.sourceUrlOrPath
                        )
                    }
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            ViewerHudIconButton(
                icon = AperireIcons.Download,
                contentDescription = stringResource(R.string.reader_image_save),
                enabled = hudInteractive,
                onClick = {
                    showOverflowMenu = false
                    val target = currentItem ?: return@ViewerHudIconButton
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) {
                            resolveImageBytes(target.sourceUrlOrPath, onLoadImageBytes)
                        }
                        val success = if (bytes != null && bytes.isNotEmpty()) {
                            val ext = resolveExtension(target.sourceUrlOrPath)
                            ReaderResourceStorage.saveImageToGallery(context, bytes, ext)
                        } else {
                            false
                        }
                        val msgRes = if (success) R.string.reader_image_saved else R.string.reader_image_save_failed
                        context.showToast(currentResources.getString(msgRes))
                    }
                }
            )

            if (hasOverflowMenu) {
                Spacer(modifier = Modifier.width(8.dp))
                Box {
                    ViewerHudIconButton(
                        icon = AperireIcons.MoreVert,
                        contentDescription = stringResource(R.string.reader_image_more_actions),
                        enabled = hudInteractive,
                        onClick = { showOverflowMenu = !showOverflowMenu }
                    )

                    ViewerOverflowMenu(
                        expanded = showOverflowMenu && hudInteractive,
                        onDismissRequest = { showOverflowMenu = false },
                        canCustomizeCover = canCustomizeCover,
                        canSetAsCover = canSetAsCover,
                        showCanvasModeControls = showCanvasModeControls,
                        activeCanvasMode = activeCanvasMode,
                        isApplyingCover = isApplyingCover,
                        onCustomizeCover = {
                            showOverflowMenu = false
                            showCoverCustomizer = true
                        },
                        onSetAsCover = {
                            showOverflowMenu = false
                            val target = currentItem ?: return@ViewerOverflowMenu
                            val applyCover = onApplyCoverFromBytes ?: return@ViewerOverflowMenu
                            runCoverAction(closeSheetOnSuccess = false) {
                                val bytes = withContext(Dispatchers.IO) {
                                    resolveImageBytes(target.sourceUrlOrPath, onLoadImageBytes)
                                }
                                bytes != null && bytes.isNotEmpty() && applyCover(bytes).isSuccess
                            }
                        },
                        onSelectCanvasMode = { mode ->
                            canvasModeOverride = mode
                        }
                    )
                }
            }
        }

        if (!currentItem?.alt.isNullOrBlank() || galleryItems.size > 1) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = resolveHudProgress()
                        alpha = p
                        translationY = (1f - p) * 28.dp.toPx()
                    }
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (galleryItems.size > 1) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(18.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(ViewerHudBackground)
                            .padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.reader_gallery_page_counter,
                                pagerState.currentPage + 1,
                                galleryItems.size
                            ),
                            color = ViewerPageCounterTextColor,
                            fontSize = 10.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (!currentItem?.alt.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(ViewerAltTagBackground)
                            .padding(horizontal = 16.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = currentItem.alt.orEmpty(),
                            color = ViewerContentColor,
                            fontSize = 13.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (galleryItems.size > 1) {
                    LazyRow(
                        state = thumbnailListState,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(
                            items = galleryItems,
                            key = { _, item -> item.key }
                        ) { index, item ->
                            GalleryThumbnailCard(
                                item = item,
                                isSelected = index == pagerState.currentPage,
                                isDarkTheme = isDarkTheme,
                                thumbnailCache = thumbnailCache,
                                onLoadImageBytes = onLoadImageBytes,
                                onClick = {
                                    if (!hudInteractive) return@GalleryThumbnailCard
                                    scope.launch {
                                        pagerState.animateScrollToPage(index)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (book != null && hasCoverCustomizerActions) {
            BookCoverCustomizerSheet(
                visible = showCoverCustomizer,
                book = book,
                isApplyingCover = isApplyingCover,
                applyingCandidateId = applyingCandidateId,
                onPickLocalImage = {
                    localCoverPickerLauncher.launch(arrayOf("image/*"))
                },
                onRestoreOriginalCover = {
                    runCoverAction(successMsgRes = R.string.reader_cover_restored) {
                        onRestoreOriginalCover().isSuccess
                    }
                },
                onSearchRemoteCovers = onSearchRemoteCovers,
                onSelectRemoteCandidate = { candidate ->
                    runCoverAction(candidateId = candidate.id) {
                        onApplyCoverFromRemoteCandidate(candidate).isSuccess
                    }
                },
                onDismiss = { showCoverCustomizer = false }
            )
        }
    }
}

@Composable
private fun ViewerHudIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    FilledTonalIconButton(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        shape = CircleShape,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = ViewerHudBackground,
            contentColor = ViewerContentColor,
            disabledContainerColor = ViewerHudBackground,
            disabledContentColor = ViewerContentColor
        )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription
        )
    }
}

@Composable
private fun ViewerOverflowMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    canCustomizeCover: Boolean,
    canSetAsCover: Boolean,
    showCanvasModeControls: Boolean,
    activeCanvasMode: TransparentCanvasMode,
    isApplyingCover: Boolean,
    onCustomizeCover: () -> Unit,
    onSetAsCover: () -> Unit,
    onSelectCanvasMode: (TransparentCanvasMode) -> Unit
) {
    val hasCoverAction = canCustomizeCover || canSetAsCover
    MaterialTheme(colorScheme = ViewerHudDarkColorScheme) {
        AperirePopoverMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            direction = PopoverDirection.Below,
            alignment = PopoverAlignment.End,
            width = ViewerMenuWidth,
        ) {
            val groupCount = if (showCanvasModeControls && hasCoverAction) 2 else 1
            if (hasCoverAction) {
                AperireMenuActionGroup(
                    actions = listOf(
                        AperireMenuAction(
                            label = stringResource(
                                if (canCustomizeCover) R.string.reader_cover_customize else R.string.reader_cover_set_as_cover,
                            ),
                            onClick = if (canCustomizeCover) onCustomizeCover else onSetAsCover,
                            icon = AperireIcons.AddPhotoAlternate,
                            enabled = !isApplyingCover,
                        ),
                    ),
                    groupIndex = 0,
                    groupCount = groupCount,
                )
            }
            if (showCanvasModeControls) {
                if (hasCoverAction) {
                    AperireMenuGroupDivider()
                }
                AperireMenuGroup(shapes = MenuDefaults.groupShape(index = if (hasCoverAction) 1 else 0, count = groupCount)) {
                    ViewerCanvasBackdropStrip(
                        activeMode = activeCanvasMode,
                        onSelectMode = onSelectCanvasMode,
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerCanvasBackdropStrip(
    activeMode: TransparentCanvasMode,
    onSelectMode: (TransparentCanvasMode) -> Unit
) {
    val haptics = AperireHaptics.current
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.reader_image_canvas_backdrop),
                style = MaterialTheme.typography.labelMedium,
                color = ViewerMenuMutedContentColor,
                maxLines = 1
            )
            Text(
                text = stringResource(activeMode.labelRes()),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = ViewerContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ViewerMenuSegmentTrackColor)
                .padding(3.dp)
        ) {
            ViewerCanvasModeOptions.forEach { mode ->
                val isSelected = mode == activeMode
                val itemShape = RoundedCornerShape(9.dp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(itemShape)
                        .background(if (isSelected) ViewerMenuSegmentSelectedColor else Color.Transparent)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = ViewerMenuSegmentSelectedBorderColor,
                                    shape = itemShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .semantics { semanticsSelected = isSelected }
                        .clickable(role = Role.RadioButton) {
                            if (!isSelected) {
                                haptics.click()
                                onSelectMode(mode)
                            }
                        }
                ) {
                    Icon(
                        imageVector = mode.icon(),
                        contentDescription = stringResource(mode.labelRes()),
                        tint = if (isSelected) ViewerContentColor else ViewerMenuMutedContentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// endregion

// region 2. 状态机与手势控制

data class GalleryTransformTarget(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float
)

@Stable
class GalleryPageState {
    var scale by mutableFloatStateOf(DEFAULT_SCALE)
        internal set

    var offsetX by mutableFloatStateOf(0f)
        internal set

    var offsetY by mutableFloatStateOf(0f)
        internal set

    val isZoomed: Boolean
        get() = scale > ZOOMED_THRESHOLD

    fun reset() {
        scale = DEFAULT_SCALE
        offsetX = 0f
        offsetY = 0f
    }

    fun setTransform(
        newScale: Float,
        newOffsetX: Float,
        newOffsetY: Float,
        viewportSize: Size? = null
    ) {
        val clampedScale = newScale.coerceIn(MIN_SCALE, MAX_SCALE)
        if (clampedScale <= ZOOMED_THRESHOLD) {
            reset()
            return
        }
        scale = clampedScale
        if (viewportSize != null && viewportSize.width > 0f && viewportSize.height > 0f) {
            val maxOffsetX = (viewportSize.width * (clampedScale - 1f)) / 2f
            val maxOffsetY = (viewportSize.height * (clampedScale - 1f)) / 2f
            offsetX = newOffsetX.coerceIn(-maxOffsetX, maxOffsetX)
            offsetY = newOffsetY.coerceIn(-maxOffsetY, maxOffsetY)
        } else {
            offsetX = newOffsetX
            offsetY = newOffsetY
        }
    }

    suspend fun animateTransformTo(
        targetScale: Float,
        targetX: Float,
        targetY: Float,
        animationSpec: AnimationSpec<Float> = spring(stiffness = Spring.StiffnessMediumLow)
    ) {
        val startScale = scale
        val startX = offsetX
        val startY = offsetY
        val progress = Animatable(0f)
        progress.animateTo(1f, animationSpec) {
            val f = value
            scale = startScale + (targetScale - startScale) * f
            offsetX = startX + (targetX - startX) * f
            offsetY = startY + (targetY - startY) * f
        }
        scale = targetScale
        offsetX = targetX
        offsetY = targetY
    }

    fun calculateDoubleTapTarget(
        tapOffset: Offset,
        viewportSize: Size,
        targetScale: Float = DOUBLE_TAP_SCALE
    ): GalleryTransformTarget {
        if (scale > DOUBLE_TAP_ZOOM_THRESHOLD) {
            return GalleryTransformTarget(scale = DEFAULT_SCALE, offsetX = 0f, offsetY = 0f)
        }
        val clampedScale = targetScale.coerceIn(MIN_SCALE, MAX_SCALE)
        val centerX = viewportSize.width / 2f
        val centerY = viewportSize.height / 2f
        val maxOffsetX = (viewportSize.width * (clampedScale - 1f)) / 2f
        val maxOffsetY = (viewportSize.height * (clampedScale - 1f)) / 2f
        val targetOffsetX = ((centerX - tapOffset.x) * (clampedScale - 1f))
            .coerceIn(-maxOffsetX, maxOffsetX)
        val targetOffsetY = ((centerY - tapOffset.y) * (clampedScale - 1f))
            .coerceIn(-maxOffsetY, maxOffsetY)
        return GalleryTransformTarget(
            scale = clampedScale,
            offsetX = targetOffsetX,
            offsetY = targetOffsetY
        )
    }

    fun toggleDoubleTap(
        tapOffset: Offset,
        viewportSize: Size,
        targetScale: Float = DOUBLE_TAP_SCALE
    ): GalleryTransformTarget {
        val target = calculateDoubleTapTarget(tapOffset, viewportSize, targetScale)
        scale = target.scale
        offsetX = target.offsetX
        offsetY = target.offsetY
        return target
    }

    fun onGestureTransform(
        zoomChange: Float,
        panChange: Offset,
        centroid: Offset,
        viewportSize: Size
    ) {
        val oldScale = scale
        val newScale = (oldScale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
        val effectiveZoom = if (oldScale > 0f) newScale / oldScale else 1f

        val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
        val focalX = if (centroid != Offset.Unspecified) centroid.x - center.x else 0f
        val focalY = if (centroid != Offset.Unspecified) centroid.y - center.y else 0f

        val maxOffsetX = (viewportSize.width * (newScale - 1f)) / 2f
        val maxOffsetY = (viewportSize.height * (newScale - 1f)) / 2f

        if (newScale > 1.01f) {
            val rawOffsetX = focalX * (1f - effectiveZoom) + offsetX * effectiveZoom + panChange.x
            val rawOffsetY = focalY * (1f - effectiveZoom) + offsetY * effectiveZoom + panChange.y
            offsetX = rawOffsetX.coerceIn(-maxOffsetX, maxOffsetX)
            offsetY = rawOffsetY.coerceIn(-maxOffsetY, maxOffsetY)
        } else {
            offsetX = 0f
            offsetY = 0f
        }
        scale = newScale
    }

    fun onGestureFinished() {
        if (scale <= ZOOMED_THRESHOLD) {
            reset()
        }
    }

    companion object {
        const val DEFAULT_SCALE = 1.0f
        const val MIN_SCALE = 1.0f
        const val MAX_SCALE = 5.0f
        const val DOUBLE_TAP_SCALE = 2.5f
        const val ZOOMED_THRESHOLD = 1.02f
        const val DOUBLE_TAP_ZOOM_THRESHOLD = 1.05f
    }
}

@Stable
class GalleryViewerState(
    initialPage: Int = 0,
    initialKey: String = ""
) {
    var currentPageIndex by mutableIntStateOf(initialPage)
        internal set

    var currentPageKey by mutableStateOf(initialKey)
        internal set

    private val pageTransforms = mutableMapOf<String, GalleryPageState>()

    val isCurrentPageZoomed: Boolean
        get() = if (currentPageKey.isNotEmpty()) {
            pageTransforms[currentPageKey]?.isZoomed ?: false
        } else {
            false
        }

    fun getPageState(key: String): GalleryPageState {
        return pageTransforms.getOrPut(key) { GalleryPageState() }
    }

    operator fun get(key: String): GalleryPageState = getPageState(key)

    fun selectPage(pageIndex: Int, pageKey: String) {
        currentPageIndex = pageIndex
        currentPageKey = pageKey
        resetOtherPages(keepKey = pageKey)
    }

    fun resetOtherPages(keepKey: String) {
        pageTransforms.forEach { (key, state) ->
            if (key != keepKey) {
                state.reset()
            }
        }
    }

    fun resetAll() {
        pageTransforms.values.forEach { it.reset() }
    }
}

@Composable
fun rememberGalleryViewerState(
    initialPage: Int = 0,
    initialKey: String = ""
): GalleryViewerState {
    return remember {
        GalleryViewerState(
            initialPage = initialPage,
            initialKey = initialKey
        )
    }
}

// endregion

// region 3. 飞行转场层、自适应画板、画廊页面与缩略图卡片

/**
 * 供书籍详情插图卡与画廊缩略图复用的自适应缩略图内容：
 * 透明/矢量图自动铺设中性无偏色画板并以 Fit 完整展示，不透明插画则铺满裁切。
 */
@Composable
fun GalleryAdaptiveThumbnailImage(
    image: DecodedGalleryImage,
    contentDescription: String?,
    innerPadding: Dp,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isTransparent = image.backdropKind != ImageBackdropKind.Opaque
    val matColor = when (image.backdropKind) {
        ImageBackdropKind.Opaque -> Color.Transparent
        ImageBackdropKind.LightPaper -> GalleryArtboardTokens.paperColor(isDarkTheme)
        ImageBackdropKind.DarkMatte -> GalleryArtboardTokens.DarkMatteSurface
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(matColor)
            .then(if (isTransparent) Modifier.padding(innerPadding) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = image.bitmap,
            contentDescription = contentDescription,
            contentScale = if (isTransparent) ContentScale.Fit else ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun Modifier.transparentArtboardBackground(
    mode: TransparentCanvasMode,
    isDarkTheme: Boolean
): Modifier = when (mode) {
    TransparentCanvasMode.Paper -> background(GalleryArtboardTokens.paperColor(isDarkTheme))
    TransparentCanvasMode.DarkMatte -> background(GalleryArtboardTokens.DarkMatteSurface)
    TransparentCanvasMode.DarkInvert -> background(GalleryArtboardTokens.DarkInvertSurface)
    TransparentCanvasMode.Checkerboard -> drawWithCache {
        val tilePx = GalleryArtboardTokens.CheckerTileSize.toPx().roundToInt().coerceAtLeast(8)
        val bitmap = createBitmap(tilePx * 2, tilePx * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val lightPaint = Paint().apply { color = GalleryArtboardTokens.CheckerboardLight.toArgb() }
        val darkPaint = Paint().apply { color = GalleryArtboardTokens.CheckerboardDark.toArgb() }
        val tileF = tilePx.toFloat()
        canvas.drawRect(0f, 0f, tileF * 2f, tileF * 2f, lightPaint)
        canvas.drawRect(tileF, 0f, tileF * 2f, tileF, darkPaint)
        canvas.drawRect(0f, tileF, tileF, tileF * 2f, darkPaint)
        val brush = ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
        onDrawBehind {
            drawRect(brush = brush)
        }
    }
}

private fun TransparentCanvasMode.imageColorFilter(): ColorFilter? =
    if (this == TransparentCanvasMode.DarkInvert) GalleryArtboardTokens.SmartDarkInvertColorFilter else null

private fun TransparentCanvasMode.icon(): ImageVector = when (this) {
    TransparentCanvasMode.Paper -> AperireIcons.LightMode
    TransparentCanvasMode.DarkInvert -> AperireIcons.Contrast
    TransparentCanvasMode.Checkerboard -> AperireIcons.GridView
    TransparentCanvasMode.DarkMatte -> AperireIcons.DarkMode
}

private fun TransparentCanvasMode.labelRes(): Int = when (this) {
    TransparentCanvasMode.Paper -> R.string.reader_image_canvas_paper
    TransparentCanvasMode.DarkInvert -> R.string.reader_image_canvas_dark_invert
    TransparentCanvasMode.Checkerboard -> R.string.reader_image_canvas_checkerboard
    TransparentCanvasMode.DarkMatte -> R.string.reader_image_canvas_dark
}

/**
 * 共享边界飞行层：不透明图用 `ContentScale.Crop` 无缝过渡，透明图同步携带自适应画板避免黑闪。
 */
@Composable
private fun BookImageFlightOverlay(
    flight: ActiveFlightSnapshot,
    image: DecodedGalleryImage?,
    canvasModeOverride: TransparentCanvasMode?,
    isDarkTheme: Boolean,
    isExiting: Boolean,
    viewerOriginInRoot: Offset,
    viewerSize: IntSize,
    progressProvider: () -> Float
) {
    val anchor = flight.anchor
    val backdropKind = image?.backdropKind ?: anchor?.backdropKind ?: ImageBackdropKind.Opaque
    val isTransparent = backdropKind != ImageBackdropKind.Opaque
    val aspectRatio = remember(flight.item, image?.bitmap, anchor?.rectInRoot) {
        resolveItemAspectRatio(flight.item, image?.bitmap, anchor?.rectInRoot)
    }
    val fullTargetRect = remember(viewerSize, aspectRatio) {
        computeCenteredImageRect(viewerSize, aspectRatio)
    }
    val openEndRect = if (isExiting) {
        flight.startRectLocal ?: fullTargetRect
    } else {
        fullTargetRect
    }
    val anchorLocalRect = anchor?.rectInRoot?.translate(-viewerOriginInRoot.x, -viewerOriginInRoot.y)
    val morphingShape = remember(anchor?.shape, progressProvider) {
        anchor?.shape?.let { MorphingAnchorShape(it, progressProvider) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val p = progressProvider()
                    val currentRect = if (anchorLocalRect != null) {
                        lerpRect(anchorLocalRect, openEndRect, p)
                    } else {
                        val fallbackScale = if (isExiting) {
                            lerp(FALLBACK_EXIT_END_SCALE, 1f, p.coerceIn(0f, 1f))
                        } else {
                            lerp(FALLBACK_ENTER_START_SCALE, 1f, p.coerceIn(0f, 1f))
                        }
                        openEndRect.scaleAboutCenter(fallbackScale)
                    }
                    val widthPx = currentRect.width.roundToInt().coerceAtLeast(1)
                    val heightPx = currentRect.height.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(widthPx, heightPx))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(currentRect.left.roundToInt(), currentRect.top.roundToInt())
                    }
                }
                .graphicsLayer {
                    val p = progressProvider().coerceIn(0f, 1f)
                    alpha = if (anchorLocalRect != null) 1f else p
                    if (morphingShape != null) {
                        shape = morphingShape
                        clip = true
                    } else if (isTransparent) {
                        shape = RoundedCornerShape(GalleryArtboardTokens.FullscreenCornerRadius)
                        clip = true
                    } else {
                        clip = false
                    }
                }
        ) {
            if (image != null) {
                if (isTransparent) {
                    val canvasMode = resolveEffectiveCanvasMode(canvasModeOverride)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .transparentArtboardBackground(canvasMode, isDarkTheme)
                            .padding(GalleryArtboardTokens.FullscreenPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = image.bitmap,
                            contentDescription = flight.item.alt,
                            contentScale = ContentScale.Fit,
                            colorFilter = canvasMode.imageColorFilter(),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Image(
                        bitmap = image.bitmap,
                        contentDescription = flight.item.alt,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                GalleryLoadingShimmer(
                    baseColor = GalleryArtboardTokens.DarkMatteSurface,
                    modifier = Modifier.fillMaxSize(),
                    shape = if (morphingShape != null) {
                        RectangleShape
                    } else {
                        RoundedCornerShape(GalleryArtboardTokens.FullscreenCornerRadius)
                    },
                )
            }
        }
    }
}

@Composable
private fun GalleryLoadingShimmer(
    baseColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .aperireSkeletonShimmer(
                    phaseProvider = rememberAperireShimmerPhase(),
                    baseColor = baseColor,
                    sheenColor = ViewerContentColor,
                ),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GalleryZoomablePage(
    item: GalleryImageItem,
    isSelectedPage: Boolean,
    pageState: GalleryPageState,
    fullImageCache: GalleryImageCache,
    canvasModeOverride: TransparentCanvasMode?,
    isDarkTheme: Boolean,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onResolveBackdrop: (ImageBackdropKind) -> Unit,
    onToggleHud: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val latestOnResolveBackdrop by rememberUpdatedState(onResolveBackdrop)
    var loadedImage by remember(item.key) { mutableStateOf(fullImageCache[item.key]) }
    var isLoading by remember(item.key) { mutableStateOf(fullImageCache[item.key] == null) }

    LaunchedEffect(isSelectedPage) {
        if (!isSelectedPage && pageState.scale > GalleryPageState.DEFAULT_SCALE) {
            pageState.reset()
        }
        if (isSelectedPage) {
            loadedImage?.let { latestOnResolveBackdrop(it.backdropKind) }
        }
    }

    LaunchedEffect(item.key) {
        val cached = fullImageCache[item.key]
        if (cached != null) {
            loadedImage = cached
            isLoading = false
            latestOnResolveBackdrop(cached.backdropKind)
            return@LaunchedEffect
        }
        isLoading = true
        val decoded = fullImageCache.getOrDecode(item.key, scope) {
            decodeFullGalleryImage(item, onLoadImageBytes)
        }
        if (decoded != null) {
            loadedImage = decoded
            latestOnResolveBackdrop(decoded.backdropKind)
        }
        isLoading = false
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.key) {
                detectTapGestures(
                    onTap = {
                        if (pageState.scale > GalleryPageState.DOUBLE_TAP_ZOOM_THRESHOLD) {
                            scope.launch {
                                pageState.animateTransformTo(
                                    targetScale = GalleryPageState.DEFAULT_SCALE,
                                    targetX = 0f,
                                    targetY = 0f
                                )
                            }
                        } else {
                            onToggleHud()
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        scope.launch {
                            if (pageState.scale > GalleryPageState.DOUBLE_TAP_ZOOM_THRESHOLD) {
                                pageState.animateTransformTo(
                                    targetScale = GalleryPageState.DEFAULT_SCALE,
                                    targetX = 0f,
                                    targetY = 0f
                                )
                            } else {
                                val target = pageState.calculateDoubleTapTarget(
                                    tapOffset = tapOffset,
                                    viewportSize = Size(size.width.toFloat(), size.height.toFloat())
                                )
                                pageState.animateTransformTo(
                                    targetScale = target.scale,
                                    targetX = target.offsetX,
                                    targetY = target.offsetY
                                )
                            }
                        }
                    }
                )
            }
            .pointerInput(item.key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }

                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pressedCount >= 2 || pageState.scale > GalleryPageState.ZOOMED_THRESHOLD) {
                            val centroid = event.calculateCentroid(useCurrent = false)
                            pageState.onGestureTransform(
                                zoomChange = zoomChange,
                                panChange = panChange,
                                centroid = centroid,
                                viewportSize = Size(size.width.toFloat(), size.height.toFloat())
                            )

                            event.changes.forEach { change ->
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    pageState.onGestureFinished()
                }
            }
    ) {
        val currentImage = loadedImage
        if (currentImage != null) {
            val zoomModifier = Modifier.graphicsLayer {
                scaleX = pageState.scale
                scaleY = pageState.scale
                translationX = pageState.offsetX
                translationY = pageState.offsetY
            }
            if (currentImage.backdropKind == ImageBackdropKind.Opaque) {
                Image(
                    bitmap = currentImage.bitmap,
                    contentDescription = item.alt,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                )
            } else {
                val canvasMode = resolveEffectiveCanvasMode(canvasModeOverride)
                val aspectRatio = (currentImage.bitmap.width.toFloat() /
                    currentImage.bitmap.height.toFloat().coerceAtLeast(1f))
                    .coerceIn(0.1f, 10f)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                        .padding(horizontal = 12.dp, vertical = 24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(GalleryArtboardTokens.FullscreenCornerRadius))
                            .transparentArtboardBackground(canvasMode, isDarkTheme)
                            .padding(GalleryArtboardTokens.FullscreenPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = currentImage.bitmap,
                            contentDescription = item.alt,
                            contentScale = ContentScale.Fit,
                            colorFilter = canvasMode.imageColorFilter(),
                            filterQuality = FilterQuality.Medium,
                            modifier = Modifier.aspectRatio(aspectRatio)
                        )
                    }
                }
            }
        } else if (isLoading) {
            val placeholderAspectRatio = resolveGalleryPlaceholderAspectRatio(item)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 48.dp),
            ) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(placeholderAspectRatio)
                        .clip(RoundedCornerShape(GalleryArtboardTokens.FullscreenCornerRadius))
                        .aperireSkeletonShimmer(
                            phaseProvider = rememberAperireShimmerPhase(),
                            baseColor = GalleryArtboardTokens.DarkMatteSurface,
                            sheenColor = ViewerContentColor,
                        ),
                )
            }
        } else if (item.isCover) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.ImageNotSupported,
                    contentDescription = null,
                    tint = ViewerContentColor.copy(alpha = 0.65f),
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = stringResource(R.string.reader_cover_empty_hint),
                    color = ViewerContentColor.copy(alpha = 0.78f),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun GalleryThumbnailCard(
    item: GalleryImageItem,
    isSelected: Boolean,
    isDarkTheme: Boolean,
    thumbnailCache: LruCache<String, DecodedGalleryImage>,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onClick: () -> Unit
) {
    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val cardScaleState = animateFloatAsState(
        targetValue = if (isSelected) GALLERY_THUMB_SELECTED_SCALE else GALLERY_THUMB_UNSELECTED_SCALE,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "thumb_scale"
    )
    val dimScrimAlphaState = animateFloatAsState(
        targetValue = if (isSelected) 0f else GALLERY_THUMB_UNSELECTED_SCRIM_ALPHA,
        animationSpec = tween(150),
        label = "thumb_scrim"
    )
    val thumbReqSizePx = remember(density) {
        IntSize(
            width = with(density) { (GALLERY_THUMB_WIDTH * GALLERY_THUMB_SELECTED_SCALE).toPx() }
                .roundToInt()
                .coerceAtLeast(1),
            height = with(density) { (GALLERY_THUMB_HEIGHT * GALLERY_THUMB_SELECTED_SCALE).toPx() }
                .roundToInt()
                .coerceAtLeast(1)
        )
    }
    val cacheKey = "${item.key}_${thumbReqSizePx.width}x${thumbReqSizePx.height}"

    val thumbImage by produceState<DecodedGalleryImage?>(
        initialValue = thumbnailCache[cacheKey],
        key1 = cacheKey
    ) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = resolveImageBytes(item.sourceUrlOrPath, onLoadImageBytes) ?: return@withContext null
            decodeBookThumbnailImage(
                bytes = bytes,
                reqWidth = thumbReqSizePx.width,
                reqHeight = thumbReqSizePx.height,
                scaleMode = BitmapScaleMode.FILL
            )?.also { decoded ->
                thumbnailCache.put(cacheKey, decoded)
            }
        }
    }

    val shape = RoundedCornerShape(10.dp)
    val placeholderBg = if (isDarkTheme) GalleryArtboardTokens.DarkMatteSurface else GalleryArtboardTokens.LightThemePaper
    Box(
        modifier = Modifier
            .graphicsLayer {
                val scale = cardScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .size(width = GALLERY_THUMB_WIDTH, height = GALLERY_THUMB_HEIGHT)
            .clip(shape)
            .background(placeholderBg)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) primaryColor else ViewerThumbnailBorderColor,
                shape = shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val decoded = thumbImage
        if (decoded != null) {
            GalleryAdaptiveThumbnailImage(
                image = decoded,
                contentDescription = item.alt,
                innerPadding = GalleryArtboardTokens.ThumbnailPadding
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val scrimAlpha = dimScrimAlphaState.value
                    if (scrimAlpha > FLIGHT_VISIBILITY_THRESHOLD) {
                        drawRect(Color.Black, alpha = scrimAlpha)
                    }
                }
        )
    }
}

// endregion

// region 4. 数据解析、几何换算、画板模式与位图工具

internal fun defaultTransparentCanvasMode(): TransparentCanvasMode = TransparentCanvasMode.Paper

internal fun resolveEffectiveCanvasMode(
    overrideMode: TransparentCanvasMode?
): TransparentCanvasMode = overrideMode ?: defaultTransparentCanvasMode()

internal data class GalleryImageItem(
    val key: String,
    val anchorKey: String,
    val sourceUrlOrPath: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val alt: String?,
    val width: Int,
    val height: Int,
    val blockIndex: Int = 0,
    val isCover: Boolean = false
)

/**
 * 剔除与独立封面项重复的首章嵌图，确保书籍详情插画条与画廊查看器索引一致。
 */
fun filterBookGalleryIllustrations(
    illustrations: List<BookIllustration>,
    hasCover: Boolean,
    isFirstChapterCover: Boolean
): List<BookIllustration> {
    if (illustrations.isEmpty()) return emptyList()
    val first = illustrations.first()
    val firstIsEmbeddedCover = hasCover &&
        isFirstChapterCover &&
        first.chapterIndex == 0 &&
        first.blockIndex == 0
    return if (firstIsEmbeddedCover) illustrations.drop(1) else illustrations
}

internal fun resolveGalleryItems(
    preview: BookImagePreview,
    bookId: Long,
    illustrations: List<BookIllustration>,
    currentChapterIndex: Int,
    currentChapterTitle: String,
    coverPath: String? = null,
    coverLabel: String = "",
    isFirstChapterCover: Boolean = false
): Pair<List<GalleryImageItem>, Int> {
    val isVirtualCoverPreview = preview.url == BOOK_COVER_VIRTUAL_URL
    val clickedPath = extractNormalizedArchivePath(preview.url)
    val shouldIncludeCoverItem = isVirtualCoverPreview || !coverPath.isNullOrBlank()
    val coverItem = if (shouldIncludeCoverItem) {
        GalleryImageItem(
            key = "cover_${bookId}_${coverPath.orEmpty()}",
            anchorKey = bookCoverAnchorKey(bookId),
            sourceUrlOrPath = BOOK_COVER_VIRTUAL_URL,
            chapterIndex = 0,
            chapterTitle = coverLabel.ifEmpty { currentChapterTitle },
            alt = null,
            width = 0,
            height = 0,
            blockIndex = 0,
            isCover = true
        )
    } else {
        null
    }

    if (illustrations.isEmpty()) {
        if (isVirtualCoverPreview && coverItem != null) {
            return listOf(coverItem) to 0
        }
        val key = "${bookId}_${clickedPath.ifEmpty { preview.url }}"
        val single = GalleryImageItem(
            key = key,
            anchorKey = key,
            sourceUrlOrPath = preview.url,
            chapterIndex = currentChapterIndex,
            chapterTitle = currentChapterTitle,
            alt = preview.alt,
            width = preview.width,
            height = preview.height
        )
        return if (coverItem != null) {
            listOf(coverItem, single) to 1
        } else {
            listOf(single) to 0
        }
    }

    val filteredIllustrations = filterBookGalleryIllustrations(
        illustrations = illustrations,
        hasCover = coverItem != null,
        isFirstChapterCover = isFirstChapterCover
    )
    val firstIllustrationIsEmbeddedCover = filteredIllustrations.size < illustrations.size
    val embeddedCoverPath = if (firstIllustrationIsEmbeddedCover) {
        ReaderPathMath.normalizePath(illustrations.first().path)
    } else {
        null
    }

    val mapped = mutableListOf<GalleryImageItem>()
    if (coverItem != null) {
        mapped.add(coverItem)
    }
    filteredIllustrations.forEach { illust ->
        val normPath = ReaderPathMath.normalizePath(illust.path)
        val anchorKey = bookIllustrationAnchorKey(bookId, illust.chapterIndex, illust.blockIndex, normPath)
        mapped.add(
            GalleryImageItem(
                key = anchorKey,
                anchorKey = anchorKey,
                sourceUrlOrPath = normPath,
                chapterIndex = illust.chapterIndex,
                chapterTitle = illust.chapterTitle,
                alt = illust.alt,
                width = illust.width,
                height = illust.height,
                blockIndex = illust.blockIndex
            )
        )
    }

    if (isVirtualCoverPreview && coverItem != null) {
        return mapped to 0
    }
    if (embeddedCoverPath != null && clickedPath.isNotEmpty() && clickedPath.equals(embeddedCoverPath, ignoreCase = true)) {
        return mapped to 0
    }

    val matchedIndex = if (clickedPath.isNotEmpty()) {
        mapped.indexOfFirst { !it.isCover && it.sourceUrlOrPath.equals(clickedPath, ignoreCase = true) }
    } else {
        -1
    }

    if (matchedIndex >= 0) {
        return mapped to matchedIndex
    }

    // 若触发预览的图片不在预提取插画集中（如特殊内嵌图），动态插入当前章节位置，保证全书画廊不中断
    val fallbackKey = "adhoc_${bookId}_${clickedPath.ifEmpty { preview.url.hashCode().toString() }}"
    val fallbackItem = GalleryImageItem(
        key = fallbackKey,
        anchorKey = fallbackKey,
        sourceUrlOrPath = preview.url,
        chapterIndex = currentChapterIndex,
        chapterTitle = currentChapterTitle,
        alt = preview.alt,
        width = preview.width,
        height = preview.height
    )
    val startSearchIdx = if (coverItem != null) 1 else 0
    val insertPos = mapped.drop(startSearchIdx).indexOfFirst { it.chapterIndex > currentChapterIndex }
        .let { if (it == -1) mapped.size else it + startSearchIdx }
    mapped.add(insertPos, fallbackItem)
    return mapped to insertPos
}

internal fun extractNormalizedArchivePath(urlOrPath: String): String {
    if (urlOrPath == BOOK_COVER_VIRTUAL_URL) return ""
    if (urlOrPath.startsWith("data:", ignoreCase = true)) return ""
    val clean = if (urlOrPath.contains(".epub.local/")) {
        urlOrPath.substringAfter(".epub.local/")
    } else {
        urlOrPath
    }
    return ReaderPathMath.extractBookArchivePath(clean)
}

internal fun resolveGalleryPlaceholderAspectRatio(item: GalleryImageItem): Float = when {
    item.width > 0 && item.height > 0 -> item.width.toFloat() / item.height.toFloat()
    item.isCover -> BUNKOBON_ASPECT_RATIO
    else -> DEFAULT_UNKNOWN_IMAGE_ASPECT_RATIO
}

internal fun computeCenteredImageRect(
    stageSize: IntSize,
    aspectRatio: Float
): Rect {
    val containerW = stageSize.width.toFloat().coerceAtLeast(1f)
    val containerH = stageSize.height.toFloat().coerceAtLeast(1f)
    val safeRatio = aspectRatio.coerceAtLeast(0.1f)
    val containerRatio = containerW / containerH
    val targetW: Float
    val targetH: Float
    if (safeRatio > containerRatio) {
        targetW = containerW
        targetH = containerW / safeRatio
    } else {
        targetH = containerH
        targetW = containerH * safeRatio
    }
    val left = (containerW - targetW) / 2f
    val top = (containerH - targetH) / 2f
    return Rect(left, top, left + targetW, top + targetH)
}

internal fun resolveItemAspectRatio(
    item: GalleryImageItem,
    bitmap: ImageBitmap?,
    fallbackRect: Rect?
): Float {
    if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
        return bitmap.width.toFloat() / bitmap.height.toFloat()
    }
    if (item.width > 0 && item.height > 0) {
        return item.width.toFloat() / item.height.toFloat()
    }
    if (fallbackRect != null && fallbackRect.width > 0f && fallbackRect.height > 0f) {
        return fallbackRect.width / fallbackRect.height
    }
    return BUNKOBON_ASPECT_RATIO
}

private fun lerpRect(start: Rect, end: Rect, fraction: Float): Rect = Rect(
    left = lerp(start.left, end.left, fraction),
    top = lerp(start.top, end.top, fraction),
    right = lerp(start.right, end.right, fraction),
    bottom = lerp(start.bottom, end.bottom, fraction)
)

private fun Rect.scaleAboutCenter(scale: Float): Rect {
    val halfW = width * scale / 2f
    val halfH = height * scale / 2f
    return Rect(
        left = center.x - halfW,
        top = center.y - halfH,
        right = center.x + halfW,
        bottom = center.y + halfH
    )
}

private fun Rect.transformAroundCenter(
    center: Offset,
    scale: Float,
    translateX: Float,
    translateY: Float
): Rect {
    val mappedLeft = center.x + (left - center.x) * scale + translateX
    val mappedTop = center.y + (top - center.y) * scale + translateY
    val mappedRight = center.x + (right - center.x) * scale + translateX
    val mappedBottom = center.y + (bottom - center.y) * scale + translateY
    return Rect(mappedLeft, mappedTop, mappedRight, mappedBottom)
}

private suspend fun decodeFullGalleryImage(
    item: GalleryImageItem,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?
): DecodedGalleryImage? = withContext(Dispatchers.IO) {
    val bytes = resolveImageBytes(item.sourceUrlOrPath, onLoadImageBytes) ?: return@withContext null
    if (bytes.isEmpty()) return@withContext null
    val decoded = BookStorageHelper.decodeSampledImage(
        bytes = bytes,
        reqWidth = FULL_IMAGE_MAX_DIMENSION_PX,
        reqHeight = FULL_IMAGE_MAX_DIMENSION_PX
    ) ?: return@withContext null
    DecodedGalleryImage(decoded.bitmap.asImageBitmap(), decoded.backdropKind)
}

fun decodeBookThumbnailImage(
    bytes: ByteArray,
    reqWidth: Int = 160,
    reqHeight: Int = 220,
    scaleMode: BitmapScaleMode = BitmapScaleMode.FILL,
    sharpenOnDownscale: Boolean = false
): DecodedGalleryImage? {
    val decoded = BookStorageHelper.decodeSampledImage(
        bytes = bytes,
        reqWidth = reqWidth,
        reqHeight = reqHeight,
        scaleMode = scaleMode,
        sharpenOnDownscale = sharpenOnDownscale
    ) ?: return null
    return DecodedGalleryImage(decoded.bitmap.asImageBitmap(), decoded.backdropKind)
}

fun decodeBookThumbnailBitmap(
    bytes: ByteArray,
    reqWidth: Int = 160,
    reqHeight: Int = 220,
    scaleMode: BitmapScaleMode = BitmapScaleMode.FILL,
    sharpenOnDownscale: Boolean = false
): ImageBitmap? = BookStorageHelper.decodeSampledBitmap(
    bytes = bytes,
    reqWidth = reqWidth,
    reqHeight = reqHeight,
    scaleMode = scaleMode,
    sharpenOnDownscale = sharpenOnDownscale
)?.asImageBitmap()

private suspend fun resolveImageBytes(
    urlOrPath: String,
    onLoadImageBytes: (suspend (String) -> ByteArray?)?
): ByteArray? {
    if (urlOrPath == BOOK_COVER_VIRTUAL_URL) {
        return onLoadImageBytes?.invoke(BOOK_COVER_VIRTUAL_URL)
    }
    if (urlOrPath.startsWith("data:image/", ignoreCase = true)) {
        val base64Part = urlOrPath.substringAfter("base64,", "")
        if (base64Part.isNotEmpty()) {
            return runCatching { Base64.decode(base64Part, Base64.DEFAULT) }.getOrNull()
        }
    }

    val targetPath = extractNormalizedArchivePath(urlOrPath)
    if (targetPath.isNotEmpty()) {
        return onLoadImageBytes?.invoke(targetPath)
    }
    return null
}

private fun resolveExtension(url: String?): String {
    if (url == null) return "jpg"
    if (url.startsWith("data:image/", ignoreCase = true)) {
        val mimeSubtype = url.substringAfter("data:image/", "").substringBefore(';').lowercase().trim()
        return when (mimeSubtype) {
            "png" -> "png"
            "webp" -> "webp"
            "gif" -> "gif"
            "svg+xml", "svg" -> "svg"
            "jpeg", "jpg" -> "jpg"
            else -> "jpg"
        }
    }
    val cleanUrl = url.substringBefore('?').substringBefore('#')
    return when {
        cleanUrl.endsWith(".png", ignoreCase = true) -> "png"
        cleanUrl.endsWith(".webp", ignoreCase = true) -> "webp"
        cleanUrl.endsWith(".gif", ignoreCase = true) -> "gif"
        cleanUrl.endsWith(".svg", ignoreCase = true) -> "svg"
        cleanUrl.endsWith(".jpeg", ignoreCase = true) -> "jpg"
        else -> "jpg"
    }
}

// endregion
