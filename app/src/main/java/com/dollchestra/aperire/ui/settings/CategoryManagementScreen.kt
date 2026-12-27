package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.resolveCategorizedBookIds
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireFab
import com.dollchestra.aperire.ui.designsystem.kit.AperireFabDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperirePopoverMenu
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuTheme
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSelectableMenuItem
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.ScrollableMenuGroup
import com.dollchestra.aperire.ui.designsystem.kit.aperireDestructiveMenuItemColors
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.kit.rememberReorderableSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.aperireShadowBleedGraphicsLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

private object CategoryManagementDefaults {
    const val DRAG_Z_INDEX = 10f
    const val REST_Z_INDEX = 1f
    const val ELEVATION_THRESHOLD = 0.01f
    const val DRAG_SCALE_MAX = 1.02f
    const val SETTLE_OFFSET_THRESHOLD_PX = 0.5f
    const val NANOS_PER_SECOND = 1_000_000_000f
    const val AUTO_SCROLL_MAX_DT_SEC = 0.05f
    val AutoScrollEdgeZone = 56.dp
    val AutoScrollMaxSpeed = 420.dp
    val RowControlTouchSize = 40.dp
    val RowActionIconSize = 20.dp
    val MergeOptionShape = RoundedCornerShape(10.dp)
}

sealed interface CategoryManagementAction {
    data class AddCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null
    ) : CategoryManagementAction

    data class UpdateCategory(
        val category: Category,
        val newName: String,
        val autoRule: CategoryAutoRule?
    ) : CategoryManagementAction

    data class MergeCategory(val source: Category, val target: Category) : CategoryManagementAction
    data class DeleteCategory(val category: Category) : CategoryManagementAction
    data class Reorder(val categoryId: Long, val targetAdjacentId: Long, val isAfter: Boolean) : CategoryManagementAction
    data object NavigateBack : CategoryManagementAction
}

private sealed interface CategoryManagementDialog {
    data object Add : CategoryManagementDialog
    data class Edit(val category: Category) : CategoryManagementDialog
    data class Merge(val source: Category) : CategoryManagementDialog
    data class Delete(val category: Category) : CategoryManagementDialog
}

