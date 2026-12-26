package com.dollchestra.aperire.ui.reader.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.domain.reader.CurlGeometry
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import com.dollchestra.aperire.domain.reader.PageTurnMath
import kotlin.math.roundToInt

// region 1. Public Overlay Composable

@Composable
internal fun NativePageTurnOverlay(
    transition: ActivePageTurnState?,
    paperColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    contentLeftPx: Float = 0f,
    contentRightPx: Float = 0f,
) {
    // 跨翻页常驻复用 AGSL 编译产物，且仅在首次进入 Curl 时按需编译，避免每次翻页重编 SkSL。
    val curlRenderer: CurlSurfaceRenderer? = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AgslCurlRenderer() else null
    }
    val density = LocalDensity.current
    val coverShadows = remember(density) {
        with(density) { CoverShadowBrushes(nearWidth = 4.dp.toPx(), farWidth = 24.dp.toPx()) }
    }
    val fallbackCurlBrushes = remember(paperColor, isDark, density) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            with(density) { FallbackCurlBrushes(paperColor, isDark, minShadowWidthPx = 12.dp.toPx()) }
        } else {
            null
        }
    }

    if (transition == null || transition.bitmap.isRecycled) {
        curlRenderer?.releaseBitmapRef()
        return
    }

    DisposableEffect(curlRenderer) {
        onDispose { curlRenderer?.releaseBitmapRef() }
    }

    Canvas(modifier = modifier.fillMaxSize().clipToBounds()) {
        drawActivePageTurn(
            transition = transition,
            paperColor = paperColor,
            isDark = isDark,
            coverShadows = coverShadows,
            curlRenderer = curlRenderer,
            fallbackCurlBrushes = fallbackCurlBrushes,
            contentLeftPx = contentLeftPx,
            contentRightPx = contentRightPx,
        )
    }
}

private fun DrawScope.drawActivePageTurn(
    transition: ActivePageTurnState,
    paperColor: Color,
    isDark: Boolean,
    coverShadows: CoverShadowBrushes,
    curlRenderer: CurlSurfaceRenderer?,
    fallbackCurlBrushes: FallbackCurlBrushes?,
    contentLeftPx: Float,
    contentRightPx: Float,
) {
    val bitmap = transition.bitmap
    if (bitmap.isRecycled || size.width <= 1f || size.height <= 1f) return

    val imageBitmap = transition.imageBitmap
    val effectiveProgress = if (transition.isWebUnderlayReady) transition.progress else 0f
    val visualReveal = PageTurnMath.toVisualRevealFraction(
        progress = effectiveProgress,
        layerMode = transition.layerMode,
    )
    val fromRightEdge = PageTurnMath.isRightEdgeMotion(
        forward = transition.forward,
        isRtl = transition.isRtl,
        layerMode = transition.layerMode,
    )

    when (transition.animation) {
        PageTurnAnimation.Slide -> drawSlidePageTurn(
            imageBitmap = imageBitmap,
            paperColor = paperColor,
            visualReveal = visualReveal,
            fromRightEdge = fromRightEdge,
            contentLeftPx = contentLeftPx,
            contentRightPx = contentRightPx,
        )

        PageTurnAnimation.Cover -> drawCoverPageTurn(
            imageBitmap = imageBitmap,
            paperColor = paperColor,
            visualReveal = visualReveal,
            fromRightEdge = fromRightEdge,
            isDark = isDark,
            shadows = coverShadows,
            contentLeftPx = contentLeftPx,
            contentRightPx = contentRightPx,
        )

        PageTurnAnimation.Fade -> drawCrossFadePageTurn(
            imageBitmap = imageBitmap,
            visualReveal = visualReveal,
            contentLeftPx = contentLeftPx,
            contentRightPx = contentRightPx,
        )

        PageTurnAnimation.Curl -> {
            val geometry = PageTurnMath.computeCurlGeometry(
                viewportWidth = size.width,
                viewportHeight = size.height,
                visualRevealFraction = visualReveal,
                fromRightEdge = fromRightEdge,
                anchorYFraction = transition.anchorYFraction,
            )
            if (curlRenderer != null) {
                curlRenderer.draw(
                    drawScope = this,
                    bitmap = bitmap,
                    geometry = geometry,
                    paperColor = paperColor,
                    isDark = isDark,
                    contentLeftPx = contentLeftPx,
                    contentRightPx = contentRightPx,
                )
            } else if (fallbackCurlBrushes != null) {
                drawFallbackCanvasCurl(
                    imageBitmap = imageBitmap,
                    visualReveal = visualReveal,
                    fromRightEdge = fromRightEdge,
                    paperColor = paperColor,
                    brushes = fallbackCurlBrushes,
                    contentLeftPx = contentLeftPx,
                    contentRightPx = contentRightPx,
                )
            }
        }

        else -> Unit
    }
}

