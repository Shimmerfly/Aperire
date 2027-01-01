package com.dollchestra.aperire.ui.designsystem.kit

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyScopeMarker
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalAbsoluteTonalElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem

// region 1. 分段容器与 LazyList 编排入口

@Composable
fun AperireListGroup(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    content: AperireListGroupScope.() -> Unit,
) {
    val scope = AperireListGroupScope().apply(content)
    RenderListGroupElements(
        elements = scope.elements,
        containerColor = containerColor,
        modifier = modifier,
    )
}

fun LazyListScope.listGroup(
    keyPrefix: String,
    containerColor: Color? = null,
    bottomSpacing: Dp = 0.dp,
    animateItems: Boolean = false,
    content: AperireListGroupScope.() -> Unit,
) {
    val scope = AperireListGroupScope().apply(content)
    if (!scope.hasMountedElements()) return

    emitListGroupInLazyList(
        keyPrefix = keyPrefix,
        elements = scope.elements,
        containerColor = containerColor,
        bottomSpacing = bottomSpacing,
        animateItems = animateItems,
    )
}

/**
 * Declares structured sections directly in a [LazyListScope] with contract-enforced vertical
 * spacing across headers, standalone blocks, expandable blocks, and list groups while preserving
 * per-row lazy virtualization for static groups.
 */
fun LazyListScope.listSections(
    settings: Boolean = false,
    content: ListSectionsScope.() -> Unit,
) {
    val scope = ListSectionsScope().apply(content)
    val resolvedSections = scope.sections.mapNotNull { section ->
        val mountedBlocks = section.blocks.filter { block ->
            block !is ListSectionBlock.Group || block.hasMountedElements()
        }
        if (section.header == null && mountedBlocks.isEmpty()) null
        else section.copy(blocks = mountedBlocks)
    }

    resolvedSections.forEachIndexed { sectionIndex, section ->
        val isLastSection = sectionIndex == resolvedSections.lastIndex

        section.header?.let { headerContent ->
            val headerBottom = resolveSectionHeaderBottomSpacing(
                headerBottomSpacing = if (settings) AperireListSpacing.SettingsHeaderGap else AperireListSpacing.HeaderBottomGap,
                sectionSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.SectionGap,
                hasBlocks = section.blocks.isNotEmpty(),
                isLastSection = isLastSection,
            )
            item(
                key = "${section.keyPrefix}_header",
                contentType = "list_section_header",
            ) {
                Box(
                    modifier = Modifier
                        .fadeDuringSliderPeek()
                        .fillMaxWidth()
                        .padding(bottom = headerBottom),
                ) {
                    headerContent()
                }
            }
        }

        val lastNonExpandableIndex = section.blocks.indexOfLast { it !is ListSectionBlock.Expandable }
        section.blocks.forEachIndexed { blockIndex, block ->
            val isLastBlockInSection = blockIndex == section.blocks.lastIndex
            val hasFollowingNonExpandable = lastNonExpandableIndex > blockIndex
            emitSectionBlock(
                settings = settings,
                keyPrefix = section.keyPrefix,
                block = block,
                blockIndex = blockIndex,
                isLastBlockInSection = isLastBlockInSection,
                isLastSection = isLastSection,
                hasFollowingNonExpandable = hasFollowingNonExpandable,
            )
        }
    }
}

