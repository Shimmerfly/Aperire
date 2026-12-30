package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTest {

    @Test
    fun formatFileSize_zeroAndNegative() {
        assertEquals("0 B", 0L.formatFileSize())
        assertEquals("0 B", (-100L).formatFileSize())
    }

    @Test
    fun formatFileSize_bytes() {
        assertEquals("512 B", 512L.formatFileSize())
        assertEquals("1023 B", 1023L.formatFileSize())
    }

    @Test
    fun formatFileSize_kilobytes() {
        assertEquals("1.0 KB", 1024L.formatFileSize())
        assertEquals("50.0 KB", (50L * 1024L).formatFileSize())
    }

    @Test
    fun formatFileSize_megabytes() {
        assertEquals("1.0 MB", (1024L * 1024L).formatFileSize())
        assertEquals("1.5 MB", (1572864L).formatFileSize())
    }

    @Test
    fun formatFileSize_gigabytes() {
        assertEquals("2.0 GB", (2L * 1024L * 1024L * 1024L).formatFileSize())
    }

    @Test
    fun formatFileSize_customDecimals() {
        val size = 1572864L
        assertEquals("1.50 MB", size.formatFileSize(decimals = 2))
    }

    @Test
    fun isOpeningAsCover_respectsFormatCoverPathAndProbeState() {
        fun sampleBook(
            format: String,
            coverPath: String?,
            coverProbeState: CoverProbeState
        ) = Book(
            id = 1L,
            bookUuid = "uuid-1",
            title = "Sample",
            totalChapters = 3,
            coverPath = coverPath,
            coverProbeState = coverProbeState,
            source = BookSource(
                bookId = 1L,
                localFileUri = "/sandbox/uuid-1.$format",
                fileSize = 1024L,
                format = format,
                charset = "UTF-8"
            )
        )

        assertTrue(sampleBook("epub", null, CoverProbeState.UNPROBED).isOpeningAsCover(0))
        assertTrue(sampleBook("EPUB", null, CoverProbeState.UNPROBED).isOpeningAsCover(0))
        assertTrue(sampleBook("epub", "covers/uuid-1.jpg", CoverProbeState.READY).isOpeningAsCover(0))
        assertFalse(sampleBook("epub", null, CoverProbeState.MISSING).isOpeningAsCover(0))
        assertFalse(sampleBook("epub", "covers/uuid-1.jpg", CoverProbeState.READY).isOpeningAsCover(1))

        assertFalse(sampleBook("txt", null, CoverProbeState.UNPROBED).isOpeningAsCover(0))
        assertFalse(sampleBook("txt", null, CoverProbeState.MISSING).isOpeningAsCover(0))
        assertTrue(sampleBook("txt", "covers/uuid-1.jpg", CoverProbeState.READY).isOpeningAsCover(0))
    }

    @Test
    fun importOriginAndPathExtraction_handlesLocalWebDavAndGoogleDrive() {
        fun sampleBook(sourceUri: String?, sourceDisplayPath: String? = null) = Book(
            id = 1L,
            bookUuid = "uuid-1",
            title = "雪国",
            totalChapters = 3,
            source = BookSource(
                bookId = 1L,
                originType = BookSourceOrigin.inferFromUri(sourceUri),
                originUri = sourceUri,
                originDisplayPath = sourceDisplayPath,
                localFileUri = "/sandbox/uuid-1.epub",
                fileSize = 1024L,
                format = "epub",
                charset = "UTF-8"
            )
        )

        val gdriveWithPath = sampleBook(
            sourceUri = "gdrive://1AbCdEfGhIjK",
            sourceDisplayPath = "My Drive/Books/日本文学/雪国.epub"
        )
        assertEquals(BookImportOrigin.GoogleDrive, gdriveWithPath.resolveImportOrigin())
        assertEquals("日本文学", gdriveWithPath.extractOriginalDirectoryName())
        assertEquals("My Drive/Books/日本文学", gdriveWithPath.extractCloudDirectoryPath())

        val gdriveLegacy = sampleBook(sourceUri = "gdrive://1AbCdEfGhIjK")
        assertEquals(BookImportOrigin.GoogleDrive, gdriveLegacy.resolveImportOrigin())
        assertNull(gdriveLegacy.extractOriginalDirectoryName())
        assertNull(gdriveLegacy.extractCloudDirectoryPath())

        val webDavSingleFolder = sampleBook(sourceUri = "webdav://Books/%E9%9B%AA%E5%9B%BD.epub")
        assertEquals(BookImportOrigin.WebDAV, webDavSingleFolder.resolveImportOrigin())
        assertEquals("Books", webDavSingleFolder.extractOriginalDirectoryName())
        assertEquals("/Books", webDavSingleFolder.extractCloudDirectoryPath())

        val webDavRoot = sampleBook(sourceUri = "webdav://book.epub", sourceDisplayPath = "/book.epub")
        assertNull(webDavRoot.extractOriginalDirectoryName())
        assertEquals("/", webDavRoot.extractCloudDirectoryPath())

        val localBook = sampleBook(
            sourceUri = "content://com.android.externalstorage.documents/document/primary%3ABooks%2FNovels%2Fbook.epub"
        )
        assertEquals(BookImportOrigin.Local, localBook.resolveImportOrigin())
        assertEquals("Novels", localBook.extractOriginalDirectoryName())
        assertNull(localBook.extractCloudDirectoryPath())
    }

    @Test
    fun validCoverColorProfile_requiresMatchingHashVersionAndCoverPath() {
        val hash = "0123456789abcdef0123456789abcdef"
        val validProfile = CoverColorProfile(
            version = CoverColorProfile.CURRENT_VERSION,
            coverHash = hash,
            isThemeChromatic = true,
            themePrimaryArgb = 0xFF2B5B9E.toInt(),
            themeTertiaryArgb = null,
            roamHueDegrees = 215f,
            roamSaturation = 0.56f,
            roamLightness = 0.39f,
        )
        val readyBook = Book(
            id = 1L,
            bookUuid = "uuid-color",
            title = "Color Book",
            coverPath = "covers/$hash.webp",
            coverHash = hash,
            coverProbeState = CoverProbeState.READY,
            coverColorProfile = validProfile,
        )
        assertEquals(validProfile, readyBook.validCoverColorProfile())
        assertNull(readyBook.copy(coverHash = "fedcba9876543210fedcba9876543210").validCoverColorProfile())
        assertNull(readyBook.copy(coverPath = null).validCoverColorProfile())
        assertNull(
            readyBook.copy(
                coverColorProfile = validProfile.copy(version = CoverColorProfile.CURRENT_VERSION + 1)
            ).validCoverColorProfile()
        )
    }
}
