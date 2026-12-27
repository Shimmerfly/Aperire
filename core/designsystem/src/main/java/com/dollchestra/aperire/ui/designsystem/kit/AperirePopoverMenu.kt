package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

private const val PopoverClosedScale = 0.72f
private const val PopoverAlphaFullProgress = 0.45f
private const val PopoverPivotNear = 0.2f
private const val PopoverPivotCenter = 0.5f
private const val PopoverPivotFar = 0.8f
private val PopoverSlideOffset = 10.dp
private val PopoverExitSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 700f,
)

private val AlwaysInteractive: () -> Boolean = { true }
private val LocalPopoverInteractive = staticCompositionLocalOf { AlwaysInteractive }

enum class PopoverDirection {
    Auto,
    Above,
    Below,
}

enum class PopoverAlignment {
    Start,
    Center,
    End,
}

private enum class ResolvedMenuPlacement {
    Above,
    Below,
}

object AperireMenuDefaults {
    val Width: Dp = 260.dp
    val MaxHeight: Dp = 320.dp
    val AnchorSpacing: Dp = 8.dp
    val CheckableItemSpacing: Dp = 2.dp
}

@Composable
fun AperireMenuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        shapes = Shapes(),
        typography = Typography(),
        content = content,
    )
}

@Composable
fun AperirePopoverMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Start,
    width: Dp = AperireMenuDefaults.Width,
    gap: Dp = AperireMenuDefaults.AnchorSpacing,
    focusable: Boolean = true,
    onOutsideDismiss: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inspectionMode = LocalInspectionMode.current
    if (inspectionMode && !expanded) return

    var isMounted by remember { mutableStateOf(inspectionMode && expanded) }
    val progressAnim = remember { Animatable(if (inspectionMode && expanded) 1f else 0f) }

    LaunchedEffect(expanded) {
        if (expanded) {
            val needsFirstFrame = !isMounted
            isMounted = true
            // 仅在全新挂载 PopupWindow 时等待首帧完成布局与定位，中断关闭反转时直接无缝续播。
            if (needsFirstFrame) {
                withFrameNanos {}
            }
            progressAnim.animateTo(1f, MotionTokens.BouncyInteractiveFloat)
        } else if (isMounted) {
            progressAnim.animateTo(0f, PopoverExitSpring)
            isMounted = false
        }
    }

    if (!expanded && !isMounted) return

    val currentExpanded by rememberUpdatedState(expanded)
    val interactiveProvider = remember { { currentExpanded } }
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnOutsideDismiss by rememberUpdatedState(onOutsideDismiss)
    val shadowLevel = AperireShadowLevel.Panel
    val positionProvider = rememberAperireMenuPositionProvider(
        direction = direction,
        alignment = alignment,
        anchorSpacing = gap,
        shadowLevel = shadowLevel,
    )

    val dismissBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = dismissBackState,
        isBackEnabled = expanded && !focusable,
        onBackComplete = { currentOnDismissRequest() },
    )

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = {
            currentOnOutsideDismiss?.invoke()
            currentOnDismissRequest()
        },
        properties = PopupProperties(
            focusable = expanded && focusable,
            dismissOnBackPress = focusable,
            dismissOnClickOutside = expanded,
        ),
    ) {
        AperirePopoverMenuFrame(
            modifier = modifier,
            width = width,
            alignment = alignment,
            shadowLevel = shadowLevel,
            progressAnim = progressAnim,
            placementProvider = { positionProvider.resolvedPlacement },
            interactiveProvider = interactiveProvider,
            content = content,
        )
    }
}

