package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ButtonGroup as M3ButtonGroup
import com.dollchestra.aperire.domain.system.AppearanceSettings
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// region 1. 入口与契约

private val ButtonItemHeight: Dp = 40.dp
private val IdealHorizontalPadding: Dp = 20.dp
private val IdealStartPaddingWithIcon: Dp = 16.dp
private val MinHorizontalPadding: Dp = 6.dp
private val ScrollableEdgeFadeWidth: Dp = 18.dp
private val ZeroContentPadding = PaddingValues(0.dp)
private val EdgeFadeOutColors = listOf(Color.Black, Color.Transparent)
private val EdgeFadeInColors = listOf(Color.Transparent, Color.Black)

enum class AperireButtonGroupVariant {
    Connected,
    Standard,
    Scrollable,
}

@Immutable
sealed interface AperireSwitchTransition {
    val clip: Boolean

    /** Material 3 Shared Axis X 两段式横向滑切，适合同构或轻中量内容。 */
    @Immutable
    data class SharedAxis(
        val slideRatio: Float = MotionTokens.DefaultSlideRatio,
        override val clip: Boolean = true,
    ) : AperireSwitchTransition

    /** 轻量两段式淡入淡出，适合结构异构的表单/面板。 */
    @Immutable
    data class Crossfade(
        override val clip: Boolean = true,
    ) : AperireSwitchTransition
}

internal fun AperireSwitchTransition.withClip(clip: Boolean): AperireSwitchTransition = when (this) {
    is AperireSwitchTransition.SharedAxis -> if (this.clip == clip) this else copy(clip = clip)
    is AperireSwitchTransition.Crossfade -> if (this.clip == clip) this else copy(clip = clip)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> AperireButtonGroup(
    items: List<T>,
    selectedItem: T?,
    onSelectItem: (T) -> Unit,
    modifier: Modifier = Modifier,
    variant: AperireButtonGroupVariant = AperireButtonGroupVariant.Connected,
    enabled: Boolean = true,
    minItemWidth: Dp? = null,
    maxItemWidth: Dp? = null,
    scrollState: ScrollState? = null,
    recenterSignal: Int = 0,
    itemIcon: ((T) -> ImageVector?)? = null,
    customIcon: (@Composable (T) -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    itemLabel: @Composable (T) -> String = { it.toString() },
) {
    if (items.isEmpty()) return

    when (variant) {
        AperireButtonGroupVariant.Connected -> {
            ConnectedButtonGroupRow(
                items = items,
                selectedItem = selectedItem,
                onSelectItem = onSelectItem,
                enabled = enabled,
                minItemWidth = minItemWidth,
                itemIcon = itemIcon,
                customIcon = customIcon,
                containerColor = containerColor,
                itemLabel = itemLabel,
                modifier = modifier,
            )
        }
        AperireButtonGroupVariant.Standard -> {
            StandardButtonGroupRow(
                items = items,
                selectedItem = selectedItem,
                onSelectItem = onSelectItem,
                enabled = enabled,
                scrollable = false,
                minItemWidth = minItemWidth,
                maxItemWidth = maxItemWidth,
                scrollState = null,
                itemIcon = itemIcon,
                customIcon = customIcon,
                containerColor = containerColor,
                itemLabel = itemLabel,
                modifier = modifier,
            )
        }
        AperireButtonGroupVariant.Scrollable -> {
            StandardButtonGroupRow(
                items = items,
                selectedItem = selectedItem,
                onSelectItem = onSelectItem,
                enabled = enabled,
                scrollable = true,
                minItemWidth = minItemWidth,
                maxItemWidth = maxItemWidth,
                scrollState = scrollState,
                recenterSignal = recenterSignal,
                itemIcon = itemIcon,
                customIcon = customIcon,
                containerColor = containerColor,
                itemLabel = itemLabel,
                modifier = modifier,
            )
        }
    }
}

/**
 * 按 [orderedItems] 物理顺序驱动的受控切换容器，支持可分档转场策略。
 */
@Composable
fun <T> AperireDirectionalSwitchContent(
    targetState: T,
    modifier: Modifier = Modifier,
    orderedItems: List<T> = emptyList(),
    transition: AperireSwitchTransition = AperireSwitchTransition.SharedAxis(),
    animateSize: Boolean = true,
    contentKey: (T) -> Any = { it ?: Unit },
    label: String = "directional_switch_content",
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            val sizeTransform = if (animateSize) {
                MotionTokens.expressiveSizeTransform(clip = transition.clip)
            } else {
                null
            }
            when (transition) {
                is AperireSwitchTransition.SharedAxis -> {
                    val direction = MotionTokens.resolveSlideDirection(
                        orderedItems = orderedItems,
                        initial = initialState,
                        target = targetState,
                    )
                    MotionTokens.horizontalSlideTransition(
                        direction = direction,
                        slideRatio = transition.slideRatio,
                        clip = transition.clip,
                        sizeTransform = sizeTransform,
                    )
                }
                is AperireSwitchTransition.Crossfade -> {
                    MotionTokens.crossfadeTransition(
                        clip = transition.clip,
                        sizeTransform = sizeTransform,
                    )
                }
            }
        },
        contentKey = contentKey,
        label = label,
        modifier = modifier,
    ) { state ->
        content(state)
    }
}

