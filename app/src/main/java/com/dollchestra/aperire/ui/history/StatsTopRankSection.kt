package com.dollchestra.aperire.ui.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.currentAperireAdaptiveLayout
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroup
import com.dollchestra.aperire.ui.designsystem.kit.ButtonGroupVariant
import com.dollchestra.aperire.ui.designsystem.kit.DirectionalSwitchContent
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape

// region 1. 排行区块入口

private object StatsTopRankDefaults {
    val HorizontalPadding = 16.dp
    val SectionTopGap = 10.dp
    val HeaderGap = 4.dp
    val ListTopGap = 10.dp
    val CoverWidth = 46.dp
    val SubBookCoverWidth = 38.dp
    val CoverTextSpacing = 12.dp
    val MainRowPadding = PaddingValues(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 16.dp)
    val SubRowPadding = PaddingValues(start = 8.dp, top = 7.dp, bottom = 7.dp, end = 16.dp)
    val CollageTilePadding = 2.dp
    val CollageTileSpacing = 2.dp
    val CollageTileCorner = 2.dp
    val OuterCorner = 16.dp
    val InnerCorner = 4.dp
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
) {
    item(key = "stats_rank_header", contentType = "stats_rank_header") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsTopRankDefaults.HorizontalPadding)
                .padding(top = StatsTopRankDefaults.SectionTopGap, bottom = StatsTopRankDefaults.ListTopGap),
        ) {
            SectionHeader(title = stringResource(R.string.stats_section_rankings))
            Spacer(modifier = Modifier.height(StatsTopRankDefaults.HeaderGap))
            ButtonGroup(
                items = StatsRankDimension.entries,
                selectedItem = selectedDimension,
                onItemSelected = onSelectDimension,
                variant = ButtonGroupVariant.Scrollable,
                minItemWidth = StatsTopRankDefaults.MinTabWidth,
                modifier = Modifier.fillMaxWidth(),
                itemLabel = { stringResource(it.labelRes) },
            )
        }
    }

    item(key = "stats_rank_content", contentType = "stats_rank_content") {
        DirectionalSwitchContent(
            targetState = selectedDimension,
            orderedItems = StatsRankDimension.entries,
            label = "stats_rank_dimension_transition",
            modifier = Modifier.fillMaxWidth(),
        ) { dimension ->
            when (dimension) {
                StatsRankDimension.Books -> {
                    BookRankList(
                        books = rankings.topBooks,
                        skeuomorphicCover = skeuomorphicCover,
                        onOpenBookDetail = onOpenBookDetail,
                        onRequestPurgeBook = onRequestPurgeBook,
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
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
) {
    val isExpanded = currentAperireAdaptiveLayout().isExpanded
    when {
        books.isEmpty() -> {
            StatsRankEmptyCard(
                message = stringResource(R.string.stats_rank_empty_books),
                modifier = Modifier.padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
            )
        }
        isExpanded && books.size > 1 -> {
            BookRankTwoColumnGrid(
                books = books,
                skeuomorphicCover = skeuomorphicCover,
                onOpenBookDetail = onOpenBookDetail,
                onRequestPurgeBook = onRequestPurgeBook,
            )
        }
        else -> {
            val totalCount = books.size
            Column(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
            ) {
                books.forEachIndexed { index, item ->
                    BookRankRow(
                        item = item,
                        shape = segmentedShape(
                            index = index,
                            count = totalCount,
                            outerCorner = StatsTopRankDefaults.OuterCorner,
                            innerCorner = StatsTopRankDefaults.InnerCorner,
                        ),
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
        }
    }
}

@Composable
private fun BookRankTwoColumnGrid(
    books: List<BookReadingRankItem>,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
) {
    val rows = remember(books) { books.chunked(2) }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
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
                            shape = CardShape,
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
            modifier = Modifier.padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
        )
        return
    }

    val expandedIndex = groups.indexOfFirst { it.key == expandedGroupKey && it.books.isNotEmpty() }
    val lastGroupIndex = groups.lastIndex

    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StatsTopRankDefaults.HorizontalPadding),
    ) {
        groups.forEachIndexed { index, group ->
            val isExpanded = index == expandedIndex
            val isSegmentTop = isExpanded || index == 0 || (expandedIndex != -1 && index - 1 == expandedIndex)
            val isSegmentBottom = !isExpanded &&
                (index == lastGroupIndex || (expandedIndex != -1 && index + 1 == expandedIndex))

            Column(modifier = Modifier.fillMaxWidth()) {
                GroupRankHeaderRow(
                    group = group,
                    isSeries = isSeries,
                    isExpanded = isExpanded,
                    isSegmentTop = isSegmentTop,
                    isSegmentBottom = isSegmentBottom,
                    skeuomorphicCover = skeuomorphicCover,
                    onClick = { onToggleGroup(group.key) },
                )

                if (group.books.isNotEmpty()) {
                    // 由 AnimatedVisibility 在父级 Column 内逐帧收缩真实高度，避免 LazyColumn 增删项引发的滚回与图层遮盖
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically(
                            animationSpec = MotionTokens.smoothPlacement(),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat),
                        exit = shrinkVertically(
                            animationSpec = MotionTokens.smoothPlacement(),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat),
                    ) {
                        val segmentCount = 1 + group.books.size
                        Column(
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = ListItemDefaults.SegmentedGap),
                        ) {
                            group.books.forEachIndexed { subIndex, subBook ->
                                val context = LocalContext.current
                                GroupExpandedBookRow(
                                    item = subBook,
                                    isSeries = isSeries,
                                    shape = segmentedShape(
                                        index = subIndex + 1,
                                        count = segmentCount,
                                        outerCorner = StatsTopRankDefaults.OuterCorner,
                                        innerCorner = StatsTopRankDefaults.InnerCorner,
                                    ),
                                    skeuomorphicCover = skeuomorphicCover,
                                    onClick = { onOpenBookDetail(subBook.book.id) },
                                    onRequestPurge = if (subBook.book.isArchived) {
                                        { onRequestPurgeBook(subBook.book) }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.onPressDownPrewarm(
                                        onPressDown = { AppWarmupCoordinator.prewarmBookDetail(context, subBook.book.id) },
                                        guardScroll = true,
                                    ),
                                )
                            }
                        }
                    }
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
    shape: Shape,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    onRequestPurge: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    RankRowSurface(
        shape = shape,
        contentPadding = StatsTopRankDefaults.MainRowPadding,
        onClick = onClick,
        leading = {
            BookCover(
                book = item.book,
                skeuomorphic = skeuomorphicCover,
                isOpeningAsCover = false,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            )
        },
        title = item.book.title,
        titleStyle = MaterialTheme.typography.bodyLarge,
        titleWeight = FontWeight.SemiBold,
        meta = formatRankMeta(item.totalDurationMs, item.sessionCount),
        trailing = onRequestPurge?.let { purgeAction ->
            { RemovedBookTrailingActions(onRequestPurge = purgeAction) }
        },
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
    isSegmentTop: Boolean,
    isSegmentBottom: Boolean,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val coverBooks = remember(group.books) { group.books.map { it.book } }

    val topCornerDp by animateDpAsState(
        targetValue = if (isSegmentTop) StatsTopRankDefaults.OuterCorner else StatsTopRankDefaults.InnerCorner,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "group_rank_top_corner",
    )
    val bottomCornerDp by animateDpAsState(
        targetValue = if (isSegmentBottom) StatsTopRankDefaults.OuterCorner else StatsTopRankDefaults.InnerCorner,
        animationSpec = MotionTokens.smoothPlacement(),
        label = "group_rank_bottom_corner",
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = MotionTokens.SmoothPlacementFloat,
        label = "group_rank_arrow_rotation",
    )

    val allSeriesCompleted = isSeries &&
        group.libraryBookCount > 0 &&
        group.completedBookCount >= group.libraryBookCount

    RankRowSurface(
        // 底层交付直角并在 Draw 阶段执行动态圆角裁剪，避免动态分组切换时产生重组闪烁
        shape = RectangleShape,
        contentPadding = StatsTopRankDefaults.MainRowPadding,
        onClick = onClick,
        leading = {
            BookCoverCollage(
                books = coverBooks,
                skeuomorphic = skeuomorphicCover,
                tilePadding = StatsTopRankDefaults.CollageTilePadding,
                tileSpacing = StatsTopRankDefaults.CollageTileSpacing,
                tileCorner = StatsTopRankDefaults.CollageTileCorner,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            )
        },
        title = group.name,
        titleStyle = MaterialTheme.typography.bodyLarge,
        titleWeight = FontWeight.SemiBold,
        meta = formatRankMeta(group.totalDurationMs, group.sessionCount),
        trailing = {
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

                Icon(
                    imageVector = AperireIcons.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.outline,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = arrowRotation },
                )
            }
        },
        modifier = modifier.graphicsLayer {
            val topPx = with(density) { topCornerDp.toPx().coerceAtLeast(0f) }
            val bottomPx = with(density) { bottomCornerDp.toPx().coerceAtLeast(0f) }
            shape = RoundedCornerShape(
                topStart = topPx,
                topEnd = topPx,
                bottomStart = bottomPx,
                bottomEnd = bottomPx,
            )
            clip = true
        },
    )
}

@Composable
private fun GroupExpandedBookRow(
    item: BookReadingRankItem,
    isSeries: Boolean,
    shape: Shape,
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

    RankRowSurface(
        shape = shape,
        contentPadding = StatsTopRankDefaults.SubRowPadding,
        onClick = onClick,
        leading = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(StatsTopRankDefaults.CoverWidth),
            ) {
                BookCover(
                    book = item.book,
                    skeuomorphic = skeuomorphicCover,
                    isOpeningAsCover = false,
                    modifier = Modifier.width(StatsTopRankDefaults.SubBookCoverWidth),
                )
            }
        },
        title = displayTitle,
        titleStyle = MaterialTheme.typography.bodyMedium,
        titleWeight = FontWeight.Medium,
        meta = formatRankMeta(item.totalDurationMs, item.sessionCount),
        trailing = onRequestPurge?.let { purgeAction ->
            { RemovedBookTrailingActions(onRequestPurge = purgeAction) }
        },
        modifier = modifier,
    )
}

@Composable
private fun RemovedBookTrailingActions(
    onRequestPurge: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            shape = PillShape,
            color = colorScheme.surfaceContainerHighest,
        ) {
            Text(
                text = stringResource(R.string.book_removed_from_shelf_badge),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        IconButton(
            onClick = onRequestPurge,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = AperireIcons.Delete,
                contentDescription = stringResource(R.string.book_purge_record_action),
                tint = colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun RankRowSurface(
    shape: Shape,
    contentPadding: PaddingValues,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    title: String,
    titleStyle: TextStyle,
    titleWeight: FontWeight,
    meta: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        onClick = onClick,
        shape = shape,
        color = defaultSegmentedContainerColor(),
        contentColor = colorScheme.onSurface,
        interactionSource = interactionSource,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StatsTopRankDefaults.CoverTextSpacing),
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
        ) {
            leading()
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style = titleStyle,
                    fontWeight = titleWeight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) {
                trailing()
            }
        }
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

@Composable
private fun formatRankMeta(durationMs: Long, sessionCount: Int): String {
    val durationText = formatReadingDuration(durationMs)
    val sessionsText = pluralStringResource(R.plurals.stats_rank_sessions, sessionCount, sessionCount)
    return stringResource(R.string.stats_rank_meta_duration_sessions, durationText, sessionsText)
}

// endregion
