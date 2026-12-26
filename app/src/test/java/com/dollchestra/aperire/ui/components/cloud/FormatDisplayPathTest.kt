package com.dollchestra.aperire.ui.components.cloud

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatDisplayPathTest {

    @Test
    fun formatDisplayPath_handlesRootAndNestedSafUris() {
        assertEquals(
            "Books/Sci-Fi",
            formatDisplayPath("content://com.android.externalstorage.documents/tree/primary%3ABooks%2FSci-Fi"),
        )
        assertEquals(
            "/",
            formatDisplayPath("content://com.android.externalstorage.documents/tree/primary%3A"),
        )
        assertEquals(
            "SDCard:Novels",
            formatDisplayPath("content://com.android.externalstorage.documents/tree/SDCard%3ANovels"),
        )
    }
}
