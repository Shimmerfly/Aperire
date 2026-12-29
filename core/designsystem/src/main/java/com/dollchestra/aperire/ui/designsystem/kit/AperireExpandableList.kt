@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
)

package com.dollchestra.aperire.ui.designsystem.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

/*
 * Expandable pattern contract:
 * 1. In-group conditional rows (no split): `segmentedGroup { conditionalItem / conditionalItems }`
 * 2. In-group split-on-expand island: `segmentedGroup { accordionItem }` (or `resolveAccordionSegmentPositions` for virtualized LazyColumn)
 * 3. Single-card inline details (no child rows): `AperireSegmentedExpandableItem`
 * 4. Standalone section block collapse: `settingsSections { expandableBlock }` / `AperireExpandableBlock`
 */

// region 1. 常量与纯函数拓扑求解

private const val EXPANDED_CHEVRON_ROTATION = 180f
private const val EXPANDABLE_DIVIDER_ALPHA = 0.45f
private val DefaultExpandChevronSize = 20.dp
private val DefaultExpandableItemHeaderPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
private val DefaultExpandableItemContentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 14.dp)

@Immutable
data class AccordionSegmentPosition(
    val isTop: Boolean,
    val isBottom: Boolean,
)

/**
 * Resolves outer top/bottom corner flags for virtualized `LazyColumn` accordion lists where each
 * expanded item splits into an independent rounded island together with its child rows.
 */
fun resolveAccordionSegmentPositions(
    count: Int,
    isExpanded: (Int) -> Boolean,
): List<AccordionSegmentPosition> {
    if (count <= 0) return emptyList()
    val expandedFlags = BooleanArray(count, isExpanded)
    val lastIndex = count - 1
    return List(count) { index ->
        val expanded = expandedFlags[index]
        val isTop = expanded || index == 0 || expandedFlags[index - 1]
        val isBottom = !expanded && (index == lastIndex || expandedFlags[index + 1])
        AccordionSegmentPosition(isTop = isTop, isBottom = isBottom)
    }
}

@Immutable
internal data class SegmentedElementTopology(
    val isTop: Boolean,
    val isBottom: Boolean,
    val topGap: Boolean,
    val bottomGap: Boolean,
)

/**
 * Computes outer corner and animated gap ownership for mounted `AperireSegmentedGroup` elements.
 * Collapsible containers own the gap facing adjacent stable rows so collapse animations shrink
 * row height and gap together without a frame-0 jump on neighboring rows.
 */
internal fun resolveSegmentedGroupTopology(
    elements: List<SegmentedGroupElement>,
): List<SegmentedElementTopology> {
    val count = elements.size
    if (count == 0) return emptyList()

    val active = BooleanArray(count) { elements[it].hasVisibleItems() }
    val island = BooleanArray(count) { elements[it].isSplitIsland() }
    val stable = BooleanArray(count) { !elements[it].staysMountedWhenEmpty() }

    val prevActive = IntArray(count) { -1 }
    val hasPriorStable = BooleanArray(count)
    var lastActiveIdx = -1
    var seenStable = false
    for (i in 0 until count) {
        prevActive[i] = lastActiveIdx
        hasPriorStable[i] = seenStable
        if (active[i]) {
            lastActiveIdx = i
            if (stable[i]) seenStable = true
        }
    }

    val nextActive = IntArray(count) { -1 }
    val hasSubsequentStable = BooleanArray(count)
    var nextActiveIdx = -1
    var seenSubsequentStable = false
    for (i in count - 1 downTo 0) {
        nextActive[i] = nextActiveIdx
        hasSubsequentStable[i] = seenSubsequentStable
        if (active[i]) {
            nextActiveIdx = i
            if (stable[i]) seenSubsequentStable = true
        }
    }

    return List(count) { i ->
        val isTop = if (island[i]) {
            true
        } else {
            val prev = prevActive[i]
            prev == -1 || island[prev]
        }
        val isBottom = if (island[i]) {
            false
        } else {
            val next = nextActive[i]
            next == -1 || island[next]
        }
        val topGap: Boolean
        val bottomGap: Boolean
        if (stable[i]) {
            topGap = hasPriorStable[i]
            bottomGap = false
        } else {
            topGap = hasPriorStable[i] || (!hasSubsequentStable[i] && prevActive[i] != -1)
            bottomGap = !hasPriorStable[i] && hasSubsequentStable[i]
        }
        SegmentedElementTopology(
            isTop = isTop,
            isBottom = isBottom,
            topGap = topGap,
            bottomGap = bottomGap,
        )
    }
}

