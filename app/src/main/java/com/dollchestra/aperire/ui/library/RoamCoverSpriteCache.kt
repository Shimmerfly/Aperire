package com.dollchestra.aperire.ui.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.ui.components.formatCreatorListForContext
import com.dollchestra.aperire.ui.components.book.PageBlockDepth
import com.dollchestra.aperire.ui.components.book.isCjkBookTitle
import com.dollchestra.aperire.ui.components.book.procedural.buildEditorialProceduralCoverDrawer
import com.dollchestra.aperire.ui.components.book.procedural.resolveProceduralCoverSpec
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private const val MAX_CACHE_BYTES = 64L * 1024L * 1024L
private const val MIN_CACHE_BYTES = 24L * 1024L * 1024L
private const val HEAP_BUDGET_DIVISOR = 4L
private const val PREFETCH_HEADROOM_RATIO = 0.80f
private const val MAX_CONCURRENT_BAKES = 4
private const val SHADOW_BASE_WIDTH_PX = 120
private const val SHADOW_BASE_HEIGHT_PX = 171
private const val SPRITE_MIN_WIDTH_PX = 180
private const val SPRITE_MAX_WIDTH_PX = 340
private const val SPRITE_WIDTH_QUALITY_FACTOR = 1.0f

private val PageBlockShape = RoundedCornerShape(
    topStart = 1.dp,
    topEnd = 3.dp,
    bottomEnd = 3.dp,
    bottomStart = 2.dp,
)

private val DARK_COVER_CUT_EDGE = Color.White.copy(alpha = 0.12f)
private val LIGHT_COVER_CUT_EDGE = Color.Black.copy(alpha = 0.08f)

private val COVER_HIGHLIGHT_STOPS = arrayOf(
    0.00f to Color.White.copy(alpha = 0.06f),
    0.35f to Color.Transparent,
    1.00f to Color.Black.copy(alpha = 0.06f),
)

private val COVER_SPINE_STOPS = arrayOf(
    0.00f to Color.Black.copy(alpha = 0.12f),
    0.28f to Color.Black.copy(alpha = 0.26f),
    0.52f to Color.White.copy(alpha = 0.18f),
    1.00f to Color.Transparent,
)

private val DARK_PAPER_COLOR = Color(0xFF2A2721)
private val DARK_PAPER_SHADE = Color(0xFF1B1915)
private val DARK_PAPER_LINE = Color(0xFF4A453A)

private val LIGHT_PAPER_COLOR = Color(0xFFF7F2E7)
private val LIGHT_PAPER_SHADE = Color(0xFFDDD3B8)
private val LIGHT_PAPER_LINE = Color(0xFFC9BE9E)

internal data class RoamSpriteConfig(
    val skeuomorphic: Boolean,
    val isDark: Boolean,
    val spriteWidthPx: Int,
    val spriteHeightPx: Int,
    val density: Float,
    val fontScale: Float,
    val layoutDirection: LayoutDirection,
    val localeList: LocaleList,
    val unknownTitle: String,
    val surfaceBrightArgb: Int,
) {
    val pageDepthPx = if (skeuomorphic) PageBlockDepth.value * density else 0f
    val faceSize = IntSize(
        (spriteWidthPx - pageDepthPx).roundToInt().coerceAtLeast(1),
        (spriteHeightPx - pageDepthPx).roundToInt().coerceAtLeast(1),
    )

    companion object {
        fun create(
            worldUnitPx: Float,
            skeuomorphic: Boolean,
            isDark: Boolean,
            density: Density,
            layoutDirection: LayoutDirection,
            localeList: LocaleList,
            unknownTitle: String,
            surfaceBright: Color,
        ): RoamSpriteConfig {
            val widthPx = (worldUnitPx * SPRITE_WIDTH_QUALITY_FACTOR)
                .roundToInt()
                .coerceIn(SPRITE_MIN_WIDTH_PX, SPRITE_MAX_WIDTH_PX)
            val heightPx = (widthPx / BUNKOBON_ASPECT_RATIO).roundToInt().coerceAtLeast(1)
            return RoamSpriteConfig(
                skeuomorphic = skeuomorphic,
                isDark = isDark,
                spriteWidthPx = widthPx,
                spriteHeightPx = heightPx,
                density = density.density,
                fontScale = density.fontScale,
                layoutDirection = layoutDirection,
                localeList = localeList,
                unknownTitle = unknownTitle,
                surfaceBrightArgb = surfaceBright.toArgb(),
            )
        }
    }
}

