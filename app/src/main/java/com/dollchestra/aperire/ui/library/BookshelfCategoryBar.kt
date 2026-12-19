package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.DockShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor

object CategoryDockMetrics {
    val Height: Dp = 38.dp
    val VerticalPadding: Dp = 4.dp
    val SlotHeight: Dp = Height + VerticalPadding * 2
}

/**
 * 书架悬浮分类坞，支持单行惯性滑动切换与平移动态指示器。
 */
@Composable
fun BookshelfCategoryFloatingDock(
    categories: List<BookshelfCategory>,
    selectedCategory: BookshelfCategory,
    onCategorySelect: (BookshelfCategory) -> Unit,
    modifier: Modifier = Modifier,
    counts: Map<String, Int> = emptyMap(),
    pagerPositionProvider: (() -> Float)? = null,
) {
    // 当前选中项 key，供测量回调判断是否需要更新指示器目标（避免回调闭包持有旧值，且在分类改名后仍可稳定追踪）
    val currentSelectionKey by rememberUpdatedState(selectedCategory.key)
    val measuredBounds = remember { mutableMapOf<String, Rect>() }
    var indicatorTarget by remember { mutableStateOf<Rect?>(null) }

    // 切换选中项或分类列表刷新时同步裁剪失效边界并更新指示器目标
    LaunchedEffect(selectedCategory.key, categories) {
        val validKeys = categories.mapTo(HashSet(categories.size)) { it.key }
        measuredBounds.keys.retainAll(validKeys)
        measuredBounds[selectedCategory.key]?.let { indicatorTarget = it }
    }

    val scrollState = rememberScrollState()
    var viewportWidth by remember { mutableIntStateOf(0) }
    val indicatorState = rememberCategoryDockIndicatorState(
        indicatorTarget = indicatorTarget,
        viewportWidth = viewportWidth,
        scrollState = scrollState,
        isPagerDriven = pagerPositionProvider != null,
    )

    val density = LocalDensity.current
    val edgeFadeMaxPx = with(density) { 10.dp.toPx() }
    val indicatorColor = MaterialTheme.colorScheme.primaryContainer
    val dockBgColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Surface(
        shape = DockShape,
        color = dockBgColor,
        modifier = modifier
            .fillMaxWidth()
            .height(CategoryDockMetrics.Height)
            .aperireDropShadow(shape = DockShape, level = AperireShadowLevel.Panel)
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
                .onSizeChanged { viewportWidth = it.width }
                .categoryDockEdgeFade(
                    scrollState = scrollState,
                    dockBgColor = dockBgColor,
                    leftMaxFadePx = edgeFadeMaxPx,
                    rightMaxFadePx = edgeFadeMaxPx,
                )
                .horizontalScroll(scrollState)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .drawBehind {
                    val alpha = indicatorState.alphaProvider()
                    if (alpha <= 0.001f) return@drawBehind
                    val rect = resolveCategoryDockIndicatorRect(
                        categories = categories,
                        measuredBounds = measuredBounds,
                        pagerPosition = pagerPositionProvider?.invoke(),
                        fallbackTarget = indicatorTarget,
                        fallbackX = indicatorState.fallbackX(indicatorTarget),
                        fallbackWidth = indicatorState.fallbackWidth(indicatorTarget),
                    ) ?: return@drawBehind
                    drawRoundRect(
                        color = indicatorColor.copy(alpha = alpha),
                        topLeft = Offset(rect.left, rect.top),
                        size = Size(rect.width, rect.height),
                        cornerRadius = CornerRadius(rect.height / 2f)
                    )
                }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.selectableGroup()
            ) {
                categories.forEach { category ->
                    ExpressiveCategoryDockItem(
                        label = category.displayName(),
                        count = counts[category.key],
                        isSelected = category.key == selectedCategory.key,
                        onClick = { onCategorySelect(category) },
                        onBoundsMeasured = { bounds ->
                            if (measuredBounds[category.key] != bounds) {
                                measuredBounds[category.key] = bounds
                                if (category.key == currentSelectionKey) indicatorTarget = bounds
                            }
                        }
                    )
                }
            }
        }
    }
}

