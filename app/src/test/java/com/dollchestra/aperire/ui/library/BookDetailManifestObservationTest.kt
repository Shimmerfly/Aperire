package com.dollchestra.aperire.ui.library

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.testutil.pumpUntil
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BookDetailManifestObservationTest {

    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService

    @Before
    fun setUp() {
        application = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(application)
        val categoryRepository = CategoryRepository(application)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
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
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun seedBookWithManifest(
        title: String,
        series: String? = null,
        seriesPosition: Float? = null,
        illustrations: List<BookIllustration> = emptyList(),
        tocJson: String? = null
    ): Long = runBlocking(Dispatchers.IO) {
        val uuid = UUID.randomUUID().toString()
        val bookId = database.bookDao().insertBook(
            BookEntity(
                bookUuid = uuid,
                title = title,
                author = "测试作者",
                series = series,
                seriesPosition = seriesPosition,
                totalChapters = 2
            )
        )
        database.bookDao().upsertSource(
            BookSourceEntity(
                bookId = bookId,
                localFileUri = "/sandbox/$uuid.epub",
                originalFileName = "$title.epub",
                fileSize = 4096L,
                format = "epub",
                charset = "UTF-8"
            )
        )
        database.bookDao().upsertManifest(
            BookManifestEntity(
                bookId = bookId,
                tocJson = tocJson,
                illustrationsJson = if (illustrations.isNotEmpty()) Json.encodeToString(illustrations) else null
            )
        )
        database.bookDao().insertChapters(
            listOf(
                ChapterEntity(
                    bookId = bookId,
                    index = 0,
                    title = "第 1 章",
                    startByteOffset = 0L,
                    byteLength = 1000L,
                    resourcePath = "text/ch0.xhtml",
                    charCount = 500L
                ),
                ChapterEntity(
                    bookId = bookId,
                    index = 1,
                    title = "第 2 章",
                    startByteOffset = 1000L,
                    byteLength = 1000L,
                    resourcePath = "text/ch1.xhtml",
                    charCount = 500L
                )
            )
        )
        bookId
    }

    @Test
    fun loadData_preservesManifestIllustrationsAcrossBookAndManifestUpdates() {
        val initialIllustrations = listOf(
            BookIllustration(
                path = "OEBPS/Images/scene1.jpg",
                chapterIndex = 0,
                chapterTitle = "第 1 章",
                width = 1200,
                height = 800,
                blockIndex = 0
            )
        )
        val bookId = seedBookWithManifest(
            title = "带插画轻小说",
            illustrations = initialIllustrations
        )

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state != null && state.illustrations.size == 1
        }

        runBlocking(Dispatchers.IO) {
            val current = database.bookDao().getBookById(bookId)!!
            database.bookDao().updateBook(current.book.copy(wordCount = 88_000L))
        }
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.wordCount == 88_000L
        }

        val afterBookUpdate = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(initialIllustrations, afterBookUpdate.illustrations)
        assertEquals(1, afterBookUpdate.galleryIllustrations.size)

        val harvestedIllustrations = initialIllustrations + BookIllustration(
            path = "OEBPS/Images/scene2.jpg",
            chapterIndex = 1,
            chapterTitle = "第 2 章",
            width = 1280,
            height = 720,
            blockIndex = 1
        )
        runBlocking(Dispatchers.IO) {
            bookRepository.saveIllustrations(bookId, harvestedIllustrations)
        }
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.illustrations?.size == 2
        }

        val afterManifestUpdate = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(harvestedIllustrations, afterManifestUpdate.illustrations)
    }

    @Test
    fun selectBook_loadsAndPreservesTargetVolumeIllustrations() {
        val vol1Illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/v1_p1.jpg", chapterIndex = 0, width = 1000, height = 1400)
        )
        val vol2Illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/v2_p1.jpg", chapterIndex = 0, width = 1000, height = 1400),
            BookIllustration(path = "OEBPS/Images/v2_p2.jpg", chapterIndex = 1, width = 1000, height = 1400)
        )
        val vol1Id = seedBookWithManifest(
            title = "插画系列 1",
            series = "插画系列",
            seriesPosition = 1f,
            illustrations = vol1Illustrations
        )
        val vol2Id = seedBookWithManifest(
            title = "插画系列 2",
            series = "插画系列",
            seriesPosition = 2f,
            illustrations = vol2Illustrations
        )

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = vol1Id,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService
        )

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol1Id && state.illustrations == vol1Illustrations
        }

        viewModel.selectBook(vol2Id)
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol2Id && state.illustrations == vol2Illustrations
        }

        viewModel.selectBook(vol1Id)
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.id == vol1Id && state.illustrations == vol1Illustrations
        }
        runBlocking(Dispatchers.IO) {
            database.bookDao().updateLastRead(vol1Id, 999_999L)
        }
        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.lastReadAt == 999_999L
        }

        val finalReady = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(vol1Illustrations, finalReady.illustrations)
    }

    @Test
    fun loadData_doesNotOverwriteNewerObservedBookUpdate() {
        val illustrations = listOf(
            BookIllustration(path = "OEBPS/Images/v1_p1.jpg", chapterIndex = 0, width = 1000, height = 1400)
        )
        val bookId = seedBookWithManifest(
            title = "竞态回归测试",
            illustrations = illustrations
        )
        val staleSnapshotLoaded = CompletableDeferred<Unit>()
        val releaseStaleLoad = CompletableDeferred<Unit>()

        val viewModel = BookDetailViewModel(
            application = application,
            bookId = bookId,
            bookRepository = bookRepository,
            annotationRepository = annotationRepository,
            bookLibraryService = bookLibraryService,
            ensureMetadata = { id ->
                val stale = bookLibraryService.ensureBookMetadata(id)
                staleSnapshotLoaded.complete(Unit)
                releaseStaleLoad.await()
                stale
            }
        )

        pumpUntil { staleSnapshotLoaded.isCompleted }

        runBlocking(Dispatchers.IO) {
            database.bookDao().updateLastRead(bookId, 999_999L)
        }
        pumpUntil {
            bookRepository.peekBook(bookId)?.lastReadAt == 999_999L
        }

        releaseStaleLoad.complete(Unit)

        pumpUntil {
            val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
            state?.book?.lastReadAt == 999_999L
        }

        val finalReady = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
        assertEquals(999_999L, finalReady.book.lastReadAt)
        assertEquals(illustrations, finalReady.illustrations)
    }

    @Test
    fun loadData_harvestsIllustrationsOnDemandFromArchiveWithoutOpeningReader() {
        val tempDir = Files.createTempDirectory("book-detail-harvest-test").toFile()
        try {
            val imageBytes = createPngBytes(600, 900, Color.rgb(80, 120, 200))
            val chapter0Html = """
                <html><body><p>正文开篇内容测试</p><p><img src="../Images/plate01.png" alt="彩插一"/></p></body></html>
            """.trimIndent()
            val epubFile = createMinimalEpub(
                dir = tempDir,
                name = "illustrated.epub",
                entries = mapOf(
                    "OEBPS/Text/ch0.xhtml" to chapter0Html.toByteArray(),
                    "OEBPS/Text/ch1.xhtml" to "<html><body><p>第二章正文内容</p></body></html>".toByteArray(),
                    "OEBPS/Images/plate01.png" to imageBytes
                )
            )
            val bookId = seedArchiveBook(
                title = "未进阅读器带插图书",
                filePath = epubFile.absolutePath,
                chapterPaths = listOf("OEBPS/Text/ch0.xhtml", "OEBPS/Text/ch1.xhtml")
            )

            val viewModel = BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )

            pumpUntil {
                val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
                state != null && state.illustrations.size == 1
            }

            val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
            assertEquals("OEBPS/Images/plate01.png", ready.illustrations.first().path)
            assertEquals(600, ready.illustrations.first().width)
            assertEquals(900, ready.illustrations.first().height)

            val persistedManifest = runBlocking(Dispatchers.IO) { database.bookDao().getManifest(bookId) }
            assertTrue(persistedManifest?.illustrationsJson?.contains("OEBPS/Images/plate01.png") == true)

            val harvestInvocations = AtomicInteger(0)
            val reopenedVm = BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService,
                ensureIllustrations = { id ->
                    harvestInvocations.incrementAndGet()
                    bookLibraryService.ensureBookIllustrations(id)
                }
            )
            pumpUntil {
                val state = reopenedVm.uiState.value.loadState as? BookDetailLoadState.Ready
                state != null && state.illustrations.size == 1
            }
            assertEquals(0, harvestInvocations.get())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun loadData_persistsEmptyArrayMarkerWhenArchiveHasNoIllustrations() {
        val tempDir = Files.createTempDirectory("book-detail-empty-harvest-test").toFile()
        try {
            val epubFile = createMinimalEpub(
                dir = tempDir,
                name = "text-only.epub",
                entries = mapOf(
                    "OEBPS/Text/ch0.xhtml" to """<html><body><p>纯文字无插图章节正文</p></body></html>""".toByteArray()
                )
            )
            val bookId = seedArchiveBook(
                title = "纯文字EPUB",
                filePath = epubFile.absolutePath,
                chapterPaths = listOf("OEBPS/Text/ch0.xhtml")
            )

            val viewModel = BookDetailViewModel(
                application = application,
                bookId = bookId,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )

            pumpUntil {
                val state = viewModel.uiState.value.loadState as? BookDetailLoadState.Ready
                state?.book?.illustrationsJson == "[]"
            }

            val persistedManifest = runBlocking(Dispatchers.IO) { database.bookDao().getManifest(bookId) }
            assertEquals("[]", persistedManifest?.illustrationsJson)
            val ready = viewModel.uiState.value.loadState as BookDetailLoadState.Ready
            assertTrue(ready.illustrations.isEmpty())
            assertTrue(ready.galleryIllustrations.isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun resolveImageBytes_explicitBookIdReadsTargetBookEvenAfterSwitchingActiveVolume() {
        val tempDir = Files.createTempDirectory("book-detail-scoped-image-test").toFile()
        try {
            val vol1Bytes = createPngBytes(200, 200, Color.RED)
            val vol2Bytes = createPngBytes(200, 200, Color.BLUE)
            val vol1File = createMinimalEpub(
                dir = tempDir,
                name = "vol1.epub",
                entries = mapOf("OEBPS/Images/shared.png" to vol1Bytes)
            )
            val vol2File = createMinimalEpub(
                dir = tempDir,
                name = "vol2.epub",
                entries = mapOf("OEBPS/Images/shared.png" to vol2Bytes)
            )
            val vol1Id = seedArchiveBook(
                title = "分卷一",
                filePath = vol1File.absolutePath,
                chapterPaths = listOf("OEBPS/Text/ch0.xhtml"),
                illustrationsJson = "[]"
            )
            val vol2Id = seedArchiveBook(
                title = "分卷二",
                filePath = vol2File.absolutePath,
                chapterPaths = listOf("OEBPS/Text/ch0.xhtml"),
                illustrationsJson = "[]"
            )

            val viewModel = BookDetailViewModel(
                application = application,
                bookId = vol1Id,
                bookRepository = bookRepository,
                annotationRepository = annotationRepository,
                bookLibraryService = bookLibraryService
            )
            pumpUntil {
                (viewModel.uiState.value.loadState as? BookDetailLoadState.Ready)?.book?.id == vol1Id
            }

            viewModel.selectBook(vol2Id)
            pumpUntil {
                (viewModel.uiState.value.loadState as? BookDetailLoadState.Ready)?.book?.id == vol2Id
            }

            val resolvedVol1 = runBlocking {
                viewModel.resolveImageBytes("OEBPS/Images/shared.png", targetBookId = vol1Id)
            }
            val resolvedVol2 = runBlocking {
                viewModel.resolveImageBytes("OEBPS/Images/shared.png", targetBookId = vol2Id)
            }
            assertArrayEquals(vol1Bytes, resolvedVol1)
            assertArrayEquals(vol2Bytes, resolvedVol2)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun seedArchiveBook(
        title: String,
        filePath: String,
        chapterPaths: List<String>,
        illustrationsJson: String? = null
    ): Long = runBlocking(Dispatchers.IO) {
        val uuid = UUID.randomUUID().toString()
        val bookId = database.bookDao().insertBook(
            BookEntity(
                bookUuid = uuid,
                title = title,
                author = "测试作者",
                totalChapters = chapterPaths.size
            )
        )
        database.bookDao().upsertSource(
            BookSourceEntity(
                bookId = bookId,
                localFileUri = filePath,
                originalFileName = "$title.epub",
                fileSize = File(filePath).length(),
                format = "epub",
                charset = "UTF-8"
            )
        )
        database.bookDao().upsertManifest(
            BookManifestEntity(
                bookId = bookId,
                tocJson = null,
                illustrationsJson = illustrationsJson
            )
        )
        database.bookDao().insertChapters(
            chapterPaths.mapIndexed { idx, path ->
                ChapterEntity(
                    bookId = bookId,
                    index = idx,
                    title = "第 ${idx + 1} 章",
                    startByteOffset = idx * 100L,
                    byteLength = 100L,
                    resourcePath = path,
                    charCount = 0L
                )
            }
        )
        bookId
    }

    private fun createMinimalEpub(
        dir: File,
        name: String,
        entries: Map<String, ByteArray>
    ): File {
        val file = File(dir, name)
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun createPngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }
}
