package com.dollchestra.aperire.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveAccent
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.accentColors
import com.dollchestra.aperire.ui.designsystem.theme.bookCoverShape
import com.dollchestra.aperire.ui.designsystem.theme.canvasContainer
import com.dollchestra.aperire.ui.designsystem.theme.isDark
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// region 1. Stage Keyframes & Bookbinding Proportions

private const val MAX_STAGE_PROGRESS = 3f
private const val STEP_TRANSITION_SEGMENTS = 3
private const val BOOK_CAMERA_DISTANCE_MULTIPLIER = 16f

private val MONOGRAPH_BASE_WIDTH = 156.dp
private val MONOGRAPH_BASE_HEIGHT = 224.dp
private val RIBBON_EXTRA_HEIGHT = 36.dp
private val CHARM_RIBBON_REST_LENGTH = 10.dp
private val CHARM_FLOWER_SIZE = 20.dp
private val CHARM_HIT_TARGET_SIZE = 48.dp
private val CHARM_MAX_PULL_X = 46.dp
private val CHARM_MAX_PULL_DOWN = 48.dp
private val CHARM_HAPTIC_THRESHOLD = 22.dp
private val BOOK_MAX_SLIDE_X = 28.dp
private val BOOK_MAX_SLIDE_Y = 24.dp
private val BOOK_HAPTIC_THRESHOLD = 16.dp
// Reserves margin inside the offscreen graphicsLayer for cast shadow overflow and swaying ribbon tips.
private val MONOGRAPH_LAYER_BLEED = 16.dp
private val DEBOSS_FLOWER_SIZE = 304.dp

@Immutable
private data class PrintSpreadKeyframe(
    val foldXRatio: Float,
    val ruleYRatio: Float,
    val sunShaftCenterXRatio: Float,
    val sunShaftAngleDeg: Float,
    val debossXRatio: Float,
    val debossYRatio: Float,
    val debossRotationDeg: Float,
)

@Immutable
private data class MonographPoseKeyframe(
    val anchorXRatioInContent: Float,
    val fallbackTopOffsetDp: Float,
    val scale: Float,
    val rotationZDeg: Float,
    val rotationYDeg: Float,
    val alpha: Float,
    val scrollFollowFactor: Float,
    val companionSpread: Float,
    val ribbonSwayDeg: Float,
)

private val PRINT_SPREAD_KEYFRAMES = listOf(
    // 0: Welcome — Open Japanese folio spread (right 55% warm tinted leaf)
    PrintSpreadKeyframe(
        foldXRatio = 0.45f,
        ruleYRatio = 0.45f,
        sunShaftCenterXRatio = 0.72f,
        sunShaftAngleDeg = 26f,
        debossXRatio = 0.06f,
        debossYRatio = 0.88f,
        debossRotationDeg = -18f,
    ),
    // 1: Appearance — Fold tracks the docked bound specimen on the right
    PrintSpreadKeyframe(
        foldXRatio = 0.67f,
        ruleYRatio = 0.34f,
        sunShaftCenterXRatio = 0.82f,
        sunShaftAngleDeg = 31f,
        debossXRatio = 0.12f,
        debossYRatio = 0.92f,
        debossRotationDeg = 10f,
    ),
    // 2: CloudSync — Wide editorial margin sheet giving clean canvas to cloud cards
    PrintSpreadKeyframe(
        foldXRatio = 0.14f,
        ruleYRatio = 0.24f,
        sunShaftCenterXRatio = 0.34f,
        sunShaftAngleDeg = 36f,
        debossXRatio = 0.92f,
        debossYRatio = 0.86f,
        debossRotationDeg = 42f,
    ),
    // 3: Storage — Calm monograph archive spread
    PrintSpreadKeyframe(
        foldXRatio = 0.36f,
        ruleYRatio = 0.24f,
        sunShaftCenterXRatio = 0.76f,
        sunShaftAngleDeg = 22f,
        debossXRatio = 0.88f,
        debossYRatio = 0.90f,
        debossRotationDeg = 68f,
    ),
)

private val MONOGRAPH_KEYFRAMES = listOf(
    // 0: Welcome — Sculptural bunkobon resting on upper-right tinted spread
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.68f,
        fallbackTopOffsetDp = 186f,
        scale = 1.00f,
        rotationZDeg = -4.2f,
        rotationYDeg = -13f,
        alpha = 1.00f,
        scrollFollowFactor = 0.42f,
        companionSpread = 0f,
        ribbonSwayDeg = 3.5f,
    ),
    // 1: Appearance — Straightens and docks seamlessly into the measured specimen slot
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.85f,
        fallbackTopOffsetDp = 250f,
        scale = 0.60f,
        rotationZDeg = 2.0f,
        rotationYDeg = 0f,
        alpha = 1.00f,
        scrollFollowFactor = 1.00f,
        companionSpread = 0f,
        ribbonSwayDeg = -1.5f,
    ),
    // 2: CloudSync — Quiet thumbnail book silhouette beside chapter masthead
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.89f,
        fallbackTopOffsetDp = 114f,
        scale = 0.40f,
        rotationZDeg = 5.5f,
        rotationYDeg = 14f,
        alpha = 0.68f,
        scrollFollowFactor = 0.75f,
        companionSpread = 0f,
        ribbonSwayDeg = 5.0f,
    ),
    // 3: Storage — Stands upright on a hairline shelf with companion clothbound spines
    MonographPoseKeyframe(
        anchorXRatioInContent = 0.86f,
        fallbackTopOffsetDp = 112f,
        scale = 0.44f,
        rotationZDeg = 0f,
        rotationYDeg = 0f,
        alpha = 0.92f,
        scrollFollowFactor = 0.75f,
        companionSpread = 1f,
        ribbonSwayDeg = 0f,
    ),
)

// endregion

// region 2. Public Continuous Print Stage Layers

/**
 * 纸本对开舞台背景：
 * 1) 真实书页对开双纸色调 + 中缝凹陷暗影 + 纸面拱起高光带（Paper Crown Highlight）；
 * 2) 极克制的午后书窗单斜受光面，赋予纸面自然温润空气感；
 * 3) 印刷版心发丝线、动态交点十字套准标与四角落裁切角标；
 * 4) 极低对比度棉纸盲压花影。
 */
