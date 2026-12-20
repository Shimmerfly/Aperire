package com.dollchestra.aperire.ui.library

import android.os.SystemClock
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.system.DarkModePreference
import com.dollchestra.aperire.ui.ThemeModeIconButton
import com.dollchestra.aperire.ui.components.resolveDisplayName
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.FloatingDockSurface
import com.dollchestra.aperire.ui.designsystem.kit.rememberPressStateIndication
import kotlin.math.roundToInt
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import com.dollchestra.aperire.ui.navigation.ACTIVITY_OFFSET_DP
import com.dollchestra.aperire.ui.navigation.ACTIVITY_TRANSITION_MILLIS
import com.dollchestra.aperire.ui.navigation.NavigationBackGestureHandler
import com.dollchestra.aperire.ui.navigation.computeAospVerticalShift
import com.dollchestra.aperire.ui.navigation.createAospGestureInterpolator
import com.dollchestra.aperire.ui.navigation.rememberAospEmphasizedEasing
import com.dollchestra.aperire.ui.navigation.windowCornerRadius
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private val SELECTION_DOCK_ITEM_GAP = 10.dp
private val SELECTION_DOCK_ACTION_WIDTH = 48.dp
private val SELECTION_DOCK_ACTION_HEIGHT = 44.dp
private val SELECTION_DOCK_BACK_SLIDE = 18.dp
private val TITLE_BADGE_HEIGHT = 20.dp
private val TITLE_BADGE_CHEVRON_SIZE = 14.dp
private val TITLE_BADGE_BOTTOM_OFFSET = 3.dp

// region 1. Top Bar & Selection Dock

@Composable
internal fun BookshelfTopBarNavigationIcon(
    isInSelectionMode: Boolean,
    activeGroup: BookGroup?,
    drillDownGestureProgressProvider: () -> Float,
    selectionBackProgressProvider: () -> Float,
    onCloseSelection: () -> Unit,
    onBackFromGroup: () -> Unit,
) {
    AnimatedVisibility(
        visible = isInSelectionMode || activeGroup != null,
        enter = fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
            expandHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
            shrinkHorizontally(animationSpec = spring(stiffness = Spring.StiffnessMedium)),
    ) {
        AnimatedContent(
            targetState = isInSelectionMode,
            transitionSpec = {
                (fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                    scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ))
                    .togetherWith(
                        fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                            scaleOut(
                                targetScale = 0.72f,
                                animationSpec = spring(stiffness = Spring.StiffnessMedium)
                            )
                    )
            },
            label = "bookshelf_nav_icon_mode",
        ) { inSelection ->
            val progressProvider = if (inSelection) selectionBackProgressProvider else drillDownGestureProgressProvider
            IconButton(
                onClick = if (inSelection) onCloseSelection else onBackFromGroup,
                modifier = Modifier.graphicsLayer {
                    val p = progressProvider()
                    if (p > 0f) {
                        val s = 1f - p * 0.25f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - p * 0.85f).coerceIn(0f, 1f)
                    }
                }
            ) {
                Icon(
                    imageVector = if (inSelection) AperireIcons.Close else AperireIcons.ArrowBack,
                    contentDescription = stringResource(
                        if (inSelection) R.string.bookshelf_action_close_selection else DesignSystemR.string.action_back
                    )
                )
            }
        }
    }
}

