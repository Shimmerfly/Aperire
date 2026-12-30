package com.dollchestra.aperire.ui.designsystem.theme

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.ContrastLevelPreference
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.dollchestra.aperire.domain.system.SYSTEM_DYNAMIC_COLOR_HEX
import com.dollchestra.aperire.domain.system.resolveSpecVersion
import com.materialkolor.Contrast
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.ktx.harmonize
import com.materialkolor.ktx.toDynamicScheme
import com.materialkolor.material3.dynamicColorScheme
import com.materialkolor.palettes.TonalPalette
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class SeedColorPreset(
    @get:StringRes val nameRes: Int,
    val color: Color,
    val hex: String
)

val DefaultSeedColorPresets = listOf(
    SeedColorPreset(R.string.color_preset_green, Color(0xFF2E6B47), "#2E6B47"),
    SeedColorPreset(R.string.color_preset_coral, Color(0xFF9C4146), "#9C4146"),
    SeedColorPreset(R.string.color_preset_pink, Color(0xFF8C4A60), "#8C4A60"),
    SeedColorPreset(R.string.color_preset_purple, Color(0xFF6750A4), "#6750A4"),
    SeedColorPreset(R.string.color_preset_cyan, Color(0xFF00677F), "#00677F"),
    SeedColorPreset(R.string.color_preset_amber, Color(0xFF8A5100), "#8A5100"),
    SeedColorPreset(R.string.color_preset_blue, Color(0xFF2B5B9E), "#2B5B9E"),
    SeedColorPreset(R.string.color_preset_teal, Color(0xFF006A60), "#006A60")
)

/**
 * Material 3 Expressive 图标底座容器与前景符号对比度双色对。
 * 浅色模式锚定 Tone 90 (容器) 与 Tone 20~30 (前景)，深色模式锚定 Tone 30 (容器) 与 Tone 90 (前景)。
 */
data class ExpressiveAccentPair(
    val container: Color,
    val onContainer: Color
)

/**
 * 跨色相环均匀分布的多彩强调角色定义。
 * 支持开箱即用的标准 M3 Tonal 配对，亦支持依托 [Color.harmonize] 与种子色发生动态微调。
 */
enum class ExpressiveAccent(
    val baseColor: Color,
    val lightPair: ExpressiveAccentPair,
    val darkPair: ExpressiveAccentPair
) {
    Blue(
        baseColor = Color(0xFF005AC1),
        lightPair = ExpressiveAccentPair(container = Color(0xFFD7E3FF), onContainer = Color(0xFF005AC1)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF004A77), onContainer = Color(0xFFC2E7FF))
    ),
    Green(
        baseColor = Color(0xFF2E6B47),
        lightPair = ExpressiveAccentPair(container = Color(0xFFCBEFD0), onContainer = Color(0xFF042106)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF324F34), onContainer = Color(0xFFCBEFD0))
    ),
    Amber(
        baseColor = Color(0xFF8A5100),
        lightPair = ExpressiveAccentPair(container = Color(0xFFFFDEAC), onContainer = Color(0xFF281900)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF6E4E13), onContainer = Color(0xFFFFDEAC))
    ),
    Coral(
        baseColor = Color(0xFF9C4146),
        lightPair = ExpressiveAccentPair(container = Color(0xFFFFD8E4), onContainer = Color(0xFF631835)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF7D5260), onContainer = Color(0xFFFFD8E4))
    ),
    Purple(
        baseColor = Color(0xFF6750A4),
        lightPair = ExpressiveAccentPair(container = Color(0xFFFFD8EC), onContainer = Color(0xFF631B4B)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF633B48), onContainer = Color(0xFFFFD8EC))
    ),
    Teal(
        baseColor = Color(0xFF006A60),
        lightPair = ExpressiveAccentPair(container = Color(0xFFCCE8EA), onContainer = Color(0xFF004F58)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF004F58), onContainer = Color(0xFF88FAFF))
    ),
    Cyan(
        baseColor = Color(0xFF00677F),
        lightPair = ExpressiveAccentPair(container = Color(0xFFACEFEE), onContainer = Color(0xFF002022)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF004D61), onContainer = Color(0xFFACEFEE))
    ),
    Slate(
        baseColor = Color(0xFF3E4C63),
        lightPair = ExpressiveAccentPair(container = Color(0xFFD7E3FF), onContainer = Color(0xFF253347)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF3E4C63), onContainer = Color(0xFFD7E3FF))
    ),
    Neutral(
        baseColor = Color(0xFF44474F),
        lightPair = ExpressiveAccentPair(container = Color(0xFFEFF1F7), onContainer = Color(0xFF44474F)),
        darkPair = ExpressiveAccentPair(container = Color(0xFF3F474D), onContainer = Color(0xFFDEE3EB))
    );

    fun resolve(isDark: Boolean, seedColor: Color? = null): ExpressiveAccentPair {
        if (seedColor == null) {
            return if (isDark) darkPair else lightPair
        }
        val harmonized = baseColor.harmonize(seedColor)
        val palette = TonalPalette.fromInt(harmonized.toArgb())
        return if (isDark) {
            ExpressiveAccentPair(
                container = Color(palette.tone(30)),
                onContainer = Color(palette.tone(90))
            )
        } else {
            ExpressiveAccentPair(
                container = Color(palette.tone(90)),
                onContainer = Color(palette.tone(20))
            )
        }
    }
}

