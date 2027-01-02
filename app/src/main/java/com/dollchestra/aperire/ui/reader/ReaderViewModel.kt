package com.dollchestra.aperire.ui.reader

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dollchestra.aperire.data.AppDataRegistry
import com.dollchestra.aperire.data.extension.builder.OnlineChapterBundleFormatter
import com.dollchestra.aperire.data.extension.repo.ExtensionDownloadExecutor
import com.dollchestra.aperire.data.extension.repo.ExtensionRepositoryManager
import com.dollchestra.aperire.data.extension.repo.OnlineChapterAssetLoader
import com.dollchestra.aperire.data.parser.ChineseScriptConverter
import com.dollchestra.aperire.data.preferences.BookshelfSettingsStore
import com.dollchestra.aperire.data.preferences.ReaderSearchHistoryStore
import com.dollchestra.aperire.data.preferences.ReadingSettingsStore
import com.dollchestra.aperire.data.remote.CoverSearchService
import com.dollchestra.aperire.data.repository.AnnotationRepository
import com.dollchestra.aperire.data.repository.BookLibraryService
import com.dollchestra.aperire.data.repository.BookRepository
import com.dollchestra.aperire.data.repository.CategoryRepository
import com.dollchestra.aperire.data.tts.TtsPlaybackController
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookIllustration
import com.dollchestra.aperire.domain.book.BookNotesMarkdownFormatter
import com.dollchestra.aperire.domain.book.BookNotesMarkdownLabels
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.CoverSearchSource
import com.dollchestra.aperire.domain.book.NativeFootnotePatch
import com.dollchestra.aperire.domain.book.NativeFootnotePatchOp
import com.dollchestra.aperire.domain.book.ReadingProgress
import com.dollchestra.aperire.domain.book.RemoteCoverCandidate
import com.dollchestra.aperire.domain.book.buildFullTocTree
import com.dollchestra.aperire.domain.book.matchesPlainBookmarkOffset
import com.dollchestra.aperire.domain.extension.ExtensionAuthRequiredException
import com.dollchestra.aperire.domain.extension.ExtensionRateLimitException
import com.dollchestra.aperire.domain.extension.OnlineTocMapper
import com.dollchestra.aperire.domain.extension.RemoteTocNode
import com.dollchestra.aperire.domain.extension.RemoteWorkDetail
import com.dollchestra.aperire.domain.library.BookshelfCategory
import com.dollchestra.aperire.domain.library.BookshelfIndexLocale
import com.dollchestra.aperire.domain.library.BookshelfSettings
import com.dollchestra.aperire.domain.library.BookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.COMPLETED_PROGRESS_THRESHOLD
import com.dollchestra.aperire.domain.library.ReadingSession
import com.dollchestra.aperire.domain.library.bookshelfTextBucketResolver
import com.dollchestra.aperire.domain.library.isAtChapterEnd
import com.dollchestra.aperire.domain.library.resolveBookDetailCarouselBooks
import com.dollchestra.aperire.domain.library.resolveBookshelfIndexLocale
import com.dollchestra.aperire.domain.library.resolveEffectiveEndChapterIndex
import com.dollchestra.aperire.domain.reader.AutoScrollMode
import com.dollchestra.aperire.domain.reader.AutoTurnStopMode
import com.dollchestra.aperire.domain.reader.BookSearchHighlight
import com.dollchestra.aperire.domain.reader.BookSearchMatch
import com.dollchestra.aperire.domain.reader.BookSearchNavigator
import com.dollchestra.aperire.domain.reader.BookSearchOptions
import com.dollchestra.aperire.domain.reader.BookSearchScope
import com.dollchestra.aperire.domain.reader.BookSearchState
import com.dollchestra.aperire.domain.reader.ChineseConversionMode
import com.dollchestra.aperire.domain.reader.DoubleTapAction
import com.dollchestra.aperire.domain.reader.PageMode
import com.dollchestra.aperire.domain.reader.ReaderDockAction
import com.dollchestra.aperire.domain.reader.ReaderPathMath
import com.dollchestra.aperire.domain.reader.ReaderSeekMath
import com.dollchestra.aperire.domain.reader.ReaderStatusBarMath
import com.dollchestra.aperire.domain.reader.ReaderTapAction
import com.dollchestra.aperire.domain.reader.ReadingAnchor
import com.dollchestra.aperire.domain.reader.ReadingJumpHistory
import com.dollchestra.aperire.domain.reader.ReadingSettings
import com.dollchestra.aperire.domain.reader.ReadingTimerSnapshot
import com.dollchestra.aperire.domain.reader.TtsPlaybackState
import com.dollchestra.aperire.ui.components.book.BOOK_COVER_VIRTUAL_URL
import com.dollchestra.aperire.ui.library.androidBookshelfTextBucketResolver
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    val bookId: Long,
    val initialChapterIndex: Int? = null,
    val initialAnchor: String? = null,
    private val repository: BookRepository,
    private val annotationRepository: AnnotationRepository,
    private val bookLibraryService: BookLibraryService,
    private val settingsStore: ReadingSettingsStore,
    private val bookshelfSettingsStore: BookshelfSettingsStore,
    private val backgroundJob: CompletableJob = SupervisorJob(),
    private val backgroundScope: CoroutineScope = CoroutineScope(backgroundJob + Dispatchers.IO),
    private val navigationWatchdogTimeoutMs: Long = NAVIGATION_WATCHDOG_TIMEOUT_MS,
    private val sessionPauseGraceMs: Long = SESSION_PAUSE_GRACE_MS,
    private val minSessionDurationMs: Long = MIN_READING_SESSION_DURATION_MS,
    private val sessionIdleTimeoutMs: Long = SESSION_IDLE_TIMEOUT_MS,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ensureBook: suspend (Long) -> Book? = bookLibraryService::ensureFreshBook,
    private val onReadingSessionFinished: (() -> Unit)? = null,
    private val ttsController: TtsPlaybackController? = null,
    private val coverSearchService: CoverSearchService? = null,
    val bookshelfCategoryKey: String? = null,
    private val categoryRepository: CategoryRepository? = null,
    private val textBucketResolverFactory: (BookshelfIndexLocale) -> BookshelfTextBucketResolver = ::bookshelfTextBucketResolver,
    val onlineExtensionId: String? = null,
    val onlineWorkId: String? = null,
    val onlineChapterId: String? = null,
    val onlineInitialTitle: String? = null,
    private val extensionRepository: ExtensionRepositoryManager? = null,
    private val extensionDownloadExecutor: ExtensionDownloadExecutor? = null,
    private val onlineChapterAssetLoader: OnlineChapterAssetLoader? = null,
    private val searchHistoryStore: ReaderSearchHistoryStore? = null,
) : ViewModel() {

    constructor(
        application: Application,
        bookId: Long,
        initialChapterIndex: Int? = null,
        initialAnchor: String? = null,
        bookshelfCategoryKey: String? = null,
        onlineExtensionId: String? = null,
        onlineWorkId: String? = null,
        onlineChapterId: String? = null,
        onlineInitialTitle: String? = null,
    ) : this(
        bookId = bookId,
        initialChapterIndex = initialChapterIndex,
        initialAnchor = initialAnchor,
        repository = AppDataRegistry.bookRepository(application),
        annotationRepository = AppDataRegistry.annotationRepository(application),
        bookLibraryService = AppDataRegistry.bookLibraryService(application),
        settingsStore = AppDataRegistry.readingSettingsStore(application),
        bookshelfSettingsStore = AppDataRegistry.bookshelfSettingsStore(application),
        onReadingSessionFinished = {
            AppDataRegistry.cloudAutoSyncManager(application).requestSyncAfterReading()
        },
        ttsController = AppDataRegistry.ttsPlaybackController(application),
        coverSearchService = AppDataRegistry.coverSearchService(application),
        bookshelfCategoryKey = bookshelfCategoryKey,
        categoryRepository = AppDataRegistry.categoryRepository(application),
        textBucketResolverFactory = ::androidBookshelfTextBucketResolver,
        onlineExtensionId = onlineExtensionId,
        onlineWorkId = onlineWorkId,
        onlineChapterId = onlineChapterId,
        onlineInitialTitle = onlineInitialTitle,
        extensionRepository = AppDataRegistry.extensionRepositoryManager(application),
        extensionDownloadExecutor = AppDataRegistry.extensionDownloadExecutor(application),
        onlineChapterAssetLoader = AppDataRegistry.onlineChapterAssetLoader(application),
        searchHistoryStore = AppDataRegistry.readerSearchHistoryStore(application),
    )

    companion object {
        private const val TAG = "ReaderViewModel"
        const val NAVIGATION_WATCHDOG_TIMEOUT_MS = 5000L
        const val ONLINE_NAVIGATION_WATCHDOG_TIMEOUT_MS = 20_000L
        const val SESSION_PAUSE_GRACE_MS = 500L
        const val MIN_READING_SESSION_DURATION_MS = 10_000L
        const val SESSION_IDLE_TIMEOUT_MS = 15L * 60_000L
        const val PROGRESS_PERSIST_INTERVAL_MS = 3000L
        const val PROGRESS_PERSIST_DEBOUNCE_MS = 300L
        const val FLOW_SUBSCRIPTION_TIMEOUT_MS = 5000L
        const val BOOKMARK_SNIPPET_LENGTH = 50
        const val SEARCH_DEBOUNCE_MS = 250L

        fun provideFactory(
            application: Application,
            bookId: Long,
            initialChapterIndex: Int? = null,
            initialAnchor: String? = null,
            bookshelfCategoryKey: String? = null,
            onlineExtensionId: String? = null,
            onlineWorkId: String? = null,
            onlineChapterId: String? = null,
            onlineInitialTitle: String? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ReaderViewModel(
                application = application,
                bookId = bookId,
                initialChapterIndex = initialChapterIndex,
                initialAnchor = initialAnchor,
                bookshelfCategoryKey = bookshelfCategoryKey,
                onlineExtensionId = onlineExtensionId,
                onlineWorkId = onlineWorkId,
                onlineChapterId = onlineChapterId,
                onlineInitialTitle = onlineInitialTitle,
            ) as T
        }
    }

    // region 1. Entry & State Contracts
    private val _activeBookId = MutableStateFlow(bookId)
    val activeBookId: Long
        get() = _activeBookId.value

    @Volatile
    private var activeBookResetEpoch: Long = if (bookId > 0L) repository.getProgressResetEpoch(bookId) else 0L

    @Volatile
    private var pendingExternalProgressReset: Boolean = false

    private fun isProgressInvalidatedByExternalReset(targetBookId: Long = activeBookId): Boolean =
        pendingExternalProgressReset ||
            (targetBookId > 0L && repository.getProgressResetEpoch(targetBookId) != activeBookResetEpoch)

    val settings: StateFlow<ReadingSettings> = settingsStore.settingsState

    val bookmarks: StateFlow<List<Bookmark>> = _activeBookId
        .flatMapLatest { id ->
            if (id <= 0L) flowOf(emptyList()) else annotationRepository.getBookmarks(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val nativeFootnotePatches: StateFlow<List<NativeFootnotePatch>> = _activeBookId
        .flatMapLatest { id ->
            if (id <= 0L) flowOf(emptyList()) else annotationRepository.observeNativeFootnotePatches(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = emptyList()
        )

    private val effectiveBookshelfSettings: StateFlow<BookshelfSettings> = bookshelfSettingsStore.settingsState
        .map { it.resolveForCategoryKey(bookshelfCategoryKey) }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = BookshelfSettings.DEFAULT
        )

    private val activeCategoryBookIdsFlow = BookshelfCategory.Custom.parseIdOrNull(bookshelfCategoryKey)
        ?.let { customCategoryId ->
            categoryRepository?.observeCategoryBookIdMap()
                ?.map<Map<Long, Set<Long>>, Set<Long>?> { it[customCategoryId].orEmpty() }
                ?.distinctUntilChanged()
        }
        ?: flowOf(null)

    private val _uiState: MutableStateFlow<ReaderUiState>
    val uiState: StateFlow<ReaderUiState>

    // 锚定进入阅读器时的初始 bookId 作为队列作用域基准；剥离高频进度流并在 Default 线程重排，避免翻页触发全书架排序。
    val adjacentBooksState: StateFlow<ReaderAdjacentBooksState> = combine(
        _activeBookId,
        repository.getAllBooks(),
        effectiveBookshelfSettings,
        activeCategoryBookIdsFlow
    ) { currentId, books, shelfSettings, categoryBookIds ->
        if (currentId <= 0L || _uiState.value.isEphemeralOnline) {
            return@combine ReaderAdjacentBooksState()
        }
        val anchorId = if (bookId > 0L) bookId else currentId
        val anchorBook = books.firstOrNull { it.id == anchorId }
            ?: _uiState.value.book?.takeIf { it.id == anchorId }
            ?: return@combine ReaderAdjacentBooksState()

        val indexLocale = resolveBookshelfIndexLocale()
        val resolved = resolveBookDetailCarouselBooks(
            anchorBook = anchorBook,
            allBooks = books,
            settings = shelfSettings,
            activeBookId = currentId,
            categoryBookIds = categoryBookIds,
            indexLocale = indexLocale,
            textBucketResolver = textBucketResolverFactory(indexLocale)
        )
        val currentIdx = resolved.indexOfFirst { it.id == currentId }
        ReaderAdjacentBooksState(
            books = resolved,
            currentIndex = currentIdx,
            prevBook = resolved.getOrNull(currentIdx - 1),
            nextBook = if (currentIdx >= 0) resolved.getOrNull(currentIdx + 1) else null
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = ReaderAdjacentBooksState()
        )

    val bookProgressMap: StateFlow<Map<Long, ReadingProgress>> = repository.getAllProgress()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = emptyMap()
        )

    private val _searchState = MutableStateFlow(BookSearchState())
    val searchState: StateFlow<BookSearchState> = _searchState.asStateFlow()

    val searchHighlight: StateFlow<BookSearchHighlight> = _searchState
        .map { it.toHighlightSpec() }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = BookSearchHighlight()
        )

    val isSearchInspecting: StateFlow<Boolean> = _searchState
        .map { it.isInspecting && it.hasQuery }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = false
        )

    val ttsState: StateFlow<TtsPlaybackState> =
        ttsController?.state ?: MutableStateFlow(TtsPlaybackState.IDLE)

    val ttsSleepTimerRemainingSec: StateFlow<Int> =
        ttsController?.sleepTimerRemainingSec ?: MutableStateFlow(0)

    private val _autoTurnState = MutableStateFlow(AutoTurnSessionState())
    val autoTurnState: StateFlow<AutoTurnSessionState> = _autoTurnState.asStateFlow()

    private val _autoTurnTimerRemainingSec = MutableStateFlow(0)
    val autoTurnTimerRemainingSec: StateFlow<Int> = _autoTurnTimerRemainingSec.asStateFlow()

    private var autoTurnTimerJob: Job? = null
    private var saveProgressJob: Job? = null
    private var searchJob: Job? = null
    private var searchStepJob: Job? = null
    private var chapterSearchLoadJob: Job? = null
    private var inFlightSearchChapters: Set<Int> = emptySet()
    private var searchGeneration: Long = 0L
    private var hasRecordedSearchOrigin: Boolean = false
    private var loadBookJob: Job? = null
    private var stageTwoJob: Job? = null
    private var lastPersistTime: Long = 0L
    private var watchdogJob: Job? = null
    private var jumpHistoryExpiryJob: Job? = null
    private var isJumpTrailMenuExpanded: Boolean = false
    private val currentEpoch = AtomicLong(1L)
    private val bookLoadEpoch = AtomicLong(0L)
    private val bookmarkMutex = Mutex()
    private val addToShelfMutex = Mutex()
    private var sessionState: ReadingSessionState = ReadingSessionState.Inactive
    private var sessionIdleJob: Job? = null
    private var isReaderForegroundActive: Boolean = false
    private var effectiveEndChapterIndex: Int = 0
    private var lastNavigationWasJump: Boolean = false
    private val readTracker = ContinuousReadingTracker()
    private val chapterPageCounts = HashMap<Int, Int>()
    private val paceTracker = ReaderStatusBarMath.ReadingPaceTracker()
    private var paceBookId: Long = -1L
    private var ephemeralDetailCache: RemoteWorkDetail? = null
    private var ephemeralTocCache: List<RemoteTocNode>? = null
    private val isEphemeralActive: Boolean
        get() = _uiState.value.isEphemeralOnline || activeBookId <= 0L

    private val _readingWordsPerMinute = MutableStateFlow(ReaderStatusBarMath.DEFAULT_MIXED_WORDS_PER_MINUTE)
    val readingWordsPerMinute: StateFlow<Float> = _readingWordsPerMinute.asStateFlow()

    private val _sessionTimerState = MutableStateFlow(SessionTimerState())
    val readingTimerSnapshot: StateFlow<ReadingTimerSnapshot> = combine(
        _sessionTimerState,
        repository.observeReadingSessions()
    ) { sessionTimer, sessions ->
        val now = clockMillis()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        ReadingTimerSnapshot(
            activeSessionStartedAtMs = sessionTimer.activeSessionStartedAtMs,
            pausedSessionDurationMs = sessionTimer.pausedSessionDurationMs,
            todayCompletedDurationMs = ReaderStatusBarMath.calculateTodayCompletedDurationMs(
                sessions = sessions,
                today = today,
                zone = zone
            ),
            todayEpochDay = today.toEpochDay()
        )
    }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(FLOW_SUBSCRIPTION_TIMEOUT_MS),
            initialValue = ReadingTimerSnapshot()
        )

    init {
        val isOnlineLaunch = bookId <= 0L && !onlineExtensionId.isNullOrBlank() && !onlineWorkId.isNullOrBlank()
        val peekedBook = if (!isOnlineLaunch && bookId > 0L) repository.peekBook(bookId) else null
        val peekedChapters = if (!isOnlineLaunch && bookId > 0L) repository.peekChapters(bookId) else null
        val peekedProgress = if (!isOnlineLaunch && bookId > 0L) repository.peekProgress(bookId) else null
        val initialLoadGen = bookLoadEpoch.incrementAndGet()

        val initialSeeded: SeededReadySnapshot?
        val initialState = if (peekedBook != null && !peekedChapters.isNullOrEmpty()) {
            val state = buildStageOneReadyState(
                book = peekedBook,
                chapters = peekedChapters,
                progress = peekedProgress,
                landing = BookSwitchLanding.Resume,
                explicitInitialChapterIndex = initialChapterIndex,
                explicitInitialAnchor = initialAnchor
            )
            initialSeeded = SeededReadySnapshot(peekedBook, peekedChapters.size, peekedProgress)
            state
        } else {
            initialSeeded = null
            val parsedKey = peekedBook?.parseOnlineExtensionKey()
            ReaderUiState(
                book = peekedBook,
                navigationPhase = ReaderNavigationPhase.Idle(initialChapterIndex ?: 0),
                isEphemeralOnline = isOnlineLaunch,
                onlineExtensionId = onlineExtensionId ?: parsedKey?.first,
                onlineWorkId = onlineWorkId ?: parsedKey?.second,
            )
        }
        _uiState = MutableStateFlow(initialState)
        uiState = _uiState.asStateFlow()

        if (initialSeeded != null) {
            syncPaceBaselineIfNeeded(peekedBook, initialState.currentProgressPercent)
            (initialState.navigationPhase as? ReaderNavigationPhase.Seeking)?.let {
                startNavigationWatchdog(it.epoch)
            }
            beginReadingSessionIfReady()
            launchStageTwoMetadataEnrichment(peekedBook!!, peekedChapters!!, initialLoadGen)
        }

        viewModelScope.launch {
            repository.progressResetEvents.collect { resetBookId ->
                if (resetBookId > 0L && resetBookId == activeBookId) {
                    saveProgressJob?.cancel()
                    saveProgressJob = null
                    pendingExternalProgressReset = true
                }
            }
        }
        viewModelScope.launch {
            var lastLayoutSignature: Int? = null
            settingsStore.settingsFlow.collect { readingSettings ->
                val currentSig = readingSettings.computeLayoutSignature()
                if (lastLayoutSignature != null && lastLayoutSignature != currentSig) {
                    chapterPageCounts.clear()
                }
                lastLayoutSignature = currentSig
            }
        }
        if (ttsController != null) {
            viewModelScope.launch {
                ttsController.state
                    .map { it.isPlaying }
                    .distinctUntilChanged()
                    .collect { playing ->
                        if (playing) {
                            settleVisualSessionForTtsHandoff()
                        } else if (isReaderForegroundActive && !isEphemeralActive) {
                            resumeReadingSession()
                        }
                    }
            }
        }
        if (isOnlineLaunch) {
            loadOnlineEntry(
                extensionId = onlineExtensionId,
                workId = onlineWorkId,
                targetChapterId = onlineChapterId,
                explicitInitialChapterIndex = initialChapterIndex,
                loadGen = initialLoadGen,
            )
        } else {
            loadBook(
                targetBookId = bookId,
                landing = BookSwitchLanding.Resume,
                explicitInitialChapterIndex = initialChapterIndex,
                explicitInitialAnchor = initialAnchor,
                initialSeededSnapshot = initialSeeded,
                loadGen = initialLoadGen
            )
        }
    }
    // endregion

    // region 2. Public Actions & Interactions
    fun resumeReadingSession() {
        if (isEphemeralActive) return
        isReaderForegroundActive = true
        if (isProgressInvalidatedByExternalReset()) {
            val currentBookId = activeBookId
            activeBookResetEpoch = repository.getProgressResetEpoch(currentBookId)
            pendingExternalProgressReset = false
            readTracker.restore(
                chapterIndex = 0,
                charOffset = 0,
                chapterProgress = 0f,
                progressPercent = 0f,
                completedAt = null,
            )
            if (_uiState.value.chapters.isNotEmpty()) {
                switchChapter(
                    chapterIndex = 0,
                    targetCharOffset = 0,
                    targetChapterProgress = 0f,
                    isJump = true,
                    recordHistory = false,
                )
            }
        }
        if (ttsState.value.isPlaying) return
        val now = clockMillis()
        when (val current = sessionState) {
            ReadingSessionState.Inactive,
            ReadingSessionState.IdleSettled -> {
                val state = _uiState.value
                if (state.contentState == BookContentState.Ready && state.chapters.isNotEmpty()) {
                    sessionState = createActiveSession(now = now, chapterIndex = state.currentChapterIndex)
                    scheduleSessionIdleWatchdog(now)
                    syncSessionTimerState(now)
                    paceTracker.resetAnchor(now, state.currentProgressPercent)
                } else if (state.contentState is BookContentState.Loading) {
                    sessionState = ReadingSessionState.PendingStart
                    syncSessionTimerState(now)
                }
            }
            ReadingSessionState.PendingStart,
            is ReadingSessionState.Active -> Unit
            is ReadingSessionState.GracePaused -> {
                current.commitJob.cancel()
                sessionState = ReadingSessionState.Active(
                    snapshot = current.snapshot,
                    continuousWindowStartedAt = current.continuousWindowStartedAt ?: now,
                    lastActivityAt = now
                )
                scheduleSessionIdleWatchdog(now)
                syncSessionTimerState(now)
                paceTracker.resetAnchor(now, _uiState.value.currentProgressPercent)
            }
        }
    }

    fun pauseReadingSession() {
        if (isEphemeralActive) return
        isReaderForegroundActive = false
        val pauseNow = clockMillis()
        if (!isProgressInvalidatedByExternalReset()) {
            tryCommitCurrentPositionOnSettle(pauseNow)?.let { progress ->
                saveProgressJob?.cancel()
                saveProgressJob = null
                lastPersistTime = pauseNow
                launchBackgroundIo("Failed to persist settled reading progress") {
                    repository.saveProgress(progress, force = true)
                }
            }
        }
        when (val current = sessionState) {
            ReadingSessionState.Inactive,
            is ReadingSessionState.GracePaused -> Unit
            ReadingSessionState.PendingStart,
            ReadingSessionState.IdleSettled -> {
                cancelSessionIdleWatchdog()
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(pauseNow)
            }
            is ReadingSessionState.Active -> {
                cancelSessionIdleWatchdog()
                lateinit var commitJob: Job
                commitJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
                    delay(sessionPauseGraceMs)
                    val paused = sessionState as? ReadingSessionState.GracePaused ?: return@launch
                    if (paused.commitJob !== commitJob) return@launch
                    val now = clockMillis()
                    val endedAt = resolveSessionEndTime(paused.lastActivityAt, now)
                    sessionState = ReadingSessionState.Inactive
                    syncSessionTimerState(now)
                    val session = buildReadingSessionOrNull(paused.snapshot, endedAt = endedAt) ?: return@launch
                    launchBackgroundIo("Failed to record reading session") {
                        repository.recordReadingSession(session)
                    }
                }
                sessionState = ReadingSessionState.GracePaused(
                    snapshot = current.snapshot,
                    continuousWindowStartedAt = current.continuousWindowStartedAt,
                    lastActivityAt = current.lastActivityAt,
                    commitJob = commitJob
                )
                syncSessionTimerState(pauseNow)
                paceTracker.resetAnchor()
                commitJob.start()
            }
        }
    }

    fun switchToPrevBook(): Boolean {
        val target = adjacentBooksState.value.prevBook ?: return false
        switchToBook(target.id, BookSwitchLanding.End)
        return true
    }

    fun switchToNextBook(): Boolean {
        val target = adjacentBooksState.value.nextBook ?: return false
        switchToBook(target.id, BookSwitchLanding.Start)
        return true
    }

    fun selectRelatedBook(targetBookId: Long) {
        switchToBook(targetBookId, BookSwitchLanding.Resume)
    }

    fun switchToBook(
        targetBookId: Long,
        landing: BookSwitchLanding = BookSwitchLanding.Resume
    ) {
        val previousBookId = activeBookId
        if (targetBookId == previousBookId) return

        val wasSessionTracking = sessionState !is ReadingSessionState.Inactive
        tryCommitCurrentPositionOnSettle()
        val settledSession = settleReadingSessionOnClear(previousBookId)
        val pendingProgress = currentReadingProgress(previousBookId)

        cancelTransientJobs(includeLoadAndSearch = true)
        stopAutoTurn(resetStopMode = true)
        resetSearchStateForBookSwitch()
        persistOutgoingState(pendingProgress, settledSession)

        chapterPageCounts.clear()
        isJumpTrailMenuExpanded = false
        lastPersistTime = 0L
        currentEpoch.incrementAndGet()
        val loadGen = bookLoadEpoch.incrementAndGet()

        _activeBookId.value = targetBookId
        if (wasSessionTracking) {
            sessionState = ReadingSessionState.PendingStart
            syncSessionTimerState()
        }

        val peekedBook = repository.peekBook(targetBookId)
            ?: adjacentBooksState.value.books.firstOrNull { it.id == targetBookId }
        val peekedChapters = repository.peekChapters(targetBookId)
        val peekedProgress = repository.peekProgress(targetBookId)
            ?: bookProgressMap.value[targetBookId]

        val seededSnapshot = if (peekedBook != null && !peekedChapters.isNullOrEmpty()) {
            applyStageOneReady(
                book = peekedBook,
                chapters = peekedChapters,
                progress = peekedProgress,
                landing = landing,
                explicitInitialChapterIndex = null,
                loadGen = loadGen
            )
            SeededReadySnapshot(peekedBook, peekedChapters.size, peekedProgress)
        } else {
            _uiState.value = ReaderUiState(
                book = peekedBook,
                contentState = BookContentState.Loading
            )
            null
        }

        loadBook(
            targetBookId = targetBookId,
            landing = landing,
            explicitInitialChapterIndex = null,
            initialSeededSnapshot = seededSnapshot,
            loadGen = loadGen
        )
    }

    fun switchChapterToLastPage(chapterIndex: Int) {
        val isCover = _uiState.value.isChapterCover(chapterIndex)
        switchChapter(
            chapterIndex = chapterIndex,
            targetCharOffset = if (isCover) 0 else Int.MAX_VALUE,
            targetChapterProgress = if (isCover) 0f else 1.0f,
            isJump = false
        )
    }

    fun switchChapter(
        chapterIndex: Int,
        targetCharOffset: Int = 0,
        targetChapterProgress: Float = 0f,
        targetImagePath: String? = null,
        targetAnchor: String? = null,
        isJump: Boolean = true,
        recordHistory: Boolean = isJump
    ) {
        val state = _uiState.value
        val total = state.chapters.size
        require(chapterIndex in 0 until total) { "Chapter index $chapterIndex out of bounds [0, $total)" }

        val normalizedTargetAnchor = targetAnchor?.trim()?.takeIf { it.isNotEmpty() }
        val isDistinctAnchorJump = normalizedTargetAnchor != null &&
            !normalizedTargetAnchor.equals(state.activeAnchorId, ignoreCase = true)
        val now = clockMillis()
        val updatedJumpHistory = resolveSwitchJumpHistory(
            state = state,
            chapterIndex = chapterIndex,
            targetCharOffset = targetCharOffset,
            targetChapterProgress = targetChapterProgress,
            isJump = isJump,
            recordHistory = recordHistory,
            isDistinctAnchorJump = isDistinctAnchorJump,
            now = now
        )
        if (isJump) {
            resetContinuousReading()
            paceTracker.resetAnchor(now, progressPercent = null)
        }
        lastNavigationWasJump = isJump

        watchdogJob?.cancel()
        watchdogJob = null

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = targetChapterProgress,
            chapterByteOffsets = state.chapterByteOffsets,
            totalBytes = state.totalBytes
        )

        val isToEnd = targetCharOffset == Int.MAX_VALUE
        val isCoverChapter = state.isChapterCover(chapterIndex)
        val (initialPage, knownTotalPages) = resolveInitialPageForChapter(
            chapterIndex = chapterIndex,
            targetChapterProgress = if (isCoverChapter) 0f else targetChapterProgress,
            isToEnd = isToEnd
        )

        if (isCoverChapter) {
            _uiState.update {
                it.copy(
                    currentChapterIndex = chapterIndex,
                    initialCharOffset = 0,
                    initialChapterProgress = 0f,
                    targetImagePath = null,
                    targetAnchor = null,
                    activeAnchorId = null,
                    currentProgressPercent = percent,
                    currentChapterProgress = 0f,
                    currentCharOffset = 0,
                    currentSnippet = "",
                    navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = chapterIndex),
                    currentPage = initialPage,
                    totalPages = knownTotalPages,
                    jumpHistory = updatedJumpHistory
                )
            }
            scheduleJumpHistoryExpiration()
            updateProgress(
                chapterIndex = chapterIndex,
                charOffset = 0,
                chapterProgress = 0f,
                currentPage = initialPage,
                totalPages = knownTotalPages,
                immediate = true
            )
            return
        }

        val epoch = currentEpoch.incrementAndGet()
        val confirmedChapter = state.navigationPhase.confirmedChapterIndex
        val nextLoadStatus = if (state.isOnlineStreaming) {
            ReaderChapterLoadStatus.Loading(chapterIndex)
        } else {
            ReaderChapterLoadStatus.Idle
        }
        _uiState.update {
            it.copy(
                initialCharOffset = targetCharOffset,
                initialChapterProgress = targetChapterProgress,
                targetImagePath = targetImagePath,
                targetAnchor = normalizedTargetAnchor,
                activeAnchorId = normalizedTargetAnchor,
                currentProgressPercent = if (normalizedTargetAnchor != null) it.currentProgressPercent else percent,
                currentChapterProgress = if (normalizedTargetAnchor != null) it.currentChapterProgress else targetChapterProgress,
                currentCharOffset = when {
                    normalizedTargetAnchor != null -> it.currentCharOffset
                    isToEnd -> 0
                    else -> targetCharOffset
                },
                currentSnippet = if (chapterIndex != state.currentChapterIndex) "" else state.currentSnippet,
                navigationPhase = ReaderNavigationPhase.Seeking(
                    confirmedChapterIndex = confirmedChapter,
                    targetChapterIndex = chapterIndex,
                    epoch = epoch,
                    isResync = false
                ),
                currentPage = if (normalizedTargetAnchor != null) it.currentPage else initialPage,
                totalPages = knownTotalPages,
                jumpHistory = updatedJumpHistory,
                chapterLoadStatus = nextLoadStatus
            )
        }
        scheduleJumpHistoryExpiration()
        startNavigationWatchdog(epoch)

        if (!isToEnd && normalizedTargetAnchor == null) {
            updateProgress(
                chapterIndex = chapterIndex,
                charOffset = targetCharOffset,
                chapterProgress = targetChapterProgress,
                currentPage = initialPage,
                totalPages = knownTotalPages,
                immediate = true,
                epoch = epoch
            )
        }
    }

    private fun resolveSwitchJumpHistory(
        state: ReaderUiState,
        chapterIndex: Int,
        targetCharOffset: Int,
        targetChapterProgress: Float,
        isJump: Boolean,
        recordHistory: Boolean,
        isDistinctAnchorJump: Boolean,
        now: Long
    ): List<ReadingAnchor> {
        if (!(isJump && recordHistory && state.contentState == BookContentState.Ready)) {
            return ReadingJumpHistory.pruneExpired(state.jumpHistory, now)
        }
        val currentAnchor = buildCurrentAnchor(state, now)
        val destinationAnchor = ReadingAnchor(
            chapterIndex = chapterIndex,
            chapterTitle = state.chapters.getOrNull(chapterIndex)?.title.orEmpty(),
            charOffset = if (targetCharOffset == Int.MAX_VALUE) 0 else targetCharOffset,
            chapterProgress = targetChapterProgress,
            progressPercent = state.currentProgressPercent
        )
        return if (!isDistinctAnchorJump && ReadingJumpHistory.isEquivalentLocation(currentAnchor, destinationAnchor)) {
            ReadingJumpHistory.pruneExpired(state.jumpHistory, now)
        } else {
            ReadingJumpHistory.record(state.jumpHistory, currentAnchor, now)
        }
    }

    fun jumpToTrailAnchor(index: Int): ReadingAnchor? {
        val state = _uiState.value
        val now = clockMillis()
        val currentAnchor = if (state.contentState == BookContentState.Ready) {
            buildCurrentAnchor(state, now)
        } else {
            null
        }
        val (anchor, remaining) = ReadingJumpHistory.select(
            history = state.jumpHistory,
            targetIndex = index,
            currentAnchor = currentAnchor,
            nowMs = now
        )
        if (anchor == null || anchor.chapterIndex !in state.chapters.indices) {
            if (remaining != state.jumpHistory) {
                _uiState.update { it.copy(jumpHistory = remaining) }
                scheduleJumpHistoryExpiration()
            }
            return null
        }
        _uiState.update { it.copy(jumpHistory = remaining) }
        switchChapter(
            chapterIndex = anchor.chapterIndex,
            targetCharOffset = anchor.charOffset,
            targetChapterProgress = anchor.chapterProgress,
            isJump = true,
            recordHistory = false
        )
        return anchor
    }

    fun jumpBack(): ReadingAnchor? = jumpToTrailAnchor(0)

    fun setJumpTrailMenuExpanded(expanded: Boolean) {
        if (isJumpTrailMenuExpanded == expanded) return
        isJumpTrailMenuExpanded = expanded
        if (expanded) {
            jumpHistoryExpiryJob?.cancel()
            jumpHistoryExpiryJob = null
        } else {
            pruneExpiredJumpHistory()
        }
    }

    fun pruneExpiredJumpHistory() {
        val now = clockMillis()
        val current = _uiState.value.jumpHistory
        val pruned = ReadingJumpHistory.pruneExpired(current, now)
        if (pruned != current) {
            _uiState.update { it.copy(jumpHistory = pruned) }
        }
        scheduleJumpHistoryExpiration()
    }

    fun recordInChapterJumpOrigin() {
        val state = _uiState.value
        if (state.chapters.isEmpty()) return
        val now = clockMillis()
        val updated = ReadingJumpHistory.record(state.jumpHistory, buildCurrentAnchor(state, now), now)
        if (updated != state.jumpHistory) {
            _uiState.update { it.copy(jumpHistory = updated) }
            scheduleJumpHistoryExpiration()
        }
    }

    fun seekToGlobalProgress(percent: Float) {
        val state = _uiState.value
        val target = ReaderSeekMath.seekToGlobalProgress(
            percent = percent,
            totalBytes = state.totalBytes,
            chapterByteOffsets = state.chapterByteOffsets,
            chaptersCount = state.chapters.size
        ) ?: return
        switchChapter(target.chapterIndex, targetChapterProgress = target.chapterProgress)
    }

    suspend fun toggleBookmark(charOffset: Int): Boolean = bookmarkMutex.withLock {
        if (isEphemeralActive) {
            val promotedId = addCurrentOnlineBookToShelf().getOrNull() ?: return@withLock false
            if (promotedId <= 0L) return@withLock false
        }
        val currentBookId = activeBookId
        if (currentBookId <= 0L) return@withLock false
        val chapterIndex = _uiState.value.currentChapterIndex
        val existingBookmarks = annotationRepository.getBookmarks(currentBookId).first()
        val found = existingBookmarks.find { it.matchesPlainBookmarkOffset(chapterIndex, charOffset) }
        if (found != null) {
            annotationRepository.deleteBookmark(found.id)
            false
        } else {
            val chapterTitle = _uiState.value.chapters.getOrNull(chapterIndex)?.title ?: "Chapter ${chapterIndex + 1}"
            val snippet = repository.getChapterSnippet(currentBookId, chapterIndex, BOOKMARK_SNIPPET_LENGTH)
                .ifBlank { chapterTitle }
            annotationRepository.addBookmark(
                Bookmark(
                    bookId = currentBookId,
                    chapterIndex = chapterIndex,
                    charOffset = charOffset,
                    chapterTitle = chapterTitle,
                    title = chapterTitle,
                    snippet = snippet
                )
            )
            true
        }
    }

    /**
     * 临时在线试读一键入架：复用当前 `bookUuid` 落盘元数据与目录并迁移临时缓存，保持阅读画面原地无感转正。
     */
    suspend fun addCurrentOnlineBookToShelf(): Result<Long> = addToShelfMutex.withLock {
        val state = _uiState.value
        val currentBook = state.book
        if (!state.isEphemeralOnline && activeBookId > 0L) {
            return@withLock Result.success(activeBookId)
        }
        val executor = extensionDownloadExecutor
            ?: return@withLock Result.failure(IllegalStateException("Extension executor unavailable"))
        val extId = state.onlineExtensionId ?: currentBook?.parseOnlineExtensionKey()?.first
            ?: return@withLock Result.failure(IllegalStateException("Missing extension id"))
        val workId = state.onlineWorkId ?: currentBook?.parseOnlineExtensionKey()?.second
            ?: return@withLock Result.failure(IllegalStateException("Missing work id"))

        _uiState.update { it.copy(isAddingToShelf = true) }
        return@withLock try {
            val newBookId = executor.addWorkToShelf(
                extensionId = extId,
                workId = workId,
                preloadedDetail = ephemeralDetailCache,
                preloadedToc = ephemeralTocCache,
                ephemeralUuidToMigrate = currentBook?.bookUuid,
            )
            val persistedBook = repository.getBook(newBookId)
            val persistedChapters = repository.getChapters(newBookId)
            val latestState = _uiState.value
            val resolvedChapterIdx = latestState.currentChapterIndex
                .coerceIn(0, (persistedChapters.size - 1).coerceAtLeast(0))
            val now = clockMillis()
            val initialProgress = ReadingProgress(
                bookId = newBookId,
                resumeChapterIndex = resolvedChapterIdx,
                resumeCharOffset = latestState.currentCharOffset,
                resumeChapterProgress = latestState.currentChapterProgress,
                resumeProgressPercent = latestState.currentProgressPercent,
                readChapterIndex = resolvedChapterIdx,
                readCharOffset = latestState.currentCharOffset,
                readChapterProgress = latestState.currentChapterProgress,
                readProgressPercent = latestState.currentProgressPercent,
                updatedAt = now,
            )
            repository.saveProgress(initialProgress, force = true)
            repository.updateLastRead(newBookId, now)

            _activeBookId.value = newBookId
            _uiState.update { current ->
                current.copy(
                    book = persistedBook ?: current.book?.copy(id = newBookId),
                    chapters = persistedChapters.ifEmpty { current.chapters },
                    isEphemeralOnline = false,
                    isAddingToShelf = false,
                )
            }
            resumeReadingSession()
            Result.success(newBookId)
        } catch (ce: CancellationException) {
            _uiState.update { it.copy(isAddingToShelf = false) }
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to add online book $extId/$workId to shelf", t)
            _uiState.update { it.copy(isAddingToShelf = false) }
            Result.failure(t)
        }
    }

    fun retryCurrentChapter() {
        val state = _uiState.value
        if (state.contentState is BookContentState.Error) {
            val extId = state.onlineExtensionId ?: onlineExtensionId
            val workId = state.onlineWorkId ?: onlineWorkId
            val loadGen = bookLoadEpoch.incrementAndGet()
            if (activeBookId <= 0L && !extId.isNullOrBlank() && !workId.isNullOrBlank()) {
                loadOnlineEntry(
                    extensionId = extId,
                    workId = workId,
                    targetChapterId = onlineChapterId,
                    explicitInitialChapterIndex = initialChapterIndex,
                    loadGen = loadGen,
                )
            } else if (activeBookId > 0L) {
                loadBook(
                    targetBookId = activeBookId,
                    landing = BookSwitchLanding.Resume,
                    explicitInitialChapterIndex = initialChapterIndex,
                    initialSeededSnapshot = null,
                    loadGen = loadGen,
                )
            }
            return
        }

        val failedIndex = (state.chapterLoadStatus as? ReaderChapterLoadStatus.Error)?.chapterIndex
            ?: state.currentChapterIndex
        if (failedIndex in state.chapters.indices) {
            switchChapter(
                chapterIndex = failedIndex,
                targetCharOffset = state.initialCharOffset,
                targetChapterProgress = state.initialChapterProgress,
                isJump = false,
                recordHistory = false,
            )
        }
    }

    fun onResumeAfterPotentialLogin() {
        val state = _uiState.value
        val authBlockedChapter =
            (state.chapterLoadStatus as? ReaderChapterLoadStatus.Error)?.kind == ReaderOnlineErrorKind.AUTH_REQUIRED
        val authBlockedContent =
            ((state.contentState as? BookContentState.Error)?.reason as? BookContentErrorReason.LoadFailed)
                ?.onlineErrorKind == ReaderOnlineErrorKind.AUTH_REQUIRED
        if (authBlockedChapter || authBlockedContent) {
            retryCurrentChapter()
        }
    }

    fun toggleBookmarkAtCurrentOffset() {
        val offset = _uiState.value.currentCharOffset
        viewModelScope.launch { toggleBookmark(offset) }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch { annotationRepository.deleteBookmark(bookmarkId) }
    }

    fun deleteBookmarkByUuid(bookmarkUuid: String) {
        if (bookmarkUuid.isBlank()) return
        viewModelScope.launch { annotationRepository.deleteBookmarkByUuid(bookmarkUuid) }
    }

    fun togglePinBookmark(bookmark: Bookmark) {
        if (bookmark.bookmarkUuid.isBlank()) return
        viewModelScope.launch {
            annotationRepository.setBookmarkPinned(bookmark.bookmarkUuid, !bookmark.isPinned)
        }
    }

    fun jumpToBookmark(bookmark: Bookmark) {
        switchChapter(chapterIndex = bookmark.chapterIndex, targetCharOffset = bookmark.charOffset, isJump = true)
    }

    fun saveBookmarkNote(
        content: String,
        title: String = "",
        pinned: Boolean = false,
        existingBookmark: Bookmark? = null,
    ) {
        val trimmedContent = content.trim()
        val trimmedTitle = title.trim()
        if (existingBookmark == null && trimmedContent.isEmpty()) return
        viewModelScope.launch {
            if (existingBookmark != null) {
                val now = clockMillis()
                val nextPinnedAt = if (pinned) existingBookmark.pinnedAt ?: now else null
                val fallbackTitle = existingBookmark.chapterTitle.orEmpty()
                annotationRepository.saveBookmark(
                    existingBookmark.copy(
                        title = trimmedTitle.ifBlank { fallbackTitle },
                        content = trimmedContent,
                        pinnedAt = nextPinnedAt,
                    )
                )
                return@launch
            }
            if (isEphemeralActive) {
                val promotedId = addCurrentOnlineBookToShelf().getOrNull() ?: return@launch
                if (promotedId <= 0L) return@launch
            }
            val currentBookId = _activeBookId.value
            val state = _uiState.value
            val chapterIndex = state.currentChapterIndex
            if (currentBookId <= 0L || chapterIndex < 0) return@launch
            val chapterTitle = state.chapters.getOrNull(chapterIndex)?.title ?: "Chapter ${chapterIndex + 1}"
            val snippet = repository.getChapterSnippet(currentBookId, chapterIndex, BOOKMARK_SNIPPET_LENGTH)
                .ifBlank { chapterTitle }
            val now = clockMillis()
            annotationRepository.saveBookmark(
                Bookmark(
                    bookId = currentBookId,
                    chapterIndex = chapterIndex,
                    charOffset = state.currentCharOffset,
                    chapterTitle = chapterTitle,
                    title = trimmedTitle.ifBlank { chapterTitle },
                    snippet = snippet,
                    content = trimmedContent,
                    pinnedAt = if (pinned) now else null,
                )
            )
        }
    }

    fun saveCustomFootnote(
        quote: String,
        content: String,
        startCharOffset: Int?,
        endCharOffset: Int?,
        textPrefix: String = "",
        textSuffix: String = "",
        isCrossBlock: Boolean = false,
        pinned: Boolean = false,
        existingUuid: String = "",
        chapterIndex: Int = _uiState.value.currentChapterIndex,
    ) {
        val trimmedContent = content.trim()
        val trimmedQuote = quote.trim()
        if (chapterIndex < 0 || trimmedContent.isEmpty() || trimmedQuote.isEmpty()) return
        viewModelScope.launch {
            if (isEphemeralActive) {
                val promotedId = addCurrentOnlineBookToShelf().getOrNull() ?: return@launch
                if (promotedId <= 0L) return@launch
            }
            val currentBookId = _activeBookId.value
            if (currentBookId <= 0L) return@launch
            val existing = existingUuid.takeIf { it.isNotBlank() }?.let { uuid ->
                bookmarks.value.firstOrNull { it.bookmarkUuid == uuid }
            }
            val chapterTitle = _uiState.value.chapters.getOrNull(chapterIndex)?.title
                ?: existing?.chapterTitle
                ?: "Chapter ${chapterIndex + 1}"
            val now = clockMillis()
            val resolvedPinnedAt = if (pinned) existing?.pinnedAt ?: now else null
            annotationRepository.saveBookmark(
                Bookmark(
                    id = existing?.id ?: 0L,
                    bookmarkUuid = existingUuid,
                    bookId = currentBookId,
                    chapterIndex = chapterIndex,
                    charOffset = startCharOffset ?: existing?.charOffset ?: _uiState.value.currentCharOffset,
                    endCharOffset = endCharOffset ?: existing?.endCharOffset,
                    chapterTitle = chapterTitle,
                    title = existing?.title?.ifBlank { chapterTitle } ?: chapterTitle,
                    snippet = existing?.snippet.orEmpty(),
                    quote = trimmedQuote,
                    textPrefix = textPrefix,
                    textSuffix = textSuffix,
                    isCrossBlock = isCrossBlock,
                    content = trimmedContent,
                    pinnedAt = resolvedPinnedAt,
                )
            )
        }
    }

    fun overrideNativeFootnote(
        nativeKey: String,
        content: String,
        nativeAnchorId: String? = null,
        existingUuid: String = "",
        chapterIndex: Int = _uiState.value.currentChapterIndex,
    ) {
        val currentBookId = _activeBookId.value
        val trimmedContent = content.trim()
        val hasValidTarget = currentBookId > 0L && chapterIndex >= 0
        if (!hasValidTarget || nativeKey.isBlank() || trimmedContent.isEmpty()) return
        viewModelScope.launch {
            annotationRepository.saveNativeFootnotePatch(
                NativeFootnotePatch(
                    patchUuid = existingUuid,
                    bookId = currentBookId,
                    chapterIndex = chapterIndex,
                    nativeKey = nativeKey,
                    nativeAnchorId = nativeAnchorId,
                    op = NativeFootnotePatchOp.OVERRIDE,
                    content = trimmedContent,
                )
            )
        }
    }

    fun hideNativeFootnote(
        nativeKey: String,
        nativeAnchorId: String? = null,
        chapterIndex: Int = _uiState.value.currentChapterIndex,
    ) {
        val currentBookId = _activeBookId.value
        if (currentBookId <= 0L || chapterIndex < 0 || nativeKey.isBlank()) return
        viewModelScope.launch {
            annotationRepository.saveNativeFootnotePatch(
                NativeFootnotePatch(
                    bookId = currentBookId,
                    chapterIndex = chapterIndex,
                    nativeKey = nativeKey,
                    nativeAnchorId = nativeAnchorId,
                    op = NativeFootnotePatchOp.DELETE,
                    content = "",
                )
            )
        }
    }

    fun restoreNativeFootnote(chapterIndex: Int, nativeKey: String) {
        val currentBookId = _activeBookId.value
        if (currentBookId <= 0L || chapterIndex < 0 || nativeKey.isBlank()) return
        viewModelScope.launch {
            annotationRepository.restoreNativeFootnote(currentBookId, chapterIndex, nativeKey)
        }
    }

    fun buildNotesMarkdown(labels: BookNotesMarkdownLabels): String {
        val state = _uiState.value
        val book = state.book
        val titleMap = state.chapters.associate { it.index to it.title }
        return BookNotesMarkdownFormatter.format(
            bookTitle = book?.title.orEmpty(),
            author = book?.author,
            bookmarks = bookmarks.value,
            chapterTitleLookup = titleMap,
            labels = labels,
        )
    }

    fun setAutoTurnRunning(running: Boolean) {
        if (!running) {
            autoTurnTimerJob?.cancel()
            autoTurnTimerJob = null
            _autoTurnState.update { it.copy(isRunning = false) }
            return
        }
        val stopMode = _autoTurnState.value.stopMode
        if (stopMode.timerMinutes > 0 && _autoTurnTimerRemainingSec.value <= 0) {
            _autoTurnTimerRemainingSec.value = stopMode.timerMinutes * 60
        }
        _autoTurnState.update { it.copy(isRunning = true) }
        if (stopMode.timerMinutes > 0) {
            restartAutoTurnTimerJob()
        }
    }

    fun stopAutoTurn(resetStopMode: Boolean = false) {
        autoTurnTimerJob?.cancel()
        autoTurnTimerJob = null
        val nextMode = if (resetStopMode) AutoTurnStopMode.Off else _autoTurnState.value.stopMode
        _autoTurnTimerRemainingSec.value = nextMode.timerMinutes * 60
        _autoTurnState.value = AutoTurnSessionState(isRunning = false, stopMode = nextMode)
    }

    fun toggleAutoTurn() = setAutoTurnRunning(!_autoTurnState.value.isRunning)

    fun selectAutoTurnStopMode(mode: AutoTurnStopMode) {
        autoTurnTimerJob?.cancel()
        autoTurnTimerJob = null
        _autoTurnTimerRemainingSec.value = mode.timerMinutes * 60
        _autoTurnState.update { it.copy(stopMode = mode) }
        if (_autoTurnState.value.isRunning && mode.timerMinutes > 0) {
            restartAutoTurnTimerJob()
        }
    }

    private fun restartAutoTurnTimerJob() {
        autoTurnTimerJob?.cancel()
        autoTurnTimerJob = viewModelScope.launch {
            while (_autoTurnTimerRemainingSec.value > 0 && _autoTurnState.value.isRunning) {
                delay(1_000L)
                val next = (_autoTurnTimerRemainingSec.value - 1).coerceAtLeast(0)
                _autoTurnTimerRemainingSec.value = next
                if (next <= 0) {
                    stopAutoTurn(resetStopMode = true)
                    break
                }
            }
        }
    }

    fun adjustAutoTurnSpeedByStep(faster: Boolean) {
        val current = settings.value
        if (current.usesContinuousAutoScroll) {
            val step = ReadingSettings.AUTO_SCROLL_LINES_PER_SEC_STEP
            val raw = current.autoScrollLinesPerSec + if (faster) step else -step
            updateAutoScrollLinesPerSec((raw * 10f).roundToInt() / 10f)
        } else {
            updateAutoTurnIntervalSeconds(current.autoTurnIntervalSeconds + if (faster) -1 else 1)
        }
    }

    fun updateAutoTurnIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(
            ReadingSettings.MIN_AUTO_TURN_INTERVAL_SECONDS,
            ReadingSettings.MAX_AUTO_TURN_INTERVAL_SECONDS
        )
        viewModelScope.launch { settingsStore.updateAutoTurnIntervalSeconds(clamped) }
    }

    fun updateAutoScrollMode(mode: AutoScrollMode) {
        viewModelScope.launch { settingsStore.updateAutoScrollMode(mode) }
    }

    fun updateAutoScrollLinesPerSec(linesPerSec: Float) {
        val snapped = (linesPerSec * 10f).roundToInt() / 10f
        val clamped = snapped.coerceIn(
            ReadingSettings.MIN_AUTO_SCROLL_LINES_PER_SEC,
            ReadingSettings.MAX_AUTO_SCROLL_LINES_PER_SEC
        )
        viewModelScope.launch { settingsStore.updateAutoScrollLinesPerSec(clamped) }
    }

    fun updateAutoTurnKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoTurnKeepScreenOn(enabled) }
    }

    fun updateAutoTurnShowProgress(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoTurnShowProgress(enabled) }
    }

    fun updateAutoTurnVolumeKeySpeed(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoTurnVolumeKeySpeed(enabled) }
    }

    fun updateAutoTurnHoldToPause(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoTurnHoldToPause(enabled) }
    }

    fun cycleThemeMode() {
        viewModelScope.launch { settingsStore.updateThemeMode(settings.value.themeMode.next()) }
    }

    fun selectTheme(themeId: String) {
        viewModelScope.launch { settingsStore.updateSelectedThemeId(themeId) }
    }

    fun updateFontSizeSp(fontSizeSp: Float) {
        val current = settings.value
        val clamped = fontSizeSp.coerceIn(ReadingSettings.MIN_FONT_SIZE_SP, ReadingSettings.MAX_FONT_SIZE_SP)
        viewModelScope.launch {
            settingsStore.updateTypographySliderSettings(
                fontSizeSp = clamped,
                fontWeight = current.fontWeight,
                lineHeightMultiplier = current.lineHeightMultiplier,
                paragraphSpacingDp = current.paragraphSpacingDp,
                letterSpacingSp = current.letterSpacingSp,
                wordSpacingSp = current.wordSpacingSp,
                indentChars = current.indentChars,
            )
        }
    }

    fun cycleQuickFontPreset() {
        val nextPreset = if (settings.value.fontPreset == "serif") "system" else "serif"
        viewModelScope.launch { settingsStore.updateFontPreset(nextPreset) }
    }

    fun updateDockActionOrder(order: List<ReaderDockAction>) {
        viewModelScope.launch { settingsStore.updateDockActionOrder(order) }
    }

    fun updateBrightness(followSystem: Boolean, brightness: Float) {
        viewModelScope.launch { settingsStore.updateBrightness(followSystem, brightness) }
    }

    fun updateEyeCareWarmth(warmth: Float) {
        viewModelScope.launch { settingsStore.updateEyeCareWarmth(warmth) }
    }

    fun cycleScreenOrientation(
        isCurrentlyLandscape: Boolean,
        isSystemAutoRotateEnabled: Boolean
    ) {
        viewModelScope.launch {
            settingsStore.updateScreenOrientation(
                settings.value.screenOrientation.next(
                    isCurrentlyLandscape = isCurrentlyLandscape,
                    isSystemAutoRotateEnabled = isSystemAutoRotateEnabled
                )
            )
        }
    }

    fun cycleWritingMode() {
        viewModelScope.launch {
            settingsStore.updateWritingMode(settings.value.writingMode.next())
        }
    }

    fun cycleChineseConversion() {
        val nextMode = settings.value.chineseConversion.next()
        viewModelScope.launch {
            settingsStore.updateChineseConversion(nextMode)
        }
        val activeSearch = _searchState.value
        if (activeSearch.hasQuery) {
            executeSearch(
                query = activeSearch.query,
                options = activeSearch.options,
                immediate = true,
                conversionModeOverride = nextMode
            )
        }
    }

    fun togglePageMode() {
        viewModelScope.launch {
            val nextMode = if (settings.value.pageMode == PageMode.Paged) PageMode.Scroll else PageMode.Paged
            settingsStore.updatePageMode(nextMode)
        }
    }

    fun toggleBookStyle() {
        viewModelScope.launch {
            val current = settings.value
            val nextOverride = !current.overrideBookFont && !current.overrideBookLayout
            settingsStore.updateBookStyleOverride(overrideFont = nextOverride, overrideLayout = nextOverride)
        }
    }

    fun toggleKeepScreenOn() {
        viewModelScope.launch { settingsStore.updateKeepScreenOn(!settings.value.keepScreenOn) }
    }

    fun toggleOneHandedMode() {
        viewModelScope.launch { settingsStore.updateOneHandedMode(!settings.value.oneHandedMode) }
    }

    fun ensureTtsCatalogLoaded() {
        ttsController?.ensureCatalogLoaded()
    }

    fun toggleTtsPlayPause() {
        withPersistedBookId { resolvedBookId ->
            val state = _uiState.value
            ttsController?.togglePlayPause(
                fallbackBookId = resolvedBookId,
                fallbackChapterIndex = state.currentChapterIndex,
                fallbackBlockIndex = state.currentCharOffset
            )
        }
    }

    fun startTtsFromAnchor(blockIndex: Int, charOffset: Int = 0) {
        withPersistedBookId { resolvedBookId ->
            ttsController?.startReading(
                bookId = resolvedBookId,
                chapterIndex = _uiState.value.currentChapterIndex,
                startBlockIndex = blockIndex.coerceAtLeast(0),
                startCharOffset = charOffset.coerceAtLeast(0)
            )
        }
    }

    fun stopTts() { ttsController?.stop() }

    fun skipTtsNextSentence() { ttsController?.skipNextSentence() }

    fun skipTtsPreviousSentence() { ttsController?.skipPreviousSentence() }

    fun updateTtsSpeechRate(rate: Float) { ttsController?.updateSpeechRate(rate) }

    fun updateTtsPitch(pitch: Float) { ttsController?.updatePitch(pitch) }

    fun setTtsAutoFollow(enabled: Boolean) { ttsController?.setAutoFollow(enabled) }

    fun setTtsStopOnExitReader(enabled: Boolean) { ttsController?.setStopOnExitReader(enabled) }

    fun selectTtsEngine(engineId: String) { ttsController?.selectEngine(engineId) }

    fun selectTtsVoice(voiceId: String) { ttsController?.selectVoice(voiceId) }

    fun setTtsSleepTimer(minutes: Int) { ttsController?.setSleepTimer(minutes) }

    fun prepareSearchSheet() {
        val history = loadCurrentSearchHistory()
        if (_searchState.value.recentQueries != history) {
            _searchState.update { it.copy(recentQueries = history) }
        }
    }

    fun updateSearchQuery(query: String, immediate: Boolean = false) {
        executeSearch(
            query = query,
            options = _searchState.value.options,
            immediate = immediate
        )
    }

    fun updateSearchOptions(options: BookSearchOptions) {
        val current = _searchState.value
        if (current.options == options) return
        if (!current.hasQuery) {
            _searchState.update { it.copy(options = options) }
            return
        }
        executeSearch(
            query = current.query,
            options = options,
            immediate = true
        )
    }

    fun requestSearchChapterMatches(chapterIndices: List<Int>) {
        val state = _searchState.value
        if (!state.hasQuery) return
        val book = _uiState.value.book ?: return
        val chapters = _uiState.value.chapters
        val unmaterializedSet = HashSet<Int>(state.chapterGroups.size)
        for (group in state.chapterGroups) {
            if (group.matches == null) unmaterializedSet.add(group.chapterIndex)
        }
        val targetChapters = ArrayList<Chapter>(chapterIndices.size)
        val neededSet = LinkedHashSet<Int>(chapterIndices.size)
        for (chapterIndex in chapterIndices) {
            if (chapterIndex in unmaterializedSet && neededSet.add(chapterIndex)) {
                chapters.getOrNull(chapterIndex)?.let(targetChapters::add)
            }
        }
        if (targetChapters.isEmpty()) {
            chapterSearchLoadJob?.cancel()
            chapterSearchLoadJob = null
            inFlightSearchChapters = emptySet()
            return
        }
        if (neededSet == inFlightSearchChapters && chapterSearchLoadJob?.isActive == true) {
            return
        }

        val gen = searchGeneration
        val conversionMode = settings.value.chineseConversion
        val ephemeral = isEphemeralActive
        val queryToLoad = state.effectiveQuery.ifBlank { state.query }

        chapterSearchLoadJob?.cancel()
        inFlightSearchChapters = neededSet
        chapterSearchLoadJob = viewModelScope.launch {
            try {
                val loadedMap = repository.loadChaptersSearchMatches(
                    book = book,
                    chapters = targetChapters,
                    query = queryToLoad,
                    options = state.options,
                    conversionMode = conversionMode,
                    isEphemeralOnline = ephemeral
                )
                if (loadedMap.isEmpty() || searchGeneration != gen) return@launch
                _searchState.update { current ->
                    if (searchGeneration != gen) return@update current
                    val updatedGroups = current.chapterGroups.map { item ->
                        val loaded = loadedMap[item.chapterIndex]
                        if (loaded != null) item.copy(matches = loaded) else item
                    }
                    current.copy(chapterGroups = updatedGroups)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load search matches for chapters $neededSet", t)
            } finally {
                if (inFlightSearchChapters === neededSet) {
                    inFlightSearchChapters = emptySet()
                    chapterSearchLoadJob = null
                }
            }
        }
    }

    fun clearSearch() {
        cancelSearchJobs()
        searchGeneration++
        hasRecordedSearchOrigin = false
        val currentOptions = _searchState.value.options
        _searchState.value = BookSearchState(
            options = currentOptions,
            recentQueries = loadCurrentSearchHistory()
        )
    }

    fun removeSearchHistoryQuery(query: String) {
        val key = currentSearchBookKey()
        if (key.isBlank()) return
        val updated = searchHistoryStore?.removeQuery(key, query).orEmpty()
        _searchState.update { it.copy(recentQueries = updated) }
    }

    fun clearSearchHistory() {
        val key = currentSearchBookKey()
        if (key.isBlank()) return
        searchHistoryStore?.clearHistory(key)
        _searchState.update { it.copy(recentQueries = emptyList()) }
    }

    fun jumpToSearchMatch(match: BookSearchMatch) {
        val ui = _uiState.value
        if (match.chapterIndex !in ui.chapters.indices) return
        val trimmedQuery = _searchState.value.query.trim()
        val updatedHistory = if (trimmedQuery.isNotEmpty()) {
            recordCurrentSearchHistory(trimmedQuery)
        } else {
            _searchState.value.recentQueries
        }
        val shouldRecordOrigin = !hasRecordedSearchOrigin
        hasRecordedSearchOrigin = true

        _searchState.update { current ->
            val globalIndex = BookSearchNavigator.resolveGlobalIndex(current.chapterGroups, match)
            current.copy(
                activeMatch = match,
                activeGlobalIndex = globalIndex,
                locateRequestEpoch = current.locateRequestEpoch + 1L,
                isInspecting = true,
                recentQueries = updatedHistory
            )
        }

        if (match.chapterIndex == ui.currentChapterIndex) {
            if (shouldRecordOrigin) {
                recordInChapterJumpOrigin()
            }
        } else {
            switchChapter(
                chapterIndex = match.chapterIndex,
                targetCharOffset = match.blockIndex,
                targetChapterProgress = match.chapterProgress,
                isJump = shouldRecordOrigin
            )
        }
    }

    fun stepSearchMatch(delta: Int) {
        val state = _searchState.value
        if (state.totalMatchCount <= 0 || state.chapterGroups.isEmpty()) return
        val nextGlobal = BookSearchNavigator.wrapStepGlobalIndex(
            currentGlobalIndex = state.activeGlobalIndex,
            delta = delta,
            totalMatchCount = state.totalMatchCount
        )
        val (targetGroup, localIndex) = BookSearchNavigator.resolveLocationForGlobalIndex(
            groups = state.chapterGroups,
            globalIndex = nextGlobal
        ) ?: return

        val readyMatches = targetGroup.matches
        if (readyMatches != null && readyMatches.isNotEmpty()) {
            jumpToSearchMatch(readyMatches[localIndex.coerceIn(0, readyMatches.lastIndex)])
            return
        }

        val book = _uiState.value.book ?: return
        val chapter = _uiState.value.chapters.getOrNull(targetGroup.chapterIndex) ?: return
        val gen = searchGeneration
        val conversionMode = settings.value.chineseConversion
        val ephemeral = isEphemeralActive

        searchStepJob?.cancel()
        searchStepJob = viewModelScope.launch {
            try {
                val loaded = repository.loadChapterSearchMatches(
                    book = book,
                    chapter = chapter,
                    query = state.query,
                    options = state.options,
                    conversionMode = conversionMode,
                    isEphemeralOnline = ephemeral
                )
                if (searchGeneration != gen || loaded.isEmpty()) return@launch
                _searchState.update { current ->
                    if (searchGeneration != gen) return@update current
                    val updatedGroups = current.chapterGroups.map { item ->
                        if (item.chapterIndex == targetGroup.chapterIndex) {
                            item.copy(matches = loaded)
                        } else {
                            item
                        }
                    }
                    current.copy(chapterGroups = updatedGroups)
                }
                jumpToSearchMatch(loaded[localIndex.coerceIn(0, loaded.lastIndex)])
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to step to search match in chapter ${targetGroup.chapterIndex}", t)
            }
        }
    }

    private fun executeSearch(
        query: String,
        options: BookSearchOptions,
        immediate: Boolean,
        conversionModeOverride: ChineseConversionMode? = null
    ) {
        cancelSearchJobs()
        val gen = ++searchGeneration
        val trimmed = query.trim()
        val history = loadCurrentSearchHistory()
        if (trimmed.isEmpty()) {
            hasRecordedSearchOrigin = false
            _searchState.value = BookSearchState(
                query = query,
                options = options,
                recentQueries = history
            )
            return
        }
        val conversionMode = conversionModeOverride ?: settings.value.chineseConversion
        val effectiveQuery = ChineseScriptConverter.convertText(trimmed, conversionMode)
        val ui = _uiState.value
        val nextHistory = if (immediate) recordCurrentSearchHistory(trimmed) else history
        val priorityChapter = ui.currentChapterIndex

        if (immediate) {
            _searchState.value = BookSearchState(
                query = query,
                effectiveQuery = effectiveQuery,
                options = options,
                isSearching = true,
                recentQueries = nextHistory
            )
        } else {
            _searchState.update { current ->
                current.copy(
                    query = query,
                    options = options,
                    isSearching = true,
                    recentQueries = nextHistory
                )
            }
        }

        searchJob = viewModelScope.launch {
            if (!immediate) {
                delay(SEARCH_DEBOUNCE_MS)
                if (searchGeneration != gen) return@launch
                _searchState.value = BookSearchState(
                    query = query,
                    effectiveQuery = effectiveQuery,
                    options = options,
                    isSearching = true,
                    recentQueries = nextHistory
                )
            }
            val book = _uiState.value.book ?: return@launch
            val chapters = _uiState.value.chapters
            val ephemeral = isEphemeralActive
            try {
                val finalBatch = repository.searchBookIndex(
                    book = book,
                    chapters = chapters,
                    query = trimmed,
                    options = options,
                    conversionMode = conversionMode,
                    priorityChapterIndex = priorityChapter,
                    isEphemeralOnline = ephemeral,
                    onProgress = { batch ->
                        _searchState.update { current ->
                            if (searchGeneration != gen) return@update current
                            current.copy(
                                totalMatchCount = batch.totalMatchCount,
                                chapterGroups = batch.groups,
                                skippedUncachedChapters = batch.skippedUncachedChapters,
                                cachedChapterCount = batch.cachedChapterCount
                            )
                        }
                    }
                )
                _searchState.update { current ->
                    if (searchGeneration != gen) return@update current
                    current.copy(
                        isSearching = false,
                        totalMatchCount = finalBatch.totalMatchCount,
                        chapterGroups = finalBatch.groups,
                        skippedUncachedChapters = finalBatch.skippedUncachedChapters,
                        cachedChapterCount = finalBatch.cachedChapterCount
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Book search failed for query: $trimmed", t)
                _searchState.update { current ->
                    if (searchGeneration != gen) current else current.copy(isSearching = false)
                }
            }
        }
    }

    private fun resetSearchStateForBookSwitch() {
        cancelSearchJobs()
        searchGeneration++
        hasRecordedSearchOrigin = false
        _searchState.value = BookSearchState()
    }

    private fun cancelSearchJobs() {
        searchJob?.cancel()
        searchJob = null
        searchStepJob?.cancel()
        searchStepJob = null
        chapterSearchLoadJob?.cancel()
        chapterSearchLoadJob = null
        inFlightSearchChapters = emptySet()
    }

    private fun currentSearchBookKey(): String {
        val book = _uiState.value.book
        if (book != null) return book.bookUuid.ifBlank { "book_${book.id}" }
        if (!onlineExtensionId.isNullOrBlank() && !onlineWorkId.isNullOrBlank()) {
            return "online_${onlineExtensionId}_${onlineWorkId}"
        }
        return if (activeBookId > 0L) "book_$activeBookId" else ""
    }

    private fun loadCurrentSearchHistory(): List<String> {
        val key = currentSearchBookKey()
        if (key.isBlank()) return emptyList()
        return searchHistoryStore?.getHistory(key).orEmpty()
    }

    private fun recordCurrentSearchHistory(query: String): List<String> {
        val key = currentSearchBookKey()
        if (key.isBlank()) return emptyList()
        return searchHistoryStore?.recordQuery(key, query).orEmpty()
    }

    fun handleDoubleTap() {
        when (settings.value.doubleTapAction) {
            DoubleTapAction.None -> Unit
            DoubleTapAction.ToggleBookmark -> toggleBookmarkAtCurrentOffset()
            DoubleTapAction.ToggleAutoTurn -> toggleAutoTurn()
            DoubleTapAction.ToggleTheme -> cycleThemeMode()
        }
    }

    fun handleTapAction(action: ReaderTapAction) {
        when (action) {
            ReaderTapAction.ToggleBookmark -> toggleBookmarkAtCurrentOffset()
            ReaderTapAction.ToggleAutoTurn -> toggleAutoTurn()
            ReaderTapAction.ToggleTheme -> cycleThemeMode()
            ReaderTapAction.ToggleTts -> toggleTtsPlayPause()
            else -> Unit
        }
    }

    fun updateProgress(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float = 0f,
        currentPage: Int = 1,
        totalPages: Int = 0,
        immediate: Boolean = false,
        epoch: Long = 0L,
        snippet: String = "",
        activeAnchor: String? = null
    ) {
        if (charOffset == Int.MAX_VALUE) return

        val state = _uiState.value
        if (state.chapters.isNotEmpty() && chapterIndex !in state.chapters.indices) return
        if (!isProgressEventValid(state, chapterIndex, immediate, epoch)) return

        val percent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = chapterIndex,
            chapterProgress = chapterProgress,
            chapterByteOffsets = state.chapterByteOffsets,
            totalBytes = state.totalBytes
        )

        if (totalPages > 0 && !state.isChapterCover(chapterIndex)) {
            chapterPageCounts[chapterIndex] = totalPages
        }

        _uiState.update { current ->
            if (!isProgressEventValid(current, chapterIndex, immediate, epoch)) return@update current
            val validChapter = current.chapters.isEmpty() || chapterIndex in current.chapters.indices
            val updatedPhase = when (val currentPhase = current.navigationPhase) {
                is ReaderNavigationPhase.Idle -> ReaderNavigationPhase.Idle(
                    confirmedChapterIndex = if (validChapter) chapterIndex else currentPhase.confirmedChapterIndex
                )
                is ReaderNavigationPhase.Seeking -> currentPhase
            }
            val isIdleWithValidChapter =
                current.navigationPhase is ReaderNavigationPhase.Idle && chapterIndex in current.chapters.indices
            current.copy(
                currentChapterIndex = if (isIdleWithValidChapter) chapterIndex else current.currentChapterIndex,
                navigationPhase = updatedPhase,
                currentProgressPercent = percent,
                currentChapterProgress = chapterProgress,
                currentCharOffset = charOffset,
                currentSnippet = snippet.ifBlank {
                    if (chapterIndex == current.currentChapterIndex) current.currentSnippet else ""
                },
                activeAnchorId = activeAnchor?.trim()?.takeIf { it.isNotEmpty() },
                currentPage = if (currentPage > 0) currentPage else current.currentPage,
                totalPages = if (totalPages > 0) totalPages else current.totalPages
            )
        }
        val now = clockMillis()
        recordReadingActivity(chapterIndex = chapterIndex, now = now, progressPercent = percent)
        val previousCompletedAt = readTracker.completedAt
        val nearBookEnd = isNearBookCompletion(
            chapterIndex = chapterIndex,
            chapterProgress = chapterProgress,
            currentPage = currentPage,
            totalPages = totalPages,
            progressPercent = percent
        )
        val effectiveReadPercent = if (nearBookEnd) 1f else percent
        val effectiveReadChapterProgress = if (nearBookEnd) 1f else chapterProgress
        val bypassContinuous = nearBookEnd &&
            !lastNavigationWasJump &&
            sessionState is ReadingSessionState.Active
        val committed = readTracker.tryCommit(
            continuousWindowStartedAt = (sessionState as? ReadingSessionState.Active)?.continuousWindowStartedAt,
            now = now,
            chapterIndex = chapterIndex,
            charOffset = charOffset,
            chapterProgress = effectiveReadChapterProgress,
            progressPercent = effectiveReadPercent,
            bypassContinuousWindow = bypassContinuous,
            minContinuousOverrideMs = if (nearBookEnd && lastNavigationWasJump) {
                ContinuousReadingTracker.JUMP_END_CONFIRM_MS
            } else {
                null
            }
        )
        val justCompleted = committed && previousCompletedAt == null && readTracker.completedAt != null
        if (!state.isChapterCover(chapterIndex)) {
            if (immediate || state.navigationPhase is ReaderNavigationPhase.Seeking) {
                paceTracker.resetAnchor(now, percent)
            } else {
                val effectiveTotalWords = ReaderStatusBarMath.resolveEffectiveTotalWords(
                    bookWordCount = state.book?.wordCount ?: 0L,
                    totalBytes = state.totalBytes
                )
                val updatedWpm = paceTracker.recordProgress(now, effectiveTotalWords, percent)
                if (updatedWpm != _readingWordsPerMinute.value) {
                    _readingWordsPerMinute.value = updatedWpm
                }
            }
        }

        if (isEphemeralActive || isProgressInvalidatedByExternalReset()) return

        val progress = buildReadingProgress(
            targetBookId = activeBookId,
            chapterIndex = chapterIndex,
            charOffset = charOffset,
            chapterProgress = chapterProgress,
            progressPercent = percent
        )

        saveProgressJob?.cancel()
        if (immediate || justCompleted || now - lastPersistTime >= PROGRESS_PERSIST_INTERVAL_MS) {
            saveProgressJob = null
            lastPersistTime = now
            launchBackgroundIo("Failed to save reading progress") {
                repository.saveProgress(progress, force = justCompleted)
            }
        } else {
            saveProgressJob = launchBackgroundIo("Failed to save debounced progress") {
                delay(PROGRESS_PERSIST_DEBOUNCE_MS)
                lastPersistTime = clockMillis()
                repository.saveProgress(progress)
            }
        }
    }

    fun flushProgress() {
        if (isProgressInvalidatedByExternalReset()) return
        tryCommitCurrentPositionOnSettle()
        val pending = currentReadingProgress() ?: return
        saveProgressJob?.cancel()
        saveProgressJob = null
        launchBackgroundIo("Failed to flush reading progress") {
            repository.saveProgress(pending)
        }
    }

    suspend fun resolveImageBytes(urlOrPath: String): ByteArray? {
        val currentBook = _uiState.value.book
        val currentBookId = activeBookId
        if (urlOrPath == BOOK_COVER_VIRTUAL_URL) {
            return if (currentBookId > 0L) repository.readCoverBytes(currentBookId) else null
        }
        val cleanUrl = urlOrPath.substringBefore('?').substringBefore('#')
        val proxyIdx = cleanUrl.indexOf(OnlineChapterBundleFormatter.PROXY_IMAGE_PREFIX)
        if (proxyIdx >= 0 && currentBook != null && currentBook.isOnlineStreamable) {
            val loader = onlineChapterAssetLoader ?: return null
            val extId = _uiState.value.onlineExtensionId ?: currentBook.parseOnlineExtensionKey()?.first ?: return null
            return loader.loadProxiedImage(
                extensionId = extId,
                bookUuid = currentBook.bookUuid,
                relativePath = cleanUrl.substring(proxyIdx),
                isEphemeral = _uiState.value.isEphemeralOnline,
            )?.bytes
        }
        val targetPath = ReaderPathMath.normalizePath(
            if (cleanUrl.contains(".epub.local/")) cleanUrl.substringAfter(".epub.local/") else cleanUrl
        )
        if (targetPath.isEmpty() || currentBookId <= 0L) return null
        return repository.readEpubEntryBytes(currentBookId, targetPath)
    }

    suspend fun searchRemoteCovers(
        query: String,
        source: CoverSearchSource
    ): Result<List<RemoteCoverCandidate>> {
        val service = coverSearchService
            ?: return Result.failure(IllegalStateException("Cover search service unavailable"))
        return service.search(query, source)
    }

    suspend fun applyCoverFromUri(sourceUri: Uri): Result<Book> =
        updateCurrentBookCover { repository.replaceBookCoverFromUri(it, sourceUri) }

    suspend fun applyCoverFromBytes(rawBytes: ByteArray): Result<Book> =
        updateCurrentBookCover { repository.replaceBookCoverFromBytes(it, rawBytes) }

    suspend fun applyCoverFromRemoteCandidate(candidate: RemoteCoverCandidate): Result<Book> {
        val service = coverSearchService
            ?: return Result.failure(IllegalStateException("Cover search service unavailable"))
        val bytes = service.fetchCandidateImageBytes(candidate).getOrElse { return Result.failure(it) }
        return applyCoverFromBytes(bytes)
    }

    suspend fun restoreOriginalCover(): Result<Book> =
        updateCurrentBookCover { repository.restoreOriginalBookCover(it) }

    fun peekCachedCoverBitmaps(): BookRepository.CoverBitmapBundle? =
        repository.peekCoverBitmaps(activeBookId)

    suspend fun loadCoverBitmaps(reqWidth: Int, reqHeight: Int): BookRepository.CoverBitmapBundle? =
        repository.loadCoverBitmaps(activeBookId, reqWidth, reqHeight)

    fun onChaptersHarvested(illustrations: List<BookIllustration>) {
        val targetId = activeBookId
        val isArchiveBook = _uiState.value.book?.let { BookFormat.isArchiveFormat(it.format) } == true
        if (!isArchiveBook && illustrations.isEmpty()) return
        if (illustrations.isNotEmpty()) {
            _uiState.update { current ->
                if (current.book?.id == targetId && current.illustrations.isEmpty()) {
                    current.copy(illustrations = illustrations)
                } else {
                    current
                }
            }
        }
        launchBackgroundIo("Failed to save harvested illustrations") {
            repository.saveIllustrations(bookId = targetId, illustrations = illustrations)
        }
    }
    // endregion

    // region 3. Initialization & Navigation Lifecycle
    private fun loadOnlineEntry(
        extensionId: String,
        workId: String,
        targetChapterId: String?,
        explicitInitialChapterIndex: Int?,
        loadGen: Long,
    ) {
        loadBookJob?.cancel()
        loadBookJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    contentState = BookContentState.Loading,
                    isEphemeralOnline = true,
                    onlineExtensionId = extensionId,
                    onlineWorkId = workId,
                    chapterLoadStatus = ReaderChapterLoadStatus.Idle,
                )
            }
            try {
                val existingBinding = extensionDownloadExecutor?.getBindingByRemoteKey(extensionId, workId)
                val existingBook = existingBinding?.let { repository.getBookByUuid(it.bookUuid) }
                if (bookLoadEpoch.get() != loadGen) return@launch

                if (existingBook != null) {
                    _activeBookId.value = existingBook.id
                    var chapters = repository.getChapters(existingBook.id)
                    var resolvedIdx = explicitInitialChapterIndex
                    if (targetChapterId != null) {
                        var matched = chapters.indexOfFirst { OnlineTocMapper.extractRemoteChapterId(it) == targetChapterId }
                        if (matched < 0) {
                            chapters = extensionDownloadExecutor.syncOnlineBookToc(existingBook.id)
                            matched = chapters.indexOfFirst { OnlineTocMapper.extractRemoteChapterId(it) == targetChapterId }
                        }
                        if (matched >= 0) resolvedIdx = matched
                    }
                    loadBook(
                        targetBookId = existingBook.id,
                        landing = BookSwitchLanding.Resume,
                        explicitInitialChapterIndex = resolvedIdx,
                        initialSeededSnapshot = null,
                        loadGen = loadGen,
                    )
                    return@launch
                }

                val extRepo = extensionRepository
                    ?: throw IllegalStateException("Extension repository unavailable")
                val (detail, toc) = coroutineScope {
                    val detailDef = async { extRepo.getWorkDetail(extensionId, workId) }
                    val tocDef = async { extRepo.getToc(extensionId, workId) }
                    detailDef.await() to tocDef.await()
                }
                if (bookLoadEpoch.get() != loadGen) return@launch

                ephemeralDetailCache = detail
                ephemeralTocCache = toc

                val built = OnlineTocMapper.buildChaptersAndToc(bookId = 0L, tocNodes = toc)
                val (writingMode, pageProgression) = OnlineTocMapper.resolveWritingLayoutHints(detail.writingMode)
                val ephemeralBook = Book(
                    id = 0L,
                    bookUuid = UUID.randomUUID().toString(),
                    title = detail.title.ifBlank { onlineInitialTitle ?: workId },
                    author = detail.authorName.takeIf { it.isNotBlank() },
                    description = detail.description.takeIf { it.isNotBlank() },
                    coverProbeState = CoverProbeState.MISSING,
                    wordCount = OnlineTocMapper.parseWordCountFromMetrics(detail.metrics) ?: built.totalEstimatedChars,
                    totalChapters = built.chapters.size,
                    subtitle = detail.subtitle?.takeIf { it.isNotBlank() },
                    sourceUrl = detail.webUrl.takeIf { it.isNotBlank() },
                    language = detail.language.takeIf { it.isNotBlank() },
                    pageProgressionDirection = pageProgression,
                    primaryWritingMode = writingMode,
                    source = BookSource(
                        bookId = 0L,
                        originType = BookSourceOrigin.ONLINE_PLUGIN,
                        originUri = OnlineTocMapper.canonicalOriginUri(extensionId, workId),
                        originDisplayPath = detail.webUrl.takeIf { it.isNotBlank() },
                        localFileUri = null,
                        format = BookFormat.EPUB.extension,
                    ),
                    tocJson = Json.encodeToString(built.tocTree),
                )

                if (built.chapters.isEmpty()) {
                    applyEmptyChaptersState(ephemeralBook)
                    return@launch
                }

                val resolvedChapterIdx = when {
                    !targetChapterId.isNullOrBlank() -> built.chapters
                        .indexOfFirst { it.remoteChapterId == targetChapterId }
                        .takeIf { it >= 0 }
                    explicitInitialChapterIndex != null -> explicitInitialChapterIndex
                    else -> 0
                } ?: 0

                applyStageOneReady(
                    book = ephemeralBook,
                    chapters = built.chapters,
                    progress = null,
                    landing = BookSwitchLanding.Resume,
                    explicitInitialChapterIndex = resolvedChapterIdx,
                    loadGen = loadGen,
                    isEphemeralOnline = true,
                    onlineExtId = extensionId,
                    onlineWorkIdOverride = workId,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (bookLoadEpoch.get() != loadGen) return@launch
                Log.e(TAG, "Failed to load online entry $extensionId/$workId", t)
                _uiState.update {
                    it.copy(
                        contentState = BookContentState.Error(
                            BookContentErrorReason.LoadFailed(
                                message = t.message,
                                onlineErrorKind = classifyOnlineThrowable(t),
                            )
                        )
                    )
                }
                resetPendingSessionOnLoadAbort()
            }
        }
    }

    private fun loadBook(
        targetBookId: Long,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        explicitInitialAnchor: String? = null,
        initialSeededSnapshot: SeededReadySnapshot?,
        loadGen: Long
    ) {
        activeBookResetEpoch = if (targetBookId > 0L) repository.getProgressResetEpoch(targetBookId) else 0L
        pendingExternalProgressReset = false
        loadBookJob?.cancel()
        loadBookJob = viewModelScope.launch {
            var readySnapshot: SeededReadySnapshot? = initialSeededSnapshot
            if (readySnapshot == null) {
                _uiState.update { it.copy(contentState = BookContentState.Loading) }
            }
            try {
                if (readySnapshot == null) {
                    readySnapshot = tryApplyFastStageOne(
                        targetBookId = targetBookId,
                        landing = landing,
                        explicitInitialChapterIndex = explicitInitialChapterIndex,
                        explicitInitialAnchor = explicitInitialAnchor,
                        loadGen = loadGen,
                    )
                    if (isLoadStale(loadGen, targetBookId)) return@launch
                }

                val freshBook = ensureBook(targetBookId)
                if (isLoadStale(loadGen, targetBookId)) return@launch
                if (freshBook == null) {
                    applyBookNotFoundState()
                    return@launch
                }
                if (readySnapshot != null && readySnapshot.matchesBook(freshBook)) {
                    beginReadingSessionIfReady()
                    return@launch
                }

                val (chapters, progress) = loadChaptersAndProgress(targetBookId, freshBook)
                if (isLoadStale(loadGen, targetBookId)) return@launch
                if (chapters.isEmpty()) {
                    applyEmptyChaptersState(freshBook)
                    return@launch
                }
                val reloadedBook = repository.getBook(targetBookId) ?: freshBook
                applyStageOneReady(
                    book = reloadedBook,
                    chapters = chapters,
                    progress = progress,
                    landing = landing,
                    explicitInitialChapterIndex = explicitInitialChapterIndex,
                    explicitInitialAnchor = explicitInitialAnchor,
                    loadGen = loadGen
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                handleBookLoadFailure(targetBookId, loadGen, readySnapshot, t)
            }
        }
    }

    private fun isLoadStale(loadGen: Long, targetBookId: Long): Boolean =
        bookLoadEpoch.get() != loadGen || activeBookId != targetBookId

    private suspend fun tryApplyFastStageOne(
        targetBookId: Long,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        explicitInitialAnchor: String? = null,
        loadGen: Long,
    ): SeededReadySnapshot? {
        val (fastBook, fastChapters, fastProgress) = coroutineScope {
            val bookDef = async { repository.getBook(targetBookId) }
            val chaptersDef = async { repository.getChapters(targetBookId) }
            val progressDef = async { repository.getProgress(targetBookId) }
            Triple(bookDef.await(), chaptersDef.await(), progressDef.await())
        }
        if (isLoadStale(loadGen, targetBookId) || fastBook == null || fastChapters.isEmpty()) {
            return null
        }
        applyStageOneReady(
            book = fastBook,
            chapters = fastChapters,
            progress = fastProgress,
            landing = landing,
            explicitInitialChapterIndex = explicitInitialChapterIndex,
            explicitInitialAnchor = explicitInitialAnchor,
            loadGen = loadGen
        )
        return SeededReadySnapshot(fastBook, fastChapters.size, fastProgress)
    }

    private suspend fun loadChaptersAndProgress(
        targetBookId: Long,
        freshBook: Book,
    ): Pair<List<Chapter>, ReadingProgress?> {
        var (chapters, progress) = coroutineScope {
            val chaptersDef = async { repository.getChapters(targetBookId) }
            val progressDef = async { repository.getProgress(targetBookId) }
            chaptersDef.await() to progressDef.await()
        }
        if (chapters.isEmpty() && freshBook.isOnlineStreamable && !freshBook.hasLocalSource) {
            extensionDownloadExecutor?.let { chapters = it.syncOnlineBookToc(targetBookId) }
        }
        return chapters to progress
    }

    private fun handleBookLoadFailure(
        targetBookId: Long,
        loadGen: Long,
        readySnapshot: SeededReadySnapshot?,
        error: Throwable,
    ) {
        if (isLoadStale(loadGen, targetBookId)) return
        Log.e(TAG, "Failed to load book $targetBookId", error)
        if (readySnapshot != null) return
        val isOnline = _uiState.value.isOnlineStreaming
        _uiState.update { current ->
            current.copy(
                contentState = BookContentState.Error(
                    BookContentErrorReason.LoadFailed(
                        message = error.message,
                        onlineErrorKind = if (isOnline) classifyOnlineThrowable(error) else null,
                    )
                )
            )
        }
        resetPendingSessionOnLoadAbort()
    }

    private fun applyStageOneReady(
        book: Book,
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        explicitInitialAnchor: String? = null,
        loadGen: Long,
        isEphemeralOnline: Boolean = false,
        onlineExtId: String? = null,
        onlineWorkIdOverride: String? = null,
    ) {
        val parsedKey = book.parseOnlineExtensionKey()
        val readyState = buildStageOneReadyState(
            book = book,
            chapters = chapters,
            progress = progress,
            landing = landing,
            explicitInitialChapterIndex = explicitInitialChapterIndex,
            explicitInitialAnchor = explicitInitialAnchor,
            isEphemeralOnline = isEphemeralOnline,
            onlineExtId = onlineExtId ?: parsedKey?.first,
            onlineWorkIdOverride = onlineWorkIdOverride ?: parsedKey?.second,
        )
        _uiState.value = readyState
        syncPaceBaselineIfNeeded(book, readyState.currentProgressPercent)
        val seekingPhase = readyState.navigationPhase as? ReaderNavigationPhase.Seeking
        if (seekingPhase != null) {
            startNavigationWatchdog(seekingPhase.epoch)
        } else if (landing == BookSwitchLanding.Start) {
            updateProgress(
                chapterIndex = readyState.currentChapterIndex,
                charOffset = 0,
                chapterProgress = 0f,
                currentPage = 1,
                totalPages = readyState.totalPages,
                immediate = true
            )
        }
        beginReadingSessionIfReady()
        launchStageTwoMetadataEnrichment(book, chapters, loadGen)
    }

    private fun applyBookNotFoundState() {
        _uiState.update { current ->
            current.copy(
                book = null,
                chapters = emptyList(),
                tocTree = emptyList(),
                illustrations = emptyList(),
                contentState = BookContentState.Error(BookContentErrorReason.NotFound)
            )
        }
        resetPendingSessionOnLoadAbort()
    }

    private fun applyEmptyChaptersState(book: Book) {
        chapterPageCounts.clear()
        _uiState.update { current ->
            current.copy(
                book = book,
                chapters = emptyList(),
                tocTree = emptyList(),
                illustrations = emptyList(),
                chapterByteOffsets = LongArray(0),
                totalBytes = 1L,
                currentChapterIndex = 0,
                initialCharOffset = 0,
                initialChapterProgress = 0f,
                targetImagePath = null,
                targetAnchor = null,
                navigationPhase = ReaderNavigationPhase.Idle(0),
                currentPage = 1,
                totalPages = 0,
                currentProgressPercent = 0f,
                currentChapterProgress = 0f,
                currentCharOffset = 0,
                contentState = BookContentState.Empty,
                chapterBreakpoints = FloatArray(0),
                visibleDividers = emptyList()
            )
        }
        resetPendingSessionOnLoadAbort()
    }

    private fun buildStageOneReadyState(
        book: Book,
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        explicitInitialAnchor: String? = null,
        isEphemeralOnline: Boolean = false,
        onlineExtId: String? = null,
        onlineWorkIdOverride: String? = null,
    ): ReaderUiState {
        readTracker.restore(
            chapterIndex = progress?.readChapterIndex ?: 0,
            charOffset = progress?.readCharOffset ?: 0,
            chapterProgress = progress?.readChapterProgress ?: 0f,
            progressPercent = progress?.readProgressPercent ?: 0f,
            completedAt = progress?.completedAt
        )

        val (offsets, totalBytes) = ReaderSeekMath.calculateOffsets(chapters)
        effectiveEndChapterIndex = resolveEffectiveEndChapterIndex(chapters, offsets, totalBytes)
        lastNavigationWasJump = landing == BookSwitchLanding.End
        val parsedKey = book.parseOnlineExtensionKey()
        val resolvedExtId = onlineExtId ?: parsedKey?.first
        val resolvedWorkId = onlineWorkIdOverride ?: parsedKey?.second
        val isOnlineStreaming = !book.hasLocalSource && book.isOnlineStreamable

        val baseState = buildLandingReadyState(
            book = book,
            chapters = chapters,
            progress = progress,
            offsets = offsets,
            totalBytes = totalBytes,
            landing = landing,
            explicitInitialChapterIndex = explicitInitialChapterIndex,
            explicitInitialAnchor = explicitInitialAnchor
        )

        if (!isOnlineStreaming) {
            return baseState.copy(
                isEphemeralOnline = isEphemeralOnline,
                onlineExtensionId = resolvedExtId,
                onlineWorkId = resolvedWorkId,
            )
        }

        // 在线书首章分配显式 seek epoch，使首章网络请求具备 20s watchdog 与 401/断网内嵌恢复能力。
        val targetIdx = baseState.currentChapterIndex
        val phase = baseState.navigationPhase as? ReaderNavigationPhase.Seeking
            ?: ReaderNavigationPhase.Seeking(
                confirmedChapterIndex = targetIdx,
                targetChapterIndex = targetIdx,
                epoch = currentEpoch.incrementAndGet(),
                isResync = false,
            )
        return baseState.copy(
            navigationPhase = phase,
            isEphemeralOnline = isEphemeralOnline,
            onlineExtensionId = resolvedExtId,
            onlineWorkId = resolvedWorkId,
            chapterLoadStatus = ReaderChapterLoadStatus.Loading(targetIdx),
        )
    }

    private fun buildLandingReadyState(
        book: Book,
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        offsets: LongArray,
        totalBytes: Long,
        landing: BookSwitchLanding,
        explicitInitialChapterIndex: Int?,
        explicitInitialAnchor: String? = null
    ): ReaderUiState {
        val landingState = when (landing) {
            BookSwitchLanding.Start -> LandingPosition(
                chapterIndex = 0,
                initialCharOffset = 0,
                currentCharOffset = 0,
                chapterProgress = 0f,
                progressPercent = 0f,
                resolvedAnchor = null,
                navPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = 0)
            )
            BookSwitchLanding.End -> resolveEndLandingPosition(book, chapters, offsets, totalBytes)
            BookSwitchLanding.Resume -> resolveResumeLandingPosition(
                chapters = chapters,
                progress = progress,
                offsets = offsets,
                totalBytes = totalBytes,
                explicitInitialChapterIndex = explicitInitialChapterIndex,
                explicitInitialAnchor = explicitInitialAnchor
            )
        }

        return ReaderUiState(
            book = book,
            chapters = chapters,
            tocTree = book.tocTree,
            chapterByteOffsets = offsets,
            totalBytes = totalBytes,
            currentChapterIndex = landingState.chapterIndex,
            initialCharOffset = landingState.initialCharOffset,
            initialChapterProgress = landingState.chapterProgress,
            targetAnchor = landingState.resolvedAnchor,
            activeAnchorId = landingState.resolvedAnchor,
            navigationPhase = landingState.navPhase,
            currentProgressPercent = landingState.progressPercent,
            currentChapterProgress = landingState.chapterProgress,
            currentCharOffset = landingState.currentCharOffset,
            contentState = BookContentState.Ready
        )
    }

    private data class LandingPosition(
        val chapterIndex: Int,
        val initialCharOffset: Int,
        val currentCharOffset: Int,
        val chapterProgress: Float,
        val progressPercent: Float,
        val navPhase: ReaderNavigationPhase,
        val resolvedAnchor: String?
    )

    private fun resolveEndLandingPosition(
        book: Book,
        chapters: List<Chapter>,
        offsets: LongArray,
        totalBytes: Long
    ): LandingPosition {
        val lastIdx = chapters.lastIndex
        val isLastCover = chapters[lastIdx].isCover ||
            (lastIdx == 0 && book.coverPath != null && (!book.isOnlineStreamable || book.hasLocalSource))
        val chapterProgress = if (isLastCover) 0f else 1.0f
        return LandingPosition(
            chapterIndex = lastIdx,
            initialCharOffset = if (isLastCover) 0 else Int.MAX_VALUE,
            currentCharOffset = 0,
            chapterProgress = chapterProgress,
            progressPercent = ReaderSeekMath.calculateGlobalProgress(lastIdx, chapterProgress, offsets, totalBytes),
            resolvedAnchor = null,
            navPhase = if (isLastCover) {
                ReaderNavigationPhase.Idle(confirmedChapterIndex = lastIdx)
            } else {
                ReaderNavigationPhase.Seeking(
                    confirmedChapterIndex = lastIdx,
                    targetChapterIndex = lastIdx,
                    epoch = currentEpoch.incrementAndGet(),
                    isResync = false
                )
            }
        )
    }

    private fun resolveResumeLandingPosition(
        chapters: List<Chapter>,
        progress: ReadingProgress?,
        offsets: LongArray,
        totalBytes: Long,
        explicitInitialChapterIndex: Int?,
        explicitInitialAnchor: String?
    ): LandingPosition {
        val targetChapter = explicitInitialChapterIndex ?: progress?.resumeChapterIndex
        val chapterIndex = targetChapter?.coerceIn(0, chapters.lastIndex) ?: 0
        val resolvedAnchor = if (explicitInitialChapterIndex != null) {
            explicitInitialAnchor?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val isCustomChapter =
            explicitInitialChapterIndex != null &&
                (explicitInitialChapterIndex != progress?.resumeChapterIndex || resolvedAnchor != null)
        val charOffset = if (isCustomChapter) 0 else (progress?.resumeCharOffset ?: 0)
        val chapterProgress = if (isCustomChapter) 0f else (progress?.resumeChapterProgress ?: 0f)
        val progressPercent = if (isCustomChapter) {
            ReaderSeekMath.calculateGlobalProgress(chapterIndex, chapterProgress, offsets, totalBytes)
        } else {
            progress?.resumeProgressPercent ?: 0f
        }
        return LandingPosition(
            chapterIndex = chapterIndex,
            initialCharOffset = charOffset,
            currentCharOffset = charOffset,
            chapterProgress = chapterProgress,
            progressPercent = progressPercent,
            resolvedAnchor = resolvedAnchor,
            navPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = chapterIndex)
        )
    }

    private fun launchStageTwoMetadataEnrichment(
        book: Book,
        chapters: List<Chapter>,
        loadGen: Long
    ) {
        stageTwoJob?.cancel()
        stageTwoJob = viewModelScope.launch(Dispatchers.Default) {
            val ruler = ReaderSeekMath.buildSeekRuler(chapters)
            val fullTocTree = buildFullTocTree(book.tocTree, chapters)
            val parsedIllustrations = book.illustrations

            _uiState.update { current ->
                if (bookLoadEpoch.get() != loadGen || current.book?.id != book.id || current.contentState != BookContentState.Ready) {
                    return@update current
                }
                val recalculatedPercent = ReaderSeekMath.calculateGlobalProgress(
                    chapterIndex = current.currentChapterIndex,
                    chapterProgress = current.currentChapterProgress,
                    chapterByteOffsets = ruler.chapterOffsets,
                    totalBytes = ruler.totalWeight
                )
                current.copy(
                    chapterByteOffsets = ruler.chapterOffsets,
                    totalBytes = ruler.totalWeight,
                    currentProgressPercent = recalculatedPercent,
                    chapterBreakpoints = ruler.breakpoints,
                    visibleDividers = ruler.staticDividers,
                    tocTree = fullTocTree,
                    illustrations = parsedIllustrations
                )
            }
        }
    }

    fun onNavigationAck(
        requestId: Long,
        chapterIndex: Int,
        success: Boolean = true,
        error: String? = null
    ) {
        val current = _uiState.value
        val phase = current.navigationPhase as? ReaderNavigationPhase.Seeking ?: return
        if (requestId != phase.epoch) return
        if (success && chapterIndex != phase.targetChapterIndex) return

        watchdogJob?.cancel()
        watchdogJob = null

        if (success) {
            _uiState.update { state ->
                val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                if (latestPhase.epoch != requestId) return@update state
                state.copy(
                    currentChapterIndex = chapterIndex,
                    targetImagePath = null,
                    targetAnchor = null,
                    navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = chapterIndex),
                    chapterLoadStatus = ReaderChapterLoadStatus.Idle,
                )
            }
        } else if (current.isOnlineStreaming) {
            val errorKind = parseOnlineErrorFromNavAck(error)
            val confirmedChapter = coerceConfirmedChapter(current, phase)
            _uiState.update { state ->
                val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                if (latestPhase.epoch != requestId) return@update state
                state.copy(
                    navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = confirmedChapter),
                    chapterLoadStatus = ReaderChapterLoadStatus.Error(
                        chapterIndex = chapterIndex,
                        kind = errorKind,
                        message = error,
                    ),
                )
            }
            Log.w(TAG, "Online chapter navigation failed for requestId=$requestId, chapter=$chapterIndex: $error")
        } else {
            val confirmedChapter = rollbackToConfirmedChapter(
                current = current,
                phase = phase,
                expectedEpoch = requestId
            ) { confirmed -> ReaderNavigationPhase.Idle(confirmedChapterIndex = confirmed) }
            if (confirmedChapter != null) {
                updateSessionChapter(confirmedChapter)
                flushProgress()
            }
            Log.w(TAG, "Navigation failed for requestId=$requestId, chapter=$chapterIndex (rolled back to $confirmedChapter): $error")
        }
    }

    private fun startNavigationWatchdog(epoch: Long) {
        watchdogJob?.cancel()
        val effectiveTimeoutMs = if (_uiState.value.isOnlineStreaming) {
            maxOf(navigationWatchdogTimeoutMs, ONLINE_NAVIGATION_WATCHDOG_TIMEOUT_MS)
        } else {
            navigationWatchdogTimeoutMs
        }
        watchdogJob = viewModelScope.launch {
            delay(effectiveTimeoutMs)
            val current = _uiState.value
            val phase = current.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@launch
            if (phase.epoch != epoch) return@launch

            watchdogJob = null
            if (current.isOnlineStreaming) {
                val confirmedChapter = coerceConfirmedChapter(current, phase)
                _uiState.update { state ->
                    val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
                    if (latestPhase.epoch != epoch) return@update state
                    state.copy(
                        navigationPhase = ReaderNavigationPhase.Idle(confirmedChapterIndex = confirmedChapter),
                        chapterLoadStatus = ReaderChapterLoadStatus.Error(
                            chapterIndex = phase.targetChapterIndex,
                            kind = ReaderOnlineErrorKind.NETWORK_ERROR,
                            message = "Chapter load timed out",
                        ),
                    )
                }
                return@launch
            }

            if (!phase.isResync && !current.isChapterCover(phase.targetChapterIndex)) {
                val resyncEpoch = currentEpoch.incrementAndGet()
                rollbackToConfirmedChapter(
                    current = current,
                    phase = phase,
                    expectedEpoch = epoch
                ) { confirmed ->
                    ReaderNavigationPhase.Seeking(
                        confirmedChapterIndex = confirmed,
                        targetChapterIndex = confirmed,
                        epoch = resyncEpoch,
                        isResync = true
                    )
                }
                if ((_uiState.value.navigationPhase as? ReaderNavigationPhase.Seeking)?.epoch == resyncEpoch) {
                    flushProgress()
                    startNavigationWatchdog(resyncEpoch)
                }
            } else {
                val confirmedChapter = rollbackToConfirmedChapter(
                    current = current,
                    phase = phase,
                    expectedEpoch = epoch
                ) { confirmed -> ReaderNavigationPhase.Idle(confirmedChapterIndex = confirmed) }
                if (confirmedChapter != null) {
                    updateSessionChapter(confirmedChapter)
                    flushProgress()
                }
            }
        }
    }

    override fun onCleared() {
        isReaderForegroundActive = false
        val exitedBookId = _uiState.value.book?.id
        ttsController?.onReaderExited(exitedBookId)
        val wasEphemeral = isEphemeralActive
        val wasResetExternally = isProgressInvalidatedByExternalReset(exitedBookId ?: activeBookId)
        if (!wasEphemeral && !wasResetExternally) {
            tryCommitCurrentPositionOnSettle()
        }
        val settledSession = if (wasEphemeral) null else settleReadingSessionOnClear()
        val pending = if (wasEphemeral || wasResetExternally) null else currentReadingProgress()
        cancelTransientJobs(includeLoadAndSearch = false)
        autoTurnTimerJob?.cancel()
        autoTurnTimerJob = null
        if (wasEphemeral) {
            backgroundJob.complete()
            return
        }
        val finish: () -> Unit = {
            try {
                onReadingSessionFinished?.invoke()
            } finally {
                backgroundJob.complete()
            }
        }
        if (pending != null || settledSession != null) {
            persistOutgoingState(pending, settledSession, onFinally = finish)
        } else {
            finish()
        }
    }
    // endregion

    // region 4. Session State Machine & Helpers
    private fun launchBackgroundIo(errorMessage: String, block: suspend () -> Unit): Job =
        backgroundScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, errorMessage, t)
            }
        }

    private fun persistOutgoingState(
        progress: ReadingProgress?,
        session: ReadingSession?,
        onFinally: (() -> Unit)? = null
    ) {
        if (progress == null && session == null) return
        backgroundScope.launch {
            try {
                if (progress != null) {
                    try {
                        repository.saveProgress(progress)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to save outgoing book progress", t)
                    }
                }
                if (session != null) {
                    try {
                        repository.recordReadingSession(session)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to record outgoing reading session", t)
                    }
                }
            } finally {
                onFinally?.invoke()
            }
        }
    }

    private fun cancelTransientJobs(includeLoadAndSearch: Boolean) {
        if (includeLoadAndSearch) {
            loadBookJob?.cancel()
            loadBookJob = null
            stageTwoJob?.cancel()
            stageTwoJob = null
            cancelSearchJobs()
        }
        watchdogJob?.cancel()
        watchdogJob = null
        jumpHistoryExpiryJob?.cancel()
        jumpHistoryExpiryJob = null
        saveProgressJob?.cancel()
        saveProgressJob = null
    }

    private fun isProgressEventValid(
        state: ReaderUiState,
        chapterIndex: Int,
        immediate: Boolean,
        epoch: Long
    ): Boolean = when (val phase = state.navigationPhase) {
        is ReaderNavigationPhase.Seeking -> epoch == phase.epoch && chapterIndex == phase.targetChapterIndex
        is ReaderNavigationPhase.Idle -> chapterIndex == state.currentChapterIndex && (immediate || !state.isCurrentChapterCover)
    }

    private fun coerceConfirmedChapter(
        state: ReaderUiState,
        phase: ReaderNavigationPhase.Seeking
    ): Int = if (state.chapters.isEmpty()) {
        phase.confirmedChapterIndex
    } else {
        phase.confirmedChapterIndex.coerceIn(0, state.chapters.lastIndex)
    }

    private fun rollbackToConfirmedChapter(
        current: ReaderUiState,
        phase: ReaderNavigationPhase.Seeking,
        expectedEpoch: Long,
        nextPhase: (confirmedChapter: Int) -> ReaderNavigationPhase
    ): Int? {
        val confirmedChapter = coerceConfirmedChapter(current, phase)
        val (fallbackPage, fallbackTotalPages) = if (current.chapters.isEmpty()) {
            1 to 0
        } else {
            resolveInitialPageForChapter(confirmedChapter, targetChapterProgress = 0f, isToEnd = false)
        }
        val fallbackPercent = ReaderSeekMath.calculateGlobalProgress(
            chapterIndex = confirmedChapter,
            chapterProgress = 0f,
            chapterByteOffsets = current.chapterByteOffsets,
            totalBytes = current.totalBytes
        )
        var applied = false
        _uiState.update { state ->
            val latestPhase = state.navigationPhase as? ReaderNavigationPhase.Seeking ?: return@update state
            if (latestPhase.epoch != expectedEpoch) return@update state
            applied = true
            state.copy(
                currentChapterIndex = confirmedChapter,
                initialCharOffset = 0,
                initialChapterProgress = 0f,
                targetImagePath = null,
                targetAnchor = null,
                currentProgressPercent = fallbackPercent,
                currentChapterProgress = 0f,
                currentCharOffset = 0,
                currentPage = fallbackPage,
                totalPages = fallbackTotalPages,
                navigationPhase = nextPhase(confirmedChapter)
            )
        }
        return if (applied) confirmedChapter else null
    }

    private inline fun withPersistedBookId(crossinline action: (Long) -> Unit) {
        if (!isEphemeralActive) {
            action(activeBookId)
            return
        }
        viewModelScope.launch {
            val promotedId = addCurrentOnlineBookToShelf().getOrNull() ?: return@launch
            action(promotedId)
        }
    }

    private suspend fun updateCurrentBookCover(action: suspend (Long) -> Result<Book>): Result<Book> {
        val targetId = activeBookId
        return action(targetId).onSuccess { updatedBook ->
            if (activeBookId == targetId) {
                _uiState.update { it.copy(book = updatedBook) }
            }
        }
    }

    private fun buildCurrentAnchor(state: ReaderUiState, nowMs: Long): ReadingAnchor = ReadingAnchor(
        chapterIndex = state.currentChapterIndex,
        chapterTitle = state.chapters.getOrNull(state.currentChapterIndex)?.title.orEmpty(),
        charOffset = state.currentCharOffset,
        chapterProgress = state.currentChapterProgress,
        progressPercent = state.currentProgressPercent,
        snippet = state.currentSnippet,
        lastVisitedAtMs = nowMs
    )

    private fun scheduleJumpHistoryExpiration() {
        jumpHistoryExpiryJob?.cancel()
        jumpHistoryExpiryJob = null
        if (isJumpTrailMenuExpanded) return
        val delayMs = ReadingJumpHistory.nextExpirationDelayMs(_uiState.value.jumpHistory, clockMillis())
            ?: return
        jumpHistoryExpiryJob = viewModelScope.launch {
            if (delayMs > 0L) delay(delayMs)
            if (!isJumpTrailMenuExpanded) pruneExpiredJumpHistory()
        }
    }

    private fun createActiveSession(now: Long, chapterIndex: Int): ReadingSessionState.Active =
        ReadingSessionState.Active(
            snapshot = ReadingSessionSnapshot(
                startedAt = now,
                startChapterIndex = chapterIndex,
                endChapterIndex = chapterIndex
            ),
            continuousWindowStartedAt = now,
            lastActivityAt = now
        )

    private fun isHandsFreeReadingActive(): Boolean =
        _autoTurnState.value.isRunning || ttsState.value.isPlaying

    private fun cancelSessionIdleWatchdog() {
        sessionIdleJob?.cancel()
        sessionIdleJob = null
    }

    private fun scheduleSessionIdleWatchdog(lastActivityAt: Long) {
        cancelSessionIdleWatchdog()
        if (sessionIdleTimeoutMs <= 0L || sessionState !is ReadingSessionState.Active) return
        sessionIdleJob = viewModelScope.launch {
            delay(sessionIdleTimeoutMs)
            val active = sessionState as? ReadingSessionState.Active ?: return@launch
            if (active.lastActivityAt != lastActivityAt) return@launch
            val now = clockMillis()
            if (isHandsFreeReadingActive()) {
                sessionState = active.copy(lastActivityAt = now)
                scheduleSessionIdleWatchdog(now)
                return@launch
            }
            // 仅结算至最后一次有效交互时刻，剥离挂机/忘关屏空白时长。
            sessionState = ReadingSessionState.IdleSettled
            syncSessionTimerState(active.lastActivityAt)
            val session = buildReadingSessionOrNull(active.snapshot, endedAt = active.lastActivityAt)
                ?: return@launch
            launchBackgroundIo("Failed to record idle reading session") {
                repository.recordReadingSession(session)
            }
        }
    }

    private fun resolveSessionEndTime(lastActivityAt: Long, now: Long): Long {
        if (sessionIdleTimeoutMs > 0L &&
            !isHandsFreeReadingActive() &&
            now - lastActivityAt > sessionIdleTimeoutMs
        ) {
            return lastActivityAt
        }
        return now
    }

    private fun recordReadingActivity(chapterIndex: Int, now: Long, progressPercent: Float) {
        when (val current = sessionState) {
            is ReadingSessionState.Active -> {
                sessionState = current.copy(
                    snapshot = current.snapshot.copy(endChapterIndex = chapterIndex),
                    lastActivityAt = now
                )
                scheduleSessionIdleWatchdog(now)
            }
            is ReadingSessionState.GracePaused -> {
                sessionState = current.copy(
                    snapshot = current.snapshot.copy(endChapterIndex = chapterIndex),
                    lastActivityAt = now
                )
            }
            ReadingSessionState.IdleSettled -> {
                if (isEphemeralActive || ttsState.value.isPlaying) return
                sessionState = createActiveSession(now = now, chapterIndex = chapterIndex)
                scheduleSessionIdleWatchdog(now)
                syncSessionTimerState(now)
                paceTracker.resetAnchor(now, progressPercent)
            }
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart -> Unit
        }
    }

    private fun beginReadingSessionIfReady() {
        if (isEphemeralActive || sessionState !== ReadingSessionState.PendingStart) return
        val state = _uiState.value
        if (state.contentState != BookContentState.Ready || state.chapters.isEmpty()) return
        val now = clockMillis()
        sessionState = createActiveSession(now = now, chapterIndex = state.currentChapterIndex)
        scheduleSessionIdleWatchdog(now)
        syncSessionTimerState(now)
        paceTracker.resetAnchor(now, state.currentProgressPercent)
    }

    private fun resetPendingSessionOnLoadAbort() {
        cancelSessionIdleWatchdog()
        when (val current = sessionState) {
            ReadingSessionState.Inactive -> Unit
            ReadingSessionState.PendingStart,
            ReadingSessionState.IdleSettled,
            is ReadingSessionState.Active -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState()
            }
            is ReadingSessionState.GracePaused -> {
                current.commitJob.cancel()
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState()
            }
        }
    }

    private fun updateSessionChapter(chapterIndex: Int) {
        val now = clockMillis()
        when (val current = sessionState) {
            is ReadingSessionState.Active -> {
                sessionState = current.copy(
                    snapshot = current.snapshot.copy(endChapterIndex = chapterIndex),
                    lastActivityAt = now
                )
                scheduleSessionIdleWatchdog(now)
            }
            is ReadingSessionState.GracePaused -> {
                sessionState = current.copy(
                    snapshot = current.snapshot.copy(endChapterIndex = chapterIndex),
                    lastActivityAt = now
                )
            }
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart,
            ReadingSessionState.IdleSettled -> Unit
        }
    }

    private fun buildReadingSessionOrNull(
        snapshot: ReadingSessionSnapshot,
        endedAt: Long,
        targetBookId: Long = activeBookId
    ): ReadingSession? {
        if (endedAt - snapshot.startedAt < minSessionDurationMs) return null
        return ReadingSession(
            bookId = targetBookId,
            startedAt = snapshot.startedAt,
            endedAt = endedAt,
            startChapterIndex = snapshot.startChapterIndex,
            endChapterIndex = snapshot.endChapterIndex
        )
    }

    private fun settleReadingSessionOnClear(targetBookId: Long = activeBookId): ReadingSession? {
        cancelSessionIdleWatchdog()
        val now = clockMillis()
        val (snapshotToSettle, lastActivityAt) = when (val current = sessionState) {
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart,
            ReadingSessionState.IdleSettled -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(now)
                return null
            }
            is ReadingSessionState.Active -> {
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(now)
                current.snapshot to current.lastActivityAt
            }
            is ReadingSessionState.GracePaused -> {
                current.commitJob.cancel()
                sessionState = ReadingSessionState.Inactive
                syncSessionTimerState(now)
                current.snapshot to current.lastActivityAt
            }
        }
        val endedAt = resolveSessionEndTime(lastActivityAt, now)
        return buildReadingSessionOrNull(snapshotToSettle, endedAt = endedAt, targetBookId = targetBookId)
    }

    private fun syncSessionTimerState(nowMs: Long = clockMillis()) {
        _sessionTimerState.value = when (val current = sessionState) {
            is ReadingSessionState.Active -> SessionTimerState(
                activeSessionStartedAtMs = current.snapshot.startedAt,
                pausedSessionDurationMs = 0L
            )
            is ReadingSessionState.GracePaused -> SessionTimerState(
                activeSessionStartedAtMs = null,
                pausedSessionDurationMs = (nowMs - current.snapshot.startedAt).coerceAtLeast(0L)
            )
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart,
            ReadingSessionState.IdleSettled -> SessionTimerState()
        }
    }

    private fun syncPaceBaselineIfNeeded(book: Book?, initialProgress: Float) {
        if (book == null || book.id == paceBookId) return
        paceBookId = book.id
        val isVertical = book.resolveWritingLayout(settings.value.writingMode).isVertical
        val baseline = ReaderStatusBarMath.resolveBaselineWordsPerMinute(
            language = book.language,
            bookTitle = book.title,
            isVertical = isVertical
        )
        paceTracker.reset(baseline)
        paceTracker.resetAnchor(clockMillis(), initialProgress)
        _readingWordsPerMinute.value = paceTracker.wordsPerMinute
    }

    private fun settleVisualSessionForTtsHandoff() {
        if (isEphemeralActive) return
        val session = settleReadingSessionOnClear() ?: return
        launchBackgroundIo("Failed to record reading session before TTS") {
            repository.recordReadingSession(session)
        }
    }

    private fun isNearBookCompletion(
        chapterIndex: Int,
        chapterProgress: Float,
        currentPage: Int,
        totalPages: Int,
        progressPercent: Float
    ): Boolean {
        if (progressPercent >= COMPLETED_PROGRESS_THRESHOLD) return true
        val state = _uiState.value
        if (state.chapters.isEmpty()) return false
        if (chapterIndex > effectiveEndChapterIndex) return true
        return chapterIndex == effectiveEndChapterIndex &&
            isAtChapterEnd(chapterProgress, currentPage, totalPages)
    }

    private fun tryCommitCurrentPositionOnSettle(now: Long = clockMillis()): ReadingProgress? {
        if (isEphemeralActive) return null
        val state = _uiState.value
        if (state.contentState != BookContentState.Ready || state.chapters.isEmpty()) return null
        if (state.isCurrentChapterCover) return null
        val activeWindowStart = when (val current = sessionState) {
            is ReadingSessionState.Active -> current.continuousWindowStartedAt
            is ReadingSessionState.GracePaused -> current.continuousWindowStartedAt
            else -> null
        } ?: return null
        val nearBookEnd = isNearBookCompletion(
            chapterIndex = state.currentChapterIndex,
            chapterProgress = state.currentChapterProgress,
            currentPage = state.currentPage,
            totalPages = state.totalPages,
            progressPercent = state.currentProgressPercent
        )
        val effectivePercent = if (nearBookEnd) 1f else state.currentProgressPercent
        val effectiveChapterProgress = if (nearBookEnd) 1f else state.currentChapterProgress
        val bypassContinuous = nearBookEnd && !lastNavigationWasJump
        val committed = readTracker.tryCommit(
            continuousWindowStartedAt = activeWindowStart,
            now = now,
            chapterIndex = state.currentChapterIndex,
            charOffset = state.currentCharOffset,
            chapterProgress = effectiveChapterProgress,
            progressPercent = effectivePercent,
            bypassContinuousWindow = bypassContinuous,
            minContinuousOverrideMs = if (nearBookEnd && lastNavigationWasJump) {
                ContinuousReadingTracker.JUMP_END_CONFIRM_MS
            } else {
                null
            }
        )
        return if (committed) currentReadingProgress() else null
    }

    private fun buildReadingProgress(
        targetBookId: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float
    ): ReadingProgress = ReadingProgress(
        bookId = targetBookId,
        resumeChapterIndex = chapterIndex,
        resumeCharOffset = charOffset,
        resumeChapterProgress = chapterProgress,
        resumeProgressPercent = progressPercent,
        readChapterIndex = readTracker.readChapterIndex,
        readCharOffset = readTracker.readCharOffset,
        readChapterProgress = readTracker.readChapterProgress,
        readProgressPercent = readTracker.readProgressPercent,
        completedAt = readTracker.completedAt
    )

    private fun currentReadingProgress(targetBookId: Long = activeBookId): ReadingProgress? {
        if (targetBookId <= 0L || _uiState.value.isEphemeralOnline) return null
        val state = _uiState.value
        if (state.contentState != BookContentState.Ready || state.chapters.isEmpty()) return null
        return buildReadingProgress(
            targetBookId = targetBookId,
            chapterIndex = state.currentChapterIndex,
            charOffset = state.currentCharOffset,
            chapterProgress = state.currentChapterProgress,
            progressPercent = state.currentProgressPercent
        )
    }

    private fun resetContinuousReading() {
        val now = clockMillis()
        sessionState = when (val current = sessionState) {
            is ReadingSessionState.Active -> current.copy(continuousWindowStartedAt = now)
            is ReadingSessionState.GracePaused -> current.copy(continuousWindowStartedAt = null)
            ReadingSessionState.Inactive,
            ReadingSessionState.PendingStart,
            ReadingSessionState.IdleSettled -> current
        }
    }

    private fun resolveInitialPageForChapter(
        chapterIndex: Int,
        targetChapterProgress: Float,
        isToEnd: Boolean
    ): Pair<Int, Int> {
        val cachedTotal = chapterPageCounts[chapterIndex] ?: 0
        if (cachedTotal <= 0) return 1 to 0
        val initialPage = when {
            isToEnd -> cachedTotal
            targetChapterProgress > 0f -> ((targetChapterProgress.coerceIn(0f, 1f) * (cachedTotal - 1)).roundToInt() + 1)
                .coerceIn(1, cachedTotal)
            else -> 1
        }
        return initialPage to cachedTotal
    }

    internal fun cachedChapterPageCount(chapterIndex: Int): Int? = chapterPageCounts[chapterIndex]

    private fun parseOnlineErrorFromNavAck(error: String?): ReaderOnlineErrorKind {
        val text = error.orEmpty()
        return when {
            text.contains("401") || text.contains("AUTH_REQUIRED", ignoreCase = true) ->
                ReaderOnlineErrorKind.AUTH_REQUIRED
            text.contains("429") || text.contains("RATE_LIMIT", ignoreCase = true) ->
                ReaderOnlineErrorKind.RATE_LIMITED
            text.contains("503") || text.contains("NETWORK", ignoreCase = true) ||
                text.contains("Failed to fetch", ignoreCase = true) || text.contains("timed out", ignoreCase = true) ->
                ReaderOnlineErrorKind.NETWORK_ERROR
            else -> ReaderOnlineErrorKind.UNKNOWN
        }
    }

    private fun classifyOnlineThrowable(t: Throwable): ReaderOnlineErrorKind {
        var current: Throwable? = t
        var depth = 0
        while (current != null && depth < 8) {
            when (current) {
                is ExtensionAuthRequiredException -> return ReaderOnlineErrorKind.AUTH_REQUIRED
                is ExtensionRateLimitException -> return ReaderOnlineErrorKind.RATE_LIMITED
                is IOException -> return ReaderOnlineErrorKind.NETWORK_ERROR
            }
            val next = current.cause
            if (next === current) break
            current = next
            depth++
        }
        return parseOnlineErrorFromNavAck(t.message)
    }

    private data class SeededReadySnapshot(
        val book: Book,
        val chapterCount: Int,
        val progress: ReadingProgress?,
    ) {
        fun matchesBook(candidate: Book): Boolean =
            book.fileHash == candidate.fileHash &&
                book.fileSize == candidate.fileSize &&
                book.fileLastModified == candidate.fileLastModified &&
                book.coverPath == candidate.coverPath &&
                book.title == candidate.title &&
                book.totalChapters == candidate.totalChapters
    }

    private data class SessionTimerState(
        val activeSessionStartedAtMs: Long? = null,
        val pausedSessionDurationMs: Long = 0L
    )

    private data class ReadingSessionSnapshot(
        val startedAt: Long,
        val startChapterIndex: Int,
        val endChapterIndex: Int
    )

    private sealed interface ReadingSessionState {
        data object Inactive : ReadingSessionState
        data object PendingStart : ReadingSessionState
        data object IdleSettled : ReadingSessionState
        data class Active(
            val snapshot: ReadingSessionSnapshot,
            val continuousWindowStartedAt: Long,
            val lastActivityAt: Long
        ) : ReadingSessionState
        data class GracePaused(
            val snapshot: ReadingSessionSnapshot,
            val continuousWindowStartedAt: Long?,
            val lastActivityAt: Long,
            val commitJob: Job
        ) : ReadingSessionState
    }
    // endregion
}

