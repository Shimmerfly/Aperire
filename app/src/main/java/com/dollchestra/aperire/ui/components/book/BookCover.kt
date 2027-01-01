package com.dollchestra.aperire.ui.components.book

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Scale as CoilScale
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.components.book.procedural.drawEditorialProceduralCover
import com.dollchestra.aperire.ui.components.book.procedural.resolveProceduralCoverSpec
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import com.dollchestra.aperire.ui.navigation.LocalActiveCoverTransition
import com.dollchestra.aperire.ui.navigation.coverAnchor
import java.io.File
import kotlin.math.roundToInt

// region 1. 契约配置与公共封面入口 (Layer 1 - Public Entry Points)

sealed interface CoverBlurScrim {
    data class ReaderDark(
        val dimColor: Color = Color.Black,
        val dimAlpha: Float = 0.65f
    ) : CoverBlurScrim

    data class HeroGradient(
        val surfaceColor: Color
    ) : CoverBlurScrim
}

internal val PageBlockDepth: Dp = 3.dp

private val PageBlockShape = RoundedCornerShape(
    topStart = 1.dp,
    topEnd = 3.dp,
    bottomEnd = 3.dp,
    bottomStart = 2.dp
)

private val DARK_COVER_CUT_EDGE = Color.White.copy(alpha = 0.12f)
private val LIGHT_COVER_CUT_EDGE = Color.Black.copy(alpha = 0.08f)

private const val TRANSITION_ALPHA_EPSILON = 0.001f

internal val LocalBookCoverTextMeasurer = staticCompositionLocalOf<TextMeasurer?> { null }

@Stable
internal class CoverTransitionVisualState(
    val baseAlphaProvider: () -> Float,
    val hideSourceFaceProvider: () -> Boolean,
) {
    val isActive: Boolean
        get() = this !== Inactive

    companion object {
        val Inactive = CoverTransitionVisualState(
            baseAlphaProvider = { 1f },
            hideSourceFaceProvider = { false },
        )
    }
}

@Composable
internal fun rememberCoverTransitionVisualState(
    bookId: Long?,
    isOpeningAsCover: Boolean = true,
): CoverTransitionVisualState {
    if (bookId == null) return CoverTransitionVisualState.Inactive
    val activeTransition = LocalActiveCoverTransition.current
    return if (activeTransition?.bookId == bookId) {
        remember(activeTransition, isOpeningAsCover) {
            CoverTransitionVisualState(
                baseAlphaProvider = activeTransition.baseAlphaProvider,
                hideSourceFaceProvider = activeTransition.hideSourceFaceProvider,
            )
        }
    } else {
        CoverTransitionVisualState.Inactive
    }
}

/**
 * 书籍封面展台组件，根据 [skeuomorphic] 在实体拟物书芯与扁平悬浮卡片形态间自适应切换。
 */
@Composable
fun BookCover(
    book: Book,
    modifier: Modifier = Modifier,
    skeuomorphic: Boolean = true,
    isOpeningAsCover: Boolean = false,
    border: BorderStroke? = null,
    targetSizePx: IntSize? = null,
    crossfadeMillis: Int = DEFAULT_COVER_CROSSFADE_MILLIS,
    registerCoverAnchor: Boolean = true,
) {
    val shape = bookCoverShape(skeuomorphic)
    val transitionState = rememberCoverTransitionVisualState(book.id, isOpeningAsCover)
    val anchorModifier = if (registerCoverAnchor) Modifier.coverAnchor(book.id, hasPageBlock = skeuomorphic) else Modifier

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = shape,
        border = border,
        surfaceModifier = anchorModifier,
        transitionState = transitionState,
    ) {
        val formattedAuthor = rememberFormattedCreatorList(book.authors)
        BookCoverArtwork(
            title = book.title,
            author = formattedAuthor,
            bookId = book.id,
            coverPath = book.coverPath,
            shape = shape,
            showSpineLine = skeuomorphic,
            targetSizePx = targetSizePx,
            crossfadeMillis = crossfadeMillis,
            modifier = Modifier.fillMaxSize(),
            enforceAspectRatio = false
        )
    }
}

/**
 * 最多拼贴 4 册封面的拟物展台容器，供书架分组卡片与多维阅读排行榜复用。
 */
