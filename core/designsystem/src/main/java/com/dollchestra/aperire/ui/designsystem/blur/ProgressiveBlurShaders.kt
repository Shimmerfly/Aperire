// Ported from compose-miuix-ui/miuix (miuix-blur), Apache-2.0 License.
package com.dollchestra.aperire.ui.designsystem.blur

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader as AndroidNativeRuntimeShader
import android.os.Build
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val BLUR_RADIUS_TO_SIGMA = 0.45f
internal const val PROGRESSIVE_BLUR_MAX_TAP = 24
internal const val PROGRESSIVE_SHARP_MASK_MAX_DP = 1.2f

private const val PROGRESSIVE_CURVE_KIND_COUNT = 4
private const val PROGRESSIVE_TAP_COUNT = 6
private const val PROGRESSIVE_VARIANT_COUNT = 10
private const val CURVE_MIN = 0.05f
private const val CURVE_MAX = 20f

private val IMPLIED_BOX_VARIANCE = floatArrayOf(0f, 3.0265f, 7.5625f, 9.0f, 202.696f)
private val PROGRESSIVE_SHADER_CACHE = arrayOfNulls<String>(
    PROGRESSIVE_TAP_COUNT * PROGRESSIVE_CURVE_KIND_COUNT * PROGRESSIVE_VARIANT_COUNT * 2,
)
private val SHARP_MASK_SHADERS = arrayOfNulls<String>(2 * PROGRESSIVE_CURVE_KIND_COUNT)

internal data class ProgressiveGradientParams(
    val gradVecX: Float,
    val gradVecY: Float,
    val gradOffset: Float,
    val clampedCurve: Float,
)

internal class BlurShaderCache {
    private val shaders = HashMap<String, AndroidNativeRuntimeShader>(16)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun obtain(key: String, source: String): AndroidNativeRuntimeShader =
        shaders.getOrPut(key) {
            if (Build.MANUFACTURER.equals("vivo", ignoreCase = true)) {
                VivoRuntimeShader(source)
            } else {
                AndroidNativeRuntimeShader(source)
            }
        }

    fun clear() {
        shaders.clear()
    }
}

@Keep
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class VivoRuntimeShader(shaderString: String) : AndroidNativeRuntimeShader(shaderString) {
    // OriginOS copies shaders during forced dark rendering; keep exact OEM signatures.
    fun copyShader(): android.graphics.Shader = this

    @Suppress("UNUSED_PARAMETER")
    fun copyShader(isText: Boolean): android.graphics.Shader = this
}

internal fun backdropTextureSize(fullWidth: Float, fullHeight: Float, scale: Float): IntSize = IntSize(
    ceil(fullWidth / scale).toInt().fastCoerceAtLeast(1),
    ceil(fullHeight / scale).toInt().fastCoerceAtLeast(1),
)

internal fun backdropCoveredTexels(fullExtent: Float, scale: Float, textureExtent: Int): Int =
    floor(fullExtent / scale).toInt().fastCoerceIn(1, textureExtent)

internal fun progressiveDownscaleExp(sigma: Float): Int = when {
    sigma >= 20f -> 3
    sigma >= 10f -> 2
    sigma >= 5f -> 1
    else -> 0
}

internal fun adjustedVarianceForExp(sigmaSquared: Float, exp: Int): Float {
    val clampedExp = exp.fastCoerceIn(0, 4)
    val scale = (1 shl clampedExp).toFloat()
    return ((sigmaSquared - IMPLIED_BOX_VARIANCE[clampedExp]) / (scale * scale)).fastCoerceAtLeast(0.1f)
}

internal fun progressiveMidSharpThreshold(exp: Int): Float = when {
    exp <= 2 -> 0.60f
    exp == 3 -> 0.68f
    else -> 0.72f
}

internal fun progressiveSharpThreshold(exp: Int): Float = when (exp) {
    1 -> 0.88f
    2 -> 0.94f
    else -> 0.97f
}