// endregion

// region 2. Cover & Cross-Fade Renderers

private class CoverShadowBrushes(
    val nearWidth: Float,
    val farWidth: Float,
) {
    val rightEdgeFar = Brush.horizontalGradient(
        colors = listOf(Color.Black, Color.Transparent),
        startX = 0f,
        endX = farWidth,
    )
    val rightEdgeNear = Brush.horizontalGradient(
        colors = listOf(Color.Black, Color.Transparent),
        startX = 0f,
        endX = nearWidth,
    )
    val leftEdgeFar = Brush.horizontalGradient(
        colors = listOf(Color.Transparent, Color.Black),
        startX = 0f,
        endX = farWidth,
    )
    val leftEdgeNear = Brush.horizontalGradient(
        colors = listOf(Color.Transparent, Color.Black),
        startX = 0f,
        endX = nearWidth,
    )
}

private fun DrawScope.drawPageSheet(
    imageBitmap: ImageBitmap,
    paperColor: Color,
    offsetX: Int,
    contentLeftPx: Float,
    contentRightPx: Float,
) {
    val drawW = size.width.roundToInt()
    val drawH = size.height.roundToInt()
    val clampedLeft = contentLeftPx.roundToInt().coerceIn(0, drawW)
    val clampedRight = contentRightPx.roundToInt().coerceIn(0, (drawW - clampedLeft).coerceAtLeast(0))
    val imgWidth = (drawW - clampedLeft - clampedRight).coerceAtLeast(1)
    val imgLeft = offsetX + clampedLeft
    val imgRight = imgLeft + imgWidth
    val sheetRight = offsetX + drawW

    if (imgLeft > offsetX) {
        drawRect(
            color = paperColor,
            topLeft = Offset(offsetX.toFloat(), 0f),
            size = Size((imgLeft - offsetX).toFloat(), size.height),
        )
    }
    drawImage(
        image = imageBitmap,
        dstOffset = IntOffset(imgLeft, 0),
        dstSize = IntSize(imgWidth, drawH),
    )
    if (sheetRight > imgRight) {
        drawRect(
            color = paperColor,
            topLeft = Offset(imgRight.toFloat(), 0f),
            size = Size((sheetRight - imgRight).toFloat(), size.height),
        )
    }
}

private fun DrawScope.drawSlidePageTurn(
    imageBitmap: ImageBitmap,
    paperColor: Color,
    visualReveal: Float,
    fromRightEdge: Boolean,
    contentLeftPx: Float,
    contentRightPx: Float,
) {
    val offsetX = PageTurnMath.computeCoverOffsetPx(
        visualRevealFraction = visualReveal,
        viewportWidth = size.width,
        fromRightEdge = fromRightEdge,
    )
    drawPageSheet(
        imageBitmap = imageBitmap,
        paperColor = paperColor,
        offsetX = offsetX.roundToInt(),
        contentLeftPx = contentLeftPx,
        contentRightPx = contentRightPx,
    )
}

