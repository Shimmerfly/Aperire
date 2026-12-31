package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentColors
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

internal const val TWO_PI = (PI * 2.0).toFloat()
internal const val RAD_TO_DEG = (180.0 / PI).toFloat()
internal const val DEG_TO_RAD = (PI / 180.0).toFloat()
internal const val NANOS_PER_SECOND_F = 1_000_000_000f

// region 1. 公共时段映射与植物轮廓原语

fun ExpressiveAccentColors.timeOfDayPair(timeOfDay: ReadingTimeOfDay): ExpressiveAccentPair =
    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> amber
        ReadingTimeOfDay.Day -> teal
        ReadingTimeOfDay.Dusk -> coral
        ReadingTimeOfDay.Night -> purple
    }

@Composable
@ReadOnlyComposable
fun rememberTimeOfDayPair(timeOfDay: ReadingTimeOfDay): ExpressiveAccentPair =
    MaterialTheme.accentColors.timeOfDayPair(timeOfDay)

@Composable
fun AperireBrandFlowerEmblem(
    modifier: Modifier = Modifier,
    isDark: Boolean = MaterialTheme.colorScheme.isDark,
    isNightly: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightly) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]

    val petalTint = if (isDark) {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.42f).copy(alpha = 0.94f)
    } else {
        lerp(colorScheme.surfaceBright, brandPair.container, 0.65f).copy(alpha = 0.96f)
    }
    val stamenTint = if (isDark) {
        lerp(amberPair.onContainer, amberPair.container, 0.25f)
    } else {
        lerp(amberPair.onContainer, brandPair.container, 0.28f)
    }
    val inkTint = lerp(brandPair.onContainer, colorScheme.primary, 0.35f)
        .copy(alpha = if (isDark) 0.88f else 0.90f)

    val petalsPainter = painterResource(R.drawable.ic_aperire_flower_petals)
    val stamenPainter = painterResource(R.drawable.ic_aperire_flower_stamen)
    val inkPainter = painterResource(R.drawable.ic_aperire_flower_ink)
    val petalFilter = remember(petalTint) { ColorFilter.tint(petalTint) }
    val stamenFilter = remember(stamenTint) { ColorFilter.tint(stamenTint) }
    val inkFilter = remember(inkTint) { ColorFilter.tint(inkTint) }

    Spacer(
        modifier = modifier.drawBehind {
            with(petalsPainter) { draw(size = size, colorFilter = petalFilter) }
            with(stamenPainter) { draw(size = size, colorFilter = stamenFilter) }
            with(inkPainter) { draw(size = size, colorFilter = inkFilter) }
        },
    )
}

fun buildBlossomPath(
    path: Path,
    center: Offset,
    outerRadius: Float,
    petalCount: Int = 5,
    innerRadiusRatio: Float = 0.20f,
    rotationRad: Float = (-PI / 2.0).toFloat(),
) {
    path.reset()
    val innerRadius = outerRadius * innerRadiusRatio
    val step = TWO_PI / petalCount
    val halfSpread = step * 0.56f
    for (i in 0 until petalCount) {
        appendPetalContour(
            path = path,
            center = center,
            innerRadius = innerRadius,
            outerRadius = outerRadius,
            angleRad = rotationRad + i * step,
            halfSpreadRad = halfSpread,
        )
    }
}

/**
 * 朝・银杏（イチョウ）：双裂扇形叶片与 3 条纤细放射叶脉，origin 为叶柄基部，angleDeg = 0° 时向 +X 舒展。
 */
