package com.dollchestra.aperire.ui.designsystem.theme

import androidx.compose.ui.graphics.Color
import com.dollchestra.aperire.domain.book.CoverColorProfile
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.ColorSpecVersion
import com.dollchestra.aperire.domain.system.PaletteStylePreference
import com.materialkolor.hct.Hct
import com.materialkolor.ktx.toHct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.min

class CoverColorExtractorTest {

    @Test
    fun extractBookThemeSeed_prefersDominantMutedBackdropOverTinyLoudBadge() {
        val pixels = IntArray(40 * 40) { idx ->
            val x = idx % 40
            val y = idx / 40
            // 90%+ 低饱和青灰底色 + 右下角约 5% 亮红出版社小标
            if (x in 28..35 && y in 28..35) 0xFFE53935.toInt() else 0xFF5D7B93.toInt()
        }
        val seed = extractBookThemeSeed(pixels, width = 40, height = 40) as BookThemeSeed.Chromatic
        val hct = seed.primary.toHct()
        assertTrue("Expected dominant muted blue hue near 240, got ${hct.hue}", hct.hue in 215.0..270.0)
        assertTrue("Seed should stay in rich editorial chroma range, got ${hct.chroma}", hct.chroma in 28.0..47.0)
        assertTrue("Seed should anchor near tone 40, got ${hct.tone}", hct.tone in 37.0..43.0)
    }

    @Test
    fun extractBookThemeSeed_alignsNeonAndPastelSeedsToEditorialPresetBand() {
        val neonMagenta = IntArray(40 * 40) { 0xFFFF00CC.toInt() }
        val neonSeed = extractBookThemeSeed(neonMagenta, width = 40, height = 40) as BookThemeSeed.Chromatic
        val neonHct = neonSeed.primary.toHct()
        assertTrue("Neon magenta should be tempered under 42, got ${neonHct.chroma}", neonHct.chroma in 34.0..42.0)
        assertTrue("Neon tone should anchor near 40, got ${neonHct.tone}", neonHct.tone in 37.0..43.0)

        val pastelBlue = IntArray(40 * 40) { 0xFF8CA0B5.toInt() }
        val pastelSeed = extractBookThemeSeed(pastelBlue, width = 40, height = 40) as BookThemeSeed.Chromatic
        val pastelHct = pastelSeed.primary.toHct()
        assertTrue("Pastel chroma should stay legible without washing out, got ${pastelHct.chroma}", pastelHct.chroma in 26.0..38.0)

        val sunflowerGold = normalizeBookThemeSeedColor(Hct.from(105.0, 56.5, 87.0)).toHct()
        assertTrue("Sunflower yellow should normalize to warm gold hue, got ${sunflowerGold.hue}", sunflowerGold.hue in 74.0..90.0)
        assertTrue("Sunflower gold should retain luminous chroma >= 38, got ${sunflowerGold.chroma}", sunflowerGold.chroma >= 38.0)
        assertTrue("Sunflower gold should keep elevated tone near 52, got ${sunflowerGold.tone}", sunflowerGold.tone in 48.0..56.0)
    }

