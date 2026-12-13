package com.dollchestra.aperire.data.remote.transfer

import com.dollchestra.aperire.data.transfer.PersistedTransferQueueState
import com.dollchestra.aperire.data.transfer.TransferQueueStore
import com.dollchestra.aperire.data.remote.webdav.parseWebDavPropfindXml
import com.dollchestra.aperire.domain.book.extractLocalRelativeSubdirectories
import com.dollchestra.aperire.domain.library.CloudImportSource
import com.dollchestra.aperire.domain.library.CloudScanDirectory
import com.dollchestra.aperire.domain.library.TransferTopBarIndicatorState
import com.dollchestra.aperire.domain.library.TransferDirection
import com.dollchestra.aperire.domain.library.TransferSnapshot
import com.dollchestra.aperire.domain.library.TransferStatus
import com.dollchestra.aperire.domain.library.TransferTask
import com.dollchestra.aperire.domain.library.CloudUploadDestination
import com.dollchestra.aperire.domain.system.CloudServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CloudImportLogicTest {

    @Test
    fun parseWebDavPropfindXml_extractsDirectoriesFilesSizesAndDecodesUtf8() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/remote.php/dav/files/alice/Books/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype><d:collection/></d:resourcetype>
                  </d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/alice/Books/%E8%BD%BB%E5%B0%8F%E8%AF%B4/</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype><d:collection/></d:resourcetype>
                  </d:prop>
                </d:propstat>
              </d:response>
              <d:response>
                <d:href>/remote.php/dav/files/alice/Books/Three%20Body%20(1).epub</d:href>
                <d:propstat>
                  <d:prop>
                    <d:resourcetype/>
                    <d:getcontentlength>1048576</d:getcontentlength>
                    <d:getlastmodified>Mon, 23 Nov 2026 12:00:00 GMT</d:getlastmodified>
                  </d:prop>
                </d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()

        val entries = parseWebDavPropfindXml(
            xmlBody = xml,
            baseUrlEncodedPath = "/remote.php/dav/files/alice/",
            requestedPathFromBase = "/Books"
        )

        assertEquals(2, entries.size)

        val folder = entries[0]
        assertTrue(folder.isDirectory)
        assertEquals("轻小说", folder.name)
        assertEquals("/Books/轻小说", folder.idOrPath)

        val file = entries[1]
        assertFalse(file.isDirectory)
        assertEquals("Three Body (1).epub", file.name)
        assertEquals("/Books/Three Body (1).epub", file.idOrPath)
        assertEquals(1048576L, file.size)
        assertTrue(file.lastModifiedMillis > 0L)
    }

    @Test
    fun transferSnapshot_resolvesBidirectionalTopBarIndicatorStatesAndProgress() {
        val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/a.epub", "/Books/a.epub")
        val uploadDest = CloudUploadDestination(CloudServiceType.WebDAV, "/Books", "/Books")

        val hidden = TransferSnapshot()
        assertEquals(TransferTopBarIndicatorState.Hidden, hidden.indicatorState)
        assertNull(hidden.overallProgress)

        val downloading = TransferSnapshot(
            tasks = listOf(
                TransferTask(
                    taskId = "1",
                    direction = TransferDirection.Download,
                    fileName = "a.epub",
                    displayTitle = "a",
                    serviceType = CloudServiceType.WebDAV,
                    source = src,
                    totalBytes = 1000L,
                    transferredBytes = 500L,
                    status = TransferStatus.Downloading
                ),
                TransferTask(
                    taskId = "2",
                    direction = TransferDirection.Download,
                    fileName = "b.epub",
                    displayTitle = "b",
                    serviceType = CloudServiceType.WebDAV,
                    source = src.copy(remoteIdOrPath = "/Books/b.epub"),
                    totalBytes = 1000L,
                    transferredBytes = 1000L,
                    status = TransferStatus.Completed
                )
            ),
            activeBatchTaskIds = setOf("1", "2")
        )
        assertEquals(TransferTopBarIndicatorState.Downloading, downloading.indicatorState)
        assertEquals(0.75f, downloading.overallProgress!!, 0.001f)
        assertTrue(downloading.isForegroundServiceActive)

        val uploadingTask = TransferTask(
            taskId = "3",
            direction = TransferDirection.Upload,
            fileName = "c.epub",
            displayTitle = "c",
            serviceType = CloudServiceType.WebDAV,
            uploadDestination = uploadDest,
            bookId = 10L,
            localFileUri = "/sandbox/c.epub",
            totalBytes = 1000L,
            transferredBytes = 250L,
            status = TransferStatus.Uploading
        )
        val uploadingOnly = TransferSnapshot(
            tasks = listOf(uploadingTask),
            activeBatchTaskIds = setOf("3")
        )
        assertEquals(TransferTopBarIndicatorState.Uploading, uploadingOnly.indicatorState)
        assertEquals(0.25f, uploadingOnly.overallProgress!!, 0.001f)

        val bidirectional = TransferSnapshot(
            tasks = listOf(downloading.tasks[0], uploadingTask),
            activeBatchTaskIds = setOf("1", "3")
        )
        assertEquals(TransferTopBarIndicatorState.Bidirectional, bidirectional.indicatorState)

        val paused = downloading.copy(
            tasks = downloading.tasks.map {
                if (it.taskId == "1") it.copy(status = TransferStatus.Paused) else it
            }
        )
        assertEquals(TransferTopBarIndicatorState.Paused, paused.indicatorState)
        assertFalse(paused.isForegroundServiceActive)

        val completed = TransferSnapshot(
            tasks = listOf(
                downloading.tasks[1]
            ),
            activeBatchTaskIds = setOf("2"),
            batchCompletionToken = 1L,
            hasUnacknowledgedErrors = false
        )
        assertEquals(TransferTopBarIndicatorState.Completed, completed.indicatorState)

        val acknowledgedCompleted = completed.copy(acknowledgedCompletionToken = 1L)
        assertEquals(TransferTopBarIndicatorState.Hidden, acknowledgedCompleted.indicatorState)
        assertEquals(
            TransferTopBarIndicatorState.Completed,
            acknowledgedCompleted.copy(batchCompletionToken = 2L).indicatorState
        )

        val completedWithErrors = TransferSnapshot(
            tasks = listOf(
                downloading.tasks[1],
                downloading.tasks[0].copy(
                    status = TransferStatus.Failed,
                    transferredBytes = 200L,
                    errorMessage = "401"
                )
            ),
            activeBatchTaskIds = setOf("1", "2"),
            batchCompletionToken = 1L,
            hasUnacknowledgedErrors = true
        )
        assertEquals(TransferTopBarIndicatorState.CompletedWithErrors, completedWithErrors.indicatorState)
        assertEquals(0.6f, completedWithErrors.overallProgress!!, 0.001f)
        assertEquals(1200L, completedWithErrors.batchTransferredBytes)
        assertEquals(2000L, completedWithErrors.batchTotalBytes)
    }

    @Test
    fun queueStore_persistsAndReconcilesColdStartForDownloadAndUploadTasks() {
        val tempDir = Files.createTempDirectory("aperire_cloud_queue_test").toFile()
        try {
            val store = TransferQueueStore(tempDir)
            store.partsDir.mkdirs()

            val downloadingPart = store.partFileFor("task_dl").apply { writeBytes(ByteArray(320)) }
            val completedStrayPart = store.partFileFor("task_done").apply { writeBytes(ByteArray(64)) }
            val orphanPart = store.partFileFor("task_orphan").apply { writeBytes(ByteArray(128)) }

            val src = CloudImportSource(CloudServiceType.WebDAV, "/Books/book.epub", "/Books/book.epub")
            val dest = CloudUploadDestination(CloudServiceType.WebDAV, "/Uploads", "/Uploads")
            val initialState = PersistedTransferQueueState(
                tasks = listOf(
                    TransferTask(
                        taskId = "task_dl",
                        direction = TransferDirection.Download,
                        fileName = "book.epub",
                        displayTitle = "book",
                        serviceType = CloudServiceType.WebDAV,
                        source = src,
                        totalBytes = 1000L,
                        transferredBytes = 100L,
                        status = TransferStatus.Downloading,
                        targetCategoryIds = listOf(3L, 7L)
                    ),
                    TransferTask(
                        taskId = "task_ul",
                        direction = TransferDirection.Upload,
                        fileName = "local.epub",
                        displayTitle = "local",
                        serviceType = CloudServiceType.WebDAV,
                        uploadDestination = dest,
                        bookId = 99L,
                        localFileUri = "/sandbox/local.epub",
                        totalBytes = 2048L,
                        transferredBytes = 1024L,
                        status = TransferStatus.Uploading
                    ),
                    TransferTask(
                        taskId = "task_fail",
                        direction = TransferDirection.Download,
                        fileName = "fail.epub",
                        displayTitle = "fail",
                        serviceType = CloudServiceType.WebDAV,
                        source = src.copy(remoteIdOrPath = "/Books/fail.epub"),
                        totalBytes = 500L,
                        transferredBytes = 0L,
                        status = TransferStatus.Failed,
                        errorMessage = "HTTP 503"
                    ),
                    TransferTask(
                        taskId = "task_done",
                        direction = TransferDirection.Download,
                        fileName = "done.epub",
                        displayTitle = "done",
                        serviceType = CloudServiceType.WebDAV,
                        source = src.copy(remoteIdOrPath = "/Books/done.epub"),
                        totalBytes = 800L,
                        transferredBytes = 800L,
                        status = TransferStatus.Completed,
                        bookId = 42L
                    )
                ),
                activeBatchTaskIds = listOf("task_dl", "task_ul", "task_fail", "task_done"),
                hasUnacknowledgedErrors = true
            )

            store.save(initialState)
            val loaded = store.load()
            assertEquals(4, loaded.tasks.size)
            assertEquals(listOf(3L, 7L), loaded.tasks[0].targetCategoryIds)

            val reconciled = store.reconcileForColdStart(loaded)
            val restoredDl = reconciled.tasks.first { it.taskId == "task_dl" }
            val restoredUl = reconciled.tasks.first { it.taskId == "task_ul" }
            val restoredFail = reconciled.tasks.first { it.taskId == "task_fail" }
            val restoredDone = reconciled.tasks.first { it.taskId == "task_done" }

            assertEquals(TransferStatus.Paused, restoredDl.status)
            assertEquals(320L, restoredDl.transferredBytes)
            assertEquals(TransferStatus.Paused, restoredUl.status)
            assertEquals(0L, restoredUl.transferredBytes)
            assertEquals(TransferStatus.Failed, restoredFail.status)
            assertEquals("HTTP 503", restoredFail.errorMessage)
            assertEquals(TransferStatus.Completed, restoredDone.status)
            assertEquals(42L, restoredDone.bookId)
            assertTrue(reconciled.hasUnacknowledgedErrors)

            assertTrue(downloadingPart.exists())
            assertFalse(completedStrayPart.exists())
            assertFalse(orphanPart.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun cloudScanMemoryCache_supports5MinFreshSwrLocalRefilterAndAccountInvalidation() {
        val cache = CloudScanMemoryCache(freshTtlMillis = 5L * 60L * 1000L)
        val dir = CloudScanDirectory(
            id = "WebDAV:/Books",
            serviceType = CloudServiceType.WebDAV,
            remotePathOrId = "/Books",
            displayName = "Books",
            displayPath = "/Books"
        )
        val epubBook = CloudScannedBook(
            source = CloudImportSource(CloudServiceType.WebDAV, "/Books/a.epub", "/Books/a.epub"),
            name = "a.epub",
            size = 200_000L,
            lastModifiedMillis = 1000L,
            directoryDisplayName = "/Books",
            boundDirectoryId = dir.id
        )
        val tinyTxtBook = CloudScannedBook(
            source = CloudImportSource(CloudServiceType.WebDAV, "/Books/note.txt", "/Books/note.txt"),
            name = "note.txt",
            size = 10_000L,
            lastModifiedMillis = 1000L,
            directoryDisplayName = "/Books",
            boundDirectoryId = dir.id
        )

        cache.put(
            CloudCachedDirectoryBucket(
                directoryId = dir.id,
                serviceType = CloudServiceType.WebDAV,
                accountFingerprint = "https://dav.example/|alice",
                rawFiles = listOf(epubBook, tinyTxtBook),
                scannedAtMillis = 10_000L
            )
        )

        val fingerprints = mapOf(CloudServiceType.WebDAV to "https://dav.example/|alice")

        // 1. 5 分钟内直接 Fresh 命中，且本地改最小大小/扩展名过滤立即生效
        val freshLookup = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = fingerprints,
            supportedExtensions = setOf("epub", "txt"),
            minFileSizeKb = 50,
            nowMillis = 10_000L + 4L * 60L * 1000L
        )
        assertTrue(freshLookup.hasAllFresh)
        assertEquals(listOf("a.epub"), freshLookup.cachedBooks.map { it.name })

        val refilteredLookup = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = fingerprints,
            supportedExtensions = setOf("epub", "txt"),
            minFileSizeKb = 0,
            nowMillis = 10_000L + 4L * 60L * 1000L
        )
        assertTrue(refilteredLookup.hasAllFresh)
        assertEquals(listOf("a.epub", "note.txt"), refilteredLookup.cachedBooks.map { it.name })

        // 2. 超过 5 分钟进入 SWR：仍立刻返回 cachedBooks，同时标记为 stale 需要后台刷新
        val staleLookup = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = fingerprints,
            supportedExtensions = setOf("epub"),
            minFileSizeKb = 0,
            nowMillis = 10_000L + 6L * 60L * 1000L
        )
        assertFalse(staleLookup.hasAllFresh)
        assertTrue(staleLookup.hasAnyCached)
        assertEquals(setOf(dir.id), staleLookup.staleDirectoryIds)
        assertEquals(listOf("a.epub"), staleLookup.cachedBooks.map { it.name })

        // 3. 切换账号指纹立即失效为 missing
        val changedAccount = cache.lookup(
            directories = listOf(dir),
            accountFingerprints = mapOf(CloudServiceType.WebDAV to "https://dav.example/|bob"),
            supportedExtensions = setOf("epub"),
            minFileSizeKb = 0,
            nowMillis = 10_000L + 1_000L
        )
        assertFalse(changedAccount.hasAnyCached)
        assertEquals(setOf(dir.id), changedAccount.missingDirectoryIds)
    }

    @Test
    fun extractLocalRelativeSubdirectories_handlesSafTreeScanRootFallbackAndSanitization() {
        // 1. SAF tree + document：直接剥离 tree 根前缀还原多级相对子目录
        val treeNestedUri =
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2F%E8%BD%BB%E5%B0%8F%E8%AF%B4%2F%E6%9D%B1%E9%87%8E%2Fnovel.epub"
        assertEquals(
            listOf("轻小说", "東野"),
            extractLocalRelativeSubdirectories(treeNestedUri)
        )

        // 2. 位于 SAF tree 根目录本身的文件 -> 空列表（不重复嵌套根目录）
        val treeRootFileUri =
            "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Froot.epub"
        assertEquals(emptyList<String>(), extractLocalRelativeSubdirectories(treeRootFileUri))

        // 3. 单文件 SAF URI 命中扫描根 -> 还原相对于最深扫描根的多级子目录
        val scanDirs = listOf(
            "content://com.android.externalstorage.documents/tree/primary%3ABooks",
            "content://com.android.externalstorage.documents/tree/primary%3ABooks%2FArchive"
        )
        val singleMatchedUri =
            "content://com.android.externalstorage.documents/document/primary%3ABooks%2FArchive%2F2026%2FSciFi%2Fa.epub"
        assertEquals(
            listOf("2026", "SciFi"),
            extractLocalRelativeSubdirectories(singleMatchedUri, scanDirs)
        )

        // 4. 单文件 SAF URI 未命中扫描根 -> 仅回退保留 1 级直接父目录
        val singleUnmatchedUri =
            "content://com.android.externalstorage.documents/document/primary%3ADownload%2F%E7%A7%91%E5%B9%BB%2Fa.epub"
        assertEquals(
            listOf("科幻"),
            extractLocalRelativeSubdirectories(singleUnmatchedUri, scanDirs)
        )

        // 5. media / 云端来源 -> 空列表
        assertEquals(
            emptyList<String>(),
            extractLocalRelativeSubdirectories("content://media/external/file/1234")
        )
        assertEquals(
            emptyList<String>(),
            extractLocalRelativeSubdirectories("webdav://Books/a.epub")
        )

        // 6. CloudUploadDestination 展示路径正确拼接多级目录
        val webDavDest = CloudUploadDestination(
            serviceType = CloudServiceType.WebDAV,
            parentRemoteIdOrPath = "/Books",
            directoryDisplayPath = "/Books",
            relativeSubdirectories = listOf("轻小说", "東野")
        )
        assertEquals("/Books/轻小说/東野", webDavDest.resolveDisplayDirectory())
        assertEquals("/Books/轻小说/東野/novel.epub", webDavDest.resolveDisplayPath("novel.epub"))

        val driveDest = CloudUploadDestination(
            serviceType = CloudServiceType.GoogleDrive,
            parentRemoteIdOrPath = "root",
            directoryDisplayPath = "My Drive",
            relativeSubdirectories = listOf("轻小说", "東野")
        )
        assertEquals("My Drive / 轻小说 / 東野", driveDest.resolveDisplayDirectory())
        assertEquals("My Drive / 轻小说 / 東野 / novel.epub", driveDest.resolveDisplayPath("novel.epub"))
    }

    @Test
    fun localImportTasks_resolveIndicatorProgressAndColdStart() {
        val localQueued = TransferTask(
            taskId = "local_1",
            direction = TransferDirection.LocalImport,
            fileName = "first.epub",
            displayTitle = "first",
            serviceType = null,
            localFileUri = "content://tree/books/first.epub",
            knownLastModified = 12345L,
            isReference = true,
            totalBytes = 1000L,
            transferredBytes = 0L,
            status = TransferStatus.Importing,
            targetCategoryIds = listOf(5L)
        )
        val localSecond = TransferTask(
            taskId = "local_2",
            direction = TransferDirection.LocalImport,
            fileName = "second.epub",
            displayTitle = "second",
            serviceType = null,
            localFileUri = "content://tree/books/second.epub",
            totalBytes = 1000L,
            transferredBytes = 0L,
            status = TransferStatus.Queued
        )

        val initialLocalBatch = TransferSnapshot(
            tasks = listOf(localQueued, localSecond),
            activeBatchTaskIds = setOf("local_1", "local_2")
        )
        assertEquals(TransferTopBarIndicatorState.Importing, initialLocalBatch.indicatorState)
        assertNull(localQueued.progress)
        assertNull(initialLocalBatch.overallProgress)
        assertEquals(0L, initialLocalBatch.batchTransferredBytes)
        assertEquals(2000L, initialLocalBatch.batchTotalBytes)

        val halfDoneLocalBatch = TransferSnapshot(
            tasks = listOf(
                localQueued.copy(status = TransferStatus.Completed, transferredBytes = 1000L, bookId = 7L),
                localSecond.copy(status = TransferStatus.Importing)
            ),
            activeBatchTaskIds = setOf("local_1", "local_2")
        )
        assertEquals(TransferTopBarIndicatorState.Importing, halfDoneLocalBatch.indicatorState)
        assertEquals(0.5f, halfDoneLocalBatch.overallProgress!!, 0.001f)
        assertEquals(1000L, halfDoneLocalBatch.batchTransferredBytes)

        val uploadTask = TransferTask(
            taskId = "ul_1",
            direction = TransferDirection.Upload,
            fileName = "c.epub",
            displayTitle = "c",
            serviceType = CloudServiceType.WebDAV,
            uploadDestination = CloudUploadDestination(CloudServiceType.WebDAV, "/Books", "/Books"),
            bookId = 10L,
            localFileUri = "/sandbox/c.epub",
            totalBytes = 1000L,
            transferredBytes = 200L,
            status = TransferStatus.Uploading
        )
        val mixedWithUpload = TransferSnapshot(
            tasks = listOf(localQueued, uploadTask),
            activeBatchTaskIds = setOf("local_1", "ul_1")
        )
        assertEquals(TransferTopBarIndicatorState.Bidirectional, mixedWithUpload.indicatorState)

        // Cold-start reconciliation turns running local imports into Paused with zeroed transferredBytes
        val tempDir = Files.createTempDirectory("aperire_local_queue_test").toFile()
        try {
            val store = TransferQueueStore(tempDir)
            store.save(
                PersistedTransferQueueState(
                    tasks = listOf(localQueued, localSecond),
                    activeBatchTaskIds = listOf("local_1", "local_2")
                )
            )
            val reconciled = store.reconcileForColdStart(store.load())
            assertEquals(2, reconciled.tasks.size)
            val restored = reconciled.tasks.first { it.taskId == "local_1" }
            assertEquals(TransferDirection.LocalImport, restored.direction)
            assertNull(restored.serviceType)
            assertEquals(TransferStatus.Paused, restored.status)
            assertEquals(0L, restored.transferredBytes)
            assertEquals(12345L, restored.knownLastModified)
            assertTrue(restored.isReference)
            assertEquals(listOf(5L), restored.targetCategoryIds)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
