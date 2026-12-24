package com.dollchestra.aperire.data.parser.fb2

import com.dollchestra.aperire.data.parser.BookArchive
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode
import java.util.Locale

internal data class Fb2ConvertedBook(
    val title: String,
    val author: String?,
    val authors: List<String> = emptyList(),
    val description: String?,
    val series: String?,
    val seriesPosition: Float?,
    val publisher: String?,
    val publishDate: String?,
    val isbn: String?,
    val language: String?,
    val subjects: String?,
    val subjectList: List<String> = emptyList(),
    val rights: String?,
    val coverPath: String?,
    val chapters: List<Chapter>,
    val chapterBytesByPath: Map<String, ByteArray>,
    val tocTree: List<TocNode>,
    val wordCount: Long
)

internal data class Fb2Metadata(
    val title: String,
    val author: String?,
    val authors: List<String> = emptyList(),
    val description: String?,
    val series: String?,
    val seriesPosition: Float?,
    val publisher: String?,
    val publishDate: String?,
    val isbn: String?,
    val language: String?,
    val subjects: String?,
    val subjectList: List<String> = emptyList(),
    val rights: String?
)
