package com.dollchestra.aperire.ui.library

import android.app.Application
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.dollchestra.aperire.R
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookMetadataPayload
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingHistoryEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfCategoryViewConfig
import com.dollchestra.aperire.domain.library.BookshelfGroupBy
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfSortBy
import com.dollchestra.aperire.domain.library.BookshelfSortOrder
import com.dollchestra.aperire.domain.library.GroupAliasIndex
import com.dollchestra.aperire.domain.library.GroupAliasRule
import com.dollchestra.aperire.domain.library.GroupAliasScope
import com.dollchestra.aperire.domain.library.resolveSeriesBooks
import com.dollchestra.aperire.testutil.pumpUntil
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class BookDetailViewModelTest {

    // Parks background IO loads so synchronous initial-state assertions cannot race with init { loadData() }.
    private object SuspendedDispatcher : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = Unit
    }

    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var bookshelfSettingsStore: BookshelfSettingsStore
    private lateinit var bookRepository: BookRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService
    private lateinit var viewModelStore: ViewModelStore
    private var viewModelSeq = 0

    @Before
    fun setUp() {
        viewModelStore = ViewModelStore()
        viewModelSeq = 0
        application = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(application)
        categoryRepository = CategoryRepository(application)
        bookshelfSettingsStore = BookshelfSettingsStore(application)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
            bookshelfSettingsStore.updateSettings(BookshelfSettings.DEFAULT)
        }
        bookRepository = BookRepository(application)
        annotationRepository = AnnotationRepository(application)
        bookLibraryService = BookLibraryService(
            context = application,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
        )
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun trackViewModel(build: () -> BookDetailViewModel): BookDetailViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = build() as T
        }
        return ViewModelProvider(viewModelStore, factory)[
            "vm-${++viewModelSeq}",
            BookDetailViewModel::class.java
        ]
    }

    private fun seedBook(
        title: String = "测试书名",
        author: String? = "测试作者",
        format: String = "epub",
        totalChapters: Int = 3,
        series: String? = null,
        seriesPosition: Float? = null,
        sourceDisplayPath: String? = null,
        createdAt: Long = System.currentTimeMillis(),
        shelfState: ShelfState = ShelfState.ON_SHELF
    ): Long = runBlocking(Dispatchers.IO) {
        val uuid = UUID.randomUUID().toString()
        val bookId = database.bookDao().insertBook(
            BookEntity(
                bookUuid = uuid,
                shelfState = shelfState,
                title = title,
                author = author,
                metadataJson = BookMetadataPayload(publisher = "测试出版社").encodeOrNull(),
                series = series,
                seriesPosition = seriesPosition,
                createdAt = createdAt,
                totalChapters = totalChapters
            )
        )
        database.bookDao().upsertSource(
            BookSourceEntity(
                bookId = bookId,
                originDisplayPath = sourceDisplayPath,
                localFileUri = "/sandbox/$uuid.$format",
                originalFileName = "$title.$format",
                fileSize = 4096L,
                format = format,
                charset = "UTF-8"
            )
        )
        val chapters = (0 until totalChapters).map { index ->
            ChapterEntity(
                bookId = bookId,
                index = index,
                title = "第 ${index + 1} 章",
                startByteOffset = index * 1000L,
                byteLength = 1000L,
                resourcePath = "text/ch$index.xhtml",
                charCount = 500L
            )
        }
        database.bookDao().insertChapters(chapters)
        bookId
    }

    @Test
    fun initialState_startsInLoadingState_whenNotCached() {
        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = 12345L,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                ioDispatcher = SuspendedDispatcher
            )
        }

        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
        assertTrue(viewModel.uiState.value.loadState is BookDetailLoadState.Loading)
    }

    @Test
    fun initialState_startsInReadyState_whenInitialBookProvided() {
        val initialBook = Book(
            id = 42L,
            title = "预置书籍",
            author = "预置作者",
            totalChapters = 1,
            source = BookSource(
                bookId = 42L,
                localFileUri = "/sandbox/preloaded.txt",
                fileSize = 1024L,
                format = "txt",
                charset = "UTF-8"
            )
        )
        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = 42L,
                initialBook = initialBook,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                ioDispatcher = SuspendedDispatcher
            )
        }

        val state = viewModel.uiState.value.loadState
        assertTrue(state is BookDetailLoadState.Ready)
        val ready = state as BookDetailLoadState.Ready
        assertEquals(42L, ready.book.id)
        assertEquals("预置书籍", ready.book.title)
        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
    }

    @Test
    fun initialSeriesBooks_resolvedSynchronouslyWhenSnapshotProvided() {
        val vol1 = Book(
            id = 101L,
            title = "银河 1",
            series = "银河",
            seriesPosition = 1f,
            totalChapters = 3,
            source = BookSource(
                bookId = 101L,
                localFileUri = "/sandbox/g1.epub",
                fileSize = 1024L,
                format = "epub",
                charset = "UTF-8"
            )
        )
        val vol2 = Book(
            id = 102L,
            title = "银河 2",
            series = "银河",
            seriesPosition = 2f,
            totalChapters = 3,
            source = BookSource(
                bookId = 102L,
                localFileUri = "/sandbox/g2.epub",
                fileSize = 1024L,
                format = "epub",
                charset = "UTF-8"
            )
        )
        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = vol2.id,
                initialBook = vol2,
                initialAllBooks = listOf(vol2, vol1),
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                bookshelfSettingsStore = bookshelfSettingsStore,
                ioDispatcher = SuspendedDispatcher
            )
        }

        assertEquals(listOf(101L, 102L), viewModel.seriesBooks.value.map { it.id })
    }

    @Test
    fun loadData_whenBookExists_transitionsToReadyState() {
        val bookId = seedBook(title = "银河铁道之夜", totalChapters = 3)
        runBlocking(Dispatchers.IO) {
            database.bookDao().upsertProgress(
                ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = 1,
                    resumeCharOffset = 50,
                    resumeProgressPercent = 0.33f
                )
            )
            annotationRepository.insertBookmarks(
                listOf(
                    Bookmark(
                        bookId = bookId,
                        chapterIndex = 0,
                        charOffset = 10,
                        title = "书签1"
                    )
                )
            )
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )
        }

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(bookId, ready.book.id)
        assertEquals("银河铁道之夜", ready.book.title)
        assertEquals(3, ready.chapters.size)
        assertEquals(3, ready.totalChapters)
        assertEquals(1, ready.bookmarkCount)
        assertNotNull(ready.progress)
        assertEquals(1, ready.progress?.resumeChapterIndex)
        assertTrue(ready.metadataItems.isNotEmpty())
        assertTrue(ready.fileItems.isNotEmpty())
    }

    @Test
    fun loadData_whenBookNotFound_transitionsToErrorState() {
        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = 999999L,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )
        }

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Error }

        val error = viewModel.uiState.value.loadState as BookDetailLoadState.Error
        assertEquals("Book not found", error.message)
    }

    @Test
    fun loadData_whenServiceThrowsException_transitionsToErrorState() {
        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = 1L,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                ensureMetadata = { throw IllegalStateException("IO read failure") }
            )
        }

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Error }

        val error = viewModel.uiState.value.loadState as BookDetailLoadState.Error
        assertEquals("IO read failure", error.message)
    }

    @Test
    fun toggleDescriptionExpanded_togglesUiState() {
        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = 1L,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )
        }

        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
        viewModel.toggleDescriptionExpanded()
        assertTrue(viewModel.uiState.value.isDescriptionExpanded)
        viewModel.toggleDescriptionExpanded()
        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
    }

    @Test
    fun resetProgress_resetsReadingProgressInReadyState() {
        val bookId = seedBook(title = "进度测试书")
        runBlocking(Dispatchers.IO) {
            database.bookDao().upsertProgress(
                ReadingProgressEntity(
                    bookId = bookId,
                    resumeChapterIndex = 2,
                    resumeCharOffset = 100,
                    resumeProgressPercent = 0.66f,
                    readChapterIndex = 2,
                    readProgressPercent = 0.66f
                )
            )
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )
        }

        pumpUntil { viewModel.uiState.value.loadState is BookDetailLoadState.Ready }

        val readyBefore = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(2, readyBefore.progress?.resumeChapterIndex)

        viewModel.resetProgress()

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.progress?.readProgressPercent == 0f && state.progress.resumeChapterIndex == 0
        }

        val readyAfter = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(0, readyAfter.progress?.resumeChapterIndex)
        assertEquals(0f, readyAfter.progress?.readProgressPercent ?: 1f, 0.001f)
    }

    @Test
    fun loadData_populatesReadingSessionsCategoriesAndWordCountFallback() {
        val bookId = seedBook(title = "会话与分类测试", totalChapters = 3)
        val categoryRepository = CategoryRepository(application)
        runBlocking(Dispatchers.IO) {
            database.readingHistoryDao().upsertHistories(
                listOf(
                    ReadingHistoryEntity(
                        bookId = bookId,
                        startedAt = 1_000L,
                        endedAt = 61_000L,
                        startChapterIndex = 0,
                        endChapterIndex = 1
                    ),
                    ReadingHistoryEntity(
                        bookId = bookId,
                        startedAt = 100_000L,
                        endedAt = 220_000L,
                        startChapterIndex = 1,
                        endChapterIndex = 2
                    )
                )
            )
            val cat = categoryRepository.getOrCreateCategory("科幻")
            categoryRepository.addBookToCategory(bookId, cat.id)
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                categoryRepository = categoryRepository
            )
        }

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state != null && state.readingSessionCount == 2 && state.bookCategories.isNotEmpty()
        }

        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(180_000L, ready.totalReadingDurationMs)
        assertEquals(2, ready.readingSessionCount)
        assertEquals(listOf("科幻"), ready.bookCategories.map { it.name })
        // 3 chapters * 500 charCount = 1500 words fallback when book.wordCount == 0
        val wordCountItem = ready.fileItems.firstOrNull { it.labelRes == R.string.book_detail_word_count }
        assertNotNull(wordCountItem)
        assertEquals("1500", wordCountItem?.value)
        assertEquals(R.string.book_detail_word_count_unit_k, wordCountItem?.valueRes)
        assertEquals(listOf(1.5), wordCountItem?.valueArgs)
        assertTrue(ready.fileItems.none { it.value.contains("/sandbox/") })
    }

    @Test
    fun categoryAndBookmarkActions_updateUiStateReactively() {
        val bookId = seedBook(title = "交互状态同步书")
        val categoryRepository = CategoryRepository(application)
        runBlocking(Dispatchers.IO) {
            annotationRepository.insertBookmarks(
                listOf(
                    Bookmark(bookId = bookId, chapterIndex = 0, charOffset = 10, title = "书签A"),
                    Bookmark(bookId = bookId, chapterIndex = 1, charOffset = 20, title = "书签B")
                )
            )
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                categoryRepository = categoryRepository
            )
        }

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state != null && state.bookmarks.size == 2
        }

        viewModel.createAndAssignCategory("经典文学")
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.bookCategories?.any { it.name == "经典文学" } == true
        }

        val firstBookmarkId = (viewModel.uiState.value.loadState as BookDetailLoadState.Ready).bookmarks.first().id
        viewModel.deleteBookmark(firstBookmarkId)
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.bookmarks?.size == 1
        }

        viewModel.toggleBookmarksExpanded()
        assertTrue(viewModel.uiState.value.isBookmarksExpanded)
    }

    @Test
    fun fileItems_displaysImportSourceAndCloudRemotePath() {
        val gdriveBook = Book(
            id = 101L,
            title = "雪国",
            totalChapters = 3,
            source = BookSource(
                bookId = 101L,
                originType = BookSourceOrigin.GOOGLE_DRIVE,
                originUri = "gdrive://file-12345",
                originDisplayPath = "My Drive/轻小说/雪国.epub",
                localFileUri = "/sandbox/yukiguni.epub",
                fileSize = 2048L,
                format = "epub",
                charset = "UTF-8"
            )
        )
        val gdriveVm = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = 101L,
                initialBook = gdriveBook,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                ioDispatcher = SuspendedDispatcher
            )
        }
        val gdriveReady = gdriveVm.uiState.value.loadState as BookDetailLoadState.Ready
        val sourceItem = gdriveReady.fileItems.firstOrNull { it.labelRes == R.string.book_detail_import_source }
        val remotePathItem = gdriveReady.fileItems.firstOrNull { it.labelRes == R.string.book_detail_remote_path }
        assertNotNull(sourceItem)
        assertEquals(R.string.book_detail_import_source_google_drive, sourceItem?.valueRes)
        assertNotNull(remotePathItem)
        assertEquals("My Drive/轻小说", remotePathItem?.value)
        assertTrue(gdriveReady.fileItems.none { it.labelRes == R.string.book_detail_source_folder })
    }

    @Test
    fun readyState_galleryIllustrationsDeduplicatesFirstChapterCover() {
        val illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/cover.jpg", chapterIndex = 0, chapterTitle = "封面", blockIndex = 0),
            BookIllustration(path = "OEBPS/Images/scene1.jpg", chapterIndex = 1, chapterTitle = "第一章", width = 1200, height = 800, blockIndex = 0)
        )
        val coverBook = Book(
            id = 201L,
            title = "带封面插画书",
            totalChapters = 2,
            coverPath = "covers/201.jpg",
            source = BookSource(
                bookId = 201L,
                localFileUri = "/sandbox/illustrated.epub",
                fileSize = 2048L,
                format = "epub",
                charset = "UTF-8"
            ),
            illustrationsJson = Json.encodeToString(illustrations)
        )
        val chapters = listOf(
            Chapter(bookId = 201L, index = 0, title = "封面", startByteOffset = 0L, byteLength = 100L, resourcePath = "text/cover.xhtml"),
            Chapter(bookId = 201L, index = 1, title = "第一章", startByteOffset = 100L, byteLength = 1000L, resourcePath = "text/ch1.xhtml")
        )

        val ready = BookDetailLoadState.Ready(
            book = coverBook,
            chapters = chapters
        )

        assertTrue(ready.isFirstChapterCover)
        assertEquals(1, ready.galleryIllustrations.size)
        assertEquals("OEBPS/Images/scene1.jpg", ready.galleryIllustrations.first().path)
    }

    @Test
    fun resolveSeriesBooks_sortsBySeriesPositionAppliesAliasesAndFiltersRemovedSiblings() {
        val vol3 = Book(
            id = 3L,
            title = "物语 3",
            series = "Monogatari",
            seriesPosition = 3f,
            totalChapters = 5,
            source = BookSource(bookId = 3L, localFileUri = "/sandbox/3.epub", fileSize = 100L, format = "epub")
        )
        val vol1 = Book(
            id = 1L,
            title = "物语 1",
            series = "物语系列",
            seriesPosition = 1f,
            totalChapters = 5,
            source = BookSource(bookId = 1L, localFileUri = "/sandbox/1.epub", fileSize = 100L, format = "epub")
        )
        val volRemoved = Book(
            id = 2L,
            shelfState = ShelfState.ARCHIVED,
            shelfStateUpdatedAt = 12345L,
            title = "物语 2（已移除）",
            series = "物语系列",
            seriesPosition = 2f,
            totalChapters = 5,
            source = null
        )
        val unrelated = Book(
            id = 9L,
            title = "其他书",
            series = "其他系列",
            seriesPosition = 1f,
            totalChapters = 5,
            source = BookSource(bookId = 9L, localFileUri = "/sandbox/9.epub", fileSize = 100L, format = "epub")
        )
        val aliasIndex = GroupAliasIndex.build(
            rules = listOf(
                GroupAliasRule(
                    id = "r1",
                    scope = GroupAliasScope.Series,
                    canonicalName = "物语系列",
                    aliases = listOf("Monogatari")
                )
            )
        )

        val resolved = resolveSeriesBooks(
            currentBook = vol3,
            allBooks = listOf(vol3, unrelated, volRemoved, vol1),
            aliasIndex = aliasIndex
        )

        assertEquals(listOf(1L, 3L), resolved.map { it.id })
    }

    @Test
    fun selectBook_switchesActiveVolumeInPlaceAndResetsExpandedFlags() {
        val vol2Id = seedBook(title = "星辰卷 2", totalChapters = 4, series = "星辰系列", seriesPosition = 2f)
        val vol1Id = seedBook(title = "星辰卷 1", totalChapters = 2, series = "星辰系列", seriesPosition = 1f)
        runBlocking(Dispatchers.IO) {
            annotationRepository.insertBookmarks(
                listOf(Bookmark(bookId = vol2Id, chapterIndex = 1, charOffset = 12, title = "卷二书签"))
            )
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = vol1Id,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )
        }

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol1Id && state.chapters.size == 2
        }

        viewModel.toggleDescriptionExpanded()
        viewModel.toggleBookmarksExpanded()
        assertTrue(viewModel.uiState.value.isDescriptionExpanded)
        assertTrue(viewModel.uiState.value.isBookmarksExpanded)

        viewModel.selectBook(vol2Id)

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol2Id && state.chapters.size == 4 && state.bookmarkCount == 1
        }

        val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(vol2Id, viewModel.activeBookId)
        assertEquals("星辰卷 2", ready.book.title)
        assertEquals(4, ready.chapters.size)
        assertEquals(1, ready.bookmarkCount)
        assertFalse(viewModel.uiState.value.isDescriptionExpanded)
        assertFalse(viewModel.uiState.value.isBookmarksExpanded)
    }

    @Test
    fun seriesBooks_locksSessionScopeWhenSwipingIntoBookWithSeries() {
        val dirNoSeriesId = seedBook(
            title = "合集 01",
            sourceDisplayPath = "/Books/Anthology/01.epub",
            createdAt = 100L
        )
        val dirWithSeriesId = seedBook(
            title = "合集 02",
            series = "外部系列",
            seriesPosition = 1f,
            sourceDisplayPath = "/Books/Anthology/02.epub",
            createdAt = 200L
        )
        seedBook(
            title = "外部系列 02",
            series = "外部系列",
            seriesPosition = 2f,
            sourceDisplayPath = "/Books/Other/02.epub",
            createdAt = 300L
        )
        runBlocking(Dispatchers.IO) {
            bookshelfSettingsStore.updateSettings(
                BookshelfSettings(
                    groupBy = BookshelfGroupBy.Directory,
                    sortBy = BookshelfSortBy.DateAdded,
                    sortOrder = BookshelfSortOrder.Ascending
                )
            )
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = dirNoSeriesId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                categoryRepository = categoryRepository,
                bookshelfSettingsStore = bookshelfSettingsStore
            )
        }

        val collector = CoroutineScope(Dispatchers.Default).launch {
            viewModel.seriesBooks.collect {}
        }
        try {
            pumpUntil { viewModel.seriesBooks.value.size == 2 }
            assertEquals(listOf(dirNoSeriesId, dirWithSeriesId), viewModel.seriesBooks.value.map { it.id })

            viewModel.selectBook(dirWithSeriesId)
            pumpUntil {
                val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
                state?.book?.id == dirWithSeriesId
            }

            assertEquals(listOf(dirNoSeriesId, dirWithSeriesId), viewModel.seriesBooks.value.map { it.id })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun seriesBooks_resolvesRememberedCategoryViewAndFiltersByCategory() {
        val inCat1 = seedBook(title = "甲卷", author = "同作者", createdAt = 300L)
        val inCat2 = seedBook(title = "乙卷", author = "同作者", createdAt = 200L)
        val outCat = seedBook(title = "丙卷", author = "同作者", createdAt = 100L)
        val categoryId = runBlocking(Dispatchers.IO) {
            val category = categoryRepository.createCategory("我的书单")
            categoryRepository.addBookToCategory(inCat1, category.id)
            categoryRepository.addBookToCategory(inCat2, category.id)
            category.id
        }
        val categoryKey = BookshelfCategory.Custom(categoryId, "我的书单").key
        runBlocking(Dispatchers.IO) {
            bookshelfSettingsStore.updateSettings(
                BookshelfSettings(
                    groupBy = BookshelfGroupBy.None,
                    rememberCategoryView = true,
                    categoryViewConfigs = mapOf(
                        categoryKey to BookshelfCategoryViewConfig(
                            groupBy = BookshelfGroupBy.Author,
                            sortBy = BookshelfSortBy.DateAdded,
                            sortOrder = BookshelfSortOrder.Descending
                        )
                    )
                )
            )
        }

        val viewModel = trackViewModel {
            BookDetailViewModel(
                application = application,
                bookId = inCat1,
                bookshelfCategoryKey = categoryKey,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                categoryRepository = categoryRepository,
                bookshelfSettingsStore = bookshelfSettingsStore
            )
        }

        val collector = CoroutineScope(Dispatchers.Default).launch {
            viewModel.seriesBooks.collect {}
        }
        try {
            pumpUntil { viewModel.seriesBooks.value.size == 2 }
            val resolved = viewModel.seriesBooks.value
            assertEquals(listOf(inCat1, inCat2), resolved.map { it.id })
            assertFalse(resolved.any { it.id == outCat })
        } finally {
            collector.cancel()
        }
    }
}
