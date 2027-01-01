package com.dollchestra.aperire.ui.designsystem.kit

import android.graphics.Camera
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.setFrom
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.dollchestra.aperire.core.designsystem.R
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.graphics.Matrix as AndroidMatrix

// 60x60 矢量视口内 <group translateX="0.75" translateY="0.60"> 叠合后的真实花心枢轴比例
private const val FLOWER_PIVOT_X_RATIO = 30.25f / 60f
private const val FLOWER_PIVOT_Y_RATIO = 31.10f / 60f
private const val STAMEN_RADIUS_RATIO = 4.50f / 60f
private const val STAMEN_INK_RADIUS_RATIO = 5.10f / 60f
private const val STAMEN_CROP_RATIO = 0.30f

private const val MAX_BAKE_DIM_PX = 640f
private const val MIN_BAKE_DIM_PX = 64f
private const val LAYER_BAKE_PAD_RATIO = 0.06f
private const val SHADOW_BAKE_SCALE = 0.45f
private const val SHADOW_PENUMBRA_DP = 3.4f

// 与 BotanicalAtmosphere 28° 右上天光方向一致的投影方向向量 (-sin28°, cos28°)
private const val LIGHT_CAST_X = -0.4695f
private const val LIGHT_CAST_Y = 0.8829f

private const val BASE_REST_ANGLE_DEG = -10f
private const val MAX_TILT_X_DEG = 14f
private const val MAX_TILT_Y_DEG = 16f
private const val MAX_RELATIVE_SWAY_DEG = 9.5f
private const val BRANCH_DRIFT_X_DP = 3.2f
private const val BRANCH_DRIFT_Y_DP = 2.0f
private const val SCROLL_UPDRAFT_Y_DP = 4.2f
private const val SCROLL_PARALLAX_FACTOR = 0.11f
private const val CAMERA_BASE_DISTANCE_UNITS = 11.5f
private const val CAMERA_REFERENCE_DENSITY = 2.5f
private const val CAMERA_MIN_DISTANCE_UNITS = 10f

// region 1. 公共入口与 4 层立体风场位姿模型

/**
 * 4 层立体随风品牌花朵：
 * - 将花朵拆解为外层后瓣、中层舒展瓣、前景内冠与花蕊 4 个独立深度层，在 `drawWithCache` 内一次性离屏烘焙
 *   层次光影贴图与半分辨率多环羽化软投影；
 * - 绘制阶段零堆分配：共享 [AperireBotanicalAtmosphereState] 统一风场与节流时钟，复用单组 3D `Camera` + `Matrix`
 *   逐层施加相位滞后的 3D 俯仰/侧倾、立体高度视差与随风舒展缩放，高刷滚动无缝丝滑。
 */