private fun LazyListScope.emitSectionBlock(
    settings: Boolean,
    keyPrefix: String,
    block: ListSectionBlock,
    blockIndex: Int,
    isLastBlockInSection: Boolean,
    isLastSection: Boolean,
    hasFollowingNonExpandable: Boolean,
) {
    when (block) {
        is ListSectionBlock.Standalone -> {
            val blockBottom = resolveSectionBlockBottomSpacing(
                isLastBlockInSection = isLastBlockInSection,
                isLastSection = isLastSection,
                hasFollowingNonExpandable = hasFollowingNonExpandable,
                blockSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.BlockGap,
                sectionSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.SectionGap,
            )
            item(
                key = "${keyPrefix}_${block.key}",
                contentType = block.contentType,
            ) {
                val baseModifier = if (block.fadeDuringSliderPeek) {
                    Modifier.fadeDuringSliderPeek()
                } else {
                    Modifier
                }
                Box(
                    modifier = baseModifier
                        .fillMaxWidth()
                        .padding(bottom = blockBottom),
                ) {
                    block.content()
                }
            }
        }

        is ListSectionBlock.Expandable -> {
            val spacing = resolveExpandableBlockSpacing(
                hasPriorBlock = blockIndex > 0,
                isLastBlockInSection = isLastBlockInSection,
                isLastSection = isLastSection,
                hasFollowingNonExpandable = hasFollowingNonExpandable,
                blockSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.BlockGap,
                sectionSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.SectionGap,
            )
            item(
                key = "${keyPrefix}_${block.key}",
                contentType = block.contentType,
            ) {
                val peekModifier = if (block.fadeDuringSliderPeek) {
                    Modifier.fadeDuringSliderPeek()
                } else {
                    Modifier
                }
                val outerModifier = if (spacing.outerBottom > 0.dp) {
                    peekModifier
                        .fillMaxWidth()
                        .padding(bottom = spacing.outerBottom)
                } else {
                    peekModifier.fillMaxWidth()
                }
                Box(modifier = outerModifier) {
                    AperireExpandableBlock(
                        expanded = block.expanded,
                        label = "list_expandable_block_${block.key}",
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = spacing.innerTop, bottom = spacing.innerBottom),
                        ) {
                            block.content()
                        }
                    }
                }
            }
        }

        is ListSectionBlock.Group -> {
            val blockBottom = resolveSectionBlockBottomSpacing(
                isLastBlockInSection = isLastBlockInSection,
                isLastSection = isLastSection,
                hasFollowingNonExpandable = hasFollowingNonExpandable,
                blockSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.BlockGap,
                sectionSpacing = if (settings) AperireListSpacing.SettingsGroupGap else AperireListSpacing.SectionGap,
            )
            val groupPrefix = if (block.key != null) {
                "${keyPrefix}_${block.key}"
            } else {
                "${keyPrefix}_group_$blockIndex"
            }
            emitListGroupInLazyList(
                keyPrefix = groupPrefix,
                elements = block.elements,
                containerColor = block.containerColor,
                bottomSpacing = blockBottom,
            )
        }
    }
}

// endregion

// region 2. 作用域 DSL 与元素模型

@LazyScopeMarker
class ListSectionsScope {
    internal val sections = mutableListOf<ListSectionData>()

    fun section(
        keyPrefix: String,
        @StringRes titleRes: Int? = null,
        title: String? = null,
        header: (@Composable () -> Unit)? = null,
        content: ListSectionScope.() -> Unit,
    ) {
        val resolvedHeader: (@Composable () -> Unit)? = header
            ?: title?.let { text ->
                {
                    SectionHeaderText(
                        title = text,
                        modifier = Modifier.padding(start = if (LocalSettingsStyle.current) 16.dp else 6.dp),
                    )
                }
            }
            ?: titleRes?.let { res ->
                {
                    SectionHeaderText(
                        title = stringResource(res),
                        modifier = Modifier.padding(start = if (LocalSettingsStyle.current) 16.dp else 6.dp),
                    )
                }
            }
        val sectionScope = ListSectionScope().apply(content)
        sections.add(
            ListSectionData(
                keyPrefix = keyPrefix,
                header = resolvedHeader,
                blocks = sectionScope.blocks,
            ),
        )
    }
}

@LazyScopeMarker
class ListSectionScope {
    internal val blocks = mutableListOf<ListSectionBlock>()

    fun block(
        key: String,
        contentType: Any? = "list_block",
        fadeDuringSliderPeek: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        blocks.add(
            ListSectionBlock.Standalone(
                key = key,
                contentType = contentType,
                fadeDuringSliderPeek = fadeDuringSliderPeek,
                content = content,
            ),
        )
    }

    fun expandableBlock(
        key: String,
        expanded: Boolean,
        contentType: Any? = "list_expandable_block",
        fadeDuringSliderPeek: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        blocks.add(
            ListSectionBlock.Expandable(
                key = key,
                expanded = expanded,
                contentType = contentType,
                fadeDuringSliderPeek = fadeDuringSliderPeek,
                content = content,
            ),
        )
    }

    fun listGroup(
        key: String? = null,
        containerColor: Color? = null,
        content: AperireListGroupScope.() -> Unit,
    ) {
        val groupScope = AperireListGroupScope().apply(content)
        blocks.add(
            ListSectionBlock.Group(
                key = key,
                containerColor = containerColor,
                elements = groupScope.elements,
            ),
        )
    }
}

@LazyScopeMarker
open class AperireListItemsScope {
    internal val elements = mutableListOf<ListGroupElement>()

