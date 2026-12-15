package com.dollchestra.aperire.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.FilterRole
import com.dollchestra.aperire.domain.library.BookshelfReadingStatusFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchScope
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestion
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import com.dollchestra.aperire.domain.library.HistoryDurationFilter
import com.dollchestra.aperire.domain.library.HistoryMilestoneFilter
import com.dollchestra.aperire.domain.library.ReadingTimeOfDay
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.components.searchFilterLabelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireInputChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireMenuFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireNumberTicker
import com.dollchestra.aperire.ui.designsystem.kit.AperireSuggestionChip
import com.dollchestra.aperire.ui.designsystem.kit.PopoverAlignment
import com.dollchestra.aperire.ui.designsystem.kit.PopoverDirection
import com.dollchestra.aperire.ui.designsystem.kit.rememberPressStateIndication
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.discover.ActiveFilterChipSummary
import com.dollchestra.aperire.ui.discover.DiscoverSortMenuChip
import com.dollchestra.aperire.ui.discover.DiscoverUiState
import com.dollchestra.aperire.ui.discover.showsInBar
import com.dollchestra.aperire.ui.history.HistoryLocatorState
import com.dollchestra.aperire.ui.library.BookshelfSearchBarState
import com.dollchestra.aperire.ui.settings.SettingsSearchGroup

private const val BADGE_SCALE = 0.85f
private const val DIVIDER_ALPHA = 0.6f
private val BADGE_HORIZONTAL_PADDING = 8.dp
private val BADGE_VERTICAL_PADDING = 3.dp
private val ENTITY_CHIP_MAX_WIDTH = 160.dp
private val HISTORY_CHIP_MAX_WIDTH = 140.dp
private val DISCOVER_SUMMARY_CHIP_MAX_WIDTH = 156.dp
private val DIVIDER_WIDTH = 1.dp
private val DIVIDER_HEIGHT = 16.dp
private val TRAILING_ACTION_BUTTON_SIZE = 32.dp
private val TRAILING_ACTION_ICON_SIZE = 18.dp

@Immutable
data class DockSearchInputState(
    val query: String = "",
    val placeholder: String = "",
    val isEnabled: Boolean = true,
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onQueryChange: (String) -> Unit = {},
    val onSubmit: () -> Unit = {},
)

@Immutable
data class BookshelfDockSearchCallbacks(
    val onSelectScope: (BookshelfSearchScope?) -> Unit = {},
    val onAddEntity: (BookshelfSearchEntityFilter) -> Unit = {},
    val onRemoveEntity: (BookshelfSearchEntityFilter) -> Unit = {},
    val onSelectReadingStatus: (BookshelfReadingStatusFilter?) -> Unit = {},
    val onSelectFormat: (BookFormat?) -> Unit = {},
    val onSelectOrigin: (BookImportOrigin?) -> Unit = {},
    val onSelectHistory: (String) -> Unit = {},
    val onRemoveHistory: (String) -> Unit = {},
)

@Composable
internal fun RowScope.BookshelfSearchTrailingContent(
    isActive: Boolean,
    searchBarState: BookshelfSearchBarState,
) {
    val matchCountContentDesc = pluralStringResource(
        R.plurals.search_results_count,
        searchBarState.matchedCount,
        searchBarState.matchedCount,
    )
    DockSearchCountBadge(
        visible = isActive && searchBarState.isFiltering,
        count = searchBarState.matchedCount,
        contentDescription = matchCountContentDesc,
    )
}

