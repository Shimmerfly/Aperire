package com.dollchestra.aperire.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.ui.components.category.GroupAliasEditorSheet
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireFab
import com.dollchestra.aperire.ui.designsystem.kit.AperireFabDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireDirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.aperireListColors
import com.dollchestra.aperire.ui.designsystem.kit.aperireListShapes
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.aperireAnimateItem

private object GroupAliasDefaults {
    val HeaderHorizontalPadding = 16.dp
    val HeaderVerticalPadding = 8.dp
    val EmptyHorizontalPadding = 24.dp
}

sealed interface GroupAliasManagementAction {
    data class SaveRule(val rule: GroupAliasRule) : GroupAliasManagementAction
    data class DeleteRule(val ruleId: String) : GroupAliasManagementAction
    data object NavigateBack : GroupAliasManagementAction
}

private sealed interface GroupAliasDialog {
    data object Add : GroupAliasDialog
    data class Edit(val rule: GroupAliasRule) : GroupAliasDialog
    data class Delete(val rule: GroupAliasRule) : GroupAliasDialog
}

@Composable
fun GroupAliasManagementScreen(
    viewModel: GroupAliasManagementViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val ruleMatchCounts by viewModel.ruleMatchCounts.collectAsStateWithLifecycle()

    GroupAliasManagementContent(
        rules = rules,
        ruleMatchCounts = ruleMatchCounts,
        booksProvider = { viewModel.books.collectAsStateWithLifecycle().value },
        modifier = modifier,
        onAction = { action ->
            when (action) {
                GroupAliasManagementAction.NavigateBack -> onBack()
                is GroupAliasManagementAction.SaveRule -> viewModel.saveRule(action.rule)
                is GroupAliasManagementAction.DeleteRule -> viewModel.deleteRule(action.ruleId)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GroupAliasManagementContent(
    rules: List<GroupAliasRule>,
    ruleMatchCounts: Map<String, Int>,
    onAction: (GroupAliasManagementAction) -> Unit,
    modifier: Modifier = Modifier,
    booksProvider: @Composable () -> List<Book> = { emptyList() },
) = AperireSettingsStyle {
    var selectedScope by rememberSaveable { mutableStateOf(GroupAliasScope.Author) }
    var activeDialog by remember { mutableStateOf<GroupAliasDialog?>(null) }

    AperireScaffold(
        title = stringResource(R.string.bookshelf_settings_group_aliases),
        onBack = { onAction(GroupAliasManagementAction.NavigateBack) },
        contentBottomSpacing = AperireFabDefaults.BottomClearance,
        extendedHeader = {
            AperireButtonGroup(
                items = GroupAliasScope.entries,
                selectedItem = selectedScope,
                onSelectItem = { selectedScope = it },
                variant = AperireButtonGroupVariant.Connected,
                itemIcon = { scope ->
                    when (scope) {
                        GroupAliasScope.Author -> AperireIcons.Person
                        GroupAliasScope.Series -> AperireIcons.LibraryBooks
                    }
                },
                itemLabel = { scope ->
                    stringResource(
                        when (scope) {
                            GroupAliasScope.Author -> R.string.bookshelf_group_by_author
                            GroupAliasScope.Series -> R.string.bookshelf_group_by_series
                        }
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = GroupAliasDefaults.HeaderHorizontalPadding,
                        vertical = GroupAliasDefaults.HeaderVerticalPadding,
                    )
            )
        },
        floatingActionButton = {
            AperireFab(
                icon = AperireIcons.Add,
                text = stringResource(R.string.bookshelf_alias_add_action),
                onClick = { activeDialog = GroupAliasDialog.Add },
            )
        },
        modifier = modifier
    ) { contentPadding ->
        AperireDirectionalSwitchContent(
            targetState = selectedScope,
            orderedItems = GroupAliasScope.entries,
            transition = AperireSwitchTransition.SharedAxis(clip = false),
            animateSize = false,
            label = "group_alias_scope_switch",
            modifier = Modifier.fillMaxSize()
        ) { scope ->
            val scopedRules = remember(rules, scope) {
                rules.filter { it.scope == scope }
            }

            if (scopedRules.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(horizontal = GroupAliasDefaults.EmptyHorizontalPadding)
                ) {
                    AperireEmptyState(
                        icon = AperireIcons.Merge,
                        title = stringResource(R.string.bookshelf_alias_empty_title),
                        description = stringResource(R.string.bookshelf_alias_empty_desc),
                        decoration = AperireEmptyStateDecoration.Stacked,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(AperireListSpacing.ItemGap),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = scopedRules,
                        key = { _, rule -> rule.id }
                    ) { index, rule ->
                        val matchedCount = ruleMatchCounts[rule.id] ?: 0
                        val shapes = aperireListShapes(
                            index = index,
                            count = scopedRules.size
                        )
                        val aliasSummary = remember(rule.aliases) { rule.aliases.joinToString(" · ") }
                        val countLabel = pluralStringResource(
                            R.plurals.bookshelf_alias_matched_count_short,
                            matchedCount,
                            matchedCount
                        )
                        val supportingText = if (aliasSummary.isNotEmpty()) {
                            "$aliasSummary · $countLabel"
                        } else {
                            countLabel
                        }

                        AperireListItem(
                            onClick = { activeDialog = GroupAliasDialog.Edit(rule) },
                            shapes = shapes,
                            colors = aperireListColors(),
                            content = {
                                Text(
                                    text = rule.canonicalName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = supportingText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { activeDialog = GroupAliasDialog.Edit(rule) }) {
                                        Icon(
                                            imageVector = AperireIcons.Edit,
                                            contentDescription = stringResource(R.string.bookshelf_alias_edit_title)
                                        )
                                    }
                                    IconButton(onClick = { activeDialog = GroupAliasDialog.Delete(rule) }) {
                                        Icon(
                                            imageVector = AperireIcons.Delete,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aperireAnimateItem(this)
                        )
                    }
                }
            }
        }
    }

    when (val dialog = activeDialog) {
        null -> Unit
        GroupAliasDialog.Add -> {
            GroupAliasEditorSheet(
                scope = selectedScope,
                books = booksProvider(),
                existingRules = rules,
                editingRule = null,
                onDismissRequest = { activeDialog = null },
                onConfirm = { rule ->
                    onAction(GroupAliasManagementAction.SaveRule(rule))
                    activeDialog = null
                }
            )
        }
        is GroupAliasDialog.Edit -> {
            GroupAliasEditorSheet(
                scope = dialog.rule.scope,
                books = booksProvider(),
                existingRules = rules,
                editingRule = dialog.rule,
                onDismissRequest = { activeDialog = null },
                onConfirm = { rule ->
                    onAction(GroupAliasManagementAction.SaveRule(rule))
                    activeDialog = null
                }
            )
        }
        is GroupAliasDialog.Delete -> {
            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_alias_delete_title),
                message = stringResource(R.string.bookshelf_alias_delete_confirm, dialog.rule.canonicalName),
                icon = AperireIcons.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(GroupAliasManagementAction.DeleteRule(dialog.rule.id))
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
    }
}

@Preview(name = "Group Alias Management Preview", showBackground = true)
@Composable
private fun GroupAliasManagementPreview() {
    AperireTheme {
        GroupAliasManagementContent(
            rules = listOf(
                GroupAliasRule(
                    id = "1",
                    scope = GroupAliasScope.Author,
                    canonicalName = "晓夏目",
                    aliases = listOf("暁なつめ", "Natsume Akatsuki")
                )
            ),
            ruleMatchCounts = mapOf("1" to 4),
            onAction = {}
        )
    }
}