@Composable
internal fun OnboardingPrintSpreadBackdrop(
    stageProgress: () -> Float,
    scrollParallaxPx: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val amberPair = MaterialTheme.accentColors[ExpressiveAccent.Amber]

    val foldPaperColor = remember(colorScheme, isDark) {
        if (isDark) {
            lerp(colorScheme.canvasContainer, colorScheme.surfaceContainer, 0.66f)
        } else {
            lerp(colorScheme.canvasContainer, colorScheme.surfaceContainerLow, 0.84f)
        }
    }
    val gutterShadowColor = remember(colorScheme, isDark) {
        colorScheme.onSurface.copy(alpha = if (isDark) 0.22f else 0.068f)
    }
    val paperCrownHighlight = remember(colorScheme, isDark) {
        if (isDark) {
            Color.White.copy(alpha = 0.032f)
        } else {
            Color.White.copy(alpha = 0.42f)
        }
    }
    val warmWindowShaftColor = remember(colorScheme, amberPair, isDark) {
        lerp(colorScheme.primaryContainer, amberPair.container, 0.42f)
            .copy(alpha = if (isDark) 0.065f else 0.14f)
    }
    val hairlineColor = remember(colorScheme, isDark) {
        colorScheme.outlineVariant.copy(alpha = if (isDark) 0.28f else 0.38f)
    }
    val registrationColor = remember(colorScheme, isDark) {
        colorScheme.primary.copy(alpha = if (isDark) 0.56f else 0.48f)
    }
    val debossTint = remember(colorScheme, isDark) {
        colorScheme.onSurface.copy(alpha = if (isDark) 0.048f else 0.038f)
    }
    val hostSizePx = remember { FloatArray(2) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { measured ->
                hostSizePx[0] = measured.width.toFloat()
                hostSizePx[1] = measured.height.toFloat()
            },
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    val scroll = scrollParallaxPx()
                    val frame = samplePrintSpread(progress)

                    val foldX = size.width * frame.foldXRatio
                    val ruleY = size.height * frame.ruleYRatio - scroll * 0.10f

                    // 1. 对开次级纸面
                    drawRect(
                        color = foldPaperColor,
                        topLeft = Offset(foldX, 0f),
                        size = Size((size.width - foldX).coerceAtLeast(0f), size.height),
                    )

                    // 2. 极柔单道书窗午后斜光（无边界硬感，仅烘托纸面温润质感）
                    val shaftW = size.width * 0.44f
                    val shaftL = size.maxDimension * 1.7f
                    val shaftCenter = Offset(size.width * frame.sunShaftCenterXRatio, size.height * 0.34f)
                    rotate(degrees = frame.sunShaftAngleDeg, pivot = shaftCenter) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.48f to warmWindowShaftColor,
                                1.0f to Color.Transparent,
                                startX = shaftCenter.x - shaftW * 0.5f,
                                endX = shaftCenter.x + shaftW * 0.5f,
                            ),
                            topLeft = Offset(shaftCenter.x - shaftW * 0.5f, shaftCenter.y - shaftL * 0.5f),
                            size = Size(shaftW, shaftL),
                        )
                    }

                    // 3. 真实书页中缝凹影 + 紧邻中缝的纸面拱起受光高光（Paper Crown）
                    val gutterLeftW = 14.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to Color.Transparent,
                            1.0f to gutterShadowColor.copy(alpha = gutterShadowColor.alpha * 0.55f),
                            startX = foldX - gutterLeftW,
                            endX = foldX,
                        ),
                        topLeft = Offset(foldX - gutterLeftW, 0f),
                        size = Size(gutterLeftW, size.height),
                    )
                    val gutterRightW = 28.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to gutterShadowColor,
                            0.32f to gutterShadowColor.copy(alpha = gutterShadowColor.alpha * 0.28f),
                            0.62f to paperCrownHighlight,
                            1.0f to Color.Transparent,
                            startX = foldX,
                            endX = foldX + gutterRightW,
                        ),
                        topLeft = Offset(foldX, 0f),
                        size = Size(gutterRightW, size.height),
                    )

                    // 4. 印刷版心发丝基准线 + 动态交点十字套准标
                    val strokePx = 0.75.dp.toPx()
                    drawLine(
                        color = hairlineColor,
                        start = Offset(foldX, 0f),
                        end = Offset(foldX, size.height),
                        strokeWidth = strokePx,
                    )
                    drawLine(
                        color = hairlineColor.copy(alpha = hairlineColor.alpha * 0.85f),
                        start = Offset(0f, ruleY),
                        end = Offset(size.width, ruleY),
                        strokeWidth = strokePx,
                    )

                    val arm = 6.5.dp.toPx()
                    val ringRadius = 2.6.dp.toPx()
                    drawLine(
                        color = registrationColor,
                        start = Offset(foldX - arm, ruleY),
                        end = Offset(foldX + arm, ruleY),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = registrationColor,
                        start = Offset(foldX, ruleY - arm),
                        end = Offset(foldX, ruleY + arm),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = registrationColor,
                        radius = ringRadius,
                        center = Offset(foldX, ruleY),
                        style = Stroke(width = 0.9.dp.toPx()),
                    )

                    // 5. 版面边角极简印刷裁切角标（仅右下/左上点缀，强化独立出版物格调）
                    val margin = 16.dp.toPx()
                    val cropLen = 8.dp.toPx()
                    val cropColor = hairlineColor.copy(alpha = hairlineColor.alpha * 0.95f)
                    drawLine(
                        color = cropColor,
                        start = Offset(margin, ruleY - cropLen),
                        end = Offset(margin, ruleY),
                        strokeWidth = strokePx,
                    )
                    drawLine(
                        color = cropColor,
                        start = Offset(size.width - margin, ruleY),
                        end = Offset(size.width - margin, ruleY + cropLen),
                        strokeWidth = strokePx,
                    )
                },
        )

        // 6. 棉纸盲压花影（Blind Deboss）
        Image(
            painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
            contentDescription = null,
            colorFilter = ColorFilter.tint(debossTint),
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(DEBOSS_FLOWER_SIZE)
                .graphicsLayer {
                    val w = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 2f
                    val h = if (hostSizePx[1] > 1f) hostSizePx[1] else size.height * 3f
                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    val scroll = scrollParallaxPx().coerceAtLeast(0f)
                    val frame = samplePrintSpread(progress)
                    translationX = w * frame.debossXRatio - size.width * 0.5f
                    translationY = h * frame.debossYRatio - size.height * 0.5f - scroll * 0.08f
                    rotationZ = frame.debossRotationDeg + scroll * 0.015f
                },
        )
    }
}

/**
 * 全流程唯一共享的精装实体文库本主角。
 * [appearanceSlotCenterInStage] 由 Step 1 样张展台实测上报，确保跨页飞行后像素级严丝合缝落位。
 */
@Composable
internal fun OnboardingSharedMonograph(
    stageProgress: () -> Float,
    scrollForStepPx: (Int) -> Float,
    tapNudgeDeg: () -> Float,
    appearanceSlotCenterYInStage: () -> Float?,
    skeuomorphicCover: Boolean,
    topSystemInset: Dp,
    modifier: Modifier = Modifier,
    onCharmImpulse: (Float) -> Unit = {},
) {
    val density = LocalDensity.current
    val maxContentWidthPx = with(density) { AdaptiveBreakpoints.EditorialContentMaxWidth.toPx() }
    val topInsetPx = with(density) { topSystemInset.toPx() }
    val hostSizePx = remember { FloatArray(2) }
    val totalLayerWidth = MONOGRAPH_BASE_WIDTH + MONOGRAPH_LAYER_BLEED * 2
    val totalLayerHeight = MONOGRAPH_BASE_HEIGHT + RIBBON_EXTRA_HEIGHT + MONOGRAPH_LAYER_BLEED * 2

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { measured ->
                hostSizePx[0] = measured.width.toFloat()
                hostSizePx[1] = measured.height.toFloat()
            },
    ) {
        // Step 3 终章：微缩书架托板线 + 两册带烫印横线的精装伴随书脊
        val storageScrollPx = { scrollForStepPx(MONOGRAPH_KEYFRAMES.lastIndex) }
        MonographShelfRule(
            stageProgress = stageProgress,
            scrollParallaxPx = storageScrollPx,
            hostSizePx = hostSizePx,
            maxContentWidthPx = maxContentWidthPx,
            topInsetPx = topInsetPx,
            modifier = Modifier.align(Alignment.TopStart),
        )
        MonographCompanionSpine(
            index = 2,
            stageProgress = stageProgress,
            scrollParallaxPx = storageScrollPx,
            hostSizePx = hostSizePx,
            maxContentWidthPx = maxContentWidthPx,
            topInsetPx = topInsetPx,
            skeuomorphicCover = skeuomorphicCover,
            modifier = Modifier.align(Alignment.TopStart),
        )
        MonographCompanionSpine(
            index = 1,
            stageProgress = stageProgress,
            scrollParallaxPx = storageScrollPx,
            hostSizePx = hostSizePx,
            maxContentWidthPx = maxContentWidthPx,
            topInsetPx = topInsetPx,
            skeuomorphicCover = skeuomorphicCover,
            modifier = Modifier.align(Alignment.TopStart),
        )

        // 主角精装实体文库本（含垂坠燕尾丝带书签、浮起日式书腰、双层立体影）
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(width = totalLayerWidth, height = totalLayerHeight)
                .graphicsLayer {
                    val hostW = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 2.5f
                    val contentW = hostW.coerceAtMost(maxContentWidthPx)
                    val contentStartX = (hostW - contentW) * 0.5f

                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    val pose = sampleMonographPose(
                        progress = progress,
                        contentStartX = contentStartX,
                        contentWidth = contentW,
                        topInsetPx = topInsetPx,
                        density = this.density,
                        measuredAppearanceSlotY = appearanceSlotCenterYInStage(),
                        scrollForStepPx = scrollForStepPx,
                    )

                    val localFrac = progress - progress.toInt().coerceAtMost(STEP_TRANSITION_SEGMENTS - 1)
                    val arcSin = sin(localFrac * PI.toFloat())
                    val arcLiftPx = -(arcSin * arcSin) * 16.dp.toPx()

                    // 视觉中心与缩放/旋转锚点均以书本本体（不含下方丝带与外圈出血）为基准
                    val bleedPx = MONOGRAPH_LAYER_BLEED.toPx()
                    val bookVisualCenterOffsetY = bleedPx + MONOGRAPH_BASE_HEIGHT.toPx() * 0.5f
                    compositingStrategy = if (pose.alpha < 0.99f) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                    transformOrigin = TransformOrigin(
                        pivotFractionX = 0.5f,
                        pivotFractionY = bookVisualCenterOffsetY / size.height,
                    )
                    cameraDistance = BOOK_CAMERA_DISTANCE_MULTIPLIER * this.density
                    translationX = pose.centerX - size.width * 0.5f
                    translationY = pose.centerY - bookVisualCenterOffsetY + arcLiftPx
                    scaleX = pose.scale
                    scaleY = pose.scale
                    rotationZ = pose.rotationZDeg
                    rotationY = pose.rotationYDeg + tapNudgeDeg()
                    alpha = pose.alpha
                },
        ) {
            PhysicalMonographBook(
                skeuomorphic = skeuomorphicCover,
                ribbonSwayProvider = {
                    val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                    sampleRibbonSway(progress) + tapNudgeDeg() * 0.45f
                },
                charmInteractiveProvider = { stageProgress() < 1.5f },
                onCharmImpulse = onCharmImpulse,
                modifier = Modifier.padding(MONOGRAPH_LAYER_BLEED),
            )
        }
    }
}