@Composable
internal fun RowScope.BookshelfSearchAccessoryContent(
    searchBarState: BookshelfSearchBarState,
    callbacks: BookshelfDockSearchCallbacks,
) {
    val queryBlank = searchBarState.query.isBlank()
    val activeScope = searchBarState.filter.scope
    val lockedEntities = searchBarState.filter.entities
    val facets = searchBarState.availableFacets
    val showTypedSuggestions = !queryBlank && searchBarState.suggestions.isNotEmpty()
    val showBrowseSuggestions = queryBlank && activeScope != null && searchBarState.suggestions.isNotEmpty()
    val showHistory = queryBlank && searchBarState.recentQueries.isNotEmpty()
    val removeEntityLabel = stringResource(R.string.search_remove_entity)
    val onSelectSuggestion: (BookshelfSearchSuggestion) -> Unit = { suggestion ->
        callbacks.onAddEntity(BookshelfSearchEntityFilter(suggestion.kind, suggestion.value))
    }

    if (lockedEntities.isNotEmpty()) {
        lockedEntities.forEach { entity ->
            AperireInputChip(
                label = entity.value,
                selected = true,
                leadingIcon = entity.kind.chipIcon(),
                surfaceStyle = AperireChipSurfaceStyle.Floating,
                maxLabelWidth = ENTITY_CHIP_MAX_WIDTH,
                onClick = {},
                onRemove = { callbacks.onRemoveEntity(entity) },
                removeContentDescription = removeEntityLabel,
            )
        }
        DockSearchStripDivider()
    }

    if (showTypedSuggestions) {
        searchBarState.suggestions.forEach { suggestion ->
            DockSearchSuggestionChip(
                suggestion = suggestion,
                onClick = { onSelectSuggestion(suggestion) },
            )
        }
        DockSearchStripDivider()
    }

    DockSearchFacetMenuChip(
        placeholderLabel = stringResource(R.string.search_filter_scope),
        selectedValue = activeScope,
        availableOptions = facets.scopes,
        minOptionsToShow = 1,
        optionLabel = { stringResource(it.labelRes) },
        onSelect = callbacks.onSelectScope,
    )

    if (showBrowseSuggestions) {
        DockSearchStripDivider()
        searchBarState.suggestions.forEach { suggestion ->
            DockSearchSuggestionChip(
                suggestion = suggestion,
                onClick = { onSelectSuggestion(suggestion) },
            )
        }
        DockSearchStripDivider()
    }

    DockSearchFacetMenuChip(
        placeholderLabel = stringResource(R.string.search_filter_status),
        selectedValue = searchBarState.filter.readingStatus,
        availableOptions = facets.readingStatuses,
        optionLabel = { stringResource(it.labelRes) },
        onSelect = callbacks.onSelectReadingStatus,
    )

    DockSearchFacetMenuChip(
        placeholderLabel = stringResource(R.string.search_filter_format),
        selectedValue = searchBarState.filter.format,
        availableOptions = facets.formats,
        optionLabel = { it.displayName },
        onSelect = callbacks.onSelectFormat,
    )

    DockSearchFacetMenuChip(
        placeholderLabel = stringResource(R.string.search_filter_origin),
        selectedValue = searchBarState.filter.origin,
        availableOptions = facets.origins,
        optionLabel = { stringResource(it.searchFilterLabelRes) },
        onSelect = callbacks.onSelectOrigin,
    )

    if (showHistory) {
        DockSearchStripDivider()
        val removeHistoryLabel = stringResource(R.string.search_remove_history)
        searchBarState.recentQueries.forEach { historyQuery ->
            AperireInputChip(
                label = historyQuery,
                leadingIcon = AperireIcons.History,
                surfaceStyle = AperireChipSurfaceStyle.Floating,
                maxLabelWidth = HISTORY_CHIP_MAX_WIDTH,
                onClick = { callbacks.onSelectHistory(historyQuery) },
                onRemove = { callbacks.onRemoveHistory(historyQuery) },
                removeContentDescription = removeHistoryLabel,
            )
        }
    }
}

@Composable
internal fun RowScope.HistorySearchTrailingContent(
    isActive: Boolean,
    locatorState: HistoryLocatorState,
    onStepMatch: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val total = locatorState.matches.size
    val hasMatches = total > 0

    AnimatedVisibility(
        visible = isActive && locatorState.isActive,
        enter = fadeIn(MotionTokens.SnappyNoBounceFloat) +
            scaleIn(initialScale = BADGE_SCALE, animationSpec = MotionTokens.SnappyToggleFloat),
        exit = fadeOut(MotionTokens.SnappyNoBounceFloat) +
            scaleOut(targetScale = BADGE_SCALE, animationSpec = MotionTokens.SnappyNoBounceFloat),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val counterText = if (hasMatches) {
                stringResource(R.string.history_locator_match_position, locatorState.currentMatchIndex + 1, total)
            } else {
                stringResource(R.string.history_locator_no_match)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .background(
                        if (hasMatches) colors.secondaryContainer else colors.surfaceContainerHigh,
                        PillShape,
                    )
                    .padding(horizontal = BADGE_HORIZONTAL_PADDING, vertical = BADGE_VERTICAL_PADDING),
            ) {
                Text(
                    text = counterText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasMatches) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            DockTrailingIconButton(
                icon = AperireIcons.KeyboardArrowUp,
                contentDescription = stringResource(R.string.history_locator_prev_match),
                enabled = hasMatches,
                onClick = { onStepMatch(-1) },
            )
            DockTrailingIconButton(
                icon = AperireIcons.KeyboardArrowDown,
                contentDescription = stringResource(R.string.history_locator_next_match),
                enabled = hasMatches,
                onClick = { onStepMatch(1) },
            )
        }
    }
}

