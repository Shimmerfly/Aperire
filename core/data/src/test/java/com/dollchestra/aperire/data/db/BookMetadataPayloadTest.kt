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
}