@Immutable
data class ExpressiveAccentColors(
    val blue: ExpressiveAccentPair,
    val green: ExpressiveAccentPair,
    val amber: ExpressiveAccentPair,
    val coral: ExpressiveAccentPair,
    val purple: ExpressiveAccentPair,
    val teal: ExpressiveAccentPair,
    val cyan: ExpressiveAccentPair,
    val slate: ExpressiveAccentPair,
    val neutral: ExpressiveAccentPair
) {
    operator fun get(accent: ExpressiveAccent): ExpressiveAccentPair = when (accent) {
        ExpressiveAccent.Blue -> blue
        ExpressiveAccent.Green -> green
        ExpressiveAccent.Amber -> amber
        ExpressiveAccent.Coral -> coral
        ExpressiveAccent.Purple -> purple
        ExpressiveAccent.Teal -> teal
        ExpressiveAccent.Cyan -> cyan
        ExpressiveAccent.Slate -> slate
        ExpressiveAccent.Neutral -> neutral
    }

    companion object {
        private data class AccentCacheKey(
            val isDark: Boolean,
            val seedArgb: Int?,
        )

        private const val MAX_ACCENT_CACHE_SIZE = 32
        private val accentCache = ConcurrentHashMap<AccentCacheKey, ExpressiveAccentColors>()

        fun from(isDark: Boolean, seedColor: Color? = null): ExpressiveAccentColors {
            val cacheKey = AccentCacheKey(isDark = isDark, seedArgb = seedColor?.toArgb())
            accentCache[cacheKey]?.let { return it }
            val resolved = ExpressiveAccentColors(
                blue = ExpressiveAccent.Blue.resolve(isDark, seedColor),
                green = ExpressiveAccent.Green.resolve(isDark, seedColor),
                amber = ExpressiveAccent.Amber.resolve(isDark, seedColor),
                coral = ExpressiveAccent.Coral.resolve(isDark, seedColor),
                purple = ExpressiveAccent.Purple.resolve(isDark, seedColor),
                teal = ExpressiveAccent.Teal.resolve(isDark, seedColor),
                cyan = ExpressiveAccent.Cyan.resolve(isDark, seedColor),
                slate = ExpressiveAccent.Slate.resolve(isDark, seedColor),
                neutral = ExpressiveAccent.Neutral.resolve(isDark, seedColor),
            )
            if (accentCache.size >= MAX_ACCENT_CACHE_SIZE) {
                accentCache.clear()
            }
            accentCache.putIfAbsent(cacheKey, resolved)
            return resolved
        }
    }
}