@Composable
internal fun RowScope.HistorySearchAccessoryContent(
    locatorState: HistoryLocatorState,
    onSelectTimeOfDay: (ReadingTimeOfDay?) -> Unit,
    onSelectMilestone: (HistoryMilestoneFilter?) -> Unit,
    onSelectMinDuration: (HistoryDurationFilter?) -> Unit,
    onOpenCalendar: () -> Unit,
    onClearLocator: () -> Unit,
) {
    DockSearchMenuFilterChip(
        placeholderLabel = stringResource(R.string.history_locator_filter_time),
        selectedValue = locatorState.criteria.timeOfDay,
        options = ReadingTimeOfDay.entries,
        optionLabel = { stringResource(it.locatorLabelRes) },
        onSelect = onSelectTimeOfDay,
    )

    DockSearchMenuFilterChip(
        placeholderLabel = stringResource(R.string.history_locator_filter_milestone),
        selectedValue = locatorState.criteria.milestone,
        options = HistoryMilestoneFilter.entries,
        optionLabel = { stringResource(it.locatorLabelRes) },
        onSelect = onSelectMilestone,
    )

    DockSearchMenuFilterChip(
        placeholderLabel = stringResource(R.string.history_locator_filter_duration),
        selectedValue = locatorState.criteria.minDuration,
        options = HistoryDurationFilter.entries,
        optionLabel = { stringResource(it.locatorLabelRes) },
        onSelect = onSelectMinDuration,
    )

    DockSearchStripDivider()

    AperireSuggestionChip(
        label = stringResource(R.string.history_locator_calendar_chip),
        leadingIcon = AperireIcons.CalendarMonth,
        surfaceStyle = AperireChipSurfaceStyle.Floating,
        onClick = onOpenCalendar,
    )

    if (locatorState.isActive) {
        AperireSuggestionChip(
            label = stringResource(R.string.search_clear_filters),
            leadingIcon = AperireIcons.FilterAltOff,
            surfaceStyle = AperireChipSurfaceStyle.Floating,
            onClick = onClearLocator,
        )
    }
}

@Composable
internal fun RowScope.DiscoverSearchTrailingContent(
    isActive: Boolean,
    discoverState: DiscoverUiState,
    onClearQuery: () -> Unit,
    onSubmitSearch: () -> Unit,
) {
    if (!isActive) return
    val colors = MaterialTheme.colorScheme
    if (discoverState.searchQuery.isNotEmpty()) {
        DockTrailingIconButton(
            icon = AperireIcons.Close,
            contentDescription = stringResource(R.string.discover_filter_clear),
            enabled = true,
            onClick = onClearQuery,
        )
    }
    if (discoverState.isLoading) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            color = colors.primary,
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .size(18.dp),
        )
    } else {
        DockTrailingIconButton(
            icon = AperireIcons.Search,
            contentDescription = stringResource(R.string.discover_search),
            enabled = true,
            tintPrimary = true,
            onClick = onSubmitSearch,
        )
    }
}

