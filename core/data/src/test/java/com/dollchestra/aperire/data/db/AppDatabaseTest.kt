package com.dollchestra.aperire.data.db

import com.dollchestra.aperire.data.repository.ExistingBookFingerprints
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFingerprint
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.BookSourceOrigin
import com.dollchestra.aperire.domain.book.BookTombstone
import com.dollchestra.aperire.domain.book.Bookmark
import com.dollchestra.aperire.domain.book.CoverProbeState
import com.dollchestra.aperire.domain.book.ShelfState
import com.dollchestra.aperire.domain.book.SourceAvailability
import com.dollchestra.aperire.domain.library.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppDatabaseTest {

    @Test
    fun testCategoryEntityMapping() {
        val domain = Category(
            id = 10L,
            name = "科幻",
            displayOrder = 2,
            createdAt = 1000L,
            updatedAt = 1500L
        )
        val entity = CategoryEntity.fromDomain(domain)
        assertEquals(10L, entity.id)
        assertEquals("科幻", entity.name)
        assertEquals(2, entity.displayOrder)
        assertEquals(1000L, entity.createdAt)
        assertEquals(1500L, entity.updatedAt)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testBookmarkEntityMapping() {
        val domain = Bookmark(
            id = 5L,
            bookmarkUuid = "bookmark-uuid-5",
            bookId = 1L,
            chapterIndex = 3,
            charOffset = 120,
            chapterTitle = "第三章",
            title = "精彩一幕",
            snippet = "这是摘要内容",
            createdAt = 2000L
        )
        val entity = BookmarkEntity.fromDomain(domain)
        assertEquals(5L, entity.id)
        assertEquals("bookmark-uuid-5", entity.bookmarkUuid)
        assertEquals(1L, entity.bookId)
        assertEquals(3, entity.chapterIndex)
        assertEquals(120, entity.charOffset)
        assertEquals("第三章", entity.chapterTitle)
        assertEquals("精彩一幕", entity.title)
        assertEquals("这是摘要内容", entity.snippet)
        assertEquals(2000L, entity.createdAt)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testChapterEntityMapping() {
        val domain = com.dollchestra.aperire.domain.book.Chapter(
            bookId = 100L,
            index = 5,
            title = "第五章",
            startByteOffset = 1024L,
            byteLength = 2048L,
            resourcePath = "Text/ch05.xhtml",
            charCount = 1500L
        )
        val entity = ChapterEntity.fromDomain(domain)
        assertEquals(100L, entity.bookId)
        assertEquals(5, entity.index)
        assertEquals("第五章", entity.title)
        assertEquals(1024L, entity.startByteOffset)
        assertEquals(2048L, entity.byteLength)
        assertEquals("Text/ch05.xhtml", entity.resourcePath)
        assertEquals(1500L, entity.charCount)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testReadingHistoryEntityMapping() {
        val domain = com.dollchestra.aperire.domain.library.ReadingSession(
            bookId = 1L,
            startedAt = 1000L,
            endedAt = 2000L,
            startChapterIndex = 0,
            endChapterIndex = 2
        )
        val entity = ReadingHistoryEntity.fromDomain(domain)
        assertEquals(1L, entity.bookId)
        assertEquals(1000L, entity.startedAt)
        assertEquals(2000L, entity.endedAt)
        assertEquals(0, entity.startChapterIndex)
        assertEquals(2, entity.endChapterIndex)

        val convertedBack = entity.toDomain()
        assertEquals(domain, convertedBack)
    }

    @Test
    fun testBookAndSourceEntityMapping() {
        val source = BookSource(
            bookId = 1L,
            originType = BookSourceOrigin.LOCAL_SANDBOX,
            originUri = "content://com.android.providers.media.documents/document/1234",
            originDisplayPath = "/Books/三体.epub",
            localFileUri = "/data/user/0/books/uuid.epub",
            originalFileName = "三体.epub",
            fileHash = "abc123def456",
            fileSize = 1024000L,
            format = "epub",
            charset = "UTF-8",
            fileLastModified = 1800L,
            attachedAt = 1000L
        )
        val domain = Book(
            id = 1L,
            bookUuid = "test-uuid-1234",
            shelfState = ShelfState.ON_SHELF,
            shelfStateUpdatedAt = 1000L,
            title = "三体",
            author = "刘慈欣",
            description = "硬科幻小说",
            series = "地球往事",
            seriesPosition = 1.0f,
            coverPath = "covers/deadbeef00112233.webp",
            coverHash = "deadbeef00112233",
            coverUpdatedAt = 1100L,
            coverProbeState = CoverProbeState.READY,
            wordCount = 200000L,
            totalChapters = 35,
            metadataUpdatedAt = 1200L,
            createdAt = 1000L,
            lastReadAt = 2000L,
            source = source
        )
        val entity = BookEntity.fromDomain(domain)
        val sourceEntity = BookSourceEntity.fromDomain(source)
        assertEquals(domain.id, entity.id)
        assertEquals(domain.title, entity.title)
        assertEquals(domain.author, entity.author)
        assertEquals(domain.description, entity.description)
        assertEquals(domain.coverHash, entity.coverHash)
        assertEquals(ShelfState.ON_SHELF, entity.shelfState)
        assertEquals(domain.originalFileName, sourceEntity.originalFileName)
        assertEquals(domain.sourceUri, sourceEntity.originUri)
        assertEquals(domain.fileHash, sourceEntity.fileHash)
        assertEquals(domain.fileUri, sourceEntity.localFileUri)
        assertEquals(domain.fileSize, sourceEntity.fileSize)

        val convertedWithoutSource = entity.toDomain()
        assertEquals(domain.description, convertedWithoutSource.description)
        assertFalse(convertedWithoutSource.hasLocalSource)
        assertEquals(SourceAvailability.UNATTACHED, convertedWithoutSource.sourceAvailability)

        val manifest = BookEntity.extractManifest(domain)
        val convertedBack = entity.toDomain(source = sourceEntity, manifest = manifest)
        assertEquals(domain, convertedBack)
        assertTrue(convertedBack.isOnShelf)
        assertTrue(convertedBack.hasLocalSource)
        assertEquals(SourceAvailability.READY_LOCAL, convertedBack.sourceAvailability)
    }

    @Test
    fun testBookFingerprintAndTombstoneEntityMapping() {
        val fingerprint = BookFingerprint(
            bookId = 7L,
            fileHash = "0123456789abcdef0123456789abcdef",
            fileSize = 65536L,
            format = "epub",
            recordedAt = 5000L
        )
        assertEquals(fingerprint, BookFingerprintEntity.fromDomain(fingerprint).toDomain())

        val tombstone = BookTombstone(
            bookUuid = "purged-book-uuid",
            purgedAt = 9000L
        )
        assertEquals(tombstone, BookTombstoneEntity.fromDomain(tombstone).toDomain())
    }

    @Test
    fun testBookEntityCoverProbeStateRoundTrip() {
        val base = Book(
            id = 2L,
            bookUuid = "probe-uuid",
            title = "无封面测试书",
            totalChapters = 10,
            createdAt = 1000L
        )
        for (state in CoverProbeState.entries) {
            val coverHash = if (state == CoverProbeState.READY) "0011223344556677" else null
            val coverPath = coverHash?.let { "covers/$it.webp" }
            val domain = base.copy(coverPath = coverPath, coverHash = coverHash, coverProbeState = state)
            val roundTripped = BookEntity.fromDomain(domain).toDomain()
            assertEquals(domain, roundTripped)
        }
    }

    @Test
    fun testExistingBookFingerprintsMatching() {
        val fingerprints = ExistingBookFingerprints(
            sourceUris = setOf("content://tree/doc/1"),
            fileNamesAndSizes = setOf("BookA.epub" to 5000L),
            titlesAndSizes = setOf("bookb" to 3000L),
            fileHashes = setOf("hash12345678")
        )

        // Hash match
        assertTrue(fingerprints.matches(null, "AnyName.epub", 9999L, fileHash = "hash12345678"))
        // FileName + Size match
        assertTrue(fingerprints.matches(null, "BookA.epub", 5000L))
        // Title (cleaned) + Size match
        assertTrue(fingerprints.matches(null, "BookB.epub", 3000L))
        // Non-match
        assertFalse(fingerprints.matches(null, "BookC.epub", 1000L))
        assertFalse(fingerprints.matches(null, "BookA.epub", 9999L))
    }

    @Test
    fun testBookMetadataPayload_compactEncodingUnknownKeysAndMerge() {
        assertEquals(null, BookMetadataPayload().encodeOrNull())
        assertEquals(null, BookMetadataPayload(publisher = "   ", isbn = "").encodeOrNull())

        val rich = BookMetadataPayload(
            originalTitle = "三体",
            publisher = "重庆出版社",
            isbn = "978-7-229-03093-3",
            primaryWritingMode = "vertical-rl",
        )
        val encoded = rich.encodeOrNull()!!
        assertFalse("Empty fields must not bloat JSON: $encoded", encoded.contains("subtitle"))
        assertEquals(rich, BookMetadataPayload.decode(encoded))

        val decodedFuture = BookMetadataPayload.decode(
            """{"publisher":"未来社","futureField":"ignored-safely","futureNumber":42}"""
        )
        assertEquals("未来社", decodedFuture.publisher)
        assertEquals(null, decodedFuture.isbn)

        val other = BookMetadataPayload(
            publisher = "新版出版社",
            translator = "译者甲",
        )
        val archiveFirst = rich.mergeWith(other, preferOther = false)
        assertEquals("重庆出版社", archiveFirst.publisher)
        assertEquals("译者甲", archiveFirst.translator)

        val remoteFirst = rich.mergeWith(other, preferOther = true)
        assertEquals("新版出版社", remoteFirst.publisher)
        assertEquals("978-7-229-03093-3", remoteFirst.isbn)
        assertEquals("译者甲", remoteFirst.translator)
    }
}
