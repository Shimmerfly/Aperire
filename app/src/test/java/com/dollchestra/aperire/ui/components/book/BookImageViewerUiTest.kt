package com.dollchestra.aperire.ui.components.book

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ApplicationProvider
import com.dollchestra.aperire.R
import com.dollchestra.aperire.ui.designsystem.theme.AperireTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class BookImageViewerUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun coverToolbarReturnsOnCancelAndContinuesFromReleaseOnCommit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val close = composeRule.onNodeWithContentDescription(context.getString(R.string.reader_image_viewer_close))
        val image = Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888).asImageBitmap()
        val anchor = BookImageAnchor(Rect(20f, 80f, 220f, 380f), placeholder = image)
        val input = DirectNavigationEventInput()
        lateinit var owner: NavigationEventDispatcherOwner
        var dismissals = 0
        composeRule.setContent {
            AperireTheme {
                owner = checkNotNull(LocalNavigationEventDispatcherOwner.current)
                BookImageViewer(
                    preview = BookImagePreview(BOOK_COVER_VIRTUAL_URL),
                    initialSourceAnchor = anchor,
                    onLoadImageBytes = null,
                    onDismiss = { dismissals++ },
                )
            }
        }

        fun toolbarBottom() = close.fetchSemanticsNode().boundsInRoot.bottom
        val resting = toolbarBottom()
        composeRule.runOnIdle {
            owner.navigationEventDispatcher.addInput(input)
            input.backStarted(NavigationEvent(progress = 0.1f))
            input.backProgressed(NavigationEvent(progress = 0.2f))
        }
        assertTrue(toolbarBottom() < resting)
        composeRule.runOnIdle { input.backCancelled() }
        assertEquals(resting, toolbarBottom(), 1f)
        assertEquals(0, dismissals)

        composeRule.runOnIdle {
            input.backStarted(NavigationEvent(progress = 0.1f))
            input.backProgressed(NavigationEvent(progress = 0.6f))
        }
        val released = toolbarBottom()
        assertTrue(released < resting)
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { input.backCompleted() }
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(toolbarBottom() <= released + 1f)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(1, dismissals)
    }
}