@Composable
internal fun RowScope.DiscoverSearchAccessoryContent(
    discoverState: DiscoverUiState,
    onSelectSort: (key: String, value: String) -> Unit,
    onOpenFilterSheet: (initialFieldKey: String?) -> Unit,
    onRemoveFilterChip: (ActiveFilterChipSummary) -> Unit,
    onResetFilters: () -> Unit,
) {
    val specs = discoverState.activeFilterSpecs
    val barSortSpecs = remember(specs) {
        specs.filterIsInstance<FilterFieldSpec.Select>()
            .filter { it.role == FilterRole.Sort && it.showsInBar() }
    }
    val barFilterSelects = remember(specs) {
        specs.filterIsInstance<FilterFieldSpec.Select>()
            .filter { it.role != FilterRole.Sort && it.showsInBar() }
    }
    val summaries = discoverState.activeFilterSummaries
    val activeFilterCount = discoverState.activeFilterCount

    barSortSpecs.forEach { sortSpec ->
        val currentVal = discoverState.activeFilterValues.select[sortSpec.key] ?: sortSpec.defaultValue
        DiscoverSortMenuChip(
            spec = sortSpec,
            currentValue = currentVal,
            onSelect = { chosen -> onSelectSort(sortSpec.key, chosen) },
            surfaceStyle = AperireChipSurfaceStyle.Floating,
            menuDirection = PopoverDirection.Above,
            menuFocusable = false,
        )
    }

    if (discoverState.hasSheetFilters) {
        AperireFilterChip(
            label = if (activeFilterCount > 0) {
                stringResource(R.string.discover_filters_active_count, activeFilterCount)
            } else {
                stringResource(R.string.discover_filters)
            },
            selected = activeFilterCount > 0,
            onClick = { onOpenFilterSheet(null) },
            leadingIcon = AperireIcons.FilterAlt,
            showSelectedCheck = false,
            surfaceStyle = AperireChipSurfaceStyle.Floating,
            tone = AperireChipTone.Primary,
        )
    }

    barFilterSelects.forEach { selectSpec ->
        val currentVal = discoverState.activeFilterValues.select[selectSpec.key] ?: selectSpec.defaultValue
        val isNonDefault = currentVal != selectSpec.defaultValue
        val currentOption = selectSpec.options.firstOrNull { it.value == currentVal }
        val defaultOption = selectSpec.options.firstOrNull { it.value == selectSpec.defaultValue }
        val nonDefaultOptions = remember(selectSpec) {
            selectSpec.options.filter { it.value != selectSpec.defaultValue }
        }
        AperireMenuFilterChip(
            placeholderLabel = defaultOption?.label ?: selectSpec.label,
            selectedValue = if (isNonDefault) currentOption else null,
            options = nonDefaultOptions,
            optionLabel = { it.label },
            allOptionLabel = defaultOption?.label ?: stringResource(R.string.discover_filters_all),
            onSelect = { chosen -> onSelectSort(selectSpec.key, chosen?.value ?: selectSpec.defaultValue) },
            surfaceStyle = AperireChipSurfaceStyle.Floating,
            tone = AperireChipTone.Primary,
            menuDirection = PopoverDirection.Above,
            menuAlignment = PopoverAlignment.Start,
            menuFocusable = false,
        )
    }

    if (summaries.isNotEmpty()) {
        DockSearchStripDivider()
        summaries.forEach { summary ->
            val chipLabel = if (summary.isExcluded) {
                stringResource(R.string.discover_filter_exclude_prefix, summary.label)
            } else {
                summary.label
            }
            AperireInputChip(
                label = chipLabel,
                selected = true,
                leadingIcon = if (summary.isExcluded) AperireIcons.Block else null,
                surfaceStyle = AperireChipSurfaceStyle.Floating,
                maxLabelWidth = DISCOVER_SUMMARY_CHIP_MAX_WIDTH,
                onClick = { onOpenFilterSheet(summary.fieldKey) },
                onRemove = { onRemoveFilterChip(summary) },
                removeContentDescription = stringResource(R.string.discover_filter_remove, chipLabel),
            )
        }
        if (summaries.size >= 2) {
            AperireSuggestionChip(
                label = stringResource(R.string.discover_filters_reset),
                leadingIcon = AperireIcons.RestartAlt,
                surfaceStyle = AperireChipSurfaceStyle.Floating,
                onClick = onResetFilters,
            )
        }
    }
}

@Composable
internal fun RowScope.SettingsSearchTrailingContent(
    isActive: Boolean,
    query: String,
    hasGroupFilter: Boolean,
    matchedCount: Int,
    onClearQuery: () -> Unit,
) {
    val isFiltering = query.isNotBlank() || hasGroupFilter
    val matchCountDesc = pluralStringResource(
        R.plurals.search_results_count,
        matchedCount,
        matchedCount,
    )
    if (isActive && query.isNotEmpty()) {
        DockTrailingIconButton(
            icon = AperireIcons.Close,
            contentDescription = stringResource(R.string.discover_filter_clear),
            enabled = true,
            onClick = onClearQuery,
        )
    }
    DockSearchCountBadge(
        visible = isActive && isFiltering,
        count = matchedCount,
        contentDescription = matchCountDesc,
    )
}

@Composable
internal fun RowScope.SettingsSearchAccessoryContent(
    selectedGroup: SettingsSearchGroup?,
    onSelectGroup: (SettingsSearchGroup?) -> Unit,
) {
    SettingsSearchGroup.entries.forEach { group ->
        val isSelected = selectedGroup == group
        AperireFilterChip(
            label = stringResource(group.labelRes),
            selected = isSelected,
            leadingIcon = group.icon,
            showSelectedCheck = false,
            surfaceStyle = AperireChipSurfaceStyle.Floating,
            tone = AperireChipTone.Primary,
            onClick = { onSelectGroup(if (isSelected) null else group) },
        )
    }
}

