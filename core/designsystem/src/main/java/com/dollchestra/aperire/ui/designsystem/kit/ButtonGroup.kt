package com.dollchestra.aperire.ui.designsystem.kit

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.roundToInt

// region 1. 入口与契约

private val ButtonItemHeight: Dp = 40.dp
private val IdealHorizontalPadding: Dp = 20.dp
private val IdealStartPaddingWithIcon: Dp = 16.dp
private val MinHorizontalPadding: Dp = 6.dp
private val ScrollableEdgeFadeWidth: Dp = 18.dp
private val ZeroContentPadding = PaddingValues(0.dp)

enum class ButtonGroupVariant {
    Connected,
    Standard,
    Scrollable,
}

enum class SwitchSizeMode {
    Smooth,
    Snappy,
}

@Immutable
sealed interface SwitchTransition {
    val sizeMode: SwitchSizeMode
    val clip: Boolean

    /** Material 3 Shared Axis X 两段式横向滑切，适合同构或轻中量内容。 */
    @Immutable
    data class SharedAxis(
        val slideRatio: Float = MotionTokens.DefaultSlideRatio,
        override val sizeMode: SwitchSizeMode = SwitchSizeMode.Smooth,
        override val clip: Boolean = true,
    ) : SwitchTransition

    /** 轻量两段式淡入淡出，适合结构异构的表单/面板。 */
    @Immutable
    data class Crossfade(
        override val sizeMode: SwitchSizeMode = SwitchSizeMode.Snappy,
        override val clip: Boolean = true,
    ) : SwitchTransition
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ButtonGroup(
    items: List<T>,
    selectedItem: T?,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    enabled: Boolean = true,
    itemEnabled: (T) -> Boolean = { true },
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

    val itemDataList = items.map { item ->
        ButtonGroupItemData(
            label = itemLabel(item),
            selected = item == selectedItem,
            onClick = { onItemSelected(item) },
            icon = itemIcon?.invoke(item),
            customIcon = customIcon?.let { iconContent -> { iconContent(item) } },
            enabled = enabled && itemEnabled(item),
            key = item,
        )
    }

    val groupRow: @Composable (Modifier) -> Unit = { rowModifier ->
        when (variant) {
            ButtonGroupVariant.Connected -> {
                ConnectedButtonGroupRow(
                    items = itemDataList,
                    minItemWidth = minItemWidth,
                    containerColor = containerColor,
                    modifier = rowModifier,
                )
            }
            ButtonGroupVariant.Standard -> {
                StandardButtonGroupRow(
                    items = itemDataList,
                    scrollable = false,
                    minItemWidth = minItemWidth,
                    maxItemWidth = maxItemWidth,
                    scrollState = null,
                    containerColor = containerColor,
                    modifier = rowModifier,
                )
            }
            ButtonGroupVariant.Scrollable -> {
                StandardButtonGroupRow(
                    items = itemDataList,
                    scrollable = true,
                    minItemWidth = minItemWidth,
                    maxItemWidth = maxItemWidth,
                    scrollState = scrollState,
                    recenterSignal = recenterSignal,
                    containerColor = containerColor,
                    modifier = rowModifier,
                )
            }
        }
    }

    if (!title.isNullOrEmpty()) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
            )
            groupRow(Modifier)
        }
    } else {
        groupRow(modifier)
    }
}

/**
 * 按 [orderedItems] 物理顺序驱动的受控切换容器，支持可分档转场策略。
 */
