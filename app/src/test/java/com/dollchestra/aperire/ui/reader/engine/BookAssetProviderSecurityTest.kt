package com.dollchestra.aperire.ui.reader.engine

import android.content.ComponentCallbacks2
import android.content.Context
import com.dollchestra.aperire.data.parser.BookArchiveOpener
import com.dollchestra.aperire.data.parser.BookSessionPool
import com.dollchestra.aperire.domain.book.Book
import com.dollchestra.aperire.domain.book.BookFormat
import com.dollchestra.aperire.domain.book.BookSource
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.reader.READER_VIRTUAL_ORIGIN
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BookAssetProviderSecurityTest {

    private lateinit var context: Context
    private val tempFiles = mutableListOf<File>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @After
    fun tearDown() {
        BookSessionPool.trimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        tempFiles.forEach { it.delete() }
        tempFiles.clear()
    }

    @Test
    fun provideGlobalAsset_blocksFontPathTraversalAndAbsolutePaths() {
        val secretFile = File(context.filesDir, "secret_probe.txt").apply {
            writeText("sensitive-data")
            deleteOnExit()
        }
        try {
            val traversalUrls = listOf(
                "${READER_VIRTUAL_ORIGIN}__aperire/fonts/..%2Fsecret_probe.txt",
                "${READER_VIRTUAL_ORIGIN}__aperire/fonts/../secret_probe.txt",
                "${READER_VIRTUAL_ORIGIN}__aperire/fonts/%2F${secretFile.absolutePath.removePrefix("/")}",
                "${READER_VIRTUAL_ORIGIN}__aperire/fonts/..%2Fsecret_probe.ttf",
            )
            for (url in traversalUrls) {
                val resp = ReaderAssetCache.provideGlobalAsset(context, url)
                assertNotNull("Expected 404 response for $url", resp)
                assertEquals("Traversal URL must be blocked: $url", 404, resp?.statusCode)
                resp?.data?.close()
            }
        } finally {
            secretFile.delete()
        }
    }

    @Test
    fun provideAsset_blocksArchiveJsAndSanitizesArchiveCss() {
        val tempZip = File.createTempFile("book_asset_security_", ".epub").apply {
            deleteOnExit()
            tempFiles.add(this)
        }
        ZipOutputStream(FileOutputStream(tempZip)).use { zip ->
            zip.putNextEntry(ZipEntry("Text/ch0.xhtml"))
            zip.write("<html><body><p>Safe</p></body></html>".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("Scripts/evil.js"))
            zip.write("alert(1)".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("Styles/book.css"))
            zip.write(
                """
                @import url("https://evil.example/track.css");
                .bg { background: url("https://evil.example/pixel.png"); }
                .local { background: url("../Images/ok.png"); }
                """.trimIndent().toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val book = Book(
            id = 99L,
            bookUuid = "sec-epub",
            title = "Security Book",
            totalChapters = 1,
            source = BookSource(
                bookId = 99L,
                localFileUri = tempZip.absolutePath,
                fileSize = tempZip.length(),
                format = BookFormat.EPUB.extension,
                charset = "UTF-8",
            ),
        )
        val chapters = listOf(Chapter(bookId = 99L, index = 0, title = "Ch 0", resourcePath = "Text/ch0.xhtml"))
        val provider = BookAssetProvider(
            context = context,
            book = book,
            chaptersProvider = { chapters },
            archiveFactory = { BookArchiveOpener.open(tempZip, "epub") },
        )
        try {
            val jsResp = provider.provideAsset("${provider.virtualDomain}Scripts/evil.js")
            assertEquals(404, jsResp?.statusCode)
            jsResp?.data?.close()

            val cssResp = provider.provideAsset("${provider.virtualDomain}Styles/book.css")
            assertEquals(200, cssResp?.statusCode)
            val cssText = cssResp?.data?.bufferedReader()?.use { it.readText() }.orEmpty()
            assertFalse(cssText.contains("evil.example"))
            assertTrue(cssText.contains("../Images/ok.png"))
        } finally {
            provider.close()
        }
    }
}
