package com.dollchestra.aperire.domain.reader

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 翻页动效的底层双页物理编排模式：
 * - [Reveal]: 顶层快照是旧页，随进度 [0 -> 1] 移出/卷走/淡出，露出底层实时新页。
 * - [OverlayIn]: 顶层快照是目标页（通常为缓存的上一页），随进度 [0 -> 1] 从边缘覆入/摊平盖住底层当前页。
 */
enum class PageTurnLayerMode {
    Reveal,
    OverlayIn
}

/**
 * 圆柱仿真卷页（Curl）渲染参数，由 AGSL Shader 与 Canvas 回退实现共同消费。
 *
 * 坐标系与画布像素对齐：折轴过 [foldOriginX, foldOriginY]，单位法向 ([foldNormalX], [foldNormalY])
 * 指向被揭开的翻页完成方向（即 d = dot(p - foldOrigin, foldNormal) > 0 为已卷起/露出底页一侧）。
 */
data class CurlGeometry(
    val foldOriginX: Float,
    val foldOriginY: Float,
    val foldNormalX: Float,
    val foldNormalY: Float,
    val radius: Float,
    val shadowStrength: Float,
    val visualRevealFraction: Float
) {
    fun edgeXAt(y: Float): Float = foldOriginX + (radius - (y - foldOriginY) * foldNormalY) / foldNormalX
}

object PageTurnMath {
    const val COMMIT_PROGRESS_THRESHOLD = 0.24f
    const val FLING_COMMIT_VELOCITY_DP = 420f
    const val FLING_CANCEL_VELOCITY_DP = 420f
    const val FLING_MIN_PROGRESS = 0.03f

    private const val MAX_CURL_RADIUS_RATIO = 0.055f
    private const val MAX_CURL_SLOPE = 0.34f
    private const val MAX_CURL_EDGE_SPREAD = 0.56f
    private const val CENTER_DEADZONE_HALF = 0.18f

    /**
     * 根据水平手势增量与阅读方向（LTR / RTL）解析翻页逻辑方向（true = 下一页，false = 上一页）。
     */
    fun isForwardDrag(dx: Float, isRtl: Boolean): Boolean = if (isRtl) dx > 0f else dx < 0f

    /**
     * 计算视觉上的起卷/滑出边缘是否位于画布右侧（true = 右边缘，false = 左边缘）。
     */
    fun isRightEdgeMotion(
        forward: Boolean,
        isRtl: Boolean,
        layerMode: PageTurnLayerMode
    ): Boolean = when (layerMode) {
        PageTurnLayerMode.Reveal -> if (isRtl) !forward else forward
        PageTurnLayerMode.OverlayIn -> if (isRtl) forward else !forward
    }

    /**
     * 将逻辑翻页进度 [0..1] 映射为视觉揭开度 [0..1]（0 = 顶层完全覆满，1 = 顶层完全退出露出底层）。
     */
    fun toVisualRevealFraction(progress: Float, layerMode: PageTurnLayerMode): Float {
        val clamped = progress.coerceIn(0f, 1f)
        return when (layerMode) {
            PageTurnLayerMode.Reveal -> clamped
            PageTurnLayerMode.OverlayIn -> 1f - clamped
        }
    }

    /**
     * 根据水平拖拽位移计算逻辑翻页进度 [0..1]。
     */
    fun computeDragProgress(
        dx: Float,
        viewportWidth: Float,
        forward: Boolean,
        isRtl: Boolean
    ): Float {
        if (viewportWidth <= 1f) return 0f
        val signedForwardDx = if (isRtl) dx else -dx
        val directedDx = if (forward) signedForwardDx else -signedForwardDx
        return (directedDx / viewportWidth).coerceIn(0f, 1f)
    }

    /**
     * 将脱手水平速度（px/s，向右为正）投影为当前翻页意图方向上的有向速度（朝完成方向为正）。
     */
    fun computeDirectedVelocity(
        velocityXPxPerSec: Float,
        forward: Boolean,
        isRtl: Boolean
    ): Float {
        val signedForwardVel = if (isRtl) velocityXPxPerSec else -velocityXPxPerSec
        return if (forward) signedForwardVel else -signedForwardVel
    }

    /**
     * 综合进度与脱手物理速度决策松手后是完成翻页（true）还是回弹取消（false）。
     */
    fun shouldCommitTurn(
        progress: Float,
        directedVelocityPxPerSec: Float,
        density: Float
    ): Boolean {
        val safeDensity = density.coerceAtLeast(1f)
        val commitVel = FLING_COMMIT_VELOCITY_DP * safeDensity
        val cancelVel = FLING_CANCEL_VELOCITY_DP * safeDensity
        if (directedVelocityPxPerSec <= -cancelVel) return false
        if (directedVelocityPxPerSec >= commitVel && progress >= FLING_MIN_PROGRESS) return true
        return progress >= COMMIT_PROGRESS_THRESHOLD
    }

