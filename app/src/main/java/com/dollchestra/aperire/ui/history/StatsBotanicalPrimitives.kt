package com.dollchestra.aperire.ui.history

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp as lerpColor
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccentPair
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

internal const val BOTANICAL_TWO_PI = (PI * 2.0).toFloat()
internal const val BOTANICAL_HALF_PI = (PI * 0.5).toFloat()
internal const val RAD_TO_DEG = (180.0 / PI).toFloat()

internal class BotanicalDot(
    val pos: Offset,
    val radius: Float,
)

internal class BotanicalPollenMote(
    val origin: Offset,
    val drift: Offset,
    val radius: Float,
    val delay: Float,
)

internal class DewdropGeometry(
    val origin: Offset,
    val path: Path,
    val center: Offset,
    val glintPos: Offset,
    val glintRadius: Float,
)

@Immutable
internal data class BotanicalPalette(
    val surfaceBg: Color,
    val periodAccent: ExpressiveAccentPair,
    val vineDeep: Color,
    val vinePrimary: Color,
    val vinePrimaryHighlight: Color,
    val vineSecondary: Color,
    val vineRunner: Color,
    val tendril: Color,
    val leafBackUnselected: Color,
    val leafMidUnselected: Color,
    val leafFrontUnselected: Color,
    val leafBackSelected: Color,
    val leafFrontSelected: Color,
    val leafVein: Color,
    val stemUnselected: Color,
    val stemSelected: Color,
    val floretBackUnselected: Color,
    val floretMidUnselected: Color,
    val floretFrontUnselected: Color,
    val floretBackSelected: Color,
    val floretMidSelected: Color,
    val floretFrontSelected: Color,
    val floretTipTint: Color,
    val budUnselected: Color,
    val budSelected: Color,
    val berryUnselected: Color,
    val berrySelected: Color,
    val dewdropUnselected: Color,
    val dewdropSelected: Color,
    val dewHighlightUnselected: Color,
    val dewHighlightSelected: Color,
    val petalOutlineUnselected: Color,
    val petalOutlineSelected: Color,
    val creaseSelected: Color,
)

// 未选中枝瓣使用与底面插值的实色，避免多层半透明叠加产生混浊暗斑
internal fun createBotanicalPalette(
    colorScheme: ColorScheme,
    periodAccent: ExpressiveAccentPair,
): BotanicalPalette {
    val bg = colorScheme.surfaceContainer
    val accent = periodAccent.onContainer
    val accentSoft = periodAccent.container
    return BotanicalPalette(
        surfaceBg = bg,
        periodAccent = periodAccent,
        vineDeep = lerpColor(bg, colorScheme.onSurfaceVariant, 0.28f),
        vinePrimary = lerpColor(bg, colorScheme.onSurfaceVariant, 0.56f),
        vinePrimaryHighlight = colorScheme.onSurface.copy(alpha = 0.20f),
        vineSecondary = lerpColor(bg, colorScheme.onSurfaceVariant, 0.42f),
        vineRunner = lerpColor(bg, colorScheme.outline, 0.40f),
        tendril = lerpColor(bg, colorScheme.onSurfaceVariant, 0.44f),
        leafBackUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.28f),
        leafMidUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.46f),
        leafFrontUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.50f),
        leafBackSelected = lerpColor(bg, accent, 0.54f),
        leafFrontSelected = accent,
        leafVein = lerpColor(bg, colorScheme.onSurface, 0.34f),
        stemUnselected = lerpColor(bg, colorScheme.outline, 0.54f),
        stemSelected = lerpColor(bg, accent, 0.84f),
        floretBackUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.26f),
        floretMidUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.44f),
        floretFrontUnselected = lerpColor(bg, colorScheme.onSurface, 0.60f),
        floretBackSelected = lerpColor(bg, accent, 0.48f),
        floretMidSelected = accent,
        floretFrontSelected = lerpColor(accentSoft, accent, 0.34f),
        floretTipTint = accentSoft,
        budUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.44f),
        budSelected = lerpColor(bg, accent, 0.88f),
        berryUnselected = lerpColor(bg, colorScheme.onSurfaceVariant, 0.38f),
        berrySelected = accentSoft,
        dewdropUnselected = lerpColor(bg, colorScheme.onSurface, 0.66f),
        dewdropSelected = accent,
        dewHighlightUnselected = bg,
        dewHighlightSelected = bg,
        petalOutlineUnselected = bg.copy(alpha = 0.32f),
        petalOutlineSelected = bg.copy(alpha = 0.38f),
        creaseSelected = colorScheme.onSurface.copy(alpha = 0.26f),
    )
}