@Composable
fun AperireWindFlowerEmblem(
    atmosphereState: AperireBotanicalAtmosphereState,
    modifier: Modifier = Modifier,
    scrollOffsetPx: () -> Float = { 0f },
    pressFraction: () -> Float = { 0f },
    isDark: Boolean = MaterialTheme.colorScheme.isDark,
    isNightly: Boolean = false,
) {
    val palette = rememberLayeredFlowerPalette(isDark = isDark, isNightly = isNightly)
    val isInspectionMode = LocalInspectionMode.current

    val painters = FlowerLayerPainters(
        backInk = painterResource(R.drawable.ic_aperire_flower_layer_back_ink),
        backFill = painterResource(R.drawable.ic_aperire_flower_layer_back_fill),
        midInk = painterResource(R.drawable.ic_aperire_flower_layer_mid_ink),
        midFill = painterResource(R.drawable.ic_aperire_flower_layer_mid_fill),
        midVeins = painterResource(R.drawable.ic_aperire_flower_layer_mid_veins),
        innerInk = painterResource(R.drawable.ic_aperire_flower_layer_inner_ink),
        innerFill = painterResource(R.drawable.ic_aperire_flower_layer_inner_fill),
    )

    Spacer(
        modifier = modifier.drawWithCache {
            if (size.width <= 1f || size.height <= 1f) {
                return@drawWithCache onDrawBehind {}
            }
            val scene = obtainCachedLayeredFlowerScene(
                width = size.width,
                height = size.height,
                density = density,
                palette = palette,
                painters = painters,
            )

            onDrawBehind {
                val scrollY = scrollOffsetPx()
                atmosphereState.syncFrame(scrollY = scrollY, isInspectionMode = isInspectionMode)

                val dampedScroll = scrollY.coerceAtLeast(0f)
                val press = pressFraction().coerceIn(0f, 1f)
                val branchDriftX = (atmosphereState.breezeX * BRANCH_DRIFT_X_DP +
                    atmosphereState.flutter * 0.45f) * density
                val branchDriftY = (atmosphereState.breezeY * BRANCH_DRIFT_Y_DP +
                    atmosphereState.scrollWindY * SCROLL_UPDRAFT_Y_DP) * density -
                    dampedScroll * SCROLL_PARALLAX_FACTOR
                val gustLift = (atmosphereState.gustEnvelope - 0.88f).coerceIn(-0.5f, 0.6f)
                val scrollWind = atmosphereState.scrollWindY

                for (layerIndex in scene.layers.indices) {
                    val layer = scene.layers[layerIndex]
                    val spec = layer.spec
                    val pose = scene.scratchPose
                    fillWindFlowerLayerPose(
                        out = pose,
                        spec = spec,
                        waveX = atmosphereState.sampleBreezeWave(spec.phaseLagRad),
                        waveY = atmosphereState.sampleCrossBreezeWave(spec.phaseLagRad),
                        flutter = atmosphereState.sampleFlutterWave(spec.phaseLagRad),
                        scrollWindY = scrollWind,
                        gustLift = gustLift,
                        pressFraction = press,
                        density = density,
                    )

                    val totalTx = branchDriftX + pose.parallaxX
                    val totalTy = branchDriftY + pose.parallaxY
                    val shadowLiftScale = 1f + gustLift * 0.24f - press * 0.25f
                    val shadowBaseDistPx = spec.shadowDistanceDp * density * shadowLiftScale
                    val shadowTx = totalTx + LIGHT_CAST_X * shadowBaseDistPx + pose.parallaxX * 0.35f
                    val shadowTy = totalTy + LIGHT_CAST_Y * shadowBaseDistPx + pose.parallaxY * 0.35f
                    val shadowAlpha = (layer.shadowAlpha * (1f - press * 0.18f)).coerceIn(0f, 1f)

                    drawTransformedLayerBitmap(
                        scene = scene,
                        bitmap = layer.shadowBitmap,
                        dstOffset = layer.shadowDstOffset,
                        dstSize = layer.shadowDstSize,
                        pose = pose,
                        scaleMultiplier = 1.015f,
                        translateX = shadowTx,
                        translateY = shadowTy,
                        alpha = shadowAlpha,
                    )

                    drawTransformedLayerBitmap(
                        scene = scene,
                        bitmap = layer.colorBitmap,
                        dstOffset = layer.dstOffset,
                        dstSize = layer.dstSize,
                        pose = pose,
                        scaleMultiplier = 1f,
                        translateX = totalTx,
                        translateY = totalTy,
                        alpha = 1f,
                    )
                }
            }
        },
    )
}

@Immutable
internal data class WindFlowerLayerSpec(
    val layerIndex: Int,
    val phaseLagRad: Float,
    val swayGainDeg: Float,
    val flutterGainDeg: Float,
    val scrollSwayGainDeg: Float,
    val rotXGainDeg: Float,
    val rotYGainDeg: Float,
    val zHeightDp: Float,
    val shadowDistanceDp: Float,
    val lightShadowAlpha: Float,
    val darkShadowAlpha: Float,
    val breathScaleGain: Float,
    val pressDepthCompression: Float,
)