// endregion

// region 3. Luxury Bookbinding Craft (Ribbon, Obi, Cloth, Spine & Shelf)

@Immutable
private data class MonographBookPalette(
    val clothTop: Color,
    val clothBottom: Color,
    val foilInk: Color,
    val obiSurface: Color,
    val pageBlockBase: Color,
    val pageEdgeLine: Color,
    val coverBorder: Color,
    val frameColor: Color,
    val debossFlowerAlpha: Float,
    val ribbonColor: Color,
    val spineDark: Color,
    val spineLight: Color,
    val castShadowColor: Color,
    val contactShadowColor: Color,
)

@Composable
private fun rememberMonographBookPalette(isDark: Boolean): MonographBookPalette {
    val colorScheme = MaterialTheme.colorScheme
    val coralPair = MaterialTheme.accentColors[ExpressiveAccent.Coral]
    val foilInk = lerp(colorScheme.onPrimaryContainer, colorScheme.primary, 0.28f)
    return if (isDark) {
        val clothTop = lerp(colorScheme.surfaceContainerHighest, colorScheme.primaryContainer, 0.52f)
        MonographBookPalette(
            clothTop = clothTop,
            clothBottom = lerp(clothTop, colorScheme.primary, 0.22f),
            foilInk = foilInk,
            obiSurface = lerp(colorScheme.surfaceContainerLow, colorScheme.surfaceBright, 0.05f),
            pageBlockBase = lerp(colorScheme.surfaceContainerHigh, Color.White, 0.10f),
            pageEdgeLine = colorScheme.outlineVariant.copy(alpha = 0.28f),
            coverBorder = colorScheme.outlineVariant.copy(alpha = 0.36f),
            frameColor = foilInk.copy(alpha = 0.28f),
            debossFlowerAlpha = 0.09f,
            ribbonColor = lerp(colorScheme.primaryContainer, coralPair.container, 0.36f),
            spineDark = colorScheme.scrim.copy(alpha = 0.42f),
            spineLight = Color.White.copy(alpha = 0.14f),
            castShadowColor = colorScheme.scrim.copy(alpha = 0.44f),
            contactShadowColor = colorScheme.scrim.copy(alpha = 0.56f),
        )
    } else {
        val clothTop = lerp(colorScheme.surfaceContainerHighest, colorScheme.primaryContainer, 0.64f)
        MonographBookPalette(
            clothTop = clothTop,
            clothBottom = lerp(clothTop, colorScheme.primary, 0.16f),
            foilInk = foilInk,
            obiSurface = colorScheme.surfaceContainerLowest,
            pageBlockBase = lerp(colorScheme.surfaceContainerLowest, colorScheme.surfaceContainerHigh, 0.30f),
            pageEdgeLine = colorScheme.outlineVariant.copy(alpha = 0.46f),
            coverBorder = colorScheme.outlineVariant.copy(alpha = 0.32f),
            frameColor = foilInk.copy(alpha = 0.24f),
            debossFlowerAlpha = 0.075f,
            ribbonColor = lerp(colorScheme.primary, coralPair.onContainer, 0.35f),
            spineDark = colorScheme.scrim.copy(alpha = 0.20f),
            spineLight = Color.White.copy(alpha = 0.55f),
            castShadowColor = colorScheme.scrim.copy(alpha = 0.16f),
            contactShadowColor = colorScheme.scrim.copy(alpha = 0.22f),
        )
    }
}

@Composable
private fun PhysicalMonographBook(
    skeuomorphic: Boolean,
    ribbonSwayProvider: () -> Float,
    modifier: Modifier = Modifier,
    charmInteractiveProvider: () -> Boolean = { true },
    onCharmImpulse: (Float) -> Unit = {},
) {
    val isDark = MaterialTheme.colorScheme.isDark
    val palette = rememberMonographBookPalette(isDark = isDark)
    val coverShape = bookCoverShape(skeuomorphic)
    val scope = rememberCoroutineScope()
    val haptics = AperireHaptics.current
    val density = LocalDensity.current

    val pageBlockOffset by animateDpAsState(
        targetValue = if (skeuomorphic) 5.dp else 0.dp,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "monograph_page_block_offset",
    )

    val bookPhysics = remember(scope, haptics) {
        MonographBookPhysics(scope = scope, haptics = haptics)
    }
    val charmPhysics = remember(scope, haptics, onCharmImpulse, bookPhysics) {
        BookmarkCharmPhysics(
            scope = scope,
            haptics = haptics,
            onImpulse = { dirDeg ->
                bookPhysics.onCharmPullReaction(dirDeg)
                onCharmImpulse(dirDeg)
            },
        )
    }
    val maxSlideXPx = with(density) { BOOK_MAX_SLIDE_X.toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        // Stationary hit-test wrapper prevents local coordinate oscillation while the inner book translates in 3D.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT)
                .monographBookGestures(
                    interactiveProvider = charmInteractiveProvider,
                    bookPhysics = bookPhysics,
                    charmPhysics = charmPhysics,
                    haptics = haptics,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        cameraDistance = BOOK_CAMERA_DISTANCE_MULTIPLIER * this.density
                        translationX = bookPhysics.offsetX.value
                        translationY = bookPhysics.offsetY.value
                        rotationX = bookPhysics.tiltXDeg.value
                        rotationY = bookPhysics.tiltYDeg.value
                        rotationZ = bookPhysics.tiltZDeg.value
                        scaleX = bookPhysics.pressScale.value
                        scaleY = bookPhysics.pressScale.value
                    }
                    .drawBehind {
                        val radius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        val lift = bookPhysics.liftRatio(maxSlideXPx)
                        val tiltShiftX = -bookPhysics.tiltYDeg.value * 0.26f.dp.toPx()
                        val tiltShiftY = bookPhysics.tiltXDeg.value * 0.22f.dp.toPx()
                        val spreadOffsetX = (if (skeuomorphic) 8.dp.toPx() else 4.dp.toPx()) + lift * 7.dp.toPx() + tiltShiftX
                        val spreadOffsetY = (if (skeuomorphic) 14.dp.toPx() else 8.dp.toPx()) + lift * 10.dp.toPx() + tiltShiftY
                        val castAlphaScale = (1f - lift * 0.22f).coerceIn(0.65f, 1f)
                        val contactAlphaScale = (1f - lift * 0.45f).coerceIn(0.35f, 1.15f)

                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    palette.castShadowColor.copy(alpha = palette.castShadowColor.alpha * castAlphaScale),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.54f + spreadOffsetX, size.height * 0.54f + spreadOffsetY),
                                radius = size.maxDimension * (0.72f + lift * 0.10f),
                            ),
                            topLeft = Offset(spreadOffsetX * 0.4f, spreadOffsetY * 0.55f),
                            size = Size(size.width * 1.02f, size.height * 0.98f),
                            cornerRadius = radius,
                        )
                        drawRoundRect(
                            color = palette.contactShadowColor.copy(alpha = palette.contactShadowColor.alpha * 0.42f * contactAlphaScale),
                            topLeft = Offset(3.dp.toPx() + tiltShiftX * 0.35f, 5.dp.toPx() + lift * 4.dp.toPx() + tiltShiftY * 0.35f),
                            size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                            cornerRadius = radius,
                        )
                    },
            ) {
                if (pageBlockOffset > 0.5.dp) {
                    MonographPageBlock(
                        pageBlockBase = palette.pageBlockBase,
                        edgeLineColor = palette.pageEdgeLine,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = pageBlockOffset, top = pageBlockOffset),
                    )
                }

                Surface(
                    shape = coverShape,
                    color = palette.clothTop,
                    border = BorderStroke(width = 0.75.dp, color = palette.coverBorder),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = pageBlockOffset, bottom = pageBlockOffset)
                        .clip(coverShape),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                drawContent()
                                drawCoverTiltSheen(
                                    tiltXDeg = bookPhysics.tiltXDeg.value,
                                    tiltYDeg = bookPhysics.tiltYDeg.value,
                                    isDark = isDark,
                                )
                            }
                            .drawBehind {
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(palette.clothTop, palette.clothBottom),
                                        start = Offset(0f, 0f),
                                        end = Offset(size.width, size.height),
                                    ),
                                )

                                val frameLeft = if (skeuomorphic) 20.dp.toPx() else 12.dp.toPx()
                                val frameRight = size.width - 11.dp.toPx()
                                val frameTop = 12.dp.toPx()
                                val frameBottom = size.height - 12.dp.toPx()
                                drawRect(
                                    color = palette.frameColor,
                                    topLeft = Offset(frameLeft, frameTop),
                                    size = Size(frameRight - frameLeft, frameBottom - frameTop),
                                    style = Stroke(width = 0.8.dp.toPx()),
                                )
                                val inset = 3.dp.toPx()
                                drawRect(
                                    color = palette.frameColor.copy(alpha = palette.frameColor.alpha * 0.55f),
                                    topLeft = Offset(frameLeft + inset, frameTop + inset),
                                    size = Size(frameRight - frameLeft - inset * 2, frameBottom - frameTop - inset * 2),
                                    style = Stroke(width = 0.6.dp.toPx()),
                                )

                                if (skeuomorphic) {
                                    val grooveX = 12.dp.toPx()
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            0.0f to palette.spineDark,
                                            0.38f to palette.spineLight.copy(alpha = palette.spineLight.alpha * 0.30f),
                                            0.85f to Color.Transparent,
                                            startX = 0f,
                                            endX = grooveX,
                                        ),
                                        topLeft = Offset.Zero,
                                        size = Size(grooveX, size.height),
                                    )
                                    drawLine(
                                        color = palette.spineDark,
                                        start = Offset(grooveX, 0f),
                                        end = Offset(grooveX, size.height),
                                        strokeWidth = 1.1.dp.toPx(),
                                    )
                                    drawLine(
                                        color = palette.spineLight,
                                        start = Offset(grooveX + 1.1.dp.toPx(), 0f),
                                        end = Offset(grooveX + 1.1.dp.toPx(), size.height),
                                        strokeWidth = 0.85.dp.toPx(),
                                    )
                                }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.60f)
                                .padding(
                                    start = if (skeuomorphic) 18.dp else 10.dp,
                                    end = 10.dp,
                                    top = 14.dp,
                                ),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_aperire_flower_silhouette),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(
                                    palette.foilInk.copy(alpha = palette.debossFlowerAlpha),
                                ),
                                modifier = Modifier.size(60.dp),
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.app_name).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        letterSpacing = 2.8.sp,
                                        fontFamily = FontFamily.Serif,
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.foilInk.copy(alpha = 0.84f),
                                    maxLines = 1,
                                )
                                Box(
                                    modifier = Modifier
                                        .width(18.dp)
                                        .height(0.8.dp)
                                        .background(palette.foilInk.copy(alpha = 0.36f)),
                                )
                            }
                        }

                        MonographObiBand(
                            obiSurface = palette.obiSurface,
                            spineDark = palette.spineDark,
                            skeuomorphic = skeuomorphic,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp),
                        )
                    }
                }
            }
        }

        // Drawn above the book body so the interactive flower charm can freely swing and bounce in front.
        MonographSilkRibbonCharm(
            ribbonColor = palette.ribbonColor,
            shadowColor = palette.castShadowColor,
            isDark = isDark,
            physics = charmPhysics,
            bookOffsetProvider = { Offset(bookPhysics.offsetX.value, bookPhysics.offsetY.value) },
            swayDegProvider = {
                ribbonSwayProvider() - bookPhysics.tiltZDeg.value * 1.4f - bookPhysics.tiltYDeg.value * 0.45f
            },
            interactiveProvider = charmInteractiveProvider,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 18.dp, top = MONOGRAPH_BASE_HEIGHT - 10.dp),
        )
    }
}

