package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.net.Uri
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.preferences.AppearanceSettingsStore
import com.dollchestra.aperire.data.preferences.BookManagementSettingsStore
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.preferences.SyncSettingsStore
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.NativeFootnotePatch
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import com.dollchestra.aperire.domain.system.DataScopeOptions
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SyncCoordinatorNotesRestoreTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) { database.clearAllTables() }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        tempDir = Files.createTempDirectory("sync-notes-restore-test").toFile()

        bookRepository = BookRepository(context)
        categoryRepository = CategoryRepository(context)
        annotationRepository = AnnotationRepository(context)
        bookLibraryService = BookLibraryService(
            context = context,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
        )
    }

    @After
    fun tearDown() {
        runBlocking(Dispatchers.IO) { database.clearAllTables() }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        tempDir.deleteRecursively()
    }

    @Test
    fun unifiedBookmarksAndNativePatches_roundTripLwwMergePinAndTombstoneSuppression() = runBlocking {
        val bookFile = File(tempDir, "notes-sync.txt").apply {
            writeText("第一章 起点\n星辰落入海面。")
        }
        val bookId = bookLibraryService.importBook(
            uri = Uri.fromFile(bookFile),
            displayName = bookFile.name,
            isReference = false
        )
        val book = requireNotNull(bookRepository.getBook(bookId))

        annotationRepository.saveBookmark(
            Bookmark(
                bookmarkUuid = "note-u1",
                bookId = bookId,
                chapterIndex = 0,
                charOffset = 10,
                chapterTitle = "第一章 起点",
                title = "第一章 起点",
                content = "旧版本笔记",
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
        )
        annotationRepository.saveBookmark(
            Bookmark(
                bookmarkUuid = "fn-u1",
                bookId = bookId,
                chapterIndex = 0,
                charOffset = 0,
                endCharOffset = 2,
                quote = "星辰",
                textPrefix = "",
                textSuffix = "落入海面。",
                content = "自定义弹注",
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
        )
        annotationRepository.saveNativeFootnotePatch(
            NativeFootnotePatch(
                patchUuid = "patch-1",
                bookId = bookId,
                chapterIndex = 0,
                nativeKey = "href:#fn1",
                nativeAnchorId = "fn1",
                op = NativeFootnotePatchOp.OVERRIDE,
                content = "修订原书注释",
                createdAt = 1_000L,
                updatedAt = 1_000L,
            )
        )

        val coordinator = SyncCoordinator(
            context = context,
            bookRepository = bookRepository,
            categoryRepository = categoryRepository,
            annotationRepository = annotationRepository,
            syncSettingsStore = SyncSettingsStore(context),
            appearanceSettingsStore = AppearanceSettingsStore(context),
            readingSettingsStore = ReadingSettingsStore(context),
            bookshelfSettingsStore = BookshelfSettingsStore(context),
            bookManagementSettingsStore = BookManagementSettingsStore(context)
        )
        val exportedJson = coordinator.buildSnapshotPayloadJson(DataScopeOptions.ALL)
        val summary = coordinator.parseSnapshotSummary(exportedJson)
        assertEquals(2, summary.bookmarkCount)

        val remoteUpdated = SyncJson.decodeFromString(SnapshotPayload.serializer(), exportedJson).let { base ->
            base.copy(
                bookmarks = base.bookmarks?.map { bm ->
                    when (bm.bookmarkUuid) {
                        "note-u1" -> bm.copy(
                            content = "远端新版本笔记",
                            pinnedAt = 9_999L,
                            updatedAt = Long.MAX_VALUE / 2,
                        )
                        "fn-u1" -> bm.copy(
                            updatedAt = Long.MAX_VALUE / 2,
                            deletedAt = Long.MAX_VALUE / 2,
                        )
                        else -> bm
                    }
                },
                nativeFootnotePatches = base.nativeFootnotePatches?.map { patch ->
                    patch.copy(content = "远端修订原书注释", updatedAt = Long.MAX_VALUE / 2)
                }
            )
        }
        val mergeResult = coordinator.mergeRemoteSnapshotJson(
            content = coordinator.encodeSnapshot(remoteUpdated),
            scope = DataScopeOptions.ALL
        )
        assertEquals(1, mergeResult.restoredBookmarkCount)

        val bookmarksAfter = annotationRepository.getActiveBookmarks(book.id)
        assertEquals(1, bookmarksAfter.size)
        assertEquals("远端新版本笔记", bookmarksAfter.single().content)
        assertNotNull(bookmarksAfter.single().pinnedAt)

        val patchesAfter = annotationRepository.getActiveNativeFootnotePatches(book.id)
        assertEquals(1, patchesAfter.size)
        assertEquals("远端修订原书注释", patchesAfter.single().content)
    }
}
