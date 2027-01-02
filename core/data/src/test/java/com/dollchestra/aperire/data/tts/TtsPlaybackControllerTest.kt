package com.dollchestra.aperire.data.tts

import android.content.Context
import com.dollchestra.aperire.data.db.AppDatabase
import com.dollchestra.aperire.data.db.BookEntity
import com.dollchestra.aperire.data.db.BookSourceEntity
import com.dollchestra.aperire.data.db.ChapterEntity
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.reader.TtsBackendCapabilities
import com.dollchestra.aperire.domain.reader.TtsBackendCatalog
import com.dollchestra.aperire.domain.reader.TtsBackendListener
import com.dollchestra.aperire.domain.reader.TtsBackendType
import com.dollchestra.aperire.domain.reader.TtsEngineInfo
import com.dollchestra.aperire.domain.reader.TtsPlaybackBackend
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.domain.reader.TtsVoiceInfo
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TtsPlaybackControllerTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: BookRepository
    private lateinit var settingsStore: ReadingSettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
        repository = BookRepository(context = context, db = database)
        settingsStore = ReadingSettingsStore(context)
        runBlocking {
            settingsStore.resetToDefaults()
        }
    }

    @After
    fun tearDown() {
        File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).deleteRecursively()
    }

    @Test
    fun startReading_populatesBookCoverPath_andStopClearsIt(): Unit = runBlocking {
        val coverPath = "covers/sample-cover.webp"
        val bookId = seedTxtBook(
            title = "Cover Book",
            content = "First readable sentence. Second readable sentence.",
            coverPath = coverPath,
        )
        val serviceEvents = MutableStateFlow<List<Boolean>>(emptyList())
        val controller = createController(
            onServiceStateChanged = { active -> serviceEvents.update { it + active } },
        )

        controller.startReading(bookId = bookId, chapterIndex = 0)
        awaitState(controller) { it.status == TtsPlaybackStatus.Playing }

        assertEquals(bookId, controller.state.value.bookId)
        assertEquals(coverPath, controller.state.value.bookCoverPath)
        withTimeout(3_000L) {
            serviceEvents.first { it == listOf(true) }
        }

        controller.stop()
        awaitState(controller) { it.status == TtsPlaybackStatus.Idle }

        assertNull(controller.state.value.bookId)
        assertNull(controller.state.value.bookCoverPath)
        withTimeout(3_000L) {
            serviceEvents.first { it == listOf(true, false) }
        }
        Unit
    }

    @Test
    fun onReaderExited_defaultKeepsPlaying_andEnabledStopsMatchingBookOnly(): Unit = runBlocking {
        val bookId = seedTxtBook(
            title = "Exit Policy Book",
            content = "Reading aloud continues after leaving the reader by default.",
        )
        val controller = createController()

        controller.startReading(bookId = bookId, chapterIndex = 0)
        awaitState(controller) { it.status == TtsPlaybackStatus.Playing }
        assertFalse(controller.state.value.stopOnExitReader)

        controller.onReaderExited(bookId)
        delay(80L)
        assertEquals(TtsPlaybackStatus.Playing, controller.state.value.status)

        controller.setStopOnExitReader(true)
        awaitState(controller) { it.stopOnExitReader }
        withTimeout(3_000L) {
            settingsStore.settingsFlow.first { it.ttsStopOnExitReader }
        }

        controller.onReaderExited(bookId + 999L)
        delay(80L)
        assertEquals(TtsPlaybackStatus.Playing, controller.state.value.status)

        controller.onReaderExited(bookId)
        awaitState(controller) { it.status == TtsPlaybackStatus.Idle }
        assertNull(controller.state.value.bookId)
    }

    @Test
    fun pauseIdleTimeout_stopsPlaybackAfterTimeout_andResumeCancelsTimeout(): Unit = runBlocking {
        val bookId = seedTxtBook(
            title = "Pause Timeout Book",
            content = "Sentence one for pause timeout verification. Sentence two follows.",
        )
        val serviceEvents = MutableStateFlow<List<Boolean>>(emptyList())
        val controller = createController(
            pauseIdleTimeoutMs = 150L,
            onServiceStateChanged = { active -> serviceEvents.update { it + active } },
        )

        controller.startReading(bookId = bookId, chapterIndex = 0)
        awaitState(controller) { it.status == TtsPlaybackStatus.Playing }

        controller.pause()
        awaitState(controller) { it.status == TtsPlaybackStatus.Paused }
        delay(60L)
        controller.resume()
        awaitState(controller) { it.status == TtsPlaybackStatus.Playing }

        delay(180L)
        assertEquals(TtsPlaybackStatus.Playing, controller.state.value.status)

        controller.pause()
        awaitState(controller) { it.status == TtsPlaybackStatus.Paused }
        awaitState(controller, timeoutMs = 2_000L) { it.status == TtsPlaybackStatus.Idle }

        assertNull(controller.state.value.bookId)
        withTimeout(3_000L) {
            serviceEvents.first { it.lastOrNull() == false }
        }
        Unit
    }

    @Test
    fun playback_recordsReadingSessionAndCompletesBookAtFinalChapter(): Unit = runBlocking {
        val bookId = seedTxtBook(
            title = "Session And Completion Book",
            content = "Only sentence in book.",
        )
        var nowMs = 100_000L
        val backend = FakeTtsBackend(autoNotifyStart = false)
        val catalog = object : TtsBackendCatalog {
            override fun listEngines(): List<TtsEngineInfo> = listOf(backend.engineInfo)
            override fun resolveBackend(engineId: String?): TtsPlaybackBackend = backend
            override fun defaultBackend(): TtsPlaybackBackend = backend
        }
        val controller = TtsPlaybackController(
            context = context,
            bookRepository = repository,
            settingsStore = settingsStore,
            backendCatalog = catalog,
            mainDispatcher = Dispatchers.Default,
            ioDispatcher = Dispatchers.IO,
            clockMillis = { nowMs },
            minSessionDurationMs = 10_000L,
        )

        controller.startReading(bookId = bookId, chapterIndex = 0)
        withTimeout(3_000L) {
            while (backend.lastUtteranceId == null) {
                delay(10L)
            }
        }
        val utteranceId = backend.lastUtteranceId!!
        backend.emitStart(utteranceId)
        awaitState(controller) { it.status == TtsPlaybackStatus.Playing }

        nowMs += 25_000L
        backend.emitDone(utteranceId)
        awaitState(controller) { it.status == TtsPlaybackStatus.Idle }

        val sessions = withTimeout(3_000L) {
            while (database.readingHistoryDao().getAllHistories().isEmpty()) {
                delay(20L)
            }
            database.readingHistoryDao().getAllHistories()
        }
        assertEquals(1, sessions.size)
        assertEquals(bookId, sessions.single().bookId)
        assertEquals(100_000L, sessions.single().startedAt)
        assertEquals(125_000L, sessions.single().endedAt)

        val progress = withTimeout(3_000L) {
            while ((repository.getProgress(bookId)?.readProgressPercent ?: 0f) < 1f) {
                delay(20L)
            }
            repository.getProgress(bookId)!!
        }
        assertEquals(1f, progress.readProgressPercent, 0.0001f)
        assertEquals(125_000L, progress.completedAt)
    }

    private fun createController(
        pauseIdleTimeoutMs: Long = TtsPlaybackController.DEFAULT_PAUSE_IDLE_TIMEOUT_MS,
        onServiceStateChanged: (Boolean) -> Unit = {},
    ): TtsPlaybackController {
        val backend = FakeTtsBackend()
        val catalog = object : TtsBackendCatalog {
            override fun listEngines(): List<TtsEngineInfo> = listOf(backend.engineInfo)
            override fun resolveBackend(engineId: String?): TtsPlaybackBackend = backend
            override fun defaultBackend(): TtsPlaybackBackend = backend
        }
        return TtsPlaybackController(
            context = context,
            bookRepository = repository,
            settingsStore = settingsStore,
            backendCatalog = catalog,
            onServiceStateChanged = onServiceStateChanged,
            mainDispatcher = Dispatchers.Default,
            ioDispatcher = Dispatchers.IO,
            pauseIdleTimeoutMs = pauseIdleTimeoutMs,
        )
    }

    private suspend fun awaitState(
        controller: TtsPlaybackController,
        timeoutMs: Long = 3_000L,
        predicate: (com.dollchestra.aperire.domain.reader.TtsPlaybackState) -> Boolean,
    ) {
        withTimeout(timeoutMs) {
            controller.state.first(predicate)
        }
    }

    private suspend fun seedTxtBook(
        title: String,
        content: String,
        coverPath: String? = null,
    ): Long {
        val bookUuid = UUID.randomUUID().toString()
        val booksDir = File(context.filesDir, BookStorageHelper.SANDBOX_BOOKS_DIR).apply { mkdirs() }
        val file = File(booksDir, "$bookUuid.txt")
        val bytes = content.toByteArray(Charsets.UTF_8)
        file.writeBytes(bytes)

        val dao = database.bookDao()
        val bookId = dao.insertBook(
            BookEntity(
                bookUuid = bookUuid,
                title = title,
                author = "Author",
                coverPath = coverPath,
                coverProbeState = if (coverPath != null) CoverProbeState.READY else CoverProbeState.MISSING,
                totalChapters = 1,
            )
        )
        dao.upsertSource(
            BookSourceEntity(
                bookId = bookId,
                originType = BookSourceOrigin.LOCAL_SANDBOX,
                localFileUri = "${BookStorageHelper.SANDBOX_BOOKS_DIR}/$bookUuid.txt",
                originalFileName = "$title.txt",
                fileSize = bytes.size.toLong(),
                format = "txt",
                charset = "UTF-8",
            )
        )
        dao.insertChapters(
            listOf(
                ChapterEntity(
                    bookId = bookId,
                    index = 0,
                    title = "Chapter 1",
                    startByteOffset = 0L,
                    byteLength = bytes.size.toLong(),
                    charCount = content.length.toLong(),
                )
            )
        )
        return bookId
    }

    private class FakeTtsBackend(
        private val autoNotifyStart: Boolean = true,
    ) : TtsPlaybackBackend {
        val engineInfo = TtsEngineInfo(
            id = "fake:tts",
            label = "Fake TTS",
            backendType = TtsBackendType.System,
            capabilities = TtsBackendCapabilities(
                supportsPitch = true,
                supportsPreloadQueue = true,
                supportsTruePause = true,
            ),
        )

        override val backendType: TtsBackendType = TtsBackendType.System
        override val capabilities: TtsBackendCapabilities = engineInfo.capabilities
        private var listener: TtsBackendListener? = null
        @Volatile
        var lastUtteranceId: String? = null

        override suspend fun initialize(engineId: String?): Boolean = true

        override fun speak(utteranceId: String, text: String, speechRate: Float, pitch: Float): Boolean {
            lastUtteranceId = utteranceId
            if (autoNotifyStart) {
                listener?.onStart(utteranceId)
            }
            return true
        }

        fun emitStart(utteranceId: String) {
            listener?.onStart(utteranceId)
        }

        fun emitDone(utteranceId: String) {
            listener?.onDone(utteranceId)
        }

        override fun enqueue(utteranceId: String, text: String, speechRate: Float, pitch: Float): Boolean = true

        override fun pause(): Boolean = true

        override fun resume(): Boolean = true

        override fun stop() = Unit

        override fun shutdown() = Unit

        override fun listVoices(): List<TtsVoiceInfo> = emptyList()

        override fun selectVoice(voiceId: String): Boolean = true

        override fun activeEngineId(): String = engineInfo.id

        override fun activeVoiceId(): String = ""

        override fun setListener(listener: TtsBackendListener?) {
            this.listener = listener
        }
    }
}
