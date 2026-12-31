@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.dollchestra.aperire.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Patterns
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.collection.LruCache
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dollchestra.aperire.R
import com.dollchestra.aperire.core.designsystem.R as DesignSystemR
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.domain.reader.WritingMode
import com.dollchestra.aperire.data.storage.BitmapScaleMode
import com.dollchestra.aperire.data.storage.ImageBackdropKind
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.TocNode
import com.dollchestra.aperire.ui.components.labelRes
import com.dollchestra.aperire.ui.components.rememberFormattedCreatorList
import com.dollchestra.aperire.ui.discover.labelResOrNull
import com.dollchestra.aperire.domain.library.BookshelfSearchEntityFilter
import com.dollchestra.aperire.domain.library.BookshelfSearchSuggestionKind
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.ui.components.book.BookCover
import com.dollchestra.aperire.ui.components.book.BookImageAnchorRegistry
import com.dollchestra.aperire.ui.components.book.DecodedGalleryImage
import com.dollchestra.aperire.ui.components.book.FlatTocItem
import com.dollchestra.aperire.ui.components.book.GalleryAdaptiveThumbnailImage
import com.dollchestra.aperire.ui.components.book.GalleryArtboardTokens
import com.dollchestra.aperire.ui.components.book.TocPane
import com.dollchestra.aperire.ui.components.book.TocPreviewList
import com.dollchestra.aperire.ui.components.book.TopNodeRail
import com.dollchestra.aperire.ui.components.book.bookIllustrationAnchorKey
import com.dollchestra.aperire.ui.components.book.decodeBookThumbnailImage
import com.dollchestra.aperire.ui.components.book.rememberTocNavigationState
import com.dollchestra.aperire.ui.components.book.resolveCoverTargetSizePx
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.theme.AdaptiveBreakpoints
import com.dollchestra.aperire.ui.designsystem.kit.AperireAdaptiveSheetEdge
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogConfirmButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireDialogDismissButton
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptySectionCard
import com.dollchestra.aperire.ui.designsystem.kit.AperireModalBottomSheet
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireListItem
import com.dollchestra.aperire.ui.designsystem.kit.LocalListItemShape
import com.dollchestra.aperire.ui.designsystem.kit.AperireSectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.AperireExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.AperireListGroup
import com.dollchestra.aperire.ui.designsystem.kit.defaultListContainerColor
import com.dollchestra.aperire.ui.designsystem.theme.BUNKOBON_ASPECT_RATIO
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.ExpressiveShapes
import com.dollchestra.aperire.ui.designsystem.theme.FlatBookShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val DATE_ONLY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)