    @Test
    fun extractBookThemeSeed_elevatesComplementaryVividFocalOverBroadSkyBackdrop() {
        val w = 64
        val h = 96
        // 广域晴空蓝背景 + 中右侧约 6% 高饱和向日葵金视觉焦点
        val skyWithSunflower = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val dx = x - 48
            val dy = y - 42
            if (dx * dx + dy * dy <= 95) 0xFFEDDE47.toInt() else 0xFF608EC6.toInt()
        }
        val seed = extractBookThemeSeed(skyWithSunflower, width = w, height = h) as BookThemeSeed.Chromatic
        val primaryHct = seed.primary.toHct()
        assertTrue("Expected sunflower gold primary over broad sky backdrop, got hue=${primaryHct.hue}", primaryHct.hue in 72.0..94.0)
        val tertiary = seed.tertiary
        assertNotNull("Broad sky backdrop should remain available as tertiary", tertiary)
        val tertiaryHue = tertiary!!.toHct().hue
        assertTrue("Expected sky blue tertiary, got hue=$tertiaryHue", tertiaryHue in 225.0..270.0)
    }

    @Test
    fun extractBookThemeSeed_prefersExpressiveTealAccentOverGenericBlueCoatWash() {
        val w = 64
        val h = 96
        // 65% 普通深蓝外套底色 + 中部 35% 鲜明薄荷青围巾 -> 优先表达薄荷青而非落回泛滥蓝色
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 14..50 && y in 24..54) 0xFF4FACB5.toInt() else 0xFF284F78.toInt()
        }
        val seed = extractBookThemeSeed(pixels, width = w, height = h) as BookThemeSeed.Chromatic
        val primaryHue = seed.primary.toHct().hue
        assertTrue("Expected expressive mint-teal over generic blue wash, got hue=$primaryHue", primaryHue in 175.0..215.0)
    }

    @Test
    fun extractBookThemeSeed_resistsOutlinedNeonTitleOverPaintedScene() {
        val w = 64
        val h = 96
        // 平滑青绿场景插画 + 中部带白描边的细笔画荧光品红大字标题（模拟轻小说标题叠层）
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val inTitleBand = x in 10..54 && y in 34..56
            val isStroke = inTitleBand && ((x % 4 == 0) || (y % 5 == 0))
            val isOutline = inTitleBand && !isStroke && ((x % 4 == 1) || (y % 5 == 1))
            when {
                isStroke -> 0xFFE50982.toInt()
                isOutline -> 0xFFFFFFFF.toInt()
                else -> 0xFF3E8F9B.toInt()
            }
        }
        val seed = extractBookThemeSeed(pixels, width = w, height = h) as BookThemeSeed.Chromatic
        val primaryHue = seed.primary.toHct().hue
        assertTrue("Expected painted teal scene over outlined neon magenta title, got hue=$primaryHue", primaryHue in 185.0..235.0)
    }

    @Test
    fun extractBookThemeSeed_recoversTintedDarkClothCoversWithoutTriggeringOnCharcoal() {
        val darkNavyCloth = IntArray(40 * 40) { 0xFF223042.toInt() }
        val navySeed = extractBookThemeSeed(darkNavyCloth, width = 40, height = 40) as BookThemeSeed.Chromatic
        assertTrue("Expected dark navy hue near 255, got ${navySeed.primary.toHct().hue}", navySeed.primary.toHct().hue in 235.0..275.0)

        val darkForestCloth = IntArray(40 * 40) { 0xFF253930.toInt() }
        val forestSeed = extractBookThemeSeed(darkForestCloth, width = 40, height = 40) as BookThemeSeed.Chromatic
        assertTrue(
            "Expected dark forest green hue near 168, got ${forestSeed.primary.toHct().hue}",
            forestSeed.primary.toHct().hue in 145.0..185.0,
        )
    }

    @Test
    fun extractBookThemeSeed_capturesGoldFoilOnDarkCoverAndResistsBottomObiStrip() {
        val w = 64
        val h = 96
        // 黑底 + 中央 ~3.1% 烫金徽章
        val goldFoil = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val dx = x - 32
            val dy = y - 38
            if (dx * dx + dy * dy in 28..64) 0xFFD4A23A.toInt() else 0xFF1A1B1E.toInt()
        }
        val foilSeed = extractBookThemeSeed(goldFoil, width = w, height = h)
        assertTrue("Expected Chromatic warm gold for black-gold foil cover, got $foilSeed", foilSeed is BookThemeSeed.Chromatic)
        val foilHct = (foilSeed as BookThemeSeed.Chromatic).primary.toHct()
        assertTrue("Expected warm amber/gold hue near 60..90, got ${foilHct.hue}", foilHct.hue in 55.0..95.0)

        // 中部雾蓝画幅 + 底部宽大鲜红腰封（腰封绝对面积略大于蓝画幅）
        val obiCover = IntArray(w * h) { idx ->
            val y = idx / w
            when {
                y >= (h * 0.64).toInt() -> 0xFFD93829.toInt()
                y in (h * 0.30).toInt()..(h * 0.56).toInt() -> 0xFF5A7D9A.toInt()
                else -> 0xFFF4F2ED.toInt()
            }
        }
        val obiSeed = extractBookThemeSeed(obiCover, width = w, height = h) as BookThemeSeed.Chromatic
        val obiHue = obiSeed.primary.toHct().hue
        assertTrue("Should lock onto upper-middle misty blue over bottom red obi, got hue=$obiHue", obiHue in 215.0..270.0)
    }

    @Test
    fun extractBookThemeSeed_treatsWarmPaperAndGrayscaleAsAchromatic() {
        val pureGray = IntArray(40 * 40) { 0xFF6E6E6E.toInt() }
        assertEquals(BookThemeSeed.Achromatic, extractBookThemeSeed(pureGray, width = 40, height = 40))

        // 典型暖米白纸书封面（高明度低彩度）不应被误提为土黄色主题
        val warmPaper = IntArray(40 * 40) { 0xFFF5EFE2.toInt() }
        assertEquals(BookThemeSeed.Achromatic, extractBookThemeSeed(warmPaper, width = 40, height = 40))

        // 冷炭灰/微冷阴影封面（肉眼为灰黑，HCT 偏蓝 C≈14）不应被强行拉成蓝色主题
        val coolCharcoal = IntArray(40 * 40) { 0xFF3A424E.toInt() }
        assertEquals(BookThemeSeed.Achromatic, extractBookThemeSeed(coolCharcoal, width = 40, height = 40))
    }

    @Test
    fun extractBookThemeSeed_preventsCoolGrayShadowsAndRedAccentsFromHijackingGreenAndAmberCovers() {
        // 62% 偏冷灰暗背景（C≈17，微偏蓝）+ 28% 明确森绿主体插画 -> 应选森绿而非偏蓝阴影
        val grayShadowWithGreenArt = IntArray(40 * 40) { idx ->
            val x = idx % 40
            val y = idx / 40
            if (x in 9..28 && y in 9..28) 0xFF3D7D4E.toInt() else 0xFF4C596B.toInt()
        }
        val greenSeed = extractBookThemeSeed(grayShadowWithGreenArt, width = 40, height = 40) as BookThemeSeed.Chromatic
        val greenHue = greenSeed.primary.toHct().hue
        assertTrue("Expected green artwork over cool gray shadow, got hue=$greenHue", greenHue in 120.0..175.0)

        // 55% 温润琥珀暖金主调 + 35% 暗红阴影 -> 琥珀不应被过度惩罚反被暗红抢占
        val amberWithDarkRed = IntArray(40 * 40) { idx ->
            val y = idx / 40
            if (y < 24) 0xFFA67B3E.toInt() else 0xFF744242.toInt()
        }
        val amberSeed = extractBookThemeSeed(amberWithDarkRed, width = 40, height = 40) as BookThemeSeed.Chromatic
        val amberHue = amberSeed.primary.toHct().hue
        assertTrue("Expected warm amber/gold primary over dark red, got hue=$amberHue", amberHue in 50.0..95.0)
    }

    @Test
    fun extractBookThemeSeed_avoidsSkinToneWhenCleanAccentExists() {
        val pixels = IntArray(40 * 40) { idx ->
            val x = idx % 40
            // 约 55% 偏浅肤色 + 45% 干净深青色背景
            if (x < 22) 0xFFE8C1A8.toInt() else 0xFF2F6F7E.toInt()
        }
        val seed = extractBookThemeSeed(pixels, width = 40, height = 40) as BookThemeSeed.Chromatic
        val hct = seed.primary.toHct()
        assertTrue("Should prefer clean teal backdrop over skin tone, got hue=${hct.hue}", hct.hue in 185.0..240.0)
    }

    @Test
    fun extractBookThemeSeed_capturesAccentOnWarmPaperAndExtractsDualToneTertiary() {
        val paperWithRedSeal = IntArray(40 * 40) { idx ->
            val x = idx % 40
            val y = idx / 40
            // 中心约 10% 深红书名印章 + 暖米纸底
            if (x in 14..25 && y in 14..25) 0xFFB71C1C.toInt() else 0xFFF5EFE2.toInt()
        }
        val sealSeed = extractBookThemeSeed(paperWithRedSeal, width = 40, height = 40) as BookThemeSeed.Chromatic
        val sealHue = sealSeed.primary.toHct().hue
        val distanceToRed = min(abs(sealHue - 25.0), 360.0 - abs(sealHue - 25.0))
        assertTrue("Expected red seal hue near 25, got $sealHue", distanceToRed < 25.0)

        val dualTone = IntArray(40 * 40) { idx ->
            if ((idx % 40) < 24) 0xFF1F4E79.toInt() else 0xFFB83A2D.toInt()
        }
        val dualSeed = extractBookThemeSeed(dualTone, width = 40, height = 40) as BookThemeSeed.Chromatic
        val tertiary = dualSeed.tertiary
        assertNotNull("Dual-tone cover should yield a tertiary seed for CMF", tertiary)
        val diff = min(
            abs(dualSeed.primary.toHct().hue - tertiary!!.toHct().hue),
            360.0 - abs(dualSeed.primary.toHct().hue - tertiary.toHct().hue),
        )
        assertTrue("Primary and tertiary hues should stay separated, got $diff", diff >= 48.0)
    }

    @Test
    fun buildBookColorScheme_preservesUserPaletteStyleAndHandlesAchromaticFallback() {
        val fallbackSeed = Color(0xFF396845)
        val tonalSpotSettings = AppearanceSettings(
            paletteStyle = PaletteStylePreference.TonalSpot,
            specVersion = ColorSpecVersion.Spec2025,
            bookDynamicColor = true,
        )

        // 无封面（null）回退到全局主题色
        val globalScheme = buildAppColorScheme(
            seedColor = fallbackSeed,
            isDark = false,
            isAmoled = false,
            style = tonalSpotSettings.paletteStyle,
            specVersion = tonalSpotSettings.specVersion,
        )
        val fallbackBookScheme = buildBookColorScheme(
            settings = tonalSpotSettings,
            fallbackSeedColor = fallbackSeed,
            isDark = false,
            bookThemeSeed = null,
        )
        assertEquals(globalScheme.primary, fallbackBookScheme.primary)

        // 有彩色封面沿用用户偏好的 paletteStyle 与 specVersion
        val bookSeed = BookThemeSeed.Chromatic(
            primary = normalizeBookThemeSeedColor(Hct.from(240.0, 32.0, 40.0)),
        )
        val directScheme = buildAppColorScheme(
            seedColor = bookSeed.primary,
            isDark = false,
            isAmoled = false,
            style = tonalSpotSettings.paletteStyle,
            specVersion = tonalSpotSettings.specVersion,
        )
        val bookScheme = buildBookColorScheme(
            settings = tonalSpotSettings,
            fallbackSeedColor = fallbackSeed,
            isDark = false,
            bookThemeSeed = bookSeed,
        )
        assertEquals(directScheme.primary, bookScheme.primary)
        assertEquals(directScheme.surfaceContainer, bookScheme.surfaceContainer)

        // 纯黑白/素灰封面（Achromatic）切换为素雅中性灰
        val cmfSettings = tonalSpotSettings.copy(
            paletteStyle = PaletteStylePreference.Cmf,
            specVersion = ColorSpecVersion.Spec2026,
            amoledDark = true,
        )
        val achromaticLight = buildBookColorScheme(cmfSettings, fallbackSeed, isDark = false, bookThemeSeed = BookThemeSeed.Achromatic)
        val achromaticPureDark = buildBookColorScheme(cmfSettings, fallbackSeed, isDark = true, bookThemeSeed = BookThemeSeed.Achromatic)
        assertTrue(achromaticLight.primary.toHct().chroma < 14.0)
        assertTrue(achromaticPureDark.isPureDark)
        assertTrue(achromaticPureDark.primary.toHct().chroma < 14.0)

        // CMF 模式联动第三种子色；Monochrome 模式保持黑白
        val cmfDual = BookThemeSeed.Chromatic(
            primary = normalizeBookThemeSeedColor(Hct.from(250.0, 40.0, 45.0)),
            tertiary = normalizeBookThemeSeedColor(Hct.from(25.0, 40.0, 45.0)),
        )
        val cmfSingle = BookThemeSeed.Chromatic(primary = cmfDual.primary, tertiary = null)
        assertNotEquals(
            buildBookColorScheme(cmfSettings, fallbackSeed, isDark = false, bookThemeSeed = cmfSingle).tertiary,
            buildBookColorScheme(cmfSettings, fallbackSeed, isDark = false, bookThemeSeed = cmfDual).tertiary,
        )

        val monochromeSettings = tonalSpotSettings.copy(paletteStyle = PaletteStylePreference.Monochrome)
        val monochromeBookScheme = buildBookColorScheme(monochromeSettings, fallbackSeed, isDark = false, bookThemeSeed = cmfDual)
        assertTrue(monochromeBookScheme.primary.toHct().chroma < 2.0)
    }

    @Test
    fun extractCoverColorProfile_roundTripsChromaticAndAchromaticSeedsWithRoamHue() {
        val hash = "aabbccddeeff0011"
        val chromaticPixels = IntArray(40 * 40) { 0xFF2B6CB0.toInt() }
        val chromaticProfile = extractCoverColorProfile(chromaticPixels, width = 40, height = 40, coverHash = hash)
        val decodedChromatic = CoverColorProfile.decode(chromaticProfile.encode())
        assertNotNull(decodedChromatic)
        assertTrue(decodedChromatic!!.isThemeChromatic)
        val chromaticSeed = decodedChromatic.toBookThemeSeed() as BookThemeSeed.Chromatic
        assertTrue(chromaticSeed.primary.toHct().hue in 220.0..270.0)
        assertTrue(decodedChromatic.toRoamCoverColor().isChromatic)

        val grayPixels = IntArray(40 * 40) { 0xFFF5EFE2.toInt() }
        val achromaticProfile = extractCoverColorProfile(grayPixels, width = 40, height = 40, coverHash = hash)
        val decodedAchromatic = CoverColorProfile.decode(achromaticProfile.encode())
        assertNotNull(decodedAchromatic)
        assertEquals(BookThemeSeed.Achromatic, decodedAchromatic!!.toBookThemeSeed())
    }
}
