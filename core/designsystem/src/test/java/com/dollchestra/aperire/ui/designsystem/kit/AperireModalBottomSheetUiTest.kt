package com.dollchestra.aperire.ui.designsystem.kit

import androidx.activity.ComponentDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.navigationevent.findViewTreeNavigationEventDispatcherOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireModalBottomSheetUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `AperireModalBottomSheet inside NavigationBackScope binds to dialog owner and dismisses on back gesture`() {
        var visible by mutableStateOf(true)
        var dismissCount = 0
        var localOwnerInSheet: NavigationEventDispatcherOwner? = null
        var viewTreeOwnerInSheet: NavigationEventDispatcherOwner? = null

        composeRule.setContent {
            NavigationBackScope(enabled = true) {
                if (visible) {
                    AperireModalBottomSheet(
                        onDismissRequest = {
                            dismissCount += 1
                            visible = false
                        },
                    ) {
                        localOwnerInSheet = LocalNavigationEventDispatcherOwner.current
                        viewTreeOwnerInSheet = LocalView.current.findViewTreeNavigationEventDispatcherOwner()
                        Text("Custom Cover Sheet")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as? ComponentDialog
        assertNotNull("Expected ModalBottomSheet to show a ComponentDialog", dialog)
        assertSame(
            "ModalBottomSheet must resolve LocalNavigationEventDispatcherOwner to its own dialog window",
            viewTreeOwnerInSheet,
            localOwnerInSheet,
        )

        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dialog!!.navigationEventDispatcher.addInput(dialogInput)
            dialogInput.backCompleted()
        }
        composeRule.waitForIdle()

        assertEquals(1, dismissCount)
    }

    @Test
    fun `AperireModalBottomSheet respects dismissible toggle on back gesture inside NavigationBackScope`() {
        var visible by mutableStateOf(true)
        var dismissible by mutableStateOf(false)
        var dismissCount = 0

        composeRule.setContent {
            NavigationBackScope(enabled = true) {
                if (visible) {
                    AperireModalBottomSheet(
                        onDismissRequest = {
                            dismissCount += 1
                            visible = false
                        },
                        dismissible = dismissible,
                    ) {
                        Text("Busy Cover Sheet")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dialog.navigationEventDispatcher.addInput(dialogInput)
            dialogInput.backCompleted()
        }
        composeRule.waitForIdle()
        assertEquals("Non-dismissible sheet should ignore back gesture", 0, dismissCount)

        composeRule.runOnIdle { dismissible = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { dialogInput.backCompleted() }
        composeRule.waitForIdle()
        assertEquals("Dismissible sheet should close on back gesture", 1, dismissCount)
    }

    @Test
    fun `AperireDialog inside NavigationBackScope dismisses on dialog back press`() {
        var visible by mutableStateOf(true)
        var dismissCount = 0

        composeRule.setContent {
            NavigationBackScope(enabled = true) {
                if (visible) {
                    AperireDialog(
                        title = "Confirm",
                        onDismissRequest = {
                            dismissCount += 1
                            visible = false
                        },
                        confirmButton = {
                            AperireDialogConfirmButton(text = "OK", onClick = {})
                        },
                    ) {
                        Text("Body")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dialog.navigationEventDispatcher.addInput(dialogInput)
            dialogInput.backCompleted()
        }
        composeRule.waitForIdle()
        if (dismissCount == 0) {
            composeRule.runOnIdle { dialog.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
        }

        assertEquals(1, dismissCount)
    }

    @Test
    fun `ScopedNavigationBackHandler inside modal dialog ignores disabled parent window scope`() {
        var dialogBackCount = 0

        composeRule.setContent {
            NavigationBackScope(enabled = false) {
                AperireModalBottomSheet(
                    onDismissRequest = {},
                ) {
                    val state = rememberNavigationEventState(NavigationEventInfo.None)
                    ScopedNavigationBackHandler(
                        state = state,
                        isBackEnabled = true,
                        onBackComplete = { dialogBackCount += 1 },
                    )
                    Text("Scoped Dialog Content")
                }
            }
        }

        composeRule.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dialog.navigationEventDispatcher.addInput(dialogInput)
            dialogInput.backCompleted()
        }
        composeRule.waitForIdle()

        assertEquals(1, dialogBackCount)
    }

    @Test
    fun `AperireModalBottomSheet caps tall scrollable content to maxHeightFraction and anchors to bottom`() {
        var hostWindowHeightPx = 0
        var dialogWindowHeightPx = 0
        var sheetHeightPx by mutableIntStateOf(0)
        var contentTopPx by mutableIntStateOf(0)
        var contentBottomPx by mutableIntStateOf(0)

        composeRule.setContent {
            hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
            AperireModalBottomSheet(
                onDismissRequest = {},
                modifier = Modifier.onSizeChanged { sheetHeightPx = it.height },
            ) {
                dialogWindowHeightPx = LocalWindowInfo.current.containerSize.height
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInRoot()
                            contentTopPx = bounds.top.toInt()
                            contentBottomPx = bounds.bottom.toInt()
                        }
                        .verticalScroll(rememberScrollState()),
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(1600.dp))
                }
            }
        }

        composeRule.waitForIdle()
        assertTrue("Expected positive host window height", hostWindowHeightPx > 0)
        assertTrue("Expected sheet to be measured", sheetHeightPx > 0)
        val maxAllowedPx = (hostWindowHeightPx * 0.75f).toInt() + 2
        assertTrue(
            "Expected sheet height ($sheetHeightPx px) <= 75% of host height ($maxAllowedPx px)",
            sheetHeightPx <= maxAllowedPx,
        )
        assertTrue(
            "Expected tall sheet content top ($contentTopPx px) below top 25% scrim",
            contentTopPx >= (dialogWindowHeightPx * 0.25f).toInt() - 2,
        )
        assertTrue(
            "Expected tall sheet content bottom ($contentBottomPx px) anchored at dialog bottom ($dialogWindowHeightPx px)",
            kotlin.math.abs(contentBottomPx - dialogWindowHeightPx) <= 2,
        )
    }

    @Test
    fun `AperireModalBottomSheet wraps compact content and anchors to bottom`() {
        var hostWindowHeightPx = 0
        var dialogWindowHeightPx = 0
        var sheetHeightPx by mutableIntStateOf(0)
        var contentTopPx by mutableIntStateOf(0)
        var contentBottomPx by mutableIntStateOf(0)

        composeRule.setContent {
            hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
            AperireModalBottomSheet(
                onDismissRequest = {},
                modifier = Modifier.onSizeChanged { sheetHeightPx = it.height },
            ) {
                dialogWindowHeightPx = LocalWindowInfo.current.containerSize.height
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInRoot()
                            contentTopPx = bounds.top.toInt()
                            contentBottomPx = bounds.bottom.toInt()
                        },
                )
            }
        }

        composeRule.waitForIdle()
        assertTrue("Expected positive host window height", hostWindowHeightPx > 0)
        assertTrue("Expected sheet to be measured", sheetHeightPx > 0)
        val halfWindowPx = (hostWindowHeightPx * 0.5f).toInt()
        assertTrue(
            "Expected compact sheet height ($sheetHeightPx px) < 50% of host height ($halfWindowPx px)",
            sheetHeightPx < halfWindowPx,
        )
        assertTrue(
            "Expected compact sheet content top ($contentTopPx px) in lower half of window ($halfWindowPx px)",
            contentTopPx > halfWindowPx,
        )
        assertTrue(
            "Expected compact sheet content bottom ($contentBottomPx px) anchored at dialog bottom ($dialogWindowHeightPx px)",
            kotlin.math.abs(contentBottomPx - dialogWindowHeightPx) <= 2,
        )
    }

    @Test
    fun `AperireModalBottomSheet honors fixedHeightFraction and anchors to bottom`() {
        var hostWindowHeightPx = 0
        var dialogWindowHeightPx = 0
        var sheetHeightPx by mutableIntStateOf(0)
        var contentBottomPx by mutableIntStateOf(0)

        composeRule.setContent {
            hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
            AperireModalBottomSheet(
                onDismissRequest = {},
                fixedHeightFraction = 0.72f,
                modifier = Modifier.onSizeChanged { sheetHeightPx = it.height },
            ) {
                dialogWindowHeightPx = LocalWindowInfo.current.containerSize.height
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onGloballyPositioned { coords ->
                            contentBottomPx = coords.boundsInRoot().bottom.toInt()
                        },
                )
            }
        }

        composeRule.waitForIdle()
        val expectedHeightPx = (hostWindowHeightPx * 0.72f).toInt()
        assertTrue(
            "Expected fixed-height sheet ($sheetHeightPx px) near 72% of host height ($expectedHeightPx px)",
            kotlin.math.abs(sheetHeightPx - expectedHeightPx) <= 8,
        )
        assertTrue(
            "Expected fixed-height sheet bottom ($contentBottomPx px) anchored at dialog bottom ($dialogWindowHeightPx px)",
            kotlin.math.abs(contentBottomPx - dialogWindowHeightPx) <= 2,
        )
    }

    @Test
    fun `AperireModalBottomSheet routes sub-page back when dismissOnBackPress is false then dismisses`() {
        var visible by mutableStateOf(true)
        var onSubPage by mutableStateOf(true)
        var dismissCount = 0

        composeRule.setContent {
            NavigationBackScope(enabled = true) {
                if (visible) {
                    AperireModalBottomSheet(
                        onDismissRequest = {
                            dismissCount += 1
                            visible = false
                        },
                        dismissOnBackPress = !onSubPage,
                    ) {
                        val subPageState = rememberNavigationEventState(NavigationEventInfo.None)
                        ScopedNavigationBackHandler(
                            state = subPageState,
                            isBackEnabled = onSubPage,
                            onBackComplete = { onSubPage = false },
                        )
                        Text(if (onSubPage) "SubPage" else "MainPage")
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dialog.navigationEventDispatcher.addInput(dialogInput)
            dialogInput.backCompleted()
        }
        composeRule.waitForIdle()
        assertFalse("First back gesture should pop sub-page", onSubPage)
        assertEquals("First back gesture must not dismiss sheet", 0, dismissCount)

        composeRule.runOnIdle { dialogInput.backCompleted() }
        composeRule.waitForIdle()
        assertEquals("Second back gesture should dismiss sheet", 1, dismissCount)
    }

    @Test
    fun `AperireModalBottomSheet clears SliderPeekController on dispose`() {
        var visible by mutableStateOf(true)
        val peekController = SliderPeekController()
        val token = Any()

        composeRule.setContent {
            if (visible) {
                AperireModalBottomSheet(
                    onDismissRequest = { visible = false },
                    peekController = peekController,
                ) {
                    Text("Peekable Sheet")
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle { peekController.beginPeek(token) }
        composeRule.waitForIdle()
        assertTrue(peekController.isPeeking)

        composeRule.runOnIdle { visible = false }
        composeRule.waitForIdle()
        assertFalse("Disposing modal sheet must clear active slider peek state", peekController.isPeeking)
    }
}
