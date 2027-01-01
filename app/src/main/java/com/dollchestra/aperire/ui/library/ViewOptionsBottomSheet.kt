package com.dollchestra.aperire.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.dollchestra.aperire.ui.components.icon
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireDropdownItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireSettingsStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSortOptionsSection
import com.dollchestra.aperire.ui.designsystem.kit.AperireSortOrderOption

private const val VIEW_OPTIONS_SHEET_MAX_HEIGHT_FRACTION = 0.75f

@Suppress("LongParameterList")
@Composable
fun ViewOptionsBottomSheet(
    viewMode: BookshelfViewMode,
    groupBy: BookshelfGroupBy,
    sortBy: BookshelfSortBy,
    sortOrder: BookshelfSortOrder,
    rememberCategoryView: Boolean,
    currentCategoryLabel: String,
    onViewModeChange: (BookshelfViewMode) -> Unit,
    onGroupByChange: (BookshelfGroupBy) -> Unit,
    onSortByChange: (BookshelfSortBy) -> Unit,
    onSortOrderChange: (BookshelfSortOrder) -> Unit,
    onRememberCategoryViewChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    subGroupBy: BookshelfGroupBy = BookshelfGroupBy.None,
    subGroupStyle: BookshelfSubGroupStyle = BookshelfSubGroupStyle.Section,
    roamArrangement: BookshelfRoamArrangement = BookshelfRoamArrangement.PseudoRandom,
    onRoamArrangementChange: (BookshelfRoamArrangement) -> Unit = {},
    onSubGroupByChange: (BookshelfGroupBy) -> Unit = {},
    onSubGroupStyleChange: (BookshelfSubGroupStyle) -> Unit = {},
    onReshuffleRandom: () -> Unit = {},
) = AperireSettingsStyle {
    val effectiveSubGroupBy = sanitizeSubGroupBy(groupBy, subGroupBy)
    val subGroupOptions = groupBy.availableSubGroups()
    val isRoamMode = viewMode == BookshelfViewMode.Roam
    val isCoverHueRoam = isRoamMode && roamArrangement == BookshelfRoamArrangement.CoverHue

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        maxHeightFraction = VIEW_OPTIONS_SHEET_MAX_HEIGHT_FRACTION,
        modifier = modifier,
    ) {
        AperireButtonGroup(
            items = BookshelfViewMode.entries,
            selectedItem = viewMode,
            onSelectItem = onViewModeChange,
            variant = AperireButtonGroupVariant.Connected,
            itemLabel = { stringResource(it.labelRes) },
            itemIcon = { it.icon },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 14.dp),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            AperireListGroup(
                modifier = Modifier.fillMaxWidth(),
            ) {
                conditionalItem(key = "roam_arrangement", visible = isRoamMode) {
                    AperireDropdownItem(
                        title = stringResource(R.string.bookshelf_roam_arrangement),
                        subtitle = stringResource(roamArrangement.descRes),
                        selectedValue = roamArrangement,
                        options = BookshelfRoamArrangement.entries,
                        onSelectOption = onRoamArrangementChange,
                        icon = roamArrangement.icon,
                        labelProvider = { stringResource(it.labelRes) },
                        itemLeadingContent = { option ->
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 68.dp),
                    )
                }

                item(key = "group_by") {
                    GroupByDropdownItem(
                        title = stringResource(R.string.bookshelf_group_by_title),
                        selectedValue = groupBy,
                        options = BookshelfGroupBy.entries,
                        enabled = !isCoverHueRoam,
                        onSelect = onGroupByChange,
                    )
                }

                conditionalItem(key = "sub_group_by", visible = subGroupOptions.isNotEmpty() && !isCoverHueRoam) {
                    GroupByDropdownItem(
                        title = stringResource(R.string.bookshelf_subgroup_by_title),
                        selectedValue = effectiveSubGroupBy,
                        options = subGroupOptions,
                        onSelect = onSubGroupByChange,
                    )
                }

                conditionalItem(
                    key = "sub_group_style",
                    visible = effectiveSubGroupBy != BookshelfGroupBy.None && !isCoverHueRoam,
                ) {
                    AperireDropdownItem(
                        title = stringResource(R.string.bookshelf_subgroup_style_title),
                        selectedValue = subGroupStyle,
                        options = BookshelfSubGroupStyle.entries,
                        onSelectOption = onSubGroupStyleChange,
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

            Spacer(modifier = Modifier.height(AperireListSpacing.SettingsGroupGap))

            Text(
                text = stringResource(R.string.bookshelf_sort_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp),
            )

            AperireSortOptionsSection(
                selectedOrder = sortOrder.toSortOrderOption(),
                onSelectOrder = { option -> onSortOrderChange(option.toBookshelfSortOrder()) },
                onReshuffle = onReshuffleRandom,
                selectedSortBy = sortBy,
                sortByOptions = BookshelfSortBy.entries,
                onSortByChange = onSortByChange,
                sortByLabel = { stringResource(it.labelRes) },
            )
        }
    }
}

private fun BookshelfSortOrder.toSortOrderOption(): AperireSortOrderOption = when (this) {
    BookshelfSortOrder.Descending -> AperireSortOrderOption.Descending
    BookshelfSortOrder.Ascending -> AperireSortOrderOption.Ascending
    BookshelfSortOrder.Random -> AperireSortOrderOption.Random
}

private fun AperireSortOrderOption.toBookshelfSortOrder(): BookshelfSortOrder = when (this) {
    AperireSortOrderOption.Descending -> BookshelfSortOrder.Descending
    AperireSortOrderOption.Ascending -> BookshelfSortOrder.Ascending
    AperireSortOrderOption.Random -> BookshelfSortOrder.Random
}

@Composable
private fun RememberPerCategoryItem(
    rememberCategoryView: Boolean,
    currentCategoryLabel: String,
    onRememberCategoryViewChange: (Boolean) -> Unit,
) {
    AperireSwitchItem(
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
    enabled: Boolean = true,
) {
    AperireDropdownItem(
        title = title,
        selectedValue = selectedValue,
        options = options,
        onSelectOption = onSelect,
        enabled = enabled,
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
    BookshelfGroupBy.Subject -> AperireIcons.Tag
    BookshelfGroupBy.Directory -> AperireIcons.Folder
    BookshelfGroupBy.Origin -> AperireIcons.Cloud
}

private fun subGroupStyleIcon(style: BookshelfSubGroupStyle): ImageVector = when (style) {
    BookshelfSubGroupStyle.Section -> AperireIcons.ViewAgenda
    BookshelfSubGroupStyle.Folder -> AperireIcons.FolderCopy
}