internal fun buildDewdropGeometry(
    origin: Offset,
    dir: Offset,
    radius: Float,
    lengthRatio: Float = 2.55f,
): DewdropGeometry {
    val uDir = dir.norm()
    val lat = uDir.perp()
    val dropLen = radius * lengthRatio
    val bellyR = origin + uDir * (dropLen * 0.65f) + lat * radius
    val bottom = origin + uDir * dropLen
    val bellyL = origin + uDir * (dropLen * 0.65f) - lat * radius
    val center = origin + uDir * (dropLen * 0.64f)
    val glintPos = origin + uDir * (dropLen * 0.56f) - lat * (radius * 0.28f)
    val path = Path().apply {
        moveTo(origin.x, origin.y)
        cubicTo(
            origin.x + uDir.x * dropLen * 0.24f + lat.x * radius * 0.18f,
            origin.y + uDir.y * dropLen * 0.24f + lat.y * radius * 0.18f,
            bellyR.x - uDir.x * dropLen * 0.18f,
            bellyR.y - uDir.y * dropLen * 0.18f,
            bellyR.x,
            bellyR.y,
        )
        cubicTo(
            bellyR.x + uDir.x * dropLen * 0.19f,
            bellyR.y + uDir.y * dropLen * 0.19f,
            bottom.x + lat.x * radius * 0.56f,
            bottom.y + lat.y * radius * 0.56f,
            bottom.x,
            bottom.y,
        )
        cubicTo(
            bottom.x - lat.x * radius * 0.56f,
            bottom.y - lat.y * radius * 0.56f,
            bellyL.x + uDir.x * dropLen * 0.19f,
            bellyL.y + uDir.y * dropLen * 0.19f,
            bellyL.x,
            bellyL.y,
        )
        cubicTo(
            bellyL.x - uDir.x * dropLen * 0.18f,
            bellyL.y - uDir.y * dropLen * 0.18f,
            origin.x + uDir.x * dropLen * 0.24f - lat.x * radius * 0.18f,
            origin.y + uDir.y * dropLen * 0.24f - lat.y * radius * 0.18f,
            origin.x,
            origin.y,
        )
        close()
    }
    return DewdropGeometry(
        origin = origin,
        path = path,
        center = center,
        glintPos = glintPos,
        glintRadius = maxOf(0.55f, radius * 0.26f),
    )
}

internal fun buildTaperedCubicStem(
    targetPath: Path,
    p0: Offset,
    p1: Offset,
    p2: Offset,
    p3: Offset,
    baseRadius: Float,
    tipRadius: Float,
    steps: Int = 14,
) {
    val pts = ArrayList<Offset>(steps + 1)
    val radii = ArrayList<Float>(steps + 1)
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        pts.add(evalCubic(p0, p1, p2, p3, t))
        radii.add(lerpFloat(baseRadius, tipRadius, t.pow(0.84f)))
    }
    traceTaperedRibbon(targetPath, pts, radii, resetPath = false)
}

