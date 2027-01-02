
package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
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
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.RoundedMenuTypography
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val POPOVER_EXPANDED_SCALE = 1f
private const val POPOVER_CLOSED_SCALE = 0.8f
private const val POPOVER_EXPANDED_ALPHA = 1f
private const val POPOVER_CLOSED_ALPHA = 0f
private const val POPOVER_PIVOT_NEAR = 0.2f
private const val POPOVER_PIVOT_CENTER = 0.5f
private const val POPOVER_PIVOT_FAR = 0.8f

private val AlwaysInteractive: () -> Boolean = { true }
private val NoLeadingSlot: @Composable () -> Unit = {}
private val LocalPopoverInteractive = staticCompositionLocalOf { AlwaysInteractive }
private val LocalMenuDismiss = staticCompositionLocalOf<() -> Unit> {{}}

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
        typography = RoundedMenuTypography,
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
    var mounted by remember { mutableStateOf(expanded) }
    if (expanded && !mounted) {
        mounted = true
    }

    val scaleAnim = remember {
        Animatable(if (inspectionMode && expanded) POPOVER_EXPANDED_SCALE else POPOVER_CLOSED_SCALE)
    }
    val alphaAnim = remember {
        Animatable(if (inspectionMode && expanded) POPOVER_EXPANDED_ALPHA else POPOVER_CLOSED_ALPHA)
    }
    val scaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val alphaSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    LaunchedEffect(expanded, inspectionMode) {
        if (inspectionMode) {
            mounted = expanded
            return@LaunchedEffect
        }
        if (expanded) {
            mounted = true
            coroutineScope {
                launch { scaleAnim.animateTo(POPOVER_EXPANDED_SCALE, scaleSpec) }
                launch { alphaAnim.animateTo(POPOVER_EXPANDED_ALPHA, alphaSpec) }
            }
        } else if (mounted) {
            coroutineScope {
                launch { scaleAnim.animateTo(POPOVER_CLOSED_SCALE, scaleSpec) }
                launch { alphaAnim.animateTo(POPOVER_CLOSED_ALPHA, alphaSpec) }
            }
            mounted = false
        }
    }

    if (!mounted) return

    val currentExpanded by rememberUpdatedState(expanded)
    val interactiveProvider = remember { { currentExpanded } }
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnOutsideDismiss by rememberUpdatedState(onOutsideDismiss)
    val dismiss = remember { { if (currentExpanded) currentOnDismissRequest() } }
    val shadowLevel = AperireShadowLevel.Panel
    val positionProvider = rememberAperireMenuPositionProvider(
        direction = direction,
        alignment = alignment,
        anchorSpacing = gap,
        shadowLevel = shadowLevel,
        isFrozen = { !currentExpanded },
    )
    DisposableEffect(positionProvider) {
        onDispose { positionProvider.reset() }
    }

    val dismissBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = dismissBackState,
        isBackEnabled = expanded && !focusable,
        onBackComplete = dismiss,
    )

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = {
            currentOnOutsideDismiss?.invoke()
            dismiss()
        },
        properties = PopupProperties(
            focusable = expanded && focusable,
            dismissOnBackPress = focusable,
            dismissOnClickOutside = expanded,
        ),
    ) {
        AperireMenuTheme {
            AperirePopoverMenuFrame(
                modifier = modifier,
                width = width,
                alignment = alignment,
                shadowLevel = shadowLevel,
                scaleAnim = scaleAnim,
                alphaAnim = alphaAnim,
                isAboveProvider = { positionProvider.isAbove() },
                interactiveProvider = interactiveProvider,
                dismiss = dismiss,
            ) {
                content()
            }
        }
    }
}

@Composable
private fun AperirePopoverMenuFrame(
    width: Dp,
    alignment: PopoverAlignment,
    shadowLevel: AperireShadowLevel,
    scaleAnim: Animatable<Float, *>,
    alphaAnim: Animatable<Float, *>,
    isAboveProvider: () -> Boolean,
    interactiveProvider: () -> Boolean,
    dismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val pivotX = when (alignment) {
        PopoverAlignment.Start -> if (isRtl) POPOVER_PIVOT_FAR else POPOVER_PIVOT_NEAR
        PopoverAlignment.Center -> POPOVER_PIVOT_CENTER
        PopoverAlignment.End -> if (isRtl) POPOVER_PIVOT_NEAR else POPOVER_PIVOT_FAR
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                val currentScale = scaleAnim.value
                val isAbove = isAboveProvider()
                scaleX = currentScale
                scaleY = currentScale
                alpha = alphaAnim.value.coerceIn(0f, 1f)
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
        CompositionLocalProvider(
            LocalPopoverInteractive provides interactiveProvider,
            LocalMenuDismiss provides dismiss,
        ) {
            Column(
                modifier = Modifier.widthIn(max = width).width(IntrinsicSize.Max),
                content = content,
            )
        }
    }
}