// endregion

// region 2. 通用展开原语（箭头、区块折叠、可折叠标题）

@Composable
fun AperireExpandChevron(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = DefaultExpandChevronSize,
) {
    val rotationState = animateFloatAsState(
        targetValue = if (expanded) EXPANDED_CHEVRON_ROTATION else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "aperire_expand_chevron",
    )
    Icon(
        imageVector = AperireIcons.ExpandMore,
        contentDescription = null,
        tint = tint,
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotationState.value },
    )
}

@Composable
fun AperireExpandableBlock(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    expandFrom: Alignment.Vertical = Alignment.Top,
    label: String = "aperire_expandable_block",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = expanded,
        enter = MotionTokens.verticalExpandEnter(expandFrom = expandFrom),
        exit = MotionTokens.verticalExpandExit(shrinkTowards = expandFrom),
        label = label,
        modifier = modifier.fillMaxWidth(),
        content = content,
    )
}

@Composable
fun AperireCollapsibleSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailingBadge: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = AperireHaptics.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(ExpressiveShapes.medium)
            .semantics {
                if (expanded) {
                    collapse {
                        onToggle()
                        true
                    }
                } else {
                    expand {
                        onToggle()
                        true
                    }
                }
            }
            .clickable(
                role = Role.Button,
                onClick = {
                    haptics.click()
                    onToggle()
                },
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        trailingBadge?.invoke()
        AperireExpandChevron(expanded = expanded)
    }
}

// endregion

// region 3. 单卡原地展开条目

@Composable
fun AperireSegmentedExpandableItem(
    expanded: Boolean,
    onToggle: () -> Unit,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showDivider: Boolean = true,
    containerColor: Color = defaultSegmentedContainerColor(),
    headerPadding: PaddingValues = DefaultExpandableItemHeaderPadding,
    contentPadding: PaddingValues = DefaultExpandableItemContentPadding,
    chevronTint: Color = MaterialTheme.colorScheme.outline,
    headerTrailingContent: (@Composable () -> Unit)? = null,
    expandedContent: @Composable ColumnScope.() -> Unit,
) {
    val haptics = AperireHaptics.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val shapes = currentSegmentedShapes()
    val restShape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressCornerProgress = animateFloatAsState(
        targetValue = if (isPressed && enabled && !expanded) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "expandable_item_press_corner",
    )
    val cardShape = rememberMorphingCornerShape(
        restShape = restShape,
        pressedShape = shapes.pressedShape,
        progress = pressCornerProgress,
    )
    val headerRippleShape = remember(cardShape, restShape, expanded) {
        if (expanded) {
            RoundedCornerShape(
                topStart = restShape.topStart,
                topEnd = restShape.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            )
        } else {
            cardShape
        }
    }
    val headerRipple = rememberLuminousRipple(
        shape = headerRippleShape,
        color = colorScheme.primary,
    )
    val parentRippleConfig = LocalRippleConfiguration.current

    Surface(
        shape = cardShape,
        color = containerColor,
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .indication(interactionSource, headerRipple)
                        .semantics {
                            if (enabled) {
                                if (expanded) {
                                    collapse {
                                        onToggle()
                                        true
                                    }
                                } else {
                                    expand {
                                        onToggle()
                                        true
                                    }
                                }
                            }
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = enabled,
                            role = Role.Button,
                            onClick = {
                                haptics.click()
                                onToggle()
                            },
                        )
                        .padding(headerPadding),
                ) {
                    CompositionLocalProvider(LocalRippleConfiguration provides parentRippleConfig) {
                        Box(modifier = Modifier.weight(1f)) {
                            headerContent()
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            headerTrailingContent?.invoke()
                            AperireExpandChevron(
                                expanded = expanded,
                                tint = chevronTint,
                            )
                        }
                    }
                }
            }

            AperireExpandableBlock(
                expanded = expanded,
                label = "segmented_expandable_card_body",
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(contentPadding),
                ) {
                    if (showDivider) {
                        HorizontalDivider(
                            color = colorScheme.outlineVariant.copy(alpha = EXPANDABLE_DIVIDER_ALPHA),
                        )
                    }
                    expandedContent()
                }
            }
        }
    }
}

