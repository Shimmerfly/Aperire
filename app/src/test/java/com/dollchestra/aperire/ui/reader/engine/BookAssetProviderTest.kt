package com.dollchestra.aperire.ui.reader.engine

import android.content.ComponentCallbacks2
import android.content.Context
import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.BookSessionPool
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChapterBundleWireCodec
import com.dollchestra.aperire.domain.reader.READER_BUNDLE_WIRE_MIME
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import com.dollchestra.aperire.domain.reader.ReaderJson
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
class BookAssetProviderTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @After
    fun tearDown() {
        BookSessionPool.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        tempFiles.forEach { it.delete() }
        tempFiles.clear()
    }

    @Test
    fun close_beforeAnyAccess_neverOpensHandlesAndReturns404ForVirtualOrigin() = runBlocking {
        val epubFile = createTempEpubFile(chapterCount = 2)
        val epubChapters = createEpubChapters(bookId = 1L, count = 2)
        val epubOpenCount = AtomicInteger(0)
        val epubProvider = createProvider(
            book = createBook(id = 1L, uuid = "closed-epub-uuid", file = epubFile, format = BookFormat.EPUB, totalChapters = 2),
            chapters = epubChapters,
            archiveFactory = {
                epubOpenCount.incrementAndGet()
                BookArchiveOpener.open(epubFile, "epub")
            }
        )

        epubProvider.close()
        assertTrue(epubProvider.closed)
        assertFalse(epubProvider.hasOpenArchive())

        val chapterResp = epubProvider.provideAsset("${epubProvider.virtualDomain}Text/ch0.xhtml?__chapter=0")
        assertNotNull(chapterResp)
        assertEquals(404, chapterResp?.statusCode)

        val shellResp = epubProvider.provideAsset(ReaderAssetCache.SHELL_URL)
        assertNotNull(shellResp)
        assertEquals(404, shellResp?.statusCode)

        val outsideResp = epubProvider.provideAsset("https://example.com/outside.html")
        assertNotNull(outsideResp)
        assertEquals(403, outsideResp?.statusCode)
        assertNull(epubProvider.provideAsset(null))

        val epubHarvestCalled = AtomicBoolean(false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val windowJob = epubProvider.preloadWindowAsync(scope)
            val harvestJob = epubProvider.harvestBookIllustrationsAsync(scope, initialDelayMs = 0L) { _ ->
                epubHarvestCalled.set(true)
            }
            windowJob.join()
            harvestJob.join()
        } finally {
            scope.cancel()
        }

        assertEquals(0, epubOpenCount.get())
        assertFalse(epubHarvestCalled.get())
        assertFalse(epubProvider.hasOpenArchive())

        val txtContent = "第一段测试正文。\n第二段测试正文。\n"
        val txtFile = createTempTxtFile(txtContent)
        val txtChapters = listOf(
            Chapter(bookId = 2L, index = 0, title = "Chapter 1", startByteOffset = 0L, byteLength = txtFile.length())
        )
        val txtOpenCount = AtomicInteger(0)
        val txtProvider = createProvider(
            book = createBook(id = 2L, uuid = "closed-txt-uuid", file = txtFile, format = BookFormat.TXT, totalChapters = 1),
            chapters = txtChapters,
            txtChannelFactory = {
                txtOpenCount.incrementAndGet()
                FileInputStream(txtFile).channel
            }
        )

        txtProvider.close()
        assertTrue(txtProvider.closed)
        assertFalse(txtProvider.hasOpenTxtChannel())

        val txtResp = txtProvider.provideAsset("${txtProvider.virtualDomain}chapter_0.html?__chapter=0")
        assertNotNull(txtResp)
        assertEquals(404, txtResp?.statusCode)

        val txtHarvestCalled = AtomicBoolean(false)
        val txtScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val windowJob = txtProvider.preloadWindowAsync(txtScope)
            val harvestJob = txtProvider.harvestBookIllustrationsAsync(txtScope, initialDelayMs = 0L) { _ ->
                txtHarvestCalled.set(true)
            }
            windowJob.join()
            harvestJob.join()
        } finally {
            txtScope.cancel()
        }

        assertEquals(0, txtOpenCount.get())
        assertFalse(txtHarvestCalled.get())
        assertFalse(txtProvider.hasOpenTxtChannel())
    }

    @Test
    fun globalShellAndImmutableAssets_returnExpectedCacheHeaders() {
        val version = ReaderAssetCache.getAssetVersion(context)
        assertTrue(version.isNotEmpty())

        val shellResp = ReaderAssetCache.provideGlobalAsset(context, ReaderAssetCache.SHELL_URL)
        assertNotNull(shellResp)
        assertEquals(200, shellResp?.statusCode)
        assertEquals("text/html", shellResp?.mimeType)
        assertEquals("no-cache", shellResp?.responseHeaders?.get("Cache-Control"))
        assertNull(shellResp?.responseHeaders?.get("Access-Control-Allow-Origin"))
        val cspHeader = shellResp?.responseHeaders?.get("Content-Security-Policy").orEmpty()
        assertTrue(cspHeader.contains("script-src https://reader.aperire.local/__aperire/"))
        assertFalse(cspHeader.contains("script-src 'unsafe-inline'"))
        val shellText = shellResp?.data?.bufferedReader()?.use { it.readText() }.orEmpty()
        assertTrue(shellText.contains("/__aperire/v$version/theme.css"))
        assertTrue(shellText.contains("/__aperire/v$version/bridge.js"))
        assertTrue(shellText.contains("http-equiv=\"Content-Security-Policy\""))

        val cssResp = ReaderAssetCache.provideGlobalAsset(
            context,
            "${READER_VIRTUAL_ORIGIN}__aperire/v$version/theme.css"
        )
        assertNotNull(cssResp)
        assertEquals(200, cssResp?.statusCode)
        assertEquals("text/css", cssResp?.mimeType)
        assertEquals("public, max-age=31536000, immutable", cssResp?.responseHeaders?.get("Cache-Control"))
        cssResp?.data?.close()

        val jsResp = ReaderAssetCache.provideGlobalAsset(
            context,
            "${READER_VIRTUAL_ORIGIN}__aperire/v$version/bridge.js"
        )
        assertNotNull(jsResp)
        assertEquals(200, jsResp?.statusCode)
        assertEquals("application/javascript", jsResp?.mimeType)
        assertEquals("public, max-age=31536000, immutable", jsResp?.responseHeaders?.get("Cache-Control"))
        jsResp?.data?.close()
    }

    @Test
    fun close_afterOpen_closesEpubArchiveIsIdempotentAndPreventsReopening() {
        val epubFile = createTempEpubFile(chapterCount = 1)
        val chapters = createEpubChapters(bookId = 10L, count = 1)
        val openCount = AtomicInteger(0)
        val openedArchiveRef = AtomicReference<BookArchive?>()

        val provider = createProvider(
            book = createBook(id = 10L, uuid = "open-close-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 1),
            chapters = chapters,
            archiveFactory = {
                openCount.incrementAndGet()
                BookArchiveOpener.open(epubFile, "epub").also { openedArchiveRef.set(it) }
            }
        )

        val initialResp = provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml?__chapter=0")
        assertNotNull(initialResp)
        assertEquals(200, initialResp?.statusCode)
        assertEquals(READER_BUNDLE_WIRE_MIME, initialResp?.mimeType)
        val rawBytes = initialResp?.data?.use { it.readBytes() } ?: ByteArray(0)
        val payload = ChapterBundleWireCodec.decode(rawBytes)
        assertEquals(0, payload.chapterIndex)
        assertTrue(payload.preAnnotated)
        assertTrue(payload.sectionHtml.contains("Chapter 0 body content."))
        assertEquals(1, openCount.get())
        assertTrue(provider.hasOpenArchive())

        provider.close()
        provider.close()

        assertTrue(provider.closed)
        assertFalse(provider.hasOpenArchive())
        val openedArchive = requireNotNull(openedArchiveRef.get())
        assertArchiveClosed(openedArchive)

        val postCloseHtmlResp = provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml?__chapter=0")
        assertNotNull(postCloseHtmlResp)
        assertEquals(404, postCloseHtmlResp?.statusCode)

        val postCloseBinaryResp = provider.provideAsset("${provider.virtualDomain}Images/uncached.bin")
        assertNotNull(postCloseBinaryResp)
        assertEquals(404, postCloseBinaryResp?.statusCode)

        assertEquals(1, openCount.get())
        assertFalse(provider.hasOpenArchive())
    }

    @Test
    fun close_afterOpen_closesTxtChannelEvictsCacheAndPreventsReopening() {
        val txtContent = "第一章\n这是本地 TXT 阅读器关闭态测试内容。\n"
        val txtFile = createTempTxtFile(txtContent)
        val chapters = listOf(
            Chapter(bookId = 20L, index = 0, title = "第一章", startByteOffset = 0L, byteLength = txtFile.length())
        )
        val openCount = AtomicInteger(0)
        val openedChannelRef = AtomicReference<FileChannel?>()

        val provider = createProvider(
            book = createBook(id = 20L, uuid = "open-close-txt", file = txtFile, format = BookFormat.TXT, totalChapters = 1),
            chapters = chapters,
            txtChannelFactory = {
                openCount.incrementAndGet()
                FileInputStream(txtFile).channel.also { openedChannelRef.set(it) }
            }
        )

        val initialResp = provider.provideAsset("${provider.virtualDomain}chapter_0.html?__chapter=0")
        assertNotNull(initialResp)
        assertEquals(200, initialResp?.statusCode)
        assertEquals(READER_BUNDLE_WIRE_MIME, initialResp?.mimeType)
        val rawBytes = initialResp?.data?.use { it.readBytes() } ?: ByteArray(0)
        val payload = ChapterBundleWireCodec.decode(rawBytes)
        assertEquals(0, payload.chapterIndex)
        assertTrue(payload.preAnnotated)
        assertFalse(payload.hasInlineColors)
        assertFalse(payload.hasFootnoteCandidates)
        assertTrue(payload.sectionHtml.contains("这是本地 TXT 阅读器关闭态测试内容"))
        assertEquals(1, openCount.get())
        assertTrue(provider.hasOpenTxtChannel())
        assertTrue(requireNotNull(openedChannelRef.get()).isOpen)

        provider.close()
        provider.close()

        assertTrue(provider.closed)
        assertFalse(provider.hasOpenTxtChannel())
        assertFalse(requireNotNull(openedChannelRef.get()).isOpen)

        val postCloseResp = provider.provideAsset("${provider.virtualDomain}chapter_0.html?__chapter=0")
        assertNotNull(postCloseResp)
        assertEquals(404, postCloseResp?.statusCode)
        assertEquals(1, openCount.get())
        assertFalse(provider.hasOpenTxtChannel())
    }

    @Test
    fun preloadChaptersAsync_skipsFullBookHarvestWhenAlreadyPersisted() = runBlocking {
        val epubFile = createTempEpubFile(chapterCount = 10)
        val chapters = createEpubChapters(bookId = 25L, count = 10)
        val provider = createProvider(
            book = createBook(
                id = 25L,
                uuid = "skip-harvest-epub",
                file = epubFile,
                format = BookFormat.EPUB,
                totalChapters = 10,
                wordCount = 5000L,
                illustrationsJson = "[]"
            ),
            chapters = chapters,
            archiveFactory = { BookArchiveOpener.open(epubFile, "epub") }
        )
        val harvestCalled = AtomicBoolean(false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val job = provider.harvestBookIllustrationsAsync(scope, initialCenterChapterIndex = 2, initialDelayMs = 0L) { _ ->
                harvestCalled.set(true)
            }
            job.join()
        } finally {
            provider.close()
            scope.cancel()
        }

        assertFalse(harvestCalled.get())
    }

    @Test
    fun bookSessionPool_reusesWarmSessionAcrossCloseAndReopen() {
        val epubFile = createTempEpubFile(chapterCount = 3)
        val chapters = createEpubChapters(bookId = 26L, count = 3)
        val book = createBook(id = 26L, uuid = "pooled-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 3)

        val provider1 = BookAssetProvider(context, book, { chapters })
        val resp1 = provider1.provideAsset("${provider1.virtualDomain}Text/ch0.xhtml?__chapter=0")
        assertEquals(200, resp1?.statusCode)
        resp1?.data?.close()
        assertTrue(provider1.hasOpenArchive())
        provider1.close()

        // Reopening same book reuses warm session and its open archive
        val provider2 = BookAssetProvider(context, book, { chapters })
        assertTrue(provider2.hasOpenArchive())
        val resp2 = provider2.provideAsset("${provider2.virtualDomain}Text/ch0.xhtml?__chapter=0")
        assertEquals(200, resp2?.statusCode)
        resp2?.data?.close()
        provider2.close()
        BookSessionPool.evict(book.id)
    }

    @Test
    fun concurrentClose_duringInFlightArchiveOpen_destroysOpenedArchiveWithoutLeaking() {
        val epubFile = createTempEpubFile(chapterCount = 1)
        val chapters = createEpubChapters(bookId = 30L, count = 1)
        val enteredFactory = CountDownLatch(1)
        val allowFactoryFinish = CountDownLatch(1)
        val openedArchiveRef = AtomicReference<BookArchive?>()

        val provider = createProvider(
            book = createBook(id = 30L, uuid = "race-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 1),
            chapters = chapters,
            archiveFactory = {
                enteredFactory.countDown()
                assertTrue(allowFactoryFinish.await(5, TimeUnit.SECONDS))
                BookArchiveOpener.open(epubFile, "epub").also { openedArchiveRef.set(it) }
            }
        )

        val responseRef = AtomicReference<android.webkit.WebResourceResponse?>()
        val workerError = AtomicReference<Throwable?>()
        val closeError = AtomicReference<Throwable?>()

        val workerThread = Thread {
            try {
                responseRef.set(provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml?__chapter=0"))
            } catch (t: Throwable) {
                workerError.set(t)
            }
        }
        workerThread.start()

        assertTrue(enteredFactory.await(5, TimeUnit.SECONDS))

        val closeThread = Thread {
            try {
                provider.close()
            } catch (t: Throwable) {
                closeError.set(t)
            }
        }
        closeThread.start()

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!provider.closed && System.nanoTime() < deadlineNanos) {
            Thread.sleep(5)
        }
        assertTrue(provider.closed)

        allowFactoryFinish.countDown()
        workerThread.join(5000)
        closeThread.join(5000)

        assertFalse(workerThread.isAlive)
        assertFalse(closeThread.isAlive)
        assertNull(workerError.get())
        assertNull(closeError.get())
        assertEquals(404, responseRef.get()?.statusCode)
        assertFalse(provider.hasOpenArchive())
        assertArchiveClosed(requireNotNull(openedArchiveRef.get()))
    }

    @Test
    fun concurrentClose_duringInFlightTxtChannelOpen_destroysOpenedChannelWithoutLeaking() {
        val txtFile = createTempTxtFile("并发打开窗口期间关闭 TXT 通道测试。\n")
        val chapters = listOf(
            Chapter(bookId = 31L, index = 0, title = "Chapter 1", startByteOffset = 0L, byteLength = txtFile.length())
        )
        val enteredFactory = CountDownLatch(1)
        val allowFactoryFinish = CountDownLatch(1)
        val openedChannelRef = AtomicReference<FileChannel?>()

        val provider = createProvider(
            book = createBook(id = 31L, uuid = "race-txt", file = txtFile, format = BookFormat.TXT, totalChapters = 1),
            chapters = chapters,
            txtChannelFactory = {
                enteredFactory.countDown()
                assertTrue(allowFactoryFinish.await(5, TimeUnit.SECONDS))
                FileInputStream(txtFile).channel.also { openedChannelRef.set(it) }
            }
        )

        val responseRef = AtomicReference<android.webkit.WebResourceResponse?>()
        val workerError = AtomicReference<Throwable?>()
        val closeError = AtomicReference<Throwable?>()

        val workerThread = Thread {
            try {
                responseRef.set(provider.provideAsset("${provider.virtualDomain}chapter_0.html?__chapter=0"))
            } catch (t: Throwable) {
                workerError.set(t)
            }
        }
        workerThread.start()

        assertTrue(enteredFactory.await(5, TimeUnit.SECONDS))

        val closeThread = Thread {
            try {
                provider.close()
            } catch (t: Throwable) {
                closeError.set(t)
            }
        }
        closeThread.start()

        val deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!provider.closed && System.nanoTime() < deadlineNanos) {
            Thread.sleep(5)
        }
        assertTrue(provider.closed)

        allowFactoryFinish.countDown()
        workerThread.join(5000)
        closeThread.join(5000)

        assertFalse(workerThread.isAlive)
        assertFalse(closeThread.isAlive)
        assertNull(workerError.get())
        assertNull(closeError.get())
        assertEquals(404, responseRef.get()?.statusCode)
        assertFalse(provider.hasOpenTxtChannel())
        assertFalse(requireNotNull(openedChannelRef.get()).isOpen)
    }

    @Test
    fun concurrentPreloadAndProvideAssetWithClose_neverLeaksHandlesOrThrowsUnhandled() = runBlocking {
        val chapterCount = 12
        val epubFile = createTempEpubFile(chapterCount = chapterCount)
        val chapters = createEpubChapters(bookId = 40L, count = chapterCount)
        val openedArchives = CopyOnWriteArrayList<BookArchive>()
        val openCount = AtomicInteger(0)

        val provider = createProvider(
            book = createBook(id = 40L, uuid = "stress-race-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = chapterCount),
            chapters = chapters,
            archiveFactory = {
                openCount.incrementAndGet()
                BookArchiveOpener.open(epubFile, "epub").also { openedArchives.add(it) }
            }
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preloadJob = provider.preloadWindowAsync(scope, centerChapterIndex = 0)
        val executor = Executors.newFixedThreadPool(4)
        val startGate = CountDownLatch(1)
        val errors = CopyOnWriteArrayList<Throwable>()

        val readers = (0 until 3).map { workerIdx ->
            executor.submit {
                try {
                    startGate.await(5, TimeUnit.SECONDS)
                    for (i in 0 until 20) {
                        val targetChapter = (workerIdx + i) % chapterCount
                        val resp = provider.provideAsset("${provider.virtualDomain}Text/ch$targetChapter.xhtml?__chapter=$targetChapter")
                        assertNotNull(resp)
                        resp?.data?.close()
                    }
                } catch (t: Throwable) {
                    errors.add(t)
                }
            }
        }
        val closers = (0 until 2).map {
            executor.submit {
                try {
                    startGate.await(5, TimeUnit.SECONDS)
                    Thread.sleep(5)
                    provider.close()
                } catch (t: Throwable) {
                    errors.add(t)
                }
            }
        }

        try {
            startGate.countDown()
            readers.forEach { it.get(10, TimeUnit.SECONDS) }
            closers.forEach { it.get(10, TimeUnit.SECONDS) }
            preloadJob.join()
        } finally {
            scope.cancel()
            executor.shutdownNow()
        }

        assertTrue("Unexpected worker errors: $errors", errors.isEmpty())
        assertTrue(provider.closed)
        assertFalse(provider.hasOpenArchive())
        openedArchives.forEach { assertArchiveClosed(it) }

        val opensBeforePostClose = openCount.get()
        val postCloseResp = provider.provideAsset("${provider.virtualDomain}Text/ch0.xhtml?__chapter=0")
        assertNotNull(postCloseResp)
        assertEquals(404, postCloseResp?.statusCode)
        assertEquals(opensBeforePostClose, openCount.get())
        assertFalse(provider.hasOpenArchive())
    }

    @Test
    fun preloadChaptersAsync_whenJobCancelled_stopsWithoutInvokingHarvestCallback() = runBlocking {
        val epubFile = createTempEpubFile(chapterCount = 4)
        val chapters = createEpubChapters(bookId = 50L, count = 4)
        val enteredOpen = CountDownLatch(1)
        val releaseOpen = CountDownLatch(1)
        val harvestInvoked = AtomicBoolean(false)
        val openedArchives = CopyOnWriteArrayList<BookArchive>()

        val provider = createProvider(
            book = createBook(id = 50L, uuid = "cancel-preload-epub", file = epubFile, format = BookFormat.EPUB, totalChapters = 4),
            chapters = chapters,
            archiveFactory = {
                enteredOpen.countDown()
                assertTrue(releaseOpen.await(5, TimeUnit.SECONDS))
                BookArchiveOpener.open(epubFile, "epub").also { openedArchives.add(it) }
            }
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val job = provider.harvestBookIllustrationsAsync(scope, initialCenterChapterIndex = 0, initialDelayMs = 0L) { _: List<BookIllustration> ->
                harvestInvoked.set(true)
            }
            assertTrue(enteredOpen.await(5, TimeUnit.SECONDS))
            job.cancel()
            releaseOpen.countDown()
            job.join()

            assertTrue(job.isCancelled)
            assertFalse(harvestInvoked.get())
        } finally {
            provider.close()
            scope.cancel()
        }

        openedArchives.forEach { assertArchiveClosed(it) }
    }

    @Test
    fun testAssetProviderMimeTypeMapping() {
        assertEquals("image/avif", BookAssetProvider.getMimeType("cover.avif"))
        assertEquals("image/bmp", BookAssetProvider.getMimeType("pic.bmp"))
        assertEquals("image/x-icon", BookAssetProvider.getMimeType("favicon.ico"))
        assertEquals("audio/mpeg", BookAssetProvider.getMimeType("voice.mp3"))
        assertEquals("audio/mp4", BookAssetProvider.getMimeType("audio.m4a"))
        assertEquals("video/mp4", BookAssetProvider.getMimeType("movie.mp4"))
        assertEquals("application/vnd.ms-fontobject", BookAssetProvider.getMimeType("font.eot"))
        assertEquals("font/sfnt", BookAssetProvider.getMimeType("font.sfnt"))
        assertEquals("font/otf", BookAssetProvider.getMimeType("font.otf"))
        assertEquals("font/ttf", BookAssetProvider.getMimeType("font.ttf"))
        assertEquals("font/woff2", BookAssetProvider.getMimeType("font.woff2"))
    }

    private fun createProvider(
        book: Book,
        chapters: List<Chapter>,
        archiveFactory: (() -> BookArchive)? = null,
        txtChannelFactory: (() -> FileChannel)? = null
    ): BookAssetProvider {
        return BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { chapters },
            archiveFactory = archiveFactory,
            txtChannelFactory = txtChannelFactory
        )
    }

    private fun createBook(
        id: Long,
        uuid: String,
        file: File,
        format: BookFormat,
        totalChapters: Int,
        wordCount: Long = 0L,
        illustrationsJson: String? = null
    ): Book {
        return Book(
            id = id,
            bookUuid = uuid,
            title = "Test Book $id",
            totalChapters = totalChapters,
            wordCount = wordCount,
            source = BookSource(
                bookId = id,
                localFileUri = file.absolutePath,
                fileSize = file.length(),
                format = format.extension,
                charset = "UTF-8"
            ),
            illustrationsJson = illustrationsJson
        )
    }

    private fun createEpubChapters(bookId: Long, count: Int): List<Chapter> {
        return (0 until count).map { idx ->
            Chapter(
                bookId = bookId,
                index = idx,
                title = "Chapter ${idx + 1}",
                resourcePath = "Text/ch$idx.xhtml"
            )
        }
    }

    private fun createTempEpubFile(chapterCount: Int): File {
        val tempZip = File.createTempFile("book_asset_provider_test_", ".epub").apply {
            deleteOnExit()
            tempFiles.add(this)
        }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            for (i in 0 until chapterCount) {
                zip.putNextEntry(ZipEntry("Text/ch$i.xhtml"))
                val xhtml = "<html><head><title>Ch $i</title></head><body><p>Chapter $i body content.</p></body></html>"
                zip.write(xhtml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("Images/uncached.bin"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        return tempZip
    }

    private fun createTempTxtFile(content: String): File {
        val tempTxt = File.createTempFile("book_asset_provider_test_", ".txt").apply {
            deleteOnExit()
            tempFiles.add(this)
        }
        tempTxt.writeText(content, Charsets.UTF_8)
        return tempTxt
    }

    private fun assertArchiveClosed(archive: BookArchive) {
        val result = runCatching { archive.readBytes("Images/uncached.bin") }
        assertTrue("Expected closed EpubArchive to fail reading uncached entry", result.isFailure)
    }

    @Test
    fun provideAsset_encodesSpecialChapterPathAndRebasesExternalRootCss() {
        val tempZip = File.createTempFile("book_asset_special_", ".epub").apply {
            deleteOnExit()
            tempFiles.add(this)
        }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/C# 100%_ch.xhtml"))
            zip.write("<html><body><p>Special Path Content</p></body></html>".toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("Styles/gbk.css"))
            val gbkCss = """@font-face { font-family: "宋体"; src: url(/Fonts/song.ttf); } .a { background: url("../Images/a.png"); }"""
            zip.write(gbkCss.toByteArray(java.nio.charset.Charset.forName("GB18030")))
            zip.closeEntry()
        }

        val book = createBook(id = 91L, uuid = "special-uuid", file = tempZip, format = BookFormat.EPUB, totalChapters = 1)
        val chapter = Chapter(bookId = 91L, index = 0, title = "C#", resourcePath = "Text/C# 100%_ch.xhtml")
        val provider = createProvider(
            book = book,
            chapters = listOf(chapter),
            archiveFactory = { BookArchiveOpener.open(tempZip, "epub") }
        )
        try {
            val chapterUrl = BookAssetProvider.buildChapterUrl(book.bookUuid, chapter)
            assertTrue("buildChapterUrl 应转义 #、空格与 %", chapterUrl.contains("C%23%20100%25_ch.xhtml"))
            val chResp = provider.provideAsset(chapterUrl)
            assertEquals(200, chResp?.statusCode)
            val chJson = chResp?.data?.bufferedReader()?.use { it.readText() }.orEmpty()
            assertTrue(chJson.contains("Special Path Content"))

            val cssResp = provider.provideAsset("${provider.virtualDomain}Styles/gbk.css")
            assertEquals(200, cssResp?.statusCode)
            val cssText = cssResp?.data?.bufferedReader()?.use { it.readText() }.orEmpty()
            assertTrue("非 UTF-8 外部 CSS 应正确解码中文字体名", cssText.contains("宋体"))
            assertTrue("外部 CSS 根相对路径应补齐沙盒前缀", cssText.contains("url(/books/special-uuid/Fonts/song.ttf)"))
            assertTrue("外部 CSS 相对路径应保持不变", cssText.contains("""url("../Images/a.png")"""))
        } finally {
            provider.close()
        }
    }
}