internal fun progressiveMidSharpLoopRadius(radius: Float, exp: Int): Float {
    if (radius <= 0f || exp < 2) return 0f
    val effSigma = progressivePrimarySigmaAt(radius, exp, progressiveMidSharpThreshold(exp))
    val adjVar2x = adjustedVarianceForExp(effSigma * effSigma, 1)
    return (2f * sqrt(adjVar2x) - 1f).fastCoerceIn(0f, PROGRESSIVE_BLUR_MAX_TAP.toFloat())
}

internal fun progressiveSharpLoopRadius(radius: Float, exp: Int): Float {
    if (radius <= 0f || exp <= 0) return 0f
    if (exp < 2) {
        val effSigma = progressivePrimarySigmaAt(radius, exp, progressiveSharpThreshold(exp))
        return (2f * effSigma - 1f).fastCoerceIn(0f, PROGRESSIVE_BLUR_MAX_TAP.toFloat())
    }
    val midMaxR = progressiveMidSharpLoopRadius(radius, exp)
    val midThr = progressiveMidSharpThreshold(exp)
    val sharpThr = progressiveSharpThreshold(exp)
    val m = ((sharpThr - midThr) / (1f - midThr)).fastCoerceIn(0f, 1f)
    val rMidAtSharp = midMaxR * (1f - m)
    val sigma2x = if (rMidAtSharp > 0.004f) rMidAtSharp * 0.5f + 0.5f else 0f
    val effSigma = sqrt((sigma2x * 2f) * (sigma2x * 2f) + IMPLIED_BOX_VARIANCE[1])
    return (2f * effSigma - 1f).fastCoerceIn(0f, PROGRESSIVE_BLUR_MAX_TAP.toFloat())
}

private fun progressivePrimarySigmaAt(radius: Float, exp: Int, threshold: Float): Float {
    val downScale = (1 shl exp).toFloat()
    val sigma = radius * BLUR_RADIUS_TO_SIGMA
    val adjVar = adjustedVarianceForExp(sigma * sigma, exp)
    val maxRDs = (2f * sqrt(adjVar) - 1f).fastCoerceIn(0f, PROGRESSIVE_BLUR_MAX_TAP.toFloat())
    val rThrDs = maxRDs * (1f - threshold)
    val sigmaDsThr = if (rThrDs > 0.004f) rThrDs * 0.5f + 0.5f else 0f
    val impliedVar = IMPLIED_BOX_VARIANCE[exp.fastCoerceIn(0, 4)]
    return sqrt((sigmaDsThr * downScale) * (sigmaDsThr * downScale) + impliedVar)
}

internal fun computeProgressiveEdgePadding(
    compW: Float,
    compH: Float,
    reach: Float,
    gradient: ProgressiveBlur,
    outPadding: FloatArray,
) {
    if (compW <= 0f || compH <= 0f || reach <= 0f) {
        outPadding.fill(0f)
        return
    }
    val rad = gradient.angle * (PI / 180.0)
    val ax = cos(rad).toFloat()
    val ay = sin(rad).toFloat()
    val projMin = (if (ax > 0f) 0f else ax * compW) + (if (ay > 0f) 0f else ay * compH)
    val projMax = (if (ax > 0f) ax * compW else 0f) + (if (ay > 0f) ay * compH else 0f)
    val span = projMax - projMin
    val projFull = projMin + gradient.startFraction * span
    var projZero = projMin + gradient.endFraction * span
    if (abs(projZero - projFull) < 1e-3f) projZero = projFull + 1e-3f
    val invSpan = 1f / (projZero - projFull)
    val clampedCurve = gradient.curve.fastCoerceIn(CURVE_MIN, CURVE_MAX)

    var pLeft = 0f
    var pTop = 0f
    var pRight = 0f
    var pBottom = 0f
    val steps = 8
    for (iy in 0..steps) {
        val y = compH * iy / steps
        for (ix in 0..steps) {
            val x = compW * ix / steps
            val raw = ((x * ax + y * ay - projFull) * invSpan).fastCoerceIn(0f, 1f)
            val u = if (clampedCurve == 1f) raw else raw.pow(clampedCurve)
            val strength = 1f - u * u * (3f - 2f * u)
            if (strength > 0f) {
                val r = reach * strength
                if (r - x > pLeft) pLeft = r - x
                if (x + r - compW > pRight) pRight = x + r - compW
                if (r - y > pTop) pTop = r - y
                if (y + r - compH > pBottom) pBottom = y + r - compH
            }
        }
    }
    outPadding[0] = pLeft.fastCoerceIn(0f, reach)
    outPadding[1] = pTop.fastCoerceIn(0f, reach)
    outPadding[2] = pRight.fastCoerceIn(0f, reach)
    outPadding[3] = pBottom.fastCoerceIn(0f, reach)
}