internal class RoamCoverSprite(
    val bitmap: Bitmap,
    val contentHash: Int,
    val readyNanos: Long,
    val byteCount: Long = bitmap.allocationByteCount.toLong().coerceAtLeast(1L),
)

/**
 * 工作集钉扎式访问序 LRU 存储：
 * 任何属于当前在屏 `pinnedKeys` 的条目永不被预算裁剪驱逐，彻底杜绝缩小缩放高密同屏下的抖动死循环；
 * 移出屏幕后下一次同步即按 LRU 顺序回收回预算上限。
 */
internal class RoamPinnedLruStore<V>(
    private val maxBytes: Long,
    private val sizeOf: (V) -> Long,
) {
    private val entries = LinkedHashMap<Long, V>(128, 0.75f, true)
    private val pinnedKeys = HashSet<Long>(96)
    private val prefetchBudgetBytes: Long = (maxBytes * PREFETCH_HEADROOM_RATIO).toLong()

    var totalBytes: Long = 0L
        private set

    val size: Int
        get() = entries.size

    fun get(key: Long): V? = entries[key]

    fun put(key: Long, value: V) {
        val nextBytes = sizeOf(value).coerceAtLeast(1L)
        val previous = entries.put(key, value)
        if (previous != null) {
            totalBytes -= sizeOf(previous).coerceAtLeast(1L)
        }
        totalBytes += nextBytes
        trimToBudget()
    }

    fun updatePinnedKeys(nextPinned: Set<Long>) {
        if (pinnedKeys.size == nextPinned.size && pinnedKeys.containsAll(nextPinned)) {
            return
        }
        pinnedKeys.clear()
        pinnedKeys.addAll(nextPinned)
        trimToBudget()
    }

    fun hasPrefetchHeadroom(): Boolean = totalBytes < prefetchBudgetBytes

    fun clear() {
        entries.clear()
        pinnedKeys.clear()
        totalBytes = 0L
    }

    private fun trimToBudget() {
        if (totalBytes <= maxBytes) return
        val iterator = entries.entries.iterator()
        while (totalBytes > maxBytes && iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key in pinnedKeys) continue
            totalBytes -= sizeOf(entry.value).coerceAtLeast(1L)
            iterator.remove()
        }
    }
}

internal class RoamShadowSprite(
    val bitmap: Bitmap,
    val bleedLeftFraction: Float,
    val bleedTopFraction: Float,
    val bleedRightFraction: Float,
    val bleedBottomFraction: Float,
)

internal class RoamShadowTextures(
    val subtle: RoamShadowSprite,
    val card: RoamShadowSprite,
)

/**
 * 漫游模式 GPU 封面纹理缓存：
 * 在后台线程一次性将封面位图（或程序化封面）+ 拟物书芯 + 光影折痕烘焙为不可变 `HARDWARE` GPU 纹理，
 * 并预烘焙两张共享柔影贴图，使主画布绘制每本书退化为 2 次零模糊纹理 Blit。
 */
