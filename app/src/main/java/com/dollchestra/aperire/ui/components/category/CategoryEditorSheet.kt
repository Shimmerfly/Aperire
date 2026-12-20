@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.dollchestra.aperire.ui.components.category

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CategoryMembershipFilter
import com.dollchestra.aperire.domain.library.CategoryRuleCondition
import com.dollchestra.aperire.domain.library.CategoryRuleField
import com.dollchestra.aperire.domain.library.CategoryRuleMatchMode
import com.dollchestra.aperire.domain.library.CategoryRuleOperator
import com.dollchestra.aperire.domain.library.CategoryRuleSuggestions
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.parseFormatRuleValues
import com.dollchestra.aperire.domain.library.parseImportOriginRuleValues
import com.dollchestra.aperire.domain.library.parseReadingStatusRuleValues
import com.dollchestra.aperire.domain.library.resolveReadingStatus
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalSegmentedShape
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private const val MAX_FILTERED_SUGGESTIONS = 12
private val FieldTextShape = RoundedCornerShape(14.dp)

data class CategoryEditorResult(
    val name: String,
    val autoRule: CategoryAutoRule?
)

private data class ConditionDraftRow(
    val rowId: Long,
    val condition: CategoryRuleCondition
)

@Composable
fun CategoryEditorSheet(
    books: List<Book>,
    existingCategoryNames: Set<String>,
    readingProgressMap: Map<Long, ReadingProgress> = emptyMap(),
    aliasIndex: GroupAliasIndex = GroupAliasIndex.EMPTY,
    categorizedBookIds: Set<Long> = emptySet(),
    editingCategory: Category? = null,
    onDismissRequest: () -> Unit,
    onConfirm: (CategoryEditorResult) -> Unit
) {
    val isEditing = editingCategory != null

    val initialRule = editingCategory?.autoRule
    var nameInput by remember(editingCategory?.id) {
        mutableStateOf(editingCategory?.name.orEmpty())
    }
    var ruleEnabled by remember(editingCategory?.id) {
        mutableStateOf(initialRule?.enabled == true && initialRule.effectiveConditions.isNotEmpty())
    }
    var matchMode by remember(editingCategory?.id) {
        mutableStateOf(initialRule?.matchMode ?: CategoryRuleMatchMode.ALL)
    }
    var nextRowId by remember(editingCategory?.id) {
        mutableLongStateOf((initialRule?.conditions?.size?.toLong() ?: 0L) + 1L)
    }
    var conditionRows by remember(editingCategory?.id) {
        val seed = initialRule?.conditions.orEmpty()
        mutableStateOf(
            if (seed.isNotEmpty()) {
                seed.mapIndexed { index, condition -> ConditionDraftRow(index.toLong() + 1L, condition) }
            } else {
                listOf(ConditionDraftRow(1L, CategoryRuleCondition()))
            }
        )
    }

    val suggestions = remember(books, aliasIndex) {
        CategoryRuleSuggestions.fromBooks(books, aliasIndex = aliasIndex)
    }
    val readingStatusByBookId = remember(books, readingProgressMap) {
        books.associate { book -> book.id to book.resolveReadingStatus(readingProgressMap[book.id]) }
    }
    val sanitizedName = Category.sanitizeName(nameInput)
    val isDuplicateName = remember(sanitizedName, existingCategoryNames, editingCategory) {
        sanitizedName.isNotEmpty() && existingCategoryNames.any { existing ->
            existing.equals(sanitizedName, ignoreCase = true) &&
                !existing.equals(editingCategory?.name, ignoreCase = true)
        }
    }

    val draftRule = remember(ruleEnabled, matchMode, conditionRows) {
        CategoryAutoRule(
            enabled = ruleEnabled,
            matchMode = matchMode,
            conditions = conditionRows.map { it.condition }
        )
    }
    val hasInvalidRegex = remember(ruleEnabled, draftRule) { ruleEnabled && draftRule.hasInvalidRegex() }
    val normalizedRule = remember(draftRule) { draftRule.normalized() }
    val compiledRule = remember(normalizedRule, aliasIndex) {
        normalizedRule?.takeIf { it.isActive }?.compile(aliasIndex = aliasIndex)
    }
    val matchedBookCount = remember(compiledRule, books, readingStatusByBookId, categorizedBookIds) {
        if (compiledRule == null || books.isEmpty()) {
            0
        } else {
            books.count { book ->
                compiledRule.matches(
                    book = book,
                    readingStatus = readingStatusByBookId[book.id],
                    isCategorized = book.id in categorizedBookIds
                )
            }
        }
    }

    val canSubmit = sanitizedName.isNotEmpty() &&
        !isDuplicateName &&
        (!ruleEnabled || (normalizedRule != null && !hasInvalidRegex))

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            Text(
                text = stringResource(
                    if (isEditing) R.string.bookshelf_edit_category_title
                    else R.string.bookshelf_add_category_title
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text(stringResource(R.string.bookshelf_add_category_hint)) },
                    singleLine = true,
                    isError = isDuplicateName,
                    supportingText = if (isDuplicateName) {
                        { Text(stringResource(R.string.bookshelf_settings_category_exists)) }
                    } else {
                        null
                    },
                    trailingIcon = if (nameInput.isNotEmpty()) {
                        {
                            IconButton(onClick = { nameInput = "" }) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = stringResource(R.string.bookshelf_category_clear_input)
                                )
                            }
                        }
                    } else {
                        null
                    },
                    shape = FieldTextShape,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isEditing) {
                    QuickCategoryPresetRow(
                        existingCategoryNames = existingCategoryNames,
                        onSelectPreset = { presetName, condition ->
                            nameInput = presetName
                            ruleEnabled = true
                            matchMode = CategoryRuleMatchMode.ALL
                            val id = ++nextRowId
                            conditionRows = listOf(
                                ConditionDraftRow(
                                    rowId = id,
                                    condition = condition
                                )
                            )
                        }
                    )
                }

                SegmentedGroup(
                    containerColor = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "rule_toggle") {
                        SegmentedSwitchItem(
                            title = stringResource(R.string.bookshelf_category_rule_title),
                            subtitle = stringResource(R.string.bookshelf_category_rule_desc),
                            icon = AperireIcons.AutoAwesome,
                            checked = ruleEnabled,
                            onCheckedChange = { enabled ->
                                ruleEnabled = enabled
                                if (enabled && conditionRows.isEmpty()) {
                                    val id = ++nextRowId
                                    conditionRows = listOf(ConditionDraftRow(id, CategoryRuleCondition()))
                                }
                            }
                        )
                    }

                    expandableItems(expanded = ruleEnabled) {
                        item(key = "match_mode") {
                            SegmentedDropdownItem(
                                title = stringResource(R.string.bookshelf_category_rule_match_title),
                                selectedValue = matchMode,
                                options = CategoryRuleMatchMode.entries,
                                onOptionSelected = { matchMode = it },
                                icon = AperireIcons.Rule,
                                labelProvider = { stringResource(it.labelRes) },
                            )
                        }

                        items(
                            items = conditionRows,
                            key = { it.rowId },
                        ) { row ->
                            ConditionEditorSegmentedRow(
                                condition = row.condition,
                                suggestions = suggestions.forField(row.condition.field),
                                canRemove = conditionRows.size > 1,
                                onConditionChange = { updated ->
                                    conditionRows = conditionRows.map {
                                        if (it.rowId == row.rowId) it.copy(condition = updated) else it
                                    }
                                },
                                onRemove = {
                                    conditionRows = conditionRows.filterNot { it.rowId == row.rowId }
                                }
                            )
                        }

                        item(key = "add_condition") {
                            ExpressiveSegmentedListItem(
                                onClick = {
                                    val id = ++nextRowId
                                    conditionRows = conditionRows + ConditionDraftRow(id, CategoryRuleCondition())
                                },
                                leadingContent = {
                                    Icon(
                                        imageVector = AperireIcons.Add,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.bookshelf_category_rule_add_condition),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = ruleEnabled && normalizedRule != null,
                    enter = MotionTokens.verticalExpandEnter(),
                    exit = MotionTokens.verticalExpandExit(),
                ) {
                    RuleMatchPreviewSection(matchedBookCount = matchedBookCount)
                }

                Spacer(modifier = Modifier.height(4.dp))
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 16.dp)
            ) {
                TextButton(onClick = onDismissRequest) {
                    Text(stringResource(DesignSystemR.string.action_cancel))
                }
                Button(
                    enabled = canSubmit,
                    onClick = {
                        onConfirm(
                            CategoryEditorResult(
                                name = sanitizedName,
                                autoRule = normalizedRule
                            )
                        )
                    }
                ) {
                    Text(
                        stringResource(
                            if (isEditing) R.string.bookshelf_category_save_action
                            else R.string.bookshelf_category_create_action
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ConditionEditorSegmentedRow(
    condition: CategoryRuleCondition,
    suggestions: List<String>,
    canRemove: Boolean,
    onConditionChange: (CategoryRuleCondition) -> Unit,
    onRemove: () -> Unit
) {
    val shape = LocalSegmentedShape.current ?: RoundedCornerShape(16.dp)
    val containerColor = defaultSegmentedContainerColor()
    val isRegexInvalid = condition.isRegexInvalid()

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            RuleOptionPillDropdown(
                selectedValue = condition.field,
                options = CategoryRuleField.entries,
                labelProvider = { stringResource(it.labelRes) },
                onSelected = { nextField ->
                    val nextOperator = if (condition.operator in nextField.supportedOperators) {
                        condition.operator
                    } else {
                        nextField.supportedOperators.first()
                    }
                    val nextValue = when {
                        nextField == CategoryRuleField.Format -> {
                            parseFormatRuleValues(condition.trimmedValue)
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(",") { it.extension }
                                ?: BookFormat.EPUB.extension
                        }
                        nextField == CategoryRuleField.ImportOrigin -> {
                            parseImportOriginRuleValues(condition.trimmedValue)
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(",") { it.ruleValue }
                                ?: BookImportOrigin.Local.ruleValue
                        }
                        nextField == CategoryRuleField.ReadingStatus -> {
                            parseReadingStatusRuleValues(condition.trimmedValue)
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(",") { it.ruleValue }
                                ?: BookshelfReadingStatusFilter.Reading.ruleValue
                        }
                        nextField == CategoryRuleField.CategoryStatus -> {
                            CategoryMembershipFilter.fromRuleValue(condition.trimmedValue)?.ruleValue
                                ?: CategoryMembershipFilter.Uncategorized.ruleValue
                        }
                        condition.field == CategoryRuleField.Format ||
                            condition.field == CategoryRuleField.ImportOrigin ||
                            condition.field == CategoryRuleField.ReadingStatus ||
                            condition.field == CategoryRuleField.CategoryStatus -> ""
                        else -> condition.value
                    }
                    onConditionChange(
                        condition.copy(
                            field = nextField,
                            operator = nextOperator,
                            value = nextValue
                        )
                    )
                }
            )

            val supportedOperators = condition.field.supportedOperators
            if (supportedOperators.size > 1) {
                RuleOptionPillDropdown(
                    selectedValue = condition.operator,
                    options = supportedOperators,
                    labelProvider = { stringResource(it.labelRes) },
                    onSelected = { nextOp ->
                        onConditionChange(condition.copy(operator = nextOp))
                    },
                    useSecondaryContainer = true
                )
            } else {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Text(
                        text = stringResource(supportedOperators.first().labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (canRemove) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = stringResource(R.string.bookshelf_category_rule_remove_condition),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        when {
            !condition.operator.requiresValue -> Unit
            condition.field == CategoryRuleField.Format -> {
                val selectedFormats = remember(condition.value) { parseFormatRuleValues(condition.value) }
                RuleEnumChipRow(
                    options = BookFormat.entries,
                    selectedValues = selectedFormats,
                    itemKey = { it.name },
                    labelProvider = { it.displayName },
                    onToggle = { format ->
                        val nextSelected = toggleOrderedSelection(
                            allOptions = BookFormat.entries,
                            current = selectedFormats,
                            toggled = format
                        )
                        onConditionChange(
                            condition.copy(value = nextSelected.joinToString(",") { it.extension })
                        )
                    }
                )
            }
            condition.field == CategoryRuleField.ImportOrigin -> {
                val selectedOrigins = remember(condition.value) { parseImportOriginRuleValues(condition.value) }
                RuleEnumChipRow(
                    options = BookImportOrigin.entries,
                    selectedValues = selectedOrigins,
                    itemKey = { it.name },
                    labelProvider = { stringResource(it.labelRes) },
                    onToggle = { origin ->
                        val nextSelected = toggleOrderedSelection(
                            allOptions = BookImportOrigin.entries,
                            current = selectedOrigins,
                            toggled = origin
                        )
                        onConditionChange(
                            condition.copy(value = nextSelected.joinToString(",") { it.ruleValue })
                        )
                    }
                )
            }
            condition.field == CategoryRuleField.ReadingStatus -> {
                val selectedStatuses = remember(condition.value) { parseReadingStatusRuleValues(condition.value) }
                RuleEnumChipRow(
                    options = BookshelfReadingStatusFilter.entries,
                    selectedValues = selectedStatuses,
                    itemKey = { it.name },
                    labelProvider = { stringResource(it.categoryRuleLabelRes) },
                    onToggle = { status ->
                        val nextSelected = toggleOrderedSelection(
                            allOptions = BookshelfReadingStatusFilter.entries,
                            current = selectedStatuses,
                            toggled = status
                        )
                        onConditionChange(
                            condition.copy(value = nextSelected.joinToString(",") { it.ruleValue })
                        )
                    }
                )
            }
            condition.field == CategoryRuleField.CategoryStatus -> {
                val selectedMembership = CategoryMembershipFilter.fromRuleValue(condition.trimmedValue)
                    ?: CategoryMembershipFilter.Uncategorized
                RuleEnumChipRow(
                    options = CategoryMembershipFilter.entries,
                    selectedValues = setOf(selectedMembership),
                    itemKey = { it.name },
                    labelProvider = { stringResource(it.categoryRuleLabelRes) },
                    onToggle = { membership ->
                        onConditionChange(
                            condition.copy(
                                operator = CategoryRuleOperator.EQUALS,
                                value = membership.ruleValue
                            )
                        )
                    }
                )
            }
            else -> {
            OutlinedTextField(
                value = condition.value,
                onValueChange = { onConditionChange(condition.copy(value = it)) },
                placeholder = {
                    Text(
                        stringResource(
                            if (condition.operator == CategoryRuleOperator.REGEX) {
                                R.string.bookshelf_category_rule_regex_hint
                            } else {
                                R.string.bookshelf_category_rule_value_hint
                            }
                        )
                    )
                },
                singleLine = true,
                isError = isRegexInvalid,
                supportingText = if (isRegexInvalid) {
                    { Text(stringResource(R.string.bookshelf_category_rule_invalid_regex)) }
                } else {
                    null
                },
                trailingIcon = if (condition.value.isNotEmpty()) {
                    {
                        IconButton(onClick = { onConditionChange(condition.copy(value = "")) }) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.bookshelf_category_clear_input),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    null
                },
                shape = FieldTextShape,
                modifier = Modifier.fillMaxWidth()
            )

            val filteredSuggestions = remember(suggestions, condition.value, condition.operator) {
                if (suggestions.isEmpty() || condition.operator == CategoryRuleOperator.REGEX) {
                    emptyList()
                } else {
                    val query = condition.trimmedValue
                    suggestions
                        .asSequence()
                        .filter { candidate ->
                            !candidate.equals(query, ignoreCase = true) &&
                                (query.isEmpty() || candidate.contains(query, ignoreCase = true))
                        }
                        .take(MAX_FILTERED_SUGGESTIONS)
                        .toList()
                }
            }

                if (filteredSuggestions.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(items = filteredSuggestions, key = { it }) { candidate ->
                            AperireSuggestionChip(
                                label = candidate,
                                onClick = { onConditionChange(condition.copy(value = candidate)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> RuleEnumChipRow(
    options: List<T>,
    selectedValues: Set<T>,
    itemKey: (T) -> Any,
    labelProvider: @Composable (T) -> String,
    onToggle: (T) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(items = options, key = itemKey) { option ->
            AperireFilterChip(
                label = labelProvider(option),
                selected = option in selectedValues,
                onClick = { onToggle(option) },
            )
        }
    }
}

private fun <T> toggleOrderedSelection(
    allOptions: List<T>,
    current: Set<T>,
    toggled: T,
): List<T> {
    val next = if (toggled in current) current - toggled else current + toggled
    return allOptions.filter { it in next }
}

@Composable
private fun <T> RuleOptionPillDropdown(
    selectedValue: T,
    options: List<T>,
    labelProvider: @Composable (T) -> String,
    onSelected: (T) -> Unit,
    useSecondaryContainer: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    var expanded by remember { mutableStateOf(false) }
    val arrowRotationState = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "rule_option_dropdown_arrow"
    )
    val containerColor = if (useSecondaryContainer) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (useSecondaryContainer) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Box {
        Surface(
            onClick = { expanded = true },
            shape = PillShape,
            color = containerColor,
            contentColor = contentColor
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
            ) {
                Text(
                    text = labelProvider(selectedValue),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = AperireIcons.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = arrowRotationState.value }
                )
            }
        }

        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes(),
                    modifier = Modifier
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    options.forEachIndexed { index, option ->
                        SelectableDropdownMenuItem(
                            text = { Text(labelProvider(option)) },
                            selected = option == selectedValue,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onSelected(option)
                                expanded = false
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = options.size),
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

private data class QuickCategoryPreset(
    val key: String,
    val label: String,
    val condition: CategoryRuleCondition,
)

@Composable
private fun QuickCategoryPresetRow(
    existingCategoryNames: Set<String>,
    onSelectPreset: (name: String, condition: CategoryRuleCondition) -> Unit
) {
    val uncategorizedLabel = stringResource(R.string.bookshelf_category_rule_membership_uncategorized)
    val allPresets = buildList {
        add(
            QuickCategoryPreset(
                key = "uncategorized",
                label = uncategorizedLabel,
                condition = CategoryRuleCondition(
                    field = CategoryRuleField.CategoryStatus,
                    operator = CategoryRuleOperator.EQUALS,
                    value = CategoryMembershipFilter.Uncategorized.ruleValue
                )
            )
        )
        BookshelfReadingStatusFilter.entries.forEach { status ->
            add(
                QuickCategoryPreset(
                    key = "status:${status.name}",
                    label = stringResource(status.categoryRuleLabelRes),
                    condition = CategoryRuleCondition(
                        field = CategoryRuleField.ReadingStatus,
                        operator = CategoryRuleOperator.EQUALS,
                        value = status.ruleValue
                    )
                )
            )
        }
    }
    val presets = allPresets.filter { preset ->
        existingCategoryNames.none { it.equals(preset.label, ignoreCase = true) }
    }
    if (presets.isEmpty()) return

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = stringResource(R.string.bookshelf_category_rule_presets_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items = presets, key = { it.key }) { preset ->
                AperireSuggestionChip(
                    label = preset.label,
                    onClick = { onSelectPreset(preset.label, preset.condition) }
                )
            }
        }
    }
}

@Composable
private fun RuleMatchPreviewSection(
    matchedBookCount: Int
) {
    SegmentedGroup(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "match_preview") {
            val shape = LocalSegmentedShape.current ?: RoundedCornerShape(16.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(defaultSegmentedContainerColor())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.LibraryBooks,
                    contentDescription = null,
                    tint = if (matchedBookCount > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AperireTickerText(
                        text = if (matchedBookCount > 0) {
                            pluralStringResource(
                                R.plurals.bookshelf_category_rule_match_preview,
                                matchedBookCount,
                                matchedBookCount
                            )
                        } else {
                            stringResource(R.string.bookshelf_category_rule_match_none)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (matchedBookCount > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        label = "category_rule_match_preview_ticker",
                    )
                    Text(
                        text = stringResource(R.string.bookshelf_category_rule_live_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@get:StringRes
private val BookshelfReadingStatusFilter.categoryRuleLabelRes: Int
    get() = when (this) {
        BookshelfReadingStatusFilter.Reading -> R.string.bookshelf_category_rule_status_reading
        BookshelfReadingStatusFilter.Unread -> R.string.bookshelf_category_rule_status_unread
        BookshelfReadingStatusFilter.Finished -> R.string.bookshelf_category_rule_status_finished
    }

@get:StringRes
private val CategoryMembershipFilter.categoryRuleLabelRes: Int
    get() = when (this) {
        CategoryMembershipFilter.Uncategorized -> R.string.bookshelf_category_rule_membership_uncategorized
        CategoryMembershipFilter.Categorized -> R.string.bookshelf_category_rule_membership_categorized
    }

@get:StringRes
val CategoryRuleMatchMode.labelRes: Int
    get() = when (this) {
        CategoryRuleMatchMode.ALL -> R.string.bookshelf_category_rule_match_all
        CategoryRuleMatchMode.ANY -> R.string.bookshelf_category_rule_match_any
    }

@get:StringRes
val CategoryRuleField.labelRes: Int
    get() = when (this) {
        CategoryRuleField.Author -> R.string.bookshelf_category_rule_field_author
        CategoryRuleField.Subject -> R.string.bookshelf_category_rule_field_subject
        CategoryRuleField.Title -> R.string.bookshelf_category_rule_field_title
        CategoryRuleField.Series -> R.string.bookshelf_category_rule_field_series
        CategoryRuleField.Publisher -> R.string.bookshelf_category_rule_field_publisher
        CategoryRuleField.Format -> R.string.bookshelf_category_rule_field_format
        CategoryRuleField.SourcePath -> R.string.bookshelf_category_rule_field_source_path
        CategoryRuleField.ImportOrigin -> R.string.bookshelf_category_rule_field_import_origin
        CategoryRuleField.ReadingStatus -> R.string.bookshelf_category_rule_field_reading_status
        CategoryRuleField.CategoryStatus -> R.string.bookshelf_category_rule_field_category_status
    }

@get:StringRes
val CategoryRuleOperator.labelRes: Int
    get() = when (this) {
        CategoryRuleOperator.CONTAINS -> R.string.bookshelf_category_rule_op_contains
        CategoryRuleOperator.EQUALS -> R.string.bookshelf_category_rule_op_equals
        CategoryRuleOperator.NOT_EQUALS -> R.string.bookshelf_category_rule_op_not_equals
        CategoryRuleOperator.NOT_CONTAINS -> R.string.bookshelf_category_rule_op_not_contains
        CategoryRuleOperator.REGEX -> R.string.bookshelf_category_rule_op_regex
        CategoryRuleOperator.IS_EMPTY -> R.string.bookshelf_category_rule_op_is_empty
        CategoryRuleOperator.IS_NOT_EMPTY -> R.string.bookshelf_category_rule_op_is_not_empty
    }
