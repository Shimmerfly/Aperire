package com.dollchestra.aperire.core.nativecore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.aperire_core.AssetStreamHandle
import uniffi.aperire_core.getCoreVersions

class AperireNativeSmokeTest {

    @Test
    fun coreVersions_and_assetStreamHandle_roundTripThroughRustFfi() {
        val versions = getCoreVersions()
        assertEquals(1u, versions.protocolVersion)
        assertTrue(versions.coreVersion.isNotBlank())
        assertTrue(versions.epubParserVersion >= 1u)
        assertTrue(versions.txtParserVersion >= 1u)
        assertTrue(versions.remoteChapterSanitizerVersion >= 1u)

        val payload = "aperire-rust-native-stream".encodeToByteArray()
        AssetStreamHandle.fromBytes(payload).use { handle ->
            assertEquals(payload.size.toULong(), handle.remainingBytes())
            val first = handle.nextChunk(12u)
            val second = handle.nextChunk(64u)
            val eof = handle.nextChunk(16u)
            assertEquals("aperire-rust", first.decodeToString())
            assertEquals("-native-stream", second.decodeToString())
            assertTrue(eof.isEmpty())
        }
    }
}
