package com.dollchestra.aperire.ui.designsystem.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.dollchestra.aperire.domain.book.CoverColorProfile
import com.dollchestra.aperire.domain.library.RoamCoverColor
import com.materialkolor.dislike.DislikeAnalyzer
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val CROP_MARGIN_FRACTION = 0.08f
private const val DEG_TO_RAD = (PI / 180.0).toFloat()
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

// Roam 色相书墙 HSL 主色直方图参数
private const val ROAM_HUE_BIN_COUNT = 36
private const val ROAM_HUE_BIN_DEGREES = 360f / ROAM_HUE_BIN_COUNT
private const val ROAM_PIXEL_CHROMA_MIN_SAT = 0.14f
private const val ROAM_PIXEL_CHROMA_MIN_LIGHT = 0.08f
private const val ROAM_PIXEL_CHROMA_MAX_LIGHT = 0.93f
private const val ROAM_MIN_CHROMATIC_PIXEL_RATIO = 0.10f

// 书籍主题色 QuantizerCelebi + 空间聚焦与互补焦点 HCT 评分参数
private const val THEME_CROP_MARGIN_FRACTION = 0.03f
private const val THEME_SAMPLE_TARGET_EDGE_PX = 64
private const val THEME_QUANTIZE_MAX_COLORS = 96
private const val THEME_HUE_DEGREES = 360
private const val THEME_HUE_NEIGHBORHOOD_RADIUS = 15
private const val THEME_MIN_CANDIDATE_CHROMA = 16.0
private const val THEME_EXPRESSIVE_MIN_CHROMA = 13.5
private const val THEME_EXPRESSIVE_MIN_REL_SAT = 0.48
private const val THEME_PAPER_WHITE_MIN_TONE = 84.0
private const val THEME_PAPER_WHITE_MAX_CHROMA = 20.0
private const val THEME_PAPER_WHITE_MAX_REL_SAT = 0.55
private const val THEME_BRIGHT_PAPER_MIN_TONE = 88.0
private const val THEME_BRIGHT_PAPER_MAX_CHROMA = 16.0
private const val THEME_BRIGHT_PAPER_MAX_REL_SAT = 0.65
private const val THEME_WARM_YELLOW_MIN_HUE = 58.0
private const val THEME_WARM_YELLOW_MAX_HUE = 115.0
private const val THEME_INK_BLACK_MAX_TONE = 25.0
private const val THEME_INK_BLACK_MAX_CHROMA = 19.0
private const val THEME_INK_BLACK_MAX_REL_SAT = 0.58
private const val THEME_GAMUT_HUE_STEP = 10
private const val THEME_GAMUT_HUE_BUCKETS = 36
private const val THEME_GAMUT_TONE_STEP = 10
private const val THEME_GAMUT_TONE_BUCKETS = 9
private const val THEME_GAMUT_MIN_CHROMA_FLOOR = 12.0
private const val THEME_DARK_CLOTH_MIN_TONE = 10.0
private const val THEME_DARK_CLOTH_MAX_TONE = 32.0
private const val THEME_DARK_CLOTH_MIN_CHROMA = 13.5
private const val THEME_DARK_CLOTH_MIN_CHROMA_TONE_RATIO = 0.58
private const val THEME_DARK_CLOTH_MIN_COVERAGE = 0.45
private const val THEME_DARK_CLOTH_HUE_RADIUS = 18.0
private const val THEME_MIN_CHROMATIC_COVERAGE = 0.05
private const val THEME_VIVID_FOCAL_MIN_CHROMA = 32.0
private const val THEME_VIVID_FOCAL_MIN_TONE = 20.0
private const val THEME_VIVID_FOCAL_MAX_TONE = 84.0
private const val THEME_VIVID_FOCAL_YELLOW_MAX_TONE = 92.0
private const val THEME_VIVID_FOCAL_MIN_COVERAGE = 0.022
private const val THEME_BOTTOM_OBI_START_FRACTION = 0.68
private const val THEME_CORNER_X_FRACTION = 0.16
private const val THEME_CORNER_TOP_FRACTION = 0.14
private const val THEME_CORNER_BOTTOM_FRACTION = 0.74
private const val THEME_HERO_MIN_X = 0.10
private const val THEME_HERO_MAX_X = 0.90
private const val THEME_HERO_MIN_Y = 0.12
private const val THEME_HERO_MAX_Y = 0.62
private const val THEME_WEIGHT_LOW_PRIORITY = 1
private const val THEME_WEIGHT_NORMAL = 2
private const val THEME_WEIGHT_HERO = 3
private const val THEME_SALIENCE_MIN_WEIGHT = 0.30
private const val THEME_SALIENCE_CAP_CHROMA = 40.0
private const val THEME_SALIENCE_NEON_START_CHROMA = 68.0
private const val THEME_SALIENCE_NEON_SPAN = 30.0
private const val THEME_SALIENCE_NEON_MAX_DAMP = 0.55
private const val THEME_NEON_INK_THRESHOLD_CHROMA = 72.0
private const val THEME_NEON_PENALTY_START_CHROMA = 74.0
private const val THEME_NEON_PENALTY_SPAN = 26.0
private const val THEME_NEON_PENALTY_MAX_DAMP = 0.48
private const val THEME_TITLE_OVERLAY_MAX_EXCITED = 0.65
private const val THEME_TITLE_OVERLAY_MIN_NEON_SHARE = 0.05
private const val THEME_TITLE_OVERLAY_SMOOTH_THRESHOLD = 0.72
private const val THEME_TITLE_OVERLAY_HIGH_NEON_SHARE = 0.18
private const val THEME_TITLE_OVERLAY_HIGH_NEON_SMOOTH_MULT = 0.75
private const val THEME_TITLE_OVERLAY_MIN_MULTIPLIER = 0.24
private const val THEME_COHERENCE_HUE_BINS = 36
private const val THEME_COHERENCE_SMOOTH_MAX_DIFF = 48.0
private const val THEME_COHERENCE_SHADED_MAX_DIFF = 76.0
private const val THEME_COHERENCE_BUCKET_SMOOTH_DIFF = 55.0
private const val THEME_COHERENCE_WEIGHT_SMOOTH = 3
private const val THEME_COHERENCE_WEIGHT_SHADED = 2
private const val THEME_COHERENCE_WEIGHT_STROKE = 1
private const val THEME_RAW_CHROMATIC_MIN_RGB_SPREAD = 36
private const val THEME_RAW_VIVID_MIN_RGB_SPREAD = 64
private const val THEME_FINE_LINE_MIN_WEIGHTED_CHROMATIC = 0.015
private const val THEME_FINE_LINE_MIN_WEIGHTED_VIVID = 0.008
private const val THEME_RGB_HUE_MIN_SPREAD = 20
private const val THEME_TARGET_CHROMA = 44.0
private const val THEME_CHROMA_TAPER_START = 72.0
private const val THEME_WEIGHT_PROPORTION = 0.70
private const val THEME_WEIGHT_REL_SAT = 14.0
private const val THEME_TARGET_REL_SAT = 0.55
private const val THEME_WEIGHT_CHROMA_NEON_TAPER = 0.35
private const val THEME_SKIN_MIN_HUE = 4.0
private const val THEME_SKIN_MAX_HUE = 36.0
private const val THEME_SKIN_MIN_CHROMA = 14.0
private const val THEME_SKIN_MAX_CHROMA = 28.0
private const val THEME_SKIN_MIN_TONE = 66.0
private const val THEME_SKIN_MAX_TONE = 90.0
private const val THEME_SKIN_TONE_PENALTY = 0.50
private const val THEME_SKIN_POPULATION_WEIGHT = 0.45
private const val THEME_MUDDY_YELLOW_PENALTY = 0.72
private const val THEME_EXTREME_TONE_PENALTY = 0.84
private const val THEME_FOCAL_DOMINANT_MIN_EXCITED = 0.52
private const val THEME_FOCAL_DOMINANT_HUE_RADIUS = 22.0
private const val THEME_FOCAL_MIN_HUE_CONTRAST = 75.0
private const val THEME_FOCAL_MIN_EXCITED = 0.030
private const val THEME_FOCAL_MAX_EXCITED = 0.35
private const val THEME_FOCAL_MIN_CHROMA = 40.0
private const val THEME_FOCAL_MAX_CHROMA = 74.0
private const val THEME_FOCAL_MAX_NEON_SHARE = 0.08
private const val THEME_FOCAL_MIN_CHROMA_OVER_BACKDROP_AVG = 10.0
private const val THEME_FOCAL_MAX_CHROMA_BELOW_BACKDROP_MAX = 3.0
private const val THEME_FOCAL_BONUS_SCALE = 1.05
private const val THEME_FOCAL_CHROMA_GAIN_DIVISOR = 15.0
// 对齐 DefaultSeedColorPresets（Tone ≈ 40, Chroma ≈ 35–48），金黄/暖杏区适度抬升 Tone 以防 sRGB 裁切发暗
private const val THEME_SEED_TARGET_TONE = 40.0
private const val THEME_SEED_APRICOT_TARGET_TONE = 44.0
private const val THEME_SEED_APRICOT_MIN_HUE = 40.0
private const val THEME_SEED_GOLD_TARGET_TONE = 52.0
private const val THEME_SEED_GOLD_MIN_HUE = 68.0
private const val THEME_SEED_GOLD_MAX_HUE = 105.0
private const val THEME_SEED_MIN_CHROMA = 30.0
private const val THEME_SEED_INPUT_LOW_CHROMA = 13.0
private const val THEME_SEED_INPUT_HIGH_CHROMA = 54.0
private const val THEME_SEED_GOLD_REFINE_MIN_HUE = 78.0
private const val THEME_SEED_GOLD_REFINE_TARGET_BASE = 76.0
private const val THEME_SEED_GOLD_REFINE_SPLIT_HUE = 108.0
private const val THEME_SEED_GOLD_REFINE_SLOPE = 0.36
private const val THEME_SEED_YELLOW_GREEN_MAX_HUE = 122.0
private const val THEME_SEED_YELLOW_GREEN_TARGET_HUE = 124.0
private const val THEME_SECONDARY_MIN_HUE_DISTANCE = 48.0
private const val THEME_SECONDARY_MIN_SCORE_RATIO = 0.25