@Stable
internal class RoamCoverSpriteCache(
    context: Context,
    private val scope: CoroutineScope,
    private val fontFamilyResolver: FontFamily.Resolver,
    private val isInspectionMode: Boolean,
) {
    private val appContext: Context = context.applicationContext
    private val maxCacheBytes: Long = (Runtime.getRuntime().maxMemory() / HEAP_BUDGET_DIVISOR)
        .coerceIn(MIN_CACHE_BYTES, MAX_CACHE_BYTES)

    private val cacheLock = Any()
    private val spriteStore = RoamPinnedLruStore<RoamCoverSprite>(
        maxBytes = maxCacheBytes,
        sizeOf = { it.byteCount },
    )
    private val inFlightJobs = ConcurrentHashMap<Long, Job>()
    private val decodeSemaphore = Semaphore(MAX_CONCURRENT_BAKES)

    @Volatile
    private var activeConfig: RoamSpriteConfig? = null

    @Volatile
    private var configGeneration: Int = 0

    @Volatile
    private var cachedShadows: RoamShadowTextures? = null

    /** 仅在 Draw 阶段读取，单次烘焙完成后触发 0 重组的 `invalidateDraw`。 */
    var readyVersion: Int by mutableIntStateOf(0)
        private set

    fun syncConfig(config: RoamSpriteConfig) {
        val prev = activeConfig
        if (prev == config) return
        activeConfig = config
        configGeneration++
        cancelAllInFlight()
        synchronized(cacheLock) {
            spriteStore.clear()
        }
        cachedShadows = buildShadowTextures(
            isDark = config.isDark,
            skeuomorphic = config.skeuomorphic,
            density = Density(config.density, config.fontScale),
        )
        readyVersion++
    }

    fun shadows(): RoamShadowTextures? = cachedShadows

    fun syncPinnedBooks(onScreenBookIds: Set<Long>) {
        synchronized(cacheLock) {
            spriteStore.updatePinnedKeys(onScreenBookIds)
        }
    }

    fun hasPrefetchHeadroom(): Boolean {
        if (inFlightJobs.size >= MAX_CONCURRENT_BAKES) return false
        return synchronized(cacheLock) { spriteStore.hasPrefetchHeadroom() }
    }

    fun getCached(book: Book): RoamCoverSprite? {
        val expectedHash = computeContentHash(book)
        val entry = synchronized(cacheLock) { spriteStore.get(book.id) } ?: return null
        return if (entry.contentHash == expectedHash) entry else null
    }

    fun ensureVisibleLoaded(book: Book): RoamCoverSprite? {
        val existing = getCached(book)
        if (existing != null) return existing
        val config = activeConfig ?: return null

        if (isInspectionMode) {
            val sprite = bakeCoverSprite(book, config, immediateFade = true)
            synchronized(cacheLock) { spriteStore.put(book.id, sprite) }
            return sprite
        }

        requestAsyncBake(book, config)
        return null
    }

    fun prefetchIfHeadroom(book: Book): Boolean {
        if (isInspectionMode) return false
        if (getCached(book) != null) return true
        if (!hasPrefetchHeadroom()) return false
        val config = activeConfig ?: return false
        requestAsyncBake(book, config)
        return true
    }

    fun pruneInFlightOutside(keepBookIds: Set<Long>) {
        if (inFlightJobs.isEmpty()) return
        val iterator = inFlightJobs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in keepBookIds) {
                entry.value.cancel()
                iterator.remove()
            }
        }
    }

    fun clear() {
        cancelAllInFlight()
        synchronized(cacheLock) {
            spriteStore.clear()
        }
        cachedShadows = null
        activeConfig = null
    }

    private fun cancelAllInFlight() {
        val iterator = inFlightJobs.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.cancel()
            iterator.remove()
        }
    }

    private fun requestAsyncBake(book: Book, config: RoamSpriteConfig) {
        val bookId = book.id
        if (inFlightJobs.containsKey(bookId)) return
        val generation = configGeneration
        val job = scope.launch(Dispatchers.IO) {
            try {
                decodeSemaphore.withPermit {
                    if (generation != configGeneration) return@withPermit
                    val sprite = bakeCoverSprite(book, config, immediateFade = false)
                    if (generation != configGeneration) return@withPermit
                    synchronized(cacheLock) {
                        spriteStore.put(bookId, sprite)
                    }
                    scope.launch(Dispatchers.Main.immediate) {
                        if (generation == configGeneration) {
                            readyVersion++
                        }
                    }
                }
            } catch (_: CancellationException) {
                // 书本已滚出视野，静默取消烘焙。
            } finally {
                inFlightJobs.remove(bookId)
            }
        }
        val previous = inFlightJobs.putIfAbsent(bookId, job)
        if (previous != null) {
            job.cancel()
        }
    }

    private fun bakeCoverSprite(
        book: Book,
        config: RoamSpriteConfig,
        immediateFade: Boolean,
    ): RoamCoverSprite {
        val totalW = config.spriteWidthPx
        val totalH = config.spriteHeightPx
        val density = Density(config.density, config.fontScale)
        val faceW = config.faceSize.width
        val faceH = config.faceSize.height

        val decodedCover = decodeCoverBitmapIfAvailable(book.coverPath, faceW, faceH)
        val softwareBitmap = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val imageBitmap = softwareBitmap.asImageBitmap()
        val composeCanvas = Canvas(imageBitmap)
        val drawScope = CanvasDrawScope()

        val coverShape = bookCoverShape(config.skeuomorphic)
        val cutEdgeColor = if (config.isDark) DARK_COVER_CUT_EDGE else LIGHT_COVER_CUT_EDGE
        val surfaceBright = Color(config.surfaceBrightArgb)

        drawScope.draw(
            density = density,
            layoutDirection = config.layoutDirection,
            canvas = composeCanvas,
            size = Size(totalW.toFloat(), totalH.toFloat()),
        ) {
            if (config.skeuomorphic) {
                drawBakedPageBlock(isDark = config.isDark, depthPx = config.pageDepthPx)
            }

            val faceSize = Size(faceW.toFloat(), faceH.toFloat())
            val faceOutline = coverShape.createOutline(faceSize, config.layoutDirection, density)
            val faceClipPath = Path().apply { addOutlineToPath(this, faceOutline) }

            clipPath(faceClipPath) {
                drawRect(color = surfaceBright, size = faceSize)
                if (decodedCover != null) {
                    drawImage(
                        image = decodedCover.asImageBitmap(),
                        dstSize = IntSize(faceW, faceH),
                    )
                } else {
                    val cleanTitle = book.title.trim().ifEmpty { config.unknownTitle }
                    val isCjk = isCjkBookTitle(cleanTitle)
                    val spec = resolveProceduralCoverSpec(cleanTitle, config.isDark)
                    val textMeasurer = TextMeasurer(
                        defaultFontFamilyResolver = fontFamilyResolver,
                        defaultDensity = density,
                        defaultLayoutDirection = config.layoutDirection,
                        defaultLocaleList = config.localeList,
                        cacheSize = 0,
                    )
                    val proceduralDrawer = buildEditorialProceduralCoverDrawer(
                        size = faceSize,
                        density = density,
                        cleanTitle = cleanTitle,
                        author = formatCreatorListForContext(appContext, book.authors),
                        isCjk = isCjk,
                        spec = spec,
                        textMeasurer = textMeasurer,
                    )
                    withTransform({ clipRect(0f, 0f, faceSize.width, faceSize.height) }) {
                        proceduralDrawer()
                    }
                }
                drawBakedCoverLighting(
                    faceSize = faceSize,
                    faceOutline = faceOutline,
                    cutEdgeColor = cutEdgeColor,
                    showSpineLine = config.skeuomorphic,
                )
            }
        }
        decodedCover?.recycle()

        val gpuBitmap = softwareBitmap.toImmutableGpuBitmap()
        val readyNanos = if (immediateFade) 0L else System.nanoTime()
        return RoamCoverSprite(
            bitmap = gpuBitmap,
            contentHash = computeContentHash(book),
            readyNanos = readyNanos,
        )
    }

    private fun decodeCoverBitmapIfAvailable(
        coverPath: String?,
        targetW: Int,
        targetH: Int,
    ): Bitmap? {
        val file: File = resolveCoverFileHandle(appContext, coverPath) ?: return null
        if (!file.exists() || file.length() <= 0L) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val srcW = info.size.width.coerceAtLeast(1)
                val srcH = info.size.height.coerceAtLeast(1)
                val scale = maxOf(targetW.toFloat() / srcW, targetH.toFloat() / srcH)
                val scaledW = (srcW * scale).roundToInt().coerceAtLeast(targetW)
                val scaledH = (srcH * scale).roundToInt().coerceAtLeast(targetH)
                decoder.setTargetSize(scaledW, scaledH)
                val left = ((scaledW - targetW) / 2).coerceAtLeast(0)
                val top = ((scaledH - targetH) / 2).coerceAtLeast(0)
                decoder.setCrop(Rect(left, top, left + targetW, top + targetH))
            }
        }.getOrNull()
    }

    private fun computeContentHash(book: Book): Int {
        var h = book.coverPath?.hashCode() ?: 0
        h = 31 * h + book.title.hashCode()
        h = 31 * h + book.authors.hashCode()
        return h
    }
}