@Stable
private class MonographBookPhysics(
    private val scope: CoroutineScope,
    private val haptics: AperireHaptics,
) {
    val offsetX = Animatable(0f)
    val offsetY = Animatable(0f)
    val tiltXDeg = Animatable(0f)
    val tiltYDeg = Animatable(0f)
    val tiltZDeg = Animatable(0f)
    val pressScale = Animatable(1f)

    fun liftRatio(maxSlidePx: Float): Float {
        val travel = hypot(offsetX.value, offsetY.value) / maxSlidePx.coerceAtLeast(1f)
        val tiltEnergy = (abs(tiltYDeg.value) + abs(tiltXDeg.value)) / 36f
        return (travel * 0.72f + tiltEnergy * 0.28f).coerceIn(0f, 1f)
    }

    fun onPressDown(normX: Float, normY: Float) {
        haptics.subtleTick()
        scope.launch { pressScale.animateTo(0.976f, MotionTokens.snappyToggle()) }
        scope.launch { tiltYDeg.animateTo(normX * 9.5f, MotionTokens.bouncyInteractive()) }
        scope.launch { tiltXDeg.animateTo(-normY * 7.5f, MotionTokens.bouncyInteractive()) }
    }

    fun onDragUpdate(dampedX: Float, dampedY: Float, maxSlideXPx: Float, maxSlideYPx: Float) {
        val ratioX = (dampedX / maxSlideXPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val ratioY = (dampedY / maxSlideYPx.coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val lift = hypot(ratioX, ratioY).coerceIn(0f, 1f)
        scope.launch {
            offsetX.snapTo(dampedX)
            offsetY.snapTo(dampedY)
            tiltYDeg.snapTo(ratioX * 20f)
            tiltXDeg.snapTo(-ratioY * 14f)
            tiltZDeg.snapTo(ratioX * 5.2f)
            pressScale.snapTo(lerp(0.976f, 1.035f, lift))
        }
    }

    fun onTapDirectional(normX: Float, normY: Float) {
        haptics.click()
        val rockY = (if (abs(normX) < 0.16f) 1f else sign(normX)) * (13f + abs(normX) * 8f)
        val rockX = -normY * 10f
        val rockZ = normX * 3.4f

        scope.launch {
            pressScale.snapTo(0.968f)
            pressScale.animateTo(1f, MotionTokens.bouncyInteractive())
        }
        scope.launch {
            tiltYDeg.snapTo(rockY)
            tiltYDeg.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow),
            )
        }
        scope.launch {
            tiltXDeg.snapTo(rockX)
            tiltXDeg.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.46f, stiffness = Spring.StiffnessLow),
            )
        }
        scope.launch {
            tiltZDeg.snapTo(rockZ)
            tiltZDeg.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow),
            )
        }
    }

    fun onDragRelease(velocityX: Float, velocityY: Float, fastFling: Boolean) {
        if (fastFling) haptics.click()
        val settleSpring = spring<Float>(dampingRatio = 0.48f, stiffness = 175f)
        val tiltSpring = spring<Float>(dampingRatio = 0.40f, stiffness = 145f)

        scope.launch { pressScale.animateTo(1f, MotionTokens.bouncyInteractive()) }
        scope.launch {
            offsetX.animateTo(0f, initialVelocity = velocityX.coerceIn(-1600f, 1600f) * 0.25f, animationSpec = settleSpring)
        }
        scope.launch {
            offsetY.animateTo(0f, initialVelocity = velocityY.coerceIn(-1600f, 1600f) * 0.25f, animationSpec = settleSpring)
        }
        scope.launch {
            tiltYDeg.animateTo(0f, initialVelocity = (velocityX / 12f).coerceIn(-220f, 220f), animationSpec = tiltSpring)
        }
        scope.launch {
            tiltXDeg.animateTo(0f, initialVelocity = (-velocityY / 14f).coerceIn(-180f, 180f), animationSpec = tiltSpring)
        }
        scope.launch {
            tiltZDeg.animateTo(0f, initialVelocity = (velocityX / 36f).coerceIn(-80f, 80f), animationSpec = tiltSpring)
        }
    }

    fun onCharmPullReaction(dirDeg: Float) {
        scope.launch {
            tiltXDeg.animateTo(
                targetValue = 0f,
                initialVelocity = -48f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
            )
        }
        scope.launch {
            tiltZDeg.animateTo(
                targetValue = 0f,
                initialVelocity = dirDeg * 4.5f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
            )
        }
    }
}