internal fun traceTaperedRibbon(
    path: Path,
    points: List<Offset>,
    radii: List<Float>,
    resetPath: Boolean = true,
) {
    val n = points.size
    if (n < 2) return
    if (resetPath) path.reset()
    val leftSide = ArrayList<Offset>(n)
    val rightSide = ArrayList<Offset>(n)
    for (i in 0 until n) {
        val prev = points[maxOf(0, i - 1)]
        val next = points[minOf(n - 1, i + 1)]
        val tan = (next - prev).norm()
        val nrm = tan.perp()
        val r = radii[i]
        leftSide.add(points[i] + nrm * r)
        rightSide.add(points[i] - nrm * r)
    }

    path.moveTo(leftSide[0].x, leftSide[0].y)
    for (i in 1 until n) {
        path.lineTo(leftSide[i].x, leftSide[i].y)
    }

    val endTan = (points[n - 1] - points[n - 2]).norm()
    val endTip = points[n - 1] + endTan * (radii[n - 1] * 0.7f)
    path.quadraticTo(endTip.x, endTip.y, rightSide[n - 1].x, rightSide[n - 1].y)

    for (i in n - 2 downTo 0) {
        path.lineTo(rightSide[i].x, rightSide[i].y)
    }

    val startTan = (points[1] - points[0]).norm()
    val startCap = points[0] - startTan * (radii[0] * 0.65f)
    path.quadraticTo(startCap.x, startCap.y, leftSide[0].x, leftSide[0].y)
    path.close()
}

internal fun appendLanceolateLeaf(
    leafPath: Path,
    veinPath: Path?,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
    bend: Float,
) {
    val uDir = dir.norm()
    val uNrm = uDir.perp()
    val tip = origin + uDir * length

    val c1Out = origin + uDir * (length * 0.28f) + uNrm * (halfWidth * 1.15f + bend * 0.45f)
    val c2Out = origin + uDir * (length * 0.68f) + uNrm * (halfWidth * 0.56f + bend * 0.86f)
    val c2In = origin + uDir * (length * 0.68f) + uNrm * (-halfWidth * 0.48f + bend * 0.72f)
    val c1In = origin + uDir * (length * 0.28f) + uNrm * (-halfWidth * 0.94f + bend * 0.34f)

    leafPath.moveTo(origin.x, origin.y)
    leafPath.cubicTo(c1Out.x, c1Out.y, c2Out.x, c2Out.y, tip.x, tip.y)
    leafPath.cubicTo(c2In.x, c2In.y, c1In.x, c1In.y, origin.x, origin.y)
    leafPath.close()

    if (veinPath != null) {
        val veinMid = origin + uDir * (length * 0.44f) + uNrm * (bend * 0.46f)
        val veinEnd = origin + uDir * (length * 0.82f) + uNrm * (bend * 0.42f)
        veinPath.moveTo(origin.x, origin.y)
        veinPath.quadraticTo(veinMid.x, veinMid.y, veinEnd.x, veinEnd.y)
    }
}

internal fun appendBotanicalBud(
    target: Path,
    origin: Offset,
    dir: Offset,
    length: Float,
    halfWidth: Float,
) {
    val d = dir.norm()
    val n = d.perp()
    val tip = origin + d * length
    val left = origin + d * (length * 0.44f) + n * halfWidth
    val right = origin + d * (length * 0.44f) - n * halfWidth
    target.moveTo(origin.x, origin.y)
    target.cubicTo(
        origin.x + d.x * length * 0.16f + n.x * halfWidth * 0.86f,
        origin.y + d.y * length * 0.16f + n.y * halfWidth * 0.86f,
        left.x - d.x * length * 0.12f,
        left.y - d.y * length * 0.12f,
        left.x,
        left.y,
    )
    target.cubicTo(
        left.x + d.x * length * 0.24f,
        left.y + d.y * length * 0.24f,
        tip.x + n.x * halfWidth * 0.22f,
        tip.y + n.y * halfWidth * 0.22f,
        tip.x,
        tip.y,
    )
    target.cubicTo(
        tip.x - n.x * halfWidth * 0.22f,
        tip.y - n.y * halfWidth * 0.22f,
        right.x + d.x * length * 0.24f,
        right.y + d.y * length * 0.24f,
        right.x,
        right.y,
    )
    target.cubicTo(
        right.x - d.x * length * 0.12f,
        right.y - d.y * length * 0.12f,
        origin.x + d.x * length * 0.16f - n.x * halfWidth * 0.86f,
        origin.y + d.y * length * 0.16f - n.y * halfWidth * 0.86f,
        origin.x,
        origin.y,
    )
    target.close()
}

