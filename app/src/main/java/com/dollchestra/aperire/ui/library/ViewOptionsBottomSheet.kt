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
import com.dollchestra.aperire.domain.library.BookshelfRoamArrangement
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.sanitizeSubGroupBy
import com.dollchestra.aperire.ui.components.descRes
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.SortOptionsSection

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
    roamArrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
    onViewModeChange: (BookshelfViewMode) -> Unit,
    onRoamArrangementChange: (BookshelfRoamArrangement) -> Unit = {},
    onShuffleRoam: (() -> Unit)? = null,
    onGroupByChange: (BookshelfGroupBy) -> Unit,
    onSubGroupByChange: (BookshelfGroupBy) -> Unit = {},
    onSubGroupStyleChange: (BookshelfSubGroupStyle) -> Unit = {},
    onSortByChange: (BookshelfSortBy) -> Unit,
    onSortOrderChange: (BookshelfSortOrder) -> Unit,
    onRememberCategoryViewChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val effectiveSubGroupBy = sanitizeSubGroupBy(groupBy, subGroupBy)
    val subGroupOptions = groupBy.availableSubGroups()
    val isRoamMode = viewMode == BookshelfViewMode.Roam

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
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
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(14.dp))

            SegmentedGroup(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                expandableItem(key = "group_by", visible = !isRoamMode) {
                    GroupByDropdownItem(
                        title = stringResource(R.string.bookshelf_group_by_title),
                        selectedValue = groupBy,
                        options = BookshelfGroupBy.entries,
                        onSelect = onGroupByChange,
                    )
                }

                expandableItem(key = "sub_group_by", visible = !isRoamMode && subGroupOptions.isNotEmpty()) {
                    GroupByDropdownItem(
                        title = stringResource(R.string.bookshelf_subgroup_by_title),
                        selectedValue = effectiveSubGroupBy,
                        options = subGroupOptions,
                        onSelect = onSubGroupByChange,
                    )
                }

                expandableItem(
                    key = "sub_group_style",
                    visible = !isRoamMode && effectiveSubGroupBy != BookshelfGroupBy.None,
                ) {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.bookshelf_subgroup_style_title),
                        selectedValue = subGroupStyle,
                        options = BookshelfSubGroupStyle.entries,
                        onOptionSelected = onSubGroupStyleChange,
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

                expandableItem(key = "roam_arrangement", visible = isRoamMode) {
                    SegmentedDropdownItem(
                        title = stringResource(R.string.bookshelf_roam_arrangement),
                        subtitle = stringResource(roamArrangement.descRes),
                        selectedValue = roamArrangement,
                        options = BookshelfRoamArrangement.entries,
                        onOptionSelected = onRoamArrangementChange,
                        icon = AperireIcons.Style,
                        labelProvider = { stringResource(it.labelRes) },
                        modifier = Modifier.heightIn(min = 68.dp),
                    )
                }

                expandableItem(key = "roam_shuffle", visible = isRoamMode && onShuffleRoam != null) {
                    SegmentedNavigationItem(
                        title = stringResource(R.string.bookshelf_roam_shuffle),
                        subtitle = stringResource(R.string.bookshelf_roam_hint),
                        icon = AperireIcons.Shuffle,
                        trailingIcon = null,
                        onClick = {
                            onShuffleRoam?.invoke()
                            onDismissRequest()
                        },
                    )
                }

                item(key = "remember_per_category") {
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
            }

            if (!isRoamMode) {
                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.bookshelf_sort_sheet_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 10.dp),
                )

                val isAscending = sortOrder == BookshelfSortOrder.Ascending
                val nextOrder = if (isAscending) BookshelfSortOrder.Descending else BookshelfSortOrder.Ascending

                SortOptionsSection(
                    isAscending = isAscending,
                    onToggleOrder = { onSortOrderChange(nextOrder) },
                    selectedSortBy = sortBy,
                    sortByOptions = BookshelfSortBy.entries,
                    onSortByChange = onSortByChange,
                    sortByLabel = { stringResource(it.labelRes) },
                    orderLabel = stringResource(sortOrder.labelRes),
                    groupContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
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