private val PERCEPTUAL_MAX_CHROMA_ANCHORS = arrayOf(
    0.0 to 40.0,
    20.0 to 44.0,
    45.0 to 46.0,
    75.0 to 46.0,
    95.0 to 44.0,
    118.0 to 38.0,
    150.0 to 42.0,
    195.0 to 40.0,
    255.0 to 46.0,
    295.0 to 46.0,
    330.0 to 42.0,
    360.0 to 40.0,
)

private val GAMUT_MAX_CHROMA_TABLE: DoubleArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
    DoubleArray(THEME_GAMUT_HUE_BUCKETS * THEME_GAMUT_TONE_BUCKETS) { idx ->
        val hueBucket = idx / THEME_GAMUT_TONE_BUCKETS
        val toneBucket = idx % THEME_GAMUT_TONE_BUCKETS
        val hue = (hueBucket * THEME_GAMUT_HUE_STEP).toDouble()
        val tone = ((toneBucket + 1) * THEME_GAMUT_TONE_STEP).toDouble()
        max(THEME_GAMUT_MIN_CHROMA_FLOOR, Hct.from(hue, 120.0, tone).chroma)
    }
}

private const val MAX_CONCURRENT_COLOR_DECODES = 4
private const val MAX_PROFILE_CACHE_ENTRIES = 4096

/**
 * 封面解析出的书籍主题色种子模型。
 * 无封面或无法解码的书籍以 `null` 表示（回退全局主题色），与有封面无彩色（[Achromatic]）严格区分。
 */
@Immutable
sealed interface BookThemeSeed {
    @Immutable
    data class Chromatic(
        val primary: Color,
        val tertiary: Color? = null,
    ) : BookThemeSeed

    @Immutable
    data object Achromatic : BookThemeSeed
}

fun CoverColorProfile.toBookThemeSeed(): BookThemeSeed =
    if (isThemeChromatic && themePrimaryArgb != null) {
        BookThemeSeed.Chromatic(
            primary = Color(themePrimaryArgb!!),
            tertiary = themeTertiaryArgb?.let(::Color),
        )
    } else {
        BookThemeSeed.Achromatic
    }

fun extractCoverColorProfile(
    pixels: IntArray,
    width: Int,
    height: Int,
    coverHash: String,
): CoverColorProfile {
    val themeSeed = extractBookThemeSeed(pixels, width, height)
    val roamColor = extractDominantCoverColor(pixels, width, height)
    return when (themeSeed) {
        is BookThemeSeed.Chromatic -> CoverColorProfile(
            version = CoverColorProfile.CURRENT_VERSION,
            coverHash = coverHash,
            isThemeChromatic = true,
            themePrimaryArgb = themeSeed.primary.toArgb(),
            themeTertiaryArgb = themeSeed.tertiary?.toArgb(),
            roamHueDegrees = roamColor.hueDegrees,
            roamSaturation = roamColor.saturation,
            roamLightness = roamColor.lightness,
        )
        BookThemeSeed.Achromatic -> CoverColorProfile(
            version = CoverColorProfile.CURRENT_VERSION,
            coverHash = coverHash,
            isThemeChromatic = false,
            themePrimaryArgb = null,
            themeTertiaryArgb = null,
            roamHueDegrees = roamColor.hueDegrees,
            roamSaturation = roamColor.saturation,
            roamLightness = roamColor.lightness,
        )
    }
}