internal fun buildRoundedBlossomPath(
    outerRadius: Float,
    petalCount: Int = 5,
): Path {
    val step = BOTANICAL_TWO_PI / petalCount
    val halfStep = step * 0.5f
    val valleyRadius = outerRadius * 0.54f
    val shoulderOffset = halfStep * 0.62f
    val shoulderRadius = outerRadius * 0.98f
    val tipControlSpan = outerRadius * 0.30f

    return Path().apply {
        for (i in 0 until petalCount) {
            val centerAngle = -BOTANICAL_HALF_PI + i * step
            val startAngle = centerAngle - halfStep
            val endAngle = centerAngle + halfStep
            val cosC = cos(centerAngle)
            val sinC = sin(centerAngle)

            if (i == 0) {
                moveTo(cos(startAngle) * valleyRadius, sin(startAngle) * valleyRadius)
            }
            val tipX = cosC * outerRadius
            val tipY = sinC * outerRadius
            val tanX = -sinC
            val tanY = cosC

            cubicTo(
                cos(centerAngle - shoulderOffset) * shoulderRadius,
                sin(centerAngle - shoulderOffset) * shoulderRadius,
                tipX - tanX * tipControlSpan,
                tipY - tanY * tipControlSpan,
                tipX,
                tipY,
            )
            cubicTo(
                tipX + tanX * tipControlSpan,
                tipY + tanY * tipControlSpan,
                cos(centerAngle + shoulderOffset) * shoulderRadius,
                sin(centerAngle + shoulderOffset) * shoulderRadius,
                cos(endAngle) * valleyRadius,
                sin(endAngle) * valleyRadius,
            )
        }
        close()
    }
}

internal fun appendTendril(
    targetPath: Path,
    origin: Offset,
    dir: Offset,
    reach: Float,
    turns: Float,
    curlSign: Float,
    startRadius: Float,
    density: Float,
) {
    val uDir = dir.norm()
    val uNrm = uDir.perp() * curlSign

    val neckEnd = origin + uDir * (reach * 0.62f) + uNrm * (reach * 0.24f)
    val neckCtrl = origin + uDir * (reach * 0.36f) + uNrm * (-reach * 0.08f)

    val pts = ArrayList<Offset>()
    val radii = ArrayList<Float>()

    val stemSteps = 8
    for (i in 0..stemSteps) {
        val t = i.toFloat() / stemSteps
        val u = 1f - t
        pts.add(
            Offset(
                x = u * u * origin.x + 2f * u * t * neckCtrl.x + t * t * neckEnd.x,
                y = u * u * origin.y + 2f * u * t * neckCtrl.y + t * t * neckEnd.y,
            ),
        )
        radii.add(lerpFloat(startRadius, startRadius * 0.68f, t))
    }

    val entryTan = (neckEnd - neckCtrl).norm()
    val inwardNrm = entryTan.perp() * curlSign
    val r0 = reach * 0.34f
    val center = neckEnd + inwardNrm * r0
    val startAngle = atan2(neckEnd.y - center.y, neckEnd.x - center.x)

    val spiralSteps = (turns * 17f).toInt()
    val totalTheta = turns * BOTANICAL_TWO_PI * curlSign
    for (i in 1..spiralSteps) {
        val t = i.toFloat() / spiralSteps
        val r = r0 * (1f - t * 0.88f).coerceAtLeast(0f).pow(1.38f)
        val theta = startAngle + totalTheta * t
        pts.add(
            Offset(
                x = center.x + cos(theta) * r,
                y = center.y + sin(theta) * r,
            ),
        )
        radii.add(lerpFloat(startRadius * 0.68f, 0.20f * density, t.coerceAtLeast(0f).pow(0.85f)))
    }

    traceTaperedRibbon(targetPath, pts, radii, resetPath = false)
}

internal fun Offset.norm(fallback: Offset = Offset(0f, -1f)): Offset {
    val len = hypot(x, y)
    return if (len < 1e-4f) fallback else Offset(x / len, y / len)
}

internal fun Offset.perp(): Offset = Offset(-y, x)

internal fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun lerpOffset(a: Offset, b: Offset, t: Float): Offset =
    Offset(lerpFloat(a.x, b.x, t), lerpFloat(a.y, b.y, t))