@Composable
internal fun BookshelfTopBarTitle(
    isInSelectionMode: Boolean,
    selectedCount: Int,
    activeGroup: BookGroup?,
    cachedGroup: BookGroup?,
    parentGroupName: String?,
    cachedParentGroupName: String?,
    drillDownGestureProgressProvider: () -> Float,
    selectionBackProgressProvider: () -> Float,
    isCategoryBarHidden: Boolean = false,
    categories: List<BookshelfCategory> = emptyList(),
    selectedCategory: BookshelfCategory = BookshelfCategory.All,
    categoryCounts: Map<String, Int> = emptyMap(),
    isCategoryMenuExpanded: Boolean = false,
    onCategoryMenuExpandedChange: (Boolean) -> Unit = {},
    onSelectCategory: (BookshelfCategory) -> Unit = {},
) {
    val targetState = when {
        isInSelectionMode -> "selection"
        activeGroup != null -> "group:${activeGroup.type.name}:${activeGroup.key}:${parentGroupName.orEmpty()}"
        isCategoryBarHidden && categories.size > 1 -> "category_switcher"
        else -> "home"
    }
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                .togetherWith(
                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                )
        },
        label = "bookshelf_title_anim"
    ) { mode ->
        when {
            mode == "selection" -> {
                AperireTickerText(
                    text = pluralStringResource(R.plurals.bookshelf_selection_count, selectedCount, selectedCount),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    label = "bookshelf_selection_count_ticker",
                    modifier = Modifier.graphicsLayer {
                        val p = selectionBackProgressProvider()
                        if (p > 0f) {
                            alpha = (1f - p * 0.75f).coerceIn(0f, 1f)
                            translationX = -p * 16.dp.toPx()
                        }
                    }
                )
            }
            mode.startsWith("group:") -> {
                val displayGroup = activeGroup ?: cachedGroup
                val displayParentName = if (activeGroup != null) parentGroupName else cachedParentGroupName
                displayGroup?.let { grp ->
                    val countText = pluralStringResource(R.plurals.bookshelf_group_book_count, grp.bookCount, grp.bookCount)
                    val subtitleText = if (!displayParentName.isNullOrBlank()) {
                        stringResource(R.string.bookshelf_subgroup_header_subtitle, displayParentName, countText)
                    } else {
                        countText
                    }
                    Column(
                        modifier = Modifier.graphicsLayer {
                            val p = drillDownGestureProgressProvider()
                            if (p > 0f) {
                                alpha = (1f - p * 0.75f).coerceIn(0f, 1f)
                                translationX = -p * 16.dp.toPx()
                            }
                        }
                    ) {
                        Text(
                            text = grp.resolveDisplayName(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            mode == "category_switcher" -> {
                BookshelfCategoryTitleDropdown(
                    categories = categories,
                    selectedCategory = selectedCategory,
                    categoryCounts = categoryCounts,
                    expanded = isCategoryMenuExpanded,
                    onExpandedChange = onCategoryMenuExpandedChange,
                    onSelectCategory = onSelectCategory,
                )
            }
            else -> {
                val activeCount = if (isCategoryBarHidden) categoryCounts[selectedCategory.key] else null
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bookshelf_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (activeCount != null) {
                        BookshelfCategoryTitleBadge(
                            count = activeCount,
                            showChevron = false,
                            isFilteredCategory = false,
                            expanded = false,
                            arrowRotation = 0f,
                            modifier = Modifier.padding(bottom = TITLE_BADGE_BOTTOM_OFFSET),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookshelfCategoryTitleDropdown(
    categories: List<BookshelfCategory>,
    selectedCategory: BookshelfCategory,
    categoryCounts: Map<String, Int>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectCategory: (BookshelfCategory) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val haptics = AperireHaptics.current
    val titleText = when (selectedCategory) {
        BookshelfCategory.All -> stringResource(R.string.bookshelf_title)
        is BookshelfCategory.Custom -> selectedCategory.name
    }
    val activeCount = categoryCounts[selectedCategory.key]
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "bookshelf_category_arrow_rotation",
    )
    val rowInteractionSource = remember { MutableInteractionSource() }
    var badgePositionInRow by remember { mutableStateOf(Offset.Zero) }
    var badgeSize by remember { mutableStateOf(IntSize.Zero) }
    val badgeInteractionSource = rememberMappedBadgeInteractionSource(
        source = rowInteractionSource,
        badgePositionProvider = { badgePositionInRow },
        badgeSizeProvider = { badgeSize },
    )

    Box {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clickable(
                    interactionSource = rowInteractionSource,
                    indication = null,
                    role = Role.Button,
                ) {
                    haptics.click()
                    onExpandedChange(!expanded)
                }
                .padding(vertical = 2.dp),
        ) {
            AnimatedContent(
                targetState = titleText,
                transitionSpec = {
                    fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                        .togetherWith(
                            fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                        )
                },
                label = "bookshelf_category_title_text",
                modifier = Modifier.weight(1f, fill = false),
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BookshelfCategoryTitleBadge(
                count = activeCount,
                showChevron = true,
                isFilteredCategory = selectedCategory is BookshelfCategory.Custom,
                expanded = expanded,
                arrowRotation = arrowRotation,
                interactionSource = badgeInteractionSource,
                modifier = Modifier
                    .onPlaced { coordinates ->
                        badgePositionInRow = coordinates.positionInParent()
                        badgeSize = coordinates.size
                    }
                    .padding(bottom = TITLE_BADGE_BOTTOM_OFFSET),
            )
        }

        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = { onExpandedChange(false) },
            ) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes(),
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    categories.forEachIndexed { index, category ->
                        val label = when (category) {
                            BookshelfCategory.All -> stringResource(R.string.bookshelf_category_all)
                            is BookshelfCategory.Custom -> category.name
                        }
                        val count = categoryCounts[category.key]
                        SelectableDropdownMenuItem(
                            text = { Text(label) },
                            selected = category.key == selectedCategory.key,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onExpandedChange(false)
                                if (category.key != selectedCategory.key) {
                                    onSelectCategory(category)
                                }
                            },
                            shapes = MenuDefaults.itemShape(
                                index = index,
                                count = categories.size
                            ),
                            trailingContent = if (count != null) {
                                {
                                    Text(
                                        text = count.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    )
                                }
                            } else {
                                null
                            },
                            selectedLeadingIcon = {
                                Icon(
                                    AperireIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(MenuDefaults.LeadingIconSize),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberMappedBadgeInteractionSource(
    source: MutableInteractionSource,
    badgePositionProvider: () -> Offset,
    badgeSizeProvider: () -> IntSize,
): MutableInteractionSource {
    val target = remember { MutableInteractionSource() }
    val latestPositionProvider by rememberUpdatedState(badgePositionProvider)
    val latestSizeProvider by rememberUpdatedState(badgeSizeProvider)

    LaunchedEffect(source, target) {
        val mappedPresses = HashMap<PressInteraction.Press, PressInteraction.Press>()
        source.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    val badgePos = latestPositionProvider()
                    val badgeSize = latestSizeProvider()
                    val localPos = Offset(
                        x = (interaction.pressPosition.x - badgePos.x)
                            .coerceIn(0f, badgeSize.width.toFloat()),
                        y = (interaction.pressPosition.y - badgePos.y)
                            .coerceIn(0f, badgeSize.height.toFloat()),
                    )
                    val mapped = PressInteraction.Press(localPos)
                    mappedPresses[interaction] = mapped
                    target.emit(mapped)
                }
                is PressInteraction.Release -> {
                    mappedPresses.remove(interaction.press)?.let {
                        target.emit(PressInteraction.Release(it))
                    }
                }
                is PressInteraction.Cancel -> {
                    mappedPresses.remove(interaction.press)?.let {
                        target.emit(PressInteraction.Cancel(it))
                    }
                }
            }
        }
    }
    return target
}

@Composable
private fun BookshelfCategoryTitleBadge(
    count: Int?,
    showChevron: Boolean,
    isFilteredCategory: Boolean,
    expanded: Boolean,
    arrowRotation: Float,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val targetContainerColor = when {
        expanded -> colorScheme.primaryContainer
        isFilteredCategory -> colorScheme.secondaryContainer
        else -> colorScheme.surfaceContainerHighest
    }
    val targetContentColor = when {
        expanded -> colorScheme.onPrimaryContainer
        isFilteredCategory -> colorScheme.onSecondaryContainer
        else -> colorScheme.onSurfaceVariant
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bookshelf_title_badge_container",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "bookshelf_title_badge_content",
    )
    val countTextStyle = MaterialTheme.typography.labelSmall.copy(
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val rippleIndication = LocalIndication.current

    Surface(
        shape = PillShape,
        color = containerColor,
        modifier = modifier.animateContentSize(
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        ),
    ) {
        val badgeIndicationModifier = if (interactionSource != null) {
            Modifier.indication(
                interactionSource = interactionSource,
                indication = rippleIndication,
            )
        } else {
            Modifier
        }
        when {
            count != null && showChevron -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                    modifier = badgeIndicationModifier
                        .height(TITLE_BADGE_HEIGHT)
                        .padding(start = 7.dp, end = 3.dp),
                ) {
                    Text(
                        text = count.toString(),
                        style = countTextStyle,
                        color = contentColor,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowDown,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier
                            .size(TITLE_BADGE_CHEVRON_SIZE)
                            .graphicsLayer { rotationZ = arrowRotation },
                    )
                }
            }
            showChevron -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = badgeIndicationModifier.size(TITLE_BADGE_HEIGHT),
                ) {
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowDown,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier
                            .size(TITLE_BADGE_CHEVRON_SIZE)
                            .graphicsLayer { rotationZ = arrowRotation },
                    )
                }
            }
            count != null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = badgeIndicationModifier
                        .height(TITLE_BADGE_HEIGHT)
                        .padding(horizontal = 7.dp),
                ) {
                    Text(
                        text = count.toString(),
                        style = countTextStyle,
                        color = contentColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookshelfTopBarActions(
    isInSelectionMode: Boolean,
    selectedBookIds: Set<Long>,
    selectionBackProgressProvider: () -> Float,
    targetSelectableBooks: List<Book>,
    onSelectAllToggle: (targetBooks: List<Book>) -> Unit,
    onOpenViewOptions: () -> Unit,
    onNavigateToImport: () -> Unit,
    transferAction: @Composable RowScope.() -> Unit,
    darkMode: DarkModePreference,
    onToggleTheme: (Offset) -> Unit,
    isMoreMenuExpanded: Boolean,
    onMoreMenuExpandedChange: (Boolean) -> Unit,
    onAddCategory: () -> Unit,
    onManageCategories: () -> Unit,
    isRoamMode: Boolean = false,
    hasRoamBooks: Boolean = false,
    onRoamSerendipity: () -> Unit = {},
    onRoamShuffle: () -> Unit = {},
) {
    AnimatedContent(
        targetState = isInSelectionMode,
        transitionSpec = {
            (fadeIn(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)) +
                scaleIn(
                    initialScale = 0.72f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ))
                .togetherWith(
                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)) +
                        scaleOut(
                            targetScale = 0.72f,
                            animationSpec = spring(stiffness = Spring.StiffnessMedium)
                        )
                )
        },
        label = "bookshelf_top_bar_actions"
    ) { inSelection ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (inSelection) {
                Modifier.graphicsLayer {
                    val p = selectionBackProgressProvider()
                    if (p > 0f) {
                        val s = 1f - p * 0.15f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - p * 0.85f).coerceIn(0f, 1f)
                    }
                }
            } else {
                Modifier
            }
        ) {
            if (inSelection) {
                val allSelected = targetSelectableBooks.isNotEmpty() && targetSelectableBooks.all { it.id in selectedBookIds }
                BookshelfTooltipIconButton(
                    icon = if (allSelected) AperireIcons.Deselect else AperireIcons.SelectAll,
                    label = stringResource(
                        if (allSelected) R.string.bookshelf_action_deselect_all else R.string.bookshelf_action_select_all
                    ),
                    onClick = { onSelectAllToggle(targetSelectableBooks) },
                )
            } else {
                transferAction()
                BookshelfTooltipIconButton(
                    icon = AperireIcons.Sort,
                    label = stringResource(R.string.bookshelf_action_sort),
                    onClick = onOpenViewOptions,
                )
                ThemeModeIconButton(
                    darkMode = darkMode,
                    onToggle = onToggleTheme,
                )
                BookshelfOverflowMenuButton(
                    expanded = isMoreMenuExpanded,
                    onExpandedChange = onMoreMenuExpandedChange,
                    showRoamActions = isRoamMode && hasRoamBooks,
                    onRoamSerendipity = onRoamSerendipity,
                    onRoamShuffle = onRoamShuffle,
                    onNavigateToImport = onNavigateToImport,
                    onAddCategory = onAddCategory,
                    onManageCategories = onManageCategories,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfOverflowMenuButton(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    showRoamActions: Boolean,
    onRoamSerendipity: () -> Unit,
    onRoamShuffle: () -> Unit,
    onNavigateToImport: () -> Unit,
    onAddCategory: () -> Unit,
    onManageCategories: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val haptics = AperireHaptics.current
    val moreLabel = stringResource(R.string.book_detail_more_actions)

    Box {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = {
                PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                    Text(moreLabel)
                }
            },
            state = rememberTooltipState(),
        ) {
            IconButton(
                onClick = {
                    haptics.click()
                    onExpandedChange(!expanded)
                },
            ) {
                Icon(imageVector = AperireIcons.MoreVert, contentDescription = moreLabel)
            }
        }

        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = { onExpandedChange(false) },
            ) {
                val groupCount = if (showRoamActions) 3 else 2
                val importGroupIndex = if (showRoamActions) 1 else 0
                val manageGroupIndex = if (showRoamActions) 2 else 1
                if (showRoamActions) {
                    DropdownMenuGroup(
                        shapes = MenuDefaults.groupShape(index = 0, count = groupCount),
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.bookshelf_roam_serendipity)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onExpandedChange(false)
                                onRoamSerendipity()
                            },
                            shapes = MenuDefaults.itemShape(index = 0, count = 2),
                            leadingIcon = {
                                Icon(imageVector = AperireIcons.AutoAwesome, contentDescription = null)
                            },
                        )
                        SelectableDropdownMenuItem(
                            text = { Text(stringResource(R.string.bookshelf_roam_shuffle)) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onExpandedChange(false)
                                onRoamShuffle()
                            },
                            shapes = MenuDefaults.itemShape(index = 1, count = 2),
                            leadingIcon = {
                                Icon(imageVector = AperireIcons.Shuffle, contentDescription = null)
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                }

                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(index = importGroupIndex, count = groupCount),
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectableDropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_import_cd)) },
                        selected = false,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onExpandedChange(false)
                            onNavigateToImport()
                        },
                        shapes = MenuDefaults.itemShape(index = 0, count = 1),
                        leadingIcon = {
                            Icon(imageVector = AperireIcons.LibraryAdd, contentDescription = null)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(index = manageGroupIndex, count = groupCount),
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectableDropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_add_category_title)) },
                        selected = false,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onExpandedChange(false)
                            onAddCategory()
                        },
                        shapes = MenuDefaults.itemShape(index = 0, count = 2),
                        leadingIcon = {
                            Icon(imageVector = AperireIcons.Add, contentDescription = null)
                        },
                    )
                    SelectableDropdownMenuItem(
                        text = { Text(stringResource(R.string.bookshelf_settings_category_title)) },
                        selected = false,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onExpandedChange(false)
                            onManageCategories()
                        },
                        shapes = MenuDefaults.itemShape(index = 1, count = 2),
                        leadingIcon = {
                            Icon(imageVector = AperireIcons.Category, contentDescription = null)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookshelfTooltipIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                Text(label)
            }
        },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            Icon(imageVector = icon, contentDescription = label)
        }
    }
}

