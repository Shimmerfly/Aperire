package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchScope
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AnimatedAperireFab
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerMotion
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.reader.engine.ReportSnapshotObstruction
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

// region 1. 对外入口（大视口弹窗与沉浸态迷你栏）

private object SearchSheetTokens {
    val HistoryChipShape = PillShape
    val OptionToggleShape = RoundedCornerShape(10.dp)
    val SkeletonBarShape = RoundedCornerShape(4.dp)
    val SingleSegmentShape = RoundedCornerShape(16.dp)
    val TopSegmentShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    val MiddleSegmentShape = RoundedCornerShape(4.dp)
    val BottomSegmentShape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
    val MatchRowMinHeight = 56.dp
    const val LOCATE_FAB_MIN_ITEMS = 12
    const val CHAPTER_PREFETCH_LOOKAHEAD = 2
    const val READING_PROGRESS_EPSILON = 0.005f
    const val CONTENT_TYPE_DIVIDER = "search_reading_divider"
    const val CONTENT_TYPE_HEADER = "search_section_header"
    const val CONTENT_TYPE_MATCH = "search_match"
    const val CONTENT_TYPE_IME_SPACER = "search_ime_spacer"
}

private class ProgrammaticScrollGuard {
    var active: Boolean = false
}

@Composable
fun ReaderSearchSheet(
    searchState: BookSearchState,
    currentChapterIndex: Int,
    currentChapterProgress: Float,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onClearQuery: () -> Unit,
    onUpdateOptions: (BookSearchOptions) -> Unit,
    onRequestChapterMatches: (List<Int>) -> Unit,
    onSelectMatch: (BookSearchMatch) -> Unit,
    onRemoveHistoryQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isExpandedSideSheet = currentAperireAdaptiveLayout().isExpanded
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        fixedHeightFraction = 0.85f,
        sideSheetEdge = AdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.NavigationSideSheetWidth,
    ) {
        ReaderSearchSheetContent(
            searchState = searchState,
            currentChapterIndex = currentChapterIndex,
            currentChapterProgress = currentChapterProgress,
            onQueryChange = onQueryChange,
            onSubmitQuery = onSubmitQuery,
            onClearQuery = onClearQuery,
            onUpdateOptions = onUpdateOptions,
            onRequestChapterMatches = onRequestChapterMatches,
            onSelectMatch = { match ->
                onSelectMatch(match)
                if (!isExpandedSideSheet) onDismiss()
            },
            onRemoveHistoryQuery = onRemoveHistoryQuery,
            onClearHistory = onClearHistory,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
fun ReaderSearchSheetContent(
    searchState: BookSearchState,
    currentChapterIndex: Int,
    currentChapterProgress: Float,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onClearQuery: () -> Unit,
    onUpdateOptions: (BookSearchOptions) -> Unit,
    onRequestChapterMatches: (List<Int>) -> Unit,
    onSelectMatch: (BookSearchMatch) -> Unit,
    onRemoveHistoryQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val textFieldState = rememberTextFieldState(initialText = searchState.query)
    val lastSyncedQuery = remember { arrayOf(searchState.query) }

    SearchQuerySyncEffects(
        query = searchState.query,
        hasQuery = searchState.hasQuery,
        textFieldState = textFieldState,
        lastSyncedQuery = lastSyncedQuery,
        focusRequester = focusRequester,
        onQueryChange = onQueryChange
    )

    val rowIndex = remember(
        searchState.chapterGroups,
        currentChapterIndex,
        currentChapterProgress
    ) {
        buildSearchResultRowIndex(
            groups = searchState.chapterGroups,
            currentChapterIndex = currentChapterIndex,
            currentChapterProgress = currentChapterProgress
        )
    }
    val activeMatchRowIndex = remember(rowIndex, searchState.activeMatch) {
        rowIndex.resolveActiveMatchRowIndex(searchState.activeMatch)
    }
    val searchSessionKey = Triple(searchState.effectiveQuery, searchState.options, currentChapterIndex)
    var userScrolledList by remember(searchSessionKey) { mutableStateOf(false) }

    SearchResultsAutoAnchorEffect(
        listState = listState,
        searchSessionKey = searchSessionKey,
        readingAnchorRowIndex = rowIndex.readingAnchorRowIndex,
        activeMatchRowIndex = activeMatchRowIndex,
        hasResults = searchState.hasResults,
        userScrolledList = userScrolledList,
        onUserScroll = { userScrolledList = true }
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        SearchInputBar(
            textFieldState = textFieldState,
            onSubmit = {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                val currentText = textFieldState.text.toString()
                lastSyncedQuery[0] = currentText
                onSubmitQuery(currentText)
            },
            onClear = {
                haptics.click()
                lastSyncedQuery[0] = ""
                textFieldState.clearText()
                onClearQuery()
                try {
                    focusRequester.requestFocus()
                } catch (_: IllegalStateException) {
                }
                keyboardController?.show()
            },
            focusRequester = focusRequester
        )

        SearchControlsRow(
            options = searchState.options,
            onUpdateOptions = onUpdateOptions
        )

        if (searchState.hasQuery && (!searchState.isSearching || searchState.hasResults)) {
            SearchSummaryRow(
                totalMatchCount = searchState.totalMatchCount,
                isSearching = searchState.isSearching,
                cachedChapterCount = searchState.cachedChapterCount,
                skippedUncachedChapters = searchState.skippedUncachedChapters
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when {
                !searchState.hasQuery -> {
                    SearchIdleSection(
                        recentQueries = searchState.recentQueries,
                        onSelectQuery = { query ->
                            haptics.click()
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            lastSyncedQuery[0] = query
                            textFieldState.setTextAndPlaceCursorAtEnd(query)
                            onSubmitQuery(query)
                        },
                        onRemoveQuery = { query ->
                            haptics.click()
                            onRemoveHistoryQuery(query)
                        },
                        onClearHistory = {
                            haptics.click()
                            onClearHistory()
                        },
                        modifier = Modifier.imePadding()
                    )
                }
                searchState.isSearching && !searchState.hasResults -> {
                    SearchScanningSection(modifier = Modifier.imePadding())
                }
                !searchState.isSearching && !searchState.hasResults -> {
                    SearchEmptyResultsSection(
                        isCurrentChapterOnly = searchState.options.scope == BookSearchScope.CurrentChapter,
                        onSearchWholeBook = {
                            haptics.click()
                            onUpdateOptions(searchState.options.copy(scope = BookSearchScope.WholeBook))
                        },
                        modifier = Modifier.imePadding()
                    )
                }
                else -> {
                    SearchResultsList(
                        rowIndex = rowIndex,
                        totalMatchCount = searchState.totalMatchCount,
                        activeMatch = searchState.activeMatch,
                        listState = listState,
                        onRequestChapterMatches = onRequestChapterMatches,
                        onSelectMatch = { match ->
                            haptics.click()
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onSelectMatch(match)
                        },
                        onLocateAnchor = { targetIdx ->
                            haptics.click()
                            userScrolledList = true
                            coroutineScope.launch { listState.animateScrollToItem(targetIdx) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchQuerySyncEffects(
    query: String,
    hasQuery: Boolean,
    textFieldState: TextFieldState,
    lastSyncedQuery: Array<String>,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)

    LaunchedEffect(query) {
        if (query != lastSyncedQuery[0]) {
            lastSyncedQuery[0] = query
            if (textFieldState.text.toString() != query) {
                textFieldState.setTextAndPlaceCursorAtEnd(query)
            }
        }
    }
    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }.collect { current ->
            if (current != lastSyncedQuery[0]) {
                lastSyncedQuery[0] = current
                latestOnQueryChange(current)
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!hasQuery) {
            try {
                focusRequester.requestFocus()
            } catch (_: IllegalStateException) {
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
}

@Composable
private fun SearchResultsAutoAnchorEffect(
    listState: LazyListState,
    searchSessionKey: Triple<String, BookSearchOptions, Int>,
    readingAnchorRowIndex: Int,
    activeMatchRowIndex: Int,
    hasResults: Boolean,
    userScrolledList: Boolean,
    onUserScroll: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val latestOnUserScroll by rememberUpdatedState(onUserScroll)
    val scrollGuard = remember { ProgrammaticScrollGuard() }

    LaunchedEffect(listState, searchSessionKey) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !scrollGuard.active) {
                latestOnUserScroll()
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
    }

    LaunchedEffect(
        searchSessionKey,
        readingAnchorRowIndex,
        activeMatchRowIndex,
        hasResults
    ) {
        if (userScrolledList || !hasResults) return@LaunchedEffect
        val targetIdx = if (activeMatchRowIndex >= 0) activeMatchRowIndex else readingAnchorRowIndex
        if (targetIdx >= 0 && listState.firstVisibleItemIndex != targetIdx) {
            scrollGuard.active = true
            try {
                listState.scrollToItem(targetIdx)
            } finally {
                scrollGuard.active = false
            }
        }
    }
}

@Composable
fun ReaderSearchMiniBar(
    visible: Boolean,
    searchState: BookSearchState,
    onOpenSheet: () -> Unit,
    onPrevMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    val total = searchState.totalMatchCount
    val activePos = if (total > 0 && searchState.activeGlobalIndex in 0 until total) {
        searchState.activeGlobalIndex + 1
    } else {
        0
    }
    val canStep = total > 1

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            initialOffsetY = { it }
        ) + fadeIn(animationSpec = MotionTokens.smoothPlacement()),
        exit = slideOutVertically(
            animationSpec = MotionTokens.smoothPlacement(),
            targetOffsetY = { it }
        ) + fadeOut(animationSpec = MotionTokens.smoothPlacement()),
        modifier = modifier
    ) {
        ReportSnapshotObstruction()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = DockMetrics.BottomMargin),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(PillShape)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.reader_search_open_results)
                            ) {
                                haptics.click()
                                onOpenSheet()
                            }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = searchState.query.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (total > 0) {
                            Surface(
                                shape = PillShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                AperireTickerText(
                                    text = stringResource(R.string.reader_search_counter_position, activePos, total),
                                    numericAnchor = activePos.toDouble(),
                                    motion = AperireTickerMotion.Snappy,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    label = "reader_search_minibar_counter",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            haptics.click()
                            onPrevMatch()
                        },
                        enabled = canStep,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.reader_search_prev_match),
                            tint = if (canStep) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics.click()
                            onNextMatch()
                        },
                        enabled = canStep,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.reader_search_next_match),
                            tint = if (canStep) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics.click()
                            onCloseSearch()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Close,
                            contentDescription = stringResource(R.string.reader_search_exit),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

// endregion

// region 2. 输入栏、范围开关与结果摘要

@Composable
private fun SearchInputBar(
    textFieldState: TextFieldState,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = PillShape,
        color = defaultSegmentedContainerColor(),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp)
        ) {
            Icon(
                imageVector = AperireIcons.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.weight(1f)
            ) {
                if (textFieldState.text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.reader_search_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    state = textFieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = { onSubmit() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            if (textFieldState.text.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.Close,
                        contentDescription = stringResource(R.string.reader_search_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchControlsRow(
    options: BookSearchOptions,
    onUpdateOptions: (BookSearchOptions) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = AperireHaptics.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AperireFilterChip(
                label = stringResource(R.string.reader_search_scope_whole_book),
                selected = options.scope == BookSearchScope.WholeBook,
                showSelectedCheck = false,
                tone = AperireChipTone.Primary,
                surfaceStyle = AperireChipSurfaceStyle.Standard,
                onClick = {
                    if (options.scope != BookSearchScope.WholeBook) {
                        onUpdateOptions(options.copy(scope = BookSearchScope.WholeBook))
                    }
                },
                modifier = Modifier.height(32.dp)
            )
            AperireFilterChip(
                label = stringResource(R.string.reader_search_scope_current_chapter),
                selected = options.scope == BookSearchScope.CurrentChapter,
                showSelectedCheck = false,
                tone = AperireChipTone.Primary,
                surfaceStyle = AperireChipSurfaceStyle.Standard,
                onClick = {
                    if (options.scope != BookSearchScope.CurrentChapter) {
                        onUpdateOptions(options.copy(scope = BookSearchScope.CurrentChapter))
                    }
                },
                modifier = Modifier.height(32.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchOptionIconToggle(
                icon = AperireIcons.MatchCase,
                contentDescription = stringResource(R.string.reader_search_match_case),
                selected = options.matchCase,
                onToggle = {
                    haptics.toggle(!options.matchCase)
                    onUpdateOptions(options.copy(matchCase = !options.matchCase))
                }
            )
            SearchOptionIconToggle(
                icon = AperireIcons.MatchWord,
                contentDescription = stringResource(R.string.reader_search_whole_word),
                selected = options.wholeWord,
                onToggle = {
                    haptics.toggle(!options.wholeWord)
                    onUpdateOptions(options.copy(wholeWord = !options.wholeWord))
                }
            )
        }
    }
}

@Composable
private fun SearchOptionIconToggle(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            defaultSegmentedContainerColor()
        },
        animationSpec = MotionTokens.snappyToggle(),
        label = "search_option_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = MotionTokens.snappyToggle(),
        label = "search_option_content"
    )

    Surface(
        onClick = onToggle,
        shape = SearchSheetTokens.OptionToggleShape,
        color = containerColor,
        contentColor = contentColor,
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        } else {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        },
        modifier = modifier
            .size(32.dp)
            .semantics {
                this.contentDescription = contentDescription
                this.selected = selected
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchSummaryRow(
    totalMatchCount: Int,
    isSearching: Boolean,
    cachedChapterCount: Int,
    skippedUncachedChapters: Int,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isSearching) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
            }
            AperireTickerText(
                text = pluralStringResource(
                    R.plurals.reader_search_results_count,
                    totalMatchCount,
                    totalMatchCount
                ),
                numericAnchor = totalMatchCount.toDouble(),
                motion = AperireTickerMotion.Snappy,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                label = "reader_search_summary_ticker"
            )
        }

        if (skippedUncachedChapters > 0) {
            val cachedTotal = cachedChapterCount + skippedUncachedChapters
            Surface(
                shape = PillShape,
                color = defaultSegmentedContainerColor()
            ) {
                Text(
                    text = stringResource(
                        R.string.reader_search_cached_progress,
                        cachedChapterCount,
                        cachedTotal
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchScanningSection(
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        ContainedLoadingIndicator()
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.reader_search_searching),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// endregion

// region 3. 历史记录、空状态与扁平化按章结果列表

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchIdleSection(
    recentQueries: List<String>,
    onSelectQuery: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (recentQueries.isEmpty()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = defaultSegmentedContainerColor(),
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AperireIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.reader_search_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.reader_search_recent_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onClearHistory,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.reader_search_clear_history),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            recentQueries.forEach { recent ->
                Surface(
                    shape = SearchSheetTokens.HistoryChipShape,
                    color = defaultSegmentedContainerColor(),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.height(34.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clickable(role = Role.Button) { onSelectQuery(recent) }
                            .padding(start = 12.dp, end = 4.dp)
                    ) {
                        Text(
                            text = recent,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 180.dp)
                        )
                        IconButton(
                            onClick = { onRemoveQuery(recent) },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = AperireIcons.Close,
                                contentDescription = stringResource(R.string.reader_search_remove_history_item),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchEmptyResultsSection(
    isCurrentChapterOnly: Boolean,
    onSearchWholeBook: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = defaultSegmentedContainerColor(),
            modifier = Modifier.size(52.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AperireIcons.SearchOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.reader_search_no_results_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.reader_search_no_results_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (isCurrentChapterOnly) {
            Spacer(modifier = Modifier.height(14.dp))
            FilledTonalButton(onClick = onSearchWholeBook) {
                Text(text = stringResource(R.string.reader_search_try_whole_book))
            }
        }
    }
}

@Composable
private fun SearchResultsList(
    rowIndex: SearchResultRowIndex,
    totalMatchCount: Int,
    activeMatch: BookSearchMatch?,
    listState: LazyListState,
    onRequestChapterMatches: (List<Int>) -> Unit,
    onSelectMatch: (BookSearchMatch) -> Unit,
    onLocateAnchor: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnRequestChapterMatches by rememberUpdatedState(onRequestChapterMatches)

    LaunchedEffect(listState, rowIndex) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                emptyList()
            } else {
                rowIndex.collectUnmaterializedChapters(
                    firstVisibleRow = visible.first().index,
                    lastVisibleRow = visible.last().index,
                    lookaheadGroups = SearchSheetTokens.CHAPTER_PREFETCH_LOOKAHEAD
                )
            }
        }
            .distinctUntilChanged()
            .collect { needed ->
                if (needed.isNotEmpty()) {
                    latestOnRequestChapterMatches(needed)
                }
            }
    }

    val dividerRowIndex = rowIndex.dividerRowIndex
    val showLocateFab by remember(totalMatchCount, dividerRowIndex, listState) {
        derivedStateOf {
            if (totalMatchCount < SearchSheetTokens.LOCATE_FAB_MIN_ITEMS || dividerRowIndex < 0) {
                return@derivedStateOf false
            }
            val visibleIndices = listState.layoutInfo.visibleItemsInfo
            if (visibleIndices.isEmpty()) return@derivedStateOf false
            val first = visibleIndices.first().index
            val last = visibleIndices.last().index
            dividerRowIndex !in first..last
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(AperireListSpacing.SegmentedItemGap),
            modifier = Modifier.fillMaxSize()
        ) {
            items(
                count = rowIndex.totalRows,
                key = rowIndex::rowKey,
                contentType = rowIndex::rowContentType
            ) { idx ->
                when (val row = rowIndex.resolveRow(idx)) {
                    is SearchResultRow.ReadingDivider -> {
                        SearchReadingPositionDivider(
                            modifier = if (row.addTopGap) {
                                Modifier.padding(top = AperireListSpacing.BlockGap)
                            } else {
                                Modifier
                            }
                        )
                    }
                    is SearchResultRow.SectionTitle -> {
                        SectionHeader(
                            title = row.title,
                            modifier = if (row.addTopGap) {
                                Modifier.padding(top = AperireListSpacing.BlockGap)
                            } else {
                                Modifier
                            }
                        )
                    }
                    is SearchResultRow.MatchSlot -> {
                        val match = row.group.matches?.getOrNull(row.localIdx)
                        if (match != null) {
                            SearchMatchRow(
                                match = match,
                                isActive = activeMatch == match,
                                indexInSegment = row.indexInSegment,
                                segmentSize = row.segmentSize,
                                onClick = { onSelectMatch(match) }
                            )
                        } else {
                            SearchMatchSkeletonRow(
                                indexInSegment = row.indexInSegment,
                                segmentSize = row.segmentSize
                            )
                        }
                    }
                }
            }

            item(key = "search_ime_spacer", contentType = SearchSheetTokens.CONTENT_TYPE_IME_SPACER) {
                Spacer(modifier = Modifier.imePadding())
            }
        }

        AnimatedAperireFab(
            visible = showLocateFab,
            icon = AperireIcons.MyLocation,
            contentDescription = stringResource(R.string.reader_search_locate_current),
            onClick = {
                if (rowIndex.readingAnchorRowIndex >= 0) onLocateAnchor(rowIndex.readingAnchorRowIndex)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .imePadding()
                .padding(bottom = 10.dp),
        )
    }
}

@Composable
private fun SearchReadingPositionDivider(
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        )
        Text(
            text = stringResource(R.string.reader_search_reading_position_divider),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        )
    }
}

@Composable
private fun SearchMatchSkeletonRow(
    indexInSegment: Int,
    segmentSize: Int,
    modifier: Modifier = Modifier
) {
    val shape = resolveSegmentShape(indexInSegment, segmentSize)
    val barColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(defaultSegmentedContainerColor())
            .heightIn(min = SearchSheetTokens.MatchRowMinHeight)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(12.dp)
                    .background(barColor, SearchSheetTokens.SkeletonBarShape)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.52f)
                    .height(12.dp)
                    .background(barColor, SearchSheetTokens.SkeletonBarShape)
            )
        }
    }
}

@Composable
private fun SearchMatchRow(
    match: BookSearchMatch,
    isActive: Boolean,
    indexInSegment: Int,
    segmentSize: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (isActive) {
        colorScheme.secondaryContainer
    } else {
        defaultSegmentedContainerColor()
    }
    val textColor = if (isActive) {
        colorScheme.onSecondaryContainer
    } else {
        colorScheme.onSurface
    }
    val highlightBg = if (isActive) colorScheme.primary else colorScheme.primaryContainer
    val highlightFg = if (isActive) colorScheme.onPrimary else colorScheme.onPrimaryContainer
    val annotatedSnippet = remember(
        match.snippet,
        match.matchStartInSnippet,
        match.matchEndInSnippet,
        highlightBg,
        highlightFg
    ) {
        buildAnnotatedString {
            val text = match.snippet
            val start = match.matchStartInSnippet.coerceIn(0, text.length)
            val end = match.matchEndInSnippet.coerceIn(start, text.length)
            if (start > 0) append(text.substring(0, start))
            if (end > start) {
                withStyle(
                    SpanStyle(
                        color = highlightFg,
                        background = highlightBg,
                        fontWeight = FontWeight.SemiBold
                    )
                ) {
                    append(text.substring(start, end))
                }
            }
            if (end < text.length) append(text.substring(end))
        }
    }
    val chapterProgressPercent = (match.chapterProgress * 100f).roundToInt().coerceIn(0, 100)
    val shape = resolveSegmentShape(indexInSegment, segmentSize)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (isActive) Modifier.semantics { selected = true } else Modifier)
            .heightIn(min = SearchSheetTokens.MatchRowMinHeight)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = annotatedSnippet,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$chapterProgressPercent%",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (isActive) {
                colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
            } else {
                colorScheme.onSurfaceVariant
            }
        )
    }
}

private fun resolveSegmentShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> SearchSheetTokens.SingleSegmentShape
    index <= 0 -> SearchSheetTokens.TopSegmentShape
    index >= count - 1 -> SearchSheetTokens.BottomSegmentShape
    else -> SearchSheetTokens.MiddleSegmentShape
}

// endregion

// region 4. 扁平化行索引与二分定位（O(1) LazyColumn DSL + O(log G) 寻址）

internal sealed interface SearchResultRow {
    data class ReadingDivider(val addTopGap: Boolean) : SearchResultRow
    data class SectionTitle(val chapterIndex: Int, val title: String, val addTopGap: Boolean) : SearchResultRow
    data class MatchSlot(
        val group: ChapterSearchGroup,
        val localIdx: Int,
        val indexInSegment: Int,
        val segmentSize: Int
    ) : SearchResultRow
}

internal sealed interface ReadingDividerPlacement {
    data class BetweenSections(val beforeGroupIdx: Int) : ReadingDividerPlacement
    data class InsideSection(val groupIdx: Int, val splitBeforeLocalIdx: Int) : ReadingDividerPlacement
}

@Immutable
internal class SearchResultRowIndex(
    private val groups: List<ChapterSearchGroup>,
    private val groupHeaderRows: IntArray,
    private val dividerPlacement: ReadingDividerPlacement?,
    val dividerRowIndex: Int,
    val totalRows: Int
) {
    val readingAnchorRowIndex: Int = if (dividerRowIndex > 0) dividerRowIndex - 1 else dividerRowIndex

    fun rowKey(rowIndex: Int): Any {
        if (rowIndex == dividerRowIndex) return "reading_pos_divider"
        val groupIdx = findGroupIndexForRow(rowIndex)
        val group = groups[groupIdx]
        val headerRow = groupHeaderRows[groupIdx]
        if (rowIndex == headerRow) return "sec_${group.chapterIndex}"
        val localIdx = resolveLocalMatchIndex(groupIdx, rowIndex, headerRow)
        return "m_${group.chapterIndex}_$localIdx"
    }

    fun rowContentType(rowIndex: Int): String {
        if (rowIndex == dividerRowIndex) return SearchSheetTokens.CONTENT_TYPE_DIVIDER
        val groupIdx = findGroupIndexForRow(rowIndex)
        return if (rowIndex == groupHeaderRows[groupIdx]) {
            SearchSheetTokens.CONTENT_TYPE_HEADER
        } else {
            SearchSheetTokens.CONTENT_TYPE_MATCH
        }
    }

    fun resolveRow(rowIndex: Int): SearchResultRow {
        if (rowIndex == dividerRowIndex) {
            val addTopGap = dividerPlacement is ReadingDividerPlacement.BetweenSections &&
                dividerPlacement.beforeGroupIdx > 0
            return SearchResultRow.ReadingDivider(addTopGap = addTopGap)
        }
        val groupIdx = findGroupIndexForRow(rowIndex)
        val group = groups[groupIdx]
        val headerRow = groupHeaderRows[groupIdx]
        if (rowIndex == headerRow) {
            val dividerImmediatelyBefore = dividerPlacement is ReadingDividerPlacement.BetweenSections &&
                dividerPlacement.beforeGroupIdx == groupIdx
            return SearchResultRow.SectionTitle(
                chapterIndex = group.chapterIndex,
                title = group.chapterTitle,
                addTopGap = groupIdx > 0 && !dividerImmediatelyBefore
            )
        }
        val localIdx = resolveLocalMatchIndex(groupIdx, rowIndex, headerRow)
        val splitIdx = (dividerPlacement as? ReadingDividerPlacement.InsideSection)
            ?.takeIf { it.groupIdx == groupIdx }
            ?.splitBeforeLocalIdx
        val indexInSegment: Int
        val segmentSize: Int
        if (splitIdx != null && splitIdx in 1 until group.matchCount) {
            if (localIdx < splitIdx) {
                indexInSegment = localIdx
                segmentSize = splitIdx
            } else {
                indexInSegment = localIdx - splitIdx
                segmentSize = group.matchCount - splitIdx
            }
        } else {
            indexInSegment = localIdx
            segmentSize = group.matchCount
        }
        return SearchResultRow.MatchSlot(
            group = group,
            localIdx = localIdx,
            indexInSegment = indexInSegment,
            segmentSize = segmentSize
        )
    }

    fun resolveActiveMatchRowIndex(activeMatch: BookSearchMatch?): Int {
        if (activeMatch == null || groups.isEmpty()) return -1
        val groupIdx = binarySearchGroupByChapter(activeMatch.chapterIndex)
        if (groupIdx < 0) return -1
        val group = groups[groupIdx]
        val localIdx = activeMatch.occurrenceIndexInChapter.coerceIn(0, (group.matchCount - 1).coerceAtLeast(0))
        val extraDivider = if (dividerPlacement is ReadingDividerPlacement.InsideSection &&
            dividerPlacement.groupIdx == groupIdx &&
            localIdx >= dividerPlacement.splitBeforeLocalIdx
        ) {
            1
        } else {
            0
        }
        return groupHeaderRows[groupIdx] + 1 + localIdx + extraDivider
    }

    fun collectUnmaterializedChapters(
        firstVisibleRow: Int,
        lastVisibleRow: Int,
        lookaheadGroups: Int
    ): List<Int> {
        if (groups.isEmpty() || totalRows <= 0) return emptyList()
        val clampedFirst = firstVisibleRow.coerceIn(0, totalRows - 1)
        val clampedLast = lastVisibleRow.coerceIn(clampedFirst, totalRows - 1)
        val firstGroup = findNearestGroupForRow(clampedFirst)
        val lastGroup = findNearestGroupForRow(clampedLast)
        val result = ArrayList<Int>((lastGroup - firstGroup + 1) + lookaheadGroups * 2)
        for (i in firstGroup..lastGroup) {
            val group = groups[i]
            if (group.matches == null) result.add(group.chapterIndex)
        }
        for (offset in 1..lookaheadGroups) {
            val afterIdx = lastGroup + offset
            if (afterIdx < groups.size && groups[afterIdx].matches == null) {
                result.add(groups[afterIdx].chapterIndex)
            }
            val beforeIdx = firstGroup - offset
            if (beforeIdx >= 0 && groups[beforeIdx].matches == null) {
                result.add(groups[beforeIdx].chapterIndex)
            }
        }
        return result
    }

    private fun resolveLocalMatchIndex(groupIdx: Int, rowIndex: Int, headerRow: Int): Int {
        val rawOffset = rowIndex - headerRow - 1
        val splitIdx = (dividerPlacement as? ReadingDividerPlacement.InsideSection)
            ?.takeIf { it.groupIdx == groupIdx }
            ?.splitBeforeLocalIdx
        return if (splitIdx != null && rawOffset > splitIdx) rawOffset - 1 else rawOffset
    }

    private fun findGroupIndexForRow(rowIndex: Int): Int {
        var low = 0
        var high = groupHeaderRows.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val headerRow = groupHeaderRows[mid]
            if (headerRow <= rowIndex) {
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return (low - 1).coerceAtLeast(0)
    }

    private fun findNearestGroupForRow(rowIndex: Int): Int {
        if (rowIndex == dividerRowIndex) {
            return when (dividerPlacement) {
                is ReadingDividerPlacement.BetweenSections ->
                    dividerPlacement.beforeGroupIdx.coerceIn(0, groups.lastIndex)
                is ReadingDividerPlacement.InsideSection ->
                    dividerPlacement.groupIdx.coerceIn(0, groups.lastIndex)
                null -> 0
            }
        }
        return findGroupIndexForRow(rowIndex)
    }

    private fun binarySearchGroupByChapter(chapterIndex: Int): Int {
        var low = 0
        var high = groups.lastIndex
        while (low <= high) {
            val mid = (low + high) ushr 1
            val current = groups[mid].chapterIndex
            when {
                current < chapterIndex -> low = mid + 1
                current > chapterIndex -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }
}

internal fun buildSearchResultRowIndex(
    groups: List<ChapterSearchGroup>,
    currentChapterIndex: Int,
    currentChapterProgress: Float
): SearchResultRowIndex {
    if (groups.isEmpty()) {
        return SearchResultRowIndex(
            groups = emptyList(),
            groupHeaderRows = IntArray(0),
            dividerPlacement = null,
            dividerRowIndex = -1,
            totalRows = 0
        )
    }
    val placement = resolveReadingDividerPlacement(groups, currentChapterIndex, currentChapterProgress)
    val groupHeaderRows = IntArray(groups.size)
    var cursor = 0
    var dividerRow = -1

    for (groupIdx in groups.indices) {
        if (placement is ReadingDividerPlacement.BetweenSections && placement.beforeGroupIdx == groupIdx) {
            dividerRow = cursor++
        }
        groupHeaderRows[groupIdx] = cursor
        cursor += 1 + groups[groupIdx].matchCount
        if (placement is ReadingDividerPlacement.InsideSection && placement.groupIdx == groupIdx) {
            dividerRow = groupHeaderRows[groupIdx] + 1 + placement.splitBeforeLocalIdx
            cursor += 1
        }
    }
    if (placement is ReadingDividerPlacement.BetweenSections && placement.beforeGroupIdx >= groups.size) {
        dividerRow = cursor++
    }
    return SearchResultRowIndex(
        groups = groups,
        groupHeaderRows = groupHeaderRows,
        dividerPlacement = placement,
        dividerRowIndex = dividerRow,
        totalRows = cursor
    )
}

private fun resolveReadingDividerPlacement(
    groups: List<ChapterSearchGroup>,
    currentChapterIndex: Int,
    currentChapterProgress: Float
): ReadingDividerPlacement {
    var low = 0
    var high = groups.lastIndex
    while (low <= high) {
        val mid = (low + high) ushr 1
        val midChapter = groups[mid].chapterIndex
        when {
            midChapter < currentChapterIndex -> low = mid + 1
            midChapter > currentChapterIndex -> high = mid - 1
            else -> {
                val matches = groups[mid].matches
                if (matches.isNullOrEmpty()) {
                    return ReadingDividerPlacement.BetweenSections(mid)
                }
                val threshold = currentChapterProgress + SearchSheetTokens.READING_PROGRESS_EPSILON
                val firstAfterIdx = matches.indexOfFirst { it.chapterProgress > threshold }
                return when {
                    firstAfterIdx < 0 -> ReadingDividerPlacement.BetweenSections(mid + 1)
                    firstAfterIdx == 0 -> ReadingDividerPlacement.BetweenSections(mid)
                    else -> ReadingDividerPlacement.InsideSection(mid, firstAfterIdx)
                }
            }
        }
    }
    return ReadingDividerPlacement.BetweenSections(low)
}

// endregion
