package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.kit.AperireScaffold
import com.dollchestra.aperire.ui.designsystem.kit.AperireBottomInset
import com.dollchestra.aperire.ui.designsystem.kit.ScopedNavigationBackHandler
import com.dollchestra.aperire.ui.designsystem.kit.rememberPredictiveBackProgressState
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.library.BookGroup
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfPinnedGroup
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.ui.DockSearchInputState
import com.dollchestra.aperire.ui.MainNavTab
import com.dollchestra.aperire.ui.MainScreenContent
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookshelfSelectionDockUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @OptIn(ExperimentalMaterial3Api::class)
    fun selectionMovesContentSmoothlyAndRestoresPriorTitleHeight() {
        var selecting by mutableStateOf(false)
        lateinit var state: TopAppBarState
        composeRule.setContent {
            AperireTheme {
                val behavior = rememberBookshelfTopBarBehavior(selecting)
                state = behavior.state
                AperireScaffold(title = if (selecting) "Selected" else "Bookshelf", scrollBehavior = behavior) { padding ->
                    Box(Modifier.padding(padding)) { Text("Book", modifier = Modifier.testTag("book")) }
                }
            }
        }
        fun top() = composeRule.onNodeWithTag("book").fetchSemanticsNode().boundsInRoot.top
        fun transition(enter: Boolean): Pair<Float, Float> {
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnIdle { selecting = enter }
            repeat(5) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
            }
            val middle = top()
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            return middle to top()
        }
        composeRule.waitForIdle()
        for (fraction in listOf(0f, 0.5f, 1f)) {
            composeRule.runOnIdle { state.heightOffset = state.heightOffsetLimit * fraction }
            composeRule.waitForIdle()
            val initial = top()
            val (entering, compact) = transition(true)
            val (leaving, restored) = transition(false)
            if (fraction < 1f) {
                assertTrue(entering < initial && entering > compact)
                assertTrue(leaving > compact && leaving < initial)
            } else {
                assertEquals(initial, entering, 1f)
                assertEquals(initial, leaving, 1f)
            }
            assertEquals(initial, restored, 1f)
        }
    }

    @Test
    fun selectionDock_adaptsContextualActionsAndDispatchesCallbacks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var visible by mutableStateOf(true)
        var singleBookId by mutableStateOf<Long?>(42L)
        var canTogglePin by mutableStateOf(true)
        var isPinnedSelection by mutableStateOf(false)
        var canMergeGroups by mutableStateOf(false)
        var canUploadToCloud by mutableStateOf(true)

        var pinClicks = 0
        var categoryClicks = 0
        var uploadClicks = 0
        var mergeClicks = 0
        var detailBookId: Long? = null
        var deleteClicks = 0
        val progressActions = mutableListOf<BookshelfBatchProgressAction>()

        composeRule.setContent {
            AperireTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    BookshelfSelectionDock(
                        visible = visible,
                        singleSelectedBookId = singleBookId,
                        canTogglePin = canTogglePin,
                        isPinnedSelection = isPinnedSelection,
                        canMergeGroups = canMergeGroups,
                        canUploadToCloud = canUploadToCloud,
                        selectionBackProgressState = null,
                        onTogglePin = { pinClicks++ },
                        onOpenCategoryAssignment = { categoryClicks++ },
                        onOpenUploadToCloud = { uploadClicks++ },
                        onOpenMergeGroups = { mergeClicks++ },
                        onOpenBookDetail = { detailBookId = it },
                        onOpenDeleteConfirm = { deleteClicks++ },
                        onProgressAction = { progressActions.add(it) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        val pinDesc = context.getString(R.string.bookshelf_action_pin)
        val unpinDesc = context.getString(R.string.bookshelf_action_unpin)
        val categoryDesc = context.getString(R.string.bookshelf_book_action_set_category)
        val uploadDesc = context.getString(R.string.bookshelf_book_action_upload_to_cloud)
        val mergeDesc = context.getString(R.string.bookshelf_action_merge_groups)
        val detailDesc = context.getString(R.string.bookshelf_action_detail)
        val deleteDesc = context.getString(R.string.bookshelf_book_action_delete)
        val progressDesc = context.getString(R.string.bookshelf_action_reading_progress)
        val markFinishedLabel = context.getString(R.string.book_detail_mark_finished)
        val resetProgressLabel = context.getString(R.string.book_detail_reset_progress)

        // 1. 单选未置顶本地书：显示分类、置顶、上传云盘、详情、删除；隐藏合并分组
        composeRule.onNodeWithContentDescription(categoryDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(pinDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(uploadDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(detailDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(deleteDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(mergeDesc).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(pinDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(categoryDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(uploadDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(detailDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(deleteDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(progressDesc).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(markFinishedLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(progressDesc)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(resetProgressLabel).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(1, pinClicks)
        assertEquals(1, categoryClicks)
        assertEquals(1, uploadClicks)
        assertEquals(42L, detailBookId)
        assertEquals(1, deleteClicks)
        assertEquals(
            listOf(BookshelfBatchProgressAction.MarkFinished, BookshelfBatchProgressAction.ResetProgress),
            progressActions,
        )

        // 2. 选中多个已置顶云端分组：置顶切换为取消置顶，隐藏详情和上传云盘，显示合并分组
        composeRule.runOnUiThread {
            singleBookId = null
            isPinnedSelection = true
            canUploadToCloud = false
            canMergeGroups = true
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(categoryDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(unpinDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(mergeDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(deleteDesc).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(pinDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(uploadDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(detailDesc).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(unpinDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithContentDescription(mergeDesc).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(2, pinClicks)
        assertEquals(1, mergeClicks)

        // 3. 禁止置顶场景（例如系列卷次叶视图）：隐藏置顶按钮
        composeRule.runOnUiThread { canTogglePin = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(unpinDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(pinDesc).assertDoesNotExist()

        // 4. 退出多选态：底部悬浮栏整体收起
        composeRule.runOnUiThread { visible = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(categoryDesc).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(deleteDesc).assertDoesNotExist()
    }

    @Test
    fun resolveBookshelfPinSelectionTarget_distinguishesGroupsLooseBooksAndSeriesLeaf() {
        val b1 = Book(id = 1L, bookUuid = "u-1", title = "Vol1", series = "S1", totalChapters = 1)
        val b2 = Book(id = 2L, bookUuid = "u-2", title = "Vol2", series = "S1", totalChapters = 1)
        val loose = Book(id = 3L, bookUuid = "u-3", title = "Loose", series = null, totalChapters = 1)
        val seriesGroup = BookGroup(type = BookshelfGroupBy.Series, name = "S1", books = listOf(b1, b2), key = "s1")
        val groupedItems = listOf(
            BookshelfDisplayItem.Group(seriesGroup, isPinned = true),
            BookshelfDisplayItem.SingleBook(loose, isPinned = false),
        )
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Series,
            pinnedGroups = setOf(BookshelfPinnedGroup(BookshelfGroupBy.Series, "s1"))
        )

        // 选中整个系列分组：仅定位到该系列分组且已置顶
        val groupOnly = resolveBookshelfPinSelectionTarget(
            visibleItems = groupedItems,
            selectedBookIds = setOf(1L, 2L),
            settings = settings,
        )
        assertEquals(setOf(BookshelfPinnedGroup(BookshelfGroupBy.Series, "s1")), groupOnly?.groups)
        assertEquals(emptySet<String>(), groupOnly?.bookUuids)
        assertTrue(groupOnly?.allPinned == true)

        // 同时选中已置顶分组 + 未置顶散书：混合目标，allPinned 为 false（执行置顶）
        val mixed = resolveBookshelfPinSelectionTarget(
            visibleItems = groupedItems,
            selectedBookIds = setOf(1L, 2L, 3L),
            settings = settings,
        )
        assertEquals(setOf(BookshelfPinnedGroup(BookshelfGroupBy.Series, "s1")), mixed?.groups)
        assertEquals(setOf("u-3"), mixed?.bookUuids)
        assertFalse(mixed?.allPinned == true)

        // 钻取进系列叶视图：保持卷号序，不暴露置顶目标
        val seriesLeaf = resolveBookshelfPinSelectionTarget(
            visibleItems = listOf(BookshelfDisplayItem.SingleBook(b1), BookshelfDisplayItem.SingleBook(b2)),
            selectedBookIds = setOf(1L),
            settings = settings,
            activeGroup = seriesGroup,
        )
        assertNull(seriesLeaf)
    }

    @Test
    fun mainScreenContent_hidesNavDockWhenBookshelfSelectionActive() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var isHiddenBySelection by mutableStateOf(false)

        composeRule.setContent {
            AperireTheme {
                MainScreenContent(
                    selectedTab = MainNavTab.Bookshelf,
                    isSearchActive = false,
                    searchState = DockSearchInputState(),
                    onTabSelected = {},
                    isDockHiddenBySelection = isHiddenBySelection,
                ) {
                    AperireScaffold(title = "Test", bottomInset = AperireBottomInset.MainFloatingBar) {}
                }
            }
        }

        val bookshelfTabLabel = context.getString(R.string.nav_bookshelf)
        val searchDesc = context.getString(R.string.nav_search)

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchDesc).assertIsDisplayed()

        composeRule.runOnUiThread { isHiddenBySelection = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookshelfTabLabel).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(searchDesc).assertDoesNotExist()

        composeRule.runOnUiThread { isHiddenBySelection = false }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(bookshelfTabLabel).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(searchDesc).assertIsDisplayed()
    }

    @Test
    fun selectionPredictiveBackCommit_latchesTitleAndDockWithoutSnappingBack() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var isInSelectionMode by mutableStateOf(true)
        var dispatcherOwner: NavigationEventDispatcherOwner? = null

        composeRule.setContent {
            AperireTheme {
                dispatcherOwner = LocalNavigationEventDispatcherOwner.current
                val backProgressState = rememberPredictiveBackProgressState()
                ScopedNavigationBackHandler(
                    progressState = backProgressState,
                    isBackEnabled = isInSelectionMode,
                    onBackComplete = { isInSelectionMode = false },
                )
                Box(modifier = Modifier.fillMaxSize()) {
                    BookshelfTopBarNavigationIcon(
                        isInSelectionMode = isInSelectionMode,
                        activeGroup = null,
                        drillDownGestureProgressProvider = { 0f },
                        selectionBackProgressState = backProgressState,
                        onCloseSelection = { isInSelectionMode = false },
                        onBackFromGroup = {},
                    )
                    BookshelfTopBarTitle(
                        isInSelectionMode = isInSelectionMode,
                        selectedCount = 2,
                        activeGroup = null,
                        cachedGroup = null,
                        parentGroupName = null,
                        cachedParentGroupName = null,
                        drillDownProgressProvider = { 0f },
                        selectionBackProgressState = backProgressState,
                    )
                    BookshelfSelectionDock(
                        visible = isInSelectionMode,
                        singleSelectedBookId = null,
                        canMergeGroups = false,
                        canUploadToCloud = true,
                        selectionBackProgressState = backProgressState,
                        onOpenCategoryAssignment = {},
                        onOpenUploadToCloud = {},
                        onOpenMergeGroups = {},
                        onOpenBookDetail = {},
                        onOpenDeleteConfirm = {},
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val selectionTitleText = context.resources.getQuantityString(R.plurals.bookshelf_selection_count, 2, 2)
        val deleteDesc = context.getString(R.string.bookshelf_book_action_delete)
        val backDesc = context.getString(com.dollchestra.aperire.core.designsystem.R.string.action_back)

        val initialTitleLeft = composeRule.onNodeWithText(selectionTitleText).fetchSemanticsNode().boundsInRoot.left
        val initialDockTop = composeRule.onNodeWithContentDescription(deleteDesc).fetchSemanticsNode().boundsInRoot.top

        val input = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dispatcherOwner!!.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.2f))
            input.backProgressed(NavigationEvent(progress = 0.8f))
        }
        composeRule.waitForIdle()

        val draggedTitleLeft = composeRule.onNodeWithText(selectionTitleText).fetchSemanticsNode().boundsInRoot.left
        val draggedDockTop = composeRule.onNodeWithContentDescription(deleteDesc).fetchSemanticsNode().boundsInRoot.top
        assertTrue("Expected title to shift left during predictive back", draggedTitleLeft < initialTitleLeft - 5f)
        assertTrue("Expected dock to shift down during predictive back", draggedDockTop > initialDockTop + 5f)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        val exitingTitleLeft = composeRule.onNodeWithText(selectionTitleText).fetchSemanticsNode().boundsInRoot.left
        val exitingDockTop = composeRule.onNodeWithContentDescription(deleteDesc).fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Title snapped back to rest position on commit: initial=$initialTitleLeft dragged=$draggedTitleLeft exiting=$exitingTitleLeft",
            exitingTitleLeft <= draggedTitleLeft + 1f,
        )
        assertTrue(
            "Dock snapped back to rest position on commit: initial=$initialDockTop dragged=$draggedDockTop exiting=$exitingDockTop",
            exitingDockTop >= draggedDockTop - 1f,
        )
        composeRule.onNodeWithContentDescription(backDesc).assertDoesNotExist()
    }
}