    internal fun visibleItems(): List<ListGroupItemData> =
        elements.mapNotNull { (it as? SingleListGroupItem)?.data?.takeIf(ListGroupItemData::visible) }

    fun item(
        key: Any? = null,
        contentType: Any? = "list_item",
        visible: Boolean = true,
        containerColor: Color? = null,
        content: @Composable () -> Unit,
    ) {
        elements.add(
            SingleListGroupItem(
                ListGroupItemData(
                    key = key,
                    contentType = contentType,
                    visible = visible,
                    containerColor = containerColor,
                    content = content,
                ),
            ),
        )
    }

    fun <T> items(
        items: List<T>,
        key: ((T) -> Any)? = null,
        contentType: (T) -> Any? = { "list_item" },
        visible: (T) -> Boolean = { true },
        containerColor: ((T) -> Color?)? = null,
        itemContent: @Composable (T) -> Unit,
    ) {
        items.forEach { data ->
            item(
                key = key?.invoke(data),
                contentType = contentType(data),
                visible = visible(data),
                containerColor = containerColor?.invoke(data),
                content = { itemContent(data) },
            )
        }
    }
}

@LazyScopeMarker
class AperireListGroupScope : AperireListItemsScope() {
    internal fun hasMountedElements(): Boolean = elements.hasMountedElements()

    fun <S> animatedItems(
        targetState: S,
        orderedStates: List<S> = emptyList(),
        key: ((S) -> Any)? = null,
        blockKey: Any? = null,
        transition: AperireSwitchTransition = AperireSwitchTransition.SharedAxis(),
        content: AperireListItemsScope.(S) -> Unit,
    ) {
        elements.add(
            AnimatedListGroupItems(
                targetState = targetState,
                orderedStates = orderedStates,
                key = key,
                blockKey = blockKey,
                transition = transition,
                content = content,
            ),
        )
    }

    fun conditionalItems(
        visible: Boolean,
        key: Any? = null,
        content: AperireListItemsScope.() -> Unit,
    ) {
        elements.add(
            ConditionalListGroupItems(
                visible = visible,
                key = key,
                content = content,
            ),
        )
    }

    fun conditionalItem(
        visible: Boolean,
        key: Any? = null,
        containerColor: Color? = null,
        content: @Composable () -> Unit,
    ) {
        conditionalItems(visible = visible, key = key) {
            item(
                key = key,
                containerColor = containerColor,
                content = content,
            )
        }
    }

    fun accordionItem(
        expanded: Boolean,
        key: Any? = null,
        visible: Boolean = true,
        headerContainerColor: Color? = null,
        header: @Composable () -> Unit,
        expandedContent: AperireListItemsScope.() -> Unit,
    ) {
        elements.add(
            AccordionListGroupItem(
                key = key,
                expanded = expanded,
                visible = visible,
                headerData = ListGroupItemData(
                    key = key,
                    visible = visible,
                    containerColor = headerContainerColor,
                    content = header,
                ),
                expandedContent = expandedContent,
            ),
        )
    }
}

internal data class ListSectionData(
    val keyPrefix: String,
    val header: (@Composable () -> Unit)?,
    val blocks: List<ListSectionBlock>,
)

internal sealed interface ListSectionBlock {
    data class Standalone(
        val key: String,
        val contentType: Any?,
        val fadeDuringSliderPeek: Boolean,
        val content: @Composable () -> Unit,
    ) : ListSectionBlock

    data class Expandable(
        val key: String,
        val expanded: Boolean,
        val contentType: Any?,
        val fadeDuringSliderPeek: Boolean,
        val content: @Composable () -> Unit,
    ) : ListSectionBlock

    data class Group(
        val key: String?,
        val containerColor: Color?,
        val elements: List<ListGroupElement>,
    ) : ListSectionBlock {
        fun hasMountedElements(): Boolean = elements.hasMountedElements()
    }
}

internal sealed interface ListGroupElement {
    fun hasVisibleItems(): Boolean
    fun isDynamicElement(): Boolean = false
    fun staysMountedWhenEmpty(): Boolean = false
    fun isSplitIsland(): Boolean = false
}

internal data class SingleListGroupItem(
    val data: ListGroupItemData,
) : ListGroupElement {
    override fun hasVisibleItems(): Boolean = data.visible
}

