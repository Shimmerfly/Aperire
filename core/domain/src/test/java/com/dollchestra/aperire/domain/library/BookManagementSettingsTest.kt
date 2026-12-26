package com.dollchestra.aperire.domain.library

import com.dollchestra.aperire.domain.system.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookManagementSettingsTest {

    @Test
    fun pathStrippingHelpers_stripExpectedScopesOnly() {
        val cloudDir = CloudScanDirectory(
            id = "WebDAV:/Books",
            serviceType = CloudServiceType.WebDAV,
            remotePathOrId = "/Books",
            displayName = "Books",
            displayPath = "/Books",
        )
        val settings = BookManagementSettings(
            scanDirectories = listOf("content://tree/primary%3ABooks"),
            cloudScanDirectories = listOf(cloudDir),
            excludedDirectories = listOf("content://tree/primary%3ABooks%2FTemp"),
            minFileSizeKb = 100,
        )

        val withoutLocal = settings.withoutDeviceLocalPaths()
        assertTrue(withoutLocal.scanDirectories.isEmpty())
        assertTrue(withoutLocal.excludedDirectories.isEmpty())
        assertEquals(listOf(cloudDir), withoutLocal.cloudScanDirectories)
        assertEquals(100, withoutLocal.minFileSizeKb)

        val withoutAllBindings = settings.withoutDirectoryBindings()
        assertTrue(withoutAllBindings.scanDirectories.isEmpty())
        assertTrue(withoutAllBindings.excludedDirectories.isEmpty())
        assertTrue(withoutAllBindings.cloudScanDirectories.isEmpty())
        assertEquals(100, withoutAllBindings.minFileSizeKb)
    }
}
