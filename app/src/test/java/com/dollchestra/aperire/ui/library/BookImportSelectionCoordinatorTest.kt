package com.dollchestra.aperire.ui.library

import com.dollchestra.aperire.data.repository.ExistingBookFingerprints
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.library.ImportSourceFilter
import com.dollchestra.aperire.domain.system.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookImportSelectionCoordinatorTest {

    @Test
    fun selectionCoordinator_blocksDuplicateSelectionForActiveTransfers() {
        val coordinator = BookImportSelectionCoordinator()
        val activeSrc = CloudImportSource(CloudServiceType.WebDAV, "/Books/downloading.epub", "/Books/downloading.epub")
        val failedSrc = CloudImportSource(CloudServiceType.WebDAV, "/Books/failed.epub", "/Books/failed.epub")
        val normalSrc = CloudImportSource(CloudServiceType.WebDAV, "/Books/new.epub", "/Books/new.epub")

        coordinator.applyExistingFingerprints(ExistingBookFingerprints())
        coordinator.applyTransferOverlays(
            mapOf(
                activeSrc.canonicalUri to TransferOverlay(TransferStatus.Downloading, 0.4f),
                failedSrc.canonicalUri to TransferOverlay(TransferStatus.Failed, 0f)
            )
        )

        val candidates = listOf(
            ImportCandidateBook(
                uriString = activeSrc.canonicalUri,
                name = "downloading.epub",
                size = 1000L,
                sourceType = ImportSourceFilter.WebDAV,
                cloudSource = activeSrc
            ),
            ImportCandidateBook(
                uriString = failedSrc.canonicalUri,
                name = "failed.epub",
                size = 1000L,
                sourceType = ImportSourceFilter.WebDAV,
                cloudSource = failedSrc
            ),
            ImportCandidateBook(
                uriString = normalSrc.canonicalUri,
                name = "new.epub",
                size = 1000L,
                sourceType = ImportSourceFilter.WebDAV,
                cloudSource = normalSrc
            )
        )

        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = emptyList(),
                groups = listOf(ImportCandidateGroup("/Books", candidates, CloudServiceType.WebDAV))
            )
        )

        val snap = coordinator.snapshot.value
        assertFalse(activeSrc.canonicalUri in snap.selectedUris)
        assertTrue(failedSrc.canonicalUri in snap.selectedUris)
        assertTrue(normalSrc.canonicalUri in snap.selectedUris)

        coordinator.toggleBook(activeSrc.canonicalUri, true)
        assertFalse(activeSrc.canonicalUri in coordinator.snapshot.value.selectedUris)

        coordinator.applyExistingFingerprints(
            ExistingBookFingerprints(sourceUris = setOf(activeSrc.canonicalUri))
        )
        coordinator.applyTransferOverlays(
            mapOf(
                normalSrc.canonicalUri to TransferOverlay(TransferStatus.Downloading, 0.1f)
            )
        )
        val afterUpdate = coordinator.snapshot.value
        assertFalse(normalSrc.canonicalUri in afterUpdate.selectedUris)
        val updatedBooks = (afterUpdate.directoryStage as DirectoryScanInternalStage.Ready).groups.first().books
        assertTrue(updatedBooks.first { it.uriString == activeSrc.canonicalUri }.isAlreadyInBookshelf)

        // 书架删除后 Room 指纹消失，即使存在历史 Completed 任务也必须恢复可选
        coordinator.applyExistingFingerprints(ExistingBookFingerprints())
        val afterDeleteBooks = (coordinator.snapshot.value.directoryStage as DirectoryScanInternalStage.Ready)
            .groups.first().books
        val restored = afterDeleteBooks.first { it.uriString == activeSrc.canonicalUri }
        assertFalse(restored.isAlreadyInBookshelf)
        assertTrue(restored.isSelectable)
    }

    @Test
    fun localImportTasks_completedHistoryDoesNotBlockReselectionAfterBookDeletion() {
        val localCompleted = TransferTask(
            taskId = "local_1",
            direction = TransferDirection.LocalImport,
            fileName = "first.epub",
            displayTitle = "first",
            serviceType = null,
            localFileUri = "content://tree/books/first.epub",
            knownLastModified = 12345L,
            isReference = true,
            totalBytes = 1000L,
            transferredBytes = 1000L,
            status = TransferStatus.Completed,
            bookId = 7L,
            targetCategoryIds = listOf(5L),
            updatedAtMillis = 200L
        )
        val localImporting = TransferTask(
            taskId = "local_2",
            direction = TransferDirection.LocalImport,
            fileName = "second.epub",
            displayTitle = "second",
            serviceType = null,
            localFileUri = "content://tree/books/second.epub",
            totalBytes = 1000L,
            transferredBytes = 0L,
            status = TransferStatus.Importing,
            updatedAtMillis = 250L
        )
        val staleFailed = TransferTask(
            taskId = "local_1_old_fail",
            direction = TransferDirection.LocalImport,
            fileName = "first.epub",
            displayTitle = "first",
            serviceType = null,
            localFileUri = "content://tree/books/first.epub",
            totalBytes = 1000L,
            transferredBytes = 0L,
            status = TransferStatus.Failed,
            updatedAtMillis = 100L
        )
        val snapshot = TransferSnapshot(
            tasks = listOf(staleFailed, localCompleted, localImporting),
            activeBatchTaskIds = setOf("local_1", "local_2")
        )

        val overlays = buildTransferOverlayMap(snapshot)
        assertNull(overlays["content://tree/books/first.epub"])
        assertEquals(TransferStatus.Importing, overlays["content://tree/books/second.epub"]?.status)

        val coordinator = BookImportSelectionCoordinator()
        coordinator.applyExistingFingerprints(ExistingBookFingerprints())
        coordinator.applyTransferOverlays(overlays)
        coordinator.appendManualBooks(
            listOf(
                ImportCandidateBook(
                    uriString = "content://tree/books/second.epub",
                    name = "second.epub",
                    size = 1000L,
                    sourceType = ImportSourceFilter.Local
                )
            )
        )
        coordinator.applyDirectoryScanResult(
            DirectoryScanInternalStage.Ready(
                standaloneBooks = listOf(
                    ImportCandidateBook(
                        uriString = "content://tree/books/first.epub",
                        name = "first.epub",
                        size = 1000L,
                        sourceType = ImportSourceFilter.Local
                    ),
                    ImportCandidateBook(
                        uriString = "content://tree/books/third.epub",
                        name = "third.epub",
                        size = 1000L,
                        sourceType = ImportSourceFilter.Local
                    )
                ),
                groups = emptyList()
            )
        )

        val snap = coordinator.snapshot.value
        assertEquals(
            setOf("content://tree/books/first.epub", "content://tree/books/third.epub"),
            snap.selectedUris
        )
        assertTrue(snap.manualBooks.first().isInActiveTransfer)
        val scannedFirst = (snap.directoryStage as DirectoryScanInternalStage.Ready).standaloneBooks
            .first { it.uriString == "content://tree/books/first.epub" }
        assertFalse(scannedFirst.isAlreadyInBookshelf)
        assertTrue(scannedFirst.isSelectable)
        assertNull(scannedFirst.transferStatus)

        // 当书真实存在于 Room 指纹中时，立即标为已在书架并移出选中集合
        coordinator.applyExistingFingerprints(
            ExistingBookFingerprints(sourceUris = setOf("content://tree/books/first.epub"))
        )
        assertEquals(setOf("content://tree/books/third.epub"), coordinator.snapshot.value.selectedUris)
        val importedFirst = (coordinator.snapshot.value.directoryStage as DirectoryScanInternalStage.Ready)
            .standaloneBooks.first { it.uriString == "content://tree/books/first.epub" }
        assertTrue(importedFirst.isAlreadyInBookshelf)
        assertFalse(importedFirst.isSelectable)
    }

    @Test
    fun transferStatusOverlays_ignoreProgressTicksWhileProgressMapTracksLatestValues() {
        val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/large.epub", "/Books/large.epub")
        val tick1 = TransferSnapshot(
            tasks = listOf(
                TransferTask(
                    taskId = "dl_1",
                    direction = TransferDirection.Download,
                    fileName = "large.epub",
                    displayTitle = "large",
                    serviceType = CloudServiceType.WebDAV,
                    source = src,
                    totalBytes = 1000L,
                    transferredBytes = 100L,
                    status = TransferStatus.Downloading,
                    updatedAtMillis = 100L,
                )
            )
        )
        val tick2 = tick1.copy(
            tasks = listOf(tick1.tasks.first().copy(transferredBytes = 750L, updatedAtMillis = 200L))
        )

        assertEquals(buildTransferStatusOverlays(tick1), buildTransferStatusOverlays(tick2))
        assertNull(buildTransferStatusOverlays(tick2)[src.canonicalUri]?.progress)
        assertEquals(0.1f, buildTransferProgressMap(tick1)[src.canonicalUri]!!, 0.0001f)
        assertEquals(0.75f, buildTransferProgressMap(tick2)[src.canonicalUri]!!, 0.0001f)
    }
}
