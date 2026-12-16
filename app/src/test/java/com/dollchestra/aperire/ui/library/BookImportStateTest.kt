package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.system.CloudServiceType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookImportStateTest {

    private fun testScanConfig(minSizeKb: Int = 0) = ScanConfig(
        scanDirectories = listOf("content://tree/books"),
        excludedDirectories = emptyList(),
        supportedExtensions = setOf("epub", "txt"),
        minFileSizeKb = minSizeKb
    )

    private fun candidate(
        uri: String,
        name: String = "$uri.epub",
        alreadyImported: Boolean = false,
        sourceType: ImportSourceFilter = ImportSourceFilter.Local,
    ) = ImportCandidateBook(
        uriString = uri,
        name = name,
        size = 1024L,
        isAlreadyInBookshelf = alreadyImported,
        sourceType = sourceType,
    )

    @Test
    fun collectScanTriggers_newConfigOrRefresh_cancelsInFlightAndRunsLatest() = runBlocking {
        val scanConfigFlow = MutableStateFlow(testScanConfig())
        val refreshTrigger = MutableStateFlow(0L)

        val scan1Started = CompletableDeferred<Unit>()
        val scan1Cancelled = CompletableDeferred<Unit>()
        val scan2Started = CompletableDeferred<ScanConfig>()
        val scan3Started = CompletableDeferred<ScanConfig>()
        val invocationCount = AtomicInteger(0)

        val collectorJob = launch {
            collectScanTriggers(
                scanConfigFlow = scanConfigFlow,
                refreshTrigger = refreshTrigger,
            ) { config ->
                when (invocationCount.incrementAndGet()) {
                    1 -> {
                        scan1Started.complete(Unit)
                        try {
                            CompletableDeferred<Unit>().await()
                        } finally {
                            scan1Cancelled.complete(Unit)
                        }
                    }
                    2 -> scan2Started.complete(config)
                    3 -> scan3Started.complete(config)
                }
            }
        }

        try {
            withTimeout(2_000L) { scan1Started.await() }

            scanConfigFlow.value = testScanConfig(minSizeKb = 128)
            withTimeout(2_000L) { scan1Cancelled.await() }
            val updatedConfig = withTimeout(2_000L) { scan2Started.await() }
            assertEquals(128, updatedConfig.minFileSizeKb)

            refreshTrigger.value = 1L
            val refreshedConfig = withTimeout(2_000L) { scan3Started.await() }
            assertEquals(128, refreshedConfig.minFileSizeKb)
            assertEquals(3, invocationCount.get())
        } finally {
            collectorJob.cancel()
            collectorJob.join()
        }
    }

    @Test
    fun collectScanTriggers_identicalConfigEmission_suppressesDuplicateScan() = runBlocking {
        val outerSettingsFlow = MutableStateFlow("Name" to 10)
        val refreshTrigger = MutableStateFlow(0L)

        val firstScan = CompletableDeferred<Unit>()
        val secondScan = CompletableDeferred<Int>()
        val invocationCount = AtomicInteger(0)

        val collectorJob = launch {
            collectScanTriggers(
                scanConfigFlow = outerSettingsFlow.map { (_, minSizeKb) ->
                    testScanConfig(minSizeKb = minSizeKb)
                },
                refreshTrigger = refreshTrigger,
            ) { config ->
                when (invocationCount.incrementAndGet()) {
                    1 -> firstScan.complete(Unit)
                    2 -> secondScan.complete(config.minFileSizeKb)
                }
            }
        }

        try {
            withTimeout(2_000L) { firstScan.await() }
            outerSettingsFlow.value = "Date" to 10
            repeat(8) { yield() }
            assertEquals(1, invocationCount.get())

            outerSettingsFlow.value = "Date" to 64
            assertEquals(64, withTimeout(2_000L) { secondScan.await() })
        } finally {
            collectorJob.cancel()
            collectorJob.join()
        }
    }

    @Test
    fun coordinator_interleavedManualPickAndScan_preservesSelectionsAndUserUnchecks() {
        val coordinator = BookImportSelectionCoordinator()

        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(candidate("dir://1"), candidate("dir://2")),
                groups = emptyList()
            )
        )
        assertEquals(setOf("dir://1", "dir://2"), coordinator.snapshot.value.selectedUris)

        coordinator.toggleBook("dir://2", checked = false)
        assertEquals(setOf("dir://1"), coordinator.snapshot.value.selectedUris)

        coordinator.markScanningStarted()
        coordinator.appendManualBooks(
            listOf(
                candidate("manual://1"),
                candidate("manual://existing", alreadyImported = true)
            )
        )
        assertEquals(setOf("dir://1", "manual://1"), coordinator.snapshot.value.selectedUris)

        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(candidate("dir://1"), candidate("dir://2")),
                groups = listOf(
                    ImportCandidateGroup(
                        directoryName = "sub",
                        books = listOf(candidate("dir://3"))
                    )
                )
            )
        )

        val snapshot = coordinator.snapshot.value
        assertEquals(setOf("dir://1", "manual://1", "dir://3"), snapshot.selectedUris)
        assertEquals(
            setOf("manual://1", "dir://1", "dir://3"),
            coordinator.snapshotSelectedBooks().map { it.uriString }.toSet()
        )
    }

    @Test
    fun coordinator_reScanPrunesImportedAndRemovedItems_whileKeepingManualPicks() {
        val coordinator = BookImportSelectionCoordinator()

        coordinator.appendManualBooks(listOf(candidate("manual://1")))
        assertEquals(setOf("manual://1"), coordinator.snapshot.value.selectedUris)

        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(candidate("dir://1"), candidate("dir://2")),
                groups = emptyList()
            )
        )
        assertEquals(setOf("manual://1", "dir://1", "dir://2"), coordinator.snapshot.value.selectedUris)

        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(
                    candidate("dir://1", alreadyImported = true),
                    candidate("dir://3")
                ),
                groups = emptyList()
            )
        )
        assertEquals(setOf("manual://1", "dir://3"), coordinator.snapshot.value.selectedUris)
    }

    @Test
    fun coordinator_concurrentManualPicksAndDirectoryScans_doNotDropUris() = runBlocking {
        val coordinator = BookImportSelectionCoordinator()
        val totalPerSource = 60
        val startGate = CountDownLatch(1)

        val manualJob = launch(Dispatchers.Default) {
            assertTrue(startGate.await(2, TimeUnit.SECONDS))
            for (i in 0 until totalPerSource) {
                coordinator.appendManualBooks(listOf(candidate("manual://$i")))
            }
        }

        val scanJob = launch(Dispatchers.Default) {
            assertTrue(startGate.await(2, TimeUnit.SECONDS))
            for (i in 0 until totalPerSource) {
                val books = (0..i).map { candidate("dir://$it") }
                coordinator.applyDirectoryScanResult(
                    DirectoryScanInternalStage.Ready(
                        standaloneBooks = books,
                        groups = emptyList()
                    )
                )
            }
        }

        startGate.countDown()
        manualJob.join()
        scanJob.join()

        val expectedManual = (0 until totalPerSource).map { "manual://$it" }.toSet()
        val expectedDir = (0 until totalPerSource).map { "dir://$it" }.toSet()
        val expectedAll = expectedManual + expectedDir

        val snapshot = coordinator.snapshot.value
        assertEquals(totalPerSource, snapshot.manualBooks.size)
        assertEquals(expectedAll, snapshot.selectedUris)
        assertEquals(expectedAll, coordinator.snapshotSelectedBooks().map { it.uriString }.toSet())
    }

    @Test
    fun coordinator_bulkSelectionAndToggleGroup_respectSelectableBoundaries() {
        val coordinator = BookImportSelectionCoordinator()
        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(candidate("dir://1"), candidate("dir://2")),
                groups = listOf(
                    ImportCandidateGroup(
                        directoryName = "group",
                        books = listOf(
                            candidate("dir://3"),
                            candidate("dir://imported", alreadyImported = true)
                        )
                    )
                )
            )
        )

        val allVisible = setOf("dir://1", "dir://2", "dir://3")
        coordinator.toggleSelectAllForVisible(allVisible)
        assertTrue(coordinator.snapshot.value.selectedUris.isEmpty())

        coordinator.toggleGroup(setOf("dir://3", "dir://imported", "dir://missing"), selectAll = true)
        assertEquals(setOf("dir://3"), coordinator.snapshot.value.selectedUris)

        coordinator.toggleBook("dir://imported", checked = true)
        assertFalse("dir://imported" in coordinator.snapshot.value.selectedUris)

        coordinator.toggleSelectAllForVisible(allVisible)
        assertEquals(setOf("dir://1", "dir://2", "dir://3"), coordinator.snapshot.value.selectedUris)
    }

    @Test
    fun coordinator_unrelatedTransferOverlays_shortCircuitWithoutPublishingNewSnapshot() {
        val coordinator = BookImportSelectionCoordinator()
        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(candidate("content://local/1")),
                groups = emptyList()
            )
        )
        val before = coordinator.snapshot.value
        coordinator.applyTransferOverlays(
            mapOf(
                "webdav://Books/other.epub" to TransferOverlay(
                    status = com.dollchestra.aperire.domain.library.TransferStatus.Downloading,
                    progress = 0.42f
                )
            )
        )
        assertTrue(before === coordinator.snapshot.value)
    }

    @Test
    fun sourceFilter_scopesVisibleSelectionAndConfirmedSnapshotWithoutLosingOtherSources() {
        val coordinator = BookImportSelectionCoordinator()
        coordinator.appendManualBooks(listOf(candidate("manual://local-1", sourceType = ImportSourceFilter.Local)))
        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(candidate("local://1", sourceType = ImportSourceFilter.Local)),
                groups = listOf(
                    ImportCandidateGroup(
                        directoryName = "/Books",
                        serviceType = CloudServiceType.WebDAV,
                        books = listOf(
                            candidate("webdav://1", sourceType = ImportSourceFilter.WebDAV),
                            candidate("webdav://2", sourceType = ImportSourceFilter.WebDAV),
                        )
                    ),
                    ImportCandidateGroup(
                        directoryName = "Drive",
                        serviceType = CloudServiceType.GoogleDrive,
                        books = listOf(
                            candidate("gdrive://1", sourceType = ImportSourceFilter.GoogleDrive),
                        )
                    )
                )
            )
        )

        val allSelected = coordinator.snapshot.value.selectedUris
        val webDavVisible = setOf("webdav://1", "webdav://2")
        val localVisible = setOf("manual://local-1", "local://1")

        assertEquals(webDavVisible, resolveScopedSelectedUris(allSelected, webDavVisible))
        assertEquals(localVisible, resolveScopedSelectedUris(allSelected, localVisible))
        assertEquals(emptySet<String>(), resolveScopedSelectedUris(allSelected, emptySet()))

        assertEquals(
            setOf("webdav://1", "webdav://2"),
            coordinator.snapshotSelectedBooks(ImportSourceFilter.WebDAV).map { it.uriString }.toSet()
        )
        assertEquals(
            setOf("manual://local-1", "local://1"),
            coordinator.snapshotSelectedBooks(ImportSourceFilter.Local).map { it.uriString }.toSet()
        )
        assertEquals(
            emptySet<String>(),
            coordinator.snapshotSelectedBooks(ImportSourceFilter.S3).map { it.uriString }.toSet()
        )

        // Toggling select-all within WebDAV only clears WebDAV while preserving Local and GoogleDrive selections.
        coordinator.toggleSelectAllForVisible(webDavVisible)
        assertEquals(
            emptySet<String>(),
            resolveScopedSelectedUris(coordinator.snapshot.value.selectedUris, webDavVisible)
        )
        assertEquals(
            emptySet<String>(),
            coordinator.snapshotSelectedBooks(ImportSourceFilter.WebDAV).map { it.uriString }.toSet()
        )
        assertEquals(
            setOf("manual://local-1", "local://1"),
            coordinator.snapshotSelectedBooks(ImportSourceFilter.Local).map { it.uriString }.toSet()
        )
        assertEquals(
            setOf("manual://local-1", "local://1", "gdrive://1"),
            coordinator.snapshotSelectedBooks(ImportSourceFilter.All).map { it.uriString }.toSet()
        )
    }

    @Test
    fun modal_mutualExclusion_enforcesSingleActiveModal() {
        val settings = openBookImportModal(
            current = BookImportModal.None,
            target = BookImportModal.Settings(BookImportSettingsPage.Overview)
        )
        assertEquals(BookImportModal.Settings(BookImportSettingsPage.Overview), settings)

        val blockedCategory = openBookImportModal(
            current = settings,
            target = BookImportModal.CreateCategory
        )
        assertEquals(settings, blockedCategory)

        val category = openBookImportModal(
            current = BookImportModal.None,
            target = BookImportModal.CreateCategory
        )
        assertEquals(BookImportModal.CreateCategory, category)

        val blockedSettings = openBookImportModal(
            current = category,
            target = BookImportModal.Settings(BookImportSettingsPage.Directories)
        )
        assertEquals(BookImportModal.CreateCategory, blockedSettings)

        assertEquals(
            BookImportModal.None,
            openBookImportModal(
                current = settings,
                target = BookImportModal.None
            )
        )
    }

    @Test
    fun resolveImportFolderHeaderDisplay_splitsLeafAndParentAcrossLocalAndCloudPaths() {
        assertEquals(
            ImportFolderHeaderDisplay(title = "手动选择的文件", showTrailingSlash = false, parentPath = null),
            resolveImportFolderHeaderDisplay(
                rawPath = "手动选择的文件",
                isFilePath = false,
                serviceType = null
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "/", showTrailingSlash = false, parentPath = null),
            resolveImportFolderHeaderDisplay(
                rawPath = "/",
                isFilePath = true,
                serviceType = null
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "轻小说", showTrailingSlash = true, parentPath = null),
            resolveImportFolderHeaderDisplay(
                rawPath = "轻小说",
                isFilePath = true,
                serviceType = null
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "轻小说", showTrailingSlash = true, parentPath = "Books / 2025"),
            resolveImportFolderHeaderDisplay(
                rawPath = "Books/2025/轻小说",
                isFilePath = true,
                serviceType = null
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "科幻", showTrailingSlash = true, parentPath = "Books / 2025"),
            resolveImportFolderHeaderDisplay(
                rawPath = "/Books/2025/科幻",
                isFilePath = true,
                serviceType = CloudServiceType.WebDAV
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "Books", showTrailingSlash = true, parentPath = null),
            resolveImportFolderHeaderDisplay(
                rawPath = "/Books",
                isFilePath = true,
                serviceType = CloudServiceType.WebDAV
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "轻小说", showTrailingSlash = true, parentPath = "电子书 / 2025"),
            resolveImportFolderHeaderDisplay(
                rawPath = "我的云端硬盘 / 电子书/2025/轻小说",
                isFilePath = true,
                serviceType = CloudServiceType.GoogleDrive,
                currentDriveRootLabel = "我的云端硬盘"
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "电子书", showTrailingSlash = true, parentPath = null),
            resolveImportFolderHeaderDisplay(
                rawPath = "My Drive / 电子书",
                isFilePath = true,
                serviceType = CloudServiceType.GoogleDrive,
                currentDriveRootLabel = "我的云端硬盘"
            )
        )
        assertEquals(
            ImportFolderHeaderDisplay(title = "我的云端硬盘", showTrailingSlash = false, parentPath = null),
            resolveImportFolderHeaderDisplay(
                rawPath = "我的云端硬盘",
                isFilePath = true,
                serviceType = CloudServiceType.GoogleDrive,
                currentDriveRootLabel = "我的云端硬盘"
            )
        )
    }
}
