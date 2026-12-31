package com.dollchestra.aperire.data.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookDao
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookFingerprintEntity
import com.dollchestra.aperire.data.db.BookManifestEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.BookmarkEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.db.ReadingProgressEntity
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverColorProfile
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.book.SourceAvailability
import com.dollchestra.aperire.domain.library.ReadingSession
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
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
class BookRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
    }

    @After
    fun tearDown() {
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        File(context.filesDir, BookStorageHelper.COVERS_DIR).deleteRecursively()
    }

    @Test
    fun memoryCache_putBookAndEvict_maintainsAtomicityAndPreservesManifest() {
        val cache = BookMemoryCache()
        val bookId = 10L
        val fullBook = sampleBook(
            id = bookId,
            title = "完整书籍",
            tocJson = """[{"title":"第一章","targetChapterIndex":0}]""",
            illustrationsJson = """[{"path":"img/1.jpg","chapterIndex":0}]"""
        )
        val chapters = listOf(Chapter(bookId = bookId, index = 0, title = "第一章", byteLength = 128L))
        val progress = sampleProgress(bookId = bookId, chapterIndex = 0, charOffset = 32, percent = 0.2f)

        cache.putBook(fullBook, includesManifest = true)
        cache.putChapters(bookId, chapters)
        cache.putProgress(progress)
        cache.setLastPersistedProgress(bookId, progress, 12_345L)

        // 列表流触发的部分写入不得擦除已加载的伴生清单或丢失 chapters/progress
        val partialBook = sampleBook(id = bookId, title = "更新后标题", tocJson = null, illustrationsJson = null)
        cache.putBook(partialBook, includesManifest = false)

        val merged = cache.getBook(bookId)
        assertNotNull(merged)
        assertEquals("更新后标题", merged!!.title)
        assertEquals(fullBook.tocJson, merged.tocJson)
        assertEquals(fullBook.illustrationsJson, merged.illustrationsJson)
        assertTrue(cache.isFullyLoaded(bookId))
        assertEquals(chapters, cache.getChapters(bookId))
        assertEquals(progress, cache.getProgress(bookId))
        assertEquals(progress, cache.getLastPersistedProgress(bookId))
        assertEquals(12_345L, cache.getLastPersistedTime(bookId))

        // evictChaptersAndProgress 仅清理章节与进度，保留图书主体与清单标记
        cache.evictChaptersAndProgress(bookId)
        assertEquals(merged, cache.getBook(bookId))
        assertTrue(cache.isFullyLoaded(bookId))
        assertNull(cache.getChapters(bookId))
        assertNull(cache.getProgress(bookId))
        assertNull(cache.getLastPersistedProgress(bookId))
        assertEquals(0L, cache.getLastPersistedTime(bookId))

        // 仅含章节/进度的空书条目被 evictChaptersAndProgress 后应彻底移除
        val orphanBookId = 11L
        cache.putChapters(orphanBookId, listOf(Chapter(bookId = orphanBookId, index = 0, title = "孤立章", byteLength = 64L)))
        cache.evictChaptersAndProgress(orphanBookId)
        assertNull(cache.getChapters(orphanBookId))
        assertNull(cache.getBook(orphanBookId))
        assertFalse(cache.isFullyLoaded(orphanBookId))

        cache.evictBook(bookId)
        assertNull(cache.getBook(bookId))
        assertFalse(cache.isFullyLoaded(bookId))
    }

    @Test
    fun memoryCache_updateBookIfPresent_neverResurrectsEvictedOrBooklessEntries() {
        val cache = BookMemoryCache()
        val bookId = 20L

        // 未缓存时不得写入
        assertNull(cache.updateBookIfPresent(bookId) { it.copy(title = "幽灵") })
        assertNull(cache.getBook(bookId))

        // 仅缓存章节时不得凭空造书或改写清单标记
        cache.putChapters(bookId, listOf(Chapter(bookId = bookId, index = 0, title = "第一章", byteLength = 100L)))
        assertNull(cache.updateBookIfPresent(bookId, forceIncludesManifest = true) { it.copy(title = "幽灵") })
        assertNull(cache.getBook(bookId))
        assertFalse(cache.isFullyLoaded(bookId))
        assertNotNull(cache.getChapters(bookId))

        // 正常就地更新保留清单与附属数据
        cache.putBook(sampleBook(id = bookId, title = "原书名", tocJson = "[1]"), includesManifest = true)
        val updated = cache.updateBookIfPresent(bookId) { it.copy(lastReadAt = 999L) }
        assertEquals(999L, updated?.lastReadAt)
        assertEquals("[1]", cache.getBook(bookId)?.tocJson)
        assertTrue(cache.isFullyLoaded(bookId))

        val downgraded = cache.updateBookIfPresent(bookId, forceIncludesManifest = false) { it.copy(title = "降级") }
        assertEquals("降级", downgraded?.title)
        assertFalse(cache.isFullyLoaded(bookId))

        // 驱逐后再次原子更新不会复活
        cache.evictBook(bookId)
        assertNull(cache.updateBookIfPresent(bookId) { it.copy(lastReadAt = 1000L) })
        assertNull(cache.getBook(bookId))
        assertFalse(cache.isFullyLoaded(bookId))
    }

    @Test
    fun memoryCache_concurrentPutUpdateAndEvict_neverLosesManifestOrResurrectsAfterFinalEvict() {
        val cache = BookMemoryCache()
        val bookId = 30L
        val expectedToc = """[{"title":"目录"}]"""
        val expectedIllustrations = """[{"path":"a.jpg","chapterIndex":0}]"""
        val fullBook = sampleBook(
            id = bookId,
            title = "并发书籍",
            tocJson = expectedToc,
            illustrationsJson = expectedIllustrations
        )
        val partialBook = sampleBook(id = bookId, title = "列表同步标题", tocJson = null, illustrationsJson = null)

        val stop = AtomicBoolean(false)
        val invariantViolated = AtomicBoolean(false)
        val executor = Executors.newFixedThreadPool(4)

        try {
            val futures = listOf(
                executor.submit {
                    var step = 0L
                    while (!stop.get()) {
                        step++
                        cache.putBook(fullBook.copy(lastReadAt = step), includesManifest = true)
                        cache.putBook(partialBook.copy(title = "Partial-$step"), includesManifest = false)
                    }
                },
                executor.submit {
                    var count = 0L
                    while (!stop.get()) {
                        count++
                        cache.updateBookIfPresent(bookId) { it.copy(wordCount = count) }
                    }
                },
                executor.submit {
                    while (!stop.get()) {
                        cache.evictBook(bookId)
                        Thread.yield()
                    }
                },
                executor.submit {
                    while (!stop.get()) {
                        val entry = cache.getEntry(bookId)
                        if (entry != null && entry.includesManifest) {
                            val book = entry.book
                            if (book == null || book.tocJson != expectedToc || book.illustrationsJson != expectedIllustrations) {
                                invariantViolated.set(true)
                            }
                        }
                    }
                }
            )

            Thread.sleep(250)
            stop.set(true)
            futures.forEach { it.get(5, TimeUnit.SECONDS) }
            assertFalse("Concurrent cache invariant violated", invariantViolated.get())

            cache.evictBook(bookId)
            assertNull(cache.updateBookIfPresent(bookId) { it.copy(title = "复活测试") })
            assertNull(cache.getBook(bookId))
            assertFalse(cache.isFullyLoaded(bookId))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun repositoryMutations_useUpdateBookIfPresentWithoutResurrectingEvictedBooks() = runBlocking {
        val repository = BookRepository(context)
        val bookId = seedBook(
            title = "原位更新验证",
            tocJson = """[{"title":"目录一"}]"""
        )

        val loaded = repository.getBook(bookId)
        assertNotNull(loaded)
        assertTrue(repository.cache.isFullyLoaded(bookId))

        repository.saveIllustrations(
            bookId = bookId,
            illustrations = listOf(BookIllustration(path = "Images/01.jpg", chapterIndex = 0))
        )
        val afterHarvest = repository.peekBook(bookId)
        assertNotNull(afterHarvest)
        assertEquals(loaded!!.tocJson, afterHarvest!!.tocJson)
        assertTrue(afterHarvest.illustrationsJson?.contains("Images/01.jpg") == true)
        assertTrue(repository.cache.isFullyLoaded(bookId))

        repository.updateLastRead(bookId, 5_000L)
        assertEquals(5_000L, repository.peekBook(bookId)?.lastReadAt)
        assertEquals(loaded.tocJson, repository.peekBook(bookId)?.tocJson)

        repository.recordReadingSession(ReadingSession(bookId, startedAt = 1_000L, endedAt = 7_000L, startChapterIndex = 0, endChapterIndex = 1))
        assertEquals(7_000L, repository.peekBook(bookId)?.lastReadAt)

        repository.insertReadingSessions(
            listOf(ReadingSession(bookId, startedAt = 8_000L, endedAt = 9_500L, startChapterIndex = 1, endChapterIndex = 2))
        )
        assertEquals(9_500L, repository.peekBook(bookId)?.lastReadAt)

        repository.updateCoverState(
            bookId = bookId,
            coverPath = "covers/aabbccdd11223344.webp",
            coverHash = "aabbccdd11223344",
            coverProbeState = CoverProbeState.READY
        )
        assertEquals("covers/aabbccdd11223344.webp", repository.peekBook(bookId)?.coverPath)
        assertEquals("aabbccdd11223344", repository.peekBook(bookId)?.coverHash)
        assertEquals(CoverProbeState.READY, repository.peekBook(bookId)?.coverProbeState)
        assertTrue(repository.cache.isFullyLoaded(bookId))

        // 驱逐缓存后执行上述所有更新，均不得令已驱逐书籍在内存中复活
        repository.cache.evictBook(bookId)
        repository.saveIllustrations(bookId, listOf(BookIllustration(path = "Images/02.jpg", chapterIndex = 1)))
        repository.updateLastRead(bookId, 11_000L)
        repository.recordReadingSession(ReadingSession(bookId, startedAt = 12_000L, endedAt = 13_000L, startChapterIndex = 2, endChapterIndex = 3))
        repository.insertReadingSessions(listOf(ReadingSession(bookId, startedAt = 14_000L, endedAt = 15_000L, startChapterIndex = 3, endChapterIndex = 4)))
        repository.updateCoverState(
            bookId = bookId,
            coverPath = "covers/11223344aabbccdd.webp",
            coverHash = "11223344aabbccdd",
            coverProbeState = CoverProbeState.READY
        )

        assertNull(repository.peekBook(bookId))
        val persisted = database.bookDao().getBookById(bookId)!!
        assertEquals(15_000L, persisted.book.lastReadAt)
        assertEquals("covers/11223344aabbccdd.webp", persisted.book.coverPath)
        assertEquals("11223344aabbccdd", persisted.book.coverHash)
        assertTrue(database.bookDao().getManifest(bookId)?.illustrationsJson?.contains("Images/02.jpg") == true)
    }

    @Test
    fun bindCloudSource_updatesCacheOnlyAfterTransactionCommitsAndRejectsDuplicateUri() = runBlocking {
        val interceptingDao = InterceptingBookDao(database.bookDao())
        val repository = BookRepository(
            context = context,
            db = database,
            bookDao = interceptingDao
        )
        val tocJson = """[{"title":"云端关联目录"}]"""
        val bookId = seedBook(title = "本地书", author = "作者", tocJson = tocJson)
        val otherBookId = seedBook(title = "另一本书", author = "作者")
        repository.getBook(bookId)

        var sawCacheMutatedInsideTx = false
        interceptingDao.onGetManifest = { id ->
            sawCacheMutatedInsideTx = repository.peekBook(id)?.sourceUri != null
            error("Simulated transaction failure before commit")
        }

        var thrown: IllegalStateException? = null
        try {
            repository.bindCloudSource(bookId, "webdav://Books/local.epub", "/Books/local.epub")
        } catch (e: IllegalStateException) {
            thrown = e
        }

        assertNotNull(thrown)
        assertFalse("Cache must not be written before transaction commits", sawCacheMutatedInsideTx)
        assertNull(repository.peekBook(bookId)?.sourceUri)
        assertNull(database.bookDao().getBookById(bookId)?.source?.originUri)

        // 事务成功提交后缓存与数据库应同步更新
        interceptingDao.onGetManifest = null
        assertTrue(repository.bindCloudSource(bookId, "webdav://Books/local.epub", "/Books/local.epub"))
        val cachedAfterCommit = repository.peekBook(bookId)
        assertEquals("webdav://Books/local.epub", cachedAfterCommit?.sourceUri)
        assertEquals("/Books/local.epub", cachedAfterCommit?.sourceDisplayPath)
        assertEquals(tocJson, cachedAfterCommit?.tocJson)

        // 已被占用的云端 URI 不允许覆盖绑定到另一本书
        assertFalse(repository.bindCloudSource(otherBookId, "webdav://Books/local.epub", "/Books/local.epub"))
    }

    @Test
    fun recordReadingSessionAndInsertReadingSessions_updateCacheOnlyAfterTransactionCommits() = runBlocking {
        val interceptingDao = InterceptingBookDao(database.bookDao())
        val repository = BookRepository(
            context = context,
            db = database,
            bookDao = interceptingDao
        )
        val bookId = seedBook(title = "会话事务验证", lastReadAt = 1_000L)
        repository.getBook(bookId)

        interceptingDao.onUpdateLastReadIfNewer = { _, _ ->
            error("Simulated failure inside session transaction")
        }
        var singleError: IllegalStateException? = null
        try {
            repository.recordReadingSession(
                ReadingSession(bookId = bookId, startedAt = 2_000L, endedAt = 3_000L, startChapterIndex = 0, endChapterIndex = 1)
            )
        } catch (e: IllegalStateException) {
            singleError = e
        }
        assertNotNull(singleError)
        assertEquals(1_000L, repository.peekBook(bookId)?.lastReadAt)
        assertEquals(1_000L, database.bookDao().getBookById(bookId)?.book?.lastReadAt)
        assertTrue(database.readingHistoryDao().getAllHistories().isEmpty())

        // 批量写入遇到无效外键导致整体回滚时，已缓存的合法书籍 lastReadAt 不得被污染
        interceptingDao.onUpdateLastReadIfNewer = null
        var batchError: SQLiteConstraintException? = null
        try {
            repository.insertReadingSessions(
                listOf(
                    ReadingSession(bookId = bookId, startedAt = 2_000L, endedAt = 4_000L, startChapterIndex = 0, endChapterIndex = 1),
                    ReadingSession(bookId = 999_999L, startedAt = 2_500L, endedAt = 5_000L, startChapterIndex = 0, endChapterIndex = 1)
                )
            )
        } catch (e: SQLiteConstraintException) {
            batchError = e
        }
        assertNotNull(batchError)
        assertEquals(1_000L, repository.peekBook(bookId)?.lastReadAt)
        assertTrue(database.readingHistoryDao().getAllHistories().isEmpty())

        // 提交成功后单调刷新缓存
        repository.insertReadingSessions(
            listOf(
                ReadingSession(bookId = bookId, startedAt = 2_000L, endedAt = 6_000L, startChapterIndex = 0, endChapterIndex = 2),
                ReadingSession(bookId = bookId, startedAt = 3_000L, endedAt = 5_000L, startChapterIndex = 1, endChapterIndex = 2)
            )
        )
        assertEquals(6_000L, repository.peekBook(bookId)?.lastReadAt)
        assertEquals(6_000L, database.bookDao().getBookById(bookId)?.book?.lastReadAt)
    }

    @Test
    fun saveProgress_outOfOrderDispatch_discardsStaleWrites() = runBlocking {
        val dispatcher = InterceptingIoDispatcher()
        val repository = BookRepository(
            context = context,
            db = database,
            ioDispatcher = dispatcher
        )
        val bookId = seedBook(title = "进度乱序防护")

        val staleProgress = sampleProgress(bookId = bookId, chapterIndex = 1, charOffset = 50, percent = 0.1f)
        val newerProgress = sampleProgress(bookId = bookId, chapterIndex = 4, charOffset = 300, percent = 0.8f)

        dispatcher.holdNext = true
        val staleJob = launch(start = CoroutineStart.UNDISPATCHED) {
            repository.saveProgress(staleProgress, force = true)
        }
        assertEquals(1, dispatcher.heldCount())

        repository.saveProgress(newerProgress, force = true)
        assertEquals(newerProgress, repository.peekProgress(bookId))
        assertEquals(newerProgress, database.bookDao().getProgress(bookId)?.toDomain())

        dispatcher.releaseAll()
        withTimeout(5_000L) {
            staleJob.join()
        }

        assertEquals(newerProgress, repository.peekProgress(bookId))
        assertEquals(newerProgress, database.bookDao().getProgress(bookId)?.toDomain())
    }

    @Test
    fun resetProgress_blocksLaggedSaveProgressAndResetsCacheAndDb() = runBlocking {
        val dispatcher = InterceptingIoDispatcher()
        val repository = BookRepository(
            context = context,
            db = database,
            ioDispatcher = dispatcher
        )
        val bookId = seedBook(title = "重置防覆写")
        repository.updateLastRead(bookId, timestamp = 50_000L)

        val initial = sampleProgress(bookId = bookId, chapterIndex = 2, charOffset = 100, percent = 0.4f)
        repository.saveProgress(initial, force = true)

        val laggedProgress = sampleProgress(bookId = bookId, chapterIndex = 5, charOffset = 400, percent = 0.9f)
        dispatcher.holdNext = true
        val laggedJob = launch(start = CoroutineStart.UNDISPATCHED) {
            repository.saveProgress(laggedProgress, force = true)
        }
        assertEquals(1, dispatcher.heldCount())

        repository.resetProgress(bookId)
        val resetCached = repository.peekProgress(bookId)
        assertNotNull(resetCached)
        assertEquals(0, resetCached!!.resumeChapterIndex)
        assertEquals(0, resetCached.resumeCharOffset)
        assertEquals(0f, resetCached.resumeProgressPercent)
        assertNull(resetCached.completedAt)
        assertEquals(0L, database.bookDao().getBookById(bookId)!!.book.lastReadAt)

        dispatcher.releaseAll()
        withTimeout(5_000L) {
            laggedJob.join()
        }

        val finalCached = repository.peekProgress(bookId)!!
        val finalDb = database.bookDao().getProgress(bookId)!!.toDomain()
        assertEquals(0, finalCached.resumeChapterIndex)
        assertEquals(0, finalCached.resumeCharOffset)
        assertEquals(0f, finalCached.resumeProgressPercent)
        assertEquals(finalCached, finalDb)
    }

    @Test
    fun saveProgress_throttlesSmallInChapterMoves_andFlushProgressLinearizesAndPersists() = runBlocking {
        val fakeNow = AtomicLong(1_000L)
        val interceptingDao = InterceptingBookDao(database.bookDao())
        val upsertCount = AtomicInteger(0)
        val activeUpserts = AtomicInteger(0)
        val maxConcurrentUpserts = AtomicInteger(0)
        interceptingDao.onUpsertProgress = {
            upsertCount.incrementAndGet()
            val active = activeUpserts.incrementAndGet()
            maxConcurrentUpserts.accumulateAndGet(active, ::maxOf)
            try {
                interceptingDao.delegateUpsertProgress(it)
            } finally {
                activeUpserts.decrementAndGet()
            }
        }

        val repository = BookRepository(
            context = context,
            db = database,
            bookDao = interceptingDao,
            clock = { fakeNow.get() }
        )
        val bookId = seedBook(title = "节流与刷盘验证")

        val p1 = sampleProgress(bookId = bookId, chapterIndex = 1, charOffset = 100, chapterProgress = 0.20f, percent = 0.20f)
        repository.saveProgress(p1, force = false)
        assertEquals(1, upsertCount.get())
        assertEquals(p1, database.bookDao().getProgress(bookId)?.toDomain())

        // 5s 窗口内同章微小位移：内存立即可见，跳过 SQLite 写入
        fakeNow.set(2_000L)
        val p2 = sampleProgress(bookId = bookId, chapterIndex = 1, charOffset = 112, chapterProgress = 0.21f, percent = 0.21f)
        repository.saveProgress(p2, force = false)
        assertEquals(1, upsertCount.get())
        assertEquals(p2, repository.peekProgress(bookId))
        assertEquals(p1, repository.cache.getLastPersistedProgress(bookId))
        assertEquals(p1, database.bookDao().getProgress(bookId)?.toDomain())

        // flushProgress 读取临界区最新内存态并强制落盘
        fakeNow.set(2_500L)
        repository.flushProgress(bookId)
        assertEquals(2, upsertCount.get())
        assertEquals(p2, repository.cache.getLastPersistedProgress(bookId))
        assertEquals(2_500L, repository.cache.getLastPersistedTime(bookId))
        assertEquals(p2, database.bookDao().getProgress(bookId)?.toDomain())

        // 并发 saveProgress / flushProgress / resetProgress 在单书锁下严格互斥执行
        val jobs = (1..12).map { idx ->
            async(Dispatchers.IO) {
                when (idx % 3) {
                    0 -> repository.flushProgress(bookId)
                    1 -> repository.saveProgress(
                        sampleProgress(bookId = bookId, chapterIndex = 2, charOffset = idx * 100, percent = 0.5f),
                        force = true
                    )
                    else -> repository.resetProgress(bookId)
                }
            }
        }
        withTimeout(10_000L) {
            jobs.awaitAll()
        }
        assertEquals(1, maxConcurrentUpserts.get())
    }

    @Test
    fun saveProgress_dbWriteFailure_doesNotPolluteLastPersistedBaseline() = runBlocking {
        val fakeNow = AtomicLong(1_000L)
        val interceptingDao = InterceptingBookDao(database.bookDao())
        val shouldFailUpsert = AtomicBoolean(false)
        val upsertCount = AtomicInteger(0)

        interceptingDao.onUpsertProgress = { entity ->
            if (shouldFailUpsert.get()) {
                error("Simulated SQLite write error")
            }
            upsertCount.incrementAndGet()
            interceptingDao.delegateUpsertProgress(entity)
        }

        val repository = BookRepository(
            context = context,
            db = database,
            bookDao = interceptingDao,
            clock = { fakeNow.get() }
        )
        val bookId = seedBook(title = "落库失败不污染基线")

        val p1 = sampleProgress(bookId = bookId, chapterIndex = 0, charOffset = 0, chapterProgress = 0.0f, percent = 0.0f)
        repository.saveProgress(p1, force = false)
        assertEquals(1, upsertCount.get())
        assertEquals(p1, repository.cache.getLastPersistedProgress(bookId))
        assertEquals(1_000L, repository.cache.getLastPersistedTime(bookId))

        // p2 超出位移阈值触发写库但写库抛错，绝不得刷新 lastPersisted
        fakeNow.set(2_000L)
        shouldFailUpsert.set(true)
        val p2 = sampleProgress(bookId = bookId, chapterIndex = 0, charOffset = 100, chapterProgress = 0.1f, percent = 0.1f)
        var writeError: IllegalStateException? = null
        try {
            repository.saveProgress(p2, force = false)
        } catch (e: IllegalStateException) {
            writeError = e
        }
        assertNotNull(writeError)
        assertEquals(p1, repository.cache.getLastPersistedProgress(bookId))
        assertEquals(1_000L, repository.cache.getLastPersistedTime(bookId))

        // p3 与 p2 仅差 10 字符（若被 p2 污染则会被误节流跳过），但相对真实基线 p1 已达 110 字符，恢复正常后必须立即落盘
        shouldFailUpsert.set(false)
        fakeNow.set(2_500L)
        val p3 = sampleProgress(bookId = bookId, chapterIndex = 0, charOffset = 110, chapterProgress = 0.11f, percent = 0.11f)
        repository.saveProgress(p3, force = false)
        assertEquals(2, upsertCount.get())
        assertEquals(p3, repository.cache.getLastPersistedProgress(bookId))
        assertEquals(2_500L, repository.cache.getLastPersistedTime(bookId))
        assertEquals(p3, database.bookDao().getProgress(bookId)?.toDomain())
    }

    @Test
    fun purgeBooks_writesTombstoneAndDeletesDatabaseBeforeEvictingCacheAndDeletingPhysicalFiles() = runBlocking {
        val bookUuid = UUID.randomUUID().toString()
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val sandboxFile = File(booksDir, "$bookUuid.epub").apply { writeText("epub-bytes") }
        val coverHash = "aabbccdd11223344"
        val coverRelativePath = BookStorageHelper.resolveCoverRelativePathByHash(coverHash)
        val coverFile = File(context.filesDir, coverRelativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        val interceptingDao = InterceptingBookDao(database.bookDao())
        var sandboxExistedDuringDbDelete = false
        var coverExistedDuringDbDelete = false
        var cacheStillPresentDuringDbDelete = false

        val repository = BookRepository(
            context = context,
            db = database,
            bookDao = interceptingDao
        )

        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "先删库后删文件",
            fileUri = sandboxFile.absolutePath,
            coverPath = coverRelativePath,
            coverHash = coverHash,
            coverProbeState = CoverProbeState.READY,
            tocJson = """[{"title":"第一章"}]"""
        )
        repository.getBook(bookId)
        repository.getChapters(bookId)
        repository.saveProgress(sampleProgress(bookId = bookId, chapterIndex = 0, charOffset = 50, percent = 0.3f), force = true)

        interceptingDao.onDeleteBooks = { ids ->
            sandboxExistedDuringDbDelete = sandboxFile.exists()
            coverExistedDuringDbDelete = coverFile.exists()
            cacheStillPresentDuringDbDelete = repository.peekBook(bookId) != null
            interceptingDao.delegateDeleteBooks(ids)
        }

        repository.purgeBooks(listOf(bookId, bookId))

        assertTrue(sandboxExistedDuringDbDelete)
        assertTrue(coverExistedDuringDbDelete)
        assertTrue(cacheStillPresentDuringDbDelete)

        assertNull(database.bookDao().getBookById(bookId))
        assertTrue(database.bookDao().getChapters(bookId).isEmpty())
        assertNull(database.bookDao().getProgress(bookId))
        assertNull(repository.peekBook(bookId))
        assertNull(repository.peekChapters(bookId))
        assertNull(repository.peekProgress(bookId))
        assertNull(repository.cache.getLastPersistedProgress(bookId))
        assertFalse(sandboxFile.exists())
        assertFalse(coverFile.exists())
        assertEquals(listOf(bookUuid), database.bookDao().getAllTombstones().map { it.bookUuid })
    }

    @Test
    fun purgeBooks_preservesCoverFileWhileAnotherBookStillReferencesSameCoverHash() = runBlocking {
        val sharedCoverHash = "5566778899aabbcc"
        val coverRelativePath = BookStorageHelper.resolveCoverRelativePathByHash(sharedCoverHash)
        val coverFile = File(context.filesDir, coverRelativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(4, 3, 2, 1))
        }
        val repository = BookRepository(context = context, db = database)
        val bookA = seedBook(
            title = "共享封面A",
            coverPath = coverRelativePath,
            coverHash = sharedCoverHash,
            coverProbeState = CoverProbeState.READY
        )
        val bookB = seedBook(
            title = "共享封面B",
            coverPath = coverRelativePath,
            coverHash = sharedCoverHash,
            coverProbeState = CoverProbeState.READY
        )

        repository.purgeBook(bookA)
        assertTrue("Cover still referenced by bookB must remain on disk", coverFile.exists())

        repository.purgeBook(bookB)
        assertFalse("Unreferenced cover must be cleaned after last owner is purged", coverFile.exists())
    }

    @Test
    fun purgeBooks_whenDbTransactionFails_preservesCachePhysicalFilesAndWritesNoTombstone() = runBlocking {
        val bookUuid = UUID.randomUUID().toString()
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val sandboxFile = File(booksDir, "$bookUuid.txt").apply { writeText("keep-me") }
        val coverHash = "deadbeef00112233"
        val coverRelativePath = BookStorageHelper.resolveCoverRelativePathByHash(coverHash)
        val coverFile = File(context.filesDir, coverRelativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(7, 8, 9))
        }

        val interceptingDao = InterceptingBookDao(database.bookDao())
        interceptingDao.onDeleteBooks = {
            error("Simulated purgeBooks SQLite failure")
        }

        val repository = BookRepository(
            context = context,
            db = database,
            bookDao = interceptingDao
        )
        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "删库失败保留资产",
            format = "txt",
            fileUri = sandboxFile.absolutePath,
            coverPath = coverRelativePath,
            coverHash = coverHash,
            coverProbeState = CoverProbeState.READY
        )
        repository.getBook(bookId)

        var error: IllegalStateException? = null
        try {
            repository.purgeBooks(listOf(bookId))
        } catch (e: IllegalStateException) {
            error = e
        }

        assertNotNull(error)
        assertNotNull(database.bookDao().getBookById(bookId))
        assertNotNull(repository.peekBook(bookId))
        assertTrue(sandboxFile.exists())
        assertTrue(coverFile.exists())
        assertTrue(database.bookDao().getAllTombstones().isEmpty())
    }

    @Test
    fun releaseLocalFile_keepsBookOnShelfAndPreservesHistoryProgressBookmarksAndCover() = runBlocking {
        val bookUuid = UUID.randomUUID().toString()
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val sandboxFile = File(booksDir, "$bookUuid.epub").apply { writeText("local-sandbox-content") }
        val coverHash = "cafe0123456789ab"
        val coverRelativePath = BookStorageHelper.resolveCoverRelativePathByHash(coverHash)
        val coverFile = File(context.filesDir, coverRelativePath).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(9, 8, 7, 6))
        }
        val originalHash = "0123456789abcdef0123456789abcdef"

        val repository = BookRepository(context = context, db = database)
        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "释放本地文件保留档案",
            author = "勒古恩",
            fileUri = sandboxFile.absolutePath,
            fileHash = originalHash,
            coverPath = coverRelativePath,
            coverHash = coverHash,
            coverProbeState = CoverProbeState.READY,
            tocJson = """[{"title":"第一章"}]"""
        )
        val savedProgress = sampleProgress(bookId = bookId, chapterIndex = 0, charOffset = 88, percent = 0.45f)
        repository.saveProgress(savedProgress, force = true)
        repository.recordReadingSession(
            ReadingSession(
                bookId = bookId,
                startedAt = 1_000L,
                endedAt = 2_000L,
                startChapterIndex = 0,
                endChapterIndex = 0
            )
        )
        database.bookmarkDao().upsertBookmark(
            BookmarkEntity(
                bookmarkUuid = "bm-release-1",
                bookId = bookId,
                chapterIndex = 0,
                charOffset = 42,
                chapterTitle = "第一章",
                title = "保留书签",
                snippet = "片段内容",
                createdAt = 1_500L
            )
        )

        repository.releaseLocalFile(bookId)

        assertFalse(sandboxFile.exists())
        assertTrue(coverFile.exists())

        val onShelfBooks = repository.getAllBooks().first()
        assertEquals(1, onShelfBooks.size)
        val released = onShelfBooks.single()
        assertEquals(bookId, released.id)
        assertEquals(ShelfState.ON_SHELF, released.shelfState)
        assertTrue(released.isOnShelf)
        assertFalse(released.hasLocalSource)
        assertEquals(SourceAvailability.UNATTACHED, released.sourceAvailability)
        assertNull(released.source)
        assertEquals(coverRelativePath, released.coverPath)
        assertEquals(coverHash, released.coverHash)
        assertEquals(CoverProbeState.READY, released.coverProbeState)

        assertTrue(database.bookDao().getChapters(bookId).isEmpty())
        assertNull(database.bookDao().getManifest(bookId))
        assertEquals(savedProgress, repository.getProgress(bookId))

        val sessions = repository.getAllReadingSessions()
        assertEquals(1, sessions.size)
        assertEquals("第一章", sessions.single().startChapterTitle)

        val bookmarks = database.bookmarkDao().getAllActiveBookmarks()
        assertEquals(1, bookmarks.size)
        assertEquals("bm-release-1", bookmarks.single().bookmarkUuid)
        assertEquals("第一章", bookmarks.single().chapterTitle)

        assertEquals(listOf(originalHash), repository.getAllFingerprints().map { it.fileHash })
    }

    @Test
    fun releaseLocalFile_cloudOriginPreservesRemoteSourceAndArchiveRestoreTogglesShelfState() = runBlocking {
        val bookUuid = UUID.randomUUID().toString()
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val sandboxFile = File(booksDir, "$bookUuid.epub").apply { writeText("cloud-cached-epub") }

        val repository = BookRepository(context = context, db = database)
        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "云端缓存释放测试",
            fileUri = sandboxFile.absolutePath,
            originType = BookSourceOrigin.WEBDAV,
            originUri = "webdav://Books/cloud.epub",
            originDisplayPath = "/Books/cloud.epub",
            fileHash = "fedcba9876543210fedcba9876543210"
        )

        repository.releaseLocalFile(bookId)
        assertFalse(sandboxFile.exists())

        val afterRelease = repository.getBook(bookId)!!
        assertEquals(ShelfState.ON_SHELF, afterRelease.shelfState)
        assertFalse(afterRelease.hasLocalSource)
        assertTrue(afterRelease.hasRemoteSource)
        assertEquals(SourceAvailability.REMOTE_AVAILABLE, afterRelease.sourceAvailability)
        assertEquals("webdav://Books/cloud.epub", afterRelease.sourceUri)
        assertEquals("/Books/cloud.epub", afterRelease.sourceDisplayPath)

        repository.archiveBook(bookId)
        assertTrue(repository.getAllBooks().first().isEmpty())
        val archived = repository.getAllBooksIncludingArchivedSnapshot().single()
        assertEquals(ShelfState.ARCHIVED, archived.shelfState)
        assertTrue(archived.isArchived)

        repository.restoreBookToShelf(bookId)
        assertEquals(1, repository.getAllBooks().first().size)
        assertEquals(ShelfState.ON_SHELF, repository.getBook(bookId)?.shelfState)
    }

    @Test
    fun loadCoverBitmaps_decodesExactFitAndReusesCacheUntilLargerViewportRequested() = runBlocking {
        val bookUuid = UUID.randomUUID().toString()
        val coverHash = "1122334455667788"
        val coverRelativePath = BookStorageHelper.resolveCoverRelativePathByHash(coverHash)
        val coverFile = File(context.filesDir, coverRelativePath)
        val sourceBitmap = android.graphics.Bitmap.createBitmap(1000, 1500, android.graphics.Bitmap.Config.ARGB_8888)
        sourceBitmap.eraseColor(android.graphics.Color.rgb(50, 110, 170))
        val rawPng = java.io.ByteArrayOutputStream().use { out ->
            sourceBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            sourceBitmap.recycle()
            out.toByteArray()
        }
        BookStorageHelper.writeNormalizedCover(rawPng, coverFile)

        val repository = BookRepository(context = context, db = database)
        val bookId = seedBook(
            bookUuid = bookUuid,
            title = "封面解码缓存测试",
            fileUri = "books/$bookUuid.epub",
            coverPath = coverRelativePath,
            coverHash = coverHash,
            coverProbeState = CoverProbeState.READY
        )

        val smallBundle = repository.loadCoverBitmaps(bookId, reqWidth = 400, reqHeight = 800)
        assertNotNull(smallBundle)
        assertEquals(400, smallBundle!!.cover.width)
        assertEquals(600, smallBundle.cover.height)
        assertTrue(maxOf(smallBundle.backdrop.width, smallBundle.backdrop.height) <= 96)

        val cachedSameOrSmaller = repository.loadCoverBitmaps(bookId, reqWidth = 360, reqHeight = 720)
        assertTrue(cachedSameOrSmaller === smallBundle)

        val largerBundle = repository.loadCoverBitmaps(bookId, reqWidth = 800, reqHeight = 1400)
        assertNotNull(largerBundle)
        assertFalse(largerBundle === smallBundle)
        assertEquals(800, largerBundle!!.cover.width)
        assertEquals(1200, largerBundle.cover.height)
    }

    @Test
    fun getOrExtractCoverFile_ignoresInvalidLegacyCoverHashAndHealsFromExistingFile() = runBlocking {
        val repository = BookRepository(context = context, db = database)

        val orphanBookId = seedBook(
            title = "非法哈希且无本地封面",
            fileUri = null,
            coverPath = null,
            coverHash = UUID.randomUUID().toString(),
            coverProbeState = CoverProbeState.UNPROBED
        )
        assertNull(repository.getOrExtractCoverFile(orphanBookId))

        val validBytes = byteArrayOf(10, 20, 30, 40)
        val expectedHash = BookStorageHelper.computeCoverHash(validBytes)
        val expectedPath = BookStorageHelper.resolveCoverRelativePathByHash(expectedHash)
        File(context.filesDir, expectedPath).apply {
            parentFile?.mkdirs()
            writeBytes(validBytes)
        }
        val healBookId = seedBook(
            title = "非法哈希但封面文件存在",
            fileUri = null,
            coverPath = expectedPath,
            coverHash = UUID.randomUUID().toString(),
            coverProbeState = CoverProbeState.UNPROBED
        )

        val resolved = repository.getOrExtractCoverFile(healBookId)
        assertNotNull(resolved)
        assertEquals(File(context.filesDir, expectedPath), resolved)
        val healed = database.bookDao().getBookById(healBookId)!!.book
        assertEquals(expectedHash, healed.coverHash)
        assertEquals(CoverProbeState.READY, healed.coverProbeState)
    }

    @Test
    fun coverReplacementAndWriteThrough_persistProfileAndGuardAgainstStaleHashOverwrite() = runBlocking {
        val analyzedHashes = mutableListOf<String>()
        val repository = BookRepository(
            context = context,
            db = database,
            coverColorAnalyzer = { _, hash ->
                analyzedHashes.add(hash)
                CoverColorProfile(
                    version = CoverColorProfile.CURRENT_VERSION,
                    coverHash = hash,
                    isThemeChromatic = true,
                    themePrimaryArgb = 0xFF2B5B9E.toInt(),
                    themeTertiaryArgb = null,
                    roamHueDegrees = 215f,
                    roamSaturation = 0.55f,
                    roamLightness = 0.39f,
                )
            },
        )
        val bookId = seedBook(
            title = "封面换图与写穿测试",
            format = "txt",
            fileUri = null,
        )
        repository.getBook(bookId)

        val pngBytes = run {
            val bitmap = android.graphics.Bitmap.createBitmap(80, 120, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.rgb(43, 91, 158))
            java.io.ByteArrayOutputStream().use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                bitmap.recycle()
                out.toByteArray()
            }
        }
        val replaced = repository.replaceBookCoverFromBytes(bookId, pngBytes).getOrThrow()
        val replacedHash = replaced.coverHash!!
        assertEquals(listOf(replacedHash), analyzedHashes)
        assertNotNull(replaced.validCoverColorProfile())
        assertEquals(replaced.validCoverColorProfile(), repository.peekBook(bookId)?.validCoverColorProfile())
        assertEquals(
            replaced.validCoverColorProfile(),
            database.bookDao().getBookById(bookId)?.toDomain()?.validCoverColorProfile(),
        )

        // 模拟异步写穿携带已过期的旧 coverHash：必须被条件 SQL 拒绝，不得覆盖新封面颜色
        val staleProfile = CoverColorProfile(
            version = CoverColorProfile.CURRENT_VERSION,
            coverHash = "0000000000000000",
            isThemeChromatic = false,
            themePrimaryArgb = null,
            themeTertiaryArgb = null,
            roamHueDegrees = 0f,
            roamSaturation = 0f,
            roamLightness = 0.5f,
        )
        repository.persistCoverColorProfile(bookId, staleProfile)
        assertEquals(
            replaced.validCoverColorProfile(),
            database.bookDao().getBookById(bookId)?.toDomain()?.validCoverColorProfile(),
        )

        // 恢复为无封面时同步清空已存颜色档案
        val restored = repository.restoreOriginalBookCover(bookId).getOrThrow()
        assertNull(restored.coverPath)
        assertNull(restored.coverColorProfile)
        assertNull(database.bookDao().getBookById(bookId)?.book?.coverColorJson)
    }

    private suspend fun seedBook(
        bookUuid: String = UUID.randomUUID().toString(),
        title: String,
        author: String? = null,
        format: String = "epub",
        fileUri: String? = "/sandbox/$bookUuid.$format",
        originType: BookSourceOrigin = BookSourceOrigin.LOCAL_SANDBOX,
        originUri: String? = null,
        originDisplayPath: String? = null,
        fileHash: String? = null,
        coverPath: String? = null,
        coverHash: String? = null,
        coverProbeState: CoverProbeState = CoverProbeState.UNPROBED,
        lastReadAt: Long = 0L,
        tocJson: String? = null
    ): Long {
        val dao = database.bookDao()
        val bookId = dao.insertBook(
            BookEntity(
                bookUuid = bookUuid,
                title = title,
                author = author,
                coverPath = coverPath,
                coverHash = coverHash,
                coverProbeState = coverProbeState,
                totalChapters = 1,
                lastReadAt = lastReadAt
            )
        )
        if (fileUri != null || originUri != null) {
            dao.upsertSource(
                BookSourceEntity(
                    bookId = bookId,
                    originType = originType,
                    originUri = originUri,
                    originDisplayPath = originDisplayPath,
                    localFileUri = fileUri,
                    originalFileName = "$title.$format",
                    fileHash = fileHash,
                    fileSize = 2048L,
                    format = format,
                    charset = "UTF-8"
                )
            )
        }
        if (!fileHash.isNullOrBlank()) {
            dao.upsertFingerprint(
                BookFingerprintEntity(
                    bookId = bookId,
                    fileHash = fileHash,
                    fileSize = 2048L,
                    format = format,
                    recordedAt = 100L
                )
            )
        }
        dao.insertChapters(
            listOf(
                ChapterEntity(
                    bookId = bookId,
                    index = 0,
                    title = "第一章",
                    startByteOffset = 0L,
                    byteLength = 256L,
                    resourcePath = "Text/ch0.xhtml",
                    charCount = 128L
                )
            )
        )
        if (tocJson != null) {
            dao.upsertManifest(BookManifestEntity(bookId = bookId, tocJson = tocJson, illustrationsJson = null))
        }
        return bookId
    }

    private fun sampleBook(
        id: Long,
        title: String,
        tocJson: String? = null,
        illustrationsJson: String? = null
    ): Book = Book(
        id = id,
        bookUuid = "uuid-$id",
        title = title,
        totalChapters = 5,
        source = BookSource(
            bookId = id,
            originType = BookSourceOrigin.LOCAL_SANDBOX,
            localFileUri = "/sandbox/book-$id.epub",
            fileSize = 1024L,
            format = "epub",
            charset = "UTF-8"
        ),
        tocJson = tocJson,
        illustrationsJson = illustrationsJson
    )

    private fun sampleProgress(
        bookId: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float = 0.5f,
        percent: Float
    ): ReadingProgress = ReadingProgress(
        bookId = bookId,
        resumeChapterIndex = chapterIndex,
        resumeCharOffset = charOffset,
        resumeChapterProgress = chapterProgress,
        resumeProgressPercent = percent,
        readChapterIndex = chapterIndex,
        readCharOffset = charOffset,
        readChapterProgress = chapterProgress,
        readProgressPercent = percent,
        updatedAt = 100L
    )

    private class InterceptingIoDispatcher : CoroutineDispatcher() {
        private val heldBlocks = ArrayDeque<Pair<CoroutineContext, Runnable>>()
        @Volatile var holdNext = false

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (holdNext) {
                holdNext = false
                synchronized(heldBlocks) {
                    heldBlocks.addLast(context to block)
                }
            } else {
                Dispatchers.IO.dispatch(context, block)
            }
        }

        fun heldCount(): Int = synchronized(heldBlocks) { heldBlocks.size }

        fun releaseAll() {
            val snapshot = synchronized(heldBlocks) {
                heldBlocks.toList().also { heldBlocks.clear() }
            }
            for ((ctx, runnable) in snapshot) {
                Dispatchers.IO.dispatch(ctx, runnable)
            }
        }
    }

    private class InterceptingBookDao(
        private val delegate: BookDao
    ) : BookDao by delegate {
        var onDeleteBooks: (suspend (Collection<Long>) -> Int)? = null
        var onUpsertProgress: (suspend (ReadingProgressEntity) -> Long)? = null
        var onGetManifest: (suspend (Long) -> BookManifestEntity?)? = null
        var onUpdateLastReadIfNewer: (suspend (Long, Long) -> Int)? = null

        suspend fun delegateDeleteBooks(ids: Collection<Long>): Int = delegate.deleteBooks(ids)

        suspend fun delegateUpsertProgress(progress: ReadingProgressEntity): Long = delegate.upsertProgress(progress)

        override suspend fun deleteBooks(ids: Collection<Long>): Int =
            onDeleteBooks?.invoke(ids) ?: delegate.deleteBooks(ids)

        override suspend fun upsertProgress(progress: ReadingProgressEntity): Long =
            onUpsertProgress?.invoke(progress) ?: delegate.upsertProgress(progress)

        override suspend fun getManifest(bookId: Long): BookManifestEntity? =
            onGetManifest?.invoke(bookId) ?: delegate.getManifest(bookId)

        override suspend fun updateLastReadIfNewer(id: Long, timestamp: Long): Int =
            onUpdateLastReadIfNewer?.invoke(id, timestamp) ?: delegate.updateLastReadIfNewer(id, timestamp)
    }
}