/** 将 [AperireButtonGroup] 与 [AperireDirectionalSwitchContent] 组合为一体式模式切换容器。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> AperireButtonGroupSwitcher(
    items: List<T>,
    selectedItem: T,
    onSelectItem: (T) -> Unit,
    modifier: Modifier = Modifier,
    buttonGroupModifier: Modifier = Modifier.fillMaxWidth(),
    contentModifier: Modifier = Modifier.fillMaxWidth(),
    variant: AperireButtonGroupVariant = AperireButtonGroupVariant.Connected,
    transition: AperireSwitchTransition = AperireSwitchTransition.SharedAxis(),
    contentSpacing: Dp = AperireListSpacing.BlockGap,
    itemLabel: @Composable (T) -> String = { it.toString() },
    content: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(contentSpacing),
    ) {
        AperireButtonGroup(
            items = items,
            selectedItem = selectedItem,
            onSelectItem = onSelectItem,
            variant = variant,
            itemLabel = itemLabel,
            modifier = buttonGroupModifier,
        )
        AperireDirectionalSwitchContent(
            targetState = selectedItem,
            orderedItems = items,
            transition = transition,
            modifier = contentModifier,
            content = content,
        )
    }
}

// endregion

// region 2. 按钮行布局

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> ConnectedButtonGroupRow(
    items: List<T>,
    selectedItem: T?,
    onSelectItem: (T) -> Unit,
    enabled: Boolean,
    minItemWidth: Dp?,
    itemIcon: ((T) -> ImageVector?)?,
    customIcon: (@Composable (T) -> Unit)?,
    containerColor: Color,
    itemLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
) {
    val count = items.size
    val toggleColors = defaultButtonGroupColors(containerColor)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        items.forEachIndexed { index, item ->
            val stableKey: Any = item ?: index
            key(stableKey) {
                val interactionSource = remember { MutableInteractionSource() }
                ButtonGroupToggleItem(
                    label = itemLabel(item),
                    selected = item == selectedItem,
                    enabled = enabled,
                    icon = itemIcon?.invoke(item),
                    customIcon = customIcon?.let { iconSlot -> { iconSlot(item) } },
                    onClick = { onSelectItem(item) },
                    interactionSource = interactionSource,
                    colors = toggleColors,
                    shapes = connectedButtonShapes(index, count),
                    softWrap = true,
                    modifier = Modifier
                        .then(if (minItemWidth != null) Modifier.defaultMinSize(minWidth = minItemWidth) else Modifier)
                        .weight(1f)
                        .height(ButtonItemHeight),
                )
            }
        }
    }
}

private class RecenterSignalTracker(var lastSignal: Int)

@Stable
private class ScrollableButtonGroupLayoutState {
    var viewportWidth by mutableIntStateOf(0)
    var contentWidth by mutableIntStateOf(0)
    var placedBoundsVersion by mutableIntStateOf(0)
    var explicitAlignNonce by mutableIntStateOf(0)
    val physicalBoundsByIndex = mutableMapOf<Int, ButtonGroupItemBounds>()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> StandardButtonGroupRow(
    items: List<T>,
    selectedItem: T?,
    onSelectItem: (T) -> Unit,
    enabled: Boolean,
    scrollable: Boolean,
    minItemWidth: Dp?,
    maxItemWidth: Dp?,
    scrollState: ScrollState?,
    itemIcon: ((T) -> ImageVector?)?,
    customIcon: (@Composable (T) -> Unit)?,
    containerColor: Color,
    itemLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    recenterSignal: Int = 0,
) {
    val toggleColors = defaultButtonGroupColors(containerColor)

    if (!scrollable) {
        // 解除外部 fillMaxWidth() 传入的紧约束（minWidth == maxWidth），避免 M3ButtonGroup 溢出重算时触发 Constraints 非法异常
        Box(modifier = modifier) {
            StandardButtonGroupContent(
                items = items,
                selectedItem = selectedItem,
                onSelectItem = onSelectItem,
                enabled = enabled,
                toggleColors = toggleColors,
                minItemWidth = minItemWidth,
                maxItemWidth = maxItemWidth,
                itemIcon = itemIcon,
                customIcon = customIcon,
                itemLabel = itemLabel,
            )
        }
        return
    }

    val resolvedScrollState = scrollState ?: rememberScrollState()
    val selectedIndex = items.indexOf(selectedItem)
    val layoutState = remember(items) { ScrollableButtonGroupLayoutState() }
    val recenterTracker = remember { RecenterSignalTracker(recenterSignal) }
    if (recenterSignal != recenterTracker.lastSignal) {
        recenterTracker.lastSignal = recenterSignal
        layoutState.explicitAlignNonce++
    }

    ScrollableButtonGroupAutoAlignEffect(
        scrollState = resolvedScrollState,
        itemsKey = items,
        selectedIndex = selectedIndex,
        layoutState = layoutState,
    )

    Box(
        modifier = modifier
            .onSizeChanged { layoutState.viewportWidth = it.width }
            .buttonGroupHorizontalEdgeFade(
                scrollState = resolvedScrollState,
                fadeWidth = ScrollableEdgeFadeWidth,
            )
            .horizontalScroll(resolvedScrollState),
    ) {
        StandardButtonGroupContent(
            items = items,
            selectedItem = selectedItem,
            onSelectItem = onSelectItem,
            enabled = enabled,
            toggleColors = toggleColors,
            minItemWidth = minItemWidth,
            maxItemWidth = maxItemWidth,
            itemIcon = itemIcon,
            customIcon = customIcon,
            itemLabel = itemLabel,
            onItemClick = { layoutState.explicitAlignNonce++ },
            onItemPlace = { index, left, right ->
                val existing = layoutState.physicalBoundsByIndex[index]
                if (existing == null) {
                    layoutState.physicalBoundsByIndex[index] = ButtonGroupItemBounds(left = left, right = right)
                    layoutState.placedBoundsVersion++
                } else if (existing.left != left || existing.right != right) {
                    layoutState.physicalBoundsByIndex[index] = ButtonGroupItemBounds(left = left, right = right)
                }
            },
            modifier = Modifier.onSizeChanged { layoutState.contentWidth = it.width },
        )
    }
}

@Composable
private fun ScrollableButtonGroupAutoAlignEffect(
    scrollState: ScrollState,
    itemsKey: Any,
    selectedIndex: Int,
    layoutState: ScrollableButtonGroupLayoutState,
) {
    val layoutDirection = LocalLayoutDirection.current
    val latestSelectedIndexState = rememberUpdatedState(selectedIndex)
    LaunchedEffect(scrollState, itemsKey, layoutState, layoutDirection) {
        var isUserDragging = false
        var lastHandledNonce = layoutState.explicitAlignNonce
        var hasAlignedOnce = false

        launch {
            scrollState.interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is DragInteraction.Start -> isUserDragging = true
                    is DragInteraction.Stop, is DragInteraction.Cancel -> isUserDragging = false
                }
            }
        }

        snapshotFlow {
            // 读取首次落位版本号以在初次布局完成后唤醒对齐，但不追踪按压 animateWidth 引起的后续坐标抖动
            val version = layoutState.placedBoundsVersion
            val targetIdx = latestSelectedIndexState.value
            if (version <= 0 || targetIdx < 0) return@snapshotFlow null
            if (layoutState.physicalBoundsByIndex[targetIdx] == null) return@snapshotFlow null
            val viewportWidth = layoutState.viewportWidth
            val contentWidth = layoutState.contentWidth
            if (viewportWidth <= 0 || contentWidth <= 0) return@snapshotFlow null
            val maxScroll = scrollState.maxValue
            if (maxScroll == Int.MAX_VALUE) return@snapshotFlow null
            ScrollableAlignRequest(
                targetIndex = targetIdx,
                viewportWidth = viewportWidth,
                contentWidth = contentWidth,
                maxScroll = maxScroll,
                nonce = layoutState.explicitAlignNonce,
            )
        }
            .distinctUntilChanged()
            .collectLatest { request ->
                if (request == null) return@collectLatest
                val bounds = layoutState.physicalBoundsByIndex[request.targetIndex] ?: return@collectLatest
                val isExplicitRequest = request.nonce != lastHandledNonce
                lastHandledNonce = request.nonce
                if (isUserDragging && !isExplicitRequest) return@collectLatest

                val targetScroll = resolveScrollableButtonGroupTargetPx(
                    physicalBounds = bounds,
                    contentWidth = request.contentWidth,
                    viewportWidth = request.viewportWidth,
                    maxScroll = request.maxScroll,
                    isRtl = layoutDirection == LayoutDirection.Rtl,
                )
                val shouldAnimate = hasAlignedOnce
                hasAlignedOnce = true

                if (scrollState.value == targetScroll) return@collectLatest
                if (shouldAnimate) {
                    scrollState.animateScrollTo(
                        value = targetScroll,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                    )
                } else {
                    scrollState.scrollTo(targetScroll)
                }
            }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> StandardButtonGroupContent(
    items: List<T>,
    selectedItem: T?,
    onSelectItem: (T) -> Unit,
    enabled: Boolean,
    toggleColors: ToggleButtonColors,
    minItemWidth: Dp?,
    maxItemWidth: Dp?,
    itemIcon: ((T) -> ImageVector?)?,
    customIcon: (@Composable (T) -> Unit)?,
    itemLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    onItemClick: (() -> Unit)? = null,
    onItemPlace: ((index: Int, left: Int, right: Int) -> Unit)? = null,
) {
    ButtonGroup(
        overflowIndicator = {},
        expandedRatio = ButtonGroupDefaults.ExpandedRatio,
        horizontalArrangement = ButtonGroupDefaults.HorizontalArrangement,
        modifier = modifier,
    ) {
        items.forEachIndexed { index, item ->
            customItem(
                buttonGroupContent = {
                    val stableKey: Any = item ?: index
                    key(stableKey) {
                        val interactionSource = remember { MutableInteractionSource() }
                        val resolvedIcon = itemIcon?.invoke(item)
                        val hasAnyIcon = resolvedIcon != null || customIcon != null
                        val idealStart = if (hasAnyIcon) IdealStartPaddingWithIcon else IdealHorizontalPadding
                        // 将压缩预算对齐到可弹性收缩的留白余量，保证相邻挤压时先吸收留白而不截断文本
                        val compressionLimit =
                            (idealStart - MinHorizontalPadding).coerceAtLeast(0.dp) +
                                (IdealHorizontalPadding - MinHorizontalPadding).coerceAtLeast(0.dp)
                        ButtonGroupToggleItem(
                            label = itemLabel(item),
                            selected = item == selectedItem,
                            enabled = enabled,
                            icon = resolvedIcon,
                            customIcon = customIcon?.let { iconSlot -> { iconSlot(item) } },
                            onClick = {
                                onItemClick?.invoke()
                                onSelectItem(item)
                            },
                            interactionSource = interactionSource,
                            colors = toggleColors,
                            shapes = null,
                            softWrap = false,
                            modifier = Modifier
                                .animateWidth(interactionSource = interactionSource, compressionLimit = compressionLimit)
                                .then(
                                    if (onItemPlace != null) {
                                        Modifier.onPlaced { coordinates ->
                                            val left = coordinates.positionInParent().x.roundToInt()
                                            onItemPlace(index, left, left + coordinates.size.width)
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(
                                    if (minItemWidth != null) {
                                        Modifier.defaultMinSize(minWidth = minItemWidth)
                                    } else {
                                        Modifier
                                    },
                                )
                                .then(
                                    if (maxItemWidth != null) {
                                        Modifier.widthIn(max = maxItemWidth)
                                    } else {
                                        Modifier
                                    },
                                )
                                .height(ButtonItemHeight),
                        )
                    }
                },
                menuContent = {},
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ButtonGroupToggleItem(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    icon: ImageVector?,
    customIcon: (@Composable () -> Unit)?,
    onClick: () -> Unit,
    interactionSource: MutableInteractionSource,
    colors: ToggleButtonColors,
    shapes: ToggleButtonShapes?,
    softWrap: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val resolvedShapes = shapes ?: ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)
    ToggleButton(
        checked = selected,
        onCheckedChange = {
            if (enabled) {
                haptics.click()
                onClick()
            }
        },
        shapes = resolvedShapes,
        interactionSource = interactionSource,
        enabled = enabled,
        contentPadding = ZeroContentPadding,
        colors = colors,
        modifier = modifier,
    ) {
        ButtonGroupItemContent(
            label = label,
            selected = selected,
            icon = icon,
            customIcon = customIcon,
            softWrap = softWrap,
        )
    }
}

// endregion

// region 3. 按钮视觉与弹性留白容器

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun defaultButtonGroupColors(
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
) = ToggleButtonDefaults.colors(
    containerColor = containerColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    disabledContainerColor = containerColor.copy(alpha = 0.12f),
    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ButtonGroupItemContent(
    label: String,
    selected: Boolean,
    icon: ImageVector?,
    customIcon: (@Composable () -> Unit)?,
    softWrap: Boolean,
) {
    val hasAnyIcon = icon != null || customIcon != null
    val idealStart = if (hasAnyIcon) IdealStartPaddingWithIcon else IdealHorizontalPadding
    FlexiblePaddingContent(
        idealStartPadding = idealStart,
        idealEndPadding = IdealHorizontalPadding,
        minHorizontalPadding = MinHorizontalPadding,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (customIcon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                ) {
                    customIcon()
                }
                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = softWrap,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 优先收缩左右留白而非压缩文本的弹性容器：静止态上报含理想留白的自然宽度，
 * 当外框被挤压或字重加粗时优先吃掉两侧留白，仅在触及 [minHorizontalPadding] 底线后才约束内部内容。
 */
