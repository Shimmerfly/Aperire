package com.dollchestra.aperire.ui.reader.chrome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD
import com.dollchestra.aperire.ui.components.book.BookCoverArtwork
import com.dollchestra.aperire.ui.components.book.TocPane
import com.dollchestra.aperire.ui.components.book.TopNodeRail
import com.dollchestra.aperire.ui.components.book.flattenAllNodes
import com.dollchestra.aperire.ui.components.book.rememberTocNavigationState
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlin.math.roundToInt

private val RELATED_BOOK_ROW_SHAPE = RoundedCornerShape(14.dp)
private val RELATED_BOOK_COVER_SHAPE = RoundedCornerShape(8.dp)
private val ORBIT_TAB_SHAPE = RoundedCornerShape(6.dp)

enum class ReaderNavigationTab {
    Toc,
    Bookmarks,
    Books,
}

@Composable
fun ReaderNavigationSheet(
    initialTab: ReaderNavigationTab,
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDismiss: () -> Unit,
    activeAnchorId: String? = null,
    onEditBookmark: (Bookmark) -> Unit = {},
    onTogglePinBookmark: (Bookmark) -> Unit = {},
    onExportNotesMarkdown: () -> Unit = {},
    relatedBooks: List<Book> = emptyList(),
    currentBookId: Long = 0L,
    progressByBookId: Map<Long, ReadingProgress> = emptyMap(),
    onSelectBook: ((Long) -> Unit)? = null,
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        fixedHeightFraction = 0.85f,
        sideSheetEdge = AperireAdaptiveSheetEdge.Start,
        sideSheetWidth = AdaptiveBreakpoints.NavigationSideSheetWidth,
    ) {
        ReaderNavigationSheetContent(
            initialTab = initialTab,
            tocTree = tocTree,
            currentChapterIndex = currentChapterIndex,
            activeAnchorId = activeAnchorId,
            bookmarks = bookmarks,
            chapterByteOffsets = chapterByteOffsets,
            totalBytes = totalBytes,
            onSelectChapter = { index, anchor ->
                onSelectChapter(index, anchor)
                onDismiss()
            },
            onSelectBookmark = { bookmark ->
                onSelectBookmark(bookmark)
                onDismiss()
            },
            onEditBookmark = { bookmark ->
                onDismiss()
                onEditBookmark(bookmark)
            },
            onTogglePinBookmark = onTogglePinBookmark,
            onDeleteBookmark = onDeleteBookmark,
            onExportNotesMarkdown = onExportNotesMarkdown,
            relatedBooks = relatedBooks,
            currentBookId = currentBookId,
            progressByBookId = progressByBookId,
            onSelectBook = { targetId ->
                if (targetId != currentBookId) {
                    onSelectBook?.invoke(targetId)
                }
                onDismiss()
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
fun ReaderNavigationSheetContent(
    initialTab: ReaderNavigationTab,
    tocTree: List<TocNode>,
    currentChapterIndex: Int,
    bookmarks: List<Bookmark>,
    chapterByteOffsets: LongArray,
    totalBytes: Long,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    modifier: Modifier = Modifier,
    activeAnchorId: String? = null,
    onEditBookmark: (Bookmark) -> Unit = {},
    onTogglePinBookmark: (Bookmark) -> Unit = {},
    onExportNotesMarkdown: () -> Unit = {},
    relatedBooks: List<Book> = emptyList(),
    currentBookId: Long = 0L,
    progressByBookId: Map<Long, ReadingProgress> = emptyMap(),
    onSelectBook: (Long) -> Unit = {},
) {
    val hasRelatedBooks = relatedBooks.size > 1
    var currentTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    val effectiveTab = if (!hasRelatedBooks && currentTab == ReaderNavigationTab.Books) {
        ReaderNavigationTab.Toc
    } else {
        currentTab
    }

    val flatItems = remember(tocTree) { flattenAllNodes(tocTree) }
    val tocNavigationState = rememberTocNavigationState(
        flatItems = flatItems,
        topNodes = tocTree,
        currentChapterIndex = currentChapterIndex,
        activeAnchorId = activeAnchorId
    )
    val totalChapters = remember(flatItems) {
        val navigableCount = flatItems.count { it.node.targetChapterIndex != null }
        if (navigableCount > 0) navigableCount else flatItems.size
    }
    val hasExportableNotes = remember(bookmarks) {
        bookmarks.any { it.hasNote || it.isInlineFootnote }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = 6.dp)
    ) {
        TypographicLiftOrbitHeader(
            currentTab = effectiveTab,
            totalChapters = totalChapters,
            bookmarksCount = bookmarks.size,
            relatedBooksCount = relatedBooks.size,
            showRelatedBooksTab = hasRelatedBooks,
            showExportAction = effectiveTab == ReaderNavigationTab.Bookmarks && hasExportableNotes,
            onExportNotesMarkdown = onExportNotesMarkdown,
            onTabChange = { currentTab = it },
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(6.dp))

        AnimatedContent(
            targetState = effectiveTab,
            transitionSpec = {
                val direction = when {
                    targetState.ordinal > initialState.ordinal -> 1
                    targetState.ordinal < initialState.ordinal -> -1
                    else -> 0
                }
                if (direction != 0) {
                    (slideInHorizontally(
                        animationSpec = MotionTokens.SmoothPlacementIntOffset,
                        initialOffsetX = { fullWidth -> (fullWidth * 0.25f * direction).toInt() }
                    ) + fadeIn(animationSpec = MotionTokens.SmoothPlacementFloat)).togetherWith(
                        slideOutHorizontally(
                            animationSpec = MotionTokens.SmoothPlacementIntOffset,
                            targetOffsetX = { fullWidth -> (-fullWidth * 0.25f * direction).toInt() }
                        ) + fadeOut(animationSpec = MotionTokens.SmoothPlacementFloat)
                    )
                } else {
                    fadeIn(MotionTokens.SmoothPlacementFloat) togetherWith fadeOut(MotionTokens.SmoothPlacementFloat)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            label = "ReaderNavigationTabContent"
        ) { tab ->
            when (tab) {
                ReaderNavigationTab.Toc -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (tocNavigationState.showTopRail) {
                            TopNodeRail(
                                navigationState = tocNavigationState,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                            )
                        }

                        TocPane(
                            flatItems = flatItems,
                            currentChapterIndex = currentChapterIndex,
                            activeAnchorId = activeAnchorId,
                            onSelectChapter = onSelectChapter,
                            navigationState = tocNavigationState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            showLocateFab = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
                ReaderNavigationTab.Bookmarks -> {
                    BookmarkPane(
                        bookmarks = bookmarks,
                        chapterByteOffsets = chapterByteOffsets,
                        totalBytes = totalBytes,
                        onSelectBookmark = onSelectBookmark,
                        onEditBookmark = onEditBookmark,
                        onTogglePinBookmark = onTogglePinBookmark,
                        onDeleteBookmark = onDeleteBookmark,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    )
                }
                ReaderNavigationTab.Books -> {
                    RelatedBooksPane(
                        books = relatedBooks,
                        currentBookId = currentBookId,
                        progressByBookId = progressByBookId,
                        onSelectBook = onSelectBook,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TypographicLiftOrbitHeader(
    currentTab: ReaderNavigationTab,
    totalChapters: Int,
    bookmarksCount: Int,
    relatedBooksCount: Int,
    showRelatedBooksTab: Boolean,
    showExportAction: Boolean,
    onExportNotesMarkdown: () -> Unit,
    onTabChange: (ReaderNavigationTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val availableTabs = remember(showRelatedBooksTab) {
        if (showRelatedBooksTab) {
            listOf(ReaderNavigationTab.Toc, ReaderNavigationTab.Bookmarks, ReaderNavigationTab.Books)
        } else {
            listOf(ReaderNavigationTab.Toc, ReaderNavigationTab.Bookmarks)
        }
    }
    val inactiveTabs = availableTabs.filter { it != currentTab }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
        ) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    (slideInVertically(
                        animationSpec = MotionTokens.smoothPlacement(),
                        initialOffsetY = { it / 3 }
                    ) + fadeIn(MotionTokens.SmoothPlacementFloat)).togetherWith(
                        slideOutVertically(
                            animationSpec = MotionTokens.smoothPlacement(),
                            targetOffsetY = { -it / 3 }
                        ) + fadeOut(MotionTokens.SmoothPlacementFloat)
                    )
                },
                label = "ActiveTabTitle"
            ) { tab ->
                Text(
                    text = tabTitle(tab),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (showExportAction) {
                    IconButton(
                        onClick = onExportNotesMarkdown,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = AperireIcons.Output,
                            contentDescription = stringResource(R.string.reader_notes_export_markdown),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        (slideInVertically(
                            animationSpec = MotionTokens.smoothPlacement(),
                            initialOffsetY = { it / 2 }
                        ) + fadeIn(MotionTokens.SmoothPlacementFloat)).togetherWith(
                            slideOutVertically(
                                animationSpec = MotionTokens.smoothPlacement(),
                                targetOffsetY = { -it / 2 }
                            ) + fadeOut(MotionTokens.SmoothPlacementFloat)
                        )
                    },
                    label = "HeaderCountRollingTicker"
                ) { tab ->
                    val count = when (tab) {
                        ReaderNavigationTab.Toc -> totalChapters
                        ReaderNavigationTab.Bookmarks -> bookmarksCount
                        ReaderNavigationTab.Books -> relatedBooksCount
                    }
                    AperireTickerText(
                        text = when (tab) {
                            ReaderNavigationTab.Toc -> pluralStringResource(R.plurals.book_total_chapters, count, count)
                            ReaderNavigationTab.Bookmarks -> pluralStringResource(R.plurals.reader_bookmark_count, count, count)
                            ReaderNavigationTab.Books -> pluralStringResource(R.plurals.reader_related_books_count, count, count)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        label = "reader_nav_header_count_ticker",
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
        ) {
            inactiveTabs.forEach { tab ->
                OrbitSecondaryTabNode(
                    title = tabTitle(tab),
                    onClick = { onTabChange(tab) }
                )
            }
        }
    }
}

@Composable
private fun tabTitle(tab: ReaderNavigationTab): String = when (tab) {
    ReaderNavigationTab.Toc -> stringResource(R.string.reader_drawer_tab_toc)
    ReaderNavigationTab.Bookmarks -> stringResource(R.string.reader_drawer_tab_bookmarks)
    ReaderNavigationTab.Books -> stringResource(R.string.reader_drawer_tab_books)
}

@Composable
private fun OrbitSecondaryTabNode(
    title: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = MotionTokens.snappyToggle(),
        label = "OrbitPressScale"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer {
                scaleX = pressScaleState.value
                scaleY = pressScaleState.value
            }
            .clip(ORBIT_TAB_SHAPE)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 2.dp, horizontal = 2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.52f),
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(3.dp))
        Icon(
            imageVector = AperireIcons.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
            modifier = Modifier.size(12.dp)
        )
    }
}

@Composable
private fun RelatedBooksPane(
    books: List<Book>,
    currentBookId: Long,
    progressByBookId: Map<Long, ReadingProgress>,
    onSelectBook: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val currentIndex = remember(books, currentBookId) {
        books.indexOfFirst { it.id == currentBookId }
    }
    LaunchedEffect(currentIndex) {
        if (currentIndex > 0) {
            listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        items(items = books, key = { it.id }) { book ->
            val isCurrent = book.id == currentBookId
            val progress = progressByBookId[book.id]
            RelatedBookRow(
                book = book,
                isCurrent = isCurrent,
                progress = progress,
                onClick = { onSelectBook(book.id) }
            )
        }
    }
}

@Composable
private fun RelatedBookRow(
    book: Book,
    isCurrent: Boolean,
    progress: ReadingProgress?,
    onClick: () -> Unit,
) {
    val rowBackground = if (isCurrent) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        Color.Transparent
    }
    val readPercent = (progress?.readProgressPercent ?: 0f).coerceIn(0f, 1f)
    val isFinished = readPercent >= COMPLETED_PROGRESS_THRESHOLD
    val metaSubtitle = remember(book.seriesPosition, book.author) {
        buildList {
            book.seriesPosition?.let { pos ->
                val formatted = if (pos % 1f == 0f) pos.toInt().toString() else pos.toString()
                add("#$formatted")
            }
            book.author?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }.joinToString(" · ")
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RELATED_BOOK_ROW_SHAPE)
            .background(rowBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        BookCoverArtwork(
            title = book.title,
            author = book.author,
            bookId = book.id,
            coverPath = book.coverPath,
            shape = RELATED_BOOK_COVER_SHAPE,
            showSpineLine = false,
            enforceAspectRatio = false,
            modifier = Modifier.size(width = 40.dp, height = 56.dp)
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (metaSubtitle.isNotEmpty()) {
                Text(
                    text = metaSubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isCurrent) {
            Surface(
                shape = PillShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = stringResource(R.string.reader_related_book_reading),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        } else if (isFinished) {
            Icon(
                imageVector = AperireIcons.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp)
            )
        } else if (readPercent > 0f) {
            Text(
                text = "${(readPercent * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ReaderNavigationSheetContentPreview() {
    AperireTheme {
        ReaderNavigationSheetContent(
            initialTab = ReaderNavigationTab.Toc,
            tocTree = listOf(
                TocNode(
                    id = "v1",
                    title = "第一卷 旅途启程",
                    children = listOf(
                        TocNode(id = "c1", title = "第一章 初始之地", targetChapterIndex = 0),
                        TocNode(id = "c2", title = "第二章 异界之风", targetChapterIndex = 1)
                    )
                )
            ),
            currentChapterIndex = 0,
            bookmarks = listOf(
                Bookmark(
                    id = 1L,
                    bookmarkUuid = "preview-1",
                    bookId = 1L,
                    chapterIndex = 0,
                    charOffset = 10,
                    chapterTitle = "第一章 初始之地",
                    title = "第一章 初始之地",
                    snippet = "少年站在山崖边缘，凝望着被银色迷雾笼罩的远方大地。"
                )
            ),
            chapterByteOffsets = longArrayOf(0L, 5000L, 12000L),
            totalBytes = 12000L,
            onSelectChapter = { _, _ -> },
            onSelectBookmark = {},
            onDeleteBookmark = {}
        )
    }
}