private fun DrawScope.drawCoverPageTurn(
    imageBitmap: ImageBitmap,
    paperColor: Color,
    visualReveal: Float,
    fromRightEdge: Boolean,
    isDark: Boolean,
    shadows: CoverShadowBrushes,
    contentLeftPx: Float,
    contentRightPx: Float,
) {
    val w = size.width
    val h = size.height
    val offsetX = PageTurnMath.computeCoverOffsetPx(
        visualRevealFraction = visualReveal,
        viewportWidth = w,
        fromRightEdge = fromRightEdge,
    )
    val drawOffsetX = offsetX.roundToInt()
    val drawW = w.roundToInt()
    val edgeX = if (fromRightEdge) (drawOffsetX + drawW).toFloat() else drawOffsetX.toFloat()

    val maxScrimAlpha = if (isDark) 0.28f else 0.14f
    val scrimAlpha = (1f - visualReveal).coerceIn(0f, 1f) * maxScrimAlpha
    if (scrimAlpha > 0.002f) {
        val exposedLeft = if (fromRightEdge) edgeX.coerceIn(0f, w) else 0f
        val exposedRight = if (fromRightEdge) w else edgeX.coerceIn(0f, w)
        if (exposedRight > exposedLeft) {
            drawRect(
                color = Color.Black,
                topLeft = Offset(exposedLeft, 0f),
                size = Size(exposedRight - exposedLeft, h),
                alpha = scrimAlpha,
            )
        }
    }

    drawPageSheet(
        imageBitmap = imageBitmap,
        paperColor = paperColor,
        offsetX = drawOffsetX,
        contentLeftPx = contentLeftPx,
        contentRightPx = contentRightPx,
    )

    val edgeIntensity = ((visualReveal / 0.05f).coerceIn(0f, 1f)) * (((1f - visualReveal) / 0.08f).coerceIn(0f, 1f))
    if (edgeIntensity > 0.002f) {
        val nearAlpha = (if (isDark) 0.42f else 0.22f) * edgeIntensity
        val farAlpha = (if (isDark) 0.24f else 0.11f) * edgeIntensity

        if (fromRightEdge) {
            translate(left = edgeX) {
                drawRect(brush = shadows.rightEdgeFar, size = Size(shadows.farWidth, h), alpha = farAlpha)
                drawRect(brush = shadows.rightEdgeNear, size = Size(shadows.nearWidth, h), alpha = nearAlpha)
            }
        } else {
            translate(left = edgeX - shadows.farWidth) {
                drawRect(brush = shadows.leftEdgeFar, size = Size(shadows.farWidth, h), alpha = farAlpha)
            }
            translate(left = edgeX - shadows.nearWidth) {
                drawRect(brush = shadows.leftEdgeNear, size = Size(shadows.nearWidth, h), alpha = nearAlpha)
            }
        }
    }
}

private fun DrawScope.drawCrossFadePageTurn(
    imageBitmap: ImageBitmap,
    visualReveal: Float,
    contentLeftPx: Float,
    contentRightPx: Float,
) {
    val alpha = (1f - visualReveal).coerceIn(0f, 1f)
    if (alpha <= 0.002f) return
    val drawW = size.width.roundToInt()
    val drawH = size.height.roundToInt()
    val clampedLeft = contentLeftPx.roundToInt().coerceIn(0, drawW)
    val clampedRight = contentRightPx.roundToInt().coerceIn(0, (drawW - clampedLeft).coerceAtLeast(0))
    val imgWidth = (drawW - clampedLeft - clampedRight).coerceAtLeast(1)
    drawImage(
        image = imageBitmap,
        dstOffset = IntOffset(clampedLeft, 0),
        dstSize = IntSize(imgWidth, drawH),
        alpha = alpha,
    )
}

// endregion

// region 3. AGSL Cylindrical Page Curl Renderer (API 33+)

