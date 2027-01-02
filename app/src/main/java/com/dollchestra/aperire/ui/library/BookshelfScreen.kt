package com.dollchestra.aperire.ui.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.node.Ref
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dollchestra.aperire.LocalStartupSplashCleared
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.isOpeningAsCover
import com.dollchestra.aperire.domain.book.resolveImportOrigin
import com.dollchestra.aperire.ui.components.cloud.CloudUploadDestinationSheet
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.BookshelfSubGroupStyle
import com.dollchestra.aperire.domain.library.BookshelfViewMode
import com.dollchestra.aperire.domain.library.Category
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.ui.components.category.CategoryAssignmentDialog
import com.dollchestra.aperire.ui.components.category.CategoryBooksPickerSheet
import com.dollchestra.aperire.ui.components.category.CategoryEditorSheet
import com.dollchestra.aperire.ui.components.category.computeCategoryAssignmentStates
import com.dollchestra.aperire.ui.components.category.MergeGroupsSheet
import com.dollchestra.aperire.ui.components.resolveDisplayName
import com.dollchestra.aperire.domain.library.CloudSyncOutcome
import com.dollchestra.aperire.domain.library.RemoteUpdateBatchOutcome
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.buildGroupBookDisplayItems
import com.dollchestra.aperire.domain.library.buildSubGroupDisplayItems
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.library.toAliasScope
import com.dollchestra.aperire.ui.designsystem.icons.AperireIcons
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.AperireContentWidth
import com.dollchestra.aperire.ui.designsystem.kit.AperireConfirmDialog
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffoldDefaults
import com.dollchestra.aperire.ui.designsystem.kit.AperireTopBarTier
import com.dollchestra.aperire.ui.designsystem.kit.AperireDockScrollToTopController
import com.dollchestra.aperire.ui.components.book.BookCardStyle
import com.dollchestra.aperire.ui.designsystem.theme.AperireHaptics
import com.dollchestra.aperire.ui.designsystem.theme.MotionTokens
import com.dollchestra.aperire.ui.components.currentJavaLocale
import com.dollchestra.aperire.ui.designsystem.kit.PredictiveBackProgressState
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.rememberPredictiveBackProgressState
import com.dollchestra.aperire.ui.navigation.LocalCoverAnchorVisibleProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

private val BOOKSHELF_CONTENT_TOP_SPACING = 6.dp

internal val BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT = AperireScaffoldDefaults.FeatherThreshold

internal const val BOOKSHELF_CATEGORY_PAGER_TEST_TAG = "bookshelf_category_pager"
private const val BOOKSHELF_CATEGORY_PAGER_SNAP_THRESHOLD = 0.35f
private const val BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON = 0.005f
private const val BOOKSHELF_REVEAL_DURATION_MS = 680
private const val BOOKSHELF_REVEAL_SCROLL_DISMISS_MS = 180
private val BOOKSHELF_REVEAL_EASING = CubicBezierEasing(0.30f, 0.05f, 0.65f, 1.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberBookshelfTopBarBehavior(selecting: Boolean): TopAppBarScrollBehavior {
    val state = rememberTopAppBarState()
    val scrolling = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state = state)
    val pinned = TopAppBarDefaults.pinnedScrollBehavior(state = state)
    var previousFraction by remember(state) { mutableStateOf<Float?>(null) }
    LaunchedEffect(selecting, state) {
        if (!selecting && previousFraction == null) return@LaunchedEffect
        // Material establishes the collapse range only after measuring the large title.
        snapshotFlow { state.heightOffsetLimit }.first { it > -Float.MAX_VALUE && it < 0f }
        if (previousFraction == null) previousFraction = state.collapsedFraction
        val target = if (selecting) 1f else previousFraction ?: 0f
        animate(
            initialValue = state.collapsedFraction,
            targetValue = target,
            animationSpec = MotionTokens.SnappyNoBounceFloat,
        ) { fraction, _ -> state.heightOffset = state.heightOffsetLimit * fraction }
        if (!selecting) previousFraction = null
    }
    return if (selecting || previousFraction != null) pinned else scrolling
}

sealed interface BookshelfAction {
    data class OpenBook(val bookId: Long, val chapterIndex: Int?, val isCover: Boolean) : BookshelfAction
    data class OpenBookDetail(val bookId: Long) : BookshelfAction
    data object Refresh : BookshelfAction
    data class SelectCategory(val category: BookshelfCategory) : BookshelfAction
    data class AddCategory(
        val name: String,
        val autoRule: CategoryAutoRule? = null,
        val selectAfterCreate: Boolean = true
    ) : BookshelfAction
    data class UpdateCategory(
        val categoryId: Long,
        val name: String,
        val autoRule: CategoryAutoRule? = null,
    ) : BookshelfAction
    data class UpdateBooksCategories(
        val bookIds: Set<Long>,
        val addCategoryIds: Set<Long>,
        val removeCategoryIds: Set<Long>,
    ) : BookshelfAction
    data class MergeGroups(
        val scope: GroupAliasScope,
        val canonicalName: String,
        val sourceNames: List<String>
    ) : BookshelfAction
    data class SetPinnedItems(
        val bookUuids: Set<String> = emptySet(),
        val groups: Set<BookshelfPinnedGroup> = emptySet(),
        val pinned: Boolean
    ) : BookshelfAction
    data class DeleteBooks(val bookIds: Set<Long>) : BookshelfAction
    data class MarkBooksAsFinished(val bookIds: Set<Long>) : BookshelfAction
    data class ResetBooksProgress(val bookIds: Set<Long>) : BookshelfAction
    data class SetViewMode(val viewMode: BookshelfViewMode) : BookshelfAction
    data class SetGroupBy(val groupBy: BookshelfGroupBy) : BookshelfAction
    data class SetSubGroupBy(val subGroupBy: BookshelfGroupBy) : BookshelfAction
    data class SetSubGroupStyle(val style: BookshelfSubGroupStyle) : BookshelfAction
    data class SetSortBy(val sortBy: BookshelfSortBy) : BookshelfAction
    data class SetSortOrder(val order: BookshelfSortOrder) : BookshelfAction
    data object ReshuffleRandom : BookshelfAction
    data class SetRememberCategoryView(val enabled: Boolean) : BookshelfAction
    data class OpenPrimaryGroup(val group: BookGroup) : BookshelfAction
    data class OpenSecondaryGroup(val group: BookGroup) : BookshelfAction
    data object PopActiveGroup : BookshelfAction
    data object ClearSearchFilters : BookshelfAction
}

private class FrozenPageDataRef(var value: BookshelfCategoryPageData)

internal sealed interface BookshelfModal {
    data object None : BookshelfModal
    data object ViewOptionsBottomSheet : BookshelfModal

    data class AddCategoryDialog(val returnToSelectionIds: Set<Long>? = null) : BookshelfModal {
        init {
            require(returnToSelectionIds == null || returnToSelectionIds.isNotEmpty()) {
                "returnToSelectionIds must be null or non-empty"
            }
        }
    }

    data class EditCategoryDialog(val categoryId: Long) : BookshelfModal

    data class PickBooksForCategory(val categoryId: Long) : BookshelfModal

    data class CategoryAssignment(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "CategoryAssignment requires non-empty bookIds"
            }
        }
    }

    data class DeleteConfirm(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "DeleteConfirm requires non-empty bookIds"
            }
        }
    }

    data class ResetProgressConfirm(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "ResetProgressConfirm requires non-empty bookIds"
            }
        }
    }

    data class UploadToCloud(val bookIds: Set<Long>) : BookshelfModal {
        init {
            require(bookIds.isNotEmpty()) {
                "UploadToCloud requires non-empty bookIds"
            }
        }
    }

    data class MergeGroups(
        val scope: GroupAliasScope,
        val groups: List<BookGroup>
    ) : BookshelfModal {
        init {
            require(groups.size >= 2) {
                "MergeGroups requires at least two groups"
            }
        }
    }
}

internal data class BookshelfInteractionState(
    val selectedBookIds: Set<Long> = emptySet(),
    val activeModal: BookshelfModal = BookshelfModal.None,
    // Captures the selection active before tapping "Select All" so tapping "Deselect All" restores it instead of exiting multi-select.
    val preSelectAllBookIds: Set<Long>? = null,
) {
    val isInSelectionMode: Boolean get() = selectedBookIds.isNotEmpty()
}

internal fun BookshelfInteractionState.reconcile(
    validBookIds: Set<Long>
): BookshelfInteractionState {
    val prunedSelection = selectedBookIds.intersect(validBookIds)
    val prunedPreSelectAll = if (prunedSelection.isEmpty()) {
        null
    } else {
        preSelectAllBookIds?.intersect(validBookIds)?.takeIf { it.isNotEmpty() }
    }
    return BookshelfInteractionState(
        selectedBookIds = prunedSelection,
        activeModal = reconcileBookshelfModal(activeModal, validBookIds, prunedSelection),
        preSelectAllBookIds = prunedPreSelectAll,
    )
}

private fun reconcileBookshelfModal(
    modal: BookshelfModal,
    validBookIds: Set<Long>,
    prunedSelection: Set<Long>,
): BookshelfModal = when (modal) {
    BookshelfModal.None -> BookshelfModal.None
    BookshelfModal.ViewOptionsBottomSheet,
    is BookshelfModal.EditCategoryDialog,
    is BookshelfModal.PickBooksForCategory -> if (prunedSelection.isNotEmpty()) BookshelfModal.None else modal
    is BookshelfModal.AddCategoryDialog -> reconcileAddCategoryModal(modal, validBookIds, prunedSelection)
    is BookshelfModal.CategoryAssignment ->
        modal.bookIds.intersect(prunedSelection).takeIf { it.isNotEmpty() }
            ?.let(BookshelfModal::CategoryAssignment) ?: BookshelfModal.None
    is BookshelfModal.DeleteConfirm ->
        modal.bookIds.intersect(prunedSelection).takeIf { it.isNotEmpty() }
            ?.let(BookshelfModal::DeleteConfirm) ?: BookshelfModal.None
    is BookshelfModal.ResetProgressConfirm ->
        modal.bookIds.intersect(prunedSelection).takeIf { it.isNotEmpty() }
            ?.let(BookshelfModal::ResetProgressConfirm) ?: BookshelfModal.None
    is BookshelfModal.UploadToCloud ->
        modal.bookIds.intersect(prunedSelection).takeIf { it.isNotEmpty() }
            ?.let(BookshelfModal::UploadToCloud) ?: BookshelfModal.None
    is BookshelfModal.MergeGroups -> {
        val stillValid = prunedSelection.isNotEmpty() && modal.groups.all { group ->
            group.books.isNotEmpty() && group.books.all { it.id in prunedSelection }
        }
        if (stillValid) modal else BookshelfModal.None
    }
}

private fun reconcileAddCategoryModal(
    modal: BookshelfModal.AddCategoryDialog,
    validBookIds: Set<Long>,
    prunedSelection: Set<Long>,
): BookshelfModal {
    val returnIds = modal.returnToSelectionIds ?: return modal
    if (prunedSelection.isEmpty()) return BookshelfModal.None
    val validReturnIds = returnIds.intersect(validBookIds).intersect(prunedSelection)
    return if (validReturnIds.isEmpty()) BookshelfModal.None else BookshelfModal.AddCategoryDialog(validReturnIds)
}

