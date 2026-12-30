package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookImportOrigin
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.extractOriginalDirectoryName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookshelfTest {

    @Test
    fun builtInCategories_haveCorrectKeys() {
        assertEquals("all", BookshelfCategory.All.key)

        assertEquals(
            listOf(BookshelfCategory.All),
            BookshelfCategory.BUILT_IN
        )
    }

    @Test
    fun customCategory_usesStableIdKey() {
        val category = BookshelfCategory.Custom(id = 42L, name = "科幻小说")
        assertEquals(42L, category.id)
        assertEquals("科幻小说", category.name)
        assertEquals("custom:42", category.key)
    }

    @Test
    fun defaultSettings_haveExpectedDefaults() {
        val defaultSettings = BookshelfSettings()
        assertEquals(BookshelfViewMode.Grid, defaultSettings.viewMode)
        assertEquals(BookshelfListDensity.Standard, defaultSettings.listDensity)
        assertEquals(BookshelfListStyle.Card, defaultSettings.listStyle)
        assertEquals(BookshelfGroupBy.None, defaultSettings.groupBy)
        assertEquals(BookshelfGridTitleDisplay.SingleLine, defaultSettings.gridTitleDisplay)
        assertTrue(defaultSettings.directReading)
        assertTrue(defaultSettings.resumeReaderOnLaunch)
        assertEquals(null, defaultSettings.startupCategoryKey)
        assertFalse(defaultSettings.skeuomorphicCover)
        assertEquals(BookshelfGridProgressStyle.Ring, defaultSettings.gridProgressStyle)
        assertEquals(BookshelfListProgressStyle.LinearBar, defaultSettings.listProgressStyle)
        assertFalse(defaultSettings.showImportOriginBadge)
        assertEquals(0, defaultSettings.gridColumns)
        assertEquals(BookshelfSortBy.DateAdded, defaultSettings.sortBy)
        assertEquals(BookshelfSortOrder.Descending, defaultSettings.sortOrder)
        assertTrue(defaultSettings.showCategoryBar)
        assertFalse(defaultSettings.showCategoryCount)
        assertFalse(defaultSettings.rememberCategoryView)
        assertTrue(defaultSettings.categoryViewConfigs.isEmpty())
        assertFalse(defaultSettings.hasCustomPreferences())
    }

    @Test
    fun hasCustomPreferences_andWithDefaultPreferences_coverNewSettings() {
        val customized = BookshelfSettings(
            listDensity = BookshelfListDensity.Compact,
            listStyle = BookshelfListStyle.Flat,
            gridProgressStyle = BookshelfGridProgressStyle.BottomBar,
            listProgressStyle = BookshelfListProgressStyle.Badge,
            showCategoryBar = false,
            startupCategoryKey = BookshelfCategory.All.key,
            categoryViewConfigs = mapOf(
                BookshelfCategory.All.key to BookshelfCategoryViewConfig(viewMode = BookshelfViewMode.List)
            ),
        )
        assertTrue(customized.hasCustomPreferences())

        val reset = customized.withDefaultPreferences()
        assertFalse(reset.hasCustomPreferences())
        assertEquals(BookshelfListDensity.Standard, reset.listDensity)
        assertEquals(BookshelfListStyle.Card, reset.listStyle)
        assertEquals(BookshelfGridProgressStyle.Ring, reset.gridProgressStyle)
        assertEquals(BookshelfListProgressStyle.LinearBar, reset.listProgressStyle)
        assertTrue(reset.showCategoryBar)
        assertEquals(null, reset.startupCategoryKey)
        assertEquals(1, reset.categoryViewConfigs.size)
    }

    @Test
    fun resolveForCategory_appliesOverrideOnlyWhenPerCategoryMemoryEnabled() {
        val customCat = BookshelfCategory.Custom(id = 7L, name = "轻小说")
        val otherCat = BookshelfCategory.Custom(id = 9L, name = "技术")
        val override = BookshelfCategoryViewConfig(
            viewMode = BookshelfViewMode.List,
            groupBy = BookshelfGroupBy.Series,
            sortBy = BookshelfSortBy.Title,
            sortOrder = BookshelfSortOrder.Ascending
        )
        val disabled = BookshelfSettings(
            rememberCategoryView = false,
            categoryViewConfigs = mapOf(customCat.key to override)
        )
        assertEquals(BookshelfViewMode.Grid, disabled.resolveForCategory(customCat).viewMode)
        assertEquals(BookshelfGroupBy.None, disabled.resolveForCategory(customCat).groupBy)

        val enabled = disabled.copy(rememberCategoryView = true)
        val resolvedCustom = enabled.resolveForCategory(customCat)
        assertEquals(BookshelfViewMode.List, resolvedCustom.viewMode)
        assertEquals(BookshelfGroupBy.Series, resolvedCustom.groupBy)
        assertEquals(BookshelfSortBy.Title, resolvedCustom.sortBy)
        assertEquals(BookshelfSortOrder.Ascending, resolvedCustom.sortOrder)

        val resolvedOther = enabled.resolveForCategory(otherCat)
        assertEquals(BookshelfViewMode.Grid, resolvedOther.viewMode)
        assertEquals(BookshelfGroupBy.None, resolvedOther.groupBy)
    }

    @Test
    fun extractOriginalDirectoryName_resolvesCorrectDirectoryOrNull() {
        fun sourceBook(title: String, sourceUri: String?, fileUri: String) = Book(
            title = title,
            totalChapters = 1,
            source = BookSource(
                originType = BookSourceOrigin.inferFromUri(sourceUri),
                originUri = sourceUri,
                localFileUri = fileUri.takeIf { it.isNotEmpty() },
                fileSize = 100,
                charset = "UTF-8"
            )
        )

        val treeBook = sourceBook(
            title = "Tree Book",
            sourceUri = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FNovel%2FVol1%2Fbook.epub",
            fileUri = "file:///data/user/0/com.dollchestra.aperire/files/books/uuid.epub"
        )
        assertEquals("Vol1", treeBook.extractOriginalDirectoryName())

        val downloadBook = sourceBook(
            title = "Download Book",
            sourceUri = "content://com.android.externalstorage.documents/document/primary%3ADownload%2Fbook.epub",
            fileUri = ""
        )
        assertEquals("Download", downloadBook.extractOriginalDirectoryName())

        val fileBook = sourceBook(
            title = "File Book",
            sourceUri = null,
            fileUri = "file:///storage/emulated/0/Books/MyLibrary/book.epub"
        )
        assertEquals("MyLibrary", fileBook.extractOriginalDirectoryName())

        val rootBook = sourceBook(
            title = "Root Book",
            sourceUri = "primary%3Abook.epub",
            fileUri = ""
        )
        assertEquals(null, rootBook.extractOriginalDirectoryName())

        val cjkTreeBook = sourceBook(
            title = "CJK Book",
            sourceUri = "content://com.android.externalstorage.documents/tree/primary%3A%E7%94%B5%E5%AD%90%E4%B9%A6/document/primary%3A%E7%94%B5%E5%AD%90%E4%B9%A6%2F%E8%BD%BB%E5%B0%8F%E8%AF%B4%20%282026%29%2Fbook.epub",
            fileUri = ""
        )
        assertEquals("轻小说 (2026)", cjkTreeBook.extractOriginalDirectoryName())

        val japaneseSpecialBook = sourceBook(
            title = "JP Special Book",
            sourceUri = "content://com.android.externalstorage.documents/document/primary%3A%E6%9C%AC%2FRe%3A%E3%82%BC%E3%83%AD%2BC%2B%2B%2Fvol1.epub",
            fileUri = ""
        )
        assertEquals("Re:ゼロ+C++", japaneseSpecialBook.extractOriginalDirectoryName())

        val rawDownloadsBook = sourceBook(
            title = "Raw Download Book",
            sourceUri = "content://com.android.providers.downloads.documents/document/raw%3A%2Fstorage%2Femulated%2F0%2FDownload%2F%E7%A7%91%E5%B9%BB%2Fbook.epub",
            fileUri = ""
        )
        assertEquals("科幻", rawDownloadsBook.extractOriginalDirectoryName())

        val fileColonAndPercentBook = sourceBook(
            title = "Colon Percent Book",
            sourceUri = null,
            fileUri = "file:///storage/emulated/0/document/Re:Zero 100%/book.epub"
        )
        assertEquals("Re:Zero 100%", fileColonAndPercentBook.extractOriginalDirectoryName())

        val fileDocumentFolderBook = sourceBook(
            title = "Document Folder Book",
            sourceUri = null,
            fileUri = "file:///storage/emulated/0/document/book.epub"
        )
        assertEquals("document", fileDocumentFolderBook.extractOriginalDirectoryName())
    }

    @Test
    fun sortByEnum_hasCorrectOrder() {
        val entries = BookshelfSortBy.entries
        assertEquals(10, entries.size)
        assertEquals(BookshelfSortBy.Title, entries[0])
        assertEquals(BookshelfSortBy.FileName, entries[1])
        assertEquals(BookshelfSortBy.Author, entries[2])
        assertEquals(BookshelfSortBy.Series, entries[3])
        assertEquals(BookshelfSortBy.DateAdded, entries[4])
        assertEquals(BookshelfSortBy.PublishDate, entries[5])
        assertEquals(BookshelfSortBy.LastRead, entries[6])
        assertEquals(BookshelfSortBy.ReadingProgress, entries[7])
        assertEquals(BookshelfSortBy.WordCount, entries[8])
        assertEquals(BookshelfSortBy.FileSize, entries[9])
    }

    @Test
    fun sortByAndOrder_correctlySortsBookList() {
        val book1 = Book(
            id = 1,
            title = "B-Book",
            author = "Author Z",
            series = "Series 2",
            totalChapters = 10,
            createdAt = 1000L,
            lastReadAt = 3000L
        )
        val book2 = Book(
            id = 2,
            title = "A-Book",
            author = "Author A",
            series = "Series 1",
            totalChapters = 20,
            createdAt = 2000L,
            lastReadAt = 1000L
        )
        val book3 = Book(
            id = 3,
            title = "C-Book",
            author = "Author M",
            series = null,
            totalChapters = 30,
            createdAt = 3000L,
            lastReadAt = 2000L
        )
        val list = listOf(book1, book2, book3)

        fun sorted(sortBy: BookshelfSortBy, order: BookshelfSortOrder) =
            list.sortedWith(bookshelfBookComparator(sortBy, order, indexLocale = BookshelfIndexLocale.Pinyin))

        assertEquals(listOf(book2, book1, book3), sorted(BookshelfSortBy.Title, BookshelfSortOrder.Ascending))
        assertEquals(listOf(book3, book1, book2), sorted(BookshelfSortBy.Title, BookshelfSortOrder.Descending))
        assertEquals(listOf(book3, book2, book1), sorted(BookshelfSortBy.DateAdded, BookshelfSortOrder.Descending))
        assertEquals(listOf(book2, book3, book1), sorted(BookshelfSortBy.Author, BookshelfSortOrder.Ascending))
        // 系列升序时空系列（book3）稳定破平到末尾
        assertEquals(listOf(book2, book1, book3), sorted(BookshelfSortBy.Series, BookshelfSortOrder.Ascending))
        assertEquals(listOf(book1, book3, book2), sorted(BookshelfSortBy.LastRead, BookshelfSortOrder.Descending))
        assertEquals(listOf(book2, book3, book1), sorted(BookshelfSortBy.LastRead, BookshelfSortOrder.Ascending))

        val progressMap = mapOf(1L to 0.25f, 2L to 0.90f, 3L to 0.50f)
        val byProgressDesc = list.sortedWith(
            bookshelfBookComparator(
                sortBy = BookshelfSortBy.ReadingProgress,
                sortOrder = BookshelfSortOrder.Descending,
                indexLocale = BookshelfIndexLocale.Pinyin,
                readingProgressByBookId = progressMap,
            )
        )
        assertEquals(listOf(book2, book3, book1), byProgressDesc)
        val byProgressAsc = list.sortedWith(
            bookshelfBookComparator(
                sortBy = BookshelfSortBy.ReadingProgress,
                sortOrder = BookshelfSortOrder.Ascending,
                indexLocale = BookshelfIndexLocale.Pinyin,
                readingProgressByBookId = progressMap,
            )
        )
        assertEquals(listOf(book1, book3, book2), byProgressAsc)
    }

    @Test
    fun buildBookshelfDisplayItems_keepsSoloBookGroupsInUnifiedGroupSort() {
        val multi1 = Book(id = 1L, title = "Series A 1", author = "Author Multi", totalChapters = 10, lastReadAt = 2000L)
        val multi2 = Book(id = 2L, title = "Series A 2", author = "Author Multi", totalChapters = 10, lastReadAt = 1000L)
        val solo = Book(id = 3L, title = "Solo Work", author = "Author Solo", totalChapters = 10, lastReadAt = 5000L)
        val otherMulti1 = Book(id = 4L, title = "Other 1", author = "Author High", totalChapters = 10, lastReadAt = 4000L)
        val otherMulti2 = Book(id = 5L, title = "Other 2", author = "Author High", totalChapters = 10, lastReadAt = 3000L)
        val noAuthor = Book(id = 6L, title = "Anonymous", author = null, totalChapters = 10, lastReadAt = 6000L)
        val books = listOf(multi1, multi2, solo, otherMulti1, otherMulti2, noAuthor)
        val progressMap = mapOf(1L to 0.2f, 2L to 0.4f, 3L to 0.9f, 4L to 0.8f, 5L to 0.6f, 6L to 1.0f)

        val items = buildBookshelfDisplayItems(
            books = books,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                sortBy = BookshelfSortBy.ReadingProgress,
                sortOrder = BookshelfSortOrder.Descending,
            ),
            readingProgressByBookId = progressMap,
        )
        val groupItems = items.filterIsInstance<BookshelfDisplayItem.Group>()
        val singleItems = items.filterIsInstance<BookshelfDisplayItem.SingleBook>()
        assertEquals(listOf("Author Solo", "Author High", "Author Multi"), groupItems.map { it.group.name })
        assertEquals(listOf(noAuthor.id), singleItems.map { it.book.id })
    }

    @Test
    fun matchesBookshelfQuery_matchesTitleAuthorSeriesDirectoryAndMultiTerms() {
        val book = Book(
            id = 1L,
            title = "三体 II：黑暗森林",
            originalTitle = "The Dark Forest",
            subtitle = "地球往事三部曲",
            author = "刘慈欣",
            series = "地球往事",
            totalChapters = 10,
            source = BookSource(
                bookId = 1L,
                originType = BookSourceOrigin.LOCAL_SAF,
                originUri = "content://com.android.externalstorage.documents/document/primary%3ABooks%2FSciFi%2Fsanti_02.epub",
                originalFileName = "santi_02.epub",
                fileSize = 100,
                charset = "UTF-8"
            )
        )

        assertTrue(book.matchesBookshelfQuery(""))
        assertTrue(book.matchesBookshelfQuery("   "))
        assertTrue(book.matchesBookshelfQuery("黑暗森林"))
        assertTrue(book.matchesBookshelfQuery("刘慈欣"))
        assertTrue(book.matchesBookshelfQuery("地球往事"))
        assertTrue(book.matchesBookshelfQuery("dark forest"))
        assertTrue(book.matchesBookshelfQuery("santi_02"))
        assertTrue(book.matchesBookshelfQuery("scifi"))
        assertTrue(book.matchesBookshelfQuery("刘慈欣   黑暗森林"))
        assertTrue(book.matchesBookshelfQuery("地球往事 scifi"))
        assertFalse(book.matchesBookshelfQuery("刘慈欣 流浪地球"))
        assertFalse(book.matchesBookshelfQuery("东野圭吾"))
    }

    @Test
    fun matchesBookshelfQuery_coversExtendedMetadataAndNfkcNormalization() {
        val book = Book(
            id = 10L,
            title = "Re：从零开始的异世界生活 01",
            author = "长月达平",
            translator = "黄薇嫔",
            illustrator = "大冢真一郎",
            publisher = "角川文库",
            subjects = "轻小说, 奇幻",
            isbn = "978-7-5356-0000-1",
            totalChapters = 10,
            source = BookSource(
                bookId = 10L,
                format = BookFormat.EPUB.extension,
                originalFileName = "rezero_01.epub",
                fileSize = 100,
                charset = "UTF-8"
            )
        )

        assertTrue(book.matchesBookshelfQuery("大冢真一郎"))
        assertTrue(book.matchesBookshelfQuery("黄薇嫔"))
        assertTrue(book.matchesBookshelfQuery("角川"))
        assertTrue(book.matchesBookshelfQuery("奇幻"))
        assertTrue(book.matchesBookshelfQuery("978-7-5356"))
        assertTrue(book.matchesBookshelfQuery("EPUB"))
        // 全角空格、全角字母数字与全角冒号经 NFKC 归一化后仍可命中
        assertTrue(book.matchesBookshelfQuery("Ｒｅ:从零\u3000０１"))
    }

    @Test
    fun bookshelfSearchScore_ranksTitleMatchesAboveAuthorAndMetadataMatches() {
        val exactTitle = Book(id = 1L, title = "三体", totalChapters = 1)
        val prefixTitle = Book(id = 2L, title = "三体 II：黑暗森林", totalChapters = 1)
        val containsTitle = Book(id = 3L, title = "走进三体世界", totalChapters = 1)
        val seriesOnly = Book(id = 4L, title = "球状闪电", series = "三体前传", totalChapters = 1)
        val fileOnly = Book(
            id = 5L,
            title = "未命名",
            totalChapters = 1,
            source = BookSource(bookId = 5L, originalFileName = "三体合集.epub", fileSize = 100)
        )

        val scores = listOf(exactTitle, prefixTitle, containsTitle, seriesOnly, fileOnly)
            .map { it.bookshelfSearchScore("三体") }

        assertTrue(scores[0] > scores[1])
        assertTrue(scores[1] > scores[2])
        assertTrue(scores[2] > scores[3])
        assertTrue(scores[3] > scores[4])
        assertTrue(scores[4] > 0)
    }

    @Test
    fun matchesSearchFilter_filtersByReadingStatusFormatAndOrigin() {
        val unreadLocalTxt = Book(
            id = 1L,
            title = "Unread Local",
            totalChapters = 5,
            source = BookSource(
                bookId = 1L,
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                localFileUri = "/local/a.txt",
                fileSize = 100,
                format = BookFormat.TXT.extension,
                charset = "UTF-8"
            )
        )
        val readingCloudEpub = Book(
            id = 2L,
            title = "Reading Cloud",
            totalChapters = 10,
            source = BookSource(
                bookId = 2L,
                originType = BookSourceOrigin.WEBDAV,
                originUri = "webdav://books/b.epub",
                localFileUri = "/local/b.epub",
                fileSize = 200,
                format = BookFormat.EPUB.extension,
                charset = "UTF-8"
            )
        )
        val finishedLocalEpub = Book(
            id = 3L,
            title = "Finished Local",
            totalChapters = 10,
            source = BookSource(
                bookId = 3L,
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                localFileUri = "/local/c.epub",
                fileSize = 300,
                format = BookFormat.EPUB.extension,
                charset = "UTF-8"
            )
        )
        val readingProgress = ReadingProgress(
            bookId = 2L,
            resumeChapterIndex = 2,
            resumeCharOffset = 50,
            resumeProgressPercent = 0.25f,
            readProgressPercent = 0.25f
        )
        val finishedProgress = ReadingProgress(
            bookId = 3L,
            resumeChapterIndex = 9,
            resumeCharOffset = 0,
            resumeProgressPercent = 1f,
            readProgressPercent = COMPLETED_PROGRESS_THRESHOLD
        )

        val unreadFilter = BookshelfSearchFilter(readingStatus = BookshelfReadingStatusFilter.Unread)
        assertTrue(unreadLocalTxt.matchesSearchFilter(unreadFilter, null))
        assertFalse(readingCloudEpub.matchesSearchFilter(unreadFilter, readingProgress))
        assertFalse(finishedLocalEpub.matchesSearchFilter(unreadFilter, finishedProgress))

        val readingFilter = BookshelfSearchFilter(readingStatus = BookshelfReadingStatusFilter.Reading)
        assertFalse(unreadLocalTxt.matchesSearchFilter(readingFilter, null))
        assertTrue(readingCloudEpub.matchesSearchFilter(readingFilter, readingProgress))
        assertFalse(finishedLocalEpub.matchesSearchFilter(readingFilter, finishedProgress))

        val finishedFilter = BookshelfSearchFilter(readingStatus = BookshelfReadingStatusFilter.Finished)
        assertTrue(finishedLocalEpub.matchesSearchFilter(finishedFilter, finishedProgress))
        assertFalse(readingCloudEpub.matchesSearchFilter(finishedFilter, readingProgress))

        val webDavEpubFilter = BookshelfSearchFilter(
            format = BookFormat.EPUB,
            origin = BookImportOrigin.WebDAV
        )
        assertTrue(readingCloudEpub.matchesSearchFilter(webDavEpubFilter, readingProgress))
        assertFalse(finishedLocalEpub.matchesSearchFilter(webDavEpubFilter, finishedProgress))
        assertFalse(unreadLocalTxt.matchesSearchFilter(webDavEpubFilter, null))

        val driveFilter = BookshelfSearchFilter(origin = BookImportOrigin.GoogleDrive)
        assertFalse(readingCloudEpub.matchesSearchFilter(driveFilter, readingProgress))
        assertTrue(
            readingCloudEpub.copy(
                source = readingCloudEpub.source?.copy(
                    originType = BookSourceOrigin.GOOGLE_DRIVE,
                    originUri = "gdrive://file-123"
                )
            ).matchesSearchFilter(driveFilter, readingProgress)
        )

        val onlineStreamBook = Book(
            id = 4L,
            title = "Online Novel",
            totalChapters = 20,
            source = BookSource(
                bookId = 4L,
                originType = BookSourceOrigin.ONLINE_PLUGIN,
                originUri = "ext://demo/work/42",
                localFileUri = null,
                originalFileName = "Online Novel.epub",
                format = BookFormat.EPUB.extension,
                charset = "UTF-8"
            )
        )
        assertEquals(null, onlineStreamBook.resolveFileFormat())
        assertTrue(onlineStreamBook.matchesSearchFilter(BookshelfSearchFilter(origin = BookImportOrigin.OnlinePlugin), null))
        assertFalse(onlineStreamBook.matchesSearchFilter(BookshelfSearchFilter(origin = BookImportOrigin.WebDAV), null))
        assertFalse(onlineStreamBook.matchesSearchFilter(BookshelfSearchFilter(format = BookFormat.EPUB), null))
        assertFalse(onlineStreamBook.matchesBookshelfQuery("epub"))
        assertEquals(
            BookFormat.EPUB,
            onlineStreamBook.copy(
                source = onlineStreamBook.source?.copy(localFileUri = "/local/online.epub")
            ).resolveFileFormat()
        )
    }

    @Test
    fun buildBookshelfSearchSuggestions_returnsFrequentAuthorsAndSeriesExcludingExactQuery() {
        val books = listOf(
            Book(id = 1L, title = "Book 1", author = "刘慈欣", series = "地球往事", totalChapters = 1),
            Book(id = 2L, title = "Book 2", author = "刘慈欣", series = "地球往事", totalChapters = 1),
            Book(id = 3L, title = "Book 3", author = "刘宇昆", series = "地球纪元", totalChapters = 1)
        )

        val authorSuggestions = buildBookshelfSearchSuggestions(books, "刘")
        assertEquals(
            listOf(
                BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Author, "刘慈欣"),
                BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Author, "刘宇昆")
            ),
            authorSuggestions
        )

        val exactExcluded = buildBookshelfSearchSuggestions(books, "刘慈欣")
        assertTrue(exactExcluded.none { it.value == "刘慈欣" })
    }

    @Test
    fun appendRecentSearchQuery_deduplicatesNormalizesAndCapsHistory() {
        val initial = listOf("三体", "东野圭吾", "科幻")
        val updated = appendRecentSearchQuery(initial, "  ＳｃｉＦｉ  ", maxSize = 4)
        assertEquals(listOf("ＳｃｉＦｉ", "三体", "东野圭吾", "科幻"), updated)

        val movedToFront = appendRecentSearchQuery(updated, "scifi", maxSize = 4)
        assertEquals(listOf("scifi", "三体", "东野圭吾", "科幻"), movedToFront)

        val capped = appendRecentSearchQuery(movedToFront, "银河帝国", maxSize = 3)
        assertEquals(listOf("银河帝国", "scifi", "三体"), capped)

        assertEquals(capped, appendRecentSearchQuery(capped, "   ", maxSize = 3))
    }

    @Test
    fun foldCjkVariants_foldsLightNovelTraditionalAndJapaneseKanjiIdempotently() {
        val equivalenceGroups = listOf(
            listOf("川原砾", "川原礫"),
            listOf("丸户史明", "丸戶史明", "丸戸史明"),
            listOf("樱庭一树", "櫻庭一樹", "桜庭一樹"),
            listOf("米泽穗信", "米澤穂信", "米沢穂信"),
            listOf("镰池和马", "鎌池和馬", "鐮池和馬"),
            listOf("渡边", "渡邊", "渡辺", "渡邉"),
            listOf("黑田", "黒田"),
            listOf("刀剑神域", "刀劍神域", "刀剣神域"),
            listOf("无职转生", "無職轉生", "無職転生"),
            listOf("樱花庄", "櫻花莊", "桜花荘")
        )

        for (group in equivalenceGroups) {
            val folded = group.map(::foldCjkVariants)
            assertEquals("Expected same folded key for $group", 1, folded.toSet().size)
            for (value in folded) {
                assertEquals(value, foldCjkVariants(value))
            }
        }
    }

    @Test
    fun normalizeBookshelfGroupKey_handlesWhitespaceRoleDecorationsAndToggle() {
        assertEquals(
            normalizeBookshelfGroupKey("川原砾", mergeCjkVariants = true, stripCreatorRoles = true),
            normalizeBookshelfGroupKey("著：川原　礫（著）", mergeCjkVariants = true, stripCreatorRoles = true)
        )
        assertEquals(
            normalizeBookshelfGroupKey("川原礫", mergeCjkVariants = false, stripCreatorRoles = true),
            normalizeBookshelfGroupKey("川原 礫 著", mergeCjkVariants = false, stripCreatorRoles = true)
        )
        assertFalse(
            normalizeBookshelfGroupKey("川原砾", mergeCjkVariants = false, stripCreatorRoles = true) ==
                normalizeBookshelfGroupKey("川原礫", mergeCjkVariants = false, stripCreatorRoles = true)
        )
        assertEquals(
            "reki kawahara",
            normalizeBookshelfGroupKey("  Reki   Kawahara ", mergeCjkVariants = true, stripCreatorRoles = true)
        )
    }

    @Test
    fun buildBookshelfDisplayItems_mergesAuthorAndSeriesVariantsAndPicksCanonicalDisplayName() {
        val books = listOf(
            Book(id = 1L, title = "SAO 1", author = "川原砾", series = "刀剑神域", seriesPosition = 1f, totalChapters = 1),
            Book(id = 2L, title = "SAO 2", author = "川原砾", series = "刀劍神域", seriesPosition = 2f, totalChapters = 1),
            Book(id = 3L, title = "SAO 3", author = "川原 礫（著）", series = "刀剣神域", seriesPosition = 3f, totalChapters = 1),
            Book(id = 4L, title = "丸户 1", author = "丸戸史明", series = "路人女主", totalChapters = 1),
            Book(id = 5L, title = "丸户 2", author = "丸戶史明", series = "路人女主", totalChapters = 1)
        )

        val mergedAuthorItems = buildBookshelfDisplayItems(
            books = books,
            settings = BookshelfSettings(groupBy = BookshelfGroupBy.Author),
            preferSimplifiedDisplay = true
        ).filterIsInstance<BookshelfDisplayItem.Group>()

        assertEquals(2, mergedAuthorItems.size)
        val kawaharaGroup = mergedAuthorItems.first { it.group.books.any { b -> b.id == 1L } }.group
        assertEquals("川原砾", kawaharaGroup.name)
        assertEquals(3, kawaharaGroup.bookCount)
        assertEquals("川原砾", kawaharaGroup.key)

        val marutoGroup = mergedAuthorItems.first { it.group.books.any { b -> b.id == 4L } }.group
        assertEquals(2, marutoGroup.bookCount)
        // 组内均为非简体写法时，展示名必须来自原书真实写法而非折叠键
        assertTrue(marutoGroup.name == "丸戸史明" || marutoGroup.name == "丸戶史明")

        val mergedSeriesItems = buildBookshelfDisplayItems(
            books = books,
            settings = BookshelfSettings(groupBy = BookshelfGroupBy.Series),
            preferSimplifiedDisplay = true
        ).filterIsInstance<BookshelfDisplayItem.Group>()
        assertEquals(2, mergedSeriesItems.size)
        val saoGroup = mergedSeriesItems.first { it.group.books.any { b -> b.id == 1L } }.group
        assertEquals("刀剑神域", saoGroup.name)
        assertEquals(listOf(1L, 2L, 3L), saoGroup.books.map { it.id })
    }

    @Test
    fun searchAndSuggestions_respectMergeCjkVariantsSetting() {
        val jpBook = Book(
            id = 1L,
            title = "氷菓",
            author = "米沢 穂信",
            series = "〈古典部〉シリーズ",
            totalChapters = 1
        )
        val cnBook = Book(
            id = 2L,
            title = "冰菓",
            author = "米泽穗信",
            series = "古典部",
            totalChapters = 1
        )

        assertTrue(jpBook.matchesBookshelfQuery("米泽穗信", mergeCjkVariants = true))
        assertTrue(jpBook.matchesBookshelfQuery("冰菓", mergeCjkVariants = true))
        assertFalse(jpBook.matchesBookshelfQuery("米泽穗信", mergeCjkVariants = false))

        val mergedSuggestions = buildBookshelfSearchSuggestions(
            matchedBooks = listOf(jpBook, cnBook),
            query = "米泽",
            mergeCjkVariants = true,
            preferSimplifiedDisplay = true
        )
        assertEquals(
            listOf(BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Author, "米泽穗信")),
            mergedSuggestions
        )
    }

    @Test
    fun groupAliasRule_mergesCrossScriptAuthorsAndSeriesWithCanonicalOverrideAndBidirectionalSearch() {
        val authorRule = GroupAliasRule(
            id = "rule-akatsuki",
            scope = GroupAliasScope.Author,
            canonicalName = "晓夏目",
            aliases = listOf("暁なつめ", "Natsume Akatsuki")
        )
        val seriesRule = GroupAliasRule(
            id = "rule-mushoku",
            scope = GroupAliasScope.Series,
            canonicalName = "无职转生",
            aliases = listOf("無職転生 ～異世界行ったら本気だす～")
        )

        val books = listOf(
            Book(id = 1L, title = "このすば 1", author = "暁 なつめ（著）", series = "このすば", totalChapters = 1),
            Book(id = 2L, title = "このすば 2", author = "暁なつめ", series = "このすば", totalChapters = 1),
            Book(id = 3L, title = "美好世界 3", author = "曉夏目", series = "美好世界", totalChapters = 1),
            Book(id = 4L, title = "KonoSuba 4", author = "Natsume Akatsuki", series = "KonoSuba", totalChapters = 1),
            Book(id = 5L, title = "无职 1", author = "不讲理不求人", series = "無職転生 ～異世界行ったら本気だす～", seriesPosition = 1f, totalChapters = 1),
            Book(id = 6L, title = "无职 2", author = "不讲理不求人", series = "无职转生", seriesPosition = 2f, totalChapters = 1)
        )

        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Author,
            groupAliasRules = listOf(authorRule, seriesRule)
        )
        val authorGroups = buildBookshelfDisplayItems(books, settings)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group }

        val akatsukiGroup = authorGroups.first { it.key == "alias:rule-akatsuki" }
        // 用户指定主名优先于组内频次（即便 暁なつめ 占多数）
        assertEquals("晓夏目", akatsukiGroup.name)
        assertEquals(4, akatsukiGroup.bookCount)

        val seriesGroups = buildBookshelfDisplayItems(
            books = books,
            settings = settings.copy(groupBy = BookshelfGroupBy.Series)
        ).filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }
        val mushokuGroup = seriesGroups.first { it.key == "alias:rule-mushoku" }
        assertEquals("无职转生", mushokuGroup.name)
        assertEquals(listOf(5L, 6L), mushokuGroup.books.map { it.id })

        // 双向等价检索：搜中文主名命中日版原书，搜英文/假名别名命中中译本
        val aliasIndex = GroupAliasIndex.build(settings.groupAliasRules, mergeCjkVariants = true)
        assertTrue(books[0].matchesBookshelfQuery("晓夏目", mergeCjkVariants = true, aliasIndex = aliasIndex))
        assertTrue(books[2].matchesBookshelfQuery("なつめ", mergeCjkVariants = true, aliasIndex = aliasIndex))
        assertTrue(books[2].matchesBookshelfQuery("akatsuki", mergeCjkVariants = true, aliasIndex = aliasIndex))
        assertTrue(books[4].matchesBookshelfQuery("无职转生", mergeCjkVariants = true, aliasIndex = aliasIndex))

        val suggestions = buildBookshelfSearchSuggestions(
            matchedBooks = books.take(4),
            query = "なつめ",
            mergeCjkVariants = true,
            aliasIndex = aliasIndex
        )
        assertEquals(
            listOf(BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Author, "晓夏目")),
            suggestions
        )
    }

    @Test
    fun mergeGroupsIntoAliasRules_absorbsExistingRulesAndDetectsConflicts() {
        val initial = mergeGroupsIntoAliasRules(
            existingRules = emptyList(),
            scope = GroupAliasScope.Author,
            canonicalName = "晓夏目",
            sourceNames = listOf("晓夏目", "暁なつめ"),
            mergeCjkVariants = true,
            newRuleId = "r1"
        )
        assertEquals(1, initial.size)
        assertEquals("r1", initial.first().id)
        assertEquals("晓夏目", initial.first().canonicalName)
        assertEquals(listOf("暁なつめ"), initial.first().aliases)

        // 将已合并分组与第三种写法再合并时，复用原规则 id 并保留全部既有别名
        val absorbed = mergeGroupsIntoAliasRules(
            existingRules = initial,
            scope = GroupAliasScope.Author,
            canonicalName = "晓夏目",
            sourceNames = listOf("晓夏目", "Natsume Akatsuki"),
            mergeCjkVariants = true,
            newRuleId = "r2"
        )
        assertEquals(1, absorbed.size)
        assertEquals("r1", absorbed.first().id)
        assertEquals(listOf("暁なつめ", "Natsume Akatsuki"), absorbed.first().aliases)

        // 冲突检测：跨繁简写法命中同一规则时必须报冲突
        val conflicting = GroupAliasRule(
            id = "other",
            scope = GroupAliasScope.Author,
            canonicalName = "曉夏目",
            aliases = listOf("新别名")
        )
        assertEquals("r1", findConflictingGroupAliasRule(conflicting, absorbed, mergeCjkVariants = true)?.id)
    }

    @Test
    fun bookshelfSearchScore_respectsExplicitScopeWithoutCrossFieldLeakage() {
        val book = Book(
            id = 1L,
            title = "白夜行",
            author = "东野圭吾",
            illustrator = "大冢真一郎",
            series = "加贺恭一郎",
            subjects = "推理, 悬疑/长篇",
            totalChapters = 1
        )

        assertTrue(book.matchesBookshelfQuery("白夜", scope = BookshelfSearchScope.Title))
        assertFalse(book.matchesBookshelfQuery("东野圭吾", scope = BookshelfSearchScope.Title))

        assertTrue(book.matchesBookshelfQuery("东野", scope = BookshelfSearchScope.Author))
        assertFalse(book.matchesBookshelfQuery("白夜行", scope = BookshelfSearchScope.Author))

        assertTrue(book.matchesBookshelfQuery("大冢真一郎", scope = BookshelfSearchScope.Illustrator))
        assertFalse(book.matchesBookshelfQuery("东野圭吾", scope = BookshelfSearchScope.Illustrator))

        assertTrue(book.matchesBookshelfQuery("加贺", scope = BookshelfSearchScope.Series))
        assertFalse(book.matchesBookshelfQuery("白夜行", scope = BookshelfSearchScope.Series))

        assertTrue(book.matchesBookshelfQuery("推理", scope = BookshelfSearchScope.Subject))
        assertTrue(book.matchesBookshelfQuery("长篇", scope = BookshelfSearchScope.Subject))
        assertFalse(book.matchesBookshelfQuery("白夜行", scope = BookshelfSearchScope.Subject))

        val scopeOnlyFilter = BookshelfSearchFilter(scope = BookshelfSearchScope.Subject)
        assertTrue(scopeOnlyFilter.isActive)
        assertFalse(scopeOnlyFilter.hasFacetFilter)
    }

    @Test
    fun buildBookshelfSearchSuggestions_supportsScopedBrowseAndExtendedEntities() {
        val books = listOf(
            Book(
                id = 1L,
                title = "Re0 1",
                author = "长月达平",
                illustrator = "大冢真一郎",
                series = "Re0",
                subjects = "轻小说, 奇幻",
                totalChapters = 1
            ),
            Book(
                id = 2L,
                title = "Re0 2",
                author = "长月达平",
                illustrator = "大冢真一郎",
                series = "Re0",
                subjects = "轻小说, 异世界",
                totalChapters = 1
            ),
            Book(
                id = 3L,
                title = "Other",
                author = "丸户史明",
                illustrator = "深崎暮人",
                series = "路人女主",
                subjects = "轻小说, 恋爱",
                totalChapters = 1
            )
        )

        val browseTags = buildBookshelfSearchSuggestions(
            matchedBooks = books,
            query = "",
            scope = BookshelfSearchScope.Subject
        )
        assertEquals(BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Subject, "轻小说"), browseTags.first())
        assertEquals(4, browseTags.size)

        val browseIllustrators = buildBookshelfSearchSuggestions(
            matchedBooks = books,
            query = "",
            scope = BookshelfSearchScope.Illustrator
        )
        assertEquals(
            listOf(
                BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Illustrator, "大冢真一郎"),
                BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Illustrator, "深崎暮人")
            ),
            browseIllustrators
        )

        // Title 或无范围在空输入下不出浏览建议
        assertTrue(buildBookshelfSearchSuggestions(books, "", scope = null).isEmpty())
        assertTrue(buildBookshelfSearchSuggestions(books, "", scope = BookshelfSearchScope.Title).isEmpty())

        // 全范围打字时可联想标签与插画师
        assertEquals(
            listOf(BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Subject, "异世界")),
            buildBookshelfSearchSuggestions(books, "异世", scope = null)
        )
        assertEquals(
            listOf(BookshelfSearchSuggestion(BookshelfSearchSuggestionKind.Illustrator, "深崎暮人")),
            buildBookshelfSearchSuggestions(books, "深崎", scope = null)
        )
    }

    @Test
    fun resolveAvailableSearchScopes_onlyIncludesPopulatedMetadataScopes() {
        assertTrue(resolveAvailableSearchScopes(emptyList()).isEmpty())

        val bareBooks = listOf(
            Book(id = 1L, title = "Only Title", totalChapters = 1)
        )
        assertEquals(listOf(BookshelfSearchScope.Title), resolveAvailableSearchScopes(bareBooks))

        val richBooks = listOf(
            Book(
                id = 2L,
                title = "Rich",
                author = "Author",
                illustrator = "Artist",
                series = "Series",
                subjects = "Tag1, Tag2",
                totalChapters = 1
            )
        )
        assertEquals(
            listOf(
                BookshelfSearchScope.Title,
                BookshelfSearchScope.Author,
                BookshelfSearchScope.Illustrator,
                BookshelfSearchScope.Series,
                BookshelfSearchScope.Subject
            ),
            resolveAvailableSearchScopes(richBooks)
        )
    }

    @Test
    fun resolveAvailableSearchFacets_derivesRealOptionsWithoutOnlinePlaceholderFormatAndSupportsDisjunctiveFiltering() {
        assertEquals(BookshelfAvailableSearchFacets.EMPTY, resolveAvailableSearchFacets(emptyList()))

        val localTxt = Book(
            id = 1L,
            title = "Local TXT",
            author = "Author A",
            totalChapters = 3,
            source = BookSource(
                bookId = 1L,
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                localFileUri = "/local/a.txt",
                format = BookFormat.TXT.extension
            )
        )
        val localEpub = Book(
            id = 2L,
            title = "Local EPUB",
            author = "Author B",
            totalChapters = 5,
            source = BookSource(
                bookId = 2L,
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                localFileUri = "/local/b.epub",
                format = BookFormat.EPUB.extension
            )
        )
        val onlineStream = Book(
            id = 3L,
            title = "Online Stream",
            author = "Author C",
            totalChapters = 10,
            source = BookSource(
                bookId = 3L,
                originType = BookSourceOrigin.ONLINE_PLUGIN,
                originUri = "ext://syosetsu/work/1",
                localFileUri = null,
                format = BookFormat.EPUB.extension
            )
        )
        val statusMap = mapOf(
            localTxt.id to BookshelfReadingStatusFilter.Unread,
            localEpub.id to BookshelfReadingStatusFilter.Reading,
            onlineStream.id to BookshelfReadingStatusFilter.Unread,
        )

        val txtAndOnlineFacets = resolveAvailableSearchFacets(
            scopeBooks = listOf(localTxt, onlineStream),
            readingStatusByBookId = statusMap,
        )
        assertEquals(listOf(BookshelfReadingStatusFilter.Unread), txtAndOnlineFacets.readingStatuses)
        assertEquals(listOf(BookFormat.TXT), txtAndOnlineFacets.formats)
        assertEquals(listOf(BookImportOrigin.Local, BookImportOrigin.OnlinePlugin), txtAndOnlineFacets.origins)

        val allBooks = listOf(localTxt, localEpub, onlineStream)
        val initialFacets = resolveAvailableSearchFacets(
            scopeBooks = allBooks,
            readingStatusByBookId = statusMap,
        )
        assertEquals(
            listOf(BookshelfReadingStatusFilter.Reading, BookshelfReadingStatusFilter.Unread),
            initialFacets.readingStatuses
        )
        assertEquals(listOf(BookFormat.TXT, BookFormat.EPUB), initialFacets.formats)
        assertEquals(listOf(BookImportOrigin.Local, BookImportOrigin.OnlinePlugin), initialFacets.origins)

        val onlineSelectedFacets = resolveAvailableSearchFacets(
            scopeBooks = allBooks,
            filter = BookshelfSearchFilter(origin = BookImportOrigin.OnlinePlugin),
            readingStatusByBookId = statusMap,
        )
        assertEquals(listOf(BookImportOrigin.Local, BookImportOrigin.OnlinePlugin), onlineSelectedFacets.origins)
        assertTrue(onlineSelectedFacets.formats.isEmpty())
        assertEquals(listOf(BookshelfReadingStatusFilter.Unread), onlineSelectedFacets.readingStatuses)

        val epubSelectedFacets = resolveAvailableSearchFacets(
            scopeBooks = allBooks,
            filter = BookshelfSearchFilter(format = BookFormat.EPUB),
            readingStatusByBookId = statusMap,
        )
        assertEquals(listOf(BookFormat.TXT, BookFormat.EPUB), epubSelectedFacets.formats)
        assertEquals(listOf(BookImportOrigin.Local), epubSelectedFacets.origins)
        assertEquals(listOf(BookshelfReadingStatusFilter.Reading), epubSelectedFacets.readingStatuses)
    }

    @Test
    fun buildBookshelfDisplayItems_keepsSoloGroupsAndRanksByRelevance() {
        val b1 = Book(id = 1L, title = "刀剑神域 1", series = "刀剑神域", seriesPosition = 1f, totalChapters = 1)
        val b2 = Book(id = 2L, title = "刀剑神域 2", series = "刀剑神域", seriesPosition = 2f, totalChapters = 1)
        val b3 = Book(id = 3L, title = "无职转生 1", series = "无职转生", seriesPosition = 1f, totalChapters = 1)
        val b4 = Book(id = 4L, title = "单行本", series = null, totalChapters = 1)
        val settings = BookshelfSettings(groupBy = BookshelfGroupBy.Series)

        val regular = buildBookshelfDisplayItems(listOf(b1, b2, b3, b4), settings)
        assertEquals(2, regular.filterIsInstance<BookshelfDisplayItem.Group>().size)
        assertEquals(1, regular.filterIsInstance<BookshelfDisplayItem.SingleBook>().size)

        val relevanceScores = mapOf(
            b1.id to 50,
            b2.id to 60,
            b3.id to 120,
            b4.id to 80
        )
        val searched = buildBookshelfDisplayItems(
            books = listOf(b3, b4, b2, b1),
            settings = settings,
            relevanceScores = relevanceScores
        )

        assertEquals(3, searched.size)
        val mushokuGroup = searched[0] as BookshelfDisplayItem.Group
        assertEquals("无职转生", mushokuGroup.group.name)
        assertEquals(listOf(b3.id), mushokuGroup.group.books.map { it.id })
        assertEquals("book_${b4.id}", searched[1].id)
        val saoGroup = searched[2] as BookshelfDisplayItem.Group
        assertEquals("刀剑神域", saoGroup.group.name)
        assertEquals(listOf(b1.id, b2.id), saoGroup.group.books.map { it.id })
    }

    @Test
    fun entityFilters_matchExactlyWithAliasesSupportMultiTagStackingAndExcludeFromSuggestions() {
        val authorAlias = GroupAliasRule(
            id = "r-author",
            scope = GroupAliasScope.Author,
            canonicalName = "晓夏目",
            aliases = listOf("暁なつめ")
        )
        val aliasIndex = GroupAliasIndex.build(listOf(authorAlias), mergeCjkVariants = true)

        val book1 = Book(
            id = 1L,
            title = "美好世界 1",
            author = "暁なつめ",
            illustrator = "三嶋くろね",
            series = "美好世界",
            subjects = "轻小说, 异世界, 喜剧",
            totalChapters = 1
        )
        val book2 = Book(
            id = 2L,
            title = "美好世界 2",
            author = "晓夏目",
            illustrator = "三嶋くろね",
            series = "美好世界",
            subjects = "轻小说, 冒险",
            totalChapters = 1
        )
        val book3 = Book(
            id = 3L,
            title = "晓夏目访谈录",
            author = "其他作者",
            illustrator = "其他画师",
            series = "访谈",
            subjects = "轻小说, 异世界",
            totalChapters = 1
        )

        val authorEntity = BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Author, "晓夏目")
        val tagLightNovel = BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Subject, "轻小说")
        val tagIsekai = BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Subject, "异世界")

        // 锁定作者命中别名原书，且不误伤仅书名含作者名的 book3
        val authorOnly = BookshelfSearchFilter.EMPTY.withEntityFilter(authorEntity, aliasIndex = aliasIndex)
        assertTrue(authorOnly.hasFacetFilter)
        assertTrue(book1.matchesSearchFilter(authorOnly, null, aliasIndex = aliasIndex))
        assertTrue(book2.matchesSearchFilter(authorOnly, null, aliasIndex = aliasIndex))
        assertFalse(book3.matchesSearchFilter(authorOnly, null, aliasIndex = aliasIndex))

        // 多标签 AND 叠加，并幂等去重
        val stacked = authorOnly
            .withEntityFilter(tagLightNovel, aliasIndex = aliasIndex)
            .withEntityFilter(tagIsekai, aliasIndex = aliasIndex)
            .withEntityFilter(tagIsekai, aliasIndex = aliasIndex)
        assertEquals(3, stacked.entities.size)
        assertTrue(book1.matchesSearchFilter(stacked, null, aliasIndex = aliasIndex))
        assertFalse(book2.matchesSearchFilter(stacked, null, aliasIndex = aliasIndex))

        // 单值维度（作者）追加新值时替换旧值
        val replacedAuthor = stacked.withEntityFilter(
            BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Author, "其他作者"),
            aliasIndex = aliasIndex
        )
        assertEquals(3, replacedAuthor.entities.size)
        assertFalse(book1.matchesSearchFilter(replacedAuthor, null, aliasIndex = aliasIndex))
        assertTrue(book3.matchesSearchFilter(replacedAuthor, null, aliasIndex = aliasIndex))

        // 移除单个实体
        val removedIsekai = stacked.withoutEntityFilter(tagIsekai, aliasIndex = aliasIndex)
        assertEquals(2, removedIsekai.entities.size)
        assertTrue(book2.matchesSearchFilter(removedIsekai, null, aliasIndex = aliasIndex))

        // 已锁定实体不再出现在空输入维度浏览或打字建议中
        val remainingTags = buildBookshelfSearchSuggestions(
            matchedBooks = listOf(book1, book2),
            query = "",
            scope = BookshelfSearchScope.Subject,
            aliasIndex = aliasIndex,
            excludedEntities = stacked.entities
        )
        assertTrue(remainingTags.none { it.value == "轻小说" || it.value == "异世界" })
        assertTrue(remainingTags.any { it.value == "喜剧" })
    }

    @Test
    fun subGroupOptionsAndSanitization_enforceTwoLayerInvariants() {
        assertTrue(BookshelfGroupBy.None.availableSubGroups().isEmpty())
        assertEquals(
            listOf(
                BookshelfGroupBy.None,
                BookshelfGroupBy.Series,
                BookshelfGroupBy.Subject,
                BookshelfGroupBy.Directory,
                BookshelfGroupBy.Origin,
            ),
            BookshelfGroupBy.Author.availableSubGroups()
        )
        assertEquals(BookshelfGroupBy.None, sanitizeSubGroupBy(BookshelfGroupBy.None, BookshelfGroupBy.Series))
        assertEquals(BookshelfGroupBy.None, sanitizeSubGroupBy(BookshelfGroupBy.Author, BookshelfGroupBy.Author))
        assertEquals(BookshelfGroupBy.Series, sanitizeSubGroupBy(BookshelfGroupBy.Author, BookshelfGroupBy.Series))

        val customCat = BookshelfCategory.Custom(id = 88L, name = "推理")
        val settings = BookshelfSettings(
            rememberCategoryView = true,
            categoryViewConfigs = mapOf(
                customCat.key to BookshelfCategoryViewConfig(
                    groupBy = BookshelfGroupBy.Author,
                    subGroupBy = BookshelfGroupBy.Series,
                    subGroupStyle = BookshelfSubGroupStyle.Folder
                )
            )
        )
        val resolved = settings.resolveForCategory(customCat)
        assertEquals(BookshelfGroupBy.Author, resolved.groupBy)
        assertEquals(BookshelfGroupBy.Series, resolved.effectiveSubGroupBy)
        assertEquals(BookshelfSubGroupStyle.Folder, resolved.subGroupStyle)
    }

    @Test
    fun buildSubGroupDisplayItems_keepsSoloSubGroupsInFolderAndSectionStyles() {
        val galileoVol2 = Book(
            id = 1L,
            title = "嫌疑人X的献身",
            author = "东野圭吾",
            series = "伽利略",
            seriesPosition = 2f,
            totalChapters = 1,
            createdAt = 200L
        )
        val galileoVol1 = Book(
            id = 2L,
            title = "侦探伽利略",
            author = "东野圭吾",
            series = "伽利略",
            seriesPosition = 1f,
            totalChapters = 1,
            createdAt = 100L
        )
        val soloSeriesBook = Book(
            id = 3L,
            title = "白鸟与蝙蝠",
            author = "东野圭吾",
            series = "白鸟系列",
            seriesPosition = 1f,
            totalChapters = 1,
            createdAt = 300L
        )
        val standaloneBook = Book(
            id = 4L,
            title = "白夜行",
            author = "东野圭吾",
            series = null,
            totalChapters = 1,
            createdAt = 400L
        )
        val authorGroup = BookGroup(
            type = BookshelfGroupBy.Author,
            name = "东野圭吾",
            books = listOf(galileoVol2, galileoVol1, soloSeriesBook, standaloneBook)
        )

        val folderItems = buildSubGroupDisplayItems(
            parentGroup = authorGroup,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                subGroupBy = BookshelfGroupBy.Series,
                subGroupStyle = BookshelfSubGroupStyle.Folder
            )
        )
        assertEquals(3, folderItems.size)
        val soloSeriesFolder = folderItems[0] as BookshelfDisplayItem.Group
        assertEquals("白鸟系列", soloSeriesFolder.group.name)
        assertEquals(listOf(soloSeriesBook.id), soloSeriesFolder.group.books.map { it.id })
        val galileoFolder = folderItems[1] as BookshelfDisplayItem.Group
        assertEquals("伽利略", galileoFolder.group.name)
        assertEquals(listOf(galileoVol1.id, galileoVol2.id), galileoFolder.group.books.map { it.id })
        assertEquals(standaloneBook.id, (folderItems[2] as BookshelfDisplayItem.SingleBook).book.id)

        val sectionItems = buildSubGroupDisplayItems(
            parentGroup = authorGroup,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                subGroupBy = BookshelfGroupBy.Series,
                subGroupStyle = BookshelfSubGroupStyle.Section
            )
        )
        assertEquals(7, sectionItems.size)
        val soloHeader = sectionItems[0] as BookshelfDisplayItem.SectionHeader
        assertEquals("白鸟系列", soloHeader.title)
        assertEquals(1, soloHeader.bookCount)
        assertEquals(soloSeriesBook.id, (sectionItems[1] as BookshelfDisplayItem.SingleBook).book.id)
        val galileoHeader = sectionItems[2] as BookshelfDisplayItem.SectionHeader
        assertEquals("伽利略", galileoHeader.title)
        assertEquals(2, galileoHeader.bookCount)
        assertEquals(galileoVol1.id, (sectionItems[3] as BookshelfDisplayItem.SingleBook).book.id)
        assertEquals(galileoVol2.id, (sectionItems[4] as BookshelfDisplayItem.SingleBook).book.id)
        val ungroupedHeader = sectionItems[5] as BookshelfDisplayItem.SectionHeader
        assertEquals(null, ungroupedHeader.title)
        assertEquals(1, ungroupedHeader.bookCount)
        assertEquals(standaloneBook.id, (sectionItems[6] as BookshelfDisplayItem.SingleBook).book.id)

        // 当一级组内全部书籍都缺失二级元数据时，分区模式自动退化为普通平铺，不输出冗余分区头
        val standaloneBook2 = Book(
            id = 5L,
            title = "恶意",
            author = "东野圭吾",
            series = null,
            totalChapters = 1,
            createdAt = 350L
        )
        val flatOnlyGroup = BookGroup(
            type = BookshelfGroupBy.Author,
            name = "东野圭吾",
            books = listOf(standaloneBook, standaloneBook2)
        )
        val degradedItems = buildSubGroupDisplayItems(
            parentGroup = flatOnlyGroup,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                subGroupBy = BookshelfGroupBy.Series,
                subGroupStyle = BookshelfSubGroupStyle.Section
            )
        )
        assertTrue(degradedItems.all { it is BookshelfDisplayItem.SingleBook })
        assertEquals(
            listOf(standaloneBook.id, standaloneBook2.id),
            degradedItems.map { (it as BookshelfDisplayItem.SingleBook).book.id }
        )
    }

    @Test
    fun sortByTitle_inNonSeriesGroup_sortsChineseAndArabicVolumesNaturally() {
        val books = listOf(
            Book(id = 1L, title = "魔戒 第十卷", author = "托尔金", totalChapters = 1),
            Book(id = 2L, title = "魔戒 第一卷", author = "托尔金", totalChapters = 1),
            Book(id = 3L, title = "魔戒 第八卷", author = "托尔金", totalChapters = 1),
            Book(id = 4L, title = "魔戒 第二卷", author = "托尔金", totalChapters = 1),
            Book(id = 5L, title = "魔戒 第十二卷", author = "托尔金", totalChapters = 1),
        )
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Author,
            sortBy = BookshelfSortBy.Title,
            sortOrder = BookshelfSortOrder.Ascending,
        )
        val sortedBooks = books.sortedWith(
            bookshelfBookComparator(settings.sortBy, settings.sortOrder, BookshelfIndexLocale.Pinyin)
        )
        val items = buildBookshelfDisplayItems(
            books = sortedBooks,
            settings = settings,
            indexLocale = BookshelfIndexLocale.Pinyin,
        )
        val authorGroup = items.single() as BookshelfDisplayItem.Group
        assertEquals(
            listOf("魔戒 第一卷", "魔戒 第二卷", "魔戒 第八卷", "魔戒 第十卷", "魔戒 第十二卷"),
            authorGroup.group.books.map { it.title }
        )
    }

    @Test
    fun sortByFileName_sortsNaturallyStrippingExtensionWithBlankLast() {
        fun bookWithFile(id: Long, title: String, fileName: String?, dir: String = "HP") = Book(
            id = id,
            title = title,
            totalChapters = 1,
            source = fileName?.let {
                BookSource(
                    bookId = id,
                    originType = BookSourceOrigin.LOCAL_SAF,
                    originUri = "file:///storage/emulated/0/Books/$dir/$it",
                    originalFileName = it,
                    fileSize = 100,
                    charset = "UTF-8",
                )
            }
        )

        val b10 = bookWithFile(1L, "死亡圣器", "10_DeathlyHallows.epub")
        val b2 = bookWithFile(2L, "密室", "2_Chamber.epub")
        val b1 = bookWithFile(3L, "魔法石", "1_Philosopher.epub")
        val bBase = bookWithFile(4L, "番外", "0_Intro.epub")
        val bNoFile = bookWithFile(5L, "无源文件书", null)

        val asc = listOf(b10, bNoFile, b2, b1, bBase).sortedWith(
            bookshelfBookComparator(BookshelfSortBy.FileName, BookshelfSortOrder.Ascending, BookshelfIndexLocale.Pinyin)
        )
        assertEquals(listOf(bBase.id, b1.id, b2.id, b10.id, bNoFile.id), asc.map { it.id })

        val desc = listOf(b10, bNoFile, b2, b1, bBase).sortedWith(
            bookshelfBookComparator(BookshelfSortBy.FileName, BookshelfSortOrder.Descending, BookshelfIndexLocale.Pinyin)
        )
        // 无文件名的书在升序和降序下都固定沉底
        assertEquals(listOf(b10.id, b2.id, b1.id, bBase.id, bNoFile.id), desc.map { it.id })

        // 目录分组名也应按自然排序排列
        val dir10 = bookWithFile(10L, "书A", "a.epub", dir = "10_科幻")
        val dir2 = bookWithFile(11L, "书B", "b.epub", dir = "2_奇幻")
        val dir1 = bookWithFile(12L, "书C", "c.epub", dir = "1_推理")
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Directory,
            sortBy = BookshelfSortBy.FileName,
            sortOrder = BookshelfSortOrder.Ascending,
        )
        val grouped = buildBookshelfDisplayItems(
            books = listOf(dir10, dir2, dir1),
            settings = settings,
            indexLocale = BookshelfIndexLocale.Pinyin,
        )
        assertEquals(
            listOf("1_推理", "2_奇幻", "10_科幻"),
            grouped.map { (it as BookshelfDisplayItem.Group).group.name }
        )
    }

    @Test
    fun sortBySeries_usesSeriesPositionTieBreakerWithinSameSeries() {
        val vol3 = Book(id = 1L, title = "阿兹卡班的囚徒", series = "哈利波特", seriesPosition = 3f, totalChapters = 1)
        val vol1 = Book(id = 2L, title = "魔法石", series = "哈利波特", seriesPosition = 1f, totalChapters = 1)
        val vol2 = Book(id = 3L, title = "密室", series = "哈利波特", seriesPosition = 2f, totalChapters = 1)
        val noPos = Book(id = 4L, title = "神奇动物在哪里", series = "哈利波特", seriesPosition = null, totalChapters = 1)
        val noSeries = Book(id = 5L, title = "散书", series = null, totalChapters = 1)

        val asc = listOf(noSeries, noPos, vol3, vol1, vol2).sortedWith(
            bookshelfBookComparator(BookshelfSortBy.Series, BookshelfSortOrder.Ascending, BookshelfIndexLocale.Pinyin)
        )
        assertEquals(listOf(vol1.id, vol2.id, vol3.id, noPos.id, noSeries.id), asc.map { it.id })

        val desc = listOf(noSeries, noPos, vol3, vol1, vol2).sortedWith(
            bookshelfBookComparator(BookshelfSortBy.Series, BookshelfSortOrder.Descending, BookshelfIndexLocale.Pinyin)
        )
        assertEquals(listOf(vol3.id, vol2.id, vol1.id, noPos.id, noSeries.id), desc.map { it.id })
    }

    @Test
    fun buildBookshelfDisplayItems_noneModePinsFollowSortOrderAndYieldToSearchRelevance() {
        val alpha = Book(id = 1L, bookUuid = "u-alpha", title = "Alpha", totalChapters = 1)
        val beta = Book(id = 2L, bookUuid = "u-beta", title = "Beta", totalChapters = 1)
        val gamma = Book(id = 3L, bookUuid = "u-gamma", title = "Gamma", totalChapters = 1)
        val delta = Book(id = 4L, bookUuid = "u-delta", title = "Delta", totalChapters = 1)
        val sortedBooks = listOf(alpha, beta, delta, gamma)
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.None,
            sortBy = BookshelfSortBy.Title,
            sortOrder = BookshelfSortOrder.Ascending,
            pinnedBookUuids = setOf("u-gamma", "u-beta")
        )

        val items = buildBookshelfDisplayItems(books = sortedBooks, settings = settings)
        assertEquals(listOf(beta.id, gamma.id, alpha.id, delta.id), items.map { (it as BookshelfDisplayItem.SingleBook).book.id })
        assertEquals(listOf(true, true, false, false), items.map { it.isPinned })

        val searchOrdered = listOf(alpha, beta)
        val searchItems = buildBookshelfDisplayItems(
            books = searchOrdered,
            settings = settings,
            relevanceScores = mapOf(alpha.id to 120, beta.id to 80)
        )
        assertEquals(listOf(alpha.id, beta.id), searchItems.map { (it as BookshelfDisplayItem.SingleBook).book.id })
        assertEquals(listOf(false, true), searchItems.map { it.isPinned })
    }

    @Test
    fun buildBookshelfDisplayItems_groupedModeIsolatesDimensionsAndOrdersPinnedLooseBeforeNormalGroups() {
        val seriesABook = Book(id = 1L, bookUuid = "u-sa", title = "A1", author = "Author1", series = "AlphaSeries", totalChapters = 1)
        val seriesZBook = Book(id = 2L, bookUuid = "u-sz", title = "Z1", author = "Author2", series = "ZetaSeries", totalChapters = 1)
        val loosePinned = Book(id = 3L, bookUuid = "u-loose-p", title = "LooseZ", author = "Author1", series = null, totalChapters = 1)
        val looseNormal = Book(id = 4L, bookUuid = "u-loose-n", title = "LooseA", author = "Author2", series = null, totalChapters = 1)
        val books = listOf(seriesABook, looseNormal, loosePinned, seriesZBook)

        val pinnedSeriesKey = normalizeBookshelfGroupKey("ZetaSeries", stripCreatorRoles = false)
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Series,
            sortBy = BookshelfSortBy.Title,
            sortOrder = BookshelfSortOrder.Ascending,
            pinnedBookUuids = setOf("u-sa", "u-loose-p"),
            pinnedGroups = setOf(
                BookshelfPinnedGroup(BookshelfGroupBy.Series, pinnedSeriesKey),
                BookshelfPinnedGroup(BookshelfGroupBy.Author, normalizeBookshelfGroupKey("Author2", stripCreatorRoles = true))
            )
        )

        val seriesItems = buildBookshelfDisplayItems(books = books, settings = settings)
        assertEquals(
            listOf(
                "group_Series_$pinnedSeriesKey",
                "book_${loosePinned.id}",
                "group_Series_${normalizeBookshelfGroupKey("AlphaSeries", stripCreatorRoles = false)}",
                "book_${looseNormal.id}"
            ),
            seriesItems.map { it.id }
        )
        assertEquals(listOf(true, true, false, false), seriesItems.map { it.isPinned })

        // 切到 Author 维度：只认 Author 的分组置顶，不继承 Series 的置顶，也不因书级置顶 u-sa 顶起 Author1
        val authorItems = buildBookshelfDisplayItems(
            books = books,
            settings = settings.copy(groupBy = BookshelfGroupBy.Author)
        )
        assertEquals(
            listOf("Author2", "Author1"),
            authorItems.map { (it as BookshelfDisplayItem.Group).group.name }
        )
        assertEquals(listOf(true, false), authorItems.map { it.isPinned })
    }

    @Test
    fun buildSubGroupDisplayItems_reusesSubGroupPinsAndPreservesSeriesVolumeOrder() {
        val s1v1 = Book(
            id = 1L,
            bookUuid = "u-1",
            title = "V1",
            author = "AuthorX",
            series = "Alpha",
            seriesPosition = 1f,
            totalChapters = 1
        )
        val s1v2 = Book(
            id = 2L,
            bookUuid = "u-2",
            title = "V2",
            author = "AuthorX",
            series = "Alpha",
            seriesPosition = 2f,
            totalChapters = 1
        )
        val s2v1 = Book(
            id = 3L,
            bookUuid = "u-3",
            title = "B1",
            author = "AuthorX",
            series = "Beta",
            seriesPosition = 1f,
            totalChapters = 1
        )
        val s2v2 = Book(
            id = 4L,
            bookUuid = "u-4",
            title = "B2",
            author = "AuthorX",
            series = "Beta",
            seriesPosition = 2f,
            totalChapters = 1
        )
        val loose1 = Book(
            id = 5L,
            bookUuid = "u-5",
            title = "LooseA",
            author = "AuthorX",
            series = null,
            totalChapters = 1
        )
        val loose2 = Book(
            id = 6L,
            bookUuid = "u-6",
            title = "LooseZ",
            author = "AuthorX",
            series = null,
            totalChapters = 1
        )

        val authorGroup = BookGroup(
            type = BookshelfGroupBy.Author,
            name = "AuthorX",
            books = listOf(s1v1, s1v2, s2v1, s2v2, loose1, loose2),
            key = normalizeBookshelfGroupKey("AuthorX", stripCreatorRoles = true)
        )
        val betaSeriesKey = normalizeBookshelfGroupKey("Beta", stripCreatorRoles = false)
        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Author,
            subGroupBy = BookshelfGroupBy.Series,
            subGroupStyle = BookshelfSubGroupStyle.Section,
            sortBy = BookshelfSortBy.Title,
            sortOrder = BookshelfSortOrder.Ascending,
            pinnedBookUuids = setOf("u-2", "u-6"),
            pinnedGroups = setOf(BookshelfPinnedGroup(BookshelfGroupBy.Series, betaSeriesKey))
        )

        val sectionItems = buildSubGroupDisplayItems(parentGroup = authorGroup, settings = settings)
        val headers = sectionItems.filterIsInstance<BookshelfDisplayItem.SectionHeader>()
        assertEquals(listOf("Beta", "Alpha", null), headers.map { it.title })
        assertEquals(listOf(true, false, false), headers.map { it.isPinned })

        // Alpha 系列内部保持卷号顺序（V1 在 V2 前），散书区响应书籍置顶（LooseZ 在 LooseA 前）
        val alphaIndex = sectionItems.indexOfFirst { it is BookshelfDisplayItem.SectionHeader && it.title == "Alpha" }
        val alphaFirstBook = sectionItems[alphaIndex + 1] as BookshelfDisplayItem.SingleBook
        assertEquals(s1v1.id, alphaFirstBook.book.id)
        assertFalse(alphaFirstBook.isPinned)

        val looseHeaderIndex = sectionItems.indexOfFirst { it is BookshelfDisplayItem.SectionHeader && it.title == null }
        val looseFirstBook = sectionItems[looseHeaderIndex + 1] as BookshelfDisplayItem.SingleBook
        assertEquals(loose2.id, looseFirstBook.book.id)
        assertTrue(looseFirstBook.isPinned)

        // 无二级分组时：Author 组内响应书籍置顶，Series 组内保持卷号顺序
        val authorFlat = buildGroupBookDisplayItems(authorGroup, settings.copy(subGroupBy = BookshelfGroupBy.None))
        assertEquals(listOf(s1v2.id, loose2.id), authorFlat.take(2).map { it.book.id })
        assertEquals(listOf(true, true), authorFlat.take(2).map { it.isPinned })

        val seriesGroup = BookGroup(
            type = BookshelfGroupBy.Series,
            name = "Alpha",
            books = listOf(s1v1, s1v2),
            key = normalizeBookshelfGroupKey("Alpha", stripCreatorRoles = false)
        )
        val seriesFlat = buildGroupBookDisplayItems(seriesGroup, settings)
        assertEquals(listOf(s1v1.id, s1v2.id), seriesFlat.map { it.book.id })
        assertEquals(listOf(false, false), seriesFlat.map { it.isPinned })
    }

    @Test
    fun migratePinnedGroupsForAliasMerge_transfersPinToMergedRuleKey() {
        val oldKeyA = normalizeBookshelfGroupKey("刘慈欣", stripCreatorRoles = true)
        val pinned = setOf(
            BookshelfPinnedGroup(BookshelfGroupBy.Author, oldKeyA),
            BookshelfPinnedGroup(BookshelfGroupBy.Series, "threebody")
        )
        val updatedRules = mergeGroupsIntoAliasRules(
            existingRules = emptyList(),
            scope = GroupAliasScope.Author,
            canonicalName = "刘慈欣",
            sourceNames = listOf("刘慈欣", "Cixin Liu"),
            newRuleId = "rule-1"
        )

        val migrated = migratePinnedGroupsForAliasMerge(
            pinnedGroups = pinned,
            previousRules = emptyList(),
            updatedRules = updatedRules,
            scope = GroupAliasScope.Author,
            canonicalName = "刘慈欣",
            sourceNames = listOf("刘慈欣", "Cixin Liu")
        )
        assertEquals(
            setOf(
                BookshelfPinnedGroup(BookshelfGroupBy.Author, "alias:rule-1"),
                BookshelfPinnedGroup(BookshelfGroupBy.Series, "threebody")
            ),
            migrated
        )
    }

    @Test
    fun sortBookshelfBooks_matchesBookshelfBookComparatorAcrossAllSortModesAndOrders() {
        fun makeBook(
            id: Long,
            title: String,
            author: String? = null,
            series: String? = null,
            seriesPos: Float? = null,
            publishDate: String? = null,
            createdAt: Long = 0L,
            lastReadAt: Long = 0L,
            fileName: String? = null,
        ) = Book(
            id = id,
            title = title,
            author = author,
            series = series,
            seriesPosition = seriesPos,
            publishDate = publishDate,
            createdAt = createdAt,
            lastReadAt = lastReadAt,
            totalChapters = 10,
            source = fileName?.let {
                BookSource(
                    bookId = id,
                    originType = BookSourceOrigin.LOCAL_SAF,
                    originUri = "file:///books/$it",
                    originalFileName = it,
                    fileSize = 100L,
                    charset = "UTF-8",
                )
            },
        )

        val books = listOf(
            makeBook(1L, "《三体》", "刘慈欣", "地球往事", 1f, "2008-01-01", 100L, 500L, "01_threebody.epub"),
            makeBook(2L, "三体 2", "刘慈欣", "地球往事", 2f, "2008-05", 200L, 0L, "2_darkforest.epub"),
            makeBook(3L, "1984", "George Orwell", null, null, "1949", 50L, 900L, "10_1984.epub"),
            makeBook(4L, "   ", null, null, null, null, 0L, 0L, null),
            makeBook(5L, "あいう", "村上春樹", "シリーズ", 1f, "2020/03/15", 300L, 400L, "a.txt"),
            makeBook(6L, "魔戒 第十卷", "托尔金", "魔戒", 10f, "1955", 150L, 300L, "10_lotr.epub"),
            makeBook(7L, "魔戒 第二卷", "托尔金", "魔戒", 2f, "1954-07-29", 150L, 300L, "2_lotr.epub"),
        )
        val progress = mapOf(1L to 0.25f, 2L to 0.9f, 5L to 0.25f, 7L to 1.0f)
        val relevance = mapOf(1L to 100, 2L to 100, 3L to 60, 6L to 80)

        for (locale in BookshelfIndexLocale.entries) {
            for (sortBy in BookshelfSortBy.entries) {
                for (sortOrder in BookshelfSortOrder.entries) {
                    val expected = books.sortedWith(
                        bookshelfBookComparator(
                            sortBy = sortBy,
                            sortOrder = sortOrder,
                            indexLocale = locale,
                            readingProgressByBookId = progress,
                        )
                    )
                    val actual = sortBookshelfBooks(
                        books = books,
                        sortBy = sortBy,
                        sortOrder = sortOrder,
                        indexLocale = locale,
                        readingProgressByBookId = progress,
                    )
                    assertEquals(
                        "Mismatch for locale=$locale sortBy=$sortBy sortOrder=$sortOrder",
                        expected.map { it.id },
                        actual.map { it.id },
                    )

                    val expectedRel = books.sortedWith(
                        compareByDescending<Book> { relevance[it.id] ?: 0 }
                            .thenComparing(
                                bookshelfBookComparator(
                                    sortBy = sortBy,
                                    sortOrder = sortOrder,
                                    indexLocale = locale,
                                    readingProgressByBookId = progress,
                                )
                            )
                    )
                    val actualRel = sortBookshelfBooks(
                        books = books,
                        sortBy = sortBy,
                        sortOrder = sortOrder,
                        indexLocale = locale,
                        readingProgressByBookId = progress,
                        relevanceScores = relevance,
                    )
                    assertEquals(
                        "Relevance mismatch for locale=$locale sortBy=$sortBy sortOrder=$sortOrder",
                        expectedRel.map { it.id },
                        actualRel.map { it.id },
                    )
                }
            }
        }
    }

    @Test
    fun `random sort order is deterministic for same seed changes across seeds and preserves pinned items`() {
        val books = (1L..24L).map { id ->
            Book(
                id = id,
                bookUuid = "uuid-$id",
                title = "Book $id",
                author = "Author ${(id - 1) / 6 + 1}",
            )
        }
        val orderA1 = sortBookshelfBooks(books, BookshelfSortBy.Title, BookshelfSortOrder.Random, randomSeed = 11L)
        val orderA2 = sortBookshelfBooks(books, BookshelfSortBy.DateAdded, BookshelfSortOrder.Random, randomSeed = 11L)
        val orderB = sortBookshelfBooks(books, BookshelfSortBy.Title, BookshelfSortOrder.Random, randomSeed = 12L)

        assertEquals(orderA1.map { it.id }, orderA2.map { it.id })
        assertTrue(orderA1.map { it.id } != orderB.map { it.id })
        assertEquals(books.map { it.id }.toSet(), orderA1.map { it.id }.toSet())

        val settings = BookshelfSettings(
            groupBy = BookshelfGroupBy.None,
            sortOrder = BookshelfSortOrder.Random,
            pinnedBookUuids = setOf("uuid-18", "uuid-3"),
        )
        val items = buildBookshelfDisplayItems(orderA1, settings, randomSeed = 11L)
        val pinnedIds = items.take(2).map { (it as BookshelfDisplayItem.SingleBook).book.bookUuid }.toSet()
        assertEquals(setOf("uuid-18", "uuid-3"), pinnedIds)

        val groupedSettings = BookshelfSettings(
            groupBy = BookshelfGroupBy.Author,
            sortOrder = BookshelfSortOrder.Random,
        )
        val groupsSeed1 = buildBookshelfDisplayItems(orderA1, groupedSettings, randomSeed = 101L)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group.key }
        val groupsSeed2 = buildBookshelfDisplayItems(orderA1, groupedSettings, randomSeed = 202L)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group.key }
        assertEquals(groupsSeed1.toSet(), groupsSeed2.toSet())
        assertTrue(groupsSeed1 != groupsSeed2)
    }

    @Test
    fun multiAuthorSearchFilter_matchesIndividualAuthorAndReplacesSingleAuthorFilter() {
        val collab = Book(
            id = 1L,
            bookUuid = "u-1",
            title = "Good Omens",
            author = "Neil Gaiman / Terry Pratchett",
            authors = listOf("Neil Gaiman", "Terry Pratchett"),
        )
        val solo = Book(
            id = 2L,
            bookUuid = "u-2",
            title = "Sandman",
            author = "Neil Gaiman",
            authors = listOf("Neil Gaiman"),
        )

        val filterGaiman = BookshelfSearchFilter.EMPTY.withEntityFilter(
            BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Author, "Neil Gaiman")
        )
        assertTrue(collab.matchesSearchFilter(filterGaiman, progress = null))
        assertTrue(solo.matchesSearchFilter(filterGaiman, progress = null))

        // 作者维度保持单值替换语义
        val replaced = filterGaiman.withEntityFilter(
            BookshelfSearchEntityFilter(BookshelfSearchSuggestionKind.Author, "Terry Pratchett")
        )
        assertEquals(1, replaced.entities.size)
        assertEquals("Terry Pratchett", replaced.entities.first().value)
        assertTrue(collab.matchesSearchFilter(replaced, progress = null))
        assertFalse(solo.matchesSearchFilter(replaced, progress = null))

        val suggestions = buildBookshelfSearchSuggestions(
            matchedBooks = listOf(collab, solo),
            query = "",
            scope = BookshelfSearchScope.Author,
        )
        assertEquals(listOf("Neil Gaiman", "Terry Pratchett"), suggestions.map { it.value })
    }

    @Test
    fun groupByAuthor_sharesBookOnlyIntoExistingAuthorsWithoutSoloNoiseAndPreservesUniqueSectionKeys() {
        val soloA = Book(id = 1L, bookUuid = "u-1", title = "Solo A", author = "AuthorA", authors = listOf("AuthorA"))
        val collabAB = Book(
            id = 2L,
            bookUuid = "u-2",
            title = "Collab AB",
            author = "AuthorA / AuthorB",
            authors = listOf("AuthorA", "AuthorB"),
        )
        val collabSoloOnly = Book(
            id = 3L,
            bookUuid = "u-3",
            title = "Collab XY",
            author = "AuthorX / AuthorY",
            authors = listOf("AuthorX", "AuthorY"),
        )

        // AuthorA 已有其他书，AuthorB 仅此一本 -> Collab AB 归入 AuthorA，不为 AuthorB 建单书噪音组；
        // AuthorX / AuthorY 都仅此一本 -> 保留未拆分合著组，并带 displayAuthors 供本地化格式化
        val settings = BookshelfSettings(groupBy = BookshelfGroupBy.Author)
        val items = buildBookshelfDisplayItems(listOf(soloA, collabAB, collabSoloOnly), settings)
        val groups = items.filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }
        assertEquals(2, groups.size)

        val groupA = groups.first { it.name == "AuthorA" }
        assertEquals(listOf(1L, 2L), groupA.books.map { it.id })
        assertTrue(groups.none { it.name == "AuthorB" })

        val groupXY = groups.first { it.displayAuthors == listOf("AuthorX", "AuthorY") }
        assertEquals(listOf(3L), groupXY.books.map { it.id })

        // 当 AuthorA 和 AuthorB 都各有其他书时，Collab AB 同时进入两组，且二级 Section 模式下条目 id 唯一
        val soloB = Book(id = 4L, bookUuid = "u-4", title = "Solo B", author = "AuthorB", authors = listOf("AuthorB"))
        val sharedGroups = buildBookshelfDisplayItems(listOf(soloA, soloB, collabAB), settings)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group }
        assertEquals(2, sharedGroups.size)
        assertEquals(setOf(1L, 2L), sharedGroups.first { it.name == "AuthorA" }.books.map { it.id }.toSet())
        assertEquals(setOf(4L, 2L), sharedGroups.first { it.name == "AuthorB" }.books.map { it.id }.toSet())

        val parentDir = BookGroup(
            type = BookshelfGroupBy.Directory,
            name = "SharedDir",
            books = listOf(soloA, soloB, collabAB),
            key = "SharedDir",
        )
        val subItems = buildSubGroupDisplayItems(
            parentGroup = parentDir,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Directory,
                subGroupBy = BookshelfGroupBy.Author,
                subGroupStyle = BookshelfSubGroupStyle.Section,
            ),
        )
        val allIds = subItems.map { it.id }
        assertEquals(allIds.size, allIds.toSet().size)
    }

    @Test
    fun groupByAuthor_keepsMultiVolumeCoAuthoredSeriesUnsplitEvenWithVariantFormattingAndGuestVolume() {
        val settings = BookshelfSettings(groupBy = BookshelfGroupBy.Author)
        val seriesBooks = (1..9).map { vol ->
            val rawAuthor = when (vol) {
                in 1..5 -> "大场鸫 / 小畑健"
                in 6..7 -> "小畑健；大場鶇"
                8 -> "大场鸫 / 小畑健"
                else -> "大场鸫 / 小畑健 / 客串作者"
            }
            Book(
                id = vol.toLong(),
                bookUuid = "dn-$vol",
                title = "系列 Vol.$vol",
                author = rawAuthor,
            )
        }

        val groups = buildBookshelfDisplayItems(
            books = seriesBooks,
            settings = settings,
            preferSimplifiedDisplay = true,
        ).filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }

        assertEquals(1, groups.size)
        val composite = groups.single()
        assertEquals(listOf("大场鸫", "小畑健"), composite.displayAuthors)
        assertEquals("大场鸫 / 小畑健", composite.name)
        assertEquals((1L..9L).toList(), composite.books.map { it.id })
    }

    @Test
    fun groupByAuthor_suppressesStrictSubsetCoAuthorsAcrossMultiVolumeSeriesAndBridgeCollabs() {
        val settings = BookshelfSettings(groupBy = BookshelfGroupBy.Author)

        // 1 本独著 + 9 本合著系列：B 完全是 A 的真子集，合并归入 A(10本)，不为 B 建子集组
        val soloA = Book(id = 1L, bookUuid = "s-a", title = "Solo A", author = "AuthorA")
        val collabSeries = (2..10).map { idx ->
            Book(id = idx.toLong(), bookUuid = "ab-$idx", title = "Series $idx", author = "AuthorA / AuthorB")
        }
        val soloPlusSeries = buildBookshelfDisplayItems(listOf(soloA) + collabSeries, settings)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group }
        assertEquals(1, soloPlusSeries.size)
        assertEquals("AuthorA", soloPlusSeries.single().name)
        assertEquals(10, soloPlusSeries.single().bookCount)

        // 无独著但存在桥梁作者 A（3 本 A/B + 2 本 A/C）：B 与 C 均被 A 严格真包含，归拢到 A(5本)
        val bridgeBooks = listOf(
            Book(id = 11L, bookUuid = "b-1", title = "AB 1", author = "AuthorA / AuthorB"),
            Book(id = 12L, bookUuid = "b-2", title = "AB 2", author = "AuthorA / AuthorB"),
            Book(id = 13L, bookUuid = "b-3", title = "AB 3", author = "AuthorA / AuthorB"),
            Book(id = 14L, bookUuid = "b-4", title = "AC 1", author = "AuthorA / AuthorC"),
            Book(id = 15L, bookUuid = "b-5", title = "AC 2", author = "AuthorA / AuthorC"),
        )
        val bridgeGroups = buildBookshelfDisplayItems(bridgeBooks, settings)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group }
        assertEquals(1, bridgeGroups.size)
        assertEquals("AuthorA", bridgeGroups.single().name)
        assertEquals(5, bridgeGroups.single().bookCount)

        // 三角互不包含合著：每位作者均有独立书目集合，均保留为独立分组
        val triangleBooks = listOf(
            Book(id = 21L, bookUuid = "t-1", title = "AB", author = "AuthorA / AuthorB"),
            Book(id = 22L, bookUuid = "t-2", title = "BC", author = "AuthorB / AuthorC"),
            Book(id = 23L, bookUuid = "t-3", title = "AC", author = "AuthorA / AuthorC"),
        )
        val triangleGroups = buildBookshelfDisplayItems(triangleBooks, settings)
            .filterIsInstance<BookshelfDisplayItem.Group>()
            .map { it.group }
        assertEquals(setOf("AuthorA", "AuthorB", "AuthorC"), triangleGroups.map { it.name }.toSet())
        assertEquals(setOf(21L, 23L), triangleGroups.first { it.name == "AuthorA" }.books.map { it.id }.toSet())
        assertEquals(setOf(21L, 22L), triangleGroups.first { it.name == "AuthorB" }.books.map { it.id }.toSet())
        assertEquals(setOf(22L, 23L), triangleGroups.first { it.name == "AuthorC" }.books.map { it.id }.toSet())
    }

    @Test
    fun groupByAuthor_interceptsExplicitCompositeAliasBeforeIndividualAuthorSets() {
        val compositeRule = GroupAliasRule(
            id = "team-clamp",
            scope = GroupAliasScope.Author,
            canonicalName = "CLAMP",
            aliases = listOf("AuthorA / AuthorB"),
        )
        val books = listOf(
            Book(id = 1L, bookUuid = "c-1", title = "Collab 1", author = "AuthorA；AuthorB"),
            Book(id = 2L, bookUuid = "c-2", title = "Collab 2", author = "AuthorA / AuthorB"),
            Book(id = 3L, bookUuid = "c-3", title = "Solo A", author = "AuthorA"),
        )
        val groups = buildBookshelfDisplayItems(
            books = books,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                groupAliasRules = listOf(compositeRule),
            ),
        ).filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }

        assertEquals(2, groups.size)
        val teamGroup = groups.first { it.key == "alias:team-clamp" }
        assertEquals("CLAMP", teamGroup.name)
        assertTrue(teamGroup.displayAuthors.isEmpty())
        assertEquals(listOf(1L, 2L), teamGroup.books.map { it.id })

        val soloGroup = groups.first { it.name == "AuthorA" }
        assertEquals(listOf(3L), soloGroup.books.map { it.id })
    }

    @Test
    fun groupBySubject_foldsCjkVariantsSupportsMultiTagBooksAndKeepsUntaggedSeparate() {
        val book1 = Book(id = 1L, bookUuid = "s-1", title = "A", subjects = "轻小说, 悬疑")
        val book2 = Book(id = 2L, bookUuid = "s-2", title = "B", subjects = "輕小說, 科幻")
        val book3 = Book(id = 3L, bookUuid = "s-3", title = "C", subjects = null)

        val items = buildBookshelfDisplayItems(
            books = listOf(book1, book2, book3),
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Subject,
                sortBy = BookshelfSortBy.Title,
                sortOrder = BookshelfSortOrder.Ascending,
            ),
            preferSimplifiedDisplay = true,
        )

        val groups = items.filterIsInstance<BookshelfDisplayItem.Group>().map { it.group }
        val singles = items.filterIsInstance<BookshelfDisplayItem.SingleBook>().map { it.book }

        assertEquals(listOf(3L), singles.map { it.id })
        val lnGroup = groups.first { it.name == "轻小说" }
        assertEquals(setOf(1L, 2L), lnGroup.books.map { it.id }.toSet())
        assertEquals(setOf("轻小说", "悬疑", "科幻"), groups.map { it.name }.toSet())

        val parent = BookGroup(type = BookshelfGroupBy.Origin, name = "Local", books = listOf(book1, book2, book3), key = "Local")
        val subItems = buildSubGroupDisplayItems(
            parentGroup = parent,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Origin,
                subGroupBy = BookshelfGroupBy.Subject,
                subGroupStyle = BookshelfSubGroupStyle.Section,
            ),
        )
        val ids = subItems.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun wordCountAndFileSizeSort_areIndependentSinkZeroValuesAndAggregateForGroups() {
        fun metricBook(id: Long, title: String, author: String, wordCount: Long, fileSize: Long) = Book(
            id = id,
            bookUuid = "m-$id",
            title = title,
            author = author,
            wordCount = wordCount,
            source = BookSource(bookId = id, fileSize = fileSize),
        )

        val shortHeavy = metricBook(1L, "Artbook", "AuthorA", wordCount = 12_000L, fileSize = 50_000_000L)
        val longLight = metricBook(2L, "Epic", "AuthorB", wordCount = 900_000L, fileSize = 1_200_000L)
        val missingBoth = metricBook(3L, "Stream", "AuthorC", wordCount = 0L, fileSize = 0L)
        val books = listOf(shortHeavy, longLight, missingBoth)

        assertEquals(
            listOf(2L, 1L, 3L),
            sortBookshelfBooks(books, BookshelfSortBy.WordCount, BookshelfSortOrder.Descending).map { it.id },
        )
        assertEquals(
            listOf(1L, 2L, 3L),
            sortBookshelfBooks(books, BookshelfSortBy.WordCount, BookshelfSortOrder.Ascending).map { it.id },
        )
        assertEquals(
            listOf(1L, 2L, 3L),
            sortBookshelfBooks(books, BookshelfSortBy.FileSize, BookshelfSortOrder.Descending).map { it.id },
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            sortBookshelfBooks(books, BookshelfSortBy.FileSize, BookshelfSortOrder.Ascending).map { it.id },
        )

        val wordGrouped = buildBookshelfDisplayItems(
            books = books,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                sortBy = BookshelfSortBy.WordCount,
                sortOrder = BookshelfSortOrder.Descending,
            ),
        ).filterIsInstance<BookshelfDisplayItem.Group>().map { it.group.name }
        assertEquals(listOf("AuthorB", "AuthorA", "AuthorC"), wordGrouped)

        val sizeGrouped = buildBookshelfDisplayItems(
            books = books,
            settings = BookshelfSettings(
                groupBy = BookshelfGroupBy.Author,
                sortBy = BookshelfSortBy.FileSize,
                sortOrder = BookshelfSortOrder.Descending,
            ),
        ).filterIsInstance<BookshelfDisplayItem.Group>().map { it.group.name }
        assertEquals(listOf("AuthorA", "AuthorB", "AuthorC"), sizeGrouped)
    }

    @Test
    fun roamGroupingAndPerFieldNullableOverrides_inheritUntilExplicitlyChanged() {
        assertFalse(BookshelfGroupBy.CoverHue in BookshelfGroupBy.availableFor(BookshelfViewMode.Grid))
        assertFalse(BookshelfGroupBy.CoverHue in BookshelfGroupBy.availableFor(BookshelfViewMode.List))
        assertTrue(BookshelfGroupBy.CoverHue in BookshelfGroupBy.availableFor(BookshelfViewMode.Roam))
        assertTrue(BookshelfGroupBy.CoverHue.availableSubGroups().isEmpty())
        assertEquals(BookshelfGroupBy.None, sanitizeSubGroupBy(BookshelfGroupBy.Author, BookshelfGroupBy.CoverHue))

        var settings = BookshelfSettings(
            viewMode = BookshelfViewMode.Grid,
            groupBy = BookshelfGroupBy.Author,
            subGroupBy = BookshelfGroupBy.Series,
            sortBy = BookshelfSortBy.Title,
            sortOrder = BookshelfSortOrder.Ascending,
        )

        // Switching to Roam without overrides inherits Grid/List settings.
        settings = settings.copy(viewMode = BookshelfViewMode.Roam)
        assertEquals(BookshelfGroupBy.Author, settings.effectiveGroupBy)
        assertEquals(BookshelfGroupBy.Series, settings.effectiveSubGroupBy)
        assertEquals(BookshelfSortBy.Title, settings.effectiveSortBy)
        assertEquals(BookshelfSortOrder.Ascending, settings.effectiveSortOrder)

        // Changing groupBy in Roam fixes roamGroupBy only; sortBy/sortOrder keep inheriting Grid/List.
        settings = settings.withGroupByForActiveView(BookshelfGroupBy.CoverHue)
        assertEquals(BookshelfGroupBy.CoverHue, settings.effectiveGroupBy)
        assertEquals(BookshelfGroupBy.None, settings.effectiveSubGroupBy)
        assertEquals(BookshelfGroupBy.Author, settings.groupBy)

        // Switching back to Grid preserves Grid's groupBy and keeps following Grid's sort edits.
        settings = settings.copy(viewMode = BookshelfViewMode.Grid)
        assertEquals(BookshelfGroupBy.Author, settings.effectiveGroupBy)
        settings = settings.withSortByForActiveView(BookshelfSortBy.WordCount)
        assertEquals(BookshelfSortBy.WordCount, settings.sortBy)

        // Returning to Roam retains CoverHue while un-overridden sortBy follows Grid's WordCount.
        settings = settings.copy(viewMode = BookshelfViewMode.Roam)
        assertEquals(BookshelfGroupBy.CoverHue, settings.effectiveGroupBy)
        assertEquals(BookshelfSortBy.WordCount, settings.effectiveSortBy)

        // Fixing sortOrder in Roam does not affect Grid/List, and Grid changes no longer override Roam.
        settings = settings.withSortOrderForActiveView(BookshelfSortOrder.Random)
        assertEquals(BookshelfSortOrder.Random, settings.effectiveSortOrder)
        assertEquals(BookshelfSortOrder.Ascending, settings.sortOrder)

        settings = settings.copy(viewMode = BookshelfViewMode.Grid)
            .withSortOrderForActiveView(BookshelfSortOrder.Descending)
            .withGroupByForActiveView(BookshelfGroupBy.Directory)
        assertEquals(BookshelfGroupBy.Directory, settings.effectiveGroupBy)
        assertEquals(BookshelfSortOrder.Descending, settings.effectiveSortOrder)

        val backInRoam = settings.copy(viewMode = BookshelfViewMode.Roam)
        assertEquals(BookshelfGroupBy.CoverHue, backInRoam.effectiveGroupBy)
        assertEquals(BookshelfSortOrder.Random, backInRoam.effectiveSortOrder)
        assertEquals(BookshelfSortBy.WordCount, backInRoam.effectiveSortBy)

        // Per-category config mirrors the exact same nullable override semantics.
        val categoryKey = "${BookshelfCategory.Custom.PREFIX}99"
        val catConfig = BookshelfCategoryViewConfig(
            viewMode = BookshelfViewMode.Roam,
            groupBy = BookshelfGroupBy.Author,
            sortBy = BookshelfSortBy.DateAdded,
            sortOrder = BookshelfSortOrder.Descending,
        ).withGroupByForActiveView(BookshelfGroupBy.CoverHue)
            .withSortOrderForActiveView(BookshelfSortOrder.Random)
        val resolvedCat = BookshelfSettings(
            rememberCategoryView = true,
            categoryViewConfigs = mapOf(categoryKey to catConfig),
        ).resolveForCategoryKey(categoryKey)
        assertEquals(BookshelfGroupBy.CoverHue, resolvedCat.effectiveGroupBy)
        assertEquals(BookshelfSortOrder.Random, resolvedCat.effectiveSortOrder)
        assertEquals(BookshelfSortBy.DateAdded, resolvedCat.effectiveSortBy)
        assertEquals(BookshelfGroupBy.Author, resolvedCat.groupBy)
    }
}