internal val WIND_FLOWER_LAYER_SPECS = listOf(
    WindFlowerLayerSpec(
        layerIndex = 0,
        phaseLagRad = 0.00f,
        swayGainDeg = 2.5f,
        flutterGainDeg = 0.40f,
        scrollSwayGainDeg = 1.8f,
        rotXGainDeg = 3.4f,
        rotYGainDeg = 3.8f,
        zHeightDp = 0.0f,
        shadowDistanceDp = 1.4f,
        lightShadowAlpha = 0.022f,
        darkShadowAlpha = 0.065f,
        breathScaleGain = 0.005f,
        pressDepthCompression = 0.003f,
    ),
    WindFlowerLayerSpec(
        layerIndex = 1,
        phaseLagRad = 0.62f,
        swayGainDeg = 4.6f,
        flutterGainDeg = 0.85f,
        scrollSwayGainDeg = 3.2f,
        rotXGainDeg = 6.4f,
        rotYGainDeg = 7.2f,
        zHeightDp = 2.8f,
        shadowDistanceDp = 2.0f,
        lightShadowAlpha = 0.042f,
        darkShadowAlpha = 0.105f,
        breathScaleGain = 0.011f,
        pressDepthCompression = 0.008f,
    ),
    WindFlowerLayerSpec(
        layerIndex = 2,
        phaseLagRad = 1.28f,
        swayGainDeg = 6.8f,
        flutterGainDeg = 1.25f,
        scrollSwayGainDeg = 4.4f,
        rotXGainDeg = 9.8f,
        rotYGainDeg = 11.0f,
        zHeightDp = 5.6f,
        shadowDistanceDp = 2.5f,
        lightShadowAlpha = 0.052f,
        darkShadowAlpha = 0.125f,
        breathScaleGain = 0.017f,
        pressDepthCompression = 0.013f,
    ),
    WindFlowerLayerSpec(
        layerIndex = 3,
        phaseLagRad = 0.95f,
        swayGainDeg = 3.2f,
        flutterGainDeg = 0.48f,
        scrollSwayGainDeg = 2.2f,
        rotXGainDeg = 8.2f,
        rotYGainDeg = 9.2f,
        zHeightDp = 7.2f,
        shadowDistanceDp = 1.5f,
        lightShadowAlpha = 0.062f,
        darkShadowAlpha = 0.135f,
        breathScaleGain = 0.009f,
        pressDepthCompression = 0.015f,
    ),
)

internal class WindFlowerLayerPose(
    var rotXDeg: Float = 0f,
    var rotYDeg: Float = 0f,
    var rotZDeg: Float = BASE_REST_ANGLE_DEG,
    var parallaxX: Float = 0f,
    var parallaxY: Float = 0f,
    var scale: Float = 1f,
)

internal fun computeWindFlowerLayerPose(
    spec: WindFlowerLayerSpec,
    waveX: Float,
    waveY: Float,
    flutter: Float,
    scrollWindY: Float,
    gustLift: Float,
    pressFraction: Float,
    density: Float,
): WindFlowerLayerPose = WindFlowerLayerPose().also { out ->
    fillWindFlowerLayerPose(
        out = out,
        spec = spec,
        waveX = waveX,
        waveY = waveY,
        flutter = flutter,
        scrollWindY = scrollWindY,
        gustLift = gustLift,
        pressFraction = pressFraction,
        density = density,
    )
}

private fun fillWindFlowerLayerPose(
    out: WindFlowerLayerPose,
    spec: WindFlowerLayerSpec,
    waveX: Float,
    waveY: Float,
    flutter: Float,
    scrollWindY: Float,
    gustLift: Float,
    pressFraction: Float,
    density: Float,
) {
    val relativeSway = (waveX * spec.swayGainDeg +
        flutter * spec.flutterGainDeg +
        scrollWindY * spec.scrollSwayGainDeg)
        .coerceIn(-MAX_RELATIVE_SWAY_DEG, MAX_RELATIVE_SWAY_DEG)
    val rotZ = BASE_REST_ANGLE_DEG + relativeSway

    val rotX = (-(waveY * spec.rotXGainDeg +
        scrollWindY * (spec.rotXGainDeg * 0.65f) +
        flutter * (spec.flutterGainDeg * 0.9f)))
        .coerceIn(-MAX_TILT_X_DEG, MAX_TILT_X_DEG)
    val rotY = (waveX * spec.rotYGainDeg +
        flutter * (spec.flutterGainDeg * 1.1f))
        .coerceIn(-MAX_TILT_Y_DEG, MAX_TILT_Y_DEG)

    val zPx = spec.zHeightDp * density
    out.rotXDeg = rotX
    out.rotYDeg = rotY
    out.rotZDeg = rotZ
    out.parallaxX = sin(rotY * DEG_TO_RAD) * zPx + waveX * (zPx * 0.24f)
    out.parallaxY = -sin(rotX * DEG_TO_RAD) * zPx + (waveY * 0.55f + scrollWindY * 0.48f) * (zPx * 0.22f)
    out.scale = 1f + (waveY * 0.65f + gustLift * 0.75f) * spec.breathScaleGain -
        pressFraction * spec.pressDepthCompression
}

