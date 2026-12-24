package com.dollchestra.aperire.data.parser

import com.dollchestra.aperire.domain.book.BookMetadataSanitizer
import com.dollchestra.aperire.domain.book.Chapter
import com.dollchestra.aperire.domain.book.TocNode

/**
 * 书籍元数据、章节索引树解析结果快照。
 */
data class ParsedBook(
    val title: String,
    val format: String,
    val charset: String,
    val author: String? = null,
    val authors: List<String> = BookMetadataSanitizer.splitCreators(author),
    val description: String? = null,
    val series: String? = null,
    val seriesPosition: Float? = null,
    val bookUuid: String? = null,
    val wordCount: Long = 0L,
    val chapters: List<Chapter>,
    val tocTree: List<TocNode> = emptyList(),
    val coverPath: String? = null,
    val originalTitle: String? = null,
    val titleSort: String? = null,
    val authorSort: String? = null,
    val subtitle: String? = null,
    val illustrator: String? = null,
    val illustrators: List<String> = BookMetadataSanitizer.splitCreators(illustrator),
    val translator: String? = null,
    val translators: List<String> = BookMetadataSanitizer.splitCreators(translator),
    val publisher: String? = null,
    val publishDate: String? = null,
    val extent: String? = null,
    val publicationType: String? = null,
    val sourceUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val subjects: String? = null,
    val subjectList: List<String> = BookMetadataSanitizer.splitSubjects(subjects),
    val rights: String? = null,
    val pageProgressionDirection: String? = null,
    val primaryWritingMode: String? = null
)
