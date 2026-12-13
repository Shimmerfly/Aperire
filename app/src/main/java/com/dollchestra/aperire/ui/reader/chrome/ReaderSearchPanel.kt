package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

private val SEARCH_RESULTS_MAX_HEIGHT = 220.dp
private val SEARCH_BADGE_SHAPE = RoundedCornerShape(8.dp)

@Composable
fun ReaderSearchPanel(
    searchState: BookSearchState,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSelectMatch: (BookSearchMatch) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val hasQuery = searchState.query.trim().isNotEmpty()
    val activeIndex = remember(searchState.results, searchState.activeMatch) {
        val active = searchState.activeMatch ?: return@remember -1
        searchState.results.indexOf(active)
    }

    LaunchedEffect(Unit) {
        if (searchState.query.isBlank()) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChromePanelHeader(
            title = stringResource(R.string.reader_action_search),
            icon = AperireIcons.Search,
            badges = {
                if (hasQuery) {
                    val statusText = when {
                        searchState.isSearching -> pluralStringResource(
                            R.plurals.reader_search_progress,
                            searchState.totalChapters,
                            searchState.searchedChapters,
                            searchState.totalChapters
                        )
                        activeIndex >= 0 -> pluralStringResource(
                            R.plurals.reader_search_active_position,
                            searchState.results.size,
                            activeIndex + 1,
                            searchState.results.size
                        )
                        searchState.hasMoreTruncated -> pluralStringResource(
                            R.plurals.reader_search_results_truncated,
                            searchState.results.size,
                            searchState.results.size
                        )
                        else -> pluralStringResource(
                            R.plurals.reader_search_results_count,
                            searchState.results.size,
                            searchState.results.size
                        )
                    }
                    ChromePanelBadge(
                        text = statusText,
                    )
                }
            }
        )

        SearchInputField(
            query = searchState.query,
            onQueryChange = onQueryChange,
            onSubmit = {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                onSubmitQuery(searchState.query)
            },
            onClear = onClearQuery,
            focusRequester = focusRequester
        )

        AnimatedVisibility(
            visible = searchState.isSearching,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val progress = if (searchState.totalChapters > 0) {
                (searchState.searchedChapters.toFloat() / searchState.totalChapters.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PillShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }

        if (hasQuery && searchState.skippedUncachedChapters > 0) {
            Text(
                text = pluralStringResource(
                    R.plurals.reader_search_cached_only_hint,
                    searchState.skippedUncachedChapters,
                    searchState.skippedUncachedChapters
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (hasQuery) {
            when {
                !searchState.isSearching && searchState.results.isEmpty() -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.reader_search_no_results_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.reader_search_no_results_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                searchState.results.isNotEmpty() -> {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = SEARCH_RESULTS_MAX_HEIGHT)
                    ) {
                        itemsIndexed(
                            items = searchState.results,
                            key = { index, match ->
                                "${match.chapterIndex}_${match.blockIndex}_${match.matchStartInSnippet}_$index"
                            }
                        ) { index, match ->
                            SearchMatchCard(
                                index = index,
                                match = match,
                                isActive = index == activeIndex,
                                onClick = {
                                    focusManager.clearFocus(force = true)
                                    keyboardController?.hide()
                                    onSelectMatch(match)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchInputField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 4.dp)
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.reader_search_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            if (query.isNotEmpty()) {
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
private fun SearchMatchCard(
    index: Int,
    match: BookSearchMatch,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    val annotatedSnippet = remember(match.snippet, match.matchStartInSnippet, match.matchEndInSnippet, highlightBg, highlightFg) {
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

    Surface(
        onClick = onClick,
        shape = ExpressiveShapes.medium,
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
        },
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "#${index + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = match.chapterTitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = SEARCH_BADGE_SHAPE,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        text = "$chapterProgressPercent%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Text(
                text = annotatedSnippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