private fun Modifier.monographBookGestures(
    interactiveProvider: () -> Boolean,
    bookPhysics: MonographBookPhysics,
    charmPhysics: BookmarkCharmPhysics,
    haptics: AperireHaptics,
): Modifier = pointerInput(interactiveProvider, bookPhysics, charmPhysics) {
    val maxSlideXPx = BOOK_MAX_SLIDE_X.toPx()
    val maxSlideYPx = BOOK_MAX_SLIDE_Y.toPx()
    val thresholdPx = BOOK_HAPTIC_THRESHOLD.toPx()
    val flingSpeedPx = 460.dp.toPx()
    val tapImpulsePx = 12.dp.toPx()

    awaitEachGesture {
        if (!interactiveProvider()) return@awaitEachGesture
        val down = awaitFirstDown(requireUnconsumed = false)
        val halfW = (size.width * 0.5f).coerceAtLeast(1f)
        val halfH = (size.height * 0.5f).coerceAtLeast(1f)
        val normX = ((down.position.x - halfW) / halfW).coerceIn(-1f, 1f)
        val normY = ((down.position.y - halfH) / halfH).coerceIn(-1f, 1f)
        bookPhysics.onPressDown(normX, normY)

        val velocityTracker = VelocityTracker()
        velocityTracker.addPosition(down.uptimeMillis, down.position)
        var rawDelta = Offset.Zero
        var dragging = false
        var crossedThreshold = false
        val touchSlop = viewConfiguration.touchSlop

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed) break

            val delta = change.positionChange()
            rawDelta += delta
            if (!dragging && rawDelta.getDistance() > touchSlop) {
                dragging = true
            }
            if (dragging) {
                change.consume()
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                val dampedX = saturateDrag(rawDelta.x, maxSlideXPx)
                val dampedY = saturateDrag(rawDelta.y, maxSlideYPx)
                if (!crossedThreshold && hypot(dampedX, dampedY) >= thresholdPx) {
                    crossedThreshold = true
                    haptics.threshold()
                }
                bookPhysics.onDragUpdate(dampedX, dampedY, maxSlideXPx, maxSlideYPx)
                charmPhysics.snapCoupledLag(-dampedX * 0.42f, (dampedY * 0.14f).coerceAtLeast(0f))
            }
        }

        if (dragging) {
            val velocity = velocityTracker.calculateVelocity()
            val speed = hypot(velocity.x, velocity.y)
            val fastFling = speed > flingSpeedPx
            bookPhysics.onDragRelease(velocity.x, velocity.y, fastFling = fastFling)
            charmPhysics.onBookCoupledRelease(
                bookVelocityX = velocity.x,
                strongShake = fastFling || crossedThreshold,
            )
        } else {
            bookPhysics.onTapDirectional(normX, normY)
            val kickDir = if (abs(normX) < 0.16f) -1f else -sign(normX)
            charmPhysics.onBookCoupledKick(kickDir * tapImpulsePx)
        }
    }
}

private fun DrawScope.drawCoverTiltSheen(
    tiltXDeg: Float,
    tiltYDeg: Float,
    isDark: Boolean,
) {
    val energy = ((abs(tiltYDeg) + abs(tiltXDeg)) / 24f).coerceIn(0f, 1f)
    if (energy <= 0.02f) return
    val shiftX = (-tiltYDeg / 24f) * size.width * 0.42f
    val shiftY = (tiltXDeg / 20f) * size.height * 0.28f
    val peakAlpha = (if (isDark) 0.14f else 0.24f) * energy

    drawRect(
        brush = Brush.linearGradient(
            0.0f to Color.Transparent,
            0.44f to Color.White.copy(alpha = peakAlpha),
            0.58f to Color.Transparent,
            start = Offset(shiftX, -size.height * 0.12f + shiftY),
            end = Offset(size.width + shiftX, size.height * 0.88f + shiftY),
        ),
    )
}

@Immutable
private data class BookmarkCharmPalette(
    val charmFill: Color,
    val charmLine: Color,
    val charmCenter: Color,
    val jumpRing: Color,
    val jumpRingShadow: Color,
    val charmShadow: Color,
    val sheenAlpha: Float,
)

@Stable
private class BookmarkCharmPhysics(
    private val scope: CoroutineScope,
    private val haptics: AperireHaptics,
    private val onImpulse: (Float) -> Unit,
) {
    val pullX = Animatable(0f)
    val pullY = Animatable(0f)
    val spinYDeg = Animatable(0f)
    val grabScale = Animatable(1f)
    private var tapDirection = 1f

    fun onGrabDown() {
        haptics.subtleTick()
        scope.launch {
            grabScale.animateTo(
                targetValue = 1.12f,
                animationSpec = MotionTokens.snappyToggle(),
            )
        }
    }

    fun snapDrag(dampedX: Float, dampedY: Float) {
        scope.launch {
            pullX.snapTo(dampedX)
            pullY.snapTo(dampedY)
        }
    }

    fun onTapFlick(flickDistancePx: Float, bounceYPx: Float) {
        val dir = tapDirection
        tapDirection = -tapDirection
        haptics.click()
        onImpulse(dir * 5.5f)

        scope.launch {
            grabScale.animateTo(1f, MotionTokens.bouncyInteractive())
        }
        scope.launch {
            pullX.snapTo(dir * flickDistancePx)
            pullX.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.28f, stiffness = 125f),
            )
        }
        scope.launch {
            pullY.snapTo(bounceYPx)
            pullY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
        scope.launch {
            spinYDeg.animateTo(
                targetValue = spinYDeg.value + dir * 360f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = 95f,
                ),
            )
        }
    }

    fun onDragRelease(
        velocityX: Float,
        velocityY: Float,
        crossedThreshold: Boolean,
        spinSpeedThresholdPx: Float,
    ) {
        val speed = hypot(velocityX, velocityY)
        val shouldSpin = crossedThreshold || speed > spinSpeedThresholdPx
        if (shouldSpin) {
            haptics.click()
            val dir = when {
                abs(velocityX) > 40f -> sign(velocityX)
                abs(pullX.value) > 4f -> -sign(pullX.value)
                else -> tapDirection
            }
            onImpulse(dir * 6.5f)
            scope.launch {
                spinYDeg.animateTo(
                    targetValue = spinYDeg.value + dir * 360f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = 90f,
                    ),
                )
            }
        }

        scope.launch {
            grabScale.animateTo(1f, MotionTokens.bouncyInteractive())
        }
        scope.launch {
            pullX.animateTo(
                targetValue = 0f,
                initialVelocity = velocityX.coerceIn(-2200f, 2200f) * 0.45f,
                animationSpec = spring(dampingRatio = 0.26f, stiffness = 115f),
            )
        }
        scope.launch {
            pullY.animateTo(
                targetValue = 0f,
                initialVelocity = velocityY.coerceIn(-1800f, 1800f) * 0.35f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    }

    fun snapCoupledLag(lagX: Float, lagY: Float) {
        scope.launch {
            pullX.snapTo(lagX)
            pullY.snapTo(lagY)
        }
    }

    fun onBookCoupledKick(kickPx: Float) {
        scope.launch {
            pullX.animateTo(
                targetValue = 0f,
                initialVelocity = kickPx * 18f,
                animationSpec = spring(dampingRatio = 0.28f, stiffness = 118f),
            )
        }
    }

    fun onBookCoupledRelease(bookVelocityX: Float, strongShake: Boolean) {
        scope.launch {
            pullX.animateTo(
                targetValue = 0f,
                initialVelocity = (-bookVelocityX).coerceIn(-1800f, 1800f) * 0.38f,
                animationSpec = spring(dampingRatio = 0.25f, stiffness = 110f),
            )
        }
        scope.launch {
            pullY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
        if (strongShake) {
            val spinDir = if (abs(bookVelocityX) > 40f) -sign(bookVelocityX) else tapDirection
            scope.launch {
                spinYDeg.animateTo(
                    targetValue = spinYDeg.value + spinDir * 360f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 90f),
                )
            }
        }
    }
}

@Composable
private fun rememberBookmarkCharmPalette(
    isDark: Boolean,
): BookmarkCharmPalette {
    val colorScheme = MaterialTheme.colorScheme
    val accents = MaterialTheme.accentColors
    val amberPair = accents[ExpressiveAccent.Amber]
    val coralPair = accents[ExpressiveAccent.Coral]
    return if (isDark) {
        val champagneGold = lerp(amberPair.container, Color.White, 0.42f)
        BookmarkCharmPalette(
            charmFill = lerp(champagneGold, coralPair.container, 0.14f),
            charmLine = lerp(amberPair.onContainer, colorScheme.scrim, 0.16f).copy(alpha = 0.36f),
            charmCenter = lerp(champagneGold, Color.White, 0.50f),
            jumpRing = lerp(champagneGold, Color.White, 0.24f),
            jumpRingShadow = colorScheme.scrim.copy(alpha = 0.48f),
            charmShadow = colorScheme.scrim.copy(alpha = 0.42f),
            sheenAlpha = 0.38f,
        )
    } else {
        val softGold = lerp(amberPair.container, coralPair.container, 0.28f)
        BookmarkCharmPalette(
            charmFill = lerp(softGold, Color.White, 0.22f),
            charmLine = lerp(amberPair.onContainer, coralPair.onContainer, 0.38f).copy(alpha = 0.38f),
            charmCenter = lerp(amberPair.container, Color.White, 0.64f),
            jumpRing = lerp(amberPair.onContainer, amberPair.container, 0.62f),
            jumpRingShadow = colorScheme.scrim.copy(alpha = 0.18f),
            charmShadow = colorScheme.scrim.copy(alpha = 0.18f),
            sheenAlpha = 0.44f,
        )
    }
}

