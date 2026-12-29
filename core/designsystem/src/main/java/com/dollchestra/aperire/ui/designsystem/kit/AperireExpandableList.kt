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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens

// region 1. 常量与纯函数位置解析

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
 * Resolves top/bottom outer corner positions for a multi-header segmented accordion list where
 * each expanded item splits into an independent rounded island together with its child rows.
 */
fun resolveAccordionSegmentPositions(
    count: Int,
    isExpanded: (Int) -> Boolean,
    attachedToTop: Boolean = false,
    attachedToBottom: Boolean = false,
): List<AccordionSegmentPosition> {
    if (count <= 0) return emptyList()
    val expandedFlags = BooleanArray(count, isExpanded)
    val lastIndex = count - 1
    return List(count) { index ->
        val expanded = expandedFlags[index]
        val isTop = expanded ||
            (index == 0 && !attachedToTop) ||
            (index > 0 && expandedFlags[index - 1])
        val isBottom = !expanded && (
            (index == lastIndex && !attachedToBottom) ||
                (index < lastIndex && expandedFlags[index + 1])
            )
        AccordionSegmentPosition(isTop = isTop, isBottom = isBottom)
    }
}

fun accordionChildShape(
    childIndex: Int,
    childCount: Int,
    outerCorner: Dp = DefaultSegmentOuterCorner,
    innerCorner: Dp = DefaultSegmentInnerCorner,
): CornerBasedShape = segmentedShape(
    index = childIndex + 1,
    count = childCount + 1,
    outerCorner = outerCorner,
    innerCorner = innerCorner,
)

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
    headerContent: @Composable RowScope.() -> Unit,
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
    val cardShape = LocalSegmentedShape.current ?: StandaloneSegmentShape
    val pressFeedback = rememberSegmentedPressFeedback(
        interactionSource = interactionSource,
        shapes = shapes,
        enabled = enabled,
        animatePressProgress = false,
    )
    val parentRippleConfig = LocalRippleConfiguration.current

    Surface(
        shape = cardShape,
        color = containerColor,
        modifier = modifier
            .fadeDuringSliderPeek()
            .fillMaxWidth()
            .clip(cardShape),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .indication(interactionSource, pressFeedback.ripple)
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
                        headerContent()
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

// region 4. 手风琴分段裂变列表

@Composable
fun <T> AperireSegmentedAccordion(
    items: List<T>,
    isExpanded: (T) -> Boolean,
    headerContent: @Composable (item: T, expanded: Boolean, headerShape: CornerBasedShape) -> Unit,
    modifier: Modifier = Modifier,
    key: ((T) -> Any)? = null,
    canExpand: (T) -> Boolean = { true },
    attachedToTop: Boolean = false,
    attachedToBottom: Boolean = false,
    outerCorner: Dp = DefaultSegmentOuterCorner,
    innerCorner: Dp = DefaultSegmentInnerCorner,
    itemSpacing: Dp = AperireListSpacing.SegmentedItemGap,
    expandedContent: @Composable (item: T) -> Unit,
) {
    if (items.isEmpty()) return

    val positions = resolveAccordionSegmentPositions(
        count = items.size,
        isExpanded = { index ->
            val item = items[index]
            canExpand(item) && isExpanded(item)
        },
        attachedToTop = attachedToTop,
        attachedToBottom = attachedToBottom,
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
        modifier = modifier.fillMaxWidth(),
    ) {
        items.forEachIndexed { index, item ->
            key(key?.invoke(item) ?: index) {
                val expandable = canExpand(item)
                val expanded = expandable && isExpanded(item)
                val position = positions[index]
                val headerShape = rememberAnimatedVerticalCornersShape(
                    topCorner = if (position.isTop) outerCorner else innerCorner,
                    bottomCorner = if (position.isBottom) outerCorner else innerCorner,
                    labelPrefix = "accordion_header_$index",
                )

                Column(modifier = Modifier.fillMaxWidth()) {
                    headerContent(item, expanded, headerShape)

                    if (expandable) {
                        AperireExpandableBlock(
                            expanded = expanded,
                            label = "accordion_body_$index",
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = itemSpacing),
                            ) {
                                expandedContent(item)
                            }
                        }
                    }
                }
            }
        }
    }
}

// endregion

// region 5. 分段组内动态显隐与切换渲染

internal class ConditionalSegmentedGroupItems(
    val visible: Boolean,
    val content: SegmentedItemsScope.() -> Unit,
) : SegmentedGroupElement {
    private var cachedItems: List<SegmentedGroupItemData>? = null

    fun getItems(): List<SegmentedGroupItemData> =
        cachedItems ?: SegmentedItemsScope().apply(content).visibleItems().also { cachedItems = it }

    override fun hasVisibleItems(): Boolean = visible && getItems().isNotEmpty()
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
}

@Composable
internal fun <S> RenderAnimatedSegmentedItems(
    element: AnimatedSegmentedGroupItems<S>,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    // Follow dynamic height with animated corner clipping so collapsing content keeps rounded outer corners.
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (hasActivePrior) 0.dp else outerCorner,
        bottomCorner = if (hasActiveSubsequent) innerCorner else outerCorner,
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
            hasActivePrior = hasActivePrior,
            hasActiveSubsequent = hasActiveSubsequent,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            containerColor = containerColor,
        )
    }
}

@Composable
internal fun RenderConditionalSegmentedItems(
    element: ConditionalSegmentedGroupItems,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    val subItems = element.getItems()
    val isVisible = element.visible && subItems.isNotEmpty()
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (hasActivePrior) 0.dp else outerCorner,
        bottomCorner = if (hasActiveSubsequent) innerCorner else outerCorner,
        labelPrefix = "segmented_conditional_clip",
    )

    AperireExpandableBlock(
        expanded = isVisible,
        label = "segmented_conditional_items",
        modifier = Modifier.clip(blockClipShape),
    ) {
        DynamicSegmentedItemsColumn(
            subItems = subItems,
            hasActivePrior = hasActivePrior,
            hasActiveSubsequent = hasActiveSubsequent,
            outerCorner = outerCorner,
            innerCorner = innerCorner,
            containerColor = containerColor,
        )
    }
}

@Composable
private fun DynamicSegmentedItemsColumn(
    subItems: List<SegmentedGroupItemData>,
    hasActivePrior: Boolean,
    hasActiveSubsequent: Boolean,
    outerCorner: Dp,
    innerCorner: Dp,
    containerColor: Color,
) {
    if (subItems.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.SegmentedItemGap),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasActivePrior) {
                    Modifier.padding(top = AperireListSpacing.SegmentedItemGap)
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
                    isTop = !hasActivePrior && subIndex == 0,
                    isBottom = !hasActiveSubsequent && subIndex == lastIndex,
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