/**
 * 书架多选态底部上下文悬浮操作栏：与主界面悬浮导航条共享相同底距与「左主药丸 + 右独立圆钮」几何语言，
 * 将批量对象操作下沉至拇指区并将删除动作独立隔离。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookshelfSelectionDock(
    visible: Boolean,
    singleSelectedBookId: Long?,
    canMergeGroups: Boolean,
    canUploadToCloud: Boolean,
    selectionBackProgressProvider: () -> Float,
    onOpenCategoryAssignment: () -> Unit,
    onOpenUploadToCloud: () -> Unit,
    onOpenMergeGroups: () -> Unit,
    onOpenBookDetail: (Long) -> Unit,
    onOpenDeleteConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    canTogglePin: Boolean = false,
    isPinnedSelection: Boolean = false,
    onTogglePin: () -> Unit = {},
) {
    val navBars = WindowInsets.navigationBars
    val mandatoryGestures = WindowInsets.mandatorySystemGestures
    val ime = WindowInsets.ime
    val haptics = AperireHaptics.current
    val colors = MaterialTheme.colorScheme
    val shadowLevel = AperireShadowLevel.Floating

    // 退场过渡帧保留最后一次有效的单选 ID 与预测返回进度，避免按钮收缩或松手提交瞬间闪回跳变。
    val cachedSingleBookIdRef = remember { LastNonNullRef<Long>() }
    if (singleSelectedBookId != null) {
        cachedSingleBookIdRef.value = singleSelectedBookId
    }
    val latchedBackProgress = remember { floatArrayOf(0f) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
            scaleIn(
                initialScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = MotionTokens.BouncyInteractiveFloat,
            ) +
            slideInVertically(
                animationSpec = MotionTokens.bouncyInteractive<IntOffset>(),
                initialOffsetY = { it / 2 },
            ),
        exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
            scaleOut(
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = MotionTokens.SnappyNoBounceFloat,
            ) +
            slideOutVertically(
                animationSpec = MotionTokens.SmoothPlacementIntOffset,
                targetOffsetY = { it / 2 },
            ),
        modifier = modifier
            .layout { measurable, constraints ->
                val rawBottom = DockMetrics.resolveBottomOffsetPx(
                    navigationBarBottomPx = navBars.getBottom(this),
                    mandatoryGesturesBottomPx = mandatoryGestures.getBottom(this),
                    imeBottomPx = ime.getBottom(this),
                    bottomMarginPx = DockMetrics.BottomMargin.roundToPx(),
                )
                val bleedBottomPx = shadowLevel.bleedBottom.roundToPx()
                val extraBottom = (rawBottom - bleedBottomPx).coerceAtLeast(0)
                val overflowOffsetY = (bleedBottomPx - rawBottom).coerceAtLeast(0)
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height + extraBottom) {
                    placeable.place(0, overflowOffsetY)
                }
            }
            .padding(
                top = (DockMetrics.ContentGap - shadowLevel.bleedTop).coerceAtLeast(0.dp),
                start = (DockMetrics.HorizontalMargin - shadowLevel.bleedHorizontal).coerceAtLeast(0.dp),
                end = (DockMetrics.HorizontalMargin - shadowLevel.bleedHorizontal).coerceAtLeast(0.dp),
            ),
    ) {
        // 离屏层（alpha < 1）外包阴影安全留白，防止预测返回与进出场淡变裁切 2D 双层软阴影。
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val p = if (visible) {
                        selectionBackProgressProvider().coerceIn(0f, 1f).also { latchedBackProgress[0] = it }
                    } else {
                        latchedBackProgress[0]
                    }
                    if (p > 0f) {
                        val scale = 1f - p * 0.08f
                        scaleX = scale
                        scaleY = scale
                        translationY = SELECTION_DOCK_BACK_SLIDE.toPx() * p
                        alpha = (1f - p * 0.85f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                }
                .padding(shadowLevel.bleedInsets),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SELECTION_DOCK_ITEM_GAP),
            ) {
                FloatingDockSurface {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .height(DockMetrics.Height)
                            .padding(horizontal = 8.dp),
                    ) {
                        SelectionDockActionButton(
                            icon = AperireIcons.Category,
                            label = stringResource(R.string.bookshelf_book_action_set_category),
                            tint = colors.primary,
                            onClick = onOpenCategoryAssignment,
                        )

                        SelectionDockConditionalSlot(visible = canTogglePin) {
                            val pinLabel = stringResource(
                                if (isPinnedSelection) R.string.bookshelf_action_unpin else R.string.bookshelf_action_pin
                            )
                            SelectionDockActionButton(
                                icon = if (isPinnedSelection) AperireIcons.KeepOff else AperireIcons.Keep,
                                label = pinLabel,
                                tint = if (isPinnedSelection) colors.onSecondaryContainer else colors.primary,
                                containerColor = if (isPinnedSelection) colors.secondaryContainer else Color.Transparent,
                                onClick = onTogglePin,
                            )
                        }

                        SelectionDockConditionalSlot(visible = canUploadToCloud) {
                            SelectionDockActionButton(
                                icon = AperireIcons.CloudUpload,
                                label = stringResource(R.string.bookshelf_book_action_upload_to_cloud),
                                tint = colors.primary,
                                onClick = onOpenUploadToCloud,
                            )
                        }

                        SelectionDockConditionalSlot(visible = canMergeGroups) {
                            SelectionDockActionButton(
                                icon = AperireIcons.Merge,
                                label = stringResource(R.string.bookshelf_action_merge_groups),
                                tint = colors.onSecondaryContainer,
                                containerColor = colors.secondaryContainer,
                                onClick = onOpenMergeGroups,
                            )
                        }

                        SelectionDockConditionalSlot(visible = singleSelectedBookId != null) {
                            SelectionDockActionButton(
                                icon = AperireIcons.Info,
                                label = stringResource(R.string.bookshelf_action_detail),
                                tint = colors.onSurfaceVariant,
                                onClick = {
                                    val targetId = singleSelectedBookId ?: cachedSingleBookIdRef.value
                                    if (targetId != null) {
                                        onOpenBookDetail(targetId)
                                    }
                                },
                            )
                        }
                    }
                }

                val deleteLabel = stringResource(R.string.bookshelf_book_action_delete)
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                            Text(deleteLabel)
                        }
                    },
                    state = rememberTooltipState(),
                ) {
                    FloatingDockSurface(
                        shape = CircleShape,
                        color = colors.errorContainer,
                        modifier = Modifier.size(DockMetrics.Height),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = rememberPressStateIndication(color = colors.onErrorContainer),
                                    role = Role.Button,
                                    onClickLabel = deleteLabel,
                                ) {
                                    haptics.click()
                                    onOpenDeleteConfirm()
                                },
                        ) {
                            Icon(
                                imageVector = AperireIcons.Delete,
                                contentDescription = deleteLabel,
                                tint = colors.onErrorContainer,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionDockConditionalSlot(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat) +
            scaleIn(initialScale = 0.78f, animationSpec = MotionTokens.SnappyToggleFloat) +
            expandHorizontally(animationSpec = MotionTokens.SmoothPlacementIntSize),
        exit = fadeOut(animationSpec = MotionTokens.SnappyNoBounceFloat) +
            scaleOut(targetScale = 0.78f, animationSpec = MotionTokens.SnappyNoBounceFloat) +
            shrinkHorizontally(animationSpec = MotionTokens.SnappyNoBounceIntSize),
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionDockActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    containerColor: Color = Color.Transparent,
) {
    val haptics = AperireHaptics.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip(caretShape = TooltipDefaults.caretShape()) {
                Text(label)
            }
        },
        state = rememberTooltipState(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = SELECTION_DOCK_ACTION_WIDTH, height = SELECTION_DOCK_ACTION_HEIGHT)
                .clip(PillShape)
                .background(containerColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = rememberPressStateIndication(color = tint),
                    role = Role.Button,
                    onClickLabel = label,
                ) {
                    haptics.click()
                    onClick()
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

// endregion

// region 2. Drill-Down Container & Predictive Back

private const val DRILL_DOWN_BACKWARD_CLOSE_MS = 280
private const val DRILL_DOWN_TARGET_SCALE = 0.90f
private const val DRILL_DOWN_CLOSE_END_SCALE = 0.92f
private const val DRILL_DOWN_MASTER_SINK_SCALE = 0.93f
private val DRILL_DOWN_EDGE_MARGIN = 8.dp
private val DRILL_DOWN_MAX_Y_SHIFT = 16.dp
private val DRILL_DOWN_MAX_CORNER = 24.dp
private val DRILL_DOWN_MAX_ELEVATION = 10.dp
private const val DRILL_DOWN_SCRIM_LIGHT = 0.22f
private const val DRILL_DOWN_SCRIM_DARK = 0.65f

private class DrillDownFrameSnapshot(
    val masterScale: Float,
    val masterAlpha: Float,
    val detailScale: Float,
    val detailTranslationX: Float,
    val detailTranslationY: Float,
    val detailAlpha: Float,
    val detailCornerRadiusPx: Float,
    val detailShadowElevationPx: Float,
    val scrimAlpha: Float,
)

/**
 * 可变原子帧状态持有器：120Hz 动画全程原地更新各通道 FloatState（零堆分配），
 * 且 master / scrim / detail 三个图层各自只订阅相关字段，避免无效 Draw 失效。
 */