@Composable
private fun AperirePopoverMenuFrame(
    width: Dp,
    alignment: PopoverAlignment,
    shadowLevel: AperireShadowLevel,
    progressAnim: Animatable<Float, *>,
    placementProvider: () -> ResolvedMenuPlacement,
    interactiveProvider: () -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val slideOffsetPx = with(density) { PopoverSlideOffset.toPx() }
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val pivotX = when (alignment) {
        PopoverAlignment.Start -> if (isRtl) PopoverPivotFar else PopoverPivotNear
        PopoverAlignment.Center -> PopoverPivotCenter
        PopoverAlignment.End -> if (isRtl) PopoverPivotNear else PopoverPivotFar
    }
    // 外层 Box 承接离屏图层与阴影安全留白，保证 alpha < 1 缩放退场时不裁切 2D 软阴影，同时重映射 TransformOrigin 至净卡片。
    Box(
        modifier = modifier
            .graphicsLayer {
                val progress = progressAnim.value
                val currentScale = lerp(PopoverClosedScale, 1f, progress).coerceAtLeast(PopoverClosedScale)
                val isAbove = placementProvider() == ResolvedMenuPlacement.Above
                val directionSign = if (isAbove) 1f else -1f
                scaleX = currentScale
                scaleY = currentScale
                translationY = (1f - progress) * slideOffsetPx * directionSign
                alpha = (progress / PopoverAlphaFullProgress).coerceIn(0f, 1f)
                val rawPivotY = if (isAbove) 1f else 0f
                if (size.width > 0f && size.height > 0f) {
                    val bleedHPx = shadowLevel.bleedHorizontal.roundToPx().toFloat()
                    val bleedTopPx = shadowLevel.bleedTop.roundToPx().toFloat()
                    val bleedBottomPx = shadowLevel.bleedBottom.roundToPx().toFloat()
                    val netW = (size.width - bleedHPx * 2f).coerceAtLeast(0f)
                    val netH = (size.height - bleedTopPx - bleedBottomPx).coerceAtLeast(0f)
                    transformOrigin = TransformOrigin(
                        pivotFractionX = (bleedHPx + pivotX * netW) / size.width,
                        pivotFractionY = (bleedTopPx + rawPivotY * netH) / size.height,
                    )
                } else {
                    transformOrigin = TransformOrigin(pivotFractionX = pivotX, pivotFractionY = rawPivotY)
                }
            }
            .padding(shadowLevel.bleedInsets),
    ) {
        CompositionLocalProvider(LocalPopoverInteractive provides interactiveProvider) {
            Column(
                modifier = Modifier.width(width),
                content = content,
            )
        }
    }
}

@Composable
fun rememberAperireMenuPositionProvider(
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Start,
    anchorSpacing: Dp = AperireMenuDefaults.AnchorSpacing,
    shadowLevel: AperireShadowLevel? = null,
): PopupPositionProvider {
    val density = LocalDensity.current
    val gapPx = with(density) { anchorSpacing.roundToPx() }
    val bleedHorizontalPx = with(density) { (shadowLevel?.bleedHorizontal ?: 0.dp).roundToPx() }
    val bleedTopPx = with(density) { (shadowLevel?.bleedTop ?: 0.dp).roundToPx() }
    val bleedBottomPx = with(density) { (shadowLevel?.bleedBottom ?: 0.dp).roundToPx() }
    return remember(direction, alignment, gapPx, bleedHorizontalPx, bleedTopPx, bleedBottomPx) {
        AperireMenuPositionProvider(
            direction = direction,
            alignment = alignment,
            gapPx = gapPx,
            bleedHorizontalPx = bleedHorizontalPx,
            bleedTopPx = bleedTopPx,
            bleedBottomPx = bleedBottomPx,
        )
    }
}

