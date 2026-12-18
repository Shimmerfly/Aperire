package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SortOptionsSection
import com.dollchestra.aperire.ui.designsystem.kit.SortOrderOption

private const val VIEW_OPTIONS_SHEET_MAX_HEIGHT_FRACTION = 0.75f

@Composable
fun ViewOptionsBottomSheet(
    viewMode: BookshelfViewMode,
    groupBy: BookshelfGroupBy,
    subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    rememberCategoryView: Boolean,
    currentCategoryLabel: String,
    onViewModeChange: (BookshelfViewMode) -> Unit,
    onGroupByChange: (BookshelfGroupBy) -> Unit,
    onSubGroupByChange: (BookshelfGroupBy) -> Unit = {},
    onSubGroupStyleChange: (BookshelfSubGroupStyle) -> Unit = {},
    onSortByChange: (BookshelfSortBy) -> Unit,
    onSortOrderChange: (BookshelfSortOrder) -> Unit,
    onReshuffleRandom: () -> Unit = {},
    onRememberCategoryViewChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val effectiveSubGroupBy = sanitizeSubGroupBy(groupBy, subGroupBy)
    val subGroupOptions = groupBy.availableSubGroups()
    val isRoamMode = viewMode == BookshelfViewMode.Roam

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        maxHeightFraction = VIEW_OPTIONS_SHEET_MAX_HEIGHT_FRACTION,
    ) {
        ButtonGroup(
            items = BookshelfViewMode.entries,
            selectedItem = viewMode,
            onItemSelected = onViewModeChange,
            variant = ButtonGroupVariant.Connected,
            itemLabel = { stringResource(it.labelRes) },
            itemIcon = { mode ->
                when (mode) {
                    BookshelfViewMode.Grid -> AperireIcons.GridView
                    BookshelfViewMode.List -> AperireIcons.ViewList
                    BookshelfViewMode.Roam -> AperireIcons.Style
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 14.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            SegmentedGroup(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                item(key = "group_by") {
                    GroupByDropdownItem(
                        title = stringResource(R.string.bookshelf_group_by_title),
                        selectedValue = groupBy,
                        options = BookshelfGroupBy.entries,
                        onSelect = onGroupByChange,
                    )
                }

                expandableItem(key = "sub_group_by", visible = subGroupOptions.isNotEmpty()) {
                    GroupByDropdownItem(
                        title = stringResource(R.string.bookshelf_subgroup_by_title),
                        selectedValue = effectiveSubGroupBy,
                        options = subGroupOptions,
                        onSelect = onSubGroupByChange,
                    )
                }

                expandableItem(
                    key = "sub_group_style",
                    visible = effectiveSubGroupBy != BookshelfGroupBy.None,
                ) {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.bookshelf_subgroup_style_title),
                        selectedValue = subGroupStyle,
                        options = BookshelfSubGroupStyle.entries,
                        onOptionSelected = onSubGroupStyleChange,
                        enabled = !isRoamMode,
                        icon = subGroupStyleIcon(subGroupStyle),
                        labelProvider = { stringResource(it.labelRes) },
                        itemLeadingContent = { option ->
                            Icon(
                                imageVector = subGroupStyleIcon(option),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 68.dp),
                    )
                }

                item(key = "remember_per_category") {
                    RememberPerCategoryItem(
                        rememberCategoryView = rememberCategoryView,
                        currentCategoryLabel = currentCategoryLabel,
                        onRememberCategoryViewChange = onRememberCategoryViewChange,
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = stringResource(R.string.bookshelf_sort_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp),
            )

            SortOptionsSection(
                selectedOrder = sortOrder.toSortOrderOption(),
                onSelectOrder = { option -> onSortOrderChange(option.toBookshelfSortOrder()) },
                onReshuffle = onReshuffleRandom,
                selectedSortBy = sortBy,
                sortByOptions = BookshelfSortBy.entries,
                onSortByChange = onSortByChange,
                sortByLabel = { stringResource(it.labelRes) },
                groupContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            )
        }
    }
}

private fun BookshelfSortOrder.toSortOrderOption(): SortOrderOption = when (this) {
    BookshelfSortOrder.Descending -> SortOrderOption.Descending
    BookshelfSortOrder.Ascending -> SortOrderOption.Ascending
    BookshelfSortOrder.Random -> SortOrderOption.Random
}

private fun SortOrderOption.toBookshelfSortOrder(): BookshelfSortOrder = when (this) {
    SortOrderOption.Descending -> BookshelfSortOrder.Descending
    SortOrderOption.Ascending -> BookshelfSortOrder.Ascending
    SortOrderOption.Random -> BookshelfSortOrder.Random
}

@Composable
private fun RememberPerCategoryItem(
    rememberCategoryView: Boolean,
    currentCategoryLabel: String,
    onRememberCategoryViewChange: (Boolean) -> Unit,
) {
    SegmentedSwitchItem(
        title = stringResource(R.string.bookshelf_view_options_remember_per_category),
        subtitle = if (rememberCategoryView) {
            stringResource(
                R.string.bookshelf_view_options_remember_per_category_active,
                currentCategoryLabel,
            )
        } else {
            stringResource(R.string.bookshelf_view_options_remember_per_category_desc)
        },
        icon = AperireIcons.Tune,
        checked = rememberCategoryView,
        onCheckedChange = onRememberCategoryViewChange,
    )
}

@Composable
private fun GroupByDropdownItem(
    title: String,
    selectedValue: BookshelfGroupBy,
    options: List<BookshelfGroupBy>,
    onSelect: (BookshelfGroupBy) -> Unit,
) {
    SegmentedDropdownItem(
        title = title,
        selectedValue = selectedValue,
        options = options,
        onOptionSelected = onSelect,
        icon = groupByIcon(selectedValue),
        labelProvider = { stringResource(it.labelRes) },
        itemLeadingContent = { option ->
            Icon(
                imageVector = groupByIcon(option),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        modifier = Modifier.heightIn(min = 68.dp),
    )
}

private fun groupByIcon(groupBy: BookshelfGroupBy): ImageVector = when (groupBy) {
    BookshelfGroupBy.None -> AperireIcons.ViewStream
    BookshelfGroupBy.Author -> AperireIcons.Person
    BookshelfGroupBy.Series -> AperireIcons.LibraryBooks
    BookshelfGroupBy.Directory -> AperireIcons.Folder
    BookshelfGroupBy.Origin -> AperireIcons.Cloud
}

private fun subGroupStyleIcon(style: BookshelfSubGroupStyle): ImageVector = when (style) {
    BookshelfSubGroupStyle.Section -> AperireIcons.ViewAgenda
    BookshelfSubGroupStyle.Folder -> AperireIcons.FolderCopy
}