// endregion

// region 4. 分段组内动态显隐、手风琴裂变与切换渲染

internal class ConditionalSegmentedGroupItems(
    val visible: Boolean,
    val content: SegmentedItemsScope.() -> Unit,
) : SegmentedGroupElement {
    private var cachedItems: List<SegmentedGroupItemData>? = null

    fun getItems(): List<SegmentedGroupItemData> =
        cachedItems ?: SegmentedItemsScope().apply(content).visibleItems().also { cachedItems = it }

    override fun hasVisibleItems(): Boolean = visible && getItems().isNotEmpty()
    override fun isDynamicElement(): Boolean = true
    override fun staysMountedWhenEmpty(): Boolean = true
}

internal class AccordionSegmentedGroupItem(
    val key: Any?,
    val expanded: Boolean,
    val visible: Boolean,
    val headerData: SegmentedGroupItemData,
    val expandedContent: SegmentedItemsScope.() -> Unit,
) : SegmentedGroupElement {
    private var cachedExpandedItems: List<SegmentedGroupItemData>? = null

    fun getExpandedItems(): List<SegmentedGroupItemData> =
        cachedExpandedItems ?: SegmentedItemsScope().apply(expandedContent).visibleItems().also { cachedExpandedItems = it }

    fun isExpandedWithChildren(): Boolean = visible && expanded && getExpandedItems().isNotEmpty()

    override fun hasVisibleItems(): Boolean = visible
    override fun isDynamicElement(): Boolean = true
    override fun isSplitIsland(): Boolean = isExpandedWithChildren()
}

internal class AnimatedSegmentedGroupItems<S>(
    val targetState: S,
    val orderedStates: List<S> = emptyList(),
    val key: ((S) -> Any)? = null,
    val transition: AperireSwitchTransition = AperireSwitchTransition.SharedAxis(),
    val content: SegmentedItemsScope.(S) -> Unit,
) : SegmentedGroupElement {
    private var cachedTargetItems: List<SegmentedGroupItemData>? = null

    fun getTargetItems(): List<SegmentedGroupItemData> =
        cachedTargetItems ?: build(targetState).visibleItems().also { cachedTargetItems = it }

    fun build(state: S): SegmentedItemsScope = SegmentedItemsScope().apply { content(this, state) }

    override fun hasVisibleItems(): Boolean = getTargetItems().isNotEmpty()
    override fun isDynamicElement(): Boolean = true
    override fun staysMountedWhenEmpty(): Boolean = true
}

@Composable
internal fun RenderAccordionSegmentedItem(
    element: AccordionSegmentedGroupItem,
    topology: SegmentedElementTopology,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    val subItems = element.getExpandedItems()
    val isExpandedWithChildren = element.visible && element.expanded && subItems.isNotEmpty()
    val slotModifier = if (topology.topGap) {
        Modifier.padding(top = AperireListSpacing.SegmentedItemGap)
    } else {
        Modifier
    }
    val bodyClipShape = remember(outerCorner) {
        RoundedCornerShape(
            topStart = 0.dp,
            topEnd = 0.dp,
            bottomStart = outerCorner,
            bottomEnd = outerCorner,
        )
    }

    Column(modifier = slotModifier.fillMaxWidth()) {
        SegmentedItemHost(
            itemData = element.headerData,
            isTop = topology.isTop,
            isBottom = topology.isBottom,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            groupContainerColor = containerColor,
            animateCorners = true,
        )

        AperireExpandableBlock(
            expanded = isExpandedWithChildren,
            label = "segmented_accordion_body",
            modifier = Modifier.clip(bodyClipShape),
        ) {
            DynamicSegmentedItemsColumn(
                subItems = subItems,
                isTop = false,
                isBottom = true,
                topGap = true,
                bottomGap = false,
                outerCorner = outerCorner,
                innerCorner = innerCorner,
                containerColor = containerColor,
            )
        }
    }
}