val LocalExpressiveAccentColors = staticCompositionLocalOf {
    ExpressiveAccentColors.from(isDark = false)
}

val MaterialTheme.accentColors: ExpressiveAccentColors
    @Composable
    @ReadOnlyComposable
    get() = LocalExpressiveAccentColors.current

fun Int.toRgbHex(): String = String.format(Locale.US, "#%06X", 0xFFFFFF and this)

fun Color.toHex(): String = toArgb().toRgbHex()

/**
 * 解析 6 位（#RRGGBB）或 8 位（#AARRGGBB）十六进制颜色字符串，失败时返回 fallback。
 */
fun parseHexColor(hex: String, fallback: Color = Color(0xFF2E6B47)): Color =
    parseOptionalHexColor(hex) ?: fallback

fun parseOptionalHexColor(hex: String?): Color? {
    val cleanHex = hex?.trim()?.removePrefix("#").orEmpty()
    if (cleanHex.length != 6 && cleanHex.length != 8) return null
    val colorLong = cleanHex.toLongOrNull(16) ?: return null
    return if (cleanHex.length == 6) {
        Color(colorLong or 0xFF000000L)
    } else {
        Color(colorLong)
    }
}

fun resolveSeedColor(context: Context, seedColorHex: String): Color =
    if (seedColorHex == SYSTEM_DYNAMIC_COLOR_HEX) {
        getSystemDynamicSwatch(context).primary
    } else {
        parseHexColor(seedColorHex)
    }

/**
 * 色盘 Swatch 预览模型：上半 180° 为 Primary，左下 90° 为 Secondary，右下 90° 为 Tertiary，外层容器为 Container。
 */
data class FourZoneColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val container: Color
)

fun PaletteStylePreference.toMaterialKolorStyle(tertiarySeedColor: Color? = null): PaletteStyle = when (this) {
    PaletteStylePreference.TonalSpot -> PaletteStyle.TonalSpot
    PaletteStylePreference.Neutral -> PaletteStyle.Neutral
    PaletteStylePreference.Vibrant -> PaletteStyle.Vibrant
    PaletteStylePreference.Expressive -> PaletteStyle.Expressive
    PaletteStylePreference.Rainbow -> PaletteStyle.Rainbow
    PaletteStylePreference.FruitSalad -> PaletteStyle.FruitSalad
    PaletteStylePreference.Monochrome -> PaletteStyle.Monochrome
    PaletteStylePreference.Fidelity -> PaletteStyle.Fidelity
    PaletteStylePreference.Content -> PaletteStyle.Content
    PaletteStylePreference.Cmf -> PaletteStyle.Cmf(tertiarySeedColor = tertiarySeedColor)
}

fun ColorSpecVersion.toMaterialKolorSpecVersion(): ColorSpec.SpecVersion = when (this) {
    ColorSpecVersion.Spec2021 -> ColorSpec.SpecVersion.SPEC_2021
    ColorSpecVersion.Spec2025 -> ColorSpec.SpecVersion.SPEC_2025
    ColorSpecVersion.Spec2026 -> ColorSpec.SpecVersion.SPEC_2026
}

fun ContrastLevelPreference.toMaterialKolorContrast(): Contrast = when (this) {
    ContrastLevelPreference.Default -> Contrast.Default
    ContrastLevelPreference.Medium -> Contrast.Medium
    ContrastLevelPreference.High -> Contrast.High
}

val isSystemDynamicColorSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

fun getSystemDynamicSwatch(context: Context): FourZoneColors {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val scheme = dynamicLightColorScheme(context)
        return FourZoneColors(
            primary = scheme.primary,
            secondary = scheme.secondary,
            tertiary = scheme.tertiary,
            container = scheme.surfaceContainer
        )
    }
    return previewColorsForStyle(
        seed = DefaultSeedColorPresets.first().color,
        style = PaletteStylePreference.TonalSpot,
    )
}