private fun DrawScope.drawBakedPageBlock(
    isDark: Boolean,
    depthPx: Float,
) {
    val paper = if (isDark) DARK_PAPER_COLOR else LIGHT_PAPER_COLOR
    val paperShade = if (isDark) DARK_PAPER_SHADE else LIGHT_PAPER_SHADE
    val pageLineColor = (if (isDark) DARK_PAPER_LINE else LIGHT_PAPER_LINE).copy(alpha = 0.55f)

    val blockOutline = PageBlockShape.createOutline(size, layoutDirection, this)
    val blockClipPath = Path().apply { addOutlineToPath(this, blockOutline) }
    val widthMinusDepth = size.width - depthPx
    val heightMinusDepth = size.height - depthPx
    val aoWidth = 1.5.dp.toPx()
    val hair = 0.5.dp.toPx()

    clipPath(blockClipPath) {
        drawOutline(
            outline = blockOutline,
            brush = Brush.linearGradient(
                colors = listOf(paper, paperShade),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
        val layers = 3
        for (i in 1..layers) {
            val step = depthPx * i / (layers + 1)
            val x = widthMinusDepth + step
            drawLine(
                color = pageLineColor,
                start = Offset(x, 0f),
                end = Offset(x, heightMinusDepth),
                strokeWidth = hair,
            )
            val y = heightMinusDepth + step
            drawLine(
                color = pageLineColor,
                start = Offset(0f, y),
                end = Offset(widthMinusDepth, y),
                strokeWidth = hair,
            )
        }
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
                startX = widthMinusDepth,
                endX = widthMinusDepth + aoWidth,
            ),
            topLeft = Offset(widthMinusDepth, 0f),
            size = Size(aoWidth, heightMinusDepth + aoWidth),
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
                startY = heightMinusDepth,
                endY = heightMinusDepth + aoWidth,
            ),
            topLeft = Offset(0f, heightMinusDepth),
            size = Size(widthMinusDepth + aoWidth, aoWidth),
        )
        drawOutline(
            outline = blockOutline,
            color = Color.Black.copy(alpha = 0.08f),
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

private fun DrawScope.drawBakedCoverLighting(
    faceSize: Size,
    faceOutline: androidx.compose.ui.graphics.Outline,
    cutEdgeColor: Color,
    showSpineLine: Boolean,
) {
    if (showSpineLine) {
        drawRect(
            brush = Brush.linearGradient(
                colorStops = COVER_HIGHLIGHT_STOPS,
                start = Offset.Zero,
                end = Offset(faceSize.width, faceSize.height),
            ),
            size = faceSize,
        )
        val hingeWidth = faceSize.width * 0.10f
        drawRect(
            brush = Brush.horizontalGradient(
                colorStops = COVER_SPINE_STOPS,
                startX = 0f,
                endX = hingeWidth,
            ),
            size = Size(hingeWidth, faceSize.height),
        )
    }
    drawOutline(
        outline = faceOutline,
        color = cutEdgeColor,
        style = Stroke(width = 0.5.dp.toPx()),
    )
}

private fun addOutlineToPath(
    path: Path,
    outline: androidx.compose.ui.graphics.Outline,
) {
    when (outline) {
        is androidx.compose.ui.graphics.Outline.Rectangle -> path.addRect(outline.rect)
        is androidx.compose.ui.graphics.Outline.Rounded -> path.addRoundRect(outline.roundRect)
        is androidx.compose.ui.graphics.Outline.Generic -> path.addPath(outline.path)
    }
}

private fun buildShadowTextures(
    isDark: Boolean,
    skeuomorphic: Boolean,
    density: Density,
): RoamShadowTextures = RoamShadowTextures(
    subtle = bakeSingleShadowSprite(AperireShadowLevel.Subtle, isDark, skeuomorphic, density),
    card = bakeSingleShadowSprite(AperireShadowLevel.Card, isDark, skeuomorphic, density),
)

private fun bakeSingleShadowSprite(
    level: AperireShadowLevel,
    isDark: Boolean,
    skeuomorphic: Boolean,
    density: Density,
): RoamShadowSprite {
    val refScale = SHADOW_BASE_WIDTH_PX / (104f * density.density).coerceAtLeast(1f)
    val keyRadiusPx = (with(density) { level.keyRadius.toPx() } * refScale).coerceAtLeast(1.5f)
    val keyOffsetYPx = with(density) { level.keyOffsetY.toPx() } * refScale
    val ambientRadiusPx = (with(density) { level.ambientRadius.toPx() } * refScale).coerceAtLeast(1f)
    val ambientOffsetYPx = with(density) { level.ambientOffsetY.toPx() } * refScale
    val cornerRadiusPx = (with(density) { (if (skeuomorphic) 7.dp else 10.dp).toPx() } * refScale).coerceAtLeast(2f)

    val bleedH = (keyRadiusPx * 2.2f).roundToInt().coerceAtLeast(6)
    val bleedTop = (keyRadiusPx * 1.8f).roundToInt().coerceAtLeast(6)
    val bleedBottom = (keyRadiusPx * 2.4f + keyOffsetYPx).roundToInt().coerceAtLeast(8)

    val totalW = SHADOW_BASE_WIDTH_PX + bleedH * 2
    val totalH = SHADOW_BASE_HEIGHT_PX + bleedTop + bleedBottom
    val softwareBitmap = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(softwareBitmap)

    val keyAlpha = if (isDark) level.darkKeyAlpha else level.lightKeyAlpha
    val ambientAlpha = if (isDark) level.darkAmbientAlpha else level.lightAmbientAlpha

    val cardRect = RectF(
        bleedH.toFloat(),
        bleedTop.toFloat(),
        (bleedH + SHADOW_BASE_WIDTH_PX).toFloat(),
        (bleedTop + SHADOW_BASE_HEIGHT_PX).toFloat(),
    )

    val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb((keyAlpha * 255f).roundToInt().coerceIn(0, 255), 0, 0, 0)
        maskFilter = BlurMaskFilter(keyRadiusPx, BlurMaskFilter.Blur.NORMAL)
    }
    canvas.save()
    canvas.translate(0f, keyOffsetYPx)
    canvas.drawRoundRect(cardRect, cornerRadiusPx, cornerRadiusPx, keyPaint)
    canvas.restore()

    val ambientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb((ambientAlpha * 255f).roundToInt().coerceIn(0, 255), 0, 0, 0)
        maskFilter = BlurMaskFilter(ambientRadiusPx, BlurMaskFilter.Blur.NORMAL)
    }
    canvas.save()
    canvas.translate(0f, ambientOffsetYPx)
    canvas.drawRoundRect(cardRect, cornerRadiusPx, cornerRadiusPx, ambientPaint)
    canvas.restore()

    return RoamShadowSprite(
        bitmap = softwareBitmap.toImmutableGpuBitmap(),
        bleedLeftFraction = bleedH.toFloat() / SHADOW_BASE_WIDTH_PX,
        bleedTopFraction = bleedTop.toFloat() / SHADOW_BASE_HEIGHT_PX,
        bleedRightFraction = bleedH.toFloat() / SHADOW_BASE_WIDTH_PX,
        bleedBottomFraction = bleedBottom.toFloat() / SHADOW_BASE_HEIGHT_PX,
    )
}

private fun Bitmap.toImmutableGpuBitmap(): Bitmap {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val hardware = runCatching { copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
        if (hardware != null) {
            recycle()
            return hardware
        }
    }
    return this
}
