package com.dollchestra.aperire.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.system.DataScopeOptions
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

private enum class DataScopeField(
    val key: String,
    @get:StringRes val titleRes: Int,
    @get:StringRes val subtitleRes: Int,
    val icon: ImageVector,
    val isSelected: (DataScopeOptions) -> Boolean,
    val toggle: (DataScopeOptions, Boolean) -> DataScopeOptions,
) {
    ReadingProgress(
        key = "scope_progress",
        titleRes = R.string.accounts_sync_progress,
        subtitleRes = R.string.accounts_sync_progress_desc,
        icon = AperireIcons.QueryStats,
        isSelected = { it.readingProgress },
        toggle = { scope, checked -> scope.copy(readingProgress = checked) },
    ),
    Annotations(
        key = "scope_annotations",
        titleRes = R.string.accounts_sync_annotations,
        subtitleRes = R.string.accounts_sync_annotations_desc,
        icon = AperireIcons.Bookmark,
        isSelected = { it.annotations },
        toggle = { scope, checked -> scope.copy(annotations = checked) },
    ),
    Categories(
        key = "scope_categories",
        titleRes = R.string.accounts_sync_categories,
        subtitleRes = R.string.accounts_sync_categories_desc,
        icon = AperireIcons.Category,
        isSelected = { it.categories },
        toggle = { scope, checked -> scope.copy(categories = checked) },
    ),
    ReadingHistory(
        key = "scope_history",
        titleRes = R.string.accounts_sync_history,
        subtitleRes = R.string.accounts_sync_history_desc,
        icon = AperireIcons.History,
        isSelected = { it.readingHistory },
        toggle = { scope, checked -> scope.copy(readingHistory = checked) },
    ),
    Covers(
        key = "scope_covers",
        titleRes = R.string.accounts_sync_covers,
        subtitleRes = R.string.accounts_sync_covers_desc,
        icon = AperireIcons.Image,
        isSelected = { it.includeCovers },
        toggle = { scope, checked -> scope.copy(includeCovers = checked) },
    ),
    Settings(
        key = "scope_settings",
        titleRes = R.string.accounts_sync_settings,
        subtitleRes = R.string.accounts_sync_settings_desc,
        icon = AperireIcons.Tune,
        isSelected = { it.settings },
        toggle = { scope, checked -> scope.copy(settings = checked) },
    ),
}

@Composable
fun DataScopeBottomSheet(
    scope: DataScopeOptions,
    onScopeChange: (DataScopeOptions) -> Unit,
    onDismissRequest: () -> Unit,
    title: String = stringResource(R.string.backup_scope_title),
    subtitle: String? = null,
    footnote: String? = null,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    isBusy: Boolean = false
) = AperireSettingsStyle {
    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        dismissible = !isBusy,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                TextButton(
                    onClick = {
                        if (scope.isAllSelected) {
                            onScopeChange(DataScopeOptions.NONE)
                        } else {
                            onScopeChange(DataScopeOptions.ALL)
                        }
                    },
                    enabled = !isBusy
                ) {
                    Text(
                        text = stringResource(
                            if (scope.isAllSelected) {
                                R.string.backup_scope_deselect_all
                            } else {
                                R.string.backup_scope_select_all
                            }
                        )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                    DataScopeField.entries.forEach { field ->
                        item(key = field.key) {
                            AperireSwitchItem(
                                title = stringResource(field.titleRes),
                                subtitle = stringResource(field.subtitleRes),
                                icon = field.icon,
                                checked = field.isSelected(scope),
                                enabled = !isBusy,
                                onCheckedChange = { checked -> onScopeChange(field.toggle(scope, checked)) }
                            )
                        }
                    }
                }
            }

            if (!footnote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            if (onConfirm != null && confirmText != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onConfirm,
                    enabled = !isBusy && scope.hasAnySelected,
                    shape = PillShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isBusy) {
                        BusyButtonIndicator(size = 16.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(text = confirmText)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun formatDataScopeSummary(scope: DataScopeOptions): String {
    if (scope.isAllSelected) return stringResource(R.string.backup_scope_summary_all)
    if (!scope.hasAnySelected) return stringResource(R.string.backup_scope_summary_none)
    val labels = DataScopeField.entries
        .filter { it.isSelected(scope) }
        .map { stringResource(it.titleRes) }
    return labels.joinToString(separator = stringResource(R.string.backup_scope_summary_separator))
}

@Preview(name = "Data Scope Bottom Sheet Preview", showBackground = true)
@Composable
private fun DataScopeBottomSheetPreview() {
    AperireTheme {
        DataScopeBottomSheet(
            scope = DataScopeOptions.ALL,
            onScopeChange = {},
            onDismissRequest = {},
            confirmText = stringResource(R.string.data_backup_action_export),
            onConfirm = {}
        )
    }
}