private data class SwatchPreviewCacheKey(
    val seedArgb: Int,
    val style: PaletteStylePreference,
    val specVersion: ColorSpecVersion,
    val contrastLevel: ContrastLevelPreference,
    val tertiarySeedArgb: Int?,
)

private const val MAX_SWATCH_PREVIEW_CACHE_SIZE = 256
private val swatchPreviewCache = ConcurrentHashMap<SwatchPreviewCacheKey, FourZoneColors>()

fun previewColorsForStyle(
    seed: Color,
    style: PaletteStylePreference,
    specVersion: ColorSpecVersion = ColorSpecVersion.Spec2025,
    contrastLevel: ContrastLevelPreference = ContrastLevelPreference.Default,
    tertiarySeedColor: Color? = null,
): FourZoneColors {
    val effectiveSpec = style.resolveSpecVersion(specVersion)
    val effectiveTertiarySeed = if (style == PaletteStylePreference.Cmf) tertiarySeedColor else null
    val cacheKey = SwatchPreviewCacheKey(
        seedArgb = seed.toArgb(),
        style = style,
        specVersion = effectiveSpec,
        contrastLevel = contrastLevel,
        tertiarySeedArgb = effectiveTertiarySeed?.toArgb(),
    )
    swatchPreviewCache[cacheKey]?.let { return it }

    val scheme = resolveDynamicScheme(
        seedColor = seed,
        isDark = false,
        style = style,
        specVersion = effectiveSpec,
        contrastLevel = contrastLevel,
        tertiarySeedColor = effectiveTertiarySeed,
    )
    val swatch = FourZoneColors(
        primary = Color(scheme.primary),
        secondary = Color(scheme.secondary),
        tertiary = Color(scheme.tertiary),
        container = Color(scheme.surfaceContainer),
    )
    if (swatchPreviewCache.size >= MAX_SWATCH_PREVIEW_CACHE_SIZE) {
        swatchPreviewCache.clear()
    }
    swatchPreviewCache.putIfAbsent(cacheKey, swatch)
    return swatch
}

fun warmupSeedPresetSwatches(
    style: PaletteStylePreference,
    specVersion: ColorSpecVersion = ColorSpecVersion.Spec2025,
    contrastLevel: ContrastLevelPreference = ContrastLevelPreference.Default,
    tertiarySeedColor: Color? = null,
) {
    DefaultSeedColorPresets.forEach { preset ->
        previewColorsForStyle(
            seed = preset.color,
            style = style,
            specVersion = specVersion,
            contrastLevel = contrastLevel,
            tertiarySeedColor = tertiarySeedColor,
        )
    }
}

private const val PURE_DARK_CONTAINER_LOW_TONE = 4
private const val PURE_DARK_CONTAINER_TONE = 7
private const val PURE_DARK_CONTAINER_HIGH_TONE = 10
private const val PURE_DARK_SURFACE_BRIGHT_TONE = 12
private const val PURE_DARK_CONTAINER_HIGHEST_TONE = 14

val ColorScheme.isDark: Boolean
    get() = surface.luminance() < 0.5f

val ColorScheme.isPureDark: Boolean
    get() = isDark && surface == Color.Black

/**
 * 页面主画布底色：浅色沿用 `surfaceContainer` 衬托亮白分组卡片，深色与纯黑模式回归 `surface`。
 */
val ColorScheme.canvasContainer: Color
    get() = if (isDark) surface else surfaceContainer