class DecodedCoverPixels(
    val pixels: IntArray,
    val width: Int,
    val height: Int,
)

/**
 * 跨页面共享的封面色彩单次解码提取与按 `coverHash` 索引的进程内缓存（服务书籍动态主题色与漫游色相书墙）。
 */
object CoverColorCache {

    private val profileCache = ConcurrentHashMap<String, CoverColorProfile>()
    private val proceduralRoamCache = ConcurrentHashMap<String, RoamCoverColor>()
    private val inFlightProfiles = ConcurrentHashMap<String, CompletableDeferred<CoverColorProfile?>>()
    private val decodeSemaphore = Semaphore(MAX_CONCURRENT_COLOR_DECODES)

    fun peekProfile(coverHash: String): CoverColorProfile? =
        profileCache[coverHash]?.takeIf { it.version == CoverColorProfile.CURRENT_VERSION }

    fun putProfile(profile: CoverColorProfile) {
        if (profile.coverHash.isBlank()) return
        if (profileCache.size >= MAX_PROFILE_CACHE_ENTRIES) {
            profileCache.clear()
        }
        profileCache[profile.coverHash] = profile
    }

    fun peekProceduralRoamColor(cacheKey: String): RoamCoverColor? = proceduralRoamCache[cacheKey]

    fun putProceduralRoamColor(cacheKey: String, color: RoamCoverColor) {
        if (proceduralRoamCache.size >= MAX_PROFILE_CACHE_ENTRIES) {
            proceduralRoamCache.clear()
        }
        proceduralRoamCache[cacheKey] = color
    }

    /**
     * 在调用方后台 IO 线程同步解码提取并写入内存缓存（供封面入库与更换时原子计算）。
     */
    fun resolveProfileSync(file: File, coverHash: String): CoverColorProfile? {
        if (coverHash.isBlank()) return null
        peekProfile(coverHash)?.let { return it }
        val decoded = decodeCoverSamplePixels(file, THEME_SAMPLE_TARGET_EDGE_PX) ?: return null
        val profile = extractCoverColorProfile(decoded.pixels, decoded.width, decoded.height, coverHash)
        putProfile(profile)
        return profile
    }

    suspend fun resolveProfileFromFile(
        file: File,
        coverHash: String,
    ): CoverColorProfile? {
        if (coverHash.isBlank()) return null
        peekProfile(coverHash)?.let { return it }

        val ownedDeferred = CompletableDeferred<CoverColorProfile?>()
        val existingDeferred = inFlightProfiles.putIfAbsent(coverHash, ownedDeferred)
        if (existingDeferred != null) {
            return existingDeferred.await()
        }

        return try {
            val extracted = withContext(Dispatchers.IO) {
                decodeSemaphore.withPermit {
                    resolveProfileSync(file, coverHash)
                }
            }
            ownedDeferred.complete(extracted)
            extracted
        } finally {
            if (!ownedDeferred.isCompleted) {
                ownedDeferred.complete(null)
            }
            inFlightProfiles.remove(coverHash, ownedDeferred)
        }
    }

    fun clear() {
        profileCache.clear()
        proceduralRoamCache.clear()
    }
}

fun decodeCoverSamplePixels(
    file: File,
    targetShortEdgePx: Int,
): DecodedCoverPixels? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val shortEdge = min(bounds.outWidth, bounds.outHeight)
    var sampleSize = 1
    while (shortEdge / (sampleSize * 2) >= targetShortEdgePx) {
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
        DecodedCoverPixels(pixels = pixels, width = w, height = h)
    } finally {
        bitmap.recycle()
    }
}

/**
 * 基于空间聚焦采样 + [QuantizerCelebi] 聚类与互补焦点 HCT 评分提取封面主题种子色：
 * 对底部腰封与四角降权、支持深色布面单色书封识别、抑制荧光平面标题劫持与浅肤色堆积，
 * 在大面积单一背景中提升互补高鲜明视觉焦点，并按内置色阶等感曲线输出主色与第三色。
 */
fun extractBookThemeSeed(
    pixels: IntArray,
    width: Int,
    height: Int,
): BookThemeSeed {
    if (pixels.isEmpty() || width <= 0 || height <= 0) {
        return BookThemeSeed.Achromatic
    }

    val sampledCover = computeSpatiallyWeightedCoverColors(pixels, width, height)
    val weightedColors = sampledCover.weightedColors
    val totalWeight = weightedColors.values.sum()
    if (weightedColors.isEmpty() || totalWeight <= 0.0) {
        return BookThemeSeed.Achromatic
    }

    val stats = collectCoverHueStats(weightedColors)
    if (!hasSufficientChromaticArt(stats, sampledCover, totalWeight)) {
        return resolveDarkClothFallback(stats.darkClothCandidates, stats.darkClothHuePop, stats.darkClothWeight, totalWeight)
    }

    val neighborhood = buildHueNeighborhoodStats(stats)
    val dominantBackdrop = resolveDominantBackdrop(
        candidates = stats.candidates,
        hueExcitedProportions = neighborhood.excitedProportions,
        expressiveExcitedProportions = neighborhood.expressiveExcitedProportions,
    )
    val scored = stats.candidates.map { cluster ->
        val neighborhoodRaw = neighborhood.rawWeights[cluster.hueBin]
        val localShare = if (neighborhoodRaw > 0.0) cluster.weight / neighborhoodRaw else 1.0
        val score = scoreBookThemeCandidate(
            argb = cluster.argb,
            hct = cluster.hct,
            excitedProportion = neighborhood.excitedProportions[cluster.hueBin],
            expressiveExcited = neighborhood.expressiveExcitedProportions[cluster.hueBin],
            neonShare = neighborhood.neonShares[cluster.hueBin],
            localShare = localShare,
            smoothRatios = sampledCover.hueSmoothRatios,
            backdrop = dominantBackdrop,
        )
        ScoredCandidate(hct = cluster.hct, score = score)
    }.sortedByDescending { it.score }

    val primaryCandidate = scored.firstOrNull() ?: return BookThemeSeed.Achromatic
    val primaryColor = normalizeBookThemeSeedColor(primaryCandidate.hct)
    val secondaryCandidate = scored.firstOrNull { candidate ->
        candidate.score >= primaryCandidate.score * THEME_SECONDARY_MIN_SCORE_RATIO &&
            circularHueDistance(candidate.hct.hue, primaryCandidate.hct.hue) >= THEME_SECONDARY_MIN_HUE_DISTANCE
    }
    return BookThemeSeed.Chromatic(
        primary = primaryColor,
        tertiary = secondaryCandidate?.let { normalizeBookThemeSeedColor(it.hct) },
    )
}