@Composable
internal fun rememberAperireMenuPositionProvider(
    direction: PopoverDirection = PopoverDirection.Auto,
    alignment: PopoverAlignment = PopoverAlignment.Start,
    anchorSpacing: Dp = AperireMenuDefaults.AnchorSpacing,
    shadowLevel: AperireShadowLevel? = null,
    isFrozen: () -> Boolean = { false },
): AperireMenuPositionProvider {
    val density = LocalDensity.current
    val gapPx = with(density) { anchorSpacing.roundToPx() }
    val bleedHorizontalPx = with(density) { (shadowLevel?.bleedHorizontal ?: 0.dp).roundToPx() }
    val bleedTopPx = with(density) { (shadowLevel?.bleedTop ?: 0.dp).roundToPx() }
    val bleedBottomPx = with(density) { (shadowLevel?.bleedBottom ?: 0.dp).roundToPx() }
    val currentIsFrozen by rememberUpdatedState(isFrozen)
    return remember(direction, alignment, gapPx, bleedHorizontalPx, bleedTopPx, bleedBottomPx) {
        AperireMenuPositionProvider(
            direction = direction,
            alignment = alignment,
            gapPx = gapPx,
            bleedHorizontalPx = bleedHorizontalPx,
            bleedTopPx = bleedTopPx,
            bleedBottomPx = bleedBottomPx,
            isFrozen = { currentIsFrozen() },
        )
    }
}

data class AperireMenuAction(
    val label: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
)

@Composable
fun AperireMenuActionGroup(
    actions: List<AperireMenuAction>,
    modifier: Modifier = Modifier,
    groupIndex: Int = 0,
    groupCount: Int = 1,
) {
    if (actions.isEmpty()) return
    val dismiss = LocalMenuDismiss.current
    val hasAnyIcon = actions.any { it.icon != null }
    AperireMenuGroup(
        modifier = modifier,
        shapes = MenuDefaults.groupShape(index = groupIndex, count = groupCount),
    ) {
        actions.forEachIndexed { index, action ->
            AperireSelectableMenuItem(
                selected = false,
                onClick = {
                    dismiss()
                    action.onClick()
                },
                text = { Text(action.label) },
                shapes = MenuDefaults.itemShape(index = index, count = actions.size),
                leadingIcon = when {
                    action.icon != null -> {
                        { Icon(imageVector = action.icon, contentDescription = null) }
                    }
                    hasAnyIcon -> ({ MenuCheckPlaceholder() })
                    else -> null
                },
                selectedLeadingIcon = if (hasAnyIcon) null else NoLeadingSlot,
                enabled = action.enabled,
                colors = if (action.destructive) aperireDestructiveMenuItemColors() else MenuDefaults.selectableItemColors(),
            )
        }
    }
}

private val SingleChoiceMenuItemTrailingSpacing = 12.dp
private const val SINGLE_CHOICE_MENU_LABEL_MAX_LINES = 2

