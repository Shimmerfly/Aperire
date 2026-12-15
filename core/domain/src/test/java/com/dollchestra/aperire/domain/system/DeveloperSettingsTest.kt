package com.dollchestra.aperire.domain.system

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperSettingsTest {

    @Test
    fun memoryPolicy_resolvesPresetAndNormalizedCustomConfigs() {
        val conservative = ReaderMemoryPolicy.Conservative.resolveConfig()
        assertFalse(conservative.enableWebViewPrewarm)
        assertEquals(3, conservative.maxCachedChapters)
        assertEquals(512 * 1024, conservative.maxCacheBytes)
        assertEquals(0, conservative.maxPreparedSections)
        assertFalse(conservative.enableImagePrewarm)
        assertTrue(conservative.aggressiveTrim)
        assertEquals(1, conservative.footprintTier)

        val standard = ReaderMemoryPolicy.Standard.resolveConfig()
        assertTrue(standard.enableWebViewPrewarm)
        assertEquals(10, standard.maxCachedChapters)
        assertEquals(2 * 1024 * 1024, standard.maxCacheBytes)
        assertEquals(2, standard.maxPreparedSections)
        assertTrue(standard.enableImagePrewarm)
        assertFalse(standard.aggressiveTrim)
        assertEquals(2, standard.footprintTier)

        val performance = ReaderMemoryPolicy.Performance.resolveConfig()
        assertEquals(20, performance.maxCachedChapters)
        assertEquals(4 * 1024 * 1024, performance.maxCacheBytes)
        assertEquals(ReaderPreloadScope.Expanded, performance.preloadScope)
        assertEquals(3, performance.footprintTier)

        val custom = DeveloperSettings(
            readerMemoryPolicy = ReaderMemoryPolicy.Custom,
            customMemoryConfig = ReaderMemoryConfig(
                enableWebViewPrewarm = false,
                maxCachedChapters = 99,
                preloadScope = ReaderPreloadScope.Off,
                enablePreparedDom = false,
                enableImagePrewarm = false,
                aggressiveTrim = true,
            ),
        ).effectiveMemoryConfig
        assertEquals(ReaderMemoryConfig.MAX_CACHED_CHAPTERS, custom.maxCachedChapters)
        assertArrayEquals(intArrayOf(), custom.preloadScope.chapterOffsets())
        assertEquals(0, custom.maxPreparedSections)
        assertEquals(2, custom.footprintTier)
    }

    @Test
    fun wireValueParsing_fallsBackToStandard() {
        assertEquals(ReaderMemoryPolicy.Custom, ReaderMemoryPolicy.fromWireValue("custom"))
        assertEquals(ReaderMemoryPolicy.Standard, ReaderMemoryPolicy.fromWireValue("unknown"))
        assertEquals(ReaderPreloadScope.Off, ReaderPreloadScope.fromWireValue("off"))
        assertEquals(ReaderPreloadScope.Standard, ReaderPreloadScope.fromWireValue(null))
    }
}