class ContinuousReadingTracker(
    private val minContinuousMs: Long = DEFAULT_MIN_CONTINUOUS_MS
) {
    companion object {
        const val DEFAULT_MIN_CONTINUOUS_MS = 30_000L
        const val JUMP_END_CONFIRM_MS = 8_000L
    }

    private var chapterIndex: Int = 0
    private var charOffset: Int = 0
    private var chapterProgress: Float = 0f
    private var progressPercent: Float = 0f
    private var _completedAt: Long? = null

    val readChapterIndex: Int get() = chapterIndex
    val readCharOffset: Int get() = charOffset
    val readChapterProgress: Float get() = chapterProgress
    val readProgressPercent: Float get() = progressPercent
    val completedAt: Long? get() = _completedAt

    fun restore(
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float,
        completedAt: Long? = null
    ) {
        this.chapterIndex = chapterIndex
        this.charOffset = charOffset
        this.chapterProgress = chapterProgress
        this.progressPercent = progressPercent
        this._completedAt = completedAt?.takeIf { it > 0L }
    }

    fun isContinuousReadingQualified(
        continuousWindowStartedAt: Long?,
        now: Long,
        minContinuousOverrideMs: Long? = null
    ): Boolean {
        val startedAt = continuousWindowStartedAt ?: return false
        val threshold = minContinuousOverrideMs ?: minContinuousMs
        return now - startedAt >= threshold
    }

    fun tryCommit(
        continuousWindowStartedAt: Long?,
        now: Long,
        chapterIndex: Int,
        charOffset: Int,
        chapterProgress: Float,
        progressPercent: Float,
        bypassContinuousWindow: Boolean = false,
        minContinuousOverrideMs: Long? = null
    ): Boolean {
        if (!bypassContinuousWindow &&
            !isContinuousReadingQualified(continuousWindowStartedAt, now, minContinuousOverrideMs)
        ) {
            return false
        }
        val advancesProgress = progressPercent > this.progressPercent
        val fillsMissingCompletedAt = progressPercent >= COMPLETED_PROGRESS_THRESHOLD && _completedAt == null
        if (!advancesProgress && !fillsMissingCompletedAt) return false

        if (advancesProgress) {
            this.chapterIndex = chapterIndex
            this.charOffset = charOffset
            this.chapterProgress = chapterProgress
            this.progressPercent = progressPercent
        }
        if (this.progressPercent >= COMPLETED_PROGRESS_THRESHOLD && _completedAt == null) {
            _completedAt = now.takeIf { it > 0L }
        }
        return true
    }
}
