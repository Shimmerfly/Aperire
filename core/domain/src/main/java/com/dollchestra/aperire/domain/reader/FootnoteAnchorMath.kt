package com.dollchestra.aperire.domain.reader

import kotlin.math.min

/**
 * 弹注锚定悬浮纸签卡的视口几何布局算子。
 *
 * 优先在注标正下方展开以保持自上而下的阅读视线连续性；下方空间不足时自动翻转至上方，
 * 并在两端空间均有限时择大侧裁剪最大高度。无有效锚点时回退为居中偏下浮卡。
 */
object FootnoteAnchorMath {

    enum class Placement {
        ABOVE,
        BELOW,
        CENTER
    }

    data class AnchorBox(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val centerX: Float get() = (left + right) * 0.5f
        val isValid: Boolean get() = right > left && bottom > top
    }

    data class PopoverLayout(
        val x: Float,
        val y: Float,
        val width: Float,
        val bodyMaxHeight: Float,
        val totalHeight: Float,
        val placement: Placement,
        val caretCenterXInCard: Float,
        val hasCaret: Boolean
    )

    fun calculateLayout(
        anchor: AnchorBox?,
        measuredBodyWidthPx: Float,
        measuredBodyHeightPx: Float,
        minWidthPx: Float,
        maxWidthPx: Float,
        caretHeightPx: Float,
        caretEdgePaddingPx: Float,
        anchorGapPx: Float,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        topSafeInsetPx: Float,
        bottomSafeInsetPx: Float,
        horizontalMarginPx: Float,
        verticalMarginPx: Float,
        maxHeightFraction: Float = 0.42f,
        minBodyMaxHeightPx: Float = 0f
    ): PopoverLayout {
        val safeLeft = horizontalMarginPx
        val safeRight = (viewportWidthPx - horizontalMarginPx).coerceAtLeast(safeLeft + 1f)
        val safeWidth = (safeRight - safeLeft).coerceAtLeast(1f)
        val effectiveMaxWidth = min(maxWidthPx, safeWidth).coerceAtLeast(1f)
        val effectiveMinWidth = min(minWidthPx, effectiveMaxWidth)
        val cardWidth = measuredBodyWidthPx.coerceIn(effectiveMinWidth, effectiveMaxWidth)

        val safeTop = topSafeInsetPx + verticalMarginPx
        val safeBottom = (viewportHeightPx - bottomSafeInsetPx - verticalMarginPx).coerceAtLeast(safeTop + 1f)
        val safeHeight = (safeBottom - safeTop).coerceAtLeast(1f)
        val globalBodyMaxHeight = (viewportHeightPx * maxHeightFraction).coerceAtMost(safeHeight)
        val clampedMinBodyCap = min(minBodyMaxHeightPx, safeHeight)

        val hasValidAnchor = anchor != null &&
            anchor.isValid &&
            anchor.bottom >= safeTop - anchorGapPx &&
            anchor.top <= safeBottom + anchorGapPx

        if (!hasValidAnchor) {
            val bodyMaxHeight = globalBodyMaxHeight.coerceAtLeast(clampedMinBodyCap).coerceAtMost(safeHeight)
            val bodyHeight = measuredBodyHeightPx.coerceIn(0f, bodyMaxHeight)
            val x = (safeLeft + (safeWidth - cardWidth) * 0.5f).coerceIn(safeLeft, (safeRight - cardWidth).coerceAtLeast(safeLeft))
            val y = (safeTop + (safeHeight - bodyHeight) * 0.62f).coerceIn(safeTop, (safeBottom - bodyHeight).coerceAtLeast(safeTop))
            return PopoverLayout(
                x = x,
                y = y,
                width = cardWidth,
                bodyMaxHeight = bodyMaxHeight,
                totalHeight = bodyHeight,
                placement = Placement.CENTER,
                caretCenterXInCard = cardWidth * 0.5f,
                hasCaret = false
            )
        }

        val spaceBelow = (safeBottom - (anchor.bottom + anchorGapPx)).coerceAtLeast(0f)
        val spaceAbove = ((anchor.top - anchorGapPx) - safeTop).coerceAtLeast(0f)
        val desiredBodyHeight = measuredBodyHeightPx.coerceAtMost(globalBodyMaxHeight)
        val desiredTotalHeight = desiredBodyHeight + caretHeightPx

        val placement = when {
            spaceBelow >= desiredTotalHeight -> Placement.BELOW
            spaceAbove >= desiredTotalHeight -> Placement.ABOVE
            spaceBelow >= spaceAbove -> Placement.BELOW
            else -> Placement.ABOVE
        }

        val availableTotalOnSide = if (placement == Placement.BELOW) spaceBelow else spaceAbove
        val sideBodyCap = (availableTotalOnSide - caretHeightPx).coerceAtLeast(0f)
        val maxBodyForViewport = (safeHeight - caretHeightPx).coerceAtLeast(1f)
        val bodyMaxHeight = min(globalBodyMaxHeight, sideBodyCap)
            .coerceAtLeast(min(clampedMinBodyCap, maxBodyForViewport))
            .coerceAtMost(maxBodyForViewport)
        val actualBodyHeight = measuredBodyHeightPx.coerceIn(0f, bodyMaxHeight)
        val totalHeight = actualBodyHeight + caretHeightPx

        val preferredLeft = anchor.centerX - cardWidth * 0.5f
        val maxLeft = (safeRight - cardWidth).coerceAtLeast(safeLeft)
        val x = preferredLeft.coerceIn(safeLeft, maxLeft)

        val maxTop = (safeBottom - totalHeight).coerceAtLeast(safeTop)
        val y = when (placement) {
            Placement.BELOW -> (anchor.bottom + anchorGapPx).coerceIn(safeTop, maxTop)
            Placement.ABOVE -> (anchor.top - anchorGapPx - totalHeight).coerceIn(safeTop, maxTop)
            Placement.CENTER -> (safeTop + (safeHeight - totalHeight) * 0.62f).coerceIn(safeTop, maxTop)
        }

        val clampedEdgePadding = caretEdgePaddingPx.coerceAtMost(cardWidth * 0.5f)
        val caretCenterXInCard = (anchor.centerX - x).coerceIn(
            clampedEdgePadding,
            (cardWidth - clampedEdgePadding).coerceAtLeast(clampedEdgePadding)
        )

        return PopoverLayout(
            x = x,
            y = y,
            width = cardWidth,
            bodyMaxHeight = bodyMaxHeight,
            totalHeight = totalHeight,
            placement = placement,
            caretCenterXInCard = caretCenterXInCard,
            hasCaret = true
        )
    }
}