@Stable
private class DrillDownFrameState(initialDetailActive: Boolean) {
    var masterScale by mutableFloatStateOf(if (initialDetailActive) DRILL_DOWN_MASTER_SINK_SCALE else 1f)
    var masterAlpha by mutableFloatStateOf(if (initialDetailActive) 0f else 1f)
    var detailScale by mutableFloatStateOf(if (initialDetailActive) 1f else DRILL_DOWN_TARGET_SCALE)
    var detailTranslationX by mutableFloatStateOf(0f)
    var detailTranslationY by mutableFloatStateOf(0f)
    var detailAlpha by mutableFloatStateOf(if (initialDetailActive) 1f else 0f)
    var detailCornerRadiusPx by mutableFloatStateOf(0f)
    var detailShadowElevationPx by mutableFloatStateOf(0f)
    var scrimAlpha by mutableFloatStateOf(0f)

    fun snapshot(): DrillDownFrameSnapshot = DrillDownFrameSnapshot(
        masterScale = masterScale,
        masterAlpha = masterAlpha,
        detailScale = detailScale,
        detailTranslationX = detailTranslationX,
        detailTranslationY = detailTranslationY,
        detailAlpha = detailAlpha,
        detailCornerRadiusPx = detailCornerRadiusPx,
        detailShadowElevationPx = detailShadowElevationPx,
        scrimAlpha = scrimAlpha,
    )

