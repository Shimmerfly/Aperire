package com.dollchestra.aperire.domain.book

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class BookNotesMarkdownLabels(
    val authorPrefix: String = "Author",
    val pinnedHeading: String = "Pinned",
    val chapterFallbackPrefix: String = "Chapter",
)

object BookNotesMarkdownFormatter {

    private val DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

    fun format(
        bookTitle: String,
        author: String?,
        bookmarks: List<Bookmark>,
        chapterTitleLookup: Map<Int, String> = emptyMap(),
        labels: BookNotesMarkdownLabels = BookNotesMarkdownLabels(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val exportable = bookmarks.filter { !it.isDeleted && (it.hasNote || it.isInlineFootnote) }

        val sb = StringBuilder()
        sb.append("# ").append(bookTitle.trim().ifEmpty { "Untitled" }).append('\n')
        author?.trim()?.takeIf { it.isNotEmpty() }?.let {
            sb.append('\n').append(labels.authorPrefix).append(": ").append(it).append('\n')
        }

        val pinned = exportable
            .filter { it.isPinned }
            .sortedWith(compareByDescending<Bookmark> { it.pinnedAt ?: 0L }.thenBy { it.chapterIndex }.thenBy { it.charOffset })

        if (pinned.isNotEmpty()) {
            sb.append("\n## ").append(labels.pinnedHeading).append('\n')
            for (item in pinned) {
                val chapterLabel = resolveChapterTitle(item, chapterTitleLookup, labels)
                appendAnnotationBlock(sb, item, zoneId, chapterPrefix = chapterLabel)
            }
        }

        val regularByChapter = exportable
            .filterNot { it.isPinned }
            .groupBy { it.chapterIndex }
            .toSortedMap()

        for ((chapterIndex, items) in regularByChapter) {
            val ordered = items.sortedWith(compareBy<Bookmark> { it.charOffset }.thenBy { it.createdAt })
            val resolvedTitle = chapterTitleLookup[chapterIndex]?.takeIf { it.isNotBlank() }
                ?: ordered.firstNotNullOfOrNull { it.chapterTitle?.takeIf(String::isNotBlank) }
                ?: "${labels.chapterFallbackPrefix} ${chapterIndex + 1}"

            sb.append("\n## ").append(resolvedTitle).append('\n')
            for (item in ordered) {
                appendAnnotationBlock(sb, item, zoneId, chapterPrefix = null)
            }
        }

        return sb.toString().trimEnd() + "\n"
    }

    private fun resolveChapterTitle(
        item: Bookmark,
        chapterTitleLookup: Map<Int, String>,
        labels: BookNotesMarkdownLabels,
    ): String = chapterTitleLookup[item.chapterIndex]?.takeIf { it.isNotBlank() }
        ?: item.chapterTitle?.takeIf { it.isNotBlank() }
        ?: "${labels.chapterFallbackPrefix} ${item.chapterIndex + 1}"

    private fun appendAnnotationBlock(
        sb: StringBuilder,
        item: Bookmark,
        zoneId: ZoneId,
        chapterPrefix: String?,
    ) {
        sb.append('\n')
        val cleanTitle = item.title.trim()
        val timeText = formatTime(item.updatedAt.coerceAtLeast(item.createdAt), zoneId)
        val headerText = buildList {
            chapterPrefix?.takeIf { it.isNotBlank() }?.let(::add)
            if (cleanTitle.isNotEmpty() && cleanTitle != chapterPrefix) add(cleanTitle)
        }.joinToString(" · ")

        if (headerText.isNotEmpty()) {
            sb.append("### ").append(headerText).append(" · ").append(timeText).append('\n')
        }

        val cleanQuote = item.quote.trim()
        if (cleanQuote.isNotEmpty()) {
            cleanQuote.lines().forEach { line ->
                sb.append("> ").append(line.trim()).append('\n')
            }
            sb.append('\n')
        }

        val cleanContent = item.content.trim()
        if (cleanContent.isNotEmpty()) {
            sb.append(cleanContent).append('\n')
        }

        if (headerText.isEmpty()) {
            sb.append('\n').append("<sub>").append(timeText).append("</sub>\n")
        }
    }

    private fun formatTime(epochMs: Long, zoneId: ZoneId): String =
        DATE_FORMATTER.format(Instant.ofEpochMilli(epochMs).atZone(zoneId))
}