@Composable
fun BookCoverCollage(
    books: List<Book>,
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
    coverTargetSizePx: IntSize? = null,
    tilePadding: Dp = 3.dp,
    tileSpacing: Dp = 3.dp,
    tileCorner: Dp = 3.dp
) {
    val containerShape = bookCoverShape(skeuomorphic)
    val cutEdgeColor = coverCutEdgeColor(MaterialTheme.colorScheme.isDark)
    val previewBooks = remember(books) { books.take(4) }

    BookCoverStage(
        skeuomorphic = skeuomorphic,
        modifier = modifier,
        shape = containerShape,
        surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        when (previewBooks.size) {
            0 -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .coverLighting(containerShape, cutEdgeColor, showSpineLine = skeuomorphic)
                )
            }
            1 -> {
                val single = previewBooks[0]
                val singleAuthor = rememberFormattedCreatorList(single.authors)
                BookCoverArtwork(
                    title = single.title,
                    author = singleAuthor,
                    bookId = single.id,
                    coverPath = single.coverPath,
                    shape = containerShape,
                    showSpineLine = skeuomorphic,
                    targetSizePx = coverTargetSizePx,
                    modifier = Modifier.fillMaxSize(),
                    enforceAspectRatio = false
                )
            }
            else -> {
                val tileTargetSizePx = remember(coverTargetSizePx) {
                    coverTargetSizePx?.let {
                        IntSize((it.width / 2).coerceAtLeast(32), (it.height / 2).coerceAtLeast(45))
                    }
                }
                val tileShape = remember(tileCorner) { RoundedCornerShape(tileCorner) }
                val inheritedMeasurer = LocalBookCoverTextMeasurer.current
                val collageMeasurer = inheritedMeasurer
                    ?: if (previewBooks.any { it.coverPath.isNullOrBlank() }) rememberTextMeasurer(cacheSize = 16) else null
                CompositionLocalProvider(LocalBookCoverTextMeasurer provides (collageMeasurer ?: inheritedMeasurer)) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .coverLighting(containerShape, cutEdgeColor, showSpineLine = false)
                            .padding(tilePadding),
                        verticalArrangement = Arrangement.spacedBy(tileSpacing)
                    ) {
                        repeat(2) { row ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(tileSpacing)
                            ) {
                                repeat(2) { col ->
                                    val book = previewBooks.getOrNull(row * 2 + col)
                                    if (book != null) {
                                        val tileAuthor = rememberFormattedCreatorList(book.authors)
                                        BookCoverArtwork(
                                            title = book.title,
                                            author = tileAuthor,
                                            bookId = book.id,
                                            coverPath = book.coverPath,
                                            shape = tileShape,
                                            showSpineLine = false,
                                            targetSizePx = tileTargetSizePx,
                                            enforceAspectRatio = false,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .clip(tileShape)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 书皮表面渲染层，承载封面位图或人文手绘程序化编辑封面，并叠加防融边微切口线与装订折痕。
 */
@Composable
fun BookCoverArtwork(
    title: String,
    modifier: Modifier = Modifier,
    author: String? = null,
    bookId: Long? = null,
    coverPath: String? = null,
    shape: Shape = bookCoverShape(true),
    showSpineLine: Boolean = true,
    targetSizePx: IntSize? = null,
    enforceAspectRatio: Boolean = true,
    crossfadeMillis: Int = DEFAULT_COVER_CROSSFADE_MILLIS,
    drawLighting: Boolean = true,
) {
    val context = LocalContext.current
    var decodeFailed by remember(bookId, coverPath) { mutableStateOf(false) }
    val coverFile = remember(context, coverPath, decodeFailed) {
        if (decodeFailed) null else resolveCoverFileHandle(context, coverPath)
    }
    val isDark = MaterialTheme.colorScheme.isDark
    val lighting = if (drawLighting) Modifier.coverLighting(shape, coverCutEdgeColor(isDark), showSpineLine) else Modifier
    val ratioModifier = if (enforceAspectRatio) modifier.aspectRatio(BUNKOBON_ASPECT_RATIO) else modifier

    if (coverFile != null) {
        val decodeSizePx = remember(targetSizePx) { resolveCoverDecodeSize(targetSizePx) }
        val request = remember(context, coverFile, decodeSizePx, crossfadeMillis) {
            buildCoverImageRequest(context, coverFile, decodeSizePx, crossfadeMillis)
        }
        val placeholderColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
        AsyncImage(
            model = request,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
            onError = { decodeFailed = true },
            modifier = ratioModifier
                .clip(shape)
                .background(placeholderColor)
                .then(lighting)
        )
    } else {
        val unknownTitle = stringResource(R.string.bookshelf_unknown_book)
        val cleanTitle = remember(title, unknownTitle) { title.trim().ifEmpty { unknownTitle } }
        val isCjk = remember(cleanTitle) { isCjkBookTitle(cleanTitle) }
        val spec = remember(cleanTitle, isDark) { resolveProceduralCoverSpec(cleanTitle, isDark) }
        val textMeasurer = LocalBookCoverTextMeasurer.current ?: rememberTextMeasurer(cacheSize = 8)

        Spacer(
            modifier = ratioModifier
                .clip(shape)
                .drawWithCache {
                    drawEditorialProceduralCover(
                        cleanTitle = cleanTitle,
                        author = author,
                        isCjk = isCjk,
                        spec = spec,
                        textMeasurer = textMeasurer,
                    )
                }
                .then(lighting)
        )
    }
}

/**
 * 封面高斯模糊背景底板。
 * [blurRadius] 设为 `0.dp` 时跳过 GPU 模糊（适用于预模糊位图），[scale] 默认 `1.25f` 消除边缘采样穿帮。
 */
@Composable
fun CoverBlurBackdrop(
    modifier: Modifier = Modifier,
    coverFile: File? = null,
    coverBitmap: ImageBitmap? = null,
    scrim: CoverBlurScrim = CoverBlurScrim.ReaderDark(),
    alignment: Alignment = Alignment.Center,
    blurRadius: Dp = 24.dp,
    scale: Float = 1.25f,
    imageAlpha: Float = 0.85f
) {
    val context = LocalContext.current
    var decodeFailed by remember(coverFile) { mutableStateOf(false) }
    val activeCoverFile = coverFile?.takeUnless { decodeFailed }
    val baseBackground = when (scrim) {
        is CoverBlurScrim.ReaderDark -> scrim.dimColor
        is CoverBlurScrim.HeroGradient -> MaterialTheme.colorScheme.surface
    }
    Box(modifier = modifier.background(baseBackground)) {
        if (activeCoverFile != null || coverBitmap != null) {
            val blurModifier = Modifier
                .fillMaxSize()
                .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = imageAlpha
                }

            if (activeCoverFile != null) {
                val request = remember(context, activeCoverFile) {
                    ImageRequest.Builder(context)
                        .data(activeCoverFile)
                        .size(COVER_BLUR_DECODE_WIDTH_PX, COVER_BLUR_DECODE_HEIGHT_PX)
                        .precision(Precision.INEXACT)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    onError = { decodeFailed = true },
                    modifier = blurModifier
                )
            } else if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            }

            when (scrim) {
                is CoverBlurScrim.ReaderDark -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(scrim.dimColor.copy(alpha = scrim.dimAlpha))
                    )
                }
                is CoverBlurScrim.HeroGradient -> {
                    val gradientBrush = remember(scrim.surfaceColor) {
                        Brush.verticalGradient(
                            listOf(
                                scrim.surfaceColor.copy(alpha = 0.50f),
                                scrim.surfaceColor.copy(alpha = 0.15f),
                                scrim.surfaceColor.copy(alpha = 0.65f),
                                scrim.surfaceColor
                            )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(gradientBrush)
                    )
                }
            }
        } else if (scrim !is CoverBlurScrim.ReaderDark) {
            val surfaceContainerHigh = MaterialTheme.colorScheme.surfaceContainerHigh
            val surface = MaterialTheme.colorScheme.surface
            val fallbackBrush = remember(surfaceContainerHigh, surface) {
                Brush.verticalGradient(
                    listOf(
                        surfaceContainerHigh.copy(alpha = 0.6f),
                        surfaceContainerHigh.copy(alpha = 0.2f),
                        surface
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(fallbackBrush)
            )
        }
    }
}

/**
 * 根据已知相对路径直接构建沙箱封面句柄（零主线程文件系统 stat 系统调用）。
 */
fun resolveCoverFileHandle(
    context: Context,
    coverPath: String?
): File? {
    val normalized = coverPath?.takeIf { it.isNotBlank() } ?: return null
    return File(context.filesDir, normalized)
}

/**
 * 从 Coil 内存缓存同步检索已解码的封面位图，供飞书与阅读器封面首帧零延迟兜底。
 */
fun peekCachedCoverImageBitmap(
    context: Context,
    coverPath: String?,
): ImageBitmap? {
    val filePath = resolveCoverFileHandle(context, coverPath)?.path ?: return null
    val memoryCache = context.applicationContext.imageLoader.memoryCache ?: return null
    var bestBitmap: android.graphics.Bitmap? = null
    var bestArea = 0L
    for (key in memoryCache.keys) {
        if (!key.key.contains(filePath)) continue
        val bitmap = (memoryCache[key]?.image as? BitmapImage)?.bitmap ?: continue
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) continue
        val area = bitmap.width.toLong() * bitmap.height.toLong()
        if (area > bestArea) {
            bestArea = area
            bestBitmap = bitmap
        }
    }
    return bestBitmap?.asImageBitmap()
}

private const val COVER_MAX_DECODE_WIDTH_PX = 1080
private const val COVER_MAX_DECODE_HEIGHT_PX = 1528
private val COVER_DEFAULT_DECODE_SIZE = IntSize(384, 544)

fun resolveCoverTargetSizePx(width: Dp, density: Density): IntSize {
    val widthPx = with(density) { width.toPx() }.roundToInt().coerceAtLeast(1)
    val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
    return IntSize(widthPx, heightPx)
}

/**
 * 解析封面 1:1 物理像素解码目标，避免过采样交由 GPU 大比例缩小导致糊化与显存浪费。
 */
internal fun resolveCoverDecodeSize(targetSizePx: IntSize?): IntSize {
    if (targetSizePx == null || targetSizePx.width <= 0 || targetSizePx.height <= 0) {
        return COVER_DEFAULT_DECODE_SIZE
    }
    val widthPx = targetSizePx.width.coerceIn(1, COVER_MAX_DECODE_WIDTH_PX)
    val heightPx = targetSizePx.height.coerceIn(1, COVER_MAX_DECODE_HEIGHT_PX)
    return IntSize(widthPx, heightPx)
}

/**
 * 预热封面缩略图至 Coil 内存缓存，与视图卡片使用同一 1:1 目标尺寸命中同一缓存键。
 */
fun preloadBookCovers(
    context: Context,
    files: List<File>,
    targetSizePx: IntSize? = null
) {
    if (files.isEmpty()) return
    val appContext = context.applicationContext
    val imageLoader = appContext.imageLoader
    val decodeSizePx = resolveCoverDecodeSize(targetSizePx)
    for (file in files) {
        imageLoader.enqueue(buildCoverImageRequest(appContext, file, decodeSizePx))
    }
}

private const val DEFAULT_COVER_CROSSFADE_MILLIS = 160
private const val COVER_BLUR_DECODE_WIDTH_PX = 128
private const val COVER_BLUR_DECODE_HEIGHT_PX = 180

private fun buildCoverImageRequest(
    context: Context,
    file: File,
    decodeSizePx: IntSize,
    crossfadeMillis: Int = 0,
): ImageRequest = ImageRequest.Builder(context)
    .data(file)
    .apply {
        if (crossfadeMillis > 0) crossfade(crossfadeMillis) else crossfade(false)
    }
    .size(decodeSizePx.width, decodeSizePx.height)
    .scale(CoilScale.FILL)
    .precision(Precision.EXACT)
    .build()

// endregion

// region 2. 封面展台与视觉装帧修饰符 (Layer 2 & 3 - Stage & Decorators)

private val DarkPaperPalette = PagePalette(
    paper = Color(0xFF2A2721),
    paperShade = Color(0xFF1B1915),
    pageLine = Color(0xFF4A453A)
)

private val LightPaperPalette = PagePalette(
    paper = Color(0xFFF7F2E7),
    paperShade = Color(0xFFDDD3B8),
    pageLine = Color(0xFFC9BE9E)
)

private data class PagePalette(
    val paper: Color,
    val paperShade: Color,
    val pageLine: Color
)

internal fun coverCutEdgeColor(isDark: Boolean): Color =
    if (isDark) DARK_COVER_CUT_EDGE else LIGHT_COVER_CUT_EDGE

/**
 * 物理封面展台容器：拟物态以单层 Canvas 纸叠书芯与接触暗角替代 RenderNode 阴影开销。
 */
@Composable
private fun BookCoverStage(
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = bookCoverShape(skeuomorphic),
    border: BorderStroke? = null,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceBright,
    surfaceModifier: Modifier = Modifier,
    transitionState: CoverTransitionVisualState = CoverTransitionVisualState.Inactive,
    content: @Composable () -> Unit
) {
    val outerModifier = modifier
        .aspectRatio(BUNKOBON_ASPECT_RATIO)
        .then(
            if (skeuomorphic) {
                Modifier.pageBlock(
                    isDark = MaterialTheme.colorScheme.isDark,
                    alphaProvider = if (transitionState.isActive) transitionState.baseAlphaProvider else null
                )
            } else {
                Modifier
            }
        )
    val faceAlphaModifier = if (transitionState.isActive) {
        Modifier.graphicsLayer {
            alpha = if (transitionState.hideSourceFaceProvider()) 0f else 1f
        }
    } else {
        Modifier
    }

    Box(propagateMinConstraints = true, modifier = outerModifier) {
        Box(
            propagateMinConstraints = true,
            modifier = Modifier
                .fillMaxSize()
                .then(if (skeuomorphic) Modifier.padding(end = PageBlockDepth, bottom = PageBlockDepth) else Modifier)
                .then(surfaceModifier)
                .then(faceAlphaModifier)
                .background(surfaceColor, shape)
                .then(if (border != null) Modifier.border(border, shape) else Modifier)
                .clip(shape),
            content = { content() }
        )
    }
}

/**
 * 绘制纸叠书芯截面、纸页纹理线与接触暗角（AO）。
 * 静态画笔与路径仅在尺寸或明暗切换时构建一次，转场透明度在 Draw 阶段延迟读取。
 */
internal fun Modifier.pageBlock(
    isDark: Boolean,
    alphaProvider: (() -> Float)? = null,
): Modifier = this
    .clip(PageBlockShape)
    .drawWithCache {
        val palette = if (isDark) DarkPaperPalette else LightPaperPalette
        val depth = PageBlockDepth.toPx()
        val hair = 0.5.dp.toPx()
        val layers = 3
        val pageLineColor = palette.pageLine.copy(alpha = 0.55f)
        val aoWidth = 1.5.dp.toPx()
        val blockBrush = Brush.linearGradient(
            colors = listOf(palette.paper, palette.paperShade),
            start = Offset.Zero,
            end = Offset.Infinite
        )
        val blockOutline = PageBlockShape.createOutline(size, layoutDirection, this)
        val rimStroke = Stroke(width = 1.dp.toPx())
        val rimColor = Color.Black.copy(alpha = 0.08f)

        val widthMinusDepth = size.width - depth
        val heightMinusDepth = size.height - depth

        val horizontalAoBrush = Brush.horizontalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
            startX = widthMinusDepth,
            endX = widthMinusDepth + aoWidth
        )
        val verticalAoBrush = Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
            startY = heightMinusDepth,
            endY = heightMinusDepth + aoWidth
        )

        val horizontalAoTopLeft = Offset(widthMinusDepth, 0f)
        val horizontalAoSize = Size(aoWidth, heightMinusDepth + aoWidth)
        val verticalAoTopLeft = Offset(0f, heightMinusDepth)
        val verticalAoSize = Size(widthMinusDepth + aoWidth, aoWidth)

        val pageLinesPath = Path().apply {
            for (i in 1..layers) {
                val step = depth * i / (layers + 1)
                val x = widthMinusDepth + step
                moveTo(x, 0f)
                lineTo(x, heightMinusDepth)
                val y = heightMinusDepth + step
                moveTo(0f, y)
                lineTo(widthMinusDepth, y)
            }
        }
        val pageLineStroke = Stroke(width = hair)

        onDrawBehind {
            val alpha = alphaProvider?.invoke()?.coerceIn(0f, 1f) ?: 1f
            if (alpha <= TRANSITION_ALPHA_EPSILON) return@onDrawBehind

            drawOutline(outline = blockOutline, brush = blockBrush, alpha = alpha)
            drawPath(path = pageLinesPath, color = pageLineColor, alpha = alpha, style = pageLineStroke)
            drawRect(
                brush = horizontalAoBrush,
                topLeft = horizontalAoTopLeft,
                size = horizontalAoSize,
                alpha = alpha
            )
            drawRect(
                brush = verticalAoBrush,
                topLeft = verticalAoTopLeft,
                size = verticalAoSize,
                alpha = alpha
            )
            drawOutline(outline = blockOutline, color = rimColor, alpha = alpha, style = rimStroke)
        }
    }

private val COVER_HIGHLIGHT_STOPS = arrayOf(
    0.00f to Color.White.copy(alpha = 0.06f),
    0.35f to Color.Transparent,
    1.00f to Color.Black.copy(alpha = 0.06f)
)

private val COVER_SPINE_STOPS = arrayOf(
    0.00f to Color.Black.copy(alpha = 0.12f),
    0.28f to Color.Black.copy(alpha = 0.26f),
    0.52f to Color.White.copy(alpha = 0.18f),
    1.00f to Color.Transparent
)

/**
 * 封面物理光影层：拟物态绘制轻覆膜高光与书脊折痕，扁平态仅保留防融边微切口线以维持画面通透度。
 */
internal fun Modifier.coverLighting(
    coverShape: Shape,
    cutEdgeColor: Color,
    showSpineLine: Boolean = true,
    turnProgress: (() -> Float)? = null,
): Modifier = this.drawWithCache {
    val highlightBrush = if (showSpineLine) {
        Brush.linearGradient(
            colorStops = COVER_HIGHLIGHT_STOPS,
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    } else null

    val reflection = if (showSpineLine && turnProgress != null) {
        Brush.linearGradient(
            0f to Color.Transparent,
            0.5f to Color.White.copy(alpha = 0.16f),
            1f to Color.Transparent,
            start = Offset.Zero,
            end = Offset(size.width * 0.52f, size.width * 0.12f),
        )
    } else null
    val hingeWidth = size.width * 0.10f
    val spineBrush = if (showSpineLine) {
        Brush.horizontalGradient(
            colorStops = COVER_SPINE_STOPS,
            startX = 0f,
            endX = hingeWidth
        )
    } else null

    val outline = coverShape.createOutline(size, layoutDirection, this)
    val strokeStyle = Stroke(width = 0.5.dp.toPx())
    val spineSize = if (showSpineLine) Size(hingeWidth, size.height) else Size.Zero

    onDrawWithContent {
        drawContent()
        val turn = turnProgress?.invoke()?.coerceIn(0f, 1f) ?: 0f
        val facing = 1f - turn
        if (highlightBrush != null && spineBrush != null) {
            drawRect(brush = highlightBrush, alpha = facing)
            scale(1f + turn * 0.45f, 1f, Offset.Zero) {
                drawRect(brush = spineBrush, size = spineSize, alpha = 1f - turn * turn)
            }
        }
        if (reflection != null && turn > 0f && turn < 1f) {
            val shift = size.width * (1f - 1.6f * turn)
            translate(left = shift) {
                drawRect(brush = reflection, topLeft = Offset(-shift, 0f), size = size, alpha = 4f * turn * facing)
            }
        }
        drawOutline(
            outline = outline,
            color = cutEdgeColor,
            alpha = facing,
            style = strokeStyle
        )
    }
}

// endregion

// region 3. 纵向排版算法与文字度量 (Layer 4 - Typography & Layout Engine)

private const val DAISAN_GLYPH_CELL_RATIO = 1.12f
private const val CJK_SCRIPT_THRESHOLD_RATIO = 0.25f

internal enum class VerticalGlyphMode {
    Upright,
    Rotate90,
    UpperRightOffset,
    VerticalColon,
    VerticalSemicolon
}

internal data class VerticalPresentationGlyph(
    val text: String,
    val mode: VerticalGlyphMode = VerticalGlyphMode.Upright
)

// Normalize ASCII/halfwidth punctuation to fullwidth glyphs so vertical rotation avoids missing U+FE10..U+FE4F codepoints.
private val VERTICAL_GLYPH_RULES: Map<String, VerticalPresentationGlyph> = mapOf(
    "：" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    ":" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    "‥" to VerticalPresentationGlyph("：", VerticalGlyphMode.VerticalColon),
    "；" to VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon),
    ";" to VerticalPresentationGlyph("；", VerticalGlyphMode.VerticalSemicolon),
    "，" to VerticalPresentationGlyph("，", VerticalGlyphMode.UpperRightOffset),
    "," to VerticalPresentationGlyph("，", VerticalGlyphMode.UpperRightOffset),
    "、" to VerticalPresentationGlyph("、", VerticalGlyphMode.UpperRightOffset),
    "。" to VerticalPresentationGlyph("。", VerticalGlyphMode.UpperRightOffset),
    "!" to VerticalPresentationGlyph("！", VerticalGlyphMode.Upright),
    "?" to VerticalPresentationGlyph("？", VerticalGlyphMode.Upright),
    "（" to VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90),
    "(" to VerticalPresentationGlyph("（", VerticalGlyphMode.Rotate90),
    "）" to VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90),
    ")" to VerticalPresentationGlyph("）", VerticalGlyphMode.Rotate90),
    "［" to VerticalPresentationGlyph("［", VerticalGlyphMode.Rotate90),
    "[" to VerticalPresentationGlyph("［", VerticalGlyphMode.Rotate90),
    "］" to VerticalPresentationGlyph("］", VerticalGlyphMode.Rotate90),
    "]" to VerticalPresentationGlyph("］", VerticalGlyphMode.Rotate90),
    "｛" to VerticalPresentationGlyph("｛", VerticalGlyphMode.Rotate90),
    "{" to VerticalPresentationGlyph("｛", VerticalGlyphMode.Rotate90),
    "｝" to VerticalPresentationGlyph("｝", VerticalGlyphMode.Rotate90),
    "}" to VerticalPresentationGlyph("｝", VerticalGlyphMode.Rotate90),
    "“" to VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90),
    "”" to VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90),
    "‘" to VerticalPresentationGlyph("『", VerticalGlyphMode.Rotate90),
    "’" to VerticalPresentationGlyph("』", VerticalGlyphMode.Rotate90),
    "「" to VerticalPresentationGlyph("「", VerticalGlyphMode.Rotate90),
    "」" to VerticalPresentationGlyph("」", VerticalGlyphMode.Rotate90),
    "『" to VerticalPresentationGlyph("『", VerticalGlyphMode.Rotate90),
    "』" to VerticalPresentationGlyph("』", VerticalGlyphMode.Rotate90),
    "《" to VerticalPresentationGlyph("《", VerticalGlyphMode.Rotate90),
    "》" to VerticalPresentationGlyph("》", VerticalGlyphMode.Rotate90),
    "〈" to VerticalPresentationGlyph("〈", VerticalGlyphMode.Rotate90),
    "〉" to VerticalPresentationGlyph("〉", VerticalGlyphMode.Rotate90),
    "【" to VerticalPresentationGlyph("【", VerticalGlyphMode.Rotate90),
    "】" to VerticalPresentationGlyph("】", VerticalGlyphMode.Rotate90),
    "〔" to VerticalPresentationGlyph("〔", VerticalGlyphMode.Rotate90),
    "〕" to VerticalPresentationGlyph("〕", VerticalGlyphMode.Rotate90),
    "—" to VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90),
    "─" to VerticalPresentationGlyph("—", VerticalGlyphMode.Rotate90),
    "–" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "－" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "-" to VerticalPresentationGlyph("－", VerticalGlyphMode.Rotate90),
    "…" to VerticalPresentationGlyph("…", VerticalGlyphMode.Rotate90),
    "〜" to VerticalPresentationGlyph("〜", VerticalGlyphMode.Rotate90),
    "～" to VerticalPresentationGlyph("～", VerticalGlyphMode.Rotate90),
    "~" to VerticalPresentationGlyph("～", VerticalGlyphMode.Rotate90),
    "ー" to VerticalPresentationGlyph("ー", VerticalGlyphMode.Rotate90),
    "／" to VerticalPresentationGlyph("／", VerticalGlyphMode.Rotate90),
    "/" to VerticalPresentationGlyph("／", VerticalGlyphMode.Rotate90)
)