internal fun botanicalHash01(seedA: Int, seedB: Int = 0, seedC: Int = 0): Float {
    var h = seedA * 374761393 + seedB * 668265263 + seedC * 2147483647
    h = (h xor (h ushr 13)) * 1274126177
    h = (h xor (h ushr 16))
    return (h.toLong() and 0xFFFFFFFFL).toFloat() / 4294967296f
}

internal fun evalCubic(p0: Offset, p1: Offset, p2: Offset, p3: Offset, t: Float): Offset {
    val u = 1f - t
    val tt = t * t
    val uu = u * u
    return Offset(
        x = uu * u * p0.x + 3f * uu * t * p1.x + 3f * u * tt * p2.x + tt * t * p3.x,
        y = uu * u * p0.y + 3f * uu * t * p1.y + 3f * u * tt * p2.y + tt * t * p3.y,
    )
}

internal fun evalCubicTangent(p0: Offset, p1: Offset, p2: Offset, p3: Offset, t: Float): Offset {
    val u = 1f - t
    val dx = 3f * u * u * (p1.x - p0.x) + 6f * u * t * (p2.x - p1.x) + 3f * t * t * (p3.x - p2.x)
    val dy = 3f * u * u * (p1.y - p0.y) + 6f * u * t * (p2.y - p1.y) + 3f * t * t * (p3.y - p2.y)
    return Offset(dx, dy).norm()
}

internal fun botanicalStage(progress: Float, start: Float, end: Float): Float {
    val span = (end - start).coerceAtLeast(1e-4f)
    return ((progress - start) / span).coerceIn(0f, 1f)
}

internal fun easeOutCubic(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

internal fun easeOutBack(t: Float, overshoot: Float = 1.75f): Float {
    val clamped = t.coerceIn(0f, 1f)
    val c = clamped - 1f
    return 1f + (overshoot + 1f) * c * c * c + overshoot * c * c
}

internal fun dampedSway(
    progress: Float,
    cycles: Float,
    decay: Float,
    maxDegrees: Float,
): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f || p >= 1f) return 0f
    return sin(p * BOTANICAL_TWO_PI * cycles) * exp(-decay * p) * (1f - p) * maxDegrees
}

internal fun DrawScope.drawBotanicalPollenMotes(
    pollen: List<BotanicalPollenMote>,
    progress: Float,
    color: Color,
) {
    for (mote in pollen) {
        val stage = botanicalStage(progress, mote.delay, mote.delay + 0.34f)
        if (stage <= 0f || stage >= 1f) continue
        val eased = easeOutCubic(stage)
        drawCircle(
            color = color.copy(alpha = sin(stage * PI.toFloat()) * 0.72f),
            radius = mote.radius,
            center = mote.origin + mote.drift * eased,
        )
    }
}

internal fun DrawScope.drawBotanicalDewdrop(
    dewdrop: DewdropGeometry,
    dewGrowth: Float,
    selectionWeight: Float,
    glowBrush: Brush,
    glowRadius: Float,
    dewdropColor: Color,
    dewHighlightColor: Color,
) {
    if (dewGrowth <= 0f) return
    val eased = easeOutBack(dewGrowth, overshoot = 1.35f).coerceAtLeast(0.01f)
    if (selectionWeight > 0.01f) {
        val glowScale = (0.65f + 0.35f * selectionWeight) * eased
        translate(left = dewdrop.center.x, top = dewdrop.center.y) {
            scale(scale = glowScale, pivot = Offset.Zero) {
                drawCircle(
                    brush = glowBrush,
                    radius = glowRadius,
                    center = Offset.Zero,
                    alpha = selectionWeight * dewGrowth.coerceIn(0f, 1f),
                )
            }
        }
    }
    scale(scale = eased, pivot = dewdrop.origin) {
        drawPath(dewdrop.path, color = dewdropColor)
        drawCircle(
            color = dewHighlightColor.copy(alpha = (0.65f + 0.25f * selectionWeight) * dewGrowth.coerceIn(0f, 1f)),
            radius = dewdrop.glintRadius,
            center = dewdrop.glintPos,
        )
    }
}