    fun update(
        masterScale: Float = this.masterScale,
        masterAlpha: Float = this.masterAlpha,
        detailScale: Float = this.detailScale,
        detailTranslationX: Float = 0f,
        detailTranslationY: Float = 0f,
        detailAlpha: Float = this.detailAlpha,
        detailCornerRadiusPx: Float = 0f,
        detailShadowElevationPx: Float = 0f,
        scrimAlpha: Float = 0f,
    ) {
        this.masterScale = masterScale
        this.masterAlpha = masterAlpha
        this.detailScale = detailScale
        this.detailTranslationX = detailTranslationX
        this.detailTranslationY = detailTranslationY
        this.detailAlpha = detailAlpha
        this.detailCornerRadiusPx = detailCornerRadiusPx
        this.detailShadowElevationPx = detailShadowElevationPx
        this.scrimAlpha = scrimAlpha
    }

    fun resetToMasterIdle() = update(
        masterScale = 1f,
        masterAlpha = 1f,
        detailScale = DRILL_DOWN_TARGET_SCALE,
        detailAlpha = 0f,
    )

    fun resetToDetailIdle() = update(
        masterScale = DRILL_DOWN_MASTER_SINK_SCALE,
        masterAlpha = 0f,
        detailScale = 1f,
        detailAlpha = 1f,
    )
}