// endregion

// region 2. 层次色板与一次性离屏烘焙

@Immutable
private data class LayeredFlowerPalette(
    val isDark: Boolean,
    val backFill: Color,
    val backInk: Color,
    val midFill: Color,
    val midInk: Color,
    val innerFill: Color,
    val innerInk: Color,
    val stamenHighlight: Color,
    val stamenBody: Color,
    val stamenRimShadow: Color,
    val stamenInk: Color,
    val shadowColor: Color,
    val sunHighlight: Color,
    val coreOcclusion: Color,
)

private class FlowerLayerPainters(
    val backInk: Painter,
    val backFill: Painter,
    val midInk: Painter,
    val midFill: Painter,
    val midVeins: Painter,
    val innerInk: Painter,
    val innerFill: Painter,
)

private class PetalBakeContext(
    val drawScope: CanvasDrawScope,
    val bakeDensity: Density,
    val renderDim: Float,
    val pivotX: Float,
    val pivotY: Float,
    val fullBakeDim: Int,
    val bakeDim: Float,
    val bakePad: Float,
    val shadowBakeDim: Int,
    val shadowPenumbraPx: Float,
    val dstOffset: IntOffset,
    val dstSize: IntSize,
    val palette: LayeredFlowerPalette,
)

@Composable
private fun rememberLayeredFlowerPalette(
    isDark: Boolean,
    isNightly: Boolean,
): LayeredFlowerPalette {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val brandPair = accents[if (isNightly) ExpressiveAccent.Teal else ExpressiveAccent.Coral]
    val amberPair = accents[ExpressiveAccent.Amber]

    return remember(colorScheme, brandPair, amberPair, isDark) {
        val basePetal = if (isDark) {
            lerp(colorScheme.surfaceBright, brandPair.container, 0.44f)
        } else {
            lerp(colorScheme.surfaceBright, brandPair.container, 0.62f)
        }
        val baseStamen = if (isDark) {
            lerp(amberPair.onContainer, amberPair.container, 0.28f)
        } else {
            lerp(amberPair.onContainer, brandPair.container, 0.30f)
        }
        val baseInk = lerp(brandPair.onContainer, colorScheme.primary, 0.35f)
            .copy(alpha = if (isDark) 0.86f else 0.88f)

        LayeredFlowerPalette(
            isDark = isDark,
            backFill = if (isDark) {
                lerp(basePetal, colorScheme.surfaceContainerLow, 0.11f)
            } else {
                lerp(basePetal, brandPair.container, 0.12f)
            },
            backInk = baseInk.copy(alpha = baseInk.alpha * 0.62f),
            midFill = basePetal,
            midInk = baseInk.copy(alpha = baseInk.alpha * 0.74f),
            innerFill = if (isDark) {
                lerp(basePetal, colorScheme.surfaceBright, 0.06f)
            } else {
                lerp(basePetal, colorScheme.surfaceBright, 0.10f)
            },
            innerInk = baseInk.copy(alpha = baseInk.alpha * 0.86f),
            stamenHighlight = lerp(baseStamen, colorScheme.surfaceBright, if (isDark) 0.08f else 0.12f),
            stamenBody = baseStamen,
            stamenRimShadow = lerp(baseStamen, baseInk, 0.10f),
            stamenInk = baseInk.copy(alpha = baseInk.alpha * 0.82f),
            shadowColor = if (isDark) {
                lerp(brandPair.container, colorScheme.scrim, 0.42f)
            } else {
                lerp(brandPair.onContainer, brandPair.container, 0.30f)
            },
            sunHighlight = colorScheme.surfaceBright.copy(alpha = if (isDark) 0.035f else 0.07f),
            coreOcclusion = lerp(baseInk, brandPair.onContainer, 0.35f)
                .copy(alpha = if (isDark) 0.06f else 0.03f),
        )
    }
}

