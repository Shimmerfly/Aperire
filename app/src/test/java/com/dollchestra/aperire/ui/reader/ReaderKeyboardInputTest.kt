package com.dollchestra.aperire.ui.reader

import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import com.dollchestra.aperire.domain.reader.KeyShortcutBinding
import com.dollchestra.aperire.domain.reader.ReaderKeyCodes
import com.dollchestra.aperire.domain.reader.ReaderShortcutAction
import com.dollchestra.aperire.ui.reader.engine.resolveCoverWheelForward
import com.dollchestra.aperire.ui.reader.settings.formatKeyShortcutLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderKeyboardInputTest {

    @Test
    fun immersiveMode_mapsArrowsPageKeysSpaceAndVimKeys_respectingRtl() {
        assertEquals(
            ReaderKeyAction.NextPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.PrevPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = true,
            )
        )
        assertEquals(
            ReaderKeyAction.NextPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_LEFT,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = true,
            )
        )
        assertEquals(
            ReaderKeyAction.NextPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_SPACE,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.PrevPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_SPACE,
                isShiftPressed = true,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.NextPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_PAGE_DOWN,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.PrevPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_K,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
    }

    @Test
    fun immersiveMode_mapsChapterControlsAndShortcuts_andIgnoresAltMeta() {
        assertEquals(
            ReaderKeyAction.NextChapter,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_RIGHT_BRACKET,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.PrevChapter,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
                isShiftPressed = false,
                isCtrlPressed = true,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = true,
            )
        )
        assertEquals(
            ReaderKeyAction.OpenSearch,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_F,
                isShiftPressed = false,
                isCtrlPressed = true,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.ToggleControls,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_M,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
        assertNull(
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_ESCAPE,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
                hasActiveSearchInspecting = false,
            )
        )
        assertEquals(
            ReaderKeyAction.DismissOverlay,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_ESCAPE,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
                hasActiveSearchInspecting = true,
            )
        )
        assertNull(
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = true,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
            )
        )
    }

    @Test
    fun nonImmersiveScopes_restrictInterceptionToSafeOverlayAndSelectionKeys() {
        assertNull(
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_DPAD_RIGHT,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Controls,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.ToggleControls,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_M,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Controls,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.CopySelection,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_C,
                isShiftPressed = false,
                isCtrlPressed = true,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.TextSelection,
                isRtlProgression = false,
            )
        )
        assertNull(
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_SPACE,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Overlay,
                isRtlProgression = false,
            )
        )
        assertEquals(
            ReaderKeyAction.DismissOverlay,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_ESCAPE,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Overlay,
                isRtlProgression = false,
            )
        )
    }

    @Test
    fun hardwareKeyManager_consumesPairedKeyUpAfterScopeTransition() {
        val manager = HardwareKeyManager()
        var inControls = false
        manager.registerListener { event ->
            if (!inControls && event.keyCode == KeyEvent.KEYCODE_ENTER) {
                inControls = true
                true
            } else {
                false
            }
        }

        assertTrue(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
        assertTrue(inControls)
        // Matching KEYCODE_ENTER ACTION_UP is consumed even though listener now returns false
        assertTrue(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)))
        // Subsequent ENTER in Controls is not hijacked
        assertFalse(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
        assertFalse(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)))
    }

    @Test
    fun hardwareKeyManager_preservesBaseListenerAfterNestedCaptureUnregisters() {
        val manager = HardwareKeyManager()
        val baseHandled = mutableListOf<Int>()
        val captureHandled = mutableListOf<Int>()

        manager.registerListener { event ->
            baseHandled.add(event.keyCode)
            true
        }
        val unregisterCapture = manager.registerListener { event ->
            captureHandled.add(event.keyCode)
            true
        }

        assertTrue(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_B)))
        unregisterCapture()
        assertTrue(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_B)))
        assertEquals(listOf(KeyEvent.KEYCODE_B), captureHandled)
        assertEquals(emptyList<Int>(), baseHandled)

        assertTrue(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)))
        assertTrue(manager.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT)))
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_RIGHT), baseHandled)
    }

    @Test
    fun resolveCoverWheelForward_respectsVerticalAndRtlHorizontalScroll() {
        assertEquals(true, resolveCoverWheelForward(Offset(0f, 1f), isRtl = false))
        assertEquals(false, resolveCoverWheelForward(Offset(0f, -1f), isRtl = false))
        assertEquals(true, resolveCoverWheelForward(Offset(1f, 0f), isRtl = false))
        assertEquals(true, resolveCoverWheelForward(Offset(-1f, 0f), isRtl = true))
        assertNull(resolveCoverWheelForward(Offset.Zero, isRtl = false))
    }

    @Test
    fun readerKeyCodes_matchAndroidKeyEventConstants() {
        assertEquals(KeyEvent.KEYCODE_HOME, ReaderKeyCodes.HOME)
        assertEquals(KeyEvent.KEYCODE_BACK, ReaderKeyCodes.BACK)
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, ReaderKeyCodes.DPAD_UP)
        assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, ReaderKeyCodes.DPAD_DOWN)
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, ReaderKeyCodes.DPAD_LEFT)
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, ReaderKeyCodes.DPAD_RIGHT)
        assertEquals(KeyEvent.KEYCODE_DPAD_CENTER, ReaderKeyCodes.DPAD_CENTER)
        assertEquals(KeyEvent.KEYCODE_VOLUME_UP, ReaderKeyCodes.VOLUME_UP)
        assertEquals(KeyEvent.KEYCODE_VOLUME_DOWN, ReaderKeyCodes.VOLUME_DOWN)
        assertEquals(KeyEvent.KEYCODE_POWER, ReaderKeyCodes.POWER)
        assertEquals(KeyEvent.KEYCODE_A, ReaderKeyCodes.A)
        assertEquals(KeyEvent.KEYCODE_B, ReaderKeyCodes.B)
        assertEquals(KeyEvent.KEYCODE_C, ReaderKeyCodes.C)
        assertEquals(KeyEvent.KEYCODE_F, ReaderKeyCodes.F)
        assertEquals(KeyEvent.KEYCODE_J, ReaderKeyCodes.J)
        assertEquals(KeyEvent.KEYCODE_K, ReaderKeyCodes.K)
        assertEquals(KeyEvent.KEYCODE_M, ReaderKeyCodes.M)
        assertEquals(KeyEvent.KEYCODE_R, ReaderKeyCodes.R)
        assertEquals(KeyEvent.KEYCODE_S, ReaderKeyCodes.S)
        assertEquals(KeyEvent.KEYCODE_T, ReaderKeyCodes.T)
        assertEquals(KeyEvent.KEYCODE_ALT_LEFT, ReaderKeyCodes.ALT_LEFT)
        assertEquals(KeyEvent.KEYCODE_ALT_RIGHT, ReaderKeyCodes.ALT_RIGHT)
        assertEquals(KeyEvent.KEYCODE_SHIFT_LEFT, ReaderKeyCodes.SHIFT_LEFT)
        assertEquals(KeyEvent.KEYCODE_SHIFT_RIGHT, ReaderKeyCodes.SHIFT_RIGHT)
        assertEquals(KeyEvent.KEYCODE_SPACE, ReaderKeyCodes.SPACE)
        assertEquals(KeyEvent.KEYCODE_ENTER, ReaderKeyCodes.ENTER)
        assertEquals(KeyEvent.KEYCODE_LEFT_BRACKET, ReaderKeyCodes.LEFT_BRACKET)
        assertEquals(KeyEvent.KEYCODE_RIGHT_BRACKET, ReaderKeyCodes.RIGHT_BRACKET)
        assertEquals(KeyEvent.KEYCODE_SLASH, ReaderKeyCodes.SLASH)
        assertEquals(KeyEvent.KEYCODE_PAGE_UP, ReaderKeyCodes.PAGE_UP)
        assertEquals(KeyEvent.KEYCODE_PAGE_DOWN, ReaderKeyCodes.PAGE_DOWN)
        assertEquals(KeyEvent.KEYCODE_ESCAPE, ReaderKeyCodes.ESCAPE)
        assertEquals(KeyEvent.KEYCODE_CTRL_LEFT, ReaderKeyCodes.CTRL_LEFT)
        assertEquals(KeyEvent.KEYCODE_CTRL_RIGHT, ReaderKeyCodes.CTRL_RIGHT)
        assertEquals(KeyEvent.KEYCODE_CAPS_LOCK, ReaderKeyCodes.CAPS_LOCK)
        assertEquals(KeyEvent.KEYCODE_SCROLL_LOCK, ReaderKeyCodes.SCROLL_LOCK)
        assertEquals(KeyEvent.KEYCODE_META_LEFT, ReaderKeyCodes.META_LEFT)
        assertEquals(KeyEvent.KEYCODE_META_RIGHT, ReaderKeyCodes.META_RIGHT)
        assertEquals(KeyEvent.KEYCODE_FUNCTION, ReaderKeyCodes.FUNCTION)
        assertEquals(KeyEvent.KEYCODE_NUMPAD_ENTER, ReaderKeyCodes.NUMPAD_ENTER)
        assertEquals(KeyEvent.KEYCODE_VOLUME_MUTE, ReaderKeyCodes.VOLUME_MUTE)
        assertEquals(KeyEvent.KEYCODE_APP_SWITCH, ReaderKeyCodes.APP_SWITCH)
    }

    @Test
    fun customShortcutOverrides_takePrecedenceAndFormatLabelsCleanly() {
        val overrides = mapOf(
            ReaderShortcutAction.NextPage to listOf(KeyShortcutBinding(KeyEvent.KEYCODE_MEDIA_NEXT)),
            ReaderShortcutAction.ToggleBookmark to emptyList(),
        )
        assertEquals(
            ReaderKeyAction.NextPage,
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
                shortcutOverrides = overrides,
            )
        )
        assertNull(
            resolveReaderKeyAction(
                keyCode = KeyEvent.KEYCODE_B,
                isShiftPressed = false,
                isCtrlPressed = false,
                isAltPressed = false,
                isMetaPressed = false,
                scope = ReaderKeyboardScope.Immersive,
                isRtlProgression = false,
                shortcutOverrides = overrides,
            )
        )
        assertEquals("Ctrl + →", formatKeyShortcutLabel(KeyShortcutBinding(KeyEvent.KEYCODE_DPAD_RIGHT, ctrl = true)))
        assertEquals("Shift + Space", formatKeyShortcutLabel(KeyShortcutBinding(KeyEvent.KEYCODE_SPACE, shift = true)))
        assertEquals("Media Next", formatKeyShortcutLabel(KeyShortcutBinding(KeyEvent.KEYCODE_MEDIA_NEXT)))
    }
}