private fun collectCoverHueStats(weightedColors: Map<Int, Double>): CoverHueStats {
    val darkClothHuePop = DoubleArray(THEME_HUE_DEGREES)
    val darkClothCandidates = ArrayList<ScoredHctCluster>()
    var darkClothWeight = 0.0

    val huePopulation = DoubleArray(THEME_HUE_DEGREES)
    val expressiveHuePopulation = DoubleArray(THEME_HUE_DEGREES)
    val rawHueWeight = DoubleArray(THEME_HUE_DEGREES)
    val neonHueWeight = DoubleArray(THEME_HUE_DEGREES)
    val candidates = ArrayList<ScoredHctCluster>(weightedColors.size)
    var chromaticWeight = 0.0
    var vividFocalWeight = 0.0
    var totalSalienceWeight = 0.0
    var totalExpressiveSalienceWeight = 0.0

    for ((argb, weight) in weightedColors) {
        if (weight <= 0.0) continue
        val hct = Hct.fromInt(argb)
        val hueBin = ((hct.hue.roundToInt() % THEME_HUE_DEGREES) + THEME_HUE_DEGREES) % THEME_HUE_DEGREES

        if (isTintedDarkCloth(hct)) {
            darkClothHuePop[hueBin] += weight
            darkClothWeight += weight
            darkClothCandidates.add(ScoredHctCluster(argb = argb, hct = hct, hueBin = hueBin, weight = weight))
        }

        if (isEligibleBookThemeColor(hct)) {
            chromaticWeight += weight
            if (isVividFocalColor(hct)) {
                vividFocalWeight += weight
            }
            val baseSalience = weight * chromaSalienceFactor(hct)
            val salienceWeight = if (isPaleSkinTone(hct)) baseSalience * THEME_SKIN_POPULATION_WEIGHT else baseSalience
            val expressiveSalience = salienceWeight * expressiveHueWeight(hct.hue)
            totalSalienceWeight += salienceWeight
            totalExpressiveSalienceWeight += expressiveSalience
            huePopulation[hueBin] += salienceWeight
            expressiveHuePopulation[hueBin] += expressiveSalience
            rawHueWeight[hueBin] += weight
            if (hct.chroma >= THEME_NEON_INK_THRESHOLD_CHROMA) {
                neonHueWeight[hueBin] += weight
            }
            candidates.add(ScoredHctCluster(argb = argb, hct = hct, hueBin = hueBin, weight = weight))
        }
    }

    return CoverHueStats(
        darkClothHuePop = darkClothHuePop,
        darkClothCandidates = darkClothCandidates,
        darkClothWeight = darkClothWeight,
        huePopulation = huePopulation,
        expressiveHuePopulation = expressiveHuePopulation,
        rawHueWeight = rawHueWeight,
        neonHueWeight = neonHueWeight,
        candidates = candidates,
        chromaticWeight = chromaticWeight,
        vividFocalWeight = vividFocalWeight,
        totalSalienceWeight = totalSalienceWeight,
        totalExpressiveSalienceWeight = totalExpressiveSalienceWeight,
    )
}

private fun isVividFocalColor(hct: Hct): Boolean {
    val maxTone = if (isWarmYellowHue(hct.hue)) THEME_VIVID_FOCAL_YELLOW_MAX_TONE else THEME_VIVID_FOCAL_MAX_TONE
    return hct.chroma >= THEME_VIVID_FOCAL_MIN_CHROMA && hct.tone in THEME_VIVID_FOCAL_MIN_TONE..maxTone
}

private fun hasSufficientChromaticArt(
    stats: CoverHueStats,
    sampledCover: SampledCoverSummary,
    totalWeight: Double,
): Boolean {
    if (stats.candidates.isEmpty() || stats.totalSalienceWeight <= 0.0 || stats.totalExpressiveSalienceWeight <= 0.0) {
        return false
    }
    val chromaticCoverage = stats.chromaticWeight / totalWeight
    val vividFocalCoverage = stats.vividFocalWeight / totalWeight
    val passesWeightedGate = chromaticCoverage >= THEME_MIN_CHROMATIC_COVERAGE ||
        vividFocalCoverage >= THEME_VIVID_FOCAL_MIN_COVERAGE
    val passesFineLineChromatic = chromaticCoverage >= THEME_FINE_LINE_MIN_WEIGHTED_CHROMATIC &&
        sampledCover.rawChromaticCoverage >= THEME_MIN_CHROMATIC_COVERAGE
    val passesFineLineVivid = vividFocalCoverage >= THEME_FINE_LINE_MIN_WEIGHTED_VIVID &&
        sampledCover.rawVividCoverage >= THEME_VIVID_FOCAL_MIN_COVERAGE
    return passesWeightedGate || passesFineLineChromatic || passesFineLineVivid
}

private fun buildHueNeighborhoodStats(stats: CoverHueStats): HueNeighborhoodStats {
    val excited = DoubleArray(THEME_HUE_DEGREES)
    val expressiveExcited = DoubleArray(THEME_HUE_DEGREES)
    val neonShares = DoubleArray(THEME_HUE_DEGREES)
    val rawWeights = DoubleArray(THEME_HUE_DEGREES)

    for (hue in 0 until THEME_HUE_DEGREES) {
        val rawW = stats.rawHueWeight[hue]
        if (rawW <= 0.0) continue
        val proportion = stats.huePopulation[hue] / stats.totalSalienceWeight
        val expressiveProportion = stats.expressiveHuePopulation[hue] / stats.totalExpressiveSalienceWeight
        val neonW = stats.neonHueWeight[hue]
        for (offset in -THEME_HUE_NEIGHBORHOOD_RADIUS..THEME_HUE_NEIGHBORHOOD_RADIUS) {
            val neighbor = (hue + offset + THEME_HUE_DEGREES) % THEME_HUE_DEGREES
            excited[neighbor] += proportion
            expressiveExcited[neighbor] += expressiveProportion
            rawWeights[neighbor] += rawW
            neonShares[neighbor] += neonW
        }
    }
    for (hue in 0 until THEME_HUE_DEGREES) {
        val rawNb = rawWeights[hue]
        neonShares[hue] = if (rawNb > 0.0) neonShares[hue] / rawNb else 0.0
    }
    return HueNeighborhoodStats(
        excitedProportions = excited,
        expressiveExcitedProportions = expressiveExcited,
        neonShares = neonShares,
        rawWeights = rawWeights,
    )
}

/**
 * 将提取出的主色映射到与内置基准色齐平的 HCT 区间（`Chroma ≈ 30–46`）：
 * 融合绝对彩度与色域相对饱和度，避免青绿、蜜金、柔紫等窄色域被拉灰，再经 [DislikeAnalyzer] 兜底。
 */
