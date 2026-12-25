package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Test

class ParserVersionsTest {

    @Test
    fun currentForFormat_mapsSupportedFormatsAndUnknownToZero() {
        assertEquals(ParserVersions.EPUB, ParserVersions.currentForFormat("epub"))
        assertEquals(ParserVersions.EPUB, ParserVersions.currentForFormat(" EPUB "))
        assertEquals(ParserVersions.MOBI, ParserVersions.currentForFormat("mobi"))
        assertEquals(ParserVersions.MOBI, ParserVersions.currentForFormat("azw3"))
        assertEquals(ParserVersions.MOBI, ParserVersions.currentForFormat("azw"))
        assertEquals(ParserVersions.FB2, ParserVersions.currentForFormat("fb2"))
        assertEquals(ParserVersions.FB2, ParserVersions.currentForFormat("fb2.zip"))
        assertEquals(ParserVersions.TXT, ParserVersions.currentForFormat("txt"))
        assertEquals(0, ParserVersions.currentForFormat(null))
        assertEquals(0, ParserVersions.currentForFormat("pdf"))
    }
}
