package com.dollchestra.aperire.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.AppWarmupCoordinator
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.stats.BookReadingRankItem
import com.dollchestra.aperire.domain.stats.GroupReadingRankItem
import com.dollchestra.aperire.domain.stats.PeriodReadingRankings
import com.dollchestra.aperire.domain.stats.StatsRankDimension
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.BookCoverCollage
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.AperireDirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.AperireExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireSwitchTransition
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout

// region 1. 排行区块入口

private object StatsTopRankDefaults {
    val HorizontalPadding = 16.dp
    val SectionTopGap = 10.dp
    val HeaderGap = 4.dp
    val ListTopGap = 10.dp
    val CoverWidth = 46.dp
    val SubBookCoverWidth = 38.dp
    val CollageTilePadding = 2.dp
    val CollageTileSpacing = 2.dp
    val CollageTileCorner = 2.dp
    val MinTabWidth = 56.dp
}

fun LazyListScope.statsTopRankItems(
    rankings: PeriodReadingRankings,
    selectedDimension: StatsRankDimension,
    onSelectDimension: (StatsRankDimension) -> Unit,
    expandedGroupKeyFor: (StatsRankDimension) -> String?,
    onToggleGroup: (StatsRankDimension, String) -> Unit,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit = {},
    onOpenAllBooks: (List<BookReadingRankItem>) -> Unit = {},
) {
    item(key = "stats_rank_header", contentType = "stats_rank_header") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsTopRankDefaults.HorizontalPadding)
                .padding(top = StatsTopRankDefaults.SectionTopGap, bottom = StatsTopRankDefaults.ListTopGap),
        ) {
            AperireSectionHeader(title = stringResource(R.string.stats_section_rankings))
            Spacer(modifier = Modifier.height(StatsTopRankDefaults.HeaderGap))
            AperireButtonGroup(
                items = StatsRankDimension.entries,
                selectedItem = selectedDimension,
                onSelectItem = onSelectDimension,
                variant = AperireButtonGroupVariant.Scrollable,
                minItemWidth = StatsTopRankDefaults.MinTabWidth,
                modifier = Modifier.fillMaxWidth(),
                itemLabel = { stringResource(it.labelRes) },
            )
        }
    }

    item(key = "stats_rank_content", contentType = "stats_rank_content") {
        AperireDirectionalSwitchContent(
            targetState = selectedDimension,
            orderedItems = StatsRankDimension.entries,
            transition = AperireSwitchTransition.SharedAxis(clip = false),
            label = "stats_rank_dimension_transition",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
        ) { dimension ->
            when (dimension) {
                StatsRankDimension.Books -> {
                    BookRankList(
                        books = rankings.topBooks,
                        allBooks = rankings.allBooks,
                        skeuomorphicCover = skeuomorphicCover,
                        onOpenBookDetail = onOpenBookDetail,
                        onRequestPurgeBook = onRequestPurgeBook,
                        onOpenAllBooks = onOpenAllBooks,
                    )
                }

                StatsRankDimension.Creators -> {
                    GroupRankList(
                        groups = rankings.topCreators,
                        emptyMessageRes = R.string.stats_rank_empty_creators,
                        isSeries = false,
                        expandedGroupKey = expandedGroupKeyFor(StatsRankDimension.Creators),
                        onToggleGroup = { key -> onToggleGroup(StatsRankDimension.Creators, key) },
                        skeuomorphicCover = skeuomorphicCover,
                        onOpenBookDetail = onOpenBookDetail,
                        onRequestPurgeBook = onRequestPurgeBook,
                    )
                }

                StatsRankDimension.Series -> {
                    GroupRankList(
                        groups = rankings.topSeries,
                        emptyMessageRes = R.string.stats_rank_empty_series,
                        isSeries = true,
                        expandedGroupKey = expandedGroupKeyFor(StatsRankDimension.Series),
                        onToggleGroup = { key -> onToggleGroup(StatsRankDimension.Series, key) },
                        skeuomorphicCover = skeuomorphicCover,
                        onOpenBookDetail = onOpenBookDetail,
                        onRequestPurgeBook = onRequestPurgeBook,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BookRankList(
    books: List<BookReadingRankItem>,
    allBooks: List<BookReadingRankItem>,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
    onOpenAllBooks: (List<BookReadingRankItem>) -> Unit,
) {
    val isExpanded = currentAperireAdaptiveLayout().isExpanded
    val hasOverflow = allBooks.size > books.size
    when {
        books.isEmpty() -> {
            StatsRankEmptyCard(
                message = stringResource(R.string.stats_rank_empty_books),
            )
        }
        isExpanded && books.size > 1 -> {
            BookRankTwoColumnGrid(
                books = books,
                allBooks = allBooks,
                hasOverflow = hasOverflow,
                skeuomorphicCover = skeuomorphicCover,
                onOpenBookDetail = onOpenBookDetail,
                onRequestPurgeBook = onRequestPurgeBook,
                onOpenAllBooks = onOpenAllBooks,
            )
        }
        else -> {
            AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                items(books, key = { it.book.id }) { item ->
                    BookRankRow(
                        item = item,
                        skeuomorphicCover = skeuomorphicCover,
                        onClick = { onOpenBookDetail(item.book.id) },
                        onRequestPurge = if (item.book.isArchived) {
                            { onRequestPurgeBook(item.book) }
                        } else {
                            null
                        },
                    )
                }
                if (hasOverflow) {
                    item(key = "view_all_books") {
                        StatsViewAllBooksRow(
                            totalCount = allBooks.size,
                            onClick = { onOpenAllBooks(allBooks) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookRankTwoColumnGrid(
    books: List<BookReadingRankItem>,
    allBooks: List<BookReadingRankItem>,
    hasOverflow: Boolean,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
    onOpenAllBooks: (List<BookReadingRankItem>) -> Unit,
) {
    val rows = remember(books) { books.chunked(2) }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        rows.forEach { pair ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                pair.forEach { item ->
                    Box(modifier = Modifier.weight(1f)) {
                        BookRankRow(
                            item = item,
                            skeuomorphicCover = skeuomorphicCover,
                            onClick = { onOpenBookDetail(item.book.id) },
                            onRequestPurge = if (item.book.isArchived) {
                                { onRequestPurgeBook(item.book) }
                            } else {
                                null
                            },
                        )
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
        if (hasOverflow) {
            StatsViewAllBooksRow(
                totalCount = allBooks.size,
                onClick = { onOpenAllBooks(allBooks) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GroupRankList(
    groups: List<GroupReadingRankItem>,
    emptyMessageRes: Int,
    isSeries: Boolean,
    expandedGroupKey: String?,
    onToggleGroup: (String) -> Unit,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
) {
    if (groups.isEmpty()) {
        StatsRankEmptyCard(
            message = stringResource(emptyMessageRes),
        )
        return
    }

    AperireListGroup(
        modifier = Modifier.fillMaxWidth(),
    ) {
        groups.forEach { group ->
            val isExpanded = group.key == expandedGroupKey && group.books.isNotEmpty()
            accordionItem(
                key = group.key,
                expanded = isExpanded,
                header = {
                    GroupRankHeaderRow(
                        group = group,
                        isSeries = isSeries,
                        isExpanded = isExpanded,
                        skeuomorphicCover = skeuomorphicCover,
                        onClick = { onToggleGroup(group.key) },
                    )
                },
            ) {
                items(group.books, key = { it.book.id }) { subBook ->
                    GroupExpandedBookRow(
                        item = subBook,
                        isSeries = isSeries,
                        skeuomorphicCover = skeuomorphicCover,
                        onClick = { onOpenBookDetail(subBook.book.id) },
                        onRequestPurge = if (subBook.book.isArchived) {
                            { onRequestPurgeBook(subBook.book) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

// endregion

// region 2. 排行条目组件

@Composable
private fun BookRankRow(
    item: BookReadingRankItem,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    onRequestPurge: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    RankBookListItem(
        book = item.book,
        title = item.book.title,
        meta = formatStatsBookMeta(item.totalDurationMs, item.sessionCount),
        coverWidth = StatsTopRankDefaults.CoverWidth,
        titleWeight = FontWeight.SemiBold,
        skeuomorphicCover = skeuomorphicCover,
        onClick = onClick,
        onRequestPurge = onRequestPurge,
        modifier = modifier.onPressDownPrewarm(
            onPressDown = { AppWarmupCoordinator.prewarmBookDetail(context, item.book.id) },
            guardScroll = true,
        ),
    )
}

@Composable
private fun GroupRankHeaderRow(
    group: GroupReadingRankItem,
    isSeries: Boolean,
    isExpanded: Boolean,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val coverBooks = remember(group.books) { group.books.map { it.book } }

    val allSeriesCompleted = isSeries &&
        group.libraryBookCount > 0 &&
        group.completedBookCount >= group.libraryBookCount

    AperireListItem(
        onClick = onClick,
        leadingContent = {
            BookCoverCollage(
                books = coverBooks,
                skeuomorphic = skeuomorphicCover,
                tilePadding = StatsTopRankDefaults.CollageTilePadding,
                tileSpacing = StatsTopRankDefaults.CollageTileSpacing,
                tileCorner = StatsTopRankDefaults.CollageTileCorner,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            )
        },
        supportingContent = {
            Text(
                text = formatStatsBookMeta(group.totalDurationMs, group.sessionCount),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = PillShape,
                    color = if (allSeriesCompleted) colorScheme.primaryContainer else colorScheme.secondaryContainer,
                ) {
                    val badgeText = if (isSeries && group.completedBookCount > 0) {
                        pluralStringResource(
                            R.plurals.stats_rank_series_completed_ratio,
                            group.libraryBookCount,
                            group.completedBookCount,
                            group.libraryBookCount,
                        )
                    } else {
                        pluralStringResource(
                            R.plurals.stats_rank_book_count,
                            group.books.size,
                            group.books.size,
                        )
                    }
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (allSeriesCompleted) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                AperireExpandChevron(
                    expanded = isExpanded,
                    tint = colorScheme.outline,
                )
            }
        },
        modifier = modifier,
    ) {
        Text(
            text = group.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GroupExpandedBookRow(
    item: BookReadingRankItem,
    isSeries: Boolean,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    onRequestPurge: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val displayTitle = if (isSeries) {
        val pos = item.book.seriesPosition
        if (pos != null && pos > 0f) {
            val posText = if (pos % 1f == 0f) pos.toInt().toString() else pos.toString()
            stringResource(R.string.stats_rank_series_book_title, posText, item.book.title)
        } else {
            item.book.title
        }
    } else {
        item.book.title
    }

    StatsCompactBookRow(
        book = item.book,
        title = displayTitle,
        meta = formatStatsBookMeta(item.totalDurationMs, item.sessionCount),
        coverWidth = StatsTopRankDefaults.SubBookCoverWidth,
        leadingSlotWidth = StatsTopRankDefaults.CoverWidth,
        skeuomorphicCover = skeuomorphicCover,
        onClick = onClick,
        onRequestPurge = onRequestPurge,
        modifier = modifier,
    )
}

@Composable
private fun RankBookListItem(
    book: Book,
    title: String,
    meta: String,
    coverWidth: Dp,
    titleWeight: FontWeight,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    onRequestPurge: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    AperireListItem(
        onClick = onClick,
        minHeight = StatsCompactRowMinHeight,
        leadingContent = {
            BookCover(
                book = book,
                skeuomorphic = skeuomorphicCover,
                isOpeningAsCover = false,
                modifier = Modifier.width(coverWidth),
            )
        },
        supportingContent = {
            Text(
                text = meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = onRequestPurge?.let { purgeAction ->
            { RemovedBookTrailingActions(onRequestPurge = purgeAction) }
        },
        modifier = modifier,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = titleWeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// endregion

// region 3. 辅助微组件与空状态

@Composable
private fun StatsRankEmptyCard(
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 22.dp),
        )
    }
}

// endregion