private interface CurlSurfaceRenderer {
    fun releaseBitmapRef()
    fun draw(
        drawScope: DrawScope,
        bitmap: Bitmap,
        geometry: CurlGeometry,
        paperColor: Color,
        isDark: Boolean,
        contentLeftPx: Float,
        contentRightPx: Float,
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AgslCurlRenderer : CurlSurfaceRenderer {
    private val runtimeShader by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(CURL_AGSL_SOURCE) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private var boundBitmap: Bitmap? = null
    private var bitmapShader: BitmapShader? = null

    override fun releaseBitmapRef() {
        if (boundBitmap != null || bitmapShader != null) {
            boundBitmap = null
            bitmapShader = null
            paint.shader = null
        }
    }

    override fun draw(
        drawScope: DrawScope,
        bitmap: Bitmap,
        geometry: CurlGeometry,
        paperColor: Color,
        isDark: Boolean,
        contentLeftPx: Float,
        contentRightPx: Float,
    ) {
        val w = drawScope.size.width
        val h = drawScope.size.height

        if (boundBitmap !== bitmap || bitmapShader == null) {
            boundBitmap = bitmap
            bitmapShader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val texShader = bitmapShader ?: return
        val contentLeft = contentLeftPx.coerceIn(0f, w)
        val contentRight = (w - contentRightPx).coerceIn(contentLeft, w)
        val contentW = (contentRight - contentLeft).coerceAtLeast(1f)
        val sx = contentW / bitmap.width.toFloat().coerceAtLeast(1f)
        val sy = h / bitmap.height.toFloat().coerceAtLeast(1f)
        shaderMatrix.setScale(sx, sy)
        shaderMatrix.postTranslate(contentLeft, 0f)
        texShader.setLocalMatrix(shaderMatrix)

        runtimeShader.setInputShader("uPageTex", texShader)
        runtimeShader.setFloatUniform("uResolution", w, h)
        runtimeShader.setFloatUniform("uContentSpanX", contentLeft, contentRight)
        runtimeShader.setFloatUniform("uFoldOrigin", geometry.foldOriginX, geometry.foldOriginY)
        runtimeShader.setFloatUniform("uFoldNormal", geometry.foldNormalX, geometry.foldNormalY)
        runtimeShader.setFloatUniform("uRadius", geometry.radius.coerceAtLeast(1f))

        val argb = paperColor.toArgb()
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        runtimeShader.setFloatUniform("uPaperColor", r, g, b, 1f)
        runtimeShader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
        runtimeShader.setFloatUniform("uShadowStrength", geometry.shadowStrength)

        paint.shader = runtimeShader
        drawScope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
        }
    }

    companion object {
        // 解析圆柱翻页着色器：无网格锯齿，统一输出 Skia 预乘 Alpha，兼容任意斜角与亮/暗色主题。
        private const val CURL_AGSL_SOURCE = """
            uniform shader uPageTex;
            uniform float2 uResolution;
            uniform float2 uContentSpanX;
            uniform float2 uFoldOrigin;
            uniform float2 uFoldNormal;
            uniform float uRadius;
            uniform float4 uPaperColor;
            uniform float uIsDark;
            uniform float uShadowStrength;

            const float PI = 3.14159265359;

            float outsideBoundsDist(float2 q) {
                float2 overLow = max(float2(0.0) - q, float2(0.0));
                float2 overHigh = max(q - uResolution, float2(0.0));
                return length(overLow + overHigh);
            }

            half4 samplePage(float2 coord) {
                if (coord.x < uContentSpanX.x || coord.x >= uContentSpanX.y) {
                    return half4(uPaperColor.rgb, 1.0);
                }
                float maxX = max(uContentSpanX.x, uContentSpanX.y - 1.0);
                float2 clamped = clamp(coord, float2(uContentSpanX.x, 0.0), float2(maxX, uResolution.y - 1.0));
                return uPageTex.eval(clamped);
            }

            half3 composeBackPaper(float2 sampleCoord, float shade, float spec) {
                half4 tex = samplePage(sampleCoord);
                // 暗色/OLED 主题下略微抬升纸背底色，保证卷曲纸脊轮廓在纯黑背景下依然立体可见。
                float3 liftedPaper = mix(uPaperColor.rgb, min(uPaperColor.rgb + float3(0.045), float3(1.0)), uIsDark);
                float bleed = mix(0.14, 0.11, uIsDark);
                float3 base = mix(liftedPaper, float3(tex.rgb), bleed);
                float3 lit = base * shade + float3(spec);
                return half3(clamp(lit, 0.0, 1.0));
            }

            half4 main(float2 fragCoord) {
                float d = dot(fragCoord - uFoldOrigin, uFoldNormal);
                float r = uRadius;
                float outerShadowWidth = r * 1.25;

                // 情况 1：折轴外侧（d > r）—— 纸已翻走，露出底层新页，叠加柔和页下投影。
                if (d > r) {
                    float dist = d - r;
                    if (dist < outerShadowWidth && uShadowStrength > 0.001) {
                        float t = dist / outerShadowWidth;
                        float maxAlpha = mix(0.28, 0.46, uIsDark);
                        float shadowA = exp(-3.5 * t) * (1.0 - t) * maxAlpha * uShadowStrength;
                        return half4(0.0, 0.0, 0.0, half(shadowA));
                    }
                    return half4(0.0);
                }

                // 情况 2：圆柱曲面上（0 <= d <= r）—— 优先渲染靠近眼睛的后半弧（纸背），越界时退回前半弧（正面）。
                if (d >= 0.0) {
                    float sinT = clamp(d / r, 0.0, 1.0);
                    float theta = asin(sinT);
                    float cosT = sqrt(max(0.0, 1.0 - sinT * sinT));

                    float arcBack = (PI - theta) * r;
                    float2 qBack = fragCoord + (arcBack - d) * uFoldNormal;
                    if (outsideBoundsDist(qBack) <= 0.5) {
                        float shade = mix(0.76, 1.0, pow(cosT, 0.42));
                        float highlightBand = exp(-pow((sinT - 0.36) / 0.24, 2.0));
                        float spec = highlightBand * mix(0.045, 0.085, uIsDark) * uShadowStrength;
                        return half4(composeBackPaper(qBack, shade, spec), 1.0);
                    }

                    float arcFront = theta * r;
                    float2 qFront = fragCoord + (arcFront - d) * uFoldNormal;
                    if (outsideBoundsDist(qFront) <= 0.5) {
                        half4 frontTex = samplePage(qFront);
                        float frontShade = mix(0.86, 1.0, pow(cosT, 0.35));
                        return half4(frontTex.rgb * half(frontShade), 1.0);
                    }

                    // 书页边角已卷离该圆柱切片：显示底层新页与柱面柔和底影。
                    float shadowA = (1.0 - sinT * 0.55) * mix(0.24, 0.42, uIsDark) * uShadowStrength;
                    return half4(0.0, 0.0, 0.0, half(shadowA));
                }

                // 情况 3：折轴内侧（d < 0）—— 先做无开方快速包络裁剪，纯正面区域直接采样返回，跳过 length/exp。
                float2 qFlat = fragCoord + (PI * r - 2.0 * d) * uFoldNormal;
                float2 flatOver = max(float2(0.0) - qFlat, float2(0.0)) + max(qFlat - uResolution, float2(0.0));
                float contactWidth = max(r * 0.35, 14.0);
                if (flatOver.x >= contactWidth || flatOver.y >= contactWidth) {
                    return half4(samplePage(fragCoord).rgb, 1.0);
                }
                float flatOut = (flatOver.x + flatOver.y <= 0.0) ? 0.0 : length(flatOver);
                if (flatOut <= 0.5) {
                    // 在 d = 0 处与圆柱后半弧 (cosT = 1.0, shade = 1.0) C1 连续衔接。
                    float foldProximity = exp(d / max(r * 0.85, 1.0));
                    float shade = mix(0.955, 1.0, foldProximity);
                    float spec = foldProximity * mix(0.018, 0.04, uIsDark) * uShadowStrength;
                    return half4(composeBackPaper(qFlat, shade, spec), 1.0);
                }

                half4 baseTex = samplePage(fragCoord);
                // 翻平纸背边缘压在正面纸张上的细腻接触阴影。
                if (flatOut < contactWidth && uShadowStrength > 0.001) {
                    float t = flatOut / contactWidth;
                    float contactA = exp(-3.8 * t) * (1.0 - t) * mix(0.20, 0.35, uIsDark) * uShadowStrength;
                    return half4(baseTex.rgb * half(1.0 - contactA), 1.0);
                }
                return half4(baseTex.rgb, 1.0);
            }
        """
    }
}

// endregion

// region 4. API 28-32 Canvas Fallback Curl Renderer (Zero Per-Frame Shader Allocation)

private class FallbackCurlBrushes(
    paperColor: Color,
    isDark: Boolean,
    val minShadowWidthPx: Float,
) {
    private val backSurface = if (isDark) {
        Color(
            red = (paperColor.red + 0.05f).coerceAtMost(1f),
            green = (paperColor.green + 0.05f).coerceAtMost(1f),
            blue = (paperColor.blue + 0.05f).coerceAtMost(1f),
            alpha = 1f,
        )
    } else {
        paperColor
    }
    private val highlight = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    private val edgeShade = Color.Black.copy(alpha = if (isDark) 0.42f else 0.18f)
    private val shadowColor = Color.Black.copy(alpha = if (isDark) 0.40f else 0.22f)

    val spineFromRight = Brush.horizontalGradient(
        colors = listOf(edgeShade, backSurface, highlight, backSurface),
        startX = 0f,
        endX = UNIT_BRUSH_SPAN,
    )
    val spineFromLeft = Brush.horizontalGradient(
        colors = listOf(backSurface, highlight, backSurface, edgeShade),
        startX = 0f,
        endX = UNIT_BRUSH_SPAN,
    )
    val shadowFromRight = Brush.horizontalGradient(
        colors = listOf(shadowColor, Color.Transparent),
        startX = 0f,
        endX = UNIT_BRUSH_SPAN,
    )
    val shadowFromLeft = Brush.horizontalGradient(
        colors = listOf(Color.Transparent, shadowColor),
        startX = 0f,
        endX = UNIT_BRUSH_SPAN,
    )

    companion object {
        const val UNIT_BRUSH_SPAN = 100f
    }
}

private fun DrawScope.drawFallbackCanvasCurl(
    imageBitmap: ImageBitmap,
    visualReveal: Float,
    fromRightEdge: Boolean,
    paperColor: Color,
    brushes: FallbackCurlBrushes,
    contentLeftPx: Float,
    contentRightPx: Float,
) {
    val w = size.width
    val h = size.height
    val reveal = visualReveal.coerceIn(0f, 1f)
    val foldX = if (fromRightEdge) w * (1f - reveal) else w * reveal
    val spineWidth = (w * 0.14f * kotlin.math.sin(reveal * Math.PI).toFloat()).coerceAtLeast(0f)

    val clipLeft = if (fromRightEdge) 0f else foldX
    val clipRight = if (fromRightEdge) foldX else w
    if (clipRight > clipLeft) {
        clipRect(left = clipLeft, top = 0f, right = clipRight, bottom = h) {
            drawPageSheet(
                imageBitmap = imageBitmap,
                paperColor = paperColor,
                offsetX = 0,
                contentLeftPx = contentLeftPx,
                contentRightPx = contentRightPx,
            )
        }
    }

    if (spineWidth > 1f) {
        val backLeft = if (fromRightEdge) (foldX - spineWidth).coerceAtLeast(0f) else foldX
        val backRight = if (fromRightEdge) foldX else (foldX + spineWidth).coerceAtMost(w)
        val backW = (backRight - backLeft).coerceAtLeast(0f)
        if (backW > 0.5f) {
            val spineScaleX = backW / FallbackCurlBrushes.UNIT_BRUSH_SPAN
            translate(left = backLeft) {
                scale(scaleX = spineScaleX, scaleY = 1f, pivot = Offset.Zero) {
                    drawRect(
                        brush = if (fromRightEdge) brushes.spineFromRight else brushes.spineFromLeft,
                        size = Size(FallbackCurlBrushes.UNIT_BRUSH_SPAN, h),
                    )
                }
            }
        }

        val shadowW = (spineWidth * 0.85f).coerceAtLeast(brushes.minShadowWidthPx)
        val shadowScaleX = shadowW / FallbackCurlBrushes.UNIT_BRUSH_SPAN
        val shadowLeft = if (fromRightEdge) foldX else foldX - shadowW
        translate(left = shadowLeft) {
            scale(scaleX = shadowScaleX, scaleY = 1f, pivot = Offset.Zero) {
                drawRect(
                    brush = if (fromRightEdge) brushes.shadowFromRight else brushes.shadowFromLeft,
                    size = Size(FallbackCurlBrushes.UNIT_BRUSH_SPAN, h),
                )
            }
        }
    }
}

// endregion