private class CachedFlowerLayer(
    val spec: WindFlowerLayerSpec,
    val colorBitmap: ImageBitmap,
    val dstOffset: IntOffset,
    val dstSize: IntSize,
    val shadowBitmap: ImageBitmap,
    val shadowDstOffset: IntOffset,
    val shadowDstSize: IntSize,
    val shadowAlpha: Float,
)

private class CachedLayeredFlowerScene(
    val pivotX: Float,
    val pivotY: Float,
    val cameraDistanceUnits: Float,
    val layers: List<CachedFlowerLayer>,
) {
    // 单帧渲染复用，规避绘制阶段每帧对象分配
    val camera: Camera = Camera()
    val androidMatrix: AndroidMatrix = AndroidMatrix()
    val composeMatrix: Matrix = Matrix()
    val scratchPose: WindFlowerLayerPose = WindFlowerLayerPose()
}

private const val FLOWER_SCENE_CACHE_LIMIT = 4

private data class FlowerSceneCacheKey(
    val widthPx: Int,
    val heightPx: Int,
    val densityBits: Int,
    val palette: LayeredFlowerPalette,
)

private val FLOWER_SCENE_CACHE_LOCK = Any()
private val FLOWER_SCENE_CACHE = object : LinkedHashMap<FlowerSceneCacheKey, CachedLayeredFlowerScene>(
    FLOWER_SCENE_CACHE_LIMIT + 1,
    0.75f,
    true,
) {
    override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<FlowerSceneCacheKey, CachedLayeredFlowerScene>?,
    ): Boolean = size > FLOWER_SCENE_CACHE_LIMIT
}

private fun obtainCachedLayeredFlowerScene(
    width: Float,
    height: Float,
    density: Float,
    palette: LayeredFlowerPalette,
    painters: FlowerLayerPainters,
): CachedLayeredFlowerScene {
    val key = FlowerSceneCacheKey(
        widthPx = width.roundToInt(),
        heightPx = height.roundToInt(),
        densityBits = density.toBits(),
        palette = palette,
    )
    synchronized(FLOWER_SCENE_CACHE_LOCK) {
        FLOWER_SCENE_CACHE[key]?.let { return it }
    }
    val built = buildCachedLayeredFlowerScene(
        width = width,
        height = height,
        density = density,
        palette = palette,
        painters = painters,
    )
    synchronized(FLOWER_SCENE_CACHE_LOCK) {
        FLOWER_SCENE_CACHE[key] = built
    }
    return built
}

