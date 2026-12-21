package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookFormatTest {

    @Test
    fun resolveExtension_recognizesFb2ZipAndStandardExtensions() {
        assertEquals("fb2", BookFormat.resolveExtension("book.fb2"))
        assertEquals("fb2", BookFormat.resolveExtension("BOOK.FB2"))
        assertEquals("fb2", BookFormat.resolveExtension("book.fb2.zip"))
        assertEquals("fb2", BookFormat.resolveExtension("Book.FB2.ZIP"))
        assertEquals("epub", BookFormat.resolveExtension("book.epub"))
        assertEquals("txt", BookFormat.resolveExtension("book.txt"))
        assertEquals("", BookFormat.resolveExtension("noext"))
    }

    @Test
    fun stripBookExtension_removesDoubleSuffixAndKnownExtensions() {
        assertEquals("book", BookFormat.stripBookExtension("book.fb2.zip"))
        assertEquals("book", BookFormat.stripBookExtension("book.fb2"))
        assertEquals("book", BookFormat.stripBookExtension("book.epub"))
        assertEquals("book.final", BookFormat.stripBookExtension("book.final.epub"))
        assertEquals("book.final.unknown", BookFormat.stripBookExtension("book.final.unknown"))
        assertEquals("noext", BookFormat.stripBookExtension("noext"))
    }

    @Test
    fun fb2_isArchiveBasedAndIncludedInDefaults() {
        assertTrue(BookFormat.FB2.isArchiveBased)
        assertTrue(BookFormat.isArchiveFormat("fb2"))
        assertFalse(BookFormat.FB2.isMobiFamily)
        assertTrue("fb2" in BookFormat.DEFAULT_EXTENSIONS)
        assertEquals(BookFormat.FB2, BookFormat.fromExtension("FB2"))
    }
}
