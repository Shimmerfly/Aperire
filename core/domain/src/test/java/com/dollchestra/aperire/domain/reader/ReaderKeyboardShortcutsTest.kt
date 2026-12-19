package com.dollchestra.aperire.domain.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderKeyboardShortcutsTest {

    @Test
    fun bindShortcut_migratesConflictingKeyFromPreviousActionAndNormalizesDefaults() {
        val space = KeyShortcutBinding(ReaderKeyCodes.SPACE)

        // Move Space from NextPage to ToggleControls
        val bound = ReaderKeyboardShortcuts.bindShortcut(
            overrides = emptyMap(),
            targetAction = ReaderShortcutAction.ToggleControls,
            binding = space,
            isRtlProgression = false,
        )
        assertEquals(ReaderShortcutAction.NextPage, bound.reassignedFrom)
        assertTrue(
            space in ReaderKeyboardShortcuts.effectiveBindings(
                ReaderShortcutAction.ToggleControls,
                bound.overrides,
            )
        )
        assertFalse(
            space in ReaderKeyboardShortcuts.effectiveBindings(
                ReaderShortcutAction.NextPage,
                bound.overrides,
            )
        )
        assertEquals(
            ReaderShortcutAction.ToggleControls,
            ReaderKeyboardShortcuts.resolveImmersiveAction(space, bound.overrides),
        )

        // Binding Space back to NextPage removes it from ToggleControls and cleans ToggleControls back to default
        val restored = ReaderKeyboardShortcuts.bindShortcut(
            overrides = bound.overrides,
            targetAction = ReaderShortcutAction.NextPage,
            binding = space,
            isRtlProgression = false,
        )
        assertEquals(ReaderShortcutAction.ToggleControls, restored.reassignedFrom)
        assertFalse(ReaderShortcutAction.ToggleControls in restored.overrides)
    }

    @Test
    fun removeShortcut_supportsClearingActionCompletelyToDisableIt() {
        val bookmarkKey = KeyShortcutBinding(ReaderKeyCodes.B)
        val overrides = ReaderKeyboardShortcuts.removeShortcut(
            overrides = emptyMap(),
            targetAction = ReaderShortcutAction.ToggleBookmark,
            binding = bookmarkKey,
        )

        assertEquals(emptyList<KeyShortcutBinding>(), overrides[ReaderShortcutAction.ToggleBookmark])
        assertNull(ReaderKeyboardShortcuts.resolveImmersiveAction(bookmarkKey, overrides))
    }

    @Test
    fun capturableGuard_rejectsSystemAndModifierKeysAndAcceptsCustomRemoteKeycodes() {
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(0))
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.BACK))
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.HOME))
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.VOLUME_UP))
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.VOLUME_DOWN))
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.ESCAPE))
        assertFalse(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.CTRL_LEFT))

        assertTrue(ReaderKeyboardShortcuts.isCapturableKeyCode(ReaderKeyCodes.SPACE))
        assertTrue(ReaderKeyboardShortcuts.isCapturableKeyCode(87)) // KEYCODE_MEDIA_NEXT on Bluetooth remotes
    }

    @Test
    fun sanitizeOverrides_stripsNonCapturableKeysAndCapsPerAction() {
        val raw = mapOf(
            ReaderShortcutAction.NextPage to listOf(
                KeyShortcutBinding(ReaderKeyCodes.BACK),
                KeyShortcutBinding(29),
                KeyShortcutBinding(29),
                KeyShortcutBinding(30),
                KeyShortcutBinding(31),
                KeyShortcutBinding(32),
                KeyShortcutBinding(33),
                KeyShortcutBinding(34),
                KeyShortcutBinding(35),
            )
        )
        val sanitized = ReaderKeyboardShortcuts.sanitizeOverrides(raw)
        assertEquals(
            listOf(29, 30, 31, 32, 33, 34).map { KeyShortcutBinding(it) },
            sanitized[ReaderShortcutAction.NextPage],
        )
    }

    @Test
    fun readingSettings_jsonRoundTripPreservesWheelAndShortcutOverrides() {
        val customOverrides = mapOf(
            ReaderShortcutAction.NextPage to listOf(KeyShortcutBinding(ReaderKeyCodes.SPACE)),
            ReaderShortcutAction.ToggleBookmark to emptyList(),
        )
        val original = ReadingSettings.DEFAULT.copy(
            mouseWheelTurn = false,
            reverseMouseWheel = true,
            keyboardShortcutOverrides = customOverrides,
        )
        val json = ReaderJson.encodeToString(original)
        val decoded = ReaderJson.decodeFromString<ReadingSettings>(json)
        assertEquals(false, decoded.mouseWheelTurn)
        assertEquals(true, decoded.reverseMouseWheel)
        assertEquals(customOverrides, decoded.keyboardShortcutOverrides)
    }
}