@Composable
private fun MonographSilkRibbonCharm(
    ribbonColor: Color,
    shadowColor: Color,
    isDark: Boolean,
    physics: BookmarkCharmPhysics,
    bookOffsetProvider: () -> Offset,
    swayDegProvider: () -> Float,
    interactiveProvider: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val density = LocalDensity.current
    val palette = rememberBookmarkCharmPalette(isDark = isDark)
    val ribbonPath = remember { Path() }
    val shadowPath = remember { Path() }

    val restLengthPx = with(density) { CHARM_RIBBON_REST_LENGTH.toPx() }
    val anchorTopPx = with(density) { 10.dp.toPx() }
    val maxPullDownPx = with(density) { CHARM_MAX_PULL_DOWN.toPx() }

    fun resolveTipOffset(): Offset {
        val swayRad = (swayDegProvider() * PI / 180.0).toFloat()
        val passiveX = -sin(swayRad) * restLengthPx
        val passiveY = (cos(swayRad) - 1f) * restLengthPx
        return Offset(
            x = passiveX + physics.pullX.value,
            y = passiveY + physics.pullY.value,
        )
    }

    Box(
        modifier = modifier
            .size(width = CHARM_HIT_TARGET_SIZE, height = RIBBON_EXTRA_HEIGHT + 10.dp)
            .bookmarkCharmGestures(
                interactiveProvider = interactiveProvider,
                physics = physics,
                haptics = haptics,
            )
            .drawBehind {
                val bookOffset = bookOffsetProvider()
                val anchor = Offset(size.width * 0.5f + bookOffset.x, anchorTopPx + bookOffset.y)
                val tipOffset = resolveTipOffset()
                val ringPos = Offset(anchor.x + tipOffset.x, anchor.y + restLengthPx + tipOffset.y)
                drawSilkRibbonAndRing(
                    anchor = anchor,
                    ringPos = ringPos,
                    ribbonColor = ribbonColor,
                    shadowColor = shadowColor,
                    palette = palette,
                    ribbonPath = ribbonPath,
                    shadowPath = shadowPath,
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(CHARM_HIT_TARGET_SIZE)
                .graphicsLayer {
                    val bookOffset = bookOffsetProvider()
                    val tipOffset = resolveTipOffset()
                    val ringY = anchorTopPx + bookOffset.y + restLengthPx + tipOffset.y
                    val dx = tipOffset.x
                    val dy = (restLengthPx + tipOffset.y).coerceAtLeast(6.dp.toPx())
                    val ribbonAngleDeg = (-atan2(dx, dy) * 180.0 / PI).toFloat()

                    transformOrigin = TransformOrigin(0.5f, 0.06f)
                    translationX = bookOffset.x + tipOffset.x
                    translationY = ringY + 1.2.dp.toPx()
                    rotationZ = ribbonAngleDeg * 1.12f
                    scaleX = physics.grabScale.value
                    scaleY = physics.grabScale.value
                },
        ) {
            MonographFlowerCharmBody(
                palette = palette,
                spinYDegProvider = { physics.spinYDeg.value },
                swayDegProvider = {
                    val tipOffset = resolveTipOffset()
                    (-atan2(tipOffset.x, (restLengthPx + tipOffset.y).coerceAtLeast(6f)) * 180.0 / PI).toFloat()
                },
                liftRatioProvider = {
                    (hypot(physics.pullX.value, physics.pullY.value.coerceAtLeast(0f)) / maxPullDownPx)
                        .coerceIn(0f, 1f)
                },
                modifier = Modifier
                    .padding(top = 1.5.dp)
                    .size(CHARM_FLOWER_SIZE),
            )
        }
    }
}

private fun Modifier.bookmarkCharmGestures(
    interactiveProvider: () -> Boolean,
    physics: BookmarkCharmPhysics,
    haptics: AperireHaptics,
): Modifier = pointerInput(interactiveProvider, physics) {
    val maxPullXPx = CHARM_MAX_PULL_X.toPx()
    val maxPullDownPx = CHARM_MAX_PULL_DOWN.toPx()
    val maxPullUpPx = 6.dp.toPx()
    val thresholdPx = CHARM_HAPTIC_THRESHOLD.toPx()
    val tapFlickPx = 16.dp.toPx()
    val tapBounceYPx = 4.5.dp.toPx()
    val spinSpeedThresholdPx = 520.dp.toPx()

    awaitEachGesture {
        if (!interactiveProvider()) return@awaitEachGesture
        val down = awaitFirstDown(requireUnconsumed = false)
        physics.onGrabDown()

        val velocityTracker = VelocityTracker()
        velocityTracker.addPosition(down.uptimeMillis, down.position)
        var rawDelta = Offset.Zero
        var dragging = false
        var crossedThreshold = false
        val touchSlop = viewConfiguration.touchSlop

        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed) break

            val delta = change.positionChange()
            rawDelta += delta
            if (!dragging && rawDelta.getDistance() > touchSlop) {
                dragging = true
            }
            if (dragging) {
                change.consume()
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                val dampedX = saturateDrag(rawDelta.x, maxPullXPx)
                val dampedY = if (rawDelta.y >= 0f) {
                    saturateDrag(rawDelta.y, maxPullDownPx)
                } else {
                    -saturateDrag(-rawDelta.y, maxPullUpPx)
                }
                if (!crossedThreshold && hypot(dampedX, dampedY) >= thresholdPx) {
                    crossedThreshold = true
                    haptics.threshold()
                }
                physics.snapDrag(dampedX, dampedY)
            }
        }

        if (dragging) {
            val velocity = velocityTracker.calculateVelocity()
            physics.onDragRelease(
                velocityX = velocity.x,
                velocityY = velocity.y,
                crossedThreshold = crossedThreshold,
                spinSpeedThresholdPx = spinSpeedThresholdPx,
            )
        } else {
            physics.onTapFlick(
                flickDistancePx = tapFlickPx,
                bounceYPx = tapBounceYPx,
            )
        }
    }
}