private fun buildCachedLayeredFlowerScene(
    width: Float,
    height: Float,
    density: Float,
    palette: LayeredFlowerPalette,
    painters: FlowerLayerPainters,
): CachedLayeredFlowerScene {
    val renderDim = minOf(width, height)
    val originX = (width - renderDim) * 0.5f
    val originY = (height - renderDim) * 0.5f
    val pivotX = originX + renderDim * FLOWER_PIVOT_X_RATIO
    val pivotY = originY + renderDim * FLOWER_PIVOT_Y_RATIO
    val bakeDim = renderDim.coerceIn(MIN_BAKE_DIM_PX, MAX_BAKE_DIM_PX)
    val dstPad = renderDim * LAYER_BAKE_PAD_RATIO
    val fullDstOffset = IntOffset((originX - dstPad).roundToInt(), (originY - dstPad).roundToInt())
    val fullDstDim = (renderDim + dstPad * 2f).roundToInt().coerceAtLeast(1)
    val bakePad = ceil(bakeDim * LAYER_BAKE_PAD_RATIO)
    val fullBakeDim = ceil(bakeDim + bakePad * 2f).toInt().coerceAtLeast(1)

    val bakeCtx = PetalBakeContext(
        drawScope = CanvasDrawScope(),
        bakeDensity = Density(density),
        renderDim = renderDim,
        pivotX = pivotX,
        pivotY = pivotY,
        fullBakeDim = fullBakeDim,
        bakeDim = bakeDim,
        bakePad = bakePad,
        shadowBakeDim = ceil(fullBakeDim * SHADOW_BAKE_SCALE).toInt().coerceAtLeast(1),
        shadowPenumbraPx = SHADOW_PENUMBRA_DP * density * (bakeDim / renderDim) * SHADOW_BAKE_SCALE,
        dstOffset = fullDstOffset,
        dstSize = IntSize(fullDstDim, fullDstDim),
        palette = palette,
    )

    val backLayer = bakePetalLayer(
        ctx = bakeCtx,
        spec = WIND_FLOWER_LAYER_SPECS[0],
        inkPainter = painters.backInk,
        fillPainter = painters.backFill,
        veinsPainter = null,
        inkColor = palette.backInk,
        fillColor = palette.backFill,
        highlightStrength = 0.25f,
        occlusionStrength = 1.00f,
    )
    val midLayer = bakePetalLayer(
        ctx = bakeCtx,
        spec = WIND_FLOWER_LAYER_SPECS[1],
        inkPainter = painters.midInk,
        fillPainter = painters.midFill,
        veinsPainter = painters.midVeins,
        inkColor = palette.midInk,
        fillColor = palette.midFill,
        highlightStrength = 0.60f,
        occlusionStrength = 0.62f,
    )
    val innerLayer = bakePetalLayer(
        ctx = bakeCtx,
        spec = WIND_FLOWER_LAYER_SPECS[2],
        inkPainter = painters.innerInk,
        fillPainter = painters.innerFill,
        veinsPainter = null,
        inkColor = palette.innerInk,
        fillColor = palette.innerFill,
        highlightStrength = 1.00f,
        occlusionStrength = 0.30f,
    )
    val stamenLayer = bakeStamenLayer(
        ctx = bakeCtx,
        spec = WIND_FLOWER_LAYER_SPECS[3],
        density = density,
    )

    val cameraDistanceUnits = (CAMERA_BASE_DISTANCE_UNITS * (density / CAMERA_REFERENCE_DENSITY))
        .coerceAtLeast(CAMERA_MIN_DISTANCE_UNITS)

    return CachedLayeredFlowerScene(
        pivotX = pivotX,
        pivotY = pivotY,
        cameraDistanceUnits = cameraDistanceUnits,
        layers = listOf(backLayer, midLayer, innerLayer, stamenLayer),
    )
}

private fun bakePetalLayer(
    ctx: PetalBakeContext,
    spec: WindFlowerLayerSpec,
    inkPainter: Painter,
    fillPainter: Painter,
    veinsPainter: Painter?,
    inkColor: Color,
    fillColor: Color,
    highlightStrength: Float,
    occlusionStrength: Float,
): CachedFlowerLayer {
    val fullBakeDim = ctx.fullBakeDim
    val colorBitmap = ImageBitmap(fullBakeDim, fullBakeDim)
    val inkFilter = ColorFilter.tint(inkColor)
    val fillFilter = ColorFilter.tint(fillColor)
    val canvasSize = Size(fullBakeDim.toFloat(), fullBakeDim.toFloat())
    val painterSize = Size(ctx.bakeDim, ctx.bakeDim)
    val heartOffset = Offset(
        ctx.bakePad + ctx.bakeDim * FLOWER_PIVOT_X_RATIO,
        ctx.bakePad + ctx.bakeDim * FLOWER_PIVOT_Y_RATIO,
    )
    val palette = ctx.palette

    ctx.drawScope.draw(
        density = ctx.bakeDensity,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(colorBitmap),
        size = canvasSize,
    ) {
        translate(left = ctx.bakePad, top = ctx.bakePad) {
            with(inkPainter) { draw(size = painterSize, colorFilter = inkFilter) }
            with(fillPainter) { draw(size = painterSize, colorFilter = fillFilter) }
            if (veinsPainter != null) {
                with(veinsPainter) { draw(size = painterSize, colorFilter = inkFilter) }
            }
        }
        // 在一次离屏烘焙内叠加花心景深微暗与右上天光柔和受光，运行期零额外开销
        if (occlusionStrength > 0.01f) {
            val occlusionRadius = ctx.bakeDim * 0.42f
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to palette.coreOcclusion.copy(alpha = palette.coreOcclusion.alpha * occlusionStrength),
                        0.68f to palette.coreOcclusion.copy(alpha = palette.coreOcclusion.alpha * occlusionStrength * 0.35f),
                        1.0f to Color.Transparent,
                    ),
                    center = heartOffset,
                    radius = occlusionRadius,
                ),
                radius = occlusionRadius,
                center = heartOffset,
                blendMode = BlendMode.SrcAtop,
            )
        }
        if (highlightStrength > 0.01f) {
            drawRect(
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to palette.sunHighlight.copy(alpha = palette.sunHighlight.alpha * highlightStrength),
                        0.55f to Color.Transparent,
                        1.0f to Color.Transparent,
                    ),
                    start = Offset(fullBakeDim * 0.88f, fullBakeDim * 0.10f),
                    end = Offset(fullBakeDim * 0.16f, fullBakeDim * 0.86f),
                ),
                size = canvasSize,
                blendMode = BlendMode.SrcAtop,
            )
        }
    }

    val shadowBitmap = bakeSoftPenumbraShadow(ctx = ctx, silhouettePainter = inkPainter)

    return CachedFlowerLayer(
        spec = spec,
        colorBitmap = colorBitmap,
        dstOffset = ctx.dstOffset,
        dstSize = ctx.dstSize,
        shadowBitmap = shadowBitmap,
        shadowDstOffset = ctx.dstOffset,
        shadowDstSize = ctx.dstSize,
        shadowAlpha = if (palette.isDark) spec.darkShadowAlpha else spec.lightShadowAlpha,
    )
}

