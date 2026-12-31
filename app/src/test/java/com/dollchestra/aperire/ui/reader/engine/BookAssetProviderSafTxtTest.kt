package com.dollchestra.aperire.ui.reader.engine

import android.content.ComponentCallbacks2
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.dollchestra.aperire.data.parser.BookSessionPool
import com.dollchestra.aperire.data.parser.TxtParser
import com.dollchestra.aperire.data.storage.BookStorageHelper
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.ChapterBundlePayload
import com.dollchestra.aperire.domain.reader.ChapterBundleWireCodec
import com.dollchestra.aperire.domain.reader.READER_BUNDLE_WIRE_MIME
import com.dollchestra.aperire.domain.reader.ReaderJson
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BookAssetProviderSafTxtTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        TestSafTxtProvider.reset()
        Robolectric.buildContentProvider(TestSafTxtProvider::class.java)
            .create(TestSafTxtProvider.AUTHORITY)
    }

    @After
    fun tearDown() {
        TestSafTxtProvider.reset()
        BookSessionPool.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        tempFiles.forEach { it.delete() }
        tempFiles.clear()
    }

    @Test
    fun provideAsset_readsSafContentUriTxtChaptersAndClosesDescriptorOnEvict() {
        val txtContent = "山海经·选\n\n第一章 南山经\n\n南山经之首曰鹊山。\n\n第二章 西山经\n\n西山经华山之首。\n"
        val txtFile = createTempTxtFile(txtContent)
        val parsed = TxtParser.parseBook(txtFile, "山海经")
        assertEquals(3, parsed.chapters.size)

        val uri = Uri.parse("content://${TestSafTxtProvider.AUTHORITY}/shanhaijing.txt")
        val openedPfds = CopyOnWriteArrayList<ParcelFileDescriptor>()
        TestSafTxtProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri) {
                ParcelFileDescriptor.open(txtFile, ParcelFileDescriptor.MODE_READ_ONLY).also {
                    openedPfds.add(it)
                }
            } else {
                null
            }
        }

        val book = Book(
            id = 92L,
            bookUuid = "saf-txt-shanhaijing",
            title = "山海经",
            totalChapters = parsed.chapters.size,
            wordCount = parsed.wordCount,
            source = BookSource(
                bookId = 92L,
                localFileUri = uri.toString(),
                fileSize = txtFile.length(),
                format = BookFormat.TXT.extension,
                charset = parsed.charset
            )
        )
        val provider = BookAssetProvider(context, book, { parsed.chapters })
        try {
            val ch0 = decodeChapterBundle(provider, book.bookUuid, parsed.chapters[0])
            assertEquals(0, ch0.chapterIndex)
            assertTrue(ch0.sectionHtml.contains("山海经·选"))

            val ch1 = decodeChapterBundle(provider, book.bookUuid, parsed.chapters[1])
            assertEquals(1, ch1.chapterIndex)
            assertTrue(ch1.sectionHtml.contains("南山经之首曰鹊山"))

            val ch2 = decodeChapterBundle(provider, book.bookUuid, parsed.chapters[2])
            assertEquals(2, ch2.chapterIndex)
            assertTrue(ch2.sectionHtml.contains("西山经华山之首"))

            assertTrue(provider.hasOpenTxtChannel())
            assertEquals(1, openedPfds.size)
        } finally {
            provider.close()
            BookSessionPool.evict(book.id)
        }

        assertFalse(openedPfds.single().fileDescriptor.valid())
    }

    @Test
    fun openReadChannel_supportsBothSandboxAndSafAndClosesResources() {
        val txtContent = "第一章 测试\n正文内容\n"
        val txtFile = createTempTxtFile(txtContent)
        val parsed = TxtParser.parseBook(txtFile, "测试")
        val chapter = parsed.chapters.single()

        BookStorageHelper.openReadChannel(context, txtFile.absolutePath).use { source ->
            val blocks = TxtParser.extractChapterBlocks(source.channel, parsed.charset, chapter)
            assertEquals(listOf("第一章 测试", "正文内容"), blocks)
        }

        val uri = Uri.parse("content://${TestSafTxtProvider.AUTHORITY}/channel.txt")
        val openedPfds = CopyOnWriteArrayList<ParcelFileDescriptor>()
        TestSafTxtProvider.onOpenFile = { requestedUri, _ ->
            if (requestedUri == uri) {
                ParcelFileDescriptor.open(txtFile, ParcelFileDescriptor.MODE_READ_ONLY).also {
                    openedPfds.add(it)
                }
            } else {
                null
            }
        }

        BookStorageHelper.openReadChannel(context, uri.toString()).use { source ->
            val blocks = TxtParser.extractChapterBlocks(source.channel, parsed.charset, chapter)
            assertEquals(listOf("第一章 测试", "正文内容"), blocks)
            assertTrue(source.channel.isOpen)
        }
        assertEquals(1, openedPfds.size)
        assertFalse(openedPfds.single().fileDescriptor.valid())
    }

    private fun decodeChapterBundle(
        provider: BookAssetProvider,
        bookUuid: String,
        chapter: Chapter
    ): ChapterBundlePayload {
        val resp = provider.provideAsset(BookAssetProvider.buildChapterUrl(bookUuid, chapter))
        assertEquals(200, resp?.statusCode)
        assertEquals(READER_BUNDLE_WIRE_MIME, resp?.mimeType)
        val bytes = resp?.data?.use { it.readBytes() } ?: ByteArray(0)
        return ChapterBundleWireCodec.decode(bytes).also {
            assertTrue(it.preAnnotated)
            assertFalse(it.hasInlineColors)
            assertFalse(it.hasFootnoteCandidates)
        }
    }

    private fun createTempTxtFile(content: String): File {
        return File.createTempFile("saf_txt_test_", ".txt").apply {
            deleteOnExit()
            writeText(content, Charsets.UTF_8)
            tempFiles.add(this)
        }
    }

    class TestSafTxtProvider : ContentProvider() {
        companion object {
            const val AUTHORITY = "com.dollchestra.aperire.test.saf.txt"

            @Volatile
            var onOpenFile: ((Uri, String) -> ParcelFileDescriptor?)? = null

            fun reset() {
                onOpenFile = null
            }
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = null

        override fun getType(uri: Uri): String = "text/plain"

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? =
            onOpenFile?.invoke(uri, mode)
    }
}
