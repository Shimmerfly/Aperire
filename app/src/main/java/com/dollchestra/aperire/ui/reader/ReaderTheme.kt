package com.dollchestra.aperire.ui.reader

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font as PlatformFont
import android.graphics.fonts.FontFamily as PlatformFontFamily
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.storage.ReaderResourceStorage
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.domain.reader.ReaderThemeItem
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AperireColorSchemeOverride
import com.dollchestra.aperire.ui.designsystem.theme.BookThemeSeed
import com.dollchestra.aperire.ui.designsystem.theme.parseHexColor
import com.materialkolor.ktx.blend
import com.materialkolor.ktx.toHct
import com.materialkolor.palettes.TonalPalette
import kotlin.math.roundToInt

private const val SURFACE_TONE_DELTA = 5.0
private const val ON_SURFACE_BG_BLEND_RATIO = 0.3f
private const val CHROME_BORDER_ALPHA = 0.55f
private val EYE_CARE_WARM_TINT = Color(0xFFFF9329)
private const val EYE_CARE_MAX_ALPHA_LIGHT = 0.26f
private const val EYE_CARE_MAX_ALPHA_DARK = 0.18f
private const val EYE_CARE_MIN_VISIBLE_WARMTH = 0.001f

@Immutable
data class ReaderChromePalette(
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val content: Color,
    val muted: Color,
    val trackInactive: Color,
)

@Composable
fun rememberReaderChromePalette(): ReaderChromePalette {
    val colorScheme = MaterialTheme.colorScheme
    return remember(
        colorScheme.surfaceContainer,
        colorScheme.surfaceContainerHigh,
        colorScheme.surfaceContainerLow,
        colorScheme.surfaceContainerHighest,
        colorScheme.outlineVariant,
        colorScheme.onSurface,
        colorScheme.onSurfaceVariant,
    ) {
        ReaderChromePalette(
            surface = colorScheme.surfaceContainer,
            surfaceElevated = colorScheme.surfaceContainerHigh,
            surfaceSubtle = colorScheme.surfaceContainerLow,
            border = colorScheme.outlineVariant.copy(alpha = CHROME_BORDER_ALPHA),
            content = colorScheme.onSurface,
            muted = colorScheme.onSurfaceVariant,
            trackInactive = colorScheme.surfaceContainerHighest,
        )
    }
}

@Immutable
data class ReadingColors(
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val isDark: Boolean
)

data class BuiltInReaderTheme(
    val id: String,
    @get:StringRes val nameRes: Int,
    val lightBgHex: String,
    val lightTextHex: String,
    val darkBgHex: String,
    val darkTextHex: String
) {
    private val lightColors: ReadingColors by lazy(LazyThreadSafetyMode.PUBLICATION) {
        computeReadingColors(lightBgHex, lightTextHex, isDark = false)
    }
    private val darkColors: ReadingColors by lazy(LazyThreadSafetyMode.PUBLICATION) {
        computeReadingColors(darkBgHex, darkTextHex, isDark = true)
    }

    fun toReaderThemeItem(name: String): ReaderThemeItem =
        ReaderThemeItem(id, name, true, lightBgHex, lightTextHex, darkBgHex, darkTextHex)

    fun toReadingColors(isDark: Boolean): ReadingColors = if (isDark) darkColors else lightColors
}

val BuiltInReaderThemes: List<BuiltInReaderTheme> = listOf(
    BuiltInReaderTheme("paper", R.string.theme_paper, "#F9F9FA", "#18191B", "#000000", "#ADADAD"),
    BuiltInReaderTheme(ReadingSettings.DEFAULT_THEME_ID, R.string.theme_wheat, "#F5EEDC", "#382B1E", "#181512", "#C8BEB0"),
    BuiltInReaderTheme("grass", R.string.theme_grass, "#EBF3EA", "#1E2D20", "#121913", "#B8C7B9"),
    BuiltInReaderTheme("deep_sea", R.string.theme_deep_sea, "#EEF3F8", "#1B2735", "#0E1724", "#96A9BC"),
    BuiltInReaderTheme("sunset", R.string.theme_sunset, "#FBF0E6", "#3D2618", "#1B1410", "#D1BAA8")
)

private val BuiltInReaderThemesByLowerId: Map<String, BuiltInReaderTheme> =
    BuiltInReaderThemes.associateBy { it.id.lowercase() }

private val DefaultBuiltInTheme: BuiltInReaderTheme =
    BuiltInReaderThemesByLowerId[ReadingSettings.DEFAULT_THEME_ID.lowercase()] ?: BuiltInReaderThemes[1]

val LocalReadingColors = staticCompositionLocalOf { DefaultBuiltInTheme.toReadingColors(isDark = false) }

