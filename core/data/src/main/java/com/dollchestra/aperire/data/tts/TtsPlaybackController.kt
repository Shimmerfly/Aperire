package com.dollchestra.aperire.data.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.library.resolveEffectiveEndChapterIndex
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.TtsBackendCatalog
import com.dollchestra.aperire.domain.reader.TtsBackendListener
import com.dollchestra.aperire.domain.reader.TtsErrorReason
import com.dollchestra.aperire.domain.reader.TtsPlaybackBackend
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.domain.reader.TtsPlaybackStatus
import com.dollchestra.aperire.domain.reader.TtsSegment
import com.dollchestra.aperire.domain.reader.TtsSegmentSplitter
import com.dollchestra.aperire.domain.reader.TtsTextPreprocessor
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 全局语音朗读播放控制器（应用级单例 SSOT）。
 *
 * 通过 [TtsBackendCatalog] 统一驱动系统 TTS、HTTP/OpenAI 兼容源与端侧离线神经模型；
 * 借助单调递增 [playbackEpoch]、双句无缝预入队、章尾静默预加载与高频倒计时频域隔离，
 * 保障零卡顿播放与零多余重组。
 */
class TtsPlaybackController(
    context: Context,
    private val bookRepository: BookRepository,
    private val settingsStore: ReadingSettingsStore,
    private val backendCatalog: TtsBackendCatalog = TtsBackendRegistry(context),
    private val textPreprocessor: TtsTextPreprocessor = TtsTextPreprocessor.IDENTITY,
    private val onServiceStateChanged: (Boolean) -> Unit = {},
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pauseIdleTimeoutMs: Long = DEFAULT_PAUSE_IDLE_TIMEOUT_MS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val minSessionDurationMs: Long = DEFAULT_MIN_SESSION_DURATION_MS,
) {

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager? = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val commandMutex = Mutex()
    private val progressPersistMutex = Mutex()
    private val playbackEpoch = AtomicLong(0L)

    private val _state = MutableStateFlow(buildInitialState(settingsStore.settingsState.value))
    val state: StateFlow<TtsPlaybackState> = _state.asStateFlow()

    private val _sleepTimerRemainingSec = MutableStateFlow(0)
    val sleepTimerRemainingSec: StateFlow<Int> = _sleepTimerRemainingSec.asStateFlow()

    private var activeBackend: TtsPlaybackBackend = backendCatalog.defaultBackend()
    private var activeBook: Book? = null
    private var activeChapters: List<Chapter> = emptyList()
    private var chapterByteOffsets: LongArray = LongArray(0)
    private var totalBookBytes: Long = 1L
    private var effectiveEndChapterIndex: Int = 0
    private var highestReadProgress: ReadingProgress? = null
    private var activeSession: TtsSessionTracker? = null

    private var enqueuedUpToIndex: Int = -1
    private var isTruePaused: Boolean = false
    private var serviceRunning: Boolean = false
    private var hasAudioFocus: Boolean = false
    private var pausedByAudioFocus: Boolean = false
    private var sleepTimerJob: Job? = null
    private var pauseIdleTimeoutJob: Job? = null
    private var nextChapterPreloadJob: Job? = null
    private var preloadedNextChapter: LoadedChapterSegments? = null
    private var catalogLoaded: Boolean = false

    private val backendListener = object : TtsBackendListener {
        override fun onStart(utteranceId: String) {
            scope.launch { handleUtteranceStart(utteranceId) }
        }

        override fun onDone(utteranceId: String) {
            scope.launch { handleUtteranceDone(utteranceId) }
        }

        override fun onError(utteranceId: String) {
            scope.launch { handleUtteranceError(utteranceId) }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch {
            commandMutex.withLock {
                when (focusChange) {
                    AudioManager.AUDIOFOCUS_LOSS -> {
                        hasAudioFocus = false
                        pausedByAudioFocus = false
                        if (_state.value.isPlaying) {
                            pauseInternal()
                        }
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        if (_state.value.isPlaying) {
                            pausedByAudioFocus = true
                            pauseInternal(keepAudioFocus = true)
                        }
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        hasAudioFocus = true
                        if (pausedByAudioFocus && _state.value.status == TtsPlaybackStatus.Paused) {
                            pausedByAudioFocus = false
                            resumeInternal()
                        }
                    }
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setAcceptsDelayedFocusGain(false)
        .setOnAudioFocusChangeListener(audioFocusChangeListener)
        .build()

    init {
        activeBackend.setListener(backendListener)

        scope.launch {
            settingsStore.settingsFlow.collect { settings ->
                _state.update { current ->
                    current.copy(
                        speechRate = settings.ttsSpeechRate,
                        pitch = settings.ttsPitch,
                        autoFollow = settings.ttsAutoFollow,
                        stopOnExitReader = settings.ttsStopOnExitReader
                    )
                }
            }
        }
    }

    fun ensureCatalogLoaded() {
        if (catalogLoaded) return
        scope.launch {
            commandMutex.withLock {
                if (catalogLoaded) return@withLock
                val preferredEngine = settingsStore.settingsState.value.ttsEngineId
                val ok = initializeBackendWithFallback(preferredEngine)
                if (ok) {
                    catalogLoaded = true
                    applyPreferredVoice(settingsStore.settingsState.value.ttsVoiceId)
                    refreshCatalogState()
                }
            }
        }
    }

    fun startReading(
        bookId: Long,
        chapterIndex: Int,
        startBlockIndex: Int = 0,
        startCharOffset: Int = 0
    ) {
        scope.launch {
            commandMutex.withLock {
                startReadingInternal(bookId, chapterIndex, startBlockIndex, startCharOffset)
            }
        }
    }

    fun togglePlayPause(
        fallbackBookId: Long? = null,
        fallbackChapterIndex: Int = 0,
        fallbackBlockIndex: Int = 0
    ) {
        scope.launch {
            commandMutex.withLock {
                when (_state.value.status) {
                    TtsPlaybackStatus.Playing -> pauseInternal()
                    TtsPlaybackStatus.Paused -> {
                        if (fallbackBookId != null && _state.value.bookId != fallbackBookId) {
                            startReadingInternal(fallbackBookId, fallbackChapterIndex, fallbackBlockIndex, 0)
                        } else {
                            resumeInternal()
                        }
                    }
                    TtsPlaybackStatus.Preparing -> pauseInternal()
                    TtsPlaybackStatus.Idle,
                    TtsPlaybackStatus.Error -> {
                        val targetBookId = fallbackBookId ?: _state.value.bookId ?: return@withLock
                        startReadingInternal(targetBookId, fallbackChapterIndex, fallbackBlockIndex, 0)
                    }
                }
            }
        }
    }

    fun pause() {
        scope.launch {
            commandMutex.withLock {
                pausedByAudioFocus = false
                pauseInternal()
            }
        }
    }

    fun resume() {
        scope.launch {
            commandMutex.withLock {
                pausedByAudioFocus = false
                resumeInternal()
            }
        }
    }

    fun stop() {
        scope.launch {
            commandMutex.withLock { stopInternal() }
        }
    }

    fun skipNextSentence() {
        scope.launch {
            commandMutex.withLock {
                val current = _state.value
                if (!current.isActive) return@withLock
                val nextIndex = current.currentSegmentIndex + 1
                if (nextIndex < current.segments.size) {
                    jumpToSegmentInCurrentChapter(nextIndex, autoplay = current.isPlaying)
                } else {
                    advanceToAdjacentChapter(direction = 1, autoplay = current.isPlaying)
                }
            }
        }
    }

    fun skipPreviousSentence() {
        scope.launch {
            commandMutex.withLock {
                val current = _state.value
                if (!current.isActive) return@withLock
                val prevIndex = current.currentSegmentIndex - 1
                if (prevIndex >= 0) {
                    jumpToSegmentInCurrentChapter(prevIndex, autoplay = current.isPlaying)
                } else {
                    advanceToAdjacentChapter(direction = -1, autoplay = current.isPlaying)
                }
            }
        }
    }

    fun updateSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(ReadingSettings.MIN_TTS_SPEECH_RATE, ReadingSettings.MAX_TTS_SPEECH_RATE)
        scope.launch {
            commandMutex.withLock {
                _state.update { it.copy(speechRate = clamped) }
                settingsStore.updateTtsSpeechRate(clamped)
                isTruePaused = false
                if (_state.value.isPlaying) {
                    speakCurrentSegmentLocked()
                }
            }
        }
    }

    fun updatePitch(pitch: Float) {
        val clamped = pitch.coerceIn(ReadingSettings.MIN_TTS_PITCH, ReadingSettings.MAX_TTS_PITCH)
        scope.launch {
            commandMutex.withLock {
                _state.update { it.copy(pitch = clamped) }
                settingsStore.updateTtsPitch(clamped)
                isTruePaused = false
                if (_state.value.isPlaying) {
                    speakCurrentSegmentLocked()
                }
            }
        }
    }

    fun setAutoFollow(enabled: Boolean) {
        scope.launch {
            _state.update { it.copy(autoFollow = enabled) }
            settingsStore.updateTtsAutoFollow(enabled)
        }
    }

    fun setStopOnExitReader(enabled: Boolean) {
        scope.launch {
            _state.update { it.copy(stopOnExitReader = enabled) }
            settingsStore.updateTtsStopOnExitReader(enabled)
        }
    }

    fun onReaderExited(bookId: Long?) {
        if (bookId == null) return
        scope.launch {
            commandMutex.withLock {
                val current = _state.value
                if (current.stopOnExitReader && current.isActive && current.bookId == bookId) {
                    stopInternal()
                }
            }
        }
    }

    fun selectEngine(engineId: String) {
        scope.launch {
            commandMutex.withLock {
                val wasPlaying = _state.value.isPlaying
                invalidatePlaybackLocked()

                val ok = initializeBackendWithFallback(engineId)
                if (!ok) {
                    settleActiveSessionLocked()
                    _state.update {
                        it.copy(
                            status = TtsPlaybackStatus.Error,
                            errorReason = TtsErrorReason.EngineInitFailed
                        )
                    }
                    syncServiceState(false)
                    return@withLock
                }
                catalogLoaded = true
                settingsStore.updateTtsEngineId(engineId)
                settingsStore.updateTtsVoiceId("")
                refreshCatalogState()
                if (wasPlaying) {
                    speakCurrentSegmentLocked()
                }
            }
        }
    }

    fun selectVoice(voiceId: String) {
        scope.launch {
            commandMutex.withLock {
                val wasPlaying = _state.value.isPlaying
                if (!catalogLoaded) {
                    val ok = initializeBackendWithFallback(settingsStore.settingsState.value.ttsEngineId)
                    if (!ok) return@withLock
                    catalogLoaded = true
                }
                if (activeBackend.selectVoice(voiceId)) {
                    settingsStore.updateTtsVoiceId(voiceId)
                    _state.update { it.copy(activeVoiceId = voiceId) }
                    isTruePaused = false
                    if (wasPlaying) {
                        speakCurrentSegmentLocked()
                    }
                }
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val normalized = minutes.coerceAtLeast(0)
        if (normalized == 0) {
            _sleepTimerRemainingSec.value = 0
            _state.update { it.copy(sleepTimerMinutes = 0) }
            return
        }
        val totalSeconds = normalized * SECONDS_PER_MINUTE
        _sleepTimerRemainingSec.value = totalSeconds
        _state.update { it.copy(sleepTimerMinutes = normalized) }

        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0) {
                delay(1000L)
                if (!_state.value.isActive) {
                    _sleepTimerRemainingSec.value = 0
                    _state.update { it.copy(sleepTimerMinutes = 0) }
                    return@launch
                }
                if (_state.value.isPlaying) {
                    remaining -= 1
                    _sleepTimerRemainingSec.value = remaining
                }
            }
            if (isActive && remaining <= 0) {
                _sleepTimerRemainingSec.value = 0
                _state.update { it.copy(sleepTimerMinutes = 0) }
                pause()
            }
        }
    }

    // region 1. 核心播放与跨章状态机

    private suspend fun startReadingInternal(
        bookId: Long,
        chapterIndex: Int,
        startBlockIndex: Int,
        startCharOffset: Int
    ) {
        val epoch = invalidatePlaybackLocked()
        settleActiveSessionLocked()
        pausedByAudioFocus = false

        val book = bookRepository.getBook(bookId)
        val chapters = bookRepository.getChapters(bookId)
        if (book == null || chapters.isEmpty()) {
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.NoReadableContent
                )
            }
            syncServiceState(false)
            return
        }

        activeBook = book
        activeChapters = chapters
        val (offsets, totalBytes) = ReaderSeekMath.calculateOffsets(chapters)
        chapterByteOffsets = offsets
        totalBookBytes = totalBytes
        effectiveEndChapterIndex = resolveEffectiveEndChapterIndex(chapters, offsets, totalBytes)
        highestReadProgress = withContext(ioDispatcher) {
            runCatching { bookRepository.getProgress(bookId) }.getOrNull()
        }
        if (epoch != playbackEpoch.get()) return

        val settings = settingsStore.settingsState.value
        val clampedChapter = chapterIndex.coerceIn(chapters.indices)
        _state.update {
            it.copy(
                bookId = book.id,
                bookTitle = book.title,
                bookCoverPath = book.coverPath,
                chapterIndex = clampedChapter,
                chapterTitle = chapters.getOrNull(clampedChapter)?.title.orEmpty(),
                status = TtsPlaybackStatus.Preparing,
                errorReason = null,
                speechRate = settings.ttsSpeechRate,
                pitch = settings.ttsPitch,
                autoFollow = settings.ttsAutoFollow,
                stopOnExitReader = settings.ttsStopOnExitReader
            )
        }
        syncServiceState(true)

        val engineOk = initializeBackendWithFallback(settings.ttsEngineId)
        if (epoch != playbackEpoch.get()) return
        if (!engineOk) {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.EngineInitFailed
                )
            }
            syncServiceState(false)
            return
        }
        catalogLoaded = true
        applyPreferredVoice(settings.ttsVoiceId)
        refreshCatalogState()

        val loaded = findReadableChapter(
            bookId = book.id,
            chapters = chapters,
            startIndex = clampedChapter,
            direction = 1
        )
        if (epoch != playbackEpoch.get()) return

        if (loaded == null) {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.NoReadableContent,
                    segments = emptyList(),
                    currentSegmentIndex = 0
                )
            }
            syncServiceState(false)
            return
        }

        val initialSegmentIndex = if (loaded.chapterIndex == clampedChapter) {
            TtsSegmentSplitter.findStartSegmentIndex(
                segments = loaded.segments,
                startBlockIndex = startBlockIndex,
                startCharOffset = startCharOffset
            )
        } else {
            0
        }

        _state.update {
            it.copy(
                bookId = book.id,
                bookTitle = book.title,
                bookCoverPath = book.coverPath,
                chapterIndex = loaded.chapterIndex,
                chapterTitle = chapters.getOrNull(loaded.chapterIndex)?.title.orEmpty(),
                segments = loaded.segments,
                currentSegmentIndex = initialSegmentIndex,
                errorReason = null
            )
        }

        speakCurrentSegmentLocked()
    }

    private fun pauseInternal(keepAudioFocus: Boolean = false) {
        if (!_state.value.isActive) return
        settleActiveSessionLocked()
        val truePaused = activeBackend.capabilities.supportsTruePause &&
            _state.value.isPlaying &&
            activeBackend.pause()
        if (truePaused) {
            isTruePaused = true
        } else {
            invalidatePlaybackLocked()
        }
        if (!keepAudioFocus) {
            abandonAudioFocus()
        }
        _state.update { it.copy(status = TtsPlaybackStatus.Paused, errorReason = null) }
        schedulePauseIdleTimeoutLocked()
        syncServiceState(true)
    }

    private fun resumeInternal() {
        val current = _state.value
        if (current.segments.isEmpty() || current.bookId == null) return
        cancelPauseIdleTimeoutLocked()
        if (isTruePaused) {
            if (!requestAudioFocus()) {
                _state.update { it.copy(status = TtsPlaybackStatus.Paused) }
                schedulePauseIdleTimeoutLocked()
                return
            }
            if (activeBackend.resume()) {
                isTruePaused = false
                _state.update { it.copy(status = TtsPlaybackStatus.Playing, errorReason = null) }
                syncServiceState(true)
                return
            }
            isTruePaused = false
        }
        speakCurrentSegmentLocked()
    }

    private fun stopInternal() {
        invalidatePlaybackLocked()
        settleActiveSessionLocked()
        pausedByAudioFocus = false
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerRemainingSec.value = 0
        abandonAudioFocus()
        activeBook = null
        activeChapters = emptyList()
        effectiveEndChapterIndex = 0
        highestReadProgress = null
        _state.update { current ->
            current.copy(
                bookId = null,
                bookTitle = "",
                bookCoverPath = null,
                chapterIndex = 0,
                chapterTitle = "",
                status = TtsPlaybackStatus.Idle,
                errorReason = null,
                segments = emptyList(),
                currentSegmentIndex = 0,
                sleepTimerMinutes = 0
            )
        }
        syncServiceState(false)
    }

    private fun jumpToSegmentInCurrentChapter(segmentIndex: Int, autoplay: Boolean) {
        val current = _state.value
        val clamped = segmentIndex.coerceIn(current.segments.indices)
        invalidatePlaybackLocked()
        _state.update { it.copy(currentSegmentIndex = clamped, errorReason = null) }
        persistCurrentSegmentProgress(force = false)
        if (autoplay) {
            speakCurrentSegmentLocked()
        } else if (_state.value.status == TtsPlaybackStatus.Paused) {
            schedulePauseIdleTimeoutLocked()
        }
    }

    private suspend fun advanceToAdjacentChapter(direction: Int, autoplay: Boolean) {
        val book = activeBook ?: return
        val chapters = activeChapters
        if (chapters.isEmpty()) return

        val currentIdx = _state.value.chapterIndex
        val nextStart = currentIdx + direction
        if (nextStart !in chapters.indices) {
            if (direction > 0) {
                persistBookCompletedProgressLocked(
                    bookId = book.id,
                    chapterIndex = currentIdx,
                    blockIndex = _state.value.currentSegment?.blockIndex ?: 0
                )
                stopInternal()
            }
            return
        }

        val cachedForward = if (direction > 0) {
            preloadedNextChapter?.takeIf { it.bookId == book.id && it.chapterIndex >= nextStart }
        } else {
            null
        }
        val epoch = invalidatePlaybackLocked()

        val loaded = if (cachedForward != null) {
            cachedForward
        } else {
            _state.update { it.copy(status = TtsPlaybackStatus.Preparing, errorReason = null) }
            findReadableChapter(
                bookId = book.id,
                chapters = chapters,
                startIndex = nextStart,
                direction = direction
            )
        }
        if (epoch != playbackEpoch.get()) return

        if (loaded == null) {
            if (direction > 0) {
                persistBookCompletedProgressLocked(
                    bookId = book.id,
                    chapterIndex = currentIdx,
                    blockIndex = _state.value.currentSegment?.blockIndex ?: 0
                )
                stopInternal()
            } else {
                _state.update {
                    it.copy(status = if (autoplay) TtsPlaybackStatus.Playing else TtsPlaybackStatus.Paused)
                }
            }
            return
        }

        val targetSegmentIdx = if (direction < 0) loaded.segments.lastIndex else 0
        _state.update {
            it.copy(
                chapterIndex = loaded.chapterIndex,
                chapterTitle = chapters.getOrNull(loaded.chapterIndex)?.title.orEmpty(),
                segments = loaded.segments,
                currentSegmentIndex = targetSegmentIdx,
                errorReason = null
            )
        }
        persistCurrentSegmentProgress(force = true)

        if (autoplay) {
            speakCurrentSegmentLocked()
        } else {
            _state.update { it.copy(status = TtsPlaybackStatus.Paused) }
            schedulePauseIdleTimeoutLocked()
            syncServiceState(true)
        }
    }

    // endregion

    // region 2. 双句无缝预排队与章尾静默预加载

    private fun speakCurrentSegmentLocked() {
        val current = _state.value
        val segment = current.currentSegment
        if (segment == null) {
            _state.update { it.copy(status = TtsPlaybackStatus.Idle) }
            syncServiceState(false)
            return
        }

        if (!requestAudioFocus()) {
            _state.update { it.copy(status = TtsPlaybackStatus.Paused) }
            schedulePauseIdleTimeoutLocked()
            return
        }

        cancelPauseIdleTimeoutLocked()
        val epoch = playbackEpoch.incrementAndGet()
        isTruePaused = false
        enqueuedUpToIndex = -1

        val utteranceId = encodeUtteranceId(epoch, current.chapterIndex, current.currentSegmentIndex)
        val enqueued = activeBackend.speak(
            utteranceId = utteranceId,
            text = segment.spokenText,
            speechRate = current.speechRate,
            pitch = current.pitch
        )
        if (enqueued) {
            enqueuedUpToIndex = current.currentSegmentIndex
            ensureActiveSessionStartedLocked(bookId = current.bookId, chapterIndex = current.chapterIndex)
            _state.update { it.copy(status = TtsPlaybackStatus.Playing, errorReason = null) }
            syncServiceState(true)
            enqueueLookaheadLocked(epoch, current.currentSegmentIndex)
        } else {
            settleActiveSessionLocked()
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.SynthesisFailed
                )
            }
            syncServiceState(false)
        }
    }

    private fun enqueueLookaheadLocked(epoch: Long, activeSegmentIndex: Int) {
        val current = _state.value
        val segments = current.segments
        if (activeBackend.capabilities.supportsPreloadQueue) {
            val targetMax = (activeSegmentIndex + LOOKAHEAD_SEGMENTS).coerceAtMost(segments.lastIndex)
            var idx = (enqueuedUpToIndex + 1).coerceAtLeast(activeSegmentIndex + 1)
            while (idx <= targetMax) {
                val nextSeg = segments[idx]
                val nextId = encodeUtteranceId(epoch, current.chapterIndex, idx)
                val accepted = activeBackend.enqueue(
                    utteranceId = nextId,
                    text = nextSeg.spokenText,
                    speechRate = current.speechRate,
                    pitch = current.pitch
                )
                if (!accepted) break
                enqueuedUpToIndex = idx
                idx++
            }
        }

        val remaining = segments.lastIndex - activeSegmentIndex
        if (remaining <= CHAPTER_PRELOAD_THRESHOLD) {
            scheduleNextChapterPreload(epoch, current.bookId, current.chapterIndex + 1)
        }
    }

    private fun scheduleNextChapterPreload(epoch: Long, bookId: Long?, nextChapterIndex: Int) {
        val resolvedBookId = bookId ?: return
        val chapters = activeChapters
        if (nextChapterIndex !in chapters.indices) return
        val existing = preloadedNextChapter
        if (existing != null && existing.bookId == resolvedBookId && existing.chapterIndex >= nextChapterIndex) {
            return
        }
        if (nextChapterPreloadJob?.isActive == true) return

        nextChapterPreloadJob = scope.launch {
            val loaded = findReadableChapter(
                bookId = resolvedBookId,
                chapters = chapters,
                startIndex = nextChapterIndex,
                direction = 1
            )
            if (epoch == playbackEpoch.get() && loaded != null) {
                preloadedNextChapter = loaded
            }
        }
    }

    private suspend fun handleUtteranceStart(utteranceId: String) {
        val parsed = parseUtteranceId(utteranceId) ?: return
        commandMutex.withLock {
            if (parsed.epoch != playbackEpoch.get()) return@withLock
            val current = _state.value
            if (!current.isPlaying || parsed.chapterIndex != current.chapterIndex) return@withLock
            if (parsed.segmentIndex in current.segments.indices && parsed.segmentIndex != current.currentSegmentIndex) {
                _state.update { it.copy(currentSegmentIndex = parsed.segmentIndex) }
            }
            activeSession = activeSession?.let { tracker ->
                if (tracker.bookId == current.bookId) tracker.copy(endChapterIndex = parsed.chapterIndex) else tracker
            }
            enqueueLookaheadLocked(parsed.epoch, parsed.segmentIndex)
            persistCurrentSegmentProgress(force = false)
        }
    }

    private suspend fun handleUtteranceDone(utteranceId: String) {
        val parsed = parseUtteranceId(utteranceId) ?: return
        commandMutex.withLock {
            if (parsed.epoch != playbackEpoch.get()) return@withLock
            val current = _state.value
            if (!current.isPlaying || parsed.chapterIndex != current.chapterIndex) return@withLock

            if (enqueuedUpToIndex > parsed.segmentIndex) {
                return@withLock
            }

            val nextIndex = parsed.segmentIndex + 1
            if (nextIndex < current.segments.size) {
                _state.update { it.copy(currentSegmentIndex = nextIndex) }
                speakCurrentSegmentLocked()
            } else {
                val targetBookId = current.bookId
                if (targetBookId != null && parsed.chapterIndex >= effectiveEndChapterIndex) {
                    persistBookCompletedProgressLocked(
                        bookId = targetBookId,
                        chapterIndex = parsed.chapterIndex,
                        blockIndex = current.segments.lastOrNull()?.blockIndex ?: 0
                    )
                }
                advanceToAdjacentChapter(direction = 1, autoplay = true)
            }
        }
    }

    private suspend fun handleUtteranceError(utteranceId: String) {
        val parsed = parseUtteranceId(utteranceId) ?: return
        commandMutex.withLock {
            if (parsed.epoch != playbackEpoch.get()) return@withLock
            invalidatePlaybackLocked()
            settleActiveSessionLocked()
            abandonAudioFocus()
            _state.update {
                it.copy(
                    status = TtsPlaybackStatus.Error,
                    errorReason = TtsErrorReason.SynthesisFailed
                )
            }
            syncServiceState(false)
        }
    }

    private fun invalidatePlaybackLocked(): Long {
        val nextEpoch = playbackEpoch.incrementAndGet()
        isTruePaused = false
        enqueuedUpToIndex = -1
        cancelPauseIdleTimeoutLocked()
        nextChapterPreloadJob?.cancel()
        nextChapterPreloadJob = null
        preloadedNextChapter = null
        activeBackend.stop()
        return nextEpoch
    }

    private fun schedulePauseIdleTimeoutLocked() {
        cancelPauseIdleTimeoutLocked()
        if (pauseIdleTimeoutMs <= 0L) return
        val expectedEpoch = playbackEpoch.get()
        pauseIdleTimeoutJob = scope.launch {
            delay(pauseIdleTimeoutMs)
            commandMutex.withLock {
                if (expectedEpoch == playbackEpoch.get() && _state.value.status == TtsPlaybackStatus.Paused) {
                    stopInternal()
                }
            }
        }
    }

    private fun cancelPauseIdleTimeoutLocked() {
        pauseIdleTimeoutJob?.cancel()
        pauseIdleTimeoutJob = null
    }

    // endregion

    // region 3. 后端路由、章节切片与进度持久化

    private data class TtsSessionTracker(
        val bookId: Long,
        val startedAt: Long,
        val startChapterIndex: Int,
        val endChapterIndex: Int
    )

    private data class LoadedChapterSegments(
        val bookId: Long,
        val chapterIndex: Int,
        val segments: List<TtsSegment>
    )

    private data class ParsedUtteranceId(
        val epoch: Long,
        val chapterIndex: Int,
        val segmentIndex: Int
    )

    private suspend fun findReadableChapter(
        bookId: Long,
        chapters: List<Chapter>,
        startIndex: Int,
        direction: Int
    ): LoadedChapterSegments? {
        val maxSegmentChars = activeBackend.capabilities.preferredMaxSegmentChars
        var idx = startIndex
        while (idx in chapters.indices) {
            val chapter = chapters[idx]
            if (!chapter.isCover) {
                val blocks = try {
                    withContext(ioDispatcher) {
                        bookRepository.getChapterBlocks(bookId, idx)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to extract blocks for chapter=$idx", t)
                    emptyList()
                }
                val segments = TtsSegmentSplitter.splitChapterBlocks(
                    chapterIndex = idx,
                    blocks = blocks,
                    maxSegmentChars = maxSegmentChars,
                    preprocessor = textPreprocessor
                )
                if (segments.isNotEmpty()) {
                    return LoadedChapterSegments(bookId, idx, segments)
                }
            }
            idx += direction
        }
        return null
    }

    private suspend fun initializeBackendWithFallback(preferredEngineId: String): Boolean {
        val requestedId = preferredEngineId.trim()
        val target = backendCatalog.resolveBackend(requestedId.ifEmpty { null })
        if (switchAndInitBackend(target, requestedId.ifEmpty { null })) {
            return true
        }
        if (requestedId.isNotEmpty()) {
            Log.w(TAG, "Preferred TTS backend failed ($requestedId), falling back to default")
            val fallback = backendCatalog.defaultBackend()
            return switchAndInitBackend(fallback, null)
        }
        return false
    }

    private suspend fun switchAndInitBackend(
        target: TtsPlaybackBackend,
        engineId: String?
    ): Boolean {
        if (activeBackend !== target) {
            activeBackend.setListener(null)
            activeBackend.stop()
            activeBackend = target
            activeBackend.setListener(backendListener)
        }
        return target.initialize(engineId)
    }

    private fun applyPreferredVoice(preferredVoiceId: String) {
        if (preferredVoiceId.isNotBlank()) {
            activeBackend.selectVoice(preferredVoiceId)
        }
    }

    private fun refreshCatalogState() {
        val engines = backendCatalog.listEngines()
        val voices = activeBackend.listVoices()
        val resolvedEngineId = activeBackend.activeEngineId()
        val resolvedVoiceId = activeBackend.activeVoiceId()
        _state.update {
            it.copy(
                availableEngines = engines,
                availableVoices = voices,
                activeEngineId = resolvedEngineId,
                activeVoiceId = resolvedVoiceId
            )
        }
    }

    private fun persistCurrentSegmentProgress(force: Boolean) {
        val current = _state.value
        val bookId = current.bookId ?: return
        val segment = current.currentSegment ?: return
        val totalSegs = current.segments.size.coerceAtLeast(1)
        val chapterProgress = (current.currentSegmentIndex.toFloat() / totalSegs.toFloat()).coerceIn(0f, 1f)
        val globalPercent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = current.chapterIndex,
            chapterProgress = chapterProgress,
            chapterByteOffsets = chapterByteOffsets,
            totalBytes = totalBookBytes
        )
        val existing = highestReadProgress
        val now = clockMillis()
        val effectiveReadPercent = if (globalPercent >= COMPLETED_PROGRESS_THRESHOLD) 1f else globalPercent
        val advanceRead = existing == null || effectiveReadPercent >= existing.readProgressPercent
        val nextReadPercent = if (advanceRead) effectiveReadPercent else existing.readProgressPercent
        val completedAt = ReadingProgress.resolveCompletedAt(
            existingCompletedAt = existing?.completedAt,
            readProgressPercent = nextReadPercent,
            nowMillis = now
        )
        val nextReadChapterProgress = when {
            !advanceRead -> existing.readChapterProgress
            effectiveReadPercent >= 1f -> 1f
            else -> chapterProgress
        }
        val updated = ReadingProgress(
            bookId = bookId,
            resumeChapterIndex = current.chapterIndex,
            resumeCharOffset = segment.blockIndex,
            resumeChapterProgress = chapterProgress,
            resumeProgressPercent = globalPercent,
            readChapterIndex = if (advanceRead) current.chapterIndex else existing.readChapterIndex,
            readCharOffset = if (advanceRead) segment.blockIndex else existing.readCharOffset,
            readChapterProgress = nextReadChapterProgress,
            readProgressPercent = nextReadPercent,
            updatedAt = now,
            completedAt = completedAt
        )
        highestReadProgress = updated

        scope.launch(ioDispatcher) {
            progressPersistMutex.withLock {
                runCatching {
                    bookRepository.saveProgress(updated, force = force || completedAt != existing?.completedAt)
                }.onFailure { t ->
                    Log.w(TAG, "Failed to persist TTS progress", t)
                }
            }
        }
    }

    private fun persistBookCompletedProgressLocked(
        bookId: Long,
        chapterIndex: Int,
        blockIndex: Int
    ) {
        val now = clockMillis()
        val existing = highestReadProgress
        val completedAt = ReadingProgress.resolveCompletedAt(
            existingCompletedAt = existing?.completedAt,
            readProgressPercent = 1f,
            nowMillis = now
        )
        val updated = ReadingProgress(
            bookId = bookId,
            resumeChapterIndex = chapterIndex,
            resumeCharOffset = blockIndex,
            resumeChapterProgress = 1f,
            resumeProgressPercent = 1f,
            readChapterIndex = chapterIndex,
            readCharOffset = blockIndex,
            readChapterProgress = 1f,
            readProgressPercent = 1f,
            updatedAt = now,
            completedAt = completedAt
        )
        highestReadProgress = updated

        scope.launch(ioDispatcher) {
            progressPersistMutex.withLock {
                runCatching {
                    bookRepository.saveProgress(updated, force = true)
                }.onFailure { t ->
                    Log.w(TAG, "Failed to persist TTS completed progress", t)
                }
            }
        }
    }

    private fun ensureActiveSessionStartedLocked(bookId: Long?, chapterIndex: Int) {
        if (bookId == null) return
        val existing = activeSession
        if (existing != null && existing.bookId == bookId) {
            activeSession = existing.copy(endChapterIndex = chapterIndex)
            return
        }
        if (existing != null) {
            settleActiveSessionLocked()
        }
        activeSession = TtsSessionTracker(
            bookId = bookId,
            startedAt = clockMillis(),
            startChapterIndex = chapterIndex,
            endChapterIndex = chapterIndex
        )
    }

    private fun settleActiveSessionLocked() {
        val tracker = activeSession ?: return
        activeSession = null
        val endedAt = clockMillis()
        if (endedAt - tracker.startedAt < minSessionDurationMs) return
        val session = ReadingSession(
            bookId = tracker.bookId,
            startedAt = tracker.startedAt,
            endedAt = endedAt,
            startChapterIndex = tracker.startChapterIndex,
            endChapterIndex = tracker.endChapterIndex
        )
        scope.launch(ioDispatcher) {
            runCatching {
                bookRepository.recordReadingSession(session)
            }.onFailure { t ->
                Log.w(TAG, "Failed to record TTS reading session", t)
            }
        }
    }

    private fun syncServiceState(active: Boolean) {
        if (serviceRunning == active) return
        serviceRunning = active
        onServiceStateChanged(active)
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val manager = audioManager ?: return true
        val granted = manager.requestAudioFocus(audioFocusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasAudioFocus = granted
        return granted
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        audioManager?.abandonAudioFocusRequest(audioFocusRequest)
        hasAudioFocus = false
    }

    private fun encodeUtteranceId(epoch: Long, chapterIndex: Int, segmentIndex: Int): String =
        "$epoch|$chapterIndex|$segmentIndex"

    private fun parseUtteranceId(utteranceId: String): ParsedUtteranceId? {
        val parts = utteranceId.split('|')
        if (parts.size != 3) return null
        val epoch = parts[0].toLongOrNull() ?: return null
        val chapterIndex = parts[1].toIntOrNull() ?: return null
        val segmentIndex = parts[2].toIntOrNull() ?: return null
        return ParsedUtteranceId(epoch, chapterIndex, segmentIndex)
    }

    private fun buildInitialState(settings: ReadingSettings): TtsPlaybackState =
        TtsPlaybackState(
            speechRate = settings.ttsSpeechRate,
            pitch = settings.ttsPitch,
            autoFollow = settings.ttsAutoFollow,
            stopOnExitReader = settings.ttsStopOnExitReader,
            activeEngineId = settings.ttsEngineId,
            activeVoiceId = settings.ttsVoiceId
        )

    // endregion

    companion object {
        private const val TAG = "TtsPlaybackController"
        private const val SECONDS_PER_MINUTE = 60
        private const val LOOKAHEAD_SEGMENTS = 1
        private const val CHAPTER_PRELOAD_THRESHOLD = 2
        const val DEFAULT_PAUSE_IDLE_TIMEOUT_MS = 10L * 60L * 1000L
        const val DEFAULT_MIN_SESSION_DURATION_MS = 10_000L
    }
}
