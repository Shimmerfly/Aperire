package com.dollchestra.aperire.ui.designsystem.kit

import androidx.collection.intListOf
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class PopoverDirection {
    Auto,
    Above,
    Below
}

enum class PopoverAlignment {
    Start,
    Center,
    End
}

object ExpressiveMenuDefaults {
    val MaxHeight: Dp = 320.dp

    /**
     * 菜单与触发控件之间的垂直间距。旧 AperirePopoverMenu 默认留 8dp，而 M3 的锚点候选位置
     * 默认与锚点边缘贴齐；这里在候选位置里补回间距，避免菜单压在触发控件上。
     */
    val AnchorSpacing: Dp = 8.dp

    /**
     * 多选菜单项之间的垂直间距。M3 菜单组内各项默认紧贴，`MenuDefaults.itemShape` 只给选中项更大的圆角，
     * 因此相邻两项同时选中时强调色背景会连成一块，这里补一个间距把它们分开。
     */
    val CheckableItemSpacing: Dp = 2.dp
}

private const val MENU_OPENED_SCALE = 1f
private const val MENU_CLOSED_SCALE = 0.8f
private const val MENU_OPENED_ALPHA = 1f
private const val MENU_CLOSED_ALPHA = 0f

private class MenuTransformOriginHolder(var value: TransformOrigin = TransformOrigin.Center)

/**
 * KernelSU 的 Material 主题未覆写 M3 的 [Shapes]/[Typography]，而 Aperire 全局的
 * ExpressiveShapes/ExpressiveTypography 会放大菜单圆角与字重；仅在菜单子树恢复 M3 默认值。
 */
@Composable
fun ExpressiveMenuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        shapes = Shapes(),
        typography = Typography(),
        content = content,
    )
}

/**
 * Material 3 Expressive 菜单弹窗。
 *
 * 与 M3 自带 `DropdownMenuPopup` 的两点差异（参考 WeKit-Dev 4ca49b2）：
 * 1. 使用覆盖整个窗口的透明层接管「点击外部关闭」，不再依赖系统 `ACTION_OUTSIDE`。这样点在锚点控件
 *    上的触摸根本不会传给下层窗口，同一笔点击不可能既关菜单又被锚点重新打开，快速连点不再闪烁。
 * 2. 自己驱动缩放/淡入淡出，关闭时保持挂载并支持中断反转，不会在动画中途把弹窗拆掉重建。
 */
@Composable
fun ExpressiveMenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Start,
    focusable: Boolean = true,
    onOutsideDismiss: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnOutsideDismiss by rememberUpdatedState(onOutsideDismiss)
    val currentExpanded by rememberUpdatedState(expanded)
    val positionProvider = rememberExpressiveMenuPositionProvider(direction, alignment)

    var mounted by remember { mutableStateOf(expanded) }
    if (expanded && !mounted) {
        mounted = true
    }

    val scale = remember { Animatable(MENU_CLOSED_SCALE) }
    val alpha = remember { Animatable(MENU_CLOSED_ALPHA) }
    val scaleSpec = MotionTokens.SnappyNoBounceFloat
    val alphaSpec = MotionTokens.SmoothPlacementFloat

    LaunchedEffect(expanded) {
        if (expanded) {
            mounted = true
            coroutineScope {
                launch { scale.animateTo(MENU_OPENED_SCALE, scaleSpec) }
                launch { alpha.animateTo(MENU_OPENED_ALPHA, alphaSpec) }
            }
        } else if (mounted) {
            coroutineScope {
                launch { scale.animateTo(MENU_CLOSED_SCALE, scaleSpec) }
                launch { alpha.animateTo(MENU_CLOSED_ALPHA, alphaSpec) }
            }
            mounted = false
        }
    }

    val dismiss = {
        currentOnOutsideDismiss?.invoke()
        currentOnDismissRequest()
    }

    val dismissBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = dismissBackState,
        isBackEnabled = expanded && !focusable,
        onBackComplete = { dismiss() },
    )

    if (!mounted) return

    var capturedAnchorBounds by remember { mutableStateOf(IntRect.Zero) }
    var hasAnchorBounds by remember { mutableStateOf(false) }
    val transformOriginHolder = remember { MenuTransformOriginHolder() }

    DisposableEffect(Unit) {
        onDispose {
            hasAnchorBounds = false
            capturedAnchorBounds = IntRect.Zero
        }
    }

    // 铺满窗口的定位器：只负责把锚点 bounds 拿回来，弹窗自身固定在窗口原点，菜单由内部 Layout 摆放。
    val fullWindowPositionProvider = remember {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                if (capturedAnchorBounds != anchorBounds) {
                    capturedAnchorBounds = anchorBounds
                }
                if (!hasAnchorBounds) {
                    hasAnchorBounds = true
                }
                return IntOffset.Zero
            }
        }
    }

    val popupProperties = remember(focusable) {
        PopupProperties(
            focusable = focusable,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            clippingEnabled = false,
            usePlatformDefaultWidth = false,
        )
    }

    Popup(
        onDismissRequest = {
            if (currentExpanded) dismiss()
        },
        popupPositionProvider = fullWindowPositionProvider,
        properties = popupProperties,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            // 透明拦截层：接管所有落在菜单之外的触摸，并统一走自己的关闭回调。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            if (currentExpanded) dismiss()
                        }
                    },
            )
            Layout(
                content = {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .graphicsLayer {
                                val currentScale = scale.value
                                scaleX = currentScale
                                scaleY = currentScale
                                this.alpha = if (hasAnchorBounds) {
                                    alpha.value.coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                this.transformOrigin = transformOriginHolder.value
                            },
                        content = content,
                    )
                },
            ) { measurables, constraints ->
                val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
                val placeable = measurables[0].measure(childConstraints)
                val containerSize = IntSize(constraints.maxWidth, constraints.maxHeight)
                val menuOffset = if (hasAnchorBounds) {
                    val offset = positionProvider.calculatePosition(
                        anchorBounds = capturedAnchorBounds,
                        windowSize = containerSize,
                        layoutDirection = layoutDirection,
                        popupContentSize = IntSize(placeable.width, placeable.height),
                    )
                    transformOriginHolder.value = positionProvider.transformOrigin
                    offset
                } else {
                    IntOffset.Zero
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(menuOffset)
                }
            }
        }
    }
}