internal fun splitUnicodeGlyphs(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val result = ArrayList<String>(text.length)
    var index = 0
    while (index < text.length) {
        val cp = text.codePointAt(index)
        result.add(String(Character.toChars(cp)))
        index += Character.charCount(cp)
    }
    return result
}

internal fun isCjkBookTitle(title: String): Boolean {
    val trimmed = title.trim()
    if (trimmed.isEmpty()) return true
    var totalCount = 0
    var cjkCount = 0
    var index = 0
    while (index < trimmed.length) {
        val cp = trimmed.codePointAt(index)
        index += Character.charCount(cp)
        if (Character.isWhitespace(cp)) continue
        totalCount++
        if (isCjkCodePoint(cp)) cjkCount++
    }
    if (totalCount == 0) return true
    return cjkCount >= kotlin.math.max(1f, totalCount * CJK_SCRIPT_THRESHOLD_RATIO)
}

private fun isCjkCodePoint(cp: Int): Boolean =
    cp in 0x4E00..0x9FFF ||
        cp in 0x3400..0x4DBF ||
        cp in 0xF900..0xFAFF ||
        cp in 0x20000..0x2EBFF ||
        cp in 0x3000..0x303F ||
        cp in 0x3040..0x309F ||
        cp in 0x30A0..0x30FF ||
        cp in 0x31F0..0x31FF ||
        cp in 0xAC00..0xD7AF ||
        cp in 0x1100..0x11FF ||
        cp in 0x3130..0x318F ||
        cp in 0xFF01..0xFF60