@Composable
private fun rememberAperireMenuPositionProvider(
    direction: PopoverDirection,
    alignment: PopoverAlignment,
    anchorSpacing: Dp,
    shadowLevel: AperireShadowLevel,
): AperireMenuPositionProvider {
    val density = LocalDensity.current
    val gapPx = with(density) { anchorSpacing.roundToPx() }
    val bleedHorizontalPx = with(density) { shadowLevel.bleedHorizontal.roundToPx() }
    val bleedTopPx = with(density) { shadowLevel.bleedTop.roundToPx() }
    val bleedBottomPx = with(density) { shadowLevel.bleedBottom.roundToPx() }
    return remember(direction, alignment, gapPx, bleedHorizontalPx, bleedTopPx, bleedBottomPx) {
        AperireMenuPositionProvider(
            direction = direction,
            alignment = alignment,
            gapPx = gapPx,
            bleedHorizontalPx = bleedHorizontalPx,
            bleedTopPx = bleedTopPx,
            bleedBottomPx = bleedBottomPx,
        )
    }
}

@Composable
fun aperireDestructiveMenuItemColors(): SelectableMenuItemColors {
    val error = MaterialTheme.colorScheme.error
    return MenuDefaults.selectableItemColors(
        textColor = error,
        leadingIconColor = error,
        trailingContentColor = error,
    )
}