@Composable
fun <T> AperireSingleChoiceMenuGroup(
    options: List<T>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    labelProvider: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    maxHeight: Dp = AperireMenuDefaults.MaxHeight,
    title: String? = null,
    groupIndex: Int = 0,
    groupCount: Int = 1,
    leadingIcon: (@Composable (T) -> Unit)? = null,
    optionTrailingContent: (@Composable (T, Boolean) -> Unit)? = null,
) {
    val dismiss = LocalMenuDismiss.current
    AperireScrollableMenuGroup(
        maxHeight = maxHeight,
        title = title,
        modifier = modifier,
        shapes = MenuDefaults.groupShape(index = groupIndex, count = groupCount),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selectedOption
            val inlineTrailing: (@Composable () -> Unit)? = when {
                leadingIcon != null && isSelected -> ({ MenuCheckIcon() })
                optionTrailingContent != null -> ({ optionTrailingContent(option, isSelected) })
                else -> null
            }
            AperireSelectableMenuItem(
                selected = isSelected,
                onClick = {
                    dismiss()
                    onSelect(option)
                },
                // M3 SelectableDropdownMenuItem does not weight its text slot, so long labels
                // would starve trailingContent; compose label + trailing inside one weighted Row.
                text = {
                    if (inlineTrailing != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(SingleChoiceMenuItemTrailingSpacing),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = labelProvider(option),
                                maxLines = SINGLE_CHOICE_MENU_LABEL_MAX_LINES,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            inlineTrailing()
                        }
                    } else {
                        Text(
                            text = labelProvider(option),
                            maxLines = SINGLE_CHOICE_MENU_LABEL_MAX_LINES,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                shapes = MenuDefaults.itemShape(index = index, count = options.size),
                leadingIcon = leadingIcon?.let { slot -> { slot(option) } },
                selectedLeadingIcon = leadingIcon?.let { slot -> { slot(option) } },
                trailingContent = null,
            )
        }
    }
}

@Composable
private fun MenuCheckIcon() {
    Icon(
        imageVector = AperireIcons.Check,
        contentDescription = null,
        modifier = Modifier.size(MenuDefaults.LeadingIconSize),
    )
}

@Composable
private fun MenuCheckPlaceholder() {
    Spacer(modifier = Modifier.size(MenuDefaults.LeadingIconSize))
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
        selectedLeadingIcon = selectedLeadingIcon ?: { MenuCheckIcon() },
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
        checkedLeadingIcon = checkedLeadingIcon ?: { MenuCheckIcon() },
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
fun AperireMenuGroupDivider(modifier: Modifier = Modifier) {
    Spacer(modifier = modifier.height(MenuDefaults.GroupSpacing))
}

@Composable
fun AperireScrollableMenuGroup(
    modifier: Modifier = Modifier,
    maxHeight: Dp = AperireMenuDefaults.MaxHeight,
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

@Composable
fun AperireScrollableMenuColumn(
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

internal class AperireMenuPositionProvider(
    private val direction: PopoverDirection,
    private val alignment: PopoverAlignment,
    private val gapPx: Int,
    private val bleedHorizontalPx: Int,
    private val bleedTopPx: Int,
    private val bleedBottomPx: Int,
    private val isFrozen: () -> Boolean = { false },
) : PopupPositionProvider {
    private var resolvedPlacement by mutableStateOf(
        if (direction == PopoverDirection.Above) ResolvedMenuPlacement.Above else ResolvedMenuPlacement.Below
    )
    private var frozenPosition: IntOffset? = null

    fun isAbove(): Boolean = resolvedPlacement == ResolvedMenuPlacement.Above

    fun reset() {
        frozenPosition = null
    }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val cached = frozenPosition
        if (isFrozen() && cached != null) {
            return cached
        }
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

        val placement = resolvePlacement(
            spaceAbove = spaceAbove,
            spaceBelow = spaceBelow,
            fitsAbove = fitsAbove,
            fitsBelow = fitsBelow,
        )
        if (resolvedPlacement != placement) {
            resolvedPlacement = placement
        }

        val desiredCardY = when (placement) {
            ResolvedMenuPlacement.Above -> anchorBounds.top - cardHeight - gapPx
            ResolvedMenuPlacement.Below -> anchorBounds.bottom + gapPx
        }
        val y = (desiredCardY - bleedTopPx)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        return IntOffset(x, y).also { frozenPosition = it }
    }

    private fun resolvePlacement(
        spaceAbove: Int,
        spaceBelow: Int,
        fitsAbove: Boolean,
        fitsBelow: Boolean,
    ): ResolvedMenuPlacement = when (direction) {
        PopoverDirection.Auto -> when {
            fitsBelow -> ResolvedMenuPlacement.Below
            fitsAbove -> ResolvedMenuPlacement.Above
            spaceAbove > spaceBelow -> ResolvedMenuPlacement.Above
            else -> ResolvedMenuPlacement.Below
        }
        PopoverDirection.Above -> {
            if (fitsAbove || spaceAbove >= spaceBelow) ResolvedMenuPlacement.Above else ResolvedMenuPlacement.Below
        }
        PopoverDirection.Below -> {
            if (fitsBelow || spaceBelow >= spaceAbove) ResolvedMenuPlacement.Below else ResolvedMenuPlacement.Above
        }
    }
}