@Composable
private fun FlexiblePaddingContent(
    idealStartPadding: Dp,
    idealEndPadding: Dp,
    minHorizontalPadding: Dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, constraints ->
        val child = measurables.firstOrNull() ?: return@Layout layout(0, 0) {}
        val idealStartPx = idealStartPadding.roundToPx()
        val idealEndPx = idealEndPadding.roundToPx()
        val minPadPx = minHorizontalPadding.roundToPx()

        val contentMaxWidth = resolveFlexibleContentMaxWidth(
            availableMaxWidth = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            minPaddingPx = minPadPx,
        )
        val placeable = child.measure(
            constraints.copy(minWidth = 0, maxWidth = contentMaxWidth),
        )
        val (layoutWidth, startOffset) = resolveFlexibleHorizontalLayout(
            availableMinWidth = constraints.minWidth,
            availableMaxWidth = constraints.maxWidth,
            hasBoundedWidth = constraints.hasBoundedWidth,
            contentWidth = placeable.width,
            idealStartPx = idealStartPx,
            idealEndPx = idealEndPx,
        )
        val layoutHeight = constraints.constrainHeight(placeable.height)
        layout(layoutWidth, layoutHeight) {
            placeable.placeRelative(
                x = startOffset,
                y = (layoutHeight - placeable.height) / 2,
            )
        }
    }
}