internal fun normalizeBookThemeSeedColor(source: Hct): Color {
    val rawHue = ((source.hue % 360.0) + 360.0) % 360.0
    val refinedHue = refineYellowHue(rawHue)
    val maxChroma = maxChromaForSeedHue(refinedHue)
    val minChroma = min(THEME_SEED_MIN_CHROMA, maxChroma - 6.0)
    val relSat = gamutRelativeSaturation(source)
    val tAbs = ((source.chroma - THEME_SEED_INPUT_LOW_CHROMA) / (THEME_SEED_INPUT_HIGH_CHROMA - THEME_SEED_INPUT_LOW_CHROMA))
        .coerceIn(0.0, 1.0)
    val tRel = ((relSat - 0.32) / (0.88 - 0.32)).coerceIn(0.0, 1.0)
    val t = max(tAbs, tRel * 0.85)
    val eased = 1.0 - (1.0 - t) * (1.0 - t)
    val refinedChroma = (minChroma + (maxChroma - minChroma) * eased)
        .coerceIn(minChroma, maxChroma)
    val targetTone = when {
        refinedHue in THEME_SEED_GOLD_MIN_HUE..THEME_SEED_GOLD_MAX_HUE -> THEME_SEED_GOLD_TARGET_TONE
        refinedHue in THEME_SEED_APRICOT_MIN_HUE..<THEME_SEED_GOLD_MIN_HUE -> THEME_SEED_APRICOT_TARGET_TONE
        else -> THEME_SEED_TARGET_TONE
    }
    val normalized = DislikeAnalyzer.fixIfDisliked(Hct.from(refinedHue, refinedChroma, targetTone))
    return Color(normalized.toInt())
}

private fun resolveDarkClothFallback(
    darkClothCandidates: List<ScoredHctCluster>,
    darkClothHuePop: DoubleArray,
    darkClothWeight: Double,
    totalWeight: Double,
): BookThemeSeed {
    if (darkClothCandidates.isEmpty() || darkClothWeight / totalWeight < THEME_DARK_CLOTH_MIN_COVERAGE) {
        return BookThemeSeed.Achromatic
    }
    var bestHue = 0
    var bestPop = -1.0
    for (hue in 0 until THEME_HUE_DEGREES) {
        var pop = 0.0
        for (offset in -THEME_HUE_NEIGHBORHOOD_RADIUS..THEME_HUE_NEIGHBORHOOD_RADIUS) {
            pop += darkClothHuePop[(hue + offset + THEME_HUE_DEGREES) % THEME_HUE_DEGREES]
        }
        if (pop > bestPop) {
            bestPop = pop
            bestHue = hue
        }
    }
    val winner = darkClothCandidates
        .filter { circularHueDistance(it.hct.hue, bestHue.toDouble()) <= THEME_DARK_CLOTH_HUE_RADIUS }
        .maxByOrNull { it.weight * it.hct.chroma }
        ?: return BookThemeSeed.Achromatic
    return BookThemeSeed.Chromatic(primary = normalizeBookThemeSeedColor(winner.hct), tertiary = null)
}

private fun resolveDominantBackdrop(
    candidates: List<ScoredHctCluster>,
    hueExcitedProportions: DoubleArray,
    expressiveExcitedProportions: DoubleArray,
): DominantBackdrop {
    var dominantHue = 0
    var dominantExcited = -1.0
    for (hue in 0 until THEME_HUE_DEGREES) {
        if (hueExcitedProportions[hue] > dominantExcited) {
            dominantExcited = hueExcitedProportions[hue]
            dominantHue = hue
        }
    }
    var weightedChromaSum = 0.0
    var weightSum = 0.0
    var maxChroma = 0.0
    for (cluster in candidates) {
        if (circularHueDistance(cluster.hct.hue, dominantHue.toDouble()) <= THEME_FOCAL_DOMINANT_HUE_RADIUS) {
            weightedChromaSum += cluster.hct.chroma * cluster.weight
            weightSum += cluster.weight
            if (cluster.hct.chroma > maxChroma) {
                maxChroma = cluster.hct.chroma
            }
        }
    }
    val avgChroma = if (weightSum > 0.0) weightedChromaSum / weightSum else THEME_TARGET_CHROMA
    return DominantBackdrop(
        hue = dominantHue.toDouble(),
        excitedProportion = dominantExcited.coerceAtLeast(0.0),
        expressiveProportion = expressiveExcitedProportions[dominantHue].coerceAtLeast(0.0),
        avgChroma = avgChroma,
        maxChroma = if (maxChroma > 0.0) maxChroma else avgChroma,
    )
}

private fun scoreBookThemeCandidate(
    argb: Int,
    hct: Hct,
    excitedProportion: Double,
    expressiveExcited: Double,
    neonShare: Double,
    localShare: Double,
    smoothRatios: DoubleArray,
    backdrop: DominantBackdrop,
): Double {
    val proportionScore = expressiveExcited * 100.0 * THEME_WEIGHT_PROPORTION
    val chroma = hct.chroma
    val relSat = gamutRelativeSaturation(hct)
    val relSatScore = (relSat - THEME_TARGET_REL_SAT) * THEME_WEIGHT_REL_SAT
    val chromaScore = if (chroma <= THEME_CHROMA_TAPER_START) {
        relSatScore
    } else {
        relSatScore - (chroma - THEME_CHROMA_TAPER_START) * THEME_WEIGHT_CHROMA_NEON_TAPER
    }

    val localSupport = 0.85 + 0.15 * (localShare / 0.08).coerceIn(0.0, 1.0)
    val aestheticMultiplier = aestheticPenaltyMultiplier(hct) *
        titleOverlayMultiplier(argb, excitedProportion, neonShare, smoothRatios) *
        localSupport
    val baseScore = (proportionScore + chromaScore).coerceAtLeast(0.01) * aestheticMultiplier

    val hueContrast = circularHueDistance(hct.hue, backdrop.hue)
    val focalBonus = if (isComplementaryFocalCandidate(chroma, excitedProportion, neonShare, hueContrast, backdrop)) {
        val dominantExpressiveScore = backdrop.expressiveProportion * 100.0 * THEME_WEIGHT_PROPORTION
        val chromaGain = ((chroma - backdrop.avgChroma) / THEME_FOCAL_CHROMA_GAIN_DIVISOR).coerceAtMost(1.25)
        val contrastGain = ((hueContrast - 60.0) / 80.0).coerceIn(0.0, 1.0)
        val areaSupport = (excitedProportion / 0.055).coerceIn(0.0, 1.0)
        dominantExpressiveScore * THEME_FOCAL_BONUS_SCALE * chromaGain * contrastGain * areaSupport * aestheticMultiplier
    } else {
        0.0
    }
    return baseScore + focalBonus
}