data class ReaderFontOption(
    val id: String,
    @get:StringRes val titleRes: Int,
    @get:StringRes val descRes: Int? = null,
    val fontFamily: FontFamily,
    val classification: FontClassification = FontClassification.SansSerif
)

val DefaultReaderFontOptions: List<ReaderFontOption> = listOf(
    ReaderFontOption(
        id = "system",
        titleRes = R.string.reader_settings_font_system,
        descRes = R.string.reader_font_settings_font_sans_desc,
        fontFamily = FontFamily.Default,
        classification = FontClassification.SansSerif
    ),
    ReaderFontOption(
        id = "serif",
        titleRes = R.string.reader_font_settings_font_serif,
        descRes = R.string.reader_font_settings_font_serif_desc,
        fontFamily = FontFamily.Serif,
        classification = FontClassification.Serif
    )
)

@Immutable
data class ResolvedReaderFontLabel(
    val customName: String?,
    @get:StringRes val builtinTitleRes: Int
)

fun resolveReaderFontLabel(
    fontPreset: String,
    customFonts: List<CustomFontItem>
): ResolvedReaderFontLabel {
    val custom = customFonts.find { it.id == fontPreset }
    if (custom != null) {
        return ResolvedReaderFontLabel(
            customName = custom.name,
            builtinTitleRes = R.string.reader_settings_font_system
        )
    }
    val builtinTitleRes = DefaultReaderFontOptions.find { it.id == fontPreset }?.titleRes
        ?: R.string.reader_settings_font_system
    return ResolvedReaderFontLabel(customName = null, builtinTitleRes = builtinTitleRes)
}

@Composable
fun resolveReaderFontDisplayName(
    fontPreset: String,
    customFonts: List<CustomFontItem>
): String {
    val resolved = resolveReaderFontLabel(fontPreset, customFonts)
    return resolved.customName ?: stringResource(resolved.builtinTitleRes)
}

@StringRes
fun FontClassification.labelRes(): Int = when (this) {
    FontClassification.Serif -> R.string.reader_font_settings_tag_serif
    FontClassification.SansSerif -> R.string.reader_font_settings_tag_sans
    FontClassification.Script -> R.string.reader_font_settings_tag_script
}

@Composable
fun rememberBuiltInReaderThemes(): List<ReaderThemeItem> {
    val resources = LocalResources.current
    return remember(resources) {
        BuiltInReaderThemes.map { it.toReaderThemeItem(resources.getString(it.nameRes)) }
    }
}

internal fun ReaderThemeItem.newCustomPreset(name: String) = ReaderThemeItem(
    id = "custom_${System.currentTimeMillis()}",
    name = name,
    isBuiltIn = false,
    lightBgHex = lightBgHex,
    lightTextHex = lightTextHex,
    darkBgHex = darkBgHex,
    darkTextHex = darkTextHex,
)

internal fun resolveEyeCareOverlayTint(warmth: Float, isDark: Boolean): Color? {
    val clamped = warmth.coerceIn(
        ReadingSettings.MIN_EYE_CARE_WARMTH,
        ReadingSettings.MAX_EYE_CARE_WARMTH
    )
    if (clamped <= EYE_CARE_MIN_VISIBLE_WARMTH) return null
    val maxAlpha = if (isDark) EYE_CARE_MAX_ALPHA_DARK else EYE_CARE_MAX_ALPHA_LIGHT
    return EYE_CARE_WARM_TINT.copy(alpha = clamped * maxAlpha)
}

internal fun resolveEyeCareCompositedColor(
    background: Color,
    warmth: Float,
    isDark: Boolean
): Color = resolveEyeCareOverlayTint(warmth, isDark)?.compositeOver(background) ?: background

@Composable
fun ReaderEyeCareOverlay(
    warmth: Float,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val tint = resolveEyeCareOverlayTint(warmth, isDark) ?: return
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(tint) }
    )
}

@Composable
fun ReadingThemeProvider(
    settings: ReadingSettings,
    bookThemeSeed: BookThemeSeed? = null,
    content: @Composable () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val readingColors = remember(
        settings.selectedThemeId,
        settings.customThemes,
        settings.themeMode,
        isDark
    ) {
        settings.resolveColors(isDark)
    }
    CompositionLocalProvider(LocalReadingColors provides readingColors) {
        AperireColorSchemeOverride(
            isDark = readingColors.isDark,
            bookThemeSeed = bookThemeSeed,
            content = content
        )
    }
}