    /**
     * 计算 Cover 模式下顶层快照的水平位移像素（0 = 原位盖满，±width = 完全滑出）。
     */
    fun computeCoverOffsetPx(
        visualRevealFraction: Float,
        viewportWidth: Float,
        fromRightEdge: Boolean
    ): Float {
        val reveal = visualRevealFraction.coerceIn(0f, 1f)
        return if (fromRightEdge) -reveal * viewportWidth else reveal * viewportWidth
    }

    /**
     * 计算 Slide 模式下底层实时页与顶层快照无缝拼接的水平位移像素。
     */
    fun computeSlideUnderlayOffsetPx(
        visualRevealFraction: Float,
        viewportWidth: Float,
        fromRightEdge: Boolean,
    ): Float {
        val snapshotOffset = computeCoverOffsetPx(visualRevealFraction, viewportWidth, fromRightEdge)
        return if (fromRightEdge) snapshotOffset + viewportWidth else snapshotOffset - viewportWidth
    }

    /**
     * 计算拖拽释放后剩余动画时长（ms），按剩余距离与脱手速度平滑缩放。
     */
    fun computeSettleDurationMs(
        remainingFraction: Float,
        absVelocityPxPerSec: Float,
        viewportWidth: Float,
        minMs: Int = 130,
        maxMs: Int = 310,
        defaultMs: Int = 240
    ): Int {
        val clampedRemaining = remainingFraction.coerceIn(0f, 1f)
        if (clampedRemaining <= 0.001f) return minMs
        val remainingPx = clampedRemaining * viewportWidth.coerceAtLeast(1f)
        if (absVelocityPxPerSec < 120f) {
            return (defaultMs * (0.55f + 0.45f * clampedRemaining)).toInt().coerceIn(minMs, maxMs)
        }
        val velocityMs = ((remainingPx / absVelocityPxPerSec) * 1000f * 1.15f).toInt()
        return velocityMs.coerceIn(minMs, maxMs)
    }

    /**
     * 圆柱仿真卷页几何解算：
     * - 手指位于纵轴中段时折痕接近垂直，拖拽稳定不晃动；
     * - 手指靠近上下边角时平滑产生斜角卷页；
     * - 进度逼近 0 或 1 时倾角自动归零、半径与投影平滑收敛，保证入场和退场零硬切。
     */
    fun computeCurlGeometry(
        viewportWidth: Float,
        viewportHeight: Float,
        visualRevealFraction: Float,
        fromRightEdge: Boolean,
        anchorYFraction: Float
    ): CurlGeometry {
        val w = viewportWidth.coerceAtLeast(1f)
        val h = viewportHeight.coerceAtLeast(1f)
        val f = visualRevealFraction.coerceIn(0f, 1f)
        val yFrac = anchorYFraction.coerceIn(0.08f, 0.92f)

        val envelope = if (f == 1f) 0f else sin(f * PI).toFloat()
        val radius = minOf(w, h) * MAX_CURL_RADIUS_RATIO * envelope
        val centeredY = yFrac - 0.5f
        val effectiveOffset = when {
            abs(centeredY) <= CENTER_DEADZONE_HALF -> 0f
            centeredY > 0f -> (centeredY - CENTER_DEADZONE_HALF) / (0.5f - CENTER_DEADZONE_HALF)
            else -> (centeredY + CENTER_DEADZONE_HALF) / (0.5f - CENTER_DEADZONE_HALF)
        }.coerceIn(-1f, 1f)
        // 约束上下端点的横向差，长屏上拖动书角时折线两端也沿同一方向移动。
        val slope = effectiveOffset * minOf(MAX_CURL_SLOPE, MAX_CURL_EDGE_SPREAD * w / h) * envelope
        val inverseLength = 1f / sqrt(1f + slope * slope)
        val normalX = if (fromRightEdge) inverseLength else -inverseLength
        val normalY = slope * inverseLength

        // 进度定位的是可见纸边（d = radius），而折轴位于纸边内侧一个半径处。
        val travel = f * (w + 1f)
        val edgeAtCenter = if (fromRightEdge) w - travel else travel
        val foldOriginY = h * yFrac
        val foldOriginX = edgeAtCenter - (radius + (foldOriginY - h * 0.5f) * normalY) / normalX

        // 在 f 接近 0 或 1 的两端柔化投影强度，避免起手/落位瞬间出现阴影闪烁。
        val enterFade = (f / 0.06f).coerceIn(0f, 1f)
        val exitFade = ((1f - f) / 0.08f).coerceIn(0f, 1f)
        val shadowStrength = (enterFade * exitFade).coerceIn(0f, 1f)

        return CurlGeometry(
            foldOriginX = foldOriginX,
            foldOriginY = foldOriginY,
            foldNormalX = normalX,
            foldNormalY = normalY,
            radius = radius,
            shadowStrength = shadowStrength,
            visualRevealFraction = f
        )
    }
}