@Composable
fun <T> DirectionalSwitchContent(
    targetState: T,
    orderedItems: List<T>,
    modifier: Modifier = Modifier,
    transition: SwitchTransition = SwitchTransition.SharedAxis(),
    contentKey: (T) -> Any = { it ?: Unit },
    label: String = "directional_switch_content",
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            val sizeSpec = transition.sizeMode.toIntSizeSpec()
            when (transition) {
                is SwitchTransition.SharedAxis -> {
                    val direction = MotionTokens.resolveSlideDirection(
                        orderedItems = orderedItems,
                        initial = initialState,
                        target = targetState,
                    )
                    MotionTokens.horizontalSlideTransition(
                        direction = direction,
                        slideRatio = transition.slideRatio,
                        clip = transition.clip,
                        sizeAnimationSpec = sizeSpec,
                    )
                }
                is SwitchTransition.Crossfade -> {
                    MotionTokens.crossfadeTransition(
                        clip = transition.clip,
                        sizeAnimationSpec = sizeSpec,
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

/** 将 [ButtonGroup] 与 [DirectionalSwitchContent] 组合为一体式模式切换容器。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ButtonGroupSwitcher(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    variant: ButtonGroupVariant = ButtonGroupVariant.Connected,
    enabled: Boolean = true,
    itemEnabled: (T) -> Boolean = { true },
    minItemWidth: Dp? = null,
    contentSpacing: Dp = AperireListSpacing.BlockGap,
    transition: SwitchTransition = SwitchTransition.SharedAxis(),
    buttonGroupModifier: Modifier = Modifier.fillMaxWidth(),
    contentModifier: Modifier = Modifier.fillMaxWidth(),
    itemIcon: ((T) -> ImageVector?)? = null,
    customIcon: (@Composable (T) -> Unit)? = null,
    itemLabel: @Composable (T) -> String = { it.toString() },
    contentKey: (T) -> Any = { it ?: Unit },
    content: @Composable (T) -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(contentSpacing),
    ) {
        ButtonGroup(
            items = items,
            selectedItem = selectedItem,
            onItemSelected = onItemSelected,
            title = title,
            variant = variant,
            enabled = enabled,
            itemEnabled = itemEnabled,
            minItemWidth = minItemWidth,
            itemIcon = itemIcon,
            customIcon = customIcon,
            itemLabel = itemLabel,
            modifier = buttonGroupModifier,
        )
        DirectionalSwitchContent(
            targetState = selectedItem,
            orderedItems = items,
            transition = transition,
            contentKey = contentKey,
            modifier = contentModifier,
            content = content,
        )
    }
}

// endregion

// region 2. 按钮行布局

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedButtonGroupRow(
    items: List<ButtonGroupItemData>,
    modifier: Modifier = Modifier,
    minItemWidth: Dp? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
) {
    val count = items.size
    val toggleColors = defaultButtonGroupColors(containerColor)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        items.forEachIndexed { index, item ->
            val stableKey = item.key ?: index
            val interactionSource = remember(stableKey) { MutableInteractionSource() }
            ButtonGroupToggleItem(
                item = item,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StandardButtonGroupRow(
    items: List<ButtonGroupItemData>,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    minItemWidth: Dp? = null,
    maxItemWidth: Dp? = null,
    scrollState: ScrollState? = null,
    recenterSignal: Int = 0,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
) {
    val toggleColors = defaultButtonGroupColors(containerColor)

    if (!scrollable) {
        // 解除外部 fillMaxWidth() 传入的紧约束（minWidth == maxWidth），避免 M3ButtonGroup 溢出重算时触发 Constraints 非法异常
        Box(modifier = modifier) {
            StandardButtonGroupContent(
                items = items,
                toggleColors = toggleColors,
                minItemWidth = minItemWidth,
                maxItemWidth = maxItemWidth,
            )
        }
        return
    }

    val resolvedScrollState = scrollState ?: rememberScrollState()
    val layoutDirection = LocalLayoutDirection.current
    val selectedIndex = items.indexOfFirst { it.selected }
    val itemKeysSignature = remember(items) { items.map { it.key } }

    var viewportWidth by remember { mutableIntStateOf(0) }
    var contentWidth by remember { mutableIntStateOf(0) }
    val physicalBoundsByIndex = remember(itemKeysSignature) { mutableMapOf<Int, ButtonGroupItemBounds>() }
    var placedBoundsVersion by remember(itemKeysSignature) { mutableIntStateOf(0) }
    var alignTargetIndex by remember(itemKeysSignature) { mutableIntStateOf(selectedIndex) }
    var explicitAlignNonce by remember { mutableIntStateOf(0) }
    var lastHandledNonce by remember { mutableIntStateOf(0) }
    var lastRecenterSignal by remember(itemKeysSignature) { mutableIntStateOf(recenterSignal) }
    var hasAlignedOnce by remember(resolvedScrollState, itemKeysSignature) { mutableStateOf(false) }
    var isUserDragging by remember { mutableStateOf(false) }

    LaunchedEffect(itemKeysSignature, selectedIndex) {
        alignTargetIndex = selectedIndex
    }

    LaunchedEffect(recenterSignal) {
        if (recenterSignal != lastRecenterSignal) {
            lastRecenterSignal = recenterSignal
            alignTargetIndex = selectedIndex
            explicitAlignNonce++
        }
    }

    LaunchedEffect(resolvedScrollState) {
        resolvedScrollState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> isUserDragging = true
                is DragInteraction.Stop, is DragInteraction.Cancel -> isUserDragging = false
            }
        }
    }

    LaunchedEffect(resolvedScrollState, itemKeysSignature, layoutDirection) {
        snapshotFlow {
            // 读取首次落位版本号以在初次布局完成后唤醒对齐，但不追踪按压 animateWidth 引起的后续坐标抖动
            val version = placedBoundsVersion
            val targetIdx = alignTargetIndex
            if (version <= 0 || targetIdx < 0) return@snapshotFlow null
            if (physicalBoundsByIndex[targetIdx] == null) return@snapshotFlow null
            val maxScroll = resolvedScrollState.maxValue
            if (viewportWidth <= 0 || contentWidth <= 0 || maxScroll == Int.MAX_VALUE) {
                return@snapshotFlow null
            }
            ScrollableAlignRequest(
                targetIndex = targetIdx,
                viewportWidth = viewportWidth,
                contentWidth = contentWidth,
                maxScroll = maxScroll,
                nonce = explicitAlignNonce,
            )
        }
            .distinctUntilChanged()
            .collectLatest { request ->
                if (request == null) return@collectLatest
                val bounds = physicalBoundsByIndex[request.targetIndex] ?: return@collectLatest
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

                if (resolvedScrollState.value == targetScroll) return@collectLatest
                if (shouldAnimate) {
                    resolvedScrollState.animateScrollTo(
                        value = targetScroll,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                    )
                } else {
                    resolvedScrollState.scrollTo(targetScroll)
                }
            }
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewportWidth = it.width }
            .buttonGroupHorizontalEdgeFade(
                scrollState = resolvedScrollState,
                fadeWidth = ScrollableEdgeFadeWidth,
            )
            .horizontalScroll(resolvedScrollState),
    ) {
        StandardButtonGroupContent(
            items = items,
            toggleColors = toggleColors,
            minItemWidth = minItemWidth,
            maxItemWidth = maxItemWidth,
            onItemClick = { clickedIndex ->
                alignTargetIndex = clickedIndex
                explicitAlignNonce++
            },
            onItemPlace = { index, bounds ->
                val isFirstRecord = !physicalBoundsByIndex.containsKey(index)
                physicalBoundsByIndex[index] = bounds
                if (isFirstRecord) {
                    placedBoundsVersion++
                }
            },
            modifier = Modifier.onSizeChanged { contentWidth = it.width },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StandardButtonGroupContent(
    items: List<ButtonGroupItemData>,
    toggleColors: ToggleButtonColors,
    minItemWidth: Dp?,
    maxItemWidth: Dp?,
    modifier: Modifier = Modifier,
    onItemClick: ((index: Int) -> Unit)? = null,
    onItemPlace: ((index: Int, bounds: ButtonGroupItemBounds) -> Unit)? = null,
) {
    M3ButtonGroup(
        overflowIndicator = {},
        expandedRatio = ButtonGroupDefaults.ExpandedRatio,
        horizontalArrangement = ButtonGroupDefaults.HorizontalArrangement,
        modifier = modifier,
    ) {
        items.forEachIndexed { index, item ->
            customItem(
                buttonGroupContent = {
                    val stableKey = item.key ?: index
                    val interactionSource = remember(stableKey) { MutableInteractionSource() }
                    val hasAnyIcon = item.icon != null || item.customIcon != null
                    val idealStart = if (hasAnyIcon) IdealStartPaddingWithIcon else IdealHorizontalPadding
                    // 将压缩预算对齐到可弹性收缩的留白余量，保证相邻挤压时先吸收留白而不截断文本
                    val compressionLimit =
                        (idealStart - MinHorizontalPadding).coerceAtLeast(0.dp) +
                            (IdealHorizontalPadding - MinHorizontalPadding).coerceAtLeast(0.dp)
                    val wrappedItem = if (onItemClick != null) {
                        item.copy(
                            onClick = {
                                onItemClick(index)
                                item.onClick()
                            },
                        )
                    } else {
                        item
                    }
                    ButtonGroupToggleItem(
                        item = wrappedItem,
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
                                        onItemPlace(
                                            index,
                                            ButtonGroupItemBounds(
                                                left = left,
                                                right = left + coordinates.size.width,
                                            ),
                                        )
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
                },
                menuContent = {},
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ButtonGroupToggleItem(
    item: ButtonGroupItemData,
    interactionSource: MutableInteractionSource,
    colors: ToggleButtonColors,
    shapes: ToggleButtonShapes?,
    softWrap: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = AperireHaptics.current
    val resolvedShapes = shapes ?: ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)
    ToggleButton(
        checked = item.selected,
        onCheckedChange = {
            if (item.enabled) {
                haptics.click()
                item.onClick()
            }
        },
        shapes = resolvedShapes,
        interactionSource = interactionSource,
        enabled = item.enabled,
        contentPadding = ZeroContentPadding,
        colors = colors,
        modifier = modifier,
    ) {
        ButtonGroupItemContent(item = item, softWrap = softWrap)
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
    item: ButtonGroupItemData,
    softWrap: Boolean,
) {
    val hasAnyIcon = item.icon != null || item.customIcon != null
    val idealStart = if (hasAnyIcon) IdealStartPaddingWithIcon else IdealHorizontalPadding
    FlexiblePaddingContent(
        idealStartPadding = idealStart,
        idealEndPadding = IdealHorizontalPadding,
        minHorizontalPadding = MinHorizontalPadding,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.customIcon != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                ) {
                    item.customIcon.invoke()
                }
                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
            } else if (item.icon != null) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    modifier = Modifier.size(ToggleButtonDefaults.IconSize),
                )
                Spacer(modifier = Modifier.width(ToggleButtonDefaults.IconSpacing))
            }
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (item.selected) FontWeight.Bold else FontWeight.Medium,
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
    .drawWithContent {
        drawContent()
        val maxScroll = scrollState.maxValue
        if (maxScroll == Int.MAX_VALUE || maxScroll <= 0) return@drawWithContent

        val fadeWidthPx = fadeWidth.toPx()
        val scrollVal = scrollState.value
        val startFade = if (scrollVal > 0) minOf(scrollVal.toFloat(), fadeWidthPx) else 0f
        val endFade = if (maxScroll > scrollVal) minOf((maxScroll - scrollVal).toFloat(), fadeWidthPx) else 0f
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val leftFade = if (isRtl) endFade else startFade
        val rightFade = if (isRtl) startFade else endFade

        if (leftFade > 0f) {
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startX = 0f,
                    endX = leftFade,
                ),
                topLeft = Offset.Zero,
                size = Size(leftFade, size.height),
                blendMode = BlendMode.DstOut,
            )
        }
        if (rightFade > 0f) {
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startX = size.width - rightFade,
                    endX = size.width,
                ),
                topLeft = Offset(size.width - rightFade, 0f),
                size = Size(rightFade, size.height),
                blendMode = BlendMode.DstOut,
            )
        }
    }

internal data class ButtonGroupItemBounds(
    val left: Int,
    val right: Int,
) {
    val width: Int get() = right - left
}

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

private fun SwitchSizeMode.toIntSizeSpec(): FiniteAnimationSpec<IntSize> = when (this) {
    SwitchSizeMode.Smooth -> MotionTokens.SmoothPlacementIntSize
    SwitchSizeMode.Snappy -> MotionTokens.SnappyNoBounceIntSize
}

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

private data class ButtonGroupItemData(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val customIcon: (@Composable () -> Unit)? = null,
    val enabled: Boolean = true,
    val key: Any? = null,
)

// endregion

@Preview(name = "Connected Button Group - Normal", showBackground = true)
@Composable
private fun ConnectedButtonGroupPreview() {
    AperireTheme {
        var selectedMode by remember { mutableStateOf(DarkModePreference.System) }
        Box(modifier = Modifier.padding(16.dp)) {
            ButtonGroup(
                items = DarkModePreference.entries,
                selectedItem = selectedMode,
                onItemSelected = { selectedMode = it },
                title = "显示模式",
                variant = ButtonGroupVariant.Connected,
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
            ButtonGroup(
                items = options,
                selectedItem = selected,
                onItemSelected = { selected = it },
                title = "阅读排版",
                variant = ButtonGroupVariant.Standard,
            )
        }
    }
}