@Composable
private fun DockSearchCountBadge(
    visible: Boolean,
    count: Int,
    contentDescription: String,
) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MotionTokens.SnappyNoBounceFloat) +
            scaleIn(initialScale = BADGE_SCALE, animationSpec = MotionTokens.SnappyToggleFloat),
        exit = fadeOut(MotionTokens.SnappyNoBounceFloat) +
            scaleOut(targetScale = BADGE_SCALE, animationSpec = MotionTokens.SnappyNoBounceFloat),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .background(colors.surfaceContainerHigh, PillShape)
                .padding(horizontal = BADGE_HORIZONTAL_PADDING, vertical = BADGE_VERTICAL_PADDING)
                .semantics { this.contentDescription = contentDescription },
        ) {
            AperireNumberTicker(
                value = count,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant,
                label = "dock_search_count_ticker",
            )
        }
    }
}

@Composable
private fun DockTrailingIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tintPrimary: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val tint = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.35f)
        tintPrimary -> colors.primary
        else -> colors.onSurfaceVariant
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(TRAILING_ACTION_BUTTON_SIZE)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = rememberPressStateIndication(color = tint, shape = CircleShape),
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(TRAILING_ACTION_ICON_SIZE),
        )
    }
}

@Composable
private fun <T> DockSearchFacetMenuChip(
    placeholderLabel: String,
    selectedValue: T?,
    availableOptions: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
    minOptionsToShow: Int = 2,
) {
    if (availableOptions.size < minOptionsToShow && selectedValue == null) return
    DockSearchMenuFilterChip(
        placeholderLabel = placeholderLabel,
        selectedValue = selectedValue,
        options = mergeActiveOption(availableOptions, selectedValue),
        optionLabel = optionLabel,
        onSelect = onSelect,
    )
}

@Composable
private fun <T> DockSearchMenuFilterChip(
    placeholderLabel: String,
    selectedValue: T?,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
) {
    AperireMenuFilterChip(
        placeholderLabel = placeholderLabel,
        selectedValue = selectedValue,
        options = options,
        optionLabel = optionLabel,
        onSelect = onSelect,
        surfaceStyle = AperireChipSurfaceStyle.Floating,
        menuDirection = PopoverDirection.Above,
        menuAlignment = PopoverAlignment.Start,
        menuFocusable = false,
    )
}

@Composable
private fun DockSearchSuggestionChip(
    suggestion: BookshelfSearchSuggestion,
    onClick: () -> Unit,
) {
    AperireSuggestionChip(
        label = suggestion.value,
        leadingIcon = suggestion.kind.chipIcon(),
        surfaceStyle = AperireChipSurfaceStyle.Floating,
        maxLabelWidth = ENTITY_CHIP_MAX_WIDTH,
        onClick = onClick,
    )
}

@Composable
private fun DockSearchStripDivider() {
    Box(
        modifier = Modifier
            .width(DIVIDER_WIDTH)
            .height(DIVIDER_HEIGHT)
            .background(
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
                CircleShape,
            ),
    )
}

private fun <T> mergeActiveOption(
    options: List<T>,
    active: T?,
): List<T> = if (active == null || active in options) options else options + active

private fun BookshelfSearchSuggestionKind.chipIcon(): ImageVector = when (this) {
    BookshelfSearchSuggestionKind.Author -> AperireIcons.Person
    BookshelfSearchSuggestionKind.Illustrator -> AperireIcons.Brush
    BookshelfSearchSuggestionKind.Series -> AperireIcons.LibraryBooks
    BookshelfSearchSuggestionKind.Subject -> AperireIcons.Tag
}

@get:StringRes
private val ReadingTimeOfDay.locatorLabelRes: Int
    get() = when (this) {
        ReadingTimeOfDay.Dawn -> R.string.history_locator_time_dawn
        ReadingTimeOfDay.Day -> R.string.history_locator_time_day
        ReadingTimeOfDay.Dusk -> R.string.history_locator_time_dusk
        ReadingTimeOfDay.Night -> R.string.history_locator_time_night
    }

@get:StringRes
private val HistoryMilestoneFilter.locatorLabelRes: Int
    get() = when (this) {
        HistoryMilestoneFilter.AnyMilestone -> R.string.history_locator_milestone_any
        HistoryMilestoneFilter.Completed -> R.string.history_milestone_completed
        HistoryMilestoneFilter.DeepImmersion -> R.string.history_milestone_deep_immersion
        HistoryMilestoneFilter.FirstOpen -> R.string.history_milestone_first_open
    }

@get:StringRes
private val HistoryDurationFilter.locatorLabelRes: Int
    get() = when (this) {
        HistoryDurationFilter.Minutes15 -> R.string.history_locator_duration_15m
        HistoryDurationFilter.Minutes45 -> R.string.history_locator_duration_45m
        HistoryDurationFilter.Minutes90 -> R.string.history_locator_duration_90m
    }