@Composable
private fun MonographFlowerCharmBody(
    palette: BookmarkCharmPalette,
    spinYDegProvider: () -> Float,
    swayDegProvider: () -> Float,
    liftRatioProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val petalsPainter = painterResource(DesignSystemR.drawable.ic_aperire_flower_petals)
    val stamenPainter = painterResource(DesignSystemR.drawable.ic_aperire_flower_stamen)
    val inkPainter = painterResource(DesignSystemR.drawable.ic_aperire_flower_ink)
    val silhouettePainter = painterResource(R.drawable.ic_aperire_flower_silhouette)

    Box(modifier = modifier) {
        Image(
            painter = silhouettePainter,
            contentDescription = null,
            colorFilter = ColorFilter.tint(palette.charmShadow),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val lift = liftRatioProvider()
                    cameraDistance = 10f * density
                    rotationY = spinYDegProvider()
                    translationX = (1.1f + lift * 2.2f).dp.toPx()
                    translationY = (1.9f + lift * 3.4f).dp.toPx()
                    alpha = (1f - lift * 0.35f).coerceIn(0.45f, 1f)
                },
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    cameraDistance = 10f * density
                    rotationY = spinYDegProvider()
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val phase = ((swayDegProvider() + spinYDegProvider()) / 45f)
                    val sheenOffset = sin(phase) * size.width * 0.32f
                    drawRect(
                        brush = Brush.linearGradient(
                            0.0f to Color.Transparent,
                            0.42f to Color.White.copy(alpha = palette.sheenAlpha),
                            0.58f to Color.Transparent,
                            start = Offset(sheenOffset, -size.height * 0.1f),
                            end = Offset(size.width + sheenOffset, size.height * 0.9f),
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                },
        ) {
            Image(
                painter = petalsPainter,
                contentDescription = null,
                colorFilter = ColorFilter.tint(palette.charmFill),
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                painter = stamenPainter,
                contentDescription = null,
                colorFilter = ColorFilter.tint(palette.charmCenter),
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                painter = inkPainter,
                contentDescription = null,
                colorFilter = ColorFilter.tint(palette.charmLine),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun DrawScope.drawSilkRibbonAndRing(
    anchor: Offset,
    ringPos: Offset,
    ribbonColor: Color,
    shadowColor: Color,
    palette: BookmarkCharmPalette,
    ribbonPath: Path,
    shadowPath: Path,
) {
    val dx = ringPos.x - anchor.x
    val dy = (ringPos.y - anchor.y).coerceAtLeast(6.dp.toPx())
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val nx = -dy / len
    val ny = dx / len
    val halfTop = 4.6.dp.toPx()
    val halfTip = 2.6.dp.toPx()
    val midX = (anchor.x + ringPos.x) * 0.5f - dx * 0.08f
    val midY = (anchor.y + ringPos.y) * 0.5f
    val shadowShift = Offset(1.2.dp.toPx(), 1.8.dp.toPx())

    ribbonPath.reset()
    ribbonPath.moveTo(anchor.x - halfTop, anchor.y)
    ribbonPath.quadraticTo(midX - halfTop * 0.8f, midY, ringPos.x + nx * halfTip, ringPos.y + ny * halfTip)
    ribbonPath.lineTo(ringPos.x - nx * halfTip, ringPos.y - ny * halfTip)
    ribbonPath.quadraticTo(midX + halfTop * 0.8f, midY, anchor.x + halfTop, anchor.y)
    ribbonPath.close()

    shadowPath.reset()
    shadowPath.moveTo(anchor.x - halfTop + shadowShift.x, anchor.y + shadowShift.y)
    shadowPath.quadraticTo(
        midX - halfTop * 0.8f + shadowShift.x,
        midY + shadowShift.y,
        ringPos.x + nx * halfTip + shadowShift.x,
        ringPos.y + ny * halfTip + shadowShift.y,
    )
    shadowPath.lineTo(ringPos.x - nx * halfTip + shadowShift.x, ringPos.y - ny * halfTip + shadowShift.y)
    shadowPath.quadraticTo(
        midX + halfTop * 0.8f + shadowShift.x,
        midY + shadowShift.y,
        anchor.x + halfTop + shadowShift.x,
        anchor.y + shadowShift.y,
    )
    shadowPath.close()

    drawPath(path = shadowPath, color = shadowColor.copy(alpha = shadowColor.alpha * 0.50f))
    drawPath(
        path = ribbonPath,
        brush = Brush.horizontalGradient(
            0.0f to lerp(ribbonColor, Color.Black, 0.16f),
            0.44f to lerp(ribbonColor, Color.White, 0.14f),
            1.0f to lerp(ribbonColor, Color.Black, 0.14f),
            startX = minOf(anchor.x, ringPos.x) - halfTop,
            endX = maxOf(anchor.x, ringPos.x) + halfTop,
        ),
    )
    drawPath(
        path = ribbonPath,
        brush = Brush.verticalGradient(
            0.0f to shadowColor.copy(alpha = shadowColor.alpha * 0.85f),
            1.0f to Color.Transparent,
            startY = anchor.y,
            endY = anchor.y + 4.dp.toPx(),
        ),
    )

    val ringRadius = 2.0.dp.toPx()
    val ringCenter = Offset(ringPos.x, ringPos.y + 0.8.dp.toPx())
    drawCircle(
        color = palette.jumpRingShadow,
        radius = ringRadius,
        center = ringCenter + Offset(0.5.dp.toPx(), 1.0.dp.toPx()),
        style = Stroke(width = 1.0.dp.toPx()),
    )
    drawCircle(
        color = palette.jumpRing,
        radius = ringRadius,
        center = ringCenter,
        style = Stroke(width = 1.0.dp.toPx()),
    )
}

private fun saturateDrag(rawDistance: Float, maxLimit: Float): Float {
    val magnitude = abs(rawDistance)
    if (magnitude <= 0.001f) return 0f
    return sign(rawDistance) * maxLimit * (1f - exp(-magnitude / maxLimit))
}

@Composable
private fun MonographPageBlock(
    pageBlockBase: Color,
    edgeLineColor: Color,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier.drawBehind {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0.0f to lerp(pageBlockBase, Color.Black, 0.08f),
                    0.75f to pageBlockBase,
                    1.0f to lerp(pageBlockBase, Color.Black, 0.12f),
                ),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            val strokeW = 0.6.dp.toPx()
            for (i in 1..3) {
                val x = size.width - (i * 1.35f).dp.toPx()
                drawLine(
                    color = edgeLineColor,
                    start = Offset(x, 5.dp.toPx()),
                    end = Offset(x, size.height - 5.dp.toPx()),
                    strokeWidth = strokeW,
                )
            }
            val bottomLineY = size.height - 2.dp.toPx()
            drawLine(
                color = edgeLineColor,
                start = Offset(6.dp.toPx(), bottomLineY),
                end = Offset(size.width - 4.dp.toPx(), bottomLineY),
                strokeWidth = strokeW,
            )
        },
    )
}

@Composable
private fun MonographObiBand(
    obiSurface: Color,
    spineDark: Color,
    skeuomorphic: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(66.dp)
            .drawBehind {
                val topShadowH = 3.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        1.0f to spineDark.copy(alpha = spineDark.alpha * 0.45f),
                        startY = -topShadowH,
                        endY = 0f,
                    ),
                    topLeft = Offset(0f, -topShadowH),
                    size = Size(size.width, topShadowH),
                )
                val bottomShadowH = 4.dp.toPx()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to spineDark.copy(alpha = spineDark.alpha * 0.52f),
                        1.0f to Color.Transparent,
                        startY = size.height,
                        endY = size.height + bottomShadowH,
                    ),
                    topLeft = Offset(0f, size.height),
                    size = Size(size.width, bottomShadowH),
                )
            }
            .background(obiSurface)
            .drawBehind {
                val borderColor = colorScheme.outlineVariant.copy(alpha = 0.42f)
                drawLine(borderColor, Offset.Zero, Offset(size.width, 0f), strokeWidth = 0.6.dp.toPx())
                drawLine(borderColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 0.6.dp.toPx())
                if (skeuomorphic) {
                    val grooveX = 12.dp.toPx()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to spineDark.copy(alpha = spineDark.alpha * 0.55f),
                            1.0f to Color.Transparent,
                            startX = 0f,
                            endX = grooveX,
                        ),
                        topLeft = Offset.Zero,
                        size = Size(grooveX, size.height),
                    )
                    drawLine(
                        color = spineDark.copy(alpha = spineDark.alpha * 0.7f),
                        start = Offset(grooveX, 0f),
                        end = Offset(grooveX, size.height),
                        strokeWidth = 0.9.dp.toPx(),
                    )
                }
            }
            .padding(
                start = if (skeuomorphic) 20.dp else 14.dp,
                end = 12.dp,
                top = 10.dp,
                bottom = 10.dp,
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.onboarding_appearance_preview_book_title),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Serif,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                    ),
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.onboarding_appearance_preview_book_author),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        letterSpacing = 0.4.sp,
                    ),
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(2.dp)
                        .background(colorScheme.primary),
                )
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(2.dp)
                        .background(colorScheme.tertiary.copy(alpha = 0.72f)),
                )
            }
        }
    }
}