internal fun toVerticalPresentationGlyph(glyph: String): VerticalPresentationGlyph =
    VERTICAL_GLYPH_RULES[glyph] ?: VerticalPresentationGlyph(text = glyph, mode = VerticalGlyphMode.Upright)

internal data class VerticalDaisanLayout(
    val columns: List<List<VerticalPresentationGlyph>>,
    val glyphSizeDp: Float,
    val cellSizeDp: Float,
    val glyphGapDp: Float,
    val colGapDp: Float,
    val padHorizontalDp: Float,
    val padVerticalDp: Float
)

private data class VerticalDaisanTier(
    val glyphSizeDp: Float,
    val glyphGapDp: Float,
    val colGapDp: Float,
    val preferredMaxRows: Int,
    val padHorizontalDp: Float,
    val padVerticalDp: Float
)

private val STATIC_DAISAN_TIERS = listOf(
    VerticalDaisanTier(13.8f, 3.5f, 5.0f, 6, 9f, 12f),
    VerticalDaisanTier(12.6f, 2.5f, 4.5f, 8, 8f, 11f),
    VerticalDaisanTier(11.2f, 2.0f, 3.5f, 10, 7f, 10f),
    VerticalDaisanTier(9.8f, 1.6f, 2.8f, 12, 6.5f, 9f),
    VerticalDaisanTier(8.4f, 1.2f, 2.2f, 14, 6f, 8f),
    VerticalDaisanTier(7.2f, 1.0f, 1.8f, 16, 5.5f, 7f)
)
private val SHORT_TITLE_TIER = VerticalDaisanTier(15f, 3.5f, 5.0f, 6, 9f, 12f)

