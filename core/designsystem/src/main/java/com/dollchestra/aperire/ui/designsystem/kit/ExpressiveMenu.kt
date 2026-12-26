package com.dollchestra.aperire.ui.designsystem.kit

import androidx.collection.intListOf
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics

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
}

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
    val positionProvider = rememberExpressiveMenuPositionProvider(direction, alignment)
    val dismissBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = dismissBackState,
        isBackEnabled = expanded && !focusable,
        onBackComplete = {
            currentOnOutsideDismiss?.invoke()
            currentOnDismissRequest()
        },
    )
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = {
            currentOnOutsideDismiss?.invoke()
            currentOnDismissRequest()
        },
        modifier = modifier,
        popupPositionProvider = positionProvider,
        properties = PopupProperties(
            focusable = expanded && focusable,
            dismissOnClickOutside = expanded,
            // Edge-to-edge window: anchor bounds include system bar offsets while the default
            // visible display bounds do not, which pushes bottom-anchored menus away from their anchor.
            clippingEnabled = false,
        ),
        content = content,
    )
}

@Composable
fun rememberExpressiveMenuPositionProvider(
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Start,
): DropdownMenuPopupPositionProvider {
    val anchorPosition = remember(direction, alignment) {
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
                val below = anchorBounds.bottom
                val above = anchorBounds.top - height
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
        modifier = modifier,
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
    anchorOffset: IntOffset = IntOffset.Zero,
    maxHeight: Dp = 320.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier.layout { measurable, constraints ->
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
