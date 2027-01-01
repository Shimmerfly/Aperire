package com.dollchestra.aperire.ui.library

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfDisplayItem
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookshelfCategorySwipeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val catAll = BookshelfCategory.All
    private val catLightNovel = BookshelfCategory.Custom(1L, "轻小说")
    private val catLiterature = BookshelfCategory.Custom(2L, "文学")
    private val catEmpty = BookshelfCategory.Custom(3L, "待读")

    private fun testBook(id: Long, title: String) = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        author = "作者$id",
        totalChapters = 5,
        source = BookSource(
            bookId = id,
            localFileUri = "/sandbox/book_$id.epub",
            fileSize = 2048L,
            format = "epub",
            charset = "UTF-8"
        ),
    )

    private fun buildUiState(
        categories: List<BookshelfCategory>,
        selectedCategory: BookshelfCategory,
        booksByCategory: Map<String, List<Book>>,
        settings: BookshelfSettings = BookshelfSettings.DEFAULT,
    ): BookshelfUiState {
        val pages = categories.associate { category ->
            val categoryBooks = booksByCategory[category.key].orEmpty()
            category.key to BookshelfCategoryPageData(
                books = categoryBooks,
                displayItems = categoryBooks.map { BookshelfDisplayItem.SingleBook(it) },
                settings = settings.resolveForCategory(category),
            )
        }
        val selectedPage = pages.getValue(selectedCategory.key)
        return BookshelfUiState(
            books = selectedPage.books,
            displayItems = selectedPage.displayItems,
            categoryPages = pages,
            selectedCategory = selectedCategory,
            allCategories = categories,
            categoryBookCounts = pages.mapValues { it.value.books.size },
            settings = selectedPage.settings,
            isInitialDataLoaded = true,
            totalBookCount = booksByCategory[BookshelfCategory.All.key]?.size ?: 0,
        )
    }

    private fun swipePagerLeft() {
        composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG).performTouchInput {
            val y = height * 0.55f
            swipe(
                start = Offset(x = width * 0.85f, y = y),
                end = Offset(x = width * 0.15f, y = y),
                durationMillis = 240L,
            )
        }
        composeRule.waitForIdle()
    }

    private fun swipePagerRight() {
        composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG).performTouchInput {
            val y = height * 0.55f
            swipe(
                start = Offset(x = width * 0.15f, y = y),
                end = Offset(x = width * 0.85f, y = y),
                durationMillis = 240L,
            )
        }
        composeRule.waitForIdle()
    }

    @Test
    fun swipeLeftAndRight_switchesAdjacentCategoriesAndEmptyPage() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catEmpty, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
            catEmpty.key to emptyList(),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val selectedHistory = mutableListOf<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            selectedHistory.add(action.category)
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("全部分类之书").assertIsDisplayed()

        // 左滑到轻小说
        swipePagerLeft()
        assertEquals(listOf(catLightNovel), selectedHistory)
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()

        // 继续左滑到空分类
        swipePagerLeft()
        assertEquals(listOf(catLightNovel, catEmpty), selectedHistory)

        // 从空分类继续左滑到文学
        swipePagerLeft()
        assertEquals(listOf(catLightNovel, catEmpty, catLiterature), selectedHistory)
        composeRule.onNodeWithText("纯文学选集").assertIsDisplayed()

        // 右滑回空分类，再右滑回轻小说
        swipePagerRight()
        swipePagerRight()
        assertEquals(
            listOf(catLightNovel, catEmpty, catLiterature, catEmpty, catLightNovel),
            selectedHistory,
        )
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()
    }

    @Test
    fun clickingCategoryTab_jumpsDirectlyWithoutIntermediateCategoryEmissions() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val selectedHistory = mutableListOf<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            selectedHistory.add(action.category)
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // 从第 0 页直接点击第 2 页「文学」，不应触发中间页「轻小说」回调
        composeRule.onNodeWithText("文学").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(catLiterature), selectedHistory)
        composeRule.onNodeWithText("纯文学选集").assertIsDisplayed()

        // 点击跳转后再右滑应正常回到相邻的「轻小说」
        swipePagerRight()
        assertEquals(listOf(catLiterature, catLightNovel), selectedHistory)
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()
    }

    @Test
    fun selectionBadgesStillReplacePinsWhileAnotherRouteCoversTheShelf() {
        val book = testBook(1L, "Pinned")
        val items = listOf(BookshelfDisplayItem.SingleBook(book, isPinned = true))
        val initial = buildUiState(listOf(catAll), catAll, mapOf(catAll.key to listOf(book)))
        val uiState = initial.copy(
            displayItems = items,
            categoryPages = initial.categoryPages.mapValues { it.value.copy(displayItems = items) },
        )
        var foreground by mutableStateOf(true)
        val label = ApplicationProvider.getApplicationContext<Context>().getString(R.string.bookshelf_pinned_badge_cd)
        composeRule.setContent {
            AperireTheme {
                BookshelfContent(uiState = uiState, onAction = {}, isAmbientActive = foreground)
            }
        }
        val pin = composeRule.onNodeWithContentDescription(label)
        pin.assertExists()
        composeRule.onNodeWithText(book.title).performTouchInput { longClick() }
        pin.assertDoesNotExist()
        composeRule.runOnIdle { foreground = false }
        pin.assertDoesNotExist()
        composeRule.runOnIdle { foreground = true }
        pin.assertDoesNotExist()
    }

    @Test
    fun selectionMode_disablesHorizontalCategorySwiping() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val categories = listOf(catAll, catLightNovel)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val selectedHistory = mutableListOf<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            selectedHistory.add(action.category)
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // 长按书籍进入多选态
        composeRule.onNodeWithText("全部分类之书").performTouchInput { longClick() }
        composeRule.waitForIdle()

        // 多选态下左滑不应切走分类
        swipePagerLeft()
        assertEquals(emptyList<BookshelfCategory>(), selectedHistory)
        composeRule.onNodeWithText("全部分类之书").assertIsDisplayed()
    }

    @Test
    fun externalCategoryChange_syncsPagerToTargetPage() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to emptyList(),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("全部分类之书").assertIsDisplayed()

        // 外部状态直接切换选中分类（如新建分类或详情跳搜索切回全部）
        composeRule.runOnUiThread {
            uiState = buildUiState(categories, catLiterature, booksByCategory)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("纯文学选集").assertIsDisplayed()
    }

    private fun assertBookCardAlignedAtPageOrigin(
        bookTitle: String,
        expectedLeftPx: Float,
        pageWidthPx: Float,
    ) {
        val bounds = composeRule.onNodeWithText(bookTitle).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(
            "Expected '$bookTitle' to settle near left=$expectedLeftPx inside [0, $pageWidthPx], but bounds=$bounds",
            kotlin.math.abs(bounds.left - expectedLeftPx) <= 2f && bounds.right <= pageWidthPx,
        )
    }

    @Test
    fun rapidSwipesWithDelayedStateConfirmation_settleCleanlyWithoutSnapbackOrMidOffset() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
            catLiterature.key to listOf(bookLit),
        )

        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        val pendingSelections = ArrayDeque<BookshelfCategory>()

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            pendingSelections.addLast(action.category)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        val pagerNode = composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG)
        val pageWidth = pagerNode.fetchSemanticsNode().boundsInRoot.width
        val initialLeft = composeRule.onNodeWithText("全部分类之书").fetchSemanticsNode().boundsInRoot.left

        // 第一次左滑到「轻小说」，故意延后 uiState.selectedCategory 确认，模拟 ViewModel 异步合流。
        swipePagerLeft()
        assertEquals(listOf(catLightNovel), pendingSelections.toList())

        // 用户立即开始第二次左滑到「文学」，滑到一半时前一次的 catLightNovel 确认到达，不能打断当前手势或卡在半页。
        composeRule.mainClock.autoAdvance = false
        pagerNode.performTouchInput {
            val y = height * 0.55f
            down(Offset(width * 0.85f, y))
            advanceEventTime(16L)
            moveTo(Offset(width * 0.30f, y))
            advanceEventTime(16L)
        }
        composeRule.runOnUiThread {
            uiState = buildUiState(categories, pendingSelections.removeFirst(), booksByCategory)
        }
        composeRule.mainClock.advanceTimeBy(16L)
        pagerNode.performTouchInput {
            val y = height * 0.55f
            moveTo(Offset(width * 0.10f, y))
            advanceEventTime(16L)
            up()
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        while (pendingSelections.isNotEmpty()) {
            val next = pendingSelections.removeFirst()
            composeRule.runOnUiThread {
                uiState = buildUiState(categories, next, booksByCategory)
            }
            composeRule.waitForIdle()
        }

        assertEquals(catLiterature, uiState.selectedCategory)
        assertBookCardAlignedAtPageOrigin("纯文学选集", initialLeft, pageWidth)
    }

    @Test
    fun slowZeroVelocityDragAndMidDragCancel_alwaysSettleAligned() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val categories = listOf(catAll, catLightNovel)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
        )
        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        val pagerNode = composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG)
        val pageWidth = pagerNode.fetchSemanticsNode().boundsInRoot.width
        val initialLeft = composeRule.onNodeWithText("全部分类之书").fetchSemanticsNode().boundsInRoot.left

        // 慢速拖动到 45% 后停顿零速抬手
        pagerNode.performTouchInput {
            val y = height * 0.55f
            down(Offset(width * 0.85f, y))
            for (i in 1..10) {
                advanceEventTime(20L)
                moveTo(Offset(width * (0.85f - 0.045f * i), y))
            }
            advanceEventTime(150L)
            up()
        }
        composeRule.waitForIdle()
        val settledAfterSlowDrag = if (uiState.selectedCategory == catLightNovel) "轻小说专属卷" else "全部分类之书"
        assertBookCardAlignedAtPageOrigin(settledAfterSlowDrag, initialLeft, pageWidth)

        // 再拖到半页后发生系统级 cancel
        pagerNode.performTouchInput {
            val y = height * 0.55f
            down(Offset(width * 0.15f, y))
            advanceEventTime(16L)
            moveTo(Offset(width * 0.55f, y))
            advanceEventTime(16L)
            cancel()
        }
        composeRule.waitForIdle()
        val settledAfterCancel = if (uiState.selectedCategory == catLightNovel) "轻小说专属卷" else "全部分类之书"
        assertBookCardAlignedAtPageOrigin(settledAfterCancel, initialLeft, pageWidth)
    }

    @Test
    fun midFlightTabAndExternalInterruption_neverFreezesBetweenPages() {
        val bookAll = testBook(1L, "全部分类之书")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll),
            catLightNovel.key to listOf(bookLn),
            catLiterature.key to listOf(bookLit),
        )
        var uiState by mutableStateOf(buildUiState(categories, catAll, booksByCategory))
        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            uiState = buildUiState(categories, action.category, booksByCategory)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        val pagerNode = composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG)
        val pageWidth = pagerNode.fetchSemanticsNode().boundsInRoot.width
        val initialLeft = composeRule.onNodeWithText("全部分类之书").fetchSemanticsNode().boundsInRoot.left

        // 先切到「轻小说」
        composeRule.onNodeWithText("轻小说").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // 点击「文学」中途点回「轻小说」
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("文学").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.onNodeWithText("轻小说").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(catLightNovel, uiState.selectedCategory)
        assertBookCardAlignedAtPageOrigin("轻小说专属卷", initialLeft, pageWidth)

        // 外部状态抖动（轻小说 -> 文学 -> 轻小说）中途取消动画也不得停在半页
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            uiState = buildUiState(categories, catLiterature, booksByCategory)
        }
        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.runOnUiThread {
            uiState = buildUiState(categories, catLightNovel, booksByCategory)
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(catLightNovel, uiState.selectedCategory)
        assertBookCardAlignedAtPageOrigin("轻小说专属卷", initialLeft, pageWidth)
    }

    @Test
    fun midDragUserScrollDisabledByDrillDown_recoversAlignedPageOnReturn() {
        val booksAll = (1L..4L).map { testBook(it, "系列卷$it").copy(series = "测试系列") }
        val bookLn = testBook(101L, "轻小说单行本")
        val categories = listOf(catAll, catLightNovel)
        val groupSettings = BookshelfSettings.DEFAULT.copy(
            groupBy = com.dollchestra.aperire.domain.library.BookshelfGroupBy.Series,
        )
        val group = com.dollchestra.aperire.domain.library.BookGroup(
            type = com.dollchestra.aperire.domain.library.BookshelfGroupBy.Series,
            key = "series:测试系列",
            name = "测试系列",
            books = booksAll,
        )
        val pages = mapOf(
            catAll.key to BookshelfCategoryPageData(
                books = booksAll,
                displayItems = listOf(BookshelfDisplayItem.Group(group)),
                settings = groupSettings,
            ),
            catLightNovel.key to BookshelfCategoryPageData(
                books = listOf(bookLn),
                displayItems = listOf(BookshelfDisplayItem.SingleBook(bookLn)),
                settings = groupSettings,
            ),
        )
        fun makeState(
            selected: BookshelfCategory,
            activePath: List<ActiveGroupKey> = emptyList(),
        ): BookshelfUiState {
            val selectedPage = pages.getValue(selected.key)
            return BookshelfUiState(
                books = selectedPage.books,
                displayItems = selectedPage.displayItems,
                categoryPages = pages,
                selectedCategory = selected,
                allCategories = categories,
                categoryBookCounts = pages.mapValues { it.value.books.size },
                settings = groupSettings,
                isInitialDataLoaded = true,
                activeGroupPath = activePath,
                totalBookCount = booksAll.size,
            )
        }
        var uiState by mutableStateOf(makeState(catAll))
        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            uiState = makeState(action.category)
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        val pagerNode = composeRule.onNodeWithTag(BOOKSHELF_CATEGORY_PAGER_TEST_TAG)
        val pageWidth = pagerNode.fetchSemanticsNode().boundsInRoot.width
        val initialLeft = composeRule.onNodeWithText("测试系列").fetchSemanticsNode().boundsInRoot.left

        composeRule.mainClock.autoAdvance = false
        pagerNode.performTouchInput {
            val y = height * 0.55f
            down(Offset(width * 0.85f, y))
            advanceEventTime(16L)
            moveTo(Offset(width * 0.40f, y))
            advanceEventTime(16L)
        }
        composeRule.runOnUiThread {
            uiState = makeState(
                catAll,
                listOf(
                    ActiveGroupKey(
                        com.dollchestra.aperire.domain.library.BookshelfGroupBy.Series,
                        group.key,
                    )
                ),
            )
        }
        composeRule.mainClock.advanceTimeBy(48L)
        pagerNode.performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(48L)
        composeRule.runOnUiThread {
            uiState = makeState(catAll, emptyList())
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertBookCardAlignedAtPageOrigin("测试系列", initialLeft, pageWidth)
    }

    @Test
    fun hiddenCategoryBar_switchesCategoriesFromTitleMenuWithoutManageAction() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bookAll1 = testBook(1L, "全部分类之书一")
        val bookAll2 = testBook(4L, "全部分类之书二")
        val bookAll3 = testBook(5L, "全部分类之书三")
        val bookLn = testBook(2L, "轻小说专属卷")
        val bookLit = testBook(3L, "纯文学选集")
        val categories = listOf(catAll, catLightNovel, catLiterature)
        val booksByCategory = mapOf(
            catAll.key to listOf(bookAll1, bookAll2, bookAll3),
            catLightNovel.key to listOf(bookLn),
            catLiterature.key to listOf(bookLit),
        )
        val hiddenBarSettings = BookshelfSettings(
            showCategoryBar = false,
            showCategoryCount = true,
        )
        var uiState by mutableStateOf(
            buildUiState(
                categories = categories,
                selectedCategory = catAll,
                booksByCategory = booksByCategory,
                settings = hiddenBarSettings,
            )
        )

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = uiState,
                    onAction = { action ->
                        if (action is BookshelfAction.SelectCategory) {
                            uiState = buildUiState(
                                categories = categories,
                                selectedCategory = action.category,
                                booksByCategory = booksByCategory,
                                settings = hiddenBarSettings,
                            )
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        val homeTitle = context.getString(R.string.bookshelf_title)
        val allLabel = context.getString(R.string.bookshelf_category_all)
        val manageCategoriesLabel = context.getString(R.string.bookshelf_settings_category_title)

        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule.onNodeWithText("轻小说").assertDoesNotExist()
        composeRule.onNodeWithText("文学").assertDoesNotExist()

        composeRule.onNodeWithText(homeTitle).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText(allLabel).assertIsDisplayed()
        composeRule.onNodeWithText("轻小说").assertIsDisplayed()
        composeRule.onNodeWithText("文学").assertIsDisplayed()
        composeRule.onNodeWithText(manageCategoriesLabel).assertDoesNotExist()

        composeRule.onNodeWithText("轻小说").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(catLightNovel, uiState.selectedCategory)
        composeRule.onNodeWithText("轻小说").assertIsDisplayed()
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithText("轻小说专属卷").assertIsDisplayed()
        composeRule.onNodeWithText("文学").assertDoesNotExist()
    }

    @Test
    fun hiddenCategoryBar_singleCategoryShowsStaticCountPillWithoutDropdown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bookA = testBook(1L, "藏书一")
        val bookB = testBook(2L, "藏书二")
        val categories = listOf(catAll)
        val booksByCategory = mapOf(catAll.key to listOf(bookA, bookB))
        val settings = BookshelfSettings(
            showCategoryBar = false,
            showCategoryCount = true,
        )

        composeRule.setContent {
            AperireTheme {
                BookshelfContent(
                    uiState = buildUiState(
                        categories = categories,
                        selectedCategory = catAll,
                        booksByCategory = booksByCategory,
                        settings = settings,
                    ),
                    onAction = {},
                )
            }
        }
        composeRule.waitForIdle()

        val homeTitle = context.getString(R.string.bookshelf_title)
        val allLabel = context.getString(R.string.bookshelf_category_all)

        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
        composeRule.onNodeWithText("2").assertIsDisplayed()
        composeRule.onNodeWithText(allLabel).assertDoesNotExist()
    }
}