private fun bakeSoftPenumbraShadow(
    ctx: PetalBakeContext,
    silhouettePainter: Painter,
): ImageBitmap {
    val shadowBakeDim = ctx.shadowBakeDim
    val bitmap = ImageBitmap(shadowBakeDim, shadowBakeDim)
    val canvasSize = Size(shadowBakeDim.toFloat(), shadowBakeDim.toFloat())
    val painterDim = ctx.bakeDim * SHADOW_BAKE_SCALE
    val painterSize = Size(painterDim, painterDim)
    val padPx = ctx.bakePad * SHADOW_BAKE_SCALE
    val penumbraPx = ctx.shadowPenumbraPx
    val shadowColor = ctx.palette.shadowColor
    val outerFilter = ColorFilter.tint(shadowColor.copy(alpha = 0.22f))
    val innerFilter = ColorFilter.tint(shadowColor.copy(alpha = 0.34f))
    val coreFilter = ColorFilter.tint(shadowColor.copy(alpha = 0.44f))

    ctx.drawScope.draw(
        density = ctx.bakeDensity,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(bitmap),
        size = canvasSize,
    ) {
        for (i in 0 until 6) {
            val angle = i * (TWO_PI / 6f)
            translate(
                left = padPx + cos(angle) * penumbraPx,
                top = padPx + sin(angle) * penumbraPx,
            ) {
                with(silhouettePainter) { draw(size = painterSize, colorFilter = outerFilter) }
            }
        }
        for (i in 0 until 4) {
            val angle = i * (TWO_PI / 4f) + 0.4f
            translate(
                left = padPx + cos(angle) * penumbraPx * 0.48f,
                top = padPx + sin(angle) * penumbraPx * 0.48f,
            ) {
                with(silhouettePainter) { draw(size = painterSize, colorFilter = innerFilter) }
            }
        }
        translate(left = padPx, top = padPx) {
            with(silhouettePainter) { draw(size = painterSize, colorFilter = coreFilter) }
        }
    }
    return bitmap
}