private fun formatDateOnly(timestamp: Long): String = DATE_ONLY_FORMATTER
    .format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BookDetailSheet(
    loadState: BookDetailLoadState.Ready,
    previewBook: Book,
    previewProgress: ReadingProgress?,
    previewCategories: List<Category>,
    pagerState: PagerState,
    isMultiVolumeSeries: Boolean,
    isDescriptionExpanded: Boolean,
    isBookmarksExpanded: Boolean,
    showDragHandle: Boolean,
    onToggleDescription: () -> Unit,
    onToggleBookmarks: () -> Unit,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    onOpenFullToc: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onOpenCategoryEditor: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    onSearchByEntity: (BookshelfSearchEntityFilter) -> Unit,
    onRequestPurge: () -> Unit,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    anchorRegistry: BookImageAnchorRegistry,
    onOpenIllustration: (BookIllustration) -> Unit,
    bottomPadding: Dp,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    onRequestAttachLocalSource: (() -> Unit)? = null,
    onOpenDiscoverWorkDetail: ((extensionId: String, workId: String, title: String) -> Unit)? = null,
    onCheckRemoteUpdates: (() -> Unit)? = null,
    onEnqueueRemoteUpdate: (() -> Unit)? = null,
    onClearRemoteCache: (() -> Unit)? = null
) {
    val horizontalPadding = AperireScaffoldDefaults.ContentHorizontalPadding
    val sheetContext = LocalContext.current
    val developerSettings by remember(sheetContext) {
        AppDataRegistry.developerSettingsStore(sheetContext).settingsState
    }.collectAsState()
    val showParseDiagnostics = developerSettings.showBookParseDiagnostics
    val isLightweightPreview = previewBook.id != loadState.book.id
    val animatedLoadState = remember(loadState, previewBook, previewProgress, previewCategories, isLightweightPreview) {
        if (!isLightweightPreview) {
            loadState
        } else {
            BookDetailLoadState.Ready(
                book = previewBook,
                metadataItems = buildMetadataItems(previewBook),
                progress = previewProgress,
                bookCategories = previewCategories
            )
        }
    }
    val book = animatedLoadState.book
    val progress = animatedLoadState.progress
    val resumeChapterIndex = progress?.resumeChapterIndex ?: 0

    val previewTocItems = remember(animatedLoadState.flatItems, resumeChapterIndex) {
        selectTocPreviewItems(
            flatItems = animatedLoadState.flatItems,
            currentChapterIndex = resumeChapterIndex,
            limit = BookDetailDefaults.TocPreviewLimit
        )
    }
    val hasMoreTocItems = animatedLoadState.flatItems.size > BookDetailDefaults.TocPreviewLimit

    val descriptionText = book.description.orEmpty()
    val hasMetadataSection = descriptionText.isNotBlank() || animatedLoadState.metadataItems.isNotEmpty()
    val galleryIllustrations = remember(
        isLightweightPreview,
        animatedLoadState.illustrations,
        book.coverPath,
        animatedLoadState.isFirstChapterCover
    ) {
        if (isLightweightPreview) emptyList() else animatedLoadState.galleryIllustrations
    }
    val showIllustrationsSection = galleryIllustrations.isNotEmpty() && book.hasLocalSource
    val paneDescExpanded = if (!isLightweightPreview) isDescriptionExpanded else false
    val paneBookmarksExpanded = if (!isLightweightPreview) isBookmarksExpanded else false
    val previewBookmarks = remember(animatedLoadState.bookmarks) {
        animatedLoadState.bookmarks.take(3)
    }
    val overflowBookmarks = remember(animatedLoadState.bookmarks) {
        if (animatedLoadState.bookmarks.size > 3) animatedLoadState.bookmarks.drop(3) else emptyList()
    }

    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showDragHandle) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f))
                    )
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = if (showDragHandle) 0.dp else 12.dp,
                    bottom = bottomPadding + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(AperireListSpacing.ItemGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pagerCoupledSlideFade(
                        pagerState = pagerState,
                        enabled = isMultiVolumeSeries,
                        maxShiftDp = 44.dp
                    )
            ) {
                    item(key = "primary_read_cta") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding)
                                .padding(top = 4.dp, bottom = 4.dp)
                        ) {
                            if (!book.isReadable) {
                                val bannerTitleRes = if (book.isArchived) {
                                    R.string.book_detail_removed_banner_title
                                } else {
                                    R.string.book_detail_source_unattached_title
                                }
                                val bannerDescRes = when {
                                    book.isArchived -> R.string.book_detail_removed_banner_desc
                                    book.hasRemoteSource -> R.string.book_detail_source_remote_desc
                                    else -> R.string.book_detail_source_unattached_desc
                                }
                                Surface(
                                    shape = CardShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp)
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = stringResource(bannerTitleRes),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(bannerDescRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (onRequestAttachLocalSource != null) {
                                                FilledTonalButton(
                                                    onClick = onRequestAttachLocalSource,
                                                    shape = PillShape
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.book_detail_action_attach_file),
                                                        style = MaterialTheme.typography.labelLarge
                                                    )
                                                }
                                            }
                                            if (book.isArchived) {
                                                FilledTonalButton(
                                                    onClick = onRequestPurge,
                                                    shape = PillShape
                                                ) {
                                                    Icon(
                                                        imageVector = AperireIcons.DeleteForever,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = stringResource(R.string.book_purge_record_action),
                                                        style = MaterialTheme.typography.labelLarge
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                                item(key = "book_categories") {
                                    AperireListItem(
                                        selected = false,
                                        onClick = onOpenCategoryEditor,
                                        leadingContent = {
                                            Text(
                                                text = stringResource(R.string.book_detail_categories),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.width(88.dp)
                                            )
                                        },
                                        content = {
                                            if (animatedLoadState.bookCategories.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.book_detail_categories_none),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.outline
                                                )
                                            } else {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(vertical = 2.dp)
                                                ) {
                                                    animatedLoadState.bookCategories.forEach { category ->
                                                        val chipBg = MaterialTheme.colorScheme.secondaryContainer
                                                            .copy(alpha = 0.8f)
                                                        StaticInfoPill(
                                                            text = category.name,
                                                            containerColor = chipBg,
                                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        trailingContent = {
                                            Icon(
                                                imageVector = AperireIcons.Edit,
                                                contentDescription = stringResource(R.string.book_detail_categories_edit),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    )
                                }
                            }

                            val remoteBinding = if (!isLightweightPreview) animatedLoadState.remoteBinding else null
                            if (remoteBinding != null) {
                                val remoteCheck = animatedLoadState.lastRemoteUpdateCheck
                                val pendingUpdateCount = (remoteCheck?.newChapterCount ?: 0) + (remoteCheck?.updatedChapterCount ?: 0)
                                val hasRemoteUpdate = remoteBinding.hasUnreadRemoteUpdate || pendingUpdateCount > 0
                                val sourceTitle = animatedLoadState.remoteSourceName
                                    ?.takeIf { it.isNotBlank() }
                                    ?: remoteBinding.extensionId
                                val statusRes = remoteBinding.workStatus.labelResOrNull()
                                val cachedChapterCount = animatedLoadState.cachedChapterCount
                                val totalKnownChapters = maxOf(
                                    remoteBinding.latestKnownChapterCount,
                                    animatedLoadState.totalChapters
                                )
                                val subtitleParts = buildList {
                                    statusRes?.let { add(stringResource(it)) }
                                    if (totalKnownChapters > 0) {
                                        add(
                                            pluralStringResource(
                                                R.plurals.discover_remote_cache_progress,
                                                totalKnownChapters,
                                                cachedChapterCount.coerceAtMost(totalKnownChapters),
                                                totalKnownChapters
                                            )
                                        )
                                    }
                                }

                                AperireListGroup(modifier = Modifier.fillMaxWidth()) {
                                    item(key = "remote_source_header") {
                                        AperireListItem(
                                            selected = false,
                                            onClick = if (onOpenDiscoverWorkDetail != null) {
                                                {
                                                    onOpenDiscoverWorkDetail(
                                                        remoteBinding.extensionId,
                                                        remoteBinding.remoteWorkId,
                                                        book.title
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                            leadingContent = {
                                                Icon(
                                                    imageVector = AperireIcons.Public,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            },
                                            content = {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = sourceTitle,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (hasRemoteUpdate) {
                                                            StaticInfoPill(
                                                                text = if (pendingUpdateCount > 0) {
                                                                    stringResource(
                                                                        R.string.discover_remote_updates_found,
                                                                        pendingUpdateCount
                                                                    )
                                                                } else {
                                                                    stringResource(R.string.discover_update_available)
                                                                },
                                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                                            )
                                                        }
                                                    }
                                                    if (subtitleParts.isNotEmpty()) {
                                                        Text(
                                                            text = subtitleParts.joinToString(" · "),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            },
                                            trailingContent = if (onOpenDiscoverWorkDetail != null) {
                                                {
                                                    Icon(
                                                        imageVector = AperireIcons.KeyboardArrowRight,
                                                        contentDescription = stringResource(R.string.discover_remote_source_view),
                                                        tint = MaterialTheme.colorScheme.outline
                                                    )
                                                }
                                            } else {
                                                null
                                            }
                                        )
                                    }

                                    if (onCheckRemoteUpdates != null || onEnqueueRemoteUpdate != null) {
                                        item(key = "remote_source_actions") {
                                            AperireListItem(
                                                selected = false,
                                                content = {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 2.dp)
                                                    ) {
                                                        if (onCheckRemoteUpdates != null) {
                                                            FilledTonalButton(
                                                                onClick = onCheckRemoteUpdates,
                                                                enabled = !animatedLoadState.isCheckingRemoteUpdate,
                                                                shape = PillShape,
                                                                modifier = Modifier.weight(1f)
                                                            ) {
                                                                if (animatedLoadState.isCheckingRemoteUpdate) {
                                                                    CircularProgressIndicator(
                                                                        strokeWidth = 2.dp,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                } else {
                                                                    Icon(
                                                                        imageVector = AperireIcons.Sync,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                }
                                                                Spacer(modifier = Modifier.width(6.dp))
                                                                Text(
                                                                    text = stringResource(
                                                                        if (animatedLoadState.isCheckingRemoteUpdate) {
                                                                            R.string.discover_remote_checking_updates
                                                                        } else {
                                                                            R.string.discover_remote_check_updates
                                                                        }
                                                                    ),
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }

                                                        if (onEnqueueRemoteUpdate != null) {
                                                            val updateLabel = when {
                                                                pendingUpdateCount > 0 -> stringResource(
                                                                    R.string.discover_remote_update_now_count,
                                                                    pendingUpdateCount
                                                                )
                                                                hasRemoteUpdate -> stringResource(
                                                                    R.string.discover_remote_update_now
                                                                )
                                                                else -> stringResource(
                                                                    R.string.discover_remote_cache_all
                                                                )
                                                            }
                                                            if (hasRemoteUpdate) {
                                                                Button(
                                                                    onClick = onEnqueueRemoteUpdate,
                                                                    shape = PillShape,
                                                                    modifier = Modifier.weight(1f)
                                                                ) {
                                                                    Icon(
                                                                        imageVector = AperireIcons.CloudDownload,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    Text(
                                                                        text = updateLabel,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            } else {
                                                                FilledTonalButton(
                                                                    onClick = onEnqueueRemoteUpdate,
                                                                    shape = PillShape,
                                                                    modifier = Modifier.weight(1f)
                                                                ) {
                                                                    Icon(
                                                                        imageVector = AperireIcons.DownloadForOffline,
                                                                        contentDescription = null,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(6.dp))
                                                                    Text(
                                                                        text = updateLabel,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    if (cachedChapterCount > 0 && onClearRemoteCache != null) {
                                        item(key = "remote_clear_cache") {
                                            AperireListItem(
                                                selected = false,
                                                onClick = onClearRemoteCache,
                                                leadingContent = {
                                                    Icon(
                                                        imageVector = AperireIcons.DeleteSweep,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                },
                                                content = {
                                                    Text(
                                                        text = stringResource(R.string.discover_remote_clear_cache),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (hasMetadataSection) {
                        item(key = "section_header_metadata") {
                            AperireSectionHeader(
                                title = stringResource(R.string.book_detail_section_metadata),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "metadata_group") {
                            AperireListGroup(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding)
                            ) {
                                if (descriptionText.isNotBlank()) {
                                    item(key = "desc") {
                                        AperireListItem(
                                            selected = false,
                                            onClick = onToggleDescription,
                                            content = {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .animateContentSize(animationSpec = MotionTokens.SmoothPlacementIntSize)
                                                        .padding(vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = descriptionText,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = if (paneDescExpanded) Int.MAX_VALUE else 4,
                                                        overflow = TextOverflow.Ellipsis,
                                                        lineHeight = 22.sp
                                                    )
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.End,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = stringResource(
                                                                if (paneDescExpanded) R.string.book_detail_collapse_description
                                                                else R.string.book_detail_expand_description
                                                            ),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        AperireExpandChevron(
                                                            expanded = paneDescExpanded,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            size = 16.dp,
                                                        )
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }

                                items(animatedLoadState.metadataItems, key = { it.labelRes }) { item ->
                                    MetadataRow(
                                        item = item,
                                        onCopyText = onCopyText,
                                        onSearchTag = { tag ->
                                            onSearchByEntity(
                                                BookshelfSearchEntityFilter(
                                                    kind = BookshelfSearchSuggestionKind.Subject,
                                                    value = tag
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (!isLightweightPreview && showIllustrationsSection) {
                        item(key = "section_header_illustrations") {
                            AperireSectionHeader(
                                title = "${stringResource(R.string.book_detail_illustrations)} (${galleryIllustrations.size})",
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "illustrations_gallery") {
                            BookDetailIllustrationStrip(
                                bookId = book.id,
                                illustrations = galleryIllustrations,
                                anchorRegistry = anchorRegistry,
                                onLoadImageBytes = onLoadImageBytes,
                                onOpenIllustration = onOpenIllustration,
                                contentPadding = PaddingValues(horizontal = horizontalPadding)
                            )
                        }
                    }

                    if (!isLightweightPreview && (book.isReadable || animatedLoadState.flatItems.isNotEmpty())) {
                        item(key = "section_header_toc") {
                            AperireSectionHeader(
                                title = "${stringResource(R.string.book_detail_section_toc)} (${animatedLoadState.totalChapters})",
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        if (previewTocItems.isNotEmpty()) {
                            item(key = "toc_group") {
                                AperireListGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    item(key = "toc_preview") {
                                        val segmentShape = LocalListItemShape.current ?: CardShape
                                        Surface(
                                            shape = segmentShape,
                                            color = defaultListContainerColor(),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            TocPreviewList(
                                                items = previewTocItems,
                                                currentChapterIndex = resumeChapterIndex,
                                                onSelectChapter = onSelectChapter,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                                            )
                                        }
                                    }

                                    if (hasMoreTocItems) {
                                        item(key = "toc_view_all") {
                                            AperireListItem(
                                                selected = false,
                                                onClick = onOpenFullToc,
                                                content = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = pluralStringResource(
                                                                R.plurals.book_detail_toc_view_all,
                                                                animatedLoadState.totalChapters,
                                                                animatedLoadState.totalChapters
                                                            ),
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Icon(
                                                            imageVector = AperireIcons.KeyboardArrowRight,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isLightweightPreview) {
                        item(key = "section_header_history") {
                            AperireSectionHeader(
                                title = stringResource(R.string.book_detail_section_history),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "history_card") {
                            BookDetailReadingHistoryCard(
                                progress = progress,
                                lastReadAt = book.lastReadAt,
                                chapters = animatedLoadState.chapters,
                                historySummary = animatedLoadState.historySummary,
                                onSelectChapter = { idx -> onSelectChapter(idx, null) },
                                formatRelativeTime = { timestamp -> formatRelativeTime(timestamp) },
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "section_header_bookmarks") {
                            AperireSectionHeader(
                                title = stringResource(R.string.book_detail_bookmarks_header, animatedLoadState.bookmarks.size),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        item(key = "bookmarks_group") {
                            if (animatedLoadState.bookmarks.isEmpty()) {
                                AperireEmptySectionCard(
                                    title = stringResource(R.string.book_detail_bookmarks_empty),
                                    icon = AperireIcons.BookmarkBorder,
                                    modifier = Modifier.padding(horizontal = horizontalPadding),
                                )
                            } else {
                                AperireListGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    items(previewBookmarks, key = { it.id }) { bookmark ->
                                        val chapterTitle = animatedLoadState.chapters
                                            .getOrNull(bookmark.chapterIndex)
                                            ?.title
                                            ?.takeIf(String::isNotBlank)
                                            ?: bookmark.chapterTitle.orEmpty()
                                        BookmarkSegmentedRow(
                                            bookmark = bookmark,
                                            chapterTitle = chapterTitle,
                                            isReadable = book.isReadable,
                                            onSelectChapter = onSelectChapter,
                                            onDeleteBookmark = onDeleteBookmark,
                                        )
                                    }

                                    if (overflowBookmarks.isNotEmpty()) {
                                        conditionalItems(visible = paneBookmarksExpanded) {
                                            items(overflowBookmarks, key = { it.id }) { bookmark ->
                                                val chapterTitle = animatedLoadState.chapters
                                                    .getOrNull(bookmark.chapterIndex)
                                                    ?.title
                                                    ?.takeIf(String::isNotBlank)
                                                    ?: bookmark.chapterTitle.orEmpty()
                                                BookmarkSegmentedRow(
                                                    bookmark = bookmark,
                                                    chapterTitle = chapterTitle,
                                                    isReadable = book.isReadable,
                                                    onSelectChapter = onSelectChapter,
                                                    onDeleteBookmark = onDeleteBookmark,
                                                )
                                            }
                                        }

                                        item(key = "bookmarks_toggle") {
                                            AperireListItem(
                                                selected = false,
                                                onClick = onToggleBookmarks,
                                                content = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.Center,
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = if (paneBookmarksExpanded) {
                                                                stringResource(R.string.book_detail_bookmarks_collapse)
                                                            } else {
                                                                pluralStringResource(
                                                                    R.plurals.book_detail_bookmarks_expand,
                                                                    animatedLoadState.bookmarks.size,
                                                                    animatedLoadState.bookmarks.size
                                                                )
                                                            },
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        AperireExpandChevron(
                                                            expanded = paneBookmarksExpanded,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            size = 18.dp,
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "section_header_file") {
                            AperireSectionHeader(
                                title = stringResource(R.string.book_detail_section_file),
                                modifier = Modifier.padding(horizontal = horizontalPadding)
                            )
                        }

                        if (animatedLoadState.fileItems.isNotEmpty()) {
                            item(key = "file_group") {
                                AperireListGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    items(animatedLoadState.fileItems, key = { it.labelRes }) { item ->
                                        val labelText = stringResource(item.labelRes)
                                        val displayText = when {
                                            item.valuePluralRes != null -> pluralStringResource(
                                                item.valuePluralRes,
                                                item.pluralQuantity,
                                                *item.valueArgs.toTypedArray()
                                            )
                                            item.valueRes != null -> stringResource(
                                                item.valueRes,
                                                *item.valueArgs.toTypedArray()
                                            )
                                            else -> item.displayValue
                                        }
                                        val copyValue = if (item.valuePluralRes != null || item.valueRes != null) {
                                            displayText
                                        } else {
                                            item.value
                                        }
                                        AperireListItem(
                                            selected = false,
                                            onLongClick = { onCopyText(labelText, copyValue) },
                                            leadingContent = {
                                                Text(
                                                    text = labelText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.width(96.dp)
                                                )
                                            },
                                            content = {
                                                Text(
                                                    text = displayText,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (showParseDiagnostics) {
                            val diagnosticRows = buildBookParseDiagnosticRows(
                                book = animatedLoadState.book,
                                chapterCount = animatedLoadState.totalChapters,
                                tocNodeCount = animatedLoadState.tocTree.size,
                                hasCoverChapter = animatedLoadState.isFirstChapterCover,
                                firstChapterPath = animatedLoadState.chapters.firstOrNull()?.primaryResourcePath,
                            )
                            item(key = "section_header_parse_diagnostics") {
                                AperireSectionHeader(
                                    title = stringResource(R.string.book_detail_section_parse_diagnostics),
                                    modifier = Modifier.padding(horizontal = horizontalPadding)
                                )
                            }
                            item(key = "parse_diagnostics_group") {
                                AperireListGroup(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding)
                                ) {
                                    items(diagnosticRows, key = { it.labelRes }) { row ->
                                        val labelText = stringResource(row.labelRes)
                                        AperireListItem(
                                            selected = false,
                                            onLongClick = { onCopyText(labelText, row.value) },
                                            leadingContent = {
                                                Text(
                                                    text = labelText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.width(96.dp)
                                                )
                                            },
                                            content = {
                                                Text(
                                                    text = row.value,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun BookDetailIllustrationStrip(
    bookId: Long,
    illustrations: List<BookIllustration>,
    anchorRegistry: BookImageAnchorRegistry,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onOpenIllustration: (BookIllustration) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val thumbnailCache = remember(bookId) {
        LruCache<String, DecodedGalleryImage>(BookDetailDefaults.IllustrationThumbCacheSize)
    }

    DisposableEffect(bookId, thumbnailCache) {
        onDispose {
            thumbnailCache.evictAll()
        }
    }

    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        items(
            items = illustrations,
            key = { "${it.chapterIndex}_${it.blockIndex}_${ReaderPathMath.normalizePath(it.path)}" }
        ) { illustration ->
            BookDetailIllustrationCard(
                bookId = bookId,
                illustration = illustration,
                anchorRegistry = anchorRegistry,
                thumbnailCache = thumbnailCache,
                onLoadImageBytes = onLoadImageBytes,
                onClick = { onOpenIllustration(illustration) }
            )
        }
    }
}

@Composable
private fun BookDetailIllustrationCard(
    bookId: Long,
    illustration: BookIllustration,
    anchorRegistry: BookImageAnchorRegistry,
    thumbnailCache: LruCache<String, DecodedGalleryImage>,
    onLoadImageBytes: (suspend (path: String) -> ByteArray?)?,
    onClick: () -> Unit
) {
    val density = LocalDensity.current
    val normalizedPath = remember(illustration.path) {
        ReaderPathMath.normalizePath(illustration.path)
    }
    val anchorKey = remember(bookId, illustration.chapterIndex, illustration.blockIndex, normalizedPath) {
        bookIllustrationAnchorKey(bookId, illustration.chapterIndex, illustration.blockIndex, normalizedPath)
    }
    val targetHeightPx = remember(density) {
        with(density) { BookDetailDefaults.IllustrationStripHeight.toPx() }
            .roundToInt()
            .coerceAtLeast(1)
    }
    val targetWidthPx = remember(targetHeightPx, illustration.width, illustration.height) {
        val ratio = if (illustration.width > 0 && illustration.height > 0) {
            (illustration.width.toFloat() / illustration.height.toFloat()).coerceIn(
                BookDetailDefaults.IllustrationMinAspectRatio,
                BookDetailDefaults.IllustrationMaxAspectRatio
            )
        } else {
            BookDetailDefaults.IllustrationMaxAspectRatio
        }
        (targetHeightPx * ratio).roundToInt().coerceAtLeast(1)
    }
    val cacheKey = "${anchorKey}_${targetWidthPx}x${targetHeightPx}"
    val decodedThumbnail by produceState<DecodedGalleryImage?>(
        initialValue = thumbnailCache[cacheKey],
        key1 = cacheKey,
        key2 = onLoadImageBytes
    ) {
        if (value != null || onLoadImageBytes == null) return@produceState
        value = withContext(Dispatchers.IO) {
            val bytes = onLoadImageBytes(normalizedPath) ?: return@withContext null
            decodeBookThumbnailImage(
                bytes = bytes,
                reqWidth = targetWidthPx,
                reqHeight = targetHeightPx,
                scaleMode = BitmapScaleMode.FILL,
                sharpenOnDownscale = true
            )?.also { decoded ->
                thumbnailCache.put(cacheKey, decoded)
            }
        }
    }

    val latestDecoded by rememberUpdatedState(decodedThumbnail)
    var cardCoords by remember(anchorKey) { mutableStateOf<LayoutCoordinates?>(null) }

    DisposableEffect(anchorRegistry, anchorKey) {
        onDispose {
            anchorRegistry.unregister(anchorKey, cardCoords)
        }
    }

    val thumbnailBitmap = decodedThumbnail?.bitmap
    val aspectRatio = remember(illustration.width, illustration.height, thumbnailBitmap) {
        val rawRatio = when {
            illustration.width > 0 && illustration.height > 0 ->
                illustration.width.toFloat() / illustration.height.toFloat()
            thumbnailBitmap != null && thumbnailBitmap.height > 0 ->
                thumbnailBitmap.width.toFloat() / thumbnailBitmap.height.toFloat()
            else -> BUNKOBON_ASPECT_RATIO
        }
        rawRatio.coerceIn(
            BookDetailDefaults.IllustrationMinAspectRatio,
            BookDetailDefaults.IllustrationMaxAspectRatio
        )
    }

    val cardShape = ExpressiveShapes.medium
    Box(
        modifier = Modifier
            .height(BookDetailDefaults.IllustrationStripHeight)
            .aspectRatio(aspectRatio)
            .onGloballyPositioned { coords ->
                cardCoords = coords
                anchorRegistry.register(
                    key = anchorKey,
                    coordinates = coords,
                    shape = cardShape,
                    placeholderProvider = { latestDecoded?.bitmap },
                    backdropKindProvider = { latestDecoded?.backdropKind ?: ImageBackdropKind.Opaque }
                )
            }
            .graphicsLayer {
                alpha = if (anchorRegistry.activeHiddenKey == anchorKey) 0f else 1f
            }
            .clip(cardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                shape = cardShape
            )
            .clickable(onClick = onClick)
    ) {
        val decoded = decodedThumbnail
        if (decoded != null) {
            GalleryAdaptiveThumbnailImage(
                image = decoded,
                contentDescription = illustration.alt?.takeIf { it.isNotBlank() } ?: illustration.chapterTitle,
                innerPadding = GalleryArtboardTokens.DetailCardPadding
            )
        }
    }
}

@Composable
internal fun BookDetailTocSheet(
    tocTree: List<TocNode>,
    flatItems: List<FlatTocItem>,
    totalChapters: Int,
    currentChapterIndex: Int,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    onDismiss: () -> Unit
) {
    AperireModalBottomSheet(
        onDismissRequest = onDismiss,
        fixedHeightFraction = BookDetailDefaults.TocSheetHeightFraction,
        sideSheetEdge = AperireAdaptiveSheetEdge.End,
        sideSheetWidth = AdaptiveBreakpoints.NavigationSideSheetWidth,
    ) {
        val tocNavigationState = rememberTocNavigationState(
            flatItems = flatItems,
            topNodes = tocTree,
            currentChapterIndex = currentChapterIndex
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.book_detail_section_toc),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = pluralStringResource(R.plurals.book_total_chapters, totalChapters, totalChapters),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (tocNavigationState.showTopRail) {
                TopNodeRail(
                    navigationState = tocNavigationState,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                )
            }

            TocPane(
                flatItems = flatItems,
                currentChapterIndex = currentChapterIndex,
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
}

private fun selectTocPreviewItems(
    flatItems: List<FlatTocItem>,
    currentChapterIndex: Int,
    limit: Int
): List<FlatTocItem> {
    if (flatItems.size <= limit) return flatItems
    val currentPos = flatItems.indexOfFirst { it.node.targetChapterIndex == currentChapterIndex }
    val start = if (currentPos <= 1) {
        0
    } else {
        (currentPos - 1).coerceIn(0, flatItems.size - limit)
    }
    return flatItems.subList(start, start + limit)
}

@Composable
private fun rememberLinkifiedText(
    text: String,
    linkColor: Color = MaterialTheme.colorScheme.primary
): AnnotatedString {
    return remember(text, linkColor) {
        val hasPotentialUrl = text.contains("http://", ignoreCase = true) ||
                text.contains("https://", ignoreCase = true) ||
                text.contains("ftp://", ignoreCase = true) ||
                text.contains("www.", ignoreCase = true)
        val hasPotentialEmail = text.contains('@')

        if (!hasPotentialUrl && !hasPotentialEmail) {
            return@remember AnnotatedString(text)
        }

        val linkStyles = TextLinkStyles(style = SpanStyle(color = linkColor))
        buildAnnotatedString {
            append(text)

            val urlMatcher = Patterns.WEB_URL.matcher(text)
            while (urlMatcher.find()) {
                val rawUrl = urlMatcher.group()
                val normalizedUrl = if (rawUrl.startsWith("http://", ignoreCase = true) ||
                    rawUrl.startsWith("https://", ignoreCase = true) ||
                    rawUrl.startsWith("ftp://", ignoreCase = true)
                ) {
                    rawUrl
                } else {
                    "https://$rawUrl"
                }
                addLink(
                    url = LinkAnnotation.Url(url = normalizedUrl, styles = linkStyles),
                    start = urlMatcher.start(),
                    end = urlMatcher.end()
                )
            }

            val emailMatcher = Patterns.EMAIL_ADDRESS.matcher(text)
            while (emailMatcher.find()) {
                val email = emailMatcher.group()
                addLink(
                    url = LinkAnnotation.Url(url = "mailto:$email", styles = linkStyles),
                    start = emailMatcher.start(),
                    end = emailMatcher.end()
                )
            }
        }
    }
}

@Composable
private fun BookmarkSegmentedRow(
    bookmark: Bookmark,
    chapterTitle: String,
    isReadable: Boolean,
    onSelectChapter: (chapterIndex: Int, targetAnchor: String?) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
) {
    AperireListItem(
        selected = false,
        onClick = if (!isReadable) null else {
            { onSelectChapter(bookmark.chapterIndex, null) }
        },
        leadingContent = {
            Icon(
                imageVector = when {
                    bookmark.isPinned -> AperireIcons.KeepFilled
                    bookmark.isInlineFootnote || bookmark.hasNote -> AperireIcons.EditNote
                    else -> AperireIcons.Bookmark
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = bookmark.title.ifBlank { chapterTitle },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val primaryPreview = when {
                    bookmark.isInlineFootnote -> "「${bookmark.quote}」"
                    bookmark.hasNote -> bookmark.content
                    else -> bookmark.snippet
                }
                if (primaryPreview.isNotBlank()) {
                    Text(
                        text = primaryPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (bookmark.isInlineFootnote && bookmark.hasNote) {
                    Text(
                        text = bookmark.content,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val metaSuffix = formatRelativeTime(bookmark.updatedAt.coerceAtLeast(bookmark.createdAt))
                val metaText = if (chapterTitle.isNotEmpty() && bookmark.title != chapterTitle) {
                    "$chapterTitle · $metaSuffix"
                } else {
                    metaSuffix
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingContent = {
            IconButton(
                onClick = { onDeleteBookmark(bookmark.id) },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = AperireIcons.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetadataRow(
    item: BookDetailMetadataItem,
    onCopyText: (label: String, text: String) -> Unit,
    onSearchTag: (String) -> Unit
) {
    val labelText = stringResource(item.labelRes)
    val searchByEntityLabel = stringResource(R.string.book_detail_search_by_entity)

    when (item) {
        is BookDetailMetadataItem.Tags -> {
            AperireListItem(
                selected = false,
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        item.tags.forEach { tag ->
                            StaticInfoPill(
                                text = tag,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                onClickLabel = searchByEntityLabel,
                                onClick = { onSearchTag(tag) }
                            )
                        }
                    }
                }
            )
        }
        is BookDetailMetadataItem.Links -> {
            val linkColor = MaterialTheme.colorScheme.primary
            AperireListItem(
                selected = false,
                onLongClick = { onCopyText(labelText, item.urls.joinToString("\n")) },
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.urls.forEach { url ->
                            val annotatedUrl = rememberLinkifiedText(
                                text = url,
                                linkColor = linkColor
                            )
                            Text(
                                text = annotatedUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            )
        }
        is BookDetailMetadataItem.CreatorNames -> {
            val formatted = rememberFormattedCreatorList(item.names).orEmpty()
            AperireListItem(
                selected = false,
                onLongClick = { onCopyText(labelText, formatted) },
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            )
        }
        is BookDetailMetadataItem.Text -> {
            val annotatedText = rememberLinkifiedText(
                text = item.value,
                linkColor = MaterialTheme.colorScheme.primary
            )

            AperireListItem(
                selected = false,
                onLongClick = { onCopyText(labelText, item.value) },
                leadingContent = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(88.dp)
                    )
                },
                content = {
                    Text(
                        text = annotatedText,
                        style = if (item.isSecondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = if (item.isSecondary) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
                    )
                }
            )
        }
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText(label, text)
    clipboard.setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.book_detail_copied), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun formatRelativeTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> stringResource(R.string.time_just_now)
        diff < 3600_000 -> {
            val minutes = (diff / 60_000).toInt()
            pluralStringResource(R.plurals.time_minutes_ago, minutes, minutes)
        }
        diff < 86400_000 -> {
            val hours = (diff / 3600_000).toInt()
            pluralStringResource(R.plurals.time_hours_ago, hours, hours)
        }
        diff < 86400_000 * 2 -> stringResource(R.string.time_yesterday)
        else -> formatDateOnly(timestamp)
    }
}

@Composable
internal fun BookDetailRemoveDialog(
    book: Book,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val coverWidth = 44.dp
    val coverTargetSizePx = remember(density) {
        resolveCoverTargetSizePx(coverWidth, density)
    }
    val formattedAuthors = rememberFormattedCreatorList(book.authors)
    val metaLine = remember(formattedAuthors, book.format) {
        buildList {
            formattedAuthors?.let(::add)
            book.format.trim().takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT)?.let(::add)
        }.joinToString(" · ")
    }

    AperireDialog(
        title = stringResource(R.string.book_detail_remove_confirm_title),
        icon = AperireIcons.Delete,
        isDestructive = true,
        onDismissRequest = onDismiss,
        confirmButton = {
            AperireDialogConfirmButton(
                text = stringResource(R.string.book_detail_remove_action),
                isDestructive = true,
                onClick = onConfirm
            )
        },
        dismissButton = {
            AperireDialogDismissButton(
                text = stringResource(DesignSystemR.string.action_cancel),
                onClick = onDismiss
            )
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = ExpressiveShapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    BookCover(
                        book = book,
                        skeuomorphic = false,
                        border = BorderStroke(
                            width = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        ),
                        targetSizePx = coverTargetSizePx,
                        modifier = Modifier
                            .width(coverWidth)
                            .clip(FlatBookShape)
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (metaLine.isNotEmpty()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                Icon(
                    imageVector = AperireIcons.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp)
                )
                Text(
                    text = stringResource(R.string.book_detail_remove_confirm_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

private data class BookParseDiagnosticRow(
    @get:StringRes val labelRes: Int,
    val value: String,
)

private fun buildBookParseDiagnosticRows(
    book: Book,
    chapterCount: Int,
    tocNodeCount: Int,
    hasCoverChapter: Boolean,
    firstChapterPath: String?,
): List<BookParseDiagnosticRow> {
    val resolvedAuto = book.resolveWritingLayout(WritingMode.Auto)
    val declaredWriting = buildString {
        append("wm=")
        append(book.primaryWritingMode?.ifBlank { "-" } ?: "-")
        append(", ppd=")
        append(book.pageProgressionDirection?.ifBlank { "-" } ?: "-")
        append(" -> ")
        append(resolvedAuto.writingDirection.name)
        append('/')
        append(resolvedAuto.progression.name)
    }
    val chapterSummary = buildString {
        append("chapters=$chapterCount, toc=$tocNodeCount, coverCh=$hasCoverChapter")
        append(", illus=${book.illustrations.size}")
        if (!firstChapterPath.isNullOrBlank()) {
            append(" · ch0=$firstChapterPath")
        }
    }
    val coverProbeSummary = buildString {
        append(book.coverProbeState.name)
        if (!book.coverPath.isNullOrBlank()) {
            append(" · ")
            append(book.coverPath)
        }
    }
    return listOf(
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_identity,
            value = "#${book.id} · ${book.bookUuid.ifBlank { "-" }}",
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_hash,
            value = book.fileHash?.ifBlank { "-" } ?: "-",
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_writing,
            value = declaredWriting,
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_chapters,
            value = chapterSummary,
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_cover_probe,
            value = coverProbeSummary,
        ),
        BookParseDiagnosticRow(
            labelRes = R.string.book_detail_diag_sandbox_uri,
            value = book.fileUri.ifBlank { "-" },
        ),
    )
}