private fun BookshelfInteractionState.withUpdatedSelection(
    nextSelected: Set<Long>,
    nextPreSelectAll: Set<Long>? = null,
): BookshelfInteractionState {
    val nextModal = when (val modal = activeModal) {
        BookshelfModal.None -> BookshelfModal.None
        BookshelfModal.ViewOptionsBottomSheet,
        is BookshelfModal.EditCategoryDialog,
        is BookshelfModal.PickBooksForCategory -> BookshelfModal.None
        is BookshelfModal.AddCategoryDialog -> {
            if (modal.returnToSelectionIds == null) modal else BookshelfModal.None
        }
        is BookshelfModal.CategoryAssignment,
        is BookshelfModal.DeleteConfirm,
        is BookshelfModal.ResetProgressConfirm,
        is BookshelfModal.UploadToCloud,
        is BookshelfModal.MergeGroups -> BookshelfModal.None
    }
    return BookshelfInteractionState(
        selectedBookIds = nextSelected,
        activeModal = nextModal,
        preSelectAllBookIds = nextPreSelectAll,
    )
}

internal fun BookshelfInteractionState.setSelectedBookIds(bookIds: Set<Long>): BookshelfInteractionState =
    withUpdatedSelection(bookIds)

internal fun BookshelfInteractionState.toggleBookSelection(bookId: Long): BookshelfInteractionState {
    val nextSelected = if (bookId in selectedBookIds) {
        selectedBookIds - bookId
    } else {
        selectedBookIds + bookId
    }
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.toggleGroupSelection(group: BookGroup): BookshelfInteractionState {
    val groupBookIds = group.books.map { it.id }.toSet()
    if (groupBookIds.isEmpty()) return this
    val allInGroupSelected = groupBookIds.all { it in selectedBookIds }
    val nextSelected = if (allInGroupSelected) {
        selectedBookIds - groupBookIds
    } else {
        selectedBookIds + groupBookIds
    }
    return withUpdatedSelection(nextSelected)
}

internal fun BookshelfInteractionState.toggleSelectAll(targetBooks: List<Book>): BookshelfInteractionState {
    val targetIds = targetBooks.map { it.id }.toSet()
    if (targetIds.isEmpty()) return clearSelection()
    val allSelected = targetIds.all { it in selectedBookIds }
    return if (allSelected) {
        val restored = preSelectAllBookIds
            ?.intersect(targetIds)
            ?.takeIf { it.isNotEmpty() && it != targetIds }
            ?: emptySet()
        withUpdatedSelection(nextSelected = restored, nextPreSelectAll = null)
    } else {
        val snapshot = selectedBookIds.intersect(targetIds).takeIf { it.isNotEmpty() }
        withUpdatedSelection(nextSelected = targetIds, nextPreSelectAll = snapshot)
    }
}

internal fun BookshelfInteractionState.clearSelection(): BookshelfInteractionState =
    withUpdatedSelection(emptySet())

internal fun BookshelfInteractionState.openViewOptionsBottomSheet(): BookshelfInteractionState {
    if (isInSelectionMode) return this
    return copy(activeModal = BookshelfModal.ViewOptionsBottomSheet)
}

internal fun BookshelfInteractionState.openAddCategoryDialog(): BookshelfInteractionState {
    return copy(activeModal = BookshelfModal.AddCategoryDialog(returnToSelectionIds = null))
}

internal fun BookshelfInteractionState.openEditCategoryDialog(categoryId: Long): BookshelfInteractionState {
    if (isInSelectionMode) return this
    return copy(activeModal = BookshelfModal.EditCategoryDialog(categoryId))
}

internal fun BookshelfInteractionState.openPickBooksForCategory(categoryId: Long): BookshelfInteractionState {
    if (isInSelectionMode) return this
    return copy(activeModal = BookshelfModal.PickBooksForCategory(categoryId))
}

internal fun BookshelfInteractionState.openCategoryAssignment(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.CategoryAssignment(snapshot),
        preSelectAllBookIds = preSelectAllBookIds?.intersect(snapshot)?.takeIf { it.isNotEmpty() },
    )
}

internal fun BookshelfInteractionState.openDeleteConfirm(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.DeleteConfirm(snapshot),
        preSelectAllBookIds = preSelectAllBookIds?.intersect(snapshot)?.takeIf { it.isNotEmpty() },
    )
}

internal fun BookshelfInteractionState.openResetProgressConfirm(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val snapshot = if (validBookIds != null) {
        selectedBookIds.intersect(validBookIds)
    } else {
        selectedBookIds
    }
    if (snapshot.isEmpty()) return clearSelection()
    return BookshelfInteractionState(
        selectedBookIds = snapshot,
        activeModal = BookshelfModal.ResetProgressConfirm(snapshot),
        preSelectAllBookIds = preSelectAllBookIds?.intersect(snapshot)?.takeIf { it.isNotEmpty() },
    )
}

internal fun BookshelfInteractionState.openUploadToCloud(
    localBookIds: Set<Long>
): BookshelfInteractionState {
    val snapshot = selectedBookIds.intersect(localBookIds)
    if (snapshot.isEmpty()) return this
    return copy(activeModal = BookshelfModal.UploadToCloud(snapshot))
}

internal fun BookshelfInteractionState.openMergeGroups(
    scope: GroupAliasScope,
    groups: List<BookGroup>
): BookshelfInteractionState {
    if (groups.size < 2 || selectedBookIds.isEmpty()) return this
    return copy(activeModal = BookshelfModal.MergeGroups(scope = scope, groups = groups))
}

internal fun BookshelfInteractionState.openAddCategoryFromAssignment(): BookshelfInteractionState {
    val assignment = activeModal as? BookshelfModal.CategoryAssignment ?: return this
    val returnIds = assignment.bookIds.intersect(selectedBookIds)
    if (returnIds.isEmpty()) return clearSelection()
    return copy(activeModal = BookshelfModal.AddCategoryDialog(returnToSelectionIds = returnIds))
}

internal fun BookshelfInteractionState.dismissModal(
    validBookIds: Set<Long>? = null
): BookshelfInteractionState {
    val modal = activeModal
    if (modal is BookshelfModal.AddCategoryDialog && modal.returnToSelectionIds != null) {
        val candidateIds = modal.returnToSelectionIds.intersect(selectedBookIds)
        val validReturnIds = if (validBookIds != null) {
            candidateIds.intersect(validBookIds)
        } else {
            candidateIds
        }
        return if (validReturnIds.isNotEmpty()) {
            copy(
                selectedBookIds = if (validBookIds != null) selectedBookIds.intersect(validBookIds) else selectedBookIds,
                activeModal = BookshelfModal.CategoryAssignment(validReturnIds)
            )
        } else {
            copy(activeModal = BookshelfModal.None)
        }
    }
    return copy(activeModal = BookshelfModal.None)
}

internal fun BookshelfInteractionState.completeModalAction(): BookshelfInteractionState =
    BookshelfInteractionState()

@Stable
internal class BookshelfSelectionController(
    private val onSelectionModeChange: (Boolean) -> Unit,
    private val onClearFocus: () -> Unit,
    private val onClickHaptic: () -> Unit,
    private val onLongPressHaptic: () -> Unit,
) {
    var state by mutableStateOf(BookshelfInteractionState())
        private set

    var isDragSelecting by mutableStateOf(false)
        private set

    private var lastNotifiedSelectionMode = false

    val selectedBookIds: Set<Long>
        get() = state.selectedBookIds

    // 以 derivedStateOf 暴露低频布尔/弹窗投影，拖选划过期间 selectedBookIds 变化不会触发外层 BookshelfContent 重组。
    val isInSelectionMode: Boolean by derivedStateOf { state.isInSelectionMode }

    val activeModal: BookshelfModal by derivedStateOf { state.activeModal }

    fun update(transform: BookshelfInteractionState.() -> BookshelfInteractionState) {
        val next = state.transform()
        if (next != state) {
            state = next
            val nextInSelection = next.isInSelectionMode
            if (nextInSelection != lastNotifiedSelectionMode) {
                lastNotifiedSelectionMode = nextInSelection
                onSelectionModeChange(nextInSelection)
            }
        }
    }

    fun setSelectedBookIds(bookIds: Set<Long>) = update { setSelectedBookIds(bookIds) }

    fun toggleBookSelection(bookId: Long) {
        onClickHaptic()
        update { toggleBookSelection(bookId) }
    }

    fun toggleBookSelectionFromLongPress(bookId: Long) {
        onClearFocus()
        onLongPressHaptic()
        update { toggleBookSelection(bookId) }
    }

    fun toggleGroupSelection(group: BookGroup) {
        onClickHaptic()
        update { toggleGroupSelection(group) }
    }

    fun prepareDragSelection() {
        onClearFocus()
        onLongPressHaptic()
    }

    fun updateDragSelecting(active: Boolean) {
        isDragSelecting = active
    }

    fun clearFocusAndUpdate(transform: BookshelfInteractionState.() -> BookshelfInteractionState) {
        onClearFocus()
        update(transform)
    }

    fun dispose() {
        if (lastNotifiedSelectionMode) {
            lastNotifiedSelectionMode = false
            onSelectionModeChange(false)
        }
    }
}

internal data class BookshelfPinSelectionTarget(
    val bookUuids: Set<String> = emptySet(),
    val groups: Set<BookshelfPinnedGroup> = emptySet(),
    val allPinned: Boolean = false
)

internal fun resolveBookshelfPinSelectionTarget(
    visibleItems: List<BookshelfDisplayItem>,
    selectedBookIds: Set<Long>,
    settings: BookshelfSettings,
    activeGroup: BookGroup? = null,
): BookshelfPinSelectionTarget? {
    if (selectedBookIds.isEmpty() || visibleItems.isEmpty()) return null

    val targetGroups = LinkedHashSet<BookshelfPinnedGroup>()
    val targetBookUuids = LinkedHashSet<String>()
    val coveredBookIds = HashSet<Long>()
    val blockedSeriesSectionBookIds = HashSet<Long>()

    for (item in visibleItems) {
        val group = when (item) {
            is BookshelfDisplayItem.Group -> item.group
            is BookshelfDisplayItem.SectionHeader -> item.group
            is BookshelfDisplayItem.SingleBook -> null
        } ?: continue
        if (group.books.isNotEmpty() && group.books.all { it.id in selectedBookIds }) {
            targetGroups.add(BookshelfPinnedGroup(group.type, group.key))
            group.books.forEach { coveredBookIds.add(it.id) }
        } else if (item is BookshelfDisplayItem.SectionHeader && group.type == BookshelfGroupBy.Series) {
            group.books.forEach { blockedSeriesSectionBookIds.add(it.id) }
        }
    }

    if (activeGroup?.type != BookshelfGroupBy.Series) {
        collectSelectedBookPinUuids(
            visibleItems = visibleItems,
            selectedBookIds = selectedBookIds,
            coveredBookIds = coveredBookIds,
            blockedBookIds = blockedSeriesSectionBookIds,
            outBookUuids = targetBookUuids
        )
    }

    if (targetGroups.isEmpty() && targetBookUuids.isEmpty()) return null
    val allPinned = targetGroups.all { settings.isGroupPinned(it.type, it.key) } &&
        targetBookUuids.all { settings.isBookPinned(it) }
    return BookshelfPinSelectionTarget(
        bookUuids = targetBookUuids,
        groups = targetGroups,
        allPinned = allPinned
    )
}

