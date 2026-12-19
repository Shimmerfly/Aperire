@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class
)

package com.dollchestra.aperire.ui.components.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.countBooksMatchingAliasRule
import com.dollchestra.aperire.domain.library.extractGroupAliasSuggestions
import com.dollchestra.aperire.domain.library.findConflictingGroupAliasRule
import com.dollchestra.aperire.domain.library.normalizeBookshelfGroupKey
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireInputChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import java.util.UUID

private const val MAX_VISIBLE_SUGGESTIONS = 12
private val AliasFieldShape = RoundedCornerShape(14.dp)

@Composable
fun GroupAliasEditorSheet(
    scope: GroupAliasScope,
    books: List<Book>,
    existingRules: List<GroupAliasRule>,
    editingRule: GroupAliasRule? = null,
    onDismissRequest: () -> Unit,
    onConfirm: (GroupAliasRule) -> Unit
) {
    val isEditing = editingRule != null
    val stableRuleId = remember(editingRule?.id) { editingRule?.id ?: UUID.randomUUID().toString() }

    var canonicalInput by remember(editingRule?.id) {
        mutableStateOf(editingRule?.canonicalName.orEmpty())
    }
    var aliases by remember(editingRule?.id) {
        mutableStateOf(editingRule?.aliases.orEmpty())
    }
    var aliasInput by remember(editingRule?.id) {
        mutableStateOf("")
    }

    val librarySuggestions = remember(books, scope, existingRules, editingRule?.id) {
        extractGroupAliasSuggestions(
            books = books,
            scope = scope,
            existingRules = existingRules,
            editingRuleId = editingRule?.id
        )
    }

    val cleanCanonical = GroupAliasRule.sanitizeName(canonicalInput)
    val cleanPendingAlias = GroupAliasRule.sanitizeName(aliasInput)

    val effectiveAliases = remember(aliases, cleanPendingAlias) {
        if (cleanPendingAlias.isNotEmpty()) aliases + cleanPendingAlias else aliases
    }

    val canonicalKey = remember(cleanCanonical, scope) {
        normalizeBookshelfGroupKey(
            raw = cleanCanonical,
            stripCreatorRoles = scope.stripCreatorRoles
        )
    }
    val addedAliasKeys = remember(aliases, scope) {
        aliases.mapTo(HashSet()) { alias ->
            normalizeBookshelfGroupKey(
                raw = alias,
                stripCreatorRoles = scope.stripCreatorRoles
            )
        }
    }

    val canonicalSuggestions = remember(librarySuggestions, cleanCanonical, addedAliasKeys, scope) {
        librarySuggestions
            .filter { suggestion ->
                val key = normalizeBookshelfGroupKey(suggestion, stripCreatorRoles = scope.stripCreatorRoles)
                key !in addedAliasKeys &&
                    !suggestion.equals(cleanCanonical, ignoreCase = true) &&
                    (cleanCanonical.isEmpty() || suggestion.contains(cleanCanonical, ignoreCase = true))
            }
            .take(MAX_VISIBLE_SUGGESTIONS)
    }

    val aliasSuggestions = remember(librarySuggestions, cleanPendingAlias, canonicalKey, addedAliasKeys, scope) {
        librarySuggestions
            .filter { suggestion ->
                val key = normalizeBookshelfGroupKey(suggestion, stripCreatorRoles = scope.stripCreatorRoles)
                key != canonicalKey &&
                    key !in addedAliasKeys &&
                    (cleanPendingAlias.isEmpty() || suggestion.contains(cleanPendingAlias, ignoreCase = true))
            }
            .take(MAX_VISIBLE_SUGGESTIONS)
    }

    fun appendAlias(raw: String) {
        val clean = GroupAliasRule.sanitizeName(raw)
        if (clean.isEmpty()) return
        val key = normalizeBookshelfGroupKey(clean, stripCreatorRoles = scope.stripCreatorRoles)
        if (key.isEmpty() || key == canonicalKey || key in addedAliasKeys) {
            aliasInput = ""
            return
        }
        aliases = aliases + clean
        aliasInput = ""
    }

    val normalizedCandidate = remember(stableRuleId, scope, cleanCanonical, effectiveAliases) {
        GroupAliasRule(
            id = stableRuleId,
            scope = scope,
            canonicalName = cleanCanonical,
            aliases = effectiveAliases
        ).normalized()
    }

    val conflictingRule = remember(normalizedCandidate, existingRules) {
        normalizedCandidate?.let { candidate ->
            findConflictingGroupAliasRule(
                candidate = candidate,
                existingRules = existingRules
            )
        }
    }

    val matchedBookCount = remember(normalizedCandidate, books) {
        if (normalizedCandidate == null) 0
        else countBooksMatchingAliasRule(normalizedCandidate, books)
    }

    val canSubmit = normalizedCandidate != null && conflictingRule == null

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
                    if (isEditing) R.string.bookshelf_alias_edit_title
                    else R.string.bookshelf_alias_add_title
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
                // 主名称输入与书库建议
                OutlinedTextField(
                    value = canonicalInput,
                    onValueChange = { canonicalInput = it },
                    label = { Text(stringResource(R.string.bookshelf_alias_canonical_label)) },
                    placeholder = {
                        Text(
                            stringResource(
                                if (scope == GroupAliasScope.Author) R.string.bookshelf_alias_canonical_author_hint
                                else R.string.bookshelf_alias_canonical_series_hint
                            )
                        )
                    },
                    singleLine = true,
                    shape = AliasFieldShape,
                    trailingIcon = if (canonicalInput.isNotEmpty()) {
                        {
                            IconButton(onClick = { canonicalInput = "" }) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = stringResource(R.string.bookshelf_category_clear_input)
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (canonicalSuggestions.isNotEmpty()) {
                    SuggestionChipStrip(
                        suggestions = canonicalSuggestions,
                        onSelect = { canonicalInput = it }
                    )
                }

                // 别名列表
                Text(
                    text = stringResource(R.string.bookshelf_alias_list_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (aliases.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        aliases.forEach { alias ->
                            AperireInputChip(
                                label = alias,
                                onClick = { aliases = aliases.filterNot { it == alias } },
                                onRemove = { aliases = aliases.filterNot { it == alias } },
                                removeContentDescription = stringResource(R.string.action_delete),
                            )
                        }
                    }
                }

                // 别名输入行
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = aliasInput,
                        onValueChange = { aliasInput = it },
                        label = { Text(stringResource(R.string.bookshelf_alias_input_label)) },
                        placeholder = {
                            Text(
                                stringResource(
                                    if (scope == GroupAliasScope.Author) R.string.bookshelf_alias_input_author_hint
                                    else R.string.bookshelf_alias_input_series_hint
                                )
                            )
                        },
                        singleLine = true,
                        shape = AliasFieldShape,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { appendAlias(aliasInput) }),
                        modifier = Modifier.weight(1f)
                    )

                    FilledTonalIconButton(
                        onClick = { appendAlias(aliasInput) },
                        enabled = cleanPendingAlias.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = AperireIcons.Add,
                            contentDescription = stringResource(R.string.bookshelf_alias_add_chip)
                        )
                    }
                }

                if (aliasSuggestions.isNotEmpty()) {
                    SuggestionChipStrip(
                        suggestions = aliasSuggestions,
                        onSelect = ::appendAlias
                    )
                }

                // 冲突报错或命中预览
                if (conflictingRule != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(
                                R.string.bookshelf_alias_conflict_error,
                                conflictingRule.canonicalName
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                } else if (normalizedCandidate != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (matchedBookCount > 0) {
                                pluralStringResource(
                                    R.plurals.bookshelf_alias_preview_matched_books,
                                    matchedBookCount,
                                    matchedBookCount
                                )
                            } else {
                                stringResource(R.string.bookshelf_alias_preview_no_match_yet)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                TextButton(onClick = onDismissRequest) {
                    Text(stringResource(DesignSystemR.string.action_cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { normalizedCandidate?.let(onConfirm) },
                    enabled = canSubmit
                ) {
                    Text(stringResource(R.string.bookshelf_alias_save))
                }
            }
        }
    }
}

@Composable
fun MergeGroupsSheet(
    scope: GroupAliasScope,
    groups: List<BookGroup>,
    onDismissRequest: () -> Unit,
    onConfirm: (canonicalName: String, sourceNames: List<String>) -> Unit
) {
    val defaultCanonical = remember(groups) {
        groups.maxByOrNull { it.bookCount }?.name ?: groups.firstOrNull()?.name.orEmpty()
    }
    var canonicalInput by remember(groups) { mutableStateOf(defaultCanonical) }

    val cleanCanonical = GroupAliasRule.sanitizeName(canonicalInput)
    val totalBooks = remember(groups) { groups.sumOf { it.bookCount } }
    val sourceNames = remember(groups) { groups.map { it.name } }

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
                    if (scope == GroupAliasScope.Author) R.string.bookshelf_merge_groups_author_title
                    else R.string.bookshelf_merge_groups_series_title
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
                Text(
                    text = stringResource(R.string.bookshelf_merge_groups_pick_canonical),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    groups.forEach { group ->
                        val selected = cleanCanonical.equals(group.name, ignoreCase = true)
                        AperireFilterChip(
                            label = group.name,
                            selected = selected,
                            onClick = { canonicalInput = group.name },
                        )
                    }
                }

                OutlinedTextField(
                    value = canonicalInput,
                    onValueChange = { canonicalInput = it },
                    label = { Text(stringResource(R.string.bookshelf_alias_canonical_label)) },
                    singleLine = true,
                    shape = AliasFieldShape,
                    trailingIcon = if (canonicalInput.isNotEmpty()) {
                        {
                            IconButton(onClick = { canonicalInput = "" }) {
                                Icon(
                                    imageVector = AperireIcons.Close,
                                    contentDescription = stringResource(R.string.bookshelf_category_clear_input)
                                )
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (cleanCanonical.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val totalBooksText = pluralStringResource(
                            R.plurals.bookshelf_alias_matched_count_short,
                            totalBooks,
                            totalBooks
                        )
                        Text(
                            text = pluralStringResource(
                                R.plurals.bookshelf_merge_groups_preview,
                                groups.size,
                                groups.size,
                                totalBooksText,
                                cleanCanonical
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 16.dp)
            ) {
                TextButton(onClick = onDismissRequest) {
                    Text(stringResource(DesignSystemR.string.action_cancel))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(cleanCanonical, sourceNames) },
                    enabled = cleanCanonical.isNotEmpty()
                ) {
                    Text(stringResource(R.string.bookshelf_merge_groups_confirm))
                }
            }
        }
    }
}

@Composable
private fun SuggestionChipStrip(
    suggestions: List<String>,
    onSelect: (String) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(items = suggestions, key = { it }) { item ->
            AperireSuggestionChip(
                label = item,
                onClick = { onSelect(item) },
            )
        }
    }
}
