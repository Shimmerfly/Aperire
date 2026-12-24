package com.dollchestra.aperire.data.db

import com.dollchestra.aperire.domain.book.BookMetadataField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookMetadataPayloadTest {

    @Test
    fun mergeWith_preservesExplicitlyClearedEditedField() {
        val local = BookMetadataPayload(
            publisher = null,
            isbn = "9784048677608",
            editedFields = setOf(BookMetadataField.Publisher.storageKey),
        )
        val parsedFromArchive = BookMetadataPayload(
            publisher = "Dirty Scraper Publisher",
            isbn = "0000000000",
            language = "ja",
        )

        val merged = local.mergeWith(parsedFromArchive, preferOther = false)

        assertNull(merged.publisher)
        assertEquals("9784048677608", merged.isbn)
        assertEquals("ja", merged.language)
        assertEquals(setOf(BookMetadataField.Publisher.storageKey), merged.editedFields)
    }

    @Test
    fun mergeWith_remoteWinnerClearsLocalFieldWhenEditedOnRemote() {
        val local = BookMetadataPayload(
            publisher = "Old Publisher",
            rights = "Old Rights",
        )
        val remoteNewer = BookMetadataPayload(
            publisher = null,
            rights = "Updated Rights",
            editedFields = setOf(
                BookMetadataField.Publisher.storageKey,
                BookMetadataField.Rights.storageKey,
            ),
        )

        val merged = local.mergeWith(remoteNewer, preferOther = true)

        assertNull(merged.publisher)
        assertEquals("Updated Rights", merged.rights)
        assertEquals(remoteNewer.editedFields, merged.editedFields)
    }

    @Test
    fun structuredLists_roundTripAndPreserveSlashInAuthorName() {
        val payload = BookMetadataPayload(
            authors = listOf("Type/Moon", "奈须蘑菇"),
            illustrators = listOf("武内崇"),
            translators = listOf("译者A", "译者B"),
            subjectList = listOf("Sci-Fi, Fantasy", "奇幻"),
        )
        val encoded = payload.encodeOrNull()
        val decoded = BookMetadataPayload.decode(encoded)

        assertEquals(listOf("Type/Moon", "奈须蘑菇"), decoded.authors)
        assertEquals(listOf("武内崇"), decoded.illustrators)
        assertEquals(listOf("译者A", "译者B"), decoded.translators)
        assertEquals(listOf("Sci-Fi, Fantasy", "奇幻"), decoded.subjectList)

        val entity = BookEntity(
            id = 1L,
            bookUuid = "u-1",
            title = "Test",
            author = "Type/Moon / 奈须蘑菇",
            metadataJson = encoded,
        )
        val domain = entity.toDomain()
        assertEquals(listOf("Type/Moon", "奈须蘑菇"), domain.authors)
        assertEquals(listOf("Sci-Fi, Fantasy", "奇幻"), domain.subjectList)

        // 老库数据无 metadataJson 列表字段时自动兼容回退拆解
        val legacyEntity = BookEntity(
            id = 2L,
            bookUuid = "u-2",
            title = "Legacy",
            author = "作者A / 作者B",
            metadataJson = null,
        )
        assertEquals(listOf("作者A", "作者B"), legacyEntity.toDomain().authors)
    }
}