internal class ConditionalListGroupItems(
    val visible: Boolean,
    val key: Any? = null,
    val content: AperireListItemsScope.() -> Unit,
) : ListGroupElement {
    private var cachedItems: List<ListGroupItemData>? = null

    fun getItems(): List<ListGroupItemData> =
        cachedItems ?: AperireListItemsScope().apply(content).visibleItems().also { cachedItems = it }

    override fun hasVisibleItems(): Boolean = visible && getItems().isNotEmpty()
    override fun isDynamicElement(): Boolean = true
    override fun staysMountedWhenEmpty(): Boolean = true
}

internal class AccordionListGroupItem(
    val key: Any?,
    val expanded: Boolean,
    val visible: Boolean,
    val headerData: ListGroupItemData,
    val expandedContent: AperireListItemsScope.() -> Unit,
) : ListGroupElement {
    private var cachedExpandedItems: List<ListGroupItemData>? = null

    fun getExpandedItems(): List<ListGroupItemData> =
        cachedExpandedItems ?: AperireListItemsScope().apply(expandedContent).visibleItems().also { cachedExpandedItems = it }

    override fun hasVisibleItems(): Boolean = visible
    override fun isDynamicElement(): Boolean = true
    override fun isSplitIsland(): Boolean = visible && expanded && getExpandedItems().isNotEmpty()
}

internal class AnimatedListGroupItems<S>(
    val targetState: S,
    val orderedStates: List<S> = emptyList(),
    val key: ((S) -> Any)? = null,
    val blockKey: Any? = null,
    val transition: AperireSwitchTransition = AperireSwitchTransition.SharedAxis(),
    val content: AperireListItemsScope.(S) -> Unit,
) : ListGroupElement {
    private var cachedTargetItems: List<ListGroupItemData>? = null

    fun getTargetItems(): List<ListGroupItemData> =
        cachedTargetItems ?: build(targetState).visibleItems().also { cachedTargetItems = it }

    fun build(state: S): AperireListItemsScope = AperireListItemsScope().apply { content(this, state) }

    override fun hasVisibleItems(): Boolean = getTargetItems().isNotEmpty()
    override fun isDynamicElement(): Boolean = true
    override fun staysMountedWhenEmpty(): Boolean = true
}

internal data class ListGroupItemData(
    val key: Any? = null,
    val contentType: Any? = "list_item",
    val visible: Boolean,
    val containerColor: Color? = null,
    val content: @Composable () -> Unit,
)

private fun List<ListGroupElement>.hasMountedElements(): Boolean =
    any { it.staysMountedWhenEmpty() || it.hasVisibleItems() }

// endregion

// region 3. 组渲染与间距求解

private fun LazyListScope.emitListGroupInLazyList(
    keyPrefix: String,
    elements: List<ListGroupElement>,
    containerColor: Color?,
    bottomSpacing: Dp,
    animateItems: Boolean = false,
) {
    if (elements.any { it.isDynamicElement() }) {
        val hasStaticVisible = elements.any { !it.staysMountedWhenEmpty() && it.hasVisibleItems() }
        val hasAnyVisible = hasStaticVisible || elements.any { it.hasVisibleItems() }
        item(
            key = "${keyPrefix}_group",
            contentType = "dynamic_list_group",
        ) {
            val effectiveBottomSpacing = if (bottomSpacing > 0.dp && !hasStaticVisible) {
                animateDpAsState(
                    targetValue = if (hasAnyVisible) bottomSpacing else 0.dp,
                    animationSpec = MotionTokens.expressiveCorner(),
                    label = "dynamic_list_group_bottom_spacing",
                ).value
            } else {
                bottomSpacing
            }
            val groupModifier = (if (effectiveBottomSpacing > 0.dp) {
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = effectiveBottomSpacing)
            } else {
                Modifier.fillMaxWidth()
            }).then(if (animateItems) Modifier.aperireAnimateItem(this) else Modifier)
            RenderListGroupElements(
                elements = elements,
                containerColor = containerColor ?: defaultListContainerColor(),
                modifier = groupModifier,
            )
        }
        return
    }

    val visibleItems = elements.mapNotNull { (it as? SingleListGroupItem)?.data?.takeIf(ListGroupItemData::visible) }
    if (visibleItems.isEmpty()) return

    val lastIndex = visibleItems.lastIndex
    visibleItems.forEachIndexed { index, itemData ->
        val isTop = index == 0
        val isBottom = index == lastIndex
        val resolvedKey = itemData.key?.let { "${keyPrefix}_$it" } ?: "${keyPrefix}_$index"
        val itemBottomPadding = if (isBottom) bottomSpacing else AperireListSpacing.ItemGap
        val baseSlotModifier = if (itemBottomPadding > 0.dp) {
            Modifier.padding(bottom = itemBottomPadding)
        } else {
            Modifier
        }

        item(
            key = resolvedKey,
            contentType = itemData.contentType,
        ) {
            val slotModifier = if (animateItems) {
                baseSlotModifier.aperireAnimateItem(this)
            } else {
                baseSlotModifier
            }
            ListItemHost(
                itemData = itemData,
                isTop = isTop,
                isBottom = isBottom,
                groupContainerColor = containerColor,
                modifier = slotModifier,
            )
        }
    }
}

