package com.dollchestra.aperire.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageDonutHeroTest {

    @Test
    fun formatDonutCenterMetric_adaptsUnitsAcrossByteRanges() {
        assertEquals(StorageMetricDisplay("0", "B"), formatDonutCenterMetric(0L))
        assertEquals(StorageMetricDisplay("512", "B"), formatDonutCenterMetric(512L))
        assertEquals(StorageMetricDisplay("12.5", "KB"), formatDonutCenterMetric(12_800L))
        assertEquals(StorageMetricDisplay("48.5", "MB"), formatDonutCenterMetric((48.5 * BYTES_PER_MIB).toLong()))
        assertEquals(StorageMetricDisplay("436", "MB"), formatDonutCenterMetric(436L * BYTES_PER_MIB))
        assertEquals(StorageMetricDisplay("1.5", "GB"), formatDonutCenterMetric((1.5 * 1024L * BYTES_PER_MIB).toLong()))
    }
}