@Stable
private class BookshelfDrillDownController(
    initialActive: Boolean,
    private val scope: CoroutineScope,
    private val emphasizedEasing: Easing,
    private val onChromeProgressChange: (Float) -> Unit,
) {
    enum class Phase {
        Idle,
        Opening,
        Closing,
        PredictiveGesture,
        PredictiveCommit,
        PredictiveCancel,
    }

    private var phase = Phase.Idle
    var isDetailVisible by mutableStateOf(initialActive)
        private set
    var isMasterInputBlocked by mutableStateOf(initialActive)
        private set
    val frame = DrillDownFrameState(initialDetailActive = initialActive)

    var containerSize: IntSize = IntSize.Zero

    private val gestureInterpolator = createAospGestureInterpolator()
    private val animatorInterpolator = AccelerateDecelerateInterpolator()

    private var animationJob: Job? = null
    private var density = 1f
    private var maxCornerPx = 0f
    private var maxElevationPx = 0f
    private var marginPx = 0f
    private var maxYShiftPx = 0f
    private var maxScrimAlpha = DRILL_DOWN_SCRIM_LIGHT

    private var startY = 0f
    private var touchY = 0f
    private var swipeEdge = NavigationEvent.EDGE_LEFT
    private var rawProgress = 0f
    private var gestureProgress = 0f
    private var velocity = 0f
    private var lastEventTime = 0L
    private var chromeExitProgress = 0f

    fun updateMetrics(
        density: Float,
        windowCornerRadiusPx: Float,
        darkTheme: Boolean,
    ) {
        this.density = density
        marginPx = DRILL_DOWN_EDGE_MARGIN.value * density
        maxYShiftPx = DRILL_DOWN_MAX_Y_SHIFT.value * density
        maxElevationPx = DRILL_DOWN_MAX_ELEVATION.value * density
        maxCornerPx = minOf(windowCornerRadiusPx, DRILL_DOWN_MAX_CORNER.value * density)
        maxScrimAlpha = if (darkTheme) DRILL_DOWN_SCRIM_DARK else DRILL_DOWN_SCRIM_LIGHT
    }

    fun syncActiveState(active: Boolean) {
        if (active) {
            when (phase) {
                Phase.Opening, Phase.PredictiveGesture, Phase.PredictiveCancel -> Unit
                Phase.Idle -> if (!isDetailVisible) startOpening()
                Phase.Closing, Phase.PredictiveCommit -> startOpening()
            }
        } else {
            when (phase) {
                Phase.Closing, Phase.PredictiveCommit -> Unit
                Phase.Idle -> if (isDetailVisible) startBackwardClose()
                Phase.Opening, Phase.PredictiveGesture, Phase.PredictiveCancel -> startBackwardClose()
            }
        }
    }

    fun startPredictiveGesture(touchY: Float, swipeEdge: Int) {
        if (containerSize.width <= 0 || containerSize.height <= 0) return
        animationJob?.cancel()
        animationJob = null
        this.startY = touchY
        this.touchY = touchY
        this.swipeEdge = swipeEdge
        rawProgress = 0f
        gestureProgress = 0f
        velocity = 0f
        lastEventTime = SystemClock.uptimeMillis()
        isDetailVisible = true
        isMasterInputBlocked = true
        phase = Phase.PredictiveGesture
        updatePredictiveGestureFrame(0f)
    }

    fun updatePredictiveGesture(progress: Float, touchY: Float) {
        if (phase != Phase.PredictiveGesture) return
        val now = SystemClock.uptimeMillis()
        val dt = now - lastEventTime
        val clamped = progress.coerceIn(0f, 1f)
        if (dt > 0L) {
            velocity = (clamped - rawProgress) * 1000f / dt
        }
        lastEventTime = now
        this.touchY = touchY
        updatePredictiveGestureFrame(clamped)
    }

    fun commitPredictiveBack(onDismissRequest: () -> Unit) {
        if (phase != Phase.PredictiveGesture) {
            onDismissRequest()
            return
        }
        animationJob?.cancel()
        val startFrame = frame.snapshot()
        val startVelocity = if (gestureProgress < 0.1f) -1.2f else (-velocity).coerceIn(-10f, 0f)
        val dir = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        val targetX = startFrame.detailTranslationX + (ACTIVITY_OFFSET_DP * 0.45f * density) * dir

        // 必须先切入 PredictiveCommit 并独立于返回手势回调启动动画，再立即派发退栈状态。
        phase = Phase.PredictiveCommit
        animationJob = scope.launch {
            coroutineScope {
                val fling = Animatable(1f)
                val flingJob = launch {
                    fling.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow,
                            visibilityThreshold = 0.0075f,
                        ),
                        initialVelocity = startVelocity,
                    )
                }
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = ACTIVITY_TRANSITION_MILLIS,
                        easing = { animatorInterpolator.getInterpolation(it) },
                    ),
                ) { fraction, _ ->
                    val spatialProgress = emphasizedEasing.transform(fraction)
                    val flingScale = min(fling.value, 1f)
                    val nextDetailAlpha = max(1f - fraction * 5f, 0f)
                    isMasterInputBlocked = nextDetailAlpha > 0.2f
                    frame.update(
                        masterScale = lerp(startFrame.masterScale, 1f, spatialProgress),
                        masterAlpha = 1f,
                        detailScale = lerp(startFrame.detailScale, DRILL_DOWN_TARGET_SCALE, spatialProgress) * flingScale,
                        detailTranslationX = lerp(startFrame.detailTranslationX, targetX, spatialProgress),
                        detailTranslationY = startFrame.detailTranslationY,
                        detailAlpha = nextDetailAlpha,
                        detailCornerRadiusPx = startFrame.detailCornerRadiusPx,
                        detailShadowElevationPx = startFrame.detailShadowElevationPx * max(1f - fraction * 3f, 0f),
                        scrimAlpha = startFrame.scrimAlpha * (1f - fraction),
                    )
                }
                flingJob.cancel()
            }
            settleMasterIdle()
        }
        onDismissRequest()
    }

    fun cancelPredictiveBack() {
        if (phase != Phase.PredictiveGesture) return
        animationJob?.cancel()
        phase = Phase.PredictiveCancel
        animationJob = scope.launch {
            if (rawProgress > 0f) {
                animate(
                    initialValue = rawProgress,
                    targetValue = 0f,
                    initialVelocity = velocity,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                        visibilityThreshold = 0.0075f,
                    ),
                ) { value, _ ->
                    updatePredictiveGestureFrame(value.coerceIn(0f, 1f))
                }
            }
            settleDetailIdle()
        }
    }

    private fun startOpening() {
        animationJob?.cancel()
        val startP = if (phase == Phase.Idle) {
            0f
        } else {
            ((frame.detailScale - DRILL_DOWN_TARGET_SCALE) / (1f - DRILL_DOWN_TARGET_SCALE)).coerceIn(0f, 0.5f)
        }
        phase = Phase.Opening
        isDetailVisible = true
        isMasterInputBlocked = true
        updateChromeProgress(0f)

        animationJob = scope.launch {
            animate(
                initialValue = startP,
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) { value, _ ->
                val clamped = value.coerceIn(0f, 1f)
                frame.update(
                    masterScale = lerp(1f, DRILL_DOWN_MASTER_SINK_SCALE, clamped),
                    masterAlpha = (1f - clamped * 1.4f).coerceIn(0f, 1f),
                    detailScale = DRILL_DOWN_TARGET_SCALE + (1f - DRILL_DOWN_TARGET_SCALE) * value,
                    detailAlpha = (clamped / 0.55f).coerceIn(0f, 1f),
                    detailCornerRadiusPx = (maxCornerPx * 0.8f * (1f - clamped)).coerceAtLeast(0f),
                    detailShadowElevationPx = (maxElevationPx * (1f - clamped)).coerceAtLeast(0f),
                    scrimAlpha = maxScrimAlpha * clamped,
                )
            }
            settleDetailIdle()
        }
    }

    private fun startBackwardClose() {
        animationJob?.cancel()
        val startFrame = frame.snapshot()
        phase = Phase.Closing
        isDetailVisible = true
        updateChromeProgress(0f)

        animationJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = DRILL_DOWN_BACKWARD_CLOSE_MS,
                    easing = LinearEasing,
                ),
            ) { fraction, _ ->
                val spatial = emphasizedEasing.transform(fraction)
                val nextDetailAlpha = max(startFrame.detailAlpha * (1f - fraction * 3.5f), 0f)
                isMasterInputBlocked = nextDetailAlpha > 0.2f
                frame.update(
                    masterScale = lerp(startFrame.masterScale, 1f, spatial),
                    masterAlpha = lerp(startFrame.masterAlpha, 1f, (fraction * 2f).coerceIn(0f, 1f)),
                    detailScale = lerp(startFrame.detailScale, DRILL_DOWN_CLOSE_END_SCALE, spatial),
                    detailAlpha = nextDetailAlpha,
                    detailCornerRadiusPx = maxCornerPx * 0.75f * spatial,
                    detailShadowElevationPx = maxElevationPx * (1f - fraction),
                    scrimAlpha = maxScrimAlpha * (1f - fraction),
                )
            }
            settleMasterIdle()
        }
    }

    private fun updatePredictiveGestureFrame(progress: Float) {
        rawProgress = progress
        gestureProgress = gestureInterpolator.getInterpolation(progress)

        val scale = lerp(1f, DRILL_DOWN_TARGET_SCALE, gestureProgress)
        val width = containerSize.width.toFloat()
        val height = containerSize.height.toFloat()
        val dir = if (swipeEdge == NavigationEvent.EDGE_RIGHT) -1f else 1f
        val maxLateralShift = max(0f, width * (1f - DRILL_DOWN_TARGET_SCALE) / 2f - marginPx)
        val maxAllowedYShift = min(
            maxYShiftPx,
            max(0f, height * (1f - scale) / 2f - marginPx),
        )

        frame.update(
            masterScale = DRILL_DOWN_MASTER_SINK_SCALE +
                (1f - DRILL_DOWN_MASTER_SINK_SCALE) * (0.45f * gestureProgress),
            masterAlpha = 1f,
            detailScale = scale,
            detailTranslationX = maxLateralShift * gestureProgress * dir,
            detailTranslationY = computeAospVerticalShift(
                touchY = touchY,
                startY = startY,
                containerHeight = height,
                maxShiftPx = maxAllowedYShift,
            ),
            // 手势预测期顶层卡片始终保持完全不透明，避免两层封面重影。
            detailAlpha = 1f,
            detailCornerRadiusPx = maxCornerPx * gestureProgress,
            detailShadowElevationPx = maxElevationPx * gestureProgress,
            scrimAlpha = maxScrimAlpha * (1f - 0.35f * gestureProgress),
        )
        updateChromeProgress(gestureProgress)
    }

    private fun settleDetailIdle() {
        phase = Phase.Idle
        isDetailVisible = true
        isMasterInputBlocked = true
        frame.resetToDetailIdle()
        rawProgress = 0f
        gestureProgress = 0f
        updateChromeProgress(0f)
    }

    private fun settleMasterIdle() {
        phase = Phase.Idle
        isDetailVisible = false
        isMasterInputBlocked = false
        frame.resetToMasterIdle()
        rawProgress = 0f
        gestureProgress = 0f
        updateChromeProgress(0f)
    }

    private fun updateChromeProgress(value: Float) {
        if (chromeExitProgress != value) {
            chromeExitProgress = value
            onChromeProgressChange(value)
        }
    }
}

