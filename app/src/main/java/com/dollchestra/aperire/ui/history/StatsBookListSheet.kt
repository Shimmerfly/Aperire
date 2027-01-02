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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.formatReadingDuration
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItemShapes
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.aperireListColors
import com.dollchestra.aperire.ui.designsystem.kit.aperireListShapes
import com.dollchestra.aperire.ui.designsystem.kit.currentListItemShapes
import com.dollchestra.aperire.ui.designsystem.kit.onPressDownPrewarm
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

internal object StatsBookListSheetDefaults {
    val HorizontalPadding = 16.dp
    val CoverWidth = 42.dp
}

internal val StatsCompactRowMinHeight = 48.dp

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
                verticalArrangement = Arrangement.spacedBy(AperireListSpacing.ItemGap),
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
                        shapes = aperireListShapes(index = index, count = totalCount),
                        coverWidth = StatsBookListSheetDefaults.CoverWidth,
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
    coverWidth: Dp,
    skeuomorphicCover: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shapes: AperireListItemShapes = currentListItemShapes(),
    leadingSlotWidth: Dp = coverWidth,
    progressPercent: Float? = null,
    onRequestPurge: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    AperireListItem(
        onClick = onClick,
        shapes = shapes,
        minHeight = StatsCompactRowMinHeight,
        leadingContent = {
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
        },
        supportingContent = {
            Text(
                text = meta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = when {
            onRequestPurge != null -> {
                { RemovedBookTrailingActions(onRequestPurge = onRequestPurge) }
            }
            progressPercent != null -> {
                {
                    val pct = (progressPercent.coerceIn(0f, 1f) * 100f).roundToInt()
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            text = stringResource(R.string.stats_progress_percent, pct),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            else -> null
        },
        modifier = modifier.onPressDownPrewarm(
            onPressDown = { AppWarmupCoordinator.prewarmBookDetail(context, book.id) },
            guardScroll = true,
        ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun StatsViewAllBooksRow(
    totalCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    AperireListItem(
        onClick = onClick,
        minHeight = StatsCompactRowMinHeight,
        colors = aperireListColors(contentColor = colorScheme.primary),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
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
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun RemovedBookTrailingActions(onRequestPurge: () -> Unit) {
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
internal fun formatStatsBookMeta(durationMs: Long, sessionCount: Int): String {
    if (sessionCount <= 0 && durationMs <= 0L) {
        return stringResource(R.string.stats_rank_meta_no_sessions)
    }
    val durationText = formatReadingDuration(durationMs)
    val sessionsText = pluralStringResource(R.plurals.stats_rank_sessions, sessionCount, sessionCount)
    return stringResource(R.string.stats_rank_meta_duration_sessions, durationText, sessionsText)
}