internal fun planVerticalDaisanLayout(
    title: String,
    maxDaisanWidthDp: Float = 100f,
    maxDaisanHeightDp: Float = 160f
): VerticalDaisanLayout {
    val glyphs = splitUnicodeGlyphs(title.trim())
        .filterNot { it.isBlank() }
        .map(::toVerticalPresentationGlyph)
        .ifEmpty { listOf(VerticalPresentationGlyph("?")) }

    val startTier = if (glyphs.size <= 6) 0 else 1
    for (i in startTier until STATIC_DAISAN_TIERS.size) {
        val tier = if (i == 0 && glyphs.size <= 4) SHORT_TITLE_TIER else STATIC_DAISAN_TIERS[i]
        val cellSize = tier.glyphSizeDp * DAISAN_GLYPH_CELL_RATIO
        val availH = (maxDaisanHeightDp - tier.padVerticalDp * 2f).coerceAtLeast(cellSize)
        val availW = (maxDaisanWidthDp - tier.padHorizontalDp * 2f).coerceAtLeast(cellSize)
        val maxRowsByHeight = kotlin.math.floor((availH + tier.glyphGapDp) / (cellSize + tier.glyphGapDp))
            .toInt()
            .coerceAtLeast(1)

        val preferredRows = minOf(tier.preferredMaxRows, maxRowsByHeight)
        val preferredCols = kotlin.math.ceil(glyphs.size / preferredRows.toFloat()).toInt()
        val preferredWidth = preferredCols * cellSize + (preferredCols - 1) * tier.colGapDp
        if (preferredWidth <= availW) {
            return VerticalDaisanLayout(
                columns = glyphs.chunked(preferredRows),
                glyphSizeDp = tier.glyphSizeDp,
                cellSizeDp = cellSize,
                glyphGapDp = tier.glyphGapDp,
                colGapDp = tier.colGapDp,
                padHorizontalDp = tier.padHorizontalDp,
                padVerticalDp = tier.padVerticalDp
            )
        }

        if (i == STATIC_DAISAN_TIERS.lastIndex) {
            val fullCols = kotlin.math.ceil(glyphs.size / maxRowsByHeight.toFloat()).toInt()
            val fullWidth = fullCols * cellSize + (fullCols - 1) * tier.colGapDp
            if (fullWidth <= availW) {
                return VerticalDaisanLayout(
                    columns = glyphs.chunked(maxRowsByHeight),
                    glyphSizeDp = tier.glyphSizeDp,
                    cellSizeDp = cellSize,
                    glyphGapDp = tier.glyphGapDp,
                    colGapDp = tier.colGapDp,
                    padHorizontalDp = tier.padHorizontalDp,
                    padVerticalDp = tier.padVerticalDp
                )
            }
            val aspectRatio = availW / availH
            val colsEstimate = kotlin.math.ceil(kotlin.math.sqrt(glyphs.size.toDouble() * aspectRatio))
                .toInt()
                .coerceAtLeast(1)
            val rowsEstimate = kotlin.math.ceil(glyphs.size / colsEstimate.toFloat())
                .toInt()
                .coerceAtLeast(1)
            val fitCellW = (availW - (colsEstimate - 1) * 1.2f) / colsEstimate
            val fitCellH = (availH - (rowsEstimate - 1) * 1.0f) / rowsEstimate
            val fittedCell = minOf(fitCellW, fitCellH).coerceAtLeast(4f)
            return VerticalDaisanLayout(
                columns = glyphs.chunked(rowsEstimate),
                glyphSizeDp = fittedCell / DAISAN_GLYPH_CELL_RATIO,
                cellSizeDp = fittedCell,
                glyphGapDp = 1.0f,
                colGapDp = 1.2f,
                padHorizontalDp = tier.padHorizontalDp,
                padVerticalDp = tier.padVerticalDp
            )
        }
    }
    return VerticalDaisanLayout(listOf(glyphs), 15f, 15f * DAISAN_GLYPH_CELL_RATIO, 3.5f, 5f, 9f, 12f)
}

// endregion