@Composable
fun AperireSelectableMenuItem(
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
    val isInteractive = LocalPopoverInteractive.current
    SelectableDropdownMenuItem(
        selected = selected,
        onClick = {
            if (!isInteractive()) return@SelectableDropdownMenuItem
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
fun AperireCheckableMenuItem(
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
    val isInteractive = LocalPopoverInteractive.current
    CheckableDropdownMenuItem(
        checked = checked,
        onCheckedChange = { next ->
            if (!isInteractive()) return@CheckableDropdownMenuItem
            haptics.click()
            onCheckedChange(next)
        },
        text = text,
        shapes = shapes,
        modifier = modifier.padding(vertical = AperireMenuDefaults.CheckableItemSpacing / 2),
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

@Composable
fun AperireMenuGroup(
    modifier: Modifier = Modifier,
    shapes: MenuGroupShapes = MenuDefaults.groupShapes(),
    containerColor: Color = MenuDefaults.groupStandardContainerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 阴影必须施加在 DropdownMenuGroup 外层：其内部会在传入 modifier 之前裁切并绘制容器底色。
    Box(
        modifier = modifier.aperireDropShadow(shape = shapes.shape, level = AperireShadowLevel.Panel),
        propagateMinConstraints = true,
    ) {
        DropdownMenuGroup(
            shapes = shapes,
            containerColor = containerColor,
            tonalElevation = tonalElevation,
            shadowElevation = 0.dp,
            border = border,
            content = content,
        )
    }
}

@Composable
fun ScrollableMenuGroup(
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    shapes: MenuGroupShapes = MenuDefaults.groupShapes(),
    title: String? = null,
    header: (@Composable () -> Unit)? = null,
    containerColor: Color = MenuDefaults.groupStandardContainerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    AperireMenuGroup(
        shapes = shapes,
        modifier = modifier.heightIn(max = maxHeight),
        containerColor = containerColor,
        tonalElevation = tonalElevation,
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

/**
 * 为外置 `verticalScroll` 的多分组菜单扩展顶部/底部阴影留白，同时对外维持净布局高度。
 * 非溢出或滚至首尾端时保留完整 2D 阴影，仅在可继续滚动的一侧于净视口边界处裁切。
 */
@Composable
fun ExpressiveScrollableMenuColumn(
    maxHeight: Dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val shadowLevel = AperireShadowLevel.Panel
    Column(
        modifier = modifier
            .layout { measurable, constraints ->
                val bleedTopPx = shadowLevel.bleedTop.roundToPx()
                val bleedBottomPx = shadowLevel.bleedBottom.roundToPx()
                val maxHeightPx = maxHeight.roundToPx()
                val childConstraints = constraints.copy(
                    minHeight = 0,
                    maxHeight = (maxHeightPx + bleedTopPx + bleedBottomPx).coerceAtLeast(0),
                )
                val placeable = measurable.measure(childConstraints)
                val netH = (placeable.height - bleedTopPx - bleedBottomPx).coerceAtLeast(0)
                layout(placeable.width, netH) {
                    placeable.place(0, -bleedTopPx)
                }
            }
            .graphicsLayer {
                clip = true
                val bleedHPx = shadowLevel.bleedHorizontal.roundToPx().toFloat()
                val bleedTopPx = shadowLevel.bleedTop.roundToPx().toFloat()
                val bleedBottomPx = shadowLevel.bleedBottom.roundToPx().toFloat()
                shape = object : Shape {
                    override fun createOutline(
                        size: Size,
                        layoutDirection: LayoutDirection,
                        density: Density,
                    ): Outline = Outline.Rectangle(
                        Rect(
                            left = -bleedHPx,
                            top = if (!scrollState.canScrollBackward) 0f else bleedTopPx,
                            right = size.width + bleedHPx,
                            bottom = size.height - (if (!scrollState.canScrollForward) 0f else bleedBottomPx),
                        )
                    )
                }
            }
            .verticalScroll(scrollState)
            .padding(top = shadowLevel.bleedTop, bottom = shadowLevel.bleedBottom),
        content = content,
    )
}

private class AperireMenuPositionProvider(
    private val direction: PopoverDirection,
    private val alignment: PopoverAlignment,
    private val gapPx: Int,
    private val bleedHorizontalPx: Int,
    private val bleedTopPx: Int,
    private val bleedBottomPx: Int,
) : PopupPositionProvider {
    var resolvedPlacement by mutableStateOf(
        if (direction == PopoverDirection.Above) ResolvedMenuPlacement.Above else ResolvedMenuPlacement.Below
    )
        private set

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val cardWidth = (popupContentSize.width - bleedHorizontalPx * 2).coerceAtLeast(0)
        val cardHeight = (popupContentSize.height - bleedTopPx - bleedBottomPx).coerceAtLeast(0)
        val isRtl = layoutDirection == LayoutDirection.Rtl

        val desiredCardX = when (alignment) {
            PopoverAlignment.Start -> if (isRtl) anchorBounds.right - cardWidth else anchorBounds.left
            PopoverAlignment.Center -> anchorBounds.left + (anchorBounds.width - cardWidth) / 2
            PopoverAlignment.End -> if (isRtl) anchorBounds.left else anchorBounds.right - cardWidth
        }
        val x = (desiredCardX - bleedHorizontalPx)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))

        val spaceAbove = (anchorBounds.top - gapPx).coerceAtLeast(0)
        val spaceBelow = (windowSize.height - anchorBounds.bottom - gapPx).coerceAtLeast(0)
        val fitsAbove = spaceAbove >= cardHeight + bleedTopPx
        val fitsBelow = spaceBelow >= cardHeight + bleedBottomPx

        val placement = when (direction) {
            PopoverDirection.Auto -> when {
                fitsBelow -> ResolvedMenuPlacement.Below
                fitsAbove -> ResolvedMenuPlacement.Above
                spaceAbove > spaceBelow -> ResolvedMenuPlacement.Above
                else -> ResolvedMenuPlacement.Below
            }
            PopoverDirection.Above -> {
                if (fitsAbove || spaceAbove >= spaceBelow) ResolvedMenuPlacement.Above
                else ResolvedMenuPlacement.Below
            }
            PopoverDirection.Below -> {
                if (fitsBelow || spaceBelow >= spaceAbove) ResolvedMenuPlacement.Below
                else ResolvedMenuPlacement.Above
            }
        }
        if (resolvedPlacement != placement) {
            resolvedPlacement = placement
        }

        val desiredCardY = when (placement) {
            ResolvedMenuPlacement.Above -> anchorBounds.top - cardHeight - gapPx
            ResolvedMenuPlacement.Below -> anchorBounds.bottom + gapPx
        }
        val y = (desiredCardY - bleedTopPx)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        return IntOffset(x, y)
    }
}
