package com.dollchestra.aperire.ui.discover

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.domain.extension.DateRangeFilterValue
import com.dollchestra.aperire.domain.extension.FilterFieldSpec
import com.dollchestra.aperire.domain.extension.FilterGroupSpec
import com.dollchestra.aperire.domain.extension.FilterOption
import com.dollchestra.aperire.domain.extension.FilterOptionGroup
import com.dollchestra.aperire.domain.extension.FilterValueMap
import com.dollchestra.aperire.domain.extension.RangeFilterValue
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireNumberTicker
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedNavigationItem
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedSwitchItem
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private const val REMOTE_SEARCH_DEBOUNCE_MS = 250L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverFilterSheet(
    visible: Boolean,
    specs: List<FilterFieldSpec>,
    groups: List<FilterGroupSpec>,
    currentValues: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState>,
    onRequestDynamicOptions: (
        fieldKey: String,
        filters: FilterValueMap,
        query: String?,
        forceRefresh: Boolean,
    ) -> Unit,
    onDismiss: () -> Unit,
    onApply: (FilterValueMap) -> Unit,
    modifier: Modifier = Modifier,
    initialFieldKey: String? = null,
) {
    if (!visible) return

    val sheetSpecs = remember(specs) { specs.filter { it.showsInSheet() } }
    if (sheetSpecs.isEmpty()) return

    var draft by remember(currentValues, visible) { mutableStateOf(currentValues) }
    val updateDraftCascading: (FilterValueMap) -> Unit = { nextDraft ->
        val changed = diffChangedFilterKeys(specs, draft, nextDraft)
        draft = if (changed.isEmpty()) {
            nextDraft
        } else {
            clearDependentFilterValues(specs, nextDraft, changed).first
        }
    }
    var activeSubPickerKey by remember(visible, initialFieldKey) {
        val initialSpec = initialFieldKey?.let { key -> sheetSpecs.firstOrNull { it.key == key } }
        mutableStateOf(
            if (initialSpec != null && initialSpec.requiresSubPicker(dynamicOptions)) initialSpec.key else null,
        )
    }

    val subPickerBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = subPickerBackState,
        isBackEnabled = activeSubPickerKey != null,
        onBackComplete = { activeSubPickerKey = null },
    )

    var expandedGroups by remember(visible, groups) {
        mutableStateOf(
            buildMap {
                for (group in groups) {
                    val hasActive = countActiveFiltersInGroup(sheetSpecs, group.id, currentValues) > 0
                    put(group.id, !group.collapsed || hasActive)
                }
            }
        )
    }

    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.88f,
        modifier = modifier,
    ) {
        AnimatedContent(
            targetState = activeSubPickerKey,
            transitionSpec = {
                val isForward = targetState != null
                val enterSlide = slideInHorizontally(
                    animationSpec = MotionTokens.smoothPlacement(),
                    initialOffsetX = { if (isForward) it / 3 else -it / 3 },
                ) + fadeIn(MotionTokens.SmoothPlacementFloat)
                val exitSlide = slideOutHorizontally(
                    animationSpec = MotionTokens.smoothPlacement(),
                    targetOffsetX = { if (isForward) -it / 4 else it / 4 },
                ) + fadeOut(MotionTokens.SnappyNoBounceFloat)
                enterSlide togetherWith exitSlide
            },
            label = "discover_filter_sheet_page",
        ) { subPickerKey ->
            val subSpec = subPickerKey?.let { key -> sheetSpecs.firstOrNull { it.key == key } }
            if (subSpec != null) {
                DiscoverFilterSubPickerPage(
                    spec = subSpec,
                    draft = draft,
                    dynamicState = dynamicOptions[subSpec.key],
                    onRequestDynamicOptions = { query, force ->
                        onRequestDynamicOptions(subSpec.key, draft, query, force)
                    },
                    onUpdateDraft = updateDraftCascading,
                    onBack = { activeSubPickerKey = null },
                )
            } else {
                DiscoverFilterRootPage(
                    allSpecs = specs,
                    sheetSpecs = sheetSpecs,
                    groups = groups,
                    expandedGroups = expandedGroups,
                    draft = draft,
                    dynamicOptions = dynamicOptions,
                    onToggleGroup = { groupId, expanded ->
                        expandedGroups = expandedGroups + (groupId to expanded)
                    },
                    onUpdateDraft = updateDraftCascading,
                    onOpenSubPicker = { fieldKey -> activeSubPickerKey = fieldKey },
                    onReset = { draft = resetFilterValuesPreservingSort(specs, draft) },
                    onApply = {
                        onApply(draft)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun DiscoverFilterRootPage(
    allSpecs: List<FilterFieldSpec>,
    sheetSpecs: List<FilterFieldSpec>,
    groups: List<FilterGroupSpec>,
    expandedGroups: Map<String, Boolean>,
    draft: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState>,
    onToggleGroup: (String, Boolean) -> Unit,
    onUpdateDraft: (FilterValueMap) -> Unit,
    onOpenSubPicker: (String) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
) {
    val activeCount = remember(allSpecs, draft) {
        countActiveFilters(allSpecs, draft, includeSort = false)
    }

    val knownGroupIds = remember(groups) { groups.mapTo(HashSet()) { it.id } }
    val ungroupedSpecs = remember(sheetSpecs, knownGroupIds) {
        sheetSpecs.filter { it.group == null || it.group !in knownGroupIds }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.discover_filters),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = onReset,
                enabled = activeCount > 0,
                shape = PillShape,
            ) {
                Text(stringResource(R.string.discover_filters_reset))
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            if (ungroupedSpecs.isNotEmpty()) {
                FilterFieldsCluster(
                    specs = ungroupedSpecs,
                    draft = draft,
                    dynamicOptions = dynamicOptions,
                    onUpdateDraft = onUpdateDraft,
                    onOpenSubPicker = onOpenSubPicker,
                )
            }

            groups.forEach { group ->
                val groupSpecs = remember(sheetSpecs, group.id) {
                    sheetSpecs.filter { it.group == group.id }
                }
                if (groupSpecs.isEmpty()) return@forEach

                val isExpanded = expandedGroups[group.id] ?: !group.collapsed
                val groupActiveCount = countActiveFiltersInGroup(sheetSpecs, group.id, draft)

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (group.collapsed) {
                        CollapsibleFilterGroupHeader(
                            title = group.label,
                            activeCount = groupActiveCount,
                            expanded = isExpanded,
                            onToggle = { onToggleGroup(group.id, !isExpanded) },
                        )
                    } else {
                        SectionHeader(title = group.label)
                    }

                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = MotionTokens.verticalExpandEnter(),
                        exit = MotionTokens.verticalExpandExit(),
                    ) {
                        FilterFieldsCluster(
                            specs = groupSpecs,
                            draft = draft,
                            dynamicOptions = dynamicOptions,
                            onUpdateDraft = onUpdateDraft,
                            onOpenSubPicker = onOpenSubPicker,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onApply,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AperireTickerText(
                text = if (activeCount > 0) {
                    stringResource(R.string.discover_filters_apply_count, activeCount)
                } else {
                    stringResource(R.string.discover_filters_apply)
                },
                fontWeight = FontWeight.SemiBold,
                label = "discover_filters_apply_count_ticker",
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun CollapsibleFilterGroupHeader(
    title: String,
    activeCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(ExpressiveShapes.medium)
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.weight(1f),
        )
        if (activeCount > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .background(colors.primaryContainer, PillShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                AperireNumberTicker(
                    value = activeCount,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onPrimaryContainer,
                    label = "filter_group_active_count_ticker",
                )
            }
        }
        SegmentedExpandChevron(expanded = expanded)
    }
}

@Composable
private fun FilterFieldsCluster(
    specs: List<FilterFieldSpec>,
    draft: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState>,
    onUpdateDraft: (FilterValueMap) -> Unit,
    onOpenSubPicker: (String) -> Unit,
) {
    val pickerSpecs = remember(specs, dynamicOptions) {
        specs.filter { it.requiresSubPicker(dynamicOptions) }
    }
    val toggleSpecs = remember(specs) {
        specs.filterIsInstance<FilterFieldSpec.Toggle>()
    }
    val inlineSpecs = remember(specs, pickerSpecs) {
        val pickerKeys = pickerSpecs.mapTo(HashSet()) { it.key }
        specs.filter { it.key !in pickerKeys && it !is FilterFieldSpec.Toggle }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (pickerSpecs.isNotEmpty()) {
            SegmentedGroup(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                pickerSpecs.forEach { spec ->
                    item(key = spec.key) {
                        val summary = resolveSubPickerSummary(spec, draft, dynamicOptions)
                        val isActive = isFieldActive(spec, draft)
                        SegmentedNavigationItem(
                            title = spec.label,
                            subtitle = summary,
                            trailingIcon = AperireIcons.KeyboardArrowRight,
                            selected = isActive,
                            onClick = { onOpenSubPicker(spec.key) },
                        )
                    }
                }
            }
        }

        inlineSpecs.forEach { spec ->
            InlineFilterFieldBlock(
                spec = spec,
                draft = draft,
                onUpdateDraft = onUpdateDraft,
            )
        }

        if (toggleSpecs.isNotEmpty()) {
            SegmentedGroup(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                toggleSpecs.forEach { spec ->
                    item(key = spec.key) {
                        SegmentedSwitchItem(
                            title = spec.label,
                            checked = draft.toggle[spec.key] ?: spec.defaultValue,
                            onCheckedChange = { checked ->
                                onUpdateDraft(draft.copy(toggle = draft.toggle + (spec.key to checked)))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineFilterFieldBlock(
    spec: FilterFieldSpec,
    draft: FilterValueMap,
    onUpdateDraft: (FilterValueMap) -> Unit,
) {
    when (spec) {
        is FilterFieldSpec.Select -> InlineSelectFilterBlock(
            spec = spec,
            selectedValue = draft.select[spec.key] ?: spec.defaultValue,
            onSelect = { value ->
                onUpdateDraft(draft.copy(select = draft.select + (spec.key to value)))
            },
        )
        is FilterFieldSpec.Multi -> InlineMultiFilterBlock(
            spec = spec,
            included = draft.include[spec.key].orEmpty(),
            excluded = draft.exclude[spec.key].orEmpty(),
            onChange = { inc, exc ->
                val nextInc = if (inc.isEmpty()) draft.include - spec.key else draft.include + (spec.key to inc)
                val nextExc = if (exc.isEmpty()) draft.exclude - spec.key else draft.exclude + (spec.key to exc)
                onUpdateDraft(draft.copy(include = nextInc, exclude = nextExc))
            },
        )
        is FilterFieldSpec.Range -> RangeFilterFieldBlock(
            spec = spec,
            value = draft.range[spec.key],
            onChange = { next ->
                val nextMap = if (next == null || !next.isActive) {
                    draft.range - spec.key
                } else {
                    draft.range + (spec.key to next)
                }
                onUpdateDraft(draft.copy(range = nextMap))
            },
        )
        is FilterFieldSpec.DateRange -> DateRangeFilterFieldBlock(
            spec = spec,
            value = draft.dateRange[spec.key],
            onChange = { next ->
                val nextMap = if (next == null || !next.isActive) {
                    draft.dateRange - spec.key
                } else {
                    draft.dateRange + (spec.key to next)
                }
                onUpdateDraft(draft.copy(dateRange = nextMap))
            },
        )
        is FilterFieldSpec.Text -> TextFilterFieldBlock(
            spec = spec,
            value = draft.text[spec.key].orEmpty(),
            onValueChange = { text ->
                val nextText = if (text.isBlank()) draft.text - spec.key else draft.text + (spec.key to text)
                onUpdateDraft(draft.copy(text = nextText))
            },
        )
        is FilterFieldSpec.Toggle -> Unit
    }
}

@Composable
private fun resolveSubPickerSummary(
    spec: FilterFieldSpec,
    draft: FilterValueMap,
    dynamicOptions: Map<String, DynamicFilterOptionsState>,
): String = when (spec) {
    is FilterFieldSpec.Select -> {
        val current = draft.select[spec.key]
        if (current.isNullOrBlank() || current == spec.defaultValue) {
            stringResource(R.string.discover_filter_any)
        } else {
            findOptionLabel(spec, current, dynamicOptions) ?: current
        }
    }
    is FilterFieldSpec.Multi -> {
        val inc = draft.include[spec.key].orEmpty()
        val exc = draft.exclude[spec.key].orEmpty()
        val parts = ArrayList<String>(2)
        if (inc.isNotEmpty()) {
            val firstLabel = findOptionLabel(spec, inc.first(), dynamicOptions) ?: inc.first()
            parts.add(
                if (inc.size == 1) firstLabel
                else stringResource(R.string.discover_filter_selected_more, firstLabel, inc.size - 1),
            )
        }
        if (exc.isNotEmpty()) {
            parts.add(stringResource(R.string.discover_filter_excluded_count, exc.size))
        }
        if (parts.isEmpty()) stringResource(R.string.discover_filter_any) else parts.joinToString(" · ")
    }
    else -> stringResource(R.string.discover_filter_any)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoverFilterSubPickerPage(
    spec: FilterFieldSpec,
    draft: FilterValueMap,
    dynamicState: DynamicFilterOptionsState?,
    onRequestDynamicOptions: (query: String?, forceRefresh: Boolean) -> Unit,
    onUpdateDraft: (FilterValueMap) -> Unit,
    onBack: () -> Unit,
) {
    val latestOnRequestDynamicOptions by rememberUpdatedState(onRequestDynamicOptions)
    val isDynamic = spec.supportsDynamicLoading()
    val isRemoteSearch = spec.supportsRemoteSearch()

    var searchQuery by remember(spec.key) { mutableStateOf("") }
    val normalizedRemoteQuery = remember(searchQuery, isRemoteSearch) {
        if (isRemoteSearch) searchQuery.trim().takeIf { it.isNotEmpty() } else null
    }
    val contextKey = remember(spec, draft, normalizedRemoteQuery) {
        buildFilterContextKey(spec, draft, normalizedRemoteQuery)
    }

    LaunchedEffect(spec.key, isDynamic, isRemoteSearch, contextKey) {
        if (!isDynamic) return@LaunchedEffect
        val matchesContext = dynamicState != null && dynamicState.contextKey == contextKey
        val alreadyReady = matchesContext && (dynamicState.isLoading || dynamicState.groups.isNotEmpty())
        if (!alreadyReady) {
            if (isRemoteSearch && normalizedRemoteQuery != null) {
                delay(REMOTE_SEARCH_DEBOUNCE_MS)
            }
            latestOnRequestDynamicOptions(normalizedRemoteQuery, !matchesContext)
        }
    }

    val effectiveDynamicState = if (dynamicState?.contextKey == contextKey) dynamicState else null
    val rawGroups = remember(spec, effectiveDynamicState) {
        val map = if (effectiveDynamicState != null) mapOf(spec.key to effectiveDynamicState) else emptyMap()
        resolveOptionGroups(spec, map)
    }
    val filteredGroups = remember(rawGroups, searchQuery, isRemoteSearch) {
        if (isRemoteSearch) rawGroups else filterOptionGroupsByQuery(rawGroups, searchQuery)
    }
    val isActive = isFieldActive(spec, draft)
    val supportsExclude = spec is FilterFieldSpec.Multi && spec.supportsExclude

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = AperireIcons.ArrowBack,
                    contentDescription = stringResource(DesignSystemR.string.action_back),
                )
            }
            Text(
                text = spec.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    val cleared = when (spec) {
                        is FilterFieldSpec.Select -> draft.copy(select = draft.select + (spec.key to spec.defaultValue))
                        is FilterFieldSpec.Multi -> draft.copy(
                            include = draft.include - spec.key,
                            exclude = draft.exclude - spec.key,
                        )
                        else -> draft
                    }
                    onUpdateDraft(cleared)
                },
                enabled = isActive,
                shape = PillShape,
            ) {
                Text(stringResource(R.string.discover_filter_clear))
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            singleLine = true,
            shape = PillShape,
            leadingIcon = {
                Icon(
                    imageVector = AperireIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.discover_filter_clear),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                null
            },
            placeholder = {
                Text(
                    text = stringResource(R.string.discover_filter_search_options),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
        )

        if (supportsExclude) {
            Text(
                text = stringResource(R.string.discover_filter_include_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
        ) {
            SubPickerOptionsBody(
                spec = spec,
                draft = draft,
                isDynamic = isDynamic,
                dynamicState = effectiveDynamicState ?: dynamicState,
                rawGroupsEmpty = rawGroups.isEmpty(),
                filteredGroups = filteredGroups,
                onRetryDynamicOptions = { onRequestDynamicOptions(normalizedRemoteQuery, true) },
                onUpdateDraft = onUpdateDraft,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Button(
            onClick = onBack,
            shape = PillShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.discover_filter_done),
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SubPickerOptionsBody(
    spec: FilterFieldSpec,
    draft: FilterValueMap,
    isDynamic: Boolean,
    dynamicState: DynamicFilterOptionsState?,
    rawGroupsEmpty: Boolean,
    filteredGroups: List<FilterOptionGroup>,
    onRetryDynamicOptions: () -> Unit,
    onUpdateDraft: (FilterValueMap) -> Unit,
) {
    when {
        isDynamic && dynamicState?.isLoading == true && rawGroupsEmpty -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 40.dp),
            ) {
                LoadingIndicator()
                Text(
                    text = stringResource(R.string.discover_filter_options_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        isDynamic && dynamicState?.error != null && rawGroupsEmpty -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
            ) {
                Text(
                    text = stringResource(R.string.discover_filter_options_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                FilledTonalButton(
                    onClick = onRetryDynamicOptions,
                    shape = PillShape,
                ) {
                    Text(stringResource(R.string.discover_retry))
                }
            }
        }
        filteredGroups.isEmpty() -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
            ) {
                Text(
                    text = stringResource(R.string.discover_filter_options_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        else -> {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                filteredGroups.forEach { optionGroup ->
                    SubPickerOptionGroupBlock(
                        spec = spec,
                        optionGroup = optionGroup,
                        draft = draft,
                        onUpdateDraft = onUpdateDraft,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubPickerOptionGroupBlock(
    spec: FilterFieldSpec,
    optionGroup: FilterOptionGroup,
    draft: FilterValueMap,
    onUpdateDraft: (FilterValueMap) -> Unit,
) {
    val haptics = AperireHaptics.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (optionGroup.label.isNotBlank()) {
            SectionHeader(title = optionGroup.label)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            optionGroup.options.forEach { option ->
                when (spec) {
                    is FilterFieldSpec.Select -> {
                        val current = draft.select[spec.key] ?: spec.defaultValue
                        val isSelected = option.value == current
                        AperireFilterChip(
                            label = option.label,
                            selected = isSelected,
                            onClick = {
                                val nextValue = if (isSelected) spec.defaultValue else option.value
                                onUpdateDraft(draft.copy(select = draft.select + (spec.key to nextValue)))
                            },
                            tone = AperireChipTone.Primary,
                        )
                    }
                    is FilterFieldSpec.Multi -> {
                        val included = draft.include[spec.key].orEmpty()
                        val excluded = draft.exclude[spec.key].orEmpty()
                        TriStateOptionChip(
                            option = option,
                            isIncluded = option.value in included,
                            isExcluded = option.value in excluded,
                            supportsExclude = spec.supportsExclude,
                            onClick = {
                                val isInc = option.value in included
                                val isExc = option.value in excluded
                                haptics.toggle(!isInc && !isExc)
                                val (nextInc, nextExc) = nextTriStateSelection(
                                    value = option.value,
                                    included = included,
                                    excluded = excluded,
                                    supportsExclude = spec.supportsExclude,
                                )
                                val incMap = if (nextInc.isEmpty()) draft.include - spec.key else draft.include + (spec.key to nextInc)
                                val excMap = if (nextExc.isEmpty()) draft.exclude - spec.key else draft.exclude + (spec.key to nextExc)
                                onUpdateDraft(draft.copy(include = incMap, exclude = excMap))
                            },
                        )
                    }
                    else -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineSelectFilterBlock(
    spec: FilterFieldSpec.Select,
    selectedValue: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(title = spec.label)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            spec.options.forEach { option ->
                AperireFilterChip(
                    label = option.label,
                    selected = option.value == selectedValue,
                    onClick = { onSelect(option.value) },
                    tone = AperireChipTone.Primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineMultiFilterBlock(
    spec: FilterFieldSpec.Multi,
    included: List<String>,
    excluded: List<String>,
    onChange: (included: List<String>, excluded: List<String>) -> Unit,
) {
    val haptics = AperireHaptics.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(title = spec.label)
        if (spec.supportsExclude) {
            Text(
                text = stringResource(R.string.discover_filter_include_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            spec.options.forEach { option ->
                val isInc = option.value in included
                val isExc = option.value in excluded
                TriStateOptionChip(
                    option = option,
                    isIncluded = isInc,
                    isExcluded = isExc,
                    supportsExclude = spec.supportsExclude,
                    onClick = {
                        haptics.toggle(!isInc && !isExc)
                        val (nextInc, nextExc) = nextTriStateSelection(
                            value = option.value,
                            included = included,
                            excluded = excluded,
                            supportsExclude = spec.supportsExclude,
                        )
                        onChange(nextInc, nextExc)
                    },
                )
            }
        }
    }
}

@Composable
private fun TriStateOptionChip(
    option: FilterOption,
    isIncluded: Boolean,
    isExcluded: Boolean,
    supportsExclude: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    if (isExcluded && supportsExclude) {
        Surface(
            shape = PillShape,
            color = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f)),
            modifier = Modifier
                .clip(PillShape)
                .clickable(onClick = onClick),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.Block,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    } else {
        AperireFilterChip(
            label = option.label,
            selected = isIncluded,
            onClick = onClick,
            tone = AperireChipTone.Primary,
        )
    }
}

private fun nextTriStateSelection(
    value: String,
    included: List<String>,
    excluded: List<String>,
    supportsExclude: Boolean,
): Pair<List<String>, List<String>> {
    val isInc = value in included
    val isExc = value in excluded
    return when {
        !isInc && !isExc -> (included + value) to excluded
        isInc && supportsExclude -> (included - value) to (excluded + value)
        else -> (included - value) to (excluded - value)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RangeFilterFieldBlock(
    spec: FilterFieldSpec.Range,
    value: RangeFilterValue?,
    onChange: (RangeFilterValue?) -> Unit,
) {
    val activePreset = value?.preset
    val customMinText = if (activePreset.isNullOrBlank()) value?.min?.toString().orEmpty() else ""
    val customMaxText = if (activePreset.isNullOrBlank()) value?.max?.toString().orEmpty() else ""

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title = spec.label)
        if (spec.presets.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                spec.presets.forEach { preset ->
                    val selected = activePreset == preset.value
                    AperireFilterChip(
                        label = preset.label,
                        selected = selected,
                        onClick = {
                            if (selected) {
                                onChange(null)
                            } else {
                                onChange(
                                    RangeFilterValue(
                                        preset = preset.value,
                                        min = preset.min,
                                        max = preset.max,
                                    )
                                )
                            }
                        },
                        tone = AperireChipTone.Primary,
                    )
                }
            }
        }

        if (spec.allowCustom) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = customMinText,
                    onValueChange = { raw ->
                        val digits = raw.filter(Char::isDigit).take(10)
                        val minVal = digits.toLongOrNull()
                        val currentMax = if (activePreset.isNullOrBlank()) value?.max else null
                        onChange(
                            if (minVal == null && currentMax == null) null
                            else RangeFilterValue(preset = null, min = minVal, max = currentMax),
                        )
                    },
                    singleLine = true,
                    shape = ExpressiveShapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = {
                        Text(
                            text = spec.minPlaceholder ?: stringResource(R.string.discover_filter_min),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    suffix = spec.unit?.let { u -> { Text(u, style = MaterialTheme.typography.labelMedium) } },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "–",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = customMaxText,
                    onValueChange = { raw ->
                        val digits = raw.filter(Char::isDigit).take(10)
                        val maxVal = digits.toLongOrNull()
                        val currentMin = if (activePreset.isNullOrBlank()) value?.min else null
                        onChange(
                            if (currentMin == null && maxVal == null) null
                            else RangeFilterValue(preset = null, min = currentMin, max = maxVal),
                        )
                    },
                    singleLine = true,
                    shape = ExpressiveShapes.medium,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = {
                        Text(
                            text = spec.maxPlaceholder ?: stringResource(R.string.discover_filter_max),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    suffix = spec.unit?.let { u -> { Text(u, style = MaterialTheme.typography.labelMedium) } },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeFilterFieldBlock(
    spec: FilterFieldSpec.DateRange,
    value: DateRangeFilterValue?,
    onChange: (DateRangeFilterValue?) -> Unit,
) {
    val activePreset = value?.preset
    val customStart = if (activePreset.isNullOrBlank()) value?.start else null
    val customEnd = if (activePreset.isNullOrBlank()) value?.end else null
    var pickingBoundary by remember { mutableStateOf<DateBoundary?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title = spec.label)
        if (spec.presets.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                spec.presets.forEach { preset ->
                    val selected = activePreset == preset.value
                    AperireFilterChip(
                        label = preset.label,
                        selected = selected,
                        onClick = {
                            if (selected) {
                                onChange(null)
                            } else {
                                onChange(DateRangeFilterValue(preset = preset.value))
                            }
                        },
                        tone = AperireChipTone.Primary,
                    )
                }
            }
        }

        if (spec.allowCustom) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                DateBoundaryButton(
                    label = customStart ?: stringResource(R.string.discover_filter_date_start),
                    hasValue = customStart != null,
                    onClick = { pickingBoundary = DateBoundary.Start },
                    onClear = {
                        onChange(
                            if (customEnd == null) null
                            else DateRangeFilterValue(preset = null, start = null, end = customEnd),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "–",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DateBoundaryButton(
                    label = customEnd ?: stringResource(R.string.discover_filter_date_end),
                    hasValue = customEnd != null,
                    onClick = { pickingBoundary = DateBoundary.End },
                    onClear = {
                        onChange(
                            if (customStart == null) null
                            else DateRangeFilterValue(preset = null, start = customStart, end = null),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    pickingBoundary?.let { boundary ->
        val existingIso = if (boundary == DateBoundary.Start) customStart else customEnd
        val initialMillis = remember(existingIso) { parseIsoDateToUtcMillis(existingIso) }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { pickingBoundary = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedIso = datePickerState.selectedDateMillis?.let(::formatUtcMillisToIsoDate)
                        val nextStart = if (boundary == DateBoundary.Start) pickedIso else customStart
                        val nextEnd = if (boundary == DateBoundary.End) pickedIso else customEnd
                        onChange(
                            if (nextStart == null && nextEnd == null) null
                            else DateRangeFilterValue(preset = null, start = nextStart, end = nextEnd),
                        )
                        pickingBoundary = null
                    },
                ) {
                    Text(stringResource(DesignSystemR.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingBoundary = null }) {
                    Text(stringResource(DesignSystemR.string.action_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private enum class DateBoundary {
    Start,
    End,
}

@Composable
private fun DateBoundaryButton(
    label: String,
    hasValue: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = ExpressiveShapes.medium,
        color = if (hasValue) colors.primaryContainer.copy(alpha = 0.65f) else colors.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasValue) colors.primary.copy(alpha = 0.45f) else colors.outlineVariant,
        ),
        modifier = modifier
            .clip(ExpressiveShapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = AperireIcons.CalendarMonth,
                contentDescription = null,
                tint = if (hasValue) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (hasValue) colors.onPrimaryContainer else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (hasValue) {
                Icon(
                    imageVector = AperireIcons.Close,
                    contentDescription = stringResource(R.string.discover_filter_clear),
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable(onClick = onClear),
                )
            }
        }
    }
}

@Composable
private fun TextFilterFieldBlock(
    spec: FilterFieldSpec.Text,
    value: String,
    onValueChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeader(title = spec.label)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            shape = ExpressiveShapes.medium,
            trailingIcon = if (value.isNotEmpty()) {
                {
                    IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.discover_filter_clear),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                null
            },
            placeholder = spec.placeholder?.let { placeholder ->
                { Text(text = placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun parseIsoDateToUtcMillis(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        LocalDate.parse(iso, DateTimeFormatter.ISO_LOCAL_DATE)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
}

private fun formatUtcMillisToIsoDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)

@Preview(name = "Filter Remote Search SubPicker - Light", showBackground = true, widthDp = 411, heightDp = 640)
@Preview(
    name = "Filter Remote Search SubPicker - Dark",
    showBackground = true,
    widthDp = 411,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DiscoverFilterRemoteSearchPreview() {
    val tagSpec = FilterFieldSpec.Multi(
        key = "tags",
        label = "Tags",
        supportsExclude = true,
        dynamicOptions = true,
        remoteSearch = true,
        dependsOn = listOf("genre"),
    )
    val draft = FilterValueMap(
        select = mapOf("genre" to "fantasy"),
        include = mapOf("tags" to listOf("isekai", "magic")),
        exclude = mapOf("tags" to listOf("harem")),
    )
    val contextKey = buildFilterContextKey(tagSpec, draft)
    val dynamicState = DynamicFilterOptionsState(
        groups = listOf(
            FilterOptionGroup(
                label = "Matched in Fantasy",
                options = listOf(
                    FilterOption("isekai", "Isekai"),
                    FilterOption("magic", "Magic Academy"),
                    FilterOption("harem", "Harem"),
                    FilterOption("slow_life", "Slow Life"),
                    FilterOption("dungeon", "Dungeon"),
                ),
            ),
            FilterOptionGroup(
                label = "Popular Character Tags",
                options = listOf(
                    FilterOption("female_lead", "Female Protagonist"),
                    FilterOption("reincarnated", "Reincarnation"),
                    FilterOption("guild", "Adventurer Guild"),
                ),
            ),
        ),
        isLoading = false,
        contextKey = contextKey,
    )
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DiscoverFilterSubPickerPage(
                spec = tagSpec,
                draft = draft,
                dynamicState = dynamicState,
                onRequestDynamicOptions = { _, _ -> },
                onUpdateDraft = {},
                onBack = {},
            )
        }
    }
}
