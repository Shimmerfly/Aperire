package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchNavigator
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchScope
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ChapterSearchGroup
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipSurfaceStyle
import com.dollchestra.aperire.ui.designsystem.kit.AperireChipTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireFilterChip
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerMotion
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.DockMetrics
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.expressiveSegmentedShapes
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireShadowLevel
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.aperireDropShadow
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// region 1. 对外入口（大视口弹窗与沉浸态迷你栏）

private object SearchSheetTokens {
    val HistoryChipShape = PillShape
    val OptionToggleShape = RoundedCornerShape(10.dp)
    const val LOCATE_FAB_MIN_ITEMS = 12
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
    onRequestChapterMatches: (Int) -> Unit,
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
        immersiveSystemBars = true,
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
                .navigationBarsPadding()
                .imePadding()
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
    onRequestChapterMatches: (Int) -> Unit,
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

    val dividerPlacement = remember(
        searchState.chapterGroups,
        currentChapterIndex,
        currentChapterProgress
    ) {
        resolveReadingDividerPlacement(
            groups = searchState.chapterGroups,
            currentChapterIndex = currentChapterIndex,
            currentChapterProgress = currentChapterProgress
        )
    }
    val dividerListIdx = remember(searchState.chapterGroups, dividerPlacement) {
        resolveDividerListIndex(searchState.chapterGroups, dividerPlacement)
    }
    val readingAnchorListIdx = remember(dividerListIdx) {
        if (dividerListIdx > 0) dividerListIdx - 1 else dividerListIdx
    }
    val activeMatchListIdx = remember(searchState.chapterGroups, searchState.activeMatch, dividerPlacement) {
        resolveActiveMatchListIndex(searchState.chapterGroups, searchState.activeMatch, dividerPlacement)
    }
    val searchSessionKey = Triple(searchState.effectiveQuery, searchState.options, currentChapterIndex)
    var userScrolledList by remember(searchSessionKey) { mutableStateOf(false) }