fun appendGinkgoLeaf(
    origin: Offset,
    sizePx: Float,
    angleDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg * DEG_TO_RAD
    val cosA = cos(rad)
    val sinA = sin(rad)

    fun toWorld(lx: Float, ly: Float): Offset = Offset(
        x = origin.x + lx * cosA - ly * sinA,
        y = origin.y + lx * sinA + ly * cosA,
    )

    val halfFan = sizePx * 0.62f
    val u1 = toWorld(sizePx * 0.42f, -halfFan * 0.48f)
    val u2 = toWorld(sizePx * 0.88f, -halfFan * 1.15f)
    val upperTip = toWorld(sizePx * 0.96f, -halfFan * 0.42f)
    val notchCtrl1 = toWorld(sizePx * 1.02f, -halfFan * 0.16f)
    val notchCtrl2 = toWorld(sizePx * 0.82f, -halfFan * 0.04f)
    val notch = toWorld(sizePx * 0.72f, 0f)
    val notchCtrl3 = toWorld(sizePx * 0.82f, halfFan * 0.04f)
    val notchCtrl4 = toWorld(sizePx * 1.02f, halfFan * 0.16f)
    val lowerTip = toWorld(sizePx * 0.96f, halfFan * 0.42f)
    val l1 = toWorld(sizePx * 0.88f, halfFan * 1.15f)
    val l2 = toWorld(sizePx * 0.42f, halfFan * 0.48f)

    fun appendContour(target: Path) {
        target.moveTo(origin.x, origin.y)
        target.cubicTo(u1.x, u1.y, u2.x, u2.y, upperTip.x, upperTip.y)
        target.cubicTo(notchCtrl1.x, notchCtrl1.y, notchCtrl2.x, notchCtrl2.y, notch.x, notch.y)
        target.cubicTo(notchCtrl3.x, notchCtrl3.y, notchCtrl4.x, notchCtrl4.y, lowerTip.x, lowerTip.y)
        target.cubicTo(l1.x, l1.y, l2.x, l2.y, origin.x, origin.y)
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (veinPath != null) {
        val base = toWorld(sizePx * 0.14f, 0f)
        val vTop = toWorld(sizePx * 0.78f, -halfFan * 0.46f)
        val vMid = toWorld(sizePx * 0.62f, 0f)
        val vBot = toWorld(sizePx * 0.78f, halfFan * 0.46f)
        veinPath.moveTo(base.x, base.y)
        veinPath.lineTo(vTop.x, vTop.y)
        veinPath.moveTo(base.x, base.y)
        veinPath.lineTo(vMid.x, vMid.y)
        veinPath.moveTo(base.x, base.y)
        veinPath.lineTo(vBot.x, vBot.y)
    }
}

/**
 * 昼・笹竹（ササ）：锐利微弯的修长竹叶与中脉，angleDeg = 0° 时向 +X 伸展。
 */
fun appendBambooLeaf(
    origin: Offset,
    lengthPx: Float,
    widthPx: Float,
    angleDeg: Float,
    curveSign: Float = 1f,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg * DEG_TO_RAD
    val cosA = cos(rad)
    val sinA = sin(rad)

    fun toWorld(lx: Float, ly: Float): Offset = Offset(
        x = origin.x + lx * cosA - ly * sinA,
        y = origin.y + lx * sinA + ly * cosA,
    )

    val bend = widthPx * 0.45f * curveSign
    val tip = toWorld(lengthPx, bend)
    val c1u = toWorld(lengthPx * 0.26f, -widthPx * 0.88f + bend * 0.25f)
    val c2u = toWorld(lengthPx * 0.68f, -widthPx * 0.42f + bend * 0.82f)
    val c1l = toWorld(lengthPx * 0.68f, widthPx * 0.36f + bend * 0.82f)
    val c2l = toWorld(lengthPx * 0.24f, widthPx * 0.78f + bend * 0.25f)

    fun appendContour(target: Path) {
        target.moveTo(origin.x, origin.y)
        target.cubicTo(c1u.x, c1u.y, c2u.x, c2u.y, tip.x, tip.y)
        target.cubicTo(c1l.x, c1l.y, c2l.x, c2l.y, origin.x, origin.y)
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (veinPath != null) {
        val ctrl = toWorld(lengthPx * 0.48f, bend * 0.42f)
        val end = toWorld(lengthPx * 0.86f, bend * 0.88f)
        veinPath.moveTo(origin.x, origin.y)
        veinPath.quadraticTo(ctrl.x, ctrl.y, end.x, end.y)
    }
}

/**
 * 夕・红叶（モミジ）：日式五裂掌状微缩红枫叶与掌状细脉，origin 为叶柄基部，angleDeg = 0° 时主裂片指向 +X。
 */
fun appendMapleLeaf(
    origin: Offset,
    radiusPx: Float,
    angleDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg * DEG_TO_RAD
    val cosA = cos(rad)
    val sinA = sin(rad)

    fun polar(r: Float, deg: Float): Offset {
        val a = rad + deg * DEG_TO_RAD
        return Offset(origin.x + r * cos(a), origin.y + r * sin(a))
    }

    val lobeAngles = floatArrayOf(-112f, -54f, 0f, 54f, 112f)
    val lobeLengths = floatArrayOf(0.56f, 0.84f, 1.00f, 0.84f, 0.56f)
    val valleyAngles = floatArrayOf(-82f, -26f, 26f, 82f)
    val valleyLengths = floatArrayOf(0.32f, 0.42f, 0.42f, 0.32f)

    fun appendContour(target: Path) {
        val start = Offset(
            origin.x + radiusPx * 0.08f * cosA,
            origin.y + radiusPx * 0.08f * sinA,
        )
        target.moveTo(start.x, start.y)
        for (i in lobeAngles.indices) {
            val tip = polar(radiusPx * lobeLengths[i], lobeAngles[i])
            val prevAngle = if (i == 0) -134f else valleyAngles[i - 1]
            val cIn = polar(radiusPx * lobeLengths[i] * 0.62f, (prevAngle + lobeAngles[i]) * 0.5f)
            target.quadraticTo(cIn.x, cIn.y, tip.x, tip.y)

            if (i < valleyAngles.size) {
                val valley = polar(radiusPx * valleyLengths[i], valleyAngles[i])
                val cOut = polar(radiusPx * lobeLengths[i] * 0.60f, (lobeAngles[i] + valleyAngles[i]) * 0.5f)
                target.quadraticTo(cOut.x, cOut.y, valley.x, valley.y)
            } else {
                val cEnd = polar(radiusPx * 0.36f, 134f)
                target.quadraticTo(cEnd.x, cEnd.y, start.x, start.y)
            }
        }
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (veinPath != null) {
        for (i in 1..3) {
            val tip = polar(radiusPx * lobeLengths[i] * 0.72f, lobeAngles[i])
            veinPath.moveTo(origin.x, origin.y)
            veinPath.lineTo(tip.x, tip.y)
        }
    }
}

/**
 * 夜・桔梗（キキョウ）：日式标志性五角星形花冠（尖角柔弧五瓣 + 放射细脉 + 花蕊点）。
 */
fun appendKikyoBlossom(
    center: Offset,
    radiusPx: Float,
    rotationDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
    accentDots: MutableList<Pair<Offset, Float>>? = null,
) {
    val petalCount = 5
    val step = TWO_PI / petalCount
    val baseRot = rotationDeg * DEG_TO_RAD
    val valleyRadius = radiusPx * 0.42f

    fun pt(r: Float, a: Float): Offset = Offset(center.x + r * cos(a), center.y + r * sin(a))

    fun appendStarCrown(target: Path) {
        val firstValley = pt(valleyRadius, baseRot - step * 0.5f)
        target.moveTo(firstValley.x, firstValley.y)
        for (i in 0 until petalCount) {
            val tipAngle = baseRot + i * step
            val nextValleyAngle = tipAngle + step * 0.5f
            val prevValleyAngle = tipAngle - step * 0.5f

            val tip = pt(radiusPx, tipAngle)
            val nextValley = pt(valleyRadius, nextValleyAngle)
            val bellyIn = pt(radiusPx * 0.74f, prevValleyAngle + step * 0.24f)
            val bellyOut = pt(radiusPx * 0.74f, nextValleyAngle - step * 0.24f)

            target.quadraticTo(bellyIn.x, bellyIn.y, tip.x, tip.y)
            target.quadraticTo(bellyOut.x, bellyOut.y, nextValley.x, nextValley.y)
        }
        target.close()
    }

    washPath?.let(::appendStarCrown)
    outlinePath?.let(::appendStarCrown)

    if (veinPath != null) {
        for (i in 0 until petalCount) {
            val angle = baseRot + i * step
            val s = pt(radiusPx * 0.16f, angle)
            val e = pt(radiusPx * 0.74f, angle)
            veinPath.moveTo(s.x, s.y)
            veinPath.lineTo(e.x, e.y)
        }
    }

    if (accentDots != null) {
        accentDots.add(center to radiusPx * 0.085f)
        for (i in 0 until 5) {
            val a = baseRot + i * step
            accentDots.add(pt(radiusPx * 0.22f, a) to radiusPx * 0.042f)
        }
    }
}

/**
 * 夜・桔梗气球花苞（風船蕾）：饱满圆润、尖端微收的五棱花苞配两枚细萼。
 */
fun appendKikyoBud(
    base: Offset,
    lengthPx: Float,
    angleDeg: Float,
    washPath: Path? = null,
    outlinePath: Path? = null,
    veinPath: Path? = null,
) {
    val rad = angleDeg * DEG_TO_RAD
    val cosA = cos(rad)
    val sinA = sin(rad)
    val width = lengthPx * 0.52f

    fun toWorld(lx: Float, ly: Float): Offset = Offset(
        x = base.x + lx * cosA - ly * sinA,
        y = base.y + lx * sinA + ly * cosA,
    )

    val tip = toWorld(lengthPx, 0f)
    val u1 = toWorld(lengthPx * 0.20f, -width * 0.96f)
    val u2 = toWorld(lengthPx * 0.74f, -width * 0.92f)
    val l1 = toWorld(lengthPx * 0.74f, width * 0.92f)
    val l2 = toWorld(lengthPx * 0.20f, width * 0.96f)

    fun appendContour(target: Path) {
        target.moveTo(base.x, base.y)
        target.cubicTo(u1.x, u1.y, u2.x, u2.y, tip.x, tip.y)
        target.cubicTo(l1.x, l1.y, l2.x, l2.y, base.x, base.y)
        target.close()
    }

    washPath?.let(::appendContour)
    outlinePath?.let(::appendContour)

    if (outlinePath != null) {
        val sTop = toWorld(lengthPx * 0.34f, -width * 0.62f)
        val sBot = toWorld(lengthPx * 0.34f, width * 0.62f)
        outlinePath.moveTo(base.x, base.y)
        outlinePath.lineTo(sTop.x, sTop.y)
        outlinePath.moveTo(base.x, base.y)
        outlinePath.lineTo(sBot.x, sBot.y)
    }

    if (veinPath != null) {
        val mid = toWorld(lengthPx * 0.84f, 0f)
        val start = toWorld(lengthPx * 0.16f, 0f)
        veinPath.moveTo(start.x, start.y)
        veinPath.lineTo(mid.x, mid.y)
    }
}

// endregion

// region 2. 内部共用色板、飘叶几何与大师级柔影离屏烘焙

@Immutable
internal data class HerbariumPalette(
    val timeOfDay: ReadingTimeOfDay,
    val sunbeamPrimary: Color,
    val sunbeamSecondary: Color,
    val celestialGlow: Color,
    val backlitGlow: Color,
    val moteGlowCore: Color,
    val moteGlowHalo: Color,
    val fireflyCore: Color,
    val fireflyHalo: Color,
    val veilTint: Color,
    val goboWarm: Color,
    val goboCool: Color,
    val canopyShadowCore: Color,
    val canopyShadowPenumbra: Color,
    val etchingInk: Color,
    val etchingVein: Color,
    val etchingWash: Color,
    val etchingAccentWash: Color,
    val petalPrimaryLit: Color,
    val petalPrimaryShadow: Color,
    val petalSecondaryLit: Color,
    val petalSecondaryShadow: Color,
    val petalAccentLit: Color,
    val petalAccentShadow: Color,
    val petalRimHighlight: Color,
    val petalDropShadow: Color,
    val isDarkSurface: Boolean,
)

@Composable
internal fun rememberHerbariumPalette(
    timeOfDay: ReadingTimeOfDay,
): HerbariumPalette {
    val accents = MaterialTheme.accentColors
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f

    return remember(timeOfDay, accents, colorScheme, isDark) {
        buildHerbariumPalette(
            timeOfDay = timeOfDay,
            accents = accents,
            surface = colorScheme.surface,
            surfaceBright = colorScheme.surfaceBright,
            primary = colorScheme.primary,
            primaryContainer = colorScheme.primaryContainer,
            outline = colorScheme.outline,
            onSurfaceVariant = colorScheme.onSurfaceVariant,
            isDark = isDark,
        )
    }
}

private class SeasonalToneSet(
    val sunPrimary: Color,
    val sunSecondary: Color,
    val celestialGlow: Color,
    val veilTint: Color,
    val goboWarm: Color,
    val goboCool: Color,
    val canopyBase: Color,
    val moteCore: Color,
    val moteHalo: Color,
    val etchingInkBase: Color,
    val etchingWashBase: Color,
    val etchingAccentBase: Color,
    val p1Lit: Color,
    val p1Shadow: Color,
    val p2Lit: Color,
    val p2Shadow: Color,
    val p3Lit: Color,
    val p3Shadow: Color,
)

@Suppress("LongParameterList")
private fun buildHerbariumPalette(
    timeOfDay: ReadingTimeOfDay,
    accents: ExpressiveAccentColors,
    surface: Color,
    surfaceBright: Color,
    primary: Color,
    primaryContainer: Color,
    outline: Color,
    onSurfaceVariant: Color,
    isDark: Boolean,
): HerbariumPalette {
    val coral = accents[ExpressiveAccent.Coral]
    val amber = accents[ExpressiveAccent.Amber]
    val teal = accents[ExpressiveAccent.Teal]
    val purple = accents[ExpressiveAccent.Purple]

    val tones = resolveSeasonalTones(
        timeOfDay = timeOfDay,
        coral = coral,
        amber = amber,
        teal = teal,
        purple = purple,
        surface = surface,
        surfaceBright = surfaceBright,
        primary = primary,
        primaryContainer = primaryContainer,
        outline = outline,
        onSurfaceVariant = onSurfaceVariant,
        isDark = isDark,
    )

    val amberLight = resolveLightTone(amber, isDark)
    val tealLight = resolveLightTone(teal, isDark)
    val backlitGlow = lerp(tones.celestialGlow, surfaceBright, if (isDark) 0.40f else 0.56f)
    val fireflyCore = lerp(surfaceBright, amberLight, 0.36f)
    val fireflyHalo = lerp(amberLight, tealLight, 0.16f)

    return HerbariumPalette(
        timeOfDay = timeOfDay,
        sunbeamPrimary = tones.sunPrimary,
        sunbeamSecondary = tones.sunSecondary,
        celestialGlow = tones.celestialGlow,
        backlitGlow = backlitGlow,
        moteGlowCore = tones.moteCore,
        moteGlowHalo = tones.moteHalo,
        fireflyCore = fireflyCore,
        fireflyHalo = fireflyHalo,
        veilTint = tones.veilTint,
        goboWarm = tones.goboWarm,
        goboCool = tones.goboCool,
        canopyShadowCore = tones.canopyBase.copy(alpha = if (isDark) 0.088f else 0.056f),
        canopyShadowPenumbra = tones.canopyBase.copy(alpha = if (isDark) 0.028f else 0.018f),
        etchingInk = tones.etchingInkBase.copy(alpha = if (isDark) 0.22f else 0.17f),
        etchingVein = tones.etchingInkBase.copy(alpha = if (isDark) 0.14f else 0.11f),
        etchingWash = tones.etchingWashBase.copy(alpha = if (isDark) 0.085f else 0.115f),
        etchingAccentWash = tones.etchingAccentBase.copy(alpha = if (isDark) 0.11f else 0.145f),
        petalPrimaryLit = tones.p1Lit,
        petalPrimaryShadow = tones.p1Shadow,
        petalSecondaryLit = tones.p2Lit,
        petalSecondaryShadow = tones.p2Shadow,
        petalAccentLit = tones.p3Lit,
        petalAccentShadow = tones.p3Shadow,
        petalRimHighlight = surfaceBright,
        petalDropShadow = tones.canopyBase.copy(alpha = if (isDark) 0.14f else 0.085f),
        isDarkSurface = isDark,
    )
}

private fun resolveLightTone(pair: ExpressiveAccentPair, isDark: Boolean): Color =
    if (isDark) lerp(pair.container, pair.onContainer, 0.42f) else lerp(pair.container, pair.onContainer, 0.24f)

private fun resolveWashTone(pair: ExpressiveAccentPair, isDark: Boolean): Color =
    if (isDark) lerp(pair.container, pair.onContainer, 0.28f) else pair.container

private fun resolvePetalLitTone(pair: ExpressiveAccentPair, isDark: Boolean): Color =
    if (isDark) lerp(pair.container, pair.onContainer, 0.48f) else lerp(pair.container, pair.onContainer, 0.38f)

private fun resolvePetalShadowTone(pair: ExpressiveAccentPair, surface: Color, isDark: Boolean): Color =
    if (isDark) lerp(pair.container, surface, 0.18f) else lerp(pair.container, pair.onContainer, 0.58f)

private fun resolveChromaticShadowTone(pair: ExpressiveAccentPair, onSurfaceVariant: Color, isDark: Boolean): Color =
    if (isDark) lerp(pair.container, pair.onContainer, 0.30f) else lerp(pair.onContainer, onSurfaceVariant, 0.48f)

@Suppress("LongParameterList")
private fun resolveSeasonalTones(
    timeOfDay: ReadingTimeOfDay,
    coral: ExpressiveAccentPair,
    amber: ExpressiveAccentPair,
    teal: ExpressiveAccentPair,
    purple: ExpressiveAccentPair,
    surface: Color,
    surfaceBright: Color,
    primary: Color,
    primaryContainer: Color,
    outline: Color,
    onSurfaceVariant: Color,
    isDark: Boolean,
): SeasonalToneSet {
    val coralLight = resolveLightTone(coral, isDark)
    val amberLight = resolveLightTone(amber, isDark)
    val tealLight = resolveLightTone(teal, isDark)
    val purpleLight = resolveLightTone(purple, isDark)

    val coralWash = resolveWashTone(coral, isDark)
    val amberWash = resolveWashTone(amber, isDark)
    val tealWash = resolveWashTone(teal, isDark)
    val purpleWash = resolveWashTone(purple, isDark)

    return when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> SeasonalToneSet(
            sunPrimary = amberLight,
            sunSecondary = lerp(coralLight, amberLight, 0.45f),
            celestialGlow = lerp(amberLight, coralLight, 0.26f),
            veilTint = lerp(amberLight, surfaceBright, 0.32f),
            goboWarm = amberLight,
            goboCool = coralLight,
            canopyBase = lerp(
                resolveChromaticShadowTone(amber, onSurfaceVariant, isDark),
                resolveChromaticShadowTone(teal, onSurfaceVariant, isDark),
                0.36f,
            ),
            moteCore = lerp(surfaceBright, amberLight, 0.35f),
            moteHalo = lerp(amberLight, coralLight, 0.25f),
            etchingInkBase = lerp(outline, amber.onContainer, 0.34f),
            etchingWashBase = amberWash,
            etchingAccentBase = lerp(amberWash, coralWash, 0.35f),
            p1Lit = resolvePetalLitTone(amber, isDark),
            p1Shadow = resolvePetalShadowTone(amber, surface, isDark),
            p2Lit = lerp(resolvePetalLitTone(amber, isDark), resolvePetalLitTone(coral, isDark), 0.32f),
            p2Shadow = lerp(
                resolvePetalShadowTone(amber, surface, isDark),
                resolvePetalShadowTone(coral, surface, isDark),
                0.28f,
            ),
            p3Lit = lerp(resolvePetalLitTone(amber, isDark), surfaceBright, 0.18f),
            p3Shadow = resolvePetalShadowTone(amber, surface, isDark),
        )

        ReadingTimeOfDay.Day -> SeasonalToneSet(
            sunPrimary = lerp(amberLight, primaryContainer, 0.34f),
            sunSecondary = lerp(tealLight, amberLight, 0.46f),
            celestialGlow = lerp(amberLight, surfaceBright, 0.38f),
            veilTint = lerp(amberLight, surfaceBright, 0.40f),
            goboWarm = amberLight,
            goboCool = tealLight,
            canopyBase = resolveChromaticShadowTone(teal, onSurfaceVariant, isDark),
            moteCore = lerp(surfaceBright, tealLight, 0.22f),
            moteHalo = lerp(amberLight, tealLight, 0.42f),
            etchingInkBase = lerp(outline, teal.onContainer, 0.30f),
            etchingWashBase = tealWash,
            etchingAccentBase = lerp(tealWash, amberWash, 0.25f),
            p1Lit = resolvePetalLitTone(teal, isDark),
            p1Shadow = resolvePetalShadowTone(teal, surface, isDark),
            p2Lit = lerp(resolvePetalLitTone(teal, isDark), resolvePetalLitTone(amber, isDark), 0.26f),
            p2Shadow = resolvePetalShadowTone(teal, surface, isDark),
            p3Lit = lerp(resolvePetalLitTone(teal, isDark), primaryContainer, 0.32f),
            p3Shadow = resolvePetalShadowTone(teal, surface, isDark),
        )

        ReadingTimeOfDay.Dusk -> SeasonalToneSet(
            sunPrimary = lerp(coralLight, amberLight, 0.42f),
            sunSecondary = lerp(purpleLight, coralLight, 0.55f),
            celestialGlow = lerp(coralLight, amberLight, 0.48f),
            veilTint = lerp(coralLight, amberLight, 0.50f),
            goboWarm = coralLight,
            goboCool = purpleLight,
            canopyBase = lerp(
                resolveChromaticShadowTone(coral, onSurfaceVariant, isDark),
                resolveChromaticShadowTone(purple, onSurfaceVariant, isDark),
                0.44f,
            ),
            moteCore = lerp(surfaceBright, amberLight, 0.42f),
            moteHalo = lerp(coralLight, amberLight, 0.48f),
            etchingInkBase = lerp(outline, coral.onContainer, 0.36f),
            etchingWashBase = coralWash,
            etchingAccentBase = amberWash,
            p1Lit = resolvePetalLitTone(coral, isDark),
            p1Shadow = resolvePetalShadowTone(coral, surface, isDark),
            p2Lit = lerp(resolvePetalLitTone(coral, isDark), resolvePetalLitTone(amber, isDark), 0.34f),
            p2Shadow = resolvePetalShadowTone(amber, surface, isDark),
            p3Lit = lerp(resolvePetalLitTone(coral, isDark), resolvePetalLitTone(purple, isDark), 0.24f),
            p3Shadow = resolvePetalShadowTone(coral, surface, isDark),
        )

        ReadingTimeOfDay.Night -> SeasonalToneSet(
            sunPrimary = lerp(purpleLight, primaryContainer, 0.32f),
            sunSecondary = lerp(amberLight, purpleLight, 0.58f),
            celestialGlow = lerp(purpleLight, surfaceBright, 0.28f),
            veilTint = lerp(purpleLight, surfaceBright, 0.22f),
            goboWarm = amberLight,
            goboCool = purpleLight,
            canopyBase = lerp(resolveChromaticShadowTone(purple, onSurfaceVariant, isDark), outline, 0.24f),
            moteCore = lerp(surfaceBright, purpleLight, 0.30f),
            moteHalo = purpleLight,
            etchingInkBase = lerp(outline, purple.onContainer, 0.34f),
            etchingWashBase = purpleWash,
            etchingAccentBase = lerp(purpleWash, primaryContainer, 0.35f),
            p1Lit = resolvePetalLitTone(purple, isDark),
            p1Shadow = resolvePetalShadowTone(purple, surface, isDark),
            p2Lit = lerp(resolvePetalLitTone(purple, isDark), primary, 0.24f),
            p2Shadow = resolvePetalShadowTone(purple, surface, isDark),
            p3Lit = lerp(resolvePetalLitTone(purple, isDark), resolvePetalLitTone(coral, isDark), 0.28f),
            p3Shadow = resolvePetalShadowTone(purple, surface, isDark),
        )
    }
}

internal class RasterizedPetalSprites(
    val drawOffset: Offset,
    val litBitmap: ImageBitmap,
    val shadowBitmap: ImageBitmap,
    val litGlowBitmap: ImageBitmap,
    val dropShadowBitmap: ImageBitmap?,
)

@Suppress("LongParameterList")
internal fun rasterizePetalSprites(
    density: Density,
    padPx: Float,
    petalPath: Path,
    veinPath: Path,
    litBrush: Brush,
    shadowBrush: Brush,
    backlitGlowColor: Color = Color.White,
    dropShadowColor: Color = Color.Transparent,
    rimColor: Color,
    rimStroke: Stroke,
    veinColor: Color,
    veinStroke: Stroke,
    includeDropShadow: Boolean = true,
): RasterizedPetalSprites {
    val pb = petalPath.getBounds()
    val vb = if (veinPath.isEmpty) pb else veinPath.getBounds()
    val penumbraSpread = if (includeDropShadow) 3.4f * density.density else 0f
    val totalPad = padPx + penumbraSpread
    val minX = minOf(pb.left, vb.left)
    val minY = minOf(pb.top, vb.top)
    val maxX = maxOf(pb.right, vb.right)
    val maxY = maxOf(pb.bottom, vb.bottom)

    val left = floor(minX - totalPad)
    val top = floor(minY - totalPad)
    val widthPx = ceil(maxX + totalPad - left).toInt().coerceAtLeast(1)
    val heightPx = ceil(maxY + totalPad - top).toInt().coerceAtLeast(1)
    val canvasSize = Size(widthPx.toFloat(), heightPx.toFloat())
    val drawScope = CanvasDrawScope()

    fun bake(block: DrawScope.() -> Unit): ImageBitmap {
        val bitmap = ImageBitmap(widthPx, heightPx)
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = Canvas(bitmap),
            size = canvasSize,
        ) {
            translate(left = -left, top = -top, block = block)
        }
        return bitmap
    }

    val litBitmap = bake {
        drawPath(path = petalPath, brush = litBrush)
        drawPath(path = petalPath, color = rimColor, style = rimStroke)
        drawPath(path = veinPath, color = veinColor, style = veinStroke)
    }
    val shadowBitmap = bake {
        drawPath(path = petalPath, brush = shadowBrush)
        drawPath(path = veinPath, color = veinColor, alpha = 0.55f, style = veinStroke)
    }
    // 叶片穿透光束时的透光背光贴图：轻薄透光面 + 柔亮边缘高光
    val litGlowBitmap = bake {
        drawPath(path = petalPath, color = backlitGlowColor.copy(alpha = 0.42f))
        drawPath(path = petalPath, color = backlitGlowColor.copy(alpha = 0.78f), style = rimStroke)
        drawPath(path = veinPath, color = backlitGlowColor.copy(alpha = 0.52f), style = veinStroke)
    }
    // 多环光学半影散焦投影（无任何硬边贴纸轮廓）
    val dropShadowBitmap = if (includeDropShadow && dropShadowColor.alpha > 0.001f) {
        val centerX = (minX + maxX) * 0.5f
        val centerY = (minY + maxY) * 0.5f
        val featherRadius = maxOf(maxX - minX, maxY - minY) * 0.68f + penumbraSpread
        val softMask = Brush.radialGradient(
            colorStops = arrayOf(
                0.00f to Color.White,
                0.56f to Color.White.copy(alpha = 0.78f),
                0.86f to Color.White.copy(alpha = 0.24f),
                1.00f to Color.Transparent,
            ),
            center = Offset(centerX, centerY),
            radius = featherRadius.coerceAtLeast(1f),
        )
        bake {
            val outerRingAlpha = dropShadowColor.alpha * 0.24f
            val innerRingAlpha = dropShadowColor.alpha * 0.34f
            val coreAlpha = dropShadowColor.alpha * 0.44f
            for (i in 0 until 6) {
                val a = i * (TWO_PI / 6f)
                translate(left = cos(a) * penumbraSpread, top = sin(a) * penumbraSpread) {
                    drawPath(path = petalPath, color = dropShadowColor.copy(alpha = outerRingAlpha))
                }
            }
            for (i in 0 until 4) {
                val a = i * (TWO_PI / 4f) + 0.4f
                translate(left = cos(a) * penumbraSpread * 0.48f, top = sin(a) * penumbraSpread * 0.48f) {
                    drawPath(path = petalPath, color = dropShadowColor.copy(alpha = innerRingAlpha))
                }
            }
            drawPath(path = petalPath, color = dropShadowColor.copy(alpha = coreAlpha))
            drawCircle(
                brush = softMask,
                radius = featherRadius,
                center = Offset(centerX, centerY),
                blendMode = BlendMode.DstIn,
            )
        }
    } else {
        null
    }

    return RasterizedPetalSprites(
        drawOffset = Offset(left, top),
        litBitmap = litBitmap,
        shadowBitmap = shadowBitmap,
        litGlowBitmap = litGlowBitmap,
        dropShadowBitmap = dropShadowBitmap,
    )
}

internal fun buildSeasonalDriftGeometry(
    timeOfDay: ReadingTimeOfDay,
    variantIndex: Int,
    petalPath: Path,
    veinPath: Path,
    radiusPx: Float,
) {
    petalPath.reset()
    veinPath.reset()

    when (timeOfDay) {
        ReadingTimeOfDay.Dawn -> {
            val scale = when (variantIndex) {
                0 -> 1.04f
                1 -> 0.94f
                else -> 0.88f
            }
            appendGinkgoLeaf(
                origin = Offset(-radiusPx * 0.45f, 0f),
                sizePx = radiusPx * 1.15f * scale,
                angleDeg = 0f,
                outlinePath = petalPath,
                veinPath = veinPath,
            )
        }

        ReadingTimeOfDay.Day -> {
            val widthRatio = when (variantIndex) {
                0 -> 0.28f
                1 -> 0.24f
                else -> 0.32f
            }
            val curveSign = if (variantIndex % 2 == 0) 1f else -1f
            appendBambooLeaf(
                origin = Offset(-radiusPx * 0.55f, 0f),
                lengthPx = radiusPx * 1.42f,
                widthPx = radiusPx * widthRatio,
                angleDeg = 0f,
                curveSign = curveSign,
                outlinePath = petalPath,
                veinPath = veinPath,
            )
        }

        ReadingTimeOfDay.Dusk -> {
            val scale = when (variantIndex) {
                0 -> 0.96f
                1 -> 1.06f
                else -> 0.86f
            }
            appendMapleLeaf(
                origin = Offset(-radiusPx * 0.25f, 0f),
                radiusPx = radiusPx * scale,
                angleDeg = 0f,
                outlinePath = petalPath,
                veinPath = veinPath,
            )
        }

        ReadingTimeOfDay.Night -> {
            if (variantIndex == 1) {
                appendKikyoBlossom(
                    center = Offset.Zero,
                    radiusPx = radiusPx * 0.78f,
                    rotationDeg = -18f,
                    outlinePath = petalPath,
                    veinPath = veinPath,
                )
            } else {
                val w = radiusPx * 0.46f
                val startX = -radiusPx * 0.42f
                val len = radiusPx * 1.12f
                petalPath.moveTo(startX, 0f)
                petalPath.cubicTo(startX + len * 0.26f, -w * 0.88f, startX + len * 0.70f, -w * 0.78f, startX + len, 0f)
                petalPath.cubicTo(startX + len * 0.70f, w * 0.78f, startX + len * 0.26f, w * 0.88f, startX, 0f)
                petalPath.close()

                veinPath.moveTo(startX + len * 0.14f, 0f)
                veinPath.lineTo(startX + len * 0.76f, 0f)
            }
        }
    }
}

internal fun wrapCoordinate(value: Float, span: Float): Float {
    val wrapped = value % span
    return if (wrapped < 0f) wrapped + span else wrapped
}

internal fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun appendPetalContour(
    path: Path,
    center: Offset,
    innerRadius: Float,
    outerRadius: Float,
    angleRad: Float,
    halfSpreadRad: Float,
) {
    val startX = center.x + innerRadius * cos(angleRad - halfSpreadRad * 0.44f)
    val startY = center.y + innerRadius * sin(angleRad - halfSpreadRad * 0.44f)
    val endX = center.x + innerRadius * cos(angleRad + halfSpreadRad * 0.44f)
    val endY = center.y + innerRadius * sin(angleRad + halfSpreadRad * 0.44f)

    val tipX = center.x + outerRadius * cos(angleRad)
    val tipY = center.y + outerRadius * sin(angleRad)

    val bellyRadius = innerRadius + (outerRadius - innerRadius) * 0.68f
    val c1X = center.x + bellyRadius * cos(angleRad - halfSpreadRad)
    val c1Y = center.y + bellyRadius * sin(angleRad - halfSpreadRad)
    val c2X = center.x + outerRadius * 0.96f * cos(angleRad - halfSpreadRad * 0.35f)
    val c2Y = center.y + outerRadius * 0.96f * sin(angleRad - halfSpreadRad * 0.35f)

    val c3X = center.x + outerRadius * 0.96f * cos(angleRad + halfSpreadRad * 0.35f)
    val c3Y = center.y + outerRadius * 0.96f * sin(angleRad + halfSpreadRad * 0.35f)
    val c4X = center.x + bellyRadius * cos(angleRad + halfSpreadRad)
    val c4Y = center.y + bellyRadius * sin(angleRad + halfSpreadRad)

    path.moveTo(startX, startY)
    path.cubicTo(c1X, c1Y, c2X, c2Y, tipX, tipY)
    path.cubicTo(c3X, c3Y, c4X, c4Y, endX, endY)
    path.close()
}

// endregion