private class CategoryDockIndicatorState(
    val alphaProvider: () -> Float,
    private val indicatorX: Animatable<Float, *>?,
    private val indicatorWidth: Animatable<Float, *>?,
) {
    fun fallbackX(target: Rect?): Float = indicatorX?.value ?: target?.left ?: 0f
    fun fallbackWidth(target: Rect?): Float = indicatorWidth?.value ?: target?.width ?: 0f
}

@Composable
private fun rememberCategoryDockIndicatorState(
    indicatorTarget: Rect?,
    viewportWidth: Int,
    scrollState: androidx.compose.foundation.ScrollState,
    isPagerDriven: Boolean,
): CategoryDockIndicatorState {
    val indicatorX = remember(isPagerDriven) { if (isPagerDriven) null else Animatable(0f) }
    val indicatorWidth = remember(isPagerDriven) { if (isPagerDriven) null else Animatable(0f) }
    var hasPositionedIndicator by remember { mutableStateOf(false) }

    val indicatorAlphaState = animateFloatAsState(
        targetValue = if (hasPositionedIndicator) 1f else 0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "cat_dock_indicator_alpha"
    )

    LaunchedEffect(indicatorTarget, viewportWidth, isPagerDriven) {
        val target = indicatorTarget ?: return@LaunchedEffect
        val targetScroll = if (viewportWidth > 0 && scrollState.maxValue > 0) {
            (target.center.x - viewportWidth / 2f).coerceIn(0f, scrollState.maxValue.toFloat()).toInt()
        } else {
            null
        }
        if (hasPositionedIndicator) {
            coroutineScope {
                if (indicatorX != null && indicatorWidth != null) {
                    launch { indicatorX.animateTo(target.left, MotionTokens.smoothPlacement()) }
                    launch { indicatorWidth.animateTo(target.width, MotionTokens.smoothPlacement()) }
                }
                if (targetScroll != null) {
                    launch { scrollState.animateScrollTo(targetScroll, MotionTokens.SmoothPlacementFloat) }
                }
            }
        } else {
            indicatorX?.snapTo(target.left)
            indicatorWidth?.snapTo(target.width)
            hasPositionedIndicator = true
            if (targetScroll != null) {
                scrollState.scrollTo(targetScroll)
            }
        }
    }

    return remember(indicatorAlphaState, indicatorX, indicatorWidth) {
        CategoryDockIndicatorState(
            alphaProvider = { indicatorAlphaState.value },
            indicatorX = indicatorX,
            indicatorWidth = indicatorWidth,
        )
    }
}

/**
 * 单个纯文字分类选项（背景由父级共享指示器绘制，此处仅承载文字与按压反馈）
 */