@Composable
private fun RenderListGroupElements(
    elements: List<ListGroupElement>,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    // Keep collapsible blocks mounted when empty so exit animations complete; retain original index as fallback key.
    val mountedElements = elements.mapIndexedNotNull { originalIndex, element ->
        if (element.staysMountedWhenEmpty() || element.hasVisibleItems()) {
            originalIndex to element
        } else {
            null
        }
    }
    if (mountedElements.isEmpty()) return

    val hasAnimatedBlocks = mountedElements.any { it.second.isDynamicElement() }
    val topologies = resolveListGroupTopology(mountedElements.map { it.second })

    Column(modifier = modifier) {
        mountedElements.forEachIndexed { elemIndex, (originalIndex, element) ->
            val topology = topologies[elemIndex]

            when (element) {
                is SingleListGroupItem -> key(element.data.key ?: originalIndex) {
                    val slotModifier = if (topology.topGap) {
                        Modifier.padding(top = AperireListSpacing.ItemGap)
                    } else {
                        Modifier
                    }
                    ListItemHost(
                        itemData = element.data,
                        isTop = topology.isTop,
                        isBottom = topology.isBottom,
                        groupContainerColor = containerColor,
                        animateCorners = hasAnimatedBlocks,
                        modifier = slotModifier,
                    )
                }

                is AccordionListGroupItem -> key(element.key ?: originalIndex) {
                    RenderAccordionListItem(
                        element = element,
                        topology = topology,
                        containerColor = containerColor,
                    )
                }

                is AnimatedListGroupItems<*> -> key(element.blockKey ?: originalIndex) {
                    RenderAnimatedListItems(
                        element = element,
                        topology = topology,
                        containerColor = containerColor,
                    )
                }

                is ConditionalListGroupItems -> key(element.key ?: originalIndex) {
                    RenderConditionalListItems(
                        element = element,
                        topology = topology,
                        containerColor = containerColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun ListItemHost(
    itemData: ListGroupItemData,
    isTop: Boolean,
    isBottom: Boolean,
    groupContainerColor: Color?,
    modifier: Modifier = Modifier,
    animateCorners: Boolean = false,
) {
    val itemShapes: AperireListItemShapes
    val baseShape: CornerBasedShape
    if (animateCorners) {
        baseShape = rememberAnimatedVerticalCornersShape(
            topCorner = if (isTop) ListOuterCorner else ListInnerCorner,
            bottomCorner = if (isBottom) ListOuterCorner else ListInnerCorner,
            labelPrefix = "list_item",
        )
        val pressedShape = pressedListItemShapeForPosition(isTop, isBottom)
        itemShapes = remember(baseShape, pressedShape) {
            AperireListItemShapes(shape = baseShape, pressedShape = pressedShape)
        }
    } else {
        itemShapes = listItemShapesForPosition(isTop, isBottom)
        baseShape = itemShapes.shape
    }
    val itemContainerColor = itemData.containerColor ?: groupContainerColor ?: MaterialTheme.colorScheme.surfaceBright

    CompositionLocalProvider(
        LocalListItemShape provides baseShape,
        LocalListItemShapes provides itemShapes,
        LocalListContainerColor provides itemContainerColor,
        LocalAbsoluteTonalElevation provides 0.dp,
    ) {
        if (modifier === Modifier) {
            itemData.content()
        } else {
            Box(modifier = modifier) {
                itemData.content()
            }
        }
    }
}

@Composable
private fun RenderAccordionListItem(
    element: AccordionListGroupItem,
    topology: ListElementTopology,
    containerColor: Color,
) {
    val subItems = element.getExpandedItems()
    val isExpandedWithChildren = element.visible && element.expanded && subItems.isNotEmpty()
    val slotModifier = if (topology.topGap) {
        Modifier.padding(top = AperireListSpacing.ItemGap)
    } else {
        Modifier
    }

    Column(modifier = slotModifier.fillMaxWidth()) {
        ListItemHost(
            itemData = element.headerData,
            isTop = topology.isTop,
            isBottom = topology.isBottom,
            groupContainerColor = containerColor,
            animateCorners = true,
        )

        AperireExpandableBlock(
            expanded = isExpandedWithChildren,
            label = "list_accordion_body",
            modifier = Modifier.clip(AccordionBodyClipShape),
        ) {
            DynamicListItemsColumn(
                subItems = subItems,
                isTop = false,
                isBottom = true,
                topGap = true,
                bottomGap = false,
                containerColor = containerColor,
            )
        }
    }
}

private val AccordionBodyClipShape = RoundedCornerShape(
    topStart = 0.dp,
    topEnd = 0.dp,
    bottomStart = ListOuterCorner,
    bottomEnd = ListOuterCorner,
)

@Composable
private fun <S> RenderAnimatedListItems(
    element: AnimatedListGroupItems<S>,
    topology: ListElementTopology,
    containerColor: Color,
) {
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (topology.topGap) 0.dp else if (topology.isTop) ListOuterCorner else ListInnerCorner,
        bottomCorner = if (topology.bottomGap) 0.dp else if (topology.isBottom) ListOuterCorner else ListInnerCorner,
        labelPrefix = "list_animated_clip",
    )

    AperireDirectionalSwitchContent(
        targetState = element.targetState,
        orderedItems = element.orderedStates,
        transition = element.transition.withClip(false),
        contentKey = element.key ?: { state: S -> state ?: Unit },
        label = "list_animated_items",
        modifier = Modifier
            .fillMaxWidth()
            .clip(blockClipShape),
    ) { state ->
        // Freeze exiting state's topology to its last active snapshot so corners and gaps do not jump on exit.
        val capturedTopology = remember(state) { mutableStateOf(topology) }
        if (state == element.targetState) {
            capturedTopology.value = topology
        }
        val effectiveTopology = capturedTopology.value
        val subItems = if (state == element.targetState) {
            element.getTargetItems()
        } else {
            element.build(state).visibleItems()
        }

        DynamicListItemsColumn(
            subItems = subItems,
            isTop = effectiveTopology.isTop,
            isBottom = effectiveTopology.isBottom,
            topGap = effectiveTopology.topGap,
            bottomGap = effectiveTopology.bottomGap,
            containerColor = containerColor,
        )
    }
}

@Composable
private fun RenderConditionalListItems(
    element: ConditionalListGroupItems,
    topology: ListElementTopology,
    containerColor: Color,
) {
    val subItems = element.getItems()
    val isVisible = element.visible && subItems.isNotEmpty()
    val blockClipShape = rememberAnimatedVerticalCornersShape(
        topCorner = if (topology.topGap) 0.dp else if (topology.isTop) ListOuterCorner else ListInnerCorner,
        bottomCorner = if (topology.bottomGap) 0.dp else if (topology.isBottom) ListOuterCorner else ListInnerCorner,
        labelPrefix = "list_conditional_clip",
    )

    AperireExpandableBlock(
        expanded = isVisible,
        label = "list_conditional_items",
        modifier = Modifier.clip(blockClipShape),
    ) {
        DynamicListItemsColumn(
            subItems = subItems,
            isTop = topology.isTop,
            isBottom = topology.isBottom,
            topGap = topology.topGap,
            bottomGap = topology.bottomGap,
            containerColor = containerColor,
        )
    }
}

@Composable
private fun DynamicListItemsColumn(
    subItems: List<ListGroupItemData>,
    isTop: Boolean,
    isBottom: Boolean,
    topGap: Boolean,
    bottomGap: Boolean,
    containerColor: Color,
) {
    if (subItems.isEmpty()) return
    val topPadding = if (topGap) AperireListSpacing.ItemGap else 0.dp
    val bottomPadding = if (bottomGap) AperireListSpacing.ItemGap else 0.dp
    Column(
        verticalArrangement = Arrangement.spacedBy(AperireListSpacing.ItemGap),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (topPadding > 0.dp || bottomPadding > 0.dp) {
                    Modifier.padding(top = topPadding, bottom = bottomPadding)
                } else {
                    Modifier
                },
            ),
    ) {
        val lastIndex = subItems.lastIndex
        subItems.forEachIndexed { subIndex, itemData ->
            key(itemData.key ?: subIndex) {
                ListItemHost(
                    itemData = itemData,
                    isTop = isTop && subIndex == 0,
                    isBottom = isBottom && subIndex == lastIndex,
                    groupContainerColor = containerColor,
                    animateCorners = true,
                )
            }
        }
    }
}

@Immutable
data class AccordionListPosition(
    val isTop: Boolean,
    val isBottom: Boolean,
)

/**
 * Resolves outer top/bottom corner flags for virtualized `LazyColumn` accordion lists where each
 * expanded item splits into an independent rounded island together with its child rows.
 */
fun resolveAccordionListPositions(
    count: Int,
    isExpanded: (Int) -> Boolean,
): List<AccordionListPosition> {
    if (count <= 0) return emptyList()
    val expandedFlags = BooleanArray(count, isExpanded)
    val lastIndex = count - 1
    return List(count) { index ->
        val expanded = expandedFlags[index]
        val isTop = expanded || index == 0 || expandedFlags[index - 1]
        val isBottom = !expanded && (index == lastIndex || expandedFlags[index + 1])
        AccordionListPosition(isTop = isTop, isBottom = isBottom)
    }
}

@Immutable
internal data class ListElementTopology(
    val isTop: Boolean,
    val isBottom: Boolean,
    val topGap: Boolean,
    val bottomGap: Boolean,
)

/**
 * Computes outer corner and animated gap ownership for mounted `AperireListGroup` elements.
 * Collapsible containers own the gap facing adjacent stable rows so collapse animations shrink
 * row height and gap together without a frame-0 jump on neighboring rows.
 */
internal fun resolveListGroupTopology(
    elements: List<ListGroupElement>,
): List<ListElementTopology> {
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
        val isTop = if (island[i]) true else prevActive[i].let { it == -1 || island[it] }
        val isBottom = if (island[i]) false else nextActive[i].let { it == -1 || island[it] }
        val topGap: Boolean
        val bottomGap: Boolean
        if (stable[i]) {
            topGap = hasPriorStable[i]
            bottomGap = false
        } else {
            topGap = hasPriorStable[i] || (!hasSubsequentStable[i] && prevActive[i] != -1)
            bottomGap = !hasPriorStable[i] && hasSubsequentStable[i]
        }
        ListElementTopology(
            isTop = isTop,
            isBottom = isBottom,
            topGap = topGap,
            bottomGap = bottomGap,
        )
    }
}

internal data class ExpandableBlockSpacing(
    val innerTop: Dp,
    val innerBottom: Dp,
    val outerBottom: Dp,
)

internal fun resolveSectionHeaderBottomSpacing(
    hasBlocks: Boolean,
    isLastSection: Boolean,
    headerBottomSpacing: Dp = AperireListSpacing.HeaderBottomGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): Dp = when {
    hasBlocks -> headerBottomSpacing
    isLastSection -> 0.dp
    else -> sectionSpacing
}

internal fun resolveSectionBlockBottomSpacing(
    isLastBlockInSection: Boolean,
    isLastSection: Boolean,
    hasFollowingNonExpandable: Boolean = !isLastBlockInSection,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): Dp = when {
    !isLastBlockInSection && hasFollowingNonExpandable -> blockSpacing
    !isLastBlockInSection -> 0.dp
    !isLastSection -> sectionSpacing
    else -> 0.dp
}

internal fun resolveExpandableBlockSpacing(
    hasPriorBlock: Boolean,
    isLastBlockInSection: Boolean,
    isLastSection: Boolean,
    hasFollowingNonExpandable: Boolean,
    blockSpacing: Dp = AperireListSpacing.BlockGap,
    sectionSpacing: Dp = AperireListSpacing.SectionGap,
): ExpandableBlockSpacing = if (hasFollowingNonExpandable) {
    ExpandableBlockSpacing(
        innerTop = 0.dp,
        innerBottom = blockSpacing,
        outerBottom = 0.dp,
    )
} else {
    ExpandableBlockSpacing(
        innerTop = if (hasPriorBlock) blockSpacing else 0.dp,
        innerBottom = 0.dp,
        outerBottom = if (isLastBlockInSection && !isLastSection) sectionSpacing else 0.dp,
    )
}

// endregion