// endregion

// region 4. 辅助契约与纯函数计算

private fun Modifier.buttonGroupHorizontalEdgeFade(
    scrollState: ScrollState,
    fadeWidth: Dp,
): Modifier = this
    .graphicsLayer {
        val maxScroll = scrollState.maxValue
        compositingStrategy = if (maxScroll != Int.MAX_VALUE && maxScroll > 0) {
            CompositingStrategy.Offscreen
        } else {
            CompositingStrategy.Auto
        }
    }
    .drawWithCache {
        val fadeWidthPx = fadeWidth.toPx().coerceAtMost(size.width / 2f)
        if (fadeWidthPx <= 0f || size.height <= 0f) {
            return@drawWithCache onDrawWithContent { drawContent() }
        }
        val leftBrush = Brush.horizontalGradient(
            colors = EdgeFadeOutColors,
            startX = 0f,
            endX = fadeWidthPx,
        )
        val rightStartX = size.width - fadeWidthPx
        val rightBrush = Brush.horizontalGradient(
            colors = EdgeFadeInColors,
            startX = rightStartX,
            endX = size.width,
        )
        val edgeSize = Size(fadeWidthPx, size.height)
        val rightTopLeft = Offset(rightStartX, 0f)

        onDrawWithContent {
            drawContent()
            val maxScroll = scrollState.maxValue
            if (maxScroll == Int.MAX_VALUE || maxScroll <= 0) return@onDrawWithContent

            val scrollVal = scrollState.value
            val startRatio = if (scrollVal > 0) (scrollVal / fadeWidthPx).coerceIn(0f, 1f) else 0f
            val endRatio = if (maxScroll > scrollVal) ((maxScroll - scrollVal) / fadeWidthPx).coerceIn(0f, 1f) else 0f
            val isRtl = layoutDirection == LayoutDirection.Rtl
            val leftAlpha = if (isRtl) endRatio else startRatio
            val rightAlpha = if (isRtl) startRatio else endRatio

            if (leftAlpha > 0.001f) {
                drawRect(
                    brush = leftBrush,
                    topLeft = Offset.Zero,
                    size = edgeSize,
                    alpha = leftAlpha,
                    blendMode = BlendMode.DstOut,
                )
            }
            if (rightAlpha > 0.001f) {
                drawRect(
                    brush = rightBrush,
                    topLeft = rightTopLeft,
                    size = edgeSize,
                    alpha = rightAlpha,
                    blendMode = BlendMode.DstOut,
                )
            }
        }
    }

