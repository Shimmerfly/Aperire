package com.dollchestra.aperire.domain.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookMetadataEditTest {

    @Test
    fun sanitize_normalizesCreatorsSubjectsIsbnLanguageAndSeries() {
        val raw = BookMetadataDraft(
            title = "  ソードアート・オンライン  ",
            author = "Tolkien, J. R. R. / 川原礫 / 川原礫",
            series = "   ",
            seriesPosition = 3f,
            subjects = "轻小说，科幻、 轻小说 ; 冒险",
            isbn = "ISBN: 978-4-04-867760-8",
            language = "zh_cn",
        )
        val sanitized = BookMetadataSanitizer.sanitize(raw)

        assertEquals("ソードアート・オンライン", sanitized.title)
        assertEquals("Tolkien, J. R. R. / 川原礫", sanitized.author)
        assertNull(sanitized.series)
        assertNull(sanitized.seriesPosition)
        assertEquals("轻小说, 科幻, 冒险", sanitized.subjects)
        assertEquals("978-4-04-867760-8", sanitized.isbn)
        assertEquals("zh-CN", sanitized.language)
    }

    @Test
    fun normalizeLanguageTag_mapsIso639AndPreservesValidBcp47Subtags() {
        assertEquals("ru", BookMetadataSanitizer.normalizeLanguageTag("rus"))
        assertEquals("ru-RU", BookMetadataSanitizer.normalizeLanguageTag("rus_ru"))
        assertEquals("fr", BookMetadataSanitizer.normalizeLanguageTag("fre"))
        assertEquals("de", BookMetadataSanitizer.normalizeLanguageTag("ger"))
        assertEquals("zh-Hans-CN", BookMetadataSanitizer.normalizeLanguageTag("chi_hans_cn"))
        assertEquals("ja", BookMetadataSanitizer.normalizeLanguageTag("jpn; en"))
        assertEquals("ja", BookMetadataSanitizer.normalizeLanguageTag("jp"))
        assertEquals("he", BookMetadataSanitizer.normalizeLanguageTag("iw"))
        assertEquals("uk", BookMetadataSanitizer.normalizeLanguageTag("ukr"))
        assertEquals("sr-Cyrl-RS", BookMetadataSanitizer.normalizeLanguageTag("sr_cyrl_rs"))
        assertEquals("es-419", BookMetadataSanitizer.normalizeLanguageTag("spa-419"))
        assertEquals("haw", BookMetadataSanitizer.normalizeLanguageTag("haw"))
        assertNull(BookMetadataSanitizer.normalizeLanguageTag("und"))
        assertNull(BookMetadataSanitizer.normalizeLanguageTag("zxx"))
        assertNull(BookMetadataSanitizer.normalizeLanguageTag("unknown_lang"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sanitize_rejectsBlankTitle() {
        BookMetadataSanitizer.sanitize(BookMetadataDraft(title = "   "))
    }

    @Test
    fun isValidIsbn_validatesIsbn10AndIsbn13() {
        assertTrue(BookMetadataSanitizer.isValidIsbn("978-4-04-867760-8"))
        assertTrue(BookMetadataSanitizer.isValidIsbn("0-306-40615-2"))
        assertTrue(BookMetadataSanitizer.isValidIsbn("0-8044-2957-X"))
        assertFalse(BookMetadataSanitizer.isValidIsbn("978-4-04-867760-9"))
        assertFalse(BookMetadataSanitizer.isValidIsbn("12345"))
    }

    @Test
    fun computeChangedFields_detectsEditsAndExplicitClears() {
        val original = Book(
            id = 1L,
            title = "Old Title",
            author = "Author A",
            publisher = "Old Pub",
            series = "Series X",
            seriesPosition = 1f,
        )
        val draft = BookMetadataSanitizer.sanitize(
            BookMetadataDraft.fromBook(original).copy(
                title = "New Title",
                publisher = null,
                series = null,
                seriesPosition = null,
            )
        )
        val changed = BookMetadataSanitizer.computeChangedFields(original, draft)
        assertEquals(
            setOf(
                BookMetadataField.Title,
                BookMetadataField.Publisher,
                BookMetadataField.Series,
                BookMetadataField.SeriesPosition,
            ),
            changed,
        )
    }

    @Test
    fun metadataLookupDiff_selectsOnlyEmptyFieldsByDefaultAndAppliesSeriesBeforePosition() {
        val current = BookMetadataDraft(
            title = "刀剑神域 1",
            author = "川原砾",
        )
        val candidate = RemoteMetadataCandidate(
            id = "ndl_1",
            source = MetadataSearchSource.Ndl,
            displayTitle = "ソードアート・オンライン 1",
            fields = mapOf(
                BookMetadataField.Title to "ソードアート・オンライン 1",
                BookMetadataField.Author to "川原礫",
                BookMetadataField.Illustrator to "abec",
                BookMetadataField.Series to "電撃文庫",
                BookMetadataField.SeriesPosition to "1",
                BookMetadataField.Publisher to "KADOKAWA",
            ),
        )
        val diffs = MetadataLookupHelper.buildFieldDiffs(current, candidate)
        val selectedByDefault = diffs.filter { it.isInitiallySelected }.map { it.field }.toSet()
        assertFalse(BookMetadataField.Title in selectedByDefault)
        assertFalse(BookMetadataField.Author in selectedByDefault)
        assertTrue(BookMetadataField.Illustrator in selectedByDefault)
        assertTrue(BookMetadataField.Series in selectedByDefault)
        assertTrue(BookMetadataField.SeriesPosition in selectedByDefault)

        val applied = MetadataLookupHelper.applySelectedFields(current, candidate, selectedByDefault)
        assertEquals("刀剑神域 1", applied.title)
        assertEquals("abec", applied.illustrator)
        assertEquals("電撃文庫", applied.series)
        assertEquals(1f, applied.seriesPosition)
    }

    @Test
    fun isRtlLanguageTag_distinguishesRtlLanguagesAndExplicitScripts() {
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("ar"))
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("ar-EG"))
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("he"))
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("iw"))
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("per"))
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("ur-PK"))
        assertTrue(BookMetadataSanitizer.isRtlLanguageTag("ku-Arab"))

        assertFalse(BookMetadataSanitizer.isRtlLanguageTag("ku-Latn"))
        assertFalse(BookMetadataSanitizer.isRtlLanguageTag("ug-Latn"))
        assertFalse(BookMetadataSanitizer.isRtlLanguageTag("ru"))
        assertFalse(BookMetadataSanitizer.isRtlLanguageTag("ja"))
        assertFalse(BookMetadataSanitizer.isRtlLanguageTag("zh-TW"))
        assertFalse(BookMetadataSanitizer.isRtlLanguageTag("und"))
        assertFalse(BookMetadataSanitizer.isRtlLanguageTag(null))
    }

    @Test
    fun creatorsAndSourceUrls_partitionNormalizeAndTrackDirtyFields() {
        val entries = listOf(
            BookCreator("川原砾", BookCreatorRole.Author),
            BookCreator("abec / 画师B", BookCreatorRole.Illustrator),
            BookCreator("编者甲", BookCreatorRole.Editor),
            BookCreator("监修乙", BookCreatorRole.Supervisor),
            BookCreator("编者甲", BookCreatorRole.Editor),
            BookCreator("   ", BookCreatorRole.Translator),
        )
        val partitioned = BookMetadataSanitizer.partitionCreators(entries)
        assertEquals("川原砾", partitioned.author)
        assertEquals("abec / 画师B", partitioned.illustrator)
        assertNull(partitioned.translator)
        assertEquals(
            listOf(
                BookCreator("编者甲", BookCreatorRole.Editor),
                BookCreator("监修乙", BookCreatorRole.Supervisor),
            ),
            partitioned.extraCreators,
        )

        val multiUrl = BookMetadataSanitizer.joinSourceUrls(
            listOf(" https://bgm.tv/subject/5397 ", "https://book.douban.com/subject/1", "https://bgm.tv/subject/5397")
        )
        assertEquals("https://bgm.tv/subject/5397\nhttps://book.douban.com/subject/1", multiUrl)
        assertEquals(
            listOf("https://bgm.tv/subject/5397", "https://book.douban.com/subject/1"),
            BookMetadataSanitizer.splitSourceUrls(multiUrl),
        )

        val original = Book(id = 9L, title = "Sample", sourceUrl = "https://bgm.tv/subject/5397")
        val sanitized = BookMetadataSanitizer.sanitize(
            BookMetadataDraft.fromBook(original).copy(
                extraCreators = partitioned.extraCreators,
                sourceUrl = multiUrl,
            )
        )
        assertEquals(
            setOf(BookMetadataField.ExtraCreators, BookMetadataField.SourceUrl),
            BookMetadataSanitizer.computeChangedFields(original, sanitized),
        )
    }

    @Test
    fun structuredCreatorAndSubjectLists_preserveLiteralSlashesAndCommas() {
        val entries = listOf(
            BookCreator("Type/Moon", BookCreatorRole.Author),
            BookCreator("奈须蘑菇", BookCreatorRole.Author),
        )
        val partitioned = BookMetadataSanitizer.partitionCreators(entries)
        assertEquals(listOf("Type/Moon", "奈须蘑菇"), partitioned.authors)

        val draft = BookMetadataDraft(
            title = "Fate",
            authors = partitioned.authors,
            subjectList = listOf("Sci-Fi, Fantasy", "Visual Novel"),
        )
        val sanitized = BookMetadataSanitizer.sanitize(draft)
        assertEquals(listOf("Type/Moon", "奈须蘑菇"), sanitized.authors)
        assertEquals(listOf("Sci-Fi, Fantasy", "Visual Novel"), sanitized.subjectList)

        val book = Book(
            id = 42L,
            title = "Fate",
            author = sanitized.author,
            authors = sanitized.authors,
            subjects = sanitized.subjects,
            subjectList = sanitized.subjectList,
        )
        assertEquals(listOf("Type/Moon", "奈须蘑菇"), BookMetadataDraft.fromBook(book).authors)
        assertEquals(listOf("Sci-Fi, Fantasy", "Visual Novel"), BookMetadataDraft.fromBook(book).subjectList)
        assertEquals(
            "Type/Moon、奈须蘑菇",
            BookMetadataSanitizer.formatCreatorNames(book.authors, "、"),
        )
        assertEquals(
            "Type/Moon, 奈须蘑菇",
            BookMetadataSanitizer.formatCreatorNames(book.authors, ", "),
        )
    }
}