@Composable
fun CategoryManagementScreen(
    viewModel: CategoryManagementViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val categoryBookCounts by viewModel.categoryBookCounts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentResources by rememberUpdatedState(LocalResources.current)

    LaunchedEffect(viewModel) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                is CategoryUiEvent.ShowMessage -> {
                    val message = if (event.formatArgs.isEmpty()) {
                        currentResources.getString(event.messageRes)
                    } else {
                        currentResources.getString(event.messageRes, *event.formatArgs.toTypedArray())
                    }
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    CategoryManagementContent(
        categories = categories,
        categoryBookCounts = categoryBookCounts,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        booksProvider = { viewModel.books.collectAsStateWithLifecycle().value },
        readingProgressProvider = { viewModel.readingProgressMap.collectAsStateWithLifecycle().value },
        manualCategoryBookMapProvider = { viewModel.manualCategoryBookMap.collectAsStateWithLifecycle().value },
        aliasIndexProvider = { viewModel.aliasIndex.collectAsStateWithLifecycle().value },
        onAction = { action ->
            when (action) {
                CategoryManagementAction.NavigateBack -> onBack()
                is CategoryManagementAction.AddCategory -> viewModel.addCategory(
                    name = action.name,
                    autoRule = action.autoRule
                )
                is CategoryManagementAction.UpdateCategory -> viewModel.updateCategory(
                    category = action.category,
                    newName = action.newName,
                    autoRule = action.autoRule
                )
                is CategoryManagementAction.MergeCategory -> viewModel.mergeCategory(action.source, action.target)
                is CategoryManagementAction.DeleteCategory -> viewModel.deleteCategory(action.category)
                is CategoryManagementAction.Reorder -> viewModel.reorderCategories(action.categoryId, action.targetAdjacentId, action.isAfter)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CategoryManagementContent(
    categories: List<Category>,
    onAction: (CategoryManagementAction) -> Unit,
    modifier: Modifier = Modifier,
    categoryBookCounts: Map<Long, Int> = emptyMap(),
    booksProvider: @Composable () -> List<Book> = { emptyList() },
    readingProgressProvider: @Composable () -> Map<Long, ReadingProgress> = { emptyMap() },
    manualCategoryBookMapProvider: @Composable () -> Map<Long, Set<Long>> = { emptyMap() },
    aliasIndexProvider: @Composable () -> GroupAliasIndex = { GroupAliasIndex.EMPTY },
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    val haptics = AperireHaptics.current
    val listState = rememberLazyListState()
    val dragState = rememberCategoryDragReorderState(
        categories = categories,
        listState = listState,
        onReorder = { categoryId, targetAdjacentId, isAfter ->
            onAction(
                CategoryManagementAction.Reorder(
                    categoryId = categoryId,
                    targetAdjacentId = targetAdjacentId,
                    isAfter = isAfter,
                )
            )
        },
        onDragStartHaptic = haptics::longPress,
        onSwapHaptic = haptics::tick,
    )
    var activeDialog by remember { mutableStateOf<CategoryManagementDialog?>(null) }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_manage_categories),
        onBack = { onAction(CategoryManagementAction.NavigateBack) },
        contentBottomSpacing = AperireFabDefaults.BottomClearance,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
        floatingActionButton = {
            AperireFab(
                icon = AperireIcons.Add,
                text = stringResource(R.string.bookshelf_category_add),
                onClick = { activeDialog = CategoryManagementDialog.Add },
            )
        }
    ) { contentPadding ->
        val displayCategories = dragState.displayCategories
        if (displayCategories.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
            ) {
                AperireEmptyState(
                    icon = AperireIcons.Category,
                    title = stringResource(R.string.bookshelf_settings_category_empty),
                    decoration = AperireEmptyStateDecoration.Stacked,
                )
            }
        } else {
            val canMerge = displayCategories.size > 1
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = displayCategories,
                    key = { _, category -> category.id }
                ) { index, category ->
                    val isBeingDragged = dragState.isDragging(category.id)
                    val isSettling = dragState.isSettling(category.id)
                    val rowInteractionSource = remember { MutableInteractionSource() }
                    val isRowPressed by rowInteractionSource.collectIsPressedAsState()
                    val dragLiftState = animateFloatAsState(
                        targetValue = if (isBeingDragged) 1f else 0f,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                        label = "category_drag_lift"
                    )
                    val isElevated by remember(isBeingDragged, isSettling) {
                        derivedStateOf {
                            isBeingDragged ||
                                isSettling ||
                                dragLiftState.value > CategoryManagementDefaults.ELEVATION_THRESHOLD
                        }
                    }
                    val shapes = ListItemDefaults.rememberReorderableSegmentedShapes(
                        index = index,
                        count = displayCategories.size,
                        isPressed = isRowPressed,
                        isDragged = isBeingDragged,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aperireAnimateItem(
                                scope = this,
                                placementSpec = if (isBeingDragged || isSettling) null else MotionTokens.ItemReorderPlacement,
                            )
                            .zIndex(
                                if (isElevated) {
                                    CategoryManagementDefaults.DRAG_Z_INDEX
                                } else {
                                    CategoryManagementDefaults.REST_Z_INDEX
                                }
                            )
                            .graphicsLayer {
                                translationY = dragState.translationYFor(category.id)
                                val scale = lerp(1f, CategoryManagementDefaults.DRAG_SCALE_MAX, dragLiftState.value)
                                scaleX = scale
                                scaleY = scale
                            }
                    ) {
                        if (isElevated) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .aperireShadowBleedGraphicsLayer(level = AperireShadowLevel.Floating) {
                                        alpha = dragLiftState.value
                                    }
                                    .aperireDropShadow(
                                        shape = shapes.shape,
                                        level = AperireShadowLevel.Floating,
                                        alpha = 1f
                                    )
                            )
                        }

                        CategoryItemRow(
                            category = category,
                            bookCount = categoryBookCounts[category.id] ?: 0,
                            canMerge = canMerge,
                            shapes = shapes,
                            colors = ListItemDefaults.expressiveSegmentedColors(),
                            interactionSource = rowInteractionSource,
                            dragHandleModifier = Modifier.categoryDragHandle(category.id, dragState),
                            onEditClick = { activeDialog = CategoryManagementDialog.Edit(category) },
                            onMergeClick = { activeDialog = CategoryManagementDialog.Merge(category) },
                            onDeleteClick = { activeDialog = CategoryManagementDialog.Delete(category) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    CategoryManagementDialogHost(
        activeDialog = activeDialog,
        categories = categories,
        categoryBookCounts = categoryBookCounts,
        booksProvider = booksProvider,
        readingProgressProvider = readingProgressProvider,
        manualCategoryBookMapProvider = manualCategoryBookMapProvider,
        aliasIndexProvider = aliasIndexProvider,
        onAction = onAction,
        onDismiss = { activeDialog = null }
    )
}

@Composable
private fun CategoryManagementDialogHost(
    activeDialog: CategoryManagementDialog?,
    categories: List<Category>,
    categoryBookCounts: Map<Long, Int>,
    booksProvider: @Composable () -> List<Book>,
    readingProgressProvider: @Composable () -> Map<Long, ReadingProgress>,
    manualCategoryBookMapProvider: @Composable () -> Map<Long, Set<Long>>,
    aliasIndexProvider: @Composable () -> GroupAliasIndex,
    onAction: (CategoryManagementAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val existingNames = remember(categories) { categories.map { it.name }.toSet() }
    when (activeDialog) {
        CategoryManagementDialog.Add -> {
            val allBooks = booksProvider()
            val progressMap = readingProgressProvider()
            val manualMap = manualCategoryBookMapProvider()
            val aliasIndex = aliasIndexProvider()
            val categorizedIds = remember(allBooks, categories, manualMap, progressMap, aliasIndex) {
                val statusMap = allBooks.associate { it.id to it.resolveReadingStatus(progressMap[it.id]) }
                resolveCategorizedBookIds(
                    books = allBooks,
                    categories = categories,
                    manualCategoryBookMap = manualMap,
                    readingStatusByBookId = statusMap,
                    aliasIndex = aliasIndex,
                )
            }
            CategoryEditorSheet(
                books = allBooks,
                existingCategoryNames = existingNames,
                readingProgressMap = progressMap,
                aliasIndex = aliasIndex,
                categorizedBookIds = categorizedIds,
                editingCategory = null,
                onDismissRequest = onDismiss,
                onConfirm = { result ->
                    onAction(
                        CategoryManagementAction.AddCategory(
                            name = result.name,
                            autoRule = result.autoRule
                        )
                    )
                    onDismiss()
                }
            )
        }
        is CategoryManagementDialog.Edit -> {
            val allBooks = booksProvider()
            val progressMap = readingProgressProvider()
            val manualMap = manualCategoryBookMapProvider()
            val aliasIndex = aliasIndexProvider()
            val categorizedIds = remember(allBooks, categories, manualMap, progressMap, aliasIndex, activeDialog.category.id) {
                val statusMap = allBooks.associate { it.id to it.resolveReadingStatus(progressMap[it.id]) }
                resolveCategorizedBookIds(
                    books = allBooks,
                    categories = categories,
                    manualCategoryBookMap = manualMap,
                    readingStatusByBookId = statusMap,
                    aliasIndex = aliasIndex,
                    excludingCategoryId = activeDialog.category.id,
                )
            }
            CategoryEditorSheet(
                books = allBooks,
                existingCategoryNames = existingNames,
                readingProgressMap = progressMap,
                aliasIndex = aliasIndex,
                categorizedBookIds = categorizedIds,
                editingCategory = activeDialog.category,
                onDismissRequest = onDismiss,
                onConfirm = { result ->
                    onAction(
                        CategoryManagementAction.UpdateCategory(
                            category = activeDialog.category,
                            newName = result.name,
                            autoRule = result.autoRule
                        )
                    )
                    onDismiss()
                }
            )
        }
        is CategoryManagementDialog.Merge -> {
            val targetOptions = remember(categories, activeDialog.source.id) {
                categories.filter { it.id != activeDialog.source.id }
            }
            if (targetOptions.isEmpty()) {
                onDismiss()
            } else {
                CategoryMergeDialog(
                    source = activeDialog.source,
                    targets = targetOptions,
                    categoryBookCounts = categoryBookCounts,
                    onConfirm = { target ->
                        onAction(CategoryManagementAction.MergeCategory(activeDialog.source, target))
                        onDismiss()
                    },
                    onDismissRequest = onDismiss,
                )
            }
        }
        is CategoryManagementDialog.Delete -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_settings_category_delete_title),
                message = stringResource(R.string.bookshelf_settings_category_delete_confirm, activeDialog.category.name),
                icon = AperireIcons.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(CategoryManagementAction.DeleteCategory(activeDialog.category))
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }
        null -> Unit
    }
}

@Composable
private fun CategoryMergeDialog(
    source: Category,
    targets: List<Category>,
    categoryBookCounts: Map<Long, Int>,
    onConfirm: (Category) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var selectedTargetId by remember(source.id, targets) {
        mutableStateOf(targets.firstOrNull()?.id)
    }
    val selectedTarget = targets.firstOrNull { it.id == selectedTargetId }

    AperireDialog(
        title = stringResource(R.string.bookshelf_category_merge_title),
        icon = AperireIcons.Merge,
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AperireDialogDismissButton(
                    text = stringResource(DesignSystemR.string.action_cancel),
                    onClick = onDismissRequest,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                )
                AperireDialogConfirmButton(
                    text = stringResource(R.string.bookshelf_category_merge_confirm),
                    enabled = selectedTarget != null,
                    onClick = { selectedTarget?.let(onConfirm) },
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.bookshelf_category_merge_desc, source.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                targets.forEach { target ->
                    val isSelected = target.id == selectedTargetId
                    val targetCount = categoryBookCounts[target.id] ?: 0
                    Surface(
                        onClick = { selectedTargetId = target.id },
                        shape = CategoryManagementDefaults.MergeOptionShape,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedTargetId = target.id }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = target.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.bookshelf_category_book_count,
                                        targetCount,
                                        targetCount
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryItemRow(
    category: Category,
    bookCount: Int,
    canMerge: Boolean,
    shapes: ListItemShapes,
    colors: ListItemColors,
    interactionSource: MutableInteractionSource,
    onEditClick: () -> Unit,
    onMergeClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
) {
    val autoRule = category.autoRule
    val activeConditionCount = autoRule?.takeIf { it.isActive }?.effectiveConditions?.size ?: 0
    val isRulePaused = autoRule != null &&
        !autoRule.enabled &&
        autoRule.effectiveConditions.isNotEmpty()
    var menuExpanded by remember { mutableStateOf(false) }

    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val countText = pluralStringResource(R.plurals.bookshelf_category_book_count, bookCount, bookCount)
    val ruleText = when {
        activeConditionCount > 0 -> pluralStringResource(
            R.plurals.bookshelf_category_rule_summary,
            activeConditionCount,
            activeConditionCount
        )
        isRulePaused -> stringResource(R.string.bookshelf_category_rule_paused)
        else -> null
    }
    val ruleTextColor = if (activeConditionCount > 0) primaryColor else secondaryColor

    ExpressiveSegmentedListItem(
        onClick = onEditClick,
        shapes = shapes,
        colors = colors,
        interactionSource = interactionSource,
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(CategoryManagementDefaults.RowControlTouchSize)
                    .then(dragHandleModifier)
            ) {
                Icon(
                    imageVector = AperireIcons.DragHandle,
                    contentDescription = stringResource(R.string.bookshelf_settings_category_drag_handle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        content = {
            Text(
                text = category.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = secondaryColor)) {
                        append(countText)
                    }
                    if (ruleText != null) {
                        withStyle(SpanStyle(color = secondaryColor)) {
                            append(" · ")
                        }
                        withStyle(SpanStyle(color = ruleTextColor)) {
                            append(ruleText)
                        }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(CategoryManagementDefaults.RowControlTouchSize)
                ) {
                    Icon(
                        imageVector = AperireIcons.MoreVert,
                        contentDescription = stringResource(R.string.book_detail_more_actions),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(CategoryManagementDefaults.RowActionIconSize)
                    )
                }
                AperireMenuTheme {
                    AperirePopoverMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        alignment = PopoverAlignment.End,
                        width = 188.dp,
                    ) {
                        val menuItems = buildList {
                            add(Triple(stringResource(R.string.bookshelf_category_edit_action), AperireIcons.Edit, onEditClick))
                            if (canMerge) {
                                add(Triple(stringResource(R.string.bookshelf_category_merge_action), AperireIcons.Merge, onMergeClick))
                            }
                            add(
                                Triple(
                                    stringResource(R.string.action_delete),
                                    AperireIcons.Delete,
                                    onDeleteClick,
                                )
                            )
                        }
                        ScrollableMenuGroup(
                            maxHeight = AperireMenuDefaults.MaxHeight,
                            shapes = MenuDefaults.groupShapes(),
                        ) {
                            menuItems.forEachIndexed { index, (label, icon, action) ->
                                val destructive = index == menuItems.lastIndex
                                AperireSelectableMenuItem(
                                    text = { Text(label) },
                                    selected = false,
                                    onClick = {
                                        menuExpanded = false
                                        action()
                                    },
                                    shapes = MenuDefaults.itemShape(index = index, count = menuItems.size),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                        )
                                    },
                                    colors = if (destructive) {
                                        aperireDestructiveMenuItemColors()
                                    } else {
                                        MenuDefaults.selectableItemColors()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        modifier = modifier
    )
}

@Composable
private fun rememberCategoryDragReorderState(
    categories: List<Category>,
    listState: LazyListState,
    onReorder: (categoryId: Long, targetAdjacentId: Long, isAfter: Boolean) -> Unit,
    onDragStartHaptic: () -> Unit,
    onSwapHaptic: () -> Unit,
): CategoryDragReorderState {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val state = remember(listState, coroutineScope) {
        CategoryDragReorderState(
            initialCategories = categories,
            listState = listState,
            coroutineScope = coroutineScope,
        )
    }
    state.updateCallbacks(
        latestCategories = categories,
        onReorder = onReorder,
        onDragStartHaptic = onDragStartHaptic,
        onSwapHaptic = onSwapHaptic,
    )

    LaunchedEffect(state, categories, state.draggedCategoryId) {
        state.syncUpstream(categories)
    }

    LaunchedEffect(state, state.draggedCategoryId) {
        val activeDragId = state.draggedCategoryId ?: return@LaunchedEffect
        val edgeZonePx = with(density) { CategoryManagementDefaults.AutoScrollEdgeZone.toPx() }
        val maxScrollPxPerSec = with(density) { CategoryManagementDefaults.AutoScrollMaxSpeed.toPx() }
        state.runAutoScrollLoop(
            activeDragId = activeDragId,
            edgeZonePx = edgeZonePx,
            maxScrollPxPerSec = maxScrollPxPerSec,
        )
    }

    return state
}

private fun Modifier.categoryDragHandle(
    categoryId: Long,
    dragState: CategoryDragReorderState,
): Modifier = pointerInput(categoryId, dragState) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        if (!dragState.startDrag(categoryId)) return@awaitEachGesture
        longPress.consume()
        val completed = drag(longPress.id) { change ->
            val deltaY = change.positionChange().y
            change.consume()
            if (deltaY != 0f) {
                dragState.updateDrag(categoryId, deltaY)
            }
        }
        currentEvent.changes.forEach { change ->
            if (change.id == longPress.id && (change.changedToUp() || change.pressed)) {
                change.consume()
            }
        }
        dragState.finishDrag(categoryId, cancelled = !completed)
    }
}

private class CategoryDragReorderState(
    initialCategories: List<Category>,
    private val listState: LazyListState,
    private val coroutineScope: CoroutineScope,
) {
    var displayCategories by mutableStateOf(initialCategories)
        private set
    var draggedCategoryId by mutableStateOf<Long?>(null)
        private set
    private var settlingCategoryId by mutableStateOf<Long?>(null)
    private var draggedItemDesiredTop by mutableFloatStateOf(0f)
    private var draggedItemSizePx by mutableIntStateOf(0)
    private var lastKnownDraggedOffset = 0
    private var didReorderInDrag = false
    private var pendingCommitIds: List<Long>? = null
    private val settlingOffsetY = Animatable(0f)
    private var settlingJob: Job? = null

    private var latestCategories: List<Category> = initialCategories
    private var onReorder: (Long, Long, Boolean) -> Unit = { _, _, _ -> }
    private var onDragStartHaptic: () -> Unit = {}
    private var onSwapHaptic: () -> Unit = {}

    fun updateCallbacks(
        latestCategories: List<Category>,
        onReorder: (Long, Long, Boolean) -> Unit,
        onDragStartHaptic: () -> Unit,
        onSwapHaptic: () -> Unit,
    ) {
        this.latestCategories = latestCategories
        this.onReorder = onReorder
        this.onDragStartHaptic = onDragStartHaptic
        this.onSwapHaptic = onSwapHaptic
    }

    fun isDragging(categoryId: Long): Boolean = draggedCategoryId == categoryId

    fun isSettling(categoryId: Long): Boolean = settlingCategoryId == categoryId

    fun syncUpstream(upstream: List<Category>) {
        if (draggedCategoryId != null) return
        val (resolved, nextPending) = reconcileOptimisticCategories(upstream, pendingCommitIds)
        displayCategories = resolved
        pendingCommitIds = nextPending
    }

    fun translationYFor(categoryId: Long): Float = when {
        draggedCategoryId == categoryId -> {
            val liveOffset = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == categoryId }
                ?.offset
            if (liveOffset != null) {
                lastKnownDraggedOffset = liveOffset
            }
            draggedItemDesiredTop - (liveOffset ?: lastKnownDraggedOffset).toFloat()
        }
        settlingCategoryId == categoryId -> settlingOffsetY.value
        else -> 0f
    }

    fun startDrag(categoryId: Long): Boolean {
        if (draggedCategoryId != null) return false
        val startInfo = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == categoryId } ?: return false
        settlingJob?.cancel()
        settlingJob = null
        settlingCategoryId = null
        draggedCategoryId = categoryId
        draggedItemDesiredTop = startInfo.offset.toFloat()
        draggedItemSizePx = startInfo.size
        lastKnownDraggedOffset = startInfo.offset
        didReorderInDrag = false
        onDragStartHaptic()
        return true
    }

    fun updateDrag(categoryId: Long, deltaY: Float) {
        if (draggedCategoryId != categoryId) return
        val layoutInfo = listState.layoutInfo
        val minTop = layoutInfo.viewportStartOffset.toFloat()
        val maxTop = (layoutInfo.viewportEndOffset - draggedItemSizePx).toFloat().coerceAtLeast(minTop)
        draggedItemDesiredTop = (draggedItemDesiredTop + deltaY).coerceIn(minTop, maxTop)
        tryReorderDraggedItem(categoryId)
    }

    fun finishDrag(categoryId: Long, cancelled: Boolean) {
        if (draggedCategoryId != categoryId) return
        val currentLiveOffset = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == categoryId }
            ?.offset ?: lastKnownDraggedOffset
        val residualOffset = draggedItemDesiredTop - currentLiveOffset.toFloat()

        if (!cancelled && didReorderInDrag) {
            commitReorder(categoryId)
        } else if (cancelled) {
            val (resolved, nextPending) = reconcileOptimisticCategories(latestCategories, pendingCommitIds)
            displayCategories = resolved
            pendingCommitIds = nextPending
        }

        didReorderInDrag = false
        if (!cancelled && abs(residualOffset) > CategoryManagementDefaults.SETTLE_OFFSET_THRESHOLD_PX) {
            launchSettleAnimation(categoryId, residualOffset)
        } else {
            draggedCategoryId = null
            settlingCategoryId = null
        }
    }

    suspend fun runAutoScrollLoop(
        activeDragId: Long,
        edgeZonePx: Float,
        maxScrollPxPerSec: Float,
    ) {
        var lastFrameNanos = 0L
        while (coroutineScope.isActive && draggedCategoryId == activeDragId) {
            withFrameNanos { frameNanos ->
                val dtSec = computeFrameDeltaSec(lastFrameNanos, frameNanos)
                lastFrameNanos = frameNanos
                if (dtSec <= 0f) return@withFrameNanos

                val velocity = resolveAutoScrollVelocity(edgeZonePx, maxScrollPxPerSec)
                if (velocity != 0f && listState.dispatchRawDelta(velocity * dtSec) != 0f) {
                    tryReorderDraggedItem(activeDragId)
                }
            }
        }
    }

    private fun tryReorderDraggedItem(categoryId: Long) {
        val currentIdx = displayCategories.indexOfFirst { it.id == categoryId }
        if (currentIdx == -1) return

        val visibleSlots = listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
            val keyId = info.key as? Long ?: return@mapNotNull null
            ReorderSlotGeometry(id = keyId, index = info.index, offset = info.offset, size = info.size)
        }
        val currentSlot = visibleSlots.firstOrNull { it.id == categoryId } ?: return
        lastKnownDraggedOffset = currentSlot.offset
        draggedItemSizePx = currentSlot.size

        val targetId = resolveReorderTargetId(
            draggedId = categoryId,
            currentIndex = currentIdx,
            draggedTop = draggedItemDesiredTop,
            draggedSize = draggedItemSizePx,
            visibleSlots = visibleSlots,
        ) ?: return

        val targetIdx = displayCategories.indexOfFirst { it.id == targetId }
        if (targetIdx == -1 || targetIdx == currentIdx) return

        val updated = displayCategories.toMutableList()
        val moved = updated.removeAt(currentIdx)
        updated.add(targetIdx, moved)
        displayCategories = updated

        val firstVisibleIndex = listState.firstVisibleItemIndex
        if (currentIdx == firstVisibleIndex || targetIdx == firstVisibleIndex) {
            // 锁定首项视口锚点，避免 LazyColumn 追踪被换走的首项 key 导致列表跳滚
            listState.requestScrollToItem(firstVisibleIndex, listState.firstVisibleItemScrollOffset)
        }
        didReorderInDrag = true
        onSwapHaptic()
    }

    private fun commitReorder(categoryId: Long) {
        val finalIdx = displayCategories.indexOfFirst { it.id == categoryId }
        if (finalIdx > 0) {
            pendingCommitIds = displayCategories.map { it.id }
            onReorder(categoryId, displayCategories[finalIdx - 1].id, true)
        } else if (finalIdx == 0 && displayCategories.size > 1) {
            pendingCommitIds = displayCategories.map { it.id }
            onReorder(categoryId, displayCategories[1].id, false)
        }
    }

    private fun launchSettleAnimation(categoryId: Long, residualOffset: Float) {
        settlingJob?.cancel()
        settlingJob = coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            settlingOffsetY.snapTo(residualOffset)
            settlingCategoryId = categoryId
            draggedCategoryId = null
            try {
                settlingOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = MotionTokens.SmoothPlacementFloat,
                )
            } finally {
                if (settlingCategoryId == categoryId) {
                    settlingCategoryId = null
                }
            }
        }
    }

    private fun resolveAutoScrollVelocity(edgeZonePx: Float, maxScrollPxPerSec: Float): Float {
        val layoutInfo = listState.layoutInfo
        val contentBottom = (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding).toFloat()
        val draggedTop = draggedItemDesiredTop
        val draggedBottom = draggedTop + draggedItemSizePx
        return when {
            draggedTop < edgeZonePx && listState.canScrollBackward -> {
                val factor = ((edgeZonePx - draggedTop) / edgeZonePx).coerceIn(0f, 1f)
                -maxScrollPxPerSec * factor
            }
            draggedBottom > contentBottom - edgeZonePx && listState.canScrollForward -> {
                val factor = ((draggedBottom - (contentBottom - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                maxScrollPxPerSec * factor
            }
            else -> 0f
        }
    }

    private fun computeFrameDeltaSec(lastFrameNanos: Long, frameNanos: Long): Float {
        if (lastFrameNanos == 0L) return 0f
        return ((frameNanos - lastFrameNanos) / CategoryManagementDefaults.NANOS_PER_SECOND)
            .coerceIn(0f, CategoryManagementDefaults.AUTO_SCROLL_MAX_DT_SEC)
    }
}

internal data class ReorderSlotGeometry(
    val id: Long,
    val index: Int,
    val offset: Int,
    val size: Int,
)

internal fun resolveReorderTargetId(
    draggedId: Long,
    currentIndex: Int,
    draggedTop: Float,
    draggedSize: Int,
    visibleSlots: List<ReorderSlotGeometry>,
): Long? {
    val currentSlot = visibleSlots.firstOrNull { it.id == draggedId } ?: return null
    // 等待 LazyColumn 完成上一轮交换的布局，避免基于陈旧可见项信息反复换位
    if (currentSlot.index != currentIndex) return null

    val draggedBottom = draggedTop + draggedSize
    return when {
        draggedTop > currentSlot.offset -> visibleSlots
            .lastOrNull { slot ->
                slot.index > currentIndex && draggedBottom > slot.offset + slot.size / 2f
            }
            ?.id
        draggedTop < currentSlot.offset -> visibleSlots
            .firstOrNull { slot ->
                slot.index < currentIndex && draggedTop < slot.offset + slot.size / 2f
            }
            ?.id
        else -> null
    }
}

internal fun reconcileOptimisticCategories(
    upstream: List<Category>,
    pendingCommitIds: List<Long>?,
): Pair<List<Category>, List<Long>?> {
    if (pendingCommitIds == null) return upstream to null
    val upstreamIds = upstream.map { it.id }
    if (upstreamIds == pendingCommitIds) return upstream to null
    val byId = upstream.associateBy { it.id }
    if (upstream.size != pendingCommitIds.size || pendingCommitIds.any { it !in byId }) {
        return upstream to null
    }
    return pendingCommitIds.mapNotNull(byId::get) to pendingCommitIds
}

@Preview(name = "Category Management Preview", showBackground = true)
@Composable
private fun CategoryManagementContentPreview() {
    AperireTheme {
        CategoryManagementContent(
            categories = listOf(
                Category(id = 1, name = "科幻"),
                Category(id = 2, name = "悬疑"),
                Category(id = 3, name = "轻小说")
            ),
            categoryBookCounts = mapOf(1L to 12, 2L to 5, 3L to 28),
            onAction = {}
        )
    }
}