fun ReadingSettings.resolveColors(isSystemInDark: Boolean): ReadingColors {
    val isDark = when (themeMode) {
        DarkModePreference.System -> isSystemInDark
        DarkModePreference.Light -> false
        DarkModePreference.Dark -> true
    }
    customThemes.find { it.id.equals(selectedThemeId, ignoreCase = true) }?.let {
        return it.toReadingColors(isDark)
    }
    val builtIn = BuiltInReaderThemesByLowerId[selectedThemeId.lowercase()] ?: DefaultBuiltInTheme
    return builtIn.toReadingColors(isDark)
}

fun ReaderThemeItem.toReadingColors(isDark: Boolean): ReadingColors =
    computeReadingColors(if (isDark) darkBgHex else lightBgHex, if (isDark) darkTextHex else lightTextHex, isDark)

fun String?.toReaderFontFamily(): FontFamily = when (this) {
    "serif", "noto_serif" -> FontFamily.Serif
    "noto_sans" -> FontFamily.SansSerif
    "kaiti" -> FontFamily.Cursive
    else -> FontFamily.Default
}

@Volatile
private var activeCustomFontFamily: Pair<String, FontFamily>? = null

fun evictReaderFontFamilyCache(fileName: String? = null) {
    if (fileName == null) {
        activeCustomFontFamily = null
        return
    }
    val cachedKey = activeCustomFontFamily?.first ?: return
    if (fileName in cachedKey.split('|')) {
        activeCustomFontFamily = null
    }
}

fun resolveReaderFontFamily(
    context: Context,
    fontPreset: String,
    customFonts: List<CustomFontItem>,
    fallbackFontPresets: List<String> = emptyList()
): FontFamily {
    if (customFonts.isEmpty()) {
        activeCustomFontFamily = null
        return resolveBuiltinFontFamily(fontPreset)
    }

    val orderedPresets = buildList(1 + fallbackFontPresets.size) {
        add(fontPreset)
        for (preset in fallbackFontPresets) {
            if (preset.isNotBlank() && preset !in this) {
                add(preset)
            }
        }
    }

    val customFiles = orderedPresets.mapNotNull { preset ->
        customFonts.find { it.id == preset }
            ?.let { ReaderResourceStorage.resolveFontFile(context, it.fileName) }
            ?.takeIf { it.exists() }
    }

    if (customFiles.isEmpty()) {
        activeCustomFontFamily = null
        return resolveBuiltinFontFamily(fontPreset)
    }

    val systemFallback = orderedPresets.firstNotNullOfOrNull { preset ->
        when (preset) {
            "serif", "noto_serif" -> "serif"
            "system", "noto_sans" -> "sans-serif"
            else -> null
        }
    } ?: "sans-serif"
    val cacheKey = "${customFiles.joinToString("|") { it.name }}|$systemFallback"
    activeCustomFontFamily?.let { cached ->
        if (cached.first == cacheKey) return cached.second
    }

    val loadedFamily = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val platformFamilies = customFiles.mapNotNull { file ->
                runCatching {
                    val font = PlatformFont.Builder(file).build()
                    PlatformFontFamily.Builder(font).build()
                }.getOrNull()
            }
            if (platformFamilies.isEmpty()) {
                Typeface.createFromFile(customFiles.first())
            } else {
                val builder = Typeface.CustomFallbackBuilder(platformFamilies.first())
                for (i in 1 until platformFamilies.size) {
                    builder.addCustomFallback(platformFamilies[i])
                }
                builder.setSystemFallback(systemFallback)
                builder.build()
            }
        } else {
            Typeface.createFromFile(customFiles.first())
        }
    }.map { FontFamily(it) }.getOrNull()

    if (loadedFamily != null) {
        activeCustomFontFamily = cacheKey to loadedFamily
        return loadedFamily
    }
    return resolveBuiltinFontFamily(fontPreset)
}

private fun resolveBuiltinFontFamily(fontPreset: String): FontFamily =
    DefaultReaderFontOptions.find { it.id == fontPreset }?.fontFamily
        ?: fontPreset.toReaderFontFamily()

internal fun computeReadingColors(
    bgHex: String,
    fgHex: String,
    isDark: Boolean
): ReadingColors {
    val bg = parseHexColor(bgHex)
    val fg = parseHexColor(fgHex)

    val bgTone = bg.toHct().tone
    val targetSurfaceTone = if (isDark) {
        (bgTone + SURFACE_TONE_DELTA).roundToInt().coerceIn(0, 100)
    } else {
        (bgTone - SURFACE_TONE_DELTA).roundToInt().coerceIn(0, 100)
    }
    val surface = Color(TonalPalette.fromInt(bg.toArgb()).tone(targetSurfaceTone))
    val onSurface = fg.blend(bg, amount = ON_SURFACE_BG_BLEND_RATIO)

    return ReadingColors(
        background = bg,
        onBackground = fg,
        surface = surface,
        onSurface = onSurface,
        isDark = isDark
    )
}
