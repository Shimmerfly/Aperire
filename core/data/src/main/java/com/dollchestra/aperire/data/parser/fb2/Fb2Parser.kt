package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.ParsedBook
import com.dollchestra.aperire.domain.book.BookFormat
import java.io.File
import java.util.UUID

object Fb2Parser {

    fun parse(file: File, fallbackTitle: String): ParsedBook =
        Fb2Archive.open(file).use { archive -> parse(archive, fallbackTitle) }

    fun parse(archive: Fb2Archive, fallbackTitle: String): ParsedBook {
        val converted = archive.converted()
        return ParsedBook(
            title = converted.title.ifBlank { fallbackTitle },
            format = BookFormat.FB2.extension,
            charset = archive.charset.name(),
            author = converted.author,
            authors = converted.authors,
            description = converted.description,
            series = converted.series,
            seriesPosition = converted.seriesPosition,
            bookUuid = archive.bookUuid,
            wordCount = converted.wordCount,
            chapters = converted.chapters,
            tocTree = converted.tocTree,
            coverPath = converted.coverPath,
            publisher = converted.publisher,
            publishDate = converted.publishDate,
            isbn = converted.isbn,
            language = converted.language,
            subjects = converted.subjects,
            subjectList = converted.subjectList,
            rights = converted.rights
        )
    }

    fun readCoverBytes(archive: Fb2Archive): ByteArray? =
        archive.readCoverBytes()
}
