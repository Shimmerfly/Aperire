package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.ParserVersions
import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.aperire_core.initNativeRuntime

class RustDomainParityTest {

    @Test
    fun parserVersions_matchRustCoreVersions() {
        val versions = initNativeRuntime(debug = false)
        assertEquals(1u, versions.protocolVersion)
        assertEquals(ParserVersions.EPUB.toUInt(), versions.epubParserVersion)
        assertEquals(ParserVersions.MOBI.toUInt(), versions.mobiParserVersion)
        assertEquals(ParserVersions.FB2.toUInt(), versions.fb2ParserVersion)
        assertEquals(ParserVersions.TXT.toUInt(), versions.txtParserVersion)
        assertEquals(
            ParserVersions.REMOTE_CHAPTER_SANITIZER.toUInt(),
            versions.remoteChapterSanitizerVersion,
        )
    }
}