private fun isComplementaryFocalCandidate(
    chroma: Double,
    excitedProportion: Double,
    neonShare: Double,
    hueContrast: Double,
    backdrop: DominantBackdrop,
): Boolean {
    if (backdrop.excitedProportion < THEME_FOCAL_DOMINANT_MIN_EXCITED || hueContrast < THEME_FOCAL_MIN_HUE_CONTRAST) {
        return false
    }
    if (excitedProportion !in THEME_FOCAL_MIN_EXCITED..THEME_FOCAL_MAX_EXCITED || neonShare >= THEME_FOCAL_MAX_NEON_SHARE) {
        return false
    }
    if (chroma !in THEME_FOCAL_MIN_CHROMA..THEME_FOCAL_MAX_CHROMA) {
        return false
    }
    val exceedsBackdropAvg = chroma >= backdrop.avgChroma + THEME_FOCAL_MIN_CHROMA_OVER_BACKDROP_AVG
    val matchesBackdropPeak = chroma >= backdrop.maxChroma - THEME_FOCAL_MAX_CHROMA_BELOW_BACKDROP_MAX
    return exceedsBackdropAvg && matchesBackdropPeak
}

private fun titleOverlayMultiplier(
    argb: Int,
    excitedProportion: Double,
    neonShare: Double,
    smoothRatios: DoubleArray,
): Double {
    if (excitedProportion >= THEME_TITLE_OVERLAY_MAX_EXCITED || neonShare < THEME_TITLE_OVERLAY_MIN_NEON_SHARE) {
        return 1.0
    }
    val hueBin = fastRgbHueBin(argb)
    val smoothRatio = if (hueBin >= 0) smoothRatios[hueBin] else 1.0
    if (smoothRatio < THEME_TITLE_OVERLAY_SMOOTH_THRESHOLD) {
        val neonStrength = ((neonShare - 0.04) / 0.14).coerceIn(0.0, 1.0)
        val jaggedness = ((0.75 - smoothRatio) / 0.40).coerceIn(0.0, 1.0)
        val reduction = 0.76 * (0.45 * neonStrength + 0.55 * neonStrength * jaggedness)
        return (1.0 - reduction).coerceAtLeast(THEME_TITLE_OVERLAY_MIN_MULTIPLIER)
    }
    return if (neonShare >= THEME_TITLE_OVERLAY_HIGH_NEON_SHARE) THEME_TITLE_OVERLAY_HIGH_NEON_SMOOTH_MULT else 1.0
}

private fun gamutRelativeSaturation(hct: Hct): Double {
    val hueBucket = (((hct.hue / THEME_GAMUT_HUE_STEP).roundToInt() % THEME_GAMUT_HUE_BUCKETS) + THEME_GAMUT_HUE_BUCKETS) %
        THEME_GAMUT_HUE_BUCKETS
    val toneBucket = ((hct.tone / THEME_GAMUT_TONE_STEP).roundToInt() - 1).coerceIn(0, THEME_GAMUT_TONE_BUCKETS - 1)
    val maxGamut = GAMUT_MAX_CHROMA_TABLE[hueBucket * THEME_GAMUT_TONE_BUCKETS + toneBucket]
    return (hct.chroma / maxGamut).coerceIn(0.0, 1.0)
}

private fun expressiveHueWeight(hue: Double): Double {
    val h = ((hue % 360.0) + 360.0) % 360.0
    return when {
        h >= 344.0 || h <= 24.0 -> 0.48
        h < 38.0 -> 0.48 + 0.77 * (h - 24.0) / 14.0
        h <= 102.0 -> 1.25
        h <= 212.0 -> 1.28
        h < 238.0 -> 1.28 - 0.80 * (h - 212.0) / 26.0
        h <= 274.0 -> 0.48
        h < 286.0 -> 0.48 + 0.74 * (h - 274.0) / 12.0
        h <= 332.0 -> 1.22
        else -> 1.22 - 0.74 * (h - 332.0) / 12.0
    }
}

private fun maxChromaForSeedHue(hue: Double): Double {
    for (i in 0 until PERCEPTUAL_MAX_CHROMA_ANCHORS.lastIndex) {
        val (h0, c0) = PERCEPTUAL_MAX_CHROMA_ANCHORS[i]
        val (h1, c1) = PERCEPTUAL_MAX_CHROMA_ANCHORS[i + 1]
        if (hue in h0..h1) {
            val ratio = if (h1 > h0) (hue - h0) / (h1 - h0) else 0.0
            return c0 + (c1 - c0) * ratio
        }
    }
    return THEME_TARGET_CHROMA
}

private fun refineYellowHue(hue: Double): Double = when {
    hue in THEME_SEED_GOLD_REFINE_MIN_HUE..THEME_SEED_GOLD_REFINE_SPLIT_HUE ->
        THEME_SEED_GOLD_REFINE_TARGET_BASE + (hue - THEME_SEED_GOLD_REFINE_MIN_HUE) * THEME_SEED_GOLD_REFINE_SLOPE
    hue > THEME_SEED_GOLD_REFINE_SPLIT_HUE && hue <= THEME_SEED_YELLOW_GREEN_MAX_HUE ->
        hue + (THEME_SEED_YELLOW_GREEN_TARGET_HUE - hue) * 0.45
    else -> hue
}

private fun isWarmYellowHue(hue: Double): Boolean = hue in THEME_WARM_YELLOW_MIN_HUE..THEME_WARM_YELLOW_MAX_HUE

private fun isPaleSkinTone(hct: Hct): Boolean =
    hct.hue in THEME_SKIN_MIN_HUE..THEME_SKIN_MAX_HUE &&
        hct.chroma in THEME_SKIN_MIN_CHROMA..THEME_SKIN_MAX_CHROMA &&
        hct.tone in THEME_SKIN_MIN_TONE..THEME_SKIN_MAX_TONE

private fun isTintedDarkCloth(hct: Hct): Boolean =
    hct.tone in THEME_DARK_CLOTH_MIN_TONE..THEME_DARK_CLOTH_MAX_TONE &&
        hct.chroma >= THEME_DARK_CLOTH_MIN_CHROMA &&
        (hct.chroma / max(hct.tone, 12.0)) >= THEME_DARK_CLOTH_MIN_CHROMA_TONE_RATIO

private fun isEligibleBookThemeColor(hct: Hct): Boolean {
    if (hct.chroma < THEME_EXPRESSIVE_MIN_CHROMA) return false
    val relSat = gamutRelativeSaturation(hct)
    if (hct.chroma < THEME_MIN_CANDIDATE_CHROMA &&
        (relSat < THEME_EXPRESSIVE_MIN_REL_SAT || expressiveHueWeight(hct.hue) < 1.0)
    ) {
        return false
    }
    if (hct.tone >= THEME_BRIGHT_PAPER_MIN_TONE &&
        hct.chroma < THEME_BRIGHT_PAPER_MAX_CHROMA &&
        relSat < THEME_BRIGHT_PAPER_MAX_REL_SAT
    ) {
        return false
    }
    val isPaleNonYellow = !isWarmYellowHue(hct.hue) && hct.tone >= THEME_PAPER_WHITE_MIN_TONE
    if (isPaleNonYellow &&
        hct.chroma < THEME_PAPER_WHITE_MAX_CHROMA &&
        relSat < THEME_PAPER_WHITE_MAX_REL_SAT
    ) {
        return false
    }
    if (hct.tone <= THEME_INK_BLACK_MAX_TONE &&
        hct.chroma < THEME_INK_BLACK_MAX_CHROMA &&
        relSat < THEME_INK_BLACK_MAX_REL_SAT
    ) {
        return false
    }
    return true
}

