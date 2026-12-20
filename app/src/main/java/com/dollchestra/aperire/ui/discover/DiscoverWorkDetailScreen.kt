package com.dollchestra.aperire.ui.discover

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.rememberNavigationEventState
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.extension.ClickableTag
import com.dollchestra.aperire.domain.extension.ExtraDetailSection
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.extension.SemanticMetric
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.ui.components.category.CategoryAssignmentDialog
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.TransferTopBarAction
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptySectionCard
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyState
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateDecoration
import com.dollchestra.aperire.ui.designsystem.kit.AperireEmptyStateTone
import com.dollchestra.aperire.ui.designsystem.kit.AperireListSpacing
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireTickerText
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveSegmentedListItem
import com.dollchestra.aperire.ui.designsystem.kit.ExpressiveToggleIconButton
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.SectionHeader
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedExpandChevron
import com.dollchestra.aperire.ui.designsystem.kit.SegmentedGroup
import com.dollchestra.aperire.ui.designsystem.kit.segmentedGroup
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import com.dollchestra.aperire.ui.designsystem.theme.CardShape
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.designsystem.theme.PillShape
import kotlinx.coroutines.launch

private val WorkDetailInfoLabelWidth = 88.dp
private val WorkDetailActionHeight = 48.dp
private val WorkDetailSelectionBarExtraBottom = 88.dp
private const val WorkDetailSynopsisCollapsedLines = 4

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun DiscoverWorkDetailScreen(
    viewModel: DiscoverWorkDetailViewModel,
    onBack: () -> Unit,
    onOpenBook: (bookId: Long) -> Unit,
    onOpenOnlineReader: (extensionId: String, workId: String, chapterId: String?, workTitle: String) -> Unit,
    onOpenTransfers: () -> Unit,
    onOpenAuthor: (extensionId: String, authorId: String, authorName: String) -> Unit,
    onSearchTag: (extensionId: String, tag: ClickableTag) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentResources by rememberUpdatedState(LocalResources.current)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showCreateCategorySheet by remember { mutableStateOf(false) }
    var showRemoveFromShelfDialog by remember { mutableStateOf(false) }

    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    ScopedNavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = state.isSelectionMode,
        onBackComplete = { viewModel.toggleSelectionMode() },
    )

    val triggerDownload: (Boolean) -> Unit = { selectedOnly ->
        val taskId = viewModel.enqueueDownload(selectedOnly = selectedOnly)
        if (taskId != null) {
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val res = snackbarHostState.showSnackbar(
                    message = currentResources.getString(R.string.discover_work_cache_queued),
                    actionLabel = currentResources.getString(R.string.discover_work_view_transfers),
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    onOpenTransfers()
                }
            }
        }
    }

    val triggerAddToShelf: (List<Long>) -> Unit = { categoryIds ->
        coroutineScope.launch {
            val result = viewModel.addToShelf(categoryIds)
            val message = if (result.isSuccess) {
                currentResources.getString(R.string.discover_work_added_to_shelf)
            } else {
                currentResources.getString(R.string.discover_work_add_to_shelf_failed)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val triggerShelfRowClick: () -> Unit = {
        if (state.localBookId == null && state.allCategories.isEmpty()) {
            triggerAddToShelf(emptyList())
        } else {
            showCategoryDialog = true
        }
    }

    val triggerRemoveFromShelf: () -> Unit = {
        coroutineScope.launch {
            val result = viewModel.removeFromShelf()
            val message = if (result.isSuccess) {
                currentResources.getString(R.string.discover_work_removed_from_shelf)
            } else {
                currentResources.getString(R.string.discover_work_remove_from_shelf_failed)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    if (showCategoryDialog) {
        CategoryAssignmentDialog(
            allCategories = state.allCategories,
            assignedCategories = state.bookCategories,
            onDismissRequest = { showCategoryDialog = false },
            onCreateCategory = {
                showCategoryDialog = false
                showCreateCategorySheet = true
            },
            onConfirm = { selectedIds ->
                showCategoryDialog = false
                if (state.localBookId == null) {
                    triggerAddToShelf(selectedIds)
                } else {
                    coroutineScope.launch {
                        viewModel.updateBookCategories(selectedIds)
                    }
                }
            },
        )
    }

    if (showCreateCategorySheet) {
        val shelfBooks by viewModel.shelfBooksFlow.collectAsState(initial = emptyList())
        val existingCategoryNames = remember(state.allCategories) {
            state.allCategories.map { it.name }.toSet()
        }
        CategoryEditorSheet(
            books = shelfBooks,
            existingCategoryNames = existingCategoryNames,
            onDismissRequest = {
                showCreateCategorySheet = false
                showCategoryDialog = true
            },
            onConfirm = { result ->
                viewModel.createCategory(
                    name = result.name,
                    autoRule = result.autoRule,
                )
                showCreateCategorySheet = false
                showCategoryDialog = true
            },
        )
    }

    if (showRemoveFromShelfDialog) {
        AperireConfirmDialog(
            title = stringResource(R.string.book_detail_remove_confirm_title),
            message = stringResource(R.string.discover_work_remove_confirm_note),
            icon = AperireIcons.Delete,
            isDestructive = true,
            confirmText = stringResource(R.string.book_detail_remove_action),
            onConfirm = {
                showRemoveFromShelfDialog = false
                triggerRemoveFromShelf()
            },
            onDismiss = { showRemoveFromShelfDialog = false },
        )
    }

    AperireScaffold(
        title = state.displayTitle.ifBlank { state.manifest?.name.orEmpty() },
        modifier = modifier,
        onBack = onBack,
        contentWidth = AperireContentWidth.Readable,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        actions = {
            TransferTopBarAction(onClick = onOpenTransfers)
            val webUrl = state.detail?.webUrl
            if (webUrl != null) {
                WorkDetailOverflowMenu(
                    expanded = showOverflowMenu,
                    onExpand = { showOverflowMenu = true },
                    onDismiss = { showOverflowMenu = false },
                    onOpenInBrowser = {
                        showOverflowMenu = false
                        openExternalBrowser(context, webUrl)
                    },
                    onCopyLink = {
                        showOverflowMenu = false
                        copyToClipboard(context, state.displayTitle, webUrl)
                        Toast.makeText(context, R.string.discover_work_link_copied, Toast.LENGTH_SHORT).show()
                    },
                    onRefresh = {
                        showOverflowMenu = false
                        viewModel.load()
                    },
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = state.isSelectionMode && state.detail != null,
                enter = slideInVertically(animationSpec = MotionTokens.smoothPlacement()) { it },
                exit = slideOutVertically(animationSpec = MotionTokens.snappyToggle()) { it },
            ) {
                ChapterSelectionActionBar(
                    selectedCount = state.selectedChapterIds.size,
                    totalCount = state.episodes.size,
                    onSelectAll = viewModel::selectAllChapters,
                    onClear = viewModel::clearSelection,
                    onDownloadSelection = { triggerDownload(true) },
                )
            }
        },
    ) { contentPadding ->
        val detail = state.detail
        val error = state.error

        when {
            state.isLoading && detail == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    ContainedLoadingIndicator()
                }
            }

            error != null && detail == null -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    AperireEmptyState(
                        title = stringResource(R.string.discover_error_title),
                        description = resolveDiscoverErrorMessage(context, error),
                        icon = AperireIcons.ErrorOutline,
                        decoration = AperireEmptyStateDecoration.Interrupted,
                        tone = AperireEmptyStateTone.Error,
                        action = {
                            Button(onClick = viewModel::load, shape = PillShape) {
                                Text(stringResource(R.string.discover_retry))
                            }
                        },
                    )
                }
            }

            detail != null -> {
                WorkDetailLoadedContent(
                    state = state,
                    detail = detail,
                    contentPadding = contentPadding,
                    onOpenBook = onOpenBook,
                    onOpenOnlineReader = onOpenOnlineReader,
                    onShelfClick = triggerShelfRowClick,
                    onRequestRemoveFromShelf = { showRemoveFromShelfDialog = true },
                    onCacheAll = { triggerDownload(false) },
                    onOpenAuthor = onOpenAuthor,
                    onSearchTag = onSearchTag,
                    onToggleSelectionMode = { preselect -> viewModel.toggleSelectionMode(preselect) },
                    onToggleReverseOrder = viewModel::toggleReverseOrder,
                    onToggleVolumeSelection = viewModel::toggleVolumeSelection,
                    onToggleChapterSelection = viewModel::toggleChapterSelection,
                    onLoadMoreToc = viewModel::loadMoreToc,
                    onCopyText = { label, text -> copyValueWithFeedback(context, label, text) },
                )
            }
        }
    }
}

@Composable
private fun WorkDetailOverflowMenu(
    expanded: Boolean,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onCopyLink: () -> Unit,
    onRefresh: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box {
        ExpressiveToggleIconButton(
            icon = AperireIcons.MoreVert,
            contentDescription = null,
            onClick = onExpand,
        )
        MaterialTheme(shapes = Shapes(), typography = Typography()) {
            DropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = onDismiss,
            ) {
                val menuItems = listOf(
                    Triple(stringResource(R.string.discover_work_open_in_browser), AperireIcons.OpenInNew, onOpenInBrowser),
                    Triple(stringResource(R.string.discover_work_copy_link), AperireIcons.ContentCopy, onCopyLink),
                    Triple(stringResource(R.string.discover_refresh), AperireIcons.Refresh, onRefresh),
                )
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShapes(),
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    menuItems.forEachIndexed { index, (label, icon, action) ->
                        SelectableDropdownMenuItem(
                            text = { Text(label) },
                            selected = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                action()
                            },
                            shapes = MenuDefaults.itemShape(index = index, count = menuItems.size),
                            leadingIcon = {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkDetailLoadedContent(
    state: DiscoverWorkDetailUiState,
    detail: RemoteWorkDetail,
    contentPadding: PaddingValues,
    onOpenBook: (bookId: Long) -> Unit,
    onOpenOnlineReader: (extensionId: String, workId: String, chapterId: String?, workTitle: String) -> Unit,
    onShelfClick: () -> Unit,
    onRequestRemoveFromShelf: () -> Unit,
    onCacheAll: () -> Unit,
    onOpenAuthor: (extensionId: String, authorId: String, authorName: String) -> Unit,
    onSearchTag: (extensionId: String, tag: ClickableTag) -> Unit,
    onToggleSelectionMode: (preselectChapterId: String?) -> Unit,
    onToggleReverseOrder: () -> Unit,
    onToggleVolumeSelection: (groupId: String) -> Unit,
    onToggleChapterSelection: (chapterId: String) -> Unit,
    onLoadMoreToc: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    val currentOnLoadMoreToc by rememberUpdatedState(onLoadMoreToc)
    val orderedToc = remember(state.toc, state.isReversedOrder) {
        if (state.isReversedOrder) reverseTocPreservingGroups(state.toc) else state.toc
    }
    val hasInfoSection = detail.description.isNotBlank() || detail.metrics.isNotEmpty() || detail.tags.isNotEmpty()
    val extraBottom = if (state.isSelectionMode) WorkDetailSelectionBarExtraBottom else 0.dp
    LazyColumn(
        contentPadding = PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding() + extraBottom,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "work_hero") {
            WorkDetailHeroHeader(
                detail = detail,
                extensionName = state.manifest?.name,
                supportsAuthorPage = state.supportsAuthorPage,
                localBookId = state.localBookId,
                hasUnreadUpdate = state.hasUnreadUpdate,
                onAuthorClick = {
                    val authorId = detail.authorId
                    if (!authorId.isNullOrBlank()) {
                        onOpenAuthor(state.extensionId, authorId, detail.authorName)
                    }
                },
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }

        item(key = "work_primary_read") {
            WorkDetailReadButton(
                isInLibrary = state.localBookId != null,
                hasChapters = state.episodes.isNotEmpty(),
                onStartReading = {
                    val localId = state.localBookId
                    if (localId != null) {
                        onOpenBook(localId)
                    } else {
                        val firstChapterId = state.episodes.firstOrNull()?.id
                        onOpenOnlineReader(state.extensionId, state.workId, firstChapterId, detail.title)
                    }
                },
                modifier = Modifier.padding(bottom = AperireListSpacing.BlockGap),
            )
        }

        item(key = "work_shelf_row") {
            WorkDetailShelfRow(
                isInLibrary = state.localBookId != null,
                hasChapters = state.episodes.isNotEmpty(),
                categories = state.bookCategories,
                isAddingToShelf = state.isAddingToShelf,
                isRemovingFromShelf = state.isRemovingFromShelf,
                onShelfClick = onShelfClick,
                onRequestRemoveFromShelf = onRequestRemoveFromShelf,
                modifier = Modifier.padding(bottom = AperireListSpacing.SectionGap),
            )
        }

        if (hasInfoSection) {
            item(key = "work_info_section") {
                WorkDetailInfoSection(
                    detail = detail,
                    onCopyText = onCopyText,
                    onTagClick = { tag -> onSearchTag(state.extensionId, tag) },
                    modifier = Modifier.padding(bottom = AperireListSpacing.SectionGap),
                )
            }
        }

        detail.extraSections.forEachIndexed { idx, section ->
            item(key = "work_extra_$idx") {
                WorkDetailExtraSectionBlock(
                    section = section,
                    modifier = Modifier.padding(bottom = AperireListSpacing.SectionGap),
                )
            }
        }

        item(key = "work_toc_header") {
            WorkDetailTocHeader(
                episodeCount = state.episodes.size,
                cachedCount = state.cachedEpisodeCount,
                selectedCount = state.selectedChapterIds.size,
                hasUnreadUpdate = state.hasUnreadUpdate,
                isAllCachedOffline = state.isAllCachedOffline,
                isReversedOrder = state.isReversedOrder,
                isSelectionMode = state.isSelectionMode,
                onCacheAll = onCacheAll,
                onToggleReverse = onToggleReverseOrder,
                onToggleSelection = { onToggleSelectionMode(null) },
            )
        }

        workDetailTocItems(
            state = state,
            detailTitle = detail.title,
            orderedToc = orderedToc,
            onOpenOnlineReader = onOpenOnlineReader,
            onToggleSelectionMode = onToggleSelectionMode,
            onToggleVolumeSelection = onToggleVolumeSelection,
            onToggleChapterSelection = onToggleChapterSelection,
            onLoadMoreToc = { currentOnLoadMoreToc() },
        )
    }
}

private fun LazyListScope.workDetailTocItems(
    state: DiscoverWorkDetailUiState,
    detailTitle: String,
    orderedToc: List<RemoteTocNode>,
    onOpenOnlineReader: (extensionId: String, workId: String, chapterId: String?, workTitle: String) -> Unit,
    onToggleSelectionMode: (preselectChapterId: String?) -> Unit,
    onToggleVolumeSelection: (groupId: String) -> Unit,
    onToggleChapterSelection: (chapterId: String) -> Unit,
    onLoadMoreToc: () -> Unit,
) {
    if (orderedToc.isEmpty()) {
        item(key = "work_toc_empty") {
            AperireEmptySectionCard(
                title = stringResource(R.string.discover_work_toc_empty),
                icon = AperireIcons.MenuBook,
            )
        }
        return
    }
    val groups = splitTocIntoVisualSegments(orderedToc)
    val canAutoLoadMoreToc = state.hasMoreToc &&
        !state.isLoading &&
        !state.isLoadingMoreToc &&
        state.tocLoadMoreError == null &&
        !state.isReversedOrder
    groups.forEachIndexed { segIdx, segment ->
        segment.groupHeader?.let { header ->
            item(key = "toc_group_${header.id}_$segIdx") {
                TocGroupHeaderRow(
                    title = header.title,
                    isSelectionMode = state.isSelectionMode,
                    onSelectVolume = { onToggleVolumeSelection(header.id) },
                    modifier = Modifier.padding(
                        top = if (segIdx == 0) 2.dp else 6.dp,
                        bottom = 6.dp,
                    ),
                )
            }
        }
        if (segment.episodes.isNotEmpty()) {
            val isLastSegment = segIdx == groups.lastIndex
            segmentedGroup(
                keyPrefix = "toc_seg_$segIdx",
                bottomSpacing = if (segIdx < groups.lastIndex) AperireListSpacing.BlockGap else 0.dp,
            ) {
                segment.episodes.forEachIndexed { epIdx, episode ->
                    item(key = episode.id) {
                        if (isLastSegment && canAutoLoadMoreToc && epIdx >= segment.episodes.lastIndex - 3) {
                            LaunchedEffect(state.tocPage, state.toc.size) {
                                onLoadMoreToc()
                            }
                        }
                        TocEpisodeSegmentedRow(
                            episode = episode,
                            isCached = episode.id in state.cachedChapterIds,
                            isSelectionMode = state.isSelectionMode,
                            isSelected = episode.id in state.selectedChapterIds,
                            onClick = {
                                if (state.isSelectionMode) {
                                    onToggleChapterSelection(episode.id)
                                } else {
                                    onOpenOnlineReader(
                                        state.extensionId,
                                        state.workId,
                                        episode.id,
                                        detailTitle,
                                    )
                                }
                            },
                            onLongClick = {
                                if (!state.isSelectionMode) {
                                    onToggleSelectionMode(episode.id)
                                } else {
                                    onToggleChapterSelection(episode.id)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (state.isLoadingMoreToc || state.hasMoreToc || state.tocLoadMoreError != null) {
        item(key = "work_toc_footer") {
            WorkDetailTocFooter(
                isLoadingMore = state.isLoadingMoreToc,
                hasMore = state.hasMoreToc,
                error = state.tocLoadMoreError,
                onLoadMore = onLoadMoreToc,
            )
        }
    }
}

@Composable
private fun WorkDetailTocFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: Throwable?,
    onLoadMore: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        when {
            isLoadingMore -> {
                CircularProgressIndicator(
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(24.dp),
                )
            }
            error != null -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = resolveDiscoverErrorMessage(context, error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onLoadMore, shape = PillShape) {
                        Text(stringResource(R.string.discover_retry))
                    }
                }
            }
            hasMore -> {
                TextButton(onClick = onLoadMore, shape = PillShape) {
                    Text(stringResource(R.string.discover_work_toc_load_more))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkDetailHeroHeader(
    detail: RemoteWorkDetail,
    extensionName: String?,
    supportsAuthorPage: Boolean,
    localBookId: Long?,
    hasUnreadUpdate: Boolean,
    onAuthorClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val statusRes = detail.status.labelResOrNull()

    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth(),
    ) {
        RemoteWorkCover(
            title = detail.title,
            authorName = detail.authorName,
            coverUrl = detail.coverUrl,
            shape = CardShape,
            modifier = Modifier.width(108.dp),
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = detail.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )

            val subtitle = detail.subtitle
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (detail.authorName.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(PillShape)
                        .then(if (supportsAuthorPage) Modifier.clickable(onClick = onAuthorClick) else Modifier)
                        .padding(vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = AperireIcons.Person,
                        contentDescription = null,
                        tint = if (supportsAuthorPage) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = detail.authorName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (supportsAuthorPage) colors.primary else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (supportsAuthorPage) {
                        Icon(
                            imageVector = AperireIcons.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!extensionName.isNullOrBlank()) {
                    CompactMetaPill(
                        text = extensionName,
                        containerColor = colors.surfaceContainerHighest,
                        contentColor = colors.onSurfaceVariant,
                    )
                }
                val genre = detail.genre
                if (!genre.isNullOrBlank()) {
                    CompactMetaPill(
                        text = genre,
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    )
                }
                if (statusRes != null) {
                    CompactMetaPill(
                        text = stringResource(statusRes),
                        containerColor = colors.surfaceContainerHigh,
                        contentColor = colors.onSurfaceVariant,
                    )
                }
                if (localBookId != null && hasUnreadUpdate) {
                    CompactMetaPill(
                        text = stringResource(R.string.discover_update_available),
                        containerColor = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                        leadingIcon = AperireIcons.NewReleases,
                    )
                }
                detail.badges.forEach { badge ->
                    SemanticBadgePill(badge = badge)
                }
            }
        }
    }
}

@Composable
private fun WorkDetailReadButton(
    isInLibrary: Boolean,
    hasChapters: Boolean,
    onStartReading: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onStartReading,
        enabled = hasChapters,
        shape = PillShape,
        modifier = modifier
            .fillMaxWidth()
            .height(WorkDetailActionHeight),
    ) {
        Icon(AperireIcons.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(
                if (isInLibrary) R.string.discover_work_continue_reading else R.string.discover_work_open_book
            ),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WorkDetailShelfRow(
    isInLibrary: Boolean,
    hasChapters: Boolean,
    categories: List<Category>,
    isAddingToShelf: Boolean,
    isRemovingFromShelf: Boolean,
    onShelfClick: () -> Unit,
    onRequestRemoveFromShelf: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isBusy = isAddingToShelf || isRemovingFromShelf
    val canInteract = (isInLibrary || hasChapters) && !isBusy

    SegmentedGroup(modifier = modifier.fillMaxWidth()) {
        item(key = "shelf_membership") {
            ExpressiveSegmentedListItem(
                selected = false,
                onClick = if (canInteract) onShelfClick else null,
                leadingContent = {
                    Text(
                        text = stringResource(R.string.discover_work_shelf),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.width(WorkDetailInfoLabelWidth),
                    )
                },
                content = {
                    if (!isInLibrary) {
                        Text(
                            text = stringResource(R.string.discover_work_not_in_shelf),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.outline,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(vertical = 2.dp),
                        ) {
                            if (categories.isEmpty()) {
                                CompactMetaPill(
                                    text = stringResource(R.string.discover_work_shelf_default),
                                    containerColor = colors.secondaryContainer.copy(alpha = 0.8f),
                                    contentColor = colors.onSecondaryContainer,
                                )
                            } else {
                                categories.forEach { category ->
                                    CompactMetaPill(
                                        text = category.name,
                                        containerColor = colors.secondaryContainer.copy(alpha = 0.8f),
                                        contentColor = colors.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                },
                trailingContent = {
                    if (!isInLibrary) {
                        if (isAddingToShelf) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = AperireIcons.Add,
                                contentDescription = stringResource(R.string.discover_work_add_to_shelf),
                                tint = if (canInteract) colors.primary else colors.outline,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Edit,
                                contentDescription = stringResource(R.string.book_detail_categories_edit),
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            val removeLabel = stringResource(R.string.book_detail_remove_from_shelf)
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                                    TooltipAnchorPosition.Below
                                ),
                                tooltip = {
                                    PlainTooltip {
                                        Text(removeLabel)
                                    }
                                },
                                state = rememberTooltipState(),
                            ) {
                                IconButton(
                                    onClick = onRequestRemoveFromShelf,
                                    enabled = !isBusy,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    if (isRemovingFromShelf) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = AperireIcons.Delete,
                                            contentDescription = removeLabel,
                                            tint = colors.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun WorkDetailInfoSection(
    detail: RemoteWorkDetail,
    onCopyText: (label: String, text: String) -> Unit,
    onTagClick: (ClickableTag) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(title = stringResource(R.string.discover_work_section_info))
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            if (detail.description.isNotBlank()) {
                item(key = "synopsis") {
                    WorkDetailSynopsisRow(description = detail.description)
                }
            }
            detail.metrics.forEachIndexed { idx, metric ->
                item(key = "metric_${idx}_${metric.label}") {
                    WorkDetailMetricRow(
                        metric = metric,
                        onLongClick = { onCopyText(metric.label, metric.value) },
                    )
                }
            }
            if (detail.tags.isNotEmpty()) {
                item(key = "tags") {
                    WorkDetailTagsRow(
                        tags = detail.tags,
                        onTagClick = onTagClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkDetailSynopsisRow(description: String) {
    var expanded by remember(description) { mutableStateOf(false) }
    var isOverflowing by remember(description) { mutableStateOf(false) }

    ExpressiveSegmentedListItem(
        selected = false,
        onClick = if (isOverflowing || expanded) {
            { expanded = !expanded }
        } else {
            null
        },
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = MotionTokens.SmoothPlacementIntSize)
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else WorkDetailSynopsisCollapsedLines,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 22.sp,
                    onTextLayout = { layout ->
                        if (!expanded) {
                            isOverflowing = layout.hasVisualOverflow
                        }
                    },
                )
                if (isOverflowing || expanded) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(
                                if (expanded) R.string.discover_work_collapse else R.string.discover_work_expand
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        SegmentedExpandChevron(
                            expanded = expanded,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 16.dp,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun WorkDetailMetricRow(
    metric: SemanticMetric,
    onLongClick: () -> Unit,
) {
    ExpressiveSegmentedListItem(
        selected = false,
        onLongClick = onLongClick,
        leadingContent = {
            Text(
                text = metric.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(WorkDetailInfoLabelWidth),
            )
        },
        content = {
            Text(
                text = metric.value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkDetailTagsRow(
    tags: List<ClickableTag>,
    onTagClick: (ClickableTag) -> Unit,
) {
    ExpressiveSegmentedListItem(
        selected = false,
        leadingContent = {
            Text(
                text = stringResource(R.string.discover_work_tags),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(WorkDetailInfoLabelWidth),
            )
        },
        content = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                tags.forEach { tag ->
                    WorkDetailTagPill(
                        text = tag.label,
                        onClick = { onTagClick(tag) },
                    )
                }
            }
        },
    )
}

@Composable
private fun WorkDetailTagPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .clip(PillShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun WorkDetailExtraSectionBlock(
    section: ExtraDetailSection,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(title = section.title)
        SegmentedGroup(modifier = Modifier.fillMaxWidth()) {
            val body = section.body
            if (!body.isNullOrBlank()) {
                item(key = "body") {
                    ExpressiveSegmentedListItem {
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            section.items.forEachIndexed { idx, line ->
                item(key = "item_$idx") {
                    ExpressiveSegmentedListItem {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkDetailTocHeader(
    episodeCount: Int,
    cachedCount: Int,
    selectedCount: Int,
    hasUnreadUpdate: Boolean,
    isAllCachedOffline: Boolean,
    isReversedOrder: Boolean,
    isSelectionMode: Boolean,
    onCacheAll: () -> Unit,
    onToggleReverse: () -> Unit,
    onToggleSelection: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tocTitle = when {
        isSelectionMode -> {
            val selectedLabel = pluralStringResource(
                R.plurals.discover_work_selected_count,
                selectedCount,
                selectedCount,
            )
            "${stringResource(R.string.discover_work_toc)} · $selectedLabel"
        }
        cachedCount > 0 -> pluralStringResource(
            R.plurals.discover_work_toc_with_cached,
            cachedCount,
            episodeCount,
            cachedCount,
        )
        else -> stringResource(R.string.discover_work_toc_count, episodeCount)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp),
    ) {
        SectionHeader(
            title = tocTitle,
            animateNumbers = true,
            modifier = Modifier.weight(1f),
        )
        if (!isSelectionMode && episodeCount > 0) {
            val cacheIcon = if (isAllCachedOffline && !hasUnreadUpdate) AperireIcons.Sync else AperireIcons.Download
            val cacheLabel = stringResource(
                when {
                    hasUnreadUpdate -> R.string.discover_work_update_book
                    isAllCachedOffline -> R.string.discover_remote_check_updates
                    else -> R.string.discover_work_cache_offline
                }
            )
            TocHeaderIconActionButton(
                icon = cacheIcon,
                label = cacheLabel,
                containerColor = if (hasUnreadUpdate) colors.tertiaryContainer else Color.Transparent,
                contentColor = if (hasUnreadUpdate) colors.onTertiaryContainer else colors.onSurfaceVariant,
                onClick = onCacheAll,
            )
        }
        if (episodeCount > 1) {
            TocHeaderIconToggleButton(
                checked = isReversedOrder,
                icon = AperireIcons.SwapVert,
                label = stringResource(R.string.discover_work_reverse_order),
                onClick = onToggleReverse,
            )
        }
        if (episodeCount > 0) {
            TocHeaderIconToggleButton(
                checked = isSelectionMode,
                icon = if (isSelectionMode) AperireIcons.Check else AperireIcons.Checklist,
                label = stringResource(
                    if (isSelectionMode) R.string.discover_work_done_selection
                    else R.string.discover_work_select_chapters
                ),
                onClick = onToggleSelection,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TocHeaderIconActionButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val haptics = AperireHaptics.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip {
                Text(label)
            }
        },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = {
                haptics.confirm()
                onClick()
            },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TocHeaderIconToggleButton(
    checked: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val haptics = AperireHaptics.current
    val colors = MaterialTheme.colorScheme
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            PlainTooltip {
                Text(label)
            }
        },
        state = rememberTooltipState(),
    ) {
        IconButton(
            onClick = {
                haptics.toggle(!checked)
                onClick()
            },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = if (checked) colors.secondaryContainer else Color.Transparent,
                contentColor = if (checked) colors.onSecondaryContainer else colors.onSurfaceVariant,
            ),
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun TocGroupHeaderRow(
    title: String,
    isSelectionMode: Boolean,
    onSelectVolume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 4.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (isSelectionMode) {
            TextButton(onClick = onSelectVolume, shape = PillShape) {
                Text(stringResource(R.string.discover_work_select_volume))
            }
        }
    }
}

@Composable
private fun TocEpisodeSegmentedRow(
    episode: RemoteTocNode,
    isCached: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dateMeta = episode.publishedAt?.take(10) ?: episode.updatedAt?.take(10)

    ExpressiveSegmentedListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        selected = isSelectionMode && isSelected,
        leadingContent = if (isSelectionMode) {
            {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = null,
                )
            }
        } else {
            null
        },
        content = {
            Text(
                text = episode.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = if (dateMeta != null || episode.requiresAuth) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (dateMeta != null) {
                        Text(
                            text = dateMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (episode.requiresAuth) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = AperireIcons.Lock,
                                contentDescription = null,
                                tint = colors.tertiary,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = stringResource(R.string.discover_work_episode_auth_required),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.tertiary,
                            )
                        }
                    }
                }
            }
        } else {
            null
        },
        trailingContent = if (!isSelectionMode) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isCached) {
                        Icon(
                            imageVector = AperireIcons.DownloadDone,
                            contentDescription = stringResource(R.string.discover_work_chapter_cached),
                            tint = colors.primary.copy(alpha = 0.8f),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Icon(
                        imageVector = AperireIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.outline,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ChapterSelectionActionBar(
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onDownloadSelection: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (selectedCount < totalCount) {
                TextButton(onClick = onSelectAll, shape = PillShape) {
                    Text(stringResource(R.string.discover_work_select_all))
                }
            } else {
                TextButton(onClick = onClear, shape = PillShape) {
                    Text(stringResource(R.string.discover_work_clear_selection))
                }
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onDownloadSelection,
                enabled = selectedCount > 0,
                shape = PillShape,
            ) {
                Icon(AperireIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                AperireTickerText(
                    text = stringResource(R.string.discover_work_cache_selected, selectedCount),
                    fontWeight = FontWeight.SemiBold,
                    label = "discover_work_cache_selected_ticker",
                )
            }
        }
    }
}

private data class TocVisualSegment(
    val groupHeader: RemoteTocNode?,
    val episodes: List<RemoteTocNode>,
)

private fun splitTocIntoVisualSegments(toc: List<RemoteTocNode>): List<TocVisualSegment> {
    val segments = mutableListOf<TocVisualSegment>()
    var currentHeader: RemoteTocNode? = null
    var currentEpisodes = mutableListOf<RemoteTocNode>()

    for (node in toc) {
        if (node.isGroup) {
            if (currentHeader != null || currentEpisodes.isNotEmpty()) {
                segments.add(TocVisualSegment(currentHeader, currentEpisodes))
            }
            currentHeader = node
            currentEpisodes = mutableListOf()
        } else {
            currentEpisodes.add(node)
        }
    }
    if (currentHeader != null || currentEpisodes.isNotEmpty()) {
        segments.add(TocVisualSegment(currentHeader, currentEpisodes))
    }
    return segments
}

private fun reverseTocPreservingGroups(toc: List<RemoteTocNode>): List<RemoteTocNode> {
    val segments = splitTocIntoVisualSegments(toc)
    return buildList(toc.size) {
        for (segment in segments.asReversed()) {
            segment.groupHeader?.let(::add)
            addAll(segment.episodes.asReversed())
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun copyValueWithFeedback(context: Context, label: String, text: String) {
    copyToClipboard(context, label, text)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, context.getString(R.string.book_detail_copied), Toast.LENGTH_SHORT).show()
    }
}

@Preview(name = "TOC Pagination Footer - Light", showBackground = true, widthDp = 411)
@Preview(
    name = "TOC Pagination Footer - Dark",
    showBackground = true,
    widthDp = 411,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun WorkDetailTocFooterPreview() {
    AperireTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                WorkDetailTocFooter(
                    isLoadingMore = false,
                    hasMore = true,
                    error = null,
                    onLoadMore = {},
                )
                WorkDetailTocFooter(
                    isLoadingMore = true,
                    hasMore = true,
                    error = null,
                    onLoadMore = {},
                )
                WorkDetailTocFooter(
                    isLoadingMore = false,
                    hasMore = true,
                    error = IllegalStateException("Network timeout"),
                    onLoadMore = {},
                )
            }
        }
    }
}