    SearchResultsAutoAnchorEffect(
        listState = listState,
        searchSessionKey = searchSessionKey,
        readingAnchorListIdx = readingAnchorListIdx,
        activeMatchListIdx = activeMatchListIdx,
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
            SearchSummaryRow(searchState = searchState)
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
                        }
                    )
                }
                searchState.isSearching && !searchState.hasResults -> {
                    SearchScanningSection()
                }
                !searchState.isSearching && !searchState.hasResults -> {
                    SearchEmptyResultsSection(
                        isCurrentChapterOnly = searchState.options.scope == BookSearchScope.CurrentChapter,
                        onSearchWholeBook = {
                            haptics.click()
                            onUpdateOptions(searchState.options.copy(scope = BookSearchScope.WholeBook))
                        }
                    )
                }
                else -> {
                    SearchResultsList(
                        searchState = searchState,
                        dividerPlacement = dividerPlacement,
                        dividerListIdx = dividerListIdx,
                        readingAnchorListIdx = readingAnchorListIdx,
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
    readingAnchorListIdx: Int,
    activeMatchListIdx: Int,
    hasResults: Boolean,
    userScrolledList: Boolean,
    onUserScroll: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val latestOnUserScroll by rememberUpdatedState(onUserScroll)
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    LaunchedEffect(listState, searchSessionKey) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !isProgrammaticScroll) {
                latestOnUserScroll()
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
            }
        }
    }

    LaunchedEffect(
        searchSessionKey,
        readingAnchorListIdx,
        activeMatchListIdx,
        hasResults
    ) {
        if (userScrolledList || !hasResults) return@LaunchedEffect
        val targetIdx = if (activeMatchListIdx >= 0) activeMatchListIdx else readingAnchorListIdx
        if (targetIdx >= 0 && listState.firstVisibleItemIndex != targetIdx) {
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(targetIdx)
            } finally {
                isProgrammaticScroll = false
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

// region 2. 输入栏、范围开关与分布轨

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
    searchState: BookSearchState,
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
            if (searchState.isSearching) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
            }
            AperireTickerText(
                text = pluralStringResource(
                    R.plurals.reader_search_results_count,
                    searchState.totalMatchCount,
                    searchState.totalMatchCount
                ),
                numericAnchor = searchState.totalMatchCount.toDouble(),
                motion = AperireTickerMotion.Snappy,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                label = "reader_search_summary_ticker"
            )
        }

        if (searchState.skippedUncachedChapters > 0) {
            val cachedTotal = searchState.cachedChapterCount + searchState.skippedUncachedChapters
            Surface(
                shape = PillShape,
                color = defaultSegmentedContainerColor()
            ) {
                Text(
                    text = stringResource(
                        R.string.reader_search_cached_progress,
                        searchState.cachedChapterCount,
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

// region 3. 历史记录、空状态与按章分组列表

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
    searchState: BookSearchState,
    dividerPlacement: ReadingDividerPlacement?,
    dividerListIdx: Int,
    readingAnchorListIdx: Int,
    listState: LazyListState,
    onRequestChapterMatches: (Int) -> Unit,
    onSelectMatch: (BookSearchMatch) -> Unit,
    onLocateAnchor: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnRequestChapterMatches by rememberUpdatedState(onRequestChapterMatches)
    val totalCount = searchState.totalMatchCount
    val showLocateFab by remember(totalCount, dividerListIdx, listState) {
        derivedStateOf {
            if (totalCount < SearchSheetTokens.LOCATE_FAB_MIN_ITEMS || dividerListIdx < 0) {
                return@derivedStateOf false
            }
            val visibleIndices = listState.layoutInfo.visibleItemsInfo
            if (visibleIndices.isEmpty()) return@derivedStateOf false
            val first = visibleIndices.first().index
            val last = visibleIndices.last().index
            dividerListIdx !in first..last
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(AperireListSpacing.SegmentedItemGap),
            modifier = Modifier.fillMaxSize()
        ) {
            searchState.chapterGroups.forEachIndexed { groupIdx, group ->
                val dividerBeforeSection = dividerPlacement is ReadingDividerPlacement.BetweenSections &&
                    dividerPlacement.beforeGroupIdx == groupIdx
                if (dividerBeforeSection) {
                    item(key = "reading_pos_divider", contentType = "search_reading_divider") {
                        SearchReadingPositionDivider(
                            modifier = if (groupIdx > 0) Modifier.padding(top = AperireListSpacing.BlockGap) else Modifier
                        )
                    }
                }

                item(
                    key = "sec_${group.chapterIndex}",
                    contentType = "search_section_header"
                ) {
                    SectionHeader(
                        title = group.chapterTitle,
                        modifier = if (groupIdx == 0 || dividerBeforeSection) {
                            Modifier
                        } else {
                            Modifier.padding(top = AperireListSpacing.BlockGap)
                        }
                    )
                }

                val count = group.matchCount
                val matches = group.matches
                val splitIdx = (dividerPlacement as? ReadingDividerPlacement.InsideSection)
                    ?.takeIf { it.groupIdx == groupIdx }
                    ?.splitBeforeLocalIdx

                if (splitIdx != null && splitIdx in 1 until count) {
                    items(
                        count = splitIdx,
                        key = { localIdx -> "m_${group.chapterIndex}_$localIdx" },
                        contentType = { if (matches != null) "search_match" else "search_placeholder" }
                    ) { localIdx ->
                        SearchMatchSlot(
                            group = group,
                            matches = matches,
                            localIdx = localIdx,
                            indexInSegment = localIdx,
                            segmentSize = splitIdx,
                            activeMatch = searchState.activeMatch,
                            effectiveQuery = searchState.effectiveQuery,
                            options = searchState.options,
                            onRequestChapterMatches = latestOnRequestChapterMatches,
                            onSelectMatch = onSelectMatch
                        )
                    }

                    item(key = "reading_pos_divider", contentType = "search_reading_divider") {
                        SearchReadingPositionDivider()
                    }

                    val afterCount = count - splitIdx
                    items(
                        count = afterCount,
                        key = { offset -> "m_${group.chapterIndex}_${splitIdx + offset}" },
                        contentType = { if (matches != null) "search_match" else "search_placeholder" }
                    ) { offset ->
                        val localIdx = splitIdx + offset
                        SearchMatchSlot(
                            group = group,
                            matches = matches,
                            localIdx = localIdx,
                            indexInSegment = offset,
                            segmentSize = afterCount,
                            activeMatch = searchState.activeMatch,
                            effectiveQuery = searchState.effectiveQuery,
                            options = searchState.options,
                            onRequestChapterMatches = latestOnRequestChapterMatches,
                            onSelectMatch = onSelectMatch
                        )
                    }
                } else {
                    items(
                        count = count,
                        key = { localIdx -> "m_${group.chapterIndex}_$localIdx" },
                        contentType = { if (matches != null) "search_match" else "search_placeholder" }
                    ) { localIdx ->
                        SearchMatchSlot(
                            group = group,
                            matches = matches,
                            localIdx = localIdx,
                            indexInSegment = localIdx,
                            segmentSize = count,
                            activeMatch = searchState.activeMatch,
                            effectiveQuery = searchState.effectiveQuery,
                            options = searchState.options,
                            onRequestChapterMatches = latestOnRequestChapterMatches,
                            onSelectMatch = onSelectMatch
                        )
                    }
                }
            }

            if (dividerPlacement is ReadingDividerPlacement.BetweenSections &&
                dividerPlacement.beforeGroupIdx >= searchState.chapterGroups.size
            ) {
                item(key = "reading_pos_divider", contentType = "search_reading_divider") {
                    SearchReadingPositionDivider(modifier = Modifier.padding(top = AperireListSpacing.BlockGap))
                }
            }
        }

        AnimatedVisibility(
            visible = showLocateFab,
            enter = fadeIn(MotionTokens.smoothPlacement()) + scaleIn(MotionTokens.bouncyInteractive(), initialScale = 0.85f),
            exit = fadeOut(MotionTokens.smoothPlacement()) + scaleOut(MotionTokens.smoothPlacement(), targetScale = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 12.dp, end = 4.dp)
        ) {
            Surface(
                onClick = {
                    if (readingAnchorListIdx >= 0) onLocateAnchor(readingAnchorListIdx)
                },
                shape = PillShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                tonalElevation = 4.dp,
                modifier = Modifier.aperireDropShadow(shape = PillShape, level = AperireShadowLevel.Panel)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = AperireIcons.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.reader_search_locate_current),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchMatchSlot(
    group: ChapterSearchGroup,
    matches: List<BookSearchMatch>?,
    localIdx: Int,
    indexInSegment: Int,
    segmentSize: Int,
    activeMatch: BookSearchMatch?,
    effectiveQuery: String,
    options: BookSearchOptions,
    onRequestChapterMatches: (Int) -> Unit,
    onSelectMatch: (BookSearchMatch) -> Unit
) {
    val latestOnRequestChapterMatches by rememberUpdatedState(onRequestChapterMatches)
    val match = matches?.getOrNull(localIdx)
    if (match != null) {
        SearchMatchItem(
            match = match,
            isActive = activeMatch == match,
            indexInGroup = indexInSegment,
            groupSize = segmentSize,
            onClick = { onSelectMatch(match) }
        )
    } else {
        LaunchedEffect(group.chapterIndex, effectiveQuery, options) {
            latestOnRequestChapterMatches(group.chapterIndex)
        }
        SearchMatchPlaceholderItem(
            indexInGroup = indexInSegment,
            groupSize = segmentSize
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchMatchPlaceholderItem(
    indexInGroup: Int,
    groupSize: Int,
    modifier: Modifier = Modifier
) {
    val baseShapes = ListItemDefaults.expressiveSegmentedShapes(
        index = indexInGroup,
        count = groupSize
    )
    ExpressiveSegmentedListItem(
        onClick = null,
        shapes = baseShapes,
        modifier = modifier,
        content = {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.height(22.dp)
            ) {
                LoadingIndicator(modifier = Modifier.size(16.dp))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchMatchItem(
    match: BookSearchMatch,
    isActive: Boolean,
    indexInGroup: Int,
    groupSize: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val highlightBg = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val highlightFg = if (isActive) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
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
    val baseShapes = ListItemDefaults.expressiveSegmentedShapes(
        index = indexInGroup,
        count = groupSize
    )
    val itemShapes = remember(baseShapes) {
        baseShapes.copy(selectedShape = baseShapes.shape)
    }

    ExpressiveSegmentedListItem(
        onClick = onClick,
        selected = isActive,
        shapes = itemShapes,
        modifier = modifier,
        trailingContent = {
            Text(
                text = "$chapterProgressPercent%",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (isActive) {
                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        },
        content = {
            Text(
                text = annotatedSnippet,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

private sealed interface ReadingDividerPlacement {
    data class BetweenSections(val beforeGroupIdx: Int) : ReadingDividerPlacement
    data class InsideSection(val groupIdx: Int, val splitBeforeLocalIdx: Int) : ReadingDividerPlacement
}

private fun resolveReadingDividerPlacement(
    groups: List<ChapterSearchGroup>,
    currentChapterIndex: Int,
    currentChapterProgress: Float
): ReadingDividerPlacement? {
    if (groups.isEmpty()) return null
    val exactGroupIdx = groups.indexOfFirst { it.chapterIndex == currentChapterIndex }
    if (exactGroupIdx >= 0) {
        val group = groups[exactGroupIdx]
        val matches = group.matches
        if (matches.isNullOrEmpty()) {
            return ReadingDividerPlacement.BetweenSections(exactGroupIdx)
        }
        val firstAfterIdx = matches.indexOfFirst { it.chapterProgress > currentChapterProgress + 0.005f }
        return when {
            firstAfterIdx < 0 -> ReadingDividerPlacement.BetweenSections(exactGroupIdx + 1)
            firstAfterIdx == 0 -> ReadingDividerPlacement.BetweenSections(exactGroupIdx)
            else -> ReadingDividerPlacement.InsideSection(exactGroupIdx, firstAfterIdx)
        }
    }
    val firstChapterAfter = groups.indexOfFirst { it.chapterIndex > currentChapterIndex }
    return if (firstChapterAfter >= 0) {
        ReadingDividerPlacement.BetweenSections(firstChapterAfter)
    } else {
        ReadingDividerPlacement.BetweenSections(groups.size)
    }
}

private fun resolveDividerListIndex(
    groups: List<ChapterSearchGroup>,
    placement: ReadingDividerPlacement?
): Int = when (placement) {
    null -> -1
    is ReadingDividerPlacement.BetweenSections -> {
        var cursor = 0
        val limit = placement.beforeGroupIdx.coerceIn(0, groups.size)
        for (i in 0 until limit) {
            cursor += 1 + groups[i].matchCount
        }
        cursor
    }
    is ReadingDividerPlacement.InsideSection -> {
        var cursor = 0
        for (i in 0 until placement.groupIdx.coerceIn(0, groups.size)) {
            cursor += 1 + groups[i].matchCount
        }
        cursor + 1 + placement.splitBeforeLocalIdx
    }
}

private fun resolveActiveMatchListIndex(
    groups: List<ChapterSearchGroup>,
    activeMatch: BookSearchMatch?,
    dividerPlacement: ReadingDividerPlacement?
): Int {
    if (activeMatch == null) return -1
    var cursor = 0
    for (groupIdx in groups.indices) {
        if (dividerPlacement is ReadingDividerPlacement.BetweenSections &&
            dividerPlacement.beforeGroupIdx == groupIdx
        ) {
            cursor += 1
        }
        val group = groups[groupIdx]
        if (group.chapterIndex == activeMatch.chapterIndex) {
            val localIdx = activeMatch.occurrenceIndexInChapter.coerceIn(0, (group.matchCount - 1).coerceAtLeast(0))
            val extraDivider = if (dividerPlacement is ReadingDividerPlacement.InsideSection &&
                dividerPlacement.groupIdx == groupIdx &&
                localIdx >= dividerPlacement.splitBeforeLocalIdx
            ) {
                1
            } else {
                0
            }
            return cursor + 1 + localIdx + extraDivider
        }
        cursor += 1 + group.matchCount
        if (dividerPlacement is ReadingDividerPlacement.InsideSection && dividerPlacement.groupIdx == groupIdx) {
            cursor += 1
        }
    }
    return -1
}

// endregion