private fun chromaSalienceFactor(hct: Hct): Double {
    val chroma = hct.chroma
    val absSalience = when {
        chroma <= THEME_SALIENCE_CAP_CHROMA -> {
            val t = ((chroma - 14.0) / (THEME_SALIENCE_CAP_CHROMA - 14.0)).coerceIn(0.0, 1.0)
            THEME_SALIENCE_MIN_WEIGHT + (1.0 - THEME_SALIENCE_MIN_WEIGHT) * t
        }
        chroma <= THEME_SALIENCE_NEON_START_CHROMA -> 1.0
        else -> {
            val over = ((chroma - THEME_SALIENCE_NEON_START_CHROMA) / THEME_SALIENCE_NEON_SPAN).coerceIn(0.0, 1.0)
            1.0 - THEME_SALIENCE_NEON_MAX_DAMP * over
        }
    }
    if (chroma > THEME_SALIENCE_NEON_START_CHROMA) return absSalience
    val relSat = gamutRelativeSaturation(hct)
    val relSalience = 0.35 + 0.65 * ((relSat - 0.30) / 0.55).coerceIn(0.0, 1.0)
    return max(absSalience, relSalience * 0.95)
}

private fun aestheticPenaltyMultiplier(hct: Hct): Double {
    var factor = 1.0
    if (isPaleSkinTone(hct)) {
        factor *= THEME_SKIN_TONE_PENALTY
    } else if (hct.hue in 88.0..115.0 && hct.chroma < 24.0 && hct.tone < 50.0) {
        factor *= THEME_MUDDY_YELLOW_PENALTY
    }
    if (hct.tone < 17.0 || (hct.tone > 88.0 && !isWarmYellowHue(hct.hue))) {
        factor *= THEME_EXTREME_TONE_PENALTY
    }
    if (hct.chroma > THEME_NEON_PENALTY_START_CHROMA) {
        val over = ((hct.chroma - THEME_NEON_PENALTY_START_CHROMA) / THEME_NEON_PENALTY_SPAN).coerceIn(0.0, 1.0)
        factor *= 1.0 - THEME_NEON_PENALTY_MAX_DAMP * over
    }
    return factor
}

private fun spatialSampleRepeats(fx: Double, fy: Double): Int {
    val isCorner = (fx < THEME_CORNER_X_FRACTION || fx > 1.0 - THEME_CORNER_X_FRACTION) &&
        (fy < THEME_CORNER_TOP_FRACTION || fy > THEME_CORNER_BOTTOM_FRACTION)
    return when {
        fy >= THEME_BOTTOM_OBI_START_FRACTION || isCorner -> THEME_WEIGHT_LOW_PRIORITY
        fy in THEME_HERO_MIN_Y..THEME_HERO_MAX_Y && fx in THEME_HERO_MIN_X..THEME_HERO_MAX_X -> THEME_WEIGHT_HERO
        else -> THEME_WEIGHT_NORMAL
    }
}

private fun rgbManhattanDiff(a: Int, b: Int): Int {
    val dr = abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF))
    val dg = abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF))
    val db = abs((a and 0xFF) - (b and 0xFF))
    return dr + dg + db
}

private fun fastRgbHueBin(argb: Int): Int {
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val d = mx - mn
    if (d < THEME_RGB_HUE_MIN_SPREAD) return -1
    val sector = when (mx) {
        r -> ((g - b).toDouble() / d + 6.0) % 6.0
        g -> ((b - r).toDouble() / d) + 2.0
        else -> ((r - g).toDouble() / d) + 4.0
    }
    return ((sector * 6.0).toInt() % THEME_COHERENCE_HUE_BINS + THEME_COHERENCE_HUE_BINS) % THEME_COHERENCE_HUE_BINS
}

private fun computeSpatiallyWeightedCoverColors(
    pixels: IntArray,
    width: Int,
    height: Int,
): SampledCoverSummary {
    val startX = (width * THEME_CROP_MARGIN_FRACTION).toInt().coerceIn(0, max(0, width - 1))
    val endX = (width * (1f - THEME_CROP_MARGIN_FRACTION)).toInt().coerceIn(startX + 1, width)
    val startY = (height * THEME_CROP_MARGIN_FRACTION).toInt().coerceIn(0, max(0, height - 1))
    val endY = (height * (1f - THEME_CROP_MARGIN_FRACTION)).toInt().coerceIn(startY + 1, height)

    val binTotal = DoubleArray(THEME_COHERENCE_HUE_BINS)
    val binSmooth = DoubleArray(THEME_COHERENCE_HUE_BINS)
    var rawTotalSpatial = 0.0
    var rawChromaticSpatial = 0.0
    var rawVividSpatial = 0.0

    val exactWeights = HashMap<Int, Double>(THEME_QUANTIZE_MAX_COLORS + 1)
    var exceededExactLimit = false
    val cellCount = (endX - startX) * (endY - startY)
    val repeatGrid = IntArray(cellCount)
    val argbGrid = IntArray(cellCount)
    var cursor = 0

    for (y in startY until endY) {
        val fy = y.toDouble() / height.toDouble()
        val rowOffset = y * width
        val upOffset = max(0, y - 1) * width
        val downOffset = min(height - 1, y + 1) * width
        for (x in startX until endX) {
            val fx = x.toDouble() / width.toDouble()
            val spatial = spatialSampleRepeats(fx, fy)
            val argb = pixels[rowOffset + x] or 0xFF000000.toInt()
            val meanDiff = (
                rgbManhattanDiff(argb, pixels[upOffset + x]) +
                    rgbManhattanDiff(argb, pixels[downOffset + x]) +
                    rgbManhattanDiff(argb, pixels[rowOffset + max(0, x - 1)]) +
                    rgbManhattanDiff(argb, pixels[rowOffset + min(width - 1, x + 1)])
                ) * 0.25
            val coherence = when {
                meanDiff <= THEME_COHERENCE_SMOOTH_MAX_DIFF -> THEME_COHERENCE_WEIGHT_SMOOTH
                meanDiff <= THEME_COHERENCE_SHADED_MAX_DIFF -> THEME_COHERENCE_WEIGHT_SHADED
                else -> THEME_COHERENCE_WEIGHT_STROKE
            }

            rawTotalSpatial += spatial
            val hueBin = fastRgbHueBin(argb)
            if (hueBin >= 0) {
                binTotal[hueBin] += spatial
                if (meanDiff <= THEME_COHERENCE_BUCKET_SMOOTH_DIFF) {
                    binSmooth[hueBin] += spatial
                }
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val spread = max(r, max(g, b)) - min(r, min(g, b))
                if (spread >= THEME_RAW_CHROMATIC_MIN_RGB_SPREAD) {
                    rawChromaticSpatial += spatial
                }
                if (spread >= THEME_RAW_VIVID_MIN_RGB_SPREAD) {
                    rawVividSpatial += spatial
                }
            }

            val repeats = spatial * coherence
            argbGrid[cursor] = argb
            repeatGrid[cursor] = repeats
            cursor++

            if (!exceededExactLimit) {
                val prev = exactWeights[argb]
                if (prev != null) {
                    exactWeights[argb] = prev + repeats
                } else if (exactWeights.size < THEME_QUANTIZE_MAX_COLORS) {
                    exactWeights[argb] = repeats.toDouble()
                } else {
                    exceededExactLimit = true
                }
            }
        }
    }

    val smoothRatios = DoubleArray(THEME_COHERENCE_HUE_BINS) { idx ->
        val prev = (idx + THEME_COHERENCE_HUE_BINS - 1) % THEME_COHERENCE_HUE_BINS
        val next = (idx + 1) % THEME_COHERENCE_HUE_BINS
        val tot = binTotal[prev] + binTotal[idx] + binTotal[next]
        if (tot > 0.0) (binSmooth[prev] + binSmooth[idx] + binSmooth[next]) / tot else 1.0
    }
    val rawChromaticCoverage = if (rawTotalSpatial > 0.0) rawChromaticSpatial / rawTotalSpatial else 0.0
    val rawVividCoverage = if (rawTotalSpatial > 0.0) rawVividSpatial / rawTotalSpatial else 0.0

    val weightedColors = if (!exceededExactLimit) {
        exactWeights
    } else {
        var totalSamples = 0
        for (i in 0 until cursor) totalSamples += repeatGrid[i]
        val weightedSamples = IntArray(totalSamples)
        var outIdx = 0
        for (i in 0 until cursor) {
            val argb = argbGrid[i]
            val reps = repeatGrid[i]
            for (r in 0 until reps) {
                weightedSamples[outIdx++] = argb
            }
        }
        QuantizerCelebi.quantize(weightedSamples, THEME_QUANTIZE_MAX_COLORS)
            .mapValues { it.value.toDouble() }
    }

    return SampledCoverSummary(
        weightedColors = weightedColors,
        hueSmoothRatios = smoothRatios,
        rawChromaticCoverage = rawChromaticCoverage,
        rawVividCoverage = rawVividCoverage,
    )
}

