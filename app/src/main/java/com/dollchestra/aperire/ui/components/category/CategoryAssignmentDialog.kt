package com.dollchestra.aperire.ui.components.category

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireTriStateCheckboxItem
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private object CategoryAssignmentDialogTokens {
    val CreateIconSize = 18.dp
    val ActionSpacing = 4.dp
    val CreateButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    val DismissButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    val ConfirmButtonPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
}

data class CategoryAssignmentDelta(
    val addCategoryIds: Set<Long>,
    val removeCategoryIds: Set<Long>,
)

fun computeCategoryAssignmentStates(
    allCategories: List<Category>,
    bookIds: Set<Long>,
    manualCategoryBookMap: Map<Long, Set<Long>>,
): Map<Long, ToggleableState> {
    if (allCategories.isEmpty()) return emptyMap()
    val targetCount = bookIds.size
    return allCategories.associate { category ->
        val members = manualCategoryBookMap[category.id].orEmpty()
        val matchedCount = if (targetCount == 0 || members.isEmpty()) {
            0
        } else {
            bookIds.count { it in members }
        }
        val state = when {
            targetCount > 0 && matchedCount == targetCount -> ToggleableState.On
            matchedCount > 0 -> ToggleableState.Indeterminate
            else -> ToggleableState.Off
        }
        category.id to state
    }
}

fun nextCategoryAssignmentState(
    current: ToggleableState,
    initial: ToggleableState,
): ToggleableState {
    return if (initial == ToggleableState.Indeterminate) {
        when (current) {
            ToggleableState.Indeterminate -> ToggleableState.On
            ToggleableState.On -> ToggleableState.Off
            ToggleableState.Off -> ToggleableState.Indeterminate
        }
    } else {
        if (current == ToggleableState.On) ToggleableState.Off else ToggleableState.On
    }
}

fun computeCategoryAssignmentDelta(
    initialStates: Map<Long, ToggleableState>,
    currentStates: Map<Long, ToggleableState>,
): CategoryAssignmentDelta {
    val addIds = LinkedHashSet<Long>()
    val removeIds = LinkedHashSet<Long>()
    for ((categoryId, current) in currentStates) {
        val initial = initialStates[categoryId] ?: ToggleableState.Off
        if (current == ToggleableState.On && initial != ToggleableState.On) {
            addIds.add(categoryId)
        } else if (current == ToggleableState.Off && initial != ToggleableState.Off) {
            removeIds.add(categoryId)
        }
    }
    return CategoryAssignmentDelta(
        addCategoryIds = addIds,
        removeCategoryIds = removeIds,
    )
}

@Composable
fun CategoryAssignmentDialog(
    allCategories: List<Category>,
    assignedCategories: List<Category>,
    onDismissRequest: () -> Unit,
    onCreateCategory: () -> Unit,
    onConfirm: (List<Long>) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialStates = remember(allCategories, assignedCategories) {
        val assignedIds = assignedCategories.mapTo(HashSet()) { it.id }
        allCategories.associate { category ->
            category.id to if (category.id in assignedIds) ToggleableState.On else ToggleableState.Off
        }
    }
    CategoryAssignmentDialog(
        allCategories = allCategories,
        initialStates = initialStates,
        onDismissRequest = onDismissRequest,
        onCreateCategory = onCreateCategory,
        onConfirmDelta = { delta ->
            val finalIds = (initialStates.filterValues { it == ToggleableState.On }.keys + delta.addCategoryIds) -
                delta.removeCategoryIds
            onConfirm(finalIds.toList())
        },
        modifier = modifier
    )
}

@Composable
fun CategoryAssignmentDialog(
    allCategories: List<Category>,
    initialStates: Map<Long, ToggleableState>,
    onDismissRequest: () -> Unit,
    onCreateCategory: () -> Unit,
    onConfirmDelta: (CategoryAssignmentDelta) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectionStates by remember {
        mutableStateOf(
            allCategories.associate { it.id to (initialStates[it.id] ?: ToggleableState.Off) }
        )
    }
    var baselineStates by remember {
        mutableStateOf(
            allCategories.associate { it.id to (initialStates[it.id] ?: ToggleableState.Off) }
        )
    }
    var knownIds by remember {
        mutableStateOf(allCategories.map { it.id }.toSet())
    }
    var userEditedIds by remember {
        mutableStateOf(emptySet<Long>())
    }

    // Automatically pre-select newly created categories or asynchronously loaded assignments without overwriting user edits.
    LaunchedEffect(allCategories, initialStates) {
        val currentIds = allCategories.map { it.id }.toSet()
        val newlyAddedCategories = currentIds - knownIds
        val updatedSelection = selectionStates.toMutableMap()
        val updatedBaseline = baselineStates.toMutableMap()

        for (category in allCategories) {
            val id = category.id
            val incoming = initialStates[id] ?: ToggleableState.Off
            if (id in newlyAddedCategories) {
                updatedBaseline[id] = ToggleableState.Off
                updatedSelection[id] = ToggleableState.On
            } else if (id !in userEditedIds && updatedBaseline[id] != incoming) {
                updatedBaseline[id] = incoming
                updatedSelection[id] = incoming
            }
        }
        updatedSelection.keys.retainAll(currentIds)
        updatedBaseline.keys.retainAll(currentIds)

        selectionStates = updatedSelection
        baselineStates = updatedBaseline
        knownIds = currentIds
    }

    AperireDialog(
        title = stringResource(R.string.bookshelf_set_category_title),
        icon = AperireIcons.Category,
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onCreateCategory,
                    shape = PillShape,
                    contentPadding = CategoryAssignmentDialogTokens.CreateButtonPadding,
                ) {
                    Icon(
                        imageVector = AperireIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(CategoryAssignmentDialogTokens.CreateIconSize),
                    )
                    Spacer(modifier = Modifier.width(CategoryAssignmentDialogTokens.ActionSpacing))
                    Text(
                        text = stringResource(R.string.book_detail_category_create),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                AperireDialogDismissButton(
                    text = stringResource(DesignSystemR.string.action_cancel),
                    onClick = onDismissRequest,
                    contentPadding = CategoryAssignmentDialogTokens.DismissButtonPadding,
                )

                Spacer(modifier = Modifier.width(CategoryAssignmentDialogTokens.ActionSpacing))

                AperireDialogConfirmButton(
                    text = stringResource(DesignSystemR.string.action_confirm),
                    onClick = {
                        onConfirmDelta(
                            computeCategoryAssignmentDelta(
                                initialStates = baselineStates,
                                currentStates = selectionStates,
                            )
                        )
                    },
                    contentPadding = CategoryAssignmentDialogTokens.ConfirmButtonPadding,
                )
            }
        },
        modifier = modifier
    ) {
        if (allCategories.isEmpty()) {
            Text(
                text = stringResource(R.string.bookshelf_no_custom_categories),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    items(allCategories, key = { it.id }) { category ->
                        val state = selectionStates[category.id] ?: ToggleableState.Off
                        val initial = baselineStates[category.id] ?: ToggleableState.Off
                        AperireTriStateCheckboxItem(
                            title = category.name,
                            state = state,
                            onClick = {
                                val next = nextCategoryAssignmentState(current = state, initial = initial)
                                selectionStates = selectionStates + (category.id to next)
                                userEditedIds = userEditedIds + category.id
                            },
                        )
                    }
                }
            }
        }
    }
}
