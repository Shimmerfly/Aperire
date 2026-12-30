package com.dollchestra.aperire.domain.system

import kotlinx.serialization.Serializable

const val SYSTEM_DYNAMIC_COLOR_HEX = "SYSTEM"

/**
 * 明暗主题偏好
 */
@Serializable
enum class DarkModePreference {
    System,
    Light,
    Dark;

    fun next(): DarkModePreference = when (this) {
        System -> Light
        Light -> Dark
        Dark -> System
    }

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        Light -> false
        Dark -> true
        System -> systemDark
    }
}

/**
 * Material 3 调色盘风格
 */
@Serializable
enum class PaletteStylePreference {
    TonalSpot,
    Neutral,
    Vibrant,
    Expressive,
    Rainbow,
    FruitSalad,
    Monochrome,
    Fidelity,
    Content,
    Cmf
}

private val NonCmfPaletteStyles = PaletteStylePreference.entries.filter { it != PaletteStylePreference.Cmf }
private val CmfOnlyPaletteStyles = listOf(PaletteStylePreference.Cmf)

/**
 * Color Spec 规范版本代际
 */
@Serializable
enum class ColorSpecVersion {
    Spec2021,
    Spec2025,
    Spec2026;

    fun supportedPaletteStyles(): List<PaletteStylePreference> = when (this) {
        Spec2021,
        Spec2025 -> NonCmfPaletteStyles
        Spec2026 -> CmfOnlyPaletteStyles
    }

    fun resolvePaletteStyle(preferred: PaletteStylePreference): PaletteStylePreference {
        val supported = supportedPaletteStyles()
        return if (preferred in supported) preferred else supported.first()
    }
}

fun PaletteStylePreference.resolveSpecVersion(preferred: ColorSpecVersion): ColorSpecVersion = when {
    this == PaletteStylePreference.Cmf -> ColorSpecVersion.Spec2026
    preferred == ColorSpecVersion.Spec2026 -> ColorSpecVersion.Spec2025
    else -> preferred
}

/**
 * 动态配色对比度级别
 */
@Serializable
enum class ContrastLevelPreference {
    Default,
    Medium,
    High
}

/**
 * 界面应用语言偏好
 */
@Serializable
enum class AppLanguage(val tag: String) {
    System(""),
    English("en"),
    SimplifiedChinese("zh-Hans"),
    TraditionalChinese("zh-Hant"),
    Japanese("ja");

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return System
            val primary = tag.substringBefore(',').trim().replace('_', '-')
            if (primary.isEmpty()) return System
            return entries.find { it.tag.equals(primary, ignoreCase = true) }
                ?: when {
                    primary.startsWith("zh", ignoreCase = true) -> {
                        val subtags = primary.split('-').drop(1)
                        val isTraditional = subtags.any { subtag ->
                            subtag.equals("Hant", ignoreCase = true) ||
                                subtag.equals("TW", ignoreCase = true) ||
                                subtag.equals("HK", ignoreCase = true) ||
                                subtag.equals("MO", ignoreCase = true)
                        }
                        if (isTraditional) TraditionalChinese else SimplifiedChinese
                    }
                    primary.startsWith("ja", ignoreCase = true) -> Japanese
                    primary.startsWith("en", ignoreCase = true) -> English
                    else -> System
                }
        }
    }
}

/**
 * 外观全局配置
 */
@Serializable
data class AppearanceSettings(
    val darkMode: DarkModePreference = DarkModePreference.System,
    val amoledDark: Boolean = false,
    val seedColorHex: String = SYSTEM_DYNAMIC_COLOR_HEX,
    val tertiarySeedColorHex: String? = null,
    val paletteStyle: PaletteStylePreference = PaletteStylePreference.TonalSpot,
    val specVersion: ColorSpecVersion = ColorSpecVersion.Spec2025,
    val contrastLevel: ContrastLevelPreference = ContrastLevelPreference.Default,
    val bookDynamicColor: Boolean = false,
) {
    fun isDark(systemDark: Boolean): Boolean = darkMode.isDark(systemDark)

    fun hasSurfaceDifference(other: AppearanceSettings, systemDark: Boolean): Boolean {
        val currentDark = isDark(systemDark)
        val nextDark = other.isDark(systemDark)
        return currentDark != nextDark || (currentDark && amoledDark != other.amoledDark)
    }

    fun normalized(): AppearanceSettings {
        val resolvedSpec = paletteStyle.resolveSpecVersion(specVersion)
        val resolvedStyle = resolvedSpec.resolvePaletteStyle(paletteStyle)
        val normalizedSeed = seedColorHex.trim().ifEmpty { SYSTEM_DYNAMIC_COLOR_HEX }
        val normalizedTertiary = tertiarySeedColorHex?.trim()?.takeIf { it.isNotEmpty() }
        val specUnchanged = resolvedSpec == specVersion && resolvedStyle == paletteStyle
        val seedsUnchanged = normalizedSeed == seedColorHex && normalizedTertiary == tertiarySeedColorHex
        return if (specUnchanged && seedsUnchanged) {
            this
        } else {
            copy(
                seedColorHex = normalizedSeed,
                tertiarySeedColorHex = normalizedTertiary,
                specVersion = resolvedSpec,
                paletteStyle = resolvedStyle,
            )
        }
    }

    companion object {
        val DEFAULT = AppearanceSettings()
    }
}
