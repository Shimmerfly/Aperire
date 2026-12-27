package com.dollchestra.aperire.ui.history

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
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
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.defaultSegmentedContainerColor
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.kit.segmentedShape
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

internal object StatsBookListSheetDefaults {
    val HorizontalPadding = 16.dp
    val OuterCorner = 16.dp
    val InnerCorner = 4.dp
    val CoverWidth = 42.dp
    val RowPadding = PaddingValues(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 14.dp)
}

@Immutable
internal data class StatsBookListSheetState(
    val title: String,
    val subtitle: String? = null,
    val books: List<BookReadingRankItem>,
    val showProgressBadge: Boolean = false,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StatsBookListSheet(
    state: StatsBookListSheetState,
    skeuomorphicCover: Boolean,
    onOpenBookDetail: (Long) -> Unit,
    onRequestPurgeBook: (Book) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val totalCount = state.books.size

    AperireModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StatsBookListSheetDefaults.HorizontalPadding),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!state.subtitle.isNullOrBlank()) {
                        Text(
                            text = state.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Surface(
                    shape = PillShape,
                    color = colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.stats_rank_book_count, totalCount, totalCount),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                itemsIndexed(
                    items = state.books,
                    key = { _, item -> item.book.id },
                ) { index, item ->
                    StatsCompactBookRow(
                        book = item.book,
                        title = item.book.title,
                        meta = formatStatsBookMeta(item.totalDurationMs, item.sessionCount),
                        shape = segmentedShape(
                            index = index,
                            count = totalCount,
                            outerCorner = StatsBookListSheetDefaults.OuterCorner,
                            innerCorner = StatsBookListSheetDefaults.InnerCorner,
                        ),
                        coverWidth = StatsBookListSheetDefaults.CoverWidth,
                        contentPadding = StatsBookListSheetDefaults.RowPadding,
                        skeuomorphicCover = skeuomorphicCover,
                        progressPercent = if (state.showProgressBadge) item.progressPercent else null,
                        onClick = {
                            onDismissRequest()
                            onOpenBookDetail(item.book.id)
                        },
                        onRequestPurge = if (item.book.isArchived) {
                            {
                                onDismissRequest()
                                onRequestPurgeBook(item.book)
                            }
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
internal fun StatsCompactBookRow(
    book: Book,
    title: String,
    meta: String,
    shape: Shape,
    coverWidth: Dp,
    contentPadding: PaddingValues,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingSlotWidth: Dp = coverWidth,
    progressPercent: Float? = null,
    onRequestPurge: (() -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    Surface(
        onClick = onClick,
        shape = shape,
        color = defaultSegmentedContainerColor(),
        contentColor = colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .onPressDownPrewarm(
                onPressDown = { AppWarmupCoordinator.prewarmBookDetail(context, book.id) },
                guardScroll = true,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.width(leadingSlotWidth),
            ) {
                BookCover(
                    book = book,
                    skeuomorphic = skeuomorphicCover,
                    isOpeningAsCover = false,
                    modifier = Modifier.width(coverWidth),
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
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

            if (onRequestPurge != null) {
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
            } else if (progressPercent != null) {
                val pct = (progressPercent.coerceIn(0f, 1f) * 100f).roundToInt()
                Surface(
                    shape = PillShape,
                    color = colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = stringResource(R.string.stats_progress_percent, pct),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun StatsViewAllBooksRow(
    totalCount: Int,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = shape,
        color = defaultSegmentedContainerColor(),
        contentColor = colorScheme.primary,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = pluralStringResource(R.plurals.stats_view_all_books, totalCount, totalCount),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = AperireIcons.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun formatStatsBookMeta(durationMs: Long, sessionCount: Int): String {
    val durationText = formatReadingDuration(durationMs)
    val sessionsText = pluralStringResource(R.plurals.stats_rank_sessions, sessionCount, sessionCount)
    return stringResource(R.string.stats_rank_meta_duration_sessions, durationText, sessionsText)
}
