package com.dollchestra.aperire.ui.reader.chrome

import com.dollchestra.aperire.ui.reader.ReaderChromeMode
import com.dollchestra.aperire.ui.reader.resolveReaderBottomBarMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderBottomBarModeTest {

    @Test
    fun resolveReaderBottomBarModeTransitionsAndPriority() {
        assertEquals(
            ReaderBottomBarMode.Controls,
            resolveReaderBottomBarMode(
                chromeMode = ReaderChromeMode.Controls(),
                isContentReady = true,
                isCoverChapter = false,
                isSearchInspecting = true,
                isSearchSheetDismissingToDock = false,
                isCurrentBookTtsActive = true,
                pendingTtsDockHandoff = false
            )
        )
        assertEquals(
            ReaderBottomBarMode.Hidden,
            resolveReaderBottomBarMode(
                chromeMode = ReaderChromeMode.Modal.Search,
                isContentReady = true,
                isCoverChapter = false,
                isSearchInspecting = true,
                isSearchSheetDismissingToDock = false,
                isCurrentBookTtsActive = true,
                pendingTtsDockHandoff = false
            )
        )
        assertEquals(
            ReaderBottomBarMode.Search,
            resolveReaderBottomBarMode(
                chromeMode = ReaderChromeMode.Modal.Search,
                isContentReady = true,
                isCoverChapter = false,
                isSearchInspecting = true,
                isSearchSheetDismissingToDock = true,
                isCurrentBookTtsActive = true,
                pendingTtsDockHandoff = false
            )
        )
        assertEquals(
            ReaderBottomBarMode.ReadAloud,
            resolveReaderBottomBarMode(
                chromeMode = ReaderChromeMode.Immersive,
                isContentReady = true,
                isCoverChapter = false,
                isSearchInspecting = false,
                isSearchSheetDismissingToDock = false,
                isCurrentBookTtsActive = false,
                pendingTtsDockHandoff = true
            )
        )
        assertEquals(
            ReaderBottomBarMode.Search,
            resolveReaderBottomBarMode(
                chromeMode = ReaderChromeMode.Immersive,
                isContentReady = true,
                isCoverChapter = false,
                isSearchInspecting = true,
                isSearchSheetDismissingToDock = false,
                isCurrentBookTtsActive = true,
                pendingTtsDockHandoff = false
            )
        )
        assertEquals(
            ReaderBottomBarMode.Hidden,
            resolveReaderBottomBarMode(
                chromeMode = ReaderChromeMode.Immersive,
                isContentReady = true,
                isCoverChapter = true,
                isSearchInspecting = true,
                isSearchSheetDismissingToDock = true,
                isCurrentBookTtsActive = true,
                pendingTtsDockHandoff = true
            )
        )
    }
}
