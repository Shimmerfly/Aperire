package com.dollchestra.aperire.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedColors
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow

private object CategoryManagementDefaults {
    const val DRAG_Z_INDEX = 10f
    const val REST_Z_INDEX = 1f
    const val ELEVATION_THRESHOLD = 0.01f
    const val DRAG_SCALE_MAX = 1.02f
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

    var displayCategories by remember { mutableStateOf(categories) }
    var activeDialog by remember { mutableStateOf<CategoryManagementDialog?>(null) }
    var draggedCategoryId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var didReorderInDrag by remember { mutableStateOf(false) }

    val latestCategories by rememberUpdatedState(categories)
    val latestOnAction by rememberUpdatedState(onAction)

    LaunchedEffect(categories) {
        if (draggedCategoryId == null) {
            displayCategories = categories
        }
    }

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
                    val isBeingDragged = category.id == draggedCategoryId
                    val dragLiftState = animateFloatAsState(
                        targetValue = if (isBeingDragged) 1f else 0f,
                        animationSpec = MotionTokens.SmoothPlacementFloat,
                        label = "category_drag_lift"
                    )
                    val isElevated by remember(isBeingDragged) {
                        derivedStateOf {
                            isBeingDragged || dragLiftState.value > CategoryManagementDefaults.ELEVATION_THRESHOLD
                        }
                    }
                    val shapes = ListItemDefaults.expressiveSegmentedShapes(
                        index = index,
                        count = displayCategories.size
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aperireAnimateItem(this)
                            .zIndex(
                                if (isElevated) {
                                    CategoryManagementDefaults.DRAG_Z_INDEX
                                } else {
                                    CategoryManagementDefaults.REST_Z_INDEX
                                }
                            )
                            .graphicsLayer {
                                if (isBeingDragged) {
                                    translationY = dragOffsetY
                                }
                                val scale = lerp(1f, CategoryManagementDefaults.DRAG_SCALE_MAX, dragLiftState.value)
                                scaleX = scale
                                scaleY = scale
                            }
                    ) {
                        if (isElevated) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .graphicsLayer { alpha = dragLiftState.value }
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
                            dragHandleModifier = Modifier.pointerInput(category.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.longPress()
                                        draggedCategoryId = category.id
                                        dragOffsetY = 0f
                                        didReorderInDrag = false
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val visibleItems = listState.layoutInfo.visibleItemsInfo
                                        val currentIdx = displayCategories.indexOfFirst { it.id == category.id }
                                        val currentInfo = visibleItems.firstOrNull { it.key == category.id }
                                        if (currentIdx == -1 || currentInfo == null) return@detectDragGesturesAfterLongPress

                                        val draggedCenter = currentInfo.offset + currentInfo.size / 2f + dragOffsetY
                                        val targetInfo = visibleItems.firstOrNull { info ->
                                            val keyId = info.key as? Long ?: return@firstOrNull false
                                            keyId != category.id &&
                                                draggedCenter in info.offset.toFloat()..(info.offset + info.size).toFloat()
                                        }
                                        if (targetInfo != null) {
                                            val targetId = targetInfo.key as Long
                                            val targetIdx = displayCategories.indexOfFirst { it.id == targetId }
                                            if (targetIdx != -1 && targetIdx != currentIdx) {
                                                val updated = displayCategories.toMutableList()
                                                val moved = updated.removeAt(currentIdx)
                                                updated.add(targetIdx, moved)
                                                displayCategories = updated
                                                dragOffsetY -= (targetInfo.offset - currentInfo.offset).toFloat()
                                                didReorderInDrag = true
                                                haptics.tick()
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        if (didReorderInDrag) {
                                            val finalIdx = displayCategories.indexOfFirst { it.id == category.id }
                                            if (finalIdx > 0) {
                                                latestOnAction(
                                                    CategoryManagementAction.Reorder(
                                                        categoryId = category.id,
                                                        targetAdjacentId = displayCategories[finalIdx - 1].id,
                                                        isAfter = true
                                                    )
                                                )
                                            } else if (finalIdx == 0 && displayCategories.size > 1) {
                                                latestOnAction(
                                                    CategoryManagementAction.Reorder(
                                                        categoryId = category.id,
                                                        targetAdjacentId = displayCategories[1].id,
                                                        isAfter = false
                                                    )
                                                )
                                            }
                                        }
                                        draggedCategoryId = null
                                        dragOffsetY = 0f
                                        didReorderInDrag = false
                                    },
                                    onDragCancel = {
                                        displayCategories = latestCategories
                                        draggedCategoryId = null
                                        dragOffsetY = 0f
                                        didReorderInDrag = false
                                    }
                                )
                            },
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
    onEditClick: () -> Unit,
    onMergeClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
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
                MaterialTheme(shapes = Shapes(), typography = Typography()) {
                    DropdownMenuPopup(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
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
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShapes(),
                            modifier = Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            menuItems.forEachIndexed { index, (label, icon, action) ->
                                val destructive = index == menuItems.lastIndex
                                SelectableDropdownMenuItem(
                                    text = { Text(label) },
                                    selected = false,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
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
                                        MenuDefaults.selectableItemColors(
                                            textColor = MaterialTheme.colorScheme.error,
                                            leadingIconColor = MaterialTheme.colorScheme.error,
                                            trailingContentColor = MaterialTheme.colorScheme.error,
                                        )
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