private class CachedRoundedShapeHolder {
    private var cachedRadiusPx: Int = -1
    private var cachedShape: RoundedCornerShape? = null

    fun resolve(radiusPx: Float): RoundedCornerShape {
        val rounded = radiusPx.roundToInt().coerceAtLeast(1)
        val existing = cachedShape
        if (existing != null && cachedRadiusPx == rounded) {
            return existing
        }
        return RoundedCornerShape(rounded.toFloat()).also {
            cachedRadiusPx = rounded
            cachedShape = it
        }
    }
}

@Composable
internal fun BookshelfDrillDownContainer(
    isDetailActive: Boolean,
    onDismissRequest: () -> Unit,
    onGestureProgressChange: (Float) -> Unit,
    masterContent: @Composable () -> Unit,
    detailContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val emphasizedEasing = rememberAospEmphasizedEasing()
    val isDrillDownBackEnabled = enabled && isDetailActive
    val currentOnGestureProgressChange by rememberUpdatedState(onGestureProgressChange)
    val controller = remember(scope, emphasizedEasing) {
        BookshelfDrillDownController(
            initialActive = isDetailActive,
            scope = scope,
            emphasizedEasing = emphasizedEasing,
            onChromeProgressChange = { currentOnGestureProgressChange(it) },
        )
    }

    val view = LocalView.current
    val density = LocalDensity.current.density
    val surfaceColor = MaterialTheme.colorScheme.surface
    val isDarkTheme = remember(surfaceColor) { surfaceColor.luminance() < 0.5f }
    val cornerRadiusPx = remember(view, density) { view.windowCornerRadius() }
    val detailShapeCache = remember { CachedRoundedShapeHolder() }

    controller.updateMetrics(
        density = density,
        windowCornerRadiusPx = cornerRadiusPx,
        darkTheme = isDarkTheme,
    )

    LaunchedEffect(isDetailActive) {
        controller.syncActiveState(isDetailActive)
    }

    var drillDownGestureStarted by remember { mutableStateOf(false) }
    NavigationBackGestureHandler(
        enabled = isDrillDownBackEnabled,
        onBackStart = { event ->
            drillDownGestureStarted = true
            controller.startPredictiveGesture(
                touchY = event.touchY,
                swipeEdge = event.swipeEdge,
            )
            controller.updatePredictiveGesture(
                progress = event.progress,
                touchY = event.touchY,
            )
        },
        onBackProgress = { event ->
            if (!drillDownGestureStarted) {
                drillDownGestureStarted = true
                controller.startPredictiveGesture(
                    touchY = event.touchY,
                    swipeEdge = event.swipeEdge,
                )
            }
            controller.updatePredictiveGesture(
                progress = event.progress,
                touchY = event.touchY,
            )
        },
        onBackCancel = {
            if (drillDownGestureStarted) {
                drillDownGestureStarted = false
                controller.cancelPredictiveBack()
            }
        },
        onBackComplete = {
            if (drillDownGestureStarted) {
                drillDownGestureStarted = false
                controller.commitPredictiveBack(onDismissRequest)
            } else {
                onDismissRequest()
            }
        },
    )

    val blockMasterInput = isDetailActive || controller.isMasterInputBlocked

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    controller.containerSize = size
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val f = controller.frame
                    scaleX = f.masterScale
                    scaleY = f.masterScale
                    alpha = f.masterAlpha
                }
                .then(
                    if (blockMasterInput) {
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            val parentAnchorVisible = LocalCoverAnchorVisibleProvider.current
            val masterAnchorVisibleProvider: () -> Boolean = remember(parentAnchorVisible, isDetailActive) {
                { parentAnchorVisible() && !isDetailActive }
            }
            CompositionLocalProvider(LocalCoverAnchorVisibleProvider provides masterAnchorVisibleProvider) {
                masterContent()
            }
        }

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = controller.frame.scrimAlpha
                    if (alpha > 0.001f) {
                        drawRect(color = Color.Black, alpha = alpha)
                    }
                }
        )

        if (controller.isDetailVisible) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val f = controller.frame
                        translationX = f.detailTranslationX
                        translationY = f.detailTranslationY
                        scaleX = f.detailScale
                        scaleY = f.detailScale
                        alpha = f.detailAlpha
                        shadowElevation = f.detailShadowElevationPx
                        if (f.detailCornerRadiusPx > 0.5f) {
                            shape = detailShapeCache.resolve(f.detailCornerRadiusPx)
                            clip = true
                        } else {
                            shape = RectangleShape
                            clip = false
                        }
                    }
            ) {
                detailContent()
            }
        }
    }
}

// endregion