@Composable
fun rememberExpressiveMenuPositionProvider(
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Start,
    anchorSpacing: Dp = ExpressiveMenuDefaults.AnchorSpacing,
): DropdownMenuPopupPositionProvider {
    val density = LocalDensity.current
    val anchorSpacingPx = with(density) { anchorSpacing.roundToPx() }
    val anchorPosition = remember(direction, alignment, anchorSpacingPx) {
        MenuAnchorPosition.Custom(
            xCandidates = {
                val width = menuSize.width
                val start = anchorBounds.left
                val end = anchorBounds.right - width
                val centered = anchorBounds.left + (anchorBounds.width - width) / 2
                val aligned = when (alignment) {
                    PopoverAlignment.Start -> if (layoutDirection == LayoutDirection.Ltr) start else end
                    PopoverAlignment.End -> if (layoutDirection == LayoutDirection.Ltr) end else start
                    PopoverAlignment.Center -> centered
                }
                val maxX = (windowSize.width - width).coerceAtLeast(0)
                intListOf(aligned, start, end, 0, maxX, aligned.coerceIn(0, maxX))
            },
            yCandidates = {
                val height = menuSize.height
                val below = anchorBounds.bottom + anchorSpacingPx
                val above = anchorBounds.top - height - anchorSpacingPx
                val maxY = (windowSize.height - height).coerceAtLeast(0)
                when (direction) {
                    PopoverDirection.Above -> intListOf(above, below, 0, maxY)
                    PopoverDirection.Auto, PopoverDirection.Below -> intListOf(below, above, 0, maxY)
                }
            },
        )
    }
    return MenuDefaults.rememberDropdownMenuPopupPositionProvider(anchorPosition)
}

@Composable
fun expressiveDestructiveMenuItemColors(): SelectableMenuItemColors {
    val error = MaterialTheme.colorScheme.error
    return MenuDefaults.selectableItemColors(
        textColor = error,
        leadingIconColor = error,
        trailingContentColor = error,
    )
}

@Composable
fun ExpressiveSelectableMenuItem(
    selected: Boolean,
    onClick: () -> Unit,
    text: @Composable () -> Unit,
    shapes: MenuItemShapes,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    selectedLeadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SelectableMenuItemColors = MenuDefaults.selectableItemColors(),
    horizontalArrangement: Arrangement.Horizontal = MenuDefaults.DropdownMenuItemHorizontalArrangement,
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuSelectableItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    val haptics = AperireHaptics.current
    SelectableDropdownMenuItem(
        selected = selected,
        onClick = {
            haptics.click()
            onClick()
        },
        text = text,
        shapes = shapes,
        modifier = modifier,
        leadingIcon = leadingIcon,
        selectedLeadingIcon = selectedLeadingIcon,
        trailingContent = trailingContent,
        supportingText = supportingText,
        enabled = enabled,
        colors = colors,
        horizontalArrangement = horizontalArrangement,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

@Composable
fun ExpressiveCheckableMenuItem(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: @Composable () -> Unit,
    shapes: MenuItemShapes,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    checkedLeadingIcon: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SelectableMenuItemColors = MenuDefaults.selectableItemColors(),
    horizontalArrangement: Arrangement.Horizontal = MenuDefaults.DropdownMenuItemHorizontalArrangement,
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuSelectableItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    val haptics = AperireHaptics.current
    CheckableDropdownMenuItem(
        checked = checked,
        onCheckedChange = { next ->
            haptics.click()
            onCheckedChange(next)
        },
        text = text,
        shapes = shapes,
        modifier = modifier.padding(vertical = ExpressiveMenuDefaults.CheckableItemSpacing / 2),
        leadingIcon = leadingIcon,
        checkedLeadingIcon = checkedLeadingIcon,
        trailingContent = trailingContent,
        supportingText = supportingText,
        enabled = enabled,
        colors = colors,
        horizontalArrangement = horizontalArrangement,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

/**
 * 带固定标题/头部和统一高度上限的菜单分组：标题与 [header] 不随内容滚动，
 * 滚动体通过 weight 占用剩余空间，保证整个分组不超过 [maxHeight]。
 */
@Composable
fun ScrollableMenuGroup(
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    shapes: MenuGroupShapes = MenuDefaults.groupShapes(),
    title: String? = null,
    header: (@Composable () -> Unit)? = null,
    containerColor: Color = MenuDefaults.groupStandardContainerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenuGroup(
        shapes = shapes,
        modifier = modifier.heightIn(max = maxHeight),
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
    ) {
        if (header != null) {
            header()
        }
        if (title != null) {
            MenuDefaults.DropdownMenuGroupLabel(modifier = Modifier.fillMaxWidth()) {
                Text(title)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

@Composable
fun OffsetAnchoredExpressiveMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    anchorOffset: IntOffset = IntOffset.Zero,
    maxHeight: Dp = 320.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(Constraints())
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
            layout(width, 0) {
                placeable.place(anchorOffset.x, anchorOffset.y)
            }
        }
    ) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier = Modifier
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}

fun Modifier.trackPressPosition(onPress: (Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onPress(down.position)
    }
}