private class CoverHueStats(
    val darkClothHuePop: DoubleArray,
    val darkClothCandidates: List<ScoredHctCluster>,
    val darkClothWeight: Double,
    val huePopulation: DoubleArray,
    val expressiveHuePopulation: DoubleArray,
    val rawHueWeight: DoubleArray,
    val neonHueWeight: DoubleArray,
    val candidates: List<ScoredHctCluster>,
    val chromaticWeight: Double,
    val vividFocalWeight: Double,
    val totalSalienceWeight: Double,
    val totalExpressiveSalienceWeight: Double,
)

private class HueNeighborhoodStats(
    val excitedProportions: DoubleArray,
    val expressiveExcitedProportions: DoubleArray,
    val neonShares: DoubleArray,
    val rawWeights: DoubleArray,
)

private class SampledCoverSummary(
    val weightedColors: Map<Int, Double>,
    val hueSmoothRatios: DoubleArray,
    val rawChromaticCoverage: Double,
    val rawVividCoverage: Double,
)

private data class DominantBackdrop(
    val hue: Double,
    val excitedProportion: Double,
    val expressiveProportion: Double,
    val avgChroma: Double,
    val maxChroma: Double,
)

private data class ScoredHctCluster(
    val argb: Int,
    val hct: Hct,
    val hueBin: Int,
    val weight: Double,
)

private data class ScoredCandidate(
    val hct: Hct,
    val score: Double,
)

private fun circularHueDistance(hueA: Double, hueB: Double): Double {
    val diff = abs(hueA - hueB) % 360.0
    return min(diff, 360.0 - diff)
}

fun composeColorToRoamCoverColor(color: Color): RoamCoverColor {
    val hsl = rgbToHsl(color.red, color.green, color.blue)
    return RoamCoverColor(
        hueDegrees = hsl.hueDegrees,
        saturation = hsl.saturation,
        lightness = hsl.lightness,
    )
}

/**
 * 从采样像素矩阵提取漫游色相书墙所需的封面主导 HSL：
 * 忽略四周裁切边缘噪点，以饱和度加权的 36 桶色相直方图（±1 邻桶圆周平滑）锁定主色域；
 * 有彩色像素占比过低时归为无彩色并保留真实平均明度。
 */
fun extractDominantCoverColor(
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

    val binWeight = FloatArray(ROAM_HUE_BIN_COUNT)
    val binSin = FloatArray(ROAM_HUE_BIN_COUNT)
    val binCos = FloatArray(ROAM_HUE_BIN_COUNT)
    val binSat = FloatArray(ROAM_HUE_BIN_COUNT)
    val binLight = FloatArray(ROAM_HUE_BIN_COUNT)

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

            if (hsl.saturation >= ROAM_PIXEL_CHROMA_MIN_SAT &&
                hsl.lightness in ROAM_PIXEL_CHROMA_MIN_LIGHT..ROAM_PIXEL_CHROMA_MAX_LIGHT
            ) {
                chromaticCount++
                val bin = ((hsl.hueDegrees / ROAM_HUE_BIN_DEGREES).toInt()).coerceIn(0, ROAM_HUE_BIN_COUNT - 1)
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
    if (chromaticRatio < ROAM_MIN_CHROMATIC_PIXEL_RATIO) {
        return RoamCoverColor(
            hueDegrees = 0f,
            saturation = avgSat.coerceAtMost(RoamCoverColor.CHROMATIC_SATURATION_THRESHOLD * 0.65f),
            lightness = avgLight,
        )
    }

    var bestBin = 0
    var bestWindowWeight = -1f
    for (bin in 0 until ROAM_HUE_BIN_COUNT) {
        val prev = (bin + ROAM_HUE_BIN_COUNT - 1) % ROAM_HUE_BIN_COUNT
        val next = (bin + 1) % ROAM_HUE_BIN_COUNT
        val windowWeight = binWeight[prev] * 0.5f + binWeight[bin] + binWeight[next] * 0.5f
        if (windowWeight > bestWindowWeight) {
            bestWindowWeight = windowWeight
            bestBin = bin
        }
    }

    val prev = (bestBin + ROAM_HUE_BIN_COUNT - 1) % ROAM_HUE_BIN_COUNT
    val next = (bestBin + 1) % ROAM_HUE_BIN_COUNT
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