private fun collectSelectedBookPinUuids(
    visibleItems: List<BookshelfDisplayItem>,
    selectedBookIds: Set<Long>,
    coveredBookIds: MutableSet<Long>,
    blockedBookIds: Set<Long>,
    outBookUuids: MutableSet<String>
) {
    for (item in visibleItems) {
        val candidateBooks = when (item) {
            is BookshelfDisplayItem.SingleBook -> listOf(item.book)
            is BookshelfDisplayItem.Group ->
                if (item.group.type == BookshelfGroupBy.Series) emptyList() else item.group.books
            is BookshelfDisplayItem.SectionHeader -> emptyList()
        }
        for (book in candidateBooks) {
            if (book.id in selectedBookIds &&
                book.id !in coveredBookIds &&
                book.id !in blockedBookIds
            ) {
                outBookUuids.add(book.bookUuid)
                coveredBookIds.add(book.id)
            }
        }
    }
}

// region 1. Entry & Action Routing

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfScreen(
    viewModel: BookshelfViewModel,
    onOpenBook: (Long, Int?, Boolean) -> Unit,
    onOpenBookDetail: (Long) -> Unit = {},
    onNavigateToImport: () -> Unit = {},
    onNavigateToCategoryManagement: () -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    transferAction: @Composable RowScope.() -> Unit = {},
    onInitialRevealComplete: () -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    onImmersiveChromeChange: (Boolean) -> Unit = {},
    isAmbientActive: Boolean = true,
    scrollToTopController: AperireDockScrollToTopController? = null,
) {
    val resources = LocalResources.current
    val currentResources by rememberUpdatedState(resources)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiState by viewModel.uiState.collectAsState()
    val currentLocale = currentJavaLocale

    LaunchedEffect(currentLocale) {
        viewModel.updateIndexLocale(resolveBookshelfIndexLocale(currentLocale))
    }

    val refreshCloudSyncedMsg = stringResource(R.string.bookshelf_refresh_cloud_synced)
    val refreshCloudFailedMsg = stringResource(R.string.bookshelf_refresh_cloud_failed)
    val refreshRemoteFailedMsg = stringResource(R.string.bookshelf_refresh_remote_failed)
    val refreshRemoteRateLimitedMsg = stringResource(R.string.bookshelf_refresh_remote_rate_limited)
    val refreshUpToDateMsg = stringResource(R.string.bookshelf_refresh_up_to_date)

    LaunchedEffect(Unit) {
        viewModel.refreshSummary.collect { summary ->
            val parts = mutableListOf<String>()
            when (summary.cloudSyncOutcome) {
                is CloudSyncOutcome.Success -> if (!summary.silent) parts.add(refreshCloudSyncedMsg)
                is CloudSyncOutcome.Failed -> parts.add(refreshCloudFailedMsg)
                is CloudSyncOutcome.Skipped -> Unit
            }
            when (val remote = summary.remoteUpdateOutcome) {
                is RemoteUpdateBatchOutcome.Completed -> if (!summary.silent) {
                    if (remote.updatedBookCount > 0) {
                        parts.add(
                            currentResources.getQuantityString(
                                R.plurals.bookshelf_refresh_remote_updates_count,
                                remote.updatedBookCount,
                                remote.updatedBookCount,
                            )
                        )
                    }
                    if (remote.rateLimitedCount > 0) {
                        parts.add(refreshRemoteRateLimitedMsg)
                    } else if (remote.failedCount > 0 && remote.updatedBookCount == 0) {
                        parts.add(refreshRemoteFailedMsg)
                    }
                }
                is RemoteUpdateBatchOutcome.Failed -> if (!summary.silent) parts.add(refreshRemoteFailedMsg)
                is RemoteUpdateBatchOutcome.Skipped -> Unit
            }
            if (parts.isNotEmpty()) {
                snackbarHostState.showSnackbar(parts.joinToString(" · "), withDismissAction = true)
            } else if (!summary.silent) {
                snackbarHostState.showSnackbar(refreshUpToDateMsg, withDismissAction = true)
            }
        }
    }

    val onBookshelfAction: (BookshelfAction) -> Unit = remember(
        viewModel,
        onOpenBook,
        onOpenBookDetail,
        snackbarHostState,
        coroutineScope,
        resources
    ) {
        { action: BookshelfAction ->
            when (action) {
                is BookshelfAction.OpenBook -> onOpenBook(action.bookId, action.chapterIndex, action.isCover)
                is BookshelfAction.OpenBookDetail -> onOpenBookDetail(action.bookId)
                BookshelfAction.Refresh -> viewModel.refreshBookshelf()
                is BookshelfAction.SelectCategory -> viewModel.selectCategory(action.category)
                is BookshelfAction.AddCategory -> viewModel.addCategory(
                    categoryName = action.name,
                    autoRule = action.autoRule,
                    selectAfterCreate = action.selectAfterCreate
                )
                is BookshelfAction.UpdateCategory -> viewModel.updateCategory(
                    categoryId = action.categoryId,
                    name = action.name,
                    autoRule = action.autoRule,
                )
                is BookshelfAction.UpdateBooksCategories -> {
                    val count = action.bookIds.size
                    viewModel.updateBooksCategories(
                        bookIds = action.bookIds,
                        addCategoryIds = action.addCategoryIds,
                        removeCategoryIds = action.removeCategoryIds,
                    )
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getQuantityString(R.plurals.bookshelf_set_category_batch_success, count, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.MergeGroups -> {
                    coroutineScope.launch {
                        val previousSnapshot = viewModel.mergeGroups(
                            scope = action.scope,
                            canonicalName = action.canonicalName,
                            sourceNames = action.sourceNames
                        )
                        val result = snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.bookshelf_merge_groups_success, action.canonicalName),
                            actionLabel = resources.getString(R.string.bookshelf_merge_groups_undo),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreGroupAliasMergeSnapshot(previousSnapshot)
                        }
                    }
                }
                is BookshelfAction.SetPinnedItems -> viewModel.setPinnedItems(
                    bookUuids = action.bookUuids,
                    groups = action.groups,
                    pinned = action.pinned
                )
                is BookshelfAction.DeleteBooks -> {
                    val count = action.bookIds.size
                    viewModel.deleteBooks(action.bookIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getQuantityString(R.plurals.bookshelf_delete_batch_success, count, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.MarkBooksAsFinished -> {
                    val count = action.bookIds.size
                    viewModel.markBooksAsFinished(action.bookIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getQuantityString(R.plurals.bookshelf_mark_finished_batch_success, count, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.ResetBooksProgress -> {
                    val count = action.bookIds.size
                    viewModel.resetBooksProgress(action.bookIds)
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            resources.getQuantityString(R.plurals.bookshelf_reset_progress_batch_success, count, count),
                            withDismissAction = true
                        )
                    }
                }
                is BookshelfAction.SetViewMode -> viewModel.setViewMode(action.viewMode)
                is BookshelfAction.SetGroupBy -> viewModel.setGroupBy(action.groupBy)
                is BookshelfAction.SetSubGroupBy -> viewModel.setSubGroupBy(action.subGroupBy)
                is BookshelfAction.SetSubGroupStyle -> viewModel.setSubGroupStyle(action.style)
                is BookshelfAction.SetSortBy -> viewModel.setSortBy(action.sortBy)
                is BookshelfAction.SetSortOrder -> viewModel.setSortOrder(action.order)
                BookshelfAction.ReshuffleRandom -> viewModel.reshuffleRandomOrder()
                is BookshelfAction.SetRememberCategoryView -> viewModel.setRememberCategoryView(action.enabled)
                is BookshelfAction.OpenPrimaryGroup -> viewModel.openPrimaryGroup(action.group)
                is BookshelfAction.OpenSecondaryGroup -> viewModel.openSecondaryGroup(action.group)
                BookshelfAction.PopActiveGroup -> viewModel.popActiveGroup()
                BookshelfAction.ClearSearchFilters -> viewModel.clearSearchFilters()
            }
        }
    }
    val getCategoriesForBook = remember(viewModel) {
        { bookId: Long -> viewModel.getCategoriesForBook(bookId) }
    }

    BookshelfContent(
        uiState = uiState,
        onAction = onBookshelfAction,
        transferAction = transferAction,
        snackbarHostState = snackbarHostState,
        getCategoriesForBook = getCategoriesForBook,
        onNavigateToCategoryManagement = onNavigateToCategoryManagement,
        onNavigateToImport = onNavigateToImport,
        onOpenTransfers = onOpenTransfers,
        onOpenAccounts = onOpenAccounts,
        onInitialRevealComplete = onInitialRevealComplete,
        onSelectionModeChange = onSelectionModeChange,
        onImmersiveChromeChange = onImmersiveChromeChange,
        isAmbientActive = isAmbientActive,
        scrollToTopController = scrollToTopController,
    )
}

// endregion

// region 2. Main Assembly (BookshelfContent)

/**
 * 书架主体内容，协调脚手架、顶栏、物理钻取容器、悬浮分类坞与对话框。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun BookshelfContent(
    uiState: BookshelfUiState,
    onAction: (BookshelfAction) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToImport: () -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    transferAction: @Composable RowScope.() -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    getCategoriesForBook: (Long) -> Flow<List<Category>> = { emptyFlow() },
    onNavigateToCategoryManagement: () -> Unit = {},
    onInitialRevealComplete: () -> Unit = {},
    onSelectionModeChange: (Boolean) -> Unit = {},
    onImmersiveChromeChange: (Boolean) -> Unit = {},
    isAmbientActive: Boolean = true,
    scrollToTopController: AperireDockScrollToTopController? = null,
) {
    val books = uiState.books
    val readingProgressMap = uiState.readingProgressMap
    val selectedCategory = uiState.selectedCategory
    val allCategories = uiState.allCategories
    val categoryBookCounts = uiState.categoryBookCounts
    val roomCategories = uiState.roomCategories
    val settings = uiState.settings
    val isInitialDataLoaded = uiState.isInitialDataLoaded
    val isRefreshing = uiState.isRefreshing
    val canPullToRefresh = uiState.canPullToRefresh

    val masterPullRefreshState = rememberPullToRefreshState()

    val bookshelfScope = rememberCoroutineScope()
    val currentBookshelfResources by rememberUpdatedState(LocalResources.current)
    val haptics = AperireHaptics.current
    val focusManager = LocalFocusManager.current
    val currentOnSelectionModeChange by rememberUpdatedState(onSelectionModeChange)
    val currentOnAction by rememberUpdatedState(onAction)
    val selection = remember(focusManager, haptics) {
        BookshelfSelectionController(
            onSelectionModeChange = { currentOnSelectionModeChange(it) },
            onClearFocus = { focusManager.clearFocus() },
            onClickHaptic = { haptics.click() },
            onLongPressHaptic = { haptics.longPress() },
        )
    }
    DisposableEffect(selection) {
        onDispose { selection.dispose() }
    }

    // 两级钻取状态优先直消费 ViewModel 后台预计算切片，仅测试直构无 drillDown 时回退本地解析。
    val activeGroupPath = uiState.activeGroupPath
    val fallbackDrillDown = remember(
        uiState.drillDown,
        activeGroupPath,
        uiState.displayItems,
        settings,
    ) {
        if (uiState.drillDown != null || activeGroupPath.isEmpty()) {
            null
        } else {
            val primaryKey = activeGroupPath.first()
            val primaryGroup = uiState.displayItems
                .filterIsInstance<BookshelfDisplayItem.Group>()
                .firstOrNull { it.group.type == primaryKey.type && it.group.key == primaryKey.key }
                ?.group
            if (primaryGroup == null) {
                BookshelfDrillDownState.Empty
            } else {
                val locale = resolveBookshelfIndexLocale()
                val primarySubItems = buildSubGroupDisplayItems(
                    parentGroup = primaryGroup,
                    settings = settings,
                    indexLocale = locale,
                    textBucketResolver = androidBookshelfTextBucketResolver(locale),
                )
                val secondaryKey = activeGroupPath.getOrNull(1)
                val secondaryGroup = if (
                    secondaryKey == null ||
                    settings.effectiveSubGroupBy == BookshelfGroupBy.None ||
                    settings.subGroupStyle != BookshelfSubGroupStyle.Folder
                ) {
                    null
                } else {
                    primarySubItems
                        .filterIsInstance<BookshelfDisplayItem.Group>()
                        .firstOrNull { it.group.type == secondaryKey.type && it.group.key == secondaryKey.key }
                        ?.group
                }
                BookshelfDrillDownState(
                    primaryGroup = primaryGroup,
                    primarySubItems = primarySubItems,
                    secondaryGroup = secondaryGroup,
                    secondaryItems = secondaryGroup?.let { buildGroupBookDisplayItems(it, settings) }.orEmpty(),
                )
            }
        }
    }
    val resolvedDrillDown = uiState.drillDown ?: fallbackDrillDown ?: BookshelfDrillDownState.Empty
    val currentPrimaryGroup = resolvedDrillDown.primaryGroup
    val primaryGroupSubItems = resolvedDrillDown.primarySubItems
    val currentSecondaryGroup = resolvedDrillDown.secondaryGroup
    val secondaryGroupItems = resolvedDrillDown.secondaryItems
    val currentActiveGroup = resolvedDrillDown.activeGroup
    val activeParentGroup = resolvedDrillDown.parentGroup
    val activeSelectionItems = when {
        currentSecondaryGroup != null -> secondaryGroupItems
        currentPrimaryGroup != null -> primaryGroupSubItems
        else -> uiState.displayItems
    }

    val targetSelectableBooks = currentActiveGroup?.books ?: books
    val validBookIds = remember(targetSelectableBooks) {
        targetSelectableBooks.mapTo(HashSet(targetSelectableBooks.size)) { it.id }
    }
    LaunchedEffect(validBookIds) {
        selection.update { reconcile(validBookIds) }
    }

    val isInSelectionMode = selection.isInSelectionMode
    val isDragSelecting = selection.isDragSelecting
    val activeModal = selection.activeModal

    val activeMergeScope = when {
        currentPrimaryGroup == null -> settings.effectiveGroupBy.toAliasScope()
        currentSecondaryGroup == null &&
            settings.effectiveSubGroupBy != BookshelfGroupBy.None &&
            settings.subGroupStyle == BookshelfSubGroupStyle.Folder -> settings.effectiveSubGroupBy.toAliasScope()
        else -> null
    }
    val mergeableSourceItems = if (currentPrimaryGroup == null) uiState.displayItems else primaryGroupSubItems

    // 缓存最后一次激活的各层分组与条目快照（非响应式引用），退出动画期间零重算且不闪白。
    val cachedPrimaryGroupRef = remember { Ref<BookGroup>() }
    val cachedPrimarySubItemsRef = remember { Ref<List<BookshelfDisplayItem>>() }
    if (currentPrimaryGroup != null) {
        cachedPrimaryGroupRef.value = currentPrimaryGroup
        cachedPrimarySubItemsRef.value = primaryGroupSubItems
    }
    val cachedSecondaryGroupRef = remember { Ref<BookGroup>() }
    val cachedSecondaryItemsRef = remember { Ref<List<BookshelfDisplayItem>>() }
    if (currentSecondaryGroup != null) {
        cachedSecondaryGroupRef.value = currentSecondaryGroup
        cachedSecondaryItemsRef.value = secondaryGroupItems
    } else if (currentPrimaryGroup == null) {
        cachedSecondaryGroupRef.value = null
        cachedSecondaryItemsRef.value = null
    }
    val cachedActiveGroupRef = remember { Ref<BookGroup>() }
    val cachedParentGroupNameRef = remember { Ref<String>() }
    val resolvedParentGroupName = activeParentGroup?.resolveDisplayName()
    if (currentActiveGroup != null) {
        cachedActiveGroupRef.value = currentActiveGroup
        cachedParentGroupNameRef.value = resolvedParentGroupName
    }

    val dismissKeyboardOnScroll = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }
    val currentValidBookIds by rememberUpdatedState(validBookIds)

    val isSelectionBackEnabled = isInSelectionMode && !isDragSelecting && activeModal == BookshelfModal.None

    // 多选态手势优先拦截；通过 PredictiveBackProgressState 锁存提交瞬间进度，避免松手后闪回原位再重播退场动画。
    val selectionBackProgressState = rememberPredictiveBackProgressState()
    ScopedNavigationBackHandler(
        progressState = selectionBackProgressState,
        isBackEnabled = isSelectionBackEnabled,
        onBackComplete = { selection.update { clearSelection() } },
    )

    val drillDownChromeProgress = remember { DrillDownChromeProgressHolder() }
    LaunchedEffect(currentPrimaryGroup == null) {
        if (currentPrimaryGroup == null) {
            drillDownChromeProgress.secondary = 0f
        }
    }
    val hasSecondaryGroup = currentSecondaryGroup != null
    val drillDownProgressForLevel: (Boolean) -> Float = remember(drillDownChromeProgress) {
        { isSecondary -> if (isSecondary) drillDownChromeProgress.secondary else drillDownChromeProgress.primary }
    }
    val navBackExitProgressProvider: () -> Float = remember(drillDownChromeProgress, hasSecondaryGroup) {
        { if (hasSecondaryGroup) 0f else drillDownChromeProgress.primary }
    }

    val trimmedSearchQuery = uiState.searchQuery.trim()
    val hasActiveSearchFilter = uiState.searchFilter.isActive
    val isSearchFiltering = trimmedSearchQuery.isNotEmpty() || uiState.searchFilter.hasFacetFilter

    val roamState = rememberBookshelfRoamState()
    var isRoamCanvasDockHidden by remember { mutableStateOf(false) }
    var isCategoryMenuExpanded by remember { mutableStateOf(false) }
    var isMoreMenuExpanded by remember { mutableStateOf(false) }
    val isRoamViewMode = settings.viewMode == BookshelfViewMode.Roam && currentActiveGroup == null
    val isCategoryBarSuppressed = isRoamViewMode || !settings.showCategoryBar
    val showCategoryDock = !isCategoryBarSuppressed && (
        !isInitialDataLoaded ||
            uiState.totalBookCount > 0 ||
            isSearchFiltering ||
            selectedCategory != BookshelfCategory.All ||
            allCategories.size > 1
        )
    val showTitleCategorySwitcher = isCategoryBarSuppressed && currentActiveGroup == null && allCategories.size > 1
    val isRoamDockHidden = isRoamViewMode &&
        !isInSelectionMode &&
        activeModal == BookshelfModal.None &&
        !isCategoryMenuExpanded &&
        !isMoreMenuExpanded &&
        isRoamCanvasDockHidden
    val currentOnImmersiveChromeChange by rememberUpdatedState(onImmersiveChromeChange)
    LaunchedEffect(isRoamViewMode) {
        if (!isRoamViewMode) {
            isRoamCanvasDockHidden = false
            roamState.restoreDockImmediately()
        }
    }
    LaunchedEffect(showTitleCategorySwitcher) {
        if (!showTitleCategorySwitcher) {
            isCategoryMenuExpanded = false
        }
    }
    LaunchedEffect(activeModal) {
        if (activeModal != BookshelfModal.None) {
            isMoreMenuExpanded = false
            isCategoryMenuExpanded = false
            isRoamCanvasDockHidden = false
            roamState.restoreDockImmediately()
        }
    }
    LaunchedEffect(selection.isInSelectionMode) {
        if (selection.isInSelectionMode) {
            isMoreMenuExpanded = false
            isCategoryMenuExpanded = false
        }
    }
    LaunchedEffect(isRoamDockHidden) {
        currentOnImmersiveChromeChange(isRoamDockHidden)
    }
    DisposableEffect(Unit) {
        onDispose { currentOnImmersiveChromeChange(false) }
    }

    AperireScaffold(
        title = {
            BookshelfTopBarTitle(
                isInSelectionMode = selection.isInSelectionMode,
                selectedCount = selection.selectedBookIds.size,
                activeGroup = currentActiveGroup,
                cachedGroup = cachedActiveGroupRef.value,
                parentGroupName = resolvedParentGroupName,
                cachedParentGroupName = cachedParentGroupNameRef.value,
                drillDownProgressProvider = drillDownProgressForLevel,
                selectionBackProgressState = selectionBackProgressState,
                isCategoryBarHidden = isCategoryBarSuppressed,
                categories = allCategories,
                selectedCategory = selectedCategory,
                categoryCounts = if (settings.showCategoryCount) categoryBookCounts else emptyMap(),
                isCategoryMenuExpanded = isCategoryMenuExpanded,
                onCategoryMenuExpandedChange = { expanded ->
                    isCategoryMenuExpanded = expanded
                    if (expanded) {
                        focusManager.clearFocus()
                        if (isRoamViewMode) {
                            roamState.restoreDockImmediately()
                        }
                    }
                },
                onSelectCategory = { clickedCategory ->
                    focusManager.clearFocus()
                    onAction(BookshelfAction.SelectCategory(clickedCategory))
                },
            )
        },
        scrollBehavior = rememberBookshelfTopBarBehavior(isInSelectionMode),
        tier = if (currentActiveGroup != null && !isInSelectionMode) {
            AperireTopBarTier.Secondary
        } else {
            AperireTopBarTier.Primary
        },
        navigationIcon = {
            BookshelfTopBarNavigationIcon(
                isInSelectionMode = selection.isInSelectionMode,
                activeGroup = currentActiveGroup,
                drillDownGestureProgressProvider = navBackExitProgressProvider,
                selectionBackProgressState = selectionBackProgressState,
                onCloseSelection = { selection.update { clearSelection() } },
                onBackFromGroup = { onAction(BookshelfAction.PopActiveGroup) },
            )
        },
        actions = {
            BookshelfTopBarActions(
                isInSelectionMode = selection.isInSelectionMode,
                selectedBookIds = selection.selectedBookIds,
                selectionBackProgressState = selectionBackProgressState,
                targetSelectableBooks = targetSelectableBooks,
                onSelectAllToggle = { targetBooks -> selection.update { toggleSelectAll(targetBooks) } },
                onOpenViewOptions = { selection.clearFocusAndUpdate { openViewOptionsBottomSheet() } },
                onNavigateToImport = onNavigateToImport,
                transferAction = transferAction,
                isMoreMenuExpanded = isMoreMenuExpanded,
                onMoreMenuExpandedChange = { expanded ->
                    isMoreMenuExpanded = expanded
                    if (expanded) {
                        focusManager.clearFocus()
                        if (isRoamViewMode) {
                            roamState.restoreDockImmediately()
                        }
                    }
                },
                onAddCategory = { selection.clearFocusAndUpdate { openAddCategoryDialog() } },
                onManageCategories = {
                    focusManager.clearFocus()
                    onNavigateToCategoryManagement()
                },
                isRoamMode = isRoamViewMode,
                hasRoamBooks = books.isNotEmpty(),
                onRoamSerendipity = {
                    focusManager.clearFocus()
                    roamState.requestSerendipity()
                },
                onRoamShuffle = {
                    focusManager.clearFocus()
                    if (settings.effectiveSortOrder == BookshelfSortOrder.Random) {
                        onAction(BookshelfAction.ReshuffleRandom)
                    } else {
                        onAction(BookshelfAction.SetSortOrder(BookshelfSortOrder.Random))
                    }
                    roamState.shuffle()
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomInset = AperireBottomInset.MainFloatingBar,
        contentWidth = AperireContentWidth.FullBleed,
        contentTopSpacing = 0.dp,
        modifier = modifier,
    ) { innerPadding ->
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val windowInfo = LocalWindowInfo.current
        val topBarBottomDp = innerPadding.calculateTopPadding()
        val topBarHeightPx = with(density) { topBarBottomDp.roundToPx() }
        val contentBottomPadding = innerPadding.calculateBottomPadding()
        val startPadding = innerPadding.calculateStartPadding(layoutDirection)
        val endPadding = innerPadding.calculateEndPadding(layoutDirection)
        val horizontalPadding = AperireScaffoldDefaults.ContentHorizontalPadding

        Box(modifier = Modifier.fillMaxSize()) {
            val contentWidthDp = (with(density) { windowInfo.containerSize.width.toDp() } -
                (startPadding - horizontalPadding).coerceAtLeast(0.dp) -
                (endPadding - horizontalPadding).coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
            val adaptiveColumns = resolveAdaptiveBookshelfGridColumns(contentWidthDp)
            val listColumns = resolveAdaptiveBookshelfListColumns(contentWidthDp)
            val columnCount = if (settings.gridColumns in 2..8) {
                settings.gridColumns
            } else {
                adaptiveColumns
            }

            val cardStyle = remember(
                settings.skeuomorphicCover,
                settings.gridProgressStyle,
                settings.listProgressStyle,
                settings.showImportOriginBadge,
                settings.gridTitleDisplay,
                settings.listDensity,
                settings.listStyle,
            ) {
                BookCardStyle(
                    skeuomorphicCover = settings.skeuomorphicCover,
                    gridProgressStyle = settings.gridProgressStyle,
                    listProgressStyle = settings.listProgressStyle,
                    showImportOriginBadge = settings.showImportOriginBadge,
                    gridTitleDisplay = settings.gridTitleDisplay,
                    listDensity = settings.listDensity,
                    listStyle = settings.listStyle,
                )
            }

            BookshelfDrillDownContainer(
                isDetailActive = currentPrimaryGroup != null,
                enabled = !isInSelectionMode && !isDragSelecting && activeModal == BookshelfModal.None && currentSecondaryGroup == null,
                onDismissRequest = { onAction(BookshelfAction.PopActiveGroup) },
                onGestureProgressChange = { drillDownChromeProgress.primary = it },
                modifier = Modifier.fillMaxSize(),
                masterContent = {
                        val listTopAnchorHeightPx = with(density) { BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT.toPx() }
                        val effectiveSearchScrollKey = Triple(
                            trimmedSearchQuery,
                            if (trimmedSearchQuery.isNotEmpty()) uiState.searchFilter.scope else null,
                            uiState.searchFilter.copy(scope = null)
                        )
                        val categoryDockHeightDp = CategoryDockMetrics.SlotHeight
                        val categoryDockHeightPx = with(density) { categoryDockHeightDp.roundToPx() }
                        val masterTopPadding = if (!showCategoryDock) {
                            topBarBottomDp + BOOKSHELF_CONTENT_TOP_SPACING
                        } else {
                            topBarBottomDp + categoryDockHeightDp + BOOKSHELF_CONTENT_TOP_SPACING
                        }
                        val masterContentPadding = remember(startPadding, endPadding, masterTopPadding, contentBottomPadding) {
                            PaddingValues(
                                start = startPadding,
                                end = endPadding,
                                top = masterTopPadding,
                                bottom = contentBottomPadding
                            )
                        }
                        val masterIndicatorTopPadding = if (!showCategoryDock) {
                            topBarBottomDp
                        } else {
                            topBarBottomDp + categoryDockHeightDp
                        }
                        val masterHeaderHeightPx = if (showCategoryDock) topBarHeightPx + categoryDockHeightPx else topBarHeightPx
                        val masterHeaderHeightPxProvider = remember(masterHeaderHeightPx) { { masterHeaderHeightPx } }

                        // 启动页淡出且首份原子快照就绪后，以纯 Canvas 零拦截帷幕对角揭开分类栏与书架画布。
                        val isSplashCleared = LocalStartupSplashCleared.current
                        val isReadyForReveal = isInitialDataLoaded && isSplashCleared
                        val masterRevealProgress = remember { Animatable(if (isReadyForReveal) 1f else 0f) }
                        var isMasterRevealActive by remember { mutableStateOf(!isReadyForReveal) }
                        var hasMasterRevealInterruptedByScroll by remember { mutableStateOf(false) }
                        val currentOnInitialRevealComplete by rememberUpdatedState(onInitialRevealComplete)

                        LaunchedEffect(isReadyForReveal) {
                            if (!isMasterRevealActive) {
                                currentOnInitialRevealComplete()
                                return@LaunchedEffect
                            }
                            if (isReadyForReveal) {
                                // 先完成一帧真实内容测量与封面预热派发，再满帧拉开扫光帷幕。
                                withFrameNanos { }
                                masterRevealProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = BOOKSHELF_REVEAL_DURATION_MS,
                                        easing = BOOKSHELF_REVEAL_EASING,
                                    ),
                                )
                                isMasterRevealActive = false
                                currentOnInitialRevealComplete()
                            }
                        }

                        // 若用户在揭幕中途立即滑动列表或切换分类，抢占动画并在 180ms 内平滑退场让路而不阻断交互。
                        val isMasterScrolling = isMasterRevealActive && hasMasterRevealInterruptedByScroll
                        LaunchedEffect(isMasterScrolling) {
                            if (isMasterScrolling && isReadyForReveal && masterRevealProgress.value < 1f) {
                                masterRevealProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = BOOKSHELF_REVEAL_SCROLL_DISMISS_MS,
                                        easing = LinearEasing,
                                    ),
                                )
                                isMasterRevealActive = false
                                currentOnInitialRevealComplete()
                            }
                        }

                        val revealScrollInterruptConnection = remember {
                            object : NestedScrollConnection {
                                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                    val isUserDrag = source == NestedScrollSource.UserInput && available != Offset.Zero
                                    val canInterrupt = isMasterRevealActive && !hasMasterRevealInterruptedByScroll
                                    if (isUserDrag && canInterrupt) {
                                        hasMasterRevealInterruptedByScroll = true
                                    }
                                    return Offset.Zero
                                }
                            }
                        }

                        val surfaceColor = MaterialTheme.colorScheme.surface
                        val isDarkSurface = remember(surfaceColor) { surfaceColor.luminance() < 0.5f }
                        val revealSheenColor = if (isDarkSurface) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        }
                        val revealSheenMaxAlpha = if (isDarkSurface) 0.16f else 0.42f
                        val skeletonContentTopDp = masterTopPadding

                        Box(modifier = Modifier.fillMaxSize()) {
                            // 真实书架原生绘制垫底（零离屏 FBO），上方仅由单层轻量不透明骨架帷幕对角剥离显影。
                            if (isInitialDataLoaded) {
                                val initialCategoryIndex = remember {
                                    allCategories.indexOfFirst { it.key == selectedCategory.key }.coerceAtLeast(0)
                                }
                                val pagerState = rememberPagerState(
                                    initialPage = initialCategoryIndex,
                                    pageCount = { allCategories.size.coerceAtLeast(1) },
                                )
                                val pagerFlingBehavior = PagerDefaults.flingBehavior(
                                    state = pagerState,
                                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                                    snapPositionalThreshold = BOOKSHELF_CATEGORY_PAGER_SNAP_THRESHOLD,
                                )
                                val canSwipeCategories = allCategories.size > 1 &&
                                    currentPrimaryGroup == null &&
                                    !isRoamViewMode &&
                                    !isInSelectionMode &&
                                    !isDragSelecting &&
                                    activeModal == BookshelfModal.None

                                val currentAllCategories by rememberUpdatedState(allCategories)
                                val currentSelectedCategory by rememberUpdatedState(selectedCategory)
                                val pagerSyncState = remember(pagerState) {
                                    BookshelfPagerSyncState(initialCategoryKey = selectedCategory.key)
                                }

                                fun startProgrammaticScroll(
                                    targetKey: String?,
                                    targetIndex: Int,
                                    animate: Boolean,
                                ) {
                                    pagerSyncState.scrollJob?.cancel()
                                    pagerSyncState.programmaticTargetKey = targetKey
                                    pagerSyncState.scrollJob = bookshelfScope.launch {
                                        try {
                                            if (animate) {
                                                pagerState.animateScrollToPage(targetIndex)
                                            }
                                            if (
                                                !animate ||
                                                pagerState.currentPage != targetIndex ||
                                                abs(pagerState.currentPageOffsetFraction) > BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON
                                            ) {
                                                pagerState.scrollToPage(targetIndex)
                                            }
                                        } finally {
                                            if (targetKey != null && pagerSyncState.programmaticTargetKey == targetKey) {
                                                pagerSyncState.programmaticTargetKey = null
                                            }
                                        }
                                    }
                                }

                                DisposableEffect(pagerState) {
                                    onDispose {
                                        pagerSyncState.scrollJob?.cancel()
                                    }
                                }

                                LaunchedEffect(pagerState.isScrollInProgress) {
                                    if (pagerState.isScrollInProgress) {
                                        focusManager.clearFocus()
                                        if (isMasterRevealActive && !hasMasterRevealInterruptedByScroll) {
                                            hasMasterRevealInterruptedByScroll = true
                                        }
                                    }
                                }

                                // 监听滚动静止态：静止但存在半页残余偏移时自动平滑吸附归零，真正落定后再同步分类至 ViewModel。
                                LaunchedEffect(pagerState) {
                                    snapshotFlow {
                                        Triple(
                                            pagerState.isScrollInProgress,
                                            pagerState.currentPage,
                                            abs(pagerState.currentPageOffsetFraction) > BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON,
                                        )
                                    }
                                        .distinctUntilChanged()
                                        .collect { (inProgress, currentPage, hasResidualOffset) ->
                                            if (inProgress) return@collect

                                            if (hasResidualOffset) {
                                                if (pagerSyncState.scrollJob?.isActive != true && pagerState.layoutInfo.pageSize > 0) {
                                                    val targetPage = currentPage.coerceIn(
                                                        0,
                                                        (currentAllCategories.size - 1).coerceAtLeast(0),
                                                    )
                                                    startProgrammaticScroll(
                                                        targetKey = null,
                                                        targetIndex = targetPage,
                                                        animate = true,
                                                    )
                                                }
                                                return@collect
                                            }

                                            val settledCategory = currentAllCategories.getOrNull(currentPage) ?: return@collect
                                            pagerSyncState.lastSettledCategoryKey = settledCategory.key
                                            val pendingTarget = pagerSyncState.programmaticTargetKey
                                            if (pendingTarget != null) {
                                                if (pendingTarget == settledCategory.key) {
                                                    pagerSyncState.programmaticTargetKey = null
                                                    return@collect
                                                }
                                                if (pagerSyncState.scrollJob?.isActive == true) {
                                                    return@collect
                                                }
                                                pagerSyncState.programmaticTargetKey = null
                                            }
                                            if (settledCategory.key != currentSelectedCategory.key) {
                                                currentOnAction(BookshelfAction.SelectCategory(settledCategory))
                                            }
                                        }
                                }

                                // 外部状态驱动的分类切换（新建分类、点查看全部、详情跳搜索）与分类列表增删/重排索引对齐。
                                LaunchedEffect(selectedCategory.key, allCategories) {
                                    val targetIndex = allCategories.indexOfFirst { it.key == selectedCategory.key }
                                    if (targetIndex < 0) return@LaunchedEffect
                                    if (pagerSyncState.programmaticTargetKey == selectedCategory.key) return@LaunchedEffect

                                    val isPagerSettledOnTarget =
                                        pagerState.currentPage == targetIndex &&
                                            abs(pagerState.currentPageOffsetFraction) <= BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON
                                    val isConfirmationOfRecentSwipe =
                                        selectedCategory.key == pagerSyncState.lastSettledCategoryKey &&
                                            pagerState.isScrollInProgress &&
                                            pagerSyncState.scrollJob?.isActive != true

                                    if (!isPagerSettledOnTarget && !isConfirmationOfRecentSwipe) {
                                        val isExplicitCategorySwitch =
                                            allCategories.getOrNull(pagerState.currentPage)?.key == pagerSyncState.lastSettledCategoryKey &&
                                                selectedCategory.key != pagerSyncState.lastSettledCategoryKey
                                        val isInterruptingProgrammaticScroll = pagerSyncState.scrollJob?.isActive == true
                                        startProgrammaticScroll(
                                            targetKey = selectedCategory.key,
                                            targetIndex = targetIndex,
                                            animate = isExplicitCategorySwitch || isInterruptingProgrammaticScroll,
                                        )
                                    }
                                }

                                val pagerPositionProvider: () -> Float = remember(pagerState) {
                                    { pagerState.currentPage + pagerState.currentPageOffsetFraction }
                                }

                                PullToRefreshBox(
                                    isRefreshing = isRefreshing,
                                    onRefresh = { onAction(BookshelfAction.Refresh) },
                                    state = masterPullRefreshState,
                                    enabled = canPullToRefresh &&
                                        currentActiveGroup == null &&
                                        !isRoamViewMode &&
                                        !isInSelectionMode &&
                                        !isDragSelecting &&
                                        activeModal == BookshelfModal.None &&
                                        !isSearchFiltering,
                                    indicator = {
                                        PullToRefreshDefaults.LoadingIndicator(
                                            state = masterPullRefreshState,
                                            isRefreshing = isRefreshing,
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .padding(top = masterIndicatorTopPadding)
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .nestedScroll(revealScrollInterruptConnection)
                                ) {
                                    HorizontalPager(
                                        state = pagerState,
                                        key = { page -> allCategories.getOrNull(page)?.key ?: "page_$page" },
                                        beyondViewportPageCount = if (isRoamViewMode) 0 else 1,
                                        flingBehavior = pagerFlingBehavior,
                                        userScrollEnabled = canSwipeCategories,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG)
                                    ) { pageIndex ->
                                        val pageCategory = allCategories.getOrNull(pageIndex) ?: return@HorizontalPager
                                        val livePageData = uiState.pageDataFor(pageCategory)
                                        val isCurrentPagerPage by remember(pagerState, pageIndex) {
                                            derivedStateOf { pagerState.currentPage == pageIndex }
                                        }
                                        // 视图选项弹窗展开期间冻结不可见的离屏分类页，仅让当前页实时重建，避免多页并发销毁重建拖垮动画帧
                                        val frozenPageDataRef = remember(pageCategory.key) { FrozenPageDataRef(livePageData) }
                                        val pageData = if (isCurrentPagerPage || activeModal != BookshelfModal.ViewOptionsBottomSheet) {
                                            frozenPageDataRef.value = livePageData
                                            livePageData
                                        } else {
                                            frozenPageDataRef.value
                                        }
                                        val parentAnchorVisible = LocalCoverAnchorVisibleProvider.current
                                        val pageAnchorVisibleProvider: () -> Boolean = remember(
                                            parentAnchorVisible,
                                            pagerState,
                                            pageIndex,
                                        ) {
                                            { parentAnchorVisible() && pagerState.currentPage == pageIndex }
                                        }

                                        val currentPageDirectReading by rememberUpdatedState(pageData.settings.directReading)
                                        val ensurePageSelected = remember(pageCategory) {
                                            {
                                                if (pageCategory.key != currentSelectedCategory.key) {
                                                    currentOnAction(BookshelfAction.SelectCategory(pageCategory))
                                                }
                                            }
                                        }
                                        val pageOnBookClick = remember(pageCategory.key, selection) {
                                            { book: Book, lastChapter: Int, isOpeningAsCover: Boolean ->
                                                if (selection.isInSelectionMode) {
                                                    selection.toggleBookSelection(book.id)
                                                } else if (currentPageDirectReading && book.isReadable) {
                                                    currentOnAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                                } else {
                                                    currentOnAction(BookshelfAction.OpenBookDetail(book.id))
                                                }
                                            }
                                        }
                                        val pageOnGroupClick = remember(pageCategory, focusManager, ensurePageSelected) {
                                            { group: BookGroup ->
                                                focusManager.clearFocus()
                                                ensurePageSelected()
                                                currentOnAction(BookshelfAction.OpenPrimaryGroup(group))
                                            }
                                        }
                                        val pageOnSelectAllCategory = remember {
                                            { currentOnAction(BookshelfAction.SelectCategory(BookshelfCategory.All)) }
                                        }
                                        val pageOnClearSearchFilters = remember {
                                            { currentOnAction(BookshelfAction.ClearSearchFilters) }
                                        }

                                        val pageCustomCategory = remember(pageCategory, roomCategories) {
                                            (pageCategory as? BookshelfCategory.Custom)?.let { custom ->
                                                roomCategories.firstOrNull { it.id == custom.id }
                                            }
                                        }

                                        CompositionLocalProvider(
                                            LocalCoverAnchorVisibleProvider provides pageAnchorVisibleProvider
                                        ) {
                                            BookshelfCategoryPage(
                                                category = pageCategory,
                                                pageData = pageData,
                                                adaptiveColumns = adaptiveColumns,
                                                listColumns = listColumns,
                                                isCurrentPage = isCurrentPagerPage,
                                                isMasterActive = currentPrimaryGroup == null,
                                                isAmbientActive = isAmbientActive,
                                                isMasterRevealActive = isMasterRevealActive,
                                                isInitialDataLoaded = isInitialDataLoaded,
                                                isSearchFiltering = isSearchFiltering,
                                                trimmedSearchQuery = trimmedSearchQuery,
                                                hasActiveSearchFilter = hasActiveSearchFilter,
                                                allMatchedCount = categoryBookCounts[BookshelfCategory.All.key] ?: 0,
                                                totalBookCount = uiState.totalBookCount,
                                                customCategory = pageCustomCategory,
                                                effectiveSearchScrollKey = effectiveSearchScrollKey,
                                                readingProgressMap = readingProgressMap,
                                                uploadingBookProgressMap = uiState.uploadingBookProgressMap,
                                                unreadUpdateBookUuids = uiState.unreadUpdateBookUuids,
                                                selection = selection,
                                                contentPadding = masterContentPadding,
                                                topBarHeightPx = topBarHeightPx,
                                                headerHeightPxProvider = masterHeaderHeightPxProvider,
                                                listTopAnchorHeightPx = listTopAnchorHeightPx,
                                                scrollToTopController = scrollToTopController,
                                                dismissKeyboardOnScroll = dismissKeyboardOnScroll,
                                                onBookClick = pageOnBookClick,
                                                onBookDetail = { book ->
                                                    currentOnAction(BookshelfAction.OpenBookDetail(book.id))
                                                },
                                                onGroupClick = pageOnGroupClick,
                                                onBeforeSelectionMutation = ensurePageSelected,
                                                onSelectAllCategory = pageOnSelectAllCategory,
                                                onClearSearchFilters = pageOnClearSearchFilters,
                                                onAddBooksToCategory = { target ->
                                                    selection.clearFocusAndUpdate { openPickBooksForCategory(target.id) }
                                                },
                                                onEditCategory = { target ->
                                                    selection.clearFocusAndUpdate { openEditCategoryDialog(target.id) }
                                                },
                                                onNavigateToImport = onNavigateToImport,
                                                randomSortSeed = uiState.randomSortSeed,
                                                roamState = roamState,
                                                onRoamDockHiddenChange = { hidden ->
                                                    isRoamCanvasDockHidden = hidden
                                                },
                                            )
                                        }
                                    }
                                }

                                if (showCategoryDock) {
                                    val activeDockCategory by remember(pagerState, allCategories, selectedCategory) {
                                        derivedStateOf { allCategories.getOrNull(pagerState.currentPage) ?: selectedCategory }
                                    }
                                    val dockSafeStart = (startPadding - horizontalPadding).coerceAtLeast(0.dp)
                                    val dockSafeEnd = (endPadding - horizontalPadding).coerceAtLeast(0.dp)
                                    BookshelfCategoryFloatingDock(
                                        categories = allCategories,
                                        selectedCategory = activeDockCategory,
                                        onCategorySelect = { clickedCategory ->
                                            focusManager.clearFocus()
                                            val targetIndex = allCategories.indexOfFirst { it.key == clickedCategory.key }
                                            val needsPagerMove = targetIndex >= 0 && (
                                                pagerState.currentPage != targetIndex ||
                                                    abs(pagerState.currentPageOffsetFraction) > BOOKSHELF_CATEGORY_PAGER_SETTLE_EPSILON ||
                                                    pagerSyncState.scrollJob?.isActive == true
                                                )
                                            onAction(BookshelfAction.SelectCategory(clickedCategory))
                                            if (needsPagerMove) {
                                                startProgrammaticScroll(
                                                    targetKey = clickedCategory.key,
                                                    targetIndex = targetIndex,
                                                    animate = true,
                                                )
                                            }
                                        },
                                        counts = if (settings.showCategoryCount) categoryBookCounts else emptyMap(),
                                        pagerPositionProvider = pagerPositionProvider,
                                        contentPadding = PaddingValues(start = dockSafeStart, end = dockSafeEnd),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .fillMaxWidth()
                                            .padding(
                                                top = topBarBottomDp + CategoryDockMetrics.VerticalPadding,
                                                bottom = CategoryDockMetrics.VerticalPadding,
                                            ),
                                    )
                                }
                            }

                            if (isMasterRevealActive) {
                                BookshelfRevealCurtain(
                                    viewMode = settings.viewMode,
                                    gridColumns = columnCount,
                                    cardStyle = cardStyle,
                                    showCategoryDock = showCategoryDock,
                                    topBarBottomDp = topBarBottomDp,
                                    contentTopDp = skeletonContentTopDp,
                                    horizontalPadding = horizontalPadding,
                                    isWaitingForData = !isReadyForReveal,
                                    revealProgressProvider = { masterRevealProgress.value },
                                    sheenColor = revealSheenColor,
                                    sheenMaxAlpha = revealSheenMaxAlpha,
                                    isDarkSurface = isDarkSurface,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    },
                    detailContent = {
                        val primaryGroupToRender = currentPrimaryGroup ?: cachedPrimaryGroupRef.value
                        if (primaryGroupToRender != null) {
                            key(primaryGroupToRender.type, primaryGroupToRender.key) {
                                val primaryItemsToRender = if (primaryGroupToRender == currentPrimaryGroup) {
                                    primaryGroupSubItems
                                } else {
                                    cachedPrimarySubItemsRef.value.orEmpty()
                                }
                                val detailContentPadding = remember(startPadding, endPadding, topBarBottomDp, contentBottomPadding) {
                                    PaddingValues(
                                        start = startPadding,
                                        end = endPadding,
                                        top = topBarBottomDp + BOOKSHELF_CONTENT_TOP_SPACING,
                                        bottom = contentBottomPadding
                                    )
                                }
                                val detailListTopAnchorHeightPx = with(density) { BOOKSHELF_LIST_TOP_ANCHOR_HEIGHT.toPx() }
                                val currentDirectReading by rememberUpdatedState(settings.directReading)
                                val onDetailBookClick: (Book, Int, Boolean) -> Unit = remember(selection) {
                                    { book, lastChapter, isOpeningAsCover ->
                                        if (selection.isInSelectionMode) {
                                            selection.toggleBookSelection(book.id)
                                        } else if (currentDirectReading && book.isReadable) {
                                            currentOnAction(BookshelfAction.OpenBook(book.id, lastChapter, isOpeningAsCover))
                                        } else {
                                            currentOnAction(BookshelfAction.OpenBookDetail(book.id))
                                        }
                                    }
                                }
                                val onDetailRefresh: () -> Unit = remember { { currentOnAction(BookshelfAction.Refresh) } }
                                val onOpenSecondaryGroup: (BookGroup) -> Unit = remember(focusManager) {
                                    { subGroup ->
                                        focusManager.clearFocus()
                                        currentOnAction(BookshelfAction.OpenSecondaryGroup(subGroup))
                                    }
                                }

                                BookshelfDrillDownContainer(
                                    isDetailActive = currentSecondaryGroup != null,
                                    enabled = !isInSelectionMode &&
                                        !isDragSelecting &&
                                        activeModal == BookshelfModal.None &&
                                        currentSecondaryGroup != null,
                                    onDismissRequest = { onAction(BookshelfAction.PopActiveGroup) },
                                    onGestureProgressChange = { drillDownChromeProgress.secondary = it },
                                    modifier = Modifier.fillMaxSize(),
                                    masterContent = {
                                        val primaryFastScrollMode = remember(
                                            primaryGroupToRender.type,
                                            primaryItemsToRender,
                                            settings.effectiveSortBy,
                                            settings.effectiveSortOrder,
                                            settings.effectiveSubGroupBy,
                                            settings.subGroupStyle,
                                        ) {
                                            val isFlatSeriesList = primaryGroupToRender.type == BookshelfGroupBy.Series &&
                                                primaryItemsToRender.none {
                                                    it is BookshelfDisplayItem.Group || it is BookshelfDisplayItem.SectionHeader
                                                }
                                            if (isFlatSeriesList) {
                                                BookshelfFastScrollMode.SeriesVolume
                                            } else if (settings.effectiveSortOrder == BookshelfSortOrder.Random) {
                                                BookshelfFastScrollMode.SearchRelevance
                                            } else {
                                                BookshelfFastScrollMode.Sorted(
                                                    sortBy = settings.effectiveSortBy,
                                                    groupBy = if (settings.subGroupStyle == BookshelfSubGroupStyle.Folder) {
                                                        settings.effectiveSubGroupBy
                                                    } else {
                                                        BookshelfGroupBy.None
                                                    },
                                                )
                                            }
                                        }
                                        BookshelfGroupDetailLayer(
                                            items = primaryItemsToRender,
                                            viewMode = settings.viewMode,
                                            gridColumns = columnCount,
                                            listColumns = listColumns,
                                            cardStyle = cardStyle,
                                            fastScrollMode = primaryFastScrollMode,
                                            isLayerActive = currentPrimaryGroup != null && currentSecondaryGroup == null,
                                            isInitialDataLoaded = isInitialDataLoaded,
                                            isRefreshing = isRefreshing,
                                            isRefreshEnabled = canPullToRefresh &&
                                                !isInSelectionMode &&
                                                !isDragSelecting &&
                                                activeModal == BookshelfModal.None &&
                                                !isSearchFiltering,
                                            readingProgressMap = readingProgressMap,
                                            uploadingBookProgressMap = uiState.uploadingBookProgressMap,
                                            unreadUpdateBookUuids = uiState.unreadUpdateBookUuids,
                                            selection = selection,
                                            contentPadding = detailContentPadding,
                                            topBarBottomDp = topBarBottomDp,
                                            topBarHeightPx = topBarHeightPx,
                                            listTopAnchorHeightPx = detailListTopAnchorHeightPx,
                                            scrollToTopController = scrollToTopController,
                                            dismissKeyboardOnScroll = dismissKeyboardOnScroll,
                                            onRefresh = onDetailRefresh,
                                            onBookClick = onDetailBookClick,
                                            onGroupClick = onOpenSecondaryGroup,
                                            allowGroupSelection = true,
                                        )
                                    },
                                    detailContent = {
                                        val secondaryGroupToRender = currentSecondaryGroup ?: cachedSecondaryGroupRef.value
                                        if (secondaryGroupToRender != null) {
                                            key(secondaryGroupToRender.type, secondaryGroupToRender.key) {
                                                val secondaryItemsToRender = if (secondaryGroupToRender == currentSecondaryGroup) {
                                                    secondaryGroupItems
                                                } else {
                                                    cachedSecondaryItemsRef.value.orEmpty()
                                                }
                                                val secondaryFastScrollMode = remember(
                                                    secondaryGroupToRender.type,
                                                    settings.effectiveSortBy,
                                                    settings.effectiveSortOrder,
                                                ) {
                                                    if (secondaryGroupToRender.type == BookshelfGroupBy.Series) {
                                                        BookshelfFastScrollMode.SeriesVolume
                                                    } else if (settings.effectiveSortOrder == BookshelfSortOrder.Random) {
                                                        BookshelfFastScrollMode.SearchRelevance
                                                    } else {
                                                        BookshelfFastScrollMode.Sorted(sortBy = settings.effectiveSortBy)
                                                    }
                                                }
                                                BookshelfGroupDetailLayer(
                                                    items = secondaryItemsToRender,
                                                    viewMode = settings.viewMode,
                                                    gridColumns = columnCount,
                                                    listColumns = listColumns,
                                                    cardStyle = cardStyle,
                                                    fastScrollMode = secondaryFastScrollMode,
                                                    isLayerActive = currentSecondaryGroup != null,
                                                    isInitialDataLoaded = isInitialDataLoaded,
                                                    isRefreshing = isRefreshing,
                                                    isRefreshEnabled = canPullToRefresh &&
                                                        !isInSelectionMode &&
                                                        !isDragSelecting &&
                                                        activeModal == BookshelfModal.None &&
                                                        !isSearchFiltering,
                                                    readingProgressMap = readingProgressMap,
                                                    uploadingBookProgressMap = uiState.uploadingBookProgressMap,
                                                    unreadUpdateBookUuids = uiState.unreadUpdateBookUuids,
                                                    selection = selection,
                                                    contentPadding = detailContentPadding,
                                                    topBarBottomDp = topBarBottomDp,
                                                    topBarHeightPx = topBarHeightPx,
                                                    listTopAnchorHeightPx = detailListTopAnchorHeightPx,
                                                    scrollToTopController = scrollToTopController,
                                                    dismissKeyboardOnScroll = dismissKeyboardOnScroll,
                                                    onRefresh = onDetailRefresh,
                                                    onBookClick = onDetailBookClick,
                                                    onGroupClick = null,
                                                    allowGroupSelection = false,
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
            )

            BookshelfSelectionDockHost(
                selection = selection,
                books = books,
                activeSelectionItems = activeSelectionItems,
                mergeableSourceItems = mergeableSourceItems,
                activeMergeScope = activeMergeScope,
                settings = settings,
                currentActiveGroup = currentActiveGroup,
                validBookIdsProvider = { currentValidBookIds },
                selectionBackProgressState = selectionBackProgressState,
                onAction = onAction,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    when (val modal = activeModal) {
        BookshelfModal.None -> Unit
        is BookshelfModal.AddCategoryDialog -> {
            val existingNames = remember(roomCategories) { roomCategories.map { it.name }.toSet() }
            val allLibraryBooks = uiState.categoryPages[BookshelfCategory.All.key]?.books ?: books
            CategoryEditorSheet(
                books = allLibraryBooks,
                existingCategoryNames = existingNames,
                readingProgressMap = readingProgressMap,
                aliasIndex = uiState.aliasIndex,
                categorizedBookIds = uiState.categorizedBookIds,
                onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } },
                onConfirm = { result ->
                    onAction(
                        BookshelfAction.AddCategory(
                            name = result.name,
                            autoRule = result.autoRule,
                            selectAfterCreate = modal.returnToSelectionIds == null
                        )
                    )
                    selection.update { dismissModal(currentValidBookIds) }
                }
            )
        }
        is BookshelfModal.CategoryAssignment -> {
            val initialStates = remember(roomCategories, modal.bookIds, uiState.manualCategoryBookMap) {
                computeCategoryAssignmentStates(
                    allCategories = roomCategories,
                    bookIds = modal.bookIds,
                    manualCategoryBookMap = uiState.manualCategoryBookMap,
                )
            }

            CategoryAssignmentDialog(
                allCategories = roomCategories,
                initialStates = initialStates,
                onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } },
                onCreateCategory = { selection.update { openAddCategoryFromAssignment() } },
                onConfirmDelta = { delta ->
                    if (delta.addCategoryIds.isNotEmpty() || delta.removeCategoryIds.isNotEmpty()) {
                        onAction(
                            BookshelfAction.UpdateBooksCategories(
                                bookIds = modal.bookIds,
                                addCategoryIds = delta.addCategoryIds,
                                removeCategoryIds = delta.removeCategoryIds,
                            )
                        )
                    }
                    selection.update { completeModalAction() }
                }
            )
        }
        is BookshelfModal.DeleteConfirm -> {
            val count = modal.bookIds.size
            val confirmMessage = if (count == 1) {
                val singleBook = books.firstOrNull { it.id in modal.bookIds }
                stringResource(R.string.bookshelf_delete_confirm, singleBook?.title ?: "")
            } else {
                pluralStringResource(R.plurals.bookshelf_delete_multiple_confirm, count, count)
            }

            AperireConfirmDialog(
                title = stringResource(R.string.bookshelf_delete_title),
                message = confirmMessage,
                icon = AperireIcons.Delete,
                isDestructive = true,
                confirmText = stringResource(R.string.action_delete),
                onConfirm = {
                    onAction(BookshelfAction.DeleteBooks(modal.bookIds))
                    selection.update { completeModalAction() }
                },
                onDismiss = { selection.update { dismissModal(currentValidBookIds) } }
            )
        }
        is BookshelfModal.ResetProgressConfirm -> {
            val count = modal.bookIds.size
            val confirmMessage = if (count == 1) {
                stringResource(R.string.book_detail_reset_confirm_msg)
            } else {
                pluralStringResource(R.plurals.bookshelf_reset_progress_multiple_confirm, count, count)
            }

            AperireConfirmDialog(
                title = stringResource(R.string.book_detail_reset_confirm_title),
                message = confirmMessage,
                icon = AperireIcons.RestartAlt,
                isDestructive = true,
                onConfirm = {
                    onAction(BookshelfAction.ResetBooksProgress(modal.bookIds))
                    selection.update { completeModalAction() }
                },
                onDismiss = { selection.update { dismissModal(currentValidBookIds) } }
            )
        }
        is BookshelfModal.UploadToCloud -> {
            val targetBooks = remember(books, modal.bookIds) {
                books.filter { it.id in modal.bookIds && it.resolveImportOrigin() == BookImportOrigin.Local }
            }
            if (targetBooks.isNotEmpty()) {
                CloudUploadDestinationSheet(
                    books = targetBooks,
                    onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } },
                    onEnqueued = { count ->
                        selection.update { completeModalAction() }
                        if (count > 0) {
                            bookshelfScope.launch {
                                val res = snackbarHostState.showSnackbar(
                                    message = currentBookshelfResources.getQuantityString(
                                        R.plurals.cloud_upload_enqueued_snackbar,
                                        count,
                                        count
                                    ),
                                    actionLabel = currentBookshelfResources.getString(R.string.cloud_upload_snackbar_view),
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    onOpenTransfers()
                                }
                            }
                        }
                    },
                    onOpenAccounts = {
                        selection.update { completeModalAction() }
                        onOpenAccounts()
                    }
                )
            }
        }
        is BookshelfModal.MergeGroups -> {
            MergeGroupsSheet(
                scope = modal.scope,
                groups = modal.groups,
                onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } },
                onConfirm = { canonicalName, sourceNames ->
                    onAction(
                        BookshelfAction.MergeGroups(
                            scope = modal.scope,
                            canonicalName = canonicalName,
                            sourceNames = sourceNames
                        )
                    )
                    selection.update { completeModalAction() }
                }
            )
        }
        is BookshelfModal.EditCategoryDialog -> {
            val targetCategory = remember(roomCategories, modal.categoryId) {
                roomCategories.firstOrNull { it.id == modal.categoryId }
            }
            if (targetCategory != null) {
                val existingNames = remember(roomCategories) { roomCategories.map { it.name }.toSet() }
                val allLibraryBooks = uiState.categoryPages[BookshelfCategory.All.key]?.books ?: books
                CategoryEditorSheet(
                    books = allLibraryBooks,
                    existingCategoryNames = existingNames,
                    readingProgressMap = readingProgressMap,
                    aliasIndex = uiState.aliasIndex,
                    categorizedBookIds = uiState.categorizedBookIds,
                    editingCategory = targetCategory,
                    onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } },
                    onConfirm = { result ->
                        onAction(
                            BookshelfAction.UpdateCategory(
                                categoryId = targetCategory.id,
                                name = result.name,
                                autoRule = result.autoRule,
                            )
                        )
                        selection.update { dismissModal(currentValidBookIds) }
                    }
                )
            } else {
                LaunchedEffect(modal.categoryId) {
                    selection.update { dismissModal(currentValidBookIds) }
                }
            }
        }
        is BookshelfModal.PickBooksForCategory -> {
            val targetCategory = remember(roomCategories, modal.categoryId) {
                roomCategories.firstOrNull { it.id == modal.categoryId }
            }
            val allLibraryBooks = uiState.categoryPages[BookshelfCategory.All.key]?.books ?: books
            if (targetCategory != null && allLibraryBooks.isNotEmpty()) {
                CategoryBooksPickerSheet(
                    category = targetCategory,
                    books = allLibraryBooks,
                    aliasIndex = uiState.aliasIndex,
                    skeuomorphicCover = settings.skeuomorphicCover,
                    onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } },
                    onConfirm = { pickedBookIds ->
                        if (pickedBookIds.isNotEmpty()) {
                            onAction(
                                BookshelfAction.UpdateBooksCategories(
                                    bookIds = pickedBookIds,
                                    addCategoryIds = setOf(targetCategory.id),
                                    removeCategoryIds = emptySet(),
                                )
                            )
                        }
                        selection.update { dismissModal(currentValidBookIds) }
                    },
                )
            } else {
                LaunchedEffect(modal.categoryId, allLibraryBooks.isEmpty()) {
                    selection.update { dismissModal(currentValidBookIds) }
                }
            }
        }
        BookshelfModal.ViewOptionsBottomSheet -> {
            val currentCategoryLabel = when (selectedCategory) {
                BookshelfCategory.All -> stringResource(R.string.bookshelf_category_all)
                is BookshelfCategory.Custom -> selectedCategory.name
            }
            ViewOptionsBottomSheet(
                viewMode = settings.viewMode,
                groupBy = settings.effectiveGroupBy,
                subGroupBy = settings.effectiveSubGroupBy,
                subGroupStyle = settings.subGroupStyle,
                sortBy = settings.effectiveSortBy,
                sortOrder = settings.effectiveSortOrder,
                rememberCategoryView = settings.rememberCategoryView,
                currentCategoryLabel = currentCategoryLabel,
                onViewModeChange = { newMode -> onAction(BookshelfAction.SetViewMode(newMode)) },
                onGroupByChange = { newGroupBy -> onAction(BookshelfAction.SetGroupBy(newGroupBy)) },
                onSubGroupByChange = { newSubGroupBy -> onAction(BookshelfAction.SetSubGroupBy(newSubGroupBy)) },
                onSubGroupStyleChange = { newStyle -> onAction(BookshelfAction.SetSubGroupStyle(newStyle)) },
                onSortByChange = { newSortBy -> onAction(BookshelfAction.SetSortBy(newSortBy)) },
                onSortOrderChange = { newSortOrder ->
                    onAction(BookshelfAction.SetSortOrder(newSortOrder))
                    if (newSortOrder == BookshelfSortOrder.Random) {
                        roamState.shuffle()
                    }
                },
                onReshuffleRandom = {
                    onAction(BookshelfAction.ReshuffleRandom)
                    roamState.shuffle()
                },
                onRememberCategoryViewChange = { enabled ->
                    onAction(BookshelfAction.SetRememberCategoryView(enabled))
                },
                onDismissRequest = { selection.update { dismissModal(currentValidBookIds) } }
            )
        }
    }
}

@Composable
private fun BookshelfSelectionDockHost(
    selection: BookshelfSelectionController,
    books: List<Book>,
    activeSelectionItems: List<BookshelfDisplayItem>,
    mergeableSourceItems: List<BookshelfDisplayItem>,
    activeMergeScope: GroupAliasScope?,
    settings: BookshelfSettings,
    currentActiveGroup: BookGroup?,
    validBookIdsProvider: () -> Set<Long>,
    selectionBackProgressState: PredictiveBackProgressState?,
    onAction: (BookshelfAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedBookIds = selection.selectedBookIds
    val isInSelectionMode = selection.isInSelectionMode
    val selectedLocalBookIds = remember(books, selectedBookIds) {
        if (selectedBookIds.isEmpty()) emptySet()
        else books.asSequence()
            .filter { it.id in selectedBookIds && it.resolveImportOrigin() == BookImportOrigin.Local }
            .mapTo(HashSet()) { it.id }
    }
    val selectedMergeableGroups = remember(mergeableSourceItems, selectedBookIds, activeMergeScope) {
        if (activeMergeScope == null || selectedBookIds.isEmpty()) return@remember emptyList()
        val groups = mergeableSourceItems.filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }
        val fullySelected = groups.filter { group ->
            group.books.isNotEmpty() && group.books.all { it.id in selectedBookIds }
        }
        val coveredBookIds = fullySelected.flatMapTo(HashSet()) { group -> group.books.map { it.id } }
        if (fullySelected.size >= 2 && coveredBookIds == selectedBookIds) {
            fullySelected
        } else {
            emptyList()
        }
    }
    val pinSelectionTarget = remember(activeSelectionItems, selectedBookIds, settings, currentActiveGroup) {
        resolveBookshelfPinSelectionTarget(
            visibleItems = activeSelectionItems,
            selectedBookIds = selectedBookIds,
            settings = settings,
            activeGroup = currentActiveGroup,
        )
    }

    BookshelfSelectionDock(
        visible = isInSelectionMode,
        singleSelectedBookId = selectedBookIds.singleOrNull(),
        canTogglePin = pinSelectionTarget != null,
        isPinnedSelection = pinSelectionTarget?.allPinned == true,
        canMergeGroups = selectedMergeableGroups.size >= 2,
        canUploadToCloud = selectedLocalBookIds.isNotEmpty(),
        selectionBackProgressState = selectionBackProgressState,
        onTogglePin = {
            pinSelectionTarget?.let { target ->
                onAction(
                    BookshelfAction.SetPinnedItems(
                        bookUuids = target.bookUuids,
                        groups = target.groups,
                        pinned = !target.allPinned,
                    )
                )
                selection.update { clearSelection() }
            }
        },
        onOpenCategoryAssignment = { selection.update { openCategoryAssignment(validBookIdsProvider()) } },
        onOpenUploadToCloud = {
            if (selectedLocalBookIds.isNotEmpty()) {
                selection.update { openUploadToCloud(selectedLocalBookIds) }
            }
        },
        onOpenMergeGroups = {
            if (activeMergeScope != null && selectedMergeableGroups.size >= 2) {
                selection.update { openMergeGroups(activeMergeScope, selectedMergeableGroups) }
            }
        },
        onOpenBookDetail = { bookId -> onAction(BookshelfAction.OpenBookDetail(bookId)) },
        onOpenDeleteConfirm = { selection.update { openDeleteConfirm(validBookIdsProvider()) } },
        onProgressAction = { progressAction ->
            val snapshot = selectedBookIds.intersect(validBookIdsProvider())
            if (snapshot.isEmpty()) {
                selection.update { clearSelection() }
            } else {
                when (progressAction) {
                    BookshelfBatchProgressAction.MarkFinished -> {
                        onAction(BookshelfAction.MarkBooksAsFinished(snapshot))
                        selection.update { clearSelection() }
                    }
                    BookshelfBatchProgressAction.ResetProgress -> {
                        selection.update { openResetProgressConfirm(validBookIdsProvider()) }
                    }
                }
            }
        },
        modifier = modifier,
    )
}

// endregion

private class BookshelfPagerSyncState(initialCategoryKey: String) {
    var programmaticTargetKey: String? = null
    var lastSettledCategoryKey: String = initialCategoryKey
    var scrollJob: Job? = null
}

@Stable
private class DrillDownChromeProgressHolder {
    var primary by mutableFloatStateOf(0f)
    var secondary by mutableFloatStateOf(0f)
}
