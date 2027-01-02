package com.dollchestra.aperire.ui.navigation

import android.os.Looper
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigationevent.NavigationEvent
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.ui.reader.ReaderUiState
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class NavigationStateTest {

    private val defaultContext = StageTransitionContext(
        widthPx = 1080f,
        darkTheme = false,
        isRtl = false,
    )

    private lateinit var frameClock: TestFrameClock
    private lateinit var scopeJob: kotlinx.coroutines.CompletableJob
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        frameClock = TestFrameClock()
        scopeJob = SupervisorJob()
        scope = CoroutineScope(scopeJob + Dispatchers.Main + frameClock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        idleMainLooper()
    }

    private fun createHarness(
        initialReaderKeys: List<NavKey> = emptyList(),
        initialTrackMeta: ReaderTrackMeta = ReaderTrackMeta(),
        initialCoverState: Boolean = initialTrackMeta.isCoverHost && initialTrackMeta.isCoverPresentation,
        extraRegularRoutes: List<RegularRoute> = emptyList(),
        isTargetCoverReady: (Long) -> Boolean = { true },
    ): TestHarness {
        val regularBackStack = NavBackStack<NavKey>(BookshelfRoute).apply { addAll(extraRegularRoutes) }
        val readerBackStack = NavBackStack<NavKey>().apply { addAll(initialReaderKeys) }
        val stageController = AospStageTransitionController(scope = scope, emphasizedEasing = Easing { it })
        val coverController = CoverTransitionController(scope = scope, initialOpen = initialCoverState)
        val trackMetaState = mutableStateOf(initialTrackMeta)
        val state = NavigationState(
            stageController = stageController,
            coverController = coverController,
            regularBackStack = regularBackStack,
            readerBackStack = readerBackStack,
            readerTrackMetaState = trackMetaState,
            isTargetCoverReady = isTargetCoverReady,
        )
        return TestHarness(state = state, trackMetaState = trackMetaState)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drainStageFramesOnly(maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && frameClock.hasWaiters) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            steps++
        }
    }

    private fun drainStageAnimations(state: NavigationState, maxSteps: Int = 200) {
        idleMainLooper()
        var steps = 0
        while (steps < maxSteps && (frameClock.hasWaiters || state.stageController.isActive)) {
            frameClock.advanceFrame(16_000_000L)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            steps++
        }
        idleMainLooper()
    }

    @Test
    fun `initial closed state exposes clean defaults`() {
        val state = createHarness().state
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.activeRoute)
        assertNull(state.visibleRoute)
        assertFalse(state.isReaderOpen)
        assertFalse(state.isCoverPresentation)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(state.isCoverPredictiveSeeking)
        assertFalse(state.isReaderInteractive)
        assertFalse(state.isReaderTransitioningOut)
        assertTrue(state.isMainScreenTopActive)
        assertEquals(listOf(BookshelfRoute), state.visibleRegularRoutes)
        assertTrue(state.readerBackStack.isEmpty())
    }

    @Test
    fun `openReader as cover transitions Opening to Active and ignores redundant true callback`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 1L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)

        val openingState = state.readerStageState as ReaderStageState.Cover
        assertEquals(CoverFlightPhase.Opening, openingState.phase)
        assertEquals(openingState.route, state.activeRoute)
        assertEquals(openingState.route, state.visibleRoute)
        assertEquals(listOf<NavKey>(openingState.route), state.readerBackStack.toList())
        assertTrue(state.isReaderOpen)
        assertTrue(state.isCoverPresentation)
        assertTrue(state.isReaderInteractive)
        assertFalse(state.isReaderTransitioningOut)
        assertFalse(state.isMainScreenTopActive)
        assertEquals(listOf(BookshelfRoute), state.visibleRegularRoutes)

        state.onCoverChapterChanged(true)
        assertEquals(openingState, state.readerStageState)

        drainStageFramesOnly()
        assertEquals(ReaderStageState.Cover(openingState.route, CoverFlightPhase.Active), state.readerStageState)
        assertTrue(state.isCoverPresentation)
    }

    @Test
    fun `rapid cover and content toggling converges synchronously without stale snap overwrite`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 2L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        val route = state.activeRoute!!

        val content = ReaderStageState.Cover(route, CoverFlightPhase.Active, CoverFlightStyle.BookOpen3D)
        state.onCoverChapterChanged(false)
        assertEquals(content, state.readerStageState)
        assertEquals(CoverTransitionController.Mode.IdleOpen, state.coverController.mode)

        state.onCoverChapterChanged(true)
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.Active), state.readerStageState)

        state.onCoverChapterChanged(false)
        drainStageFramesOnly()
        assertEquals(content, state.readerStageState)
        assertEquals(route, state.activeRoute)
        assertTrue(state.visibleRegularRoutes.isEmpty())

        state.onCoverChapterChanged(true)
        idleMainLooper()
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.Active), state.readerStageState)
        assertTrue(state.visibleRegularRoutes.isEmpty())
        assertEquals(listOf(BookshelfRoute), state.mountedRegularRoutes)
    }

    @Test
    fun `reading past the cover closes at the actual depth and reopening retains it until pagination`() {
        val state = createHarness().state
        val source = CoverFlightSource(Rect(40f, 200f, 340f, 640f))
        val route = ReaderRoute(bookId = 7L, initialChapterIndex = 0, isOpeningAsCover = true)
        val page = ReaderUiState(
            book = Book(id = 7L, title = "Test", coverPath = "cover.jpg"),
            chapters = listOf(Chapter(7L, 0, "Cover"), Chapter(7L, 1, "One"), Chapter(7L, 2, "Two")),
        )
        state.openReader(route, defaultContext, source)
        drainStageFramesOnly()
        state.onReaderPageChanged(page) { null }
        assertEquals(0, state.bookOpenSheetCount(7L, null))

        val first = page.copy(currentChapterIndex = 1, currentPage = 1, totalPages = 2)
        state.onReaderPageChanged(first) { null }
        assertTrue(state.isBookOpen3DFlight)
        assertEquals(1, state.bookOpenSheetCount(7L, null))
        state.onReaderPageChanged(first.copy(currentPage = 2)) { null }
        assertEquals(2, state.bookOpenSheetCount(7L, null))

        val next = page.copy(currentChapterIndex = 2, currentPage = 2, totalPages = 8)
        state.onReaderPageChanged(next) { if (it == 1) 2 else null }
        assertEquals(4, state.bookOpenSheetCount(7L, null))
        state.closeReaderByClick(defaultContext)
        assertTrue(state.isBookOpen3DFlight)
        assertFalse(state.stageController.isActive)
        drainStageFramesOnly()
        assertFalse(state.isReaderOpen)

        state.openReader(route.copy(initialChapterIndex = 2, isOpeningAsCover = false), defaultContext, source)
        state.onReaderPageChanged(next.copy(currentPage = 1, totalPages = 0, currentChapterProgress = 0.2f)) { null }
        assertEquals(4, state.bookOpenSheetCount(7L, 2))
        drainStageFramesOnly()
        state.onReaderPageChanged(next) { null }
        assertEquals(4, state.bookOpenSheetCount(7L, null))
        state.onReaderPageChanged(next.copy(currentPage = 7)) { null }
        assertEquals(BookCoverTransitionDefaults.BOOK_OPEN_MAX_SHEETS, state.bookOpenSheetCount(7L, null))
        state.onReaderPageChanged(page) { null }
        assertTrue(state.isCoverPagePresentation)
    }

    @Test
    fun `non-cover open and click close drives closing content and pops readerBackStack`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 3L, initialChapterIndex = 4, isOpeningAsCover = false), defaultContext)
        val route = state.activeRoute!!

        assertEquals(ReaderStageState.Content(route), state.readerStageState)
        assertEquals(listOf<NavKey>(route), state.readerBackStack.toList())
        assertTrue(state.stageController.isActive)
        assertTrue(state.stageController.isEntering(route.stageKey()))
        assertFalse(state.isReaderTransitioningOut)
        assertEquals(listOf(BookshelfRoute), state.visibleRegularRoutes)

        drainStageAnimations(state)
        assertFalse(state.stageController.isActive)
        assertFalse(state.isReaderTransitioningOut)
        assertTrue(state.visibleRegularRoutes.isEmpty())

        state.closeReaderByClick(defaultContext)
        assertEquals(ReaderStageState.Content(route, isClosing = true), state.readerStageState)
        assertNull(state.activeRoute)
        assertEquals(route, state.visibleRoute)
        assertTrue(route in state.readerBackStack)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.stageController.isExiting(route.stageKey()))
        assertTrue(state.isReaderTransitioningOut)
        assertTrue(state.stageController.isClosing)
        assertEquals(listOf(BookshelfRoute), state.visibleRegularRoutes)

        state.closeReaderByClick(defaultContext)
        state.onCoverChapterChanged(true)
        assertEquals(ReaderStageState.Content(route, isClosing = true), state.readerStageState)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.visibleRoute)
        assertFalse(state.isReaderOpen)
        assertTrue(state.readerBackStack.isEmpty())
    }

    @Test
    fun `cover click close enters Closing phase and pops readerBackStack after transition`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 4L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        drainStageFramesOnly()
        val route = state.activeRoute!!

        state.closeReaderByClick(defaultContext)
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.Closing), state.readerStageState)
        assertNull(state.activeRoute)
        assertEquals(route, state.visibleRoute)
        assertTrue(route in state.readerBackStack)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.isReaderTransitioningOut)
        assertTrue(state.isMainScreenTopActive)

        state.onCoverChapterChanged(false)
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.Closing), state.readerStageState)

        drainStageFramesOnly()
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.visibleRoute)
        assertTrue(state.readerBackStack.isEmpty())
    }

    @Test
    fun `repeated openReader replaces previous active, closing, and suspended detail routes with unique sessionIds`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 10L, initialChapterIndex = 1, isOpeningAsCover = false), defaultContext)
        drainStageAnimations(state)
        val firstRoute = state.activeRoute!!

        state.openReader(ReaderRoute(bookId = 11L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        val secondRoute = state.activeRoute!!
        assertFalse(firstRoute in state.readerBackStack)
        assertEquals(listOf<NavKey>(secondRoute), state.readerBackStack.toList())
        assertTrue(secondRoute.sessionId > firstRoute.sessionId)

        state.closeReaderByClick(defaultContext)
        assertEquals(ReaderStageState.Cover(secondRoute, CoverFlightPhase.Closing), state.readerStageState)

        state.openReader(ReaderRoute(bookId = 12L, initialChapterIndex = 2, isOpeningAsCover = false), defaultContext)
        val thirdRoute = state.activeRoute!!
        drainStageAnimations(state)
        assertFalse(secondRoute in state.readerBackStack)
        assertEquals(listOf<NavKey>(thirdRoute), state.readerBackStack.toList())

        state.suspendReaderAndNavigate(BookDetailRoute(12L), defaultContext)
        drainStageAnimations(state)
        val detailRoute = state.regularBackStack.last()
        assertEquals(BookDetailRoute(12L), detailRoute)

        state.openReader(ReaderRoute(bookId = 13L, initialChapterIndex = 0, isOpeningAsCover = false), defaultContext)
        assertFalse(thirdRoute in state.readerBackStack)
        assertFalse(detailRoute in state.regularBackStack)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(harness.trackMeta.isSuspendedUnderRegular)
        assertEquals(listOf<NavKey>(BookshelfRoute), state.regularBackStack.toList())
        assertEquals(13L, state.activeRoute?.bookId)
    }

    @Test
    fun `suspendReaderAndNavigate preserves cover and content modes and resumes cleanly on pop`() {
        val harness = createHarness()
        val state = harness.state

        state.openReader(ReaderRoute(bookId = 20L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        drainStageFramesOnly()
        val coverRoute = state.activeRoute!!

        state.suspendReaderAndNavigate(BookDetailRoute(20L), defaultContext)
        drainStageAnimations(state)

        assertEquals(ReaderStageState.Suspended(coverRoute, isCover = true, baseRegularStackSize = 1), state.readerStageState)
        assertTrue(state.isSuspendedUnderRegular)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.isReaderTransitioningOut)
        assertTrue(harness.trackMeta.isSuspendedUnderRegular)
        assertTrue(harness.trackMeta.isCoverHost)
        assertTrue(harness.trackMeta.isCoverPresentation)
        assertEquals(2, state.regularBackStack.size)

        state.onCoverChapterChanged(false)
        state.closeReaderByClick(defaultContext)
        assertEquals(ReaderStageState.Suspended(coverRoute, isCover = true, baseRegularStackSize = 1), state.readerStageState)

        val detailRoute = state.regularBackStack.last()
        state.popBackStackByClick(defaultContext)
        drainStageAnimations(state)

        assertEquals(ReaderStageState.Cover(coverRoute, CoverFlightPhase.Active), state.readerStageState)
        assertFalse(state.isSuspendedUnderRegular)
        assertFalse(harness.trackMeta.isSuspendedUnderRegular)
        assertEquals(1, state.regularBackStack.size)
        assertFalse(detailRoute in state.regularBackStack)

        state.closeReaderByClick(defaultContext)
        drainStageFramesOnly()
        state.navigateTo(BookDetailRoute(21L), defaultContext)
        drainStageAnimations(state)
        state.openReader(ReaderRoute(bookId = 21L, initialChapterIndex = 1, isOpeningAsCover = false), defaultContext)
        drainStageAnimations(state)
        val contentRoute = state.activeRoute!!
        assertTrue(contentRoute.openedFromBookDetail)

        state.suspendReaderAndNavigate(CustomCssEditorRoute, defaultContext)
        drainStageAnimations(state)
        assertEquals(3, state.regularBackStack.size)
        assertEquals(ReaderStageState.Suspended(contentRoute, isCover = false, baseRegularStackSize = 2), state.readerStageState)
        assertFalse(state.isCoverPresentation)

        val cssRoute = state.regularBackStack.last() as RegularRoute
        val backSession = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        backSession.onStart(backEvent(progress = 0.4f, touchY = 400f))
        idleMainLooper()

        assertEquals(contentRoute.stageKey(), state.stageController.bottomKey)
        assertEquals(cssRoute.stageKey(), state.stageController.topKey)

        backSession.onCommit()
        drainStageAnimations(state)
        assertEquals(ReaderStageState.Content(contentRoute), state.readerStageState)
        assertFalse(state.isSuspendedUnderRegular)
        assertEquals(2, state.regularBackStack.size)
        assertFalse(cssRoute in state.regularBackStack)
    }

    @Test
    fun `nested regular navigation above suspended reader transitions between overlays and resumes reader only at boundary`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 25L, initialChapterIndex = 1, isOpeningAsCover = false), defaultContext)
        drainStageAnimations(state)
        val readerRoute = state.activeRoute!!

        val detailRoute = BookDetailRoute(25L)
        state.suspendReaderAndNavigate(detailRoute, defaultContext)
        assertEquals(readerRoute.stageKey(), state.stageController.bottomKey)
        assertEquals(detailRoute.stageKey(), state.stageController.topKey)
        drainStageAnimations(state)

        state.navigateTo(AccountsSettingsRoute, defaultContext)
        assertEquals(detailRoute.stageKey(), state.stageController.bottomKey)
        assertEquals(AccountsSettingsRoute.stageKey(), state.stageController.topKey)
        assertTrue(state.isOverlayRegularRoute(detailRoute))
        assertTrue(state.isOverlayRegularRoute(AccountsSettingsRoute))
        assertFalse(state.isOverlayRegularRoute(BookshelfRoute))
        assertEquals(listOf<RegularRoute>(detailRoute, AccountsSettingsRoute), state.visibleRegularRoutes)
        drainStageAnimations(state)

        val firstBack = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        firstBack.onStart(backEvent(progress = 0.5f))
        idleMainLooper()
        assertEquals(detailRoute.stageKey(), state.stageController.bottomKey)
        assertEquals(AccountsSettingsRoute.stageKey(), state.stageController.topKey)

        firstBack.onCommit()
        drainStageAnimations(state)
        assertEquals(listOf<NavKey>(BookshelfRoute, detailRoute), state.regularBackStack.toList())
        assertTrue(state.isSuspendedUnderRegular)

        state.popBackStackByClick(defaultContext)
        assertEquals(readerRoute.stageKey(), state.stageController.bottomKey)
        assertEquals(detailRoute.stageKey(), state.stageController.topKey)
        drainStageAnimations(state)

        assertEquals(ReaderStageState.Content(readerRoute), state.readerStageState)
        assertFalse(state.isSuspendedUnderRegular)
        assertEquals(listOf<NavKey>(BookshelfRoute), state.regularBackStack.toList())
    }

    @Test
    fun `cover predictive back cancel restores Active and commit closes and pops readerBackStack`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 30L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        drainStageFramesOnly()
        val route = state.activeRoute!!

        val cancelSession = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        cancelSession.onStart(backEvent(progress = 0.35f))
        idleMainLooper()

        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.PredictiveBack), state.readerStageState)
        assertTrue(state.isCoverPredictiveSeeking)
        assertTrue(state.isCoverPresentation)
        assertFalse(state.isReaderInteractive)
        assertTrue(state.isReaderTransitioningOut)
        assertFalse(state.isMainScreenTopActive)

        state.onCoverChapterChanged(false)
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.PredictiveBack), state.readerStageState)

        cancelSession.onCancel()
        drainStageFramesOnly()
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.Active), state.readerStageState)
        assertFalse(state.isCoverPredictiveSeeking)
        assertTrue(route in state.readerBackStack)

        val commitSession = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        commitSession.onStart(backEvent(progress = 0.25f))
        commitSession.onProgress(backEvent(progress = 0.65f))
        idleMainLooper()
        assertEquals(ReaderStageState.Cover(route, CoverFlightPhase.PredictiveBack), state.readerStageState)

        commitSession.onCommit()
        drainStageFramesOnly()
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertNull(state.visibleRoute)
        assertTrue(state.readerBackStack.isEmpty())
    }

    @Test
    fun `content predictive back handles cancel, commit, and click fallback`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 40L, initialChapterIndex = 2, isOpeningAsCover = false), defaultContext)
        drainStageAnimations(state)
        val route = state.activeRoute!!

        val cancelSession = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        cancelSession.onStart(backEvent(progress = 0.3f))
        idleMainLooper()
        assertTrue(state.stageController.isActive)
        assertTrue(state.stageController.isExiting(route.stageKey()))
        assertTrue(state.isReaderTransitioningOut)

        cancelSession.onCancel()
        idleMainLooper()
        assertTrue(state.isReaderTransitioningOut)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Content(route), state.readerStageState)
        assertFalse(state.stageController.isExiting(route.stageKey()))
        assertFalse(state.isReaderTransitioningOut)
        assertTrue(route in state.readerBackStack)

        val commitSession = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        commitSession.onStart(backEvent(progress = 0.5f))
        idleMainLooper()
        commitSession.onCommit()
        idleMainLooper()
        assertEquals(ReaderStageState.Content(route, isClosing = true), state.readerStageState)
        assertTrue(state.stageController.isClosing)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertTrue(state.readerBackStack.isEmpty())

        state.openReader(ReaderRoute(bookId = 41L, initialChapterIndex = 1, isOpeningAsCover = false), defaultContext)
        drainStageAnimations(state)
        val fallbackRoute = state.activeRoute!!
        val fallbackSession = state.beginPredictiveBack(IntSize(1080, 2400), 3f, false, 48f, false)!!
        fallbackSession.onCommit()
        idleMainLooper()
        assertEquals(ReaderStageState.Content(fallbackRoute, isClosing = true), state.readerStageState)

        drainStageAnimations(state)
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertTrue(state.readerBackStack.isEmpty())
    }

    @Test
    fun `process death restoration preserves track metadata across cover, suspended detail, and orphan cleanup`() {
        val coverRoute = ReaderRoute(bookId = 50L, initialChapterIndex = 0, isOpeningAsCover = true, sessionId = 1)
        val coverHarness = createHarness(
            initialReaderKeys = listOf(coverRoute),
            initialTrackMeta = ReaderTrackMeta(nextSessionId = 2, isCoverHost = true, isCoverPresentation = true),
        )
        assertEquals(ReaderStageState.Cover(coverRoute, CoverFlightPhase.Active), coverHarness.state.readerStageState)
        assertTrue(coverHarness.state.isReaderInCoverHost)
        assertTrue(coverHarness.state.isCoverPresentation)
        assertEquals(CoverTransitionController.Mode.IdleOpen, coverHarness.state.coverController.mode)

        val suspendedCoverHarness = createHarness(
            initialReaderKeys = listOf(coverRoute),
            initialTrackMeta = ReaderTrackMeta(
                nextSessionId = 2,
                isSuspendedUnderRegular = true,
                isCoverHost = true,
                isCoverPresentation = true,
            ),
            extraRegularRoutes = listOf(BookDetailRoute(50L)),
        )
        val suspendedState = suspendedCoverHarness.state.readerStageState as ReaderStageState.Suspended
        assertTrue(suspendedState.isCover)
        assertEquals(1, suspendedState.baseRegularStackSize)
        suspendedCoverHarness.state.popBackStackByClick(defaultContext)
        drainStageAnimations(suspendedCoverHarness.state)
        assertEquals(ReaderStageState.Cover(coverRoute, CoverFlightPhase.Active), suspendedCoverHarness.state.readerStageState)

        val suspendedContentHarness = createHarness(
            initialReaderKeys = listOf(coverRoute),
            initialTrackMeta = ReaderTrackMeta(
                nextSessionId = 2,
                isSuspendedUnderRegular = true,
                isCoverHost = true,
                isCoverPresentation = false,
            ),
            extraRegularRoutes = listOf(BookDetailRoute(50L)),
        )
        val suspendedContent = suspendedContentHarness.state.readerStageState as ReaderStageState.Suspended
        assertFalse(suspendedContent.isCover)
        assertEquals(CoverTransitionController.Mode.IdleClosed, suspendedContentHarness.state.coverController.mode)

        val contentRoute = ReaderRoute(bookId = 51L, initialChapterIndex = 3, isOpeningAsCover = false, sessionId = 3)
        val contentHarness = createHarness(
            initialReaderKeys = listOf(contentRoute),
            initialTrackMeta = ReaderTrackMeta(nextSessionId = 4),
        )
        assertEquals(ReaderStageState.Content(contentRoute), contentHarness.state.readerStageState)
        assertFalse(contentHarness.state.isReaderInCoverHost)

        val invalidHarness = createHarness(
            initialReaderKeys = listOf(BookshelfRoute),
            initialTrackMeta = ReaderTrackMeta(
                nextSessionId = 7,
                isSuspendedUnderRegular = true,
                isCoverHost = true,
                isCoverPresentation = true,
            ),
        )
        assertEquals(ReaderStageState.Closed, invalidHarness.state.readerStageState)
        assertTrue(invalidHarness.state.readerBackStack.isEmpty())
        assertEquals(ReaderTrackMeta(nextSessionId = 7), invalidHarness.trackMeta)

        val orphanHarness = createHarness(
            initialReaderKeys = emptyList(),
            initialTrackMeta = ReaderTrackMeta(nextSessionId = 9, isSuspendedUnderRegular = true, isCoverHost = true),
        )
        assertEquals(ReaderStageState.Closed, orphanHarness.state.readerStageState)
        assertEquals(ReaderTrackMeta(nextSessionId = 9), orphanHarness.trackMeta)

        val original = ReaderTrackMeta(
            nextSessionId = 12,
            isSuspendedUnderRegular = true,
            suspendedBaseRegularStackSize = 2,
            isCoverHost = true,
            isCoverPresentation = false,
        )
        val saved = with(ReaderTrackMeta.Saver) { SaverScope { true }.save(original) }!!
        assertEquals(original, ReaderTrackMeta.Saver.restore(saved))
    }

    @Test
    fun `openReader as cover holds flight overlay until target cover anchor reports ready`() {
        var targetReady = false
        val state = createHarness(isTargetCoverReady = { targetReady }).state
        state.openReader(ReaderRoute(bookId = 61L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        val openingState = state.readerStageState as ReaderStageState.Cover

        // 推进至弹簧收敛到 1.0，但目标封面尚未就绪，应继续保持飞书层可见避免交接黑闪。
        idleMainLooper()
        var steps = 0
        while (steps < 25 && state.coverController.expandProgress < 1f && frameClock.hasWaiters) {
            frameClock.advanceFrame(16_000_000L)
            idleMainLooper()
            steps += 1
        }
        assertEquals(openingState, state.readerStageState)
        assertTrue(state.isCoverFlightActive)
        assertEquals(1f, state.coverController.expandProgress, 0.001f)

        // 目标封面就绪后，下一帧即刻平稳完成交接进入 Active。
        targetReady = true
        drainStageFramesOnly()
        assertEquals(ReaderStageState.Cover(openingState.route, CoverFlightPhase.Active), state.readerStageState)
        assertFalse(state.isCoverFlightActive)
    }

    @Test
    fun `disposeAll cancels animations without wiping persisted NavBackStacks`() {
        val state = createHarness().state
        state.openReader(ReaderRoute(bookId = 60L, initialChapterIndex = 0, isOpeningAsCover = true), defaultContext)
        val openedRoute = state.visibleRoute!!

        state.disposeAll()
        idleMainLooper()

        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertEquals(listOf<NavKey>(openedRoute), state.readerBackStack.toList())
        assertEquals(listOf<NavKey>(BookshelfRoute), state.regularBackStack.toList())
    }

    @Test
    fun `openReader with source rect uses BookOpen3D style, stays across chapter changes, and supports predictive back`() {
        val state = createHarness().state
        val source = CoverFlightSource(Rect(40f, 200f, 340f, 640f), rotationZ = -2f)
        state.openReader(
            route = ReaderRoute(bookId = 77L, initialChapterIndex = 5, isOpeningAsCover = false),
            context = defaultContext,
            coverSource = source,
        )

        val openingState = state.readerStageState as ReaderStageState.Cover
        assertEquals(CoverFlightPhase.Opening, openingState.phase)
        assertEquals(CoverFlightStyle.BookOpen3D, openingState.flightStyle)
        assertFalse(openingState.route.openedFromBookDetail)
        assertTrue(state.isBookOpen3DFlight)
        assertFalse(state.isCoverPagePresentation)
        assertEquals(source, state.activeCoverSourceSnapshot)

        drainStageFramesOnly()
        val activeState = state.readerStageState as ReaderStageState.Cover
        assertEquals(CoverFlightPhase.Active, activeState.phase)
        assertEquals(CoverFlightStyle.BookOpen3D, activeState.flightStyle)

        // Chapter changes do not drop BookOpen3D host so closing still flips the cover shut back to shelf.
        state.onCoverChapterChanged(false)
        assertEquals(activeState, state.readerStageState)

        // Predictive back drives CoverFlightPhase.PredictiveBack -> Closing -> Closed.
        val session = state.beginReaderPredictiveBack(
            size = IntSize(1080, 2400),
            density = 3f,
            isRtl = false,
            cornerRadius = 0f,
            darkTheme = false,
        )
        assertTrue(session != null)
        session!!.onProgress(backEvent(0.4f))
        assertEquals(
            ReaderStageState.Cover(activeState.route, CoverFlightPhase.PredictiveBack, CoverFlightStyle.BookOpen3D),
            state.readerStageState,
        )
        session.onCommit()
        drainStageFramesOnly()
        assertEquals(ReaderStageState.Closed, state.readerStageState)
        assertTrue(state.readerBackStack.isEmpty())
    }
}

private fun backEvent(
    progress: Float,
    touchY: Float = 500f,
    swipeEdge: Int = NavigationEvent.EDGE_LEFT,
): NavigationEvent = NavigationEvent(
    swipeEdge = swipeEdge,
    progress = progress,
    touchX = 10f,
    touchY = touchY,
)

private data class TestHarness(
    val state: NavigationState,
    val trackMetaState: MutableState<ReaderTrackMeta>,
) {
    val trackMeta: ReaderTrackMeta get() = trackMetaState.value
}

private class TestFrameClock : MonotonicFrameClock {
    private data class FrameWaiter<R>(
        val onFrame: (Long) -> R,
        val continuation: CancellableContinuation<R>,
    )

    private val waiters = ArrayDeque<FrameWaiter<*>>()
    var frameTimeNanos: Long = 0L
        private set

    val hasWaiters: Boolean get() = waiters.isNotEmpty()

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        suspendCancellableCoroutine { cont ->
            val waiter = FrameWaiter(onFrame, cont)
            waiters.addLast(waiter)
            cont.invokeOnCancellation { waiters.remove(waiter) }
        }

    fun advanceFrame(stepNanos: Long) {
        frameTimeNanos += stepNanos
        val batch = ArrayList<FrameWaiter<*>>(waiters.size)
        while (waiters.isNotEmpty()) batch.add(waiters.removeFirst())
        batch.forEach { deliver(it, frameTimeNanos) }
    }

    private fun <R> deliver(waiter: FrameWaiter<R>, timeNanos: Long) {
        if (waiter.continuation.isActive) {
            val result = runCatching { waiter.onFrame(timeNanos) }
            waiter.continuation.resumeWith(result)
        }
    }
}
