package com.dollchestra.aperire.ui.reader.engine

import android.graphics.Rect
import com.dollchestra.aperire.domain.reader.PageTurnAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
class NativePageTurnControllerTest {

    private class FakeHost : NativePageTurnHost {
        override var currentAnimation: PageTurnAnimation = PageTurnAnimation.Cover
        override var isPagedMode: Boolean = true
        override var isRtlProgression: Boolean = false
        override var isCaptureAllowed: Boolean = true
        override var isAtFirstPageInChapter: Boolean = false
        override var isAtLastPageInChapter: Boolean = true
        override var density: Float = 3f
        override var webView: ReaderWebView? = null

        var canCrossForward: Boolean = true
        var canCrossBackward: Boolean = true
        var boundaryReturnValue: Boolean = true

        val webTurns = mutableListOf<Triple<Boolean, Boolean, Boolean>>()
        val chapterTurns = mutableListOf<Boolean>()
        val reverts = mutableListOf<Pair<Int, Boolean>>()
        var hapticCount: Int = 0

        override fun canNativeChapterTurn(forward: Boolean): Boolean =
            if (forward) canCrossForward else canCrossBackward

        override fun turnWebPage(forward: Boolean, instant: Boolean, silent: Boolean) {
            webTurns.add(Triple(forward, instant, silent))
        }

        override fun onChapterBoundaryTurn(forward: Boolean): Boolean {
            chapterTurns.add(forward)
            return boundaryReturnValue
        }

        override fun onRevertChapterTurn(chapterIndex: Int, toEnd: Boolean): Boolean {
            reverts.add(chapterIndex to toEnd)
            return true
        }

        override fun performTurnHaptic() {
            hapticCount += 1
        }
    }

    private lateinit var scope: CoroutineScope
    private lateinit var host: FakeHost
    private lateinit var controller: NativePageTurnController

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        host = FakeHost()
        controller = NativePageTurnController(scope, host)
    }

    @After
    fun tearDown() {
        controller.dispose()
        scope.cancel()
    }

    @Test
    fun snapshotRejectsPartialPageDuringWindowTransition() {
        val key = PageSnapshotKey(18, 6, 7, 0, width = 1200, height = 2600)
        assertNull(key.fullPageRect(1200, 200, 1344, 2992))
        assertNull(key.fullPageRect(-1, 200, 1344, 2992))
        assertNull(key.fullPageRect(72, -1, 1344, 2992))
        assertNull(key.fullPageRect(72, 393, 1344, 2992))
        assertEquals(Rect(72, 200, 1272, 2800), key.fullPageRect(72, 200, 1344, 2992))
        assertEquals(Rect(0, 0, 1200, 2600), key.fullPageRect(0, 0, 1200, 2600))
    }

    @Test
    fun rapidReverseDragWithoutSnapshot_commitsOnlyOnReleaseAndHonorsCancellation() {
        host.currentAnimation = PageTurnAnimation.Curl
        host.isAtLastPageInChapter = false
        controller.onPageVisualSettled(chapterIndex = 1, currentPage = 3, totalPages = 5)
        val view = ReaderWebView(RuntimeEnvironment.getApplication())
        host.webView = view
        try {
            view.right = 1080
            view.bottom = 2400
            assertEquals(1080, view.width)
            assertEquals(2400, view.height)
            assertTrue(controller.beginDrag(false, 80f, 400f, 180f, 400f))
            controller.updateDrag(800f, 400f)
            controller.endDrag(960f, 400f, 3000f, cancelled = true)
            assertTrue(host.webTurns.isEmpty())

            assertTrue(controller.beginDrag(false, 80f, 400f, 180f, 400f))
            assertTrue(host.webTurns.isEmpty())
            controller.endDrag(960f, 400f, 3000f, cancelled = false)
            assertEquals(listOf(false), host.webTurns.map { it.first })
            assertTrue(host.chapterTurns.isEmpty())
        } finally {
            host.webView = null
            view.destroy()
        }
    }

    @Test
    fun programmaticBoundaryTurn_fallsBackToDirectChapterTurnWhenNoneOrCoverTarget() {
        controller.onPageVisualSettled(chapterIndex = 1, currentPage = 5, totalPages = 5)
        host.currentAnimation = PageTurnAnimation.None

        controller.requestProgrammaticTurn(forward = true)

        assertEquals(listOf(true), host.chapterTurns)
        assertTrue(host.webTurns.isEmpty())
        assertNull(controller.activeTransition)
        assertFalse(controller.consumeSelfInitiatedChapterSeek())

        host.chapterTurns.clear()
        host.currentAnimation = PageTurnAnimation.Cover
        host.isAtFirstPageInChapter = true
        host.isAtLastPageInChapter = false
        host.canCrossBackward = false

        controller.requestProgrammaticTurn(forward = false)

        assertEquals(listOf(false), host.chapterTurns)
        assertNull(controller.activeTransition)
    }

    @Test
    fun programmaticTurn_inSlideMidChapter_usesNativeSnapshotAndFallsBackWithoutWebView() {
        host.currentAnimation = PageTurnAnimation.Slide
        host.isAtFirstPageInChapter = false
        host.isAtLastPageInChapter = false
        controller.onPageVisualSettled(chapterIndex = 1, currentPage = 2, totalPages = 5)

        controller.requestProgrammaticTurn(forward = true)

        assertEquals(listOf(Triple(true, false, false)), host.webTurns)
        assertTrue(host.chapterTurns.isEmpty())
        assertNull(controller.activeTransition)
    }

    @Test
    fun programmaticBoundaryTurn_withoutWebView_fallsBackDirectlyToChapterTurn() {
        host.currentAnimation = PageTurnAnimation.Curl
        host.isAtLastPageInChapter = true
        controller.onPageVisualSettled(chapterIndex = 2, currentPage = 4, totalPages = 4)

        controller.requestProgrammaticTurn(forward = true)

        assertEquals(listOf(true), host.chapterTurns)
        assertTrue(host.webTurns.isEmpty())
    }

    @Test
    fun consumeSelfInitiatedChapterSeek_defaultsFalseAndResetsOnCancel() {
        assertFalse(controller.consumeSelfInitiatedChapterSeek())
        controller.cancelAndClear()
        assertFalse(controller.consumeSelfInitiatedChapterSeek())
    }
}