@Composable
private fun ExpressiveCategoryDockItem(
    label: String,
    count: Int?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onBoundsMeasured: (Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // 单一选中进度延迟至 Draw/ColorProducer 阶段求值，消除分类切换期间 120Hz 组合重组。
    val selectionProgressState = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "cat_dock_item_selection"
    )
    val colors = MaterialTheme.colorScheme
    val unselectedContentColor = colors.onSurfaceVariant
    val selectedContentColor = colors.onPrimaryContainer
    val unselectedCountBg = colors.secondary
    val selectedCountBg = colors.onPrimaryContainer
    val unselectedCountFg = colors.onSecondary
    val selectedCountFg = colors.primaryContainer

    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1.0f,
        animationSpec = MotionTokens.SnappyToggleFloat,
        label = "cat_dock_item_press"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(30.dp)
            .graphicsLayer {
                val scale = pressScaleState.value
                scaleX = scale
                scaleY = scale
            }
            .onPlaced { onBoundsMeasured(it.boundsInParent()) }
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = {
                    haptics.click()
                    onClick()
                }
            )
            .semantics {
                if (count != null) {
                    contentDescription = "$label, $count"
                }
            }
            .padding(horizontal = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            BasicText(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = { lerp(unselectedContentColor, selectedContentColor, selectionProgressState.value) },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible
            )

            if (count != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .drawBehind {
                            val radius = size.height / 2f
                            drawRoundRect(
                                color = lerp(unselectedCountBg, selectedCountBg, selectionProgressState.value),
                                cornerRadius = CornerRadius(radius, radius),
                            )
                        }
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    BasicText(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = { lerp(unselectedCountFg, selectedCountFg, selectionProgressState.value) },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookshelfCategory.displayName(): String = when (this) {
    BookshelfCategory.All -> stringResource(R.string.bookshelf_category_all)
    is BookshelfCategory.Custom -> this.name
}

private fun Modifier.categoryDockEdgeFade(
    scrollState: androidx.compose.foundation.ScrollState,
    dockBgColor: Color,
    leftMaxFadePx: Float,
    rightMaxFadePx: Float,
): Modifier = drawWithCache {
    val leftFadeBrush = Brush.horizontalGradient(
        colors = listOf(dockBgColor, Color.Transparent),
        startX = 0f,
        endX = leftMaxFadePx,
    )
    val rightFadeBrush = Brush.horizontalGradient(
        colors = listOf(Color.Transparent, dockBgColor),
        startX = 0f,
        endX = rightMaxFadePx,
    )
    onDrawWithContent {
        drawContent()
        val scrollVal = scrollState.value
        val maxScroll = scrollState.maxValue
        val leftFade = if (scrollVal > 0) minOf(scrollVal.toFloat(), leftMaxFadePx) else 0f
        val rightFade = if (maxScroll > scrollVal) minOf((maxScroll - scrollVal).toFloat(), rightMaxFadePx) else 0f

        if (leftFade > 0f) {
            withTransform({
                scale(scaleX = leftFade / leftMaxFadePx, scaleY = 1f, pivot = Offset.Zero)
            }) {
                drawRect(brush = leftFadeBrush, topLeft = Offset.Zero, size = Size(leftMaxFadePx, size.height))
            }
        }
        if (rightFade > 0f) {
            withTransform({
                translate(left = size.width - rightFade)
                scale(scaleX = rightFade / rightMaxFadePx, scaleY = 1f, pivot = Offset.Zero)
            }) {
                drawRect(brush = rightFadeBrush, topLeft = Offset.Zero, size = Size(rightMaxFadePx, size.height))
            }
        }
    }
}

private fun resolveCategoryDockIndicatorRect(
    categories: List<BookshelfCategory>,
    measuredBounds: Map<String, Rect>,
    pagerPosition: Float?,
    fallbackTarget: Rect?,
    fallbackX: Float,
    fallbackWidth: Float,
): Rect? {
    if (pagerPosition != null && categories.isNotEmpty()) {
        val maxIdx = categories.lastIndex
        val clamped = pagerPosition.coerceIn(0f, maxIdx.toFloat())
        val leftIdx = floor(clamped).toInt().coerceIn(0, maxIdx)
        val rightIdx = ceil(clamped).toInt().coerceIn(0, maxIdx)
        val fraction = (clamped - leftIdx).coerceIn(0f, 1f)
        val leftBounds = measuredBounds[categories[leftIdx].key]
        val rightBounds = measuredBounds[categories[rightIdx].key]
        if (leftBounds != null && rightBounds != null) {
            val left = lerpFloat(leftBounds.left, rightBounds.left, fraction)
            val top = lerpFloat(leftBounds.top, rightBounds.top, fraction)
            val width = lerpFloat(leftBounds.width, rightBounds.width, fraction)
            val height = lerpFloat(leftBounds.height, rightBounds.height, fraction)
            return Rect(left = left, top = top, right = left + width, bottom = top + height)
        }
    }
    val target = fallbackTarget ?: return null
    return Rect(left = fallbackX, top = target.top, right = fallbackX + fallbackWidth, bottom = target.bottom)
}

@Preview(name = "Bookshelf Category Floating Dock Preview", showBackground = true)
@Composable
private fun BookshelfCategoryFloatingDockPreview() {
    AperireTheme {
        BookshelfCategoryFloatingDock(
            categories = listOf(
                BookshelfCategory.All,
                BookshelfCategory.Custom(1L, "轻小说"),
                BookshelfCategory.Custom(2L, "文学")
            ),
            selectedCategory = BookshelfCategory.All,
            onCategorySelect = {},
            counts = mapOf(BookshelfCategory.All.key to 42)
        )
    }
}