internal data class ButtonGroupItemBounds(
    val left: Int,
    val right: Int,
)

internal fun resolveScrollableButtonGroupTargetPx(
    physicalBounds: ButtonGroupItemBounds,
    contentWidth: Int,
    viewportWidth: Int,
    maxScroll: Int,
    isRtl: Boolean = false,
): Int {
    if (viewportWidth <= 0 || maxScroll <= 0) return 0
    val logicalLeft = if (isRtl) contentWidth - physicalBounds.right else physicalBounds.left
    val logicalRight = if (isRtl) contentWidth - physicalBounds.left else physicalBounds.right
    val itemWidth = logicalRight - logicalLeft
    val target = if (itemWidth >= viewportWidth) {
        logicalLeft
    } else {
        logicalLeft + itemWidth / 2 - viewportWidth / 2
    }
    return target.coerceIn(0, maxScroll)
}

private data class ScrollableAlignRequest(
    val targetIndex: Int,
    val viewportWidth: Int,
    val contentWidth: Int,
    val maxScroll: Int,
    val nonce: Int,
)

internal fun resolveFlexibleContentMaxWidth(
    availableMaxWidth: Int,
    hasBoundedWidth: Boolean,
    minPaddingPx: Int,
): Int = if (hasBoundedWidth) {
    (availableMaxWidth - minPaddingPx * 2).coerceAtLeast(0)
} else {
    Constraints.Infinity
}