@Composable
internal fun <S> RenderAnimatedSegmentedItems(
    element: AnimatedSegmentedGroupItems<S>,
    topology: SegmentedElementTopology,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (topology.topGap) 0.dp else if (topology.isTop) outerCorner else innerCorner,
        bottomCorner = if (topology.bottomGap) 0.dp else if (topology.isBottom) outerCorner else innerCorner,
        labelPrefix = "segmented_animated_clip",
    )

    AperireDirectionalSwitchContent(
        targetState = element.targetState,
        orderedItems = element.orderedStates,
        transition = element.transition.withClip(false),
        contentKey = element.key ?: { state: S -> state ?: Unit },
        label = "segmented_animated_items",
        modifier = Modifier
            .fillMaxWidth()
            .clip(blockClipShape),
    ) { state ->
        val subItems = if (state == element.targetState) {
            element.getTargetItems()
        } else {
            element.build(state).visibleItems()
        }

        DynamicSegmentedItemsColumn(
            subItems = subItems,
            isTop = topology.isTop,
            isBottom = topology.isBottom,
            topGap = topology.topGap,
            bottomGap = topology.bottomGap,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            containerColor = containerColor,
        )
    }
}

@Composable
internal fun RenderConditionalSegmentedItems(
    element: ConditionalSegmentedGroupItems,
    topology: SegmentedElementTopology,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    val subItems = element.getItems()
    val isVisible = element.visible && subItems.isNotEmpty()
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (topology.topGap) 0.dp else if (topology.isTop) outerCorner else innerCorner,
        bottomCorner = if (topology.bottomGap) 0.dp else if (topology.isBottom) outerCorner else innerCorner,
        labelPrefix = "segmented_conditional_clip",
    )

    AperireExpandableBlock(
        expanded = isVisible,
        label = "segmented_conditional_items",
        modifier = Modifier.clip(blockClipShape),
    ) {
        DynamicSegmentedItemsColumn(
            subItems = subItems,
            isTop = topology.isTop,
            isBottom = topology.isBottom,
            topGap = topology.topGap,
            bottomGap = topology.bottomGap,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            containerColor = containerColor,
        )
    }
}

@Composable
private fun DynamicSegmentedItemsColumn(
    subItems: List<SegmentedGroupItemData>,
    isTop: Boolean,
    isBottom: Boolean,
    topGap: Boolean,
    bottomGap: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    if (subItems.isEmpty()) return
    val topPadding = if (topGap) AperireListSpacing.SegmentedItemGap else 0.dp
    val bottomPadding = if (bottomGap) AperireListSpacing.SegmentedItemGap else 0.dp
    Column(
        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.SegmentedItemGap),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (topPadding > 0.dp || bottomPadding > 0.dp) {
                    Modifier.padding(top = topPadding, bottom = bottomPadding)
                } else {
                    Modifier
                }
            ),
    ) {
        val lastIndex = subItems.lastIndex
        subItems.forEachIndexed { subIndex, itemData ->
            key(itemData.key ?: subIndex) {
                SegmentedItemHost(
                    itemData = itemData,
                    isTop = isTop && subIndex == 0,
                    isBottom = isBottom && subIndex == lastIndex,
                    outerCorner = outerCorner,
                    innerCorner = innerCorner,
                    groupContainerColor = containerColor,
                    animateCorners = true,
                )
            }
        }
    }
}

// endregion
