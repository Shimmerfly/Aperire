package com.dollchestra.aperire.ui.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.RoamCoverColor
import com.dollchestra.aperire.ui.components.book.procedural.resolveProceduralCoverSpec
import com.dollchestra.aperire.ui.components.book.resolveCoverFileHandle
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val SAMPLE_TARGET_EDGE_PX = 24
private const val CROP_MARGIN_FRACTION = 0.08f
private const val HUE_BIN_COUNT = 36
private const val HUE_BIN_DEGREES = 360f / HUE_BIN_COUNT
private const val PIXEL_CHROMA_MIN_SAT = 0.14f
private const val PIXEL_CHROMA_MIN_LIGHT = 0.08f
private const val PIXEL_CHROMA_MAX_LIGHT = 0.93f
private const val MIN_CHROMATIC_PIXEL_RATIO = 0.10f
private const val MAX_CONCURRENT_COLOR_DECODES = 4
private const val MAX_COLOR_CACHE_ENTRIES = 4096
private const val DEG_TO_RAD = (PI / 180.0).toFloat()
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

/**
 * 漫游色相书墙封面主色提取与进程内缓存。
 * 真实封面以极低采样率（~24px）离线统计加权 HSL 色相直方图；无封面书直接复用程序化封面底色。
 */
internal object RoamCoverColorExtractor {

    private val colorCache = ConcurrentHashMap<String, RoamCoverColor>()
    private val decodeSemaphore = Semaphore(MAX_CONCURRENT_COLOR_DECODES)

    fun readCachedColors(
        books: List<Book>,
        isDarkSurface: Boolean,
    ): Map<Long, RoamCoverColor> {
        if (books.isEmpty()) return emptyMap()
        val result = HashMap<Long, RoamCoverColor>(books.size)
        for (book in books) {
            colorCache[cacheKey(book, isDarkSurface)]?.let { result[book.id] = it }
        }
        return result
    }

    suspend fun extractAll(
        context: Context,
        books: List<Book>,
        isDarkSurface: Boolean,
    ): Map<Long, RoamCoverColor> {
        if (books.isEmpty()) return emptyMap()
        val appContext = context.applicationContext
        val result = HashMap<Long, RoamCoverColor>(books.size)
        val missing = ArrayList<Book>()

        for (book in books) {
            val key = cacheKey(book, isDarkSurface)
            val cached = colorCache[key]
            if (cached != null) {
                result[book.id] = cached
            } else {
                missing.add(book)
            }
        }
        if (missing.isEmpty()) return result

        if (colorCache.size > MAX_COLOR_CACHE_ENTRIES) {
            colorCache.clear()
        }

        val extracted = withContext(Dispatchers.IO) {
            coroutineScope {
                missing.map { book ->
                    async {
                        val color = decodeSemaphore.withPermit {
                            extractSingleBookColor(appContext, book, isDarkSurface)
                        }
                        book.id to (cacheKey(book, isDarkSurface) to color)
                    }
                }.awaitAll()
            }
        }

        for ((bookId, keyAndColor) in extracted) {
            val (key, color) = keyAndColor
            colorCache[key] = color
            result[bookId] = color
        }
        return result
    }

    private fun cacheKey(book: Book, isDarkSurface: Boolean): String {
        val coverPath = book.coverPath
        return if (!coverPath.isNullOrBlank()) {
            "img|$coverPath|${book.coverHash.orEmpty()}"
        } else {
            "proc|${book.title}|${if (isDarkSurface) 1 else 0}"
        }
    }

    private fun extractSingleBookColor(
        context: Context,
        book: Book,
        isDarkSurface: Boolean,
    ): RoamCoverColor {
        val coverFile = resolveCoverFileHandle(context, book.coverPath)
        if (coverFile != null) {
            decodeAndExtractFileColor(coverFile)?.let { return it }
        }
        val spec = resolveProceduralCoverSpec(book.title, isDarkSurface)
        return composeColorToRoamCoverColor(spec.palette.background)
    }

    private fun decodeAndExtractFileColor(file: File): RoamCoverColor? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val shortEdge = min(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (shortEdge / (sampleSize * 2) >= SAMPLE_TARGET_EDGE_PX) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            extractDominantRoamCoverColor(pixels = pixels, width = w, height = h)
        } finally {
            bitmap.recycle()
        }
    }
}

internal fun composeColorToRoamCoverColor(color: Color): RoamCoverColor {
    val hsl = rgbToHsl(color.red, color.green, color.blue)
    return RoamCoverColor(
        hueDegrees = hsl.hueDegrees,
        saturation = hsl.saturation,
        lightness = hsl.lightness,
    )
}

/**
 * 从采样像素矩阵提取封面主导 HSL：
 * 忽略四周裁切边缘噪点，以饱和度加权的 36 桶色相直方图（±1 邻桶圆周平滑）锁定主色域；
 * 有彩色像素占比过低时归为无彩色并保留真实平均明度。
 */