private fun bakeStamenLayer(
    ctx: PetalBakeContext,
    spec: WindFlowerLayerSpec,
    density: Float,
): CachedFlowerLayer {
    val cropDstDim = (ctx.renderDim * STAMEN_CROP_RATIO).roundToInt().coerceAtLeast(1)
    val dstOffset = IntOffset(
        (ctx.pivotX - cropDstDim * 0.5f).roundToInt(),
        (ctx.pivotY - cropDstDim * 0.5f).roundToInt(),
    )
    val dstSize = IntSize(cropDstDim, cropDstDim)

    val cropBakeDim = ceil(ctx.bakeDim * STAMEN_CROP_RATIO).toInt().coerceAtLeast(16)
    val center = Offset(cropBakeDim * 0.5f, cropBakeDim * 0.5f)
    val fillRadius = ctx.bakeDim * STAMEN_RADIUS_RATIO
    val inkRadius = ctx.bakeDim * STAMEN_INK_RADIUS_RATIO
    val palette = ctx.palette

    val colorBitmap = ImageBitmap(cropBakeDim, cropBakeDim)
    ctx.drawScope.draw(
        density = ctx.bakeDensity,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(colorBitmap),
        size = Size(cropBakeDim.toFloat(), cropBakeDim.toFloat()),
    ) {
        drawCircle(color = palette.stamenInk, radius = inkRadius, center = center)
        val lightCenter = Offset(center.x + fillRadius * 0.24f, center.y - fillRadius * 0.26f)
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to palette.stamenHighlight,
                    0.56f to palette.stamenBody,
                    1.00f to palette.stamenRimShadow,
                ),
                center = lightCenter,
                radius = fillRadius * 1.38f,
            ),
            radius = fillRadius,
            center = center,
        )
    }

    val shadowDim = ceil(cropBakeDim * SHADOW_BAKE_SCALE).toInt().coerceAtLeast(12)
    val shadowCenter = Offset(shadowDim * 0.5f, shadowDim * 0.5f)
    val shadowRadius = inkRadius * SHADOW_BAKE_SCALE + SHADOW_PENUMBRA_DP * density * 0.45f
    val shadowBitmap = ImageBitmap(shadowDim, shadowDim)
    ctx.drawScope.draw(
        density = ctx.bakeDensity,
        layoutDirection = LayoutDirection.Ltr,
        canvas = Canvas(shadowBitmap),
        size = Size(shadowDim.toFloat(), shadowDim.toFloat()),
    ) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to palette.shadowColor,
                    0.58f to palette.shadowColor.copy(alpha = 0.72f),
                    0.85f to palette.shadowColor.copy(alpha = 0.24f),
                    1.00f to Color.Transparent,
                ),
                center = shadowCenter,
                radius = shadowRadius,
            ),
            radius = shadowRadius,
            center = shadowCenter,
        )
    }

    return CachedFlowerLayer(
        spec = spec,
        colorBitmap = colorBitmap,
        dstOffset = dstOffset,
        dstSize = dstSize,
        shadowBitmap = shadowBitmap,
        shadowDstOffset = dstOffset,
        shadowDstSize = dstSize,
        shadowAlpha = if (palette.isDark) spec.darkShadowAlpha else spec.lightShadowAlpha,
    )
}

// endregion

// region 3. 零分配 3D 透视矩阵绘制

private fun DrawScope.drawTransformedLayerBitmap(
    scene: CachedLayeredFlowerScene,
    bitmap: ImageBitmap,
    dstOffset: IntOffset,
    dstSize: IntSize,
    pose: WindFlowerLayerPose,
    scaleMultiplier: Float,
    translateX: Float,
    translateY: Float,
    alpha: Float,
) {
    val camera = scene.camera
    val androidMatrix = scene.androidMatrix
    camera.save()
    camera.setLocation(0f, 0f, -scene.cameraDistanceUnits)
    camera.rotateX(pose.rotXDeg)
    camera.rotateY(pose.rotYDeg)
    // Camera.rotateZ 为右手系逆时针，取反以对齐 Canvas 顺时针角度约定
    camera.rotateZ(-pose.rotZDeg)
    camera.getMatrix(androidMatrix)
    camera.restore()

    val finalScale = pose.scale * scaleMultiplier
    androidMatrix.preScale(finalScale, finalScale)
    androidMatrix.preTranslate(-scene.pivotX, -scene.pivotY)
    androidMatrix.postTranslate(scene.pivotX + translateX, scene.pivotY + translateY)
    scene.composeMatrix.setFrom(androidMatrix)

    withTransform({ transform(scene.composeMatrix) }) {
        drawImage(
            image = bitmap,
            dstOffset = dstOffset,
            dstSize = dstSize,
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }
}

// endregion
