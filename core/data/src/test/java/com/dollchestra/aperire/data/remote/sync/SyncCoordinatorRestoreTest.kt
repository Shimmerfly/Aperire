package com.dollchestra.aperire.data.remote.sync

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookMetadataPayload
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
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
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.book.SourceAvailability
import com.dollchestra.aperire.domain.library.CategoryAutoRule
import com.dollchestra.aperire.domain.library.CategoryRuleCondition
import com.dollchestra.aperire.domain.library.CategoryRuleField
import com.dollchestra.aperire.domain.library.CategoryRuleMatchMode
import com.dollchestra.aperire.domain.library.CategoryRuleOperator
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.reader.CustomFontItem
import com.dollchestra.aperire.domain.reader.FontClassification
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.system.DataScopeOptions
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SyncCoordinatorRestoreTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var bookRepository: BookRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var annotationRepository: AnnotationRepository
    private lateinit var bookLibraryService: BookLibraryService
    private lateinit var tempDir: File

    private val syncJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir = Files.createTempDirectory("sync-restore-test").toFile()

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
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        tempDir.deleteRecursively()
    }

    @Test
    fun restoreLocalSnapshot_emptyLibraryRestoresOnShelfArchiveAndReimportRevivesSeamlessly() = runBlocking {
        val bookFile = File(tempDir, "earthsea.txt").apply {
            writeText("第一章 雾中岛\n格得诞生在贡特岛。\n\n第二章 阴影\n他踏上前往柔克学院的旅程。")
        }
        val originalBookId = bookLibraryService.importBook(
            uri = Uri.fromFile(bookFile),
            displayName = bookFile.name,
            isReference = false,
            categoryName = "奇幻"
        )
        val originalBook = requireNotNull(bookRepository.getBook(originalBookId))
        val hash = requireNotNull(originalBook.fileHash)

        bookRepository.saveProgressBatch(
            progresses = listOf(
                ReadingProgress(
                    bookId = originalBookId,
                    resumeChapterIndex = 1,
                    resumeCharOffset = 8,
                    resumeChapterProgress = 0.5f,
                    resumeProgressPercent = 0.72f,
                    readChapterIndex = 1,
                    readCharOffset = 8,
                    readChapterProgress = 0.5f,
                    readProgressPercent = 0.72f,
                    updatedAt = 2_000L
                )
            ),
            updateLastReads = mapOf(originalBookId to 2_000L)
        )
        annotationRepository.upsertBookmarks(
            listOf(
                Bookmark(
                    bookmarkUuid = "bm-earthsea-1",
                    bookId = originalBookId,
                    chapterIndex = 1,
                    charOffset = 4,
                    chapterTitle = "第二章 阴影",
                    title = "柔克学院",
                    snippet = "他踏上前往柔克学院的旅程。",
                    createdAt = 1_900L
                )
            )
        )
        bookRepository.insertReadingSessions(
            listOf(
                ReadingSession(
                    bookId = originalBookId,
                    startedAt = 1_500L,
                    endedAt = 2_000L,
                    startChapterIndex = 0,
                    endChapterIndex = 1,
                    startChapterTitle = "第一章 雾中岛",
                    endChapterTitle = "第二章 阴影"
                )
            )
        )

        val exportedJson = createCoordinator().buildSnapshotPayloadJson(DataScopeOptions.ALL)
        val summary = createCoordinator().parseSnapshotSummary(exportedJson)
        assertEquals(1, summary.bookCount)
        assertEquals(1, summary.onShelfBookCount)
        assertEquals(0, summary.archivedBookCount)
        assertEquals(1, summary.historyCount)
        assertEquals(1, summary.bookmarkCount)

        // 模拟卸载重装：彻底清空数据库与沙盒文件并重建仓储实例后再恢复备份
        withContext(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        bookRepository = BookRepository(context)
        bookLibraryService = BookLibraryService(
            context = context,
            categoryRepository = categoryRepository,
            bookRepository = bookRepository
        )

        val restoreResult = createCoordinator().restoreLocalSnapshotJson(exportedJson, DataScopeOptions.ALL)
        assertEquals(1, restoreResult.restoredBookCount)
        assertEquals(1, restoreResult.onShelfBookCount)
        assertEquals(0, restoreResult.archivedBookCount)
        assertEquals(1, restoreResult.restoredHistoryCount)
        assertEquals(1, restoreResult.restoredBookmarkCount)

        // 空库恢复保留在架书目档案（无本地文件），完整还原历史/进度/书签/分类与历史指纹
        val onShelf = database.bookDao().getAllBooksSnapshot().map { it.toDomain() }
        assertEquals(1, onShelf.size)
        val restoredArchive = onShelf.single()
        assertEquals(ShelfState.ON_SHELF, restoredArchive.shelfState)
        assertEquals(originalBook.bookUuid, restoredArchive.bookUuid)
        assertEquals(originalBook.title, restoredArchive.title)
        assertFalse(restoredArchive.hasLocalSource)
        assertEquals(SourceAvailability.UNATTACHED, restoredArchive.sourceAvailability)
        assertEquals("", restoredArchive.fileUri)
        assertEquals(CoverProbeState.MISSING, restoredArchive.coverProbeState)
        assertEquals(listOf(hash), bookRepository.getAllFingerprints().map { it.fileHash })

        val restoredSessions = bookRepository.getAllReadingSessions()
        assertEquals(1, restoredSessions.size)
        assertEquals(restoredArchive.id, restoredSessions.single().bookId)
        assertEquals("第一章 雾中岛", restoredSessions.single().startChapterTitle)
        assertEquals("第二章 阴影", restoredSessions.single().endChapterTitle)

        val restoredProgress = bookRepository.getAllProgress().first()[restoredArchive.id]
        assertEquals(0.72f, restoredProgress?.resumeProgressPercent ?: 0f, 0.001f)
        val restoredBookmarks = annotationRepository.getAllBookmarks()
        assertEquals(1, restoredBookmarks.size)
        assertEquals("第二章 阴影", restoredBookmarks.single().chapterTitle)
        assertEquals(1, categoryRepository.getAllCategoryBindings().size)

        // 后续重新导入同指纹原书：原地挂接，保留原 bookId 与全部历史/进度/书签/分类
        val revivedBookId = bookLibraryService.importBook(
            uri = Uri.fromFile(bookFile),
            displayName = bookFile.name,
            isReference = false
        )
        assertEquals(restoredArchive.id, revivedBookId)
        val revivedBook = requireNotNull(bookRepository.getBook(revivedBookId))
        assertTrue(revivedBook.isOnShelf)
        assertTrue(revivedBook.hasLocalSource)
        assertTrue(revivedBook.fileUri.isNotBlank())
        assertEquals(1, bookRepository.getAllBooksIncludingArchivedSnapshot().size)
        assertEquals(1, bookRepository.getAllReadingSessions().size)
        assertEquals(1, annotationRepository.getAllBookmarks().size)
        assertEquals(1, categoryRepository.getAllCategoryBindings().size)
        assertEquals(0.72f, bookRepository.getAllProgress().first()[revivedBookId]?.resumeProgressPercent ?: 0f, 0.001f)
    }

    @Test
    fun restoreLocalSnapshotJson_ignoresOrphanRecordsReferencingUnknownBookUuid() = runBlocking {
        val orphanPayload = SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            updatedAt = 5_000L,
            books = emptyList(),
            history = listOf(
                SnapshotHistoryRecord(
                    bookUuid = "unknown-book-uuid",
                    startedAt = 1_000L,
                    endedAt = 2_000L,
                    startChapterIndex = 0,
                    endChapterIndex = 1
                )
            ),
            bookmarks = listOf(
                SnapshotBookmarkRecord(
                    bookmarkUuid = "orphan-bm-1",
                    bookUuid = "unknown-book-uuid",
                    chapterIndex = 0,
                    charOffset = 10,
                    title = "孤立书签"
                )
            )
        )
        val payloadJson = syncJson.encodeToString(SnapshotPayload.serializer(), orphanPayload)

        val result = createCoordinator().restoreLocalSnapshotJson(payloadJson, DataScopeOptions.ALL)
        assertEquals(0, result.restoredBookCount)
        assertEquals(0, result.restoredHistoryCount)
        assertEquals(0, result.restoredBookmarkCount)
        assertTrue(bookRepository.getAllBooksIncludingArchivedSnapshot().isEmpty())
    }

    @Test
    fun aperireArchiveIO_roundTrip_preservesManifestSnapshotAndWebpCovers() {
        val rawPng = createSamplePngBytes(width = 320, height = 480, color = Color.rgb(45, 95, 165))
        val stagedCover = File(tempDir, "staged_cover.webp")
        BookStorageHelper.writeNormalizedCover(rawPng, stagedCover)
        val coverBytes = requireNotNull(BookStorageHelper.encodeBackupCoverWebp(stagedCover))
        val coverHash = BookStorageHelper.computeCoverHash(coverBytes)

        val snapshot = SnapshotPayload(
            schemaVersion = SNAPSHOT_SCHEMA_VERSION,
            deviceId = "Pixel-Test",
            deviceName = "Aperire-Test-Device",
            updatedAt = 123_456_789L,
            books = listOf(
                SnapshotBookRecord(
                    bookUuid = "archive-book-1",
                    shelfState = ShelfState.ON_SHELF,
                    title = "归档测试书",
                    coverHash = coverHash,
                    coverUpdatedAt = 123_456_000L
                )
            )
        )
        val snapshotJson = syncJson.encodeToString(SnapshotPayload.serializer(), snapshot)
        val manifest = AperireBackupManifest(
            formatVersion = SNAPSHOT_SCHEMA_VERSION,
            appVersionName = "2.0.0-test",
            deviceName = "Aperire-Test-Device",
            createdAt = 123_456_789L,
            scope = DataScopeOptions.ALL,
            stats = BackupManifestStats(
                bookCount = 1,
                onShelfBookCount = 1,
                archivedBookCount = 0,
                progressCount = 1,
                historyCount = 2,
                bookmarkCount = 3,
                categoryCount = 1,
                coverCount = 1,
                hasSettings = true
            )
        )

        val archiveBytes = ByteArrayOutputStream().use { out ->
            AperireArchiveIO.writeArchive(
                outputStream = out,
                manifest = manifest,
                snapshotJson = snapshotJson,
                covers = mapOf(coverHash to coverBytes)
            )
            out.toByteArray()
        }

        val parsedManifest = AperireArchiveIO.readManifest(ByteArrayInputStream(archiveBytes))
        assertEquals(manifest, parsedManifest)
        val summary = requireNotNull(parsedManifest).toSummary()
        assertEquals("2.0.0-test", summary.appVersionName)
        assertEquals("Aperire-Test-Device", summary.deviceName)
        assertEquals(1, summary.bookCount)
        assertEquals(1, summary.onShelfBookCount)
        assertEquals(1, summary.coverCount)
        assertEquals(3, summary.bookmarkCount)
        assertTrue(summary.hasSettings)

        val extractDir = File(tempDir, "extracted_covers")
        val readResult = AperireArchiveIO.readArchive(
            inputStream = ByteArrayInputStream(archiveBytes),
            extractCovers = true,
            coversDir = extractDir
        )
        assertEquals(manifest, readResult.manifest)
        assertEquals(snapshotJson, readResult.snapshotJson)
        assertEquals(setOf(coverHash), readResult.extractedCoverHashes)

        val extractedFile = File(extractDir, "$coverHash.${BookStorageHelper.COVER_IMAGE_EXTENSION}")
        assertTrue(extractedFile.isFile)
        assertArrayEquals(coverBytes, extractedFile.readBytes())
    }

    @Test
    fun restoreAperireArchive_emptyDbPreservesBooksCoversHistoryProgressAndCategories() = runBlocking {
        val dao = database.bookDao()
        val onShelfId = dao.insertBook(
            BookEntity(
                bookUuid = "uuid-on-shelf",
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = 5_000L,
                title = "三体：死神永生",
                author = "刘慈欣",
                description = "地球往事三部曲终章",
                series = "地球往事",
                seriesPosition = 3f,
                wordCount = 310_000L,
                totalChapters = 42,
                metadataJson = BookMetadataPayload(
                    publisher = "重庆出版社",
                    isbn = "978-7-229-03093-3",
                    language = "zh-CN",
                    subjects = "科幻,硬科幻",
                ).encodeOrNull(),
                metadataUpdatedAt = 5_000L,
                createdAt = 1_000L,
                lastReadAt = 8_000L
            )
        )
        dao.upsertFingerprint(
            BookFingerprintEntity(
                bookId = onShelfId,
                fileHash = "hash-onshelf-001",
                fileSize = 512_000L,
                format = "epub",
                recordedAt = 1_000L
            )
        )
        val coverA = bookRepository.replaceBookCoverFromBytes(
            onShelfId,
            createSamplePngBytes(200, 300, Color.rgb(20, 80, 160))
        ).getOrThrow()
        val coverAHash = requireNotNull(coverA.coverHash)

        val archivedId = dao.insertBook(
            BookEntity(
                bookUuid = "uuid-archived",
                shelfState = ShelfState.ON_SHELF,
                shelfStateUpdatedAt = 2_000L,
                title = "基地",
                author = "阿西莫夫",
                description = "银河帝国兴衰史",
                series = "基地系列",
                seriesPosition = 1f,
                wordCount = 180_000L,
                totalChapters = 24,
                metadataJson = BookMetadataPayload(
                    publisher = "江苏凤凰文艺出版社",
                    isbn = "978-7-5399-8267-0",
                ).encodeOrNull(),
                metadataUpdatedAt = 2_500L,
                createdAt = 1_500L,
                lastReadAt = 6_000L
            )
        )
        dao.upsertFingerprint(
            BookFingerprintEntity(
                bookId = archivedId,
                fileHash = "hash-archived-002",
                fileSize = 256_000L,
                format = "epub",
                recordedAt = 1_500L
            )
        )
        val coverB = bookRepository.replaceBookCoverFromBytes(
            archivedId,
            createSamplePngBytes(180, 270, Color.rgb(190, 80, 50))
        ).getOrThrow()
        val coverBHash = requireNotNull(coverB.coverHash)
        bookRepository.archiveBook(archivedId, releaseLocalFile = true)

        // Dual-track progress (resume behind read watermark)
        bookRepository.saveProgressBatch(
            progresses = listOf(
                ReadingProgress(
                    bookId = onShelfId,
                    resumeChapterIndex = 3,
                    resumeCharOffset = 120,
                    resumeChapterProgress = 0.35f,
                    resumeProgressPercent = 0.25f,
                    readChapterIndex = 18,
                    readCharOffset = 450,
                    readChapterProgress = 0.80f,
                    readProgressPercent = 0.85f,
                    updatedAt = 8_000L
                ),
                ReadingProgress(
                    bookId = archivedId,
                    resumeChapterIndex = 23,
                    resumeCharOffset = 900,
                    resumeChapterProgress = 1f,
                    resumeProgressPercent = 1f,
                    readChapterIndex = 23,
                    readCharOffset = 900,
                    readChapterProgress = 1f,
                    readProgressPercent = 1f,
                    updatedAt = 6_000L,
                    completedAt = 5_800L
                )
            )
        )
        bookRepository.insertReadingSessions(
            listOf(
                ReadingSession(
                    bookId = onShelfId,
                    startedAt = 7_000L,
                    endedAt = 8_000L,
                    startChapterIndex = 2,
                    endChapterIndex = 3,
                    startChapterTitle = "第二部 威慑纪元",
                    endChapterTitle = "第三部 广播纪元"
                ),
                ReadingSession(
                    bookId = archivedId,
                    startedAt = 5_000L,
                    endedAt = 6_000L,
                    startChapterIndex = 20,
                    endChapterIndex = 23,
                    startChapterTitle = "行商",
                    endChapterTitle = "商王"
                )
            )
        )
        annotationRepository.upsertBookmarks(
            listOf(
                Bookmark(
                    bookmarkUuid = "bm-3body-1",
                    bookId = onShelfId,
                    chapterIndex = 3,
                    charOffset = 88,
                    chapterTitle = "第三部 广播纪元",
                    title = "给岁月以文明",
                    snippet = "给时光以生命，而不是给生命以时光。",
                    createdAt = 7_500L
                )
            )
        )

        val autoRule = CategoryAutoRule(
            enabled = true,
            matchMode = CategoryRuleMatchMode.ANY,
            conditions = listOf(
                CategoryRuleCondition(
                    field = CategoryRuleField.Author,
                    operator = CategoryRuleOperator.CONTAINS,
                    value = "刘慈欣"
                )
            )
        )
        val catFirst = categoryRepository.createCategory(name = "精选", autoRule = null)
        val catHardSciFi = categoryRepository.createCategory(name = "硬科幻", autoRule = autoRule)
        categoryRepository.moveCategory(catHardSciFi.id, catFirst.id, isAfter = false)
        categoryRepository.addBookToCategory(onShelfId, catHardSciFi.id)
        categoryRepository.addBookToCategory(archivedId, catFirst.id)

        // Export full .aperire ZIP
        val coordinator = createCoordinator()
        val payload = coordinator.buildSnapshot(DataScopeOptions.ALL)
        val covers = coordinator.collectExportableCovers(payload)
        val manifest = coordinator.buildBackupManifest(payload, DataScopeOptions.ALL, covers.size)
        val archiveBytes = ByteArrayOutputStream().use { out ->
            AperireArchiveIO.writeArchive(
                outputStream = out,
                manifest = manifest,
                snapshotJson = coordinator.encodeSnapshot(payload),
                covers = covers
            )
            out.toByteArray()
        }

        // Completely wipe DB, books, covers and rebuild repositories
        withContext(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
        bookRepository = BookRepository(context)
        categoryRepository = CategoryRepository(context)
        annotationRepository = AnnotationRepository(context)

        val coversDir = File(context.filesDir, BookStorageHelper.COVERS_DIR)
        val readArchive = AperireArchiveIO.readArchive(
            inputStream = ByteArrayInputStream(archiveBytes),
            extractCovers = true,
            coversDir = coversDir
        )
        val restoreResult = createCoordinator().restoreLocalSnapshotJson(
            content = readArchive.snapshotJson,
            scope = DataScopeOptions.ALL,
            extractedCoverHashes = readArchive.extractedCoverHashes
        )

        assertEquals(2, restoreResult.restoredBookCount)
        assertEquals(1, restoreResult.onShelfBookCount)
        assertEquals(1, restoreResult.archivedBookCount)
        assertEquals(2, restoreResult.restoredHistoryCount)
        assertEquals(1, restoreResult.restoredBookmarkCount)
        assertEquals(2, restoreResult.restoredCoverCount)

        // Bookshelf query shows only ON_SHELF book; full archive query shows both without local source files
        val shelfBooks = database.bookDao().getAllBooksSnapshot().map { it.toDomain() }
        assertEquals(listOf("uuid-on-shelf"), shelfBooks.map { it.bookUuid })

        val allBooks = bookRepository.getAllBooksIncludingArchivedSnapshot().associateBy { it.bookUuid }
        assertEquals(2, allBooks.size)

        val restoredOnShelf = requireNotNull(allBooks["uuid-on-shelf"])
        assertEquals(ShelfState.ON_SHELF, restoredOnShelf.shelfState)
        assertFalse(restoredOnShelf.hasLocalSource)
        assertEquals("三体：死神永生", restoredOnShelf.title)
        assertEquals("刘慈欣", restoredOnShelf.author)
        assertEquals("地球往事", restoredOnShelf.series)
        assertEquals(3f, restoredOnShelf.seriesPosition)
        assertEquals("重庆出版社", restoredOnShelf.publisher)
        assertEquals("978-7-229-03093-3", restoredOnShelf.isbn)
        assertEquals(coverAHash, restoredOnShelf.coverHash)
        assertEquals(CoverProbeState.READY, restoredOnShelf.coverProbeState)
        assertTrue(BookStorageHelper.resolveCoverFileByHash(context, coverAHash).isFile)

        val restoredArchived = requireNotNull(allBooks["uuid-archived"])
        assertEquals(ShelfState.ARCHIVED, restoredArchived.shelfState)
        assertFalse(restoredArchived.hasLocalSource)
        assertEquals("基地", restoredArchived.title)
        assertEquals("阿西莫夫", restoredArchived.author)
        assertEquals(coverBHash, restoredArchived.coverHash)
        assertEquals(CoverProbeState.READY, restoredArchived.coverProbeState)
        assertTrue(BookStorageHelper.resolveCoverFileByHash(context, coverBHash).isFile)

        // Dual-track progress preserved accurately
        val progressA = requireNotNull(bookRepository.getProgress(restoredOnShelf.id))
        assertEquals(3, progressA.resumeChapterIndex)
        assertEquals(0.25f, progressA.resumeProgressPercent, 0.001f)
        assertEquals(18, progressA.readChapterIndex)
        assertEquals(0.85f, progressA.readProgressPercent, 0.001f)
        assertNull(progressA.completedAt)
        val progressB = requireNotNull(bookRepository.getProgress(restoredArchived.id))
        assertEquals(5_800L, progressB.completedAt)

        // Reading history & chapter titles preserved
        val sessionsByBook = bookRepository.getAllReadingSessions().groupBy { it.bookId }
        assertEquals("第二部 威慑纪元", sessionsByBook[restoredOnShelf.id]?.single()?.startChapterTitle)
        assertEquals("商王", sessionsByBook[restoredArchived.id]?.single()?.endChapterTitle)

        // Bookmark with chapterTitle preserved
        val restoredBookmark = annotationRepository.getAllBookmarks().single()
        assertEquals("bm-3body-1", restoredBookmark.bookmarkUuid)
        assertEquals("第三部 广播纪元", restoredBookmark.chapterTitle)
        assertEquals("给岁月以文明", restoredBookmark.title)

        // Categories with displayOrder & autoRule preserved
        val restoredCategories = categoryRepository.getAllCategories().first()
        assertEquals(listOf("硬科幻", "精选"), restoredCategories.map { it.name })
        assertEquals(listOf(0, 1), restoredCategories.map { it.displayOrder })
        assertEquals(autoRule, restoredCategories.first { it.name == "硬科幻" }.autoRule)
        assertEquals(
            listOf("硬科幻"),
            categoryRepository.getCategoriesForBook(restoredOnShelf.id).first().map { it.name }
        )
        assertEquals(
            listOf("精选"),
            categoryRepository.getCategoriesForBook(restoredArchived.id).first().map { it.name }
        )
    }

    @Test
    fun backupAndRestoreExcludeLocalFontSettingsAndPreserveDeviceFonts() = runBlocking {
        val localFont = CustomFontItem(
            id = "custom_device_font",
            name = "Device Serif",
            fileName = "font_device.ttf",
            fileSize = 1024L,
            classification = FontClassification.Serif
        )
        val readingStore = ReadingSettingsStore(context)
        readingStore.updateSettings(
            ReadingSettings(
                fontSizeSp = 21f,
                selectedThemeId = "grass",
                fontPreset = localFont.id,
                fallbackFontPresets = listOf("serif"),
                customFonts = listOf(localFont),
                customFontSpecimenText = "Sample"
            )
        )

        val coordinator = createCoordinator()
        val exported = coordinator.buildSnapshot(DataScopeOptions.ALL)
        val exportedReading = requireNotNull(exported.settings?.readingSettings)
        assertEquals(21f, exportedReading.fontSizeSp, 0.01f)
        assertEquals("grass", exportedReading.selectedThemeId)
        assertEquals(ReadingSettings.DEFAULT.fontPreset, exportedReading.fontPreset)
        assertTrue(exportedReading.fallbackFontPresets.isEmpty())
        assertTrue(exportedReading.customFonts.isEmpty())
        assertEquals("", exportedReading.customFontSpecimenText)

        // Simulate a legacy remote snapshot that still carries stale custom font references
        val remoteFont = CustomFontItem(
            id = "custom_stale_remote",
            name = "Stale Remote",
            fileName = "font_stale.ttf",
            fileSize = 2048L,
            classification = FontClassification.SansSerif
        )
        val legacySnapshot = exported.copy(
            settings = requireNotNull(exported.settings).copy(
                readingSettings = ReadingSettings(
                    fontSizeSp = 23f,
                    selectedThemeId = "paper",
                    fontPreset = remoteFont.id,
                    fallbackFontPresets = listOf("system"),
                    customFonts = listOf(remoteFont),
                    customFontSpecimenText = "Stale"
                )
            )
        )
        coordinator.restoreLocalSnapshotJson(
            content = coordinator.encodeSnapshot(legacySnapshot),
            scope = DataScopeOptions.ALL,
            extractedCoverHashes = emptySet()
        )

        val afterRestore = readingStore.settingsFlow.first()
        assertEquals(23f, afterRestore.fontSizeSp, 0.01f)
        assertEquals("paper", afterRestore.selectedThemeId)
        assertEquals(localFont.id, afterRestore.fontPreset)
        assertEquals(listOf("serif"), afterRestore.fallbackFontPresets)
        assertEquals(listOf(localFont), afterRestore.customFonts)
        assertEquals("Sample", afterRestore.customFontSpecimenText)
    }

    private fun createSamplePngBytes(width: Int, height: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun createCoordinator() = SyncCoordinator(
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
}