internal fun progressiveSharpBandBounds(
    threshold: Float,
    compW: Float,
    compH: Float,
    gradient: ProgressiveBlur,
    margin: Float,
): Rect? {
    val rad = gradient.angle * (PI / 180.0)
    val ax = cos(rad).toFloat()
    val ay = sin(rad).toFloat()
    val projMin = (if (ax > 0f) 0f else ax * compW) + (if (ay > 0f) 0f else ay * compH)
    val projMax = (if (ax > 0f) ax * compW else 0f) + (if (ay > 0f) ay * compH else 0f)
    val span = projMax - projMin
    val projFull = projMin + gradient.startFraction * span
    var projZero = projMin + gradient.endFraction * span
    if (abs(projZero - projFull) < 1e-3f) projZero = projFull + 1e-3f

    val clamped = threshold.toDouble().coerceIn(0.0, 1.0)
    val u = (0.5 - sin(asin(1.0 - 2.0 * clamped) / 3.0)).coerceIn(0.0, 1.0)
    val rawThr = u.pow(1.0 / gradient.curve.fastCoerceIn(CURVE_MIN, CURVE_MAX)).coerceIn(0.0, 1.0).toFloat()
    val pThr = projFull + rawThr * (projZero - projFull)
    val sign = if (projZero >= projFull) 1f else -1f

    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    fun include(x: Float, y: Float) {
        if (x < minX) minX = x
        if (y < minY) minY = y
        if (x > maxX) maxX = x
        if (y > maxY) maxY = y
    }

    fun edge(x0: Float, y0: Float, x1: Float, y1: Float) {
        val d0 = (x0 * ax + y0 * ay - pThr) * sign
        val d1 = (x1 * ax + y1 * ay - pThr) * sign
        if (d0 >= 0f) include(x0, y0)
        if ((d0 < 0f) != (d1 < 0f)) {
            val t = d0 / (d0 - d1)
            include(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
        }
    }
    edge(0f, 0f, compW, 0f)
    edge(compW, 0f, compW, compH)
    edge(compW, compH, 0f, compH)
    edge(0f, compH, 0f, 0f)
    if (minX > maxX || minY > maxY) return null

    return Rect(
        (minX - margin).fastCoerceAtLeast(0f),
        (minY - margin).fastCoerceAtLeast(0f),
        (maxX + margin).fastCoerceAtMost(compW),
        (maxY + margin).fastCoerceAtMost(compH),
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun createProgressiveBlurEffect(
    radiusPx: Float,
    downScale: Float,
    adjustedVariance: Float,
    padLeft: Float,
    padTop: Float,
    padRight: Float,
    padBottom: Float,
    compW: Float,
    compH: Float,
    gradient: ProgressiveBlur,
    cache: BlurShaderCache,
    tintColor: Color = Color.Unspecified,
): RenderEffect? {
    if (radiusPx <= 0f) return null
    val grad = computeProgressiveGradient(downScale, padLeft, padTop, compW, compH, gradient)
    val paddedW = compW + padLeft + padRight
    val paddedH = compH + padTop + padBottom
    val (texW, texH) = backdropTextureSize(paddedW, paddedH, downScale)
    val maxCoordX = backdropCoveredTexels(paddedW, downScale, texW) - 0.5f
    val maxCoordY = backdropCoveredTexels(paddedH, downScale, texH) - 0.5f
    val curveKind = progressiveCurveKind(grad.clampedCurve)
    val maxRadius = (2f * sqrt(adjustedVariance) - 1f).fastCoerceIn(0f, PROGRESSIVE_BLUR_MAX_TAP.toFloat())
    if (maxRadius < 0.5f) return null

    val tap = progressiveLoopTapBound(maxRadius)
    val hasInlineTint = tintColor != Color.Unspecified && tintColor.alpha > 0f
    val hEffect = createProgressivePass(
        cache = cache,
        axis = 0,
        tap = tap,
        curveKind = curveKind,
        unpremul = false,
        tintColor = Color.Unspecified,
        maxCoordX = maxCoordX,
        maxCoordY = maxCoordY,
        maxRadius = maxRadius,
        grad = grad,
    )
    val vEffect = createProgressivePass(
        cache = cache,
        axis = 1,
        tap = tap,
        curveKind = curveKind,
        unpremul = true,
        tintColor = if (hasInlineTint) tintColor else Color.Unspecified,
        maxCoordX = maxCoordX,
        maxCoordY = maxCoordY,
        maxRadius = maxRadius,
        grad = grad,
    )
    return AndroidRenderEffect.createChainEffect(vEffect, hEffect).asComposeRenderEffect()
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun createProgressiveSharpOverlayEffect(
    maxRadius: Float,
    downScale: Float,
    threshold: Float,
    midDecay: Boolean,
    compW: Float,
    compH: Float,
    originX: Float,
    originY: Float,
    bandW: Float,
    bandH: Float,
    gradient: ProgressiveBlur,
    density: Float,
    cache: BlurShaderCache,
    tintColor: Color = Color.Unspecified,
): RenderEffect? {
    if (maxRadius < 0.5f) return null
    val rad = gradient.angle * (PI / 180.0)
    val ax = cos(rad).toFloat()
    val ay = sin(rad).toFloat()
    val projMin = (if (ax > 0f) 0f else ax * compW) + (if (ay > 0f) 0f else ay * compH)
    val projMax = (if (ax > 0f) ax * compW else 0f) + (if (ay > 0f) ay * compH else 0f)
    val span = projMax - projMin
    val projFull = projMin + gradient.startFraction * span
    var projZero = projMin + gradient.endFraction * span
    if (abs(projZero - projFull) < 1e-3f) projZero = projFull + 1e-3f
    val originProj = originX * ax + originY * ay
    val bandFull = projFull - originProj
    val bandZero = projZero - originProj
    val invSpan = 1f / (bandZero - bandFull)
    val grad = ProgressiveGradientParams(
        gradVecX = ax * invSpan * downScale,
        gradVecY = ay * invSpan * downScale,
        gradOffset = -bandFull * invSpan,
        clampedCurve = gradient.curve.fastCoerceIn(CURVE_MIN, CURVE_MAX),
    )
    val curveKind = progressiveCurveKind(grad.clampedCurve)
    val invSharpSpan = 1f / (1f - threshold)
    val effectiveTint = if (tintColor != Color.Unspecified && (1f - threshold) * tintColor.alpha >= 0.002f) {
        tintColor
    } else {
        Color.Unspecified
    }
    val hasInlineTint = effectiveTint != Color.Unspecified

    val maskThresholdPx = PROGRESSIVE_SHARP_MASK_MAX_DP * density
    if (!midDecay && downScale == 1f && maxRadius < maskThresholdPx) {
        val shaderKey = "APSM_${if (hasInlineTint) 1 else 0}_c$curveKind"
        val shader = cache.obtain(shaderKey, progressiveSharpMaskShader(curveKind, hasInlineTint)).apply {
            setFloatUniform("in_gradVec", grad.gradVecX, grad.gradVecY)
            setFloatUniform("in_gradOffset", grad.gradOffset)
            if (curveKind == 3) setFloatUniform("in_curve", grad.clampedCurve)
            setFloatUniform("in_sharpThreshold", threshold)
            setFloatUniform("in_invSharpSpan", invSharpSpan)
            if (hasInlineTint) setPremulTintUniform(effectiveTint)
        }
        return AndroidRenderEffect.createRuntimeShaderEffect(shader, "child").asComposeRenderEffect()
    }

    val tap = progressiveLoopTapBound(maxRadius)
    val hEffect = createProgressiveSharpPass(
        cache = cache,
        axis = 0,
        tap = tap,
        curveKind = curveKind,
        masked = false,
        midDecay = midDecay,
        tintColor = Color.Unspecified,
        bandW = bandW,
        bandH = bandH,
        maxRadius = maxRadius,
        grad = grad,
        threshold = threshold,
        invSharpSpan = invSharpSpan,
    )
    val vEffect = createProgressiveSharpPass(
        cache = cache,
        axis = 1,
        tap = tap,
        curveKind = curveKind,
        masked = true,
        midDecay = midDecay,
        tintColor = if (hasInlineTint) effectiveTint else Color.Unspecified,
        bandW = bandW,
        bandH = bandH,
        maxRadius = maxRadius,
        grad = grad,
        threshold = threshold,
        invSharpSpan = invSharpSpan,
    )
    return AndroidRenderEffect.createChainEffect(vEffect, hEffect).asComposeRenderEffect()
}

private fun computeProgressiveGradient(
    downScale: Float,
    padLeft: Float,
    padTop: Float,
    compW: Float,
    compH: Float,
    gradient: ProgressiveBlur,
): ProgressiveGradientParams {
    val rad = gradient.angle * (PI / 180.0)
    val ax = cos(rad).toFloat()
    val ay = sin(rad).toFloat()
    val projMin = (if (ax > 0f) 0f else ax * compW) + (if (ay > 0f) 0f else ay * compH)
    val projMax = (if (ax > 0f) ax * compW else 0f) + (if (ay > 0f) ay * compH else 0f)
    val span = projMax - projMin
    val projFullComp = projMin + gradient.startFraction * span
    val projZeroComp = projMin + gradient.endFraction * span
    val padProj = padLeft * ax + padTop * ay
    val projFull = (projFullComp + padProj) / downScale
    var projZero = (projZeroComp + padProj) / downScale
    if (abs(projZero - projFull) < 1e-3f) projZero = projFull + 1e-3f
    val invSpan = 1f / (projZero - projFull)
    return ProgressiveGradientParams(
        gradVecX = ax * invSpan,
        gradVecY = ay * invSpan,
        gradOffset = -projFull * invSpan,
        clampedCurve = gradient.curve.fastCoerceIn(CURVE_MIN, CURVE_MAX),
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createProgressivePass(
    cache: BlurShaderCache,
    axis: Int,
    tap: Int,
    curveKind: Int,
    unpremul: Boolean,
    tintColor: Color,
    maxCoordX: Float,
    maxCoordY: Float,
    maxRadius: Float,
    grad: ProgressiveGradientParams,
): AndroidRenderEffect {
    val hasTint = tintColor != Color.Unspecified
    val key = "APGL_${axis}_${if (unpremul) 1 else 0}_${if (hasTint) 1 else 0}_c${curveKind}_t$tap"
    val source = progressiveBlurShaderForTap(
        tapBound = tap,
        curveKind = curveKind,
        unpremul = unpremul,
        axis = axis,
        inlineTint = hasTint,
    )
    val shader = cache.obtain(key, source).apply {
        setFloatUniform("in_maxCoord", maxCoordX, maxCoordY)
        setFloatUniform("in_maxRadius", maxRadius)
        setFloatUniform("in_gradVec", grad.gradVecX, grad.gradVecY)
        setFloatUniform("in_gradOffset", grad.gradOffset)
        if (curveKind == 3) setFloatUniform("in_curve", grad.clampedCurve)
        if (hasTint) setPremulTintUniform(tintColor)
    }
    return AndroidRenderEffect.createRuntimeShaderEffect(shader, "child")
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createProgressiveSharpPass(
    cache: BlurShaderCache,
    axis: Int,
    tap: Int,
    curveKind: Int,
    masked: Boolean,
    midDecay: Boolean,
    tintColor: Color,
    bandW: Float,
    bandH: Float,
    maxRadius: Float,
    grad: ProgressiveGradientParams,
    threshold: Float,
    invSharpSpan: Float,
): AndroidRenderEffect {
    val hasTint = tintColor != Color.Unspecified && masked
    val mode = when {
        !masked -> 0
        midDecay && hasTint -> 4
        hasTint -> 3
        midDecay -> 2
        else -> 1
    }
    val key = "APSL_${axis}_${mode}_c${curveKind}_t$tap"
    val source = progressiveBlurShaderForTap(
        tapBound = tap,
        curveKind = curveKind,
        sharpBand = true,
        sharpMask = masked,
        midDecay = midDecay,
        unpremul = masked,
        axis = axis,
        inlineTint = hasTint,
    )
    val shader = cache.obtain(key, source).apply {
        setFloatUniform("in_maxCoord", bandW - 0.5f, bandH - 0.5f)
        setFloatUniform("in_maxRadius", maxRadius)
        setFloatUniform("in_gradVec", grad.gradVecX, grad.gradVecY)
        setFloatUniform("in_gradOffset", grad.gradOffset)
        if (curveKind == 3) setFloatUniform("in_curve", grad.clampedCurve)
        setFloatUniform("in_sharpThreshold", threshold)
        setFloatUniform("in_invSharpSpan", invSharpSpan)
        if (hasTint) setPremulTintUniform(tintColor)
    }
    return AndroidRenderEffect.createRuntimeShaderEffect(shader, "child")
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun AndroidNativeRuntimeShader.setPremulTintUniform(tintColor: Color) {
    val srgb = tintColor.convert(ColorSpaces.Srgb)
    val a = srgb.alpha
    setFloatUniform("in_tintColor", srgb.red * a, srgb.green * a, srgb.blue * a, a)
}

private fun progressiveCurveKind(curve: Float): Int = when (curve) {
    1f -> 0
    0.5f -> 1
    0.25f -> 2
    else -> 3
}

private fun progressiveLoopTapBound(maxRadius: Float): Int {
    val needed = ceil(maxRadius).toInt()
    return (((needed + 3) / 4) * 4).fastCoerceIn(4, PROGRESSIVE_BLUR_MAX_TAP)
}

private fun progressiveCurveUniform(curveKind: Int): String =
    if (curveKind == 3) "\n    uniform float in_curve;" else ""

private fun progressiveCurveExpr(curveKind: Int, varName: String): String = when (curveKind) {
    0 -> ""
    1 -> "\n        $varName = sqrt($varName);"
    2 -> "\n        $varName = sqrt(sqrt($varName));"
    else -> "\n        $varName = $varName > 0.0 ? pow($varName, in_curve) : 0.0;"
}

private fun unpremulExpr(varName: String): String =
    "($varName.a > 0.0039 && $varName.a < 0.996) ? half4($varName.rgb / $varName.a, 1.0) : $varName"

private fun inlineTintBlock(varName: String, indent: String): String = """
${indent}half rw = half(1.0 - smoothRaw);
${indent}half4 tint = half4(in_tintColor);
${indent}$varName = $varName * (half(1.0) - tint.a * rw) + tint * rw;"""

private fun progressiveBlurShaderForTap(
    tapBound: Int,
    curveKind: Int,
    sharpBand: Boolean = false,
    sharpMask: Boolean = false,
    midDecay: Boolean = false,
    unpremul: Boolean = true,
    axis: Int = 0,
    inlineTint: Boolean = false,
): String {
    val effectiveMidDecay = midDecay && sharpMask
    val effectiveUnpremul = if (sharpBand) sharpMask else unpremul
    val tapIdx = ((tapBound / 4) - 1).fastCoerceIn(0, PROGRESSIVE_TAP_COUNT - 1)
    val variant = when {
        sharpBand && effectiveMidDecay && inlineTint -> 9
        sharpBand && sharpMask && inlineTint -> 8
        inlineTint -> 5
        sharpBand && effectiveMidDecay -> 4
        sharpBand && sharpMask -> 3
        sharpBand -> 2
        effectiveUnpremul -> 1
        else -> 0
    }
    val slot = ((tapIdx * PROGRESSIVE_CURVE_KIND_COUNT + curveKind) * PROGRESSIVE_VARIANT_COUNT + variant) * 2 + (axis and 1)
    return PROGRESSIVE_SHADER_CACHE[slot] ?: buildProgressiveBlurShader(
        maxTap = tapBound,
        curveKind = curveKind,
        sharpBand = sharpBand,
        sharpMask = sharpMask,
        midDecay = effectiveMidDecay,
        unpremul = effectiveUnpremul,
        axis = axis,
        inlineTint = inlineTint,
    ).also { PROGRESSIVE_SHADER_CACHE[slot] = it }
}

private fun buildProgressiveBlurShader(
    maxTap: Int,
    curveKind: Int,
    sharpBand: Boolean,
    sharpMask: Boolean,
    midDecay: Boolean,
    unpremul: Boolean,
    axis: Int,
    inlineTint: Boolean,
): String {
    val curveUniform = progressiveCurveUniform(curveKind)
    val curveExpr = progressiveCurveExpr(curveKind, "smoothRaw")
    val sharpUniforms = if (sharpBand) "\n    uniform float in_sharpThreshold;\n    uniform float in_invSharpSpan;" else ""
    val maskSlope = if (midDecay) "1.8181818" else "1.5384615"
    val bandRamp = when {
        sharpBand && sharpMask -> """
        float m = clamp((smoothRaw - in_sharpThreshold) * in_invSharpSpan, 0.0, 1.0);
        half mw = half(clamp(m * $maskSlope, 0.0, 1.0));
        mw = mw * mw * (half(3.0) - half(2.0) * mw);
        if (mw <= half(0.004)) { return half4(0.0); }
        float radius = in_maxRadius * (1.0 - m);"""
        sharpBand -> """
        float m = clamp((smoothRaw - in_sharpThreshold) * in_invSharpSpan, 0.0, 1.0);
        float radius = in_maxRadius * (1.0 - m);"""
        else -> "\n        float radius = in_maxRadius * (1.0 - smoothRaw);"
    }
    fun coord(sign: String): String = if (axis == 0) {
        "float2(clamp(clampedXy.x $sign o, 0.5, in_maxCoord.x), clampedXy.y)"
    } else {
        "float2(clampedXy.x, clamp(clampedXy.y $sign o, 0.5, in_maxCoord.y))"
    }
    val tintUniform = if (inlineTint) "\n    uniform float4 in_tintColor;" else ""
    fun finish(varName: String, indent: String, applyTint: Boolean, applyMask: Boolean): String {
        val maskSuffix = if (applyMask) " * mw" else ""
        return when {
            applyTint ->
                "\n${indent}half4 outColor = ${unpremulExpr(varName)};${inlineTintBlock("outColor", indent)}\n${indent}return outColor$maskSuffix;"
            unpremul ->
                "\n${indent}half4 outColor = ${unpremulExpr(varName)};\n${indent}return outColor$maskSuffix;"
            else -> "\n${indent}return $varName$maskSuffix;"
        }
    }
    val earlyTint = inlineTint && !sharpBand
    val earlyReturn = if (unpremul || earlyTint) {
        "\n            half4 s = child.eval(clampedXy);${finish("s", "            ", earlyTint, false)}"
    } else {
        "\n            return child.eval(clampedXy);"
    }
    val finalReturn = finish("color", "        ", inlineTint, sharpMask)
    return """
    uniform shader child;
    uniform float2 in_maxCoord;
    uniform float in_maxRadius;
    uniform float2 in_gradVec;
    uniform float in_gradOffset;$tintUniform$curveUniform$sharpUniforms
    half4 main(float2 xy) {
        float raw = clamp(dot(xy, in_gradVec) + in_gradOffset, 0.0, 1.0);
        float smoothRaw = raw;$curveExpr
        smoothRaw = smoothRaw * smoothRaw * (3.0 - 2.0 * smoothRaw);$bandRamp
        float2 clampedXy = clamp(xy, float2(0.5), in_maxCoord);
        if (radius <= 0.004) {$earlyReturn
        }
        float sigma = radius * 0.5 + 0.5;
        float q = exp2(-0.7213475 / (sigma * sigma));
        float q2 = q * q;
        float gStep = q;
        float g = 1.0;
        float r1 = radius + 1.0;
        half4 color = child.eval(clampedXy);
        half wAcc = half(0.0);
        float a = 1.0;
        for (int j = 0; j < ${maxTap / 2}; j++) {
            half ra = half(clamp(r1 - a, 0.0, 1.0));
            if (ra <= half(0.001)) break;
            g *= gStep;
            gStep *= q2;
            half wa = ra * half(g);
            half rb = half(clamp(r1 - (a + 1.0), 0.0, 1.0));
            g *= gStep;
            gStep *= q2;
            half wb = rb * half(g);
            half wsum = wa + wb;
            float o = a + float(wb / wsum);
            color += (child.eval(${coord("+")}) + child.eval(${coord("-")})) * wsum;
            wAcc += wsum;
            a += 2.0;
        }
        color = color / (half(1.0) + half(2.0) * wAcc);$finalReturn
    }
"""
}

private fun progressiveSharpMaskShader(curveKind: Int, inlineTint: Boolean): String {
    val slot = (if (inlineTint) PROGRESSIVE_CURVE_KIND_COUNT else 0) + curveKind
    return SHARP_MASK_SHADERS[slot] ?: buildProgressiveSharpMaskShader(curveKind, inlineTint).also {
        SHARP_MASK_SHADERS[slot] = it
    }
}

private fun buildProgressiveSharpMaskShader(curveKind: Int, inlineTint: Boolean): String {
    val curveUniform = progressiveCurveUniform(curveKind)
    val curveExpr = progressiveCurveExpr(curveKind, "smoothRaw")
    val tintUniform = if (inlineTint) "\n    uniform float4 in_tintColor;" else ""
    val tintBlock = if (inlineTint) inlineTintBlock("outColor", "        ") else ""
    return """
    uniform shader child;
    uniform float2 in_gradVec;
    uniform float in_gradOffset;$curveUniform
    uniform float in_sharpThreshold;
    uniform float in_invSharpSpan;$tintUniform
    half4 main(float2 xy) {
        float raw = clamp(dot(xy, in_gradVec) + in_gradOffset, 0.0, 1.0);
        float smoothRaw = raw;$curveExpr
        smoothRaw = smoothRaw * smoothRaw * (3.0 - 2.0 * smoothRaw);
        float m = clamp((smoothRaw - in_sharpThreshold) * in_invSharpSpan, 0.0, 1.0);
        half mw = half(m);
        mw = mw * mw * (half(3.0) - half(2.0) * mw);
        if (mw <= half(0.004)) { return half4(0.0); }
        half4 s = child.eval(xy);
        half4 outColor = ${unpremulExpr("s")};$tintBlock
        return outColor * mw;
    }
"""
}