fun resolveDynamicScheme(
    seedColor: Color,
    isDark: Boolean,
    style: PaletteStylePreference,
    specVersion: ColorSpecVersion = ColorSpecVersion.Spec2025,
    contrastLevel: ContrastLevelPreference = ContrastLevelPreference.Default,
    tertiarySeedColor: Color? = null,
): DynamicScheme {
    val effectiveSpec = style.resolveSpecVersion(specVersion)
    val effectiveTertiarySeed = if (style == PaletteStylePreference.Cmf) tertiarySeedColor else null
    return seedColor.toDynamicScheme(
        isDark = isDark,
        style = style.toMaterialKolorStyle(tertiarySeedColor = effectiveTertiarySeed),
        contrastLevel = contrastLevel.toMaterialKolorContrast().value,
        specVersion = effectiveSpec.toMaterialKolorSpecVersion(),
    )
}

private data class AppColorSchemeCacheKey(
    val seedArgb: Int,
    val isDark: Boolean,
    val pureDarkEnabled: Boolean,
    val style: PaletteStylePreference,
    val specVersion: ColorSpecVersion,
    val contrastLevel: ContrastLevelPreference,
    val tertiarySeedArgb: Int?,
)

private const val MAX_APP_COLOR_SCHEME_CACHE_SIZE = 32
private val appColorSchemeCache = ConcurrentHashMap<AppColorSchemeCacheKey, ColorScheme>()

/**
 * 全应用唯一配色引擎。Pure Dark 模式下借助 [dynamicColorScheme] 的 `modifyColorScheme` 钩子
 * 基于种子中性色盘重塑完整 OLED Surface 阶梯，避免仅置黑 `surface` 而遗留亮灰容器断层。
 */
fun buildAppColorScheme(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean,
    style: PaletteStylePreference,
    specVersion: ColorSpecVersion,
    contrastLevel: ContrastLevelPreference = ContrastLevelPreference.Default,
    tertiarySeedColor: Color? = null,
): ColorScheme {
    val effectiveSpec = style.resolveSpecVersion(specVersion)
    val effectiveTertiarySeed = if (style == PaletteStylePreference.Cmf) tertiarySeedColor else null
    val pureDarkEnabled = isDark && isAmoled
    val cacheKey = AppColorSchemeCacheKey(
        seedArgb = seedColor.toArgb(),
        isDark = isDark,
        pureDarkEnabled = pureDarkEnabled,
        style = style,
        specVersion = effectiveSpec,
        contrastLevel = contrastLevel,
        tertiarySeedArgb = effectiveTertiarySeed?.toArgb(),
    )
    appColorSchemeCache[cacheKey]?.let { return it }

    val scheme = dynamicColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        isAmoled = pureDarkEnabled,
        style = style.toMaterialKolorStyle(tertiarySeedColor = effectiveTertiarySeed),
        contrastLevel = contrastLevel.toMaterialKolorContrast().value,
        specVersion = effectiveSpec.toMaterialKolorSpecVersion(),
        modifyColorScheme = if (pureDarkEnabled) {
            { generated ->
                val resolvedScheme = resolveDynamicScheme(
                    seedColor = seedColor,
                    isDark = true,
                    style = style,
                    specVersion = effectiveSpec,
                    contrastLevel = contrastLevel,
                    tertiarySeedColor = effectiveTertiarySeed,
                )
                generated.withPureDarkOledSurfaces(resolvedScheme.neutralPalette)
            }
        } else {
            null
        },
    )
    if (appColorSchemeCache.size >= MAX_APP_COLOR_SCHEME_CACHE_SIZE) {
        appColorSchemeCache.clear()
    }
    appColorSchemeCache.putIfAbsent(cacheKey, scheme)
    return scheme
}

private fun ColorScheme.withPureDarkOledSurfaces(neutral: TonalPalette): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(neutral.tone(PURE_DARK_CONTAINER_LOW_TONE)),
    surfaceContainer = Color(neutral.tone(PURE_DARK_CONTAINER_TONE)),
    surfaceContainerHigh = Color(neutral.tone(PURE_DARK_CONTAINER_HIGH_TONE)),
    surfaceBright = Color(neutral.tone(PURE_DARK_SURFACE_BRIGHT_TONE)),
    surfaceContainerHighest = Color(neutral.tone(PURE_DARK_CONTAINER_HIGHEST_TONE)),
)

