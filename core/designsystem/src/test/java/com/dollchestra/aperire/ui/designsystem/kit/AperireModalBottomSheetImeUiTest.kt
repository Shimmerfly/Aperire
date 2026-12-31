package com.dollchestra.aperire.ui.designsystem.kit

import androidx.activity.ComponentDialog
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigationevent.DirectNavigationEventInput
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h915dp-xxhdpi")
class AperireModalBottomSheetImeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun resetImeMemoryBefore() {
        SheetImeHeightMemory.resetForTest()
    }

    @After
    fun resetImeMemoryAfter() {
        SheetImeHeightMemory.resetForTest()
    }

    @Test
    fun `AperireModalBottomSheet lifts compact sheet above IME and caps tall content within visible viewport`() {
        var hostWindowHeightPx = 0
        var contentHeightPx by mutableIntStateOf(0)
        var contentTopPx by mutableIntStateOf(0)
        var contentBottomPx by mutableIntStateOf(0)
        var tallContent by mutableStateOf(false)

        composeRule.setContent {
            hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
            AperireModalBottomSheet(
                onDismissRequest = {},
                maxHeightFraction = 0.85f,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { contentHeightPx = it.height }
                        .onGloballyPositioned { coords ->
                            val bounds = coords.boundsInRoot()
                            contentTopPx = bounds.top.toInt()
                            contentBottomPx = bounds.bottom.toInt()
                        }
                        .verticalScroll(rememberScrollState()),
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(if (tallContent) 1600.dp else 140.dp))
                }
            }
        }

        composeRule.waitForIdle()
        val baselineCompactHeight = contentHeightPx
        val baselineCompactBottom = contentBottomPx
        val imeHeightPx = 420

        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        composeRule.runOnIdle { dispatchDialogImeInset(dialog, imeBottomPx = imeHeightPx) }
        composeRule.waitForIdle()

        assertTrue("Expected positive host window height", hostWindowHeightPx > 0)
        assertTrue(
            "Compact sheet content height must stay intact (before=$baselineCompactHeight, after=$contentHeightPx)",
            abs(contentHeightPx - baselineCompactHeight) <= 4,
        )
        assertTrue(
            "Compact sheet bottom must lift by IME height (before=$baselineCompactBottom, after=$contentBottomPx)",
            abs((baselineCompactBottom - contentBottomPx) - imeHeightPx) <= 8,
        )

        composeRule.runOnIdle { tallContent = true }
        composeRule.waitForIdle()
        assertTrue("Tall content under IME must stay within top bound (top=$contentTopPx)", contentTopPx >= 0)
        assertTrue(
            "Tall content bottom must stay above IME (bottom=$contentBottomPx, host=$hostWindowHeightPx)",
            contentBottomPx <= hostWindowHeightPx - imeHeightPx + 8,
        )
    }

    @Test
    fun `AperireModalBottomSheet back gesture dismisses IME before popping drill-down stack or dismissing sheet`() {
        var visible by mutableStateOf(true)
        var backStack by mutableStateOf(listOf("Root", "Editor"))
        var dismissCount = 0
        var inputFocused by mutableStateOf(false)

        composeRule.setContent {
            NavigationBackScope(enabled = true) {
                if (visible) {
                    AperireModalBottomSheet(
                        onDismissRequest = {
                            dismissCount += 1
                            visible = false
                        },
                    ) {
                        AperireSheetDrillDownHost(
                            backStack = backStack,
                            onPop = { if (backStack.size > 1) backStack = backStack.dropLast(1) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { page ->
                            val focusRequester = remember { FocusRequester() }
                            LaunchedEffect(page) {
                                if (page == "Editor") {
                                    focusRequester.requestFocus()
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .focusRequester(focusRequester)
                                    .onFocusChanged { inputFocused = it.isFocused }
                                    .focusable(),
                            ) {
                                Text(page)
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertTrue("Expected editor content to hold focus", inputFocused)
        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        val dialogInput = DirectNavigationEventInput()
        composeRule.runOnIdle {
            dialog.navigationEventDispatcher.addInput(dialogInput)
            dispatchDialogImeInset(dialog, imeBottomPx = 420)
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { dialogInput.backCompleted() }
        composeRule.waitForIdle()
        assertFalse("First back with IME visible must clear dialog focus", inputFocused)
        assertEquals(listOf("Root", "Editor"), backStack)
        assertEquals(0, dismissCount)

        composeRule.runOnIdle { dispatchDialogImeInset(dialog, imeBottomPx = 0) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { dialogInput.backCompleted() }
        composeRule.waitForIdle()
        assertEquals(listOf("Root"), backStack)
        assertEquals(0, dismissCount)

        composeRule.runOnIdle { dialogInput.backCompleted() }
        composeRule.waitForIdle()
        assertEquals(1, dismissCount)
    }

    @Test
    fun `AperireModalBottomSheet keeps fixed sheet height constant and lifts content above IME`() {
        var hostWindowHeightPx = 0
        var sheetHeightPx by mutableIntStateOf(0)
        var contentHeightPx by mutableIntStateOf(0)
        var contentBottomPx by mutableIntStateOf(0)

        composeRule.setContent {
            hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
            AperireModalBottomSheet(
                onDismissRequest = {},
                fixedHeightFraction = 0.75f,
                modifier = Modifier.onSizeChanged { sheetHeightPx = it.height },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .onSizeChanged { contentHeightPx = it.height }
                        .onGloballyPositioned { contentBottomPx = it.boundsInRoot().bottom.toInt() },
                )
            }
        }

        composeRule.waitForIdle()
        val baselineSheetHeight = sheetHeightPx
        val baselineContentHeight = contentHeightPx
        val baselineContentBottom = contentBottomPx
        val imeHeightPx = 420

        val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
        composeRule.runOnIdle { dispatchDialogImeInset(dialog, imeBottomPx = imeHeightPx) }
        composeRule.waitForIdle()

        assertTrue("Expected positive host height", hostWindowHeightPx > 0)
        assertTrue(
            "Fixed sheet total height must stay stable (before=$baselineSheetHeight, after=$sheetHeightPx)",
            abs(sheetHeightPx - baselineSheetHeight) <= 8,
        )
        assertTrue(
            "Fixed content should shrink by IME height (before=$baselineContentHeight, after=$contentHeightPx)",
            abs((baselineContentHeight - contentHeightPx) - imeHeightPx) <= 8,
        )
        assertTrue(
            "Fixed content bottom should lift above IME (before=$baselineContentBottom, after=$contentBottomPx)",
            abs((baselineContentBottom - contentBottomPx) - imeHeightPx) <= 8,
        )
    }

    @Test
    fun `AperireModalBottomSheet with expectImeOnShow preallocates remembered IME height and releases on handoff or timeout`() {
        var hostWindowHeightPx = 0
        var sheetVisible by mutableStateOf(true)
        var expectIme by mutableStateOf(false)
        var contentBottomPx by mutableIntStateOf(0)

        composeRule.setContent {
            hostWindowHeightPx = LocalWindowInfo.current.containerSize.height
            if (sheetVisible) {
                AperireModalBottomSheet(
                    onDismissRequest = { sheetVisible = false },
                    expectImeOnShow = expectIme,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .onGloballyPositioned { contentBottomPx = it.boundsInRoot().bottom.toInt() },
                    )
                }
            }
        }

        // 1. 先记录一次真实 IME 高度（480px > 120dp）
        composeRule.waitForIdle()
        val recordedImePx = 480
        val calibrationDialog = ShadowDialog.getLatestDialog() as ComponentDialog
        composeRule.runOnIdle { dispatchDialogImeInset(calibrationDialog, imeBottomPx = recordedImePx) }
        composeRule.mainClock.advanceTimeBy(200L)
        composeRule.waitForIdle()
        assertEquals(recordedImePx, SheetImeHeightMemory.get(isLandscape = false))

        // 2. 重新以 expectImeOnShow = true 打开：在真键盘到来前（ime=0），首帧即预占 480px 一步到位
        composeRule.runOnIdle { sheetVisible = false }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            expectIme = true
            sheetVisible = true
        }
        composeRule.mainClock.advanceTimeBy(80L)
        val preallocatedBottom = contentBottomPx
        assertTrue(
            "Expected first frame to preallocate remembered IME height (bottom=$preallocatedBottom, host=$hostWindowHeightPx)",
            abs((hostWindowHeightPx - preallocatedBottom) - recordedImePx) <= 8,
        )

        // 3. 真键盘以相同高度到达并稳定：零额外长高；随后收起键盘，抽屉正常回落底边
        val liveDialog = ShadowDialog.getLatestDialog() as ComponentDialog
        composeRule.runOnIdle { dispatchDialogImeInset(liveDialog, imeBottomPx = recordedImePx) }
        composeRule.mainClock.advanceTimeBy(200L)
        assertTrue(
            "Handoff to matching live IME must keep content stationary (before=$preallocatedBottom, after=$contentBottomPx)",
            abs(contentBottomPx - preallocatedBottom) <= 4,
        )

        composeRule.mainClock.autoAdvance = true
        composeRule.runOnIdle { dispatchDialogImeInset(liveDialog, imeBottomPx = 0) }
        composeRule.waitForIdle()
        assertTrue(
            "Dismissing IME after handoff must return compact sheet to bottom (bottom=$contentBottomPx, host=$hostWindowHeightPx)",
            abs(contentBottomPx - hostWindowHeightPx) <= 8,
        )

        // 4. 外接实体键盘无软键盘场景：超时后预占自动回落至底边
        composeRule.runOnIdle { sheetVisible = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { sheetVisible = true }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        assertTrue(
            "Preallocation must collapse to bottom when no soft keyboard appears (bottom=$contentBottomPx, host=$hostWindowHeightPx)",
            abs(contentBottomPx - hostWindowHeightPx) <= 8,
        )
    }

    private fun dispatchDialogImeInset(dialog: ComponentDialog, imeBottomPx: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeBottomPx))
            .build()
        ViewCompat.dispatchApplyWindowInsets(dialog.window!!.decorView, insets)
    }
}