internal fun extractDominantRoamCoverColor(
    pixels: IntArray,
    width: Int,
    height: Int,
): RoamCoverColor {
    if (pixels.isEmpty() || width <= 0 || height <= 0) {
        return RoamCoverColor(hueDegrees = 0f, saturation = 0f, lightness = 0.5f)
    }

    val startX = (width * CROP_MARGIN_FRACTION).toInt().coerceIn(0, max(0, width - 1))
    val endX = (width * (1f - CROP_MARGIN_FRACTION)).toInt().coerceIn(startX + 1, width)
    val startY = (height * CROP_MARGIN_FRACTION).toInt().coerceIn(0, max(0, height - 1))
    val endY = (height * (1f - CROP_MARGIN_FRACTION)).toInt().coerceIn(startY + 1, height)

    val binWeight = FloatArray(HUE_BIN_COUNT)
    val binSin = FloatArray(HUE_BIN_COUNT)
    val binCos = FloatArray(HUE_BIN_COUNT)
    val binSat = FloatArray(HUE_BIN_COUNT)
    val binLight = FloatArray(HUE_BIN_COUNT)

    var sampledCount = 0
    var chromaticCount = 0
    var totalSat = 0f
    var totalLight = 0f

    for (y in startY until endY) {
        val rowOffset = y * width
        for (x in startX until endX) {
            val argb = pixels[rowOffset + x]
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val hsl = rgbToHsl(r, g, b)
            sampledCount++
            totalSat += hsl.saturation
            totalLight += hsl.lightness

            if (hsl.saturation >= PIXEL_CHROMA_MIN_SAT &&
                hsl.lightness in PIXEL_CHROMA_MIN_LIGHT..PIXEL_CHROMA_MAX_LIGHT
            ) {
                chromaticCount++
                val bin = ((hsl.hueDegrees / HUE_BIN_DEGREES).toInt()).coerceIn(0, HUE_BIN_COUNT - 1)
                val midLightBonus = 1f - abs(hsl.lightness - 0.5f) * 1.1f
                val w = 0.25f + hsl.saturation * hsl.saturation * 2.5f * midLightBonus.coerceAtLeast(0.2f)
                val rad = hsl.hueDegrees * DEG_TO_RAD
                binWeight[bin] += w
                binSin[bin] += sin(rad) * w
                binCos[bin] += cos(rad) * w
                binSat[bin] += hsl.saturation * w
                binLight[bin] += hsl.lightness * w
            }
        }
    }

    if (sampledCount <= 0) {
        return RoamCoverColor(hueDegrees = 0f, saturation = 0f, lightness = 0.5f)
    }

    val avgSat = (totalSat / sampledCount).coerceIn(0f, 1f)
    val avgLight = (totalLight / sampledCount).coerceIn(0f, 1f)
    val chromaticRatio = chromaticCount.toFloat() / sampledCount.toFloat()
    if (chromaticRatio < MIN_CHROMATIC_PIXEL_RATIO) {
        return RoamCoverColor(
            hueDegrees = 0f,
            saturation = avgSat.coerceAtMost(RoamCoverColor.CHROMATIC_SATURATION_THRESHOLD * 0.65f),
            lightness = avgLight,
        )
    }

    var bestBin = 0
    var bestWindowWeight = -1f
    for (bin in 0 until HUE_BIN_COUNT) {
        val prev = (bin + HUE_BIN_COUNT - 1) % HUE_BIN_COUNT
        val next = (bin + 1) % HUE_BIN_COUNT
        val windowWeight = binWeight[prev] * 0.5f + binWeight[bin] + binWeight[next] * 0.5f
        if (windowWeight > bestWindowWeight) {
            bestWindowWeight = windowWeight
            bestBin = bin
        }
    }

    val prev = (bestBin + HUE_BIN_COUNT - 1) % HUE_BIN_COUNT
    val next = (bestBin + 1) % HUE_BIN_COUNT
    val sumW = binWeight[prev] + binWeight[bestBin] + binWeight[next]
    if (sumW <= 1e-5f) {
        return RoamCoverColor(hueDegrees = 0f, saturation = 0f, lightness = avgLight)
    }

    val sinSum = binSin[prev] + binSin[bestBin] + binSin[next]
    val cosSum = binCos[prev] + binCos[bestBin] + binCos[next]
    val meanHue = ((atan2(sinSum, cosSum) * RAD_TO_DEG) % 360f + 360f) % 360f
    val meanSat = ((binSat[prev] + binSat[bestBin] + binSat[next]) / sumW).coerceIn(0f, 1f)
    val meanLight = ((binLight[prev] + binLight[bestBin] + binLight[next]) / sumW).coerceIn(0f, 1f)
    // 兼顾主体明度与封面整体明暗，避免白底小彩图被排入深色层。
    val blendedLight = (meanLight * 0.55f + avgLight * 0.45f).coerceIn(0f, 1f)

    return RoamCoverColor(
        hueDegrees = meanHue,
        saturation = meanSat,
        lightness = blendedLight,
    )
}

private data class HslSample(
    val hueDegrees: Float,
    val saturation: Float,
    val lightness: Float,
)

private fun rgbToHsl(r: Float, g: Float, b: Float): HslSample {
    val maxC = max(r, max(g, b))
    val minC = min(r, min(g, b))
    val l = (maxC + minC) * 0.5f
    val d = maxC - minC
    if (d <= 1e-5f) {
        return HslSample(hueDegrees = 0f, saturation = 0f, lightness = l)
    }
    val s = d / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-5f)
    val rawHue = when (maxC) {
        r -> ((g - b) / d) + (if (g < b) 6f else 0f)
        g -> ((b - r) / d) + 2f
        else -> ((r - g) / d) + 4f
    }
    val hue = ((rawHue * 60f) % 360f + 360f) % 360f
    return HslSample(
        hueDegrees = hue,
        saturation = s.coerceIn(0f, 1f),
        lightness = l.coerceIn(0f, 1f),
    )
}