internal fun resolveFlexibleHorizontalLayout(
    availableMinWidth: Int,
    availableMaxWidth: Int,
    hasBoundedWidth: Boolean,
    contentWidth: Int,
    idealStartPx: Int,
    idealEndPx: Int,
): Pair<Int, Int> {
    val idealTotal = idealStartPx + idealEndPx
    val desiredWidth = contentWidth + idealTotal
    val layoutWidth = if (hasBoundedWidth) {
        desiredWidth.coerceIn(availableMinWidth, availableMaxWidth)
    } else {
        desiredWidth.coerceAtLeast(availableMinWidth)
    }
    val extraSpace = (layoutWidth - contentWidth).coerceAtLeast(0)
    val startOffset = if (idealTotal > 0) {
        (extraSpace.toFloat() * idealStartPx / idealTotal).roundToInt()
    } else {
        extraSpace / 2
    }
    return layoutWidth to startOffset
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun connectedButtonShapes(index: Int, count: Int): ToggleButtonShapes = when {
    count <= 1 -> ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)
    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
    index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
}

// endregion

@Preview(name = "Connected Button Group - Normal", showBackground = true)
@Composable
private fun ConnectedButtonGroupPreview() {
    AperireTheme {
        var selectedMode by remember { mutableStateOf(DarkModePreference.System) }
        Box(modifier = Modifier.padding(16.dp)) {
            AperireButtonGroup(
                items = DarkModePreference.entries,
                selectedItem = selectedMode,
                onSelectItem = { selectedMode = it },
                variant = AperireButtonGroupVariant.Connected,
                itemIcon = {
                    when (it) {
                        DarkModePreference.System -> AperireIcons.Routine
                        DarkModePreference.Light -> AperireIcons.LightMode
                        DarkModePreference.Dark -> AperireIcons.DarkMode
                    }
                },
                itemLabel = {
                    when (it) {
                        DarkModePreference.System -> "自动"
                        DarkModePreference.Light -> "浅色"
                        DarkModePreference.Dark -> "深色"
                    }
                },
            )
        }
    }
}

@Preview(name = "Standard Button Group - Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StandardButtonGroupDarkPreview() {
    AperireTheme(appearanceSettings = AppearanceSettings(darkMode = DarkModePreference.Dark)) {
        val options = remember { listOf("默认", "紧凑", "舒缓") }
        var selected by remember { mutableStateOf("紧凑") }
        Box(modifier = Modifier.padding(16.dp)) {
            AperireButtonGroup(
                items = options,
                selectedItem = selected,
                onSelectItem = { selected = it },
                variant = AperireButtonGroupVariant.Standard,
            )
        }
    }
}