private val ACHROMATIC_BOOK_SEED_COLOR = Color(0xFF76777A)

internal data class ResolvedBookThemeParams(
    val seedColor: Color,
    val style: PaletteStylePreference,
    val specVersion: ColorSpecVersion,
    val tertiarySeedColor: Color?,
)

internal fun resolveBookThemeParams(
    settings: AppearanceSettings,
    fallbackSeedColor: Color,
    bookThemeSeed: BookThemeSeed?,
): ResolvedBookThemeParams {
    val normalized = settings.normalized()
    if (bookThemeSeed == null) {
        return ResolvedBookThemeParams(
            seedColor = fallbackSeedColor,
            style = normalized.paletteStyle,
            specVersion = normalized.specVersion,
            tertiarySeedColor = parseOptionalHexColor(normalized.tertiarySeedColorHex),
        )
    }
    if (normalized.paletteStyle == PaletteStylePreference.Monochrome) {
        val monochromeSeed = when (bookThemeSeed) {
            is BookThemeSeed.Chromatic -> bookThemeSeed.primary
            BookThemeSeed.Achromatic -> ACHROMATIC_BOOK_SEED_COLOR
        }
        return ResolvedBookThemeParams(
            seedColor = monochromeSeed,
            style = PaletteStylePreference.Monochrome,
            specVersion = PaletteStylePreference.Monochrome.resolveSpecVersion(normalized.specVersion),
            tertiarySeedColor = null,
        )
    }
    return when (bookThemeSeed) {
        BookThemeSeed.Achromatic -> {
            val style = PaletteStylePreference.Neutral
            ResolvedBookThemeParams(
                seedColor = ACHROMATIC_BOOK_SEED_COLOR,
                style = style,
                specVersion = style.resolveSpecVersion(normalized.specVersion),
                tertiarySeedColor = null,
            )
        }
        is BookThemeSeed.Chromatic -> {
            val style = normalized.paletteStyle
            ResolvedBookThemeParams(
                seedColor = bookThemeSeed.primary,
                style = style,
                specVersion = style.resolveSpecVersion(normalized.specVersion),
                tertiarySeedColor = if (style == PaletteStylePreference.Cmf) bookThemeSeed.tertiary else null,
            )
        }
    }
}

fun buildBookColorScheme(
    settings: AppearanceSettings,
    fallbackSeedColor: Color,
    isDark: Boolean,
    bookThemeSeed: BookThemeSeed?,
): ColorScheme {
    val normalized = settings.normalized()
    val params = resolveBookThemeParams(
        settings = normalized,
        fallbackSeedColor = fallbackSeedColor,
        bookThemeSeed = bookThemeSeed,
    )
    return buildAppColorScheme(
        seedColor = params.seedColor,
        isDark = isDark,
        isAmoled = normalized.amoledDark,
        style = params.style,
        specVersion = params.specVersion,
        contrastLevel = normalized.contrastLevel,
        tertiarySeedColor = params.tertiarySeedColor,
    )
}

@Composable
internal fun rememberAppColorScheme(
    settings: AppearanceSettings,
    isDark: Boolean,
    seedColor: Color,
    bookThemeSeed: BookThemeSeed? = null,
): ColorScheme = remember(settings, isDark, seedColor, bookThemeSeed) {
    buildBookColorScheme(
        settings = settings,
        fallbackSeedColor = seedColor,
        isDark = isDark,
        bookThemeSeed = bookThemeSeed,
    )
}

@Composable
internal fun rememberAppAccentColors(
    isDark: Boolean,
    seedColor: Color,
): ExpressiveAccentColors = remember(isDark, seedColor) {
    ExpressiveAccentColors.from(isDark = isDark, seedColor = seedColor)
}