@Composable
private fun MonographShelfRule(
    stageProgress: () -> Float,
    scrollParallaxPx: () -> Float,
    hostSizePx: FloatArray,
    maxContentWidthPx: Float,
    topInsetPx: Float,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val accentDot = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    val shelfWidth = 108.dp

    Spacer(
        modifier = modifier
            .requiredSize(width = shelfWidth, height = 4.dp)
            .graphicsLayer {
                val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                val pose = MONOGRAPH_KEYFRAMES.last()
                val reveal = sampleCompanionSpread(progress)
                if (reveal <= 0.01f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val hostW = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 3.5f
                val contentW = hostW.coerceAtMost(maxContentWidthPx)
                val contentStartX = (hostW - contentW) * 0.5f
                val scroll = scrollParallaxPx().coerceAtLeast(0f)

                val shelfCenterX = contentStartX + contentW * pose.anchorXRatioInContent - 18.dp.toPx()
                val shelfY = topInsetPx + pose.fallbackTopOffsetDp.dp.toPx() +
                    MONOGRAPH_BASE_HEIGHT.toPx() * pose.scale * 0.5f + 4.dp.toPx() -
                    scroll * pose.scrollFollowFactor

                translationX = shelfCenterX - size.width * 0.5f
                translationY = shelfY
                scaleX = reveal
                alpha = reveal * 0.85f
            }
            .drawBehind {
                drawLine(
                    color = lineColor,
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accentDot,
                    radius = 1.8.dp.toPx(),
                    center = Offset(size.width, size.height * 0.5f),
                )
            },
    )
}

@Composable
private fun MonographCompanionSpine(
    index: Int,
    stageProgress: () -> Float,
    scrollParallaxPx: () -> Float,
    hostSizePx: FloatArray,
    maxContentWidthPx: Float,
    topInsetPx: Float,
    skeuomorphicCover: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.isDark
    val spineShape = remember(skeuomorphicCover) {
        if (skeuomorphicCover) {
            RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp)
        } else {
            RoundedCornerShape(6.dp)
        }
    }
    val spineColor = if (index == 1) {
        lerp(colorScheme.surfaceContainerHigh, colorScheme.secondaryContainer, 0.62f)
    } else {
        lerp(colorScheme.surfaceContainerHigh, colorScheme.tertiaryContainer, 0.56f)
    }
    val bandColor = colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.34f else 0.26f)
    val heightScale = if (index == 1) 0.93f else 0.84f
    val lateralShiftDp = if (index == 1) -22f else -42f

    Surface(
        shape = spineShape,
        color = spineColor,
        border = BorderStroke(
            width = 0.75.dp,
            color = colorScheme.outlineVariant.copy(alpha = if (isDark) 0.34f else 0.38f),
        ),
        modifier = modifier
            .requiredSize(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT)
            .graphicsLayer {
                val progress = stageProgress().coerceIn(0f, MAX_STAGE_PROGRESS)
                val reveal = sampleCompanionSpread(progress)
                if (reveal <= 0.01f) {
                    alpha = 0f
                    return@graphicsLayer
                }

                val hostW = if (hostSizePx[0] > 1f) hostSizePx[0] else size.width * 2.5f
                val contentW = hostW.coerceAtMost(maxContentWidthPx)
                val contentStartX = (hostW - contentW) * 0.5f
                val scroll = scrollParallaxPx().coerceAtLeast(0f)
                val pose = MONOGRAPH_KEYFRAMES.last()

                val centerX = contentStartX + contentW * pose.anchorXRatioInContent +
                    (lateralShiftDp * reveal).dp.toPx()
                val heightDiffPx = size.height * pose.scale * (1f - heightScale) * 0.5f
                val centerY = topInsetPx + pose.fallbackTopOffsetDp.dp.toPx() + heightDiffPx -
                    scroll * pose.scrollFollowFactor

                translationX = centerX - size.width * 0.5f
                translationY = centerY - size.height * 0.5f
                scaleX = pose.scale * 0.92f
                scaleY = pose.scale * heightScale
                rotationZ = (-1.8f * index) * reveal
                alpha = pose.alpha * reveal * (if (index == 1) 0.90f else 0.74f)
            },
    ) {
        // 精装书脊烫印横线装饰（Raised Spine Bands）
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val spineBandW = 36.dp.toPx()
                    val strokeW = 1.4.dp.toPx()
                    listOf(0.14f, 0.19f, 0.80f, 0.85f).forEach { yRatio ->
                        val y = size.height * yRatio
                        drawLine(
                            color = bandColor,
                            start = Offset(4.dp.toPx(), y),
                            end = Offset(spineBandW, y),
                            strokeWidth = strokeW,
                        )
                    }
                },
        )
    }
}

// endregion

// region 4. Continuous Keyframe Samplers

private data class ResolvedMonographPose(
    val centerX: Float,
    val centerY: Float,
    val scale: Float,
    val rotationZDeg: Float,
    val rotationYDeg: Float,
    val alpha: Float,
)

private fun samplePrintSpread(progress: Float): PrintSpreadKeyframe {
    val idx = progress.toInt().coerceIn(0, PRINT_SPREAD_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    val a = PRINT_SPREAD_KEYFRAMES[idx]
    val b = PRINT_SPREAD_KEYFRAMES[idx + 1]
    return PrintSpreadKeyframe(
        foldXRatio = lerp(a.foldXRatio, b.foldXRatio, t),
        ruleYRatio = lerp(a.ruleYRatio, b.ruleYRatio, t),
        sunShaftCenterXRatio = lerp(a.sunShaftCenterXRatio, b.sunShaftCenterXRatio, t),
        sunShaftAngleDeg = lerp(a.sunShaftAngleDeg, b.sunShaftAngleDeg, t),
        debossXRatio = lerp(a.debossXRatio, b.debossXRatio, t),
        debossYRatio = lerp(a.debossYRatio, b.debossYRatio, t),
        debossRotationDeg = lerp(a.debossRotationDeg, b.debossRotationDeg, t),
    )
}

private fun sampleMonographPose(
    progress: Float,
    contentStartX: Float,
    contentWidth: Float,
    topInsetPx: Float,
    density: Float,
    measuredAppearanceSlotY: Float?,
    scrollForStepPx: (Int) -> Float,
): ResolvedMonographPose {
    val idx = progress.toInt().coerceIn(0, MONOGRAPH_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    val a = MONOGRAPH_KEYFRAMES[idx]
    val b = MONOGRAPH_KEYFRAMES[idx + 1]

    // Appearance 书槽右边缘距离内容区右端固定为 20dp padding + 58dp 半槽宽，首帧即精确无漂移
    val appearanceSlotOffsetFromRightPx = 78f * density

    fun resolveCenter(stepIndex: Int, keyframe: MonographPoseKeyframe): Offset {
        val scrollOffset = scrollForStepPx(stepIndex).coerceAtLeast(0f) * keyframe.scrollFollowFactor
        if (stepIndex == 1) {
            val baseY = measuredAppearanceSlotY ?: (topInsetPx + keyframe.fallbackTopOffsetDp * density)
            return Offset(
                x = contentStartX + contentWidth - appearanceSlotOffsetFromRightPx,
                y = baseY - scrollOffset,
            )
        }
        return Offset(
            x = contentStartX + contentWidth * keyframe.anchorXRatioInContent,
            y = topInsetPx + keyframe.fallbackTopOffsetDp * density - scrollOffset,
        )
    }

    val centerA = resolveCenter(idx, a)
    val centerB = resolveCenter(idx + 1, b)
    return ResolvedMonographPose(
        centerX = lerp(centerA.x, centerB.x, t),
        centerY = lerp(centerA.y, centerB.y, t),
        scale = lerp(a.scale, b.scale, t),
        rotationZDeg = lerp(a.rotationZDeg, b.rotationZDeg, t),
        rotationYDeg = lerp(a.rotationYDeg, b.rotationYDeg, t),
        alpha = lerp(a.alpha, b.alpha, t),
    )
}

private fun sampleCompanionSpread(progress: Float): Float {
    val idx = progress.toInt().coerceIn(0, MONOGRAPH_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    return lerp(MONOGRAPH_KEYFRAMES[idx].companionSpread, MONOGRAPH_KEYFRAMES[idx + 1].companionSpread, t)
}

private fun sampleRibbonSway(progress: Float): Float {
    val idx = progress.toInt().coerceIn(0, MONOGRAPH_KEYFRAMES.lastIndex - 1)
    val t = (progress - idx).coerceIn(0f, 1f)
    return lerp(MONOGRAPH_KEYFRAMES[idx].ribbonSwayDeg, MONOGRAPH_KEYFRAMES[idx + 1].ribbonSwayDeg, t)
}

@Preview(name = "Monograph Ribbon Charm - Light & Dark", showBackground = true, widthDp = 380, heightDp = 620)
@Composable
private fun MonographRibbonCharmPreview() {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(16.dp),
    ) {
        AperireTheme(
            appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Light),
        ) {
            Surface(color = MaterialTheme.colorScheme.canvasContainer, shape = RoundedCornerShape(16.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Box(modifier = Modifier.size(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT + RIBBON_EXTRA_HEIGHT)) {
                        PhysicalMonographBook(
                            skeuomorphic = true,
                            ribbonSwayProvider = { 4.5f },
                        )
                    }
                    Box(modifier = Modifier.size(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT + RIBBON_EXTRA_HEIGHT)) {
                        PhysicalMonographBook(
                            skeuomorphic = false,
                            ribbonSwayProvider = { -2.0f },
                        )
                    }
                }
            }
        }
        AperireTheme(
            appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark),
        ) {
            Surface(color = MaterialTheme.colorScheme.canvasContainer, shape = RoundedCornerShape(16.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Box(modifier = Modifier.size(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT + RIBBON_EXTRA_HEIGHT)) {
                        PhysicalMonographBook(
                            skeuomorphic = true,
                            ribbonSwayProvider = { 4.5f },
                        )
                    }
                    Box(modifier = Modifier.size(width = MONOGRAPH_BASE_WIDTH, height = MONOGRAPH_BASE_HEIGHT + RIBBON_EXTRA_HEIGHT)) {
                        PhysicalMonographBook(
                            skeuomorphic = false,
                            ribbonSwayProvider = { -2.0f },
                        )
                    }
                }
            }
        }
    }
}

// endregion
